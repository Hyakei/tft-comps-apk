#!/usr/bin/env python3
"""Regenerate lbb.json (Little Buddy Bot reference tables) from the web.

Sources (English pages, static HTML tables):
- Shop odds:      https://www.littlebuddybot.com/en/shop-odds/
- Augment odds:   https://www.littlebuddybot.com/en/augment-odds/
- Player damage:  https://www.littlebuddybot.com/en/player-damage/
- Encounter odds: https://www.littlebuddybot.com/en/encounter-odds/
- Trait tables:   prismatic-traits, collab, eight-bit, true-damage,
                  hyperpop, twisted-fate (loot/reward tables whose
                  entries are icons — identified via img alt/tooltip)

The site lays its tables out on a spanned grid (colspan/rowspan), so
this parser expands cells onto a full grid before the per-table
extractors read columns by index. Cells keep their token stream
(text + ('IMG', alt, data-tip) tokens) because reward tables encode
items as icons with multiplier badges. Anything unexpected (missing
table, short rows, unparseable numbers) fails the sync loudly
instead of writing a half-empty payload; validate_data.py re-checks
the floors.

Output: lbb.json at repo root + app/src/main/assets/lbb.json.

Usage: python3 scripts/sync_lbb.py
"""
import json
import re
import sys
import urllib.request
from html.parser import HTMLParser
from pathlib import Path

ROOT = Path(__file__).parent.parent
ASSETS = ROOT / 'app' / 'src' / 'main' / 'assets'
BASE = 'https://www.littlebuddybot.com/en'

PAGES = {
    'shop': f'{BASE}/shop-odds/',
    'augment': f'{BASE}/augment-odds/',
    'damage': f'{BASE}/player-damage/',
    'encounter': f'{BASE}/encounter-odds/',
    'prismatic': f'{BASE}/prismatic-traits/',
    'collab': f'{BASE}/collab/',
    'eightbit': f'{BASE}/eight-bit/',
    'truedamage': f'{BASE}/true-damage/',
    'hyperpop': f'{BASE}/hyperpop/',
    'twistedfate': f'{BASE}/twisted-fate/',
}


_FETCH_CACHE = {}


def get(url):
    # Memoized per run: patch_of() and tables_of() ask for the same
    # page, and fetching it twice risks reading two site versions.
    if url not in _FETCH_CACHE:
        req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})
        _FETCH_CACHE[url] = urllib.request.urlopen(req, timeout=60).read().decode('utf-8', 'replace')
    return _FETCH_CACHE[url]


class TableParser(HTMLParser):
    """Collect every <table> as rows of (tokens, rowspan, colspan) cells.

    A cell's tokens are plain strings and IMG tuples
    ('IMG', alt, data-tip) in document order — reward tables put the
    valuable information (which item, how many) on the icon and its
    multiplier badge, not in bare text.
    """

    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.tables = []
        self.cur = None      # current table: list of rows
        self.row = None      # current row: list of cells
        self.cell = None     # current cell text parts
        self.span = (1, 1)

    def handle_starttag(self, tag, attrs):
        if tag == 'table' and self.cur is None:
            self.cur = []
        elif self.cur is not None and tag == 'tr' and self.row is None:
            self.row = []
        elif self.row is not None and tag in ('td', 'th') and self.cell is None:
            a = dict(attrs)
            try:
                rs = int(a.get('rowspan') or 1)
            except ValueError:
                rs = 1
            try:
                cs = int(a.get('colspan') or 1)
            except ValueError:
                cs = 1
            self.cell = []
            self.span = (rs, cs)
        elif self.cell is not None and tag == 'img':
            a = dict(attrs)
            self.cell.append(('IMG', a.get('alt', '') or '', a.get('data-tip', '') or ''))
        if self.cell is not None and tag in ('div', 'p', 'br', 'li'):
            self.cell.append(' ')

    def handle_endtag(self, tag):
        if tag == 'table' and self.cur is not None and self.row is None:
            self.tables.append(self.cur)
            self.cur = None
        elif tag == 'tr' and self.row is not None and self.cur is not None:
            self.cur.append(self.row)
            self.row = None
        elif tag in ('td', 'th') and self.cell is not None:
            self.row.append((self.cell,) + self.span)
            self.cell = None
        elif self.cell is not None and tag in ('div', 'p', 'li'):
            self.cell.append(' ')

    def handle_data(self, data):
        if self.cell is not None:
            self.cell.append(data)


