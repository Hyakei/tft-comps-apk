#!/usr/bin/env python3
"""Tes cepat bot tanpa jaringan: python3 -m unittest test_bot -v"""

import copy
import hashlib
import os
import hmac
import json
import tempfile
import threading
import time
import unittest
from unittest.mock import patch
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path

import bot
import gh_actions_notify as gan


class FakeGitHub:
    def __init__(self):
        self.fail_markers = set()  # substring path -> get() returns None
        self.commits = [{
            "sha": "aaa111bbb222", "html_url": "https://github.com/o/r/commit/aaa111",
            "commit": {"message": "feat: satu\n\nisi",
                       "author": {"name": "Hyakei", "date": "2026-12-07T01:00:00Z"}},
            "author": {"login": "Hyakei"},
        }]
        self.release = {"tag_name": "v1.0.0", "name": "Rilis 1",
                        "published_at": "2026-12-01T00:00:00Z",
                        "html_url": "https://github.com/o/r/releases/v1.0.0",
                        "body": "catatan", "assets": []}
        self.pulls = [{"number": 1, "title": "PR pertama",
                       "html_url": "https://github.com/o/r/pull/1",
                       "created_at": "2026-12-07T01:00:00Z",
                       "user": {"login": "alice"}}]
        self.issues = [{"number": 2, "title": "Issue pertama",
                        "html_url": "https://github.com/o/r/issues/2",
                        "created_at": "2026-12-07T01:00:00Z",
                        "user": {"login": "bob"}, "labels": []},
                       {"number": 3, "title": "PR tersamar issue",
                        "pull_request": {}, "user": {"login": "x"}}]
        self.runs = [{"id": 10, "name": "Build APK", "status": "completed",
                      "conclusion": "success", "head_branch": "main",
                      "created_at": "2026-12-07T01:00:00Z",
                      "html_url": "https://github.com/o/r/actions/runs/10"}]

    def get(self, path):
        if any(m in path for m in self.fail_markers):
            return None
        if path.startswith("/repos/") and "/actions/runs" in path:
            return {"workflow_runs": copy.deepcopy(self.runs)}
        if path.endswith("/commits?per_page=5"):
            return copy.deepcopy(self.commits)
        if path.endswith("/releases/latest"):
            return copy.deepcopy(self.release)
        if "/pulls" in path:
            return copy.deepcopy(self.pulls)
        if "/issues" in path:
            return copy.deepcopy(self.issues)
        if path.startswith("/repos/"):
            return {"full_name": path[7:]}  # repo exists
        return None


class FakeTelegram:
    def __init__(self):
        self.sent = []

    def send(self, chat_id, text):
        self.sent.append((chat_id, text))

    def texts_for(self, chat_id):
        return "".join(t for c, t in self.sent if c == chat_id)


def make_monitor(allowed=()):
    cfg = bot.Config.__new__(bot.Config)
    cfg.bot_token = "x"
    cfg.gh_token = ""
    cfg.allowed_chat_ids = set(allowed)
    cfg.default_repos = ["o/r"]
    cfg.poll_interval = 60
    cfg.state_file = Path(tempfile.mkdtemp()) / "state.json"
    cfg.webhook_port = 0
    cfg.webhook_secret = ""
    cfg.notify_workflow_success = False
    state = bot.State(cfg.state_file, cfg.default_repos)
    gh, tg = FakeGitHub(), FakeTelegram()
    return bot.Monitor(cfg, state, gh, tg), gh, tg, state


