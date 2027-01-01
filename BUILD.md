# Mi-iPhone-Linkenhance 0.5.5 的构建与验证

作者 Sempron闪龙

主模块和 LSPosed 插件均为 0.5.5 Beta（versionCode 505）。打包时核对两个组件的版本信息。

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
python3 -B test/run.py recovery
python3 -B test/audio.py
python3 -B test/speech.py
python3 -B test/markers.py
python3 -B test/voice.py
python3 -B test/voice.py reconnect
python3 -B test/voice.py recovery
python3 -B test/plugin.py
sh plugin/build.sh
python3 -B pack.py
```

主模块和源码包写入 ../outputs。stub 下的声明仅用于编译，不写入设备 DEX。插件的未签名包位于 build/apk/aligned.apk。若要自行签名，先设置 ZAK_KEYSTORE 与 ZAK_PASSWORD_FILE 指向自己的单密钥库与口令文件，然后再执行 sh plugin/build.sh 和 python3 -B pack.py。构建会调用 [apksigner](https://developer.android.com/tools/apksigner) 验签。私钥和口令没有包含在源码中。不同签名的安装包不能直接覆盖本次插件。

test/run.py 模拟监督脚本，test/voice.py 在主机替换系统时钟和设置存取，模拟通话请求、超时及失效。test/plugin.py 使用四种接口组合及缺失接口的测试夹具，模拟 [Xposed 方法回调](https://api.xposed.info/reference/de/robv/android/xposed/XC_MethodHook.html) 及异常后还原。模拟测试不能验证真实设备的进程注入或音频。

可选界面测试需要 Node、Playwright 和 Chrome，设置 BROWSER_PATH 后执行 node test/ui.cjs。可选设备测试需要一台已授权的小米或 REDMI 澎湃 OS 4 手机，指定 ADB 路径并执行 python3 -B test/device.py。该脚本临时使用 shell 身份进行只观察、复检、暂停和恢复，不安装模块。测试完成会清理自己的临时文件。

## 兼容性检测

- 安装和运行均核对品牌 Xiaomi 或 Redmi、版本号以 `OS4.` 开头、Android API 33～37。保活还要求存在小米互联服务、可用的蓝牙状态信息、启用的互联与通知同步，以及能确认通话空闲。安装成功不能证明设备已实测。
- 守护脚本以 KernelSU 权限启动。蓝牙工作进程降至 shell UID 2000，通过已有配对和缓存的蓝牙服务标识辨认目标。只用低功耗自动连接，不扫描、不读取特征值、不重新配对。核对小米服务持有者的完整或脱敏地址，同后缀冲突时暂停。最近 512 条记录只保存时间和状态词。
- 接力另要求 Android API 36 或 37、系统包与进程 com.android.bluetooth、UID 1002、系统应用标记、系统安装路径和同版本插件。插件检查 HFP 通话类、字段类型、可写性、方法签名和事件编号。通过核心检查并注册回调成功后，才报告可用。接口相同不能保证不同 ROM 的行为完全相同。
- 两项提速共用通话状态和列表查询接口。拨号补查另检查 CALLSETUP 和消息队列查询，接通提速另检查 CALL 和待处理操作队列。各项独立降级，公共查询接口不匹配时保留标准接力。
- 插件用一个休眠的守护线程标记当前进程的检测结果，名称带版本前缀 MiL055_，无定时唤醒。主模块检查单一蓝牙 PID、UID、标记和插件版本。无标记、标记冲突或无法读取时不启用接力。启动阶段有限重试，用户开启接力时再次检查，开启后定期复核。该标记仅用于报告状态，通话仍需逐次验证许可。
- 每次查询与转接许可都绑定启动计数、单调时间和目标设备，转接许可还绑定当前通话 UUID。系统临时标记只保存启动计数、时间和摘要。查询许可有效期 240 秒，音频许可 60 秒，持续通话中续期。接力沿用接通后提前刷新与连续通话补查。只在处理匹配的音频事件时临时调整接管标志，返回后恢复。不主动拨号、接听、挂断或启动录音。
- 为支持覆盖升级，沿用模块 ID `songyuan_relay`、插件包名 `zak.relay.manual` 和原签名。请将主模块和插件一同升级，重启后重新开启接力。

## 回连计时

开启手动接力时，辅助蓝牙已连上且空闲但小米互联尚未接入，前 8 秒每 2 秒复查一次。只有实际发起 HFP 控制连接才进入 60 秒冷却。上次预检未通过时从 4 秒开始退避。确认新的互联会话后可提前重试一次，两次请求至少间隔 6 秒，提前重试后 60 秒内不再加速。

## 重新配对

缺少缓存服务标志时，仅在无其他候选、设备已配对、类型为双模手机、名称或别名含 iPhone 且小米互联持有唯一匹配的低功耗蓝牙连接时使用补充识别。缺失、冲突或歧义时停止。

HFP Client 策略为 100 时沿用原逻辑。0 和其他未识别值都不发起连接。-1 代表未知，只有在 WebUI 明确确认、本次互联会话未变化、目标已配对且标识唯一、通话服务可用、无其他通话控制设备且本机空闲时，才会请求一次控制连接。恢复指令和音频指令分开校验，恢复失败不会自动重试。同一守护进程内两次手动恢复至少间隔 60 秒。当策略为 -1 但通话控制确实已连接时，核验有效的低功耗会话、设备身份和唯一的通话连接，符合既有接力条件才进入待机。明确禁止的 0 始终跳过。

同一台 iPhone 可能存在两条已配对记录。低功耗保连跟随小米互联正在占用的记录，HFP 使用通话记录。两条记录均须处于配对状态，系统提供的身份地址必须一致且与通话记录地址完全一致。名称相同不构成依据。身份地址只在本机内存中比较。

## 验证范围

REDMI K100 Pro Max，澎湃 OS 4.0.9.0.XGNCNXM，搭配 iPhone 17 Pro Max（iOS 27.3）。0.4.1 已验证手动转接、保留 iPhone 音频、系统双向录音、蓝牙自动回连和来电接听。0.4.2 只验证回连，计时从小米互联重新持有低功耗蓝牙连接开始，到 HFP 已连接且接力待机标记有效为止。

0.5.0 已通过模拟的标准接力、两种单项提速及双项提速测试。另在 K100 Pro Max 独立 shell 进程中加载原机蓝牙类，模拟回调注册并读取线程标记，确认两项提速接口均可识别。该项验证不涉及实际 LSPosed 注入或通话。

从 0.5.1 起只向 WebUI 传递固定环节与原因代码，不输出异常文本。当前接力异常记录在恢复就绪、停用或重启时清除，最多显示 10 分钟。

### 0.5.2 的定向改动

蓝牙工作进程以 shell 身份查询系统。KernelSU 服务通过现有管道接收固定的 setup 和 call 标记请求。写入只限于模块的两个键，检查手动接力、插件状态、格式、启动计数及时间窗口。工作进程独立回读并比对，不一致时不显示就绪。撤销时先比对本进程写入的值。不会给 shell 新增权限或调整系统蓝牙策略。

当系统服务清单缺少 HeadsetClientService 标题时，仅在自动保连、插件检查通过且存在唯一原生互联连接时，尝试只读绑定 HEADSET_CLIENT 接口。检查设备列表、策略和状态，随后释放临时代理。实际发起连接前仍需确认低功耗设备归属、空闲状态和策略。策略为 -1 时仍需用户手动确认。

在 K100 Pro Max 上模拟缺失服务标题，真实接口只读查询通过。标记通道在电脑和 Android shell 中均使用模拟设置测试。

小米 17 Max（澎湃 OS 4.0.3）搭配 iPhone 14 Pro Max（iOS 16.3.1），测试用户反馈 0.5.2 Beta 使用正常。


### 0.5.3 音频监测

独立进程 audio.sh 通过系统 awk 或 KernelSU BusyBox awk 筛选 dumpsys media.audio_policy 与 audio，只允许固定时间格式、状态枚举和音量索引进入日志。通过文件锁和同目录原子替换串行化写入与清空。按 boot_id 区分重启，同一启动的进程重启不会轮换。主进程与插件不消费监测结果。test/audio.py 使用模拟转储和启动标识测试解析及轮换，文件锁需在设备验证。

### 0.5.4 语音异常检测

audio.sh 仅在手动接力和音频监测启用时增加蓝牙状态采样。speech.awk 从 bluetooth_manager 中读取唯一在线的 HeadsetClientStateMachine 及 SCO occupied，只返回状态枚举和单调时间。mAudioState 为 1 且 SCO 未占用时，结合新鲜的 voice.status 判定。ready 且通话列表为空时连续 30 秒触发 standby，asking 或 failed 时连续 15 秒触发 transfer。计时依赖 /proc/uptime，间隔超过 12 秒、时钟倒退、阶段变化或采样不可靠时重新计时。阈值用于排查，不能判断 iPhone 的路由列表或通话质量。test/speech.py 覆盖时间边界、采样中断、恢复和多个蓝牙角色。监测结果只供 WebUI 和日志读取。

### 0.5.5 自动保连

- 只有低功耗链路与模块自己的 GATT 回调都已连接，且小米服务未接入时，才累计等待时间。每轮独立计时。持续 120 秒后区分本机服务未注册和已注册但未持有连接。满 480 秒后至少间隔 15 秒再次观察，观察间隔超过 45 秒时重新确认。释放前再次检查系统通话与蓝牙状态。接口报错 133、257 时允许在空闲时释放失败的辅助句柄。
- 实际释放后按 30、60、120 秒退避。原生服务连续接入 90 秒后重置。使用 elapsedRealtime 计算保连间隔，原有守护输入超时与接力时钟保持不变。沿用模式输入线程，约每 4 至 6 秒检测一次交互状态。发现从息屏转为交互或两次采样间累计休眠至少 15 秒时通知工作线程重新检查，不持有唤醒锁。
- 只将辅助连接回调归类为超时、对端结束、本机结束或其他中断。该事件不独立作为小米服务中断的依据。WebUI 使用本机检测时刻估算每次恢复耗时。
- RulesTest 用模拟时间覆盖八小时未接入、旧窗口残留、休眠、亮屏、确认期间恢复和通话忙碌。实机通宵表现及 iPhone 侧应用接入行为仍需另行验证。
