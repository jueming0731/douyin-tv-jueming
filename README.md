# 抖音tv版 for 决明

基于 ARM32 车机版抖音进行的电视遥控器适配工程。采用原生播放器，主要扩展包括左侧分级导航、底部操作栏、评论抽屉、作者作品页、历史记录、清晰度选择、预载与切换保护。

**当前版本：9.9.2002-tv.6.7，包名 `org.tv.douyin.carplay`。仍是测试版，切换黑帧与真实在线播放尚未完成完整验收。**

## 从哪里开始

- [项目状态与已知问题](docs/项目状态.md)：区分已安装候选、源码状态、辅助测试和完整应用验收。
- [构建与验证](docs/构建与验证.md)：配置工具、还原原生补丁树、构建与离线检查。
- [电视端交互设计](docs/电视端交互设计.md)：遥控器、导航、菜单和评论抽屉的约定。
- [迁移说明](docs/迁移说明.md)：保留内容、原目录关系及本地文件清单。
- [历史材料索引](docs/历史材料索引.md)：此前版本报告、接口调研和模拟器实测记录。

## 目录

| 路径 | 内容 | Git 跟踪 |
| --- | --- | --- |
| `work/carplay-tv-hook/src` | 当前生产 Java 扩展源码 | 是 |
| `work/carplay-tv-hook/tests` | 离线测试、fixture、原生 hook 契约检查 | 是 |
| `patches/prepared` | 原生文件变更、DEX 布局和还原清单 | 是 |
| `work/carplay-tv-qa` | Robolectric UI 回归工程 | 是 |
| `work/carplay-tv-emulator-harness-tv6.7` | 组件级模拟器工程；不能代替完整应用验收 | 是 |
| `scripts` | 工具配置、还原和手动推送工具 | 是 |
| `docs` | 交互、问题、验证和迁移文档 | 是 |
| `.local` | 原 APK、原签名密钥、候选 APK、原始验证材料、本机路径 | 否 |
| `work/carplay-tv-patch` | 从原 APK 与补丁还原的完整工作树 | 否 |
| `work/android-sdk`、`work/toolchains` | 外部工具链的本机别名 | 否 |
| `outputs`、各 `build` 目录 | 构建产物 | 否 |

## 构建

原始 `Carplay.apk` 现保存在仓库的私有 Release `build-inputs-tv6.7` 中。首次使用云端或其他电脑构建时，先使用有仓库访问权限的 GitHub CLI 下载并校验文件。

```bash
python3 scripts/fetch-base-apk.py
```

云端完整构建可使用 `TV_UNSIGNED=1` 输出未签名 APK。工具配置、还原及后续签名步骤见[构建与验证](docs/构建与验证.md)。

本机工具已配置。换机器后先按[构建说明](docs/构建与验证.md)提供原 APK、原签名密钥、JDK 17、Android SDK 与 apktool 3.0.3。

```bash
python3 scripts/prepare.py --verify
bash work/carplay-tv-hook/build-offline.sh
```

完整原始 APK、原生闭源库与签名密钥不随 Git 分发。还原清单会验证原包 SHA256，并逐文件验证准备结果。不要重新生成密钥替换现有密钥，否则不能覆盖升级已安装版本。

本工程仍有原应用的第三方依赖与修改补丁；整理进 Git 不代表获得这些组件的重新分发授权。本仓库没有为第三方组件另行声明许可证。

## 独立应用开发分支

新增不依赖原 APK 的[决明电视独立应用](work/tv-standalone-app/README.md)，支持媒体导入、收藏、观看记录和 Media3 连续播放。当前尚未接通抖音平台登录、推荐与互动，详见模块说明；不替换既有生产应用。
