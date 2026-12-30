import json
import unittest
from unittest.mock import patch

import httpx

from app.core.memory import (
    extract_explicit_memory,
    extract_memory_candidates,
    explicit_memory_confirmation,
    save_memory_candidates,
)


class MemoryExtractionTests(unittest.TestCase):
    def test_saves_only_explicit_requests_in_generic_case(self):
        self.assertEqual(
            extract_explicit_memory("Запомни, что я предпочитаю короткие ответы"),
            "я предпочитаю короткие ответы",
        )

    def test_supports_colon_and_english(self):
        self.assertEqual(
            extract_explicit_memory("Запомни: мой проект называется FLAMER"),
            "мой проект называется FLAMER",
        )
        self.assertEqual(
            extract_explicit_memory("Remember that I prefer concise answers"),
            "I prefer concise answers",
        )

    def test_does_not_extract_generic_chat_as_explicit(self):
        self.assertIsNone(extract_explicit_memory("Я предпочитаю короткие ответы"))
        self.assertIsNone(extract_explicit_memory("Привет, как дела?"))

    def test_extracts_favorite_color_without_remember_keyword(self):
        result = extract_memory_candidates("Мой любимый цвет — оранжевый")
        self.assertEqual(len(result), 1)
        self.assertEqual(result[0]["normalized_key"], "preference:favorite_color")
        self.assertEqual(result[0]["content"], "Любимый цвет: оранжевый")
        self.assertEqual(result[0]["source"], "direct_statement")

    def test_explicit_favorite_color_uses_stable_key(self):
        result = extract_memory_candidates("Запомни: мой любимый цвет — оранжевый")
        self.assertEqual(len(result), 1)
        self.assertEqual(result[0]["normalized_key"], "preference:favorite_color")
        self.assertEqual(result[0]["source"], "explicit_user_request")

    def test_new_color_maps_to_same_key_for_update(self):
        old = extract_memory_candidates("Мой любимый цвет — оранжевый")[0]
        new = extract_memory_candidates("Мой любимый цвет — синий")[0]
        self.assertEqual(old["normalized_key"], new["normalized_key"])
        self.assertNotEqual(old["content"], new["content"])

    def test_extracts_favorite_food_with_feminine_possessive(self):
        result = extract_memory_candidates("Моя любимая еда — пицца")
        self.assertEqual(len(result), 1)
        self.assertEqual(result[0]["normalized_key"], "preference:favorite_food")
        self.assertEqual(result[0]["content"], "Любимая еда: пицца")

    def test_extracts_explicit_beverage_as_generic_memory(self):
        result = extract_memory_candidates("Запомни: мой любимый напиток — какао")
        self.assertEqual(len(result), 1)
        self.assertEqual(result[0]["category"], "explicit")
        self.assertEqual(result[0]["content"], "мой любимый напиток — какао")
        self.assertTrue(result[0]["normalized_key"].startswith("explicit:"))

    def test_confirmation_is_server_authored_and_truthful(self):
        success = explicit_memory_confirmation("мой любимый напиток — какао", True)
        failure = explicit_memory_confirmation("мой любимый напиток — какао", False)
        self.assertIn("сохранён", success)
        self.assertIn("Не смогла подтвердить", failure)
        self.assertIn("Не буду утверждать", failure)
        self.assertNotIn("Запомнила:", failure)
        self.assertNotIn("Факт сохранён в долгосрочной памяти", failure)

    def test_extracts_response_style_but_not_ambiguous_likes(self):
        result = extract_memory_candidates("Я предпочитаю короткие ответы")
        self.assertEqual(result[0]["normalized_key"], "preference:response_style")
        self.assertEqual(extract_memory_candidates("Мне нравится оранжевый"), [])


class MemoryUpsertTests(unittest.IsolatedAsyncioTestCase):
    async def test_save_uses_atomic_conflict_upsert(self):
        requests = []

        async def handler(request):
            requests.append(request)
            if request.url.path.endswith("/memory_settings"):
                return httpx.Response(200, json=[])
            if request.url.path.endswith("/user_memories") and request.method == "POST":
                return httpx.Response(201)
            if request.url.path.endswith("/user_memories") and request.method == "GET":
                return httpx.Response(200, json=[{"content": "Любимый цвет: оранжевый"}])
            return httpx.Response(404)

        candidate = extract_memory_candidates("Мой любимый цвет — оранжевый")
        with patch("app.core.memory._config", return_value=("https://supabase.test", "anon-key")):
            async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
                saved = await save_memory_candidates(client, "user-token", "user-123", candidate)

        self.assertEqual(saved, 1)
        upsert = next(request for request in requests if request.url.path.endswith("/user_memories") and request.method == "POST")
        self.assertEqual(upsert.method, "POST")
        self.assertEqual(upsert.url.params.get("on_conflict"), "user_id,normalized_key")
        self.assertIn("resolution=merge-duplicates", upsert.headers.get("prefer", ""))
        self.assertEqual(upsert.headers.get("authorization"), "Bearer user-token")
        self.assertEqual(upsert.headers.get("apikey"), "anon-key")
        payload = json.loads(upsert.content)
        self.assertEqual(payload["user_id"], "user-123")
        self.assertEqual(payload["normalized_key"], "preference:favorite_color")
        verification = next(
            request for request in requests
            if request.url.path.endswith("/user_memories") and request.method == "GET"
        )
        self.assertEqual(verification.url.params.get("user_id"), "eq.user-123")
        self.assertEqual(verification.url.params.get("normalized_key"), "eq.preference:favorite_color")

    async def test_upsert_without_readback_is_not_reported_as_saved(self):
        async def handler(request):
            if request.url.path.endswith("/memory_settings"):
                return httpx.Response(200, json=[])
            if request.url.path.endswith("/user_memories") and request.method == "POST":
                return httpx.Response(201)
            if request.url.path.endswith("/user_memories") and request.method == "GET":
                return httpx.Response(200, json=[])
            return httpx.Response(404)

        candidate = extract_memory_candidates("Запомни: мой любимый напиток — какао")
        with patch("app.core.memory._config", return_value=("https://supabase.test", "anon-key")):
            async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
                saved = await save_memory_candidates(client, "user-token", "user-123", candidate)

        self.assertEqual(saved, 0)


if __name__ == "__main__":
    unittest.main()
