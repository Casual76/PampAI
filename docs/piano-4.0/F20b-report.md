# Report — F12.pampai.20b · Comandabile dalla chat

- **Ramo:** `f12/20b-comandabile` (da `c60528f7`, il brief, su `main` dopo il merge della `.20a`).
- **Commit del codice:** `97d52e3` · questo report nel commit successivo.
- **Engine:** intatto a `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`git -C engine status --short` vuoto).
- **Room:** fermo a **v15**, nessuno schema toccato (`7.json…15.json` invariati). Le card dei cambi vivono in
  `messages.memoryNoticesJson`, con campi facoltativi nuovi di `PersistedMemoryNotice`; la cronologia dei cambi sta in una
  sezione cifrata di `FluidVault`.
- **File protetti:** `docs/piano-4.0/piano.md`, `engine.properties`, `settings.gradle` e `app/src/main/AndroidManifest.xml`
  sono invariati; **zero permessi nuovi**.
- **`:core-assistant` resta Compose-free.** Zero import Compose / `engine-ui` / `engine-ai-ui` in `core-assistant/src/main/kotlin`.
- **Nomi dei `@Test` nuovi:** tutti sotto i 50 caratteri (75 nuovi test, il più lungo ne ha 40: `openRouterPaidServiceRefusedWhenFreeOnly`).

## 1. Commit

| Commit | Contenuto |
|--------|-----------|
| `7c1baef` | feat(core): catalogo unico, `imposta`, `impostazioni_pampai` riscritto, classi A/B, cinture, `SettingChangesStore` cifrato, «annulla» locale, prompt/PreRouter, prove del core |
| `97d52e3` | feat(ui): card dei cambi in chat e nel pop-up, pagina «Cosa ho cambiato» sotto «Aria e tu», rotta e aperture di pagina, prove della UI |
| (questo) | docs: report |

## 2. Cosa c'è, pezzo per pezzo

### 2.1 Il catalogo unico (`settings/PampaiSettingCatalog.kt`)
- **32 voci** in 11 sezioni (`servizi`, `modelli`, `voce`, `chat`, `azioni`, `aspetto`, `memoria`, `notifiche`, `permessi`,
  `chiavi`, `cancellazioni`). Ogni voce ha `key`, `title`, `section`, `aliases`, `allowedValues`, `settingClass` e
  `reversible`.
- Per classe: **22 `IMMEDIATE`** (tutta la tabella § 2.1 del brief), **8 `CONFIRM_TAP`** (`tetto_spesa`, `chiavi`, le 4
  cancellazioni, `consenso_app`, `permesso_android`) e **2 `CONDITIONAL`**:
  - `solo_gratuiti`: subito se lo si accende, col tocco se lo si spegne;
  - `modello`: subito se è gratuito o già pagato, col tocco se è un modello OpenRouter nuovo a pagamento.
- `impostazioni_pampai` legge il catalogo per sezioni. `imposta` ne prende le chiavi per l'`enum` del suo schema stretto,
  più `ultimo` per `azione = "annulla"`.

### 2.2 `imposta` (`tools/aria/ImpostaTool.kt`) e i pezzi dietro
- **Schema stretto (PA-03):**
  - `chiave` è un `enum` del catalogo;
  - `valore` è una stringa;
  - `ambito` è `chat` / `predefinito`;
  - `azione` è `imposta` / `aggiungi` / `togli` / `ripristina` / `annulla`;
  - `motivo` è facoltativo;
  - `additionalProperties:false`.
- Flag: `isAction = false`, così `azioni` si riaccende anche da spente; `awaitsConfirmation = true`.
- **`SettingChangePlanner`** valida il valore, legge lo stato di prima, decide la classe e costruisce le operazioni
  (`SettingOp`) con le etichette prima/dopo e i payload per l'annullamento. Non contiene mai segreti.
- **`SettingChangeExecutor`** applica le operazioni sotto un `Mutex`, scrive il record, crea la card e annulla davvero:
  - se il valore attuale non è più quello scritto da Aria, il cambio diventa «superato» e non sovrascrive niente;
  - sa annullare per id (dalle card e dalla pagina), l'ultimo cambio (`ultimo`) e i cambi della chat negli ultimi 5 minuti
    (l'«annulla» a voce).
- **`SettingComponents`** e **`SettingPorts`** collegano gli store veri:
  - `PampaiSettingsStore`, `EngineSettingsStore`, `AiSettingsStore`, `ModelSelection`, `PersonalityStore`,
    `MemoryRepository`, `AiAssistHost`, le conversazioni;
  - gli store vanno dietro porte iniettate, così le prove usano `FakeSettingPorts`.
- **Classe B:** passa sempre da `ctx.confirmSafety("imposta", …)`, e `"imposta"` è in `PampaiConfirmationGate.NEVER_TRUSTED`.
  - `modello` a pagamento con `freeOnly` acceso dichiara nel foglio che spegnerà anche «Solo modelli gratuiti»; Annulla
    ripristina sia il modello sia `freeOnly`.
  - Le cancellazioni lasciano una card di ricevuta senza Annulla e una voce «Non annullabile».
- **Preferenze nuove in `PampaiSettingsStore`, tutte rispettate davvero:**
  - `todaySections` (assente = meteo + trasporti);
  - `webSearchViaProvider` (assente = vero). In `AssistantEngine` vale il flag remoto **e** questa preferenza, quindi il
    kill-switch remoto vince ancora;
  - `replyNotifications` (assente = vero), letta da `AssistantNotifications.showResult`.

### 2.3 Le cinture (brief § 3)
1. **Contesti vietati, prima di ogni validazione o conferma:** altra app o `Surface.ASSIST` (PA-21), telefono bloccato, chat
   temporanea, riscrittura («Rigenera ▾»), turno privato. Nessuno store viene toccato.
   - Il motore passa `settingChanges` al contesto solo se `!fromExternalApp`.
   - `imposta` non è in `AssistToolTable`.
2. **Bloccato:**
   - `impostazioni_pampai` è in `LockscreenPolicy` e da bloccato legge il catalogo senza nomi di app né dati personali, con
     la nota che da bloccato non si cambia niente;
   - `imposta` e `aggiorna_personalita` restano esclusi;
   - nella categoria `aria` bloccata c'è solo `impostazioni_pampai` (`LockscreenPolicyTest.settingsReadableButNotChangeable`).
3. **Limiti per messaggio:** al più 3 cambi e 6 tentativi, sotto `ctx.withSettingsLock`. Il 4° cambio è rifiutato anche con
   chiamate parallele.
4. **Provenienza:** usa `PersonalityProvenance.classify(…)`. Dopo una lettura esterna il record e la card portano
   «Dopo aver letto ‹fonte›» e `sticky = true`:
   - la card resta finché l'utente non tocca «Chiudi», e la scelta sopravvive al riavvio;
   - nella classe B la fonte compare anche nel foglio di conferma («Dopo aver letto ‹fonte›.»);
   - per `come_risponde` vale anche DC-18 della `.20a`: dopo mail, notifiche, schermo o messaggi di altri cambia solo se è
     la domanda dell'utente a chiederlo in modo esplicito.
5. **Segreti:** un `valore` o `motivo` che sembra una chiave (`AiMemoryPolicy.looksSecret`) è rifiutato **su ogni
   chiave**, non solo su `chiavi`; non viene salvato né ripetuto. Anche gli argomenti nella traccia degli strumenti
   (`ToolSupport`) mascherano i valori che sembrano segreti.

### 2.4 La voce e l'«annulla» locale
- A voce, dopo un cambio reversibile, l'output di `imposta` dice al modello:
  `a voce: rispondi in breve con: Fatto. Di' "annulla" per tornare indietro.`
