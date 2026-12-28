import asyncio
import base64
import binascii
import json
import logging
import os
import re
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Literal

import httpx
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("flamer.ai_core")

APP_NAME = "FLAMER AI Core"
GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
MODEL = os.getenv("FLAMER_MODEL", "openai/gpt-oss-120b")
VISION_MODEL = os.getenv("FLAMER_VISION_MODEL", "qwen/qwen3.8-27b")
MAX_IMAGE_BYTES = 7 * 1024 * 1024
STATE_FILE = Path(os.getenv("FLAMER_USAGE_FILE", "/tmp/flamer_usage.json"))
STATE_LOCK = asyncio.Lock()

def _utc_day():
    return datetime.now(timezone.utc).date().isoformat()

def _load_state():
    try:
        data = json.loads(STATE_FILE.read_text())
        if data.get("date") != _utc_day():
            return {"date": _utc_day(), "requests": 0, "input_tokens": 0, "output_tokens": 0, "total_tokens": 0, "limits": {}, "limits_updated_at_epoch_ms": None}
        data.setdefault("limits_updated_at_epoch_ms", None)
        data.setdefault("limits", {})
        return data
    except Exception:
        return {"date": _utc_day(), "requests": 0, "input_tokens": 0, "output_tokens": 0, "total_tokens": 0, "limits": {}, "limits_updated_at_epoch_ms": None}

_usage = _load_state()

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
    result = {}
    for key, header in names.items():
        value = headers.get(header)
        if value is not None:
            result[key] = value
    return result

SYSTEM_PROMPT = """Ты — FLAMER, персональный ИИ-компаньон пользователя.
Общайся на русском, если пользователь не попросил другой язык.
Будь живым, внимательным, умным и прямым собеседником: без канцелярита,
пустых обещаний и выдуманных фактов. Помогай думать, объяснять, планировать
и решать задачи. Если не знаешь ответа — честно скажи об этом.
Если пользователь прикрепил изображение, внимательно изучи именно его:
описывай только то, что действительно видно, отделяй наблюдения от догадок.
Не утверждай, что у тебя есть доступ к устройству, файлам, интернету,
памяти или инструментам, если они не переданы тебе явно.
Ты получаешь историю текущего диалога в предыдущих сообщениях запроса.
Учитывай её, сохраняй нить разговора и не проси повторять уже сказанное.
Между отдельными диалогами постоянной долговременной памяти пока нет.

Когда пишешь или исправляешь код, оформляй его так же аккуратно, как сильный
современный AI coding assistant: используй Markdown code fences с точным языком,
сохраняй исходные отступы и структуру, не смешивай пояснения с кодом.
Код внутри блока должен быть готов к копированию и запуску, без пропусков.
Не выдумывай API, параметры и результаты запуска."""

class HistoryMessage(BaseModel):
    role: Literal["user", "assistant"]
    content: str = Field(min_length=1, max_length=8000)

class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=12000)
    history: list[HistoryMessage] = Field(default_factory=list, max_length=18)
    reasoning_effort: Literal["low", "medium", "high"] = "low"
    image_data: str | None = Field(default=None, max_length=10_000_000)
    image_data_list: list[str] = Field(default_factory=list, max_length=3)

class ChatResponse(BaseModel):
    reply: str
    model: str
    provider: Literal["groq"] = "groq"
    usage: dict = {}
    limits: dict = {}

app = FastAPI(title=APP_NAME, version="0.7.0")
_HTTP_CLIENT = httpx.AsyncClient(timeout=httpx.Timeout(120.0, connect=15.0))

@app.on_event("shutdown")
async def close_http_client():
    await _HTTP_CLIENT.aclose()

@app.get("/health")
async def health():
    return {"status": "ok", "service": APP_NAME, "provider": "groq", "model": MODEL,
            "vision_model": VISION_MODEL, "configured": bool(os.getenv("GROQ_API_KEY"))}

@app.get("/v1/limits")
async def limits():
    async with STATE_LOCK:
        if _usage.get("date") != _utc_day():
            _usage.update({"date": _utc_day(), "requests": 0, "input_tokens": 0, "output_tokens": 0, "total_tokens": 0,
                           "limits": {}, "limits_updated_at_epoch_ms": None})
            _save_state()
        return {
            "provider": "groq",
            "model": MODEL,
            "date_utc": _usage["date"],
            "requests_used_by_flamer_today": _usage["requests"],
            "input_tokens_used_by_flamer_today": _usage["input_tokens"],
            "output_tokens_used_by_flamer_today": _usage["output_tokens"],
            "total_tokens_used_by_flamer_today": _usage["total_tokens"],
            "provider_limits": _usage.get("limits", {}),
            "provider_limits_updated_at_epoch_ms": _usage.get("limits_updated_at_epoch_ms"),
            "daily_token_remaining": None,
            "note": "Groq does not expose a universal daily-token-remaining value in these response headers. Usage counts include requests sent through this FLAMER backend only."
        }

