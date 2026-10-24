#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# Три приложения: demo (защита курсовой), client («LanWash»), business («LanWash Бизнес»).
./gradlew assembleDemoDebug assembleClientDebug assembleBusinessDebug \
  testDemoDebugUnitTest testClientDebugUnitTest testBusinessDebugUnitTest \
  lintDemoDebug lintClientDebug lintBusinessDebug
# В клиентском приложении нет камеры: сканер QR есть только у кассира в demo и business.
manifest=$(find app/build/intermediates/merged_manifests/clientDebug -name AndroidManifest.xml | head -1)
[[ -f "$manifest" ]] || { echo "Не найден итоговый манифест clientDebug" >&2; exit 1; }
if grep -q 'android.permission.CAMERA' "$manifest"; then
  echo "В $manifest есть разрешение CAMERA — в клиентском приложении его быть не должно" >&2
  exit 1
fi
