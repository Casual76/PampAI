# F12.pampai.27a · Tappa 4 sulla R39 — aggiunta al brief

Vale insieme a `F27a-brief.md` (§ 1, 2, 4, 7, 9 tappa 4, 13), `F27a-report.md` (sezione Tappa 3, «Cosa serve alla tappa 4») e
`brief-comune.md`. Dove dicono cose diverse, vince questo file.

- **Ramo:** `f12/27a-modifica-foto`, worktree `D:\t3-worktrees\pampai\f12-27a`, build in `D:/pampai-build/f12-27a-r39`.
- **Base:** chiusura tappa 3 (`fbe64be1` codice, `804b1420` rapporto; terza revisione **REGGE**, 3.054 prove verdi, 0 errori lint).
- **Invarianti da non rompere:**
  - `engine/` (R39 `d5aacc8d`) **non si tocca mai**.
  - Room resta alla **v18**, nessuna migrazione né cambio schema.
  - Il costruttore `@Inject` di `PampaiAssistHosting` mantiene `photosFactory = null` fino alla tappa 5 (mancano ancora le impostazioni per scegliere il modello): **`capacitaNonPubblicaNellAppVera` deve restare verde**.
  - Nessun accesso a Room sul filo principale all'avvio: **`DataStartupWiringTest` deve restare verde**.
  - Niente dispositivi, niente chiavi vere, niente invii reali, niente push, mai leggere o stampare `local.properties`.

## Cosa cambia rispetto al brief del 16/12 (R39 · P-113 attiva)

1. **`confirmUri` ora è attivo.**
   - `ModificaFotoPampai.confirmUri(packageName, opId)` restituisce `AiAssistImageEdit.newConfirmUri()`.
   - Aggiornare `OspiteFotoTest.galleriaPrimoSiPoiOgniSpesa` (che nella tappa 3 verificava `confirmUri == null`) perché ora verifichi che `confirmUri` sia presente in `TYPE_CONFIRM` e nello `status` durante l'attesa, e sparisca appena reclamato o chiuso.
   - **Attenzione alla corsa reale nella R39 (`AiAssistImageEditHost.kt:497-516`):** il ponte chiama `editor.confirmUri(pkg, opId)`, manda subito l'evento `TYPE_CONFIRM` con `confirmUri`, e **solo dopo** chiama `editor.confirm(request)` → `conferme.chiedi(...)`. Quindi Gallery può aprire `ConfermaFotoActivity` e chiamare `edits.claimConfirmation(caller, uri)` un istante prima che `chiedi(...)` abbia inserito la domanda nella mappa. Gestire questo aggancio senza corsa (lookup per `(app, opId)` con breve attesa/segnale finché entra `DomandaFoto` o la modifica si chiude, chiamando `claimConfirmation` una sola volta).

2. **Due porte distinte in `ConfermaFotoActivity.kt` e `AndroidManifest.xml`:**
   - **Porta esterna P-113 (`ConfermaFotoActivity`, `exported="true"`):** `ACTION_VIEW` su `pampai://image-edit/confirm/` (trasparente, `excludeFromRecents="true"`, `noHistory="true"`, `taskAffinity=""`, **NON `singleTask`** così Android passa `callingPackage`).
     - Prima di qualsiasi extra: `AiAssistConsent.callerOf(this, policy)` e poi `edits.claimConfirmation(caller, uri)`.
     - **Mai** accettare extra o gettoni interni da questa porta esportata.
     - Chiamante assente/non verificato, URI malformato, scaduto, già usato o di un'altra app → chiudere subito senza mostrare nulla e **senza disturbare né consumare un'attesa legittima in corso**.
   - **Porta interna (es. `ConfermaFotoInternaActivity`, `exported="false"`, anche nello stesso file `ConfermaFotoActivity.kt`):** aperta solo da `AvvisiFoto` e dal `PendingIntent` della notifica, con il solo `gettone` casuale monouso (mai `opId`, foto o istruzione negli `Intent`/`PendingIntent`). Trasparente, `excludeFromRecents="true"`, `noHistory="true"`, `taskAffinity=""`.
   - **Regole comuni della schermata del sì (§ 1 e § 4):**
     - **Aprire non autorizza mai la spesa.** Solo il tocco esplicito sui tasti chiama `conferme.rispondi(gettone, si)`.
     - `filterTouchesWhenObscured = true` sul pulsante di conferma (e sulla radice della finestra di dialogo).
     - `setCanceledOnTouchOutside(false)`: un tocco fuori per errore non annulla; Indietro e «Annulla» sì (`false`).
     - **Testi esatti (§ 1 e § 4):**
       - Puntuale: «`<nomeApp>` vuole modificare una foto con `<servizio> <modello>`», con stima («Circa `<importo>` a modifica», formato italiano con virgola, es. «Circa 0,04 USD a modifica») oppure «Il prezzo non è noto. La modifica può costare.»; tasti «Modifica» e «Annulla». Nessuna anteprima né istruzione.
       - Primo sì H4 (`perSempre = true`): «Il prezzo non è noto. Se consenti, da ora questo modello potrà partire senza chiedertelo e senza un limite di spesa. Puoi cambiare idea in App che usano PampAI»; tasti «Consenti per questo modello» e «Annulla».
     - Una finestra alla volta; eventuali altre richieste restano raggiungibili dalla propria notifica entro i 120 s.
     - **Rotazione:** conserva la sessione (`onRetainNonConfigurationInstance` o stato trattenuto) senza rispondere `false` e senza richiamare `claimConfirmation`.
     - **Home / cambio app** (`onStop` con `!isChangingConfigurations`): **non** risponde `false`; ripropone la notifica tramite `AvvisiFoto` (se le notifiche sono attive).
     - Quando la domanda scade, viene revocata o chiusa altrove, la finestra si chiude da sola.

