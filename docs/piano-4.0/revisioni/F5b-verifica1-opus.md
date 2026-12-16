# F12.pampai.5b + .27c · Verifica 1 (Opus) — verbale

Revisore indipendente, sola lettura. Ramo `f12/5b-trascrizione-impostazioni`, commit **`eea8fac2`**, base `8539fcd2`
(31 file, `git diff 8539fcd2..eea8fac2`). Engine `2f13ea06` (R38), non toccato. Nessuna build, nessun dispositivo.

## Verdetto: **SI UNISCE**

Nessun bloccante. Le decisioni di Alessio sui soldi (G2, G3, H5) e il contratto P-40 sono rispettati nel codice, la v17
è solo additiva e parte dalla stessa v16 di `main`. Restano due correzioni (C-1, C-2) da fare prima dell'uscita, non
prima dell'unione, e alcune note.

## Cosa ho verificato e come

- **G3 / H5 (fatturazione).** `TranscriptionBilling.set` (`core-assistant/.../transcribe/TranscriptionBilling.kt:24-56`)
  rilegge impronta e revisione sotto `KeyStoreWriteLock`, rifiuta una scelta mostrata per una chiave poi cambiata,
  scrive `AiKeyStore.setBilling` (legato all'impronta, `engine-ai/.../keys/AiKeyStore.kt:298-310`) e `ai_key_states`, poi
  sveglia le pause `key_billing` di quel servizio con `host.billingChanged` (stesso monitor `jobs` dell'engine,
  `AiAssistTranscribeHost.kt:629`). Il foglio in «Chiavi» (`TranscriptionModels.kt:108-155`) offre «Sì», «No», «Non lo so
  (conta a pagamento)» e mostra «Non detto» prima. Una chiave nuova riparte da `Unknown` perché l'engine lega la risposta
  all'impronta e `saveAndVerify` registra subito la nuova revisione (`AssistantSettingsViewModel.kt:132`). Prove:
  `billingMovesWaitingToFreeService` (con «Solo gratuiti» né «Sì» né «Non lo so» chiamano Groq, il lavoro passa a
  Gemini), `newKeyRejectsOldAnswerAndAsksAgain` («Non lo so» porta a `price_confirm`, cioè a pagamento; la chiave nuova
  torna a `key_billing`). Coperto.
- **G2.** La riga «Prezzo sconosciuto senza chiedere · servizio · modello» con «Senza un tetto la spesa non ha limite»,
  la spesa del mese e l'interruttore (`AssistAppsRoute.kt:233-242`); spegnerla cancella la riga in
  `assist_model_approvals` (`TranscriptionSettings.kt:146-150`, `TranscribeTables.kt:120-122`) e il controllo dei sì
  rilegge Room a ogni lavoro (`TranscribeWiring.kt:138-142`). Prova `revokeOneAsksAgainOnlyForThatModel` (chiede di
  nuovo, gli altri modelli e le altre app restano). Coperto. Il lavoro già in corso conserva il suo sì (vedi N-6).
- **Tetti.** La prenotazione (`PampaiTranscribeJobs.kt:279-306`, della .5a) ricontrolla tetto dell'app, della cartella e
  del lavoro nella transazione; la .5b estende «spesa senza importo» anche agli incerti (`TranscriptionSettings.kt:174-176`).
  Prove `lowerFolderCapStopsBeforeSending` (abbassare ferma prima della rete, togliere fa ripartire) e
  `uncertainWithoutAmountIsNotZero`. Coperto per la cartella; il ramo «tetto dell'app» del risveglio non ha prova (N-9).
- **Correzione e «Solo gratuiti».** `PampaiCorrections.kt:71-95`: servizi verificati nell'ordine della chat, avvolti da
  `FreeOnlyGuard`, più `FreeOnly.blocks` prima dell'invio; `NotReady` se bloccato. Come per le domande, un diniego di
  ammissione non passa al servizio dopo (`AiFailoverOrchestratorTest.admissionDenialIsNeverRetriedOrFailedOver`). Prova
  `freeOnlyAndGeminiJson`. Consumi: riga `CORRECT` in `usage_events` con soli numeri e pacchetto, scritta solo se c'è
  stato un invio o una risposta (`noUsageForLocalRefusal`), costo solo se comunicato dal servizio
  (`freeCostNotConfusedWithListPrice`).
- **Room v17.** Ho confrontato `16.json` e `17.json` entità per entità: 39 tabelle in entrambe, nessuna tolta o cambiata;
  solo sei colonne nuove nullable con `defaultValue: 'NULL'` (`assist_transcribe_jobs.folderLabel/durationMillis`,
  `assist_transcribe_spend.folderLabel/jobCreatedAtMillis/jobDurationMillis`, `assist_transcribe_caps.folderLabel`);
  chiavi, indici e chiavi esterne uguali. `AutoMigration(16, 17)` (`PampaiDatabase.kt:555-556`), identityHash 17
  `60f97c9d35e58275592662edd1d0031f`. Il `16.json` del commit è identico byte per byte a quello di `main@7b2cfdf0`
  (SHA-256 `3f534318…`, hash Room `9c29d339…`): chi ha la v16 unita il 15/12 migra. `Migration16To17Test` apre con
  `DatabaseModule.provideDatabase`, controlla righe (conversazioni ad albero, allegato, ricordo, riga che sembra una
  chiave) e la copia `pampai.db.v16-backup` a versione 16 senza le colonne nuove. La correzione dei conteggi della copia
  arrivata su `main` dopo la base (`3c8c21fc`, `DatabaseSafety.readFacts`) non tocca file del ramo: l'unione è pulita, ma
  le prove di migrazione vanno rieseguite sul risultato. Gli altri rami aperti che toccano Room (`f12/7a`, `f12/20b`)
  sono ancora a 15.
- **P-40 (.27c).** Consenso nel foglio unico con titolo, appunti e Vocabolario (`AssistGateActivity.kt:73-93,116`,
  testo dell'engine `AiAssistConsentNeeds.kt:130`; prova `notesCorrectAndTranscribeTogether`). Turno dell'engine passato
  così com'è: due messaggi, nessuno strumento, schema JSON (`sealedDataOnlyValidatedChanges` controlla che l'istruzione
  stia nel recinto `<segments-…>` e non nelle regole e che solo la sostituzione dal Vocabolario passi). JSON rotto:
  `invalid_output` con una chiamata (`brokenJsonOneCallAndOnlyNumericUsage`). Oltre 24.000 caratteri: `too_large`
  senza chiamate (`tooLongBeforeNetwork`). 2 in corso, il terzo `busy` (`twoInFlightThirdBusy`). Niente storia
  (`assistHistory().count() == 0`), `budget_status(kind = "correct")` e il no che lo blocca. Client Gemini e OpenRouter
  veri su HTTP locale, compreso il 400 senza secondo invio (`jsonOnGeminiAndRouterNoPhysicalRetry`). Coperto.
- **Pagine.** Solo componenti Fluid (`FluidScreen`, `FluidListGroup/Row`, `FluidToggleRow`, `FluidAlert`,
  `FluidPromptAlert`, `FluidProviderOrderList`, `FluidModelPickerPortal`, `FluidSectionHeader`, `FluidInlineMessage`),
  nessun colore o raggio scritto a mano, nessun `clickable`/ripple aggiunto; l'unico `dp` è lo spazio fra le voci.
  Testi in italiano, comprensibili. TalkBack: le prove leggono i nodi di accessibilità (riordino con le frecce,
  interruttore del modello con la frase sulla spesa senza limite).
- **Privacy.** Nel registro solo app, nome della cartella dato dall'app (`budget.label`, che P-36 § 2 usa come
  «Storia»), date, durate, importi; `toString` ridotti per le entità e le cartelle; nessun log, notifica o riga di consumo
  nuova con testi. La prova del registro controlla che la chiave tecnica della cartella non compaia. Vedi C-1 per la
  conservazione.

