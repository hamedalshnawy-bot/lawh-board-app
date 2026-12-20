#!/bin/bash
# بناء «لوح» دون Gradle: aapt2 ← javac ← d8 ← zipalign ← apksigner (+ AAB اختياري بـbundletool)
# متغيرات البيئة:
#   LAWH_SDK        مجلد Android SDK (الافتراضي: $ANDROID_HOME أو /tmp/sdk)
#   LAWH_BT         إصدار build-tools (الافتراضي 36.0.0)
#   LAWH_TARGET     targetSdk (الافتراضي 36 — حد Google Play الحالي)
#   LAWH_OUT        مجلد الناتج (الافتراضي ./out)
#   LAWH_KEYSTORE   مسار مفتاح التوقيع (إلزامي؛ لا يُولَّد صامتًا أبدًا)
#   LAWH_KS_PASS / LAWH_KEY_PASS  كلمات مرور المفتاح
#   LAWH_ALLOW_DEBUG_KEY=1  يسمح بتوليد مفتاح تجريبي إن غاب (لـCI والتجربة فقط، لا للنشر)
#   BUNDLETOOL_JAR  مسار bundletool.jar لبناء AAB أيضًا
set -euo pipefail
cd "$(dirname "$0")"

VC=45
VN=4.5
# رقم الإصدار مصدره المانيفست — نتحقق من التطابق بدل تكراره بصمت
grep -q "android:versionCode=\"$VC\"" AndroidManifest.xml || { echo "versionCode mismatch in manifest"; exit 1; }
grep -q "android:versionName=\"$VN\"" AndroidManifest.xml || { echo "versionName mismatch in manifest"; exit 1; }

SDK="${LAWH_SDK:-${ANDROID_HOME:-/tmp/sdk}}"
BT="$SDK/build-tools/${LAWH_BT:-36.0.0}"
TARGET="${LAWH_TARGET:-36}"
AJ="$SDK/platforms/android-$TARGET/android.jar"
OUT="${LAWH_OUT:-$PWD/out}"
if [ -n "${LAWH_JDK:-}" ]; then export JAVA_HOME="$LAWH_JDK"; elif [ -d /tmp/jdk ]; then export JAVA_HOME=/tmp/jdk; fi
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi

[ -f "$AJ" ] || { echo "android.jar not found: $AJ (install platforms;android-$TARGET)"; exit 1; }
[ -x "$BT/aapt2" ] || { echo "aapt2 not found in $BT"; exit 1; }
command -v javac >/dev/null || { echo "javac not found (install JDK 17)"; exit 1; }

mkdir -p "$OUT"
BUILD_DIR="$PWD/build"
rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/dex"

echo "== aapt2 compile"
"$BT/aapt2" compile --dir res -o "$BUILD_DIR/res.zip"
echo "== aapt2 link (targetSdk $TARGET)"
"$BT/aapt2" link -o "$BUILD_DIR/base.apk" -I "$AJ" --manifest AndroidManifest.xml \
  --java "$BUILD_DIR/gen" -A assets \
  --min-sdk-version 21 --target-sdk-version "$TARGET" \
  --version-code "$VC" --version-name "$VN" "$BUILD_DIR/res.zip"
echo "== javac"
# بلا -nowarn: تحذيرات APIs المهجورة تظهر ولا تُخفى
find src -name '*.java' > "$BUILD_DIR/sources.txt"
echo "$BUILD_DIR/gen/com/lawh/board/R.java" >> "$BUILD_DIR/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" \
  -d "$BUILD_DIR/classes" @"$BUILD_DIR/sources.txt"
echo "== d8"
find "$BUILD_DIR/classes" -name '*.class' > "$BUILD_DIR/classes.txt"
"$BT/d8" --lib "$AJ" --min-api 21 --output "$BUILD_DIR/dex" @"$BUILD_DIR/classes.txt"
echo "== package APK"
python3 - "$BUILD_DIR" <<'PY'
import zipfile, shutil, os, sys
b = sys.argv[1]
shutil.copy(os.path.join(b, 'base.apk'), os.path.join(b, 'unsigned.apk'))
z = zipfile.ZipFile(os.path.join(b, 'unsigned.apk'), 'a', zipfile.ZIP_DEFLATED)
z.write(os.path.join(b, 'dex/classes.dex'), 'classes.dex')
z.close()
print('dex added', os.path.getsize(os.path.join(b, 'unsigned.apk')))
PY
echo "== zipalign"
"$BT/zipalign" -f -p 4 "$BUILD_DIR/unsigned.apk" "$BUILD_DIR/aligned.apk"

