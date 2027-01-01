"""Validate and curate teacher-generated FLAMER instruction examples.

This module never executes submitted code and never calls external providers.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
from collections import Counter
from pathlib import Path

CATEGORIES = {
    "coding", "debugging", "code_review", "testing",
    "architecture", "explanation", "algorithms",
}
CODE_LANGUAGES = {
    "python", "javascript", "typescript", "kotlin", "java",
    "rust", "go", "c", "cpp", "csharp", "sql",
}
REQUIRED = ("id", "teacher", "language", "category", "prompt", "response", "source", "license")
SECRET_PATTERNS = [
    re.compile(r"(?i)\b(api[_-]?key|secret|password|access[_-]?token)\s*[:=]\s*\S+"),
    re.compile(r"\bgh[pousr]_[A-Za-z0-9]{20,}\b"),
    re.compile(r"\bsk-[A-Za-z0-9_-]{20,}\b"),
    re.compile(r"(?i)-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----"),
]


def normalize(value: str) -> str:
    return " ".join(value.casefold().split())


def digest(value: str) -> str:
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


def inspect_record(item: object) -> tuple[dict | None, list[str]]:
    reasons: list[str] = []
    if not isinstance(item, dict):
        return None, ["record_not_object"]

    for field in REQUIRED:
        if not isinstance(item.get(field), str) or not item[field].strip():
            reasons.append(f"missing_or_invalid_{field}")

    if reasons:
        return None, reasons

    category = item["category"].strip().lower()
    language = item["language"].strip().lower()
    if category not in CATEGORIES:
        reasons.append("unsupported_category")
    if len(item["prompt"].strip()) < 12:
        reasons.append("prompt_too_short")
    if len(item["response"].strip()) < 20:
        reasons.append("response_too_short")
    if len(item["prompt"]) > 16000 or len(item["response"]) > 24000:
        reasons.append("text_too_long")

    combined = "\n".join(str(item.get(k, "")) for k in ("prompt", "response", "code", "tests"))
    if any(pattern.search(combined) for pattern in SECRET_PATTERNS):
        reasons.append("possible_secret")
    if "\x00" in combined:
        reasons.append("null_byte")

    code_language = language in CODE_LANGUAGES
    code = item.get("code", "")
    tests = item.get("tests", [])
    status = str(item.get("verification_status", "not_applicable")).lower()
    if code_language:
        if not isinstance(code, str) or len(code.strip()) < 8:
            reasons.append("code_missing_or_too_short")
        if not isinstance(tests, list) or not tests or not all(isinstance(t, str) and t.strip() for t in tests):
            reasons.append("tests_missing_or_invalid")
        if status != "passed":
            reasons.append("code_not_verified_in_sandbox")
    elif status not in {"not_applicable", "passed"}:
        reasons.append("invalid_verification_status")

    if item.get("source") != "teacher_generated":
        reasons.append("source_must_be_teacher_generated")
    if item.get("license_reviewed") is not True:
        reasons.append("license_not_reviewed")

    clean = dict(item)
    clean["category"] = category
    clean["language"] = language
    clean["prompt"] = item["prompt"].strip()
    clean["response"] = item["response"].strip()
    clean["teacher"] = item["teacher"].strip()
    clean["license"] = item["license"].strip()
    clean["attribution"] = str(item.get("attribution", "")).strip()
    return clean, reasons


def curate(input_path: Path, output_dir: Path, seed: int = 42) -> dict:
    if not input_path.is_file():
        raise FileNotFoundError(input_path)

    accepted: list[dict] = []
    rejected: list[dict] = []
    seen_ids: set[str] = set()
    seen_pairs: set[str] = set()
    counts = Counter()

    with input_path.open("r", encoding="utf-8") as handle:
        for line_no, raw in enumerate(handle, 1):
            if not raw.strip():
                continue
            counts["read"] += 1
            try:
                item = json.loads(raw)
            except json.JSONDecodeError:
                rejected.append({"line": line_no, "reasons": ["invalid_json"], "raw": raw.rstrip()})
                counts["rejected"] += 1
                continue

            clean, reasons = inspect_record(item)
            if clean is not None:
                item_id = clean["id"].strip()
                pair_hash = digest(normalize(clean["prompt"]) + "\n" + normalize(clean["response"]))
                if item_id in seen_ids:
                    reasons.append("duplicate_id")
                if pair_hash in seen_pairs:
                    reasons.append("duplicate_prompt_response")
                if not reasons:
                    seen_ids.add(item_id)
                    seen_pairs.add(pair_hash)
                    accepted.append(clean)
                else:
                    rejected.append({"line": line_no, "id": item_id, "reasons": sorted(set(reasons))})
            else:
                rejected.append({"line": line_no, "reasons": reasons})
            if reasons:
                counts["rejected"] += 1

    # Deterministic shuffle makes splits stable for a fixed input and seed.
    accepted.sort(key=lambda row: digest(f"{seed}:{row['id']}"))
    n = len(accepted)
    if n >= 3:
        n_test = max(1, round(n * 0.10))
        n_val = max(1, round(n * 0.10))
        if n_test + n_val >= n:
            n_test, n_val = 1, 1
    else:
        n_test = n_val = 0
    test_rows = accepted[:n_test]
    val_rows = accepted[n_test:n_test + n_val]
    train_rows = accepted[n_test + n_val:]

    # A prompt or response must not leak across splits.
    split_sets = {}
    for name, rows in (("train", train_rows), ("validation", val_rows), ("test", test_rows)):
        split_sets[name] = {
            digest(normalize(row["prompt"]) + "\n" + normalize(row["response"]))
            for row in rows
        }
    names = list(split_sets)
    for i, left in enumerate(names):
        for right in names[i + 1:]:
            if split_sets[left] & split_sets[right]:
                raise RuntimeError(f"Data leakage between {left} and {right}")

    output_dir.mkdir(parents=True, exist_ok=True)

    def write_split(name: str, rows: list[dict]) -> dict:
        path = output_dir / f"{name}.jsonl"
        with path.open("w", encoding="utf-8") as out:
            for row in rows:
                messages = [
                    {"role": "user", "content": row["prompt"]},
                    {"role": "assistant", "content": row["response"]},
                ]
                record = {
                    "id": row["id"],
                    "messages": messages,
                    "metadata": {
                        "teacher": row["teacher"],
                        "language": row["language"],
                        "category": row["category"],
                        "source": row["source"],
                        "license": row["license"],
                        "attribution": row.get("attribution", ""),
                    },
                }
                out.write(json.dumps(record, ensure_ascii=False) + "\n")
        return {"rows": len(rows), "sha256": digest(path.read_text(encoding="utf-8"))}

    split_reports = {
        "train": write_split("train", train_rows),
        "validation": write_split("validation", val_rows),
        "test": write_split("test", test_rows),
    }
    rejected_path = output_dir / "rejected.jsonl"
    rejected_path.write_text(
        "".join(json.dumps(row, ensure_ascii=False) + "\n" for row in rejected),
        encoding="utf-8",
    )
    report = {
        "input": str(input_path),
        "input_sha256": digest(input_path.read_text(encoding="utf-8")),
        "seed": seed,
        "read": counts["read"],
        "accepted": len(accepted),
        "rejected": len(rejected),
        "splits": split_reports,
        "accepted_by_category": dict(Counter(row["category"] for row in accepted)),
        "accepted_by_language": dict(Counter(row["language"] for row in accepted)),
        "note": "Accepted means schema and policy checks passed, not that correctness was independently proven.",
    }
    (output_dir / "report.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    return report


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()
    print(json.dumps(curate(args.input, args.output, args.seed), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
