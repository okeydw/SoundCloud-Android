<p align="center">
<a href="../../README.md"><img src="https://img.shields.io/badge/RU-777777?style=flat-square" alt="Русский"/></a>
<a href="README.en.md"><img src="https://img.shields.io/badge/EN-777777?style=flat-square" alt="English"/></a>
<a href="README.be.md"><img src="https://img.shields.io/badge/BE-777777?style=flat-square" alt="Беларуская"/></a>
<a href="README.zh.md"><img src="https://img.shields.io/badge/ZH-FF5500?style=flat-square" alt="中文"/></a>
<a href="README.de.md"><img src="https://img.shields.io/badge/DE-777777?style=flat-square" alt="Deutsch"/></a>
<a href="README.fr.md"><img src="https://img.shields.io/badge/FR-777777?style=flat-square" alt="Français"/></a>
<a href="README.es.md"><img src="https://img.shields.io/badge/ES-777777?style=flat-square" alt="Español"/></a>
<a href="README.tr.md"><img src="https://img.shields.io/badge/TR-777777?style=flat-square" alt="Türkçe"/></a>
<a href="README.ko.md"><img src="https://img.shields.io/badge/KO-777777?style=flat-square" alt="한국어"/></a>
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest">
<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/main/docs/icon.png" width="160px" alt="SoundCloud Android" />
</a>
</p>

<h1 align="center">SoundCloud Android</h1>

<p align="center">
<b>非官方 SoundCloud Android 客户端</b><br>
电台 · 歌单 · 离线音乐
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://img.shields.io/github/v/release/okeydw/SoundCloud-Android?style=for-the-badge&logo=github&color=FF5500&label=VERSION" alt="Version"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android/releases"><img src="https://img.shields.io/github/downloads/okeydw/SoundCloud-Android/total?style=for-the-badge&logo=github&color=FF5500&label=Downloads" alt="Downloads"/></a>
<a href="../../LICENSE"><img src="https://img.shields.io/badge/License-MIT-FF5500?style=for-the-badge" alt="License"/></a>
</p>

<p align="center">
<a href="https://github.com/zxcloli666/SoundCloud-Desktop"><img src="https://img.shields.io/badge/Desktop-777777?style=for-the-badge&logo=github&logoColor=white" alt="Desktop"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://img.shields.io/badge/下载_APK-FF5500?style=for-the-badge&logo=android&logoColor=white" alt="下载 APK"/></a>
<a href="https://github.com/okeydw/SoundCloud-IOS"><img src="https://img.shields.io/badge/iOS-777777?style=for-the-badge&logo=apple&logoColor=white" alt="iOS"/></a>
</p>

<p align="center">
<a href="https://t.me/soundcloud_desktop"><b>Telegram</b></a> |
<a href="https://discord.gg/Au3ebtfYu3"><b>Discord</b></a> |
<a href="https://getsoundcloud.app/"><b>官网</b></a> |
<a href="https://docs.getsoundcloud.app/"><b>文档</b></a>
</p>

---

## 这是什么？

SoundCloud Android 是基于 Kotlin、Jetpack Compose 和 Media3 的原生 SoundCloud 客户端。登录与曲库和 [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop) 互通，点赞、歌单和历史记录可在多设备间同步。

提供两个版本，可在同一部手机并存：
- **SoundCloud Full**：桌面同款毛玻璃界面、主题、光环和音乐视频。
- **SoundCloud Lite**：精简界面，占用更低，适合较旧或配置较低的手机。

---

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/poster-zh.webp" width="100%" alt="SoundCloud Android 概览：电台、Shazam、排行榜、MV、主页样式、年度回顾、均衡器与 8D" /></a>
</p>

---

> [!WARNING]
> **免费功能与 Star 订阅说明**
>
> 软件可以免费使用，没有广告和验证码。**Star** 为可选订阅，用于解锁额外功能并分担服务器费用。
>
> - **免费：** HQ 音质、漫游电台、Shazam、排行榜、歌词、MV、歌单与点赞、离线与缓存、10 段均衡器、变速变调、导入、主题与 RGB 调色盘、年度回顾、最多 10 个超级赞、Discord 状态。
> - **Star：** UQ 音质、声音场景（8D、混响、低音增强、速度场景）、专属无排队服务器、主页装扮（光环、昵称字体、渐变与发光）、年度回顾主题、无限超级赞。
> - **主页标签：** 在标签商店单独购买，不需要 Star 订阅。

---

## 实机效果

### 动态歌词

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/live-lyrics-zh.webp" width="100%" alt="动态歌词" />

支持逐字、逐词和整行高亮。没有歌词时可通过 LRCLIB 搜索、微调时间轴并保存在本地。

### 播放器内 MV

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/live-clips-zh.webp" width="100%" alt="播放器内 MV" />

如果歌曲带有 MV，可在设置中选择替换方形封面或铺满整个播放器背景。

### Full 与 Lite

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/full-and-lite-zh.webp" width="100%" alt="Full 与 Lite" />

两个版本都支持拖拽调整播放队列，下载和歌单互通（目前为测试阶段）。

---

<details>
<summary><b>与官方 SoundCloud 对比</b></summary>

