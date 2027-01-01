"""Dataset-level audit for FLAMER teacher examples.

Deterministic, dependency-free audit. It does not infer truth, execute code,
call models, change records, or approve data for training.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
from collections import Counter, defaultdict
from pathlib import Path
from typing import Any

WORD_RE = re.compile(r"[a-zа-яё0-9_]+", re.IGNORECASE)
CODE_LANGUAGES = {"python", "javascript", "typescript", "kotlin", "java", "rust", "go", "c", "cpp", "csharp", "sql"}


def normalize(value: Any) -> str:
    if not isinstance(value, str):
        return ""
    return " ".join(value.casefold().split())


def fingerprint(value: str) -> str:
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


def tokens(value: str) -> set[str]:
    return set(WORD_RE.findall(normalize(value)))


def jaccard(left: set[str], right: set[str]) -> float:
    union = left | right
    return len(left & right) / len(union) if union else 1.0


def load_jsonl(path: Path) -> tuple[list[dict], list[dict]]:
    records, invalid = [], []
    with path.open("r", encoding="utf-8") as handle:
        for line_no, raw in enumerate(handle, 1):
            if not raw.strip():
                continue
            try:
                item = json.loads(raw)
            except json.JSONDecodeError:
                invalid.append({"line": line_no, "reason": "invalid_json"})
                continue
            if not isinstance(item, dict):
                invalid.append({"line": line_no, "reason": "record_not_object"})
                continue
            records.append({"line": line_no, "record": item})
    return records, invalid


def audit_dataset(input_path: Path, report_path: Path, findings_path: Path,
                  near_duplicate_threshold: float = 0.92) -> dict:
    if not 0.5 <= near_duplicate_threshold <= 1:
        raise ValueError("near_duplicate_threshold must be between 0.5 and 1")
    if not input_path.is_file():
        raise FileNotFoundError(input_path)

    entries, invalid = load_jsonl(input_path)
    ids, prompts, pairs, prompt_responses = defaultdict(list), defaultdict(list), defaultdict(list), defaultdict(set)
    prompt_splits, pair_splits = defaultdict(set), defaultdict(set)
    languages, categories, teachers, statuses, licenses, splits = (Counter() for _ in range(6))
    findings: list[dict] = []
    record_findings: dict[int, set[str]] = defaultdict(set)
    prompt_token_sets: list[tuple[int, set[str]]] = []
    verified_code = unverified_code = license_reviewed = quality_candidates = 0

    def add(line: int, code: str, detail: str = "") -> None:
        record_findings[line].add(code)
        findings.append({"line": line, "finding": code, "detail": detail})

    for entry in entries:
        line, row = entry["line"], entry["record"]
        item_id = normalize(row.get("id"))
        prompt = normalize(row.get("prompt"))
        response = normalize(row.get("response"))
        language = normalize(row.get("language")) or "unknown"
        category = normalize(row.get("category")) or "unknown"
        teacher = normalize(row.get("teacher")) or "unknown"
        verification = normalize(row.get("verification_status")) or "missing"
        license_name = normalize(row.get("license")) or "missing"
        split = normalize(row.get("split")) or normalize(row.get("dataset_split")) or "unspecified"

        languages[language] += 1
        categories[category] += 1
        teachers[teacher] += 1
        statuses[verification] += 1
        licenses[license_name] += 1
        splits[split] += 1

        if not item_id:
            add(line, "missing_id")
        else:
            ids[item_id].append(line)
        if not prompt:
            add(line, "missing_prompt")
        else:
            prompts[prompt].append(line)
            prompt_token_sets.append((line, tokens(prompt)))
        if not response:
            add(line, "missing_response")
        if prompt and response:
            key = fingerprint(prompt + "\n" + response)
            pairs[key].append(line)
            prompt_responses[prompt].add(response)
            if split != "unspecified":
                pair_splits[key].add(split)
        if prompt and split != "unspecified":
            prompt_splits[prompt].add(split)

        is_code = language in CODE_LANGUAGES or category in {
            "coding", "debugging", "code_review", "testing", "architecture", "algorithms"
        }
        if is_code:
            if verification == "passed":
                verified_code += 1
            else:
                unverified_code += 1
                add(line, "code_not_verified")
        if row.get("license_reviewed") is True:
            license_reviewed += 1
        else:
            add(line, "license_not_reviewed")
        if normalize(row.get("quality_status")) == "candidate":
            quality_candidates += 1
        elif row.get("quality_status") and normalize(row.get("quality_status")) in {"review", "rejected"}:
            add(line, "quality_not_candidate", normalize(row.get("quality_status")))

        if split != "unspecified":
            if split not in {"train", "training", "validation", "val", "test", "testing"}:
                add(line, "unknown_split_label", split)

    # Build split membership in a separate pass so all records are accounted for.
    for entry in entries:
        row = entry["record"]
        prompt = normalize(row.get("prompt"))
        response = normalize(row.get("response"))
        split = normalize(row.get("split")) or normalize(row.get("dataset_split")) or "unspecified"
        if split == "unspecified" or not prompt:
            continue
        prompt_splits[prompt].add(split)
        if response:
            pair_splits[fingerprint(prompt + "\\n" + response)].add(split)

    for value, lines in ids.items():
        if len(lines) > 1:
            for line in lines:
                add(line, "duplicate_id", f"same id also occurs on lines {lines}")

    for value, lines in prompts.items():
        if len(lines) > 1:
            responses = prompt_responses[value]
            if len(responses) == 1:
                for line in lines:
                    add(line, "duplicate_prompt", f"prompt repeated on lines {lines}")
            else:
                for line in lines:
                    add(line, "conflicting_answers_same_prompt",
                        f"same normalized prompt has {len(responses)} distinct responses; manual adjudication required")

    for key, lines in pairs.items():
        if len(lines) > 1:
            for line in lines:
                add(line, "duplicate_prompt_response", f"duplicate pair on lines {lines}")
        if len(pair_splits[key]) > 1:
            for line in lines:
                add(line, "split_leakage_duplicate_pair", f"same prompt/response appears across splits: {sorted(pair_splits[key])}")
    for prompt, split_names in prompt_splits.items():
        if len(split_names) > 1:
            for line in prompts[prompt]:
                add(line, "split_leakage_prompt", f"same prompt appears across splits: {sorted(split_names)}")

    # Bounded pairwise near-duplicate scan. This is intentionally lexical, not semantic.
    near_pairs = []
    if len(prompt_token_sets) <= 5000:
        for index, (line_a, tokens_a) in enumerate(prompt_token_sets):
            for line_b, tokens_b in prompt_token_sets[index + 1:]:
                if not tokens_a or not tokens_b or tokens_a == tokens_b:
                    continue
                similarity = jaccard(tokens_a, tokens_b)
                if similarity >= near_duplicate_threshold:
                    near_pairs.append({"lines": [line_a, line_b], "jaccard": round(similarity, 4)})
                    add(line_a, "near_duplicate_prompt", f"similar to line {line_b}; Jaccard={similarity:.3f}")
                    add(line_b, "near_duplicate_prompt", f"similar to line {line_a}; Jaccard={similarity:.3f}")
    else:
        findings.append({"line": 0, "finding": "near_duplicate_scan_skipped",
                         "detail": "more than 5000 records; pairwise scan is disabled to avoid quadratic cost"})

    total = len(entries)
    def distribution(counter: Counter) -> dict:
        return dict(sorted(counter.items(), key=lambda item: (-item[1], item[0])))

    flagged_lines = []
    for entry in entries:
        line = entry["line"]
        codes = sorted(record_findings.get(line, set()))
        if codes:
            flagged_lines.append({"line": line, "id": entry["record"].get("id"),
                                  "findings": codes})

    report = {
        "input": str(input_path),
        "input_sha256": fingerprint(input_path.read_text(encoding="utf-8")),
        "records": total,
        "invalid_records": len(invalid),
        "invalid": invalid,
        "distributions": {
            "language": distribution(languages),
            "category": distribution(categories),
            "teacher": distribution(teachers),
            "verification_status": distribution(statuses),
            "license": distribution(licenses),
            "split": distribution(splits),
        },
        "checks": {
            "duplicate_ids": sum(1 for lines in ids.values() if len(lines) > 1),
            "duplicate_prompts": sum(1 for lines in prompts.values() if len(lines) > 1),
            "conflicting_prompt_groups": sum(1 for value in prompts if len(prompt_responses[value]) > 1),
            "duplicate_prompt_response_groups": sum(1 for lines in pairs.values() if len(lines) > 1),
            "split_leakage_prompt_groups": sum(1 for split_names in prompt_splits.values() if len(split_names) > 1),
            "split_leakage_pair_groups": sum(1 for split_names in pair_splits.values() if len(split_names) > 1),
            "near_duplicate_prompt_pairs": len(near_pairs),
            "verified_code_records": verified_code,
            "unverified_code_records": unverified_code,
            "license_reviewed_records": license_reviewed,
            "quality_candidate_records": quality_candidates,
            "flagged_records": len(flagged_lines),
        },
        "near_duplicate_examples": near_pairs[:200],
        "flagged_records": flagged_lines,
        "readiness": {
            "status": "needs_review" if invalid or flagged_lines or unverified_code or license_reviewed < total else "clean_for_human_review",
            "note": "A clean audit is not proof of correctness, safety, license compatibility or training readiness. Human review remains mandatory.",
        },
        "limitations": [
            "Contradictions are only flagged when normalized prompts match exactly and responses differ.",
            "Near-duplicate detection uses token Jaccard similarity; it is lexical, not semantic.",
            "The evaluator does not compare factual truth, execute code, or call AI models.",
            "Split leakage can only be checked when split labels are present in the input.",
        ],
    }
    report_path.parent.mkdir(parents=True, exist_ok=True)
    findings_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    findings_path.write_text("".join(json.dumps(item, ensure_ascii=False) + "\n" for item in findings),
                             encoding="utf-8")
    return report


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--report", type=Path, default=Path("data/teacher/dataset_report.json"))
    parser.add_argument("--findings", type=Path, default=Path("data/teacher/dataset_findings.jsonl"))
    parser.add_argument("--near-duplicate-threshold", type=float, default=0.92)
    args = parser.parse_args()
    report = audit_dataset(args.input, args.report, args.findings, args.near_duplicate_threshold)
    print(json.dumps({"records": report["records"], "checks": report["checks"],
                      "readiness": report["readiness"]}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
