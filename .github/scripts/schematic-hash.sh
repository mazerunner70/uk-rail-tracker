#!/usr/bin/env bash
# Print the hash of the schematic image inputs. Contract: docs/impl/v0.55/README.md, cd-schematic-image.
set -euo pipefail
root="${1:-apps/local-timetable/server}"
python3 - "$root" <<'PY'
from pathlib import Path
import hashlib
import sys

root = Path(sys.argv[1])
paths = [
    root / "lambda/schematic_process/Dockerfile",
    root / "lambda/schematic_process/requirements.txt",
    root / "layout/requirements.txt",
    root / "layout/metro_layout.py",
    root / "data/station-geo.json",
]
paths.extend(sorted((root / "lambda/schematic_process").glob("*.py")))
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
