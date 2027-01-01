"""Audit GitHub repository license metadata at the exact source commit.

This is an evidence collector, not legal approval. It checks the repository-level
license GitHub detects at the commit named by each manifest source_url. It cannot
prove that every file is covered by that license or that all third-party rights
are cleared.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from pathlib import Path

GITHUB_API = "https://api.github.com"
COMMIT_RE = re.compile(r"^[0-9a-f]{40}$", re.IGNORECASE)
LICENSE_ALIASES = {
    "BSD 2-Clause \"Simplified\" License": "BSD-2-Clause",
    "BSD 3-Clause \"New\" or \"Revised\" License": "BSD-3-Clause",
    "The Unlicense": "Unlicense",
}
USER_AGENT = "FLAMER-License-Auditor/1.0"


def load_jsonl(path: Path):
    rows = []
    with path.open("r", encoding="utf-8") as handle:
        for line_no, line in enumerate(handle, 1):
            if not line.strip():
                continue
            try:
                value = json.loads(line)
            except json.JSONDecodeError as exc:
                raise ValueError(f"{path}:{line_no}: invalid JSON: {exc.msg}") from exc
            if not isinstance(value, dict):
                raise ValueError(f"{path}:{line_no}: expected JSON object")
            rows.append(value)
    return rows


def parse_github_commit_url(value: str, expected_repo: str):
    try:
        parsed = urllib.parse.urlparse(value)
        parts = [part for part in parsed.path.split("/") if part]
        if parsed.scheme != "https" or parsed.netloc.lower() != "github.com":
            return None
        if len(parts) != 4 or parts[2] != "commit":
            return None
        repo = "/".join(parts[:2]).removesuffix(".git").lower()
        commit = parts[3].lower()
        if repo != str(expected_repo or "").removesuffix(".git").lower():
            return None
        if not COMMIT_RE.fullmatch(commit):
            return None
        return repo, commit
    except (TypeError, ValueError):
        return None


def normalize_license(value):
    value = str(value or "").strip()
    return LICENSE_ALIASES.get(value, value)


class GitHubLicenseClient:
    def __init__(self, token=None, timeout=25, delay=0.5):
        self.token = token or os.environ.get("GITHUB_TOKEN")
        self.timeout = timeout
        self.delay = delay
        self.last_request = 0.0

    def get_repo_license(self, repo, commit):
        url = f"{GITHUB_API}/repos/{repo}/license?ref={commit}"
        headers = {
            "Accept": "application/vnd.github+json",
            "User-Agent": USER_AGENT,
            "X-GitHub-Api-Version": "2022-11-28",
        }
        if self.token:
            headers["Authorization"] = f"Bearer {self.token}"
        wait = self.delay - (time.monotonic() - self.last_request)
        if wait > 0:
            time.sleep(wait)
        request = urllib.request.Request(url, headers=headers)
        self.last_request = time.monotonic()
        try:
            with urllib.request.urlopen(request, timeout=self.timeout) as response:
                payload = json.loads(response.read().decode("utf-8"))
                return {
                    "http_status": response.status,
                    "spdx_id": normalize_license((payload.get("license") or {}).get("spdx_id")),
                    "license_name": (payload.get("license") or {}).get("name"),
                    "license_path": payload.get("path"),
                    "license_html_url": payload.get("html_url"),
                    "license_download_url": payload.get("download_url"),
                    "license_blob_sha": payload.get("sha"),
                    "rate_limit_remaining": response.headers.get("X-RateLimit-Remaining"),
                    "rate_limit_reset": response.headers.get("X-RateLimit-Reset"),
                    "retry_after": response.headers.get("Retry-After"),
                }
        except urllib.error.HTTPError as exc:
            body = exc.read(4096).decode("utf-8", errors="replace")
            remaining = exc.headers.get("X-RateLimit-Remaining")
            retry_after = exc.headers.get("Retry-After")
            reset = exc.headers.get("X-RateLimit-Reset")
            is_rate_limited = exc.code in (403, 429) and (
                remaining == "0" or exc.code == 429 or "rate limit" in body.lower()
            )
            result = {
                "http_status": exc.code,
                "error": body[:500],
                "rate_limit_remaining": remaining,
                "rate_limit_reset": reset,
                "retry_after": retry_after,
            }
            if is_rate_limited:
                result["rate_limited"] = True
                result["rate_limit_kind"] = "primary" if remaining == "0" else "secondary"
            return result
        except (urllib.error.URLError, TimeoutError, json.JSONDecodeError) as exc:
            return {"http_status": None, "error": str(exc)[:500], "network_error": True}


RAW_LICENSE_NAMES = ("LICENSE", "LICENSE.txt", "LICENSE.md", "LICENCE", "LICENCE.txt", "COPYING", "COPYING.txt", "license", "license.txt", "licence")

def identify_spdx_from_text(text):
    value = re.sub(r"\s+", " ", str(text or "")).strip().lower()
    if len(value) < 300:
        return None
    found = []
    if "apache license" in value and "version 2.0" in value and "apache.org/licenses/license-2.0" in value:
        found.append("Apache-2.0")
    if "permission is hereby granted, free of charge, to any person obtaining a copy" in value and 'the software is provided "as is"' in value:
        found.append("MIT")
    if "redistribution and use in source and binary forms, with or without modification" in value:
        found.append("BSD-3-Clause" if ("neither the name of" in value or "contributors may be used to endorse or promote" in value) else "BSD-2-Clause")
    if "permission to use, copy, modify, and/or distribute this software" in value and 'the software is provided "as is"' in value:
        found.append("ISC")
    if "this is free and unencumbered software released into the public domain" in value:
        found.append("Unlicense")
    if "cc0 1.0 universal" in value and "creativecommons.org/publicdomain/zero/1.0" in value:
        found.append("CC0-1.0")
    return found[0] if len(found) == 1 else None


class RawGitHubLicenseClient:
    """Conservative exact-commit raw-file fallback when the REST API is rate-limited."""
    def __init__(self, timeout=25, delay=0.25):
        self.timeout, self.delay, self.last_request = timeout, delay, 0.0

    def get_repo_license(self, repo, commit):
        last_error = None
        for filename in RAW_LICENSE_NAMES:
            wait = self.delay - (time.monotonic() - self.last_request)
            if wait > 0:
                time.sleep(wait)
            url = f"https://raw.githubusercontent.com/{repo}/{commit}/{urllib.parse.quote(filename)}"
            request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            self.last_request = time.monotonic()
            try:
                with urllib.request.urlopen(request, timeout=self.timeout) as response:
                    body = response.read(1024 * 1024 + 1)
                    if len(body) > 1024 * 1024:
                        return {"http_status": 200, "spdx_id": None, "license_path": filename,
                                "license_html_url": url, "source_method": "raw_github",
                                "error": "license file exceeds 1 MiB"}
                    spdx = identify_spdx_from_text(body.decode("utf-8-sig", errors="replace"))
                    return {"http_status": response.status, "spdx_id": spdx, "license_name": spdx,
                            "license_path": filename, "license_html_url": url,
                            "license_download_url": url,
                            "license_blob_sha": hashlib.sha1(f"blob {len(body)}\\0".encode("ascii") + body).hexdigest(),
                            "source_method": "raw_github"}
            except urllib.error.HTTPError as exc:
                if exc.code == 404:
                    last_error = "no common root license filename found"
                    continue
                if exc.code in (403, 429):
                    return {"http_status": exc.code, "error": f"raw GitHub HTTP {exc.code}",
                            "rate_limited": True, "rate_limit_kind": "raw_host"}
                last_error = f"raw GitHub HTTP {exc.code}"
            except (urllib.error.URLError, TimeoutError, UnicodeError) as exc:
                last_error = str(exc)[:300]
        return {"http_status": 404, "spdx_id": None, "error": last_error or "no license file found",
                "source_method": "raw_github"}

def audit_manifests(manifest_paths, output_dir, token=None, max_repositories=None, delay=0.5):
    output_dir.mkdir(parents=True, exist_ok=True)
    cache_path = output_dir / "github_license_cache.json"
    if cache_path.exists():
        try:
            cache = json.loads(cache_path.read_text(encoding="utf-8"))
            if not isinstance(cache, dict):
                cache = {}
        except (OSError, json.JSONDecodeError):
            cache = {}
    else:
        cache = {}

    records = []
    repo_commits = {}
    invalid = 0
    for manifest_path in manifest_paths:
        for row in load_jsonl(Path(manifest_path)):
            parsed = parse_github_commit_url(row.get("source_url", ""), row.get("repository", ""))
            record = {
                "id": str(row.get("id") or ""),
                "split": str(row.get("split") or ""),
                "repository": str(row.get("repository") or ""),
                "path": str(row.get("path") or ""),
                "source_url": str(row.get("source_url") or ""),
                "claimed_license": normalize_license(row.get("license")),
                "source_sha256": str(row.get("sha256") or ""),
            }
            if not parsed:
                record["audit_status"] = "invalid_provenance"
                record["audit_reason"] = "source_url must be an HTTPS GitHub /owner/repo/commit/<40-char-sha> URL matching repository"
                invalid += 1
            else:
                repo, commit = parsed
                key = f"{repo}@{commit}"
                record["source_commit"] = commit
                record["cache_key"] = key
                repo_commits.setdefault(key, {"repository": repo, "commit": commit})
            records.append(record)

    client = GitHubLicenseClient(token=token, delay=delay)
    raw_client = RawGitHubLicenseClient(delay=0.25)
    pending = [key for key in sorted(repo_commits) if key not in cache]
    processed_now = api_requests = raw_requests = 0
    rate_limited = False
    rate_limit_details = None
    attempted = {}
    use_raw_fallback = False
    for key in pending:
        if max_repositories is not None and processed_now >= max_repositories:
            break
        item = repo_commits[key]
        if use_raw_fallback:
            evidence = raw_client.get_repo_license(item["repository"], item["commit"])
            raw_requests += 1
        else:
            evidence = client.get_repo_license(item["repository"], item["commit"])
            api_requests += 1
            if evidence.get("rate_limited"):
                use_raw_fallback = True
                evidence = raw_client.get_repo_license(item["repository"], item["commit"])
                raw_requests += 1
            elif evidence.get("http_status") == 404:
                evidence = raw_client.get_repo_license(item["repository"], item["commit"])
                raw_requests += 1
        processed_now += 1
        if evidence.get("rate_limited") or evidence.get("network_error"):
            attempted[key] = evidence
            if evidence.get("rate_limited"):
                rate_limited = True
                rate_limit_details = {
                    "kind": evidence.get("rate_limit_kind", "unknown"),
                    "http_status": evidence.get("http_status"),
                    "message": evidence.get("error", ""),
                    "retry_after_seconds": evidence.get("retry_after"),
                    "reset_epoch_seconds": evidence.get("rate_limit_reset"),
                    "remaining": evidence.get("rate_limit_remaining"),
                    "action": "Stopped because the available source is rate-limited; rerun later. This response was not cached.",
                }
                break
            continue
        cache[key] = evidence

    cache_path.write_text(json.dumps(cache, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    counts = Counter()
    enriched = []
    for record in records:
        if record.get("audit_status") == "invalid_provenance":
            counts["invalid_provenance"] += 1
            enriched.append(record)
            continue
        evidence = cache.get(record["cache_key"], attempted.get(record["cache_key"]))
        if evidence is None:
            record["audit_status"] = "not_checked"
            record["audit_reason"] = "repository was not reached in this run; rerun with the same cache directory"
        else:
            record["github_http_status"] = evidence.get("http_status")
            if evidence.get("rate_limited"):
                record["audit_status"] = "rate_limited_pending"
                record["audit_reason"] = "GitHub rate limit reached; no license conclusion was made and this result was not cached"
                counts[record["audit_status"]] += 1
                enriched.append(record)
                continue
            record["github_license"] = evidence.get("spdx_id")
            record["github_license_name"] = evidence.get("license_name")
            record["github_license_path"] = evidence.get("license_path")
            record["github_license_url"] = evidence.get("license_html_url")
            record["github_license_blob_sha"] = evidence.get("license_blob_sha")
            expected_commit_path = f"/blob/{record['source_commit']}/"
            license_url = evidence.get("license_html_url") or ""
            source_method = evidence.get("source_method", "github_api")
            record["license_evidence_method"] = source_method
            if evidence.get("http_status") == 200 and source_method != "raw_github" and expected_commit_path not in license_url:
                record["audit_status"] = "unverifiable"
                record["audit_reason"] = "GitHub did not return a license-file URL pinned to the exact source commit"
            elif evidence.get("http_status") == 200 and evidence.get("spdx_id") not in (None, "", "NOASSERTION"):
                if record["claimed_license"] == evidence["spdx_id"]:
                    record["audit_status"] = "repository_license_match"
                else:
                    record["audit_status"] = "license_mismatch"
                    record["audit_reason"] = "dataset license label differs from GitHub-detected repository license at source commit"
            elif evidence.get("http_status") == 404:
                record["audit_status"] = "github_404_unresolved"
                record["audit_reason"] = "GitHub returned 404: repository may be deleted/private or have no GitHub-detected root license; this is not proof that no license exists"
            elif evidence.get("http_status") == 200:
                record["audit_status"] = "license_unclassified"
                record["audit_reason"] = "GitHub returned a license file but no SPDX identifier"
            else:
                record["audit_status"] = "unverifiable"
                record["audit_reason"] = evidence.get("error", "GitHub API did not return usable license evidence")
        counts[record["audit_status"]] += 1
        enriched.append(record)

    result_path = output_dir / "license_audit_records.jsonl"
    with result_path.open("w", encoding="utf-8") as handle:
        for record in enriched:
            handle.write(json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n")

    unique_total = len(repo_commits)
    unique_checked = sum(1 for key in repo_commits if key in cache)
    report = {
        "auditor": "FLAMER GitHub repository-license auditor",
        "auditor_version": 2,
        "scope": "GitHub-detected repository root license at the exact source commit referenced by source_url",
        "input_manifests": [str(Path(p)) for p in manifest_paths],
        "records": len(enriched),
        "unique_repository_commits": unique_total,
        "unique_repository_commits_with_cached_evidence": unique_checked,
        "repositories_queried_this_run": processed_now,
        "github_api_requests_this_run": api_requests,
        "raw_github_requests_this_run": raw_requests,
        "repositories_remaining_without_evidence": unique_total - unique_checked,
        "rate_limited": rate_limited,
        "rate_limit_details": rate_limit_details,
        "counts_by_record_status": dict(sorted(counts.items())),
        "cache_file": str(cache_path),
        "records_file": str(result_path),
        "source_manifests_sha256": {
            str(Path(p)): hashlib.sha256(Path(p).read_bytes()).hexdigest()
            for p in manifest_paths
        },
        "training_approval": False,
        "legal_review_status": "pending_human_review",
        "limitations": [
            "A repository root license is not proof that every file or contribution is covered by that license.",
            "The audit does not inspect nested license files, contributor agreements, dependency licenses, site terms, or dataset-provider terms.",
            "GitHub's detected SPDX label is evidence, not a legal determination or proof of copyright ownership.",
            "A match does not establish that model training, redistribution, or commercial use is permitted in every relevant jurisdiction.",
            "Unverifiable, mismatched, unclassified, and no-root-license records must remain excluded pending human review.",
        ],
    }
    (output_dir / "license_audit_report.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, action="append", required=True,
                        help="Manifest JSONL; repeat for train and validation")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--max-repositories", type=int, default=None,
                        help="Optional per-run API request cap; cached evidence is reused")
    parser.add_argument("--delay", type=float, default=0.5)
    args = parser.parse_args()
    report = audit_manifests(args.manifest, args.output, max_repositories=args.max_repositories, delay=args.delay)
    print(json.dumps({
        "records": report["records"],
        "unique_repository_commits": report["unique_repository_commits"],
        "unique_repository_commits_with_cached_evidence": report["unique_repository_commits_with_cached_evidence"],
        "repositories_queried_this_run": report["repositories_queried_this_run"],
        "repositories_remaining_without_evidence": report["repositories_remaining_without_evidence"],
        "rate_limited": report["rate_limited"],
        "counts_by_record_status": report["counts_by_record_status"],
        "training_approval": report["training_approval"],
        "report": str(args.output / "license_audit_report.json"),
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
