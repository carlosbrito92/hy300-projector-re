# Magcubic HY300 — como as configurações de projetor funcionam

Objetivo: documentar o mecanismo para que um futuro Android custom possa incluir o projetor
(keystone, foco, modo de projeção).

Confiança: **[D]** lido no código decompilado (jadx) · **[V]** observado no aparelho · **[S]** `strings` em dex/so (nomes, sem lógica) · **[?]** hipótese.
Método: `adb shell getprop`, `pm path`, `unzip` + `strings`, e jadx 1.5.7 em `services.jar` e no APK de Configurações
(o `HotackSettings` decompilado ainda não foi lido a fundo).

## Aparelho
- SoC Allwinner H713 (`ro.hardware=sun50iw12p1`, `ro.board.platform=ares`), userspace ARMv7 32-bit, Android 11. [V]
- Build: `h713_tuna_p3-user`, `UI_Veng.projector.20241211.154238`. [V]

## Onde o estado vive: propriedades `persist.*` [V]
Não há nada em `settings system/global`. O estado do projetor está em system properties:

| Função | Propriedades | Valor atual |
|---|---|---|
| Keystone 4 pontos (principal) | `persist.sys.keystone.{lt,rt,lb,rb}` ("x,y") + `persist.sys.keystone.update=true` | lt=237,568 rt=1043,568 lb=180,101 rb=1100,101 |
| Keystone, deslocamentos | `persist.display.keystone_{lt,rt,lb,rb}{x,y}` | 185/211 (topo), 140/140 (base) |
| Suavização de borda | `persist.display.keystone.alias.{enable,edge,scale}` | 1 / 20 / 4 |
| Ângulo | `persist.sys.keystoneAngle` | 19 |
| Foco automático | `persist.sys.vafocus` | 1 |
| Espelhos legados | `persist.hisi.keystone.*` (cópia dos valores acima), `persist.htc.keystone.{lt,rt,lb,rb}{x,y}` [S] | — |
| Outras vistas no app [S] | `persist.sys.keystone_lr`, `persist.sys.obstacle`, `persist.sys.enablefans`, `persist.sys.camok` | não lidas |

As props de keystone aparecem duplicadas em 3 prefixos (`sys`, `hisi`, `htc`/`display`): provável herança de SDKs
diferentes. Qual delas o driver realmente consome está **[?]** — ver "Próximos passos".

## Quem escreve: `HotackSettingsT08_QZ.apk` (`com.htc.htcsettings`) [S]
- Caminho: `/product/app/HotackSettingsT08_QZ/`, com `lib/{arm64-v8a,armeabi-v7a}/libPxScale.so`.
- É o app de Configurações do projetor (telas de keystone, zoom, modo de projeção, `desktoprearprojection`, auto keystone).
- Grava as props acima via `android.os.SystemProperties` (reflexão; há helper com validação "key/value não nulo, ≤256 bytes").
- Ao mudar o keystone envia o broadcast **`android.intent.hotack_keystone`** (`sendKeystoneBroadcast`). [S]
- Usa `DisplayPQManager` (`factoryGetPanelValue` / `factorySetPanelValue`, chaves `E_AW_PANEL_CONFIG_*`, incluindo
  `E_AW_PANEL_CONFIG_MIRROR`). Parece a API de painel/PQ da Allwinner; `MIRROR` é a candidata a controlar espelhamento
  (modo teto/traseira). [S / ?]
- `libPxScale.so`: exporta só `Java_com_htc_util_PxScale_getpxRatioxy` (razão de pixels x/y). Não aplica keystone. [S]
- Auto keystone: ação `com.htc.auto_keystone`, chave `auto_keystone_on`. [S]
- Autofoco: referencia `com.hysd.vafocus` / `com.hotack.lasertvfo` (`VajzActivity`). Não há pacote com esse nome [V]; o serviço
  `com.hysd.vafocus.LocalService` é um serviço **externo** que o `services.jar` tenta iniciar e que **não está instalado** neste aparelho. [V]

## `SettingsAssist.apk` (`com.softwinner.settingsassist`) — irrelevante para projeção [S]
Manifesto só declara `OtaActivity` e `Recovery` (ações `softwinner.intent.action.otaactivity`/`RECOVREY`) e permissões de
armazenamento. É o atalho de OTA/recovery, não mexe em keystone/foco.

## Hipótese inicial do fluxo (SUPERADA — ver "Mecanismo confirmado")
```
UI (HotackSettings) --grava--> persist.sys.keystone.* + persist.sys.keystone.update=true
                    --broadcast android.intent.hotack_keystone-->  ???  --> driver de display Allwinner (DE/keystone)
```
O elo `???` **não** está nos dois APKs, nem em daemon de `/system/bin` ou `/vendor/bin`, nem no `framework.jar`. Está em
`services.jar` (system_server), que contém o broadcast, as props e `com.hysd.vafocus.LocalService` (seção abaixo). Ainda
desconhecido: como o `services.jar` chega ao driver (JNI, `/sys` ou ioctl).

## Para um Android custom — o que seria preciso replicar
1. Driver/HAL de display do H713 com suporte a keystone (a parte do vendor; vem do firmware, não do app).
2. **Patch do SurfaceFlinger** com a transação 1050 (8 floats = 4 cantos) — é onde o keystone realmente acontece —, mais o
   código de `PhoneWindowManager`/`udduToTpPx` que calcula os pontos a partir do ângulo, ou uma reimplementação (a matemática
   está decompilada em `decompilado/services/`).
2b. Drivers de kernel/DT: sensor `stk83xx` (I2C 0x18, sysfs `cur_angle`/`cur_panelvalue`, UEvents `ANGLE`/`SWAY`),
   `motor_ctr` (motor de foco) e `fan_ctrl`. Sem eles, nada acima funciona; vêm do kernel do vendor, não do Android.
3. Uma UI que grave os 4 pontos (o app de Configurações atual é reaproveitável só se o resto existir).
4. Modo de projeção: chave `E_AW_PANEL_CONFIG_MIRROR` via `DisplayPQManager` [?].
5. Foco: hardware/serviço de `vafocus` — ainda desconhecido (motor? câmera? laser?).

## Próximos passos (precisam de decisão/ação)
- **jadx/apktool** para ler a lógica Java (hoje só temos nomes). Download foi bloqueado pelo classificador de permissões;
  instalar manualmente ou autorizar. Alternativa: `sudo dnf install` se existir no repositório.
- jadx instalado (`tools/jadx`, v1.5.7). `services.jar` e o Settings já decompilados em `decompilado/`.
- Ler `udduToTpPx.getPxPoint` (matemática do keystone) e o lado do **SurfaceFlinger** (transação 1050): vem de `/system/bin/surfaceflinger`
  ou `libsurfaceflinger.so` — aqui sim REA/Ghidra faz sentido (binário nativo ARM32).
- Ler `decompilado/HotackSettings` (telas Keystone/Correct/Projection, `Config`) para ver quais props e broadcasts cada tela usa.
- Confirmar se há autofoco: procurar o pacote `com.hysd.vafocus`/`com.hotack.lasertvfo` em outras partições (`/oem`, `/odm`).
- Em tempo real: `adb logcat | grep -iE "keystone|vafocus|panel"` enquanto mexe no menu, e
  `adb shell dumpsys display`/`getprop -w` para ver quais props mudam.
- Achar quem consome `persist.sys.keystone.*`: `adb shell grep -rl keystone /vendor /system/lib* 2>/dev/null`.
- REA/Ghidra só se o consumidor for uma `.so`/daemon nativo.

## Framework (`/system/framework/framework.jar`, 27 MB, puxado para `framework/`) [S]
`strings` nos dex do framework mostram:
- `set_auto_keystone` / `get_auto_keystone` (classes2.dex) — o auto keystone tem hook no framework.
- `KEYCODE_PRJ_KEYSTONE` (classes3.dex) — keycode dedicado de keystone, para o controle remoto.
- **`DisplayPQManager` e `android.intent.hotack_keystone` NÃO estão no framework.jar.** A classe que o app de Configurações usa
  vem de outro lugar (outro jar em `/system/framework`, `/system_ext` ou `/vendor`), ainda não localizado.
  O consumidor do broadcast também não está aqui.

## Onde está o consumidor do keystone: `services.jar` (system_server) [S]
Busca por `grep -rlE "DisplayPQManager|hotack_keystone"` em `/system{,_ext,/vendor,/product,/odm,/oem}` achou só:
`/system/framework/services.jar`, `/system/framework/oat/arm/services.art`, `/system_ext/priv-app/TvSettings/TvSettings.apk`,
`/system/app/DragonBox/DragonBox.apk`.

- **`services.jar` (classes.dex) contém**: `android.intent.hotack_keystone`, `com.htc.auto_keystone`, `keystone.set.floatview`,
  **todas** as props `persist.sys.keystone.*`, `persist.hisi.keystone.*`, `persist.display.keystone_*`, `persist.sys.keystoneAngle`,
  e a referência `com.hysd.vafocus.LocalService`, que é só um `ComponentName` (o serviço **não** está no `services.jar`; ver
  "Mecanismo confirmado" abaixo).
- **`DisplayPQManager`** está em `TvSettings.apk` (`com/android/tv/settings/device/displaysound/aw_displaysound/DisplayPQManager`),
  isto é, é código Allwinner dentro do app padrão de TvSettings (e o HotackSettings embute o seu — o nome aparece nos dois). Não
  é classe do framework.
- **`DragonBox.apk`** (ferramenta de fábrica, desativada no lote 1) referencia `persist.sys.vafocus`: usada para calibrar/testar foco.

## Mecanismo confirmado (decompilação com jadx 1.5.7) [D]
[D] = lido no código decompilado em `decompilado/` (jadx). Todo o código relevante está em
`com.android.server.policy.PhoneWindowManager` (`services.jar`, 7219 linhas): o fabricante enfiou a lógica do projetor no
gerenciador de janelas. Classe auxiliar `udduToTpPx` (`getPxPoint`) é usada mas fica fora desse arquivo; ainda não lida.

**1. Aplicação do keystone — SurfaceFlinger** [D]
`efect_tp_correct(...)` faz uma transação Binder em `SurfaceFlinger` (interface `android.ui.ISurfaceComposer`), **código 1050**,
com **8 floats** (4 cantos, x/y normalizados 0..1, na ordem lb, lt, rt, rb). Ou seja, o keystone é uma **modificação do
SurfaceFlinger** (código de transação customizado), não um driver de display nem um app. É a peça-chave de um Android custom.

**2. Cálculo (`recognizesKeystone(angulo)`)** [D]
- Resolução-base: 1280x720 (T03: 1920x1080; T01A: 1024x600).
- Entradas: ângulo de inclinação (inteiro), offsets manuais `persist.display.keystone_{ltx..rby}`, `persist.sys.zoom.value`
  (8 inteiros, e/1000), limite `persist.sys.diff_value` (default 3: ignora variações menores) e |ângulo| < 45.
- `udduToTpPx.getPxPoint(angulo, ...)` calcula os 4 pontos corrigidos; depois chama `efect_tp_correct`, grava
  `persist.sys.keystone.{lt,lb,rt,rb}` (e cópia `persist.hisi.*`) como "x,y" em pixels, `...update=true`, e envia o
  broadcast `keystone.set.floatview`. As props são **resultado**, não entrada: o aparelho recalcula a partir do ângulo.
- `persist.sys.tpryauto` ("0" desliga a correção automática; default "1" = automática).

**3. Gatilhos** [D]
| Gatilho | Efeito |
|---|---|
| UEvent do driver do sensor, campo `ANGLE` | `recognizesKeystone(ANGLE)` — correção automática ao inclinar o projetor |
| Broadcast `android.intent.hotack_keystone` (enviado pelo Settings) | recalcula com o último ângulo (`persist.sys.keystoneAngle`) |
| Broadcast `com.htc.auto_keystone` | em 1 s lê `.../stk83xx/cur_angle` e recalcula (botão "auto keystone") |
| Broadcast `android.intent.projective_mode` | grava `persist.sys.panelvalue` em `.../stk83xx/cur_panelvalue` e recalcula |
| UEvent `SWAY` (balanço) com `persist.sys.vafocus=1` | `hotack.sensor.anti_shake=1` → tenta iniciar o autofoco (item 5) |

**4. Hardware (caminhos sysfs, todos lidos/escritos por `PhoneWindowManager`)** [D]
- Sensor de ângulo/orientação **stk83xx** (I2C): `/sys/devices/platform/soc@2900000/2502400.twi/i2c-1/1-0018/input/input4/stk83xx/`
  com `cur_angle` (leitura) e `cur_panelvalue` (escrita). `panelvalue` 2/3 = modo espelhado (teto/traseira); o driver do
  sensor precisa saber o modo para inverter o sinal do ângulo.
- Motor de foco: `/sys/devices/platform/motor_ctr/motor_ctrl`. Teclas up/down escrevem um código inicial
  (`UsbTerminalTypes.TERMINAL_USB_STREAMING` / `TERMINAL_IN_MIC` — reuso de constantes sem relação, valores 0x0101/0x0201 pela AOSP,
  não verificados aqui) e, após 400 ms de tecla pressionada, repetem a cada 70 ms **"386"** (sobe) ou **"642"** (desce).
  A leitura do mesmo arquivo informa fim de curso (`g_motor_upEnd` / `g_motor_dnEnd`). Este aparelho tem foco **manual por anel de rotação físico** [V, relato do dono]; o código do motor existe no `services.jar` (herdado de outras séries), mas não foi observado em uso aqui [?].
- Ventilador/USB: `/sys/devices/platform/fan_ctrl/{debug_fantrl,usba_sw}`; prop `persist.sys.htc_fanctrl`
  (liga acima de ~85 em `debug_fantrl` nas séries T03/T08). Não é projeção, mas faz parte do mesmo hardware.
- Presença de `/sys/devices/platform/prj343x/uevent` é testada no boot (módulo de projeção, função ainda desconhecida).

**5. Autofoco (`com.hysd.vafocus`)** [D]
Um runnable a cada 500 ms checa `hotack.sensor.anti_shake`; se "1", liga `hotack.vaf.runEnable=1` e inicia
`com.hysd.vafocus.LocalService`. **Esse pacote não existe neste aparelho** [V], então a chamada falha e só é logada ("e: ...").
Conclusão provável: este HY300 não tem autofoco funcional; só foco manual por motor (variante do código para outro modelo). [?]

**Fluxo real**
```
Settings --grava persist.display.keystone_* / zoom.value--> broadcast hotack_keystone
sensor stk83xx --UEvent ANGLE--> PhoneWindowManager.recognizesKeystone --getPxPoint--> 4 pontos
   --> SurfaceFlinger (transação 1050, 8 floats)  +  grava persist.sys.keystone.* + broadcast keystone.set.floatview
teclas de foco --> escreve 386/642 em motor_ctr/motor_ctrl (leitura = fim de curso)
```

## Matemática do keystone (`PhoneWindowManager$udduToTpPx.getPxPoint`) [D]
Modelo de câmera pinhole, sem biblioteca nativa:
1. Constantes por modelo (`persist.sys.prj.type`): meio-campo de visão horizontal `DU_LR_V` e vertical `DU_HP_V`, em graus.
   `hy260`/`hy320mini` = 29.197099 / 17.344291; `hy350` = 21.62224 / 12.525836; `other` = lê `persist.sys.DU_LR_V`/`DU_HP_V`;
   padrão (qualquer outro) = 20.344192 / 11.715471. **Este aparelho: `persist.sys.prj.type=hy260`, `Channel=HY260_EN_1113`.** [V]
2. Projetor a 1500 unidades da tela; cantos da tela em ±1500·tan(FOV). Os 4 cantos atuais (entrada, em pixels) são
   convertidos para esse espaço.
3. Rotaciona os 8 pontos por `+ângulo` num plano y-z (`set_rotate_y` na verdade monta a matriz de rotação em torno do eixo X:
   é **inclinação vertical**), reprojeta no plano da tela, corrige o paralelogramo mantendo a razão de aspecto (`d2`),
   rotaciona de volta por `-ângulo`, reprojeta, normaliza para pixels (0..W-1, 0..H-1) e inverte o eixo y.
4. Só corrige inclinação **vertical** automaticamente; o ajuste horizontal (esquerda/direita) é manual (ver Settings).

Entrada real de `recognizesKeystone`: os 8 inteiros de **`persist.sys.zoom.value`** (frações ×1000 por canto, ordem
lb,lt,rt,rb com x/y). Os `persist.display.keystone_*` são lidos e somados em variáveis (`i6..i13`) que **não chegam** a
`getPxPoint` — aparentemente não usados nessa função [D, leitura minha, não testado]. Valor atual
`zoom.value=167,166,167,167,167,167,167,166` ≈ cada canto recuado 16,7%: imagem em ~2/3 do quadro. [V]
Valores atuais: `tpryauto=1`, `diff_value=3`, `panelvalue=0`. [V]

## App de Configurações (`decompilado/HotackSettings`) [D]
- `util/h.java`: grava `persist.sys.zoom.value` a partir de 8 valores `persist.display.keystone_*` (tela "zoom"/ScreenZoom),
  e envia os broadcasts `android.intent.hotack_keystone` e `com.htc.auto_keystone`.
- `KeystonecorrectionActivity`: liga/desliga com `persist.sys.prj.keystone`; ajuste manual em `persist.sys.prj.manualkeystone`
  e **escreve direto `persist.sys.keystone.{lt,lb,rt,rb}` ("0,-N")** + `persist.sys.keystone.update=1` para a correção
  horizontal (sem passar por `getPxPoint`). Também escreve `/sys/devices/ff140000.i2c/i2c-2/2-001b/panel_keystone_enbale`:
  endereço de SoC **Rockchip** (`ff140000.i2c`), não Allwinner — código herdado e inerte: `/sys/devices/ff140000.i2c` **não existe** neste aparelho. [V]
- Telas: `Projection{,2,3,4}Activity`, `ProjectionModeActivity`, `Correct*`, `ScreenZoomActivity`, `BrightnessActivity`,
  `ColorTemperatureActivity`.
- sysfs disponíveis no aparelho [V]: `motor_ctr/{motor_ctrl,motor_ctrl_no_limit,motor_ctrl_time,motor_limit}` e `stk83xx/{accel_enable,
  accel_delay,angle_add_sub,angle_report,allreg,...}` Leitura (só leitura, 2026-11-29): `motor_limit=1`, `motor_ctrl=00.400.01`, `motor_ctrl_time=2`, `cur_angle=0`,
  `cur_panelvalue=0`, `angle_report=12`, `accel_enable=1`.

