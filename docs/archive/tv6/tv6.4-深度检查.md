# tv6.4 深度检查与修复记录

状态：tv6.4 生产构建及签名验证通过；最终 UI **41 套/325 项**通过，失败/错误/跳过均为 0；画质与预载 **634 项编号检查**通过。本地审计和组件级模拟器检查阶段**未连接或操作电视**；随后经用户授权，tv6.4 已覆盖安装并启动，仍没有真实 TCL 性能结论。下文不沿用 tv6.3 的测试数字。

## 后续授权安装状态

2026-11-02 经用户明确授权，tv6.4 已通过 TCL 多屏互动覆盖安装并启动，版本 `9902011 / 9.9.2002-tv.6.4`；电视实装 APK 的 SHA-256 与本次发布包一致，`am start -W` 返回 `Status ok`，前台 Activity 已确认。未卸载、清理应用数据或执行账号操作，代理值仍为 `null`、未修改；登录保持未单独检查。本次仅验证安装与启动，没有操控播放或完成性能回归。 实装 SHA-256：`98878043f901f65667787436a04901750474b100b4f256ec5c1a4f76f77bee44`。证据：[电视安装核验](../../../work/carplay-tv-hook/tv6.4-device-check.json)。以下“本地检查”说明保留当时未动电视的边界，安装结果不替代播放验收。

## 检查范围与验收边界

本轮检查播放准备与画质选择、进度采样和跳转、封面首帧交接、导航及按键归属、原生弹窗、评论抽屉、观看历史、布局恢复与生命周期。现有交互规则继续保留：一级和二级导航在左侧展开，二级右键进入内容；播放时上下切视频、左右调进度；底部操作栏打开后默认定位点赞，方向键只移动焦点，菜单/返回或明确应用设置后收起。

本地验证分三层：

- **源码及原生结构核对**：确认反射字段、原生播放器线程和回调归属，定位能由实际调用链证明的问题。
- **离线回归**：Robolectric 和独立 fixture 覆盖异常时序、缺失按键 UP、窗口焦点返回、原生对象替换、取消和释放。fixture 不等于服务端或原 APK 的完整运行。
- **Android 模拟器组件测试**：独立 harness 直接编译部分生产 UI 类，覆盖真实 Android 窗口、SurfaceView/TextureView、按键和生命周期。原生 pager、QualityPolicy 及线上内容由本地 fixture 提供；**完整 ARM32 车机 APK 未在该 ARM64 模拟器验证**，不能据此宣称 TCL 的网络播放、硬件解码、真实推荐/账号/评论链路或整包兼容性通过。

模拟器脚本仅面向明确指定的 `emulator-5554`。本地检查阶段未连接电视；电视的首帧耗时、清晰度、实际缓存命中及切换闪屏仍待以后受控实测。

## 1. 播放准备、画质及进度响应

**问题与证据**

- 同一 video 对象重新 prepare 时，可能沿用前一播放会话的 `currentReady`，把尚未出首帧的新会话当成已经就绪。
- 选择自动画质后，补充高画质源的在途请求和队列仍可能继续，产生当前策略用不到的查询。
- listed 高档源只检查 URL 列表非空，非法 URL 可能被当作可用高档并挡住有效低档源。修复前的确定性失败记录见 [playback-before.txt](../../../work/carplay-tv-hook/tv6.4-audit/playback-before.txt)。
- 原生 AsyncPlayer 的 position/duration 包装 getter 会向内部线程投递任务并分别等待至多 500ms。底栏刷新顺序读取这两个 getter，播放器线程繁忙时会直接拖慢 UI；这种机制不能仅归因于网络慢。

**修复**

