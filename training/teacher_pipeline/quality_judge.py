"""Conservative, deterministic quality triage for teacher-generated examples.

This is a transparent heuristic filter, not an LLM judge or proof of correctness.
It makes no network calls, executes no code, and never changes verification/license fields.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
from collections import defaultdict
from pathlib import Path
from typing import Any

WORD_RE = re.compile(r"[A-Za-zА-Яа-яЁё0-9_]+")
CODE_CATEGORIES = {"coding", "debugging", "code_review", "testing", "architecture", "algorithms"}
GENERIC_FILLER = {
    "todo", "тут ваш код", "your code here", "implementation goes here",
    "as an ai", "как искусственный интеллект",
}


def norm(value: str) -> str:
    return " ".join(value.casefold().split())


def sha(value: str) -> str:
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


def score_record(record: Any) -> dict:
    if not isinstance(record, dict):
        return {"quality_score": 0, "quality_status": "rejected",
                "quality_reasons": ["record_not_object"], "quality_checks": {}}

    response = record.get("response") if isinstance(record.get("response"), str) else ""
    prompt = record.get("prompt") if isinstance(record.get("prompt"), str) else ""
    code = record.get("code") if isinstance(record.get("code"), str) else ""
    tests = record.get("tests") if isinstance(record.get("tests"), list) else []
    language = str(record.get("language", "")).casefold()
    category = str(record.get("category", "")).casefold()
    is_code = language in {"python", "javascript", "typescript", "kotlin", "java", "rust", "go", "c", "cpp", "csharp", "sql"} or category in CODE_CATEGORIES

    words = WORD_RE.findall(response)
    sentences = [part.strip() for part in re.split(r"(?<=[.!?。！？])\s+", response) if part.strip()]
    explanation_score = min(25, len(words) // 8)
    if len(sentences) >= 2:
        explanation_score = min(25, explanation_score + 4)
    if len(words) < 8:
        explanation_score = 0

    specificity = 0
    response_norm = norm(response)
    if any(token in response_norm for token in ("because", "therefore", "complexity", "edge case", "потому", "поэтому", "сложност", "граничн")):
        specificity += 7
    if any(token in response_norm for token in ("example", "пример", "input", "вход", "output", "выход")):
        specificity += 5
    if len(set(w.casefold() for w in words)) >= 18:
        specificity += 5
    specificity = min(17, specificity)

    code_score = 0
    verification_score = 0
    test_score = 0
    reasons = []
    if is_code:
        if len(code.strip()) >= 12:
            code_score = 15
        else:
            reasons.append("code_missing_or_too_short")
        if record.get("verification_status") == "passed":
            verification_score = 25
        else:
            reasons.append("code_not_sandbox_verified")
        valid_tests = [t for t in tests if isinstance(t, str) and t.strip()]
        test_score = min(10, len(valid_tests) * 3)
        if not valid_tests:
            reasons.append("tests_missing")
    else:
        code_score = 15
        verification_score = 25
        test_score = 10

    prompt_score = 8 if len(prompt.strip()) >= 30 else 0
    if not prompt_score:
        reasons.append("prompt_context_thin")
    response_score = 0
    if len(words) >= 25:
        response_score = 10
    elif len(words) >= 12:
        response_score = 6
    else:
        reasons.append("response_too_short")

    filler = any(term in response_norm for term in GENERIC_FILLER)
    if filler:
        reasons.append("generic_or_placeholder_text")
    score = explanation_score + specificity + code_score + verification_score + test_score + prompt_score + response_score
    if filler:
        score = max(0, score - 25)
    score = min(100, score)

    if is_code and record.get("verification_status") != "passed":
        status = "review"
        score = min(score, 59)
    elif score >= 75:
        status = "candidate"
    elif score >= 45:
        status = "review"
    else:
        status = "rejected"

    checks = {
        "explanation": explanation_score,
        "specificity_signals": specificity,
        "code_presence": code_score,
        "sandbox_verification": verification_score,
        "tests_presence": test_score,
        "prompt_context": prompt_score,
        "response_depth": response_score,
    }
    return {
        "quality_score": score,
        "quality_status": status,
        "quality_reasons": sorted(set(reasons)),
        "quality_checks": checks,
        "quality_note": "Heuristic triage only; candidate is not human-approved and correctness is not proven.",
    }


def judge_file(input_path: Path, output_path: Path, report_path: Path | None = None) -> dict:
    if not input_path.is_file():
        raise FileNotFoundError(input_path)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    rows, rejected = [], []
    seen_answers: dict[str, int] = defaultdict(int)
    with input_path.open("r", encoding="utf-8") as source:
        for line_no, raw in enumerate(source, 1):
            if not raw.strip():
                continue
            try:
                item = json.loads(raw)
            except json.JSONDecodeError:
                rejected.append({"line": line_no, "reason": "invalid_json"})
                continue
            if not isinstance(item, dict):
                rejected.append({"line": line_no, "reason": "record_not_object"})
                continue
            result = dict(item)
            result.update(score_record(item))
            answer_key = sha(norm(str(item.get("prompt", ""))) + "\n" + norm(str(item.get("response", ""))))
            seen_answers[answer_key] += 1
            if seen_answers[answer_key] > 1:
                result["quality_status"] = "rejected"
                result["quality_score"] = min(result["quality_score"], 20)
                result["quality_reasons"] = sorted(set(result["quality_reasons"] + ["duplicate_prompt_response"]))
            rows.append(result)

    with output_path.open("w", encoding="utf-8") as target:
        for row in rows:
            target.write(json.dumps(row, ensure_ascii=False) + "\n")
    counts = {name: sum(row["quality_status"] == name for row in rows)
              for name in ("candidate", "review", "rejected")}
    report = {
        "input": str(input_path),
        "output": str(output_path),
        "records_scored": len(rows),
        "invalid_records": len(rejected),
        "status_counts": counts,
        "average_score": round(sum(row["quality_score"] for row in rows) / len(rows), 2) if rows else 0,
        "invalid": rejected,
        "note": "Candidate means eligible for human review, not approved for training. Heuristics do not prove semantic correctness.",
    }
    destination = report_path or output_path.with_name("quality_report.json")
    destination.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return report


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    print(json.dumps(judge_file(args.input, args.output, args.report), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
