"""Apply a revision-checked Android overlay only to the isolated Android lab mount."""
from __future__ import annotations

import hashlib
import os
from pathlib import Path
import subprocess
import sys

REVISION = "320e043c27115e490236803d38a3bac84239eff5"
SOURCES = "chrome/android/chrome_java_sources.gni"
ACTIVITY = "chrome/android/java/src/org/chromium/chrome/browser/ChromeTabbedActivity.java"
SAMPLE = "java/src/silverpoetry/rainium/lab/RainiumControls.java"
MANIFEST = "chrome/android/java/AndroidManifest.xml"
RULES = "extensions/browser/api/declarative_net_request/file_backed_ruleset_source.cc"
PINS = {
    RULES: "8b661d6281bf99371d6fc6d43733aa800c17ebded23d183690a47b9a020347ba",
    MANIFEST: "cb4e43f8ac5f258f1f615c636998263939dd30131574cb7dfce0c1b3f631a0ed",
    SOURCES: "7b79e11cae958dfc22cf7113cd622621039cc02383e25aa97fdc297d18c031f0",
    ACTIVITY: "a5d5dd4cc43e0263f54e309bcb86cb22e8e83a73e76fa49912ec2db4a36ca2c9",
}


def upstream(path):
    data = subprocess.check_output(["git", "show", f"{REVISION}:{path}"])
    if hashlib.sha256(data).hexdigest() != PINS[path]:
        raise RuntimeError(f"Unexpected base file {path}")
    return data.decode("utf-8")


def after(text, anchor, extra):
    if text.count(anchor) != 1:
        raise ValueError(f"Expected a single match for {anchor}")
    return text.replace(anchor, anchor + extra)


def patch_activity(text):
    text = after(text, "import java.util.function.Supplier;", "\n\nimport silverpoetry.rainium.lab.RainiumControls;")
    text = after(text, "    private @Nullable TabModelSelectorTabObserver mNavigationFinishedObserver;",
                 """
    private @Nullable RainiumControls mRainiumControls;

    private void detachRainiumControls() {
        if (mRainiumControls != null) {
            mRainiumControls.destroy();
            mRainiumControls = null;
        }
    }
""")
    text = after(text, "        super.onResumeWithNative();", """
        if (mRainiumControls == null) {
            mRainiumControls = new RainiumControls(
                    requireViewById(android.R.id.content),
                    getActivityTabProvider(),
                    getBrowserControlsManager());
        }
""")
    for callback in ("onPauseWithNative", "onDestroyInternal"):
        text = after(text, "    public void " + callback + "() {", "\n        detachRainiumControls();")
    return text


def patch_manifest(text):
    label = "{% block application_label %}@string/app_name{% endblock %}"
    if text.count(label) != 1:
        raise ValueError("Unexpected application label")
    return text.replace(label, "{% block application_label %}Rainium Lab{% endblock %}")


def patch_rules(text):
    """Keep generated indexes off SAF. Preserve upstream validation and exclusive writes."""
    text = after(text, '#include <utility>', '\n\n#include "base/base_paths.h"')
    text = text.replace('#include "base/base_paths.h"\n\n', '#include "base/base_paths.h"\n', 1)
    text = after(text, '#include "base/memory/ptr_util.h"', '\n#include "base/path_service.h"')
    text = after(text, '#include "base/values.h"',
                 '\n#include "build/build_config.h"\n#include "components/crx_file/id_util.h"')
    anchor = """  return FileBackedRulesetSource(
      extension.path().Append(info.relative_path),
      extension.path().Append(
          file_util::GetIndexedRulesetRelativePath(info.id.value())),"""
    replacement = """  base::FilePath index_root = extension.path();
#if BUILDFLAG(IS_ANDROID)
  // The SAF provider cannot express the exclusive POSIX create used by
  // PersistIndexedRuleset. Only derived data belongs in the app cache.
  if (index_root.IsVirtualDocumentPath()) {
    base::FilePath cache;
    if (base::PathService::Get(base::DIR_CACHE, &cache) && !cache.empty()) {
      index_root = cache.AppendASCII("ExtensionRuleIndexes")
                       .AppendASCII(crx_file::id_util::GenerateIdForPath(
                           extension.path()))
                       .AppendASCII(extension.id());
    }
  }
#endif
  return FileBackedRulesetSource(
      extension.path().Append(info.relative_path),
      index_root.Append(
          file_util::GetIndexedRulesetRelativePath(info.id.value())),"""
    if text.count(anchor) != 1:
        raise ValueError("Unexpected static ruleset constructor")
    return text.replace(anchor, replacement)


def apply(sample: Path):
    root = Path.cwd()
    if os.getuid() == 0 or root != Path("/work/chromium/src"):
        raise RuntimeError("Run as the lab user from the Chromium Android source root")
    mounts = Path("/proc/self/mountinfo").read_text().splitlines()
    if not any(line.split()[4] == str(root) and " - overlay " in line for line in mounts):
        raise RuntimeError("Refusing to edit a non-overlay source tree")
    if subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip() != REVISION:
        raise RuntimeError("Base revision mismatch")

    gn = after(upstream(SOURCES), '  "java/src/org/chromium/chrome/browser/ChromeTabbedActivity.java",',
               f'\n  "{SAMPLE}",')
    changes = {
        Path(RULES): patch_rules(upstream(RULES)).encode(),
        Path(MANIFEST): patch_manifest(upstream(MANIFEST)).encode(),
        Path(SOURCES): gn.encode(),
        Path(ACTIVITY): patch_activity(upstream(ACTIVITY)).encode(),
        Path("chrome/android") / SAMPLE: sample.read_bytes(),
    }
    for path, target in changes.items():
        if path.is_symlink() or not path.resolve().is_relative_to(root):
            raise RuntimeError(f"Unsafe destination {path}")
        if path.exists() and path.read_bytes() != target:
            if hashlib.sha256(path.read_bytes()).hexdigest() != PINS.get(str(path)):
                raise RuntimeError(f"Unrelated edit at {path}")
    for path, target in changes.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        if not path.exists() or path.read_bytes() != target:
            path.write_bytes(target)
        print(hashlib.sha256(path.read_bytes()).hexdigest(), path)


if __name__ == "__main__":
    apply(Path(sys.argv[1]))
