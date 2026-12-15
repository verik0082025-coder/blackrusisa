#!/usr/bin/env python3
"""Build cache/manifest.json from a sha256sum list and a public HTTPS file base URL."""
import argparse
import json
from pathlib import Path
from urllib.parse import quote, urlsplit

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--cache", required=True, help="Path to CACHE CROWN directory")
    parser.add_argument("--checksums", required=True, help="Path to cache_sha256.txt")
    parser.add_argument("--base-url", required=True, help="Public HTTPS URL ending in /")
    parser.add_argument("--output", default="cache/manifest.json")
    args = parser.parse_args()

    parts = urlsplit(args.base_url)
    if parts.scheme != "https" or not parts.netloc:
        raise SystemExit("ERROR: --base-url must be a public HTTPS URL")
    base = args.base_url.rstrip("/") + "/"
    cache = Path(args.cache).resolve()
    entries = []

    for line in Path(args.checksums).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        try:
            digest, listed_path = line.split(None, 1)
        except ValueError:
            raise SystemExit("Invalid checksum line: " + line)
        relative = listed_path.strip().lstrip("*")
        if relative.startswith("./"):
            relative = relative[2:]
        file_path = (cache / relative).resolve()
        if not file_path.is_relative_to(cache) or not file_path.is_file():
            raise SystemExit("Missing or unsafe cache file: " + relative)
        if len(digest) != 64:
            raise SystemExit("Invalid SHA-256 for: " + relative)
        encoded_path = "/".join(quote(part, safe="") for part in relative.split("/"))
        entries.append({
            "path": relative,
            "url": base + encoded_path,
            "sha256": digest.lower(),
            "size": file_path.stat().st_size
        })

    if not entries:
        raise SystemExit("No files found in checksum list")
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps({"version": 1, "files": entries}, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"OK: {len(entries)} files -> {output}")

if __name__ == "__main__":
    main()
