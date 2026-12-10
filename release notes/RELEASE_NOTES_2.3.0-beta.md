# PanelPath v2.3.0-beta — Smart Reading Reminders

Public beta / Beta pública · Android 8.0+ · versionCode 14

## New Features

- Turn on reading reminders in Settings → Notifications. Allow notifications in Android and send a test notification to verify delivery.
- Smart reminders use your recent reading habits. Evening reminders use a time drawn daily between 18:45 and 22:35 local time. Enable either or both.
- Automatic reminders require an unfinished daily goal in Dashboard → Goals. Messages follow your selected language and Marvel or DC universe. Tap a notification to open an ongoing comic or the Dashboard.

## Improvements

- Reminders are limited to two per day, one per type, at least two hours apart. Completing or removing a daily goal cancels pending reminders when no other daily goal remains unfinished.
- Android may delay delivery during Doze and battery restrictions. Old reminders expire. Please open PanelPath again after an Android force-stop to restore scheduling.
- Existing libraries, histories and goals migrate to the new database schema in place.

## Português (Brasil)

Em **Configurações → Notificações**, permita o envio no Android, selecione os lembretes inteligentes e noturnos e envie uma notificação de teste. Os lembretes automáticos dependem de uma meta diária pendente em **Painel → Metas**. Ao tocar na notificação, o app abre uma leitura em andamento ou o Painel.

O horário noturno é sorteado diariamente entre 18h45 e 22h35. O lembrete inteligente depende de um padrão de leitura recente. O Android pode atrasar o envio em modo de economia de energia. Horários de dias anteriores não são reaproveitados.

[Download signed APK / Baixar APK assinado](https://github.com/LucaFilippi/Marvel_PanelPath/releases/download/v2.3.0-beta/PanelPath-v2.3.0-beta.apk)

Install over the previous official APK to keep your data. Instale por cima do APK oficial anterior para preservar os dados.

## Relatório técnico

- **Banco de dados:** migração Room 6 → 7 adiciona a tabela local `reading_habits`. Cada amostra aponta para um evento de leitura com exclusão em cascata. Registros históricos, retroativos ou importados não geram amostras. Edições de data/hora removem a amostra correspondente. O formato de backup não muda.
- **Algoritmo:** examina 30 datas locais, agrupa conclusões por hora e conta dias distintos. A faixa dominante precisa ocorrer em três dias ou mais, sem empate. O lembrete é agendado 15 minutos antes da mediana dos horários observados.
- **Agendamento:** AlarmManager nativo com alarmes inexatos, um por modalidade e um para renovar o dia. Recalcula com alterações de metas, leituras, preferências e universo, na retomada do app e após reinicialização, atualização ou ajuste de relógio/fuso. O disparo consulta a meta novamente. Um registro persistente por dia e modalidade evita duplicatas entre processos e reinícios.
- **Limitações:** nenhum horário é exato. Entregas fora da janela de 90 minutos ou da data local são descartadas. O app deve ser reaberto após uma interrupção forçada. Começa a aprender com conclusões registradas após instalar esta beta.

### Arquivos criados

- `ReadingReminders.kt` e `data/ReminderPolicy.kt` — agendamento, entrega, transições e análise dos hábitos.
- `values/reminder_strings.xml` e `values-pt-rBR/reminder_strings.xml` — controles, mensagens e variantes dos dois universos.
- `app/schemas/com.lucafilippi.panelpath.data.PanelDatabase/7.json` — esquema Room atualizado.
- `ReadingRemindersTest.kt` e `ReminderPolicyTest.kt` — cenários Android e regras de lembrete.
- `release notes/RELEASE_NOTES_2.3.0-beta.md` — notas de release e relatório técnico.

### Arquivos modificados

- `MainActivity.kt`, `UniversePicker.kt`, `UpdateSettingsScreens.kt` e `VersionTwoScreens.kt` — integração com configurações, seleção de universo e navegação pela notificação.
- `ReadingAnalyticsComponents.kt`, `data/ReadingLog.kt` e `data/LocalData.kt` — origem dos eventos, persistência e migração.
- `AndroidManifest.xml`, `app/build.gradle.kts` e `values/beta_strings.xml` — permissão, receiver e versionamento.
- `UpdateResourcesTest.kt`, `PanelDatabaseTest.kt` e `ReadingLogDatabaseTest.kt` — cobertura atualizada de permissões, migrações e origem das amostras.
- `README.md` e `CHANGELOG.md` — instruções e histórico da versão.

### Testes e build

- **59 testes unitários aprovados.** Incluem amostras insuficientes, empate entre horários, padrão dominante, limites do sorteio, fuso e data, intervalo de duas horas e seleção de mensagens sem repetição consecutiva.
- **28 testes Android aprovados.** Cobrem os dois tipos de disparo, meta ausente, concluída, parcial, alterada e removida, supressão por proximidade, persistência do sorteio, alternância de universo, mudança de fuso e idioma, origem de amostras, migrações e backups.
- No emulador Android 16, o APK assinado atualizou a beta 2.2.0 e preservou uma meta diária e um quadrinho. O diálogo do Android foi testado com recusa e concessão. As notificações de teste foram recebidas em inglês e português. O toque abriu o quadrinho em andamento e abriu o Painel na ausência de uma leitura. Após um reboot real do emulador, o alarme de renovação diária reapareceu sem abrir o app.
- Builds debug, androidTest e release aprovados. Lint sem erros, com 121 avisos. Três avisos adicionais são de textos antigos que ficaram sem uso e da grafia literal de “Com grandes poderes...”.
- A validação foi feita em emulador. Os disparos em horários específicos e as mudanças de fuso foram exercitados com relógio simulado nos testes Android.
