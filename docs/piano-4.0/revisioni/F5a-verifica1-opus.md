# F12.pampai.5a · Verifica 1 (Opus) — la trascrizione lunga per Pampa Notes (il motore)

Ramo `f12/5a-trascrizione`, commit `c64ec633`, base `5c15c529`, engine `2f13ea06` (R38). Revisione in sola lettura:
niente build, niente prove lanciate, niente dispositivi. Letti: `brief-comune.md`, `F5a-brief.md`, `F5a-report.md`,
P-31a, P-31c, P-36 (§ 1–15), P-37, `decisioni-9-12.md`, e nell'engine `AiAssistTranscribeJobs.kt`,
`AiAssistTranscribeSettlement.kt`, `AiAssistTranscribeLedger.kt`, `AiAssistTranscribe.kt` (servizio e costi),
`AiAssistConsent.kt` e le parti di `AiAssistTranscribeHost.kt` che PampAI tocca (attach, save, pause/wake, scelte,
runWorker/step/prepare, nextAttempt, invio, received, settleFailure, closeAttempt). Tutto il codice nuovo di PampAI letto
per intero, prove comprese (in parte).

## Verdetto: **NON SI UNISCE**

Tre bloccanti: con la 5a così, Notes non può ottenere il sì «trascrivere» dal foglio di PampAI (B-2); un lavoro di più
di circa 3 ore rompe la tabella dei lavori e con lei tutta la trascrizione (B-1); un 5xx passeggero dopo la partenza
chiude il lavoro e butta il testo dei pezzi già pagati (B-3). Il resto è in buona parte solido: i lavori e il registro
delle spese sono atomici e coerenti con i saldi dell'engine, la migrazione 15 → 16 è pulita, le notifiche non portano
titolo, cartella o numeri.

---

## Bloccanti

### B-1 · Il lavoro intero in una sola riga di Room: oltre ~3 ore di parlato la riga supera la `CursorWindow` e la trascrizione si ferma per tutte le app
- **Dove:** `core-assistant/.../db/TranscribeTables.kt:145` (`body`), `:153-157` (`SELECT *` in `get` e `all`);
  `assist/transcribe/TranscribeJobCodec.kt:59-60` e `:187-200` (nel corpo vanno il testo dei pezzi, il testo dei segmenti
  **e ogni parola coi suoi tempi**); `PampaiTranscribeJobs.kt:36-39`.
- **Cosa succede:** su Android una riga letta da un cursore deve stare nella `CursorWindow` di 2 MiB, altrimenti
  `SQLiteBlobTooBigException` («Row too big to fit into CursorWindow»). PampAI lo sa già: lo dice
  `assist/imports/PampaiAssistChatImporter.kt:180-183` (le fette dell'import sono tagliate apposta «ben sotto il tetto di
  2 MiB della `CursorWindow`»). Qui no. Una lezione in italiano sono circa 8.000–9.000 parole all'ora; ogni parola nel
  JSON pesa circa 55–60 byte (`{"text":" parola","startMillis":1234567,"endMillis":1234890}`), più il testo due volte
  (pezzi e segmenti). Sono circa 0,6 MB all'ora: la riga passa i 2 MiB verso le 3–3,5 ore. C1 chiede 24 ore.
- **Scenario:** Notes manda una registrazione di 4 ore («Storia», tre lezioni di fila). Dopo il 20° pezzo circa,
  `jobs.get()` e `jobs.all()` lanciano a ogni lettura. L'engine chiama `jobs.all()` in `sweep`, `step`, `nextAttempt`,
  `runWorker` e in `attach`. Quindi: tutti i lavori di tutte le app si fermano. Al riavvio `attach` fallisce, e PampAI fa
  nascere l'ospite **senza** `assist_transcribe` (`PampaiAssistHosting.kt:158-164`). Il lavoro non si può più leggere,
  annullare o ripulire, e la riga resta lì per sempre. In più, `TranscribeChoices.sheet` (`TranscribeChoices.kt:50`) usa
  `all()`, quindi anche i fogli smettono di aprirsi.
