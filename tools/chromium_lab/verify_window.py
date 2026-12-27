"""Check the real launcher, two warm external links and the visible web surface on a review display."""

import argparse
import json
from pathlib import Path
import time

from PIL import Image

from tablet import ORIGIN, REVIEW, Tablet

COMPONENT = REVIEW + "/silverpoetry.rainium.source.RainiumActivity"


def owner(device):
    display = device.display_id()
    current = False
    records = []
    windows = []
    for line in device.shell("dumpsys", "activity", "activities").splitlines():
        if line.startswith("Display #"):
            current = line.startswith(f"Display #{display} ")
        if not current:
            continue
        if REVIEW in line and "* Hist " in line and "ActivityRecord{" in line:
            records.append(line.split("ActivityRecord{", 1)[1].split()[0])
        if "mActivityComponent=" in line and REVIEW in line:
            windows.append(line.split("mActivityComponent=")[1].strip())
    if windows != [COMPONENT] or len(records) != 1:
        raise RuntimeError(f"Expected one Rainium activity, got {windows!r}")
    return records[0]


def check_screen(device, label, colors):
    # The renderer can report a completed navigation while its surface is blank.
    # Require two independent colors, including a region away from the top of the window.
    for _ in range(5):
        time.sleep(0.45)
        filename = device.shot(label)
        with Image.open(filename) as image:
            buckets = image.getcolors(maxcolors=image.width * image.height)
            coverage = [sum(count for count, value in buckets
                            if max(abs(x - y) for x, y in zip(expected, value)) <= 10)
                        for expected in colors]
            if min(coverage) > image.width * 4:
                return coverage
    raise RuntimeError(f"{label} missing visible page colors {coverage}")


def verify(device, run):
    if device.package != REVIEW:
        raise ValueError("Only the disposable review package is supported")
    digest = device.verify()
    display = device.display_id()
    device.stop()
    device.input("keyevent", "KEYCODE_WAKEUP")
    time.sleep(0.4)
    start = device.shell("am", "start", "-W", "--user", 0, "--display", display,
                         "-n", REVIEW + "/com.google.android.apps.chrome.Main",
                         "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER",
                         timeout=30)
    if "Activity: " + COMPONENT not in start or "Status: ok" not in start:
        raise RuntimeError("Unexpected launch target")
    time.sleep(1.7)
    instance = owner(device)
    home = check_screen(device, f"entry-{run}-home", [(25, 62, 81), (69, 108, 135)])
    results = []
    for label, leaf, colors in (
        ("fixed", "edges?top=fixed&bottom=fixed&fit=cover", [(166, 62, 54), (20, 90, 83)]),
        ("video", "media", [(8, 118, 103), (255, 255, 0)]),
    ):
        result = device.start(ORIGIN + "/lab/" + leaf)
        if "Status: ok" not in result:
            raise RuntimeError(f"{label} intent not accepted")
        counts = check_screen(device, f"entry-{run}-{label}", colors)
        if owner(device) != instance:
            raise RuntimeError(f"{label} replaced the original activity")
        results.append({"page": label, "pixels": counts})
    return {"package": REVIEW, "apk": digest, "owner": COMPONENT, "oneActivity": True,
            "home": home, "pages": results}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--folder", required=True, type=Path)
    parser.add_argument("--run", type=int, required=True)
    args = parser.parse_args()
    print(json.dumps(verify(Tablet(args.serial, REVIEW, args.folder), args.run)))