## O controle remoto é IR (2026-12-04) [V]
Pedido do Carlos: controlar o projetor pelo celular. Primeiro passo, descobrir o tipo de controle e quais códigos cada botão envia.

**Resultado: infravermelho.** Verificado no aparelho, só leitura:
- `/proc/bus/input/devices` tem `sunxi-ir` (`7040000.s_cir`, `rc/rc0`, `event2`) e `sunxi-ir-uinput` (`event6`, com mapa completo de teclas); o módulo Bluetooth é o `aic8800_btlpm` e não há nenhum dispositivo HID Bluetooth pareado.
- `getevent -lt`, apertando cada botão do controle: gera `MSC_SCAN` em `event2` e, no mesmo instante, `KEY_*` em `event6`. **Nenhum dispositivo de entrada novo apareceu** (um controle Bluetooth ou 2,4 GHz criaria um).

**Como ler a captura.** O `getevent` rotula o código do Linux com nome de tecla de teclado (`KEY_T`, `KEY_PLAYPAUSE`...), mas isso **não é a tecla**: em `/vendor/usr/keylayout/sunxi-ir-uinput.kl` o número é o código do Linux e o nome ao lado é o keycode do Android (`key 20 DPAD_DOWN`, `key 164 VOLUME_MUTE`). O scancode tem a forma `01ff00CC` ou `00ff00CC`, e o **comando** é o byte baixo `CC`.

**Tabela medida no aparelho** [V], um botão por vez (13 botões):

| Botão físico | Comando | Linux (rótulo do `getevent`) | Android |
|---|---|---|---|
| Seta baixo | `0x02` | 20 (`KEY_T`) | `DPAD_DOWN` |
| Seta cima | `0x03` | 19 (`KEY_R`) | `DPAD_UP` |
| Seta esquerda | `0x0e` | 21 (`KEY_Y`) | `DPAD_LEFT` |
| Seta direita | `0x1a` | 22 (`KEY_U`) | `DPAD_RIGHT` |
| OK | `0x07` | 23 (`KEY_I`) | `DPAD_CENTER` |
| Voltar | `0x5c` | 4 (`KEY_3`) | `BACK` |
| Casinha | `0x48` | 3 (`KEY_2`) | `HOME` |
| Três traços | `0x13` | 82 (`KEY_KP0`) | `MENU` |
| Volume + | `0x0b` | 24 (`KEY_O`) | `VOLUME_UP` |
| Volume − | `0x58` | 25 (`KEY_P`) | `VOLUME_DOWN` |
| Mudo | `0x01` | 164 (`KEY_PLAYPAUSE`) | `VOLUME_MUTE` |
| Mouse (liga/desliga a seta) | `0x82` | 232 (`KEY_REPLY`) | `MOUSE` |
| Miracast | `0x98` | 133 (`KEY_COPY`) | `F3` |
| Projeção | `0x93` | 134 (`KEY_OPEN`) | `F4` |

Os 14 comandos medidos batem com `/vendor/usr/keylayout/customer_ir_ff00.kl` (o byte de comando em decimal é a chave do arquivo), que é portanto o mapa deste controle.

- **Miracast** gera `F3` e **funciona**: abre uma tela com um código no formato `tranScreen` + 5 dígitos (informado pelo Carlos). Então algo trata o `F3`; **quem trata não foi verificado** (o texto `TRANSCREEN` só apareceu no `PhoneWindowManager`, ligado a outra coisa, abaixo). **Projeção** gera `F4` e **não faz nada** (informado pelo Carlos): o controle envia o sinal normalmente, então é falta de tratamento no software, não defeito do controle.
- **Combinação escondida** [D] (`PhoneWindowManager`, ~linha 4376 do decompilado): a sequência de keycodes Android `VOLUME_MUTE, DPAD_LEFT, DPAD_DOWN, DPAD_RIGHT, DPAD_UP, VOLUME_MUTE` dispara um relatório de bug (`mBugreportRunnable`) e o broadcast `com.mphotool.action.ACTION_COPY_TRANSCREEN_LOG`. Não testada; evitar apertar essa sequência sem querer.
- **Prefixo do scancode** [?]: cada botão aparece como `01ff00CC` junto com a tecla `DOWN` e `00ff00CC` junto com a tecla `UP`, nos 14 botões. Hipótese: o driver liga o bit 24 enquanto o botão está pressionado; o endereço do controle seria `0x00ff` (NEC com endereço `0x00` e o inverso `0xFF`, o que explica `customer_ir_ff00`). Não verificado no código do driver. Segurar o botão repete o ciclo `DOWN`/`UP`.
- **Este controle não tem** dígitos 0–9 nem botões vermelho, verde e amarelo (informado pelo Carlos). Esses códigos existem no `customer_ir_ff00.kl` porque o arquivo é um mapa genérico do fabricante e serve a vários controles; **não** descrevem botões deste. Também não testados [D]: power `0x14` (pode desligar o aparelho), `0x50` `MEDIA_NEXT`, `0x4f` `SETTINGS`, `0x1c` `ENTER`, `0x1e` `DEL` e teclas de fábrica (`0x47` `PRJ_PIC_TEST`, `0x09` `PRJ_FACTORY_TEST`, `0x18` `PRJ_STRESS_TEST`); não sei se algum desses está num botão deste controle. O `0x04` é um segundo código para `MOUSE`, sem botão conhecido.
- Há outros 19 `customer_ir_*.kl` (um por *customer code*) e um `customer_rc5_ir_04.kl` (RC-5); o serviço `multi_ir_vendor` (`/vendor/bin/multi_ir_vendor`, parado) escolhe o mapa; não analisado.

**Ainda não confirmado:** o protocolo. `/sys/class/rc/rc0/protocols` lista todos como habilitados (`rc-5 nec rc-6 jvc sony …`), então não prova nada. O formato (endereço de 1 byte com inverso + 1 byte de comando) é o do NEC, mas é inferência; faltam a duração dos pulsos e o tratamento do prefixo.

**Rotas para controlar pelo celular:**
- Celular com emissor IR: reproduzir o NEC com endereço `0x00` e os comandos da tabela (precisa antes confirmar o protocolo e os tempos).
- Celular sem emissor IR (a maioria): `adb shell input keyevent <KEYCODE>` pela LAN (porta 5555) já funciona hoje, mas deixa o ADB aberto na rede.
- Também há broadcasts reutilizáveis (`android.intent.hotack_keystone`, `com.htc.auto_keystone`, `android.intent.projective_mode`) e o `KEYCODE_PRJ_KEYSTONE` (`framework.jar`), interceptado pelo `PhoneWindowManager`.

**Bluetooth do projetor e o celular como controle (2026-12-05) [V]:**
- O Bluetooth funciona: ligado e visível (`SCAN_MODE_CONNECTABLE_DISCOVERABLE`), chip AIC8800 (`aic8800_btlpm`, `/dev/ttyS1`), pilha com A2DP (como fonte), headset, PAN e `HidHostService`. O projetor se anuncia como dispositivo de **áudio** (classe `0x200428`), não como alvo de teclado.
- **Só parear não basta:** com o pareamento feito, a conexão caía em segundos. No log, o enlace sobe, o PAN abre e fecha, e o enlace cai com `reason:19` (HCI 0x13, *remote user terminated connection*): quem desliga é o celular. Hipótese [?]: ele não acha perfil útil num aparelho que se anuncia como áudio. Sem "Acesso à internet" ligado, o PAN não era o problema.
- **Solução que funcionou:** o app de código aberto **Bluetooth Remote** (F-Droid, autor `jqssun`), que registra o celular como dispositivo HID (API `BluetoothHidDevice` do Android 9+), com o pareamento já existente. No projetor, o `HidHostService` lista o celular como conectado e o kernel criou três dispositivos de entrada novos: *Consumer Control* (`event7`), *Keyboard* (`event8`) e *Mouse* (`event9`), com o nome do celular. Isso prova que a conexão HID existe; **teclas medidas com `getevent` (2 capturas, 90 s e 30 s) [V]:** todas chegam pelo *Consumer Control* (`event7`), nenhuma pelo *Keyboard* (`event8`, zero eventos) e o `Generic.kl` as leva aos mesmos keycodes do controle IR:

  | Tecla do app | Linux (`getevent`) | Android (`Generic.kl`) | Equivale no controle IR |
  |---|---|---|---|
  | Cima, baixo, esquerda, direita | `KEY_UP/DOWN/LEFT/RIGHT` | `DPAD_UP/DOWN/LEFT/RIGHT` | setas |
  | OK | `KEY_SELECT` | `DPAD_CENTER` | OK |
  | Voltar | `KEY_BACK` | `BACK` | voltar |
  | Home | `KEY_HOMEPAGE` | `HOME` | casinha |
  | Menu | `KEY_MENU` | `MENU` | três traços |
  | Volume ± | `KEY_VOLUMEUP/DOWN` | `VOLUME_UP/DOWN` | volume ± |
  | Mudo | `KEY_MUTE` | `VOLUME_MUTE` | mudo |
  | Canal ± | `KEY_CHANNELUP/DOWN` | `CHANNEL_UP/DOWN` | (o controle IR não tem) |

  O *Mouse* (`event9`) também chega (movimento, roda, clique). **Não testados:** `F3` (Miracast), `F4` (projeção) e o botão de mouse do controle IR (`0x82`); a combinação do bugreport (mudo, esquerda, baixo, direita, cima, mudo) passa a ser possível por aqui, então evitá-la. Medido só no nível do kernel: não conferi a reação na tela para cada tecla.
- **Alcance:** HID cobre as teclas do mapa de IR (DPAD, `HOME`, `BACK`, volume, mudo). **Não** cobre keystone nem modo de projeção, que são broadcasts: para isso continua valendo o serviço da rota 3 (por Wi-Fi).

**Rotação de 90° pelo keystone (2026-12-05) [V]:** o caso é o projetor de lado, com a base na parede (imagem projetada em retrato, conteúdo deitado); os 4 modos de `panelvalue` só espelham, e `settings put system user_rotation 1` (o `wm user-rotation` não existe neste Android 11) **não girou a tela**, nem com o launcher em foco (rotação continuou 0; a configuração global se declara `television`) [V; causa não lida no código].
- **Ideia que funcionou:** o keystone é uma homografia que leva o quadro aos 4 cantos recebidos, e cada canto pode ficar em qualquer ponto da tela (só se exige cair em [-1, 1]). Girar 90° é **permutar os cantos**. Com a ordem `lbx,lby,ltx,lty,rtx,rty,rbx,rby` e valores em milésimos, **`342,999,658,0,342,999,658,0`** deixa o vídeo de pé, em paisagem, com o projetor deitado (conferido em foto, com o Auto desligado). O preto é ausência de luz e não aparece como barra: o custo é a imagem menor (o conteúdo ocupa uma faixa de ~405×720 do painel 1280×720, ~32% dos pixels).
- **Obstáculo:** o `adb shell` não pode chamar a transação 1050 (`service call SurfaceFlinger 1050 f …` → `Operation not permitted`). Solução: `apps/keystone` (`sharedUserId=android.uid.system`, assinado com a chave de plataforma) manda a 1050 por um broadcast protegido por `DUMP`. Testado: reenviar os valores atuais deu `transact … -> true` sem mudar nada.
- **O Auto desfaz a rotação:** com `persist.sys.tpryauto=1` os cantos voltaram ao normal sozinhos (primeira tentativa), e ao religar o Auto depois do teste as props foram regravadas com valores próximos dos originais (165/163/178/176…, não idênticos). Com o Auto desligado a rotação ficou estável por 15 s e até a foto. A opção "90°" tem de desligar o Auto e restaurar o valor anterior ao sair.
- **Botão de projeção (`F4`) alterna o giro [V, 2026-12-05]:** o `apps/keystone` lê o `sunxi-ir-uinput` direto (`/dev/input/eventN`, `crw-rw-rw-`, SELinux `Permissive`) e a cada `KEY_OPEN` alterna `ROT90`/`NORMAL`. Em 18 giros (YouTube e outro app) cada giro e cada volta funcionou, até em rajada de ~1 s; o log não registra recriação do player nem troca de atividade depois de nenhum deles. **Mas o dono relatou reinício do vídeo no YouTube** e a causa não ficou explicada [?]; o reinício anterior, explicado, foi a tela do próprio app cobrindo o YouTube.
- **Em aberto:** a prop `persist.sys.tpryauto` ainda leu `0` logo depois de o dono religar o Auto (no editor manual ela fica `0` enquanto o menu está ativo [V, observação de 2026-11-29]; pode ser isso, não confirmado); a imagem girada ainda tem um leve trapézio por causa do ângulo do projetor (corrigível compondo a rotação com um keystone manual); a opção no menu Projection Mode exigiria patchar o `HotackSettings`.

## Observação dinâmica (`scripts/observar.sh`, 2026-11-29, logs em `logs/observacao-20261129-133808/`) [V]
Horários do logcat estão em UTC (3 h a menos que o relógio do PC). O usuário mexeu em keystone, zoom e modo de projeção.

| Ação no menu | O que mudou | Caminho até o hardware |
|---|---|---|
| Keystone manual, canto a canto (~13:38:18–13:39:07) | `persist.sys.tpryauto` 1→0 ao entrar; só `persist.display.keystone_{ltx,lty,rtx,rty,lbx,lby,rbx,rby}` mudam, em passos de 1 (faixa vista ~100–167). **`persist.sys.keystone.*` não mudou.** | Settings (`util/h.java`) chama **`SurfaceFlinger.transact(1050)`** direto (linhas 66 e 94 do decompilado). No logcat: ~495 linhas `SurfaceFlinger: SF read float:` (≈8 floats por passo) e 61 linhas `h: rb_X … rb_Y …`. Sem `efect_tp_correct`: o `PhoneWindowManager` não participa. |
| Sair/restaurar (~13:40:11–12) | os 8 `keystone_*` voltam ao valor inicial em ~30 ms; `tpryauto` 0→1; `sendKeystoneBroadcast` | `zy add keystone receiver!` → `duy:0.0` → `getPxPoint` → `efect_tp_correct ltx:0.1664:0.1611 rtx:0.1656:0.1611 lbx:0.1664:0.1653 rbx:0.1656:0.1653` → broadcast `keystone.set.floatview` (recebido pelo `PowerUI.Notification`). Confirma o fluxo automático lido no código. |
| Zoom de tela (~13:39:07–13:39:21) | `persist.sys.zoom.value` e **`persist.vendor.overscan.main`** ("overscan N,N,N,N") mudam juntos (~6 ms de diferença), voltando ao original (`167,166,…` / `overscan 80,80,80,80`) | Relação observada: `overscan = 100 − 120 × recuo`, com recuo = `zoom/1000` (167→80; 158→81; 150→82; 108→87; 50→94; ~8→99). `overscan.main` é o provável consumidor pelo HWC/DRM; não verificado. |
| Modo de projeção (~13:39:32–13:39:45) | `persist.sys.panelvalue` 0→1→2→3→0 (4 modos; não anotei qual é qual) | `tvserver` (HIDL `vendor.aw.homlet.tvsystem.tvserver@1.0::ITvServer`) → `THal_Vp_Wce_SetMirrorMode()` (`thal_display_wce.c`, `HAL_SX6/Display`) → `tvpqcontrol: doSetLvdsOSDVMirror enable=false/true`. É um **daemon nativo** da Allwinner; aqui sim há binário para analisar (REA/Ghidra). |

Correções ao que eu tinha escrito antes:
- **Existem dois caminhos para o SurfaceFlinger** (transação 1050 com 8 floats): o **manual** parte do Settings (usa
  `persist.display.keystone_*`), e o **automático/por ângulo** parte do `PhoneWindowManager` (usa `persist.sys.zoom.value`
  + ângulo). Minha leitura de que `persist.display.keystone_*` eram "não usadas" valia só para `recognizesKeystone`; elas
  são a entrada do caminho manual.
- Os 8 valores observados de `keystone_*` ao fim (~165) diferem dos que registrei no início (185/211/140…): o usuário alterou
  entre as sessões. Valores finais da observação = iniciais (nada ficou alterado; `tpryauto=1`, `panelvalue=0`).
- Foco e ângulo (`cur_angle`) não foram exercitados nesta rodada.

## Lado nativo do keystone: SurfaceFlinger + `libkeystone.so` (`nativo/`) [S, só símbolos/strings]
Binários puxados: `/system/bin/surfaceflinger` (8,9 KB, só o launcher), `/system/lib/libsurfaceflinger.so` (1,5 MB, ARM32,
stripped) e **`/system/lib/libkeystone.so` (18 KB)**. `libsurfaceflinger.so` tem `NEEDED libkeystone.so` e importa
`getKeyStoneMatrix(float*)`.

- O keystone é uma **passada de GPU (OpenGL ES)** no compositor: o SurfaceFlinger tem uma etapa `keystoneRendering` com shader
  `gl_Position = projection * ksproj` e loga `mKeystoneTran[%d][%d] = %f` (matriz 4x4) e `SF read float:%5f`. Não há
  driver de display de hardware envolvido na deformação.
- O SurfaceFlinger **lê as próprias props**: `persist.display.keystone_{ltx,lty,rtx,rty,lbx,lby,rbx,rby}`,
  `persist.sys.keystone_vaf` e `persist.sys.projection`. (`keystone_vafaa` **não é prop**: é só parte de uma mensagem de log, ver o bloco do
  código 1050.) As ~495 linhas `SF read float:` do teste são essa leitura.
- `libkeystone.so` exporta `render_frame(uint, float*)`, `saveKeystonePara(float*, int, int)`, `draw_edge(int, int)`
  (1316 bytes, a maior função), `createKeystoneShader`, `uploadPosition`, `checkErrors`, e dados `keystonex[16]`,
  `keystoney[16]`, `gKeyStoneMatrix[16]`, `gLastTran`, além de programas GLSL (inclusive de conversão RGB→YUV, `gRgb2YuvProgram`).
  Usa GLES 1/2/3, EGL e `libgui`.
