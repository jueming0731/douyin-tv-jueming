# tv6.5 切换衔接修复与本地验证

更新日期：2026-11-02。**tv6.5 生产 APK 构建、签名与版本验证通过**，版本为 `9902012 / 9.9.2002-tv.6.5`。最终 UI **42 套/336 项**通过，失败/错误/跳过均为 0；画质与预载 **702 项编号检查**通过；组件模拟器 **11 项定向检查**通过。**tv6.5 已覆盖安装到电视并启动，播放效果尚未实测。**

实装更新（2026-11-02 21:36，Asia/Shanghai）：用户在 TCL 系统确认后完成覆盖安装，实装版本及 APK SHA-256 与发布包一致，启动 `Status ok`、前台 Activity 已确认。未卸载、清数据或执行账号操作，代理仍为 `null`、未修改；登录保持未单独检查。此次只核验安装与启动，未测试切片、黑帧或性能。此前用户关机后的本地修复阶段未连接、唤醒、推送或安装电视，该阶段记录保留。证据：[tv6.5 安装核验](../../../work/carplay-tv-hook/tv6.5-device-check.json)。

本轮针对切换停顿、封面交接与后台准备中能由代码和受控用例确认的问题进行修复。保持现有遥控与画质规则，不把本地通过等同于电视已不卡或已消除黑帧。

## tv6.4 运行证据与限制

tv6.4 先经授权覆盖安装并启动，版本与 APK 哈希一致；随后经授权采集了手动录屏、无录屏手动日志和一次自动切换录屏。关机后的 tv6.5 本地修复阶段仅在电脑和明确的本地模拟器范围进行，后续授权实装另见上方更新。tv6.4 安装核验见 [tv6.4-device-check.json](../../../work/carplay-tv-hook/tv6.4-device-check.json)，运行事实见 [runtime-evidence.md](../../../work/carplay-tv-hook/tv6.5-audit/runtime-evidence.md)。

- 手动录屏末段有 6 个视频中心全黑的记录样本，期间元数据仍可见。原始媒体未逐帧对照，不能排除源内容或录屏/合成路径影响。
- 自动录屏只有 1 次切换，未记录到同类中心全黑。该次使用 576×1024 HEVC，与手动部分高分辨率内容不同，不是同条件的性能对照。
- 无录屏的 2 次手动日志中，一次出现原生 `visibilityFailure=native_redirect`，另一次 page 到随后首帧为 556 ms。前者不能混入普通起播统计，后者没有画面证据判断是否黑闪。
- 录制帧率不是播放器或物理面板的帧率；现有录像 PTS 与应用日志没有可靠的共同事件标记，不推算毫秒级按键到画面延迟。
- 之前“社交图标横移”的初判已撤回：固定坐标复核显示头像和心形位置一致，不能据此把黑帧归因于社交列布局。

tv6.4 的 `startGate.waitedMs` 在原生 `manager.w()` 调用之后记录，包含排队、等待和调用本身，不能单独当作队列等待时间或主线程耗时。第二次记录 2306 ms、设置等待窗口 1500 ms，不等于已证明 806 ms 的调度卡顿。

## 1. 恢复可见原生内容的准备窗口

从导航返回复用的原生页面时，不一定重新经过原生 play/prepare；仅在新 play 中准备后续内容会漏掉这种恢复路径。本轮由 `TvControls` 的现有布局观察、维护周期和成功切片入口通知 resolver 检查当前可见原生页面，复用同一次 pager 发现结果。

准备窗口仍为 **原生当前项加后两条**。只有当前短视频页面可见且拥有操作资格时检查；导航、菜单、评论、原生阻塞窗口或失焦期间不把后台保留列表当作可见内容。切片后的通知也必须等原生当前 Aweme 身份与目标一致，不凭本地页序号宣布已经开始播放。