- **«annulla» locale in `AssistantEngine`:** gira prima dei comandi rapidi, a voce e in chat, solo se il telefono non è
  bloccato, la domanda non viene da un'altra app, la chat non è temporanea e non è una riscrittura.
  - Riconosce solo le frasi brevi di annullamento puro di `SettingUndoPhrases` («annulla», «torna indietro», «rimetti
    com'era», «annulla l'ultimo cambio»…, con al più «Aria» / «ok» / «per favore» intorno).
  - Se in questa chat ci sono cambi reversibili e non annullati negli ultimi 5 minuti, li annulla davvero, aggiorna le card
    e risponde da sé, a zero gettoni.
  - Altrimenti la domanda passa al modello come sempre (`SettingVoiceUndoEngineTest.plainAnnullaWithoutChangesAsksModel`).
- Le frasi più lunghe («annulla il cambio del tema») passano da `imposta` con `azione = "annulla"`.

### 2.5 `SettingChangesStore` (cifrato, Room v15)
- Sezione `FluidVault` `aria-setting-changes` (`VaultAccess.Device()`), file `setting-changes.json`. Implementazioni
  `VaultSettingChangesFiles` e `InMemorySettingChangesFiles`.
- I record hanno tutti i campi del brief. Il limite è di **200** voci: le più vecchie escono.
- **Fail-safe:** se la lettura fallisce (decifratura, JSON rotto), il file non viene mai cancellato né riscritto.
  - Lo store espone `readOnlyProblem` e rifiuta i cambi nuovi, perché non si potrebbero annullare.
  - Al prossimo uso o con «Riprova» rilegge.
  - Se una scrittura fallisce, il cambio viene riportato indietro.