- **Disassembly de `libkeystone.so` (`arm-linux-gnu-objdump -M force-thumb`, `rizin`; instalados, 2026-11-30)** [D, só o que
  está dito]:
  - `saveKeystonePara(float*, int, int)` só copia 8 floats (4 cantos, x e y) para globais e guarda largura/altura do
    framebuffer.
  - `getKeyStoneMatrix(float*)` tem só 2 `vdiv` e ~50 operações de ponto flutuante, sem laço: parece a conta fechada
    "quadrado unitário → quadrilátero" (homografia) com saída em 16 floats (`gKeyStoneMatrix`) [?, contas não conferidas].
  - A própria lib só lê `persist.display.keystone.alias.{scale,edge,enable}`; os cantos chegam por argumento.
- **Quem lê as props de canto:** `libsurfaceflinger.so`. `keystone_ltx` é referenciada por duas funções de `SurfaceFlinger`
  (`0xb2a66`, `0xb33be`) e `persist.sys.projection` por `GLESRenderEngine::setViewportAndProjection` (`0x11a9e6`).
  Isso liga o **editor manual** (que só escreve `display.keystone_*`) ao SurfaceFlinger sem passar pelo `PhoneWindowManager`,
  e explica por que aplica ao vivo sem broadcast [?, como o SF percebe a mudança — polling ou código 1050 — não lido].
- **Decompilado com Ghidra 12.2 (2026-11-30)** [D]: `0xb25d0` e `0xb33be` são as **duas variantes do construtor de
  `SurfaceFlinger`** (mesmo código). Cada uma lê as 8 props `persist.display.keystone_*` com
  `property_get(nome, buf, padrão)` → `atof` → **× 0,001** → `float` nos campos `this+0x45c … this+0x478`. A constante é
  `0x3F50624DD2F1A9FC` = 0,001 (lida do pool de literais). Ou seja, **o valor da prop é em milésimos da tela**:
  `keystone_ltx=216` → 0,216. Reset do editor (0) = quadro cheio. Esse trecho roda na construção do SurfaceFlinger, não a cada
  mudança.
- **Código de transação 1050 de `SurfaceFlinger::onTransact`** [D, `case` criado à mão no Ghidra; ver "Como reproduzir"]:
  1. `onTransact` (`0xc6078`) tem `tbh` para os códigos 1 a 50 e, depois de uma checagem de permissão, outro `tbh` de **102
     casos com base 1000** (tabela em `0xc61a2`). O índice 50 (código **1050**) vai para o bloco `0xc6420`.
  2. O bloco lê **8 floats do Parcel** (um helper em `0x153d80`, parece `Parcel::readFloat` [?]), loga `SF read float:%5f` e
     grava nos campos `this+0x45c … this+0x478`, os mesmos que o construtor preenche das props.
  3. Em seguida faz `sprintf` + **`property_set`** nas 8 props `persist.display.keystone_{lbx,lby,ltx,lty,rtx,rty,rbx,rby}` e
     ainda em `persist.sys.keystone_vaf` (nomes resolvidos pelo literal de cada chamada).
  Consequência: **o SurfaceFlinger é quem grava `display.keystone_*`**, não o app. O editor manual só manda os 8 floats por
  Binder; isso explica por que só essas props mudam, sem broadcast nem `PhoneWindowManager`, e por que aplica ao vivo.
  Fora dos códigos 1000 a 1100 o `onTransact` repassa ao helper em `0x153d40`, provavelmente a classe base [?].
- **Remetente do 1050 [D, `decompilado/HotackSettings`, `com/htc/util/h.java`]:** o próprio app de Configurações (não `DisplayPQManager`).
  `h.c()` e `h.d(boolean)` fazem `ServiceManager.getService("SurfaceFlinger")`, `writeInterfaceToken("android.ui.ISurfaceComposer")`,
  8× `writeFloat(valor * 0.001)` e `transact(1050, parcel, null, 0)`. Os `valor` são inteiros em **milésimos da tela** (pixel×1000/1920 em X,
  ×1000/1080 em Y; `h.t()` faz a conversão) e a **ordem dos 8 floats** é: `lbx, lby, ltx, lty, rtx, rty, rbx, rby`
  (campos `f,g,j,k,l,m,h,i`). Isso confirma o `×0.001` do lado do SF (props `persist.display.keystone_*` guardam o inteiro).
  - `h.y(i, canto)` (editor manual): limita o deslocamento (máx. 500 = metade da tela por eixo) e chama `c()`.
  - **`ScreenZoomActivity` também passa pelo 1050:** `h.d(true/false)`. `h.d(false)` só grava `persist.sys.zoom.value` com os mesmos 8 inteiros
    separados por vírgula (**o valor do zoom é a lista dos 4 cantos**, não um escalar); `h.d(true)` também envia ao SF. Com `persist.sys.camok=1`,
    o zoom reescala os cantos do keystone via `util/m.a(...)` (usa `zoom_scale`, `zoom_scale_old`); senão grava só `persist.vendor.overscan.main`.
  - `h.v()` zera os 8 valores (reset do editor); `h.s()` lê as props para os campos.
- **`libPxScale.so` (`PxScale.getpxRatioxy`) [D, Ghidra; `adb pull /product/app/HotackSettingsT08_QZ/lib/arm/libPxScale.so`]:** 13 KB, ARM32,
  duas funções reais: `ratio_tra_point(int*,int*,int*,int,int,float,int,int)` (0xaa0) e `jz_para` (0x840). É matemática pura, sem GPU:
  - `jz_para` monta e resolve um **sistema linear 8×8** (Gauss-Jordan com pivô parcial; aborta se o pivô for ~0) = os 8 coeficientes de uma
    **homografia** que leva 4 pontos de origem a 4 de destino. Aplicação em `ratio_tra_point`: `x' = (a·x + b·y + c) / (g·x + h·y + 1)`, idem `y'`.
  - `ratio_tra_point` recebe os 4 cantos atuais do keystone (X[4], Y[4], em pixels de 1920×1080), os modos de proporção **antigo e novo**
    (`zoom_scale_old`/`zoom_scale`: 0 = 16:9, 1 = 16:10, 2 = 4:3; constantes 9/16, 10/16 e 3/4 no código) e a altura/largura do painel. Monta o retângulo
    ideal de cada proporção centrado na tela (letterbox), calcula a homografia entre o retângulo antigo e o quadrilátero atual e a aplica ao
    retângulo da proporção nova. Devolve 8 inteiros (Y invertido: `H − y`) e `[8] = 1` se resolveu; escreve os cantos no logcat (tag via `__android_log_print`).
  - Então **`zoom_scale` na tela de zoom é a proporção de tela (16:9 / 16:10 / 4:3), não a ampliação**; o keystone é reajustado ao trocar de proporção.
    **O `float` (zoom×0,01) [D, desmontagem Thumb]:** é carregado em `s16` e, no laço final, **cada coordenada do retângulo de destino (proporção nova, já centrado na tela) é multiplicada por ele** (`vmul.f32 s0,s0,s16`, depois `vcvt.s32.f32`) antes de passar pela homografia; o decompilador do Ghidra tinha trocado esse parâmetro por um inteiro. Logo o resultado é: **quadrilátero = homografia(retângulo da proporção nova × fator de zoom)**, onde a homografia leva o retângulo da proporção antiga ao keystone atual. O fator vem de `overscan` (80–100 → 0,80–1,00) em `ScreenZoomActivity.E`.
- **`getKeyStoneMatrix(float* oito)` em `libkeystone.so` [D, Ghidra; 0x31e8, 0x470 bytes]:** devolve uma **matriz 4×4** (16 floats) a partir dos 8 floats
  (milésimos/1000, ou seja frações da tela). Passos:
  1. **Cache:** se os 8 floats forem iguais (`memcmp` de 0x20 bytes) aos da chamada anterior, devolve a matriz guardada (`gKeyStoneMatrix`).
  2. **Para NDC:** cada par vira coordenada de -1 a 1. Em X: `2v-1` ou `1-2v`; em Y: `2v-1` ou `1-2v`, conforme o canto
     (o X dos dois cantos da direita é invertido, ou seja, o valor é um **recuo a partir da borda** da tela). Qualquer coordenada fora de
     [-1, 1] gera log (`__android_log_print`) e **devolve a matriz guardada anterior** (valor inválido não deforma a tela).
  3. **Homografia unitária→quadrilátero:** com os 4 pontos calcula `g` e `h` (denominador projetivo) por determinantes 2×2
     (fórmula clássica de quadrado→quadrilátero), monta a 4×4 (`a b 0 g / d e 0 h / 0 0 1 0 / c f 0 1` [?]) e multiplica por duas matrizes
     constantes (translação/escala 0,5 de [-1,1]↔[0,1]) via a função auxiliar `0x13658` (produto 4×4 [?]). O resultado é salvo em `gKeyStoneMatrix`.
  4. `saveKeystonePara(float* oito, int largura, int altura)` só copia os 8 floats e o tamanho do framebuffer e escreve no log.
  Implicação: **keystone = uma homografia 4×4 aplicada na passada de GPU** (`render_frame`), com valores inválidos ignorados. Para reproduzir
  num Android custom basta calcular essa homografia dos 4 cantos e aplicá-la ao quad final. A associação exata dos pares aos nomes `lb/lt/rt/rb`
  das props pode estar trocada em relação à geometria [?].
- **`persist.sys.keystone_vaf` [D, literais do final do `case` 1050 resolvidos com a tabela PT_LOAD]:** depois de gravar as 8 props, o SF faz
  `property_get("persist.sys.keystone_vaf", "0")`. Se o valor for exatamente `"1"`: loga em nível erro (tag `SurfaceFlinger`) a mensagem
  `"SF read  persist.sys.keystone_vafaa"`, **força 4 redesenhos** (4× `MessageQueue::refresh` com `usleep(0x6a4)` ≈ 1,7 ms entre eles, marcando o
  flag de "precisa recompor" do SF) e depois **regrava a mesma prop** com o resultado de um `sprintf` de buffer zerado (provavelmente `"0"` ou vazio
  [?]), ou seja, é uma **flag de pedido único**: quem pôr `1` faz o próximo keystone repintar a tela à força e o SF a limpa. Nenhum app do
  aparelho (Settings, services.jar) grava essa prop [S: busca no decompilado sem ocorrências]; `getprop` no aparelho não a mostra (nunca setada).
  O significado do nome "vaf" não é conhecido. Não confunda com `persist.sys.vafocus`/`hotack.vaf.runEnable`
  (autofoco, outra coisa).
- **Formato do `sprintf` do 1050 [D, desmontagem Thumb]:** cada prop é `__sprintf_chk(buf, 0, 92, "%d", (int)(float × 1000.0))` e depois `property_set`: o float é multiplicado por **1000,0** e convertido a **inteiro com truncamento** (`vcvt.s32.f32`), grava-se `"%d"`. Logo `persist.display.keystone_*` guarda milésimos inteiros; valores como 0,2195 viram `219`. O Settings manda `inteiro×0,001` e o SF devolve `×1000` (ida e volta com truncamento, daí o `219` do log em vez de `220`).

Implicação para o custom: a deformação é **código de GPU num `libkeystone.so` do vendor linkado ao SurfaceFlinger**. Replicar
= obter/reescrever essa lib (a matemática de homografia é pequena e padrão) e religar no `RenderEngine` do SurfaceFlinger do
Android 11. É um patch de AOSP, não de app.

## Apps de streaming: quem instalou e se são versões de TV [V]
`installerPackageName` do `dumpsys package`; "leanback" = declara `LEANBACK_LAUNCHER`.

| Pacote | Origem | Leanback | Observação |
|---|---|---|---|
| `com.netflix.mediaclient` 8.121.2 | **sem instalador registrado** (sideload/adb/pré-carga) | **não** | APK mobile, só `LAUNCHER` |
| `com.google.android.youtube.tv` 2.12.08 | sem instalador registrado | sim | `targetSdk=29` |
| `com.disney.disneyplus` 3.7.1 (2024-09) | `com.htc.storeos` (loja do fabricante) | sim | |
| `com.amazon.amazonvideo.livingroom` 6.24.4 | `com.htc.storeos` | sim | |
| `com.hbo.hbonow` | pré-instalado em `/oem/app/` | sim | |
| `com.wbd.stream` | Play Store | sim | |
| `tv.pluto.android` 5.47.1-leanback | Play Store | sim | |
| `org.xbmc.kodi`, `org.courville.nova` | Play Store (cópia `/oem/app/` por baixo) | sim | |
| `cm.aptoidetv.pt` 5.1.2 | pré-instalado em `/oem/app/` | sim | `targetSdk=27` |

Conclusão: o Netflix é a única exceção sem leanback e não passou pela Play Store; os demais são de TV. Disney+ e Prime Video
chegam por loja do fabricante, mas são builds de TV. A Play Store de TV (36.2.11) só é instalador de Kodi, Nova, WBD e Pluto.

## Observação guiada (2026-11-29/30, `Settings > Projection setting`) [V]
Feita com `scripts/observar.sh` em segundo plano, marcas gravadas à mão em `marcas.txt` (logs em `logs/`, fora do git). O menu
tem três itens: **Screen Zoom**, **Projection Mode** e **Keystone Correction**. Os horários das marcas atrasam em relação ao
evento; vale o horário do log.

**Foco:** é **manual** (anel de rotação no projetor). Não passa pelo Android; `motor_ctr`/`persist.sys.vafocus` provavelmente
são de outra variante [?].

**Screen Zoom** — cada passo muda `persist.vendor.overscan.main` em +1 (80 → 100 no máximo, em saltos maiores se a tecla fica
pressionada) e `persist.sys.zoom.value` cai de ~167 para 0. Os 4 cantos `persist.sys.keystone.*`/`persist.hisi.keystone.*`
e `persist.display.keystone_*` são recalculados; o log mostra o broadcast `android.intent.hotack_keystone`, o recálculo no
`PhoneWindowManager` (`duy`, `TP:`, `efect_tp_correct`) e `keystone.set.floatview`. Voltar ao mínimo restaura exatamente os
valores iniciais. Zoom é digital (overscan + keystone), sem lente [?].

**Projection Mode** — modal com 4 opções, gravadas em `persist.sys.panelvalue` e no sysfs `cur_panelvalue`; o
`PhoneWindowManager` recebe o mesmo número como `mirror` e `currentvalue`:

| Opção | `panelvalue` | Imagem |
|---|---|---|
| Rotate Front | 0 | normal |
| Rotate Rear | 1 | espelhada |
| Rotate Ceiling | 2 | invertida (180°) |
| Rotate Rear Ceiling | 3 | espelhada e invertida |

Bit 0 = espelhamento, bit 1 = inversão vertical.

**Keystone Correction** — modal com *Auto* On/Off e *Initial angle correction*; com Auto Off aparece *Manual Down Keystone
correction*.
- **Sensor:** `stk83xx` é, na verdade, o acelerômetro **STK8BA53** (`chipinfo`), 3 eixos; não detecta obstrução. Leitura
  bruta em `value` (x,y,z); `cur_angle` é a inclinação em graus (`duy` no log do `PhoneWindowManager`).
- **Auto On** (`persist.sys.tpryauto=1`): o keystone acompanha a inclinação em tempo real e reescreve todas as props de
  canto. Ligar o Auto de novo reconstrói os valores, descartando ajustes manuais e resets.
- **Initial angle correction** (OK no aviso "Place the device on the horizontal plane…"): chama `PrjScreen.set_angle_offset()`
  (reflexão em `com/htc/util/l.java`; corpo no `framework.jar`, não lido). Efeito observado: `cur_angle` e
  `persist.sys.keystoneAngle` vão a 0 e o sysfs `angle_set` passa a guardar o ângulo bruto do momento (12 → 31 com o aparelho
  levantado; → 4 nivelado). `offset` do hardware ficou `0x0 0x0 0x0`. **O valor original de fábrica (`angle_set=12`) foi
  perdido**; só está no snapshot local. Refazer a calibração nivelada sobrescreve o valor, sem voltar ao de fábrica.
- **Manual Down Keystone correction** (Auto Off): editor de 4 cantos; os números na tela são exatamente
  `persist.display.keystone_{lt,rt,lb,rb}{x,y}`. OK escolhe o canto, setas ajustam em passos de +1 (Direita soma no x,
  Baixo soma no y), Return sai sem aplicar nada extra, OK longo zera os 8 valores. Aplica ao vivo, mas **só escreve
  `persist.display.keystone_*`**: não mexe em `sys.keystone.*`/`hisi.keystone.*` e não dispara o broadcast nem o recálculo
  do `PhoneWindowManager`. Quem consome esse caminho é desconhecido [?] (pista para a análise do código nativo).
- Valores em `display.keystone_*` são deslocamentos a partir do retângulo cheio (reset = 0) [?].

**Não observado:** keystone horizontal separado (o menu não oferece), inclinação lateral, quem lê `display.keystone_*`.

## Como reproduzir: método, o que fazer e o que evitar
Pensado para quem for repetir o estudo em outro HY300 (build `UI_Veng.projector.20241211.154238`). Leitura é segura; as
gravações estão marcadas.

**1. Conectar por ADB sobre rede**
- Ativar a depuração por rede no projetor; `adb connect <ip>:5555`. O IP vem por DHCP e muda após reiniciar. Sem saber o
  IP: `ip neigh` e testar a porta 5555 em cada vizinho (`bash -c 'echo > /dev/tcp/<ip>/5555'`).
- **Não** gravar o IP em script ou documento (o `scripts/observar.sh` exige `ip:porta` ou `HY300_ADB`).

**2. Observar enquanto se mexe no menu (`scripts/observar.sh`)**
- Faça: rodar em segundo plano e gravar as marcas à mão, no mesmo formato do script:
  `echo "$(date +%H:%M:%S.%N | cut -c1-12) [MARCA] texto" >> logs/<pasta>/marcas.txt`. As marcas só entram pelo teclado se o script
  rodar num terminal interativo.
- Faça: pedir ao operador **um passo por vez** e esperar 2 a 3 s; avisar **antes** de mexer. A marca sempre atrasa; vale o
  horário do log, não o da mensagem.
- Faça: filtrar o ruído (`AliveAppName`, `LastAppTime`, `top_app`, `iorapd`, `cur_angle` em repouso oscila entre 19 e 20).
- Cuidado: o relógio do `logcat` do aparelho está 3 h atrás do relógio do PC; `mudancas-props.txt` usa o do PC.
- Cuidado: comparar horários com `awk '$1>"HH:MM"'` falha na virada da meia-noite.
- **Não** usar `pkill -f scripts/observar.sh` a partir do mesmo shell: o padrão casa com a própria linha de comando e derruba o
  shell. Parar pelo id da tarefa ou por `kill <pid>`.
