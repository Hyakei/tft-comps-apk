#!/usr/bin/env python3
"""Regenerate data.json (comp tiers/guides/subs) from TFT Academy + LBB.

Sources:
- Tier list + guides: TFT Academy tierlist API (?set=<SET> in common.py)
- Champions / traits / guide mainAugment: PocketBase https://api.tftacademy.com
  (better_champions, better_traits, better_guides, better_augments)
- Unlock conditions: Little Buddy Bot set page
  (https://www.littlebuddybot.com/en/set/), fetched live each sync.
  If LBB is unreachable or its markup changes, the sync FAILS rather
  than publishing stale unlock data (user decision, 2026-12-13).

Rules (settled with the user over several syncs — do not change casually):
- Non-public guides are HIDDEN from the tier list and Sub Comps,
  matching the Academy website (user decision 2026-12-17, reversing
  the 2026-12-03 keep-them choice). Guide data stays in data.json
  so favorites/recents still open.
- Classic Rock stays OUT (EXCLUDE) until the user says otherwise.
- Team codes pad the unit slots to 10 with '000' segments.
- Play style labels drop the cost except for rerolls ('4-Cost Fast 8' -> 'Fast 8').
- Display names are Academy guide titles, never slug-derived
  (titles change across patches while slugs stay).
- Variants group under FAMILIES (editorial; no source field exists).
  Sub Comps entries are the family's public members with real
  title/tier. A family whose parent is not a main row promotes its
  highest-tier public member; a public guide in no family and not
  a main row promotes itself — every public guide stays reachable
  from the main list, as on the website.
- Sona's board lists Rakan 3x with identical items (Academy data noise):
  exact-duplicate finalComp entries are deduped.

Usage: python3 scripts/sync_comps.py [out.json]   (default: repo data.json + assets copy)
"""
import json
import re
import sys
from pathlib import Path
from urllib.parse import quote

from common import (PATCH_FALLBACK, SET, SET_SLUG_PREFIX, get, slug,
                    parse_patch_label, team_code)  # scripts/common.py

ROOT = Path(__file__).parent.parent
EXCLUDE = {slug('classic-rock')}


def current_patch():
    """Patch label from the tierlist page, e.g. 'Patch 19.1c'.

    The tierlist API carries no patch field, which is why this was
    hardcoded — and why a stale label froze auto-sync
    2026-12-09..13. Falls back to PATCH_FALLBACK with a loud
    warning if the page/label can't be read, so a site redesign
    degrades to the old behaviour instead of breaking the sync.
    The validator still cross-checks all datasets, so a wrong
    label fails validation rather than publishing.
    """
    try:
        html = get('https://tftacademy.com/tierlist/comps').decode('utf-8', 'replace')
        label = parse_patch_label(html)
        if label:
            return label
        print('WARNING no Patch label on tierlist page; using', PATCH_FALLBACK,
              file=sys.stderr)
    except Exception as e:
        print(f'WARNING patch label unreadable ({e}); using {PATCH_FALLBACK}',
              file=sys.stderr)
    return PATCH_FALLBACK

# parent slug -> variant slugs (display order follows displayIndex)
FAMILIES = {
    slug('foxtrot-ahri'): [slug('ahri-alune'), slug('ahri-yuumi')],
    slug('goth-baddie'): [slug('vlad-romance')],
    slug('rock-idol'): [slug('ad-juggs-vayne'), slug('jazz-vayne')],
    slug('ad-juggs-vayne'): [slug('vayne-graves')],
    slug('ashe-lulu'): [slug('ashe-reroll')],
    slug('pentakayle'): [slug('jazz-pentakill')],
    slug('beach-rock'): [slug('graves-juggs'), slug('swiftstriker-graves'), slug('beach-spark')],
    slug('draven-viego'): [slug('draven-kaisa')],
    slug('ap-juggs-yuumi'): [slug('ap-juggs-kayle')],
}

