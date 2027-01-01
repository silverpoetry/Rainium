"""Collect an explicit allowlist of Gradle inputs for Chromium's GN build, without APK extraction."""
import base64
import hashlib
from io import BytesIO
import json
from pathlib import Path
import re
import sys
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from notices import Notices, RAW

ROOT = Path(__file__).resolve().parents[2]
MODULES = {"core/address", "core/android", "core/browser", "core/design", "core/search",
           "data/local", "engine/chromium", "feature/documents", "feature/downloads",
           "feature/player", "feature/scanner", "feature/search", "shell"}
VENDOR = {"kotlinx-collections-immutable-jvm", "kotlinx-serialization-json-jvm", "lifecycle-livedata",
          "lifecycle-viewmodel-compose-android", "material-color-utilities-android",
          "material-icons-core-android", "material-icons-extended-android",
          "material3-window-size-class-android", "poko-annotations-jvm", "profileinstaller"}
RES = {"core/design": "design", "feature/search": "feature.search", "feature/scanner": "scanner", "shell": "window"}
PREFIX = "silverpoetry/rainium/"
ICON = re.compile(rb"androidx/compose/material/icons/[a-zA-Z0-9_/$]+Kt")
SOURCE = Path(__file__).parent


def archive(items):
    out = BytesIO()
    with ZipFile(out, "w") as z:
        for name, body in sorted(items.items()):
            z.writestr(ZipInfo(name), body, compress_type=ZIP_DEFLATED)
    return out.getvalue()


def entries(z):
    return {n for n in z.namelist() if n.endswith(".class") and not n.startswith("META-INF/")}


def collect(log, index):
    with ZipFile(index) as z:
        native = json.loads(z.read("index.json"))["classes"].keys()
    classes, libraries, modules, inputs = {}, {}, set(), {}
    payload = {}
    notices = Notices()
    report = log.read_text(encoding="utf-8-sig")
    if "BUILD SUCCESSFUL" not in report:
        raise ValueError("Gradle input generation did not finish")
    for line in report.splitlines():
        if line.startswith("MODULE|"):
            _, _, name = line.split("|")
            jar = Path(name).resolve()
            owner = jar.relative_to(ROOT).as_posix().split("/build/")[0]
            if owner not in MODULES or owner in modules:
                raise ValueError(owner)
            modules.add(owner)
            with ZipFile(jar) as z:
                for n in entries(z):
                    if not n.startswith(PREFIX) or n in classes:
                        raise ValueError(n)
                    if owner == "engine/chromium" and not (
                        n.startswith((PREFIX + "chromium/Source", PREFIX + "chromium/ConnectionMappingKt"))
                        or n in (PREFIX + "chromium/ScrollTracking.class", PREFIX + "chromium/VideoOutput.class")
                    ):
                        continue
                    classes[n] = z.read(n)
        if not line.startswith("RAINIUM|"):
            continue
        _, coord, name = line.split("|")
        group, artifact, _ = coord.split(":")
        if group != "com.google.zxing" and artifact not in VENDOR and group not in ("top.yukonga.miuix.kmp", "androidx.media3"):
            continue
        jar = Path(name)
        data = jar.read_bytes()
        inputs[coord] = notices.add(coord, data)
        if jar.suffix == ".aar":
            with ZipFile(BytesIO(data)) as aar:
                if any(n.startswith("jni/") for n in aar.namelist()):
                    raise ValueError(f"Native input requires explicit review: {coord}")
                notices.scan(coord, aar)
                data = aar.read("classes.jar")
        with ZipFile(BytesIO(data)) as z:
            notices.scan(coord, z, "classes.jar/" if jar.suffix == ".aar" else "")
            names = entries(z)
            conflicts = names & (native | libraries.keys())
            if conflicts:
                raise ValueError(f"GN classpath overlap in {coord}: {sorted(conflicts)[:3]}")
            # Media3's offline downloader is not the browser download manager. The
            # optional notification helper alone references its separate string bundle.
            for n in names - {"androidx/media3/exoplayer/offline/DownloadNotificationHelper.class"}:
                libraries[n] = z.read(n)
    if any(b"androidx/media3/exoplayer/R$" in c or b"androidx/media3/exoplayer/offline/DownloadNotificationHelper" in c
           for c in [*classes.values(), *libraries.values()]):
        raise ValueError("Reassess Media3 resources for the current player dependencies")
    if modules != MODULES:
        raise ValueError(modules ^ MODULES)
    app = ROOT / "app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"
    for p in (app / PREFIX).glob("*.class"):
        if (p.stem.split("$")[0] in {"BrowserProfile", "AppLinkRouter", "SourceWindow", "SourceLaunch", "RainiumWindowKt",
                                     "ProfileLibrary", "LibraryEvents", "LibraryEngine"} or
                p.stem in {"ComposableSingletons$SourceWindowKt", "ComposableSingletons$RainiumWindowKt"}):
            classes[p.relative_to(app).as_posix()] = p.read_bytes()
    for part in ["AppLinkRouter", "SourceWindow", "ProfileLibrary", "LibraryEngine", "LibraryEvents", "RainiumWindowKt", "window/BrowserScreenKt",
                 "scanner/QrScannerKt", "scanner/QrDecoder", "window/LocalHomeKt", "window/BrowserActions", "chromium/SourceViewport", "chromium/VideoOutput", "chromium/ScrollTracking"]:
        if PREFIX + part + ".class" not in classes:
            raise ValueError("Missing UI input " + part)
    if native & classes.keys():
        raise ValueError("Obtain a baseline classpath index without the UI prebuilt")
    # Keep only icon accessors actually used by the app and UI libraries.
    referenced = {ref.decode() + ".class" for path, c in [*classes.items(), *libraries.items()]
                  if not path.startswith("androidx/compose/material/icons/") for ref in ICON.findall(c)}
    libraries = {p: c for p, c in libraries.items() if not (p.startswith("androidx/compose/material/icons/")
                 and p.endswith("Kt.class") and p.count("/") >= 5 and p not in referenced)}
    payload["runtime.jar"] = archive(classes)
    payload["libraries.jar"] = archive(libraries)
    payload[RAW] = release_notices(notices.render())
    if "com/google/zxing/qrcode/QRCodeReader.class" not in libraries:
        raise ValueError("Missing scanner decoder")
    payload["inputs.json"] = json.dumps(inputs, sort_keys=True, indent=2).encode()
    return payload


