# Brief · Adozione Fluid Engine 4.0 · R38 RC (`2f13ea06`) in PampAI

> **Ramo:** `f12/r38-adozione` (commit base `c3098ae0`: include `main` + `F12.pampai.6b3` + aggancio locale `engine/` a R38 RC `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`, tree `504fbdb61e2add3c141e98788df1ff5f4fe095f9`).
> **Worktree:** `D:\t3-worktrees\pampai\f12-r38` · **Build root:** `D:/pampai-build/f12-r38`.
> **Regole comuni:** leggere `docs/piano-4.0/brief-comune.md` prima di iniziare.

## Regole immutabili (da non violare mai)

1. **`engine/` NON si modifica mai** (deve restare pulito su `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`).
2. **ZERO `git push`** su nessun remoto, né di PampAI né di `engine/`. Non toccare `main` né altri worktree.
3. **`local.properties`:** non leggerlo, non stamparlo, non citarne valori in log/report/test.
4. **Room resta v15:** 0 modifiche a `core-assistant/schemas/` e nessuna migrazione nuova.
5. **Non modificare** `docs/piano-4.0/piano.md`, `docs/piano-4.0/STATO.md`, `engine.properties`, `settings.gradle` né aggiungere permessi/provider in `AndroidManifest.xml`.
6. **`AskInput(strictToolExecution = true)`** intatto su tutti i percorsi (PA-03). Nessun pollice (DC-4). Nessun «Pensa di più» (DC-3).
7. **Tutti i nuovi `@Test` devono avere nome `< 50` caratteri** (evita limiti path Windows).
8. **Ripieghi da NON rimuovere (restano per post-R38 / `.6c`):**
   - **P-75 («+»):** tenere intatto il ripiego D-A in `ChatComposer.kt:408-416` (`glassInk` / `Icon` fuori dal vetro), perché il CHANGELOG R38 conferma esplicitamente che D-A del «+» di PampAI non è annidato e resta aperto.
   - **P-84 (`suggestionCapsule`, D8):** tenere intatto in `ChatMessages.kt` (post-R38).
   - **P-69 (`RegisterFluidScreenBottomEdge`) / P-70 (`beforeTrailing`):** restano per `.6c`.
   - **Nessuna sottofase futura** (`.6c`, `.5`, `.27a/b/c`, `.28`, `.8a`, `.26`) né nuovi moduli engine opt-in (`engine-ai-local`, `engine-ai-live`, `engine-ime-link`, `engine-editor-select`).
9. **Gradle:** sempre tramite `gradle-slots` (`gradle_prepare` o `node C:/Users/casua/gradle-mcp/src/runner.ts`), sempre dalla cartella `D:\t3-worktrees\pampai\f12-r38`, sempre con `--no-daemon --no-watch-fs --max-workers=2 -Ppampai.buildRoot=D:/pampai-build/f12-r38`, e `--rerun` sui task di test. Prima di lanciare la suite finale, svuotare le cartelle `D:/pampai-build/f12-r38/*/test-results/testDebugUnitTest` per garantire XML 100% freschi.

---

## Obiettivi di lavoro (organizzati in commit puliti e verificabili)

### Lotto 1 — Chiusura dei 4 fallimenti R38 residui (P-55 e P-37)

Su `c3098ae0` (`P-85` già presente in `2f13ea06`), `AssistProvidersTest` (2) e `FreeOnlyTest` deadlock (`:306`) sono già **VERDI**. Restano esattamente 4 fallimenti reali da chiudere:

1. **P-55 · `AriaDrawer.kt` + `AriaDrawerTabletTest.kt` (2 test):**
   - R38 P-55 ha portato il padding orizzontale della testa di `FluidDrawer` da `20.dp` a `8.dp` (`FluidDrawerContentInset`), allineandola alla lista.
   - Rimuovere `DrawerHeaderRowBleed` e `Modifier.bleedHorizontally` da `feature-assistant/.../history/AriaDrawer.kt`.
   - Aggiornare `AriaDrawerTabletTest.kt` per verificare che «Nuova chat», campo ricerca e righe lista siano perfettamente allineati (scarto 0 dp) e che le bande laterali di tocco rispondano correttamente senza bleed artificiale.
