# Brief di implementazione · F12.pampai.4c («La tastiera: chat di testo, scrittura, dettatura»)

- **Sottofase:** `F12.pampai.4c` (Onda 2, protocollo **5** del ponte `engine-ai-bridge`)
- **Base:** `main` dopo il merge di `F12.pampai.4b` e l'adozione di **Fluid Engine R35** (`4cd7b51`, `engine/` a `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`, schema Room **v11**, `ASSIST_HOST = 4`)
- **Ramo di lavoro:** `f12/4c-tastiera-dettatura` (creato da `origin/main` sulla VM Linux `/home/builder/PampAI`, dopo `git fetch origin && git checkout -B f12/4c-tastiera-dettatura origin/main && git submodule update --init --recursive`)
- **Regole comuni obbligatorie:** leggi e rispetta `docs/piano-4.0/brief-comune.md` e `docs/piano-4.0/piano.md` (§ `F12.pampai.4c`).
- **Divieti assoluti:**
  - **MAI** modificare `engine/` né `engine.properties` (`git diff origin/main -- engine engine.properties` deve restare vuoto; `engine/` fermo a `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`).
  - **MAI** modificare `7.json`, `8.json`, `9.json`, `10.json`, `11.json` (devono restare byte-identici a `origin/main`).
  - **MAI** leggere/stampare/loggare `local.properties` né chiavi vere; **MAI** loggare testo utente, trascrizioni, vocabolario, testo del campo, `chatId`, `opId`, nomi o percorsi di file, né `e.message` di eccezioni di rete/provider (SEC-35).
  - Tutte le build Gradle devono passare da **`gradle-slots`** (mai `./gradlew` diretto), **una sola build alla volta**, `--max-workers=2` (anti-OOM sulla VM 31 GiB), **`JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`** e `--rerun` dopo ogni task di test.
  - Tutti i nuovi nomi di metodi `@Test` devono avere **`< 50` caratteri** (compatibilità percorsi Windows).
  - **Approccio TDD obbligatorio:** scrivi e verifica rosse le prove principali prima dell'implementazione, poi rendile verdi committando i passi in modo pulito e atomico.

---

## Obiettivo della sottofase

Portare PampAI al **protocollo 5** (`ASSIST_HOST = 5`) collegando `AiAssistHost(..., texts = AiAssistTextChats(...), dictation = AiAssistDictationHost(...))` per supportare pienamente **Fluid Keyboard** (contratto concordato con il thread di Fluid Keyboard su `D-05`, `D-16`, `D-24`, `D-25`):

1. **Strumenti di scrittura (`history = none`)**: `proofread`, `clarify`, `custom`, `rewrite`, `summarize`, `translate` (con rilevamento della lingua di partenza `sink.textLanguage(tag)` quando la tastiera non passa `textLanguage`), col turno montato dall'engine (`AiAssistWriting.turn(call)`) e promessa assoluta «niente resta» anche su errore, annullamento, timeout e processo ucciso.
2. **Chat di testo (`texts = AiAssistTextChats`, `history = full`)**: sulla stessa tabella `assist_chats` + `assist_chat_turns` di `.4b`, con **D-24** (il testo del campo `<field-…>` arriva al modello ma **non si salva mai** in Room né nei turni né nel titolo), **D-05** («Continua in PampAI» via `OPEN_ASSIST_CHAT` e visibilità in «Dalle app»), **D-25** (`tools = ToolsNone` dalla tastiera; in PampAI spenti di serie e bloccati su `untrusted`), e guardia delle revoche estesa al varco pre-primo-`put` delle chat di testo.
3. **Dettatura (`dictation = AiAssistDictationHost`, `assist_dictate`)**: trascrizione cloud sopra i provider STT configurati in PampAI (con **budget condiviso e tetto giornaliero AI-06 `SpendCapCoordinator`** + `FreeOnlyGuard` + failover su 429 / `SpendFence`), pulizia col modello (`KindDictate`, `history = none`), ricevute senza contenuto in Room v12 (`dictation_receipts`, **R7-C4 fail-closed**, 24h), file temporanei audio in `noBackupFilesDir/dictation` puliti subito e all'avvio, e degradazione elegante a solo testo quando nessun servizio STT è configurato (`capabilities(caller) == null`).

