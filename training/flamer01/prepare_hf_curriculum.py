"""Download and curate the SFT and CPT splits of sup2ch/ru-en-code-curriculum.

Only Russian records explicitly marked redistributable are exported. The
upstream train and validation splits are preserved; reserve is never merged.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import urllib.request
from collections import Counter
from pathlib import Path

DATASET = "sup2ch/ru-en-code-curriculum"
PARQUET_API = f"https://huggingface.co/api/datasets/{DATASET}/parquet"
SOURCE_URL = f"https://huggingface.co/datasets/{DATASET}"
EMAIL_RE = re.compile(r"\b[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}\b")
PHONE_RE = re.compile(r"(?<!\w)(?:\+?\d[\d ()-]{7,}\d)(?!\w)")
SECRET_RE = re.compile(r"(?i)(api[_-]?key|secret|password|token)\s*[:=]\s*\S{8,}")


def canonical_language(value):
    value = str(value or "").strip().casefold()
    return {"ru": "Russian", "russian": "Russian", "en": "English", "english": "English"}.get(value, value or "missing")


def validate_messages(value):
    if not isinstance(value, list) or len(value) < 2:
        return None
    messages = []
    for item in value:
        if not isinstance(item, dict):
            return None
        role = str(item.get("role", "")).strip().lower()
        content = item.get("content")
        if role not in {"system", "user", "assistant"} or not isinstance(content, str):
            return None
        content = content.replace("\x00", " ").strip()
        if not content:
            return None
        messages.append({"role": role, "content": content})
    if not any(m["role"] == "user" for m in messages):
        return None
    if not any(m["role"] == "assistant" for m in messages):
        return None
    if messages[-1]["role"] != "assistant":
        return None
    return messages


def canonical_messages(messages):
    return json.dumps(messages, ensure_ascii=False, sort_keys=True, separators=(",", ":")).casefold()


def prepare_records(records, output_dir):
    accepted = {"train": [], "validation": []}
    stats = Counter()
    seen_by_split = {"train": set(), "validation": set()}
    candidates = []

    for row in records:
        stats["rows_read"] += 1
        if not isinstance(row, dict):
            stats["invalid_rows"] += 1
            continue
        split = str(row.get("split", row.get("source_split", ""))).strip().lower()
        if split not in accepted:
            stats["skipped_non_target_split"] += 1
            continue
        if canonical_language(row.get("language")) != "Russian":
            stats["skipped_language"] += 1
            continue
        if row.get("redistributable") is not True:
            stats["skipped_not_redistributable"] += 1
            continue
        messages = validate_messages(row.get("messages"))
        if messages is None:
            stats["invalid_messages"] += 1
            continue

        all_text = "\n".join(m["content"] for m in messages)
        if EMAIL_RE.search(all_text) or PHONE_RE.search(all_text):
            stats["possible_contact_data"] += 1
            continue
        if SECRET_RE.search(all_text):
            stats["possible_secret_data"] += 1
            continue

        key = hashlib.sha256(canonical_messages(messages).encode("utf-8")).hexdigest()
        candidates.append((split, key, row, messages, all_text))

    validation_keys = {key for split, key, *_ in candidates if split == "validation"}
    for split, key, row, messages, all_text in candidates:
        if split == "train" and key in validation_keys:
            stats["cross_split_duplicates_excluded_from_train"] += 1
            continue
        if key in seen_by_split[split]:
            stats["duplicate_messages"] += 1
            continue
        seen_by_split[split].add(key)

        record = {
            "id": str(row.get("record_id") or row.get("id") or key[:16]),
            "messages": messages,
            "language": "Russian",
            "task_family": str(row.get("task_family") or "unknown"),
            "operation": str(row.get("operation") or "unknown"),
            "source_id": str(row.get("source_id") or "unknown"),
            "source_url": str(row.get("source_url") or ""),
            "license": str(row.get("license") or "missing"),
            "redistributable": True,
            "split": split,
            "quality_scores": row.get("quality_scores") if isinstance(row.get("quality_scores"), dict) else {},
            "verification": row.get("verification") if isinstance(row.get("verification"), dict) else {},
        }
        accepted[split].append(record)
        stats[f"kept_{split}"] += 1
        stats[f"task_{record['task_family']}"] += 1
        stats[f"license_{record['license']}"] += 1
        stats[f"source_{record['source_id']}"] += 1
        if any((chr(96) * 3) in m["content"] for m in messages):
            stats["records_with_code_fences"] += 1
        if any(re.search(r"(?m)^\s*(def |class |function |import |from |const |let |SELECT\b|git diff)", m["content"]) for m in messages):
            stats["records_with_code_like_content"] += 1

    if not accepted["train"] or not accepted["validation"]:
        raise ValueError("Both Russian train and validation splits must contain eligible records")

    output_dir.mkdir(parents=True, exist_ok=True)
    file_hashes = {}
    for split, rows in accepted.items():
        path = output_dir / f"{split}.jsonl"
        with path.open("w", encoding="utf-8") as handle:
            for row in rows:
                handle.write(json.dumps(row, ensure_ascii=False, separators=(",", ":")) + "\n")
        file_hashes[split] = hashlib.sha256(path.read_bytes()).hexdigest()

    report = {
        "dataset": DATASET,
        "source_url": SOURCE_URL,
        "configuration": "sft",
        "source_splits_used": ["train", "validation"],
        "reserve_split_used": False,
        "filters": {
            "language": "Russian",
            "redistributable": True,
            "messages": "valid user/assistant conversation ending with assistant",
            "contact_data_and_secret_scan": "heuristic",
        },
        "counts": dict(sorted(stats.items())),
        "output_records": {split: len(rows) for split, rows in accepted.items()},
        "output_sha256": file_hashes,
        "license_policy": "Record-level license preserved; no blanket license or legal approval inferred.",
        "code_verification": "Upstream code execution is not guaranteed; verification metadata preserved.",
        "training_approval": False,
    }
    (output_dir / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return report


def fetch_parquet_records(cache_dir, config="sft"):
    try:
        import pyarrow.parquet as pq
    except ImportError as exc:
        raise RuntimeError("Install pyarrow to read the Hugging Face Parquet files") from exc

    request = urllib.request.Request(PARQUET_API, headers={"User-Agent": "FLAMER-dataset-audit/1.0"})
    with urllib.request.urlopen(request, timeout=60) as response:
        payload = json.loads(response.read().decode("utf-8"))

    files = payload.get("parquet_files", [])
    selected = [item for item in files if item.get("config") == config and item.get("split") in {"train", "validation"}]
    if not selected:
        config_payload = payload.get(config, {})
        selected = [
            {"split": split, "url": url}
            for split in ("train", "validation")
            for url in config_payload.get(split, [])
        ]
    if not selected:
        raise RuntimeError(f"Hugging Face Parquet API returned no {config} train/validation files")

    cache_dir.mkdir(parents=True, exist_ok=True)
    records = []
    downloaded = []
    for index, item in enumerate(selected):
        split = item["split"]
        url = item.get("url")
        if not url:
            continue
        target = cache_dir / f"{config}_{split}_{index}.parquet"
        request = urllib.request.Request(url, headers={"User-Agent": "FLAMER-dataset-audit/1.0"})
        with urllib.request.urlopen(request, timeout=180) as response, target.open("wb") as handle:
            while True:
                chunk = response.read(1024 * 1024)
                if not chunk:
                    break
                handle.write(chunk)
        table = pq.read_table(target)
        batch = table.to_pylist()
        for row in batch:
            row["split"] = split
            records.append(row)
        downloaded.append({
            "split": split,
            "url": url,
            "bytes": target.stat().st_size,
            "sha256": hashlib.sha256(target.read_bytes()).hexdigest(),
            "rows": len(batch),
        })
    if not records:
        raise RuntimeError("No Parquet rows were downloaded")
    return records, downloaded



def prepare_cpt_records(records, output_dir):
    """Prepare repository-backed, redistributable code documents for CPT."""
    accepted = {"train": [], "validation": []}
    stats = Counter()
    seen = {"train": set(), "validation": set()}
    candidates = []

    for row in records:
        stats["rows_read"] += 1
        if not isinstance(row, dict):
            stats["invalid_rows"] += 1
            continue
        split = str(row.get("split", row.get("source_split", ""))).strip().lower()
        if split not in accepted:
            stats["skipped_non_target_split"] += 1
            continue
        if row.get("redistributable") is not True:
            stats["skipped_not_redistributable"] += 1
            continue
        repository = str(row.get("repository") or "").strip()
        path = str(row.get("path") or "").strip()
        text = row.get("text")
        if not repository or not path or not isinstance(text, str) or len(text.strip()) < 40:
            stats["skipped_not_repository_code"] += 1
            continue
        text = text.replace("\\x00", " ").strip()
        if EMAIL_RE.search(text) or PHONE_RE.search(text):
            stats["possible_contact_data"] += 1
            continue
        if SECRET_RE.search(text):
            stats["possible_secret_data"] += 1
            continue
        key = hashlib.sha256(text.casefold().encode("utf-8")).hexdigest()
        candidates.append((split, key, row, text, repository, path))

    validation_keys = {key for split, key, *_ in candidates if split == "validation"}
    for split, key, row, text, repository, path in candidates:
        if split == "train" and key in validation_keys:
            stats["cross_split_duplicates_excluded_from_train"] += 1
            continue
        if key in seen[split]:
            stats["duplicate_documents"] += 1
            continue
        seen[split].add(key)
        record = {
            "id": str(row.get("record_id") or row.get("id") or key[:16]),
            "text": text,
            "language": str(row.get("language") or "unknown"),
            "category": str(row.get("category") or "code"),
            "source_id": str(row.get("source_id") or "unknown"),
            "source_url": str(row.get("source_url") or ""),
            "repository": repository,
            "path": path,
            "license": str(row.get("license") or "missing"),
            "redistributable": True,
            "split": split,
            "document_tokens": row.get("document_tokens") or row.get("token_count_approx"),
        }
        accepted[split].append(record)
        stats[f"kept_{split}"] += 1
        stats[f"language_{record['language']}"] += 1
        stats[f"category_{record['category']}"] += 1
        stats[f"license_{record['license']}"] += 1
        stats[f"source_{record['source_id']}"] += 1
        stats[f"extension_{Path(path).suffix.lower() or '[none]'}"] += 1

    if not accepted["train"] or not accepted["validation"]:
        raise ValueError("Both CPT train and validation splits must contain eligible repository code")

    output_dir.mkdir(parents=True, exist_ok=True)
    file_hashes = {}
    for split, rows in accepted.items():
        path = output_dir / f"{split}.jsonl"
        with path.open("w", encoding="utf-8") as handle:
            for row in rows:
                handle.write(json.dumps(row, ensure_ascii=False, separators=(",", ":")) + "\n")
        file_hashes[split] = hashlib.sha256(path.read_bytes()).hexdigest()

    report = {
        "dataset": DATASET,
        "source_url": SOURCE_URL,
        "configuration": "cpt",
        "source_splits_used": ["train", "validation"],
        "reserve_split_used": False,
        "filters": {
            "redistributable": True,
            "repository_and_path_required": True,
            "text_minimum_characters": 40,
            "contact_data_and_secret_scan": "heuristic",
        },
        "counts": dict(sorted(stats.items())),
        "output_records": {split: len(rows) for split, rows in accepted.items()},
        "output_sha256": file_hashes,
        "license_policy": "Record-level license preserved; no blanket license or legal approval inferred.",
        "training_approval": False,
    }
    (output_dir / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=Path("data/processed/ru_en_code_curriculum"))
    parser.add_argument("--cache", type=Path, default=Path("data/raw/ru_en_code_curriculum"))
    args = parser.parse_args()
    sft_records, sft_downloads = fetch_parquet_records(args.cache / "sft", "sft")
    sft_report = prepare_records(sft_records, args.output / "sft")
    sft_report["downloaded_parquet"] = sft_downloads
    (args.output / "sft" / "report.json").write_text(json.dumps(sft_report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    cpt_records, cpt_downloads = fetch_parquet_records(args.cache / "cpt", "cpt")
    cpt_report = prepare_cpt_records(cpt_records, args.output / "cpt")
    cpt_report["downloaded_parquet"] = cpt_downloads
    (args.output / "cpt" / "report.json").write_text(json.dumps(cpt_report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    print(json.dumps({
        "sft_output_records": sft_report["output_records"],
        "sft_task_counts": {k: v for k, v in sft_report["counts"].items() if k.startswith("task_")},
        "cpt_output_records": cpt_report["output_records"],
        "cpt_code_categories": {k: v for k, v in cpt_report["counts"].items() if k.startswith("category_")},
        "training_approval": False,
        "reports": [str(args.output / "sft" / "report.json"), str(args.output / "cpt" / "report.json")],
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
