# PampAI 4.0 — stato dei lavori

Il piano è `piano.md` (approvato con le risposte di Alessio del 6/12). Qui si segna a che punto è ogni sottofase.

## Engine

| Data | R | Commit | Note |
|---|---|---|---|
| 5/12 | R29 | `217c2d5` | base delle analisi |
| 6/12 | R30 | `7b0c4af` | avvisi con pulsante dal basso; niente nei moduli IA |
| 6/12 | R31 | `f00cba2` | titolo intero sul tablet, ritocchi per Mail e Archive, la fila degli allegati del campo dei messaggi in `engine-ui` (F8.113); nei moduli IA solo prove |
| 6/12 | R32 | `610f78c` | 6 patch sopra R31 (`610f78c5cb09c16f31b7b37354e10be2e1ff4a08`): F8.116–F8.121 (parole di «Aspetto» e componenti dalle risorse Android, utile per PA-08). Le richieste PampAI (F8.122b, F8.123d, F8.124c, F8.130) pronte in coda per R33. **Base della .1b** |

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
| P-19 | **consegnata il 6/12** (F8.138, pronta per R34; rapporto `sessioni/pampai/f8-138/rapporto.md`) | `AiFreeOnly` blocca prima della rete STT a pagamento e plugin `web` di OpenRouter; `ordered(Kind.STT)` salta OpenRouter senza STT gratuito nel catalogo |
| P-20 | **consegnata il 6/12** (F8.138, pronta per R34) | nuova `DelegatingAiTool`: l'override a 2 argomenti intercetta sempre la chiamata a 3 argomenti e conserva `AiToolWrapper.wrapped` |
| P-21 | **consegnata il 6/12** (F8.138, pronta per R34) | `BridgeProtocol` distingue flag di scrittura espliciti da metadati mancanti/malformati; `refusedTools` dà un rifiuto esplicito per gli strumenti esclusi dal catalogo |

## Sottofasi

| Sigla | Stato | Ramo / worktree | Note |
|---|---|---|---|
| .1a I dati al sicuro | **unita su `main` locale il 6/12** (`22467a3`, ramo `f12/1a-dati` a `a39bf61`; 597 prove verdi: 462 + 90 + 45, 0 fallite; APK `debug` e `prova` verificati `apksigner` OK): `lavoro/contesto-anello` unito, avvio unico dei dati (`DataStartup`, PA-22), copia di sicurezza verificata + PA-25 (nessuna scrittura sull'originale prima di Room, guardia WAL anche prima di `.corrupt` e su v7, «Ricomincia» solo su `CORRUPT`/`ORPHAN_SIDES`/`ARCHIVE_STATE`), variante `prova` (R8, `diProva`) e caricatore chiavi `debug` (`KeysImportReceiver`), promemoria con identità d'archivio su `PendingIntent`/`OpenArchives` e sostituzione sveglie legacy | `f12/1a-dati` (unito in `22467a3`) | Opus xhigh (secondario, giri 1–3) + Neon xhigh (giro 4) + 5 verifiche (Sol/Neon); sulla 3.0.4. Residuo: `PampaiSession.kt:55` (va con la .8) |
| .1b L'engine 4.0 | **correzioni C1–C9 consegnate il 6/12** (`2c86f19`, `F1b-correzioni-report.md`, Neon xhigh): chiusi tutti i Gravi e Medi delle critiche Sol e Neon (`musica_salva`, OpenRouter STT + `ScriptedProvider.transcribe`, `FreeOnly` su `RuntimeBudgetCoordinator` + `ProviderAttemptLifecycle`, `ModelsMaintenance` dopo `DataStartup` + `aria_research_plans`/`aria_jobs`/STT esplicito, `ProvaWrites` grezzo+normalizzato/`group.parent`/`toolCount`, `RECORD_AUDIO` in `EntryRequestEffect` e al clic, `AssistantSettingsViewModel` serializzato + tutela «Su misura», `CopioneReceiver` con `ProvaKeyStoreLock` e CLI completa, `PampaiLanguage` su telefoni già italiani + API 31); **689 prove verdi** (`--rerun`: 507 + 114 + 68; 29 rosse prima su `1f03060`), APK `debug`/`prova` e manifest `release` verificati. **Verifica indipendente in corso** (Sol xhigh, `F1b-verifica-sol.md`) | `f12/1b-engine-4`, `D:\t3-worktrees\pampai\f12-1b` | Opus xhigh (base) + Neon xhigh (correzioni C1–C9); su R32 `610f78c`. Schema Room fermo alla 7 |
| .3 … .19 | da fare | — | ordine nel § 6 del piano |

## Dispositivi

- **Galaxy S25 (`RFCY61FZDHW`) scollegato** dal 6/12 (15:59), data di ritorno non nota: nessuna sessione o richiesta sul telefono.
- **Galaxy Tab S9 (`R52X50DKRBW`)** collegato fino a mercoledì 9/12 mattina (7:20). Le finestre si chiedono al thread dell'engine col copione (coda al 6/12 16:00: Archive, poi Fluidify con R32, poi Keyboard).
