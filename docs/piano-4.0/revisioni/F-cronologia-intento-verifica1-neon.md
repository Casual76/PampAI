# Verifica indipendente 1 (Neon) · F12 Cronologia «solo comandi rapidi» e intento naturale fonti

> **Data:** 14/12/2026
> **Worktree:** `D:\t3-worktrees\pampai\f12-cronologia` (ramo atteso `f12/cronologia-e-intento`, `HEAD` su `origin/f12/cronologia-e-intento`)
> **Delta esaminato:** `4a6c7c11..179cc38e` (2 commit: `8a342858`, `179cc38e`)
> **`HEAD` verificato:** `179cc38eebca4ea9a4c2ccad1d6b94ca37c8f681`
> **Gitlink `engine/`:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`git rev-parse HEAD:engine`)
> **Modalità:** sola lettura su codice e test · **Gradle NV · dispositivo NV**

---

## Verdetto: **DA CORREGGERE**

- **BLOCCANTI:** **0**
- **DA CORREGGERE:** **3**
  - `R-1` · `AssistantEngine.kt:2010-2014` + `AssistantRuntime.kt:241`: `dropAbandonedUtility` e la pulizia all'avvio non includono tra i `keep` la chat di una richiesta già in coda (`pending`) o in avvio (`liveOwner` mentre `isBusy`) prima che `beginTurn` raggiunga `startTurn`.
  - `R-2` · `ConversationsRepository.kt:818-825, 686, 732`: `PampaiSearchIndex` non viene aggiornato quando una chat utility viene promossa da `fail()`/`cancel()` sul 2° turno (chat visibile in cronologia ma non cercabile) né ripulito interamente quando `dropEmptyFailedSiblings()`/`discardVersion()` la riporta a utility.
  - `R-3` · `NaturalSourceIntent.kt:87, 89, 118`: falsi positivi su domande generiche/enciclopediche in 3ª persona (`"Com'è andata la storia del Titanic?"`, `"Come è andata l'economia nel 2025?"`, `"Come va in inglese questa parola?"` → aprono `cv.grades` e innescano `ResearchForeground.select`) e su appunti personali con riferimento temporale (`"ho preso note oggi durante la riunione?"`, `"ho preso delle note ieri su Pampa Notes"` → aprono `cv.notes`).
- **NOTE:** **7** (`N-1`…`N-7`, miglioramenti non bloccanti, buchi minori di copertura e punti preesistenti fuori delta).

L'impianto dei due commit è pulito, ben isolato, privo di migrazioni di schema (Room resta v15), rispettoso di tutti i vincoli meccanici, PA-03, PA-06, `noLikeQueryLeftForMessages`, e della separazione fra `ToolError.code` strutturato e testo italiano in `SourceFailureText`. I 3 rilievi `R-1`…`R-3` sono però difetti logici concreti e facilmente correggibili con modifiche circoscritte prima del merge.

---

## 1. Controlli meccanici

| Controllo | Esito | Evidenza |
|---|---|---|
| `HEAD` esatto e working tree pulito | **OK** | `HEAD` = `179cc38eebca4ea9a4c2ccad1d6b94ca37c8f681` (`origin/f12/cronologia-e-intento`), 2 commit (`8a342858`, `179cc38e`); `git status --short` vuoto prima del verbale. |
| `git diff --check 4a6c7c11..179cc38e` | **OK** | Exit code `0`, output vuoto (0 spazi finali, 0 conflitti). |
| Gitlink `engine/` fermo | **OK** | `git rev-parse HEAD:engine` = `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`. |
| File protetti invariati | **OK** | `git diff --name-only 4a6c7c11..179cc38e -- core-assistant/schemas/ docs/piano-4.0/piano.md docs/piano-4.0/STATO.md app/src/main/AndroidManifest.xml engine.properties settings.gradle` vuoto; `PAMPAI_DB_VERSION = 15` (`PampaiDatabase.kt:521`). |
| `:core-assistant` senza import Compose / `engine-ui` | **OK** | Ricerca su tutto `core-assistant/src`: 0 import di `androidx.compose`, `fluidengine.ui` o `engine-ui`. |
| `AskInput(strictToolExecution = true)` (PA-03) | **OK** | Intatto in tutti e 3 i siti: `AssistExecutor.kt:391`, `AssistantEngine.kt:906`, `AssistantEngine.kt:1722`. |
| PA-06 (`freeOnly`) preservata | **OK** | Nessuna modifica a `FreeOnly.kt`, `ProviderFactory`, `AssistExecutor` o flussi di ammissione/budget. |
| Nessun `LIKE` nelle query SQL | **OK** | `UtilityChats.EPHEMERAL_RUN` usa `instr(COALESCE(r.groupsJson, ''), '"phoneUtility":true') > 0`; nessuna stringa SQL in `PampaiDatabase.kt` o `UtilityChats.kt` contiene `LIKE` (`noLikeQueryLeftForMessages` salvo). |
| Nomi di tutti i nuovi `@Test` `< 50` caratteri | **OK** | Tutti i 30 nuovi `@Test` in `UtilityChatsTest.kt` (9), `UtilityChatsEngineTest.kt` (3), `NaturalSourceIntentTest.kt` (17) e `OrdinaryTurnPrivacyTest.kt` (1, `deniedReadsSpeakItalianWithoutCodes` = 35 car.) sono ≤ 36 caratteri (massimo 36: `attachmentOrMemoryCardMakesItVisible`, `modelTorchTurnSkipsTitleThenPromotes`, `personalNotesAndMusicNotesStayClosed`, `sourceRefusalsAreItalianWithoutCodes`). |

