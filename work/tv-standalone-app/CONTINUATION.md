# 0.3.0：连续浏览、原生切片与标准账户接入

本轮不是“完整抖音客户端已交付”。官网连续浏览入口已经实现，但当前网络无法完成官网在线验收；原生个性化推荐流仍没有独立可用的授权传输。

## 实际复用调查与落地

| 仓库证据 | 独立应用处理 |
| --- | --- |
| `FeedModes.fetch` 调用 `FeedApi.tvOriginalC`，从字段 `n/m/j` 读取原生列表、has_more、cursor | 这些是原 APK 的运行时接口，不能复制反射调用就得到独立推荐服务。没有把旧包账号/私有库搬入APK |
| `MediaSourceResolver.fetch` 的 external_feed 只做同ID补源，依赖原视频类型、Gson和混淆OkHttp；其旧网络代码含 Proxy.NO_PROXY | 没有复制该传输或关闭代理；无法把单ID补源称为推荐分页 |
| `reference-douyin-desktop/public-web` 成功推荐只在正常登录Chrome会话中观察，包含uifid/msToken/a_bogus等字段；未保存凭据、未实现签名 | 新增“官网连续浏览（试验）”，WebView正常访问 `https://www.douyin.com/`，推荐/分页/登录/验证交给官网原页面；不重放签名请求、不截获Cookie或媒体URL |
| 自写 PlaybackHandoff、帧门控、Media3槽位和LocalSource | 已在独立应用复用。本轮加入独立播放目标索引，连续快速下/下/上按键按最新用户目标切换，而非重复请求尚未交接的同一下一条；旧异步fallback不得覆盖新目标 |

官网入口不是单视频iframe：同一前台页面正常浏览期间只保留一个WebView，官网可以在自己的会话内继续加载内容。支持官方全屏视图、菜单回原生操作栏、返回分层、重试、TLS失败关闭、网页崩溃恢复和清除网页Cookie/存储。后台销毁页面停止播放；回来重新打开首页，网页登录Cookie由系统WebView管理。未向Media3导出网页登录状态或URL，也没有自行实现原生推荐预热。

遥控器方向键/确定直接交给WebView，官网是否支持这些按键、是否要求触屏/登录/客户端，必须实机验证。没有注入DOM点击、播放器脚本或伪装桌面UA。允许HTTPS抖音域内导航，其他跳转停止并提示用官方应用/浏览器处理；这可能限制第三方验证流程，不能称所有登录均支持。系统WebView不计入APK文件大小，但运行时内存与后台策略仍需实测。

## 标准OAuth已实现的范围

`tools/oauth_connect.py` 是开发机/服务端侧接入验证工具，不是电视已登录按钮或已部署回调服务。

依据[官方Web授权](https://developer.open-douyin.com/docs/resource/zh-CN/dop/develop/sdk/web-app/web/permission)和[获取access_token](https://developer.open-douyin.com/docs/resource/zh-CN/dop/develop/openapi/account-permission/get-access-token)：创建加密随机state、10分钟时限、严格回调目标/重复参数校验、授权拒绝与scope检查，然后以form POST换取token。禁跟随重定向，保留系统代理/TLS，读取上限64KiB，code仅交换一次。不输出token、open_id或AppSecret，不落盘，退出即不保留授权凭据；只报告授权scope和有效期。网络失败不冒充登录成功。

通过服务端环境配置 `DOUYIN_CLIENT_KEY`、`DOUYIN_CLIENT_SECRET`、`DOUYIN_REDIRECT_URI` 后执行：

```sh
python3 work/tv-standalone-app/tools/oauth_connect.py
```

浏览器正常授权，完成后将完整回调URL粘贴到隐藏输入。回调URL必须是该应用登记的HTTPS地址，不能含自定义query或fragment。工具不自行托管回调域；本轮没有这些应用配置，所以没有发送真实授权请求。仅请求 `user_info`，不暗示拥有 `video.list` 或普通推荐流权限。普通网站登录会话与此开发者OAuth是两条独立路径。

## 最小阻塞

1. **官网路径真实验收**：运行设备需能正常访问抖音官网和页面所需资源，具备可用WebView；若官网要求，用户在官方页面完成登录/验证。本云环境对 `www.douyin.com` 和 `open.douyin.com` 的CONNECT均403，尚未加载真实页面；没有绕过网络限制。
2. **标准开发者OAuth**：需要已通过审核的网站应用ClientKey、仅服务端保存的ClientSecret，以及该应用登记的HTTPS回调地址。当前均未提供。工具准备和8项模拟测试不等于授权成功。
3. **原生个性化推荐＋Media3快速切片**：需要实际获准的推荐内容接口、分页协议和独立播放授权/可用URL，或获准的官方SDK。仓库只有旧应用/已登录浏览器的依赖与观察，不能由`user_info`或授权作品列表权限推导出这些能力。没有取得此接口合同和凭据，故未虚构可工作的原生推荐请求。

## 包体与验证

默认构建不含三段生成测试片，也不需要ffmpeg。开发检查可显式加 `--include-demo`；设置中缺素材会明确提示，不再尝试播放不存在的测试片。未改变第三方依赖锁定、许可证、双播放器数量或每实例缓冲目标。

新增29项连续切换目标/官网导航策略测试、8项OAuth模拟测试；原32项iframe契约、29项媒体库、21项帧门控和48场景/1212协调器断言继续验证。模型测试不覆盖Android按键、网页播放器、实际登录/推荐及真机切换延迟。未安装或部署。
