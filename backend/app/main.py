import asyncio
import logging
import base64
import binascii
import os
import re
from typing import Literal

import edge_tts
import httpx
from fastapi import FastAPI, HTTPException
from fastapi.responses import Response
from pydantic import BaseModel, Field

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("flamer.voice")

APP_NAME = "FLAMER AI Core"
GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
MODEL = os.getenv("FLAMER_MODEL", "openai/gpt-oss-120b")
VISION_MODEL = os.getenv("FLAMER_VISION_MODEL", "qwen/qwen3.8-27b")
TTS_VOICE = os.getenv("FLAMER_TTS_VOICE", "ru-RU-DmitryNeural")
MAX_IMAGE_BYTES = 7 * 1024 * 1024

SYSTEM_PROMPT = """Ты — FLAMER, персональный ИИ-компаньон пользователя.
Общайся на русском, если пользователь не попросил другой язык.
Будь живым, внимательным, умным и прямым собеседником: без канцелярита,
пустых обещаний и выдуманных фактов. Помогай думать, объяснять, планировать
и решать задачи. Если не знаешь ответа — честно скажи об этом.
Если пользователь прикрепил изображение, внимательно изучи именно его:
описывай только то, что действительно видно, отделяй наблюдения от догадок.
Не утверждай, что у тебя есть доступ к устройству, файлам, интернету,
памяти или инструментам, если они не переданы тебе явно.
Пока ты работаешь в первой версии FLAMER AI Core: у тебя нет постоянной
долговременной памяти между отдельными запросами. Не притворяйся, что помнишь
то, чего нет в текущем сообщении.

Когда пишешь или исправляешь код, оформляй его так же аккуратно, как сильный
современный AI coding assistant: используй Markdown code fences с точным языком
(например, ```kotlin, ```python, ```javascript, ```html, ```json, ```bash),
сохраняй исходные отступы и структуру, не смешивай пояснения с кодом.
Код внутри блока должен быть готов к копированию и запуску, без пропусков,
многоточий вместо реализации и фраз вроде «остальной код без изменений».
Если пользователь просит полный файл — выдавай полный файл целиком.
Если просит конкретную правку — показывай только нужный законченный фрагмент
и точно обозначай, куда его вставить. Не выдумывай API, параметры и результаты
запуска. После кода кратко перечисляй важные замечания и реальные ограничения."""


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=12000)
    image_data: str | None = Field(default=None, max_length=10_000_000)


class ChatResponse(BaseModel):
    reply: str
    model: str
    provider: Literal["groq"] = "groq"


class VoiceRequest(BaseModel):
    text: str = Field(min_length=1, max_length=12000)


app = FastAPI(title=APP_NAME, version="0.3.0")


@app.get("/health")
async def health():
    return {
        "status": "ok",
        "service": APP_NAME,
        "provider": "groq",
        "model": MODEL,
        "vision_model": VISION_MODEL,
        "tts_voice": TTS_VOICE,
        "configured": bool(os.getenv("GROQ_API_KEY")),
    }


@app.post("/v1/chat", response_model=ChatResponse)
async def chat(request: ChatRequest):
    api_key = os.getenv("GROQ_API_KEY")
    if not api_key:
        raise HTTPException(
            status_code=503,
            detail="AI Core не настроен: на сервере отсутствует GROQ_API_KEY.",
        )

    message_content: str | list[dict] = request.message.strip()
    selected_model = MODEL
    if request.image_data:
        match = re.fullmatch(r"data:(image/(?:jpeg|jpg|png|webp|gif));base64,([A-Za-z0-9+/=]+)", request.image_data)
        if not match:
            raise HTTPException(status_code=400, detail="Не удалось прочитать изображение. Поддерживаются JPEG, PNG, WebP и GIF.")
        mime_type, encoded = match.groups()
        try:
            image_bytes = base64.b64decode(encoded, validate=True)
        except (binascii.Error, ValueError):
            raise HTTPException(status_code=400, detail="Файл изображения повреждён.")
        if not image_bytes or len(image_bytes) > MAX_IMAGE_BYTES:
            raise HTTPException(status_code=413, detail="Изображение слишком большое. Максимальный размер — 7 МБ.")
        message_content = [
            {"type": "text", "text": request.message.strip() or "Проанализируй это изображение подробно."},
            {"type": "image_url", "image_url": {"url": f"data:{mime_type};base64,{encoded}"}},
        ]
        selected_model = VISION_MODEL

    payload = {
        "model": selected_model,
        "messages": [
            {"role": "system", "content": SYSTEM_PROMPT},
            {"role": "user", "content": message_content},
        ],
        "stream": False,
        "max_completion_tokens": 2048,
    }

    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(120.0, connect=15.0)) as client:
            response = await client.post(
                GROQ_URL,
                headers={
                    "Authorization": f"Bearer {api_key}",
                    "Content-Type": "application/json",
                },
                json=payload,
            )
            response.raise_for_status()
            data = response.json()
    except httpx.TimeoutException:
        raise HTTPException(status_code=504, detail="Groq не ответил вовремя. Попробуй ещё раз.")
    except httpx.HTTPStatusError as exc:
        status = exc.response.status_code
        if status in (401, 403):
            detail = "Groq отклонил API-ключ. Проверь GROQ_API_KEY в настройках Render."
        elif status == 429:
            detail = "Достигнут лимит Groq. Подожди сброса квоты и попробуй снова."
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

    return ChatResponse(reply=reply.strip(), model=data.get("model", selected_model))


async def _generate_edge_audio(text: str) -> bytes:
    async def collect_audio() -> bytes:
        communicator = edge_tts.Communicate(text, TTS_VOICE)
        audio = bytearray()
        async for chunk in communicator.stream():
            if chunk.get("type") == "audio":
                audio.extend(chunk.get("data", b""))
        if not audio:
            raise RuntimeError("Edge TTS вернул пустой аудиопоток.")
        return bytes(audio)

    last_error: Exception | None = None
    for attempt in range(2):
        try:
            # Fail fast: Android immediately switches to its native speech engine.
            return await asyncio.wait_for(collect_audio(), timeout=10 if attempt == 0 else 7)
        except asyncio.CancelledError:
            raise
        except Exception as exc:
            last_error = exc
            logger.warning("Edge TTS attempt %s/2 failed: %s: %s", attempt + 1, type(exc).__name__, str(exc)[:180])
            if attempt == 0:
                await asyncio.sleep(0.25)
    assert last_error is not None
    raise last_error


@app.post("/v1/voice")
async def voice(request: VoiceRequest):
    try:
        audio = await _generate_edge_audio(request.text.strip())
        logger.info("Edge TTS success: %s bytes, voice=%s", len(audio), TTS_VOICE)
        return Response(
            content=audio,
            media_type="audio/mpeg",
            headers={"Cache-Control": "no-store"},
        )
    except asyncio.CancelledError:
        raise
    except Exception as exc:
        logger.exception("Edge TTS generation failed")
        detail = f"Edge TTS не сработал: {type(exc).__name__}"
        reason = str(exc).strip()
        if reason:
            detail += ": " + reason[:180]
        raise HTTPException(status_code=502, detail=detail)
