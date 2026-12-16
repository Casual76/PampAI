# F12.pampai.5b e .27c · Trascrizione e correzione per Notes

Ramo `f12/5b-trascrizione-impostazioni`, brief `0a6f17d7` da `main@8539fcd2`.
Worktree `/home/builder/pampai-f12-5b`. Engine R38 `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`.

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
  spiega come saltare il pezzo o riprovare, con il rischio di pagarlo due volte. Il registro non decide
  per conto di Notes. Azzerare il tracker delle richieste non cancella le spese dell’audio.
- **App che usano PampAI → Pampa Notes**. Permesso per le correzioni, nome del servizio e del modello
  autorizzato per il prezzo sconosciuto, avviso di spesa illimitata e spesa del mese. Spegnere
  l’interruttore toglie solo quel sì. La scelta «Non chiedere più» si dà nel foglio di conferma della spesa.

## Room e durata dei dati

Il primo test dopo il rilascio ha riprodotto il limite di v16. In R38
`AiAssistTranscribeSettlement.kt:43–48`, `withoutContent()` elimina la richiesta, compreso
`budget.label`. Le righe di spesa v16 conservano la chiave tecnica della cartella e la durata
del singolo tentativo. Sommando le durate si rischia di contare più volte uno stesso pezzo.

La **v17**, hash `60f97c9d35e58275592662edd1d0031f`, conserva tutte le 39 tabelle e aggiunge sei colonne facoltative con valore predefinito NULL tramite
`AutoMigration(16, 17)`.

| Tabella | Aggiunte |
|---|---|
| `assist_transcribe_jobs` | `folderLabel`, `durationMillis` per leggere il registro senza aprire il corpo del lavoro, anche prima del primo invio |
| `assist_transcribe_spend` | `folderLabel`, `jobCreatedAtMillis`, `jobDurationMillis` per conservare la cartella, distinguere generazioni e mostrare la durata originale dopo il rilascio |
| `assist_transcribe_caps` | `folderLabel` per i tetti senza un saldo o lavoro ancora visibile |

Non si inventa il nome delle cartelle di v16. Senza un nome fornito dall’app compare «Cartella»
con un numero. Per i vecchi tentativi senza durata complessiva si somma una sola durata per indice
di pezzo. In assenza della data di creazione originale si usa il primo tentativo. Gli importi
rimangono quelli del registro. Lo schema 16 di partenza ha SHA-256
`3f534318d8f57401fab438b1fb43b3bf093535a45c2c57a376716b65e525008d`.

## Correzione facoltativa

`PampaiCorrections` usa i servizi delle domande delle app con le stesse guardie per i gratuiti e
senza riserve di OpenRouter. Il primo modello di chat disponibile riceve i due messaggi di R38
e lo schema JSON. Nessuno strumento. Un solo invio anche se il client tentasse di togliere
un parametro dopo un 400. La validazione delle sostituzioni resta nel ponte.
`CORRECT` in `usage_events` conserva solo dati di consumo e il pacchetto del chiamante.
`budget_status(kind = "correct")` legge soltanto le correzioni dell’app rimaste nel tracker
(90 giorni, azzerabile). Il protocollo della correzione non passa una cartella. Per una chiave
di cartella il totale è quindi zero. Non c’è un tetto monetario per le correzioni.
Il totale somma esclusivamente gli importi dichiarati dal servizio. Quando manca un importo
il protocollo di `budget_status` non ha un campo per segnalarlo. Il client può quindi leggere un
totale parziale. Per il singolo invio di OpenRouter a prezzo ignoto la ricevuta indica `unknown`.

## Prove di comportamento

I 27 nuovi metodi di prova hanno nomi lunghi al massimo 38 caratteri. Ho eseguito le prove prima
di introdurre i rispettivi comportamenti. Per le API ancora assenti ho usato dichiarazioni minime
con risultato vuoto e per la correzione un ospite senza la capacità. Le asserzioni aggiunte
successivamente alle stesse prove, come il tocco su «Salva», non hanno un rosso separato.