# Unlock conditions from Little Buddy Bot's set page, keyed by
# lowercase apiName -> (condition, unlock level or None). LBB embeds
# the level in the text ("Level 7+ and ..."); it is split back out so
# the app keeps rendering its "· Lv N" suffix. Keying by apiName (not
# display name) keeps forms apart: K/DA Akali and True Damage Akali
# have different conditions. Fail-loud by design: no snapshot fallback.
UNLOCK_ALIASES = {
    # Guides field Seraphine's Indie form; LBB marks the unlock on her
    # Superstar form row.
    'da_seraphine19_indie': 'da_seraphinesuperstar19',
}

def fetch_unlockables():
    import html as html_mod
    doc = get('https://www.littlebuddybot.com/en/set/').decode('utf-8', 'replace')
    out = {}
    for api, row in re.findall(
            r'<tr[^>]*data-k="ch-([^"]+)"[^>]*data-unlock="1"[^>]*>(.*?)</tr>',
            doc, re.S):
        m = re.search(r'class="ulc">(.*?)</span></span>', row, re.S)
        if not m:
            continue
        text = re.sub(r'<img[^>]*>', ' ', m.group(1))
        text = ' '.join(html_mod.unescape(re.sub(r'<[^>]+>', ' ', text)).split())
        text = text.replace(' .', '.').replace(' ,', ',')
        level = None
        lm = re.match(r'Level (\d+)\+ and (.+)', text)
        if lm:
            level, text = int(lm.group(1)), lm.group(2)
        out[api] = (text, level)
    if len(out) < 20:
        raise RuntimeError(
            f'LBB unlock parse found only {len(out)} champions; '
            'markup changed or page broken — refusing to sync unlocks')
    print(f'lbb unlockables: {len(out)}', file=sys.stderr)
    return out

UNLOCKABLES = fetch_unlockables()

WORD_MAP = {
    'kda': 'K/DA', 'jaxdd': 'JAXDD', 'hes': "He's", 'cant': "Can't",
    'dancin': "Dancin'", 'prancin': "Prancin'", 'n': "n'", 'kaisa': "Kai'Sa",
    'ez': 'Ez',
}
PLACEHOLDER_ITEM = 'TFT_Emblem_CHANGEME'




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


def display_name(comp_slug):
    rest = comp_slug.removeprefix(SET_SLUG_PREFIX)
    if rest.startswith('r-and-b-'):
        return 'R&B ' + display_name(slug(rest[len('r-and-b-'):]))
    return ' '.join(WORD_MAP.get(w, w.capitalize()) for w in rest.split('-'))


def play_label(style):
    if 'Reroll' in style:
        return style
    return re.sub(r'^\d+-Cost ', '', style)


