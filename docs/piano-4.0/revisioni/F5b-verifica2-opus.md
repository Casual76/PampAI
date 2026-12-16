# F12.pampai.5b + .27c · Verifica 2 (Opus) — verbale

Revisore indipendente, sola lettura. Ramo `f12/5b-trascrizione-impostazioni`, commit **`1a1a0163`** (spinto: coincide con
`origin/f12/5b-trascrizione-impostazioni`). Correzioni lette in `git diff 540f8b21..1a1a0163`, cioè `ff28bbb2`, `76f947c9`,
`a54cdadb`, `7f9746ee` più le due unioni di `main` (`9275d83c`, `e400b74e`). Engine `2f13ea06` (R38), non toccato.
Nessuna build, nessuna prova eseguita, nessun dispositivo.

## Verdetto: **SI UNISCE**

Tutti i «da correggere» del giro 1 (Opus C-1, C-2; Sonnet C-1, C-2, C-3) sono chiusi nel codice e hanno una prova che li
riproduce. Lo schema non cambia rispetto al giro 1 (v17 additiva, `16.json` uguale a `main`), `git diff --check
origin/main..HEAD` è vuoto. Ho trovato una cosa nuova da correggere (C-1, la riga del «Non chiedere più» che può sparire
per un'apertura) e alcune note; nessuna tocca i soldi.

## 1. Rilievi del giro 1: chiusi davvero?

| Sigla | Stato | Dove l'ho visto |
|---|---|---|
| O C-1 / S C-2 · nomi delle cartelle dopo «Dimentica» | **chiuso** | `spendRow` non scrive più `folderLabel` (`PampaiTranscribeJobs.kt:346-363`), `setCap` neppure (`TranscriptionSettings.kt:187-200`). Il nome viene solo dalle intestazioni dei lavori non rilasciati (`TranscribeTables.kt:186-188`, `released = 0`; `TranscriptionSettings.kt:127`), e al rilascio R38 toglie `request`, quindi `entity()` scrive NULL (`PampaiTranscribeJobs.kt:389`). `retire()` (usata dal no e da «Dimentica») azzera le tre tabelle in una transazione anche se `sweep` fallisce (`AssistRevocationCoordinator.kt:105-122`). Prove `onlyDurationSurvivesRelease`, `forgetClearsAllFolderLabels`, `revokeClearsAllFolderLabels` (l'altra app conserva il suo nome: il filtro per pacchetto è provato). |
| O C-2 / S N-6a · la conferma non si apre dal registro | **chiuso** | `TranscriptionSettings.read` costruisce l'indirizzo della decisione per prezzo e fatturazione sempre, per le altre scelte solo con `answerIn = pampai` o avviso già emesso (`:83-96`); la riga diventa «Apri la conferma» e apre `TranscribeChoiceActivity` (`TranscriptionLedger.kt:169-197`). `charge_unresolved` rimanda al lavoro da risolvere con data e app. Prove `ledgerReopensDismissedDecision` (notifica scartata, riavvio, sheet ritrovato e risposto), `ledgerRespectsWhereToAnswer`, `tapOpensExactConfirmation`. L'attività è della stessa app, quindi il permesso di firma non blocca (`AndroidManifest.xml:197-204`). |
| O N-1a / S C-3 · risveglio dopo il tetto e doppio avviso | **chiuso** | `recheckBudget` non riscrive più la riga, accoda solo un giro (`TranscribeWiring.kt:79-89`); `TranscribeWorker` ora esegue `runWorker` anche con sole pause `budget` (`TranscribeWorker.kt:96,151`). In R38 `nextAttempt` rivaluta le pause `budget` e le rimette con lo stesso motivo (`AiAssistTranscribeHost.kt:1206-1243`): `save` vede «non cambiato» e non riavvisa (`:510-514`). Prove `higherAppCapDoesNotRepeatFolderAlert` (filtro per cartella, nessun secondo avviso), `appCapWakesWorkerWithoutClearingPause` (abbassa e rialza il tetto dell'app, passa dal filtro vero del worker). |
| O N-1b / S N-9 · pausa `key_billing` senza servizio | **aperto, per scelta** | Invariato e sicuro (l'engine rilegge la chiave prima di spendere). P-101 è già nella R39-U (`STATO.md:61`). |
| S C-1 · pezzo incerto di un servizio gratuito che blocca i tetti | **chiuso** | `uncertain()` scrive `chargedMicros = 0` solo se `service.isFree()` (`PampaiTranscribeJobs.kt:314-317`), usato nel saldo, nella chiusura senza saldo e nella rimozione. `isFree()` vuole `cost == free` e, per Gemini e Groq, la risposta «No» (`PampaiLongTranscriber.kt:311-314`): «Non lo so» resta a pagamento (H5). Prove `free503LeavesRoomForPaidJob` (dopo il 503 gratuito un lavoro a prezzo noto parte e il tetto poi ferma il successivo), `freeInterruptedRemovalCostsZero`, `freeFailureDoesNotWarnOfDoubleCharge`. |
| O N-2 / S N-10 · 400 su `response_format` mai imparato | **chiuso nel perimetro** | `withoutSchema` per servizio e modello, solo quando il client dichiara `response_format` nell'adattamento del secondo invio, che resta bloccato (`PampaiCorrections.kt:64-65,87-102`). Prova `jsonOnGeminiAndRouterNoPhysicalRetry` (400 → errore con un solo corpo; la correzione dopo parte senza schema; un altro modello lo riceve). Limite dichiarato: Gemini e i rifiuti diversi restano `failed`; la memoria dura il processo. |
| O N-3, O N-5 · totale delle correzioni e quota | **chiuso** | Riga del consenso «conta nel tetto giornaliero delle richieste» (`AssistAppsRoute.kt:225`), foglio dell'azzeramento e piè di pagina di «Consumi» (`UsageRoute.kt:383-399`). Prove `trackerResetClearsOnlyCorrectionTotal`, `resetExplainsCorrectionTotal`. |
| O N-4 / S N-5 · ricevuta «free» con chiave fatturata | **chiuso** | `unknown` per Gemini e Groq con `Billing` o `BillingAssumed` senza addebito positivo (`PampaiCorrections.kt:119-125`). Prova `billedKeysNeverPromiseFreeCorrection` (tre stati × due servizi). |
| O N-6 / S N-1 · il sì già dato al lavoro in corso | **aperto, per scelta** | Documentato nel report; coerente col brief. |
| O N-7 / S N-6b–d · cifra in «Consumi», testi, ricerca | **chiuso** | `totalSpend()` con una query aggregata che rispetta le regole di `total()` (`TranscribeTables.kt:263-272`; ho confrontato i cinque campi con `spent`, `committed`, `unpriced`). Righe vuote con testo, frase sulla stima riscritta, ricerca «tetto» e «trascrizione lunga». Prove `summaryKeepsUnknownAndUncertain`, `usageLinksToLongJobs` (ora tocca la riga), `loadingLedgerExplainsWait`, `searchFindsCapsAndLedger`. |
| O N-8 / S N-3 · «Cartella N» instabile | **chiuso, con un resto** | Ordine di prima comparsa (`TranscriptionSettings.kt:119-123`), prova `numbersFollowFirstAppearance`. Resto in N-4. |
| S N-2 · sì con revisione scaduta visibile | **chiuso, ma con un effetto nuovo** | Filtro per revisione (`TranscriptionSettings.kt:168,174`), prova `expiredConsentHidesApproval`. Il modo in cui legge la revisione introduce C-1. |
| O N-9 / S N-8 · prove deboli | **chiuso in gran parte** | Chiave Gemini e OpenRouter nella prova delle chiavi con attesa della verifica, tablet per «Trascrizione» e «Chiavi» con controllo della larghezza di lettura, tetto dell'app abbassato e rialzato, filtro per cartella. Manca ancora una prova esplicita di una chiave Groq «No» che continua con «Solo gratuiti» (la `free503…` ci passa vicino). |
| O N-10 / S N-4 · verifica della chiave che dipende da Room | **chiuso** | `try/catch` che rilancia l'annullamento (`AssistantSettingsViewModel.kt:132-140`), prova `verifySurvivesBillingStoreFailure`. |
| O N-10 / S N-7 · rilettura completa del registro | **aperto, accettato** | Ancora `all()` a ogni invalidazione; ora anche la decodifica dei corpi dei lavori in pausa (N-3). |

## 2. Room v17

Nessun file di schema, `PampaiDatabase.kt` o migrazione cambiato da `540f8b21`: valgono i controlli del giro 1 (39 tabelle,
sei colonne nullable `DEFAULT NULL`, `AutoMigration(16, 17)`, `16.json` identico a `main`). L'unione con `main` porta
`3c8c21fc` (conteggi della copia); il report dichiara `CopyCountsTest` 4/4 e `Migration16To17Test` 2/2 sul risultato.
`origin/main` è ancora a v16; `.20b` e `.7a` sono a v15, `.6d` a v16 (vedi N-6). Due delle sei colonne adesso non si
scrivono più (N-1).

## Bloccanti

Nessuno.

## Da correggere

**C-1 · Il «Non chiedere più» può sparire da «App che usano PampAI» per tutta una visita.**
`TranscriptionSettings.approvals()` (`TranscriptionSettings.kt:166-168`) ora fa
`parts()?.consentRevision ?: return emptyList()`. `hosting.transcriptionParts` è `null` finché i dati non sono pronti
(grafo provvisorio, `PampaiAssistHosting.kt:145-163`) e per tutto il processo se la costruzione della trascrizione fallisce
(`:157-160`). `approvalChanges()` rilegge solo quando cambiano `assist_model_approvals` o `assist_transcribe_spend`
(`:162-164`), e `AssistAppsViewModel.kt:120` lo combina così com'è: la lista vuota resta.
*Scenario:* dopo l'aggiornamento a v17, mentre `DataStartup` fa la copia `v16-backup` e la migrazione, Alessio apre
Impostazioni → «App che usano PampAI» → Pampa Notes. La riga «Prezzo sconosciuto senza chiedere · … · Senza un tetto la
spesa non ha limite» non c'è; finiti i dati la trascrizione riparte e il sì vale, ma la pagina resta senza riga finché non
si scrive una spesa o la si riapre. Nessun soldo speso per questo, ma G2 chiede che il sì «si veda» sempre.
*Correzione:* leggere la revisione senza passare dalle parti (è un `SharedPreferences`, `TranscribeWiring.kt:130`: basta
esporla in un oggetto iniettabile) oppure, con parti nulle, mostrare le righe senza filtro (al prossimo `reconcile` quelle
scadute spariscono comunque). Una prova con `parts = { null }` che vede ancora la riga.

## Note

**N-1 · Due colonne della v17 nascono già morte.** `assist_transcribe_spend.folderLabel` e
`assist_transcribe_caps.folderLabel` (`TranscribeTables.kt:251,318`) non si scrivono più: le tocca solo `clearLabels`.
Nessuno ha la v17 (non è su `main`) e nessuna app chiama ancora `assist_transcribe` (`STATO.md:87`), quindi toglierle
adesso costa rigenerare `17.json` e ripassare `Migration16To17Test`; dopo l'unione resteranno per sempre. Decisione
dell'orchestratore; se restano, il report deve dirlo nella tabella dello schema (oggi `F5b-report.md:58-62` dice ancora
che servono «per conservare la cartella»).

**N-2 · Il report contraddice se stesso in due punti.** `F5b-report.md:103-108` dice ancora che `recheckBudget` «rimette in
coda» le pause e chiede un metodo all'engine, mentre `:194-198` (giusto) dice che non serve. `:96` cita
`folderAndDurationSurviveRelease`, rinominata `onlyDurationSurvivesRelease`. Allineare prima dell'unione.

**N-3 · Il registro si rilegge per intero a ogni rotazione.** `SharingStarted.WhileSubscribed(replayExpirationMillis = 0)`
(`TranscriptionLedger.kt:53`) con `stopTimeoutMillis = 0`: al cambio di configurazione il flusso si ferma, torna a `null`
(«Lettura del registro…» per un attimo) e `read()` rilegge tutte le spese e decodifica il corpo di ogni lavoro in pausa
(`TranscriptionSettings.kt:83-96`). Voluto per non tenere il registro in memoria, va bene; su tablet si vede un lampo.
`stopTimeoutMillis = 5_000` con `replayExpirationMillis = 0` terrebbe entrambe le cose.

**N-4 · «Cartella N»: resti minori.** Una cartella che esiste solo come tetto prende la data da `updatedAtMillis`
(`TranscriptionSettings.kt:122`), quindi cambiare quel tetto può spostarne il numero. E, per scelta, una cartella col nome
dato dall'app diventa «Cartella N» al rilascio del lavoro: l'editor del tetto cambia titolo da un giorno all'altro.
Accettabile; da dire nel report a chi userà Notes.

**N-5 · La notifica di un pezzo incerto a pagamento non parla più del possibile addebito.**
`PampaiTranscribeEvents.kt:249` usa la stessa frase neutra per il gratuito e per il pagamento; prima la frase dell'engine
diceva «potrebbe essere stato addebitato». Il foglio lo spiega ancora (`TranscribeChoices.kt:89-95`), quindi non è un
errore; volendo, due frasi come nel foglio.

**N-6 · Ordine delle unioni.** `.6d` è partita da `main` a v16: se le serve uno schema dopo l'unione della .5b, sarà v18 e
dovrà ripartire da `17.json`. Solo un promemoria per l'orchestratore.

**N-7 · Prove.** Le nuove reggono (ho letto `free503LeavesRoomForPaidJob`, `appCapWakesWorkerWithoutClearingPause`,
`higherAppCapDoesNotRepeatFolderAlert`, `ledgerReopensDismissedDecision`, `jsonOnGeminiAndRouterNoPhysicalRetry`,
`billedKeysNeverPromiseFreeCorrection`, `clearNames`). `expiredConsentHidesApproval` da sola passerebbe anche con
`approvals()` sempre vuota, ma `revokeOneAsksAgainOnlyForThatModel` e `ledgerIncludesRetiredUnknownAndMonthly` coprono il
caso positivo. Nessuna prova copre C-1. La correzione di `SessionDictationRuntimeTest` (`7f9746ee`) tocca solo la prova
e usa l'attesa già presente: corretta.

## 8. I due limiti R38

- **Risveglio dopo la modifica dei tetti.** Vero che R38 non ha un metodo per i tetti di app e cartella, ma non serve più:
  `nextAttempt` rivaluta le pause `budget` a ogni giro, e ora il worker fa quel giro anche con sole pause `budget` e lo
  chiede subito quando un tetto sale o sparisce. PampAI non scrive la riga del lavoro, quindi niente stato falso e niente
  avviso doppio; la prenotazione ricontrolla tutti i tetti in transazione (`PampaiTranscribeJobs.kt:268-289`). Il ripiego è
  sicuro. Costo: con una pausa `budget` aperta il giro periodico (15 min) chiama `runWorker`, che finisce subito; accettabile.
- **Servizio nella pausa `key_billing`.** Vero (`AiAssistTranscribeHost.kt:298`); ripiego sul bersaglio salvato, sicuro.
  P-101 della R39-U lo toglierà.

## Cosa non ho potuto verificare

- Nessuna build né prova eseguita: i 2.546 test verdi, lint, assemble e DEX sono quelli del report. Non ho verificato il
  grafo Hilt di `UsageViewModel` con `TranscriptionSettings`.
- Niente telefono o tablet: apertura reale di `TranscribeChoiceActivity` dal registro (la prova Robolectric controlla solo
  l'intento), TalkBack vero, resa delle pagine, coppia di APK firmati, flusso con Notes.
- Servizi veri: lo schema stretto con Groq, Mistral e OpenRouter, e la forma reale dell'adattamento dopo un 400.
- La .5a l'ho riletta solo nei punti toccati (prenotazione, saldo, worker, revoca).
