# Brief · F12.pampai.4a1 — «L'ospite, l'esecutore e le sue regole»

- **Worktree (OBBLIGATORIO):** `D:\t3-worktrees\pampai\f12-4a1`
- **Ramo:** `f12/4a1-ospite` (da `main` `262c310`, con `.1a`, `.1b`, `.3` già uniti e **Fluid Engine R34 `31ca700`**)
- **Build root:** `D:/pampai-build/f12-4a1` (già configurata in `local.properties` — **NON leggere né stampare `local.properties`!**)
- **Base vincolante:** leggi prima [brief-comune.md](brief-comune.md) e la sezione `F12.pampai.4a1` di [piano.md](piano.md).
- **Schema Room:** passa da **v8 a v9** (aggiunta della tabella `assist_history` con migrazione verificata `8 → 9` ed esportazione `9.json`, `7.json` e `8.json` byte-identici!).
- **Proprietario esclusivo:** manifest dell'ospite (`app/src/main/AndroidManifest.xml`), schema Room `8 → 9`, `PampaiAssistHost`, `AssistGateActivity`, `core-assistant/.../assist/`, `AssistantRuntime` (esecuzione parallela senza cancellare la chat dell'utente).

---

## 1. Obiettivo

Costruire le fondamenta complete del servizio ospite con cui le altre app Pampa (Mail, ClasseViva, Weather, Archive, tastiera, ecc.) chiedono ad Aria, sul **protocollo 3** di `engine-ai-bridge` (Fluid Engine R34 `31ca700`), pronto per essere esteso da `.4a2` (UI consenso e «Dalle app»), `.4b` (file/Archive, protocollo 4), `.4c` (tastiera/dettatura, protocollo 5) e `.4d` (conferme/Mail).

---

## 2. Parti da realizzare (requisiti completi)

### A. Il provider, il manifest e l'Activity di passaggio
1. **`app/.../assist/PampaiAssistHost.kt`** (sottoclasse di `AiAssistHostProvider` in `dev.antigravity.fluidengine.ai.bridge.assist`):
   - **Nel processo principale**, **senza** `android:process` (Room e DataStore in PampAI non reggono due processi).
   - Un solo metodo `host(): AiAssistHost` che restituisce l'istanza `@Singleton` del processo (ottenuta via Hilt `@EntryPoint` su `applicationContext`), montata con:
     - `executor`: `AssistExecutor` (di PampAI, vedi § B);
     - `consents`: `SharedPreferencesAiAssistConsentStore(context)` (o equivalente persistente condiviso nello stesso processo);
     - `policy`: `AiAssistPolicy.default(devBuild = variant.isProva)` (`devBuild = true` **solo** nella variante `prova` / debug di sviluppo, mai in release!); verifica la firma esatta di `AiAssistPolicy` in `engine/engine-ai-bridge/.../AiAssistPolicy.kt`;
     - `limits`: `AiAssistLimits()` (2 per app, 4 in tutto, 30/min per app, 24.000 caratteri in ingresso, 32.000 in uscita, 120 s timeout e tetto conferme);
     - `ready`: `() -> ReadyState` (o `() -> Boolean` — verifica la firma esatta in `AiAssistHost.kt`!): **falso / non pronto** finché `DataStartup` (PA-22) non è `Ready` **o** mancano chiavi verificate / consenso Aria acceso;
     - `history`: `AssistHistoryStore` (salva `AiAssistHistoryEntry` in Room nella tabella `assist_history`, vedi § E, in modo **non bloccante** sul filo che chiude la domanda e registrando errori di scrittura in diagnostica senza testo utente!);
     - `files = null`, `texts = null`, `dictation = null` (protocollo **3** qui; `.4b` alzerà a 4, `.4c` a 5).
   - **Memoria dalle altre app (`AiMemoryProtocol`):** sovrascrivi `memory(...)` (verifica la firma esatta in `AiAssistHostProvider.kt`!) delegando a `MemoryInboxHandle` già pronto da `.3` (`core-assistant/.../memory/MemoryVault.kt`).
