#!/bin/sh
# Compila, alinha e assina chuva.apk (chave de depuração própria; sem privilégios de sistema).
# Usa as ferramentas em tools/ (git-ignorada): build-tools r34 e android.jar API 30.
set -e
cd "$(dirname "$0")"
ROOT=$(cd ../.. && pwd)
BT=$ROOT/tools/apk/android-14
AJ=$ROOT/tools/sdk/android-11/android.jar

# three.js 0.160.0 (MIT) não é versionado: baixa do npm e confere o SHA-1 do pacote.
if [ ! -f assets/three.module.min.js ]; then
  T=$(mktemp -d)
  (cd "$T" && npm pack three@0.160.0 --silent >/dev/null)
  echo "cd1e4dbd01aee0719280a9086d75545db52b7a8f  $T/three-0.160.0.tgz" | sha1sum -c -
  tar xzf "$T/three-0.160.0.tgz" -C "$T" package/build/three.module.min.js
  cp "$T/package/build/three.module.min.js" assets/three.module.min.js
  rm -rf "$T"
fi

# Chave de depuração (git-ignorada): criada na primeira execução.
[ -f debug.jks ] || keytool -genkeypair -keystore debug.jks -storepass android -keypass android \
  -alias dbg -dname "CN=hy300 chuva" -keyalg RSA -keysize 2048 -validity 3650

rm -rf build; mkdir -p build/classes build/dex
javac --release 8 -cp "$AJ" -d build/classes src/br/hy300/chuva/RainDream.java 2>&1 | grep -v -i warn || true
"$BT/d8" --release --lib "$AJ" --output build/dex build/classes/br/hy300/chuva/*.class
"$BT/aapt2" link -o build/base.apk -I "$AJ" --manifest AndroidManifest.xml -A assets --min-sdk-version 30 --target-sdk-version 30
(cd build && cp dex/classes.dex . && zip -q base.apk classes.dex)
"$BT/zipalign" -f -p 4 build/base.apk build/aligned.apk
rm -f chuva.apk
"$BT/apksigner" sign --ks debug.jks --ks-pass pass:android --key-pass pass:android --out chuva.apk build/aligned.apk 2>&1 | grep -v -i warn || true
ls -l chuva.apk
