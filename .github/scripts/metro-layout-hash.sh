#!/usr/bin/env bash
# Print the SHA-256 hash of the Rust metro-layout image inputs.
# Mirrors .github/scripts/schematic-hash.sh so docker build only runs on code changes.
set -euo pipefail
root="${1:-apps/local-timetable/server-rs/crates/metro-layout}"
python3 - "$root" <<'PY'
from pathlib import Path
import hashlib
import sys

root = Path(sys.argv[1])
paths = [
    root / "Dockerfile",
    root / "Cargo.toml",
]
paths.extend(sorted((root / "src").rglob("*.rs")))
digest = hashlib.sha256()
for path in paths:
    if not path.is_file():
        continue
    digest.update(str(path.relative_to(root)).encode())
    digest.update(b"\0")
    digest.update(path.read_bytes())
    digest.update(b"\0")
print(digest.hexdigest())
PY