---

## 2. Rilievi classificati

### BLOCCANTI

Nessuno.

---

### DA CORREGGERE

#### `R-1` · `dropAbandonedUtility` e pulizia all'avvio non proteggono una chat utility con richiesta in coda o in avvio prima di `startTurn`

- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:2010-2014`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantRuntime.kt:240-243`
- **Codice attuale (`AssistantEngine.kt:2010-2014`):**
  ```kotlin
  suspend fun dropAbandonedUtility(keep: Long? = null) {
    val open = setOfNotNull(keep, runCatching { runtime.activeConversationId.value }.getOrNull(),
      runCatching { runtime.sessionConversationId.value }.getOrNull())
    runCatching { conversations.deleteAbandonedUtilityChats(open) }.getOrDefault(emptyList()).forEach { forget(it) }
  }
  ```
- **Perché è da correggere:**
  - Supponiamo che l'utente sia in una chat utility `U` (turno 1 = timer concluso `DONE`, `local`) e invii un turno 2 sostanziale (es. *"e spiegami perché la pasta scuoce"* o *"e allungalo di 5 minuti"*).
  - `AssistantRuntime.enqueue` (`AssistantRuntime.kt:329-341`) accoda `pending` (`conversationId = U`), imposta `liveOwner = LiveOwner(Surface.APP, U)` e `stateFlow = Working(...)` (`isBusy == true`), e avvia `AssistantForegroundService` in modo asincrono. Prima che `AssistantEngine.beginTurn` (`AssistantEngine.kt:507-526`) arrivi a `conversations.startTurn(U, ...)` (dopo avvio service, `preflight` con eventuale rilettura/helper immagini e `replayOutboxOnce`), in Room **non esiste ancora** la riga `PENDING` del turno 2: `UtilityChats.ABANDONED_UTILITY` per `U` è quindi ancora **`true`**.
  - Se in quella finestra l'utente apre un'altra chat o tocca «Nuova chat», `ChatViewModel.leaveCurrent()` (`ChatViewModel.kt:1698-1708`) intenzionalmente **non** cancella il lavoro in corso perché `U.temporary == false` (*«Il lavoro in corso invece continua, come per 'Nuova chat'»*, `ChatViewModel.kt:1600-1602`). Subito dopo `newConversation()` (`:1568-1569`) / `openConversation()` (`:1610-1612`) sposta `activeConversationId` su `null` o sull'altra chat e chiama `engine.dropTemporary()` → `dropAbandonedUtility()`.
  - Poiché `open` non include `runtime.liveOwner.value.conversationId` (quando `isBusy`) né `pending?.request?.conversationId`, `deleteAbandonedUtilityChats(open)` ricontrolla `isAbandonedUtility(U)` (vero!), **cancella `U` da Room** e la dimentica in `engine`.
  - Un istante dopo `AssistantEngine.beginTurn` (`:509`) vede `conversations.conversation(U) == null` e crea silenziosamente una conversazione nuova **senza il turno 1** (perdendo il contesto del turno precedente).
