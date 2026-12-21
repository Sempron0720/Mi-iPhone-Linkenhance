# Mi-iPhone-Linkenhance

**小米互联保活 · iPhone 通话接力 · 小米系统自动录音**

Sempron闪龙 · 0.5.2 Beta

[下载 KernelSU 主模块 ZIP](https://github.com/Sempron0720/Mi-iPhone-Linkenhance/releases/download/v0.5.2-beta/Mi-iPhone-Linkenhance-v0.5.2-beta.zip) · [下载 LSPosed 插件 APK](https://github.com/Sempron0720/Mi-iPhone-Linkenhance/releases/download/v0.5.2-beta/Mi-iPhone-Linkenhance-LSPosed-v0.5.2-beta.apk) · [发布说明与校验文件](https://github.com/Sempron0720/Mi-iPhone-Linkenhance/releases/tag/v0.5.2-beta)

- **互联保活**　两台手机重新靠近时，自动尝试回连，帮助小米互联恢复电话和通知同步。
- **通话接力**　附近的小米或 REDMI 可以接听 iPhone 来电。开启手动接力后，用 iPhone 拨号，小米或 REDMI 可以亮屏显示通话界面。接通后在 iPhone 的「音频」中选择这台手机，或在模块 WebUI 点「转到本机」。
- **系统自动录音**　提前在小米或 REDMI 的「电话」里开启自动录音，转接后由系统录下双方声音。声音留在 iPhone 时，小米端无法完整录音。录音前请征得通话双方同意。

## 0.5.2 Beta

- 由 KernelSU 服务写入并核验接力标记，解决部分系统拒绝写入导致的待机失败。
- 系统未列出通话服务时，自动核验蓝牙通话接口。WebUI 显示检测结果和近期异常。
- 相比 0.4.2，接力按本机接口判断兼容性，拨号补查和接通提速分别启用。重新配对后可按提示手动恢复通话连接。

## 安装与升级

适用于原生支持小米互联通话流转的澎湃 OS 4 小米及 REDMI 手机。先完成互联配对，开启电话和通知同步。

1. **仅保活**　在 KernelSU 安装主模块 ZIP，重启解锁后在 WebUI 选择「自动保连」。请勿刷入 GitHub 自动生成的 Source code 压缩包。
2. **手动接力**　另装同版本 APK，在 LSPosed 启用插件，作用域只选「蓝牙」`com.android.bluetooth`。升级时同时覆盖安装 ZIP 和 APK，重启一次后重新开启「手动通话接力」。需要 Android API 36 或 37，接口不兼容时仅保活。

## 实测设备组合

| 小米或 REDMI | 澎湃 OS | iPhone | iOS | 验证情况 |
| --- | --- | --- | --- | --- |
| 小米 17 Max | 4.0.3 | iPhone 14 Pro Max | 16.3.1 | 0.5.2 Beta 实测通过 |
| REDMI K100 Pro Max | 4.0.9 | iPhone 17 Pro Max | 27.3 | 已实测接力及双向录音，0.5.2 已核验通话接口 |

[使用与回退](使用说明.md) · [构建与测试](BUILD.md) · [历史版本](https://github.com/Sempron0720/Mi-iPhone-Linkenhance/releases)
