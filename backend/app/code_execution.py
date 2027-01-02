"""Ephemeral, network-isolated Python execution for authenticated FLAMER users.

Untrusted source is uploaded to a disposable Render Sandbox. Render credentials
remain in this backend process and are never copied into the guest.
"""
from __future__ import annotations

import asyncio
import logging
import os
import tempfile
import time
from collections import defaultdict, deque
from typing import Literal

from fastapi import APIRouter, Header, HTTPException
from pydantic import BaseModel, Field

from app.core.memory import verify_user

logger = logging.getLogger("flamer.code_execution")

MAX_SOURCE_CHARS = 12_000
MAX_OUTPUT_CHARS = 12_000
MAX_EXECUTION_SECONDS = 15
SANDBOX_LIFETIME_SECONDS = 90
SANDBOX_START_TIMEOUT_SECONDS = 45
SANDBOX_CREATE_TIMEOUT_SECONDS = 30
SANDBOX_CLEANUP_TIMEOUT_SECONDS = 12
_EXECUTION_SLOTS = asyncio.Semaphore(2)
_USER_EXECUTIONS = defaultdict(deque)
_USER_RATE_LOCK = asyncio.Lock()
USER_EXECUTIONS_PER_MINUTE = 5


class CodeExecutionRequest(BaseModel):
    language: Literal["python"] = "python"
    code: str = Field(min_length=1, max_length=MAX_SOURCE_CHARS)
    timeout_seconds: int = Field(default=8, ge=1, le=MAX_EXECUTION_SECONDS)


class CodeExecutionResponse(BaseModel):
    language: str
    exit_code: int
    stdout: str
    stderr: str
    elapsed_ms: int
    output_truncated: bool


async def _check_user_rate_limit(user_id: str) -> None:
    now = time.monotonic()
    async with _USER_RATE_LOCK:
        history = _USER_EXECUTIONS[user_id]
        while history and now - history[0] >= 60:
            history.popleft()
        if not history:
            _USER_EXECUTIONS.pop(user_id, None)
            history = _USER_EXECUTIONS[user_id]
        if len(history) >= USER_EXECUTIONS_PER_MINUTE:
            raise HTTPException(status_code=429, detail="Лимит запусков кода: не более 5 за минуту.")
        history.append(now)


def _build_guest_command(timeout_seconds: int) -> str:
    """Fixed command; user source is uploaded as a file, never shell-interpolated."""
    return (
        "set +e; "
        f"ulimit -t {timeout_seconds}; "
        "ulimit -v 262144; "
        "ulimit -f 2048; "
        "ulimit -n 64; "
        f"timeout -k 1s {timeout_seconds}s python -I -S /tmp/flamer_user.py; "
        "exit $?"
    )


def _append_bounded(current: str, chunk: str) -> tuple[str, bool]:
    remaining = MAX_OUTPUT_CHARS - len(current)
    if remaining <= 0:
        return current, bool(chunk)
    return current + chunk[:remaining], len(chunk) > remaining


