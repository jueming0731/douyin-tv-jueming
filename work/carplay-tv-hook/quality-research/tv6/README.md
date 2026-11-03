# tv6 same-ID media pipeline

## 当前行为：tv6.5

生产构建、签名与版本验证通过，`9902012 / 9.9.2002-tv.6.5`。最终 UI **42 套/336 项**通过（失败/错误/跳过均 0），统一 runner **702 项编号检查**通过；组成 88+17+18+48+34+339+10+15+45+31+57，其中 resolver **339**、native gate/cache/visibility **45**、Transition/AutoAdvance **57**。另有混合流、NO_COOKIES 静态约束和生产 javac/D8 通过。见 [test-results.json](test-results.json)、[播放审计](../../tv6.5-audit/playback.md)、[最终修复记录](../../../../docs/tv6.5-切换衔接修复.md)。

生产 APK SHA-256：`3a220886ae1085df8b84f6f275e0ab879b0872e37a36424e4ac2c97412ff3278`。**tv6.5 已覆盖安装并启动，切片、黑帧与缓存收益未实测。**

实装更新（2026-11-02 21:36，Asia/Shanghai）：用户在 TCL 系统确认后，实装版本/哈希与发布包一致，启动 `Status ok`、前台已确认。未卸载、清数据或执行账号操作，代理仍为 `null`、未修改；登录保持未单独检查。此前用户关机后的本地修复阶段无连接、唤醒、推送或安装电视，该阶段证据保留。见 [tv6.5 安装核验](../../tv6.5-device-check.json)。

- 导航 invalidation 后，原生复用已有 adapter 而不再请求 FeedApi 时，从真实可见的 FeedPagerAdapter 当前 index 恢复 current + next2。校验 pager/adapter 身份、所属 pager、Aweme 列表与原生 manager 当前项，使用列表 size 排除 loading 占位。
- 相同的 pager、adapter、列表、index、三项身份、画质与新鲜元数据复用小快照；不遍历整批视频，不创建新 worker/轮询器，不保留旧栏目 batches 冒充当前内容。
- next1 资格恢复要求可见当前 Aweme、同一 Video/active decoder、playbackSession 与 firstFrameSession 一致，且原生 AtomicReference 状态精确为 Playing/Paused。Preparing/Stopped、换 decoder、新 prepare 未首帧均拒绝；不使用把 Preparing 也算入的原生 k() 判断，不同步等待时间 getter。
- MAX/指定画质偏好保持，AUTO 仍交原生策略；未缩短 gate 或新增降清晰度策略。原生 fallback、公开性、Safety 与 redirect 失败处理保留；首帧后不因晚到高清源自动 Stop/Play。
- 补源仍 current + next2、原 metadata cache 16 项、next1 前缀最多 2 MiB/64 KiB buffer，单补源 worker。`NativePreload.java` 未改；整批元数据整理不等于整批下载。
- gate 日志拆分 queueWaitMs/nativeCallMs；旧 waitedMs 包含原生调用，不能当纯队列等待。1500 ms 是异步等待窗口配置，不是端到端硬截止。

[组件 harness](../../../carplay-tv-emulator-harness-tv6.5/evidence/runtime-report.json) 11 项定向检查通过，10 份直接编译生产类哈希一致；它使用真实 Android MediaPlayer + TextureView/SurfaceView 检查绘制屏障和输出生命周期，QualityPolicy/NativeActions 等仍为明确 fixture。没有运行原 ARM32 整包、TT/Exo、真实推荐/画质/缓存，也未重跑旧版完整压力矩阵；不能用其结果证明本节预载在电视上的收益。模拟器测试后已关闭并核验离线。

tv6.4 两段录像负载与内容不同、自动只有一次切换；物理黑帧与缓存收益待新授权实测。此前图标横移误读已撤回。详见 [运行证据边界](../../tv6.5-audit/runtime-evidence.md)。

