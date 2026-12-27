"""Reproduce the two controlled cold launches. Intended only for fresh 3.3 test packages."""
from __future__ import annotations

import hashlib
import shlex
import time

from tablet import ORIGIN, Tablet

LAUNCH_OPTIONS = (
    "chrome --disable-fre --disable-background-networking --disable-component-update "
    "--disable-sync --no-default-browser-check --metrics-recording-only "
    "--disable-search-engine-choice-screen"
)


def cold_launch(device: Tablet, name: str):
    """Cold-start the verified sample with upstream test options, then restore ADB state."""
    if name not in ("normal-start", "normal-restart"):
        raise ValueError("Invalid launch name")
    log = device.folder / f"{name}.txt"
    if log.exists():
        raise FileExistsError(log)
    device.display_id()
    device.verify()
    target = "/data/local/tmp/chrome-command-line"
    digest = hashlib.sha256((LAUNCH_OPTIONS + "\n").encode()).hexdigest()

    def free():
        return device.adb("shell", f"if [ -e {target} ] || [ -L {target} ]; then echo busy; else echo free; fi") == "free"

    def debug_app():
        return device.shell("settings", "get", "global", "debug_app")

    def untouched():
        return (debug_app() == "null" and free()
                and device.shell("settings", "get", "global", "wait_for_debugger") == "0")

    if not untouched():
        raise RuntimeError("ADB debugging settings or command-line file already in use")
    device.stop()
    try:
        device.shell("am", "set-debug-app", "--persistent", device.package)
        if debug_app() != device.package:
            raise RuntimeError("The sample is not the selected debug app")
        device.adb("shell", f"set -C; echo {shlex.quote(LAUNCH_OPTIONS)} >{target} && chmod 644 {target}")
        if device.shell("cat", target) != LAUNCH_OPTIONS:
            raise RuntimeError("Unexpected launch options")
        launch = device.start(ORIGIN + "/lab/index?seed=normal")
        with log.open("x", encoding="utf-8") as file:
            file.write(launch)
        time.sleep(2)
        return launch
    finally:
        try:
            check = device.adb("shell", f"if [ -f {target} ]; then sha256sum {target}; fi")
            if check and check.split()[0] == digest:
                device.shell("rm", target)
        finally:
            if debug_app() == device.package:
                device.shell("am", "clear-debug-app")
            if not untouched():
                raise RuntimeError("ADB state changed during the launch. Inspect the conflicting setting.")
