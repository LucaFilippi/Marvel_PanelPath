# PanelPath 0.5.0 — Reading Analytics

## Novidades

- Dashboard com cinco abas: Overview, Activity, Habits, Goals e Forecast.
- Histórico de eventos com primeiras leituras, releituras, datas retroativas, horário opcional, edição e exclusão.
- Indicadores de volume, médias, dias ativos, crescimento, recordes e quadrinhos únicos.
- Gráficos interativos diários, semanais, mensais, anuais e acumulados, médias móveis de 7/30 dias e calendário de atividade por ano.
- Hábitos por dia da semana e horário, sequências de leitura, rankings e comparação entre períodos.
- Metas persistentes diárias, semanais, mensais, anuais e históricas.
- Projeções com referência de 7, 30 ou 90 dias, simulador e estimativas para séries, Sagas e biblioteca.
- Filtros compartilhados de período, série, Saga, editora e primeira leitura/releitura.
- Integração transacional com Biblioteca, Sagas, fila de leitura e Undo, com proteção contra alterações posteriores.

## Dados e compatibilidade

Room 3→4 adiciona reading_events e reading_goals. Datas antigas conhecidas são preservadas; registros sem data continuam sem data e podem ser completados em Activity. Avaliações, identificadores, capas, preferências, biblioteca e Sagas são mantidos. Migrações anteriores continuam suportadas.

Os cálculos distinguem volume de leituras e quadrinhos únicos. Dias futuros não entram nas médias. Registros sem dia exato não entram em gráficos diários ou sequências. Projeções são estimativas; catálogos incompletos são identificados como parciais. Tudo funciona localmente com os dados já armazenados.

## Validação

- 29 testes unitários aprovados.
- 10 testes instrumentados aprovados no Pixel_10 / Android 16, incluindo migração, reabertura do banco, releituras, metas e Undo.
- Build e lint aprovados; cinco abas e formulários verificados visualmente no emulador.

## Instalação

Baixe PanelPath-0.5.0-debug.apk nos assets deste release. O APK utiliza a assinatura de debug empregada nos releases anteriores e requer Android 8.0 ou superior.