class PollTest(unittest.TestCase):
    def setUp(self):
        self.mon, self.gh, self.tg, self.state = make_monitor()
        self.state.subscribe(42)

    def test_first_poll_seeds_silently(self):
        self.assertEqual(self.mon.poll_all(), 0)
        self.assertEqual(self.tg.sent, [])

    def test_new_commit_release_pr_issue_notify(self):
        self.mon.poll_all()  # seed
        self.gh.commits.insert(0, {
            "sha": "zzz999yyy888", "html_url": "https://github.com/o/r/commit/zzz999",
            "commit": {"message": "fix: <b>penting</b>",
                       "author": {"name": "Hyakei", "date": "2026-12-07T02:00:00Z"}},
            "author": {"login": "Hyakei"}})
        self.gh.release = dict(self.gh.release, tag_name="v1.1.0")
        self.gh.pulls.append(dict(self.gh.pulls[0], number=5, title="PR kedua"))
        self.gh.issues.append({"number": 6, "title": "Issue kedua",
                               "html_url": "https://github.com/o/r/issues/6",
                               "created_at": "2026-12-07T02:00:00Z",
                               "user": {"login": "carol"}, "labels": []})
        self.gh.runs.insert(0, dict(self.gh.runs[0], id=11,
                                    conclusion="failure"))
        n = self.mon.poll_all()
        all_text = "".join(t for _, t in self.tg.sent)
        self.assertEqual(n, 5)  # commit, release, PR, issue, workflow gagal
        self.assertIn("&lt;b&gt;penting&lt;/b&gt;", all_text)  # judul commit ter-escape HTML
        self.assertIn("v1.1.0", all_text)
        self.assertIn("PR kedua", all_text)
        self.assertIn("Issue kedua", all_text)
        self.assertIn("GAGAL", all_text)

    def test_no_repeat_notification(self):
        self.mon.poll_all()
        self.mon.poll_all()
        self.assertEqual(self.tg.sent, [])

    def test_failed_fetch_preserves_seen_ids(self):
        self.mon.poll_all()  # seed: pr_ids=[1], issue_ids=[2]
        self.gh.fail_markers = {"/pulls", "/issues"}
        self.mon.poll_all()
        seen = self.state.seen["o/r"]
        self.assertEqual(seen["pr_ids"], [1])
        self.assertEqual(seen["issue_ids"], [2])
        self.assertEqual(self.tg.sent, [])
        self.gh.fail_markers = set()
        self.mon.poll_all()  # pulih: tidak boleh banjir notifikasi ulang
        self.assertEqual(self.tg.sent, [])


class CommandTest(unittest.TestCase):
    def setUp(self):
        self.mon, self.gh, self.tg, self.state = make_monitor(allowed={7, 42})

    def test_start_subscribes_and_lists_repos(self):
        self.mon.handle_message(42, "/start")
        self.assertIn(42, self.state.chats)
        self.assertIn("o/r", self.tg.texts_for(42))

    def test_watch_unwatch_list(self):
        self.mon.handle_message(7, "/watch o/repo-baru")
        self.assertIn("o/repo-baru", self.state.repos)
        self.mon.handle_message(7, "/list")
        self.assertIn("o/repo-baru", self.tg.texts_for(7))
        self.mon.handle_message(7, "/unwatch o/repo-baru")
        self.assertNotIn("o/repo-baru", self.state.repos)

    def test_watch_invalid_repo(self):
        self.mon.handle_message(7, "/watch bukan-format")
        self.assertIn("Tidak valid", self.tg.texts_for(7))

    def test_status_and_latest(self):
        self.mon.handle_message(7, "/status")
        self.assertIn("PR terbuka: 1", self.tg.texts_for(7))
        self.mon.handle_message(7, "/latest")
        self.assertIn("v1.0.0", self.tg.texts_for(7))

    def test_admin_denied_without_allowlist(self):
        mon, gh, tg, state = make_monitor()  # allowlist kosong
        mon.handle_message(7, "/watch o/repo-baru")
        self.assertIn("admin", tg.texts_for(7))
        self.assertNotIn("o/repo-baru", state.repos)
        mon.handle_message(7, "/unwatch o/r")
        self.assertIn("o/r", state.repos)

    def test_stop_unsubscribes(self):
        self.mon.handle_message(42, "/start")
        self.assertIn(42, self.state.chats)
        self.mon.handle_message(42, "/stop")
        self.assertNotIn(42, self.state.chats)

    def test_broadcast_only_to_allowlist_when_set(self):
        mon, gh, tg, state = make_monitor(allowed={99})
        state.subscribe(42)  # subscriber lama sebelum allowlist dikunci
        mon.broadcast("halo")
        self.assertEqual([c for c, _ in tg.sent], [99])

    def test_unauthorized_chat_rejected_but_id_works(self):
        mon, gh, tg, _ = make_monitor(allowed={99})
        mon.handle_message(42, "/start")
        self.assertIn("privat", tg.texts_for(42))
        self.assertEqual(mon.state.chats, [])
        mon.handle_message(42, "/id")
        self.assertIn("42", tg.texts_for(42))


