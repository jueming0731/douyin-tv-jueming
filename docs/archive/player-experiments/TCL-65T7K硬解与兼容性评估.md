> 历史调研记录。当前版本和验收范围见[项目状态](../../项目状态.md)。

# TCL 65T7K 硬解与独立播放器兼容性评估

结论：应使用 Android 系统提供的硬件解码器，不需要因为 ARM32 就另写软件解码器。
当前独立播放器具备在 API21+、含32位用户空间的设备上运行的构建基础，但尚未在
65T7K 安装或播放，不能称为该电视兼容性通过，也不能承诺双路硬解成功。

## 已有证据与缺口

- 用户明确目标机型为 TCL 65T7K。
- `docs/tv6.6-播放源恢复与预检.md:39` 保存的信息是 **MT5879 平台、Android11/API30、
  armeabi-v7a**。这是迁移文档中的历史记录，不是本轮 getprop 输出。
- 文档引用的 `work/carplay-tv-hook/tv6.6-audit/tv-decoder-policy.md`、早期电视安装
  JSON 和 `.local` 原始证据当前不在仓库；未找到可复查的 MediaCodec 清单、实际
  decoder 名称或双解码运行记录。因此 MT5879 与 65T7K 的对应关系尚缺原始证据。
- `docs/tv6.4-深度检查.md:7` 记录旧生产包在 TCL 安装启动成功，但明确未验收播放
  性能；不能用它证明新独立播放器兼容。
- 原生产 APK 有62个 armeabi-v7a 库，说明这个包需要32位 ARM 支持，不代表电视
  CPU 只有32位，也不能证明系统不支持64位应用。CPU指令集、内核位数、用户空间
  abilist 和应用进程位数需要分别判断。
- 本轮官方 TCL 页面检索未找到足以确认精确 SoC/ABI 的65T7K资料，不将网络上
  不同产品名、平台代号或营销芯片名直接互相等同。

## 两种内核如何使用硬解

MediaPlayer 交由系统媒体栈选择解码器；应用传入 Surface 并不等于强制选中某个
厂商硬件 codec。当前原型枚举到硬解仅作为尝试资格，MediaPlayer 无公开的简单
接口把该名字锁定为当前实例；必须结合运行诊断确认实际选择。

