import json
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from verify_sandbox import docker_command, verify_file, verify_record


class SandboxVerifierTests(unittest.TestCase):
    def test_docker_command_has_isolation_guards(self):
        command = docker_command("python:test")
        for flag in ("--network=none", "--read-only", "--cap-drop=ALL", "--pids-limit=32", "--memory=256m", "--pull=never"):
            self.assertIn(flag, command)
        self.assertIn("--user=65534:65534", command)

    def test_rejects_non_python(self):
        row = verify_record({"language": "javascript", "code": "x", "tests": ["assert True"]})
        self.assertEqual(row["verification_status"], "failed")
        self.assertEqual(row["verification"]["reason"], "unsupported_language")

    def test_rejects_missing_tests(self):
        row = verify_record({"language": "python", "code": "def f(): pass", "tests": []})
        self.assertEqual(row["verification"]["reason"], "invalid_or_oversized_tests")

    @patch("verify_sandbox.subprocess.run")
    def test_marks_passed_only_after_container_success(self, run):
        run.return_value = subprocess.CompletedProcess(
            args=["docker"], returncode=0, stdout=b'{"ok": true, "tests_run": 2}\n', stderr=b""
        )
        row = verify_record({"language": "python", "code": "def add(a,b): return a+b", "tests": ["assert add(1,2)==3"]})
        self.assertEqual(row["verification_status"], "passed")
        self.assertEqual(row["verification"]["tests_run"], 2)
        self.assertEqual(run.call_args.kwargs["timeout"], 12)

    @patch("verify_sandbox.subprocess.run", side_effect=FileNotFoundError())
    def test_docker_missing_fails_closed(self, run):
        row = verify_record({"language": "python", "code": "def f(): return 1", "tests": ["assert f()==1"]})
        self.assertEqual(row["verification_status"], "failed")
        self.assertEqual(row["verification"]["reason"], "docker_not_installed")

    @patch("verify_sandbox.subprocess.run", side_effect=subprocess.TimeoutExpired("docker", 12))
    def test_timeout_fails_closed(self, run):
        row = verify_record({"language": "python", "code": "while True: pass", "tests": ["assert True"]})
        self.assertEqual(row["verification_status"], "failed")
        self.assertEqual(row["verification"]["reason"], "timeout")

    @patch("verify_sandbox.subprocess.run")
    def test_file_round_trip(self, run):
        run.return_value = subprocess.CompletedProcess(
            args=["docker"], returncode=0, stdout=b'{"ok": true, "tests_run": 1}', stderr=b""
        )
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source, output = root / "in.jsonl", root / "out.jsonl"
            source.write_text(json.dumps({
                "id": "a", "language": "python", "code": "def f(): return 1", "tests": ["assert f()==1"],
                "verification_status": "pending", "license_reviewed": False
            }) + "\n", encoding="utf-8")
            report = verify_file(source, output)
            self.assertEqual(report["passed"], 1)
            saved = json.loads(output.read_text(encoding="utf-8"))
            self.assertEqual(saved["verification_status"], "passed")
            self.assertFalse(saved["license_reviewed"])


if __name__ == "__main__":
    unittest.main()