- **Correzione proposta:**
  - Esporre su `AssistantRuntime` un metodo sincronizzato sotto `lock`:
    ```kotlin
    internal fun protectedConversationIds(): Set<Long> = synchronized(lock) {
      setOfNotNull(
        activeConversation.value,
        sessionConversation.value,
        pending?.request?.conversationId,
        liveOwnerFlow.value.conversationId.takeIf { stateFlow.value.isBusy },
      )
    }
    ```
  - Usarlo sia in `AssistantEngine.dropAbandonedUtility` (`val open = runCatching { runtime.protectedConversationIds() }.getOrDefault(emptySet()) + setOfNotNull(keep)`) sia in `AssistantRuntime.init` (`:241`).
  - Aggiungere un test che verifichi che una chat utility con richiesta accodata/in volo (`liveOwner` occupato o `pending`) non viene cancellata da `dropAbandonedUtility`.

---

#### `R-2` · `PampaiSearchIndex` resta disallineato su promozione da `fail()`/`cancel()` sul 2° turno e su retrocessione da `dropEmptyFailedSiblings()`/`discardVersion()`

- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/ConversationsRepository.kt:818-825` (`fail`, `cancel`, `failStale`), `:686` (`discardVersion`), `:732` (`dropEmptyFailedSiblings`), `:907-912` (`insertIndexed`).
- **Perché è da correggere:**
  1. **Promozione da `fail()` o `cancel()` sul 2° turno (impatto visibile all'utente):**
     - Chat utility `cid` (turno 1 = timer `DONE`/`local`, 0 documenti nell'indice).
     - L'utente invia il turno 2 (*"spiegami la fotosintesi"*): `startTurn` (`:617`) accoda `index { indexMessage(user2) }`. Mentre `assistant2` è `PENDING`, `UTILITY_ONLY` (`UtilityChats.kt:91`) ignora le risposte `PENDING`/`STREAMING`, quindi `isUtilityOnly(cid)` resta `true` e `PampaiSearchIndex.reindexMessage(user2)` (`PampaiSearchIndex.kt:382`) **non indicizza `user2`** (0 documenti).
     - Il turno 2 fallisce (rete/limite → `conversations.fail(assistant2, ...)` + `addFailedRun(..., outcome = "failed")`) oppure viene fermato (`conversations.cancel(assistant2, partial)` + `addFailedRun(..., outcome = "cancelled")`).
     - Adesso `assistant2.status` è `FAILED`/`CANCELLED` → `isUtilityOnly(cid)` diventa subito **`false`**, la chat entra in cronologia (`observeConversations`, `latest`, `countSearchable = 3`: `user1`, `assistant1`, `user2`), ma né `fail()`, né `cancel()`, né `insertIndexed` (`:911`, che filtra solo `outcome in PRIVATE_OUTCOMES || utility`) notificano l'indice.
     - Risultato: la chat ora visibile in cronologia **non compare in nessuna ricerca** (né cercando `"fotosintesi"` né cercando `"timer"`) fino a un riavvio dell'app con `syncAll`.
  2. **Retrocessione a utility da `dropEmptyFailedSiblings()` o `discardVersion()`:**
     - Se una chat aveva turno 1 utility + turno 2 `FAILED` senza testo (quindi visibile e indicizzata) e «Riprova» (`Regenerate`) riesce come turno utility, `AssistantEngine` esegue `commitTurn` (`:489`) *prima* di `pruneFailedAttempts` (`:492`). Al momento di `addRun`, il fratello `FAILED` esiste ancora, quindi `isUtilityOnly` è `false` e la chat viene indicizzata; poi `dropEmptyFailedSiblings` (`:732`) elimina il fratello `FAILED` (facendo tornare `isUtilityOnly == true`) ma chiama solo `removeMessages(conversationId, removed)` lasciando i messaggi utility orfani nell'indice. Lo stesso accade in `discardVersion` (`:686`) se si scarta una versione che aveva un allegato.
     - `conversationsQuery` (`PampaiSearchIndex.kt:485`) ricontrolla comunque `isUtilityOnly`, quindi non ci sono risultati spuri in UI, ma il testo della chat utility resta persistito nell'indice e `backend.count() != countSearchable()` forza un rebuild integrale al `syncAll` successivo.
- **Correzione proposta:**
  - In `ConversationsRepository.fail` (`:818`) e `cancel` (`:821`), chiamare `index { indexMessage(messageId) }` dopo la scrittura DAO (`PampaiSearchIndex.reindexMessage:389-394` rileva già che i messaggi `DONE` precedenti mancano da `indexed` e promuove automaticamente a `reindexConversation(conversationId)`).
  - In `dropEmptyFailedSiblings` (`:732`) e `discardVersion` (`:686`), dopo la transazione controllare `conversationDao.isUtilityOnly(conversationId)`: se vero, chiamare `index { removeConversation(conversationId) }` invece di `removeMessages`.
  - Aggiungere 2 test in `UtilityChatsTest.kt`: (1) chat utility + 2° turno che fallisce/annulla → entra in cronologia e `found(...)` trova sia il 1° sia il 2° turno; (2) chat utility + 2° turno fallito vuoto + rigenera utility + `dropEmptyFailedSiblings` → `indexedMessages(cid).isEmpty()`.

---

#### `R-3` · `NaturalSourceIntent`: falsi positivi su domande generiche in 3ª persona (`cv.grades`) e su appunti personali con avverbio di tempo (`cv.notes`)

- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/research/NaturalSourceIntent.kt:87, 89, 118`
- **Codice attuale:**
  ```kotlin
  // Riga 87 (cv.grades):
  Rule(listOf("cv.grades"), "${LEAD}(?:come|com')\\s*(?:sono|son|[eè]|e')\\s+andat[oaie]\\s+(?:(?:in|a|al|alla|all'|nel|nella|nell'|la|il|l'|le|i)\\s*)(?:$SUBJECT)$E"),
  // Riga 89 (cv.grades):
  Rule(listOf("cv.grades"), "${LEAD}(?:come|com')\\s*(?:vado|sto andando|sto|va|vanno|stanno andando|me la cavo|me la sto cavando)\\s+(?:in|a)\\s+(?:$SUBJECT)$E"),
  // Riga 118 (cv.notes):
  Rule(listOf("cv.notes"), "${LEAD}(?:ho|abbiamo)\\s+(?:mai\\s+|gi[aà]\\s+|ancora\\s+)?(?:preso|ricevuto|avuto|beccato|rimediato)\\s+(?:una\\s+nota|(?:(?:delle|altre|nuove|qualche|\\d+)\\s+)?note)(?:\\s+disciplinar\\p{L}*)?(?:\\s*$|.*$S(?:$TIME|$SCHOOL|disciplinar\\p{L}*|$SUBJECT|quest'anno)$E)"),
  ```
