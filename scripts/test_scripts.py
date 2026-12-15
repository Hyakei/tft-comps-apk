#!/usr/bin/env python3
"""Offline unit tests for the sync scripts' pure functions.

Run: python3 -m unittest test_scripts -v   (from scripts/)
No network: common.get is never called. These cover the pieces
that have actually broken before — team-code padding (28/46 codes
rejected by the game, 2026-12-03), patch-label parsing (stale
label froze auto-sync 2026-12-09..13), and the validator's
path-traversal guard on upstream-supplied icon names.
"""
import unittest

import common
import validate_data


class SetConstantsTest(unittest.TestCase):
    def test_derived_values_agree(self):
        self.assertEqual(common.SET_SLUG_PREFIX, f"set-{common.SET}-")
        self.assertEqual(common.TEAM_CODE_SUFFIX, f"TFTSet{common.SET}")
        self.assertEqual(common.slug("ahri-alune"),
                         f"set-{common.SET}-ahri-alune")

    def test_patch_fallback_matches_set(self):
        # A fallback from another set would fail validation loudly,
        # but catching it here is cheaper than a frozen sync.
        self.assertTrue(common.PATCH_FALLBACK.startswith(f"{common.SET}."))


class ParsePatchLabelTest(unittest.TestCase):
    def test_letter_suffix(self):
        self.assertEqual(
            common.parse_patch_label("<h1>Patch 19.1c</h1>"), "19.1c")

    def test_no_suffix(self):
        self.assertEqual(common.parse_patch_label("Patch 19.2 is live"),
                         "19.2")

    def test_missing(self):
        self.assertIsNone(common.parse_patch_label("no label here"))


class TeamCodeTest(unittest.TestCase):
    def test_pads_to_ten_slots(self):
        # 7 segments -> three '000' pads; a single pad was the bug.
        code = common.team_code(["0a"] * 7)
        self.assertEqual(code, "02" + "0a" * 7 + "000" * 3
                         + common.TEAM_CODE_SUFFIX)

    def test_full_board_no_pad(self):
        code = common.team_code(["0a"] * 10)
        self.assertEqual(code, "02" + "0a" * 10 + common.TEAM_CODE_SUFFIX)

    def test_empty_segments_skipped(self):
        # Instruments have no hexIndex and must not take a slot.
        self.assertEqual(common.team_code(["0a", "", "0b"]),
                         common.team_code(["0a", "0b"]))

    def test_overflow_asserts(self):
        with self.assertRaises(AssertionError):
            common.team_code(["0a"] * 11)


class ValidatorGuardTest(unittest.TestCase):
    def setUp(self):
        validate_data.errors.clear()
        validate_data.warnings.clear()

    def test_need_file_rejects_traversal(self):
        validate_data.need_file("../data.json", "test")
        self.assertEqual(len(validate_data.errors), 1)
        self.assertIn("escapes assets/", validate_data.errors[0])

    def test_need_file_missing(self):
        validate_data.need_file("units/NoSuchUnit.webp", "test")
        self.assertEqual(len(validate_data.errors), 1)
        self.assertIn("missing asset", validate_data.errors[0])

    def test_check_unit_entry_malformed(self):
        validate_data.check_unit_entry("slug", "board", "nope", 2)
        validate_data.check_unit_entry("slug", "board", ["only-name"], 2)
        self.assertEqual(len(validate_data.errors), 2)


if __name__ == "__main__":
    unittest.main()
