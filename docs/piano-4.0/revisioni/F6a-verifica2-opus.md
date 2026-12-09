# F12.pampai.6a · Verifica 2 · critico indipendente #1 (Opus 5.5 high)

- **Ramo:** `f12/6a-aria-drawer-search` · **HEAD verificato:** `c2a5f47021eedc83d530581a55c48ec02a4abce6`
- **Delta esaminato:** le correzioni `cabc3c9..c2a5f47` (17 file, +908/−116, compresi i due verbali del giro 1), più il delta intero `87d6954..c2a5f47` per i controlli meccanici.
- **Metodo:** ho letto in modo statico:
  - i due verbali del giro 1 (`F6a-verifica1-opus.md`, `F6a-verifica1-neon.md`);
  - il diff delle correzioni nei sorgenti veri;
  - i sorgenti dell'engine pinnato che il diff chiama: `FluidSearchIndex.search`/`hit`/`deleteAll`/`clearRecents`/`cursor`, `FluidSearchQuery.MaxLimit`, `fluidGlassModalObscured`, `FluidAriaWarmUp`, `FluidPressGrip`, `FluidSearchState.failure`.
- **Gradle NV · dispositivo NV.** Non ho compilato né lanciato test. Non ho aperto `local.properties` né alcun segreto.

## Verdetto: **SI UNISCE**

**I quattro bloccanti di Neon (B1–B4) sono chiusi nel codice.** Ognuno ha una prova che sul codice del giro 1 sarebbe fallita, o che si sarebbe bloccata nel caso di NB-1.

**Anche i non bloccanti chiesti sono chiusi:** NB-1/NB1, NB-2, NB-3, NB2, NB3/NB-9, NB4, NB5+NB7, NB6.

**Non ho trovato regressioni né errori di compilazione evidenti.** Restano sei osservazioni non bloccanti (§4), da annotare per `.6b`/`.6c`.

---

## 1. Controlli meccanici: **tutti OK**

| Controllo | Esito |
|---|---|
| `git rev-parse HEAD` | `c2a5f47021eedc83d530581a55c48ec02a4abce6` ✔ |
| `git diff --check 87d6954..c2a5f47` | pulito (exit 0) ✔ |
| `engine/` | gitlink `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`, `git -C engine status` vuoto, nessuna riga sotto `engine/` nel diff ✔ |
| `engine.properties`, `settings.gradle`, `docs/piano-4.0/piano.md`, `core-assistant/schemas/7.json..14.json` | assenti dal diff (nessun `15.json`, Room resta v14) ✔ |
| Gradle | Nel delta intero cambiano solo `app/build.gradle` (`:engine-ai-ui`) e `feature-assistant/build.gradle` (`:engine-search`), già visti al giro 1. Le correzioni non toccano nessun `build.gradle` ✔ |
| `AndroidManifest.xml` | unica riga cambiata: `android:icon="@drawable/fluid_aria_mark_mono"` del tile. Zero permessi nuovi ✔ |
| Compose in `:core-assistant` | `grep -rl androidx.compose core-assistant/src/main`: nessun risultato ✔ |
| Nomi `@Test` nuovi | sono 10 nelle correzioni. Il più lungo è `fts4ClearsRecentsOnForgetClearAndRebuild` (40 caratteri), tutti < 50 ✔ |

## 2. Chiusura dei rilievi del giro 1

### B1 / NB-4 · Cassetto oscurato sotto i modali: **chiuso**

**Il codice.** `PampaiRoot.kt:293` ora è `Box(Modifier.fillMaxSize().fluidGlassModalObscured().glassBackdropSource(drawerBackdrop))`. Il cassetto torna alla pari col contenitore delle pagine, esattamente come prima di F6a, quando stava dentro la scatola oscurata della radice.

**La prova.** `AriaDrawerTabletTest.modalOverDrawerObscuresDrawerToTalkBack` è reale:
- ha un host vero, `DrawerWorkspace` dentro una scatola con `fluidGlassModalObscured()` e un `FluidAlert`;
- controlla `HideFromAccessibility` assente prima e presente con l'avviso aperto.

