#!/usr/bin/env bash
set -euo pipefail

SDK=/opt/android-sdk
BT="$SDK/build-tools/35.0.0"
PLATFORM="$SDK/platforms/android-35/android.jar"

PROJ=/home/antigravity/MedicamentosApp
APP="$PROJ/app/src/main"
BUILD="$PROJ/build_cli"

rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/obj" "$BUILD/dex" "$BUILD/res_compiled"

# 1. Compile resources with aapt2
"$BT/aapt2" compile --dir "$APP/res" -o "$BUILD/res.zip"

# 2. Link resources + manifest + assets + generate R.java
"$BT/aapt2" link \
  -o "$BUILD/app-unaligned.apk" \
  -I "$PLATFORM" \
  --manifest "$APP/AndroidManifest.xml" \
  -A "$APP/assets" \
  --java "$BUILD/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 35 \
  --version-code 1 \
  --version-name "1.0" \
  "$BUILD/res.zip"

# 3. Compile Java sources + generated R.java
javac --release 17 -cp "$PLATFORM" -d "$BUILD/obj" \
  "$BUILD/gen/com/medicamentos/app/R.java" \
  "$APP/java/com/medicamentos/app/"*.java \
  "$PROJ/app/src/local/java/com/medicamentos/app/"*.java

# 4. Convert .class to classes.dex with d8
"$BT/d8" --lib "$PLATFORM" --min-api 26 --output "$BUILD/dex" \
  $(find "$BUILD/obj" -name "*.class")

# 5. Add classes.dex into APK
(cd "$BUILD/dex" && zip -q "$BUILD/app-unaligned.apk" classes.dex)

# 6. Align APK
"$BT/zipalign" -f 4 "$BUILD/app-unaligned.apk" "$BUILD/app-aligned.apk"

# 7. Generate keystore if needed and sign APK
KEYSTORE="$PROJ/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass android \
    -alias androiddebugkey \
    -keypass android \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=MedicamentosApp,O=Android,C=AR" >/dev/null 2>&1
fi

"$BT/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --ks-key-alias androiddebugkey \
  --key-pass pass:android \
  --out "$PROJ/Medicamentos.apk" \
  "$BUILD/app-aligned.apk"

"$BT/apksigner" verify --verbose "$PROJ/Medicamentos.apk"
ls -lh "$PROJ/Medicamentos.apk"
