# F12.pampai.5b · Verifica 1 (Sonnet 5.5)

Revisione indipendente, in sola lettura, di `eea8fac2` (ramo `f12/5b-trascrizione-impostazioni`, base `8539fcd2`, 31 file,
sottomodulo `engine/` a `2f13ea06`, invariato). Ho letto il brief comune, il brief e il report della .5b, il report della
.5a, P-31c, P-36 § 4–10 e § 14, P-37, P-40, le decisioni G2, G3, H5, B6 e i file R38 dell'engine
(`AiAssistTranscribeHost.kt`, `AiAssistCorrect*.kt`, `AiKeyStore.kt`, `AiModelStyle.kt`, `TranscriptionModels.kt`).
Non ho lanciato Gradle, né prove, né dispositivi.

## Verdetto: **SI UNISCE**

Nessun bloccante. I soldi, la v17 e la correzione per Notes fanno quello che il brief chiede, e il ripiego sul risveglio dei
tetti è sicuro (e meno necessario di come lo scrive il report). Restano **3 cose da correggere** (la spesa «non nota» dei
servizi gratuiti che blocca i tetti, il nome della cartella tenuto senza fine, il risveglio che può rinotificare la stessa
pausa) e alcune note. Le C-1 e C-2 sono da fare prima del rilascio stabile;
non impediscono l'unione sul ramo di lavoro.

L'unione col `main` di oggi (`7b2cfdf0`, copia di sicurezza con conteggi) è pulita: `git merge-tree` non dà conflitti.
`git diff --check 8539fcd2..eea8fac2` è vuoto. Il commit è in italiano e con la riga di co-autore.

---

## Bloccanti

Nessuno.

---

## Da correggere

### C-1 · Un pezzo «forse inviato» a un servizio **gratuito** diventa «spesa non nota» e blocca i tetti per sempre
- **Dove:** `PampaiTranscribeJobs.kt:331` (`SETTLED_MAYBE -> row.copy(outcome = UNCERTAIN, chargedMicros = null)`),
  `TranscriptionSettings.kt:174-176` (`unpriced()` ora include `UNCERTAIN`), `PampaiTranscribeJobs.kt:282-283` (`reserve`),
  `TranscriptionSettings.kt:123-127` (`total()` → `unknown`).
- **Cosa succede:** la .5b ha esteso `unpriced()` (prima solo `CHARGED`) anche a `UNCERTAIN` con `chargedMicros == null &&
  reservedMicros == 0`. È giusto per un pezzo a pagamento a prezzo ignoto (prova `uncertainWithoutAmountIsNotZero`). Ma un
  servizio gratuito ha `price() == 0` (`AiAssistTranscribe.kt:194-196`), quindi **anche i suoi pezzi incerti hanno
  `reservedMicros == 0`**, e l'engine li chiude come `MAY_HAVE_DISPATCHED` per un 5xx o un timeout dopo l'invio
  (`AiAssistTranscribeHost.kt:1856-1860`; `PampaiLongTranscriber.kt:206-209` dà `charged = null` per 408/5xx anche se gratuito).
  La riga resta `UNCERTAIN`, senza importo e con prenotazione 0.
- **Scenario:** Alessio ha un tetto di 5 $ per Pampa Notes e una chiave Groq dichiarata «No» (gratuita). Un 503 di Groq a metà
  lezione lascia un tentativo gratuito incerto. Da quel momento: (a) il registro dice «Spesa non nota» per quell'app e quella
  cartella; (b) ogni pezzo **a pagamento** di quell'app è rifiutato con `budget` (`appCap != null && rows.any { it.unpriced() }`),
  anche con un servizio a prezzo noto e 4,99 $ di margine. Il blocco non finisce mai: la riga resta nel registro. Resta solo
  togliere il tetto. I pezzi gratuiti continuano, quindi non si perdono soldi, ma l'avviso è falso e il tetto smette di servire.
- **Correzione:** nel saldo `SETTLED_MAYBE` (e nella chiusura senza saldo, `:333-335`), se `before.service.isFree()` scrivere
  `chargedMicros = 0` (resta `UNCERTAIN`, che per `uncertain_spend` conta uguale, ma non è più «non noto»). Oppure far leggere a
  `unpriced()` un dato che distingua «gratuito» da «prezzo ignoto» (oggi la riga non lo dice). Aggiungere una prova rossa:
  servizio gratuito, errore 503 dopo l'invio, tetto per app, poi un pezzo a pagamento a prezzo noto che deve partire.

