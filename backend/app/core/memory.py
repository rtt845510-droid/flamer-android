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
            "limit": "12",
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
        "уместна; не выдумывай факты и не перечисляй память без необходимости.\n"
        + "\n".join(lines)
    )


def extract_explicit_memory(message: str) -> str | None:
    """Only save content the user explicitly asks FLAMER to remember."""
    match = re.search(
        r"(?:\bзапомни(?:\s+мне)?\s*(?:,?\s*(?:что|:))?|\bremember(?:\s+that)?\s*[:,]?)\s*(.{8,500})$",
        message.strip(),
        flags=re.IGNORECASE | re.DOTALL,
    )
    if not match:
        return None
    content = re.sub(r"\s+", " ", match.group(1)).strip(" .!\n\t")
    return content if len(content) >= 8 else None


async def save_explicit_memory(
    client: httpx.AsyncClient, access_token: str, user_id: str, message: str
) -> bool:
    content = extract_explicit_memory(message)
    if not content:
        return False
    url, anon_key = _config()
    normalized = hashlib.sha256(content.casefold().encode("utf-8")).hexdigest()
    response = await client.post(
        f"{url}/rest/v1/user_memories",
        headers=_rest_headers(anon_key, access_token, prefer="return=minimal"),
        json={
            "user_id": user_id,
            "category": "explicit",
            "content": content,
            "normalized_key": normalized,
            "confidence": 1.0,
            "importance": 5,
            "source": "explicit_user_request",
            "status": "active",
        },
        timeout=httpx.Timeout(12.0, connect=5.0),
    )
    response.raise_for_status()
    return True
