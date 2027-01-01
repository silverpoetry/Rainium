"""Check actual pixels in the light Chinese bookmark fixture at 1200 x 2608, 492 dpi.

Use the default font scale and the initial folder strip (folder, all, unfiled,
legacy). Capture after filtering with the title collapsed, after entering text
in search, or on first open with monochrome rows behind the liquid dock.
"""
import argparse
from pathlib import Path

from PIL import Image, ImageChops


def verify(frame: Image.Image, state: str, top: int = 0):
    if frame.width != 1200 or top < 0 or frame.height < top + 900:
        raise ValueError("Expected the portrait bookmark fixture at 492 dpi")
    if state == "dock":
        if frame.height != 2608:
            raise ValueError("Expected the 1200 x 2608 fixture without system insets")
        # Reject a blank/opaque dock, missing control or a misaligned test scene.
        low, high = frame.crop((280, 2381, 308, 2425)).convert("L").getextrema()
        if not (90 <= low < 200 and high - low > 35):
            raise AssertionError("Expected softened text through the glass")
        # Only greyscale text crosses this rim, left of the blue bookmark icon.
        r, g, b = frame.crop((200, 2260, 316, 2567)).convert("RGB").split()
        spread = ImageChops.subtract(ImageChops.lighter(r, ImageChops.lighter(g, b)),
                                     ImageChops.darker(r, ImageChops.darker(g, b)))
        if sum(spread.histogram()[21:]) > 8:
            raise AssertionError("Colour separation at the left rim of the dock")
        return

    page = frame.crop((0, top, 1200, top + 900)).convert("L")
    y = 635 if state == "search" else 240
    # Look for both ink and the face, so an empty hit target, a shadow or a
    # selected pill without its white label cannot stand in for the button.
    for name, left, right in (("folder", 80, 173), ("all", 292, 404),
                              ("unfiled", 508, 681), ("legacy", 783, 1068)):
        hist = page.crop((left, y - 30, right, y + 30)).histogram()
        if min(sum(hist[:159]), sum(hist[235:])) < 300:
            raise AssertionError(f"Missing visible category: {name}")
    if state == "search":
        for name, box in (("query", (182, 422, 503, 517)), ("result or empty state", (78, 769, 461, 850))):
            if sum(page.crop(box).histogram()[:100]) < 300:
                raise AssertionError(f"Missing {name} with the keyboard open")
    else:
        for x in (57, 1035):
            if page.crop((x, 56, x + 13, 102)).getextrema()[0] < 250:
                raise AssertionError("Expected solid white header buttons")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("state", choices=("collapsed", "search", "dock"))
    parser.add_argument("screenshot", type=Path)
    parser.add_argument("--top", type=int, default=0, help="Status bar height in pixels")
    args = parser.parse_args()
    with Image.open(args.screenshot) as frame:
        verify(frame, args.state, args.top)
    print("OK")
