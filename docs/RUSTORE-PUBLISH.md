# Публикация LanWash в RuStore

Сверено с официальной документацией RuStore 23 октября 2026 года. Ссылки на источники — у каждого шага. Интерфейс
RuStore Console может отличаться от описания: ориентируйтесь на названия разделов, а не на расположение кнопок.

## Что уже готово в репозитории

| Что | Где |
| --- | --- |
| Подпись release через `signingConfigs`, пароли только из env или файла вне репозитория | `app/build.gradle.kts` |
| R8 (минификация и обфускация) и `shrinkResources` | `app/build.gradle.kts`, `app/proguard-rules.pro` |
| Release только под ARM (`arm64-v8a`, `armeabi-v7a`): APK 65 МБ вместо 150 | `app/build.gradle.kts` |
| Материалы карточки: тексты, иконка 512×512, 6 скриншотов | `docs/rustore/` |
| Автопубликация обновлений из GitHub Actions | `.github/workflows/`, ветка `ci/rustore-publish` |

## 1. Ключи подписи (сделано, нужно сохранить)

Keystore уже сгенерирован **вне репозитория**:

| Файл | Что это |
| --- | --- |
| `~/.lanwash-signing/lanwash-release.jks` | PKCS12, два ключа RSA-4096 |
| `~/.lanwash-signing/lanwash-release.properties` | путь и пароль (права `600`). Пароли никуда больше не записаны |
| `~/.lanwash-signing/upload_certificate.pem` | сертификат ключа `upload` для RuStore |

Ключи:
- `sign_v1` — ключ подписи приложения, срок 100 лет. Им подписан APK, его же RuStore использует для AAB.
  SHA-256: `46:93:2C:3A:92:7E:2C:0C:06:D1:39:FD:B6:F3:96:5A:B0:82:3A:A6:EB:8B:BC:26:2F:4C:98:F9:37:97:25:9F`.
- `upload` — ключ загрузки AAB, срок 100 лет.
  SHA-256: `BE:40:2E:31:95:33:C6:01:8F:7B:9A:52:5A:45:E4:6B:42:4C:9A:5F:EC:C2:39:D7:34:57:EE:53:FE:61:3B:B9`.

**Сохраните резервную копию** `.jks` и `.properties` в менеджер паролей или на зашифрованный носитель.
Если потерять `sign_v1`, выпустить обновление для установленного приложения будет нельзя: RuStore принимает обновления только с той же подписью.

Если нужно создать ключи заново на другой машине (только до первой публикации!):

```bash
keytool -genkeypair -keystore lanwash-release.jks -storetype PKCS12 -alias sign_v1 -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=LanWash, O=LanWash, C=RU"
keytool -genkeypair -keystore lanwash-release.jks -storetype PKCS12 -alias upload -keyalg RSA -keysize 4096 -validity 9125 -dname "CN=LanWash Upload, O=LanWash, C=RU"
keytool -exportcert -alias upload -keystore lanwash-release.jks -rfc -file upload_certificate.pem
```

Локальная подписанная сборка: в `local.properties` уже прописано
`release.signing.properties=/Users/<вы>/.lanwash-signing/lanwash-release.properties`.

В RuStore публикуются два приложения: «LanWash» (flavor `client`, `ru.lanwash.app`) и «LanWash Бизнес» (`business`, `ru.lanwash.business`).

```bash
./gradlew assembleClientRelease assembleBusinessRelease                          # APK, ключ sign_v1
LANWASH_KEY_ALIAS=upload ./gradlew bundleClientRelease bundleBusinessRelease     # AAB, ключ upload
```

Файлы: `app/build/outputs/apk/{client,business}/release/lanwash-{client,business}-release.apk`
и `app/build/outputs/bundle/{client,business}Release/app-{client,business}-release.aab`.
Проверено ещё на единой сборке prod, до разделения на client и business: APK подписан `CN=LanWash` (`apksigner verify`),
AAB проверен `jarsigner -verify`, release установлен на эмулятор: R8 ничего не сломал, карта MapKit с ключом грузит тайлы.