- No `zsh`, `A="adb -s ip"; $A shell …` não divide a string: usar array `A=(adb -s ip:5555)` e `"${A[@]}"`.

**3. Ler o sensor (sysfs)**
- Faça: só `cat` de `cur_angle`, `cur_panelvalue`, `offset`, `angle_add_sub`, `angle_set`, `value`, `direction`, `range`,
  `chipinfo`.
- **Não** ler nem escrever `cali`, `selftest`, `sc7a20_reset`, `send`, `recv`, `fifo`, `allreg`: nomes de teste ou de reset e não
  sei o efeito de ler.

**4. Ações que gravam no aparelho (decidir antes)**
- *Initial angle correction* grava `angle_set` e zera `cur_angle`. Tire antes `getprop | sort` e um `cat` dos atributos do sensor.
  O valor de fábrica não volta (o botão grava o ângulo do momento). **Faça com o aparelho realmente nivelado.**
- *Editor manual de cantos*: ajuste +1 e reset mexem só em `display.keystone_*` e são **descartados** ao ligar o Auto.
- Zoom e modo de projeção são reversíveis (valores iniciais voltam exatos).

**5. Disassembly e decompilação do código nativo**
- Puxar com `adb pull /system/lib/libsurfaceflinger.so` e `libkeystone.so` para `nativo/` (fora do git).
- `rizin` e `arm-linux-gnu-objdump -M force-thumb` (pacote `binutils-arm-linux-gnu`) bastam para ler funções pequenas
  (`libkeystone.so`). Em Thumb, usar `rizin -b 16`. No `rizin` **não existe `pdc`**; e em binário stripped os nomes de função do
  `rizin` são palpite (blocos de PLT aparecem como `sprintf…`).
- Para xrefs: `s <endereço da string>; axt` (o `axt` precisa de *seek*). A leitura de constantes `double` do pool de literais só
  funciona por endereço virtual no `rizin` (`px 16 @ addr`); o endereço de arquivo **não** é igual ao virtual neste ELF.
- Para decompilar: Ghidra 12.2 (`https://github.com/NationalSecurityAgency/ghidra/releases`), **conferir o SHA-256** do release e
  instalar o **JDK** (`sudo dnf install java-25-openjdk-devel`). Só o JRE falha com "Unable to prompt user for JDK path, no TTY".
- Importar uma vez (cerca de 3 min para 1,5 MB):
  `analyzeHeadless tools/ghidra-proj sf -import nativo/libsurfaceflinger.so -overwrite`; depois, por consulta:
  `analyzeHeadless tools/ghidra-proj sf -process libsurfaceflinger.so -noanalysis -readOnly -scriptPath scripts/ghidra -postScript
  DecompileAt.java 0xb25d0 0xb33be`. O script soma a base da imagem do Ghidra (0x10000) ao endereço do `rizin`/`readelf`.
- Limite conhecido: o Ghidra **não resolve a tabela de saltos** do `SurfaceFlinger::onTransact`: a função sai com 16 bytes e os
  `case` ficam sem função. Solução que funcionou, em três passos:
  1. No `rizin`, achar o `tbh [pc, r0, lsl 1]` e decodificar a tabela: cada entrada é um halfword `e`, e o alvo é
     `endereço_após_o_tbh + 2*e`. `s <bloco>; axt` mostra a tabela que referencia um bloco (`switch table (102 cases)`). Para o
     código de transação, índice + base do `sub r0, rN, 0x3e8`.
  2. Criar a função no bloco: `scripts/ghidra/CreateFunctionAt.java 0xc6420` (força `TMode=1`, desmonta, cria e **salva** no
     projeto; rodar sem `-readOnly`).
  3. Decompilar com `DecompileAt.java`. O bloco compartilha o *stack frame* de `onTransact`, então saem `unaff_r8`/`in_stack_*`
     (r8 é o `this`) e os literais ficam como `_DAT_… + const`: resolver o endereço do texto lendo o literal e somando a
     constante (menos a base 0x10000), mapeando virtual → arquivo pelos `PT_LOAD`.
- REA (`morluto/rea`, npm `rea-agents`) é só um orquestrador MCP: usa Ghidra/IDA/Hopper como motor. Não foi instalado.

## Backup do firmware pelo ADB, sem root nem FEL (2026-11-30) [V]
- **Achado:** neste firmware (`ro.debuggable=0`, `ro.secure=1`) o usuário `shell` **lê o disco inteiro**: `/dev/block/mmcblk0` tem modo `666`
  (`u:r:shell:s0` consegue ler; label `root_block_device`). Os nós das partições (`by-name/*`, `mapper/*`) são `root` 0600 e **não** são legíveis.
  Qualquer app com acesso equivalente ao disco poderia ler o eMMC e, por ser modo 666, possivelmente escrevê-lo; **não testei escrita**. É um achado de segurança do firmware.
- **Layout (GPT, 25 partições, A/B, slot ativo `_b`, `system`/`vendor`/`product` dentro de `super`):** `bootloader_a/b`, `env_a/b`, `boot_a/b`,
  `vendor_boot_a/b`, `super` (2 GiB), `misc`, `vbmeta*`, `frp`, `empty`, `metadata`, `private`, `dtbo_a/b`, `media_data`, `Reserve0`, `UDISK` (userdata).
  A área antes da 1ª partição (setores 0–73727, 36 MiB) contém **`boot0` (`eGON.BT0`) e o U-Boot**, e também é legível por esse caminho (antes eu supunha que só sairia por FEL).
- **Feito:** `scripts/backup-emmc.sh <ip:5555> <pasta>` lê o GPT e grava `head.img` + 23 partições (≈2,4 GiB), **sem `UDISK` e sem `media_data`** (dados pessoais),
  conferindo SHA-256 aparelho × PC; `SHA256SUMS` com 24 hashes (reconferido com `sha256sum -c`: 24 OK). Sanidade: `eGON.BT0` em 0x2000 de `head.img`,
  `boot_b` começa com `ANDROID!`, `super` com a magia LP `0x616c4467`. Pasta `backup/` fora do git.
- **Armadilhas:** o `adb` dentro de `while read` consome o `stdin` do laço (usar `</dev/null`); `adb exec-out` de partições grandes **travou** a ~1 GiB
  (por isso blocos de 64 MiB com `timeout` e repetição); `sha256sum -c` em locale pt imprime "SUCESSO", use `LC_ALL=C`.
- **Limites:** é um backup do **conteúdo**, não um `update.img` de PhoenixSuit; restaurar exige FEL/ferramenta de gravação. O GPT de backup (final do disco) e `UDISK` ficaram de fora.

## Avaliação de outro repositório: `shift/sun50iw12p1-research` (lido em 2026-11-30) [S]
Repo público ("sun50iw12p1-research", 127 commits, 44 estrelas, 7 forks, 5 issues abertas; README: "Phase VIII Completed (October 2025)"; sem arquivo de licença visível).
**Como foi lido:** só as páginas e os `.md` pelo texto (índice de `docs/`, `USING_H713_FEL_MODE.md`, `FEL_BACKUP_IMPLEMENTATION_SUMMARY.md`,
`docs/PHOENIXSUIT_FEL_PROTOCOL_ANALYSIS.md`, `docs/HARDWARE_CALIBRATION_DATA_EXTRACTION_ANALYSIS.md`, `full_dump/`). **Nada foi baixado, compilado nem executado**, e não
li os cerca de 90 outros documentos. O resumo abaixo é a leitura de um agente auxiliar sobre esses textos, **não verificado em hardware por mim**. Quem usar este repo como
referência deve conferir por conta própria.
- **Objetivo do repo:** portar **Linux mainline** para o H713 (device tree, U-Boot, módulos, WiFi AIC8800, GPU Mali, NixOS/Kodi) no HY300. É complementar a este projeto, que estuda o **Android de fábrica**
  (SurfaceFlinger, `libkeystone.so`, Settings, `services.jar`). Nos nomes de arquivo **não** aparecem SurfaceFlinger, `libkeystone`, `tvserver` nem `persist.*`.
- **FEL (modo de recuperação da ROM de boot):** o aparelho em FEL enumera como USB `1f3a:efe8` (`lsusb | grep 1f3a:efe8`), e esta é a **única coisa que o próprio repo marca como verificada**.
  - **Como entrar:** o doc diz só "segure o botão FEL (se houver)", sem indicar onde fica nem a sequência; conselhos genéricos (porta USB 2.0, sem hub, trocar o cabo).
    Pelo nosso `DEBLOAT.md`, a recuperação por flash usa o botão sob a HDMI + cabo USB-A↔USB-A [relato, não testado aqui].
  - **Ferramenta:** um `sunxi-tools` **modificado** para H713 (`sunxi-fel-h713-fixed`, `sunxi-tools-h713-support.patch`). O doc afirma que o `sunxi-fel` original falha, mas **não** demonstra que o modificado funcione.
  - **Comandos citados:** `sunxi-fel-h713 version|sid`, `spl u-boot-sunxi-with-spl.bin`, `read 0x20000 0x100 sram-test.bin`, `read 0x40000000 0x100000 dram-test.bin` e
    `read 0x0 0x1000000 emmc-backup-16M.bin` (leitura de eMMC por FEL). As fases de leitura de memória, upload de U-Boot e backup estão marcadas como **"Untested"** no próprio doc.
  - **Contradição no próprio repo:** a seção de 11/10/2025 do `FEL_BACKUP_IMPLEMENTATION_SUMMARY.md` diz que o FEL fica **inacessível** (o aparelho trava cerca de 300 ms depois de qualquer abertura via libusb, mesmo
    com o `sunxi-fel` original e com `lsusb -v`) e que o eMMC **não** é alcançável por FEL. Isso contradiz o comando `read 0x0 ... emmc-backup-16M.bin` e as afirmações anteriores de que os scripts
    (`tools/hy300-fel-backup.sh`, `hy300-fel-quick.sh`) foram testados e de que o FEL é "somente leitura / não brica". **Trate essas garantias como não comprovadas.**
  - **Inconsistências:** SRAM em `0x20000` num doc e SRAM A2 em `0x104000` em outro; nenhum procedimento de inicialização de DRAM (leituras em `0x40000000` aparecem só como "se acessível").
  - **`full_dump/` não contém dump nenhum:** só `soc_info.txt` (319 bytes), que é o log de uma execução que falhou (`./sunxi-fel-h713: No such file or directory`, 3 tentativas). Os "boot0.bin de 32768 bytes",
    "região de U-Boot de 1 MB" e arquivo de checksums que o resumo cita **não existem** na pasta lida.
- **`HARDWARE_CALIBRATION_DATA_EXTRACTION_ANALYSIS.md`:** é um **plano**, com todas as caixas de sucesso por marcar. Não cita partição, arquivo, propriedade nem o acelerômetro. Só menciona `database.TSE`
  (banco de calibração do firmware do co-processador MIPS) e lista como "a extrair" matrizes de keystone, tabelas de passo de motor e calibração de temperatura, procurando em `super.img.extracted`.
  **Nada ali substitui o que levantamos aqui** (propriedades `persist.*`, `angle_set` no sensor STK8BA53, transação 1050).
- **`PHOENIXSUIT_FEL_PROTOCOL_ANALYSIS.md`:** hipótese; a própria confiança declarada é de 30% (casamento com `0x1860`) e 60% (abordagem FES). A tabela de comparação ("dispara em transferências grandes") é especulação.
- **Datas:** os docs de FEL são de outubro de 2025, cerca de um ano antes desta leitura.
- **Rota Android que o repo cita (`dd if=/dev/block/mmcblk0 ...`):** é a mesma que usamos com sucesso (seção "Backup do firmware pelo ADB"), e nós a completamos (GPT, hash aparelho×PC, `boot0`/U-Boot da área antes da 1ª partição).
- **Conclusão prática:** para **backup**, o caminho por ADB já cobre o conteúdo do eMMC (menos `UDISK` e `media_data`) e **não** exige FEL. FEL só entraria para **restaurar um brick** ou ler algo que o Android esconde, e
  a evidência pública para o H713 é fraca e contraditória (o próprio autor relata travamento). **Não execute binários desse repo sem revisar o código**, e não conte com ele como garantia de recuperação.

## Diagnóstico: login do Google / Play Store em loop (2026-11-30) [V = log, D = recursos lidos, ? = hipótese]
**Sintoma:** a Play Store pedia login, passava pela verificação em duas etapas e voltava a pedir login. **Estado ao fim:** conta registrada (1), Play Store aberta e **download/instalação funcionaram** (`com.alphainventor.filemanager` 3.8.5, instalador `com.android.vending`, ~7 s, sem `BadAuthentication` nem `FATAL` na janela).
Método: só leitura (`dumpsys account|package|webviewupdate|meminfo`, `logcat -d` e um filtro ao vivo; e-mails e identificadores de conta **não** foram copiados para o repo).
- **Versões [V]:** GMS `21.48.57 (150400-424705839)` (dez/2021, `versionCode 214857037`, `minSdk 30`, app de sistema em `/system/priv-app/PrebuiltGmsCore`, ~110 MB);
  Play Store `36.2.11-23` (`/system/priv-app/PlayStoreTv`; **não sei datá-la**: as datas de instalação do aparelho estão zeradas em 2008); GSF 11; WebView `com.android.webview 83.0.4103.120` (2020).
  Hora, fuso (`America/Costa_Rica`, `auto_time=1`) e rede (ping a `8.8.8.8` e a `accounts.google.com`) estavam normais. Android 11 (SDK 30), userspace `armeabi-v7a`.
- **Sintomas no log [V]:** `GetToken failed with status code: BadAuthentication` → `UserRecoverableAuthException`, repetido a cada ~1 min com a conta presa numa sessão `updateCredentials` para o escopo da Play Store.
  O processo Chromium que o GMS usa na tela de login/2FA (`org.chromium.content.app.SandboxedProcessService`, do `com.android.webview`) teve "Renderer process crash detected (code -1)" em duas tentativas
  (19:22:11 e 19:23:43), junto de `tile memory limits exceeded`, e o `lowmemorykiller` matou o `webview_service` (19:20:39). Nesse aparelho de ~960 MB o YouTube TV sozinho usa ~243 MB (ver seção de memória do `DEBLOAT.md`).
- **Causa provável de um crash do GMS [D+V]:** logo depois de "the accounts changed" (19:28:28) o GMS morre (`FATAL EXCEPTION`, 19:28:31; de novo às 19:36:38) em `com.google.android.gms.auth.frp.FrpUpdateIntentOperation`:
  `UnsupportedOperationException: The persistent data block service is not supported on this device`, vindo de `DevicePolicyManager.getFactoryResetProtectionPolicy` → `DevicePolicyManagerService.getFrpManagementAgentUidOrThrow`.
  O serviço `persistent_data_block` **existe** (`service list`), `ro.frp.pst=/dev/block/by-name/frp` está definido e a partição `frp` existe, **mas** o recurso `config_persistentDataPackageName` está **vazio** no `framework-res.apk` da ROM
  (`<string name="config_persistentDataPackageName" />`) e nem o overlay `framework-res__auto_generated_rro_product.apk` nem o de vendor o definem. Sem dono configurado (numa ROM certificada seria `com.google.android.gms`), o sistema responde "não suportado" e o GMS cai toda vez que atualiza o FRP após mudança de conta.
  **Hipótese [?]:** esse crash derruba o fluxo de login em andamento e explica o ciclo. Não está provado: o login acabou se firmando mesmo com o crash ainda ocorrendo, e eu não sei dizer qual das ações do dono (fechar o YouTube, escolher outro método de 2FA, limpar os dados da Play Store às 19:32) foi decisiva.
- **Outro defeito [D+V]:** em Settings > Contas, "Adicionar conta" **cai** (`com.android.tv.settings.accounts.AddAccountWithTypeActivity`, `ActivityNotFoundException` para a ação `com.google.android.gms.common.account.CHOOSE_ACCOUNT_TYPE`). O login só funciona pela própria Play Store.
- **WebView não atualizável [D]:** `config_webview_packages.xml` do `framework-res.apk` lista **só** `com.android.webview`. Instalar o "Android System WebView" do Google ou o Chrome não serviria (o sistema não os usaria); atualizar o `com.android.webview` exigiria um APK assinado com a chave da ROM. Overlays em `/product/overlay` e `/vendor/overlay` não foram inspecionados além dos dois de `framework-res`.
- **Atualizar o GMS [?, não feito]:** tecnicamente viável por `adb install -r` de um APK do Google com `versionCode` maior e variante `armeabi-v7a`/Android 11 (instala por cima, em `/data`; `adb uninstall com.google.android.gms` volta ao de fábrica). Pode vir como pacote "split" (`install-multiple`) e um GMS atual é mais pesado para 1 GB de RAM. Verificar certificado antes. Não foi tentado.
- **Correção de fundo [?, não feita]:** um overlay de recurso `android` com `config_persistentDataPackageName=com.google.android.gms`, instalado fora do sistema só com a chave da plataforma (que aqui é a chave de teste pública do AOSP, ver `DEBLOAT.md`), com reinício. **Risco alto** (o aparelho pode não subir e a restauração exigiria FEL ou ferramenta de gravação); com o login funcionando, **não recomendado agora**.
- **O que não ajuda:** Termux (roda como app comum, enxerga menos que o `adb shell`; só serviria para rodar comandos no próprio aparelho). Teclado físico só facilita digitar senha e código.

## `tvserver` e o modo de projeção (Ghidra, 2026-11-30) [D = código lido, V = observado, ? = hipótese]
Binários puxados com `adb pull` para `nativo/tvserver/` (ignorado pelo git): `/vendor/bin/hw/tvserver` (128 KB, ARM32, HIDL `vendor.aw.homlet.tvsystem.tvserver@1.0::ITvServer`, roda como `root`, classe `early_hal`),
`libtvpq.so`, `libvideo.so` (`/vendor/lib`), `libhaldisplay.so`, `libhalcpucomm.so`, `libsst.so` (`/system/lib`) e `vendor.aw.homlet.tvsystem.tvserver@1.0.so`. Scripts novos: `scripts/ghidra/DecompileByName.java` (decompila por nome/substring).
- **O `tvserver` em si é só um invólucro HIDL**; a lógica está nas bibliotecas. Cadeia do modo de projeção [D]:
  1. `PanelControl::doSetLvdsMirrorMode(int pedido, int* saida)` (`libtvpq.so`) combina o **estado atual** (campo em `this+0x2c`) com o **pedido** e produz um código de espelhamento 0–3 (grava em `*saida`).
  2. Esse código vai a `THal_Vp_Wce_SetMirrorMode(modo)` (`libhaldisplay.so`, `thal_display_wce.c`), que monta uma mensagem (comando = 1, argumento = modo) e a envia por
     **`Trid_Util_CPUComm_Call("THal_Vp_Wce_SetMirrorMode", ...)`** (`libhalcpucomm.so`, dispositivo **`/dev/cpu_comm`**) a um **co-processador MIPS** que trata do vídeo. Quem espelha o vídeo é o MIPS, não o Android.
  3. `PanelControl::doSetLvdsOSDVMirror(bool)` espelha **verticalmente o OSD/UI** pela GPU 2D: abre **`/dev/ge2d`** e faz `ioctl(fd, 0x4640, {0, ligar})` e `{1, ligar}`. O booleano é verdadeiro quando o código de espelhamento é **2 ou 3** (bit vertical).
