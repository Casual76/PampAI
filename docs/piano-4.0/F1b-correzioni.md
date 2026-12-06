# F12.pampai.1b · Primo giro di correzioni (dopo le due critiche Sol e Neon) — brief

**Prima di tutto leggi per intero `docs/piano-4.0/brief-comune.md`**, poi le due critiche indipendenti su `1f03060`:
1. `docs/piano-4.0/revisioni/F1b-critica-sol.md` (Sol xhigh: 3 Gravi, 5 Medi, 2 Piccoli)
2. `docs/piano-4.0/revisioni/F1b-critica-neon.md` (Neon xhigh: 1 Grave, 6 Medi, 3 Piccoli)

Il lavoro base di `.1b` è solido su gran parte dei 12 punti (PA-01, PA-03, `LockedVolume`, punto 7, punto 9, punto 12).
Questo giro chiude in modo netto **tutti i difetti Gravi e Medi** emersi dalle due critiche (C1–C9) più le piccole
rifiniture segnalate.

## Dove si lavora

- **Worktree:** `D:\t3-worktrees\pampai\f12-1b`, ramo `f12/1b-engine-4`, a partire dal commit `1f03060`. Lavori **solo lì**.
- **Non toccare:** `C:\VibeCoded Projects\PampAI` (`main`), `engine/`, lo schema di Room (resta alla versione 7),
  dispositivi o emulatore. Niente push.
- **Primo commit:** salva sul ramo `docs/piano-4.0/revisioni/F1b-critica-sol.md`,
  `docs/piano-4.0/revisioni/F1b-critica-neon.md` e questo brief `docs/piano-4.0/F1b-correzioni.md`.

## Le correzioni (C1–C9)

### C1 · Grave (Sol G1 · PA-24) — `musica_salva` (e qualsiasi altro strumento locale che scrive su un'app vera) spento in `debug`/`prova`

- Controlla **tutti** gli strumenti locali in `RegistryBuilder.kt` per verificare se altri (oltre a `musica_salva` in
  `MusicTools.kt` / `FluidifyClient.kt`) raggiungono app Pampa vere fuori dal ponte dei tool.
- Per `musica_salva` (che colpisce il pacchetto fisso `dev.pampa.fluidify` via MediaBrowser): nelle build di prova
  (`variant.isTestVariant`, quindi `debug` e `prova`, mai `release`):
  1. **non offrirlo al modello** in `RegistryBuilder` (le letture musicali restano offerte e funzionanti);
  2. **bloccarne anche l'esecuzione diretta** in `MusicTools` / `FluidifyClient` con lo stesso codice/messaggio di
     PA-24 (`TEST_BUILD_WRITE_OFF`, «spento nella PampAI di prova»), così nessun comando MediaBrowser raggiunge
     `dev.pampa.fluidify`.
- **Prove (rosse prima su `1f03060`, verdi dopo):** sul `RegistryBuilder` reale in variante di prova (`isTestVariant =
  true`): `musica_salva` non è offerto, una chiamata diretta a `musica_salva` non tocca `FluidifyClient`/MediaBrowser,
  le letture musicali restano offerte; in variante `release` (`isTestVariant = false`) `musica_salva` resta offerto.

### C2 · Grave (Sol G2 + Neon N-01 · PA-06) — Trascrizione vocale OpenRouter (`DualSttEngine` → `OpenRouterProvider.transcribe`) bloccata con «Solo modelli gratuiti» + coperta da `ScriptedProvider`

- In `FreeOnly.kt` (`FreeOnlyGuard.Guarded`): **ridefinisci `transcribe(audio, mime, options)`**: quando
  `AiFreeOnly.applies(settings(), inner.id)`, calcola il modello STT effettivo (`options.model` o il modello STT del
  servizio nelle impostazioni/default) e blocca l'invio (`freeModelCap = true`) se non è gratuito (controllando
  `AiFreeOnly.isFree(model, catalogue)` e `catalogue?.stt` — ricorda che `openai/whisper-large-v3` è a pagamento!).
