# STARLINK IPTV para Android

Aplicativo de TV ao vivo, filmes e séries para Android, com identidade visual própria da STARLINK IPTV.

Esta versão utiliza como base técnica o projeto aberto [MaterialTV](https://github.com/hasan-ege/MaterialTV), preservando sua estrutura Android e os recursos existentes enquanto a adaptação STARLINK é realizada.

## Recursos herdados da base

- Acesso por Xtream Codes ou lista M3U.
- Reprodução com Media3/ExoPlayer, LibVLC e LibMPV.
- Catálogo de TV ao vivo, filmes e séries.
- Favoritos, pesquisa, histórico e continuar assistindo.
- Informações de programação (EPG), quando fornecidas pela lista.
- Capas, sinopses e metadados, conforme disponibilidade das fontes configuradas.
- Recursos de downloads e personalização da interface existentes na base original.

A presença de um recurso na base não significa que a integração com o painel M81 ou todos os cenários já tenham sido validados nesta versão STARLINK.

## Identidade STARLINK

- Nome apresentado: **STARLINK IPTV**.
- Interface em **Português (Brasil)**.
- Tema escuro em azul-marinho, ciano, azul e detalhes magenta.
- Primeira etapa direcionada somente a Android. Android TV e Samsung Tizen serão tratados em fases separadas.

## Desenvolvimento

A branch ativa é `feat/starlink-materialtv-android`. A branch `main` não faz parte desta etapa de trabalho.

O `namespace` e o `applicationId` permanecem temporariamente com o identificador herdado da base, para evitar quebrar referências internas enquanto a migração é revisada. Os APKs de depuração passam a usar o prefixo `STARLINK-IPTV`.

A integração com o painel M81 ainda depende do acesso ao contrato real da API e dos arquivos do repositório privado. Nenhum endereço de API, chave ou credencial foi inventado ou embutido nesta versão.

## Licença e atribuição

A base original MaterialTV possui licença MIT. O arquivo de licença e os créditos da origem são preservados neste repositório. A autorização de adaptação e distribuição informada pelo titular será registrada junto à documentação do projeto, sem remover os créditos e obrigações da licença original.

## Estado da validação

- Importação do código-fonte MaterialTV: concluída.
- Compilação de referência da base original: concluída pelo GitHub Actions.
- Identidade visual e idioma STARLINK: adaptação inicial aplicada; aguardando validação da nova compilação.
- Integração M81: pendente.
- Testes em aparelho Android real e validação de reprodução com fontes autorizadas: pendentes.

Consulte [as execuções de compilação](https://github.com/sempaio/ottplay-foss-android/actions) para obter os APKs de depuração gerados pelos fluxos de teste.
