# 原版功能接线核查与独立版差距（2026-11-03）

**独立版还没有打通原来的全部功能。** 下表只统计独立原生接线；网页试验、单作品iframe、本地素材或模拟测试不计作抖音登录/推荐/互动完成。旧版列表示源码存在对应接线，不表示旧版最新候选已全部通过电视在线验收。

## 逐项对照

| 原功能 | 原项目真实接线证据（`work/carplay-tv-hook/src/org/tv/douyin/patch/`） | 独立版当前状态 / 缺口 |
| --- | --- | --- |
| 登录、退出、账号头像昵称 | NativeAccount读取原UserManager，进入FlowStepContainerActivity，复用原AvatarImageView | 未接入APK账号链路；OAuth工具只是开发机授权检查，网页登录不算原生登录 |
| 个性化推荐、分页 | FeedModes调用FeedApi.tvOriginalC；原列表字段n/m/j与原分页上下文 | 未接入独立推荐传输；没有可用获批接口/SDK合同和客户端身份 |
| 横竖推荐筛选 | FeedModes围绕原推荐响应过滤，保留原分页 | 没有真实推荐输入；未增加空筛选入口 |
| 关注列表、关注直播 | FollowActions/FollowContent点击原列表条目与原布局 | 未接入关注关系/直播数据接口 |
| 发现频道 | NativeActions读取原发现adapter与channel对象 | 未接入真实频道与列表 |
| 直播栏目与直播播放 | NativeActions读取原直播adapter/页面 | 未移植原直播引擎/授权；Media3单独存在不代表已支持平台直播 |
| 原生视频解码 | 原NativePlaybackSource/NativeExoSession依赖原模型、工厂 | 独立Media3与系统MediaPlayer可构建；尚无独立推荐提供的合法播放源 |
| 连续切换、自动下一条 | PlaybackHandoff、FrameGate、AutoAdvance等自写核心 | 交接核心已复用，已修正快速连续按键；仅有获准媒体来源才能形成真实平台链路 |
| 清晰度：最高、2K、1080、720、自动 | QualityPolicy基于原video/bitrate/codec地址模型选档 | 未接平台多档元数据，不能宣称具备原画质切换功能 |
| 双路预热、首帧交接 | NativePreload/PlaybackHandoff/PlaybackFrameGate | 独立有条件双路与首帧门控已实现；无平台推荐实测，不能宣称瞬切/无黑帧 |
| 点赞、取消点赞 | SocialActions调用当前原LIKE_CONTAINER监听器，读取Aweme.getUserDigg | 未接平台写接口和真实状态；没有用本地布尔值冒充成功 |
| 收藏、取消收藏 | SocialActions调用原FAVORITE_CONTAINER和AwemeKtx | 平台收藏未接；独立影库收藏只是本机数据 |
| 我的点赞、收藏列表 | ProfileActions操作原点赞/收藏tab和adapter | 未接平台列表；不能用本机收藏替代 |
| 评论列表、分页、回复展开 | CommentActions读取原fragment/adapter，调用Ic/Dc，CommentDrawer适配原条目 | 未接评论传输；原适配主要读评论/展开回复，不是独立发评实现 |
| 作者作品、作者返回栈 | SocialActions原作者监听器、AuthorContent/ProfileGridDensity适配 | 未接作者详情、作品分页及原返回栈 |
| 本机观看历史、重新打开 | WatchHistory按首帧记录；HistoryContent走原详情入口 | 独立导入影库可记首帧历史，平台详情重新获取未接；两者不等价 |
| 分级导航、底栏、评论抽屉、退出确认 | NavigationController/PlayerBar/ModalNavigation等绑定原页 | 独立仅影库与播放器导航；未复制没有数据和动作的栏目 |
| 搜索、免费看剧 | 旧交互契约已明确从电视界面移除 | 不作为本轮必须补回的原电视功能；如果另行要求需独立确定数据能力 |

## 已核查的复用路径