2. **P-37 · `DualSttEngine.kt` (`FreeOnlyTest.kt:390`, C2, 1 test):**
   - In `core-assistant/.../voice/DualSttEngine.kt:346`, intercettare `catch (e: ProviderAdmissionDenied)` **prima** di `catch (e: CancellationException)` (come prescritto dal KDoc R38 `P-85` di `Transcriber` / `ProviderAdmissionDenied`): non rilanciare `key_billing` come cancellazione del chiamante, registrare il fallimento senza POST in rete e restituire `null` così il flusso vocale ripiega pulitamente sul riconoscitore di sistema / gestisce l'assenza STT.
   - Verificare che `FreeOnlyTest` C2 (`:358` e `:390`) passino entrambi con 0 POST verso OpenRouter.
3. **P-37 · `FreeOnly.kt` (`FreeOnlyTest.kt:452`, C3, 1 test):**
   - Quando `freeOnly` si accende a runtime su un `ReadyProvider` OpenRouter già costruito con `openRouterFallbacks` a pagamento, R38 `ProviderFactory` `DispatchCheck` lancia `ProviderAdmissionDenied("selection_changed")` prima che `withAttemptGuard`'s `beforeAttempt` raggiunga il trasporto.
   - In `FreeOnlyGuard.Guarded` (`core-assistant/.../runtime/FreeOnly.kt`), gestire questo caso **mantenendo invariata la prova `C3 :410`** (`RuntimeBudgetCoordinator` / `ledger.reserve`, che si aspetta `ProviderAdmissionDenied` da `beforeAttempt`!):
     - Nello specifico, in `Guarded.complete` / `Guarded.stream`: se `inner` lancia `ProviderAdmissionDenied` (es. `"selection_changed"`) **al di fuori** della nostra `AttemptBlocked` e **quando `settings().modelStyle.freeOnly` è ora `true`**, controllare se la richiesta o le riserve/stato effettivo rientrano nel blocco «Solo modelli gratuiti» (`FreeOnly.blocks(...)` oppure `reason == "selection_changed"` senza passaggio per `RuntimeBudgetCoordinator.beforeAttempt` / o controllando prima di `inner` se `current.modelStyle.freeOnly && !builtWithFreeOnly` o traducendo `ProviderAdmissionDenied("selection_changed")` in `FreeOnly.refusal(...)` solo quando non è stato emesso da `RuntimeBudgetCoordinator`!).
     - **Attenzione critica:** NON rompere `C3 :410` (`C3 - freeOnly acceso durante la sospensione di ledger reserve ferma il POST e rilascia la riserva`, che verifica `outcome.exceptionOrNull() is ProviderAdmissionDenied` e `NOT_DISPATCHED`!). Verificare con attenzione il flusso di entrambi i test C3 (`:410` e `:452`) e anche il caso inverso (`:478`) e `AssistProvidersTest`.

### Lotto 2 — Rimozione dei ripieghi `.6a` / `.6b1` / `.6b2` / `.6b2-bis` ora nativi in R38

4. **P-82 · Sottotitolo in linea nella toolbar (`ChatRoute.kt` + `NewChatFromHereTest.kt`):**
   - Rimuovere il ripiego `ChatOriginRow` (e costanti/tag usati solo da esso, se non più necessari).
   - Passare `subtitle = chatSubtitle(state.temporary, state.forkOrigin)` a `FluidScreen` in `ChatRoute.kt` e nella `toolbar { ... }` chiamare:
     `title(mode = if (state.temporary || fork != null) FluidToolbarTitleMode.Inline else FluidToolbarTitleMode.None, inlineSubtitle = true)` (valutare se passare anche `icon = ...` solo quando non duplica il pulsante `"ramo"` o `"temporanea"`, tenendo sempre cliccabile il tasto `"ramo"` `Icons.AutoMirrored.Rounded.CallSplit` per aprire la chat di partenza con ritorno via Indietro, e il tasto `"temporanea"` che spiega la chat temporanea).
   - Verificare comportamento con: chat normale (nessun titolo/sottotitolo), solo temporanea, solo ramo, temporanea + ramo, chat di partenza cancellata (D-5), scala testo 200%, RTL e semantica `heading()` fusa per TalkBack.
   - Aggiornare `NewChatFromHereTest.kt` (e eventuali altri test che referenziavano `ChatOriginRow` / `CHAT_ORIGIN_ROW_TAG`).

