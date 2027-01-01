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


def verify_window(apk):
    """Check linked components and compiled layouts, including renamed resource paths."""
    host = "silverpoetry.rainium.source.RainiumActivity"
    chrome = "org.chromium.chrome.browser."
    tabs = chrome + "ChromeTabbedActivity"
    legacy = {tabs, tabs + "2", chrome + "document.ChromeLauncherActivity"}
    routes = {"com.google.android.apps.chrome.Main", "com.google.android.apps.chrome.IntentDispatcher",
              chrome + "searchwidget.SearchActivity", chrome + "document.PdfLauncherActivityAlias"}
    tree = subprocess.check_output(
        ["aapt2", "dump", "xmltree", str(apk), "--file", "AndroidManifest.xml"], encoding="utf-8")
    components = {}
    for chunk in re.split(r"(?m)^\s*E: ", tree):
        kind = chunk.split(" ", 1)[0]
        if kind not in {"activity", "activity-alias"}:
            continue
        attrs = dict(re.findall(r'[:/](name|targetActivity|exported)\b[^=\n]*="?([^"\s]+)', chunk))
        name = attrs["name"]
        require(name not in components, "Duplicate activity " + name)
        require(attrs.get("targetActivity") not in legacy, "Alias targets upstream window " + name)
        components[name] = (kind, attrs)
    require(components.get(host, (None,))[0] == "activity", "Missing Rainium window")
    for name in legacy | routes:
        kind, attrs = components.get(name, (None, {}))
        require(kind == "activity-alias" and attrs.get("targetActivity") == host,
                "Unexpected launch target for " + name)
        if name in legacy:
            require(attrs.get("exported") == "false", "Exposed internal launcher " + name)

    # APK resource names can be obfuscated. The inflater still needs the actual view classes.
    # Custom tabs share a container class, but never use the full browser's two toolbars.
    views = [chrome + "toolbar.top." + name for name in ("ToolbarPhone", "ToolbarTablet")]
    markers = tuple(v.encode(codec) for v in views for codec in ("utf-8", "utf-16-le"))
    with ZipFile(apk) as archive:
        for name in archive.namelist():
            if name.startswith("res/") and name.endswith(".xml"):
                layout = archive.read(name)
                require(not any(marker in layout for marker in markers), "Stock toolbar in " + name)
            elif re.fullmatch(r"classes\d*\.dex", name):
                require(b"ChromeTabbedActivity$Preload;" not in archive.read(name),
                        "Stock browser preloader still present")


def maintenance_build(info, commit, tag_commit, current):
    """Distinguish a same-name update from both the original and legacy current files."""
    if tag_commit is None:
        require("tagCommit" not in info, "Supply the original tag commit for a replacement build")
        return current
    require(re.fullmatch(r"[a-f0-9]{40}", tag_commit), "Expected a full tag commit")
    if commit == tag_commit:
        require(not current and "tagCommit" not in info, "Unexpected maintenance metadata")
        return False
    require(not current and info.get("tagCommit") == tag_commit, "Mismatch with the original tag")
    return True


def verify(folder, tag, commit, *, current=False, tag_commit=None):
    require(re.fullmatch(r"v\d+\.\d+\.\d+([.-][a-zA-Z0-9]+)*", tag), "Unexpected tag")
    require(re.fullmatch(r"[a-f0-9]{40}", commit), "Expected a full Git commit")
    apk = folder / ("Rainium-current-arm64-v8a.apk" if current else f"Rainium-{tag}-arm64-v8a.apk")
    example = folder / ("Rainium-Paper-current.zip" if current else "Rainium-Paper.zip")
    manifest = folder / ("current-build-info.json" if current else "build-info.json")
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
    if not current:
        require((folder / "SHA256SUMS").read_text().splitlines() == lines, "Manifest digest mismatch")
    info = json.loads(manifest.read_text(encoding="utf-8"))
    require(info["tag"] == tag and info["commit"] == commit, "Wrong release commit")
    maintenance = maintenance_build(info, commit, tag_commit, current)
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
    # The first five previews reused Chromium's upstream version. A maintenance
    # package must match its own source commit, version name and Android code.
    if maintenance or not re.fullmatch(r"v0\.1\.0-preview\.[1-5]", tag):
        code = re.search(r"versionCode='(\d+)'", badging.splitlines()[0])
        name = info["versionName"]
        expected = re.escape(tag[1:]) + (r"\+[1-9]\d*" if maintenance else "")
        require(re.fullmatch(expected, name) and f"versionName='{name}'" in badging.splitlines()[0]
                and code and int(code[1]) == info["versionCode"] > 815411274,
                "APK version does not match the release")
        if info["versionCode"] >= 815411291:
            verify_window(apk)
        if maintenance:
            release = Path(__file__).resolve().parents[1] / "core/browser/src/main/java/silverpoetry/rainium/browser/RainiumRelease.kt"
            config = {line.strip() for line in release.read_text(encoding="utf-8").splitlines()}
            suffix = name.removeprefix(tag[1:])
            require(f'const val BASE = "{tag}"' in config and f'const val SUFFIX = "{suffix}"' in config
                    and f'const val ANDROID_CODE = {info["versionCode"]}' in config,
                    "Maintenance build differs from the checked-out sources")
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
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("tag")
    parser.add_argument("commit")
    parser.add_argument("--current", action="store_true", help="Verify the rolling maintenance APK and Paper archive")
    parser.add_argument("--tag-commit", help="Original tag commit for a same-name maintenance update")
    args = parser.parse_args()
    verify(args.folder, args.tag, args.commit, current=args.current, tag_commit=args.tag_commit)
