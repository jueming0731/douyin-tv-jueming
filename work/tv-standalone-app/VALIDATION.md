# 2026-11-03 功能接线核查与原生错误恢复 0.3.1

- 新增播放错误分类/受限源备用策略20项检查通过；既有媒体库29项、iframe32项、连续目标/导航29项、首帧21项、协调器48场景/1212断言、OAuth模拟8项全部通过。
- Media3和系统MediaPlayer两种后端均完整构建通过，源码哈希逐项与报告一致；无.so、无测试视频。未签名、未安装、未接触电视或模拟器。
- Media3 APK：3,212,616字节，SHA256 `1d1abbc22e6d03c9cba2d4ca6dd8a2ed1634ac6164a79ab1289208a1cfd9e0e1`。产物 `build/media3/tv-standalone-unsigned.apk`。
- 系统后端APK：53,780字节，SHA256 `26f05bd9085d57d080ca4012c3bbba49d966391846d9eb12c66e3e8844385312`，只用于对应后端构建校验，不替代Media3网络播放。
- 日志：`/tmp/standalone-tests-v31.log`、`/tmp/standalone-build-v31.log`、`/tmp/standalone-build-platform-v31.log`。
- 原APK恢复尝试 `python3 scripts/prepare.py` 实际退出2，缺匹配原APK；未生成还原树。完整功能缺口、确切材料与已尝试途径见 [FEATURE_PARITY.md](FEATURE_PARITY.md)。
- 本轮没有真实平台登录、推荐、播放或互动成功结果。20项新增测试是逻辑分类，不是网络/解码器运行证据；播放错误后停止自动重开的Android时序尚未运行验证。

以下为历史记录。

# 2026-11-03 连续浏览与切换改进 0.3.0 验证

- 新增连续切片目标与官网导航策略29项、标准OAuth模拟8项通过；原iframe32项、媒体库29项、帧门控21项、协调器48场景/1212断言继续通过。
- 最终完整Media3构建通过：JDK17 release8、Android36资源链接、D8 min-api23与zipalign。源码哈希与构建报告逐项核对一致。
- 未签名APK：`build/media3/tv-standalone-unsigned.apk`，3,211,213字节，SHA256 `1ad0eeb5d0412e8afec74e7bd367566741d544922bf074237ddff59889cdf6a6`。相对0.2的5,869,452字节减少2,658,239字节。1个DEX、无.so、无内置测试视频。需要测试片时使用 `--include-demo`。
- 本轮没有生成或恢复签名密钥，未安装、未合并、未部署。没有Android运行/网页实际播放/电视性能结果。
- 新增官网首页访问仍收到代理CONNECT403（curl56），与此前open.douyin.com接口阻塞一致；未尝试绕过。OAuth未配置批准应用，测试只用模拟响应，没有真实授权。
- 最终日志 `/tmp/standalone-tests-v3.log`、`/tmp/standalone-build-v3.log`；OAuth针对最终回调校验更新另行重跑8项通过。实现、来源与最小阻塞见 [CONTINUATION.md](CONTINUATION.md)。

以下为历史记录。

# 2026-11-03 官方公开视频入口 0.2.0 验证

从远端 `16a1b3cb2d73f589442cc752c6a3977cd1b1239a` 恢复，未复用旧环境未提交文件。

- 新增官方 iframe 契约 fixture 测试：32项通过。输入ID/标准链接、拒绝非官方域名及异常参数、iframe地址校验、业务错误、HTTP错误分类。
- 既有媒体库29项、首帧门控21项、协调器48场景/1212断言全部通过；仅JVM逻辑/适配器模拟。
- Temurin JDK17.0.17 release8、官方 Android API36、build-tools36：Java编译、资源链接、D8 min-api23、zipalign校验成功。Media3依赖按锁文件校验SHA256。
- 产物 `build/media3/tv-standalone-unsigned.apk`：5,869,452字节，SHA256 `40330a7dd651dacefe8640d9d9d76b121b5eff139b37566a2d091ff7153b9d85`。
- aapt确认版本 `0.2.0 / 2`，包名 `org.tv.douyin.standalone`，minSdk23/targetSdk34；INTERNET、ACCESS_NETWORK_STATE、WAKE_LOCK 三项权限。1个DEX、0个.so。
- 本轮未签名。旧环境独立测试密钥不在新工作区，未重新生成或替换；本轮APK不能直接安装。既有构建脚本的显式测试签名选项仍保留。
- 请求官方接口时 CONNECT 代理403，curl退出56；并非官方业务响应。没有真实公开视频播放、Android UI/遥控器或模拟器/电视运行证据，未部署。

日志：当前云端 `/tmp/standalone-tests.log`、`/tmp/standalone-build.log`。实现与后续验收步骤见 [PUBLIC_VIDEO.md](PUBLIC_VIDEO.md)。下方为上一提交的历史构建记录，不代表本轮签名或运行结果。

# 2026-11-03 云端构建记录

分支：`feat/standalone-tv-app`。应用包名 `org.tv.douyin.standalone`，版本 `0.1.0 / 1`。

- JDK17 release8 编译、Android36 资源链接、D8 min-api23 通过。
- APK：`build/media3/tv-standalone-test.apk`，5,870,504字节（约5.60MiB）。
- SHA256：`9d9a16f6d45cb3319b80dc535b12a578a5bdeaf389589154917ca7eec11ca0b4`。
- apksigner：v1/v2/v3 验证通过，1名签名者；独立测试身份，与旧改造包密钥隔离。v4、SourceStamp 未使用。
- aapt：minSdk23，targetSdk34；只有 INTERNET、ACCESS_NETWORK_STATE、WAKE_LOCK 权限。没有账号、外部存储、联系人等权限。
- ZIP：1个DEX、0个`.so`；许可证及测试素材位于assets。没有将原APK、旧原生库或账号凭据打包进去。
- 媒体模型与JSON导入29检查；共用帧门控21检查；协调器48场景／1212断言通过。这些是宿主JVM/适配器模拟测试，不是Android运行测试。

首次签名尝试因云端SDK的apksigner脚本没有执行权限失败；修正该SDK文件执行位后重新完整构建并验证通过。签名验证结果来自最终产物，不来自失败那一轮。

没有在模拟器或电视安装运行此新应用。未测：遥控焦点实际遍历、SAF系统选择器兼容、实际视频首帧与音频时序、网络源播放、65T7K硬解并发和内存。不能把编译/签名通过表述成安装或播放成功。

平台功能缺口：没有获批的抖音登录/推荐/互动接口配置、认证上下文和服务端支持。当前媒体库仅来自用户主动导入；内置测试片明确标注，绝不作为抖音推荐。

测试和构建原始日志仅保留云端 `/tmp`；可重复命令及测试依赖校验值见README。APK与密钥不提交Git，不部署。
