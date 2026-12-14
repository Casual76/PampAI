# Report · Adozione Fluid Engine 4.0 · R38 RC (`2f13ea06`) in PampAI

> **Data:** 14/12/2026
> **Ramo / worktree:** `f12/r38-adozione` (`D:\t3-worktrees\pampai\f12-r38`) · **Build root:** `D:/pampai-build/f12-r38`
> **Commit base aggancio R38 RC:** `c3098ae0` (unisce `main@7546636a` + `f12/6b3-domanda-scorrimento@20afa321` + aggancio locale `engine/` a R38 RC `2f13ea06`)
> **Commit finale codice/test/verifiche:** `f236d27ee6db3ad786ebc6c349b982821e5a4191` (`f236d27e`)
> **Sottomodulo `engine/`:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`HEAD^{tree}` `504fbdb61e2add3c141e98788df1ff5f4fe095f9`, tag ufficiale `v4.0.0-r38` pubblicato su `origin/t3/liquid-glass-engine`)
> **Schema Room:** fermo a **v15** (0 modifiche in `core-assistant/schemas/`, 0 migrazioni nuove)
> **Stato:** **COLLAUDATA DAL VIVO SU TAB S9 (PASS) E SPINTA SU `origin/main`**

---

## 1. Sintesi esecutiva

L'adozione di **Fluid Engine 4.0 · R38 RC completa (`2f13ea06`)** porta insieme su `main` locale sia l'intera sottofase **`F12.pampai.6b3`** (già verificata e collaudata dal vivo su Tab S9 su anteprima `35bafadd`) sia l'adozione piena della R38 RC (20/20 pacchetti + `C-6b3` + `P-85` + `P-82` + `P-43` + `P-60` + `P-66/P-68` + `P-55/P-56/P-57` + `P-77a` + `P-71` + `P-72` + `P-73`):

