<p align="center">
<a href="import.md"><img src="https://img.shields.io/badge/RU-777777?style=flat-square" alt="Русский"/></a>
<a href="import.en.md"><img src="https://img.shields.io/badge/EN-777777?style=flat-square" alt="English"/></a>
<a href="import.uk.md"><img src="https://img.shields.io/badge/UK-0048FF?style=flat-square" alt="Українська"/></a>
<a href="import.be.md"><img src="https://img.shields.io/badge/BE-777777?style=flat-square" alt="Беларуская"/></a>
<a href="import.zh.md"><img src="https://img.shields.io/badge/ZH-777777?style=flat-square" alt="中文"/></a>
<a href="import.de.md"><img src="https://img.shields.io/badge/DE-777777?style=flat-square" alt="Deutsch"/></a>
<a href="import.fr.md"><img src="https://img.shields.io/badge/FR-777777?style=flat-square" alt="Français"/></a>
<a href="import.es.md"><img src="https://img.shields.io/badge/ES-777777?style=flat-square" alt="Español"/></a>
<a href="import.tr.md"><img src="https://img.shields.io/badge/TR-777777?style=flat-square" alt="Türkçe"/></a>
<a href="import.ko.md"><img src="https://img.shields.io/badge/KO-777777?style=flat-square" alt="한국어"/></a>
</p>

# Імпорт музики

Імпорт знаходиться в **Налаштування -> Імпорт (бета)**.
Як це працює:

- **Spotify, Яндекс Музика та VK Музика.** Застосунок шукає такі самі треки на SoundCloud за назвою та виконавцем.
- **YouTube.** Можна взяти сам трек із YouTube або знайти схожий на SoundCloud.
- Треки та плейлисти, узяті безпосередньо з YouTube, не синхронізуються із SoundCloud.
- Якщо в плейлисті понад 500 треків, створюються окремі плейлисти.
- Токени та сесії зберігаються лише на телефоні.

## За посиланням

1. Скопіюй посилання на трек, плейлист або альбом.
2. Встав його в поле "Імпорт за посиланням".
3. Вибери, куди додати, і натисни "Імпортувати".

Без входу працюють відкриті посилання. Для закритих плейлистів і лайків підключи акаунт нижче.

## Spotify

1. Відкрий [панель розробника Spotify](https://developer.spotify.com/dashboard) та увійди у свій акаунт.
2. Натисни **Create app**.
3. У **Redirect URIs** додай версії застосунку окремо:
   - Lite: `com.scd.android://spotify-auth`
   - Full: `com.scd.android.full://spotify-auth`
4. У **Which API/SDKs are you planning to use?** познач **Web API** і збережи.
5. У **Settings -> User Management** додай email акаунта Spotify.
6. Скопіюй **Client ID** і встав його в застосунку: **Імпорт -> Spotify -> Client ID**.
7. Натисни "Авторизувати застосунок" і підтверди доступ.

## YouTube

1. Відкрий **Імпорт -> YouTube (Music)** і натисни **Додати акаунт**.
2. Увійди в Google у вікні, що відкриється.
3. **Імпортувати лайки** шукає вподобані відео на SoundCloud.

## Yandex Music

1. Відкрий **Імпорт -> Яндекс Музика** і натисни **Увійти через Яндекс**.
2. Вибери потрібний акаунт у браузері.
3. Скопіюй адресу сторінки після переходу та натисни **Вставити посилання**.
4. Натисни **Імпортувати лайки**.

## VK Music

1. Відкрий **Налаштування -> Імпорт -> VK Музика**.
2. Натисни **Увійти через VK** (відкриється браузер) або спробуй автоматичний вхід.
3. Скопіюй повну адресу сторінки після входу, повернись у застосунок і натисни **Вставити посилання** (або встав токен вручну).
4. Натисни **Імпортувати лайки** (за потреби увімкни завантаження треків).

Токен зберігається лише на пристрої. Щоб змінити акаунт, натисни **Забути акаунт**.
