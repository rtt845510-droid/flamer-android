"""Unit tests for the record-level license-aware HF curriculum intake."""
import tempfile
import unittest
from pathlib import Path

from prepare_hf_curriculum import prepare_records


def row(record_id, split="train", language="ru", redistributable=True, text="Напиши функцию сортировки."):
    return {
        "record_id": record_id,
        "split": split,
        "language": language,
        "redistributable": redistributable,
        "task_family": "repository_code_change",
        "operation": "patch",
        "source_id": "test_source",
        "source_url": "https://example.test/source",
        "license": "Apache-2.0",
        "messages": [
            {"role": "user", "content": text},
            {"role": "assistant", "content": "Вот решение с тестами."},
        ],
        "quality_scores": {"overall": 0.9},
        "verification": {"execution": "not_executed"},
    }


class HFCurriculumIntakeTests(unittest.TestCase):
    def test_filters_language_license_and_preserves_splits(self):
        rows = [
            row("a", "train"),
            row("b", "validation", text="Объясни сложность алгоритма."),
            row("c", "train", language="en"),
            row("d", "train", redistributable=False),
            row("e", "reserve"),
        ]
        with tempfile.TemporaryDirectory() as tmp:
            report = prepare_records(rows, Path(tmp))
            self.assertEqual(report["output_records"], {"train": 1, "validation": 1})
            self.assertEqual(report["counts"]["skipped_language"], 1)
            self.assertEqual(report["counts"]["skipped_not_redistributable"], 1)
            self.assertEqual(report["counts"]["skipped_non_target_split"], 1)
            train = (Path(tmp) / "train.jsonl").read_text(encoding="utf-8")
            validation = (Path(tmp) / "validation.jsonl").read_text(encoding="utf-8")
            self.assertIn('"split":"train"', train)
            self.assertIn('"split":"validation"', validation)
            self.assertNotIn("Объясни сложность", train)
            self.assertNotIn("Напиши функцию", validation)

    def test_excludes_train_record_leaking_into_validation(self):
        same = row("same")
        validation = row("same-val", "validation")
        with tempfile.TemporaryDirectory() as tmp:
            report = prepare_records([same, row("unique", text="Объясни сложность алгоритма."), validation], Path(tmp))
            self.assertEqual(report["output_records"], {"train": 1, "validation": 1})
            self.assertEqual(report["counts"]["cross_split_duplicates_excluded_from_train"], 1)

    def test_rejects_bad_messages_and_contact_data(self):
        bad = row("bad")
        bad["messages"] = [{"role": "user", "content": "only user"}]
        pii = row("pii", text="Мой email test@example.com")
        with tempfile.TemporaryDirectory() as tmp:
            report = prepare_records([row("train-ok", text="Объясни работу словаря."), bad, pii, row("ok", "validation")], Path(tmp))
            self.assertEqual(report["counts"]["invalid_messages"], 1)
            self.assertEqual(report["counts"]["possible_contact_data"], 1)
            self.assertEqual(report["output_records"]["validation"], 1)

    def test_preserves_record_level_license_and_verification(self):
        with tempfile.TemporaryDirectory() as tmp:
            prepare_records([row("a", text="Напиши функцию сортировки."), row("b", "validation", text="Объясни сложность алгоритма.")], Path(tmp))
            content = (Path(tmp) / "train.jsonl").read_text(encoding="utf-8")
            self.assertIn('"license":"Apache-2.0"', content)
            self.assertIn('"execution":"not_executed"', content)


if __name__ == "__main__":
    unittest.main()
