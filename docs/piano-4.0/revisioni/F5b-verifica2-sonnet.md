# F12.pampai.5b + .27c · Verifica 2 (Sonnet 5.5) — verbale

Revisore indipendente, sola lettura. Ramo `f12/5b-trascrizione-impostazioni`, commit **`1a1a0163`** (worktree `D:\t3-worktrees\pampai\f12-5b`).
Giro 1 su `eea8fac2`, verbali `F5b-verifica1-opus.md` e `F5b-verifica1-sonnet.md` (`540f8b21`). Ho letto `git diff 540f8b21..1a1a0163`
(codice e prove), il report (sezione «Correzioni giro 1» e il resto), i due verbali del giro 1, il brief comune, il brief della .5b,
P-40 e le decisioni G2, G3, H5, B6, e nell'engine (R38, `2f13ea06`, sottomodulo pulito) `AiAssistTranscribeHost.kt`
(`nextAttempt` 1194–1269, `wake`, `billingChanged`, `raiseJobCap`), `OpenAiCompatProvider.kt` e `AiAssistTexts.kt`.
Non ho lanciato Gradle, prove, né dispositivi. `main` (`ff78acdb`) è antenato di `1a1a0163`; `git diff --check origin/main..HEAD` è vuoto;
il worktree è pulito; tutti i commit del giro 1 sono in italiano con la riga di co-autore.

## Verdetto: **SI UNISCE**

