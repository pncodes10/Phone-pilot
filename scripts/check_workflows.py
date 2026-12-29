#!/usr/bin/env python3
"""Fail if a GitHub Actions workflow uses an action that is not pinned to a full 40-hex commit SHA."""
import pathlib
import re
import sys

root = pathlib.Path(__file__).resolve().parent.parent / ".github" / "workflows"
bad = []
n = 0
for f in sorted(list(root.glob("*.yml")) + list(root.glob("*.yaml"))):
    for i, line in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
        m = re.match(r"\s*(?:-\s*)?uses:\s*([^\s#]+)", line)
        if not m:
            continue
        ref = m.group(1).strip("'\"")
        if ref.startswith("./"):
            continue                      # a local action in this repository
        n += 1
        if not re.fullmatch(r"[\w.-]+/[\w./-]+@[0-9a-f]{40}", ref):
            bad.append(f"{f.name}:{i}: {ref}")
if bad:
    print("Actions must be pinned to a full commit SHA (with the version as a trailing comment):")
    print("\n".join(bad))
    sys.exit(1)
print(f"{n} workflow actions, all pinned to commit SHAs")
