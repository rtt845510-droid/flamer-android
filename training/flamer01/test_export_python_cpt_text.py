"""Tests for the Python-only CPT export."""
import json
import tempfile
import unittest
from pathlib import Path

from export_python_cpt_text import export_python_cpt


def row(record_id, path, split, text):
    return {
        "id": record_id, "path": path, "split": split, "text": text,
        "license": "MIT", "category": "code", "redistributable": True,
        "source_id": "test", "source_url": "https://github.com/example/repo",
        "repository": "example/repo", "language": "Python",
    }


class PythonCPTExportTests(unittest.TestCase):
    def test_only_python_files_are_exported_and_manifests_are_preserved(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source, output = root / "source", root / "output"
            source.mkdir()
            rows = [
                row("py-train", "src/main.py", "train",
                    "def add(a, b):\\n    # add two numbers safely\\n    return a + b\\n"),
                row("js-train", "src/main.js", "train",
                    "function add(a, b) { return a + b; } // example code\\n"),
                row("py-val", "tests/test_math.PY", "validation",
                    "def test_add():\\n    # check two numbers safely\\n    assert 1 + 1 == 2\\n"),
                row("java-val", "src/Main.java", "validation",
                    "class Main { int add() { return 2; } } // example code\\n"),
            ]
            for split in ("train", "validation"):
                with (source / f"{split}.jsonl").open("w", encoding="utf-8") as handle:
                    for item in rows:
                        if item["split"] == split:
                            handle.write(json.dumps(item) + "\\n")
            report = export_python_cpt(source, output)
            self.assertEqual(report["output_records"], {"train": 1, "validation": 1})
            self.assertEqual(report["source_filter"]["path_extension"], ".py")
            train = (output / "train.txt").read_text(encoding="utf-8")
            self.assertIn("def add(a, b):", train)
            manifest = (output / "train_manifest.jsonl").read_text(encoding="utf-8")
            self.assertIn('"path":"src/main.py"', manifest)
            self.assertFalse(report["training_approval"])
            self.assertEqual(report["license_review_status"], "pending_human_review")


if __name__ == "__main__":
    unittest.main()
