import importlib.util
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import store_listing as listing


class StoreListingTest(unittest.TestCase):
    def test_copy_lengths_and_languages(self):
        data = listing.listings()
        self.assertEqual(len(data), 8)
        self.assertEqual(set(data), set(listing.LOCALES))
        self.assertIn("Il nonno", data["it-IT"]["fullDescription"])

    @unittest.skipUnless(importlib.util.find_spec("PIL"), "Pillow is installed by the listing workflow")
    def test_real_assets(self):
        from PIL import Image
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)
            listing.preview(listing.ROOT / "store/source", path)
            self.assertTrue((path / "preview.html").is_file())
            with Image.open(path / "icon.png") as icon:
                self.assertEqual(icon.size, (512, 512))
                self.assertEqual(icon.mode, "RGBA")
            self.assertLess((path / "icon.png").stat().st_size, 1024 * 1024)
            with Image.open(path / "feature-graphic.png") as graphic:
                self.assertEqual(graphic.size, (1024, 500))
                self.assertEqual(graphic.mode, "RGB")
            for p in listing.graphic_files(path)["phoneScreenshots"]:
                with Image.open(p) as screenshot:
                    self.assertGreaterEqual(min(screenshot.size), 320)
                    self.assertLessEqual(max(screenshot.size), 3840)
                    self.assertLessEqual(max(screenshot.size), 2 * min(screenshot.size))
                    self.assertEqual(screenshot.mode, "RGB")

    def test_publish_changes_public_listing_only(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)
            for paths in listing.graphic_files(path).values():
                for p in paths:
                    p.write_bytes(b"fixture")
            called = []
            def fake_request(method, url, data=None):
                called.append((method, url, data))
                if url.endswith("/details"):
                    return {"defaultLanguage": "en-US"}
                if url.endswith("/listings"):
                    return {"listings": [{"language": "it-IT", "video": "https://example.test/video"},
                                         {"language": "ja-JP", "title": "Keep"}]}
                if method == "GET":
                    return {"images": [{"id": "previous", "sha256": "old"}]}
                return {}
            with mock.patch.object(listing, "open_edit", return_value="temporary"), \
                 mock.patch.object(listing, "request", side_effect=fake_request), \
                 mock.patch.object(listing, "upload_image") as upload, \
                 mock.patch.object(listing, "discard") as discard:
                listing.remote("publish", path)
                discard.assert_not_called()
            puts = [x for x in called if x[0] == "PUT"]
            self.assertEqual(len(puts), 8)
            self.assertTrue(any(x[1].endswith("/it-IT") and x[2]["video"] == "https://example.test/video" for x in puts))
            self.assertFalse(any("/ja-JP" in x[1] for x in called))
            self.assertFalse(any("/tracks" in x[1] or "/bundles" in x[1] for x in called))
            self.assertEqual(upload.call_count, 10)
            self.assertIn("ERROR_IF_IN_REVIEW", called[-1][1])
            self.assertIn("changesNotSentForReview=true", called[-1][1])

    def test_commit_never_submits_other_pending_changes(self):
        error = RuntimeError("Play API POST: HTTP 400: Changes are sent for review automatically. "
                             "The query parameter changesNotSentForReview must not be set.")
        with mock.patch.object(listing, "request", side_effect=error) as req:
            with self.assertRaisesRegex(RuntimeError, "must not be set"):
                listing.commit_listing(listing.BASE + "/temporary")
            req.assert_called_once()

    def test_explicit_mode_submits_for_review(self):
        with mock.patch.object(listing, "request", return_value={}) as req:
            listing.commit_listing(listing.BASE + "/temporary", submit=True)
        self.assertIn("ERROR_IF_IN_REVIEW", req.call_args.args[1])
        self.assertNotIn("changesNotSentForReview", req.call_args.args[1])

    def test_commit_does_not_retry_other_errors(self):
        url = listing.BASE + "/temporary"
        error = RuntimeError("Play API POST: HTTP 400: CHANGES_ALREADY_IN_REVIEW")
        with mock.patch.object(listing, "request", side_effect=error) as req:
            with self.assertRaisesRegex(RuntimeError, "CHANGES_ALREADY_IN_REVIEW"):
                listing.commit_listing(url)
            req.assert_called_once()

    def test_inspect_never_commits(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)
            def fake_request(method, url, data=None):
                self.assertEqual(method, "GET")
                if url.endswith("/details"):
                    return {"defaultLanguage": "it-IT"}
                return {}
            with mock.patch.object(listing, "open_edit", return_value="temporary"), \
                 mock.patch.object(listing, "request", side_effect=fake_request), \
                 mock.patch.object(listing, "discard") as discard:
                listing.remote("inspect", path)
                discard.assert_called_once()
            self.assertTrue((path / "current-listing.json").is_file())

    def test_invalid_default_discarded(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)
            for paths in listing.graphic_files(path).values():
                for p in paths:
                    p.write_bytes(b"fixture")
            with mock.patch.object(listing, "open_edit", return_value="temporary"), \
                 mock.patch.object(listing, "request", side_effect=[{"defaultLanguage": "ja-JP"}, {}]), \
                 mock.patch.object(listing, "discard") as discard:
                with self.assertRaisesRegex(ValueError, "Default language"):
                    listing.remote("publish", path)
                discard.assert_called_once()

    def test_upload_error_discards(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)
            for paths in listing.graphic_files(path).values():
                for p in paths:
                    p.write_bytes(b"fixture")
            def fake_request(method, url, data=None):
                if url.endswith("/details"):
                    return {"defaultLanguage": "it-IT"}
                if ":commit" in url:
                    self.fail("An incomplete edit must not be committed")
                return {}
            with mock.patch.object(listing, "open_edit", return_value="temporary"), \
                 mock.patch.object(listing, "request", side_effect=fake_request), \
                 mock.patch.object(listing, "upload_image", side_effect=RuntimeError("upload failed")), \
                 mock.patch.object(listing, "discard") as discard:
                with self.assertRaisesRegex(RuntimeError, "upload failed"):
                    listing.remote("publish", path)
                discard.assert_called_once()


if __name__ == "__main__":
    unittest.main()
