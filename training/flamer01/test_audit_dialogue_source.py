import json
import tempfile
import unittest
from pathlib import Path

from audit_dialogue_source import audit


class SourceAuditTests(unittest.TestCase):
    def test_counts_duplicates_and_contact_data(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "train.jsonl"
            rows = [
                {"id": 1, "question": "Как работает Python?", "answer": "Это язык программирования.", "language": "Russian", "category": "Coding"},
                {"id": 2, "question": "Как работает Python?", "answer": "Это язык программирования.", "language": "Russian", "category": "Coding"},
                {"id": 3, "question": "Напиши на test@example.com", "answer": "Хорошо, напишу.", "language": "Russian", "category": "General"},
            ]
            path.write_text("".join(json.dumps(row, ensure_ascii=False) + "\\n" for row in rows), encoding="utf-8")
            report = audit(path)
            self.assertEqual(report["counts"]["json_objects"], 3)
            self.assertEqual(report["counts"]["duplicate_qa_pairs"], 1)
            self.assertEqual(report["counts"]["repeated_questions"], 1)
            self.assertEqual(report["counts"]["possible_contact_data_rows"], 1)
            self.assertFalse(report["training_approval"])


if __name__ == "__main__":
    unittest.main()
