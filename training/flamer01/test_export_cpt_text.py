"""Tests for license-filtered CPT text export."""
import json
import tempfile
import unittest
from pathlib import Path

from export_cpt_text import export_cpt


def record(record_id, text, license_name="MIT", category="code", split="train"):
    return {
        "id": record_id,
        "text": text,
        "license": license_name,
        "category": category,
        "source_id": "commitpackft",
        "source_url": "https://github.com/example/repo/commit/abc",
        "repository": "example/repo",
        "path": "src/main.py",
        "language": "code",
        "redistributable": True,
        "split": split,
    }


class CPTTextExportTests(unittest.TestCase):
    def test_exports_whole_documents_and_preserves_manifest(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source, output = root / "source", root / "output"
            source.mkdir()
            rows = [
                record("a", "def add(a, b):\n    # return the sum of two numeric values\n    return a + b\n"),
                record("b", "class User:\n    def __init__(self, name):\n        # preserve the supplied user name\n        self.name = name\n", split="validation"),
            ]
            for split in ("train", "validation"):
                with (source / f"{split}.jsonl").open("w", encoding="utf-8") as handle:
                    for row in rows:
                        if row["split"] == split:
                            handle.write(json.dumps(row, ensure_ascii=False) + "\n")
            report = export_cpt(source, output)
            self.assertEqual(report["output_records"], {"train": 1, "validation": 1})
            train = (output / "train.txt").read_text(encoding="utf-8")
            self.assertIn("def add(a, b):\n    # return the sum of two numeric values\n    return a + b", train)
            manifest = (output / "train_manifest.jsonl").read_text(encoding="utf-8")
            self.assertIn('"license":"MIT"', manifest)
            self.assertIn('"repository":"example/repo"', manifest)
            self.assertFalse(report["training_approval"])

    def test_excludes_sharealike_and_non_code_categories(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source, output = root / "source", root / "output"
            source.mkdir()
            rows = [
                record("a", "def add(a, b):\n    # return the sum of two numeric values\n    return a + b\n"),
                record("b", "def wiki(x):\n    return x\n", license_name="CC-BY-SA-3.0/GFDL"),
                record("c", "A long technical paragraph with enough characters.", category="ru_general_technical"),
                record("d", "def multiply(a, b):\n    # return the product of two numeric values\n    return a * b\n", split="validation"),
            ]
            for split in ("train", "validation"):
                with (source / f"{split}.jsonl").open("w", encoding="utf-8") as handle:
                    for row in rows:
                        if row["split"] == split:
                            handle.write(json.dumps(row, ensure_ascii=False) + "\n")
            report = export_cpt(source, output)
            self.assertEqual(report["output_records"], {"train": 1, "validation": 1})
            self.assertEqual(report["counts"]["skipped_license_CC-BY-SA-3.0/GFDL"], 1)
            self.assertEqual(report["counts"]["skipped_category_ru_general_technical"], 1)

    def test_rejects_bad_jsonl(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "source"
            source.mkdir()
            (source / "train.jsonl").write_text("{bad json}\n", encoding="utf-8")
            (source / "validation.jsonl").write_text("", encoding="utf-8")
            with self.assertRaises(ValueError):
                export_cpt(source, root / "output")


if __name__ == "__main__":
    unittest.main()
