[English](README.md) · [Português (Brasil)](README.pt-BR.md)

# PanelPath

*Seus quadrinhos. Seu universo. Sua jornada.*

O PanelPath é um aplicativo Android gratuito e de código aberto da MOSAIK para acompanhar suas leituras de quadrinhos. Escolha Marvel ou DC, encontre uma série e guarde as próximas edições que quer ler. Cada universo tem biblioteca, sagas e avaliações próprias. O histórico, as sequências e as metas de leitura incluem as duas editoras. Se houver metas diferentes para o mesmo período, escolha quais manter.

[Baixar a beta para Android](https://github.com/LucaFilippi/Marvel_PanelPath/releases/tag/v2.8.1-beta) · [Novidades da versão 2.8.1](release%20notes/RELEASE_NOTES_2.8.1-beta.md) · [Histórico de versões](CHANGELOG.md)

## Da busca à biblioteca

| Escolha um universo | Encontre um quadrinho | Explore sua biblioteca |
| :---: | :---: | :---: |
| [<img src="docs/screenshots/universe.png" width="220" alt="Cartões de seleção da Marvel e da DC">](docs/screenshots/universe.png) | [<img src="docs/screenshots/discover.jpeg" width="220" alt="Resultados da busca por Iron Man">](docs/screenshots/discover.jpeg) | [<img src="docs/screenshots/library.jpeg" width="220" alt="Séries salvas filtradas por status de leitura">](docs/screenshots/library.jpeg) |

Busque pelo título da série ou pelo número da edição, como em `Amazing Spider-Man #1`. Salve uma série inteira como um único item da biblioteca, adicione edições avulsas ou cadastre um quadrinho à mão. Sua coleção, seus favoritos e sua fila de leitura ficam disponíveis offline.

## Monte uma ordem de leitura e acompanhe seu progresso

| Organize uma saga | Avalie uma edição | Consulte sua atividade |
| :---: | :---: | :---: |
| [<img src="docs/screenshots/sagas.jpeg" width="220" alt="Duas sagas personalizadas com barras de progresso">](docs/screenshots/sagas.jpeg) | [<img src="docs/screenshots/ratings-260.png" width="220" alt="Geral e Roteiro com quatro estrelas, Arte interna com três e Capa com cinco">](docs/screenshots/ratings-260.png) | [<img src="docs/screenshots/activity.jpeg" width="220" alt="Gráfico de leituras e calendário de atividade">](docs/screenshots/activity.jpeg) |

- **Pastas personalizadas.** Abra **Biblioteca → Pastas → + Nova pasta** para organizar Marvel e DC juntas. Use **Adicionar conteúdo** para selecionar séries e edições ou mantenha um cartão pressionado na biblioteca para escolher várias pastas. Um traço indica que apenas parte dos itens selecionados está na pasta. Deixe essa opção como está para manter os vínculos.
- **Sem pasta** reúne séries sem pasta e edições salvas que estão fora de qualquer pasta, assim como suas séries. Cada série ocupa uma entrada. Adicione uma edição avulsa para destacá-la, inclusive na mesma pasta. Remover um item da pasta ou excluir a pasta preserva os quadrinhos e o progresso.
- **Atalhos da biblioteca.** Use a lupa para buscar títulos e números de edições. O menu de três pontos ao lado dos filtros reúne o histórico, a fila e a seleção em lote. O botão **+** adiciona uma edição manualmente.
- **Coleção física.** Toque em **Na coleção** nos detalhes da edição ou use o ícone de livros no cartão. Em **Minha biblioteca**, abra **Filtros e ordenação**, escolha **Coleção física** e toque em **Aplicar** para ver seus exemplares e o total do universo atual. O progresso de leitura é independente.
- **Sagas.** Organize séries e edições avulsas na ordem em que quer ler. Se uma edição aparecer em duas sagas, marcá-la como lida atualiza ambas. **Continuar leitura** abre a próxima edição pendente.
- **Avaliações detalhadas.** Dê notas independentes de 0 a 5 para **Geral**, **Roteiro**, **Arte interna** e **Capa**. Toque em **×** para apagar só aquela nota. Zero conta como nota. Qualquer linha pode ficar em branco, inclusive Geral. As notas antigas ficam em Geral.
- **PanelPath Wrapped.** Em **Painel → Coleção**, veja as melhores capas e séries, o total de capas com cinco estrelas e as médias por editora. Escolha o ano de leitura ou todo o período. Cada edição conta uma vez por ano, com as notas atuais. Todo o período inclui capas avaliadas antes da leitura. A diferença média entre capa e arte interna considera apenas edições com as duas notas. Quando uma delas recebe cinco estrelas e a outra fica abaixo, a edição aparece nos destaques.
- **Ir para a próxima não lida** mantém a última leitura, a próxima edição e o progresso no topo da série. Toque no botão para rolar até a edição destacada. Ela permanece fechada e não lida.
- **Painel.** Registre primeiras leituras e releituras, consulte o calendário de atividade e compare seu ritmo com uma meta diária, semanal, mensal ou anual. A previsão estima quando você poderá terminar.
- **Lembretes.** Crie uma meta diária em **Painel → Metas** e ative os lembretes inteligentes ou noturnos em **Configurações → Notificações**. Os inteligentes aprendem com seus horários recentes de leitura. Os dois tipos verificam se ainda há uma meta diária pendente considerando as duas editoras.

## Primeiros passos no Android

1. Abra a [página da v2.8.1-beta](https://github.com/LucaFilippi/Marvel_PanelPath/releases/tag/v2.8.1-beta), baixe o APK assinado na seção **Assets** e abra o arquivo no Android 8.0 ou superior. Para manter a coleção ao atualizar, instale por cima da beta oficial anterior.
2. Escolha português do Brasil ou inglês e selecione um universo. Use o acesso de visitante para experimentar a busca ou comece a biblioteca cadastrando um quadrinho à mão.
3. Troque de universo em **Configurações**. Para consultar novas versões oficiais, abra **Configurações → Atualizações**. Você pode ler as novidades antes de baixar o APK.

## Catálogos e backups

**A busca nos catálogos** precisa de conexão com a internet. Em **Configurações → Provedores de dados**, escolha a ordem de busca e se o app deve tentar outro provedor quando houver falha. O Metron aceita usuário e senha, o Grand Comics Database permite acesso como visitante ou com conta, e o Comic Vine usa uma chave pessoal de API.

**Os backups** funcionam offline. O backup JSON completo inclui pastas vazias e todos os vínculos. O arquivo de um universo inclui as pastas vazias e as pastas e vínculos daquele universo. Mesclar um backup antigo preserva suas pastas. Exporte os dois universos ou apenas um em JSON e confira o conteúdo antes de mesclar ou restaurar. A restauração cria uma cópia de segurança local e substitui apenas os universos presentes no arquivo. Os novos backups JSON incluem as metas globais mesmo ao exportar uma só editora. Restaurá-los substitui essas metas. O CSV de estatísticas reúne a atividade global e as séries e avaliações da editora ativa. O CSV de dados de leitura abrange a editora ativa. As credenciais dos provedores ficam no aparelho. O PanelPath registra suas leituras e não hospeda páginas de quadrinhos.

## Compilar a partir do código-fonte

Abra o projeto no Android Studio com o Android SDK Platform 35 e o JDK 17. O app usa Kotlin, Jetpack Compose e Room. No Windows, use `gradlew.bat` no lugar de `./gradlew`.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
# Com um emulador em execução ou um aparelho conectado
./gradlew :app:connectedDebugAndroidTest
```

## Créditos e licença

A MOSAIK desenvolve o PanelPath. O código original está disponível sob a [licença MIT](LICENSE). As marcas Marvel e DC e as capas dos quadrinhos pertencem aos respectivos titulares. Cada registro de catálogo identifica sua fonte. Os metadados do GCD usam a licença [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), salvo indicação em contrário. Os dados do Comic Vine seguem os [termos da API](https://comicvine.gamespot.com/api/).

[Relatar um problema ou sugerir um recurso](https://github.com/LucaFilippi/Marvel_PanelPath/issues) · [Notas de versão](release%20notes)