- **Tabela de estado do `doSetLvdsMirrorMode`** [D, transcrita do decompilado; coluna = estado atual, linha = pedido → saída]:

  | estado \ pedido | 0 | 1 | 2 | 3 |
  |---|---|---|---|---|
  | 0 | 0 | 1 | 3 | 2 |
  | 1 | 1 | 0 | 2 | 3 |
  | 2 | 2 | 3 | 1 | 0 |
  | 3 | 3 | 2 | 0 | 1 |

  Pedido 0 = "sem mudança"; é um grupo de ordem 4 (cada pedido é uma transformação, não um valor absoluto). **Interpretação [?]:** bit 0 = espelho horizontal, bit 1 = espelho vertical; os pedidos 2 e 3 têm os rótulos
  trocados em relação ao código de saída. Ainda **não** liguei isto aos `persist.sys.panelvalue` 0–3 de forma conclusiva.
- **`/Reserve0/panel_config.ini` [V]** (partição `Reserve0`, FAT16 montada em `/Reserve0`, **`rw`, `fmask=0000 dmask=0000`, ou seja, legível e gravável por qualquer app**; o caminho aparece em `libtvpq`): é a configuração do painel:
  `ProjectID=52`, painel **1280×720** (a UI usa 1920×1080), `PanelDualPort=0`, `ColorDepth=8`, `PanelDCLK=62000000`, `PWM canal 5, 40 kHz, padrão 50`, e a chave **`MirrorMode`** (`0` padrão, `1` horizontal, `2` vertical, `3` ambos),
  que `PanelControl::getiniPanelMirrorMode` lê ("iniMirrorMode = %d"). `panel_config111.ini` na mesma pasta é uma cópia de fábrica de outro projeto (`ProjectID=48`, 1920×1080, `MirrorMode=2`, dual port).
  **O arquivo é reescrito pelo sistema:** na cópia do **backup** (mtime 18:31, relógio do aparelho) `MirrorMode=3`; **ao vivo** após o reinício (mtime 19:18, hora do boot) `MirrorMode=0`, com `persist.sys.panelvalue=0`. Eu não sei quem o grava (provavelmente o `tvserver`, ao aplicar o modo) nem por que o valor mudou entre 18:31 e 19:18.
  Também há `.mipsmemblock.ini` (mapa de memória do MIPS: `database.TSE`, `pq_custom.TSE`, `projecttable.TSE`, `ProjectID_0x0034.TSE`, `display.bin`, `dispxml.xml`), ou seja, **os dados de PQ/projeto do MIPS vivem na `Reserve0` e no `/data/vendor/tvconfig/`** (este negado ao `shell`).
- **Quem grava o `MirrorMode` [D, Settings + Ghidra; investigado em 2026-11-30]:** a cadeia completa, do toque no menu até o arquivo:
  1. **Settings** (`com/htc/activity/ProjectionModeActivity.y(int i)`): se `persist.sys.projection.position == 1`, troca `0↔2`; grava `persist.sys.panelvalue = i`; chama `com.softwinner.c.c.c(E_AW_PANEL_CONFIG_MIRROR, i)`, que faz a chamada HIDL **`ITvServer.factorySetPanelValue(PanelConfigType=3, i)`**
     (`PANEL_CONFIG_MIRROR = 3`; a leitura inicial da tela usa `factoryGetPanelValue`). `FactoryResetActivity` chama o mesmo com `0` quando `projection.position == 0`.
  2. **`tvserver`** (root) → `PanelControl::setLvdsConfig(tipo=3, valor=i, salvar=true)` (`libtvpq.so`): no `case 3` chama `doSetLvdsMirrorMode(i, &saida)` (tabela de estados acima), troca o texto da chave e, com `salvar`, chama
     **`PanelControl::saveConfig("PanelSetting", "MirrorMode", saida)`**, ou seja, grava o código de espelhamento **resultante** (não o `panelvalue`) em `[PanelSetting] MirrorMode`.
  3. **`saveConfig` [D, desmontagem Thumb com a PLT resolvida]** (`libtvpq.so`, 0x1995c, 216 bytes): chama `access(...)` (testa se o arquivo existe), cria um `AwIni`, copia as strings e faz **`AwIni::put(secção, chave, long valor)`**, com log; o caminho vem de `getPanelConfigPath()` = **`/Reserve0/panel_config.ini`**. O decompilador do Ghidra falhou nessa função; a leitura saiu da desmontagem.
  4. Os outros tipos de `PanelConfigType` (0 profundidade de cor, 1 mapeamento LVDS, 2 odd/even, 4–6 correntes, 7–9 espalhamento EMC, 10 modo de timing, 16 freq. PWM) passam pelo mesmo `setLvdsConfig` e, se `salvar`, também são gravados no `.ini`: **o `tvserver` pode alterar timing e correntes do painel via HIDL**.
  - **`libmips.so` só LÊ o `.ini`** (`PanelConfigParser::parsePanelSetting` com `iniparser_getint`; escreve o resultado em `/Reserve0/.dispxml.xml` e no sysfs `/sys/class/mips/mipsloader_panelparam` / `/dev/mipsloader`), portanto **não** é o gravador.
  - **Hipótese refinada [D+?] (2026-12-01):** `PanelControl::getiniPanelMirrorMode` lê o `.ini` e grava o valor lido em **`this+0x2c`** (o "estado atual" da tabela); `doSetLvdsMirrorMode` **não** atualiza esse campo e `setLvdsConfig` só regrava o `.ini`. Então **o estado de partida da tabela é o `MirrorMode` do `.ini` quando o `tvserver` iniciou**, e `saida = tabela[estado_do_boot][pedido]`.
    Com estado 0 a tabela dá exatamente o observado no teste guiado (pedidos 0,1,2,3 → códigos 0,1,3,2: normal, espelho, 180° "legível virando a cabeça", espelho+invertido). Se o `.ini` ficou em `3` (por exemplo depois de escolher "Rotate Ceiling" com estado 0 → saída 3) e o `tvserver` reiniciou, o estado de partida passa a ser 3 e o **mesmo pedido** (`panelvalue=2`) produziria `tabela[3][2] = 0`, o que explicaria `3 → 0` no boot das 19:18. Ainda **não** testado.
  - **Experimento, passos 1–5 executados em 2026-12-01 [V]** (dono operou o menu; só li `/Reserve0/panel_config.ini` e `persist.sys.panelvalue`; estado de partida 0): Front `panelvalue=0` → `.ini` 0; Rear `1` → `.ini` **1**; Ceiling `2` → `.ini` **3**; Rear Ceiling `3` → `.ini` **2**; Front `0` → `.ini` **0**. Isso reproduz exatamente a coluna `tabela[0][pedido] = 0,1,3,2`, e o `.ini` é regravado a cada escolha (confirma o gravador). **Passo 6 repetido com registrador no aparelho (2026-12-01) [V/D]:** um laço no aparelho gravou `panelvalue` e `MirrorMode` a cada 0,2 s até o desligamento: ficou em `pv=2`, `.ini`=3 até o fim. No boot seguinte o `tvserver` registrou `iniMirrorMode = 0` (03:01:45), mas o arquivo **não foi tocado**: mtime 03:01:14, anterior ao boot, e valor 3 antes e depois. A mensagem `iniMirrorMode = %d` só é impressa quando a chave `MirrorMode` é encontrada, e o meu emulador do analisador do `getiniPanelMirrorMode` sobre a `Reserve0/panel_config.ini` real devolve **3**; logo o `tvserver` **não leu esse arquivo**. O modelo que cabe: no construtor de `PanelControl` o analisador lê outra cópia, provavelmente o modelo somente leitura `/vendor/etc/tvconfig/panel_config/panel_config.ini`, que tem `MirrorMode      =   0` (diferença de uma linha em relação ao da `Reserve0`; confirmado por `diff`) — **caminho resolvido [D] (2026-12-01):** em `getiniPanelMirrorMode` (0x28d78) o Ghidra resolve o argumento `%s` para `"vendor/etc/tvconfig/panel_config/"` (0x25dde) e o formato do `sprintf` é `"/%spanel_config.ini"` (0x2291d); logo o caminho é **`/vendor/etc/tvconfig/panel_config/panel_config.ini`** (fixo, sem nome de painel), aberto com `open(...,O_RDONLY)` e lido em blocos de 1024 bytes pelo analisador (compara a chave com 11 bytes, `MirrorMode\0`). O resultado vai para `this+0x2c`. A função só tem **um** chamador, o construtor de `PanelControl` (0x286d4), que também lê `getPWMConfig` e `getBootPanelParam`; o construtor roda uma vez, quando o `tvserver` sobe. Já o `initPanelSize` e o construtor referenciam `/Reserve0/panel_config.ini` (dimensões e PWM), e `saveConfig` grava lá. **Ou seja: lê o `MirrorMode` do `vendor` (somente leitura, `0`) e grava na `Reserve0`.** Além disso, `PanelControl::factoryRecoverDefaultConfig` (0x2a580, chamada por `factoryResetAllSettings`, exposta por HIDL como `factoryResetPanelSettings`) **copia todos os arquivos de `/vendor/etc/tvconfig/panel_config/` por cima de `/Reserve0/`**; é um reset de fábrica do painel que traria o `MirrorMode` de volta a 0. **Chamadores [D, investigado em 2026-12-01 no `super.img` do backup, extraído com `lpunpack` + `debugfs`]:** (a) `ITvServer.factoryResetPanelSettings` → `TvServer::factoryResetPanelSettings` (`tvserver`) → `PanelControl::factoryResetAllSettings` → `factoryRecoverDefaultConfig`; (b) **nenhum app, jar ou binário do `system`/`vendor`/`product` chama o método**: as únicas ocorrências do nome são o stub `ITvServer` (em `services.jar`, `DragonBox`, `AwTvVolume`, `softwinner.audio.jar`, `com.softwinner.tv.jar`) e o wrapper `AwTvDisplayManager.factoryResetPanelSettings()` (biblioteca da Softwinner embutida em `CloseDialog_L010.apk` e `com.softwinner.tv.jar`), que ninguém invoca (o `system_ext` não pôde ser lido). Só um cliente HIDL externo (ferramenta de fábrica, `adb`) o acionaria. **Outro caminho que zera o `MirrorMode` [D]:** `/system/etc/init/update_engine.rc` tem `on property:ota.complete_ota_update=true` → `copy /vendor/etc/tvconfig/panel_config/panel_config.ini /Reserve0/panel_config.ini` (além de apagar `audio_config.ini`, `pq_factory_extern.ini` e `tvfactorypq.db`). A propriedade é posta em `true` pelo app `Update` (`AbUpdate`, ao concluir uma atualização A/B, mensagem 115) e o `update_engine` também a menciona (`Merge finished ota.complete_ota_update=`, `CleanupPreviousUpdateAction`). O aparelho usa Virtual A/B (`super` com `system_a-cow`, atributo `updated`): **uma atualização concluída/mesclada num boot sobrescreve o `.ini` da `Reserve0` pelo modelo (`MirrorMode=0`)**. É o melhor candidato ao `3→0` das 19:18 (hora do boot), mas **não verifiquei** que houve uma atualização nem o valor da propriedade naquele boot [?]. Teste futuro: `getprop ota.complete_ota_update` e `logcat | grep -i merge` após um reinício. **Conclusão:** ninguém zera o `.ini` no boot; o estado inicial da tabela é sempre 0 porque vem do modelo do `vendor`, não da `Reserve0`. A leitura `.ini=0` da 1ª tentativa (02:56) não se repetiu e provavelmente foi a escolha do menu feita durante o boot; o `3 → 0` das 19:18 fica sem explicação [?]. Consequência a testar: após reiniciar com `.ini`=3, o hardware (MIPS lê a `Reserve0`) sobe espelhado/invertido, mas o software acha que está em 0, então escolhas seguintes podem produzir a saída `tabela[0][pedido]` de forma dessincronizada. Também: `libtvpq` referencia `/Reserve0/advert.bmp` e `advert.crc` (logotipo/anúncio de boot), e a loja `com.htc.storeos` ("App Store" do menu) exibiu um anúncio de 7 s relatado pelo dono.
- **Risco e segurança [V/D]:** como `Reserve0` é gravável por todos, um app pode alterar `panel_config.ini` (temporização, espelhamento, PWM). Valores errados de timing ou clock do painel podem deixar a tela sem imagem; **não testei escrita**. A cópia original está no backup (`backup/20261130/Reserve0.img`).
- **Para o custom:** o espelhamento do vídeo exige falar com o MIPS por `/dev/cpu_comm` (RPC `THal_Vp_Wce_SetMirrorMode`) e o do OSD usa `/dev/ge2d`; sem o firmware MIPS e o `libhalcpucomm`, um Android novo **não** reproduz os modos de projeção apenas com propriedades.
- **Não lido:** quem grava o `MirrorMode` no `.ini`, a relação exata entre `panelvalue` e a tabela acima, o formato da mensagem do `CPUComm_Call` além de (comando=1, modo) e o conteúdo dos `.TSE` (não estão na `Reserve0` FAT; estão em outra parte).

## Editar o menu do Settings: o que é editável e como construir (2026-12-01) [V = feito localmente, ? = não instalado no aparelho]
**Resultado:** o fundo azul do app de Configurações é **um único parâmetro**. O tema padrão do app (`MyTheme_blue`, `android:theme` do `<application>` no manifesto) define
`android:windowBackground = @color/background`, e **`res/values/colors.xml` define `<color name="background">#0000ff</color>`** (azul puro; não há outra definição em `values-*`). Trocar por `#000000` deixa o fundo preto.
- **O que não muda com esse parâmetro:** os blocos do menu (zoom, projeção, trapézio...) são **PNGs** (`icon_mode_zoom`, `icon_mode_zoom_focus`, `icon_projection_default`...), escolhidos por seletores `drawable/*_bg.xml`; se tiverem azul embutido, é preciso editar as imagens. Diálogos usam temas transparentes (`MyDialogStyleBottom`).
  Cores relacionadas: `blue_bar #34b6ff`, `bright_bar #0c84ff`, `second_bg_color #07283d`, `blue_tv_focus #267ffa`. Dimensões por resolução em `values-*x*/`.
- **Por que dá para fazer [V]:** `com.htc.htcsettings` (v1.5.6, `/product/app/HotackSettingsT08_QZ`) usa `sharedUserId=android.uid.system` e é assinado com a chave pública **`platform` do AOSP** (SHA-1 `27:19:6E:38:6B:87:5E:76:AD:F7:00:E7:EA:84:E4:C6:EE:E3:3D:FA`, serial `b3998086d056cffa`); o certificado baixado do AOSP (`build/target/product/security/platform.x509.pem`) tem o **mesmo SHA-1** do APK instalado. Logo um APK reassinado com essa chave é aceito como atualização do app de sistema.
- **Ferramentas (instaladas localmente em `tools/apk/`, fora do git; hashes conferidos):** `apktool 3.0.3` (Maven Central, `org.apktool:apktool-cli`), Android SDK Build-Tools `r34` (`zipalign`, `apksigner`, `aapt2`; SHA-1 do zip conferido com o `repository2-3.xml` do Google), `java 25`, e `platform.pk8`/`platform.x509.pem` do AOSP.
- **Receita (somente local, nada é instalado):**
  ```bash
  java -jar tools/apk/apktool-cli-3.0.3.jar d apks/HotackSettingsT08_QZ.apk -o tools/apk/hs-decoded
  cp -r tools/apk/hs-decoded tools/apk/hs-black
  sed -i 's|<color name="background">#0000ff</color>|<color name="background">#000000</color>|' tools/apk/hs-black/res/values/colors.xml
  java -jar tools/apk/apktool-cli-3.0.3.jar b tools/apk/hs-black -o out-unsigned.apk
  tools/apk/android-14/zipalign -f -p 4 out-unsigned.apk out-aligned.apk
  tools/apk/android-14/apksigner sign --key tools/apk/keys/platform.pk8 --cert tools/apk/keys/platform.x509.pem --out HotackSettings-black.apk out-aligned.apk
  tools/apk/android-14/apksigner verify --print-certs HotackSettings-black.apk   # SHA-1 deve ser 27196e38...
  ```
  Gerado: `tools/apk/HotackSettings-black.apk` (4,0 MB, mesma versão `1.5.6`, mesmo certificado). (Ver os testes abaixo.)
- **Teste no aparelho, passo 1 [V, 2026-12-01]:** com só a troca de `#0000ff` para `#000000`, o APK foi instalado (`adb install -r`: `Success`; `UPDATED_SYSTEM_APP`, UID 1000), o **fundo ficou preto** e o **Projection setting (zoom, modo de projeção, keystone) continuou funcionando**. Os **ícones continuaram azuis**, como previsto: são PNGs.
- **Ícones, passo 2:** só `drawable-hdpi/` tem imagens com azul de placa: **90 PNGs** (blocos do menu em estados normal/foco, mais controles como caixa de seleção marcada, `set_option_on`, fundos de diálogo e setas de foco), cada um um retângulo opaco de ~97% azul `#4060e0` (foco: azul-ciano `#20a0e0`) com o glifo branco. `scripts/recolor-settings-icons.py <res/>` troca o azul por cinza neutro (**variante A: normal `#1c1c1c`, foco/estado ligado `#4e4e4e`**, glifos brancos e marcas de 9-patch intactos); a variante B (preto puro) foi descartada porque os blocos somem no fundo preto. Gerado `tools/apk/HotackSettings-black.apk` (3,5 MB, mesmo certificado, SHA-1 `27196e38...`). **Instalado e aprovado pelo dono em 2026-12-01 [V]:** blocos cinza com foco claro, sem crash do `htcsettings` no log, Projection setting funcionando; o dono o descreveu como "muito mais agradável aos olhos" que o azul.
- **Instalar e desfazer [?]:** `adb install -r HotackSettings-black.apk` (atualiza o app de sistema por cima, em `/data/app`); **desfazer:** `adb uninstall com.htc.htcsettings` remove só a atualização e volta ao app de fábrica (`/product`). O `Settings` é a UI de keystone/zoom/projeção: se travar, o ajuste do projetor fica indisponível até reverter (por ADB). O backup do eMMC (`backup/`) existe, mas não deve ser necessário.
- **Aviso de segurança:** a mesma chave pública permite a qualquer pessoa assinar um app com UID de sistema que este firmware aceite como atualização do Settings ou instale com `sharedUserId` de sistema. Por isso o `adb` aberto e a instalação de APKs de origem desconhecida merecem cuidado.

