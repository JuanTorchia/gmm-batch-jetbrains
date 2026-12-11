"""Download the pinned real-world corpus listed in test/corpus/sources.json into .cache/batch-corpus."""
import hashlib
import json
import pathlib
import sys
import urllib.parse
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
TARGET = ROOT / ".cache" / "batch-corpus"


def main():
    sources = json.loads((ROOT / "test" / "corpus" / "sources.json").read_text(encoding="utf-8"))["files"]
    for entry in sources:
        destination = TARGET / entry["repo"] / entry["path"]
        if destination.exists() and hashlib.sha256(destination.read_bytes()).hexdigest() == entry["sha256"]:
            continue
        url = f"https://raw.githubusercontent.com/{entry['repo']}/{entry['commit']}/{urllib.parse.quote(entry['path'])}"
        with urllib.request.urlopen(url, timeout=60) as response:
            data = response.read()
        actual = hashlib.sha256(data).hexdigest()
        if actual != entry["sha256"]:
            sys.exit(f"SHA-256 mismatch for {url}: expected {entry['sha256']}, got {actual}")
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_bytes(data)
    print(f"{len(sources)} corpus files ready in {TARGET}")


if __name__ == "__main__":
    main()
