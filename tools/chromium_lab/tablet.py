"""ADB controls scoped to newly installed, digest-checked Chromium lab packages."""

from __future__ import annotations

import hashlib
import json
import os
import re
import secrets
import shlex
import subprocess
from pathlib import Path

BASE = "org.chromium.chrome"
LAB = "silverpoetry.rainium.chromium.lab"
SOURCE = "silverpoetry.rainium.source"
REVIEW = "silverpoetry.rainium.review"
PUBLIC = "silverpoetry.rainium.browser"
PORT = 18765
ORIGIN = f"http://127.0.0.1:{PORT}"


class Tablet:
    def __init__(self, serial: str, package: str, folder: Path):
        if package not in {BASE, LAB, SOURCE, REVIEW, PUBLIC}:
            raise ValueError("Unexpected package")
        self.serial = serial
        self.package = package
        self.folder = folder
        self.folder.mkdir(parents=True, exist_ok=True)
        self.receipt = folder / "install.json"
        self.display = folder / "display.json"
        # Authorize an exact test target outside the repository. Never pick the first device.
        model = os.environ.get("RAINIUM_REVIEW_MODEL", "")
        if (os.environ.get("RAINIUM_REVIEW_SERIAL") != serial
                or not re.fullmatch(r"[a-zA-Z0-9._-]{1,60}", model)
                or self.shell("getprop", "ro.product.device") != model
                or self.shell("am", "get-current-user") != "0"):
            raise RuntimeError("Set RAINIUM_REVIEW_SERIAL and RAINIUM_REVIEW_MODEL for the test device (owner user)")

    def adb(self, *args, timeout=30):
        result = subprocess.run(
            ["adb", "-s", self.serial, *map(str, args)], capture_output=True, timeout=timeout, check=True
        )
        return result.stdout.decode("utf-8", "replace").strip()

    def shell(self, *args, timeout=30):
        return self.adb("shell", shlex.join(list(map(str, args))), timeout=timeout)

    def verify(self):
        record = json.loads(self.receipt.read_text("utf-8"))
        if record["package"] != self.package or record["serial"] != self.serial:
            raise RuntimeError("Installation receipt belongs to a different device or package")
        paths = self.shell("pm", "path", "--user", "0", self.package).splitlines()
        if len(paths) != 1 or not paths[0].endswith("/base.apk") or not paths[0].startswith("package:/data/app/"):
            raise RuntimeError("Not a single test base APK")
        remote = self.shell("sha256sum", paths[0][len("package:"):]).split()[0]
        if remote != record["sha256"]:
            raise RuntimeError("Installed APK has changed")
        return remote

    def install(self, apk: Path, expected_digest: str, aapt: Path):
        with apk.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        if digest != expected_digest:
            raise RuntimeError("Transfer digest mismatch")
        badging = subprocess.check_output([aapt, "dump", "badging", apk], timeout=30)
        name = re.search(rb"^package: name='([^']+)'", badging)
        if not name or name[1].decode() != self.package:
            raise RuntimeError("Wrong manifest package")
        installed = self.shell("pm", "list", "packages", "-u", self.package).splitlines()
        if "package:" + self.package in installed or self.receipt.exists():
            raise RuntimeError("Existing installation or receipt. Refusing to replace anything.")
        # A neighbouring v4 .idsig can silently select IncFS. Keep launch
        # comparisons on the ordinary install path, with ART install-time dexopt.
        result = self.adb("install", "--no-incremental", "--no-streaming",
                          "--user", "0", "-t", apk, timeout=210)
        if "Success" not in result.splitlines():
            raise RuntimeError(result[:200])
        with self.receipt.open("x", encoding="utf-8") as file:
            json.dump(dict(serial=self.serial, package=self.package, sha256=digest), file)
        return self.verify()

    def create_display(self):
        self.verify()
        if self.display.exists():
            raise RuntimeError("A display record already exists")
        name = "Rainium-" + secrets.token_hex(5)
        device = int(self.shell("cmd", "virtualdevice", "create-device", name))
        if device <= 0:
            raise RuntimeError("No isolated device")
        try:
            display = int(self.shell("cmd", "virtualdevice", "create-display", device))
            if display <= 0:
                raise RuntimeError("Unexpected display id")
            record = dict(device=device, display=display, name=name)
            self._check_display(record)
            self.shell("wm", "density", "160", "-d", display)
            with self.display.open("x", encoding="utf-8") as file:
                json.dump(record, file)
            return display
        except BaseException:
            self.shell("cmd", "virtualdevice", "close-device", device)
            raise

    def _check_display(self, record):
        display, name = record["display"], record["name"]
        if display <= 0 or record["device"] <= 0 or not re.fullmatch("Rainium-[0-9a-f]{10}", name):
            raise ValueError("Invalid virtual device receipt")
        markers = self.shell("cmd", "display", "get-displays")
        if f'Display id {display}: DisplayInfo{{"{name}-display"' not in markers:
            raise RuntimeError("Test display is not present")
        return display

    def display_id(self):
        return self._check_display(json.loads(self.display.read_text("utf-8")))

    def shot(self, label):
        record = json.loads(self.display.read_text("utf-8"))
        self._check_display(record)
        sf = self.shell("dumpsys", "SurfaceFlinger", "--display-id")
        pattern = r'Display (\d+) \(Virtual display\): displayName="' + record["name"] + '-display"'
        match = re.search(pattern, sf)
        if not match or not re.fullmatch(r"[a-zA-Z0-9_-]+", label):
            raise RuntimeError("No matching isolated screenshot source")
        data = subprocess.check_output(
            ["adb", "-s", self.serial, "exec-out", "screencap", "-p", "-d", match[1]], timeout=20
        )
        if not data.startswith(b"\x89PNG\r\n\x1a\n"):
            raise RuntimeError("No PNG returned")
        path = self.folder / (label + ".png")
        path.write_bytes(data)
        return path

    def start(self, url=ORIGIN + "/lab/index"):
        if not url.startswith(ORIGIN + "/lab/"):
            raise ValueError("Only the local test site is allowed")
        return self.shell("am", "start", "-W", "--user", 0, "--display", self.display_id(),
                          "-n", self.package + "/com.google.android.apps.chrome.IntentDispatcher",
                          "-a", "android.intent.action.VIEW", "-d", url, timeout=40)

    def input(self, action, *args):
        if action not in {"tap", "swipe", "keyevent", "keycombination", "text"}:
            raise ValueError("Unsupported input action")
        self.shell("input", "-d", self.display_id(), action, *args)

    def stop(self):
        self.verify()
        self.shell("am", "force-stop", "--user", 0, self.package)

    def close_display(self):
        record = json.loads(self.display.read_text("utf-8"))
        self._check_display(record)
        self.shell("cmd", "virtualdevice", "close-device", record["device"])
        self.display.unlink()

    def remove_sample(self):
        if self.display.exists():
            raise RuntimeError("Close the test display first")
        self.verify()
        if self.adb("uninstall", "--user", "0", self.package) != "Success":
            raise RuntimeError("Unable to remove test package")
        self.receipt.rename(self.folder / "removed-install.json")
