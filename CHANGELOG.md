# Changelog

## 2.8.1-beta — Library Refresh

- The library gives covers more room. Continue reading uses a horizontal shelf, search opens on demand, and filters and sorting are managed in one sheet. The library menu contains history, queue and bulk selection. Storage and backups are unchanged.
- A biblioteca dá mais espaço às capas. Continue a leitura em uma faixa horizontal, abra a busca quando precisar e ajuste filtros e ordenação em um único painel. O menu da biblioteca reúne histórico, fila e seleção em lote. O banco de dados e os backups permanecem iguais.

## 2.8.1-beta — Library Refresh

- The library shows covers sooner. Continue reading from a single horizontal shelf, search series and issues on demand, and manage filters and sorting in one sheet. The library menu holds history, the queue and multi-select. Storage and backups are unchanged.
- A biblioteca dá mais espaço às capas. Retome as leituras em uma faixa horizontal, pesquise séries e edições pela lupa e ajuste os filtros e a ordenação em um único painel. O menu da biblioteca reúne histórico, fila e seleção em lote. O banco de dados e os backups permanecem iguais.

## 2.8.0-beta — Physical Collection

- Mark individual issues as **In collection**. A book icon identifies physical copies, and the **Physical collection** filter shows the total for the current universe. Ownership leaves reading history, next unread, ratings, folders, sagas and statistics unchanged.
- Room 9 → 10 adds ownership in place. Existing issues start unchecked. JSON backups preserve physical copies, and merging older backups keeps local marks.
- Marque edições com **Na coleção**. Um ícone de livros identifica os exemplares físicos e o filtro **Coleção física** mostra o total do universo atual. A marcação preserva o histórico, a próxima leitura, as notas, as pastas, as sagas e as estatísticas.
- A migração do Room 9 → 10 mantém os dados e inicia todas as edições sem marcação. O backup JSON preserva os exemplares e a mesclagem com backups antigos mantém as marcas locais.

## 2.7.1-beta — Visual Polish Update

- Refined typography, contrast, spacing and cover framing in both themes. The dashboard aligns metric values, improves chart labels and adapts to larger text. Navigation, features and the database stay unchanged.
- Ajustamos a tipografia, o contraste, os espaçamentos e o enquadramento das capas nos dois temas. O painel alinha os valores dos indicadores, facilita a leitura das legendas e se adapta a fontes maiores. A navegação, as funções e o banco de dados continuam iguais.

## 2.7.0-beta — Custom Library Folders

- Organize Marvel and DC series and issues in multiple shared folders. The library remembers All or Folders and supports alphabetical browsing, cover previews, folder filters and bulk edits.
- Unorganized updates automatically. Series and individual issues have separate memberships. Folder edits leave reading progress, next unread, sagas, ratings and statistics unchanged.
- Room 8 → 9 adds folders, membership links and a view preference in place. JSON v4 preserves folder names, IDs, timestamps and memberships. Older backups remain supported.
- Organize séries e edições da Marvel e da DC em várias pastas compartilhadas. A biblioteca lembra a escolha entre Todas e Pastas e oferece ordem alfabética, prévias de capas, filtros e edição em lote.
- Sem pasta se atualiza automaticamente. Séries e edições avulsas têm vínculos independentes. As pastas preservam o progresso, a próxima edição não lida, as sagas, as notas e as estatísticas.
- A migração do Room 8 para 9 adiciona pastas, vínculos e a preferência de visualização. O JSON v4 mantém nomes, identificadores, datas e vínculos das pastas, com suporte a backups antigos.

## 2.6.0-beta — Detailed Ratings

