"""Build the Android browser on a dedicated Linux Chromium overlay. See docs/build.md."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory

TOOLS = Path(__file__).resolve().parent
PROJECT = TOOLS.parents[1]
LAB = TOOLS.parent / "chromium_lab"
SRC = Path("/work/chromium/src")
OUT = Path("out/RainiumBrowser")
APK = OUT / "apks/ChromePublic.apk"
CHROMIUM = "320e043c27115e490236803d38a3bac84239eff5"
DEPOT_TOOLS = "f16280dcfa3b87960a46ddd57f019f0f6a66c683"
DEPS_SHA256 = "2a585ee0d898b23218933f253fcd25f1910466e1b53921ac36c695dfdf00db9e"
PACKAGES = {
    "device-review": "silverpoetry.rainium.review",
    "device": "silverpoetry.rainium.source",
    "portable": "silverpoetry.rainium.source",
    "public": "silverpoetry.rainium.browser",
}


def gn_args(variant):
    return f'''target_os = "android"
target_cpu = "arm64"
is_debug = false
is_component_build = false
symbol_level = 1
use_remoteexec = false
is_desktop_android = true
chrome_public_manifest_package = "{PACKAGES[variant]}"
proprietary_codecs = true
ffmpeg_branding = "Chrome"
''' + (TOOLS / "size.gn").read_text()


def digest(file):
    with file.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def check_checkout():
    if sys.platform != "linux" or os.getuid() == 0:
        raise SystemExit("Use a non-root Linux account. See docs/build.md.")
    if not any(row.split()[4] == str(SRC) and " - overlay " in row
               for row in Path("/proc/self/mountinfo").read_text().splitlines()):
        raise SystemExit(f"Missing dedicated OverlayFS mount at {SRC}")
    ninja = shutil.which("autoninja")
    if not ninja:
        raise SystemExit("Install depot_tools and add it to PATH.")
    for root, expected in ((SRC, CHROMIUM), (Path(ninja).resolve().parent, DEPOT_TOOLS)):
        actual = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True).strip()
        if actual != expected:
            raise SystemExit(f"Unexpected revision in {root}, expected {expected}")
    if digest(SRC / "DEPS") != DEPS_SHA256:
        raise SystemExit("Unexpected Chromium DEPS")
    if (SRC / OUT).resolve() != SRC / OUT:
        raise SystemExit("Refusing to build through a symlink")


def run(*args, cwd=SRC, **kwargs):
    print("+", *args, flush=True)
    subprocess.run(args, cwd=cwd, check=True, **kwargs)


def python(script, *args, **kwargs):
    run(sys.executable, "-B", script, *args, **kwargs)


def compile_apk(jobs):
    run("gn", "gen", OUT, "--fail-on-unused-args")
    run("autoninja", "-o", "-C", OUT, "-j", str(jobs), "chrome_public_apk")


def build(variant, jobs):
    # This directory belongs exclusively to this helper. Keep its class index
    # across incremental builds. The integrated target cannot generate it again.
    output = SRC / OUT
    state = output / ".rainium"
    if not state.exists() and output.exists() and any(output.iterdir()):
        raise SystemExit(f"Refusing to adopt existing build in {output}")
    state.mkdir(parents=True, exist_ok=True)
    index = state / "runtime-index.zip"
    previous = state / "overlay.sha256"
    args = output / "args.gn"
    if args.exists() and args.read_text() not in {gn_args(key) for key in PACKAGES}:
        raise SystemExit(f"Review local GN options in {args} before continuing")
    if not index.exists() and (previous.exists() or (SRC / "chrome/android/rainium").exists()):
        raise SystemExit("An unmodified Chromium checkout is required to index its classpath")
    if previous.exists():
        run("sha256sum", "--check", "--quiet", previous)

    with TemporaryDirectory(dir=state) as work:
        temporary = Path(work)
        log = state / "gradle.log"
        with log.open("wb") as stream:
            print(f"Gradle output: {log}", flush=True)
            run("sh", PROJECT / "gradlew", "--console=plain", "-I", TOOLS / "inputs.gradle",
                ":app:rainiumRuntimeList", cwd=PROJECT, stdout=stream, stderr=subprocess.STDOUT)
        if not args.exists() or args.read_text() != gn_args(variant):
            args.write_text(gn_args(variant))
        if not index.exists():
            compile_apk(jobs)
            fresh = temporary / "index.zip"
            python(TOOLS / "class_index.py", OUT, fresh)
            fresh.replace(index)
        package = state / "package"
        python(TOOLS / "package_ui.py", log, index, package, cwd=PROJECT)
        previous.touch(exist_ok=True)
        inventory = temporary / "overlay.sha256"
        with inventory.open("wb") as stream:
            python(TOOLS / "apply_source.py", LAB / "apply_sample.py", package / "source.zip",
                   package / "runtime.jar", package / "libraries.jar", previous, variant, stdout=stream)
        run("sha256sum", "--check", "--quiet", inventory)
        inventory.replace(previous)

    run("git", "diff", "--check")
    compile_apk(jobs)
    python(TOOLS / "verify_notices.py", OUT, APK)
    with (state / "native.json").open("wb") as stream:
        python(LAB / "native_inventory.py", OUT, stdout=stream)
    sdk = SRC / "third_party/android_sdk/public/build-tools/37.0.0"
    env = dict(os.environ, JAVA_HOME=str(SRC / "third_party/jdk/current"))
    run(sdk / "apksigner", "verify", "--verbose", "--print-certs", APK, env=env)
    badging = subprocess.check_output([sdk / "aapt2", "dump", "badging", APK], cwd=SRC, text=True)
    if f"name='{PACKAGES[variant]}'" not in badging.splitlines()[0]:
        raise SystemExit("Unexpected manifest package")
    from package_ui import release_version
    name, code = release_version()
    if any(field not in badging.splitlines()[0] for field in (f"versionCode='{code}'", f"versionName='{name}'")):
        raise SystemExit("Unexpected Rainium version")
    print(badging.splitlines()[0])
    print("Local build only. Sign separately before distribution.")
    print(digest(SRC / APK), SRC / APK)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--variant", choices=PACKAGES, default="device-review")
    parser.add_argument("-j", "--jobs", type=int, default=4)
    parser.add_argument("--print-args", action="store_true", help="print GN settings without building")
    options = parser.parse_args()
    if options.print_args:
        print(gn_args(options.variant), end="")
        return
    if options.jobs < 1:
        parser.error("jobs must be positive")
    os.environ["DEPOT_TOOLS_UPDATE"] = "0"
    check_checkout()
    import fcntl
    with (SRC.parent / ".rainium-build.lock").open("a") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise SystemExit("Another Rainium build is in progress")
        build(options.variant, options.jobs)


if __name__ == "__main__":
    main()
