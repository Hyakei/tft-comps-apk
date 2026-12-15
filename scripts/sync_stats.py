#!/usr/bin/env python3
"""Generate stats.json (unit base stats + MetaTFT performance + best items/builds).

Sources:
- TFT Academy PocketBase: better_champions (base stats, traits, cost),
  better_traits (names), better_items (names + stat bonuses)
- MetaTFT stat-api units_distribution (Platinum+, patch=current): performance
- MetaTFT comps-api unit_items (raw pairs): per-unit best items (site formula)
- MetaTFT comps-api comp_builds: per-unit 3-item builds (aggregated)
- Little Buddy Bot set page: base stats fallback for fields Academy
  omits (unlock/special units have no hp there)

Output: stats.json at repo root + app/src/main/assets/stats.json (identical).
Units are keyed by the app's local unit icon filename so the app can look a
unit up directly from any board tile.
"""
import json, re, sys, os
from collections import defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

from common import PATCH_FALLBACK, SET  # scripts/common.py
from common import get as _get  # retrying fetch (scripts/common.py)

def get(url):
    # MetaTFT's big distribution payloads get a longer timeout
    # than the shared default.
    return _get(url, timeout=120)

def pb(coll, filter_expr=None, per_page=500):
    # Loop all pages: a single perPage request would silently truncate
    # the collection if it ever grew past the page size.
    from urllib.parse import quote
    items, page = [], 1
    while True:
        url = f'https://api.tftacademy.com/api/collections/{coll}/records?perPage={per_page}&page={page}'
        if filter_expr:
            url += '&filter=' + quote(filter_expr)
        data = json.loads(get(url))
        items.extend(data['items'])
        if page >= data.get('totalPages', 1):
            return items
        page += 1

# ---------- Academy static data ----------
champs = pb('better_champions', f'(set={SET})', 200)
traits_pb = pb('better_traits', None, 500)
trait_name = {t['apiName']: t['name'] for t in traits_pb}
items_pb = pb('better_items', f'(set={SET})', 500)
item_info = {}
for it in items_pb:
    item_info[it['apiName']] = it
print(f'champions {len(champs)}, traits {len(trait_name)}, items(set{SET}) {len(item_info)}', file=sys.stderr)

PCT_KEYS = {'ad', 'ap', 'as', 'crit', 'critDamage', 'damageAmp', 'omnivamp', 'ov'}
LABELS = {'ad': 'AD', 'ap': 'AP', 'as': 'AS', 'crit': 'Crit', 'hp': 'HP',
          'armor': 'Armor', 'ar': 'Armor', 'mr': 'MR', 'mana': 'Mana', 'manaRegen': 'Mana Regen', 'ov': 'Omnivamp',
          'critDamage': 'Crit Dmg', 'damageAmp': 'Dmg Amp', 'omnivamp': 'Omnivamp'}
ORDER = ['ad', 'ap', 'as', 'crit', 'critDamage', 'hp', 'armor', 'ar', 'mr', 'mana', 'manaRegen', 'damageAmp', 'omnivamp', 'ov']

def bonus_text(api):
    rec = item_info.get(api)
    if not rec or not rec.get('stats'):
        return ''
    st = rec['stats']
    parts = []
    for k in ORDER:
        if k in st and st[k]:
            v = st[k]
            v = int(v) if float(v) == int(v) else v
            parts.append(f"{LABELS.get(k, k)} {v}{'%' if k in PCT_KEYS else ''}")
    for k, v in st.items():
        if k not in ORDER and v:
            parts.append(f"{k} {v}")
    return ' · '.join(parts)

def item_name(api):
    rec = item_info.get(api)
    if rec:
        return rec['name']
    n = api.replace('DA_Item_', '').replace('DA_', '').replace('_', ' ')
    n = ''.join(' ' + c if c.isupper() else c for c in n)
    return ' '.join(n.split())

