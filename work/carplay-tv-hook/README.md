> 历史开发记录：以下旧状态与验收数字仅代表当时快照。当前入口、最新安装包和未完成事项以根目录 README.md、docs/项目状态.md 为准。

# 抖音车机 TV 遥控改造

当前本地候选为 **tv6.7**，`9902014 / 9.9.2002-tv.6.7`。新增2K档位和作者作品入口；个人作品六列、历史封面、返回保留适配；首帧缓冲确认和复用缩放重置。UI353项、画质/播放1000项检查通过，1080p模拟器组件10项清晰度、6项作者导航、14项转场/缩放通过。尚未安装此版，电视仍为tv6.6；完整ARM32/线上作者接口/TCL硬解与黑帧效果未在模拟器验收。

[说明](../../docs/tv6.7-电视体验修复.md) · [APK](../../outputs/抖音tv版%20for%20决明-tv6.7.apk) · [发布检查](../../outputs/tv6.7-发布检查.json)。APK SHA-256：`81ef1abd9b055e91bde3573d988a1a41ec2f4a6a2b9afc66e13b45403352dde0`。

## 历史交付：tv6.6

历史交付为 **tv6.6**，`9902013 / 9.9.2002-tv.6.6`。修复公开补源遗漏 Referer、CDN 失败误报“非公开”，加入同档恢复、后两条有界预检和硬件解码能力筛选。UI 336 项、播放/选源 983 项、模拟器网络 19 场景/111 断言、UI/转场组件 11 项通过；完整生产构建与签名通过。**tv6.6 已覆盖安装到电视，包版本与 SHA-256 一致，启动后前台已确认；本次未测试播放性能。**

当前 ARM64 模拟器不能运行原 ARM32 整包；TT/MDL 内部转发、电视实际硬解和闪屏效果仍待实机验证。网页 2K 已在独立原生播放器解码到 2560×1440，但未集成自动网页选源。

说明：[tv6.6 播放源恢复与预检](../../docs/tv6.6-播放源恢复与预检.md)。APK：[抖音tv版 for 决明-tv6.6.apk](../../outputs/抖音tv版%20for%20决明-tv6.6.apk)，SHA-256 `2d2515229df8287a2543ed9cd5fb05be5eb8ec74de3d1560b34bb7cca9874d65`。

## 历史交付：tv6.5

历史交付 **tv6.5**，`9902012 / 9.9.2002-tv.6.5`，生产构建、签名与版本验证通过。最终 UI **42 套/336 项**通过（失败/错误/跳过均 0），画质与预载 **702 项编号检查**通过，组件模拟器 **11 项定向检查**通过。**tv6.5 已覆盖安装到电视并启动，切片/黑帧效果未实测。** 详见 [tv6.5 切换衔接修复](../../docs/tv6.5-切换衔接修复.md)。

实装更新（2026-11-02 21:36，Asia/Shanghai）：用户在 TCL 系统确认后，实装版本/哈希与发布包一致，启动 `Status ok`、前台已确认。未卸载、清数据或执行账号操作，代理仍为 `null`、未修改；登录保持未单独检查。此次只核验安装与启动；此前关机后的本地修复阶段未连接、唤醒、推送或安装电视。证据：[tv6.5 安装核验](tv6.5-device-check.json)。

APK：[抖音tv版 for 决明-tv6.5.apk](../../outputs/抖音tv版%20for%20决明-tv6.5.apk)，SHA-256 `3a220886ae1085df8b84f6f275e0ab879b0872e37a36424e4ac2c97412ff3278`。本地检查不代表电视物理黑帧、缓存收益或切片速度已验收。

tv6.4 经用户授权覆盖安装并启动，版本 `9902011 / 9.9.2002-tv.6.4`，实装哈希与发布包一致。安装阶段未卸载、清数据或执行账号操作，代理值 `null` 未修改；登录保持未单独检查。随后授权采集的手动/自动切片现象见 [运行证据](tv6.5-audit/runtime-evidence.md)，不是完整电视性能验收。安装记录见 [安装核验](tv6.4-device-check.json)。

