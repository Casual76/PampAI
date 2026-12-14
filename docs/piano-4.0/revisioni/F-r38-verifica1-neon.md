# Verifica indipendente 1 (Neon) · Adozione Fluid Engine 4.0 · R38 RC (`2f13ea06`) in PampAI

> **Data:** 14/12/2026  
> **Worktree:** `D:\t3-worktrees\pampai\f12-r38` (ramo `f12/r38-adozione`)  
> **Delta esaminato:** `c3098ae0..d1f1e20a` (`HEAD` = `d1f1e20a4095a5e7142bf410a4428f05314d3ea7`)  
> **Sottomodulo `engine/`:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (tree `504fbdb61e2add3c141e98788df1ff5f4fe095f9`)  
> **Riferimenti:** `docs/piano-4.0/F-r38-brief.md`, `docs/piano-4.0/piano.md`, sorgenti reali R38 in `engine/`  
> **Modalità:** sola lettura su codice e test · **Gradle NV · dispositivo NV**

---

## Verdetto: **DA CORREGGERE**

- **BLOCCANTI:** **0**
- **DA CORREGGERE:** **1** (`R-1`: `FreeOnlyGuard.handleAdmissionDenied` in `FreeOnly.kt:240-253` — falso positivo su `selection_changed` da revoca chiave / politica dati / routing con fallback dormienti in DataStore, e falso negativo con `openRouterFallbacks` svuotati dopo `build()`)
- **NOTE:** **8** (`N-1`…`N-8`, miglioramenti non bloccanti o limiti intrinseci documentati)

Nel complesso l'adozione della R38 RC è molto pulita, ben strutturata in 4 commit coerenti (`e2824d22`, `2ce1a9ea`, `d9eb1186`, `d1f1e20a`), rispetta integralmente tutti i vincoli meccanici, PA-03, PA-06 (zero POST a pagamento possibili), PA-08, DC-3, DC-4, Promessa 6 (M-15) e la lista dei ripieghi protetti. Resta però **un difetto logico concreto** in `FreeOnlyGuard.handleAdmissionDenied` (Lotto 1 / P-37) che conviene chiudere prima di passare al collaudo P-73 con chiave reale e sul dispositivo, perché scavalca la barriera `CancellationException` di `ProviderAdmissionDenied("selection_changed")` in caso di revoca chiave o cambio di `openRouterDataPolicy` quando in DataStore è rimasto un fallback a pagamento.

---

## 1. Controlli meccanici

| Controllo | Esito | Evidenza |
|---|---|---|
| `HEAD` esatto e working tree pulito | **OK** | Ramo `f12/r38-adozione`, `HEAD` = `d1f1e20a4095a5e7142bf410a4428f05314d3ea7`, `git status --short` vuoto prima del verbale. |
| `git diff --check c3098ae0..d1f1e20a` | **OK** | Exit code `0`, output vuoto (zero spazi finali / conflitti). |
| Sottomodulo `engine/` fermo e pulito | **OK** | `HEAD` = `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`, `HEAD^{tree}` = `504fbdb61e2add3c141e98788df1ff5f4fe095f9`, `git -C engine status --short` vuoto. |
| `engine-doctor.ps1` | **OK** | `powershell -ExecutionPolicy Bypass -File engine\tools\engine-doctor.ps1 -AppRoot D:\t3-worktrees\pampai\f12-r38` → **`Tutto a posto.`** |
| File intoccabili invariati rispetto a `c3098ae0` | **OK** | `git diff c3098ae0..d1f1e20a -- core-assistant/schemas engine.properties settings.gradle docs/piano-4.0/piano.md docs/piano-4.0/STATO.md app/src/main/AndroidManifest.xml` vuoto (Room resta **v15**). |
| Ripieghi protetti non rimossi | **OK** | D-A del «+» (`glassInk` / `Icon` fuori dal vetro) intatto in `ChatComposer.kt:399-416`; `suggestionCapsule` (P-84) intatta in `ChatMessages.kt:167,267`; P-69 (`RegisterFluidScreenBottomEdge`) e P-70 (`beforeTrailing`, commento `AssistantComposer.kt:173`) non toccati (restano per `.6c`). |
| `AskInput(strictToolExecution = true)` (PA-03) | **OK** | Presente e intatto in tutti e 3 i siti: `AssistExecutor.kt:357,391`, `AssistantEngine.kt:876,906`, `AssistantEngine.kt:1695,1711`. |
| Nessun pollice (DC-4) né «Pensa di più» (DC-3) | **OK** | Ricerca ricorsiva su `core-assistant/src/main`, `feature-assistant/src/main`, `app/src/main`: 0 occorrenze nel codice (solo KDoc esplicativo in `AnswerRewrite.kt:6`). |
| Nomi di tutti i nuovi `@Test` `< 50` caratteri | **OK** | Tutti i 12 nuovi `@Test` (e i test rinominati) in `c3098ae0..d1f1e20a` sono ≤ 42 caratteri (massimo: `keysAndServicesShowBrandsWithoutExtraStops` = 42, `freeOnlyKeepsFreeSttAndDisablesIneligible` = 41). Nota: `ComposerPopoverTest.kt:261 keyboardRaisedDraftStaysVisibleUnderShortenedPanel` (50 car.) era già presente prima di `c3098ae0`. |
| Rimozione completa simboli dei ripieghi eliminati | **OK** | Zero riferimenti residui in `src/main` a `SelectTextSheet`, `SELECT_TEXT_LABEL`, `onSelectText`, `selectingId`, `ChatOriginRow`, `CHAT_ORIGIN_ROW`, `DrawerHeaderRowBleed`, `bleedHorizontally`, `protectInlineCode`, `repairAnswer`, `chipParserClean`, `FromAppsSearchClosing`. |

