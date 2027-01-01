import json
import tempfile
import unittest
from pathlib import Path

from quality_judge import judge_file, score_record


class QualityJudgeTests(unittest.TestCase):
    def good_code(self):
        return {
            "id": "good", "language": "python", "category": "coding",
            "prompt": "Implement a function and explain the expected edge cases clearly.",
            "response": ("The function counts each item because the dictionary stores a running total. "
                         "For example, input values are processed once and the output contains counts. "
                         "This handles the empty input edge case and keeps the algorithm efficient."),
            "code": "def count_items(items):\n    result = {}\n    for item in items:\n        result[item] = result.get(item, 0) + 1\n    return result",
            "tests": ["assert count_items(['a','a']) == {'a': 2}", "assert count_items([]) == {}"],
            "verification_status": "passed", "license_reviewed": False,
        }

    def test_verified_code_can_be_candidate(self):
        result = score_record(self.good_code())
        self.assertEqual(result["quality_status"], "candidate")
        self.assertGreaterEqual(result["quality_score"], 75)

    def test_unverified_code_never_candidate(self):
        row = self.good_code()
        row["verification_status"] = "pending"
        result = score_record(row)
        self.assertEqual(result["quality_status"], "review")
        self.assertLessEqual(result["quality_score"], 59)

    def test_missing_code_is_not_candidate(self):
        row = self.good_code()
        row["code"] = ""
        result = score_record(row)
        self.assertNotEqual(result["quality_status"], "candidate")
        self.assertIn("code_missing_or_too_short", result["quality_reasons"])

    def test_non_object_rejected(self):
        self.assertEqual(score_record("bad")["quality_status"], "rejected")

    def test_file_marks_duplicate_and_preserves_gates(self):
        row = self.good_code()
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source, output = root / "input.jsonl", root / "scored.jsonl"
            source.write_text(json.dumps(row) + "\n" + json.dumps({**row, "id": "duplicate"}) + "\n", encoding="utf-8")
            report = judge_file(source, output)
            saved = [json.loads(line) for line in output.read_text(encoding="utf-8").splitlines()]
            self.assertEqual(report["records_scored"], 2)
            self.assertEqual(saved[0]["quality_status"], "candidate")
            self.assertEqual(saved[1]["quality_status"], "rejected")
            self.assertFalse(saved[0]["license_reviewed"])
            self.assertEqual(saved[0]["verification_status"], "passed")
            self.assertTrue((root / "quality_report.json").is_file())


if __name__ == "__main__":
    unittest.main()