def expand(rows):
    """Expand (tokens, rowspan, colspan) rows onto a rectangular grid.

    Rowspan-carried cells repeat in following rows; colspan tails
    become empty cells, matching how the site's columns read.
    """
    grid = []
    pending = {}  # col -> (tokens, rows_left_after_current)
    for raw in rows:
        out = []
        col = 0
        idx = 0
        while idx < len(raw) or any(c >= col for c in pending):
            if col in pending:
                toks, left = pending[col]
                out.append(toks)
                if left <= 1:
                    del pending[col]
                else:
                    pending[col] = (toks, left - 1)
                col += 1
                continue
            if idx >= len(raw):
                break
            toks, rs, cs = raw[idx]
            idx += 1
            for k in range(cs):
                out.append(toks if k == 0 else [])
                if rs > 1:
                    pending[col + k] = (toks if k == 0 else [], rs - 1)
            col += cs
        grid.append(out)
    return grid


def text_of(cell):
    """A cell's plain text (string tokens only, whitespace-collapsed)."""
    return re.sub(r'\s+', ' ', ' '.join(x for x in cell if isinstance(x, str))).strip()


def rewards_of(cells):
    """Reward labels from icon/text cells, e.g. '100 Gold', 'Radiant Blue
    Buff', '5-cost unit ×2'. Multiplier badge text follows its icon."""
    out = []
    for cell in cells:
        segs = []
        cur = None
        for tok in cell:
            if isinstance(tok, tuple):
                if cur is not None:
                    segs.append(cur)
                cur = {'img': tok, 'text': ''}
            elif cur is None:
                cur = {'img': None, 'text': tok}
            else:
                cur['text'] += tok
        if cur is not None:
            segs.append(cur)
        for s in segs:
            rest = re.sub(r'\s+', ' ', s['text']).strip()
            if s['img'] is None:
                if rest and not re.fullmatch(r'[×xX]?\s*[\d,]+%?', rest):
                    out.append(rest)
                continue
            alt = s['img'][1].strip()
            if not alt:
                if rest and not re.fullmatch(r'[×xX]?\s*[\d,]+%?', rest):
                    out.append(rest)
                continue
            m = re.fullmatch(r'[×xX]?\s*([\d,]+)', rest)
            mult = m.group(1) if m else None
            if alt == 'Gold' and mult:
                lab = f'{mult} Gold'
            elif re.fullmatch(r'Cost \d', alt):
                lab = alt.replace('Cost ', '') + '-cost unit'
                if mult and mult != '1':
                    lab += f' ×{mult}'
            else:
                lab = alt + (f' ×{mult}' if mult and mult != '1' else '')
            out.append(lab)
            if rest and not m:
                out.append(rest)
    return out


def tables_of(url):
    p = TableParser()
    p.feed(get(url))
    return [expand(t) for t in p.tables]


def find_table(tables, title_prefix):
    for t in tables:
        if t and t[0] and title_prefix in text_of(t[0][0]):
            return t
    raise SystemExit(f'table starting with {title_prefix!r} not found')


def patch_of(url):
    m = re.search(r'Patch\s+([0-9][0-9A-Za-z.]*)', get(url))
    if not m:
        raise SystemExit(f'patch version not found on {url}')
    return m.group(1)


def pct(cell):
    cell = cell.strip()
    if cell in ('—', '-', ''):
        return None
    m = re.fullmatch(r'(\d+)%', cell)
    if not m:
        raise SystemExit(f'unparseable percent cell {cell!r}')
    return int(m.group(1))


def parse_shop(grid):
    # Row 1: pool labels per cost column; row 2: bag sizes (copies).
    # Row 3: cost headers. Rows 4+: XP, Level, five odds columns.
    costs = [text_of(c).replace(' ', '') for c in grid[3][2:7]]
    if len(costs) != 5 or any(not c for c in costs):
        raise SystemExit(f'shop cost headers look wrong: {costs}')
    bags = []
    for i, cost in enumerate(costs):
        copies_m = re.search(r'(\d+)', text_of(grid[2][2 + i]))
        if not copies_m:
            raise SystemExit(f'shop bag size unparseable: {text_of(grid[2][2 + i])!r}')
        bags.append({'cost': cost, 'copies': int(copies_m.group(1)),
                     'units': text_of(grid[1][2 + i])})
    levels = []
    for row in grid[4:]:
        if len(row) < 7 or 'Level' not in text_of(row[1]):
            continue
        level = int(re.search(r'(\d+)', text_of(row[1])).group(1))
        xp = text_of(row[0])
        levels.append({
            'level': level,
            'xp': int(xp.lstrip('+')) if xp else None,
            'odds': [pct(text_of(c)) for c in row[2:7]],
        })
    if [e['level'] for e in levels] != list(range(3, 11)):
        raise SystemExit(f'shop levels incomplete: {[e["level"] for e in levels]}')
    return {'bags': bags, 'levels': levels}


