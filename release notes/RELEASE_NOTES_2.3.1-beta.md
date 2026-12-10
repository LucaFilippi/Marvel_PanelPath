# PanelPath v2.3.1-beta — Universe Selection Polish

Public beta / Beta pública · Android 8.0+ · versionCode 15

- The universe picker has a dark editorial layout, offline Marvel and DC vector logos, a more compact heading, and cards that respond to touch. The cards are stacked on compact screens and side by side on wide screens.
- The original MOSAIK presentation stays on screen for three seconds on a fresh launch.
- O seletor tem fundo escuro, logotipos vetoriais locais da Marvel e da DC, tipografia mais compacta e resposta discreta ao toque. Os cartões ficam empilhados em telas compactas e lado a lado em telas amplas.
- A apresentação da MOSAIK é exibida por três segundos ao abrir o app.

[Download signed APK / Baixar APK assinado](https://github.com/LucaFilippi/Marvel_PanelPath/releases/download/v2.3.1-beta/PanelPath-v2.3.1-beta.apk)

## Artwork / Recursos gráficos

The publisher marks identify their respective catalogs in this independent app. Wikimedia Commons classifies the source files as public domain for copyright and flags the marks as trademarks. The Android VectorDrawables retain the original paths, proportions, colors, and transparency. [Marvel source](https://commons.wikimedia.org/wiki/File:Marvel_logo_(version_2).svg) · [DC source](https://commons.wikimedia.org/wiki/File:DC_2024_flat.svg)

## Validação

- APK assinado instalado sobre a versão oficial 2.3.0, preservando a preferência de idioma.
- Logotipos validados em modo offline, com limites vetoriais iguais aos arquivos de origem e proporções renderizadas de 180 × 81 px para Marvel e 83 × 83 px para DC no celular testado.
- Seletor validado em 360 e 900 dp, e em 320 dp com fonte a 130%. Seleção de Marvel e DC, troca de universo em Configurações e português/inglês conferidos em emulador Android 16.
- A amostragem de quadros no emulador indicou aproximadamente três segundos de apresentação (3,44 s observados). O atraso configurado é de 3.000 ms. A troca de universo continuou pelo fluxo existente.
- Builds debug, androidTest e release aprovados, com 59 testes unitários e 28 testes Android. Lint sem erros, com 122 avisos, incluindo um novo aviso sobre o comprimento do traçado vetorial original da DC.
- Alterações de código de interface limitadas a `UniversePicker.kt`, aos dois vetores locais e ao valor do atraso na `MainActivity.kt`. A versão foi atualizada no Gradle, changelog e documentação de distribuição.