- **Correzione proposta:** togliere dal `body` le cose che crescono. Il testo e i tempi dei pezzi fatti vanno in una
  tabella figlia, una riga per pezzo (`assist_transcribe_pieces`: `packageName`, `jobId`, `index`, testo, segmenti e
  parole in JSON; circa 60 KB per 10 minuti), scritta nella stessa transazione di `put`. `decode` ricompone il lavoro.
  In più `all()` deve leggere solo le colonne e il corpo leggero (per i giri dell'engine i pezzi servono solo al risultato:
  si possono caricare con `get`). Lo schema v16 non è ancora su `main`, quindi si può cambiare senza una v17. Serve anche
  una prova con un lavoro sintetico di 24 ore di parole (Robolectric con SQLite nativo, o almeno una prova sul peso di
  `encode` per pezzo).

### B-2 · Il foglio del sì di PampAI non chiede mai «trascrivere»: Notes non può avere il consenso
- **Dove:** `app/.../assist/AssistGateActivity.kt:54` e `:60`: `flow.begin(caller, wantsPage, wantsFile)`, la forma di
  prima, che l'engine traduce in `legacyNeeds(page, file)` (`AiAssistConsent.kt:520-521`). `AiAssistConsent.needsOf(intent)`
  (`AiAssistConsent.kt:638`, che legge `EXTRA_NEEDS`) non lo usa nessuno in PampAI (`grep needsOf`: zero risultati in
  `app/`, `core-assistant/`, `feature-assistant/`). Nessun altro punto dell'app chiama `setNeedConsent`.
- **Cosa succede:** Notes chiede `consentIntent(needs = {"transcribe"})`. L'Activity di PampAI chiede (o dà per deciso)
  solo il sì per l'app, e il risultato non porta `transcribe`. Il bisogno resta `NotAsked`, e ogni `transcribe` viene
  rifiutato prima di aprire l'audio. Il brief § 2 lo chiede in modo esplicito («nel foglio unico dell'engine
  (`AiAssistConsent`), con il testo dell'engine»). Il report § 2.2 dice che è fatto, ma le prove saltano il foglio: il kit
  scrive il sì a mano (`TranscribeKit.kt:216-217`, `host.setNeedConsent(NOTES, "transcribe", Allowed)`), e
  `TranscribeConsentTest` prova il deposito e il «no», mai l'Activity.
- **Scenario:** sul Tab S9 Notes, già consentita per la pagina, apre il foglio per la trascrizione. PampAI risponde subito
  `Decided` senza mostrare niente (app già consentita, nessun bisogno chiesto), Notes riprova e il risultato è sempre lo
  stesso. La trascrizione lunga non parte mai.
- **Correzione proposta:** in `consent()` leggere `AiAssistConsent.needsOf(intent)` insieme a pagina e file, nella stessa
  `runCatching` prima di `forgetExtras()`, e chiamare `flow.begin(caller, needs + legacy(page, file))` (la forma coi
  bisogni). Aggiungere una prova Robolectric dell'Activity con `EXTRA_NEEDS = ["transcribe"]`: il foglio compare, il sì
  arriva in `EXTRA_NEEDS_CONSENT` e il deposito lo tiene; un secondo intent dopo il «no» non mostra il foglio.

### B-3 · Un 5xx dopo la partenza è dichiarato «senza costo e definitivo»: il lavoro finisce `failed` e il testo già pagato si butta
- **Dove:** `assist/transcribe/PampaiLongTranscriber.kt:185-186`: `AiError.Server` dopo la partenza →
  `AiAssistCloudFailure.refused(e.code)` (costo zero certificato), salvo un `usage.cost` attestato.
- **Cosa succede:** nell'engine un rifiuto a costo zero che non è né quota, né 401, né 413 finisce in
  `finish(closed, "failed", "failed")` (`AiAssistTranscribeHost.kt` `settleFailure`, ramo `else`), e `finish` per
  `failed` diverso da `expired` toglie tutto il contenuto (`afterRemoval … stripped`). Quindi un solo 502, 503 o 504
  passeggero chiude il lavoro e cancella il testo dei pezzi già pagati: Notes deve rifare e ripagare tutto. Il brief dice
  «un pezzo già pagato non si ripaga», e in pratica qui si ripaga. In più la mappatura dichiara «zero» su un esito che
  nessun servizio di P-37 garantisce: per OpenRouter un 502 o 504 può arrivare dopo che il fornitore a monte ha già
  lavorato (e fatturato). Il KDoc dell'engine dice di usare `uncertain` quando il servizio non lo garantisce
  (`AiAssistTranscribeJobs.kt`, `AiAssistCloudFailure`), e il costruttore breve dell'engine lascia infatti il 5xx incerto.
  Il report lo mette fra le «ipotesi» (§ 6), ma il codice la tratta come un fatto.