- **Perché è da correggere:**
  1. **Riga 87 (`cv.grades`) — 3ª persona + articoli determinativi + `$SUBJECT` senza ancora di fine frase:**
     - `$SUBJECT` include parole d'uso quotidiano (`storia`, `economia`, `musica`, `arte`, `diritto`, `fisica`, `filosofia`, `letteratura`, `tecnologia`, `meccanica`, `sistemi`, `inglese`, `italiano`, `spagnolo`, ...).
     - Combinando `[eè]|e'` con `la|il|l'|le|i` e `containsMatchIn` senza `$`, scattano su `cv.grades` domande completamente enciclopediche/generiche:
       - `"Com'è andata la storia del Titanic?"` → `cv.grades`
       - `"Come è andata la storia tra Italia e Francia?"` → `cv.grades`
       - `"Come è andata l'economia nel 2025?"` → `cv.grades`
       - `"Com'è andata la musica negli anni 80?"` → `cv.grades`
       - `"Com'è andata l'arte rinascimentale?"` → `cv.grades`
       - `"Come è andato il diritto romano?"` → `cv.grades`
     - La 3ª persona per un compito/verifica (*"com'è andata la verifica di storia?"*) è **già** coperta separatamente dalla riga 88 (`$TASK|esame|...`): su riga 87 servono solo la 1ª persona (`sono|son`) e le preposizioni (`in|a|nel|nella|nell'`).
  2. **Riga 89 (`cv.grades`) — 3ª persona (`va|vanno|stanno andando`) + `in|a $SUBJECT` senza ancora di fine frase:**
     - Scattano su `cv.grades` domande generiche o linguistiche:
       - `"Come va in inglese questa parola?"` → `cv.grades`
       - `"Come va in spagnolo il verbo ser?"` → `cv.grades`
       - `"Come va in fisica un pendolo?"` → `cv.grades`
       - `"Come vanno in economia i mercati oggi?"` → `cv.grades`
     - **Impatto concreto:** quando `ResearchQuestionPlanner.sourceQuery` restituisce `["cv.grades"]`, `AssistantEngine.answerResearch` (`AssistantEngine.kt:581`) chiama `research.select(question)`: se ClasseViva è collegata, il turno viene **dirottato su un `LOOKUP` privato dei voti scolastici** (e/o inietta il profilo privato `cv.grades`), invece di rispondere come domanda generale!
  3. **Riga 118 (`cv.notes`) — `.*$S(?:$TIME)$E` aggira la guardia sugli appunti personali:**
     - `NaturalSourceIntentTest.personalNotesAndMusicNotesStayClosed` (`:87`) verifica che `"ho preso note durante la riunione?"` resti chiuso, ma basta aggiungere un qualsiasi riferimento di tempo (`$TIME`) ovunque nella frase per farlo scattare su `cv.notes` (note disciplinari ClasseViva):
       - `"ho preso note oggi durante la riunione?"` → `cv.notes`
       - `"abbiamo preso note durante la riunione di ieri?"` → `cv.notes`
       - `"ho preso delle note ieri su Pampa Notes"` → `cv.notes`
