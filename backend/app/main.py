import asyncio
import base64
import binascii
import json
import logging
import os
import re
import time
from datetime import datetime, timezone, timedelta
from pathlib import Path
from typing import Literal

import httpx
from fastapi import FastAPI, Header, HTTPException
from pydantic import BaseModel, Field

from app.core.groq import GroqRuntime
from app.core.orchestrator import prepare_turn, resolve_model
from app.core.memory import (
    SupabaseNotConfigured, create_anonymous_session, load_memory_context,
    extract_explicit_memory, explicit_memory_confirmation, refresh_session,
    save_explicit_memory, verify_user,
)

from app.code_execution import build_code_execution_router

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("flamer.ai_core")

APP_NAME = "FLAMER AI Core"
GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
GROQ_MODELS_URL = "https://api.groq.com/openai/v1/models"
MODEL = os.getenv("FLAMER_MODEL", "openai/gpt-oss-120b")
VISION_MODEL = os.getenv("FLAMER_VISION_MODEL", "qwen/qwen3.8-27b")
MAX_IMAGE_BYTES = 7 * 1024 * 1024
STATE_FILE = Path(os.getenv("FLAMER_USAGE_FILE", "/tmp/flamer_usage.json"))
STATE_LOCK = asyncio.Lock()

# Curated models available on Groq's Free tier. GPT-OSS is text-only;
# photo requests selected under either GPT-OSS option are routed through Qwen Vision.
MODEL_CATALOG = [
    {"id": "flamer-0.1", "name": "FLAMER 0.1", "provider": "flamer",
     "model": "flamer-0.1", "description": "Собственная модель FLAMER · runtime ещё разрабатывается",
     "supports_images": False},
    {"id": "flamer-groq", "name": "FLAMER Core", "provider": "groq",
     "model": MODEL, "description": "Основная модель FLAMER · GPT-OSS 120B через Groq",
     "supports_images": True},
    {"id": "groq-gpt-oss-20b", "name": "GPT-OSS 20B", "provider": "groq",
     "model": "openai/gpt-oss-20b", "description": "Быстрая модель через Groq · фото через Qwen Vision",
     "supports_images": True},
    {"id": "groq-qwen3.8-27b", "name": "Qwen 3.8 27B", "provider": "groq",
     "model": "qwen/qwen3.8-27b", "description": "Мультимодальная модель через Groq",
     "supports_images": True},
    {"id": "deepseek-chat", "name": "DeepSeek Chat", "provider": "deepseek",
     "model": "deepseek-chat", "description": "DeepSeek · отдельный подключаемый провайдер",
     "supports_images": False},
    {"id": "gemini-2.0-flash", "name": "Gemini 2.0 Flash", "provider": "gemini",
     "model": "gemini-2.0-flash", "description": "Google Gemini · текст и изображения",
     "supports_images": True},
]

def _utc_day():
    return datetime.now(timezone.utc).date().isoformat()

def _empty_usage():
    return {"date": _utc_day(), "requests": 0, "input_tokens": 0, "output_tokens": 0,
            "total_tokens": 0, "limits": {}, "limits_updated_at_epoch_ms": None, "models": {}}

def _load_state():
    try:
        data = json.loads(STATE_FILE.read_text())
        if data.get("date") != _utc_day():
            return _empty_usage()
        data.setdefault("limits_updated_at_epoch_ms", None)
        data.setdefault("limits", {})
        data.setdefault("models", {})
        return data
    except Exception:
        return _empty_usage()

_usage = _load_state()
_HTTP_CLIENT = httpx.AsyncClient(timeout=httpx.Timeout(120.0, connect=15.0))
_GROQ_MODEL_IDS: set[str] = set()
_GROQ_MODELS_CHECKED_AT = 0.0
_GROQ_MODELS_LOCK = asyncio.Lock()
GROQ_MODELS_CACHE_SECONDS = 300

def _save_state():
    try:
        STATE_FILE.parent.mkdir(parents=True, exist_ok=True)
        STATE_FILE.write_text(json.dumps(_usage))
    except Exception:
        logger.exception("Could not persist usage state")

def _header_snapshot(headers):
    names = {
        "requests_limit": "x-ratelimit-limit-requests",
        "requests_remaining": "x-ratelimit-remaining-requests",
        "requests_reset": "x-ratelimit-reset-requests",
        "tokens_limit": "x-ratelimit-limit-tokens",
        "tokens_remaining": "x-ratelimit-remaining-tokens",
        "tokens_reset": "x-ratelimit-reset-tokens",
        "retry_after": "retry-after",
    }
    return {key: headers.get(header) for key, header in names.items() if headers.get(header) is not None}