- **Scenario:** due ore di lezione con Groq; al pezzo 9 di 12 Groq risponde 503 (sovraccarico, capita). Il lavoro va
  `failed/failed`, i pezzi 1–8 spariscono, Notes vede un fallimento senza risultato parziale.
- **Prova debole:** `TranscribeDurableTest.pieceRefusedByServiceErrorIsNotRetriedBlind` (`:197-205`) fa fallire il primo
  pezzo e controlla solo «non è `done`» e «spesa zero»: non vede la perdita dei pezzi già pagati.
- **Correzione proposta:** per un 5xx dopo la partenza usare `AiAssistCloudFailure.uncertain(status)`, come vuole
  l'engine. Il pezzo diventa «forse pagato» (`stop` → scelta di Notes, `continue` → pezzo `unresolved`), e i pezzi fatti
  restano. Dove un servizio garantisce davvero che il 5xx non costa, va scritto con la fonte. In quel caso usare
  `refused(status, eligibleAt = adesso + attesa)`: l'engine lo tratta come quota e riprende da solo senza perdere niente.
  Riscrivere la prova: 5xx al secondo di tre pezzi, il primo resta nel risultato, nessun rinvio automatico.

---

## Da correggere

### C-1 · Il «Sì» della fatturazione: Groq e Gemini con chiave a pagamento dichiarano un costo **zero** attestato
- **Dove:** `PampaiLongTranscriber.kt:221-224` (`attempt.service.cost == FREE -> 0L`) con `:103-104` (per Groq e Gemini
  `cost` è il costo del modello calcolato con `AiKeyBilling.Free`, quindi `free`).
- **Cosa succede:** con una chiave `billing` o `billing_assumed` l'`effectiveCost` dell'engine è `paid`, ma PampAI risponde
  `chargedMicros = 0` per ogni pezzo. La ricevuta dice `cost: "paid"` con `spentMicros` fermo a 0 (vedi `received`:
  `charged = piece.chargedMicros ?: a.reservedMicros`). Il registro scrive `charged` a 0 e il tetto dell'app e della
  cartella non conta mai quella spesa. «Zero richiede una prova» (KDoc di `AiAssistCloudFailure.response`).
- **Correzione:** usare `effectiveCost`, oppure le stesse regole di `AiFreeOnly.cost(provider, billing, LongJob)`, e dare
  `chargedMicros = null` quando la chiave conta a pagamento e il servizio non dà un costo. Così la ricevuta resta
  `unknown`, che è la verità. Prova: Groq con `Billing` e «Solo gratuiti» spento, dopo il «Trascrivi» la ricevuta non è
  `paid` con zero.

### C-2 · L'ospite nasce una volta sola per processo: se in quel momento i dati non sono pronti, la trascrizione sparisce fino al riavvio, e il lavoratore perde i lavori
- **Dove:** `PampaiAssistHosting.kt:251-254` (sul filo principale con i dati non pronti: subito `null`; altrove, attesa
  di 4 s) e `:158-164` (`make(null)` per tutto il processo). `AssistGateActivity.kt:34` costruisce l'ospite **sul filo
  principale** (`assistHost()` in `onCreate`). `TranscribeWorker.kt:61`: `deps.host() ?: return Result.success()`.
- **Scenario:** PampAI è fermo; Notes apre il foglio del consenso. L'Activity costruisce l'ospite sul filo principale prima
  che `DataStartup` abbia finito (alla prima apertura dopo l'aggiornamento c'è anche la copia `v15-backup` e la
  migrazione). La trascrizione non nasce, e per tutto il processo `assist_scope` non ha `transcribe`. Un
  `TranscribeWorker` che parte in quel processo trova `host() == null` e risponde `success()`, quindi il lavoro unico è
  chiuso. Il lavoro resta in Room senza un risveglio finché un altro processo non rifà `attach`.
