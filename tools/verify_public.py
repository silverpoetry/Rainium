"""Verify the publication tree from the files checked out by GitHub."""
from pathlib import Path
import json
import re
import subprocess
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]


def verify():
    tree = subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT).decode()
    files = set(tree.split("\0")) - {""}
    errors = []
    for path in files:
        if path.startswith((".work/", "docs/active-context.", "docs/context-audit.")) or path == "AGENTS.md":
            errors.append(f"Local file in publication tree: {path}")
        if not path.endswith(".md"):
            continue
        file = ROOT / path
        text = file.read_text(encoding="utf-8")
        for link in re.findall(r"\]\(([^)\s]+)\)", text):
            uri = urlsplit(link)
            if uri.scheme:
                continue
            target = (file.parent / unquote(uri.path)).resolve() if uri.path else file
            if not target.is_relative_to(ROOT) or not target.exists():
                errors.append(f"{path}: broken link {link}")
                continue
            if uri.fragment and target.suffix == ".md":
                headings = re.findall(r"^#+ (.+)$", target.read_text(encoding="utf-8"), re.M)
                ids = {re.sub(r"[^\w -]", "", v.lower()).replace(" ", "-") for v in headings}
                if unquote(uri.fragment) not in ids:
                    errors.append(f"{path}: missing section {link}")

    license_text = (ROOT / "LICENSE").read_text(encoding="utf-8")
    if "LicenseRef-MITNC-1.0" not in license_text or not (ROOT / "LICENSES/Chromium.txt").is_file():
        errors.append("Missing project or upstream terms")
    demo = ROOT / "examples/paper"
    manifest = json.loads((demo / "manifest.json").read_text(encoding="utf-8"))
    if manifest["manifest_version"] != 3 or not (demo / manifest["background"]["service_worker"]).is_file():
        errors.append("Check bundled extension")
    if errors:
        raise SystemExit("\n".join(sorted(errors)))
    print("Publication tree and documentation verified")


if __name__ == "__main__":
    verify()