def _model_usage(model_id):
    return _usage.setdefault("models", {}).setdefault(model_id, {
        "requests": 0, "input_tokens": 0, "output_tokens": 0, "total_tokens": 0,
        "blocked_until_epoch_ms": 0, "blocked_reason": ""
    })

async def _refresh_groq_model_ids():
    global _GROQ_MODEL_IDS, _GROQ_MODELS_CHECKED_AT
    api_key = os.getenv("GROQ_API_KEY")
    if not api_key:
        _GROQ_MODEL_IDS = set()
        return
    if time.monotonic() - _GROQ_MODELS_CHECKED_AT < GROQ_MODELS_CACHE_SECONDS:
        return
    async with _GROQ_MODELS_LOCK:
        if time.monotonic() - _GROQ_MODELS_CHECKED_AT < GROQ_MODELS_CACHE_SECONDS:
            return
        try:
            response = await _HTTP_CLIENT.get(
                GROQ_MODELS_URL,
                headers={"Authorization": f"Bearer {api_key}"},
                timeout=httpx.Timeout(12.0, connect=5.0),
            )
            response.raise_for_status()
            payload = response.json()
            _GROQ_MODEL_IDS = {
                item.get("id", "") for item in payload.get("data", [])
                if isinstance(item, dict) and isinstance(item.get("id"), str)
            }
            _GROQ_MODELS_CHECKED_AT = time.monotonic()
        except (httpx.HTTPError, ValueError, TypeError):
            logger.warning("Could not refresh Groq model list; retaining last known catalog")

def _model_catalog_snapshot():
    now = int(time.time() * 1000)
    result = []
    provider_keys = {
        "groq": "GROQ_API_KEY",
        "deepseek": "DEEPSEEK_API_KEY",
        "gemini": "GEMINI_API_KEY",
    }
    for item in MODEL_CATALOG:
        stats = _model_usage(item["id"])
        if item["provider"] == "flamer":
            result.append({**item, "available": False,
                "unavailable_reason": "Собственный runtime FLAMER ещё разрабатывается.",
                "used_tokens_today": int(stats.get("total_tokens") or 0),
                "requests_today": int(stats.get("requests") or 0), "blocked_until_epoch_ms": 0})
            continue
        provider = item["provider"]
        provider_ready = bool(os.getenv(provider_keys[provider]))
        model_confirmed = provider != "groq" or not _GROQ_MODEL_IDS or item["model"] in _GROQ_MODEL_IDS
        blocked_until = int(stats.get("blocked_until_epoch_ms") or 0)
        available = provider_ready and model_confirmed and blocked_until <= now
        reason = "" if available else (
            f"Нужен {provider_keys[provider]} на сервере" if not provider_ready else
            "Модель отсутствует в каталоге Groq" if not model_confirmed else
            stats.get("blocked_reason") or "Временно недоступна"
        )
        result.append({**item, "available": available, "unavailable_reason": reason,
            "used_tokens_today": int(stats.get("total_tokens") or 0),
            "requests_today": int(stats.get("requests") or 0),
            "blocked_until_epoch_ms": blocked_until})
    return result

def _gemini_payload(messages: list[dict]) -> dict:
    system_parts = []
    contents = []
    for message in messages:
        role = message.get("role", "user")
        content = message.get("content", "")
        if role == "system":
            system_parts.append({"text": str(content)})
            continue
        parts = []
        if isinstance(content, str):
            parts.append({"text": content})
        elif isinstance(content, list):
            for part in content:
                if part.get("type") == "text":
                    parts.append({"text": part.get("text", "")})
                elif part.get("type") == "image_url":
                    url = part.get("image_url", {}).get("url", "")
                    match = re.fullmatch(r"data:(image/[a-zA-Z0-9.+-]+);base64,([A-Za-z0-9+/=]+)", url)
                    if match:
                        parts.append({"inline_data": {"mime_type": match.group(1),
                                                       "data": match.group(2)}})
        if parts:
            contents.append({"role": "model" if role == "assistant" else "user", "parts": parts})
    payload = {"contents": contents, "generationConfig": {"maxOutputTokens": 4096}}
    if system_parts:
        payload["systemInstruction"] = {"parts": system_parts}
    return payload

def _extract_gemini_reply(data: dict) -> str:
    candidates = data.get("candidates") or []
    parts = candidates[0].get("content", {}).get("parts", []) if candidates else []
    reply = "\\n".join(str(part.get("text", "")) for part in parts if isinstance(part, dict))
    if not reply.strip():
        raise ValueError("Gemini returned an empty response")
    return reply.strip()

