#!/usr/bin/env python3
"""Check every phone tool (DeviceTools.java) and local MCP tool has an entry in phone_app_mcp.TOOL_HINTS.

Without one, the MCP server falls back to marking the tool destructive with a generic title. Exits 1 on gaps.
"""
import re, sys
from pathlib import Path

root = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(root))
import phone_app_mcp  # noqa: E402

java = (root / "android-app/app/src/main/java/dev/phonepilot/DeviceTools.java").read_text()
names = set(re.findall(r'tool\("([a-z_]+)"', java)) | phone_app_mcp.LOCAL_NAMES
missing = sorted(names - set(phone_app_mcp.TOOL_HINTS))
extra = sorted(set(phone_app_mcp.TOOL_HINTS) - names)
print(f"{len(names)} tools, {len(phone_app_mcp.TOOL_HINTS)} hints")
for n in extra:
    print("note: hint for a tool the app no longer has:", n)
for n in missing:
    print("FAIL: no TOOL_HINTS entry for", n)
sys.exit(1 if missing else 0)