## 历史记录：tv6.4 行为与验证

该版构建与签名验证通过，版本 `9902011 / 9.9.2002-tv.6.4`；UI **41 套/325 项**通过，失败/错误/跳过均 0；统一 runner **634 项编号检查**通过，包含 resolver **292**、原生 gate/cache/visibility **37**、Transition/AutoAdvance **44**。另有混合流与 NO_COOKIES 约束通过。冻结记录：[发布检查](../../../../outputs/tv6.4-发布检查.json)、[UI 回归](../../../../outputs/tv6.4-原生回归.json)、[tv6.4-run.log](tv6.4-run.log)、[播放审计](../../tv6.4-audit/playback.md)，不用可变 test-results.json 代表该版。APK SHA-256：`98878043f901f65667787436a04901750474b100b4f256ec5c1a4f76f77bee44`。

- 同一 Video 重新 prepare 清除旧 currentReady，当前会话真实首帧到达后才放行附加前缀预读。
- AUTO 取消未使用的补源在途/队列及附加预读，保留原生自动选源和预载；手动档仍保持 current + next 2 补源、next 1 有界前缀，整批仅整理已有元数据。
- listed 候选使用有效 HTTP(S)、非空 host、无 userinfo 的 URL 检查，无效高档不抢占有效低档；保留原地址、原生回退与可见性边界。
- UI PlaybackSnapshot 在既有 AsyncPlayer Handler 合并采样，最多一个 pending、按需 250ms 节流；UI 即时取缓存或 unknown。准确相对/绝对 seek 在原生线程执行，保留反向逐步夹紧、取消旧 session 和有界合并，不按 UI 缓存位置跳转。
- `togglePlayback` 和明确切画质的 `applyCurrentQuality` 仍各保留一次准确同步位置读取；不声明所有 UI 同步等待消除。

本轮无真实网络请求、无电视操作。组件 harness 虽直接编译 10 份生产 UI 文件、哈希吻合，QualityPolicy/PlaybackSnapshot 等仍为本地 fixture，不能拿其视频进度表现证明真实 AsyncPlayer、TT/Exo、线上源与缓存通过。运行报告见 [tv6.4 harness](../../../carplay-tv-emulator-harness-tv6.4/evidence/runtime-report.json)：Google APIs phone ARM64、1920×1080/240dpi，完整 ARM32 车机包未运行；最终两种 renderer 手势检查与此前压力阶段分别记录，模拟器已关闭。电视真实清晰度、首帧、内存和解码性能待后续实测。

## 历史记录：tv6.3 行为与验证

此节保留 tv6.3 当时记录；当前版本见最上方 tv6.5 节。生产构建及签名验证通过；[冻结发布检查](../../../../outputs/tv6.3-发布检查.json)为 **546 项编号检查通过**，UI 为 **39 套/295 项通过，0 失败/错误/跳过**。tv6.3 尚未推送或安装到电视，下面早期的 283 项仅为历史记录。

生产 APK SHA-256：`f05c2482ceba7d606b97049a6d7d4702f3726e43b42f691e4564abdaee2d9399`。历史迟到刷新以及真实首帧 → prefs → 显示链路已回归通过；保留已存在本机记录，旧版因回调错误从未写入的观看无法追溯补回，升级后真正出首帧的新视频正常记录。

