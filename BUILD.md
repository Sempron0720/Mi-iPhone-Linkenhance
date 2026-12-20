# Mi-iPhone-Linkenhance 0.4.2 的构建与验证

作者 Sempron闪龙

主模块和 LSPosed 插件均为 0.4.2 Beta（versionCode 402）。打包时核对两个组件的版本信息。

源码包只含两个组件的源文件、资源、构建脚本、测试和说明。工作目录为解压后的 Mi-iPhone-Linkenhance。构建工具放在包外，以下变量请使用绝对路径。本次使用 Java 17、Eclipse ECJ 3.38.0、D8 8.13.25、Android SDK Platform 36、Build Tools 36.0.0、传统 Xposed API 82、Python 3、zip 和 POSIX sh。把 ECJ 和 R8 的 JAR 放入 RELAY_TOOLS 目录，命名为 ecj.jar、r8.jar。

```sh
export RELAY_TOOLS=/absolute/path/to/tools
export JRE_BIN=/absolute/path/to/jdk/bin
export RELAY_JAVA="$JRE_BIN/java"
export ANDROID_JAR=/absolute/path/to/sdk/platforms/android-36/android.jar
export BUILD_TOOLS=/absolute/path/to/sdk/build-tools/36.0.0
export XPOSED_API=/absolute/path/to/api-82.jar
sh build.sh
python3 -B test/run.py
python3 -B test/voice.py
python3 -B test/voice.py reconnect
python3 -B test/plugin.py
sh plugin/build.sh
python3 -B pack.py
```

主模块和源码包写入 ../outputs。stub 下的声明仅用于编译，不写入设备 DEX。插件的未签名包位于 build/apk/aligned.apk。若要自行签名，先设置 ZAK_KEYSTORE 与 ZAK_PASSWORD_FILE 指向自己的单密钥库与口令文件，然后再执行 sh plugin/build.sh 和 python3 -B pack.py。构建会调用 [apksigner](https://developer.android.com/tools/apksigner) 验签。私钥和口令没有包含在源码中。不同签名的安装包不能直接覆盖本次插件。

test/run.py 模拟监督脚本，test/voice.py 在主机替换系统时钟和设置存取，模拟通话请求、超时及失效。test/plugin.py 替换厂商包校验为测试夹具，模拟 [Xposed 方法回调](https://api.xposed.info/reference/de/robv/android/xposed/XC_MethodHook.html) 及异常后还原。模拟测试不能验证真实设备的进程注入或音频。

可选界面测试需要 Node、Playwright 和 Chrome，设置 BROWSER_PATH 后执行 node test/ui.cjs。可选设备测试需要一台已授权的小米或 REDMI 澎湃 OS 4 手机，指定 ADB 路径并执行 python3 -B test/device.py。该脚本临时使用 shell 身份进行只观察、复检、暂停和恢复，不安装模块。测试完成会清理自己的临时文件。

## 兼容性检测

- 安装和运行均核对品牌 Xiaomi 或 Redmi、版本号以 `OS4.` 开头、Android API 33～37。保活还要求存在小米互联服务、可用的蓝牙状态信息、启用的互联与通知同步，以及能确认通话空闲。安装成功不能证明设备已实测。
- 守护脚本以 KernelSU 权限启动。蓝牙工作进程降至 shell UID 2000，通过已有配对和缓存的蓝牙服务标识辨认目标。只用低功耗自动连接，不扫描、不读取特征值、不重新配对。核对小米服务持有者的完整或脱敏地址，同后缀冲突时暂停。最近 32 条记录只保存时间和状态词。
- 接力另要求 Android API 36 或 37、系统蓝牙包 `com.android.bluetooth`、UID 1002、APEX 路径和已验证的组件。当前清单仅含一种 Bluetooth.apk，SHA-256 为 `63c452dc15a76bf49c874ee390c012aa482883461a01cd2c7442854b6326fe0c`。主模块和插件分别核对。插件另外核对类、字段和事件常量。LSPosed 日志中 `Mi-iPhone-Linkenhance: v042 Bluetooth manual route adapter ready` 表示完成加载。
- 每次查询与转接许可都绑定启动计数、单调时间和目标设备，转接许可还绑定当前通话 UUID。系统临时标记只保存启动计数、时间和摘要。查询许可有效期 240 秒，音频许可 60 秒，持续通话中续期。接力沿用接通后提前刷新与连续通话补查。只在处理匹配的音频事件时临时调整接管标志，返回后恢复。不主动拨号、接听、挂断或启动录音。
- 为支持覆盖升级，沿用模块 ID `songyuan_relay`、插件包名 `zak.relay.manual` 和原签名。新旧版的通话许可互不通用。

## 回连计时

开启手动接力时，辅助蓝牙已连上且空闲但小米互联尚未接入，前 8 秒每 2 秒复查一次。只有实际发起 HFP 控制连接才进入 60 秒冷却。上次预检未通过时从 4 秒开始退避。确认新的互联会话后可提前重试一次，两次请求至少间隔 6 秒，提前重试后 60 秒内不再加速。

## 验证范围

REDMI K100 Pro Max，澎湃 OS 4.0.9.0.XGNCNXM，搭配 iPhone 17 Pro Max。0.4.1 已验证手动转接、保留 iPhone 音频、系统双向录音、蓝牙自动回连和来电接听。0.4.2 只验证回连，计时从小米互联重新持有低功耗蓝牙连接开始，到 HFP 已连接且接力待机标记有效为止。其他机型仍待实测。