| Prove | Cosa verificano |
|---|---|
| `TranscriptionSettingsTest.billingMovesWaitingToFreeService`, `newKeyRejectsOldAnswerAndAsksAgain` | Il lavoro sospeso riprende su un gratuito. Sia «Sì» sia «Non lo so» escludono la chiave. Senza il filtro il prezzo va confermato. La chiave nuova invalida il foglio precedente e riparte da «Non detto». |
| `revokeOneAsksAgainOnlyForThatModel`, `ledgerIncludesRetiredUnknownAndMonthly` | Si richiede la conferma successiva, rimangono gli altri sì e si distingue la spesa del mese da quella totale. |
| `lowerFolderCapStopsBeforeSending`, `uncertainCountedOnceAndBlockedVisible`, `uncertainWithoutAmountIsNotZero` | Abbassare il tetto ferma prima della rete, toglierlo fa rivalutare il lavoro. Visibili sia la richiesta di scelta sia il lavoro bloccato. Lo stesso addebito incerto conta una volta. |
| `folderAndDurationSurviveRelease`, `Migration16To17Test` | Cartella e durata dopo rilascio, schema esportato, conservazione delle righe, apertura con `DatabaseModule` e copia `pampai.db.v16-backup`. |
| `OpenRouterSttSettingsTest`, `TranscriptionPagesTest` | Navigazione, riordino per TalkBack, selezione col filtro, fatturazione, visibilità della spesa, tetti con sei decimali e salvataggio su telefono e tablet, descrizione e stato dell’interruttore per modello. |
| `AssistGateActivityTest.notesCorrectAndTranscribeTogether` | Un foglio per entrambi i bisogni, compresi titolo, appunti e Vocabolario, e salvataggio di entrambe le risposte. |
| `NotesCorrectionTest` | Provider del ponte con callback Binder locale. Limite di due richieste in corso, 24.001 caratteri respinti prima della rete, istruzioni confinate nei dati, frase rimossa, risposta a domanda, ambiguità, distanza dagli appunti e Vocabolario, JSON con recinto e rotto, ricevuta, revoca, contabilità e assenza di storia. Client Gemini e OpenRouter reali su HTTP locale con risposte simulate, compreso un 400. |

## Limiti dell’engine e decisioni da seguire

- `engine-ai-bridge/…/AiAssistTranscribeHost.kt:603–608,629–649`. R38 espone un risveglio
  per la fatturazione e permette di alzare il tetto del singolo lavoro. Manca l’equivalente per
  una variazione del tetto dell’app o della cartella. In PampAI `TranscribeParts.recheckBudget`
  rimette in coda sotto il monitor dei lavori solo le pause `budget` interessate, senza tentativo
  aperto e senza proroga. Il ponte e la prenotazione ricontrollano i limiti prima del pezzo.
  Chiedo all’orchestratore di proporre un metodo specifico all’engine.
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

## Verifica finale fresca del 16/12

Ho svuotato e verificato vuote le tre cartelle `test-results/testDebugUnitTest` sotto la radice
di build `f5b`. Il runner ha eseguito `--continue` e `--rerun` per ciascuno dei sei task.
Tutti i 320 XML sono successivi allo svuotamento. Il numero di elementi `testcase` coincide
con i totali delle suite.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|---:|
| `core-assistant` | 183 | 1.539 | 0 | 0 | 0 |
| `feature-assistant` | 114 | 810 | 0 | 0 | 0 |
| `app` | 23 | 171 | 0 | 0 | 0 |
| **Totale** | **320** | **2.520** | **0** | **0** | **0** |

- `PromptTokenBudgetTest` 2/2 e `StrictToolExecutionTest` 5/5 invariati.
  `NotesCorrectionTest` 8/8, `TranscriptionSettingsTest` 8/8, `Migration16To17Test` 2/2,
  `TranscriptionPagesTest` 6/6, `OpenRouterSttSettingsTest` 6/6, `AssistGateActivityTest` 24/24.
- `:app:lintDebug` superato con 0 errori, 42 avvisi e 1 suggerimento. Nessuna segnalazione nei file modificati.
- `:app:assembleDebug` superato, APK di debug generato. Manifesto unito con 25 `uses-permission`,
  zero nuovi permessi.
- `:app:verificaMetodiDexDebug` superato. Massimo complessivo 28.949 unità su 60.000
  in BouncyCastle. Massimo di PampAI 11.567 su 20.000 in `PampaiDatabase_Impl…onValidateSchema`.
- `git diff --check origin/main..HEAD` vuoto, con `origin/main` aggiornato a `7b2cfdf`.
  La verifica è sul ramo della sottofase. Non ho integrato i cambi successivi di main,
  inclusa la correzione dei conteggi della copia di sicurezza. L’integrazione spetta all’orchestratore.
  Sottomodulo invariato e pulito. Nessuna risorsa di prova da restituire.