### 2.6 Le card (chat e pop-up)
- `PersistedMemoryNotice` ha `KIND_SETTING_CHANGED`, i campi `setting*` facoltativi e `isSettingChange`; le righe vecchie si
  leggono come prima.
- `SettingNoticeCard`:
  - mostra il riassunto («Ho spento i suggerimenti»), `prima → dopo`, ed eventualmente «Dopo aver letto ‹fonte›»;
  - pillole **Annulla** (se reversibile e non annullato), **Cronologia** (apre «Cosa ho cambiato») e **Chiudi** (sticky o
    già annullata);
  - stati «Cambio annullato» e «Non si può annullare»;
  - un nodo TalkBack con liveRegion e azioni;
  - al più 3 card per messaggio, **mai** raggruppate in `MemoryChangesCard`.
- Su un messaggio con card dei cambi il consiglio del modello non compare. `UtilityChats` tiene la chat in cronologia: la
  card dei cambi conta anche su un turno con la torcia, perché `imposta` non è fra gli strumenti effimeri.
- **In chat:**
  - `AnswerChipRow`, `ChatMessages`, `ChatRoute`;
  - `ChatViewModel.undoSettingNotice` e `dismissSettingNotice`, che passano da `engine.settingChanges`.
- **Nel pop-up:** `SessionCard` riceve `SessionSettingActions`, con gli stessi Annulla e Chiudi tramite `SessionController`.
  «Cronologia» apre l'app su «Cosa ho cambiato».

### 2.7 La pagina «Cosa ho cambiato» e le aperture di pagina
- `SettingsDirectory`: voce `cambi` in «Aria e tu», fra «La personalità di Aria» e «Ricordi», con le parole di ricerca del
  brief e il tag `settings-cambi`.
- `PampaiRoot`:
  - rotta `Routes.SettingChanges = "setting-changes"`;
  - `openSettingsSection("cambi")` e il chip `[[impostazioni:cambi]]` la aprono.
- `SettingChangesRoute` e `SettingChangesViewModel`:
  - `FluidScreen` con `FluidAmbient(Primary)` e una `FluidListGroup(glass = true)`;
  - ogni riga ha data, titolo, `prima → dopo`, «Dopo aver letto…», uno stato («Annullato» / «Superato» /
    «Non annullabile») e il tasto **Annulla** da 48 dp;
  - stato vuoto e stato cassaforte illeggibile con «Riprova».
