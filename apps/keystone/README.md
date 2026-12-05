# keystone: cantos do keystone, rotação de 90° e página de controle pelo celular (uid de sistema)

`br.hy300.keystone` tem `sharedUserId=android.uid.system` e é assinado com a chave de plataforma (`tools/apk/keys/`, git-ignorada; é a chave de teste pública do AOSP, a mesma do launcher patchado). Existe porque o `adb shell` (uid 2000) **não pode** chamar a transação 1050 do SurfaceFlinger (`Operation not permitted`), e o app de Configurações, que roda como uid 1000, pode.

Receptor `SetReceiver`, protegido por `android.permission.DUMP` (só o `shell` e o sistema mandam):

```sh
adb shell am broadcast -n br.hy300.keystone/.SetReceiver -a br.hy300.keystone.SET --es v "lbx,lby,ltx,lty,rtx,rty,rbx,rby"
```

Ações prontas (mesmo receptor, sem `--es`):

```sh
adb shell am broadcast -n br.hy300.keystone/.SetReceiver -a br.hy300.keystone.ROT90    # guarda cantos + Auto, desliga o Auto, gira 90° horário
adb shell am broadcast -n br.hy300.keystone/.SetReceiver -a br.hy300.keystone.NORMAL   # restaura o que o ROT90 guardou
```

`ROT90` só guarda o estado anterior na primeira vez (repetir não o sobrescreve com o já girado); `NORMAL` sem rotação ativa não faz nada. O estado fica em `SharedPreferences` do app. **O `result=0` do `am broadcast` não prova que o app executou**: no aparelho, uma vez, o processo foi morto pelo `lowmemorykiller` no instante da entrega e a `NORMAL` se perdeu sem erro; sempre conferir as props (`getprop persist.sys.tpryauto` e `persist.display.keystone_*`) e repetir se preciso.

Os 8 valores do `SET` são inteiros em milésimos da tela, 0 a 999 (mesma unidade e ordem de `persist.display.keystone_*`). O app soma 0,5 antes de converter, porque o SurfaceFlinger trunca `float*1000` ao gravar as props.

- Valores normais (nivelado, zoom 80%) deste aparelho em 2026-12-05: `166,165,179,179,179,179,165,165`.
- **Rotação de 90° no sentido horário** (conteúdo em paisagem de pé, projetor de lado): `342,999,658,0,342,999,658,0`.
- Os valores vão para props `persist`, então sobrevivem a um reinício. O **Auto** do keystone (`persist.sys.tpryauto=1`) os reescreve; é preciso desligá-lo antes.

Build: `./build.sh` (precisa de `tools/`). Instalar: `adb install -r keystone.apk`.

## Página de controle pelo celular (rota 3)

O app sobe um servidor HTTP na **porta 8300** a cada boot (`BootReceiver` → serviço em primeiro plano `Servidor`, para resistir ao `lowmemorykiller`). Para ver o endereço, abra a tela do app: `adb shell am start -n br.hy300.keystone/.MainActivity` (mostra `http://<ip>:8300/?t=<token>` na parede). Abra esse endereço no navegador do celular e salve como atalho. O IP vem por DHCP; vale reservá-lo no roteador.

- **Token:** 128 bits aleatórios, gerados na primeira execução e guardados no app; exigido em toda requisição (403 sem ele). Não é versionado nem registrado no log.
- **Rotas:** `GET /` (página com os botões "Girar 90°" e "Normal"), `GET /status`, `POST /rot90`, `POST /normal`. Nada mais: sem arquivos, sem comandos livres, corpo e cabeçalhos ignorados.
- **Risco aceito:** HTTP sem TLS na LAN, num processo de uid de sistema. Quem enxergar o tráfego da rede vê o token. As ações só mexem no keystone.
- Um cliente por vez, com tempo limite de 3 s por conexão.

```sh
curl "http://<ip>:8300/status?t=<token>"
curl -X POST "http://<ip>:8300/rot90?t=<token>"
```

Diferente do broadcast do ADB, a rota HTTP **confere as props** depois de aplicar (repete uma vez se não bateram) e devolve erro 500 se continuarem erradas.

## Botão de projeção do controle IR (alterna o giro)

`BotaoProjecao` (thread do `Servidor`) lê os eventos do controle IR direto do kernel e, a cada aperto do botão de projeção (`KEY_OPEN` = 134, comando IR `0x93`, `F4` no Android; o sistema não faz nada com ele), alterna girar e voltar ao normal. Acha o dispositivo pelo nome (`sunxi-ir-uinput`, em `/sys/class/input/eventN/device/name`) porque o número muda entre boots. Funciona porque os nós `/dev/input/event*` são legíveis por todos e o SELinux está `Permissive` neste aparelho. O app só observa: a tecla continua chegando ao Android. Só o aperto conta (`value=1`); a repetição de quem segura o botão é ignorada, e a leitura é refeita sozinha se falhar.

**Limite conhecido:** no YouTube, o dono relatou que o vídeo reiniciou ao girar. O log de 18 giros (9 pares, de 15:46 a 15:47, com YouTube e outro app) **não mostra** `Video surface changed`, `MediaSession` recriada nem troca de atividade nos 6 s seguintes a nenhum giro, então a causa **não está explicada** [?]. Não se sabe se foi o giro (o log só vê o ciclo de vida das atividades e as mensagens do player do YouTube) ou outra ação. Um reinício anterior, esse sim explicado, veio da tela do app cobrindo o YouTube (`MainActivity` aberta por `am start`): evitar abri-la com vídeo tocando.