def resources(payload):
    aliases = []
    references = [
        "    public static final int notices = R.raw.rainium_ui_notices;",
        "    public static final int launcher = R.mipmap.rainium_launcher;",
        "    public static final int launchMark = R.drawable.rainium_launch_mark;",
        "    public static final int launchColor = R.color.rainium_launch_surface;",
        "    public static final int launchStyle = R.style.Theme_RainiumWindow;",
    ]
    for module, suffix in RES.items():
        package = "silverpoetry.rainium." + suffix
        path = "aliases/" + package.replace(".", "/") + "/R.java"
        aliases.append(path)
        fields = []
        for f in sorted((ROOT / module / "src/main/res").glob("drawable*/*")):
            name = "rainium_" + suffix.replace(".", "_") + "_" + f.name
            payload["ui/res/" + f.parent.name + "/" + name] = f.read_bytes()
            field = name.split(".")[0]
            references.append(f"    public static final int {field} = R.drawable.{field};")
            fields.append(f"        public static final int {f.stem} = silverpoetry.rainium.resources.Icons.{field};")
        payload[path] = ("package " + package + ";\npublic final class R {\n"
                         "    public static final class drawable {\n" + "\n".join(fields)
                         + "\n    }\n}\n").encode()
    # GN strips every R class from libraries with a resources_package. Resolve the real
    # prefixed IDs in one target, expose the original module names in a separate Java target.
    payload["ids/silverpoetry/rainium/resources/Icons.java"] = (
        "package silverpoetry.rainium.resources;\npublic final class Icons {\n" +
        "\n".join(references) + "\n}\n").encode()
    launcher = ROOT / "app/src/main/res"
    # Keep upstream BrowserUI attributes for permission and certificate surfaces.
    # Use the same light/dark palette for the GN launcher and local Android build.
    for folder, name in (("values", "launch.xml"), ("values-night", "colors.xml")):
        colors = (launcher / folder / name).read_bytes()
        payload[f"ui/res/{folder}/rainium_launch.xml"] = colors.replace(
            b"launch_background", b"rainium_launch_surface").replace(
            b"launch_dark_icons", b"rainium_launch_dark_icons")
    payload["ui/res/values/rainium_window.xml"] = b"""<resources>
    <style name="Base.Theme.RainiumWindow" parent="@style/Theme.Chromium">
        <item name="android:windowBackground">@color/rainium_launch_surface</item>
        <item name="android:windowNoTitle">true</item>
        <item name="android:windowActionModeOverlay">true</item>
        <item name="android:statusBarColor">@color/rainium_launch_surface</item>
        <item name="android:navigationBarColor">@color/rainium_launch_surface</item>
        <item name="android:windowLightStatusBar">@bool/rainium_launch_dark_icons</item>
        <item name="android:windowLightNavigationBar">@bool/rainium_launch_dark_icons</item>
    </style>
    <style name="Theme.RainiumWindow" parent="@style/Base.Theme.RainiumWindow"/>
</resources>
"""
    payload["ui/res/values-v31/rainium_window.xml"] = b"""<resources>
    <style name="Theme.RainiumWindow" parent="@style/Base.Theme.RainiumWindow">
        <item name="android:windowSplashScreenBackground">@color/rainium_launch_surface</item>
        <item name="android:windowSplashScreenAnimatedIcon">@drawable/rainium_launch_mark</item>
        <item name="android:windowSplashScreenAnimationDuration">0</item>
    </style>
</resources>
"""
    payload["ui/res/drawable/rainium_launch_mark.xml"] = (launcher / "drawable/launch_mark.xml").read_bytes()
    for icon in ("ic_rainium_mark", "ic_rainium_mark_mono"):
        payload["ui/res/drawable/" + icon + ".xml"] = (launcher / f"drawable/{icon}.xml").read_bytes()
    payload["ui/res/mipmap-anydpi-v26/rainium_launcher.xml"] = (
        launcher / "mipmap-anydpi/ic_launcher.xml").read_bytes().replace(b"@color/launcher_background", b"@android:color/white")
    return aliases