- 播放准备和首帧就绪绑定新的会话；同对象重播也不能沿用旧首帧状态。
- 自动画质取消不需要的补源任务，保留原生自动选源和原生预载流程。
- 源选择先检查真实有效的播放地址，再按目标画质及解码支持排序；不改可见性或访问控制参数，不把缺失高画质描述为已有高画质。
- 新增 `PlaybackSnapshot`：在既有 AsyncPlayer 的原生 Handler 上组合读取位置和时长，UI 只取本会话缓存；尚未采到时显示 `— / —`。最多一个待执行采样请求，按需节流，不另建播放器或持续轮询线程。
- 真实 AsyncPlayer 的 seek 在同一原生线程执行时读取准确位置和时长、按边界裁剪后调用内部 seek。合并排队输入时保留方向反转的顺序，旧会话任务不能作用于新视频。
- 底栏时间文本只在整秒或可用状态变化时更新；进度绘制仍使用实际采样值。触摸 seek 校验完整手势、指针及播放会话，取消、未配对 UP 或切视频后的旧 UP 不再提交跳转；收起菜单时立即取消触摸，不等淡出动画结束。

**验证与限制**

独立播放 fixture 覆盖重 prepare、AUTO 取消、非法源回退、采样时序和旧会话丢弃；底栏 QA 覆盖取消触摸、手势跨会话、未知进度和设置操作。最终结果入口为 [播放审计](../../../work/carplay-tv-hook/tv6.4-audit/playback.md)及 [统一结果](../../../work/carplay-tv-hook/quality-research/tv6/test-results.json)。`playback-after.txt` 为追加最后两个 AUTO 回归之前的中途记录，不作为最终计数。

本轮没有测量电视上的实际响应提升，也没有证明宽带、CDN 或硬件解码已无瓶颈。暂停/恢复的 `togglePlayback` 和明确切画质的 `applyCurrentQuality` 仍各保留一次准确同步位置读取，不能把进度采样和 seek 修复表述成所有播放器调用均已异步化。

## 2. 首帧交接、封面及评论抽屉生命周期

**问题与证据**

- `TransitionPolicy.Reveal` 捕获旧 surface；同一 holder/model 替换渲染目标后，旧目标 detach 会令布局稳定检查一直等待，封面可能不再消失。修复前回归明确失败于替换 surface 的首帧不能完成自身交接。
- `CommentDrawer.release()` 先调用普通关闭流程，可能在根控制器已移除 Handler 任务后，又通过 `onClosed` 新增恢复底栏的延迟任务。销毁不应表现为一次用户关闭。

**修复**

- 把 surface 身份纳入首帧状态代次和迟到回调检查；替换目标必须等待自己的首帧及稳定绘制边界，旧回调不能移除新封面。
- 评论抽屉释放先标记已释放，直接清理视图、动画和视口，再关闭原生对话框；不再触发用户关闭的回焦回调。

**验证**

覆盖旧 surface detach 后替换、新目标无首帧时保持封面、过期回调无效，以及释放抽屉后不排入用户回焦任务。真实窗口与生命周期证据见 [渲染审计](../../../work/carplay-tv-hook/tv6.4-audit/rendering.md)和 [模拟器证据目录](../../../work/carplay-tv-emulator-harness-tv6.4/evidence/final/)。这验证的是所覆盖组件的交接逻辑，不能替代 TCL 实际视频合成与闪屏验收。

## 3. 导航、按键归属和异步回焦

**问题与证据**

- 导航收起后，原关闭按压的重复 DOWN 会泄漏给内容层；关注直播栏及历史列表若丢失关闭 UP，按 keyCode 保存的旧保护又会吞掉后来的新按压。
- 二级右键进入内容的布尔保护依赖 UP 清除。窗口切换丢失该 UP 后，新的右键可能一直无法调节进度。
- 原生评论或退出确认关闭时，窗口焦点不一定立即回来；过早放弃恢复会丢失菜单焦点，迟到恢复又可能覆盖用户刚作出的新操作。
- 自动连播的交互阻塞状态原先可能停留在失焦期间的值。直接把每次 tick 当作交互更新，又会不停延后导航自动隐藏期限。

**修复**

