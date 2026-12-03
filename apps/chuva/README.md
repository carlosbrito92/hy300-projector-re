# chuva: protetor de tela único com rodízio de cenas three.js para o HY300

`DreamService` único (`br.hy300.chuva/.RodizioDream`) que, **a cada boot, mostra a próxima cena** de `assets/cenas/*.html` (ordem alfabética, volta ao início no fim), dentro de um `WebView` e **sem rede**: o HTML e o three.js saem de `assets/` pelo `shouldInterceptRequest`. Dentro do mesmo boot a cena não muda; o contador é `Settings.Global.BOOT_COUNT`, guardado em `SharedPreferences`. Assim o usuário sabe o que esperar e não precisa de tela para escolher. **Acrescentar uma cena:** pôr outro `.html` em `assets/cenas/` (o prefixo numérico define a ordem) importando o three.js de `/three.module.min.js`, e recompilar. O primeiro boot depois da instalação mostra a primeira cena.

- `assets/cenas/01-chuva.html`: "Janela na chuva" (arte do usuário; janela de madeira à noite, abajur âmbar, gotas no vidro). Diferenças para o original: `importmap` trocado por `import` direto (o Chromium 83 não suporta `importmap`), `setPixelRatio(0.75)` fixo (a Mali-G31 não aguenta a resolução nativa), recarga ao perder o contexto WebGL.
- `assets/cenas/02-rua.html`: "Rastros na rua molhada (pixel art)" (arte do usuário; ~320×180 ampliado sem suavização, paleta de 42 cores). Mesmos ajustes, e `DPR = 0.5` fixo (a passada final a 1280×720 dava ~7 FPS; a 0,5× chega a 15 FPS, o teto da cena, com a mesma imagem).
- `src/.../RodizioDream.java`: o serviço. Qualquer tecla ou toque encerra o protetor. A classe `Assets` é `static` de propósito: o `d8` deste ambiente falha com classe interna não estática.
- `build.sh`: compila e assina `chuva.apk` com as ferramentas de `tools/` (git-ignorada). Baixa o three.js 0.160.0 do npm (conferindo o SHA-1) e cria a chave de depuração na primeira execução; nenhum dos dois é versionado.

## Instalar e ativar

```sh
./build.sh
adb -s <ip>:5555 install -r chuva.apk
adb -s <ip>:5555 shell settings put secure screensaver_components br.hy300.chuva/.RodizioDream
adb -s <ip>:5555 shell am start -n com.android.systemui/.Somnambulator   # inicia agora (teste)
```

## Persistir após reboot (patch do launcher)

O launcher (`com.htc.htclauncherhighenglishd08`) regrava `screensaver_components` com o protetor dele a cada boot. Sem o patch, a troca acima **não sobrevive ao reboot**. Aplique `scripts/patch-launcher-screensaver.sh` ao launcher instalado e reinstale (detalhes e testes em `DOCUMENTACAO-PROJETOR.md`):

```sh
P=$(adb -s <ip>:5555 shell pm path com.htc.htclauncherhighenglishd08 | tr -d '\r' | sed 's/package://')
adb -s <ip>:5555 pull "$P" launcher-original.apk          # guarde: é o caminho de volta
../../scripts/patch-launcher-screensaver.sh launcher-original.apk launcher-patched.apk
adb -s <ip>:5555 install -r launcher-patched.apk
```

## Reverter

```sh
adb -s <ip>:5555 shell settings put secure screensaver_components com.htc.htclauncherhighenglishd08/com.htc.screensaver.ScreenSaverService
adb -s <ip>:5555 uninstall br.hy300.chuva
adb -s <ip>:5555 install -r launcher-original.apk   # se aplicou o patch do launcher
```