def item_recipe(api):
    """Component apiNames for craftable items (PocketBase `composition`)."""
    rec = item_info.get(api)
    if not rec:
        return []
    return [c for c in (rec.get('composition') or []) if isinstance(c, str) and c]

def item_desc(api):
    """Plain-text effect description (PocketBase `description`). The
    source text is already clean prose; strip any stray HTML tags and
    collapse blank-line runs defensively."""
    rec = item_info.get(api)
    if not rec:
        return ''
    d = (rec.get('description') or '').strip()
    d = re.sub(r'<[^>]+>', '', d)
    d = re.sub(r'\n{3,}', '\n\n', d)
    return d.strip()

# ---------- MetaTFT performance (Platinum+) ----------
dist = json.loads(get('https://api-hc.metatft.com/tft-stat-api/units_distribution'
                      '?queue=1100&patch=current&rank=PLATINUM,DIAMOND,MASTER,GRANDMASTER,CHALLENGER'))
total_boards = sum(g['count'] for g in dist['games'])
perf = {}
by_unit = defaultdict(lambda: [0] * 8)
for r in dist['results']:
    for i in range(8):
        by_unit[r['unit']][i] += r['places'][i]
for unit, pl in by_unit.items():
    n = sum(pl)
    if n == 0:
        continue
    perf[unit] = {
        'avg': round(sum((i + 1) * pl[i] for i in range(8)) / n, 2),
        'top4': round(sum(pl[:4]) / n * 100, 1),
        'win': round(pl[0] / n * 100, 1),
        'pick': round(n / total_boards * 100, 1),
        'games': n,
    }

def unit_tier(avg):
    if avg is None: return None
    if avg <= 4.20: return 'S'
    if avg <= 4.35: return 'A'
    if avg <= 4.50: return 'B'
    if avg <= 4.65: return 'C'
    return 'D'

# ---------- MetaTFT best items (raw pairs, site scoring) ----------
raw = json.loads(get('https://api-hc.metatft.com/tft-comps-api/unit_items'))
unit_tot = {}
item_tot = defaultdict(int)
pairs = defaultdict(list)
for r in raw['results']:
    if 'unit' in r and 'itemName' not in r:
        unit_tot[r['unit']] = r
    elif 'itemName' in r and 'unit' not in r:
        item_tot[r['itemName']] = r['count']
    elif 'unit' in r and 'itemName' in r:
        pairs[r['unit']].append(r)
best_items = {}
for unit, rows in pairs.items():
    tot = unit_tot.get(unit)
    if not tot:
        continue
    uavg = tot['place'] / tot['count']
    scored = []
    for r in rows:
        if r['count'] < 20:
            continue
        if r['itemName'] == 'TFT_Emblem_CHANGEME':
            continue  # MetaTFT's generic emblem placeholder, not a real item
        avg = r['place'] / r['count']
        # Capped: the pairs feed's unit total can undercount the
        # pairs rows (e.g. Kobuko, Teemo), so an uncapped ratio
        # produced play rates over 100%.
        upick = min(1.0, r['count'] / tot['count'])
        ipick = r['count'] / max(1, item_tot[r['itemName']])
        s = 1.0 if upick >= 0.08 else (upick / 0.08) ** 0.5
        score = -(avg - uavg - 0.5) * 0.7 * s * ipick ** 0.1
        scored.append((score, r['itemName'], round(avg, 2), round(avg - uavg, 2), round(upick * 100, 1)))
    scored.sort(key=lambda t: -t[0])
    best_items[unit] = [
        {'api': api, 'name': item_name(api), 'bonus': bonus_text(api),
         'avg': avg, 'delta': delta, 'play': play}
        for _, api, avg, delta, play in scored[:8]
    ]