- **Aperture di pagina chieste da `imposta`** (`chiavi`, `permesso_android`, le pagine di PampAI):
  - passano dal bus `SettingsPageRequests` del core;
  - nell'app, `PampaiRoot` apre la sezione (`assistente` apre il ruolo di Android, `consensi` apre le app collegate);
  - nel pop-up, `PampaiSession` espande l'app sulla sezione;
  - le pagine di Android le apre `SystemSettingsPages` con un intent;
  - in tutti i casi la risposta porta anche il chip della pagina.

### 2.8 Prompt e PreRouter
- `PromptContext.settingsTool` vale `!external && !locked && !temporary`. Se è vero, nelle «Regole:» entra una riga sola:
  `` - Impostazioni di PampAI: `impostazioni_pampai` le legge, `imposta` le cambia. `` Le regole sulle classi stanno nella
  descrizione di `imposta` (vedi § 4). `PROMPT_VERSION = "20b.1"`.
- PreRouter: una regola nuova del gruppo `aria`, con parole mirate (suggerimenti, aptica, riserva automatica, solo
  gratuiti, tetto di spesa, azioni fidate, tema scuro/chiaro/nero, usa Gemini/Groq/OpenRouter, cambia modello/voce/tema,
  cosa hai cambiato, dammi del tu…). Ho lasciato fuori di proposito il generico `impostazion\w*`, così «apri le impostazioni
  del…» resta ad `APRI`. Le prove di non regressione verificano che «metti la vibrazione» resti a `SISTEMA`, «leggi le
  notifiche» a `NOTIFICHE`, «apri le impostazioni del wifi» ad `APRI` (in nessuno dei tre casi entra `aria`) e che
  sveglia, calcolo e meteo non cambino.

## 3. Verifica fresca

Tutto su Cloud VM, attraverso gradle-slots, con `--no-daemon --no-watch-fs --max-workers=2
-Ppampai.buildRoot=/home/builder/pampai-build/active`, sull'albero del commit `97d52e3`.

### 3.1 Test unitari (XML freschi)

Comando: `:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest --rerun --continue`,
dopo aver svuotato le tre cartelle `{core-assistant,feature-assistant,app}/test-results/testDebugUnitTest`.
Risultato: **BUILD SUCCESSFUL** in 5 min 10 s (`pampai-20b-full-tests-2`).

| Modulo | Classi | Test | Fallimenti | Errori | Saltati |
|--------|--------|------|------------|--------|---------|
| `:core-assistant` | 165 | 1.337 | 0 | 0 | 0 |
| `:feature-assistant` | 110 | 777 | 0 | 0 | 0 |
| `:app` | 19 | 141 | 0 | 0 | 0 |

**Come ci sono arrivato.** Questa è la seconda corsa intera. La prima, sullo stesso codice salvo due file di prova, aveva:
- un rosso nel core, `RegistryHolderTest.theLockscreenCatalogHasNoConnectedApps`. La prova escludeva ancora il gruppo `aria`
  da bloccato, ma ora `impostazioni_pampai` deve leggersi anche da bloccato: ho aggiornato la prova (§ 4.10);
- un rosso nella feature, il noto flake `CropOnlyTest > cropDialogCancelConfirmWorksInModalRoot` (ritaglio foto della
  `.6c`, nessun file di questo pacchetto).

Nella stessa occasione ho aggiunto a `PreRouterTest.settingsRuleKeepsOldRoutes` i tre casi di non regressione del brief.
Poi ho svuotato di nuovo gli XML e rilanciato tutto: nella seconda corsa sono verdi tutti e tre i moduli, flake compreso.
Non è servito rieseguire niente da solo.

### 3.2 Build

Comando: `:app:lintDebug :app:assembleDebug :app:verificaMetodiDexDebug`. Risultato: **BUILD SUCCESSFUL** in 3 min 37 s
(`pampai-20b-lint-assemble-dex`).
- **`lintDebug`:** 0 errori, 42 avvisi e 1 suggerimento, tutti già presenti e nessuno su righe di questo pacchetto:
  - versioni delle dipendenze e dell'AGP (31);
  - manifest (4);
  - `TrustAllX509TrustManager` in bcpkix (3);
  - `ObsoleteSdkInt` (2);
  - 2 `UseKtx` in `PampaiSession.kt`, sulle righe 163 e 366 che non ho toccato;
  - `ReportShortcutUsage` (1).
