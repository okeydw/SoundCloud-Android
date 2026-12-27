<p align="center">
<a href="../../README.md"><img src="https://img.shields.io/badge/RU-777777?style=flat-square" alt="Русский"/></a>
<a href="README.en.md"><img src="https://img.shields.io/badge/EN-FF5500?style=flat-square" alt="English"/></a>
<a href="README.be.md"><img src="https://img.shields.io/badge/BE-777777?style=flat-square" alt="Беларуская"/></a>
<a href="README.zh.md"><img src="https://img.shields.io/badge/ZH-777777?style=flat-square" alt="中文"/></a>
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
<b>Unofficial SoundCloud client for Android</b><br>
Wave · Playlists · Offline music
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://img.shields.io/github/v/release/okeydw/SoundCloud-Android?style=for-the-badge&logo=github&color=FF5500&label=VERSION" alt="Version"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android/releases"><img src="https://img.shields.io/github/downloads/okeydw/SoundCloud-Android/total?style=for-the-badge&logo=github&color=FF5500&label=Downloads" alt="Downloads"/></a>
<a href="../../LICENSE"><img src="https://img.shields.io/badge/License-MIT-FF5500?style=for-the-badge" alt="License"/></a>
</p>

<p align="center">
<a href="https://github.com/zxcloli666/SoundCloud-Desktop"><img src="https://img.shields.io/badge/Desktop-777777?style=for-the-badge&logo=github&logoColor=white" alt="Desktop"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://img.shields.io/badge/Download_APK-FF5500?style=for-the-badge&logo=android&logoColor=white" alt="Download APK"/></a>
<a href="https://github.com/okeydw/SoundCloud-IOS"><img src="https://img.shields.io/badge/iOS-777777?style=for-the-badge&logo=apple&logoColor=white" alt="iOS"/></a>
</p>

<p align="center">
<a href="https://t.me/soundcloud_desktop"><b>Telegram</b></a> |
<a href="https://discord.gg/Au3ebtfYu3"><b>Discord</b></a> |
<a href="https://getsoundcloud.app/"><b>Website</b></a> |
<a href="https://docs.getsoundcloud.app/"><b>Docs</b></a>
</p>

---

## What is it?

SoundCloud Android is a native SoundCloud client built with Kotlin, Jetpack Compose, and Media3. Sign-in and music match [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop): likes, playlists, and history sync across devices.

Two builds can be installed side by side on the same phone:
- **SoundCloud Full** - Desktop-style Glass UI, themes, profile aura, and music videos.
- **SoundCloud Lite** - stripped-back interface with lower overhead for older or slower phones.

---

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/poster-en.webp" width="100%" alt="SoundCloud Android overview: Wave, Shazam, Top Charts, clips, profile style, Year Recap, EQ and 8D" /></a>
</p>

---

> [!WARNING]
> **What is free and what requires Star**
>
> You can use the app for free with no ads or captcha. **Star** is optional for extra features and helps cover server costs.
>
> - **Free:** HQ audio, Wave, Shazam, Top Charts, lyrics, clips, playlists and likes, offline and cache, 10-band EQ, speed and pitch, import, themes and RGB palette, Year Recap, up to 10 superlikes, Discord status.
> - **Star:** UQ audio, sound scenes (8D, reverb, bass boost, speed scenes), dedicated server without queues, profile styling (aura, nickname fonts, gradients, glow), Year Recap themes, unlimited superlikes.
> - **Profile tags:** sold separately in the tag shop; Star is not required.

---

## See it in action

### Live lyrics

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/live-lyrics-en.webp" width="100%" alt="Live lyrics" />

Highlight works by letter, word, or full line. Missing lyrics can be pulled from LRCLIB, adjusted for timing, and saved locally.

### Clips in the player

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/live-clips-en.webp" width="100%" alt="Clips in the player" />

When a track has a video clip, you can show it in place of the square cover or behind the full player screen.

### Full and Lite

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/full-and-lite-en.webp" width="100%" alt="Full and Lite" />

Both builds include a draggable queue. Downloads and playlists are shared between them (currently in beta).

---

<details>
<summary><b>Comparison with official SoundCloud</b></summary>

| Feature | Official SoundCloud | SoundCloud Android |
| --- | :---: | :---: |
| No ads or captcha | no | yes |
| Russian UI (9 languages total) | no | yes |
| Wave & sound fingerprint | no | yes |
| Built-in Shazam & Top Charts | no | yes |
| Lyrics & clips in player | partial | yes |
| 10-band EQ, speed & pitch | no | yes |
| Sound scenes (8D, reverb, bass boost) | no | yes (Star) |
| Offline library & cache | paid plan | yes |
| Year Recap | partial | yes (extra themes - Star) |
| Spotify, Yandex Music, YouTube & VK import | no | yes |
| Themes & RGB palette | no | yes |
| Profile style (nickname, aura) | no | yes (Star) |
| Discord Rich Presence | no | yes |