# ---------- MetaTFT builds (comp_builds aggregated) ----------
cb = json.loads(get('https://api-hc.metatft.com/tft-comps-api/comp_builds'))
agg = defaultdict(lambda: defaultdict(lambda: {'count': 0, 'place': 0.0, 'pc': 0.0}))
tot3 = defaultdict(int)
for cdata in cb['results'].values():
    for r in cdata.get('builds', []):
        if r.get('num_items') != 3:
            continue
        key = tuple(sorted(r['buildName']))
        a = agg[r['unit']][key]
        a['count'] += r['count']
        a['place'] += r['avg'] * r['count']
        a['pc'] += r.get('place_change', 0) * r['count']
        tot3[r['unit']] += r['count']

def build_tier(delta):
    if delta <= -0.25: return 'S'
    if delta <= -0.15: return 'A'
    if delta <= -0.05: return 'B'
    if delta <= 0.05: return 'C'
    return 'D'

builds = {}
for unit, bag in agg.items():
    rows = []
    for key, a in bag.items():
        if a['count'] < 50:
            continue
        if 'TFT_Emblem_CHANGEME' in key:
            continue  # generic emblem placeholder, not a real item
        avg = a['place'] / a['count']
        delta = a['pc'] / a['count']
        rows.append({'items': list(key), 'tier': build_tier(delta),
                     'avg': round(avg, 2), 'delta': round(delta, 2),
                     'games': a['count'], 'freq': round(a['count'] / tot3[unit] * 100, 1)})
    rows.sort(key=lambda r: -r['games'])
    if rows:
        builds[unit] = rows[:8]


# Icon apiNames come from upstream (MetaTFT/Academy) and are
# interpolated into a filesystem path below: reject anything that
# is not a plain filename stem, so a stray '../' in upstream data
# can never write outside the icon folder (and get auto-committed
# by the sync push job). Same rule sync_augments.py already uses.
API_RE = re.compile(r'^[A-Za-z0-9_+]+$')

def ensure_item_icon(api):
    if not API_RE.match(api or ''):
        return False
    path = f'{ROOT}/app/src/main/assets/items/{api}.webp'
    if os.path.exists(path):
        return True
    try:
        blob = _get(f'https://assets.tftacademy.com/items/{api}.webp',
                    timeout=30)
        open(path, 'wb').write(blob)
        return True
    except Exception:
        return False

# ---------- Little Buddy Bot base-stats fallback ----------
# Academy's better_champions omits hp (and sometimes more) for
# unlock/special units (Shyvana, Locke, Sona, Tibbers). LBB's set
# page publishes full base stats for every champion in data-v
# attributes keyed by lowercase apiName, and its numbers agree with
# Academy's where both exist, so fill ONLY the fields Academy lacks.
# Fail-soft: if LBB is unreachable or its markup changes, units keep
# zero defaults instead of failing the whole sync.
lbb_stats = {}
try:
    lbb_html = get('https://www.littlebuddybot.com/en/set/').decode('utf-8', 'replace')
    for row in re.finditer(r'<tr[^>]*data-k="ch-([^"]+)"[^>]*>(.*?)</tr>', lbb_html, re.S):
        cells = dict(re.findall(r'<td class="s ([a-z]+)" data-v="([^"]*)"', row.group(2)))
        if 'hp' not in cells:
            continue
        mana_v = int(cells.get('mana') or 0)
        def_v = int(cells.get('def') or 0)
        lbb_stats[row.group(1)] = {
            'hp': int(cells['hp']),
            'ad': int(cells.get('ad') or 0),
            'as': float(cells.get('as') or 0),
            'ar': def_v // 1000, 'mr': def_v % 1000,
            'mana': mana_v // 1000 or None, 'manaStart': mana_v % 1000,
            'range': int(cells.get('rng') or 1),
        }
    print(f'lbb base stats: {len(lbb_stats)} champions', file=sys.stderr)
except Exception as e:
    print(f'lbb base stats unavailable ({e}); continuing without', file=sys.stderr)

# ---------- map champions to the app's icon files ----------
data = json.load(open(f'{ROOT}/data.json'))
guide_units = {}  # (name, cost) -> set of icons ; icon -> (name, cost)
icon_owner = {}
def walk_units(units, cost_idx):
    for u in units or []:
        if isinstance(u, list) and len(u) > cost_idx:
            icon_owner.setdefault(u[1], (u[0], u[cost_idx]))
