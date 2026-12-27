"""Verify isolated tablet evidence locally. No device or network access."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re

from lab_site import DIGEST, FILE
from tablet import BASE, LAB


def require(condition, label):
    if not condition:
        raise ValueError(f"Unverified: {label}")


def check_transfers(events, files):
    blob = b"Rainium local blob\n"
    expected = {"GET": (DIGEST, len(FILE)), "POST": (DIGEST, len(FILE)),
                "BLOB": (hashlib.sha256(blob).hexdigest(), len(blob))}
    for method, path in (("GET", "/lab/protected"), ("POST", "/lab/post")):
        rows = [e for e in events if e["path"] == path]
        require(len(rows) == 1, f"exactly one request to {path}")
        row = rows[0]
        require((row["method"], row["status"], row["size"]) == (method, 200, len(FILE)), path)
    observed = {v["method"]: (v["sha256"], v["bytes"]) for v in files.values()}
    require(len(files) == len(expected) and observed == expected, "on-device transfer digests")


def check_storage(events):
    readings = [(e["document"], e["before"]) for e in events
                if e["path"] == "/lab/ready" and e["status"] == 204]
    # The lab may also navigate between these pages using its own controls.
    require(readings and readings[0] == ("/lab/index", "empty"), "fresh ordinary profile")
    first = readings.index(("/lab/next", "empty"))
    require(readings[first + 1:first + 3] == [("/lab/next", "private"), ("/lab/index", "normal")],
            "private reload and return to normal")
    require(readings.count(("/lab/index", "normal")) >= 2, "second normal observation")
    require(all(v != "blocked" for _, v in readings), "storage available")
    return len(readings)


def check_edges(events):
    samples = [e["geometry"] for e in events if e["path"] == "/lab/metrics" and e["status"] == 204]
    require(samples, "viewport samples")
    start = next(g for g in samples if g["event"] == "顶部" and g["y"] == 0)
    small, large = start["svh"], start["lvh"]
    require(0 < small < large and start["dvh"] == small, "expanded controls")
    for height in (small, large):
        for action in ("顶部", "底部"):
            require(any(g["event"] == action and g["dvh"] == height and g["top"][0] == 0
                        and g["bottom"][1] == height and abs(g["visual"]["height"] - height) < 1
                        for g in samples), f"{action} at dvh={height}")
    end = next(g for g in samples if g["event"] == "文末")
    require(end["top"][1] <= end["last"][0] < end["last"][1] <= end["bottom"][0], "last action")
    require(any(g["dvh"] == small and g["y"] < end["y"] for g in samples[samples.index(end)+1:]),
            "reverse gesture")
    layouts = sorted({g["layout"] for g in samples})
    require(layouts == [start["layout"]], "stable layout at rest")
    return dict(small=small, large=large, layout=layouts[0])


def check_processes(rows, android, package):
    require({"browser", "renderer", "GPU"} <= {r["type"] for r in rows}, "process roles")
    processes = {}
    for line in android.splitlines():
        columns = line.split()
        if len(columns) == 6 and columns[1].isdigit():
            processes[int(columns[1])] = (columns[0], columns[5])
    matched = set()
    for row in rows:
        role, pid = row["type"], row["id"]
        if role not in ("browser", "renderer", "GPU"):
            continue
        uid, name = processes.get(pid, ("", ""))
        if role == "browser":
            require(name == package, "browser PID")
        elif role == "renderer":
            require(name.startswith(package + ":sandboxed_process") and uid.startswith("u0_i"),
                    "renderer isolation")
        else:
            require(name.startswith(package + ":"), "GPU child PID")
        matched.add(pid)
    require(len(matched) >= 3, "distinct PIDs")
    return matched


def check_extension(results, events, idle):
    expected_blocked = ("first", "normal-again", "restarted", "awakened", "enabled")
    expected_allowed = ("private", "disabled", "removed")
    for action in expected_blocked:
        row = results[action]
        require(row["dnr"] == "TypeError" and row["worker"] and int(row["visits"]) > 0, action)
    for action in expected_allowed:
        row = results[action]
        require(row["dnr"] == 200 and not row["worker"] and not row["visits"], action)
    counts = [int(results[k]["visits"]) for k in expected_blocked]
    require(all(b > a for a, b in zip(counts, counts[1:])), "extension storage")
    require(idle["workers"] == 0, "observed worker suspension")
    require(len({results[k]["worker"] for k in ("first", "restarted", "awakened")}) == 3,
            "worker restarted after process exit and idle")
    observed = [e["status"] for e in events if e["path"] == "/lab/dnr-test"]
    # One control request before installation, plus the three allowed cases.
    require(observed == [200] * (1 + len(expected_allowed)), "network rule counterexample")
    return dict(blocked=list(expected_blocked), allowed=list(expected_allowed), visits=counts)


def verify(root, mode, session):
    folder = root / "device" / mode
    bundle = root / "artifacts" / mode
    package = BASE if mode == "base" else LAB

    def load(filename):
        return json.loads((folder / filename).read_text(encoding="utf-8"))

    digest = (bundle / "apk.sha256").read_text().split()[0]
    with (bundle / "ChromePublic.apk").open("rb") as stream:
        require(hashlib.file_digest(stream, "sha256").hexdigest() == digest, "APK transfer")
    first, second = load("running.json"), load("restarted.json")
    for row in (first, second):
        require((row["package"], row["sha256"]) == (package, digest), "package and installed APK")
    gpu = load("gpu.json")
    before = check_processes(gpu["processes"], first["procs"], package)
    after = check_processes(load("gpu-restored.json")["processInfo"], second["procs"], package)
    require(before.isdisjoint(after), "fresh process tree")
    require(gpu["features"]["gpu_compositing"] == "enabled", "GPU compositing")
    # Report the full functional comparison even when an independent gate fails.
    # A true CDP value alone does not establish a particular kernel policy.
    blockers = []
    if gpu["gpu"]["sandboxed"] is not True:
        blockers.append("GPU sandbox not confirmed")
    require(not any(re.search("CRASH|ANR", r) for r in load("exit-reasons.json")), "exit history")
    starts = []
    for name in ("normal-start.txt", "normal-restart.txt"):
        launch = (folder / name).read_text()
        require("Status: ok" in launch and "LaunchState: COLD" in launch and
                f"Activity: {package}/" in launch and "ChromeTabbedActivity" in launch, "cold launch")
        starts.append(int(re.search(r"TotalTime: (\d+)", launch)[1]))
    events = [json.loads(line) for line in (folder / f"{session}.jsonl").read_text().splitlines()]
    check_transfers(events, load("downloads.json"))
    extra = {}
    if mode == "lab":
        extra["extension"] = check_extension(load("mv3-results.json"), events, load("worker-idle.json"))
        for action, path, kind in (("back", "index", "back_forward"), ("forward", "next", "back_forward"),
                                    ("home", "index", "navigate"), ("reload", "index", "reload")):
            nav = load("navigation.json")[action]
            require(nav == dict(path="/lab/" + path, type=kind, ready="yes"), action)
    video = load("video.json")
    for codec in ("vp8", "vp9", "h264"):
        if video[codec]["end"] != "ended" or video[codec]["frames"] != 24:
            blockers.append(codec + " playback")
    return dict(package=package, sha256=digest, cold_activity_ms=starts, blockers=blockers, **extra,
                storage_readings=check_storage(events), viewport=check_edges(events),
                downloaded=["GET", "POST", "blob"], graphics=gpu["gpu"]["glRenderer"],
                video={k: v["end"] for k, v in load("video.json").items()})


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("mode", choices=("base", "lab"))
    parser.add_argument("--session", default=1, type=int)
    args = parser.parse_args()
    result = verify(args.root, args.mode, args.session)
    print(json.dumps(result, indent=2))
    if result["blockers"]:
        raise SystemExit(1)