Nessun bloccante. Ogni rilievo del giro 1 che il report dice chiuso è chiuso nel codice (tabella sotto), con prove che falliscono davvero
senza la correzione. Non ho trovato regressioni sui soldi, sulla v17 o su P-40. Restano **due cose da correggere** (la C-1 conviene farla
**prima** dell'unione, perché dopo costa una v18) e alcune note.

---

## 1. Chiusura dei rilievi del giro 1

O = verbale Opus, S = verbale Sonnet. «Chiuso» vuol dire che l'ho riletto nel codice e che la prova indicata prova quello che dice.

| Sigla | Esito | Dove l'ho verificato |
|---|---|---|
| O C-1, S C-2 (nome della cartella tenuto per sempre) | **chiuso** | `spendRow` non scrive più `folderLabel` (`PampaiTranscribeJobs.kt:347–371`), `setCap` non lo copia più (`TranscriptionSettings.kt:196`), `read()` prende il nome solo dalle intestazioni dei lavori ancora vivi (`:127`). `retire()` (`AssistRevocationCoordinator.kt:105–122`, chiamato da «No all'app» e da «Dimentica») azzera le tre tabelle del pacchetto in una transazione, lasciando importi e tetti. `entity()` ricalcola `folderLabel` da `request`, che il rilascio toglie. Prove: `onlyDurationSurvivesRelease`, `clearNames(forget/revoke)` (controllano anche `label !in body`, e che l'altra app non sia toccata). Resta solo il rilievo C-1 nuovo qui sotto (colonne senza più scrittori). |
| O C-2, S N-6a (la riga del registro non apre la conferma) | **chiuso** | `TranscriptionSettings.read()` (`:76–101`) calcola per ogni pausa con scelta l'indirizzo attuale (`ChoiceAddress.of`) solo se la scelta è di PampAI (`PRICE`, `BILLING`, `answerIn == "pampai"`, o avviso già emesso). `TranscriptionLedger.kt:158–196`: riga «Apri la conferma» con `context.startActivity(choice.intent(context))`; `charge_unresolved` rimanda al lavoro da risolvere con data e app; senza indirizzo dice «Apri {app}». L'attività accetta già l'intento (stessa app, `TranscribeChoiceActivity` richiede il permesso di firma ma il chiamante è lo stesso UID). Prove: `ledgerReopensDismissedDecision` (notifica scartata → l'indirizzo apre il foglio vero e `skip` funziona), `ledgerRespectsWhereToAnswer`, `tapOpensExactConfirmation` (controlla componente, azione e indirizzo). |
| O N-1a, S C-3, O N-9, S N-8 (risveglio dopo il tetto: doppio avviso, nessuna prova) | **chiuso** | `recheckBudget` (`TranscribeWiring.kt:79–88`) non riscrive più le righe: accoda solo il worker (`enqueue`, poi `break`) e lascia la pausa com'è. Il worker ora entra in `runWorker()` anche con sole pause `budget` (`TranscribeWorker.kt:96,151`), e `nextAttempt` le riesamina tutte (`AiAssistTranscribeHost.kt:1218–1243`): una ripausa con la stessa causa non cambia stato, quindi non rinotifica. `break` è corretto perché `runWorker` scorre tutti i lavori. Prove: `appCapWakesWorkerWithoutClearingPause` (abbassa, alza, un solo `enqueue`, pausa intatta, poi il lavoro finisce), `higherAppCapDoesNotRepeatFolderAlert` (`publications == 1` dopo l'alzata dell'app con la cartella ancora bloccata; l'alzata di un'altra cartella non accoda niente), `lowerFolderCapStopsBeforeSending`. |
| S C-1, S N-8 (pezzo «forse inviato» a un servizio gratuito = spesa non nota) | **chiuso** | `TranscribeSpendEntity.uncertain(attempt)` (`PampaiTranscribeJobs.kt:316`) mette `chargedMicros = 0` solo se la tariffa fissata alla partenza è gratuita (`isFree()`: costo `free` e, per Gemini/Groq, risposta «No»), usato nei tre punti dove nasce `UNCERTAIN` (`:231`, `:338`, `:341`). Un prezzo ignoto resta `null`, quindi `unpriced()` e il blocco dei tetti restano per i servizi a pagamento. Il foglio e il registro distinguono il pezzo gratuito (`TranscribeChoices.kt:89–96`, `TranscriptionSettings.kt:92–99`, `freePiece`). Prove: `free503LeavesRoomForPaidJob` (503 su Groq «No» con «Solo gratuiti», poi un pezzo Mistral a prezzo noto parte e il successivo si ferma per tetto), `freeInterruptedRemovalCostsZero`, `freeFailureDoesNotWarnOfDoubleCharge`, `uncertainWithoutAmountIsNotZero` (resta rosso per il pagato). |
| S N-2, O N-8, S N-3 (sì scaduti visibili, numeri delle cartelle) | **chiuso** | `approvals()` filtra per revisione del consenso (`TranscriptionSettings.kt:166–176`, `TranscribeParts.consentRevision`); numerazione per prima comparsa (`:120–124`, con `all()` già ordinato per data e `@Upsert` che non cambia l'ordine). Prove `expiredConsentHidesApproval`, `numbersFollowFirstAppearance`. |
| O N-2, S N-10 (un 400 su `response_format` non si impara mai) | **chiuso, con un limite** | `PampaiCorrections.kt:65,87–98`: dopo il 400 che il client ha attribuito a `response_format` (stato 400, `RESPONSE_RECEIVED`, `structuredOutput`, `adaptation` che nomina il campo) quel servizio e modello perdono lo schema dalla correzione seguente; un solo invio per richiesta resta. Prova HTTP locale su 4 chiamate in `jsonOnGeminiAndRouterNoPhysicalRetry`. Limite: la memoria è del processo (vedi N-2). |
| O N-3, O N-5 (quota condivisa, azzeramento) | **chiuso** | `AssistAppsRoute.kt:225`, `UsageRoute.kt:398`; prove `resetExplainsCorrectionTotal`, `trackerResetClearsOnlyCorrectionTotal`, `notesControlsHaveAccessibleLabels`. |
| O N-4, S N-5 (ricevuta «free» con chiave fatturata) | **chiuso** | `PampaiCorrections.kt:121`: con «Sì» o «Non lo so» su Gemini/Groq la ricevuta dice `unknown` salvo addebito positivo (`paid`). «Non detto» resta `free` = «regola di oggi» di G3. Prova `billedKeysNeverPromiseFreeCorrection` (6 combinazioni). `UsageViewModel` somma le cifre comunicate delle `CORRECT` (`reported()`); l'evento `CORRECT` non passa da `CostTable`, quindi non entra mai un listino (verificato in `PampaiCorrections.kt:147–160`). |
| O N-7, S N-6b–d (cifra in «Consumi», testi, ricerca) | **chiuso** | `UsageRoute.kt:181` («Totale complessivo · …»), `TranscribeTables.kt:266–274` (`totals()`: ricalcolato a mano, uguale a `spent`/`committed`/`unpriced`, e `summaryKeepsUnknownAndUncertain` lo prova), «Lettura del registro…» con testo, «stima» tolta dalla frase, parole di ricerca. Prove `usageLinksToLongJobs` (cifra e tocco), `loadingLedgerExplainsWait`, `searchFindsCapsAndLedger`. |
| O N-9, O N-10, S N-4, S N-8 (Room che non risponde in `saveAndVerify`, prove deboli, tablet) | **chiuso** | `AssistantSettingsViewModel.kt:132–140`: eccezione di Room inghiottita, `CancellationException` rilanciata; `verifySurvivesBillingStoreFailure` fa fallire davvero `current()`. `keysOfferBillingForGroqAndGemini` ora ha la chiave OpenRouter nel setup e cerca Gemini (il filtro `applies` è provato davvero); tablet per Modelli → Trascrizione e per la fatturazione, con larghezza di lettura verificata. |
| O N-1b/S N-9, O N-6/S N-1, S N-7/parte di O N-10 | **aperto, accettato e dichiarato** | Vecchia pausa `key_billing` senza bersaglio, sì del singolo lavoro già confermato, rilettura del registro intero: il report lo scrive («Note aperte o confermate»). D'accordo. |
| S N-10 (schema stretto con `anyOf` su Groq e modelli senza JSON strutturato) | **aperto, non verificabile da qui** | Il report lo dice («restano da verificare gli schemi reali»). Serve la chiave vera dell'orchestratore. |

---

## 2. Bloccanti

Nessuno.

## 3. Da correggere

### C-1 · La v17 aggiunge due colonne che nessuno scrive né legge più (`assist_transcribe_spend.folderLabel`, `assist_transcribe_caps.folderLabel`)
- **Dove:** `TranscribeTables.kt:251` (spesa), `:318` (tetti), query `clearLabels` alle righe `:280` e `:325`, `AssistRevocationCoordinator.kt:115–117`, `17.json`.
- **Cosa succede:** dopo `ff28bbb2` nessun codice di produzione scrive `folderLabel` nelle righe di spesa e nei tetti (resta solo in
  `assist_transcribe_jobs`, dove serve a `headers()`), e nessuno lo legge. Le uniche letture/scritture sono le due `UPDATE … SET folderLabel = NULL`
  e i dati finti dei test. Lo conferma il report: «le nuove spese e i nuovi tetti lasciano `folderLabel` a NULL». Le righe v16 non avevano la colonna,
  quindi **in nessun database reale** quelle due colonne conterranno mai un valore. Il report dice anche «nessuna modifica a schema» per scelta.
- **Scenario:** la v17 non è mai uscita (non è su `main`, nessun dispositivo l'ha vista: il report e lo STATO dicono che la .5b non è stata
  provata su un dispositivo). Se si unisce così, due colonne morte entrano nello schema pubblicato per sempre: toglierle poi richiede una v18 con
  `DeleteColumn`/ricostruzione della tabella, una nuova copia `v17-backup` e un'altra prova di migrazione, solo per rimuovere un campo che non ha mai avuto un valore.
  In più il codice di `retire()` e le due query tengono viva l'idea falsa che quei campi custodiscano un nome.
- **Correzione:** prima dell'unione, togliere `folderLabel` da `TranscribeSpendEntity` e `TranscribeCapEntity`, le due `clearLabels` e le righe in `retire()`,
  rigenerare `17.json` (la v17 resta additiva: `assist_transcribe_jobs.folderLabel/durationMillis`, `assist_transcribe_spend.jobCreatedAtMillis/jobDurationMillis`),
  adattare `clearNames` e `onlyDurationSurvivesRelease` e aggiornare l'hash nel report. È una modifica piccola e solo di aggiunte rimosse: `16.json` e la
  migrazione dei chi ha la v16 non cambiano. Se si decide di tenerle, almeno scriverlo nel report con il motivo (oggi il report non lo spiega).

### C-2 · Il report contraddice le correzioni del giro 1 (le sezioni «consegna iniziale» non sono state aggiornate)
- **Dove:** `F5b-report.md:55–62` (tabella della v17), `:96`, `:103–108`, `:140–165`.
- **Cosa succede:** la sezione «Correzioni giro 1» dice che il nome della cartella ora viene solo dal lavoro vivo e che il tetto non ha bisogno di un metodo dell'engine; ma le
  sezioni sopra restano come prima:
  - `:55–62` dice che la v17 aggiunge `folderLabel` a spesa e tetti «per conservare la cartella» e «per i tetti senza un saldo o lavoro ancora visibile» (è l'opposto di ciò che fa il codice);
  - `:96` cita la prova `folderAndDurationSurviveRelease`, che non esiste più (oggi `onlyDurationSurvivesRelease`, con asserzione contraria);
  - `:103–108` descrive `recheckBudget` come una funzione che «rimette in coda sotto il monitor dei lavori» le pause e chiede un metodo all'engine; ora accoda soltanto il worker, e `:194–198` dice che non serve alcun metodo;
  - `:140–165` («Verifica finale fresca», 2.520 prove, `origin/main@7b2cfdf`) è superata dalle 2.546 di `:249–271`; lo stato (`STATO.md`) cita ancora 2.520.
- **Scenario:** l'orchestratore o chi apre il report fra un mese legge che i nomi delle cartelle sopravvivono al rilascio nei tetti e nelle spese, quando la scelta di
  prodotto era l'opposta (e proprio su questo punto c'erano stati C-1 Opus e C-2 Sonnet). Il brief comune chiede un report accurato.
- **Correzione:** riscrivere quelle righe o segnarle come superate (una riga di rinvio alla sezione del giro 1 basta), e dire in un posto solo quale numero di prove vale.

---

## 4. Note

**N-1 · La notifica di un pezzo incerto a pagamento non dice più «potresti pagare due volte».** `PampaiTranscribeEvents.kt:249` sostituisce il testo dell'engine
(«Un pezzo potrebbe essere già stato addebitato. Se riprovi potresti pagare due volte.») con un testo uguale per pagato e gratuito («Un pezzo è rimasto senza risposta. Scegli se saltarlo o
riprovare.»), perché la notifica non conosce il servizio. Non è un rischio di soldi (il foglio che si apre dice la verità prima di «Riprova») ma per il caso a pagamento
la notifica perde l'informazione. Se `notifyChoice` potesse portare «gratuito sì/no» (il dato c'è in `lastUncertain`), si manterrebbe l'avviso dell'engine per il pagato.