class WebhookTest(unittest.TestCase):
    def setUp(self):
        self.mon, self.gh, self.tg, self.state = make_monitor()
        self.state.subscribe(42)
        self.server = ThreadingHTTPServer(
            ("127.0.0.1", 0), bot.make_webhook_handler(self.mon, "rahasia"))
        self.port = self.server.server_address[1]
        threading.Thread(target=self.server.serve_forever, daemon=True).start()

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()

    def _post(self, event, payload, secret="rahasia", path="/github", port=None,
              delivery=None):
        body = json.dumps(payload).encode()
        sig = "sha256=" + hmac.new(secret.encode(), body, hashlib.sha256).hexdigest()
        headers = {"Content-Type": "application/json",
                   "X-GitHub-Event": event, "X-Hub-Signature-256": sig}
        if delivery:
            headers["X-GitHub-Delivery"] = delivery
        req = urllib.request.Request(
            f"http://127.0.0.1:{port or self.port}{path}", data=body, method="POST",
            headers=headers)
        return urllib.request.urlopen(req, timeout=5)

    def test_push_webhook_broadcasts(self):
        payload = {"repository": {"full_name": "o/r"}, "ref": "refs/heads/main",
                   "commits": [{"id": "abc1234def", "message": "feat: lewat webhook",
                                "url": "https://github.com/o/r/commit/abc1234"}]}
        with self._post("push", payload) as resp:
            self.assertEqual(resp.status, 200)
        # Handler membalas sebelum broadcast: tunggu sesaat.
        for _ in range(50):
            if self.tg.sent:
                break
            time.sleep(0.05)
        self.assertIn("lewat webhook", self.tg.texts_for(42))

    def test_bad_signature_rejected(self):
        with self.assertRaises(urllib.error.HTTPError) as ctx:
            self._post("push", {}, secret="salah")
        self.assertEqual(ctx.exception.code, 401)
        self.assertEqual(self.tg.sent, [])

    def test_duplicate_delivery_not_rebroadcast(self):
        payload = {"repository": {"full_name": "o/r"}, "ref": "refs/heads/main",
                   "commits": [{"id": "abc1234def", "message": "feat: sekali saja",
                                "url": "https://github.com/o/r/commit/abc1234"}]}
        with self._post("push", payload, delivery="d-1") as resp:
            self.assertEqual(resp.status, 200)
        with self._post("push", payload, delivery="d-1") as resp:
            self.assertEqual(resp.status, 200)
        for _ in range(50):
            if self.tg.sent:
                break
            time.sleep(0.05)
        time.sleep(0.2)  # beri kesempatan broadcast duplikat muncul (harusnya tidak)
        self.assertEqual(len(self.tg.sent), 1)

    def test_wrong_path_rejected(self):
        with self.assertRaises(urllib.error.HTTPError) as ctx:
            self._post("push", {}, path="/bukan-github")
        self.assertEqual(ctx.exception.code, 404)

    def test_no_secret_fails_closed(self):
        server = ThreadingHTTPServer(
            ("127.0.0.1", 0), bot.make_webhook_handler(self.mon, ""))
        port = server.server_address[1]
        threading.Thread(target=server.serve_forever, daemon=True).start()
        try:
            with self.assertRaises(urllib.error.HTTPError) as ctx:
                self._post("ping", {}, secret="apa-pun", port=port)
            self.assertEqual(ctx.exception.code, 503)
        finally:
            server.shutdown()
            server.server_close()


class HardeningTest(unittest.TestCase):
    def test_pr_number_and_url_injection_escaped(self):
        msg = bot.fmt_pr({"number": "<b>pwn</b>", "title": "x",
                          "user": {"login": "a"}, "created_at": None,
                          "html_url": "javascript:alert(1)"})
        self.assertIn("&lt;b&gt;pwn&lt;/b&gt;", msg)
        self.assertNotIn("javascript:", msg)
        self.assertNotIn('href="javascript:', msg)

    def test_workflow_conclusion_escaped(self):
        msg = bot.fmt_workflow_run({"name": "X", "status": "completed",
                                     "conclusion": "<b>hi</b>", "head_branch": "main",
                                     "created_at": None, "html_url": ""})
        self.assertIn("&lt;b&gt;hi&lt;/b&gt;", msg)

    def test_long_line_is_hard_wrapped(self):
        chunks = bot.Telegram("x")._chunks("a" * 5000)
        self.assertTrue(all(len(c) <= 3800 for c in chunks))
        self.assertEqual("".join(chunks), "a" * 5000)

    def test_admin_cooldown(self):
        mon, gh, tg, _ = make_monitor(allowed={7})
        mon.handle_message(7, "/status")
        mon.handle_message(7, "/status")
        self.assertIn("Tunggu sebentar", tg.texts_for(7))

    def test_repo_traversal_rejected(self):
        self.assertIsNone(bot.normalize_repo("../foo"))
        self.assertIsNone(bot.normalize_repo("a/../b"))
        self.assertIsNone(bot.normalize_repo("-a/b"))


