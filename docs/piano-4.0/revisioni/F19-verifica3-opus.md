# F12.pampai.19 · Verifica 3 (micro-delta) · critico indipendente #2 (Opus 5.5 high)

- **Worktree:** `D:\t3-worktrees\pampai\f12-19`, ramo `f12/19-import-classeviva`, HEAD `19e2bf0`
  (`19e2bf09bfce86bf0dbbf84900ed0141f08887a3`), genitore unico `64ac3d1`.
- **Perimetro letto:** `git diff 64ac3d1..19e2bf0`, cioè 4 file di codice e prova più i 2 verbali del giro 2
  (`F19-verifica2-opus.md`, `F19-verifica2-sol.md`). Contesto: `HistoryCompactor` dell'engine (`compact`, `shortened`,
  `estimateTokens`, `MAX_PAIRS`, `OLD_ANSWER_CHARS`), `Message.User/Assistant`, `validTurn`/`normalizeHeader` di P-04,
  `PampaiAssistChatImporter.saveComplete/readTurnsJson` e il bytecode di `androidx.room.Query` da `room-common-jvm-2.8.4.jar`
  nella cache Gradle, letto con `javap`.
- **Modalità:** sola lettura. Ho scritto solo questo verbale e ho fatto i calcoli a mano e con Python. **Gradle NV · dispositivo NV**:
  non ho fatto build, non ho lanciato prove né usato dispositivi. La suite `--rerun` su `19e2bf0` gira a parte sulla Cloud VM.

## Verdetto: **NON SI UNISCE**

Il codice di produzione chiude G2-01, G2-02 e G2-03. Il micro-delta però aggiunge una prova che, dai miei calcoli,
**fallisce sempre** (G3-01), e la correzione di N-a resta **inerte** (G3-02). Si sistemano entrambe con poche righe, solo nelle prove.

---

## 1. G2-01 · `trimStart` in `buildTextChatConversation`: CHIUSO (produzione)

- `cleanQ = question.trimStart()` e `cleanA = answer.trimStart()`. `isNotEmpty()` dopo `trimStart()` equivale al vecchio
  `isNotBlank()`, perché entrambi usano `Char.isWhitespace`. Quindi i turni scartati (con domanda e risposta vuote) sono gli stessi di prima.
- Dopo `trimStart()` il primo carattere della risposta non è uno spazio. Ne segue che `compact` con `answer.take(600)` (`OLD_ANSWER_CHARS`)
  contiene sempre almeno un carattere significativo. Il DB e la fotografia restano verbatim, perché il taglio avviene solo nella
  `Conversation` in memoria.
- La prova `compactKeepsContentWithLeadingSpaces` è corretta: verifica il verbatim in `assist_chat_turns` e in `turnsJson`, poi
  2 `Assistant` in `compact` con `risposta-dopo-spazi` presente.
- Nota (non bloccante): `trimStart` vale anche per le coppie v5 locali. Uno spazio o un a capo iniziale di una risposta del modello
  sparisce nella storia ripresentata. L'effetto è trascurabile, ma la frase del KDoc «lasciando intatti DB e coppie v5» è vera solo per il DB (vedi N3-b).

## 2. G2-02 · uno scambio O(N) per turno: CHIUSO (produzione) · prova ROSSA (G3-01)

- Il builder ora emette **un `Exchange` per ogni turno**, senza `pendingUser` e senza concatenazioni. Usa
  `ORPHAN_USER_PLACEHOLDER` (38 caratteri) o `ORPHAN_ANSWER_PLACEHOLDER` (26) quando manca un lato. Ogni scambio produce
  `User -> Assistant` non vuoti, quindi l'alternanza resta valida in `replay`, `compact` e `shortened`. Il costo è lineare e
  nessuno scambio supera un singolo turno P-04, per cui `foldPoint`, `compact` e `shortened` tornano a tagliare.
- La prova storica `orphansAndDuplicatesContinueInPampai` resta coerente con il nuovo builder. Gli scambi diventano
  `[ph,A0] [U1,A1] [U1,A1] [U2,ph] [U3,A3] [ph,A4] [U5,ph]` e la sequenza `A0,U1,A1,U1,A1,U2,U3,A3,A4,U5` è rispettata,
  perché i segnaposto non contengono `Turno-`. Il live-ask finisce con `[U5,ph]` seguito dalla nuova domanda `User`, quindi l'alternanza è salva.