In più `rootComposesDrawerBetweenNavAndModals` ora richiede la stringa `.fluidGlassModalObscured().glassBackdropSource(drawerBackdrop)` in `PampaiRoot.kt`.

**Limite noto (O-2).** Il modificatore pubblico dell'engine segna solo il nodo che lo porta, non i figli (`FluidGlassModalHost.kt:407-419`, una scelta documentata per Compose 1.10). È lo stesso trattamento delle pagine, quindi non è una regressione di F6a. Il comportamento reale con TalkBack resta NV.

### B2 · Starvation e falsi duplicati in `conversationsQuery`: **chiuso**

**Il percorso dell'`offset`.** L'ho seguito fino all'engine:
- `PampaiSearchRequest.offset` (default 0);
- `FluidSearchBackend.search` passa `offset = request.offset.coerceAtLeast(0)`;
- `FluidSearchIndex.search` fa `merged.drop(query.offset).take(query.limit)`, con un ordine stabile (`score`, `ts`, `rid`: «le pagine non si sovrappongono»);
- `InMemorySearchBackend` applica `.drop(offset)` dopo l'ordinamento e prima di `take`.

**La condizione d'uscita del `while`.** Ho controllato a mano `PampaiSearchIndex.kt:448-505`:
- `pageSize` parte da `(limit*4).coerceIn(limit, 500)` e dopo la prima pagina passa a `MaxRequest = 500`, che è uguale a `FluidSearchQuery.MaxLimit`. Il `coerceIn(1, MaxLimit)` del backend non riduce mai la pagina sotto `pageSize`.
- `FluidSearchIndex.hit()` dichiara `FluidSearchHit?` ma restituisce sempre un risultato. Quindi `hits.size == min(limit, total − offset)`, e `matches.size < pageSize` vuol dire davvero «finito».
- `offset += matches.size` è corretto. Il tetto `MaxScanDocs = 5_000` chiude il ciclo.
- `matches.isEmpty() → break` evita giri a vuoto.

**Il salto veloce** (`:463`), a lista piena:
- scarta tutto, tranne un match nel corpo di una conversazione che ha ancora un posto solo-titolo da promuovere;
- il ciclo `for` esce (`:500`) quando la lista è piena e non resta niente da promuovere;
- il `while` esce comunque perché `out.size < limit` è falso.

Corretto. La promozione sul posto vale quindi solo dentro la pagina in cui la lista si riempie: è un limite accettabile.

**Duplicati titolo+corpo.** Ho seguito i due ordini possibili:
- **Prima il corpo:** `seenConversations` contiene la conversazione e ogni successivo passaggio solo-titolo viene scartato (`:488`).
- **Prima il titolo:** il passaggio occupa `titleOnlySlot`. Il primo match nel corpo lo sostituisce sul posto (`out[slot] = hit`) e toglie il posto dalla mappa. I successivi passaggi solo-titolo vengono scartati, quelli nel corpo si accodano (un risultato per messaggio, come prima).

Nessun falso duplicato, nessuna perdita.

**Le prove esercitano davvero la paginazione.** Le domande di `startTurn` nascono `DONE` (`ConversationsRepository.kt:945`), quindi:
- `titleMatchLongChatDoesNotStarveOthers` ha 44 documenti col titolo corrispondente (peso 3) contro una prima pagina di 32;
- `fts4LongTitleChatDoesNotStarveOthers` ne ha 40.

Sul codice del giro 1 l'altra chat sarebbe rimasta fuori. Allo stesso modo `titleAndBodyMatchEmitsNoExtraTitleHit` e la seconda metà del test FTS4 sarebbero fallite, con 2 risultati invece di 1.

**`fromAppsQuery`** è paginato con la stessa forma ed esce correttamente con `if (out.size >= limit) break`.

### B3 · Turni locali sui fili importati: **chiuso**

**La query.** `AssistChatDao.localTurnExcerpts` (`AssistChats.kt:255-263`):
- filtra in SQL con `origin != :excludedOrigin ORDER BY seq DESC, id DESC LIMIT :limit`;
- taglia domanda e risposta con `substr(…, 1, :chars)`;
- `origin`, `question` e `answer` sono `NOT NULL` (entità `:81-94`), quindi il confronto `!=` non perde righe con `NULL`.

