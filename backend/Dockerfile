FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1
ENV PYTHONUNBUFFERED=1
WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates libespeak-ng1 \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# Russian Piper neural voice and matching ONNX configuration.
RUN mkdir -p /app/models \
    && curl -fL --retry 3 "https://huggingface.co/rhasspy/piper-voices/resolve/main/ru/ru_RU/irina/medium/ru_RU-irina-medium.onnx" -o /app/models/ru_RU-irina-medium.onnx \
    && curl -fL --retry 3 "https://huggingface.co/rhasspy/piper-voices/resolve/main/ru/ru_RU/irina/medium/ru_RU-irina-medium.onnx.json" -o /app/models/ru_RU-irina-medium.onnx.json
RUN python -c "import io, wave; from piper import PiperVoice; b=io.BytesIO(); w=wave.open(b, 'wb'); PiperVoice.load('/app/models/ru_RU-irina-medium.onnx').synthesize_wav('Привет! Я Фламер.', w); w.close(); assert len(b.getvalue()) > 44"

COPY app ./app

EXPOSE 8000
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