## Dica de método: resolver a PLT em bibliotecas ARM do NDK r21 [V]
Em `libtvpq.so`, `libsurfaceflinger.so` etc. (linkadas com lld), as chamadas `blx 0x...` vão para a `.plt`, e o `objdump` sem símbolos não dá nome. A PLT tem **cabeçalho de 32 bytes e entradas de 16 bytes** (12 de código + 4 de preenchimento `d4d4d4d4`); o nome da entrada *i* é o *i*-ésimo `JUMP_SLOT` de `readelf -rW` (seção `.rel.plt`): `nome = jump_slots[(alvo - plt - 32) // 16]`. Com cabeçalho de 20 e entradas de 12 (valores do binutils clássico) os nomes saem errados (ex.: `readdir` dentro de uma função de config). Para ler strings por `ldr rX,[pc,#n]` + `add rX,pc`, somar `pc = endereço_da_instrução_add + 4` e converter vaddr→offset pelos `PT_LOAD`.

## Teste do menu minimalista do Settings (2026-12-01) [V]
Pergunta do dono: um menu principal minimalista reduz a RAM ou acelera a abertura? **Estimativa antes de medir:** 1–4 MB de PSS e poucos ms. **Resultado: a RAM caiu bem mais que o previsto; a velocidade não mudou.**

**Versão 1:** os 10 `res/drawable/home_*_bg.xml` (seletores que apontavam para PNGs 260×210 em dois estados) trocados por `selector` de `shape` retangular com cantos de 8 dp, `#1C1C1C` normal e `#4E4E4E` em foco/pressionado; IDs e `HomeActivity` intactos. Mesma receita de build e assinatura da seção "Editar o menu do Settings" (APK `HotackSettings-mini.apk`, assinado com a chave pública do AOSP, SHA-1 `27196e38…`).
```xml
<selector xmlns:android="http://schemas.android.com/apk/res/android">
  <item android:state_focused="true"><shape android:shape="rectangle"><solid android:color="#4E4E4E"/><corners android:radius="8dp"/></shape></item>
  <item android:state_pressed="true"><shape android:shape="rectangle"><solid android:color="#4E4E4E"/><corners android:radius="8dp"/></shape></item>
  <item><shape android:shape="rectangle"><solid android:color="#1C1C1C"/><corners android:radius="8dp"/></shape></item>
</selector>
```
**Método:** YouTube TV fechado; por rodada, 10 aberturas a frio (`am force-stop` + Home, 3 s) e 10 a quente de `com.htc.activity.HomeActivity` com `am start -W` (TotalTime), e `dumpsys meminfo com.htc.htcsettings` 3 s depois. Tema escuro atual = v0; para não confundir com a recompilação que o `install -r` apaga (o código perde o `oat` compilado), v0 foi medido de novo depois de reinstalado (v0b). Médias ± desvio:

| Versão | Abertura a frio (ms) | Abertura a quente (ms) | PSS total (MB) a frio / a quente | Gráficos (MB) | Native Heap (MB) |
|---|---|---|---|---|---|
| v0 (PNGs), antes de reinstalar | 520 ± 43 | 68 ± 7 | 34,2 / 35,7 | 12,7 / 12,5 | 8,0 |
| v0b (PNGs), reinstalado | 580 ± 46 | 67 ± 5 | 35,8 / 36,3 | 12,8 / 12,4 | 9,5 / 9,1 |
| **v1 (formas XML)** | 574 ± 41 | 64 ± 4 | **26,1 / 26,5** | **6,6 / 6,0** | 5,9 / 5,5 |

- **RAM [V]:** −9,7 MB de PSS (−27%) contra v0b; os gráficos caem ~6,4 MB (não há mais bitmaps de 260×210 × 16) e o Native Heap ~3,5 MB. Maior que a estimativa de 1–4 MB. É medido só no processo do Settings enquanto o menu está aberto.
- **Velocidade [V]:** a abertura a quente fica igual (~65 ms). A frio, v0 a 520 ms contra 575–580 ms de v0b e v1 mostra que os 55 ms a mais vêm da reinstalação; entre v0b e v1 não há diferença (574 × 580, dentro do desvio). **Sem efeito** na velocidade.
- **Limites:** uma sessão, um aparelho, 10 repetições; não medi quadros lentos (`gfxinfo`) nem o efeito no resto do sistema; o visual de v1 não foi avaliado pelo dono.

## Launcher: fundo preto e o anúncio na tela inicial (2026-12-01)
O launcher é `com.htc.htclauncherhighenglishd08` (1.7.10, `sharedUserId=android.uid.system`, assinado com a mesma chave pública do AOSP, então pode ser refeito e reassinado como o Settings). Está em `/data/app` (atualização sobre o da ROM); APK de 21 MB, fora do git.

**Fundo preto [V].** `HomeActivity` usa o tema `MyTheme_blue2`, com `windowBackground=transparent`; o azul `#0000ff` vinha do que ficava atrás. Troquei `windowBackground` para `@android:color/black` em `MyTheme_blue2` e `MyTheme_blue` (`res/values/styles.xml`), refiz e assinei com a receita de "Editar o menu do Settings" e instalei com `adb install -r`. Confirmado por captura de tela. A plaquinha do "+ Add" (`icon_home_add.png`) é branca com 20% de opacidade, então fica cinza sozinha sobre o preto. Os blocos coloridos (Netflix, YouTube, App Store, etc.) são PNGs e não foram alterados.

**O "+ Add" [D]:** `layout_home_app_item.xml`, um bloco de atalhos favoritos (`AppFavoritesActivity`), sem relação com anúncios.

**Anúncios na tela inicial [D]; a ligação com o anúncio visto no aparelho é [?].** O dono viu um anúncio de ~7 s no bloco "App Store" da tela inicial. O que o código mostra:
- O layout `layout_home_activity.xml` tem três contêineres para anúncio dentro dos blocos (`ad_contain2` no Netflix, `whale_view` no YouTube, `ad_contain` no App Store), mais `full_ad` em tela cheia. `HomeActivity.z()` inicia um `AdService` do tipo `HOMESCREEN` (sem som). Há também `AdDisplayActivity` (exportada) e uso do mesmo SDK em `ScreenSaverService` (protetor de tela).
- O SDK é o pacote `com.adpalyer.lib` (nome grafado assim), com a chave de app fixa no código. Os endereços são **HTTP sem TLS** para `api.360mads.com` (domínio de um terceiro; propriedade não verificada): `/api/device/activation` e `/api/ad-config/forward-ad?tagId=ad-exchange-test` (tag de teste em produção).
- **O que ele envia [D]:** na ativação, um `deviceId` (UUID derivado do `ANDROID_ID`), o nome do pacote, `versionCode`, o id do app e o **endereço MAC** (`DeviceIdManager.getMacAddress`), mais o User-Agent com modelo, marca e versão do Android. A configuração de anúncios vem do servidor (frequência, intervalos sem anúncio, faixas de horário desativadas, restrição por página/atividade, "pulável").
- **Execução de comandos:** `AdvancedShellExecutor` tenta `su` e depois comandos comuns, mas os usos que encontrei são `dumpsys window/activity` para saber qual atividade está no topo (`TopActivityContains`, restrição de página). **Não encontrei execução de comando recebido do servidor**, mas não li todos os caminhos.
- Outros SDKs no mesmo APK: estatísticas da Baidu (`StatService.start` na tela inicial) e `com.zeasn.plugin` (carregamento de plugins com `ClassLoaderHookManager`; não analisado).
- Os logs do SDK só saem com `persist.htc.log_switch=true` (padrão falso), então o log do aparelho não prova nem refuta o tráfego. **Não observei a rede**; falta capturar o DNS/HTTP para confirmar.

**Tela inicial em lista, cinza neutro [V] (2026-12-01).** `layout_home_activity.xml` reescrito: em vez da grade de 8 blocos coloridos, uma coluna de linhas (560×52 px, espaçadas 8 px) com ícone cinza claro `#D8D8D8` e texto `#E0E0E0` sobre placa `#1C1C1C` (foco/pressionado `#4E4E4E`); relógio, ícones de estado e o "+ Add" ficam onde estavam. Instalado com `adb install -r` e confirmado por capturas de tela (inclusive navegação com o D-pad).
Lições do código, úteis para quem for refazer:
- **Os IDs e tipos precisam ser mantidos** (`home_*_rl` como `RelativeLayout`, `home_*_tv` como `MyGridViewTextView`, `gtv_banner` como `Banner`, `ad_contain`/`ad_contain2`/`whale_view` como `FrameLayout`): `HomeActivity` os liga por ID e todos os usados existem no layout novo.
- **A arte de Netflix, YouTube e App Store não vem do APK.** `HomeActivity.E()` lê da tabela `mainApp` (`iconPath`) e, se o arquivo existir, aplica como `setBackground`; senão usa `icon_home_*_bg`. Por isso cada linha leva um `View` filho opaco (`home_list_row`, com `duplicateParentState`) que cobre qualquer fundo aplicado pelo código; os `TextView` originais ficam com 0×0 (o código pode escondê-los ou mostrá-los) e há um rótulo fixo próprio.
- **`BaseActivity.onFocusChange` chama `bringToFront()` e anima escala 1,2.** Num `LinearLayout`, `bringToFront()` **reordena** os filhos (o Netflix foi parar no fim); por isso as linhas ficam num `RelativeLayout` com `layout_below`, como o original, onde só muda a ordem de desenho. A linha focada cresce 20%.
- Os glifos vêm das próprias PNGs (pixels brancos viram máscara; o "N" do Netflix saiu de uma captura de tela do aparelho) e ficam em `drawable-nodpi/glyph_*.png`.
- **Efeito sobre anúncios:** os contêineres de anúncio ficaram 0×0, então não há onde desenhar um anúncio na tela inicial; **o `AdService` continua sendo iniciado** (rede e envio do MAC não foram alterados).
- Não medi RAM do launcher. Para voltar ao original: `adb install -r apks/launcher/launcher.apk`.

Como o launcher roda com UID de sistema, qualquer código que ele carregue por esse SDK tem esse privilégio; por isso vale tratar como risco. **Decisão do dono (2026-12-01): deixar apenas registrado, sem aplicar.** **Opção, não aplicada:** neutralizar `HomeActivity.z()` e o `AdService` com um patch em smali (retornar logo), ou trocar o launcher por outro (requer cuidado: o menu de projeção depende do Settings, não do launcher).

## Protetor de tela: o que roda e como trocar o conteúdo (2026-12-01)
Verificado **no aparelho ligado** (adb por rede, build `UI_Veng.projector.20241211.154238`) com o protetor de tela em execução, mais a leitura do launcher decompilado. Nada foi alterado no aparelho.

**Quem é [V].** `Settings.Secure`: `screensaver_enabled=1`, `screensaver_activate_on_sleep=1`, `screensaver_components=com.htc.htclauncherhighenglishd08/com.htc.screensaver.ScreenSaverService`; `screen_off_timeout=300000` (5 min). O `DreamManagerService` entrou no protetor às 17:33:55 e a tela ficou em `DreamActivity` do launcher. É um `DreamService` (`BIND_DREAM_SERVICE`) do próprio launcher (UID de sistema). `adb shell cmd package query-services -a android.service.dreams.DreamService` lista também `com.android.dreams.basic.Colors`, `com.android.dreams.web.Screensaver` e uma segunda cópia `com.htc.screensaver` (pacote da ROM).

**Imagens [D+V].** `ScreenSaverService.onAttachedToWindow` monta um `MZBannerView` (troca a cada `ImaSettings.DEFAULT_TIME_OUT`) com **10 JPEGs embutidos no APK**, `res/drawable-hdpi/screen_saver1..10.jpg` (1920×1080, exceto `screen_saver7` 960×600; ~3,6 MB no total). A captura de tela no aparelho mostrou uma foto de balões, um desses fundos, com o texto `exit_screen_saver` por cima. O código só usa outro conjunto (`screen_saver_61caydo_1..3`) se `persist.sys.Channel == D061T_11_MIC`; aqui `persist.sys.Channel=HY260_EN_1113`, então valem os 10 padrão. `persist.sys.ScreenSaverMode` está vazio (com valor `1` o `onCreate` abre outro diálogo, não analisado).

**Anúncios por cima [D+V].** Se a preferência `ad_enable` for verdadeira (padrão `true`), `onAttachedToWindow` agenda o laço `b4.c` que, **a cada 100 s**, escolhe o próximo tipo da lista `ScreenSaverAdType` (`tcl`, `chaoliu`, `whaletv`) e o desenha no `FrameLayout` `ad_view` (tela cheia, focável, por cima do banner). Observado no logcat (17:33–17:39):
- `tcl` (VAST da TCL): `VastRequesterImpl: empty vast body` → `onAdError:100`, repetido a cada ~60 s (o circuit breaker de 20 s entra em ação).
- `whaletv` (Zeasn/WhaleAd): `POST https://deviceportal.zeasn.tv/direct/service/list` com cabeçalho `Authorization: ZAuth ...` e corpo `brandId=177&deviceType=2025_WhaleAds_Hotack_Launcher&mac=&tags=&country=US&language=en&sn=&bcn=` (**`mac` e `sn` vazios** nesta requisição); a resposta aponta para `https://cache.zeasn.tv/webstatic/homepage_web/ad/zeasn_ad_sdk.js`. Em seguida `onAdFilled`, `onVideoReady`, `onAdLoaded` (vídeo HLS, o áudio do aparelho foi aberto) e `onVideoComplete` 6 s depois. O mesmo `POST` apareceu às 17:25, 17:31 e 17:38 (fora do protetor também).
- **De onde vêm `ad_enable` e `ScreenSaverAdType` [D]:** o `KeepAliveService` consulta por **HTTP sem TLS** o servidor `pb-api.aodintech.com` (PocketBase; propriedade não verificada): `/api/collections/addialog/records?filter=...` (grava `ad_enable`) e `/api/collections/adtype/records?filter=(scene='AllScene')` (grava `ScreenSaverAdType` e `HomeAdType`). Ou seja, **quem decide se há anúncio no protetor é um servidor externo**, não há chave local no menu. Não li a resposta real.

**Hipótese a testar: trocar o conteúdo [?].** Três caminhos, do menos ao mais invasivo (nenhum foi aplicado):
1. **Trocar as imagens.** Substituir os `screen_saver*.jpg` no APK do launcher (mesmo nome, 1920×1080, JPEG) e refazer/assinar/instalar com a receita de "Editar o menu do Settings" (já usada no launcher: `adb install -r`; original em `apks/launcher/launcher.apk`). Exige só recursos, sem mexer no código. **Não tira os anúncios** (o `FrameLayout` `ad_view` continua por cima).
2. **Tirar os anúncios do protetor.** O `ad_enable` é sobrescrito pelo servidor a cada consulta, então o mais robusto é um patch em smali em `ScreenSaverService.onAttachedToWindow` (não postar `b4.c`) ou apagar o `ad_view`. Junto com o patch de `HomeActivity.z()` registrado acima, isso cobre a tela inicial e o protetor.
3. **Usar outro `DreamService` do sistema [V, testado em 2026-12-01]:** `adb shell settings put secure screensaver_components com.android.dreams.web/.Screensaver` e `adb shell am start -n com.android.systemui/.Somnambulator` (inicia o protetor na hora). **A troca funciona**: a tela passou a `com.android.dreams.web/DreamActivity`, sem as fotos, sem o texto "Press the return button..." e sem o laço de anúncios do launcher. Mas o conteúdo **não serve**: o `WebScreensaver` (`/system/app/WebScreensaver/WebScreensaver.apk`, `onAttachedToWindow`) faz `WebView.loadUrl(getString("url", "http://www.allwinnertech.com/#zh"))` (JavaScript ligado, `interactive=false`; sem rede, usa `file:///android_asset/index.html`) e a tela mostrou o **site da Allwinner** (menu em chinês, logotipo quebrado). A URL vem das `SharedPreferences` padrão do próprio app (chaves `url` e `interactive`), **sem tela de configuração** (o pacote só declara o serviço) e o diretório de dados é do app; o `adb shell` roda como `uid=2000` e **não há `su`**, então **não dá para gravar a URL** pelo adb. Para usar uma página própria (ou um vídeo em HTML) seria preciso refazer esse APK de `/system` (somente leitura, exige root ou remontar) ou instalar um `DreamService` próprio. **`com.android.dreams.basic/.Colors` testado [V]:** a tela vai para `com.android.dreams.basic/DreamActivity` e mostra um degradê animado em tela cheia (duas capturas com 3 s de intervalo diferem), **sem** fotos, sem o texto de saída e sem anúncios; confirma que há um protetor limpo no sistema, mas sem mídia própria. Valor original restaurado. **Desfeito:** o valor original foi restaurado (`com.htc.htclauncherhighenglishd08/com.htc.screensaver.ScreenSaverService`) e o launcher voltou à tela inicial. Vantagem do caminho: o `DreamService` próprio num APK novo (instalável com `adb install`) resolveria vídeo local sem mexer no launcher nem no `/system`.

