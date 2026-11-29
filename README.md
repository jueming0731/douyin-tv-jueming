# 抖音电视版（douyin-tv）

基于 ARM32 车机版抖音进行的电视遥控器适配工程。采用原生播放器和原生数据接口；`main` 中的 v5 界面按 [v5 重设计稿](docs/tv-redesign-v5.html) 重写了电视界面：全屏播放、右侧“这条视频”面板（含评论、清晰度、播放设置）、左侧频道列表与退出确认、关注、直播间、网格页（我的、作者、话题、音乐）、搜索、扫码登录和设置页，并保留清晰度选择、预载与切换保护。

**当前主线版本：9.9.2002-tv.6.8.1，包名 `org.tv.douyin.carplay`。** v5 早期候选有安装及启动记录，本版的系统安装器、连续播放与切换黑帧仍待实机验收。见[项目状态](docs/项目状态.md)。

签名产物为 `douyin-tv.apk`，接收者可直接用电视的系统安装器安装。[发布与更新](docs/发布与更新.md) · [私有 Releases](https://github.com/jueming0731/douyin-tv-jueming/releases)

## 从哪里开始

- [项目状态与已知问题](docs/项目状态.md)：区分已安装候选、源码状态、辅助测试和完整应用验收。
- [构建与验证](docs/构建与验证.md)：配置工具、还原原生补丁树、构建与离线检查。
- [电视端交互设计](docs/电视端交互设计.md)：v5 遥控器交互约定（按键表、图层、各屏规则、原生与自建边界、未核实清单）；设计稿见 [tv-redesign-v5.html](docs/tv-redesign-v5.html)。
- [迁移说明](docs/迁移说明.md)：保留内容、原目录关系及本地文件清单。
- [历史材料索引](docs/历史材料索引.md)：此前版本报告、接口调研和模拟器实测记录。

## 目录

| 路径 | 内容 | Git 跟踪 |
| --- | --- | --- |
| `work/carplay-tv-hook/src` | 当前生产 Java 扩展源码 | 是 |
| `work/carplay-tv-hook/tests` | 离线测试、fixture、原生 hook 契约检查 | 是 |
| `patches/prepared` | 原生文件变更、DEX 布局和还原清单 | 是 |
| `work/carplay-tv-qa` | Robolectric UI 回归工程 | 是 |
| `work/carplay-tv-emulator-harness-tv6.7` | 组件级模拟器工程（v5 后只保留封面/首帧交接与画面适配）；不能代替完整应用验收 | 是 |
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

## 免责声明

本项目为个人维护的第三方电视遥控适配项目，和抖音及字节跳动无隶属、合作或授权背书关系。平台名称、原客户端组件和内容的相关权利归各自权利人所有。请在适用法律、平台条款和权利人授权范围内使用与分享。[完整免责声明](docs/免责声明.md)
