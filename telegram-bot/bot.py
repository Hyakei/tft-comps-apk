#!/usr/bin/env python3
"""Bot Telegram pemantau GitHub (stdlib saja, tanpa dependensi eksternal).

Fitur:
  - Pantau repo GitHub lewat polling API setiap POLL_INTERVAL detik:
    commit baru, release baru, PR baru, issue baru, workflow run gagal.
  - Perintah Telegram: /start /id /watch /unwatch /list /status /latest /check /help
  - Server webhook GitHub opsional (WEBHOOK_PORT) untuk notifikasi instan
    kalau bot bisa diakses publik (VPS / ngrok).
  - Mode sekali jalan `--once` untuk cron / GitHub Actions.

Jalankan:
  cp .env.example .env   # isi TELEGRAM_BOT_TOKEN
  python3 bot.py
"""

from __future__ import annotations

import argparse
import hashlib
import hmac
import html
import json
import os
import re
import sys
import threading
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
GH_API = "https://api.github.com"
TG_API = "https://api.telegram.org"
REPO_RE = re.compile(r"^[\w.-]+/[\w.-]+$")
MONTHS_ID = ["Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
             "Jul", "Agu", "Sep", "Okt", "Nov", "Des"]


def log(msg: str) -> None:
    now = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M:%S UTC")
    print(f"[{now}] {msg}", flush=True)


def load_dotenv(path: Path | None = None) -> None:
    """Muat file .env sederhana (KEY=VALUE) tanpa library tambahan."""
    candidates = [path] if path else [BASE_DIR / ".env", Path.cwd() / ".env"]
    for cand in candidates:
        if cand and cand.exists():
            for line in cand.read_text(encoding="utf-8").splitlines():
                line = line.strip()
                if not line or line.startswith("#") or "=" not in line:
                    continue
                key, _, val = line.partition("=")
                key, val = key.strip(), val.strip().strip('"').strip("'")
                os.environ.setdefault(key, val)
            return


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


def normalize_repo(raw: str) -> str | None:
    """Terima 'owner/repo', URL github.com/owner/repo, atau owner/repo.git."""
    s = raw.strip().strip(",")
    s = re.sub(r"^https?://github\.com/", "", s)
    s = re.sub(r"\.git$", "", s)
    s = s.strip("/")
    parts = s.split("/")
    if len(parts) != 2 or any(not part or part in (".", "..") or part.startswith("-")
                              for part in parts):
        return None
    return s if REPO_RE.match(s) else None


# --------------------------------------------------------------------------- #
# Konfigurasi & state
# --------------------------------------------------------------------------- #
class Config:
    def __init__(self) -> None:
        self.bot_token = os.getenv("TELEGRAM_BOT_TOKEN", "").strip()
        self.gh_token = os.getenv("GITHUB_TOKEN", "").strip()
        raw_allowed = os.getenv("ALLOWED_CHAT_IDS", "")
        self.allowed_chat_ids: set[int] = set()
        for part in raw_allowed.replace(" ", "").split(","):
            if part.lstrip("-").isdigit():
                self.allowed_chat_ids.add(int(part))
        raw_repos = os.getenv("DEFAULT_REPOS", "Hyakei/tft-comps-apk")
        self.default_repos = [r for r in
                              (normalize_repo(x) for x in raw_repos.split(","))
                              if r]
        try:
            self.poll_interval = max(15, int(os.getenv("POLL_INTERVAL", "60")))
        except ValueError:
            self.poll_interval = 60
        self.state_file = Path(os.getenv("STATE_FILE", str(BASE_DIR / "state.json")))
        try:
            self.webhook_port = int(os.getenv("WEBHOOK_PORT", "0") or 0)
        except ValueError:
            self.webhook_port = 0
        if not 0 <= self.webhook_port <= 65535:
            log(f"⚠️  WEBHOOK_PORT di luar rentang (0-65535): {self.webhook_port} — webhook dimatikan")
            self.webhook_port = 0
        self.webhook_secret = os.getenv("GITHUB_WEBHOOK_SECRET", "").strip()
        self.notify_workflow_success = os.getenv(
            "NOTIFY_WORKFLOW_SUCCESS", "").strip() in ("1", "true", "yes")


