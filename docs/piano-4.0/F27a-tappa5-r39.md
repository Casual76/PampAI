# F12.pampai.27a · Tappa 5 sulla R39 — aggiunta al brief

Vale insieme a `F27a-brief.md` (§ 1, 2, 5, 7, 9 tappa 5), `F27a-report.md` (Tappe 1–4) e `brief-comune.md`. Dove dicono cose
diverse, vince questo file.

**Prima di scrivere o modificare qualsiasi schermata o componente UI**, leggere obbligatoriamente la skill del Fluid Engine:
`C:\VibeCoded Projects\fluid-engine\skill\fluid-engine\SKILL.md` e le schede dei componenti usati (liste, impostazioni, dialoghi,
badge, contrasto, larghezza tablet, testo al 200%, accessibilità).

- **Ramo:** `f12/27a-modifica-foto`, worktree `D:\t3-worktrees\pampai\f12-27a`, build in `D:/pampai-build/f12-27a-r39`.
- **Base:** chiusura tappa 4 (`0401a905`, terza revisione **REGGE**, 3.067 prove verdi, 0 errori lint).
- **Invarianti da non rompere:**
  - `engine/` (R39 `d5aacc8d`) **non si tocca mai**.
  - Room resta alla **v18**, nessuna migrazione né cambio schema.
  - **`DataStartupWiringTest` deve restare verde** (nessun accesso a Room sul filo principale all'avvio: ogni nuova dipendenza su `PampaiAssistHosting` o `PampaiApplication` dietro `dagger.Lazy`).
  - Niente dispositivi, niente chiavi vere, niente invii reali, niente push, mai leggere o stampare `local.properties`.

## Cosa costruisce la Tappa 5

### 1. Impostazioni → Modelli → Modifica delle foto (`feature-assistant`)
- Aggiungere la pagina `SettingsPage` dedicata (es. `PHOTO_EDIT("Modifica delle foto")`, deep link `"foto"`/`"modifica-foto"`), con riga nel gruppo «Configurazione» di `SettingsPage.OVERVIEW` **visibile anche senza chiavi** e indicizzata nella ricerca impostazioni (`SettingsDirectory.kt`, `AssistantSettingsItems.kt`, `SettingsRoute.kt`).
- **Scelta manuale unica** (`PampaiSettings.photoEdit` tramite `ModelliFoto` / `AssistantSettingsViewModel`):
  - Valida insieme per Gallery e Keyboard, distinta da «Supporto per le immagini» della chat.
  - «Scegli un modello», poi servizio, modello e costo indicativo per modifica (formato italiano con virgola, es. «Circa 0,04 USD a modifica», «Gratuito», «Prezzo non noto»). **Mai scelta automatica**, nemmeno con un solo modello disponibile o se il modello sparisce.
  - Se manca una chiave verificata: azione «Vai a Chiavi e privacy».
  - **Fatturazione alla scelta Gemini:** se si sceglie un modello Gemini e la fatturazione di quella chiave è «Non detto» (`AiKeyBilling.Unknown`), aprire subito lì (riutilizzando il foglio di `TranscriptionModels.kt` / `billingFor` + `setBilling`) la domanda «Questa chiave di Gemini ha la fatturazione attiva?» con «Sì», «No», «Non lo so» e «Annulla». Annullando **non** si salva la scelta del modello. «No» rende il modello indisponibile («La chiave scelta non ha la fatturazione»). «Non lo so» conta a pagamento.
  - Aggiornare `billing_detail` in `feature-assistant/src/main/res/values/strings.xml` perché parli sia delle trascrizioni lunghe sia della modifica delle foto.
  - **«Solo modelli gratuiti»:** se attivo e nessuna opzione gratuita è idonea, mostrare «Nessun modello gratuito modifica le foto» e «Se lo spegni, anche Aria e la trascrizione potranno usare modelli a pagamento». **Mai spegnerlo da soli.** Conservare la scelta salvata.
  - **Limiti globali del Profilo:** se è salvato un limite globale del Profilo (attivo, scaduto o non ancora iniziato, incluso `Long.MAX_VALUE`), mostrare «I limiti globali in PampAI non permettono di modificare foto» e l'azione «Vai ai limiti globali» → `ProfilePage.UPDATES` (esclusi tetti di Notes e limiti dei soli aggiornamenti automatici).
  - **Notifiche spente:** usando `NotificheFoto` (già in `core-assistant`), se permesso/notifiche/canale sono spenti, mostrare «Attiva le notifiche di PampAI per confermare le modifiche» e l'azione «Attiva le notifiche» (chiede il permesso dove possibile o apre impostazioni app/canale) e **ricontrollare al ritorno** (`ON_RESUME`).
  - **Avviso 429 Gemini:** se l'ultimo esito / attesa attiva sulla chiave quota foto di Gemini con fatturazione `unknown` o `billing_assumed` è un 429, mostrare nella riga foto «Il servizio ha rifiutato la modifica. Controlla se la tua chiave ha la fatturazione» e «Vai a Chiavi e privacy». Nessuna diagnosi automatica della causa del 429.

### 2. App che usano PampAI → nome app (`AssistAppsViewModel.kt`, `AssistAppsRoute.kt`)
- Per le app ammesse a `ScopeImageEdit` (MyCloud Gallery e Fluid Keyboard):
  - Sezione «Modifica delle foto» con stato «Consenti», «Chiedi», «Nega» (passando da `AssistRevocationCoordinator.changeImageEditConsent` su IO per le revoche, e mostrando prima di revocare durante un invio vivo l'avviso `NotificheFoto.AVVISO_REVOCA`: «La modifica si ferma. Se la foto è già partita, il servizio potrebbe addebitartela»).
  - Stessi avvisi attivando da qui (notifiche spente con «Attiva le notifiche» e ricontrollo al ritorno).
  - Limite giornaliero modificabile «Fino a 30 modifiche in 24 ore» (valore intero positivo salvato in `RegoleFoto` su `Dispatchers.IO`).
  - Per Fluid Keyboard: elenco dei modelli autorizzati a prezzo ignoto (H4, da `assist_model_approvals` con prefisso `foto/`) con l'azione «Chiedi di nuovo» accanto a ciascuno (revoca del singolo modello confrontando anche `approvedAtMillis`, separata dai sì di Notes).

### 3. Consumi e strumento «consumo» di Aria (`UsageAmounts.kt`, `UsageViewModel.kt`, `UsageRoute.kt`, `AriaExtraTools.kt`)
- Estrarre/usare `UsageAmounts.kt` (funzioni pure ben testabili) per aggregare e formattare gli importi senza mai confondere:
  - **dichiarato** (`OrigineCosto.DICHIARATO` o eventi legacy dichiarati),
  - **stimato** (`OrigineCosto.STIMATO`),
  - **gratuito** (`OrigineCosto.GRATUITO`),
  - **costo non noto** (`OrigineCosto.IGNOTO` o `costUsd == null` non gratuito),
  - **addebito da verificare** (`OrigineCosto.INCERTO`).
- **Mai assimilare prezzo ignoto o addebito da verificare a `0,00 USD`, e mai assimilare una stima a un addebito dichiarato.**
- In `UsageViewModel` e `UsageRoute`: mostrare le modifiche delle foto (`kind = RicevuteFoto.CONSUMO` / `"IMAGE_EDIT"`) per app, servizio e modello con l'etichetta corretta per ciascuna origine di costo. Nessuna voce foto in «Dalle app», nei ricordi o nelle chat recenti.
- **Obbligatorio (N9) — `ConsumoTool` in `core-assistant/.../tools/aria/AriaExtraTools.kt`:** non sommare più i costi ignoti o da verificare come zero e non rispondere «0 (piani gratuiti o prezzi non noti)» nascondendo gli importi mancanti. Indicare chiaramente importi dichiarati/stimati separati e **quanti consumi hanno costo non noto o addebito da verificare**.

### 4. Collegamento del grafo foto in `PampaiAssistHosting` e `:app` (fine Consegna 2)
- Collegare la costruzione pigra di `OspiteFoto` nel grafo definitivo di `PampaiAssistHosting` (dopo `DataStartup.usable` e dopo `TranscribeParts`, passando lo stesso `TranscribeParts.registry`, `PampaiResultIndex`, `AvvisiFoto` come `PresentatoreFoto` singleton legato via Hilt da `:app`, `AiKeyVerifier.refreshIfStale` per il rinnovo catalogo N8).
- Tenere opzionali con default `= null` eventuali nuovi parametri del costruttore `@Inject` di `PampaiAssistHosting` (o dietro `dagger.Lazy`) così:
  1. `DataStartupWiringTest` resta 100% verde (nessun accesso a Room sul filo principale);
  2. nessun test esistente di `:core-assistant` si rompe;
  3. `LavoroFotoTest.capacitaNonPubblicaNellAppVera` viene aggiornata (es. `capacitaSoloDopoAvvioDati`) per verificare che nel grafo reale `assist_image_edit` NON sia esposto prima di `DataStartup.usable` e lo sia dopo l'avvio dati (rimanendo `not_ready` finché nessun modello è scelto a mano).
  4. In `PampaiApplication`, `photoAlerts()` condivide la stessa istanza singleton di `AvvisiFoto` usata da `OspiteFoto`.

## Prove richieste (8 del § 9 tappa 5)

Tutte viste **rosse prima del comportamento che proteggono** (togliendo la protezione, non cambiando costanti usate dalla prova):
1. `modelloUnicoSceltoAMano`
2. `fatturazioneAllaSceltaEAvviso429`
3. `tettoFotoEStatiDiBlocco`
4. `siH4PersistenteSeparatoDaNotes`
5. `consumiPerAppSenzaZeriFalsi`
6. `treChatSessioneEFotoIndipendenti`
7. `telefonoTabletETestoGrande`
8. `consumoDiAriaSenzaZeriFalsi`

## Build e consegna

- Sempre tramite coda `gradle-slots`, da dentro `D:\t3-worktrees\pampai\f12-27a` (build dir `D:/pampai-build/f12-27a-r39`).
- **Attenzione a `--rerun` in Gradle:** `--rerun` vale solo per il task immediatamente precedente; nella suite finale passarlo dopo ciascuno dei tre task (`:app:testDebugUnitTest --rerun :core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun`), poi il lint di **tutti e tre i moduli** (`:app:lintDebug :core-assistant:lintDebug :feature-assistant:lintDebug`, 0 errori e 0 avvisi nuovi nei file toccati). Contare dagli XML freschi e verificare il codice d'uscita di Gradle.
- Commit piccoli sul ramo `f12/27a-modifica-foto`, in italiano, con `Co-Authored-By: Gemini 4 Neon <noreply@google.com>`.
- Aggiornare `docs/piano-4.0/F27a-report.md` aggiungendo in cima la sezione **Tappa 5** (commit, tabella delle 8 prove e come sono state viste rosse, numeri XML di suite e lint, fallimenti incontrati, scostamenti, cosa non è verificato, dove attaccare per primi in revisione).
- Albero pulito, `git diff --check`, `engine/` e schemi di Room invariati, nessun push.
