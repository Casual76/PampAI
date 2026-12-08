# Critica indipendente #2 · F12.pampai.4c (protocollo 5) — Claude Opus 5.5

- **Ramo:** `f12/4c-tastiera-dettatura` · **HEAD:** `de63d4e` · **base:** `origin/main` `d39cfd9` · **engine:** R35 `5616b73c`
- **Metodo:** sola lettura del codice (`git diff origin/main..de63d4e`, file nuovi e modificati letti per intero, confronto con `AiAssistHost.kt`, `AiAssistDictation.kt`, `AiAssistChatLink.kt`, `GroqProvider.kt`, `GeminiProvider.kt`, `OpenRouterProvider.kt`, `BudgetLedger.kt`, `DatabaseModule.kt`, `DataStartupWiringTest.kt`).
- **Gradle: NV** (non lanciato, per regola). **Dispositivo: NV.** Gli esiti dei test riportati in `F4c-report.md` non sono stati rieseguiti.

## Verdetto: **NON SI UNISCE**

Un rilievo bloccante (n. 1, regressione PA-22 non vista dal test che dovrebbe coprirla) più tre rilievi medi. Le correzioni sono piccole e locali. Tutto il resto (schema v12, ricevute fail-closed, temporanei `.wav`, budget STT, D-24, `history = none`, UI, revoche) è solido.

---

## Rilievi

### 1. **Bloccante** · PA-22: costruire l'ospite ora apre Room fuori dall'avvio dei dati
- **File:**
  - `core-assistant/.../assist/PampaiAssistHosting.kt:92-99` (`dictation = { AiAssistDictationHost(transcriber = transcriber.get(), …) }`, valutato dentro `hostLazy`)
  - `core-assistant/.../assist/dictation/PampaiAssistTranscriber.kt:54-66` (`@Inject constructor(…, budgets: RuntimeBudgetCoordinator, …)`)
  - `core-assistant/.../runtime/RuntimeBudgetCoordinator.kt:40-44` (`@Inject constructor(ledger: BudgetLedger, db: PampaiDatabase, …)`)
  - `core-assistant/.../di/DatabaseModule.kt:60` (`provideDatabase = openDatabase(context, recovery)`, che copia, migra e apre: `:187-190`)
  - Il test che lo maschera: `AssistTextChatEndToEndTest.kt:320` (`transcriber = dagger.Lazy { mockk<PampaiAssistTranscriber>(relaxed = true) }`)
