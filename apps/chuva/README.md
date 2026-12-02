# chuva: protetor de tela "Janela na chuva" para o HY300

`DreamService` (`br.hy300.chuva/.RainDream`) que mostra uma cena three.js (janela de madeira à noite, abajur âmbar, gotas no vidro e chuva) dentro de um `WebView`, **sem rede**: o HTML e o three.js saem de `assets/` pelo `shouldInterceptRequest` em `https://appassets.local/`. Testado no HY300 (Android 11, WebView 83, Mali-G31). Resultados e limites: `DOCUMENTACAO-PROJETOR.md`, seção "Protetor de tela".

- `assets/index.html`: a cena (arte do usuário). Diferenças para o original: `importmap` trocado por `import` direto (o Chromium 83 não suporta `importmap`), `setPixelRatio(0.75)` fixo (a Mali-G31 não aguenta a resolução nativa, ~9 FPS) e recarga da página se o contexto WebGL for perdido.
- `src/.../RainDream.java`: o serviço. Qualquer tecla ou toque encerra o protetor. A classe `Assets` é `static` de propósito: o `d8` deste ambiente falha com classe interna não estática.
- `build.sh`: compila e assina `chuva.apk` com as ferramentas de `tools/` (git-ignorada). Baixa o three.js 0.160.0 do npm (conferindo o SHA-1) e cria a chave de depuração na primeira execução; nenhum dos dois é versionado.

## Instalar e ativar

```sh
./build.sh
adb -s <ip>:5555 install -r chuva.apk
adb -s <ip>:5555 shell settings put secure screensaver_components br.hy300.chuva/.RainDream
adb -s <ip>:5555 shell am start -n com.android.systemui/.Somnambulator   # inicia agora (teste)
```

## Reverter

```sh
adb -s <ip>:5555 shell settings put secure screensaver_components com.htc.htclauncherhighenglishd08/com.htc.screensaver.ScreenSaverService
adb -s <ip>:5555 uninstall br.hy300.chuva
```
