import json
import tempfile
import unittest
from pathlib import Path

from generate_tasks import Teacher, collect, make_tasks


class FakeTeacher:
    name = "fake:test"

    def answer(self, prompt):
        return json.dumps({"response": "Count characters in each run.", "code": "def run_length_encode(text): return []"})


class BrokenTeacher:
    name = "fake:broken"

    def answer(self, prompt):
        return "not json"


class GeneratorTests(unittest.TestCase):
    def test_make_tasks_is_deterministic(self):
        self.assertEqual(
            [x.title for x in make_tasks(8, 7)],
            [x.title for x in make_tasks(8, 7)],
        )

    def test_make_tasks_rejects_zero(self):
        with self.assertRaises(ValueError):
            make_tasks(0)

    def test_collect_marks_answers_unverified_and_unreviewed(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "raw.jsonl"
            report = collect(make_tasks(1), [FakeTeacher()], path)
            self.assertEqual(report["records_written"], 1)
            row = json.loads(path.read_text(encoding="utf-8").splitlines()[0])
            self.assertEqual(row["verification_status"], "pending")
            self.assertFalse(row["license_reviewed"])
            self.assertEqual(row["source"], "teacher_generated")

    def test_bad_teacher_output_is_reported_not_written(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "raw.jsonl"
            report = collect(make_tasks(1), [BrokenTeacher()], path)
            self.assertEqual(report["records_written"], 0)
            self.assertEqual(len(report["failures"]), 1)
            self.assertEqual(path.read_text(encoding="utf-8"), "")


if __name__ == "__main__":
    unittest.main()
