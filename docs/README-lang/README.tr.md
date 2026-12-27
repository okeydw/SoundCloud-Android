<p align="center">
<a href="../../README.md"><img src="https://img.shields.io/badge/RU-777777?style=flat-square" alt="Русский"/></a>
<a href="README.en.md"><img src="https://img.shields.io/badge/EN-777777?style=flat-square" alt="English"/></a>
<a href="README.be.md"><img src="https://img.shields.io/badge/BE-777777?style=flat-square" alt="Беларуская"/></a>
<a href="README.zh.md"><img src="https://img.shields.io/badge/ZH-777777?style=flat-square" alt="中文"/></a>
<a href="README.de.md"><img src="https://img.shields.io/badge/DE-777777?style=flat-square" alt="Deutsch"/></a>
<a href="README.fr.md"><img src="https://img.shields.io/badge/FR-777777?style=flat-square" alt="Français"/></a>
<a href="README.es.md"><img src="https://img.shields.io/badge/ES-777777?style=flat-square" alt="Español"/></a>
<a href="README.tr.md"><img src="https://img.shields.io/badge/TR-FF5500?style=flat-square" alt="Türkçe"/></a>
<a href="README.ko.md"><img src="https://img.shields.io/badge/KO-777777?style=flat-square" alt="한국어"/></a>
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest">
<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/main/docs/icon.png" width="160px" alt="SoundCloud Android" />
</a>
</p>

<h1 align="center">SoundCloud Android</h1>

<p align="center">
<b>Android için resmi olmayan SoundCloud istemcisi</b><br>
Dalga · Listeler · Çevrimdışı müzik
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://img.shields.io/github/v/release/okeydw/SoundCloud-Android?style=for-the-badge&logo=github&color=FF5500&label=VERSION" alt="Version"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android/releases"><img src="https://img.shields.io/github/downloads/okeydw/SoundCloud-Android/total?style=for-the-badge&logo=github&color=FF5500&label=Downloads" alt="Downloads"/></a>
<a href="../../LICENSE"><img src="https://img.shields.io/badge/License-MIT-FF5500?style=for-the-badge" alt="License"/></a>
</p>

<p align="center">
<a href="https://github.com/zxcloli666/SoundCloud-Desktop"><img src="https://img.shields.io/badge/Desktop-777777?style=for-the-badge&logo=github&logoColor=white" alt="Desktop"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://img.shields.io/badge/APK_%C4%B0ndir-FF5500?style=for-the-badge&logo=android&logoColor=white" alt="APK İndir"/></a>
<a href="https://github.com/okeydw/SoundCloud-IOS"><img src="https://img.shields.io/badge/iOS-777777?style=for-the-badge&logo=apple&logoColor=white" alt="iOS"/></a>
</p>

<p align="center">
<a href="https://t.me/soundcloud_desktop"><b>Telegram</b></a> |
<a href="https://discord.gg/Au3ebtfYu3"><b>Discord</b></a> |
<a href="https://getsoundcloud.app/"><b>Site</b></a> |
<a href="https://docs.getsoundcloud.app/"><b>Belgeler</b></a>
</p>

---

## Bu nedir?

SoundCloud Android; Kotlin, Jetpack Compose ve Media3 ile yazılmış yerel bir SoundCloud istemcisidir. Giriş ve müzikler [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop) ile aynıdır: beğeniler, listeler ve geçmiş cihazlar arasında eşitlenir.

Aynı telefona yan yana iki sürüm kurulabilir:
- **SoundCloud Full** - masaüstü tarzı cam tasarım, temalar, aura ve video klipler.
- **SoundCloud Lite** - eski veya zayıf telefonlar için sadeleştirilmiş hafif arayüz.

---

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest"><img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/poster-tr.webp" width="100%" alt="SoundCloud Android özeti: Dalga, Shazam, Listeler, klipler, profil stili, Yıl özeti, EQ ve 8D" /></a>
</p>

---

