# HY300 — engenharia reversa das configurações de projetor

Guia informativo para quem tem o mesmo modelo e quer **limpá-lo (debloat)** e entender como ele funciona por dentro.
Documentação (em português) de como o projetor **Magcubic HY300** (Allwinner H713, Android 11, userspace ARMv7)
implementa keystone, zoom, foco e modo de projeção, com o objetivo de permitir que um **Android custom** futuro
reproduza essas funções.

> Projeto de pesquisa pessoal sobre um aparelho próprio. Os binários, APKs e código decompilado do fabricante
> **não** estão neste repositório (ver "Reproduzir").

## Resumo dos achados
- O estado vive em propriedades `persist.*` (`persist.sys.keystone.*`, `persist.display.keystone_*`,
  `persist.sys.zoom.value`, `persist.sys.panelvalue`...), não em `settings`.
- **Keystone = passada de GPU (OpenGL ES) no SurfaceFlinger**, com a matemática em `libkeystone.so` do vendor.
  O Settings e o `PhoneWindowManager` (`services.jar`) enviam 8 floats (4 cantos) pela transação Binder **1050**.
- **Auto-keystone**: sensor `stk83xx` (I2C) reporta o ângulo; `PhoneWindowManager.recognizesKeystone` calcula os 4
  pontos (modelo pinhole, FOV por modelo em `persist.sys.prj.type`).
- **Foco**: manual, por anel físico neste aparelho. O código de motor (`/sys/devices/platform/motor_ctr/motor_ctrl`) existe no `services.jar`, mas não foi observado em uso. O autofoco (`com.hysd.vafocus`) não existe
  neste aparelho.
- **Modo de projeção**: `panelvalue` → daemon nativo `tvserver` (HIDL) → `SetMirrorMode`.

Detalhes, níveis de confiança ([D] código, [V] observado, [S] strings, [?] hipótese) e pendências:
**[`DOCUMENTACAO-PROJETOR.md`](DOCUMENTACAO-PROJETOR.md)**.

## Conteúdo
| Arquivo | O que é |
|---|---|
| `DOCUMENTACAO-PROJETOR.md` | Documento principal: mecanismo, matemática, fluxo, requisitos para um Android custom, pendências |
| `DEBLOAT.md` | **Guia de limpeza**: o que desativar, o que não tocar, como desfazer, riscos (sem root, sem flash) |
| `scripts/observar.sh` | Observação **somente leitura** via ADB: mudanças de props/sysfs + logcat filtrado; modo guiado com rótulos |
| `exemplos/launcher-lista/` | Layout de exemplo para trocar a tela inicial do launcher por uma lista (sem material do fabricante) |
| `scripts/gerar-glifos-launcher.py` | Gera os ícones cinza do exemplo a partir do seu APK decodificado |
| `scripts/patch-launcher-screensaver.sh` | Impede o launcher de regravar o protetor de tela a cada boot (troca uma constante em um smali; você fornece o APK instalado e a saída é assinada com a chave original) |
| `apps/chuva/` | `DreamService` próprio (protetor único que alterna, a cada boot, entre cenas three.js num `WebView`, sem rede): fontes, `build.sh` e instruções de instalação e reversão |
| `pacotes-baseline.txt` | Pacotes do aparelho antes de qualquer alteração (para desfazer o debloat) |

## Reproduzir
Requer `adb` com acesso ao aparelho (ADB por rede, sem root) e `jadx`.
```bash
adb connect <ip>:5555
adb pull /system/framework/services.jar framework/
adb pull /product/app/HotackSettingsT08_QZ/HotackSettingsT08_QZ.apk apks/
adb pull /system/lib/libsurfaceflinger.so nativo/
adb pull /system/lib/libkeystone.so nativo/
jadx -d decompilado/services framework/services.jar
scripts/observar.sh <ip>:5555       # digite um rótulo + Enter antes de cada ação
```
As pastas `apks/ framework/ nativo/ decompilado/ extraido/ tools/ logs/` são ignoradas pelo git (material do
fabricante e logs do aparelho).

