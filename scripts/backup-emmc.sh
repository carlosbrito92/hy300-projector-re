#!/usr/bin/env bash
# Backup SOMENTE LEITURA do eMMC do HY300 via ADB (usuário shell lê /dev/block/mmcblk0; sem root).
# Uso: scripts/backup-emmc.sh <ip:porta> <pasta-destino>
# Lê o GPT, despeja a área antes da 1ª partição (boot0/pacote de boot) e cada partição, EXCETO
# userdata/UDISK e media_data (dados pessoais, não fazem parte do firmware). Confere SHA-256 no aparelho e no PC.
set -euo pipefail
DEV="${1:?uso: $0 <ip:porta> <pasta>}"; OUT="${2:?uso: $0 <ip:porta> <pasta>}"
SKIP_RE='^(UDISK|userdata|media_data)$'
A=(adb -s "$DEV"); mkdir -p "$OUT"; cd "$OUT"

[[ -s gpt-head.bin ]] || "${A[@]}" exec-out 'dd if=/dev/block/mmcblk0 bs=512 count=64 2>/dev/null' > gpt-head.bin
python3 - <<'EOF' > parts.tsv
import struct
d=open('gpt-head.bin','rb').read()
assert d[512:520]==b'EFI PART'
_,_,_,_,_,_,_,first,_,_,ple,n,sz,_=struct.unpack('<8sIIIIQQQQ16sQIII',d[512:604])
print(f"head\t0\t{first}")
for i in range(n):
    e=d[ple*512+i*sz:ple*512+(i+1)*sz]
    if e[:16]==b'\0'*16: continue
    s,l=struct.unpack('<QQ',e[32:48]); print(f"{e[56:128].decode('utf-16le').rstrip(chr(0))}\t{s}\t{l-s+1}")
EOF

touch SHA256SUMS
CH=131072   # setores por bloco (64 MiB); cada bloco tem timeout e repetição (o adb exec-out às vezes trava)
pull() { # pull <start> <count> <arquivo>
  local start=$1 count=$2 f=$3 done_s=0 n try
  : > "$f"
  while (( done_s < count )); do
    n=$(( count - done_s )); (( n > CH )) && n=$CH
    for try in 1 2 3; do
      if timeout 180 "${A[@]}" exec-out "dd if=/dev/block/mmcblk0 bs=512 skip=$(( start + done_s )) count=$n 2>/dev/null" </dev/null > "$f.part" \
         && [[ $(stat -c %s "$f.part") -eq $(( n * 512 )) ]]; then cat "$f.part" >> "$f"; break; fi
      echo "  bloco falhou (tentativa $try), repetindo" >&2; [[ $try == 3 ]] && return 1
    done
    done_s=$(( done_s + n ))
  done
  rm -f "$f.part"
}
while IFS=$'\t' read -r name start count; do
  if [[ "$name" =~ $SKIP_RE ]]; then echo "pulando $name"; continue; fi
  if grep -q "  $name.img$" SHA256SUMS; then echo "== $name já conferido, pulando"; continue; fi
  echo "== $name (setor $start, $count setores)"
  dev_sum=$("${A[@]}" shell "dd if=/dev/block/mmcblk0 bs=512 skip=$start count=$count 2>/dev/null | sha256sum" </dev/null | awk '{print $1}')
  pull "$start" "$count" "$name.img"
  pc_sum=$(sha256sum "$name.img" | awk '{print $1}')
  [[ "$dev_sum" == "$pc_sum" ]] || { echo "HASH DIFERENTE em $name" >&2; exit 1; }
  echo "$pc_sum  $name.img" >> SHA256SUMS
done < parts.tsv
echo "ok: $(wc -l < SHA256SUMS) imagens, hashes conferidos aparelho x PC"
