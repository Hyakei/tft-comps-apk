#!/usr/bin/env python3
"""Regenerate data.json (comp tiers/guides/subs) from TFT Academy + Mobalytics.

Sources:
- Tier list + guides: https://tftacademy.com/api/tierlist/comps?set=19
- Champions / traits / guide mainAugment: PocketBase https://api.tftacademy.com
  (better_champions, better_traits, better_guides, better_augments)
- Unlock conditions: Mobalytics Set 19 unlockables table
  (https://mobalytics.gg/tft/unlocks), snapshotted in UNLOCKABLES below
  (the page 403s from scripts; refresh the snapshot via the browser).

Rules (settled with the user over several syncs — do not change casually):
- Non-public guides are KEPT (the app intentionally carries more than the site).
- Classic Rock stays OUT (EXCLUDE) until the user says otherwise.
- Team codes pad the unit slots to 10 with '000' segments.
- Play style labels drop the cost except for rerolls ('4-Cost Fast 8' -> 'Fast 8').
- Main-list display names are slug-derived; variant names use guide titles.
- Variants group under FAMILIES (editorial; no source field exists).
- Sona's board lists Rakan 3x with identical items (Academy data noise):
  exact-duplicate finalComp entries are deduped.

Usage: python3 scripts/sync_comps.py [out.json]   (default: repo data.json + assets copy)
"""
import json
import re
import sys
import urllib.request
from pathlib import Path
from urllib.parse import quote

ROOT = Path(__file__).parent.parent
PATCH = '19.1b'  # label shown on tftacademy.com/tierlist/comps
EXCLUDE = {'set-19-classic-rock'}

# parent slug -> variant slugs (display order follows displayIndex)
FAMILIES = {
    'set-19-foxtrot-ahri': ['set-19-ahri-alune', 'set-19-ahri-yuumi'],
    'set-19-goth-baddie': ['set-19-vlad-romance'],
    'set-19-rock-idol': ['set-19-ad-juggs-vayne', 'set-19-jazz-vayne'],
    'set-19-ad-juggs-vayne': ['set-19-vayne-graves'],
    'set-19-ashe-lulu': ['set-19-ashe-reroll'],
    'set-19-pentakayle': ['set-19-jazz-pentakill'],
    'set-19-beach-rock': ['set-19-graves-juggs', 'set-19-swiftstriker-graves', 'set-19-beach-spark'],
    'set-19-draven-viego': ['set-19-draven-kaisa'],
    'set-19-ap-juggs-yuumi': ['set-19-ap-juggs-kayle'],
}