**La quota garantita.** `assistChatDoc` dà ai turni locali una quota di `ImportLocalChars = 16_000`. La fotografia prende il resto, `BodyChars − locale − 1`, o tutti i 32 000 caratteri se non ci sono turni locali: nessuna regressione per i fili senza continuazione.

**La guardia `.19`** è intatta: `excerptByChatId(chat.chatId, ImportExcerptChars)` non cambia, e nessuna query nuova legge `assist_imported_threads.turnsJson` intero.

**Le prove.**
- `fts4HugeImportFindsLocalContinuation` ha un JSON > 2,5 MiB (`assertTrue(… > 2_500_000)`), 70 turni `app` e un turno `pampai` in coda, e trova sia «interrogazione» sia «pagella».
- `hugeImportKeepsLocalFollowUpTurns` (in memoria) copre anche la ricostruzione completa. La sua fotografia è di circa 126 KB, non 2,5 MiB, ma la soglia della guardia la copre già il test FTS4.
- Nessun indice `UNIQUE` su `(chatId, seq)`, quindi gli `insertTurn` delle prove non vanno in conflitto.

### B4 / NB-5 · Ricerche recenti: **chiuso**

**Il codice.**
- `PampaiSearchBackend.clearRecents()` ha un default vuoto. `FluidSearchBackend` lo inoltra a `index.clearRecents()`, che riscrive `meta['recents']` vuoto.
- Viene chiamato in `rebuild()` (`:316`), `Op.ClearConversations` (`:251`), `Op.RemoveAssistApp` (`:262`) e `Op.ClearAssist` (`:265`).

**La prova.** `fts4ClearsRecentsOnForgetClearAndRebuild` controlla `index.recents().isEmpty()` dopo tre azioni:
- **`deleteApp`:** «Dimentica l'app».
- **`clear`:** «Togli la cronologia».
- **`deleteAll` + `syncAll`:** la ricostruzione.

Il terzo passo è valido: il marker sta in `meta['cursor:…']` (`FluidPampaiSearch.kt:105`, `FluidSearchIndex.kt:270`), che `deleteAll()` cancella. Quindi `sync` vede il marker mancante e ricostruisce davvero.

### NB-1 / NB1 · Il lavoratore sopravvive a un annullo estraneo: **chiuso**

**Il codice.** Nei tre punti c'è ora `currentCoroutineContext().ensureActive()` seguito da `note(…)`:
- il ciclo del lavoratore (`:213-215`);
- `sync` (`:299-301`);
- il `launch` di `afterCommit` (`:172-173`).

Il contesto è quello giusto in tutti e tre, perché le chiamate stanno dentro la coroutine di `scope`. Se lo scope viene chiuso davvero, l'eccezione si rilancia. `Op.Run` continua a completare sempre `done`, perché il suo `catch (Throwable)` è già dentro il blocco.

**La prova.** `workerSurvivesLocalCancellation` lancia una `CancellationException` alla prima `put` delle conversazioni, che avviene in `reindexMessage`, fuori dal `try` di `sync`. Poi cerca una seconda conversazione. Sul codice del giro 1 la prova si sarebbe bloccata su `done.await()`.

### NB-2 · `dirty` separato per corpus: **chiuso**

**Il codice.**
- `dirty` ora è un `ConcurrentHashMap.newKeySet<PampaiSearchCorpus>()`.
- `Op.corpus` assegna ogni operazione al suo corpus. `Sync` e `Run` non hanno corpus e segnano entrambi, ma non vengono mai accodati prima dell'avvio, perché passano da `ensureStarted`.
- `sync` legge e toglie il segno corpus per corpus (`dirty.remove(corpus)`).

**L'ordine Dekker** resta valido: si segna prima di rileggere `started`, e `started.set(true)` avviene prima che il lavoratore esegua `Sync`.

### NB-3 · `HistoryViewModel`: **chiuso**

I due `runCatching`, la ricerca e `openHit`, sono diventati `try`/`catch (CancellationException) { throw e }` / `catch (Exception)`. L'import di `kotlinx.coroutines.CancellationException` è presente.

