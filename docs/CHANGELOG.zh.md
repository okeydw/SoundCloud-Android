## [0.5.0] 年度回顾

[Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md) · [Беларуская](CHANGELOG.be.md) · [Deutsch](CHANGELOG.de.md) · [Español](CHANGELOG.es.md) · [Français](CHANGELOG.fr.md) · [Türkçe](CHANGELOG.tr.md) · [한국어](CHANGELOG.ko.md) · 中文

如果你今年的播放次数达到 20 次，12 月首次打开应用时就会看到年度回顾。要再次观看，可以点按统计页面中时间范围选择器上方的卡片。

### 音乐库

- 头像会保存在设备上，即使离线重启应用也能看到。恢复网络连接后，应用会检查头像是否有更新。
- 新喜欢的歌曲排在列表顶部。修复了喜欢或下载一首歌、重启应用后，以前喜欢的歌曲从列表中消失的问题。

### SoundCloud Core

API 请求现已使用 SoundCloud Core 的 Rust crate。修复了中继服务器自动切换的问题。

### 播放

如果 HLS 歌曲有完整版本，播放器会选择完整版。此前有时只会播放试听片段。

历史版本 · [Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md)
