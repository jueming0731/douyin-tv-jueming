# tv6.7 完整应用实测与退出画面保护

状态：进行中，未验收。只操作本地模拟器，不操作 TCL 电视。

## 环境与证据边界

使用完整 ARM32 APK、真实匿名推荐接口和原生播放器，1920×1080、240dpi，实体 D-pad 事件。未注入推荐数据、账户凭证或视频响应。模拟器外部的 QA preload 仅选择原包自带的标量加密实现，绕开该 ARM 模拟环境的 NEON 加密异常；不关闭 TLS 验证，不替换原生库。

已实播四条真实推荐，日志包含 session 1–4 的 `firstFrame=true`、解码尺寸和封面移除。截图和录屏观察到同一视频场景/字幕变化。这不代表流畅度通过：该软件模拟器存在明显调度和按键超时，不能据此推断电视硬件解码性能。

证据目录：`work/carplay-tv-fullapp-emulator-tv6.7/`。主日志 `native-fixed-preload-current-live.txt`，视频 `native-verified-moving-video.webm`、`native-manual-handoff-1.webm` 等。

## 本次真实复现

第二次遥控器下一条，从索引 1 切到 2。`native-manual-handoff-1.webm` 在 93.142–93.795 秒出现旧页视频区域纯黑，旧页作者/右侧按钮仍在；随后才进入下一页背景和封面。`native-switch2-t93.2.png` 保存了这一真实合成画面。

日志 `remoteSwitch=begin seq=2` 与 `remoteSwitch=dispatched seq=2` 后，旧播放器释放，新页开始准备。这条问题发生在旧页离场阶段，与新页首帧回调之后的揭封面是两个阶段。之前只保护新页，未保护仍在屏幕上的旧页。

## 待实机式回测的修正

`TransitionPolicy.movePager` 在调用原生 ViewPager2 切页前，通过当前 adapter position 找到旧 holder，重新显示已有封面，避免原生选页回调先清空旧 Surface 时露黑。

离场标记阻止旧播放器的迟到首帧/恢复回调再次移除封面。原生 preparing/restart 重新初始化此标记；返回同一 holder 后仍走原有首帧揭封面流程。切页抛错则恢复封面原可见性/透明度，不留下永久遮挡。

不新增解码器，不抓取每帧位图，不增加播放器缓存；使用已存在的原生封面。仍可能需要额外处理“下一页封面尚未加载”的空背景，或 UI 合成顺序上的一帧竞争，必须以完整应用录屏确认。

构建产物为独立 QA APK `tv6.7-outgoing-cover.apk`。SHA256 和 62 个原生库逐字节对比结果保存在 `outgoing-cover-artifact.json`；已发布的 tv6.7 APK 未覆盖。70 项定向生命周期/转场回归及 Android API 编译通过，只作为补充证据，不代替应用实测。

## 仍需完成

- 安装修正包后连续手动切换至少五次，记录封面保护实际执行、首帧和移除事件。
- 比较手动切换与真实自动连播。
- 用同一可运行环境启动完整原包，对照原生行为。
- 复查几何与退出/返回，不把封面或首帧日志单独算作完成。

## 用户要求推送后的电视安装结果

2026-11-03 经用户要求，通过 TCL 多屏互动覆盖安装 tv6.7 切换保护测试包。电视从9902013/tv6.6更新至9902014/tv6.7；实装 APK SHA256 与候选 ab1f4ddf5fb30f66338034eef47a25de7e11d8aa9654ab3abf8539a648e71b9a 完全一致。用户选择同意后系统报告 Installed。启动返回 Status: ok，冷启动1592ms；任务 firstWindowDrawn=true，进程28728存活。稍后应用位于后台，未再次抢占前台，未操作视频。应用数据保留，临时HTTP服务与ADB reverse已清理。此结果验证安装与启动，不代表完整播放/切换回归通过；仍为ARM32包。证据：work/carplay-tv-fullapp-emulator-tv6.7/tv-outgoing-candidate-push.json。