class State:
    """State persisten JSON: repo terpantau, chat subscriber, penanda sudah dilihat."""

    def __init__(self, path: Path, default_repos: list[str]) -> None:
        self._lock = threading.RLock()
        self.path = path
        self.data: dict = {
            "repos": list(default_repos),
            "chats": [],
            "seen": {},
        }
        if path.exists():
            try:
                loaded = json.loads(path.read_text(encoding="utf-8"))
                if isinstance(loaded, dict):
                    self.data.update(loaded)
            except (json.JSONDecodeError, OSError) as exc:
                log(f"⚠️  state.json rusak ({exc}), mulai dari awal")
        self.save()

    @property
    def repos(self) -> list[str]:
        return self.data.setdefault("repos", [])

    @property
    def chats(self) -> list[int]:
        return self.data.setdefault("chats", [])

    @property
    def seen(self) -> dict:
        return self.data.setdefault("seen", {})

    def subscribe(self, chat_id: int) -> None:
        with self._lock:
            if chat_id not in self.chats:
                self.chats.append(chat_id)
                self.save()

    def unsubscribe(self, chat_id: int) -> None:
        with self._lock:
            if chat_id in self.chats:
                self.chats.remove(chat_id)
                self.save()

    def save(self) -> None:
        with self._lock:
            try:
                self.path.parent.mkdir(parents=True, exist_ok=True)
                tmp = self.path.with_name(self.path.name + f".tmp.{threading.get_ident()}")
                tmp.write_text(json.dumps(self.data, indent=2, ensure_ascii=False),
                               encoding="utf-8")
                tmp.replace(self.path)
                try:
                    os.chmod(self.path, 0o600)
                except OSError:
                    pass
            except OSError as exc:
                log(f"⚠️  gagal menyimpan state: {exc}")


# --------------------------------------------------------------------------- #
# Klien Telegram & GitHub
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

    def get_updates(self, offset: int, timeout: int = 30) -> list[dict]:
        resp = self.api("getUpdates",
                        {"offset": offset, "timeout": timeout,
                         "allowed_updates": ["message"]},
                        timeout=timeout + 10)
        return resp.get("result", [])


class GitHub:
    def __init__(self, token: str = "") -> None:
        self.token = token

    def get(self, path: str):
        """GET API GitHub. Kembalikan None bila error (404, rate-limit, jaringan)."""
        headers = {
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "tftComps-github-telegram-bot",
        }
        if self.token:
            headers["Authorization"] = f"Bearer {self.token}"
        req = urllib.request.Request(GH_API + path, headers=headers)
        try:
            with urllib.request.urlopen(req, timeout=20) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as exc:
            if exc.code == 404:
                log(f"GitHub 404: {path}")
            elif exc.code in (403, 429):
                retry_after = exc.headers.get("Retry-After", "?")
                log(f"⚠️  GitHub {exc.code} (rate-limit?) retry-after={retry_after}s "
                    f"cek GITHUB_TOKEN: {path}")
            else:
                log(f"GitHub HTTP {exc.code}: {path}")
        except (urllib.error.URLError, TimeoutError, json.JSONDecodeError) as exc:
            log(f"GitHub error {path}: {exc}")
        return None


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


def commit_author(c: dict) -> str:
    if not isinstance(c, dict):
        return "-"
    commit = c.get("commit") or {}
    if not isinstance(commit, dict):
        commit = {}
    author = commit.get("author") or {}
    if not isinstance(author, dict):
        author = {}
    gh_author = c.get("author") or {}
    login = gh_author.get("login") if isinstance(gh_author, dict) else None
    return str(author.get("name") or login or "-")


def repo_link(repo: str) -> str:
    """Nama repo sebagai link ke halaman GitHub-nya."""
    if "/" in repo and repo != "-":
        return f'<a href="https://github.com/{E(repo)}">{E(repo)}</a>'
    return E(repo)


def fmt_new_commits(repo: str, commits: list[dict]) -> str:
    lines = [f"📝 <b>Commit baru di {repo_link(repo)}</b>\n"]
    for c in commits:
        sha = (c.get("sha") or "")[:7]
        msg = E(short(first_line((c.get("commit") or {}).get("message")), 160))
        lines.append(
            f"• {gh_link(c.get('html_url',''), f'<code>{E(sha)}</code>')} "
            f"{msg}\n  👤 {E(commit_author(c))} · "
            f"{E(fmt_time(((c.get('commit') or {}).get('author') or {}).get('date')))}")
    return "\n".join(lines)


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


