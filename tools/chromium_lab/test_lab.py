from __future__ import annotations

import hashlib
from http.client import HTTPConnection
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

from apply_sample import patch_activity, patch_manifest, patch_rules
from lab_site import DIGEST, FILE, serve
from tablet import REVIEW, Tablet
from verify_smoke import check_extension, check_processes, check_storage, check_transfers


class LabTests(unittest.TestCase):
    def test_signed_sample_always_uses_a_regular_install(self):
        with TemporaryDirectory() as temp:
            path = Path(temp) / "sample.apk"
            path.write_bytes(b"fixture")
            path.with_suffix(".apk.idsig").touch()
            digest = hashlib.sha256(path.read_bytes()).hexdigest()
            pad = Mock(spec=Tablet, package=REVIEW, serial="isolated",
                       receipt=Path(temp) / "install.json")
            pad.shell.return_value = ""
            pad.adb.return_value = "Success"
            pad.verify.return_value = digest
            manifest = f"package: name='{REVIEW}'".encode()
            with patch("tablet.subprocess.check_output", return_value=manifest):
                self.assertEqual(digest, Tablet.install(pad, path, digest, Path("aapt2")))
            args = pad.adb.call_args.args
            self.assertIn("--no-incremental", args)
            self.assertNotIn("-r", args)

    def test_dock_must_not_resize_blink_on_release(self):
        from verify_dock import DOCK_WEB_HEIGHT, assert_gesture
        scroll = [0, 445, 48, 497]
        assert_gesture([DOCK_WEB_HEIGHT] * 4, scroll, DOCK_WEB_HEIGHT)
        assert_gesture([880] * 4, scroll, 880)
        with self.assertRaises(AssertionError):
            assert_gesture([DOCK_WEB_HEIGHT, 832, DOCK_WEB_HEIGHT, 832], scroll, DOCK_WEB_HEIGHT)
        with self.assertRaises(AssertionError):
            assert_gesture([DOCK_WEB_HEIGHT] * 4, [0] * 4, DOCK_WEB_HEIGHT)

    def test_menu_strokes_require_three_lines_on_light_or_dark_glass(self):
        from PIL import Image
        from verify_dock import menu_visible
        for glass, ink in ((159, 0), (42, 242)):
            frame = Image.new("L", (408, 880), glass)
            self.assertFalse(menu_visible(frame))
            for y in (832, 838):
                frame.paste(ink, (365, y - 1, 383, y + 1))
            self.assertFalse(menu_visible(frame))
            frame.paste(ink, (365, 843, 383, 845))
            self.assertTrue(menu_visible(frame))

    def test_library_checks_visible_controls_and_neutral_glass(self):
        from PIL import Image
        from verify_library import verify
        frame = Image.new("RGB", (1200, 2608), "white")
        for x in (90, 300, 540, 820):
            frame.paste("black", (x, 225, x + 20, 255))
        verify(frame, "collapsed")
        frame.paste("white", (90, 225, 110, 255))
        with self.assertRaisesRegex(AssertionError, "folder"):
            verify(frame, "collapsed")
        with self.assertRaisesRegex(AssertionError, "softened text"):
            verify(frame, "dock")
        frame.paste("gray", (288, 2385, 304, 2417))
        verify(frame, "dock")
        frame.paste("red", (226, 2420, 230, 2430))
        with self.assertRaisesRegex(AssertionError, "rim"):
            verify(frame, "dock")

    def test_shadow_must_reach_past_both_the_control_and_its_parent(self):
        from verify_toolbar_shadow import check_profile
        self.assertEqual(check_profile([241, 242, 242, 244, 246, 247, 247, 247]), (5, 2))
        for clipped in ([247] * 8, [234, 235, 236, 238, 247, 247, 247]):
            with self.assertRaises(AssertionError):
                check_profile(clipped)

    def test_window_edge_geometry_rejects_stale_inset_and_solid_header(self):
        from verify_window_edge import verify
        image = Mock(size=(2240, 1400))
        image.convert.return_value = image
        top = 105
        def pixel(point):
            x, y = point
            if (x == 15 and top <= y < top + 81) or (x == 2210 and y > 1320):
                return (207, 53, 105)
            if y < top and solid:
                return (255, 255, 255)
            return (30, 115, 141) if x < 1000 else (178, 191, 157)
        image.getpixel.side_effect = pixel
        solid = True
        verify(image, "off")
        with self.assertRaises(AssertionError):
            verify(image, "on")
        solid = False
        verify(image, "on")
        with self.assertRaises(AssertionError):
            verify(image, "on", clicked=True)
        top = 210
        with self.assertRaises(AssertionError):
            verify(image, "on")

    def test_new_window_fixture_requires_the_original_method_and_body(self):
        with serve(18765) as (site, port):
            conn = HTTPConnection("127.0.0.1", port, timeout=3)
            try:
                conn.request("GET", "/lab/links")
                body = conn.getresponse().read()
                for needle in (b'target="_blank"', b'noopener noreferrer', b'window.open', b'method=post'):
                    self.assertIn(needle, body)
                for method, data, status in (("GET", None, 400), ("POST", b"proof=two", 400),
                                             ("POST", b"proof=one", 200)):
                    conn.request(method, "/lab/land?kind=form", body=data)
                    result = conn.getresponse()
                    self.assertEqual(result.status, status)
                    result.read()
                self.assertEqual(site.snapshot()[-1]["kind"], "form")
                conn.request("GET", "/lab/redirect")
                result = conn.getresponse()
                self.assertEqual(result.status, 302)
                self.assertEqual(result.getheader("Location"), f"http://localhost:{port}/lab/land?kind=cross")
                result.read()
            finally:
                conn.close()

    def test_web_app_and_control_fixtures(self):
        with serve(18765) as (_, port):
            conn = HTTPConnection("127.0.0.1", port, timeout=3)
            try:
                for route, expected in {
                    "apps": (f"http://localhost:{port}/lab/only", "rainiumcheck://", "intent://",
                             "browser_fallback_url", 'target="_blank"', "setTimeout"),
                    "only": ("Stayed on the web",),
                    "toolbar": ("#f7f8fa", "/lab/toolbar-dark"),
                    "toolbar-dark": ("#23313c",),
                    "theme-edge": ("position:fixed", "data-darkreader-mode", "prefers-color-scheme",
                                   "barPulse", "toggleBar", "setInterval"),
                    "canvas-edge": ("height:100vh", "height:200vh", "overflow:hidden", "will-change:transform",
                                    "classList.remove('lit')", "classList.add('lit')"),
                    "window-edge": ("linear-gradient", "position:sticky", "id=first", "id=last", "innerHeight"),
                    "inputs": ("<optgroup", "disabled", "multiple", "type=date", "type=time",
                               "type=color", "method=post", "requestDevice", "prompt("),
                }.items():
                    conn.request("GET", "/lab/" + route)
                    response = conn.getresponse()
                    self.assertEqual(response.status, 200)
                    body = response.read().decode()
                    for value in expected:
                        self.assertIn(value, body)
                    self.assertNotIn(":PORT", body)
                conn.request("GET", "/lab/login")
                response = conn.getresponse()
                self.assertEqual(response.status, 401)
                self.assertEqual(response.getheader("WWW-Authenticate"), 'Basic realm="Rainium lab"')
                response.read()
            finally:
                conn.close()

    def test_file_review_uses_inert_payload_and_distinct_dispositions(self):
        with serve(18765) as (site, port):
            conn = HTTPConnection("127.0.0.1", port, timeout=3)
            try:
                for kind in ("apk", "txt", "dex", "jar", "sh", "dng"):
                    conn.request("GET", "/lab/sample." + kind)
                    response = conn.getresponse()
                    self.assertEqual(response.status, 200)
                    self.assertIn(f"rainium-hold-{site.token[:8]}.{kind}",
                                  response.getheader("Content-Disposition"))
                    self.assertEqual(response.read(), FILE)
                    self.assertFalse(FILE.startswith(b"PK"))
            finally:
                conn.close()

    def test_component_media_runs_in_an_author_shadow_root(self):
        with serve(18765, clip=b"test clip") as (_, port):
            conn = HTTPConnection("127.0.0.1", port, timeout=3)
            try:
                for mode in ("open", "closed"):
                    conn.request("GET", "/lab/media?component=" + mode)
                    response = conn.getresponse()
                    self.assertEqual(response.status, 200)
                    html = response.read()
                    self.assertIn(b"host.attachShadow({mode:component}).append(v)", html)
                    self.assertIn(b"typeof globalThis.__rainiumShadowVideos!=='undefined'", html)
                    self.assertIn(b"requestVideoFrameCallback", html)
            finally:
                conn.close()

    def test_avc_range_and_render_evidence(self):
        with serve(18765, clip=b"test clip") as (site, port):
            conn = HTTPConnection("127.0.0.1", port, timeout=3)
            try:
                conn.request("GET", "/lab/avc.mp4", headers={"Range": "bytes=5-"})
                response = conn.getresponse()
                self.assertEqual(response.status, 206)
                self.assertEqual(response.getheader("Content-Range"), "bytes 5-8/9")
                self.assertEqual(response.read(), b"clip")
                conn.request("GET", "/lab/avc.mp4", headers={"Range": "bytes=120-"})
                self.assertEqual(conn.getresponse().status, 416)
                for body, status in ((b"frame 45 480 270 1833", 204), (b"untrusted text", 400)):
                    conn.request("POST", "/lab/playback", body)
                    self.assertEqual(conn.getresponse().status, status)
                self.assertEqual(site.snapshot()[-2]["playback"], "frame 45 480 270 1833")
                self.assertNotIn("untrusted", repr(site.snapshot()))
            finally:
                conn.close()

    def test_reject_unknown_chromium_revision(self):
        with self.assertRaises(ValueError):
            patch_activity("unexpected version")
        for patch in (patch_manifest, patch_rules):
            with self.assertRaises(ValueError):
                patch("unexpected version")

    def test_reject_replayed_post(self):
        events = [dict(path="/lab/protected", method="GET", status=200, size=len(FILE)),
                  dict(path="/lab/post", method="POST", status=200, size=len(FILE))]
        files = {m: dict(method=m, sha256=DIGEST, bytes=len(FILE)) for m in ("GET", "POST")}
        blob = b"Rainium local blob\n"
        files["blob"] = dict(method="BLOB", sha256=hashlib.sha256(blob).hexdigest(), bytes=len(blob))
        check_transfers(events, files)
        with self.assertRaisesRegex(ValueError, "exactly one"):
            check_transfers(events + [events[1]], files)

    def test_reject_shared_profile_or_renderer(self):
        rows = [dict(path="/lab/ready", document="/lab/" + page, status=204, before=value)
                for page, value in (("index", "empty"), ("next", "normal"), ("next", "private"),
                                    ("index", "normal"), ("index", "normal"))]
        with self.assertRaises(ValueError):
            check_storage(rows)
        procs = [dict(type=role, id=i) for i, role in enumerate(("browser", "GPU", "renderer"), 1)]
        with self.assertRaisesRegex(ValueError, "renderer isolation"):
            check_processes(procs, "u0_a1 1 0 S 123 pkg\nu0_a1 2 0 S 122 pkg:gpu\n"
                            "u0_a1 3 0 S 111 pkg:sandboxed_process0", "pkg")

    def test_extension_proof_requires_worker_restart_and_network_control(self):
        names = ("first", "normal-again", "restarted", "awakened", "enabled")
        results = {name: dict(visits=i, worker=name, dnr="TypeError")
                   for i, name in enumerate(names, 1)}
        for name in ("disabled", "removed", "private"):
            results[name] = dict(visits=None, worker=None, dnr=200)
        events = [dict(path="/lab/dnr-test", status=200)] * 4
        check_extension(results, events, {"workers": 0})
        with self.assertRaisesRegex(ValueError, "worker suspension"):
            check_extension(results, events, {"workers": 1})
        with self.assertRaisesRegex(ValueError, "network rule"):
            check_extension(results, events[:-1], {"workers": 0})
        results["awakened"]["worker"] = results["restarted"]["worker"]
        with self.assertRaisesRegex(ValueError, "worker restarted"):
            check_extension(results, events, {"workers": 0})

    def test_only_local_fixture_served(self):
        with serve(18765) as (site, port):
            conn = HTTPConnection("127.0.0.1", port, timeout=5)
            self.addCleanup(conn.close)

            def get(path, status, *, data=None, headers=None):
                conn.request("GET" if data is None else "POST", path, data, headers or {})
                response = conn.getresponse()
                body = response.read()
                self.assertEqual(status, response.status)
                return response, body

            get("/lab/index", 400, headers={"Host": "example.invalid"})
            get("/.git/config", 404)
            self.assertIn(b"/lab/rainium-tile.svg", get("/lab/picture", 200)[1])
            tile, payload = get("/lab/rainium-tile.svg", 200)
            self.assertEqual(tile.getheader("Content-Type"), "image/svg+xml")
            self.assertIn(b"<svg ", payload)
            _, selection = get("/lab/selection", 200)
            self.assertIn(b"selectionchange", selection)
            self.assertIn(b"Rainium browser selection", selection)
            self.assertNotIn(b"fetch(", selection)
            get("/lab/protected", 403)
            page, _ = get("/lab/index", 200)
            cookie = {"Cookie": page.getheader("Set-Cookie").split(";")[0]}
            self.assertIn(b"topTap", get("/lab/edges?top=fixed", 200)[1])
            get("/lab/post", 405, headers=cookie)
            get("/lab/post", 400, data="wrong", headers=cookie)
            get("/lab/post", 403, data="proof=one")
            get("/lab/ready", 204, data="/lab/index")
            for path, data in [("/lab/protected", None), ("/lab/post", "proof=one")]:
                response, body = get(path, 200, data=data, headers=cookie)
                self.assertEqual(DIGEST, hashlib.sha256(body).hexdigest())
                self.assertIn("attachment", response.getheader("Content-Disposition"))
            successful = [event for event in site.snapshot() if event["status"] == 200]
            self.assertEqual(1, sum(event["method"] == "POST" for event in successful))
            self.assertNotIn(site.token, repr(site.snapshot()))


if __name__ == "__main__":
    unittest.main()