for g in data['guides'].values():
    for field in ['board', 'early', 'flex', 'alt']:
        walk_units(g.get(field), 3)
    for row in g.get('pos', []):
        walk_units([c for c in row if c], 3)
    walk_units(g.get('lvlup'), 4)
print(f'guide unit icons: {len(icon_owner)}', file=sys.stderr)

def bag(s):
    return sorted(c for c in s.lower() if c.isalnum())

champ_by_nc = defaultdict(list)
for c in champs:
    champ_by_nc[(c['name'], c['cost'])].append(c)

units_out = {}
unmatched = []
for icon, (name, cost) in sorted(icon_owner.items()):
    cands = champ_by_nc.get((name, cost), [])
    champ = None
    if len(cands) == 1:
        champ = cands[0]
    elif len(cands) > 1:
        ib = bag(icon.replace('.webp', ''))
        for c in cands:
            if bag(c['apiName']) == ib:
                champ = c
                break
        champ = champ or cands[0]
    if champ is None:
        # Guide unit with no Academy champion record: still emit a
        # minimal entry so the app's unit-detail sheet opens instead
        # of the tile being dead (lookup is by icon filename).
        unmatched.append(icon + ' (fallback entry)')
        fb = lbb_stats.get(icon.replace('.webp', '').lower()) or {}
        units_out[icon] = {
            'api': icon.replace('.webp', ''), 'name': name, 'cost': cost,
            'traits': [],
            'stats': {'hp': fb.get('hp', 0), 'ad': fb.get('ad', 0),
                      'as': fb.get('as', 0), 'ar': fb.get('ar', 0),
                      'mr': fb.get('mr', 0), 'mana': fb.get('mana'),
                      'manaStart': fb.get('manaStart', 0),
                      'range': fb.get('range', 1)},
            'tier': None, 'perf': None, 'items': [], 'builds': [],
        }
        continue
    api = champ['apiName']
    st = dict(champ.get('stats') or {})
    # Unlock/special units (Shyvana, Locke, Sona, Tibbers, instruments)
    # have partial or empty Academy stats (e.g. no hp). Fill the gaps
    # from Little Buddy Bot; emit zero defaults for anything neither
    # source has rather than dropping the entry: a missing entry makes
    # the unit tile untappable in the app.
    for k, v in (lbb_stats.get(api.lower()) or {}).items():
        st.setdefault(k, v)
    traits = []
    if champ.get('role'):
        traits.append({'api': None, 'name': champ['role']})
    for tapi in (champ.get('traitContributions') or {}):
        has_icon = os.path.exists(f'{ROOT}/app/src/main/assets/traits/{tapi}.webp')
        traits.append({'api': tapi if has_icon else None,
                       'name': trait_name.get(tapi, tapi)})
    p = perf.get(api)
    u_items = [it for it in best_items.get(api, []) if ensure_item_icon(it['api'])][:6]
    u_builds = [b for b in builds.get(api, [])
                if all(ensure_item_icon(i) for i in b['items'])][:6]
    units_out[icon] = {
        'api': api, 'name': champ['name'], 'cost': champ['cost'],
        'traits': traits,
        'stats': {'hp': st.get('hp', 0), 'ad': st.get('ad', 0), 'as': st.get('as', 0), 'ar': st.get('ar', 0),
                  'mr': st.get('mr', 0), 'mana': st.get('mana'), 'manaStart': st.get('manaStart', 0),
                  'range': st.get('range', 1)},
        'tier': unit_tier(p['avg']) if p else None,
        'perf': p,
        'items': u_items,
        'builds': u_builds,
    }
print(f'matched {len(units_out)}/{len(icon_owner)} icons; unmatched: {unmatched}', file=sys.stderr)