## Bloccanti

Nessuno.

## Da correggere

**C-1 · «Dimentica l'app» lascia nel registro i nomi delle cartelle, per sempre.**
`PampaiTranscribeJobs.kt:343,383` scrive `folderLabel` (il nome che Notes dà alla cartella) anche in
`assist_transcribe_spend` e `assist_transcribe_caps`, apposta perché «sopravviva al rilascio». Queste righe non si
cancellano mai: `TranscribeSpendDao.deleteSettledBefore` (`TranscribeTables.kt:286`) non ha chiamanti, e
`AssistRevocationCoordinator.forgetApp` (`AssistRevocationCoordinator.kt:127-185`) toglie consensi, sì per modello,
cronologia, chat e ricordi, ma non tocca registro e tetti. Prima della .5b le righe avevano solo la chiave tecnica; ora
hanno un nome scritto dalla persona.
*Scenario:* in Notes la cartella si chiama «Sedute dalla psicologa». Alessio usa «Dimentica l'app» su Pampa Notes.
Aprendo «Consumi → Trascrizione lunga» vede ancora «Pampa Notes» con «Tetto per Sedute dalla psicologa» e le date dei
lavori (`TranscriptionSettings.read` unisce anche `byApp.keys` e `limits.keys`, `:76-83`).
*Correzione:* in `forgetApp` (dopo `retire`) azzerare `folderLabel` in `assist_transcribe_spend`,
`assist_transcribe_caps` e `assist_transcribe_jobs` per il pacchetto (gli importi restano, servono ai tetti), con una
prova che dopo «Dimentica» il registro mostra «Cartella 1». Valutare anche se togliere i tetti dell'app dimenticata.

