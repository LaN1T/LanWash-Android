#!/usr/bin/env bash
# Публикация новой версии в RuStore через Public API: токен → черновик → AAB → модерация.
# Документация: https://www.rustore.ru/help/en/work-with-rustore-api
#
# Использование: RUSTORE_KEY_ID=... RUSTORE_PRIVATE_KEY=... RUSTORE_PACKAGE=ru.lanwash.app ./scripts/rustore-publish.sh app.aab
#   RUSTORE_PRIVATE_KEY — приватный ключ из RuStore Console (base64 PKCS#8 или PEM).
#   RUSTORE_PUBLISH_TYPE — INSTANTLY (по умолчанию: сразу после модерации) | MANUAL | DELAYED.
#   WHATS_NEW — текст «Что нового» (до 5000 символов).
# Первую версию API не публикует: черновик создаётся только при наличии активной версии.
set -euo pipefail

AAB="${1:?Укажите путь к .aab}"
API="${RUSTORE_API:-https://public-api.rustore.ru}"  # переопределяется только для теста с заглушкой
PACKAGE="${RUSTORE_PACKAGE:-ru.lanwash.app}"
PUBLISH_TYPE="${RUSTORE_PUBLISH_TYPE:-INSTANTLY}"
WHATS_NEW="${WHATS_NEW:-Исправления и улучшения.}"
: "${RUSTORE_KEY_ID:?Нет RUSTORE_KEY_ID}" "${RUSTORE_PRIVATE_KEY:?Нет RUSTORE_PRIVATE_KEY}"
[[ -f "$AAB" ]] || { echo "Файл не найден: $AAB" >&2; exit 1; }

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# Ответ RuStore: {"code":"OK", "message":..., "body":...}. Всё, кроме OK, — ошибка с текстом message.
check() {
  local step="$1" response="$2"
  if [[ "$(jq -r '.code // empty' <<<"$response")" != "OK" ]]; then
    echo "RuStore: шаг «$step» не выполнен: $(jq -r '.message // .' <<<"$response")" >&2
    exit 1
  fi
}

# 1. Токен. Подпись — SHA512withRSA от keyId + timestamp (ISO 8601 со смещением, ±60 с от времени сервера).
if grep -q "BEGIN" <<<"$RUSTORE_PRIVATE_KEY"; then
  printf '%s\n' "$RUSTORE_PRIVATE_KEY" > "$work/key.pem"
else
  # В Console ключ выдаётся строкой base64 (PKCS#8 DER) — оборачиваем в PEM.
  printf -- '-----BEGIN PRIVATE KEY-----\n%s\n-----END PRIVATE KEY-----\n' "$(tr -d ' \n\r' <<<"$RUSTORE_PRIVATE_KEY" | fold -w 64)" > "$work/key.pem"
fi
timestamp="$(date +%Y-%m-%dT%H:%M:%S.000%:z)"
signature="$(printf '%s' "$RUSTORE_KEY_ID$timestamp" | openssl dgst -sha512 -sign "$work/key.pem" | base64 | tr -d '\n')"
auth="$(curl -sS -X POST "$API/public/auth" -H 'Content-Type: application/json' \
  -d "$(jq -n --arg keyId "$RUSTORE_KEY_ID" --arg timestamp "$timestamp" --arg signature "$signature" '{keyId: $keyId, timestamp: $timestamp, signature: $signature}')")"
check "получение токена" "$auth"
token="$(jq -r '.body.jwe' <<<"$auth")"
if [[ -n "${GITHUB_ACTIONS:-}" ]]; then echo "::add-mask::$token"; fi
echo "Токен получен (действует $(jq -r '.body.ttl' <<<"$auth") с)."

# 2. Черновик версии. Новый черновик через API автоматически удаляет прежний.
draft="$(curl -sS -X POST "$API/public/v1/application/$PACKAGE/version" \
  -H "Public-Token: $token" -H 'Content-Type: application/json' \
  -d "$(jq -n --arg whatsNew "${WHATS_NEW:0:5000}" --arg publishType "$PUBLISH_TYPE" '{whatsNew: $whatsNew, publishType: $publishType}')")"
check "создание черновика" "$draft"
# В документации versionId описан как content.versionId, а в примере — как body: поддерживаем оба.
version_id="$(jq -r '.body.versionId? // .body // .content.versionId // empty' <<<"$draft")"
[[ -n "$version_id" ]] || { echo "RuStore не вернул versionId: $draft" >&2; exit 1; }
echo "Черновик $version_id создан."

# 3. AAB (до 5 ГБ, версия выше активной). Перед первой загрузкой AAB в Console должна быть загружена подпись (PEPK).
upload="$(curl -sS -X POST "$API/public/v1/application/$PACKAGE/version/$version_id/aab" \
  -H "Public-Token: $token" -F "file=@$AAB")"
check "загрузка AAB" "$upload"
echo "AAB загружен: $(basename "$AAB")."

# 4. На модерацию. Дальше RuStore публикует сам (INSTANTLY) или ждёт ручной публикации (MANUAL).
commit="$(curl -sS -X POST "$API/public/v1/application/$PACKAGE/version/$version_id/commit" -H "Public-Token: $token")"
check "отправка на модерацию" "$commit"
echo "Версия $version_id отправлена на модерацию (тип публикации: $PUBLISH_TYPE)."
if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then echo "RuStore: версия $version_id отправлена на модерацию." >> "$GITHUB_STEP_SUMMARY"; fi
