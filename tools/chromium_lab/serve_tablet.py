"""Short-lived, loopback-only device fixture. The stop marker shuts down its ADB mapping."""
from __future__ import annotations

import argparse
from contextlib import contextmanager
import json
from pathlib import Path
import time

from lab_site import serve, DIGEST
from tablet import BASE, LAB, SOURCE, REVIEW, PORT, Tablet


@contextmanager
def mapped(tablet):
    source = f"tcp:{PORT}"
    clip = None
    if tablet.package == REVIEW:
        import subprocess
        import tempfile
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder) / "avc.mp4"
            subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i", "testsrc2=s=480x270:r=24",
                            "-f", "lavfi", "-i", "sine=frequency=523:sample_rate=48000",
                            "-af", "volume=-35dB", "-c:a", "aac", "-b:a", "64k",
                            "-t", "24", "-c:v", "libx264", "-profile:v", "main", "-pix_fmt", "yuv420p",
                            "-movflags", "+faststart", str(target)], check=True, timeout=30)
            clip = target.read_bytes()
    with serve(PORT, clip=clip) as (site, port):
        target = f"tcp:{port}"
        tablet.adb("reverse", "--no-rebind", source, target)
        try:
            yield site
        finally:
            lines = tablet.adb("reverse", "--list").splitlines()
            if any(row.split()[-2:] == [source, target] for row in lines):
                tablet.adb("reverse", "--remove", source)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--app", choices=(BASE, LAB, SOURCE, REVIEW), required=True)
    parser.add_argument("--folder", type=Path, required=True)
    parser.add_argument("--session", required=True, type=int)
    args = parser.parse_args()
    tablet = Tablet(args.serial, args.app, args.folder)
    tablet.verify()
    tablet.display_id()
    stop = args.folder / f"{args.session}.stop"
    if stop.exists():
        raise FileExistsError(stop)
    path = args.folder / f"{args.session}.jsonl"
    with path.open("x", encoding="utf-8") as file, mapped(tablet) as site:
        print("Fixture ready. Expected attachment", DIGEST, flush=True)
        index = 0
        start = time.monotonic()
        while True:
            events = site.snapshot()
            for item in events[index:]:
                item["observed_ms"] = round((time.monotonic() - start) * 1000)
                print(json.dumps(item, ensure_ascii=False), file=file, flush=True)
            index = len(events)
            if stop.exists() or time.monotonic() - start > 2400:
                break
            time.sleep(.15)


if __name__ == "__main__":
    main()
