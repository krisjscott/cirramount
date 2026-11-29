#!/usr/bin/env bash
set -euo pipefail

client_json="${CIRRAMOUNT_GOOGLE_OAUTH_JSON:-}"
[[ -n "$client_json" ]] || exit 0
[[ -f "$client_json" ]] || { echo 'CIRRAMOUNT_GOOGLE_OAUTH_JSON must name a Desktop OAuth client JSON file.' >&2; exit 1; }
jar_file="${1:?Pass the application jar path}"
python3 - "$client_json" <<'PY'
import json, pathlib, sys
data = json.loads(pathlib.Path(sys.argv[1]).read_text())
installed = data.get('installed', {})
if not installed.get('client_id', '').endswith('.apps.googleusercontent.com') or not installed.get('client_secret'):
    raise SystemExit('Expected a Google Desktop OAuth client JSON with client_id and client_secret.')
PY
stage="$(mktemp -d)"
trap 'rm -rf -- "$stage"' EXIT
mkdir -p "$stage/dev/cloudmount"
install -m 600 "$client_json" "$stage/dev/cloudmount/google-oauth.json"
jar uf "$jar_file" -C "$stage" dev/cloudmount/google-oauth.json
