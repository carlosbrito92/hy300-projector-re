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

## Estado
Diagnóstico estático e dinâmico do keystone/zoom/projeção feito; falta ler o código nativo (código 1050 e
`libkeystone.so`), foco e inclinação física, e o sinal do controle remoto. Lista completa na seção
"Estado atual e pendências" do documento.

## Outras referências
`shift/sun50iw12p1-research` (porte de Linux mainline para o H713): complementar, mas os docs de FEL/backup são não verificados e se contradizem; avaliação detalhada em `DOCUMENTACAO-PROJETOR.md`, seção "Avaliação de outro repositório".

## Licença
- **Scripts** (`scripts/`): [MIT](LICENSE).
- **Documentação** (`*.md`, `pacotes-baseline.txt`): [CC BY 4.0](LICENSE-DOCS.txt). Pode copiar e adaptar, citando este repositório.
- Nada do fabricante (binários, APKs, firmware, código decompilado) está aqui nem é licenciado por este repositório; marcas e nomes de produtos pertencem aos seus donos.
- Projeto independente de pesquisa sobre um aparelho próprio, **sem vínculo** com o fabricante. Os achados são relatos de leitura e observação com níveis de confiança declarados; **sem garantias**.

## Contribuir
Achados novos, correções e testes em outros modelos/builds são bem-vindos (issues e pull requests). Informe o build (`ro.build.display.id`) e marque o nível de confiança ([D], [V], [S], [?]). **Não envie** firmware, APKs ou dumps do fabricante nem dados pessoais (e-mail, MAC, número de série).

## Aviso
Desativar pacotes (`pm disable-user`) é reversível (`pm enable`), mas qualquer flash de firmware pode brickar o aparelho.
Guarde o firmware original antes. Sem garantias.
