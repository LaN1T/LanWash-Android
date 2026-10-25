# Аудит безопасности · OWASP MASVS L1

Дата: 23 октября 2026 года. Ветка `security/app-audit`, версия 1.2.0, обе сборки (demo и prod).
Ссылки на коммиты ведут в `mixelka75/LanWash-Android`.

Контекст: у приложения нет своего сервера. Аккаунты, записи, бонусы и фото хранятся в приватном хранилище
приложения на устройстве, в сеть ходит только SDK карты Яндекс MapKit. Поэтому часть пунктов MASVS
(серверная авторизация, токены API) неприменима — это отмечено в таблице.

## Итог

| # | Проверка | MASVS | Статус | Что сделано | Коммит |
| --- | --- | --- | --- | --- | --- |
| 1 | Секреты и ключи в коде и ресурсах | STORAGE-1, CODE | ✅ | Ключ MapKit читается из `local.properties` (в `.gitignore`) в `BuildConfig.MAPKIT_API_KEY`, в CI — из GitHub Secrets. Других ключей и токенов в коде нет | — |
| 2 | Утечки в истории git | STORAGE-1 | ✅ | Все 30 коммитов проверены на ключи MapKit, приватные ключи, keystore, `storePassword`/`keyPassword`, токены GitHub/Slack. `local.properties`, `*.jks`, `*.keystore` ни разу не коммитились. Отзывать ничего не нужно | — |
| 3 | Только HTTPS, без cleartext | NETWORK-1 | ✅ исправлено | `usesCleartextTraffic="false"`, `network_security_config.xml`: `cleartextTrafficPermitted="false"`, доверие только системным CA | [f2f8310](https://github.com/mixelka75/LanWash-Android/commit/f2f83102809f29bde5552e9b5964b9a378d711fa) |
| 4 | Проверка сертификатов | NETWORK-1 | ✅ | Своих `TrustManager`/`HostnameVerifier` и отключения проверки нет. TLS делает MapKit со стандартной проверкой | — |
| 5 | Certificate pinning | NETWORK-2 (L2) | ⏸ осознанно | Не включён, см. «Оставлено осознанно» | — |
| 6 | Сессия и токены | STORAGE-1 | ✅ исправлено | Сессия была `userId` открытым текстом в DataStore — её можно было подменить и войти под другим пользователем. Теперь это AES-256-GCM-шифротекст, ключ в Android Keystore; подделка отклоняется. Старый ключ `current_user` удаляется (после обновления нужно войти заново). Тесты: `SessionStorageTest` | [265dc76](https://github.com/mixelka75/LanWash-Android/commit/265dc76b34ef10c8b7845e91b20c8e85427f79f2) |
| 7 | Пароли | STORAGE-1, AUTH | ✅ | Пароли не хранятся: только PBKDF2-HMAC-SHA256, соль на пользователя, 60 000 итераций (`PasswordHasher.kt`) | — |
| 8 | Персональные данные в SharedPreferences, БД, логах | STORAGE-2 | ✅ с оговоркой | В DataStore/SharedPreferences — тема, избранное, id заявок, зашифрованная сессия. Room хранит имена, телефоны, госномера и историю, потому что это локальная «база» приложения: приватная папка приложения, без бэкапа (п. 10). Шифрование всей БД — см. «Оставлено осознанно» | — |
| 9 | Логи | STORAGE-2 | ✅ | В коде нет `Log.*`, `println`, `printStackTrace`. В release R8 дополнительно вырезает `Log.v/d/i` (ветка `feature/release-rustore`) | — |
| 10 | Бэкап | STORAGE-2 | ✅ исправлено | `allowBackup="false"` уже был, но на Android 12+ он не запрещает перенос между устройствами. Добавлены `dataExtractionRules` и `fullBackupContent`, которые исключают все домены | [dd11e39](https://github.com/mixelka75/LanWash-Android/commit/dd11e39e8dd18a9eb968bf37af777a3a742f14f2) |
| 11 | Буфер обмена | STORAGE-2 | ✅ исправлено | Временный пароль владельца копируется с `EXTRA_IS_SENSITIVE` — без превью в буфере и подсказках клавиатуры | [445fe10](https://github.com/mixelka75/LanWash-Android/commit/445fe1053ce1d4cd33bf4e43b8700292fb5a2eea) |
| 12 | Уведомления на экране блокировки | STORAGE-2 | ✅ исправлено | Напоминание `VISIBILITY_PRIVATE` с публичной версией без мойки и времени | [97e1c43](https://github.com/mixelka75/LanWash-Android/commit/97e1c4358493d11b0dc6b22db86420b3eef6977e) |
| 13 | Разрешения — только нужные | PLATFORM-1 | ✅ исправлено | Убрано `FOREGROUND_SERVICE` из WorkManager (foreground-задач нет). Остальные обоснованы ниже и в манифесте | [11449c7](https://github.com/mixelka75/LanWash-Android/commit/11449c766e956a394adbd483e369c87fefd45102) |
| 14 | Геолокация в контексте, отказ | PLATFORM-1 | ✅ исправлено | Раньше разрешение спрашивалось сразу при открытии карты. Теперь — только по «Моё местоположение» или фильтру «Рядом». При отказе карта на центре Москвы, расстояния считаются от неё | [638b7c7](https://github.com/mixelka75/LanWash-Android/commit/638b7c78cbff643b16b96a3c446189f54a1fb9e3) |
| 15 | WebView | PLATFORM-2 | ✅ неприменимо | WebView и `addJavascriptInterface` в коде нет | — |
| 16 | Экспортируемые компоненты, intent-filter, deep links | PLATFORM-1 | ✅ исправлено | `MainActivity` → `exported="false"`, проверено на эмуляторе: внешний `am start` отклоняется, запуск с иконки работает. Наружу открыты только три ярлыка-алиаса (нужны лаунчеру) и библиотечные компоненты под системными разрешениями (`BIND_JOB_SERVICE`, `DUMP`). Deep link нет. `FileProvider` не экспортируется, отдаёт только `cache/exports/` | [23cc848](https://github.com/mixelka75/LanWash-Android/commit/23cc84836d3b4ff8c2e0dc39aafb43cef81d23b3) |
| 17 | Уязвимые зависимости | CODE-3 | ✅ исправлено | OSV-Scanner по lock-файлу всех конфигураций Gradle. Runtime release-сборки: 180 пакетов, **0 уязвимостей**. Уязвимые `netty 4.1.93` и `protobuf 3.24.4` есть только во внутренних тест-инструментах AGP. `bcprov 1.78.1` (CVSS до 9.3) приходил в юнит-тесты через Robolectric — закреплён 1.85 | [22b041d](https://github.com/mixelka75/LanWash-Android/commit/22b041d00834d59bf6f64e5a005459b0ad8e7395) |
| 18 | Отладка в release | RESILIENCE | ✅ | `debuggable` не задан, release собирается без отладки; R8 и обфускация — в `feature/release-rustore` | — |
| 19 | Встроенные аккаунты с общим паролем | AUTH | ✅ | Есть только в demo (`app/src/demo`). В client и business встроенных аккаунтов нет: аккаунты и пароли (argon2id) живут на сервере, `RemoteLanWashRepository` (`app/src/remote`) | ветка `feature/build-variants` |
| 20 | Root/debug-детект | RESILIENCE (L2/R) | ⏸ осознанно | Не добавлен, см. ниже | — |

## Разрешения

| Разрешение | Откуда | Зачем |
| --- | --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | приложение | тайлы и состояние сети карты MapKit |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | приложение | «Моё местоположение» и «Рядом»; спрашивается только по нажатию |
| `CAMERA` (`uses-feature required="false"`) | demo и business (`app/src/{demo,business}/AndroidManifest.xml`) | сканер QR у кассира; устройства без камеры не отсекаются. В client разрешения нет, фото чека выбирается системным пикером |
| `POST_NOTIFICATIONS` | приложение | напоминание о визите за 2 часа |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | Yandex MapKit | позиционирование SDK по Wi-Fi; без ключа MapKit проверить отказ от них нельзя, поэтому оставлены |
| `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED` | WorkManager | доставка напоминаний и их восстановление после перезагрузки |

## Оставлено осознанно

- **Шифрование всей базы Room (SQLCipher).** Нужна новая нативная зависимость и миграция существующих баз. Данные лежат в приватной папке приложения, бэкап и перенос запрещены, пароли — только хэши, сессия зашифрована. Для L1 этого достаточно. Шифрование имеет смысл вместе с переездом на сервер.
- **Certificate pinning.** Своего сервера нет, единственный сетевой клиент — SDK MapKit со своим TLS. Пиннинг сертификатов Яндекса сломается при их плановой ротации и уронит карту у всех пользователей. Это требование L2; вернуться к нему, когда появится свой API.
- **Root/debug-детект.** Серверных секретов на устройстве нет. Детект даёт ложные срабатывания на кастомных прошивках и ухудшает UX, а цель ТЗ — не ломать UX.
- **Ключ MapKit внутри APK.** Клиентский ключ SDK неизбежно попадает в приложение. Защита — ограничение ключа в кабинете разработчика Яндекса по `applicationId` (`ru.lanwash.app`, `ru.lanwash.business`, `ru.lanwash.demo`) и подписи.
- **Ограничение попыток входа.** Вход проверяется локально, перебор замедляет PBKDF2. Блокировку по попыткам стоит делать на сервере.
- **PBKDF2 — 60 000 итераций.** OWASP сейчас советует 600 000 для PBKDF2-HMAC-SHA256. Но на эмуляторе в debug регистрация и первый запуск demo уже занимают несколько секунд. Повышать — вместе с переездом проверки пароля на сервер.

## Ручные действия

1. Ограничить ключ MapKit в [кабинете разработчика Яндекса](https://developer.tech.yandex.ru/) по `ru.lanwash.app`, `ru.lanwash.business` и `ru.lanwash.demo`. Ключ передавался в чате, а не через репозиторий.
2. Завести ключ в GitHub Secrets как `MAPKIT_API_KEY` (см. README, раздел CI).

## Как повторить проверку

```bash
# секреты в истории
git log --all -p | grep -nE "mapkit\.api\.key *= *[A-Za-z0-9-]{8,}|BEGIN (RSA |EC )?PRIVATE KEY|storePassword|keyPassword|ghp_"
# зависимости: lock-файл через init-скрипт и OSV-Scanner
echo 'allprojects { dependencyLocking { lockAllConfigurations() } }' > /tmp/lock.gradle
./gradlew --init-script /tmp/lock.gradle :app:dependencies --write-locks
osv-scanner scan --lockfile app/gradle.lockfile && rm app/gradle.lockfile
# экспортируемые компоненты
./gradlew :app:processClientReleaseManifest :app:processBusinessReleaseManifest
grep -n 'exported="true"' app/build/intermediates/merged_manifests/{client,business}Release/process*ReleaseManifest/AndroidManifest.xml
```
