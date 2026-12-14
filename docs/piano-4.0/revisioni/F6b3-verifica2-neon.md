# Verbale di verifica 2 — PampAI `F12.pampai.6b3` (Tappe 1–4 sulla R36)

- **Ruolo:** Critico Indipendente (Giro 2, Gemini 4 Neon high)
- **Worktree:** `D:\t3-worktrees\pampai\f12-6b3`
- **Commit verificato:** `5cfc65b8aa4a9c1ccb9f372f2b1739928572c750`
- **Delta esaminato:** micro-delta `9270b50..5cfc65b` (11 file, +349 / −51, inclusi `F6b3-verifica1-neon.md` e `F6b3-report.md` § 14) e invarianti sul delta intero `5e16433..5cfc65b`
- **Modalità verifica:** sola lettura su codice, test, risorse, git e artefatti XML JUnit esistenti · **Gradle NV · dispositivo NV**
- **Riferimento precedente:** `docs/piano-4.0/revisioni/F6b3-verifica1-neon.md`
- **Verdetto finale:** **`OK PER TAPPA 5`** (0 bloccanti · 0 da correggere · 0 nuovi rilievi)

---

## 1. Controlli meccanici e invarianti

| Controllo | Esito | Evidenza su git / sorgenti |
|---|---|---|
| `git rev-parse HEAD` | OK | `5cfc65b8aa4a9c1ccb9f372f2b1739928572c750`; worktree pulito prima della stesura di questo verbale |
| `git diff --check 5e16433..5cfc65b` | OK | Uscita `0`, nessun errore di whitespace o marcatore di conflitto |
| `engine/` fermo a R36 e pulito | OK | `git -C engine rev-parse HEAD` == `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981`; `git -C engine status --short` vuoto; `git submodule status` pulito |
| File protetti e schema Room v15 invariati | OK | `git diff --name-status 5e16433..5cfc65b` non tocca `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, `STATO.md`, `core-assistant/schemas/` (Room resta v15) né alcun `AndroidManifest.xml` |
| Lunghezza nuovo `@Test` (< 50 caratteri) | OK | `suggestionsBreatheAtNormalTwoLines` = **34 caratteri** (< 50); nessun altro nuovo metodo `@Test` aggiunto nel micro-delta |
| Regole `fluid-engine` nel micro-delta | OK | Nessuna forma, colore, animazione o dimensione tipografica fuori dalle fondamenta (`MaterialTheme.typography.bodyMedium`, `FluidCard`, `FluidButton`, `FluidGlassSheet` invariati nella conformità) |

---

## 2. Verifica chiusura rilievi DC-1…DC-4 e note N-1 / N-7 / N-8

| ID | Stato | Verifica puntuale sul diff `9270b50..5cfc65b` |
|---|---|---|
| **DC-1** | **CHIUSO** | In `AnswerChipRow.kt:132-133`, `MemoryChangesCard` passa `onOpen = { open = false; onOpen() }` a `MemoryNoticeCards` dentro `FluidGlassSheet`, chiudendo il foglio prima della navigazione a «Ricordi» (coerente con `ModelStyleGuideSheet`). In `AnswerOrderTest.kt:69, 77, 165-169` (`seeOpensTheSheetWithBothCards`), il tocco su `"Ricordo di prova"` verifica sia `openedMemory == 1` sia `MEMORY_CHANGES_SHEET_TAG.assertDoesNotExist()`. |
| **DC-2** | **CHIUSO** | In `AnswerChipRow.kt:107-119`, `FluidCard` dichiara `.semantics(mergeDescendants = true) {}` (confine semantico come `ModelTip`, così la bolla della risposta non assorbe `"N cambi"`) e `FluidButton` aggiunge `.semantics { contentDescription = "$MEMORY_CHANGES_OPEN, $label" }`. In `AnswerOrderTest.kt:131-146` (`belowAnswerTheOrderIsFixed`), le verifiche sull'albero **unito** (`useUnmergedTree = false`) provano che la bolla non contiene `"2 cambi"`, che `MEMORY_CHANGES_TAG` espone `"2 cambi · 1 da confermare"`, che `MEMORY_CHANGES_OPEN_TAG` porta `"Vedi"` + `"2 cambi"` in `ContentDescription`, e che l'ordine completo di TalkBack sull'albero unito rispetta la sequenza attesa. |
| **DC-3** | **CHIUSO** | In `ChatMessages.kt:158-159, 259-283`, `EmptyGreeting` costruisce `labelStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)` (allineato a `FluidGlassControls.kt:1420` per `FluidGlassSize.Compact`) e `rememberTextMeasurer()`; `suggestionCapsule` misura il testo sul vincolo orizzontale disponibile (`sidePadding = 16.dp`), calcola `contentHeight = maxOf(measured.size.height, if (natural > touchFloor) natural else 0)` con `touchFloor = 48.dp` e somma sempre `breath = 20.dp` (10 dp sopra e 10 sotto), coprendo sia 2+ righe a 100%–115% sia il 200% (con fallback intrinseco sopra i 48 dp) senza alterare il caso a 1 riga. In `EmptyPageTest.kt:213-243`, `suggestionsBreatheAtNormalTwoLines` (`w320dp-h740dp-xxhdpi`, `fontScale = 1f`, `domains = listOf("fy")`) verifica che almeno un suggerimento vada su `>= 2` righe e che ogni chip su più righe rispetti `chipDp >= textDp + 16f && chipDp > 52f`. |
| **DC-4** | **CHIUSO** | In `EmptyPageTest.kt:148-156` (`noMemoriesNorTitlesOnEmptyPage`), il fixture è ora popolato con il ricordo reale `AiMemory(id = "m-luca", text = "L'utente si chiama Luca", ...)` su `observeMemories()`, `listAiMemories()` e `list()` (`Memory`), rendendo sostanziale la verifica di assenza di `"Luca"` sulla pagina vuota. |
| **N-1** | **CHIUSO** | In `ChatViewModel.kt:270-274`, `connectedDomains` usa come `initialValue` sincrono `registryHolder.catalog.value.rawSets.map { it.catalog.domain }`, evitando il lampo iniziale su `"Che tempo fa oggi?"`. |
| **N-7** | **CHIUSO** | In `ConversationsRepository.kt:1491-1511`, `MessageEntity.toModel` decodifica `chipsJson` una sola volta tramite `decodeChips(chipsJson).partition { it.id == FollowUpPolicy.FOLLOW_UP_ID }` (rimossa la helper duplicata `followUpChips`). In `FollowUps.kt:127-139`, `WORD_TOKENS`, `WHITESPACE` e `DIACRITICS` sono estratti a `private val`. |
| **N-8** | **CHIUSO** | In `ScriptedProvider.kt:279` e `CopioneSeguitiTest.kt:58`, `"a metà frase"` usa l'accento coerente col resto del copione. |

---

## 3. Evidenza XML delle prove mirate (sola lettura)

Gradle non è stato eseguito in questa revisione (**Gradle NV · dispositivo NV**). La lettura diretta dei report JUnit XML presenti in `D:\pampai-build\f12-6b3` conferma integralmente quanto riportato in `docs/piano-4.0/F6b3-report.md` § 14 (**51 / 51 verdi**, 0 falliti, 0 errori, 0 saltati):

| Modulo | Suite XML | Esito | Timestamp file |
|---|---|---|---|
| `app` | `dev.pampa.pampai.prova.CopioneSeguitiTest` | 4 / 4 | `2026-12-13 13:46:54` |
| `core-assistant` | `dev.pampa.pampai.core.assistant.chat.FollowUpsTest` | 10 / 10 | `2026-12-13 13:46:01` |
| `core-assistant` | `dev.pampa.pampai.core.assistant.db.ConversationsTreeRepositoryTest` | 16 / 16 | `2026-12-13 13:46:01` |
| `feature-assistant` | `dev.pampa.pampai.feature.assistant.chat.AnswerOrderTest` | 5 / 5 | `2026-12-13 13:47:36` |
| `feature-assistant` | `dev.pampa.pampai.feature.assistant.chat.EmptyPageTest` | 9 / 9 | `2026-12-13 13:47:36` |
| `feature-assistant` | `dev.pampa.pampai.feature.assistant.chat.LargeTextFixesTest` | 5 / 5 | `2026-12-13 13:47:36` |
| `feature-assistant` | `dev.pampa.pampai.feature.assistant.chat.LargeTextRoundTwoTest` | 2 / 2 | `2026-12-13 13:47:36` |

*(Nota: in `F6b3-report.md` § 14 è correttamente evidenziato che gli APK già consegnati in `D:\pampai-build\f12-6b3\consegna\` corrispondono ancora a `c6c9af0` e vanno ricostruiti su `5cfc65b` prima di un eventuale collaudo su dispositivo che non passi dalla Tappa 5.)*

---

## 4. Verdetto finale

**`OK PER TAPPA 5`**

Tutti e quattro i rilievi **DA CORREGGERE** della Verifica 1 (`DC-1`…`DC-4`) e le note `N-1`, `N-7`, `N-8` risultano chiusi in modo pulito, mirato e verificato senza introdurre regressioni né violare alcuna invariante del worktree o della R36.
