#!/usr/bin/env python3
"""Regenerate doubleup.json (Double Up comps) from MetaTFT.

Double Up has no editorial guides anywhere we can mirror (Academy
covers ranked only), so this publishes MetaTFT's clustered comp
data for queue 1160 instead: overall avg placement/games per
cluster, the most common board at levels 7/8/9, and the top
3-item build per unit. Names/tiers are derived to match the
MetaTFT website's presentation (main trait + carry; avg bands
estimated from the site) because the API clusters carry neither
— the app labels the source so nobody mistakes these for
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
    # Bands estimated from the MetaTFT website (user asked to
    # match it 2026-12-20; their S included avg 4.09 while our
    # original S<=4.05 left one comp in S). MetaTFT does not
    # publish thresholds, so these are an estimate, not theirs.
    return 'S' if avg <= 4.10 else 'A' if avg <= 4.25 else \
        'B' if avg <= 4.40 else 'C'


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
        # MetaTFT's traits_list names the board's ACTIVE traits,
        # but its numeric suffix is the breakpoint tier reached
        # (DA_Mosher19_1 = Slayer tier 1), not the unit count —
        # publishing it showed "Slayer 3" for a 6-Slayer board
        # (user-spotted 2026-12-20). Keep MetaTFT's active set
        # (it already excludes inactive traits and role
        # pseudo-traits like Attack Fighter) and count units
        # from Academy trait contributions instead; unique
        # traits naturally count 1.
        # MetaTFT boards occasionally list a unit twice (cluster
        # 431002 level 8: Amumu/Draven/Kai'Sa x2, verified in the
        # raw payload 2026-12-21 — it is their most-played board,
        # so the board stays as source). Derivatives must not
        # double-count: trait counts are per UNIQUE unit, or
        # Trickshot reads 6 instead of 4.
        counts = {}
        for api in dict.fromkeys(units):
            for trait_api, n in ((champs.get(api) or {})
                                 .get('traitContributions') or {}).items():
                counts[trait_api] = counts.get(trait_api, 0) + n
        traits = []
        for raw in (board.get('traits_list') or '').split('&'):
            if not raw:
                continue
            api, _, tier = raw.rpartition('_')
            if api in trait_names and tier.isdigit() \
                    and counts.get(api):
                traits.append([api, trait_names[api], counts[api]])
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

        # Name like the MetaTFT website: main trait + top carry
        # ("Slayer Viego", "Pentakill Mordekaiser Mel",
        # "Renegade Qiyana" — verified against the site
        # 2026-12-20). Carry = most 3-item-build games in the
        # cluster; a second carry is named only when it is a
        # high-cost unit with a real share of those games (Mel,
        # 4-cost at 38% of Mordekaiser's, is named; Amumu and
        # Evelynn, 3-costs at 87%/53%, are not — a pure share
        # threshold cannot reproduce the site's names).
        build_games = {}
        for row in cluster_builds.get('builds') or []:
            if row.get('num_items') == 3 and row['unit'] in final_units:
                build_games[row['unit']] = \
                    build_games.get(row['unit'], 0) + row['count']
        ranked = sorted(build_games.items(), key=lambda kv: -kv[1])
        if ranked:
            top_api, top_games = ranked[0]
            carry_names = [unit_entry(top_api)[0]]
            if len(ranked) > 1:
                second_api, second_games = ranked[1]
                second_cost = (champs.get(second_api) or {}).get('cost', 0)
                if second_cost >= 4 and second_games >= 0.30 * top_games:
                    carry_names.append(unit_entry(second_api)[0])
        else:
            # No build data (should not happen): fall back to the
            # highest-cost unit so the row still has a name.
            top_api = max(final_units,
                          key=lambda a: (champs.get(a) or {}).get('cost', 0))
            carry_names = [unit_entry(top_api)[0]]
        # Main trait = highest active count on the final board
        # (real unit counts since the 2026-12-20 fix above),
        # excluding per-unit unique traits; ties go to a trait
        # the top carry contributes to, then alphabetical for
        # determinism.
        carry_traits = set(
            (champs.get(top_api) or {}).get('traitContributions') or {})
        named_traits = [
            t for t in boards[final_level]['traits']
            if 'UniqueTrait' not in t[0] and 'SuperstarTrait' not in t[0]
        ] or boards[final_level]['traits']
        main_trait = ''
        if named_traits:
            main_trait = max(
                named_traits,
                key=lambda t: (t[2], t[0] in carry_traits, t[1]))[1]
        name = ' '.join([main_trait] + carry_names).strip()

        comps.append({
            'id': cluster,
            'name': name,
            'tier': tier_of(avg),
            'avg': round(avg, 2),
            'games': games,
            'boards': boards,
            'builds': carry_builds,
            # hexIndex only exists for known champions; an unknown
            # unit would produce a short code the game rejects, so
            # publish no code rather than a wrong one.
            # Dedupe duplicate board units (see board_entry):
            # encoding a unit twice makes a code the game
            # misreads; unique units in board order, padded
            # to 10 slots by team_code as usual.
            'teamcode': team_code(
                champs[a].get('hexIndex') or ''
                for a in dict.fromkeys(final_units))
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
