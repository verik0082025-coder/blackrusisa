#!/usr/bin/env python3
"""Upload CACHE CROWN files as GitHub Release assets and publish cache/manifest.json.

Requirements: Python 3, curl, and a GitHub token in GH_TOKEN.
Each source file must be smaller than GitHub's 2 GiB per-asset limit.
"""
import hashlib
import json
import os
import subprocess
import sys
import shutil
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

OWNER = "verik0082025-coder"
REPO = "blackrusisa"
TAG = "crown-cache-v1"
TITLE = "CROWN game cache v1"
API = f"https://api.github.com/repos/{OWNER}/{REPO}"
MAX_ASSET = 2 * 1024**3

def api(method, url, token, payload=None):
    data = None if payload is None else json.dumps(payload).encode()
    req = urllib.request.Request(url, data=data, method=method, headers={
        "Authorization": f"Bearer {token}",
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "Content-Type": "application/json",
        "User-Agent": "VERZU-Cache-Uploader"
    })
    try:
        with urllib.request.urlopen(req, timeout=60) as response:
            raw = response.read()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", "replace")
        raise RuntimeError(f"GitHub API HTTP {exc.code}: {detail}") from exc

def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()

def main():
    if len(sys.argv) != 3:
        raise SystemExit('Usage: python upload_cache_release.py "/path/CACHE CROWN" "/path/cache_sha256.txt"')
    cache = Path(sys.argv[1]).resolve()
    checksum_file = Path(sys.argv[2]).resolve()
    if not cache.is_dir() or not checksum_file.is_file():
        raise SystemExit("Cache folder or checksum file was not found.")

    entries = []
    for line in checksum_file.read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        try:
            expected, listed = line.split(None, 1)
        except ValueError:
            raise SystemExit("Invalid checksum line: " + line)
        relative = listed.strip().lstrip("*")
        if relative.startswith("./"):
            relative = relative[2:]
        path = (cache / relative).resolve()
        if not path.is_relative_to(cache) or not path.is_file():
            raise SystemExit("Missing or unsafe file: " + relative)
        size = path.stat().st_size
        if size >= MAX_ASSET:
            raise SystemExit(f"File is at or above GitHub's 2 GiB asset limit: {relative}")
        actual = sha256(path)
        if actual.lower() != expected.lower():
            raise SystemExit("SHA-256 mismatch; cache was not changed, stopping at: " + relative)
        entries.append((relative, path, actual, size))

    if not entries:
        raise SystemExit("No files found in checksum list.")
    print(f"Verified {len(entries)} files. Total: {sum(x[3] for x in entries) / (1024**3):.2f} GiB")
    token = os.environ.get("GH_TOKEN", "").strip()
    if not token:
        raise SystemExit("PRECHECK OK. Next set GH_TOKEN. Do not paste the token into chat or save it in this script.")
    if not shutil.which("curl"):
        raise SystemExit("curl is missing. Install it with: pkg install curl")

    release_url = f"{API}/releases/tags/{TAG}"
    try:
        release = api("GET", release_url, token)
        print(f"Using existing release {TAG}")
    except RuntimeError as exc:
        if "HTTP 404" not in str(exc):
            raise
        release = api("POST", f"{API}/releases", token, {
            "tag_name": TAG,
            "name": TITLE,
            "body": "Public CROWN cache assets for VERZU Launcher.",
            "draft": False,
            "prerelease": False
        })
        print(f"Created release {TAG}")

    assets = {item["name"]: item for item in release.get("assets", [])}
    manifest_files = []
    for index, (relative, path, digest, size) in enumerate(entries, 1):
        safe_name = f"{index:03d}__" + "__".join(part.replace("%", "_") for part in relative.split("/"))
        existing = assets.get(safe_name)
        if existing:
            if existing.get("size") != size:
                raise SystemExit(f"Release already has an asset with a different size: {safe_name}. Change TAG in this script before retrying.")
            download_url = existing["browser_download_url"]
            print(f"[{index}/{len(entries)}] Already uploaded: {relative}")
        else:
            upload_url = release["upload_url"].split("{", 1)[0] + "?name=" + urllib.parse.quote(safe_name, safe="")
            command = [
                "curl", "--fail", "--silent", "--show-error", "--location",
                "--request", "POST",
                "--header", f"Authorization: Bearer {token}",
                "--header", "Accept: application/vnd.github+json",
                "--header", "Content-Type: application/octet-stream",
                "--data-binary", "@" + str(path),
                upload_url
            ]
            result = subprocess.run(command, capture_output=True, text=True)
            if result.returncode != 0:
                raise RuntimeError(f"Upload failed for {relative}: {result.stderr.strip()}")
            try:
                uploaded = json.loads(result.stdout)
            except json.JSONDecodeError:
                raise RuntimeError(f"GitHub returned an unreadable upload response for {relative}: {result.stdout[:500]}")
            download_url = uploaded["browser_download_url"]
            print(f"[{index}/{len(entries)}] Uploaded: {relative}")
        manifest_files.append({
            "path": relative,
            "url": download_url,
            "sha256": digest.lower(),
            "size": size
        })

    manifest = json.dumps({"version": 1, "files": manifest_files}, ensure_ascii=False, indent=2) + "\n"
    manifest_url = f"{API}/contents/cache/manifest.json"
    current = api("GET", manifest_url, token)
    import base64
    api("PUT", manifest_url, token, {
        "message": "Publish CROWN cache release manifest",
        "content": base64.b64encode(manifest.encode("utf-8")).decode("ascii"),
        "sha": current["sha"],
        "branch": "main"
    })
    print(f"SUCCESS: published manifest with {len(manifest_files)} files.")
    print(f"Release: https://github.com/{OWNER}/{REPO}/releases/tag/{TAG}")

if __name__ == "__main__":
    main()