def _block_model(model_id, reason, until_ms=None):
    stats = _model_usage(model_id)
    if until_ms is None:
        until_ms = int(time.time() * 1000) + 10 * 60 * 1000
    stats["blocked_until_epoch_ms"] = max(int(stats.get("blocked_until_epoch_ms") or 0), int(until_ms))
    stats["blocked_reason"] = reason

class HistoryMessage(BaseModel):
    role: Literal["user", "assistant"]
    content: str = Field(min_length=1, max_length=8000)

class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=12000)
    history: list[HistoryMessage] = Field(default_factory=list, max_length=18)
    reasoning_effort: Literal["low", "medium", "high"] = "low"
    model_id: str = "flamer-groq"
    image_data: str | None = Field(default=None, max_length=10_000_000)
    image_data_list: list[str] = Field(default_factory=list, max_length=3)

class RefreshSessionRequest(BaseModel):
    refresh_token: str = Field(min_length=20, max_length=4096)

class ChatResponse(BaseModel):
    reply: str
    model: str
    provider: str
    usage: dict = {}
    limits: dict = {}

app = FastAPI(title=APP_NAME, version="0.8.0")

# Authenticated, disposable Python execution; guest code runs outside this service.
app.include_router(build_code_execution_router(_HTTP_CLIENT))

@app.on_event("shutdown")
async def close_http_client():
    await _HTTP_CLIENT.aclose()

@app.get("/health")
async def health():
    return {"status": "ok", "service": APP_NAME,
            "groq_configured": bool(os.getenv("GROQ_API_KEY")),
            "deepseek_configured": bool(os.getenv("DEEPSEEK_API_KEY")),
            "gemini_configured": bool(os.getenv("GEMINI_API_KEY")),
            "models": len(MODEL_CATALOG)}

@app.post("/v1/auth/anonymous")
async def anonymous_session():
    try:
        session = await create_anonymous_session(_HTTP_CLIENT)
        return session
    except SupabaseNotConfigured as exc:
        raise HTTPException(status_code=503, detail=str(exc))
    except httpx.HTTPStatusError as exc:
        logger.error("Supabase anonymous sign-in failed: %s", exc.response.status_code)
        raise HTTPException(status_code=502, detail="Не удалось создать защищённую сессию FLAMER.")
    except (httpx.HTTPError, ValueError):
        logger.exception("Supabase anonymous sign-in failed")
        raise HTTPException(status_code=502, detail="Не удалось создать защищённую сессию FLAMER.")


@app.post("/v1/auth/refresh")
async def refresh_anonymous_session(request: RefreshSessionRequest):
    try:
        return await refresh_session(_HTTP_CLIENT, request.refresh_token)
    except SupabaseNotConfigured as exc:
        raise HTTPException(status_code=503, detail=str(exc))
    except httpx.HTTPStatusError as exc:
        if exc.response.status_code in (400, 401, 403):
            raise HTTPException(status_code=401, detail="Сессия FLAMER истекла. Создай новую сессию.")
        logger.error("Supabase refresh failed: %s", exc.response.status_code)
        raise HTTPException(status_code=502, detail="Не удалось обновить сессию FLAMER.")
    except httpx.HTTPError:
        logger.exception("Supabase refresh failed")
        raise HTTPException(status_code=502, detail="Не удалось обновить сессию FLAMER.")


@app.get("/v1/models")
async def models():
    await _refresh_groq_model_ids()
    return {"models": _model_catalog_snapshot()}

@app.get("/v1/limits")
async def limits():
    await _refresh_groq_model_ids()
    async with STATE_LOCK:
        if _usage.get("date") != _utc_day():
            _usage.clear()
            _usage.update(_empty_usage())
            _save_state()
        return {
            "provider": "groq",
            "date_utc": _usage["date"],
            "requests_used_by_flamer_today": _usage["requests"],
            "input_tokens_used_by_flamer_today": _usage["input_tokens"],
            "output_tokens_used_by_flamer_today": _usage["output_tokens"],
            "total_tokens_used_by_flamer_today": _usage["total_tokens"],
            "provider_limits": _usage.get("limits", {}),
            "provider_limits_updated_at_epoch_ms": _usage.get("limits_updated_at_epoch_ms"),
            "models": _model_catalog_snapshot(),
            "note": "Счётчики показывают использование через FLAMER. Внешние лимиты зависят от провайдера."
        }