**C-2 · Il registro dice «Apri la richiesta di conferma», ma da PampAI non si apre.**
`TranscriptionLedger.kt:166-170`: per `uncertain_spend` il testo dice «Apri la richiesta di conferma e scegli se saltarlo
o riprovare»; per `charge_unresolved` «Apri quel lavoro nell'app». Il brief chiede «cosa vuol dire e cosa si può fare».
L'unica strada verso il foglio è la notifica della .5a (`PampaiTranscribeEvents.kt:243`); nessuna pagina apre
`pampai://transcribe/confirm/…` (cercato in `feature-assistant` e `app`). Un `uncertain_spend` ferma tutti i lavori a
pagamento dell'app (`charge_unresolved`).
*Scenario:* app con `ui.choices = pampai`, la persona scorre via la notifica (la .5a la ricorda come scartata,
`dismissedChoiceStaysDismissed`). In «Trascrizione lunga» vede «In pausa · Apri la richiesta di conferma…» ma la riga non
si tocca e la richiesta non esiste altrove: i lavori a pagamento restano fermi fino alla scadenza di 7 giorni.
*Correzione:* per i lavori in `uncertain_spend` (e `price_confirm`/`key_billing` se `answerIn = pampai`) rendere la riga
«In pausa» toccabile e aprire `TranscribeChoiceActivity` con l'indirizzo della decisione corrente (serve portare in
`TranscriptionEntry` pacchetto, lavoro e decisione, non testi); per `charge_unresolved` indicare quale lavoro sbloccare.
Se si preferisce non aprire il foglio dal registro, almeno cambiare la frase in qualcosa che la persona può fare davvero.

## Note