def parse_augment_odds(grid):
    # Each data row: slot1 cell "26% Silver" (pct+tier in one cell),
    # then slot2 pct, slot2 tier, slot3 pct, slot3 tier, overall odds.
    out = []
    for row in grid[2:]:
        if len(row) < 6:
            continue
        m = re.fullmatch(r'(\d+)%\s*(.+)', text_of(row[0]))
        if not m:
            raise SystemExit(f'augment odds slot1 unparseable: {text_of(row[0])!r}')
        tiers = [m.group(2).strip(), text_of(row[2]), text_of(row[4])]
        slots = [int(m.group(1)), pct(text_of(row[1])), pct(text_of(row[3]))]
        if any(t not in ('Silver', 'Gold', 'Prismatic') for t in tiers) or None in slots:
            raise SystemExit(f'augment odds row malformed: {row}')
        out.append({'tiers': tiers, 'slotOdds': slots, 'odds': pct(text_of(row[5]))})
    if len(out) < 12:
        raise SystemExit(f'augment odds has only {len(out)} combos')
    return out


def parse_damage(tables):
    unit_t = find_table(tables, 'Total Unit Damage')
    base_t = find_table(tables, 'Base Damage')
    per_unit = []
    for row in unit_t[1:]:
        if len(row) >= 2 and text_of(row[0]):
            per_unit.append({'units': int(re.search(r'(\d+)', text_of(row[0])).group(1)),
                             'damage': int(re.search(r'(\d+)', text_of(row[1])).group(1))})
    base = []
    for row in base_t[1:]:
        if len(row) >= 2 and text_of(row[0]):
            base.append({'stage': int(re.search(r'(\d+)', text_of(row[0])).group(1)),
                         'damage': int(re.search(r'(\d+)', text_of(row[1])).group(1))})
    if len(per_unit) != 8 or len(base) != 8:
        raise SystemExit(f'damage tables incomplete: perUnit={len(per_unit)} base={len(base)}')
    return {'base': base, 'perUnit': per_unit}


def parse_encounters(grid):
    # Two entries per row: (pct, name, '', champion, '') x2.
    out = []
    for row in grid[1:]:
        for base in (0, 5):
            if len(row) <= base + 3 or not text_of(row[base]):
                continue
            name, champ = text_of(row[base + 1]), text_of(row[base + 3])
            if not name or not champ:
                raise SystemExit(f'encounter row malformed: {[text_of(c) for c in row]}')
            out.append({'pct': pct(text_of(row[base])), 'name': name, 'champion': champ})
    if len(out) < 20:
        raise SystemExit(f'encounters has only {len(out)} entries')
    return out


def parse_prismatic(grid):
    # Rows: trait | Prismatic Tour quest | effect. The trait cell carries
    # the tour augment icon; map it to our bundled icon file by name.
    icons = {}
    aug_dir = ASSETS / 'augments'
    if aug_dir.is_dir():
        for f in aug_dir.glob('*.webp'):
            low = f.name.lower()
            if 'prismatictour' in low and 'plus' not in low:
                icons[low] = f.name
    out = []
    for row in grid[2:]:
        if len(row) < 3 or not text_of(row[0]):
            continue
        trait = text_of(row[0])
        slug = re.sub(r'[^a-z0-9]', '', trait.lower())
        icon = next((name for low, name in icons.items() if slug in low), '')
        out.append({'trait': trait, 'quest': text_of(row[1]),
                    'effect': text_of(row[2]), 'icon': icon})
    if len(out) < 5:
        raise SystemExit(f'prismatic traits has only {len(out)} rows')
    return out


