"""Supabase-backed, user-isolated long-term memory for FLAMER AI."""
from __future__ import annotations

import hashlib
import re
from typing import Any

import httpx


class SupabaseNotConfigured(RuntimeError):
    pass


def _config() -> tuple[str, str]:
    import os
    url = os.getenv("SUPABASE_URL", "").strip().rstrip("/")
    anon_key = os.getenv("SUPABASE_ANON_KEY", "").strip()
    if not url or not anon_key:
        raise SupabaseNotConfigured("Supabase is not configured on the server.")
    return url, anon_key


async def create_anonymous_session(client: httpx.AsyncClient) -> dict[str, Any]:
    url, anon_key = _config()
    response = await client.post(
        f"{url}/auth/v1/signup",
        headers={"apikey": anon_key, "Content-Type": "application/json"},
        json={"data": {}},
        timeout=httpx.Timeout(20.0, connect=8.0),
    )
    response.raise_for_status()
    payload = response.json()
    if not payload.get("access_token") or not payload.get("refresh_token"):
        raise ValueError("Supabase did not return an anonymous session.")
    return payload


async def refresh_session(client: httpx.AsyncClient, refresh_token: str) -> dict[str, Any]:
    url, anon_key = _config()
    response = await client.post(
        f"{url}/auth/v1/token",
        params={"grant_type": "refresh_token"},
        headers={"apikey": anon_key, "Content-Type": "application/json"},
        json={"refresh_token": refresh_token},
        timeout=httpx.Timeout(20.0, connect=8.0),
    )
    response.raise_for_status()
    payload = response.json()
    if not payload.get("access_token") or not payload.get("refresh_token"):
        raise ValueError("Supabase did not return a refreshed session.")
    return payload


async def verify_user(client: httpx.AsyncClient, access_token: str) -> dict[str, Any]:
    url, anon_key = _config()
    response = await client.get(
        f"{url}/auth/v1/user",
        headers={"apikey": anon_key, "Authorization": f"Bearer {access_token}"},
        timeout=httpx.Timeout(12.0, connect=5.0),
    )
    if response.status_code in (401, 403):
        raise PermissionError("Invalid or expired Supabase session.")
    response.raise_for_status()
    user = response.json()
    if not user.get("id"):
        raise PermissionError("Supabase session has no user identity.")
    return user


def _rest_headers(anon_key: str, access_token: str, *, prefer: str | None = None) -> dict[str, str]:
    headers = {
        "apikey": anon_key,
        "Authorization": f"Bearer {access_token}",
        "Content-Type": "application/json",
    }
    if prefer:
        headers["Prefer"] = prefer
    return headers


async def load_memory_context(
    client: httpx.AsyncClient, access_token: str, user_id: str
) -> str:
    url, anon_key = _config()
    settings_response = await client.get(
        f"{url}/rest/v1/memory_settings",
        params={"select": "memory_enabled", "user_id": f"eq.{user_id}", "limit": "1"},
        headers=_rest_headers(anon_key, access_token),
        timeout=httpx.Timeout(12.0, connect=5.0),
    )
    settings_response.raise_for_status()
    settings = settings_response.json()
    if settings and settings[0].get("memory_enabled") is False:
        return ""

    response = await client.get(
        f"{url}/rest/v1/user_memories",
        params={
            "select": "category,content,importance,confidence",
            "user_id": f"eq.{user_id}",
            "status": "eq.active",
            "order": "importance.desc,updated_at.desc",
            "limit": "20",
        },
        headers=_rest_headers(anon_key, access_token),
        timeout=httpx.Timeout(12.0, connect=5.0),
    )
    response.raise_for_status()
    rows = response.json()
    if not rows:
        return ""
    lines = []
    for row in rows:
        content = str(row.get("content") or "").strip()
        if content:
            category = str(row.get("category") or "общие сведения").strip()
            lines.append(f"- [{category}] {content[:500]}")
    if not lines:
        return ""
    return (
        "Долгосрочная память FLAMER о пользователе. Используй её только когда она "
        "уместна; не выдумывай факты. Если новый факт противоречит сохранённому, "
        "считай новое прямое сообщение пользователя более актуальным. Не перечисляй "
        "память без необходимости.\n" + "\n".join(lines)
    )


def extract_explicit_memory(message: str) -> str | None:
    """Extract content only when the user explicitly asks FLAMER to remember it."""
    match = re.search(
        r"(?:\bзапомни(?:\s+мне)?\s*(?:,?\s*(?:что|:))?|\bremember(?:\s+that)?\s*[:,]?)\s*(.{8,500})$",
        message.strip(),
        flags=re.IGNORECASE | re.DOTALL,
    )
    if not match:
        return None
    content = re.sub(r"\s+", " ", match.group(1)).strip(" .!\n\t")
    return content if len(content) >= 8 else None


def _clean_fact(value: str) -> str:
    return re.sub(r"\s+", " ", value).strip(" .,!?:;—-\n\t")[:300]


