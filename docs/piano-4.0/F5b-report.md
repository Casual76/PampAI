# F12.pampai.5b e .27c · Trascrizione e correzione per Notes

Ramo `f12/5b-trascrizione-impostazioni`, brief `0a6f17d7` da `main@8539fcd2`.
Worktree `/home/builder/pampai-f12-5b`. Engine R38 `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`.

Le sezioni funzionali descrivono il codice del giro 2. I lotti precedenti documentano la
storia delle prove. Per i conteggi della consegna vale «Verifica finale del giro 2» in fondo.

## Scelte di prodotto

- Confermo la proposta del brief. I lavori lunghi restano fuori dal tetto giornaliero AI-06 e da
  `usage_events`. Ogni pezzo ha già una prenotazione e un saldo. Contarlo anche come domanda
  farebbe dipendere la disponibilità della chat dal numero di tagli dell'audio.
- I tetti di trascrizione sono cumulativi in USD, come in .5a. La spesa per modello in «App che usano
  PampAI» riguarda invece il mese civile corrente nel fuso del dispositivo. Il totale del registro
  comprende anche gli addebiti incerti. I soldi prenotati sono indicati a parte.
- La correzione usa la quota delle domande. È Notes a scegliere quando chiederla, di serie spenta,
  e ad applicare le sostituzioni a una copia. Il consenso di PampAI autorizza l'invio, senza avviarlo.

## Commit

| Commit | Contenuto |
|---|---|
| `ea5726d` | .27c, consenso, servizio P-40, ricevuta e consumi |
| `00256d6` | Schema Room 17, esportazione, conservazione dei dati e copia preventiva |
| `0c477bb` | Registro, tetti, revoca per modello e risposta sulle chiavi |
| `8d7d54c` | Scelta di servizi e modelli e foglio della fatturazione |
| `3f1216e` | Consumi, pagina del registro, consensi delle app e relative prove Compose |
| `4fc132f` | Esclusi dai consumi i rifiuti prima dell’invio e dal totale monetario il valore a listino dei gratuiti |

## Impostazioni

- **Modelli → Trascrizione**. Le frecce e il trascinamento del controllo Fluid ordinano i servizi
  verificati. Ogni servizio ha la sua riga per il modello e i tempi offerti. Chi non ha una chiave
  verificata trova il rimando a «Chiavi e privacy». I modelli disponibili passano da
  `TranscriptionModels.selectable`, anche per OpenRouter. La scelta resta in `sttOrder` e
  `sttModels`. Restano disponibili le scorciatoie di «Modelli predefiniti» e «Ordine dei servizi».
- **Chiavi e privacy**. «Fatturazione delle chiavi» mostra solo le chiavi presenti di Gemini e Groq.
  Il foglio distingue «Sì», «No» e «Non lo so (conta a pagamento)». Prima della risposta la riga dice
  «Non detto». Verifica della revisione sotto lo stesso lucchetto della .5a, aggiornamento del deposito
  dell’engine e di `ai_key_states`, risveglio delle pause della chiave.
- **Consumi → Trascrizione lunga**. Tetti modificabili per app e cartella, data, durata e costo dei
  lavori. Importi in USD con virgola o punto, fino a sei decimali. Zero toglie il tetto. Il registro
  distingue la parte nota, le stime, le prenotazioni e le somme incerte. La pausa per addebito incerto
  permette di aprire la conferma in PampAI o indica dove rispondere in Notes. La notifica e il
  foglio avvisano del rischio di pagare due volte, salvo gratuità accertata. Azzerare il tracker
  delle richieste conserva le spese dell’audio e azzera il totale delle correzioni.
- **App che usano PampAI → Pampa Notes**. Permesso per le correzioni, nome del servizio e del modello
  autorizzato per il prezzo sconosciuto, avviso di spesa illimitata e spesa del mese. Spegnere
  l’interruttore toglie solo quel sì. La scelta «Non chiedere più» si dà nel foglio di conferma della spesa.
  Se la pagina è già aperta durante la migrazione, i sì validi compaiono appena i dati sono pronti.

## Room e durata dei dati

