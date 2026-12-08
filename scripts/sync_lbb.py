#!/usr/bin/env python3
"""Regenerate lbb.json (Little Buddy Bot reference tables) from the web.

Sources (English pages, static HTML tables):
- Shop odds:      https://www.littlebuddybot.com/en/shop-odds/
- Augment odds:   https://www.littlebuddybot.com/en/augment-odds/
- Player damage:  https://www.littlebuddybot.com/en/player-damage/
- Encounter odds: https://www.littlebuddybot.com/en/encounter-odds/

The site lays its tables out on a spanned grid (colspan/rowspan), so
this parser expands cells onto a full grid before the per-table
extractors read columns by index. Anything unexpected (missing table,
short rows, unparseable numbers) fails the sync loudly instead of
writing a half-empty payload; validate_data.py re-checks the floors.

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
}


def get(url):
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})
    return urllib.request.urlopen(req, timeout=60).read().decode('utf-8', 'replace')


class TableParser(HTMLParser):
    """Collect every <table> as rows of (text, rowspan, colspan) cells."""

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
            text = re.sub(r'\s+', ' ', ''.join(self.cell)).strip()
            self.row.append((text,) + self.span)
            self.cell = None
        elif self.cell is not None and tag in ('div', 'p', 'li'):
            self.cell.append(' ')

    def handle_data(self, data):
        if self.cell is not None:
            self.cell.append(data)


def expand(rows):
    """Expand (text, rowspan, colspan) rows onto a rectangular grid.

    Rowspan-carried cells repeat their text in following rows; colspan
    tails become empty strings, matching how the site's columns read.
    """
    grid = []
    pending = {}  # col -> (text, rows_left_after_current)
    for raw in rows:
        out = []
        col = 0
        idx = 0
        while idx < len(raw) or any(c >= col for c in pending):
            if col in pending:
                text, left = pending[col]
                out.append(text)
                if left <= 1:
                    del pending[col]
                else:
                    pending[col] = (text, left - 1)
                col += 1
                continue
            if idx >= len(raw):
                break
            text, rs, cs = raw[idx]
            idx += 1
            for k in range(cs):
                out.append(text if k == 0 else '')
                if rs > 1:
                    pending[col + k] = (text if k == 0 else '', rs - 1)
            col += cs
        grid.append(out)
    return grid


def tables_of(url):
    p = TableParser()
    p.feed(get(url))
    return [expand(t) for t in p.tables]


def find_table(tables, title_prefix):
    for t in tables:
        if t and t[0] and title_prefix in t[0][0]:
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
    costs = [c.replace(' ', '') for c in grid[3][2:7]]
    if len(costs) != 5 or any(not c for c in costs):
        raise SystemExit(f'shop cost headers look wrong: {costs}')
    bags = []
    for i, cost in enumerate(costs):
        copies_m = re.search(r'(\d+)', grid[2][2 + i])
        if not copies_m:
            raise SystemExit(f'shop bag size unparseable: {grid[2][2 + i]!r}')
        bags.append({'cost': cost, 'copies': int(copies_m.group(1)),
                     'units': grid[1][2 + i]})
    levels = []
    for row in grid[4:]:
        if len(row) < 7 or 'Level' not in row[1]:
            continue
        level = int(re.search(r'(\d+)', row[1]).group(1))
        xp = row[0].strip()
        levels.append({
            'level': level,
            'xp': int(xp.lstrip('+')) if xp else None,
            'odds': [pct(c) for c in row[2:7]],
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
        m = re.fullmatch(r'(\d+)%\s*(.+)', row[0].strip())
        if not m:
            raise SystemExit(f'augment odds slot1 unparseable: {row[0]!r}')
        tiers = [m.group(2).strip(), row[2].strip(), row[4].strip()]
        slots = [int(m.group(1)), pct(row[1]), pct(row[3])]
        if any(t not in ('Silver', 'Gold', 'Prismatic') for t in tiers) or None in slots:
            raise SystemExit(f'augment odds row malformed: {row}')
        out.append({'tiers': tiers, 'slotOdds': slots, 'odds': pct(row[5])})
    if len(out) < 12:
        raise SystemExit(f'augment odds has only {len(out)} combos')
    return out


def parse_damage(tables):
    unit_t = find_table(tables, 'Total Unit Damage')
    base_t = find_table(tables, 'Base Damage')
    per_unit = []
    for row in unit_t[1:]:
        if len(row) >= 2 and row[0]:
            per_unit.append({'units': int(re.search(r'(\d+)', row[0]).group(1)),
                             'damage': int(re.search(r'(\d+)', row[1]).group(1))})
    base = []
    for row in base_t[1:]:
        if len(row) >= 2 and row[0]:
            base.append({'stage': int(re.search(r'(\d+)', row[0]).group(1)),
                         'damage': int(re.search(r'(\d+)', row[1]).group(1))})
    if len(per_unit) != 8 or len(base) != 8:
        raise SystemExit(f'damage tables incomplete: perUnit={len(per_unit)} base={len(base)}')
    return {'base': base, 'perUnit': per_unit}


def parse_encounters(grid):
    # Two entries per row: (pct, name, '', champion, '') x2.
    out = []
    for row in grid[1:]:
        for base in (0, 5):
            if len(row) <= base + 3 or not row[base].strip():
                continue
            name, champ = row[base + 1].strip(), row[base + 3].strip()
            if not name or not champ:
                raise SystemExit(f'encounter row malformed: {row}')
            out.append({'pct': pct(row[base]), 'name': name, 'champion': champ})
    if len(out) < 20:
        raise SystemExit(f'encounters has only {len(out)} entries')
    return out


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
    }
    text = json.dumps(data, ensure_ascii=False, separators=(',', ':'))
    (ROOT / 'lbb.json').write_text(text)
    (ASSETS / 'lbb.json').write_text(text)
    print(f"wrote {ROOT / 'lbb.json'}: patch {patch}, "
          f"{len(data['shopOdds']['levels'])} shop levels, "
          f"{len(data['augmentOdds'])} augment combos, "
          f"{len(data['encounters'])} encounters")


if __name__ == '__main__':
    main()