### C-2 · Il nome della cartella dato dall'app resta per sempre, e «Dimentica l'app» non lo toglie
- **Dove:** `PampaiTranscribeJobs.kt:343` (`spendRow`), `:383` (`entity`), `TranscriptionSettings.kt:160-161` (`setCap` copia il
  nome nel tetto), `TranscribeTables.kt` (`folderLabel` in `assist_transcribe_jobs`, `assist_transcribe_spend`,
  `assist_transcribe_caps`), `AssistRevocationCoordinator.kt:105-113` (`retire` cancella solo `assist_model_approvals`).
- **Cosa succede:** R38 toglie `budget.label` quando il lavoro viene rilasciato (`withoutContent()` mette `request = null`,
  `AiAssistTranscribeSettlement.kt:43-48`). La .5b, per avere il nome nel registro, lo **copia nelle righe di spesa e nei tetti**,
  che non hanno alcuna pulizia (`deleteSettledBefore` non è usata da nessuna parte) e non sono toccate né da «Dimentica l'app»
  né dal «no» all'app né da «Azzera consumi» (il testo della pagina lo dice anzi apposta). Il brief ammette il nome «come lo
  chiama l'app», ma non dice di tenerlo senza fine.
- **Scenario:** Notes manda `label: "Terapia con il dott. Bianchi"` come cartella. Alessio usa il registro, poi revoca Notes e
  tocca «Dimentica l'app» per cancellare tutto. Nel registro (appena Notes torna fra gli «app note») e nel database resta il
  nome, con date, durate e spese. Non c'è nessun modo, dall'interfaccia, di cancellarlo.
