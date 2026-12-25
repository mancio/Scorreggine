import contextlib
import io
import pathlib
import tempfile
import unittest
from types import SimpleNamespace
from unittest.mock import patch

import play_release as play


class ReleaseTests(unittest.TestCase):
    def test_next_code_considers_all_tracks_and_artifacts(self):
        def fake(method, url, data=None, binary=False):
            if method == "POST":
                return {"id": "test-edit"}
            if method == "DELETE":
                return {}
            if url.endswith("/bundles"):
                return {"bundles": [{"versionCode": 12}]}
            if url.endswith("/apks"):
                return {"apks": [{"versionCode": 10}]}
            if url.endswith("/tracks"):
                return {"tracks": [{"releases": [{"versionCodes": ["15"]}]}]}
            raise AssertionError(url)
        output = io.StringIO()
        with patch.object(play, "request", side_effect=fake), contextlib.redirect_stdout(output):
            play.next_code(9)
        self.assertEqual(output.getvalue().strip(), "16")

    def test_publish_checks_code_before_upload(self):
        with patch.object(play, "open_edit", return_value="e"), patch.object(play, "max_code", return_value=11), patch.object(play, "request") as req:
            with self.assertRaisesRegex(ValueError, "no longer available"):
                play.publish(SimpleNamespace(floor=9, code=10))
            req.assert_called_once_with("DELETE", play.BASE + "/e")

    def test_publish_upload_validate_commit(self):
        calls = []
        def fake(method, url, data=None, binary=False):
            calls.append((method, url, data, binary))
            if url.endswith("/tracks/internal"):
                return {"track": "internal", "releases": []}
            if binary:
                self.assertEqual(data, b"example-bundle")
                return {"versionCode": 10}
            return {"id": "e"}
        with tempfile.TemporaryDirectory() as directory:
            bundle = pathlib.Path(directory) / "app.aab"
            bundle.write_bytes(b"example-bundle")
            args = SimpleNamespace(floor=9, code=10, track="internal", status="completed", tag="v1.0.0-alpha.1", bundle=bundle)
            with patch.object(play, "open_edit", return_value="e"), patch.object(play, "max_code", return_value=9), patch.object(play, "request", side_effect=fake):
                play.publish(args)
        self.assertEqual([x[0] for x in calls], ["GET", "POST", "PUT", "POST", "POST"])
        self.assertEqual(calls[2][2]["releases"][0]["versionCodes"], ["10"])
        self.assertTrue(calls[3][1].endswith(":validate"))
        self.assertTrue(calls[4][1].endswith(":commit"))

    def test_draft_app_replaces_the_previous_draft(self):
        def fake(method, url, data=None, binary=False):
            if method == "GET":
                return {"track": "internal", "releases": [{"status": "draft"}]}
            if method == "PUT":
                self.assertEqual(data["releases"][0]["status"], "draft")
            return {"versionCode": 2} if binary else {"id": "e"}
        with tempfile.TemporaryDirectory() as directory:
            bundle = pathlib.Path(directory) / "app.aab"
            bundle.write_bytes(b"example-bundle")
            args = SimpleNamespace(floor=0, code=2, track="internal", status="draft", tag="v1.0.0-alpha.2", bundle=bundle)
            with patch.object(play, "open_edit", return_value="e"), patch.object(play, "max_code", return_value=1), patch.object(play, "request", side_effect=fake), contextlib.redirect_stdout(io.StringIO()):
                play.publish(args)
            args.status = "completed"
            with patch.object(play, "open_edit", return_value="e"), patch.object(play, "max_code", return_value=1), patch.object(play, "request", side_effect=fake):
                with self.assertRaisesRegex(ValueError, "draft or staged"):
                    play.publish(args)


if __name__ == "__main__":
    unittest.main()
