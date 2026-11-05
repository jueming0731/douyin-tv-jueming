> **已移除（2026-11-05）**：双播放器相关代码已按用户要求整体删除，本文只作历史记录，所述类、脚本和模块已不存在。

# 电视播放器内核选型与 Media3 接入

本轮决定：**以 Media3/ExoPlayer + 系统 MediaCodec 为继续开发的主方向，保留
MediaPlayer 构建作为对照；暂不引入 libmpv。** 这是一项依据可控性和维护成本的
工程选型，不是已测得 TCL65T7K 上 Media3 更快或双路硬解成功。

## 依据与比较

历史记录为 Android11/API30、MT5879、armeabi-v7a，原始设备报告缺失。故不能以
确切 SoC 型号、私有codec名字或未经测量的并发数为前提。系统MediaCodec是两种
Android播放框架接入厂商解码能力的共同基础。

| 维度 | MediaPlayer | Media3/ExoPlayer（本轮选择） | libmpv |
| --- | --- | --- | --- |
| ARM32 | 使用系统实现，原型无自带so | 当前所用模块为DEX，无自带so | 需要ARMv7对应库、JNI和工具链 |
| 解码选择 | 具体选择不透明，难锁定已枚举codec | 可筛选codec、记录实际初始化名称和错误 | 自动/软解及更多格式能力，但也依赖实际硬解路径 |
| 双路预热 | 已有真实原型，细节控制有限 | 每槽独立ExoPlayer、输出与事件，方便跟踪 | 可以构造多实例，但未证明比系统路径更节省资源 |
| 故障诊断 | 原生错误码、纹理事件为主 | decoder初始化、掉帧、播放错误码、首帧事件 | 有丰富属性，但新增桥接及回调归属维护 |
| 单路回退 | 现有协调器支持 | 复用同一协调器，失败关闭并行后重开同内核 | 还需验证库的停止/释放边界 |
| 源未知 | 不能解决鉴权/协议缺失 | 以后可明确配置DataSource；本轮仍只允许本地源 | 更多解封装能力不能推导出账号/权限可访问 |
| 维护成本 | 最低依赖，但厂商行为难诊断 | 中等，官方模块和固定版本依赖 | 较高，原生ABI、库配置、许可证与发行维护 |

Media3允许替换Renderer/MediaSource/LoadControl等组件，但这些能力不自动保证低延迟。
本轮按官方发布页核对并固定 **1.11.1**，未照搬参考仓库标准版的1.8.0；AAR要求
minSdk23和minCompileSdk36。若记录中的API30属实满足系统版本要求，依然需要实机
确认。MediaPlayer对照构建继续minSdk21。
[官方版本](https://developer.android.com/jetpack/androidx/releases/media3)、
[官方定制接口](https://developer.android.com/media/media3/exoplayer/customization)。

## 已实际实现

- 提取很小的PlayerEngine接口，仅封装两种实际后端，TextureView、首帧门控、背景、
  音频焦点和PlaybackHandoff协调器保持共用。两种后端均有真实API调用，不是模拟实现。
- `backends/media3/.../EngineFactory.java` 每槽创建ExoPlayer。视频selector只保留
  hardwareAccelerated且非softwareOnly项；无合格项明确失败。音频使用系统默认
  selector，不把视频硬解策略扩展成错误的音频硬解要求。
- 打开decoder fallback仅允许在过滤后的硬件候选间尝试，不悄悄加载FFmpeg软件
  扩展。实际初始化名字及掉帧写入日志，并用Surface标识关联槽位。
- STATE_READY仅视为准备事件，仍须onRenderedFirstFrame和同输出的新纹理buffer
  同时成立，暂停保留前250ms内帧；并非保证精确第0帧。首帧先于READY也可保留证据，
  待准备回调到来再复核，避免把事件先后次序固定化。
- 前后台画面/静态氛围底图仍同容器交接。音频焦点由宿主管理，关闭Media3自动
  焦点管理，避免两个实例各自争抢。setVolume/play/pause均有内部异步效果，API返回
  不证明音频硬件完成静音；既有协调器的同步端口假设仍须实机审计，不能宣称零串音。
- 失败沿用有界等待及单路回退，单路仍使用Media3，不自动跨内核或降为CPU视频
  解码。MediaPlayer是单独构建的对照版本，不是暗中接管的第三个实例。
- 源仍是内置asset或主动选择的content URI；没有INTERNET权限、网络解析/鉴权、
  HLS/DASH扩展或DRM实现。外部未知编码文件仍不启用双路预热。

## 依赖和构建证据

实际从Google Maven与Maven Central取得官方构件。`media3-dependencies.json`固定
坐标、URL、SHA256；获取脚本校验后才写入外部目录。处理了annotation的JVM变体、
Guava父POM管理的注解依赖，并消除Kotlin/annotation旧版本重复。不是运行时动态
下载依赖。没有引用hongguo应用代码或libmpv二进制。

本仓库现有独立构建无需Gradle，新增固定AAR集合的资源编译、R类生成、API36编译、
DEX与打包。构建脚本拒绝未知AAR组件清单，不声称是通用Gradle依赖/manifest合并器。
未来增添组件、网络协议或升级依赖必须重新核查；生产工程宜迁入标准Android构建。

构建命令（工具路径按环境传入）：

```bash
python3 work/tv-independent-player/tools/fetch-media3.py --output /path/to/media3-deps
python3 work/tv-independent-player/build.py --backend media3 --media3-deps /path/to/media3-deps \
  --java-home /path/to/jdk17 --android-jar /path/to/api36/android.jar --build-tools /path/to/build-tools/36.0.0
# 对照版仍使用 --backend platform，API34/Build Tools34可用。
```

Media3产物 `work/tv-independent-player/build/media3/playerlab-unsigned.apk`；对照版
仍是 `build/playerlab-unsigned.apk`。两者同包名，便于未来分别测试，不能并列安装。
均未签名、未执行、未安装。Media3额外声明库所需ACCESS_NETWORK_STATE和WAKE_LOCK，
不授予网络访问。构建报告分别保存依赖哈希、源码哈希、minSdk和runtime_tested=false。

官方Media3为Apache-2.0，传递依赖有各自许可证；锁文件不是许可证替代品。本轮
产物只作为工作区验证，正式分发前必须整理完整第三方许可/通知清单，不使用原
应用签名、不发布APK。

## 验证边界与下一步

两种实际后端均完成编译与APK构建；FrameGate21项、协调核心48场景/1212断言通过。
这些JVM断言未运行ExoPlayer，不能称为Media3集成播放通过。当前无Android运行环境，
无法验证实际codec选择、双解码吞吐、音频静音时序、buffer持有和Surface物理呈现。

设备验证优先用同一组横竖样片对比两个构建；随后才扩大到1080p/目标清晰度、
AVC/HEVC实际档位和持续切换。记录首帧之后的连续运动、掉帧、两槽实际decoder、
串音、资源不足回退和温度/内存。旧的能力枚举只针对360p样片，不代表最终抖音源。
原APK/合法媒体契约仍是生产接入阻塞，换播放器不会解除该条件。