这是当前个人电视改造工程的 Java 扩展和补丁脚本目录，尚未建立 Git 仓库，也没有上传远程仓库。应用显示名称精确为“抖音tv版 for 决明”；本 README 将 tv6.6 本地验证与 tv6.5 及更早版本的冻结证据分开记录。

以用户提供的车机 APK 9.9.2002 为基础，保留原生播放器、推荐、登录、缓存等已有行为；独立包名 `org.tv.douyin.carplay`，不覆盖 `com.ss.android.ugc.aweme`。这里不是从零实现的官方客户端，也不是用网页播放视频。

## tv6.5 本地修复与验证

- 可见原生 current + next2 准备窗口在导航返回复用页面时恢复；菜单、导航、评论、原生阻塞窗口和失焦期间不把后台保留页当作当前页。最高/手动画质偏好和有界预载不变；仅可见 Aweme、同一 Video/active decoder、首帧会话一致且原生 Playing/Paused 时恢复 next1 资格，Preparing/Stopped 与新会话不能冒用。
- 封面交接使用两次实际稳定 OnDraw 与真实 Surface 身份/valid 检查，detach 清理旧观察；同 View 换输出或无效 Surface 不复用旧资格。OnDraw 不是 GPU/电视呈现 fence；同包装对象的不可见 native backing 更换仍依赖原生 preparing/showCover，不声称电视黑帧已消除。
- 隐藏导航跳过账号/栏目行重复刷新，保留原生 strip、迟到子栏和 viewport 检查；打开时读最新原生模型。社交扫描排除自建 overlay。
- 手动切片增加低频 begin/dispatched 诊断，拆分事件年龄与 pager 调用时间；无视频 ID、URL 或账号数据，不把它当作物理屏幕时延。

证据见 [宿主审计](tv6.5-audit/host.md)、[导航审计](tv6.5-audit/navigation.md)、[播放审计](tv6.5-audit/playback.md)、[转场审计](tv6.5-audit/transition.md)和 [运行证据](tv6.5-audit/runtime-evidence.md)。先行 64 项导航/布局与 5 项宿主接线已包含在最终 42 套/336 项 UI，不额外相加；702 项编号检查中 resolver 339、native gate 45、Transition 57，生产 javac/D8 通过。

[组件模拟器报告](../carplay-tv-emulator-harness-tv6.5/evidence/runtime-report.json)的 11 项含环境/安装哈希检查及实际 Android MediaPlayer、TextureView/SurfaceView 交接与导航/评论恢复；10 份直接编译生产源码哈希一致。该环境为 ARM64，未运行完整 ARM32 车机包、原 TT/Exo 或线上推荐/画质/缓存，也未重跑旧版完整压力矩阵。测试后模拟器已关闭。现有两段 tv6.4 录像负载和内容不同，自动只有一次切换；图标横移误读已撤回。

## 历史记录：tv6.4 深度检查修复

该版生产 APK 构建及签名验证通过，UI 41 套/325 项、画质与预载 634 项通过。冻结结果为 [原生回归](../../outputs/tv6.4-原生回归.json)和 [发布检查](../../outputs/tv6.4-发布检查.json)，不使用后续共享 build 报告代表 tv6.4。

- 修复缺 UP 锁右键/返回、长按尾部穿透和评论/退出确认迟到回焦覆盖新操作；普通 tick 不延后导航空闲隐藏。
- 底栏改读 PlaybackSnapshot，未知为 — / —；使用原 AsyncPlayer Handler 采样与准确 seek，旧会话任务无效，取消/跨视频/淡出触摸不提交跳转。暂停/恢复和明确改画质仍各保留一次同步位置读取。
- 同视频重 prepare 重置首帧 ready，AUTO 取消附加补源/前缀查询，非法高档 URL 不挤掉有效低档；预载窗口和原生权限不扩大。
- surface 替换按新目标首帧交接；评论 release 不再触发用户回焦。内容迟到/替换重新退让，原生属性恢复尊重后续修改；历史路由失败恢复焦点，原生换栏清历史层，直播 adapter 过渡不暴露旧栏目。