def gn_targets(payload, aliases):
    def paths(values):
        return "[\n" + "".join('      "rainium/' + n + '",\n' for n in sorted(values)) + "    ]"
    files = [n for n in payload if n.startswith("ui/res/")]
    gn = f'''  android_resources("rainium_ui_resources") {{
    custom_package = "silverpoetry.rainium.resources"
    sources = {paths(files)}
  }}
'''
    return (gn + f'''  android_library("rainium_icons_java") {{
    resources_package = "silverpoetry.rainium.resources"
    sources = [ "rainium/ids/silverpoetry/rainium/resources/Icons.java" ]
    deps = [ ":rainium_ui_resources" ]
  }}
  android_library("rainium_aliases_java") {{
    sources = {paths(aliases)}
    deps = [ ":rainium_icons_java" ]
  }}
  java_prebuilt("rainium_vendor_java") {{
    supports_android = true
    requires_android = true
    jar_path = "rainium/libraries.jar"
  }}
  java_prebuilt("rainium_java") {{
    supports_android = true
    requires_android = true
    jar_path = "rainium/runtime.jar"
    deps = [ ":rainium_aliases_java", ":rainium_vendor_java" ]
  }}
''').encode()


def release_notices(dependencies):
    """Ship the original work's terms and the upstream notice alongside library credits."""
    own = (ROOT / "LICENSE").read_bytes()
    chromium = (ROOT / "LICENSES/Chromium.txt").read_bytes()
    if b"LicenseRef-MITNC-1.0" not in own or b"The Chromium Authors" not in chromium:
        raise ValueError("Check release license inputs")
    return b"\n\n".join((
        "Rainium · 自有代码与文档".encode(), own,
        "Chromium · 上游代码".encode(), chromium,
        dependencies,
    ))


# Only these reviewed MV3 sources may be provisioned by the browser. The key
# is public, used to fix the extension id, never a signing credential.
BUILTINS = {
    "paper": ("cobhmbjknmmgmoeifjbjpcgenbgmcgle", (
        "manifest.json", "paper.png", "worker.js", "article.js", "reading.js",
        "readability.js", "readability_license.txt",
    )),
}


