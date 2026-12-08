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
