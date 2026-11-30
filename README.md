# Я Интернет — Android

## ⬇️ Скачать

**[Скачать APK для телефона](https://github.com/iluxXOn/yanetapp-android/releases/latest/download/YaInternet_arm64-v8a.apk)** — подходит почти всем современным Android-телефонам.

Если не устанавливается: [универсальный APK](https://github.com/iluxXOn/yanetapp-android/releases/latest/download/YaInternet_universal.apk) (больше по размеру, работает везде).
Все версии: [Releases](https://github.com/iluxXOn/yanetapp-android/releases).

---

VPN-клиент на ядре [Xray-core](https://github.com/XTLS/Xray-core). Ядро подключено через официальную
библиотеку [XTLS/libXray](https://github.com/XTLS/libXray), туннель — встроенный TUN Xray поверх VpnService.

## Что умеет

- Подписки любого VPN-сервиса, несколько сразу. Запрос подписки идёт с теми же данными об устройстве,
  что у Happ и INCY (`x-hwid`, `x-device-os`, `x-ver-os`, `x-device-model`), поэтому панели с лимитом
  устройств (Remnawave HWID) принимают приложение.
- Форматы: ссылки vless / vmess / trojan / ss / hysteria2, списки в Base64, полные Xray JSON (Remnawave).
- Из заголовков подписки берутся название, срок, трафик, ссылка поддержки и объявления.
- Пинг серверов, автовыбор самого быстрого, российские сайты напрямую, раздельное туннелирование по приложениям.
- Ссылка `yainternet://add/<ссылка подписки>` добавляет подписку в одно касание.
- Кнопка «Проверить обновления» скачивает новую версию из Releases этого репозитория.

## Сборка

```sh
bash scripts/fetch-libxray.sh   # скачивает libXray из релизов XTLS (версия в libxray.version)
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Нужны JDK 17+ и Android SDK (платформа 37.1).

## Релизы и обновление Xray

- `.github/workflows/build.yml` собирает APK на каждый push; тег `v*` публикует релиз.
- `.github/workflows/xray-update.yml` раз в день проверяет новые релизы libXray. Если вышла новая версия,
  он обновляет `libxray.version`, поднимает версию приложения в `version.properties`, ставит тег и
  публикует релиз. Приложение у пользователей увидит его через «Проверить обновления».

Чтобы релизы подписывались постоянным ключом (иначе обновление поверх установленной версии не встанет),
добавьте в Settings → Secrets and variables → Actions:

| Секрет | Что это |
| --- | --- |
| `YA_KEYSTORE_BASE64` | файл ключа `.jks` в Base64 |
| `YA_KEYSTORE_PASSWORD` | пароль хранилища |
| `YA_KEY_ALIAS` | имя ключа |
| `YA_KEY_PASSWORD` | пароль ключа |

## Сторонние компоненты

- libXray — MIT License, © XTLS.
- Xray-core — Mozilla Public License 2.0, © XTLS. Исходный код: https://github.com/XTLS/Xray-core