- 原后台分页返回阶段整理**整批已有媒体元数据**，按目标分辨率与解码能力分类；不发整批补源请求，不改原推荐顺序、原生选源 Atomic 或可见性。
- 补充源查询维持 **current + next 2** 的有界窗口；原生 Exo 缓存只准备 **next 1** 的有界起播前缀（最多 2 MiB、64 KiB 读取缓冲、单工作线程），TT 保留原预载路径。整批分类不等于整批视频下载。
- 按原版 `AsyncPlayer` 持有关系识别内部 Exo/TT。**实际首帧**是播放就绪、观看历史和下一条前缀准备的 gate；尺寸回调只更新实际尺寸。同尺寸连续视频仍可完成首帧，回主线程时再次核对当前视频、解码器和播放会话。
- 播放前有界等待或回退；**首帧后不因晚到高清源自动 Stop → Play**。只有用户明确改画质时保留原生重载、进度和暂停意图。早期章节的自动升级流程与 `mediaUpgrade=576->1080` 验收示例已被 tv6.1 及之后版本替代，不应要求当前版本产出该行为。
- `NativeRequestGuard` 在原重定向回调真正执行时验证来源/请求代次，阻止旧请求作用于新视频；当前失败仍交原 delegate，平台安全检查与非公开状态保持原生权威。匿名日志区分 `current_success`、`current_error`、`stale_callback` 及内部 request 序号，不记录账号或内容标识。
- 匿名补源的同 ID、公开状态和无 Cookie 边界继续适用；不复制原账号凭据，也不把补充源可用性当作用户权限。

本轮依据：[tv6.3 decoder/first-frame/prewarm notes](tv6.3-decoder-prewarm-notes.md)、[visibility/request attribution audit](../../visibility-audit/findings.md)。当前实现与最终验证以本节和本轮报告为准，不沿用下方历史通过数或旧自动升级结论。

独立 harness 1.2 的 TextureView/SurfaceView 真实窗口均通过“评论关闭 → 第一次新 Back 关底栏 → 第二次新 Back 开导航”，导航空闲隐藏测得 4502ms。CommentDrawer 与 ExitConfirmation 按 key/downTime 修复 Dialog 吞掉 UP 后误吞新 Back 的问题，新增 6 项 QA 已包含在 UI 总数；证据见 [运行报告](../../../carplay-tv-emulator-harness/evidence/runtime-report.json)。模拟器为 1920×1080、240dpi、ARM64，`tv_1080p` 仅为硬件 profile，基础镜像是 Google APIs phone，无 `television` 配置；原 APK 安装返回 `INSTALL_FAILED_NO_MATCHING_ABIS`。harness 不等于原 ARM32 整包测试，也不证明电视的解码、首帧性能或缓存命中。测试完成后关闭模拟器释放资源，保留 AVD。

## 历史记录：早期 tv6 pipeline

以下保留早期实现、测试及当时拟定的电视验收。后续 tv6.1 已取消首帧后自动升级，tv6.3 又修正播放器归属与实际首帧 gate；本节不是当前运行规范。

Production changes are limited to `MediaSourceResolver.java`, `QualityPolicy.java`, and additive registration in `FeedModes.java`. The original logged-in recommendation transport, returned Aweme order, account data, and global client aid remain intact. The parent thread handles UI visibility, APK packaging, installation, and television verification.

### Historical network isolation

The APK already contains OkHttp (`bb.x`, fresh builder `bb.x$b`). The resolver creates its own instance, explicitly installs `bb.m.a` (`NO_COOKIES`), clears both interceptor lists, disables shared response caches, uses `Proxy.NO_PROXY`, and disables redirects and automatic retries. Its normal system TLS trust and hostname validation remain unchanged. It does not use `HttpURLConnection`, the app's native Retrofit/TTNet client, the default URL handler, or a process-global CookieHandler.

Only three fixed public headers and static compatibility query fields are supplied. No account cookie, authorization header, actual device identifier, iid, local model, or native account interceptor is read or copied. The only content-specific query value is the original recommendation's exact numeric video ID. Request URLs, IDs, titles, cookies, and media tokens are excluded from telemetry.

The shipped no-cookie bridge and builder mapping were checked directly in `smali_classes5/bb/x$b.smali`, `bb/l0/f/a.smali`, and `bb/l0/f/e.smali`. The default jar supplies an empty outbound cookie list, and the no-cookie singleton makes response-cookie storage return immediately.

