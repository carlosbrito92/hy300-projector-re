#!/usr/bin/env bash
# Observação SOMENTE LEITURA do HY300 enquanto você mexe em keystone/foco/projeção.
# - mostra mudanças de propriedades (getprop) e de atributos sysfs lidos, com horário
# - mostra linhas de logcat relacionadas e guarda o logcat completo em arquivo
# Uso: scripts/observar.sh <ip:porta>      (parar com Ctrl-C)
# Modo guiado: antes de cada ação, digite um rótulo e Enter; vira [MARCA] no log e em marcas.txt.
# Não escreve nada no aparelho.
set -u

DEV="${1:-${HY300_ADB:-}}"
if [ -z "$DEV" ]; then
  echo "Uso: $0 <ip:porta>   (ou defina HY300_ADB=ip:porta)" >&2
  exit 2
fi
INTERVALO=0.5
OUT="$(cd "$(dirname "$0")/.." && pwd)/logs/observacao-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT"

# Atributos sysfs lidos (só cat). Ver DOCUMENTACAO-PROJETOR.md.
SYSFS="
/sys/devices/platform/soc@2900000/2502400.twi/i2c-1/1-0018/input/input4/stk83xx/cur_angle
/sys/devices/platform/soc@2900000/2502400.twi/i2c-1/1-0018/input/input4/stk83xx/cur_panelvalue
/sys/devices/platform/motor_ctr/motor_ctrl
/sys/devices/platform/motor_ctr/motor_limit
"
# Ruído que muda sozinho e atrapalha a leitura
RUIDO='^\[(init\.svc\.|ro\.boottime\.|sys\.uptime|dhcp\.|net\.|debug\.|vendor\.debug\.|sys\.sysctl|sys\.lmk|persist\.sys\.timezone)'
# Trechos que o PhoneWindowManager realmente loga (ver decompilado/services)
FILTRO_LOG='keystone|efect_tp_correct|TP:|TP t:|duy:|zy add|projective_mode|mirror=|onReceive currentvalue|if currentvalue|vafocus|anti_shake|tpryauto|panelvalue|hotack|cjs[0-9]+|SWAY|ANGLE'

adb connect "$DEV" >/dev/null 2>&1
if ! adb -s "$DEV" get-state >/dev/null 2>&1; then
  echo "Aparelho $DEV não responde ao adb." >&2
  exit 1
fi
A=(adb -s "$DEV")

snapshot() {
  "${A[@]}" shell "getprop; echo '---SYSFS---'; for f in $(echo $SYSFS); do echo \"[\$f]: \$(cat \$f 2>&1 | head -1)\"; done" 2>/dev/null \
    | tr -d '\r' | grep -vE "$RUIDO" | sort
}

ts() { date +%H:%M:%S.%N | cut -c1-12; }

"${A[@]}" logcat -c 2>/dev/null
"${A[@]}" logcat -v time > "$OUT/logcat-completo.txt" 2>&1 &
LOG_PID=$!
( "${A[@]}" logcat -v time 2>/dev/null | grep --line-buffered -iE "$FILTRO_LOG" | tee "$OUT/logcat-filtrado.txt" | sed -u 's/^/[LOG] /' ) &
FILT_PID=$!

cleanup() {
  trap - INT TERM
  rm -f "$OUT/.cur" "$OUT/.prev"
  echo; echo "Arquivos em: $OUT"
  # mata o grupo inteiro (logcat | grep | tee | sed), senão sobram processos órfãos
  kill 0
}
trap cleanup INT TERM

snapshot > "$OUT/.prev"
cp "$OUT/.prev" "$OUT/baseline-props.txt"
echo "Observando $DEV (Ctrl-C para parar). Mexa em keystone/foco/projeção agora."
echo "Saída em: $OUT"

while true; do
  if [ -t 0 ]; then
    # modo guiado: digite um rótulo + Enter (ex.: "keystone vertical +") para marcar o momento
    if read -r -t "$INTERVALO" nota && [ -n "$nota" ]; then
      echo "$(ts) [MARCA] $nota" | tee -a "$OUT/marcas.txt"
    fi
  else
    sleep "$INTERVALO"
  fi
  snapshot > "$OUT/.cur" || continue
  [ -s "$OUT/.cur" ] || continue
  diff "$OUT/.prev" "$OUT/.cur" | grep -E '^[<>]' | while IFS= read -r l; do
    echo "$(ts) [PROP] $l" | tee -a "$OUT/mudancas-props.txt"
  done
  mv "$OUT/.cur" "$OUT/.prev"
done
