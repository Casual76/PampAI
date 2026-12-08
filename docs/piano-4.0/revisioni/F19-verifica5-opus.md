# F12.pampai.19 · Verifica 5 (micro-delta) · critico indipendente #2 (Opus 5.5 high)

- **Ramo:** `f12/19-import-classeviva` · **HEAD verificato:** `c5b5d6d200d595fb15b5890f389178d2b1c1b7e3` (genitore unico `feab605`)
- **Delta esaminato:** `git diff feab605..c5b5d6d`: `AssistExecutor.kt` (+20/−9), `AssistChatImportEndToEndTest.kt` (+130/−19) e i due verbali del giro 4
- **Metodo:** lettura statica del delta e del codice che lo circonda (`AssistChatStore.toEntity`, `AssistFileChatService.askTextChat`,
  `AssistImportedThreadDao`, `FakeModel`), più i conti a mano sulle formule dell'engine pinnato (`AiOrchestrator.historyBudget`,
  `HistoryCompactor.foldPoint`/`estimateTokens`).
- **Gradle NV · dispositivo NV.** Non ho lanciato build, test o dispositivi: la suite completa `--rerun` gira sulla Cloud VM.

## Verdetto: **SI UNISCE**

Il bloccante comune del giro 4 (**G4-01**) è chiuso: il pre-riassunto locale ora vale solo per i fili importati e le chat di testo
`.4c` tornano al comportamento di `main`. La nuova prova lo dimostra con entrambi i controesempi, e ciascuno fallirebbe senza la correzione.
La guardia SQL (**N4-a**) ora controlla separatamente interfaccia e `_Impl` e respinge tutti e cinque gli aggiramenti segnalati al giro 4.
Restano tre note che **non bloccano** l'unione (N5-a, N5-b, N5-c), elencate più sotto. Il verdetto vale a condizione che la suite sulla VM risulti verde.

---

## 1. G4-01 · il pre-riassunto vale solo per i fili importati: **CHIUSO**

**Propagazione di `sourceKind`.**
- `textChatPlan` passa `entity?.sourceKind` a `TextChatPlan`, che lo inoltra a `buildTextChatConversation` (`AssistExecutor.kt:572`, `:985`).
- Il ramo del pre-riassunto parte solo se `sourceKind == ASSIST_SOURCE_IMPORT && exchanges.size >= 2` (`AssistExecutor.kt:1408`).
- Il parametro ha valore predefinito `null` sia nel costruttore sia nel builder.
- Le chat `.4c` hanno `sourceKind = "assist_text"`, oppure `null` se la riga manca: in entrambi i casi la `Conversation` torna identica a quella di `main`, cioè scambi separati, `trimStart()` in memoria e `summary == null`.
- Le chat dei file non passano da questo percorso.
- Non ci sono altri chiamanti in produzione: `grep` trova solo `toConversation` alla riga `:309`.

**I fili importati restano tali anche dopo una continuazione in PampAI.**
- Nessuna `@Query UPDATE` di `AssistChatDao` tocca `sourceKind` (`AssistChats.kt:144-189`).
- L'unico altro punto che costruisce `AssistChatEntity` è `AiAssistChatRecord.toEntity(old, …)`, che scrive `sourceKind = old?.sourceKind ?: …` (`AssistChatStore.kt:785`).
- Entrambi i rami di `put` (`:233` per le chat di testo con riga esistente, `:252` per gli altri casi) leggono `old` dentro la stessa transazione.
- Quindi una riga `assist_import` mantiene il suo tipo a ogni scrittura successiva: dopo i turni salvati da `saveTextTurn` e dopo le voci dell'ospite.
- C'è anche una prova end-to-end indiretta. In `massiveOrphansBoundSummaryRequest` il filo importato viene continuato con `service.ask`. Se `textChatPlan` non propagasse `sourceKind`, la richiesta di riassunto partirebbe da circa 8 MB e l'asserzione `≤ MAX_SUMMARY_INPUT_CHARS + 4.000` fallirebbe.

