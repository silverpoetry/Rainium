"""Verify the floating toolbar against real Blink geometry on a temporary display."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import time

from tablet import ORIGIN, REVIEW, Tablet
from verify_window import owner


# 408 x 880 mdpi virtual display with no gesture inset or rounded corners.
# BrowserScreen reserves a 60 dp row and at least 12 dp below the controls.
DOCK_WEB_HEIGHT = 880 - 60 - 12


def menu_visible(frame):
    """Recognize the three horizontal menu strokes in the default right button.

    Compare adjacent rows instead of assuming black ink or a particular page
    tint. A collapsed address capsule leaves this part of the page uncovered.
    """
    center = DOCK_WEB_HEIGHT + 30
    patch = frame.crop((368, center - 10, 380, center + 10)).convert("L")
    rows = [sum(patch.getpixel((x, y)) for x in range(patch.width)) / patch.width
            for y in range(patch.height)]
    return all(abs(rows[y - 3] - rows[y]) > 55 and abs(rows[y + 3] - rows[y]) > 55
               for y in (4, 10, 15))


def assert_gesture(heights, scroll, expected):
    if len(heights) != 4 or any(row != expected for row in heights):
        raise AssertionError(f"Browser viewport changed during movement: {heights}, expected {expected}")
    if not (scroll[0] < scroll[1] > scroll[2] < scroll[3]):
        raise AssertionError(f"Didn't exercise both directions: {scroll}")


def verify(device, run, floating=False, underlay=False):
    if device.package != REVIEW:
        raise ValueError("Requires the disposable review package")
    digest = device.verify()
    log = device.folder / f"{run}.jsonl"
    if not underlay:
        device.input("keyevent", "KEYCODE_WAKEUP")
    time.sleep(.3)
    result = {"sha256": digest}

    cases = [("fixed", 880), ("flow", 880)]
    if floating:
        cases.extend([("floating", 880), ("nested", 880), ("large", 820)])
    if underlay:
        if floating:
            cases.extend([("inner", 880), ("promoted", 880), ("delayed", 880)])
        # The compositor covers the whole display. DOM layout always stops at
        # the toolbar, irrespective of how much of the URL capsule is visible.
        cases = [(name, DOCK_WEB_HEIGHT) for name, _ in cases]
    for case, expected in cases:
        login = case in ("floating", "nested", "inner", "promoted", "delayed")
        footer = "none" if case == "flow" else case
        top = "flow" if case == "flow" else "fixed"
        prefix = f"dock-{run}-{case}"
        offset = len(log.read_text("utf-8").splitlines())
        device.start(f"{ORIGIN}/lab/edges?top={top}&bottom={footer}&fit=cover&measure=1")
        time.sleep(1.7)
        activity = owner(device)

        def rows():
            events = log.read_text("utf-8").splitlines()[offset:]
            return [item["geometry"] for line in events if "geometry" in (item := json.loads(line))]

        menus = []

        def capture(tag):
            if owner(device) != activity:
                raise RuntimeError("Activity was replaced")
            from PIL import Image
            with Image.open(device.shot(prefix + "-" + tag)) as frame:
                if frame.size != (408, 880):
                    raise RuntimeError("Expected the 408 x 880 mdpi test display")
                if underlay and tag in ("before", "0", "1", "2"):
                    menus.append(menu_visible(frame))
            return rows()[-1]

        bottom = DOCK_WEB_HEIGHT if underlay else 820
        login_bounds = [bottom - 62, bottom - 14]
        samples = [capture("before")]
        during = []
        if case == "delayed":
            if not any(row["event"] == "列表就绪" for row in rows()):
                raise AssertionError("Late scroll promotion did not run")
        elif login:
            for cycle in range(2 if case == "nested" else 1):
                for tag, bounds in (("hidden", None), ("shown", login_bounds)):
                    device.input("tap", 325, 29)
                    time.sleep(1.05)
                    toggle = capture(f"{tag}-{cycle}")
                    if toggle["event"] != "脚栏稳定" or toggle["inner"] != expected or toggle["bottom"] != bounds:
                        raise AssertionError("Unexpected dynamic footer geometry: " + str(toggle))
        for n, (start, end) in enumerate(((648, 272), (291, 629), (673, 294))):
            if n == 0 and case == "delayed":
                # A settled screenshot misses the collapse and rebound at scroll end.
                from PIL import Image
                with ThreadPoolExecutor(1) as pool:
                    drag = pool.submit(device.input, "swipe", 210, start, 210, end, 1800)
                    time.sleep(.65)
                    for i in range(2):
                        with Image.open(device.shot(f"{prefix}-drag-{i}")) as frame:
                            during.append(menu_visible(frame))
                        if drag.done():
                            raise AssertionError("First swipe ended before its samples")
                        time.sleep(.12)
                    drag.result()
                if not all(during):
                    raise AssertionError(f"Dock moved during first drag: {during}")
            else:
                device.input("swipe", 210, start, 210, end, 690)
            time.sleep(.58)
            samples.append(capture(str(n)))
        heights = [item["inner"] for item in samples]
        scroll = [item["y"] for item in samples]
        assert_gesture(heights, scroll, expected)
        if underlay:
            # Identical login buttons must not decide whether a swipe collapses
            # the toolbar. Changing just the scroll owner changes that result.
            full = case in ("fixed", "large", "inner", "promoted", "delayed")
            expected_menu = [True] * 4 if full else [True, False, True, False]
            if menus != expected_menu:
                raise AssertionError(f"{case}: menu visibility {menus}, expected {expected_menu}")
        taps = []
        if case != "flow":
            bounds = login_bounds if login else [bottom - (60 if case == "fixed" else 240), bottom]
            if any(item["bottom"] != bounds for item in samples):
                raise AssertionError(f"{case}: unexpected footer bounds {[item['bottom'] for item in samples]}")
            if not login:
                taps.append((325, 29, "顶部"))
            taps.append((319, sum(bounds) // 2, "底部"))
        if case == "flow" or login:
            for _ in range(3):
                device.input("swipe", 227, 700, 227, 99, 120)
            time.sleep(1.05)
            end = capture("end")
            if login and (end["bottom"] != login_bounds or end["inner"] != expected):
                raise AssertionError(f"{case}: login moved at document end: {end}")
            first, last = end["last"]
            # With an unmodified site a floating button on the right can
            # share a row with the last action. Test its centre independently.
            limit = login_bounds[0] if login and not underlay else bottom
            if not (0 < first < last <= limit):
                raise AssertionError("Last action obstructed")
            taps.append((200, int((first + last) / 2), "文末"))
        for x, y, label in taps:
            device.input("tap", x, y)
            time.sleep(.45)
            if not any(row["event"] == label for row in rows()):
                raise AssertionError("Missing hit: " + label)
        capture("hits")
        result[case] = dict(heights=heights, scroll=scroll, hits=[t[2] for t in taps], menu=menus, first_drag=during)
    if underlay:
        offset = len(log.read_text("utf-8").splitlines())
        device.start(f"{ORIGIN}/lab/edges?measure=1&raw=1")
        time.sleep(1.7)
        activity = owner(device)
        for _ in range(3):
            device.input("swipe", 200, 580, 160, 414, 350)
            time.sleep(.28)
        time.sleep(.5)
        events = [entry["event"] for entry in rows() if entry["event"].startswith("raw-")]
        if events != ["raw-ok"] * 3 or owner(device) != activity:
            raise AssertionError(f"Raw touch stream interrupted or invalid: {events}")
        result["raw"] = len(events)
    return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--folder", type=Path, required=True)
    parser.add_argument("--run", type=int, required=True)
    parser.add_argument("--floating", action="store_true", help="Also test dynamic login, nested overflow and a large panel.")
    parser.add_argument("--underlay", action="store_true", help="Native inset layout and raw touch stream")
    args = parser.parse_args()
    print(json.dumps(verify(Tablet(args.serial, REVIEW, args.folder), args.run, args.floating, args.underlay), ensure_ascii=False))