- **Overall, Story, Interior Art and Cover Art** each have an optional 0–5 score. The issue thumbnail shows the cover being rated. Clear one score without changing the other three or your reading history.
- Compare series and issues by category. PanelPath Wrapped shows cover rankings, publisher averages and cover versus interior comparisons for a reading year or all time.
- Room 7 → 8 preserves existing Overall scores and adds nullable detail scores in one migration. JSON imports and merges retain cover references and explicit artist roles. Reading and statistics CSVs include all four categories.
- **Geral, Roteiro, Arte interna e Capa** têm notas opcionais e independentes de 0 a 5. A miniatura mostra a capa avaliada. Apagar uma nota preserva as demais e o histórico de leitura.
- Compare séries e edições por categoria. O PanelPath Wrapped reúne as melhores capas, médias por editora e diferenças entre capa e arte interna por ano de leitura ou em todo o período.
- A migração preserva as notas antigas em Geral. Os backups JSON mantêm as referências de capa e os créditos disponíveis. Os dois arquivos CSV incluem as quatro categorias.

## 2.5.0-beta — Go to Next Unread

- **Go to Next Unread** keeps your last read, next unread and progress at the top of the series. Tap the button to scroll to the highlighted issue. It stays closed and unread.
- **Ir para a próxima não lida** mantém a última leitura, a próxima edição e o progresso no topo da série. Toque no botão para rolar até a edição destacada. Ela permanece fechada e não lida.

## 2.4.0-beta — Global Reading

- Reading history, streaks, goals and reminders now count Marvel and DC together. Libraries, sagas and ratings stay separate.
- If goals for the same period differ, choose which to keep. New single-universe JSON backups also include shared goals. Restoring one replaces those goals for both publishers.
- The statistics CSV combines reading activity while keeping series and ratings specific to the selected universe.

- Histórico, sequências, metas e lembretes agora somam as leituras da Marvel e da DC. Bibliotecas, sagas e avaliações continuam separadas.
- Se as metas do mesmo período forem diferentes, escolha quais manter. Os novos backups JSON de uma única editora também incluem as metas compartilhadas. Restaurar um desses arquivos substitui as metas das duas editoras.
- O CSV de estatísticas reúne a atividade das duas editoras e mantém as séries e avaliações do universo selecionado.

## 2.3.1-beta — Universe Selection Polish

- Refined the universe picker with local Marvel and DC vector marks, clearer typography, responsive cards, and subtle touch feedback.
- Extended the MOSAIK presentation to three seconds on a fresh launch.
- Refinado o seletor de universos com marcas vetoriais locais, cartões responsivos, tipografia mais equilibrada e resposta discreta ao toque.
- A apresentação da MOSAIK permanece visível por três segundos ao abrir o app.

[Release notes for Beta 2.3.1](release%20notes/RELEASE_NOTES_2.3.1-beta.md).

## 2.3.0-beta — Smart Reading Reminders

- Added optional smart and evening reading reminders in Settings, with Android permission and a test notification.
- Smart reminders use recent local reading habits. Evening reminders use a different daily draw between 18:45 and 22:35.
- Ongoing daily goals are checked at delivery. Reminders follow the selected universe and language and open an ongoing comic or the Dashboard.
- Adicionados lembretes de leitura inteligentes e noturnos, com permissão do Android e notificação de teste.
- Os lembretes respeitam o universo, o idioma e as metas diárias. Ao tocar, abra um quadrinho em andamento ou o Painel.

[Release notes for Beta 2.3.0](release%20notes/RELEASE_NOTES_2.3.0-beta.md).

## 2.2.0-beta — Update System

### English

- Added Settings → Updates with installed/latest versions, Beta channel, check status and time, release notes, and official GitHub APK downloads.
- Added semantic version ordering, beta/stable channel filtering, release pagination, a one-minute cache, and connection/API/rate-limit handling.
- Added Settings → Notifications as a visual preview with five disabled options and no permissions, delivery, background work, or saved preferences.
- Preserved Marvel/DC styling, English/Brazilian Portuguese, existing data, and manual Android installation.

### Português (Brasil)