**N-2 · La memoria dello schema rifiutato è solo del processo.** `PampaiCorrections.kt:65,98`. Dopo un riavvio del processo (frequente su Android) la prima correzione per
un modello che rifiuta `response_format` fallisce di nuovo e poi si impara di nuovo. Un 400 che nomina `response_format` per una causa passeggera (per esempio un instradamento
di OpenRouter) toglie lo schema fino al riavvio: la qualità peggiora ma la validazione di R38 resta, quindi nessun danno. Va bene, ma il report lo dica (oggi parla solo di «durata del processo»
dentro le «Scelte e limiti», senza il caso di instradamento).

**N-3 · Dopo un tetto alzato il lavoro riprende senza notifica in primo piano per il primo giro.** `TranscribeWorker.kt:80–96`: con sole pause `budget` `runnable` è nullo, quindi
`setForeground` non viene chiamato, ma `runWorker()` parte e può inviare pezzi per fino a 180 s. Stesso comportamento delle pause `busy`/`not_ready`/`no_space`, già scelto nella .5a. Il giro dopo,
col lavoro in `transcribing` (motivo nullo), ha il primo piano. Sicuro per i soldi (le prenotazioni sono atomiche); solo un'osservazione sulla P-36 § 4.

**N-4 · La pagina del registro si svuota a ogni uscita dalla composizione.** `TranscriptionLedger.kt:53`: `WhileSubscribed(replayExpirationMillis = 0)` con `stopTimeout` 0 rimette lo stato a `null`
a ogni rotazione o piegatura (il Tab S9 e il telefono sono un caso reale), e per un istante si rivede «Lettura del registro…» e si rilegge tutto. È coerente con «niente copie in memoria» ma
è meno gradevole: `stopTimeoutMillis = 5_000` con la scadenza della replay a 0 terrebbe la pagina stabile durante una rotazione e la libererebbe subito dopo. Il dialogo del tetto
(`remember`, non `rememberSaveable`) si perde comunque alla rotazione (già così nel giro 1).

