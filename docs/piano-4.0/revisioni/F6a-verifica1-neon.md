# Verbale di Verifica Indipendente — PampAI `F12.pampai.6a` (Giro 1)

- **Critico:** Critico Indipendente 2 (Gemini 4 Neon xhigh)
- **Worktree:** `D:\t3-worktrees\pampai\f12-6a`
- **Commit verificato:** `cabc3c92bb0e412022f600b5ffe78984d3224516` (diff `87d6954..cabc3c9`, 48 file, +3419/−485)
- **Modalità di verifica:** sola lettura su codice, risorse, test, specifiche e sorgenti dell'engine (**Gradle NV · dispositivo NV**)
- **Verdetto:** **NON SI UNISCE** (4 rilievi **BLOCCANTI**, 7 rilievi **NON BLOCCANTI**)

---

## 1. Controlli meccanici e immutabilità

| Controllo | Esito | Evidenza |
|---|---|---|
| `git rev-parse HEAD` | **OK** | `cabc3c92bb0e412022f600b5ffe78984d3224516` |
| `git status --short` (prima del verbale) | **OK** | Worktree pulito |
| `git diff --check 87d6954..cabc3c9` | **OK** | Nessun errore di spazi/EOF |
| `engine/` HEAD e stato | **OK** | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`, pulito (`git -C engine status --short` vuoto) |
| File immutabili (`engine.properties`, `settings.gradle`, `docs/piano-4.0/piano.md`, `core-assistant/schemas/7.json..14.json`) | **OK** | `git diff 87d6954..cabc3c9` vuoto su tutti i percorsi |
| Permessi in `AndroidManifest.xml` (app + `engine-search` + `engine-ai-ui`) | **OK** | Zero nuovi permessi; unica modifica in `app/src/main/AndroidManifest.xml` è `android:icon="@drawable/fluid_aria_mark_mono"` su `PampaiTileService` |
| ZERO Compose / `engine-ui` / `engine-search` / `engine-ai-ui` in `:core-assistant` | **OK** | `core-assistant/build.gradle` invariato; scansione ricorsiva di `core-assistant/src/main/**/*.kt`: 0 import vietati |
| Dipendenze Gradle aggiunte | **OK** | `app/build.gradle`: `:engine-ai-ui`; `feature-assistant/build.gradle`: `:engine-search` (+ Room solo `testImplementation`) |
| Nomi dei nuovi `@Test` < 50 caratteri | **OK** | Tutti e 32 i nuovi `@Test` sono < 50 caratteri (massimo: `rootComposesDrawerBetweenNavAndModals`, 37) |
| Regole token/forme/moto del design system sul diff | **OK** | Zero occorrenze nuove di `RoundedCornerShape`, `Color(0x…)`, `.sp`, `spring(`, `tween(`, `keyframes` |

---

## 2. Rilievi BLOCCANTI

### B1 — Regressione di accessibilità TalkBack: `AriaDrawer` alla radice privo di `Modifier.fluidGlassModalObscured()`
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt:202, 292-309`; modali aperti dal cassetto in `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/history/AriaDrawer.kt:141-179, 388`.
- **Analisi e impatto reale:**
  Prima di F6a (`87d6954`), `ModalNavigationDrawer` viveva dentro `Home`, quindi era avvolto dal `Box(Modifier.fillMaxSize().fluidGlassModalObscured())` alla radice (il commento rimosso in `AriaDrawer.kt` lo ricordava esplicitamente: *"Niente `fluidGlassModalObscured` qui: lo mette la radice attorno al NavHost, e copre anche il cassetto"*).
  Nel commit `cabc3c9`, `AriaDrawer` è stato promosso alla radice in un fratello `Box(Modifier.fillMaxSize().glassBackdropSource(drawerBackdrop))` (`PampaiRoot.kt:292-309`) **senza** `.fluidGlassModalObscured()`, rimasto soltanto sul contenitore di `FluidNavHost` (riga 202).
  Quando l'utente apre dal cassetto un menu contestuale di riga (`FluidContextMenu`, su pressione lunga o tasto `…`), il dialogo «Rinomina» (`FluidPromptAlert`) o gli alert distruttivi «Eliminare la conversazione?» / «Eliminare tutto?» (`FluidAlert`), `FluidGlassModalHost` (`PampaiRoot.kt:312`) imposta `modalHost.blocksPage = true`: `FluidNavHost` viene nascosto a TalkBack, ma **l'intero albero di `AriaDrawer` (campo di ricerca, tutte le righe conversazione, pulsanti `…`, voci di navigazione ed «Elimina tutte») resta navigabile e focalizzabile con TalkBack sotto al modale**. È una regressione diretta di accessibilità rispetto a `87d6954`.
- **Correzione attesa:**
  Applicare `.fluidGlassModalObscured()` anche al `Box` che ospita `AriaDrawer` (`PampaiRoot.kt:292`), oppure racchiudere sia `ProvideFluidChrome` sia il `Box` del cassetto in un unico contenitore con `.fluidGlassModalObscured()` (mantenendo `.fluidDrawerObscured(drawerState)` solo sul contenitore di `FluidNavHost`). Aggiungere un test UI che verifichi l'oscuramento semantico del cassetto quando un modale di `FluidGlassModalHost` è aperto.

### B2 — Starvation di risultati (e falsi duplicati) in `conversationsQuery` quando una conversazione con match nel titolo ha molti messaggi
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/search/PampaiSearchIndex.kt:366-418`; `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/search/FluidPampaiSearch.kt:45, 92-100, 126`; chiamante strumento `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/aria/AriaTools.kt:221`.
- **Analisi e impatto reale:**
  1. **Starvation / perdita di conversazioni pertinenti:** `chatDoc` (`PampaiSearchIndex.kt:366-380`) ripete `title = conversation.title` (`weight = 3f` contro `body weight = 1f`, `FluidPampaiSearch.kt:45`) su **ogni singolo messaggio** della conversazione. Nel ranking BM25F (`engine/engine-search/.../SearchRanking.kt:211-222`), tutti i messaggi di una chat il cui titolo contiene il termine cercato ottengono punteggio nettamente più alto (~1,57×) rispetto a match nel solo corpo di altre chat.
     `conversationsQuery` esegue **una sola** ricerca senza paginazione `offset` con `limit = (limit * Overfetch).coerceIn(limit, MaxRequest)` (`PampaiSearchIndex.kt:389`) e poi collassa in memoria i match solo-titolo tramite `if (!match.bodyMatched && !titleOnly.add(conversationId)) continue` (riga 407).
     Per `ConversazioniCercaTool` (`AriaTools.kt:221`), il `limit` di default è **8** → richiesta al backend di soli `8 * 4 = 32` documenti. Basta che **una singola conversazione** col titolo corrispondente abbia ≥ 32 messaggi (16 scambi — una conversazione del tutto normale) perché tutti e 32 i risultati del backend siano messaggi di quell'unica conversazione: il ciclo li collassa in **1 solo `SearchHit`** e **perde completamente tutte le altre conversazioni pertinenti** (sia quelle con match nel corpo sia altre chat con titolo corrispondente). Lo stesso fenomeno colpisce il cassetto (`SearchLimit = 40` → 160 messaggi) su chat lunghe.
  2. **Falso duplicato title+body (riga 407):** se nella stessa conversazione il messaggio A matcha sia il titolo sia il corpo (`match.bodyMatched == true`), `titleOnly.add(conversationId)` **non viene chiamato**; appena il ciclo incontra un messaggio B della stessa conversazione che matcha solo il titolo (`match.bodyMatched == false`), `titleOnly.add(conversationId)` torna `true` e **anche il messaggio B (con corpo irrilevante) viene emesso come ulteriore risultato** della stessa chat.
- **Correzione attesa:**
  - Aggiungere `offset: Int = 0` a `PampaiSearchRequest` (già supportato da `FluidSearchQuery.offset` in `engine-search`, da propagare in `FluidSearchBackend.search` e `InMemorySearchBackend.search`) e scorrere a pagine in `conversationsQuery` finché `out.size < limit` (con un tetto esplicito di scansioni) — oppure adottare una strategia che eviti di saturare i primi N posti coi duplicati solo-titolo preservando comunque il match cross-campo (`titolo + corpo` nella stessa query).
  - Registrare la conversazione in `titleOnly` (o in un `seenConversations`) anche quando `match.bodyMatched` è `true`, così che dopo un match vero nel corpo della conversazione non venga mai emesso un secondo messaggio irrilevante solo perché ne ripete il titolo.
  - Aggiungere test in `PampaiSearchIndexTest` e `FluidSearchEngineTest`: (a) conversazione con ≥ 40 messaggi + titolo corrispondente e seconda conversazione con match nel corpo, cercando con `limit = 8` → entrambe presenti; (b) conversazione con titolo + 1 messaggio che contiene la parola + altri messaggi irrilevanti → 1 solo hit (quello col corpo pertinente).

### B3 — Turni locali «Continua in PampAI» su fili importati (`ASSIST_SOURCE_IMPORT`) tagliati fuori dall'indice oltre 64 turni importati o oltre 32 KB di fotografia
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/search/PampaiSearchIndex.kt:461-486`; `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/AssistChats.kt:247-251`.
- **Analisi e impatto reale:**
  Per i fili importati (`chat.sourceKind == ASSIST_SOURCE_IMPORT`), `assistChatDoc` intende indicizzare la fotografia iniziale (`excerptByChatId`, 32.768 caratteri) **più** i turni scritti successivamente dall'utente in PampAI («Continua in PampAI», commento riga 466):
  ```kotlin
  chats.turnExcerpts(chat.chatId, TurnChars, MaxTurns).filter { it.origin != OriginApp }
  ```
  Tuttavia:
  1. `AssistChatDao.turnExcerpts` (`AssistChats.kt:247-251`) esegue `ORDER BY seq ASC, id ASC LIMIT :limit` (`MaxTurns = 64`) **senza filtrare `origin != 'app'` in SQL**. Su qualsiasi filo importato con ≥ 64 turni (es. lo stesso filo da 110 coppie di `PampaiSearchIndexTest.chatsAndHugeImportIndexedSafely`), i primi 64 turni in ordine crescente hanno tutti `origin = "app"`: il `.filter` in Kotlin restituisce lista vuota e **nessun turno locale scritto dall'utente in PampAI entra mai nell'indice**.
  2. Anche con meno di 64 turni importati, `body` appende prima tutto il testo estratto da `excerpt` (fino a ~32 KB) e **in coda** i turni locali, poi tronca tutto con `body.toString().trim().take(BodyChars)` (`32_000` caratteri, riga 485): non appena la fotografia riempie i primi 32.000 caratteri, i turni scritti dopo in PampAI vengono comunque tagliati via.
- **Correzione attesa:**
  1. Aggiungere su `AssistChatDao` una query filtrata in SQL (`WHERE chatId = :chatId AND origin != :excludedOrigin ORDER BY seq DESC, id DESC LIMIT :limit`, sempre con `substr(..., 1, :chars)` per la guardia `CursorWindow`) per leggere i turni locali PampAI indipendentemente da quanti turni `app` precedono.
  2. Ripartire il budget `BodyChars` tra fotografia importata e turni locali (es. riservando una quota garantita ai turni locali o anteponendoli entro una loro quota) prima di comporre `PampaiSearchFields.Body`.
  3. Aggiungere un test con filo importato > 64 turni (> 32 KB) seguito da un turno locale `origin = "pampai"` che verifichi che la ricerca trovi la parola scritta nella continuazione locale.

### B4 — Leak privacy nelle ricerche recenti di `FluidSearchIndex` (`meta['recents']`): sopravvivono a «Svuota tutto», «Togli la cronologia», «Dimentica l'app» e «Ricomincia»
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsRoute.kt:147`; `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsViewModel.kt:173-195`; `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistRevocationCoordinator.kt:86-130`; `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/search/PampaiSearchIndex.kt:242-248, 286`; `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/search/FluidPampaiSearch.kt:74`.
  (Riferimento sorgenti engine: `engine/engine-search/.../FluidSearchIndex.kt:244-255, 686-714` e `FluidSearchUi.kt:403`.)
- **Analisi e impatto reale:**
  In «Dalle app», `FromAppsRoute.kt:147` passa `search.spec(prompt = "Cerca nelle app")` a `FluidScreen`. Quando la persona invia una ricerca, `FluidSearchUi.kt:403` chiama `saveRecent()`, che salva la query utente in `pampai-from-apps.db` (`meta` con `key = 'recents'`) e la mostra come suggerimento a campo vuoto.
  In `engine-search`, `FluidSearchIndex.deleteAll()` (`FluidSearchIndex.kt:244-255`) svuota `docs`, `fts`, `forms`, `vectors`, `attrs` e `cursor:%`, **ma conserva `meta['recents']`** (che si cancella solo con `FluidSearchIndex.clearRecents()`).
  In PampAI **nessun punto** invoca mai `clearRecents()`: né `FluidSearchBackend.deleteAll()`, né `PampaiSearchIndex.rebuild()`, né `Op.ClearAssist`, né `Op.RemoveAssistApp`, né `FromAppsViewModel.clearAll()` / `deleteApp()`, né `AssistRevocationCoordinator.forgetApp()`.
  Conseguenza: dopo aver eseguito **«Svuota tutto»** in «Dalle app», **«Togli la cronologia»**, **«Dimentica l'app»** (revoca completa di F12.pampai.4a2/4b) oppure **«Ricomincia con un archivio nuovo»** (`FreshStart`), toccando la barra di ricerca in «Dalle app» **ricompaiono in chiaro le ricerche recenti precedenti** (incluse parole chiave sensibili o riferimenti all'app appena dimenticata).
- **Correzione attesa:**
  Esporre `suspend fun clearRecents() {}` su `PampaiSearchBackend` (in `FluidSearchBackend` delega a `index.clearRecents()`) e invocarlo dentro `PampaiSearchIndex.rebuild()` (copre «Ricomincia» e ricostruzioni), `Op.ClearAssist`, `Op.RemoveAssistApp` (in modo che «Dimentica l'app» e «Togli la cronologia» non lascino tracce nelle recenti) e `Op.ClearConversations` — senza dover modificare `engine/`. Aggiungere un test in `FluidSearchEngineTest` che verifichi `index.recents().isEmpty()` dopo `clearAssist()`, `removeAssistApp()` e `rebuild()`.

---

## 3. Rilievi NON BLOCCANTI

### NB1 — Worker a singolo `Channel` vulnerabile a `CancellationException` spuria (`PampaiSearchIndex.kt:193-203, 271-272`)
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/search/PampaiSearchIndex.kt:197-198, 271-272`.
- **Dettaglio:** Il loop del lavoratore rilancia incondizionatamente ogni `CancellationException` senza verificare `if (!currentCoroutineContext().isActive) throw e` (pattern invece adottato correttamente in `AssistHistoryStore.kt:99` e `DataStartup.kt:308`). Se un'operazione interna lancia una `CancellationException` non dovuta alla chiusura dello `scope` (es. timeout o DB/backend chiuso), il worker termina silenziosamente lasciando `started == true`: tutte le future chiamate a `inQueue()` (`searchConversations`, `searchFromApps`, `flush`, `syncAll`) restano sospese indefinitamente su `done.await()` (riga 222).
- **Suggerimento:** Controllare `if (!currentCoroutineContext().isActive) throw e` in entrambi i `catch (e: CancellationException)` (righe 197 e 271) e loggare comunque il fallimento se `scope` è ancora attivo.

### NB2 — `Marker` statico slegato dal nome dell'archivio attivo e mutazioni a conteggio invariato (`PampaiSearchIndex.kt:262-283, 532`)
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/search/PampaiSearchIndex.kt:268-283, 532` (confronto con `FreshStart.kt:40, 51`).
- **Dettaglio:** `Marker = "pampai-room-sync-1"` non include l'identità dell'archivio in uso (`readArchiveState().inUse`). In caso di «Ricomincia con un archivio nuovo» seguito da riavvio prima che `syncAll()` completi (o a parità casuale di conteggi), l'indice non rileva il cambio di archivio. Inoltre, in caso di kill del processo tra commit Room e aggiornamento FTS4 su mutazioni che non variano `expectedCount` (`rename`, `addRun`/`addFailedRun` con outcome privato, `AssistChatStore.appendTurn`/`recordQuestion` — giacché `expectedCount(FromApps)` conta `assist_chats` e non `assist_chat_turns`), `sync()` al riavvio ritiene l'indice allineato (il report §4.2 documenta parzialmente l'euristica sui documenti, ma non il cambio archivio né `assist_chat_turns`).
- **Suggerimento:** Includere nel marker il nome dell'archivio in uso (o un'impronta leggera `archivio + conteggio turni/messaggi + max updatedAtMillis`) per rendere deterministico il riallineamento dopo `FreshStart` e dopo crash su rename/privacy/appendTurn.

### NB3 — `FluidAriaWarmUp()` saltato quando `DataStartup` è già `Ready` al primo frame (`MainActivity.kt:144-161`)
- **Dove:** `app/src/main/kotlin/dev/pampa/pampai/MainActivity.kt:144-161`; `app/src/test/kotlin/dev/pampa/pampai/AriaIdentityResourcesTest.kt:78-86`.
- **Dettaglio:** `FluidAriaWarmUp()` è invocato solo nel ramo `else` (`screen != StartupScreen.Ready`, riga 160). Quando `DataStartup` termina su IO prima del primo fotogramma di `MainActivity` (avvio caldo, processo già vivo, o nel fotogramma in cui `pampai == null`), `FluidAriaWarmUp()` non viene mai composto prima dell'ingresso in `PampaiRoot`, perdendo la precompilazione dello shader AGSL della Perla.
- **Suggerimento:** Invocare `FluidAriaWarmUp()` direttamente dentro `PampaiTheme` prima dell'`if (screen == StartupScreen.Ready)` (è idempotente, non occupa layout e non tocca Room), aggiornando l'asserzione di `AriaIdentityResourcesTest.startupPageWarmsUpThePerla`.

### NB4 — Doppio call-site di `DrawerWorkspace` / `FluidDrawer` in `AriaDrawer.kt` (`AriaDrawer.kt:103-106, 124-139`)
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/history/AriaDrawer.kt:103-106, 124-139`.
- **Dettaglio:** Quando `viewModel == null` (`!enabled && !onScreen`, es. navigando da `Home` a `Impostazioni` o `Dalle app`), `AriaDrawer` compone `DrawerWorkspace` alla riga 104 ed esce con `return`; al rientro su `Home` compone un *secondo* call-site alla riga 124. Questo causa la distruzione e ricreazione del sottoalbero `FluidDrawer`/`FluidSidebar` (e del suo `LazyListState`, azzerando lo scroll) a ogni navigazione fuori dalla Home.
- **Suggerimento:** Unificare in un solo call-site `DrawerWorkspace`, passando parametri vuoti/no-op quando `viewModel == null`.

### NB5 — `FromAppsRoute` ignora `search.failure` e mostra «Nessun risultato» in caso di errore dell'indice (`FromAppsRoute.kt:150, 289-294`)
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsRoute.kt:147-151, 289-294` (confronto con `engine/engine-search/.../FluidSearchUi.kt:343-354`).
- **Dettaglio:** Se `FluidSearchIndex.search()` lancia un'eccezione, `FluidSearchState` imposta `failure = e`, `searching = false` e `results = FluidSearchResults(query = input.query, hits = emptyList(), total = 0)` proprio per distinguere l'errore dall'assenza di risultati (regola R3 in `FluidSearchUi.kt`). `FromAppsRoute.kt:150` non controlla `search.failure`, quindi la pagina mostra `"Nessun risultato per «…»"` invece di un messaggio di errore coerente (es. `"Impossibile cercare adesso"`).

### NB6 — Dettagli minori di conformità, privacy e overhead
- **Grip `FluidPress` in lista scorrevole (`AriaDrawer.kt:409`):** il pulsante `…` ripetuto in ogni riga della `LazyColumn` usa `.fluidPressable(onClick = { buttonMenu.open() }, role = Role.Button, haptic = null)` col default `grip = FluidPressGrip.HoldsFinger` invece di `FluidPressGrip.YieldsToScroll` (`regole.md:100-101`).
- **Titolo derivato da prima domanda privata (`PampaiSearchIndex.kt:370, 401-405`):** se una conversazione inizia con un turno privato (l'auto-titolo salta i turni privati, quindi il titolo resta la prima domanda troncata) e prosegue con un turno pubblico, `chatDoc` copia `conversation.title` anche sul turno pubblico: `conversazioni_cerca(..., includePrivate = false)` può così matchare parole della prima domanda privata presenti nel titolo e restituire `conversationTitle`.
- **Chat in staging (`ready == false`) nell'indice `FromApps` (`PampaiSearchIndex.kt:303-305, 444-451, 510-514`):** `assistChats().chatIds()` e `reindexAssistChat()` indicizzano anche righe con `ready == false`. In UI `FromAppsRoute` le filtra comunque via `groups` di Room, ma `searchFromApps()` le restituisce e i loro token entrano nei completamenti `forms` di `FluidSearchIndex`.
- **Refresh ricerca attiva nel cassetto (`HistoryViewModel.kt:65`):** `queryFlow.map { it.trim() }.debounce(SearchDebounceMillis).distinctUntilChanged()` non osserva mutazioni dell'indice (es. `FluidSearchIndex.generation`): rinominare o eliminare una conversazione mentre è attiva una ricerca nel cassetto non aggiorna la lista risultati finché non si modifica la query (comportamento preesistente, ora migliorabile).
- **Overhead di `FluidSearchBackend.ids()` (`FluidPampaiSearch.kt:79-90`):** utilizza `index.search(text = "")` (modalità `browse`), che decodifica `stored` e calcola snippet fino a 500 record per pagina solo per raccogliere gli `id`. Accettabile per limiti paginati, ma più pesante del necessario su conversazioni/app molto grandi.

### NB7 — Qualità dei test: punti specifici da rafforzare
- **Test incompleto rispetto al nome:** `FromAppsSearchUiTest.searchSaysPendingAndNoResults` (`feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsSearchUiTest.kt:111-114`) dichiara *PendingAndNoResults*, ma verifica **solo** `searchHits = emptyList()` («Nessun risultato») e non testa mai `searchHits = null` («Cerco…»).
- **Test basati su `indexOf` del sorgente `.kt`:** `AriaDrawerTabletTest.rootComposesDrawerBetweenNavAndModals` (L136-146), `AriaIdentityResourcesTest.startupPageWarmsUpThePerla` (L78-86) e `AriaPearlTest.atMostOneAnimatedPearlPerPage` (L73-91) ispezionano il codice sorgente come stringa; sono fragili a commenti/refactoring e, in particolare, `rootComposesDrawerBetweenNavAndModals` non ha intercettato l'omissione di `.fluidGlassModalObscured()` sul `Box` del cassetto (B1).
- **Copertura mancante:** aggiungere regression test dedicati per B1, B2, B3 e B4.

---

## 4. Verifiche superate positivamente (sintesi per area)

- **Avvio pigro e wiring `DataStartup` (PA-22):** `PampaiApplication` inietta `search` dietro `dagger.Lazy` e avvia `syncAll()` su `Dispatchers.IO` solo dopo `dataStartup.state.first { it.usable }`; `PampaiSearchIndex.enqueue()` prima di `started == true` non tocca Room né gli indici (segna `dirty = true` con doppio controllo Dekker); tutti i consumatori DI (`ConversationsRepository`, `AssistHistoryStore`, `AssistChatStore`, `FromAppsViewModel`) passano da `dagger.Lazy`. `DataStartupWiringTest` è esteso correttamente.
- **Concorrenza e assenza di deadlock:** `FluidSearchIndex` serializza tutte le operazioni dietro executor single-thread + `Mutex`, quindi la condivisione di `pampai-from-apps.db` tra il worker di `PampaiSearchIndex` e `rememberFluidSearchState` in Compose è thread-safe. `enqueue` non blocca mai il chiamante dentro transazioni Room, e `PampaiSearchIndex` legge solo i DAO Room (nessun ciclo con `AssistChatStore` o `AssistHistoryStore`). Le operazioni di lettura Room in coda passano correttamente da `database().withTransaction { }` dopo il commit WAL, e `inQueue` attende `afterCommit` prima di eseguire le query.
- **Rimozione `LIKE` e sicurezza/privacy di base:** `MessageDao.search` con `LIKE` è stato rimosso del tutto; chat `temporary` mai indicizzate e sempre ricontrollate su Room; turni privati (`private`, `research`, `privacy_invalidated`, inclusa la coppia domanda+risposta e `TurnPrivacyInvalidated`) filtrati in SQLite prima del limite e ricontrollati su Room; `untrustedContract` (Promessa 6) intatto (solo testo piano, nessun link o anteprima attiva); guardia `CursorWindow` > 2 MiB rispettata sia su `assist_imported_threads` (`substr(turnsJson, 1, :chars)`, validato anche dal controllo bytecode/KSP di `AssistChatImportEndToEndTest`) sia su `assist_chat_turns` (`substr(..., 1, :chars)`), con parser tollerante `importTexts` sicuro su escape/troncamenti `\uXXXX`.
- **Hooks di mutazione Room → FTS4:** verificati tutti i punti di scrittura/cancellazione (`startTurn`, `complete`, `discardVersion`, `rename`, `addRun`/`addFailedRun`, `delete`, `deleteTemporary`, `deleteAll`, `AssistHistoryStore.record/delete/deleteApp/clear`, `AssistChatStore.put/appendTurn/recordQuestion/removeChat`, `PampaiAssistChatImporter.indexImported`).
- **`FluidDrawer` (PA-11) e backdrop:** ordine di composizione corretto (`FluidNavHost` → `AriaDrawer` → `FluidGlassModalHost`/`FluidNotificationHost`), `Modifier.fluidDrawerObscured(drawerState)` presente su `FluidNavHost`, nessun auto-campionamento (`AriaDrawer` rifrange `chatBackdrops.chrome`, mai `drawerBackdrop` o `homeBackdrop`; `FluidGlassModalHost` rifrange `rootBackdrop = combined(chatBackdrops.chrome, drawerBackdrop)` su Home). `HomeDrawerActions` registrato/deregistrato in modo sicuro con confronto per identità (`===`), e il cassetto si chiude quando si naviga fuori da Home.
- **Perla PA-07, risorse adaptive e R8:** `AriaGreetingMark` (`Large`, animata, `announce = false` per titolo «Aria» adiacente) e `AriaStatusMark` (`Small`, animata solo mentre `live?.isBusy == true`, `announce = false`, stato da `AssistantState.ariaState()`), confermato che `FluidLiveBubble` non disegna una seconda Perla (al più una Perla animata per pagina). Icone adaptive `main` e `diProva` (`ic_launcher_monochrome_prova.xml` + `ic_launcher_prova_badge.xml` nel cerchio di sicurezza 33 dp, distanziato ~3–6 dp da entrambe le gocce di `fluid_aria_launcher_monochrome`), `ic_tile_aria` e `ic_stat_aria` coerenti e referenziate staticamente in XML (compatibili con R8 `shrinkResources`).

---

## 5. Verdetto finale

**NON SI UNISCE.**

L'architettura complessiva di `F12.pampai.6a` è pulita, ben separata (`:core-assistant` privo di Compose, wiring pigro PA-22 rispettato, guardia `CursorWindow` integra, risorse PA-07 e backdrop ben progettati), ma prima dell'unione vanno chiusi i **4 rilievi BLOCCANTI** verificati nei sorgenti:
1. **B1** — Ripristinare `.fluidGlassModalObscured()` sul contenitore di `AriaDrawer` alla radice (`PampaiRoot.kt:292`) per evitare la regressione TalkBack sotto menu/dialoghi.
2. **B2** — Risolvere la starvation di risultati (e il falso duplicato title+body) in `conversationsQuery` (`PampaiSearchIndex.kt:382-418`).
3. **B3** — Filtrare in SQL i turni locali (`origin != 'app'`) e proteggere il loro budget in `assistChatDoc` (`PampaiSearchIndex.kt:461-486`, `AssistChats.kt:247-251`) sui fili importati lunghi.
4. **B4** — Azzerare le ricerche recenti (`FluidSearchIndex.clearRecents()`) su «Svuota tutto», «Togli la cronologia», «Dimentica l'app» e `rebuild()` / «Ricomincia».
