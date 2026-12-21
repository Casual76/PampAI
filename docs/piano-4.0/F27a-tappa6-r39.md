# F12.pampai.27a · Tappa 6 sulla R39 — variante di prova, integrazione e build

Vale insieme a `F27a-brief.md` (§ 9 tappa 6, § 10), `F27a-report.md` (Tappe 1–5) e `brief-comune.md`. Dove dicono cose
diverse, vince questo file.

- **Ramo:** `f12/27a-modifica-foto`, worktree `D:\t3-worktrees\pampai\f12-27a`, build in `D:/pampai-build/f12-27a-r39`.
- **Base:** chiusura Tappa 5 (`ad3fec9b` + aggiornamento rapporto, 2ª revisione **REGGE**, 3.079 prove verdi, 0 errori lint).
- **Invarianti da non rompere:**
  - `engine/` (R39 `d5aacc8d`) **non si tocca mai**.
  - Room resta alla **v18**, nessuna migrazione né cambio schema.
  - **`DataStartupWiringTest`** e **`PromptTokenBudgetTest`** restano verdi; **`strictToolExecution = true`** resta intatto su ogni percorso dell'orchestratore.
  - **Niente dispositivi, niente Tab S9, niente installazioni, niente chiavi vere, niente invii reali, niente push, mai leggere o stampare `local.properties`.** (Il collaudo su Tab S9 aspetta il tag engine **R39.1**.)

## Cosa costruisce la Tappa 6

### 0. Ritocco minore chiuso dalla 2ª revisione Tappa 5 (`core-assistant`)
- In `core-assistant/.../assist/foto/PhotoEditSettings.kt` (`currentGeminiKeySince`): spostare `val fp = store.fingerprint(ProviderId.GEMINI) ?: return null` **dentro** `KeyStoreWriteLock.mutex.withLock` (allineato a `ModelliFoto.kt:211` e `TranscriptionBilling.kt:34-37`).

### 1. Variante di prova: `CopioneAi`, `ScriptedProvider` e `FaultyProvider` (`app/src/diProva` e `app/src/debug`)
I decoratori `ChatProvider by real` oggi **nascondono `ImageEditProvider`**: con un copione acceso (o con un guasto armato in debug), `pronto?.provider as? ImageEditProvider` torna `null` e la modifica delle foto non parte.