- **Correzione proposta:**
  - **Riga 87:** restringere alla 1ª persona (`sono|son`) con preposizione (`in|a|nel|nella|nell'`), senza articoli nudi `la|il|l'|le|i`, e ancorare la coda (`(?:\\s+(?:(?:per|di|in)\\s+)?(?:$TIME|quest'anno|a scuola|nell'ultima\\s+(?:$TASK)))?\\s*$`, oppure coda controllata).
  - **Riga 89:** rimuovere la 3ª persona (`va|vanno|stanno andando`), mantenendo la 1ª persona (`vado|sto andando|sto|me la cavo|me la sto cavando`) con coda ancorata (`(?:\\s+(?:$TIME|quest'anno|a scuola))?\\s*$`).
  - **Riga 118:** sostituire il `.*` permissivo prima di `$TIME` con complementi diretti subito dopo `note`/`una nota` (es. `(?:\\s+(?:(?:di|in|a|per|con|da)\\s+)?(?:$TIME|$SCHOOL|disciplinar\\p{L}*|$SUBJECT|quest'anno|sul registro|nel registro)){0,2}\\s*$`), così `"ho preso note?"`, `"ho preso una nota in matematica ieri?"` e `"ho preso note oggi?"` continuano a funzionare, mentre `"ho preso note oggi durante la riunione?"` e `"ho preso delle note ieri su Pampa Notes"` restano chiusi.
  - Aggiungere tutti i controesempi in `NaturalSourceIntentTest.kt`.

---

### NOTE (non bloccanti)

1. **`N-1` · `ConversationsRepository.phoneUtilityTurn` (`ConversationsRepository.kt:899-900`) — Unione `traces + log.tools` ed esito strumenti:**
   - `phoneUtilityTurn` usa `if (traces.isNotEmpty()) traces.map { it.name } else log.tools.map { it.name }`, a differenza di `AssistantEngine.readsExternal` (`:1037-1040`) che considera l'unione di `traces` e `log.tools`. Se un turno chiamasse `torcia` (in `traces`) più uno strumento sostanziale rifiutato prima di `TracedTool` (presente solo in `log.tools`), il ramo `else` lo ignorerebbe; usare `(traces.map { it.name } + log.tools.map { it.name }).distinct()` è strettamente più robusto.
   - Inoltre `phoneUtilityTurn` non controlla `traces.all { it.ok }`: se un tool effimero fallisce con `ToolOutput.error` (es. fotocamera occupata o permesso mancante) e il modello risponde spiegando come risolvere (`outcome = "ok"`), la chat viene comunque marcata `phoneUtility = true`. Scelta difendibile ma da tenere presente.
2. **`N-2` · Verifica catalogo `UtilityChats.EPHEMERAL_PHONE_TOOLS` (`UtilityChats.kt:38-49`):**
   - Tutti e **19/19** nomi corrispondono esattamente ai nomi reali registrati nei sorgenti (`ClockTools.kt`, `SystemTools.kt`, `OpenTools.kt`, `InfoTools.kt`, `MusicTools.kt`, `NotificationTools.kt`): zero refusi, nessuno strumento di scrittura/contenuto importante incluso per errore (promemoria, calendario, contatti, mail, notifiche lette, `cerca_web`, `ricorda`, `musica_riproduci`, `musica_salva`, `musica_adesso`, `calcola`, `posizione`, schermo sono tutti fuori). Non esiste uno strumento `ora_e_data` (ora/data sono nel prompt di sistema e in `QuickCommands`).
   - Unico strumento effimero da valutare eventualmente: `musica_apri` (`MusicTools.kt:321`, equivalente ad `apri_app("fluidify")`), oggi fuori dall'insieme.