3. **`AvvisiFoto` (`PresentatoreFoto` reale) e notifiche:**
   - Canale dedicato (`IMPORTANCE_HIGH`, `VISIBILITY_PRIVATE`, es. `pampai_assist_photo_confirm`).
   - Verifica completa dello stato notifiche: permesso `POST_NOTIFICATIONS` (API 33+), `NotificationManager.areNotificationsEnabled()` e canale non disattivato (`IMPORTANCE_NONE` se già creato). Esporre anche l'helper per aprire richiesta permesso / impostazioni app o canale (usato dal primo foglio e poi in tappa 5).
   - `mostra(domanda)`:
     - Se la finestra non è già aperta (es. via P-113 `confirmUri`), prova ad aprire la porta interna se consentito; se non diventa visibile entro **400 ms** (o subito se l'apertura è bloccata), pubblica la notifica privata «Aria aspetta il tuo sì» (versione pubblica a schermo bloccato **solo** «Apri PampAI»; **nessun tasto di conferma/pagamento nella notifica**; solo il tocco che apre la porta interna e il `deleteIntent` su un `BroadcastReceiver` `exported="false"` che chiude con `false` se l'utente scarta l'unico avviso senza finestra aperta).
     - Quando la finestra si vede (`onResume`), ferma il timer dei 400 ms e toglie l'eventuale notifica di quel `gettone`.
     - `ritira(domanda)`: annulla il timer, toglie la notifica e fa chiudere l'eventuale finestra.
   - **Notifiche spente con P-113 attiva (§ 5 e § 13):**
     - Per **Gallery in primo piano** con P-113 attiva (`confirmUri`), il percorso diretto verificato resta consentito anche con le notifiche spente (così sul tablet si potrà collaudare l'apertura diretta con notifiche spente).
     - Per **Keyboard** (servizio senza Activity), per richieste in **secondo piano (`background`)**, o se il percorso diretto non c'è: se le notifiche sono spente e nessuna finestra si può aprire, chiudere senza invio (`false`, `spent = false`) senza restare appesi 120 s.
     - Una modifica gratuita fidata che non richiede conferma non viene mai bloccata dalle notifiche spente.
     - Se un presentatore di prova segnala `raggiungibile() == false` (nessun percorso disponibile), `capabilities` continua a rispondere `not_ready` + `ModificaFotoPampai.MOTIVO_AVVISI`.

4. **`AssistGateActivity` (primo consenso con `NeedsImageEdit`):**
   - Estendere `requestConsent` e `consent` per `AiAssistError.NeedsImageEdit` (filtrato con `policy.allows(caller, AiAssistPolicy.ScopeImageEdit)` e presenza di `AiAssistImageEditHost` in `host.parts`), aspettando `source.consentHost()` come per trascrizione e correzione.
   - Quando `AiAssistError.NeedsImageEdit in step.needs`:
     - Mostrare `step.question` **intera** (inclusi gli avvisi della tastiera su dettatura e chat).
     - Aggiungere sotto **un solo paragrafo di PampAI** con la scelta verificata (letta fuori dal filo principale) e il costo («gratuito», «circa X,XX USD a modifica», o «prezzo non noto»; se nessun modello è scelto, dirlo chiaramente senza lasciare segnaposto né inventare modelli):
       - Gallery: «Ora useresti [servizio e modello], [costo]. Ti chiederemo conferma per ogni modifica a pagamento. La copia resta in PampAI al massimo un'ora.»
       - Keyboard: «Ora useresti [servizio e modello], [costo]. Le modifiche che chiedi partono anche se costano. Ti chiederemo conferma alla prima modifica con prezzo ignoto, per richieste ravvicinate, in secondo piano o con testo non fidato. La copia resta in PampAI al massimo un'ora.»
     - Nella variante di prova (`BuildConfig.TEST_VARIANT`, iniettabile per le prove), il titolo identifica **«PampAI di prova»** (A6), senza rompere i test esistenti per i consensi non-foto.
     - Mantenere tutti i tasti del ponte e `filterTouchesWhenObscured = true`.
     - Se permesso / notifiche / canale sono spenti, mostrare «Attiva le notifiche di PampAI per confermare le modifiche» e l'azione «Attiva le notifiche» (chiede il permesso dove possibile o apre impostazioni app/canale) e **ricontrollare al ritorno** (`onResume`).

5. **`AssistRevocationCoordinator` (revoca foto in due tempi + avviso):**
   - Collegare `photos: (() -> FotoParts?)? = null` (dal costruttore `@Inject`: `{ hosting.photos }`, oggi `null` fino alla tappa 5).
   - Aggiungere il percorso di revoca del solo permesso foto (es. `changeImageEditConsent(pkg, state)`) e integrare le foto in `changeAppConsent` (quando non è `Allowed`) e `forgetApp`.
   - Ordine rigoroso in caso di revoca che tocca le foto:
     1. `regole.cominciaRevoca(pkg)` su IO (alza revisione, `revoking = 1`, cancella H4, marca concluse `released = 1`).
     2. Chiude eventuali conferme aperte/avvisi di `pkg` (tramite `conferme`) così nessuna finestra aperta può più confermare.
     3. Esegue la revoca sull'ospite (`setNeedConsent` / `setAppConsent` / `forget`) + ritira risultati (`host.results?.revokeNeed(pkg, NeedsImageEdit)`).
     4. Verifica persistenza su disco del consenso (`salvaConsensi()`, per P-127, e rilettura `needConsent != Allowed`) e assenza di voci `KindEdit` per `pkg` nell'indice.
     5. Solo a verifica superata chiama `regole.finisciRevoca(pkg, revisione)`. Se un passo fallisce prima, `revoking` resta `1` e la porta resta chiusa fino al ripristino (`FotoParts.finisciRevoche`).
   - Revocare le sole foto lascia intatti tutti gli altri permessi dell'app (app, pagina, file, trascrizione, cronologia, ricordi).
   - `warning(pkg)`: se c'è almeno una modifica foto viva (`!finished`) per `pkg`, restituire «La modifica si ferma. Se la foto è già partita, il servizio potrebbe addebitartela» (combinandola se c'è anche una trascrizione viva).
   - Ricordare dalla tappa 3: `RegoleFoto` e `RicevuteFoto` non vanno chiamati dal filo principale; tutto gira su `Dispatchers.IO`.

6. **`AssistHostSource`, `PampaiApplication` e `AssistManifestTest`:**
   - Esporre su `AssistHostSource` / `PampaiApplication` ciò che serve a `AssistGateActivity` e `ConfermaFotoActivity` senza aprire Room sul filo principale (`DataStartupWiringTest` verde).
   - Estendere `AssistManifestTest` per verificare `ConfermaFotoActivity` (`exported=true`, non `singleTask`, `excludeFromRecents`, `noHistory`, `ACTION_VIEW` `pampai://image-edit/confirm/`) e le componenti interne (`exported=false`), nonché l'assenza di tocchi negli overlay `debug`/`diProva`.

## Prove richieste (11 del § 9 tappa 4)

Tutte viste **rosse prima del comportamento che proteggono** (togliendo la protezione, non cambiando costanti usate dalla prova):
1. `consensoUnicoConAvvisiETitoloProva`
2. `notificheSpentePrimaDelTocco`
3. `homeRiproponeLaNotifica`
4. `dueFogliRotazioneEScadenza`
5. `indirizzoVecchioRifiutato`
6. `indirizzoGiaUsatoRifiutato`
7. `indirizzoDiAltraAppRifiutato`
8. `aprireNonAutorizzaLaSpesa`
9. `rafficaEOrigineChiedonoIlSi`
10. `siPuntualeNonSalvaH4`
11. `revocaDuranteOgniFase`

## Build e consegna

- Sempre tramite coda `gradle-slots`, da dentro `D:\t3-worktrees\pampai\f12-27a` (build dir `D:/pampai-build/f12-27a-r39`).
- Prima i test delle classi toccate, poi la suite completa dei **tre moduli** (`:app:testDebugUnitTest :core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest --rerun`), poi il lint di **tutti e tre i moduli** (`:app:lintDebug :core-assistant:lintDebug :feature-assistant:lintDebug`, 0 errori). Contare sempre dagli XML freschi e verificare il codice d'uscita di Gradle.
- Commit piccoli sul ramo `f12/27a-modifica-foto`, in italiano, con co-autore.
- Aggiornare `docs/piano-4.0/F27a-report.md` con la sezione **Tappa 4** (commit, prove e come sono state viste rosse, fallimenti incontrati, scostamenti, eventuali limiti dell'engine con file e riga, cosa non è verificato, dove attaccare per primi in revisione).
- Nessun push.