# Global per-item place change, estimated from the unit x item pairs above:
# each pair's delta (pair avg - unit avg), weighted by pair count.
item_delta_sum = defaultdict(float)
item_delta_n = defaultdict(int)
for unit, rows in pairs.items():
    tot = unit_tot.get(unit)
    if not tot:
        continue
    uavg = tot['place'] / tot['count']
    for r in rows:
        if r['itemName'] == 'TFT_Emblem_CHANGEME':
            continue
        item_delta_sum[r['itemName']] += (r['place'] / r['count'] - uavg) * r['count']
        item_delta_n[r['itemName']] += r['count']

# Best Item Holders per item, from ALL unit x item pairs — the pool
# MetaTFT's item page ranks its holders from. (Deriving holders from
# the per-unit top-6 lists instead buried strong pairs whose item
# never cracked that unit's scored top 6.)
#
# NOTE: there is NO Platinum+ pairs feed. tft-stat-api has no
# unit_items/item_units endpoint (404), and comps-api/unit_items
# silently ignores the rank parameter (identical counts with and
# without it) — so pairs are the full ranked pool, while the item's
# headline stats above are Platinum+. MetaTFT's item page computes
# its holders on a filtered backend sample (its displayed play
# rates prove a different denominator: Ahri x Radiant Blue Buff
# shows 1.1% there vs 0.58% of her full-pool boards), so an exact
# replica is impossible from the public feed — but its Tier column
# shows holders are NOT ranked by raw place change: high-frequency
# units lead even with a weaker delta, and near-0% play-rate units
# sink despite a gaudy delta. So holders are ranked with the same
# weighted score the per-unit best-items lists use — place change
# balanced by play rate (s) and the unit's share of the item's
# total usage (ipick) — plus two floors: 100+ pairs, and the pair
# must account for 1.5%+ of the item's total usage. Top 12 are kept
# (the sheet renders the whole list). (A floor on
# play-rate-per-unit does NOT work: on rare items even the top
# holders sit under 0.3%, because the denominator is the unit's
# total boards. The item-usage share is the discriminating floor —
# e.g. on Radiant Blue Buff it keeps Renata/Zeri/Ahri/Aurora/
# Seraphine at 3%+ while cutting Senna 1.11%, Teemo 0.84% and
# Annie 1.22%.) Only units the app has stats for are included, so
# the sheet can open their drawer.
api_icon = {u['api']: icon for icon, u in units_out.items()}
holders_by_item = defaultdict(list)
for unit, rows in pairs.items():
    icon = api_icon.get(unit)
    tot = unit_tot.get(unit)
    if not icon or not tot:
        continue
    uavg = tot['place'] / tot['count']
    for r in rows:
        if r['count'] < 100 or r['itemName'] == 'TFT_Emblem_CHANGEME':
            continue
        ipick = r['count'] / max(1, item_tot[r['itemName']])
        if ipick < 0.015:
            continue
        # Capped, same undercount as in best_items above.
        upick = min(1.0, r['count'] / tot['count'])
        avg = r['place'] / r['count']
        delta = avg - uavg
        s = 1.0 if upick >= 0.08 else (upick / 0.08) ** 0.5
        score = -(delta - 0.5) * 0.7 * s * ipick ** 0.1
        holders_by_item[r['itemName']].append({
            'unit': icon,
            'delta': round(delta, 2),
            'play': round(upick * 100, 1),
            'avg': round(avg, 2),
            '_score': score,
        })
for lst in holders_by_item.values():
    lst.sort(key=lambda h: -h['_score'])
    for h in lst:
        del h['_score']

def item_type(api):
    if '_Emblem' in api:
        return 'emblem'
    if 'Radiant' in api:
        return 'radiant'
    if api.startswith('DA_Artifact_'):
        return 'artifact'
    return 'regular'

# ---------- Global item stats (Platinum+) ----------
items_feed = json.loads(get('https://api-hc.metatft.com/tft-stat-api/items'
                            '?queue=1100&patch=current&rank=PLATINUM,DIAMOND,MASTER,GRANDMASTER,CHALLENGER'))