详细问题、旧实现失败证据与验证见 [tv6.4 深度检查](../../docs/tv6.4-深度检查.md)及 [审计记录](tv6.4-audit/)。

## 当前代码（v5 分支 feat/tv-redesign-v5）

v5 界面按 [tv-redesign-v5.html](../../docs/tv-redesign-v5.html) 重写，旧的左侧双栏导航、统一底栏、评论抽屉、本机历史页、“我的”全宽布局和紧凑社交列代码已删除。只经过源码/smali 阅读、离线编译和 Robolectric fixture 测试，没有在完整应用或电视上运行。

- 宿主与契约：`TvControls.java`（smali 入口 install/key/release，图层栈、按键路由、提示条）、`TvUi.java`（Layer/Host 契约）、`TvStyle.java`（视觉令牌与构件）、`TvActivities.java`（Activity 分类与 intent 参数）、`LegacyChromeSuppressor.java`（隐藏旧车机界面，只改透明度/高度）。
- 全屏与面板：`FullscreenHud.java`（右侧信息列、文案、暂停/进度、爱心、按键提示、关注头像条、只看 @某某）、`VideoPanel.java` + `VideoActions.java`（右侧面板与当前视频原生动作）、`CommentSession.java` + `CommentActions.java`（隐藏原生评论窗口并读取其数据）、`SocialActions.java`。
- 频道：`ChannelList.java`、`ChannelDirectory.java`（原生板块/标签模型与切换）、`ExitDialog.java`、`NativeActions.java`、`FollowActions.java`、`LiveEntry.java`。
- 整页：`GridPage.java`、`ProfilePage.java`、`NativeLists.java`（作品/点赞/收藏/话题/音乐/关注列表）、`SearchPage.java` + `NativeSearch.java`、`SettingsPage.java`、`LoginPage.java`（只有扫码）、`LiveRoom.java`（直播间）。
- 保留的原生桥：`NativeAccount.java`、`HistoryImages.java`、`WatchHistory.java`、`ProfileActions.java`、`ModalNavigation.java`、`PrivacyControls.java`、`FollowContent.java`（只剩 smali 调用的空实现）、`TvTheme.java`（图标字体）。
- 播放核心（未因 v5 改变规则）：`TransitionPolicy.java`、`AutoAdvance.java`、`FeedModes.java`、`QualityPolicy.java`、`MediaSourceResolver.java`、`NativePreload.java`、`NativeRequestGuard.java`、`PublicMediaHeaders.java`、`PlaybackLayout.java`、`AspectSizing.java`、`InlineDualPlayer.java` 及独立播放器相关类。

所有 Java 文件都在 `src/org/tv/douyin/patch`。smali 调用的 48 个 public static 帮助方法由 `tests/check-hook-signatures.py` 检查。

## 在当前工作区构建

从工作区根目录执行：

```sh
bash work/carplay-tv-qa/run-tests.sh
python3 work/carplay-tv-qa/write-report.py
python3 work/carplay-tv-hook/quality-research/tv6/run-tests.py
bash work/carplay-tv-hook/build-offline.sh
```

构建依赖工作区中的 Android SDK、JDK、APKTool、已经打补丁的 `work/carplay-tv-patch`、以及本地更新签名密钥。`build-offline.sh` 使用独立临时 classes/dex 目录，避免打入旧 class；不连接电视。APK 输出到工作区 `outputs`。

`rebalance-dex.py` 将未修改的 Gson 类移至空余 DEX，保持原类名和内容，并在 `dex-relocation.json` 记录逐文件哈希，避免原 classes4 的 65,536 方法引用上限。

`patch-*.py` 是局部补丁生成器，不是独立完成初始克隆 / 重命名 / 解包的可移植工程。重新从原始 APK 开始，需要复现本工作区中保留的初始包名、资源及 DEX 调整；不能仅克隆此扩展目录便承诺一键重建。

## 当前交互依据

