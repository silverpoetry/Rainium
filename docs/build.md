# 构建 Rainium

Rainium 的界面和 Chromium 接入改动随同一份源码发布。**完整浏览器由 GN 生成一个 ARM64 APK**，内含 Kotlin 界面、网页引擎、扩展和播放器。设备无需另装内核。想改界面、运行单元测试时可以只走 Gradle。

| 目标 | 包名 | 用途 |
| --- | --- | --- |
| Gradle `:app:assembleDebug` | `silverpoetry.rainium.foundation` | 验证基础界面和搜索设置，不加载网页 |
| GN `device-review` | `silverpoetry.rainium.review` | 独立数据目录，建议本地调试用 |
| GN `public` | `silverpoetry.rainium.browser` | 对应公开发行版，原生库在安装时解压 |

## 先验证界面和构建工具

安装 JDK 21、Python 3.11+、Android SDK Platform 37.2 和 Build Tools 37.0.0，设置 `JAVA_HOME`、`ANDROID_HOME`。首次运行需联网获取 Gradle 和依赖。隔离截图测试工具依赖 Pillow，运行测试前可在虚拟环境中执行 `python3 -m pip install Pillow`。在 Rainium 仓库根目录执行以下命令，Windows 可将 `./gradlew` 换为 `gradlew.bat`，将 `python3` 换为 `python`。

```sh
./gradlew --console=plain testDebugUnitTest :app:assembleDebug
python3 -B tools/check_source.py
python3 -B tools/test_check_source.py
python3 -B tools/chromium_lab/test_lab.py
python3 -B tools/chromium_source/test_source.py
python3 -B tools/chromium_source/test_notices.py
python3 -B tools/chromium_source/test_build_browser.py
python3 -B tools/chromium_source/build_browser.py --variant public --print-args
```

`check_source.py` 读取 Git 索引。使用 Git 克隆的仓库运行这项检查。最后一条命令只显示 GN 参数，方便核对架构和打包配置。

## 准备 Chromium 源码

