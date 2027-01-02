import os
import unittest
from unittest.mock import patch

from pydantic import ValidationError

from app.code_execution import (
    CodeExecutionRequest,
    MAX_SOURCE_CHARS,
    _append_bounded,
    _build_guest_command,
)


class CodeExecutionUnitTests(unittest.TestCase):
    def test_render_sdk_contract_is_available(self):
        from render import RenderAsync
        from render.sandbox import NetworkPolicy, SandboxExecExit, SandboxExecOutput

        policy = NetworkPolicy(type="deny-all")
        self.assertIsNotNone(policy)
        with patch.dict(os.environ, {"RENDER_API_KEY": "test-token"}):
            sandboxes = RenderAsync().sandboxes
        self.assertTrue(callable(getattr(sandboxes, "create", None)))
        self.assertTrue(callable(getattr(sandboxes, "copy_to", None)))
        self.assertTrue(callable(getattr(sandboxes, "exec", None)))
        self.assertTrue(callable(getattr(sandboxes, "terminate", None)))
        self.assertIsNotNone(SandboxExecExit)
        self.assertIsNotNone(SandboxExecOutput)

    def test_guest_command_is_fixed_and_applies_resource_limits(self):
        command = _build_guest_command(7)
        self.assertIn("python -I -S /tmp/flamer_user.py", command)
        self.assertIn("timeout -k 1s 7s", command)
        self.assertIn("ulimit -t 7", command)
        self.assertIn("ulimit -v 262144", command)
        self.assertIn("ulimit -f 2048", command)
        self.assertIn("ulimit -n 64", command)

    def test_guest_command_never_contains_user_source(self):
        source = "print('x'); import os; open('/tmp/pwned', 'w')"
        command = _build_guest_command(3)
        self.assertNotIn(source, command)

    def test_execution_request_enforces_python_and_time_limit(self):
        request = CodeExecutionRequest(code="print(1)", timeout_seconds=5)
        self.assertEqual(request.language, "python")
        with self.assertRaises(ValidationError):
            CodeExecutionRequest(code="print(1)", timeout_seconds=30)
        with self.assertRaises(ValidationError):
            CodeExecutionRequest(language="bash", code="echo unsafe")

    def test_execution_request_caps_source_length(self):
        with self.assertRaises(ValidationError):
            CodeExecutionRequest(code="x" * (MAX_SOURCE_CHARS + 1))

    def test_output_is_bounded(self):
        kept, truncated = _append_bounded("a" * 11998, "bcde")
        self.assertEqual(len(kept), 12000)
        self.assertTrue(truncated)

    def test_output_exact_fit_is_not_truncated(self):
        kept, truncated = _append_bounded("a" * 11998, "bc")
        self.assertEqual(len(kept), 12000)
        self.assertFalse(truncated)


if __name__ == "__main__":
    unittest.main()
