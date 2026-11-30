# Guia de limpeza (debloat) — Magcubic HY300

Para quem tem o mesmo modelo e quer remover/desativar o excesso de apps **sem root e sem flash**.
Testado em: tela "Sobre" `HY300por`, Android 11, build `UI_Veng.projector.20241211.154238`, SoC `sun50iw12p1` (Allwinner H713),
1 GB RAM / 8 GB flash, `persist.sys.prj.type=hy260`. Seu firmware pode diferir: **compare com o seu `pm list packages` antes**.

Confiança: **[V]** feito e verificado no aparelho · **[D]** confirmado lendo o código · **[?]** palpite pelo nome do pacote.

## Método (reversível)
Requer `adb` por rede (Configurações > Sobre > toque várias vezes em "Versão" > Opções do desenvolvedor > Depuração por rede/USB).
```bash
adb connect <ip>:5555
adb shell pm list packages -f > pacotes-baseline.txt     # guarde ANTES de qualquer mudança
adb shell pm disable-user --user 0 <pacote>              # desativa (não apaga)
adb shell pm enable <pacote>                             # desfaz
adb shell cmd package install-existing --user 0 <pacote> # se tiver sido desinstalado para o usuário 0
```
Não há `su` (sem root): só dá para **desativar**, não apagar. Um factory reset reativa tudo. [V]
Desative em lotes pequenos, reinicie (`adb reboot`) e teste o menu de projeção entre eles.

## Lote 1 — ferramentas de fábrica/teste (aplicado e reiniciado) [V]
Menu de projeção continuou abrindo sem erro após reiniciar. Foco/keystone em uso real **ainda não testados** depois do lote.

| Pacote | O que é | Observação |
|---|---|---|
| `com.softwinner.dragonatt` | ferramenta de teste Allwinner | [?] |
| `com.softwinner.dragonbox` | ferramenta de fábrica | [D] referencia `persist.sys.vafocus`: usada para calibrar/testar foco em fábrica |
| `com.softwinner.agingdragonbox` | teste de envelhecimento | [?] |
| `com.htc.hyk_test` | app de teste de fábrica | [?] |
| `com.hotack.writesn` | provável gravação de nº de série | [?] não inspecionei permissões |
| `com.htc.eventuploadservice` | provável telemetria | [?] **não confirmado**: permissões/tráfego não verificados |
| `android.rockchip.update.service` | sobra de SDK de outro fabricante de chip | [?] |
| `com.softwinner.awlogsettings` | configuração de logs | [?] |
| `com.android.egg` | easter egg do Android | — |

## NÃO desative (necessários para a projeção/UI) [D]
- `com.htc.htcsettings` (`HotackSettingsT08_QZ.apk`): **é a UI de keystone, zoom, projeção, brilho**; grava as propriedades e
  chama o SurfaceFlinger. Sem ele você perde o ajuste do projetor.
- `com.android.tv.settings` (TvSettings), `com.htc.htclauncherhighenglishd08` (launcher), `com.softwinner.awmanager`,
  `com.softwinner.provision`, `com.softwinner.tvvolume`.
- `com.softwinner.miracastReceiver` se usar espelhamento.
- `com.google.android.gms`, `gsf`, `com.android.vending` se quiser a Play Store.
- O keystone/foco **não** dependem de nenhum app de terceiros: a lógica está em `services.jar` e no SurfaceFlinger
  (ver `DOCUMENTACAO-PROJETOR.md`). Desativar apps não os afeta.

## Lote 2 — decisão sua (impacto funcional; **não aplicado**)
- **Atualizadores / OTA:** `com.htc.htcotaupdate`, `com.softwinner.update`. `com.softwinner.settingsassist` só tem as telas de
  OTA/recovery [D]. Desativar impede updates (houve relato de update que quebrou as Configurações) mas também correções.
- **Lojas:** `cm.aptoidetv.pt` (Aptoide 5.1.2, `targetSdk=27`, loja de terceiros: recomendo remover), `com.htc.storeos`
  (loja do fabricante; instalou Disney+ e Prime Video neste aparelho).
- **Streaming pré-instalado:** `com.netflix.mediaclient`, `com.google.android.youtube.tv`, `com.disney.disneyplus`,
  `com.amazon.amazonvideo.livingroom`, `com.hbo.hbonow`, `com.wbd.stream`, `tv.pluto.android`.
