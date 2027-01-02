"""Ephemeral, network-isolated Python execution for authenticated FLAMER users.

Untrusted source is sent only to a disposable Render Sandbox. The Render API
credential remains in this backend process and is never copied into the guest.
"""
from __future__ import annotations

import asyncio
import base64
import logging
import os
import time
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


def _build_guest_command(source: str, timeout_seconds: int) -> str:
    """Build a shell-safe command; source is transported as base64, not shell text."""
    encoded = base64.b64encode(source.encode("utf-8")).decode("ascii")
    # Guest-side limits are defense in depth. The microVM is the isolation boundary.
    return (
        "set +e; "
        f"printf '%s' '{encoded}' | base64 -d > /tmp/flamer_user.py; "
        "if [ $? -ne 0 ]; then exit 70; fi; "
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
    started = time.perf_counter()
    stdout = ""
    stderr = ""
    truncated = False
    exit_code = None

    try:
        sandbox = await asyncio.wait_for(
            sandboxes.create(
                timeout_seconds=SANDBOX_LIFETIME_SECONDS,
                network_policy=NetworkPolicy(type="deny-all", rules=[]),
            ),
            timeout=SANDBOX_CREATE_TIMEOUT_SECONDS,
        )
        logger.info("Created disposable code sandbox id=%s", sandbox.id)

        await sandboxes.wait_until_running(
            sandbox.id, timeout_seconds=SANDBOX_START_TIMEOUT_SECONDS
        )

        async def consume_output():
            nonlocal stdout, stderr, truncated, exit_code
            command = _build_guest_command(source, timeout_seconds)
            async for event in sandboxes.exec(sandbox.id, command):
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
        raise HTTPException(status_code=502, detail="Не удалось выполнить код в изолированной среде.") from exc
    finally:
        if sandbox is not None:
            try:
                await asyncio.wait_for(
                    sandboxes.terminate(sandbox.id),
                    timeout=SANDBOX_CLEANUP_TIMEOUT_SECONDS,
                )
            except Exception:
                # The ID is retained in logs so an operator can inspect cleanup state.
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
            await verify_user(http_client, token)
        except PermissionError:
            raise HTTPException(status_code=401, detail="Сессия FLAMER недействительна.")
        except Exception as exc:
            logger.exception("Could not verify session for code execution")
            raise HTTPException(status_code=503, detail="Не удалось проверить сессию FLAMER.") from exc

        async with _EXECUTION_SLOTS:
            return await _execute_on_render(request.code, request.timeout_seconds)

    return router
