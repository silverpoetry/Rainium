"""Offline third-party attribution for UI libraries added to Chromium's classpath."""

import hashlib
from pathlib import PurePosixPath
import re

RAW = "ui/res/raw/rainium_ui_notices.txt"

# Reviewed Maven artifacts. A new component or different bytes need a check
# of the published POM, upstream notices and the actual AAR/JAR contents.
# The build never reads machine-local Maven metadata or fetches a license.
REVIEWED = {
    "com.google.zxing:core:3.5.3": "8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82",
    "androidx.compose.material3:material3-window-size-class-android:1.5.0": "0b26ccd3c634de6a8d418adef4affb22a025033cc0061821719be4b842c372e2",
    "androidx.compose.material:material-icons-core-android:1.7.8": "332c06b25e662cc417fb087e76b8faa5cb249f4992ffa3360084a3d4ab882284",
    "androidx.compose.material:material-icons-extended-android:1.7.8": "64e86269f1106848981dd76f0046f81b46f3bd92efb22645de8fd044c0402b61",
    "androidx.lifecycle:lifecycle-livedata:2.11.0": "1bc28e40e06ff5e0478b9276ca6287ce6993415b70910745ac916b14dec9b72f",
    "androidx.lifecycle:lifecycle-viewmodel-compose-android:2.11.0": "2bafd402807bd4af05c06cf58c48cbdad09521e2145273faae90908b7712f689",
    "androidx.media3:media3-common:1.11.1": "50813cf219c7c93ed8a32a750891ca6d1280729ecf7a90c49567adacd67ef31b",
    "androidx.media3:media3-container:1.11.1": "930fca2f018f06f1d08c12599f8c97f31eddbd728edee5de06eb53a882f8fc54",
    "androidx.media3:media3-database:1.11.1": "520e6f814e42a7d428db187ac073b453c0fcba0f4f5f4edd1cf33fafd2cfb740",
    "androidx.media3:media3-datasource:1.11.1": "490fd23c7562a6a1183d63bf854b291ae3a77dce5a151450aa1937148c80c60b",
    "androidx.media3:media3-decoder:1.11.1": "c3bcd704959026e0d644b0260f9e682a2e26e7357c2cf82d990bcb323f800d49",
    "androidx.media3:media3-exoplayer-hls:1.11.1": "bd7aeac8dc60b3ee926eddbe05e29f27dc53c81514cae3271b2edab693f34262",
    "androidx.media3:media3-exoplayer:1.11.1": "588592baec110837c33ce0c82bb76464203e6b0621177bbe5d88779001a6f1ed",
    "androidx.media3:media3-extractor:1.11.1": "6b2d58d23a0c53425249d8b7c945600019d61a8b404c8fb8cd9ca860c5738508",
    "androidx.profileinstaller:profileinstaller:1.4.0": "d502141fcce902430f62b674c32aecd0f75262e7ee2cd15c74adb617cd13130a",
    "com.materialkolor:material-color-utilities-android:6.1.0": "5513acb63dd714c8fe55258ac61d1d4a66511b8b5731626b01e0fa7d606b95ff",
    "dev.drewhamilton.poko:poko-annotations-jvm:0.23.2": "9042e6da375ffa8e201d349e7ac926d1bab7694a818102c3a6a2f7d6e014bcc8",
    "org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose-android:2.11.0": "7d95da503008c16db1966e9f8aa01047fc93ddda28f4b8635f39bda5d4f4f54c",
    "org.jetbrains.compose.material3:material3-window-size-class-android:1.13.0": "a1618e1045c42436604d1e7d2125366633f4cbf45c73be1ace8b3af9f2cdbae6",
    "org.jetbrains.kotlinx:kotlinx-collections-immutable-jvm:0.5.2": "6d7f84d544644fa857bba83292820cdb1e0dae408fa41d2dced903d290286463",
    "org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.13.0": "389b0dd9b4b952db889c160a2478b1cbe54680804f5315756108389dbe9df251",
    "top.yukonga.miuix.kmp:miuix-blur-android:0.9.5-rc06": "1bcac4b24965d0536541a37d9a160f7355de830b58c03ef1c65c96ce1a1f3549",
    "top.yukonga.miuix.kmp:miuix-core-android:0.9.5-rc06": "ebd95a2cb132d3fe1dcda6d1acdcedade4973f0bc49d6b1020ead0bc5bfdc707",
    "top.yukonga.miuix.kmp:miuix-glass-android:0.9.5-rc06": "75e681df89584faaa1ea404eeec541dcc9800c6527bbb3f91a8dc742312bfef5",
    "top.yukonga.miuix.kmp:miuix-icons-symbol-android:0.9.5-rc06": "c8c541387c581d4252db963ae149ddf0720de81d869affe2889143c05d9a8708",
    "top.yukonga.miuix.kmp:miuix-material-android:0.9.5-rc06": "74a92a577d63e3cf8ba3c12a699edab46dce27fab7987a1dc0a32130c7078353",
    "top.yukonga.miuix.kmp:miuix-nav-android:0.9.5-rc06": "dc5731c1a232c98ad6d7cde630dd99ae8dd0a32017ecf6b8f1c8bb382b04f701",
    "top.yukonga.miuix.kmp:miuix-preference-android:0.9.5-rc06": "8c5e3d5788ea95f4c62cff1a526025d374e029f402d9e3851bb560e721606dcd",
    "top.yukonga.miuix.kmp:miuix-squircle-android:0.9.5-rc06": "e61002bf36640d579ab41fadbc8e2b18a6a9a032ca97b0fa3a8c752222edef50",
    "top.yukonga.miuix.kmp:miuix-ui-android:0.9.5-rc06": "bcf3bcf26ed4dd8c6730b0463f08bbcb8cc67d2f950913e294edea65d9a5f2c4",
}

