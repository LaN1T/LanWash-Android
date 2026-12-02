#!/usr/bin/env bash
set -euo pipefail

artifacts=(
  "android-all-instrumented/15-robolectric-12650502-i7/android-all-instrumented-15-robolectric-12650502-i7.jar"
  "android-all-instrumented/9-robolectric-4913185-2-i7/android-all-instrumented-9-robolectric-4913185-2-i7.jar"
)

for artifact in "${artifacts[@]}"; do
  target="$HOME/.m2/repository/org/robolectric/$artifact"
  if [[ -s "$target" ]]; then
    continue
  fi
  mkdir -p "$(dirname "$target")"
  curl --fail --location --retry 5 --retry-all-errors --connect-timeout 20 \
    --output "$target.download" "https://repo.maven.apache.org/maven2/org/robolectric/$artifact"
  mv "$target.download" "$target"
done
