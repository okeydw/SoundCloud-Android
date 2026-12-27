<p align="center">
<a href="../../README.md"><img src="https://img.shields.io/badge/RU-777777?style=flat-square" alt="Русский"/></a>
<a href="README.en.md"><img src="https://img.shields.io/badge/EN-777777?style=flat-square" alt="English"/></a>
<a href="README.be.md"><img src="https://img.shields.io/badge/BE-777777?style=flat-square" alt="Беларуская"/></a>
<a href="README.zh.md"><img src="https://img.shields.io/badge/ZH-777777?style=flat-square" alt="中文"/></a>
<a href="README.de.md"><img src="https://img.shields.io/badge/DE-FF5500?style=flat-square" alt="Deutsch"/></a>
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
<b>Inoffizieller SoundCloud-Client für Android</b><br>
Wave · Playlists · Offline-Musik
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://img.shields.io/github/v/release/okeydw/SoundCloud-Android?style=for-the-badge&logo=github&color=FF5500&label=VERSION" alt="Version"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android/releases"><img src="https://img.shields.io/github/downloads/okeydw/SoundCloud-Android/total?style=for-the-badge&logo=github&color=FF5500&label=Downloads" alt="Downloads"/></a>
<a href="../../LICENSE"><img src="https://img.shields.io/badge/License-MIT-FF5500?style=for-the-badge" alt="License"/></a>
</p>

<p align="center">
<a href="https://github.com/zxcloli666/SoundCloud-Desktop"><img src="https://img.shields.io/badge/Desktop-777777?style=for-the-badge&logo=github&logoColor=white" alt="Desktop"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://img.shields.io/badge/APK_laden-FF5500?style=for-the-badge&logo=android&logoColor=white" alt="APK laden"/></a>
<a href="https://github.com/okeydw/SoundCloud-IOS"><img src="https://img.shields.io/badge/iOS-777777?style=for-the-badge&logo=apple&logoColor=white" alt="iOS"/></a>
</p>

<p align="center">
<a href="https://t.me/soundcloud_desktop"><b>Telegram</b></a> |
<a href="https://discord.gg/Au3ebtfYu3"><b>Discord</b></a> |
<a href="https://getsoundcloud.app/"><b>Website</b></a> |
<a href="https://docs.getsoundcloud.app/"><b>Doku</b></a>
</p>

---

## Was ist das?

SoundCloud Android ist ein nativer SoundCloud-Client mit Kotlin, Jetpack Compose und Media3. Login und Bibliothek entsprechen [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop): Likes, Playlists und Verlauf werden geräteübergreifend synchronisiert.

Zwei Builds lassen sich parallel installieren:
- **SoundCloud Full** - Glas-UI im Desktop-Stil, Themes, Profil-Aura und Musikvideos.
- **SoundCloud Lite** - schlanke Oberfläche mit weniger Grafikaufwand für ältere Geräte.

---

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/poster-de.webp" width="100%" alt="SoundCloud Android Übersicht: Wave, Shazam, Top-Charts, Clips, Profilstil, Jahresrückblick, EQ und 8D" /></a>
</p>

---

> [!WARNING]
> **Was kostenlos ist und was Star braucht**
>
> Die App lässt sich kostenlos ohne Werbung und Captcha nutzen. **Star** ist optional für Extras und hilft bei den Serverkosten.
>
> - **Kostenlos:** HQ-Audio, Wave, Shazam, Top-Charts, Lyrics, Clips, Playlists und Likes, Offline & Cache, 10-Band-EQ, Tempo und Pitch, Import, Themes & RGB-Palette, Jahresrückblick, bis zu 10 Superlikes, Discord-Status.
> - **Star:** UQ-Audio, Soundszenen (8D, Hall, Bass-Boost, Tempo-Szenen), eigener Server ohne Warteschlange, Profil-Design (Aura, Schriften, Verläufe, Leuchten), Recap-Themes, unbegrenzte Superlikes.
> - **Profil-Tags:** werden separat im Tag-Shop verkauft; Star ist dafür nicht nötig.

---

## Live ansehen

### Live-Lyrics

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/live-lyrics-de.webp" width="100%" alt="Live-Lyrics" />

Die Markierung läuft buchstaben-, wort- oder zeilenweise. Fehlende Texte lassen sich über LRCLIB suchen, zeitlich anpassen und lokal speichern.

### Clips direkt im Player

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/live-clips-de.webp" width="100%" alt="Clips direkt im Player" />

Hat ein Track ein Video, kannst du es statt des Covers oder als Vollbild-Hintergrund anzeigen.

### Full und Lite

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/full-and-lite-de.webp" width="100%" alt="Full und Lite" />

Beide Versionen unterstützen eine sortierbare Warteschlange. Downloads und Playlists sind gemeinsam (derzeit Beta).

---

<details>
<summary><b>Vergleich mit dem offiziellen SoundCloud</b></summary>

| Funktion | Offizielles SoundCloud | SoundCloud Android |
| --- | :---: | :---: |
| Ohne Werbung und Captcha | nein | ja |
| Mehrsprachig (inkl. Deutsch) | nein | ja |
| Wave & Klangprofil | nein | ja |
| Shazam & Top-Charts | nein | ja |
| Lyrics & Clips im Player | teilweise | ja |
| 10-Band-EQ, Tempo & Pitch | nein | ja |
| Soundszenen (8D, Hall, Bass-Boost) | nein | ja (Star) |
| Offline-Bibliothek & Cache | Abo | ja |
| Jahresrückblick | teilweise | ja (Extra-Themes - Star) |
| Import von Spotify, Yandex, YouTube & VK | nein | ja |
| Themes & RGB-Palette | nein | ja |
| Profilstil (Name, Aura) | nein | ja (Star) |
| Discord Rich Presence | nein | ja |

