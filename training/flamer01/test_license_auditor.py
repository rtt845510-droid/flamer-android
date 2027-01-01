"""Unit tests for FLAMER GitHub license auditing."""
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from license_auditor import audit_manifests, identify_spdx_from_text, parse_github_commit_url


SHA = "a" * 40


class LicenseAuditorTests(unittest.TestCase):
    def test_commit_url_requires_matching_repo_and_full_sha(self):
        url = f"https://github.com/example/project/commit/{SHA}"
        self.assertEqual(parse_github_commit_url(url, "example/project"), ("example/project", SHA))
        self.assertIsNone(parse_github_commit_url(url, "other/project"))
        self.assertIsNone(parse_github_commit_url("https://github.com/example/project", "example/project"))
        self.assertIsNone(parse_github_commit_url(f"https://github.com/example/project/commit/{SHA[:8]}", "example/project"))
        self.assertIsNone(parse_github_commit_url(f"https://evil.example/example/project/commit/{SHA}", "example/project"))


    def test_conservative_raw_license_signatures(self):
        mit = ("MIT License\\n" + "Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files. " * 3 + 'THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND. ' * 3)
        self.assertEqual(identify_spdx_from_text(mit), "MIT")
        self.assertIsNone(identify_spdx_from_text("MIT License"))
        self.assertIsNone(identify_spdx_from_text("This file mentions MIT and Apache licenses but contains no full license text. " * 5))

    def write_manifest(self, root):
        manifest = root / "manifest.jsonl"
        rows = [
            {"id": "a", "split": "train", "repository": "example/project",
             "path": "main.py", "source_url": f"https://github.com/example/project/commit/{SHA}",
             "license": "MIT", "sha256": "1" * 64},
            {"id": "b", "split": "validation", "repository": "example/project",
             "path": "test.py", "source_url": f"https://github.com/example/project/commit/{SHA}",
             "license": "Apache-2.0", "sha256": "2" * 64},
            {"id": "c", "split": "train", "repository": "wrong/repo",
             "path": "x.py", "source_url": f"https://github.com/example/project/commit/{SHA}",
             "license": "MIT", "sha256": "3" * 64},
        ]
        manifest.write_text("".join(json.dumps(row) + "\n" for row in rows), encoding="utf-8")
        return manifest

    @patch("license_auditor.GitHubLicenseClient.get_repo_license")
    def test_match_mismatch_cache_and_invalid_provenance(self, mock_license):
        mock_license.return_value = {
            "http_status": 200, "spdx_id": "MIT", "license_name": "MIT License",
            "license_path": "LICENSE", "license_html_url": f"https://github.com/example/project/blob/{SHA}/LICENSE",
            "license_blob_sha": "b" * 40,
        }
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest = self.write_manifest(root)
            output = root / "out"
            report = audit_manifests([manifest], output, delay=0)
            self.assertEqual(report["unique_repository_commits"], 1)
            self.assertEqual(report["repositories_queried_this_run"], 1)
            self.assertEqual(report["counts_by_record_status"]["repository_license_match"], 1)
            self.assertEqual(report["counts_by_record_status"]["license_mismatch"], 1)
            self.assertEqual(report["counts_by_record_status"]["invalid_provenance"], 1)
            self.assertFalse(report["training_approval"])
            records = [json.loads(line) for line in (output / "license_audit_records.jsonl").read_text().splitlines()]
            self.assertEqual(records[0]["audit_status"], "repository_license_match")
            self.assertEqual(records[1]["audit_status"], "license_mismatch")
            mock_license.reset_mock()
            report2 = audit_manifests([manifest], output, delay=0)
            self.assertEqual(report2["repositories_queried_this_run"], 0)
            mock_license.assert_not_called()

    @patch("license_auditor.RawGitHubLicenseClient.get_repo_license")
    @patch("license_auditor.GitHubLicenseClient.get_repo_license")
    def test_rate_limit_leaves_unchecked_records_pending(self, mock_license, mock_raw):
        mock_license.return_value = {"http_status": 403, "rate_limited": True, "error": "API rate limit exceeded"}
        mock_raw.return_value = {"http_status": 429, "rate_limited": True, "rate_limit_kind": "raw_host", "error": "raw host throttled"}
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest = self.write_manifest(root)
            report = audit_manifests([manifest], root / "out", delay=0)
            self.assertTrue(report["rate_limited"])
            self.assertEqual(report["counts_by_record_status"]["rate_limited_pending"], 2)
            self.assertEqual(report["counts_by_record_status"]["invalid_provenance"], 1)
            self.assertEqual(report["repositories_queried_this_run"], 1)
            cache = json.loads((root / "out" / "github_license_cache.json").read_text())
            self.assertEqual(cache, {})
            self.assertEqual(report["rate_limit_details"]["kind"], "raw_host")

    @patch("license_auditor.GitHubLicenseClient.get_repo_license")
    def test_missing_license_is_not_called_license_match(self, mock_license):
        mock_license.return_value = {"http_status": 404, "error": "Not Found"}
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest = self.write_manifest(root)
            report = audit_manifests([manifest], root / "out", delay=0)
            self.assertEqual(report["counts_by_record_status"]["github_404_unresolved"], 2)


    @patch("license_auditor.GitHubLicenseClient.get_repo_license")
    def test_license_evidence_must_be_pinned_to_source_commit(self, mock_license):
        mock_license.return_value = {
            "http_status": 200, "spdx_id": "MIT", "license_name": "MIT License",
            "license_path": "LICENSE",
            "license_html_url": "https://github.com/example/project/blob/main/LICENSE",
            "license_blob_sha": "b" * 40,
        }
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest = self.write_manifest(root)
            report = audit_manifests([manifest], root / "out", delay=0)
            self.assertEqual(report["counts_by_record_status"]["unverifiable"], 2)


if __name__ == "__main__":
    unittest.main()