Media3/ExoPlayer 默认视频路径使用系统 MediaCodec；可以在 codec 选择策略中检查
厂商/硬件属性、格式能力并记录实际初始化的 decoder 名称，适合后续生产诊断和
精细策略。它不是另一套自动突破电视资源限制的硬解驱动，也不会凭空增加硬件
解码通道。[Media3 格式支持](https://developer.android.com/media/media3/exoplayer/supported-formats)

API29+ 可查询 isHardwareAccelerated/isSoftwareOnly/isVendor，厂商名字本身不足以
证明硬件加速。能力报告仍不是运行测量。[Android codec 信息](https://developer.android.com/media/optimize/performance/codec)
如果历史 API30 记录对应此电视，当前 Media3 的 API23 视频最低要求本身不是障碍；
全项目保留 API21 则需单独处理版本策略和依赖。
[Media3 支持设备](https://developer.android.com/media/media3/exoplayer/supported-devices)

建议先用现有平台原型取得设备证据；生产方向优先评估 Media3 的可观察、可筛选
MediaCodec 路径。没有依据去硬编码 OMX.MTK 某个名字、启用特定 MT 芯片私有接口，
也不应强制所有片源走 HEVC。同一真实片源应检查 codec/profile/level、位深、HDR、
尺寸、FPS、码率与 DRM，缺失字段不能猜测。

## 双路与 Surface 的实际限制

`getMaxSupportedInstances()` 只是并发上界提示，实际可用实例可能更少，受其他
播放器占用、内存及当时资源影响。[Android API 定义](https://developer.android.com/reference/android/media/MediaCodecInfo.CodecCapabilities#getMaxSupportedInstances())
两路360p通过不能外推为两路1080p/1440p/4K；AVC与HEVC组合也要分别测量。暂停
但保留首帧的后台播放器依然持有解码器和输出资源。静音不等于释放音频解码器。

当前两个 TextureView 便于保留纹理和与氛围底图一起绘制，但增加 GPU 合成/带宽
成本；后台完全遮挡可能不产生纹理更新，设备实现差异可能触发超时。SurfaceView
值得作为电视生产输出的比较方案，但两个 Surface 的显示层级/事务、生命周期和
首帧证据需要重新实现，不能机械替换控件。TextureView 经过应用视图合成，应用
1920×1080视口不能证明电视物理4K输出。[AOSP TextureView 架构](https://source.android.com/docs/core/graphics/arch-tv)

当前没有安全 Surface、DRM或隧道播放路径，不支持据此宣称受保护视频/HDR高保真
输出；UI draw 回调也不等于物理显示确认。硬件不足时单路回退可以保障可用性，
但无法保证手机式无等待；若电视确实只有一条可用解码通道，就不存在通用的双路
预解码软件修复。

## 当前 APK 的兼容边界与本轮改进

- minSdk21、targetSdk34，Java8字节码经D8生成DEX，无 `lib/*` 或 `.so`；没有自带
  ARMv7/ARM64/x86机器码限制，实际使用设备系统媒体库。不能据此保证所有API21
  ROM无厂商兼容问题。APK仍未签名，不能直接安装。
- 内置样片实查为 H.264 Constrained Baseline Level3.0、8bit yuv420p、30fps，横屏
  640×360/竖屏360×640，音频AAC；非4K、非HEVC、非HDR、非DRM验证。
- 双路仅用于已知内置样片，外部选择文件仍保守单路；支持格式取决于系统，且没有
  网络权限/在线URL入口。不能因为平台可能支持某格式就说原型已测试该格式。
- 本轮将API29+门槛收紧为 hardware=true 且 softwareOnly=false；对内置样片同时
  检查横竖尺寸的30fps支持，替代仅检查尺寸。记录候选codec与并发声明，同时明确
  `selectedDecoderUnknown=true`，不冒充实际选中。仍不能证明双路总吞吐能力。
- FrameGate21项、协调核心48场景/1212断言及独立APK构建通过；这些均非电视兼容
  验收。没有连接、安装、推送或部署。

## 未来无需 root 的检测命令（本轮不执行，也不要求现在测试）

在以后用户授权连接且设备已开启ADB调试时，用明确序列号，避免误操作其他设备。
以下只读取信息，不执行 adb connect、adb root、setprop、安装或更改电视设置：

```bash
adb devices -l
TV_SERIAL='填写已授权电视的准确序列号'
adb -s "$TV_SERIAL" shell getprop ro.product.model
adb -s "$TV_SERIAL" shell getprop ro.product.device
adb -s "$TV_SERIAL" shell getprop ro.product.board
adb -s "$TV_SERIAL" shell getprop ro.board.platform
adb -s "$TV_SERIAL" shell getprop ro.hardware
adb -s "$TV_SERIAL" shell getprop ro.soc.manufacturer
adb -s "$TV_SERIAL" shell getprop ro.soc.model
adb -s "$TV_SERIAL" shell getprop ro.build.version.release
adb -s "$TV_SERIAL" shell getprop ro.build.version.sdk
adb -s "$TV_SERIAL" shell getprop ro.product.cpu.abi
adb -s "$TV_SERIAL" shell getprop ro.product.cpu.abilist
adb -s "$TV_SERIAL" shell getprop ro.product.cpu.abilist32
adb -s "$TV_SERIAL" shell getprop ro.product.cpu.abilist64
adb -s "$TV_SERIAL" shell uname -m
adb -s "$TV_SERIAL" shell wm size
adb -s "$TV_SERIAL" shell wm density
adb -s "$TV_SERIAL" shell dumpsys -l
adb -s "$TV_SERIAL" shell dumpsys media.codec > media-codec.txt
adb -s "$TV_SERIAL" shell dumpsys media.player > media-player.txt
adb -s "$TV_SERIAL" shell dumpsys media.resource_manager > media-resources.txt
adb -s "$TV_SERIAL" shell 'ls /vendor/etc/media_codecs*.xml /odm/etc/media_codecs*.xml /system/etc/media_codecs*.xml 2>/dev/null'
```

属性为空不等于硬件不存在；uname -m只说明内核架构。abilist64为空而abilist32非空
支持“系统只公开32位应用ABI”的判断，不证明CPU是32位芯片。dumpsys服务可能缺失
或厂商禁读，按返回记录，不提权；XML仅为声明，而且可能有include，不能当实测。

将来已授权安装实验包并正在播放时，另行读取：

```bash
adb -s "$TV_SERIAL" shell dumpsys package org.tv.douyin.playerlab > playerlab-package.txt
adb -s "$TV_SERIAL" shell dumpsys media.codec > codec-playing.txt
adb -s "$TV_SERIAL" shell dumpsys media.player > player-playing.txt
adb -s "$TV_SERIAL" shell dumpsys media.resource_manager > resources-playing.txt
adb -s "$TV_SERIAL" logcat -d -v threadtime 'TVPlayerLab:I' 'MediaCodec:I' 'ACodec:I' 'CCodec:I' '*:S' > playerlab-codec-log.txt
```

日志服务不保证暴露完整codec清单；精确的 profile/level、isHardwareAccelerated、
maxInstances和格式能力应由应用调用MediaCodecList收集，不存在所有ROM通用的ADB
一行查询。当前原型日志只报告符合样片门槛的候选；实际 decoder 名称能否从系统
日志取得需看ROM。原始dumpsys/logcat可能含媒体路径或其他应用信息，分享前脱敏。
只有在实际双槽运行时配合画面、音频和资源数据，才能判断并行解码是否成功。
