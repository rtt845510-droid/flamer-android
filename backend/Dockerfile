FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1
ENV PYTHONUNBUFFERED=1
WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates libespeak-ng1 \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# Russian Piper neural voices: female Irina and male Denis.
RUN mkdir -p /app/models \
    && curl -fL --retry 3 "https://huggingface.co/rhasspy/piper-voices/resolve/main/ru/ru_RU/irina/medium/ru_RU-irina-medium.onnx" -o /app/models/ru_RU-irina-medium.onnx \
    && curl -fL --retry 3 "https://huggingface.co/rhasspy/piper-voices/resolve/main/ru/ru_RU/irina/medium/ru_RU-irina-medium.onnx.json" -o /app/models/ru_RU-irina-medium.onnx.json \
    && curl -fL --retry 3 "https://huggingface.co/rhasspy/piper-voices/resolve/main/ru/ru_RU/denis/medium/ru_RU-denis-medium.onnx" -o /app/models/ru_RU-denis-medium.onnx \
    && curl -fL --retry 3 "https://huggingface.co/rhasspy/piper-voices/resolve/main/ru/ru_RU/denis/medium/ru_RU-denis-medium.onnx.json" -o /app/models/ru_RU-denis-medium.onnx.json

RUN python - <<'PY'
import io
import wave
from piper import PiperVoice

for model in (
    "/app/models/ru_RU-irina-medium.onnx",
    "/app/models/ru_RU-denis-medium.onnx",
):
    output = io.BytesIO()
    with wave.open(output, "wb") as wav_file:
        PiperVoice.load(model).synthesize_wav("Привет! Я Фламер.", wav_file)
    assert len(output.getvalue()) > 44, f"Empty audio from {model}"
PY

COPY app ./app

EXPOSE 8000
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
