#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
./gradlew assembleDemoDebug assembleProdDebug testDemoDebugUnitTest testProdDebugUnitTest lintDemoDebug lintProdDebug
