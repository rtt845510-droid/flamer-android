import json
import tempfile
import unittest
from pathlib import Path

from dataset_evaluator import audit_dataset, jaccard


class DatasetEvaluatorTests(unittest.TestCase):
    def test_jaccard(self):
        self.assertAlmostEqual(jaccard({"a", "b"}, {"b", "c"}), 1 / 3)

    def test_detects_duplicates_conflicts_and_gates(self):
        rows = [
            {"id": "same", "language": "python", "category": "coding", "prompt": "Explain the algorithm and its edge cases.", "response": "Answer one with enough explanation.", "verification_status": "passed", "license_reviewed": True, "teacher": "teacher-a"},
            {"id": "same", "language": "python", "category": "coding", "prompt": "Explain the algorithm and its edge cases.", "response": "A different answer for the same prompt.", "verification_status": "pending", "license_reviewed": False, "teacher": "teacher-b"},
        ]
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source, report_path, findings_path = root / "data.jsonl", root / "report.json", root / "findings.jsonl"
            source.write_text("".join(json.dumps(row) + "\n" for row in rows), encoding="utf-8")
            report = audit_dataset(source, report_path, findings_path)
            self.assertEqual(report["records"], 2)
            self.assertEqual(report["checks"]["duplicate_ids"], 1)
            self.assertEqual(report["checks"]["conflicting_prompt_groups"], 1)
            self.assertEqual(report["checks"]["unverified_code_records"], 1)
            self.assertEqual(report["readiness"]["status"], "needs_review")
            self.assertTrue(report_path.is_file())
            self.assertTrue(findings_path.is_file())

    def test_invalid_json_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "data.jsonl"
            source.write_text("{bad json}\n", encoding="utf-8")
            report = audit_dataset(source, root / "report.json", root / "findings.jsonl")
            self.assertEqual(report["invalid_records"], 1)
            self.assertEqual(report["records"], 0)

    def test_threshold_validation(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "data.jsonl"
            source.write_text("", encoding="utf-8")
            with self.assertRaises(ValueError):
                audit_dataset(source, root / "report.json", root / "findings.jsonl", 0.2)

    def test_clean_records_still_not_claimed_training_ready(self):
        row = {"id": "1", "language": "general", "category": "explanation",
               "prompt": "Explain a concept with useful context.", "response": "A detailed explanation.",
               "verification_status": "not_applicable", "license_reviewed": True, "teacher": "teacher-a"}
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "data.jsonl"
            source.write_text(json.dumps(row) + "\n", encoding="utf-8")
            report = audit_dataset(source, root / "report.json", root / "findings.jsonl")
            self.assertEqual(report["readiness"]["status"], "clean_for_human_review")
            self.assertIn("Human review remains mandatory", report["readiness"]["note"])

    def test_detects_split_leakage(self):
        base = {"language": "general", "category": "explanation", "response": "A useful detailed answer.",
                "verification_status": "not_applicable", "license_reviewed": True, "teacher": "teacher-a"}
        rows = [
            {**base, "id": "a", "prompt": "Explain a shared prompt in detail.", "split": "train"},
            {**base, "id": "b", "prompt": "Explain a shared prompt in detail.", "split": "test"},
        ]
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "data.jsonl"
            source.write_text("".join(json.dumps(row) + "\\n" for row in rows), encoding="utf-8")
            report = audit_dataset(source, root / "report.json", root / "findings.jsonl")
            self.assertEqual(report["checks"]["split_leakage_prompt_groups"], 1)
            findings = (root / "findings.jsonl").read_text(encoding="utf-8")
            self.assertIn("split_leakage_prompt", findings)


if __name__ == "__main__":
    unittest.main()
