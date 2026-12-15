#!/usr/bin/env python3
"""Formatter pesan + klien Telegram untuk notifier GitHub Actions.

Modul ini bukan bot server: tidak ada polling, webhook, atau perintah
Telegram. Satu-satunya pemakai adalah gh_actions_notify.py, yang
dijalankan .github/workflows/telegram-notify.yml setiap ada event
(push, release, PR/issue baru, workflow selesai). Stdlib saja.
"""

from __future__ import annotations

import html
import json
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone

TG_API = "https://api.telegram.org"
MONTHS_ID = ["Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
             "Jul", "Agu", "Sep", "Okt", "Nov", "Des"]


def log(msg: str) -> None:
    now = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M:%S UTC")
    print(f"[{now}] {msg}", flush=True)



def fmt_time(iso) -> str:
    if not isinstance(iso, str) or not iso:
        return "-"
    try:
        dt = datetime.fromisoformat(iso.replace("Z", "+00:00"))
    except ValueError:
        return iso[:16].replace("T", " ")
    return (f"{dt.day:02d} {MONTHS_ID[dt.month - 1]} {dt.year} "
            f"{dt.hour:02d}:{dt.minute:02d} UTC")


def short(text, limit: int = 200) -> str:
    text = str(text or "").strip()
    return text if len(text) <= limit else text[: limit - 1].rstrip() + "…"


def first_line(text) -> str:
    t = str(text or "").strip()
    return t.splitlines()[0] if t else "-"


# --------------------------------------------------------------------------- #
# Klien Telegram
# --------------------------------------------------------------------------- #
class Telegram:
    def __init__(self, token: str) -> None:
        self.token = token

    def api(self, method: str, payload: dict, timeout: int = 35) -> dict:
        data = json.dumps(payload).encode("utf-8")
        for attempt in range(3):
            req = urllib.request.Request(
                f"{TG_API}/bot{self.token}/{method}",
                data=data,
                headers={"Content-Type": "application/json"},
                method="POST",
            )
            try:
                with urllib.request.urlopen(req, timeout=timeout) as resp:
                    return json.loads(resp.read().decode("utf-8"))
            except urllib.error.HTTPError as exc:
                if exc.code == 429 and attempt < 2:
                    retry_after = 1
                    try:
                        retry_after = int(json.loads(exc.read().decode("utf-8"))
                                          .get("parameters", {}).get("retry_after", 1))
                    except Exception:
                        pass
                    time.sleep(min(max(retry_after, 0), 10))
                    continue
                raise

    def _chunks(self, text: str, limit: int = 3800) -> list[str]:
        # Split at line/space boundaries when possible, but hard-wrap
        # single lines longer than the limit too (Telegram rejects
        # messages over 4096 chars — an unwrapped 5000-char line would
        # always fail to send).
        out, rest = [], text
        while len(rest) > limit:
            cut = max(rest.rfind("\n", 0, limit + 1), rest.rfind(" ", 0, limit + 1))
            cut = cut + 1 if cut > 0 else limit
            out.append(rest[:cut])
            rest = rest[cut:]
        if rest or not out:
            out.append(rest)
        return out

    def send(self, chat_id: int, text: str) -> None:
        for chunk in self._chunks(text):
            self.api("sendMessage", {
                "chat_id": chat_id,
                "text": chunk,
                "parse_mode": "HTML",
                "link_preview_options": {"is_disabled": True},
            }, timeout=20)


# --------------------------------------------------------------------------- #
# Format pesan (HTML Telegram, bahasa Indonesia)
# --------------------------------------------------------------------------- #
def E(v=None) -> str:
    """Escape untuk HTML Telegram; paksa str agar angka/None aman."""
    return html.escape("" if v is None else str(v))


def safe_github_url(url) -> str:
    """Hanya URL https://github.com/... yang boleh jadi href."""
    u = str(url or "")
    return u if u.startswith("https://github.com/") else ""


def gh_link(url, inner_html: str) -> str:
    """Anchor hanya untuk URL GitHub yang aman; selain itu teks polos.
    inner_html harus sudah di-escape pemanggil."""
    u = safe_github_url(url)
    return f'<a href="{E(u)}">{inner_html}</a>' if u else inner_html



def repo_link(repo: str) -> str:
    """Nama repo sebagai link ke halaman GitHub-nya."""
    if "/" in repo and repo != "-":
        return f'<a href="https://github.com/{E(repo)}">{E(repo)}</a>'
    return E(repo)



def fmt_release(repo: str, rel: dict) -> str:
    if not isinstance(rel, dict):
        rel = {}
    lines = [f"🚀 <b>Release baru di {repo_link(repo)}</b>",
             f"🏷️ <b>{E(rel.get('tag_name','-'))}</b> — "
             f"{E(short(rel.get('name') or '', 120) or '-')}",
             f"🕒 {E(fmt_time(rel.get('published_at')))}",
             f"🔗 {gh_link(rel.get('html_url',''), 'Lihat release')}"]
    assets = rel.get("assets") or []
    if assets:
        lines.append("\n📦 <b>File:</b>")
        for a in assets[:8]:
            if not isinstance(a, dict):
                continue
            size_mb = (a.get("size") or 0) / 1_000_000
            lines.append(f"• {gh_link(a.get('browser_download_url',''), E(a.get('name','-')))} ({size_mb:.1f} MB)")
    body = short(rel.get("body") or "", 400)
    if body:
        lines.append(f"\n{E(body)}")
    return "\n".join(lines)


def fmt_pr(pr: dict) -> str:
    if not isinstance(pr, dict):
        pr = {}
    user = pr.get("user") or {}
    return (f"🔀 <b>PR baru #{E(pr.get('number'))}</b> — {E(short(pr.get('title'), 140))}\n"
            f"👤 {E(user.get('login', '-') if isinstance(user, dict) else '-')} · "
            f"{E(fmt_time(pr.get('created_at')))}\n"
            f"🔗 {gh_link(pr.get('html_url', ''), 'Buka pull request')}")


def fmt_issue(issue: dict) -> str:
    if not isinstance(issue, dict):
        issue = {}
    labels = ", ".join(str(l.get("name", "")) for l in (issue.get("labels") or [])
                       if isinstance(l, dict))
    extra = f"\n🏷️ {E(labels)}" if labels else ""
    user = issue.get("user") or {}
    return (f"🐛 <b>Issue baru #{E(issue.get('number'))}</b> — "
            f"{E(short(issue.get('title'), 140))}\n"
            f"👤 {E(user.get('login', '-') if isinstance(user, dict) else '-')} · "
            f"{E(fmt_time(issue.get('created_at')))}{extra}\n"
            f"🔗 {gh_link(issue.get('html_url', ''), 'Buka issue')}")


def fmt_workflow_run(run: dict) -> str:
    if not isinstance(run, dict):
        run = {}
    conc = str(run.get("conclusion") or "").lower()
    status = str(run.get("status") or "")
    if status != "completed":
        icon, label = "⏳", f"berjalan ({status})"
    elif conc == "success":
        icon, label = "✅", "berhasil"
    elif conc in ("failure", "timed_out"):
        icon, label = "❌", "GAGAL"
    elif conc == "cancelled":
        icon, label = "🚫", "dibatalkan"
    else:
        icon, label = "ℹ️", conc or "-"
    return (f"{icon} <b>Workflow {E(label)}: {E(run.get('name','-'))}</b>\n"
            f"🌿 {E(run.get('head_branch','-'))} · "
            f"{E(fmt_time(run.get('created_at')))}\n"
            f"🔗 {gh_link(run.get('html_url', ''), 'Lihat run')}")