def parse_collab(grid):
    # Four stage column-groups of (pct, cost-icon, (orb value)); some
    # rows hold a group's "average value" span instead of an entry.
    stages = ['Stage 2', 'Stage 3', 'Stage 4', 'Stage 5+']
    out = []
    for si, stage in enumerate(stages):
        base = si * 3
        entries, avg = [], None
        for row in grid[2:]:
            grp = row[base:base + 3]
            if not grp:
                continue
            t = text_of(grp[0])
            if t.startswith('average value'):
                avg = float(re.search(r'([\d.]+)', t).group(1))
                continue
            m = re.search(r'(\d+)%', t)
            if not m:
                continue
            value = None
            for c in grp[1:]:
                vm = re.search(r'\(\s*(\d+)\s*\)', text_of(c))
                if vm:
                    value = int(vm.group(1))
            entries.append({'pct': int(m.group(1)), 'value': value})
        if not entries or avg is None:
            raise SystemExit(f'collab {stage} incomplete: entries={entries} avg={avg}')
        out.append({'stage': stage, 'entries': entries, 'avg': avg})
    return out


def parse_eightbit(grid):
    # Two (score, rewards...) segments side by side per row.
    out = []
    for row in grid[1:]:
        segs, cur = [], None
        for c in row:
            t = text_of(c)
            if re.fullmatch(r'[\d,]+', t) and int(t.replace(',', '')) >= 1000:
                if cur:
                    segs.append(cur)
                cur = {'score': int(t.replace(',', '')), 'cells': []}
            elif cur is not None:
                cur['cells'].append(c)
        if cur:
            segs.append(cur)
        for s in segs:
            out.append({'score': s['score'], 'rewards': rewards_of(s['cells'])})
    out.sort(key=lambda e: e['score'])
    if len(out) != 8:
        raise SystemExit(f'8-bit thresholds incomplete: {len(out)}')
    return out


def parse_truedamage(tables):
    out = []
    for g in tables:
        if not g or not g[0]:
            continue
        m = re.search(r'([\d,]+)\s*Bling', text_of(g[0][0]))
        if not m:
            continue
        entries = []
        for row in g[1:]:
            # Entries start at each pct cell; small thresholds pack two
            # entries side by side in one row, larger ones use one row each.
            cur = None
            for c in row:
                pm = re.fullmatch(r'(\d+)%', text_of(c))
                if pm:
                    if cur:
                        entries.append(cur)
                    cur = {'pct': int(pm.group(1)), 'rewards': []}
                elif cur is not None:
                    cur['rewards'].extend(rewards_of([c]))
            if cur:
                entries.append(cur)
        if entries:
            out.append({'bling': int(m.group(1).replace(',', '')), 'entries': entries})
    out.sort(key=lambda e: e['bling'])
    if len(out) < 12:
        raise SystemExit(f'true damage thresholds incomplete: {len(out)}')
    return out


def parse_hyperpop(tables):
    if not tables:
        raise SystemExit('hyperpop tables missing')
    milestones = []
    for row in tables[0][1:]:
        for base in (0, 5, 10):
            if base >= len(row):
                continue
            t = text_of(row[base])
            if re.fullmatch(r'[\d,]+', t):
                milestones.append({'hype': int(t.replace(',', '')),
                                   'rewards': rewards_of(row[base + 1:base + 5])})
    milestones.sort(key=lambda e: e['hype'])
    if len(milestones) < 15:
        raise SystemExit(f'hyperpop milestones incomplete: {len(milestones)}')
    pools = []
    if len(tables) > 1:
        pool_table = tables[1]
        # Left group: cost pools (label img, 'pool —', members until a
        # blank cell). Middle group: emblem / 4-cost pools at col 7.
        for row in pool_table[1:4]:
            label_toks = [x for x in row[0] if isinstance(x, tuple)]
            label = ''
            if label_toks:
                alt = label_toks[0][1]
                label = alt.replace('Cost ', '') + '-cost' if alt.startswith('Cost ') else alt
            members = []
            for c in row[2:]:
                if not text_of(c) and not any(isinstance(x, tuple) for x in c):
                    break
                members.extend(rewards_of([c]))
            if label and members:
                pools.append({'label': label, 'members': members})
        # Middle group (col 7 label, members at cols 9+): Emblem pool on
        # the first data row, 4-cost pool on the second.
        for mid in pool_table[1:3]:
            if len(mid) <= 7:
                continue
            label_toks = [x for x in mid[7] if isinstance(x, tuple)]
            if not label_toks:
                continue
            members = []
            for c in mid[9:14]:
                members.extend(rewards_of([c]))
            label = label_toks[0][1]
            if label.startswith('Cost '):
                label = label.replace('Cost ', '') + '-cost'
            pools.append({'label': label, 'members': [m for m in members if m]})
        right_texts = []
        for r in pool_table[1:3]:
            if len(r) > 16 and text_of(r[16]):
                right_texts.append(text_of(r[16]))
        for t in right_texts:
            pools.append({'label': t, 'members': []})
    return {'milestones': milestones, 'pools': pools}


