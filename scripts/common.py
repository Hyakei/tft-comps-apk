"""Shared helpers for the sync scripts.

get() is the one network entry point: every upstream fetch
(TFT Academy, Little Buddy Bot, MetaTFT, icon CDN) goes through
it so transient failures retry in one place. Before this, each
script had its own one-shot get() and a single 5xx/DNS hiccup
aborted the whole 6-hourly sync.
"""
import re
import sys
import time
import urllib.error
import urllib.request

# --- Current set: THE single place to change on a set rollover ---
# Every sync script and the validator derive set-specific values
# from these instead of hardcoding them (audit 2026-12-16: Set 19
# was scattered across scripts, team codes, slugs and UI labels).
# Editorial per-set data (FAMILIES, EXCLUDE, PARENT_INFO, validator
# floors) still needs a human pass on rollover, but it now hangs
# off SET/SET_SLUG_PREFIX so nothing silently points at the old set.
SET = 19
SET_SLUG_PREFIX = f'set-{SET}-'
TEAM_CODE_SUFFIX = f'TFTSet{SET}'
# Only used if the tierlist page can't be read; the validator
# cross-checks all datasets, so a stale label fails validation
# rather than publishing. Bump alongside SET.
PATCH_FALLBACK = '19.1c'


def slug(name):
    """Academy comp slug for a bare name, e.g. slug('ahri-alune')."""
    return SET_SLUG_PREFIX + name


def parse_patch_label(html):
    """Patch label from tierlist page HTML, e.g. '19.1c', or None."""
    m = re.search(r'Patch\s+(\d+\.\d+[a-z]?)', html)
    return m.group(1) if m else None


def team_code(hex_segments):
    """In-game team code: '02' + unit hexIndex segments, padded
    with '000' to exactly 10 slots, + set suffix. Padding to 10
    (not a single '000') is load-bearing: the game rejects
    shorter codes (found 2026-12-03, 28/46 stored codes wrong)."""
    segs = [h for h in hex_segments if h]
    assert len(segs) <= 10, f'team code overflow: {len(segs)} segments'
    return '02' + ''.join(segs) + '000' * (10 - len(segs)) + TEAM_CODE_SUFFIX


# Backoff between attempts (seconds); len + 1 = total attempts.
_RETRY_DELAYS = (2, 5, 12)


def get(url, timeout=60):
    """Fetch url as bytes, retrying transient failures.

    Retries network errors, timeouts, HTTP 429 and 5xx with
    backoff. Other 4xx raise immediately: retrying a 404/403
    only delays the real error (moved endpoint, blocked UA).
    The final failure raises, so callers keep their existing
    fail-loud / fail-soft handling.
    """
    last = None
    for attempt in range(len(_RETRY_DELAYS) + 1):
        try:
            req = urllib.request.Request(
                url, headers={'User-Agent': 'Mozilla/5.0'})
            return urllib.request.urlopen(req, timeout=timeout).read()
        except urllib.error.HTTPError as e:
            if e.code != 429 and e.code < 500:
                raise
            last = e
        except (urllib.error.URLError, TimeoutError, ConnectionError) as e:
            last = e
        if attempt < len(_RETRY_DELAYS):
            delay = _RETRY_DELAYS[attempt]
            print(f'get retry {attempt + 1}/{len(_RETRY_DELAYS)} '
                  f'in {delay}s: {url} ({last})', file=sys.stderr)
            time.sleep(delay)
    raise last


def current_patch():
    """Patch label from the Academy tierlist page, e.g. '19.2b'.

    The tierlist API carries no patch field, which is why this was
    hardcoded — and why a stale label froze auto-sync
    2026-12-09..13. Falls back to PATCH_FALLBACK with a loud
    warning if the page/label can't be read, so a site redesign
    degrades to the old behaviour instead of breaking the sync.
    The validator cross-checks all datasets, so a wrong label
    fails validation rather than publishing.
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
