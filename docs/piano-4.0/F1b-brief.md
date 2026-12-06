# F12.pampai.1b · L'engine 4.0 — brief

**Prima di tutto leggi per intero `docs/piano-4.0/brief-comune.md`**, poi questo brief. Il piano è
`docs/piano-4.0/piano.md`: ti servono il § 4 (le opzioni da accendere e cosa cambia da solo), le decisioni PA-01, PA-03,
PA-04, PA-05, PA-06, PA-08, PA-18, PA-24, e la sottofase «F12.pampai.1» (punti 5–12). Le analisi dell'engine sono in
`docs/piano-4.0/analisi-engine-ia.md` e `analisi-engine-ui.md`. I report della sottofase prima (`F1a-report.md`,
`F1a-correzioni-2-report.md`, `F1a-correzioni-4-report.md`) ti dicono com'è fatto l'avvio unico dei dati (`DataStartup`,
PA-25), la variante `prova` (`app/build.gradle`, `app/src/diProva`, `BuildConfig.TEST_VARIANT`) e `KeysImportReceiver`.

## Dove si lavora

- **Worktree: `D:\t3-worktrees\pampai\f12-1b`**, ramo `f12/1b-engine-4` (nato da `main` subito dopo l'unione della .1a,
  commit `22467a3`). Lavori **solo lì**.
- `local.properties` è già pronto (firma, `pampai.buildRoot=D:/pampai-build/f12-1b`): non stamparlo, non copiarlo, non
  cambiarlo.
- **L'engine nuovo**: il sottomodulo `engine/` va al commit **`610f78c5cb09c16f31b7b37354e10be2e1ff4a08`** (**R32**) del
  ramo `t3/liquid-glass-engine`, che c'è già nella copia locale dell'engine (il remoto del sottomodulo è
  `C:/VibeCoded Projects/fluid-engine`):
  `git -C engine -c protocol.file.allow=always fetch origin t3/liquid-glass-engine` e poi
  `git -C engine checkout 610f78c5cb09c16f31b7b37354e10be2e1ff4a08`. Dentro `engine/` non si cambia niente: se l'engine
  ha un difetto, scrivilo nel report con file e riga.

## Cosa fare

1. **Il passaggio all'engine** (PA-01): il sottomodulo al commit R32 indicato sopra; `engine/tools/engine-install.ps1`
   coi nove moduli di oggi (`engine-foundation, engine-ui, engine-storage, engine-net, engine-config, engine-update,
   engine-ai, engine-ai-bridge, engine-ai-ui`; `engine-ai` porta `engine-vault` da sé). Lo script riscrive
   `settings.gradle` ed `engine.properties`: dopo, rimetti in `engine.properties` la riga
   `engine.commit=610f78c5cb09c16f31b7b37354e10be2e1ff4a08` e passa `engine-doctor.ps1`. Leggi `ADOZIONE.md` dell'engine
   per l'aggancio a un commit. Poi la compilazione: correggi quello che non compila (le API sono state controllate per
   nome, non per firma).
2. **La validazione stretta** (PA-03): `AskInput(strictToolExecution = true)` in **ogni** domanda che passa
   dall'orchestratore (oggi `C/runtime/AssistantEngine.kt:395` e seguenti; cerca ogni `AskInput(`: chat, overlay,
   ricerca, titolo…). I comandi rapidi (`C/prompt/QuickCommands.kt`), che non passano dall'orchestratore, controllano gli
   argomenti allo stesso modo prima di eseguire. Una prova per percorso che un argomento sbagliato non fa partire lo
   strumento, **rossa** prima della modifica.
