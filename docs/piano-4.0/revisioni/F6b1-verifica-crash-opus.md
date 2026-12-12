# F12.pampai.6b1 · Verifica della correzione D1 (il crash di `AssistantEngine.answer`)

**Revisore:** Opus, indipendente. **Data:** 10/12/2026.
**Cosa ho guardato:** il commit `0e5fce0` del ramo `f12/6b1-pagina-risposta-aptica` (worktree `D:\t3-worktrees\pampai\f12-6b1`),
confrontando `AssistantEngine.kt` a `0e5fce0^` con quello a `0e5fce0`. Il commit dopo (`a8fae85`) non tocca `AssistantEngine.kt`
né `app/build.gradle`, quindi le righe citate qui valgono anche sulla punta del ramo. Ho letto anche la guardia in `app/build.gradle`,
il § 13 di `F6b1-report.md`, il rapporto della guardia `D:\pampai-build\f12-6b1\app\reports\dex-metodi\debug.txt` e le prove di
`core-assistant` che passano da `AssistantEngine`. Non ho lanciato build né prove e non ho toccato il codice.

`AE` qui sotto è `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt`.

## Verdetto

**EQUIVALENTE: si unisce.**

Ho confrontato `answer` riga per riga con le fasi nuove. L'ordine delle operazioni è quello di prima, e lo sono anche le letture
e le scritture su disco, gli stati pubblicati e la copertura di `try`/`catch`/`finally`. `AnswerRun` nasce una volta per
chiamata e non esce dalla chiamata. Non ho trovato nessun cambio di comportamento. Ho tre rilievi, tutti **non bloccanti**:
uno sulle prove (manca una prova vera dei rami 429/401 e dell'errore generico) e due sulla guardia Gradle.

## 1. Equivalenza, fase per fase

| Punto | Prima (`0e5fce0^`) | Dopo (`0e5fce0`) | Esito |
|---|---|---|---|
| Fuori dal `try` | `now`, `anchor`, `request`, `question`, `locked`, `catalog`, `registry`, poi le variabili | `now`, `locked`, `AnswerRun(...)`: `catalog`, poi `anchor`, `registry` e `question` nell'`init` (`AE:398-402`, `AE:312-340`) | uguale: sono letture senza effetti, e `screen.current` / `registryHolder.catalog.value` restano lette nello stesso ordine e sempre fuori dal `try` |
| Il `try` | tutto il corpo | `answerTurn(run, token, this)` (`AE:405-406`) | uguale: le fasi girano tutte dentro il `try` |
| `catch` | `CancellationException`, `AssistantFailure`, `Throwable`, in quest'ordine | gli stessi tre, nello stesso ordine, ognuno chiama la sua funzione (`AE:407-412`) | uguale |
| `finally` | `if (turnBase >= 0) used?.let { dropUncommitted(...) }` | lo stesso, su `run.*` (`AE:413-415`) | uguale, in tutti i casi |
| `return@coroutineScope` (kill switch, comando rapido, ricerca) | uscita da `answer`, dentro il `try` | `return` da `answerTurn` (`AE:429`, `AE:439`) e `?.let { return it }` per la ricerca (`AE:443`) | uguale: il valore torna come risultato del `try` e il `finally` gira lo stesso. Nella ricerca `?: return null` (`AE:570`) sostituisce `if (task != null)`, e il resto prosegue come prima |
| «Rigenera» | `question = it`, poi `request = request.copy(question = question, ...)` | `run.question = it`, poi `run.request = request.copy(question = run.question, ...)` (`AE:526-528`) | uguale: `createConversation` e `startTurn` usano ancora la domanda di prima (`AE:489`, `AE:496`, `AE:510`), e le fasi dopo leggono `run.request` e `run.question` già aggiornati |
| Il salvataggio del parziale | `launch(Dispatchers.IO)` nello scope di `answer`; filtro `privacy?.requiresPrivacyFence != true && !researchPrivate && !sourcedMemoryFenced` | `scope.launch(Dispatchers.IO)`, con `scope` lo stesso `coroutineScope` (`AE:540`); filtro `!run.fenced` (`AE:551`, getter `AE:343`) | uguale: stesso scope genitore e stessa espressione negata, riletta a ogni valore come prima (prima con i `Ref` delle variabili catturate, ora coi campi: stessa visibilità fra thread) |
| `withContext(turnPrivacy)`, `NonCancellable`, `Dispatchers.IO` | nei punti di prima | negli stessi punti (`AE:455`, `AE:514`, `AE:518`, `AE:682`, `AE:1046`, `AE:1061`, `AE:1075`, `AE:1098`, `AE:1115`) | uguale |
| `turnBase` / `summaryBefore` | scritti prima dell'orchestratore, letti dentro la lambda di `turnPrivacy.commit`, `turnBase = -1` dopo | scritti in `AE:452-453`; `commitTurn` li copia in `val` prima di `commit` (`AE:899-900`); `run.turnBase = -1` dopo (`AE:476`) | uguale: fra la copia e la lambda nessuno li cambia, e il `finally` e i rami d'errore leggono sempre il campo |
| `AskInput` | `settings = settings.copy(thinking = thinking)`, `actionsEnabled = settings.actionsEnabled` (le impostazioni di prima della copia) | `askInput` riceve la copia e legge `actionsEnabled` dalla copia (`AE:821`, `AE:850`, `AE:855`) | uguale: `copy(thinking = ...)` lascia `actionsEnabled` com'è. `pinProvider` ora si calcola prima della chiamata, ma è un'espressione pura |
| Lambde dei ganci | catturavano le `var` `request` e `traced` | catturano `run`, `begun.toolAttempt`, `stagedReads` e `request` già fissata (`AE:865-873`); `{ run.traced = it }` (`AE:436`) | uguale: dopo `AE:528` `request` non viene più riassegnata, quindi la lambda vede lo stesso valore |
| `CancellationException` | `TurnPrivacyInvalidated`, poi ammissione o osservatore, poi «fermata», ognuno col suo `return@coroutineScope` | gli stessi tre casi con `return`, nello stesso ordine e con gli stessi effetti (`AE:1042-1090`) | uguale: nessuna è inghiottita in modo nuovo (come prima diventano un `ExecutionResult`, non vengono rilanciate) |
| `AssistantFailure` / `Throwable` | `fenced`, `dropUncommitted`, rimozione dalla cache, parziale, chiusura del salvataggio, `closeFailed`, stato `Failed`, risultato | lo stesso ordine (`AE:1093-1119`), `fenced` letto una volta come prima | uguale |
| `commitTurn` / `finishTurn` | le righe in mezzo | le stesse righe, nello stesso ordine; `ensureActive()` resta fra i due (`AE:477`) | uguale |

**Concorrenza.** `AnswerRun` è una `private class` creata in `answer` (`AE:402`) e passata solo per parametro: nessun campo di
`AssistantEngine` la tiene. Ho confrontato i campi della classe prima e dopo e non ce n'è uno nuovo. `BegunTurn`, `TurnHistory`,
`TurnTools` e `PreparedAsk` sono valori immutabili del giro. Le uniche cose che escono dalla chiamata sono quelle di prima:
le lambde dell'`AskInput`, che vivono quanto l'orchestratore, il titolo su `runtime.scope` e il dopo-turno, che ricevono valori
e non `run`. Due domande in parallelo hanno quindi due `AnswerRun` distinti.

**Le misure.** Il rapporto della guardia sulla `debug` (`debug.txt`, 10/12 09:56) conferma il report: nessun metodo di
`AssistantEngine` è fra i 15 più grandi dell'APK (il quindicesimo ha 6.860 unità), e il più grande in assoluto è
`FPREngine.<clinit>` di BouncyCastle con 28.949.

## 2. Rilievi

### R1 · non bloccante · Nessuna prova fa passare un 429, un 401 o un errore generico da `answer`

**Dove:** `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/runtime/FreeOnlyTest.kt:235` e le altre prove che
costruiscono un `AssistantEngine` vero (`ContextRingTest`, `StrictToolExecutionTest`, `QuickCancellationIntegrationTest`,
`OrdinaryTurnPrivacyTest`, `MemoryClassificationIntegrationTest`, `ResearchAcceptanceTest`, `MemoryAfterTurnAndD4Test`).

**Il problema.** Ho guardato ramo per ramo quali prove arrivano davvero a ciascun ramo di `answer`:

| Ramo | Coperto da `AssistantEngine.execute` vero? |
|---|---|
| `TurnPrivacyInvalidated` (`onAnswerCancelled`, primo caso) | sì: `OrdinaryTurnPrivacyTest`, `MemoryClassificationIntegrationTest` (`assertNull(pending.await().answer)`) |
| ammissione negata o osservatore (`onAnswerCancelled`, secondo caso) | debolmente: `FreeOnlyTest:235` controlla solo `result.failure != null` |
| «fermata» (`onAnswerCancelled`, terzo caso) | in parte: `QuickCancellationIntegrationTest` passa dal comando rapido; `MemoryClassificationIntegrationTest.cancellingPendingSafetyNeverInsertsMemory` controlla solo che non nascano ricordi. Nessuna ferma una risposta del modello a metà e guarda lo stato `Cancelled`, il parziale e la cache |
| `AssistantFailure`: 429, 401, `NO_KEYS` (`onAnswerFailure`) | **no.** `AriaFailuresTest` prova solo la classificazione, `RuntimeBudgetIntegrationTest` e `FreeOnlyTest:292-528` provano il fornitore o il budget senza l'engine |
| ogni altro errore (`onAnswerError`) | **no** |

Per l'equivalenza di questo commit non è grave: i rami d'errore sono le stesse righe di prima, spostate, e l'ho verificato a
mano. Però sono proprio i rami che cadevano sull'emulatore. Domani una modifica a `onAnswerFailure` o a `closeFailed` non
farebbe cadere nessuna prova.

**Correzione.** Una classe di prove nuova (per esempio `AnswerFailureBranchesTest`) che riusa il `World` di `FreeOnlyTest`:
`AssistantEngine` vero, Room in memoria, rete finta. Quattro casi:
1. Il fornitore risponde **429** con `retry-after`. Atteso: `ExecutionResult.failure == RATE_LIMITED`, `failureCase` e
   `retryAfterSec` giusti, ultimo stato `AssistantState.Failed`, messaggio `FAILED` su disco con `FailureDetail.httpCode == 429`
   e un run `failed`.
2. Il fornitore risponde **401**. Atteso: `UNAUTHORIZED` e lo stesso giro su disco.
3. **Errore generico**, per esempio un `AiSettingsStore` o un `rebuild` che lancia `IllegalStateException` dopo `startTurn`.
   Atteso: `UNKNOWN`, `closeFailed` chiamato, nessuna eccezione al chiamante.
4. **Fermata a metà stream** del modello, non del comando rapido. Atteso: `cancelled = true`, stato `Cancelled` col parziale,
   messaggio `CANCELLED`, e la cache che tiene la conversazione (`keepCached`).

Va detto anche un limite: una prova JVM non riproduce l'abort di ART. Per D1 la prova vera resta il collaudo sull'emulatore
già previsto nel § 13.7 (B2, B7, `limite_giorno`, `chiave`), da fare **sia sulla `debug` sia sulla `prova`**, perché con R8 il
metodo era anche lui sopra 65.535 unità.

### R2 · non bloccante · La guardia non gira con `install<Variante>` e `bundle<Variante>`

**Dove:** `app/build.gradle:220`.

**Il problema.** La guardia è attaccata solo a `assemble<Variante>`. In AGP `installDebug` e `installProva` dipendono
dall'artefatto APK, cioè dal `package<Variante>`, non da `assemble<Variante>`. Quindi `./gradlew :app:installDebug` installa
l'APK senza controllarlo, e lo stesso vale per `bundleRelease`, se un giorno si pubblica un AAB. Il report (§ 13.2) dice
«gira in ogni APK che si installa». Oggi è vero di fatto, perché il collaudo costruisce con `assemble` e installa con
`adb install` (verbale del collaudo, riga 8), ma non è garantito. C'è anche un effetto collaterale: quando la guardia ferma
la build, l'APK è già in `outputs/apk/<variante>/`, e un `adb install` a mano lo installa lo stesso.

**Correzione.** Attaccare la guardia anche all'installazione:
`tasks.matching { it.name in ["assemble${suffix}", "install${suffix}"] }` (oppure due `tasks.named`, vedi R3). Nel § 13.2
scrivere «dopo ogni `assemble` e `install`» e aggiungere che dopo un rosso l'APK in `outputs` non va installato.

### R3 · non bloccante · La soglia è vicina al limite, e il collegamento costa più del necessario in configurazione

**Dove:** `app/build.gradle:193` (soglia), `app/build.gradle:212` (confronto), `app/build.gradle:220` (`tasks.matching`).

**Il problema.**
- **La soglia.** 60.000 unità lasciano solo 5.535 unità sotto il punto dove, secondo il report, ART cade (oltre 65.535; il
  punto esatto non è stato cercato). Il metodo più grande di PampAI è oggi `ResearchRunner.runTranche` con 11.280 unità, e
  `AssistantEngine.answer` era cresciuto a poco a poco, non tutto in una volta. Con una soglia sola, ferma da
  BouncyCastle (28.949), un metodo di PampAI può crescere di cinque volte prima che la guardia se ne accorga.
- **Il collegamento.** `tasks.matching { it.name == ... }.configureEach` deve valutare il predicato su ogni compito, e così
  rischia di realizzare tutti i compiti di `:app` registrati in modo pigro. Lo fa una volta per variante. Il costo è piccolo
  (frazioni di secondo in configurazione), ma su Gradle 8.14 si evita.

**Correzione.**
- Una seconda soglia, più stretta, solo per il codice di casa. Per esempio i metodi che iniziano con `Ldev/pampa/` sopra
  **20.000** (proprietà `pampai.dexMethodLimitPampai`), lasciando le 60.000 come rete per le librerie. `DexMethodSizes` ha già
  il nome del metodo, quindi basta filtrare la lista.
- Usare `tasks.named { it == "assemble${suffix}" }.configureEach { dependsOn(check) }`: su Gradle ≥ 8.6 `named(Spec<String>)`
  filtra per nome senza realizzare gli altri compiti.

## 3. Note sulla guardia (nessuna correzione richiesta)

- **Legge tutti i dex.** `largest` apre ogni voce `classes\d*\.dex` dello ZIP (`build.gradle`, classe `DexMethodSizes`). Sulla
  `debug` di adesso sono 26 dex, e il rapporto li cita fino a `classes26.dex`. Gli offset del formato sono quelli giusti:
  header `0x3C`, `0x44`, `0x5C`, `0x60`, `0x64`; `class_def` da 32 byte con `class_data_off` a +24; `code_item` con
  `registers_size` a +0, `tries_size` a +6, `insns_size` a +12. L'indice dei metodi riparte da zero fra diretti e virtuali,
  come vuole il formato.
- **Varianti.** `selector().all()` copre `debug`, `prova` e `release`. Con lo split per ABI ci sarebbero più APK, e la guardia
  guarderebbe solo il primo (`listFiles().find`, `build.gradle:206`). Oggi non ci sono split, e comunque i dex sono uguali
  fra gli split.
- **Tempo.** Uno ZIP da 127 MB letto una volta, voce per voce, e il compito è saltato se l'APK non cambia (ha input e output
  dichiarati). «Pochi secondi» è credibile.
- **Etichetta.** Il rapporto scrive «catch», ma il numero è `tries_size`, cioè i blocchi try. È solo un nome.

## 4. Riepilogo

- **Verdetto: EQUIVALENTE, si unisce.** Nessun cambio di ordine, di copertura `try`/`catch`/`finally`, di gestione delle
  cancellazioni o di contesto delle coroutine. `AnswerRun` vale per una sola chiamata, e `AssistantEngine` non ha campi
  nuovi.
- **R1 (non bloccante):** nessuna prova porta un 429, un 401 o un errore generico da `answer`, e nessuna ferma a metà una
  risposta del modello. Aggiungere `AnswerFailureBranchesTest` e rifare il collaudo sull'emulatore su `debug` e `prova`.
- **R2 (non bloccante):** la guardia non gira con `installDebug` / `installProva` / `bundle*`. Attaccarla anche a
  `install<Variante>` e correggere il § 13.2.
- **R3 (non bloccante):** la soglia di 60.000 è vicina al limite di ART. Aggiungere una soglia di circa 20.000 per
  `Ldev/pampa/` e usare `tasks.named(Spec)` al posto di `tasks.matching`.
