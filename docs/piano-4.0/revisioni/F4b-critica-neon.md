# Revisione critica indipendente — `F12.pampai.4b` («File e chat · Archive»)

- **Revisore:** Critico indipendente 2 (Gemini 4 Neon, `thought_level = xhigh`)
- **Ramo / Worktree:** `f12/4b-file-chat` (`D:\t3-worktrees\pampai\f12-4b`)
- **Delta esaminato:** `065d62c..5c7e657` (commit codice `81ea110`, `15b64d5`, `fb1b80a`; report `5c7e657`)
- **Modalità:** sola lettura del codice reale, dello schema Room, dei test e dei sorgenti Fluid Engine R34 (`31ca700`); nessun altro documento `F4b-critica-*.md` letto; nessun build Gradle eseguito; nessuna modifica ai sorgenti.

---

## Verdetto: **NON SI UNISCE**

L'impianto di base di `F12.pampai.4b` è ben progettato e curato su molti fronti critici (migrazione Room `10 → 11`, `@Upsert` senza `CASCADE` sui turni, istanziazione WorkManager + Hilt + R8 di `AssistFileCleanupWorker`, vincoli `untrustedContract = 1`, `FreeOnlyGuard`, `SpendCapCoordinator`/`SpendFence`, pulizia SEC-35 e integrità di `engine/`). Tuttavia l'analisi riga per riga ha individuato **1 bug Bloccante** (che rompe il percorso principale «Continua in PampAI» su `OPEN_ASSIST_CHAT`), **5 bug Gravi** (navigazione/eliminazione, I/O bloccante sul thread principale, corruzione di `fileTokens` sulle chat `Text`, fallimento ingiustificato su OpenRouter con `freeOnly`, race di riapparizione dopo `forgetApp`), **6 problemi Medi** e **6 rilievi Bassi/Nit**.

**Sintesi per gravità:** 1 Bloccante · 5 Gravi · 6 Medi · 6 Bassi/Nit.

---

## Rilievi numerati per gravità

### Bloccante