完整规则以 [电视端交互设计](../../docs/电视端交互设计.md)（v5 约定）为准；v5 之前的规则归档在 [archive/电视端交互设计-tv6.7.md](../../docs/archive/电视端交互设计-tv6.7.md)。v5 要点：

- 全屏：上下换一条，左右快退/快进 10 秒，确定暂停，长按确定点赞；菜单打开右侧面板，返回打开左侧频道列表。
- 频道列表里按返回弹出“退出抖音？”，默认“取消”，选“退出”后按确定才退出。
- 原生隐私、登录、协议窗口先拿按键；任何图层打开时暂停自动连播、不升级播放源。
- 登录只有扫码，协议勾选前二维码被遮住；原包没有手机号登录。

## 渲染与播放准备

v5：面板滑入 180ms、收起 150ms，只动位移和透明度；右侧面板打开时视频只做合成层等比缩放（系数 (W−640)/W），不重建解码画面。动画中不每帧重新布局，不使用实时模糊。（tv6.x 的 344px 导航与 118/260px 底栏已随旧界面删除。）

手动 720P / 1080P 按目标选源并用于预加载；缺档时回退并说明。自动使用原生策略，“最高”是独立选项。播放前补源等待窗口配置为 1500ms，主线程调度和原生调用使它不能作为端到端硬截止；已出首帧后不会因晚到高清结果自动 Stop → Play。显式改画质仍可重载，并保存播放位置和暂停意图。

tv6.3 在原后台分页返回阶段整理整批已有媒体信息，缓存目标档位与设备能力判断；不修改推荐顺序、原生选源 Atomic、账号或可见性，不并发下载整批视频。补源仍限当前与后两条，前缀缓存只针对下一条。修正 AsyncPlayer 外层/内部播放器识别后，真实首帧单独触发就绪和缓存准备；尺寸通知只更新 HUD。首帧耗时日志测原生 prepare 到实际首帧，不等同于遥控按键到屏幕总延迟。

原生推荐窗口滚动准备后两条的地址，下一条起播数据复用原 ExoPlayer SimpleCache，单任务最多 2MiB、64KiB 读缓冲、单工作线程。4 秒为协作取消请求，阻塞读仍受原生网络超时约束。实际缓存命中、网络弱时的首帧表现需电视验证。tv6.2 已据原生路径证据优化：同一模型中原生已选到精确兼容 720P/1080P 时免去重复补充查询与起播等待；新前台缺源查询只在网络阶段抢占后台，已在本地解析/能力判断的有效响应允许完成；下一条精确原生源前缀不必串行等后续补充源。最高档、目标变化、缺档或不兼容保留有界等待。原生缓存不清空，首帧后不自动重播；详见 [prefetch-notes.md](quality-research/tv6/prefetch-notes.md)。这些是离线确认的等待路径变化，实际电视提速尚未测量。

原版旧重定向回调迟到后可能写入新视频状态，tv6.3 用 `NativeRequestGuard` 在 UI 回调实际执行时复核代次。当前失败仍走原生处理，不屏蔽安全检查或非公开结果。已有日志只能确认一次进入原生重定向失败路径，尚不能把所有“非公开”归因于旧回调。证据见 [播放排查](../../docs/tv6.3-播放排查.md)、[解码器与首帧笔记](quality-research/tv6/tv6.3-decoder-prewarm-notes.md)及 [可见性审计](visibility-audit/findings.md)。

## 借鉴 hongguo-tv