3. **`N-3` · Overlay (`SessionController.kt:193`, `PampaiSession.kt:122`) e ordine di `dropTemporary` in `ChatViewModel.kt:1568-1569, 1610-1612`:**
   - Le chat utility lasciate nell'overlay dopo la finestra di 2 minuti (`SessionController.onShow`) non vengono cancellate subito perché `onSessionClosed` chiama solo `engine.closeConversation(id)`: restano invisibili ovunque e vengono pulite alla prima navigazione nell'app o al riavvio (`AssistantRuntime.init`). Innocuo.
   - In `ChatViewModel.newConversation()` (`:1568-1569`) e `openConversation()` (`:1610-1612`), `dropTemporary()` viene lanciato prima di `runtime.selectConversation(...)`: su Android regge perché `deleteTemporary` sospende su Room IO prima che `dropAbandonedUtility` legga `activeConversationId`, ma è fragile in caso di apertura di una chat utility (es. da notifica) o sotto dispatcher immediati di test.
4. **`N-4` · `MessageDao.countAnswers` (`PampaiDatabase.kt:315-319`) e crash-window outbox memoria (`AssistantEngine.kt:1889-1910`):**
   - `countAnswers` (usato solo per la soglia del suggerimento del modello) non applica `NOT UTILITY_ONLY`: differenza trascurabile.
   - In caso remoto di kill del processo tra `memory.recordOutbox` e `appendMemoryNoticesIfOnActivePath` su una chat utility (es. sveglia con un fatto estratto in dopo-turno), al riavvio `AssistantRuntime.init` può cancellare la chat prima che `replayOutboxOnce` giri; il successivo replay trova il messaggio assente ed esegue il rollback coerente nel book (C8/R9 salva).