Il primo test dopo il rilascio ha riprodotto il limite di v16. In R38
`AiAssistTranscribeSettlement.kt:43–48`, `withoutContent()` elimina la richiesta, compreso
`budget.label`. Le righe di spesa v16 conservano la chiave tecnica della cartella e la durata
del singolo tentativo. Sommando le durate si rischia di contare più volte uno stesso pezzo.

La **v17**, `identityHash` `775e29359675037ddfb821a7cba9a3af`, conserva le 39 tabelle
della v16. Room genera quattro sole aggiunte facoltative con `DEFAULT NULL` tramite
`AutoMigration(16, 17)`.

| Tabella | Aggiunte |
|---|---|
| `assist_transcribe_jobs` | `folderLabel`, `durationMillis` per mostrare nome e durata anche prima del primo invio |
| `assist_transcribe_spend` | `jobCreatedAtMillis`, `jobDurationMillis` per distinguere lavori con lo stesso identificativo e mostrare la durata originale dopo il rilascio |

Il nome si legge solo dai lavori ancora disponibili. Il rilascio, la revoca e «Dimentica» lo
rimuovono. Spese e tetti conservano solo la chiave tecnica della cartella. Senza un nome, anche
per i dati v16, compare «Cartella N». La numerazione segue la prima comparsa. Se rimane solo
un tetto, modificarlo può cambiare il numero perché si usa la data dell’ultimo aggiornamento.
Per i vecchi tentativi senza durata complessiva si somma una sola durata per indice
di pezzo. In assenza della data di creazione originale si usa il primo tentativo. Gli importi
rimangono quelli del registro. Lo schema 16 di partenza ha SHA-256
`3f534318d8f57401fab438b1fb43b3bf093535a45c2c57a376716b65e525008d`.

## Correzione facoltativa

`PampaiCorrections` usa i servizi delle domande delle app con le stesse guardie per i gratuiti e
senza riserve di OpenRouter. Il primo modello di chat disponibile riceve i due messaggi di R38
e, dove supportato, lo schema JSON. Nessuno strumento. Un solo invio anche se il client tentasse
di togliere un parametro dopo un 400. Se il client identifica un rifiuto di `response_format`,
le richieste successive a quel servizio e modello omettono lo schema fino al riavvio del processo.
Vale anche quando il rifiuto dipende da un instradamento temporaneo. Dopo il riavvio il primo
invio può fallire di nuovo. La validazione delle sostituzioni resta nel ponte.
`CORRECT` in `usage_events` conserva solo dati di consumo e il pacchetto del chiamante.
`budget_status(kind = "correct")` legge soltanto le correzioni dell’app rimaste nel tracker
(90 giorni, azzerabile). Il protocollo della correzione non passa una cartella. Per una chiave
di cartella il totale è quindi zero. Non c’è un tetto monetario per le correzioni.
Il totale somma esclusivamente gli importi dichiarati dal servizio. Quando manca un importo
il protocollo di `budget_status` non ha un campo per segnalarlo. Il client può quindi leggere un
totale parziale. Per il singolo invio di OpenRouter a prezzo ignoto la ricevuta indica `unknown`.

## Prove di comportamento

I 27 metodi della prima consegna avevano nomi lunghi al massimo 38 caratteri. Ho eseguito le prove prima
di introdurre i rispettivi comportamenti. Per le API ancora assenti ho usato dichiarazioni minime
con risultato vuoto e per la correzione un ospite senza la capacità. Le asserzioni aggiunte
successivamente alle stesse prove, come il tocco su «Salva», non hanno un rosso separato.