**G3-01 (BLOCCANTE, solo prova) · `massiveOrphanRunStaysBoundedInBudget` fallisce sul ramo `Assistant`**
(`AssistChatImportEndToEndTest.kt:1317`).

- Per gli orfani `Assistant` ogni scambio vale `question = "[Messaggio precedente dell'assistente]"` (38) e
  `answer = "A$i-" + 1.900` (1.906).
- `compact` parte da `takeLast(MAX_PAIRS = 8)` e accorcia a 600 caratteri le risposte non ultime. 7 × (38+600) + (38+1.906) = 6.410
  caratteri, cioè ⌊6.410 / 3,5⌋ + 16 × 4 = **1.895 gettoni ≤ 2.000**. `compact` restituisce quindi subito **8 coppie = 16 messaggi**.
- L'asserzione `compactA.size in 2..8` è falsa e la prova va in errore con «compact Assistant taglia sotto budget».
  Ho ricontrollato il conto con Python sugli indici reali 4088–4095.
- Gli altri tre rami tornano: `compactU` = 3 coppie (1.680 gettoni, 6 messaggi), `shortU` = 6, `shortA` = 6 (563 gettoni a coppia).
- Il comportamento di produzione è giusto: `compact` resta sotto budget e porta al massimo `MAX_PAIRS` coppie. È sbagliato
  l'intervallo atteso. Correzione suggerita: `assertTrue(compactA.size in 2..2 * HistoryCompactor.MAX_PAIRS)` più
  `assertTrue(HistoryCompactor.estimateTokens(compactA) <= 2_000)`, da applicare a tutti e quattro i rami. In alternativa si può
  scendere a un budget per cui anche il ramo `Assistant` tagli sotto 8 coppie, per esempio 1.000.
- Se la suite della Cloud VM risultasse verde su questa prova, il mio conto sarebbe da rivedere. Lo ritengo però certo.

## 3. G2-03 · `turnsBytes` + `hasNul` + controllo dei byte: CHIUSO (produzione e prova)

- Le tre proiezioni del DAO (`getMeta`, `metaByChatId`, `metaByOwner`) aggiungono
  `length(CAST(turnsJson AS BLOB)) AS turnsBytes` e `(instr(CAST(turnsJson AS BLOB), X'00') > 0) AS hasNul`. Sul BLOB,
  `length` e `instr` lavorano sui byte reali, quindi non si fermano al NUL come fanno `length`/`substr` sul TEXT. Room mappa
  l'intero 0/1 su `Boolean`. `AssistImportedThreadMeta` è un POJO, non un'entità, quindi nessuno schema cambia.
- `saveComplete` scarta `hasNul || turnsBytes <= 0` **prima** di leggere le fette e prima di ogni decisione
  (`AlreadyImported`, estensione, sostituzione). In più `readTurnsJson` controlla `'\u0000' in out` e
  `out.encodeToByteArray().size == expectedBytes` come difesa in profondità. Su Android il DB è UTF-8, quindi il confronto dei byte è coerente.
- Nel codice di produzione l'unico lettore di `turnsJson` è `saveComplete`. `metaByChatId` e `metaByOwner` non hanno chiamanti che leggano il JSON.
- La prova (Caso 3) scrive davvero `turnsJson || char(0) || 'junk'` con `execSQL`. Verifica `hasNul`, verifica `turnsBytes = byte + 5`,
  poi controlla che sia il retry identico sia l'estensione lecita finiscano in `Incomplete/save_failed` senza conferme. I turni restano
  intatti e la riga corrotta non viene sovrascritta.
- Il Caso 4 copre anche N-b per `updatedAt < createdAt`. Ho verificato che l'estensione con il turno a 4.000 ms passa P-04, perché
  `validTurn` non confronta il turno con `updatedAtMillis`. Il rifiuto viene quindi davvero dalla guardia NUL.

## 4. N-a · controllo riflessivo del DAO: NON CHIUSO (G3-02)

**G3-02 (da correggere nello stesso giro; da sola non bloccherebbe)** (`AssistChatImportEndToEndTest.kt:919`).

