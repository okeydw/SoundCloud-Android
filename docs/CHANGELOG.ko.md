## [0.5.0] 올해의 음악 결산

[Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md) · [Беларуская](CHANGELOG.be.md) · [Deutsch](CHANGELOG.de.md) · [Español](CHANGELOG.es.md) · [Français](CHANGELOG.fr.md) · [Türkçe](CHANGELOG.tr.md) · 한국어 · [中文](CHANGELOG.zh.md)

올해 음악을 20회 이상 들었다면 12월에 앱을 처음 열 때 결산이 표시됩니다. 통계 화면의 기간 선택 메뉴 위에 있는 카드를 눌러 다시 볼 수 있습니다.

### 라이브러리

- 프로필 사진이 기기에 저장되어 앱을 다시 시작해도 오프라인에서 볼 수 있습니다. 인터넷에 다시 연결되면 사진이 바뀌었는지 확인합니다.
- 새로 좋아요를 누른 곡이 목록 맨 위에 표시됩니다. 곡에 좋아요를 누르거나 곡을 다운로드하거나 앱을 다시 시작하면 기존에 좋아요를 누른 곡들이 사라지던 문제를 해결했습니다.

### SoundCloud Core

API 요청에 SoundCloud Core의 Rust 크레이트를 사용합니다. 릴레이 서버 간 자동 전환 문제를 수정했습니다.

### 재생

HLS 곡의 전체 버전이 있으면 해당 버전을 재생합니다. 이전에는 미리듣기만 재생되는 경우가 있었습니다.

이전 버전 · [Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md)