- **Outros:** `com.mobisystems.office`, `org.xbmc.kodi`, `org.courville.nova`, `com.htc.screensaver`, `com.htc.closedialog`,
  `com.android.music`, `com.android.calculator2`, `com.android.bips`, `com.android.printspooler`,
  `com.android.printservice.recommendation`, `com.softwinner.awlivetv`.

## Achado: `com.android.toofifi` (receptor de espelhamento, UID de sistema) [D, APK puxado e decompilado]
Não estava no `pacotes-baseline.txt`; aparece em `/data/app` (`firstInstallTime` 2026-11-29). **Não foi desativado.**
- **O que é:** receptor de projeção de tela sem fio (DLNA/UPnP via Cling, ijkplayer, libs do Huawei Cast+ como `libnstackx_*`,
  `libHwDeviceAuthSDK`), do fornecedor `mphotool.com` ("Feitu"); o código se identifica como `app_flavor=HanYingH713TVApp`.
  O pacote `com.mphotool.airplay` (AirPlay) segue o mesmo padrão de versão (`...2026092x`).
- **Por que preocupa:** `sharedUserId=android.uid.system` (UID 1000) e assinado com a **chave de teste pública do AOSP**
  (CN=Android, serial `b3998086d056cffa`, SHA-1 `27:19:6E:38:6B:87:5E:76:AD:F7:00:E7:EA:84:E4:C6:EE:E3:3D:FA`). Isso significa que
  **qualquer APK assinado com essa chave pública e com `sharedUserId` de sistema ganha UID 1000 neste firmware**, não só este app.
  Permissões: `INJECT_EVENTS`, `READ_FRAME_BUFFER`, `CAPTURE_VIDEO_OUTPUT`, `INSTALL_PACKAGES`/`REQUEST_INSTALL_PACKAGES`, câmera, microfone,
  localização, `SYSTEM_ALERT_WINDOW`, `RECEIVE_BOOT_COMPLETED`. Para receber/controlar espelhamento essas permissões se justificam;
  mas somadas ao UID de sistema o risco é alto se algum serviço dele aceitar entrada de rede.
- **Rede:** consulta atualização em `https://server.mphotool.com/MPAPI/System/CheckUpdate` (baixa um APK e pede instalação por
  intent, não vi instalação silenciosa) e tem uma tela "enviar log" que envia o **MAC** para `http://server.mphotool.com/FeituAppLogMgr/upview.php` (sem TLS).
- **Não foi verificado:** o que os serviços exportados aceitam pela rede local, nem se há tráfego automático. Tratar como pendência.
- **Antes de desativar:** o Miracast/AirPlay nativos (`miracastReceiver`, `airplaydmr2`) podem depender dele; teste o espelhamento depois.
  Desfazer: `pm enable com.android.toofifi`.

## Comparação com outra lista de debloat (um aparelho, um commit; vale como alerta, não como prova)
- Coincide com o lote 1 daqui (fábrica/teste) e com `android.rockchip.update.service`, `com.android.nfc`.
- Diverge: essa lista marca **"nunca desativar"** `com.softwinner.awlivetv`, `com.htc.closedialog`, `com.softwinner.update` e
  `com.softwinner.settingsassist`, que o lote 2 acima trazia como candidatos. Tratar esses quatro como **"só com teste"** até haver prova.

## Sobre os apps de streaming [V]
- **O Netflix instalado é o APK de celular** (8.121.2, só categoria `LAUNCHER`, sem `LEANBACK_LAUNCHER`), sem instalador
  registrado, apesar de o aparelho se declarar TV (`android.software.leanback`). Os outros apps de streaming são builds de TV.
- Base antiga: Google Play Services 21.48, patch de segurança 2022-02-05, YouTube TV 2.12.08.

## Memória
RAM total ~960 MB; livre logo após o boot oscila bastante (de ~360 MB a ~45 MB). Desativar serviços em segundo plano só mostra
ganho após reiniciar os apps/aparelho. [V]

## Cuidados
- Recuperação por flash exige o botão sob a HDMI + cabo USB-A↔USB-A + ferramenta Allwinner **e o firmware original do seu
  modelo**. Baixe e guarde antes de arriscar qualquer coisa. Não grave firmware de outro modelo sem conferir SoC e placa.
- A Magcubic publicou comunicado sobre APKs específicos em alguns HY300 com chip 713; a lista aqui não foi analisada por
  malware. `eventuploadservice` e `writesn` merecem inspeção de permissões e tráfego (pendente).