**N-1 · I due limiti R38 del report sono veri; i ripieghi sono sicuri per i soldi, con due effetti collaterali.**
(a) R38 ha `raiseJobCap` solo per `maxMicros` del lavoro e `billingChanged` per la fatturazione
(`AiAssistTranscribeHost.kt:629-645`); per i tetti di app e cartella non c'è nulla. `TranscribeParts.recheckBudget`
(`TranscribeWiring.kt:79-89`) scrive la riga sotto lo stesso monitor `jobs` dell'engine (verificato: l'engine usa
`synchronized(jobs)` sullo stesso oggetto) e la prenotazione ricontrolla tutti i tetti prima di ogni pezzo, quindi non
può far spendere oltre un tetto. Differenze rispetto al `wake` dell'engine (`:603-608`): salta `save`, quindi nessun
evento al canale vivo di Notes e nessun controllo `revoked`; mette `notified = false`. E con `folder == null` sveglia
anche i lavori fermi per il tetto della cartella o del lavoro, che tornano subito in `budget`: `save` vede il cambio e
suona il campanello di Notes, e per un'app con `answerIn != app` ripubblica la notifica di PampAI. Proposta: svegliare
solo i lavori il cui tetto più basso è quello cambiato, oppure chiedere all'engine `capsChanged(pkg, key)`.
(b) `pause(j, "key_billing")` non porta il servizio (`AiAssistTranscribeHost.kt:297`). Il ripiego usa il bersaglio salvato
alla pausa; `TranscriptionBilling.set` salta i lavori senza bersaglio (`TranscriptionBilling.kt:47`), che restano fermi
finché non si risponde dal foglio o scadono. Nessuna spesa possibile (l'engine rilegge la chiave prima di spendere).

**N-2 · Correzione: un 400 di parametro non si impara mai.** Il blocco del secondo invio (`PampaiCorrections.kt:86`)
impedisce anche il ripiego di `OpenAiCompatProvider.complete` che toglie un parametro dopo un 400; il client ricorda il
parametro tolto solo dopo un successo (`OpenAiCompatProvider.kt:111-128`). Per un modello che il profilo dell'engine non
conosce e il cui server rifiuta `response_format`, ogni correzione finisce `failed`, per sempre. Oggi i profili coprono
Groq (`ModelProfiles.kt:136-140`), quindi il rischio è sui modelli OpenRouter o Mistral non riconosciuti. P-40 chiede «una
sola chiamata» per un JSON illeggibile, non per un 400 senza addebito. Da decidere con l'orchestratore; almeno scriverlo
nel report come limite.

**N-3 · `budget_status(kind = "correct")` non è cumulativo.** `UsageEventDao.correctionCost` (`PampaiDatabase.kt:448-449`)
somma `usage_events`, che si potano a 90 giorni e si azzerano da «Consumi». Senza importo dal servizio (Gemini) il totale
è parziale, per una cartella è 0. Il report lo dice; Notes deve saperlo prima di usarlo come tetto.

**N-4 · Ricevuta «free» con una chiave Gemini o Groq fatturata.** `PampaiCorrections.kt:105`: ogni servizio diverso da
OpenRouter dà `cost = "free"`. È la «regola di oggi» della chat (P-31c), ma la ricevuta a Notes è falsa se Alessio ha
detto «Sì» alla fatturazione. Valutare `paid` quando `ai_key_states` dice `billing`/`billing_assumed`.

**N-5 · La correzione consuma la quota delle domande.** Passa da `RuntimeBudgetCoordinator.foreground` (AI-06): una
lezione di 24 ore sono circa 60 chiamate (P-40 § 2), che possono finire la quota giornaliera della chat. Va bene se è
voluto; meglio dirlo nella riga del consenso o nel report all'orchestratore.

**N-6 · Spegnere un sì per modello non ferma il lavoro già in corso.** `approvedModels` del lavoro resta
(`AiAssistTranscribeHost.kt:619-624`). Coerente col brief («il prossimo lavoro chiede di nuovo») e con la frase della
riga; da ricordare se Alessio intende «si toglie subito».

**N-7 · «Consumi» non mostra una cifra della trascrizione lunga.** La riga (`UsageRoute.kt:177`) è solo un rimando.
Il brief proponeva una riga a sé «così la persona vede tutto in un posto»: aggiungere la spesa del mese o totale nella
riga costerebbe poco. Il registro è una sotto-schermata dentro `UsageRoute` (`:101-104`) con `rememberSaveable`, non una
destinazione della navigazione: funziona, ma la prova `usageLinksToLongJobs` non tocca la riga e non verifica l'apertura.

**N-8 · «Cartella N» non è stabile.** `TranscriptionSettings.kt:99` numera le cartelle senza nome secondo l'ordine delle
chiavi: una cartella nuova con una chiave che si ordina prima rinumera le altre.

**N-9 · Prove deboli o mancanti.**
- `keysOfferBillingForGroqOnly` (`OpenRouterSttSettingsTest.kt:210`): «Fatturazione di OpenRouter» non esiste perché in
  quella prova non c'è nessuna chiave OpenRouter; l'asserzione non prova il filtro `AiKeyBilling.applies`. Aggiungere una
  chiave OpenRouter (e Gemini, che deve comparire).
- Nessuna prova del risveglio con il tetto dell'app (`recheckBudget(pkg, null)`) né dell'abbassamento del tetto dell'app.
- La pagina «Trascrizione» e la fatturazione in «Chiavi» sono provate solo a misura telefono; il tablet c'è solo per il
  registro e per «App che usano PampAI».
- Il report lo dice: diverse asserzioni sono nate dopo il comportamento, senza un rosso separato.

**N-10 · Minori.** `billing?.current(provider)` in `saveAndVerify` (`AssistantSettingsViewModel.kt:132`) non è protetto:
un errore di Room dopo il salvataggio della chiave salta la verifica. `approvalChanges()` e `accounts()` rileggono tutto
il registro a ogni scrittura di `assist_transcribe_spend` (anche durante una trascrizione); il registro non si pota mai.
Apostrofi tipografici (’) nel registro e dritti (') nelle altre pagine.

## Cosa non ho potuto verificare

- Non ho eseguito build né prove: gli esiti (2.520 prove verdi, lint, dex) sono quelli del report.
- Il ramo non contiene `3c8c21fc` di `main`: le prove di migrazione e della copia vanno rifatte dopo l'unione.
- Nessuna verifica su telefono o tablet: resa reale delle pagine, TalkBack vero, coppia di APK firmati, flusso con Notes.
- Il comportamento dei server reali di OpenRouter e Mistral con `response_format` (N-2) e i costi reali delle correzioni.
- Non ho riletto per intero la .5a: mi sono fermato ai punti che la .5b usa (prenotazione, sì per modello, fatturazione,
  monitor dei lavori).
