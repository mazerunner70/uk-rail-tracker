#!/usr/bin/env bash
# Write the live API and login settings into the built web screen.
# Usage: cd-inject-web.sh <index.html> <cloudfront-domain> <cognito-domain> <cognito-client-id>
set -euo pipefail
[[ $# -eq 4 ]] || { echo "usage: cd-inject-web.sh <index.html> <domain> <cognito-domain> <client-id>" >&2; exit 1; }
python3 - "$@" <<'PY'
from pathlib import Path
import sys

path, domain, cognito_domain, client = sys.argv[1:]
for name, value in (("domain", domain), ("cognito domain", cognito_domain), ("client id", client)):
    if not value or value == "null":
        raise SystemExit(f"missing {name}")

html = Path(path).read_text()
site = f"https://{domain}/"
replacements = [
    ('name="api-base" content=""', 'name="api-base" content="/api"'),
    ('name="api-base" content="/api"', 'name="api-base" content="/api"'),
    ('name="cognito-domain" content=""', f'name="cognito-domain" content="{cognito_domain}"'),
    ('name="cognito-client-id" content=""', f'name="cognito-client-id" content="{client}"'),
    ('name="cognito-redirect-uri" content=""', f'name="cognito-redirect-uri" content="{site}"'),
    ('name="cognito-logout-uri" content=""', f'name="cognito-logout-uri" content="{site}"'),
]
for old, new in replacements:
    if old in html:
        html = html.replace(old, new)

needed = [
    'name="api-base" content="/api"',
    f'name="cognito-domain" content="{cognito_domain}"',
    f'name="cognito-client-id" content="{client}"',
    f'name="cognito-redirect-uri" content="{site}"',
    f'name="cognito-logout-uri" content="{site}"',
]
missing = [item for item in needed if item not in html]
if missing:
    raise SystemExit("the web screen is missing login settings")
Path(path).write_text(html)
PY