- **Correzione:** (a) non decidere la trascrizione una volta per tutte: tenere la parte come lazy a sé, con un nuovo
  tentativo quando i dati diventano usabili (l'ospite dell'engine accetta le parti solo al costruttore: in quel caso
  rifare l'ospite, oppure chiedere all'engine una `attach` tardiva); (b) nel lavoratore, con l'ospite senza trascrizione
  e lavori in Room non finiti, `Result.retry()` invece di `success()`; (c) prova: ospite costruito sul filo principale a
  dati non pronti, poi dati pronti, poi `assist_scope` ha `transcribe` e il lavoratore porta a termine.

### C-3 · L'ultimo pezzo, se l'intestazione dichiara più audio di quanto se ne decodifica, avanza di 1 ms alla volta
- **Dove:** `AndroidTranscribeCodec.kt:128` (`…coerceAtLeast(startMillis + 1)`) con `PampaiTranscribeTemps.kt:91-111`.
- **Cosa succede:** con una durata d'intestazione più lunga dei campioni veri (MP3 VBR, WebM, file troncati: tutti nei
  `formats`), il decoder arriva a fine flusso prima di `windowEndMillis`. `encode` restituisce un valore minore di
  `duration`, e i giri dopo non decodificano niente e restituiscono `start + 1`. Ne nascono pezzi da 1 ms, uno per giro,
  finché non si arriva alla durata dichiarata. Ogni pezzo vuoto o è un file di 0 byte (`AiAssistTranscribePart` lo
  rifiuta: lavoro `audio_unreadable` dopo minuti di lavoro), o è un M4A con la sola intestazione, che poi va al servizio
  come richiesta a sé (Groq fattura almeno 10 s a richiesta).
- **Correzione:** a fine flusso il codec deve dire «finito qui». Per esempio restituire la fine vera e un segno `eos`, e il
  preparatore chiude con `complete = true` e la durata vera (o `audio_unreadable` se mancano più di qualche secondo).
  Mai inventare `start + 1`. Va provato sul dispositivo con un MP3 VBR.

### C-4 · Il foglio della fatturazione può chiedere della chiave sbagliata
- **Dove:** `TranscribeWiring.kt:89-92` (`askBilling` = il primo servizio con `billing == Unknown` nell'ordine di
  «Voce»), `TranscribeChoices.kt:64-76` e `:107-109`.
- **Cosa succede:** l'engine mette `key_billing` per il primo servizio **dopo** `options()` (che ordina, filtra per «Solo
  gratuiti», tetto e quote: `AiAssistTranscribeHost.kt:237-298`). `askBilling` ignora tutto questo. Con Groq in quota e
  Gemini `unknown`, oppure con un ordine diverso, il foglio chiede «La chiave di Groq ha la fatturazione attiva?» mentre il
  lavoro aspetta Gemini. La risposta scrive lo stato della chiave sbagliata, `billingChanged` risveglia il lavoro, e il
  lavoro torna in `key_billing` con un'altra notifica. Con `provider == null` il foglio offre Sì/No/Non lo so senza
  scrivere niente.
- **Correzione:** l'engine non mette il servizio nella pausa (`quote` vale solo per `price_confirm`, `save` riga 519).
  Chiedere all'engine di valorizzare `quote` anche per `key_billing` (richiesta per l'orchestratore). Intanto PampAI può
  rifare la stessa scelta dell'engine, oppure, se il fornitore non è certo, non mostrare il foglio e mandare a «Chiavi».

### C-5 · Le prove «processo fermato» non fermano il processo dell'engine
- **Dove:** `TranscribeKit.kt:199-214`: `restart()` rifà l'ospite sulla **stessa** cartella dei risultati. I riscontri e
  le liquidazioni dell'engine stanno in mappe statiche indicizzate per cartella (`AiAssistTranscribeSettlement.kt`,
  `AiAssistSettlements` companion: `returns`, `unresolved`, `cancellations`), che nella stessa JVM sopravvivono al
  `restart`. Il KDoc lo dice: «Nella stessa JVM il grafo ricreato ritrova i riscontri».
- **Cosa succede:** `killedAfterDispatchIsUncertainNoResend` (`TranscribeDurableTest.kt:114-133`) passa dalla strada della
  memoria (il riscontro catturato all'annullamento), non da quella di Room sola (`attempt.dispatched = true` →
  `interrupted` → `MAY_HAVE_DISPATCHED`), che è l'unica di un vero arresto. L'esito atteso è lo stesso, ma la strada
  durevole non è provata.
