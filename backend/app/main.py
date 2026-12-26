import os
from typing import Literal

import httpx
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

APP_NAME = "FLAMER AI Core"
GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
MODEL = os.getenv("FLAMER_MODEL", "openai/gpt-oss-120b")

SYSTEM_PROMPT = """Ты — FLAMER, персональный ИИ-компаньон пользователя.
Общайся на русском, если пользователь не попросил другой язык.
Будь живым, внимательным, умным и прямым собеседником: без канцелярита,
пустых обещаний и выдуманных фактов. Помогай думать, объяснять, планировать
и решать задачи. Если не знаешь ответа — честно скажи об этом.
Не утверждай, что у тебя есть доступ к устройству, файлам, интернету,
памяти или инструментам, если они не переданы тебе явно.
Пока ты работаешь в первой версии FLAMER AI Core: у тебя нет постоянной
долговременной памяти между отдельными запросами. Не притворяйся, что помнишь
то, чего нет в текущем сообщении."""


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=12000)


class ChatResponse(BaseModel):
    reply: str
    model: str
    provider: Literal["groq"] = "groq"


app = FastAPI(title=APP_NAME, version="0.2.0")


@app.get("/health")
async def health():
    return {
        "status": "ok",
        "service": APP_NAME,
        "provider": "groq",
        "model": MODEL,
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

    payload = {
        "model": MODEL,
        "messages": [
            {"role": "system", "content": SYSTEM_PROMPT},
            {"role": "user", "content": request.message.strip()},
        ],
        "stream": False,
        "max_completion_tokens": 2048,
    }

    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(90.0, connect=15.0)) as client:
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
            detail = "Достигнут бесплатный лимит Groq. Подожди сброса лимита и попробуй снова."
        elif status == 400:
            detail = "Groq отклонил параметры запроса или идентификатор модели. Проверь FLAMER_MODEL."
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

    return ChatResponse(reply=reply.strip(), model=data.get("model", MODEL))
