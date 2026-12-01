#!/usr/bin/env python3
"""Troca o azul das imagens do app de Configurações do HY300 por cinza neutro (variante "A").
Uso: scripts/recolor-settings-icons.py <pasta res/ decodificada pelo apktool>
- Considera "azul de placa" quando mais de 40% dos pixels opacos têm b > r+50 e b > g+10.
- Ícones brancos, sombras e as marcas dos 9-patch (pixels sem saturação) não mudam.
- Nomes com select/focus/_ser/_on usam o cinza de destaque; os demais, o cinza escuro.
Requer Pillow. Só escreve dentro da pasta indicada (use uma cópia)."""
import glob, os, re, sys
from PIL import Image

DEFAULT, HIGHLIGHT = (28, 28, 28), (78, 78, 78)
HI = re.compile(r'(select|focus|_ser|_on)')

def blue_plate_fraction(im):
    px = [p for p in im.getdata() if p[3] > 200]
    return sum(1 for r, g, b, a in px if b > r + 50 and b > g + 10) / len(px) if px else 0

def recolor(im, target):
    out = []
    for r, g, b, a in im.getdata():
        mx, mn = max(r, g, b), min(r, g, b)
        w = min(1.0, ((mx - mn) / mx if mx else 0) / 0.45)   # 1 = placa azul, 0 = branco/cinza
        out.append(tuple(int(c * (1 - w) + t * w) for c, t in zip((r, g, b), target)) + (a,))
    n = Image.new('RGBA', im.size); n.putdata(out); return n

def main(res):
    done = []
    for f in sorted(glob.glob(os.path.join(res, 'drawable*', '*.png'))):
        try: im = Image.open(f).convert('RGBA')
        except Exception: continue
        if im.size[0] < 60 or blue_plate_fraction(im) <= 0.4: continue
        tgt = HIGHLIGHT if HI.search(os.path.basename(f)) else DEFAULT
        recolor(im, tgt).save(f); done.append(os.path.relpath(f, res))
    print(f'{len(done)} imagens recoloridas')

if __name__ == '__main__':
    main(sys.argv[1])
