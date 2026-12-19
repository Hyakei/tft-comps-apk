#!/usr/bin/env python3
"""Regenerate augments.json (augment tier lists + details) from TFT Academy.

Sources:
- Tier lists by rarity x stage:
  TFT Academy augments tierlist API (?set=<SET> in common.py)
  (12 entries: augmenttier 1=Silver/2=Gold/3=Prismatic x stage
  All/2-1/3-2/4-2, each with S/A/B/C apiName lists)
- Augment details (name, description, stages, rarity):
  PocketBase better_augments filtered to the current set
- Icons: https://assets.tftacademy.com/augments/{apiName}.webp
  (400x400 at source; resized to 128x128 WebP to match the other
  bundled icons and keep the APK size sane)

Output: augments.json at repo root + app/src/main/assets/augments.json,
with resized icons in app/src/main/assets/augments/.

Requires Pillow:  pip install pillow   (CI installs it in sync-data.yml)

Usage: python3 scripts/sync_augments.py [out.json]
"""
import ast
import io
import json
import re
import sys
from pathlib import Path
from urllib.parse import quote

from common import PATCH_FALLBACK, SET, get  # scripts/common.py

try:
    from PIL import Image, ImageDraw, ImageFont
except ImportError:
    sys.exit('Pillow is required: pip install pillow')

ROOT = Path(__file__).parent.parent
ASSETS = ROOT / 'app' / 'src' / 'main' / 'assets'
STAGE_ORDER = ['All', '2-1', '3-2', '4-2']
RARITY_LABELS = {1: 'Silver', 2: 'Gold', 3: 'Prismatic'}
API_RE = re.compile(r'^[A-Za-z0-9_+]+$')

# Augments whose own icon file is missing from the CDN (404): use the
# base variant's icon, which is what the family art is for. Verified
# against PocketBase details (same name/description family).
ICON_FALLBACKS = {
    'DA_PandorasItemsIIMinus': 'DA_PandorasItemsII',
    'DA_PandorasItemsIIPlusPlus': 'DA_PandorasItemsIIPlus',
    'DA_Augment19_Manager_ManagementTrackPlus': 'DA_Augment19_Manager_ManagementTrack',
    'DA_BigGrabBag': 'DA_ItemGrabBag',
}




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


def parse_stages(raw):
    if isinstance(raw, list):
        return [str(s) for s in raw]
    if isinstance(raw, str) and raw.strip().startswith('['):
        try:
            parsed = ast.literal_eval(raw)
            if isinstance(parsed, list):
                return [str(s) for s in parsed]
        except (ValueError, SyntaxError):
            pass
    return []


def clean_desc(text):
    d = re.sub(r'<[^>]+>', '', text or '')
    d = re.sub(r'\n{3,}', '\n\n', d)
    return d.strip()


def fetch_icon(api, dest):
    last = None
    for _ in range(2):
        try:
            blob = get(f'https://assets.tftacademy.com/augments/{quote(api)}.webp')
            im = Image.open(io.BytesIO(blob)).convert('RGBA')
            im = im.resize((128, 128), Image.LANCZOS)
            im.save(dest, 'WEBP', quality=72, method=6)
            return
        except Exception as ex:
            last = ex
    raise last


def placeholder_icon(dest):
    # A few tierlisted augments have no icon on the CDN; ship a neutral
    # "?" tile instead of failing the whole sync (the app's missing-icon
    # fallback would also work, but a real file keeps validate happy).
    im = Image.new('RGBA', (128, 128), (38, 40, 46, 255))
    draw = ImageDraw.Draw(im)
    font = None
    for path in ('/usr/share/fonts/dejavu/DejaVuSans-Bold.ttf',
                 '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'):
        if Path(path).exists():
            font = ImageFont.truetype(path, 72)
            break
    if font is None:
        try:
            font = ImageFont.load_default(size=72)
        except TypeError:
            font = ImageFont.load_default()
    bbox = draw.textbbox((0, 0), '?', font=font)
    draw.text(((128 - (bbox[2] - bbox[0])) / 2 - bbox[0],
               (128 - (bbox[3] - bbox[1])) / 2 - bbox[1]),
              '?', font=font, fill=(200, 205, 215, 255))
    im.save(dest, 'WEBP', quality=72, method=6)