**La prova `textChatPreservesContextWithinBudget`.** Ho rifatto i conti con le formule dell'engine pinnato: `CHARS_PER_TOKEN = 3,5`, più 4 gettoni per messaggio, e tetto `historyBudgetGroq = 5.000` / `historyBudgetOther = 60.000`. Il tetto vale perché `FakeModel` non ha catalogo e quindi non c'è una finestra di contesto da applicare.

- **Groq.**
  - Ogni scambio pesa ⌊1.450/3,5⌋ + 8 = 422 gettoni, quindi 11 scambi fanno 4.642. Il 12° pesa ⌊20/3,5⌋ + 8 = 13. Totale **4.655 ≤ 5.000**.
  - `foldPoint` restituisce 0: niente `complete`, e la storia passa intera, risposte comprese.
  - La prova discrimina. Senza la condizione su `sourceKind`, il ciclo del pre-riassunto somma 10 × 1.474 = 14.740 caratteri e all'11° scambio arriva a 16.214 > 16.000. Ottiene `keepFrom = 1`, quindi `summary != null` e la prima `assertNull` fallisce.
  - Il marcatore `RIF-GROQ-800` sta nei caratteri 790-801 della prima risposta. Si perderebbe sia nel riassunto sia con `compact` (`answer.take(600)`).
- **Gemini.**
  - Il primo scambio vale (12.000 + 4.000)/3,5 + 8 ≈ 4.579 gettoni, il secondo (200 + 3.000)/3,5 + 8 ≈ 922. Totale circa **5.501 ≤ 60.000**.
  - Senza la condizione, il primo scambio costa 12.000 + 4.000 + 24 = **16.024 > 16.000**: si avrebbe `keepFrom = 1`, il riassunto coprirebbe il primo scambio e la prova fallirebbe.
  - La prova controlla `summary == null`, zero chiamate `complete` ed entrambi i marcatori intatti: quello incollato verso il carattere 11.900 e quello nella risposta verso il carattere 3.900.
- **Struttura della prova.**
  - Le chat sono `.4c` vere: `text = true` e `sourceKind = ASSIST_SOURCE_TEXT`.
  - Il percorso è quello reale: `service.ask` → `askTextChat` → `executor.execute` → `executeTextChat` → `textChatPlan`.
  - Il parametro nuovo `buildKit(providerId)` cambia solo l'`id` del fornitore finto.

## 2. N4-a · guardia SQL del DAO: **CHIUSO**

