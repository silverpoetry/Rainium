"""Trace Android package libraries to linked outputs or the pinned dependency AARs.

Run with Python 3.11+ at the verified Chromium source root after building. Outputs JSON
on stdout. Unknown native inputs fail the check. This does not certify licenses or DEX.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
from zipfile import ZipFile


def sha(stream):
    return hashlib.file_digest(stream, "sha256").hexdigest()


def file_sha(path):
    with path.open("rb") as stream:
        return sha(stream)


def linked(path):
    text = subprocess.check_output(["readelf", "-n", path], text=True)
    identity = re.search(r"Build ID: ([0-9a-f]+)", text)
    return dict(kind="build", path=str(path), sha256=file_sha(path),
                build_id=identity[1] if identity else None)


def dependencies():
    root = Path("third_party")
    inputs = [root / dep / "cipd" for dep in ("androidx", "android_deps", "arcore-android-sdk-client")]
    for directory in inputs:
        for path in sorted(directory.rglob("*.aar")):
            with ZipFile(path) as aar:
                for entry in aar.namelist():
                    if not re.fullmatch(r"jni/arm64-v8a/[^/]+\.so", entry):
                        continue
                    with aar.open(entry) as stream:
                        digest = sha(stream)
                    readme = path.parent / "README.chromium"
                    if not readme.exists():
                        readme = directory.parent / "README.chromium"
                    origin = dict(kind="aar", path=str(path), member=entry,
                                  sha256=digest, archive_sha256=file_sha(path),
                                  readme=str(readme) if readme.exists() else None)
                    yield Path(entry).name, origin
                    # Reproduce the packaging transformation from the original AAR.
                    # Never trust a second copy of the binary just because it exists.
                    if (entry == "jni/arm64-v8a/libimpress_api_jni.so" and
                            origin["archive_sha256"] == "77585ba0977c7cc90d23a91e1ae9c024f46f50999e0ea977ca10e97c6f3eb1ca"):
                        command = ["third_party/llvm-build/Release+Asserts/bin/llvm-objcopy",
                                   "--strip-unneeded", "-", "-"]
                        result = subprocess.check_output(command, input=aar.read(entry))
                        yield Path(entry).name, dict(origin, kind="stripped-aar", command=command,
                                                     original_sha256=digest, sha256=hashlib.sha256(result).hexdigest())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path)
    folder = parser.parse_args().out
    apk = folder / "apks" / "ChromePublic.apk"
    modules = {}
    with ZipFile(apk) as bundle:
        for entry in bundle.infolist():
            if not entry.filename.endswith(".so"):
                continue
            if not re.fullmatch(r"lib/arm64-v8a/[^/]+\.so", entry.filename):
                raise ValueError(f"Unexpected native library location: {entry.filename}")
            name = Path(entry.filename).name
            if name in modules:
                raise ValueError(f"Duplicate library: {name}")
            with bundle.open(entry) as stream:
                digest = sha(stream)
            modules[name] = dict(sha256=digest, size=entry.file_size, matches=[])
    if "libchrome.so" not in modules:
        raise ValueError("Missing browser ELF")
    for name in modules:
        output = folder / name
        if output.is_file() and file_sha(output) == modules[name]["sha256"]:
            modules[name]["matches"].append(linked(output))
    for name, row in dependencies():
        if name in modules and modules[name]["sha256"] == row["sha256"]:
            modules[name]["matches"].append(row)
    report = dict(sha256=file_sha(apk), modules=modules)
    print(json.dumps(report, indent=2, sort_keys=True))
    unknown = [name for name, record in modules.items() if not record["matches"]]
    if unknown:
        raise SystemExit(f"Unmatched libraries: {unknown}")


if __name__ == "__main__":
    main()
