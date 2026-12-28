"""Exercise the build sequence without a Linux mount, network or signing key."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import build_browser as browser


class BrowserBuildTests(unittest.TestCase):
    def test_variant_and_engine_settings(self):
        for variant, name in browser.PACKAGES.items():
            settings = browser.gn_args(variant)
            self.assertIn(f'chrome_public_manifest_package = "{name}"', settings)
            for flag in ('target_cpu = "arm64"', 'is_desktop_android = true',
                         'generate_about_credits = true', 'proprietary_codecs = true'):
                self.assertEqual(settings.count(flag), 1)
        self.assertNotEqual(browser.PACKAGES["public"], browser.PACKAGES["device-review"])
        sample = (browser.LAB / "apply_sample.py").read_text(encoding="utf-8")
        self.assertIn(f'REVISION = "{browser.CHROMIUM}"', sample)

    def test_index_once_then_incremental_build_with_verification(self):
        calls = []

        def execute(command, *args, **kwargs):
            calls.append(Path(command).name)

        def script(path, *args, **kwargs):
            calls.append(path.name)
            if path.name == "class_index.py":
                args[1].write_bytes(b"upstream index")
            if path.name == "apply_source.py":
                self.assertEqual(args[-1], variant)
                kwargs["stdout"].write(variant.encode())

        with TemporaryDirectory() as work, patch.object(browser, "SRC", Path(work)), \
                patch.object(browser, "run", execute), patch.object(browser, "python", script), \
                patch.object(browser.subprocess, "check_output") as output, patch("builtins.print"):
            file = Path(work) / browser.APK
            for variant in ("device-review", "public"):
                def compile_apk(jobs):
                    calls.append("compile")
                    self.assertEqual(jobs, 2)
                    file.parent.mkdir(parents=True, exist_ok=True)
                    file.write_bytes(b"fixture")

                from package_ui import release_version
                name, code = release_version()
                output.return_value = (f"package: name='{browser.PACKAGES[variant]}' "
                                       f"versionCode='{code}' versionName='{name}'")
                with patch.object(browser, "compile_apk", compile_apk):
                    browser.build(variant, 2)
                self.assertEqual(calls[-3:], ["verify_notices.py", "native_inventory.py", "apksigner"])
                self.assertEqual((file.parents[1] / ".rainium/overlay.sha256").read_text(), variant)
            self.assertEqual(calls.count("compile"), 3)
            self.assertEqual(calls.count("class_index.py"), 1)
            self.assertLess(calls.index("class_index.py"), calls.index("apply_source.py"))
            self.assertEqual(calls.count("package_ui.py"), 2)

    def test_do_not_adopt_unrelated_output(self):
        with TemporaryDirectory() as work, patch.object(browser, "SRC", Path(work)):
            args = Path(work) / browser.OUT / "args.gn"
            args.parent.mkdir(parents=True)
            args.write_text("custom")
            with self.assertRaisesRegex(SystemExit, "Refusing to adopt"):
                browser.build("public", 1)
            self.assertEqual(args.read_text(), "custom")


if __name__ == "__main__":
    unittest.main()
