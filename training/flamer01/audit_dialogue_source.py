"""Audit JSONL dialogue/instruction datasets without exposing their text."""
from __future__ import annotations

import argparse
import hashlib
import json
import re
from collections import Counter
from pathlib import Path

EMAIL_RE = re.compile(r"\\b[\\w.+-]+@[\\w.-]+\\.[A-Za-z]{2,}\\b")
PHONE_RE = re.compile(r"(?<!\\w)(?:\\+?\\d[\\d ()-]{7,}\\d)(?!\\w)")


def digest(value: str) -> str:
    return hashlib.sha256(value.casefold().encode("utf-8")).hexdigest()


def summarize(values: list[int]) -> dict:
    if not values:
        return {"min": 0, "median": 0, "mean": 0, "p95": 0, "max": 0}
    ordered = sorted(values)
    return {
        "min": ordered[0],
        "median": ordered[len(ordered) // 2],
        "mean": round(sum(ordered) / len(ordered), 2),
        "p95": ordered[min(len(ordered) - 1, int((len(ordered) - 1) * 0.95))],
        "max": ordered[-1],
    }


def canonical_language(value: object) -> str:
    value = str(value or "missing").strip()
    return {"ru": "Russian", "en": "English"}.get(value.casefold(), value or "missing")


def audit(path: Path) -> dict:
    if not path.is_file():
        raise FileNotFoundError(path)
    languages, categories, sources, licenses = Counter(), Counter(), Counter(), Counter()
    cross = Counter()
    ids, pairs, questions = set(), set(), set()
    q_lengths, a_lengths = [], []
    counts = Counter()
    with path.open("r", encoding="utf-8") as stream:
        for line_no, raw in enumerate(stream, 1):
            if not raw.strip():
                counts["blank_lines"] += 1
                continue
            counts["nonblank_lines"] += 1
            try:
                row = json.loads(raw)
            except json.JSONDecodeError:
                counts["invalid_json"] += 1
                continue
            if not isinstance(row, dict):
                counts["non_object_rows"] += 1
                continue
            counts["json_objects"] += 1
            required_aliases = (
                ("id",), ("question", "prompt"), ("answer", "response"),
                ("language", "lang"), ("category",),
            )
            if any(not any(key in row for key in aliases) for aliases in required_aliases):
                counts["rows_missing_required_fields"] += 1

            language = canonical_language(row.get("language", row.get("lang")))
            category = str(row.get("category", "missing")).strip() or "missing"
            languages[language] += 1
            categories[category] += 1
            cross[(language, category)] += 1
            sources[str(row.get("source", "missing"))] += 1
            licenses[str(row.get("license", "missing"))] += 1

            question_value = row.get("question", row.get("prompt", ""))
            answer_value = row.get("answer", row.get("response", ""))
            question = " ".join(question_value.split()) if isinstance(question_value, str) else ""
            answer = " ".join(answer_value.split()) if isinstance(answer_value, str) else ""
            if len(question) < 3 or len(answer) < 3:
                counts["short_or_empty_qa"] += 1
            q_lengths.append(len(question))
            a_lengths.append(len(answer))
            if "id" in row:
                key = str(row["id"])
                if key in ids:
                    counts["duplicate_ids"] += 1
                ids.add(key)
            pair = digest(question + "\\n" + answer)
            if pair in pairs:
                counts["duplicate_qa_pairs"] += 1
            pairs.add(pair)
            qkey = digest(question)
            if qkey in questions:
                counts["repeated_questions"] += 1
            questions.add(qkey)
            if EMAIL_RE.search(question + " " + answer) or PHONE_RE.search(question + " " + answer):
                counts["possible_contact_data_rows"] += 1
            quality_note = str(row.get("quality_note", ""))
            if quality_note:
                counts["rows_with_quality_notes"] += 1

    return {
        "source_file": path.name,
        "source_bytes": path.stat().st_size,
        "source_sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
        "counts": dict(sorted(counts.items())),
        "language_distribution": dict(languages.most_common()),
        "category_distribution": dict(categories.most_common()),
        "source_distribution": dict(sources.most_common()),
        "license_distribution": dict(licenses.most_common()),
        "language_category_cross_tab": {
            f"{language} / {category}": count
            for (language, category), count in sorted(cross.items())
        },
        "question_character_lengths": summarize(q_lengths),
        "answer_character_lengths": summarize(a_lengths),
        "limitations": [
            "This is a structural and lexical audit, not a factual or semantic quality review.",
            "Contact-data detection is heuristic and cannot establish that all personal data was removed.",
            "Dataset-card license claims and provenance have not been independently legally verified.",
            "Template-generated examples may be fluent but repetitive or shallow.",
        ],
        "license_review_status": "pending_manual_review",
        "training_approval": False,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    report = audit(args.input)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\\n", encoding="utf-8")
    print(json.dumps({
        "counts": report["counts"],
        "language_distribution": report["language_distribution"],
        "category_distribution": report["category_distribution"],
        "source_distribution": report["source_distribution"],
        "license_distribution": report["license_distribution"],
        "training_approval": False,
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
