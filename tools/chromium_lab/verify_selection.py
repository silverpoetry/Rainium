"""Exercise actual handles with /lab/selection on a 1200 x 940 mdpi test display.

Use a single tab, the floating tablet toolbar and web top immersion. Repeat
with immersion off. Screenshots are taken only from the registered review
display. No selection text, clipboard contents or debug port is required.
"""
import time

from PIL import Image

from tablet import ORIGIN, REVIEW
from verify_window import owner


def handles(image):
    """Measure the blue grips in the test paragraph, independent of the menu position."""
    if image.size != (1200, 940):
        raise ValueError("Expected a 1200 x 940 test display")
    columns = {}
    for y in range(285, 345):
        for x in range(320):
            r, g, b = image.getpixel((x, y))[:3]
            if r < 77 and g < 122 and b > 163:
                columns.setdefault(x, []).append(y)
    groups = []
    for x in sorted(columns):
        if not groups or groups[-1][-1] + 1 < x:
            groups.append([])
        groups[-1].append(x)
    grips = []
    for group in groups:
        rows = [y for x in group for y in columns[x]]
        if len(group) < 14 or max(rows) - min(rows) < 15:
            continue
        grips.append(((group[0] + group[-1]) // 2, (min(rows) + max(rows)) // 2))
    if len(grips) != 2:
        raise AssertionError(f"Expected two unobstructed selection handles, got {grips}")
    return grips


def verify(device):
    if device.package != REVIEW or device.display_id() <= 0:
        raise ValueError("Requires the isolated review application")
    device.verify()
    device.start(ORIGIN + "/lab/selection")
    time.sleep(2)
    activity = owner(device)

    def capture(label, color):
        if owner(device) != activity:
            raise AssertionError("Selecting text changed the active window")
        with Image.open(device.shot("selection-" + label)) as image:
            # The page sets this marker from the actual DOM selection on selectionchange.
            # It stays clear of the command bar even when the row centre moves.
            actual = image.getpixel((27, 190))[:3]
            if max(abs(x - y) for x, y in zip(actual, color)) > 12:
                raise AssertionError(f"Selection did not reach {label}: {actual}")
            return handles(image)

    device.input("swipe", 150, 296, 150, 296, 720)
    time.sleep(.65)
    left, right = capture("word", (254, 215, 91))
    device.input("swipe", *right, 247, right[1], 590)
    time.sleep(.65)
    anchor, moved = capture("end", (235, 147, 80))
    if left != anchor or moved[0] <= right[0]:
        raise AssertionError("End drag moved the wrong handle")
    device.input("swipe", *anchor, 44, anchor[1], 590)
    time.sleep(.65)
    start, end = capture("both", (153, 85, 171))
    if start[0] >= left[0] or end != moved:
        raise AssertionError("Start drag moved the wrong handle")
    return left, right, start, end
