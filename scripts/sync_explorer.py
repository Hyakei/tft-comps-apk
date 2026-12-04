#!/usr/bin/env python3
"""Generate explorer.json for the in-app Data Explorer.

Two datasets, both from MetaTFT's public feeds:
- Comp clusters (latest_cluster_info + comps_stats, Platinum+, last 3 days):
  each cluster's representative board (units + traits) and its placement
  histogram, so the app can aggregate any unit/trait filter combination.
- Unit x item pairs (unit_items, all ranks): per-pair avg place and place
  change vs the unit's overall average, for pairs with >= 300 games.

Units are keyed by the canonical apiName used in stats.json (matched via
PocketBase champion names), so the app can resolve icons from stats data.
Writes explorer.json at the repo root and the bundled assets copy.
"""
import json
import re
import urllib.request
from collections import defaultdict

ROOT = __file__.rsplit('/scripts/', 1)[0]
RANKS = 'PLATINUM,DIAMOND,MASTER,GRANDMASTER,CHALLENGER'
PAIR_MIN_GAMES = 300
CLUSTER_MIN_GAMES = 100


def get(url):
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})
    return json.loads(urllib.request.urlopen(req, timeout=120).read())


def pb_all(coll, fields):
    out, page = [], 1
    while True:
        d = get(f'https://api.tftacademy.com/api/collections/{coll}/records'
                f'?perPage=500&page={page}&fields={fields}')
        out += d['items']
        if page >= d['totalPages']:
            return out
        page += 1


def main():
    champ_name = {r['apiName']: r['name']
                  for r in pb_all('better_champions', 'apiName,name')}
    trait_name = {r['apiName']: r['name']
                  for r in pb_all('better_traits', 'apiName,name')}

    stats = json.load(open(f'{ROOT}/stats.json'))
    # canonical unit api (as in stats.json) keyed by champion name
    canon_api = {}
    for u in stats['units'].values():
        canon_api[u['name']] = u['api']
    item_apis = {i['api'] for i in stats['items']}
    patch = json.load(open(f'{ROOT}/data.json'))['patch']

    # ---------- clusters ----------
    info = get('https://api-hc.metatft.com/tft-comps-api/latest_cluster_info')
    short_id = info['cluster_id']
    raw_clusters = info['cluster_info']['cluster_details']['clusters']
    cstats = get('https://api-hc.metatft.com/tft-comps-api/comps_stats'
                 f'?queue=1100&days=3&rank={RANKS}&cluster_id={short_id}')
    rows = cstats.get('results') or cstats
    if isinstance(rows, dict):
        rows = list(rows.values())
    places_of = {str(r['cluster']): [int(x) for x in r['places'][:8]]
                 for r in rows if len(r['places']) >= 8}
    total = sum(sum(p) for p in places_of.values())

    def clean(api):
        s = api
        if s in trait_name:
            return trait_name[s]
        if s in champ_name:
            return champ_name[s]
        base = re.sub(r'_\d+$', '', s)
        if base in trait_name:
            return trait_name[base]
        s = re.sub(r'^DA_', '', s)
        s = re.sub(r'_UniqueTrait$', '', s)
        s = re.sub(r'19$', '', s)
        return s.replace('_', ' ').strip()

    clusters = []
    for c in raw_clusters:
        places = places_of.get(str(c['Cluster']))
        if not places or sum(places) < CLUSTER_MIN_GAMES:
            continue
        units, seen = [], set()
        for u in c['units_string'].split(', '):
            name = champ_name.get(u)
            api = canon_api.get(name, u) if name else u
            if api not in seen:
                seen.add(api)
                units.append(api)
        traits = []
        for t in c['traits_string'].split(', '):
            base = re.sub(r'_\d+$', '', t)
            if base not in traits:
                traits.append(base)
        label = ' · '.join(clean(p) for p in c['name_string'].split(', '))
        clusters.append({'label': label, 'units': units,
                         'traits': traits, 'places': places})
    clusters.sort(key=lambda c: -sum(c['places']))

    # ---------- unit x item pairs ----------
    raw = get('https://api-hc.metatft.com/tft-comps-api/unit_items')
    unit_tot, pair_sum = {}, defaultdict(lambda: [0.0, 0])
    for r in raw['results']:
        if 'unit' in r and 'itemName' not in r:
            unit_tot[r['unit']] = r
        elif r.get('itemName') in item_apis and r.get('unit'):
            name = champ_name.get(r['unit'])
            api = canon_api.get(name) if name else None
            if api:
                a = pair_sum[(api, r['itemName'])]
                a[0] += r['place']
                a[1] += r['count']
    pairs = defaultdict(dict)
    for (api, item), (psum, cnt) in pair_sum.items():
        if cnt < PAIR_MIN_GAMES:
            continue
        tot = unit_tot.get(api)
        if not tot:
            continue
        avg = psum / cnt
        uavg = tot['place'] / tot['count']
        pairs[api][item] = [round(avg, 2), round(avg - uavg, 2), cnt]

    out = {'patch': patch, 'total': total,
           'clusters': clusters, 'pairs': dict(pairs)}
    blob = json.dumps(out, separators=(',', ':'), ensure_ascii=False)
    for path in (f'{ROOT}/explorer.json',
                 f'{ROOT}/app/src/main/assets/explorer.json'):
        open(path, 'w').write(blob)
    print(f'explorer.json: {len(clusters)} clusters, total {total:,} games, '
          f'{sum(len(v) for v in pairs.values())} pairs, {len(blob):,} B')

    # sanity: Ahri + Leona aggregate from the written clusters
    ahri, leona = canon_api.get('Ahri'), canon_api.get('Leona')
    m = [c for c in clusters if ahri in c['units'] and leona in c['units']]
    pl = [0] * 8
    for c in m:
        for i, x in enumerate(c['places']):
            pl[i] += x
    n = sum(pl)
    if n:
        print(f'Ahri+Leona: {len(m)} clusters, avg '
              f'{sum((i+1)*x for i, x in enumerate(pl)) / n:.2f}, '
              f'top4 {sum(pl[:4]) / n * 100:.1f}, win {pl[0] / n * 100:.1f}, '
              f'freq {n / total * 100:.1f}%')
    print('Ahri x JG pair:', pairs.get(ahri, {}).get('DA_JeweledGauntlet'))


if __name__ == '__main__':
    main()
