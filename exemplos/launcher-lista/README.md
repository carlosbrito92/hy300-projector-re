# Tela inicial do launcher como lista (exemplo)

Substitui `res/layout/layout_home_activity.xml` do launcher do HY300 (`com.htc.htclauncherhighenglishd08`, 1.7.10) por uma coluna de linhas (ícone + texto, cinza neutro). Serve de ponto de partida para criar a sua própria home. Explicação completa, achados e limites: `DOCUMENTACAO-PROJETOR.md`, seção "Launcher: fundo preto e o anúncio na tela inicial".

Arquivos:
- `layout_home_activity.xml`: o layout. Mantém todos os IDs e tipos que `HomeActivity` usa (`home_*_rl` = `RelativeLayout`, `home_*_tv` = `MyGridViewTextView`, `gtv_banner` = `Banner`, `ad_contain`/`ad_contain2`/`whale_view` = `FrameLayout`, `shortcuts_rv`, `full_ad`).
- `home_list_row.xml`: placa da linha (`#1C1C1C`; foco/pressionado `#4E4E4E`). Vai em `res/drawable/`.
- Os ícones `glyph_*.png` **não** estão aqui (derivam de arte do fabricante). Gere-os do seu APK com `scripts/gerar-glifos-launcher.py` ou use os seus em `res/drawable-nodpi/` (nomes: `glyph_netflix, youtube, appstore, apps, settings, file, hdmi, gtv, screen`).

Receita (a mesma do Settings, em `DOCUMENTACAO-PROJETOR.md`): `apktool d` do seu APK, copie os arquivos acima para `res/`, `apktool b`, `zipalign`, `apksigner sign` com a chave pública do AOSP (o launcher usa UID de sistema, então só instala com essa assinatura) e `adb install -r`. Guarde o APK original para reverter.

Cuidados que custaram tempo:
- Num `LinearLayout`, `BaseActivity.onFocusChange` (`bringToFront()`) reordena as linhas: use `RelativeLayout` com `layout_below`.
- A arte de Netflix/YouTube/App Store é aplicada em tempo de execução por `setBackground` a partir de arquivos; por isso cada linha tem um `View` filho opaco (`duplicateParentState`) que a cobre.
- Os contêineres de anúncio estão 0×0; o `AdService` continua iniciando.

Testado só neste aparelho e build; sem garantias.