- Adicionada a seção Configurações → Atualizações com versões instalada/disponível, canal Beta, status, data da verificação, novidades e download oficial do APK.
- Adicionadas comparação semântica, seleção de versões beta/estáveis, paginação, cache de um minuto e tratamento de conexão, API e limite do GitHub.
- Adicionada a seção Configurações → Notificações com cinco opções desabilitadas, sem permissões, envio, tarefas em segundo plano ou preferências salvas.
- Preservados os temas Marvel/DC, português/inglês, dados existentes e instalação manual no Android.

[Release notes for Beta 2.2.0](release%20notes/RELEASE_NOTES_2.2.0-beta.md).

## 2.1.0-beta — MOSAIK Brand Identity

### English

- Added the MOSAIK mark and “Powered by MOSAIK” to the splash screen, Settings footer, and About PanelPath.
- Added “Your universe. Your journey.” alongside the PanelPath logo on the splash screen and in About PanelPath.

### Português (Brasil)

- Adicionado o monograma da MOSAIK com “Powered by MOSAIK” à tela de inicialização, ao rodapé das Configurações e à seção Sobre o PanelPath.
- Adicionado “Seu universo. Sua jornada.” junto ao logotipo do PanelPath na tela de inicialização e na seção Sobre o PanelPath.

[Release notes for Beta 2.1.0](release%20notes/RELEASE_NOTES_2.1.0-beta.md).

## 2.0.0-beta — Marvel and DC

- Added a bilingual universe picker for fresh launches and in-app switching through Settings.
- Added a DC theme across shared screens and retained Marvel's red theme.
- Scoped libraries, ratings, reading queue, history, sagas, analytics, and goals by universe.
- Filtered Metron, Grand Comics Database, and Comic Vine results by publisher metadata.
- Added complete and per-universe JSON backups and scoped restoration with legacy JSON support.
- Added a one-time migration for previous installations and updated the tutorial, About screen, and setup guide.

[Release notes for Beta 2.0.0](release%20notes/RELEASE_NOTES_2.0.0-beta.md).

## 1.0.1-beta — Multi-API Update

- Added guest and authenticated access to the Grand Comics Database, plus Comic Vine as an alternative.
- Added provider selection, attribution, connection tests, setup guides, and configurable search priority and fallback.
- Added Metron username and password setup while preserving previously saved bearer tokens.
- Added paginated catalog results, short-lived caching, and request limits per provider.
- Preserved local collections and reading data through Room migration 5 → 6. JSON backups now include catalog identifiers and support imports of the previous format.

## 1.0.0-beta — First Public Beta

- Added English (United States) and Brazilian Portuguese, with language confirmation on first launch and a language selector in Settings.
- Added an eight-step guided tutorial through the app's main screens, with back, skip, and restart controls.
- Updated the launcher icon, Android splash screen, and welcome screens with the new PanelPath artwork.
- Added the public beta label in About. The application ID and Room schema remain compatible with the previous release.

## 0.6.0 — The Visual Update

- Redesigned Reading Analytics and the collection dashboard with editorial KPI cards, clearer charts, and a visual collection progress meter.
- Introduced a shared visual system for typography, colors, surfaces, covers, and reading progress.
- Refined the library, comic and series details, saga journeys, search, settings, and navigation.

## 0.5.1 — Data Portability & Metadata Fixes

### New Features

- Complete JSON backup, merge, and restoration with a safety copy before replacement.
- Reading data and reading statistics exports in UTF-8 CSV.
- Data & Backup settings with Android file pickers and sharing.
- Repair Library Metadata with progress and a summary.

### Bug Fixes

- Fixed series showing internal IDs by mapping the official detail response title.
- Recovered missing comic metadata and stored volume and publication date when available.
- Skipped repeat repair requests for unchanged records during the session.

### Improvements

- Restored data and preferences in a single database transaction.
- Kept backup and restore available offline. Metron credentials are excluded from backups.
- Added non-destructive Room migration 4 to 5 for metadata and preferences.
