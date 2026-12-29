import unittest

from app.core.context import build_messages
from app.core.groq import GroqRuntime
from app.core.orchestrator import resolve_model, prepare_turn
from app.core.personality import build_personality_prompt


class CoreArchitectureTests(unittest.TestCase):
    def test_personality_is_provider_independent_and_memory_aware(self):
        prompt = build_personality_prompt()
        self.assertIn("FLAMER", prompt)
        self.assertIn("долгосрочную память", prompt)
        self.assertIn("Не выдумывай воспоминания", prompt)

    def test_context_is_bounded_to_latest_twelve_messages(self):
        history = [
            {"role": "user" if i % 2 == 0 else "assistant", "content": f"message-{i}"}
            for i in range(16)
        ]
        messages = build_messages("system", history, "current")
        self.assertEqual(len(messages), 14)
        self.assertEqual(messages[1]["content"], "message-4")
        self.assertEqual(messages[-1], {"role": "user", "content": "current"})

    def test_context_preserves_multimodal_user_content(self):
        image_content = [
            {"type": "text", "text": "Describe this"},
            {"type": "image_url", "image_url": {"url": "data:image/png;base64,AA=="}},
        ]
        messages = prepare_turn([], image_content)
        self.assertEqual(messages[-1]["content"], image_content)

    def test_image_request_routes_to_vision_model(self):
        catalog = [
            {"id": "text-model", "model": "text-v1"},
            {"id": "vision-model", "model": "vision-v1"},
        ]
        self.assertEqual(resolve_model(catalog[0], catalog, "vision-v1", True), ("vision-v1", "vision-model"))

    def test_text_request_keeps_selected_model(self):
        catalog = [{"id": "text-model", "model": "text-v1"}]
        self.assertEqual(resolve_model(catalog[0], catalog, "vision-v1", False), ("text-v1", "text-model"))

    def test_groq_runtime_builds_payload_and_extracts_reply(self):
        runtime = GroqRuntime()
        payload = runtime.build_payload("model-v1", [{"role": "user", "content": "hi"}], "high")
        self.assertEqual(payload["max_completion_tokens"], 4096)
        self.assertEqual(runtime.extract_reply({"choices": [{"message": {"content": " hello "}}]}), "hello")

    def test_groq_runtime_rejects_empty_response(self):
        with self.assertRaises(ValueError):
            GroqRuntime().extract_reply({"choices": [{"message": {"content": ""}}]})


if __name__ == "__main__":
    unittest.main()
