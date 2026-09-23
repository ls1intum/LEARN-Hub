#!/usr/bin/env python3
"""
Export the metadata of a fixed set of activities (given by UUID) into an Excel file.

It logs in as an admin, fetches each activity via GET /api/activities/{id}
(admins get drafts and source PDFs too), and writes one row per activity into an
.xlsx file with one column per metadata field.

Usage:
    python export_activity_metadata.py --password <admin-password>
    python export_activity_metadata.py --ids-file ids.txt --output metadata.xlsx

Environment variables:
    EVAL_BASE_URL        Server base URL   (default: http://localhost:5001)
    EVAL_ADMIN_EMAIL     Admin email       (default: admin@learnhub.com)
    EVAL_ADMIN_PASSWORD  Admin password    (required unless --password is set)
"""

from __future__ import annotations

import argparse
import os
import sys
from pathlib import Path

try:
    import requests
except ImportError:
    requests = None

try:
    from openpyxl import Workbook
    from openpyxl.utils import get_column_letter
except ImportError:
    Workbook = None


# The activities to export, in order. Override with --ids-file (one UUID per line).
ACTIVITY_IDS = [
    "a2d822e8-59e3-471b-95ea-d24c22e4f87e",
    "9467badc-c704-4b82-8438-b30d5fe74759",
    "4544e19b-bfe2-4155-ae90-d4d455618568",
    "6a32b793-e855-44ad-91eb-e6f396fb6f2a",
    "c7214291-ff7f-424c-a05a-f06dde2759fa",
    "66de98c1-6f50-4a6b-90ad-c722b57c85b7",
    "a10ed128-0898-4d5b-ab89-a0ddc3f0af3a",
    "966f5c2a-2978-4430-a3eb-57099d8b5703",
    "0804dbd1-c8d9-4c40-adf2-7ded64facfba",
    "f37b311c-08f2-4867-81a5-c359aed8bddf",
    "a4468fbe-0bda-4eba-9960-51dca1e75ee9",
    "9d60ef72-34f8-4a1e-b4a7-8c0ea3dadc32",
    "77dd3c72-aaf8-47ad-8015-7fb27b0db5cd",
    "bceba773-0f71-4d26-9457-4a7de210252b",
    "ad564bb0-c54d-4b44-8f7c-bacdc082eefc",
    "7b138b52-5437-49c7-b1b6-df6282e79d8d",
    "327d547f-96f0-40ce-a252-8a21a45b9d3e",
    "369af377-4eb1-498d-92d4-c7b069d4f9ab",
    "17b1cd91-be56-4aa8-b288-c98d6e40177e",
    "eee8b6b5-e457-463d-9a4c-e52afae80ae3",
    "5be66b1c-1206-47e5-a329-44a85c5f3a08",
    "edd8cf0e-1bb6-4df6-8e2c-80456c4833e1",
    "3beadbf0-bb2c-451f-95a1-5e58de268d1c",
    "552845cc-5a51-4466-a853-b7d1aa8a8fdb",
    "b906565f-a2d0-4e66-ad7f-ade2d322d7dc",
    "f1c5acb6-76e5-4640-9d88-e70b4fd638ed",
    "f3d165a3-4637-4f96-a06e-e3a7e93cfc10",
    "25a2a2dd-c417-4413-a1e8-0ae204df8a09",
    "c05667f0-19d3-422d-a441-59bd34e24565",
    "372108b1-18b6-4e44-8cb0-ce7a32f60cb8",
    "16a9802c-fd9f-47f5-a578-27066aa412c1",
    "00c6d25c-8425-4354-a636-edfe7f71fc3c",
    "da966221-367b-4542-978f-f4155ea3d1b7",
    "16ce81e8-c6cd-404d-853b-0f7399836915",
    "ab0a8ce9-eac4-4952-a600-3f70a7a8993b",
    "36959fff-ad1c-4d61-9821-8f186c41e36d",
    "2112206b-e1fa-4a61-95e6-77053f4ecc20",
    "8b37d593-c694-45d1-b801-ba3cd8151cf1",
    "98925343-3b0e-44db-9818-41ff935d25fd",
    "a489a30b-ba2c-495d-861e-2a9fac09d97d",
    "a43acd12-4318-4e35-b1f0-5d11094f9cd7",
    "d8abac41-8285-4f53-9f28-86b391e5ae70",
    "2896b52a-0a43-4efc-8cb8-6e9b387e6089",
    "ee24ec39-f05b-4985-b38b-7810f77546ec",
    "fd052df7-4d34-4704-863a-71067601f524",
    "18a57b96-8208-4ec2-b9fb-2b744ed4f002",
    "4d0dbd44-0a91-45be-834c-94f3484543f2",
    "354f499e-7ada-4ec1-a89e-f0362d64f2e8",
    "1a6c74ce-ebb3-4bb5-858f-b000295a4832",
    "ed128e89-17f3-40c6-807c-5135b459c0d5",
    "ba8267fb-7a1c-47e5-bb7e-43c997b4a655",
    "83f84da1-d250-49a5-a5d1-6998ca269234",
    "67bd3a0e-3b63-4c19-81f3-de0932b90976",
    "e491a20e-bac6-4adb-ad0f-513bf6b96247",
    "a9bd0cb7-ad6e-4e97-be2b-403bad5d7cff",
    "a701627f-f05e-4757-a603-f7f872b27f94",
    "a1a2d041-eb0d-466b-8cef-d53e5b9df85f",
    "84f022a5-34aa-4ef4-9c1b-a9f53f473ba4",
    "07d236ff-485a-49d9-b8dd-a74bb334a621",
    "77acda97-bf15-40d2-b42a-b6a5a6a32174",
]