选择“最高”或手动 720P/1080P 的策略保持；补源和前缀缓存继续有界，不扩大为整批下载，不以降清晰度掩盖等待。恢复下一条准备资格必须同时匹配可见 Aweme、同一 Video、同一真实 active decoder、`playbackSession == firstFrameSession`，并确认原生状态为 Playing 或 Paused。Preparing、Stopped、换 decoder、新 prepare 尚未首帧均拒绝。读取已有原生状态引用，不同步等待时间 getter，不补造首帧或重复写历史。

两项旧缺口分别由先失败的 fixture 证明：导航清窗口后复用 adapter，只恢复 1 项而不是 current + next2；原生仍保留同一有效播放会话时，返回原页没有再次 prepare/首帧，next1 前缀资格无法恢复。修复后的 resolver 339 项及 native gate/cache/visibility 45 项均纳入最终 runner。详见 [播放审计](../../../work/carplay-tv-hook/tv6.5-audit/playback.md)。

宿主定向验证已完成：冻结 tv6.4 `TvControls` 在同一隔离 fixture 的 5 项中失败 4 项；换入修复后 5 项通过。它证明宿主通知边界，不能代替 resolver 网络/缓存完整验证。见 [host.md](../../../work/carplay-tv-hook/tv6.5-audit/host.md)。

## 2. 封面交接等待真实绘制与有效 Surface

本轮将“真实首帧已回调”与“目标已参加实际绘制”分开。封面移除使用实际 `OnDraw` 屏障，并核对同一 View 下的实际 Surface 身份与有效状态；不能只因 View 对象没换就沿用旧渲染目标的资格。detach 时清理观察与旧回调，避免旧任务作用于新目标。

仍沿用原生播放器、平滑翻页与一次性封面交接，不通过新建播放器或截图遮罩处理。旧代码已在“pre-draw 被原生取消仍计作稳定帧”和“同 View 的输出 Surface 已销毁仍可移除封面”场景先失败；修复后仅实际分发的两次稳定 OnDraw 增加屏障计数，下一次 animation callback 再校验并移除。draw 内 detach/rebind 的监听清理交由主 Looper，不依赖 detached View 再挂载。

57 项离线 Transition/AutoAdvance 检查及实际 Android 定向检查通过，详见 [转场审计](../../../work/carplay-tv-hook/tv6.5-audit/transition.md)。OnDraw 仍只是被接受的 UI traversal，并非 GPU 完成 fence 或电视已经显示视频帧。SurfaceView 可能复用同一 Java Surface 包装；完全发生在两次观察之间的 native backing 更换仍依赖原生 preparing/showCover 使旧 epoch 失效。没有使用隐藏 generation API，也不能凭此声明电视黑帧已修复。

## 3. 收起导航后的重复工作

隐藏 dock 的刷新保留原生 strip 隐藏、迟到子栏目意图与 viewport 检查，然后跳过账号绑定、栏目枚举与行绘制。导航激活但 `show()` 尚未执行时仍刷新；重新打开时读取最新原生栏目并锚定当前选择。inactive `focusedLabel()` 直接返回；社交列扫描不再进入自建 overlay。

旧代码的确定性回归中，20 次隐藏导航刷新会读原生 tab 模型 120 次，修复后为 0 次；inactive 焦点查询的 20 次多余读取也归零。数字是本地 fixture 计数，不是电视帧率或耗时改善值。

先行独立 QA 为 4 suites / 64 tests，全部通过；对应测试随后已纳入最终 42 套/336 项完整 UI 回归，不额外相加。详细先失败后通过记录见 [navigation.md](../../../work/carplay-tv-hook/tv6.5-audit/navigation.md)。

## 4. 保留遥控规则并拆分诊断时序

二级右键继续选择当前栏目并移交内容焦点，不额外点击卡片或快进。播放/暂停时上下切视频、左右调进度、确定暂停/恢复；返回开左导航，菜单开底栏并锚定点赞。导航空闲约 4.5 秒收起；底栏由菜单、返回或确认实际设置关闭，方向键不把焦点交回视频。完整交互仍以 [电视端交互设计](../../电视端交互设计.md) 为准。

