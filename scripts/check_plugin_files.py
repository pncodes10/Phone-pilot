#!/usr/bin/env python3
"""Check the tracked files against the Claude plugin directory limits.

The plugin folder is the repo root, so every tracked file counts: at most 512 files, each non-image file at most
256 KiB, and no binaries other than images and fonts. Prints each offender and exits 1 if there are any.
"""
import os, subprocess, sys

MAX_FILES, MAX_BYTES = 512, 256 * 1024
MEDIA = {".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico", ".ttf", ".otf", ".woff", ".woff2"}
# Known binaries that are allowed for now, with the reason (the reviewer still sees them).
ALLOWED = {"android-app/gradle/wrapper/gradle-wrapper.jar": "Gradle wrapper, needed by the CI build"}

files = subprocess.run(["git", "ls-files", "-z"], capture_output=True, text=True, check=True).stdout.split("\0")
files = [f for f in files if f]
bad, notes = [], []
if len(files) > MAX_FILES:
    bad.append(f"{len(files)} files (limit {MAX_FILES})")
for f in files:
    ext = os.path.splitext(f)[1].lower()
    with open(f, "rb") as fh:
        data = fh.read()
    if ext not in MEDIA and len(data) > MAX_BYTES:
        bad.append(f"{f}: {len(data)} bytes (limit {MAX_BYTES})")
    if ext not in MEDIA and b"\0" in data[:8192]:
        (notes if f in ALLOWED else bad).append(f"{f}: binary" + (f" (allowed: {ALLOWED[f]})" if f in ALLOWED else ""))

print(f"{len(files)} tracked files")
for n in notes:
    print("note:", n)
for b in bad:
    print("FAIL:", b)
sys.exit(1 if bad else 0)