# name -> (cost, condition, unlock level or None); Mobalytics, 2026-12-03
UNLOCKABLES = {
    'Kobuko': (1, '2-star Ziggs with 1 item', None),
    'Ashe': (2, 'A Beach Pop Champion with 2 items.', None),
    'Lulu': (2, 'Have your Hyperpop Champions cast 10 times with the trait active.', None),
    'Samira': (2, '2 items on a Classical, Renegade, or Trickshot Champion.', None),
    'Seraphine': (2, 'Reroll 4 times before Stage 2 Carousel.', None),
    'Tristana': (2, 'Get 5 kills with Hyperpop Active', None),
    'Evelynn': (3, '3 unique K/DA or Renegade Champions.', None),
    'Tibbers': (3, '2-star Annie with 1 item', None),
    'Alistar': (4, 'A Chain Vest equipped to a Caster or Marksman.', 7),
    'Alune': (4, '4 unique Heartsteel or Prodigy Champions.', 7),
    'Jinx': (4, '3 items on an Ionic Spark or Hitmaker Champion.', 7),
    'Kayle': (4, '4 unique Pentakill or Swiftstriker Champions.', 7),
    'Thresh': (4, 'Have enemies spend 275 seconds Captivated by Classical.', None),
    'Vayne': (4, '5 unique star levels of Rock or Trickshot', 7),
    'Wukong': (4, 'Allies deal 25000 damage while fielding Xayah.', None),
    'Yasuo': (4, '7 unique star levels of True Damage or Slayer Champions.', 7),
    'Zac': (4, '5 unique Beach Pop or Juggernaut Champions.', 7),
    'Akali': (5, '12 unique star levels of K/DA without True Damage Akali unlocked.', None),
    'Aphelios': (5, '2-star Alune or Yone.', None),
    'Gwen': (5, 'Ionic Spark fans cheer 250 times.', None),
    'Janna': (5, 'Earn 25 interest while fielding Xayah.', None),
    'Lee Sin': (5, 'Deal 40 player damage while fielding Xayah.', None),
    'Mordekaiser': (5, '9 unique star levels of Pentakill', None),
    'Pyke': (5, 'Have 85 or more Gold at the end of combat.', 7),
    'Taliyah': (5, 'A Champion of each cost starts in a Beach Pop hex.', None),
    'Teemo': (5, 'Collect 900 Hyperpop Hype.', None),
    'Vladimir': (5, 'Only 1 Champion in the two front rows of the battlefield.', 8),
    'Baron Nashor': (7, "Collect all 5 members of Baron's ensemble. Deal 60000 damage with your strongest Malzahar.", None),
    'Rakan': (7, 'Win 4 combats in a row at Level 8+. Lose 3 combats in a row at Level 8+.', None),
    'Smeech': (7, 'Have 9 or more non-unique traits active.', 9),
    'Sona': (7, 'Collab Champions are inspired 20 times.', 10),
}

WORD_MAP = {
    'kda': 'K/DA', 'jaxdd': 'JAXDD', 'hes': "He's", 'cant': "Can't",
    'dancin': "Dancin'", 'prancin': "Prancin'", 'n': "n'", 'kaisa': "Kai'Sa",
    'ez': 'Ez',
}
PLACEHOLDER_ITEM = 'TFT_Emblem_CHANGEME'


def get(url):
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})
    return urllib.request.urlopen(req, timeout=60).read()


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
    return 'DA_Ahri19.webp' if api_name == 'DA_19_Ahri' else api_name + '.webp'


def display_name(slug):
    rest = slug.removeprefix('set-19-')
    if rest.startswith('r-and-b-'):
        return 'R&B ' + display_name('set-19-' + rest[len('r-and-b-'):])
    return ' '.join(WORD_MAP.get(w, w.capitalize()) for w in rest.split('-'))


def play_label(style):
    if 'Reroll' in style:
        return style
    return re.sub(r'^\d+-Cost ', '', style)