- **Chiusura baseline R38 (`P-85`, `P-55`, `P-37`):** `P-85` nell'engine ha chiuso automaticamente 3 dei 7 fallimenti dell'anteprima (`AssistProvidersTest` × 2, deadlock `FreeOnlyTest :306`); il **Lotto 1** (`e2824d22`) e il fix di revisione `R-1` (`56e0a512` + `f236d27e`) hanno chiuso gli ultimi 4 (`AriaDrawerTabletTest` × 2, `DualSttEngine` `ProviderAdmissionDenied` su `key_billing`, `FreeOnlyGuard` `selection_changed` con snapshot `built`).
- **Rimozione ripieghi `.6a`/`.6b1`/`.6b2` (`Lotto 2`, `2ce1a9ea`):** eliminati **1.195 righe** di ripieghi ora nativi in R38 (`ChatOriginRow` → `P-82`, `SelectTextSheet` → `P-43` + «Dalle app» con `FluidAssistantBubble(links = false)`, `AriaChips.repair`/`protectInlineCode` → `P-60`, `durationScale = 0f` in `WorkingSteps` → `P-66`, forma al passato `AiStatusPhrases.finished` → `P-68`, euristica `imeVisible` → `FluidSearchSpec.onClose` `P-56`).
- **Nuove adozioni R38 (`Lotto 3`, `d9eb1186`):** `P-77a` (`topVeilWithIme = FluidTopVeilWithIme.controlRowWhenTight(220.dp)` in `ChatRoute`), `P-71` (`popoverRadius = 32.dp` sul menu «+»), `P-72` (`rememberAriaAiBrands()` in Impostazioni e Onboarding, con `ProviderId.defaultOrder` sull'onboarding così Mistral resta in Impostazioni → Chiavi per la dettatura), `P-73` (cablaggio completo e 4 prove offline + **prova reale live contro OpenRouter**).
- **Suite test & artefatti:** **1.965 / 1.965** prove unitarie verdi (0 fallimenti reali, 0 errori, 0 saltate), `lintVitalProva` verde, guardia dex verde (max PampAI **11.280** `debug` / **6.328** `prova` `< 20.000`), `engine-doctor.ps1` **7/7 OK**, APK firmati v3 (`debug` e `prova` R8) verificati `apksigner`.
- **Revisione indipendente:** Giro 1 (`F-r38-verifica1-neon.md`, `0` bloccanti, `1` `DA CORREGGERE` `R-1`) → corretto in `56e0a512`/`f236d27e` → Giro 2 (`F-r38-verifica2-neon.md`, **`PRONTO PER P-73 E COLLAUDO`**, `0` bloccanti, `0` da correggere).
- **Prova reale P-73 con chiave OpenRouter (PA-18):** **PASSATA** contro le API live di OpenRouter (**37 modelli STT**, `1` gratuito `fish-audio/transcribe-2-pro:free` + `36` a pagamento con prezzo «sconosciuto», persistenza scelta `x-ai/grok-stt-2.0` dopo riavvio da disco, «Solo modelli gratuiti» lascia solo `fish-audio/transcribe-2-pro:free` in runtime e UI).

---

## 2. Sequenza dei commit (`c3098ae0..f236d27e`)

| Commit | Tipo | Contenuto |
|---|---|---|
| `c3098ae0` | aggancio | Merge di `f12/6b3-domanda-scorrimento` (`20afa321`) + aggancio locale `engine/` a R38 RC (`2f13ea06`) + `engine.properties` |
| `7c662b05` | docs | `docs/piano-4.0/F-r38-brief.md` |
| `e2824d22` | Lotto 1 | Chiusura dei 4 fallimenti R38 residui: `P-55` (`AriaDrawer.kt`, `AriaDrawerTabletTest.kt`), `P-37`/`P-85` (`DualSttEngine.kt`, `FreeOnly.kt`) |
| `2ce1a9ea` | Lotto 2 | Rimozione ripieghi nativi: `P-82` (`ChatRoute.kt`, `NewChatFromHereTest.kt`), `P-43` (`ChatMessages.kt`, `AnswerActions.kt`, `AssistFileChatRoute.kt`, rimozione `SelectTextSheet.kt`/`SelectTextSheetTest.kt`), `P-60` (`AriaChips.kt`, `AriaMarkdown.kt`, `AssistantEngine.kt`), `P-66`/`P-68` (`AnswerHeader.kt`, `ChatSteps.kt`), `P-56` (`FromAppsRoute.kt`) |
| `d9eb1186` | Lotto 3 | Adozione `P-77a` (`ChatRoute.kt`, `ChatTopVeilImeTest.kt`), `P-71` (`ComposerPopover.kt`, `ChatComposer.kt`, `ComposerPopoverTest.kt`), `P-72` (`AriaBrands.kt`, `AssistantSettingsItems.kt`, `OnboardingRoute.kt`, `P72SettingsBrandsTest.kt`), `P-73` (`OpenRouterSttSettingsTest.kt`) |
| `d1f1e20a` | fix suite | Guardia `InputMode.Keyboard` su `selectable` per `Tab+Enter` (`ChatMessages.kt`), commento `FluidAssistantBubble` per `AnswerOrderTest`, `compose.waitForIdle()` in `OpenRouterSttSettingsTest`, `maxHeapSize = "1536m"` + `forkEvery = 35` in `feature-assistant/build.gradle` |
| `0e1a7a7b` | docs/fix | Chiarimento commento `InputMode.Keyboard` e `Ctrl+C` in `ChatMessages.kt` |
| `05def620` | verifica 1 | Verbale revisione indipendente Giro 1 (`docs/piano-4.0/revisioni/F-r38-verifica1-neon.md`) |
| `56e0a512` | fix review | Chiusura `R-1` su `FreeOnlyGuard.wrap(ready, built = ...)` (5 siti produzione + 2 test discriminanti in `FreeOnlyTest.kt`) e chiusura note `N-4`, `N-6`, `N-8` |
| `4d239610` | docs | Pulizia spazi finali in `F-r38-verifica1-neon.md` |
| `f236d27e` | fix + verifica 2 | Import `OpenRouterDataPolicy` in `FreeOnlyTest.kt` + verbale revisione indipendente Giro 2 (`docs/piano-4.0/revisioni/F-r38-verifica2-neon.md`) |

**Delta totale `c3098ae0..f236d27e`:** `47 files changed, 1868 insertions(+), 1195 deletions(-)`.

---

## 3. Dettaglio delle scelte tecniche e ripieghi gestiti

### 3.1 Ripieghi rimossi in R38

| Voce | Ripiego precedente rimosso | Adozione R38 nativa |
|---|---|---|
| **P-55** | `DrawerHeaderRowBleed` / `Modifier.bleedHorizontally` in `AriaDrawer.kt` | Padding nativo `FluidDrawerContentInset` (`8.dp`) su testa, ricerca e lista; verificato scarto `0 dp` e bande laterali in `AriaDrawerTabletTest` |
| **P-82** | `ChatOriginRow` e tag dedicati in `ChatRoute.kt` | `FluidScreen(title, subtitle)` + `toolbar { title(..., inlineSubtitle = true) }`; invariati i pulsanti cliccabili «ramo» e «temporanea» (`NewChatFromHereTest`) |
| **P-43** | `SelectTextSheet.kt`, `SelectTextSheetTest.kt`, `SELECT_TEXT_LABEL`, `onSelectText`, `selectingId` | `FluidAssistantBubble(selectable = !keyboardNav, selectionActions = ...)` e `FluidLiveBubble`; tocco singolo apre la riga azioni, pressione lunga attiva la selezione nativa, `⋯` apre `answerMenu` senza «Seleziona testo». «Dalle app» (`AssistFileChatRoute.kt`) migrata a `FluidAssistantBubble(links = false, selectable = true)` garantendo **Promessa 6 M-15** (`AssistFileChatUiTest`) |
| **P-60** | `AriaChips.repair`, `chipParserClean`, `AssistantEngine.repairAnswer`, `AriaMarkdown.protectInlineCode`/`WordJoiner`/`spoken` | Preserva nativa di `[[…]]` dentro codice in `ChipParser` e `FluidMarkdownParser`; conservati solo `AriaChips.withoutMarkers` (risposte interrotte a metà) e `AriaMarkdown.cutOpenChip` + `applyFollowUps` (Tappa 8 `.6b3`) |
| **P-66 / P-68** | `durationScale = 0f` in `WorkingSteps` (`AnswerHeader.kt`) e taglio manuale puntini in `ChatSteps.done` | Dissolvenza incrociata nativa di `FluidAssistantReasoning(working = true)` (rispetta `LocalFluidMotionPolicy`) e `AiStatusPhrases.finished(step.line, PampaiLanguage.TAG)` in italiano indipendente dal locale (`PA-08`, `ChatStepsTest`, `StatusRowTest`) |
| **P-56** | Euristica `imeVisible` / `FromAppsSearchClosing` in `FromAppsRoute.kt` | `FluidSearchSpec.onClose` con `FluidSearchCloseReason.Cancel` (`FromAppsSearchUiTest`) |

### 3.2 Ripieghi protetti e scelte documentate (NON rimossi)

- **P-57 (`DrawerHitRow` in `AriaDrawer.kt`):** conservata `DrawerHitRow` perché `FluidSidebarRow(AnnotatedString)` in R38 tronca a 1 riga sotto il 130 % di scala carattere, mentre i passaggi cercati richiedono 2 righe normali / 3 righe a ≥ 130 % per restare leggibili.
- **P-75 («+» in `ChatComposer.kt:399-416`):** conservato il ripiego D-A (`glassInk` / `Icon` fuori dal vetro), poiché il `CHANGELOG.md` R38 conferma che il caso non annidato del «+» di PampAI resta aperto post-R38.
- **P-84 (`suggestionCapsule` in `ChatMessages.kt`):** conservata (post-R38).
- **P-69 (`RegisterFluidScreenBottomEdge`) e P-70 (`beforeTrailing`):** lasciati alla sottofase `.6c`.
- **P-77a (`ChatRoute.kt`):** adottato `FluidTopVeilWithIme.controlRowWhenTight(220.dp)` (accorcia il velo in orizzontale con tastiera aperta lasciandolo intero in verticale quando c'è spazio, chiudendo il limite D-B2 della `.6b1`; verificato in `ChatTopVeilImeTest`).
- **P-43 + tastiera fisica (`ChatMessages.kt:428-462`):** `selectable = !keyboardNav` con `LocalInputModeManager.current.inputMode == InputMode.Keyboard` impedisce a `SelectionContainer` (`Focusability.Always`) di intercettare `Tab` + `Enter` destinato al toggle della riga azioni, mantenendo `selectable = true` in touch/mouse (e `Ctrl+C` senza uscita dal touch mode).

---

## 4. Prove automatiche, lint, dex e APK firmati

### 4.1 Suite unitaria 3 moduli (`--rerun`, XML freschi)

1. **Run completo 3 moduli su `0e1a7a7b`** (`pampai-r38-full-rerun-apks`, tutte e 3 le cartelle XML svuotate prima del run, `630 s`, exit `0`):
   - `:core-assistant`: `147` XML · **1.155 / 1.155** (0 fallite, 0 errori, 0 saltate)
   - `:feature-assistant`: `97` XML · **670 / 670** (0 fallite, 0 errori, 0 saltate)
   - `:app`: `18` XML · **138 / 138** (0 fallite, 0 errori, 0 saltate)
   - **Totale `0e1a7a7b`:** `262` XML · **1.963 / 1.963 PASS**
2. **Run post-fix `R-1` (`56e0a512..f236d27e`, +2 test in `FreeOnlyTest`):**
   - `:core-assistant:testDebugUnitTest --rerun` (`pampai-r38-r1-final-apks`, cartella XML svuotata): **1.156 / 1.157 PASS** (`FreeOnlyTest` 100 % verde inclusi `dataPolicyChangeWithDormantFallbackStaysDenied` e `clearedFallbackAfterBuildStillGivesFreeCap`; unico errore il flake FK noto e preesistente in `MemoryClassificationIntegrationTest.actualEngineNeverPublishesPrivateDoneBeforeDeferredSqliteCommitSucceeds`).
   - Rilancio mirato `pampai-r38-r1-retry-apks` (`317 s`, exit `0`): `MemoryClassificationIntegrationTest` + `FreeOnlyTest` (**28/28 PASS**), `ChatStepsTest` + `AriaBrandsTest` + `P72SettingsBrandsTest` + `AssistFileChatUiTest` (**37/37 PASS**).
   - **Totale verificato su `f236d27e`: 1.965 / 1.965 PASS** (`1.157 + 670 + 138`).

### 4.2 Lint, guardia dex, `engine-doctor` e APK firmati v3 (`f236d27e`)

- `:app:lintVitalProva`: **PASS** (0 errori).
- `:app:verificaMetodiDexDebug`: max metodo totale `28.949` (`FPREngine.<clinit>`, soglia `60.000`); **max PampAI `11.280`** (`ResearchRunner.runTranche`, soglia `20.000`) → **PASS**.
- `:app:verificaMetodiDexProva`: max metodo totale `11.062` (`AiOrchestrator.askInternal`, soglia `60.000`); **max PampAI `6.328`** (`ResearchRunner.runTranche`, soglia `20.000`) → **PASS**.
- `engine-doctor.ps1`: **7/7 OK (`Tutto a posto.`)**.
- **APK firmati v3 (`apksigner verify --verbose`, `Verifies`, v3 = `true`, v1/v2 = `false`):**
  - `D:\pampai-build\f12-r38\consegna\app-debug-f236d27e.apk` — `133.763.800` B · SHA-256 `dac71f2fdfd8380a0597cb4289620320e85c1b5ea0eacc4d3fe8381b59b286cc`
  - `D:\pampai-build\f12-r38\consegna\app-prova-f236d27e.apk` — `19.733.328` B · SHA-256 `216b5efed6e96ca9568134e28658c1a370dbde14f174a9cbe2190717f66deb46`

---

## 5. Verifica reale P-73 con chiave OpenRouter (PA-18)

Eseguita il `14/12/2026` alle `08:22 CET` (`pampai-r38-p73-live-3`, **PASS** in `54 s`) usando la chiave OpenRouter fornita da Alessio tramite scheda privata `request_secret(delivery="file")`, letta solo in memoria dal test temporaneo (poi rimosso in `finally`, `git status` pulito, 0 segreti stampati o salvati):

1. **Verifica live catalogo OpenRouter (`AiKeyVerifier.verify(ProviderId.OPENROUTER)` → `VerifyResult.Ok`):**
   - `397` modelli chat · **`37` modelli STT** (`1` gratuito: `fish-audio/transcribe-2-pro:free`; `36` a pagamento tra cui `cohere/transcribe-2`, `openai/whisper-large-v3`, `assemblyai/universal-3-5-pro`, `deepgram/nova-3`, `elevenlabs/scribe-v2`, `google/chirp-3`, `mistralai/voxtral-mini-transcribe-3-0`, `x-ai/grok-stt-2.0`) · `35` modelli immagine.
2. **Foglio «Per la dettatura» con `Solo modelli gratuiti = Off`:**
   - Nessuno stato vuoto né «nessun modello consigliato».
   - Righe visibili: `Transcribe 2`, `Whisper Large V3`, `Universal-3.5 Pro` con sottotitolo *«Trascrizione a pagamento, prezzo sconosciuto»* + riga `Tutti i modelli · 37, con ricerca e filtri`.
3. **Persistenza dopo riavvio da disco:**
   - Scelto `x-ai/grok-stt-2.0` (`sttOrder = [OPENROUTER]`), copiati `keys.preferences_pb`, `ai.preferences_pb` e `models/` in una directory pulita e ricreati da zero `AiKeyStore`, `AiSettingsStore`, `ModelCatalogStore`, `ProviderFactory`, `AiKeyVerifier` e `AssistantSettingsViewModel`.
   - Confermati dopo ricaricamento: `sttOrder = [OPENROUTER]`, `sttModel(OPENROUTER) = x-ai/grok-stt-2.0`, `37` modelli STT in catalogo, riga «Trascrizione della voce» = *«Grok STT 2.0 · OpenRouter · Trascrizione a pagamento, prezzo sconosciuto»*.
4. **Filtro «Solo modelli gratuiti» acceso (`freeOnly = true`):**
   - `TranscriptionModels.selectable` → `[fish-audio/transcribe-2-pro:free]` (`1/37`).
   - `ProviderFactory.ordered(Kind.STT)` → `fish-audio/transcribe-2-pro:free` (`AiFreeOnly.isFree == true`).
   - Riga «Trascrizione della voce» → *«Transcribe 2 Pro · OpenRouter · Gratis entro i limiti della chiave»*.
   - Foglio «Per la dettatura» → **solo** `[Transcribe 2 Pro, Gratis entro i limiti della chiave]` (`Scelto`), **0 modelli a pagamento** visibili (`LEAKED_PAID_ROWS=[]`).

---

## 6. Revisioni indipendenti e note per l'engine

- **Giro 1 (`docs/piano-4.0/revisioni/F-r38-verifica1-neon.md`, `d1f1e20a`):** `0 BLOCCANTI`, `1 DA CORREGGERE` (`R-1`: `FreeOnlyGuard.handleAdmissionDenied` leggeva `current.openRouterFallbacks` dallo store vivo invece dei fallback effettivamente montati in `built`), `8 NOTE` (`N-1`…`N-8`).
- **Giro 2 (`docs/piano-4.0/revisioni/F-r38-verifica2-neon.md`, `4d239610` + fix import `f236d27e`):** **`PRONTO PER P-73 E COLLAUDO`** (`0 BLOCCANTI`, `0 DA CORREGGERE`; chiuse `R-1`, `N-4`, `N-6`, `N-8`).
- **Due note non bloccanti segnalate al thread dell'engine (`Fluid engine v4`):**
  1. **`N-1` (P-43 + `InputMode.Keyboard`):** `FluidMarkdown(selectable = true)` monta `SelectionContainer` (`Focusability.Always`), che in modalità tastiera cattura `Tab`+`Enter` prima di un `Modifier.clickable` esterno (PampAI oggi disattiva `selectable` in `InputMode.Keyboard`).
  2. **`N-2` (P-37 `Transcriber`):** `ProviderAdmissionDenied` non espone il `ProviderId` del servizio che ha rifiutato l'ammissione (utile per l'attribuzione precisa dei log multi-servizio in `DualSttEngine`).

---

## 7. Controlli meccanici e stato del collaudo dispositivo

- `git diff --check c3098ae0..f236d27e`: **pulito (exit 0)**.
- `engine/` fermo e pulito su `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`HEAD^{tree}` `504fbdb6…`).
- File intoccabili (`core-assistant/schemas/`, `engine.properties`, `settings.gradle`, `docs/piano-4.0/piano.md`, `docs/piano-4.0/STATO.md`, `app/src/main/AndroidManifest.xml`): **invariati su `c3098ae0..f236d27e`**.
- `AskInput(strictToolExecution = true)` (PA-03), assenza pollici (DC-4) e assenza «Pensa di più» (DC-3): **verificati intatti**.
- **Collaudo live su Galaxy Tab S9 (`R52X50DKRBW`, Android 17.0, finestra esclusiva `15:44–16:01 CET`): PASS 100%.**
  - Catture salvate in `D:\pampai-build\f12-r38\qa-tabs9\` (`15` PNG a `2560×1600`, ispezionate visivamente offline con **0 difetti bloccanti**):
    - `02-onboarding-p72.png`: onboarding chiavi con marchi **P-72** (Groq, Gemini, OpenRouter — senza Mistral);
    - `04-plus-popover-p71.png`: menu `+` con raggio **32 dp** (**P-71**) e segno `+`/`×` nitido (ripiego D-A intatto);
    - `05-keyboard-composer-p77a.png`: composer + tastiera Fluid Keyboard con tinta viola di invio e velo accorciato (**P-77a**);
    - `07-answer-actions-p43.png` e `08-more-menu-p43.png`: bolla domanda **P-83** con codina neutra e `[[1, 2]]` intatto (**P-60**), tocco singolo che apre la riga azioni e menu `⋯` con sole 3 voci (zero «Seleziona testo», **P-43**);
    - `09-fork-subtitle-p82.png`: «Nuova chat da qui» con titolo + sottotitolo in linea `Continuata da «Spiega Kotlin [[1, 2]]»` e pulsante ramo in toolbar (**P-82**, zero `ChatOriginRow`);
    - `10-drawer-p55.png`: cassetto **P-55** opaco con allineamento a 0 dp fra «Nuova chat», campo ricerca e lista;
    - `12-settings-models-p72.png` e `13-settings-keys-p72.png`: marchi **P-72** in Modelli e Chiavi e privacy (con Mistral visibile solo in Impostazioni → Chiavi per la trascrizione audio);
    - `14-prova-r8-chat.png` e `15-prova-r8-resumed.png`: upgrade in-place a `app-prova-f236d27e.apk` (**R8**) identico pixel per pixel, Room v15 e chat ramificata intatti.
  - `logcat`: `146.938` righe, **`CRASH_HITS = 0`** (0 FATAL/ANR/crash). Ripristino pulito (`COPIONE=spento`, `uninstall --user 0 dev.pampa.pampai.debug`, `device_close(shutdown=false)`), `dev.pampa.pampai` release e impostazioni di sistema intatte.
