# Estado Atual — STARLINK IPTV (EveryCine 0.3.27 Release Candidate)

- **Data:** 2026-12-11
- **Worktree:** `E:\painelcliente_test\_worktrees\everycine-sports-qa`
- **Branch:** `feat/everycine-sports-qa`
- **Remote GitHub:** `starlink` (`https://github.com/sempaio/ottplay-foss-android.git`)
- **Checkpoint anterior:** tag `checkpoint-pre-fixes-20261211` (`e4fc898`)
- **Tag Release Candidate:** `release-candidate-starlink-iptv-0.3.27-20261211`

## 1. Melhorias Implementadas e Validadas no Moto G54 (`ZF524G6W8R`)

1. **Startup e Compilação Release + R8 (`e4fc898`):**
   - `everyCineQa` migrado para perfil `release` com R8 (`isMinifyEnabled = true`, `isShrinkResources = true`, `isDebuggable = false`), mantendo `applicationIdSuffix = ".everycineqa"` e assinatura debug para upgrade in-place.
   - Cold Start reduzido de **`1.818 ms`** para **`586 ms`** (`WaitTime: 592 ms`).
   - Inicialização do `ExoPlayerImpl` removida do boot da Main Thread.
2. **Fluidez de Busca e Rolagem (`e4fc898`):**
   - Busca (`espn`): jank legacy caiu de **`53,12%`** (`p50: 20 ms`) para **`1,03%`** (`p50: 11 ms`).
   - Rolagem em **Séries**, **TV ao Vivo** e **Futebol**: **`0,00%` jank**, `0` crashes (`CRASH_LINES=0`).
3. **Capas, Failover Automático e Cast Direto (`7d3ffc4`):**
   - **Capas automáticas na vitrine:** `AppAction.ResolvePoster` hidrata em background (máx. 2 requisições paralelas, deduplicado) capas vazias ou com falha em filmes/séries sem precisar clicar no card.
   - **Troca automática de canal lento/instável:** watchdog (`startLiveHealthWatchdog`) detecta buffering contínuo ou posição congelada (≥ 8s) em canais ao vivo e aciona `liveFailoverSession` automaticamente para o próximo reserva.
   - **Prioridade para Cast Direto (`☁ Direto`):** canais diretos (`StableStreamBadge.isStableDirectChannel`) priorizados no ranking (`EveryCineCatalogRanking`), deduplicação (`EveryCineVisualPlan`), card principal (`LiveQualityGroups`) e variantes/failover (`LiveBackupChannelSelector`).
4. **Descrição de Filmes/Séries e Guia de Programação / EPG (`bb34e3b`):**
   - Polling de `metadata_pending` reduzido (`2× 450 ms`).
   - Em Séries, `loadEpisodes` e `loadSeriesInfo` executam em paralelo (`async`/`await`).
   - Cache em memória (`movieDetailCache`, `seriesDetailCache`, `epgCache` com TTL de 5 min) e timeouts curtos (`4,5s` EPG, `6s` filmes, `8s` séries) para nunca travar o botão Reproduzir.

## 2. Artefato QA Validado

- **Arquivo:** `E:\painelcliente_test\entregas\STARLINK-EveryCine-0.3.27-Sports-QA\STARLINK-EveryCine-0.3.27-Sports-QA.apk`
- **Tamanho:** `18.251.795` bytes
- **SHA-256:** `CFFA60A2C7875234654F9E897E23FE4368ECD275764F3697D5E98263240E6878`
- **Testes unitários:** `:app:testLayoutUnitTest` (`BUILD SUCCESSFUL`, `GRADLE_EXIT=0`).

## 3. Publicação Oficial no Painel M81 (`br.starlink.iptv`)

Para gerar e publicar este mesmo código como APK oficial entregue pelo painel (`/client-apps/download/starlink-iptv` e `/app/update/latest?package_name=br.starlink.iptv`), seguir o fluxo da skill `starlink-release-e-higiene`:

1. Carregar o cofre `E:\painelcliente_test\projeto\COFRE_DO_PROJETO\Usar-AssinaturaAndroid.ps1` (`Invoke-WithStarlinkIptvReleaseSigningEnv`).
2. Compilar `:app:assembleOfficial`, alinhar com `zipalign -f -p 4` e assinar com `apksigner.bat` (v1+v2+v3) usando `starlink_iptv_release.keystore`.
3. Copiar para `E:\painelcliente_test\projeto\data\app_releases\`, atualizar manifesto com `starlink_ops.py update-manifest --slug starlink-iptv ...`, publicar no PostgreSQL com `starlink_ops.py publish-db` e validar com `starlink_ops.py verify-apps`.
