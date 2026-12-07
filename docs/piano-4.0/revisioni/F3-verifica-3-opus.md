# F12.pampai.3 · Verifica finale indipendente (giro 3) — Opus

- **Worktree:** `D:\t3-worktrees\pampai\f12-3` · ramo `f12/3-memoria` · HEAD `4391dc2`, worktree pulito
- **Delta verificato:** `453e333..4391dc2`, cioè il solo commit di codice `4391dc2` (`2026-12-07T07:54:39Z`), 18 file, +806/−179
- **Build root:** `D:/pampai-build/f12-3`
- **Metodo:** ho letto il diff completo e i file toccati (`MemoryVault`, `MemoryJournal`, `MemoryMigrationStartupStep`, `MemoryRepository`, `MemoryRoomSync`, `AssistantEngine`, `ConversationsRepository`, `ResearchProfile`, `ChatViewModel`, `ChatRoute`, `ChatComposer`, `FreshStart`) e le prove nuove; poi ho controllato gli artefatti già prodotti. **Gradle non rilanciato**, nessun sorgente modificato, nessun commit, `local.properties` non letto, nessun subagente.

---

## Verdetto

# ✅ SI UNISCE

**B1 è chiuso.** Dopo «Ricomincia», e su un archivio già migrato, la cassaforte si apre. Restano bloccati, come devono, l'avviso di recupero aperto e l'archivio originario sospetto non ancora migrato.

Anche m1, m2, m4, m5, m6 e m7 risultano chiusi. Nei ritocchi non ho trovato regressioni né inversioni nell'ordine dei lock. Gli artefatti sono integri e aggiornati: **842/842 prove verdi, 0 XML stale**, i due APK con firma v3 valida, schema v8 ed `engine/` intatti.

---

## 1. B1 (R7, guardiano dell'archivio sospetto)

`MemoryVault.archiveDefenseReason(db, recovery, dbDir, archive, alreadyMigrated)` decide in quest'ordine:

