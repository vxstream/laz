# Лаз

VPN для Android на Xray-core 26.11.9 со встроенной Hysteria 2. Интерфейс: Jetpack Compose, Material 3 Expressive.

- Готового APK здесь нет, только исходники. Сборка кладёт его в `release/Laz-1.1.apk` (Android 8.0 и новее, arm64 и armv7).
- `keys/`: ключ подписи и пароль. **Сохраните их и никому не отдавайте**: без этого ключа обновление не встанет поверх установленной версии.

## Сборка без Gradle

```bash
tools/setup.sh        # один раз: JDK, NDK, build-tools, kotlinc, R8, Xray, библиотеки (нужен Go 1.24+, около 6 ГБ)
tools/build-core.sh   # Go → liblaz.so через clang из NDK
./build.sh            # aapt2 → javac → kotlinc → R8 → zipalign → apksigner
```

`./build.sh res|code|dex|pack` запускает один шаг. Версия задаётся так: `VN=1.1 VC=2 ./build.sh`.

## Что где

| Папка | Что внутри |
|---|---|
| `core/` | Go: запуск Xray, прокси-пинг, страна по IP, загрузка подписок, JNI |
| `core/patches/` | правки Xray: `insecure=1` из ссылок, серверы без TLS, закрытие соединений gRPC и XHTTP после пинга |
| `app/src/app/laz/data/` | ссылки, подписки, сборка конфигов, список местных приложений |
| `app/src/app/laz/vpn/` | сервис VPN, плитка, фоновое обновление |
| `app/src/app/laz/ui/` | экраны, темы, анимации |
| `tools/` | сборка, geo-базы, иконки |
| `tests/` | проверки на компьютере: `ui/run.sh` рисует экраны, `T_CLASS=E2E ui/run.sh` гоняет VPN-сервис, `ui/smoke.sh` проверяет код после R8 |

## Подписки

Форматы: список ссылок (обычный или base64), JSON-конфиги Xray. Протоколы: VLESS, VMess, Trojan, Shadowsocks, Hysteria 2, WireGuard, SOCKS.

Хедеры (или строки `#ключ: значение` в теле): `profile-title`, `profile-logo`, `subscription-userinfo`, `profile-update-interval`, `support-url`, `profile-web-page-url`, `announce`, `content-disposition`, `routing`, `routing-enable`, `new-url`, `new-domain`, `fallback-url`, `sub-info-*`, `sub-expire-button-link`, `per-app-proxy-mode`, `per-app-proxy-list`, `check-url-via-proxy`, `test-url`, `change-user-agent`, `fragmentation-*`.

- `profile-logo: https://…` — логотип подписки (только ссылка), показывается в шапке группы и в окне подписки.
- Описание сервера — в ссылке: `…#Имя?serverDescription=<base64>`, либо `meta.serverDescription` в JSON-конфиге; показывается в карточке и окне сервера.
- Флаги: в настройках «Подписки» выбираются вид флага (эмодзи / квадратная плитка) и источник (страна выхода / флаг из названия сервера). Эмодзи из названия сервера помимо флага показываются по углам плитки флага (до 4).

## Проверенные провайдеры

Список партнёрских провайдеров лежит в [providers.json](providers.json) в этом репозитории — его правит только автор приложения, подделать из подписки нельзя. Запись: `domain`, `name`, `color` (`#RRGGBB`), `logo`. Если домен подписки (или её `profile-web-page-url` / `support-url`) совпадает с `domain` из реестра, подписка получает градиентную шапку со свечением, фирменный цвет, логотип с вращающимся кольцом и бейдж «Проверенный провайдер».

## Обновления

При запуске (и по кнопке в «О приложении») Лаз смотрит последний релиз на GitHub: если тег новее установленной версии, показывает необязательное окно с описанием изменений из релиза, скачивает APK и открывает системный установщик.

Диплинки: `laz://import/<ссылка>`, `hiddify://import/…`, `hiddify://install-sub?url=…`, `happ://add/…`, `happ://routing/onadd/…`, а также сами `vless://`, `hysteria2://` и другие. Ссылки `happ://crypt…` открывает только Happ.