def extract_memory_candidates(message: str) -> list[dict[str, Any]]:
    """Extract explicit memories and a small allow-list of clearly stated stable facts.

    This intentionally avoids broad semantic guessing. New automatic patterns must
    be backed by tests and should represent durable, directly stated information.
    """
    raw = message.strip()
    explicit = extract_explicit_memory(raw)
    source_text = explicit or raw
    candidates: list[dict[str, Any]] = []

    patterns = [
        (
            "preference",
            "preference:favorite_color",
            r"(?:мой|моя|мо[её])\s+любим(?:ый|ая|ое)\s+цвет(?:\s+это)?\s*(?:[:—-]\s*)?(.+)$",
            "Любимый цвет: ",
            5,
        ),
        (
            "preference",
            "preference:favorite_food",
            r"(?:мой|моя|моё|мое)\s+любим(?:ая|ое)\s+еда(?:\s+это)?\s*(?:[:—-]\s*)?(.+)$",
            "Любимая еда: ",
            4,
        ),
        (
            "preference",
            "preference:response_style",
            r"(?:я\s+)?предпочитаю\s+(короткие|подробные|лаконичные)\s+ответы",
            "Предпочтительный стиль ответов: ",
            4,
        ),
    ]

    for category, key, pattern, prefix, importance in patterns:
        match = re.search(pattern, source_text, flags=re.IGNORECASE)
        if match:
            value = _clean_fact(match.group(1))
            if value:
                candidates.append({
                    "category": category,
                    "normalized_key": key,
                    "content": prefix + value,
                    "importance": importance,
                    "confidence": 1.0,
                    "source": "explicit_user_request" if explicit else "direct_statement",
                })
                return candidates

    if explicit:
        content = _clean_fact(explicit)
        if content:
            digest = hashlib.sha256(content.casefold().encode("utf-8")).hexdigest()
            candidates.append({
                "category": "explicit",
                "normalized_key": "explicit:" + digest,
                "content": content,
                "importance": 5,
                "confidence": 1.0,
                "source": "explicit_user_request",
            })
    return candidates


async def save_memory_candidates(
    client: httpx.AsyncClient, access_token: str, user_id: str, candidates: list[dict[str, Any]]
) -> int:
    """Upsert extracted facts by stable normalized_key, scoped to the verified user."""
    if not candidates:
        return 0
    url, anon_key = _config()
    headers = _rest_headers(anon_key, access_token)
    settings_response = await client.get(
        f"{url}/rest/v1/memory_settings",
        params={"select": "memory_enabled", "user_id": f"eq.{user_id}", "limit": "1"},
        headers=headers,
        timeout=httpx.Timeout(12.0, connect=5.0),
    )
    settings_response.raise_for_status()
    settings = settings_response.json()
    if settings and settings[0].get("memory_enabled") is False:
        return 0

    saved = 0

    for item in candidates:
        key = str(item["normalized_key"])
        payload = {
            "user_id": user_id,
            "category": item["category"],
            "content": item["content"],
            "normalized_key": key,
            "confidence": item["confidence"],
            "importance": item["importance"],
            "source": item["source"],
            "status": "active",
        }
        # The unique (user_id, normalized_key) index makes this a race-safe upsert.
        # PostgREST resolves concurrent inserts by updating the conflicting row.
        response = await client.post(
            f"{url}/rest/v1/user_memories",
            params={"on_conflict": "user_id,normalized_key"},
            headers=_rest_headers(
                anon_key,
                access_token,
                prefer="resolution=merge-duplicates,return=minimal",
            ),
            json=payload,
            timeout=httpx.Timeout(12.0, connect=5.0),
        )
        response.raise_for_status()

        # Verify the row is readable under this user's JWT before reporting success.
        verify_response = await client.get(
            f"{url}/rest/v1/user_memories",
            params={
                "select": "content",
                "user_id": f"eq.{user_id}",
                "normalized_key": f"eq.{key}",
                "status": "eq.active",
                "limit": "1",
            },
            headers=headers,
            timeout=httpx.Timeout(12.0, connect=5.0),
        )
        verify_response.raise_for_status()
        stored_rows = verify_response.json()
        if (
            isinstance(stored_rows, list)
            and stored_rows
            and stored_rows[0].get("content") == item["content"]
        ):
            saved += 1
    return saved


def explicit_memory_confirmation(content: str, saved: bool) -> str:
    """Return a server-authored status; never delegate persistence truth to the LLM."""
    if saved:
        return f"Запомнила: {content}. Факт сохранён в долгосрочной памяти."
    return (
        f"Не смогла подтвердить сохранение факта «{content}» в долгосрочную память. "
        "Не буду утверждать, что запомнила его."
    )


async def save_explicit_memory(
    client: httpx.AsyncClient, access_token: str, user_id: str, message: str
) -> bool:
    """Backward-compatible wrapper; now also captures safe direct preferences."""
    candidates = extract_memory_candidates(message)
    if not candidates:
        return False
    saved = await save_memory_candidates(client, access_token, user_id, candidates)
    return saved > 0
