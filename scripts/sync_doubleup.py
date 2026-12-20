#!/usr/bin/env python3
"""Regenerate doubleup.json (Double Up comps) from MetaTFT.

Double Up has no editorial guides anywhere we can mirror (Academy
covers ranked only), so this publishes MetaTFT's clustered comp
data for queue 1160 instead: overall avg placement/games per
cluster, the most common board at levels 7/8/9, and the top
3-item build per unit. Names/tiers are derived (two highest-cost
units; avg-placement bands) because MetaTFT clusters carry
neither — the app labels the source so nobody mistakes these for
Academy guides.

Unit names/costs/hexIndex come from Academy PocketBase champions:
MetaTFT unit apiNames match Academy's verbatim (verified
2026-12-20, 94/94), which also keeps icons and team codes
consistent with data.json. Self-contained on purpose: it must not
depend on sync_stats having run first, and the workflow runs it
continue-on-error so a MetaTFT outage never blocks the ranked
datasets.

Usage: python3 scripts/sync_doubleup.py [out.json]
       (default: repo doubleup.json + assets copy)
"""
import json
import sys
from pathlib import Path
from urllib.parse import quote

from common import SET, current_patch, get, team_code  # scripts/common.py

ROOT = Path(__file__).parent.parent
QUEUE = 1160  # Double Up; 1100 is ranked
# Below this a cluster's avg is noise (a few hundred games swing
# it by whole tiers), so it would mislead more than inform.
MIN_GAMES = 1000
LEVELS = ('7', '8', '9')


def pb_all(collection, filt=None):
    items, page = [], 1
    while True:
        url = f'https://api.tftacademy.com/api/collections/{collection}/records?perPage=500&page={page}'
        if filt:
            url += '&filter=' + quote(filt)
        data = json.loads(get(url))
        items.extend(data['items'])
        if page >= data['totalPages']:
            return items
        page += 1


def icon_file(api_name):
    # Same special case as sync_comps: Ahri's icon predates the
    # DA_19_ naming the rest of the set uses.
    return 'DA_Ahri19.webp' if api_name == 'DA_19_Ahri' else api_name + '.webp'


def tier_of(avg):
    # Bands settled with the user from the approved mockup; avg
    # placement in Double Up runs lower than ranked (4 teams), so
    # these are tighter than the Stats tab's unit bands.
    return 'S' if avg <= 4.05 else 'A' if avg <= 4.20 else \
        'B' if avg <= 4.35 else 'C'


def main():
    options = json.loads(get(
        f'https://api-hc.metatft.com/tft-comps-api/comp_options?queue={QUEUE}'))
    builds = json.loads(get(
        f'https://api-hc.metatft.com/tft-comps-api/comp_builds?queue={QUEUE}'))
    results = options.get('results') or {}
    boards_by_cluster = results.get('options') or {}
    overall = results.get('overall') or {}
    if not boards_by_cluster or not overall:
        raise SystemExit('MetaTFT comp_options returned no Double Up data')

    champs = {c['apiName']: c
              for c in pb_all('better_champions', f'(set={SET})')}
    trait_names = {t['apiName']: t['name']
                   for t in pb_all('better_traits')}

    def unit_entry(api):
        c = champs.get(api)
        if c is None:
            # Unknown unit (new form upstream): keep the row
            # readable instead of sinking the whole dataset; the
            # missing icon renders as a placeholder tile.
            return [api.removeprefix('DA_'), icon_file(api), 0]
        return [c['name'], icon_file(api), c['cost']]

    def board_entry(board):
        units = [a for a in board['units_list'].split('&') if a]
        traits = []
        for raw in (board.get('traits_list') or '').split('&'):
            if not raw:
                continue
            api, _, count = raw.rpartition('_')
            if api in trait_names and count.isdigit():
                traits.append([api, trait_names[api], int(count)])
        traits.sort(key=lambda e: (-e[2], e[1]))
        return {
            'units': [unit_entry(a) for a in units],
            'traits': traits,
            'avg': round(board['avg'], 2),
            'games': board['count'],
        }, units

    comps = []
    for cluster, overall_rows in overall.items():
        if not overall_rows:
            continue
        avg = overall_rows[0]['avg']
        games = overall_rows[0]['count']
        if games < MIN_GAMES:
            continue
        levels = boards_by_cluster.get(cluster) or {}
        boards = {}
        units_by_level = {}
        for level in LEVELS:
            candidates = levels.get(level) or []
            if not candidates:
                continue
            # Most-played board, not best-avg: the avg-optimal
            # board is a small-sample outlier nobody can force.
            best = max(candidates, key=lambda b: b['count'])
            boards[level], units_by_level[level] = board_entry(best)
        if not boards:
            continue
        # Level 8 is the comp's identity board (name, row icons,
        # team code): level 9 adds a flex slot that renames comps
        # after a unit most games never field.
        final_level = '8' if '8' in boards else max(boards, key=int)
        final_units = units_by_level[final_level]

        # Top 3-item build per unit on the final board, by games
        # for the same small-sample reason as boards above.
        cluster_builds = (builds.get('results') or {}).get(cluster, {})
        best_build = {}
        for row in cluster_builds.get('builds') or []:
            if row.get('num_items') != 3 or row['unit'] not in final_units:
                continue
            cur = best_build.get(row['unit'])
            if cur is None or row['count'] > cur['count']:
                best_build[row['unit']] = row
        carry_builds = [
            [unit_entry(api)[0], icon_file(api), row['buildName'],
             round(row['avg'], 2), row['count']]
            for api, row in sorted(
                best_build.items(), key=lambda kv: -kv[1]['count'])
        ]

        final = boards[final_level]['units']
        carries = sorted(final, key=lambda u: -u[2])[:2]
        comps.append({
            'id': cluster,
            'name': ' & '.join(u[0] for u in carries),
            'tier': tier_of(avg),
            'avg': round(avg, 2),
            'games': games,
            'boards': boards,
            'builds': carry_builds,
            # hexIndex only exists for known champions; an unknown
            # unit would produce a short code the game rejects, so
            # publish no code rather than a wrong one.
            'teamcode': team_code(
                champs[a].get('hexIndex') or '' for a in final_units)
            if all(a in champs for a in final_units) else None,
        })

    if not comps:
        raise SystemExit('no Double Up comps passed the games floor')
    comps.sort(key=lambda c: c['avg'])
    data = {'patch': current_patch(), 'comps': comps}
    text = json.dumps(data, ensure_ascii=False, separators=(',', ':'))

    out_path = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'doubleup.json'
    out_path.write_text(text)
    if len(sys.argv) <= 1:
        (ROOT / 'app' / 'src' / 'main' / 'assets' / 'doubleup.json').write_text(text)
    print(f'wrote {out_path}: {len(text)} bytes, {len(comps)} comps, '
          f'top {comps[0]["name"]} avg {comps[0]["avg"]}')


if __name__ == '__main__':
    main()
