# LanWash · Android

Нативные Android-приложения для поиска автомоек, онлайн-записи и программы лояльности.

## Два приложения

| Приложение | Для кого | Основное назначение |
| --- | --- | --- |
| **LanWash** | Клиенты | Карта и каталог моек, запись, бонусы, абонементы и история визитов |
| **LanWash Бизнес** | Владельцы, сотрудники и администратор | Расписание и недельный график команды, мойки и услуги, визиты, клиенты, события, отзывы, тариф «Сеть» и счета, заявки и QR-листовки |

Приложения используют общий сервер и работают на Android 8.0 или новее.

## Возможности

- поиск моек на карте и в списке;
- запись на удобное время;
- бонусы, кешбэк и абонементы;
- личный QR для подтверждения визита;
- уведомления о предстоящих записях;
- светлая и тёмная темы;
- отдельные возможности для клиентов и бизнеса.

## Готовые сборки

**[Скачать LanWash 1.5.3](https://github.com/LaN1T/LanWash-Android/releases/tag/v1.5.3)**

В релизе доступны APK для установки на телефон и AAB для RuStore.

## Архитектура

Проект использует разделение на `ui`, `domain` и `data`. UI работает с единым контрактом `LanWashRepository`, domain содержит модели и бизнес-правила без Android-зависимостей, data отвечает за API, Room, DataStore, сессию и медиа. Два приложения собираются из общего кода через product flavors.

Подробная схема, поток данных и правила слоёв: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

```text
app/src/
├── main/       # общие domain, data, UI и ресурсы
├── client/     # конфигурация LanWash
├── business/   # конфигурация LanWash Бизнес и QR-сканер
├── test/       # общие unit-тесты
└── testBusiness/
```

## Сборка и проверки

Требуются JDK 17+, Android SDK 35 и локальный `local.properties` с настройками SDK, MapKit и API.

```bash
./scripts/check.sh
./gradlew :app:assembleClientRelease :app:assembleBusinessRelease
./gradlew :app:bundleClientRelease :app:bundleBusinessRelease
```

`./scripts/check.sh` собирает обе редакции, запускает unit-тесты и Lint. Для release-сборки необходим HTTPS-адрес `LANWASH_API_URL` и настройки подписи. Локальные артефакты сохраняются в игнорируемый `artifacts/`, опубликованные сборки — в GitHub Releases.

## Документация

- [Архитектура](docs/ARCHITECTURE.md)
- [Состояние проекта](docs/HANDOFF.md)
- [Проверки](docs/VERIFICATION.md)
- [Публикация в RuStore](docs/RUSTORE-PUBLISH.md)
- [User stories, user flows и трассировка](docs/README.md)
- [Аудит безопасности](docs/SECURITY-AUDIT.md)

## Технологии

Kotlin · Jetpack Compose · Material 3 · Room · DataStore · WorkManager · Яндекс MapKit

## Связанные части проекта

- [Веб-приложение](https://app.lanwash.ru)
- [Официальный сайт](https://lanwash.ru)
- [Сервер LanWash](https://github.com/LaN1T/LanWash-Backend)
