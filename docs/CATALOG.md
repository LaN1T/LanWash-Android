# Каталог моек prod-сборки

Prod-сборка не содержит демо-данных. Мойки, услуги и правила лояльности она берёт из файла
`app/src/prod/assets/washes.json`, который вшит в APK/AAB. Чтобы изменить каталог, отредактируйте файл
и выпустите новую версию.

## Как применяется

- Отзывы (`reviews`) только читаются: в базе не хранятся, при каждом запуске берутся из каталога заново.
- При первом запуске каталог становится начальной базой. Пользователей, записей и бонусов в ней нет.
- При каждом следующем запуске (в том числе после обновления) мойки, услуги и правила с теми же `id`
  заменяются версией из каталога, новые добавляются. Аккаунты, записи, бонусы, гараж и заявки бизнеса
  не трогаются (`WashCatalog.applyTo`, `app/src/prod/java/ru/lanwash/demo/data/CatalogSeedData.kt`).
- Если у владельца нет правил лояльности, создаются правила по умолчанию из `LoyaltyRules`
  (`app/src/main/java/ru/lanwash/demo/domain/Models.kt`): кешбэк 10%, оплата бонусами до 30%, срок 90 дней.
- Неизвестные поля игнорируются. Обязательные поля мойки и услуги перечислены ниже.

## Формат

```json
{
  "washes": [
    {
      "id": "tverskaya-1",
      "ownerId": "owner-clean-city",
      "name": "Чистый город · Тверская",
      "address": "Москва, ул. Тверская, 1",
      "latitude": 55.7575,
      "longitude": 37.6130,
      "posts": 4,
      "freePosts": 4,
      "rating": 0.0,
      "reviewCount": 0,
      "distanceKm": 0.0,
      "hours": "08:00–22:00",
      "description": "Можно не указывать"
    }
  ],
  "services": [
    { "id": "tverskaya-1-basic", "washId": "tverskaya-1", "name": "Базовая мойка",
      "description": "Кузов и коврики", "price": 800, "durationMinutes": 40 },
    { "id": "tverskaya-1-tires", "washId": "tverskaya-1", "name": "Чернение шин",
      "description": "", "price": 300, "durationMinutes": 10, "extra": true }
  ],
  "rules": [
    { "ownerId": "owner-clean-city", "cashbackPercent": 10, "maxSpendPercent": 30, "validityDays": 90 }
  ],
  "reviews": [
    { "id": "tverskaya-1-r1", "washId": "tverskaya-1", "author": "Имя гостя", "rating": 5,
      "createdAt": 1790000000000, "text": "Текст отзыва" }
  ]
}
```

Это пример формата, а не настоящие мойки. Проверка файла: `./gradlew testProdDebugUnitTest`
(`WashCatalogTest.bundledCatalogIsValidAndHasNoAccounts`).

| Поле | Где в коде | Примечание |
| --- | --- | --- |
| `hours` | `Wash.hours` | `ЧЧ:ММ–ЧЧ:ММ` или «Круглосуточно» (`isValidWashHours`) |
| `posts`, `freePosts` | `Wash` | свободные посты пересчитываются по записям |
| `extra` | `Service.extra` | `true` — дополнительная услуга к основной |
| `published` | `Wash.published` | по умолчанию `true`; `false` скрывает мойку с карты |
| `reviews[].rating` | `Review.rating` | целое 1–5; общий рейтинг и число оценок мойки берутся из `rating` и `reviewCount` мойки |
| `reviews[].createdAt` | `Review.createdAt` | миллисекунды Unix; отзывы к мойкам не из каталога отбрасываются |
