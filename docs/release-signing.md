# 发布签名与校验

[返回首页](../README.md) · [安装说明](installation.md) · [源码构建](build.md)

## 公开版身份

| 项目 | 值 |
|---|---|
| 应用 ID | `silverpoetry.rainium.browser` |
| 发布证书 | `CN=Rainium Release, OU=Open Source, O=silverpoetry, C=CN` |
| 证书 SHA-256 | `e348a44da109d80f26db58efd7ce093763778efb760777cb0be65582f52d656b` |
| 当前正式版 | [v1.0.0](https://github.com/silverpoetry/Rainium/releases/tag/v1.0.0) |
| 当前小修 | [1.0.0+1](https://github.com/silverpoetry/Rainium/releases/download/v1.0.0/Rainium-current-arm64-v8a.apk) · [SHA-256](https://github.com/silverpoetry/Rainium/releases/download/v1.0.0/Rainium-current-arm64-v8a.apk.sha256) |
| 内核版本 | Chromium 159.0.8154.112 |

前五个预览版的 Android 版本名都是 `159.0.8154.112`，版本号都是 `815411274`。区分这些安装包请核对各自 SHA-256。后续 Android 版本名对应 Rainium 版本，带 `+数字` 的是基于该标签的增量构建。首次安装前可从本页核对证书，更新时应沿用相同的签名身份。

## 验证下载

下载 APK 和 Release 中同名的校验文件，放在同一目录。以下命令使用小修包文件名。若验证首发包，请换成 `Rainium-v1.0.0-arm64-v8a.apk`。以下示例使用 Android SDK Build Tools 的 [apksigner](https://developer.android.com/tools/apksigner)。

```bash
sha256sum -c Rainium-current-arm64-v8a.apk.sha256
apksigner verify --verbose --print-certs Rainium-current-arm64-v8a.apk
```

Windows 下用 PowerShell 比对文件摘要。

```powershell
$apk = 'Rainium-current-arm64-v8a.apk'
$expected = (Get-Content "$apk.sha256" -First 1).Split(' ')[0]
(Get-FileHash -Algorithm SHA256 $apk).Hash -eq $expected
apksigner.bat verify --verbose --print-certs $apk
```

确认签名验证通过，签名者只有一个，且 `certificate SHA-256 digest` 与本页相同。校验文件用于发现下载损坏，签名者指纹用来核对发布身份。

## 维护者发布流程

1. 在 `RainiumRelease.kt` 中将 `BASE` 设为正式发布的 Git 标签，清空 `SUFFIX`，递增 `ANDROID_CODE`，超过此前所有同包名构建。开发期间保留上次发布的标签，用 `+数字` 标识增量构建。冻结 Rainium 源码和 Chromium 修订，检查依赖、声明、构建参数和清单。公开版、设备开发版和验证版使用各自的应用 ID。
2. 按[构建指南](build.md)生成 `public` 目标。GN 给出的开发签名只供构建验证。使用独立保管的发行密钥签署另一个输出文件。私钥不在仓库、GitHub Actions 或上游源码树中。
3. 运行 `apksigner verify`、`zipalign -c -P 16 4`，核对清单、内嵌许可、原生库及整包 SHA-256。在隔离环境验证普通和无痕模式、扩展、网页导航与视频。
4. 在通过检查的提交打标签。发布同一版本的 APK、SHA-256、构建记录和示例扩展。下载回读，核对摘要和标签指向。保留所有带版本名的原始附件。

GitHub 首页徽章和 [Latest](https://github.com/silverpoetry/Rainium/releases/latest) 指向推荐下载的公开版本。正式版本使用 v主版本.次版本.修订号 格式，如 `v1.0.0`。在 GitHub 发布为 Latest，关闭 Pre-release，然后核对公开列表、跳转地址和徽章。应用内按数字比较版本号，不依赖列表顺序。

### 持续更新小修

在下一个正式版本之前，小修沿用当前 Release。递增 `SUFFIX` 和 `ANDROID_CODE`，使用相同签名。每次先提交对应公开源码，按照上面的构建和验收流程核对安装包。在当前 Release 单独维护 `Rainium-current-arm64-v8a.apk`、同名 `.sha256`、`current-build-info.json` 和 `Rainium-Paper-current.zip`。中英文首页的下载按钮指向回读验证过的固定附件。在发布说明中标明小修的构建号、源码提交和校验文件。保留原始发布的版本标签、附件和校验文件，不为每次小修另发 Release。

[首页下载入口](https://github.com/silverpoetry/Rainium#download)长期有效。应用内自动检查以正式的版本标签为准，小修不会逐一弹出通知。

仓库 CI 负责 Android 模块和接入工具检查。完整的 Chromium 原生编译与签名在发布环境中独立完成。

[发布验证工作流](../.github/workflows/verify-release.yml)会在 GitHub 发布后下载实际附件，核对标签、签名、文件摘要、内嵌声明和原生库。也可在安装 Android SDK Build Tools 并将其加入 PATH 后运行以下命令，目录应包含全部五个附件。

```bash
python3 -B tools/verify_release.py ./release v1.0.0 "$(git rev-parse v1.0.0^{commit})"
```

在小修对应的源码提交下，下载上述四个固定附件后可独立验证小修包。使用构建记录里的源码提交，首发包的 SHA256SUMS 保持不变。

~~~bash
python3 -B tools/verify_release.py ./current v1.0.0 "$(git rev-parse HEAD)" --current
~~~