def main():
    api = json.loads(get('https://tftacademy.com/api/tierlist/comps?set=19'))
    # Academy drafts carry an empty compSlug (e.g. "ReneGraves (copy)",
    # unpublished, created 2026-12-04) — skip them, they have no usable
    # slug/title and would otherwise trip the orphan-guide guard.
    drafts = [g for g in api['guides'] if not g.get('compSlug')]
    if drafts:
        print('NOTE skipped %d draft guide(s) with no compSlug: %s' % (
            len(drafts), [g.get('title') for g in drafts]))
    api_guides = [g for g in api['guides'] if g['compSlug'] and g['compSlug'] not in EXCLUDE]
    by_slug = {g['compSlug']: g for g in api_guides}

    champs = {c['apiName']: c for c in pb_all('better_champions', '(set=19)')}
    traits_pb = {t['apiName']: t for t in pb_all('better_traits')}
    pb_guides = {g['compSlug']: g for g in pb_all('better_guides', '(set=19)')}

    def champ(api_name):
        c = champs[api_name]
        return c['name'], c['cost']

    def clean_items(items):
        return [i for i in (items or []) if i != PLACEHOLDER_ITEM]

    def unit_entry(u):
        name, cost = champ(u['apiName'])
        return [name, icon_file(u['apiName']), clean_items(u.get('items')), cost]

    def dedupe_final(final):
        seen, out = set(), []
        for u in final:
            key = (u['apiName'], tuple(u.get('items') or []), u.get('stars'))
            if key not in seen:
                seen.add(key)
                out.append(u)
        return out

    def trait_level(trait, count):
        bps = list(trait.get('breakpoints') or [])
        colors = list(trait.get('colors') or [])
        cut = len(bps)
        for i in range(1, len(bps)):
            if bps[i] < bps[i - 1]:
                cut = i
                break
        level = 0
        for i in range(min(cut, len(bps), len(colors))):
            if count >= bps[i]:
                level = colors[i]
        return level

    def guide_traits(board_units):
        counts = {}
        for u in board_units:
            for t, n in (champs[u['apiName']].get('traitContributions') or {}).items():
                counts[t] = counts.get(t, 0) + n
            for item in u.get('items') or []:
                m = re.match(r'(DA_.+19)_Emblem$', item, re.IGNORECASE)
                if m:
                    for t in traits_pb:
                        if t.lower() == m.group(1).lower():
                            counts[t] = counts.get(t, 0) + 1
        out = []
        for t, n in counts.items():
            if n < 1:
                continue
            rec = traits_pb.get(t)
            if rec is None:
                continue
            out.append([t, rec['name'], n, trait_level(rec, n)])
        out.sort(key=lambda e: (-e[2], e[1]))
        return out

    def team_code(board_units):
        segs = []
        for u in board_units:
            hx = champs[u['apiName']].get('hexIndex') or ''
            if hx:
                segs.append(hx)
        assert len(segs) <= 10, f'team code overflow: {len(segs)} segments'
        return '02' + ''.join(segs) + '000' * (10 - len(segs)) + 'TFTSet19'

    old = json.loads((ROOT / 'data.json').read_text())
    guides_out = {}
    for slug, g in by_slug.items():
        final = dedupe_final(g['finalComp'])
        board = [unit_entry(u) for u in final]

        pos = [[None] * 7 for _ in range(4)]
        for u in final:
            idx = u['boardIndex']
            name, cost = champ(u['apiName'])
            pos[idx // 7][idx % 7] = [name, icon_file(u['apiName']),
                                      clean_items(u.get('items')), cost, u.get('stars', 2)]

        flex, flex_seen = [], set()
        board_apis = {u['apiName'] for u in final}
        board_by_api = {u['apiName']: u for u in final}
        for u in g.get('maxCap') or []:
            for pre in u.get('predecessors') or []:
                if pre in board_apis and pre not in flex_seen:
                    flex_seen.add(pre)
                    flex.append(unit_entry(board_by_api[pre]))
            if u['apiName'] not in flex_seen:
                flex_seen.add(u['apiName'])
                flex.append(unit_entry(u))

        lvlup = []
        for u in g.get('levelUpUnits') or []:
            level = None
            for pre in u.get('predecessors') or []:
                m = re.match(r'TFT_Flex_Lv(\d+)$', pre)
                if m:
                    level = int(m.group(1))
            if level is None:
                raise ValueError(f'{slug}: levelUpUnit without flex level: {u}')
            name, cost = champ(u['apiName'])
            lvlup.append([name, icon_file(u['apiName']), level, clean_items(u.get('items')), cost])

        import html as html_mod
        esc = lambda s: html_mod.escape(s or '', quote=False)
        body = ''.join(f"\n   <h4>{esc(t['stage'])}</h4><p>{esc(t['tip'])}</p>" for t in g.get('tips') or [])
        if g.get('augmentsTip'):
            body += f"\n   <h4>Level 9 cap</h4><p>{esc(g['augmentsTip'])}</p>"

        reqaug = None
        ma = (pb_guides.get(slug) or {}).get('mainAugment')
        if ma:
            rec = json.loads(get(f'https://api.tftacademy.com/api/collections/better_augments/records/{ma}'))
            reqaug = [rec['apiName'], rec['name']]
        else:
            stored = (old['guides'].get(slug) or {}).get('reqaug')
            augs = g.get('augments') or []
            if stored and augs and augs[0].get('apiName') == stored[0]:
                reqaug = stored

        unlock, unlock_seen = [], set()
        # Unlock requirements are calculated ONLY from the Main Board
        # (finalComp). Early / flex / level-up / alt units still sync and
        # render as usual — they are just not passed into this calculation.
        scan = list(final)
        for u in scan:
            name, cost = champ(u['apiName'])
            if name in UNLOCKABLES and name not in unlock_seen:
                unlock_seen.add(name)
                _, cond, level = UNLOCKABLES[name]
                if level:
                    cond = f'{cond} · Lv {level}'
                unlock.append([name, icon_file(u['apiName']), cost, cond])

        out = {}
        out['style'] = g['metaTitle']
        out['thumb'] = 'units/' + icon_file(g['mainChampion']['apiName'])
        if g.get('difficulty') == 'HARD':
            out['hard'] = True
        out['board'] = board
        out['early'] = [unit_entry(u) for u in g.get('earlyComp') or []]
        out['flex'] = flex
        out['pos'] = pos
        out['teamcode'] = team_code(final)
        out['play'] = play_label(g['style'])
        out['body'] = body
        out['iprio'] = [c['apiName'] for c in g.get('carousel') or []]
        if lvlup:
            out['lvlup'] = lvlup
        alt = [unit_entry(u) for u in g.get('altBuilds') or []]
        if alt:
            out['alt'] = alt
        if reqaug:
            out['reqaug'] = reqaug
        # X Tier (situational) comps carry a sub-rating on the Academy
        # site, encoded in the guide's sticker field: 9 -> A, 10 -> B,
        # 11 -> C. The app shows it as a letter badge on the comp card.
        if g.get('tier') == 'X':
            xbadge = {9: 'A', 10: 'B', 11: 'C'}.get(g.get('sticker') or 0)
            if xbadge:
                out['xbadge'] = xbadge
        augs = []
        for a in g.get('augments') or []:
            if isinstance(a, dict) and a.get('apiName') and a.get('disabled') is not True:
                if a['apiName'] not in augs:
                    augs.append(a['apiName'])
        if augs:
            out['augs'] = augs
        aug_types = [t for t in (g.get('augmentTypes') or []) if isinstance(t, str) and t]
        if aug_types:
            out['augTypes'] = aug_types
        out['traits'] = guide_traits(final)
        if unlock:
            out['unlock'] = unlock
        guides_out[slug] = out

    mains = sorted((g for g in api_guides if g['displayIndex'] < 1000),
                   key=lambda g: g['displayIndex'])
    tiers = []
    for tier in ['S', 'A', 'B', 'C', 'X']:
        rows = [[display_name(g['compSlug']), g['compSlug']] for g in mains if g['tier'] == tier]
        if rows:
            tiers.append([tier, rows])

    subs = {}
    for parent, children in FAMILIES.items():
        entries = []
        for child in sorted(children, key=lambda s: by_slug[s]['displayIndex']):
            cg = by_slug[child]
            entries.append([cg['title'], cg['tier'], child])
        subs[parent] = entries

    reachable = {slug for _, rows in tiers for _, slug in rows}
    for parent, entries in subs.items():
        reachable.add(parent)
        reachable.update(slug for _, _, slug in entries)
    orphans = sorted(set(guides_out) - reachable)
    if orphans:
        print('WARNING unreachable guides (not in tiers/subs):', orphans)

    data = {'patch': PATCH, 'tiers': tiers, 'guides': guides_out, 'subs': subs}
    text = json.dumps(data, ensure_ascii=False, separators=(',', ':'))

    out_path = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'data.json'
    out_path.write_text(text)
    if len(sys.argv) <= 1:
        (ROOT / 'app' / 'src' / 'main' / 'assets' / 'data.json').write_text(text)
    print(f'wrote {out_path}: {len(text)} bytes, {len(guides_out)} guides, '
          f'{sum(len(r) for _, r in tiers)} main rows, {len(subs)} families')


if __name__ == '__main__':
    main()