使用 Linux x86-64 的独立构建环境，建议把源码和编译输出放到有充足剩余空间的本地 SSD。先阅读 [Chromium Android 构建指南](https://chromium.googlesource.com/chromium/src/+/main/docs/android_build_instructions.md)。Rainium 还需要 OverlayFS、`mount`、`readelf`、`sha256sum` 和上述 Gradle 环境。Windows 用户可在具备这些条件的 Linux 虚拟机中完成这一步。

| 输入 | 固定版本 |
| --- | --- |
| Chromium 159.0.8154.112 | [`320e043c27115e490236803d38a3bac84239eff5`](https://chromium.googlesource.com/chromium/src/+/320e043c27115e490236803d38a3bac84239eff5) |
| depot_tools | [`f16280dcfa3b87960a46ddd57f019f0f6a66c683`](https://chromium.googlesource.com/chromium/tools/depot_tools/+/f16280dcfa3b87960a46ddd57f019f0f6a66c683) |
| Chromium `DEPS` SHA-256 | `2a585ee0d898b23218933f253fcd25f1910466e1b53921ac36c695dfdf00db9e` |

### 一次性检出

以下命令在同一 Bash 会话中运行，从 Rainium 仓库根开始。把仓库放在 `/work/chromium` 之外。挂载检查要求 Chromium 源码位于 `/work/chromium/src`。请在新环境操作，已经有对应检出和挂载的开发者可直接进入[增量构建](#增量构建)。

```bash
set -euo pipefail
export RAINIUM="$(pwd -P)"
export DEPOT_TOOLS_UPDATE=0
export REV=320e043c27115e490236803d38a3bac84239eff5
test ! -e /work/chromium
sudo install -d -o "$(id -u)" -g "$(id -g)" /work/chromium
cd /work/chromium
git clone https://chromium.googlesource.com/chromium/tools/depot_tools.git
git -C depot_tools checkout --detach f16280dcfa3b87960a46ddd57f019f0f6a66c683
export PATH="$PWD/depot_tools:$PATH"

cat > .gclient <<'EOF'
solutions = [{
  "name": "src",
  "url": "https://chromium.googlesource.com/chromium/src.git",
  "managed": False,
  "custom_deps": {},
  "custom_vars": {},
}]
target_os = ["android"]
EOF
git init src
git -C src remote add origin https://chromium.googlesource.com/chromium/src.git
git -C src fetch --depth=1 origin "$REV"
git -C src checkout --detach FETCH_HEAD
test "$(git -C src rev-parse HEAD)" = "$REV"
gclient sync --nohooks --no-history --revision "src@$REV"
cd src
build/install-build-deps.sh
gclient runhooks
cd ..
```

如需更新版本，先核对 [Chromium 历史版本指南](https://chromium.googlesource.com/chromium/src/+/main/docs/building_old_revisions.md)。修改版本时应同步复核依赖摘要、源码补丁和构建产物。

### 隔离源码修改

把检出目录绑定为只读下层，利用 OverlayFS 将补丁和输出保存在单独的上层。上层与工作目录应位于同一支持 OverlayFS 的文件系统。只在挂载时使用管理员权限。请保留这些目录，后续编译会复用它们。

```bash
set -euo pipefail
cd /work/chromium
mkdir -p lower upper work
sudo mount --bind "$PWD/src" "$PWD/lower"
sudo mount -o remount,bind,ro "$PWD/lower"
sudo mount -t overlay overlay \
  -o "lowerdir=$PWD/lower,upperdir=$PWD/upper,workdir=$PWD/work" "$PWD/src"
findmnt -M "$PWD/src" -t overlay
cd "$RAINIUM"
```

重启后应先用 `findmnt` 核对挂载状态。若两个挂载均已消失，复用原有目录执行上面的挂载步骤。不要重复检出或清空上层。需要卸载时，先停止所有构建并退出挂载目录，依次执行 `sudo umount /work/chromium/src` 和 `sudo umount /work/chromium/lower`。

## 增量构建

从 Rainium 仓库根运行[构建助手](../tools/chromium_source/build_browser.py)。以下示例使用 8 个并发任务，可按机器的内存和处理器调整。首次构建较长，建议先选择一种目标运行。

```bash
export PATH="/work/chromium/depot_tools:$PATH"
export DEPOT_TOOLS_UPDATE=0
python3 -B tools/chromium_source/build_browser.py --variant device-review -j 8
```

要生成公开包名的本地构建，运行以下命令。两种目标复用同一输出目录，切换前请另存需要保留的 APK。

```bash
python3 -B tools/chromium_source/build_browser.py --variant public -j 8
```

输出为 `/work/chromium/src/out/RainiumBrowser/apks/ChromePublic.apk`。构建助手不安装应用，也不会访问签名密钥。构建目录下的 `.rainium/` 保存本地日志、输入清单和增量状态。

1. 运行 [Gradle 输入任务](../tools/chromium_source/inputs.gradle)，收集本仓库模块与依赖。首次构建在尚未接入 Rainium 的 Chromium 上运行 `chrome_public_apk`，用 [class_index.py](../tools/chromium_source/class_index.py) 记录类名。此时生成的中间 APK 仅用于构建。
2. [package_ui.py](../tools/chromium_source/package_ui.py) 复核依赖、类名冲突和许可，生成 `source.zip`、`runtime.jar`、`libraries.jar`。这些文件来自本次源码和 Gradle 依赖。
3. [apply_source.py](../tools/chromium_source/apply_source.py) 核对原始文件和上次的 `overlay.sha256`，按当前变体写入 Java、GN、Blink 和其他补丁。它导入 [apply_sample.py](../tools/chromium_lab/apply_sample.py) 的公共检查和补丁函数，无需运行实验版安装脚本。
4. GN 和 Siso 增量构建完整 APK。助手检查包名、签名有效性、[许可正文](../tools/chromium_source/verify_notices.py)和[原生库来源](../tools/chromium_lab/native_inventory.py)，完成后打印 SHA-256。只在助手成功退出后使用产物。

一次只启动一个构建。运行中断时先查看终端和 `.rainium/gradle.log`，处理错误后用原命令重试。遇到摘要不匹配应核实工作树修改，保留上次有效清单。不要把本地日志、Gradle 缓存和编译目录提交到公开仓库。

## 签名与核验

**本地 GN 输出使用开发签名，禁止将其作为正式发行包上传。** 自建包可以使用自己的专用签名。不同签名的同包名应用不能直接互相覆盖。日常测试建议使用 `device-review` 以隔离数据。发行时还需核对上游声明、预构建依赖及所启用的媒体格式。当前参数包含 `proprietary_codecs` 和 `ffmpeg_branding="Chrome"`。

按 [Android 的 APK 签名说明](https://developer.android.com/tools/apksigner)保管私钥。以下命令用于刚刚成功构建的 `public` 目标。预先将 `RAINIUM_KEYSTORE` 设置为仓库之外的自有密钥库路径，将 `RAINIUM_KEY_ALIAS` 设置为密钥别名。按提示交互输入密码。

```bash
set -euo pipefail
cd /work/chromium/src
sdk=third_party/android_sdk/public/build-tools/37.0.0
apk=out/RainiumBrowser/apks/ChromePublic.apk
signed=out/RainiumBrowser/apks/Rainium-public-local.apk
test ! -e "$signed"
"$sdk/aapt2" dump badging "$apk" | grep -F "package: name='silverpoetry.rainium.browser'"
"$sdk/apksigner" sign --ks "$RAINIUM_KEYSTORE" --ks-key-alias "$RAINIUM_KEY_ALIAS" \
  --out "$signed" "$apk"
"$sdk/apksigner" verify --verbose --print-certs "$signed"
"$sdk/zipalign" -c -P 16 4 "$signed"
sha256sum "$signed"
```

签名后应再次核对应用 ID、证书指纹和 SHA-256。签名密钥不同会改变文件摘要。正式发布前还应分别验证普通及无痕窗口中的导航、下载、扩展和视频播放。

## 设备安装与启动对照

本机用 ADB 测启动时，先确认目标设备、包名和签名。下例用于更新已安装的同签名公开包，保留应用数据。将 `SERIAL` 设为该设备的 ADB 序列号。

```sh
adb -s "$SERIAL" install --no-incremental --no-streaming -r --user 0 "$signed"
adb -s "$SERIAL" shell pm art dump silverpoetry.rainium.browser
```

签名工具可能在 APK 旁生成 `.idsig`，支持增量安装的设备可能因此使用 IncFS。[ADB 的安装选项](https://developer.android.com/tools/adb#pm) 中 `--no-incremental` 可关闭这条路径。[Android ART 服务文档](https://android.googlesource.com/platform/art/+/android16-qpr2-release/libartservice/service/README.md) 说明增量安装会跳过安装时的 dexopt。这个选项只影响设备安装，GN 仍然复用原有编译输出。

在支持的系统上记录 `pm art dump` 的编译状态与原因。分别比较首次启动和后续冷启动，保持设备、窗口尺寸和启动入口一致。单独记录窗口显示、按钮响应和网页可用的时间。
