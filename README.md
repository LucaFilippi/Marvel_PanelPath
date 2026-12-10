# PanelPath

**Your universe. Your journey.** PanelPath is a free, open-source Android app developed by MOSAIK for organizing and tracking Marvel and DC comics. Each publisher has its own library, dashboard, history, sagas, ratings, and reading goals. [Download the Android beta](https://github.com/LucaFilippi/Marvel_PanelPath/releases/tag/v2.3.1-beta).

## Install on Android

Current version: **2.3.1-beta — Universe Selection Polish**.

1. Download the signed APK from [Beta 2.3.1](https://github.com/LucaFilippi/Marvel_PanelPath/releases/tag/v2.3.1-beta) on a device running Android 8.0 or newer.
2. Open the APK and follow Android's installation prompts. Install over the previous official beta to carry over your library, settings, and credentials.
3. On a new installation, confirm your language, choose Marvel or DC, and follow or skip the tutorial. Use **Settings** to switch universes, change your language, or restart the tutorial. Choose **Start without an external account** for guest search.

In **Settings → Updates**, check the installed version against official GitHub releases, review the changelog, and open the official APK download. The Beta channel includes stable and beta versions, ignores drafts, and compares semantic versions. Checks run only on request, with a one-minute cache and GitHub rate-limit backoff. Android installation remains manual.

In **Settings → Notifications**, allow Android notifications, choose smart and evening reading reminders, and send a test notification. Reading reminders depend on an unfinished daily goal in the selected universe. Set a daily goal in **Dashboard → Goals**.

Use [GitHub Issues](https://github.com/LucaFilippi/Marvel_PanelPath/issues) for bugs and suggestions.

## Português (Brasil)

Versão atual: **2.3.1-beta — Universe Selection Polish**.

**Seu universo. Sua jornada.** O PanelPath é um aplicativo Android gratuito e de código aberto, desenvolvido pela MOSAIK. Marvel e DC têm bibliotecas, históricos, sagas, avaliações, painéis e metas próprios. A interface está disponível em português do Brasil e inglês.

1. Baixe o APK assinado da [Beta 2.3.1](https://github.com/LucaFilippi/Marvel_PanelPath/releases/tag/v2.3.1-beta) no Android 8.0 ou mais recente. Para atualizar a beta oficial anterior, instale por cima para manter seus dados e configurações.
2. Em uma instalação nova, confirme o idioma, escolha Marvel ou DC e siga ou pule o tutorial. Troque de universo pelas **Configurações**. Você também pode reabrir o tutorial nessa tela.
3. Busque edições no Metron, GCD ou Comic Vine, ou cadastre-as manualmente. A biblioteca, o histórico e as metas funcionam off-line.

Em **Configurações → Atualizações**, compare a versão instalada com as versões oficiais do GitHub, veja as novidades e abra o download oficial do APK. O canal Beta inclui versões estáveis e beta, ignora drafts e compara versões semanticamente. A consulta ocorre somente ao tocar no botão, com cache de um minuto e espera em caso de limite do GitHub. A instalação no Android continua manual.

Em **Configurações → Notificações**, permita as notificações no Android, escolha os lembretes inteligentes e noturnos e envie uma notificação de teste. Os lembretes dependem de uma meta diária pendente no universo selecionado. Crie a meta em **Painel → Metas**.

Em **Configurações → Provedores de dados**, configure usuário e senha do Metron, e-mail e senha do GCD ou uma chave do Comic Vine. O GCD também oferece busca como visitante. A busca automática segue a ordem configurada e pode tentar outro serviço depois de uma falha. A busca usa metadados de editora e selo para limitar os resultados ao universo escolhido. As configurações e credenciais dos provedores são compartilhadas entre universos.

Em **Configurações → Dados e backup**, exporte o JSON completo ou somente Marvel ou DC. Os CSVs usam o universo ativo. O JSON preserva os identificadores e as preferências do perfil. Idioma, tutorial e configurações dos provedores permanecem no dispositivo, com credenciais protegidas pelo Android Keystore. Backups anteriores continuam compatíveis. Na restauração, o aplicativo cria uma cópia de segurança e substitui somente os universos contidos no arquivo.

Na atualização, registros antigos vão para Marvel por padrão. Metadados explícitos da DC movem o quadrinho ou a série e o histórico relacionado para DC. Sagas mistas são divididas entre as bibliotecas e metas antigas permanecem na Marvel. Se a instalação anterior não tiver dados identificados como DC, essa biblioteca começa vazia.

Para compilar, instale o Android SDK Platform 35 e o JDK do Android Studio. Execute `gradlew.bat :app:assembleDebug` para gerar o APK de desenvolvimento ou `gradlew.bat :app:assembleRelease` para gerar o APK de distribuição sem assinatura em `app/build/outputs/apk/release/`. Assine com a chave da distribuição para permitir a atualização de uma beta oficial.

O PanelPath é um projeto independente. Envie sugestões e relatos pela [aba Issues](https://github.com/LucaFilippi/Marvel_PanelPath/issues).

## Features

- Create one local profile and use the app without an account or internet connection.
- Add comics manually; mark them Want to Read, Reading, or Completed.
- Browse the local library offline, filter by status, and view saved and completed counts.
- Search Marvel or DC comics across three providers, browse paginated issues, view details, and save issues locally.
- Save a whole series as one Library entry without bulk saving its issues; browse its issues and known progress.
- Create, rename, delete, and reorder local Sagas containing series and individual issues. Include all available issues, specific loaded issues, or a numeric issue range for a series, and edit that membership later.
- Track Saga progress from unique issues with one reading status shared across the Library and every Saga. Continue Reading opens the next incomplete issue in the saved order.
- Rate issues from 0 to 5 stars, distinguish 0 from Not Rated, and browse expandable series reviews with filters and sorting.
- See reading totals, publication year averages, rating distribution, favorite decades, top series, and dated reading activity on the Dashboard.
- Configure and test individual provider credentials and choose the automatic search order.
- Choose your language during onboarding or in Settings. Restart the guided tour at any time without changing your collection.

## Stack and architecture

Kotlin, Jetpack Compose, Material 3, Navigation Compose, Room, DataStore, Android Keystore, Retrofit, OkHttp, Coroutines, StateFlow, and Coil. `PanelViewModel` coordinates UI state; `LibraryRepository` owns canonical issue records; `SagaRepository` owns saved series and ordered membership; `AppPreferences` owns local profile preferences; `ComicProviderManager` routes catalog requests to provider adapters that return common `CatalogSeries` and `CatalogIssue` models. `ProviderCredentials` uses a separate Android Keystore AES-GCM key per provider.

Room's `issues` table is the single authority for reading status, nullable rating, and activity dates. `inLibrary` distinguishes explicit Library entries from issues kept for a Saga, rating, or completed history. `saved_series` stores one record per saved series, with its own Library flag. `sagas`, `saga_entries`, and `saga_tracked_issues` store ordered membership. Saga progress deduplicates issue IDs across entries. `reading_events` records first readings and rereads against canonical issue IDs, and `reading_goals` persists goals. Room migration 5 → 6 adds nullable catalog identifiers, edition details, and series provenance. Existing local UUIDs, collection relationships, and Metron identifiers are retained. Namespaced catalog keys distinguish providers with overlapping numeric IDs. Cross-references provided by Metron can link records when the match is unambiguous. Similar titles, years, issue numbers, and edition metadata can flag a possible duplicate for the reader. Every reading table belongs to one Room database for the selected publisher. The activity session selects the universe, the navigation stack and view model are scoped by universe, and a common Compose palette provides both themes. Profile preferences and provider configuration are shared. Android string resources provide the English and Brazilian Portuguese interfaces. The confirmed language and tutorial completion are device-local preferences separate from Room and backup data.

## Open in Android Studio

1. Open this directory as an existing project in Android Studio.
2. Install Android SDK Platform 35 and a JDK 17 or later (Android Studio's bundled JDK works).
3. Let Gradle sync. The project uses Gradle 8.14 and Android Gradle Plugin 8.6.1.
4. Run the `app` configuration on an Android 8.0 (API 26) or newer device or emulator.

Run `./gradlew :app:assembleDebug :app:testDebugUnitTest` (on Windows, use `gradlew.bat`). With an emulator or device connected, run `./gradlew :app:connectedDebugAndroidTest`. To build an unsigned distribution APK, run `./gradlew :app:assembleRelease` and find it under `app/build/outputs/apk/release/`. Sign it with the existing distribution key to update an official beta installation.

## Data providers

| Provider | Setup | Coverage and limits |
| --- | --- | --- |
| Metron | In **Settings → Data providers**, enter your Metron username and password and test the connection. Previously saved bearer tokens are still accepted. | Marvel and DC series and issues, including external identifiers when supplied. [Metron API documentation](https://github.com/Metron-Project/metron/blob/master/api/README.md) |
| Grand Comics Database | Search as a guest or create a comics.org account, confirm your email, and enter the account email and password in PanelPath. | Marvel, Marvel UK, and DC catalog records. GCD currently documents 30 requests/hour for guests and 25/minute and 2,000/day for accounts. Guest access is subject to the provider's policy. [GCD API documentation](https://github.com/GrandComicsDatabase/gcd-django/wiki/API) |
| Comic Vine | Sign in to Comic Vine, copy your personal key from its API page, and paste it into PanelPath. | Alternative source for Marvel and DC volumes, issues, descriptions, and covers where available. PanelPath spaces requests and caps them conservatively. [Comic Vine API documentation](https://comicvine.gamespot.com/api/documentation) |

### How does automatic search work?

The default priority is **Metron → Grand Comics Database → Comic Vine**. Automatic mode skips services that require credentials you have yet to configure. When a service fails or is rate limited, the app tries the next available provider if fallback is enabled. A successful empty result can be retried in another provider using the same search term. Results and issue pagination stay with their source. The active universe filters search and detail results using provider publisher IDs and metadata. Incomplete results can be verified against the parent series. Crossovers with a clear publisher follow that publisher. Ambiguous or conflicting publisher metadata is excluded from automated catalog results. You can change the priority, select a provider directly, or disable fallback in **Data providers**.

### Can I use PanelPath without an external account?

Yes. New users can choose guest access to the GCD while its API offers it. Try a series title, or use a numbered query such as `Amazing Spider-Man #1`. The GCD series API is used for efficient issue previews. Open an issue to load its full catalog details and available cover. The library, reading history, ratings, goals, sagas, and backups remain available offline.

### What is in a backup?

JSON format 3 stores shared profile preferences and one or two universe sections keyed by `MARVEL` and `DC`. Each section includes local UUIDs, provider identifiers, reading history, ratings, sagas, and goals. Export the complete app or a single universe. CSV exports use the current universe. Merge matches records within each universe. Restore writes a local safety copy and replaces only the scopes present in the file. JSON formats 1 and 2 remain importable. Credentials, API settings, language, and tutorial completion stay on-device during an app upgrade.

### How does the beta migrate existing data?

The app opens the previous database with its existing Room migrations, then copies data into the two universe databases before opening the library. Unclassified records and existing goals default to Marvel. Explicit DC series and issues go to DC with their readings and membership. Mixed sagas keep a copy in each relevant universe. A tracked issue scoped to a different universe than its series becomes an individual saga entry there. The original database remains on-device after the one-time migration.

### Attribution and licenses

Metadata and cover links come from the provider identified on each record. Original PanelPath code uses the repository's MIT license. GCD metadata is CC BY-SA 4.0 except where noted. Cover rights remain with their respective rights holders, and GCD thumbnails are used for identification. Comic Vine data is used for this non-commercial app under its API terms. Use the source links in the app to open provider records. [Metron](https://metron.cloud/), [Grand Comics Database](https://www.comics.org/), [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), [Comic Vine](https://comicvine.gamespot.com/api/).

## Limitations

- Only one local profile is supported.
- Saved metadata stays in the local Room database and does not synchronize with provider accounts.
- Publisher filters cover Marvel, DC and recognized imprints. Catalog coverage and issue numbering can vary by provider.
- Adding all issues of a large series may take time and requires a network connection; the operation can be cancelled and commits membership only after all pages load. Selecting specific issues uses the pages currently loaded or previously cached local issues.
- Offline series browsing shows locally recorded issues. A connection to the record's catalog is required to discover additional issues.
- A series percentage is withheld when older issue records have not yet been associated with a catalog series ID.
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

In Settings, open **Data & Backup** to save complete JSON backups or UTF-8 reading data and statistics CSVs. The Android file picker controls the destination. Use Share after exporting to send an exported copy. JSON includes schema and app versions, a timestamp, original IDs, and personal preferences. Provider credentials are outside the backup data. Keep personal backup files private.

Open **Import Backup** from Settings or the first-run screen. Preview the validated contents before choosing **Merge Data** or **Restore Backup**. Merge remaps matching Metron IDs, preserves local records on conflict, and combines recorded readings and relationships without importing the same IDs twice. Restore requires confirmation and writes a recoverable on-device safety copy before replacing data. The latest safety copy can be opened on the backup screen. This works offline with JSON files up to 64 MiB. CSVs are for analysis, not restoration.

Room migration 4 → 5 adds issue publication dates, series and issue volumes, and a transactional store for profile and library view preferences. Existing preferences are copied from their previous local storage on first use. Under **Maintenance**, **Repair Library Metadata** retries incomplete records using their Metron IDs and reports which records were updated. Repair also runs automatically when an existing or newly configured token is available. Existing library, ratings, favorites, and reading history remain intact.