- **`assembleDebug`:** prodotto `app-debug.apk`.
- **`verificaMetodiDexDebug`:** PASS. Il metodo più grande di PampAI resta
  `ResearchRunner.runTranche` con 11.280 unità (soglia 20.000); il più grande in assoluto è
  `FPREngine.<clinit>` di bouncycastle con 28.949 unità (soglia 60.000). Anche i file nuovi hanno metodi piccoli: il
  pianificatore ha un metodo `plan…` per famiglia (`planModel`, `planTheme`, `planConsent`…), e nessun metodo nuovo supera
  le ~45 righe.

### 3.3 Gettoni (`PromptTokenBudgetTest`, dall'XML fresco)

Domanda tipica con due strumenti (`cerca_web` + `calcola`) su Groq gratuito, come nella `.20a`, con `settingsTool = true`
nel contesto.

| Voce | Prima (base `.2a`) | `.20a` | `.20b` |
|------|--------------------|--------|--------|
| Prompt di sistema, testo | 1.106 gettoni (3.874 car.) | 1.425 | **1.448** (5.069 car.) |
| Due strumenti | 235 | 235 | 235 |
| Domanda col contesto | 68 | 68 | 68 |
| **Domanda tipica con due strumenti** | **1.409** | 1.728 (+22,6%) | **1.751 → +24,3%** (≤ +25%) |

La riga di `.20b` costa 23 gettoni. La riga lunga proposta dal brief portava a +26,8% (§ 4.4).
`resourceSizesWithinBudget` è verde (`base.md` 169, `base-app.md` 68).

### 3.4 Altri controlli
- `git diff --check origin/main..HEAD`: exit 0, output vuoto.
- `git -C engine status --short`: vuoto; engine a `2f13ea06…`.
- Nessuna differenza da `origin/main` in `engine/`, `engine.properties`, `settings.gradle`, `docs/piano-4.0/piano.md`,
  `app/src/main/AndroidManifest.xml` e negli schemi Room.
- Nomi dei `@Test` nuovi: massimo 40 caratteri (`openRouterPaidServiceRefusedWhenFreeOnly`, 75 nuovi test totali dopo la chiusura Giro 1 `aa0c1f12`, 2.268/2.268 verdi su Cloud VM `--rerun`).
- `:core-assistant` resta Compose-free (nessun import nuovo di `androidx.compose.*` o `dev.antigravity.fluidengine.ui.*`).

### 3.5 Non verificato
- Nessuna prova sul telefono vero né con un servizio vero: tutte le prove usano il servizio finto e `FakeSettingPorts`. Le
  porte vere (catalogo dei modelli, intent delle pagine di Android, consensi delle app) sono compilate e collegate da Hilt,
  ma non le ho esercitate su un dispositivo.

## 4. Scelte di dettaglio

1. **Le aperture di pagina non entrano in cronologia.** `chiavi`, `permesso_android` e le pagine richieste non cambiano
   niente: danno il risultato `Opened` (testo «fatto» e chip della pagina), senza record e senza card. Una card con un
   finto stato «Non annullabile» per una pagina aperta sarebbe solo rumore. Le cancellazioni invece lasciano la ricevuta e
   la voce «Non annullabile», come chiede il brief.
2. **Cronologia illeggibile = niente cambi.** Se `SettingChangesStore` è in sola lettura, `imposta` rifiuta: un cambio senza
   record non si potrebbe annullare, e questo romperebbe la promessa della classe A.
3. **I segreti si rifiutano su ogni chiave**, non solo su `chiavi`. Per `chiavi` il testo del rifiuto rimanda a
   `[[impostazioni:chiavi]]`.