- **Meccanismo:** `PampaiApplication.assistHost()` restituisce `assistHosting.host` senza aspettare `DataStartup`. La prima chiamata al provider (per esempio `assist_negotiate` o `assist_scope` della tastiera che sveglia PampAI a freddo) costruisce l'ospite. `dictation.invoke()` chiama `transcriber.get()`; Dagger risolve allora `RuntimeBudgetCoordinator`, poi `BudgetLedger` e `PampaiDatabase`, e `provideDatabase` esegue `openDatabase`: copia di sicurezza, migrazione v11→v12 e apertura. Tutto questo gira **sul filo Binder, fuori dal passo `DatabaseStartupStep` e dal suo lucchetto**. È la violazione diretta di PA-22 (piano § PA-22: «migrazione (con la copia) … girano una volta, sotto un lucchetto, da qualunque porta») e del requisito del brief «costruzione pigra preservata, PA-22!». Il KDoc di `PampaiAssistHosting` («i registri non toccano il database prima dell'avvio dei dati») non è più vero. Se l'apertura fallisce (`DatabaseUnavailableException`: archivio rovinato, WAL guasto, spazio), l'eccezione esce da `hostLazy`. Ogni chiamata successiva all'ospite la rilancia e riprova `openDatabase` sui fili Binder, mentre il percorso di recupero previsto da `DataStartup` viene scavalcato. Le parti di file della 4b (`AssistChatStore`, `PampaiAssistFileStorage`, `PampaiAssistFileModels`) e le altre due parti nuove (`PampaiAssistDictationReceipts` con `dagger.Lazy<PampaiDatabase>`, `PampaiAssistAudioTemps`) non hanno questo problema: il trascrittore è il primo a introdurlo.
- **Perché i test sono verdi:** la prova PA-22 in `negotiatesProtocol5AndScope` sostituisce il trascrittore con un mock, quindi non risolve mai il vero grafo. `DataStartupWiringTest` controlla solo i campi iniettati di Application, Activity, servizi e worker, non le dipendenze risolte dentro `hostLazy`.
- **Correzione proposta:**
  - in `PampaiAssistTranscriber` passare `dagger.Lazy<RuntimeBudgetCoordinator>` (e per prudenza `dagger.Lazy<FreeOnlyGuard>` / `dagger.Lazy<ProviderFactory>`), da usare solo dopo `dataUsable()` in `capabilities` e `transcribe`. In alternativa, un `AiAssistTranscriber` delegante in `PampaiAssistHosting` che tiene `dagger.Lazy<PampaiAssistTranscriber>` e restituisce `capabilities = null` / `NotReady` finché `dataUsable()` è falso;
  - aggiungere una prova che non usi il mock: per esempio, in `DataStartupWiringTest`, controllare per riflessione che i parametri del costruttore `@Inject` di `PampaiAssistTranscriber` (e delle altre parti costruite in `hostLazy`) stiano in `withoutDatabase`; oppure costruire `PampaiAssistHosting` col trascrittore vero e un `PampaiDatabase` il cui `provide` lancia.

