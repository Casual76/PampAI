# Verifica indipendente Giro 2 · `F12.pampai.20b — Comandabile dalla chat`

- **Revisore:** verifica indipendente (Giro 2, sola lettura su codice, test e configurazione)
- **Modalità:** **Gradle NV · dispositivo NV** (nessun build, nessun test eseguito, nessun emulatore/dispositivo/adb, nessuna lettura di `local.properties` o segreti)
- **Worktree:** `D:\t3-worktrees\pampai\f12-20b` (ramo `f12/20b-comandabile`)
- **Base (`5c15c529`):** `5c15c529e069b04e17b5b5eea1a2cb267f006b87`
- **Micro-delta verificato:** `c1139fbb..aa0c1f12` (commit `aa0c1f12c381229a0a6ea2ddd5866af18566945c`)
- **Delta intero verificato:** `5c15c529..aa0c1f12`
- **Engine verificato:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`v4.0.0-r38`, pulito)
- **Verbale precedente:** `docs/piano-4.0/revisioni/F20b-verifica1-neon.md`

## Verdetto

**`SI UNISCE`**

Tutti i rilievi di Giro 1 (**2 `BLOCCANTI`**, **4 `DA CORREGGERE`**, **6 `NOTE`**) risultano chiusi in modo completo, coerente e privo di regressioni o nuovi bypass nel commit `aa0c1f12c381229a0a6ea2ddd5866af18566945c`. Tutti i controlli meccanici sono verdi (`git diff --check` pulito su micro-delta e delta intero, sottomodulo `engine/` fermo e pulito, file protetti e schemi Room `7.json..15.json` invariati, zero import Compose/`engine-ui`/`engine-ai-ui` in `:core-assistant`, 75 nuovi `@Test` tutti < 50 caratteri). Non emergono nuovi rilievi bloccanti né da correggere.

---

## 1. Chiusura dei rilievi di Giro 1

### BLOCCANTI

| ID | Stato | Verifica su `aa0c1f12` |
|---|---|---|
| **B-1** | **CHIUSO** | In `ImpostaTool.kt:100-104`, il controllo `ctx.settingChangesInTurn >= MAX_CHANGES_PER_MESSAGE` (3) precede `action == "annulla"`, sotto `ctx.withSettingsLock`, e un `undo` riuscito chiama `ctx.markSettingChange()` (`ImpostaTool.kt:189`). `ImpostaTool.undo` (`:169-205`) ispeziona il candidato con `executor.peekLatestUndo(ctx.conversationId, key)` (`SettingChangeExecutor.kt:282-285`), applica DC-18 se `candidate.key == "come_risponde"` (coprendo anche `chiave = "ultimo"`, `:179-181`), e richiede sempre `ctx.confirmSafety(NAME, confirm.title, detailConFonte)` quando `executor.undoConfirmation(candidate)` (`SettingChangeExecutor.kt:292-330`) rileva un effetto di Classe B (`before["freeOnly"] == "false"`, `"spendCap" in before`, modello OpenRouter a pagamento su `CHAT_MODEL` o `CHAT`, o chiavi `CONSENT`). Se `sourceLabel != null`, `executor.appendExternalUndoNotice(...)` (`:336-353`) + `ctx.addSettingNotice(notice)` emettono sul messaggio corrente una card sticky (`settingSticky = true`, `settingReversible = false`, `settingSource = sourceLabel`) con id distinto (`setting-undo-<id>-<ts>`). Copertura test aggiunta in `ImpostaConfirmationClassTest.undoClassBNeedsTap` (tutti e 4 i casi Classe B, rifiuto e conferma), `ImpostaSafetyBeltsTest.undoCountsInThreePerMessage` e `ImpostaSafetyBeltsTest.undoAfterExternalReadAddsStickyCard`. |
| **B-2** | **CHIUSO** | `SettingComponents.writeOrFail` (`SettingComponents.kt:104`) delega `"spendCap"` a `ports.setSpendCap(value.toIntOrNull())` (rimosso da `writePampai`). `AppSettingPorts` (`SettingPorts.kt:162, 223-225`) inietta `dagger.Lazy<SpendCapCoordinator>` (evitando cicli Hilt) e chiama `spendCap.get().setDailyRequestCap(limit)`, che allinea atomicamente e in modo fail-closed sia `PampaiSettingsStore` sia `BudgetLedger` (Room) sotto `syncLock`. Verificato anche con test reale `ImpostaConfirmationClassTest.spendCapSyncsCoordinatorAndLedger` su `SpendCapCoordinator` + `RuntimeBudgetCoordinator` + `BudgetLedger` (sia su `imposta` sia su `undo`). |

### DA CORREGGERE