1. **Avviso di recupero aperto** (`recovery.notice.value != null`): blocca **sempre**, prima di ogni altra condizione, anche con i segni a 7 e anche su un archivio nuovo. ✅
2. `memories` non vuota: non blocca (comportamento invariato).
3. **Archivio già migrato** (entrambi i segni a 7 per *quell'*archivio): non blocca. I ricordi sono già nel book e la Room vuota non nasconde più niente. È la correzione che avevo suggerito al giro 2. ✅
4. **Archivio nuovo e isolato**: non blocca. Le condizioni sono:
   - archivio diverso da `pampai.db`;
   - uguale a `inUse` letto da `readArchiveState`;
   - assente da `setAside`;
   - nessun file `broken-*` suo (`hasBrokenArchiveFiles(dir, archive)` con filtro per nome).

   La sezione `ai-memory-<archivio>` è vergine, quindi aprirla non mette a rischio niente. ✅
5. In tutti gli altri casi resta la difesa di prima: storia `RESET`/`KEPT_IN_PLACE`/`FRESH_START`, `setAside` non vuoto, oppure qualunque file `broken-*` porta a `BLOCKED_EMPTY_WITH_BROKEN`. ✅

**Coerenza fra i due ingressi:**
- Il guardiano registrato nel costruttore `@Inject` usa `archive ?: PAMPAI_DB_NAME`. È lo stesso valore che riceve `opener(archive)`: in produzione `openLocked` passa `boundArchive ?: archiveProvider()`, cioè `inUse`. Guardiano e sezione aperta si riferiscono quindi sempre allo stesso archivio.
- Il guardiano di `MemoryMigrationStartupStep.attachTo` usa la stessa chiave e lo sostituisce. In più rispetta `pendingMarkClear`: un segno che non si è riuscito a togliere da disco non conta come «già migrato».

**Percorso reale di «Ricomincia»:** `FreshStart.confirm` chiama `recovery.dismiss()` e `reload()`, quindi l'avviso è `null`. `pampai-2.db` è `inUse` e non è in `setAside`, quindi il punto 4 restituisce `null`. La cassaforte si apre sulla sezione `-pampai-2`, il preparatore mette i segni a 7 con «niente da passare» e da lì in poi vale anche il punto 3.

**Prove richieste: tutte presenti, verdi e corrette nel contenuto.**

| Prova | File | Cosa dimostra |
|---|---|---|
| `b1FreshStartOpensOwnVault` | `MemoryVaultFixTest` | Dopo `startFreshArchive`: `opens == 1`, stato `Ready`, segni a 7 su `pampai-2.db`, `repo.add(...) != -1`, segni di `pampai.db` ancora a 0. |
| `b1MigratedResetArchiveOpens` | `MemoryR2VaultTest` | Storia `RESET`, `memories` vuota, book già popolato e segni a 7: la cassaforte va in `Ready` e il ricordo resta visibile. |
| `r7SuspiciousBlocksDirectEnsure` | `MemoryR2VaultTest` | (a) Archivio originario con `broken-*` e segni a 0: `opens == 0` anche passando da `prompt()` e `ensureOpen()`. (b) Avviso `CORRUPTION_SEEN` aperto, archivio `pampai-2.db` e segni a 7: `opens == 0` e stato `Unreadable`. |
| `c5SuspiciousOriginalNoOpen` | `MemoryVaultFixTest` | Sostituisce `c5FreshStartNoOpenNoMark` con la semantica nuova motivata: l'archivio originario sospetto non si apre e non riceve un 7 su una Room con 0 righe. |
| `c5DismissedResetStillBlocks` | `MemoryVaultFixTest` | Invariata: storia `RESET` chiusa, `memories` vuota e segni a 0 continuano a bloccare. |

**B1: ✅ chiuso.**

---

## 2. Ritocchi di `4391dc2`: regressioni e deadlock

**Ordine dei lock**, invariato e mai invertito: `ResearchSources.lock` → `researchBlockMutex` → `MemoryVault.mutex` → `MemoryJournal.mutex`.

### `MemoryVault.withDurableIntent` (`prepareRoom`, `removeIntentOnPrepareFail`, `runReady`)

- Nel ramo `Ready` l'ordine è: `prepareRoom` (Room), poi `applyOnReady` (book), poi `removeIntent`. Tutto avviene sotto `vault.mutex`, senza prendere `journal.mutex` mentre si scrive su Room.
- Se il book fallisce, `invalidateOnWriteFailureLocked` chiude la vista e la porta in `Unreadable`. L'intento resta nel registro e `retryOpen` lo drena. Questo chiude **m1**: il vecchio indice non arriva più al prompt.
- Se `prepareRoom` fallisce con `removeIntentOnPrepareFail` (usato solo da `forgetAll`), l'intento viene tolto e l'errore viene rilanciato. Non viene applicato niente e il fallimento è visibile al chiamante: è accettabile.
- `openedFor != currentArchive` porta a `onAlreadyApplied()`. L'intento resta marcato col vecchio archivio e vale quando quell'archivio si riapre. Questo chiude **m2**: niente revoca applicata al book sbagliato.

### `MemoryJournal.runIfIntentPending`

- Esegue `onUnreadable` (scritture Room) sotto `journal.mutex` solo se l'intento è ancora nel registro e lo stato non è `Ready`.
- `drainCheckOrPublish` pubblica `Ready` sotto lo stesso mutex, quindi il controllo `isReady()` è coerente.
- Se le due strade si sovrappongono, le scritture Room sono revoche idempotenti.
- Nessun percorso tiene una transazione Room e poi chiede `journal.mutex`. Ho verificato tutti gli usi di `withTransaction` fuori da `ConversationsRepository`/`di`: si trovano solo in `BudgetLedger` e nessuno tocca la memoria. **Nessun deadlock.**

### `MemoryRepository`

- `researchBlockMutex` serializza `rememberResearch`, `answer`, `setAppBlocked` e `forgetAndBlockApp`.
- Non è rientrante, ma nessuno di questi metodi richiama un altro metodo protetto dallo stesso mutex. Gli intenti applicati in `openLocked` passano da `MemoryRoomSync`, non dal repository.
- `verifySourcedLiveNoOpen`, dentro `turnPrivacy.commit`, legge solo `vault.state.value` e `aria_grants`/`aria_evidence` sulla stessa connessione. Non chiama mai `ensureOpen`. Se la cassaforte non è `Ready`, fallisce chiuso. Questo chiude **m7**.
- `correct` scrive prima su Room con `updateTextIfActive` (`WHERE forgotten = 0`) e fa rollback (`restoreCorrected`) se il book rifiuta o lancia. Non riattiva mai righe dimenticate.

### `MemoryRoomSync`

- `forgetPendingMatching` controlla le prove vere della proposta, non il grant dell'esclusione.
- `forgetAndBlockApp` blocca prima l'app e poi dimentica i ricordi. È l'ordine corretto, perché nessuna nuova pubblicazione può passare nel mezzo.

### `AssistantEngine`

- `deliverNotices` registra l'outbox subito dopo il book, senza la query di prima. Se la registrazione fallisce, annulla nel book.
- La scrittura sul ramo attivo è transazionale. L'outbox viene pulita solo se gli avvisi sono stati scritti o se il rollback è riuscito.
- Questo chiude **m4** in entrambe le parti, (a) e (b).
- `replayOutboxOnce` usa la nuova variante con controllo del ramo attivo e imposta `outboxReplayed` solo quando tutto è sistemato. Questo chiude **m5**.

### `ChatViewModel`, `ChatRoute` e `ChatComposer`

- `ComposerState` riporta la sorgente ad `app` in `sent()`, `startEditing`, `cancelEditing` e quando il campo si svuota.
- `send` passa `share` solo se il composer contiene ancora testo condiviso.
- `startVoice(hasComposerText)` azzera `draftSource` solo se il campo è vuoto.
- Tutte le scelte sbagliano dalla parte sicura: in caso di dubbio resta `share`, cioè la guardia rimane attiva. Questo chiude **m6**.
- La rigenerazione dopo un'interruzione considera anche `stored.source == "share"` insieme alla prima domanda (`isFirstUserMessage`).

### Schema

Le nuove `@Query` sono `updateTextIfActive` e `invalidatedEvidenceIds`. Non ci sono entità, colonne o migrazioni nuove.

---

## 3. Artefatti sul PC (senza Gradle)

| Controllo | Esito |
|---|---|
| XML `testDebugUnitTest` | **125 file, 842 test, 0 fallite, 0 errori, 0 saltate.**<br>`core-assistant`: 88 file, 630 test (`09:03:26Z`–`09:05:00Z`).<br>`feature-assistant`: 28 file, 142 test (`09:14:09Z`–`09:16:36Z`).<br>`app`: 9 file, 70 test (`09:05:18Z`–`09:05:30Z`).<br>**Stale = 0** rispetto a `4391dc2` (`07:54:39Z`), sia per il timestamp sia per la data di modifica. |
| Suite toccate | `MemoryR2VaultTest` 33/33, `MemoryVaultFixTest` 13/13, `MemoryR2EngineTest` 11/11, `MemoryR2UiTest` 7/7. In ogni suite il numero di `@Test` nel sorgente coincide con quello dell'XML. |
| `app-debug.apk` | 123 797 838 B, SHA-256 `5620DD2E93A3B145…A5DE2F56C2`. Verificato con `apksigner` 37.0.0: **Verifies**, v3 = true, DN `CN=Pampa, O=PampaStore, C=IT`, certificato `825738500ce9…25637e43`. |
| `app-prova.apk` | 17 689 131 B, SHA-256 `79A56714DBEF5A47…DE4130AD`. **Verifies**, v3 = true, stesso firmatario. |
| Schema Room | `PAMPAI_DB_VERSION = 8`. `8.json` ha SHA-256 `80a057a1…71b8db55`, identico ai giri precedenti. |
| `engine/`, `engine.properties`, `core-assistant/schemas` | `git diff 429ead8..4391dc2` vuoto. |

---

## Residui (non bloccanti, per una fase successiva)

- **n1.** La regola dell'«archivio nuovo isolato» (punto 4) non guarda la storia `RESET`/`KEPT_IN_PLACE` del singolo archivio. Il codice attuale non produce più quelle storie: oggi un guasto passa da avviso aperto o `FRESH_START`. Il caso riguarda quindi solo stati lasciati da una PampAI molto vecchia su un archivio diverso da `pampai.db`.
- **m3** (giro 2) **resta aperto**, e il commit non dice di averlo chiuso: un'esclusione per singolo grant su un campo senza famiglia blocca tutte le letture di quella fonte. Oggi non è raggiungibile.
- `removeIntentOnPrepareFail` su `forgetAll`: se Room fallisce, la revoca non viene ricordata per un nuovo tentativo e serve un nuovo tocco della persona. Va bene così perché l'errore è visibile, ma conviene documentarlo nella UI.
