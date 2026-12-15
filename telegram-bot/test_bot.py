#!/usr/bin/env python3
"""Tes cepat formatter + notifier Actions tanpa jaringan:
python3 -m unittest test_bot -v"""

import os
import tempfile
import unittest
from unittest.mock import patch
from pathlib import Path

import bot
import gh_actions_notify as gan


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


if __name__ == "__main__":
    unittest.main()