## 2. Аккаунт разработчика

Источники: [регистрация физлица](https://www.rustore.ru/help/en/developers/developer-account/registration-developer/registration-fl),
[регистрация юрлица и ИП](https://www.rustore.ru/help/en/developers/developer-account/registration-developer/registration),
[FAQ по регистрации](https://www.rustore.ru/developer/blog/faq-po-registracii-razrabotchikov-v-rustore).

Регистрация бесплатная.

1. Откройте [RuStore Console](https://www.rustore.ru/developer) → «В консоль» и войдите через **VK ID** (номер телефона, привязанный к VK ID).
2. «Создать аккаунт» → выберите тип:
   - **Физическое лицо** — заполнить форму, согласиться на обработку данных, загрузить фото разворота паспорта
     и пройти проверку лица камерой (можно продолжить на телефоне). Статус обновится сам.
   - **ИП или юрлицо** — нужна усиленная квалифицированная электронная подпись (УКЭП) с плагином КриптоПро. Без
     подписи компании — личная УКЭП с машиночитаемой доверенностью. Доступ откроется через 2–4 рабочих дня.
3. Для курсового проекта без монетизации достаточно аккаунта физлица.

## 3. Создать приложение и загрузить подпись для AAB

Источник: [загрузка AAB и подписи](https://www.rustore.ru/help/en/developers/publishing-and-verifying-apps/app-publication/new-version-app/upload-aab).

RuStore принимает APK и AAB. **Рекомендация — AAB:** 35 МБ вместо 65, устройство скачивает только свою архитектуру.

1. В Console: «Приложения» → «Создать приложение» → package name `ru.lanwash.app`.
2. Откройте предупреждение «Подпись не загружена» → в окне:
   - скачайте утилиту **PEPK** (шаг 1);
   - скопируйте команду со своим уникальным ключом шифрования (шаг 2).
3. Выполните её для ключа `sign_v1` (пароль — `storePassword` из `lanwash-release.properties`):
   ```bash
   java -jar pepk.jar --keystore ~/.lanwash-signing/lanwash-release.jks --alias sign_v1 \
     --output ~/.lanwash-signing/pepk_out.zip --encryptionkey=<ключ из окна Console> --include-cert
   ```
4. В том же окне загрузите `pepk_out.zip` (поле 3) и `~/.lanwash-signing/upload_certificate.pem` (поле 4).
5. Проверьте на странице «Подпись приложения», что данные загрузились.

Если решите публиковать APK, шаги 2–5 не нужны: APK уже подписан `sign_v1`. Но при переходе с APK на AAB сертификат
подписи должен совпадать с прошлой версией. Наш PEPK загружает именно `sign_v1`, так что переход будет без проблем.

Для `ru.lanwash.business` ключи те же, но `pepk_out.zip` от `ru.lanwash.app` не подходит: `encryptionkey` RuStore выдаёт
отдельно для каждого приложения. Для Business создайте `pepk_business_out.zip` командой из его Console. Общий файл
`upload_certificate.pem` загрузите и в карточку Business.

## 4. Карточка и первая версия (только вручную)

Источники: [требования к публикации](https://www.rustore.ru/help/en/developers/publishing-and-verifying-apps/app-publication),
[обновление версии](https://www.rustore.ru/help/en/developers/publishing-and-verifying-apps/app-publication/new-version-app).

Первую версию через API загрузить нельзя: черновик по API создаётся только при наличии активной версии
([источник](https://www.rustore.ru/help/en/work-with-rustore-api/api-upload-publication-app/create-draft-version)).

1. Перед публикацией должен работать боевой сервер ([LanWash-Backend](https://github.com/LaN1T/LanWash-Backend)) с HTTPS-доменом:
   - его адрес — в секрете `LANWASH_API_URL` или в `lanwash.api.url`;
   - в базе — хотя бы одна опубликованная мойка;
   - для «LanWash Бизнес» — тестовый аккаунт кассира для модератора.

   Без этого client покажет «Мойки скоро появятся», в business некому войти, и модерация может счесть приложения нерабочими.
2. «Загрузить версию» → `app-client-release.aab` (или APK). Файл до 5 ГБ; загруженные файлы хранятся 14 дней.
   Для «LanWash Бизнес» — отдельное приложение `ru.lanwash.business` в Console, `app-business-release.aab`.
   Подпись для AAB загружается в каждое приложение отдельно (тот же ключ, шаг 3).
3. Заполните карточку по [docs/rustore/LISTING.md](rustore/LISTING.md), для бизнес-приложения — по [LISTING-BUSINESS.md](rustore/LISTING-BUSINESS.md):
   - название, описания, категория, возраст, контакты;
   - иконка `docs/rustore/icon-512.png` (бизнес — `icon-512-business.png`; 512×512, PNG, без прозрачных краёв);
   - скриншоты `docs/rustore/screenshots/*.png` — минимум 3, до 3 МБ.
4. Укажите ссылку на политику конфиденциальности (страница `privacy.html` на лендинге) и e-mail поддержки.
5. «Отправить на модерацию». Статус версии виден в Console. После одобрения — публикация: сразу, вручную или по дате.

## 5. Автопубликация следующих версий из CI

Источники: [авторизация API](https://www.rustore.ru/help/en/work-with-rustore-api/api-authorization-process),
[токен](https://www.rustore.ru/help/en/work-with-rustore-api/api-authorization-token),
[черновик](https://www.rustore.ru/help/en/work-with-rustore-api/api-upload-publication-app/create-draft-version),
[загрузка AAB](https://www.rustore.ru/help/en/work-with-rustore-api/api-upload-publication-app/apk-file-upload/file-upload-aab),
[отправка на модерацию](https://www.rustore.ru/help/en/work-with-rustore-api/api-upload-publication-app/send-draft-app-for-moderation).

1. Ключ API: Console → «Компания» (у физлица — «Разработчик») → «API RuStore» → «Создать ключ».
   Создать его может владелец или администратор. В таблице появятся имя и **ID ключа** (`keyId`); сохраните **приватный ключ**.
2. Заведите секреты GitHub — список в README, раздел «CI/CD».
3. Дальше каждый push в `main`:
   - получает токен `POST /public/auth` (подпись `SHA512withRSA` от `keyId + timestamp`, токен живёт 900 с);
   - создаёт черновик (старый черновик RuStore удаляет сам) и загружает AAB;
   - отправляет черновик на модерацию.

   Шаг пропускается с предупреждением, если секретов RuStore нет. Сама модерация всегда за RuStore: «одобрить автоматически» нельзя.

## 6. Верификация разработчика Android (Google)

Источник: [блог RuStore, 12.10.2026](https://www.rustore.ru/developer/blog/google-menyaet-pravila-ustanovki-android-prilozhenij-chto-eto-znachit-dlya-razrabotchikov-rustore).

Google вводит обязательную верификацию разработчиков для установки на сертифицированные Android-устройства. Это
требование ОС, оно касается всех магазинов. С 30 сентября 2026 года оно действует в Бразилии, Индонезии, Сингапуре
и Таиланде, в 2027 году его обещают распространить на другие регионы. Что сделать заранее:

1. Пройдите верификацию в [Android Developer Console](https://android.google.com/developerconsole).
   Limited Distribution — бесплатно, до 20 устройств; Full Distribution — платно, около $25.
2. Зарегистрируйте package name `ru.lanwash.app` и сертификат ключа `sign_v1` (SHA-256 выше).

## 7. Прочее

- Ограничьте ключ MapKit в [кабинете разработчика Яндекса](https://developer.tech.yandex.ru/) по `ru.lanwash.app`
  и `ru.lanwash.business` (см. `docs/SECURITY-AUDIT.md`).
- `versionCode` для каждой загрузки должен расти. В CI он равен номеру запуска workflow плюс смещение;
  локально — значение из `app/build.gradle.kts`.