### 2. **Medio** · Guardia pre-primo-`put`: un'ammissione v4 rimasta sul filo spegne la guardia delle chat di testo di un'altra app
- **File:** `core-assistant/.../assist/files/AssistChatStore.kt:165` (`takeIf { it.owner == record.owner || (it.owner == null && record.text) }`) e `:418-422` (`refreshAdmissionOnThread` conserva l'`owner` esistente).
- **Meccanismo:** `markAdmissionStart(owner)` viene chiamato in `providerOwner` (`AiAssistHost.kt:762`) per **ogni** domanda v4 con un file in arrivo. Però `put(ready = false)` (`AiAssistHost.kt:656-659`), l'unico punto che consuma e toglie il `ThreadLocal`, avviene **solo per una chat nuova**. Nei casi seguenti `PendingAdmission(owner = X)` resta sul filo Binder:
  - chat esistente con un file nuovo;
  - rifiuto fra `providerOwner` e `ready()` (passi 8-9 di `chatRefusal`);
  - rifiuto sotto `lock` in `askChat` (`busy`, consenso).

  I fili Binder sono un pool condiviso. Se poi una domanda v5 `history = full` con `chat.new` dell'app Y (la tastiera) arriva su quel filo, `ready()` aggiorna la generazione ma mantiene `owner = X`. Allora `put(record.owner = Y, text = true)` non soddisfa né `owner == Y` né `owner == null`: `admitted = null`. In `refuses()` la chat prende la generazione **corrente**, e uno «Svuota tutto» o un «Togli la cronologia» di Y avvenuto fra `ready()` e il `put` non la blocca più. La chat riappare (è proprio la corsa che la guardia della 4c deve chiudere).
- **Correzione proposta:**
  - per i record `text = true` consumare la generazione **qualunque sia l'`owner`**: per una v5 la generazione l'ha appena fissata `ready()` in `v5Refusal`, sullo stesso filo, quindi l'`owner` non porta informazione. Per esempio: `val p = pendingAdmission.get(); val admitted = p?.takeIf { record.text || it.owner == record.owner }?.generation`;
  - oppure in `refreshAdmissionOnThread(true)` impostare sempre `PendingAdmission(owner = null, gen)` quando non è appena passato `markAdmissionStart`;
  - aggiungere una prova: un `markAdmissionStart("altra.app")` lasciato sul filo, poi la corsa di `clearBeforeFirstPutDropsTextChat` sulla tastiera.

### 3. **Medio** · Dettatura: il tag BCP-47 completo arriva a Whisper (Groq, OpenRouter)
- **File:** `core-assistant/.../assist/dictation/PampaiAssistTranscriber.kt:128-132` (`TranscribeOptions(language = call.language)`), `:172-175` (mappatura a `LanguageUnsupported`).
- **Meccanismo:** le capacità dichiarano `languages = emptyList()`, quindi per l'engine `speaks()` è vero per qualunque BCP-47, e la tastiera può mandare `it-IT` o `en-GB`. `GroqProvider.transcribe` (`GroqProvider.kt:51`) e `OpenRouterProvider.transcribe` (`:198`) passano `language` così com'è all'API in stile Whisper, che vuole ISO-639-1 (`it`). Risultato probabile: 400. Con `call.language != null`, `isLanguageUnsupported` trasforma la risposta in `language_unsupported` per lingue che il servizio parla benissimo. Gemini non ne soffre, perché mette la lingua nel testo della richiesta.
- **Correzione proposta:** per `GROQ`/`OPENROUTER` passare `AiAssistDictation.primaryLanguage(it)`, oppure normalizzare sempre al tag primario. Aggiungere una prova con `language = "en-GB"`: oggi i test usano solo `it` e `auto` (`AssistDictationEndToEndTest.kt:267, 340`).

### 4. **Medio** · Ricevute «prese e mai finite» non chiuse se l'ospite nasce prima dell'avvio dei dati
- **File:** `core-assistant/.../assist/dictation/PampaiAssistDictationReceipts.kt:92-95` (`all()` lancia se `!usable()`), engine `AiAssistHost.kt:225-231` (la chiusura `accepted && !finished → Interrupted, spent = true` sta solo in `init`, dentro `runCatching`), `core-assistant/.../assist/files/AssistFileCleanup.kt:71-86` (il passo d'avvio rifà `sweepFiles` se l'ospite c'era già, ma non chiude le ricevute).
- **Meccanismo:** nella partenza a freddo tipica (la tastiera sveglia PampAI) l'ospite nasce sul filo Binder prima di `DataStartup`. `all()` lancia per scelta fail-closed e `init` salta in silenzio la chiusura. Nessun altro punto la rifà: il passo `AssistFileCleanupStartupStep` esegue solo `removeBefore(24h)` e `cleanTemps()`. Una dettatura rimasta a metà per la morte del processo precedente resta quindi `accepted = true, finished = false, spent = false` fino a 24 ore. `dictate_status` e i doppioni dello stesso `opId` la riportano come «in corso e non spesa» (`receiptStatus(…, finished = false)`), e la tastiera può restare in attesa.
- **Correzione proposta:** quando l'ospite non è «fresco» (`hostBuilt()` già vero), il passo d'avvio (`startup = true`, dentro `duringStartup`) rifà la stessa chiusura: `receipts.all().filter { it.accepted && !it.finished }.forEach { put(it.copy(finished = true, outcome = AiAssistError.Interrupted, spent = true)) }`. È sicuro: finché `DataStartup` non è `Ready`, `AssistReadiness` risponde «non pronta» e nessuna dettatura di questo processo può essere stata accettata. Aggiungere una prova «ospite costruito prima dei dati → ricevuta interrotta dopo il passo».

### 5. **Basso** · `TextLanguageDetector`: falsi positivi sulle scritture condivise
- **File:** `core-assistant/.../assist/texts/TextLanguageDetector.kt:240-251, 272-285`.
- **Meccanismo:** qualunque testo cirillico diventa `ru` o `uk`, anche bulgaro, serbo, macedone o kazako (il serbo ha `ј љ њ ћ ђ џ` esclusive). Qualunque testo in alfabeto arabo diventa `ar`, anche persiano o urdu (`پ چ ژ گ ک ی`). Il devanagari diventa sempre `hi`, anche marathi o nepalese. Il brief chiede `null` sui casi ambigui. L'effetto è solo un'etichetta sbagliata in `AiAssistProgress.textLanguage`, nessuna seconda chiamata.
- **Correzione proposta:** restituire `null` (o il tag giusto) quando compaiono i caratteri esclusivi di serbo, macedone, bulgaro, persiano o urdu; per il cirillico senza segni `ru` o `uk`, restituire `null`.

### 6. **Basso** · `AssistChatTitle.derive` può spezzare una coppia surrogata
- **File:** `core-assistant/.../assist/texts/AssistChatTitle.kt:17` (`clean.substring(0, limit)`).
- **Meccanismo:** con un'emoji a cavallo del carattere 79, il titolo salvato in `assist_chats.title` finisce con un surrogato orfano, che appare come un glifo rotto in «Dalle app».
- **Correzione:** se `slice.last().isHighSurrogate()`, togliere l'ultimo carattere.

### 7. **Basso** · `isTextChat` inghiotte la cancellazione
- **File:** `core-assistant/.../assist/AssistExecutor.kt:164-165` (`runCatching { it.chat(chat.chatId) }` attorno a una funzione `suspend`).
- **Meccanismo:** una `CancellationException` diventa «chat dei file» e l'esecuzione prosegue, finché la sospensione successiva non la rilancia. Non è dannoso, ma è contrario alla regola di cooperazione usata altrove.
- **Correzione:** `try { … } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }`.

### 8. **Basso** · Budget STT con tetti a gettoni della ricerca
- **File:** `core-assistant/.../runtime/RuntimeBudgetCoordinator.kt:127-191`, `PampaiAssistTranscriber.kt:153-154`.
- **Meccanismo:**
  - la prenotazione STT non ha limiti di gettoni: con una finestra globale della ricerca che conta i gettoni, `BudgetLedger.reserve` risponde `UNBOUNDED_INPUT`, che il trascrittore mappa a `failed` invece di `limit_reached` o `not_ready`;
  - la liquidazione riuscita (`tokens = null`) lascia la riga `UNCAPPED_UNKNOWN`: dentro una finestra con gettoni contati, le prenotazioni successive ricevono `UNKNOWN_PRIOR_TOKENS`.

  Il tetto giornaliero AI-06 conta solo le richieste, quindi oggi non si vede. Va annotato per quando la ricerca avrà tetti in primo piano.
- **Correzione:** mappare `UNBOUNDED_INPUT` e `NO_GLOBAL_WINDOW` a `LimitReached`, oppure dare un limite convenzionale agli STT (per esempio 0 in ingresso e un tetto fisso in uscita).

### 9. **Basso** · Copertura dei test
- La prova PA-22 della 4c usa un mock per la dipendenza che apre il DB (rilievo 1): è un falso verde.
- `deduplicatesTurnByRequestId` prova solo `appendTurn` direttamente, non un rinvio vero attraverso l'esecutore e l'ospite.
- Mancano le prove per: tag regionali nella dettatura (rilievo 3), ammissione v4 rimasta sul filo (rilievo 2), ricevute dopo un ospite nato prima dei dati (rilievo 4).
- La «morte del processo» in `AssistHistoryNoneTest` è `cancelAll()` più `close()` (le chiusure in `finally` girano): accettabile per Robolectric, ma da dire nel rapporto.

---

## Checklist sui 7 punti

| # | Punto | Esito |
|---|---|---|
| 1 | Integrità Git, schemi, `@Test` | ✅ `engine/` = `5616b73c` (gitlink e `engine.properties`), `git diff origin/main..de63d4e -- engine engine.properties piano.md 7..11.json` vuoto. `12.json`: solo `dictation_receipts` aggiunta, tabelle v11 identiche, colonne `key` (PK, TEXT), `atMillis`, `accepted`, `finished`, `outcome?`, `spent`, indice `index_dictation_receipts_atMillis`. Nessun testo, audio, vocabolario o `opId` in chiaro. `toString()` redatto. 31 `@Test` nuovi, il più lungo di 34 caratteri. |
| 2 | R7-C4 ricevute | ✅ `get`/`put`/`removeBefore` fanno `check(ensureUsable())` e lanciano su DB non pronto; le eccezioni di Room escono (mai `null` silenzioso). Lucchetto unico (`synchronized(this)` più `runBlocking(io)`), nessuna inversione. Pulizia: `removeBefore(24h)` sempre, `cleanTemps()` solo con `startup = true`, errori annotati col solo tipo. ⚠️ Rilievo 4 sulla chiusura delle ricevute. |
| 3 | `PampaiAssistAudioTemps` | ✅ `noBackupFilesDir/dictation`, 16 byte `SecureRandom` in base64url più `.wav`, nessun log. `cleanTemps` confronta il percorso canonico, non ricorre e non esce dalla cartella. La cancellazione dopo la trascrizione la garantisce l'engine (`confirmDeleted`/`purgeLocked` in `finally`). |
| 4 | Trascrittore e `foregroundSpeech` | ✅ `capabilities`: `null` con Aria spenta, senza STT verificati (`ordered` filtra `verified`), con `FreeOnly` che blocca o con dati non pronti; timeout di 2,5 s; formati Groq solo WAV, Gemini e OpenRouter coerenti coi provider. `foregroundSpeech`: `reserveGuard`/`beforeReserveHook`, `FreeOnly` prima e dopo la riserva, `releaseIfReserved` in `NonCancellable`, `settle` e `cooldown` sul 429, nessuna riga in `usage_events`. Failover su 429/`COOLDOWN`/`FREE_ONLY`/401; fermo su `Network`/`Timeout`/`Server`/`Parse`; cancellazione rilanciata; mai `e.message` all'esterno. ⚠️ **Rilievo 1 (PA-22)**, rilievo 3 (lingua), rilievo 8. |
| 5 | `history = none` e scrittura | ✅ `usage.sink(record = false)`; `markSessionStarted` solo con `history == null`; `AiAssistWriting.turn(call)` passato com'è; preambolo minimo per `kind != answer` senza «rispondi solo a lei» né «Lingua della risposta»; rilevatore chiamato una volta prima dello stream, senza seconda chiamata. La prova su WAL reale cerca sentinelle UTF-8 e UTF-16 in `dataDir` e nei log, con Room aperto e chiuso. ⚠️ Rilievo 5 (falsi positivi). |
| 6 | Chat di testo, D-24, guardia, D-05 | ✅ D-24: si salva solo `call.task.text` (turno, titolo, `last`), il campo va solo nel turno al modello e non torna nella storia. Deduplicazione `(chatId, requestId)` nella transazione. L6 con `AssistFilePersistenceException`. Distinzione testo/file corretta: `history == full` oppure `file == null && entity.text`, e una chat di file scaduta (`file == null`, `text == false`) resta sulla strada dei file. «Continua in PampAI»: `chatQueue`, `promptV3` più `FluidUntrusted(tools = false)`, `ToolsCallerOnly` solo se la chat è fidata e gli strumenti sono accesi, nessuna chiamata a `PampaiAssistFileModels`. `OPEN_ASSIST_CHAT` è filtrato da `AiAssistChatLink` (`ScopeChat` e proprietario). UI coerente. ⚠️ **Rilievo 1 (PA-22, `hostLazy`)** e **rilievo 2 (`ThreadLocal`)**. |
| 7 | Qualità dei test | ⚠️ Rilievo 9: falso verde su PA-22, casi scoperti per i rilievi 2, 3 e 4. Il resto è robusto: Room WAL su file, `TinyHttpServer`, latch per le corse e sentinelle su disco. |

**Gradle: NV · Dispositivo: NV.**
