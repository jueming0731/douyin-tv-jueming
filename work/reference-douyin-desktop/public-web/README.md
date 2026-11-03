# 网页接口可行性：小范围只读补充

时间：2026-11-02。第一阶段做匿名首页 GET、两次相同的匿名 detail GET、包内明文搜索及公开文档查询。第二次 detail 仅核对首个 403 的响应来源。此阶段没有读取现有浏览器 cookie、没有登录、没有执行目标脚本/风控挑战、没有发送写请求、没有连接电视。后续用户授权的已登录 Chrome 观察见末节。这里的网络采集及文本核查为普通工具证据，不冒充 REA Evidence。

## 当前能确认什么

1. `https://www.douyin.com/` 的匿名 GET 返回 200，但内容是风控启动脚本，并非正常首页或 feed 数据。响应正文 72914 字节，SHA-256 `9b56a6acdcb27eb620b5ee1ad870ad67964c70131b6fc31e8bd946b39c1e309e`，保存为 `homepage.html`。响应 cookie 名包含 `__ac_nonce`；正文调用 `window.byted_acrawler`，结合 nonce 产生 `__ac_signature`，再设置 cookie 并重载。元数据在 `homepage-meta.json`，未保存响应 cookie 值。脚本未执行。
2. 此响应没有外部 script src、没有 aweme/v1/web 路径、没有 RENDER_DATA；只有内联脚本。因此这次匿名首页采集无法继续走到公开业务 chunk，也没有得到真实 feed 接口参数或响应。
3. DMG 选取的 34 个明文源中没有 `aweme/v1/web/tab/feed`、`msToken`、`a_bogus`、`X-Bogus` 的字面匹配。只发现 getCsrInitialData/getEnvHeader 等桥接名；主入口受保护。负面结果只针对这 34 个文件，不代表产品不存在相应请求。搜索记录在 `selected-source-auth-search.json`。
4. DMG 里确有壁纸 detail 请求，明确走 JSBridge GET、credentials true、webapp/aid/channel 参数；仅能证明该 helper。不能据此宣称已恢复推荐 feed 鉴权。
5. 所查官方开放平台“查询授权账号视频列表”文档描述 OAuth、video.list 权限、用户授权和 `/video/list/`，它管理授权账号的视频列表；并非个人首页推荐流。查到这一文档不能证明开放平台绝对没有其他接口，也不能把它当成网页版推荐的公开替代品。

官方文档：https://open.douyin.com/platform/resource/docs/openapi/video-management/douyin/search-video/account-video-list/

## 匿名 detail 请求实测

按用户“先模拟请求”的要求，使用已有公开样本同一 ID，向包内已证 `/aweme/v1/web/aweme/detail/` 发送 `device_platform=webapp`、`aid=6383`、`channel=channel_pc_web`，附桌面 UA、Accept 和 Referer，禁用代理，不带 cookie 或签名。结果为 HTTP 403、46 字节 text/plain：`Blocked by ArgusSecurityPlugin Uifid Not Found`。它不是 JSON 内容可见性响应。第二次同请求只核对安全响应头与错误文本，Server 为 TLB、Via 为 CHN-SH-CUCC 缓存节点，结果一致；没有尝试构造 Uifid、签名或绕过挑战。

完整脱敏结果在 `anonymous-detail-baseline.json`。这证明该匿名请求环境不满足此路径的访问上下文，不能证明登录会话不可用，也不能归因于样本私密。没有找到当前第一方主 feed 调用证据，因此未猜主 feed endpoint 试探。

## 对“换网页版接口”的回答边界

可继续验证的方案是：同一个正常网页会话取得它实际返回的推荐数据和播放 representations，然后让电视的原生播放器播放、原生 UI 负责导航。这在架构上能减少整页网页的渲染负担；本次证据尚不能证明完整链路已可用。

不能承诺仅替换 endpoint 即可：首次会话初始化就有风控脚本；用户身份、分页上下文、请求头及可能的签名由完整客户端流程共同管理。当前只证实首页的 __ac_* 启动步骤，没有证实主 feed 必需的签名算法/全部字段，更没有实现它们。公开搜索中的老教程或非官方 API 清单未被当作当前可运行合同。

原生播放也不自动等于更高清：需要从正常会话返回的数据核实 resolution、bitrate、codec、备选 URL、期限；随后确认电视硬件能解码该 representation。当前没有真实网页版视频响应，不能声称它必定返回比车机版更高清的源。

## 后续验证应先取得的最小证据

在用户正常访问、由用户完成登录/验证的同一网页会话中，只读观察实际推荐请求及其返回数据；保留脱敏后的字段结构和请求阶段，避免把 cookie/token 放入代码、报告或分享日志。先验证同一条 aweme 的选源与原生播放，再验证分页、去重、切换和短窗口预加载。若需要重新验证账号或内容权限，应回到正常会话流程；传输/签名失败不能转换为“非公开”。

本补充不包含主 feed 的稳定 API 合同、可搬用签名实现、任何账号凭据或生产改动。

## 后续：用户已登录 Chrome 的实际响应

2026-11-02 22:28–22:34，用用户自己已登录的 Chrome 正常推荐翻页。上面“没有真实网页视频响应”等表述仅限早期匿名阶段，当前已经取得正常 feed 的请求证据和响应结构。

- GET `/aweme/v1/web/tab/feed/` 返回 200；Preview 显示 `status_code=0`、`has_more=1`，一批 8 条。
- 成功请求带 `uifid`、`msToken`、`a_bogus`、`verifyFp`/`fp`、`timestamp`、`x-secsdk-web-signature` 等。仅记录字段名，不保存值；没有证明每个字段必需，也未实现生成逻辑。
- 第一条当次响应抽查为 5 个 720 档位，其中 AVC MP4 为 720×1280、30fps、482007bps；同档的 url_list 按顺序提供 `v11-weba`、`v26-web` 和原始 play endpoint。其 status 明确表示非删除、非禁止、非审核中、private_status=0。
- 第二条视频元数据为 1920×1080，22 个档位，包括 1080p MP4 965317bps、1080p DASH 906065bps，以及 HEVC 和较低档位。这些仅是当次响应，不是已验证的作品最高档位。
- 原始 CDP getResponseBody 因工具仍在处理暂停的文档响应而不可用；改用原生 DevTools Preview 检查。没有复制 Cookie、导出 HAR、保存完整响应或重放签名请求。
- 没有主动提交点赞、收藏、评论、关注、账号变更或操作电视。网页正常访问自身仍会产生遥测。DevTools 和本次临时标签页已关闭。

脱敏记录：[logged-in-chrome-observation.json](logged-in-chrome-observation.json)。可继续验证正常会话数据→原生播放的架构，但它尚未接入电视 APK，长期会话、分页合同和实机效果仍未验证。

## 手动画质对照与结论修正

用户提醒当前“智能”模式不能代表最大清晰度后，在另一个正常推荐样本上完成同视频无翻页对照：智能实际 1920×1080；手动“超清 2K”实际 2560×1440、readyState=4、媒体206；手动“高清1080P”实际1920×1080。测试后恢复智能并关闭临时页。不能从初始响应中的720列表或智能当前解码值推导最高可用上限；早期720样本尚未做手动画质对照。此对照记录也已加入 logged-in-chrome-observation.json，尚未接入电视。
