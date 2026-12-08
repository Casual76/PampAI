# Verifica indipendente giro 3 (micro-delta finale) — `F12.pampai.4b` («File e chat · Archive»)

- **Revisore:** Critico indipendente 2 (Gemini 4 Neon)
- **Ramo / Worktree:** `f12/4b-file-chat` (`D:\t3-worktrees\pampai\f12-4b`), HEAD `51bbe99`
- **Delta esaminato:** `a40106b..51bbe99` (commit `51bbe99`, 10 file modificati, `+219 / -26`) sui sorgenti completi e sui contratti di Fluid Engine R34 (`31ca700a22961fd754039b8b94b7e4f98695a6f6`)
- **Modalità:** sola lettura statica del delta e dei chiamanti reali (`AiAssistHost.kt`, `AiAssistChats.kt`, `AiAssistFiles.kt`, `AiOrchestrator.kt`, `PdfBoxAssistPdfPages.kt`, `PampaiAssistFileStorage.kt`, `AssistFileChatService.kt`, `AssistChats.kt`); `F4b-verifica2-sol.md` e `F4b-verifica3-sol.md` mai letti; nessuna modifica a sorgenti o Git; `local.properties` mai letto; **Gradle / esecuzione suite / dispositivo: `NV`** (in esecuzione in parallelo altrove).

---

## Verdetto: **SI UNISCE**

Il micro-delta `a40106b..51bbe99` è chirurgico, coerente e privo di regressioni. Chiude il presidio anticipato sui PDF tagliati al commit in `AssistChatStore.put()`, il riconoscimento `carriesFile` con `any` e il clamp del testo in `AssistExecutor`, la distinzione rotazione vs morte processo per la bozza via `vmId`, nonché le due note informative KDoc del giro 2.

**Sintesi residui:** 0 Bloccanti · 0 Gravi · 0 Medi · 0 Bassi.
**Stato build/test runtime e dispositivo:** `NV` (subordinato al verde della suite Gradle e degli APK firmati in esecuzione parallela).

---

## Esito dei 5 punti di verifica (`a40106b..51bbe99`)

| # | Area verificata | Esito | Evidenza nel codice reale |
|---|---|---|---|
| **1** | `AssistChatStore.kt`: check PDF parziale in `put()` + KDoc SEC-35 | **VERDE** | `@Inject constructor` (`:91-103`) aggiunge `pdfPages: dagger.Lazy<PdfBoxAssistPdfPages>` senza cicli DI (`PdfBoxAssistPdfPages` dipende solo da `@ApplicationContext Context`); il costruttore `internal` mantiene il default `{ null }` per compatibilità con i test. In `put()` (`:167-191`) il controllo gira solo quando `file.form == Original && isPdf(file.mime) && pages != null && !pages.whole` (istanzia `pdfPages()` solo allora) e solo se `file.path != existingPath`, lasciando invariati PDF `whole` e turni successivi (`AiAssistHost.kt:873, 990`). Su mismatch o file illeggibile/mancante chiama `discard(file.path)` + `throw AiAssistException(AiAssistError(FileUnreadable))`: su nuova chat `AiAssistHost.commit()` abortisce prima di Room/`s.committed` e `recordChat()` rimuove la riga `ready = false`; su rimando in chat esistente preserva copia precedente e riga Room. **Lock/deadlock:** nessun rischio (`synchronized(f.chats)` -> `get()` su `io` senza transazione -> `PdfBoxAssistPdfPages.Lock` foglia -> `discard()` rientra su `synchronized(this)` nello stesso filo fuori da transazioni Room). KDoc SEC-35 (`:75-76`) aggiornato correttamente sul logging di `discard()`. |
| **2** | `AssistExecutor.kt`: `carriesFile` con `any` + clamp `maxChars` | **VERDE** | `carriesFile()` (`:534-536`) usa `request.messages.any { it is Message.User && it.text.contains(fileTextBlock) }`: riconosce il file di testo anche con `Message.User` accodati da `forceFinal` (`AiOrchestrator.kt:1089`) o retry `tool_use_failed` (`AiOrchestrator.kt:1760-1761`), restando immune da `summarize()` (privo del sigillo fresco di turno in `fileTextBlock`); `nonFileCharsOf()` continua a contare correttamente tutti i messaggi non-file incluso il prompt finale. Clamp testo (`:405-407`): `val maxChars = chat.textChars?.let { minOf(it, choice.capabilities.text.chars) } ?: choice.capabilities.text.chars`, garantendo che non si superino né il limite del modello scelto né i caratteri annunciati in `attachment used`, con `chars = content.length` coerente verso `FileTokensKey`/`AiFileTokens`. |
| **3** | `PampaiAssistFileModels.kt`: KDoc aggiornato | **VERDE** | KDoc (`:35-36`) riallineato al comportamento reale di `candidates()`/`choice()` (`AiFreeOnly.limit.chat != null`, salto di OpenRouter se `null` in linea con `FreeOnlyChatProvider`). |
| **4** | `AssistFileChatModels.kt` + `AssistFileChatViewModel.kt` + `AssistFileChatRoute.kt`: `vmId` + `seenVm`/`seenSent` | **VERDE** | `AssistFileChatUi.vmId: String = ""` (`:63`) retrocompatibile coi test esistenti. `AssistFileChatViewModel` inizializza `vmId = UUID.randomUUID().toString()` (`:109`) e lo popola in tutti e 3 i punti (`missing` `:120`, stato normale `:134`, `initialValue` di `stateIn` `:139`), evitando che un primo frame con `vmId = ""` consumi un `sent` già incrementato. `AssistFileChatScreen` (`:112-122`) salva sia `seenVm` sia `seenSent` in `rememberSaveable(state.chatId)`: su rotazione durante l'invio (`state.vmId == seenVm`, `state.sent != seenSent`) svuota `draft`; su morte processo (`state.vmId != seenVm`) riallinea `seenVm`/`seenSent` preservando `draft` e mantenendo operativo lo svuotamento agli invii successivi. |
| **5** | Nuove prove (`3`) + integrità | **VERDE** | Tutte e 3 le prove esercitano fedelmente gli scenari reali (vedi dettaglio e integrità sotto). |

