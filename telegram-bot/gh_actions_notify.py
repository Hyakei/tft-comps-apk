#!/usr/bin/env python3
"""Notifier Telegram berbasis GitHub Actions -- TANPA server/VPS.

Workflow `.github/workflows/telegram-notify.yml` menjalankan skrip ini
setiap ada event (push, release, PR/issue baru, workflow selesai).
Skrip membaca payload event dari $GITHUB_EVENT_PATH lalu mengirim pesan
ke Telegram memakai formatter yang sama dengan bot.py.

Environment variable:
  TELEGRAM_BOT_TOKEN   token dari @BotFather            (secret)
  TELEGRAM_CHAT_ID     chat ID tujuan, pisahkan koma     (secret)
                       (alias: TELEGRAM_CHAT_IDS)

Jika salah satu belum diset, skrip mencetak peringatan dan keluar dengan
sukses (workflow tidak merah) -- jadi aman sebelum secrets diatur.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import bot  # noqa: E402  (formatter & klien Telegram dipakai bersama)


def build_message(event: str, payload: dict, run_url: str = "") -> str | None:
    """Susun pesan Telegram dari payload event GitHub. None = jangan kirim."""
    repo = (payload.get("repository") or {}).get("full_name", "-")
    # Nama repo selalu dijadikan link agar pesan mudah diklik balik ke GitHub.
    if "/" in repo and repo != "-":
        repo_html = (f'<a href="https://github.com/{bot.E(repo)}">'
                     f"<b>{bot.E(repo)}</b></a>")
    else:
        repo_html = f"<b>{bot.E(repo)}</b>"

    if event == "workflow_dispatch":
        lines = ["🧪 <b>Pesan tes dari GitHub Actions</b>",
                 f"📦 Repo: {repo_html}"]
        if run_url:
            lines.append(f'🔗 {bot.gh_link(run_url, "Lihat run workflow ini di GitHub Actions")}')
        lines.append("Koneksi bot Telegram ↔ GitHub Actions berhasil. 🎉")
        return "\n".join(lines)

    if event == "push":
        commits = payload.get("commits") or []
        if not commits:
            return None
        branch = (payload.get("ref") or "").removeprefix("refs/heads/")
        lines = [f"📝 <b>Push baru ke</b> {repo_html} 🌿 {bot.E(branch)}\n"]
        for c in commits[:10]:
            if not isinstance(c, dict):
                continue
            author_obj = c.get("author") or {}
            author = author_obj.get("name") or "-" if isinstance(author_obj, dict) else "-"
            sha = str(c.get("id") or "")[:7]
            lines.append(
                f"• {bot.gh_link(c.get('url', ''), f'<code>{bot.E(sha)}</code>')} "
                f"{bot.E(bot.short(bot.first_line(c.get('message')), 140))}\n"
                f"  👤 {bot.E(author)}")
        if len(commits) > 10:
            lines.append(f"…dan {len(commits) - 10} commit lain")
        if payload.get("compare"):
            lines.append(f'🔗 {bot.gh_link(payload["compare"], "Lihat semua perubahan (compare)")}')
        return "\n".join(lines)

    if event == "release" and payload.get("action") == "published":
        return bot.fmt_release(repo, payload.get("release") or {})

    if event == "pull_request" and payload.get("action") in ("opened", "reopened"):
        return (f"📦 Repo: {repo_html}\n"
                + bot.fmt_pr(payload.get("pull_request") or {}))

    if event == "issues" and payload.get("action") == "opened":
        return (f"📦 Repo: {repo_html}\n"
                + bot.fmt_issue(payload.get("issue") or {}))

    if event == "workflow_run" and payload.get("action") == "completed":
        run = payload.get("workflow_run") or {}
        conc = (run.get("conclusion") or "").lower()
        # Gagal selalu dilaporkan. Sukses hanya untuk build APK manual,
        # karena artinya artefak APK baru siap diunduh.
        if conc in ("failure", "cancelled", "timed_out") or (
                conc == "success" and run.get("name") == "Build APK"):
            return (f"📦 Repo: {repo_html}\n" + bot.fmt_workflow_run(run))
        return None

    return None


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Notifier Telegram dari GitHub Actions")
    ap.add_argument("--event", default=os.getenv("GITHUB_EVENT_NAME", ""))
    ap.add_argument("--event-file", default=os.getenv("GITHUB_EVENT_PATH", ""))
    args = ap.parse_args(argv)

    token = os.getenv("TELEGRAM_BOT_TOKEN", "").strip()
    raw_chats = os.getenv("TELEGRAM_CHAT_ID", "") or os.getenv("TELEGRAM_CHAT_IDS", "")
    chat_ids, invalid_chats = [], []
    for part in raw_chats.replace(" ", "").split(","):
        if not part:
            continue
        if part.lstrip("-").isdigit():
            chat_ids.append(int(part))
        else:
            invalid_chats.append(part)
    if invalid_chats:
        bot.log(f"⚠️  TELEGRAM_CHAT_ID berisi nilai tidak valid (diabaikan): "
                f"{', '.join(invalid_chats)}")
    if not token or not chat_ids:
        bot.log("⚠️  TELEGRAM_BOT_TOKEN / TELEGRAM_CHAT_ID belum diset di "
                "secrets repo -- notifikasi dilewati (bukan error).")
        return 0

    if not args.event_file:
        print("❌ --event-file / $GITHUB_EVENT_PATH tidak ada", file=sys.stderr)
        return 2
    try:
        payload = json.loads(Path(args.event_file).read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        # Notifikasi itu kanal sampingan: payload event yang rusak
        # tidak boleh memerahkan workflow yang sebenarnya berhasil.
        bot.log(f"⚠️  payload event tidak terbaca ({exc}) — notifikasi dilewati.")
        return 0
    if not isinstance(payload, dict):
        bot.log("⚠️  payload event bukan objek JSON — notifikasi dilewati.")
        return 0
    server = os.getenv("GITHUB_SERVER_URL", "https://github.com").rstrip("/")
    repo_env = os.getenv("GITHUB_REPOSITORY", "")
    run_id = os.getenv("GITHUB_RUN_ID", "")
    run_url = (f"{server}/{repo_env}/actions/runs/{run_id}"
               if repo_env and run_id else "")
    text = build_message(args.event, payload, run_url=run_url)
    if not text:
        bot.log(f"ℹ️  Event '{args.event}' tidak perlu notifikasi.")
        return 0

    tg = bot.Telegram(token)
    ok = 0
    for chat_id in chat_ids:
        try:
            tg.send(chat_id, text)
            ok += 1
        except Exception as exc:
            bot.log(f"⚠️  gagal kirim ke chat {chat_id}: {exc}")
    bot.log(f"✉️  Notifikasi terkirim ke {ok}/{len(chat_ids)} chat.")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
