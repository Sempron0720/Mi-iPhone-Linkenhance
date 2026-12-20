# Redmi-iPhone-Link 0.3.3 的构建与验证

源码包只含两个组件的源文件、资源、构建脚本、测试和说明。工作目录为解压后的 Redmi-iPhone-Link。构建工具放在包外，以下变量请使用绝对路径。本次使用 Java 17、Eclipse ECJ 3.38.0、D8 8.13.25、Android SDK Platform 36、Build Tools 36.0.0、传统 Xposed API 82、Python 3、zip 和 POSIX sh。把 ECJ 和 R8 的 JAR 放入 RELAY_TOOLS 目录，命名为 ecj.jar、r8.jar。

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
python3 -B test/plugin.py
sh plugin/build.sh
python3 -B pack.py
```

主模块和源码包写入 ../outputs。stub 下的声明仅用于编译，不写入设备 DEX。插件的未签名包位于 build/apk/aligned.apk。若要自行签名，先设置 ZAK_KEYSTORE 与 ZAK_PASSWORD_FILE 指向自己的单密钥库与口令文件，然后再执行 sh plugin/build.sh 和 python3 -B pack.py。构建会调用 [apksigner](https://developer.android.com/tools/apksigner) 验签。私钥和口令没有包含在源码中。不同签名的安装包不能直接覆盖本次插件。

test/run.py 模拟监督脚本，test/voice.py 在主机替换系统时钟和设置存取，模拟通话请求、超时及失效。test/plugin.py 替换厂商包校验为测试夹具，模拟 [Xposed 方法回调](https://api.xposed.info/reference/de/robv/android/xposed/XC_MethodHook.html) 及异常后还原。模拟测试不能验证真实设备的进程注入或音频。

可选界面测试需要 Node、Playwright 和 Chrome，设置 BROWSER_PATH 后执行 node test/ui.cjs。可选设备测试需要一台已授权的 songyuan，指定 ADB 路径并执行 python3 -B test/device.py。该脚本临时使用 shell 身份进行只观察、复检、暂停和恢复，不安装模块。测试完成会清理自己的临时文件。

## 设计边界

- 监督进程由 KernelSU 启动，蓝牙工作进程使用 UID 2000。自动保连通过低功耗蓝牙自动连接请求辅助原生服务，不读取特征值，不修改配对或系统蓝牙连接策略。连接状态取自红米本地。设备名称和系统输出格式均有机型依赖。
- 预连通话控制和转接仅在手动选项启用后运行。只对单路、已接通、由 iPhone 拨出的电话生成短期许可。通过系统全局设置 zak_link_manual_ticket_v3 存放启动计数、单调时间与临时通话 UUID 摘要，单次有效期 60 秒，持续通话期间约 35 秒续期。正常结束后清理，异常退出时靠时限、启动计数和通话标识共同限制。按键用独立的本次随机标识，过期丢弃。
- 插件限定系统蓝牙包、UID、设备与系统版本，要求目标 Bluetooth.apk 的 SHA-256 为 `63c452dc15a76bf49c874ee390c012aa482883461a01cd2c7442854b6326fe0c`。在 Connected.processMessage 对单个音频事件的处理过程中，只有系统已允许音频路由且本次许可匹配时才临时置位 mAcceptCall，返回后还原。不会发送接听、挂断、录音或强制断开命令。未修改系统文件。
- 根据本机蓝牙组件，Connected 收到由 iPhone 接通的事件后可能保留 mCallActive，后续事件在该值为真时跳过正常的通话列表查询。0.3.3 在 SystemClock.elapsedRealtime 上检查专用的 zak_link_setup_v31 待机标记。它只含启动计数与时间，空闲且通话控制在线时写入，每约 180 秒续期，240 秒失效。它不授予转接音频权限。暂停或退出时尝试清除，掉电或异常退出由启动计数和有效期限制。
- 只有目标机发出新的拨号事件、原消息已正常处理、mCallActive 为真、没有接听和三方通话标记、音频空闲且允许路由、两份通话列表都为空、没有待处理的查询时才补发一条 QUERY_CURRENT_CALLS。对重复的拨号事件在 4 秒内去重。不会修改 mCallActive。默认仅发起蓝牙保连。手动模式下，拨号和振铃阶段每 150 毫秒复检一次，发现已接通后最少等待 110 毫秒并复核状态，随后才允许手动转接。这个时间不包含系统上报和 WebUI 的刷新延迟。
- 与系统对照时可用 adb logcat -d -s Redmi-iPhone-Link:I 读取状态。ready 表示适配已加载，setup_native 表示走原生流程，setup_query_once 表示补发了查询，setup_busy 表示未满足条件，route_too_early_or_disabled 和 route_ticket_mismatch 表示没有匹配的当前通话许可，route_permitted 和 route_restored 表示本次处理期间已临时放行并还原。是否有实际声音仍需双方确认。
- 0.3.0 实机测试中，首次选择红米时系统拒绝音频并在 16 毫秒内断开。临时许可的设置变更通知晚 142 毫秒出现，通知时间不等于实际写入时间。另一通只有拨号、接通、挂断事件，没有通话详情。0.3.1 已连续两通验证从 iPhone 手动选择红米可以双向通话。两次详情查询都走原生路径，补查分支仅做过模拟测试。0.3.2 统一产品名称和日志标签，保留内部模块 ID、应用包名与通信协议。

## 0.3.3 提前刷新

0.3.2 两组四通的两端转接和连续拨号补查均已验证。0.3.3 在单路拨号和振铃期间保留仅供查询的待机标记。收到 CALL=1 时，如果当前列表仍是一通已核对设备的拨号或振铃、没有处理中命令、没有部分更新、无系统语音占用且系统允许音频路由，才发出一次原生 QUERY_CURRENT_CALLS，由原状态机合并延迟查询。同一通话 UUID 去重。查询标记不具备音频授权能力，进入已接通状态后清除。遇到冲突或异常保留系统原有时序。early_query_once 表示已提前查询，early_busy 表示原请求处理中。等待接通时，前台 WebUI 将检查间隔缩短为 300 毫秒。


## 实机回归

在同一组设备上，0.3.3 第一通全程用 iPhone，第二通红米补查后正常弹出通话界面，从 iPhone「音频」手选一次红米，双向声音清晰。第二通从收到接通信号到红米建立语音通道约 0.81 秒，包含手选的时间。

| 版本 | 通话样本 | 平均准备时间 | 范围 |
| --- | ---: | ---: | ---: |
| 0.3.2 | 4 通 | 2.07 秒 | 1.59～2.31 秒 |
| 0.3.3 | 2 通 | 0.34 秒 | 0.30～0.38 秒 |

用红米收到的蓝牙接通信号到系统发出转接许可变更通知的间隔估算准备时间。这次平均缩短约 84%。这个指标不代表点击后听到声音的延迟，样本也只来自一组设备。

0.3.3 两通均看到 early_query_once。从 CALL=1 到 CURRENT_CALLS 首次显示该通为 ACTIVE 分别为 125 和 59 毫秒。到系统发出许可变更通知分别为 379 和 301 毫秒。第二通同时触发了 setup_query_once。计时只需事件类别及时间，反馈时请勿上传完整日志或个人数据。
