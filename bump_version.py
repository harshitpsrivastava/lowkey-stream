"""Unified Agile asset version checker and bumper for Lowkey."""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
TARGETS = [
    ("index.html", r"(?P<prefix>\?v=)(?P<num>\d+)"),
    ("service-worker.js", r"(?P<prefix>lowkey-shell-v)(?P<num>\d+)"),
    ("service-worker.js", r"(?P<prefix>\?v=)(?P<num>\d+)"),
    ("app.js", r"(?P<prefix>\./src/[a-z]+\.js\?v=)(?P<num>\d+)"),
    ("src/config.js", r'(?P<prefix>APP_VERSION = "v)(?P<num>\d+)(?=")'),
]


def collect_versions():
    found = {}
    for rel_path, pattern in TARGETS:
        text = (ROOT / rel_path).read_text(encoding="utf-8")
        nums = sorted({int(m.group("num")) for m in re.finditer(pattern, text)})
        found.setdefault(rel_path, set()).update(nums)
    return {k: sorted(v) for k, v in found.items()}


def main():
    args = sys.argv[1:]
    versions = collect_versions()
    unique_nums = {n for vals in versions.values() for n in vals}
    if len(unique_nums) != 1:
        print("Version mismatch detected across files:", versions, file=sys.stderr)
        if not args or args[0] == "--check":
            sys.exit(1)
    current = max(unique_nums) if unique_nums else 1
    if not args or args[0] == "--check":
        print(f"OK: All Lowkey assets aligned at v{current}")
        return

    raw_next = args[0].lstrip("v")
    if not raw_next.isdigit():
        print("Usage: python bump_version.py [--check | v109]", file=sys.stderr)
        sys.exit(2)
    next_num = int(raw_next)
    for rel_path, pattern in TARGETS:
        path = ROOT / rel_path
        text = path.read_text(encoding="utf-8")
        updated = re.sub(pattern, rf"\g<prefix>{next_num}", text)
        path.write_text(updated, encoding="utf-8")
    print(f"Bumped Lowkey assets from v{current} to v{next_num}")


if __name__ == "__main__":
    main()
