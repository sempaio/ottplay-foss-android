# STARLINK IPTV — Port Android baseado no MaterialTV

## Objetivo confirmado
Criar um aplicativo Android independente chamado **STARLINK IPTV**, usando o projeto [MaterialTV](https://github.com/hasan-ege/MaterialTV) como base funcional e preservando sua organização original de telas, navegação, categorias e recursos. A identidade visual será STARLINK (preto, azul/ciano neon e detalhes magenta), usando a imagem enviada pelo usuário como referência para a barra inferior flutuante e para a experiência da área de esportes.

## Decisões confirmadas pelo usuário
- Primeira entrega: **Android somente**. Android TV e Samsung Tizen ficam para etapas posteriores.
- Nome exibido: **STARLINK IPTV**.
- Estrutura: manter a organização original do MaterialTV; não inventar uma arquitetura de navegação diferente.
- Catálogo: painel **M81** como fonte principal, incluindo todas as fontes IPTV cadastradas e os conteúdos de canais, filmes e séries.
- Acesso: recomendado login com usuário e senha do painel M81; o painel deve administrar as credenciais/conexões dos provedores quando houver suporte no contrato de API.
- O usuário declarou possuir autorização do titular para modificar, usar comercialmente e distribuir o MaterialTV. Registrar e preservar a autorização escrita antes da distribuição pública. O repositório contém texto de licença próprio que restringe uso comercial, apesar do badge MIT no README; a autorização específica do titular é a base informada pelo usuário.

## Regras de segurança do projeto
1. Não alterar a branch `main` nem substituir o aplicativo STARLINK existente.
2. Desenvolver isoladamente nesta branch: `feat/starlink-materialtv-android`.
3. Não copiar credenciais, tokens, URLs privadas com segredo ou dados de assinantes para o código-fonte.
4. Não incluir playlists, filmes, séries ou canais de terceiros no APK; o app deve consumir apenas o catálogo autorizado fornecido pelo painel/conta do usuário.
5. Não afirmar que a integração M81 está concluída até localizar e testar o contrato real de autenticação, catálogo, EPG e reprodução.
6. Preservar atribuições e avisos de licença do projeto-base e registrar a autorização do titular.

## Base técnica identificada no MaterialTV
- Kotlin, Jetpack Compose e Material 3.
- Arquitetura MVVM / Clean Architecture, com ViewModels e repositórios.
- Integração Xtream Codes e M3U, catálogo por categorias e EPG.
- Player Media3/ExoPlayer, LibVLC e LibMPV.
- TMDB para enriquecimento de metadados.
- Room/SQLCipher, favoritos, histórico/retomar reprodução, downloads e cache de imagens.
- Requisitos do README: JDK 17+, Android SDK 36, minSdk 26 (Android 8.0+).

## Plano de implementação
### Fase 1 — Importação e baseline
- Importar a base autorizada do MaterialTV para um projeto STARLINK isolado.
- Renomear namespace/applicationId e metadados para STARLINK sem quebrar manifest, Hilt, Room, workers, deep links ou player.
- Registrar versão upstream e commit de origem.
- Executar build e testes de baseline antes de alterações visuais.

### Fase 2 — Identidade STARLINK
- Aplicar tema escuro STARLINK, paleta azul/ciano e acentos magenta.
- Adaptar logo, splash, ícones, tipografia e componentes sem remover telas/estados originais.
- Adaptar a barra inferior segundo a referência enviada, sem alterar os fluxos internos originais sem necessidade.

### Fase 3 — Integração M81
- Descobrir e documentar endpoints reais e autenticação disponíveis no painel.
- Implementar login M81 com sessão segura, renovação/expiração e mensagens de erro claras.
- Mapear catálogo completo: live, VOD, séries, categorias, capas, sinopses, metadados e EPG.
- Mapear IDs estáveis, paginação, sincronização incremental, cache e indisponibilidade de fontes.
- Garantir que URLs de reprodução sejam entregues/validadas pelo painel e nunca gravadas como segredo no APK.

### Fase 4 — Validação
- Build debug reproduzível.
- Testes unitários para autenticação, mapeamento do catálogo e sincronização.
- Testes de navegação, favoritos, histórico e reprodução.
- Testes reais em Android físico, incluindo HLS, troca de canal, retomada e falhas de rede.
- Não gerar release assinado nem distribuir antes da aprovação do usuário.

## Critérios mínimos de aceite
- O app abre como STARLINK IPTV e não como MaterialTV.
- A estrutura e recursos originais do MaterialTV continuam acessíveis.
- Login M81 funciona sem exigir ao usuário credenciais Xtream separadas quando o painel puder intermediar.
- O catálogo do painel aparece sem perda de categorias, capas, metadados ou EPG disponíveis.
- Reprodução e retomada passam por testes em aparelho Android.
- O aplicativo original permanece intacto; toda mudança fica nesta branch até aprovação.

## Pendências técnicas reais
- Obter o contrato/API atual do M81 para autenticação, catálogo, EPG e URLs de reprodução.
- Confirmar o pacote/namespace final STARLINK e o endpoint de produção do painel.
- Arquivar a autorização escrita do titular do MaterialTV no repositório, se o usuário desejar.


## Registro de execução — 2026-12-04
- Repositório de origem confirmado: `hasan-ege/MaterialTV`, branch `main`, árvore Git observada no commit `e0e21442edeb9ae66bfd93db8e5263b0471894c7`.
- Confirmado no código: `namespace` e `applicationId` originais são `com.hasanege.materialtv`; nome exibido vem de `@string/app_name`; o app declara minSdk 26 e targetSdk 35.
- Confirmado no arquivo LICENSE: o texto versionado é uma licença pessoal/não comercial e reserva direitos comerciais ao titular. O README declara MIT, portanto há conflito documental que precisa ser resolvido pela autorização específica do titular antes da distribuição.
- A ferramenta GitHub disponível nesta execução lê arquivos e grava commits, mas não oferece operação de fork nem transferência de arquivo ZIP/binário de repositório. O ambiente de execução também não conseguiu clonar o GitHub. Por isso, a importação integral do código-fonte ainda não foi realizada; não foi criado APK nem declarada compilação.
- O repositório privado do painel M81 continua sem leitura de conteúdo pelo conector. A integração não pode ser implementada com segurança até o contrato real do painel estar acessível.
- Próximo passo técnico bloqueante: habilitar acesso de leitura do GitHub App ao repositório privado M81 e disponibilizar um caminho de importação integral do repositório MaterialTV (fork no GitHub ou clone em ambiente com acesso ao GitHub).


## Registro de execução — importação e compilação (2026-12-04/05)
- Criado workflow GitHub Actions para importar a base original e compilar o baseline Android.
- **Importação concluída:** commit `b977bc30e61ed61074d5f06f288ca3b1b860be88` (`Import upstream MaterialTV source baseline`), executado por `github-actions[bot]`.
- A árvore da branch agora contém a estrutura real do MaterialTV: `app/`, fontes Kotlin, recursos Android, Gradle Wrapper, arquivos de configuração e licença original.
- A branch de trabalho permanece `feat/starlink-materialtv-android`; `main` não foi modificada.
- Primeira compilação interrompida na configuração do Android SDK; o workflow foi corrigido para usar o SDK pré-instalado no runner Ubuntu 24.04.
- Segunda compilação chegou ao Gradle, mas falhou porque a etapa de importação repôs o caminho local `org.gradle.java.home` do computador do autor original. O arquivo foi limpo novamente e o workflow foi corrigido para remover esse caminho e os parâmetros de assinatura sempre que importar o upstream.
- Nova execução do workflow sanitizado foi enfileirada; ainda sem resultado final confirmado neste registro.
- **Ainda não há APK validado.** A importação da base está concluída, mas renomeação/identidade STARLINK, integração M81 e testes de reprodução ainda não foram implementados.
- O repositório privado M81 continua sem acesso de leitura nesta conexão; será necessário habilitar a permissão do GitHub App ou fornecer os arquivos/contrato da API sem segredos.

- Segurança: foram removidos de `gradle.properties` os valores de assinatura que estavam versionados, além do caminho local de Java específico do computador do autor original. Como esses valores já existiram em commits do histórico, devem ser considerados expostos e substituídos pelo titular; não reutilizar as credenciais antigas. A compilação debug não deve depender de assinatura release.


## Atualização de identidade e idioma STARLINK — 2026-12-05
- A primeira compilação da base original MaterialTV concluiu com sucesso no GitHub Actions (execução `47454576935`) e publicou o artefato `materialtv-android-baseline-debug`.
- A identidade inicial STARLINK foi aplicada à paleta Compose: azul-marinho/preto, ciano, azul secundário e magenta.
- O tema escuro é agora o padrão. A opção de tema claro continua disponível nas configurações.
- O nome de exibição e o prefixo dos APKs foram alterados para STARLINK IPTV.
- A interface foi fixada em Português (Brasil): o idioma salvo por versões anteriores não altera mais a localidade; o seletor de idioma da interface foi retirado; os recursos de idioma estrangeiro foram removidos e os textos em português foram promovidos para os recursos padrão.
- A lista de idiomas de legendas permanece separada: ela permite pesquisar legendas em outros idiomas e não altera o idioma da interface.
- Foram acrescentados três testes unitários de regressão para validar o idioma fixo `pt-BR`.
- Foi criado o fluxo `.github/workflows/build-starlink-android.yml` para executar testes e gerar o APK STARLINK sem reimportar o código upstream.
- O identificador Android interno ainda está temporariamente herdado da base. A mudança será feita depois da revisão de compatibilidade.
- A integração com o painel M81, os testes em aparelho e a validação de reprodução continuam pendentes.


## Atualização — login M81 e reprodução protegida (2026-12-05)
- O login Android STARLINK usa a API real do painel M81: credenciais de cliente e identificador persistente da instalação.
- A sessão de acesso é guardada com o mecanismo de armazenamento protegido já existente e validada ao reabrir o aplicativo. Sessão inválida retorna à tela de login.
- As chamadas Android para o catálogo Xtream passam a enviar token e identificador do aparelho somente ao host configurado do painel.
- O cliente HTTP foi alterado para validação TLS padrão do Android/OkHttp; a antiga configuração que aceitava qualquer certificado foi retirada.
- A rota de reprodução do painel valida token e aparelho, depois devolve redirecionamento temporário para o endereço do fluxo. O Android não encaminha o token à origem externa do vídeo.
- A rota STARLINK foi colocada antes da rota legada do Xtream para evitar que o roteamento antigo a capture.
- Testes M81 em execução GitHub Actions `47457109318`: **37 aprovados**, cobrindo autenticação, catálogo Xtream, sessão vinculada ao dispositivo, sessão revogada e rota de reprodução. Testes de substituição de origem também passaram na execução `47457114909`.
- As alterações do painel estão no PR em rascunho `#66` (`feat/android-session-auth`). Ainda não houve merge em `main`, implantação ou alteração em produção.
- O APK Android STARLINK ainda aguarda conclusão da compilação com a integração M81. A execução de build usada para validar a atualização do cliente seguro está em curso; não há APK final confirmado neste registro.
- Permanece pendente validar login, EPG, capas, sinopses, troca de canais e reprodução longa em aparelho Android real, depois que o painel receber o PR aprovado e implantado.


## Identidade de instalação Android — 2026-12-05
- O `applicationId` foi separado do identificador original MaterialTV para que a instalação STARLINK não substitua o aplicativo de origem no mesmo aparelho.
- Identificador do aplicativo: `com.sempaio.starlinkiptv`.
- Versão inicial STARLINK: `0.1.0`, código de versão `1`.
- O `namespace` Kotlin continua `com.hasanege.materialtv` temporariamente para preservar imports, componentes e a arquitetura herdada durante a adaptação. Isso não altera o nome exibido do app nem o identificador de instalação.
- Uma nova compilação é necessária para validar o identificador separado antes de entregar o APK.


## Build final de teste STARLINK IPTV 0.1.0 — 2026-12-05
- GitHub Actions run: 47457588011 — resultado **success**.
- Commit compilado: e0ff7c5e78aa9af217821393562fecf9a0426744.
- Etapas concluídas: testes unitários, assembleDebug e publicação do artefato.
- Artefato GitHub Actions: starlink-iptv-android-debug, ID 15906461387.
- APK extraído para arquitetura ARM64: STARLINK-IPTV-0.1.0-arm64-v8a.apk (103.444.810 bytes).
- SHA-256 do APK ARM64: 4c834d9a2f6ed972552e86425ddfc3cbdcea5bb22638183b3079b45bde9de0d2.
- Identificador de instalação: com.sempaio.starlinkiptv; versão 0.1.0, código 1.
- O pacote é de depuração para instalação e teste, não é uma versão assinada de distribuição comercial.
- O artefato contém as bibliotecas nativas ARM64 dos mecanismos de reprodução.
- Interface em Português (Brasil), identidade visual STARLINK e ícone/banner próprios incluídos na compilação final.
- Limitação: o login/sessão M81 usa os endpoints existentes do painel, mas o redirecionamento de reprodução com validação de sessão está no PR #66, ainda em rascunho. Até que seja aprovado, mesclado e implantado, a reprodução protegida por sessão no painel de produção não estará ativa. Não fazer fallback para URLs Xtream legadas, pois isso contornaria o limite por aparelho.
- Painel M81: PR #66 em feat/android-session-auth, draft / not merged / not deployed. As branches main permanecem sem as alterações desta etapa.


## Auditoria e evolução — Integração M81 + STARLINK SPORTS (2026-12-05)
- **Painel M81 (`feat/android-session-auth` / PR #66):**
  - Implementado EPG real nos actions `get_short_epg` e `get_simple_data_table` em `app/routers/xtream_api.py` a partir do XMLTV publicado (`app/services/epg.py`).
  - Atualizado `_account` para reportar conexões ativas reais (`active_cons`) e limite de telas do plano (`max_connections`, padrão `3`).
  - Corrigida a validação de query em `/player_api.php` e `/xmltv.php` para aceitar `password=""` quando autenticado por `Authorization: Bearer` + `X-Device-ID`.
  - Enriquecido `get_vod_info` com `category_id`, `genre` e ano (`releasedate`) quando presente no título.
  - Validação local: **39 testes `pytest` aprovados** (`tests/test_app_auth.py` + `tests/test_xtream_api.py`).
- **Android STARLINK IPTV (`feat/starlink-materialtv-android`):**
  - `ProfileViewModel.logout()` agora revoga a sessão no painel M81 (`POST /app/auth/logout`) antes de limpar o estado local, liberando a vaga no limite de 3 aparelhos.
  - `MainActivity.checkAutoLoginDest()` recarrega `SessionManager.userInfo` após validar a sessão e exibe aviso claro em PT-BR quando a sessão expira ou é desconectada.
  - `M81PlaybackResolver` refatorado para usar o host configurado do painel, tratar barra dupla (`//live/...`), proteger downloads (`DownloadManagerImpl`) e exibir mensagens específicas de erro sem fallback para URLs legadas.
  - `CatalogSyncManager` corrigido para consistência da chave de sincronização e propagação de erros `401/403`.
  - Interface aprimorada com barra inferior flutuante luminosa STARLINK (preto/azul-marinho + borda ciano/magenta) e nova **Aba de Esportes (STARLINK SPORTS)** (`SportsScreen`, `SportsViewModel`, `SportsRepository`, `SportsMatcher`) com placares reais + correspondência automática com canais esportivos autorizados do M81.
  - Validação local: **11 testes unitários JUnit aprovados** (`LanguageManagerTest`, `M81PlaybackResolverTest`, `SportsMatcherTest`) e `assembleDebug` concluído com sucesso.
  - APK ARM64 gerado: `STARLINK-IPTV-0.1.0-arm64-v8a.apk` (`103.527.126` bytes, SHA-256 `D070EC573F8D203165A2A28199BA6831AFC99240AF52097124A03CE91F45702D`).
- **Pendências reais para conclusão total:**
  - Aprovação, merge e implantação do PR #66 no painel M81 de produção (não executado sem autorização expressa).
  - Instalação e teste ponta a ponta em aparelho Android físico (nenhum dispositivo físico estava conectado via ADB durante esta execução).
