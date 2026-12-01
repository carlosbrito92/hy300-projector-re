#!/usr/bin/env python3
"""Gera os glifos cinza (glyph_*.png) usados por exemplos/launcher-lista a partir do SEU APK decodificado.
Uso: scripts/gerar-glifos-launcher.py <res-do-launcher-decodificado> [captura-da-tela-inicial.png]
Os glifos saem em <res>/drawable-nodpi/. Pixels quase brancos das PNGs dos blocos viram a máscara; o "N" do Netflix
(vermelho sobre escuro) é recortado de uma captura de tela opcional (região 190,140–285,270, ajuste se precisar).
Não distribua os glifos gerados: derivam de arte do fabricante."""
import sys, os
from PIL import Image
G=(0xD8,0xD8,0xD8)
clamp=lambda v:int(max(0,min(255,v)))
def save(alpha,out,name,h=72):
    bb=alpha.point(lambda v:255 if v>40 else 0).getbbox(); a=alpha.crop(bb)
    img=Image.new('RGBA',a.size,G+(0,)); img.putalpha(a)
    img=img.resize((max(1,round(img.width*h/img.height)),h),Image.LANCZOS); img.save(os.path.join(out,'glyph_%s.png'%name))
def mask(f,fn,box=None):
    im=Image.open(f).convert('RGB')
    if box: im=im.crop(box)
    a=Image.new('L',im.size); px,ap=im.load(),a.load()
    for y in range(im.height):
        for x in range(im.width): ap[x,y]=fn(*px[x,y])
    return a
res=sys.argv[1]; out=os.path.join(res,'drawable-nodpi'); os.makedirs(out,exist_ok=True)
for n,src in [('apps','apps'),('settings','settings'),('file','file'),('hdmi','hdmi'),('appstore','play'),('screen','screen'),('gtv','gtv'),('youtube','youtube')]:
    save(mask(os.path.join(res,'drawable-hdpi','icon_home_%s.png'%src),lambda r,g,b:clamp((min(r,g,b)-170)/80*255)),out,n)
if len(sys.argv)>2:
    save(mask(sys.argv[2],lambda r,g,b:clamp((r-g-40)/150*255),(190,140,285,270)),out,'netflix')
