"""First-stage FLAMER orchestration: model routing and context preparation."""

from app.core.context import build_messages
from app.core.personality import build_personality_prompt


def resolve_model(selected: dict, model_catalog: list[dict], vision_model: str, has_images: bool) -> tuple[str, str]:
    """Choose the effective model and its accounting catalogue ID."""
    model_name = vision_model if has_images else selected["model"]
    effective = next((item for item in model_catalog if item["model"] == model_name), selected)
    return model_name, effective["id"]


def prepare_turn(history: list, user_content, personality_prompt: str | None = None) -> list[dict]:
    """Prepare model input without coupling it to a provider."""
    prompt = personality_prompt or build_personality_prompt()
    return build_messages(prompt, history, user_content)
