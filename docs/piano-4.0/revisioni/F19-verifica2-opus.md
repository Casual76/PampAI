# F12.pampai.19 · Verifica 2 · critico indipendente #2 (Opus 5.5 high)

- **Worktree:** `D:\t3-worktrees\pampai\f12-19`, ramo `f12/19-import-classeviva`, HEAD `64ac3d1` (genitore unico `271e775`)
- **Perimetro letto:** i verbali del giro 1 (`F19-verifica1-opus.md`, `F19-verifica1-sol.md`), tutto `git diff 271e775..64ac3d1`
  e il contesto dei file toccati: `AssistChatStore` (prontezza, guardie, `runImportWrite`), `AssistChatRepository`,
  `AssistFileChatService.ask/askTextChat`, `AssistFileChatViewModel` (dispatcher della domanda), `AssistDurable`,
  `PampaiAssistChatImporter` (`canReplace`/`alreadyCovered`/ordine delle decisioni), il DAO dei fili e le regole P-04
  dell'engine (`AiAssistImportProtocol.validTurn/normalizeHeader`).
- **Modalita':** sola lettura. Ho scritto solo questo verbale. **Gradle NV · dispositivo NV** (nessuna build, nessun test
  eseguito da me, nessun dispositivo; la suite `--rerun` sui 3 moduli gira a parte sulla Cloud VM).

## Verdetto: **SI UNISCE**