---

## Dettaglio delle 3 nuove prove e controlli d'integrità

- **Nuove prove aggiunte (nomi `@Test` tutti `< 50` caratteri, max 40):**
  1. `uncutPdfRejectedAtCommitWithTextModel` (**37** car., `AssistFileFixesTest.kt:205-223`): simula P-27a + cambio modello a `textOnly()` in `beforeKeepFile`; verifica `FileUnreadable`, copia intera rimossa subito dal disco, 0 chiamate al modello, riga pending rimossa da Room. `uncutPdfIsUnreadableBeforeModel` usa `bypassStoreValidation = true` per mantenere attiva la prova della seconda linea di difesa nell'esecutore.
  2. `textFileForceFinalStillRenewsAndCorrects` (**40** car., `AssistFileFixesTest.kt:234-277`): avanza `execClock` di `110_000L` in `FakeModel.onComplete` dopo `summarize()` (`119_000 - 110_000 = 9_000 < 15_000`, entra in `forceFinal = true`), verifica `sawTrailingForceFinal`, rinnovo TTL copia (`T0 + 33 * DAY`) e correzione `fileTokens` (`1_800..2_400`).
  3. `draftClearsOnRotationAndSurvivesProcess` (**39** car., `AssistFileChatUiTest.kt:509-542`): smonta/rimonta `AssistFileChatScreen` dentro `rememberSaveableStateHolder()`, verificando svuotamento bozza su rotazione con stesso `vmId` (`sent 0 -> 1`) e conservazione bozza su morte processo con nuovo `vmId` (`vm-1 -> vm-2`, `sent 1 -> 0`).
- **Integrità `engine/` e `engine.properties`:** `git diff origin/main..HEAD -- engine engine.properties` = **0 righe**; `engine/` fermo a `31ca700a22961fd754039b8b94b7e4f98695a6f6` con working tree pulito.
- **Schemi Room (`7..11.json`):** `7.json`, `8.json`, `9.json`, `10.json` identici a `origin/main` (**0 righe** di diff); `11.json` identico a `d64553d` (**0 righe** di diff).
- **Segreti e SEC-35:** scansione su `a40106b..51bbe99` (`gsk_`, `AIza`, `sk-or-`, `sk-ant-`, `BEGIN PRIVATE`, `xoxb-`, `ghp_`, `local.properties`) = **0 occorrenze**; **0** nuove chiamate `Log.` aggiunte nel delta; `local.properties` mai letto né stampato.
- **Gradle / esecuzione test / dispositivo:** **NV** (come da istruzioni).