| Prove | Cosa verificano |
|---|---|
| `TranscriptionSettingsTest.billingMovesWaitingToFreeService`, `newKeyRejectsOldAnswerAndAsksAgain` | Il lavoro sospeso riprende su un gratuito. Sia «Sì» sia «Non lo so» escludono la chiave. Senza il filtro il prezzo va confermato. La chiave nuova invalida il foglio precedente e riparte da «Non detto». |
| `revokeOneAsksAgainOnlyForThatModel`, `ledgerIncludesRetiredUnknownAndMonthly` | Si richiede la conferma successiva, rimangono gli altri sì e si distingue la spesa del mese da quella totale. |
| `lowerFolderCapStopsBeforeSending`, `uncertainCountedOnceAndBlockedVisible`, `uncertainWithoutAmountIsNotZero` | Abbassare il tetto ferma prima della rete, toglierlo fa rivalutare il lavoro. Visibili sia la richiesta di scelta sia il lavoro bloccato. Lo stesso addebito incerto conta una volta. |
| `onlyDurationSurvivesRelease`, `Migration16To17Test` | Dopo il rilascio resta la durata e sparisce il nome della cartella. Verificati schema esportato, conservazione delle righe, apertura con `DatabaseModule` e copia `pampai.db.v16-backup`. |
| `OpenRouterSttSettingsTest`, `TranscriptionPagesTest` | Navigazione, riordino per TalkBack, selezione col filtro, fatturazione, visibilità della spesa, tetti con sei decimali e salvataggio su telefono e tablet, descrizione e stato dell’interruttore per modello. |
| `AssistGateActivityTest.notesCorrectAndTranscribeTogether` | Un foglio per entrambi i bisogni, compresi titolo, appunti e Vocabolario, e salvataggio di entrambe le risposte. |
| `NotesCorrectionTest` | Provider del ponte con callback Binder locale. Limite di due richieste in corso, 24.001 caratteri respinti prima della rete, istruzioni confinate nei dati, frase rimossa, risposta a domanda, ambiguità, distanza dagli appunti e Vocabolario, JSON con recinto e rotto, ricevuta, revoca, contabilità e assenza di storia. Client Gemini e OpenRouter reali su HTTP locale con risposte simulate, compreso un 400. |

## Limiti dell’engine e decisioni da seguire

- Quando si alza o si toglie un tetto, `TranscribeParts.recheckBudget` accoda un giro del
  worker se trova una pausa interessata. La pausa resta intatta. R38 rivaluta i limiti in
  `AiAssistTranscribeHost.kt:1194–1269` e la prenotazione li ricontrolla in transazione.
  Non serve un nuovo metodo dell’engine.
- Resta il limite della .5a in `AiAssistTranscribeHost.kt:297–298,519`. La pausa
  `key_billing` non espone direttamente il servizio. La pagina usa il riferimento della .5a.
  Nessuna modifica dell’engine. Per `correct` non ho riscontrato altri difetti.
- Se un addebito pregresso non ha né importo né stima non si può dimostrare il residuo.
  Si fermano i nuovi pezzi a pagamento soggetti a quel tetto. La persona può usare un gratuito
  o rimuovere consapevolmente il tetto. Non ho introdotto un saldo manuale senza prove del costo.
- Le prove Compose controllano i nodi di accessibilità, senza lettore vocale reale. Nessun dispositivo,
  emulatore, servizio esterno o chiave reale utilizzato. Restano da verificare la coppia di APK
  firmati e il flusso con Notes su dispositivo. Il comando di attivazione, spento di serie, è di Notes.
  Nano, modifica foto e immagini della tastiera rimangono nelle rispettive sottofasi.
- Nessun nuovo permesso. Manifesti, dipendenze, `strictToolExecution` e `PromptTokenBudgetTest`
  invariati. Fuori dalle pagine e dagli adattatori sono stati aggiornati il DAO finto di
  `VisionUsageTest` per la query nuova e le prove precedenti sulla versione del database.

## Verifiche sulla VM

Tutti i lotti attraverso `gradle-slots` dalla cartella del ramo con
`-Ppampai.buildRoot=/home/builder/pampai-build/f5b --no-daemon --no-watch-fs --max-workers=2`.
Spazio iniziale disponibile su `/` pari a 230 GiB. Servizi finti e dati inventati.