def main():
    tierlists = json.loads(get(f'https://tftacademy.com/api/tierlist/augments?set={SET}'))['augments_tierlists']
    details_pb = {r['apiName']: r for r in pb_all('better_augments', f'(set={SET})')}

    lists = []
    tierlisted = {}  # api -> rarity (first seen)
    for e in tierlists:
        rarity = int(e.get('augmenttier'))
        tiers = {}
        for tier in ['S', 'A', 'B', 'C']:
            apis = list((e.get('tier') or {}).get(tier) or [])
            if apis:
                tiers[tier] = apis
            for api in apis:
                tierlisted.setdefault(api, rarity)
        lists.append({'rarity': rarity, 'stage': e.get('stage'), 'tiers': tiers})
    lists.sort(key=lambda x: (x['rarity'], STAGE_ORDER.index(x['stage']) if x['stage'] in STAGE_ORDER else 99))

    # Comp-recommended augments (data.json guides' augs) may include apis
    # not in any tier list; include their details + icons too so guide
    # recommendations never point at a missing detail/icon.
    recommended = set()
    try:
        comp_data = json.loads((ROOT / 'data.json').read_text())
        for g in (comp_data.get('guides') or {}).values():
            for api in g.get('augs') or []:
                recommended.add(api)
            # Required (main) augment too: it may not appear in augs
            # (19.2b: DA_19_HundredPercentChanceOfSlay), and the
            # validator requires its icon file.
            reqaug = g.get('reqaug')
            if reqaug:
                recommended.add(reqaug[0])
    except Exception:
        pass
    all_apis = sorted(set(tierlisted) | recommended)

    augments = {}
    missing_details = []
    for api in all_apis:
        rarity = tierlisted.get(api, 0)
        rec = details_pb.get(api)
        if rec is None:
            missing_details.append(api)
            augments[api] = {'name': api, 'description': '', 'stages': [], 'rarity': rarity}
            continue
        augments[api] = {
            'name': rec.get('name') or api,
            'description': clean_desc(rec.get('description')),
            'stages': parse_stages(rec.get('stages')),
            'rarity': int(rec.get('tier') or rarity),
        }
    if missing_details:
        print(f'WARNING {len(missing_details)} tierlisted augment(s) without details: {missing_details[:10]}')

    # Icons for every tierlisted augment. A handful have no CDN icon;
    # those get a neutral placeholder (with a warning) instead of
    # failing the whole sync — the data itself is still valid.
    missing_icons = []
    # Icons that are not the real art yet (CDN fallback or
    # placeholder): retried every sync. Everything else with a
    # file on disk is skipped — re-downloading ~352 unchanged
    # icons every 6h only churns CI time and risks a transient
    # CDN failure replacing good art. Delete a file (or pass
    # --refresh-icons) to force its re-fetch; upstream art
    # changes are otherwise NOT picked up automatically.
    retry_file = ASSETS / 'augments' / '.retry-icons.json'
    try:
        retry_apis = set(json.loads(retry_file.read_text()))
    except Exception:
        retry_apis = set()
    still_retry = []
    for api in all_apis:
        if not API_RE.match(api):
            missing_icons.append((api, 'bad apiName'))
            continue
        dest = ASSETS / 'augments' / f'{api}.webp'
        if (dest.exists() and dest.stat().st_size > 0
                and api not in retry_apis
                and '--refresh-icons' not in sys.argv):
            continue
        try:
            fetch_icon(api, dest)
        except Exception as ex:
            fb = ICON_FALLBACKS.get(api)
            if fb:
                try:
                    fetch_icon(fb, dest)
                    missing_icons.append((api, f'{ex} (fallback icon {fb})'))
                    still_retry.append(api)
                    continue
                except Exception:
                    pass
            if dest.exists() and dest.stat().st_size > 0:
                # Transient CDN/DNS failure: keep the icon from a previous
                # sync instead of overwriting it with a placeholder.
                missing_icons.append((api, f'{ex} (kept existing)'))
                if api in retry_apis:
                    still_retry.append(api)
            else:
                missing_icons.append((api, str(ex)))
                placeholder_icon(dest)
                still_retry.append(api)
    retry_file.write_text(json.dumps(sorted(still_retry)))
    # Prune icons upstream no longer references (tier lists +
    # guide recommendations are the authoritative set here).
    # Guarded by a floor so an empty-but-200 upstream response
    # can never wipe the folder.
    if len(all_apis) >= 330:
        keep = {f'{api}.webp' for api in all_apis}
        for f in (ASSETS / 'augments').glob('*.webp'):
            if f.name not in keep:
                f.unlink()
                print(f'pruned stale augment icon {f.name}', file=sys.stderr)
    if missing_icons:
        for api, err in missing_icons:
            print(f'WARNING icon {api}: {err}', file=sys.stderr)

    try:
        patch = json.loads((ROOT / 'data.json').read_text()).get('patch', PATCH_FALLBACK)
    except Exception:
        patch = PATCH_FALLBACK

    data = {'patch': patch, 'lists': lists, 'augments': augments}
    text = json.dumps(data, ensure_ascii=False, separators=(',', ':'))
    out_path = Path(sys.argv[1]) if len(sys.argv) > 1 and not sys.argv[1].startswith('--') else ROOT / 'augments.json'
    out_path.write_text(text)
    if out_path == ROOT / 'augments.json':
        (ASSETS / 'augments.json').write_text(text)
    print(f'wrote {out_path}: {len(text)} bytes, {len(lists)} lists, '
          f'{len(augments)} augments, {len(all_apis)} icons')


if __name__ == '__main__':
    main()