- **`app/src/diProva/.../prova/CopioneAi.kt` e `ScriptedProvider.kt`:**
  - Quando `provider is ImageEditProvider` (Gemini, OpenRouter), `CopioneAi.decorate(provider)` restituisce un `ScriptedProvider` che implementa anche `ImageEditProvider` (mentre per i servizi che non modificano foto come Groq e Mistral **non** espone `ImageEditProvider`).
  - Quando il copione è **spento** (`state.copione == null`), `CopioneAi.decorate(provider)` restituisce il client `real` identico (`=== real`).
  - Con il copione **acceso**:
    - **`listModels()`**: conserva `savedCatalogue()` se presente; quando manca e `id in ModelliFoto.SERVIZI_FOTO`, espone modelli foto finti coerenti nel campo `ModelCatalogue.image` (es. `gemini-3.1-flash-lite-image` su Gemini; un modello gratuito e uno a prezzo ignoto su OpenRouter) così l'intero flusso Impostazioni → Modifica foto funziona offline senza rete.
    - **`editImage(request: ImageEditRequest): ImageEditResult`**: **mai toccare la rete** (zero chiamate su `real`!) e percorrere davvero il ciclo di vita pubblico di `engine-ai` (`ProviderExecutionContext`, `ProviderTransportStart`, `ProviderAttempt` con `ProviderAttemptKind.IMAGE_EDIT`, `ProviderDispatch`, `ProviderSettlement`, `ProviderAttemptOutcome`, `ProviderDispatchCertainty`, `ProviderAdmissionDenied`, `ProviderObserverFailure`):
      1. chiama `beforeDispatch` e `beforeAttempt` sugli osservatori (se `beforeAttempt` nega o lancia, rilancia senza chiamare `afterAttempt`, come `ProviderWireAttempt`);
      2. chiama `ProviderTransportStart.onDispatch(attempt)` (scrive `dispatchAtMillis` durevole in Room tramite `RuntimeBudgetCoordinator.PhotoLane`!) e marca `MAY_HAVE_DISPATCHED`;
      3. simula l'esito secondo il `Copione`:
         - `LENTO` / `LENTISSIMO`: pausa (iniettabile/azzerabile nelle prove tramite `pause`) rispettando cancellazione cooperativa;
         - `ERRORE`: 503 (`AiError.Server(503, ...)`, `RESPONSE_RECEIVED`);
         - `LIMITE_BREVE` (20 s, 1ª chiamata) / `LIMITE` (75 s, 1ª chiamata) / `LIMITE_GIORNO` (432 s): 429 reale via `AiErrorMapper.map` con `retry-after`, `RESPONSE_RECEIVED` e `rateLimit` (così `RuntimeBudgetCoordinator` registra il cooldown e `usage_events.rateLimited = true`!);
         - `CHIAVE`: 401 (`AiErrorMapper.map(401, ...)`, `RESPONSE_RECEIVED`);
         - `RETE`: `AiError.Network(...)` (`MAY_HAVE_DISPATCHED`, così si esercita anche l'invio dubbio `OrigineCosto.INCERTO`!);
         - altri copioni (`TESTO`, `LUNGO`, ecc., e 2ª chiamata di `LIMITE`/`LIMITE_BREVE`): genera byte PNG validi e decodificabili (sintetici, senza metadati EXIF/GPS/XMP), `RESPONSE_RECEIVED`, `httpStatus = 200`, `Usage` coerente;
      4. nel blocco `finally` dentro `withContext(NonCancellable)`, chiama `afterAttempt(ProviderSettlement(...))` così `RuntimeBudgetCoordinator` chiude `aria_attempts` e inserisce l'unica riga `usage_events`.
  - Mantenere intatti `CopioneReceiver.FAKE_PROVIDER = ProviderId.GROQ` e il comportamento di tutte le prove `Copione*Test` esistenti.
- **`app/src/debug/.../debug/FaultyProvider.kt` e `FaultInjector.kt`:**
  - Quando `provider is ImageEditProvider` e un guasto è armato su quel provider, preservare `ImageEditProvider` (sottoclasse/decoratore che implementa `ImageEditProvider` delegando `editImage` a `real` senza mai nasconderlo dietro `ChatProvider by real`). Con nessun guasto armato `FaultInjector.decorate` restituisce già `provider` identico (`=== provider`).

### 2. Le 4 prove richieste dalla Tappa 6 (§ 9 & § 10)
Tutte viste **rosse prima della protezione reale** (senza cambiare costanti usate dalle prove), poi **verdi**:

1. **`copioneFotoSenzaReteConBudget`** (`app/src/testDebug/.../prova/`):
   - Verifica che con copione acceso su Gemini e OpenRouter, `CopioneAi.decorate(real)` implementi `ImageEditProvider` (mentre Groq/Mistral no) e che con copione spento torni `=== real`.
   - Esegue il percorso vero `ModelliFoto` + `InvioFoto` + `RuntimeBudgetCoordinator.photo(...)` + `PampaiDatabase` con un `real` mockato che fallirebbe immediatamente a ogni chiamata di rete:
     - copione `TESTO`: **0 chiamate su `real`**, foto PNG valida restituita, `dispatchAtMillis` scritto sulla ricevuta, `aria_attempts` saldato, 1 riga `IMAGE_EDIT` in `usage_events`;
     - copione `LIMITE_BREVE` (429): `AiAssistException(LimitReached)` con `attesaMillis`, cooldown scritto in `aria_cooldowns`, `usage_events.rateLimited == true`, 0 chiamate su `real`;
     - copione `ERRORE` (503) e `RETE` (`OrigineCosto.INCERTO`): errori tradotti sicuri, conto chiuso correttamente, 0 chiamate su `real`;
     - `FaultInjector` armato su Gemini/OpenRouter conserva `ImageEditProvider` (e disattivato torna `=== real`).
2. **`jpeg50MpConMaschera`** (`app/src/test/...` o `core-assistant/src/test/...`, con `@GraphicsMode(NATIVE)` / Robolectric Android reale):
   - Una sola prova col **codec Android reale** (`AiAssistBitmapImageCodec`, `BitmapFactory`, `Bitmap`, `ExifInterface`):
     - costruisce un **JPEG sintetico 8.000 × 6.250 px (50 MP) entro 20 MiB** con metadati **GPS, EXIF e XMP** reali nei byte in ingresso, più una **maschera PNG valida ≤ 4 MiB** con proporzioni coerenti;
     - attraversa l'intero percorso PampAI (`OspiteFoto` + `AiAssistImageEditHost` + `AiAssistBitmapImageCodec` + `InvioFoto` con editor finto controllabile);
     - misura e verifica **memoria Java (prima/picco/dopo), memoria nativa (`Debug.getNativeHeapAllocatedSize()`), tempi** (riportandoli nei log del test / in `F27a-report.md`);
     - asserisce che sia i byte inviati al modello sia la copia finale consegnata siano **≤ 16 MP** e **≤ 20 MiB**, con **zero metadati GPS, EXIF e XMP** (verificati sia con `ExifInterface` sia cercando i marker/stringhe GPS/EXIF/XMP nei byte grezzi!), e che tutti i file temporanei di ingresso siano eliminati a fine lavoro.
3. **`altraAppNonLeggeNeRitiraLaCopia`** (`app/src/test/...`, attraverso `PampaiAssistHost` / `ContentProvider` Android e `AiAssistResultRegistry` reali con UID controllabili):
   - Completa una modifica foto per MyCloud Gallery (UID A), ottenendo `resultId` e `uri` della copia;
   - Verifica che una seconda app ammessa (es. Fluid Keyboard o Pampa Notes, **UID B diverso**, anche firmata uguale!) **non possa né leggere** (`openFile`, metadati, `image_edit_status` sull'`opId` di Gallery) **né ritirare/rilasciare** (`release_image_edit`) la copia di Gallery, e che la copia di Gallery resti integra e leggibile dal solo UID A proprietario.
4. **`riavvioConCopiaERilascioDoppio`** (`app/src/test/...` o `core-assistant/src/test/...`):
   - Attraverso il grafo vero `PampaiAssistHosting` (dopo `DataStartup.usable`): completa una modifica foto per MyCloud Gallery scrivendo ricevuta in `assist_image_edit_receipts`, voce in `assist_results` e file fisico in `noBackupFilesDir/results/edit/`.
   - Smonta il primo grafo (simulando la morte del processo di PampAI) e costruisce un **nuovo `PampaiAssistHosting` a freddo** sullo stesso DB Room e sulla stessa cartella file (verificando che prima di `DataStartup.usable` le foto non siano esposte e dopo sì).
   - Dopo il riavvio:
     - `image_edit_status(opId)` riconsegna ancora la copia valida entro 1 ora (`done`) con lo stesso SHA-256 e i byte integri;
     - il primo `release_image_edit(opId)` elimina il file fisico e la voce dall'indice, mantenendo `usage_events` e la ricevuta (`spent = true`, `released = true`);
     - il **secondo `release_image_edit(opId)`** (rilascio doppio / ripetibile) risponde pulitamente senza errori;
     - dopo il rilascio né `openFile` né `image_edit_status` riconsegnano più la copia.

### 3. Build, APK firmati, DEX e regressioni (§ 10)
Sempre tramite `gradle-slots`, da dentro `D:\t3-worktrees\pampai\f12-27a` con `-Ppampai.buildRoot=D:/pampai-build/f12-27a-r39`:
1. **Suite completa 3 moduli** (`--rerun` dopo ciascuno dei tre task: `:app:testDebugUnitTest --rerun :core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun`), verificando in particolare negli XML freschi:
   - tutte e 4 le prove nuove della Tappa 6 verdi,
   - `DataStartupWiringTest`, `PromptTokenBudgetTest`, regressioni `.6d`, Notes, dettatura, import verdi,
   - `strictToolExecution` invariato.
2. **`lintDebug` 3 moduli** (`:app:lintDebug :core-assistant:lintDebug :feature-assistant:lintDebug`): **0 errori e 0 avvisi nuovi nei file toccati**.
3. **APK e controllo DEX:**
   - `:app:assembleDebug` (include automaticamente `:app:verificaMetodiDexDebug`): registrare il metodo più grande totale e `Ldev/pampa/` da `D:/pampai-build/f12-27a-r39/app/reports/dex-metodi/debug.txt`.
   - `:app:assembleProva` (include automaticamente `:app:verificaMetodiDexProva`, con R8 acceso): registrare percorso APK, dimensione, SHA-256 e i metodi più grandi da `D:/pampai-build/f12-27a-r39/app/reports/dex-metodi/prova.txt` (verifica anche che la firma APK sia presente se `pampa.jks` è configurato — **senza mai leggere o stampare `local.properties`**).

## Consegna e chiusura
- Commit piccoli e puliti sul ramo `f12/27a-modifica-foto`, in italiano, con `Co-Authored-By: Gemini 4 Neon <noreply@google.com>`.
- Aggiornare `docs/piano-4.0/F27a-report.md` aggiungendo in cima la sezione **Tappa 6** (commit, tabella delle 4 prove e come sono state viste rosse, misure memoria/tempi di `jpeg50MpConMaschera`, numeri XML freschi di suite e lint, esito `assembleDebug`/`assembleProva`/`verificaMetodiDex`, SHA-256 dell'APK `prova`, fallimenti incontrati, cosa resta per il collaudo Tab S9 dopo engine R39.1, dove attaccare per primi in revisione).
- Albero pulito (`git status --short` vuoto), `git diff --check` pulito, `engine/` e `core-assistant/schemas/` invariati, nessun push.
- Alla chiusura reale, inviare un messaggio riepilogativo diretto al thread padre `mcp:b2baa476-2290-4273-bd30-ff7656eab772` tramite `t3_thread_send`.
