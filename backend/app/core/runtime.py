"""Provider-neutral contract for model runtimes."""

from typing import Protocol


class ModelRuntime(Protocol):
    """Minimal adapter contract; the Core must not depend on provider details."""

    def build_payload(self, model: str, messages: list[dict], reasoning_effort: str) -> dict:
        ...

    def extract_reply(self, response_data: dict) -> str:
        ...


def output_token_limit(reasoning_effort: str) -> int:
    return {"low": 2048, "medium": 3072, "high": 4096}.get(reasoning_effort, 2048)