# (excel column header, key in the ActivityResponse JSON). List/array fields are
# joined into a single cell.
COLUMNS = [
    ("ID", "id"),
    ("Name", "name"),
    ("Description", "description"),
    ("Source", "source"),
    ("Status", "status"),
    ("Format", "format"),
    ("Bloom level", "bloomLevel"),
    ("Age min", "ageMin"),
    ("Age max", "ageMax"),
    ("Duration min (min)", "durationMinMinutes"),
    ("Duration max (min)", "durationMaxMinutes"),
    ("Prep time (min)", "prepTimeMinutes"),
    ("Cleanup time (min)", "cleanupTimeMinutes"),
    ("Mental load", "mentalLoad"),
    ("Physical energy", "physicalEnergy"),
    ("Resources needed", "resourcesNeeded"),
    ("Topics", "topics"),
    ("Type", "type"),
    ("Generation error", "generationError"),
]


def require_deps():
    missing = []
    if requests is None:
        missing.append("requests")
    if Workbook is None:
        missing.append("openpyxl")
    if missing:
        print(f"Error: missing package(s): {', '.join(missing)}. Install with: pip install {' '.join(missing)}")
        sys.exit(1)


def csrf_headers(session: "requests.Session") -> dict[str, str]:
    token = session.cookies.get("XSRF-TOKEN")
    return {"X-XSRF-TOKEN": token} if token else {}


def login(session: "requests.Session", base_url: str, email: str, password: str, timeout: int):
    resp = session.get(f"{base_url}/api/auth/csrf", timeout=timeout)
    if resp.status_code != 200:
        raise RuntimeError(f"CSRF token fetch failed ({resp.status_code}): {resp.text}")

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


def get_activity(session: "requests.Session", base_url: str, activity_id: str, timeout: int) -> dict | None:
    resp = session.get(f"{base_url}/api/activities/{activity_id}", timeout=timeout)
    if resp.status_code == 404:
        return None
    if resp.status_code != 200:
        raise RuntimeError(f"Fetch activity {activity_id} failed ({resp.status_code}): {resp.text}")
    return resp.json()


def cell_value(activity: dict, key: str):
    value = activity.get(key)
    if isinstance(value, list):
        return ", ".join(str(v) for v in value)
    return value


def load_ids(ids_file: str | None) -> list[str]:
    if not ids_file:
        return ACTIVITY_IDS
    lines = Path(ids_file).read_text(encoding="utf-8").splitlines()
    ids = [line.strip() for line in lines if line.strip()]
    if not ids:
        print(f"Error: no UUIDs found in {ids_file}")
        sys.exit(1)
    return ids


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Export activity metadata to an Excel file.")
    parser.add_argument("--ids-file", default=None,
                        help="Optional file with one activity UUID per line (defaults to the built-in list)")
    parser.add_argument("--output", default="activity-metadata.xlsx", help="Output .xlsx path")
    parser.add_argument("--base-url", default=os.environ.get("EVAL_BASE_URL", "http://localhost:5001"),
                        help="LEARN-Hub server base URL")
    parser.add_argument("--email", default=os.environ.get("EVAL_ADMIN_EMAIL", "admin@learnhub.com"),
                        help="Admin email")
    parser.add_argument("--password", default=os.environ.get("EVAL_ADMIN_PASSWORD"), help="Admin password")
    parser.add_argument("--request-timeout", type=int, default=60, help="Timeout in seconds for API requests")
    return parser.parse_args()


def main():
    args = parse_args()
    require_deps()

    if not args.password:
        print("Error: Admin password is required. Use --password or set EVAL_ADMIN_PASSWORD.")
        sys.exit(1)

    ids = load_ids(args.ids_file)
    output_path = Path(args.output).resolve()

    print(f"Logging in as {args.email} at {args.base_url}...")
    session = requests.Session()
    login(session, args.base_url, args.email, args.password, args.request_timeout)

    print(f"Fetching metadata for {len(ids)} activity(ies)...")
    rows = []
    not_found = []
    for activity_id in ids:
        try:
            activity = get_activity(session, args.base_url, activity_id, args.request_timeout)
        except Exception as exc:
            print(f"  ! {activity_id}: {exc}")
            rows.append({"id": activity_id, "name": f"ERROR: {exc}"})
            continue
        if activity is None:
            print(f"  - {activity_id}: not found")
            not_found.append(activity_id)
            rows.append({"id": activity_id, "name": "NOT FOUND"})
            continue
        print(f"  ✓ {activity_id}: {activity.get('name')}")
        rows.append(activity)

    workbook = Workbook()
    sheet = workbook.active
    sheet.title = "Activities"
    sheet.append([header for header, _ in COLUMNS])
    for activity in rows:
        sheet.append([cell_value(activity, key) for _, key in COLUMNS])

    # Reasonable, capped column widths for readability.
    for index, (header, _) in enumerate(COLUMNS, start=1):
        max_len = max([len(header)] + [len(str(cell_value(a, COLUMNS[index - 1][1]) or "")) for a in rows])
        sheet.column_dimensions[get_column_letter(index)].width = min(max(max_len + 2, 10), 60)
    sheet.freeze_panes = "A2"

    workbook.save(output_path)

    print()
    print("=" * 60)
    print(f"Wrote {len(rows)} row(s) to {output_path}")
    if not_found:
        print(f"{len(not_found)} activity(ies) not found:")
        for activity_id in not_found:
            print(f"  - {activity_id}")
    print("=" * 60)


if __name__ == "__main__":
    main()
