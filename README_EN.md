# Rainium

![Rainium Android Browser](docs/assets/cover.png)

[简体中文](README.md) · [Releases](https://github.com/silverpoetry/Rainium/releases) · [Build guide (中文)](docs/build.md) · [Security](SECURITY.md)

Rainium is an Android browser for phones and tablets. It pairs Chromium extensions and a video player with floating controls designed for one-handed browsing. The home page shows a clock, search and your shortcuts, without a news feed. The interface is primarily in Simplified Chinese.

<a id="download"></a>

**[Download the latest ARM64 build](https://github.com/silverpoetry/Rainium/releases/download/v0.1.0-preview.11/Rainium-v0.1.0-preview.11-arm64-v8a.apk)** · [Release notes and checksums](https://github.com/silverpoetry/Rainium/releases/tag/v0.1.0-preview.11)

## On a phone

| Home | Page actions | Private tab |
| :---: | :---: | :---: |
| ![Phone home](docs/assets/phone-home.png) | ![Customizable menu](docs/assets/phone-menu.png) | ![Private home](docs/assets/phone-private.png) |

Swipe across the floating address bar to switch tabs. Choose which actions appear in the menu, and collapse the toolbar while reading.

## On a tablet

![Rain at dusk and floating controls on a tablet](docs/assets/tablet-home.png)

Use a top tab strip on wide windows and a compact layout in split screen. The layout choices are stored separately.

| Manifest V3 extension | Video player |
| :---: | :---: |
| ![Paper reader and typography controls](docs/assets/tablet-paper-large.png) | ![Video controls](docs/assets/tablet-player.png) |

In Settings, open the extension manager and tap an extension to adjust its site access, revoke optional permissions or allow user scripts. You can also install a signed CRX from the file picker or the Downloads list. Use its developer tools to load an unpacked extension in a regular tab. [Paper](examples/paper) ships enabled. Open it from the main menu to read an article or a text selection and adjust typography and colors. Paper 2.1 handles short posts and uses Mozilla Readability on less structured pages. It keeps links, lists, tables and code. Tap a picture to request it from its source. Extension compatibility varies. For supported web videos, use the floating controls to switch to the player. Protected media and some live streams may require the website's own player.

In private tabs, bookmarks, saved history and home shortcuts can be hidden individually. Private access for extensions is off by default. Allow or block an extension in its details. Changing the default in privacy settings only affects extensions that follow it.

Regular and private tabs have separate vector scenes. Captured on a physical phone in portrait and a tablet in landscape at native resolution. Screenshots start below the system status bar, except for the full-screen video player. Home shortcuts were added for these screenshots and are not preinstalled. A local demo site serves the article and silent clip. The reader is the bundled Paper extension.

## Install and build

The preview requires **Android 10+ on ARM64**. It ships with Chromium. The public package is `silverpoetry.rainium.browser`. Development builds have separate profiles. Keep your previous installation until you have verified your data. [Verify the signing certificate](docs/release-signing.md) before installing updates.

Gradle builds the UI preview and unit tests. Building the browser requires a pinned Chromium checkout on Linux and GN. Follow the [build guide](docs/build.md) and run `python3 -B tools/chromium_source/build_browser.py --variant public -j 8` from the Rainium checkout after setup.

## License

Rainium's original work is source-available under [MITNC-1.0 (No Claude)](LICENSE), which excludes specific parties. Chromium and other dependencies retain their respective licenses. See [third-party notices](THIRD_PARTY_NOTICES.md).