- **Controllo separato.** `checkDaoSelects` gira una volta su `AssistImportedThreadDao.class` e una volta su `k1.db.assistImportedThreads()::class.java` (l'`_Impl`), e chiede `>= 4` `SELECT` per ciascuna classe. Questo risponde all'obiezione di Sol: prima il conteggio sul pool unito poteva essere soddisfatto dalle sole annotazioni dell'interfaccia.
- **Allowlist sulle proiezioni.** La regex `^SELECT\s+(.+?)\s+FROM\s+` isola la lista delle proiezioni; una `SELECT` senza `FROM` conta come errore. Nella lista vengono neutralizzate solo quattro forme: `length(CAST(turnsJson AS BLOB))`, `instr(CAST(turnsJson AS BLOB), X'00')`, `length(turnsJson)` e `substr(turnsJson, p, p)` con `p` uguale a `:nome`, `?` o una cifra. La query fallisce se nel resto compare ancora `*` o `turnsJson`. Le quattro query reali passano (`AssistImportedThreads.kt:78-103`); la forma con `?` copre la riscrittura dei parametri fatta da Room nell'`_Impl`.
- **I cinque aggiramenti del giro 4 risultano tutti chiusi:**

  | Aggiramento | Cosa resta dopo la neutralizzazione | Esito |
  |---|---|---|
  | `CAST(turnsJson AS BLOB)` nudo | contiene `turnsJson` | respinto |
  | `t.turnsJson` | contiene `turnsJson` | respinto |
  | `owner, t.*` | contiene `*` | respinto |
  | `turnsJson \|\| ''` | contiene `turnsJson` | respinto |
  | `substr(turnsJson, 1, length(turnsJson))` | `length(turnsJson)` diventa `<ok>` prima, poi `substr(…, 1, <ok>)` non corrisponde all'allowlist e resta `turnsJson` | respinto |

## 3. Rifiniture e integrità

- **`massiveOrphansBoundSummaryRequest`:** il tetto di 25.000 caratteri ora vale per **ogni** richiesta `stream` (`forEach`), non più solo per l'ultima. Restano i controlli sul tetto di `complete`, sui messaggi vuoti e sulla coda `…4095-`.
- **`sourceKind` esplicito nei test del builder:** `chat.sourceKind` alle righe `:638` e `:1311`, e `ASSIST_SOURCE_IMPORT` alle righe `:1345` e `:1365`. Le prove precedenti sui fili importati continuano quindi a esercitare il pre-riassunto.
- **KDoc** di `TextChatPlan.toConversation` e di `buildTextChatConversation` aggiornato: «solo per i fili importati… senza alterare le chat `.4c`».
- **`git diff --check`** pulito su `feab605..c5b5d6d` e su `main...c5b5d6d`.
- **`engine/`** è un gitlink fermo a `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`, sia su `HEAD` sia su `main`; il delta non lo tocca.
- **Schemi Room:** il delta non tocca nessun file `schemas/`. Rispetto a `main` l'unico schema nuovo è `13.json`, introdotto prima di questo giro; `7..12` sono invariati.
- **Nomi `@Test`:** il più lungo nel file è `clearAppHistoryGuardBlocksDuringHistory` (39 caratteri); `textChatPreservesContextWithinBudget` ne ha 36. Tutti stanno sotto i 50.

## Note non bloccanti

- **N5-a · Guardia SQL ancora euristica.** Restano fuori forme artificiose, che nessuna query reale usa:
  - una `WITH … SELECT turnsJson …`, che il filtro `startsWith("SELECT ")` esclude;
  - una sottoquery dopo il primo `FROM` interno, per esempio `SELECT owner, (SELECT j FROM (SELECT turnsJson AS j …))`;
  - `substr(turnsJson, 1, 999999999)` con un letterale numerico.

  Conviene ancorare l'allowlist anche ai letterali: accettare in `substr` solo i parametri `:offset`/`:limit` o `?`, e trattare come errore qualunque stringa che contiene `assist_imported_threads` ma non comincia con `SELECT`, `DELETE`, `INSERT` o `UPDATE`.
- **N5-b · Margini stretti nella prova G4-01.** Il caso Gemini discrimina per 24 caratteri (16.024 contro 16.000) e quello Groq per 214. Se un giorno `MAX_SUMMARY_INPUT_CHARS` cresce, la prova continua a passare ma smette di discriminare. Meglio ricavare le lunghezze dalla costante, per esempio `MAX_SUMMARY_INPUT_CHARS + 1.000`.
- **N5-c · Estetica.** `import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_IMPORT` sta dopo `java.util.concurrent…` e rompe l'ordine alfabetico. Nel progetto non c'è un linter che lo segnali.

## Esito

| Punto | Stato |
|---|---|
| **G4-01** pre-riassunto limitato ai fili `ASSIST_SOURCE_IMPORT`, `.4c` invariate | **Chiuso** (prova discriminante su Groq e Gemini) |
| `sourceKind` conservato dopo le continuazioni in PampAI | Verificato (`toEntity` usa `old?.sourceKind`, nessun `UPDATE` lo tocca) |
| **N4-a** guardia SQL separata su DAO e `_Impl` con allowlist | **Chiuso** (5 aggiramenti su 5 respinti) · nota residua N5-a |
| Tetto su ogni `stream`, `sourceKind` esplicito nei test, KDoc | OK |
| `diff --check`, engine `5616b73`, schemi, nomi `@Test` < 50 | OK |
| Gradle / dispositivo | **NV** (suite `--rerun` sulla Cloud VM) |

- **Verdetto:** **SI UNISCE**, a condizione che la suite sulla VM risulti verde. Note N5-a, N5-b, N5-c non bloccanti.
