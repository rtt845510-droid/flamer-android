"""Create a Python-only CPT candidate using the shared conservative exporter."""
import argparse
import json
import tempfile
from pathlib import Path

from export_cpt_text import export_cpt, read_jsonl


def export_python_cpt(input_dir, output_dir):
    input_dir = Path(input_dir)
    output_dir = Path(output_dir)
    with tempfile.TemporaryDirectory() as tmp:
        filtered = Path(tmp)
        for split in ("train", "validation"):
            rows = read_jsonl(input_dir / f"{split}.jsonl")
            python_rows = [
                row for row in rows
                if Path(str(row.get("path") or "")).suffix.lower() == ".py"
            ]
            with (filtered / f"{split}.jsonl").open("w", encoding="utf-8") as handle:
                for row in python_rows:
                    handle.write(json.dumps(row, ensure_ascii=False) + "\\n")
        report = export_cpt(filtered, output_dir)
    report["source_filter"] = {"path_extension": ".py", "case_insensitive": True}
    report["training_approval"] = False
    report["license_review_status"] = "pending_human_review"
    (output_dir / "report.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\\n",
        encoding="utf-8",
    )
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    report = export_python_cpt(args.input, args.output)
    print(json.dumps({
        "output_records": report["output_records"],
        "training_approval": report["training_approval"],
        "report": str(args.output / "report.json"),
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