5. **P-43 · Testo selezionabile nella bolla + «Dalle app» con `FluidAssistantBubble(links = false)` (`ChatMessages.kt`, `AnswerActions.kt`, `ChatRoute.kt`, `AssistFileChatRoute.kt`, rimozione `SelectTextSheet.kt`):**
   - Su `FluidAssistantBubble` in `ChatMessages.kt` (e `FluidLiveBubble` in `Done` se applicabile): accendere `selectable = true` (l'engine abilita la selezione solo quando `settled && !streaming && !busy`) e passare `selectionActions: List<FluidMessageAction>` con le azioni coerenti sulla risposta finita (es. `Copia come testo semplice`, `Leggi ad alta voce`/`Ferma la lettura`, `Nuova chat da qui` se `canBranch`).
   - **Verifica sperimentale obbligatoria dell'interazione `SelectionContainer` + `combinedClickable` / `fluidContextMenuAnchor`:**
     - Il **tocco singolo** sulla risposta deve continuare ad aprire/chiudere la riga azioni (`Copia · Rigenera ▾ · Condividi · ⋯`).
     - Il tasto **`⋯`** apre `answerMenu` (ora **senza** «Seleziona testo»).
     - La **pressione lunga sul testo** deve attivare la **selezione nativa** (con maniglie, Copia, Seleziona tutto e `selectionActions`), NON venire rubata o bloccata dal `combinedClickable` / `fluidContextMenuAnchor` del contenitore! Controllare esattamente se `combinedClickable` con `onLongClick` interferisce con la selezione nativa di `FluidAssistantBubble` in Robolectric (stile `R38P43SelectableBubbleTest`): se interferisce, togliere `onLongClick`/`fluidContextMenuAnchor(moreMenu)` dal contenitore quando `selectable` è attivo (lasciando `clickable` per il toggle della riga azioni e `moreMenu` sul tasto `⋯` + tutte le `customActions` TalkBack tranne «Seleziona testo»!), e documentare la scelta verificata nel report.
   - Rimuovere `feature-assistant/.../chat/SelectTextSheet.kt`, `SelectTextSheetTest.kt`, `onSelectText`, `SELECT_TEXT_LABEL` e `selectingId` da `AnswerActions.kt` e `ChatRoute.kt`.
   - Aggiungere test Robolectric reali per la selezione nativa nella bolla (incluso `selectionActions`, copia di una porzione, tocco singolo che apre la riga azioni, assenza di riferimenti residui a `SelectTextSheet`).
   - **«Dalle app» (`AssistFileChatRoute.kt`):** migrare `AssistPlainAnswer` (risposte salvate e live in `AssistFileChatRoute.kt`) a `FluidAssistantBubble` con `links = false`, `selectable = true`, `arrival = AriaArrival` (e `markdownOptions` appropriati), garantendo **Promessa 6 M-15** (zero `LinkAnnotation` su link Markdown e URL nudi, zero caricamenti remoti). Aggiungere prova dedicata che verifichi 0 link cliccabili su URL nudi e `[testo](https://...)` e testo selezionabile.

6. **P-60 · Rimozione ripiego `AriaChips.repair` e protezione WORD JOINER (`AriaChips.kt`, `AssistantEngine.kt`, `AriaMarkdown.kt`, `ChatMessages.kt`):**
   - Verificare contro i sorgenti R38 (`ChipParser` + `FluidMarkdownParser`) che `ChipParser` preserva già i `[[…]]` dentro codice recintato e in linea e che `FluidMarkdownParser` con `FluidAssistantMarkdownOptions` li preserva anche nel rendering (incluso streaming!).
   - Rimuovere `AriaChips.repair`, `AriaChips.chipParserClean`, `AriaChips.Repaired` e `AssistantEngine.repairAnswer` (tenendo `AriaChips.withoutMarkers` per risposte fermate/fallite a metà con `Answering.partial`, e tenendo `applyFollowUps` di Tappa 8 intatto!).
   - Verificare in Robolectric se `AriaMarkdown.protectInlineCode` (WORD JOINER) e `AriaMarkdown.spoken` possono essere rimossi completamente (anche nel caso streaming di apice `` ` `` aperto in coda sulla stessa riga con `[[1, 2]]` prima dell'apice di chiusura!). Se lo streaming è coperto dall'engine, rimuoverli insieme all'uso di `spoken` in `ChatMessages.kt:476-485`; se l'engine avesse ancora un caso streaming con apice in linea aperto non chiuso, documentare con prova e tenere solo quel micro-caso (ma verificare prima sui sorgenti R38 di `FluidMarkdownParser`!).
   - Aggiornare `AriaChipsTest.kt`, `MarkdownCodeTest.kt`, `AriaMarkdownTest.kt`, `CopioneAzioniTest.kt` e rimuovere commenti obsoleti sul ripiego P-60.

7. **P-66 e P-68 · `WorkingSteps` (`AnswerHeader.kt`) e forma al passato (`ChatSteps.kt`):**
   - **P-66 (`AnswerHeader.kt:267-278`):** rimuovere il ripiego `CompositionLocalProvider(LocalFluidMotionPolicy provides motion.copy(durationScale = 0f))` in `WorkingSteps` così `FluidAssistantReasoning(working = true)` usa la dissolvenza incrociata nativa di R38 (e rispetta `LocalFluidMotionPolicy` reale!). Verificare che `StatusRowTest` (`countdownRowNeverEmptiesEachSecond`, `switchingNeverRestoresFirstCount`, ecc.) sia **VERDE**!
   - **P-68 (`ChatSteps.kt:102-110`):** sostituire il vecchio taglio manuale dei puntini in `ChatSteps.done(step)` con `AiStatusPhrases.finished(step.line, language = PampaiLanguage.TAG)` (mantenendo la gestione di `plain` / `icon` se ancora necessaria per l'icona nella sequenza aperta — verificare `FluidAssistantReasoning` in R38!). Aggiornare `ChatStepsTest.kt` per verificare le frasi al passato in italiano («Ho controllato il meteo», «Ho frullato le idee», ecc.) anche con locale di sistema inglese (PA-08).

8. **P-56 e P-57 · Ricerca «Dalle app» (`FromAppsRoute.kt`) e passaggi cercati nel cassetto (`AriaDrawer.kt`):**
   - **P-56 (`FromAppsRoute.kt:199-232`):** sostituire l'euristica `imeVisible` / `FromAppsSearchClosing` in `rememberFromAppsSearch` usando nativamente `FluidSearchSpec.onClose`:
     `onClose = { reason -> if (reason == FluidSearchCloseReason.Cancel) state.query = "" }` (con `else` implicito per `Submit`/`KeyboardDismissed`/`Back`/futuri valori). Verificare `FromAppsSearchUiTest.kt` (aggiornando i test che simulavano `imeVisible` per usare il vero flusso `onClose` di `FluidSearchSpec`!).
   - **P-57 (`AriaDrawer.kt:536-557`):** valutare se `DrawerHitRow` può usare direttamente `FluidSidebarRow(label = drawerHitSnippet(hit).toAnnotatedString(fluidSearchHighlight()), selected = false, onClick = onClick, level = 1, minHeight = FluidSidebarDefaults.ComfortableRowHeight, modifier = modifier)`. Verificare nei sorgenti R38 di `FluidSidebarRow(AnnotatedString)` se rispetta 2 righe normali / 3 righe a ≥ 130 %, contrasto pieno `onSurface` e `Role.Tab` — se sì, sostituire `DrawerHitRow` con `FluidSidebarRow`; se ci sono differenze (es. 1 riga vs 2 righe per gli snippet lunghi), documentare esattamente il perché nel report e scegliere la soluzione migliore senza degradare la leggibilità degli snippet.

### Lotto 3 — Nuove adozioni R38 richieste dal piano (P-77a, P-71, P-72, P-73)

9. **P-77 a) · Velo superiore accorciato con tastiera aperta (`ChatRoute.kt`):**
   - Come prescritto da `piano.md` («Il lato PampAI della R38»): su `FluidScreen` in `ChatRoute.kt`, passare `topVeilWithIme = FluidTopVeilWithIme.ControlRow` (o `FluidTopVeilWithIme.controlRowWhenTight(...)` — verificare dai sorgenti R38 `FluidTopVeilWithIme.kt` quale gestisce meglio il telefono in orizzontale con composer + pillola «Modifico il messaggio» senza effetti collaterali in verticale: `FluidTopVeilWithIme.ControlRow` o `controlRowWhenTight(composerHeightDp + 72.dp)`? In verticale con tastiera aperta ci sono ~400 dp e `controlRowWhenTight` lascia il velo intero quando c'è spazio e lo accorcia quando lo spazio è stretto come in orizzontale; oppure `ControlRow` lo accorcia sempre quando la tastiera è aperta — verificare bene cosa dice `FluidTopVeilWithIme.kt` e `R38P77TopVeilImeScreenTest.kt` e scegliere la modalità più pulita con prova dedicata in orizzontale con tastiera aperta!).
   - Aggiungere un test Robolectric in orientamento orizzontale (`w860dp-h400dp` o simile) con IME simulato che verifichi `FluidScreenDefaults.topOverlayInset()` accorciato e il composer/pillola liberi dal velo.

10. **P-71 · Raggio popover 32 dp per il menu «+» (`ComposerPopover.kt`, `ChatComposer.kt`):**
    - Esporre `popoverRadius: Dp? = null` su `ComposerPopover` e passarlo a `FluidGlassModalPortal(..., popoverRadius = popoverRadius)`.
    - Dal menu «+» in `ChatComposer.kt:431`, passare `popoverRadius = 32.dp` (come richiesto in `aria-icone-vetro.md` / CHANGELOG R38 P-71). Aggiungere test in `ComposerPopoverTest.kt`.

11. **P-72 · Marchi servizi e modelli nelle impostazioni e onboarding (`AriaBrands.kt`, `AssistantSettingsItems.kt`, `OnboardingRoute.kt`):**
    - Aggiungere `rememberAriaAiBrands(): FluidAiBrands` (creato dentro `remember {}` come richiesto dal KDoc di `FluidAiBrands`!) che mappa:
      - `service`: `ProviderId.brand` -> composable `BrandTileFill(brand)` (che riempie il box `32.dp`/`24.dp` di `FluidAiBrandTile` con `Modifier.fillMaxSize()`, senza doppia cornice né clip ridondante né nodi TalkBack).
      - `model`: `modelBrand(model)` -> `BrandTileFill(brand)` (o `null` se sconosciuto, così l'engine usa la riga standard).
    - Passare `brands = brands` a `fluidAiSettingsSection` in `AssistantSettingsItems.kt` (verificare la firma R38 di `fluidAiSettingsSection` con parametro `brands`!) e a `FluidAiKeySetup` in `OnboardingRoute.kt`.
    - In `OnboardingRoute.kt:95`: verificare `ProviderId.entries` vs `ProviderId.defaultOrder` (Groq, Gemini, OpenRouter): la pagina dice *"Uso i servizi che scegli tu, con le tue chiavi: Groq, Gemini, OpenRouter"* e in R38 `Mistral` non abilita la chat (`ai-ui-impostazioni.md:87`). Usare `ProviderId.defaultOrder` nell'onboarding così non si presenta Mistral come servizio chat nell'onboarding (resta visibile in Impostazioni → Chiavi per la dettatura!).
    - Aggiungere test UI che verifichi la presenza dei marchi P-72 in `SettingsPage.KEYS`, `SettingsPage.SERVICES`, `SettingsPage.MODELS` e `OnboardingRoute`, senza fermate TalkBack aggiuntive.

12. **P-73 · Cablaggio e prove automatiche trascrizione OpenRouter (`AssistantSettingsItems.kt` / `AssistantSettingsViewModel.kt` + nuovo test):**
    - Verificare che `AssistantSettingsItems.kt` e `AssistantSettingsViewModel.kt` cablino completamente P-73: `setSttOrder`, `setSttModel`, `refreshCatalogue`, `keys` con `KeyState.billing`, e `catalogues` con i modelli di trascrizione di OpenRouter (`output_modalities=text,transcription`, es. `fish-audio/transcribe-2-pro:free`).
    - Scrivere test automatici (es. `OpenRouterSttSettingsTest.kt`, nomi `@Test < 50` car.) che verifichino:
      - catalogo OpenRouter con modello STT gratuito + a pagamento visibile nel foglio «Trascrizione della voce»;
      - stato vuoto chiaro con «Aggiorna il catalogo» che chiama `refreshCatalogue`;
      - scelta del servizio/modello salvata in `sttOrder`/`sttModels` che sopravvive alla ricreazione;
      - con «Solo modelli gratuiti» acceso restano selezionabili solo i modelli gratuiti (es. `fish-audio/transcribe-2-pro:free`) e i servizi non idonei sono disabilitati col motivo.
    - *(Nota: la prova P-73 con la **chiave reale di OpenRouter** la eseguirà l'orchestratore al passo successivo secondo PA-18: tu NON cercare né usare chiavi reali.)*

---

## Verifiche finali obbligatorie prima di consegnare

1. **Suite completa 3 moduli `--rerun` con XML freschi** (svuota prima le 3 cartelle `D:/pampai-build/f12-r38/*/test-results/testDebugUnitTest`):
   - `:core-assistant:testDebugUnitTest --rerun`
   - `:feature-assistant:testDebugUnitTest --rerun`
   - `:app:testDebugUnitTest --rerun`
   - **Obiettivo tassativo: 0 fallite, 0 errori, 0 saltate** su tutti e 3 i moduli! (Se `MemoryClassificationIntegrationTest` avesse il flake noto FK, segnalalo nel report e verifica se passa in un run pulito.)
2. **Build & verifiche APK/lint/dex:**
   - `:app:assembleDebug`
   - `:app:assembleProva`
   - `:app:lintVitalProva`
   - `:app:verificaMetodiDexDebug` e `:app:verificaMetodiDexProva` (controllare che max PampAI resti ben sotto 20.000!)
   - Copiare gli APK firmati v3 in `D:\pampai-build\f12-r38\consegna\` (`app-debug-<sha8>.apk` e `app-prova-<sha8>.apk`) e verificarli con `apksigner verify --verbose` + `Get-FileHash -Algorithm SHA256` (senza stampare `local.properties`).
3. **Controlli meccanici:**
   - `git diff --check c3098ae0..HEAD` pulito
   - `git -C engine status --short` vuoto e `git -C engine rev-parse HEAD` == `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`
   - `git diff c3098ae0..HEAD -- core-assistant/schemas engine.properties settings.gradle docs/piano-4.0/piano.md docs/piano-4.0/STATO.md app/src/main/AndroidManifest.xml` vuoto
   - Tutti i nuovi `@Test` `< 50` caratteri
   - `powershell -ExecutionPolicy Bypass -File engine\tools\engine-doctor.ps1 -AppRoot D:\t3-worktrees\pampai\f12-r38` → `Tutto a posto.`
4. **Report:** scrivere `D:\t3-worktrees\pampai\f12-r38\docs\piano-4.0\F-r38-report.md` e committarlo sul ramo `f12/r38-adozione`.