5. **`N-5` · Copertura naturale e piccoli casi limite residui in `NaturalSourceIntent.kt`:**
   - **Mancati colpi minori:** `"che media ho a scuola?"` e `"qual è la mia media a scuola?"` (e combinazioni materia + periodo come `"che media ho in matematica nel primo quadrimestre?"` / `"che media ho in matematica quest'anno?"`) restituiscono `null` perché le regole 91–93 terminano con `\s*$` senza `a scuola` e alternano materia `|` periodo; `"quando sono le prossime verifiche?"` / `"quando ho i prossimi compiti?"` non corrisponde perché riga 81 usa `prossim[ao]` (solo singolare); `"cosa ha spiegato oggi la prof di storia?"` e `"cosa ha assegnato il prof?"` non corrispondono a righe 83/104; `"qual è il mio artista più ascoltato?"` non corrisponde (anche nei `nouns` di `ResearchQuestionPlanner.kt:48` c'è solo il plurale `artisti`).
   - **Casi permissivi minori:** `$ANCHORED` (`.*$S(?:$TIME)`) su righe 80 e 88 lascia passare `"ho una verifica da fare oggi sulla macchina"` / `"com'è andato l'esame della patente oggi?"`; riga 121 senza `\s*$` lascia passare `"quante note ho preso durante la riunione?"`; riga 132 usa `.take(MAX_SENTENCES)` invece di scartare un incollato con `> 3` frasi come dichiarato dal KDoc alla riga 29.
6. **`N-6` · `ResearchQuestionPlanner.refusal` (`ResearchQuestionPlanner.kt:19-32`):**
   - A differenza di `NaturalSourceIntent.kt:130`, `refusal()` non normalizza gli apostrofi tipografici (`’` → `'`), quindi `"don’t use private data: che media ho?"` con apostrofo curvo non attiva `don't`. Inoltre un rifiuto come `"non usare i miei dati scolastici"` non include `"scolastici"` tra i sinonimi del dominio `cv`.
7. **`N-7` · Altri punti preesistenti (fuori delta) con codici tecnici:**
   - `SourceFailureText.kt` + `SourceBridgePolicy.kt:65` + `TurnPrivacy.kt:117` coprono integralmente tutti i rifiuti esposti al modello (inclusi i codici non mappati di `ResearchUnavailable`, coperti da `GENERIC`, mantenendo `ToolError.code` invariato per tutti i test di sicurezza).
   - Fuori dal canale `sourceFailure` restano due punti preesistenti: `SignedPlaylistReader.kt:28` (`"Rilettura playlist non verificata: $code"`, visibile in `ToolResultCards.kt:87` e `ReceiptActions.kt:51`) e `RunSteps.kt:83` (`"errore: $it"` su `RunEntity.error`, che da `AssistantEngine.kt:1173, 1240` può contenere `"TURN_PRIVACY_INVALIDATED"` o `ResearchUnavailable.code` quando l'utente espande i passi).

---

## 3. Audit per commit

### 3.1 Commit 1 (`8a342858`) — Chat «solo comandi rapidi» fuori dalla cronologia (Room v15)

- **Predicato SQL (`UtilityChats.kt:72-97`):** **OK.**
  - Parentesi bilanciate in `EPHEMERAL_RUN`, `UTILITY_ONLY` e `ABANDONED_UTILITY`; nessuna clausola `LIKE`; logica a tre valori SQLite sicura su tutti i campi nullabili (`COALESCE(r.groupsJson, '')`, `x.memoryNoticesJson IS NOT NULL AND x.memoryNoticesJson NOT IN ('', '[]')`, `c.forkedFromId IS NULL AND c.forkedFromTitle IS NULL`).
  - Confermato in `DatabaseModule.kt:78` che il `Json` iniettato usa `Json { ignoreUnknownKeys = true; encodeDefaults = true }` senza `prettyPrint`, quindi `"phoneUtility":true` è sempre serializzato senza spazi e non può comparire per caso dentro stringhe JSON di errore (dove le virgolette sono escapate `\"`). `keepDayLimits` (`ConversationsRepository.kt:753-755`) decodifica e ricodifica `GroupsJson`, preservando `phoneUtility`.
  - Versioni/rami (`Edit`/`Regenerate`): poiché `UTILITY_ONLY` ispeziona tutti i messaggi della conversazione, la presenza di un qualunque turno sostanziale, fallito, annullato, con allegato o con card memoria su qualsiasi ramo mantiene la chat visibile (nessuna perdita di dati).
  - Tutte le query di `ConversationDao` e `MessageDao.countSearchable` usano l'alias `c` coerente con `UtilityChats.UTILITY_ONLY` / `ABANDONED_UTILITY`; `observeConversations()` applica `.distinctUntilChanged()` (`ConversationsRepository.kt:469`) evitando emissioni ridondanti durante lo streaming.
- **Strumenti effimeri (`UtilityChats.EPHEMERAL_PHONE_TOOLS`):** **OK** (con `N-1`, `N-2`). 19/19 nomi verificati contro i sorgenti reali; `answerLocally` usa `LOCAL_OUTCOME` solo da `runQuick` (il kill switch usa `STOPPED_OUTCOME`, che resta visibile).
- **Promozione, auto-titolo e reindicizzazione (`AssistantEngine.kt:1144-1154`, `1363-1367`, `PampaiSearchIndex.kt`):** **DA CORREGGERE (`R-2`).**
  - Transazione atomica in `answerLocally` (`conversations.atomically`) e in `commitTurn` (`DurableFoundation.withLocalTransaction` / `withTurnPrivacy` → `db.withTransaction`): nessun lampeggio in cronologia sul 1° turno utility.
  - Auto-titolo verificato end-to-end: sul 1° turno utility `autoTitle` viene saltato (`autoTitled` resta `false`); al 2° turno sostanziale `isUtilityOnly` diventa `false` e `autoTitle` parte usando domanda e risposta del 2° turno (`UtilityChatsEngineTest.modelTorchTurnSkipsTitleThenPromotes`); se il 2° turno è privato (`turnPrivacy.privateTurn`), `autoTitle` resta bloccato (privacy preservata).
  - Su promozione da turno concluso `DONE`, `setPinned(true)` e `appendMemoryNotices*`, la reindicizzazione dell'intera chat (primo turno compreso) funziona; manca però l'aggiornamento su `fail()`/`cancel()` e la pulizia completa su retrocessione da `dropEmptyFailedSiblings()`/`discardVersion()` (`R-2`).
- **Pulizia e protezione dei `keep` IDs (`ConversationsRepository.kt:1328-1397`, `AssistantEngine.kt:1999-2014`, `AssistantRuntime.kt:236-244`):** **DA CORREGGERE (`R-1`).**
  - La ricontrollabilità dentro transazione (`delete(id, guard = { conversationDao.isAbandonedUtility(id) })`) protegge bene contro chat appena create (0 `ASSISTANT DONE`), turni `PENDING`/`STREAMING` già su disco, chat promosse durante la pulizia, chat fissate, rami, temporanee e chat con allegati/memorie.
  - Manca però la protezione della chat utility con richiesta accodata o in avvio (`pending` / `liveOwner` mentre `isBusy`) prima che `startTurn` scriva la riga `PENDING` (`R-1`).
- **Altri lettori di conversazioni:** verificati `HistoryViewModel` (`observeConversations`, `deleteAll` che dimentica anche `utilityChatIds()`), `ChatViewModel.lastChatId` e `openLast()` (entrambi su `observeConversations()`), `PampaiSearchIndex.rebuild` (`searchableIds`) e `countSearchable`. Tutto coerente (con `N-3`, `N-4`).

### 3.2 Commit 2 (`179cc38e`) — `NaturalSourceIntent` + `SourceFailureText`

- **Ordine di sicurezza, `onlyProvidedContent`, rifiuti espliciti e comandi d'azione (`ResearchQuestionPlanner.kt:17-46`):** **OK** (con `N-6`).
  - `refusal(question)` (con `onlyProvidedContent` al suo interno) è sempre valutato prima di `inferredQuery` e `NaturalSourceIntent`, e filtra i domini rifiutati anche in frasi composte (`policy.all` → `null`, `policy.domains` → strip per dominio).
  - I comandi d'azione (`apri`, `riproduci`, `metti`, `play`, `crea`, `elimina`, ...) restano `null` sia al filtro iniziale di `inferredQuery` (`:45`) sia per l'ancoraggio `^LEAD` di `NaturalSourceIntent`.
  - Testo multi-riga (`\n`), virgolette (`"«»“”„`), testo `> 200` caratteri e parole metalinguistiche (`META`) sono bloccati in ingresso da `NaturalSourceIntent.fields`.
- **Precisione e copertura naturale (`NaturalSourceIntent.kt`):** **DA CORREGGERE (`R-3`).**
  - Tutte le frasi reali segnalate nel brief (*"ho verifiche domani?"*, *"come sono andato in matematica?"*, *"che orario ho domani?"*, *"che materie ho domani?"*, *"quante assenze ho fatto?"*, *"ci sono circolari nuove?"*, *"che media ho in fisica?"*, *"ho compiti per lunedì?"*, *"cosa abbiamo fatto oggi in storia?"*, *"ho preso note?"* e ascolti Fluidify) aprono esattamente le aree `cv.*` / `fluidify.*` attese da `ResearchReadPolicy` (`ResearchTransport.kt:65-69, 95`) e `ResearchQuestionPlanner.pertinent` (`:91-92`).
  - Le regole 87, 89 (`cv.grades`) e 118 (`cv.notes`) introducono però i falsi positivi concreti descritti in `R-3`, che vanno chiusi prima del merge.
- **`SourceFailureText.kt` / `SourceBridgePolicy.kt` / `TurnPrivacy.kt`:** **OK** (con `N-7`).
  - Tutti i rifiuti che passano da `sourceFailure` (inclusi `TurnPrivacy.denied` e il `catch (e: ResearchUnavailable)` a `TurnPrivacy.kt:110-113`) espongono al modello e alla chat frasi italiane chiare e azionabili senza alcun codice ALL_CAPS o snake_case, lasciando intatto `ToolError.code` (verificato staticamente che tutti i test esistenti su `TURN_READ_CONTEXT_REQUIRED`, `PERSONAL_SOURCE_INTENT_REQUIRED`, `UNBOUND_SOURCE_JOB`, `SOURCE_AUTHORITY_MISMATCH`, `account_mismatch` ispezionano `.result?.error?.code` e restano compatibili).

---

## 4. Azioni richieste prima del merge

1. **Chiudere `R-1`:** aggiungere `AssistantRuntime.protectedConversationIds()` (sotto `lock`, includendo `pending?.request?.conversationId` e `liveOwnerFlow.value.conversationId.takeIf { stateFlow.value.isBusy }`) e usarlo in `AssistantEngine.dropAbandonedUtility` e `AssistantRuntime.init`, con relativo test.
2. **Chiudere `R-2`:** chiamare `index { indexMessage(messageId) }` in `ConversationsRepository.fail` e `cancel`, e `index { removeConversation(conversationId) }` in `dropEmptyFailedSiblings` / `discardVersion` se la chat è tornata `isUtilityOnly`, con 2 nuovi test in `UtilityChatsTest.kt`.
3. **Chiudere `R-3`:** restringere le regole 87 e 89 di `NaturalSourceIntent.kt` alla 1ª persona con coda ancorata e stringere la coda della riga 118 per non scattare su appunti personali con avverbi di tempo (`"ho preso note oggi durante la riunione?"`, `"ho preso delle note ieri su Pampa Notes"`), aggiungendo tutti i controesempi in `NaturalSourceIntentTest.kt`.
4. *(Facoltativo)* Applicare `N-1` (unione `traces + log.tools` in `phoneUtilityTurn`), `N-5` (`a scuola` e materia+periodo sulle medie, `prossim[aeio]` su riga 81) e `N-6` (normalizzazione apostrofo curvo in `ResearchQuestionPlanner.refusal`).
