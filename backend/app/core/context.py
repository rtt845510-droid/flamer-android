"""Conversation context assembly for the FLAMER AI Core."""

from typing import Any, Iterable

MAX_HISTORY_MESSAGES = 12
MAX_HISTORY_CHARS = 4000


def _field(item: Any, name: str, default: Any = None) -> Any:
    if isinstance(item, dict):
        return item.get(name, default)
    return getattr(item, name, default)


def build_messages(system_prompt: str, history: Iterable[Any], user_content: Any) -> list[dict]:
    """Build provider-neutral chat messages from a bounded conversation window."""
    messages = [{"role": "system", "content": system_prompt}]
    recent = list(history)[-MAX_HISTORY_MESSAGES:]

    for item in recent:
        role = _field(item, "role")
        content = _field(item, "content")
        if role not in ("user", "assistant") or not isinstance(content, str):
            continue
        content = content.strip()
        if content:
            messages.append({"role": role, "content": content[-MAX_HISTORY_CHARS:]})

    messages.append({"role": "user", "content": user_content})
    return messages
