#!/usr/bin/env python3
"""
Recover combined activity PDFs for evaluation entries that FAILED in the manifest
due to a transport/network problem (connection reset, empty reply, read timeout,
or a 5xx on the PDF download) even though the draft was actually generated on the
server.

It logs in, lists all draft activities (GET /api/activities/drafts), matches each
FAILED manifest entry to a DRAFT by its source PDF filename (documents[].filename),
downloads the combined PDF into the output folder using the same naming scheme as
the main script, and updates the manifest in place.

Size-limit rejections (HTTP 400 "PDF exceeds maximum allowed size") never created a
draft, so they simply won't match and are left untouched.

Usage:
    python recover_failed_downloads.py --manifest /path/to/evaluation-run-manifest.json --password <admin-password>

Environment variables:
    EVAL_BASE_URL        Server base URL        (default: http://localhost:5001)
    EVAL_ADMIN_EMAIL     Admin email            (default: admin@learnhub.com)
    EVAL_ADMIN_PASSWORD  Admin password         (required unless --password is set)
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
from pathlib import Path

try:
    import requests
except ImportError:
    requests = None


def require_requests():
    if requests is None:
        print("Error: 'requests' package is required. Install it with: pip install requests")
        sys.exit(1)


def csrf_headers(session: "requests.Session") -> dict[str, str]:
    token = session.cookies.get("XSRF-TOKEN")
    if not token:
        return {}
    return {"X-XSRF-TOKEN": token}


def fetch_csrf_token(session: "requests.Session", base_url: str, timeout: int):
    resp = session.get(f"{base_url}/api/auth/csrf", timeout=timeout)
    if resp.status_code != 200:
        raise RuntimeError(f"CSRF token fetch failed ({resp.status_code}): {resp.text}")


def login(session: "requests.Session", base_url: str, email: str, password: str, timeout: int):
    fetch_csrf_token(session, base_url, timeout)
    resp = session.post(
        f"{base_url}/api/auth/login",
        json={"email": email, "password": password},
        headers=csrf_headers(session),
        timeout=timeout,
    )
    if resp.status_code != 200:
        raise RuntimeError(f"Login failed ({resp.status_code}): {resp.text}")

    user = resp.json().get("user", resp.json())
    if user.get("role") != "ADMIN":
        raise RuntimeError(f"Authenticated user is not an admin: {user.get('email', email)}")


def get_drafts(session: "requests.Session", base_url: str, timeout: int) -> list[dict]:
    resp = session.get(f"{base_url}/api/activities/drafts", timeout=timeout)
    if resp.status_code != 200:
        raise RuntimeError(f"Fetch drafts failed ({resp.status_code}): {resp.text}")
    return resp.json()


def download_activity_pdf(
    session: "requests.Session",
    base_url: str,
    activity_id: str,
    output_path: Path,
    timeout: int,
):
    resp = session.get(f"{base_url}/api/activities/{activity_id}/pdf", timeout=timeout)
    if resp.status_code != 200:
        raise RuntimeError(f"PDF download failed ({resp.status_code}): {resp.text}")

    content_type = resp.headers.get("content-type", "")
    if "application/pdf" not in content_type.lower():
        raise RuntimeError(f"PDF download returned unexpected content type: {content_type}")

    output_path.write_bytes(resp.content)


def safe_filename(value: str) -> str:
    stem = Path(value).stem
    stem = re.sub(r"[^A-Za-z0-9._-]+", "-", stem).strip("-._")
    return stem or "activity"


def index_drafts_by_source(drafts: list[dict]) -> dict[str, list[dict]]:
    """Map a source PDF filename -> list of matching DRAFT activities (download-ready)."""
    index: dict[str, list[dict]] = {}
    for draft in drafts:
        if draft.get("status") != "DRAFT":
            continue  # PENDING drafts are not finished generating yet
        for document in draft.get("documents") or []:
            filename = document.get("filename")
            if filename:
                index.setdefault(filename, []).append(draft)
    return index


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Recover combined activity PDFs for manifest entries that failed due to network issues."
    )
    parser.add_argument(
        "--manifest",
        required=True,
        help="Path to the evaluation-run-manifest.json produced by the run",
    )
    parser.add_argument(
        "--output-dir",
        default=None,
        help="Directory for downloaded PDFs (default: <manifest folder>/output)",
    )
    parser.add_argument(
        "--base-url",
        default=os.environ.get("EVAL_BASE_URL", "http://localhost:5001"),
        help="LEARN-Hub server base URL",
    )
    parser.add_argument(
        "--email",
        default=os.environ.get("EVAL_ADMIN_EMAIL", "admin@learnhub.com"),
        help="Admin email",
    )
    parser.add_argument(
        "--password",
        default=os.environ.get("EVAL_ADMIN_PASSWORD"),
        help="Admin password",
    )
    parser.add_argument(
        "--request-timeout",
        type=int,
        default=60,
        help="Timeout in seconds for normal API requests",
    )
    parser.add_argument(
        "--download-timeout",
        type=int,
        default=180,
        help="Timeout in seconds for combined PDF downloads",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Only report what would be recovered; do not download or modify the manifest",
    )
    return parser.parse_args()


def main():
    args = parse_args()
    require_requests()

    if not args.password:
        print("Error: Admin password is required. Use --password or set EVAL_ADMIN_PASSWORD.")
        sys.exit(1)

    manifest_path = Path(args.manifest).resolve()
    if not manifest_path.exists():
        print(f"Error: Manifest not found: {manifest_path}")
        sys.exit(1)

    output_dir = Path(args.output_dir).resolve() if args.output_dir else manifest_path.parent / "output"
    output_dir.mkdir(parents=True, exist_ok=True)

    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    failed_entries = [e for e in manifest if e.get("status") == "FAILED"]
    if not failed_entries:
        print("No FAILED entries in the manifest. Nothing to recover.")
        return

    print(f"Manifest: {manifest_path}")
    print(f"Output folder: {output_dir}")
    print(f"Logging in as {args.email} at {args.base_url}...")
    session = requests.Session()
    login(session, args.base_url, args.email, args.password, args.request_timeout)

    drafts = get_drafts(session, args.base_url, args.request_timeout)
    index = index_drafts_by_source(drafts)
    print(f"Found {len(drafts)} draft(s) on the server; {len(failed_entries)} FAILED manifest entry(ies) to check.\n")

    recovered = 0
    not_found = []

    for entry in failed_entries:
        source_pdf = entry.get("sourcePdf")
        matches = index.get(source_pdf, [])

        if not matches:
            not_found.append(source_pdf)
            continue

        if len(matches) > 1:
            # Deterministic pick, but flag it so the user can double-check.
            print(f"! {source_pdf}: {len(matches)} matching drafts found; using the first "
                  f"(ids: {', '.join(m['id'] for m in matches)})")

        activity = matches[0]
        activity_id = activity["id"]
        activity_name = activity.get("name") or Path(source_pdf).stem
        output_path = output_dir / f"{safe_filename(activity_name)}-{activity_id}.pdf"

        if args.dry_run:
            print(f"[dry-run] would download {source_pdf} -> {output_path.name} (activity {activity_id})")
            recovered += 1
            continue

        print(f"Recovering {source_pdf} (activity {activity_id})...")
        try:
            download_activity_pdf(session, args.base_url, activity_id, output_path, args.download_timeout)
        except Exception as exc:
            print(f"  FAILED to download: {exc}")
            continue

        print(f"  Saved {output_path}")
        entry.update(
            {
                "status": activity.get("status", "DRAFT"),
                "activityId": activity_id,
                "activityName": activity_name,
                "generationError": activity.get("generationError"),
                "downloadedPdf": str(output_path),
                "recovered": True,
            }
        )
        entry.pop("error", None)
        recovered += 1

    if not args.dry_run and recovered:
        manifest_path.write_text(json.dumps(manifest, indent=2, ensure_ascii=False), encoding="utf-8")

    print()
    print("=" * 60)
    print(f"Recovered {recovered} activity PDF(s){' (dry run, nothing written)' if args.dry_run else ''}.")
    if not_found:
        print(f"No matching draft for {len(not_found)} FAILED entry(ies) "
              f"(size-limit rejections / generation failures never created a draft):")
        for name in not_found:
            print(f"  - {name}")
    print("=" * 60)


if __name__ == "__main__":
    main()