- 使用 `keyCode + downTime` 区分原按压和下一次新按压：吸收原手势的 repeat/UP，缺 UP 后允许新的首 DOWN 进入当前页面。TvControls 与 NavigationController 的右键交接遵守同一规则。
- 评论恢复按代次、原视频身份及窗口焦点验证，并在新输入或新的打开操作发生时取消旧恢复。退出确认的待恢复任务同样在新输入时取消，任务执行前再次确认仍处于待恢复状态。
- 将交互阻塞同步和“用户发生一次交互”的计时分开：焦点回来后自动解除临时阻塞，普通观察和 tick 不重置导航的空闲隐藏期限。

**验证**

覆盖长按关闭、丢 UP 后新 Back/Right/确定、旧 UP 与新手势交错、窗口延迟回焦、用户新输入抢先，以及菜单常驻和导航空闲隐藏。详细源文件、独立验证方法见 [导航审计](../../../work/carplay-tv-hook/tv6.4-audit/navigation.md)与 [宿主审计](../../../work/carplay-tv-hook/tv6.4-audit/host.md)。新增场景在旧实现上的失败证据见 [host-before.log](../../../work/carplay-tv-hook/tv6.4-audit/host-before.log)，修复后定向回归见 [host-final.log](../../../work/carplay-tv-hook/tv6.4-audit/host-final.log)；触摸淡出边界见 [playerbar-final.log](../../../work/carplay-tv-hook/tv6.4-audit/playerbar-final.log)。

## 4. 布局、原生内容与观看历史

**问题与证据**

- 导航展开时原生内容尚未挂载，或内容实例替换但 overlay 尺寸不变，原视口逻辑不会再次压缩新内容。
- 通用内容导航临时设置的 focusable/focusableInTouchMode 没有还原；已从原树移除但复用的控件也会留下适配状态。
- 桌面栏只保存首次高度与 alpha，释放时无条件写回，可能覆盖原生运行期间的新布局。
- 宿主强引用所有曾隐藏的控件直到 Activity 关闭；已离开内容树的旧视频控件不能及时释放，适配状态也会跟着离树控件保留。
- 直播 pager 更换 adapter 的过渡期间，旧字段模型仍能暴露旧栏目和 index。
- 历史重放之前根控制器会先 blur；如果原生详情路由拒绝打开，列表原本不能恢复遥控焦点。原生离开“我的”也可能留下仍显示的历史层。

**修复**

- 在现有刷新周期检查内容实例、host 尺寸和原生位置，必要时还原旧目标并更新新目标；未变化的帧不重新设置变换，不重建 decoder surface。
- 保存临时修改过的控件属性并在离场恢复，包含已离树控件；后续原生修改仍归原生所有，不强制覆盖。
- 桌面栏遇到原生新的非隐藏值时更新还原基线，释放仅还原仍为本层隐藏值的属性。
- 宿主隐藏记录改为弱键，并在已有刷新周期还原、移除已离开宿主的控件；仅恢复仍为本层 `GONE` 的属性，保留原生随后更新的可见性。
- 直播栏目增加 pager/adapter 身份校验，未一致时不暴露旧栏目；选择仍调用原生 TabView 回调。
- 历史路由失败时恢复此前的内容焦点；原生当前板块已离开“我的”时隐藏本机历史层。已有记录继续按数据变更版本刷新，没有新记录时不反复重绘。

**验证**

覆盖迟到内容、同尺寸替换、原生属性更新、反复进入退出、离树控件恢复、旧直播 adapter 不可点击、历史路由拒绝后的继续操作和原生板块切换。My 全宽和社交列适配沿用已有明确结构，不增加全树逐帧布局，也不替换原生列表、点赞、收藏或评论提交逻辑。

## 5. 读写边界与未改动项

- SocialActions、CommentActions 的读取不提交操作；显式操作在主线程验证当前视频或评论 session 后调用原生监听器。`DISPATCHED` 只代表原生回调已执行，不代表服务器成功。
- ProfileActions 继续使用原生我的页和原生栏目选择，不虚构登录状态、不重建个人页。
- WatchHistory 仍只持久化本机有界元数据；重放使用 aid 经原生详情路由重新请求，不保存播放 URL、令牌或整个 Aweme。旧版没有记录的观看不能追溯补回。
- PrivacyControls 保持拒绝优先和用户显式选择；NativeAccount 保留原生登录、IME 与阻塞窗口检查。此次未把账号或可见性检查当作性能问题绕过。
- 本轮未发现需要改动 RightViewport、ProfileContentLayout 既有目标恢复及属性所有权机制的确定性问题。