| Lotto con prefisso `pampai-5b-` | Esito |
|---|---|
| `rosso` | Core 13 fallimenti su 13, feature 8 su 12, app 1 su 24. API nuove con comportamento vuoto. P-40 assente, nessuna scelta di fatturazione, nessun registro, tetto e revoca inoperanti, colonna mancante al rilascio, pagine assenti. Il primo controllo del consenso cadeva già sulla lingua del foglio. |
| `p40-e-migrazione` | Nella prova del consenso, impostata la lingua italiana, manca «Vocabolario» nel foglio. Compilazione dei test core ferma sul DAO finto di `VisionUsageTest`. Aggiunta al finto la query di costo delle correzioni. |
| `p40-rosso-schema` | 8/16. Verdi tutte le 6 prove della correzione e le 2 sulla fatturazione. Rossi attesi per le 2 migrazioni (versione 16 e schema 17 assente) e per le altre 6 prove del registro, compreso un addebito incerto senza importo conteggiato come zero. |
| `integrazione` | Core 42/43. In `autoMigrationMatchesExport` mancava 17.json negli asset copiati prima dell’esportazione KSP. La copia v16 e l’apertura v17 erano già verdi. Compilazione feature ferma in cinque intestazioni Fluid per la posizione del parametro `detail`. Nessun test di feature o app. |
| `integrazione2` | Core 43/43 (stesso SHA-256 per schema 17 esportato e asset), app 24/24. Feature 20/22. `transcriptionOrdersAndFiltersModels` cercava il titolo in minuscolo ma Fluid lo porta in maiuscolo. `notesControlsHaveAccessibleLabels` cercava il sottotitolo nel testo ma Fluid lo dà a TalkBack in `contentDescription`. Corrette le due asserzioni e aggiunto il salvataggio del tetto e della risposta sulla chiave. |
| `rifiniture-rosso` | Lotto interrotto dal riavvio del server. Alla ripresa del 16/12 non risultava in corso o in coda e gli XML erano quelli del lotto precedente. Nessun risultato attribuito a questo tentativo. |
| `ripresa-rosso` | Feature 12/12. Core 6/8. I due nuovi rossi hanno riprodotto il costo a listino di 460 µUSD restituito per una correzione gratuita e l’evento di consumo scritto per un rifiuto locale. Corretti in `4fc132f` usando il saldo del trasporto e l’importo comunicato dal servizio. |
| `finale` | PASS su `4fc132f943534ce6450fbfacad7ab0ac66f7a700`. Tutti e sei i task verdi al primo giro completo. Attesa in coda 22 min 7 s, Gradle 17 min 42 s. Posto 3 rilasciato. |

Il lotto `finale` chiudeva la prima consegna, prima dell’unione con `main` e dei due giri di correzioni.

## Correzioni giro 1

Le indicazioni di questa sezione aggiornano la consegna iniziale. O indica il verbale Opus,
S quello Sonnet. Il ramo parte dalla verifica `540f8b21`. Con `9275d83c` ho unito senza
conflitti `origin/main@7b2cfdf0`, compresa la verifica dei conteggi della copia di sicurezza
`3c8c21fc`. La seconda unione `e400b74e` aggiunge il solo aggiornamento di stato
`ff78acdb` arrivato prima della verifica finale del giro 1. In quel giro sono rimasti invariati
R38, lo schema, la migrazione e i permessi.

