"""Check real light-MIUIX screenshots of /lab/toolbar on a test display.

Use 1200 x 2608 at 492 dpi for phone, 2240 x 1400 at 322 dpi for tablet.
Start at rest or hold a vertical drag after 35 dp of travel (about half
opacity). Use three open tabs for the separate tablet strip check.
"""

import argparse
from pathlib import Path
from statistics import median

from PIL import Image


def check_profile(samples):
    """Samples run from just outside the white rim to bare page, in pixels."""
    paper = median(samples[-3:])
    if not 245 <= paper <= 249:
        raise ValueError(f"Expected a light, uniform test page, got {paper}")
    depth = paper - median(samples[:3])
    jump = max(abs(a - b) for a, b in zip(samples, samples[1:]))
    # A cropped group loses all the shade at its rim. Cropping its parent
    # instead leaves a dark band that ends abruptly a few pixels later.
    if depth < 2 or jump > 3:
        raise AssertionError(f"Missing or clipped shadow: depth {depth}, step {jump}")
    return depth, jump


def verify(path: Path, layout: str):
    with Image.open(path) as frame:
        expected = (1200, 2608) if layout == "phone" else (2240, 1400)
        if frame.size != expected:
            raise ValueError(f"Expected a {layout} test display of {expected}")
        pixels = frame.convert("RGB")
    # Locate each rim independently so shrinking or translating the pill
    # does not accidentally move the probe inside its white fill.
    if layout == "phone":
        centers, scan, direction = (106, 1094), range(2320, 2420), -1
    elif layout == "tablet":
        centers, scan, direction = (70, 800, 2000), range(108, 76, -1), 1
    else:
        centers, scan, direction = (1100,), range(202, 139, -1), 1

    results = {}
    for x in centers:
        def channel(y):
            return median(pixels.getpixel((column, y))[0] for column in range(x - 5, x + 6))

        edge = next((y for y in scan if channel(y) >= 250), None)
        if edge is None:
            raise ValueError(f"No toolbar rim at x={x}. Check the layout and drag position")
        results[x] = check_profile([channel(edge + direction * i) for i in range(1, 31)])
    return results


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("layout", choices=("phone", "tablet", "tabs"))
    parser.add_argument("screenshot", type=Path)
    args = parser.parse_args()
    print(verify(args.screenshot, args.layout))
