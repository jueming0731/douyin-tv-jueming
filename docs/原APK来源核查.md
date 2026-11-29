# 原 APK 来源核查（2026-11-03）

结论：仓库能精确锁定构建基包字节，但没有记录可验证的原下载地址或原厂签名
证书指纹。本次未找到该字节版本的官方公开下载入口，未下载、安装或运行 APK。
“项目原包”不自动等同于已独立验证的官方发布包。

## 已确认身份

| 项目 | 值与依据 |
| --- | --- |
| 产品类别 | 车机版抖音；原 Manifest 主 Activity 为 `com.ss.android.ugc.aweme.carplay.main.CarPlayMainActivity` |
| 应用显示名称 | 原 Manifest 的 application label 为“抖音短视频”；不据此推断官方发行文件名 |
| 原包名 | `com.ss.android.ugc.aweme`，见 `patches/prepared/changes.patch` 第5行 |
| 原版本 | `9.9.2002`，versionCode `9902002`，见同补丁第3214、3215行 |
| 项目约定文件名 | `Carplay.apk`，路径 `.local/inputs/Carplay.apk`；`prepare.py --apk` 可接受其他文件名 |
| SHA256 | `dc7f1651bb2924ed3c1dab9a338b57fa5fda40ba6c88e58d9c5e61376eb6c191` |
| ABI | 还原清单包含62个 `armeabi-v7a` 原生库，无ARM64库 |
| 解包工具 | apktool 3.0.3 |
| 不属于基包 | `org.tv.douyin.carplay`、`9.9.2002-tv.6.7`、`9902014` 均为改造后信息 |

SHA256来自 `patches/prepared/manifest.json`，并由 `scripts/prepare.py:19` 强制校验。
脚本随后应用69个 patch 条目、3个 overlay 条目，逐一验证60,901个输出文件。
同名、同版本号、同包名都不能替代 SHA256 完全匹配。原厂签名指纹未记录，不能
用项目改造包的调试签名当成原厂来源证明。

## 来源调查

- 查阅仓库 README、迁移说明、历史文档、构建/迁移脚本及唯一已有提交，未发现
  对应原 APK 的官方 URL、下载收据或完整原始文件大小。
- 官方[抖音智能终端页面](https://www.douyin.com/downloadpage/ai)当前可检索页面
  内容介绍车载版和音箱版，没有给出9.9.2002历史APK及匹配校验值的下载链接。
  此观察不能证明官方任何渠道都不存在该文件。
- 按完整 SHA256、版本号和文件名检索，没有取得可验证的匹配官方发布地址。
  不把抖音平台的用户视频/搜索页当成原厂软件下载证据；不使用第三方转载包替换基包。
- 当前 `/workspace` 未找到 APK 或 `.local/migration-original-files.json`。
  这说明当前云环境缺文件，不能推断用户原电脑也缺文件。

## 最可靠的下一步

`docs/迁移说明.md` 记录：原工作区 `rea-wifi-tcl` 完整保留；迁移后的本地工程也
保留了原 APK 和签名文件，但 Git 忽略 `.local`。优先从原电脑以下位置恢复：

1. 迁移后的 `douyin-tv-jueming/.local/inputs/Carplay.apk`。
2. 迁移项目的 `.local/migration-original-files.json`：能定位原复制来源、大小、哈希。
3. 原 `rea-wifi-tcl` 工作区；旧报告脚本引用过 `work/carplay-install/Carplay.apk`，
   它只是查找线索，找到后仍须校验 SHA256。

拿到文件后先计算 SHA256，完全匹配才进入 apktool 静态还原；不安装、不运行 APK。
如果只有相同版本但不同哈希，需另行审计差异和重建基线，不能关闭现有校验继续打补丁。

## 阻碍分层与无需 APK 的工作

- 原生适配：首先缺精确基包（或可信的完整原生树）。**签名密钥不是阅读原生源码
  和开发适配器的前置条件**；取得基包后可以先静态还原、实现接线及做未签名验证。
- 完整可覆盖升级的APK：还需要原有签名密钥，以及 Android build-tools/apktool等
  构建工具；不得临时生成密钥替代已有身份。
- 真实双解码/音频/Surface效果：仍需目标电视或同硬件实验，模拟测试不能替代。
- 无基包也可推进：将协调器的同步静音/释放协议扩展为可超时的异步确认（UI场景
  提交已在第二轮实现独立异步确认，音频/释放仍需后端契约）；建立
  原生适配契约测试和事件时间线诊断；完善乱序/取消/失焦/资源失败测试。也可单独
  制作使用公开测试视频的Android双实例原型，但只能证明该原型与所测设备的能力，
  不能算本项目原生适配已完成。

本轮仅增加来源核查记录，没有修改现有校验、播放器逻辑或生产接线，没有推送或部署。
