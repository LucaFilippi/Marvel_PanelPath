# PanelPath

**Your comics. Your journey.** PanelPath is a free, open-source Android app for organizing and tracking Marvel comic book readings. **Beta 1.0.0** is the first public test version, with English (United States), Portuguese (Brazil), and a guided tutorial. [Download the beta](https://github.com/LucaFilippi/Marvel_PanelPath/releases/tag/v1.0.0-beta).

## Install on Android

1. Download the signed APK from the [Beta 1.0.0 release](https://github.com/LucaFilippi/Marvel_PanelPath/releases/tag/v1.0.0-beta) on a device running Android 8.0 or newer.
2. Open the APK and follow Android's installation prompts. If you have the official 0.6.0 build, install the beta over it to keep your data.
3. Open PanelPath, confirm your language, and follow or skip the tutorial. Use **Settings → Language** and **Settings → Help & Tutorial** to change these choices later.

Back up your reading data periodically during the beta. Please use [GitHub Issues](https://github.com/LucaFilippi/Marvel_PanelPath/issues) for bugs and suggestions. PanelPath is an independent project with no official affiliation with or endorsement from Marvel or Disney.

## Português (Brasil)

O PanelPath é um aplicativo Android gratuito e de código aberto para organizar e acompanhar leituras de quadrinhos da Marvel. A **Beta 1.0.0** traz português brasileiro, inglês e um tutorial que passa pelas principais telas do aplicativo.

- Busque quadrinhos e séries no Metron com seu token pessoal. A biblioteca manual funciona off-line.
- Organize a coleção, marque e avalie edições, monte sagas e defina ordens de leitura.
- Acompanhe seu histórico, estatísticas e metas diárias, semanais e mensais.
- Exporte, importe, mescle ou restaure seus dados em **Configurações → Dados e backup**.

Para instalar, baixe o APK assinado na [release oficial](https://github.com/LucaFilippi/Marvel_PanelPath/releases/tag/v1.0.0-beta), abra o arquivo no Android 8.0 ou mais recente e siga as instruções do sistema. Se você usa a versão oficial 0.6.0, instale a beta por cima para manter seus dados. Ao abrir o aplicativo, confirme o idioma e siga ou pule o tutorial. Use **Configurações → Idioma** e **Configurações → Ajuda e tutorial** para alterar essas escolhas.

Faça backups periódicos durante a beta e envie sugestões ou relatos pela [aba Issues](https://github.com/LucaFilippi/Marvel_PanelPath/issues). O PanelPath é um projeto independente, sem associação, patrocínio ou afiliação oficial com a Marvel ou a Disney.

## Features

- Create one local profile and use the app without an account or internet connection.
- Add comics manually; mark them Want to Read, Reading, or Completed.
- Browse the local library offline, filter by status, and view saved and completed counts.
- Search Marvel publisher series on Metron, browse paginated issues, view issue details, and save issues locally.
- Save a whole series as one Library entry without bulk saving its issues; browse its issues and known progress.
- Create, rename, delete, and reorder local Sagas containing series and individual issues. Include all available issues, specific loaded issues, or a numeric issue range for a series, and edit that membership later.
- Track Saga progress from unique issues with one reading status shared across the Library and every Saga. Continue Reading opens the next incomplete issue in the saved order.
- Rate issues from 0 to 5 stars, distinguish 0 from Not Rated, and browse expandable series reviews with filters and sorting.
- See reading totals, publication year averages, rating distribution, favorite decades, top series, and dated reading activity on the Dashboard.
- Configure, validate, replace, test, or remove a personal Metron API token.
- Choose your language during onboarding or in Settings. Restart the guided tour at any time without changing your collection.

## Stack and architecture

Kotlin, Jetpack Compose, Material 3, Navigation Compose, Room, DataStore, Android Keystore, Retrofit, OkHttp, Coroutines, StateFlow, and Coil. `PanelViewModel` coordinates UI state; `LibraryRepository` owns canonical issue records; `SagaRepository` owns saved series and ordered membership; `ProfileRepository` owns local profile preferences; `MetronRepository` handles documented read-only API calls; `TokenStore` encrypts the token using an Android Keystore AES-GCM key.

Room's `issues` table is the single authority for reading status, nullable rating, and activity dates. `inLibrary` distinguishes explicit Library entries from issues kept for a Saga, rating, or completed history. `saved_series` stores one record per Metron series, with its own Library flag. `sagas`, `saga_entries`, and `saga_tracked_issues` store ordered membership. Saga progress deduplicates issue IDs across entries. `reading_events` records first readings and rereads against canonical issue IDs, and `reading_goals` persists goals. Room migrations through schema 5 preserve older library data and preferences. Android string resources provide the English and Brazilian Portuguese interfaces. The confirmed language and tutorial completion are device-local preferences separate from Room and backup data.

## Open in Android Studio

1. Open this directory as an existing project in Android Studio.
2. Install Android SDK Platform 35 and a JDK 17 or later (Android Studio's bundled JDK works).
3. Let Gradle sync. The project uses Gradle 8.14 and Android Gradle Plugin 8.6.1.
4. Run the `app` configuration on an Android 8.0 (API 26) or newer device or emulator.

From a terminal, run `./gradlew assembleDebug` and `./gradlew testDebugUnitTest` (on Windows, use `gradlew.bat`). With an emulator or device connected, run `./gradlew connectedDebugAndroidTest` for Room migration and Saga integration tests.

## Metron token

Create a free account at [Metron](https://metron.cloud/) and generate a personal token in your account's API Tokens section. Enter it during setup or later in Settings. PanelPath sends it only in the `Authorization: Bearer` header to `https://metron.cloud/api/`. No shared developer token, backend, or cloud account is used. The app validates a candidate with a read-only publisher request before saving it. Online search requires a valid token; manual tracking does not.

The encrypted token is kept in app-private storage with a Keystore key. App backup is disabled. This reduces accidental exposure but cannot guarantee protection on a compromised device. Do not include tokens in issues, screenshots, logs, or commits.

## Metron API and attribution

Comic metadata and remote covers are provided by the [Metron Comic Book Database](https://metron.cloud/). PanelPath uses Metron's documented series and issue endpoints, publisher-name filter, bearer authentication, and pagination. See the [API documentation](https://github.com/Metron-Project/metron/blob/master/api/README.md). The MIT license in this repository covers only original PanelPath code, not Metron data, cover images, or trademarks.

## Limitations

- Online search requires the user's own Metron token and a network connection.
- Only one local profile is supported.
- Saved metadata stays in the local Room database; it is not synchronized with Metron collections.
- Search is focused on series whose publisher name matches Marvel in Metron's metadata.
- Adding all issues of a large series may take time and requires a network connection; the operation can be cancelled and commits membership only after all pages load. Selecting specific issues uses the pages currently loaded or previously cached local issues.
- Offline series browsing shows locally recorded issues. A Metron connection is required to discover additional issues.
- A series percentage is withheld when older issue records have not yet been associated with a Metron series ID.
- Historical activity uses recorded completion dates only. Older completed issues without dates are counted in totals but excluded from the monthly timeline.
- Publication year insights require an issue publication year. Unidentified manual series are grouped by their entered title and year.
- The app has no comic reader, downloads, or cloud backup.

## Version 0.4.4

Reading History is available from Library. It uses canonical completion dates, groups unknown dates separately, and filters by local series, saga, and date range. Marking an issue unread removes it from the timeline. Library issue cards offer quick actions and multi-selection; persisted Undo restores reading and queue fields only when a later reading action has not superseded them. Queue order and favorites work offline. Library filters and sorting survive restarts; local title search ignores case and accents.

Room schema 3 adds `issues.queued`, `issues.queuePosition`, and `saved_series.favorite` with safe defaults through migration 2→3. Existing identifiers, ratings, covers, memberships, and dates are preserved. Completion removes the issue from the queue atomically. No historical dates are invented. The Dashboard continues to derive activity from the same issue table.

Continue Reading can select only locally known issues; incomplete offline catalogs cannot identify issues that have not been loaded. Version 0.5.0 records first readings and rereads separately, including editable dates. The downloadable APK uses the existing debug signing configuration.
## Reading Analytics — Version 0.5.0

O Dashboard inclui as abas Overview, Activity, Habits, Goals e Forecast. As estatísticas de avaliações e da coleção continuam disponíveis pelo botão no topo. Os filtros de período, série, saga, editora e primeira leitura/releitura são compartilhados pelas cinco abas. Intervalos personalizados não aceitam datas futuras. Rankings e recordes refletem o filtro; use Todo o período para consultar os recordes históricos.

A tabela `reading_events` registra eventos independentes para o mesmo quadrinho canônico: ID único, quadrinho, data local, horário opcional, mês opcional para fontes de precisão mensal, criação, classificação de releitura e chave idempotente de envio. Série, editora e capas são resolvidas pelo quadrinho existente. O esquema Room 4 adiciona essa tabela e `reading_goals` pela migração 3→4. A migração importa uma conclusão por quadrinho já lido, preserva datas/horários registrados e deixa sem data os registros desconhecidos. O instante da importação é usado somente como criação do registro, nunca como data de leitura.

Marcar como lido cria um evento automático e atualiza progresso e fila na mesma transação. Repetir a ação sobre um quadrinho já lido não cria releitura acidental. Para registrar releituras, datas retroativas ou vários quadrinhos numa data, use Registrar leitura no Dashboard ou nos detalhes. A primeira leitura é determinada pela ordem cronológica; editar ou excluir registros reclassifica as releituras restantes. Excluir o último evento torna o quadrinho não lido, sem apagar sua avaliação ou cadastro. Marcar como não lido desfaz os eventos automáticos; eventos registrados explicitamente são preservados e devem ser corrigidos pelo histórico. Undo também restaura os eventos automáticos e não sobrepõe uma alteração posterior.

O volume total inclui releituras; quadrinhos únicos são deduplicados por ID. Datas desconhecidas entram apenas nos totais históricos e podem ser completadas em Activity. Semanas começam na segunda-feira. As médias incluem dias observados sem atividade, excluem dias futuros e não atribuem registros sem dia exato a uma data. Médias semanal e mensal são normalizadas a partir da diária (×7 e ×30,4375). Médias móveis usam até 7 ou 30 dias, limitadas ao início do período selecionado. Sequência atual considera uma leitura hoje ou ontem e é limitada pelo filtro global. Horários desconhecidos não entram na distribuição horária.

Metas diária, semanal, mensal e anual renovam seu período de calendário; a meta histórica pode ter prazo opcional. As projeções usam o ritmo dos últimos 7, 30 ou 90 dias dentro do filtro, ou um ritmo simulado. São estimativas; o ritmo pode conter releituras, e a previsão de conclusão pressupõe dedicar esse ritmo ao conteúdo escolhido. Totais desconhecidos são identificados como parciais. As comparações usam períodos de igual duração ou dois intervalos personalizados e não apresentam crescimento percentual quando a base é zero.

A funcionalidade é local e funciona offline, com observação reativa do Room, seleção de barras/pontos e dias do calendário para os registros correspondentes. Não utiliza novas APIs, serviços ou dependências de gráficos.
Arquivos novos: `ReadingAnalyticsScreen.kt`, `ReadingAnalyticsComponents.kt`, `ReadingPlanningPanels.kt`, `data/ReadingLog.kt`, `data/ReadingMetrics.kt`, `ReadingMetricsTest.kt`, `ReadingLogDatabaseTest.kt` e o esquema Room `4.json`. Integrações atualizadas: `MainActivity.kt`, `VersionTwoScreens.kt`, `ReadingHistoryScreen.kt`, `InsightsScreens.kt`, `data/LocalData.kt`, `data/SagaRepository.kt`, `data/ReadingAnalytics.kt`, `PanelDatabaseTest.kt` e `app/build.gradle.kts` (assets de esquemas para testes de migração).

Validação de Reading Analytics: 29 testes unitários e 10 testes instrumentados no emulador Pixel_10 / Android 16. Comando completo: `gradlew.bat testDebugUnitTest assembleDebug lintDebug connectedDebugAndroidTest`. Os testes cobrem migração com datas conhecidas/desconhecidas, reabertura do banco, avaliações e Sagas existentes, releituras, datas retroativas, edição/exclusão, submissão idempotente, Undo concorrente, viradas de mês/ano, médias, sequências, filtros, comparações, metas e projeções.
Também foram verificadas no emulador as cinco abas, os estados vazios, os formulários de registro de leitura e de meta, a navegação para Forecast e a apresentação do simulador. Após os ajustes visuais, `assembleDebug lintDebug` passou novamente. O lint mantém apenas avisos de dependências/target API/Kapt já existentes no projeto.


## Data & Backup (0.5.1)

In Settings, open **Data & Backup** to save complete JSON backups or UTF-8 reading data and statistics CSVs. The Android file picker controls the destination. Use Share after exporting to send an exported copy. JSON includes schema and app versions, a timestamp, connected data with original IDs, and personal preferences. Metron credentials are never read by the export code. Keep personal backup files private.

Open **Import Backup** from Settings or the first-run screen. Preview the validated contents before choosing **Merge Data** or **Restore Backup**. Merge remaps matching Metron IDs, preserves local records on conflict, and combines recorded readings and relationships without importing the same IDs twice. Restore requires confirmation and writes a recoverable on-device safety copy before replacing data. The latest safety copy can be opened on the backup screen. This works offline with JSON files up to 64 MiB. CSVs are for analysis, not restoration.

Room migration 4 → 5 adds issue publication dates, series and issue volumes, and a transactional store for profile and library view preferences. Existing preferences are copied from their previous local storage on first use. Under **Maintenance**, **Repair Library Metadata** retries incomplete records using their Metron IDs and reports which records were updated. Repair also runs automatically when an existing or newly configured token is available. Existing library, ratings, favorites, and reading history remain intact.
