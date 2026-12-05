#!/bin/sh
# Compila, alinha e assina keystone.apk com a chave de plataforma (uid de sistema). Usa tools/ (git-ignorada).
set -e
cd "$(dirname "$0")"
ROOT=$(cd ../.. && pwd)
BT=$ROOT/tools/apk/android-14
AJ=$ROOT/tools/sdk/android-11/android.jar
rm -rf build; mkdir -p build/classes build/dex
javac --release 8 -cp "$AJ" -d build/classes src/br/hy300/keystone/*.java 2>&1 | grep -v -i warn || true
"$BT/d8" --release --lib "$AJ" --output build/dex build/classes/br/hy300/keystone/*.class
"$BT/aapt2" link -o build/base.apk -I "$AJ" --manifest AndroidManifest.xml --min-sdk-version 30 --target-sdk-version 30
(cd build && cp dex/classes.dex . && zip -q base.apk classes.dex)
"$BT/zipalign" -f -p 4 build/base.apk build/aligned.apk
rm -f keystone.apk
"$BT/apksigner" sign --key "$ROOT/tools/apk/keys/platform.pk8" --cert "$ROOT/tools/apk/keys/platform.x509.pem" --out keystone.apk build/aligned.apk 2>&1 | grep -v -i warn || true
ls -l keystone.apk
