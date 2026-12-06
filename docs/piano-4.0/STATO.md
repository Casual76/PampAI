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
| P-18 | partita il 6/12 come **F8.130** (Sol xhigh, sopra la R32; R33 o dopo); se aggiunge un caso a `VerifyResult` l'engine avvisa prima (tocca i nostri `when`) | `markVerified` segna la chiave che c'è adesso, non quella verificata (`AiKeyVerifier.kt:175–182`, `AiKeyStore.kt:103–106`); piccola, non ci blocca |

## Sottofasi

| Sigla | Stato | Ramo / worktree | Note |
|---|---|---|---|
| .1a I dati al sicuro | **consegnata il 6/12** (`953c704`): 356 + 90 + 25 prove verdi, rosse prima delle correzioni; in più il database rovinato che Android cancellava da solo. Variante `prova` (R8) provata dall'orchestratore sull'emulatore: si installa, parte, mostra il benvenuto, nessun crash; disinstallata. **Critiche** (Opus high: 2 gravi, 6 medi; Sol xhigh: 3 gravi, 6 medi): un errore qualsiasi all'apertura o il ritorno indietro possono far ripartire l'app vuota; `moveAside` che divide il gruppo; la copia controllata male. **Primo giro di correzioni** (`910cc27`, `F1a-correzioni.md`): 521 prove verdi, 26 rosse prima. **Verifica di Sol: non si unisce** (N1–N3 gravi: il recupero automatico può ancora perdere byte o aprire un database vuoto). **Secondo giro consegnato** (`4bf90a1`: 415 + 90 + 41 prove verdi, 16 rosse prima). **Verifica di Gemini 4 Neon** (prima prova di Neon, buona): disegno solido, si unisce dopo D1 («Ricomincia» non in fila con l'avvio) e D2 (checkpoint sull'originale prima del controllo), più D3–D8. **Terzo giro in corso** (`F1a-correzioni-3.md`: l'originale non si apre mai in scrittura prima di Room, il controllo si fa sulla copia) (`F1a-correzioni-2.md`, PA-25): niente più recupero automatico, i file non si toccano mai; un database rovinato ferma l'app con la scelta «Ricomincia con un archivio nuovo» (altro nome di file, il vecchio resta intero); registro delle copie; segni legati all'archivio | `f12/1a-dati`, `D:\t3-worktrees\pampai\f12-1a` | Opus xhigh (secondario); sulla 3.0.4. Residuo: `PampaiSession.kt:55` (va con la .8) |
| .1b L'engine 4.0 | da fare | — | dopo .1a, sull'ultima R spinta |
| .3 … .19 | da fare | — | ordine nel § 6 del piano |

## Dispositivi

- Tablet collegato fino a mercoledì 9/12 alle 7:20; telefono di giorno quando c'è Alessio. Le finestre si chiedono al
  thread dell'engine col copione.