Tutti i rilievi bloccanti del giro 1 (B1 Opus, Sol #1–#7) sono chiusi nel codice di produzione. Restano 5 note non
bloccanti, quasi tutte sulla forza delle prove (§10).

---

## 1. B1 / Sol #2 · `CursorWindow` 2 MiB — CHIUSO

- `AssistImportedThreadDao` non ha piu' query che rendono la riga intera: `getMeta`, `metaByChatId` e `metaByOwner`
  proiettano `owner, externalId, chatId, title, createdAtMillis, updatedAtMillis, length(turnsJson) AS turnsChars` in
  `AssistImportedThreadMeta`. Il JSON si legge solo con `turnsSlice` (`substr(turnsJson, :offset, :limit)`). Restano
  `@Upsert`, `delete` e `deleteByChatId`, che non leggono righe. Nel codice di produzione nessun altro accesso legge
  `assist_imported_threads` (ho cercato in `app`, `core-assistant` e `feature-*`).
- `readTurnsJson`: `offset` parte da 1 e avanza di `part.codePointCount(...)`. Va bene perche' per un TEXT SQLite
  `length`/`substr` contano caratteri UTF-8, cioe' punti di codice, e la fetta non spezza mai una coppia surrogata.
  Una fetta nulla o vuota fa uscire dal ciclo, e il controllo finale `codePointCount == turnsChars` lancia →
  `save_failed`. 200.000 punti di codice per fetta fanno al massimo circa 800 KiB, anche se sono tutti caratteri da 4 byte.
  La lettura avviene nella stessa transazione, dentro `runImportWrite`. Non ci sono NUL grezzi, perche' il JSON li
  codifica come escape e `validTurn` li rifiuta, quindi `length()` non si ferma prima della fine.
- `largeThreadOver2MbReopensAndRetries`: 220 turni da circa 13.500 caratteri JSON con 🌿 (circa 2,97 MB, quindi
  circa 15 fette). Importa, chiude Room, riapre lo stesso file WAL e prova il retry esatto (`AlreadyImported`), un'estensione
  con ACK perso (`AlreadyImported` confermato) e il round-trip di `turnsJson`. Il `chatId` resta lo stesso.
- Lo schema `13.json` e `7..12.json` sono invariati (`git diff --stat` vuoto su `core-assistant/schemas`).
- Nota N-a al §10: il controllo riflessivo del DAO dentro la prova e' inerte.

## 2. Sol #1 · PA-22 `startupDepth` — CHIUSO

- `runImportWrite` chiama ora `ensureDataStartupReady()`, che guarda solo `ready()` (`DataStartup.usable`), ignora
  `startupDepth` e restituisce `waited && ready()`. Sotto il monitor chiama di nuovo `check(ready())` prima di
  `database()`. Il permesso `usable()`/`duringStartup` resta per i passi interni della pulizia.
- `startupDepthStillBlocksImport` ferma davvero `duringStartup` con una barriera (`startupDepth > 0`, ready falso). Verifica
  `Incomplete/save_failed` con zero aperture del DB, poi il retry confermato dopo `ready = true`. Con il codice di prima
  (`ensureUsable`) la prova sarebbe fallita, quindi copre davvero la regressione.
- `realHostingColdDataStartupNoDbOpen` usa il vero `PampaiAssistHosting` con `dagger.Lazy` che conta le aperture, e
  `DataStartup` in `Running` e poi `Failed`. Costruzione, negoziazione (annuncia `import v1`) e `saveComplete` fanno zero
  aperture. Copre anche gran parte di Sol #9.

## 3. N1/N2 + Sol #3 · turni orfani — CHIUSO

- `AssistExecutor.buildTextChatConversation` funziona cosi':
  - `User` orfano: resta in sospeso e si fonde con la domanda dopo, se il fence e' lo stesso; altrimenti si chiude con
    `[Nessuna risposta salvata]`.
  - `Assistant` orfano: prende la `User` in sospeso. Se non ce n'e', va in coda alla risposta precedente (stesso fence),
    altrimenti diventa `[Messaggio precedente dell'assistente]` → risposta.
  - Turno vuoto: si salta.
  - Il risultato non ha mai `Exchange.messages` e non ha mai testi vuoti, quindi `replay`, `compact` e `shortened`, che
    usano `question`/`answer`, producono sempre `User → Assistant` alternati e non vuoti.
  - Le coppie v5 senza orfani pendenti producono lo stesso `Exchange(qText, answer, emptyList(), providerId,
    createdAt, fence)` di prima.
- La prova controlla `replay`, `compact(budget)` e `shortened(budget)` sullo stesso filo, piu' la domanda reale verso il
  modello finto, con una sequenza attesa esplicita (`A0 U1 A1 U1 A1 U2 U3 A3 A4 U5`, il timeout escluso). L'ho
  ripercorsa a mano sul codice e torna. P-30a resta all'engine, gia' accettato in R37.

## 4. Sol #4 · corsa tra reimport e domanda locale — CHIUSO

- `ask` chiama `store.beginLocalAsk(chatId)` subito dopo essere entrato in `chatQueue.withChat`, prima di
  `store.chat(...)` e quindi prima della lettura della storia, e chiama `endLocalAsk` in un `finally` che copre sia il ramo
  file sia `askTextChat`. Quest'ultimo chiama l'esecutore in modo sincrono, quindi il turno locale viene salvato prima del
  `finally`.
- L'ordine dei lucchetti e' sempre `chatQueue` → monitor dello store → `guardLock` (in `beginLocalAsk`/`endLocalAsk`,
  in `removeChat` e in `appendTurn`). L'import prende monitor → `guardLock` → transazione e non entra mai in
  `chatQueue`. **Nessun deadlock.** La domanda gira su `Dispatchers.IO` (`AssistFileChatViewModel`, `withContext(IO)`),
  quindi l'attesa sul monitor non blocca il filo principale.
- `check(!hasActiveLocalAsk)` sta solo nel ramo di sostituzione. Il retry identico non entra in quel ramo, perche'
  `canReplace` e' falso a `updatedAt` e numero di turni uguali, e quindi da' `AlreadyImported`. Dopo il commit del turno
  `OriginPampai` la stessa sostituzione diventa `Conflict`. `localAskBlocksReplaceAllowsRetry` prova i tre passi, con il
  modello finto fermo dopo aver letto la storia, e verifica la fotografia A intatta.

## 5. Sol #5 · guardie di «Togli la cronologia» e «Svuota tutto» — CHIUSO

- `clearAppHistory`: `onBeginClearChats` → `beginOwnerClear` (contatore annidabile con quello di `deleteAppChats`) parte
  prima di `historyStore.deleteApp` e finisce in un `finally` dopo `onForgetChats`. Se la guardia stessa fallisce,
  l'errore viene registrato e la pulizia continua. Il collegamento di produzione (riga 73 del coordinatore) e' corretto.
- `FromAppsViewModel.clearAll`: `beginAllClear` parte prima di `historyStore.clear()`, con `try/finally` attorno a
  `deleteAllChats()`, dentro `AssistDurable.run` (IO e `NonCancellable`). L'`@Inject` passa `chats::beginAllClear` e
  `chats::endAllClear`. Non ho trovato altri punti d'ingresso che svuotano tutto.
- Prove:
  - `clearAppHistoryGuardBlocksDuringHistory` usa il coordinatore vero, un DAO della cronologia fermato con una barriera
    e un import vero in mezzo (`save_failed`, nessuna riga), poi il reimport lecito.
  - `AssistImportUiTest.clearAllGuardBlocksDuringHistory` verifica la profondita' della guardia durante `clear()` e
    durante `deleteAllChats()` (vedi N-c).

## 6. Sol #6 · validazione P-04 della fotografia riletta — CHIUSO

- `decodeTurns` rifiuta `[]` e piu' di 4096 turni. Per ogni turno usa `validStoredTurn`, che e' **identica** a
  `AiAssistImportProtocol.validTurn`: `timestampMillis >= 0`, testo lungo 1..16K, non blank, senza NUL, Unicode valido,
  e `requestId`/`outcome` validati con `validLabel` a 256/64 caratteri. Sui metadati controlla `createdAt < 0` o
  `updatedAt < createdAt`, come `normalizeHeader`. Dato che le regole coincidono con quelle d'ingresso, nessun filo
  accettato dall'engine puo' poi diventare illeggibile e bloccarsi.
- Il controllo avviene prima di `canReplace`, quindi `[]` non fa piu' da «prefisso vuoto» da sostituire.
  `corruptEmptyAndInvalidJsonFailClosed` prova `[]`, il testo blank e il timestamp negativo: `save_failed` con i turni
  intatti (vedi N-b).

## 7. Sol #7 · `toString()` (SEC-35) — CHIUSO

- I `toString()` di `FromAppsFileChat`, `AssistFileChatTurnUi` (`done=`), `AssistFileChatUi` (conteggi e booleani),
  `AssistImportedThreadMeta` (ore e `chars`) e `AssistChatTurnEntity` (`done=` al posto di `outcome` grezzo) sono neutri.
- Sentinelle su tutti i campi sensibili in `sec35ToStringHidesImportContent` e `uiModelsToStringHideSecrets`, compreso il
  dettaglio con un turno, lo streaming, l'errore e l'avviso.

## 8. N3–N6 + Sol #9–#11 — CHIUSI

- **N3:** `hasTurnWithOrigin` con `SELECT EXISTS(...)`.
- **N4:** `questions = paired.count { question.isNotBlank() }` sia nel filo nuovo sia nella sostituzione. Asserito a 6
  sul filo degli orfani.
- **N5:** `lastAtMillis = minOf(updatedAt, clock())`, con la fotografia verbatim. La prova
  `futureSourceClockClampedOnContinue` verifica anche che `lastQuestion` si aggiorni continuando la chat.
- **N6:** il KDoc di `runImportWrite` spiega perche' le chat importate non entrano in `chatGenerations`.
- **Sol #9:** coperto da `realHostingColdDataStartupNoDbOpen`.
- **Sol #10:**
  - `reopenLostAckAndRollbackOnThirdWrite`: chiude e riapre Room dopo il commit e verifica `AlreadyImported` con lo
    stesso `chatId`.
  - Un guasto iniettato su `assistImportedThreads().upsert` (l'ultima scrittura) lascia vuote tutte e tre le tabelle.
  - `Migration12To13Test` confronta `id`, `role`, `text` e `parentId` delle due righe `messages`.
- **Sol #11:**
  - In `AssistImportUiTest` lo spy pubblica `toolsEnabled = on`, e la prova aspetta `toolsOn`, l'avviso «strumenti accesi»
    e «Spegni».
  - In `changePagesShowsInfoNotError` c'e' `waitUntil` sul nodo atteso.

## 9. Integrita' Git, immutabili e nomi `@Test` — OK

- `64ac3d1` ha come unico genitore `271e775`. Il worktree e il submodule sono puliti. Il gitlink di `engine` e' a
  `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` in entrambi i commit.
- Diff vuoto su `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, sui manifest e su `core-assistant/schemas/`.
- 10 nuovi `@Test` nel giro 2 (8 in `AssistChatImportEndToEndTest`, 2 in `AssistImportUiTest`). Il nome piu' lungo e'
  `clearAppHistoryGuardBlocksDuringHistory` con 39 caratteri, quindi tutti sotto 50.

## 10. Rilievi residui (non bloccanti)

**N-a · Il controllo riflessivo «nessuna `SELECT *`» e' inerte** — `AssistChatImportEndToEndTest.kt`, inizio di
`largeThreadOver2MbReopensAndRetries`.
- Tutti i metodi del DAO sono `suspend`. Sulla JVM restituiscono `Object` e il tipo vero sta nel parametro
  `Continuation<? super T>`, quindi `returnType`/`genericReturnType` non vedono mai `AssistImportedThreadEntity`.
- La lista e' sempre vuota: se qualcuno rimettesse `suspend fun get(): AssistImportedThreadEntity?`, la prova passerebbe lo
  stesso.
- La correzione di produzione e' giusta (l'ho verificata leggendo il codice). Si ripara controllando
  `genericParameterTypes` (l'ultimo, `Continuation<...>`) oppure i testi delle `@Query` (nessun `*` e nessun
  `turnsJson` fuori da `substr`/`length`).

**N-b · Copertura parziale della validazione riletta** — `corruptEmptyAndInvalidJsonFailClosed`.
- Prova `[]`, il testo blank e il timestamp negativo, ma non piu' di 4096 turni, NUL, Unicode non valido, etichette con
  caratteri di controllo, `createdAt` negativo o `updatedAt < createdAt` sui metadati.
- Inoltre non verifica la riga `assist_imported_threads` dopo il rifiuto (la transazione la lascia com'era, ma la prova non
  lo controlla).
- Il codice c'e' ed e' identico a `validTurn`: e' una prova da allargare, non un difetto.

**N-c · La guardia di «Svuota tutto» e' provata con callback** — `AssistImportUiTest.clearAllGuardBlocksDuringHistory`.
- Il ViewModel riceve contatori finti, non lo store vero con un import in mezzo come per «Togli la cronologia».
- Il collegamento `@Inject` (`chats::beginAllClear`/`endAllClear`) e' banale e il resto della catena e' coperto da
  `guardsRefuseImportDuringClears`, quindi il rischio e' basso.

**N-d · Costo di `substr` sui fili vicini a 8 MiB** — `PampaiAssistChatImporter.readTurnsJson`.
- Ogni `substr` rilegge e scorre in UTF-8 tutto il valore, quindi il costo cresce come O(N²/fetta): circa 40 fette da 8 MB
  sotto il monitor dello store, sul filo Binder.
- E' accettabile (centinaia di ms nel caso peggiore e raro). Va annotato e, se serve, si possono usare fette piu' grandi
  (circa 400K punti di codice restano sotto 2 MiB).

**N-e · Prova del limite reale della `CursorWindow`.**
- Non ho verificato se Robolectric 4.17 (`@Config(sdk = [35])`) applica la finestra di 2 MiB.
- La prova da 2,97 MB dimostra comunque che lettura a fette, ricomposizione e riapertura funzionano. Il limite reale resta
  da toccare nel giro sul Tab S9 (§5 del brief): un seed oltre 2 MiB, poi re-invio ed estensione.

---

## Stato

- **Verdetto:** **SI UNISCE**. Nessun bloccante residuo. Note non bloccanti: N-a, N-b, N-c, N-d, N-e.
- **Gradle NV · dispositivo NV.**
