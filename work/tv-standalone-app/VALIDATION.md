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