### NB2 · `currentMarker()` legato all'archivio: **chiuso, e sicuro**

**Il codice.** `currentMarker() = "$Marker:${db().openHelper.databaseName ?: "memory"}"`, con `Marker` portato a `pampai-room-sync-2`.

**Perché è sicuro con l'avvio pigro.** Viene chiamato solo da `sync` e da `Op.ClearConversations`, cioè dentro il lavoratore, che parte dopo `awaitReady()` in `ensureStarted`. Nessun accesso a Room prima di `DataStartup.usable`.

**Le prove.** Nessuna prova esistente fissa il marker a mano: le uniche occorrenze di `Marker` nei test sono altre variabili.

**Effetto collaterale previsto.** Al primo avvio dopo l'aggiornamento entrambi gli indici si ricostruiscono una volta, e le recenti vengono cancellate (O-5).

### NB3 / NB-9 · `FluidAriaWarmUp` incondizionato: **chiuso**

**Il codice.** `FluidAriaWarmUp()` ora sta dentro `PampaiTheme`, prima di `startupScreen(...)` (`MainActivity.kt:145-147`). Copre sia l'avvio a freddo sia quello a caldo.

**Il costo.** L'implementazione (`FluidAriaMark.kt:344-348`) è un `remember(view, lens) { requestWarmUp }` una tantum. Resta in composizione senza costi e senza database.

**La prova.** `startupPageWarmsUpThePerla` è aggiornata con l'ordine `PampaiTheme < FluidAriaWarmUp < PampaiRoot < StartupPage`.

### NB4 · Un solo call-site di `DrawerWorkspace`: **chiuso**

**Il codice.**
- `hiltViewModel()` resta pigro: la condizione è ancora `if (enabled || onScreen) hiltViewModel() else null`. Durante l'onboarding e fuori dalla Home, a cassetto chiuso, non viene creato nessun ViewModel e non si tocca Room.
- Le `collectAsStateWithLifecycle()` condizionali sono lecite in Compose.
- I `null` passati a `onMemoryPage/onReminders/onFromApps/onUsage` combaciano con la firma nullable (`AriaDrawer.kt:222-225`).
- Gli avvisi restano dopo `if (viewModel == null) return`.

**Il limite (O-3).** Vedi §4.

### NB5 + NB7 · Errore dell'indice in «Dalle app»: **chiuso**

**Il codice.**
- `FromAppsRoute` dà la precedenza a `search.failure` (proprietà che esiste in `FluidSearchUi.kt:252`). In quel caso `searchHits = null` e `searchFailed = true`.
- `FromAppsScreen` mostra «Impossibile cercare adesso» prima di «Cerco…».

**La prova.** `searchSaysPendingAndNoResults` ora percorre i tre stati, «Cerco…», «Nessun risultato per «zanzibar»» e l'errore, con `mutableStateOf` dentro un unico `setContent`.

### NB6 · Tre correzioni: **chiuso**

**`FluidPressGrip.YieldsToScroll` sul tasto `…`.** È applicato in `AriaDrawer.kt:415`, e l'enum esiste in `engine-ui`.

**`WHERE ready = 1`.** Ora vale in quattro punti:
- `chatIds()` e `count()`, così il conto di sincronizzazione converge;
- `rebuild`, con `takeIf { it.ready }`;
- `reindexAssistChat`, dove una chat non pronta viene tolta dall'indice;
- il ricontrollo di `fromAppsQuery`.

Il passaggio a pronta viene reindicizzato: `AssistChatStore.put` chiama `indexAssistChat` a ogni `put` accettato (`AssistChatStore.kt:269`), e `ready` non torna mai indietro (`promotedReady`). La prova è `stagingUnreadyAssistChatNotIndexed`.

**Il titolo privato di default.** `hasPrivateDefaultTitle` vale solo con `!autoTitled`:
- un titolo scritto a mano (`renameManual`) o generato dal modello (`renameAuto`) imposta `autoTitled = 1` e non viene mai nascosto;
- nell'indice, i turni pubblici hanno `Title = ""`;
- `reindexMessage` reindicizza tutta la conversazione quando il primo turno diventa privato;
- nella ricerca con `includePrivate = false` il titolo diventa «Conversazione», e i passaggi solo-titolo vengono scartati.