> [!WARNING]
> **Ücretsiz olanlar ve Star içeriği**
>
> Uygulamayı reklamsız ve captcha olmadan ücretsiz kullanabilirsin. **Star** ek özellikler isteyen ve sunucu masraflarına destek olmak isteyenler içindir.
>
> - **Ücretsiz:** HQ ses, Dalga, Shazam, Listeler, şarkı sözleri, klipler, listeler ve beğeniler, çevrimdışı ve önbellek, 10 bant EQ, hız ve ton, aktarım, temalar ve RGB paleti, Yıl özeti, 10 adede kadar süper beğeni, Discord durumu.
> - **Star:** UQ ses, ses sahneleri (8D, yankı, bas güçlendirme, hız sahneleri), sırasız özel sunucu, profil stili (aura, fontlar, gradyan, parıltı), Özet temaları, sınırsız süper beğeni.
> - **Profil etiketleri:** etiket mağazasında ayrı satılır, Star aboneliği gerekmez.

---

## Canlı görünüm

### Canlı şarkı sözleri

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/live-lyrics-tr.webp" width="100%" alt="Canlı şarkı sözleri" />

Vurgu harf, kelime veya tam satır olarak çalışır. Eksik sözler LRCLIB üzerinden bulunup zamanları düzeltilebilir.

### Oynatıcıda klipler

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/live-clips-tr.webp" width="100%" alt="Oynatıcıda klipler" />

Parçanın klibi varsa ayarlarda kare kapak yerine veya tam ekran arka plan olarak seçilebilir.

### Full ve Lite

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-Android/b2fd15f7329a1a8544bf06f357b585dc22616c41/readme/full-and-lite-tr.webp" width="100%" alt="Full ve Lite" />

İki sürümde de sürüklenebilir sıra bulunur. İndirmeler ve listeler ortaktır (şu an beta).

---

<details>
<summary><b>Resmi SoundCloud ile karşılaştırma</b></summary>

| Özellik | Resmi SoundCloud | SoundCloud Android |
| --- | :---: | :---: |
| Reklam ve captcha yok | hayır | evet |
| Çoklu dil (Türkçe dahil) | hayır | evet |
| Dalga ve ses izi | hayır | evet |
| Yerleşik Shazam ve Listeler | hayır | evet |
| Oynatıcıda sözler ve klipler | kısmen | evet |
| 10 bant EQ, hız ve ton | hayır | evet |
| Ses sahneleri (8D, yankı, bas) | hayır | evet (Star) |
| Çevrimdışı kütüphane ve önbellek | abonelik | evet |
| Yıl özeti | kısmen | evet (ek temalar - Star) |
| Spotify, Yandex, YouTube ve VK aktarımı | hayır | evet |
| Temalar ve RGB paleti | hayır | evet |
| Profil stili (rumuz, aura) | hayır | evet (Star) |
| Discord Rich Presence | hayır | evet |

</details>

---

## İndir

