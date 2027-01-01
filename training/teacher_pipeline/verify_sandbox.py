"""Verify teacher-generated Python solutions inside a locked-down Docker container.

Untrusted code is never executed on the host. Docker must be installed and the
chosen image must already exist locally; this tool never pulls images or uses
the network from inside the container.
"""
from __future__ import annotations

import argparse
import json
import subprocess
from pathlib import Path
from typing import Any

DEFAULT_IMAGE = "python:3.11-slim"
MAX_CODE_CHARS = 50_000
MAX_TESTS = 100
MAX_TEST_CHARS = 8_000
CONTAINER_TIMEOUT_SECONDS = 12

# The harness receives JSON on stdin, compiles the candidate and assertions in
# a fresh namespace, and emits a small JSON result. Candidate code has no host
# filesystem or network access because it runs inside the Docker boundary.
HARNESS = r"""
import json
import sys
payload = json.load(sys.stdin)
namespace = {"__name__": "__main__"}
try:
    exec(compile(payload["code"], "<teacher_solution>", "exec"), namespace, namespace)
    for index, test in enumerate(payload["tests"]):
        exec(compile(test, f"<test_{index + 1}>", "exec"), namespace, namespace)
    print(json.dumps({"ok": True, "tests_run": len(payload["tests"])}))
except BaseException as exc:
    print(json.dumps({
        "ok": False,
        "error_type": type(exc).__name__,
        "error": str(exc)[:1000],
    }))
    sys.exit(1)
"""


def docker_command(image: str) -> list[str]:
    return [
        "docker", "run", "--rm", "-i",
        "--pull=never",
        "--network=none",
        "--ipc=none",
        "--read-only",
        "--user=65534:65534",
        "--cap-drop=ALL",
        "--security-opt=no-new-privileges:true",
        "--pids-limit=32",
        "--memory=256m",
        "--memory-swap=256m",
        "--cpus=1",
        "--ulimit=nofile=64:64",
        "--tmpfs=/tmp:rw,noexec,nosuid,size=16m",
        "--env=PYTHONDONTWRITEBYTECODE=1",
        "--entrypoint=python",
        image,
        "-I", "-B", "-c", HARNESS,
    ]


def verify_record(record: dict[str, Any], image: str = DEFAULT_IMAGE) -> dict[str, Any]:
    result = dict(record)
    result["verification_status"] = "failed"
    result.pop("verification", None)

    if str(record.get("language", "")).lower() != "python":
        result["verification"] = {"ok": False, "reason": "unsupported_language"}
        return result

    code = record.get("code")
    tests = record.get("tests")
    if not isinstance(code, str) or not code.strip() or len(code) > MAX_CODE_CHARS:
        result["verification"] = {"ok": False, "reason": "invalid_or_oversized_code"}
        return result
    if (
        not isinstance(tests, list) or not tests or len(tests) > MAX_TESTS
        or not all(isinstance(test, str) and test.strip() and len(test) <= MAX_TEST_CHARS for test in tests)
    ):
        result["verification"] = {"ok": False, "reason": "invalid_or_oversized_tests"}
        return result

    payload = json.dumps({"code": code, "tests": tests}, ensure_ascii=False).encode("utf-8")
    try:
        completed = subprocess.run(
            docker_command(image),
            input=payload,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            timeout=CONTAINER_TIMEOUT_SECONDS,
            check=False,
        )
    except FileNotFoundError:
        result["verification"] = {"ok": False, "reason": "docker_not_installed"}
        return result
    except subprocess.TimeoutExpired:
        result["verification"] = {"ok": False, "reason": "timeout"}
        return result
    except OSError as exc:
        result["verification"] = {"ok": False, "reason": "docker_execution_error", "detail": str(exc)[:500]}
        return result

    stdout = completed.stdout.decode("utf-8", errors="replace").strip()
    stderr = completed.stderr.decode("utf-8", errors="replace").strip()
    try:
        # Docker may print nothing but an error when the image is unavailable.
        container_result = json.loads(stdout.splitlines()[-1]) if stdout else {}
    except (json.JSONDecodeError, IndexError):
        container_result = {}

    ok = completed.returncode == 0 and container_result.get("ok") is True
    result["verification_status"] = "passed" if ok else "failed"
    result["verification"] = {
        "ok": ok,
        "tests_run": container_result.get("tests_run", 0),
        "reason": None if ok else (
            container_result.get("error_type", "container_failed")
        ),
        "detail": container_result.get("error", stderr[-1000:]) if not ok else "",
        "runner": "docker",
        "image": image,
        "network": "disabled",
    }
    return result


def verify_file(input_path: Path, output_path: Path, image: str = DEFAULT_IMAGE) -> dict[str, Any]:
    if not input_path.is_file():
        raise FileNotFoundError(input_path)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    total = passed = failed = 0
    with input_path.open("r", encoding="utf-8") as source, output_path.open("w", encoding="utf-8") as target:
        for line_no, raw in enumerate(source, 1):
            if not raw.strip():
                continue
            total += 1
            try:
                record = json.loads(raw)
                if not isinstance(record, dict):
                    raise ValueError("record must be a JSON object")
                checked = verify_record(record, image)
            except (json.JSONDecodeError, ValueError) as exc:
                checked = {
                    "verification_status": "failed",
                    "verification": {"ok": False, "reason": "invalid_record", "detail": str(exc)[:500]},
                    "source_line": line_no,
                }
            if checked.get("verification_status") == "passed":
                passed += 1
            else:
                failed += 1
            target.write(json.dumps(checked, ensure_ascii=False) + "\n")
    return {"read": total, "passed": passed, "failed": failed, "output": str(output_path), "image": image}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--image", default=DEFAULT_IMAGE)
    args = parser.parse_args()
    print(json.dumps(verify_file(args.input, args.output, args.image), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
