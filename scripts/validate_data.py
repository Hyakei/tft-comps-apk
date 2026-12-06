#!/usr/bin/env python3
"""Validate the comp + stats data before a build (CI step + local check).

Catches the accident classes this project has actually hit:
- data.json / stats.json that do not parse (the v1.7 editor-paste corruption),
- bundled copies in assets/ drifting from the repo-root files,
- guides / stats entries referencing icon files that were never uploaded.

Usage: python3 scripts/validate_data.py [repo-root]
Exit code 0 = valid (warnings allowed), 1 = errors found.
"""
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else pathlib.Path(__file__).parent.parent
ASSETS = ROOT / "app" / "src" / "main" / "assets"

errors = []
warnings = []


def err(msg):
    errors.append(msg)


def warn(msg):
    warnings.append(msg)


def need_file(rel, why):
    if not (ASSETS / rel).is_file():
        err(f"missing asset {rel} ({why})")


def check_unit_entry(slug, section, e, items_idx):
    # e = [name, iconFile, ...]; items list at items_idx holds item apiNames.
    if not isinstance(e, list) or len(e) < 2:
        err(f"{slug}/{section}: malformed entry {e!r}")
        return
    need_file(f"units/{e[1]}", f"{slug}/{section} unit {e[0]}")
    items = e[items_idx] if len(e) > items_idx else []
    for api in items or []:
        need_file(f"items/{api}.webp", f"{slug}/{section} item on {e[0]}")


def main():
    # 1. data.json parses and has the expected top-level shape.
    try:
        data = json.loads((ROOT / "data.json").read_text())
    except Exception as ex:
        err(f"data.json does not parse: {ex}")
        data = None
    if data is not None:
        for key in ("patch", "tiers", "guides", "subs"):
            if key not in data:
                err(f"data.json missing top-level key {key!r}")

    # 2. The bundled copy in assets parses and equals data.json.
    try:
        bundled = json.loads((ASSETS / "data.json").read_text())
    except Exception as ex:
        err(f"assets/data.json does not parse: {ex}")
        bundled = None
    if data is not None and bundled is not None and bundled != data:
        err("assets/data.json != data.json (bundled fallback drifted)")

    # 2b. stats.json parses, has the expected top-level shape, its
    #     bundled copy matches, and its referenced icons exist.
    try:
        stats = json.loads((ROOT / "stats.json").read_text())
    except Exception as ex:
        err(f"stats.json does not parse: {ex}")
        stats = None
    try:
        bundled_stats = json.loads((ASSETS / "stats.json").read_text())
    except Exception as ex:
        err(f"assets/stats.json does not parse: {ex}")
        bundled_stats = None
    if stats is not None and bundled_stats is not None and bundled_stats != stats:
        err("assets/stats.json != stats.json (bundled fallback drifted)")
    if stats is not None:
        for key in ("patch", "units", "items", "traits"):
            if key not in stats:
                err(f"stats.json missing top-level key {key!r}")
        if isinstance(stats.get("units"), dict):
            for icon, u in stats["units"].items():
                need_file(f"units/{icon}", f"stats unit {u.get('name', icon)}")
                for t in u.get("traits") or []:
                    if t.get("api"):
                        need_file(
                            f"traits/{t['api']}.webp",
                            f"stats unit {u.get('name')} trait {t.get('name')}",
                        )
                for it in u.get("items") or []:
                    need_file(
                        f"items/{it['api']}.webp",
                        f"stats unit {u.get('name')} item {it.get('name')}",
                    )
        if isinstance(stats.get("items"), list):
            for it in stats["items"]:
                need_file(f"items/{it['api']}.webp", f"stats item {it.get('name')}")
                for h in it.get("holders") or []:
                    need_file(
                        f"units/{h['unit']}",
                        f"stats item {it.get('name')} holder",
                    )
        if isinstance(stats.get("traits"), list):
            for t in stats["traits"]:
                need_file(f"traits/{t['api']}.webp", f"stats trait {t.get('name')}")

    if data is None:
        return finish()
    tiers, guides, subs = data["tiers"], data["guides"], data["subs"]

    # 3. Every referenced icon exists.
    for slug, g in guides.items():
        for section in ("board", "early", "flex", "alt"):
            for e in g.get(section) or []:
                check_unit_entry(slug, section, e, 2)
        for row in g.get("pos") or []:
            for cell in row or []:
                if cell is not None:
                    check_unit_entry(slug, "pos", cell, 2)
        for e in g.get("lvlup") or []:
            check_unit_entry(slug, "lvlup", e, 3)
        thumb = g.get("thumb")
        if thumb:
            need_file(thumb, f"{slug} thumb")
        for api in g.get("iprio") or []:
            need_file(f"items/{api}.webp", f"{slug} item priority")
        reqaug = g.get("reqaug")
        if reqaug:
            need_file(f"augments/{reqaug[0]}.webp", f"{slug} required augment")
        for t in g.get("traits") or []:
            need_file(f"traits/{t[0]}.webp", f"{slug} trait {t[1]}")
        for u in g.get("unlock") or []:
            need_file(f"units/{u[1]}", f"{slug} unlock {u[0]}")

    # 4. Cross-references: sub-comp slugs must resolve to guides; tier rows
    #    in S/A/B/C should have guides (X rows may be link-out only).
    for parent, variants in subs.items():
        if parent not in guides:
            err(f"SUBS parent {parent} has no guide")
        for v in variants:
            if v[2] not in guides:
                err(f"SUBS variant {v[2]} (of {parent}) has no guide")
    for tier, comps in tiers:
        for name, slug in comps:
            if slug not in guides and tier != "X":
                warn(f"tier {tier} comp {name} ({slug}) has no in-app guide")

    return finish()


def finish():
    for w in warnings:
        print(f"WARNING: {w}")
    for e in errors:
        print(f"ERROR: {e}")
    print(f"validate_data: {len(errors)} error(s), {len(warnings)} warning(s)")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