#### B1. `OPEN_ASSIST_CHAT` («Continua in PampAI») cancellato sistematicamente quando la rotta attiva è `Routes.Home` (cold start e warm start)
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt:171-192`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt:211-223`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt:466-498`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt:535-556`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistChatLinkViewModel.kt:17-23`
  - `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatUiTest.kt:238-264`
- **Scenario concreto di fallimento:**
  1. L'utente tocca «Continua in PampAI» in Pampa Archive (a PampAI chiusa — cold start su `startDestination = Routes.Home` — oppure aperta sulla Home).
  2. `AssistGateActivity` valida chiamante e `chatId` e apre `MainActivity` con `EXTRA_ASSIST_CHAT` + `EXTRA_ASSIST_APP`, producendo `EntryRequest(assistChatId = id, assistApp = pkg, stamp = S)`.
  3. `PampaiRoot` passa lo stesso `pending` **sia** a `EntryNavigationEffect` (`:183-192`) **sia** a `Home(entry = pending, onConsumed = markConsumed)` (`:214-215`), che monta `EntryRequestEffect` (`:535-556`).
  4. Nello stesso frame di composizione partono entrambi i `LaunchedEffect`:
     - `EntryNavigationEffect` entra nel ramo `chatId != null` (`:476`) e **sospende** su `resolveAssistChat(chatId)` (`:478`), perché `AssistChatLinkViewModel.ready` fa `withContext(Dispatchers.IO)` (`AssistChatLinkViewModel.kt:18`).
     - Subito dopo, sullo stesso thread principale, gira `EntryRequestEffect` (`:535-556`), che **non filtra** le richieste `assistChatId`/`assistApp`: esegue `onCloseDrawer()`, supera senza sospendere i rami `:538-554` e chiama `onConsumed(request)` (`:555`) → `markConsumed(request)` (`consumedStamp = req.stamp` + `onEntryConsumed`).
  5. `pending` diventa immediatamente `null`; la chiave `LaunchedEffect(pending?.stamp)` (`:466`) cambia da `S` a `null` e **cancella** la coroutine di `EntryNavigationEffect` prima che `resolveAssistChat` completi (o prima della ripresa su main).
  6. `EntryNavigationEffect` rilancia `CancellationException` (`:479-480`) e non chiama mai `onOpenFromApps` né `navController.navigate(Routes.FromApps)` / `Routes.assistChat(chatId)`. PampAI resta ferma sulla Home.
- **Perché i test non l'hanno visto:** `AssistFileChatUiTest.openAssistChatEntryRoutes` (`:238-264`) monta solo `EntryNavigationEffect` senza `Home`/`EntryRequestEffect` e usa un `resolveAssistChat` sincrono `{ it == "chatFintaArchive0001" }` che non sospende mai.
- **Direzione di fix:** passare a `Home` solo gli ingressi che competono alla Home (`entry = pending?.takeIf { it.assistChatId == null && it.assistApp == null }`) e aggiungere la stessa guardia in testa a `EntryRequestEffect`; coprire con un test Compose che monti `EntryNavigationEffect` e `EntryRequestEffect` insieme con un `resolveAssistChat` sospeso su `Dispatchers.IO` (o `yield()`).

---

### Grave

#### G1. Doppio `navController.popBackStack()` all'eliminazione di una chat da `AssistFileChatRoute` + eliminazioni cancellabili in `viewModelScope` (K6)
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatRoute.kt:55-66`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatViewModel.kt:89-96, 157-167`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt:241`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsViewModel.kt:111-115, 123-129, 131-142`
- **Scenario concreto di fallimento:**
  1. **Doppio pop:** `AssistFileChatRoute` osserva `LaunchedEffect(state.missing) { if (state.missing) onBack() }` (`:57`) **e** passa `onDelete = { viewModel.delete(onBack) }` (`:63`), dove `onBack` è `{ navController.popBackStack() }` (`PampaiRoot.kt:241`). Quando `delete()` rimuove la riga da Room (`:159`), il `Flow` di `observeChat(chatId)` emette `null` → `state.missing` diventa `true` → `LaunchedEffect` invoca il primo `onBack()` (estrae `AssistFileChat`). Subito dopo, mentre il composable uscente è ancora vivo durante la transizione di `FluidNavHost`, `delete()` imposta `local.deleted = true` (`:161`) e chiama `onDone()` (`:162`) → **secondo `onBack()`**, che estrae anche `FromApps` e butta l'utente direttamente sulla Home (o fuori da «Dalle app»).
  2. **Eliminazione cancellabile (K6):** `AssistFileChatViewModel.delete` (`:158`), `FromAppsViewModel.deleteFileChat` (`:111-115`) e `FromAppsViewModel.clearAll` (`:123-129`) girano in `viewModelScope` senza scope applicativo durevole (`NonCancellable`). Se la chat ha una domanda in corso che tiene `chatQueue.withChat(chatId)` (o se `clearAll` sta eliminando molte chat) e l'utente preme Indietro dopo aver confermato, `viewModelScope` viene cancellato e l'eliminazione di chat e copia file abortisce a metà (in `clearAll()`, `historyStore.clear()` completa mentre `deleteAllChats()` viene interrotta).
- **Direzione di fix:** in `AssistFileChatRoute` affidare il ritorno indietro a un solo canale con guardia idempotente (es. un solo `LaunchedEffect(state.missing)` senza `onDone()` ridondante, o flag `var popped`), ed eseguire `deleteChat`/`deleteAllChats` su uno scope durevole (come `AssistRevocationCoordinator.runDurable`).

#### G2. I/O su disco, `synchronized(this)` e `runBlocking(io)` sul thread principale in `AssistChatStore.mutate` e `AssistChatRepository`
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistChatStore.kt:100-103`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistChatRepository.kt:34-66`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsViewModel.kt:111-142`
- **Scenario concreto di fallimento:**
  - `AssistChatStore.mutate` è una `suspend fun`, ma non fa `withContext(io)`: esegue `synchronized(this) { runBlocking(io) { dao().block() } }` **direttamente sul thread del chiamante** (`:102`).
  - `AssistChatRepository.deleteChat` (`:34-48`) chiama `storage.delete(path)` (che esegue `canonicalFile`, `Files.deleteIfExists` e, in caso di errore, `pending.addPending` → `write` → `synchronized(this)` + `runBlocking(io)`) e poi `store.deleteChatRow(chatId)` (`mutate`) senza mai spostarsi su `Dispatchers.IO`.
  - `FromAppsViewModel.deleteFileChat` (`:111-115`) e `FromAppsViewModel.clearAll` (`:123-129`) lanciano `viewModelScope.launch` su `Dispatchers.Main.immediate` senza `withContext(Dispatchers.IO)` (a differenza di `AssistFileChatViewModel.kt:159`).
  - Risultato: eliminazione file, contesa sul monitor `synchronized(store)` (potenzialmente occupato da una transazione Room o da una scrittura dell'ospite) e `runBlocking` girano **sul Main thread** di Android (violazione StrictMode e rischio ANR reale, specie in `clearAll()` con molte chat).
- **Direzione di fix:** wrappare `AssistChatStore.mutate` in `withContext(io) { synchronized(this) { runBlocking(io) { ... } } }` (o usare un `Mutex`/coda serializzata coerente con le chiamate sincrone dell'ospite su `io`) e spostare `AssistChatRepository.deleteChat` / `deleteAppChats` / `deleteAllChats` su `withContext(Dispatchers.IO)`.

#### G3. `AssistExecutor.correctFileTokens` corrompe `assist_chats.fileTokens` sulle chat in forma `Text` (doppia sottrazione del file)
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:211, 262, 346-353, 364, 369-377`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/files/AiFileModels.kt:188-193`
- **Scenario concreto di fallimento:**
  1. Per una chat in forma `AiAssistFileForm.Text`, `fileChatPlan` (`:346-353, 364`) legge il testo del file dal disco, costruisce `block = turn.file(file.name, content)` e lo concatena dentro `plan.question` (`listOfNotNull(intro, block, turn.user).joinToString("\n\n")`), passato come `input.question` (`:211`).
  2. Dopo la prima risposta riuscita, `ask()` chiama `correctFileTokens(p, result, system, input.question)` (`:262`).
  3. `correctFileTokens` (`:374-376`) calcola:
     ```kotlin
     val rest = (system.length + question.length + history) / AiFileTokens.CharsPerToken
     val corrected = AiFileTokens.corrected(prompt, rest)
     if (corrected > 0) runCatching { parts.chats.setFileTokens(plan.chatId, corrected) }
     ```
  4. Poiché `question.length` **contiene già l'intero testo estratto del file** (`block`), sottrarre `rest` da `prompt` sottrae il file da sé stesso!
  5. Esempio numerico reale: un documento italiano di `24.000` caratteri (~3,4 char/token → ~7.000 token reali) porta `prompt ≈ 7.300`, `rest ≈ (800 + 24.100) / 4 = 6.225`, `corrected = 7.300 - 6.225 = 1.075 > 0`. PampAI sovrascrive `assist_chats.fileTokens` con `1.075` (un settimo del reale!). Da quel momento `AiOrchestrator.historyBudget` sottostima drasticamente il peso del file a ogni turno successivo, rischiando l'overflow della finestra di contesto invece di compattare la storia.
  6. Nota secondaria su `Original`: quando `toolsEnabled = true`, `rest` non include schemi e risultati degli strumenti, sovrastimando `fileTokens`.
- **Perché i test non l'hanno visto:** `F4b-report.md:161-162` segnala esplicitamente che `FakeModel` non restituisce `Usage` nei test, quindi `correctFileTokens` ritorna sempre `null` alla riga `:372` e il percorso non è mai stato esercitato.
- **Direzione di fix:** in `FileChatPlan` tenere separata la lunghezza del testo non-file (`nonFileChars = (intro?.length ?: 0) + turn.user.length`, oppure passare `turn.user` invece di `input.question` quando `file.form == Text`), escludere la correzione se nel turno ci sono state chiamate a strumenti, e aggiungere test unitari con `Usage(promptTokens = ...)` sia per `Original` sia per `Text`.

#### G4. `PampaiAssistFileModels.choose` fallisce con `null` (`not_ready`) su OpenRouter con `freeOnly = true` (o senza `deepModel`/`chatModel` esplicito) nonostante esista un modello gratuito valido
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/PampaiAssistFileModels.kt:67-100`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/ProviderFactory.kt:82-113`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/model/AiModelStyle.kt:304-316`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/settings/AiSettingsStore.kt:115-119, 169-173`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/AiAssistHost.kt:380-389`
- **Scenario concreto di fallimento:**
  - `choose()` (`:78-81`) prova **un solo modello** per ciascun provider verificato: `val model = (current.deepModel(provider) ?: current.chatModel(provider))?.takeIf { it.isNotBlank() } ?: continue`.
  - A differenza di `ProviderFactory.buildReady` (che applica `AiFreeOnly.limit` / `OPENROUTER_FREE_ROUTER` / `OPENROUTER_CHAT_FALLBACK`), su OpenRouter si verificano due casi di fallimento reali:
    1. **OpenRouter verificato con `freeOnly = true` e `deepModel` salvato a pagamento** (scenario normale: l'utente ha configurato un modello deep a pagamento e poi attiva «Solo modelli gratuiti»): `deepModel(OPENROUTER)` è non-nullo e bloccato da `FreeOnly.blocksAttempt`; `choose()` **non ripiega** né su `chatModel(OPENROUTER)` gratuito né su `OPENROUTER_FREE_ROUTER`, e restituisce `null`!
    2. **OpenRouter verificato con impostazioni predefinite** (né `deepModel` né `chatModel` salvati esplicitamente): `AiDefaults.chatModel(ProviderId.OPENROUTER)` è `null` (`AiSettingsStore.kt:172`), quindi `choose()` salta OpenRouter e restituisce `null`.
  - Effetto a catena ancora peggiore: `AssistReadiness` risponde comunque `ReadyState(true)` (perché usa `ProviderFactory`), e in `AiAssistHost.kt:380-389` `capabilities == null` fa ripiegare l'ospite su `AiAssistFileCapabilities.textOnly()`! L'ospite accetta quindi il file in forma `Text`, salva la copia e la riga `assist_chats`, ma poi `AssistExecutor.fileChatPlan` (`:300-306`) chiama `choose()` → `null` → rifiuta **ogni** domanda con `not_ready`.
- **Direzione di fix:** allineare la lista di candidati di `PampaiAssistFileModels.choose` a `ProviderFactory` (provare `deepModel`, poi `chatModel`, e per `OPENROUTER` il fallback gratuito `OPENROUTER_FREE_ROUTER` / `OPENROUTER_CHAT_FALLBACK` rispettando `AiFreeOnly` e `FreeOnlyGuard`), con test dedicati in `PampaiAssistFileModelsTest`.

#### G5. Race di riapparizione dopo `forgetApp` su una `newChat` in volo (`AiAssistHost.commit` vs `AssistRevocationCoordinator`)
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistRevocationCoordinator.kt:75-122`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistChatRepository.kt:50-57`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistChatStore.kt:114-125`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/AiAssistHost.kt:275-279, 655-679, 846-853, 947-962, 977-996`
- **Scenario concreto di fallimento:**
  - `AssistHistoryStore` ha la guardia generazionale K4 (`beginForget`/`endForget`, usata in `AssistRevocationCoordinator.kt:83, 93`), mentre `AssistChatStore` non ha alcuna guardia di revoca.
  - Si consideri una `newChat` con file in volo da `dev.pampa.archive` nel momento in cui ha appena superato `AiAssistHost.runChat:849` ed è entrata in `commit()` (`AiAssistHost.kt:947`), eseguendo `f.storage.keep(kept)` (I/O sincrono su disco):
    1. L'utente preme «Dimentica app» → `AssistRevocationCoordinator.forgetApp("dev.pampa.archive")` chiama `assistHost.forget(pkg)` (`:87`).
    2. `AiAssistHost.forget` (`:275-279`) revoca i consensi e chiama `s.cancel()`, che in `AiAssistHost.kt:664-679` esegue sincronamente `finish()` → `recordChat()` (che cancella la riga `ready = false` perché `executorStarted == false`!) e chiama `s.job?.cancel()` in modo **asincrono** (senza `join()`).
    3. `forgetApp` prosegue a `onForgetChats(pkg)` → `deleteAppChats(pkg)` (`AssistChatRepository.kt:51-57`), che legge `store.chatsOf(pkg)`: la riga `ready = false` è già stata tolta al passo 2, quindi `chatsOf(pkg)` è **vuota** e `deleteAppChats` torna `0` senza attendere `chatQueue.withChat(chatId)`.
    4. `forgetApp` termina con successo.
    5. Intanto `commit()` completa `f.storage.keep(kept)` (che è bloccante, non controlla `isActive`) ed esegue `f.chats.put(base.copy(ready = true, file = file))` (`AiAssistHost.kt:955-956`, costruendo `old ?: AiAssistChatRecord(...)`).
    6. **Risultato:** dopo il completamento di «Dimentica app», ricompaiono nel database e su disco una chat `ready = true` e la copia del file in `kept/` di un'app dimenticata.
- **Direzione di fix:** aggiungere una guardia di revoca/generazione su `AssistChatStore` analoga a K4 di `AssistHistoryStore` (rifiutando `put` per un `owner` revocato finché il consenso non torna `Allowed`, o passando `isAllowed: (String) -> Boolean` e cancellando la copia eventualmente già scritta) e/o sincronizzare `deleteAppChats` rispetto alle sessioni attive; segnalare inoltre al backlog engine un controllo di cancellazione/consenso dentro `AiAssistHost.commit` prima di `f.chats.put`.

---

### Medio

#### M1. `FluidAssistFileModelSwitch` in `AssistFileChatRoute` omette `modelName`, sopprimendo il testo «chiedi da `<app>`»
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatRoute.kt:197-207`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatViewModel.kt:71, 98-106, 117-123`
  - `engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/components/FluidAssistFile.kt:341-363`
  - `docs/piano-4.0/F4b-report.md:153-156`
- **Dettaglio:** `F4b-report.md:153` afferma che `FluidAssistFileModelSwitch` mostra «chiedi da `<app>`» senza `onPickModel`. In realtà, in `FluidAssistFile.kt:347`:
  ```kotlin
  val named = !modelName.isNullOrBlank()
  val hint = if (named && appName != null) ... else null
  ```
  Passando `modelName = null` (il default) e nessuna callback, il componente mostra solo il messaggio generico e **sopprime completamente `hint`** (la riga con `appName`). Poiché `AssistFileChatViewModel` invoca già `models.choose(id)` in `refresh()`, può facilmente esporre `modelName = choice.info?.displayName ?: choice.model` (senza necessariamente abilitare il bottone di cambio modello) così da attivare la variante `named` con il suggerimento «chiedi da `<app>`».

#### M2. Desincronizzazione dello stato della copia scaduta tra `AssistFileCleanup`, `AssistFileChatModels` e `AssistFileChatService`
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistFileCleanup.kt:51-56`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatModels.kt:67-68, 85, 112`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistFileChatService.kt:108-113, 154-158`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:331`
- **Tre scollamenti concreti:**
  1. **Ordine in `AssistFileCleanup.run()` (`:52-53`):** chiama `host().sweepFiles(startup)` **prima** di `storage.retryPendingDeletes()`. Se `sweepFiles` fallisce temporaneamente la cancellazione di un file scaduto (P-15), `AiAssistHost.expire` lascia `filePath != null` e `fileRemovedAtMillis = null` in `assist_chats`; immediatamente dopo `retryPendingDeletes()` elimina il file dal disco e lo rimuove da `assist_pending_deletes`, lasciando `assist_chats` incoerente (`filePath` punta a un file che non esiste più, UI mostra «Copia attiva») fino al giro successivo (24 ore dopo). Invertendo l'ordine (`retryPendingDeletes()` prima di `sweepFiles()`, oppure eseguendo `sweepFiles` dopo `retryPendingDeletes`), `sweepFiles` rileva subito l'assenza del file e aggiorna `assist_chats`.
  2. **UI ignora `fileUntilMillis <= now` (`AssistFileChatModels.kt:67-68, 85, 112`):** la UI decide `fileActive`/`fileExpired` guardando solo `chat.filePath != null` e `fileRemovedAtMillis != null`. Scaduti i 30 giorni ma prima che giri il worker giornaliero, la UI continua a mostrare «Copia attiva» e `FluidAssistFileDisclosure`, mentre `AssistFileChatService.ask()` (`:108`) scarta `current` perché `untilMillis <= now` e manda la domanda senza il file senza mai marcare la copia come rimossa.
  3. **Rinnovo 30 giorni anticipato e `FileExpired` persistente (`AssistFileChatService.kt:112-113`):** `store.renewFileExpiry` viene chiamato **prima** di verificare che esista un modello utilizzabile (`caps == null` in forma `Text` supera `formFor` ma poi `fileChatPlan` lancia `NotReady`) e prima di `executor().execute` (che può rifiutare con `limit_reached` o `not_ready`), rinnovando quindi la scadenza di 30 giorni anche quando il file non è mai stato consegnato ad alcun modello. Inoltre, se il file manca su disco mentre `untilMillis > now`, `fileChatPlan` lancia `FileExpired` (`AssistExecutor.kt:331`), il ViewModel mostra «La copia del file non c'è più: la chat continua senza il file» (`AssistFileChatViewModel.kt:186`), ma `filePath` non viene azzerato: **anche tutte le domande successive continuano a fallire con `FileExpired`** invece di proseguire come testo!

#### M3. Conteggi, sottotitoli, chip filtro e dialoghi di `FromAppsRoute` ignorano `group.chats`
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsRoute.kt:148, 157, 213, 219, 244-247, 288-294, 324`
- **Scenario concreto:** `totalCount` somma solo `it.entries.size` (`:148`). Se l'utente usa solo Pampa Archive (che in `.4b` crea chat dei file e 0 voci singole v3):
  - il sottotitolo di pagina mostra `"Le risposte chieste ad Aria dalle altre app restano qui."` (`:157`) anziché il conteggio reale;
  - i chip filtro (`:213, :219`) mostrano `"Tutte (0)"` e `"Pampa Archive (0)"`;
  - la riga di gruppo (`:245-247`) mostra `"0 voci salvate · 2 chat con un file"`;
  - il dialogo di conferma `Togli app` (`:292`) mostra `"Cancella tutte le 0 voci e le 2 chat dei file..."` e `Svuota tutto` (`:324`) mostra `"Cancella tutte le 0 voci salvate da tutte le app e le chat dei file..."`.
- **Direzione di fix:** calcolare separatamente `entriesCount` e `chatsCount` (e `total = entriesCount + chatsCount` per i chip), omettendo «0 voci salvate» quando `entries.isEmpty()` e adattando sottotitolo e testi dei dialoghi quando ci sono solo chat dei file.

#### M4. Il tocco su «cambia» in `FluidAssistPagesPill` appare come errore rosso «Domanda non riuscita»
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatViewModel.kt:170-172`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatRoute.kt:152-162, 193`
- **Dettaglio:** `explainPages()` scrive un messaggio informativo dentro `local.error` (`:171`), che `AssistFileChatScreen` renderizza come `FluidInlineMessage(title = "Domanda non riuscita", tone = FluidTone.Danger)` (`:154-157`). Toccare «cambia» sulle pagine di un PDF produce quindi un banner rosso d'errore per una domanda che l'utente non ha neppure inviato.
- **Direzione di fix:** separare uno stato `info`/`notice` (`FluidTone.Info`, titolo es. `"Pagine scelte dall'app"`) oppure omettere `onChange` sulla pillola se in PampAI il cambio pagine non è previsto.

#### M5. `AssistExecutor.execute` salta `saveTurn` quando `fileChatPlan` lancia (`NotReady` / `FileExpired` / `FileUnreadable`)
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:146-164`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/AiAssistHost.kt:882, 987-995`
- **Dettaglio:** `val plan = fileChatPlan(call, chat, parts)` è fuori dal `try { ... } finally { saveTurn(...) }`. Per una domanda dall'app, `AiAssistHost` ha già impostato `executorStarted = true` prima di chiamare `executor.execute` (`AiAssistHost.kt:882`): quindi l'ospite incrementa `assist_chats.questions` e aggiorna `lastQuestion`/`lastOutcome` (`:987-995`), mentre `assist_chat_turns` non riceve il turno fallito. Lo stesso vale per un turno da PampAI che fallisce in `fileChatPlan` (es. `FileExpired` o `NotReady`), non salvando traccia dell'esito nel registro turni.
- **Direzione di fix:** spostare `fileChatPlan` dentro il `try` (usando `chat.chatId` in `saveTurn`, che non dipende da `plan`) così da salvare sempre il turno con l'esito reale anche in caso di errore in preparazione.

#### M6. Strumenti accesi in chat fidata (`ToolsCaller`) abilitano `WebTools` (`cerca_web`, `leggi_pagina`) senza conferma di uscita dati
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistFileChatService.kt:118`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistToolTable.kt:35, 59-71`
  - `engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/components/FluidAssistFile.kt:100`
  - `docs/piano-4.0/piano.md:369, 372`
- **Dettaglio:** quando l'utente abilita gli strumenti su una chat fidata, `AssistFileChatService` imposta `tools = AiAssistRequest.ToolsCaller` (`:118`), che in `AssistToolTable.admits` (`:69`) abilita anche `WebTools` (`cerca_web`, `leggi_pagina`, `wikipedia`, `definizione`, `valuta`) senza richiesta di conferma. Tuttavia `FluidAssistToolsNotice` promette esplicitamente all'utente *«prima di fare qualcosa o di mandare dati fuori dal telefono, Aria ti chiede sempre conferma»* (`piano.md:372`). In una chat su un documento privato di Archive (marcato fidato perché locale, ma potenzialmente contenente prompt injection indiretta dentro un PDF scaricato), `cerca_web` e `leggi_pagina` consentono al modello di emettere richieste verso Internet incorporando dati del file nella query o nell'URL senza conferma.
- **Direzione di fix:** in una chat dei file con strumenti accesi, limitare l'esecuzione automatica alle letture locali/dell'app (`ToolsCallerOnly`, o escludere `cerca_web`/`leggi_pagina` finché non è cablata la conferma esplicita per l'uscita dati) oppure allineare chiaramente policy e copy con il piano sicurezza di Archive (D-35–D-38).

---

### Basso / Nit

#### N1. PA-22 su `AssistChatStore.observe*` e verifica di `AssistFileCleanupEntryPoint` in `DataStartupWiringTest`
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistChatStore.kt:166-172`
  - `app/src/test/kotlin/dev/pampa/pampai/startup/DataStartupWiringTest.kt`
- **Dettaglio:** `observeChats`, `observeChat` e `observeTurns` chiamano `dao().observe*()` senza attendere `DataStartup` (`usable()`/`awaitReady`), diversamente da tutti gli altri metodi di `AssistChatStore`. In pratica la UI si monta dopo la partenza di `DataStartup`, ma se `FromAppsViewModel` o `AssistFileChatViewModel` venissero creati durante l'avvio prima della fine di `DataStartup`, aprirebbero il DB in anticipo (altrimenti `survivingDatabaseErrors` lo maschererebbe senza riprendere fino al riavvio). Inoltre `DataStartupWiringTest` verifica `ReminderWorkerEntryPoint` ma non verifica ancora il nuovo `AssistFileCleanupEntryPoint` (oggi sicuro perché `Provider` è pigro e le dipendenze di `AssistFileCleanup` sono pigre, ma utile bloccarlo con un test di regressione).

#### N2. `PampaiAssistFileStorage.inside` (percorso non canonico e directory) e fallback `keep` parziale
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/PampaiAssistFileStorage.kt:62-76, 136-141`
- **Dettaglio:**
  - `inside(path)` verifica il `canonicalFile` (`f`), ma poi restituisce `File(path)` non canonico (`:140`) e non rifiuta directory (es. `kept/` o `tmp/` stesse se passate a `delete`). Restituire `f` (verificando `!f.isDirectory`) elimina la finestra TOCTOU sul path non normalizzato e impedisce di provare a cancellare le cartelle contenitore.
  - In `keep(temp)`, se `copyTo` (`:66`) lancia `IOException` a metà copia (es. disco pieno), `target` parziale resta in `kept/` fino allo `sweepOrphans` dopo 10 minuti: wrappare la copia in `try { ... } catch (e: Throwable) { runCatching { target.delete() }; throw e }` la lascia subito pulita.

#### N3. `PdfBoxAssistPdfPages.keep` non elimina `.part` su `Error` (es. `OutOfMemoryError`)
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/PdfBoxAssistPdfPages.kt:47-82`
- **Dettaglio:** i `catch` coprono `IOException` e `RuntimeException`, ma non `Error` (plausibile con PDF patologici/enormi). Usare un flag `var committed = false` con `finally { if (!committed) runCatching { part.delete() } }` garantisce sempre la rimozione del `.part`.

#### N4. `AssistFileCleanupWorker.doWork` restituisce sempre `Result.success()` anche con pending residui + doppio `sweepFiles(true)` all'avvio
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistFileCleanup.kt:83, 115-125`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/AiAssistHost.kt:132`
- **Dettaglio:**
  - `doWork()` ignora il `Report` restituito da `cleanup.run(false)`: se `report.pendingLeft != 0` (cancellazioni fallite ancora in coda o `-1` per errore), ritorna `Result.success()` rimandando il retry di 24 ore invece di `Result.retry()`.
  - All'avvio, `AssistFileCleanupStartupStep` accede per la prima volta a `hosting.host` dentro `duringStartup`, invocando `AiAssistHost.init` (che chiama `sweepFiles(true)`), e subito dopo `AssistFileCleanup.run(true)` chiama `host().sweepFiles(true)` una seconda volta. Innocuo ma ridondante.

#### N5. Nit UI, stato e commenti
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatRoute.kt:174, 312`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatViewModel.kt:112-123`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistAppsViewModel.kt` / `AssistAppsRoute.kt`
  - `app/src/main/kotlin/dev/pampa/pampai/assist/AssistGateActivity.kt:20, 95`
- **Dettaglio:**
  - `AssistFileChatRoute` usa `KEEP_DAYS = 30` hardcoded (`:312`) nel banner di scadenza invece di `keepDays` proveniente da `host.fileKeepDays` (già letto in `AssistFileChatViewModel.kt:86`).
  - `AssistFileChatViewModel.refresh()` gira solo in `init`: se l'utente va in Impostazioni a cambiare modello/chiave e torna indietro sulla chat ancora in back stack, il banner `FluidAssistFileModelSwitch` e il costo in «Cosa vede Aria» restano stantii fino a un tentativo di invio.
  - `AssistAppsViewModel` / `AssistAppsRoute` (schermata «App che usano PampAI») contano e descrivono ancora solo le voci v3 di `AssistHistoryStore` nei testi di «Togli cronologia» / «Dimentica app» senza citare le chat dei file e le copie (a differenza di `FromAppsRoute`), pur cancellandole correttamente tramite `AssistRevocationCoordinator`.
  - Il commento in `AssistGateActivity.kt:20` afferma *«il registro non legge il database sul filo principale»*, ma `AiAssistChatLink(host).resolve(...)` chiama sincronamente `AssistChatStore.get(chatId)` → `ensureUsable()` (fino a `MAIN_WAIT_MILLIS = 1_500ms`) + `runBlocking(io)` sul thread principale: la query gira su `io`, ma il main thread resta bloccato in attesa.

#### N6. Qualità delle prove e coperture mancanti
- **Dove:**
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistFileContinuationAndExpiryTest.kt:356-363`
  - suite test `core-assistant` e `feature-assistant`
- **Dettaglio:**
  - `pagesKeptForPdfChatAreShown` (`AssistFileContinuationAndExpiryTest.kt:356-363`) è tautologico: scrive `(3, 6, 12)` direttamente nello `store` tramite `k.readyChat(...)` e subito rilegge gli stessi campi dallo `store` senza attraversare né `PdfBoxAssistPdfPages` né la UI.
  - Mancano test mirati sui percorsi che hanno generato i bug principali di questa revisione:
    1. `PampaiRoot` con `EntryNavigationEffect` + `EntryRequestEffect` e `resolveAssistChat` asincrono (B1);
    2. `AssistFileChatRoute` + `AssistFileChatViewModel.delete` su un `NavHost` reale (G1);
    3. `correctFileTokens` con `Usage(promptTokens = ...)` valorizzato su forma `Original` e forma `Text` (G3);
    4. `PampaiAssistFileModels.choose` su OpenRouter con `freeOnly = true` e `deepModel` a pagamento / default non salvato (G4);
    5. `PdfBoxAssistPdfPages` su PDF cifrato con password;
    6. `AssistExecutor` su `untrusted = true` + file `Original` (PDF/foto) e verifica esplicita di `usage_events.callerApp` (non-nullo per turno da app, `null` per turno in PampAI);
    7. Istanziazione reale di `AssistFileCleanupWorker` tramite `ResearchWorkerFactory.createWorkerWithDefaultFallback` (verifica del costruttore pubblico via riflessione).

---

## Verifica per area (cosa funziona bene)

1. **Database Room `v10 → v11` (`AssistChats.kt`, `PampaiDatabase.kt`, `11.json`, `Migration10To11Test`):**
   - `7.json`, `8.json`, `9.json`, `10.json` sono **byte-identici** a `065d62c`.
   - `11.json` è pienamente coerente con le entity (`assist_chats`, `assist_chat_turns`, `assist_pending_deletes`), FK `ON DELETE CASCADE` su `assist_chat_turns.chatId → assist_chats.chatId`, indici `index_assist_chats_owner` e `index_assist_chat_turns_chatId`, colonne `lastRequestId` e metadati futuri per `.4c`/`.19` (`selectedProvider`, `selectedModel`, `toolsEnabled`, `text`, `title`, `source`, `untrusted`), tutti con default validi.
   - `@Upsert` su `assist_chats` esegue `INSERT ... ON CONFLICT DO UPDATE` (non `REPLACE`), preservando correttamente `assist_chat_turns` senza attivare `ON DELETE CASCADE` (verificato sia nell'implementazione sia in `Migration10To11Test`).
   - `Migration10To11Test` è concreto e verifica dati preesistenti v10, schema v11, FK CASCADE reale, `@Upsert` preservazione turni e idempotenza.
2. **Archivio copie file, PdfBox e pulizia (`PampaiAssistFileStorage`, `PdfBoxAssistPdfPages`, `AssistFileCleanup`):**
   - `PampaiAssistFileStorage` confina `delete()` con controllo sul percorso canonico, gestisce correttamente `assist_pending_deletes` + rilancio `IOException` (P-15) e applica `ORPHAN_GRACE_MILLIS` (10 min) su `sweepOrphans` contro race con `keep()`.
   - `PdfBoxAssistPdfPages` inizializza `PDFBoxResourceLoader` una volta sola con double-checked locking, usa `MemoryUsageSetting.setupTempFileOnly()`, valida range 1-based, converte anche `RuntimeException` di PdfBox su PDF corrotti in `IOException`, e salva atomicamente via `.part` → `renameTo`.
   - `AssistFileCleanupStartupStep` (ordine `35` in `DataStartup`, `once = false`) usa `duringStartup` (PA-22) e non blocca mai l'avvio in caso di errore.
   - **WorkManager + Hilt + R8:** in `PampaiApplication`, `ResearchWorkerFactory` restituisce `null` per worker sconosciuti, delegando a `WorkerFactory.createWorkerWithDefaultFallback` che invoca via riflessione il costruttore pubblico `AssistFileCleanupWorker(Context, WorkerParameters)`. Le consumer ProGuard rules di `work-runtime:2.12.0` mantengono sia il nome classe (`-keepnames class * extends androidx.work.ListenableWorker`) sia il costruttore pubblico a due argomenti; le dipendenze arrivano pigramente tramite `AssistFileCleanupEntryPoint` (`EntryPointAccessors`) e `doWork()` rispetta PA-22 (`startup.get().ensureStarted().usable`). Da migliorare solo M2, N2, N3, N4.
3. **Concorrenza, sincronizzazione e revoche (`AssistChatStore`, `AssistChatRepository`, `AssistFileChatService`, `AssistRevocationCoordinator`):**
   - `AssistChatStore` ha un buon protocollo di fusione in `toEntity(old)` (preserva `toolsEnabled`, `selectedModel`, `title`, `source`, `fileTokens`, `untrusted` sticky e `maxOf(questions, old.questions)`).
   - `AssistRevocationCoordinator` esegue correttamente `forgetApp` e `clearAppHistory` su `onForgetChats = { chats.deleteAppChats(pkg) }` senza mai toccare la tabella `conversations` delle chat normali di PampAI.
   - Punti da correggere: G2 (blocking sul main thread in `mutate`/`deleteChat`), G5 (race `newChat` in volo durante `forgetApp`), G1 (durabilità eliminazioni da UI).
4. **Protocollo 4, modelli, budget e sicurezza `untrustedContract = 1`:**
   - `PampaiAssistHost.ASSIST_HOST = 4`, manifest `android:value="4"` verificato da `AssistManifestTest`, `PampaiAssistHosting.kt` cabla `files = AiAssistHostFiles(...)` con `untrustedContract = 1`.
   - Tutte e **7 le promesse** di `untrustedContract = 1` risultano cablate correttamente:
     - **#1:** `AssistCatalog.registry(mounted, call.rules)` filtra il catalogo prima di `TracedTool`, e `AssistToolGuard` riverifica in `prepareToolExecution`.
     - **#2:** `AiAssistWriting.turn(call)` usato senza doppio incorniciamento; su `untrusted = true` `intro` è soppresso e su `Original` il blocco file viene delegato all'orchestratore (`AssistExecutor.kt:344, 363-364`).
     - **#3:** `FluidUntrusted` propagato su tutta la coroutine di `ask()`, sia nei turni dall'app (via `AiAssistHost`) sia nei turni da PampAI (`AssistFileChatService.kt:141-144`).
     - **#4:** `untrusted` è sticky (`old?.untrusted == true || untrusted`) in `AssistChatStore.toEntity`, blocca `setToolsEnabled` a livello DAO (`WHERE untrusted = 0`), forza `tools = ToolsNone` in `AssistFileChatService.kt:118` e blocca lo switch in UI.
     - **#5:** `TracedTool` implementa `AiToolWrapper` e `AssistToolTable.isRead` attraversa la catena con limite `MAX_DEPTH = 8` fail-closed.
     - **#6:** lettura esclusivamente dalla copia locale su disco, `attachmentFallback = { null }`, `prepareToolParts = { emptyList() }`, UI in testo semplice senza link cliccabili né contenuti remoti.
     - **#7:** `Exchange.fence` salvato per turno in `assist_chat_turns` e ricostruito in `<request-fence>` nella cronologia passata a `AiOrchestrator`.
   - **PA-21:** zero memorie personali nel prompt/strumenti, nessuna `afterTurn`, `AssistToolTable` esclude fonti protette e memoria.
   - **PA-06 & AI-06:** `FreeOnlyGuard` applicato in `PampaiAssistFileModels` e `ProviderFactory`; `SpendCapCoordinator`, `RuntimeBudgetCoordinator.foreground` e `SpendFence` attivi; `callerApp = null` per i turni scritti in PampAI (`AssistExecutor.kt:198`).
   - Punti da correggere: G3 (`correctFileTokens` su `Text`), G4 (`choose` su OpenRouter + `freeOnly`), M5 (`saveTurn` saltato), M6 (`WebTools` su chat fidata).
5. **UI 4.0 e navigazione:**
   - Buono l'uso dei componenti Fluid 4.0 (`FluidAssistFileDisclosure`, `FluidAssistPagesPill`, `FluidAssistToolsNotice`, `FluidAssistFileModelSwitch`, `FluidScreen`, `FluidAlert`) e del compositore disabilitato in stato `busy`/`queued` («In coda…»).
   - Punti da correggere: B1 (`OPEN_ASSIST_CHAT` cancellato su Home), G1 (doppio `popBackStack`), M1 (`modelName` omesso in `FluidAssistFileModelSwitch`), M2 (stato copia scaduta), M3 (conteggi/dialoghi `FromAppsRoute`), M4 («cambia» pagine mostrato come errore rosso).

---

## Sezione integrità

Tutti i controlli di integrità richiesti sul delta `065d62c..5c7e657` sono **VERDI**:

- **`engine/` e `engine.properties`:** `git diff 065d62c..HEAD -- engine engine.properties` è **vuoto**; il submodule `engine/` è fermo al commit `31ca700a22961fd754039b8b94b7e4f98695a6f6` (R34), nessuna modifica locale.
- **Schemi Room `7..10.json`:** `git diff 065d62c..HEAD` su `7.json`, `8.json`, `9.json`, `10.json` è **vuoto** (byte-identici a `065d62c`); `11.json` coerente con `PampaiDatabase` versione 11.
- **Nomi dei test (`< 50` caratteri):** tutti i **37 nuovi metodi `@Test`** nei 7 nuovi file di test rispettano il limite (il più lungo è `longPdfPagesThreeToSixSavedWithTurn`, 35 caratteri).
- **SEC-35 (nessun dato sensibile nei log):** nel delta di `src/main` esistono solo due `Log.w` (`AssistFileCleanup.kt:61, 88`), entrambi con il solo `${error::class.java.simpleName}` (nessun nome file, `chatId`, percorso o testo utente); gli override `toString()` di `AssistChatEntity`, `AssistChatTurnEntity` e `PampaiAssistFileModels.Choice` omettono campi sensibili.
- **Segreti / chiavi:** scansione sul delta completa senza alcuna chiave API, token o materiale di firma reale.