**N-5 · `read()` decodifica il corpo di ogni lavoro in pausa con una scelta, a ogni invalidazione.** `TranscriptionSettings.kt:84–99`. Costo piccolo (solo pause con scelta, corpi senza testo dei pezzi) e il
testo del lavoro non esce dalla funzione (solo l'indirizzo opaco e un booleano); lo segnalo perché la tabella `assist_transcribe_jobs` cambia a ogni pezzo e il flusso `accounts()` si riesegue con la pagina aperta.
`approvalChanges()` non si riattiva se cambia solo la revisione nelle preferenze (non è una tabella): una riga col sì scaduto resta visibile finché non scrive il DB; `retire()` però la cancella comunque.

**N-6 · Prove.** Tutte quelle nuove falliscono senza la correzione (le ho riviste una per una). Due piccole lacune: (a) nessuna prova mette insieme «tetto abbassato sul lavoro in corso» con un pezzo già
prenotato (la prenotazione atomica copre il caso, ma resta una prova di sola lettura); (b) `expiredConsentHidesApproval` non distingue «filtrato per revisione» da «lista vuota perché `parts()` è nullo»,
anche se un'altra prova (`revokeOneAsksAgainOnlyForThatModel`) mostra che con parti valide la riga compare. Nessuna è bloccante.

**N-7 · Il ramo è già su `origin`** (`origin/f12/5b-trascrizione-impostazioni` = `1a1a0163`) mentre il brief comune dice «niente push». Presumo l'abbia fatto l'orchestratore per la revisione; lo segnalo e basta.

---

## 5. Esito per punto del brief

1. **Soldi.** G3/H5: invariati rispetto al giro 1 e verificati ancora (`TranscriptionBilling`, filtro `selectable`, `billingMovesWaitingToFreeService`, `newKeyRejectsOldAnswerAndAsksAgain`); la nuova chiusura del pezzo gratuito non allenta nessuna difesa: `isFree()` richiede «No» sulla chiave, `reserve()` blocca il pagato dietro un incerto
   (`PampaiTranscribeJobs.kt:268–272`) e il tetto con un importo ignoto (`:284–285`). G2 invariato (riga, avviso, `revoke`). I tetti fermano davvero (`lowerFolderCapStopsBeforeSending`, `appCapWakesWorkerWithoutClearingPause`). Correzione: «Solo gratuiti» come per le domande (`FreeOnly.blocks`), consumi `CORRECT` solo con importi dichiarati, ricevuta `unknown` per le chiavi fatturate. Con «Solo gratuiti» e una chiave Gemini «Sì» la correzione può comunque andare a Gemini (regola di oggi della chat, G3 parla solo di lavori lunghi e immagini): coerente con il brief, la ricevuta lo dice.
2. **Room v17.** `16.json` identico a quello di `origin/main` (blob SHA-256 `3f534318…`; sul disco di Windows l'hash dei byte cambia per le terminazioni di riga, il blob no); `17.json`: 39 tabelle in entrambe, nessuna colonna cambiata, solo sei nullable con `defaultValue 'NULL'` in tre tabelle (`jobs` +2, `spend` +3, `caps` +1), `AutoMigration(from = 16, to = 17)`, hash `60f97c9d…`, `17.json` non cambia fra `540f8b21` e `1a1a0163`. Chi ha la v16 migra additivamente; la copia `v16-backup` e la prova non sono cambiate. Vedi C-1 per le due colonne morte.
3. **P-40.** Invariato nell'essenziale; cambiano la ricevuta (`unknown`) e la memoria dello schema rifiutato (N-2). Un solo invio, nessuna storia, `budget_status` solo dal tracker.
4. **Pagine.** Solo componenti Fluid; nella `TranscriptionLedger.kt` nessun `Color(`, `MaterialTheme`, `clickable`, ripple (l'unico `dp` è `itemSpacing = 12.dp`, già presente). La nuova riga «Apri la conferma» usa `FluidListRow(onClick)`. Testi chiari in italiano; la frase del pezzo gratuito non allarma. Tablet: larghezza di lettura provata per tetti, modelli e fatturazione.
5. **Privacy.** Nel registro: nome dato dall'app solo finché il lavoro esiste, poi «Cartella N»; l'indirizzo della conferma è opaco (`ChoiceAddress.toString()` vuoto); le notifiche portano solo il nome dell'app; la riga `CORRECT` non ha testi. Il giro 1 su «Dimentica/No» è chiuso.
6. **Prove.** Coprono quello che dicono; vedi N-6.
7. **Il resto.** Concorrenza: `recheckBudget` sotto `synchronized(jobs)` (stesso monitor dell'engine), nessun nuovo scambio di blocchi; `retire()` esegue la pulizia in `finally` anche se `sweep()` fallisce (l'ordine delle due cose è cambiato rispetto a prima, ma la revisione del consenso già rende inutilizzabile il sì). Errori ingoiati: solo quello di `saveAndVerify`, voluto e commentato. Codice morto: C-1. Regole del brief comune rispettate (engine intatto, nessun permesso nuovo, chiavi finte non verosimili, commit in italiano con co-autore).
8. **I due «limiti R38».**
   - *Risveglio dopo il cambio dei tetti*: vero per l'immediatezza (R38 ha `raiseJobCap` per il tetto del singolo lavoro e `billingChanged`, non un metodo per i tetti di app e cartella), ma `nextAttempt` rivaluta già le pause `budget` a ogni giro (`:1218–1243`), quindi il ripiego non era indispensabile per la correttezza, solo per la prontezza. Dopo il giro 1 il ripiego è **sicuro**: non scrive righe, accoda un solo worker, e la prenotazione atomica ricontrolla tutti i tetti. Il report (`:103–108`) descrive ancora la versione vecchia e chiede un metodo dell'engine che ora non serve più (C-2).
   - *`key_billing` senza servizio nella pausa*: vero (`AiAssistTranscribeHost.kt:297–298`); il ripiego sul bersaglio salvato è sicuro (l'engine rilegge la chiave prima di spendere); un lavoro senza bersaglio resta fermo finché non si risponde o scade.

---

## 6. Cosa non ho potuto verificare

- **Nessuna esecuzione**: build, lint, dex e i totali di prove (2.546 e il giro `finale5` PASS) sono quelli del report, non riprodotti. Non ho controllato il grafo Hilt né la compilazione.
- **Nessun dispositivo, nessuna chiave, nessun servizio vero**: il foglio che si apre dalla riga «Apri la conferma» su un'attività reale (i test usano Robolectric), TalkBack reale, il flusso con Notes, la coppia di APK firmati, il comportamento di Groq, OpenRouter e Mistral con `response_format` e i costi veri delle correzioni.
- **Il primo piano del worker dopo un tetto alzato** (N-3) e il risveglio con l'app in Doze: solo letto, non provato.
- Non ho riletto per intero la .5a e il motore di R38: ho verificato i punti su cui poggiano le correzioni (`nextAttempt`, `wake`, `billingChanged`, `raiseJobCap`, testo delle pause, `OpenAiCompatProvider.complete`).
- La parte `DatabaseSafety`/`CopyCountsTest` arrivata con l'unione di `main` è codice di un altro ramo già rivisto: non l'ho riesaminata.