- In `room-common-jvm-2.8.4.jar`, `androidx.room.Query` ha `@kotlin.annotation.Retention(BINARY)`, cioè
  `java.lang.annotation.Retention(RetentionPolicy.CLASS)`. L'ho verificato con `javap -v` sul `Query.class` della cache Gradle.
  Con `CLASS` l'annotazione **non è visibile via reflection**: `m.getAnnotation(Query::class.java)` restituisce sempre `null`.
- La prima riga della lambda è `val sql = ...?.value ?: return@mapNotNull null`. Ogni metodo esce lì e **anche il controllo su
  `Continuation`, che da solo funzionerebbe, non viene mai raggiunto**. `badQueries` è sempre vuota e la prova resta inerte come al
  giro 2: passerebbe con `SELECT *` e anche con `suspend fun get(): AssistImportedThreadEntity?`.
- Correzione suggerita:
  - calcolare `continuationReturnsEntity` su **tutti** i `declaredMethods`, prima o fuori dall'elvis;
  - escludere `upsert`, che ha `Continuation<? super Unit>` e quindi non è un falso positivo;
  - per l'SQL, che a runtime non è disponibile, rinunciare al controllo oppure leggere il sorgente del DAO dalla cartella del modulo,
    perché con Robolectric la directory di lavoro è il modulo.
  - Il commento «Verifica strutturale reale» va allineato.
- Le query di produzione sono comunque corrette: le ho rilette e nessuna seleziona `turnsJson` o `*`.

## 5. Integrità e vincoli

- `git diff --check 64ac3d1..19e2bf0` pulito.
- Il gitlink `engine` è `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` sia in `64ac3d1` sia in `19e2bf0`. `git diff --stat` su `engine` e
  `core-assistant/schemas` è vuoto, quindi gli schemi `7..13.json` non sono toccati.
- I due nuovi `@Test` hanno nomi di 36 caratteri (`compactKeepsContentWithLeadingSpaces`, `massiveOrphanRunStaysBoundedInBudget`).
  Il più lungo del file resta `clearAppHistoryGuardBlocksDuringHistory` (39), sotto i 50.
- Import e helper usati dal delta esistono già: `AtomicBoolean`, `HistoryCompactor`, `Message`, `ProviderId`,
  `AssistChatTurnEntity`, `rowMeta`, `encodeTurns`/`decodeTurns` pubblici nel companion, `ExecutorKit(clock = ...)`.
- Le prove di rollback (`upsertAttempted` + messaggio esatto) e del clock (`clock = clock` passato a `ExecutorKit`, turni senza
  `requestId`, `lastAtMillis == now`) chiudono i limiti segnalati da Sol al giro 2.

## 6. Note non bloccanti

- **N3-a.** Il ramo `Assistant` di `massiveOrphanRunStaysBoundedInBudget` non verifica `none { isBlank }` su `compactA`/`shortA`.
  Il ramo `User` invece lo fa. Va aggiunto insieme alla correzione di G3-01.
- **N3-b.** Il KDoc di `TextChatPlan.toConversation` (`AssistExecutor.kt:970-976`) descrive ancora la vecchia fusione degli orfani
  («gli orfani si fondono con gli scambi vicini… I turni accoppiati di .4c restano identici»). Ora c'è uno scambio per turno con
  segnaposto e `trimStart`. Lo stesso vale per «coppie v5 intatte» nel KDoc di `buildTextChatConversation` (vedi §1).
- **N3-c.** `trimStart` usa `Char.isWhitespace`: 600 caratteri invisibili non spazio, come U+200B, passerebbero ancora il `take(600)`
  di `compact`. L'engine però non li considera blank e P-04 li accetta, quindi non è una regressione: lo segnalo solo per completezza.

## 7. Esito

| Rilievo | Esito |
| --- | --- |
| G2-01 | Chiuso (produzione e prova) |
| G2-02 | Chiuso in produzione · **prova nuova rossa (G3-01, bloccante)** |
| G2-03 | Chiuso (produzione e prova) |
| N-a | **Non chiuso (G3-02)**: `@Query` ha retention `CLASS`, il filtro esce prima del controllo su `Continuation` |
| `engine/`, schemi `7..13.json`, nomi `@Test` < 50 | Rispettati |

- **Verdetto:** **NON SI UNISCE**. Bloccante G3-01. Da correggere nello stesso giro: G3-02. Note: N3-a, N3-b, N3-c.
- **Gradle NV · dispositivo NV.**
