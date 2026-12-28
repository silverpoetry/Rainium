"""Check a light MIUIX Privacy & data screen scrolled to its end.

Use a 1200 x 2400 content area at 492 dpi with default text scaling and the
Chinese UI. A full phone screenshot may include the status bar above this area.
"""
import argparse
from pathlib import Path

from PIL import Image, ImageStat


def verify(path: Path, top: int = 0):
    with Image.open(path) as frame:
        if frame.width != 1200 or top < 0 or frame.height < top + 2400:
            raise ValueError("Expected 1200 x 2400 content below the top inset")
        header = frame.crop((0, top, 1200, top + 286)).convert("RGB")

    # The outgoing section label sits to the right of the circular Back button.
    # Compare against empty paper at the same height, away from title/controls.
    label = ImageStat.Stat(header.crop((208, 24, 301, 89))).mean
    paper = ImageStat.Stat(header.crop((850, 24, 943, 89))).mean
    delta = max(abs(a - b) for a, b in zip(label, paper))
    gray = header.convert("L")
    title = gray.crop((455, 50, 745, 110))
    if min(paper) < 225 or ImageStat.Stat(title).mean[0] > 193:
        raise ValueError("Expected the collapsed light Privacy & data header")

    # At the fade's lower edge the first row should go from pale to solid
    # ink. A constant opaque cover or a hard clip fails one of these checks.
    upper = gray.crop((88, 188, 292, 201)).getextrema()[0]
    lower = gray.crop((88, 220, 292, 234)).getextrema()[0]
    if delta > 12 or not 38 <= upper <= 224 or lower > 55 or upper - lower < 32:
        raise AssertionError(f"Header color gap {delta:.1f}, first-row ink {upper} -> {lower}")
    return {"color_gap": round(delta, 1), "upper_ink": upper, "lower_ink": lower}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("screenshot", type=Path)
    parser.add_argument("--top", type=int, default=0, help="Status bar height in pixels")
    args = parser.parse_args()
    print(verify(args.screenshot, args.top))
