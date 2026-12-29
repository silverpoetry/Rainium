"""Check /lab/window-edge in light mode, single tab, floating tablet controls.

Use a 2240x1400, 322 dpi test display. For the physical on/off and menu
tests use a 3048x2032, 400 dpi tablet with an 86 pixel status area.

Capture a single tab before/after toggling on the same document. For --clicked,
tap both visible buttons first. Scroll a screen for the scroll cases. Use
?sticky for a pinned header and take its screenshot after the rail collapses.
"""

import argparse
from pathlib import Path

from PIL import Image


def delta(a, b):
    return max(abs(x - y) for x, y in zip(a, b))


def verify_status_bar(image, mode):
    # The physical display may have a wide color gamut. Check the positions
    # and spatial contrast instead of comparing to exact sRGB web colors.
    sample = image.getpixel
    button = sample((13, 241))
    if not (button[0] - button[1] > 100 and button[2] > button[1]):
        raise AssertionError("Expected the first unclicked button")
    start = next(y for y in range(242) if delta(sample((13, y)), button) < 6)
    if abs(start - 216) > 1:
        raise AssertionError(f"First button shifted to y={start}")
    left, right = sample((440, 25)), sample((2500, 25))
    if mode == "on":
        if right[0] - left[0] < 52 or delta(sample((440, 145)), sample((440, 325))) > 7:
            raise AssertionError("Status or rail obscures the page gradient")
    else:
        if min(left + right) < 240 or delta(sample((93, 132)), (239, 239, 239)) > 8:
            raise AssertionError("Page color leaked into a disabled status bar or back button")


def verify(image, mode, clicked=False):
    if image.size == (3048, 2032) and mode in ("on", "off") and not clicked:
        return verify_status_bar(image.convert("RGB"), mode)
    if image.size != (2240, 1400):
        raise AssertionError(f"Unexpected size {image.size}")
    image = image.convert("RGB")
    sample = image.getpixel
    button = (40, 151, 83) if clicked else (207, 53, 105)
    if delta(sample((2210, 1372)), button) > 4:
        raise AssertionError("Fixed bottom button shifted or missed its click")
    if mode in ("on", "off", "sticky"):
        # Check both sides of the actual boundary, including the first safe
        # row. A stale transform displaces the whole page by a second rail.
        y = 76 if mode == "sticky" else 105
        for row in (y + 3, y + 75):
            if delta(sample((15, row)), button) > 4:
                raise AssertionError(f"Top button missing at y={row}")
        if delta(sample((15, y - 4)), button) <= 4:
            raise AssertionError("Interactive content extends into the toolbar")
    if mode.startswith("off"):
        if min(sample((315, 6)) + sample((1955, 6))) < 239:
            raise AssertionError("Web content leaked through the disabled rail")
    elif mode == "scroll":
        for y in (4, 28, 62):
            if min(delta(sample((315, y)), c) for c in ((162, 235, 213), (82, 158, 216))) > 5:
                raise AssertionError("Missing scrolling content behind the rail")
    else:
        # Gaps either side of the address bar must follow the page gradient
        # across the top. A single copied color can never pass this test.
        left, right = (sample((x, 4)) for x in (315, 1720))
        if right[0] - left[0] < 95:
            raise AssertionError("Gradient replaced with a solid strip")
        for x in (315, 1720):
            if delta(sample((x, 4)), sample((x, 124))) > 6:
                raise AssertionError(f"Header discontinuity at x={x}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("off", "on", "off-scroll", "scroll", "sticky"))
    parser.add_argument("capture", type=Path)
    parser.add_argument("--clicked", action="store_true")
    args = parser.parse_args()
    with Image.open(args.capture) as capture:
        verify(capture, args.mode, args.clicked)
    print(args.mode, args.capture.name, "OK")
