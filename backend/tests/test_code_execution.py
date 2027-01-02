import base64
import unittest

from pydantic import ValidationError

from app.code_execution import (
    CodeExecutionRequest,
    MAX_SOURCE_CHARS,
    _append_bounded,
    _build_guest_command,
)


class CodeExecutionUnitTests(unittest.TestCase):
    def test_guest_command_transports_source_as_base64(self):
        source = "print('hello'); import os"
        command = _build_guest_command(source, 7)
        encoded = base64.b64encode(source.encode()).decode()
        self.assertIn(encoded, command)
        self.assertIn("python -I -S /tmp/flamer_user.py", command)
        self.assertIn("timeout -k 1s 7s", command)
        self.assertIn("ulimit -v 262144", command)

    def test_user_source_is_not_interpolated_into_shell_command(self):
        source = "print('x'); touch /tmp/should-not-be-shell-parsed"
        command = _build_guest_command(source, 3)
        self.assertNotIn(source, command)
        encoded = base64.b64encode(source.encode()).decode()
        self.assertIn(encoded, command)

    def test_execution_request_enforces_python_and_time_limit(self):
        request = CodeExecutionRequest(code="print(1)", timeout_seconds=5)
        self.assertEqual(request.language, "python")
        with self.assertRaises(ValidationError):
            CodeExecutionRequest(code="print(1)", timeout_seconds=30)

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
