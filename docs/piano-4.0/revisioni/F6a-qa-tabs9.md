# F12.pampai.6a · Collaudo sul Tab S9 (`R52X50DKRBW`)

- **Giro 1 (8/12, 20:00):** fermato alle 20:00:24 dal limite settimanale dell'account primario, subito dopo l'APK 1.
  Nessun passo fatto oltre l'installazione. Ripristino il 9/12 alle 13:07 (`dev.pampa.pampai.debug` disinstallata,
  `device_close` alle 13:07:22), post-check dell'engine alle 13:11 identico alla baseline.
- **Giro 2 (9/12, finestra 14:10–14:30):** Claude Opus 5.5 `high` (account terziario), dalle 14:08:44 alle 14:15:06
  (`device_close`, «tablet libero» mandato all'engine dall'agente). Copione: `D:\pampai-build\f12-6a\qa\copione-tabs9.md`.
  APK: base v14 `d4eabdba…7be7d3`, `f12-6a` debug `d23a0aa5…ddad7`, `prova` R8 `ffaf2608…788e`.

## Esito del giro 2

| Passo | Esito | Prova |
|---|---|---|
| 1. Base v14 + dati inventati | PASS | `user_version` 14; 3 conversazioni, 6 messaggi, 1 voce `assist_history`; file riscritto identico (SHA-256) |
| 2. Aggiornamento a `f12-6a` debug | PASS | `user_version` 14, `integrity_check` ok, righe 501–503, 601–606 e `qa6a-1` intatte |
| Cassetto sul tablet | PASS | si apre dal pulsante; fissate, oggi, ieri; collegamenti presenti |
| Chiusura col Back e riapertura | PASS | |
| Ricerca «lu» (2 lettere) | PASS | trova «Gita a Lucca in bicicletta» |
| Ricerca «torat» (refuso) | PASS | trova «Ricetta della torta di mele» |
| Apertura del risultato | PASS con difetto | l'estratto apre la conversazione giusta; **il titolo no** (difetto 2) |
| «Dalle app» + ricerca «Pescia» | PASS | «1 risultato» |
| «Dalle app» dopo «Chiudi la ricerca» | **FAIL** | resta filtrata (difetto 1) |
| 3. Variante `prova` R8 | PASS | cassetto, ricerca «fisica», apertura dall'estratto |
| 4. Registri | PASS | 0 FATAL/ANR/AndroidRuntime, 0 errori Room/R8/FTS, 0 occorrenze dei testi delle chat (SEC-35) |
| 5. Ripristino | PASS | resta solo `dev.pampa.pampai`; copie locali cancellate |

## Difetti e correzioni

1. **«Dalle app» resta filtrata chiudendo la ricerca.** «Chiudi la ricerca» (e il Back) dell'engine chiudono solo il
   campo (`active = false`) e lasciano il testo. Corretto in `eae1c12` con `FluidSearchState.ClearQueryOnClose()`
   (`FromAppsRoute.kt`), prova in `FromAppsSearchUiTest.liveIndexFindsEntryByTyping`.
2. **Nei risultati del cassetto il titolo non apre la conversazione.** Era una `FluidSidebarSection`. Corretto in
   `eae1c12`: è una `FluidSidebarRow` che apre la conversazione (`DrawerTags.hitTitle`), prova
   `AriaDrawerTabletTest.searchHitTitleOpensConversation`.

L'analisi visiva delle 10 catture è in `F6a-qa-tabs9-visivo.md`.