4. **Riga del prompt corta.** La riga proposta dal brief portava la domanda tipica a +26,8%, oltre il tetto. Ho tenuto nel
   prompt solo i due nomi; le classi (subito con Annulla / col tocco) le spiega la descrizione di `imposta`, che il modello
   legge quando sceglie lo strumento. Risultato: +24,3%.
5. **Bus `SettingsPageRequests`** (un `SharedFlow` nel core, che resta Compose-free). Il core non conosce la navigazione:
   emette `(pagina, superficie)`, poi `PampaiRoot` (`Surface.APP`) e `PampaiSession` (`Surface.SESSION`) aprono ciascuno
   la sua parte.
6. **`consensi` → `Routes.AssistApps`**, la pagina delle app collegate che esiste già: non c'era una sezione `consensi` da
   aprire.
7. **`EngineConversationCleanup`.** `cancella_chat` e `cancella_cronologia` passano dal motore per deselezionare la chat
   attiva, liberare le cache del processo e le chat temporanee, poi cancellano da Room.
8. **L'«annulla» locale vale anche scritto**, come chiede il brief («attivo sia a voce che in chat»). Resta limitato alle
   frasi pure e ai cambi della chat negli ultimi 5 minuti.
9. **Pop-up:** `SessionEntryPoint.settingChanges()` restituisce un `dagger.Lazy`, come gli altri accessi al DB
   (`DataStartupWiringTest`).
