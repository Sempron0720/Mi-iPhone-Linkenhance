# Mi-iPhone-Linkenhance

**小米互联保活 · iPhone 通话接力 · 小米系统自动录音**

Sempron闪龙 · 0.4.2 Beta

[下载 KernelSU 主模块 ZIP](https://github.com/Sempron0720/Mi-iPhone-Linkenhance/releases/download/v0.4.2-beta/Mi-iPhone-Linkenhance-v0.4.2-beta.zip) · [下载 LSPosed 插件 APK](https://github.com/Sempron0720/Mi-iPhone-Linkenhance/releases/download/v0.4.2-beta/Mi-iPhone-Linkenhance-LSPosed-v0.4.2-beta.apk) · [发布说明与校验文件](https://github.com/Sempron0720/Mi-iPhone-Linkenhance/releases/tag/v0.4.2-beta)

- **互联保活**　两台手机重新靠近时，自动尝试恢复低功耗蓝牙连接，帮助小米互联恢复电话和通知同步。
- **通话接力**　iPhone 来电可通过小米互联在小米或红米上接听。启用接力后，用 iPhone 拨号，附近的小米或红米可以亮屏显示通话界面。接通后在 iPhone 点「音频」选择这台手机，或在模块 WebUI 点「转到本机」。
- **系统自动录音**　先在小米或红米的「电话」里开启自动录音，切过来的通话由系统按设置录音。声音留在 iPhone 时，本机无法录下完整的双方声音。

## 0.4.2 Beta

面向原生支持小米互联通话流转的澎湃 OS 4 小米及 REDMI 手机。自动识别已配对的 iPhone，不再限定机型。本版缩短了蓝牙断线重连后，等待「通话控制已连接」的时间。

1. **保活**　完成小米互联配对并开启通知同步。在 KernelSU 安装 `Mi-iPhone-Linkenhance-v0.4.2-beta.zip`，重启解锁，在 WebUI 选择「自动保连」。
2. **接力**　蓝牙组件匹配时，选装 0.4.2 Beta 的 LSPosed 插件，作用域只选「蓝牙」`com.android.bluetooth`。重启解锁后开启「手动通话接力」。从旧版升级时，请同时覆盖安装 ZIP 和 APK，重启一次后重新开启接力。

**兼容范围**　不同机型需实测。当前仅核验过一种系统蓝牙组件，未匹配时只尝试保活。0.4.1 在 REDMI K100 Pro Max 与 iPhone 17 Pro Max 上验证了来电接听、手动转接和系统双向录音。0.4.2 只调整回连等待。

[使用与回退](使用说明.md) · [构建与测试](BUILD.md)