3. **Il microfono** (PA-04): `<uses-permission android:name="android.permission.RECORD_AUDIO" />` nel manifest
   dell'app (l'engine 4.0 non lo dichiara più: vedi il commento di `engine-ai/src/main/AndroidManifest.xml`). Controlla
   il manifest risultante e prova che la voce in chat chiede il permesso e che un «no» è gestito (in chat e nell'overlay).
4. **Gli stili di Aria collegati** (PA-05): la parte `FluidAiSettingsPart.Models` delle impostazioni mostra già gli stili
   (`UI/settings/FluidAiSettingsSection.kt`), ma `applyModelStyle` e `saveModelStyle` di `FluidAiSettingsActions` sono
   vuoti di serie: collegali a `AiSettingsStore.applyModelStyle(…)` e `setModelStyle(…)`. Prova che toccare «Accurata»
   cambia davvero i modelli.
5. **«Solo modelli gratuiti»** (PA-06, risposta D1 = A di Alessio):
   - un passo `once` di `DataStartup` scrive **sempre in modo esplicito** la preferenza (`model_style_free_only`) per chi
     aggiorna, prima di qualunque richiesta: se fra i modelli salvati di OpenRouter (chat, profondo, router, riserve, il
     modello della ricerca `C/research/ResearchModel.kt`) ce n'è uno **sicuramente a pagamento** secondo il catalogo
     (prezzo maggiore di zero; non `:free`, non `openrouter/free`), la preferenza è spenta; in tutti gli altri casi (tutto
     gratuito, prezzo sconosciuto, catalogo assente) è accesa. Chi installa da zero: accesa (di serie);
   - **il controllo all'invio**: con l'interruttore acceso non deve mai partire una richiesta a pagamento, nemmeno dopo
     le scelte di PampAI (il chip della conversazione, «Rigenera con…», l'aiuto per le immagini di
     `C/runtime/ModelSelection.kt:93–109`, `pinTo` e override, le riserve, la ricerca). Nota sulla R32: F8.122 (P-08)
     è in coda per la R33, quindi nella R32 senza preferenza esplicita l'engine tiene ancora `freeOnly = true` di serie
     e il blocco all'invio contro `pinTo`/override lo garantisce direttamente PampAI (oltre al passo `once` di `DataStartup`
     che scrive sempre la preferenza esplicita prima di ogni richiesta);
   - prove (rosse prima, verdi dopo): un modello a pagamento salvato che resta dopo l'aggiornamento; uno gratuito che
     lascia l'interruttore acceso; prezzo sconosciuto e catalogo assente; nessuna richiesta a pagamento con l'interruttore
     acceso in ognuno dei percorsi sopra.
6. **La lingua** (PA-08): l'app è solo in italiano, e su un telefono in un'altra lingua deve restare tutta italiana,
   anche le parole dei componenti dell'engine (che seguono la lingua: `FluidLanguage.of(context)` dalle risorse,
   `FluidLanguage.current` da `Locale.getDefault()`, vedi `engine-foundation/…/FluidLanguage.kt`, e dalla R32 anche le
   risorse Android `fluid_appearance_*` / `fluid_label_*`, vedi `engine/skill/fluid-engine/componenti/parole.md`).
   PampAI non usa AppCompat (`MainActivity` è una `ComponentActivity`): scegli tu la strada (per esempio `localeConfig`
   col solo italiano, `LocaleManager` da Android 13, il contesto italiano per l'app e le attività e `Locale.setDefault`
   prima delle altre letture sotto il 13) e provala con: `of(context)`, `current`, una notifica, il foglio del consenso,
   un testo Compose dell'engine, su una configurazione inglese.
7. **I deprecati e il bordo**: `FluidScreenDefaults.ShieldDeadZone` → `ScrollEdgeDeadZone` (`F/chat/ChatRoute.kt`); via
   i quattro `motif` (`F/memory/MemoryRoute.kt`, `F/onboarding/OnboardingRoute.kt`, `F/profile/ProfileRoute.kt`,
   `F/usage/UsageRoute.kt`); il velo della barra di navigazione spento dopo `enableEdgeToEdge()` anche al cambio di
   configurazione (`A/MainActivity.kt`, come fa `engine/sample/…/GalleryActivity.kt:133–141`).
8. **Le prove**: Robolectric **4.17** in **tutti e tre i moduli** (`core-assistant`, `feature-assistant` e `app`, vedi
   `app/build.gradle:170`); le prove che leggevano i testi per il modello (le letture riuscite ora arrivano senza
   intestazione); `NavigationInputTest` sulla barra nuova; le prove che contano esecuzioni o ricevute, perché
   `reuseIdenticalReads` ora non riesegue una lettura uguale nello stesso turno.
9. **La riga di `modello_avanzato`**: l'engine non offre più lo strumento; togli dal prompt la regola che lo chiede
   (`C/prompt/PromptBuilder.kt:64`) e i riferimenti in `C/prompt/PreRouter.kt` e `C/runtime/LockscreenPolicy.kt`. Il
   resto del prompt **non** si tocca: lo riscrive la .2a.