## Linha do tempo das descobertas
Datas = dia do commit (fuso do autor, UTC-3). Confiança: **[D]** código lido · **[V]** observado no aparelho · **[S]** strings/nomes · **[?]** hipótese. Detalhes de cada item na seção citada de `DOCUMENTACAO-PROJETOR.md` (DP) ou `DEBLOAT.md` (DB).

| Data | Commit | Descoberta | Conf. | Onde |
|---|---|---|---|---|
| 2026-11-29 | `14cbb65` | Estado em `persist.*`; keystone = GPU no SurfaceFlinger; `PhoneWindowManager` calcula os 4 pontos no auto-keystone | D/V | DP início |
| 2026-11-29 | `9a0131c` | Guia de debloat: lote 1 aplicado, lista do que não tocar | V | DB |
| 2026-11-30 | `a3dffd9` | Observação guiada: zoom (`overscan` 80–100), 4 modos de projeção, auto-keystone e calibração do ângulo, editor manual | V | DP "Observação guiada" |
| 2026-11-30 | `22af70e` | `libkeystone.so` lida; SurfaceFlinger lê as 8 props `persist.display.keystone_*` ×0,001 | D | DP "Lado nativo" |
| 2026-11-30 | `fb75971` | Método de reprodução com Ghidra/rizin (o que fazer e evitar) | D | DP "Como reproduzir" |
| 2026-11-30 | `595c153` | Transação **1050** do SurfaceFlinger: lê 8 floats e grava as props | D | DP "Lado nativo" |
| 2026-11-30 | `90e94d0` | O Settings (`util/h.java`) envia o 1050; o valor do zoom é a lista dos 4 cantos | D | DP "Lado nativo" |
| 2026-11-30 | `250a5c5` | `libPxScale.so`: homografia que reajusta o keystone ao trocar a proporção (16:9/16:10/4:3) | D | DP "Lado nativo" |
| 2026-11-30 | `5eb7237` | `getKeyStoneMatrix`: homografia 4×4 dos 4 cantos; valores fora de [-1,1] são ignorados | D/? | DP "Lado nativo" |
| 2026-11-30 | `5188b6e` | `persist.sys.keystone_vaf`: flag de pedido único que força 4 redesenhos | D | DP "Lado nativo" |
| 2026-11-30 | `19ee1db` | Foco é anel físico (correção); `com.android.toofifi` com UID de sistema e chave de teste do AOSP | D/V | DB |
| 2026-11-30 | `26d8961` | **Backup do eMMC pelo ADB sem root**: o `shell` lê `/dev/block/mmcblk0` (modo 666); `boot0` e U-Boot incluídos | V | DP "Backup do firmware" |
| 2026-11-30 | `465bbe3` | Avaliação do repo `shift/sun50iw12p1-research`: FEL/backup não verificados e contraditórios | S | DP "Avaliação de outro repositório" |
| 2026-11-30 | `3b17e91` | Lote 2 parcial aplicado (Aptoide, `htcotaupdate`); RAM: o lote 2 quase não libera memória | V | DB |
| 2026-11-30 | `decacbd` | Loop de login do Google: GMS cai no FRP porque `config_persistentDataPackageName` está vazio | D/V/? | DP "Diagnóstico: login do Google" |
| 2026-11-30 | `8f312bc` | `tvserver`: espelhamento do vídeo via MIPS (`/dev/cpu_comm`), OSD via GE2D; `panel_config.ini` na `Reserve0` | D/V | DP "`tvserver`" |
| 2026-11-30 | `fba1c3f` | Licenças (MIT scripts, CC BY 4.0 documentação); repositório público | — | `LICENSE*` |
| 2026-11-30 | `45134a2` | Gravador do `MirrorMode`: Settings → `factorySetPanelValue` → `setLvdsConfig` → `saveConfig` → `panel_config.ini`; README com linha do tempo | D/? | DP "`tvserver`" |
| 2026-12-01 | `2243b89` | `saveConfig` confirmado (`AwIni::put`); `sprintf` do 1050 = `"%d"` de `(int)(float×1000)`; dica para resolver a PLT do NDK r21; **fundo azul do Settings = `colors.xml` `background=#0000ff`**, APK preto gerado e assinado com a chave pública AOSP (não instalado) | D/V | DP "Lado nativo", "Editar o menu do Settings", "Dica de método" |
| 2026-12-01 | `54c178f` | **Testado no aparelho:** APK com fundo preto instalado e o Projection setting funciona; os 90 PNGs azuis (blocos e controles) recoloridos para cinza neutro (variante A) por `scripts/recolor-settings-icons.py`; APK final gerado | V | DP "Editar o menu do Settings" |
| 2026-12-01 | `92fdcec` | **Tema escuro do Settings instalado e aprovado no aparelho** (fundo preto + 90 PNGs em cinza); procedimento reproduzível documentado | V | DP "Editar o menu do Settings" |
| 2026-12-01 | `d35ca08` | `float` de `ratio_tra_point` = fator de zoom (overscan 80–100 → 0,80–1,00) que escala o retângulo de destino antes da homografia; `MirrorMode`: **testado** Front/Rear/Ceiling/Rear Ceiling → `.ini` 0/1/3/2 (tabela de espelhamento confirmada); falta reiniciar para provar o 3→0; teste do menu minimalista registrado como pendência | D/V/? | DP "`tvserver`", "Pendência: teste do menu minimalista" |
| 2026-12-01 | `5146d9c` | **Reinício com Ceiling testado:** o `.ini` está em 0 quando o `tvserver` sobe e volta a 3 segundos depois (reaplicado de `panelvalue`, coerente com a tabela); escritor que zera o `.ini` no boot não identificado | V/? | DP "`tvserver`" |
| 2026-12-01 | `0ae0760` | **Ninguém zera o `.ini` no boot** (correção): com registrador no aparelho, o `.ini` ficou em 3 e não foi tocado, mas o `tvserver` logou `iniMirrorMode = 0`; o analisador sobre o arquivo real devolve 3, logo ele lê outra cópia (provável modelo `/vendor/etc/tvconfig/panel_config/`, `MirrorMode=0`); estado inicial da tabela = 0; o `3→0` das 19:18 segue sem explicação | D/V/? | DP "`tvserver`" |
| 2026-12-01 | `3e52261` | **Menu minimalista do Settings medido:** trocar os PNGs dos 8 blocos por formas XML reduz o PSS do Settings em ~9,7 MB (−27%; gráficos −6,4 MB); abertura a quente e a frio sem diferença | V | DP "Teste do menu minimalista" |
| 2026-12-01 | `3e52261` | **Launcher:** fundo azul da tela inicial trocado por preto (APK refeito e instalado, confirmado por captura); o launcher embute um SDK de anúncios (`api.360mads.com`, HTTP) que envia MAC e id do aparelho na ativação; execução remota de comandos não encontrada; tráfego não observado | D/V/? | DP "Launcher: fundo preto e o anúncio", DB |
| 2026-12-01 | `f94ab80` | **Tela inicial do launcher como lista (com `exemplos/launcher-lista/` e gerador de glifos) em cinza neutro** (ícone + texto, sem a grade colorida); `bringToFront()` do foco reordena filhos de `LinearLayout` (usar `RelativeLayout`); a arte de Netflix/YouTube/App Store vem de arquivo em `mainApp.iconPath`, não do APK | V/D | DP "Launcher: fundo preto e o anúncio" |
| 2026-12-01 | `b34aed6` | **De onde o `tvserver` lê o `MirrorMode` no boot resolvido:** `PanelControl::getiniPanelMirrorMode` (só chamado pelo construtor) abre **`/vendor/etc/tvconfig/panel_config/panel_config.ini`** (`MirrorMode=0`), não a `Reserve0`; `factoryRecoverDefaultConfig` (via HIDL `factoryResetPanelSettings`) copia esse diretório sobre a `Reserve0`, candidato ao `3→0` (chamador não encontrado); novos scripts Ghidra `RefsToString`, `ListRange`, `CallersOf` | D/? | DP "`tvserver`" |
| 2026-12-01 | `27b3fd5` | **Chamadores de `factoryResetPanelSettings`: nenhum** (só stubs `ITvServer` e o wrapper `AwTvDisplayManager`, sem chamada) no `system`/`vendor`/`product` do `super.img` do backup; **achado novo:** `update_engine.rc` copia `/vendor/etc/tvconfig/panel_config/panel_config.ini` sobre `/Reserve0/panel_config.ini` quando `ota.complete_ota_update=true` (posta pelo app `Update` ao fim de uma atualização A/B) → candidato forte ao `3→0` (não verificado no aparelho) | D/? | DP "`tvserver`" |
| 2026-12-01 | `c51bbb1` | **Protetor de tela verificado no aparelho:** `DreamService` do launcher, 5 min, 10 JPEGs embutidos (`screen_saver1..10.jpg`, 1920×1080) com laço de anúncios por cima a cada 100 s (`tcl`/`chaoliu`/`whaletv`; WhaleAd/Zeasn com `mac` e `sn` vazios); `ad_enable` e o tipo vêm por HTTP de `pb-api.aodintech.com`; três caminhos para trocar o conteúdo (imagens no APK, patch dos anúncios, outro `DreamService`); **caminho 3 testado:** a troca para `com.android.dreams.web` funciona (some o laço de anúncios), mas ele só abre o site da Allwinner e a URL (`SharedPreferences` do app) não é gravável sem root; valor original restaurado | V/D/? | DP "Protetor de tela" |
| 2026-12-01 | `0aba8da` | **`Colors` testado no aparelho:** `com.android.dreams.basic/.Colors` mostra um degradê animado limpo (sem fotos, texto nem anúncios); valor original restaurado. **Ferramentas para um `DreamService` próprio:** build-tools r34, `apktool`, chave de plataforma e JDK 25 já na máquina; falta só o `android.jar` (API 30) | V | DP "Protetor de tela" |
| 2026-12-01 | `4f3dfbb` | **Avaliação de repositórios do GitHub sobre o HY300** (12 lidos, nada executado): a hipótese "mal documentados" **não vale** para os de H713 (`well0nez`, `YuujiLab`: backup, recuperação, avisos), mas o risco de brick existe por **confusão de variante** (HY300 = H713, RK3326 ou H726), guias curtos sem backup (`gniax`, `micha102`) e texto de IA com tom de certeza; `writesn` aqui não é proxy e `silentsdk` não está instalado; a sonda somente leitura do `well0nez` exige FEL e não foi executada; `android.jar` (API 30) baixado | S/V | DP "Avaliação de repositórios do GitHub" |
| 2026-12-02 | `af26efa` | **Tamanho das fotos do protetor de tela:** 13 JPEGs no launcher, quase todos 1920×1080 (151 KB a 1,3 MB), `screen_saver7` em 960×600; para o `DreamService` próprio fica 1280×720 (o painel), ~150–400 KB; o que exibir segue em aberto | D | DP "Protetor de tela" |
| 2026-12-02 | `af26efa` | **WebView e WebGL verificados no aparelho; APK de teste com three.js:** WebView 83 (Chromium 83), Mali-G31, OpenGL ES 3.2; `WebGL 2.0` funciona e 4000 gotas em three.js 0.160 rodam a ~59 FPS (média de 31 s, desenhadas em 820×461 e ampliadas); falta testar `dpr` cheio, mais gotas e duração; armadilha: `d8` falha com classe interna não estática (usar `static`) | V | DP "Protetor de tela" |
| 2026-12-02 | `af26efa` | **Artefato "Janela na chuva" (three.js) testado no aparelho:** o `importmap` não funciona no WebView 83 (precisa de Chromium 89+; usei `import` direto); em 1280×720 nativos ~8,4 FPS e o contexto WebGL é perdido após ~28 s (tela preta); em 615×346 ~26 FPS e em 410×231 ~40 FPS, estáveis; o `shader` do vidro é o custo dominante | V | DP "Protetor de tela" |
| 2026-12-02 | `af26efa` | **Segunda versão do artefato "Janela na chuva" (sem HUD, som e pausa) testada:** shader do vidro idêntico, então o custo é o mesmo; 1280×720 nativos ~8,7 FPS (sem perda de contexto em 40 s, não conclusivo), 615×346 ~29,7 FPS estáveis; caminho: renderizar a ~615×346 e ampliar, ou simplificar o shader | V | DP "Protetor de tela" |
| 2026-12-02 | `a3ecb82` | **Primeiro `DreamService` próprio, `apps/chuva/`:** protetor de tela "Janela na chuva" (three.js 0.160 num `WebView`, 185 KB, sem rede nem anúncios, renderizado a 0,75× e ampliado); verificado no aparelho (iniciado por `Somnambulator`, anima, ~110 s sem perda de contexto, ~70 MB, tecla encerra); falta medir FPS no serviço, duração longa, disparo automático e reboot; `screensaver_components` ficou apontando para ele (reversão no README do app) | V | DP "Protetor de tela" |
| 2026-12-02 | `cfe6217` | **`DreamService` `apps/chuva/` medido no aparelho:** dispara sozinho após ~5 min parado; **~28,6 FPS** (SurfaceFlinger), estável por ~20 min; CPU/GPU estabilizam em ~81/80 °C (+9 °C sobre o ocioso); PSS 73,3→74,9 MB em ~13 min (~0,13 MB/min, vazamento não descartado); **APK de 185 KB contra 5,63 MB das 13 fotos do protetor original (~30× menor)**; falta reboot e teste de horas | V | DP "Protetor de tela" |
| 2026-12-02 | `8a33165` | **Reboot: o launcher desfaz a troca do protetor:** `HTCLauncherHighEnglishApplication.onCreate` regrava `screensaver_components` (e `screen_off_timeout`, `screensaver_default_component`) se o valor não começar com o pacote dele; **patch** (constante do `startsWith` → `""`, `scripts/patch-launcher-screensaver.sh`); com o launcher patchado a troca **sobrevive ao `adb reboot`** (28,2 FPS após o boot); `adb` por rede volta sozinho em ~40 s; falta o disparo de 5 min pós-reboot e o teste de horas | V/D | DP "Protetor de tela", `scripts/` |
| 2026-12-02 | `f42434a` | **Disparo automático após o reboot confirmado:** com o launcher patchado, o protetor `br.hy300.chuva` entra sozinho **305 s** depois do último input (`screen_off_timeout=300000`), sem `Somnambulator`; falta o teste de horas e o efeito de uma atualização OTA | V | DP "Protetor de tela" |
| 2026-12-02 | `9de9861` | **Teste de horas do protetor `br.hy300.chuva`:** em 2 h 04 min (135 amostras) o protetor ficou ativo o tempo todo, FPS 27,4–29,4 (média 28,8), CPU/GPU com pico de 86,4/86,6 °C e estrangulamento da CPU sem efeito no FPS, RSS do app +6,8 MB/h (`MemAvailable` estável). Depois disso o aparelho sumiu da rede (causa desconhecida), então as 3 h previstas não foram concluídas. |
| 2026-12-02 | `1044360` | **Segundo teste de horas do protetor:** 3 h 39 min contínuas em `Dreaming` (237 amostras), FPS 27,1–29,8 (média 28,8), pico de 87,9 °C na CPU e na GPU, RSS do app 157→179 MB com curva que achata, sem reinício. O desligamento do primeiro teste não se repetiu (causa não identificada) e não há temporizador de desligamento nas configurações. |
| 2026-12-02 | `ec23b97` | **OTA e o launcher patchado (análise, sem flash):** o launcher é `UPDATED_SYSTEM_APP` (cópia em `/data` com `versionCode` 26030611 sobre a da imagem, 24120519); os apps de OTA pela rede estão desativados e o launcher não se autoatualiza. Só uma imagem nova com `versionCode` maior ou um flash que apague `/data` desfaz o patch. Nenhuma OTA real foi aplicada. |
| 2026-12-02 | `ec23b97` | **Segundo protetor no mesmo APK, `.RuaDream`:** "Rastros na rua molhada (pixel art)" (three.js, 31 KB). Com `DPR` 1 dava ~7,3 FPS; com `DPR = 0,5` chega a 14,9–15 FPS (o teto da cena) com a mesma imagem. APK 197 KB. O `adb install -r` exigiu desinstalar antes (chave de depuração diferente). |
| 2026-12-02 | `a81f89b` | **Protetor único com rodízio de cenas (`RodizioDream`):** a cada boot mostra a próxima cena de `assets/cenas/*.html` (hoje chuva e rua), sem tela de escolha; testado com um reboot (`boot_count` 37→38: chuva→rua). Novas cenas entram só com um `.html` e recompilação. |
| 2026-12-02 | `a81f89b` | **Terceira cena no rodízio, "Esperando o ônibus (pixel art)":** `assets/cenas/03-onibus.html` (26 KB), mesmos ajustes da rua; APK 205 KB. Rodízio conferido em 3 boots (38 rua, 39 ônibus, 40 volta à chuva). FPS da cena ainda não medido. |
| 2026-12-03 | `4719f0b` | **Quarta cena no rodízio, "Rua molhada" com bokeh, e FPS das cenas:** rua e ônibus 15,0 FPS (teto da cena); o bokeh, suave e sem teto, dava 6–7 FPS a `DPR` 0,75, 14,5 a 0,5 e **~27 a 0,35** (adotado; pouca perda visual). O rodízio só avança quando o protetor entra no boot (corrige uma leitura minha que atribuí à cena errada). APK 218 KB. |
| 2026-12-04 | `99b4476` | **Controle remoto é IR (verificado no aparelho):** `sunxi-ir` (`rc0`) gera `MSC_SCAN` em `event2` e a tecla em `event6` a cada botão, sem nenhum dispositivo HID novo (nada de Bluetooth/2,4 GHz); capturadas as setas baixo/direita (`0x01ff0002`, `0x01ff001a`) e cima (`KEY_R`). **Correção:** `KEY_T/U/R` são setas, não letras (o `.kl` usa o código do Linux). Mapa provável em `customer_ir_ff00.kl` (lido, não testado botão a botão); protocolo NEC só inferido | V/D/? | DP "O controle remoto é IR" |
| 2026-12-04 | `f3d46b9` | **Tabela do controle IR medida botão a botão (14 botões):** setas, OK, voltar, casinha (`HOME`, `0x48`), três traços (`MENU`, `0x13`), volume ±, mudo, mouse (`0x82`), Miracast (`F3`, `0x98`) e projeção (`F4`, `0x93`); todos batem com `customer_ir_ff00.kl`. O Miracast (`F3`) funciona e abre uma tela com código `tranScreen`+5 dígitos (tratador não verificado); a projeção (`F4`) não faz nada, e **não é defeito do controle** (ele envia o sinal). O controle não tem dígitos nem botões coloridos (o `.kl` é genérico). Achada no `PhoneWindowManager` a combinação mudo, esquerda, baixo, direita, cima, mudo, que dispara relatório de bug (não testada). Hipótese: `01ff00CC` = pressionado e `00ff00CC` = solto (bit 24); endereço `0x00ff`. Power não testado | V/D/? | DP "O controle remoto é IR" |
| 2026-12-05 | `cc6306a`, `895240d` | **Bluetooth do projetor e celular como controle:** o Bluetooth funciona e o pareamento simples não sustenta a conexão (o celular desliga com `reason:19` em ~4 s; o projetor se anuncia como áudio). Com o app de código aberto *Bluetooth Remote* (F-Droid) o celular vira dispositivo HID: o `HidHostService` lista a conexão e o kernel cria *Consumer Control*, *Keyboard* e *Mouse*. Teclas medidas: setas, OK, voltar, home, menu, volume ±, mudo e canal ± chegam pelo *Consumer Control* e viram os mesmos keycodes do controle IR (F3/F4 não testados); keystone e modo de projeção seguem para o serviço da rota 3 (Wi-Fi) | V/? | DP "O controle remoto é IR" |
| 2026-12-05 | `284e50b` | **Rotação de 90° pelo keystone (projetor de lado, base na parede):** `user_rotation` não gira a tela (Android de TV); girar 90° é permutar os 4 cantos da homografia (`342,999,658,0,342,999,658,0`), conferido em foto; o `adb shell` não pode chamar a transação 1050 do SurfaceFlinger, então o novo `apps/keystone` (uid de sistema, chave de plataforma) a envia por broadcast; o Auto do keystone desfaz a rotação e precisa ficar desligado | V/? | DP "Rotação de 90° pelo keystone" |
| 2026-12-05 | `117c97b` | **Ações `ROT90`/`NORMAL` no `apps/keystone`:** `ROT90` guarda os 8 cantos e o `tpryauto`, desliga o Auto e gira 90°; `NORMAL` restaura tudo (testado no aparelho, volta exata). Religar o Auto com o projetor de lado **não** gira (o Auto só aplica o keystone vertical de `cur_angle`). Uma `NORMAL` se perdeu porque o `lowmemorykiller` matou o processo na entrega do broadcast, com `result=0` falso: é preciso conferir as props e repetir | V | DP "Rotação de 90° pelo keystone" |
| 2026-12-05 | `9d36935` | **Rota 3: página de controle pelo celular:** o `apps/keystone` sobe um servidor HTTP (porta 8300, serviço em primeiro plano iniciado no boot) com token aleatório exigido em toda requisição e só as rotas `GET /`, `GET /status`, `POST /rot90` e `POST /normal`; a lógica ficou numa classe só (`Keystone`), usada também pelo receptor do ADB, e a rota HTTP confere as props e repete uma vez. Testado por `curl` (403 sem token, 404 em rota/método errado, ciclo `rot90`→`normal` volta ao estado exato), no navegador do celular e **após reiniciar** (a porta 8300 subiu sozinha, sem abrir o app). Risco aceito: HTTP sem TLS na LAN, em processo de uid de sistema | V | DP "Rotação de 90° pelo keystone" |
| 2026-12-05 | `eac3f64` | **Botão de projeção do controle IR (`F4`) alterna o giro de 90°:** o `apps/keystone` lê o `sunxi-ir-uinput` direto do kernel (nós `/dev/input` legíveis, SELinux `Permissive`) e alterna `ROT90`/`NORMAL` a cada aperto; 18 giros testados, até em rajada. O log não mostra o player do YouTube recriado nem troca de atividade depois dos giros, mas o dono relatou reinício do vídeo no YouTube: **causa não explicada**. Um reinício anterior veio da tela do app cobrindo o YouTube | V/? | DP "Rotação de 90° pelo keystone" |
| 2026-12-17 | `de5d580` | **Secure boot e verified boot, só leitura (sem reiniciar):** `sunxi_secure: normal` (o secure boot do SoC provavelmente não está ativo; eFuse não lido, então é indício), `ro.boot.secure_os_exist=0`; AVB 2.0 **ativo e travado** (`vbmeta.device_state=locked`), partições A/B, `ro.oem_unlock_supported=1` e `sys.oem_unlock_allowed=1` (destravar não testado). Qual chave o bootloader aceita no `vbmeta` é desconhecido. O FEL segue sem verificação (exige reiniciar) | V/? | DP "Secure boot e verified boot" |
| 2026-12-17 | `(a registrar)` | **Porta USB A do projetor provavelmente é a OTG, travada em modo dispositivo:** `otg_role: usb_device`, controlador de dispositivo (`4100000.udc-controller`) `not attached`; os 3 `ehci` e 3 `ohci` sem nenhum dispositivo e **um pendrive plugado na porta A não apareceu em nenhum** (nem `new USB device` no `dmesg`). Compatível com OTG em modo dispositivo, mas não conclusivo (pendrive/energia). Para ligar ao PC serve cabo A–A **de dados, sem o fio de 5 V** (A–A comum liga as duas fontes e pode danificar as portas); validar antes com `adb devices` por USB. FEL segue não testado | V/? | DP "Secure boot e verified boot" |

