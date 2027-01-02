# FLAMER AI Core

Серверное ядро FLAMER. Android-клиент обращается только к этому backend; секреты провайдеров остаются на сервере.

## Текущая архитектура

- `app/main.py` — HTTP API, валидация, лимиты и жизненный цикл запроса.
- `app/core/personality.py` — канонический характер и базовые инструкции FLAMER.
- `app/core/context.py` — сборка ограниченного контекста диалога и мультимодального сообщения.
- `app/core/orchestrator.py` — выбор эффективной модели и подготовка хода диалога.
- `app/core/runtime.py` — provider-neutral контракт runtime и общие правила.
- `app/core/groq.py` — адаптер Groq runtime.
- `app/main.py` — маршрутизация Groq, DeepSeek (OpenAI-compatible API) и Gemini (Google Generative Language API).
- `app/core/memory.py` — user-scoped Supabase memory, безопасное извлечение фактов и upsert по стабильному ключу.

## Memory Engine

- Долгосрочные факты хранятся в Supabase и изолированы по подтверждённому user ID.
- Сохраняются явные просьбы «Запомни» и небольшой allow-list прямых устойчивых предпочтений.
- Случайные симпатии, шутки и эмоциональные реплики не превращаются автоматически в факты.
- Повторное значение одного поддерживаемого предпочтения обновляет существующую запись по `normalized_key`, а не создаёт новую.
- Если память отключена в `memory_settings`, контекст не загружается и новые факты не записываются.
- Явные просьбы о сохранении обрабатываются до генерации ответа, чтобы FLAMER не подтверждал неудачную запись.
- Сохранённые факты добавляются в контекст только для текущего пользователя.

## Isolated Code Execution (v1)

Authenticated endpoint: `POST /v1/code/execute`.

Request body:

```json
{
  "language": "python",
  "code": "print(sum([1, 2, 3]))",
  "timeout_seconds": 8
}
```

The endpoint requires the same Supabase Bearer session as chat. It creates a disposable Render Sandbox for each request and applies a `deny-all` egress policy. The guest receives only the submitted source code; Render API credentials, Supabase credentials, Groq keys, and the backend process environment are not copied into the guest. The sandbox is terminated after execution.

Initial limits: Python only, 12,000 source characters, 1–15 seconds execution time, 12,000 characters per output stream, two concurrent jobs and five executions per user per minute per backend process. The guest runs Python in isolated mode without site packages and with shell-level CPU, memory, file-size, and open-file limits. The microVM is the isolation boundary; this is not a shared host subprocess.

### Render setup

Add these secrets to the AI Core hosting service (not to the Android app and not to the sandbox):

- `RENDER_API_KEY` — Render API key used by the backend SDK.
- `RENDER_WORKSPACE_ID` — the workspace that owns the Sandboxes.

Install dependency from `requirements.txt` (`render==1.5.0`). Confirm that Render Sandboxes are enabled for the target workspace and that its plan supports the required workload. Sandbox usage may incur separate charges; the endpoint intentionally returns 503 when Render credentials are absent.

### Safety and current limitations

- No arbitrary packages, network access, persistent workspace, file upload, or multi-file projects in v1.
- The endpoint does not execute code in the AI Core container.
- Sandbox cleanup failures are logged with the sandbox ID for operator follow-up.
- The API returns execution output; it does not yet ask a model to repair code automatically.
- Android-клиент поддерживает отдельный режим PY; выполнение требует настроенных Render credentials.
- Unit tests cover request validation and safe command construction. A live sandbox integration test requires valid Render workspace credentials and must be run only after confirming the workspace and billing.

## API

- `GET /health` — состояние сервера.
- `GET /v1/models` — доступные модели.
- `GET /v1/limits` — счётчики использования и лимиты.
- `POST /v1/auth/anonymous` — создание анонимной сессии.
- `POST /v1/auth/refresh` — обновление сессии.
- `POST /v1/chat` — текстовый или мультимодальный запрос с пользовательской сессией.

## Локальный запуск

Требуется Python 3.12+.

```bash
cd backend
python -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
export GROQ_API_KEY="your-key"
export DEEPSEEK_API_KEY="your-key" # optional
export GEMINI_API_KEY="your-key" # optional
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

Проверка ядра без обращения к внешней модели:

```bash
cd backend
python -m unittest discover -s tests -v
```

## Переменные окружения

- `GROQ_API_KEY` — ключ Groq (FLAMER Core, GPT-OSS и Qwen).
- `DEEPSEEK_API_KEY` — необязательный ключ DeepSeek; включает DeepSeek Chat в меню.
- `GEMINI_API_KEY` — необязательный ключ Google AI Studio; включает Gemini 2.0 Flash и поддержку изображений.
- `SUPABASE_URL` — URL проекта Supabase.
- `SUPABASE_ANON_KEY` — публичный anon key, хранится на сервере.
- `FLAMER_MODEL` — необязательная текстовая модель.
- `FLAMER_VISION_MODEL` — необязательная модель для изображений.

Не помещайте ключи в Android-код, APK или репозиторий.

## Принципы развития

1. FLAMER Core владеет характером, контекстом, памятью и маршрутизацией.
2. Провайдер — заменяемый исполнитель, а не владелец личности FLAMER.
3. Сохраняются только явно заявленные факты и проверяемые шаблоны устойчивых предпочтений.
4. Новые runtime должны проходить те же контрактные тесты, что и текущий адаптер Groq.
5. Любая операция с памятью должна быть ограничена подтверждённой сессией пользователя.

## Следующие этапы

- Семантический поиск по памяти и ранжирование по релевантности.
- Управление памятью: просмотр, исправление и удаление фактов.
- Более широкий, но тестируемый набор правил извлечения.
- Отдельный экран управления памятью в Android.
- Собственные модели и runtime по мере развития FLAMER Core.