参考 [aston314/hongguo-tv](https://github.com/aston314/hongguo-tv) 的原生按键策略和 UI 焦点逻辑（本地参考提交 `dc23eea`）：当前栏目优先、焦点和已选项分离、顶层弹窗独占操作、长按确定只执行一次、返回逐层关闭。具体来源和边界在 `hongguo-focus-reference.txt`。播放继续使用车机原生播放器。

## 历史记录：tv6.3 本地构建

tv6.3 生产构建及签名验证通过，UI 39 套/295 项、画质与预载 546 项通过，当时未推送电视。APK SHA-256 为 `f05c2482ceba7d606b97049a6d7d4702f3726e43b42f691e4564abdaee2d9399`。冻结证据：[原生回归](../../outputs/tv6.3-原生回归.json)、[发布检查](../../outputs/tv6.3-发布检查.json)、[播放排查](../../docs/tv6.3-播放排查.md)及 [harness 1.2 报告](../carplay-tv-emulator-harness/evidence/runtime-report.json)。这些历史数字不替代 tv6.4 验证。

## 已交付历史：tv6.2

tv6.2 已通过系统安装并启动，版本 `9.9.2002-tv.6.2` / `9902009`，实装 APK SHA-256 与发布包一致。该版最终离线 UI 回归 35 套/264 项，失败、错误、跳过均为 0；画质与预载 403 项编号检查、额外混合流与无 Cookie 约束、生产 javac/D8 及独立关注、评论、退出检查通过，1080p/720p 预览已生成。用户自行体验中，受控实机验收延后；这些数字与旧图不计作 tv6.3 通过证据。

## 已交付历史：tv6.1

以下为旧版交付记录；当前版本的 APK、版本号、哈希和完整验收必须按新构建另记，不沿用旧数据。

版本 `9.9.2002-tv.6.1`，versionCode `9902008`；输出 `outputs/抖音车机遥控整合版-tv6.1.apk`。完整构建包含 `assets/tv` 官方 Material Icons Outlined 字体及 Apache 2.0 许可。`repack-helpers.sh` 仅用于同版本本地基底，验证全部非辅助 DEX 条目逐字节不变，且字体资产与工作区一致。

## 发布与验证边界

生产 APK 为 `outputs/抖音tv版 for 决明-tv6.4.apk`，版本 `9902011 / 9.9.2002-tv.6.4`，构建与签名验证通过；SHA-256：`98878043f901f65667787436a04901750474b100b4f256ec5c1a4f76f77bee44`。最终 [UI 报告](../carplay-tv-qa/build/qa-summary.json)为 41 套/325 项通过、失败/错误/跳过均 0；[画质结果](quality-research/tv6/test-results.json)为 634 项编号检查（resolver 292、原生 gate/cache/visibility 37、Transition/AutoAdvance 44）。

最终独立 harness 的 10 份直接编译生产源码哈希吻合，已安装 harness APK 与构建一致。TextureView 和 SurfaceView 的正常触摸、CANCEL 后 UP、淡出仍可见时 UP 检查均通过。此前 40 次导航动画打断、24 次评论开关、surface 替换、后台恢复及重建/退出压力证据保留；它与最终组件构建仅差 PlayerBar.exitFocus 一行触摸取消，另外 9 份生产类相同，未声称全部压力场景最终重跑。见 [runtime-report.json](../carplay-tv-emulator-harness-tv6.4/evidence/runtime-report.json)。

模拟器为 Google APIs phone Android 30 ARM64 镜像，1920×1080、240dpi，tv_1080p 是硬件 profile，非完整 Android TV 系统。完整 ARM32 车机 APK 未运行；原 TT/Exo、ViewPager2、线上登录/画质/缓存未验证，QualityPolicy/PlaybackSnapshot 等为本地 fixture。采集应用日志未见 FATAL/媒体错误，但 SwiftShader 有 ColorBuffer 宿主错误，不宣称系统零错误。模拟器已关闭、AVD 保留；本地检查阶段未操作电视。后续安装启动已核验，但电视真实帧率、内存、首帧和缓存收益均未下结论。

切画质与暂停/恢复仍各有一次原生同步准确位置读取；本轮消除的是高频底栏 getter 和真实 AsyncPlayer seek 的 UI 等待，不是整个应用所有阻塞。所选“1080P”是目标，HUD 区分实际解码尺寸与源信息，不能声称所有视频均达到 1080 或网页版码率。登录、隐私、可见性与原生失败处理保持权威；不自动同意协议、登录、点赞或收藏。当前完整清单见 [design-qa.md](../../design-qa.md)。
