"""Check top-edge colors on a disposable 1180 x 820 mdpi review display."""
import argparse
import json
from pathlib import Path
import time

from PIL import Image

from serve_tablet import mapped
from tablet import ORIGIN, REVIEW, Tablet
from verify_window import owner


PAPER = "f5f4ef"
BAR = "a63e36"
EXPECTED = {
    "gradient": ("253d53", "245c51", "253d53"),
    "sticky": (PAPER, BAR, PAPER),
    "flow": (PAPER, PAPER, PAPER),
    "fixed": (BAR, BAR, BAR),
}


def verify(device, run):
    if device.package != REVIEW:
        raise ValueError("Requires the disposable review package")
    result = {"sha256": device.verify()}
    device.display_id()
    with mapped(device):
        for mode, expected in EXPECTED.items():
            device.start(f"{ORIGIN}/lab/edges?top={mode}&bottom=none")
            time.sleep(1.6)
            instance = owner(device)
            samples = []
            for name, gesture in (("initial", None), ("scrolled", (580, 190, 420)), ("returned", (130, 720, 160))):
                if gesture:
                    start, end, duration = gesture
                    device.input("swipe", 490, start, 490, end, duration)
                time.sleep(.75)
                if owner(device) != instance:
                    raise RuntimeError("Activity was replaced")
                with Image.open(device.shot(f"edges-{run}-{mode}-{name}")) as frame:
                    if frame.size != (1180, 820):
                        raise RuntimeError("Expected the 1180 x 820 mdpi test display")
                    samples.append(bytes(frame.getpixel((124, 10))[:3]).hex())
            if any(abs(a - b) > 2 for actual, target in zip(samples, expected)
                   for a, b in zip(bytes.fromhex(actual), bytes.fromhex(target))):
                raise AssertionError(f"{mode}: expected {expected}, observed {samples}")
            result[mode] = samples
    return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--folder", type=Path, required=True)
    parser.add_argument("--run", type=int, required=True)
    args = parser.parse_args()
    print(json.dumps(verify(Tablet(args.serial, REVIEW, args.folder), args.run)))