---

## 2. Rilievi classificati

### BLOCCANTI

Nessuno.

---

### DA CORREGGERE

#### `R-1` · `FreeOnlyGuard.handleAdmissionDenied` usa `current.openRouterFallbacks` (store vivo) invece dello stato con cui `inner` è stato costruito

- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/FreeOnly.kt:240-253` (e chiamanti di `freeOnly.wrap`: `AssistantEngine.kt:1392-1413`, `AssistExecutor.kt:1514-1523`, `ModelSelection.kt:134-139`, `MemoryExtractorFactory.kt:70-71`, `ResearchModel.kt:38`).
- **Codice attuale (`FreeOnly.kt:240-253`):**
  ```kotlin
  private suspend fun handleAdmissionDenied(e: ProviderAdmissionDenied, request: ChatRequest): Nothing {
    if (e.reason != "selection_changed") throw e
    val cat = effectiveCatalogue()
    val current = settings()
    val reason = FreeOnly.blocksAttempt(
      current,
      inner.id,
      request.model,
      current.openRouterFallbacks,
      request.webSearch,
      cat,
    ) ?: throw e
    throw FreeOnly.refusal(reason, clock())
  }
  ```
- **Verifica delle garanzie che reggono:**
  - **PA-06 (0 POST a pagamento): SALVA.** `handleAdmissionDenied` viene invocata solo nel `catch (e: ProviderAdmissionDenied)` dopo che `ProviderFactory.DispatchCheck` ha già bloccato la richiesta prima della rete, e ritorna `Nothing` (rilancia sempre un'eccezione). Su `complete`, `stream` e `transcribe` non è possibile alcun bypass di PA-06.
  - **`RuntimeBudgetCoordinator` (`C3 :410`): SALVO.** `if (e.reason != "selection_changed") throw e` preserva intatti tutti i dinieghi di `RuntimeBudgetCoordinator` (`FREE_ONLY`, `MODEL_NOT_ALLOWED`, `COOLDOWN`, ecc.).
- **Perché è da correggere (due bug simmetrici dovuti al leggere `current.openRouterFallbacks` dal DataStore invece delle riserve effettive montate sul client):**
  1. **Falso positivo (scavalca la barriera `CancellationException` di R38 P-85 su revoca chiave / politica dati / routing):**
     - Supponiamo che l'utente abbia in DataStore `openRouterFallbacks = [PAID]` (rimasto salvato da prima; `AiFreeOnly.limit` non riscrive `openRouterFallbacks` nel DataStore quando `freeOnly = true`) e che **`freeOnly = true` fosse già acceso** al momento di `build()` (oppure si sia su uno qualunque dei 5 percorsi di produzione che passano esplicitamente `openRouterFallbacks = emptyList()` a `build()`: `AssistantEngine.kt:1400`, `AssistExecutor.kt:1514`, `ModelSelection.kt:134`, `MemoryExtractorFactory.kt:70`, `ResearchModel.kt:38`).
     - In tutti questi casi il client `inner` (`OpenRouterProvider`) **non monta alcuna riserva a pagamento** (`ProviderFactory.kt:152`).
     - Se a metà turno l'utente **revoca/ruota la chiave OpenRouter**, cambia **`openRouterDataPolicy`** (es. ZDR / no-training) o **`openRouterRouting`**, o il catalogo si aggiorna, `ProviderFactory.DispatchCheck` (`ProviderFactory.kt:182-199`) lancia `ProviderAdmissionDenied("selection_changed")`, che estende intenzionalmente `CancellationException` affinché `AiOrchestrator.kt:1834` fermi subito il turno senza failover silenzioso.
     - `handleAdmissionDenied` intercetta `ProviderAdmissionDenied("selection_changed")`, legge `current.openRouterFallbacks` dal DataStore (dove `[PAID]` è ancora dormiente), ottiene un motivo non nullo da `FreeOnly.blocksAttempt(...)` e **converte il diniego in `AiError.RateLimited(freeModelCap = true)`** (`FreeOnly.refusal`).
     - In `AiOrchestrator.kt:1838-1844`, `AiError.RateLimited` viene catturato come `Throwable` ordinario: con failover acceso provoca **failover silenzioso verso un altro servizio** (es. Groq/Gemini) subito dopo una revoca chiave o un irrigidimento della politica dati OpenRouter; con un solo servizio mostra un errore fuorviante di **«tetto giornaliero gratuito raggiunto»** (`LIMIT_DAY`).
  2. **Falso negativo (`openRouterFallbacks` svuotati dopo `build()`):**
     - Supponiamo che `ready` sia costruito con `freeOnly = false` e `openRouterFallbacks = [PAID]` (quindi `PAID` è effettivamente fissato in `OpenRouterProvider.fallbackModels`).
     - Prima del passo successivo, vengono accesi `freeOnly = true` **e** svuotati `openRouterFallbacks = emptyList()` nello store.
     - `DispatchCheck` ferma comunque il POST (`ProviderAdmissionDenied("selection_changed")`, quindi PA-06 non è violata), ma `handleAdmissionDenied` legge `current.openRouterFallbacks` (ora vuoto), ottiene `null` da `blocksAttempt` e rilancia `ProviderAdmissionDenied("selection_changed")` invece del `FreeOnly.refusal` atteso da C3 `:452`.
- **Correzione proposta (locale, senza toccare `engine/`):**
  - Aggiungere a `FreeOnlyGuard.wrap` un parametro opzionale con default per mantenere la compatibilità della firma a 1 argomento (usata da `FreeOnlyTest.kt:457`):
    ```kotlin
    fun wrap(ready: ReadyProvider, built: AiSettings? = null): ReadyProvider
    ```
  - Passare le `AiSettings` effettivamente usate in `build()` da tutti i siti di produzione (che le hanno già in mano nella riga precedente: `AssistantEngine.kt:1392-1413`, `AssistExecutor.kt:1514-1523`, `ModelSelection.kt:134-139`, `MemoryExtractorFactory.kt:70-71`, `ResearchModel.kt:38`).
  - In `handleAdmissionDenied(e, request)`:
    - se `e.reason != "selection_changed"` → `throw e`;
    - se `FreeOnly.blocks(current, inner.id, request, cat)` è non nullo (caso in cui `request.model` o `webSearch` è ora vietato nella finestra di gara) → `throw FreeOnly.refusal(it, clock())`;
    - se `built != null`: tradurre sui fallback **solo** se `!built.modelStyle.freeOnly && current.modelStyle.freeOnly`, valutando `FreeOnly.blocksAttempt(current, inner.id, request.model, built.openRouterFallbacks, request.webSearch, cat)` (usando `built.openRouterFallbacks`, non `current.openRouterFallbacks`); altrimenti `throw e`;
    - se `built == null` (compatibilità 1-arg test): mantenere il comportamento su `current.openRouterFallbacks` solo se `current.modelStyle.freeOnly` (oppure passare `built` dove noto).
  - Aggiungere due test in `FreeOnlyTest.kt` (nomi `< 50` caratteri) per coprire entrambi i casi:
    1. `freeOnly = true` + `openRouterFallbacks = [PAID]` in DataStore + cambio `openRouterDataPolicy` a runtime → resta `ProviderAdmissionDenied("selection_changed")` (non `freeModelCap`);
    2. `freeOnly` acceso `false -> true` + `openRouterFallbacks` svuotato dopo `build()` (con `built`) → `AiError.RateLimited(freeModelCap = true)` e 0 POST.

---

### NOTE (non bloccanti)

1. **`N-1` · P-43 + `d1f1e20a` (`ChatMessages.kt:428-462`) — Disattivazione `SelectionContainer` in `InputMode.Keyboard`:**
   - La guardia `val keyboardNav = LocalInputModeManager.current.inputMode == InputMode.Keyboard` con `selectable = !keyboardNav` risolve in modo pulito il conflitto di focus di Compose fra `SelectionContainer` interno a `FluidMarkdown` e `Modifier.clickable` esterno, permettendo a `Tab` + `Enter` di aprire la riga azioni (`UiCorrectionsTest.keyboardOpensAnswerActions`) senza toccare la selezione in modalità tocco né `Ctrl+C` (su Android `Ctrl+C` non fa uscire dal touch mode).
   - Limite intrinseco da tenere a mente sul Tab S9 con tastiera fisica: se l'utente ha del testo selezionato in touch mode e preme `Tab` o una freccia (passando a `InputMode.Keyboard`), `selectable` passa a `false`, smonta `SelectionContainer` e azzera la selezione attiva; inoltre la prima pressione lunga/trascinamento con mouse subito dopo un `Tab` rientra in `InputMode.Touch` al fotogramma di ricomposizione successivo. Accettabile per questo giro (alternativa pulita richiederebbe intervento in Compose / engine).
2. **`N-2` · P-37 (`DualSttEngine.kt:351`) — Attribuzione nei log di `usage.recordSpeech` su `ProviderAdmissionDenied`:**
   - `ordered.firstOrNull()?.let { usage.recordSpeech(it.provider.id, ..., e.reason) }` è coerente con il preesistente `catch (e: Throwable)` alla riga 358, ma se il primo servizio fallisce con `AiError` transitorio e il secondo lancia `ProviderAdmissionDenied`, l'evento di fallimento viene attribuito al primo servizio (poiché `ProviderAdmissionDenied` dell'engine non porta il `ProviderId`).
3. **`N-3` · P-82 (`ChatRoute.kt:480-483`, `NewChatFromHereTest.kt:352`) — Chat temporanea nuova senza titolo e ramo con titolo vuoto:**
   - In `NewChatFromHereTest.toolbarSubtitleTemporaryOnly`, il KDoc cita *«o da solo se nuova senza titolo»*, ma il test esercita solo il caso con titolo (`"Conversazione di prova"`). Nel caso senza titolo (`barTitle = "Temporanea"`, `barSubtitle = null`), `FluidScreen.kt:3568` instrada su `FluidTopBarTitle` (che a differenza di `FluidInlineBarTitle` a `:3741` non applica `semantics { heading() }`).
   - Se un ramo avesse mai `pageTitle.isBlank()`, `barTitle = ""` con `barSubtitle = "Continuata da …"` disegnerebbe in `FluidInlineBarTitle` una prima riga `Text("")` vuota sopra il sottotitolo (in pratica i rami ereditano o ricevono un titolo, quindi caso remoto).
4. **`N-4` · P-43 / Promessa 6 (`AssistFileChatRoute.kt:405`, `AssistFileChatUiTest.kt:65`) — Commento obsoleto e casi coperti:**
   - Il KDoc sopra `AssistFileChatTurn` (`AssistFileChatRoute.kt:405`) dice ancora *«in testo semplice»* mentre ora usa `FluidAssistantBubble` con Markdown completo e `links = false`.
   - `answerHasNoLinksAndIsSelectable` verifica link Markdown e URL nudi a risposta ferma; l'assenza di `LinkAnnotation` e risorse remote anche su `![alt](https://...)` e in streaming (`arriving = true`) è comunque garantita per costruzione da `FluidMarkdownParser.kt:714-736` e `FluidMarkdown.kt:438`.
5. **`N-5` · P-60 (`AriaMarkdown.kt:48`) — Micro-caso streaming con chip conosciuto dentro backtick non chiuso:**
   - R38 `FluidMarkdownParser.withoutChipMarkers` (`FluidMarkdownParser.kt:547-601`) rimuove solo i `DefaultChipTypes` fuori dagli span chiusi: quindi `[[1, 2]]` è sempre salvo anche con backtick aperto in coda; solo il caso limite di un marcatore *noto* dentro codice in linea non ancora chiuso (es. `` `[[apri:Meteo]] `` prima dell'apice di chiusura) scompare momentaneamente per un frame finché non arriva il `` ` `` finale, per poi riapparire intatto e venire preservato da `ChipParser`. Comportamento nativo R38 accettabile.
6. **`N-6` · P-68 (`ChatStepsTest.kt`) — Copertura esplicita di `ChatSteps.done` su frasi custom:**
   - `ChatSteps.done` gestisce correttamente le frasi custom di attesa/cambio servizio (es. `"Groq era al limite: passo a Gemini…"` passa inalterata da `AiStatusPhrases.finished` e perde `…` con `.removeSuffix("…")`), ma `ChatStepsTest` verifica solo passi di pensiero e strumenti da catalogo.
7. **`N-7` · P-77a e P-71 (`ChatTopVeilImeTest.kt`, `ComposerPopoverTest.kt:404`):**
   - `ChatTopVeilImeTest` testa il composer standard in orizzontale (`400dp`) e verticale (`860dp`); non testa esplicitamente con pillola «Modifico il messaggio» + allegati aperti (anche se la soglia fissa `220.dp` è deterministica e copre comunque lo scenario, vedi § 3.4).
   - `ComposerPopoverTest.plusPopoverUses32dpRadius` usa reflection sui campi/getter interni di `FluidGlassModalHostState` (`entries`, `getPopoverRadius`), scelta pragmatica perché l'engine non espone il raggio attivo come API pubblica, ma leggermente accoppiata agli interni dell'engine.
8. **`N-8` · P-72 (`AriaBrands.kt:98-133`) — Piccola duplicazione tra `BrandMark` e `BrandTileFill`:**
   - La mappatura di `ink` (`AriaBrand.Groq`) e `surface` (`AriaBrand.OpenRouter` vs bianco) è ripetuta identica in `BrandMark` (`:99-103`) e `BrandTileFill` (`:122-126`).

---

## 3. Verifica puntuale per lotto

### 3.1 Lotto 1 — P-55 e P-37 (`e2824d22`)

- **P-55 (`AriaDrawer.kt`, `AriaDrawerTabletTest.kt`):** **OK.**
  - Rimosse `DrawerHeaderRowBleed`, `Modifier.bleedHorizontally` e gli import inutilizzati (`Dp`, `offset`) da `AriaDrawer.kt`.
  - Confermato in `engine/engine-ui/.../FluidDrawer.kt:296-299` che la testa di `FluidDrawer` usa ora `FluidDrawerContentInset` (`8.dp`), allineata a lista e piede.
  - `AriaDrawerTabletTest.kt` (`newChatEdgeBandsAnswerTaps`, `newChatAlignsWithDrawerRows`) verifica lo scarto `0 dp` (tolleranza `0,5 dp`) fra bordi sinistro e destro di «Nuova chat», campo ricerca e righe della lista, e i tocchi sulle bande laterali a `4 dp` dai bordi di «Nuova chat».
- **P-37 / P-85 (`DualSttEngine.kt:339-361`):** **OK** (con `N-2`).
  - `catch (e: ProviderAdmissionDenied)` è posizionato **prima** di `catch (e: CancellationException) { throw e }`, in esatta aderenza al KDoc di `Transcriber.kt:31-38` e `ProviderAttemptLifecycle.kt:55-57`.
  - Le vere cancellazioni di coroutine non sono istanze di `ProviderAdmissionDenied` e continuano a propagarsi su `catch (e: CancellationException)`.
  - Inside `Transcriber.run` (`Transcriber.kt:62-79`), `catch (e: AiError)` non cattura `ProviderAdmissionDenied`: il giro si interrompe subito senza failover verso provider cloud a pagamento (0 POST verso OpenRouter), e `DualSttEngine.transcribe` restituisce `null` facendo ripiegare `listenCapture` (`DualSttEngine.kt:241-248`) su `systemFinal ?: partial` o `HeardNothing`.
- **P-37 (`FreeOnly.kt:240-253`):** **DA CORREGGERE (`R-1`).**
  - PA-06 e `RuntimeBudgetCoordinator` (`C3 :410`) sono salvi, ma la lettura di `current.openRouterFallbacks` in `handleAdmissionDenied` introduce il falso positivo su `selection_changed` da revoca chiave / `openRouterDataPolicy` / `openRouterRouting` e il falso negativo su `openRouterFallbacks` svuotati dopo `build()` (dettagli in `R-1`).

### 3.2 Lotto 2 — P-82, P-43, P-60, P-66/P-68, P-56/P-57 (`2ce1a9ea` + `d1f1e20a`)

- **P-82 (`ChatRoute.kt`, `NewChatFromHereTest.kt`, `ChatPageTest.kt`):** **OK** (con `N-3`).
  - `ChatOriginRow`, `originSpoken`, `ORIGIN_OPEN_LABEL`, `CHAT_ORIGIN_*_TAG` rimossi completamente.
  - `FluidScreen` riceve `title = barTitle` e `subtitle = barSubtitle` (`ChatRoute.kt:480-483, 515-516`), e `toolbar { title(mode = if (state.temporary || fork != null) FluidToolbarTitleMode.Inline else FluidToolbarTitleMode.None, inlineSubtitle = true) }` (`:535-538`).
  - Verificato su `FluidScreen.kt:2710-2742, 3568-3581` e `FluidPageAnchoredBar.kt:977-991`: il sottotitolo arriva sia in `FluidScreen` standalone sia nella barra ancorata di `FluidNavHost`, con `FluidInlineBarTitle` che fonde titolo e sottotitolo in un unico nodo `semantics(mergeDescendants = true) { heading() }` (`FluidScreen.kt:3741`).
  - Chat normale → nessun titolo/sottotitolo; temporanea → `"Temporanea"`; ramo → `"Continuata da «…»"`; temporanea + ramo → `"Temporanea · Continuata da «…»"`; partenza cancellata (D-5) → sottotitolo visibile e tasto `"ramo"` disabilitato con `ORIGIN_DELETED`; tasti `"temporanea"` e `"ramo"` e ritorno Indietro intatti.
  - `NewChatFromHereTest` copre ramo + `heading()`, temporanea, 200 % su `w320dp` senza sovrapposizioni verticali, RTL, partenza cancellata, chat normale e ritorno Indietro.
- **P-43 (`ChatMessages.kt`, `AnswerActions.kt`, `ChatRoute.kt`, `AssistFileChatRoute.kt`, `AnswerActionsTest.kt`, `AssistFileChatUiTest.kt`):** **OK** (con `N-1`, `N-4`).
  - Rimossi `SelectTextSheet.kt`, `SelectTextSheetTest.kt`, `selectingId`, `onSelectText`, `SELECT_TEXT_LABEL`.
  - Su `AssistantMessage` (`ChatMessages.kt:418-462`): rimossi `combinedClickable(onLongClick = ...)` e `fluidContextMenuAnchor(moreMenu)` che rubavano la pressione lunga al `SelectionContainer`; tocco singolo (`Modifier.clickable`) continua ad aprire/chiudere la riga azioni; `⋯` apre `answerMenu` (senza «Seleziona testo»); pressione lunga attiva la selezione nativa con `selectionActions` (`Copia come testo semplice`, `Leggi ad alta voce`/`Ferma`, `Nuova chat da qui` se `canBranch && !copying`); TalkBack conserva tutte le `customActions` (senza «Seleziona testo») e l'ancora alta zero di «Rigenera» (`RegenerateTalkBackAnchor`), e sulle risposte fermate/fallite usa `semantics(mergeDescendants = true)` senza `clickable` muto.
  - `LiveBubble` (`ChatMessages.kt:768`) accende `selectable = true` (attivo solo quando `settled && !streaming && !busy`, `FluidChatBubbles.kt:473`).
  - `d1f1e20a` risolve il focus `Tab`+`Enter` (`UiCorrectionsTest.keyboardOpensAnswerActions`) disattivando `selectable` in `InputMode.Keyboard` (`N-1`).
  - **«Dalle app» (`AssistFileChatRoute.kt:448-470`) — Promessa 6 M-15 verificata al 100%:** `AssistPlainAnswer` usa `FluidAssistantBubble(links = false, selectable = true, markdownOptions = AriaMarkdownOptions.copy(links = false))` e `FluidUserBubble` resta `markdown = false, links = false` (`:425,431`). Verificato nei sorgenti engine (`FluidMarkdownParser.kt:714-736`, `FluidMarkdown.kt:438`, `FluidChatBubbles.kt:481`): con `links = false` né `[testo](url)`, né `![alt](url)`, né URL nudi `http://`/`https://`, né `FluidTextDetection` generano `LinkAnnotation`, e `FluidMarkdown` non esegue alcun caricamento remoto (né a riposo né in streaming).
- **P-60 (`AriaChips.kt`, `AssistantEngine.kt`, `AriaMarkdown.kt`, `MarkdownLite.kt`, `ChatMessages.kt` + test):** **OK** (con `N-5`).
  - Rimossi `AriaChips.repair`, `AriaChips.chipParserClean`, `AriaChips.Repaired`, `AssistantEngine.repairAnswer`, `AriaMarkdown.protectInlineCode`, `AriaMarkdown.WordJoiner`, `AriaMarkdown.spoken` e il vecchio override `contentDescription` in `ChatMessages.kt`.
  - Mantenuto intatto `AriaChips.withoutMarkers` per risposte parziali fermate/fallite (`Answering.partial`) e `AriaMarkdown.cutOpenChip` per `[[` aperto in coda durante lo streaming.
  - Mantenuti intatti `applyFollowUps` e `stripFollowUpMarkers` di Tappa 8 (`AssistantEngine.kt:476, 969, 2035`).
  - Confermata la sicurezza contro i sorgenti R38 `ChipParser.kt:14-42, 207-238` e `FluidMarkdownParser.kt:547-601`.
- **P-66 e P-68 (`AnswerHeader.kt`, `ChatSteps.kt`, `ChatStepsTest.kt`):** **OK** (con `N-6`).
  - `WorkingSteps` (`AnswerHeader.kt:264-271`) non forza più `durationScale = 0f` e usa nativamente la dissolvenza incrociata R38 rispettando `LocalFluidMotionPolicy`. `StatusRowTest.kt` invariato.
  - `ChatSteps.done` (`ChatSteps.kt:102-109`) chiama `AiStatusPhrases.finished(step.line, language = PampaiLanguage.TAG)` (PA-08), rimuove eventuali `…`/`...` residui sulle frasi fuori catalogo (attesa limite / cambio servizio), mantiene il fallback di `icon` e toglie il vecchio hack `plain`/`KindTool` non più necessario in R38 (`FluidAssistantStatusRow.kt:415-418`). Verificata anche l'idempotenza con `StepItem` (`:416`) su locale inglese (`AiStatusPhrases.finished("Ho letto il meteo", "en")` restituisce la frase italiana invariata).
- **P-56 e P-57 (`FromAppsRoute.kt`, `FromAppsSearchUiTest.kt`, `AriaDrawer.kt`):** **OK.**
  - `FromAppsRoute.kt:190-198`: rimosse `imeVisible`, `rememberImeVisible` e `FromAppsSearchClosing`; adottato `FluidSearchSpec.onClose` con `when (reason) { FluidSearchCloseReason.Cancel -> state.query = ""; else -> Unit }`, pienamente sicuro per valori futuri non-enum (`FluidSearch.kt:90-115`). Test aggiornati su tutti e 4 i motivi (`Cancel`, `Submit`, `Back`, `KeyboardDismissed`).
  - `AriaDrawer.kt:512-520`: verificato nei sorgenti R38 (`FluidSidebar.kt:475-495`) che `FluidSidebarRow(AnnotatedString)` limita il testo a 1 riga sotto il 130 % e usa `bodyLarge`; mantenere `DrawerHitRow` (2 righe / 3 a ≥ 130 %, `bodyMedium`, contrasto pieno `onSurface`, `Role.Tab`) con motivazione documentata in KDoc è la scelta corretta e rispetta il brief.

### 3.3 Lotto 3 — P-77a, P-71, P-72, P-73 (`d9eb1186` + `d1f1e20a`)

- **P-77 a (`ChatRoute.kt`, `ChatTopVeilImeTest.kt`):** **OK** (con `N-7`).
  - `topVeilWithIme = FluidTopVeilWithIme.controlRowWhenTight(ChatTopVeilMinRoom)` con `ChatTopVeilMinRoom = 220.dp`.
  - Verifica dimensionale rispetto a `FluidTopVeilWithIme.kt:154-177` e `FluidScreen.kt:2896-2909` (`full = statusBar + 46 + 64,4 = statusBar + 110,4 dp`):
    - **Orizzontale telefono 360–430 dp** con IME 160–220 dp: `room - ime` ≈ `6–160 dp < 220 dp` → il velo si accorcia sempre alla riga dei tasti (`9,2 dp`, risparmio `55,2 dp`), coprendo comodamente composer (fino a 4 righe ≈ 144 dp) + pillola «Modifico il messaggio» (~40 dp) + allegati (~56 dp).
    - **Split-screen (~400–450 dp)** con IME ~260 dp: `room - ime` ≈ `30–80 dp < 220 dp` → si accorcia.
    - **Verticale telefono 800–915 dp** con IME 280–320 dp: `room - ime` ≈ `350–450 dp ≥ 220 dp` → velo intero senza regressioni; su verticale molto compatto (640 dp con IME 320 dp, ~186 dp liberi) si accorcia opportunamente.
  - `LocalTopOverlayInsetProbe` (`ChatRoute.kt:560, 748`) è uno `staticCompositionLocalOf { null }` valutato con `?.let { it(FluidScreenDefaults.topOverlayInset()) }`: in produzione corto-circuita prima di leggere `topOverlayInset()`, quindi **zero letture di stato e zero ricomposizioni extra** nell'overlay.
- **P-71 (`ComposerPopover.kt`, `ChatComposer.kt`, `ComposerPopoverTest.kt`):** **OK** (con `N-7`).
  - `popoverRadius: Dp? = null` esposto su `ComposerPopover` e passato a `FluidGlassModalPortal` (`FluidGlassModalPortal.kt:295,411,445`).
  - Passato `popoverRadius = PLUS_POPOVER_RADIUS` (`32.dp`) solo al menu «+» (`ChatComposer.kt:434`); `ContextRing.kt:150`, `ExactModelPicker.kt:129,176` e `ModelTip.kt:149` restano sul default `null` (`FluidRadius.Group` = 22 dp): zero regressioni.
  - `ComposerPopoverTest.plusPopoverUses32dpRadius` verifica sia `32.dp` sul «+» sia `null` sul `ContextRing`.
- **P-72 (`AriaBrands.kt`, `AssistantSettingsItems.kt`, `SettingsRoute.kt`, `OnboardingRoute.kt`, `P72SettingsBrandsTest.kt`):** **OK** (con `N-8`).
  - `rememberAriaAiBrands()` costruisce `FluidAiBrands` dentro `remember {}` (zero riallocazioni a ogni ricomposizione, come richiesto dal KDoc di `FluidAiBrands.kt:34-35`).
  - `BrandTileFill` riempie la piastrella con `Modifier.fillMaxSize()` senza cornice/clip ridondante né nodi TalkBack (delegati a `FluidAiBrandTile`, `FluidAiBrands.kt:68-79`).
  - `OnboardingRoute.kt:135` usa `ProviderId.defaultOrder` (Groq, Gemini, OpenRouter; verificato in `ProviderId.kt:19`), mentre `SettingsPage.KEYS` passa da `fluidAiSettingsSection` (`FluidAiSettingsSection.kt:271`) con `options.transcription = true`, mantenendo Mistral visibile in Impostazioni → Chiavi per la dettatura.
  - `P72SettingsBrandsTest` verifica le piastrelle in `KEYS`, `SERVICES`, `MODELS` e `OnboardingRoute` e dimostra che l'albero fuso TalkBack è identico a `FluidAiBrands.None`.
- **P-73 (`AssistantSettingsItems.kt`, `AssistantSettingsViewModel.kt`, `OpenRouterSttSettingsTest.kt`):** **OK.**
  - Cablaggio verificato punto per punto contro `FluidAiSettingsSection.kt` e `FluidAiModelStyle.kt:400-518`:
    - `setSttOrder` (`AssistantSettingsItems.kt:122` → `AssistantSettingsViewModel.kt:197`);
    - `setSttModel` (`:124` → `:202`, e confermato che `AiSettingsStore.applyModelStyle` in `AiModelStyle.kt:407-424` non tocca `sttModels`);
    - `refreshCatalogue` (`:127` → `:216` → `verifier.refreshIfStale(provider, force = true)`);
    - `keys` con `KeyState.billing` (`AiKeyStore.kt:80-85` → `AssistantSettingsViewModel.kt:80` → `FluidAiSettingsState.keys` → `FluidVoiceModels.kt:11,26,29`);
    - `catalogues` (`ModelCatalogStore.catalogues` → `FluidAiSettingsState.catalogues`).
  - I 4 test di `OpenRouterSttSettingsTest.kt` (`openRouterSttModelsVisibleInSheet`, `emptySttShowsReasonAndRefreshes`, `sttChoicePersistsAcrossRecreation`, `freeOnlyKeepsFreeSttAndDisablesIneligible`) sono **tutti discriminanti** e non vacui; l'aggiunta di `compose.waitForIdle()` in `waitMain` (`d1f1e20a`) sincronizza il main looper senza indebolire alcuna asserzione.

### 3.4 Qualità test e build (`feature-assistant/build.gradle`)

- `maxHeapSize = "1536m"` e `forkEvery = 35` in `feature-assistant/build.gradle:46-47` sono appropriati per la suite Robolectric (che ora include test `@GraphicsMode(NATIVE)` aggiuntivi per P-43 e P-82) e compatibili con `org.gradle.jvmargs=-Xmx4g` e `--max-workers=2`.
- Nessuna prova esistente è stata indebolita o resa vacua nei commit `c3098ae0..d1f1e20a` (la rimozione dei test su `SelectTextSheet` e `ChatOriginRow` è stata bilanciata da test reali sulla selezione nativa `nativeSelectionCopiesAndOffersActions`, `answerHasNoLinksAndIsSelectable` e sul sottotitolo in linea `toolbarSubtitle*`).

---

## 4. Azioni consigliate prima di P-73 con chiave reale e collaudo

1. **Chiudere `R-1` in `FreeOnly.kt`** (e passare `built` dai siti di produzione `AssistantEngine`, `AssistExecutor`, `ModelSelection`, `MemoryExtractorFactory`, `ResearchModel`), aggiungendo i 2 test in `FreeOnlyTest.kt` su `selection_changed` da `openRouterDataPolicy` con fallback dormienti e su `openRouterFallbacks` svuotati dopo `build()`.
2. *(Facoltativo)* Aggiornare il KDoc residuo in `AssistFileChatRoute.kt:405` (`N-4`) e coprire la chat temporanea senza titolo in `NewChatFromHereTest` (`N-3`).