- In `DualSttEngine.kt`: inietta `FreeOnlyGuard` e applica `.map(freeOnly::wrap)` ai provider di
  `providers.ordered(ProviderFactory.Kind.STT)` prima di passarli a `Transcriber`.
- In `app/src/diProva/.../ScriptedProvider.kt`: ridefinisci anche `transcribe(...)` quando un copione è acceso, così
  nelle prove sul dispositivo col copione acceso la dettatura non esce mai verso la rete reale (restituisce un testo
  finto dal copione oppure `AiError.Server(503)` su `errore`).
- **Prove (rosse prima, verdi dopo):** con `ProviderFactory` reale e HTTP finto, OpenRouter come unico STT o come
  riserva STT e `freeOnly = true` → **nessuna** richiesta HTTP `POST /audio/transcriptions` parte (`http wasNot Called`);
  con `freeOnly = false` la richiesta parte. Prova anche `ScriptedProvider.transcribe` col copione acceso.

### C3 · Grave (Sol G3 + Neon N-03 · PA-06) — «Solo modelli gratuiti» verificato sul tentativo effettivo (anche dopo sospensione di budget, retry 400, cambi a runtime e `openRouterFallbacks`)

- Chiudi sia Sol G3 sia Neon N-03 a due livelli:
  1. **Al confine del tentativo effettivo** (`RuntimeBudgetCoordinator.Adapter.beforeAttempt` / subito prima dell'invio
     HTTP, **dopo** l'eventuale sospensione su Room `ledger.reserve` e su ogni retry interno del client!): inietta/passa
     il controllo `FreeOnly` in `RuntimeBudgetCoordinator` in modo che `beforeAttempt` controlli la preferenza **attuale**
     (`settings()`) contro `attempt.dispatch.provider`, `attempt.dispatch.model`, **tutti** gli
     `attempt.modelCandidates` (compresi i fallback di OpenRouter!) e `attempt.webSearch`. Se `freeOnly` è diventato
     `true` durante la sospensione di `ledger.reserve`, rilascia/annulla in modo pulito la riserva (controlla
     `BudgetLedger` e `ProviderAttemptLifecycle` per non lasciare riserve appese!) e ferma il tentativo prima del POST
     HTTP.
  2. **In `FreeOnlyGuard.wrap` / `Guarded`:** se il client wrappato era stato costruito con `openRouterFallbacks` non
     gratuiti (es. turno iniziato con `freeOnly = false` e poi acceso a runtime prima dello step successivo o di
     `autoTitle`), `Guarded.check` rileva che ci sono riserve a pagamento sul client e blocca la chiamata prima del POST.
- Verifica anche il caso inverso segnalato da Sol (un turno successivo dopo aver spento `freeOnly` ricostruisce i
  provider freschi senza trattenere `NoFreeModels`).
- **Nota su Sol M5 (`RuntimeBudgetCoordinator.kt:124-126`):** non cambiare il contratto durevole di
  `RuntimeBudgetCoordinator` sulle riserve multiple in `.1b` (resta assegnato alla `.2a`), ma la guardia sopra deve
  comunque ispezionare tutti i `modelCandidates` così sarà già sicura appena `.2a` ammetterà le riserve.
- **Prove (rosse prima, verdi dopo):**
  1. sospendi un tentativo OpenRouter a pagamento durante la riserva di budget (`beforeAttempt` / `ledger.reserve`),
     accendi `freeOnly = true`, riprendi → **nessun POST HTTP** parte e nessuna riserva resta appesa;
  2. turno aperto con `freeOnly = false`, primario gratuito + `openRouterFallbacks` a pagamento, poi `freeOnly = true`
     prima dello step successivo / `autoTitle` → bloccato, **nessun POST HTTP** con fallback a pagamento.

### C4 · Medio (Sol M4 + Neon N-02 + Neon N-09b · PA-06) — `FreeOnlyStartupStep`: sorgenti complete, serializzazione con `ModelsMaintenance`, `SharedPreferences` pigro

- **Sol M4 (`PampaiApplication.kt`):** `ModelsMaintenance` non deve mai partire in parallelo a `DataStartup`
  (`FreeOnlyStartupStep`): attendi che `dataStartup.ensureStarted()` sia finito (o che D1 abbia concluso) **prima** di
  avviare `ModelsMaintenance`, così un refresh/reconcile automatico non può mai scrivere un modello a pagamento prima
  della decisione D1.
- **Neon N-02 (`FreeOnlyStartupStep.kt`):** oltre a quanto già letto, ispeziona anche:
  - il DataStore `aria_research_plans` (`AreaReadPlan.provider`/`model` e `helperProvider`/`helperModel`);
  - i job attivi (`READY`/`RUNNING`) di `aria_jobs`;
  - un modello STT OpenRouter salvato **esplicitamente** dall'utente in `settings.sttModels[ProviderId.OPENROUTER]`
    (ATTENZIONE: verifica in `AiSettingsStore.kt` come si distingue un valore salvato esplicitamente dal default
    incorporato `AiDefaults.OPENROUTER_STT = "openai/whisper-large-v3"`! Un'installazione nuova o un aggiornamento dove
    l'utente non ha mai scelto STT OpenRouter NON deve spegnere `freeOnly` solo per via del default!).
- **Neon N-09b:** apri `SharedPreferences` in modo pigro dentro `run()`, non nel costruttore `@Inject` sul filo
  principale.
- **Prove (rosse prima, verdi dopo):**
  - un aiuto a pagamento salvato in `aria_research_plans` mantiene `freeOnly = false`;
  - un'installazione nuova / aggiornamento senza scelta STT esplicita mantiene `freeOnly = true`;
  - `ModelsMaintenance` attende `DataStartup` prima di eseguire `refresh`.

### C5 · Medio (Sol M1 + Neon N-07 + Neon N-09a · PA-24) — `ProvaWrites`: metadati pre-normalizzazione, `group.parent` e `ConnectedApp.toolCount`

- In `RemoteCatalogs.kt` e `ProvaWrites.kt`:
  - valuta `ProvaWrites` combinando i metadati **grezzi** (prima di `SourceBridgePolicy.catalog`) e quelli
    **normalizzati**: se uno qualsiasi dei due dichiara `action == true`, `needsConfirmation == true` o
    `longRunning == true`, lo strumento è una scrittura (così `SourceBridgePolicy` non può mai azzerare un nuovo tool di
    scrittura di `cv`/`fluidify` prima di `ProvaWrites`);
  - in `ProvaWrites.writes` risali l'intera catena `group.parent` (con un `HashSet` anti-ciclo) invece del solo gruppo
    immediato;
  - verifica come `BridgeProtocol.kt:175-185` gestisce eventuali campi assenti: mantieni funzionanti le letture reali
    delle app Pampa (che dichiarano `action = false`, `needsConfirmation = false`), ma tratta come scrittura qualunque
    tool con gruppo sconosciuto/assente o nome non presente nel catalogo grezzo;
  - aggiorna `ConnectedApp.toolCount` (`RemoteCatalogs.kt:123`) perché conti gli strumenti **effettivamente montati**
    dopo `ProvaWrites.offered(...)` (Neon N-09a).
- **Prove (rosse prima, verdi dopo):**
  - un nuovo tool di scrittura (`action = true`, `needsConfirmation = true`) su un host reale `cv` o `fluidify` assente
    da `SourceBridgePolicy.writes` viene bloccato da `ProvaWrites` sia in offerta sia in esecuzione diretta;
  - un tool in un sottogruppo il cui `group.parent` ha `action = true` viene bloccato da `ProvaWrites`;
  - `ConnectedApp.toolCount` esclude le scritture bloccate in variante di prova.

### C6 · Medio (Neon N-04 · PA-04) — `RECORD_AUDIO` controllato/richiesto anche su avvio vocale da scorciatoia/tile/handoff e letto al clic

- In `PampaiRoot.kt` (`EntryRequest.voice == true`): verifica `Microphone.granted(context)` prima di chiamare
  `chat.startVoice()`; se manca il permesso, lancia `ActivityResultContracts.RequestPermission()` per
  `Manifest.permission.RECORD_AUDIO` (su «sì» chiama `chat.startVoice()`, su «no» chiama `chat.microphoneDenied()`),
  evitando l'errore fuorviante `FailureKind.MICROPHONE`.
- In `AssistantComposer.kt:70, 138`: leggi `Microphone.granted(context)` dentro `onClick` al momento del clic, non
  memorizzato in composizione.
- **Prove (rosse prima, verdi dopo):** avvio con `EntryRequest(voice = true)` senza permesso chiede `RECORD_AUDIO` e su
  rifiuto mostra `Microphone.DENIED`; revoca del permesso tra composizione e clic fa richiedere il permesso al clic.

### C7 · Medio (Sol M3 + Neon N-06 · PA-05) — Serializzazione stili Aria, nessuna sovrascrittura di «Su misura» al re-verify, test deterministico

- In `AssistantSettingsViewModel.kt`:
  - serializza tutte le scritture di stile (`applyModelStyle`, `saveModelStyle` e la riapplicazione post-verifica) con un
    unico `Mutex` (e un numero di generazione monotono se serve scartare riapplicazioni stantie), così due tocchi
    ravvicinati non possono mai intrecciare i 5 `DataStore.edit` né sovrascrivere una scelta più recente;
  - in `saveAndVerify`: leggi prima dello stato `verified` se il servizio era già verificato (o controlla se i modelli
    correnti seguono ancora lo stile scelto rispetto a «Su misura»): se l'utente ha personalizzato i modelli in «Su
    misura» o sta solo riverificando una chiave già configurata, **non** sovrascrivere i suoi modelli col piano dello
    stile! Riapplica lo stile solo quando entra una chiave **nuova** (prima non verificata) con uno stile esplicitamente
    scelto e non «Su misura» (o comunque senza sovrascrivere una scelta manuale).
- In `ModelStyleWiringTest.kt`: elimina il busy-wait `compose.waitUntil` nelle prove che non montano `compose.setContent`
  (attendi in modo deterministico il completamento del `Job` / `StateFlow` del ViewModel).
- **Prove (rosse prima, verdi dopo):**
  - due chiamate ravvicinate (`applyModelStyle(ACCURATE)` + `applyModelStyle(FAST)` o `saveModelStyle(freeOnly = true)`)
    terminano sempre coerenti con l'ultima scelta;
  - `saveAndVerify` su un servizio già verificato con modelli personalizzati («Su misura») conserva i modelli scelti
    dall'utente.

### C8 · Medio (Sol M2 + Neon N-08 · PA-18) — `CopioneReceiver`: sicurezza store chiavi e CLI coerente

- **CLI (`CopioneReceiver.kt`):** accetta in modo coerente sia `--es op status`, sia `--es op off` / `--es copione
  spento`, sia `--es op on --es copione testo|strumento|errore` / `--es copione testo|strumento|errore` (e documenta
  esattamente la CLI reale nel report!).
- **Store delle chiavi (Sol M2 + Neon N-08):**
  - serializza i comandi di `CopioneReceiver` con un `Mutex` (e, in `debug`, coordina il lock con `KeysImportReceiver`
    se entrambi accedono ad `AiKeyStore`, oppure — soluzione ancora più pulita se la UI non si blocca senza chiave in
    `AiKeyStore` — controlla se `CopioneAi` può fornire il provider finto senza toccare `AiKeyStore`! Verifica tutti i
    punti della UI che controllano `AiKeyStore` prima di decidere);
  - se si continua a usare la chiave finta in `AiKeyStore`:
    1. imposta `state.fakeKeyOurs = true` **prima** di scrivere `chiave-finta-del-copione` (chiude la finestra di crash);
    2. allo spegnimento (`off`/`spento`), rimuovi la chiave finta (solo se il valore coincide esattamente con
       `FAKE_KEY`) **prima** di spegnere il copione (così nessun provider reale vede mai la sentinella);
    3. controlla `verified == true` (non solo `present == true`) per evitare che una chiave non verificata lasci
       `ProviderFactory.ordered` vuoto, salvando la chiave finta solo su un provider libero (senza sovrascrivere mai una
       chiave reale esistente, neanche non verificata!).
- **Prove (rosse prima, verdi dopo):** `--es op off` funziona; con chiave reale presente (anche non verificata) non la
  sovrascrive né la cancella; crash simulato tra `fakeKeyOurs = true` e `saveFake` seguito da `off` non lascia la
  sentinella nello store e non tocca chiavi reali; `off` rimuove la sentinella prima di spegnere il copione.

### C9 · Medio (Neon N-05 · PA-08) — `PampaiLanguage`: non toccare `applicationLocales` su telefoni già italiani + prova su API < 33

- In `PampaiLanguage.kt` su Android 13+: allinea il codice al KDoc! Se la lingua di sistema è già italiana (`it-*`, es.
  `it-IT` o `it-CH`) e `manager.applicationLocales.isEmpty`, **non** sovrascrivere `applicationLocales` con `"it"`
  (lascia intatta la locale `it-IT`/`it-CH` senza IPC superflui al primo avvio). Imposta `"it"` quando il sistema non è
  italiano (o se `applicationLocales` era stato impostato su una lingua non italiana).
- Aggiungi prove Robolectric su **API < 33** (`@Config(sdk = [31], qualifiers = "en-rUS")`) in `ItalianOnEnglishPhoneTest`
  che coprano il percorso senza `LocaleManager` (`wrap`, `applyTo`, `onConfigurationChanged`, `FluidLanguage.of`,
  `FluidLanguage.current`, notifica, foglio consenso, etichetta Compose).

## Build e verifica finale

- Tutte le build **dalla coda `gradle-slots`** (`gradle_prepare` / `runner.ts`), da dentro `D:\t3-worktrees\pampai\f12-1b`:
  1. **Prima:** commit delle nuove prove rosse (C1–C9) sul codice di `1f03060` e lancio mirato per verificare che
     falliscano davvero sui difetti segnalati.
  2. **Poi:** le correzioni C1–C9 + giro intero finale con `--rerun` sui test:
     `:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest --continue`.
- Verifica gli APK (`app-debug.apk`, `app-prova.apk`) e il manifest `release`: SHA-256, `apksigner verify`, firma
  identica non-debug, `RECORD_AUDIO`, `localeConfig`, `CopioneReceiver` presente in `debug`/`prova` (con `DUMP`) e
  assente da `release`, `KeysImportReceiver` assente da `prova` e `release`. Non installarli.

## Quando è finita

- Commit puliti sul ramo `f12/1b-engine-4` (co-autore `Co-Authored-By: Gemini 4 Neon <noreply@google.com>`):
  1. le due critiche (`F1b-critica-sol.md`, `F1b-critica-neon.md`) + questo brief (`F1b-correzioni.md`);
  2. le prove rosse C1–C9 su `1f03060`;
  3. le correzioni C1–C9 + eventuali prove verdi aggiuntive;
  4. il report `docs/piano-4.0/F1b-correzioni-report.md` (tabella C1–C9, esito prove rosse, giro finale verde con
     conteggi per modulo, SHA-256 degli APK, verifica `PreRouter`/`LockscreenPolicy` per N-10 e CLI esatta di
     `CopioneReceiver`).
- Messaggio finale breve con ultimo commit, tabella C1–C9, conteggi prove e SHA-256 dei due APK.