Riferimento utile di lettura (solo lettura, NON copiare i fake): `engine/sample/.../F8p65KeyboardPampai.kt`, `engine/engine-ai-bridge/.../AiAssistHost.kt`, `AiAssistWriting.kt`, `AiAssistDictation.kt`, `AiAssistChats.kt`, `AiAssistChatLink.kt`.

---

## Requisiti dettagliati

### 1. Schema Room v11 → v12 (`AutoMigration(from = 11, to = 12)`)
- Alza `PAMPAI_DB_VERSION = 12` in `PampaiDatabase.kt`, aggiungi `AutoMigration(from = 11, to = 12)` e genera `12.json` (lasciando `7..11.json` intatti).
- **Nuova entità e DAO** in `core-assistant/.../db/DictationReceipts.kt`:
  - **`dictation_receipts` (`DictationReceiptEntity`):**
    - `key: String` (`@PrimaryKey`, impronta SHA-256 hex calcolata dall'engine — zero testo, zero audio, zero vocabolario, zero `opId` in chiaro);
    - `atMillis: Long` (con `indices = [Index("atMillis")]`);
    - `accepted: Boolean`, `finished: Boolean`, `outcome: String?`, `spent: Boolean`;
    - `toString()` redatto (solo `accepted`, `finished`, `outcome`, `spent`; mai `key`).
  - **`DictationReceiptDao`:** `get(key)`, `all()`, `@Upsert upsert(entity)`, `deleteBefore(millis)`.
  - Registra `DictationReceiptEntity::class` e `abstract fun dictationReceipts(): DictationReceiptDao` in `PampaiDatabase` (e provider DAO in `DatabaseModule` se utile).
- **`Migration11To12Test`:** verifica con `MigrationTestHelper` da `11.json` con righe realistiche v11 (`conversations`, `messages`, `assist_history`, `assist_chats`, `assist_chat_turns`, `assist_pending_deletes`, `usage_events`) che tutti i dati v11 sopravvivano intatti e che `dictation_receipts` + indice `atMillis` funzionino correttamente. Aggiorna anche `MigrationsTest.kt`.

### 2. Ricevute dettatura (`PampaiAssistDictationReceipts`) e temporanei audio (`PampaiAssistAudioTemps`)
- Package nuovo: `core-assistant/.../assist/dictation/`.
- **`PampaiAssistDictationReceipts : AiAssistDictationReceipts`:**
  - **Contratto R7-C4 fail-closed (OBBLIGATORIO):** `get(key)` e `put(receipt)` girano su `Dispatchers.IO` (mai sul filo chiamante), sincronizzati sulle scritture; **se `DataStartup` non è usabile (dopo breve attesa) oppure se Room lancia qualsiasi eccezione, `get(key)` e `put(receipt)` DEVONO LANCIARE** (mai restituire `null` silenziosamente su errore o DB non pronto!). In questo modo `AiAssistHost` (`AiAssistHost.kt:1391-1405, 1443-1447`) rifiuta con `Failed` prima di toccare URI o rete ed evita doppioni a pagamento.
  - `put(receipt)` usa `@Upsert` atomico.
  - `removeBefore(millis)` elimina tutte le ricevute con `atMillis < millis` (lancia se DB non usabile, o no-op pulito se chiamato durante startup via `duringStartup` — gestisci `duringStartup` / `usable` esattamente come `AssistChatStore`!).
  - `all()` legge tutte le ricevute su IO.
- **`PampaiAssistAudioTemps : AiAssistAudioTemps`:**
  - Directory dedicata **`File(context.noBackupFilesDir, "dictation")`** (esclusa dai backup cloud; mai `filesDir` né `cacheDir`).
  - `newTemp()`: crea la directory se mancante e genera un nome casuale base64url (12+ byte `SecureRandom`) con estensione **`.wav`** (critico per **`GroqProvider.kt:59`** che invia `fileName = audio.name` nel multipart verso Groq Whisper API: `.wav` è sempre accettato per il WAV canonico!). Mai `opId`, pacchetto o testo nel nome file.
  - `cleanTemps()`: elimina tutti i file nella directory `noBackupFilesDir/dictation` senza mai uscire dalla cartella e senza loggare percorsi o nomi file (SEC-35).
- **Pulizia all'avvio e giornaliera (`AssistFileCleanup.kt`):**
  - Quando `startup = true` (`AssistFileCleanupStartupStep`, dentro `duringStartup`): esegue anche `audioTemps.cleanTemps()` (rimuove eventuali residui audio da crash di un processo precedente) e `dictationReceipts.removeBefore(clock() - AiAssistLimits().dictateReceiptMillis)` (24 ore).
  - Quando `startup = false` (`AssistFileCleanupWorker` giornaliero): esegue `dictationReceipts.removeBefore(clock() - AiAssistLimits().dictateReceiptMillis)` (senza chiamare `cleanTemps()` mentre potrebbe esserci una dettatura attiva in corso!).
  - Se uno di questi passi fallisce, non ferma gli altri passi di pulizia e logga al più il solo tipo di eccezione (SEC-35).

### 3. Trascrittore cloud (`PampaiAssistTranscriber`) e budget STT condiviso (AI-06)
- Package: `core-assistant/.../assist/dictation/PampaiAssistTranscriber.kt`.
- **Budget & tetto giornaliero AI-06 per STT (CRITICO):**
  - `GroqProvider.transcribe`, `GeminiProvider.transcribe` e `OpenRouterProvider.transcribe` nell'engine NON passano da `ProviderWireAttempt`.
  - Aggiungi su **`RuntimeBudgetCoordinator`** un metodo dedicato (es. `foregroundSpeech(provider: ProviderId, model: String, purpose: String, block: suspend () -> T): T`) che:
    1. verifica `FreeOnlyGuard.blocksStt` (se configurato) e prenota su `BudgetLedger.reserve(...)` passando da `reserveGuard` / `beforeReserveHook` (così rispetta al 100% il **tetto giornaliero `SpendCapCoordinator` AI-06** e il **cooldown 429** del provider PRIMA di inviare audio alla rete!);
    2. in caso di rifiuto del ledger lancia `ProviderAdmissionDenied(reason)`;
    3. esegue `block()`, e nel `finally` / `catch` (in `NonCancellable`) liquida il tentativo su `BudgetLedger.settle(...)` (e registra `cooldown` su `AiError.RateLimited` con eventuale `retryAfterSec`); in caso di cancellazione prima del trasporto rilascia la riserva a zero (`releaseIfReserved`);
    4. scrive **SOLO** i numeri del tentativo in `aria_attempts` — **ZERO** testo, **ZERO** audio, **ZERO** righe in `usage_events` (coerente con `history = none` e `AssistEphemeralTest`!).
- **`capabilities(caller: AiAssistCaller): AiAssistDictationCapabilities?`:**
  - Verifica se Aria è accesa e se esiste almeno un provider STT utilizzabile in `providers.ordered(ProviderFactory.Kind.STT)` che superi anche `FreeOnlyGuard` (se «Solo modelli gratuiti» è acceso, un OpenRouter STT a pagamento non deve risultare disponibile; se il catalogo non ha STT gratuiti o manca una chiave verificata, salta quel provider!).
  - Esegue la lettura veloce su IO (con timeout prudente e fallback `null` in caso di errore o `DataStartup` non pronto — mai crash e mai blocco infinito sul chiamante!).
  - Se **nessun** provider STT è pronto/consentito: restituisce **`null`**! (`AiAssistHost` trasforma `null` in `AiAssistDictationCapabilities(audio = false, languages = emptyList(), text = true, ...)`: la tastiera mantiene attiva la strada solo testo dal riconoscitore del telefono e le richieste audio ricevono `NotReady` prima di aprire l'URI).
  - Quando un provider STT è pronto (prendendo il primo utilizzabile in `sttOrder`):
    - `audio = true`, `maxBytes = AiAssistDictation.MaxWavBytes`, `languages = emptyList()` (qualsiasi BCP-47 valido), `auto = true`, `vocabularyTokens = AiAssistDictation.DefaultVocabularyTokens` (224);
    - **`formats`:**
      - `ProviderId.GROQ`: **solo `listOf(AiAssistDictation.Wav)`** (coerente con estensione `.wav` di `PampaiAssistAudioTemps` e `GroqProvider.kt:59`);
      - `ProviderId.GEMINI`: `listOf(AiAssistDictation.Wav, "audio/ogg", "audio/flac", "audio/mp4", "audio/mpeg")`;
      - `ProviderId.OPENROUTER`: `listOf(AiAssistDictation.Wav, "audio/ogg", "audio/mp4", "audio/mpeg")` (esattamente i formati mappati in `OpenRouterProvider.kt:182-188`).
- **`transcribe(call: AiAssistTranscription): AiAssistTranscript`:**
  - Recupera i provider STT pronti nell'ordine `sttOrder` con `freeOnly::wrap` (saltando quelli senza `sttModel` o non compatibili con `call.mime` — es. se `call.mime != Wav`, salta Groq!). Se lista vuota → `AiAssistException(AiAssistError(AiAssistError.NotReady))`.
  - Esegue la trascrizione chiamando direttamente **`ready.provider.transcribe(call.audio, call.mime, TranscribeOptions(model = sttModel, language = call.language, prompt = call.hint.takeIf { it.isNotBlank() }))`** dentro `budgets.foregroundSpeech(ready.provider.id, sttModel, PURPOSE_DICTATE)` (NON usare il vecchio `Transcriber.kt` che hardcoda `"audio/wav"`!).
  - **Failover & SpendFence:**
    - Su 429 HTTP reale (`AiError.RateLimited` non `freeOnly`) o `ProviderAdmissionDenied("COOLDOWN")`: spesa certamente nulla → prova il prossimo provider STT compatibile (se esauriti → `AiAssistException(AiAssistError(AiAssistError.LimitReached, retryAfterMillis))`);
    - Su rifiuto `FreeOnly` (`ProviderAdmissionDenied("FREE_ONLY")` o `AiError.RateLimited(freeModelCap = true, httpCode == null)`): prova eventuale altro provider ammesso; se nessuno → `AiAssistException(AiAssistError(AiAssistError.NotReady))`;
    - Su `ProviderAdmissionDenied` da tetto giornaliero (`CAP_EXCEEDED`, `MONEY_CAP_EXCEEDED`, `UNKNOWN_PRIOR_*`): ferma subito → `AiAssistException(AiAssistError(AiAssistError.LimitReached))`;
    - Su errore di trasporto a spesa incerta (`Network`, `Timeout`, `Server`, `Parse`): **NON riprovare altri provider** (stessa regola `SpendFence` di `AssistExecutor`!) → `Timeout` per `AiError.Timeout`, altrimenti `Failed`;
    - Su `AiError.Unauthorized`: `NotReady` (o prossimo verificato se ce n'è un altro; se nessuno → `NotReady`);
    - Su `AiError.BadRequest`: se il codice/struttura indica lingua non supportata (senza mai propagare `e.message`!), `LanguageUnsupported`; altrimenti `Failed`;
    - Su `CancellationException` con `!currentCoroutineContext().isActive`: rilancia subito la cancellazione!
  - Se il testo risultante è vuoto/blank: lancia `AiAssistException(AiAssistError(AiAssistError.NoSpeech))`.
  - Restituisce `AiAssistTranscript(text = text, language = transcript.language?.trim()?.takeIf { AiAssistWriting.validLanguage(it) } ?: call.language)`.
  - **Zero copie extra** dell'audio, zero scrittura su disco, zero testo o `e.message` nei log o DB.

### 4. Strumenti di scrittura (`history = none`), `translate` + `sink.textLanguage` e pulizia dettatura (`KindDictate`)
- **Promessa assoluta di `history = none` (`D-16`, `D-24`, `D-25`):**
  - Tutti gli strumenti di scrittura (`proofread`, `clarify`, `custom`, `rewrite`, `summarize`, `translate`), «Chiedi ad Aria» con `history = none`, e la pulizia dettatura (`AiAssistTask.KindDictate`) arrivano ad `AssistExecutor.execute` con `call.history == AiAssistRequest.HistoryNone` e `call.chat == null`.
  - Verifica che non lascino **nulla** con testo utente in DB (`conversations`, `messages`, `runs`, `memories`, `assist_history`, `assist_chats`, `assist_chat_turns`, `usage_events`), `-wal`, `-shm`, file temporanei, diagnostica o log — né a successo, né in errore, annullamento, timeout o processo ucciso. Restano solo i numeri della spesa in `aria_attempts` (e per `dictate`, la ricevuta senza contenuto in `dictation_receipts`).
  - Passa sempre `AiAssistWriting.turn(call)` così com'è (mai doppia cornice, Promessa #2).
  - Non aggiungere mai `Lingua della risposta: …` per `KindRewrite`, `KindTranslate`, `KindSummarize`, `KindDictate` (solo `KindAnswer`, già così in `AssistExecutor.systemPrompt`).
  - Conferma che `AssistExecutor.systemPrompt` non confligga con il prompt di `AiAssistWriting` / `AiAssistDictation` (le regole dell'engine in `turn.system` restano intatte e prioritarie per le trasformazioni di testo e pulizia dettatura; se `call.task.kind != KindAnswer`, mantieni un preambolo minimale coerente con PA-21 senza dire «rispondi alla domanda» a un testo da correggere/tradurre/pulire!).
- **Rilevamento lingua sorgente su `translate` (`sink.textLanguage`):**
  - Package nuovo: `core-assistant/.../assist/texts/TextLanguageDetector.kt` (Kotlin puro, zero rete, zero dipendenze esterne, zero persistenza/log).
  - Quando `call.task.kind == AiAssistTask.KindTranslate && call.task.textLanguage == null`:
    - Rileva localmente il tag BCP-47 di `call.task.text` (scritture non latine univoche: `el`, `ru`, `uk`, `ar`, `he`, `hi`, `ko`, `ja`, `zh`, `th`; lingue latine comuni: `it`, `en`, `fr`, `es`, `de`, `pt`, `nl`, `ro`, `pl` tramite diacritici e parole funzione ad alta precisione, restituendo `null` se il testo è troppo corto/ambiguo/solo numeri così da evitare falsi positivi).
    - Se il rilevatore restituisce un tag valido (`AiAssistWriting.validLanguage(tag)`), `AssistExecutor` chiama `sink.textLanguage(tag)` (così `AiAssistHost` lo consegna alla tastiera in `AiAssistProgress.textLanguage`). Non fa mai una seconda chiamata al modello e non modifica mai il testo tradotto!

### 5. Chat di testo (`texts = AiAssistTextChats`, `history = full`), `D-24`, guardia revoche e «Continua in PampAI» (`D-05`)
- **Host & Manifest:**
  - `app/src/main/AndroidManifest.xml`: alza `ASSIST_HOST` da `4` a **`5`** (aggiorna il commento in `AndroidManifest.xml`, KDoc in `PampaiAssistHost.kt`, e `AssistManifestTest.kt`).
  - `PampaiAssistHosting.kt`: passa `texts = AiAssistTextChats(chats.get())` e `dictation = AiAssistDictationHost(...)` dentro `hostLazy` (costruzione pigra preservata, PA-22!), aggiornando anche `PampaiAssistHosting.build(...)` per accettare parametri opzionali `texts: AiAssistTextChats? = null` e `dictation: AiAssistDictationHost? = null` usabili nei test.
- **Guardia pre-primo-`put` per chat di testo (`AssistChatStore.kt` + `PampaiAssistHosting.kt`):**
  - Nelle chat di testo (v5), `AiAssistHost.v5Refusal` chiama `ready()` sullo stesso thread subito prima di `sessions[id] = it` e `texts!!.chats.put(ready = false, text = true)` (non chiama `reader.providerOwner`).
  - Aggiorna `AssistChatStore.refreshAdmissionOnThread(ready: Boolean)` e `PendingAdmission(owner: String?, generation: Long)`:
    - se `ready == true` e c'è già un `PendingAdmission` (chat file v4), aggiorna `generation` mantenendo `owner`;
    - se `ready == true` e NON c'è `PendingAdmission`, imposta `PendingAdmission(owner = null, generation = gen)` per l'eventuale chat di testo v5 su quel thread;
    - se `ready == false`, rimuove `pendingAdmission`;
    - in `put(record)` quando `!record.ready`: consuma `pendingAdmission` se `it.owner == record.owner || (it.owner == null && record.text)`. Se `admitted < minFor(record.owner)`, rifiuta `put` e segna `removed[record.chatId] = true` (così uno svuotamento concorrente fra `ready()` e il primo `put` di una chat di testo non la fa mai riapparire!).
- **Esecuzione chat di testo in `AssistExecutor.kt`:**
  - Nel ramo `val chat = call.chat` (non nullo), distingui tra **chat di testo** (`isTextChat`: `call.history == AiAssistRequest.HistoryFull` oppure `chat.file == null && entity?.text == true`) e **chat di file** (`!isTextChat`):
    - **Chat di testo:**
      - NON chiama `PampaiAssistFileModels`, NON usa `AssistFileChoice`, NON cerca file su disco né `fileTokens` né `renewAfterAnswer`;
      - Usa i normali **`providers()`** di chat (con failover su 429 e `SpendFence`);
      - Carica i turni riusciti (`outcome == Done`) da `assist_chat_turns` e costruisce `Conversation` con `Exchange.fence` sui turni `untrusted` (Promessa #7);
      - Invia al modello **`AiAssistWriting.turn(call)`** così com'è (includendo `<field-…>…</field-…>` solo per quel singolo turno se l'utente l'ha attivato in tastiera — **D-24**);
      - Usa un `systemPrompt` dedicato alle chat di testo (es. `TEXT_CHAT_APP` / `TEXT_CHAT_PAMPAI`, senza mai parlare di «un file»!) rispettando PA-21 (niente ricordi, blocchi sigillati solo come dati);
      - **Salvataggio turno (`D-24` + deduplicazione `requestId` + titolo):**
        - **Accordo D-24 firmato con Fluid Keyboard (8/12, allineato a `piano.md:475-476`, `AiAssistChats.kt:84-86`, `AiAssistHost.v5Refusal` e `AiAssistHost.recordTextChat`):** tutte le riscritture (`proofread`, `clarify`, `custom`, `translate`, `rewrite`, `summarize`) viaggiano **sempre** con `history = none` (enforced anche a monte da `AiAssistHost.v5Refusal`: `history = full` è ammesso solo su `KindAnswer`). L'unico caso `history = full` con testo del campo è «Chiedi ad Aria» (`KindAnswer`) quando l'utente attiva esplicitamente il chip «Testo del campo»: in quel caso il modello riceve `AiAssistWriting.turn(call)` col `<field-…>` per quel solo turno, mentre PampAI salva in `assist_chat_turns` e `assist_chats.last` **SOLO `call.task.text` e la risposta di Aria (`text.sentText()`)** — **MAI `call.prompt` e MAI il testo del campo `<field-…>`** — preservando la continuità della chat («Continua in PampAI», `D-05`).
        - Salva in `assist_chat_turns` **SOLO `call.task.text`** come `question` e `text.sentText()` come `answer` — **MAI `call.prompt` e MAI il testo del campo `<field-…>`**!
        - Deduplica in **`AssistChatStore.appendTurn`**: se `turn.requestId != null` ed esiste già una riga in `assist_chat_turns` con lo stesso `(chatId, requestId)`, non inserisce un doppione (ritorna la riga esistente o non duplica)!
        - **Titolo chat di testo (`AssistChatTitle`):** alla prima domanda di una chat `text = true` che ha `title == null`, calcola e salva un titolo pulito e troncato (es. max 80 caratteri, spazi/a-capo compattati, **derivato SOLO da `call.task.text`**, mai dal campo!) dentro la stessa transazione di salvataggio del turno (o al `put` se già noto).
        - Mantiene L6: se `appendTurn` fallisce su una risposta riuscita (`failure == null`), lancia `AssistFilePersistenceException`.
        - Mantiene `callerApp = if (chat.origin == OriginPampai) null else call.caller.packageName` (AI-06), `record = true` per `history = full`, e **zero `engine-ai-memory` / dopo-turno**.
- **«Dalle app» & «Continua in PampAI» (`OPEN_ASSIST_CHAT`, `D-05`) per chat di testo:**
  - **`AssistChatLinkViewModel.kt`:** accetta tutte le chat `it.ready` (sia file sia testo — rimuovi `&& !it.text`). `AiAssistChatLink.resolve` in R35 gestisce già `ScopeChat` vs `ScopeFile` e la firma chiamante.
  - **`AssistFileChatService.kt`:** rimuovi il filtro `&& !it.text` e gestisci il ramo `chat.text == true`:
    - passa sempre dalla fila `host().chatQueue.withChat(chatId, onQueued)`;
    - NESSUNA chiamata a `PampaiAssistFileModels`, `AiAssistFileChecks.formFor`, `fileKeepDays`, `AssistFileChoice`;
    - `prompt`: se `untrusted` usa `AiAssistWriting.promptV3(task, page = null, untrusted = true)` (pubblico in R35: `<request-…>` + `requestRules` + `untrustedRules`!), altrimenti `null`;
    - `tools`: spenti di serie (`ToolsNone`); solo se `!untrusted && chat.toolsEnabled` → `ToolsCallerOnly`;
    - costruisce `AiAssistCall(..., chat = AiAssistChatTurn(chatId, newChat = false, file = null, textChars = null, intro = null, origin = OriginPampai), history = AiAssistRequest.HistoryFull, prompt = prompt, untrusted = untrusted)` e, se `untrusted`, wrappa con `FluidUntrusted(..., tools = false)`.
    - `check(chatId)`: per chat `text == true`, restituisce subito `null` (nessun controllo formato file!).
  - **`AssistFileChatModels.kt`, `AssistFileChatViewModel.kt`, `AssistFileChatRoute.kt`, `FromAppsRoute.kt`:**
    - Rimuovi il filtro `&& !it.text` in `fileChatSummaries` (aggiungi `isText: Boolean = false` su `FromAppsFileChat` e su `AssistFileChatUi`).
    - Titolo visibile per una chat di testo: `chat.title?.takeIf { it.isNotBlank() } ?: chat.lastQuestion?.takeIf { it.isNotBlank() }?.let(::deriveTitle) ?: "Chat di testo"`.
    - In `FromAppsRoute.kt`:
      - sottotitolo pagina, sottotitolo gruppo app, testo card e dialoghi di conferma distinguono chat con file vs chat di testo (es. per una chat di testo: mostra «Chat di testo · N domande» invece di «Senza copia», e nei dialoghi non cita «copie dei file» se ci sono solo chat di testo!).
    - In `AssistFileChatViewModel.kt` e `AssistFileChatRoute.kt`:
      - per `state.isText == true`:
        - titolo = titolo della chat di testo; sottotitolo = `"Chat · ${state.appLabel}"`;
        - placeholder input = `"Continua la chat…"`;
        - NIENTE `FluidAssistFileDisclosure`, NIENTE `FluidAssistPagesPill`, NIENTE `FluidAssistFileModelSwitch`, NIENTE banner «La copia del file non c'è più»;
        - in `refresh()`: per una chat di testo NON interroga `PampaiAssistFileModels` (evita lavoro inutile e falsi `switchReason`);
        - in `failureText(NotReady)`: per chat testo mostra `"Aria non è pronta: controlla le chiavi nelle impostazioni."` (senza citare i documenti);
        - dialogo «Elimina chat»: per chat testo dice `"Toglie da PampAI questa chat e le sue domande."` (senza citare copie di file).
  - **Revoche & cleanup:** verifica esplicitamente che `deleteChat`, `deleteAppChats` («Togli la cronologia» / «Dimentica l'app»), `deleteAllChats` («Svuota tutto») rimuovano anche le chat di testo `text = true` (senza mai toccare le `conversations` normali di PampAI), e che `host.sweepFiles(startup = true)` elimini le chat `text = true` rimaste `ready = false`.

---

## Prove d'uscita obbligatorie (tutti i nomi `@Test` `< 50` caratteri!)

1. **`Migration11To12Test` (+ aggiornamento `MigrationsTest`):** migrazione Room `v11 → v12` da `11.json` con dati realistici v11 intatti + operatività e indice `atMillis` di `dictation_receipts`.
2. **`AssistHistoryNoneTest` (su Room WAL su file vero + `TinyHttpServer`):** sentinelle distinte e riconoscibili in testo da correggere/chiarire/riscrivere/tradurre, istruzione `custom`, testo dettato grezzo e ripulito, vocabolario, testo prima del cursore, testo del campo (`field`), risposta del modello e corpo errore 500: dopo **riuscita, fallita, annullata a metà stream, scaduta (timeout), e simulazione morte processo** (chiusura brusca + riapertura DB/host), **ZERO** occorrenze in Room, `-wal`, `-shm`, `assist_history`, `assist_chats`, `assist_chat_turns`, `memories`, `conversations`, `messages`, `runs`, `usage_events`, `dictation_receipts`, `noBackupFilesDir`, `filesDir`, `cacheDir`, diagnostica e log — sia con Room aperto che chiuso!
3. **`AssistWritingToolsTest`:** `proofread`, `clarify`, `custom`, `summarize`, `translate` (con e senza `textLanguage`), verifica prompt dell'engine (`AiAssistWriting.turn(call)`) mai ri-incorniciato, verifica `TextLanguageDetector` + consegna di `sink.textLanguage(tag)` in `AiAssistProgress.textLanguage` quando `translate` omette `textLanguage`, nessuna forzatura `Lingua della risposta:` su riscritture/traduzioni, `tools = ToolsNone`.
4. **`AssistTextChatEndToEndTest`:** protocollo 5 completo attraverso `AiAssistHost` (`negotiate` → `5`, `assist_scope` con `history` e `dictate`):
   - chat di testo `history = full` multi-turno con `sendId`, cronologia da `assist_chat_turns`, titolo derivato da `task.text`;
   - **D-24 (`field`):** turno 1 col testo del campo: modello riceve `<field-…>SENTINELLA-CAMPO</field-…>`, mentre DB (`assist_chats`, `assist_chat_turns`, `last`, `title`), WAL e turno 2 contengono **ZERO** occorrenze della sentinella del campo;
   - `untrusted = true` persistito nella chat e nei turni (`Exchange.fence`), strumenti sempre spenti;
   - deduplicazione turno per `requestId`;
   - guardia pre-primo-`put` su chat di testo (svuotamento concorrente fra `ready()` e primo `put(ready = false)` impedisce alla chat di riapparire);
   - continuazione in PampAI (`AssistFileChatService` + `host.chatQueue`, normali `providers()` di chat, strumenti spenti di serie / `ToolsCallerOnly` solo se fidata e accesi, zero `engine-ai-memory`, zero `PampaiAssistFileModels`);
   - eliminazione chat singola, «Togli la cronologia», «Dimentica l'app», «Svuota tutto» (senza toccare `conversations`) e `sweepFiles(startup = true)` su chat `text = true` `ready = false`.
5. **`AssistDictationEndToEndTest`:**
   - `dictate` WAV canonico valido: fasi `accepted` → `receiving` → `audio_received` → `transcribing` → `audio_deleted` (file sparito da `noBackupFilesDir/dictation`!) → `raw` → `cleaning` → `done (clean)`, `call.hint` passato come `prompt` STT, `textLanguage` rilevato, ricevuta senza contenuto in `dictation_receipts`;
   - **dettatura annullata a metà** (durante trasferimento e durante trascrizione): cancellazione immediata del provider, audio eliminato, zero testo salvato;
   - **senza trascrizione configurata** (nessuna chiave STT verificata, o `FreeOnly` blocca unico STT a pagamento): `capabilities(caller) == null` → `status.dictation` non-nullo con `audio = false, text = true`, audio rifiutato `NotReady` prima di aprire URI, strada **solo testo** (`dictate(text = ...)`) funzionante;
   - **audio > 5 minuti** (`> MaxWavBytes`) → `AudioTooLong` prima di trascrivere; WAV silenzioso → `NoSpeech` senza rete;
   - **pulizia che fallisce** (errore modello / timeout / risposta vuota) → `done` con `outcome = raw` e testo grezzo restituito;
   - **idempotenza `opId` dopo riavvio** tramite `dictation_receipts` (ricostruzione host sullo stesso DB → doppione scartato senza chiamare STT né modello) + **R7-C4 fail-closed** (`get`/`put` fallito su DB non pronto o errore Room → `Failed` senza rete!) + pulizia ricevute > 24h e `cleanTemps()` in `AssistFileCleanup`;
   - **tetto giornaliero AI-06 (`SpendCapCoordinator` al 100%)**: blocca la trascrizione audio PRIMA della rete (`LimitReached`) e registra i tentativi STT in `aria_attempts` (0 righe in `usage_events`);
   - **Groq `.wav` temp filename + formati**: file temporaneo in `noBackupFilesDir/dictation` finisce con `.wav` e Groq dichiara solo `audio/wav`.
6. **`AssistTextChatUiTest` (`:feature-assistant`):** `FromAppsRoute` con voci v3 + chat file v4 + chat testo v5; `AssistFileChatRoute` per chat di testo (titolo, sottotitolo `"Chat · …"`, assenza disclosure/pages/model-switch/expired, invio, elimina chat); `OPEN_ASSIST_CHAT` su chat testo pronta (`AssistChatLinkViewModel`).
7. **`AssistManifestTest` (`:app`):** `ASSIST_HOST = 5` nel manifest fuso (`debug` + `release`).
8. **Suite completa via `gradle-slots` sulla VM Linux** (una build alla volta, `--max-workers=2`, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`):
   - `:core-assistant:testDebugUnitTest --rerun`
   - `:feature-assistant:testDebugUnitTest --rerun`
   - `:app:testDebugUnitTest --rerun`
   - `:app:assembleDebug :app:assembleProva :app:processReleaseManifest` (verifica R8 + `lintVitalProva` verde!)
9. **Report completo** in `docs/piano-4.0/F4c-report.md` (commit, file creati/modificati, conteggi XML freschi con 0 fail/err/skip/stale, verifica nomi `@Test` `< 50` caratteri, integrità schemi `7..11.json` ed `engine/` fermo a `5616b73c`).
