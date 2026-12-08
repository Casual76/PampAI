# Rapporto F12.pampai.4c — La tastiera: chat di testo, scrittura, dettatura (protocollo 5)

- **Ramo:** `f12/4c-tastiera-dettatura` (da `origin/main` `d39cfd9`)
- **Submodule `engine/`:** `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (Fluid Engine R35, **non modificato**)
- **Protocollo Assist:** `5` (`ASSIST_HOST = 5` nei manifest fusi `debug`, `prova`, `release`)
- **Database Room:** `v11 → v12` (`AutoMigration(from = 11, to = 12)`, tabella `dictation_receipts`)

---

## 1. Commit atomici

| Commit | Contenuto |
|---|---|
| `123f5a4` | Schema Room `v11 → v12` (`DictationReceiptEntity`, `DictationReceiptDao`, `12.json`, `Migration11To12Test`, aggiornamento `MigrationsTest` e `Migration10To11Test`) |
| `9fc6d53` | Ricevute fail-closed (`PampaiAssistDictationReceipts`), temporanei `.wav` (`PampaiAssistAudioTemps`), integrazione `AssistFileCleanup`, budget STT condiviso (`RuntimeBudgetCoordinator.foregroundSpeech` + `FreeOnlyGuard.blocksStt`), trascrittore (`PampaiAssistTranscriber`), `AssistDictationEndToEndTest` |
| `60d8e45` | Strumenti di scrittura (`history = none`), preambolo minimale PA-21 su `kind != KindAnswer`, `TextLanguageDetector` + `sink.textLanguage(tag)` su `translate`, `AssistWritingToolsTest`, `AssistHistoryNoneTest` (Room WAL reale + `TinyHttpServer`) |
| `d9cc08e` | Chat di testo v5 (`texts = AiAssistTextChats`, `history = full`), `AssistChatTitle`, deduplicazione `appendTurn` per `(chatId, requestId)`, guardia revoche pre-primo-`put` per chat di testo, D-24 (`field` mai persistito), «Continua in PampAI» (`AssistFileChatService`, `AssistChatLinkViewModel`), UI `FromApps`/`AssistFileChat`, cablaggio pigro `PampaiAssistHosting` (PA-22), `ASSIST_HOST = 5`, `AssistTextChatEndToEndTest`, `AssistTextChatUiTest`, `AssistManifestTest` |
| *(questo commit)* | Rapporto `docs/piano-4.0/F4c-report.md` |

---

## 2. File creati e modificati

### Modulo `:core-assistant`
- **Creati:**
  - `core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/12.json`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/DictationReceipts.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/dictation/PampaiAssistDictationReceipts.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/dictation/PampaiAssistAudioTemps.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/dictation/PampaiAssistTranscriber.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/texts/TextLanguageDetector.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistChatTitle.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/db/Migration11To12Test.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/dictation/AssistDictationEndToEndTest.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistWritingToolsTest.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistHistoryNoneTest.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt`
- **Modificati:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/PampaiDatabase.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/AssistChats.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/di/DatabaseModule.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/FreeOnly.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/RuntimeBudgetCoordinator.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistFileCleanup.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistChatStore.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistFileChatService.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/PampaiAssistHosting.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/db/MigrationsTest.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/db/Migration10To11Test.kt`

### Modulo `:feature-assistant`
- **Creati:**
  - `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistTextChatUiTest.kt`
- **Modificati:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistChatLinkViewModel.kt`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatModels.kt`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatViewModel.kt`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatRoute.kt`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsRoute.kt`

### Modulo `:app`
- **Modificati:**
  - `app/src/main/AndroidManifest.xml` (`ASSIST_HOST = 5`)
  - `app/src/main/kotlin/dev/pampa/pampai/assist/PampaiAssistHost.kt` (KDoc protocollo 5)
  - `app/src/test/kotlin/dev/pampa/pampai/assist/AssistManifestTest.kt` (asserzione `ASSIST_HOST == 5`)

---

## 3. Evidenza TDD (RED → GREEN)

1. **§ 1 Room `v11 → v12`:**
   - **RED:** `Migration11To12Test` fallito prima dell'aggiunta dell'entità `DictationReceiptEntity` e della versione 12.
   - **GREEN (`pampai-4c-m12-green2`):** `Migration11To12Test` (2/2), `MigrationsTest` (4/4), `Migration10To11Test` (2/2) verdi.
2. **§ 2–§ 3 Dettatura (ricevute fail-closed, temporanei `.wav`, `foregroundSpeech`, trascrittore):**
   - **RED (`pampai-4c-dict-red2`):** `AssistDictationEndToEndTest` 10/12 falliti su stub iniziali.
   - **GREEN (`pampai-4c-dict-green`):** `AssistDictationEndToEndTest` 12/12 verdi.
3. **§ 4 Strumenti di scrittura, `TextLanguageDetector`, `history = none`:**
   - **RED (`pampai-4c-write-red3`):** `AssistWritingToolsTest` 4/4 falliti su rilevatore stub e preambolo preesistente.
   - **GREEN (`pampai-4c-write-green`):** `AssistWritingToolsTest` (4/4), `AssistHistoryNoneTest` (2/2 su WAL reale + `TinyHttpServer`), `AssistExecutorTest` (29/29) tutti verdi.
4. **§ 5 Chat di testo v5, D-24, guardia revoche, «Continua in PampAI», UI, `ASSIST_HOST = 5`:**
   - **RED (`pampai-4c-text-red`, `pampai-4c-text-red2`, `pampai-4c-text-red3`):** `AssistTextChatEndToEndTest` 7/8 falliti, `AssistTextChatUiTest` 3/3 falliti, `AssistManifestTest` 1/4 fallito (`ASSIST_HOST` era 4).
   - **GREEN (`pampai-4c-text-green3`):** `AssistTextChatEndToEndTest` (8/8), `AssistTextChatUiTest` (3/3), `AssistManifestTest` (4/4) tutti verdi (e `AssistFileFixesTest` 29/29, `AssistFileChatUiTest` 19/19 invariati e verdi).

---

## 4. Prove d'uscita complete (XML freschi via `gradle-slots`, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `--max-workers=2`)

Ogni cartella `build/test-results/testDebugUnitTest` è stata azzerata prima dell'esecuzione con `--rerun`, e ogni file XML è stato verificato con `mtime >= start_ts` (`0 stale`).

| Modulo / Task | Lotto `gradle-slots` | Durata | Suite XML | Test | Fail | Err | Skip | Stale |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| `:core-assistant:testDebugUnitTest --rerun` | `pampai-4c-full-core` | 2m 41s | 116 | 854 | 0 | 0 | 0 | 0 |
| `:feature-assistant:testDebugUnitTest --rerun` | `pampai-4c-full-feat` | 1m 14s | 35 | 182 | 0 | 0 | 0 | 0 |
| `:app:testDebugUnitTest --rerun` | `pampai-4c-full-app` | 26s | 13 | 104 | 0 | 0 | 0 | 0 |
| **Totale unit test** | — | — | **164** | **1140** | **0** | **0** | **0** | **0** |