**Para quem contribui:** cada commit que traz um achado novo deve acrescentar uma linha acima (data, commit, resumo, confiança, seção).

## Estado
Keystone, zoom e modos de projeção diagnosticados até o código nativo (SurfaceFlinger, `libkeystone.so`, `libPxScale.so`, `tvserver`); backup do eMMC feito. Em aberto: o `3→0` original (o `tvserver` lê o `MirrorMode` do `vendor`, resolvido; candidato: cópia do `vendor` para a `Reserve0` por `update_engine.rc` após uma atualização OTA, a confirmar no aparelho), inclinação física e a rota para controlar pelo celular (o controle é IR, 14 botões medidos; protocolo por confirmar). Lista completa na seção "Estado atual e pendências" do documento.

**Próximo passo:** testar o **FEL** (exige reiniciar o aparelho com o gatilho certo, ainda desconhecido) e descobrir qual chave o bootloader aceita no `vbmeta`. Secure boot do SoC: indício de desligado (`sunxi_secure: normal`); AVB ativo e travado. Só depois disso vale pensar em compilar firmware próprio em C ou Rust (hoje, só componentes nativos e patches são seguros).

## Outras referências
`shift/sun50iw12p1-research` (porte de Linux mainline para o H713): complementar, mas os docs de FEL/backup são não verificados e se contradizem; avaliação detalhada em `DOCUMENTACAO-PROJETOR.md`, seção "Avaliação de outro repositório".

## Licença
- **Scripts** (`scripts/`) e **app** (`apps/`): [MIT](LICENSE).
- **Documentação** (`*.md`, `pacotes-baseline.txt`): [CC BY 4.0](LICENSE-DOCS.txt). Pode copiar e adaptar, citando este repositório.
- Nada do fabricante (binários, APKs, firmware, código decompilado) está aqui nem é licenciado por este repositório; marcas e nomes de produtos pertencem aos seus donos.
- Projeto independente de pesquisa sobre um aparelho próprio, **sem vínculo** com o fabricante. Os achados são relatos de leitura e observação com níveis de confiança declarados; **sem garantias**.

## Contribuir
Achados novos, correções e testes em outros modelos/builds são bem-vindos (issues e pull requests). Informe o build (`ro.build.display.id`) e marque o nível de confiança ([D], [V], [S], [?]). **Não envie** firmware, APKs ou dumps do fabricante nem dados pessoais (e-mail, MAC, número de série).

## Aviso
Desativar pacotes (`pm disable-user`) é reversível (`pm enable`), mas qualquer flash de firmware pode brickar o aparelho.
Guarde o firmware original antes. Sem garantias.