- **Correzione (a scelta):** (1) nelle righe di spesa e nei tetti tenere solo la chiave tecnica e il nome **fino a quando il lavoro
  esiste** (come fa R38), mostrando «Cartella N» per le cartelle chiuse; oppure (2) cancellare `folderLabel`
  (`UPDATE … SET folderLabel = NULL WHERE packageName = :pkg`) in `retire()`/`forgetApp`, e dare un limite di durata alle righe
  `charged`/`not_dispatched` più vecchie (per esempio 13 mesi, con la funzione già scritta). Dire nel report quale. La scelta
  1 è la più vicina a quello che fa R38 (`withoutContent()` toglie l'etichetta al rilascio).

### C-3 · Il risveglio dopo un tetto alzato può rimettere in pausa e **rinotificare** la stessa pausa
- **Dove:** `TranscribeWiring.kt:79-89` (`recheckBudget`), `TranscriptionSettings.kt:167`.
- **Cosa succede:** `recheckBudget` rimette in coda *tutte* le pause `budget` dell'app (o della cartella) quando il tetto cambia
  verso l'alto o viene tolto. Se la pausa era dovuta a **un altro** limite (tetto della cartella quando si è alzato quello
  dell'app, o tetto del lavoro dato da Notes, che PampAI non può alzare), il motore riprova, trova di nuovo `budget` e rifà
  `pause()`: lo stato cambia (queued → paused), quindi `save()` (`AiAssistTranscribeHost.kt:511-523`) considera la pausa
  «nuova» e **manda un'altra notifica** (`notified = true`, `events.notifyChoice`). Scenario: la persona alza il tetto
  dell'app da 2 a 3 $ mentre la cartella è ferma a 1 $; riceve di nuovo la notifica «Trascrizione in pausa» senza aver
  cambiato la causa. Senza il ripiego il motore, a ogni giro, rivaluta da solo le pause `budget` (vedi punto 8) e una
  ripausa con lo stesso motivo non cambia stato, quindi **non** rinotifica: il doppio avviso lo introduce il ripiego.
- **Correzione:** in `recheckBudget` svegliare solo il lavoro che il nuovo limite può liberare: calcolare con gli stessi numeri
  del `reserve` (spesa dell'app/cartella contro il nuovo tetto, e il limite del lavoro `request.budget.maxMicros` contro
  `receipt.spentMicros`) se il pezzo successivo ora passerebbe, e svegliare solo allora. In alternativa, accettare il doppio
  avviso e scriverlo nel report. Non è un problema di soldi.

---

## Note

- **N-1 · Il «Non chiedere più» si vede ed è onesto, ma più debole delle parole di P-36 § 6.** La riga in «App che usano PampAI»
  dice «Senza un tetto la spesa non ha limite» (`AssistAppsRoute.kt:237`), P-36 § 6 e G2 dicono «la spesa non avrà un limite».
  La versione condizionale è **più esatta** (con un tetto il prezzo ignoto si salta, P-36 § 6) e va bene. Si toglie davvero:
  `revoke` cancella la riga (`TranscribeTables.kt`), l'engine rilegge `cloud.approved(...)` a ogni controllo
  (`AiAssistTranscribeHost.kt:303`), quindi anche un lavoro già in coda richiede di nuovo la conferma al pezzo dopo. Il sì già
  dato a *quel* lavoro (`approvedModels`) resta, come per «una volta per lavoro». La prova `revokeOneAsksAgainOnlyForThatModel`
  copre «gli altri modelli e le altre app restano».
- **N-2 · Le righe di approvazione con revisione di consenso scaduta compaiono finché non gira `reconcile`.**
  `TranscriptionSettings.approvals()` legge `dao.all()` senza confrontare `consentRevision` con quella delle preferenze
  (`TranscribeWiring.kt:131,158`). La riga è inattiva ma visibile. Cosmetico.
- **N-3 · Il numero delle cartelle senza nome non è stabile.** `TranscriptionSettings.kt:99` usa `"Cartella ${index + 1}"` con le
  chiavi in ordine alfabetico: una cartella nuova che si ordina prima fa diventare «Cartella 2» quella che era «Cartella 1», e
  il titolo del foglio «Tetto per Cartella 2» può puntare a un'altra cartella da una apertura all'altra. Riguarda soprattutto
  le cartelle v16 senza nome. Usare l'ordine di prima apparizione (data del primo tentativo) o un'abbreviazione stabile.
- **N-4 · `saveAndVerify` ora dipende da Room.** `AssistantSettingsViewModel.kt:132` chiama `billing?.current(provider)` senza
  guardia. Se il database è nello stato di recupero (`DatabaseProblem`), l'eccezione esce prima di `verifier.verify`: la chiave è
  salvata ma non verificata, e la persona vede il messaggio di errore generico di `FluidAiKeySetup`. Non cade (c'è il `try`
  dell'engine), ma prima la pagina Chiavi non toccava Room. Avvolgere in `runCatching` (la riga si riallinea comunque alla
  prima `observe`).
- **N-5 · La ricevuta della correzione dice «gratis» anche per una chiave dichiarata fatturata.** `PampaiCorrections.kt:105`
  (`id != OPENROUTER … -> "free"`). È la regola dell'engine per la chat (`AiModelStyle.kt:358`, «Chat → Free: la regola di
  oggi»), quindi coerente con G3, che parla solo di lavori lunghi e immagini. Ma Notes mostrerà «gratis» per una chiave che
  Alessio ha detto «Sì». Se si vuole più onestà: `unknown` quando `AiKeyBilling` è `Billing/BillingAssumed`. Decisione di
  prodotto, non un difetto.
- **N-6 · Testi della pagina del registro.** (a) «Apri quel lavoro nell'app» (`TranscriptionLedger.kt:167`) non dice **quale app**
  (Notes o PampAI): con `ui.choices = pampai` la scelta si fa nel foglio di PampAI, aperto dalla notifica. (b) «se manca anche
  una stima puoi usare solo modelli gratuiti» (`:119`) usa «stima» senza spiegarla. (c) La riga vuota «Lettura del registro…»
  ha un secondo testo vuoto (`:144`): TalkBack legge una riga vuota. (d) «Consumi» non ha parole di ricerca per «tetto» e
  «trascrizione lunga» (`SettingsDirectory.kt:124`).
- **N-7 · Il registro rilegge tutte le righe di spesa a ogni invalidazione.** `TranscriptionSettings.read()` fa
  `transcribeSpend().all()` e raggruppa in memoria a ogni cambio delle tre tabelle, e la tabella dei lavori cambia a ogni pezzo.
  Con la pagina aperta e un lavoro di 24 ore sono molte letture di una tabella che non si pota mai. Non è un difetto oggi; con
  la C-2 (potatura) migliora da solo.
