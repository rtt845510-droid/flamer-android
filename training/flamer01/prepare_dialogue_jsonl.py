"""Prepare SonexaAI dialogue/instruction JSONL corpora for FLAMER 0.1.

Supports both question/answer/language and prompt/response/lang schemas.
"""
import argparse
import hashlib
import json
import re
from pathlib import Path

DEFAULT_SOURCE_URL = "https://huggingface.co/datasets/SonexaAI/Small-Life-Dataset-ru-eng"
EMAIL_RE = re.compile(r"\\b[\\w.+-]+@[\\w.-]+\\.[A-Za-z]{2,}\\b")
PHONE_RE = re.compile(r"(?<!\\w)(?:\\+?\\d[\\d ()-]{7,}\\d)(?!\\w)")


def normalize(value):
    if not isinstance(value, str):
        return ""
    return " ".join(value.replace("\\x00", " ").split())


def canonical_language(value):
    value = normalize(value).casefold()
    return {"ru": "russian", "en": "english"}.get(value, value)


def is_private_data_suspect(text):
    return bool(EMAIL_RE.search(text) or PHONE_RE.search(text))


def prepare(input_path, output_dir, language="Russian", validation_fraction=0.05, source_url=DEFAULT_SOURCE_URL):
    if not 0 < validation_fraction < 1:
        raise ValueError("validation_fraction must be between 0 and 1")
    if not input_path.is_file():
        raise FileNotFoundError(input_path)

    seen = set()
    rows = []
    stats = {
        "read": 0, "kept": 0, "skipped_language": 0,
        "skipped_invalid": 0, "skipped_duplicate": 0,
        "skipped_possible_personal_data": 0,
    }

    with input_path.open("r", encoding="utf-8") as handle:
        for line_number, raw in enumerate(handle, 1):
            if not raw.strip():
                continue
            stats["read"] += 1
            try:
                item = json.loads(raw)
            except json.JSONDecodeError as exc:
                raise ValueError(f"Invalid JSON on line {line_number}: {exc.msg}") from exc
            if not isinstance(item, dict):
                stats["skipped_invalid"] += 1
                continue

            row_language = canonical_language(item.get("language", item.get("lang", "")))
            wanted = canonical_language(language)
            if wanted != "all" and row_language != wanted:
                stats["skipped_language"] += 1
                continue

            question = normalize(item.get("question", item.get("prompt")))
            answer = normalize(item.get("answer", item.get("response")))
            if len(question) < 3 or len(answer) < 3:
                stats["skipped_invalid"] += 1
                continue

            combined = question + "\\n" + answer
            if is_private_data_suspect(combined):
                stats["skipped_possible_personal_data"] += 1
                continue

            digest = hashlib.sha256(combined.casefold().encode("utf-8")).hexdigest()
            if digest in seen:
                stats["skipped_duplicate"] += 1
                continue
            seen.add(digest)

            record_id = str(item.get("id", line_number))
            sort_key = hashlib.sha256((record_id + "\\0" + digest).encode("utf-8")).hexdigest()
            rows.append((sort_key, f"Пользователь: {question}\\nАссистент: {answer}\\n"))

    rows.sort(key=lambda row: row[0])
    if len(rows) < 2:
        raise ValueError("At least two valid unique dialogues are required")

    validation_count = max(1, min(len(rows) - 1, round(len(rows) * validation_fraction)))
    validation_rows, train_rows = rows[:validation_count], rows[validation_count:]
    output_dir.mkdir(parents=True, exist_ok=True)
    train_path, validation_path = output_dir / "train.txt", output_dir / "validation.txt"
    train_path.write_text("\\n".join(row[1].rstrip() for row in train_rows) + "\\n", encoding="utf-8")
    validation_path.write_text("\\n".join(row[1].rstrip() for row in validation_rows) + "\\n", encoding="utf-8")

    stats.update({
        "kept": len(rows),
        "train_dialogues": len(train_rows),
        "validation_dialogues": len(validation_rows),
        "language_filter": language,
        "source": source_url,
        "input_sha256": hashlib.sha256(input_path.read_bytes()).hexdigest(),
        "train_sha256": hashlib.sha256(train_path.read_bytes()).hexdigest(),
        "validation_sha256": hashlib.sha256(validation_path.read_bytes()).hexdigest(),
    })
    (output_dir / "intake_report.json").write_text(json.dumps(stats, ensure_ascii=False, indent=2) + "\\n", encoding="utf-8")
    return stats


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True, help="Local JSONL file")
    parser.add_argument("--output", type=Path, default=Path("data/processed"))
    parser.add_argument("--language", choices=("Russian", "English", "all"), default="Russian")
    parser.add_argument("--validation-fraction", type=float, default=0.05)
    parser.add_argument("--source-url", default=DEFAULT_SOURCE_URL)
    args = parser.parse_args()
    stats = prepare(args.input, args.output, args.language, args.validation_fraction, args.source_url)
    print(json.dumps(stats, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