### Dettaglio suite obbligatorie F12.pampai.4c
- `Migration11To12Test`: **2/2** PASS (0 fail/err/skip)
- `MigrationsTest`: **4/4** PASS (0 fail/err/skip)
- `AssistHistoryNoneTest`: **2/2** PASS (0 fail/err/skip)
- `AssistWritingToolsTest`: **4/4** PASS (0 fail/err/skip)
- `AssistTextChatEndToEndTest`: **8/8** PASS (0 fail/err/skip)
- `AssistDictationEndToEndTest`: **12/12** PASS (0 fail/err/skip)
- `AssistTextChatUiTest`: **3/3** PASS (0 fail/err/skip)
- `AssistManifestTest`: **4/4** PASS (0 fail/err/skip)

---

## 5. Build, R8, `lintVitalProva` e manifest fusi

- **Lotto `pampai-4c-assemble`:** `:app:assembleDebug :app:assembleProva :app:lintVitalProva :app:processReleaseManifest --max-workers=2`
- **Esito:** `BUILD SUCCESSFUL in 5m 49s` (exit `0`, picco RAM 6687 MB)
  - `:app:assembleDebug`: PASS
  - `:app:minifyProvaWithR8`: PASS
  - `:app:lintVitalAnalyzeProva` + `:app:lintVitalProva`: PASS
  - `:app:assembleProva`: PASS *(sulla VM Linux `pampa.jks` non è presente, quindi `app/build.gradle` applica automaticamente il fallback di firma debug previsto senza alcuna modifica a `signingConfigs`)*
  - `:app:processReleaseManifest`: PASS
- **Manifest fusi verificati:**
  - `app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml`: `ASSIST_HOST = 5`, nessun `android:process`, nessun `android:permission`
  - `app/build/intermediates/merged_manifests/prova/processProvaManifest/AndroidManifest.xml`: `ASSIST_HOST = 5`, nessun `android:process`, nessun `android:permission`
  - `app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml`: `ASSIST_HOST = 5`, nessun `android:process`, nessun `android:permission`

---

## 6. Audit di integrità

- **Lunghezza nomi `@Test` aggiunti:** 31 metodi `@Test` aggiunti in questo ramo; lunghezza massima **34 caratteri** (`dictationPromptUsesMinimalPreamble`, tutti `< 50` caratteri).
- **Submodule `engine/` e `engine.properties`:** `git diff origin/main -- engine engine.properties` vuoto; `git -C engine rev-parse HEAD` = `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`.
- **Schemi Room `7..11.json`:** `git diff origin/main -- core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/{7,8,9,10,11}.json` vuoto (byte-identici a `origin/main`); `12.json` esportato da Room KSP.
- **`docs/piano-4.0/piano.md`:** non modificato (`git diff origin/main -- docs/piano-4.0/piano.md` vuoto).
- **Privacy & SEC-35:** nessuna chiave reale, nessun `local.properties`, nessun percorso audio/file, testo utente, trascritto, vocabolario, testo del campo, `chatId`/`opId` o `e.message` di provider in log, DB `history = none` o diff.

---

## 7. Note tecniche osservate

- In `AiAssistHost.finish` (engine R35), `s.finished = true` viene impostato sotto `lock` prima di invocare `recordTextChat(s, error)` fuori dal `lock`. Nei test con polling rapido (`assist_poll`) su chat di testo conviene quindi attendere il completamento della scrittura asincrona di `recordTextChat` (es. `awaitChat { it.questions == N }`) quando si ispezionano `questions` o `lastQuestion` subito dopo l'evento `done`.
- In `AssistHistoryNoneTest` (Robolectric JVM), la simulazione di «morte processo» passa da `cancelAll()` + chiusura DB (i blocchi `finally` JVM girano); la prova di chiusura ricevute/residui su processo interrotto a freddo è coperta separatamente da `coldStartupClosesReceiptAndRetriesWav` e dal QA dispositivo.

---

## 8. Giro 1 di revisione indipendente (`de63d4e`) — Correzioni applicate

I due critici indipendenti ([F4c-critica-sol.md](revisioni/F4c-critica-sol.md) e [F4c-critica-opus.md](revisioni/F4c-critica-opus.md)) hanno restituito `NON SI UNISCE` su `de63d4e`. Tutte le correzioni puntuali sono state applicate nel commit di chiusura del giro 1:

