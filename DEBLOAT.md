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

## Lote 2 — decisão sua (impacto funcional; **aplicado só em parte**, ver "Memória e decisão do lote 2")
**Aplicado em 2026-11-30 [V]:** `cm.aptoidetv.pt` e `com.htc.htcotaupdate` (`pm disable-user --user 0`; ambos confirmados em `pm list packages -d`; YouTube seguiu aberto). **Teste pendente:** reiniciar e abrir Settings > Projection setting. O restante da lista abaixo **não foi aplicado**.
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

## Memória e decisão do lote 2 (medido em 2026-11-30, **uma amostra**, com o YouTube TV aberto e mais nada) [V]
`MemTotal` 960 MB; `MemAvailable` ~376 MB (livre 168 MB + cache); swap em uso ~243 MB (zram, 29 MB físicos). Maiores consumidores (PSS):
`youtube.tv` **243 MB**, `system` 67, `systemui` 62, launcher 57, `gms.persistent` 37, `surfaceflinger` 33, `tv.settings` 29, **`toofifi` 16**, bluetooth 14,
teclado 9, `storeos` 6, `closedialog` 6, `huawei.connection` 6, `mphotool.airplay` 5. Só vale para esse cenário; com outros apps os números mudam.
- **Conclusão: o lote 2 quase não rende RAM.** Dos pacotes listados lá, só `com.htc.storeos` (~6 MB) e `com.htc.closedialog` (~6 MB) estão em memória; o resto
  (`htcotaupdate`, `softwinner.update`, `settingsassist`, `awlivetv`, Aptoide, Netflix, Disney+, Prime, HBO, WBD, Pluto, Office, Kodi, Nova, `bips`, `printspooler`, calculadora, música) está **parado**: desativar
  não libera memória. O que pesa de verdade é o app em uso (YouTube) e o sistema.
- **O custo real do conjunto de espelhamento** (`toofifi` + `huawei.connection` + `mphotool.airplay`) é ~26 MB em repouso, mais a questão de segurança acima.
- **Decisão recomendada (não aplicada ainda):**
  1. **Desativar (privacidade/segurança, sem custo funcional conhecido) [aplicado: Aptoide]:** `cm.aptoidetv.pt` (loja de terceiros). Opcional, só se você não usa: `com.htc.storeos` (loja do fabricante; ~6 MB).
  2. **OTA, decisão sua [aplicado: só `htcotaupdate`]:** `com.htc.htcotaupdate` e `com.softwinner.update` só deveriam ser desativados agora que há backup e para impedir sobrescrita não pedida; custo: sem correções do fabricante. O firmware já é de patch 2022-02-05.
  3. **Manter (conflito com a outra lista ou função desconhecida):** `com.softwinner.awlivetv`, `com.htc.closedialog` (está rodando, função desconhecida), `com.softwinner.settingsassist`.
  4. **Apps de streaming e demais (Netflix, Disney+, Prime, HBO, WBD, Pluto, Office, Kodi, Nova, calculadora, música, impressão):** é questão de gosto/espaço, não de RAM. Sugestão: só desativar o que você sabe que não usa.
  5. **Espelhamento (`toofifi`, `huawei.connection`, `mphotool.airplay`):** só mexer se você não usa espelhar a tela do celular; teste depois. Eles vêm antes do Miracast/AirPlay nativos, que ficam.
- Desativar em lotes pequenos e testar entre eles (`pm disable-user` é reversível com `pm enable`; agora há backup do eMMC em `backup/`).

## Anúncios na tela inicial (launcher)
O launcher embute um SDK de anúncios (`api.360mads.com`, HTTP) que pode exibir anúncios de ~7 s nos blocos da tela inicial e envia MAC e um id do aparelho na ativação. Não dá para desativar o launcher sem perder a tela inicial. Detalhes e opções em `DOCUMENTACAO-PROJETOR.md`, seção "Launcher: fundo preto e o anúncio na tela inicial".

## Google/Play Store em loop de login
O login pode ficar em loop neste firmware: o GMS cai ao atualizar a proteção contra reset de fábrica porque a ROM não define `config_persistentDataPackageName`, e o WebView (83) só pode ser o `com.android.webview` da ROM. Diagnóstico e o que funcionou em `DOCUMENTACAO-PROJETOR.md`, seção "Diagnóstico: login do Google / Play Store em loop". Dica prática: libere RAM (feche outros apps) antes de logar e prefira um método de 2FA que não dependa de aprovar no celular.

## Cuidados
- Recuperação por flash exige o botão sob a HDMI + cabo USB-A↔USB-A + ferramenta Allwinner **e o firmware original do seu
  modelo**. Baixe e guarde antes de arriscar qualquer coisa. Não grave firmware de outro modelo sem conferir SoC e placa.
- A Magcubic publicou comunicado sobre APKs específicos em alguns HY300 com chip 713; a lista aqui não foi analisada por
  malware. `eventuploadservice` e `writesn` merecem inspeção de permissões e tráfego (pendente).