# The POMs at the printed origins declare Apache 2.0, with MaterialKolor
# additionally shipping its own MIT terms for its port of the upstream code.
MATERIAL = "com.materialkolor:material-color-utilities-android:6.1.0"
LICENSE_FILE = re.compile(r"(?:licen[cs]es?|notices?|copying|copyright|attributions?)(?:[-_. ].*)?", re.I)


def pom_url(coord):
    group, artifact, version = coord.split(":")
    root = ("https://dl.google.com/dl/android/maven2" if group.startswith("androidx.")
            else "https://repo.maven.apache.org/maven2")
    return f"{root}/{group.replace('.', '/')}/{artifact}/{version}/{artifact}-{version}.pom"


class Notices:
    def __init__(self):
        self.modules = set()
        self.documents = {}

    def add(self, coord, data):
        digest = hashlib.sha256(data).hexdigest()
        if REVIEWED.get(coord) != digest:
            raise ValueError(f"Unreviewed UI library or changed artifact: {coord}")
        if coord in self.modules:
            raise ValueError(f"Duplicate UI library: {coord}")
        self.modules.add(coord)
        return digest

    def scan(self, coord, archive, prefix=""):
        """Inspect the original AAR and the JAR that actually feeds the classpath."""
        if coord not in self.modules:
            raise ValueError("Check UI dependency before extracting notices")
        for entry in archive.infolist():
            name = PurePosixPath(entry.filename)
            if entry.is_dir() or name.suffix == ".class" or not LICENSE_FILE.fullmatch(name.name):
                continue
            if name.is_absolute() or ".." in name.parts or "\\" in entry.filename or ":" in entry.filename:
                raise ValueError(f"Non-relative license entry in {coord}")
            text = archive.read(entry)
            if not text.strip() or b"\0" in text:
                raise ValueError(f"Invalid license text for {coord}")
            text.decode("utf-8")  # Fail on unknown encodings instead of discarding content.
            self.documents.setdefault(text, set()).add(f"{coord} / {prefix}{name}")

    def render(self):
        if not self.modules:
            raise ValueError("Empty UI library list")
        if not any(b"Apache License" in text and b"Version 2.0" in text
                   and b"END OF TERMS AND CONDITIONS" in text for text in self.documents):
            raise ValueError("Missing Apache-2.0 license text")
        if MATERIAL in self.modules and not any(
            b"MIT License" in text and any(ref.startswith(MATERIAL + " / ") for ref in refs)
            for text, refs in self.documents.items()
        ):
            raise ValueError("Missing MaterialKolor attribution")
        lines = [
            "Rainium · 界面和媒体组件的第三方声明", "",
            "以下列出由 Gradle 提供并接入 GN 构建的外部界面和媒体组件。"
            "相同的声明正文合并显示，原始来源分别列出。",
            "Chromium 及其自身依赖的声明见 chrome://credits/ 。", "",
            "液态玻璃 · Miuix 示例，已针对 Rainium 修改",
            "Copyright 2026, compose-miuix-ui contributors", "Apache-2.0",
            "https://github.com/compose-miuix-ui/miuix/tree/2a19fa6d32c4fba58cf79a1e839beaa1ee7911a2/example/shared/src/commonMain/kotlin/component",
            "Upstream · Kyant0/AndroidLiquidGlass · Apache-2.0", "https://github.com/Kyant0/AndroidLiquidGlass", "",
            "纸间阅读扩展 · Mozilla Readability 0.6.0", "Copyright (c) 2010 Arc90 Inc",
            "Apache-2.0", "https://github.com/mozilla/readability", "",
        ]
        for coord in sorted(self.modules):
            terms = "MIT + Apache-2.0" if coord == MATERIAL else "Apache-2.0"
            lines.extend([coord, terms, pom_url(coord), ""])
        lines.append("原始声明")
        parts = ["\n".join(lines).encode("utf-8")]
        for text, refs in sorted(self.documents.items(), key=lambda item: min(item[1])):
            parts.extend(["\n".join(sorted(refs)).encode("utf-8"), text])
        return b"\n\n".join(parts)
