<div align="center">

<img src="app/src/main/res/drawable/icon.png" width="120" alt="星辰助手" />

# 星辰助手 · StarAssistant

**粘贴分享链接，直接高速下载 —— 基于 YunX 的 Android 网盘 / 视频解析下载应用**

识别夸克 / UC / 迅雷 / 百度 / 139 / 123 / 115 / 光鸭 / 蓝奏云 / 蓝奏云优享版的分享链接并自动匹配提取码；也能解析抖音 / 小红书 / 快手 / 微博 / AcFun / 哔哩哔哩 / Pixiv / 微信公众号的视频与图集。Range 分片并发 + 断点续传，图片 / 视频 / 音频可在线预览。

[![Release](https://img.shields.io/github/v/release/STARSHINE56/StarAssistant?style=flat-square&label=release&color=4C8BF5)](https://github.com/STARSHINE56/StarAssistant/releases/latest)
[![Stars](https://img.shields.io/github/stars/STARSHINE56/StarAssistant?style=flat-square&logo=github&color=4C8BF5)](https://github.com/STARSHINE56/StarAssistant/stargazers)
[![License](https://img.shields.io/badge/license-AGPL--3.0-blue?style=flat-square)](./LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white)](#构建)
[![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)

[下载 APK](https://github.com/STARSHINE56/StarAssistant/releases/latest) · [功能](#功能) · [使用](#使用) · [构建](#构建) · [桌面版](#桌面版) · [常见问题](#常见问题)

</div>

***

> **星辰助手是 [CYQawa/YunX](https://github.com/CYQawa/YunX) 的衍生版本**，按其 AGPL-3.0 授权修改并继续开发：更换品牌与包名 `com.xingchen.assistant`、精简界面、补下载可靠性、单独发布 Windows 桌面版。上游功能与原作者的功劳归上游。
>
> 本项目依据 **AGPL-3.0** 开源，始终免费；如果你花钱买到了它，说明你被骗了。

## 功能

- **网盘分享链接解析** —— 识别十家网盘的分享链接与口令，自动匹配提取码；支持浏览器链接、整段分享文案、被 URL 编码的文本
- **视频 / 图集解析** —— 抖音、快手、微博、AcFun 免登录直出直链；小红书需登录；B 站登录后画质更高，音视频分轨在应用内合轨（不依赖 ffmpeg）；Pixiv 粘贴浏览器 Cookie 后可解析全部作品
- **高速下载** —— Range 分片并发 + 断点续传，默认 32 路并按平台实测吞吐自学习；多源按质量调度、坏源冷却
- **磁力 / BT** —— 磁力链接先预览种子名、文件数与总大小，`.torrent` 可直接导入；内置下载器与 Gopeed 引擎可切换，共用下载队列
- **在线预览** —— 图片 / 视频 / 音频 / 文本 / PDF 应用内打开，逐请求带上 Referer 与 Cookie，直链不再 403
- **上传与整理** —— 夸克个人盘上传（大文件可续传）、列表 / 缩略图切换、账号拖动排序、详细文件命名
- **认证备份** —— 口令派生密钥 AES-GCM 加密，可导出文件或备份到 WebDAV
- **通知栏与控制中心** —— 前台下载通知；「快捷解析」磁贴读剪贴板，解析完直接入队
- **其它** —— GitHub 仓库浏览与多镜像自动测速下载、链接唤起与分享菜单、应用内更新、崩溃日志导出

## 支持平台

**网盘**：夸克 · UC · 迅雷 · 百度 · 139（和彩云）· 123 · 115 · 光鸭 · 蓝奏云 · 蓝奏云优享版

**视频 / 图集**：抖音 · 小红书（需登录）· 快手 · 微博 · AcFun · 哔哩哔哩（登录后高清）· Pixiv（需粘贴 Cookie）· 微信公众号 · X (Twitter) · Instagram

> 百度网盘取链可能触发账号风控，建议优先使用其它网盘。

## 使用

1. 在「账号」页登录要用的网盘（需要登录的视频平台也在这里登录）
2. 在「解析」页粘贴链接或口令，自动识别平台与提取码
3. 网盘链接浏览分享内容、点文件取下载直链；视频链接在结果页直接预览或下载
4. 在「下载」页查看进度，支持暂停 / 继续 / 删除 / 打开

## 构建

环境要求：JDK 17、Android SDK 36（minSdk 24 / targetSdk 34）。

```bash
git clone https://github.com/STARSHINE56/StarAssistant.git
./gradlew testDebugUnitTest lintDebug assembleDebug
```

APK 输出：`app/build/outputs/apk/debug/app-debug.apk`。正式版由 GitHub Actions 用独立密钥签名并发布到 Releases。

## 桌面版（已停更）

> Windows 桌面版自 `v1.2.7` 起已**停止更新与维护**，历史打包产物仍保留在 `desktop-v*` Release 中。后续全部新功能、界面升级与问题修复均聚焦 Android 端。

安卓版发布在 `vX.Y.Z` 的 Release 里并带 **Latest** 标记；桌面版不会占用 Latest，应用内更新也只认 `vX.Y.Z` 的 APK。

## 常见问题

<details>
<summary><b>百度网盘取链失败或被风控？</b></summary>

百度对第三方取链限制严格，失败基本是账号侧限制，换网盘或换账号更省事。

</details>

<details>
<summary><b>提示下载内核未安装？</b></summary>

在「设置 → 下载引擎」里获取或导入 Gopeed 内核（按设备 ABI 选择 arm64-v8a / armeabi-v7a / x86_64 / x86）；内置下载器不需要内核。

</details>

<details>
<summary><b>升级后需要重新登录吗？</b></summary>

不需要。旧版的加密凭证保留了只读解密路径，升级后自动换成当前格式，历史账号与下载任务都在。

</details>

<details>
<summary><b>历次版本改了什么？</b></summary>

见 [Releases](https://github.com/STARSHINE56/StarAssistant/releases) 里每个版本的说明；与上游的同步差异另见 [NOTICE](NOTICE)。

</details>

## 免责声明

本项目仅供个人学习与技术交流。账号凭据与设置只保存在本机应用私有目录；请只下载你有权访问的内容，并遵守各平台服务条款与当地法律法规，使用本项目产生的后果由使用者自行承担。

## 开源协议

依据 [GNU AGPL-3.0](LICENSE) 开源：分发修改版本时须保留许可证、版权与来源说明，并按 AGPL-3.0 提供对应源码。

上游：[CYQawa/YunX](https://github.com/CYQawa/YunX)。问题请提到 [Issues](https://github.com/STARSHINE56/StarAssistant/issues)，附上系统版本、应用版本与复现步骤，请勿公开账号、Cookie 或 Token。
