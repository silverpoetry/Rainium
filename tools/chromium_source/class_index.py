"""Record class names (no executable bytecode) from a successful upstream GN build."""
import json
from pathlib import Path
import sys
from zipfile import ZipFile, ZIP_DEFLATED


def write_index(output, target):
    config = json.loads((output / "gen/chrome/android/chrome_public_apk.build_config.json").read_text())
    classes = {}
    jars = []
    for path in config["processed_classpath"]:
        if "/rainium_" in path:
            raise ValueError("Use the original Chromium classpath before injecting the Rainium modules")
        with ZipFile(output / path) as z:
            for file in z.namelist():
                if file.endswith(".class"):
                    classes[file] = len(jars)
        jars.append(path)
    with ZipFile(target, "x", ZIP_DEFLATED) as z:
        z.writestr("index.json", json.dumps({"classes": classes, "jars": jars}, separators=(",", ":")))


if __name__ == "__main__":
    write_index(*map(Path, sys.argv[1:]))