| 功能 | 官方 SoundCloud | SoundCloud Android |
| --- | :---: | :---: |
| 无广告、无验证码 | 否 | 是 |
| 多语言界面（含中文） | 否 | 是 |
| 漫游电台与声音指纹 | 否 | 是 |
| 内置 Shazam 与排行榜 | 否 | 是 |
| 歌词与播放器 MV | 部分 | 是 |
| 10 段均衡器、变速变调 | 否 | 是 |
| 声音场景（8D、混响、低音增强） | 否 | 是（Star） |
| 离线曲库与缓存 | 订阅 | 是 |
| 年度回顾 | 部分 | 是（扩展主题需 Star） |
| 导入 Spotify / Yandex / YouTube / VK | 否 | 是 |
| 主题与 RGB 调色盘 | 否 | 是 |
| 主页装扮（昵称、光环） | 否 | 是（Star） |
| Discord Rich Presence | 否 | 是 |

</details>

---

## 下载

前往 [发布页](https://github.com/okeydw/SoundCloud-Android/releases/latest) 下载需要的 `.apk`：

| 文件 | 版本 |
| --- | --- |
| `SoundCloud-Full-vX.Y.Z.apk` | SoundCloud，毛玻璃界面 |
| `SoundCloud-Lite-vX.Y.Z.apk` | SoundCloud Lite，轻量界面 |

在手机上打开文件并允许安装未知来源应用，之后可直接在应用内更新。需要 Android 8.0 或更高版本。

也提供 [iOS 测试版](https://github.com/okeydw/SoundCloud-IOS)。

---

## 如何登录

1. **桌面端扫码（推荐）。** 在 [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop) 打开 设置 -> 账号 -> 传输会话到其他设备，扫描二维码即可。
2. **手机扫码。** 在登录页点击“显示登录二维码”，用已登录设备扫描。
3. **浏览器登录。** 使用 SoundCloud 网页登录，在其他设备登录时会话可能被重置。

---

## 功能一览

- **漫游电台与声音指纹**：按点赞和历史推荐，指纹卡片可折叠，全屏电台支持滑动和进度拖动。
- **Shazam 与排行榜**：麦克风识别身边歌曲，搜索页内置 24 小时、7 天、30 天榜单。
- **年度回顾**：幻灯片故事、声音星系、Top 50 歌曲、听歌时期与分享海报。
- **主页装扮与标签商店**：光环、字体、渐变与昵称发光（Star），以及带预览的单独标签包。
- **音效**：10 段均衡器、预设、AutoEQ / Peace 导入、变速、变调、前级增益、交叉淡入、响度均衡与跳过静音。8D、混响和低音增强需 Star。
- **播放器与曲库**：动态歌词、MV、可拖拽队列（Full 与 Lite）、Spotify 风格艺人列表、本地与云端歌单。
- **离线与省电**：无网播放缓存、HLS 完整性校验、手动与自动省电模式、Android Keystore 会话加密、日志导出。
- **导入**：YouTube / YouTube Music、Spotify、Yandex Music、VK Music、TXT / CSV / M3U。[查看详情](../import-lang/import.zh.md)

---

## 反馈与社区

交流与提问：[Discord](https://discord.gg/Au3ebtfYu3) | [Telegram](https://t.me/soundcloud_desktop) | [常见错误](https://docs.getsoundcloud.app/fix/errors)

可在“设置 -> 日志 -> 导出”获取日志并附在 [GitHub Issue](https://github.com/okeydw/SoundCloud-Android/issues/new/choose) 中。

---

## 技术栈与构建

| 层级 | 技术 |
| --- | --- |
| 语言 | Kotlin |
| UI | Jetpack Compose, Material 3, Haze (Full 毛玻璃) |
| 音频 | Media3 (ExoPlayer + MediaSession), 原生 DSP |
| 网络 | OkHttp, kotlinx.serialization, SoundCloud Core (Rust) |
| 存储 | SharedPreferences + Android Keystore（会话），JSON 索引 |

构建需要 JDK 17 与 Android SDK 35：

```bash
./gradlew assembleLiteDebug assembleFullDebug
./gradlew :domain:test :core:testDebugUnitTest :ui-shared:testDebugUnitTest :app:testLiteDebugUnitTest :app:testFullDebugUnitTest
./gradlew lintLiteDebug lintFullDebug
```

推送 `vX.Y.Z` 标签会用同一密钥构建并签名两个版本。带连字符的标签（`v0.5.1-beta.1`）和手动 `workflow_dispatch` 会发布预发布版本，不触发应用内更新弹窗。

网络与缓存逻辑基于桌面、Android 与 iOS 共用的 Rust 核心 [SoundCloud Core](https://github.com/zxcloli666/SoundCloud-Core)。

各版本更新记录见 [CHANGELOG.md](../../CHANGELOG.md)。

---

## 下载统计

<p align="center">
<img src="https://zxcloli666.github.io/download-history/okeydw_SoundCloud-Android.svg" alt="下载历史" />
</p>

---

## 许可证

MIT，详见 [LICENSE](../../LICENSE)。

_SoundCloud 为 SoundCloud Ltd. 的商标。本应用与 SoundCloud 无隶属关系。_

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest">
<img src="https://img.shields.io/badge/%E4%B8%8B%E8%BD%BD_SoundCloud_Android-FF5500?style=for-the-badge&logo=android&logoColor=white" alt="下载 SoundCloud Android"/>
</a>
</p>
