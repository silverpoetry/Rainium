# 发布签名与校验

[返回首页](../README.md) · [安装说明](installation.md) · [源码构建](build.md)

## 公开版身份

| 项目 | 值 |
|---|---|
| 应用 ID | `silverpoetry.rainium.browser` |
| 发布证书 | `CN=Rainium Release, OU=Open Source, O=silverpoetry, C=CN` |
| 证书 SHA-256 | `e348a44da109d80f26db58efd7ce093763778efb760777cb0be65582f52d656b` |
| 当前预览版 | [v0.1.0-preview.5](https://github.com/silverpoetry/Rainium/releases/tag/v0.1.0-preview.5) |
| 内核版本 | Chromium 159.0.8154.112 |

Git 标签记录 Rainium 的发布版本。Android 应用版本名沿用 Chromium 的构建版本。首次安装前可从本页核对证书，更新时应沿用相同的签名身份。

## 验证下载

下载 APK 和 Release 中同名的校验文件，放在同一目录。以下示例使用 Android SDK Build Tools 的 [apksigner](https://developer.android.com/tools/apksigner)。

```bash
sha256sum -c Rainium-v0.1.0-preview.5-arm64-v8a.apk.sha256
apksigner verify --verbose --print-certs Rainium-v0.1.0-preview.5-arm64-v8a.apk
```

Windows 下用 PowerShell 比对文件摘要。

```powershell
$apk = 'Rainium-v0.1.0-preview.5-arm64-v8a.apk'
$expected = (Get-Content "$apk.sha256" -First 1).Split(' ')[0]
(Get-FileHash -Algorithm SHA256 $apk).Hash -eq $expected
apksigner.bat verify --verbose --print-certs $apk
```

确认签名验证通过，签名者只有一个，且 `certificate SHA-256 digest` 与本页相同。校验文件用于发现下载损坏，签名者指纹用来核对发布身份。

## 维护者发布流程

1. 冻结 Rainium 源码和 Chromium 修订，检查依赖、声明、构建参数和清单。公开版、设备开发版和验证版使用各自的应用 ID。
2. 按[构建指南](build.md)生成 `public` 目标。GN 给出的开发签名只供构建验证。使用独立保管的发行密钥签署另一个输出文件。私钥不在仓库、GitHub Actions 或上游源码树中。
3. 运行 `apksigner verify`、`zipalign -c -P 16 4`，核对清单、内嵌许可、原生库及整包 SHA-256。在隔离环境验证普通和无痕模式、扩展、网页导航与视频。
4. 在通过检查的提交打标签。发布同一版本的 APK、SHA-256、构建记录和示例扩展。下载回读，核对摘要和标签指向。修订另发版本。

仓库 CI 负责 Android 模块和接入工具检查。完整的 Chromium 原生编译与签名在发布环境中独立完成。

[发布验证工作流](../.github/workflows/verify-release.yml)会在 GitHub 发布后下载实际附件，核对标签、签名、文件摘要、内嵌声明和原生库。也可在安装 Android SDK Build Tools 并将其加入 PATH 后运行以下命令，目录应包含全部五个附件。

```bash
python3 -B tools/verify_release.py ./release v0.1.0-preview.5 "$(git rev-parse v0.1.0-preview.5^{commit})"
```