1. **旧原生调用**：NativeAccount只读原UserManager；SocialActions是`performClick`原控件；CommentActions的Ic/Dc属于原fragment；FeedModes最终调用FeedApi.tvOriginalC。这些适配类不是独立HTTP实现。复制到新包不会带来账号、请求签名、响应模型或服务权限。
2. **原APK还原**：实际运行 `python3 scripts/prepare.py`，退出2：`Original APK missing or SHA256 does not match the recorded base.` 当前 `.local/inputs/Carplay.apk` 与 `work/carplay-tv-patch` 都不存在。清单要求原APK SHA256 `dc7f1651bb2924ed3c1dab9a338b57fa5fda40ba6c88e58d9c5e61376eb6c191`、apktool3.0.3。没有另找不明来源APK替代。
3. **旧同ID补源**：MediaSourceResolver的external_feed属于同ID补充，并非推荐服务；仍依赖原模型。没有复制其Proxy.NO_PROXY路径或原客户端身份参数来尝试绕过当前网络/权限。
4. **已有网页登录观察**：参考目录记录的是当时登录Chrome内真实请求，未携带可搬用的凭据/签名实现。不会重放会话，也不会把WebView试验算成原生功能完成。
5. **官方标准能力**：已实现并测试Web OAuth授权码验证与form换token工具，但未配置获批应用或实际授权。官方[评论管理](https://developer.open-douyin.com/docs/resource/zh-CN/dop/ability/interaction-management/video-comment-management-solution)需要申请能力；[回复评论](https://developer.open-douyin.com/docs/resource/zh-CN/dop/develop/openapi/interaction-management/comment-management-user/video-comment-reply)文档限制为授权用户自己发布的视频，不能推导成任意推荐视频的原客户端互动权限。当前未找到可验证、已获批的普通客户端推荐/完整互动合同；这不等于断言平台绝对没有其他合作能力。
6. **网络**：此前实际访问官网与开放接口均在云代理CONNECT阶段403，未收到业务响应。没有新网络授权证据，本轮未重复探测、改代理或绕过限制。用户暂不实机测试，本轮未联系或安装任何设备。

## 继续真正打通所需材料（不能互相替代）

- **若要继续核查/还原旧原生能力**：用户有权提供的上述匹配原APK，放在 `.local/inputs/Carplay.apk`。它用于恢复真实类/资源并核查行为，**不是**独立应用调用原服务的授权，也不是“提供APK就能完成独立客户端”的承诺。检查源码不需要用户账号Cookie、密码或旧签名私钥。
- **独立原生登录**：已批准的抖音应用信息和实际获准的接入方式。现有Web OAuth工具需要ClientKey、仅服务端配置的ClientSecret、已登记HTTPS回调地址；若走Android SDK，则还需官方SDK接入合同及独立包名/签名登记。请通过受控环境配置密钥，不把秘密写入Git或APK。`user_info`不能代替推荐和互动授权。
- **推荐→播放→互动全链路**：该应用实际获准的推荐/分页、播放地址/SDK、点赞收藏、评论回复、关注/作者/列表及直播能力说明与凭据管理方式。需要能验证接口与权限范围，不能从旧包调用名推导接口或借用原客户端身份。没有这项材料，独立版无法诚实声称复刻全部原功能。
- **云端在线验证**：通过平台支持的网络配置流程允许所需官方域名和媒体资源访问；先核验服务端/网络结果即可，不要求用户现在做电视测试。网络放行仅解决连通性，不能替代应用获批或用户授权。

## 本轮具体代码修复（0.3.1）

发现当前媒体后端失败会经协调器fallback重新启动当前源，缺少应用层明确重试门控；同时HTTP状态在Engine→Slot回调中被丢弃，当前源故障还可能显示为“预热失败”。现已保留Media3 HTTP状态与后端错误码，区分401/403、404/410、429、服务端错误、超时、格式、硬解和DRM错误，不把403判成非公开。当前/启动源失败后释放播放器、作废旧会话回调并等待确定键重试，支持上下切换退出失败源。后台预热失败单独提示。受拒绝、限流或DRM限制的源不自动尝试备用地址。

这些是原生播放器实际代码修复，**没有新增真实平台内容、登录或互动接入成功的结论**。分类单元测试不证明Android网络错误/释放时序已经运行通过；现有协调器模拟回归与两种后端构建另见VALIDATION.md。
