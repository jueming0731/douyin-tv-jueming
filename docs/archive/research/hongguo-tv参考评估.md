> 历史调研记录。当前版本和验收范围见[项目状态](../../项目状态.md)。

# hongguo-tv 参考评估

只读检出用户指定的公开仓库，固定快照
[cdb668ecb0ce823de6895a69f643b7edc362883d](https://github.com/aston314/hongguo-tv/tree/cdb668ecb0ce823de6895a69f643b7edc362883d)。
参考源码放在 /tmp，未运行其构建脚本、安装发行包、调用业务接口或导入代码/二进制。
以下为该提交的源码事实，不代表上游每个发行版或TCL实测。

## 来源与许可证

全树搜索 LICENSE/COPYING/NOTICE：发现 android/mpv-jni/LICENSE，但未发现覆盖整个
仓库的顶层许可证。公开可读不等于应用代码获得自由复制授权。JNI桥明确MIT；
MPV来源文档说明固定 media-kit/libmpv-android-video-build v1.1.11 default，
mpv禁用GPL、FFmpeg禁用GPL/nonfree并启用version3，配套源码/替换流程及LGPLv3
声明。该范围不能扩展为整个Android/Go/网页应用的授权。

证据：[JNI许可](https://github.com/aston314/hongguo-tv/blob/cdb668ecb0ce823de6895a69f643b7edc362883d/android/mpv-jni/LICENSE)、
[MPV源码与替换说明](https://github.com/aston314/hongguo-tv/blob/cdb668ecb0ce823de6895a69f643b7edc362883d/docs/mpv-library-source.md)。
本轮只参考设计与事实，修改由本项目独立实现；未复制上游应用代码。若后续引入
MPV应直接评估上游库的具体配置、分发及源码义务，不能以JNI桥MIT替代库许可审查。

## 实际播放器与ARM32路径

| 项目 | 参考仓库事实 | 对我们项目的意义 |
| --- | --- | --- |
| 标准版 | WebView HTML5为默认，Media3 1.8.0为兼容回退；平台decoder，不打包NextLib/FFmpeg | 证明系统解码路线有实际项目采用，不证明我们电视双路支持 |
| Media3输出 | PlayerBridge 一个当前ExoPlayer/session，SurfaceView；记录实际音视频decoder，onRenderedFirstFrame独立处理 | 值得借鉴可观测性和前台首帧身份隔离，不是双播放器预热实现 |
| MPV版 | SurfaceView，hwdec默认auto-safe，可选no软件解码；读取hwdec-current并有故障/会话保护 | 自动请求不等于实际硬解；软解能力更广也不保证电视实时性能 |
| ABI | minSdk23，arm64-v8a/armeabi-v7a/x86_64；Go核心由NDK/CGO分别构建，MPV/JNI也有对应库 | ARM32靠真正构建对应架构完成，不是重命名so。我们的纯DEX实验包无需引入这些库 |
| 后台准备 | 同季紧邻下一集、一个取消任务，稳定播放后触发，准备Range或完整文件 | 优化网络等待，不保证下一个解码器已输出首帧 |
| 连续切集 | 复用已准备源/文件，带代际/账号/清晰度校验、有限等待和提示；MPV有条件原位换源及stop fence | 可以借鉴源身份与取消；不等于无延迟，也不能移植它的协议到抖音 |
| 氛围背景 | API26+ PixelCopy从SurfaceView取图，身份校验，异步处理，失败作为装饰缺失 | 背景失败不应中断视频；若未来改SurfaceView可独立实现相同原则 |

定位：[构建与依赖](https://github.com/aston314/hongguo-tv/blob/cdb668ecb0ce823de6895a69f643b7edc362883d/android/app/build.gradle#L15)、
[Media3桥](https://github.com/aston314/hongguo-tv/blob/cdb668ecb0ce823de6895a69f643b7edc362883d/android/app/src/main/java/rocks/aston/hongguotv/PlayerBridge.java#L191)、
[MPV桥](https://github.com/aston314/hongguo-tv/blob/cdb668ecb0ce823de6895a69f643b7edc362883d/android/app/src/mpv/java/rocks/aston/hongguotv/MpvPlayerBridge.java#L165)、
[ARM构建](https://github.com/aston314/hongguo-tv/blob/cdb668ecb0ce823de6895a69f643b7edc362883d/scripts/build_android_binaries.sh#L32)、
[预取协调器](https://github.com/aston314/hongguo-tv/blob/cdb668ecb0ce823de6895a69f643b7edc362883d/core/cmd/hongguotv/ui/episode-prefetch.js#L163)、
[背景提取](https://github.com/aston314/hongguo-tv/blob/cdb668ecb0ce823de6895a69f643b7edc362883d/android/app/src/main/java/rocks/aston/hongguotv/PortraitBackdropCapture.java)。

预取阈值按模式约1/5/10/12秒；这符合连续剧场景，不能原样用于用户快速刷短视频。
源码及预取文档未显示“提前启动下一条独立视频解码器并保留首帧”的路径，不能因
名字有preload/prefetch就声称它验证了真正双路预解码。上游的红果业务取源和媒体
转换是另一套服务契约，与抖音账户/URL/权限不等价；本轮不复用或调用这些协议。

## 本项目已实施

1. `PlatformSlot.captureDecoration()`：原来纹理截图异常被外层捕获后会触发整个
   槽位失败；现在把可选氛围图读取/设置隔离，RuntimeException或截图分配OOM仅
   记录decoration_unavailable，继续持有真实视频帧。不吞掉播放器准备/暂停异常。
2. `PlayerActivity.tick`：用户暂停、失焦或未取得音频焦点时不新建预测预热槽位，
   避免无播放需求时抢占资源。已有槽位不因此被强制取消，显式导航仍按原状态机。

没有采用整集下载、网络代理、MPV库或多内核自动切换，因为它们无法解决当前缺少
真实抖音媒体契约的问题，还会增加资源和验证范围。既有双路预解码原型继续保留，
不会用参考项目的封面/下载策略代替用户要求的解码层优化。

## 验证与仍需设备确认

本轮FrameGate21项、协调核心48场景/1212断言、Java/API、DEX、APK及zipalign通过。
以上不直接覆盖Android截图故障或真实暂停/焦点回调；这些改动完成源码审查与构建，
尚未运行Android。未运行参考仓库测试，避免把其mock断言当成我们的设备证据。

TCL65T7K的准确ABI、实际decoder、双路目标清晰度吞吐、SurfaceView与TextureView
开销、首帧到连续运动、串音、后台释放仍需设备测量。当前缺少Android运行环境
与原APK/可靠媒体输入，阻塞状态未变；没有请求被审批拒绝，也没有推送部署。
