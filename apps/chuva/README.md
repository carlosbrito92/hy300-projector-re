# chuva: protetor de tela "Janela na chuva" para o HY300

`DreamService` (`br.hy300.chuva/.RainDream`) que mostra uma cena three.js (janela de madeira à noite, abajur âmbar, gotas no vidro e chuva) dentro de um `WebView`, **sem rede**: o HTML e o three.js saem de `assets/` pelo `shouldInterceptRequest` em `https://appassets.local/`. Testado no HY300 (Android 11, WebView 83, Mali-G31). Resultados e limites: `DOCUMENTACAO-PROJETOR.md`, seção "Protetor de tela".

- `assets/index.html`: a cena (arte do usuário). Diferenças para o original: `importmap` trocado por `import` direto (o Chromium 83 não suporta `importmap`), `setPixelRatio(0.75)` fixo (a Mali-G31 não aguenta a resolução nativa, ~9 FPS) e recarga da página se o contexto WebGL for perdido.
- `assets/rua.html`: segunda cena, "Rastros na rua molhada (pixel art)" (arte do usuário; avenida molhada à noite, rastros de luz, ~320×180 ampliado sem suavização, paleta de 42 cores). Diferenças para o original: sem `importmap` (import direto), recarrega ao perder o contexto WebGL e `DPR = 0.5` fixo (a passada final com paleta e dithering a 1280×720 dava ~7 FPS; a 0,5× o passo de animação da própria cena, 15 FPS, é atingido, com a mesma imagem).
- `src/.../RainDream.java`: o serviço. Qualquer tecla ou toque encerra o protetor. A classe `Assets` é `static` de propósito: o `d8` deste ambiente falha com classe interna não estática.
- `src/.../RuaDream.java`: `br.hy300.chuva/.RuaDream`, subclasse do `RainDream` que só troca a página (`rua.html`). Os dois protetores aparecem no mesmo APK; escolha um com `screensaver_components`.
- `build.sh`: compila e assina `chuva.apk` com as ferramentas de `tools/` (git-ignorada). Baixa o three.js 0.160.0 do npm (conferindo o SHA-1) e cria a chave de depuração na primeira execução; nenhum dos dois é versionado.

## Instalar e ativar

```sh
./build.sh
adb -s <ip>:5555 install -r chuva.apk
adb -s <ip>:5555 shell settings put secure screensaver_components br.hy300.chuva/.RainDream   # ou br.hy300.chuva/.RuaDream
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