def main():
    api = json.loads(get(f'https://tftacademy.com/api/tierlist/comps?set={SET}'))
    # Academy drafts carry an empty compSlug (e.g. "ReneGraves (copy)",
    # unpublished, created 2026-12-04) — skip them, they have no usable
    # slug/title and would otherwise trip the orphan-guide guard.
    drafts = [g for g in api['guides'] if not g.get('compSlug')]
    if drafts:
        print('NOTE skipped %d draft guide(s) with no compSlug: %s' % (
            len(drafts), [g.get('title') for g in drafts]))
    api_guides = [g for g in api['guides'] if g['compSlug'] and g['compSlug'] not in EXCLUDE]
    by_slug = {g['compSlug']: g for g in api_guides}

    champs = {c['apiName']: c for c in pb_all('better_champions', f'(set={SET})')}
    traits_pb = {t['apiName']: t for t in pb_all('better_traits')}
    pb_guides = {g['compSlug']: g for g in pb_all('better_guides', f'(set={SET})')}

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

    def board_team_code(board_units):
        return team_code(champs[u['apiName']].get('hexIndex') or ''
                         for u in board_units)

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
            key = u['apiName'].lower()
            key = UNLOCK_ALIASES.get(key, key)
            if key in UNLOCKABLES and key not in unlock_seen:
                unlock_seen.add(key)
                cond, level = UNLOCKABLES[key]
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
        out['teamcode'] = board_team_code(final)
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

    # Non-public guides are hidden from the tier list, matching
    # the Academy website (user decision 2026-12-17, reversing the
    # 2026-12-03 keep-them choice). Their guide data stays in
    # guides_out so favorites/recents still open; they just get
    # no main row and are never promoted.
    mains = sorted((g for g in api_guides
                    if g['displayIndex'] < 1000 and g.get('isPublic')),
                   key=lambda g: g['displayIndex'])
    # Family promotion: Academy marks variants with displayIndex
    # >= 1000 and shows them in their tier row on the website, but
    # the app list only carries mains, reaching variants through
    # the parent guide's Sub Comps. When a family's parent drops
    # out of the mains (19.2: Foxtrot Ahri), every variant becomes
    # unreachable from the list. Promote the family's best-tier
    # member to a main row so the family always has an entry
    # point; families with a main member are untouched.
    main_slugs = {g['compSlug'] for g in mains}
    tier_rank = {'S': 0, 'A': 1, 'B': 2, 'C': 3, 'X': 4}
    for parent, children in FAMILIES.items():
        members = [parent] + list(children)
        if any(m in main_slugs for m in members):
            continue
        candidates = [by_slug[m] for m in members
                      if m in by_slug and by_slug[m].get('isPublic')]
        if not candidates:
            continue
        best = min(candidates,
                   key=lambda g: (tier_rank.get(g['tier'], 9),
                                  g['displayIndex']))
        mains.append(best)
        main_slugs.add(best['compSlug'])
        print(f"NOTE promoted {best['compSlug']} ({best['tier']}) to "
              f"main row: family parent {parent} is not a main")
    # Orphan promotion: a variant Academy shows in its tier row
    # but that belongs to no FAMILIES entry (19.2: Chordekaiser,
    # Senna Steel) would otherwise be unreachable in the app list
    # — the validator only warns. Promote every guide that is
    # neither a main nor reachable through a family's Sub Comps
    # to a main row in its own tier, matching the website.
    reachable = set(main_slugs)
    for parent, children in FAMILIES.items():
        reachable.add(parent)
        reachable.update(children)
    for g in api_guides:
        if g['compSlug'] not in reachable and g.get('isPublic'):
            mains.append(g)
            main_slugs.add(g['compSlug'])
            print(f"NOTE promoted orphan {g['compSlug']} ({g['tier']}) "
                  f"to main row: not in any family")
    mains.sort(key=lambda g: g['displayIndex'])
    tiers = []
    for tier in ['S', 'A', 'B', 'C', 'X']:
        # Academy's own title, not a slug-derived name: titles
        # change across patches while slugs stay (19.2 renamed
        # Jazz Pentakill's guide to Swiftstriker Kayle), and
        # slug-derived names silently diverged from the website.
        rows = [[g['title'], g['compSlug']] for g in mains if g['tier'] == tier]
        if rows:
            tiers.append([tier, rows])

    # Sub Comps entries are the family's PUBLIC members (parent
    # included when public), with Academy's real title/tier — the
    # website's family dropdown exactly. Non-public members
    # (19.2: Foxtrot Ahri) stay out, matching the tier list.
    subs = {}
    for parent, children in FAMILIES.items():
        entries = []
        for member in [parent] + sorted(
                children, key=lambda s: by_slug[s]['displayIndex']):
            mg = by_slug.get(member)
            if mg is not None and mg.get('isPublic'):
                entries.append([mg['title'], mg['tier'], member])
        subs[parent] = entries

    reachable = {slug for _, rows in tiers for _, slug in rows}
    for parent, entries in subs.items():
        reachable.add(parent)
        reachable.update(slug for _, _, slug in entries)
    orphans = sorted(set(guides_out) - reachable)
    if orphans:
        print('WARNING unreachable guides (not in tiers/subs):', orphans)

    data = {'patch': current_patch(), 'tiers': tiers, 'guides': guides_out, 'subs': subs}
    text = json.dumps(data, ensure_ascii=False, separators=(',', ':'))

    out_path = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'data.json'
    out_path.write_text(text)
    if len(sys.argv) <= 1:
        (ROOT / 'app' / 'src' / 'main' / 'assets' / 'data.json').write_text(text)
    print(f'wrote {out_path}: {len(text)} bytes, {len(guides_out)} guides, '
          f'{sum(len(r) for _, r in tiers)} main rows, {len(subs)} families')


if __name__ == '__main__':
    main()