</details>

---

## Download

Öffne die [Releases-Seite](https://github.com/okeydw/SoundCloud-Android/releases/latest) und lade die passende `.apk`:

| Datei | Build |
| --- | --- |
| `SoundCloud-Full-vX.Y.Z.apk` | SoundCloud, Glas-UI |
| `SoundCloud-Lite-vX.Y.Z.apk` | SoundCloud Lite, leichte UI |

Datei öffnen und Installation aus unbekannten Quellen erlauben. Updates laufen danach direkt in der App. Android 8.0 oder neuer.

Es gibt auch eine [iOS-Beta](https://github.com/okeydw/SoundCloud-IOS).

---

## Anmelden

1. **QR vom Desktop (empfohlen).** In [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop) Einstellungen -> Konto -> Sitzung übertragen öffnen und Code scannen.
2. **QR vom Telefon.** Auf dem Login-Bildschirm „Login-QR anzeigen“ tippen und mit einem angemeldeten Gerät scannen.
3. **Browser-Login.** Regulärer SoundCloud-Login; die Sitzung kann bei Anmeldung an anderer Stelle zurückgesetzt werden.

---

## Was drinsteckt

- **Wave und Klangprofil** - Empfehlungen nach Likes und Verlauf. Die Profilkarte ist einklappbar, Wave läuft im Vollbild mit Swipes.
- **Shazam und Top-Charts** - Titelerkennung per Mikrofon sowie 24 h-, 7 d- und 30 d-Charts direkt in der Suche.
- **Jahresrückblick** - Story-Slides, Klanggalaxie, Top 50, Ären und Poster.
- **Profil-Design und Tag-Shop** - Aura, Schriften, Verläufe (Star) sowie Tag-Pakete mit Vorschau (separat).
- **Audio** - 10-Band-EQ, Presets, AutoEQ / Peace-Import, Tempo, Pitch, Preamp, Crossfade, Lautstärkenormalisierung und Stille überspringen. 8D, Hall und Bass-Boost über Star.
- **Player und Bibliothek** - Live-Lyrics, Clips, Drag-Queue (Full & Lite), Artist-Auswahl wie bei Spotify, lokale und Cloud-Playlists.
- **Offline und Akku** - Offline-Cache, HLS-Prüfung, manueller und automatischer Energiesparmodus, Android Keystore-Verschlüsselung, Log-Export.
- **Import** - YouTube / YouTube Music, Spotify, Yandex Music, VK Music, TXT / CSV / M3U. [Mehr dazu](../import-lang/import.de.md)

---

## Feedback

Fragen und Austausch: [Discord](https://discord.gg/Au3ebtfYu3) | [Telegram](https://t.me/soundcloud_desktop) | [Fehlerhilfe](https://docs.getsoundcloud.app/fix/errors)

Logs unter Einstellungen -> Logs -> Exportieren sichern und an ein [GitHub Issue](https://github.com/okeydw/SoundCloud-Android/issues/new/choose) anhängen.

---

## Stack und Entwicklung

| Schicht | Technologie |
| --- | --- |
| Sprache | Kotlin |
| UI | Jetpack Compose, Material 3, Haze (Glas in Full) |
| Audio | Media3 (ExoPlayer + MediaSession), natives DSP |
| Netzwerk | OkHttp, kotlinx.serialization, SoundCloud Core (Rust) |
| Speicher | SharedPreferences + Android Keystore (Session), JSON-Indizes |

Zum Bauen brauchst du JDK 17 und Android SDK 35:

```bash
./gradlew assembleLiteDebug assembleFullDebug
./gradlew :domain:test :core:testDebugUnitTest :ui-shared:testDebugUnitTest :app:testLiteDebugUnitTest :app:testFullDebugUnitTest
./gradlew lintLiteDebug lintFullDebug
```

Tags wie `vX.Y.Z` bauen und signieren beide APKs mit demselben Schlüssel. Tags mit Bindestrich (`v0.5.1-beta.1`) und `workflow_dispatch` erstellen ein Pre-Release ohne In-App-Hinweis.

Netzwerk- und Cache-Logik laufen auf dem gemeinsamen Rust-Kern [SoundCloud Core](https://github.com/zxcloli666/SoundCloud-Core) für Desktop, Android und iOS.

Änderungen nach Version findest du in [CHANGELOG.md](../../CHANGELOG.md).

---

## Statistik

<p align="center">
<img src="https://zxcloli666.github.io/download-history/okeydw_SoundCloud-Android.svg" alt="Download-Verlauf" />
</p>

---

## Lizenz

MIT. Details in [LICENSE](../../LICENSE).

_SoundCloud ist eine Marke von SoundCloud Ltd. Diese App steht nicht mit SoundCloud in Verbindung._

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest">
<img src="https://img.shields.io/badge/SoundCloud_Android_laden-FF5500?style=for-the-badge&logo=android&logoColor=white" alt="SoundCloud Android laden"/>
</a>
</p>