| Sigla | Correzione | Prova | Commit |
|---|---|---|---|
| O C-1, S C-2 | Il nome viene solo dal lavoro ancora disponibile. Il rilascio lo elimina. Il no e «Dimentica» rimuovono i nomi del pacchetto, mantenendo saldi e tetti. | `onlyDurationSurvivesRelease`, `forgetClearsAllFolderLabels`, `revokeClearsAllFolderLabels` | `ff28bbb2` |
| O C-2, S N-6a | «Apri la conferma» apre la decisione attuale anche dopo lo scarto della notifica. Il lavoro bloccato rimanda a quello da risolvere, con data e app. Per le scelte di Notes la riga indica l’app. | `ledgerReopensDismissedDecision`, `ledgerRespectsWhereToAnswer`, `tapOpensExactConfirmation` | `ff28bbb2`, `a54cdadb` |
| O N-1a, S C-3, O N-9, S N-8 | Il cambio di tetto accoda un giro del worker senza cancellare la pausa. Se resta un limite non parte un secondo avviso. | `higherAppCapDoesNotRepeatFolderAlert`, `appCapWakesWorkerWithoutClearingPause`, `lowerFolderCapStopsBeforeSending` | `ff28bbb2` |
| S C-1, S N-8 | Per il tentativo sicuramente gratuito l’esito di rete resta incerto e il costo è zero, anche alla rimozione. Il foglio distingue il pezzo gratuito. Un prezzo ignoto resta vincolante. | `free503LeavesRoomForPaidJob`, `freeInterruptedRemovalCostsZero`, `freeFailureDoesNotWarnOfDoubleCharge`, `uncertainWithoutAmountIsNotZero` | `ff28bbb2` |
| S N-2, O N-8, S N-3 | Filtro dei sì per revisione del consenso e numeri delle cartelle in ordine di prima comparsa. | `expiredConsentHidesApproval`, `numbersFollowFirstAppearance` | `ff28bbb2` |
| O N-2, S N-10 | Dopo il 400 identificato dal client come rifiuto di `response_format`, dalla correzione seguente omettiamo lo schema per quel servizio e modello. Un invio per richiesta, validazione di R38 invariata. | `jsonOnGeminiAndRouterNoPhysicalRetry`, `brokenJsonOneCallAndOnlyNumericUsage` | `76f947c9` |
| O N-3, O N-5 | Spiegati la quota condivisa e l’effetto dell’azzeramento sul totale letto dall’app. | `trackerResetClearsOnlyCorrectionTotal`, `resetExplainsCorrectionTotal`, `notesControlsHaveAccessibleLabels` | `76f947c9`, `a54cdadb` |
| O N-4, S N-5 | Con «Sì» o «Non lo so» su Gemini o Groq la ricevuta indica `unknown` in assenza di addebito positivo. «Consumi» somma le cifre comunicate anche per queste correzioni, senza promettere la gratuità. | `billedKeysNeverPromiseFreeCorrection`, `correctionTotalsUseReportedCost`, `freeCostNotConfusedWithListPrice` | `76f947c9`, `a54cdadb` |
| O N-7, S N-6b–d | «Consumi» mostra il totale complessivo dell’audio con stime, importi mancanti e prenotazioni. Rivisti ricerca, avviso e testo di caricamento. | `summaryKeepsUnknownAndUncertain`, `usageLinksToLongJobs`, `loadingLedgerExplainsWait`, `searchFindsCapsAndLedger` | `ff28bbb2`, `a54cdadb` |
| O N-9, O N-10, S N-4, S N-8 | La verifica della chiave prosegue se Room non risponde. In prova OpenRouter è già nel setup, aggiunti Gemini, verifica esplicita delle tre chiavi, contenitore reale delle impostazioni e tablet. | `verifySurvivesBillingStoreFailure`, `keysOfferBillingForGroqAndGemini`, `billingOnTablet`, `transcriptionOnTablet` | `a54cdadb` |

### Scelte e limiti rimasti

- **Durata dei dati.** Restano le chiavi tecniche opache, necessarie per applicare i tetti
  cumulativi. Nessuna potatura degli importi. A parità di data vale l’ordine delle chiavi
  per la numerazione delle cartelle. Lo schema definitivo è in «Room e durata dei dati».
- **Riesame dei tetti.** `AiAssistTranscribeHost.kt:1194–1269` rivaluta anche le pause
  `budget` a ogni giro. Prima della correzione, con sole pause per tetto il filtro in
  `TranscribeWorker.doWork` saltava `runWorker` anche al giro periodico. Adesso lo esegue.
  Rimangono i controlli dell’engine sul residuo e quelli atomici della prenotazione.
  Il nuovo percorso non ha bisogno di un metodo aggiuntivo dell’engine per i tetti.
- **Gratuità.** Vale il servizio fissato alla partenza. Le righe pregresse senza evidenza
  di gratuità restano prudentemente di importo ignoto. Con `onUnknownCharge=stop` R38
  richiede comunque la scelta sul pezzo mancante e sospende gli invii a pagamento fino alla
  decisione (`AiAssistTranscribeHost.kt:1224–1226,1882–1884`). Poi il saldo gratuito non
  blocca i lavori successivi. La regola chat di R38 (`AiModelStyle.kt:358`) rimane per
  «Solo gratuiti». La ricevuta P-40 viene creata in PampAI.
- **Correzioni.** P-40 § 6 richiede una stima. Il totale `budget_status(kind="correct")`
  è quello del tracker dell’app, parziale se il servizio non comunica il costo, con
  conservazione di 90 giorni e azzeramento esplicito. Non va usato come tetto cumulativo.
  La richiesta non porta una cartella. Il tetto giornaliero delle richieste include la
  correzione. Il 400 non genera un secondo invio. La memoria dei modelli incompatibili
  dura per il processo e copre `response_format`. Per rifiuti diversi resta l’errore
  del servizio. Restano da verificare gli schemi reali con Groq, OpenRouter e Mistral.