10. **Prove esistenti aggiornate:**
    - `RegistryHolderTest`: 73 → **74** strumenti, più `imposta`. Nel catalogo da bloccato il router ora ha il gruppo `aria`,
      che contiene solo `impostazioni_pampai` e niente `imposta`: è la conseguenza voluta di «si legge anche da bloccato» (la
      prima corsa intera l'aveva segnalato come unico rosso del core);
    - `LockscreenPolicyTest`: `impostazioni_pampai` è ammesso da bloccato, `imposta` e `aggiorna_personalita` no;
    - `PromptBuilderTest`: versione `20b.1`;
    - `PromptTokenBudgetTest`: `settingsTool = true` nel contesto tipico;
    - `PreRouterTest`, `UtilityChatsTest`: casi nuovi.

## 5. Mappa dei file toccati

### `:core-assistant` (main)
| File | Cosa |
|------|------|
| `settings/PampaiSettingCatalog.kt` (nuovo) | catalogo unico, `SettingClass`, `SettingEntry` |
| `settings/SettingChangeModels.kt` (nuovo) | richiesta, piano, operazioni, risultati (`Applied` / `Opened` / `Failed`…), esiti dell'annullamento |
| `settings/SettingChangePlanner.kt` (nuovo) | validazione dei valori, classi, prima/dopo, payload, segreti |
| `settings/SettingChangeExecutor.kt` (nuovo) | applicazione sotto `Mutex`, record, card, annullamento per id / ultimo / voce, aperture di pagina |
| `settings/SettingChangesStore.kt` (nuovo) | cronologia cifrata (`FluidVault`), 200 voci, fail-safe |
| `settings/SettingComponents.kt` (nuovo) | gli store che `imposta` tocca, iniettati |
| `settings/SettingPorts.kt` (nuovo) | porte verso modelli, chiavi, app collegate, permessi; `SettingsPageRequests`; `SystemSettingsPages`; modulo Hilt |
| `settings/SettingUndoPhrases.kt` (nuovo) | frasi di annullamento puro |
| `tools/aria/ImpostaTool.kt` (nuovo) | lo strumento `imposta` |
| `tools/aria/AriaExtraTools.kt` | `impostazioni_pampai` legge il catalogo; da bloccato/altra app/assistenza in forma ristretta |
| `tools/PampaiToolContext.kt` | `settingChanges`, card dei cambi, contatori, lucchetto, passi dopo il turno |
| `tools/ToolSupport.kt` | maschera gli argomenti che sembrano segreti |
| `settings/PampaiSettingsStore.kt` | `todaySections`, `webSearchViaProvider`, `replyNotifications` |
| `memory/MemoryNoticeCodec.kt` | `KIND_SETTING_CHANGED` e campi `setting*` |
| `runtime/AssistantEngine.kt` | `settingChanges`, «annulla» locale, pulizia conversazioni, ricerca web del servizio, flag del prompt, passi dopo il turno |
| `runtime/LockscreenPolicy.kt` | `impostazioni_pampai` ammesso da bloccato |
| `runtime/ModelSelection.kt` | lettura/scrittura del modello di una chat per l'annullamento |
| `runtime/PampaiConfirmationGate.kt` | `imposta` in `NEVER_TRUSTED` |
| `service/AssistantNotifications.kt`, `service/AssistantForegroundService.kt` | rispettano `replyNotifications` |
| `prompt/PromptBuilder.kt` | `settingsTool`, `SETTINGS_TOOL_LINE`, `20b.1` |
| `prompt/PreRouter.kt` | regola `aria` per le impostazioni |

### `:feature-assistant` (main)
| File | Cosa |
|------|------|
| `chat/SettingNoticeCard.kt` (nuovo) | la card dei cambi |
| `chat/AnswerChipRow.kt`, `chat/ChatMessages.kt`, `chat/AnswerActions.kt`, `chat/ChatRoute.kt`, `chat/ChatViewModel.kt` | card dei cambi in chat, Annulla / Chiudi / Cronologia |
| `session/SessionCard.kt`, `session/SessionController.kt`, `session/SessionOverlay.kt` | le stesse card nel pop-up |
| `settings/SettingChangesRoute.kt`, `settings/SettingChangesViewModel.kt` (nuovi) | pagina «Cosa ho cambiato» |
| `settings/SettingsDirectory.kt`, `settings/SettingsRoute.kt` | voce `cambi` in «Aria e tu» |
| `PampaiRoot.kt` | rotta, chip, aperture di pagina chieste da `imposta` |

### `:app` (main)
| File | Cosa |
|------|------|
| `assist/SessionEntryPoint.kt` | `settingChanges(): dagger.Lazy<SettingChangeExecutor>` |
| `assist/PampaiSession.kt` | il pop-up riceve l'executor e apre le pagine chieste da `imposta` |

### Prove
| File | Cosa |
|------|------|
| `core…/settings/SettingTestFixture.kt` (nuovo) | `FakeSettingPorts`, `SettingWorld`, aiuti |
| `core…/settings/SettingCatalogAndImpostaTest.kt` (nuovo) | ogni voce di classe A cambiata e annullata; `azioni` da spente; azioni fidate vietate; `NEVER_TRUSTED`; catalogo e schema |
| `core…/settings/ImpostaConfirmationClassTest.kt` (nuovo) | le 4 famiglie di classe B con `REJECTED` / `TIMEOUT` / `CONFIRMED`; modello a pagamento + `freeOnly` + Annulla; chiave incollata rifiutata |
| `core…/settings/ImpostaSafetyBeltsTest.kt` (nuovo) | 3 per messaggio (anche in parallelo), tentativi, provenienza e card sticky, contesti vietati, schema stretto, voce, lettore del catalogo e da bloccato |
| `core…/settings/SettingChangesStoreTest.kt` (nuovo) | persistenza, 200, annulla, superato, file rotto in sola lettura, cassaforte illeggibile + riprova, scrittura fallita |
| `core…/runtime/SettingVoiceUndoEngineTest.kt` (nuovo) | «annulla» locale nel motore vero, «annulla» senza cambi va al modello, riga del prompt solo nella chat di Aria |
| `feature…/chat/SettingNoticeCardTest.kt` (nuovo) | card normale/annullata/sticky, Chiudi, 3 card distinte, non raggruppate con i ricordi |
| `feature…/settings/SettingChangesRouteTest.kt` (nuovo) | voce in «Aria e tu» e ricerca, lista con Annulla, vuoto, illeggibile + Riprova, card nel pop-up |
| `LockscreenPolicyTest`, `PreRouterTest`, `PromptBuilderTest`, `PromptTokenBudgetTest`, `UtilityChatsTest`, `RegistryHolderTest` | aggiornate (§ 4.10) |