echo "== sign"
KS="${LAWH_KEYSTORE:?حط مسار ملف المفتاح في LAWH_KEYSTORE}"
if [ ! -f "$KS" ]; then
  if [ "${LAWH_ALLOW_DEBUG_KEY:-0}" = "1" ]; then
    echo "WARNING: generating a DEBUG keystore (CI/testing only — cannot update production installs)"
    keytool -genkeypair -keystore "$KS" -alias lawh -keyalg RSA -keysize 2048 -validity 10000 \
      -storepass "$LAWH_KS_PASS" -keypass "$LAWH_KEY_PASS" \
      -dname "CN=Lawh Board, O=Lawh, L=Cairo, C=EG"
  else
    echo "Keystore not found: $KS"
    echo "Refusing to silently generate a new key (it would break updates). Set LAWH_ALLOW_DEBUG_KEY=1 for CI only."
    exit 1
  fi
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass env:LAWH_KS_PASS --key-pass env:LAWH_KEY_PASS \
  --out "$OUT/lawh-android-$VN.apk" "$BUILD_DIR/aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT/lawh-android-$VN.apk" | head -4
ls -la "$OUT/lawh-android-$VN.apk"

# ---------- AAB لـGoogle Play (اختياري) ----------
if [ -n "${BUNDLETOOL_JAR:-}" ] && [ -f "$BUNDLETOOL_JAR" ]; then
  echo "== AAB via bundletool"
  "$BT/aapt2" link --proto-format -o "$BUILD_DIR/module.apk" -I "$AJ" \
    --manifest AndroidManifest.xml -A assets \
    --min-sdk-version 21 --target-sdk-version "$TARGET" \
    --version-code "$VC" --version-name "$VN" "$BUILD_DIR/res.zip"
  python3 - "$BUILD_DIR" <<'PY'
import zipfile, os, sys, shutil
b = sys.argv[1]
mod = os.path.join(b, 'module')
if os.path.exists(mod):
    shutil.rmtree(mod)
os.makedirs(os.path.join(mod, 'manifest'))
os.makedirs(os.path.join(mod, 'dex'))
shutil.copy(os.path.join(b, 'dex/classes.dex'), os.path.join(mod, 'dex/classes.dex'))
src = zipfile.ZipFile(os.path.join(b, 'module.apk'))
for name in src.namelist():
    if name == 'AndroidManifest.xml':
        dst = os.path.join(mod, 'manifest/AndroidManifest.xml')
    elif name == 'resources.pb' or name.startswith('res/') or name.startswith('assets/'):
        dst = os.path.join(mod, name)
    else:
        continue
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    with open(dst, 'wb') as f:
        f.write(src.read(name))
with zipfile.ZipFile(os.path.join(b, 'base.zip'), 'w', zipfile.ZIP_DEFLATED) as z:
    for root, dirs, files in os.walk(mod):
        for fn in files:
            full = os.path.join(root, fn)
            z.write(full, os.path.relpath(full, mod))
print('module zip ready')
PY
  java -jar "$BUNDLETOOL_JAR" build-bundle \
    --modules="$BUILD_DIR/base.zip" \
    --output="$BUILD_DIR/unsigned.aab"
  jarsigner -keystore "$KS" -storepass "$LAWH_KS_PASS" -keypass "$LAWH_KEY_PASS" \
    -signedjar "$OUT/lawh-android-$VN.aab" "$BUILD_DIR/unsigned.aab" lawh
  ls -la "$OUT/lawh-android-$VN.aab"
else
  echo "== AAB skipped (set BUNDLETOOL_JAR to build .aab for Google Play)"
fi
echo "DONE"