2. **Manifest (`app/src/main/AndroidManifest.xml`):**
   - `<provider android:name=".assist.PampaiAssistHost" android:authorities="${applicationId}.ai.assist" android:exported="true">` **senza `android:permission`** (il cancello di firma/pacchetto sta in `AiAssistHostProvider.trustedCaller`), con `<meta-data android:name="dev.antigravity.fluidengine.ai.ASSIST_HOST" android:value="3" />`.
   - `<activity android:name=".assist.AssistGateActivity" android:exported="true" android:excludeFromRecents="true" android:noHistory="true" android:theme="@style/Theme.PampAI.Transparent">` (**NON `singleTask`**, così `callingPackage` dal sistema è visibile!):
     - `<intent-filter>` per `dev.antigravity.fluidengine.ai.action.ASSIST_CONSENT` (categoria `DEFAULT`);
     - `<intent-filter>` per `dev.antigravity.fluidengine.ai.action.OPEN_ASSIST_CHAT` (categoria `DEFAULT`).
3. **`app/.../assist/AssistGateActivity.kt`** (nuova):
   - Verifica chi chiama dal sistema (`AiAssistConsent(host).begin(this)` per `ASSIST_CONSENT`, `AiAssistChatLink(host).resolve(this)` per `OPEN_ASSIST_CHAT`).
   - Per `ASSIST_CONSENT`: se il chiamante non è valido chiude con `RESULT_CANCELED`; se valido presenta/gestisce il flusso consenso (o il foglio consenso minimo / passaggio controllato, restituendo il risultato tramite `AiAssistConsent` così l'app chiamante riceve il verdetto reale — verifica `AiAssistConsent.kt` e `sample/.../F9p1Scenes.kt` in `engine/` per il contratto esatto!).
   - Per `OPEN_ASSIST_CHAT`: passa a `MainActivity` con `Target.Chat(chatId, packageName)` o `Target.Home` senza mai rivelare se una chat d'altri esiste.

### B. L'esecutore `core-assistant/.../assist/AssistExecutor.kt` (`AiAssistExecutor`)
1. **Strada effimera garantita (zero fughe di testo):**
   - Usa una `Conversation` **solo in memoria** (`AiOrchestrator` diretto): **mai** `ConversationsRepository`, **mai** `runs`, **mai** chat temporanea scritta in Room, **mai** `afterTurn` / estrattore memoria, **mai** comandi rapidi, **mai** notifiche o `Log` col testo della domanda o risposta.
   - Usa un registro di diagnostica dedicato e usa-e-getta (senza testo della domanda/risposta), scartato a fine domanda.
   - In `usage_events`: solo numeri/contatori (e niente messaggio di errore del fornitore o testo della domanda).
   - L'unica cosa persistita dal protocollo 3 è ciò che il contratto prevede: la voce `AiAssistHistoryEntry` consegnata da `AiAssistHost` a `history` (e con `call.history == AiAssistRequest.HistoryNone` **neanche quella**, zero scritture su disco/DB/WAL/file/log — nemmeno su errore, annullamento o interruzione!).
2. **Superficie, contesto e turno:**
   - Estendi `Surface` in `PampaiToolContext.kt` aggiungendo `ASSIST` (o `EXTERNAL_APP`) per distinguere le domande delle app da `APP` (chat) e `SESSION` (overlay).
   - **Cosa sa Aria (PA-21):** solo la domanda, l'eventuale `page` concessa dall'utente e gli strumenti ammessi. **Niente** ricordi personali nel contesto, niente schermo, notifiche, posizione, contatti, calendario; `fromExternalApp = true`, `locked = false` (o stato reale se bloccato), `temporary = true`, `untrustedInput = call.untrusted`.
   - **Turno incorniciato dall'engine (PA-16 / F8.123):** usa `AiAssistWriting.turn(call)` (mai incorniciare una seconda volta in PampAI!). Passa `turn.system` (combinato col prompt di sistema sobrio per domande delle app) e `turn.user` all'orchestratore, con `strictToolExecution = true`.
   - **Eventi su `AiAssistSink`:** usa **solo** `sink.thinking(summary)`, `sink.tool(name, app, appName)`, `sink.text(delta)`, `sink.receipt(...)` — **mai** il deprecato `sink.status(line, app)`.
   - **Errori e 429:** mappa `AiError.RateLimited` (HTTP 429) e rifiuti di quota a `AiAssistException(AiAssistError(AiAssistError.LimitReached))`; `CancellationException` propagata subito (smette subito di lavorare e spendere!); nessun messaggio d'eccezione grezzo esce verso l'app.
3. **Spesa riservata prima di partire (stesso coordinatore della chat):**
   - Ogni chiamata (inclusi router, riassunti, riprove e helper) passa dallo stesso `RuntimeBudgetCoordinator` (`foreground` / riserva preventiva prima del trasporto!) usato dalla chat di PampAI, così un tetto globale/di servizio regge anche con chat utente + 2 app concorrenti!
   - Una chiamata interrotta con spesa incerta si conta come spesa e non si ripete da sola.
   - Rispetta `FreeOnlyGuard` (se «Solo modelli gratuiti» è acceso).

### C. Tabella delle regole sugli strumenti (applicata in ingresso **e** in `prepareToolExecution`)
Controlla ogni riga sia costruendo il catalogo sia in `prepareToolExecution`:

| Caso | Strumenti dell'app chiamante | Letture altre app | Scritture / invii / conferme (tutti) | Strumenti telefono PampAI (contatti, calendario, notifiche, schermo, promemoria, SMS…) | Connettori / Web / Memoria |
|---|---|---|---|---|---|
| `tools = none` | no | no | no | no | no |
| `tools = caller_only` | **solo letture** | no | no | no | no |
| `tools = caller` (fidata) | letture | sì (con ricerca/catalogo) | **no** (in `.4a1` nessuna superficie conferma: `actionsEnabled = false`) | **no** (PA-21) | connettori no; web sì (`call.rules.allowsNetwork`); memoria **no** (PA-21) |
| `call.untrusted == true` (non fidata) | **solo letture** | no | no | no | tutto **no** (`allowsNetwork = false`, `allowsMemory = false`, `allowsConnectors = false`, `allowsHostTools = false`, `allowsActions = false`) |

- **Regola lettura vs scrittura:** dagli attributi dello strumento (`isAction`, `needsConfirmation`, `longRunning`, `awaitsConfirmation`); uno strumento che esporta/manda dati fuori (condividi, apri URL/invio) conta come scrittura!
- **Catalogo grezzo prima di `TracedTool` (critico per F8.123b/c):**
  - Oggi `RegistryHolder.build(...)` avvolge subito i tool in `TracedTool`. Esponi in `MountedCatalog` anche il catalogo grezzo (o un helper `RegistryHolder.forAssist(call.rules)` che filtra prima i tool locali ammessi + i `RemoteTool` grezzi con `call.rules.registry(rawRegistry)`, poi avvolge in `TracedTool`!).
  - **`TracedTool`** (in `core-assistant/.../tools/`) **deve implementare `AiToolWrapper`** (`override val wrapped: AiTool<*> get() = inner`, idealmente estendendo `DelegatingAiTool` di R34 P-20!) e delegare davvero sia `run(args, ctx)` sia `run(args, ctx, execution)` sia `describe(args, ctx)`!
  - Se `call.rules.allowsConfirmations` (per futuro `.4d`), il foglio di conferma passa da `sink.duringConfirmation { ... }`; in `.4a1` con `actionsEnabled = false` le scritture sono rifiutate prima di chiedere conferma.

### D. Contratto «non fidato» (`AiAssistExecutor.untrustedContract`) — le 7 promesse di F8.123d
Dichiara `override val untrustedContract: Int = AiAssistProtocol.UNTRUSTED_CONTRACT` (`1`) **SOLO se tutte e 7 le promesse sono implementate e coperte da test reali** (altrimenti lascialo a `0` e documenta perché nel report):
1. `call.rules.registry(...)` chiamato sul catalogo **grezzo** prima di `TracedTool`, e tutti i `call.rules.allows*` rispettati (inclusi rete/web, memoria, connettori, strumenti telefono, precaricamento e router).
2. Turno costruito con `AiAssistWriting.turn(call)` (mai doppia cornice), pronto per `call.prompt?.file(...)` quando ci sarà un file.
3. **Tutto** il lavoro della domanda gira **dentro la coroutine di `execute(call, sink)`** (nessun `runtime.scope.launch` o altro scope staccato!), così il `CoroutineContext` conserva il segno `FluidUntrusted` su orchestratore, router, strumenti remoti e rete dell'engine.
4. `AiAssistHistoryEntry.untrusted` persistito nella colonna `untrusted` di `assist_history` (e pronto per `AiAssistChatRecord.untrusted` in `.4b`/`.4c`).
5. `TracedTool` (e ogni eventuale wrapper degli strumenti in PampAI) implementa `AiToolWrapper` (`wrapped = inner`) e delega davvero `run` (2 e 3 argomenti) e `describe` all'oggetto ammesso; lo stesso catalogo filtrato vale per l'intero turno.
6. Lettori e ripieghi di PampAI usati nell'esecutore non aprono mai la rete quando `!call.rules.allowsNetwork`; le immagini nei risultati degli strumenti non passano come istruzioni.
7. Nella ricostruzione cronologia (in-memory per l'esecutore e helper pronto per `.4b`/`.2a`), ogni `Exchange` non fidato conserva e rimette il proprio `Exchange.fence` (o omette `messages`/`question` grezzi).

### E. Domande in parallelo (chat utente mai interrotta!)
- Verifica `AssistantRuntime` (`C/runtime/AssistantRuntime.kt`) e `AssistantEngine`: oggi `AssistantRuntime.submit` cancella la chat in corso.
- Le domande delle app (eseguite da `AssistExecutor`) **NON** devono mai cancellare né interferire con la chat dell'utente in `AssistantRuntime`, né condividere lo stato `live`/`activeConversationId` della UI chat! Devono poter girare in parallelo con la chat dell'utente (e fino a 2 per app / 4 in tutto secondo `AiAssistLimits`), condividendo in modo thread-safe solo:
  - `RuntimeBudgetCoordinator` (riserva spesa e tetti),
  - `Catalog` / `RemoteCatalogs` / `ModelCatalog` / `AiKeyStore` (sola lettura),
  - `UsageRepository` (contatori thread-safe).

### F. Tabella `assist_history` e migrazione Room **v8 → v9**
- In `PampaiDatabase.kt`:
  - `PAMPAI_DB_VERSION = 9`.
  - Aggiungi `@Entity(tableName = "assist_history")` (`AssistHistoryEntity`) con tutti i campi di `AiAssistHistoryEntry`:
    `requestId` (PK), `app`, `appName`, `atMillis`, `kind`, `style`, `question`, `inputChars`, `pageTitle`, `answer`, `receiptsJson`, `outcome`, `pageAddress`, `origin`, `untrusted`, con indici utili (`app`, `atMillis`).
  - Aggiungi `AssistHistoryDao` (`insert/upsert`, `listAll`, `listByApp`, `deleteById`, `deleteByApp`, `deleteAll`, `observeAll`).
  - Aggiungi `Migration(8, 9)` (o `@AutoMigration` verificata con `MigrationTestHelper`!) e **esporta `9.json`** in `core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/9.json`.
  - **`7.json` e `8.json` devono restare byte-identici!**
  - Aggiungi `Migration8To9Test` con `MigrationTestHelper` che verifica la migrazione `8 → 9` con dati realistici preesistenti in v8 e inserimento/lettura in `assist_history` (incluso `untrusted`, `pageAddress`, `origin`).
- Aggiungi `AssistHistoryStore` (implementa `AiAssistHistory`): `record(entry)` è **non bloccante** (accoda su coroutine IO con `SupervisorJob`, gestisce errori di scrittura loggando solo il codice errore senza alcun testo utente in diagnostica) e fornisce metodi per leggere/cancellare (che `.4a2` userà nella UI «Dalle app»).

---

## 3. Prove obbligatorie (rosse prima → verdi dopo)

Aggiungi `testFixtures(project(':engine-ai-bridge'))` (`AiAssistHostFixtures` di P-01, `gradle.properties` ha già `android.experimental.enableTestFixturesKotlinSupport=true`!) dove utile in `core-assistant/build.gradle` / `app/build.gradle`.
Usa nomi di metodi di test **brevi (< 50 caratteri)** per il limite di percorso Windows.

1. **Test rossi prima** (committati separatamente dopo verifica rossa via `gradle-slots`):
   - **Protocollo 3 end-to-end (Robolectric):** domanda `answer` con `Surface.ASSIST`, streaming `thinking`/`tool`/`text` su `AiAssistSink` (mai il deprecato `status`), verifica `ready = false` finché `DataStartup` non è pronto o senza chiavi.
   - **Chat utente non interrotta (parallelo):** avvia una chat utente in corso su `AssistantRuntime`/`AssistantEngine` + 1–2 domande concorrenti su `AssistExecutor` → la chat utente finisce intatta, le domande app finiscono intatte.
   - **Una prova per riga della tabella strumenti:** `tools = none`, `tools = caller_only` (solo letture caller), `tools = caller` (letture caller + altre app + web, NO azioni/scritture, NO telefono/contatti/calendario/memoria), `untrusted = true` (solo letture caller, NO altre app, NO web, NO azioni/conferme, NO memoria, NO telefono) — verificate sia in ingresso sia in `prepareToolExecution`!
   - **Tutte e 7 le promesse `untrustedContract = 1`:** inclusa verifica `TracedTool` come `AiToolWrapper` su `RemoteTool`, propagazione `FluidUntrusted` nella stessa coroutine (niente scope staccato), `AiAssistWriting.turn(call)` senza doppia cornice, persistenza `untrusted = true` in `assist_history`, `Exchange.fence`, no rete nei ripieghi.
   - **Spesa e 429:** riserva preventiva su `RuntimeBudgetCoordinator`, tetto condiviso che regge con chat utente + due app concorrenti, errore HTTP 429 tradotto in `AiAssistError.LimitReached`, cancellazione che ferma subito senza ritentare spesa incerta.
   - **Pagina solo col sì e incorniciata:** senza consenso pagina → `consent_required` (`needs = [page]`) e 0 chiamate all'esecutore; con consenso → pagina in `<page-…>` via `AiAssistWriting.turn(call)` e mai salvata nelle righe di `assist_history`.
   - **Strada effimera (`history = none` e domande normali):** con un testo sentinella riconoscibile, dopo domanda riuscita, fallita, annullata e interrotta: **zero** occorrenze del testo in `conversations`, `messages`, `runs`, WAL, memoria, file di diagnostica o file temporanei; con `history = none` anche **zero** righe in `assist_history`.
   - **`AssistGateActivity` e sicurezza chiamante:** pacchetto fuori tabella / firma non valida / chat di altro proprietario rifiutati (`Home` o `RESULT_CANCELED`, nessuna fuga d'esistenza).
   - **Migrazione Room `8 → 9` (`Migration8To9Test`):** da `8.json` reale con righe realistiche + verifica `9.json` esportato.
   - **Manifest fuso (`debug`, `prova`, `release`):** `<provider>` senza `android:process`, `exported="true"`, senza `android:permission`, `ASSIST_HOST = 3`, `AssistGateActivity` non `singleTask` con entrambi gli intent-filter.

2. **Suite completa obbligatoria via `gradle-slots` (da `D:\t3-worktrees\pampai\f12-4a1` con `$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"`!):**
   ```powershell
   $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
   Set-Location 'D:\t3-worktrees\pampai\f12-4a1'
   node 'C:\Users\casua\gradle-mcp\src\runner.ts' --nome pampai-f4a1-finale --stima 9 --progetto D:\t3-worktrees\pampai\f12-4a1 -- --no-daemon --no-watch-fs :core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest '--max-workers=2'
   ```
   *(Ricorda: passa sempre `mcp_gradle-slots_gradle_prepare` prima di ogni build!)*

3. **Verifiche artefatti finali:**
   - Parsing diretto di TUTTI i `TEST-*.xml` in `D:\pampai-build\f12-4a1\{core-assistant,feature-assistant,app}\test-results\testDebugUnitTest\`: 0 fallite, 0 errori, 0 saltate, 0 XML stale rispetto all'ultimo commit di codice.
   - `apksigner verify --verbose --print-certs` + SHA-256 su `app-debug.apk` e `app-prova.apk` in `D:\pampai-build\f12-4a1\app\outputs\apk\`.
   - `engine/` intatto (`git diff -- engine engine.properties` vuoto, sottomodulo pulito a `31ca700`).
   - `7.json` e `8.json` byte-identici, `9.json` esportato e valido.
   - Scrivi il rapporto finale in `docs/piano-4.0/F4a1-report.md` (con tabella requisiti/7 promesse, numeri XML reali, SHA-256 APK, lista commit e stato `untrustedContract`). Committa tutto sul ramo `f12/4a1-ospite`, **senza fare `git push`**.