## 最终验证与产物

- UI：**41 套/325 项**，失败、错误、跳过均为 **0**，见 [qa-summary.json](../../../work/carplay-tv-qa/build/qa-summary.json)。报告中的 `target_apk_sha256` 指原车机基底，当前发布 APK 校验值以本节为准；报告另记录本轮生产扩展源码和测试源码哈希。
- 画质与预载：**634 项编号检查**，其中 resolver 292、原生 gate/cache/visibility 37、Transition/AutoAdvance 44；另有混合流及 NO_COOKIES 静态约束。见 [test-results.json](../../../work/carplay-tv-hook/quality-research/tv6/test-results.json)和 [tv6.4-run.log](../../../work/carplay-tv-hook/quality-research/tv6/tv6.4-run.log)。
- 生产 APK：[抖音tv版 for 决明-tv6.4.apk](../../../outputs/%E6%8A%96%E9%9F%B3tv%E7%89%88%20for%20%E5%86%B3%E6%98%8E-tv6.4.apk)，`versionCode=9902011`，`versionName=9.9.2002-tv.6.4`，构建和签名验证通过。
- APK SHA-256：`98878043f901f65667787436a04901750474b100b4f256ec5c1a4f76f77bee44`。

最终组件 harness `1.3-test / 4` 的 10 份直接编译生产源码哈希与最终工作区一致，已安装 harness APK 的哈希与构建产物一致。TextureView 和 SurfaceView 各验证正常触摸只 seek 一次、CANCEL 后 UP 不 seek、底栏淡出期间仍可见的旧 UP 不 seek；最终针对性检查组均通过。

此前压力构建保留 40 次导航动画打断、24 次评论开关、同 model 换 surface、后台暂停/位置恢复、Activity 重建与显式退出证据。它与最终组件 APK 仅差 `PlayerBar.exitFocus` 取消触摸这一行，另外 9 份生产类相同；最终构建重测该改动涉及的两种 renderer 手势，不把此前压力矩阵说成全部在最终包重跑。初轮发现并修复的 harness 自身后台位置恢复问题单列为 fixture 问题，不计作生产缺陷。

[最终运行报告](../../../work/carplay-tv-emulator-harness-tv6.4/evidence/runtime-report.json)记录环境为 Google APIs **phone** Android 30 ARM64，1920×1080、240dpi、SwiftShader；`tv_1080p` 仅是硬件 profile。10 份生产 UI 类直接编译，但 NativeActions、CommentActions、QualityPolicy/PlaybackSnapshot 与 pager 为本地 fixture。没有运行完整 ARM32 车机包，没有运行其原生 TT/Exo、ViewPager2 或线上媒体服务；生产异步采样的行为由离线 fixture 和契约检查验证，不能宣称已经在该模拟器中运行原 AsyncPlayer。

采集的应用日志未出现 FATAL/ANR/媒体准备错误；宿主 SwiftShader 仍记录 424 行 ColorBuffer 相关错误，报告保留该证据，不声明系统日志零错误。退出后的稳定对象观察为 Views/ViewRootImpl/Activities 均 0，只说明这次有限观察，不等于完整内存泄漏或硬件性能测试。模拟器已关闭，AVD 保留。

本地交付阶段未触发电视安装；后续用户授权的覆盖安装与启动已单独核验。继续进行受控电视实测时，再验证实际分辨率与源选择、连续切换闪屏、首帧及缓存命中、登录/评论返回、同一视频重新起播、导航恢复与长按边界。历史 tv6.3 证据仍见 [tv6.3 播放排查](tv6.3-播放排查.md)、[冻结 UI 报告](../../../outputs/tv6.3-原生回归.json)和 [发布检查](../../../outputs/tv6.3-发布检查.json)。