HELP_TEXT = """🐙 <b>GitHub Monitor — bantuan</b>

Perintah:
• /start — mulai & berlangganan notifikasi
• /stop — berhenti berlangganan notifikasi
• /id — tampilkan chat ID kamu (untuk ALLOWED_CHAT_IDS)
• /watch &lt;owner/repo&gt; — pantau repo baru (boleh beberapa, spasi/koma)
• /unwatch &lt;owner/repo&gt; — berhenti memantau repo
• /list — daftar repo yang dipantau
• /status — ringkasan semua repo (commit &amp; release terakhir, jumlah PR/issue)
• /latest [owner/repo] — detail commit &amp; release terakhir
• /check — cek GitHub sekarang juga
• /ping — bot masih hidup?

Repo dipantau saat ini dicek berkala untuk: commit baru, release baru,
PR/issue baru, dan workflow (GitHub Actions) yang gagal."""


# --------------------------------------------------------------------------- #
# Otak bot: polling, perintah, webhook
# --------------------------------------------------------------------------- #
class Monitor:
    def __init__(self, cfg: Config, state: State, gh: GitHub, tg: Telegram) -> None:
        self.cfg = cfg
        self.state = state
        self.gh = gh
        self.tg = tg
        self.lock = threading.RLock()
        self._cmd_times: dict[tuple[int, str], float] = {}
        self.seen_deliveries: set[str] = set()

    # -- pengiriman -------------------------------------------------------- #
    def broadcast(self, text: str) -> None:
        # Bila allowlist diset, hanya chat itulah penerima — subscriber
        # lama yang tidak terdaftar otomatis berhenti menerima begitu
        # pemilik mengunci bot (sebelumnya mereka tetap menerima).
        if self.cfg.allowed_chat_ids:
            chats = sorted(self.cfg.allowed_chat_ids)
        else:
            chats = sorted(set(self.state.chats))
        if not chats:
            log("⚠️  Belum ada chat subscriber (kirim /start ke bot dulu). "
                "Pesan tidak terkirim:\n" + text[:300])
            return
        for chat_id in chats:
            try:
                self.tg.send(chat_id, text)
            except Exception as exc:  # satu chat gagal tidak boleh menghentikan lain
                log(f"⚠️  gagal kirim ke chat {chat_id}: {exc}")

    # -- pengambilan data repo --------------------------------------------- #
    def fetch_snapshot(self, repo: str) -> dict:
        # None dari GitHub.get() berarti *gagal ambil* (404/rate-limit/
        # jaringan), bukan "hasil kosong". Tandai failed supaya poll
        # tidak menimpa seen-state dengan kosong lalu membanjiri
        # notifikasi saat GitHub pulih.
        commits = self.gh.get(f"/repos/{repo}/commits?per_page=5")
        pulls = self.gh.get(f"/repos/{repo}/pulls?state=open&per_page=100")
        issues = self.gh.get(f"/repos/{repo}/issues?state=open&per_page=100")
        runs_resp = self.gh.get(f"/repos/{repo}/actions/runs?per_page=5")
        return {
            "commits": commits or [],
            "release": self.gh.get(f"/repos/{repo}/releases/latest"),
            "pulls": pulls or [],
            "issues": issues or [],
            "runs": (runs_resp or {}).get("workflow_runs", []),
            "failed": (commits is None or pulls is None or issues is None
                       or runs_resp is None),
        }

    @staticmethod
    def _seen_from(snap: dict) -> dict:
        issues = [i for i in snap["issues"] if "pull_request" not in i]
        return {
            "commit_sha": (snap["commits"][0].get("sha")
                           if snap["commits"] else None),
            "release_tag": (snap["release"] or {}).get("tag_name"),
            "pr_ids": sorted(p["number"] for p in snap["pulls"] if "number" in p),
            "issue_ids": sorted(i["number"] for i in issues if "number" in i),
            "workflow_run_ids": [r["id"] for r in snap["runs"] if "id" in r],
        }

    def seed_repo(self, repo: str) -> None:
        """Tandai kondisi terkini sebagai 'sudah dilihat' tanpa notifikasi."""
        snap = self.fetch_snapshot(repo)
        if snap.get("failed"):
            log(f"⚠️  seed {repo} dilewati: pengambilan data gagal")
            return
        with self.lock:
            self.state.seen[repo] = self._seen_from(snap)
            self.state.save()

    def poll_repo(self, repo: str) -> list[str]:
        snap = self.fetch_snapshot(repo)
        if snap.get("failed"):
            # Jangan sentuh seen-state: kosong karena error ≠ kosong
            # karena memang tidak ada PR/issue/commit.
            log(f"⚠️  poll {repo} dilewati: pengambilan data gagal")
            return []
        with self.lock:
            seen = self.state.seen.get(repo)
            if not seen:  # pertama kali: catat dulu, jangan banjir notif
                self.state.seen[repo] = self._seen_from(snap)
                self.state.save()
                log(f"🌱 seed awal {repo} (notifikasi dimulai dari perubahan berikutnya)")
                return []
            messages: list[str] = []

            # commit baru
            if snap["commits"]:
                head = snap["commits"][0].get("sha")
                prev = seen.get("commit_sha")
                if prev and head and head != prev:
                    new = []
                    for c in snap["commits"]:
                        if c.get("sha") == prev:
                            break
                        new.append(c)
                    messages.append(fmt_new_commits(repo, new or snap["commits"][:1]))
                seen["commit_sha"] = head

            # release baru
            if snap["release"]:
                tag = snap["release"].get("tag_name")
                if seen.get("release_tag") and tag != seen["release_tag"]:
                    messages.append(fmt_release(repo, snap["release"]))
                seen["release_tag"] = tag

            # PR baru
            seen_prs = set(seen.get("pr_ids") or [])
            for pr in snap["pulls"]:
                if pr.get("number") not in seen_prs:
                    messages.append(f"📦 Repo: <b>{E(repo)}</b>\n" + fmt_pr(pr))
            seen["pr_ids"] = sorted(p["number"] for p in snap["pulls"]
                                    if "number" in p)

            # issue baru (API issues ikut mengembalikan PR, saring)
            open_issues = [i for i in snap["issues"] if "pull_request" not in i]
            seen_issues = set(seen.get("issue_ids") or [])
            for issue in open_issues:
                if issue.get("number") not in seen_issues:
                    messages.append(f"📦 Repo: <b>{E(repo)}</b>\n" + fmt_issue(issue))
            seen["issue_ids"] = sorted(i["number"] for i in open_issues
                                        if "number" in i)

            # workflow run selesai (notif gagal selalu; sukses hanya bila diminta)
            seen_runs = set(seen.get("workflow_run_ids") or [])
            for run in reversed(snap["runs"]):
                if run.get("id") in seen_runs or run.get("status") != "completed":
                    continue
                conc = (run.get("conclusion") or "").lower()
                if conc in ("failure", "cancelled", "timed_out") or (
                        conc == "success" and self.cfg.notify_workflow_success):
                    messages.append(f"📦 Repo: <b>{E(repo)}</b>\n"
                                    + fmt_workflow_run(run))
            run_ids = [r["id"] for r in snap["runs"] if "id" in r]
            old_ids = [i for i in (seen.get("workflow_run_ids") or [])
                       if i not in run_ids]
            seen["workflow_run_ids"] = (run_ids + old_ids)[:50]
            # State sengaja TIDAK disimpan di sini: poll_all menyimpan
            # setelah broadcast, jadi crash di tengah pengiriman tidak
            # menghilangkan notifikasi secara permanen (dikirim ulang
            # pada poll berikutnya).
            return messages

    def poll_all(self) -> int:
        """Cek semua repo; kembalikan jumlah notifikasi yang dikirim."""
        count = 0
        with self.lock:
            repos = list(self.state.repos)
        for repo in repos:
            try:
                for msg in self.poll_repo(repo):
                    self.broadcast(msg)
                    count += 1
                with self.lock:
                    self.state.save()
            except Exception as exc:
                log(f"⚠️  error saat memantau {repo}: {exc}")
        return count

    def summary(self, repo: str) -> str:
        snap = self.fetch_snapshot(repo)
        lines = [f"📦 <b>{E(repo)}</b>"]
        if snap["commits"]:
            c = snap["commits"][0]
            if not isinstance(c, dict):
                c = {}
            commit = c.get("commit") or {}
            sha = str(c.get("sha") or "")[:7]
            lines.append(
                f"📝 Commit: {gh_link(c.get('html_url', ''), f'<code>{E(sha)}</code>')} "
                f"{E(short(first_line(commit.get('message')), 100))}")
        rel = snap["release"]
        lines.append(f"🚀 Release terakhir: "
                     f"<b>{E((rel or {}).get('tag_name') or '(belum ada)')}</b>")
        prs = len(snap["pulls"] or [])
        issues = len([i for i in (snap["issues"] or []) if "pull_request" not in i])
        lines.append(f"🔀 PR terbuka: {prs} · 🐛 Issue terbuka: {issues}")
        if snap["runs"]:
            r = snap["runs"][0]
            lines.append(f"⚙️ Workflow terakhir: {E(r.get('name','-'))} — "
                         f"{E(r.get('status') or '')}/{E(r.get('conclusion') or '-')}")
        return "\n".join(lines)

    # -- perintah Telegram -------------------------------------------------- #
    def handle_message(self, chat_id: int, text: str) -> None:
        parts = text.strip().split()
        if not parts:
            return
        cmd = parts[0].lower().split("@")[0]
        args = text.strip()[len(parts[0]):].strip()

        if cmd == "/id":
            self.tg.send(chat_id, f"🪪 Chat ID kamu: <code>{chat_id}</code>\n"
                                  f"Taruh di <code>ALLOWED_CHAT_IDS</code> di .env "
                                  f"untuk mengunci bot hanya untuk kamu.")
            return

        if self.cfg.allowed_chat_ids and chat_id not in self.cfg.allowed_chat_ids:
            self.tg.send(chat_id,
                         "⛔ Bot ini privat. Chat ID kamu: "
                         f"<code>{chat_id}</code>\n"
                         "Minta pemilik menambahkan ID itu ke "
                         "<code>ALLOWED_CHAT_IDS</code>.")
            return

        # Perintah admin tidak boleh terbuka untuk umum saat allowlist
        # belum diset: /watch & /unwatch mengubah repo yang dipantau
        # (dengan token GitHub pemilik), /check & /status membakar kuota.
        if cmd in ("/watch", "/unwatch", "/check", "/status", "/latest") \
                and not self.cfg.allowed_chat_ids:
            self.tg.send(chat_id,
                         "⛔ Perintah admin belum dibuka.\n"
                         f"Ambil chat ID kamu via /id (kamu: <code>{chat_id}</code>), "
                         "lalu pemilik mengisinya ke <code>ALLOWED_CHAT_IDS</code> "
                         "di .env dan me-restart bot.")
            return

        # Cooldown untuk perintah mahal (banyak panggilan API GitHub):
        # satu chat tidak bisa membekukan loop bot dengan spam perintah.
        if cmd in ("/watch", "/unwatch", "/check", "/status", "/latest"):
            now = time.monotonic()
            key = (chat_id, cmd)
            if now - self._cmd_times.get(key, 0.0) < 10:
                self.tg.send(chat_id, "⏳ Tunggu sebentar sebelum menjalankan perintah itu lagi.")
                return
            self._cmd_times[key] = now

        if cmd == "/start":
            self.state.subscribe(chat_id)
            repos = "\n".join(f"• {E(r)}" for r in self.state.repos) or "(belum ada)"
            self.tg.send(chat_id,
                         "👋 <b>Halo! Bot pemantau GitHub aktif.</b>\n"
                         "Kamu akan menerima notifikasi commit, release, PR, "
                         "issue, dan workflow yang gagal.\n\n"
                         f"📦 Repo dipantau:\n{repos}\n\n" + HELP_TEXT)
        elif cmd == "/stop":
            self.state.unsubscribe(chat_id)
            self.tg.send(chat_id, "👋 Kamu berhenti berlangganan notifikasi. "
                                   "Kirim /start kapan pun untuk berlangganan lagi.")
        elif cmd == "/help":
            self.tg.send(chat_id, HELP_TEXT)
        elif cmd == "/ping":
            self.tg.send(chat_id, f"🏓 Pong! {fmt_time(datetime.now(timezone.utc).isoformat())}")
        elif cmd == "/list":
            repos = self.state.repos
            body = ("\n".join(f"• {E(r)}" for r in repos) if repos
                    else "(belum ada — tambah dengan /watch owner/repo)")
            self.tg.send(chat_id, f"📦 <b>Repo yang dipantau ({len(repos)}):</b>\n{body}")
        elif cmd == "/watch":
            self.state.subscribe(chat_id)
            tokens = [x for x in re.split(r"[\s,]+", args) if x.strip()]
            raw = [normalize_repo(x) for x in tokens]
            added, invalid = [], []
            for token, repo in zip(tokens, raw):
                if not repo:
                    invalid.append(token)
                    continue
                if repo not in self.state.repos:
                    if self.gh.get(f"/repos/{repo}") is None:
                        invalid.append(repo)
                        continue
                    with self.lock:
                        self.state.repos.append(repo)
                        self.state.save()
                    self.seed_repo(repo)
                    added.append(repo)
                else:
                    added.append(f"{repo} (sudah dipantau)")
            msg = ""
            if added:
                msg += "✅ Mulai memantau:\n" + "\n".join(f"• {E(a)}" for a in added)
            if invalid:
                msg += ("\n⚠️ Tidak valid / tidak ditemukan: "
                        + ", ".join(E(i) for i in invalid))
            if not raw:
                msg += "Contoh: <code>/watch Hyakei/tft-comps-apk</code>"
            self.tg.send(chat_id, msg)
        elif cmd == "/unwatch":
            repo = normalize_repo(re.split(r"[\s,]+", args)[0]) if args else None
            if repo and repo in self.state.repos:
                with self.lock:
                    self.state.repos.remove(repo)
                    self.state.seen.pop(repo, None)
                    self.state.save()
                self.tg.send(chat_id, f"🗑️ Berhenti memantau <b>{E(repo)}</b>.")
            else:
                self.tg.send(chat_id, "⚠️ Repo itu tidak sedang dipantau. "
                                      "Cek dengan /list.")
        elif cmd == "/status":
            if not self.state.repos:
                self.tg.send(chat_id, "Belum ada repo. Tambah dengan /watch owner/repo")
            else:
                self.tg.send(chat_id, "\n\n".join(
                    self.summary(r) for r in list(self.state.repos)))
        elif cmd == "/latest":
            repo = normalize_repo(args.split()[0]) if args.strip() else None
            if args.strip() and not repo:
                self.tg.send(chat_id, "⚠️ Format repo tidak valid. Contoh: /latest owner/repo")
                return
            repo = repo or (self.state.repos[0] if self.state.repos else None)
            if not repo:
                self.tg.send(chat_id, "Belum ada repo. Contoh: /latest owner/repo")
                return
            snap = self.fetch_snapshot(repo)
            chunks = [f"📦 <b>{E(repo)}</b>"]
            if snap["commits"]:
                chunks.append(fmt_new_commits(repo, snap["commits"][:1])
                              .replace("Commit baru di", "Commit terakhir"))
            if snap["release"]:
                chunks.append(fmt_release(repo, snap["release"]))
            else:
                chunks.append("(repo ini belum punya release)")
            self.tg.send(chat_id, "\n\n".join(chunks))
        elif cmd == "/check":
            self.tg.send(chat_id, "🔍 Mengecek GitHub sekarang…")
            n = self.poll_all()
            self.tg.send(chat_id, "✅ Selesai. "
                                  f"{n} notifikasi baru dikirim ke subscriber."
                                  if n else "✅ Selesai, tidak ada yang baru.")
        else:
            self.tg.send(chat_id, "Perintah tidak dikenali. Ketik /help.")