- **N-8 · Prove che mancano o che reggono meno di quanto dice il report.**
  - Il tetto **dell'app** si prova solo come `2_000_000` che non scatta: nessuna prova lo **abbassa** (`exceeds(appCap …)` e
    `setCap(NOTES, null, …)` sono coperti solo in lettura). Il tetto della cartella è provato abbassato e tolto.
  - `recheckBudget` è provato solo da `previous → null`. Il ramo `micros > previous` (alzare, non togliere) e il filtro per
    cartella (`request.budget.key != folder`) non hanno prove.
  - Nessuna prova su un servizio gratuito con chiave «No» che continua a partire con «Solo gratuiti» acceso (la prova
    `billingMovesWaitingToFreeService` copre «Sì» e «Non lo so»).
  - Le prove Compose controllano il nodo e il testo, non la **larghezza di lettura** sul tablet (`ledgerOnTablet` rifà la stessa
    prova con un'altra dimensione), né un lettore vocale vero (il report lo dice).
  - `OpenRouterSttSettingsTest.keysOfferBillingForGroqOnly` usa un `TranscriptionBilling` finto: prova il collegamento della
    pagina, non la regola. La regola è in `TranscriptionSettingsTest`, che è buona (`newKeyRejectsOldAnswerAndAsksAgain`
    prova anche la risposta vecchia rifiutata).
  - `tooLongBeforeNetwork` e `sealedDataOnlyValidatedChanges` provano soprattutto l'engine (il limite dei 24.000 e la
    validazione sono dell'engine); per PampAI valgono come prova di cablaggio, ed è quello che servono.
- **N-9 · Il risveglio di un'altra pausa, se un giorno servisse.** `TranscriptionBilling.set` sveglia solo i lavori con
  `reason == key_billing` e con `savedTarget` dello stesso servizio. Se la riga non ha un bersaglio salvato (raro, nata prima
  della .5a) non si sveglia; è lo stesso comportamento del foglio della .5a.
- **N-10 · Schema stretto sui servizi reali.** `SCHEMA` usa `anyOf` con `additionalProperties:false`. Le prove HTTP locali
  simulano Gemini e OpenRouter, e un 400 resta una sola chiamata. Non so se **Groq** (o un modello di chat senza JSON
  strutturato) accetta `anyOf` in modalità stretta: se risponde 400 la correzione fallisce con `failed`, senza ripiego, per
  scelta di P-40. Da provare con la chiave vera, a cura dell'orchestratore (le chiavi non sono mie).

---

## Esito per punto del brief

1. **Soldi e decisioni di Alessio**
   - G3/H5: «Non lo so» conta a pagamento (`TranscriptionModels.cost` → `AiFreeOnly.cost(LongJob)`, engine); con «Solo gratuiti»
     `selectable()` toglie i modelli a pagamento e `select()` lascia solo «gratuito» o «da chiedere»; `PampaiLongTranscriber.service`
     scarta il servizio se il suo stato non coincide con quello dell'engine. Una chiave nuova cambia la revisione
     (`PampaiKeyStates.observe`) e riparte da `Unknown` (l'engine vale la risposta solo se `billingPrint == keyPrint`,
     `AiKeyStore.billingFor`).
     La risposta nel foglio rifiuta un'impronta cambiata (`TranscriptionBilling.set`). **Verificato nel codice, e dalle prove
     `billingMovesWaitingToFreeService` e `newKeyRejectsOldAnswerAndAsksAgain`.** Differenza col foglio della .5a: la pagina può
     cambiare anche una risposta già data (Sì → No), e l'engine lo permette (`setBilling` accetta ogni valore). Va bene.
   - G2: visibile, avvisa, si toglie (N-1).
   - Tetti: l'engine controlla prima di ogni pezzo (`:1238-1243`) e `reserve()` li ricontrolla in transazione
     (`PampaiTranscribeJobs.kt:271-286`). Lavoro fermo prima della rete: provato per la cartella. **Sì, fermano davvero.**
     Eccezione C-1 (blocco eccessivo, nella direzione sicura).
   - P-40 e «Solo gratuiti»: `AssistExecutor.providersFor` (guardia) + `FreeOnly.blocks` sul modello effettivo; un solo invio
     garantito da `beforeDispatch`; consumi in `usage_events` con `kind = "CORRECT"` e senza testo. **Sì.**
2. **Room v17.** `AutoMigration(16, 17)`, sei colonne `TEXT/INTEGER DEFAULT NULL` annullabili in tre tabelle, 39 tabelle in tutto
   (confrontate 16.json e 17.json: nessuna differenza fuori dalle sei colonne, dal `createSql` e dall'`identityHash`);
   `16.json` invariato (SHA-256 `3f534318…`, come dice il report); `17.json` con hash `60f97c9d…`. La prova
   (`v16RowsAndBackupKept`, `autoMigrationMatchesExport`) apre davvero la v16 con righe finte, passa dal `DatabaseModule`, verifica la
   copia `pampai.db.v16-backup` (versione 16, colonna assente) e le conservate. Chi ha già la v16 riceve solo le colonne nuove
   a `NULL`: la persona con righe v16 vede «Cartella N» e le durate ricostruite (`entries()`), senza inventare un nome. Le due
   prove vecchie che asserivano `16` sono state rese `>= 16` / `PAMPAI_DB_VERSION`, in modo corretto.
3. **P-40 (.27c).** Consenso dentro il foglio di Notes (`AssistGateActivity.kt:73-93,116`, prova
   `notesCorrectAndTranscribeTogether` con le parole «Vocabolario», «titolo», «appunti»); JSON rotto → `invalid_output` e una sola
   chiamata (prova `brokenJsonOneCallAndOnlyNumericUsage`); oltre 24.000 caratteri → `too_large` prima della rete; istruzione nel
   testo resta dato (recinto, prova `sealedDataOnlyValidatedChanges`); due in corso e la terza `busy` (prova
   `twoInFlightThirdBusy`, il limite è dell'engine); nessuna storia (`assistHistory().count() == 0`) né «Dalle app»;
   `budget_status(kind = "correct")` legge le sole correzioni (123 micro dopo una chiamata da 0,000123 $); consumi con `kind`
   e senza testo. Il limite dei 10 al minuto è dell'engine.
4. **Le pagine.** Solo componenti Fluid (`FluidScreen`, `FluidListGroup`, `FluidListRow`, `FluidToggleRow`, `FluidAlert`,
   `FluidPromptAlert`, `FluidInlineMessage`, `FluidChip`); nessun `Color(`, raggio o `MaterialTheme` nei file nuovi o toccati
   (cercati con grep). Italiano chiaro salvo le note N-6. Navigazione: Impostazioni → Modelli → Trascrizione (e dal Hub),
   Chiavi e privacy → «Fatturazione delle chiavi», Consumi → «Trascrizione lunga», App che usano PampAI → app → correzione e
   «Prezzo sconosciuto senza chiedere». TalkBack: i sottotitoli sono nel `contentDescription` (verificato dalla prova
   `notesControlsHaveAccessibleLabels`) e il riordino ha frecce con descrizione (prova `transcriptionOrdersAndFiltersModels`).
5. **Privacy.** Nessun titolo, testo o nome di file: `TranscribeSpendEntity`, `TranscribeCapEntity`, `TranscriptionFolder`
   hanno un `toString()` che non scrive il resto; `CORRECT` ha solo token, costo, durata, errore di categoria e pacchetto
   del chiamante. Nessun `Log`. Unica eccezione da correggere: C-2 (il nome della cartella, consentito dal brief ma tenuto
   senza fine).
6. **Le prove.** Sono vere in 6 su 7 aree; i buchi sono in N-8.
7. **Il resto.**
   - Concorrenza: `recheckBudget` e `TranscriptionBilling.set` usano `synchronized(jobs)`, lo stesso monitor di `confirmPrice`,
     `billingChanged`, `raiseJobCap` e `rememberOnConfirmation`; nessuno scambio di blocchi pericoloso
     (`KeyStoreWriteLock` poi `synchronized(jobs)`, mai al contrario: il motore non prende il mutex delle chiavi).
   - Errori ingoiati: i `runCatching { … }.getOrNull()` della pagina Chiavi portano a un messaggio visibile («Riprova»);
     `TranscriptionLedgerViewModel.setCap` rilancia l'annullamento. Un `CancellationException` dentro il `runCatching` dei
     fogli viene inghiottito, innocuo (scope di composizione).
   - Codice morto: nessuno trovato. `AssistAppsViewModel.revokeApproval` richiede `requireNotNull(transcription)` e il
     costruttore di Hilt lo passa sempre.
   - Regole del brief comune: `engine/` non toccato, nessun permesso nuovo, nessuna chiave in chiaro nelle prove
     (`chiave-di-prova-groq`), `PromptTokenBudgetTest` e `StrictToolExecutionTest` non toccati, la correzione non usa strumenti.
8. **I due «limiti R38» del report: veri, il ripiego è sicuro.**
   - *Risveglio dopo la modifica dei tetti.* Vero, ma **più lieve di come lo scrive il report**: in R38 solo `raiseJobCap`
     (tetto del singolo lavoro) risveglia **subito** una pausa `budget`. Però `nextAttempt()` salta solo le pause con una
     scelta, `uri_lost` e `model_not_installed` (`AiAssistTranscribeHost.kt:1206`): una pausa `budget` o `charge_unresolved`
     viene **rivalutata a ogni giro del lavoratore**, e il lavoratore periodico gira ogni 15 minuti
     (`TranscribeWorker.kt:159-161`). Quindi un tetto alzato o tolto sarebbe preso comunque, entro ~15 minuti, senza il
     ripiego: manca solo l'immediatezza. Il report non lo dice («manca l'equivalente» fa pensare che il lavoro resti fermo).
     Va detto nel report e chiesto all'engine solo per la rapidità. `recheckBudget` replica `wake()`
     (`state = queued|preparing`, `reason = null`, `eligibleAt = null`, `fallback = null`, `resumed = true`,
     `pauseScreenMillis = null`) sotto lo stesso monitor, esclude i lavori con un tentativo aperto o scaduti, e accoda il
     lavoro con `enqueue`. Il ponte ricontrolla consenso, prezzo, tutti i tetti e termine prima di ogni invio (`step()`
     e `reserve()` atomico), quindi un risveglio «in più» non può spendere oltre un tetto. Differenze da `wake()`: non passa da
     `save()` (nessun evento «progress» al canale di Notes finché non arriva il pezzo successivo; `jobs.changed` ritira comunque
     le notifiche vecchie), non guarda `revoked()` (lo fa il giro dopo). Effetto da correggere: C-3. Chiedere un metodo
     all'engine è la strada giusta.
   - *Pausa `key_billing` senza servizio.* Vero (`:297-298`, la pausa non espone il servizio). La .5b usa il bersaglio salvato
     in Room (`savedTarget`) per scegliere i lavori da svegliare; `billingChanged` rilegge la chiave e può solo rimettere la
     pausa. Sicuro.

---

## Cosa non ho potuto verificare

- **Nessuna esecuzione**: non ho lanciato Gradle né le prove, quindi i totali del report (2.520 prove, 0 fallimenti, lint, dex)
  e i 27 metodi nuovi (contati: 8 + 8 + 2 + 6 + 2 + 1, tornano) sono dichiarati, non riprodotti. Non ho verificato il grafo
  Hilt (`TranscriptionSettings` e `TranscriptionBilling` iniettati nei ViewModel) né la compilazione dopo l'unione con
  `7b2cfdf0`.
- **Nessun dispositivo, nessun servizio vero, nessuna chiave**: il flusso con Notes, i fogli veri su telefono e tablet,
  TalkBack reale, la correzione con Gemini/OpenRouter/Groq veri (N-10) e la coppia di APK firmati restano da provare.
- Non so se `origin/f12/5b-trascrizione-impostazioni` è stato spinto (il brief lo chiedeva, il brief comune lo vieta: non ho
  controllato il remoto).
- Non ho letto `engine-ai-ui` (`FluidProviderOrderList`, `FluidModelPickerPortal`): ho preso per buone le firme dalla
  compilazione del report.
- Non ho verificato che le righe di spesa v16 reali non contengano già `UNCERTAIN` senza importo (C-1): se esistono, dopo il
  rilascio i tetti per app inizierebbero a rifiutare pezzi a pagamento per quelle app. Vale la pena un controllo sul
  database vero prima di rilasciare, ma non serve toccarlo ora.
