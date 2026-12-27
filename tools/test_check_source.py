"""Exercise the source boundary with synthetic data, never a browser binary."""
from unittest import TestCase, main

from check_source import check


class BoundaryTests(TestCase):
    def test_namespace_and_build_graph(self):
        for name in ("engine/foreign/src/main/Helper.kt", "engine/chromium/src/other/F.kt",
                     "app/src/main/jniLibs/arm64-v8a/data", "modules/engine.AAR", "native.dat"):
            self.assertIsNotNone(check(name, b"package silverpoetry.rainium"))
        self.assertIsNotNone(check("app/src/Test.java", b"package unapproved.client;"))
        self.assertIsNone(check("engine/chromium/src/main/Tab.kt", b"package silverpoetry.rainium.chromium"))

    def test_no_hidden_archives_or_linkable_objects(self):
        for header in (b"PK\x03\x04", b"\x7fELF", b"dex\n", b"\xca\xfe\xba\xbe"):
            self.assertIsNotNone(check("app/src/main/assets/opaque", header))

    def test_first_party_names_and_documentation_are_not_runtime_bindings(self):
        package = b"package silverpoetry.rainium\n"
        for code in (b"interface JavascriptInterface", b"// @JavascriptInterface",
                     b"/* System.loadLibrary(name) */", b'val label = "external fun"',
                     b'val sample = """\npackage demo\naddJavascriptInterface\n"""'):
            self.assertIsNone(check("app/Example.kt", package + code))
        for code in (b"import android.webkit.JavascriptInterface as Expose",
                     b"@get:JavascriptInterface val item = 1", b"System /* note */ . loadLibrary(name)",
                     b'val label = "${System.loadLibrary(name)}"', b'val url = "https://example.com"; external fun run()'):
            self.assertIsNotNone(check("app/Example.kt", package + code))

    def test_browser_contracts_and_direct_bindings(self):
        package = b"package silverpoetry.rainium.browser\n"
        for code in (b"import org.chromium.test.Thing", b"external fun start()",
                     b"System.loadLibrary(\"foreign\")", b"@JavascriptInterface fun run()"):
            self.assertIsNotNone(check("core/browser/src/main/T.kt", package + code))
        self.assertIsNotNone(check("tools/Host.java", package + b"public native int start();"))
        self.assertIsNone(check("shell/src/main/T.kt", package + b"val native by remember { }"))


if __name__ == "__main__":
    main()
