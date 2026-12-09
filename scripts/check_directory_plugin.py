#!/usr/bin/env python3
"""Check that directory-plugin/ (the Claude Directory edition: skill and docs only) matches the main plugin.

Its skill and icon must be identical to the root copies, its version must match, and it may hold only file types the
directory accepts from unverified publishers (Markdown, text, JSON, YAML, images). Exits 1 on any difference.
"""
import filecmp, json, sys
from pathlib import Path

root = Path(__file__).resolve().parent.parent
d = root / "directory-plugin"
bad = []
cmp = filecmp.dircmp(root / "skills", d / "skills")
def walk(c, rel=""):
    for n in c.left_only + c.right_only + c.diff_files + c.funny_files:
        bad.append(f"skills/{rel}{n} differs between the root plugin and directory-plugin/")
    for n, sub in c.subdirs.items():
        walk(sub, f"{rel}{n}/")
walk(cmp)
if not filecmp.cmp(root / ".claude-plugin/icon.png", d / ".claude-plugin/icon.png", shallow=False):
    bad.append("icon.png differs")
main = json.loads((root / ".claude-plugin/plugin.json").read_text())
ed = json.loads((d / ".claude-plugin/plugin.json").read_text())
if ed.get("version") != main.get("version"):
    bad.append(f"version {ed.get('version')} != {main.get('version')}")
for k in ("mcpServers", "hooks", "userConfig", "commands", "agents"):
    if k in ed:
        bad.append(f"directory-plugin manifest has {k}")
ok = {".md", ".txt", ".json", ".yaml", ".yml", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".ico"}
for f in d.rglob("*"):
    if f.is_file() and f.suffix.lower() not in ok:
        bad.append(f"{f.relative_to(root)}: file type not accepted by the directory")
for b in bad:
    print("FAIL:", b)
print("OK" if not bad else f"{len(bad)} problem(s); copy the root skill/icon into directory-plugin/")
sys.exit(1 if bad else 0)
