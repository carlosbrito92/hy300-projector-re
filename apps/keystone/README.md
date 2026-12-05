# keystone: manda os 4 cantos do keystone ao SurfaceFlinger (uid de sistema)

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