**Ferramentas para um `DreamService` próprio [V, verificado na máquina em 2026-12-01]:** não há SDK completo (`ANDROID_HOME` vazio, sem `sdkmanager`, `gradle` nem `kotlinc`), mas `tools/apk/android-14/` (build-tools r34, fora do git) tem `aapt`, `aapt2`, `d8`, `zipalign` e `apksigner`, e `tools/apk/keys/` tem a chave de plataforma; também `apktool` 3.0.3 e JDK 25. O `android.jar` (API 30) foi baixado do repositório oficial do Google (`dl.google.com/android/repository/platform-30_r03.zip`, SHA-1 `e7c6280901dcfa511af098d67dd88c4dfcbc6ea2`) para `tools/sdk/android-11/android.jar` (fora do git); o `framework.jar` do aparelho é dex e não serve de classpath. O JDK 25 exige `--release 8`/`11` para o `d8`. Fluxo possível, sem Gradle: `javac` → `d8` → `aapt2` → `zipalign` → `apksigner` (chave de plataforma só se precisar de UID de sistema).

**Fotos do protetor original: tamanhos [D, 2026-12-02].** Em `res/drawable-hdpi/` do launcher há 13 JPEGs (`screen_saver1..10` mais o conjunto alternativo `screen_saver_61caydo_1..3`, que ainda não relacionei ao `persist.sys.Channel`). Todos têm 1920×1080 (16:9), de 151 KB a 1,3 MB (`screen_saver_61caydo_1.jpg`), exceto `screen_saver1.jpg` (1919×1080) e `screen_saver7.jpg` (**960×600, 16:10**, fica esticada ou com barras). O painel do aparelho tem 1280×720, então **para as fotos de um `DreamService` próprio a escolha é JPEG 1280×720 (16:9), ~150–400 KB cada**: nítido na tela, menos memória e carga mais rápida que 1920×1080. Fotos maiores ou de outra proporção seriam reduzidas e recortadas para 16:9 ao montar o APK. **Decisão ainda aberta:** o que o `DreamService` exibe (fotos em rodízio, vídeo local ou página web); sem preferência, começa-se pelas fotos embutidas no APK, o caminho mais curto para validar compilar, assinar, instalar e apontar `screensaver_components`.

**WebView e WebGL no aparelho; teste com three.js [V, 2026-12-02].** `dumpsys webviewupdate`: WebView `com.android.webview` **83.0.4103.120** (Chromium 83, em `/product/app/webview/webview.apk`, multiprocesso). `dumpsys SurfaceFlinger`: GPU **ARM Mali-G31** (Bifrost), driver `r20p0-01rel0`, OpenGL ES 3.2, EGL 1.4. Chromium 83 não tem WebGPU, mas tem WebGL 1/2 e módulos ES.
- **APK de teste** (`br.hy300.webgltest`, 180 KB, fora do repositório): uma `Activity` com um `WebView` que carrega `assets/index.html` + `three.module.min.js` (three.js **0.160.0**, 671 KB) e escreve no logcat (tag `WebGLTest`) o `console.log` da página. Os assets saem de `https://appassets.local/` via `WebViewClient.shouldInterceptRequest`, porque módulos ES não carregam de `file://`. Assinado com chave de depuração própria (sem privilégios de sistema); `screensaver_components` não foi alterado.
- **Resultado:** `WebGL 2.0 (OpenGL ES 3.0 Chromium)`, `Mali-G31`, textura máxima 4096. Cena: 4000 gotas (`LineSegments`) sobre fundo escuro, `setPixelRatio(1)`. 31 amostras de 1 s: **FPS médio 58,7**, quase todos entre 59 e 62; o mínimo (26,3) e o pior quadro (385 ms) parecem ser da partida (não separado). A captura de tela mostra a chuva e o painel de FPS.
- **Limites do teste:** o WebView informa 820×461 px CSS com `devicePixelRatio` 1,5625; com `setPixelRatio(1)` a cena foi desenhada em 820×461 e ampliada para 1280×720. Não foram testados `dpr` cheio, mais gotas, névoa, respingos nem blending, nem duração além de ~30 s (memória, calor).
- **Armadilha de build:** o `d8` (R8 8.2.2) falha com `NullPointerException: Cannot invoke "String.length()"` ao converter uma classe interna **não estática** que usa `getAssets()`/constante `private static` da classe externa (`javac --release 8`). Contorno: classe `static` recebendo o `AssetManager` no construtor.

**Teste do artefato "Janela na chuva" (three.js 0.160) no aparelho [V, 2026-12-02].** Arquivo do usuário (17,5 KB, fora do repositório): cena `WebGL` com parede, vidro com gotas por `shader`, caixilho, 6500 gotas de chuva, 260 respingos e som por WebAudio. Rodado no mesmo APK de teste, com uma **cópia** ajustada (o original não foi alterado): `importmap` trocado por `import ... from './three.module.min.js'` (**o Chromium 83 não suporta `importmap`, só a partir da 89**, então o original não carrega nesse WebView), three.js local em vez do CDN, `link` do Google Fonts removido e contador de FPS injetado.
- **Resolução nativa (1280×720, `pr` 1,5625): ~8,4 FPS e perda do contexto WebGL após ~28 s** (`CONTEXT_LOST_WEBGL`, `THREE.WebGLRenderer: Context Lost`); a tela fica preta e o contador volta a ~60 FPS de um canvas vazio. A causa da perda não foi verificada; veio com a GPU saturada.
- **`pr` 0,75 (615×346 de renderização): ~26 FPS estáveis em 40 s; `pr` 0,5 (410×231): ~40 FPS.** A captura em `pr` 0,75 mostra a cena completa (chuva, vidro com gotas, brilho do abajur, janela). `pr` é relativo ao WebView de 820×461 px CSS (`dpr` 1,5625).
- **Interpretação:** o `shader` do vidro é caro por pixel (`Drops` chamada 3 vezes por pixel, cada uma com 2 camadas de gotas e gotas estáticas, mais um laço de 16 iterações em `interior`) e satura a Mali-G31. Caminhos: renderizar em ≤615×346 e ampliar; simplificar o `shader`; limitar a 30 FPS.
- **Não testado:** som (WebAudio) neste WebView (memória e temperatura em horas: ver "Duração de horas" abaixo).

**Segunda versão do artefato (sem HUD, sem som, sem pausa) [V, 2026-12-02].** O usuário enviou uma versão de 13,7 KB: removeu a fonte do Google Fonts, a legenda, os botões, o som por WebAudio e a pausa; o `shader` do vidro, a chuva e a cena ficaram idênticos (conferido com `diff`). Mesma cópia de teste (`importmap` → `import` direto, three.js local, contador de FPS, `?pr=`); o original não foi alterado.
- **1280×720 nativos: ~8,7 FPS (7 a 10,7)**, sem perda de contexto WebGL em 40 s (a versão anterior perdeu o contexto aos ~28 s; pode ser variação entre execuções, não conclusivo); a captura mostra a cena inteira (janela, abajur, gotas, chuva, tábuas).
- **`pr` 0,75 (615×346): ~29,7 FPS estáveis em 40 s** (contra ~26 FPS da versão com HUD). A melhora pode vir da ausência do HUD sobre o canvas, mas a causa não foi isolada.
- **Conclusão:** em resolução nativa continua pesado (~9 FPS). Para um protetor de tela estável: renderizar a ~615×346 e ampliar (~30 FPS), ou simplificar o `shader` do vidro para subir a resolução. Memória, temperatura e duração longa seguem sem teste.

**`DreamService` próprio "Janela na chuva" (`apps/chuva/`) [V, 2026-12-02].** Primeiro protetor de tela nosso, no repositório em `apps/chuva/` (fontes, manifesto, `assets/index.html`, `build.sh`, README com instalação e reversão; o three.js 0.160.0 e a chave de depuração não são versionados, o `build.sh` baixa o primeiro conferindo o SHA-1 e cria a segunda).
- **Como é:** serviço `br.hy300.chuva/.RainDream` (`BIND_DREAM_SERVICE`, `DreamService.setInteractive(false)`, tela cheia) com um `WebView` que carrega a cena de `https://appassets.local/` (`shouldInterceptRequest` sobre `assets/`), com `setBlockNetworkLoads(true)`: **sem rede, sem anúncios, sem servidor externo**. A cena é a segunda versão do artefato do usuário com três ajustes: `import` direto no lugar de `importmap`, `setPixelRatio(0.75)` fixo (~615×346 ampliados) e `location.reload()` se o contexto WebGL for perdido (defesa; ainda não observada). APK de 185 KB, assinado com chave de depuração (sem privilégios de sistema); a soma das 13 fotos originais é 5,6 MB.
- **Verificado no aparelho:** `settings put secure screensaver_components br.hy300.chuva/.RainDream` e `am start -n com.android.systemui/.Somnambulator`: o `DreamController` iniciou o serviço e o `dumpsys dreams` mostrou `mCurrentDreamName=br.hy300.chuva/...RainDream`; a captura mostra a cena completa e duas capturas com 2 s de diferença diferem (anima); após ~110 s seguia ativo, sem `Context Lost` nem `FATAL` no logcat, ~70 MB de PSS; uma tecla do controle (`DPAD_CENTER`) encerrou o protetor.
- **Não medido nesse momento** (FPS, disparo automático, temperatura e memória foram medidos depois, ver abaixo): duração de horas e comportamento após reboot.
- **Estado do aparelho:** `screensaver_components` ficou em `br.hy300.chuva/.RainDream` (valor original: `com.htc.htclauncherhighenglishd08/com.htc.screensaver.ScreenSaverService`); reverter e desinstalar: ver `apps/chuva/README.md`.

**Resultados do `DreamService` no aparelho e tamanho contra o protetor original [V, 2026-12-02].** Monitoramento a cada 30 s por ~19 min (36 amostras; script ad hoc fora do repositório que só lê `dumpsys`, `sysfs` e SurfaceFlinger, sem gerar entrada no aparelho), com o aparelho parado desde um `HOME`:
- **Disparo automático [V]:** o protetor iniciou sozinho entre 277 s e 308 s de inatividade (`screen_off_timeout=300000`, `screensaver_activate_on_sleep=1`), com `mCurrentDreamName=br.hy300.chuva/...RainDream`. Funciona como o original, sem `Somnambulator`.
- **FPS dentro do serviço [V]:** `dumpsys SurfaceFlinger --latency 'br.hy300.chuva/android.service.dreams.DreamActivity#0'` (124 quadros por amostra, display a 60 Hz): **28,6 a 28,9 FPS** logo após o disparo e **28,5 a 28,7 FPS** ~20 min depois; sem queda. Coerente com os ~29,7 FPS do teste com `pr` 0,75. (Ao reproduzir: `--list` traz também linhas `ActivityRecord{...}`; a camada certa termina em `DreamActivity#0`.)
- **Temperatura [V]:** `thermal_zone0` (CPU) e `thermal_zone1` (GPU), em milésimos de °C. Ocioso antes do protetor: ~72 °C (CPU) e ~71 °C (GPU). Com o protetor: CPU de 76,3 a 82,1 °C (média 81,1 °C) e GPU de 75,4 a 80,9 °C (média 79,5 °C), **estabilizando em ~81 e ~80 °C a partir de ~500 s**: ~+9 °C sobre o ocioso. Não verifiquei o limite de estrangulamento térmico nem se houve redução de frequência; o FPS não caiu.
- **Memória [V]:** `dumpsys meminfo br.hy300.chuva`, PSS total de 73,3 MB (início) a 74,9 MB (26 amostras, ~13 min): **~+0,065 MB por amostra (~0,13 MB/min)**. Crescimento lento e constante; em 13 min não dá para separar cache do `WebView` de vazamento. Se for linear, seriam ~8 MB/h; só um teste de horas confirma.
- **Tamanho, protetor original contra o nosso [V/D]:** o original embute **13 JPEGs = 5.633.169 bytes (5,37 MiB)**, só as imagens (o resto do launcher não conta). O nosso `chuva.apk` tem **184.872 bytes (180,5 KiB), ~3,3% disso, ~30× menor**. Dentro do APK: `three.module.min.js` 670.681 B brutos (166.212 B no zip), `index.html` 13.684 B (5.378 B), `classes.dex` 3.616 B, manifesto 1.924 B; o conteúdo bruto (~690 KB) ainda é ~12% das fotos. O three.js (a biblioteca) é a maior parte do APK; a cena inteira (HTML + shaders) cabe em ~13,7 KB, contra ~430 KB de uma foto média. Diferença de natureza: 13 imagens estáticas e finitas contra uma cena procedural que não repete e não tem anúncios nem rede.
- **Reboot e duração de horas:** o reboot foi testado depois (ver o item "Reboot" abaixo); a duração de horas foi testada depois (2 h, ver "Duração de horas" abaixo).

**Reboot: o launcher desfaz a troca do protetor, e o patch [V/D, 2026-12-02].**
- **Achado [V]:** após `adb reboot`, `screensaver_components` voltou a `com.htc.htclauncherhighenglishd08/com.htc.screensaver.ScreenSaverService` (nosso `br.hy300.chuva` continuou instalado). O `adb` por rede voltou sozinho, no mesmo IP, ~40 s depois do comando (`persist.adb.tcp.port` vazio, mas o `adb` subiu); `MirrorMode=0` na `Reserve0` não mudou e `ota.complete_ota_update` ficou vazio (um reboot comum não dispara o caminho do `update_engine.rc`).
- **Causa [D]:** `HTCLauncherHighEnglishApplication.onCreate` lê `Settings.Secure.screensaver_components`; se for nulo ou **não começar com `com.htc.htclauncherhighenglishd08`**, grava de volta `screen_off_timeout=300000`, `screensaver_components` e `screensaver_default_component` apontando para o protetor deles. Roda a cada início do processo do launcher (UID de sistema), logo a cada boot. É o único ponto no launcher que mexe nessas chaves (`grep` no decompilado).
- **Patch [V]:** no smali (`smali_classes2/com/htc/HTCLauncherHighEnglishApplication.smali`) a constante do `startsWith` passa de `"com.htc.htclauncherhighenglishd08"` para `""` (`startsWith("")` é sempre verdadeiro): um valor definido por outro app deixa de ser sobrescrito; valor nulo ainda é preenchido. Reproduzível com `scripts/patch-launcher-screensaver.sh <apk instalado> <saída>` (`apktool d -r`, troca da constante, `b`, `zipalign`, `apksigner` com a chave de plataforma; ver abaixo). Conferido: só o `classes2.dex` difere do APK instalado (`classes.dex`, `resources.arsc` e `AndroidManifest.xml` são idênticos) e o script gera dex idêntico ao instalado; mesma assinatura (SHA-256 `c8a2e9bc...`, chave pública do AOSP), então `adb install -r` manteve os dados.
- **Teste no aparelho [V]:** (1) `adb install -r` do launcher patchado, `settings put secure screensaver_components br.hy300.chuva/.RainDream`, `am force-stop` do launcher: o valor **permaneceu**; (2) **`adb reboot`**: após o boot (`uptime` 48 s) `screensaver_components=br.hy300.chuva/.RainDream` **permaneceu** (`screensaver_default_component` e `screen_off_timeout=300000` seguem como antes), o `Somnambulator` iniciou o serviço e o SurfaceFlinger mediu **28,2 FPS**; uma tecla encerrou o protetor.
- **Reverter:** reinstalar o launcher anterior (APK extraído do aparelho antes do patch, guardado em `tools/apk/Launcher-list.apk`, SHA-1 `8969fbc5...`) com `adb install -r` e `settings put secure screensaver_components com.htc.htclauncherhighenglishd08/com.htc.screensaver.ScreenSaverService`. O launcher patchado (SHA-1 `0a399549...`) fica em `tools/apk/Launcher-chuva.apk` (git-ignorada).
- **Disparo automático após o reboot [V, 2026-12-02]:** com o launcher patchado e o aparelho no mesmo boot (`uptime` ~1128 s), o protetor já estava ativo por conta própria (o último input fora ~17 min antes). Para medir o prazo, enviei um `HOME` às 07:22:48 e fiquei só consultando `dumpsys dreams`: `mCurrentDreamName=br.hy300.chuva/...RainDream` apareceu **305 s depois** (07:27:53), coerente com `screen_off_timeout=300000` e a margem do intervalo de consulta de 10 s. Funciona como o protetor original, sem `Somnambulator`.
- **Duração de horas [V, 2026-12-02]:** `longrun.sh` amostrou o aparelho a cada ~55 s a partir das 07:30:10 (protetor `br.hy300.chuva` já ativo). **135 amostras válidas em 7451 s (2 h 04 min):** o protetor ficou ativo em todas, FPS mín./média/máx. **27,4 / 28,8 / 29,4** (sem queda ao longo do tempo); temperatura CPU média 83,1 °C com pico de **86,4 °C**, GPU média 81,2 °C com pico de **86,6 °C**; a frequência da CPU0 caiu abaixo de 1,2 GHz em 40 amostras (mínimo 672 MHz): há estrangulamento térmico, mas sem efeito visível no FPS (limitado pela GPU). Memória: RSS do app 159,6 → 173,7 MB (~+6,8 MB/h) e do renderizador do WebView 116,6 → 126,1 MB, com oscilação (120–132 MB); `MemAvailable` estável (~470–510 MB, sem tendência de queda). Ou seja, crescimento lento no app e sem sinal de esgotamento em 2 h, mas um vazamento pequeno não está descartado.
  - **Interrupção [?]:** depois da amostra de 7451 s (~09:34) o aparelho deixou de responder: as 45 amostras seguintes (até ~10:17) vieram vazias e o `ping` dá "Host de destino inalcançável" (o `adb` só existia pela rede). Não sei a causa (desligamento por temperatura, travamento, queda do Wi-Fi ou outro IP): sem acesso físico/serial não dá para distinguir. Portanto o teste de 3 h **não foi concluído**; o que está validado são ~2 h.
