"""Shared helpers for the sync scripts.

get() is the one network entry point: every upstream fetch
(TFT Academy, Little Buddy Bot, MetaTFT, icon CDN) goes through
it so transient failures retry in one place. Before this, each
script had its own one-shot get() and a single 5xx/DNS hiccup
aborted the whole 6-hourly sync.
"""
import sys
import time
import urllib.error
import urllib.request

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