class GhActionsNotifyTest(unittest.TestCase):
    def test_manual_dispatch_test_message(self):
        msg = gan.build_message("workflow_dispatch",
                                {"repository": {"full_name": "o/r"}},
                                run_url="https://github.com/o/r/actions/runs/9")
        self.assertIn("Pesan tes", msg)
        self.assertIn('href="https://github.com/o/r"', msg)  # link repo
        self.assertIn('href="https://github.com/o/r/actions/runs/9"', msg)  # link run

    def test_push_message(self):
        payload = {"repository": {"full_name": "o/r"}, "ref": "refs/heads/main",
                   "compare": "https://github.com/o/r/compare/111...222",
                   "commits": [{"id": "abc1234def", "message": "fix: <x>",
                                "url": "https://github.com/o/r/commit/abc1234",
                                "author": {"name": "Hyakei"}}]}
        msg = gan.build_message("push", payload)
        self.assertIn("Push baru ke", msg)
        self.assertIn("&lt;x&gt;", msg)  # ter-escape
        self.assertIn('href="https://github.com/o/r"', msg)  # link repo
        self.assertIn('href="https://github.com/o/r/commit/abc1234"', msg)  # link commit
        self.assertIn('href="https://github.com/o/r/compare/111...222"', msg)  # link compare

    def test_workflow_success_silent_except_build_apk(self):
        run = {"name": "PR Checks", "status": "completed", "conclusion": "success",
               "head_branch": "main", "created_at": "2026-12-07T01:00:00Z",
               "html_url": "https://github.com/o/r/actions/runs/1"}
        payload = {"repository": {"full_name": "o/r"}, "action": "completed",
                   "workflow_run": run}
        self.assertIsNone(gan.build_message("workflow_run", payload))
        run["name"] = "Build APK"
        self.assertIn("berhasil", gan.build_message("workflow_run", payload))
        run["name"] = "PR Checks"
        run["conclusion"] = "failure"
        self.assertIn("GAGAL", gan.build_message("workflow_run", payload))

    def test_missing_secrets_skips_successfully(self):
        old = {k: os.environ.pop(k, None) for k in
               ("TELEGRAM_BOT_TOKEN", "TELEGRAM_CHAT_ID", "TELEGRAM_CHAT_IDS")}
        try:
            self.assertEqual(gan.main([]), 0)  # dilewati, bukan error
        finally:
            for k, v in old.items():
                if v is not None:
                    os.environ[k] = v

    def test_corrupt_event_file_skips_successfully(self):
        with tempfile.TemporaryDirectory() as td:
            bad = Path(td) / "event.json"
            bad.write_text("{bukan json", encoding="utf-8")
            env = {"TELEGRAM_BOT_TOKEN": "x", "TELEGRAM_CHAT_ID": "42"}
            with patch.dict(os.environ, env):
                rc = gan.main(["--event", "push", "--event-file", str(bad)])
            self.assertEqual(rc, 0)  # dilewati, workflow tidak merah


class HelperTest(unittest.TestCase):
    def test_send_disables_link_preview(self):
        calls = []

        class CaptureTelegram(bot.Telegram):
            def api(self, method, payload, timeout=35):
                calls.append((method, payload))
                return {"ok": True}

        CaptureTelegram("token-uji").send(42, "halo <b>tes</b>")
        self.assertEqual(calls[0][0], "sendMessage")
        self.assertEqual(calls[0][1]["link_preview_options"],
                         {"is_disabled": True})

    def test_normalize_repo(self):
        self.assertEqual(bot.normalize_repo("https://github.com/a/b.git"), "a/b")
        self.assertEqual(bot.normalize_repo("a/b"), "a/b")
        self.assertIsNone(bot.normalize_repo("justname"))
        self.assertIsNone(bot.normalize_repo("a/b/c"))


if __name__ == "__main__":
    unittest.main()
