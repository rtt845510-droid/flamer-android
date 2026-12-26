# FLAMER AI Core

Первая серверная версия ядра FLAMER с подключением DeepSeek.

## Что уже есть

- `GET /health` — проверка сервера и наличия API-ключа.
- `POST /v1/chat` — отправка сообщения в DeepSeek и получение ответа.
- Системная инструкция FLAMER хранится на сервере.
- API-ключ читается только из переменной окружения `DEEPSEEK_API_KEY`.
- Android-клиент не получает и не хранит ключ DeepSeek.

## Запуск локально

Требуется Python 3.11+.

```bash
cd backend
python -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
export DEEPSEEK_API_KEY="your-key"
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

Проверка: откройте `http://localhost:8000/health`.

## Переменные окружения на хостинге

- `DEEPSEEK_API_KEY` — секретный API-ключ из кабинета DeepSeek.
- `FLAMER_MODEL` — необязательно, по умолчанию `deepseek-flash`.

Не добавляйте настоящий API-ключ в репозиторий, APK или Android-код.

## Android

При сборке приложения передайте Gradle property:

```bash
gradle :app:assembleDebug -PflamerApiBaseUrl=https://YOUR-BACKEND-DOMAIN
```

В адресе не нужен завершающий слеш. Без этого свойства приложение соберётся, но чат сообщит, что адрес AI Core ещё не задан.

## Текущие ограничения первой версии

Пока нет постоянной истории диалогов, аккаунтов пользователей, базы памяти,
потоковой выдачи и системы инструментов. Это следующий этап после того,
как сервер будет развёрнут и первый реальный обмен сообщениями проверен.
