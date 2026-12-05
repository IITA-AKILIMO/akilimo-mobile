#!/usr/bin/env python3
"""Fail when a translatable English string has no Kiswahili translation.

Usage: python scripts/check_translations.py

- sw (values-sw-rTZ) is enforced: a missing key fails the check, unless it is listed in
  scripts/translation_allowlist.txt (legal wording that stays English until the owner approves a translation).
- rw (values-rw-rRW) is enforced the same way.
- Placeholders (%1$s, %d, ...) must match the English string in every translated key.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"
ALLOWLIST = Path(__file__).with_name("translation_allowlist.txt")
SKIP_FILES = {"colors.xml", "themes.xml", "dimens.xml"}
PLACEHOLDER = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[sdf]")


def load(folder: Path) -> dict:
    """name -> text for every translatable string and plural in a values folder."""
    out = {}
    for f in sorted(folder.glob("*.xml")):
        if f.name in SKIP_FILES:
            continue
        for e in ET.parse(f).getroot():
            if e.tag not in ("string", "plurals", "string-array") or e.get("translatable") == "false":
                continue
            out[e.get("name")] = "".join("".join(i.itertext()) for i in e) if e.tag != "string" else "".join(e.itertext())
    return out


def main() -> int:
    allow = set()
    if ALLOWLIST.exists():
        allow = {l.strip() for l in ALLOWLIST.read_text(encoding="utf8").splitlines() if l.strip() and not l.startswith("#")}
    en = load(RES / "values")
    failed = False
    for locale, enforced in (("values-sw-rTZ", True), ("values-rw-rRW", True)):
        tr = load(RES / locale)
        missing = sorted(k for k in en if k not in tr and k not in allow)
        bad = sorted(k for k in tr if k in en and sorted(PLACEHOLDER.findall(en[k])) != sorted(PLACEHOLDER.findall(tr[k])))
        print(f"{locale}: {len(missing)} missing, {len(bad)} placeholder mismatches")
        for k in missing[:50]:
            print(f"  missing: {k}")
        if len(missing) > 50:
            print(f"  ... and {len(missing) - 50} more")
        for k in bad:
            print(f"  placeholder mismatch: {k}")
        if enforced and (missing or bad):
            failed = True
            print(f"::error::{locale} is out of date. Add the keys above or, for legal text, list them in scripts/translation_allowlist.txt.")
        elif not enforced and (missing or bad):
            print(f"::warning::{locale} has {len(missing)} missing strings and {len(bad)} placeholder mismatches (not enforced yet).")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