手动切片新增低频 `remoteSwitch=begin/dispatched` 诊断，区分事件年龄与原生 pager 调用返回耗时，保留本地序号和页序号，不记录视频 ID、标题、URL 或账号信息。它不在每帧记录，也不能代表物理屏幕下一帧已显示；后续只有得到新授权并实际采集，才能使用该诊断分析电视时序。

## 最终验证与交付状态

| 项目 | 本轮状态 |
| --- | --- |
| 生产版本 | tv6.5 / 9902012 / 9.9.2002-tv.6.5 |
| 最终完整 UI 回归 | 42 suites / 336 tests；failures、errors、skipped 均 0 |
| 最终画质与预载 | 702 项编号检查；其中 resolver 339、native gate/cache/visibility 45、Transition/AutoAdvance 57；生产 javac/D8 通过 |
| 组件模拟器定向验证 | 11 项全部通过；10 份直接编译生产源码哈希一致；不是原 ARM32 整包验证 |
| 生产 APK、签名、版本 | 构建及核验通过；SHA-256 见下方 |
| 电视状态 | 2026-11-02 21:36（Asia/Shanghai）核验 tv6.5 已覆盖安装并启动，版本/哈希一致；未测试切片或黑帧效果 |

生产包：[抖音tv版 for 决明-tv6.5.apk](../../../outputs/%E6%8A%96%E9%9F%B3tv%E7%89%88%20for%20%E5%86%B3%E6%98%8E-tv6.5.apk)，SHA-256：`3a220886ae1085df8b84f6f275e0ab879b0872e37a36424e4ac2c97412ff3278`。包名继续为 `org.tv.douyin.carplay`，本轮没有电视卸载、清数据或账号操作。

统一证据：[UI 报告](../../../work/carplay-tv-qa/build/qa-summary.json)、[画质/预载结果](../../../work/carplay-tv-hook/quality-research/tv6/test-results.json)、[组件模拟器报告](../../../work/carplay-tv-emulator-harness-tv6.5/evidence/runtime-report.json)。702 项组成为 88+17+18+48+34+339+10+15+45+31+57；另有混合流与 NO_COOKIES 静态约束，不混入编号总数。UI 报告的 `target_apk_sha256` 指原始基底，发布包哈希以上述生产包为准。

模拟器为本地 `TCL1080_API30` AVD，1920×1080、240dpi、ARM64 的 Android 组件环境；`tv_1080p` 仅硬件 profile，不能称为完整 Android TV 系统验收。harness 直接编译 10 份生产类，哈希均与最终生产源码一致；本地 APK 与实际安装 harness APK 哈希一致。真实 Android MediaPlayer + TextureView/SurfaceView 覆盖取消 pre-draw、恢复两次 accepted draw、同 TextureView 更换输出、同 SurfaceView 销毁/重建、导航/评论退出后 viewport 恢复。捕获日志没有 FATAL、ANR 或媒体准备错误；11 项中包括环境和安装哈希校验，并非 11 个独立播放场景。

这次没有重跑 tv6.4 的完整压力矩阵，原 NativeActions、CommentActions、QualityPolicy 等服务由明确 fixture 提供；完整 ARM32 车机 APK、原 TT/Exo、真实推荐/画质/缓存与 TCL 硬件表现未在该 ARM64-only 环境验证。测试后模拟器已关闭并核验设备离线，AVD 保留。报告也保留脚本在成功运行后补充失败报告完整性保护的说明，执行 APK 与源码哈希未改变。

tv6.4 历史验证只使用冻结的 [原生回归](../../../outputs/tv6.4-原生回归.json)、[发布检查](../../../outputs/tv6.4-发布检查.json)和 [源码归档](../../../outputs/抖音车机遥控改造源码与检查-tv6.4.zip)。其 41 套/325 项 UI、634 项画质/预载检查以及组件模拟器结果不计入 tv6.5。共享 build 报告会随后续运行变化，不能据其当前内容补写旧版成功。

本地通过后仍需区分剩余问题：原生访问失败、媒体源自身黑帧、网络传输、解码负载和电视合成。此次实装未补采播放效果；任何电视性能改善结论仍需之后明确授权的实测。
