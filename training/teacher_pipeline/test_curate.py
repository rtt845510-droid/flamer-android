import json
import tempfile
import unittest
from pathlib import Path

from curate import curate, inspect_record


def valid_record(**updates):
    row = {
        "id": "sample-1",
        "teacher": "local/test-teacher-v1",
        "language": "python",
        "category": "debugging",
        "prompt": "Find and explain the bug in this function.",
        "response": "The function uses the wrong boundary condition. Change it and explain why.",
        "code": "def add(a, b): return a + b",
        "tests": ["assert add(2, 3) == 5"],
        "verification_status": "passed",
        "source": "teacher_generated",
        "license": "CC0-1.0",
        "license_reviewed": True,
    }
    row.update(updates)
    return row


class TeacherPipelineTests(unittest.TestCase):
    def test_accepts_verified_code_record(self):
        clean, reasons = inspect_record(valid_record())
        self.assertEqual(reasons, [])
        self.assertEqual(clean["language"], "python")

    def test_rejects_unverified_code(self):
        _, reasons = inspect_record(valid_record(verification_status="pending"))
        self.assertIn("code_not_verified_in_sandbox", reasons)

    def test_rejects_unreviewed_license(self):
        _, reasons = inspect_record(valid_record(license_reviewed=False))
        self.assertIn("license_not_reviewed", reasons)

    def test_rejects_possible_secret(self):
        row = valid_record(response="Use this api_key = supersecret123456789012345678")
        _, reasons = inspect_record(row)
        self.assertIn("possible_secret", reasons)

    def test_curates_and_splits_without_leakage(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "teacher.jsonl"
            rows = [
                valid_record(id=f"row-{i}", prompt=f"Explain this Python problem number {i}.")
                for i in range(12)
            ]
            source.write_text("".join(json.dumps(x) + "\n" for x in rows), encoding="utf-8")
            output = root / "out"
            report = curate(source, output, seed=7)
            self.assertEqual(report["accepted"], 12)
            self.assertEqual(report["rejected"], 0)
            self.assertEqual(report["splits"]["train"]["rows"], 10)
            self.assertEqual(report["splits"]["validation"]["rows"], 1)
            self.assertEqual(report["splits"]["test"]["rows"], 1)
            self.assertTrue((output / "rejected.jsonl").is_file())
            sample = json.loads((output / "train.jsonl").read_text(encoding="utf-8").splitlines()[0])
            self.assertEqual(sample["messages"][0]["role"], "user")
            self.assertEqual(sample["messages"][1]["role"], "assistant")

    def test_rejects_duplicates(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "dupes.jsonl"
            first = valid_record(id="a")
            second = valid_record(id="b")
            source.write_text(json.dumps(first) + "\n" + json.dumps(second) + "\n", encoding="utf-8")
            report = curate(source, root / "out")
            self.assertEqual(report["accepted"], 1)
            self.assertEqual(report["rejected"], 1)


if __name__ == "__main__":
    unittest.main()
