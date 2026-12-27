"""Check the staged Rainium source boundary without loading a browser or its profile."""
from pathlib import Path
import re
import subprocess
import sys


_NON_CODE = re.compile(
    rb'//[^\r\n]*|/\*.*?\*/|""".*?"""|"(?:\\.|[^"\\\n])*"|'
    rb"'(?:\\.|[^'\\\n])*'", re.DOTALL
)


def source_tokens(data: bytes, kotlin: bool) -> bytes:
    """Ignore prose. Keep Kotlin string templates with executable expressions for review."""
    def mask(match):
        token = match.group()
        if kotlin and token.startswith(b'"') and b"${" in token:
            return token
        return b"\n" * token.count(b"\n") or b" "
    return _NON_CODE.sub(mask, data)


def check(path: str, data: bytes):
    name = Path(path)
    suffix = name.suffix.lower()
    if suffix in (".apk", ".aar", ".aab", ".so", ".pak", ".dex", ".zip",
                  ".class", ".o", ".a", ".bin", ".dat", ".apex", ".xapk", ".apkm",
                  ".keystore", ".p12", ".pem", ".key", ".jks", ".apks"):
        return "binary dependency, package or signing material"
    if path != "gradle/wrapper/gradle-wrapper.jar" and (
        suffix == ".jar" or data.startswith((b"PK\x03\x04", b"\x7fELF", b"dex\n", b"\xca\xfe\xba\xbe"))
    ):
        return "unregistered archive or binary payload"
    if "jnilibs" in (part.lower() for part in name.parts):
        return "native inputs belong to the pinned GN build"
    if name.name in ("local.properties", "keystore.properties") or ".work" in name.parts:
        return "local settings or build evidence"
    if path.startswith("engine/") and not path.startswith("engine/chromium/"):
        return "unregistered engine"
    if path.startswith("engine/chromium/") and not (path == "engine/chromium/build.gradle.kts"
            or path.startswith(("engine/chromium/src/main/", "engine/chromium/src/test/"))):
        return "unregistered engine input"
    if suffix in (".kt", ".java", ".aidl"):
        data = source_tokens(data, suffix == ".kt")
        if re.search(rb"\b(?:System|Runtime(?:\s*\.\s*getRuntime\s*\(\s*\))?)\s*\.\s*load(?:Library)?\s*\("
                     rb"|\b(?:DexClassLoader|InMemoryDexClassLoader|PathClassLoader|addJavascriptInterface)\b"
                     rb"|\bandroid\s*\.\s*webkit\s*\.\s*JavascriptInterface\b"
                     rb"|@\s*(?:\w+\s*:\s*)?JavascriptInterface\b|\bexternal\s+fun\b", data):
            return "manual runtime binding or page script bridge"
        if suffix == ".java" and re.search(rb"\bnative\s+[\w.<>\[\]]+\s+\w+\s*\(", data):
            return "manual runtime binding or page script bridge"
        if path.startswith("core/browser/") and re.search(
            rb"(?m)^\s*import\s+(?:android|org\.chromium)\.", data
        ):
            return "browser contracts must be independent of platform and engine"
        lines = re.findall(rb"(?m)^\s*package\s+([a-zA-Z0-9_.]+)", data)
        if len(lines) != 1 or not (lines[0] == b"silverpoetry.rainium"
                                  or lines[0].startswith(b"silverpoetry.rainium.")):
            return "source outside Rainium namespace"
    return None


def main():
    root = Path(__file__).resolve().parents[1]
    command = ["git", "-C", str(root)]
    index = subprocess.check_output(command + ["ls-files", "-s", "-z"])
    blobs = []
    for line in index.split(b"\0"):
        if not line:
            continue
        meta, name = line.split(b"\t", 1)
        mode, digest, stage = meta.split()
        if mode not in (b"100644", b"100755") or stage != b"0":
            raise ValueError(f"Unresolved or external entry: {name!r}")
        blobs.append((digest, name.decode()))
    if not blobs:
        raise ValueError("No files staged in Git")
    errors = 0
    with subprocess.Popen(command + ["cat-file", "--batch"], stdin=subprocess.PIPE,
                          stdout=subprocess.PIPE) as stream:
        for digest, path in blobs:
            stream.stdin.write(digest + b"\n")
            stream.stdin.flush()
            sha, kind, size = stream.stdout.readline().split()
            if sha != digest or kind != b"blob":
                raise ValueError(f"Unexpected Git object for {path}")
            data = stream.stdout.read(int(size))
            if len(data) != int(size) or stream.stdout.read(1) != b"\n":
                raise ValueError(f"Reading {path} failed")
            problem = check(path, data)
            if problem:
                print(f"{path}  {problem}", file=sys.stderr)
                errors += 1
        stream.stdin.close()
        if stream.wait() != 0:
            raise RuntimeError("git cat-file failed")
    print(f"Checked {len(blobs)} source entries, {errors} errors")
    return int(errors > 0)


if __name__ == "__main__":
    sys.exit(main())
