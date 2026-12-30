"""Offline checks for attribution and resource delivery from Gradle into GN."""
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from notices import MATERIAL, RAW, REVIEWED, Notices, pom_url
import package_ui as ui


# Test markers only. Packaged text comes verbatim from the reviewed artifacts.
APACHE = b"Apache License\nVersion 2.0\nfixture\nEND OF TERMS AND CONDITIONS\n"
MIT = b"MIT License\nfixture\n"
LIB = "androidx.example:widget:1.0"


class NoticeTests(unittest.TestCase):
    def package(self, order):
        with TemporaryDirectory() as folder:
            root = Path(folder).resolve()
            (root / "LICENSES").mkdir()
            for name in ("LICENSE", "LICENSES/Chromium.txt"):
                (root / name).write_bytes((ui.ROOT / name).read_bytes())
            jar = root / "shell/build/code.jar"
            jar.parent.mkdir(parents=True)
            names = ("SourceWindow", "AppLinkRouter", "ProfileLibrary", "LibraryEngine", "LibraryEvents",
                     "RainiumWindowKt", "window/BrowserScreenKt", "scanner/QrScannerKt", "scanner/QrDecoder",
                     "window/LocalHomeKt", "window/BrowserActions", "chromium/SourceViewport",
                     "chromium/ScrollTracking", "chromium/VideoOutput")
            jar.write_bytes(ui.archive({ui.PREFIX + part + ".class": b"" for part in names}))
            index = root / "index.zip"
            index.write_bytes(ui.archive({"index.json": b'{"classes":{}}'}))
            report = [f"MODULE|shell|{jar}"]
            approved = {}
            for coord, name, data in order:
                path = root / name
                path.write_bytes(data)
                report.append(f"RAINIUM|{coord}|{path}")
                approved[coord] = sha256(data).hexdigest()
            log = root / "build.log"
            log.write_text("\n".join(report + ["BUILD SUCCESSFUL"]), encoding="utf-8")
            with patch.object(ui, "ROOT", root), patch.object(ui, "MODULES", {"shell"}), \
                    patch.dict(REVIEWED, approved):
                payload = ui.collect(log, index)
            self.assertNotIn(str(root).encode(), payload[RAW])
            return payload

    def test_outer_and_inner_attribution_survives_class_filtering_and_resource_generation(self):
        library = "androidx.lifecycle:lifecycle-livedata:1.0"
        inputs = [
            ("com.google.zxing:core:3.5.3", "scanner.jar", ui.archive({
                "META-INF/LICENSE.txt": APACHE, "com/google/zxing/qrcode/QRCodeReader.class": b"decoder",
            })),
            (library, "library.jar", ui.archive({
                "META-INF/LICENSE.txt": APACHE, "META-INF/NOTICE": b"original notice",
                "example/LicenseHelper.class": b"not notice text",
            })),
            (MATERIAL, "other.aar", ui.archive({
                "META-INF/LICENSE-MaterialKolor": MIT,
                "classes.jar": ui.archive({
                    "META-INF/vendor/LICENSE": APACHE, "META-INF/NOTICE.txt": b"nested notice",
                    "metadata.config": b"not notice text",
                }),
            })),
        ]
        with self.assertRaisesRegex(ValueError, "Missing scanner decoder"):
            self.package(inputs[1:])
        payload = self.package(inputs)
        text = payload[RAW]
        self.assertEqual(self.package(reversed(inputs))[RAW], text)
        self.assertEqual(text.count(APACHE), 1)
        self.assertIn(MIT, text)
        self.assertIn(b"nested notice", text)
        self.assertIn(b"original notice", text)
        self.assertIn(b"classes.jar/META-INF/vendor/LICENSE", text)
        self.assertNotIn(b"not notice text", text)
        for coord in [library, MATERIAL]:
            self.assertIn(coord.encode(), text)
            self.assertIn(pom_url(coord).encode(), text)
        aliases = ui.resources(payload)
        self.assertIn(RAW.encode(), ui.gn_targets(payload, aliases))
        self.assertIn(b"notices = R.raw.rainium_ui_notices;",
                      payload["ids/silverpoetry/rainium/resources/Icons.java"])

    def test_changed_or_unknown_binary_requires_review(self):
        data = b"fixture"
        with patch.dict(REVIEWED, {LIB: sha256(data).hexdigest()}):
            notices = Notices()
            with self.assertRaisesRegex(ValueError, "Unreviewed"):
                notices.add(LIB, b"changed")
            with self.assertRaisesRegex(ValueError, "Unreviewed"):
                notices.add("other:widget:1.0", data)
            notices.add(LIB, data)
            with self.assertRaisesRegex(ValueError, "Duplicate"):
                notices.add(LIB, data)

    def test_missing_or_unreadable_license_is_not_silently_removed(self):
        for name, content, message in (
            ("LICENSE", APACHE, "Missing MaterialKolor"),
            ("LICENSE", MIT, "Missing Apache"),
            ("../NOTICE", MIT, "Non-relative"),
            ("COPYING", b"\0", "Invalid license"),
        ):
            with self.subTest(name=name), self.assertRaisesRegex(ValueError, message):
                self.package([(MATERIAL, "other.jar", ui.archive({name: content}))])

    def test_repository_url_matches_the_published_module(self):
        self.assertEqual(pom_url("androidx.compose.material:material-icons-core-android:1.7.8"),
                         "https://dl.google.com/dl/android/maven2/androidx/compose/material/"
                         "material-icons-core-android/1.7.8/material-icons-core-android-1.7.8.pom")
        self.assertTrue(pom_url(MATERIAL).startswith("https://repo.maven.apache.org/maven2/"))


if __name__ == "__main__":
    unittest.main()