| ID | Stato | Verifica su `aa0c1f12` |
|---|---|---|
| **C-1** | **CHIUSO** | `SettingChangeExecutor.voiceUndo` (`SettingChangeExecutor.kt:368-398`) filtra subito `recent` con `(now - it.atMillis) in 0..VOICE_WINDOW_MILLIS` (5 minuti) prima di costruire `onLast`, applicando quindi la finestra anche all'ultimo messaggio della chat; filtra poi `rawBatch.filter { undoConfirmation(it) == null }` così nessuna voce il cui ripristino è Classe B viene annullata senza tocco (e non salta silenziosamente su messaggi precedenti se l'ultimo turno contiene solo Classe B). `AssistantEngine.voiceUndo` (`AssistantEngine.kt:484-492`) aggiunge in difesa in profondità `request.surface == Surface.ASSIST || request.rewrite != null`. Testato in `ImpostaSafetyBeltsTest.voiceUndoExpiresAfterFiveMinutes` e `voiceUndoSkipsClassBAndForbidden`. |
| **C-2** | **CHIUSO** | `EngineConversationCleanup` (`AssistantEngine.kt:495-511`) azzera `runtime.sessionConversationId` via `runtime.selectSessionConversation(null)` sia in `deleteConversation(id)` (quando coincide con `id`) sia in `deleteAll()`. `PampaiToolContext` (`:133, 203-207`) espone `deletesCurrentConversation` / `markDeletesCurrentConversation()`, impostato da `ImpostaTool.confirmAndApply` (`:153-155`) solo su `SettingApplyResult.Applied` per `DeleteAllChats` o `DeleteChat(current = true)`. `AssistantEngine.finishTurn` (`:1230, 1261`) salta sia `launchAfterTurn` sia `autoTitle` quando `toolContext.deletesCurrentConversation` è vero. Testato su `EngineConversationCleanup` reale in `SettingVoiceUndoEngineTest.cleanupClearsSessionConversationId`. |
| **C-3** | **CHIUSO** | `SettingPorts.openSystemPage(permission, surface = Surface.APP)` (`SettingPorts.kt:90`) è chiamato da `SettingChangeExecutor.runOp` passando `request.surface` (`:173`). In `AppSettingPorts.openSystemPage` (`:215-221`), quando `surface == Surface.SESSION` (e l'intent è valido), emette `SettingsPageRequest(SettingsPageRequests.SYSTEM_PREFIX + permission, Surface.SESSION)` sul bus `SettingsPageRequests` (ignorato da `PampaiRoot` che filtra `Surface.APP`). `PampaiSession.onCreate` (`PampaiSession.kt:108-121`) intercetta il prefisso `system:`, avvia `SystemSettingsPages.intent(context, permission)` e chiude il pop-up con `hide()`. Testato in `ImpostaConfirmationClassTest.sessionAndroidPermissionEmitsSystemBus`. |
| **C-4** | **CHIUSO** | In `SettingChangePlanner.kt`: (1) `planTrusted` (`:326-352`) gestisce `azione == "ripristina"` (`emptySet()`) e sceglie il `summary` in base a `request.action` (`"togli"`, `"imposta"` su insieme non vuoto → `"Ho impostato «$tool» come azione fidata"`, aggiunta); (2) `planToday` (`:284-305`) deduplica con `.distinct()` e valuta `request.action == "togli" && (words == listOf("tutto") || words == listOf("tutte"))` → `emptySet()` prima del ramo «tutto»; (3) `planSpendCap` (`:365-383, 511`) usa la regex stretta `^(\d+)(?:\s+(?:richiest[ae]|al\s+giorno|giornalier[aei]?))*$` con intervallo `1..100_000`, rifiutando negativi, decimali, zero e numeri multipli. Testato in `SettingCatalogAndImpostaTest.plannerTrustedTodaySpendCapEdgeCases`. |

### NOTE

| ID | Stato | Verifica su `aa0c1f12` |
|---|---|---|
| **N-1** | **CHIUSO** | `AppSettingPorts.memoryAutoSave()` (`SettingPorts.kt:178-182`) chiama `repo.ensureOpen()` (`MemoryRepository.kt:168`) prima di `repo.observeAutoSave().first()`. |
| **N-2** | **CHIUSO** | `SettingChangeExecutor.currentLabel` (`:424`) restituisce `null` per `"azioni_fidate"` quando `locked == true`; verificato dal test bloccato aggiornato in `ImpostaSafetyBeltsTest.kt:197-220`. |
| **N-3** | **CHIUSO** | TalkBack in `SettingChangesRoute.kt:141` (`contentDescription = "Annulla cambio: ${record.title}"`); `AssistantTexts.chipLabel` (`AssistantTexts.kt:126-133`) formatta `"cambi"` → `"Cosa ho cambiato"` e `"consensi"` → `"App che usano PampAI"`; passato prossimo in `SettingChangePlanner.kt:399, 406` (`"Ho cancellato questa chat"` / `"Ho cancellato tutta la cronologia delle chat"`); no-op sui default impliciti in `planModel` (`:200-202`, preservando il caso `paid && freeOnly` che non è no-op) e `planThinking` (`:270-275`, distinguendo `AUTO` da `STYLE`), testato in `SettingCatalogAndImpostaTest.defaultNoOpThinkingAndChatModel`. |
| **N-4** | **CHIUSO** | Aggiunti **13 nuovi `@Test`** mirati su `EngineConversationCleanup`, `SpendCapCoordinator` + `BudgetLedger`, `AppSettingPorts`, undo Classe B / tetto 3 cambi / sticky card, `voiceUndo` > 5 min e Classe B, `consenso_app` K7 (`sblocca` → `NotAsked`), `come_risponde` (tetto condiviso 1/risposta, DC-18, `togli:`), `servizio = openrouter` a pagamento con `freeOnly = true`, edge case del planner e no-op sui default impliciti. |
| **N-5** | **CHIUSO** | `ImpostaTool.kt:105-113` per `key == "come_risponde"` entra in `ctx.withPersonalityLock` (dentro `ctx.withSettingsLock`), controlla `ctx.personalityChangesInTurn >= PersonalityPolicy.MAX_CHANGES_PER_ANSWER` rifiutando con `AggiornaPersonalitaTool.ONE_PER_ANSWER`, e chiama `ctx.markPersonalityChange()` su `Applied` (`:152`). Verificato l'ordine dei lock su tutto il codebase: `AggiornaPersonalitaTool` acquisisce solo `personalityMutex` (mai `settingsMutex`), `ImpostaTool` acquisisce `settingsMutex` → `personalityMutex`; ordine stretto e aciclico, nessuna inversione AB-BA possibile. |
| **N-6** | **CHIUSO** | `docs/piano-4.0/F20b-report.md:11` corretto: riporta zero import Compose / `engine-ui` / `engine-ai-ui` in `core-assistant/src/main/kotlin`. *(Nota minore non bloccante: la riga 12 dello stesso report cita ancora «il più lungo ne ha 35» da Giro 1, mentre con i 13 nuovi test di `aa0c1f12` il massimo è 40 caratteri, comunque sotto la soglia di 50).* |

---

## 2. Controlli meccanici

| Controllo | Esito | Dettaglio |
|---|---|---|
| `HEAD` e ramo | **PASS** | `aa0c1f12c381229a0a6ea2ddd5866af18566945c` su `f12/20b-comandabile` |
| `git diff --check c1139fbb..aa0c1f12` | **PASS** | Exit 0, output vuoto |
| `git diff --check 5c15c529..aa0c1f12` | **PASS** | Exit 0, output vuoto |
| Sottomodulo `engine/` | **PASS** | Fermo e pulito su `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`v4.0.0-r38`) |
| File protetti invariati | **PASS** | Nessuna modifica a `engine.properties`, `settings.gradle`, `docs/piano-4.0/piano.md`, `AndroidManifest.xml` (zero permessi nuovi) |
| Schemi Room `7.json..15.json` e versione DB | **PASS** | Invariati; `PAMPAI_DB_VERSION = 15` (`PampaiDatabase.kt:521`) |
| Import Compose / `engine-ui` / `engine-ai-ui` in `:core-assistant` | **PASS** | 0 occorrenze in `core-assistant/src/main/kotlin` |
| Nomi nuovi `@Test` < 50 caratteri (`5c15c529..aa0c1f12`) | **PASS** | **75** nuovi `@Test` totali (+13 in `aa0c1f12`), **0** con lunghezza ≥ 50; nome più lungo: `openRouterPaidServiceRefusedWhenFreeOnly` (**40** caratteri, in `SettingCatalogAndImpostaTest.kt`) |

---

## 3. Verifica regressioni sul micro-delta (`c1139fbb..aa0c1f12`)

- **Nessun nuovo bug o regressione rilevata** nei 16 file codice/test/doc toccati dal commit `aa0c1f12` (più il verbale di Giro 1).
- Coerenza delle firme verificata a lettura diretta (`SpendCapCoordinator.setDailyRequestCap` / `SPEND_CAP_ID`, `RuntimeBudgetCoordinator`, `MemoryRepository.ensureOpen`, `AssistantRequest.rewrite`, `AssistantRuntime.sessionConversationId` / `selectSessionConversation`, `SettingsPageRequests.SYSTEM_PREFIX`, `PampaiRoot` filtrato su `Surface.APP`).
- Nessuna inversione di lock (`settingsMutex` → `personalityMutex` → `SettingChangeExecutor.mutex`).
- Confermata la tenuta di tutte le cinture già verificate a Giro 1 (contesti vietati, DC-20, `NEVER_TRUSTED`, oscuramento segreti, fail-safe `SettingChangesStore`, card separate da `MemoryChangesCard`, TTS su `voiceUndo`, precedenza `PampaiFlags.WebSearch`).
