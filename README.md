<p align="center">
  <img src="docs/icon.svg" width="148" alt="Лаз">
</p>

<h1 align="center">Лаз</h1>

<p align="center">
  <b>VPN для Android на Xray-core 26.11.9 со встроенной Hysteria 2</b><br>
  Jetpack Compose · Material 3 Expressive · сборка без Gradle
</p>

<p align="center">
  <a href="https://github.com/vxstream/laz/releases/latest"><img alt="Release" src="https://img.shields.io/github/v/release/vxstream/laz?style=for-the-badge&color=FF6B35&label=APK"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white">
  <img alt="Kotlin 2.4" src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white">
  <img alt="Xray-core 26.11.9" src="https://img.shields.io/badge/Xray--core-26.11.9-1B2A4A?style=for-the-badge">
</p>

<p align="center">
  <a href="https://github.com/vxstream/laz/releases/latest"><b>Скачать APK</b></a> ·
  <a href="#сборка-без-gradle">Собрать самому</a> ·
  <a href="docs/APP.md">Инструкция</a> ·
  <a href="docs/PROVIDERS.md">Провайдерам</a> ·
  <a href="providers.json">Проверенные провайдеры</a>
</p>

---

## Возможности

| | |
|---|---|
| **Протоколы** | VLESS (Reality, uTLS, XTLS-Vision, WS/gRPC/XHTTP/HTTPUpgrade/QUIC), VMess, Trojan, Shadowsocks, Hysteria 2, WireGuard, SOCKS, JSON-конфиги Xray |
| **Подписки** | ссылки и base64-списки, заголовки `profile-*`, `sub-info-*`, `announce`, `routing`; автообновление; маршруты, приложения и DNS от провайдера |
| **Флаги серверов** | эмодзи или ровная квадратная плитка; источник — страна выхода или флаг из названия сервера; эмодзи из ремарки (до 4) на углах флага с выступом за его границы и контрастной обводкой |
| **Провайдеры** | логотип и сведения подписки; подтверждённые провайдеры отмечены outline-звёздочкой справа сверху контейнера |
| **Сеть** | Xray-core + Hysteria 2 в `liblaz.so`; проверка пинга через прокси, скорость, страна выхода; при смене Wi‑Fi ↔ мобильный интернет сам поднимает туннель и сообщает об этом |
| **Обход блокировок** | локальный DNS, роутинг «местное напрямую», блокировка рекламы и QUIC, фрагментация TLS, обход приложений мимо VPN |
| **Оформление** | 20+ тем Material 3 Expressive, свой цвет, AMOLED, размер текста и карточек серверов, иконка в лаунчере, Material Shapes |
| **Обновления** | по воздуху из GitHub Releases: необязательное окно с описанием «Что нового», скачивание и установка |
| **Android TV** | Leanback-launcher, навигация пультом, видимый фокус, overscan-запас и ручной ввод ссылки вместо QR |

## Скриншоты

| Главная | Серверы | Флаги серверов |
|:---:|:---:|:---:|
| <img src="docs/screenshots/home.png" width="250"> | <img src="docs/screenshots/servers.png" width="250"> | <img src="docs/screenshots/flags.png" width="250"> |
| **Квадратные флаги** | **Обучение при запуске** | **Настройки** |
| <img src="docs/screenshots/servers-square.png" width="250"> | <img src="docs/screenshots/tour.png" width="250"> | <img src="docs/screenshots/settings.png" width="250"> |

## Сборка без Gradle

```bash
tools/setup.sh        # один раз: JDK, NDK, build-tools, kotlinc, R8, Xray, библиотеки (нужен Go 1.24+, около 6 ГБ)
tools/build-core.sh   # Go → liblaz.so через clang из NDK
./build.sh            # aapt2 → javac → kotlinc → R8 → zipalign → apksigner
```

Готовый APK окажется в `release/Laz-1.9.2.apk` (Android 8.0 и новее, arm64 и armv7).
`./build.sh res|code|dex|pack` запускает один шаг; версия задаётся так: `VN=1.9.2 VC=12 ./build.sh`.

Сборка также идёт в [GitHub Actions](.github/workflows/build.yml): на тег `v*` workflow собирает APK, прикладывает его к релизу и тем самым публикует обновление для уже установленных приложений.

> `keys/`: ключ подписи и пароль. **Сохраните их и никому не отдавайте**: без этого ключа обновление не встанет поверх установленной версии.

### Что где

| Папка | Что внутри |
|---|---|
| `core/` | Go: запуск Xray, прокси-пинг, страна по IP, загрузка подписок, JNI |
| `core/patches/` | правки Xray: `insecure=1` из ссылок, серверы без TLS, закрытие соединений gRPC и XHTTP после пинга |
| `app/src/app/laz/data/` | ссылки, подписки, сборка конфигов, реестр провайдеров, обновления |
| `app/src/app/laz/vpn/` | сервис VPN, плитка, фоновое обновление |
| `app/src/app/laz/ui/` | экраны, темы, флаги, обучение, анимации |
| `tools/` | сборка, geo-базы, иконки |
| `tests/` | проверки на компьютере: `ui/run.sh` рисует экраны, `T_CLASS=E2E ui/run.sh` гоняет VPN-сервис, `ui/smoke.sh` проверяет код после R8 |

## Документация

- [Инструкция по приложению](docs/APP.md) — подключение, серверы, настройки и диагностика.
- [Для провайдеров](docs/PROVIDERS.md) — формат подписок, метаданные, баннеры JSON-конфигов и контакты для добавления в реестр.

## Проверенные провайдеры

Список партнёрских провайдеров лежит в [providers.json](providers.json) в этом репозитории — его правит только автор приложения, подделать из подписки нельзя. Запись:

```json
{
  "providers": [
    { "domain": "example.com", "name": "Example VPN", "color": "#FF6B35", "logo": "https://example.com/logo.png" }
  ]
}
```

Если домен подписки (или её `profile-web-page-url` / `support-url`) совпадает с `domain` из реестра, у группы показывается фирменная звёздочка. Цвет применяется как небольшой акцент, а не как отдельная яркая тема.

## Обновления

При запуске (и по кнопке в «О приложении») Лаз смотрит последний релиз на GitHub: если тег новее установленной версии, показывает необязательное окно с описанием изменений из релиза, скачивает APK и открывает системный установщик.
