#!/bin/bash
# اختبارات منطق نقية (حدود/أمان/ترجمة) — تحتاج JDK فقط، دون Android SDK
set -euo pipefail
cd "$(dirname "$0")"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
javac -encoding UTF-8 -d "$OUT" \
  src/com/lawh/board/Limits.java \
  src/com/lawh/board/Strings.java \
  src/com/lawh/board/Labs.java \
  tests/LimitsTest.java \
  tests/StringsTest.java \
  tests/LabsTest.java
java -cp "$OUT" com.lawh.board.LimitsTest
java -cp "$OUT" com.lawh.board.StringsTest
java -cp "$OUT" com.lawh.board.LabsTest
echo "ALL TESTS PASSED"