- **Note aperte o confermate.** O N-1b e S N-9, per la vecchia pausa di fatturazione
  senza bersaglio si usa il foglio e il riesame della .5a. O N-6 e S N-1, resta il sì
  del singolo lavoro già confermato. S N-7 e parte di O N-10, la pagina di dettaglio
  rilegge ancora il registro completo, le approvazioni leggono il mese dei modelli
  autorizzati. Un’ottimizzazione richiede misure con registri grandi. Rimane la differenza
  tipografica degli apostrofi. Nessuna prova su dispositivi, con TalkBack reale o chiavi vere.
  Da provare la coppia firmata con Notes. Nessun dispositivo o emulatore occupato.

### Lotti del giro 1

Tutti dalla VM, attraverso `gradle-slots` nel worktree della sottofase e con la stessa radice
`f5b` e gli stessi limiti indicati sopra. Per i due metodi nuovi mancanti ho introdotto
prima della correzione una decisione nulla e un totale vuoto. Le estensioni delle prove
di comportamenti già presenti, come le dimensioni tablet, verificano il comportamento
esistente. Dopo il lotto mirato ho rafforzato anche il controllo dell’indirizzo della
conferma, della larghezza del registro, dell’assenza di copie durante il lavoro e del
blocco del pezzo a pagamento successivo. Il registro svuota la sua copia in memoria
quando la pagina non è più osservata.

| Lotto con prefisso `pampai-5b-g1-` | Risultato |
|---|---|
| `rosso` | 14 fallimenti su 82 nel core e 5 su 18 nella feature. Riprodotti nome dopo il rilascio, due revoche incomplete, numerazione, sì scaduto, costo del 503 e della rimozione, avviso gratuito errato, decisione assente in due casi, due avvisi e pausa cancellata al risveglio, 400 ripetuto e ricevuta «free». Nella feature fallivano verifica con Room indisponibile, testo dell’azzeramento, ricerca, quota del consenso e tocco sulla conferma. |
| `rosso-consumi` | 1 fallimento su 1 nel core, 3 su 3 nella feature. Totale vuoto, importo comunicato da Gemini escluso, testo di caricamento e cifra della riga assenti. |
| `mirate` | PASS, 126/126 nel core e 27/27 nella feature. Incluse entrambe le prove di migrazione. |
| `finale` | Su `a54cdadb`, cartelle XML svuotate e tutti e sei i task con `--rerun` e `--continue`. Dopo 19 min 55 s, core 1.557/1.557, app 171/171 e feature 817/818. Unico fallimento in `CropOnlyTest.cropDialogCancelConfirmWorksInModalRoot`, scaduti i 10 s di attesa della rotazione abilitata a riga 135, come nel giro 2 della .5a. Lint, assemble e DEX verdi. Nessun cambiamento al ritaglio o alla prova. |
| `finale2` | Nuovo svuotamento e stessi sei task su `a54cdadb`. Attesa 1 min 45 s, esecuzione 12 min 35 s. Stessi conteggi e unico timeout identico in `CropOnlyTest.kt:135`. Lint, assemble e DEX verdi. Il controllo aggiuntivo della data del rapporto lint ha rilevato il riuso del rapporto del primo giro. Gradle ha eseguito `:app:lintDebug`, con `lintAnalyzeDebug` e `lintReportDebug` già aggiornati sullo stesso codice. |
| `finale3` | Richiesta scaduta in coda durante l’interruzione del runner, uscita 75 dopo 377 s senza rinnovo. Nessun avvio di Gradle né risultato di prova. |
| `finale4` | Su `a54cdadb` con `--no-parallel`. Dopo 422 s di coda, il runner è uscito con 143 durante la feature, senza riga FINE. La coda ha seguito Gradle fino al rilascio, registrando il lotto come abbandonato. Gli XML nuovi danno 818/818 nella feature (ritaglio compreso), 171/171 nell’app, 1.556/1.557 nel core. In `SessionDictationRuntimeTest.noSpeechPublishesIdleAndCallsBack` a riga 156 era ancora visibile `Listening` al ritorno del callback. Nessun esito attribuito agli altri task. |
| `finale5` | **PASS** su `7f9746ee83c78f1271589b4c9be71d70bbeb5d62`. Runner staccato, nessuna attesa, Gradle 12 min 39 s. Riga FINE con uscita 0 e posto 3 rilasciato. |

