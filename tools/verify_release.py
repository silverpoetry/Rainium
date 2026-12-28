"""Verify release assets against the public tag and pinned Rainium signer."""
from hashlib import sha256
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
from zipfile import ZipFile

CERT = "e348a44da109d80f26db58efd7ce093763778efb760777cb0be65582f52d656b"
PACKAGE = "silverpoetry.rainium.browser"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def verify(folder, tag, commit):
    require(re.fullmatch(r"v\d+\.\d+\.\d+([.-][a-zA-Z0-9]+)*", tag), "Unexpected tag")
    require(re.fullmatch(r"[a-f0-9]{40}", commit), "Expected a full Git commit")
    apk = folder / f"Rainium-{tag}-arm64-v8a.apk"
    example = folder / "Rainium-Paper.zip"
    manifest = folder / "build-info.json"
    sidecar = folder / (apk.name + ".sha256")
    sums = {}
    for file in (apk, example, manifest, sidecar):
        with file.open("rb") as stream:
            digest = sha256()
            for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                digest.update(chunk)
            sums[file] = digest.hexdigest()
    lines = [f"{value}  {file.name}" for file, value in sums.items()]
    require(sidecar.read_text().splitlines() == lines[:1], "APK digest mismatch")
    require((folder / "SHA256SUMS").read_text().splitlines() == lines, "Manifest digest mismatch")
    info = json.loads(manifest.read_text(encoding="utf-8"))
    require(info["tag"] == tag and info["commit"] == commit, "Wrong release commit")
    require(info["applicationId"] == PACKAGE and info["certificateSha256"] == CERT, "Wrong identity")
    for file in (apk, example):
        require(info["artifacts"][file.name] == {"bytes": file.stat().st_size, "sha256": sums[file]},
                f"Inconsistent metadata for {file.name}")
    source = Path(__file__).resolve().parents[1] / "examples/paper"
    with ZipFile(example) as paper:
        expected = {p.name for p in source.iterdir() if p.is_file()}
        require(sorted(paper.namelist()) == sorted(expected), "Wrong Paper archive contents")
        for name in expected:
            require(paper.read(name) == (source / name).read_bytes(), f"Wrong Paper source {name}")
    result = subprocess.check_output(
        [shutil.which("apksigner") or "apksigner", "verify", "--print-certs", str(apk)],
        encoding="utf-8", errors="replace")
    require(re.findall(r"certificate SHA-256 digest: ([a-f0-9]{64})", result) == [CERT],
            "Unexpected signer")
    badging = subprocess.check_output(["aapt2", "dump", "badging", str(apk)], encoding="utf-8", errors="replace")
    require(f"name='{PACKAGE}'" in badging.splitlines()[0] and "application-debuggable" not in badging,
            "Unexpected Android package")
    # The first five previews used the same upstream build number. Subsequent
    # published APKs must carry their own tag and cannot be local (+N) builds.
    if not re.fullmatch(r"v0\.1\.0-preview\.[1-5]", tag):
        code = re.search(r"versionCode='(\d+)'", badging.splitlines()[0])
        require(code and int(code[1]) > 815411274 and f"versionName='{tag[1:]}'" in badging.splitlines()[0],
                "APK version does not match the release")
    with ZipFile(apk) as archive:
        require(len(archive.namelist()) == len(set(archive.namelist())), "Duplicate entry")
        libraries = {f: sha256(archive.read(f)).hexdigest() for f in archive.namelist() if f.endswith(".so")}
        require(libraries == info["nativeLibrariesSha256"] and "lib/arm64-v8a/libchrome.so" in libraries,
                "Unexpected native libraries")
        require(any(sha256(archive.read(f)).hexdigest() == info["noticesSha256"]
                    for f in archive.namelist() if f.startswith("res/") and f.endswith(".txt")),
                "Missing notices")
    print(f"Verified {tag} at {commit}: {sums[apk]}")


if __name__ == "__main__":
    verify(Path(sys.argv[1]), *sys.argv[2:])
