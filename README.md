# Redmi-iPhone-Link

小米互联保活 · iPhone 通话接力 · 红米系统自动录音

- **互联保活**　两台手机断开后重新靠近，红米会自动尝试重连蓝牙，帮助恢复小米互联的电话和通知同步。
- **在红米上接打电话**　iPhone 来电可直接在红米上接听。用 iPhone 拨号时，附近的红米会亮屏显示通话界面。对方接通后，在 iPhone 点「音频 → 红米」，就能用红米听和说。
- **系统自动录音**　提前在红米「电话」里开启「自动录音」。通话转到红米后，由红米系统按设置录音。声音留在 iPhone 时，红米无法录下完整的双向通话。

**0.3.3 Beta** 缩短了接通后等待转接的时间。

## 安装

仅适配 **REDMI K100 Pro Max**（澎湃 OS `4.0.9.0.XGNCNXM`）和 **iPhone 17 Pro Max**。先完成小米互联配对并开启通知同步。

1. **互联保活**　用 KernelSU 安装 [主模块 ZIP](https://github.com/Sempron0720/Redmi-iPhone-Link/releases/download/v0.3.3-beta/Redmi-iPhone-Link-v0.3.3-beta.zip)。
2. **通话接力**　另装 [同版 LSPosed 插件 APK](https://github.com/Sempron0720/Redmi-iPhone-Link/releases/download/v0.3.3-beta/Redmi-iPhone-Link-LSPosed-v0.3.3-beta.apk)，作用域只选「蓝牙」`com.android.bluetooth`。
3. 重启红米并解锁，在模块 WebUI 选「自动保连」。需要接力时再开启「手动通话接力」，等页面显示「通话控制已连接」。

[下载 0.3.3 Beta](https://github.com/Sempron0720/Redmi-iPhone-Link/releases/tag/v0.3.3-beta) · [使用与回退](使用说明.md) · [构建与测试](BUILD.md) · Zak