10. **Le scritture spente verso le app vere** (PA-24, risposta D7 = B): nelle build di prova (`BuildConfig.TEST_VARIANT`,
    che `:app` passa a `:core-assistant` via Hilt) gli strumenti **che scrivono o mandano qualcosa** delle app vere di
    Alessio (un ospite dei tool il cui pacchetto non finisce in `.debug` o `.dev` e non è la galleria dell'engine) non
    si offrono al modello e, se chiamati lo stesso, non partono (un errore chiaro: «spento nella PampAI di prova»).
    «Scrive» viene dai metadati dello strumento (`isAction`, `needsConfirmation`); in dubbio conta come scrittura. Le
    letture restano. Prova (rossa prima, verde dopo) per i due casi (app vera vs app `.debug`/galleria, lettura vs
    scrittura, sia nell'offerta al modello sia in esecuzione diretta).
11. **Il servizio finto per le prove sul dispositivo** (PA-18): nelle build di prova (`debug` e `prova`, tramite il
    source set condiviso `app/src/diProva` — estendendo `kotlin` e `AndroidManifest.xml` per `debug` e `prova` senza
    includerlo mai in `release`), un servizio IA finto «a copione» che si accende con un broadcast protetto da `DUMP`
    (come `FaultReceiver`) e risponde da un copione semplice (una risposta di testo; una chiamata a uno strumento di
    lettura e poi la risposta; un errore), senza chiavi e senza rete. Verifica che sia presente sia in `debug` sia in
    `prova`, e assente in `release` (e con R8 acceso in `prova` funzionante).
12. **Il caricatore delle chiavi** (`KeysImportReceiver`, build `debug`): aggiungi `op=status`, che risponde per ogni
    servizio solo «presente» o «assente» (mai un valore). Serve alla prova delle chiavi fra la 1.4 e la 4.0, che fa
    l'orchestratore sull'emulatore. Nota sulla R32: F8.130 (P-18) entra nella R33, quindi **tieni** la protezione B4
    esistente in `KeysImportReceiver` (`activeVerifications` che rifiuta le scritture finché una verifica non cooperativa
    è in corso).

## Cosa non fare

- Niente moduli nuovi oltre ai nove (memoria, ricerca, connettori, media… entrano con le loro sottofasi).
- Niente prompt nuovo, niente contesto in coda, niente storia lunga in Room: sono della .2a. Con l'engine nuovo la storia
  lunga dell'engine (`longHistory`) è accesa di serie: lascia il comportamento di oggi di PampAI (8 scambi) e scrivi nel
  report cosa cambia da solo.
- Niente cambi allo schema di Room (resta alla versione 7).
- Niente dispositivi né emulatore: i giri sull'emulatore li gestisce l'orchestratore dopo la review.
- Niente push, niente modifiche su `main` né dentro `engine/`.

## Le build

Dalla coda `gradle-slots` (`gradle_prepare`), da dentro `D:\t3-worktrees\pampai\f12-1b`. La prima compilazione sull'engine
nuovo può essere lunga (si compilano i moduli dell'engine): stima onesta (es. 10–12 min). Alla fine il giro intero:
`:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assembleProva --continue`.

## Quando è finita

- Tutte le prove verdi (quelle di oggi aggiornate — tutte e 597 della .1a — più le nuove), con le rosse prima (commit
  separato o dimostrate sul codice prima delle difese) per ogni comportamento nuovo che protegge (validazione stretta,
  «Solo modelli gratuiti», scritture spente).
- `:app:assembleDebug` e `:app:assembleProva` riusciti, con percorso, SHA-256, `apksigner verify` (stessa firma non-debug)
  e verifica R8/manifest (inclusa presenza del servizio finto in `prova`, assenza di `KeysImportReceiver` in `prova`,
  presenza di `RECORD_AUDIO` nel manifest finale).
- Il report `docs/piano-4.0/F1b-report.md` nel ramo, come dice il brief comune, con in più: l'elenco di **ogni
  comportamento che è cambiato da solo** passando all'engine nuovo (con la prova o il motivo per cui non ce n'è una).
- Commit puliti in italiano sul ramo `f12/1b-engine-4`, con `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