**Sincronizzazione di una prova fuori dalla .5b** (`7f9746ee`). In
`AssistantRuntime.kt:679–680,690–691` la dettatura chiama il callback di silenzio o errore
prima di pubblicare `Idle`. La prova leggeva lo stato appena completato il callback.
Ho usato l’attesa dello stato già presente nella stessa classe per entrambi i percorsi.
Il rosso era sul silenzio. La prova `noSpeechAndFailureRunBeforeIdle` continua a verificare
l’ordine dei due eventi. `SessionDictationRuntimeTest` 12/12. Nessuna modifica al runtime.

Nel lotto `finale5` del giro 1 sono passati tutti i sei task su `origin/main@ff78acdb`
già unito. Le tre cartelle XML erano state svuotate prima della corsa. I risultati di
quel lotto precedono la revisione dello schema del giro 2.

## Ritocchi del giro 2

Base `4f4be1c0` con i due verbali della verifica 2. Il commit `f0259977` riunisce
le correzioni, lo schema esportato e le prove. La v17 era ancora in sviluppo e nessun
dispositivo l’aveva ricevuta. La migrazione parte dalla v16 di `origin/main`.

| Rilievo | Modifica e verifica |
|---|---|
| Opus N-1, Sonnet C-1 | Tolto `folderLabel` da spese e tetti, insieme alle due query di pulizia e alle relative chiamate. `v16RowsAndBackupKept` controlla l’assenza di entrambe le colonne, i quattro nuovi campi nulli, le righe v16 e la copia preventiva. `autoMigrationMatchesExport` convalida la migrazione contro l’esportazione. Dopo la revoca o «Dimentica» la prova controlla il nome intatto sul lavoro di un’altra app. |
| Opus C-1 e N-7, Sonnet N-6b | `approvalChanges()` lascia caricare la pagina durante l’avvio e aspetta `DataStartupState.Ready` prima di accedere a Room. La revisione del consenso viene dalle stesse preferenze usate dal trascrittore. `approvalsAppearWhenDataReady` passa da avvio a dati pronti con un’unica sottoscrizione, nessuna scrittura successiva e parti di trascrizione assenti. Distingue il sì attuale da quello scaduto dopo una revoca. Anche `expiredConsentHidesApproval` controlla prima il caso valido. |
| Opus N-5, Sonnet N-1 | Foglio e notifica leggono lo stesso ultimo tentativo incerto per app, lavoro, data di creazione e pezzo. Solo uno zero esplicito esclude il rischio di addebito. `paidFailureWarnsOfDoubleCharge` confronta il testo Android con il foglio e verifica «pagare due volte». `freeFailureDoesNotWarnOfDoubleCharge` copre il gratuito. |
| Opus N-2, Sonnet C-2 | Aggiornati schema, durata dei dati, prove, riesame dei tetti e conteggi. Lo stato del piano resta all’orchestratore. |

### Note per l’integrazione

- **Registro e rotazione** (Opus N-3 e N-4, Sonnet N-4 e N-5). Alla chiusura dell’ultimo
  osservatore il registro libera subito la copia in memoria. Alla rotazione può ricomparire
  il caricamento e si perde il dialogo del tetto. A ogni invalidazione si rileggono tutte le
  spese e si decodificano i corpi dei lavori in pausa con una scelta. La sola modifica delle
  preferenze a pagina aperta non invalida Room. Il percorso normale di revoca elimina i sì
  dal database. Per la numerazione delle cartelle vale la sezione sullo schema.
- **Ripresa** (Sonnet N-3). Con sole pause per tetto il primo giro del worker può riprendere
  l’invio senza avviso in primo piano. Restano da verificare su dispositivo la ripresa,
  Doze, l’apertura dal registro, TalkBack e la coppia firmata con Notes.