items_out = []
for r in items_feed['results']:
    api = r['itemName']
    if api == 'TFT_Emblem_CHANGEME':
        continue
    pl = r['places']
    n = sum(pl)
    if n < 300:
        continue
    if not ensure_item_icon(api):
        continue
    entry = {
        'api': api, 'name': item_name(api), 'bonus': bonus_text(api),
        'avg': round(sum((i + 1) * pl[i] for i in range(8)) / n, 2),
        'top4': round(sum(pl[:4]) / n * 100, 1),
        'win': round(pl[0] / n * 100, 1),
        'games': n,
        'pick': round(n / total_boards * 100, 1),
        'delta': round(item_delta_sum[api] / item_delta_n[api], 2)
                 if item_delta_n.get(api) else None,
        'type': item_type(api),
    }
    # Optional fields, omitted when empty to keep stats.json compact.
    recipe = [c for c in item_recipe(api) if ensure_item_icon(c)]
    if len(recipe) >= 2:
        entry['recipe'] = recipe
    desc = item_desc(api)
    if desc:
        entry['desc'] = desc
    holders = holders_by_item.get(api, [])[:12]
    if holders:
        entry['holders'] = holders
    items_out.append(entry)
items_out.sort(key=lambda r: -r['games'])
print(f'global items: {len(items_out)}', file=sys.stderr)

# ---------- Trait stats (Platinum+, per star level) ----------
def ensure_trait_icon(api):
    if not API_RE.match(api or ''):
        return False
    path = f'{ROOT}/app/src/main/assets/traits/{api}.webp'
    if os.path.exists(path):
        return True
    try:
        blob = _get(f'https://assets.tftacademy.com/traits/{api}.webp',
                    timeout=30)
        open(path, 'wb').write(blob)
        return True
    except Exception:
        return False

traits_feed = json.loads(get('https://api-hc.metatft.com/tft-stat-api/traits'
                             '?queue=1100&patch=current&rank=PLATINUM,DIAMOND,MASTER,GRANDMASTER,CHALLENGER'))
traits_out = []
for r in traits_feed['results']:
    key = r['trait']
    base, _, lvl = key.rpartition('_')
    if not lvl.isdigit() or not base:
        continue
    pl = r['places']
    n = sum(pl)
    if n < 200:
        continue
    resolved = None
    for cand in (base, re.sub(r'^(DA_[A-Za-z]+?)_[A-Za-z]+(19_UniqueTrait)$', r'\1\2', base)):
        if cand in trait_name or os.path.exists(f'{ROOT}/app/src/main/assets/traits/{cand}.webp'):
            resolved = cand
            break
    if resolved is None or not ensure_trait_icon(resolved):
        continue
    traits_out.append({
        'api': resolved,
        'name': trait_name.get(resolved) or trait_name.get(base) or resolved,
        'level': int(lvl),
        'avg': round(sum((i + 1) * pl[i] for i in range(8)) / n, 2),
        'top4': round(sum(pl[:4]) / n * 100, 1),
        'win': round(pl[0] / n * 100, 1),
        'pick': round(n / total_boards * 100, 1),
        'games': n,
    })
traits_out.sort(key=lambda r: -r['games'])
print(f'traits: {len(traits_out)}', file=sys.stderr)

out = {'patch': data.get('patch', PATCH_FALLBACK), 'units': units_out, 'items': items_out, 'traits': traits_out}
blob = json.dumps(out, separators=(',', ':'), ensure_ascii=False)
open(f'{ROOT}/stats.json', 'w').write(blob)
open(f'{ROOT}/app/src/main/assets/stats.json', 'w').write(blob)
print(f'stats.json written: {len(blob)} bytes, {len(units_out)} units', file=sys.stderr)
ahri = units_out.get('DA_Ahri19.webp')
print('AHRI CHECK:', json.dumps(ahri, indent=1)[:800] if ahri else 'MISSING', file=sys.stderr)
