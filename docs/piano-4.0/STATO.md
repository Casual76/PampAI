# PampAI 4.0 — stato dei lavori

Il piano è `piano.md` (approvato con le risposte di Alessio del 6/12). Qui si segna a che punto è ogni sottofase.

## Engine

| Data | R | Commit | Note |
|---|---|---|---|
| 5/12 | R29 | `217c2d5` | base delle analisi |
| 6/12 | R30 | `7b0c4af` | avvisi con pulsante dal basso; niente nei moduli IA |
| 6/12 | R31 | `f00cba2` | titolo intero sul tablet, ritocchi per Mail e Archive, la fila degli allegati del campo dei messaggi in `engine-ui` (F8.113); nei moduli IA solo prove. **Base della .1b** |

## Richieste all'engine

| # | Stato | Pacchetto dell'engine |
|---|---|---|
| P-01, P-08, P-14, P-15, P-16, P-17 | **consegnate il 6/12** (F8.122, R33; rapporto `sessioni/pampai/f8-122/rapporto.md`) | P-01: `AiAssistHostFixtures` nei `testFixtures` di `engine-ai-bridge` (serve `android.experimental.enableTestFixturesKotlinSupport=true` in `gradle.properties` e `testFixtures(project(':engine-ai-bridge'))`; F8.122b lo rende attivo solo col flag). P-08: senza preferenza l'engine **tiene** i modelli OpenRouter già salvati, qualunque prezzo; una scelta esplicita prevale, e il blocco all'invio vale anche contro `pinTo` e override → **PampAI scrive comunque la preferenza esplicita secondo D1 A nell'avvio dei dati (.1b)**: nei casi incerti resta acceso. P-14: `AiAssistPage.address` → `AiAssistHistoryEntry.pageAddress`, al più 2.048 caratteri. P-15: `sweepFiles()` dal lavoro periodico; un archivio di PampAI deve lanciare un'eccezione se la cancellazione fallisce |
| P-02 (M-15) | **consegnata il 6/12** (F8.123, in rilettura da Sol, poi R33; `sessioni/pampai/f8-123/rapporto.md`) | per PampAI: strumenti da `call.rules.registry(…)` e permessi `call.rules.allows*`; `AiAssistWriting.turn(call)` e **niente cornice nostra** (PA-16 aggiornata); il foglio del sì in `sink.duringConfirmation { … }` (al più 120 s); un PampAI vecchio non riceve le domande non fidate. Punti aperti: le proposte di ricordi passano da un canale a parte; rete e memoria lette dall'esecutore fuori dagli strumenti le controlla solo PampAI con `call.rules`. **F8.123b** (dopo la review di Sol, in verifica, poi R33): `untrustedContract = 1` solo con le quattro condizioni (scritte in .4a1 del piano); cornice anche nel 4 e nel 5; un tetto unico per le attese del sì. **F8.123c**: quinta condizione, `TracedTool` implementa `AiToolWrapper`. **F8.123d, chiuso** (R33): riassunto in `<history-…>`, `Exchange.fence` da salvare, sette promesse del contratto per PampAI (in .4a1 del piano) |
| P-03 (schede) | **consegnata il 6/12** (F8.124, va nella R32): `ToolCard` v1 con nove viste; `open` verificato solo per la fermata di Transit | il 6/12 chiesti a revisione: viste `weather/week` (scelta di Alessio), `weather/now`, `weather/hours`, `weather/alert`, `school/average`, `school/agenda`, `school/timetable`, `school/notice`, `calendar/day`, `clock/timer`, `music/queue`, `music/playlist`; campi `conditionCode`, `countsInAverage`, `lineColor`, `status` dello Store, la copertina → **F8.124b consegnato** (R33): 20 viste in nove domini, i campi a valori fissi; fuori `school/timetable` (manca il numero della lezione: chiesto con l'ora d'inizio al posto del numero), la copertina (chiesta come `artworkUrl` https con host ammessi), `endsAt` del timer (lo calcola PampAI) → **F8.124c consegnato** (R33; per gli strumenti locali `validated()` dà la scheda già ripulita): `school/timetable` con `time` e `hour` facoltativo; `artworkUrl` solo https da `i.scdn.co`/`mosaic.scdn.co` (fuori elenco cade il campo, non la scheda) |
| P-05, P-06, P-07 (+ P-09) | in fila | un pacchetto dopo F8.122 |
| P-04 | in fila | dopo le tre piccole |
| P-10, P-11, P-12, P-13 | in fila | una alla volta, P-13 dopo l'uscita |
| P-18 | **consegnata il 6/12** (F8.130, R33) | `verify` confronta la chiave all'inizio e alla fine; se è cambiata scarta il catalogo e dà `VerifyResult.Failed(null)` (nessun caso nuovo); nuovo `AiKeyStore.markVerified(provider, key, atMillis): Boolean` (la .1b usa questo nel caricatore delle chiavi) |

## Sottofasi

| Sigla | Stato | Ramo / worktree | Note |
|---|---|---|---|
| .1a I dati al sicuro | **terza verifica Sol (non si unisce `9534c8e`)**: checkpoint pre-Room confermato solo sulla copia, ma restano 1 grave (**B1**: WAL sospetto/danneggiato lascia aprire Room, anche a versione corrente o se la grezza fallisce) e 4 medi (**B2**: conflazione `Failed` in `StateFlow` e dialogo UI; **B3**: `SQLiteOutOfMemoryException`/`SQLiteTableLockedException`/`SQLiteReadOnlyDatabaseException` e D3 su `MIGRATION_FAILED`; **B4**: verifica non cooperativa nel caricatore debug dopo timeout; **B5**: `PendingIntent` dei promemoria senza archivio). **Quarto giro chirurgico in corso** (Gemini 4 Neon xhigh, `F1a-correzioni-4.md`): B1–B5 + coerenza metadati `CopyRegistry`; `MIGRATION_FAILED*` portati a `freshStartOffered = false` | `f12/1a-dati`, `D:\t3-worktrees\pampai\f12-1a` | giro 1–3 Opus xhigh (secondario); giro 4 Gemini 4 Neon xhigh; sulla 3.0.4. Residuo: `PampaiSession.kt:55` (va con la .8) |
| .1b L'engine 4.0 | da fare | — | dopo .1a, sull'ultima R spinta |
| .3 … .19 | da fare | — | ordine nel § 6 del piano |

## Dispositivi

- **Galaxy S25 (`RFCY61FZDHW`) scollegato** dal 6/12 (15:59), data di ritorno non nota: nessuna sessione o richiesta sul telefono.
- **Galaxy Tab S9 (`R52X50DKRBW`)** collegato fino a mercoledì 9/12 mattina (7:20). Le finestre si chiedono al thread dell'engine col copione (coda al 6/12 16:00: Archive, poi Fluidify con R32, poi Keyboard).
