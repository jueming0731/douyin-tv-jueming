# 决明电视：独立应用

独立包名 `org.tv.douyin.standalone`，不需要原 Carplay.apk 或其签名密钥。当前交付是可构建的电视媒体应用（0.1曾测试签名；本轮0.3.1为未签名构建）；**不是已经接通登录、推荐和互动的完整抖音客户端**。原推荐数据依赖旧应用的 FeedApi、模型、账号与原缓存工厂，不能将那些反射类名当作独立应用可用的 API。

## 全功能状态

**尚未包含原版全部功能。** 登录、原生推荐与平台互动仍缺实际获准服务接线；网页/本地播放不计作完成。逐项真实依赖、已尝试途径和最小材料见 [原版功能对照](FEATURE_PARITY.md)。0.3.1修复原生播放失败后的应用层重试与错误分类，未增加空壳平台入口。

## 0.3.0 连续浏览与接入进度

新增官网连续浏览试验入口，保留正常网页推荐/登录会话，与单作品iframe、原生Media3路径分开。修正快速连按的播放目标，默认移除测试素材以减小包体；提供开发机侧标准OAuth验证工具。**仍未接通原生个性化推荐服务，云端403阻止官网在线验收。** 详见 [实际复用调查、已实现内容与最小阻塞](CONTINUATION.md)。

## 官方公开视频（0.2.0）

首页新增“抖音公开视频”：输入 VideoID 或标准抖音视频链接，经官方免申请权限的 iframe 接口取得播放器，在独立 WebView 中打开。包含遥控焦点入口、菜单返回操作栏、重试、后台停止和网络/业务错误区分。详情与限制见 [官方公开视频入口](PUBLIC_VIDEO.md)。云端访问官方域名被代理403拒绝，尚无实际播放验收。

该入口不使用 Media3 双路预热，不提供推荐流，不把页面加载计入观看历史。原有媒体库仍只支持本地文件与授权媒体直链。

## 已实现

- 电视首页、焦点高亮、媒体库、本机收藏、最近观看、设置、电视 launcher 入口与 banner。
- 系统文件选择器导入 JSON 媒体列表或选择最多32个本地视频；首次启动为空库。没有文件选择器时明确提示，不假装导入成功。
- 媒体列表限制256 KiB／100条，HTTPS直链、唯一ID、空值和参数检查；失败保留原列表。原子写入私有目录、关闭备份，不存账号密码或自定义鉴权请求头。地址过期后要求重新导入，不猜测刷新接口。
- 全屏上下切换、确定暂停、左右±10秒、菜单收藏、返回影库；自动下一条与双路预热设置。
- Media3 1.11.1＋系统 MediaCodec 硬解。最多2个播放器，只有下一条可以预热；AVC尺寸/帧率与系统双路声明符合时启用，未知元数据/本地文件保守单路。实际硬解失败明确回退/提示，不悄悄用 CPU 视频解码。
- 首帧解码回调＋Texture时间戳＋视频/布局尺寸就绪才能交接；同槽Texture与小尺寸氛围背景同步、像素比例参与fit；音频焦点、暂停、后台释放与迟到回调隔离复用此前自写协调核心。
- 每实例缓冲目标2 MiB，500/3000ms最小/最大时长。这不是含解码器/GPU在内的总内存硬上限。无下载器、无列表自动网络抓取；最多两个当前播放相关媒体请求。
- 横竖测试素材仅在设置中明确选择；不会出现在空媒体库或冒充抖音视频。

## 内容接入边界

列表只描述用户有权使用的可播放地址，不负责从抖音分享页解析视频，也不发送伪造登录或推荐请求。需要 Cookie、专用请求头、DRM 或失效刷新服务的地址目前不支持。平台收藏/点赞/评论尚未接通；应用中的收藏和历史仅存本机。

现有仓库的普通推荐通过原应用 FeedApi 和运行时原生对象提供，原生选址路径依赖 `f.b.a.a.a.*`、原账号环境和缓存工厂，本应用没有这些组件。已有公开补充逻辑也依赖原运行时并使用非正式客户端接口；未将其当作已授权的独立推荐服务复制。复用的是自主编写的播放器、交接和首帧门控代码。

官方开放平台的[用户数据管理](https://developer.open-douyin.com/docs/resource/zh-CN/dop/ability/open-data/user-data-solution)与[视频数据管理](https://developer.open-douyin.com/docs/resource/zh-CN/dop/ability/open-data/video-data-solution)有用户授权要求，不能据此推断具备普通客户端推荐流权限。当前没有开放平台应用配置、获批能力、授权回调服务或用户token；未实现假的OAuth按钮。后续真实接入需要确定获批接口及其内容播放授权、服务端凭据管理与刷新流程；AppSecret不能塞进APK。

可运行替代是导入自有/授权媒体，不是“抖音功能已经完成”。`examples/playlist.schema-example.json` 仅说明格式，example域名不可播放，需要替换真实授权直链。`expires=0` 表示调用方未提供失效时间；不能保证URL永不过期。可省略宽高帧率，但会关闭该源的并行预热。不要提供编造的编码参数。

## 构建

需要JDK17、Android API36、build-tools36、Python和锁定的Media3依赖；仅 `--include-demo` 开发构建需要ffmpeg。依赖沿用兄弟模块的官方 Maven 下载工具，校验 `media3-dependencies.json` 中 SHA256：

```sh
python3 work/tv-independent-player/tools/fetch-media3.py --help
python3 work/tv-standalone-app/build.py --backend media3 \
  --media3-deps "$TV_MEDIA3_DEPS" --java-home "$TV_JAVA_HOME" \
  --android-jar "$TV_ANDROID36_JAR" --build-tools "$TV_BUILD_TOOLS36" --test-sign
```

输出：`work/tv-standalone-app/build/media3/tv-standalone-test.apk`，同时保留未签名 APK 与 `build-report.json`。构建不安装、不连接设备。minSdk23，targetSdk34，未打包任何 `.so`；没有因自带原生库而排除ARM32，但**不等于已验证65T7K兼容或双硬解**。

`--test-sign` 仅使用 `.local/signing/standalone-test.jks`，首次显式调用时创建；不读取旧改造包密钥，不改变旧签名。测试签名不是正式发行身份。正式发行另行指定签名流程和版本策略，不能把此测试密钥当成正式密钥。APK、密钥、依赖和构建输出均不进Git。

许可证说明与完整文本随 APK assets 附带，见 `THIRD_PARTY_NOTICES.txt` 和 `licenses/`。没有复制参考项目或原闭源APK代码。

## 验证

```sh
JAVA_HOME="$TV_JAVA_HOME" ANDROID_JAR="$TV_ANDROID_JAR" \
JSON_TEST_JAR="$TV_JSON_TEST_JAR" python3 work/tv-standalone-app/tests/check.py
```

测试依赖 org.json:json:20240303 仅用于宿主JVM，生产使用Android自带org.json；测试jar SHA256为 `3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed`，不打入APK。

当前：官方iframe契约32检查、媒体模型/导入解析29检查、首帧门控21检查、协调器48场景/1212断言通过。完整独立APK编译、资源打包及历史签名记录见 VALIDATION.md；本轮未签名。这些不覆盖Android界面、真实媒体网络请求、Surface/音频实际时序及65T7K硬解。未安装到电视；未复用此前实验的模拟器结果冒充本应用验证。