</details>

---

## Download

Open the [releases page](https://github.com/okeydw/SoundCloud-Android/releases/latest) and grab the `.apk` you want:

| File | Build |
| --- | --- |
| `SoundCloud-Full-vX.Y.Z.apk` | SoundCloud, Glass UI |
| `SoundCloud-Lite-vX.Y.Z.apk` | SoundCloud Lite, lightweight UI |

Open the file on your phone and allow installs from unknown sources. Future updates install inside the app. Requires Android 8.0 or newer.

There is also an [iOS beta](https://github.com/okeydw/SoundCloud-IOS).

---

## How to sign in

1. **QR from Desktop (recommended).** In [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop), open Settings -> Account -> Transfer session to another device and scan the code.
2. **QR from phone.** On the sign-in screen, tap "Show sign-in QR" and scan it from a device where you are already logged in.
3. **Browser login.** Standard SoundCloud sign-in. This session may reset if you sign in elsewhere.

---

## What is inside

- **Wave and sound fingerprint** - recommendations based on likes and history. The fingerprint card collapses, and full-screen Wave has swipes and a scrubber.
- **Shazam and Top Charts** - mic track recognition and 24h / 7d / 30d charts in search tiles.
- **Year Recap** - story slides, sound galaxy, top 50 tracks, eras, and a poster.
- **Profile styling and tag shop** - aura, fonts, gradients, and nickname glow (Star), plus tag packs with previews (sold separately).
- **Audio** - 10-band EQ, presets, AutoEQ / Peace import, speed, pitch, preamp, crossfade, loudness normalization, and silence skip. 8D, reverb, and bass boost use Star.
- **Player and library** - live lyrics, clips, draggable queue (Full and Lite), Spotify-style artist picker, local and cloud playlists, manual like order.
- **Offline and battery** - cached playback without internet, HLS integrity check, manual and automatic battery saver, session encryption with Android Keystore, log export to clipboard or file.
- **Import** - YouTube / YouTube Music, Spotify, Yandex Music, VK Music, TXT / CSV / M3U lists. [Details](../import-lang/import.en.md)

---

## Feedback

Questions and discussion: [Discord](https://discord.gg/Au3ebtfYu3) | [Telegram](https://t.me/soundcloud_desktop) | [Error guide](https://docs.getsoundcloud.app/fix/errors)

Export logs from Settings -> Logs -> Export and attach them to a [GitHub Issue](https://github.com/okeydw/SoundCloud-Android/issues/new/choose).

---

## Stack and development

| Layer | Tech |
| --- | --- |
| Language | Kotlin |
| UI | Jetpack Compose, Material 3, Haze (glass in Full) |
| Audio | Media3 (ExoPlayer + MediaSession), native DSP |
| Network | OkHttp, kotlinx.serialization, SoundCloud Core (Rust) |
| Storage | SharedPreferences + Android Keystore (session), JSON indexes |

Building requires JDK 17 and Android SDK 35:

```bash
./gradlew assembleLiteDebug assembleFullDebug
./gradlew :domain:test :core:testDebugUnitTest :ui-shared:testDebugUnitTest :app:testLiteDebugUnitTest :app:testFullDebugUnitTest
./gradlew lintLiteDebug lintFullDebug
```

Tags like `vX.Y.Z` build and sign both APKs with the same key. Hyphenated tags (`v0.5.1-beta.1`) and manual `workflow_dispatch` publish a pre-release without in-app update prompts.

Networking and cache logic run on the shared Rust core [SoundCloud Core](https://github.com/zxcloli666/SoundCloud-Core) used by Desktop, Android, and iOS.

Version history is in [CHANGELOG.md](../../CHANGELOG.md).

---

## Stats

<p align="center">
<img src="https://zxcloli666.github.io/download-history/okeydw_SoundCloud-Android.svg" alt="Download history" />
</p>

---

## License

MIT. See [LICENSE](../../LICENSE).

_SoundCloud is a trademark of SoundCloud Ltd. This app is not affiliated with SoundCloud._

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest">
<img src="https://img.shields.io/badge/Download_SoundCloud_Android-FF5500?style=for-the-badge&logo=android&logoColor=white" alt="Download SoundCloud Android"/>
</a>
</p>