# --------------------------------------------------------------------------- #
# Webhook GitHub (opsional)
# --------------------------------------------------------------------------- #
def make_webhook_handler(monitor: Monitor, secret: str):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, fmt, *args):  # log ringkas
            log(f"webhook {self.command} {self.path} — {fmt % args}")

        def _reply(self, code: int, body: str) -> None:
            data = body.encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def do_GET(self):
            self._reply(200, "ok") if self.path.startswith("/health") \
                else self._reply(404, "not found")

        def do_POST(self):
            # Fail-closed: tanpa secret webhook tidak melayani apa pun.
            if not secret:
                self._reply(503, "webhook disabled: GITHUB_WEBHOOK_SECRET not set")
                return
            if self.path.split("?", 1)[0] != "/github":
                self._reply(404, "not found")
                return
            try:
                length = int(self.headers.get("Content-Length") or 0)
            except ValueError:
                self._reply(400, "bad content-length")
                return
            if length < 0 or length > 1_000_000:
                self._reply(413, "payload too large")
                return
            body = self.rfile.read(length) if length else b""
            sig = self.headers.get("X-Hub-Signature-256", "")
            expected = "sha256=" + hmac.new(
                secret.encode(), body, hashlib.sha256).hexdigest()
            if not hmac.compare_digest(sig, expected):
                self._reply(401, "bad signature")
                return
            try:
                payload = json.loads(body.decode("utf-8") or "{}")
            except json.JSONDecodeError:
                self._reply(400, "invalid json")
                return
            if not isinstance(payload, dict):
                self._reply(400, "invalid payload")
                return
            # Dedup pengiriman ulang GitHub (delivery yang sama dikirim
            # ulang saat timeout): payload identik tidak disiarkan dua kali.
            delivery = self.headers.get("X-GitHub-Delivery", "")
            if delivery:
                with monitor.lock:
                    if delivery in monitor.seen_deliveries:
                        self._reply(200, "duplicate")
                        return
                    if len(monitor.seen_deliveries) > 1000:
                        monitor.seen_deliveries.clear()
                    monitor.seen_deliveries.add(delivery)
            event = self.headers.get("X-GitHub-Event", "")
            repo_obj = payload.get("repository")
            repo = repo_obj.get("full_name", "-") if isinstance(repo_obj, dict) else "-"
            text = None
            if event == "ping":
                self._reply(200, "pong")
                return
            if event == "push":
                commits = payload.get("commits") or []
                if commits:
                    lines = [f"📝 <b>Push ke {E(repo)}</b> "
                             f"({E(payload.get('ref',''))})\n"]
                    for c in commits[:10]:
                        if not isinstance(c, dict):
                            continue
                        sha = str(c.get("id") or "")[:7]
                        lines.append(
                            f"• {gh_link(c.get('url', ''), f'<code>{E(sha)}</code>')} "
                            f"{E(short(first_line(c.get('message')), 140))}")
                    text = "\n".join(lines)
            elif event == "release" and payload.get("action") == "published":
                text = fmt_release(repo, payload.get("release") or {})
            elif event == "pull_request":
                pr = payload.get("pull_request") or {}
                if not isinstance(pr, dict):
                    pr = {}
                if payload.get("action") == "opened":
                    text = f"📦 Repo: <b>{E(repo)}</b>\n" + fmt_pr(pr)
                elif payload.get("action") == "closed" and pr.get("merged_at"):
                    text = (f"🎉 <b>PR tergabung #{E(pr.get('number'))} di {E(repo)}</b>\n"
                            f"{E(short(pr.get('title'), 140))}\n"
                            f"🔗 {gh_link(pr.get('html_url', ''), 'Lihat PR')}")
            elif event == "issues" and payload.get("action") == "opened":
                text = (f"📦 Repo: <b>{E(repo)}</b>\n"
                        + fmt_issue(payload.get("issue") or {}))
            elif event == "workflow_run" and payload.get("action") == "completed":
                run = payload.get("workflow_run") or {}
                if not isinstance(run, dict):
                    run = {}
                if str(run.get("conclusion") or "").lower() in (
                        "failure", "cancelled", "timed_out") or monitor.cfg.notify_workflow_success:
                    text = (f"📦 Repo: <b>{E(repo)}</b>\n" + fmt_workflow_run(run))
            # Balas dulu, baru siaran: pengiriman Telegram yang lambat
            # tidak membuat GitHub mengulang delivery (yang kini di-dedup).
            self._reply(200, "ok")
            if text:
                try:
                    monitor.broadcast(text)
                except Exception as exc:
                    log(f"⚠️  broadcast webhook gagal: {exc}")

    return Handler