async def _execute_on_render(source: str, timeout_seconds: int) -> CodeExecutionResponse:
    if not os.getenv("RENDER_API_KEY") or not os.getenv("RENDER_WORKSPACE_ID"):
        raise HTTPException(
            status_code=503,
            detail="Изолированный исполнитель пока не настроен на сервере FLAMER.",
        )

    try:
        from render import RenderAsync
        from render.sandbox import NetworkPolicy, SandboxExecExit, SandboxExecOutput
    except ImportError as exc:
        logger.exception("Render Sandbox SDK is not installed")
        raise HTTPException(status_code=503, detail="Компонент исполнения кода не установлен.") from exc

    sandboxes = RenderAsync().sandboxes
    sandbox = None
    source_path = None
    started = time.perf_counter()
    stdout = ""
    stderr = ""
    truncated = False
    exit_code = None

    try:
        sandbox = await asyncio.wait_for(
            sandboxes.create(
                timeout_seconds=SANDBOX_LIFETIME_SECONDS,
                network_policy=NetworkPolicy(type="deny-all"),
            ),
            timeout=SANDBOX_CREATE_TIMEOUT_SECONDS,
        )
        logger.info("Created disposable code sandbox id=%s", sandbox.id)

        await sandboxes.wait_until_running(
            sandbox.id, timeout_seconds=SANDBOX_START_TIMEOUT_SECONDS
        )

        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", suffix=".py", delete=False) as source_file:
            source_file.write(source)
            source_path = source_file.name
        await sandboxes.copy_to(sandbox.id, source_path, "/tmp/flamer_user.py")

        async def consume_output():
            nonlocal stdout, stderr, truncated, exit_code
            async for event in sandboxes.exec(sandbox.id, _build_guest_command(timeout_seconds)):
                if isinstance(event, SandboxExecOutput):
                    if event.stream == "stderr":
                        stderr, was_truncated = _append_bounded(stderr, event.data)
                    else:
                        stdout, was_truncated = _append_bounded(stdout, event.data)
                    truncated = truncated or was_truncated
                elif isinstance(event, SandboxExecExit):
                    exit_code = event.exit_code

        await asyncio.wait_for(consume_output(), timeout=timeout_seconds + 8)
        if exit_code is None:
            raise RuntimeError("Sandbox execution ended without an exit event")

        return CodeExecutionResponse(
            language="python",
            exit_code=exit_code,
            stdout=stdout,
            stderr=stderr,
            elapsed_ms=int((time.perf_counter() - started) * 1000),
            output_truncated=truncated,
        )
    except HTTPException:
        raise
    except asyncio.TimeoutError as exc:
        logger.warning("Code execution timed out (sandbox_id=%s)", getattr(sandbox, "id", "unknown"))
        raise HTTPException(status_code=504, detail="Время выполнения кода истекло.") from exc
    except Exception as exc:
        logger.exception("Isolated code execution failed (sandbox_id=%s)", getattr(sandbox, "id", "unknown"))
        # Render Sandboxes currently require billing to be enabled on the workspace.
        # Return an actionable service error instead of presenting it as a Python failure.
        error_text = str(exc).lower()
        error_code = getattr(exc, "code", None)
        if error_code == 402 or "payment information is required" in error_text or "add a card" in error_text:
            raise HTTPException(
                status_code=503,
                detail="Изолированный запуск Python пока недоступен: Render требует добавить платёжный способ в workspace. Код не был запущен.",
            ) from exc
        raise HTTPException(status_code=502, detail="Не удалось запустить изолированную среду Python.") from exc
    finally:
        if source_path:
            try:
                os.unlink(source_path)
            except OSError:
                logger.warning("Could not remove temporary source file")
        if sandbox is not None:
            try:
                await asyncio.wait_for(
                    sandboxes.terminate(sandbox.id),
                    timeout=SANDBOX_CLEANUP_TIMEOUT_SECONDS,
                )
            except Exception:
                logger.exception("Sandbox cleanup unconfirmed id=%s", sandbox.id)


def build_code_execution_router(http_client) -> APIRouter:
    router = APIRouter()

    @router.post("/v1/code/execute", response_model=CodeExecutionResponse)
    async def execute_code(
        request: CodeExecutionRequest,
        authorization: str | None = Header(default=None),
    ):
        token = (authorization or "").removeprefix("Bearer ").strip()
        if not token or token == authorization:
            raise HTTPException(status_code=401, detail="Для запуска кода нужна активная сессия FLAMER.")

        try:
            authenticated_user = await verify_user(http_client, token)
        except PermissionError:
            raise HTTPException(status_code=401, detail="Сессия FLAMER недействительна.")
        except Exception as exc:
            logger.exception("Could not verify session for code execution")
            raise HTTPException(status_code=503, detail="Не удалось проверить сессию FLAMER.") from exc

        user_id = str(authenticated_user["id"])
        await _check_user_rate_limit(user_id)
        async with _EXECUTION_SLOTS:
            return await _execute_on_render(request.code, request.timeout_seconds)

    return router