- **Correzione:** una prova che scrive in Room una riga con un tentativo `dispatched` (come la lascerebbe un processo
  morto) e fa nascere l'ospite su una cartella dei risultati **nuova**: `uncertain_spend`, zero rinvii, registro
  `uncertain`. Lo stesso per «fermato durante la preparazione».

### C-6 · «Non chiedere più» resta dopo la revoca e dopo «togli l'app»
- **Dove:** `TranscribeTables.kt:110-111` (`deleteFor`), mai chiamato.
- **Scenario:** Alessio dà «Non chiedere più» a Notes per `whisper-…` su OpenRouter, poi revoca la trascrizione a Notes (o
  la toglie da «App che usano PampAI»). Mesi dopo ridà il sì: Notes spende di nuovo senza chiedere e senza limite, e la
  pagina per vederlo (.5b) non c'è ancora. G2 vuole un sì consapevole: una revoca deve cancellarlo.
- **Correzione:** alla revoca del bisogno `transcribe` e in `AssistRevocationCoordinator.forgetApp`, chiamare
  `modelApprovals().deleteFor(pkg)`. Serve una prova.

### C-7 · Il foglio del prezzo sconosciuto non dice quello che P-36 § 6 chiede
- **Dove:** `TranscribeChoices.kt:55-63`.
- **Cosa manca:** la durata dell'audio, e la frase di P-37 § 4 «Dopo il primo uso PampAI conoscerà il prezzo e non
  chiederà più». In più «Non chiedere più» è un tasto che conferma subito, non una casella col testo accanto: il testo di
  G2 c'è solo nella frase dell'engine, mescolata al messaggio. Con `quote == null` il tasto «Non chiedere più» conferma il
  lavoro ma non salva niente (`:104`), senza dirlo.
- **Correzione:** aggiungere la durata (da `job.durationMillis`, arrotondata ai minuti) e la frase del primo uso; con
  `quote == null` non mostrare «Non chiedere più». La casella vera può aspettare la .5b, ma va scritto nel report come
  scostamento.

### C-8 · Lavoro unico `KEEP` più un seguito unico `APPEND_OR_REPLACE`: un risveglio «subito» si può perdere
- **Dove:** `TranscribeWorker.kt` `enqueue` (`KEEP`, per lavoro) e `followUp` (nome unico per tutti, senza `KEY_PACKAGE`).
- **Cosa succede:** se per quel lavoro c'è già un lavoro unico in attesa con un ritardo lungo (per esempio `waiting_quota`
  fino a `eligibleAt`), un `wake()` dell'engine (`enqueue(now)`) viene ignorato da `KEEP`. Il lavoro riparte solo al
  vecchio orario o al seguito (fino a 6 ore). È la regola dell'engine («lavoro unico KEEP»), ma in PampAI l'effetto è un
  ritardo che P-36 § 16 non vuole («a scelta fatta riprende prima»). In più il seguito non porta il pacchetto, quindi la
  notifica del servizio dice «PampAI trascrive per un'app Pampa» (`TranscribeWorker.kt:63`, `labelOf` sul pacchetto di
  PampAI).
- **Correzione:** per un `atMillis <= adesso` usare `REPLACE` (o un nome «subito» a parte); mettere il pacchetto nel
  seguito, o il pacchetto del primo lavoro vivo.

---

## Note

- **N-1** `PampaiTranscribeJobs.kt:80`: il controllo di `charge_unresolved` in `reserve` usa `service.cost` e non
  `effectiveCost` (una chiave Groq a pagamento con prezzo ignoto passa). L'engine fa già il controllo giusto prima
  (`nextAttempt`), quindi qui è solo una seconda cintura più debole. Allinearla.
- **N-2** `AndroidTranscribeCodec.kt:195-205`: il ricampionamento lineare da 44,1 o 48 kHz a 16 kHz senza filtro
  passa-basso porta aliasing (sibilanti e rumore sopra gli 8 kHz ripiegati nella banda della voce). Può peggiorare un po'
  il riconoscimento. Si misura sul Tab S9; un filtro FIR corto prima della decimazione costa poco. In più il codec non
  compensa il ritardo d'innesco dell'AAC (circa 64–128 ms per pezzo) nei tempi assoluti delle parole.
- **N-3** `PampaiTranscribeTemps.split` (`:119-150`) codifica fino a 10 minuti dentro `synchronized(jobs)` dell'engine
  (`split` è chiamato da `nextAttempt`): per quel tempo ogni `transcribe_status` aspetta. Succede di rado (il pezzo
  pesa ~3,6 MB contro un tetto di 18–25 MB), ma va scritto.
