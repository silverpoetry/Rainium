import re
import unittest
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import apply_source
from zipfile import ZipFile
from io import BytesIO

from apply_source import once, patch_activity, patch_bottom, patch_controls, patch_manifest, patch_scene
from package_ui import archive, resources, gn_targets


class SourceTests(unittest.TestCase):
    def test_downloader_only_replaces_an_eligible_transfer_after_acceptance(self):
        body = "if (delegate_->InterceptDownloadIfApplicable(...)) {\n    DropDownload();\n    return true;\n  }\n  return false;"
        updated = apply_source.patch_download_offer(body)
        self.assertLess(updated.index("InterceptDownloadIfApplicable"), updated.index("OfferLinkDownload"))
        self.assertEqual(updated.count("DropDownload()"), 2)
        for token in ("info.is_new_download", "!info.transient", "info.has_user_gesture",
                      'info.method == "GET"', "DOWNLOAD_INTERRUPT_REASON_NONE", "SchemeIsHTTPOrHTTPS()",
                      "DownloadSource::NAVIGATION", "DownloadSource::FROM_RENDERER",
                      "!info.url_chain.front().has_password()", "!info.url_chain.front().has_username()"):
            self.assertIn(token, updated)
        self.assertIn("!info.is_content_initiated && !info.request_initiator", updated)
        self.assertIn("delegate_->OfferLinkDownload(web_contents, info.url_chain.front(),", updated)
        self.assertIn("info.has_user_gesture)) {", updated)
        bridge = apply_source.patch_download_controller_java("public class DownloadController {\n    interface Natives {")
        self.assertIn("tab.isOffTheRecord()", bridge)
        self.assertIn("host.offerNavigationDownload(tab, page, url, gesture)", bridge)
        host = Path(__file__).with_name("ChromiumHost.java").read_text(encoding="utf-8")
        gate = host[host.index("boolean takeExternalDownload"):host.index("void deliver(")]
        for token in ("!mActive", "tab != current()", "tab.getId() != mExternal", "isOffTheRecord()",
                      "FROM_EXTERNAL_APP", "!url.equals(mExternalUrl)", "mExternalUrl = null"):
            self.assertIn(token, gate)
        self.assertIn("if (tab.getId() == mExternal) mExternalUrl = null;", host)
        route = host[host.index("boolean offerNavigationDownload"):host.index("Runnable presentPageActions")]
        self.assertLess(route.index("!takeExternalDownload(tab, url)"), route.index("gesture && offerLinkDownload"))
        for guard in ("canChooseDownloader(page, url)", "mRoot.post", "page.isDestroyed()",
                      "current() != tab", "tab.getWebContents() != page", "tab.canGoBack()",
                      "!page.getLastCommittedUrl().getSpec().isEmpty()"):
            self.assertLess(route.index(guard), route.index("remove(tab.getId())"))
        self.assertNotIn("remove(", route[:route.index("mWindow.chooseDownloader")])

    def test_external_downloader_obeys_prompt_and_preserves_manual_choice(self):
        root = Path(__file__).resolve().parents[2]
        window = (root / "app/src/main/java/silverpoetry/rainium/SourceWindow.kt").read_text(encoding="utf-8")
        route = window[window.index("fun chooseDownloader("):window.index("fun bindLibrary(")]
        for guard in ("if (explicit) return commands.offerLinkDownload(url)", "target == DownloadTarget.Rainium",
                      "target is DownloadTarget.App", "askBeforeSaving(external = true) == false", "State.RESUMED",
                      "host is LocalNetworkHost"):
            self.assertLess(route.index(guard), route.index("target.send(host, address)"))
        self.assertIn("if (sent) onSent?.run()", route)
        shell = (root / "shell/src/main/java/silverpoetry/rainium/window/BrowserActions.kt").read_text(encoding="utf-8")
        gate = shell[shell.index("fun offerLinkDownload("):shell.index("fun takeDownloadAddress(")]
        for guard in ("hasForegroundPanel()", "BrowsingMode.REGULAR", "browser.policy.resolve(address)"):
            self.assertLess(gate.index(guard), gate.index("sendDirect?.invoke(link)"))
        self.assertLess(gate.index("sendDirect?.invoke(link) == true) return true"), gate.index("run(DOWNLOADS)"))
        self.assertLess(gate.index("run(DOWNLOADS)"), gate.index("downloadAddress = address"))

    def test_engine_version_uses_numeric_chromium_milestone(self):
        pinned = "MAJOR=159\nMINOR=0\nBUILD=8154\nPATCH=112\n"
        self.assertEqual(apply_source.engine_version(pinned), "159.0.8154.112")
        with self.assertRaises(ValueError):
            apply_source.engine_version(pinned.replace("112", "112-preview.5"))

    def test_app_version_is_independent_of_chromium(self):
        from package_ui import android_release
        release = android_release().decode()
        self.assertRegex(release, r'version_name = "\d+\.\d+\.\d+(?:-preview\.\d+)?(?:\+\d+)?"')
        self.assertGreater(int(release.split('"')[-2]), 815411274)
        target = '  chrome_public_apk_or_module_tmpl("chrome_public_apk") {\n    target_type = "android_apk"'
        self.assertIn(release, apply_source.patch_delivery(target, release=release))

    def test_store_checks_preserve_explicit_and_policy_updates(self):
        marker = "    // Note: If an extension is both installed and pending, but can't use"
        patched = apply_source.patch_auto_updates(marker)
        for condition in ("is_full_check &&", "DownloadFetchPriority::kBackground", "!pending_info",
                          "!is_corrupt_reinstall", "ManifestLocation::kInternal", "IsUpdateUrlOverridden"):
            self.assertIn(condition, patched)
        self.assertTrue(patched.endswith(marker))

    def test_local_home_uses_the_generic_new_tab_confirmation(self):
        prompt = apply_source.patch_ntp_prompt(
            "default_ntp_is_secondary && GoogleIsDefaultSearchProvider(profile);\n"
            "show_dialog();")
        self.assertIn("!BUILDFLAG(IS_ANDROID)", prompt)
        self.assertIn("show_dialog();", prompt)

    def test_bundled_actions_are_local_and_match_their_public_id(self):
        import base64
        import json
        from package_ui import BUILTINS, ROOT, bundled_actions
        registry = bundled_actions()
        self.assertEqual(registry, bundled_actions())
        self.assertIn(b"IsOffTheRecord()", registry)
        self.assertIn(b"base::PathExists(receipt)", registry)
        self.assertIn(b"was_installed_by_default()", registry)
        self.assertIn(b"UpdateExtensionFromUnpackedCrx", registry)
        for folder, (extension_id, entries) in BUILTINS.items():
            source = ROOT / "examples" / folder
            self.assertIn(extension_id.encode(), registry)
            for path in entries:
                self.assertIn(base64.b64encode((source / path).read_bytes()), registry)
        paper = ROOT / "examples/paper"
        manifest = json.loads((paper / "manifest.json").read_bytes())
        self.assertEqual(set(manifest["permissions"]), {"activeTab", "scripting", "storage"})
        self.assertFalse({"host_permissions", "content_scripts", "update_url"} & manifest.keys())
        worker = (paper / "worker.js").read_text(encoding="utf-8")
        self.assertIn("chrome.action.onClicked", worker)
        self.assertIn("files: ['readability.js', 'article.js', 'reading.js']", worker)
        files = set(BUILTINS["paper"][1])
        self.assertEqual(files, {p.name for p in paper.iterdir() if p.is_file()} - {"README.md"})
        self.assertIn("readability_license.txt", files)
        self.assertIn(b"END OF TERMS AND CONDITIONS", (paper / "readability_license.txt").read_bytes())

    def test_extension_receipt_and_uninstall_follow_preference_updates(self):
        from package_ui import bundled_actions
        installer = bundled_actions()
        self.assertLess(installer.index(b"CommitPendingWrite"), installer.index(b"CreateDirectory"))
        source = ("  DeleteExtensionPrefs(extension_id);\n}\n\n"
                  "std::string ExtensionPrefs::GetVersionString(")
        updated = apply_source.patch_extension_prefs(source)
        self.assertIn("DeleteExtensionPrefs(extension_id);\n  prefs_->CommitPendingWrite();", updated)

    def test_only_the_packaged_default_is_classed_as_a_known_origin(self):
        from package_ui import BUILTINS, bundled_identities
        identities = bundled_identities().decode()
        original = ("  // Leave command-line extensions out for now\n"
                    "namespace ExtensionSafetyCheckUtils {\n"
                    "  if (SafetyCheckShouldShowMalware(blocklist_state, cws_info)) {}")
        result = apply_source.patch_bundle_origin(original, identities)
        self.assertIn("extension.was_installed_by_default()", result)
        self.assertIn("mojom::ManifestLocation::kInternal", result)
        for extension_id, _ in BUILTINS.values():
            self.assertIn(extension_id, identities)
        self.assertIn("extension.VersionString()", identities)
        self.assertIn("extension.public_key()", identities)
        self.assertTrue(result.endswith(original.splitlines()[-1]))

    def test_toolbar_edits_in_place_and_reuses_transport(self):
        from package_ui import ROOT
        window = ROOT / "shell/src/main/java/silverpoetry/rainium/window"
        editor = (window / "VideoToolbarEditor.kt").read_text(encoding="utf-8")
        controls = (window / "PlaybackControls.kt").read_text(encoding="utf-8")
        for old in ("SettingsGroup(", "LazyColumn(", "Checkbox(", "SettingsPageFrame("):
            self.assertNotIn(old, editor)
        for expected in ("draft.top", "draft.bottom", "draft.page", "reorderSlot(",
                         "PlaybackTrack(", "SkipGlyph(", "draft.layout()"):
            self.assertIn(expected, editor)
        self.assertEqual(editor.count("options.arrange("), 1)
        self.assertEqual(controls.count("PlayerTimeline("), 1)
        self.assertNotIn("SeekTrack(", controls)
        self.assertNotIn(".edgeShade(", controls)
        self.assertIn(".playbackSurface(", controls)
        for screen in ("PlaybackControls.kt", "PlayerOverlay.kt", "VideoPill.kt"):
            self.assertIn("PlayPauseGlyph(", (window / screen).read_text(encoding="utf-8"))
        for panel in ("PlayerOverlay.kt", "DocumentPlayerOverlay.kt"):
            source = (window / panel).read_text(encoding="utf-8")
            self.assertIn("playbackBackdropEnabled(", source)
            self.assertIn("LocalGlassSource provides source", source)
            self.assertIn("rememberPauseTimer(", source)
        quick = (window / "PlayerQuickControls.kt").read_text(encoding="utf-8")
        self.assertNotIn("Color(", quick)
        self.assertNotIn("R.drawable.player_pause", controls)
        for expected in ("BrowserSwitch(", "MenuTile(", "playbackSurface(",
                         "timer.schedule(", "options.chooseRate(", "Option.SCREEN_ON",
                         "Option.BACKGROUND", "PlayerPanel.EDIT"):
            self.assertIn(expected, quick)

    def test_shadow_media_uses_only_the_current_internal_document(self):
        native = apply_source.patch_media_lookup(
            '#include "third_party/blink/renderer/core/html/media/html_media_element.h"\n'
            '// static\nvoid HTMLMediaElement::OnMediaControlsEnabledChange(Document* document) {')
        for expected in ("DocumentToElementSetMap()", "IsIsolatedWorld()", "IsOutermostMainFrame()",
                         "video->isConnected()", "video->IsInShadowTree()", "!video->IsInUserAgentShadowRoot()",
                         "IsActive()", "IsPrerendering()", "videos.size() == 96"):
            self.assertIn(expected, native)
        observer = apply_source.patch_frame_observer(
            '#include "chrome/renderer/chrome_render_frame_observer.h"\n'
            '  BenchmarkingBindings::InstallConditionally(context);\n'
            'ChromeRenderFrameObserver::~ChromeRenderFrameObserver() = default;')
        self.assertIn('if (world_id == ISOLATED_WORLD_ID_CHROME_INTERNAL &&', observer)
        self.assertIn("RainiumInstallMediaLookup(context)", observer)

    def test_scrolling_headers_are_opaque_and_independent_of_the_dock(self):
        from package_ui import ROOT
        design = ROOT / "core/design/src/main/java/silverpoetry/rainium/design"
        for page in ("LibraryScaffold", "PreferenceScaffold", "BrowserSheetHost"):
            owner = (design / (page + ".kt")).read_text(encoding="utf-8")
            self.assertIn("HeaderFade(", owner)
            self.assertNotIn("rememberHeaderSource", owner)
        header = (design / "HeaderFade.kt").read_text(encoding="utf-8")
        self.assertIn("copy(alpha = 1f), CircleShape", header)
        for token in ("glassSource(", "drawBackdrop(", "liquidSurface("):
            self.assertNotIn(token, header)
        self.assertIn("inset.calculateTopPadding() + 22.dp", header)
        self.assertLess(header.index("content()\n"), header.index("Brush.verticalGradient("))
        # Never move a lazy category row between Scaffold subcompositions on collapse.
        library = (design / "LibraryScaffold.kt").read_text(encoding="utf-8")
        self.assertNotIn("movableContentOf", library)
        self.assertEqual(library.count("filters?.invoke()"), 1)
        controls = (design / "BrowserControls.kt").read_text(encoding="utf-8")
        pill = controls.split("private fun CategoryPill", 1)[1].split("@Composable", 1)[0]
        self.assertNotIn("Color.Transparent", pill)
        window = ROOT / "shell/src/main/java/silverpoetry/rainium/window"
        collection = (window / "CollectionPage.kt").read_text(encoding="utf-8")
        self.assertIn("WindowInsets.safeDrawing.asPaddingValues()", collection)
        for page in ("BookmarkPanel", "HistoryPanel"):
            host = (window / (page + ".kt")).read_text(encoding="utf-8")
            self.assertNotIn(".imePadding()", host.split("CollectionPage(", 1)[1].split("@Composable", 1)[0])
        pager = collection.split("internal fun LibraryPager", 1)[1].split("internal fun CollectionPage", 1)[0]
        self.assertEqual(pager.count("glassSource("), 1)
        self.assertIn("glassSource(source).background(paper)", pager)
        self.assertIn("LocalGlassSource provides source", pager)
        self.assertNotIn("verticalGradient", pager)
        self.assertNotIn("LiquidEdge(", pager)

    def test_liquid_controls_share_one_continuous_sample(self):
        from package_ui import ROOT
        design = ROOT / "core/design/src/main/java/silverpoetry/rainium/design"
        liquid = (design / "liquid/LiquidSurface.kt").read_text(encoding="utf-8")
        base = liquid.split("fun BackdropEffectScope.liquidBase", 1)[1].split("@Composable", 1)[0]
        self.assertLess(base.index("blur(radius)"), base.index("lens("))
        self.assertIn("glassBlurDp(softness, popup)", base)
        self.assertIn("liquidSurfaceTint(dark, popup)", liquid)
        self.assertIn("onDrawSurface = { drawRect(tint) }", liquid)
        self.assertIn(".outerShadow(shape)", liquid)
        self.assertIn(".highlight(shape)", liquid)
        shader = (design / "liquid/Lens.kt").read_text(encoding="utf-8")
        self.assertIn("backdropInputTextureSize", shader)
        self.assertNotIn("edgeDiffuse", shader)
        static_shader = shader.split('ROUNDED_RECT_LENS_SHADER = """', 1)[1].split('"""', 1)[0]
        chromatic_shader = shader.split('ROUNDED_RECT_CHROMATIC_LENS_SHADER = """', 1)[1].split('"""', 1)[0]
        self.assertEqual(static_shader.count("uniform shader "), 1)
        self.assertEqual(chromatic_shader.count("uniform shader "), 1)
        self.assertEqual(static_shader.count("content.eval("), 2)
        self.assertEqual(chromatic_shader.count("content.eval("), 8)
        self.assertIn("circleMap(1.0 - -sd / refractionHeight)", static_shader)
        self.assertIn("clamp(x, 0.0, 1.0) * 0.992", shader)
        # Verify circleMap is strictly monotonic increasing on [0, 1] with zero fold-over.
        prev = -1.0
        for i in range(1001):
            clamped = (i / 1000.0) * 0.992
            mapped = 1.0 - max(1.0 - clamped * clamped, 0.0) ** 0.5
            self.assertGreater(mapped, prev)
            self.assertTrue(0.0 <= mapped < 1.0)
            prev = mapped
        highlight = (design / "liquid/Highlight.kt").read_text(encoding="utf-8")
        self.assertIn("BlendMode.Plus", highlight)
        self.assertIn("paint.color = Color.White", highlight)
        outer_shadow = (design / "liquid/OuterShadow.kt").read_text(encoding="utf-8")
        self.assertIn("BlendMode.Clear", outer_shadow)
        bar = (design / "liquid/LiquidGlassNavigationBar.kt").read_text(encoding="utf-8")
        self.assertEqual(bar.count("liquidBase("), 2)
        self.assertIn("BlendMode.Dst", bar)
        self.assertEqual(bar.count("chromaticAberration = 1f"), 2)

    def test_shortcut_art_comes_from_the_same_command_as_the_menu(self):
        from package_ui import ROOT
        window = ROOT / "shell/src/main/java/silverpoetry/rainium/window"
        art = (window / "BrowserIcons.kt").read_text(encoding="utf-8")
        self.assertIn("(if (incognito) NEW_PRIVATE else NEW_TAB).glyph", art)
        host = (ROOT / "tools/chromium_source/RainiumActivity.java").read_text(encoding="utf-8")
        shortcut = host.split("ShortcutInfo tabShortcut(", 1)[1].split("return new android.content.pm.ShortcutInfo", 1)[0]
        self.assertIn("BrowserIconsKt.tabShortcutGlyph(", shortcut)
        self.assertNotIn("canvas.draw", shortcut)

    def test_background_exception_is_bound_to_the_attached_decoder(self):
        hook = "bool WebMediaPlayerImpl::ShouldPausePlaybackWhenHidden() const {"
        patched = apply_source.patch_persistent_video("""
    PostCrossThreadTask(
        *vfc_task_runner_, FROM_HERE,
        CrossThreadBindOnce(
            &VideoFrameCompositor::SetForceSubmit,
            CrossThreadUnretained(compositor_.get()),
            display_type ==
                WebMediaPlayer::DisplayType::kVideoPictureInPicture));

void WebMediaPlayerImpl::SetPersistentState(bool value) {
  overlay_info_.is_persistent_video = value;
}
""" + hook + """
  return ordinary_policy;
}""")
        policy = patched.split(hook)[1]
        self.assertIn("if (overlay_info_.is_persistent_video && HasVideo())", policy)
        self.assertTrue(policy.rstrip().endswith("return ordinary_policy;\n}"))
        self.assertNotIn("UnlockBackgroundPlayback()", patched)

    def test_video_uses_its_own_surface_and_never_promotes_page_nodes(self):
        from package_ui import ROOT
        media = ROOT / "engine/chromium/src/main/java/silverpoetry/rainium/chromium/SourceMedia.kt"
        source = media.read_text(encoding="utf-8")
        for api in ("requestFullscreen", "showPopover", "v.style.", "appendChild(v)"):
            self.assertNotIn(api, source)
        self.assertIn("layer.close()", source)
        self.assertIn("layer.bind", source)

    def test_private_grants_use_native_registry_and_action_profile(self):
        path = Path(__file__).parent
        native = (path / "library.cc.in").read_text(encoding="utf-8")
        ui = (path / "SourceExtensions.java").read_text(encoding="utf-8")
        host = (path / "ChromiumHost.java").read_text(encoding="utf-8")
        self.assertIn("extensions::util::SetIsIncognitoEnabled(id, profile, enable)", native)
        self.assertIn("extensions::util::CanBeIncognitoEnabled", native)
        self.assertIn("item->VersionString() != version", native)
        self.assertIn("item && UserExtension(*item) && extensions::util::IsIncognitoEnabled", native)
        self.assertIn("mProfile == profile", ui)
        self.assertIn("ExtensionUtilBridge.privateActionAllowed(mProfile, id)", ui)
        self.assertIn("if (!allows(id)) continue", ui)
        self.assertIn("mExtensions.owns(tab.getProfile())", host)
        self.assertIn("ExtensionWindowControllerBridge.class, profile, window", ui)
        self.assertLess(host.index("SourceExtensions.registerWindow(mTask, profile, window)"),
                        host.index("new SourceExtensions(mActivity"))
        self.assertIn("!mLibraryBound && !tab.isOffTheRecord()", host)

    def test_long_press_menus_keep_browser_commands_only(self):
        model = """void ExtensionMenuModel::PopulateModel() {
  context_menu_helpers::PopulateExtensionItems(browser_context_, *params_, matcher_);
  matcher_.AppendExtensionItems(key, label, &index, false);
}

bool ExtensionMenuModel::HasVisibleItems() const { return false; }"""
        blocked = apply_source.patch_extension_menu(model)
        self.assertNotIn("PopulateExtensionItems(", blocked)
        self.assertNotIn("AppendExtensionItems(", blocked)
        self.assertIn("HasVisibleItems()", blocked)
        self.assertNotIn("Clear()", blocked)
        java = apply_source.patch_extension_util(
            "import org.chromium.base.ContentUriUtils;\n    @NativeMethods\n    interface Natives {")
        self.assertNotIn("selectionItems(", java)
        for file in ("PageSelection.java", "PageDelegates.java", "library.cc.in"):
            source = Path(__file__).with_name(file).read_text(encoding="utf-8")
            self.assertNotIn("selectionItems(", source)
            self.assertNotIn("ExtensionMenuModel", source)
            self.assertNotIn("getMenuModelBridge()", source)

    def test_selection_endpoints_use_one_document_origin(self):
        source = """  config.enable_adaptive_handle_orientation =
      base::CommandLine::ForCurrentProcess()->HasSwitch(
          switches::kEnableAdaptiveSelectionHandleOrientation);
  if (ime_adapter_android_) {
    ime_adapter_android_->UpdateFrameInfo(metadata.selection.start, dip_scale,
                                          top_content_offset);
  }
  UpdateTouchSelectionController(metadata.selection, metadata.page_scale_factor,
                                 top_content_offset, viewport);"""
        result = apply_source.patch_selection_viewport(source)
        self.assertIn("top_content_offset / dip_scale", result)
        self.assertIn("bound->SetEdge(", result)
        self.assertIn("bound->SetVisibleEdge(", result)
        self.assertIn("UpdateFrameInfo(selection.start, dip_scale,", result)
        self.assertIn("UpdateTouchSelectionController(selection,", result)
        self.assertIn("enable_adaptive_handle_orientation = true", result)
        with self.assertRaises(ValueError):
            apply_source.patch_selection_viewport(result)

    def test_handle_geometry_is_updated_when_it_first_appears(self):
        events = ("SELECTION_HANDLES_SHOWN", "INSERTION_HANDLE_SHOWN")
        code = "".join(f"            case SelectionEventType.{e}:\n"
                       "                mSelectionRect.set(left, top, right, bottom);\n"
                       "                break;\n" for e in events)
        updated = apply_source.patch_handle_menu_bounds(
            code + "        outRect.set(getSelectionRectRelativeToContainingView());")
        self.assertEqual(updated.count("invalidateContentRect();"), 2)
        self.assertIn("outRect.union(bounds);", updated)
        self.assertIn("rect.isEmpty()", updated)

    def test_touch_handle_is_not_a_new_link_press(self):
        link = """  if (!RuntimeEnabledFeatures::LongPressLinkSelectTextEnabled() &&
      hit_test_result.IsLiveLink()) {"""
        self.assertIn("InnerNode()->IsTextNode()", apply_source.patch_link_selection(link))
        self.assertIn("kTouchHandle", apply_source.patch_handle_menu("  if (result.IsSelected(location) ||"))
        controller = """#include "content/public/browser/context_menu_params.h"
  rwhva_ = new_rwhva;
    ui::SelectionEventType event,
    const gfx::RectF& selection_rect) {
bool SelectionPopupController::ShowSelectionMenu(
  const bool from_touch =
  if (!params.is_editable && params.selection_text.empty()) {
    return false;
  }"""
        selected = apply_source.patch_selection_native(controller)
        self.assertIn("params.source_type != ui::mojom::MenuSourceType::kTouchHandle", selected)
        self.assertIn("SELECTION_HANDLE_DRAG_STARTED", selected)
        self.assertIn("AsRenderFrameHostIfValid()", selected)
        self.assertIn("link.selection_text.clear()", selected)
        self.assertIn("std::move(selection_link_).Run()", selected)

    def test_signed_store_installs_use_the_native_prompt_and_registry(self):
        java = apply_source.patch_extension_util(
            "import org.chromium.base.ContentUriUtils;\n    @NativeMethods\n    interface Natives {")
        native = apply_source.patch_extension_native(
            '#include "base/android/jni_android.h"\nDEFINE_JNI(ExtensionUtilBridge)')
        for method in ("newTabOverride", "installedState", "installPackage"):
            self.assertIn(" " + method + "(", java)
            self.assertIn("JNI_ExtensionUtilBridge_" + method[0].upper() + method[1:] + "(", native)
        self.assertIn("ExtensionUrlOverrides::HandleChromeURLOverride", native)
        self.assertIn("profile->IsOffTheRecord()", native)
        self.assertIn("std::make_unique<ExtensionInstallPrompt>", native)
        self.assertNotIn("CreateSilent", native)
        self.assertIn("source.DirName() == cache", native)
        self.assertIn('source.MatchesExtension(".crx")', native)
        self.assertIn('host() == "microsoftedge.microsoft.com"', native)
        self.assertLess(native.index("set_expected_id(id)"), native.index("InstallCrx(source)"))

    def test_apk_keeps_separate_license_texts_verbatim(self):
        from package_ui import release_notices, ROOT
        data = release_notices(b"Dependency text")
        for path in ("LICENSE", "LICENSES/Chromium.txt"):
            self.assertIn((ROOT / path).read_bytes(), data)
        self.assertTrue(data.endswith(b"Dependency text"))

    def test_only_exact_generated_drawable_renames_are_reused(self):
        with TemporaryDirectory() as location:
            folder = Path(location).resolve()
            drawable = folder / "ui/res/drawable"
            drawable.mkdir(parents=True)
            old, new = drawable / "old.xml", drawable / "new.xml"
            icon = b"<vector/>"
            expected = {old: sha256(icon).hexdigest()}
            current = {new: icon}
            old.write_bytes(b"edited")
            with self.assertRaises(RuntimeError):
                apply_source.move_renamed_drawables(folder, expected, current)
            self.assertEqual(old.read_bytes(), b"edited")
            old.write_bytes(icon)
            apply_source.move_renamed_drawables(folder, {}, current)
            self.assertTrue(old.exists())
            apply_source.move_renamed_drawables(folder, expected, current)
            self.assertFalse(old.exists())
            self.assertEqual(new.read_bytes(), icon)
            apply_source.move_renamed_drawables(folder, expected, current)

    def test_desktop_feedback_follows_the_real_launcher_request(self):
        request = "            WebappsUtils.addShortcutToHomescreen(id, title, icon, isIconAdaptive, shortcutIntent);"
        delegate = "    private static Delegate sDelegate = new Delegate();"
        result = apply_source.patch_shortcut_requests(delegate + "\n" + request)
        self.assertEqual(1, result.count(request))
        self.assertLess(result.index(request), result.index("sPinObserver = null;"))
        self.assertLess(result.index("sPinObserver = null;"), result.index("observer.accept(id)"))
        with self.assertRaises(ValueError):
            apply_source.patch_shortcut_requests(delegate)

    def test_unrecognized_impress_archive_never_reaches_objcopy(self):
        with self.assertRaisesRegex(ValueError, "Unexpected Impress SDK"):
            apply_source.slim_impress(b"unverified", lambda _: self.fail("unexpected strip"))

    def test_embedded_surface_declines_native_blur_at_commit(self):
        gate = """bool WebContentsViewAndroid::ShouldShowBlurTransitionAnimation(
    NavigationHandle* navigation_handle) {
  if (delegate_) {
    return delegate_->ShouldShowBlurTransitionAnimation(navigation_handle);
  }
  return false;
}"""
        result = apply_source.patch_content_view("before\n" + gate + "\nafter")
        self.assertIn("return false;", result)
        self.assertNotIn("delegate_->", result)
        self.assertTrue(result.startswith("before\n") and result.endswith("\nafter"))
        for drift in ("", gate + gate, gate.replace("if (delegate_)", "if (enabled)")):
            with self.assertRaises(ValueError):
                apply_source.patch_content_view(drift)

    def test_child_web_contents_have_a_final_model_decision(self):
        java = Path(__file__).with_name("PageDelegates.java").read_text(encoding="utf-8")
        handler = java.split("protected boolean addNewContents(", 1)[1].split("@Override", 1)[0]
        self.assertIn("CompletableFuture.completedFuture(true)", handler)
        self.assertNotIn("new CompletableFuture<", handler)
        self.assertEqual(handler.count("createTabWithWebContents("), 1)
        self.assertNotIn("loadUrl(", handler)
        for guard in ("!gesture", "source != tab.getWebContents()", "tab.isClosing()", "tab.isDestroyed()",
                      "tab != mOwner.tabs().getCurrentTab()", "options != null"):
            self.assertIn(guard, handler)
        self.assertIn("creator(tab.isOffTheRecord())", handler)
        self.assertIn("TabLaunchType.FROM_LINK", handler)
        self.assertIn("TabLaunchType.FROM_LONGPRESS_BACKGROUND", handler)

    def test_child_initial_document_is_not_a_browser_home(self):
        java = Path(__file__).with_name("ChromiumHost.java").read_text(encoding="utf-8")
        check = java.split("private boolean homeTab(Tab tab, GURL url)", 1)[1].split("private boolean homeTab(", 1)[0]
        self.assertIn("TabLaunchType.FROM_LINK", check)
        self.assertIn("TabLaunchType.FROM_LONGPRESS_BACKGROUND", check)
        self.assertIn("controller.isInitialNavigation()", check)
        self.assertIn("first.isInitialEntry()", check)

    def test_private_site_permissions_are_bound_to_the_actual_selected_document(self):
        path = Path(__file__).parent
        host = (path / "ChromiumHost.java").read_text(encoding="utf-8")
        recovery, site = host.split("public boolean matchesCurrentSite(", 1)
        self.assertIn("!tab.isOffTheRecord()", recovery.split("public boolean matches(int key", 1)[1])
        site = site.split("public boolean goBack()", 1)[0]
        for token in ("Tab tab = current()", "tab.getId() != key", "tab.isOffTheRecord() != privateMode",
                      "!page.isDestroyed()", "page.getLastCommittedUrl().getSpec().equals(url)"):
            self.assertIn(token, site)
        settings = (path / "SourceSettings.java").read_text(encoding="utf-8")
        self.assertIn("profile.isOffTheRecord() && change == SiteFeature.NOTIFICATIONS", settings)
        self.assertIn("rule != SiteRule.INHERIT && rule != SiteRule.BLOCK", settings)

    def test_only_opted_in_web_surfaces_may_request_permissions(self):
        options = apply_source.patch_thin_options(
            "    public boolean ignoreSizeChanges;\n        clone.ignoreSizeChanges = ignoreSizeChanges;")
        self.assertIn("public boolean enablePermissionRequests;", options)
        self.assertIn("clone.enablePermissionRequests = enablePermissionRequests;", options)
        self.assertIn("constraints.enablePermissionRequests",
                      apply_source.patch_thin_window("mEnablePermissionRequests = false;"))
        mediator = apply_source.patch_site_prompt("    private void onLocationAccuracyRadioButtonSelected(")
        self.assertIn("!mDialogDelegate.isEmbeddedPromptVariant()", mediator)
        self.assertNotIn(".onAccept(", mediator)

    def test_notifications_use_the_live_window_and_quiet_requests_stay_quiet(self):
        value = apply_source.patch_prompt_factory(
            "  if (base::FeatureList::IsEnabled(flag)) { PermissionClapperQuietIcon(); }\n"
            "  PermissionMessage::Create(web_contents, delegate);\n"
            "  return PermissionDialog::Create(web_contents, delegate);")
        self.assertNotIn("PermissionMessage::Create", value)
        self.assertNotIn("PermissionClapperQuietIcon", value)
        self.assertLess(value.index("ShouldCurrentRequestUseQuietUI()"), value.index("PermissionDialog::Create"))
        manager = apply_source.patch_prompt_manager("    if (ShouldDropCurrentRequestIfCannotShowQuietly()) {")
        self.assertIn("|| ShouldCurrentRequestUseQuietUI()", manager)

    def test_ask_exception_survives_android_channel_migration(self):
        patched = apply_source.patch_notification_channel_migration(
            "      CreateChannelForRule(*rule);\n      patterns.emplace_back(rule);")
        self.assertIn("content_settings::ValueToContentSetting(rule->value)", patched)
        self.assertLess(patched.index("CONTENT_SETTING_ASK"), patched.index("continue;"))
        self.assertLess(patched.index("continue;"), patched.index("CreateChannelForRule"))
        self.assertLess(patched.index("continue;"), patched.index("patterns.emplace_back"))
        self.assertEqual(patched.count("CreateChannelForRule"), 1)

    def test_final_notification_channel_decision_replaces_only_the_same_site_rule(self):
        patched = apply_source.patch_channel_decision(
            "    if (provider_pair.second->SetWebsiteSetting(primary_pattern,\n"
            "                                                secondary_pattern, content_type,\n"
            "                                                value, constraints)) {")
        self.assertIn("content_type == ContentSettingsType::NOTIFICATIONS", patched)
        self.assertIn("provider_pair.first == ProviderType::kNotificationAndroidProvider", patched)
        self.assertIn("pref_provider_->SetWebsiteSetting(primary_pattern, secondary_pattern,", patched)
        self.assertNotIn("Wildcard()", patched)
        for token in ("!is_off_the_record_", "SessionModel::DURABLE", "GEOLOCATION_WITH_OPTIONS",
                      "ContentSettingsType::LOCAL_NETWORK", "ContentSettingsType::REQUEST_DESKTOP_SITE"):
            self.assertLess(patched.index(token), patched.index("prefs_->CommitPendingWrite()"))
        self.assertEqual(patched.count("prefs_->CommitPendingWrite()"), 1)

    def test_loopback_migration_is_independent_of_location_and_lan(self):
        src = Path(__file__).with_name("SourceSettings.java").read_text(encoding="utf-8")
        init = src[src.index("static void initializePermissions"):src.index("static @Nullable SiteFeature permission")]
        self.assertIn("if (profile.isOffTheRecord()) return;", init)
        self.assertIn('if (!migration.getBoolean("quiet_defaults_v1", false))', init)
        added = init[init.index('if (!migration.getBoolean("quiet_loopback_v1", false))'):]
        self.assertLess(added.index("blockIfAsking(profile, SiteFeature.LOOPBACK_NETWORK)"),
                        added.index('putBoolean("quiet_loopback_v1", true)'))
        self.assertNotIn("SiteFeature.LOCAL_NETWORK", init)
        self.assertNotIn("SiteFeature.LOCATION", added)
        self.assertNotIn("SiteFeature.NOTIFICATIONS", added)
        self.assertIn("!locked(profile, category) && defaultRule(profile, category) == SiteRule.ASK", added)
        self.assertIn("setContentSettingEnabled(profile, category, false)", added)

    def test_missing_app_without_a_web_alternative_finishes_without_a_dialog(self):
        from package_ui import ROOT
        router = (ROOT / "app/src/main/java/silverpoetry/rainium/AppLinkRouter.kt").read_text(encoding="utf-8")
        branch = router[router.index("fun unavailable()"):router.index("fun launchApp(")]
        self.assertIn("targets.isEmpty() -> unavailable()", router)
        self.assertNotIn("BrowserPrompt(", branch)
        self.assertIn("showFailure(null) {}", branch)
        self.assertLess(branch.index("return request.finish()", branch.index("if (fallback == null)")),
                        branch.index("showFailure(fallback.authority)"))
        self.assertIn("hideFailure?.invoke()", router)
        self.assertIn("AppLink.webAlternative(page, alternative)", router)
        self.assertIn("open && request.live()", branch)
        self.assertNotIn("无法打开应用", router)

    def test_denial_notice_requires_a_default_block_for_the_current_origin(self):
        changed = apply_source.patch_permission_result(
            '#include "components/permissions/android/android_permission_util.h"\n'
            'void LogPermissionBlockedMessage(content::RenderFrameHost* rfh,\n'
            '  CHECK(permissions::PermissionUtil::IsPermission(content_settings_type_))\n'
            '  if (decision.is_final) {\n    UpdateTabContext(')
        for token in ("!persist && permission_result", "IsInPrimaryMainFrame()",
                      "PermissionStatusSource::UNSPECIFIED", "PermissionStatus::DENIED",
                      "GetLastCommittedOrigin().GetURL() == request_data.requesting_origin"):
            self.assertLess(changed.index(token), changed.index("ReportDefaultBlock(rfh,"))
        for token in ("scope.primary_pattern == ContentSettingsPattern::Wildcard()",
                      "scope.secondary_pattern == ContentSettingsPattern::Wildcard()",
                      "entry->delegate().IsBlocked(setting)"):
            self.assertLess(changed.index(token), changed.index("ReportSiteDenial("))
        self.assertIn("ReportDefaultBlock(frame, loopback ?", changed)
        self.assertEqual(changed.count("UpdateTabContext("), 1)

    def test_default_block_waits_for_current_document_site_controls(self):
        host = Path(__file__).with_name("ChromiumHost.java").read_text(encoding="utf-8")
        delivery = host[host.index("    private void deliverDenial"):host.index("    private void cancelDocumentRequests")]
        for guard in ("mDeniedTab != tab.getId()", "!ownsAppLink(tab, page)", "if (tab.isLoading()) return;"):
            self.assertLess(delivery.index(guard), delivery.index("mWindow.siteDenied("))
        self.assertLess(host.index("mViewport.update(rows,"), host.index("deliverDenial(tab, web ?"))
        for callback in ("onTabUnregistered", "onContentChanged", "onDidFinishNavigationInPrimaryMainFrame"):
            self.assertIn("cancelDocumentRequests(tab);", host[host.index(callback):].split("sessionChanged();", 1)[0][:320])
        self.assertIn("mDeniedTab = Tab.INVALID_TAB_ID;", host[host.index("void didSelectTab"):][:235])
        # Check the deactivation branch itself, independent of how much work is
        # required to reconnect the compositor on resume.
        active = host.split("void setActive(boolean active) {", 1)[1].split("\n    }", 1)[0]
        resume, pause = active.split("} else {", 1)
        self.assertIn("bindGestures(currentPage());", resume)
        self.assertIn("bindGestures(null);", pause)
        self.assertIn("mDeniedTab = Tab.INVALID_TAB_ID;", pause)

    def test_local_network_denial_is_only_observed_on_a_real_block(self):
        changed = apply_source.patch_network_denial(
            '#include "content/public/browser/permission_controller.h"\n'
            'void StoragePartitionImpl::OnLocalNetworkAccessPermissionRequired(\n'
            '    auto status = permission_controller.GetPermissionStatusForCurrentDocument(\n'
            '        content::PermissionDescriptorUtil::\n'
            '            CreatePermissionDescriptorForPermissionType(permission_type),\n'
            '        rfh);\n'
            '    return kRetryDueToCache;\n'
            '    } else if (status == blink::mojom::PermissionStatus::DENIED) {\n'
            '      std::move(callback).Run(\n'
            '          network::mojom::LocalNetworkAccessResult::kDenied);')
        for guard in ("kRetryDueToCache", "PermissionStatus::DENIED", "IsInPrimaryMainFrame()",
                      "PermissionStatusSource::UNSPECIFIED"):
            self.assertLess(changed.index(guard), changed.index("observer->notify("))
        self.assertEqual(changed.count("GetPermissionResultForCurrentDocument("), 1)
        self.assertEqual(changed.count("std::move(callback).Run("), 1)
        self.assertNotIn("RequestPermissionFromCurrentDocument", changed)

    FILE_TARGET = ('#include "base/android/content_uri_utils.h"\n'
                   '  if (result == DownloadConfirmationResult::CONFIRMED_WITH_DIALOG) {\n'
                   '  // A danger level of ALLOW_ON_USER_GESTURE is used to label potentially')
    DELEGATE = """            IsApkFile(item)) {
          danger_type = download::DOWNLOAD_DANGER_TYPE_DANGEROUS_FILE;
  // Suppress the confirmation dialog when enterprise policy only restricts
#endif  // BUILDFLAG(SAFE_BROWSING_DOWNLOAD_PROTECTION)
  return true;
}

#if BUILDFLAG(IS_ANDROID) && BUILDFLAG(SAFE_BROWSING_DOWNLOAD_PROTECTION)
bool ChromeDownloadManagerDelegate::
    ShouldShowNonDangerousApkSafeBrowsingWarning(
  if (base::android::device_info::is_desktop()) {
    action = DownloadPathReservationTracker::UNIQUIFY;
  }"""

    def test_file_type_policy_applies_to_all_eligible_user_downloads(self):
        target = apply_source.patch_file_type_confirmation(self.FILE_TARGET)
        self.assertNotIn("NoteFilePrompt", target)
        for guard in ("danger_level == DownloadFileType::ALLOW_ON_USER_GESTURE",
                      "InsecureDownloadStatus::SAFE", "policy::DownloadRestriction::NONE"):
            self.assertLess(target.index(guard), target.index("UseDirectFileSave(download_"))
        controller = apply_source.patch_download_controller(
            "  if (download->IsFromExternalApp()) {\n    open(DownloadOpenSource::kExternalApp);\n  }\n"
            "  web_contents->Close();\n}\n"
            "void DownloadController::OnDownloadStarted(DownloadItem* download_item) {")
        policy = controller[controller.index("bool UserFileDownload"):controller.index("::OfferLinkDownload")]
        for guard in ("DownloadController::IsUserFileRequest(item)", "SchemeIsHTTPOrHTTPS()",
                      "IsTransient()", "application/x-chrome-extension",
                      'FILE_PATH_LITERAL(".crx")', "DownloadSource::NAVIGATION", "DownloadSource::FROM_RENDERER",
                      "DownloadSource::CONTEXT_MENU", "Java_DownloadController_confirmFileTypes",
                      "UserFileDownload(item, name) && !ConfirmFileTypes()"):
            self.assertIn(guard, policy)
        self.assertNotIn("EXTENSION_API", policy)
        self.assertIn("GetFileDangerLevel(", controller)
        self.assertNotIn("FilePromptConsent", controller)
        self.assertNotIn("HasFileConsent", controller)
        self.assertNotIn('".apk"', target + controller)
        repeat = policy[policy.index("::ShouldRequestFileConfirmation"):]
        for guard in ("item->IsUserConfirmed()", "item->IsDangerous()", "InsecureDownloadStatus::SAFE",
                      "!= download::DOWNLOAD_DANGER_TYPE_NOT_DANGEROUS", "UserFileDownload(item, name) && ConfirmFileTypes() && WarnForFileType(name)"):
            self.assertIn(guard, repeat)
        delegate = apply_source.patch_download_target(self.DELEGATE)
        self.assertLess(delegate.index("== download::DOWNLOAD_DANGER_TYPE_NOT_DANGEROUS"),
                        delegate.index("UseDirectFileSave(item,"))
        unknown = delegate.split("danger_type = download::DOWNLOAD_DANGER_TYPE_DANGEROUS_FILE;")[0]
        self.assertNotIn("HasFileConsent", delegate)
        for guard in ("UseDirectFileSave(item, item->GetFileNameToReportUser())", "GetDangerLevel() == DownloadFileType::NOT_DANGEROUS",
                      "InsecureDownloadStatus::SAFE", "DownloadRestriction::NONE", "IsApkFile(item)"):
            self.assertIn(guard, unknown)
        self.assertNotIn("DOWNLOAD_DANGER_TYPE_ASYNC_SCANNING", unknown)
        for code in (target, controller, delegate):
            self.assertNotIn("ValidateDangerousDownload", code)
            self.assertNotIn("ConfirmNonDangerousDownload", code)

    def test_direct_navigation_uses_original_url_but_web_downloads_still_need_a_gesture(self):
        controller = apply_source.patch_download_controller(
            "  if (download->IsFromExternalApp()) {\n    open(DownloadOpenSource::kExternalApp);\n  }\n"
            "  web_contents->Close();\n}\n"
            "void DownloadController::OnDownloadStarted(DownloadItem* download_item) {")
        policy = controller.split("bool DownloadController::IsUserFileRequest(", 1)[1].split(
            "bool DownloadController::UseDirectFileSave(", 1)[0]
        self.assertIn("GetOriginalUrl().SchemeIsHTTPOrHTTPS()", policy)
        menu, navigation = policy.split("case download::DownloadSource::NAVIGATION:")
        self.assertIn("DownloadSource::CONTEXT_MENU", menu)
        self.assertIn("DownloadSource::TOOLBAR_MENU", menu)
        direct, page = navigation.split("case download::DownloadSource::FROM_RENDERER:")
        self.assertIn("!item->GetRequestInitiator() &&", direct)
        self.assertIn("GetOriginalUrl().EqualsIgnoringRef(item->GetTabUrl())", direct)
        self.assertIn("[[fallthrough]]", direct)
        self.assertIn("return item->HasUserGesture();", page)
        self.assertNotIn("return true;", page)
        self.assertNotIn("GetReferrerUrl()", policy)
        self.assertNotIn("set_has_user_gesture", controller)
        target = apply_source.patch_download_target(self.DELEGATE)
        self.assertIn("DownloadController::IsUserFileRequest(download)", target)
        self.assertIn("!download_prefs_->PromptForDownload()", target)
        self.assertIn("!= download::DownloadItem::TARGET_DISPOSITION_PROMPT", target)

    def test_save_location_never_counts_as_file_confirmation(self):
        activity = Path(__file__).with_name("RainiumActivity.java").read_text(encoding="utf-8")
        bridge = apply_source.patch_download_controller_java("public class DownloadController {")
        self.assertIn("getConfirmFileTypes()", bridge)
        ui = (Path(__file__).resolve().parents[2] /
              "shell/src/main/java/silverpoetry/rainium/window/DownloadPrompts.kt").read_text(encoding="utf-8")
        for code in (activity, bridge, ui):
            self.assertNotIn("warnForFileType", code)
        self.assertNotIn("这类文件可能有风险", ui)
        self.assertNotIn('endsWith(".apk"', ui)

    def test_local_download_prompt_is_opt_in_and_external_links_remain_private(self):
        prefs = apply_source.patch_download_prefs("""  if (prompt_for_download_.IsManaged())
    return prompt_for_download_.GetValue();
  // Return the Android prompt for download status when not using the OS file
  // picker. As long as they haven't indicated in preferences they do not want
  // the dialog shown, show the dialog.
  return *prompt_for_download_android_ !=
         static_cast<int>(DownloadPromptStatus::DONT_SHOW);""")
        self.assertIn("*prompt_for_download_android_ ==", prefs)
        self.assertLess(prefs.index("IsManaged()"), prefs.index("DownloadPromptStatus::SHOW_PREFERENCE"))
        activity = Path(__file__).with_name("RainiumActivity.java").read_text(encoding="utf-8")
        self.assertIn("external ? status != DownloadPromptStatus.DONT_SHOW", activity)
        self.assertIn(": status == DownloadPromptStatus.SHOW_PREFERENCE", activity)
        self.assertIn("setDownloadPrompt(DownloadPromptStatus.SHOW_INITIAL)", activity)

    def test_external_download_no_longer_opens_a_second_activity(self):
        patched = apply_source.patch_download_controller(
            "  if (download->IsFromExternalApp()) {\n    open(DownloadOpenSource::kExternalApp);\n  }\n"
            "  web_contents->Close();\n}\n"
            "void DownloadController::OnDownloadStarted(DownloadItem* download_item) {")
        self.assertNotIn("kExternalApp", patched)
        self.assertEqual(patched.count("web_contents->Close();"), 1)

    def test_pre_target_reader_does_not_run_on_cancel_or_manual_resume(self):
        item = apply_source.patch_download_item(
            "      if (job_)\n        job_->Resume(true);\n"
            "  if (etag_ != new_create_info.etag ||\n"
            "      last_modified_time_ != new_create_info.last_modified) {\n"
            "    received_slices_.clear();\n"
            "    destination_info_.received_bytes = 0;\n"
            "  }\n"
            "  download_file_ = std::move(file);\n"
            "  if (state_ == RESUMING_INTERNAL) {\n"
            "    if (total_bytes_ == 0 && new_create_info.total_bytes > 0)\n"
            "      total_bytes_ = new_create_info.total_bytes;\n"
            "    UpdateValidatorsOnResumption(new_create_info);\n"
            "  }\n\n"
            "  TransitionTo(TARGET_PENDING_INTERNAL);\n\n  job_->Start(download_file_.get(),\n"
            "  if (cancel) return;\n  destination_info_.target_path = target_info.target_path;\n"
            "    int64_t validation_length = GetDownloadValidationLengthConfig();\n"
            "    if (download_params->offset() > validation_length) {\n"
            "      // There is enough data for validation, set the file_offset so\n"
            "      // DownloadFileImpl will validate the data between offset to\n"
            "      // file_offset.\n"
            "      download_params->set_use_if_range(false);\n"
            "      download_params->set_file_offset(download_params->offset());\n"
            "      download_params->set_offset(download_params->offset() -\n"
            "                                  validation_length);\n"
            "    } else {\n"
            "      // There is not enough data for validation, simply overwrites the\n"
            "      // existing data from the beginning.\n"
            "      download_params->set_offset(0);\n"
            "      download_params->set_hash_state(std::nullopt);\n"
            "    }")
        self.assertLess(item.index("UpdateValidatorsOnResumption(new_create_info)"),
                        item.index("download_file_ = std::move(file)"))
        self.assertIn("new_create_info.offset == 0 ||", item)
        self.assertIn("DownloadFileDetach", item)
        self.assertIn("DOWNLOAD_INTERRUPT_REASON_NETWORK_FAILED", item)
        self.assertIn("64 * 1024", item)
        self.assertIn("set_hash_of_partial_file(std::string())", item)
        self.assertLess(item.index("job_->Pause()"), item.index("job_->Start("))
        self.assertIn("state_ == INITIAL_INTERNAL && !transient_", item)
        self.assertIn('"application/x-chrome-extension"', item)
        self.assertIn("job_ && state_ != TARGET_PENDING_INTERNAL", item)
        self.assertLess(item.index("if (cancel) return;"), item.index("job_->is_paused()"))
        self.assertIn("!paused_", item)
        self.assertEqual(item.count("job_->Resume(true)"), 2)
        parallel = apply_source.patch_parallel_job(
            "  if (result == DOWNLOAD_INTERRUPT_REASON_NONE)\n    BuildParallelRequestAfterDelay();")
        self.assertIn("&& !is_paused()", parallel)
        base_file = apply_source.patch_base_file(
            "    // Truncate trailing unverified bytes past the target size\n"
            "    if (file_.IsValid() && file_.GetLength() > target_size) {\n"
            "      file_.SetLength(target_size);\n"
            "    }\n"
            "  }")
        self.assertEqual(base_file.count("file_.SetLength(target_size);"), 2)
        provider = apply_source.patch_offline_provider(
            "  if (offline_item.state == OfflineItemState::COMPLETE ||\n"
            "      offline_item.state == OfflineItemState::FAILED ||\n"
            "      offline_item.state == OfflineItemState::CANCELLED) {\n"
            "    // TODO(crbug.com/40616574): May be move this to DownloadItem.\n"
            "    // Never call this for completed downloads from history.\n"
            "    item->RemoveObserver(this);\n\n"
            "    update_delta.state_changed = true;\n"
            "    if (item->GetState() == DownloadItem::COMPLETE)\n"
            "      AddCompletedDownload(item);\n"
            "  }")
        self.assertIn("if (offline_item.state != OfflineItemState::FAILED)", provider)
        process_init = apply_source.patch_process_init(
            "import org.chromium.net.RegistrationPolicyApplicationStatus;\n"
            "NetworkChangeNotifier.setAutoDetectConnectivityState(new RegistrationPolicyApplicationStatus());")
        self.assertIn("RegistrationPolicyAlwaysRegister", process_init)
        self.assertNotIn("RegistrationPolicyApplicationStatus", process_init)

    def test_document_grant_is_not_re_reserved_as_a_filename(self):
        target = apply_source.patch_file_type_confirmation(self.FILE_TARGET)
        self.assertNotIn("NoteFilePrompt(", target)
        self.assertIn("CONFIRMED_WITH_DIALOG &&\n      !virtual_path_.IsContentUri()", target)
        self.assertNotIn("CONTINUE_WITHOUT_CONFIRMATION", target)

    def test_dialog_owners_and_download_content_intent(self):
        target = apply_source.patch_save_target(
            "    private long mNativeDownloadDialogBridge;\n        mNativeDownloadDialogBridge = 0;\n"
            "                        (dirs) -> {")
        self.assertIn("mNativeDownloadDialogBridge == 0", target)
        self.assertIn("mWithdrawTarget.run()", target)
        self.assertIn("DownloadLocationDialogType.NAME_CONFLICT", target)
        self.assertIn("!= DownloadPromptStatus.SHOW_PREFERENCE", target)
        self.assertIn("index == -2 && !managed", target)
        self.assertIn("DocumentsContract.isDocumentUri(activity, target)", target)
        self.assertIn("!managed && !incognito", target)
        self.assertIn("index >= paths.size()", target)
        self.assertNotIn("OVERWRITE", target)
        notice = apply_source.patch_download_notice(
            "public final class DownloadNotificationFactory {\n"
            "        String contentText;\n"
            "                    contentText = StringUtils.getProgressTextForUi(progress);\n"
            "        return builder.build();")
        self.assertIn("OfflineItemProgressUnit.BYTES", notice)
        self.assertIn("sRates.reset(notificationId)", notice)
        self.assertIn("sRates.observe(notificationId, progress.value, now)", notice)
        self.assertIn("if (!downloadUpdate.getIsOffTheRecord() && notificationId != -1", notice)
        self.assertIn("progress.value, now).at(now)", notice)
        self.assertIn("elapsedRealtime()", notice)
        self.assertIn("getIsTransient()", notice)
        self.assertIn("getIsOffTheRecord()", notice)
        self.assertIn("IntentUtils.addTrustedIntentExtras(show)", notice)
        self.assertIn("RainiumActivity.class", notice)
        self.assertNotIn("getFileName", notice)
        self.assertNotIn("getOriginalUrl", notice)

    def test_override_prompt_retains_native_decisions_and_fallback(self):
        patched = apply_source.patch_override(
            "void ShowSettingsOverriddenDialog(\n  auto dialog_delegate_unique =")
        for token in ("kChangeSettingsBack", "kKeepNewSettings", "kDialogDismissed"):
            self.assertEqual(patched.count("DialogResult::" + token), 1)
        self.assertIn("std::move(controller)", patched)
        self.assertLess(patched.index("if (HasRainiumOverrideWindow(parent))"),
                        patched.index("auto dialog_delegate_unique"))

    def test_regular_install_uses_chromium_scope_and_result(self):
        scope = apply_source.patch_install_scope(
            '#include "ui/android/window_android.h"\n'
            'DEFINE_JNI(ExtensionInstallDialogBridge)\n'
            '#include "extensions/common/extension.h"\n'
            '  Java_ExtensionInstallDialogBridge_buildDialog(')
        for token in ("!prompt_->requires_parent_permission()", "InstallPromptData::INSTALL_PROMPT",
                      "InstallPromptData::PERMISSIONS_PROMPT", "InstallPromptData::RE_ENABLE_PROMPT",
                      "if (additional)", "apis.clear()", "!additional && IncognitoInfo",
                      "GetRequiredPermissions", "required.effective_hosts()", "IsIncognitoAllowed"):
            self.assertIn(token, scope)
        dialog = apply_source.patch_install_dialog(
            "import org.chromium.ui.UiUtils;\n"
            "    private final Context mContext;\n"
            "        Drawable iconDrawable = new BitmapDrawable(mContext.getResources(), iconBitmap);\n"
            "        // Add the permissions heading.\n"
            "        mModalDialogManager.showDialog(mDialogModel, ModalDialogManager.ModalDialogType.TAB);")
        for token in ("mJustificationInputText == null", "mWarnings.add(warning)",
                      "mOnClickRadioButton.setChecked(withhold)", "if (mNative == null) return;",
                      "if (!showing) onDismiss(model, DialogDismissalCause.NEGATIVE_BUTTON_CLICKED)"):
            self.assertIn(token, dialog)
        self.assertLess(dialog.index("presenter.presentInstall"), dialog.index("mModalDialogManager.showDialog"))

    def test_web_darkening_does_not_depend_on_a_chrome_experiment(self):
        sample = ("import org.chromium.chrome.browser.flags.ChromeFeatureList;\n"
                  "        if (ChromeFeatureList.isEnabled(ChromeFeatureList.FORCE_WEB_CONTENTS_DARK_MODE)) {}\n"
                  "        Profile profile = Profile.fromWebContents(webContents);\n"
                  "        return isNightModeEnabled(webContents)\n"
                  "                && WebContentsDarkModeController.isEnabledForUrl(profile, url);")
        result = apply_source.patch_web_theme(sample)
        for condition in ("isNightModeEnabled", "isGlobalUserSettingsEnabled", "isEnabledForUrl"):
            self.assertIn(condition, result)
        self.assertNotIn("ChromeFeatureList", result)
        style = apply_source.patch_dark_style(
            "  force_dark_mode_enabled_ = settings->GetForceDarkModeEnabled();")
        self.assertIn('root->getAttribute(dark_reader_mode) == "dynamic"', style)
        marker = apply_source.patch_dark_marker(
            "void Element::AttributeChanged(const AttributeModificationParams& params) {\n  ParseAttribute(params);")
        self.assertIn("params.old_value != params.new_value", marker)
        self.assertIn("GetDocument().ColorSchemeChanged()", marker)

    def test_download_conflict_keeps_picker_and_only_reserves_a_new_name(self):
        site = self.DELEGATE
        patch = apply_source.patch_download_target(site)
        self.assertIn("HasUserGesture()", patch)
        self.assertIn("!download_prefs_->PromptForDownload()", patch)
        self.assertIn("!= download::DownloadItem::TARGET_DISPOSITION_PROMPT", patch)
        self.assertEqual(patch.count("DownloadPathReservationTracker::UNIQUIFY"), 1)
        self.assertNotIn("OVERWRITE", patch)
        with self.assertRaises(ValueError):
            apply_source.patch_download_target(site + site)

    def test_independent_entry_points_reject_unknown_sources(self):
        for name in ("link_selection", "handle_menu", "extension_menu", "selection_header", "selection_native",
                     "selection_api", "selection_impl", "first_run", "native_page", "notifications", "startup", "promo", "toolbar",
                     "download_target", "file_type_confirmation", "review_native", "review_java", "download_message", "js_dialog", "js_tab", "context_menu", "hub_layout", "phone_layout",
                     "status", "navigation", "lifecycle", "embedded_manifest", "page_actions", "media_save", "media_router"):
            with self.subTest(name=name), self.assertRaises(ValueError):
                getattr(apply_source, "patch_" + name)("unsupported")

    def test_embedded_routes_do_not_create_a_tabbed_activity(self):
        manifest = """<application>
        <activity-alias android:name="com.google.android.apps.chrome.IntentDispatcher"
            android:targetActivity="org.chromium.chrome.browser.document.ChromeLauncherActivity">
                <data android:scheme="file" />
        </activity-alias>
        <activity-alias android:name="com.google.android.apps.chrome.Main"
            android:targetActivity="org.chromium.chrome.browser.ChromeTabbedActivity">
            <meta-data android:name="android.app.shortcuts"
                android:resource="@xml/launchershortcuts" />
        </activity-alias>
</application>"""
        result = apply_source.patch_embedded_manifest(manifest)
        self.assertIn('android:supportsPictureInPicture="true"', result)
        self.assertEqual(result.count('android:targetActivity="silverpoetry.rainium.source.RainiumActivity"'), 2)
        self.assertEqual(result.count('android:name="silverpoetry.rainium.source.RainiumActivity"'), 1)
        worker = (Path(__file__).resolve().parents[2] / "feature/documents/src/main/AndroidManifest.xml").read_text(
            encoding="utf-8").split("<application>")[1].split("</application>")[0].strip()
        self.assertEqual(result.count(worker), 1)
        self.assertIn('android:exported="false"', worker)
        self.assertIn('android:isolatedProcess="true"', worker)
        self.assertLess(result.index("<activity "), result.index("<activity-alias "))
        self.assertEqual(result.count('android:launchMode="singleTop"'), 1)
        self.assertIn('android:theme="@style/Theme.RainiumWindow"', result)
        self.assertIn('android:windowSoftInputMode="adjustResize"', result)
        self.assertIn('android:extractNativeLibs="true"', result)
        rules = apply_source.patch_delivery(
            '  chrome_public_apk_or_module_tmpl("chrome_public_apk") {\n    target_type = "android_apk"')
        self.assertIn('library_always_compress = [ ".so" ]', rules)
        self.assertIn("uncompress_dex = false", rules)
        direct = apply_source.patch_embedded_manifest(manifest, extract=False)
        self.assertIn('android:extractNativeLibs="false"', direct)
        self.assertNotIn("library_always_compress", apply_source.patch_delivery(
            '  chrome_public_apk_or_module_tmpl("chrome_public_apk") {\n    target_type = "android_apk"',
            extract=False))
        paks, strings = apply_source.patch_locale_targets(
            "foreach(_locale, platform_pak_locales)", "aapt_locale_allowlist = platform_pak_locales")
        for locale in ("zh-CN", "zh-TW", "zh-HK", "en-US", "en-GB"):
            self.assertIn(locale, paks)
            self.assertIn(locale, strings)
        self.assertIn('android.intent.action.SEND', result)
        self.assertIn('android:mimeType="text/plain"', result)
        for scheme in ("http", "https"):
            self.assertIn(f'android:scheme="{scheme}"', result)
        for removed in ("ChromeTabbedActivity", "ChromeLauncherActivity", "launchershortcuts", 'scheme="file"'):
            self.assertNotIn(removed, result)
        with self.assertRaises(ValueError):
            apply_source.patch_embedded_manifest(result)

    def test_app_links_are_routed_after_navigation_checks(self):
        before = """public class ExternalNavigationHandler implements ExternalNavigationHelper {
        if (browserFallbackUrl.isEmpty()) {
        if (resolvingInfos.get().isEmpty()) {
            return handleUnresolvableIntent(
        if (resolvesToNonExportedActivity(resolvingInfos.get())) return;
        boolean intentHasExtras =
                targetIntent.getExtras() != null && !targetIntent.getExtras().isEmpty();"""
        patched = apply_source.patch_app_navigation(before)
        self.assertIn("this instanceof AppLinkHandler || browserFallbackUrl.isEmpty()", patched)
        self.assertLess(patched.index("navigationChainResult != NavigationChainResult.ALLOWED"),
                        patched.index("return handleUnresolvableIntent("))
        self.assertLess(patched.index("resolvesToNonExportedActivity"), patched.index("return handler.offerAppLink"))
        self.assertIn("!isDigitalCredentialsIntent(", patched)
        with self.assertRaises(ValueError):
            apply_source.patch_app_navigation(before.replace("handleUnresolvableIntent", "changedUpstream"))
        java = Path(__file__).with_name("PageNavigation.java").read_text(encoding="utf-8")
        for gate in ('"https".equals(scheme)', '"http".equals(scheme)', '!params.hasUserGesture()',
                     '!params.isMainFrame()', 'host.ownsAppLink(', 'initiator.equals(',
                     'setShouldNotOverrideUrlLoadingOnCurrentRedirectChain()', 'mOwner.closePage(mTab)'):
            self.assertIn(gate, java)
        self.assertIn("new PageNavigation(", Path(__file__).with_name("PageDelegates.java").read_text(encoding="utf-8"))

    def test_browser_windows_have_no_unreviewed_system_chooser(self):
        # Explicit share/open-file actions use Android. Web navigation must not present
        # an independent framework dialog or send a user to the activity picker.
        from package_ui import ROOT
        allowed = {"DownloadDetails.kt", "DownloadOpen.kt", "DownloadsPage.kt", "ShareLink.kt"}
        paths = list(Path(__file__).parent.glob("*.java"))
        for base in ("app", "shell", "feature", "core", "engine"):
            for source in (ROOT / base).glob("**/src/main/java"):
                if "build" not in source.relative_to(ROOT).parts:
                    paths.extend(p for p in source.rglob("*") if p.suffix in (".kt", ".java"))
        for path in paths:
            src = path.read_text(encoding="utf-8")
            self.assertNotRegex(src, r"ACTION_PICK_ACTIVITY|android\.intent\.action\.PICK_ACTIVITY|AlertDialog\.Builder\b", path)
            if path.name not in allowed:
                self.assertNotRegex(src, r"Intent\.createChooser\b|ACTION_CHOOSER\b", path)

    def test_web_install_uses_engine_readiness_and_window_ownership(self):
        source = """public class AddToHomescreenCoordinator {
        PropertyModelChangeProcessor.create(
                mModel, initView(addToHomescreenMediator), AddToHomescreenViewBinder::bind);"""
        result = apply_source.patch_web_install(source)
        self.assertIn("AddToHomescreenProperties.CAN_SUBMIT", result)
        self.assertIn("mediator::onAddToHomescreen, mediator::onViewDismissed", result)
        self.assertIn("if (mFlowCompleted) return;", result)
        self.assertIn("AppType.WEBAPK_DIY", result)
        with self.assertRaises(ValueError):
            apply_source.patch_web_install(source + source)

    def test_web_controls_use_the_window_callback(self):
        patched = apply_source.patch_select_input("""        if (DeviceFormFactor.isNonMultiDisplayContextOnTablet(context)
        mNativeSelectPopup = 0;""")
        self.assertIn("host.chooseOptions(mWebContents", patched)
        self.assertIn("mPopupView == this", patched)
        self.assertIn("!headings[i] && popupItems.get(i).isEnabled()", patched)
        self.assertIn("hideWithoutCancel()", patched)
        dialogs = Path(__file__).with_name("PageDialogs.java").read_text(encoding="utf-8")
        for method in ("BrowserPrompt.authenticate", "BrowserPrompt.repost", "BrowserPrompt.usb",
                       "BrowserPrompt.picker", "continuePendingReload()", "cancelPendingReload()"):
            self.assertIn(method, dialogs)

    def test_tabbed_new_tab_is_only_a_native_history_entry(self):
        source = "protected NativePage buildNewTabPage(Tab tab, String url) { return original(); }"
        result = apply_source.patch_native_page(source)
        self.assertIn("new View(mActivity)", result)
        self.assertIn("getHost() { return UrlConstants.NTP_HOST;", result)
        self.assertIn("instanceof org.chromium.chrome.browser.ChromeTabbedActivity", result)
        self.assertNotIn("new NewTabPage(", result)
        self.assertIn("return original();", result)

    def test_touch_type_precedes_the_first_coalesced_clone(self):
        old = """          auto raw_event = std::make_unique<WebCoalescedInputEvent>(
              std::make_unique<WebPointerEvent>(touch_event, touch_point),
              event->latency_info());
          raw_event->EventPointer()->SetType(
              WebInputEvent::Type::kPointerRawUpdate);"""
        fixed = apply_source.patch_touch_queue(old)
        self.assertLess(fixed.index("pointer->SetType("), fixed.index("make_unique<WebCoalesced"))
        self.assertIn("std::move(pointer), event->latency_info()", fixed)
        self.assertEqual(1, fixed.count("kPointerRawUpdate"))
        with self.assertRaises(ValueError):
            apply_source.patch_touch_queue(old + old)

    def test_worker_stays_registered_through_last_client_callback(self):
        old = """  auto service_worker_node = std::move(it->second);

  // First, disconnect all current clients of this service worker.
  DisconnectAllServiceWorkerClients(service_worker_node.get(), version_id);"""
        fixed = apply_source.patch_worker_watcher(old)
        self.assertLess(fixed.index("DisconnectAllServiceWorkerClients(it->second.get()"),
                        fixed.index("std::move(it->second)"))

    def test_history_policy_precedes_add_and_filters_redirects_and_title(self):
        old = """void HistoryTabHelper::DidFinishNavigation(
    content::NavigationHandle* navigation_handle) {
  UpdateHistoryForNavigation(add_page_args);
}
    if (hs) {
      hs->SetPageTitle(entry->GetVirtualURL(), entry->GetTitleForDisplay());
    }"""
        patched = apply_source.patch_history_tab(old)
        add = patched.index("UpdateHistoryForNavigation(add_page_args)")
        self.assertLess(patched.index("!RainiumRecordNavigation(service, add_page_args.url)"), add)
        self.assertLess(patched.index("!RainiumRecordNavigation(service, redirect)"), add)
        self.assertIn("hs && RainiumRecordNavigation(hs, entry->GetVirtualURL())", patched)
        self.assertNotIn("DeleteURL", patched)
        with self.assertRaises(ValueError):
            apply_source.patch_history_tab(old + old)

    def test_dock_extends_paint_without_enlarging_layout(self):
        old = """  compositor_view_->SetRootLayer(web_contents_->GetNativeView()->GetLayer());
  ResizeWebContents(view_size_);
  web_contents_->GetNativeView()->OnPhysicalBackingSizeChanged(size);
  web_contents_->GetNativeView()->OnSizeChanged(size.width(), size.height());"""
        patched = apply_source.patch_thin_view(old)
        self.assertIn("OnPhysicalBackingSizeChanged(backing)", patched)
        self.assertIn("if (!view_size_.IsEmpty()) {\n    ResizeWebContents(view_size_);", patched)
        self.assertIn("OnSizeChanged(size.width(), size.height())", patched)
        self.assertIn("delegate->GetTopControlsMinHeight()", patched)
        self.assertIn("delegate->GetBottomControlsMinHeight()", patched)
        root = apply_source.patch_root_clip(
            '#include "third_party/blink/renderer/core/frame/local_frame.h"\n'
            '            box_fragment.OverflowClipRect(FindPreviousBreakToken(box_fragment));')
        self.assertIn("IsOutermostMainFrame()", root)
        self.assertIn("controls.ShrinkViewport()", root)
        self.assertNotIn("SetNeedsLayout", root)

    def test_edge_query_does_not_force_layout_or_capture_pixels(self):
        body = apply_source.patch_blink_edges(
            '#include "third_party/blink/renderer/core/frame/web_local_frame_impl.h"\n'
            '}  // namespace blink\n')
        self.assertIn("HitTestNoLifecycleUpdate(", body)
        self.assertIn("document->ActiveModalDialog()", body)
        self.assertIn("fill.Rgb(), fill.Rgb(), 3u", body)
        self.assertIn("IsOutermostMainFrame()", body)
        for side_effect in ("UpdateStyleAndLayout", "CopyFromSurface", "ExecuteJavaScript", "UpdateAllLifecycle"):
            self.assertNotIn(side_effect, body)
        java = apply_source.patch_edge_java("    @NativeMethods\n    interface Natives {")
        self.assertNotIn("192, 1", java)
        self.assertIn("readViewportEdges(tab, callback)", java)
        self.assertIn("readViewportBand(", java)

    def test_scroll_owner_check_uses_the_same_live_clip_as_appearance(self):
        body = apply_source.patch_blink_edges(
            '#include "third_party/blink/renderer/core/frame/web_local_frame_impl.h"\n'
            '}  // namespace blink\n')
        owner = body.split("static bool RainiumOwnsScrollClip", 1)[1]
        probe, edges = owner.split("std::array<uint32_t, 4> RainiumViewportEdges", 1)
        self.assertIn("&viewport->LayoutViewport() == view.LayoutViewport()", probe)
        self.assertIn("RainiumOwnsScrollClip(*frame->View())", probe)
        self.assertIn("!RainiumOwnsScrollClip(*view)", edges)
        for expensive in ("HitTest", "UpdateLayout", "GetComputedStyle", "CopyFromSurface"):
            self.assertNotIn(expensive, probe)

    def test_document_overlay_lifecycle_uses_tab_observer(self):
        host = Path(__file__).with_name("ChromiumHost.java").read_text(encoding="utf-8")
        observer = host.split("new TabModelSelectorTabObserver(mSelector)", 1)[1]
        changed = observer.split("void onDidChangeCloseSignalInterceptStatus()", 1)[1].split("}", 1)[0]
        self.assertIn("viewport.pageFrame()", changed)
        self.assertIn("frame.signalCloseWatcherIfActive()", host)

    def test_cover_is_distinct_from_backdrop_and_ordinary_scroll(self):
        target = ('#include "chrome/browser/android/compositor/tab_content_manager.h"\n'
                  'static jni_zero::JniUniquePtr<TabContentManager> JNI_TabContentManager_Init(')
        native = apply_source.patch_edge_native(target)
        self.assertIn("depth == -1 && width == 29 && height == 2", native)
        self.assertIn("depth == -1 && !cover", native)
        self.assertIn("depth < -8192", native)
        self.assertIn("depth < 0 ? 0 : size.height() - band", native)
        blink = apply_source.patch_blink_edges(
            '#include "third_party/blink/renderer/core/frame/web_local_frame_impl.h"\n'
            '}  // namespace blink\n')
        self.assertIn("GetScrollOffset().y() == 0", blink)
        self.assertIn("!at_origin && !forced && bar->Style().HasBackgroundImage()", blink)
        self.assertIn("result[3] &= ~(4u | 8u)", blink)

    def test_web_origin_updates_even_when_inner_height_is_constant(self):
        changed = apply_source.patch_origin_change("  GetBrowserControls().SetParams(params);")
        self.assertIn("(old_top != new_top || bottom_changed) && visual.IsActiveViewport()", changed)
        self.assertIn("visual.SetNeedsPaintPropertyUpdate()", changed)
        self.assertIn("view->SetNeedsPaintPropertyUpdate()", changed)
        self.assertIn("(old_top > 0) != (new_top > 0)", changed)
        self.assertNotIn("SetNeedsLayout", changed)
        shape = apply_source.patch_visual_origin(
            "    const auto& device_emulation_transform =\n"
            "        GetChromeClient()->GetDeviceEmulationTransform();")
        self.assertIn("controls.TopMinHeight() > 0", shape)
        self.assertIn("LocalMainFrame().IsOutermostMainFrame()", shape)
        self.assertIn("Translate(0, controls.TopMinHeight())", shape)
        clip = apply_source.patch_scroll_visibility("    return gfx::RectF(scroll->ContentsRect());")
        self.assertIn("parent->Parent() == &ScrollPaintPropertyNode::Root()", clip)
        self.assertIn("if (y < 0)", clip)
        self.assertIn("paint_clip.bottom() > visible.bottom()", clip)
        self.assertIn("paint_clip.bottom() - visible.y()", clip)
        canvas = apply_source.patch_canvas_background(
            '#include "third_party/blink/renderer/core/frame/local_frame.h"\n'
            '  PhysicalRect background_rect(BackgroundRect());')
        self.assertIn("controls.BottomMinHeight() == controls.BottomHeight()", canvas)
        self.assertIn("LayoutUnit::FromFloatCeil(controls.BottomMinHeight() / minimum)", canvas)
        self.assertNotIn("SetScrollOffset", canvas)
        layer = apply_source.patch_layer_tree("    outer_clip_node->clip.set_height(adjusted_container_height);")
        self.assertIn("outer_clip_node->clip.set_y(-top)", layer)
        self.assertIn("bottom_content_offset / min_page_scale_factor()", layer)

    def test_backdrop_reads_only_the_requested_visible_strip(self):
        target = ('#include "chrome/browser/android/compositor/tab_content_manager.h"\n'
                  'static jni_zero::JniUniquePtr<TabContentManager> JNI_TabContentManager_Init(')
        source = apply_source.patch_edge_native(target)
        self.assertIn("GetPhysicalBackingSize()", source)
        self.assertIn("GetRwhv(contents)", source)
        self.assertIn("IsSurfaceAvailableForCopy", source)
        self.assertIn("strip, gfx::Size(width, height)", source)
        self.assertIn("width * height > 1610000", source)
        self.assertIn("depth < 0 ? 0 : size.height() - band", source)
        self.assertIn("depth < -8192", source)
        self.assertIn("depth == -1 && !cover", source)
        self.assertNotIn("thumbnail_cache_", source)
        self.assertNotIn("WriteFile", source)

    def test_lifecycle_reuses_upstream_implementations(self):
        names = ("dispatchPreInflationStartup", "dispatchOnInflationComplete",
                 "dispatchPostInflationStartup", "onCreateWithNative",
                 "dispatchNativeInitializationFinished", "dispatchOnStartWithNative",
                 "dispatchOnResumeWithNative", "dispatchOnPauseWithNative", "dispatchOnStopWithNative",
                 "dispatchOnActivityResultWithNative", "dispatchOnWindowFocusChanged",
                 "dispatchOnConfigurationChanged", "dispatchOnUserLeaveHint",
                 "dispatchOnTopResumedActivityChanged", "dispatchOnTopResumedActivityChangedWithNative")
        source = "".join(f"    void {name}() {{ passToListeners(); }}\n" for name in names)
        source += "    void dispatchOnSaveInstanceState(Bundle outBundle) {}"
        result = apply_source.patch_lifecycle(source)
        self.assertEqual(result.replace("public void ", "void "), source)
        self.assertEqual(result.count("public void "), len(names) + 1)

    def test_page_menu_keeps_profile_requirements(self):
        guard = "&& !ForcedSigninStatusProvider.getForProfile(profile).isForcedSigninShowing();"
        result = apply_source.patch_page_actions(
            "        return FirstRunStatus.getFirstRunFlowComplete()\n                " + guard)
        self.assertIn("mContext instanceof silverpoetry.rainium.source.RainiumActivity", result)
        self.assertIn("|| FirstRunStatus.getFirstRunFlowComplete())", result)
        self.assertTrue(result.endswith(guard))
        self.assertNotIn("FirstRunStatus.set", result)

    def test_save_image_does_not_change_link_save_as(self):
        src = """#include "net/traffic_annotation/network_traffic_annotation.h"
  dl_params->set_prompt(
      base::FeatureList::IsEnabled(
          download::features::kEnableDownloadSaveAsContextMenu) ||
      base::android::device_info::is_desktop());"""
        result = apply_source.patch_media_save(src)
        self.assertIn("is_media && params.media_type == blink::mojom::ContextMenuDataMediaType::kImage", result)
        self.assertIn("!save_image &&", result)
        self.assertIn("kEnableDownloadSaveAsContextMenu", result)
        self.assertIn("device_info::is_desktop()", result)

    def test_patch_drift_fails_closed(self):
        for text in ("", "anchor anchor"):
            with self.assertRaises(ValueError):
                once(text, "anchor", "replacement")
        for patch in (patch_activity, patch_manifest, patch_controls, patch_scene, patch_bottom):
            with self.assertRaises(ValueError):
                patch("unexpected upstream version")

    def test_return_intents_require_trusted_origin_and_reuse_a_single_token(self):
        def factory(name):
            return f"""    public static Intent createTrustedBring{name}ToFrontIntent(int id) {{
        Intent intent = new Intent(context, ChromeLauncherActivity.class);
        IntentUtils.addTrustedIntentExtras(intent);
        return intent;
    }}
"""
        src = factory("Tab") + factory("TabGroup")
        patched = apply_source.patch_resume_intents(src)
        self.assertNotIn("ChromeLauncherActivity.class", patched)
        for marker in (".RESUME_TAB", "RainiumActivity", "FLAG_ACTIVITY_SINGLE_TOP",
                       "IntentUtils.addTrustedIntentExtras(intent)"):
            self.assertEqual(patched.count(marker), 2)
        with self.assertRaises(ValueError):
            apply_source.patch_resume_intents(src.replace("IntentUtils.addTrustedIntentExtras(intent);", "", 1))
        controller = apply_source.patch_session_activity("""
    @VisibleForTesting public @Nullable MediaSessionCompat mMediaSession;
        mMediaNotificationInfo = mediaNotificationInfo;
        if (mMediaNotificationInfo.contentIntent != null) {
            mNotificationBuilder.setContentIntent(oldToken);
        }
        if (mMediaSession == null) mMediaSession = createMediaSession();
            mMediaSession.setCallback(null);
""")
        self.assertEqual(controller.count("PendingIntentProvider.getActivity("), 1)
        for marker in ("mediaNotificationInfo.instanceId", "getPendingIntentMutabilityFlag(false)",
                       "setContentIntent(mResumeTab)", "mResumeTab.getPendingIntent()",
                       "mMediaSession.setSessionActivity(null)"):
            self.assertIn(marker, controller)

    def test_optional_cast_does_not_post_a_play_services_notification(self):
        original = """        if (googleApiAvailabilityResult != ConnectionResult.SUCCESS) {
            GoogleApiAvailability.getInstance()
                    .showErrorNotification(
                            ContextUtils.getApplicationContext(), googleApiAvailabilityResult);
            return router;
        }
        router.addMediaRouteProvider(CafMediaRouteProvider.create(router));
        router.addMediaRouteProvider(CafRemotingMediaRouteProvider.create(router));"""
        patched = apply_source.patch_media_router(original)
        self.assertNotIn("showErrorNotification", patched)
        self.assertIn("googleApiAvailabilityResult != ConnectionResult.SUCCESS", patched)
        self.assertLess(patched.index("return router;"), patched.index("router.addMediaRouteProvider"))
        self.assertEqual(patched.count("router.addMediaRouteProvider"), 2)
        with self.assertRaises(ValueError):
            apply_source.patch_media_router(original + original)

    def test_web_and_native_playback_have_one_android_session_owner(self):
        from package_ui import ROOT
        patched = apply_source.patch_player_ownership("""
    @VisibleForTesting
    MediaSessionTabHelper(Tab tab) {
        ChromeMediaNotificationManager.show(notificationInfo);
    public void hideMediaNotification() {
        if (mTab == null) return; // Return early if onDestroy was already called.

        MediaNotificationManager.hide(mTab.getId(), R.id.media_playback_notification);
""")
        self.assertIn("mNativePlayback != null ? mNativePlayback : mPagePlayback", patched)
        self.assertEqual(patched.count("ChromeMediaNotificationManager.show("), 1)
        self.assertEqual(patched.count("MediaNotificationManager.hide("), 1)
        self.assertNotIn("hideMediaNotification();", patched)
        self.assertNotIn("setRainiumPlayerActive", patched)
        window = ROOT / "shell/src/main/java/silverpoetry/rainium/window"
        for file in window.glob("*.kt"):
            self.assertNotIn("import android.media.session.MediaSession", file.read_text(encoding="utf-8"))
        overlay = (window / "DocumentPlayerOverlay.kt").read_text(encoding="utf-8")
        self.assertNotIn("SystemPlayback(", overlay)
        self.assertIn("repeatOnLifecycle(Lifecycle.State.STARTED)", overlay)
        self.assertIn("!regular || !options[Option.BACKGROUND]", overlay)
        self.assertIn("Lifecycle.Event.ON_STOP) playback.setPlaying(false)", overlay)
        self.assertLess(overlay.index("request(Operation.OPEN)"), overlay.index("lifecycle.repeatOnLifecycle("))

    def test_only_the_playing_regular_document_keeps_its_output_on_stop(self):
        from package_ui import ROOT
        engine = ROOT / "engine/chromium/src/main/java/silverpoetry/rainium/chromium"
        viewport = (engine / "SourceViewport.kt").read_text(encoding="utf-8")
        media = (engine / "SourceMedia.kt").read_text(encoding="utf-8")
        source = ROOT / "tools/chromium_source"
        activity = (source / "RainiumActivity.java").read_text(encoding="utf-8")
        surface = (source / "VideoSurface.java").read_text(encoding="utf-8")
        self.assertIn("allowBackgroundMedia && state.selected?.mode == BrowsingMode.REGULAR", viewport)
        self.assertIn("playingOutput = layer.takeIf { frame?.paused == false }", media)
        self.assertIn("if (playingOutput === layer) playingOutput = null", media)
        self.assertIn("mPage == page && !mClosed && mAttached && !mTab.isOffTheRecord()", surface)
        self.assertNotIn("mSampling", surface)
        self.assertIn("sample != mSampleId", surface)
        self.assertIn("boundRevision == revision && surfaceRevision == revision", media)
        self.assertIn("mHost.presentsVideo(mAttached)", activity)
        self.assertIn("mediaStoppedPlaying(int id) { finishPlayback(); }", activity)
        self.assertIn("mPlayingDocument.observe(null)", activity)

    def test_embedded_window_omits_upstream_ui_and_preloading(self):
        header = "package org.chromium.chrome.browser;\n"
        tabbed, secondary, launcher, preload = apply_source.window_contracts(
            header + """    public static final String MAIN_LAUNCHER_ACTIVITY_NAME = "Main";
    private static final String TAG = "Old";
    void buildToolbar() {}""", header, header,
            '"org.chromium.chrome.browser.ChromeTabbedActivity$Preload"\n'
            '                                // Create a throwaway instance of ChromeTabbedActivity.\n'
            '                                old.newInstance();\n'
            '                            } catch (ReflectiveOperationException e)')
        for window in (tabbed, secondary, launcher):
            self.assertIn("public abstract class", window)
            self.assertNotIn("buildToolbar", window)
        self.assertIn("MAIN_LAUNCHER_ACTIVITY_NAME", tabbed)
        self.assertIn("silverpoetry.rainium.source.RainiumActivity", preload)
        self.assertNotIn("newInstance", preload)

    def test_activity_owns_one_window_across_resume(self):
        java = patch_activity("""
import java.util.function.Supplier;
    private @Nullable TabModelSelectorTabObserver mNavigationFinishedObserver;
        super.onResumeWithNative();
    public void onPauseWithNative() {
    public void onDestroyInternal() {
""")
        self.assertEqual(java.count("new ChromiumHost("), 1)
        self.assertIn("if (mRainiumHost == null)", java)
        self.assertIn("mRainiumHost.visible(false)", java)
        self.assertIn("mRainiumHost.visible(true)", java)
        self.assertEqual(java.count("mRainiumHost.destroy()"), 1)

    def test_exclusive_access_and_external_resume_are_owned_by_the_activity(self):
        java = apply_source.patch_window("""
public class ChromeTabbedActivity extends ChromeActivity implements PreAttachIntentObserver {
    public void onStopWithNative() {
                maybeHandleUrlIntent(intent);
""")
        self.assertLess(java.index("mRainiumLaunch.prepare"), java.index("super.onInitialLayoutInflationComplete()"))
        self.assertIn("getExclusiveAccessManager()", java)
        self.assertIn("access.exitExclusiveAccess()", java)
        self.assertIn("Intent.ACTION_VIEW.equals(intent.getAction())", java)
        self.assertIn("getDecorView().postOnAnimation", java)
        self.assertNotIn(".recreate()", java)
        self.assertIn("if (isFinishing() || isDestroyed()) return;", java)
        self.assertIn("if (maybeHandleUrlIntent(intent)) getLayoutManager().resumeExternalBrowsing();", java)
        self.assertIn("!isInPictureInPictureMode()", java)

    def test_phone_excludes_the_separate_upstream_bar_host(self):
        eligibility = patch_bottom("""
    public static boolean isBottomBarEligible(Context context) {
        return enabled;
    }
""")
        self.assertIn('"silverpoetry.rainium.source".equals(context.getPackageName())', eligibility)
        self.assertLess(eligibility.index("return false"), eligibility.index("return enabled"))

    def test_only_tabbed_windows_replace_native_bars(self):
        layout = patch_scene("""
    @Override
    public void addSceneOverlay(SceneOverlay overlay) {
""")
        self.assertIn("mExternalTopControls && isBrowserBar(overlay)", layout)
        self.assertIn("mSceneOverlays.removeIf(LayoutManagerImpl::isBrowserBar)", layout)
        self.assertNotIn("mSceneOverlays.clear()", layout)
        bars = patch_controls("""
    @Override
    public void setTopControlsHeight(int topControlsHeight, int topControlsMinHeight) {
    private boolean shouldShowAndroidControls() {
        if (mControlsPosition == controlsPosition) return;
""")
        self.assertIn("if (mExternalTopControls) return false", bars)
        self.assertIn("setTopControlsHeight(0, 0)", bars)

    def test_icon_aliases_are_separate_from_generated_resources(self):
        bundle = {}
        aliases = resources(bundle)
        targets = gn_targets(bundle, aliases).decode()
        alias_target = targets.split('android_library("rainium_aliases_java")')[1].split("}")[0]
        self.assertNotIn("resources_package", alias_target)
        self.assertIn('":rainium_icons_java"', alias_target)
        self.assertCountEqual(aliases, [
            f"aliases/silverpoetry/rainium/{module}/R.java"
            for module in ("design", "feature/search", "scanner", "window")
        ])
        for asset in ("scan", "gallery", "flash", "close"):
            self.assertIn(f"ui/res/drawable/rainium_scanner_scanner_{asset}.xml", bundle)
        for name in aliases:
            self.assertIn(name, alias_target)
            self.assertIn(b"public static final int ", bundle[name])
        launch = bundle["ui/res/values/rainium_window.xml"]
        self.assertNotIn(b"windowSplashScreen", launch)
        self.assertNotIn(b"TabbedMode", launch)
        self.assertIn(b"android:windowBackground", launch)
        self.assertIn(b"@bool/rainium_launch_dark_icons", launch)
        self.assertIn(b"#FAFBFD", bundle["ui/res/values/rainium_launch.xml"])
        self.assertIn(b"#101316", bundle["ui/res/values-night/rainium_launch.xml"])
        mark = bundle["ui/res/drawable/rainium_launch_mark.xml"]
        self.assertIn(b'android:inset="25%"', mark)
        launch = bundle["ui/res/values-v31/rainium_window.xml"]
        self.assertIn(b"windowSplashScreenBackground", launch)
        self.assertIn(b"@drawable/rainium_launch_mark", launch)
        self.assertIn(b'@drawable/ic_rainium_mark"', bundle["ui/res/drawable/rainium_launch_mark.xml"])
        icon = bundle["ui/res/mipmap-anydpi-v26/rainium_launcher.xml"]
        for mark in ("ic_rainium_mark", "ic_rainium_mark_mono"):
            self.assertIn(f'@drawable/{mark}"'.encode(), icon)
            drawable = bundle[f"ui/res/drawable/{mark}.xml"]
            self.assertIn(b'android:pivotX="54" android:pivotY="54"', drawable)
            self.assertIn(b'android:scaleX="0.91" android:scaleY="0.91"', drawable)
        self.assertNotIn(b"TabbedMode", launch)
        data = archive(bundle)
        self.assertEqual(data, archive(dict(reversed(list(bundle.items())))))
        with ZipFile(BytesIO(data)) as z:
            self.assertIsNone(z.testzip())
            self.assertIn("ui/res/drawable/rainium_window_ic_history.xml", z.namelist())

    def test_private_start_restore_toggle_site_desktop_and_download_recovery_contracts(self):
        from package_ui import ROOT
        source = ROOT / "tools/chromium_source"
        activity = (source / "RainiumActivity.java").read_text(encoding="utf-8")
        host = (source / "ChromiumHost.java").read_text(encoding="utf-8")
        session = (source / "NativeSession.java").read_text(encoding="utf-8")
        settings = (source / "SourceSettings.java").read_text(encoding="utf-8")
        downloads = (source / "SourceDownloads.java").read_text(encoding="utf-8")
        actions = (ROOT / "shell/src/main/java/silverpoetry/rainium/window/BrowserActions.kt").read_text(encoding="utf-8")
        self.assertIn("SourceWindow.Companion.shouldStartPrivate(this)", activity)
        self.assertIn("SourceWindow.Companion.clearPrivateStart(this)", activity)
        self.assertIn("if (reopenPrivate) open(true, true);", host)
        self.assertLess(host.index("closeTabs("), host.index("if (reopenPrivate) open(true, true);"))
        self.assertIn("void setEnabled(boolean enabled)", session)
        self.assertIn("if (!enabled) {\n            clear();", session)
        self.assertIn("WebsitePreferenceBridge.toDomainWildcardPattern(url.getSpec())", settings)
        self.assertIn("case DESKTOP -> ContentSettingsType.REQUEST_DESKTOP_SITE;", settings)
        self.assertIn("mSettings.setSiteDesktop(tab.getProfile(), tab.getUrl()", host)
        desktop_fn = actions.split("internal fun desktop(", 1)[1].split("internal fun icon(", 1)[0]
        self.assertNotIn("options.set(Option.DESKTOP", desktop_fn)
        self.assertIn("case OfflineItemState.PENDING, OfflineItemState.PAUSED -> DownloadPhase.PAUSED;", downloads)
        self.assertIn("DownloadIssue.WAITING_WIFI", downloads)
        self.assertIn("FailState.SERVER_NO_RANGE -> DownloadIssue.NO_RANGE;", downloads)


if __name__ == "__main__":
    unittest.main()
