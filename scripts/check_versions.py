#!/usr/bin/env python3
"""Check that the plugin, marketplace entry, PyPI package, MCP Registry entry and MCP server share one version,
and that server.json's title and description fit the MCP Registry's limit (its publish step refuses longer ones).

The Android app (android-app/app/build.gradle) is versioned on its own and only printed for reference.
Prints every version found and exits 1 if they differ.
"""
import json, re, sys
from pathlib import Path

root = Path(__file__).resolve().parent.parent
found = {}
found[".claude-plugin/plugin.json"] = json.loads((root / ".claude-plugin/plugin.json").read_text())["version"]
for p in json.loads((root / ".claude-plugin/marketplace.json").read_text())["plugins"]:
    found[f".claude-plugin/marketplace.json ({p['name']})"] = p.get("version")
server = json.loads((root / "server.json").read_text())
found["server.json"] = server["version"]
for i, pkg in enumerate(server.get("packages", [])):
    found[f"server.json packages[{i}]"] = pkg.get("version")
found["pyproject.toml"] = re.search(r'(?m)^version\s*=\s*"([^"]+)"', (root / "pyproject.toml").read_text()).group(1)
found["phone_app_mcp.py"] = re.search(r'(?m)^__version__\s*=\s*"([^"]+)"', (root / "phone_app_mcp.py").read_text()).group(1)

app = re.search(r"versionName\s+'([^']+)'", (root / "android-app/app/build.gradle").read_text())
for k, v in found.items():
    print(f"{v or 'MISSING':10} {k}")
print(f"{app.group(1) if app else '?':10} android-app (app version, for reference)")
if len(set(found.values())) != 1 or None in found.values():
    print("FAIL: versions differ", file=sys.stderr)
    sys.exit(1)
for field in ("title", "description"):      # server.schema.json: maxLength 100
    if len(server.get(field, "")) > 100:
        print(f"FAIL: server.json {field} is {len(server[field])} characters; the MCP Registry allows 100", file=sys.stderr)
        sys.exit(1)
print("OK")