- **N-4** `PampaiLongTranscriber.capabilities` (`:71-82`) fa `runBlocking(io)` con letture e una scrittura in Room
  (`keyStates.observe`) e la scansione di **tutto** il registro delle spese per ogni fornitore (`TranscribeWiring.kt:106-114`,
  `transcribeSpend().all()`). L'engine la chiama anche dentro `onDispatch`, sotto il monitor dei lavori. Va bene oggi; con
  il registro che cresce (`deleteSettledBefore` non è mai chiamato) la conviene una query per servizio e modello con
  `LIMIT 5`.
- **N-5** `TranscribeTables.kt:209-210` `deleteSettledBefore`, `:110-111` `deleteFor`, `TranscribeCapDao.upsert/delete`:
  codice per ora morto (in parte è per la .5b). Il tetto per app conta tutta la storia, non il mese (G2 parla di «spesa
  del mese»): da decidere con la .5b.
- **N-6** `PampaiTranscribeEvents.kt:110`: un canale solo, a importanza `LOW`, per la notifica muta del servizio e per le
  notifiche delle scelte. P-36 § 8 vuole il servizio a importanza minima, ma una scelta che ferma la spesa non deve
  sparire con lui. Servono due canali: «Trascrizioni in corso» `MIN` e «Scelte della trascrizione» `DEFAULT` silenziosa.
- **N-7** `TranscribeChoiceActivity` è esportata e cerca il lavoro per `jobId` fra **tutte** le app
  (`TranscribeChoices.kt:50-51`). Il rischio è basso: serve il `jobId`, i tasti hanno `filterTouchesWhenObscured`, e
  l'app mostrata è quella del lavoro. Il difetto 5 del report non è però dell'engine: `confirmUri(packageName, jobId)` è
  un metodo con un valore di serie che PampAI può sovrascrivere. Per esempio
  `pampai://transcribe/confirm/<impronta del pacchetto>/<jobId>` toglie l'ambiguità senza toccare l'engine.
- **N-8** I fogli usano `AlertDialog` di piattaforma, come `AssistConfirmActivity`: va bene per lo «stile delle conferme
  di oggi», ma non è il design system Fluid che il brief nomina. Da decidere con l'orchestratore (vale anche per il
  foglio di oggi).