The ordinary public endpoint remains `/aweme/v1/external_feed/` with the previously tested6383 request profile. `parseSameId` requires successful status and exact string ID equality, extracts only that item's `video`, and discards every other returned recommendation. The endpoint may ignore `count=1`; those extra Awemes never enter the original feed. The local Gson only populates native `SerializedName` wire fields, excluding Atomic, player, and other runtime state while preserving native constructors.

### Historical scheduling and integration API

- `MediaSourceResolver.registerFeed(originalAwemes)` records original ID/video association and original ordering only. It performs no HTTP and changes no model or list.
- `QualityPolicy.onPlaybackStarted(video)` updates normal diagnostics and asks the resolver for current plus one original next item. A single daemon worker services a queue containing at most those two desired IDs. There is no synchronous HTTP in native source selection.
- `cachedVideo(originalVideo)` is a pure memory lookup. The quality selector combines genuine original and supplemental returned sources, applies the same target ranking/hardware checks, restores real codec metadata, and preserves the selected source's own URL/hash/expiry. The original source list/model is not overwritten.
- The cache holds at most16 media-only entries for120 seconds. Failures use a30-second cooldown. Original batch registrations are bounded to four batches of32 weak video references.
- Connect timeout is2 seconds, read/write timeouts2.5 seconds, decoded response body at most1.5MiB, with a5-second cancellation watchdog and elapsed-time checks. The system DNS resolver may take time to honor cancellation; the worker can remain occupied until that platform operation returns. The main/UI thread never waits for it, and no replacement worker or unbounded queue is spawned.
- Navigation removes queued old-next work and cancels obsolete active calls. Stale results are discarded. GUI callbacks recheck generation, exact original video reference, native current model, visible playback page, and native playback state before any reload.
- `QualityPolicy.setSourceUpgradeVisible(boolean)` defaults to false. The parent UI supplies actual page/window visibility. A false→true transition checks already-cached media without another request. A cached-next race between native selection and playback-start also schedules a guarded recheck.
- A strictly higher-resolution supported new source uses the original Stop(reset=false)→Play path with saved progress/speed and normal pause restoration. It does not emit Complete or change recommendation identity. The selected-model guard prevents repeatedly inspecting/reloading the same supplemental source. Pure upgrade planning examines a new unused media model, avoiding typed-getter side effects on the currently playing address.

Unlisted typed primaries remain supported from the earlier verified candidate. Their unknown FPS remains0 and bitrate uses the native unknown sentinel−1; Atomic is cleared rather than populated with a fabricated BitRate. Listed candidates retain the real returned BitRate, including supplemental list variants. Primary deduplication considers all returned lists so a known60fps or unknown-codec representation cannot reenter through a primary with unknown FPS.

### Historical verification completed

`python3 work/carplay-tv-hook/quality-research/tv6/run-tests.py` passed:

-64 resolver pipeline checks: exact-ID parsing, ignored unrelated recommendations, native Atomic initialization, no registration request, current/next order, nonblocking start, no original mutation, hidden/current-model guards, cached visibility upgrade, Stop→Play progress/speed/identity, real supplemental Atomic, independent decoded diagnostics, no repeat upgrade, original expiry, no-cookie/interceptor/proxy/cache/timeouts, stale-call cancellation, bounded queue/cache/batches, failure cooldown, body limits, and watchdog cancellation/cooldown.
-88 existing primary fallback checks plus original policy17, codec18, capability/diagnostics48, reload33, and native static contract15 checks. Total283 counted checks, plus FeedModes behavior regression and the native no-cookie static contract.
- All production Java compiles for Java8 against Android34. All production classes pass D8 min-api21. Test fixtures never enter production output.

One additional normal anonymous computer request used the exact production query/header shape and no timestamp/signature additions: HTTP200, status0, exact saved target ID found,509974 response bytes, genuine returned AVC/HEVC list maximum1080. See `../public-profile-probes/tv6-production-query-contract.json`. This validates the server-facing request shape, not Android's reflected network adapter or television decode.