@app.post("/v1/chat", response_model=ChatResponse)
async def chat(request: ChatRequest, authorization: str | None = Header(default=None)):
    token = (authorization or "").removeprefix("Bearer ").strip()
    if not token or token == authorization:
        raise HTTPException(status_code=401, detail="Для чата нужна активная сессия FLAMER.")
    try:
        authenticated_user = await verify_user(_HTTP_CLIENT, token)
    except SupabaseNotConfigured as exc:
        raise HTTPException(status_code=503, detail=str(exc))
    except PermissionError:
        raise HTTPException(status_code=401, detail="Сессия FLAMER недействительна. Перезапусти приложение.")
    except httpx.HTTPError:
        logger.exception("Could not verify Supabase session")
        raise HTTPException(status_code=503, detail="Не удалось проверить сессию FLAMER.")
    user_id = str(authenticated_user["id"])

    selected = next((item for item in MODEL_CATALOG if item["id"] == request.model_id), None)
    if not selected:
        raise HTTPException(status_code=400, detail="Неизвестная модель.")
    if selected["provider"] == "flamer":
        raise HTTPException(status_code=503,
            detail="Собственный runtime FLAMER ещё разрабатывается.")
    provider = selected["provider"]
    key_name = {"groq": "GROQ_API_KEY", "deepseek": "DEEPSEEK_API_KEY",
                "gemini": "GEMINI_API_KEY"}.get(provider)
    api_key = os.getenv(key_name or "")
    if not api_key:
        raise HTTPException(status_code=503,
            detail=f"Провайдер не подключён: добавь {key_name} в серверные переменные.")
    if request.image_data or request.image_data_list:
        if not selected.get("supports_images"):
            raise HTTPException(status_code=400,
                detail=f"{selected['name']} не принимает изображения. Выбери Qwen или Gemini.")

    incoming_images = request.image_data_list or ([request.image_data] if request.image_data else [])
    if len(incoming_images) > 3:
        raise HTTPException(status_code=400, detail="Можно прикрепить не больше 3 фото.")

    # GPT-OSS is text-only. Image requests use the same Qwen vision model regardless
    # of which GPT-OSS option is selected; Qwen can also be selected directly.
    if provider == "groq":
        selected_model, usage_model_id = resolve_model(
            selected, MODEL_CATALOG, VISION_MODEL, bool(incoming_images)
        )
    else:
        selected_model, usage_model_id = selected["model"], selected["id"]

    async with STATE_LOCK:
        if _usage.get("date") != _utc_day():
            _usage.clear()
            _usage.update(_empty_usage())
        stats = _model_usage(usage_model_id)
        now_ms = int(time.time() * 1000)
        if int(stats.get("blocked_until_epoch_ms") or 0) > now_ms:
            raise HTTPException(status_code=429, detail=stats.get("blocked_reason") or "Эта модель временно недоступна.")
        stats["blocked_until_epoch_ms"] = 0
        stats["blocked_reason"] = ""
    content = request.message.strip() or "Подробно проанализируй прикреплённые изображения."
    if incoming_images:
        parts = [{"type": "text", "text": content}]
        for image_data in incoming_images:
            match = re.fullmatch(r"data:(image/(?:jpeg|jpg|png|webp|gif));base64,([A-Za-z0-9+/=]+)", image_data)
            if not match:
                raise HTTPException(status_code=400, detail="Не удалось прочитать изображение. Поддерживаются JPEG, PNG, WebP и GIF.")
            mime_type, encoded = match.groups()
            try:
                image_bytes = base64.b64decode(encoded, validate=True)
            except (binascii.Error, ValueError):
                raise HTTPException(status_code=400, detail="Файл изображения повреждён.")
            if not image_bytes or len(image_bytes) > MAX_IMAGE_BYTES:
                raise HTTPException(status_code=413, detail="Каждое изображение должно быть не больше 7 МБ.")
            parts.append({"type": "image_url", "image_url": {"url": f"data:{mime_type};base64,{encoded}"}})
        content = parts

    chat_messages = prepare_turn(request.history, content)
    try:
        memory_context = await load_memory_context(_HTTP_CLIENT, token, user_id)
        if memory_context:
            chat_messages.insert(1, {"role": "system", "content": memory_context})
    except (httpx.HTTPError, SupabaseNotConfigured, ValueError):
        logger.exception("Memory retrieval failed; continuing without long-term memory")

    # Save before generation so FLAMER never claims success before persistence is confirmed.
    explicit_memory_content = extract_explicit_memory(request.message)
    memory_saved = False
    try:
        memory_saved = await save_explicit_memory(_HTTP_CLIENT, token, user_id, request.message)
    except (httpx.HTTPError, SupabaseNotConfigured, ValueError):
        logger.exception("Memory save failed before response generation")

    headers = {"Content-Type": "application/json"}
    if provider == "groq":
        endpoint = GROQ_URL
        headers["Authorization"] = f"Bearer {api_key}"
        payload = GroqRuntime().build_payload(selected_model, chat_messages, request.reasoning_effort)
    elif provider == "deepseek":
        endpoint = "https://api.deepseek.com/chat/completions"
        headers["Authorization"] = f"Bearer {api_key}"
        payload = {"model": selected_model, "messages": chat_messages, "stream": False,
                   "max_tokens": 4096}
    else:
        endpoint = f"https://generativelanguage.googleapis.com/v1beta/models/{selected_model}:generateContent?key={api_key}"
        payload = _gemini_payload(chat_messages)

    started = time.perf_counter()
    try:
        response = await _HTTP_CLIENT.post(endpoint, headers=headers, json=payload)
        snapshot = _header_snapshot(response.headers)
        async with STATE_LOCK:
            if snapshot:
                _usage["limits"] = {**_usage.get("limits", {}), usage_model_id: snapshot}
                _usage["limits_updated_at_epoch_ms"] = int(time.time() * 1000)
            remaining_tokens = response.headers.get("x-ratelimit-remaining-tokens")
            if remaining_tokens == "0":
                tomorrow = datetime.now(timezone.utc).replace(hour=0, minute=0, second=0, microsecond=0) + timedelta(days=1)
                _block_model(usage_model_id, "У модели закончился лимит токенов до следующего UTC-дня.", int(tomorrow.timestamp() * 1000))
            _save_state()
        response.raise_for_status()
        data = response.json()
    except httpx.TimeoutException:
        raise HTTPException(status_code=504, detail="Модель не ответила вовремя. Попробуй ещё раз.")
    except httpx.HTTPStatusError as exc:
        status = exc.response.status_code
        if status in (401, 403):
            detail = "Провайдер отклонил API-ключ или доступ к модели."
        elif status == 429:
            retry = exc.response.headers.get("retry-after")
            detail = f"Лимит модели исчерпан или провайдер перегружен. Повтори позже{': ' + retry if retry else ' через несколько минут'}."
            async with STATE_LOCK:
                _block_model(usage_model_id, detail)
                _save_state()
        elif status == 400:
            detail = "Провайдер отклонил запрос. Проверь формат изображения или доступность модели."
        else:
            detail = f"Ошибка AI-провайдера ({status}). Попробуй позже."
        raise HTTPException(status_code=502, detail=detail)
    except httpx.RequestError:
        raise HTTPException(status_code=502, detail="Не удалось связаться с AI-провайдером.")

    try:
        reply = _extract_gemini_reply(data) if provider == "gemini" else GroqRuntime().extract_reply(data)
    except ValueError:
        raise HTTPException(status_code=502, detail="Провайдер вернул ответ в неожиданном формате.")

    # For explicit remember requests, the API—not the language model—owns the
    # persistence claim. This prevents a generated false-positive confirmation.
    if explicit_memory_content:
        reply = explicit_memory_confirmation(explicit_memory_content, memory_saved)

    raw_usage = data.get("usage") or {}
    used = {"input_tokens": int(raw_usage.get("prompt_tokens") or raw_usage.get("promptTokenCount") or 0),
            "output_tokens": int(raw_usage.get("completion_tokens") or raw_usage.get("candidatesTokenCount") or 0),
            "total_tokens": int(raw_usage.get("total_tokens") or raw_usage.get("totalTokenCount") or 0)}
    async with STATE_LOCK:
        _usage["requests"] += 1
        for key in ("input_tokens", "output_tokens", "total_tokens"):
            _usage[key] += used[key]
        model_stats = _model_usage(usage_model_id)
        model_stats["requests"] += 1
        for key in ("input_tokens", "output_tokens", "total_tokens"):
            model_stats[key] += used[key]
        _save_state()
        limits_snapshot = dict(_usage.get("limits", {}).get(usage_model_id, {}))
    logger.info("Chat completed in %.0f ms (model=%s, provider=%s, tokens=%s)",
                (time.perf_counter()-started)*1000, selected_model, selected["provider"], used["total_tokens"])
    return ChatResponse(reply=reply.strip(), model=selected_model, provider=selected["provider"],
                        usage=used, limits=limits_snapshot)