# --------------------------------------------------------------------------- #
# Main
# --------------------------------------------------------------------------- #
def github_loop(monitor: Monitor, interval: int, stop: threading.Event) -> None:
    while not stop.is_set():
        try:
            monitor.poll_all()
        except Exception as exc:
            log(f"⚠️  error polling GitHub: {exc}")
        stop.wait(interval)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Bot Telegram pemantau GitHub")
    parser.add_argument("--once", action="store_true",
                        help="cek sekali (untuk cron/GitHub Actions), lalu keluar")
    parser.add_argument("--env", default=None, help="path file .env kustom")
    args = parser.parse_args(argv)

    load_dotenv(Path(args.env) if args.env else None)
    cfg = Config()
    if not cfg.bot_token:
        print("❌ TELEGRAM_BOT_TOKEN belum diisi.\n"
              "   Buat bot lewat @BotFather (/newbot), lalu:\n"
              "   cp .env.example .env  →  isi token di .env\n"
              "   (atau export TELEGRAM_BOT_TOKEN=...)", file=sys.stderr)
        return 2

    state = State(cfg.state_file, cfg.default_repos)
    monitor = Monitor(cfg, state, GitHub(cfg.gh_token), Telegram(cfg.bot_token))

    if args.once:
        n = monitor.poll_all()
        log(f"--once selesai: {n} notifikasi.")
        return 0

    if not cfg.allowed_chat_ids:
        log("⚠️  ALLOWED_CHAT_IDS kosong — siapa pun bisa /start. "
            "Sebaiknya isi setelah dapat ID dari perintah /id.")
    log(f"🐙 Bot jalan. Repo: {', '.join(state.repos) or '(kosong)'} · "
        f"polling tiap {cfg.poll_interval} detik")

    stop = threading.Event()
    server = None
    if cfg.webhook_port and not cfg.webhook_secret:
        # Fail-closed: webhook tanpa secret bisa dipalsukan siapa pun.
        log("❌ WEBHOOK_PORT diset tanpa GITHUB_WEBHOOK_SECRET — "
            "webhook TIDAK dinyalakan. Isi secret-nya atau kosongkan WEBHOOK_PORT.")
    elif cfg.webhook_port:
        server = ThreadingHTTPServer(
            ("0.0.0.0", cfg.webhook_port),
            make_webhook_handler(monitor, cfg.webhook_secret))
        threading.Thread(target=server.serve_forever, daemon=True,
                         name="webhook").start()
        log(f"🪝 Webhook GitHub di port {cfg.webhook_port} "
            f"(POST /github, secret: ya)")

    threading.Thread(target=github_loop,
                     args=(monitor, cfg.poll_interval, stop),
                     daemon=True, name="github-poller").start()

    try:
        offset = int(state.data.get("tg_offset", 0) or 0)
    except (TypeError, ValueError):
        offset = 0
    try:
        while True:
            try:
                updates = monitor.tg.get_updates(offset)
            except Exception as exc:
                log(f"⚠️  Telegram getUpdates error: {exc} (coba lagi 3 detik)")
                time.sleep(3)
                continue
            for upd in updates:
                offset = upd.get("update_id", offset) + 1
                msg = upd.get("message") or {}
                chat = msg.get("chat") or {}
                text = msg.get("text") or ""
                if chat.get("id") and text:
                    try:
                        monitor.handle_message(int(chat["id"]), text)
                    except Exception as exc:
                        log(f"⚠️  error menangani pesan: {exc}")
                        try:
                            monitor.tg.send(int(chat["id"]),
                                            "⚠️ Maaf, terjadi kesalahan internal.")
                        except Exception:
                            pass
            if updates:
                # Persist offset so a restart does not re-execute
                # already-handled commands Telegram redelivers.
                state.data["tg_offset"] = offset
                state.save()
    except KeyboardInterrupt:
        log("\n👋 Bot berhenti.")
    finally:
        stop.set()
        if server:
            server.shutdown()
    return 0


if __name__ == "__main__":
    sys.exit(main())