- **Altre verifiche** (Sonnet N-2 e N-6a, Opus N-6). Il limite sullo schema JSON è nella
  sezione sulle correzioni. Non è stato simulato l’abbassamento del tetto durante un pezzo
  già prenotato. Se la .6d cambierà lo schema dopo l’unione dovrà partire dalla nuova v17.
  Nessun nuovo difetto dell’engine. Nessun dispositivo, emulatore, servizio o chiave reale usato.

### Lotti del giro 2

Tutti nel worktree della sottofase tramite `gradle-slots`, con radice `f5b` e
`--continue --no-parallel --no-daemon --no-watch-fs --max-workers=2`.

| Lotto con prefisso `pampai-5b-g2-` | Esito |
|---|---|
| `rosso` | 3 fallimenti attesi su 42 prima delle correzioni. `v16RowsAndBackupKept` trovava ancora la colonna all’indice 16. `approvalsAppearWhenDataReady` scadeva dopo 5 s senza una seconda emissione. `paidFailureWarnsOfDoubleCharge` trovava il testo neutro. In questa corsa lo stato di avvio era un parametro ancora ignorato. Dopo il rosso ho rafforzato la prova con la revisione reale successiva a una revoca e il controllo che Room non si apra in anticipo. |
| `schema` | PASS, `:core-assistant:kspDebugKotlin` ha rigenerato `17.json` prima della copia negli asset delle prove. Il primo confronto esterno dei JSON assumeva che Room scrivesse sempre `notNull`. Gestito il campo omesso per le colonne facoltative, verificati i 39 schemi e le quattro istruzioni `ADD COLUMN` generate. |
| `mirate` | PASS, 62/62. Migrazione 2/2, conteggi della copia 4/4, consenso 3/3, impostazioni 15/15, scelte 25/25, fogli 13/13. |
| `finale` | **PASS** al primo giro completo. Nessuna attesa in coda, Gradle 32 min 59 s. Un’interruzione del collegamento di controllo non ha fermato la build. Verificata la prosecuzione dello stesso lotto e la riga FINE con uscita 0 e posto 3 rilasciato. |

### Verifica finale del giro 2

Codice `f02599778877ab790ba41bbbcebca23a2b053f42` con `origin/main@ff78acdb` già unito.
Ho svuotato e controllato vuote le tre cartelle `test-results/testDebugUnitTest` sotto
`/home/builder/pampai-build/f5b`. Il runner ha eseguito tutti e sei i task con `--rerun`
su ciascuno e `--continue`. I 321 XML sono successivi allo svuotamento. Per ogni suite ho
controllato che i conteggi coincidano con quelli dei singoli elementi `testcase`.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|---:|
| `core-assistant` | 184 | 1.559 | 0 | 0 | 0 |
| `feature-assistant` | 114 | 818 | 0 | 0 | 0 |
| `app` | 23 | 171 | 0 | 0 | 0 |
| **Totale** | **321** | **2.548** | **0** | **0** | **0** |

- `Migration16To17Test` 2/2, `CopyCountsTest` 4/4, `TranscriptionSettingsTest` 15/15,
  `TranscribeChoicesTest` 25/25, `NotesCorrectionTest` 10/10, `TranscriptionPagesTest` 10/10,
  `OpenRouterSttSettingsTest` 9/9, `AssistGateActivityTest` 24/24 e `TranscribeChoiceActivityTest` 5/5.
- `PromptTokenBudgetTest` 2/2, `StrictToolExecutionTest` 5/5, `SessionDictationRuntimeTest` 12/12
  e `CropOnlyTest` 2/2. Entrambi i nuovi nomi dei metodi di prova sono sotto i 50 caratteri.
- `:app:lintDebug` superato. Il rapporto aggiornato indica 0 errori, 42 avvisi e 1 suggerimento.
  Nessuna segnalazione nei file della sottofase.
- `:app:assembleDebug` superato, con `app-debug.apk` generato nella corsa.
  `:app:verificaMetodiDexDebug` superato. Massimo complessivo 28.949 su 60.000 in BouncyCastle,
  massimo di PampAI 11.529 su 20.000 in `PampaiDatabase_Impl…onValidateSchema`.
- `git diff --check origin/main..HEAD` vuoto. `16.json` identico a quello di `origin/main`,
  sottomodulo invariato a R38 e nessuna risorsa di prova da restituire.
