#!/usr/bin/env python3
"""Validate the comp + stats data before a build (CI step + local check).

Catches the accident classes this project has actually hit:
- data.json / stats.json that do not parse (the v1.7 editor-paste corruption),
- bundled copies in assets/ drifting from the repo-root files,
- guides / stats entries referencing icon files that were never uploaded,
- near-empty payloads: an upstream API change returning 200 with no
  guides/units must fail here instead of being auto-committed by the
  sync workflow and bundled into the next release.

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

# Minimum-content floors (current-set baseline, Dec 2026: 52 guides / 40 tier
# rows / 91 units / 144 items / 111 traits). The sync workflow auto-commits
# whatever the upstream APIs return; without floors, an empty-but-200
# upstream response would silently poison data.json/stats.json and the
# bundled assets. Adjust on a set rollover.
MIN_GUIDES = 48
MIN_TIER_ROWS = 30
MIN_STATS_UNITS = 85
MIN_STATS_ITEMS = 132
MIN_STATS_TRAITS = 102
MIN_AUGMENTS = 330


def err(msg):
    errors.append(msg)


def warn(msg):
    warnings.append(msg)


def need_file(rel, why):
    # rel is built from upstream-supplied names in the JSON: a
    # '../' in one must not let the check pass by pointing at a
    # file outside assets/ (the app could never load it anyway).
    path = (ASSETS / rel).resolve()
    if not path.is_relative_to(ASSETS.resolve()):
        err(f"asset path escapes assets/: {rel} ({why})")
        return
    if not path.is_file():
        err(f"missing asset {rel} ({why})")
        return
    if path.stat().st_size < 64:
        err(f"asset {rel} ({why}) is suspiciously small ({path.stat().st_size} bytes) — truncated?")
        return
    if rel.endswith(".webp"):
        with path.open("rb") as fh:
            head = fh.read(12)
        if len(head) < 12 or head[:4] != b"RIFF" or head[8:12] != b"WEBP":
            err(f"asset {rel} ({why}) is not a valid WebP file")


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
    data_keys_ok = False
    if data is not None:
        data_keys_ok = True
        for key in ("patch", "tiers", "guides", "subs"):
            if key not in data:
                data_keys_ok = False
                err(f"data.json missing top-level key {key!r}")
        if isinstance(data.get("guides"), dict) and len(data["guides"]) < MIN_GUIDES:
            err(f"data.json has only {len(data['guides'])} guides "
                f"(expected >= {MIN_GUIDES}) — upstream returned too little?")
        if isinstance(data.get("tiers"), list):
            rows = sum(len(r[1]) for r in data["tiers"]
                       if isinstance(r, list) and len(r) > 1 and isinstance(r[1], list))
            if rows < MIN_TIER_ROWS:
                err(f"data.json has only {rows} tier rows "
                    f"(expected >= {MIN_TIER_ROWS}) — upstream returned too little?")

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
        if isinstance(stats.get("units"), dict) and len(stats["units"]) < MIN_STATS_UNITS:
            err(f"stats.json has only {len(stats['units'])} units "
                f"(expected >= {MIN_STATS_UNITS}) — upstream returned too little?")
        if isinstance(stats.get("items"), list) and len(stats["items"]) < MIN_STATS_ITEMS:
            err(f"stats.json has only {len(stats['items'])} items "
                f"(expected >= {MIN_STATS_ITEMS}) — upstream returned too little?")
        if isinstance(stats.get("traits"), list) and len(stats["traits"]) < MIN_STATS_TRAITS:
            err(f"stats.json has only {len(stats['traits'])} traits "
                f"(expected >= {MIN_STATS_TRAITS}) — upstream returned too little?")
        if isinstance(stats.get("units"), dict):
            for icon, u in stats["units"].items():
                if not isinstance(u, dict):
                    err(f"stats unit {icon}: malformed entry {u!r}")
                    continue
                need_file(f"units/{icon}", f"stats unit {u.get('name', icon)}")
                for t in u.get("traits") or []:
                    if t.get("api"):
                        need_file(
                            f"traits/{t['api']}.webp",
                            f"stats unit {u.get('name')} trait {t.get('name')}",
                        )
                for it in u.get("items") or []:
                    api = it.get("api") if isinstance(it, dict) else None
                    if not api:
                        err(f"stats unit {u.get('name')}: malformed item entry {it!r}")
                        continue
                    need_file(
                        f"items/{api}.webp",
                        f"stats unit {u.get('name')} item {it.get('name')}",
                    )
        if isinstance(stats.get("items"), list):
            for it in stats["items"]:
                api = it.get("api") if isinstance(it, dict) else None
                if not api:
                    err(f"stats item: malformed entry {it!r}")
                    continue
                need_file(f"items/{api}.webp", f"stats item {it.get('name')}")
                for h in it.get("holders") or []:
                    unit = h.get("unit") if isinstance(h, dict) else None
                    if not unit:
                        err(f"stats item {it.get('name')}: malformed holder {h!r}")
                        continue
                    need_file(
                        f"units/{unit}",
                        f"stats item {it.get('name')} holder",
                    )
        if isinstance(stats.get("traits"), list):
            for t in stats["traits"]:
                api = t.get("api") if isinstance(t, dict) else None
                if not api:
                    err(f"stats trait: malformed entry {t!r}")
                    continue
                need_file(f"traits/{api}.webp", f"stats trait {t.get('name')}")

    # Coverage: every unit shown in a guide must resolve in
    # stats.json, or its tile is dead on tap (the popup lookup is
    # by icon filename). sync_stats.py keeps a minimal fallback
    # entry for guide units without a source record; this check
    # is what notices if that fallback ever stops covering one.
    if data is not None and stats is not None \
            and isinstance(stats.get("units"), dict):
        seen = {}
        for slug, g in (data.get("guides") or {}).items():
            for section in ("board", "early", "flex", "alt", "lvlup", "unlock"):
                for e in g.get(section) or []:
                    if isinstance(e, list) and len(e) >= 2 and e[1]:
                        seen.setdefault(e[1], (e[0], slug))
        for icon, (name, slug) in sorted(seen.items()):
            if icon not in stats["units"]:
                err(f"guide unit {name} ({icon}, e.g. {slug}) has no "
                    f"stats.json entry — tile will be dead on tap")

    # 2c. augments.json parses, bundled copy matches, and every tierlisted
    # augment has a detail entry and an icon file.
    try:
        augments_data = json.loads((ROOT / "augments.json").read_text())
    except Exception as ex:
        err(f"augments.json does not parse: {ex}")
        augments_data = None
    try:
        bundled_augments = json.loads((ASSETS / "augments.json").read_text())
    except Exception as ex:
        err(f"assets/augments.json does not parse: {ex}")
        bundled_augments = None
    if augments_data is not None and bundled_augments is not None and bundled_augments != augments_data:
        err("assets/augments.json != augments.json (bundled fallback drifted)")
    if augments_data is not None:
        for key in ("patch", "lists", "augments"):
            if key not in augments_data:
                err(f"augments.json missing top-level key {key!r}")
        details = augments_data.get("augments")
        if isinstance(details, dict) and len(details) < MIN_AUGMENTS:
            err(f"augments.json has only {len(details)} augments "
                f"(expected >= {MIN_AUGMENTS}) — upstream returned too little?")
        if isinstance(augments_data.get("lists"), list):
            for entry in augments_data["lists"]:
                tiers = entry.get("tiers") if isinstance(entry, dict) else None
                if not isinstance(tiers, dict):
                    err(f"augments list entry malformed: {entry!r}")
                    continue
                for tier, apis in tiers.items():
                    for api in apis or []:
                        if not isinstance(details, dict) or api not in details:
                            err(f"augments rarity={entry.get('rarity')} stage={entry.get('stage')} "
                                f"tier {tier}: {api} has no detail entry")
                        need_file(f"augments/{api}.webp", f"augment {api}")

    # 2d. lbb.json (Little Buddy Bot reference tables): parses, bundled
    #     copy matches, and the four tables have their full shape.
    try:
        lbb = json.loads((ROOT / "lbb.json").read_text())
    except Exception as ex:
        err(f"lbb.json does not parse: {ex}")
        lbb = None
    try:
        bundled_lbb = json.loads((ASSETS / "lbb.json").read_text())
    except Exception as ex:
        err(f"assets/lbb.json does not parse: {ex}")
        bundled_lbb = None
    if lbb is not None and bundled_lbb is not None and bundled_lbb != lbb:
        err("assets/lbb.json != lbb.json (bundled fallback drifted)")
    if lbb is not None:
        for key in ("patch", "shopOdds", "augmentOdds", "playerDamage", "encounters",
                    "prismaticTraits", "collabOrbs", "eightBit", "trueDamage",
                    "hyperpop", "twistedFate"):
            if key not in lbb:
                err(f"lbb.json missing top-level key {key!r}")
        shop = lbb.get("shopOdds") if isinstance(lbb.get("shopOdds"), dict) else {}
        levels = shop.get("levels") or []
        if [e.get("level") for e in levels if isinstance(e, dict)] != list(range(3, 11)):
            err(f"lbb shopOdds levels incomplete: {[e.get('level') for e in levels if isinstance(e, dict)]}")
        for e in levels:
            if isinstance(e, dict) and len(e.get("odds") or []) != 5:
                err(f"lbb shop level {e.get('level')}: odds must have 5 entries")
        if len(shop.get("bags") or []) != 5:
            err(f"lbb shopOdds bags: expected 5, got {len(shop.get('bags') or [])}")
        combos = lbb.get("augmentOdds") or []
        if len(combos) < 12:
            err(f"lbb augmentOdds has only {len(combos)} combos (expected >= 12)")
        for e in combos:
            if not isinstance(e, dict) or len(e.get("tiers") or []) != 3 or len(e.get("slotOdds") or []) != 3:
                err(f"lbb augmentOdds row malformed: {e!r}")
                break
        base = (lbb.get("playerDamage") or {}).get("base") or []
        if len(base) != 8:
            err(f"lbb playerDamage base: expected 8 stages, got {len(base)}")
        encounters = lbb.get("encounters") or []
        if len(encounters) < 20:
            err(f"lbb encounters has only {len(encounters)} entries (expected >= 20)")
        for e in encounters:
            if not isinstance(e, dict) or not e.get("name") or not e.get("champion") or e.get("pct") is None:
                err(f"lbb encounter malformed: {e!r}")
                break
        prismatic = lbb.get("prismaticTraits") or []
        if len(prismatic) < 5:
            err(f"lbb prismaticTraits has only {len(prismatic)} rows (expected >= 5)")
        for e in prismatic:
            if isinstance(e, dict) and e.get("icon"):
                need_file(f"augments/{e['icon']}", f"prismatic trait {e.get('trait')}")
        collab = lbb.get("collabOrbs") or []
        if len(collab) != 4 or any(len(s.get("entries") or []) < 3 for s in collab if isinstance(s, dict)):
            err(f"lbb collabOrbs incomplete: {len(collab)} stages")
        if len(lbb.get("eightBit") or []) != 8:
            err(f"lbb eightBit: expected 8 thresholds, got {len(lbb.get('eightBit') or [])}")
        td = lbb.get("trueDamage") or []
        if len(td) < 12 or any(not t.get("entries") for t in td if isinstance(t, dict)):
            err(f"lbb trueDamage incomplete: {len(td)} thresholds")
        hyper = lbb.get("hyperpop") or {}
        if len(hyper.get("milestones") or []) < 15:
            err(f"lbb hyperpop milestones: {len(hyper.get('milestones') or [])}")
        for pool in hyper.get("pools") or []:
            if not pool.get("label"):
                err(f"lbb hyperpop pool without label: {pool!r}")
                break
        tf = lbb.get("twistedFate") or {}
        if len(tf.get("normal") or []) < 5 or len(tf.get("special") or []) < 5:
            err("lbb twistedFate incomplete: normal/special hands")
        for hand in (tf.get("normal") or []):
            loots = hand.get("loots") or []
            if loots and all(not l.get("rewards") and not l.get("label") for l in loots):
                err(f"lbb twistedFate hand {hand.get('hand')!r} has no loot content")
                break

    # 2e. doubleup.json (MetaTFT Double Up): optional dataset, so
    #     absence is fine (its sync step is continue-on-error);
    #     when present it must parse, match the bundled copy, and
    #     carry comps — a truncated publish must not ship.
    doubleup = None
    if (ROOT / "doubleup.json").exists():
        try:
            doubleup = json.loads((ROOT / "doubleup.json").read_text())
        except Exception as ex:
            err(f"doubleup.json does not parse: {ex}")
        try:
            bundled_du = json.loads((ASSETS / "doubleup.json").read_text())
            if doubleup is not None and bundled_du != doubleup:
                err("assets/doubleup.json != doubleup.json (bundled fallback drifted)")
        except Exception as ex:
            err(f"assets/doubleup.json does not parse: {ex}")
        if doubleup is not None and not doubleup.get("comps"):
            err("doubleup.json has no comps")

    # Patch labels must agree across all datasets; a scraper
    # drifting to a new patch (or a stale hardcode) is an error, not
    # a silently mixed-version bundle.
    patch_values = {
        name: obj.get("patch")
        for name, obj in (("data.json", data), ("stats.json", stats),
                          ("augments.json", augments_data), ("lbb.json", lbb),
                          ("doubleup.json", doubleup))
        if isinstance(obj, dict) and obj.get("patch")
    }
    # Letter suffixes are hotfix labels (19.2b): sources flip at
    # different times (Academy 19.2b while LBB still says 19.2),
    # so compare the numeric base; a real patch gap still fails.
    bases = {v.rstrip('abcdefghijklmnopqrstuvwxyz')
             for v in patch_values.values()}
    if len(bases) > 1:
        err(f"patch mismatch across datasets: {patch_values}")

    if data is None or not data_keys_ok:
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
    reachable = set(subs.keys())
    for variants in subs.values():
        reachable.update(v[2] for v in variants if len(v) > 2)
    for _, comps in tiers:
        reachable.update(slug for _, slug in comps)
    for slug in guides:
        if slug not in reachable:
            warn(f"guide {slug} is not reachable from tiers/subs (kept, but unlisted)")

    # 5. Recommended augments per guide must resolve to a detail entry
    # and an icon (checked against augments.json from section 2c).
    aug_details = augments_data.get("augments") if isinstance(augments_data, dict) else None
    if isinstance(aug_details, dict):
        for slug, g in guides.items():
            for api in g.get("augs") or []:
                if api not in aug_details:
                    err(f"{slug}: recommended augment {api} has no detail entry")
                need_file(f"augments/{api}.webp", f"{slug} recommended augment {api}")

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