### Historical television acceptance plan

No television action was performed by this child task. Earlier tv5 only decoded576 short-edge. A successful tv6 run should separately show `mediaResolve=resolved`, `mediaUpgrade=576->1080`, `qualityPick=1920x1080 ... source=resolved`, and a genuine `decoded=1920x1080` callback. Source dimensions or a1080 target alone are not proof of decoding1080. Some same-ID responses legitimately top out at720; the UI must continue to report their actual selected/decoded dimensions honestly.

Verify the original login/recommendation identity, remote navigation during an active lookup, next-item prefetch, progress/speed, paused upgrade, background/menu visibility guard, fallback on API failure, and actual decoder/frame behavior on the TV. Normal source/DRM/auth restrictions remain native behavior; this resolver does not sign, authenticate, or bypass them.

## 历史记录：tv6.1 离线播放稳定性更新

2026-11-02：在原生 `o.w` 选址前加入最多 1500 ms 的异步准备窗口。源就绪、失败缓存或超时后沿原生 Play 继续一次；晚到的高清源只留给后续播放，不再对正在播放的视频执行 Stop → Play。用户明确修改画质仍通过原生停止、重建播放流程保留进度、速度与暂停意图。手动画质使用同一精确档位优先策略，未来视频的源选择及缓存沿用它；自动保留原生自适应逻辑。缺少对应档位时由 `fallbackReason()` 报告当前可用源。

每次原生开始播放都推进一个滚动窗口：当前视频加后两条做有界地址准备，仅下一条缓存开头数据。地址解析单工作线程，来源模型缓存上限 16 条、成功两分钟、失败冷却 30 秒。下一条的缓存待当前解码信息出现后启动，使用原生 Exo `SimpleCache`、原生表示层缓存键及 `CacheWriter`，每条最多 2 MiB、传输工作缓冲 64 KiB、一个低优先级线程。4 秒发出合作式取消，阻塞网络读取仍受原生网络超时约束，不能称作 4 秒硬截止。视频或画质改变会取消旧任务并保留最新下一条。TT 播放器沿用其原有预加载，不额外下载一个它无法使用的 Exo 缓存。

原生磁盘缓存继续使用 `LeastRecentlyUsedCacheEvictor`。静态构造代码读取 `VideoPreloadParams.max_disk_cache_size`，默认 50 MiB；远端配置可以覆盖该值，电视当前实际容量尚未读取。新增缓存没有第二个播放器或独立全视频内存缓存。

源补充仍仅接受相同视频 ID 的公开媒体模型；显式删除、非公开、私密状态优先于任何已有缓存。匿名响应未声明公开则不能作补充源。账号、推荐顺序、原生安全检查和 URL 获取错误处理保留。两条原生“非公开”路径分别记录 `visibilityFailure=native_safety` 与 `visibilityFailure=native_redirect`；日志只含技术状态，不含账号、视频 ID、URL 或令牌。没有据此声称电视上此前错误已定位。

菜单和导航可通过 `AutoAdvance.setInteractionBlocked()` 暂停自动跳下一条资格，临时阻塞不修改原生保存的连播设置，也不会在关闭菜单时主动补发连续跳转。解码尺寸回调检查当前解码器实例和原生当前视频；HUD 中尺寸来自解码回调，帧率和码率标为“源”参数，未知显示 `—`。

复现补丁：`patch-playback-gate.py`、`patch-visibility-diagnostics.py`。修改已应用到本工作区 decoded APK。运行 `python3 work/carplay-tv-hook/quality-research/tv6/run-tests.py` 可重新检查；报告记录五个播放辅助 Java 文件和六个原生 smali 文件的哈希。当前验证为 JVM 假传输、原生静态契约、Java/D8 编译；未操作电视，实际缓存命中与播放流畅度仍需真机验收。
