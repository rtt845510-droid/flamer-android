"""Tests for JSONL dialogue intake."""
import json
import tempfile
import unittest
from pathlib import Path

from prepare_dialogue_jsonl import prepare


class DialogueIntakeTests(unittest.TestCase):
    def test_russian_filter_dedup_split_and_report(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "sample.jsonl"
            rows = [
                {"id": 1, "question": "Как работает Python?", "answer": "Python выполняет код.", "language": "Russian"},
                {"id": 2, "question": "Что такое SQL?", "answer": "Язык запросов к базе данных.", "language": "Russian"},
                {"id": 3, "question": "How does Python work?", "answer": "It executes code.", "language": "English"},
                {"id": 4, "question": "Как работает Python?", "answer": "Python выполняет код.", "language": "Russian"},
                {"id": 5, "question": "Напиши мне на test@example.com", "answer": "Хорошо, напишу.", "language": "Russian"},
            ]
            source.write_text("".join(json.dumps(row, ensure_ascii=False) + "\\n" for row in rows), encoding="utf-8")
            output = root / "processed"
            stats = prepare(source, output, validation_fraction=0.5)
            self.assertEqual(stats["read"], 5)
            self.assertEqual(stats["kept"], 2)
            self.assertEqual(stats["skipped_language"], 1)
            self.assertEqual(stats["skipped_duplicate"], 1)
            self.assertEqual(stats["skipped_possible_personal_data"], 1)
            train = (output / "train.txt").read_text(encoding="utf-8")
            validation = (output / "validation.txt").read_text(encoding="utf-8")
            self.assertIn("Пользователь:", train + validation)
            self.assertIn("Ассистент:", train + validation)
            self.assertTrue(train.strip())
            self.assertTrue(validation.strip())
            self.assertTrue((output / "intake_report.json").is_file())

    def test_accepts_ru_prompt_response_schema(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "humanity.jsonl"
            rows = [
                {"id": "a", "lang": "ru", "category": "coding", "prompt": "Как проверить функцию?", "response": "Напиши unit-тесты и проверь граничные случаи."},
                {"id": "b", "lang": "ru", "category": "explain", "prompt": "Что такое API?", "response": "API — это интерфейс для взаимодействия программ."},
                {"id": "c", "lang": "en", "category": "coding", "prompt": "How to test a function?", "response": "Write unit tests and check edge cases."},
            ]
            source.write_text("".join(json.dumps(row, ensure_ascii=False) + "\\n" for row in rows), encoding="utf-8")
            output = root / "processed"
            stats = prepare(source, output, language="Russian", validation_fraction=0.5, source_url="test-source")
            self.assertEqual(stats["read"], 3)
            self.assertEqual(stats["kept"], 2)
            self.assertEqual(stats["skipped_language"], 1)
            self.assertEqual(stats["source"], "test-source")
            combined = (output / "train.txt").read_text(encoding="utf-8") + (output / "validation.txt").read_text(encoding="utf-8")
            self.assertIn("Как проверить функцию?", combined)
            self.assertIn("Напиши unit-тесты", combined)

    def test_rejects_bad_json(self):
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp) / "bad.jsonl"
            source.write_text("{bad json}\\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                prepare(source, Path(tmp) / "out")


if __name__ == "__main__":
    unittest.main()