[Sürümler sayfasına](https://github.com/okeydw/SoundCloud-Android/releases/latest) git ve istediğin `.apk` dosyasını indir:

| Dosya | Sürüm |
| --- | --- |
| `SoundCloud-Full-vX.Y.Z.apk` | SoundCloud, cam tasarım |
| `SoundCloud-Lite-vX.Y.Z.apk` | SoundCloud Lite, hafif arayüz |

Dosyayı aç ve bilinmeyen kaynaklara izin ver. Sonraki güncellemeler uygulama içinden kurulur. Android 8.0+ gerekir.

Ayrıca [iOS beta](https://github.com/okeydw/SoundCloud-IOS) da var.

---

## Giriş yap

1. **Masaüstünden QR (önerilen).** [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop) içinde Ayarlar -> Hesap -> Oturumu aktar bölümünden kodu tara.
2. **Telefondan QR.** Giriş ekranında «Giriş QR kodunu göster»e bas ve açık bir cihazla tara.
3. **Tarayıcı.** Standart SoundCloud girişi; başka yerde giriş yaparsan oturum sıfırlanabilir.

---

## Neler var

- **Dalga ve ses izi** - beğeni ve geçmişe göre öneriler, daraltılabilir kart ve tam ekran kaydırma.
- **Shazam ve Listeler** - mikrofonla parça tanıma ve aramada 24 sa / 7 g / 30 g listeleri.
- **Yıl özeti** - slaytlar, ses galaksisi, ilk 50 parça, dönemler ve poster.
- **Profil stili ve etiket mağazası** - aura, font, gradyan (Star) ve önizlemeli ayrı etiket paketleri.
- **Ses** - 10 bant EQ, ön ayarlar, AutoEQ / Peace aktarımı, hız, ton, preamp, crossfade, ses dengeleme ve sessizlik atlama. 8D, yankı ve bas Star ile açılır.
- **Oynatıcı ve kütüphane** - canlı sözler, klipler, sürüklenebilir sıra (Full ve Lite), Spotify tarzı sanatçı listesi, yerel ve bulut listeler.
- **Çevrimdışı ve pil** - internetsiz önbellek çalma, HLS kontrolü, manuel/otomatik pil tasarrufu, Android Keystore şifreleme, günlük dışa aktarma.
- **Aktarım** - YouTube / YouTube Music, Spotify, Yandex Music, VK Music, TXT / CSV / M3U. [Ayrıntılar](../import-lang/import.tr.md)

---

## Geri bildirim

Soru ve sohbet: [Discord](https://discord.gg/Au3ebtfYu3) | [Telegram](https://t.me/soundcloud_desktop) | [Hata rehberi](https://docs.getsoundcloud.app/fix/errors)

Günlükleri Ayarlar -> Günlükler -> Dışa aktar yolundan alıp [GitHub Issue](https://github.com/okeydw/SoundCloud-Android/issues/new/choose) içine ekle.

---

## Teknoloji ve geliştirme

| Katman | Teknoloji |
| --- | --- |
| Dil | Kotlin |
| UI | Jetpack Compose, Material 3, Haze (Full cam arayüz) |
| Ses | Media3 (ExoPlayer + MediaSession), yerel DSP |
| Ağ | OkHttp, kotlinx.serialization, SoundCloud Core (Rust) |
| Depolama | SharedPreferences + Android Keystore (oturum), JSON indeksler |

Derlemek için JDK 17 ve Android SDK 35 gerekir:

```bash
./gradlew assembleLiteDebug assembleFullDebug
./gradlew :domain:test :core:testDebugUnitTest :ui-shared:testDebugUnitTest :app:testLiteDebugUnitTest :app:testFullDebugUnitTest
./gradlew lintLiteDebug lintFullDebug
```

`vX.Y.Z` etiketleri iki APK dosyasını aynı anahtarla imzalar. Tireli etiketler (`v0.5.1-beta.1`) ve `workflow_dispatch` uygulama içi bildirim göndermeden ön sürüm yayınlar.

Ağ ve önbellek mantığı Desktop, Android ve iOS’ta ortak kullanılan Rust çekirdeği [SoundCloud Core](https://github.com/zxcloli666/SoundCloud-Core) üzerinde çalışır.

Sürüm değişiklikleri [CHANGELOG.md](../../CHANGELOG.md) dosyasında.

---

## İstatistikler

<p align="center">
<img src="https://zxcloli666.github.io/download-history/okeydw_SoundCloud-Android.svg" alt="İndirme geçmişi" />
</p>

---

## Lisans

MIT. Ayrıntılar [LICENSE](../../LICENSE) dosyasında.

_SoundCloud, SoundCloud Ltd. şirketinin ticari markasıdır. Bu uygulamanın SoundCloud ile bağlantısı yoktur._

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-Android/releases/latest">
<img src="https://img.shields.io/badge/SoundCloud_Android_%C4%B0ndir-FF5500?style=for-the-badge&logo=android&logoColor=white" alt="SoundCloud Android İndir"/>
</a>
</p>
