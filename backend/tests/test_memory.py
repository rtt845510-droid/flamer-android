import unittest

from app.core.memory import extract_explicit_memory, extract_memory_candidates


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

    def test_extracts_response_style_but_not_ambiguous_likes(self):
        result = extract_memory_candidates("Я предпочитаю короткие ответы")
        self.assertEqual(result[0]["normalized_key"], "preference:response_style")
        self.assertEqual(extract_memory_candidates("Мне нравится оранжевый"), [])


if __name__ == "__main__":
    unittest.main()