def parse_twistedfate(tables):
    if len(tables) < 2:
        raise SystemExit('twisted fate tables missing')
    normal = []
    for row in tables[0][2:]:
        hand = text_of(row[0]) if row else ''
        if not hand or hand == 'Hands':
            continue
        cells = row[7:] if len(row) > 7 else []
        loots = []
        if hand.startswith('1/2'):
            # Star-level golds: [star, reward] x3, then a note cell.
            note = ''
            i = 0
            while i < len(cells):
                t = text_of(cells[i])
                if re.fullmatch(r'\d', t) and i + 1 < len(cells):
                    loots.append({'pct': None, 'label': f'{t}★',
                                  'rewards': rewards_of([cells[i + 1]])})
                    i += 2
                elif t:
                    note = t
                    i += 1
                else:
                    i += 1
            if note:
                loots.append({'pct': None, 'label': note, 'rewards': []})
        else:
            # (pct cell, reward cells...) groups
            cur = None
            for c in cells:
                t = text_of(c)
                pm = re.fullmatch(r'(\d+)%', t)
                if pm:
                    if cur:
                        loots.append(cur)
                    cur = {'pct': int(pm.group(1)), 'label': None, 'rewards': []}
                elif cur is not None:
                    cur['rewards'].extend(rewards_of([c]))
            if cur:
                loots.append(cur)
        normal.append({'hand': hand, 'loots': loots})
    special = []
    for row in tables[1][2:]:
        hand = text_of(row[0]) if row else ''
        if hand:
            special.append({'hand': hand, 'rewards': rewards_of(row[3:])})
    if len(normal) < 5 or len(special) < 5:
        raise SystemExit(f'twisted fate incomplete: normal={len(normal)} special={len(special)}')
    return {'normal': normal, 'special': special}


def main():
    patches = {patch_of(u) for u in PAGES.values()}
    if len(patches) != 1:
        raise SystemExit(f'patch mismatch across pages: {patches}')
    patch = patches.pop()

    data = {
        'patch': patch,
        'source': 'Little Buddy Bot (littlebuddybot.com)',
        'shopOdds': parse_shop(find_table(tables_of(PAGES['shop']), 'Shop odds')),
        'augmentOdds': parse_augment_odds(
            find_table(tables_of(PAGES['augment']), 'Augment tier odds')),
        'playerDamage': parse_damage(tables_of(PAGES['damage'])),
        'encounters': parse_encounters(
            find_table(tables_of(PAGES['encounter']), 'Encounter odds')),
        'prismaticTraits': parse_prismatic(
            find_table(tables_of(PAGES['prismatic']), 'Prismatic traits')),
        'collabOrbs': parse_collab(find_table(tables_of(PAGES['collab']), 'Collab orb')),
        'eightBit': parse_eightbit(
            find_table(tables_of(PAGES['eightbit']), '8-Bit High Score')),
        'trueDamage': parse_truedamage(tables_of(PAGES['truedamage'])),
        'hyperpop': parse_hyperpop(tables_of(PAGES['hyperpop'])),
        'twistedFate': parse_twistedfate(tables_of(PAGES['twistedfate'])),
    }
    text = json.dumps(data, ensure_ascii=False, separators=(',', ':'))
    (ROOT / 'lbb.json').write_text(text)
    (ASSETS / 'lbb.json').write_text(text)
    print(f"wrote {ROOT / 'lbb.json'}: patch {patch}, "
          f"{len(data['shopOdds']['levels'])} shop levels, "
          f"{len(data['augmentOdds'])} augment combos, "
          f"{len(data['encounters'])} encounters, "
          f"{len(data['prismaticTraits'])} prismatic traits, "
          f"{len(data['eightBit'])} 8-bit thresholds, "
          f"{len(data['trueDamage'])} true-damage thresholds, "
          f"{len(data['hyperpop']['milestones'])} hyperpop milestones")


if __name__ == '__main__':
    main()