Con `includePrivate = true`, nel cassetto, la conversazione si trova ancora tramite i messaggi privati, che conservano il titolo. La prova è `mixedPrivateTitleHiddenFromToolSearch`.

## 3. Regressioni introdotte da `c2a5f47`

Non ne ho trovate.

- **Compilazione e import:** coerenti. Ho controllato:
  - `currentCoroutineContext` ed `ensureActive` importati;
  - `FluidPressGrip` importato;
  - le firme di `AssistChatTurnEntity`, `AssistChatEntity`, `PampaiSearchBackends` (`fun interface`), `DrawerWorkspace` e `FromAppsScreen`.
- **Semantica Compose:** l'ordine dei modificatori (`fluidGlassModalObscured` prima di `glassBackdropSource`) non cambia il campionamento.
- **Prove:** tutte usano API esistenti. Nessuna dipende da un ordine di punteggio fragile: nel caso titolo+corpo la sostituzione sul posto dà lo stesso risultato in entrambi gli ordini.

## 4. Osservazioni non bloccanti (per `.6b`/`.6c` o il registro)

1. **O-1 · Costo della paginazione.**
   - **Il problema.** Ogni pagina rifà l'intera query FTS4 (`lexical()` calcola tutti i candidati, poi `drop`/`take`): fino a 10 scansioni con `MaxScanDocs = 5_000`. Inoltre ogni passaggio solo-titolo già visto paga comunque `db().messages().get(messageId)` prima del controllo `seenConversations`.
   - **Correzione possibile.** Anticipare `if (!match.bodyMatched && conversationId in seenConversations) continue` subito dopo aver letto `conversationId`.
   - **Perché non blocca.** Non tocca la correttezza: è lavoro sprecato sulle chat molto lunghe.
2. **O-2 · B1 nasconde solo il nodo.** `fluidGlassModalObscured()` marca il contenitore, non i figli (scelta dell'engine, Compose 1.10). La prova verifica il segno sul contenitore. Va controllato con TalkBack sul telefono (NV), insieme alla pagina, che ha lo stesso trattamento.
3. **O-3 · NB4 a metà.**
   - **Cosa funziona.** Con il ViewModel a `null` il sottoalbero di `FluidDrawer` sopravvive.
   - **Il limite.** `drawerHistory` non viene emesso, quindi la `LazyColumn` resta senza le righe della cronologia. Se viene misurata a cassetto chiuso, la posizione di scorrimento si azzera comunque al ritorno.
   - **L'effetto.** Invisibile a cassetto chiuso. Da guardare sul telefono.
4. **O-4 · La prova B3 in memoria è piccola.** La fotografia è di circa 126 KB, sotto la soglia di 2,5 MiB della guardia. La soglia la copre la prova FTS4, quindi va bene. Il commento della prova in memoria dice giustamente «> 32 KB», non 2,5 MiB.
5. **O-5 · Le ricostruzioni cancellano le recenti.**
   - **L'effetto.** Ogni ricostruzione, compresa quella una tantum dovuta al nuovo marker `sync-2` e quelle per un conto disallineato dopo un crash, cancella le ricerche recenti.
   - **Perché va bene.** È una scelta a favore della privacy e accettabile.
   - **Cosa fare.** Annotarla nel rapporto o nel registro.
6. **O-6 · Euristica della prima domanda.** `hasPrivateDefaultTitle` prende il primo messaggio `USER` nell'ordine di `listByConversation`. Con una prima domanda modificata (più radici) guarda la più vecchia. È un caso limite, da annotare.

## 5. Cosa non ho potuto verificare

- **Gradle NV.** Non ho verificato compilazione, esito delle 10 prove nuove né suite `--rerun` sui tre moduli: va fatto sulla VM.
- **Dispositivo NV.** Restano da guardare:
  - TalkBack col cassetto e un menu o avviso aperto (O-2);
  - lo scorrimento del cassetto dopo un giro fuori dalla Home (O-3);
  - la prima ricostruzione dopo l'aggiornamento su un archivio grande.
