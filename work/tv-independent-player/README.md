> 最新选型：Media3/ExoPlayer + 系统MediaCodec为主方向，MediaPlayer保留对照。
> Media3构建minSdk23/compileSdk36，命令、产物和限制见
> [内核选型与接入](../../docs/电视播放器内核选型与Media3接入.md)。下文原平台构建说明仍适用。

# 独立电视播放器实验

此模块包含真实 Android `MediaPlayer` 对照后端和新选定的 `Media3/ExoPlayer` 后端，
不是模拟播放器。平台版已在云端软件模拟器显示横竖测试片，但连续切换验收未通过；
Media3曾出现首帧超时，**未验证电视效果**。此前跨应用公开源交接代码仍保留，
但原应用菜单现已改接[同进程模式](../../docs/原应用同进程双播放器接入.md)，不再启动此实验 APK。
此模块不包含原抖音 APK。
包名 `org.tv.douyin.playerlab`。详见[公开源接入与边界](../../docs/原生公开源与独立播放器接入.md)。

## 真实实现及证据边界

- 每槽独立 MediaPlayer、Surface、TextureView，后台槽保持 attached/visible 并在前台
  场景下方静音启动。`onPrepared` 不代表就绪；要求 `MEDIA_INFO_VIDEO_RENDERING_START`
  与正向变化的 SurfaceTexture 时间戳同时成立，随后暂停并保留输出。
- 交接前复核同一输出、最新帧、暂停状态、播放位置不超过 250ms；重用同一 TextureView，
  不重新绑 Surface。Android 回调不能保证精确解码第 0 帧，可能保留前 250ms 内帧。
- 从实际 TextureView 抽取 32×32 小图作为暗化氛围底图，与视频放在同一场景容器，
  整体调整层级。当前是首帧静态底图，不是连续实时模糊，不承诺无背景突变。
- 交接等待 UI draw 回调后提交，旧播放器释放后才启动新播放器并独占申请音频。
  draw 回调是 UI 绘制证据，**不是 SurfaceFlinger 的物理呈现 fence**；MediaPlayer
  pause/setVolume 返回也不能证明硬件已完成静音，串音和切换黑帧仍需设备测量。
- 首次源准备 8 秒超时；请求等待 500ms；预热首帧最多 5 秒；提交最多 1 秒。
  生命周期退出释放全部槽位，迟到回调通过槽位状态、receipt 和会话代际隔离。
  释放失败阻止再分配，保留句柄供后续关闭重试。
- API 23+ 查询 AVC 硬解声明的并发实例数与分辨率支持，内置已知编码片段，以及携带完整AVC尺寸/帧率并通过同一codec双路声明检查的公开源可尝试
  双路。声明不是实际能力保证，MediaPlayer 也不能指定这个被查询的 codec。
  失败或超时回退顺序释放/打开；完全遮挡的 TextureView 在部分系统不产出更新时
  不伪造首帧。API 21–22、未知编码本地文件保守使用单播放器。

只预热下一条，切换释放旧条；快速反向需要重新准备。连续多次按键目前按已显示
索引计算目标，不构成无限滚动队列。前后台恢复重新播放当前条，不恢复进度。

## 内核选择和接入边界

平台 MediaPlayer 从 API 21 可用，无额外 Maven/原车机类依赖。本仓库原应用 minSdk21，
当前 Media3 的视频支持基线是 API23（1.9.0 提升最低版本）；旧版 Media3 可以另行
评估，不能据此说 Media3 完全不兼容。平台内核使目前能完成独立真实输出原型，
不代表它一定是生产最终选择。参考：[Media3 支持设备](https://developer.android.com/media/media3/exoplayer/supported-devices)、
[Media3 发布记录](https://github.com/androidx/media/blob/release/RELEASENOTES.md)、
[MediaPlayer](https://developer.android.com/reference/android/media/MediaPlayer)。

APK 内置 ffmpeg 合成的三个横/竖屏 H.264/AAC 片段，没有第三方视频素材。
菜单可通过系统文件选择器选取至多 32 个 `content://` 视频；不申请广泛存储权限，
不持久保存 URI 权限。某些内容提供者可能从网络读取所选内容，平台构建没有INTERNET权限；Media3构建有网络权限，用于原应用明确交出的公开源。
没有登录、推荐抓取、媒体URL推断或鉴权实现；只附带固定公开Referer。

完整原生播放器替换仍需原 APK 或受支持的数据接口：确认合法可用的媒体地址、过期时间、
请求头/鉴权、清晰度、DRM、播放统计/进度、自动连播、列表与生命周期所有权，之后
将生产入口替换为新播放器。不能从已有补丁片段推出这些运行时契约已成立。独立
模块绕开了播放器实验的原 APK 依赖，没有绕开完整产品集成的依赖。

## 构建与验证

依赖 JDK17+、Android API34 android.jar、Build Tools34 和带 libx264 的 ffmpeg。
工具均从外部路径传入，不写死机器路径，不生成或覆盖签名材料。

```bash
JAVA_HOME=/path/to/jdk17 python3 work/tv-independent-player/tests/check.py
python3 work/tv-independent-player/build.py --java-home /path/to/jdk17 \
  --android-jar /path/to/android.jar --build-tools /path/to/build-tools/34.0.0
```

输出 `build/playerlab-unsigned.apk` 与 `build/build-report.json`；后者记录源码、
素材及 APK SHA256，明确 signed=false/runtime_tested=false。产物在 gitignore 中。
未签名APK不能直接安装。先前模拟器测试使用独立临时测试签名，不是原项目签名；未连接电视。

JVM 测试验证真实协调核心的故障/竞态逻辑及真实 FrameGate 的事件顺序、重复/过期
时间戳和关闭隔离，不能验证 Android 回调时序。构建验证 Java/API、DEX、资源、
打包和 zipalign，不等价于运行测试。下一步应在 Android 和目标电视检查同屏双解码、
按键到连续运动 P50/P95、预热命中率、串音、竖屏背景同步、内存/温度与长期释放。

## 运行环境与诊断

运行 `python3 work/tv-independent-player/tools/check-runtime.py` 可只读检查本地运行器、
AVD 和设备节点。当前已配置官方Android模拟器，但无KVM，低负载复测仍超时且已停止，详见
[云端模拟器验证记录](../../docs/云端模拟器验证记录.md)。
`TVPlayerLab` 日志现包含槽位、首帧门控、音量请求和 Surface/释放事件；日志不含
媒体地址或账号信息，也不能取代连续画面和音频实际采样。

针对用户目标机型的历史证据、硬解选择、ABI边界和未来只读ADB命令见
[TCL 65T7K评估](../../docs/TCL-65T7K硬解与兼容性评估.md)。当前双路资格检查还要求
内置样片横竖尺寸均支持30fps，API29+排除 softwareOnly；这仍然只是能力声明。
