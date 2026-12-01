#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
node tests/cast-test.js
stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
javac -encoding UTF-8 -d "$stage" app/src/main/java/io/github/th2006464/henaniptv/{Dlna,LiveChannels}.java tests/{DlnaTest,LiveChannelsTest}.java
java -ea -cp "$stage" io.github.th2006464.henaniptv.DlnaTest
java -ea -cp "$stage" io.github.th2006464.henaniptv.LiveChannelsTest
echo 'Current-media, AVTransport and live-source tests passed.'
