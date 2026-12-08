# F12.pampai.4c — Verifica finale, giro 3 (critico indipendente n. 2 · Opus)

- **Delta esaminato:** `19adad7..2f37d82` (13 file, +468/−80), più un controllo d'integrità su `origin/main..2f37d82`
- **HEAD:** `2f37d8261c8a598d2b2a51863c6ec0ed843dd940` · ramo `f12/4c-tastiera-dettatura`
- **Engine:** `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (R35, invariato)
- **Gradle:** NV · **Dispositivo:** NV (solo lettura statica del codice, come da regole)

## Verdetto: **NON SI UNISCE**

C'è un solo motivo bloccante, **R3-01**: il delta introduce un regresso funzionale nel ripiego Gemini della dettatura. La correzione è di una riga, più una prova. Tutti gli altri punti (`G2-01`..`G2-10`, `N1`, `N2`) sono chiusi senza regressioni. Con R3-01 corretto e nient'altro toccato, il verdetto diventa `SI UNISCE` senza bisogno di un altro giro completo.

---

## R3-01 · Medio, regresso introdotto in `2f37d82` · Il ripiego Gemini non scatta più quando il modello STT non esiste

[PampaiAssistTranscriber.kt:290-298](D:/t3-worktrees/pampai/f12-4c/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/dictation/PampaiAssistTranscriber.kt:290)

```kotlin
if (e.reason == BadReason.BLOCKED) return Transcript(text = "", language = call.language)
if (call.language != null && isLanguageUnsupported(e)) throw e
if (e.reason != BadReason.GENERIC) throw e          // ← nuovo
if (model == GeminiProvider.FALLBACK_TRANSCRIBE_MODEL) throw e
send(GeminiProvider.FALLBACK_TRANSCRIBE_MODEL)
```

- Il ripiego esiste per un caso preciso. R35 lo spiega in [GeminiProvider.kt:240](D:/t3-worktrees/pampai/f12-4c/engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/GeminiProvider.kt:240): «Il modello di trascrizione può non esistere per questa chiave: un flash lo fa lo stesso». Anche Sol, in G2-06, chiedeva di «limitare il ripiego esplicito agli **errori di modello** compatibili».
- Gemini segnala quel caso con un 404 `models/… is not found for API version v1beta, or is not supported for generateContent`. [AiErrorMapper.kt:97](D:/t3-worktrees/pampai/f12-4c/engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/net/AiErrorMapper.kt:97) lo classifica come **`BadReason.MODEL_UNAVAILABLE`** in due modi: `code == 404 && "model" in text`, oppure le frasi `"is not found for api version"` e `"not supported for generatecontent"` in `MODEL_PHRASES`. Non lo classifica come `GENERIC`.
- **Conseguenza.** Con `2f37d82`, un modello STT Gemini ritirato, rinominato o non abilitato per la chiave produce `throw e`. Nel ciclo dei provider, il `catch (e: AiError.BadRequest)` di [:220-226](D:/t3-worktrees/pampai/f12-4c/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/dictation/PampaiAssistTranscriber.kt:220) chiude subito con `AiAssistError.Failed`, senza passare al provider successivo. Chi ha solo una chiave Gemini perde la dettatura, mentre su `19adad7` e su R35 cadeva su `gemini-3.6-flash`.
- **La prova non lo vede.** `gemini400WithCapOneSendsSinglePost` usa `400 {"error":{"message":"model not found for key"}}` ([AssistDictationEndToEndTest.kt:730](D:/t3-worktrees/pampai/f12-4c/core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/dictation/AssistDictationEndToEndTest.kt:730)). Questo corpo, con codice 400 e nessuna frase di `MODEL_PHRASES`, finisce in `GENERIC`, quindi continua a passare, ma non riproduce l'errore reale di Gemini.
- **Correzione richiesta (chirurgica):**
  ```kotlin
  if (e.reason != BadReason.GENERIC && e.reason != BadReason.MODEL_UNAVAILABLE) throw e
  ```
  Restano esclusi `BLOCKED` (già gestito), `CONTEXT_TOO_LONG` e `TOOL_USE_FAILED`. Va aggiunto un caso alla prova esistente, per esempio `404 {"error":{"code":404,"message":"models/x is not found for API version v1beta","status":"NOT_FOUND"}}`, che verifichi 1 POST primario + 1 POST sul ripiego, con cap ≥ 2. Con cap 1 il ripiego resta bloccato da AI-06, come oggi.

---

## Verifica dei punti chiusi in `19adad7..2f37d82`

| Punto | Esito | Note di verifica |
|---|---|---|
| **G2-01 · eco D-24** | ✅ Chiuso | `scrubFieldEcho` trova `<field-[0-9a-f]{12}>` in `prompt.user`, toglie dalla risposta blocchi e tag con il fence esatto (`Regex.escape`) e sostituisce l'eco del campo intero e di ogni riga ≥ 12 caratteri, dalla più lunga alla più corta, con `[testo del campo non salvato]`. Il resto della risposta rimane (D-05). La risposta ripulita finisce sia in `turn.answer` sia in `last.answer`, quindi i turni successivi ricostruiti da `TextChatPlan` non contengono il campo. Seconda barriera: `stripFieldBlocks` in `put`, solo per `record.text`. Vedi la nota N3-1 sull'eco letterale nel percorso `put`. |
| **G2-02 · «Ferma» v5** | ✅ Chiuso | `recordLast`: `alreadyCounted = requestId != null && requestId == old.lastRequestId` porta a `updateLastWithoutCount`, una UPDATE di soli `last*`, senza `questions + 1`. Sequenza «Ferma»: `put` di `recordTextChat` (turno assente, `questions = max(record, old)`, `last` con `requestId`), poi `appendTurn` → `recordLast` (già contato), poi solo `last` riscritto con la risposta ripulita. Sequenza normale: `appendTurn` conta, poi `put` (`alreadyPersisted`, `keepLast` perché il `requestId` coincide). Nessun doppio incremento in nessuno dei due ordini. La L4 (`older` → `countQuestion`) resta invariata. |
| **G2-03 + N1 · contatore v4** | ✅ Chiuso | `alreadyPersisted` e il ramo `requestId == old.lastRequestId` di `keepLast` ora richiedono `sanitizedRecord.text`. Per `!text` il comportamento torna a `maxOf(record.questions, old.questions)` più `olderLast`, come su `origin/main`. Prova: `v4FileChatPutKeepsIncrementBehavior` (5 → 6). |
| **G2-04 · `onDispatch` STT** | ✅ Chiuso lato PampAI | `withContext(io) { ensureActive(); onDispatch(); transcribe }`: il cambio di dispatcher avviene prima del marker, quindi una cancellazione in quel punto rilascia la riserva a zero. `io` è il parametro del costruttore (`Dispatchers.IO`, sostituibile nei test). Il resto ricade in `P-28a/c` (R36). |
| **G2-05 · ricevute a freddo** | ✅ Chiuso | `if (startup)` senza `!fresh`. La chiusura `accepted && !finished → Interrupted` è idempotente. Durante lo step `assist_files_cleanup` (`order 35`), `AssistReadiness.state()` dà `STARTING` finché `DataStartupState != Ready` ([AssistReadiness.kt:35](D:/t3-worktrees/pampai/f12-4c/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistReadiness.kt:35)), quindi nessuna dettatura di questo processo può essere stata accettata. Vedi la nota N3-2 su `once = false`. |
| **G2-06 + N2 · Gemini BLOCKED** | ⚠️ Chiuso per BLOCKED, **regresso R3-01** | Con `BLOCKED` si ottiene `Transcript("")` → `NoSpeech`, con 1 POST e 0 ripieghi, come `GeminiProvider.transcribe` R35. `BadReason` esiste in R35 (`engine-ai/.../net/AiError.kt:28`). La restrizione a `GENERIC` però esclude anche `MODEL_UNAVAILABLE` (vedi sopra). |
| **G2-07 · `Match.ERROR`** | ✅ Chiuso | L'enum `YES/NO/ERROR` fa sì che `ERROR` conti come `remaining++`, quindi `audioLeft ≥ 1` e `retry`. `cleanTemps` e `cleanTempsCount` restano invariati (`YES`). `lastModifiedOf` si può iniettare con un default identico al precedente (`NOFOLLOW_LINKS`). I symlink restano `YES` e vengono eliminati senza seguirli. `P-28d` resta su R36. |
| **G2-08 · clock e `settle`** | ✅ Chiuso | `BudgetLedger.settle` è ora `open`: è l'unica modifica di produzione e non cambia il comportamento. Il resto riguarda solo le prove. |
| **G2-09 · rilevatore** | ✅ Chiuso | `detectArabic` richiede lessico arabo, l'articolo `ال…` (≥ 4 caratteri) oppure `ة` finale, e non contiene `من`. Da `HINDI_WORDS` sono tolti `नमस्ते/का/की/के/को/से/पर`. `zh` richiede `cjk ≥ 6` oppure un indizio cinese. I tre controesempi di Sol (`سلام دوست من`, `नमस्ते नेपाल`, `勅使河原`) sono ora nella prova e, secondo i predicati, restituiscono `null`. Vedi la nota N3-3. |
| **G2-10 · tag regionale** | ✅ Chiuso | Se `primaryLanguage(requested) == rawDetected`, viene restituito il tag richiesto (`en-GB`). Se la lingua rilevata è diversa, resta quella rilevata, e senza rilevazione si usa la richiesta. `AiAssistDictation.primaryLanguage` è presente in R35 (`AiAssistDictation.kt:142`). |
| **UI · `changePagesShowsInfoNotError`** | ✅ Chiuso | La modifica tocca solo `useUnmergedTree = true` sulle due asserzioni, in linea con la prova successiva. La logica non cambia. |

## Integrità (`origin/main..2f37d82`)

- `engine` gitlink = `5616b73c…` sia su HEAD sia su `origin/main`. ✅
- `engine.properties`, `piano.md` e gli schemi Room `7..11.json` non compaiono nel diff. L'unico schema nuovo è `12.json`. ✅
- `@Test`: **46** aggiunti e 0 rimossi. Il nome più lungo ha 41 caratteri (`cancelDuringModelCountsOnceAndUpdatesLast`), sotto il limite di 50. Coincide con § 9 del report. ✅
- Segreti / SEC-35: nel delta c'è solo la finta `apiKey = "chiave-di-prova-gemini"` in una prova. Non ci sono nuovi `Log.*`/`println` né percorsi nei messaggi. ✅

## Note basse (non bloccanti)

- **N3-1 · Eco letterale sul percorso di solo `put`.** `stripFieldBlocks` toglie solo i blocchi con i tag, non l'eco nuda. L'eco nuda in `last.answer` viene comunque sovrascritta da `saveTextTurn` in entrambi gli ordini. Resta solo un caso: `appendTurn` fallisce per un errore di Room e la chat esiste ancora, allora `put` dell'ospite può salvare `lastAnswer` con l'eco nuda del campo. È raro (errore disco) e riguarda il solo riepilogo. Correzione possibile: passare a `put` la stessa `scrubFieldEcho`, oppure accettare il caso e documentarlo.
- **N3-2 · `once = false`.** La chiusura incondizionata è corretta finché lo step gira solo prima di `Ready` nel processo. Se in futuro DataStartup si rieseguisse a caldo (per esempio dopo un reset), una dettatura in corso verrebbe chiusa come `Interrupted`. Oggi `AssistReadiness` lo impedisce, quindi basta tenerlo presente.
- **N3-3 · Falsi positivi residui del rilevatore.** `आज` è presente anche in marathi e nepalese, quindi una frase marathi breve con «आज» risulta `hi`. `。！？，` sono usati anche in giapponese, quindi una stringa giapponese di soli kanji (≥ 4) con `。` risulta `zh`. Incide solo sull'etichetta e non provoca chiamate extra.
- **N3-4 · Commento fuorviante** in [AssistExecutor.kt:615](D:/t3-worktrees/pampai/f12-4c/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:615): «Null: la chat è stata tolta…» sta sopra un `true` incondizionato, perché il risultato `null` di `appendTurn` non viene controllato. Sol lo aveva già segnalato in G2-02 («`saveTextTurn` restituisce `true` anche se `appendTurn` restituisce `null`»). Il comportamento è accettabile, ma il commento andrebbe allineato.

## Cosa serve per `SI UNISCE`

1. R3-01: aggiungere `MODEL_UNAVAILABLE` alla condizione del ripiego e scrivere una prova con il 404 reale di Gemini.
2. Nessun'altra modifica è richiesta. Le note N3-1..N3-4 possono andare nel backlog.