@app.post("/v1/chat", response_model=ChatResponse)
async def chat(request: ChatRequest):
    api_key = os.getenv("GROQ_API_KEY")
    if not api_key:
        raise HTTPException(status_code=503, detail="AI Core не настроен: на сервере отсутствует GROQ_API_KEY.")

    message_content = request.message.strip()
    selected_model = MODEL
    incoming_images = request.image_data_list or ([request.image_data] if request.image_data else [])
    if len(incoming_images) > 3:
        raise HTTPException(status_code=400, detail="Можно прикрепить не больше 3 фото.")
    if incoming_images:
        content_parts = [{"type": "text", "text": request.message.strip() or "Проанализируй все прикреплённые изображения подробно."}]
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
            content_parts.append({"type": "image_url", "image_url": {"url": f"data:{mime_type};base64,{encoded}"}})
        message_content = content_parts
        selected_model = VISION_MODEL

    chat_messages = [{"role": "system", "content": SYSTEM_PROMPT}]
    for item in request.history[-12:]:
        history_text = item.content.strip()
        if history_text:
            chat_messages.append({"role": item.role, "content": history_text[-4000:]})
    chat_messages.append({"role": "user", "content": message_content})

    payload = {"model": selected_model,
        "messages": chat_messages,
        "reasoning_effort": request.reasoning_effort,
        "stream": False, "max_completion_tokens": 4096 if request.reasoning_effort == "high" else 3072 if request.reasoning_effort == "medium" else 2048}
    started = time.perf_counter()
    try:
        response = await _HTTP_CLIENT.post(GROQ_URL,
            headers={"Authorization": f"Bearer {api_key}", "Content-Type": "application/json"}, json=payload)
        async with STATE_LOCK:
            if _usage.get("date") != _utc_day():
                _usage.update({"date": _utc_day(), "requests": 0, "input_tokens": 0, "output_tokens": 0, "total_tokens": 0,
                               "limits": {}, "limits_updated_at_epoch_ms": None})
            snapshot = _header_snapshot(response.headers)
            if snapshot:
                _usage["limits"] = snapshot
                _usage["limits_updated_at_epoch_ms"] = int(time.time() * 1000)
            _save_state()
        response.raise_for_status()
        data = response.json()
    except httpx.TimeoutException:
        raise HTTPException(status_code=504, detail="Groq не ответил вовремя. Попробуй ещё раз.")
    except httpx.HTTPStatusError as exc:
        status = exc.response.status_code
        if status in (401, 403):
            detail = "Groq отклонил API-ключ. Проверь GROQ_API_KEY в настройках Render."
        elif status == 429:
            retry = exc.response.headers.get("retry-after")
            reset = exc.response.headers.get("x-ratelimit-reset-requests") or exc.response.headers.get("x-ratelimit-reset-tokens")
            detail = "Достигнут лимит Groq."
            if retry: detail += f" Повторная попытка через: {retry}."
            elif reset: detail += f" Сброс по данным Groq: {reset}."
        elif status == 400:
            detail = "Groq отклонил запрос. Проверь доступность выбранной модели и формат изображения."
        else:
            detail = f"Ошибка Groq API ({status}). Попробуй позже."
        raise HTTPException(status_code=502, detail=detail)
    except httpx.RequestError:
        raise HTTPException(status_code=502, detail="Не удалось связаться с Groq API.")

    try:
        reply = data["choices"][0]["message"]["content"]
    except (KeyError, IndexError, TypeError):
        raise HTTPException(status_code=502, detail="Groq вернул ответ в неожиданном формате.")
    if not isinstance(reply, str) or not reply.strip():
        raise HTTPException(status_code=502, detail="Groq вернул пустой ответ.")

    raw_usage = data.get("usage") or {}
    used = {"input_tokens": int(raw_usage.get("prompt_tokens") or 0),
            "output_tokens": int(raw_usage.get("completion_tokens") or 0),
            "total_tokens": int(raw_usage.get("total_tokens") or 0)}
    async with STATE_LOCK:
        if _usage.get("date") != _utc_day():
            _usage.update({"date": _utc_day(), "requests": 0, "input_tokens": 0, "output_tokens": 0, "total_tokens": 0,
                           "limits": {}, "limits_updated_at_epoch_ms": None})
        _usage["requests"] += 1
        _usage["input_tokens"] += used["input_tokens"]
        _usage["output_tokens"] += used["output_tokens"]
        _usage["total_tokens"] += used["total_tokens"]
        _save_state()
        limits_snapshot = dict(_usage.get("limits", {}))
    logger.info("Chat completed in %.0f ms (model=%s, tokens=%s)", (time.perf_counter()-started)*1000, selected_model, used["total_tokens"])
    return ChatResponse(reply=reply.strip(), model=data.get("model", selected_model), usage=used, limits=limits_snapshot)
