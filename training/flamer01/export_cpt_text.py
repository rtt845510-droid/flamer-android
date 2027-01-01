"""Export license-filtered CPT code documents as lossless plain-text splits.

This is a review candidate, not legal approval or a model-training command.
"""
import argparse
import hashlib
import json
import re
from collections import Counter
from pathlib import Path

ALLOWED_LICENSES = {
    "Apache-2.0", "MIT", "BSD-2-Clause", "BSD-3-Clause",
    "ISC", "CC0-1.0", "Unlicense",
}
ALLOWED_CATEGORIES = {"code", "ru_technical_code_text"}
EMAIL_RE = re.compile(r"\b[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}\b")
PHONE_RE = re.compile(r"(?<!\w)(?:\+?\d[\d ()-]{7,}\d)(?!\w)")
SECRET_RE = re.compile(r"(?i)(api[_-]?key|secret|password|token)\s*[:=]\s*\S{8,}")


def read_jsonl(path):
    rows = []
    with path.open("r", encoding="utf-8") as handle:
        for line_no, raw in enumerate(handle, 1):
            if not raw.strip():
                continue
            try:
                row = json.loads(raw)
            except json.JSONDecodeError as exc:
                raise ValueError(f"Invalid JSON in {path} line {line_no}: {exc.msg}") from exc
            if not isinstance(row, dict):
                raise ValueError(f"Non-object record in {path} line {line_no}")
            rows.append(row)
    return rows


def export_cpt(input_dir, output_dir):
    source = {
        "train": input_dir / "train.jsonl",
        "validation": input_dir / "validation.jsonl",
    }
    for path in source.values():
        if not path.is_file():
            raise FileNotFoundError(path)

    raw = {split: read_jsonl(path) for split, path in source.items()}
    validation_hashes = {
        hashlib.sha256(str(row.get("text", "")).casefold().encode("utf-8")).hexdigest()
        for row in raw["validation"]
    }
    stats = Counter()
    accepted = {"train": [], "validation": []}
    seen = {"train": set(), "validation": set()}

    for split, rows in raw.items():
        for row in rows:
            stats[f"read_{split}"] += 1
            if row.get("redistributable") is not True:
                stats["skipped_not_redistributable"] += 1
                continue
            license_name = str(row.get("license") or "missing")
            if license_name not in ALLOWED_LICENSES:
                stats[f"skipped_license_{license_name}"] += 1
                continue
            category = str(row.get("category") or "")
            if category not in ALLOWED_CATEGORIES:
                stats[f"skipped_category_{category or 'missing'}"] += 1
                continue
            text = row.get("text")
            if not isinstance(text, str) or len(text.strip()) < 40:
                stats["skipped_short_or_missing_text"] += 1
                continue
            text = text.replace("\x00", " ").replace("\r\n", "\n").replace("\r", "\n").strip()
            if EMAIL_RE.search(text) or PHONE_RE.search(text):
                stats["skipped_possible_contact_data"] += 1
                continue
            if SECRET_RE.search(text):
                stats["skipped_possible_secret_data"] += 1
                continue
            digest = hashlib.sha256(text.casefold().encode("utf-8")).hexdigest()
            if split == "train" and digest in validation_hashes:
                stats["cross_split_duplicates_excluded_from_train"] += 1
                continue
            if digest in seen[split]:
                stats["duplicate_documents"] += 1
                continue
            seen[split].add(digest)
            accepted[split].append((text, {
                "id": str(row.get("id") or digest[:16]),
                "sha256": digest,
                "license": license_name,
                "source_id": str(row.get("source_id") or "unknown"),
                "source_url": str(row.get("source_url") or ""),
                "repository": str(row.get("repository") or ""),
                "path": str(row.get("path") or ""),
                "language": str(row.get("language") or "unknown"),
                "category": category,
                "split": split,
            }))
            stats[f"kept_{split}"] += 1
            stats[f"license_{license_name}"] += 1
            stats[f"language_{row.get('language') or 'unknown'}"] += 1
            stats[f"extension_{Path(str(row.get('path') or '')).suffix.lower() or '[none]'}"] += 1

    if not accepted["train"] or not accepted["validation"]:
        raise ValueError("Both splits need at least one document after license and quality filters")

    output_dir.mkdir(parents=True, exist_ok=True)
    file_hashes = {}
    for split, documents in accepted.items():
        text_path = output_dir / f"{split}.txt"
        manifest_path = output_dir / f"{split}_manifest.jsonl"
        # Whole source files remain intact; only document boundaries are added.
        text_path.write_text("\n\n".join(text for text, _ in documents) + "\n", encoding="utf-8")
        with manifest_path.open("w", encoding="utf-8") as handle:
            for _, metadata in documents:
                handle.write(json.dumps(metadata, ensure_ascii=False, separators=(",", ":")) + "\n")
        file_hashes[split] = {
            "text_sha256": hashlib.sha256(text_path.read_bytes()).hexdigest(),
            "manifest_sha256": hashlib.sha256(manifest_path.read_bytes()).hexdigest(),
        }

    report = {
        "source_dataset": "sup2ch/ru-en-code-curriculum",
        "source_configuration": "cpt",
        "source_url": "https://huggingface.co/datasets/sup2ch/ru-en-code-curriculum",
        "allowed_licenses": sorted(ALLOWED_LICENSES),
        "allowed_categories": sorted(ALLOWED_CATEGORIES),
        "excluded_licenses_require_separate_review": ["CC-BY-SA-3.0/GFDL"],
        "counts": dict(sorted(stats.items())),
        "output_records": {split: len(rows) for split, rows in accepted.items()},
        "output_sha256": file_hashes,
        "attribution": "Per-record source URL, repository, path and license are preserved in *_manifest.jsonl.",
        "training_approval": False,
        "license_review_status": "pending_human_review",
        "note": "Permissive-license allowlist is a conservative engineering filter, not legal advice or proof of rights.",
    }
    (output_dir / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True, help="Curated CPT directory with train.jsonl and validation.jsonl")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    report = export_cpt(args.input, args.output)
    print(json.dumps({
        "output_records": report["output_records"],
        "counts": report["counts"],
        "training_approval": report["training_approval"],
        "report": str(args.output / "report.json"),
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
