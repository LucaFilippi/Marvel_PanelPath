# PanelPath v2.2.0-beta — Update System

Public beta / Beta pública. Android 8.0+ (API 26), versionCode 13.

## New Features

- **Updates / Atualizações:** check official GitHub releases on demand, see installed/latest versions and the Beta channel, review the changelog, and download the official APK.
- **Notifications / Notificações:** preview five future notification options. Every switch is disabled. No notification permissions, scheduling, services, or saved preferences are added.

## Bug Fixes

- New update checks handle connection failures, GitHub errors and request limits, missing APKs, and devices already running a newer version.

## Improvements

- SemVer precedence covers beta numbering, stable releases, and build metadata; drafts and alpha/RC channels are excluded.
- All release pages are considered. Repeated checks use a one-minute cache; rate limits respect GitHub retry headers.
- English and Brazilian Portuguese interfaces reuse the existing Marvel and DC themes.
- No catalog credentials are sent to GitHub. No database schema or user data changes.

## Português (Brasil)

Em **Configurações → Atualizações**, verifique novas versões e abra o download oficial do APK. O canal Beta aceita versões beta e estáveis, ignora drafts e compara versões semanticamente. Os estados incluem aguardando, verificando, atualizado, nova versão, falha de conexão, erro no GitHub, limite de consultas e versão sem APK.

Em **Configurações → Notificações**, todas as cinco opções permanecem desabilitadas. O sistema de notificações estará disponível em uma atualização futura do PanelPath.

## Install / Instalação

Download [PanelPath-v2.2.0-beta.apk](https://github.com/LucaFilippi/Marvel_PanelPath/releases/download/v2.2.0-beta/PanelPath-v2.2.0-beta.apk), open it, and confirm installation in Android. Install over the previous official beta to retain existing libraries and preferences. Do not uninstall first.

Baixe o APK, abra-o e confirme a instalação no Android. Instale por cima da beta oficial anterior para preservar bibliotecas e configurações. Não desinstale primeiro.

## Limitations / Limitações

- Checks require internet access and GitHub availability. They run only when requested; there is no automatic background check.
- Release notes are displayed as text in the language supplied by the release author.
- Downloads open in an external browser; Android controls installation and its confirmation.
- The project currently provides dark Marvel and DC themes only.

## Implementation report / Relatório técnico

### Files created / Arquivos criados

- `app/src/main/java/com/lucafilippi/panelpath/data/AppUpdates.kt`: semantic versions, release models, GitHub access, cache, and error classification.
- `app/src/main/java/com/lucafilippi/panelpath/UpdateViewModel.kt`: lifecycle-aware update state and manual checking.
- `app/src/main/java/com/lucafilippi/panelpath/UpdateSettingsScreens.kt`: Updates and Notifications Compose screens.
- `app/src/main/res/values/update_strings.xml` and `values-pt-rBR/update_strings.xml`: English and Portuguese copy.
- `app/src/test/java/com/lucafilippi/panelpath/data/AppUpdatesTest.kt`: version, release, transport, caching, and rate-limit tests.
- `app/src/androidTest/java/com/lucafilippi/panelpath/UpdateResourcesTest.kt`: translations, permissions, and universe theme checks.
- `release notes/RELEASE_NOTES_2.2.0-beta.md`: release notes and delivery report.

### Files modified / Arquivos modificados

- `app/build.gradle.kts`: versionName 2.2.0-beta and versionCode 13.
- `MainActivity.kt`: navigation destinations and shared update ViewModel.
- `VersionTwoScreens.kt`: Settings entries for both screens.
- `app/src/main/res/values/beta_strings.xml`: current release name.
- `README.md` and `CHANGELOG.md`: installation, usage, and bilingual change history.

### Technical decisions / Decisões técnicas

- Reused OkHttp, Gson, coroutines, StateFlow, Compose, and existing theme components; no new dependencies or paid services.
- Kept networking and parsing in the data layer, check state in a dedicated ViewModel, and rendering in Compose.
- Used the releases list instead of the stable-only latest endpoint. Pagination and SemVer precedence select the greatest stable/beta version regardless of publication order.
- Restrict APK links to HTTPS on the official repository and the selected release tag. No tokens, automatic installation, or new Android permissions.
- Update state/cache are session-scoped; navigation and configuration changes retain the result. Cached reads retain the actual successful verification timestamp.
- The notification screen has five permanently disabled switches, no backing preferences, and no delivery or background components.
- Existing databases, application ID, signing lineage, and user storage formats remain unchanged.

### Testes unitários

- **53 testes aprovados**, incluindo oito novos testes de atualização.
- Cobertura: versão igual, anterior e superior; beta.2/beta.10; estável versus beta; metadados de build; versões inválidas; drafts e outros canais; release sem APK; links de download não oficiais; paginação fora da ordem semântica; cache e data da consulta; rede indisponível; HTTP 403/404/500/503; JSON inválido; limites primário/secundário e cabeçalhos de nova tentativa.

### Testes Android

- **26 testes aprovados** em emulador Android, incluindo três novos testes de recursos, temas e permissões.
- Mantidas as validações existentes de backup, banco de dados, histórico de leitura, provedores, migração e armazenamento dos universos.
- Confirmada a ausência de permissões de notificações, instalação de pacotes e alarmes exatos.

### Testes de interface e atualização

- Navegação entre Configurações, Atualizações e Notificações validada nas quatro combinações: Marvel/inglês, DC/inglês, Marvel/português e DC/português.
- As cinco opções de notificações permaneceram desabilitadas e desmarcadas em todas as combinações.
- Instalação do APK assinado 2.2.0-beta sobre a distribuição oficial 2.1.0-beta preservou o perfil e um quadrinho de exemplo, inclusive após trocar idioma e universo.
- Falha offline exibida corretamente; após restabelecer a conexão, uma consulta real, sem autenticação, à API oficial do GitHub apresentou a versão disponível e o estado atualizado.
- Capturas das duas telas nos quatro cenários, da falha offline e da consulta online inspecionadas durante a validação.

### Build e limitações da validação

- Builds release, debug e androidTest: **BUILD SUCCESSFUL**.
- Lint release: **zero erros e 118 avisos preexistentes**, sem novos avisos.
- APK alinhado e assinado com a identidade e a linhagem de distribuição existentes; assinatura verificada também para Android 8.0/8.1.
- Testes de interface realizados em emulador; não foram usados aparelhos físicos ou todas as versões do Android.
- A instalação continua manual pelo Android. As notas da versão aparecem como texto, no idioma fornecido pelo autor da release. Os temas existentes são escuros.