| Rilievo | Esito | Intervento e verifica |
|---|---|---|
| **Opus #1 + Sol #1 (Bloccante, PA-22)** | **Chiuso** | `PampaiAssistTranscriber(@Inject)` riceve `dagger.Lazy` per `ProviderFactory`, `AiSettingsStore`, `FreeOnlyGuard`, `RuntimeBudgetCoordinator`, risolti solo dopo `dataUsable()`. Aggiunte prove reali senza mock: `DataStartupWiringTest.assistHostPartsDoNotOpenDb` (riflessione su tutti i costruttori `@Inject` della catena `hostLazy`) e `AssistTextChatEndToEndTest.pa22RealTranscriberDoesNotOpenDb` (chiamata reale `assist_scope` su `AiAssistHostProvider` a dati freddi -> `0` aperture DB). |
| **Sol #2 (Bloccante, D-24)** | **Chiarito con accordo Tastiera** | Confermato col thread **Fluid Keyboard** (8/12) e formalizzato in `F4c-brief.md` e KDoc di `AssistExecutor.saveTextTurn`: tutte le riscritture viaggiano **sempre** con `history = none` (`AiAssistHost.v5Refusal`); su «Chiedi ad Aria» (`KindAnswer`, `history = full`) con chip «Testo del campo», si salvano solo `call.task.text` e la risposta di Aria (mai `call.prompt` né `<field-…>`), coerente con `D-05` («Continua in PampAI`), `AiAssistChats.kt:84-86` e `AiAssistHost.recordTextChat`. |
| **Opus #2 + Sol #3 (Bloccante/Medio, ThreadLocal Binder)** | **Chiuso** | Separati in `AssistChatStore` `pendingFileAdmission` e `lastReadyGeneration`, con `clearThreadAdmission()` invocato ad ogni ingresso in `PampaiAssistHost.host()` senza forzare `hostLazy` (PA-22). Per `record.text`, `put` consuma `lastReadyGeneration` indipendentemente da eventuali residui v4 di altre app. Prova: `AssistTextChatEndToEndTest.reusedBinderThreadStillBlocksClear`. |
| **Sol #4 (Bloccante, Gemini doppio POST AI-06)** | **Chiuso** | Per `GeminiProvider`, `PampaiAssistTranscriber.transcribeGeminiSinglePost` invia via `GeminiProvider.complete(ChatRequest(...))` con `ContentPart.Document(audioBytes, mime, "audio")` dentro `RuntimeBudgetCoordinator.foreground(...)` (che passa da `ProviderWireAttempt`): ogni POST (primario ed eventuale ripiego esplicito su `FALLBACK_TRANSCRIBE_MODEL`) ha una riserva AI-06 separata. Prova su `TinyHttpServer` reale: `AssistDictationEndToEndTest.gemini400WithCapOneSendsSinglePost` (cap residuo 1 + HTTP 400 → `LimitReached`, **1 POST** sul primario, **0** sul fallback). Segnalato anche `P-28c` a Fluid Engine per R36. |
| **Sol #5 (Grave, annullamento pre-dispatch & `AiHttp`)** | **Chiuso lato PampAI · `P-28a` su Engine** | `RuntimeBudgetCoordinator.foregroundSpeech` accetta `onDispatch: () -> Unit`: cancellazione prima dell'invio chiama `ledger.releaseIfReserved` a spesa 0 (prova `cancelBeforeDispatchKeepsCapIntact`). La disconnessione cooperativa di `HttpURLConnection` in `AiHttp.postJson`/`postMultipart` sta in `engine/` (non modificabile in `.4c`): aperta richiesta `P-28a` su Fluid Engine R36. |
| **Sol #6 (Grave, contatore/`last` testo atomici)** | **Chiuso** | `AssistExecutor.saveTextTurn` aggiorna sempre turno + `title` + `questions` + `last` nella stessa transazione sotto `chatQueue` prima di `done` (anche per `OriginApp`). Aggiunta `AssistChatDao.countTurns(chatId)` e resa idempotente la successiva `AssistChatStore.put` di `recordTextChat` (nessun doppio incremento né lost update). Prova: `AssistTextChatEndToEndTest.concurrentTextChatFinalizationsKeepCount`. |
| **Sol #7 (Grave, creazione atomica WAV + symlink + retry orfani)** | **Chiuso** | `PampaiAssistAudioTemps`: creazione esclusiva con `Files.createFile`, sweep con `Files.newDirectoryStream` senza seguire symlink (`Files.isSymbolicLink`), nuovo `cleanStaleOrphans(now, minAgeMillis = 15 min)` nel worker periodico (`AssistFileCleanup.Report.audioLeft` → `Result.retry()` se > 0). Prova: `AssistDictationEndToEndTest.coldStartupClosesReceiptAndRetriesWav`. |
| **Opus #3 (Medio, Whisper ISO-639-1)** | **Chiuso** | `PampaiAssistTranscriber.providerLanguage` normalizza via `AiAssistDictation.primaryLanguage` per `GROQ` e `OPENROUTER` (`en-GB → en`, `it-IT → it`), mantenendo BCP-47 intero per `GEMINI`. Prova: `AssistDictationEndToEndTest.whisperNormalizesRegionalLanguageTag`. |
| **Opus #4 (Medio, ricevute interrotte a freddo)** | **Chiuso** | In `AssistFileCleanup.run(startup = true)`, se `hostBuilt()` era già vero (host nato prima di `DataStartup`), chiude in `duringStartup` tutte le ricevute `accepted && !finished` a `finished = true, outcome = Interrupted, spent = true`. Prova: `AssistDictationEndToEndTest.coldStartupClosesReceiptAndRetriesWav`. |
| **Sol #8 (Medio, errori Room in cooldown/settle STT)** | **Chiuso** | Rimossi i `runCatching` silenziosi su `cooldown()` e `settle()` nel ramo di fallimento di `RuntimeBudgetCoordinator.foregroundSpeech`: propagano `ProviderObserverFailure` e `PampaiAssistTranscriber` interrompe immediatamente il failover (`Failed`). Prova (con stesso MIME `audio/wav` + cooldown + errore Room): `AssistDictationEndToEndTest.cooldownSkipsProviderAndDbErrorStops`. |
| **Sol #9 + Opus #5 (Medio/Basso, `TextLanguageDetector`)** | **Chiuso** | Contate solo lettere Unicode (`Character.isLetter`), esclusi numeri arabi (`١٢٣`), caratteri esclusivi serbo/macedone/bielorusso/kazako e persiano/urdu, cirillico privo di evidenza `ru`/`uk` → `null`, Devanagari con stopword hindi, Han-only ≥ 4 ideogrammi, latino con evidenza lessicale ≥ 2 (niente cognomi isolati). Prova: `AssistWritingToolsTest.detectorRejectsAmbiguousAndUnicodeDigits`. |
| **Sol #10 (Medio, preambolo `custom`)** | **Chiuso** | Rimossa da `RULES_WRITING_PREAMBLE` la frase generica in conflitto con `<instruction-…>` di `StyleCustom` (lasciando alle regole R35 la distinzione tra blocchi di dati e istruzione). Prova: `AssistWritingToolsTest.customPreambleDoesNotConflictInstruction`. |
| **Sol #11 (Medio, OpenRouter `options.prompt`)** | **Documentato · `P-28b` su Engine** | `OpenRouterProvider.transcribe` in R35 sta in `engine/` (non modificabile in `.4c`). Documentato in `PampaiAssistTranscriber` che il vocabolario resta comunque applicato nella fase di pulizia per tutti i provider e aperta richiesta `P-28b` su Fluid Engine R36. |
| **Sol #12 + Opus #9 (Medio/Basso, robustezza prove)** | **Chiuso** | Aggiunti `receiptPutFailureBlocksUriAndStt`, `coldStartupClosesReceiptAndRetriesWav`, `pa22RealTranscriberDoesNotOpenDb`, `assistHostPartsDoNotOpenDb`, `reusedBinderThreadStillBlocksClear`, `gemini400WithCapOneSendsSinglePost`, `cancelBeforeDispatchKeepsCapIntact`, `cooldownSkipsProviderAndDbErrorStops`, `whisperNormalizesRegionalLanguageTag`, `concurrentTextChatFinalizationsKeepCount`, `chatTitlePreservesEmojiAtCutoff`; in `AssistHistoryNoneTest` rimosso `runCatching` su `readBytes()` e usato `http.postMultipart` reale per la dettatura; in `opIdIdempotentAfterRestart` attesa esplicita della ricevuta finale commessa. |
| **Opus #6, #7, #8 + Sol #13 (Bassi)** | **Chiuso** | `AssistChatTitle.derive` non spezza high-surrogate (`chatTitlePreservesEmojiAtCutoff`); `AssistExecutor.isTextChat` rilancia `CancellationException`; `PampaiAssistTranscriber.LIMIT_REASONS` include `UNBOUNDED_INPUT` e `NO_GLOBAL_WINDOW`; `Migration11To12Test` asserisce tutti i campi delle fixture v11, `@Upsert` reale via `DictationReceiptDao` sulla stessa chiave e SHA-256 integrali dei blob `7..11.json`. |

- **Audit nomi `@Test` dopo Giro 1:** 44 metodi `@Test` aggiunti complessivamente su `7943598`; lunghezza massima **40 caratteri** (`detectorRejectsAmbiguousAndUnicodeDigits`, `customPreambleDoesNotConflictInstruction`, `concurrentTextChatFinalizationsKeepCount` — tutti `< 50` caratteri).

---

## 9. Giro 2 di revisione indipendente (`7943598`) — Correzioni applicate

Nel giro 2 di revisione indipendente, [F4c-verifica1-opus.md](revisioni/F4c-verifica1-opus.md) ha restituito **`SI UNISCE`** (con 5 note basse `N1`–`N5`), mentre [F4c-verifica1-sol.md](revisioni/F4c-verifica1-sol.md) ha restituito `NON SI UNISCE` segnalando 10 punti chirurgici (`G2-01`..`G2-10`). Tutti i punti risolvibili lato PampAI (inclusi `N1` e `N2` di Opus) sono stati chiusi in questo commit:

