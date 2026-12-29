import unittest

from app.core.memory import extract_explicit_memory


class ExplicitMemoryTests(unittest.TestCase):
    def test_saves_only_explicit_remember_requests(self):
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

    def test_does_not_store_ordinary_messages(self):
        self.assertIsNone(extract_explicit_memory("Я предпочитаю короткие ответы"))
        self.assertIsNone(extract_explicit_memory("Привет, как дела?"))


if __name__ == "__main__":
    unittest.main()