- **Segundo teste de horas [V, 2026-12-02]:** o aparelho tinha desligado (o usuário o religou pelo botão do controle). Antes de repetir, procurei um temporizador de desligamento: `settings list system/secure/global` e `getprop` não têm nenhum (`sleep_timeout=-1`, `screen_off_timeout=300000`, `hdmi_control_auto_device_off_enabled=0`; `PanelOffTiming*` do `panel_config.ini` são tempos de sequência do painel); no launcher só há o broadcast de bateria `action.projector.battery_shutdown`. `longrun2.sh` (como o anterior, mais uptime e `mWakefulness`) rodou das 19:22:49 às 23:05, **241 amostras, 237 com o protetor em `Dreaming`** (entrou aos 167 s e ficou **3 h 39 min** sem interrupção; uptime final 13 488 s, sem reinício). FPS mín./média/máx. **27,1 / 28,8 / 29,8**; CPU média 84,4 °C com pico de **87,9 °C**, GPU média 82,8 °C com pico de **87,9 °C**; a CPU0 ficou abaixo de 1,2 GHz em só 6 amostras (mínimo 1,008 GHz). Memória: RSS do app 157,1 → 178,7 MB, mas a curva achata (176,9 MB aos 8524 s, 178,7 MB no fim), então parece cache e não vazamento linear; renderizador do WebView 115–134 MB sem tendência; `MemAvailable` 446–505 MB sem queda. **Conclusão:** o protetor aguenta mais de 3,5 h seguidas. O desligamento do primeiro teste (~2 h 04 min) **não se repetiu**, então não foi um limite de tempo do protetor. A causa fica **não identificada [?]**: pode ter sido queda de energia ou da rede, ou o desligamento por inatividade que o usuário suspeita, mas isso não foi reproduzido.
- **Efeito de uma OTA no launcher patchado [V no aparelho; a regra do `PackageManager` é [S], não executada]:** não apliquei uma OTA de verdade (não há pacote, e flashar firmware pode brickar o aparelho). O que li no aparelho em 2026-12-02: (1) o launcher é `UPDATED_SYSTEM_APP`: a cópia em `/data/app` (a nossa, `versionCode=26030611`, `versionName=1.7.10`, assinatura da plataforma) está por cima da cópia da imagem em `/system/app/HTCLauncherEN_QZ` (`versionCode=24120519`, o build `UI_Veng.projector.20241211.154238`), listada em "Hidden system packages". Portanto o patch **não** está na partição `system`. (2) Os dois apps de OTA pela rede, `com.htc.htcotaupdate` e `android.rockchip.update.service`, estão **desativados** (`enabled=3`, por `pm disable-user` do nosso `DEBLOAT.md`); só o `com.softwinner.update` (atualização local) está ativo. (3) O launcher decompilado não tem código de autoatualização (só `PackageInstaller`/"upgrade" em `db/a.java`, sem URL de atualização). Consequências: **sem OTA de rede, nada troca o launcher sozinho**. Se uma atualização manual (USB/`softwinner.update`) trocar só a partição `system`, o `PackageManager` mantém a cópia de `/data` enquanto o `versionCode` do launcher da imagem nova for **menor ou igual** a 26030611 e a assinatura bater; se for **maior**, a cópia de `/data` é descartada e volta o launcher original, com a regravação do `screensaver_components` a cada boot (aí basta reaplicar `scripts/patch-launcher-screensaver.sh` no APK novo). Um flash completo que apague `/data` também remove o patch e o `br.hy300.chuva`. Para verificar de fato: após qualquer atualização, conferir `dumpsys package com.htc.htclauncherhighenglishd08 | grep -E "versionCode|codePath"` e `settings get secure screensaver_components`.
- **Segunda cena, "Rastros na rua molhada (pixel art)" [V, 2026-12-02]:** `apps/chuva/assets/rua.html` (31 KB, arte do usuário) entrou no mesmo APK como `br.hy300.chuva/.RuaDream` (subclasse de `RainDream` que só troca a página). A cena é desenhada em ~320×180 (`WebGLRenderTarget` em meia precisão) com bloom e uma passada final em tela cheia (paleta fixa de 42 cores, dithering ordenado), passo de animação de 15 FPS. Mesmos ajustes do outro protetor (sem `importmap`, recarrega ao perder o contexto). **Primeira medida: ~7,3 FPS** com `devicePixelRatio` 1 (passada final a 1280×720); **com `DPR = 0,5` fixo: 14,9–15,0 FPS**, ou seja, o teto da própria cena, com imagem idêntica à olho nu (captura de tela conferida). O APK passou de 185 para 197 KB. Armadilha: o `build.sh` gerou uma chave de depuração nova e o `adb install -r` falhou com `INSTALL_FAILED_UPDATE_INCOMPATIBLE`; foi preciso `adb uninstall br.hy300.chuva` antes (nada se perde: o app não guarda dados). **Ativo agora no aparelho:** `screensaver_components=br.hy300.chuva/.RuaDream`. **Não medido:** temperatura e memória em horas com esta cena (deve pesar menos, a 15 FPS).
- **Protetor único com rodízio [V, 2026-12-02]:** em vez de o usuário escolher, o APK agora tem um só serviço, `br.hy300.chuva/.RodizioDream`, que a cada boot mostra a **próxima** cena de `assets/cenas/*.html` (ordem alfabética; `01-chuva.html`, `02-rua.html`; as classes `RainDream`/`RuaDream` e a escolha por `screensaver_components` deixaram de existir). O avanço usa `Settings.Global.BOOT_COUNT` (legível sem permissão) e `SharedPreferences`: dentro do mesmo boot a cena não muda, mesmo que o protetor entre várias vezes. **Teste no aparelho:** com `boot_count=37` entrou a "Janela na chuva"; após `adb reboot` (`boot_count=38`, `screensaver_components` mantido) entrou os "Rastros na rua molhada" (capturas de tela conferidas). Para acrescentar uma cena basta um novo `.html` em `assets/cenas/` que importe de `/three.module.min.js` (caminho absoluto; antes era relativo) e recompilar. **Terceira cena, "Esperando o ônibus (pixel art)" [V, 2026-12-02]:** `assets/cenas/03-onibus.html` (26 KB, arte do usuário; pessoa sentada num ponto de ônibus na chuva, de noite), com os mesmos ajustes da rua (sem `importmap`, `/three.module.min.js`, recarga ao perder o contexto, `DPR = 0.5`). APK 205 KB. Rodízio conferido por capturas de tela em 3 boots seguidos: `boot_count` 38 → rua, **39 → ônibus, 40 → chuva (volta ao início)**. **FPS medidos (SurfaceFlinger, `DreamActivity#0`, 3 leituras de 15 s) [V]:** rua **15,0** (CPU/GPU 82,1/81,5 °C, app 160 MB, renderizador 117 MB); ônibus **15,0** (80,5/79,7 °C, app 160 MB, renderizador 116 MB). O teto de 15 FPS é o passo de animação das próprias cenas. **Correção:** a primeira leitura que atribuí ao ônibus era da rua; o rodízio **só avança quando o protetor entra naquele boot** (o avanço acontece em `cenaDesteBoot()`), então reiniciar sem deixar o protetor rodar pula a cena. O serviço agora registra `Rodizio: boot=N indice=I de T -> arquivo` no `logcat`.
- **Quarta cena, "Rua molhada" com bokeh [V, 2026-12-03]:** `assets/cenas/04-bokeh.html` (32 KB, arte do usuário; cena suave, não pixelada, sem teto de FPS: roda a cada `requestAnimationFrame`), mesmos ajustes de import e recarga. Em tela cheia ela é pesada na Mali-G31; fiz varredura do `DPR` (como a cena fica fixa dentro do boot, foi só recompilar, `adb install -r` e reiniciar o protetor): **0,75 → 6,0–7,3 FPS; 0,5 → 14,5–14,7; 0,35 → 26,6–27,0**. Como a cena é toda desfocada, a perda de nitidez é pouca (só serrilhado nas bordas do telhado e dos prédios, visto nas capturas); **ficou `DPR = 0.35`**. APK 218 KB. **Não testado:** temperatura e memória em horas com o bokeh (é a cena mais pesada), cenas com som, e o contador em casos de `BOOT_COUNT` zerado por flash.
- **Não testado:** uma atualização real de firmware (nenhum pacote disponível); a causa do desligamento do primeiro teste.

## Avaliação de repositórios do GitHub sobre o HY300 (lidos em 2026-12-01) [S = lido, não executado; V = conferido no aparelho]
**Como foi feito.** `gh search repos HY300` (~38 resultados); clonei 12 em área temporária, **sem executar nada**, e li README, estrutura e trechos de risco (busca por `fastboot flash/erase`, `dd of=`, `sunxi-fel`, `rkdeveloptool`, `mkfs`, avisos e backup). Não li cada arquivo dos repositórios grandes. **Pergunta:** a documentação deles é fraca e sugere mudanças que podem brickar sem diagnóstico seguro?

**Este aparelho [V]:** H713 (`sun50iw12p1`), Android 11 (`ADT-3/adt3:11/RP1A.201005.006/eng.projector.20240326`), kernel 5.4.99, modelo `HY300por`, `ProjectID=52` (0x34, painel 1280×720). Outros relatos mostram **a mesma sigla "HY300" em pelo menos três SoCs** (H713, RK3326, H726 com Android 14) e, mesmo no H713, kernels e placas diferentes (o `YuujiLab` cita kernel 4.9.170; o `well0nez` descreve DRAM e ajuste de PHY diferentes por placa).

| Repositório | Alvo | Avaliação [S] |
|---|---|---|
| `well0nez/allwinner-h713-linux` | H713 | Linux mainline no lugar do Android. Documentação muito extensa, com diário e status datado. **Dump completo antes de escrever** (o texto avisa que HDCP, MAC e série são únicos por unidade), `identify` que **para antes de gravar**, imagem de release **recusada** em placa sem perfil verificado, recuperação por FEL. Declara que o código foi **gerado por IA e não revisado**. A placa `hy300-pro` está "em teste, sem run verde" e lista Android 10; este aparelho é Android 11, então **a correspondência não é certa**. |
| `YuujiLab/HY300-H713-Research` | H713 | Muito bem documentado, com aviso honesto de variação de hardware. Conteúdo de **alto risco**: patch no `fastbootd` e no recovery, contorno do anti-rollback (`pst`), escrita em partições. O guia de Magisk faz backup só da `boot_a`; o dump completo está em outro documento. |
| `shift/sun50iw12p1-research`, `srgneisner/hy300-linux-porting` | H713 | Porte para Linux, enormes e assistidos por IA. O `srgneisner` usa linguagem de acusação ("SMOKING GUN", "fraude ilegal", "CFAA"), que o conteúdo não sustenta; **mas** registra por MitM `pb-api.aodintech.com` entregando anúncios na cena "ScreenSaver", o que **coincide com o que li no launcher** (seção "Protetor de tela"). |
| `micha102/hy300pro-debloat` | H713 | Um README, escrito com Deepseek, mais um pcap. Chama `com.hotack.writesn` de proxy: **na nossa build o `writesn` é uma tela de QR/número de série sem sockets nem proxy** (jadx do `SN_and_MAC.apk`, 773 classes, a maioria bibliotecas) e `com.hotack.silentsdk` **não está instalado**. O pcap deles mostra `proxy-host: pkg.opt360.net` e `store-api.aodintech.com`, então o relato pode valer para a build deles. |
| `gniax/magcubic-hy300-root` | Allwinner | **O de maior risco por documentação.** Root por `boot.fex` modificado dentro do firmware completo reempacotado; sem backup, sem identificação da placa, sem caminho de volta; só "pode brickar". |
| `mdzinh0/hy300-rk3326-clean-rom`, `BruBread/Hy300-Root`, `Hen-Dricks/HY300-Ultimate` | **RK3326** | Não se aplicam a este aparelho. O `mdzinh0` tem "Etapa 0: verificação de compatibilidade" e backup obrigatório; o `BruBread` tem playbook de segurança e script somente leitura. |
| `det-peralta/hy300-projector-settings` | **H726, Android 14** | Não se aplica: keystone por HIDL `IDisplayConfig` (transação 36), caminho diferente do daqui (SurfaceFlinger + `libkeystone`); depende de SELinux permissivo. |
| `krnsubmundoclan-web/projetor-hy300` | Android 11 Allwinner | Launcher como app de sistema (chave pública do AOSP), controle por celular com PIN, atualização com assinatura própria, botão de voltar à tela original, `AUDITORIA.md`. |

**Conclusão sobre a hipótese [S].** (1) "Mal documentados" **não vale** para os de H713: `well0nez` e `YuujiLab` têm backup, recuperação e avisos. (2) "Podem brickar" **vale**, mas pelas razões: **confusão de variante** (flashar imagem de outra placa ou de outro SoC), **guias curtos** de root/debloat sem backup nem identificação (`gniax`, `micha102`) e **afirmações sem evidência** que levam a ações de risco; e partes dos grandes são texto de IA com tom de certeza. (3) Há um **diagnóstico seguro** nesses projetos: a sonda `h713_probe` do `well0nez` (U-Boot que lê partições, DRAM de boot0 e o `display.bin` sem escrever na eMMC). **Não a executei:** exige colocar o aparelho em **FEL** (reset + cabo USB A–A) e carregar um binário de terceiros; a documentação dela diz que fan e lâmpada ligam durante o teste. Só valeria com o dono presente, com o backup em mãos (`backup/20261130/`) e depois de ler o código da sonda.

**Lacunas que esta documentação preenche [D/V]:** nenhum dos repositórios lidos menciona `factorySetPanelValue`, a cópia do `panel_config.ini` do `vendor` para a `Reserve0` por `ota.complete_ota_update`, a leitura do `MirrorMode` pelo `tvserver` no modelo do `vendor`, nem o fluxo `zeasn`/`360mads`/`pb-api.aodintech.com` do protetor de tela.

## Secure boot e verified boot (2026-12-17) [V/?]
Leituras só de leitura pelo `adb`, sem reiniciar:
- `/sys/class/sunxi_info/sys_info`: `sunxi_secure: normal` [V]. Indício de que o secure boot do SoC (eFuse que exige imagens assinadas) **não** está ativo [?]; o eFuse em si não foi lido.
- `ro.boot.secure_os_exist=0` (sem TEE). `ro.secure=1`, `ro.debuggable=0`, `ro.adb.secure=1`.
- AVB 2.0 **ativo e travado**: `ro.boot.vbmeta.device_state=locked`, `vbmeta_{a,b}`, `vbmeta_system_*`, `vbmeta_vendor_*` presentes. Uma imagem própria só inicia se o bootloader aceitar o `vbmeta`; a chave que ele confia é desconhecida.
- `ro.oem_unlock_supported=1`, `sys.oem_unlock_allowed=1`: pode haver destravamento do bootloader (não testado).
- Partições A/B (`androidboot.slot_suffix=_b`), `bootloader_{a,b}`, `env_{a,b}`, `Reserve0`.
- `/proc/cmdline` dá permissão negada ao shell; o mesmo conteúdo sai do `dmesg`.
- **Porta USB A (2026-12-17) [V/?]:** `otg_role: usb_device` (`/sys/devices/platform/soc@2900000/soc@2900000:usbc0@0/otg_role`), `4100000.udc-controller` em `not attached`; `ehci0/1/2` e `ohci0/1/2` sem dispositivos, e **um pendrive na porta A não foi detectado em nenhum controlador**. Indício de que a porta A é a OTG em modo dispositivo (não conclusivo: pendrive ou energia). Para ligar ao PC: cabo A–A **só de dados, sem o fio de 5 V**; um A–A comum pode danificar as portas. Validar antes com `adb devices` por USB.
- **FEL: não verificado.** Só se testa com o SoC reiniciado em modo de boot da ROM; o gatilho deste modelo é desconhecido.

## Estado atual e pendências (2026-11-30)
**Feito:** baseline de pacotes; lote 1 desativado (9 pacotes, reiniciado, menu de projeção abre sem erro); mapeamento das
props; decompilação do `services.jar` e do Settings; observação dinâmica e **guiada** de zoom, modo de projeção e
keystone (auto, calibração de ângulo e editor manual); análise de símbolos do SurfaceFlinger e do `libkeystone.so`.
Aparelho deixado com Auto On, calibrado nivelado (`angle_set=4`).

**Pendente, em ordem sugerida:**
1. Disassembler (`rizin`, `arm-linux-gnu-objdump`) e Ghidra 12.2 instalados (ver "Como reproduzir"). `libkeystone.so` lido em linhas gerais, construtores do SurfaceFlinger e o `case` 1050 do `onTransact` decompilados. Remetente do 1050 confirmado (Settings, `util/h.java`). Falta: o `float` de `ratio_tra_point`.
2. ~~Observação guiada~~ **feita** (seção acima). Sobra a inclinação lateral e o corpo de `PrjScreen.set_angle_offset` no
   `framework.jar`.
3. `tvserver` analisado (ver seção própria); gravador do `MirrorMode` identificado (Settings → `factorySetPanelValue` → `setLvdsConfig` → `saveConfig`). Falta: identificar quem zera o `.ini` no boot e quem reaplica `panelvalue` depois (experimento 1–6 confirmou a tabela e a reaplicação) e o formato da mensagem para o MIPS.
4. Ler `decompilado/HotackSettings` (telas Projection*/Correct*).
5. Controle remoto: **é IR** (ver "O controle remoto é IR"). Tabela de 14 botões medida; falta confirmar o protocolo (NEC?), quem trata o `F3` (Miracast) e se há ação possível para o `F4` (projeção). Rota para o celular: **Bluetooth HID funciona** (app Bluetooth Remote, ver a seção); falta medir quais teclas chegam e fazer o serviço da rota 3 (Wi-Fi) para keystone e modo de projeção.
6. Lote 2 de apps (decisão do Carlos: streaming, atualizadores/OTA). **Nada do lote 2 foi aplicado.**
7. Antes de qualquer flash/ROM: **backup do eMMC feito** (ver seção "Backup do firmware pelo ADB"; imagens em `backup/20261130/`, fora do git). Falta guardar uma cópia fora deste PC.
8. **Próximo passo:** testar o **FEL** (exige reiniciar; gatilho desconhecido) e descobrir a chave aceita no `vbmeta` (ver "Secure boot e verified boot"). Secure boot do SoC: indício de desligado.

**Desfazer o lote 1:** `adb shell pm enable <pacote>` (lista em `pacotes-baseline.txt`/seção 4.1 do handover).

## Arquivos
- `scripts/observar.sh` — observação só-leitura (mudanças de props + sysfs + logcat filtrado) em `logs/observacao-*/`.
- `pacotes-baseline.txt` — pacotes antes de qualquer mudança. `mapa-configuracoes.txt` — saída dos `grep`.
- `nativo/` — `libsurfaceflinger.so`, `libkeystone.so`, `surfaceflinger` · `decompilado/` — saída do jadx.
- `apks/` — HotackSettingsT08_QZ, SettingsAssist, TvSettings, DragonBox · `framework/` — `framework.jar`, `services.jar` ·
  `extraido/` — conteúdo descompactado (dados não confiáveis do aparelho).
- Lote 1 aplicado (9 pacotes `disable-user`), reiniciado, menu de projeção abre sem erro. Foco/keystone em uso real depois do lote:
  zoom, modos e keystone foram exercitados na observação guiada acima.