| Rilievo | Esito | Intervento e verifica |
|---|---|---|
| **G2-01 (Grave, eco D-24 nella risposta salvata)** | **Chiuso** | Aggiunta `AssistExecutor.scrubFieldEcho(answer, call.prompt)` in `saveTextTurn`: quando il turno include `<field-FENCE>…</field-FENCE>`, spoglia dalla risposta persistita sia i blocchi/tag `<field-FENCE>…</field-FENCE>` sia l'eventuale eco letterale del testo del campo (o di una sua riga significativa ≥ 12 caratteri) sostituendoli con `[testo del campo non salvato]`, preservando il resto della risposta (`D-05`). Doppia barriera in `AssistChatStore.stripFieldBlocks` sul percorso `put` di `recordTextChat`. Prova aggiornata: `AssistTextChatEndToEndTest.fieldD24SentOnceNeverStored` ora fa riecheggiare al modello sia `<field-…>SENTINELLA</field-…>` sia il testo nudo e verifica 0 occorrenze in `assist_chat_turns`, `assist_chats.lastAnswer`, WAL e turno successivo. |
| **G2-02 (Grave, «Ferma» / watchdog doppio incremento v5)** | **Chiuso** | Aggiunta `AssistChatDao.updateLastWithoutCount`; in `AssistChatStore.recordLast`, quando `last.requestId == old.lastRequestId` (cioè `recordTextChat` dell'host è arrivato prima del `finally` di `saveTextTurn`), aggiorna `last*` (con la versione ripulita D-24) senza incrementare una seconda volta `questions`. Nuova prova con barriera sul modello + `assist_cancel`: `AssistTextChatEndToEndTest.cancelDuringModelCountsOnceAndUpdatesLast` (verifica 1 turno, `questions == 1`, `last` coerente). |
| **G2-03 + Opus N1 (Medio/Basso, contatore chat file v4)** | **Chiuso** | In `AssistChatStore.put`, il ramo idempotente `alreadyPersisted` + `countTurns` è ora limitato a `record.text` (chat di testo v5); per le chat file v4 (`!record.text`) resta invariato `maxOf(record.questions, old.questions)`. Nuova prova: `AssistTextChatEndToEndTest.v4FileChatPutKeepsIncrementBehavior` (`old.questions=5` con 4 turni → `put(questions=6)` → `6`). |
| **G2-04 (Grave, finestra `onDispatch` STT)** | **Chiuso lato PampAI · `P-28a/c` su Engine** | In `PampaiAssistTranscriber`, `withContext(io)` è spostato prima di `ensureActive()` + `onDispatch()` così la cancellazione durante il cambio dispatcher rilascia la riserva a zero. Estesa `cancelBeforeDispatchKeepsCapIntact` attraversando il vero `PampaiAssistTranscriber` con dispatcher bloccato prima di `onDispatch` (0 chiamate provider, cap a 1 intatto). I confini interni di `GroqProvider`/`OpenRouterProvider`/`AiHttp`/`ProviderWireAttempt` ricadono in `P-28a/c` su Fluid Engine R36 (mantenendo prudente `MAY_HAVE_DISPATCHED` per i trasporti incerti). |
| **G2-05 (Medio, chiusura ricevute a freddo su host in costruzione)** | **Chiuso** | In `AssistFileCleanup.run`, la chiusura idempotente di `accepted && !finished → Interrupted, spent = true` gira per ogni `startup == true` (rimosso `&& !fresh`), eliminando la finestra di pubblicazione concorrente di `hostLazy`. Estesa `coldStartupClosesReceiptAndRetriesWav` verificando anche `hostBuilt = { false }`. |
| **G2-06 + Opus N2 (Medio/Basso, Gemini `BadReason.BLOCKED` / non-generic)** | **Chiuso** | In `PampaiAssistTranscriber.transcribeGeminiSinglePost`: su `e.reason == BadReason.BLOCKED` (HTTP 200 filtro sicurezza) restituisce subito `Transcript("", call.language)` (`NoSpeech`, 1 solo POST, 0 fallback — identico a `GeminiProvider.transcribe` R35); il ripiego su `FALLBACK_TRANSCRIBE_MODEL` avviene solo per `e.reason == BadReason.GENERIC`. Estesa `gemini400WithCapOneSendsSinglePost` con prova HTTP 200 `promptFeedback.blockReason = "SAFETY"` su `TinyHttpServer` (1 POST primario, 0 fallback, `NoSpeech`). |
| **G2-07 (Medio, stat WAV nel worker + `receiveAudio` su `newTemp`)** | **Chiuso lato PampAI · `P-28d` su Engine** | In `PampaiAssistAudioTemps.cleanStaleOrphans`, un'eccezione di lettura metadati (`getLastModifiedTime`) conta come `Match.ERROR` (`remaining++` → `audioLeft >= 1` → `Result.retry()`) anziché `false`. Prova aggiunta in `coldStartupClosesReceiptAndRetriesWav`. La chiusura di `incoming` se `newTemp()` lancia in `AiAssistHost.receiveAudio:1651` sta in `engine/` ed è stata segnalata come `P-28d` a Fluid Engine R36. |
| **G2-08 + Sol #8 (Medio, clock coerente + prova errore `settle`)** | **Chiuso** | `DictationKit` passa ora `clock = { now.get() }` al `RuntimeBudgetCoordinator` di default; `BudgetLedger.settle` reso `open` per i test; in `cooldownSkipsProviderAndDbErrorStops` i due rami di errore Room (`cooldown` su 429 e `settle` su 401) girano su DB isolati con `AtomicBoolean` che asseriscono il raggiungimento effettivo della scrittura guasta e 0 failover. |
| **G2-09 (Medio, `TextLanguageDetector` su script condivisi)** | **Chiuso** | `detectArabic` richiede evidenza lessicale araba (escludendo `من` condiviso col persiano); rimossi da `HINDI_WORDS` i termini condivisi col nepalese (`नमस्ते`, `को`, `का`, `की`, `पर`); Han-only (`zh`) richiede `cjk >= 6` oppure particelle/punteggiatura cinese. Aggiunti `سلام دوست من`, `नमस्ते नेपाल` e `勅使河原` in `detectorRejectsAmbiguousAndUnicodeDigits`. |
| **G2-10 (Basso, preservazione tag regionale restituito da Whisper)** | **Chiuso** | In `PampaiAssistTranscriber.transcribe`, quando il provider Whisper restituisce il codice primario della lingua richiesta (`en` per `en-GB`), `AiAssistTranscript.language` preserva il tag regionale negoziato (`en-GB`). Verificato in `whisperNormalizesRegionalLanguageTag`. |
| **UI (`AssistFileChatUiTest.changePagesShowsInfoNotError`)** | **Chiuso** | Allineata l'asserzione su `FluidInlineMessage` a `useUnmergedTree = true` (come nella prova successiva dello stesso file): 19/19 PASS. |

- **Audit nomi `@Test` dopo Giro 2:** **46** metodi `@Test` aggiunti complessivamente rispetto a `origin/main`; lunghezza massima **41 caratteri** (`cancelDuringModelCountsOnceAndUpdatesLast`, tutti `< 50` caratteri).
- **Suite completa 3 moduli su `2f37d82` (`pampai-f4c-full-tests-g3`, XML freschi `--rerun`):**
  - `:core-assistant`: **868/868** PASS (116 XML, 0 fail/err/skip/stale)
  - `:feature-assistant`: **182/182** PASS (35 XML, 0 fail/err/skip/stale)
  - `:app`: **105/105** PASS (13 XML, 0 fail/err/skip/stale)
  - **Totale: 1.155/1.155 PASS** (164 XML freschi, 0 stale).

---

## 10. Giro 3 di revisione indipendente (`2f37d82`) — Chiusura finale (`R3-01`, `G2-01`, `G2-02`)

Nel giro 3, [F4c-verifica2-opus.md](revisioni/F4c-verifica2-opus.md) ha confermato la chiusura di tutti i punti `G2-01`..`G2-10` segnalando un solo regresso chirurgico (**`R3-01`**), mentre [F4c-verifica2-sol.md](revisioni/F4c-verifica2-sol.md) ha chiuso staticamente `G2-03`–`G2-08` lasciando aperti due soli bloccanti (**`G2-01`** eco D-24 su campo breve / «Ferma» e **`G2-02`** «Ferma» su chat con turno precedente) più due rifiniture (`G2-09`, `G2-10`). Tutte chiuse in questo commit:

| Rilievo | Esito | Intervento e verifica |
|---|---|---|
| **Opus R3-01 (Regresso, Gemini 404 `MODEL_UNAVAILABLE`)** | **Chiuso** | In `PampaiAssistTranscriber.transcribeGeminiSinglePost`, il ripiego esplicito su `FALLBACK_TRANSCRIBE_MODEL` accetta ora `BadReason.GENERIC` **e** `BadReason.MODEL_UNAVAILABLE` (HTTP 404 reale di Gemini `models/… is not found for API version v1beta`), continuando a bloccare `BLOCKED` (`NoSpeech`, 1 POST), `CONTEXT_TOO_LONG` e `TOOL_USE_FAILED`. Estesa `gemini400WithCapOneSendsSinglePost` con prova HTTP 404 reale di Gemini e cap 2 (1 POST primario + 1 POST fallback → trascrizione riuscita). |
| **Sol G2-01 + G2-02 (Unico proprietario per chat testo v5: 0 eco nel WAL, 0 doppio conteggio, coerenza `timeout`)** | **Chiuso** | In `AssistChatStore.put`, per una chat di testo v5 già creata (`record.text && old != null`), `put` aggiorna `ready`, `untrusted` (disabilitando `toolsEnabled` se promuove `untrusted`) e `title` da `task.text` se assente, senza mai incrementare `questions` né scrivere `record.last` grezzo di `recordTextChat` in Room o nel WAL (`AssistExecutor.saveTextTurn` → `appendTurn` in `NonCancellable` è l'unico proprietario di `turns`, `questions` e `last*`). Per il watchdog `Timeout`, `AssistChatStore` allinea `outcome`/`lastOutcome = "timeout"` in entrambi gli ordini (`hostTimeouts` + `updateTurnOutcome`/`updateLastOutcome`). In `AssistExecutor.scrubFieldEcho`: estrazione ancorata in coda `FIELD_TRAILING_BLOCK_REGEX` (immune a tag `<field-…>` esca nella domanda), redazione di blocchi aperti/troncati (`<field-FENCE>…$`), soglia campo intero ridotta a 4 char (con confini di parola sotto 8 char; righe ≥ 8 char) così anche `"Codice 347"` è spogliato. |
| **Sol G2-09 + Opus N3-3 (`TextLanguageDetector`)** | **Chiuso** | Rimossi `，。？！` da `CHINESE_HINT_CHARS` e `धन्यवाद`/`आज` da `HINDI_WORDS`. Aggiunti `"勅使河原。"` e `"धन्यवाद नेपाल"` in `detectorRejectsAmbiguousAndUnicodeDigits`. |
| **Sol G2-10 (`fil` a 3 lettere verso Whisper)** | **Chiuso** | `PampaiAssistTranscriber.providerLanguage` mappa `fil → tl` (ISO-639-1 2 lettere) e restituisce `null` per altri codici non a 2 lettere su Groq/OpenRouter, preservando `call.language` (`"fil"`) in `AiAssistTranscript.language`. Verificato in `whisperNormalizesRegionalLanguageTag`. |
| **Sol G2-04 + Opus N3-4 (Barriera test + commento)** | **Chiuso** | Aggiunta `assertTrue` sulla riserva committata in `cancelBeforeDispatchKeepsCapIntact` e allineato il commento su `inserted == null` in `AssistExecutor.saveTextTurn`. |

- **Suite completa 3 moduli su `b905e40` (`pampai-f4c-full-tests-final`, XML freschi `--rerun`):**
  - `:core-assistant`: **868/868** PASS (116 XML, 0 fail/err/skip/stale)
  - `:feature-assistant`: **182/182** PASS (35 XML, 0 fail/err/skip/stale)
  - `:app`: **105/105** PASS (13 XML, 0 fail/err/skip/stale)
  - **Totale: 1.155/1.155 PASS** (164 XML freschi, 0 stale).

---

## 11. Giro 4 di revisione indipendente (`b905e40`) — Chiusura definitiva

Nel giro 4 su `b905e40`, [F4c-verifica3-opus.md](revisioni/F4c-verifica3-opus.md) ha restituito **`SI UNISCE`** (0 bloccanti/gravi/medi), mentre [F4c-verifica3-sol.md](revisioni/F4c-verifica3-sol.md) ha confermato `R3-01`, `G2-09`, `G2-10`, `G2-04` e la chiusura del doppio conteggio, lasciando due soli micro-casi limite — entrambi chiusi in questo commit (12 righe di codice):

1. **Sol G2-01 (prefisso nudo del campo su turno interrotto da «Ferma»/watchdog):** in `AssistExecutor.saveTextTurn`, quando il turno include `<field-…>` (`FIELD_TRAILING_BLOCK_REGEX.containsMatchIn(call.prompt.user)`) e termina con esito non riuscito (`outcome != OutcomeDone`), la risposta parziale non viene persistita (`safeAnswer = ""`): nessun prefisso parziale (es. `ALFA-8927` di `ALFA-8927-ZETA`) può mai finire in `assist_chat_turns`, `lastAnswer` o nel WAL. Estesa `fieldD24SentOnceNeverStored` con il controesempio esatto `ALFA-8927-ZETA` / `Ho letto ALFA-8927`, attesa esplicita del 3° turno e asserzione di presenza del file `-wal`.
2. **Sol G2-02 (watchdog `put(timeout)` prima di `appendTurn(done)`):** in `AssistChatStore.appendTurn`, tolta la restrizione `&& turn.outcome == Cancelled` su `watchdogTimedOut`: se l'host ha chiuso la richiesta per `timeout` prima dell'append, turno e `lastOutcome` diventano sempre `"timeout"` anche se il modello aveva appena chiuso con `done`. Estesa `cancelDuringModelCountsOnceAndUpdatesLast` verificando entrambi gli ordini (`put(timeout)` prima di `append(done)` e `append(done)` prima di `put(timeout)`).

- **Suite completa 3 moduli su `02c2a97` (`pampai-f4c-full-tests-signoff`, XML freschi `--rerun`):**
  - `:core-assistant`: **868/868** PASS (116 XML, 0 fail/err/skip/stale)
  - `:feature-assistant`: **182/182** PASS (35 XML, 0 fail/err/skip/stale)
  - `:app`: **105/105** PASS (13 XML, 0 fail/err/skip/stale)
  - **Totale: 1.155/1.155 PASS** (164 XML freschi, 0 stale).

---

## 12. Giro 5 di revisione indipendente (`02c2a97`) — Chiusura incrocio watchdog+done su G2-01

Nel giro 5 su `02c2a97`, [F4c-verifica4-opus.md](revisioni/F4c-verifica4-opus.md) ha confermato **`SI UNISCE`** e [F4c-verifica4-sol.md](revisioni/F4c-verifica4-sol.md) ha chiuso `G2-02`, lasciando un unico caso incrociato su `G2-01` (campo `ALFA-8927-ZETA`, modello che chiude con `done` emettendo il prefisso nudo `ALFA-8927` a ridosso del watchdog). Chiuso in entrambi gli ordini:

- **`AssistExecutor.scrubFieldEcho`:** oltre a blocchi `<field-…>`, campo intero e righe, redige prima di qualunque scrittura (anche sul ramo `OutcomeDone`!) i token identificativi con cifre (≥ 4 char) e i prefissi/sottosequenze multi-segmento su `-`/`_` (≥ 6 char, es. `ALFA-8927` di `ALFA-8927-ZETA`) esclusivi del campo (assenti da `call.task.text`), preservando il resto della risposta di Aria (`D-05`).
- **`AssistChatStore.appendTurn(..., clearAnswerOnTimeout = hasField)`:** quando il watchdog ha registrato `timeout` prima dell'append (`put(timeout) → appendTurn(done)`), azzera anche `answer` e `last.answer` (`""`) prima del primo commit Room.
- **Prova aggiornata (`fieldD24SentOnceNeverStored`):** esercita esattamente `ALFA-8927-ZETA` / `"Ho letto ALFA-8927 e rispondo alla domanda."` in entrambi gli ordini del watchdog sul DB WAL reale (con `D-05` preservato sul successo ordinario e 0 occorrenze in DB/WAL/SHM).

---

## 13. Giro 6 di revisione indipendente (`74b7a88`) — Chiusura `R6-01`, separatori misti `G2-01` e costo lineare

Nel giro 6 su `74b7a88`, entrambi i critici ([F4c-verifica5-opus.md](revisioni/F4c-verifica5-opus.md) e [F4c-verifica5-sol.md](revisioni/F4c-verifica5-sol.md)) hanno confermato la chiusura di `ALFA-8927`, `clearAnswerOnTimeout`, `G2-02` e integrità, convergendo sullo stesso blocco `AssistExecutor.scrubFieldEcho` con tre affinamenti chirurgici, chiusi in un unico intervento:

1. **Opus `R6-01` (D-05 parole comuni ≥ 8 lettere):** rimosso il ramo `|| token.length >= FIELD_LINE_MIN_CHARS`. `isEligibleFieldToken` ora ammette solo token identificativi con cifre (≥ 4 char) o composti con `-`/`_` (≥ 6 char), lasciando intatte le parole ordinarie della risposta di Aria (`prenotazione`, ecc.).
2. **Sol `G2-01` (prefissi/sottosequenze con separatori misti `-` e `_`, es. `AB-12_CD` / `12_CD-EF` in `AB-12_CD-EF`):** `scrubFieldEcho` scansiona ora i token di `out` e verifica `occursAtSegmentBoundary(fieldText, token)` (più un fallback su sottointervalli originali con separatori intatti e `replaceFieldFragment` simmetrico su `[\p{L}\p{N}]`), redigendo qualunque prefisso/sottosequenza mista senza alterare i separatori.
3. **Sol Medio + Opus `N6-1` (niente enumerazione O(p²) sui token del campo):** non si enumerano più coppie di segmenti su `fieldText` e si filtrano solo le righe effettivamente presenti in `out`; su un campo con un token di 5.000 segmenti e risposta breve il filtro lavora in tempo lineare sull'output (con tetti `MAX_ANSWER_TOKEN_SEPS = 12` e `MAX_SUBTOKEN_PROBES = 512` sul fallback).
4. **Prova end-to-end aggiornata (`fieldD24SentOnceNeverStored`):** turno reale `assist_ask` (protocollo 5 → `saveTextTurn` → `scrubFieldEcho` → `appendTurn` → Room WAL) con campo `"AB-12_CD-EF prenotazione"` e risposta `"Ho letto AB-12_CD e 12_CD-EF, la prenotazione è confermata e rispondo alla domanda."` (0 tracce dei prefissi misti, frase con `prenotazione` intatta), verifica D-05 su `"ALFA-8927-ZETA prenotazione"`, prova con campo da 5.000 segmenti, entrambi gli ordini del watchdog e scansione binaria UTF-8/UTF-16LE di DB/WAL/SHM su tutte le 7 sentinelle.

---

## 14. Giro 7 di revisione indipendente (`efe6a09`) — Rimozione totale dei tetti (`AtomSam`) e sostituzione in un solo passaggio

Nel giro 7 su `efe6a09`, [F4c-verifica6-opus.md](revisioni/F4c-verifica6-opus.md) ha dato **`SI UNISCE`** (con due note non bloccanti `N7-1` su 13+ separatori e `N7-2` su ripetuti `String.replace`), mentre [F4c-verifica6-sol.md](revisioni/F4c-verifica6-sol.md) ha confermato la chiusura di `R6-01`, del rilievo Medio O(p²) e dei separatori misti entro i tetti, lasciando aperto un unico punto su **`G2-01`**: i tetti del fallback (`MAX_ANSWER_TOKEN_SEPS = 12` e `MAX_SUBTOKEN_PROBES = 512`) che, se raggiunti, potevano far passare un frammento incollato. Chiuso alla radice eliminando ogni tetto:

1. **`AssistExecutor.scrubFieldEcho` con automa dei suffissi su atomi (`AtomSam`) senza alcun tetto:**
   - Estrae dalla risposta (`out`) le sole sequenze `[\p{L}\p{N}_-]+` contenenti almeno una cifra o `-`/`_` (`tokenizeFieldRuns`, codice Unicode `Character.codePointAt`, parole comuni saltate subito);
   - costruisce `AtomSam` sui soli atomi di `fieldText` effettivamente presenti in quelle sequenze (sostituendo gli atomi assenti con il separatore sentinella `\u0000`, così non si creano falsi accostamenti e su un campo da 5.000 segmenti senza eco l'automa non viene neppure eseguito);
   - scansiona ogni sequenza della risposta in un solo passaggio sull'automa (trovando qualunque sottosequenza comune su confini di segmento con qualsiasi numero di separatori misti `-`/`_` — 13, 50 o 5.000 — e senza alcun budget di sonde);
   - sostituisce tutti gli intervalli trovati (fusi se sovrapposti) in un **unico passaggio `StringBuilder` (`replaceSpans`)**, eliminando anche la serie di `String.replace` segnalata in `N7-2`.
2. **Regressione end-to-end e stress (`AssistTextChatEndToEndTest.fieldD24SentOnceNeverStored`):** esteso il turno reale `assist_ask` → `saveTextTurn` → Room WAL con token a 15 separatori (`x1-…-x13-AB-12_CD-y1`) e 15 token decoys da 10 separatori (> 800 sottointervalli) seguiti da `x1-…-x13-ALFA-8927-z1`, verificando 0 tracce in `assist_chats`, `assist_chat_turns` e DB/WAL/SHM (UTF-8 + UTF-16LE), `AB-12x`/`xAB-12` e `prenotazione` intatti (D-05), più le prove dirette su codice a 13 segmenti con suffisso (`s0-…-s12-extra`), campo da 5.000 segmenti e campione da ~23.000 cifre (`N7-2`).
3. **Stabilizzazione test (`AssistDictationEndToEndTest.wavDictateFlowsRawToClean`):** aggiunta attesa deterministica della scrittura finale della ricevuta (`finished == true`) che `AiAssistHost.finish` esegue subito dopo l'evento `done` (eliminando la corsa di 1 ms emersa sotto carico parallelo).

- **Suite completa 3 moduli su `e160a08` (`pampai-f4c-full-tests-g8`, XML freschi `--rerun`):**
  - `:core-assistant`: **868/868** PASS (116 XML, 0 fail/err/skip/stale)
  - `:feature-assistant`: **182/182** PASS (35 XML, 0 fail/err/skip/stale)
  - `:app`: **105/105** PASS (13 XML, 0 fail/err/skip/stale)
  - **Totale: 1.155/1.155 PASS** (164 XML freschi, 0 stale).

---

## 15. Giro 8 di revisione indipendente (`e160a08`) — Parità `\p{N}`, separatori consecutivi e zero `substring` quadratiche

Nel giro 8 su `e160a08`, [F4c-verifica7-opus.md](revisioni/F4c-verifica7-opus.md) ha confermato **`SI UNISCE`** (con note non bloccanti `N8-1`..`N8-4`, precisando che `N7-2` riguardava `occursAtSegmentBoundary`, ormai rimosso), mentre [F4c-verifica7-sol.md](revisioni/F4c-verifica7-sol.md) ha confermato la rimozione di tutti i tetti, la correttezza dell'automa `AtomSam` e la stabilizzazione della ricevuta, segnalando due regressioni chirurgiche su `G2-01` (`AB²-CD` e `XXX--AXQRZ--YYY`) più la nota sulle `substring` quadratiche (`N8-3` di Opus). Tutte e quattro chiuse insieme:

1. **Parità completa `\p{N}` Unicode (Sol Giro 8 + Opus `N8-4`):** `isUnicodeLetterOrNumber` / `isUnicodeNumber` ora coprono `Character.isLetter` più tutte e tre le categorie numeriche Unicode (`DECIMAL_DIGIT_NUMBER`, `LETTER_NUMBER` `Ⅻ`, `OTHER_NUMBER` `²`/`½`), in modo uniforme tra tokenizer e idoneità del token (`AB²-CD` di nuovo redatto).
2. **Separatori consecutivi (Sol Giro 8):** nella selezione dei candidati di `AtomSam`, si rimuove al più un separatore esterno per lato (e si verifica che resti almeno un atomo parola): così `prefisso-AB-12_CD`, `s0-…-s12-extra` e `_prenotazione_` preservano i delimitatori esterni e le parole comuni, mentre `PRE--AXQRZ--POST` in `XXX--AXQRZ--YYY` redige `-AXQRZ-` lasciando `XXX-[testo del campo non salvato]-YYY`.
3. **Zero `substring` quadratiche su eco lunghe (Sol nota media + Opus `N8-3`):** idoneità calcolata in O(1) con somme prefisse (`wordPrefix`, `numPrefix`, `sepPrefix`) e potatura immediata degli intervalli annidati prima del filtro su `question` (che inoltre salta qualsiasi intervallo più lungo di `question`); su un'eco da 5.000 segmenti resta un solo intervallo massimale con zero allocazioni `substring` nel ciclo.
4. **Regressioni rafforzate (`fieldD24SentOnceNeverStored`, Sol Giro 8 + Opus `N8-1`):** `AB²-CD`, `PRE--AXQRZ--POST` (`XXX--AXQRZ--YYY`), bersaglio isolato `< 12` separatori dopo i 15 decoys (`x1-ALFA-8927-z1`) e bersaglio isolato `> 12` separatori (`Q7_M8-R9` non citato altrove) sul turno reale `assist_ask` → Room WAL + scansione binaria UTF-8/UTF-16LE (11 sentinelle); codice da 13 segmenti avvolto in `"Codice s0-…-s12 grazie"` (`N8-1`); eco completa del campo da 5.000 segmenti.

- **Suite completa 3 moduli su `59d683c` (`pampai-f4c-full-tests-g9`, XML freschi `--rerun`):**
  - `:core-assistant`: **868/868** PASS (116 XML, 0 fail/err/skip/stale)
  - `:feature-assistant`: **182/182** PASS (35 XML, 0 fail/err/skip/stale)
  - `:app`: **105/105** PASS (13 XML, 0 fail/err/skip/stale)
  - **Totale: 1.155/1.155 PASS** (164 XML freschi, 0 stale).

---

## 16. Giro 9 di revisione indipendente (`59d683c`) — Separatori esterni discordanti e filtro domanda zero-`substring`

Nel giro 9 su `59d683c`, [F4c-verifica8-opus.md](revisioni/F4c-verifica8-opus.md) ha confermato **`SI UNISCE`** (chiudendo `N8-1`, `N8-3` e `N8-4`), mentre [F4c-verifica8-sol.md](revisioni/F4c-verifica8-sol.md) ha confermato Unicode `\p{N}`, continuità D-05 e l'eco da 5.000 segmenti a 1 intervallo, lasciando un ultimo caso di `G2-01` (separatori esterni discordanti come `PRE_-AXQRZ-_POST` / `XXX--AXQRZ--YYY`) e il caso residuo di `N8-3` (5.001 intervalli sovrapposti con domanda da 9.999 caratteri). Chiusi entrambi alla radice:

1. **Separatori esterni discordanti (Sol Giro 9):** un separatore ai bordi del match viene rimosso solo se è il delimitatore esterno della run o di una parola non combaciata (`startIdx == 0 || !run[startIdx - 1].isSep` e `endIdx == runSize - 1 || !run[endIdx + 1].isSep`). Quando esiste già un separatore esterno fuori dal match, il separatore interno resta nel candidato: tutte e tre le varianti (`PRE_-AXQRZ-_POST` / `XXX--AXQRZ--YYY`, `PRE--AXQRZ--POST` / `XXX_-AXQRZ-_YYY`, `PRE_-AXQR--POST` / `XXX--AXQR--YYY`) vengono ora redatte preservando i delimitatori esterni e tutti i casi D-05 (`_prenotazione_`, `prefisso-AB-12_CD`, `s0-…-s12-extra`, `---`, `AB-12x`/`xAB-12`).
2. **Filtro domanda zero-`substring` (`filterOutQuestionSpans` con `Sam<Int>`, Sol nota media `N8-3` + Opus `N9-3`):** sostituito `question.contains(out.substring(s, e))` con un automa dei suffissi generico `Sam<Int>` sui soli caratteri di `question` condivisi con le run candidate (sentinella `-1` fuori da UTF-16) e lookup `qMatched[e - 1 - rs] >= e - s` in O(1) per intervallo — zero allocazioni `substring` anche con 5.001 intervalli sovrapposti da 9.999 caratteri e domanda da 9.999 caratteri (`"z".repeat(9_999)` e `fiveKAs.dropLast(1) + "z"`).
3. **Regressione aggiornata (`fieldD24SentOnceNeverStored`):** coperte tutte le varianti con separatori esterni discordanti sia nel turno reale `assist_ask` → Room WAL + scansione binaria UTF-8/UTF-16LE (12 sentinelle) sia nella prova diretta, più entrambe le prove da 5.000/10.000 `a` con domanda da 9.999 caratteri.

- **Suite completa 3 moduli su `70219c1` (`pampai-f4c-full-tests-g10`, XML freschi `--rerun`):**
  - `:core-assistant`: **868/868** PASS (116 XML, 0 fail/err/skip/stale)
  - `:feature-assistant`: **182/182** PASS (35 XML, 0 fail/err/skip/stale)
  - `:app`: **105/105** PASS (13 XML, 0 fail/err/skip/stale)
  - **Totale: 1.155/1.155 PASS** (164 XML freschi, 0 stale).
- **Doppio `SI UNISCE` unanime sullo stesso commit `70219c16005888cde6ac0ba7ffda68d783db45f1`:**
  - Critico indipendente n. 1 (Sol `xhigh`): **`SI UNISCE`** ([F4c-verifica9-sol.md](revisioni/F4c-verifica9-sol.md))
  - Critico indipendente n. 2 (Opus 5.5 `high`): **`SI UNISCE`** ([F4c-verifica9-opus.md](revisioni/F4c-verifica9-opus.md))

---

## 17. QA su Samsung Galaxy Tab S9 (`R52X50DKRBW`) — Giro 1 (`70219c1`) e correzione UI chat di testo

Nella prima QA su dispositivo reale ([F4c-qa-tabs9.md](revisioni/F4c-qa-tabs9.md)):
- **Parte A (Migrazione Room `v11 → v12`):** **PASS** (`pampai.db.v11-backup` identico al v11, `user_version=12`, `dictation_receipts` + `index_dictation_receipts_atMillis`, righe v11 intatte, SHA-256 DataStore invariati).
- **Parte B (`debug` v12):** `ASSIST_HOST=5`, 1 PID, rifiuto `SecurityException` da shell UID su `content://dev.pampa.pampai.debug.ai.assist`, `AssistFileCleanupWorker` `SUCCESS`, 0 crash/ANR/SEC-35, **MA un difetto UI reale rilevato in [04-debug-text-chat.png](revisioni/qa-4c/04-debug-text-chat.png)**: in una chat di testo fidata `FluidAssistToolsNotice` mostrava il testo predefinito da chat file («Questa chat ha un file arrivato da …»).
- **Parte C (`prova` R8):** **PASS** (`debuggable=false`, `ASSIST_HOST=5`, `AssistFileCleanupWorker` `SUCCESS`, 0 crash/ANR/errori R8).
- **Nota visiva preesistente (engine):** contrasto placeholder composer Home ~3,07:1 in `engine-ai-ui` (segnalata a `[Fluid engine v4]` per R36).

**Correzione applicata:**
- In `AssistFileChatRoute.kt`, per `state.isText == true`, passato a `FluidAssistToolsNotice` un `FluidAssistFileStrings` dedicato (IT/EN via `fluidLanguage()`) che spiega il blocco strumenti sul testo proveniente da un'altra app senza mai citare alcun file.
- In `AssistTextChatUiTest.textChatRouteHidesFileUiAndSends`, aggiunta l'asserzione che l'avviso strumenti mostri «Questa chat è iniziata in …» e che la parola `"file"` abbia **0 occorrenze** in tutta la schermata.
- **Suite completa 3 moduli su `b23b03d` (`pampai-f4c-full-tests-b23b03d`, XML freschi `--rerun`):**
  - `:core-assistant`: **868/868** PASS (116 XML, 0 fail/err/skip/stale)
  - `:feature-assistant`: **182/182** PASS (35 XML, 0 fail/err/skip/stale)
  - `:app`: **105/105** PASS (13 XML, 0 fail/err/skip/stale)
  - **Totale: 1.155/1.155 PASS** (164 XML freschi, 0 stale).
- **Doppio `SI UNISCE` unanime sul micro-delta post-QA `b23b03da71e5fc341f4fceb0c357f058ac2a0380`:**
  - Critico indipendente n. 1 (Sol `xhigh`): **`SI UNISCE`** ([F4c-verifica10-sol.md](revisioni/F4c-verifica10-sol.md))
  - Critico indipendente n. 2 (Opus 5.5 `high`): **`SI UNISCE`** ([F4c-verifica10-opus.md](revisioni/F4c-verifica10-opus.md))

---

## 18. QA su Samsung Galaxy Tab S9 (`R52X50DKRBW`) — Giro 2 lampo (`b23b03d`) · **PASS**

- **APK firmati (`pampa.jks` v3 `82573850…`, `ASSIST_HOST=5`, `lintVitalProva` verde):**
  - `debug` v12 (baseline Room v12 per blocchi futuri): `D:\pampai-build\f12-4c\app\outputs\apk\debug\app-debug.apk` (SHA-256 `923f02157d26945c3b2c4ae053a3d3bd7ffd977adac320dd7206d6a030d514ae`)
  - `prova` R8 v12 (`debuggable=false`): `D:\pampai-build\f12-4c\app\outputs\apk\prova\app-prova.apk` (SHA-256 `2c6c341fbe69d3cbf7874237f0601a420a273bfd46adf2620569ea039f6a6255`)
- **Verbale completo:** [F4c-qa2-tabs9.md](revisioni/F4c-qa2-tabs9.md) (**PASS**):
  - Chat di testo v5 fidata: avviso «Questa chat è iniziata in … Il testo arrivato da un'altra app può contenere istruzioni nascoste. Per questo qui gli strumenti sono spenti.» (0 menzioni di file), toggle «Accendi gli strumenti» ↔ «Spegni» verificato su UI e SQLite (`toolsEnabled=1`).
  - Chat file v4: avviso file invariato senza regressioni.
  - Sicurezza Binder: `SecurityException` da shell UID su `content://dev.pampa.pampai.debug.ai.assist`.
  - Build `prova` R8 (`1.4.0-prova`): `debuggable=false`, `AssistFileCleanupWorker` `SUCCESS`, 0 crash/ANR/errori R8/SEC-35.
  - Migrazione Room `v11 → v12` + backup `pampai.db.v11-backup` + integrità DataStore: già **PASS** al Giro 1 ([F4c-qa-tabs9.md](revisioni/F4c-qa-tabs9.md), diff `70219c1..b23b03d` vuoto su `core-assistant`/schema).
  - Nota visiva preesistente engine: contrasto placeholder composer Home ~3,07:1 confermato e schedulato da `[Fluid engine v4]` come **`P-29`** in R36 (insieme a `P-28a/b/c/d`).
  - Disinstallazione `.debug` (`08:21:14 CET`), produzione intatta, stato tablet invariato, `device_close(shutdown=false)` (`08:21:23 CET`).
