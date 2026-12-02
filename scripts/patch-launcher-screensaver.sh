#!/bin/sh
# Faz o launcher (com.htc.htclauncherhighenglishd08) parar de reescrever o protetor de tela a cada boot.
# Em HTCLauncherHighEnglishApplication.onCreate, se screensaver_components não começar com o prefixo
# "com.htc.htclauncherhighenglishd08", o launcher regrava screen_off_timeout, screensaver_components e
# screensaver_default_component. O patch troca esse prefixo por "" (startsWith("") é sempre verdadeiro):
# um valor definido por outro app deixa de ser sobrescrito (valor nulo ainda é preenchido).
#
# Uso: scripts/patch-launcher-screensaver.sh <launcher-instalado.apk> <saida.apk>
# Requer tools/ (apktool, build-tools r34, chaves). O APK de entrada é o que está instalado no
# aparelho (adb pull de `pm path`); a saída é assinada com a mesma chave do original, então
# `adb install -r` mantém os dados. Reverter: reinstalar o APK de entrada com `adb install -r`.
set -e
[ $# -eq 2 ] || { echo "uso: $0 <launcher-instalado.apk> <saida.apk>" >&2; exit 1; }
IN=$(readlink -f "$1"); OUT=$(readlink -f -m "$2")
ROOT=$(cd "$(dirname "$0")/.." && pwd)
BT=$ROOT/tools/apk/android-14
W=$(mktemp -d)
java -jar "$ROOT/tools/apk/apktool-cli-3.0.3.jar" d -f -r "$IN" -o "$W/src" >/dev/null
F=$(grep -rl 'screensaver_components' "$W/src"/smali* | head -1)
[ -n "$F" ] || { echo "smali não encontrado" >&2; exit 1; }
# a constante é a que alimenta o startsWith logo após a leitura de screensaver_components
N=$(grep -n 'const-string v2, "com.htc.htclauncherhighenglishd08"$' "$F" | head -1 | cut -d: -f1)
[ -n "$N" ] || { echo "padrão não encontrado (versão diferente do launcher?)" >&2; exit 1; }
sed -i "${N}s|\"com.htc.htclauncherhighenglishd08\"|\"\"|" "$F"
java -jar "$ROOT/tools/apk/apktool-cli-3.0.3.jar" b "$W/src" -o "$W/u.apk" >/dev/null
"$BT/zipalign" -f -p 4 "$W/u.apk" "$W/a.apk"
rm -f "$OUT"
"$BT/apksigner" sign --key "$ROOT/tools/apk/keys/platform.pk8" --cert "$ROOT/tools/apk/keys/platform.x509.pem" --out "$OUT" "$W/a.apk" 2>&1 | grep -v -i warn || true
rm -rf "$W"
ls -l "$OUT"