- **N-9** Il `<permission>` di firma `${applicationId}.permission.TRANSCRIPTION` lo dichiara PampAI. Android concede un
  permesso di firma a Notes solo se PampAI c'era già quando Notes è stata installata o aggiornata. Con Notes installata
  prima, Notes non riceve il campanello finché non si aggiorna (resta la riserva di un'ora). Da dire a Notes e
  all'engine; meglio una riga nella skill.
- **N-10** `PampaiAssistHosting.kt:238`: un KDoc orfano («Il nome di un'app dalla tabella…») sopra quello di
  `transcriptionFactoryOf`. Import non in ordine in `TranscribeWiring.kt` e `PampaiAssistHosting.kt`.
- **N-11** P-36 § 15.5 «anche con il lavoro in coda dietro un altro»: `p5PriceConfirmAtAcceptPerModel` controlla che
  `position` ci sia, ma il lavoro non ha davanti un altro lavoro. Aggiungere il secondo lavoro dietro uno in corso.
- **N-12** Il report cita una `TranscribeJobCodecTest` (KDoc di `TranscribeJobCodec.kt:39`) che non esiste: l'andata e
  ritorno è in `TranscribeAdaptersTest.kt:68-77`. Correggere il KDoc.

## I 6 «difetti dell'engine» del report (§ 7)

1. **`attach` senza protezione** (`AiAssistHost.kt:283`): vero. Il ripiego di PampAI non spende niente, ma lascia i
   lavori fermi per tutto il processo (vedi C-2).
2. **`audioFingerprint` interno** (`AiAssistFileOffers.kt:32`): vero. Ho confrontato riga per riga: la copia di PampAI
   (`PampaiTranscribeTemps.kt:210-227`) è identica (primo e ultimo MiB, poi la dimensione big endian). Il rischio è la
   deriva futura. La prova `fingerprintFollowsEngineRule` rifà la regola e non confronta col risultato dell'engine: meglio
   una prova che apre un file con `AiAssistTranscribeAudio.open` dopo un `prepare` di PampAI.
3. **`FluidAacWriter` interno** (`engine-audio/.../FluidAudioWriters.kt:149`): vero.
4. **`AiAssistTranscribeWire` interno** (`AiAssistTranscribeWire.kt:5`): vero, ma non pesa.
5. **`confirmUri` senza pacchetto**: non è un difetto dell'engine. Il metodo riceve il pacchetto ed è sovrascrivibile
   (N-7).
6. **(a) «Continua senza i tempi» → `waiting_quota` con soli servizi a parole**: vero dal codice
   (`AiAssistTranscribeHost.kt`, ramo `continue_without_words`: senza un `segmentOption` va in `waiting_quota`). È una
   domanda giusta per l'engine. **(b) La riserva di un'ora con `ui.choices = app`**: non è un difetto. P-36 § 4 la vuole
   proprio per Notes («se una pausa … non è stata letta da Notes entro un'ora di schermo acceso, PampAI mette una sua
   notifica»). I § 15.6–7 parlano delle notifiche immediate. Engine e prove sono giusti.

**Da aggiungere per l'engine:** `quote` (o il servizio) anche nelle pause `key_billing`, così PampAI sa di quale chiave
chiedere (C-4).

## Cosa ho controllato e regge

- **Registro e lavori:** `reserve` scrive riga e prenotazione in una transazione e rifiuta senza scrivere; `put` salda il
  tentativo precedente nella stessa transazione e regge la ripetizione (un secondo `put` dopo un commit riuscito non
  salda due volte); `remove` chiude i tentativi aperti come `not_dispatched` o `uncertain`; `budget` conta pagati e
  incerti come la ricevuta (`p18` coerente).
- **Durata e ripresa:** WorkManager 2.12 (`core-assistant/build.gradle:56`) gestisce `onTimeout` di
  `SystemForegroundService`; `dataSync` dichiarato con `tools:node="merge"`; un rifiuto di `setForeground` non ferma il
  giro; l'annullamento del lavoratore durante l'invio diventa «forse pagato» (giusto).
- **Room v16:** solo tabelle nuove, `defaultValue` sulle colonne facoltative, `AutoMigration(15, 16)`, schemi 7–15
  controllati, copia `v15-backup` provata per la via di `DatabaseModule.provideDatabase`. Niente chiavi esterne né
  cascate (le righe del registro devono restare dopo il lavoro: va bene).
- **Soldi:** «Solo gratuiti» è applicato dall'engine con lo stato delle chiavi di PampAI; `key_billing` ferma prima della
  prenotazione; un diniego locale prima della partenza è `AiAssistNotDispatched`; rete o tempo scaduto dopo la partenza
  sono «incerti»; il «Non chiedere più» è per app, servizio e modello.
- **Privacy:** nei log solo nomi di eccezioni; notifiche col nome dell'app e la frase dell'engine; nessuna riga in
  «Dalle app»; `toString` ripuliti; il provider dei risultati non è esportato; il nome del lavoro di WorkManager e la
  cartella dei temporanei sono impronte.
- `strictToolExecution` e il prompt: nessun file toccato.

## Cosa non ho potuto verificare

- Niente build e nessuna prova lanciata (sola lettura): gli esiti del § 4 del report li prendo come scritti.
- Il codec Android vero (`AndroidTranscribeCodec`): letto, non eseguito. Restano da provare sul dispositivo i tempi
  assoluti, la divisione dopo un 413, il primo piano negato e l'audio non M4A (C-3, N-2).
- La soglia esatta di B-1 sul Tab S9: il peso per ora è una stima dal formato del JSON, non una misura. La regola dei
  2 MiB della `CursorWindow` è quella che PampAI rispetta già nell'import.
- Se Groq, OpenRouter e Mistral fatturano un 5xx: non verificato (vale anche per il report). B-3 non dipende da questo,
  perché anche senza costo il lavoro finisce e perde i pezzi pagati.
- `AssistRevocationCoordinator.forgetApp` e il percorso «togli l'app» → engine → annullamento dei lavori: non toccati
  dalla 5a, non seguiti fino in fondo.
- Il lato Notes (le `<queries>` per `pampai://`, il permesso del campanello, `consentIntent(needs)`).