def bundled_actions():
    files, rows = [], []
    for name, (extension_id, entries) in BUILTINS.items():
        folder = ROOT / "examples" / name
        manifest = json.loads((folder / "manifest.json").read_bytes())
        key = manifest["key"]
        version = manifest["version"]
        digest = hashlib.sha256(base64.b64decode(key, validate=True)).hexdigest()
        actual = digest[:32].translate(str.maketrans("0123456789abcdef", "abcdefghijklmnop"))
        if (extension_id != actual or manifest["manifest_version"] != 3
                or not re.fullmatch(r"[0-9]+(?:[.][0-9]+){0,3}", version)
                or "update_url" in manifest or "host_permissions" in manifest or "content_scripts" in manifest
                or set(manifest["permissions"]) - {"activeTab", "scripting", "storage"}
                or manifest["background"]["service_worker"] not in entries):
            raise ValueError(f"Unreviewed default extension: {name}")
        table = "kFiles" + str(len(rows))
        files.append(f"constexpr BundledFile {table}[] = {{")
        for entry in entries:
            if entry != "readability_license.txt" and not re.fullmatch(r"[a-z0-9_]+[.](?:js|json|png|css|html)", entry):
                raise ValueError(entry)
            data = base64.b64encode((folder / entry).read_bytes()).decode()
            files.append(f'  {{"{entry}", "{data}"}},')
        files.append("};")
        rows.append(f'  {{"{actual}", "{key}", "{version}", []() -> base::span<const BundledFile> {{ return {table}; }}}},')
    registry = "\n".join(files + ["constexpr BundledAction kBundledActions[] = {", *rows, "};"])
    return (SOURCE / "builtins.cc.in").read_text(encoding="utf-8").replace(
        "// RAINIUM_BUNDLED_ACTIONS", registry).encode()


def bundled_identities():
    rows = []
    for name, (extension_id, _) in BUILTINS.items():
        meta = json.loads((ROOT / "examples" / name / "manifest.json").read_bytes())
        rows.append(f'(extension.id() == "{extension_id}" && '
                    f'extension.public_key() == "{meta["key"]}" && '
                    f'extension.VersionString() == "{meta["version"]}")')
    return (" ||\n         ".join(rows) or "false").encode()


def release_version():
    release = (ROOT / "core/browser/src/main/java" / PREFIX / "browser/RainiumRelease.kt").read_text("utf-8")
    tag = re.search(r'const val BASE = "v(\d+\.\d+\.\d+(?:-preview\.\d+)?)"', release)
    suffix = re.search(r'const val SUFFIX = "((?:\+\d+)?)"', release)
    code = re.search(r'const val ANDROID_CODE = (\d+)\b', release)
    if not tag or not suffix or not code or not 815411274 < int(code[1]) <= 2100000000:
        raise ValueError("Invalid Rainium Android release")
    return tag[1] + suffix[1], code[1]


def android_release():
    name, code = release_version()
    return (f'\n    version_name = "{name}"'
            f'\n    version_code = "{code}"').encode()


def main(log, index, out):
    payload = collect(log, index)
    payload["builtins.inc"] = bundled_actions() + b"\n" + (SOURCE / "library.cc.in").read_bytes()
    payload["builtin_identity.inc"] = bundled_identities()
    aliases = resources(payload)
    payload["targets.gn"] = gn_targets(payload, aliases)
    payload["release.gn"] = android_release()
    for java in sorted(SOURCE.glob("*.java")):
        payload[java.name] = java.read_bytes()
    out.mkdir(exist_ok=True, parents=True)
    for name in ("runtime.jar", "libraries.jar"):
        (out / name).write_bytes(payload.pop(name))
    (out / "source.zip").write_bytes(archive(payload))
    for name in ("runtime.jar", "libraries.jar", "source.zip"):
        data = (out / name).read_bytes()
        print(name, len(data), hashlib.sha256(data).hexdigest())


if __name__ == "__main__":
    main(*map(Path, sys.argv[1:]))
