# F12.pampai.27a · La modifica delle foto per le altre app — brief

Leggi prima [le regole comuni](brief-comune.md). Lavoro su `f12/27a-modifica-foto` in
`D:\t3-worktrees\pampai\f12-27a`. Base esaminata `main@801ba355`, con il seguito di
`origin/f12/6d-piu-chat@fe82200b`. Prima del codice riallinearsi al suo ingresso su main e ricontrollare schema,
limiti e notifiche. Engine in sola lettura, `v4.0.0-r38`, `2f13ea06`. Qui il sottomodulo è vuoto, i riferimenti
sono alla copia in `C:\VibeCoded Projects\PampAI\engine`. Nessuna modifica all'engine.

**Consegna proposta in due pacchetti**, come nel piano. Il primo prepara i dati e prova una modifica completa
col servizio finto. Il secondo collega le due app, le impostazioni e il trasporto vero. La capacità diventa
pubblica solo quando c'è tutta la strada fino al rilascio del risultato. **Room v18**, una sola migrazione.

Valgono [piano.md](piano.md) 166–190, 1164–1231, 1316–1322 e § 8, le
[decisioni di Alessio](richieste/decisioni-9-12.md) A1–A8, D3–D6, E2, E5–E7, G3, G6, H2–H5,
[proposta](richieste/proposta-r37-ia.md) P-31a, P-31c, P-32 §§ 1–11, P-33, P-35 § 6 e § 3.3,
[Allegato A](richieste/assist-image-edit.md) §§ 3–10. In caso di differenza seguire le decisioni e la proposta
aggiornata. Per le firme e il comportamento verificare il codice R38. Leggere anche i brief [.5a](F5a-brief.md) e [.5b](F5b-brief.md),
il [report .5a](F5a-report.md) §§ 2, 7 e correzioni e il [report .5b](F5b-report.md) 9–76, 173–201, 250–264.

**Per orientarsi** seguire i §§ 1–2 per l'esperienza e i pezzi esistenti, §§ 3–7 per il progetto, § 8 per le
richieste all'engine, §§ 9–10 per tappe e prove, §§ 11–12 per le consegne esterne e le due decisioni aperte.

## 1. Cosa vede Alessio

1. **Impostazioni → Modelli → Modifica delle foto.** Una riga mostra servizio, modello e costo indicativo
   per una modifica, oppure «Scegli un modello». Si sceglie fra Gemini e OpenRouter. La scelta vale per tutte
   e due le app. «Supporto per le immagini» continua a servire per leggere una foto in chat. Con «Solo modelli
   gratuiti» acceso e nessun modello adatto si legge **«Nessun modello gratuito modifica le foto»** e sotto
   «Se lo spegni, anche Aria e la trascrizione potranno usare modelli a pagamento». Nessuno lo spegne da sé.
   Con la chiave Gemini dichiarata senza fatturazione, «La tua chiave Gemini non permette di modificare foto».
   «Vai a Chiavi e privacy» apre la pagina esistente.
2. **La prima volta in MyCloud Gallery** un unico foglio di PampAI chiede i permessi mancanti per l'app e le foto.
   Esempio di testo da comporre col nome verificato e la scelta corrente, conservando anche gli altri avvisi
   dovuti dal ponte. «Vuoi consentire a MyCloud Gallery di modificare foto con Aria? La foto e la tua istruzione
   lasciano il dispositivo e arrivano a Gemini con la tua chiave. Il servizio può conservarle secondo le sue regole.
   Una modifica può costare. PampAI elimina la foto di partenza e tiene la copia modificata per al massimo un'ora.
   Non salva una chat.» Tasti «Consenti» e «Non consentire». Se l'app ha già il sì, si chiede solo quello per le foto.
3. **La spesa è una decisione distinta.** Anche alla prima modifica a pagamento di Gallery segue «MyCloud Gallery
   vuole modificare una foto con Gemini», nome del modello e «Costo stimato per questa modifica circa 0,04 USD»
   oppure «Il prezzo non è noto. Il servizio potrebbe addebitarti la modifica». Tasti «Modifica» e «Annulla».
   Se serve, aggiungere «L'istruzione viene da un altro contenuto» o «La richiesta è partita in secondo piano».
   Mai anteprima, istruzione o titolo del file. Il no vale per questa richiesta. L'originale resta intatto.
4. **In Fluid Keyboard** c'è il tasto «Modifica» su una copia scelta, con sola istruzione. Il consenso per le foto
   spiega anche «Dopo il tuo sì, le modifiche che chiedi dalla tastiera partono anche se costano. Ti avviseremo
   se ne chiedi molte di seguito, se l'istruzione viene da un altro contenuto o se la richiesta parte in secondo
   piano». Mostrare servizio, modello e stima o prezzo ignoto. La prima autorizzazione a un prezzo ignoto ha il
   suo avviso esplicito (§ 4). La .27b aggiungerà il seguito in «Chiedi ad Aria» e le altre voci nello stesso
   foglio, senza richiedere i sì già dati.
5. **Quando il foglio non si può mostrare**, in particolare con PampAI in secondo piano, una notifica privata
   «Aria aspetta il tuo sì» e «Apri PampAI per controllare la modifica della foto». A schermo bloccato solo
   «Apri PampAI». Il tocco porta alla richiesta precisa dopo lo sblocco. Si conferma solo nel foglio. Nessun
   permesso di notifica, canale spento o apertura impedita senza altra superficie disponibile significa che la
   richiesta si chiude senza inviare. Spiegare in PampAI «Per confermare quando PampAI è chiusa, attiva le
   notifiche». Durante il lavoro l'app chiamante mostra le frasi del ponte, compresi «Aspetto la conferma in
   PampAI», «In coda» e «Aria sta modificando la foto». Nessun avviso di risposta in chat.
6. **App che usano PampAI → nome app.** «Modifica delle foto» con «Consenti», «Chiedi», «Nega», limite modificabile
   «Fino a 30 modifiche in 24 ore» e, per la tastiera, i modelli autorizzati a prezzo ignoto con «Chiedi di
   nuovo». Accendere da qui richiede gli stessi avvisi del primo consenso. Prima di revocare durante un invio
   avvisare «La modifica si ferma. Se la foto è già partita, il servizio potrebbe addebitartela».
   In **Consumi** si vedono app, modello, numero di modifiche e importi distinti fra dichiarati, stimati e ignoti.
   **Dalle app**, cronologia, recenti e ricordi restano uguali anche in errore.

### Esiti da far leggere alle due app

Usare `AiAssistTexts.imageEditLine`, `error.message("it")` e `AiAssistImageEdit.actionFor`
(`AiAssistTexts.kt:60–73,85–109,132–145,173,234–276`, `AiAssistImageEdit.kt:126–139`). Le frasi sotto indicano
il senso nelle schermate e le aggiunte dove il ponte è generico. Non inoltrare testo del servizio. Con `spent=true`
e uscita mancante aggiungere **«Questa modifica potrebbe esserti già costata. Riprovare può costare di nuovo»**.
Prima si cerca la copia con «Controlla il risultato». Solo un nuovo gesto può creare un altro lavoro.

| Caso | Frase o azione |
|---|---|
| `not_installed`, `needs_update`, `not_ready` | «Installa PampAI», «Aggiorna PampAI», «Apri PampAI e controlla che Aria sia attiva e la chiave verificata». Distinguere l'avvio in corso. |
| `consent_required`, `not_authorized` | «Per modificare le foto con Aria serve il tuo sì». Aprire il foglio una volta. Con diniego ricordato «Questa app non può modificare foto con Aria». Rimando ai permessi, nessun ciclo di richieste. |
| `image_no_model`, `image_free_only` | «Scegli un modello per modificare le foto in PampAI» o il motivo sui gratuiti del punto 1. «Apri PampAI». |
| `price_unknown_with_cap`, tetto raggiunto, `limit_reached`, 429 | «Per rispettare il limite scegli un servizio con prezzo noto». Se il tetto è esaurito «Hai raggiunto il limite. Riprova più tardi». Mostrare l'attesa solo se nota. |
| `busy`, `no_space` | «Aria è occupata. Riprova tra poco» oppure «In PampAI non c'è spazio per un'altra copia». |
| `too_large`, istruzione vuota, `file_sensitive` | «Accorcia l'istruzione a 1.000 caratteri», «Scrivi cosa vuoi cambiare», «Questa foto è protetta». Fermarsi già nell'app. |
| `file_unreadable`, `file_changed`, `file_unsupported`, `file_too_large` | «Scegli di nuovo la foto», «Il file è cambiato», «Aria non può leggere questo formato», «Prova con una foto più piccola». Distinguere byte, pixel e memoria. Per copia danneggiata ripetere la sola lettura. |
| `mask`, `mask_size`, `mask_empty`, `crop_aspect` | «Non riesco a leggere la selezione», «La selezione ha proporzioni diverse dalla foto», «Segna la zona da cambiare», «Prova con una zona più piccola». |
| `image_refused`, `image_no_result`, `misaligned` | «Il servizio ha rifiutato la modifica. Cambia l'istruzione», «Aria non ha restituito una foto», «La copia non combacia con la selezione». Nessun nuovo tentativo automatico. |
| `failed/model_changed`, `cancelled`, `timeout`, `interrupted`, `failed` | «È cambiato il modello. Riprova per confermare», «Annullata», «È scaduto il tempo», «Aria si è fermata», «Non sono riuscita a completare la modifica». |
| `result_gone` | «La copia non è più disponibile in PampAI». Non trasformare il rilascio o la scadenza in un nuovo invio. |

## 2. Cosa c'è già

I numeri si riferiscono ai due commit sopra. `C`, `F` e `A` indicano rispettivamente `core-assistant`,
`feature-assistant` e `app`, sotto `src/main/kotlin/dev/pampa/pampai/` più `core/assistant/`, `feature/assistant/`
o niente. `B` indica `engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/`.
`E` indica `engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/`. Per le prove sostituire `main` con
`test` o `testFixtures`. Riferimenti R38 in `docs/riferimento/api/ai-bridge.md:658–659,673 ss.` e
`docs/riferimento/moduli/ai-bridge.md:730–899,1464–1628,1685–1702`. Sono letture del codice e delle prove,
non esiti di prove eseguite per questo brief.

| Punto | Da conservare e da collegare |
|---|---|
| Ingresso | `A/assist/PampaiAssistHost.kt:22–36`, `A/PampaiApplication.kt:56–68,128–148`, `C/assist/PampaiAssistHosting.kt:139–170,229–251,307–320`. Un grafo per processo, provvisorio finché i dati non sono usabili. Solo trascrizione e correzione in `parts`. Aggiungere qui le foto. `C/assist/AssistReadiness.kt:28–38` richiede anche Aria e una chiave verificata. |
| Risultati | `C/assist/transcribe/TranscribeWiring.kt:121–125,157–164` costruisce il registro P-31a. `PampaiResultIndex.kt:13–38` traduce già tutti i campi e `PampaiResultProvider.kt:17–25` riapre proprio quel registro. `core-assistant/src/main/AndroidManifest.xml:37–50` dichiara già `dataSync` e `${applicationId}.ai.result`. Nessun secondo provider. |
| Consenso | `B/AiAssistConsent.kt:142–200,533–590` sa già salvare il bisogno, gestire «Dimentica» e comporre il foglio. `A/assist/AssistGateActivity.kt:63–95,111–159` oggi scarta `NeedsImageEdit`. Estendere sia l'attesa dell'ospite completo sia il filtro. `C/assist/AssistRevocationCoordinator.kt:87–135,150–160` conosce la pulizia di Notes. Estendere revoca, blocco e dimenticanza. |
| Conferme | `C/assist/AssistConfirmationBroker.kt:118–169` respinge i non fidati e serializza le scritture. `A/assist/AssistConfirmActivity.kt:39–135` e `AndroidAssistConfirmationPresenter.kt:30–106` offrono esempi di ciclo di vita, notifica e gettone. Per le foto serve un'attesa propria senza tasto di pagamento dalla notifica. |
| Impostazioni | `F/settings/SettingsRoute.kt:68–85,129–132,220–223` distingue `OVERVIEW` da `MODELS`. `SettingsDirectory.kt:116–124,138–146`, `AssistantSettingsItems.kt:164–179` e `TranscriptionModels.kt:35–62,135–179` danno navigazione, elenco e fatturazione già visibili. `ModelOverview.kt:98–101` è l'aiuto alla chat. `F/assist/AssistAppsViewModel.kt:120–158,175–209` e `AssistAppsRoute.kt:225–247,394–406` hanno scelta e revoca delle correzioni e dei sì di Notes. |
| Chiavi e sì | `C/db/TranscribeTables.kt:23–56,64–84,91–126` contiene `assist_results`, `ai_key_states`, `assist_model_approvals`. `C/assist/transcribe/PampaiKeyStates.kt:27–62` e `TranscriptionBilling.kt:18–55` gestiscono revisione, fatturazione e sostituzione sotto `KeyStoreWriteLock`. Riutilizzarli. |
| Soldi | `C/durable/DurableEntities.kt:59–73,151–163`, `BudgetLedger.kt:44–136,139–169`, `C/usage/SpendCapCoordinator.kt:111–113,264–280,356–371`. Il tetto giornaliero AI-06 conta richieste, con `money=null`. La .5 usa tetti propri per l'audio. `C/assist/transcribe/PampaiCorrections.kt:90–117,127–162` mostra un tentativo con saldo anche in errore. |
| Consumi | `C/assist/AssistUsage.kt:15–49` usa il livello della chat e può saltare la scrittura. `C/usage/UsageRepository.kt:97–129,141–177` ha stime per testo e audio, può includere messaggi del servizio. `F/usage/UsageViewModel.kt:241–285,300–305` somma i null come zero e deduce l'addebito dal servizio. `UsageRoute.kt:232–244,300–310,374–386,458–466` richiede una voce e importi dedicati. |
| Lavori e pulizia | `C/assist/transcribe/TranscribeWorker.kt:49–70,132–165` mostra l'ingresso Hilt e la pulizia periodica. Non copiarne i tentativi automatici. `C/assist/files/AssistFileCleanup.kt:38–42,74–79` governa altri file. `A/PampaiApplication.kt:29–32` e `C/research/ResearchWorker.kt:48–54` consentono un `CoroutineWorker` con costruttore Android normale. |

**Dopo la .6d.** Il confronto `git diff main...origin/f12/6d-piu-chat --stat` su queste basi tocca 61 file.
A `fe82200b`, `C/db/PampaiDatabase.kt:536` è ancora v17. `C/runtime/AssistantRuntime.kt:185–204`,
`TurnQueue.kt:13–58` e `PampaiConfirmationGate.kt:15–43` separano tre chat, la quarta in attesa, il posto
della sessione e le conferme per turno. `ReplyInbox.kt:14–45`, `C/service/AssistantForegroundService.kt:69–102`
e `AssistantNotifications.kt:51–66` contano e avvisano per quelle risposte. Nessuna foto passa da queste strutture,
da «Ferma» della chat o dalla sua notifica. Condividere il coordinatore del budget aggiornato (§ 5).

## 3. La strada di una foto

**Un solo ospite.** In `PampaiAssistHosting.current()` costruire a dati pronti il pezzo
`AiAssistImageEditHost(editor, reader, temps, receipts, work, approvals = …)` e conservarne il riferimento nel
grafo per il worker. Usare `AiAssistContentFileReader`, `DirectoryAiAssistImageTemps`, il codec Android di serie
e lo stesso `TranscribeParts.registry`. Lasciare per prima la trascrizione, che in
`B/AiAssistTranscribeHost.kt:52–66` riconcilia i suoi proprietari e chiama già `sweep(startup=true)`. Preparare
e riconciliare le ricevute foto prima di esporre grafo e provider. Mai ricreare l'ospite a ogni lavoro.
Se manca il registro, nessuna offerta foto. Se fallisce la sola inizializzazione foto, preservare Notes e gli
altri ingressi, segnalare indisponibilità e riprovare al riavvio. `attach` legge subito Room e assorbe alcune
eccezioni. Verificare che il recupero sia riuscito, senza sostituire un errore con un elenco vuoto. Avvio,
DAO sincroni e preparazione immagini fuori dal filo principale, dipendenze pigre, PA-22.

Nel seguito **H** indica `B/AiAssistImageEditHost.kt`. R38 fa già l'accettazione, le fasi, la coda, la composizione
e il ritorno. PampAI implementa le tre funzioni di `AiAssistImageEditor` e i depositi, la finestra e il lavoro
Android (`B/AiAssistImageEdit.kt:457–475,514–590,597–700`). **Distinguere lo spazio su disco, il posto per
modificare e la prenotazione economica.**

| Passo | Cosa avviene, in ordine |
|---|---|
| 1 · Prima di offrire il file | L'app controlla `check`, `status.imageEdit` e `AiAssistEntry.forImageEdit`. Protocollo 5 con `assist_history`, capacità `assist_image_edit` v1 e `ScopeImageEdit`. Firma, UID con un solo pacchetto, tabella e identità dal sistema (`B/AiAssistHostProvider.kt:66–114`, `AiAssistPolicy.kt:41–60,161–190`). Gallery e Keyboard sono abilitate. Notes no. Il client può negoziare prima di creare l'URI. Per evitare anche l'offerta in caso di blocco controllare lo scope nell'app. |
| 2 · Consenso | `consentIntent(needs)`, `AiAssistConsent.callerOf` prima degli extra, `consentHost()`, parte presente e ambito permesso, `begin` e `answer`. Il foglio riunisce solo i bisogni da chiedere. «Non consentire» al primo uso nega l'app, con l'app già autorizzata nega solo il bisogno. Indietro o avvio incompleto non decidono. Rileggere lo stato. Non concedere `file`, `images`, `web` o `gallery` per una modifica diretta. |
| 3 · Ammissione | `editImage` con `history=none`, `opId` casuale di 128 bit stabile per il gesto. H 199–284 verifica consenso, protocollo, duplicato o annullamento precedente, prontezza, `capabilities(caller)`, prezzo ignoto con tetto, istruzione ripulita di 1–1.000 caratteri, formati, pesi, proprietario dei due URI e limiti. Prenota fino a 20 MiB nel registro risultati. Scrive la ricevuta `accepted` in modo sincrono, poi avvia il lavoro locale. Nessuna chiamata al servizio. |
| 4 · Lettura immediata | `accepted → receiving`, subito prima che scada l'offerta monouso. Entro 60 s complessivi, foto e maschera in `noBackupFilesDir/image-edit/in/`, nomi casuali. H 428–445, 600–699 controlla byte effettivi, `checkError`, intestazione, proporzioni e maschera vuota. Nessuna rete. |
| 5 · Sì per l'azione | H 446–483, 519–562 applica § 4 e, quando serve, emette `confirm waiting`, chiama `editor.confirm(request)` e chiude con `confirm done`. Fino a 120 s propri. Il no dà `cancelled`, tempo scaduto `timeout`. In entrambi i casi `spent=false`. |
| 6 · Posto | Solo ora H 484–505, 701–732 prende l'unico posto globale. Altrimenti `queued` in ordine di sì, fino a 60 s, poi `busy`. Mentre Gallery aspetta il sì la tastiera può lavorare. Ricevuta `scheduled` una volta ottenuto il posto. |
| 7 · Android | `AiAssistImageEditWork.enqueue` avvia `enqueueUniqueWork` con nome da impronta di archivio, pacchetto e operazione, `KEEP`, `setExpedited(DROP_WORK_REQUEST)`, senza ripetizioni o avvio differito ordinario. Dati minimi per trovare la ricevuta, nessun contenuto. Rifiuto o mancato avvio entro 10 s dà `busy` con attesa suggerita, niente spesa. Un avvio tardivo non può vincere. Sotto Android 12, `getForegroundInfo` e notifica muta `dataSync` «Aria sta modificando una foto». |
| 8 · Ultimo controllo del ponte | `doWork` verifica archivio e dati, recupera il medesimo pezzo e chiama una volta `runWork(pkg, opId)`. H 743–843 rilegge ricevuta, modello, costo e sì, prepara il ritaglio, scrive durevolmente `editing, spent=true` **prima** di `editor.edit(call)`. È il punto dal quale il ponte presume una spesa possibile. Non è la prova di un addebito. |
| 9 · Prenotazione e invio | L'editor verifica il piano di quel lavoro, prepara una sola `ImageEditRequest`. Nell'ammissione P-33 prenota nel registro condiviso, poi segna la partenza all'ultimo controllo del trasporto (§ 5). Un solo invio, 120 s. Saldo anche in errore. Restituisce `AiAssistImageEditOutput` con byte, MIME, servizio, modello e classe di costo, senza testo facoltativo. |
| 10 · Consegna | H 845–940 elimina gli ingressi dopo la risposta, ricompone e ricodifica, pubblica con `host.publishResult`, tenta di salvare `done` con riferimento e scadenza, poi emette `delivering` e `done`. Su errore H 1016–1039,1064–1098 chiude, libera e pulisce. Il worker traduce `Success/Failure` in `Result.success()/failure()`, mai `retry()`. L'app copia e verifica, poi rilascia. |

**Limiti reali.** H 401–417, `B/AiAssistImageEdit.kt:157–175`. Sei accettazioni per app negli ultimi 60 s,
trenta nelle ultime 24 ore, modificabili per app col campo `perDay` positivo. Finestra mobile anche dopo riavvio,
mentre AI-06 segue il giorno civile. Anche un no dopo l'accettazione conta qui. Con una in corso c'è normalmente un
posto di attesa per app, due in tutto. Il controllo reale è sui lavori vivi, massimo due della stessa app e tre
complessivi, incluse le letture e le attese del sì. `takeSlot` non ricontrolla il singolo posto per app.
`askLoad` conta tutte le modifiche vive contro i limiti delle **nuove domande esterne**, due per app e quattro
totali (H 1244–1247, `B/AiAssistHost.kt:62–66,2501–2508`). L'ammissione foto non fa il controllo inverso sulle
chat già aperte. Non sottrarre posti alla .6d.

### L'immagine e la maschera

- Solo JPEG, PNG, WebP, HEIC o HEIF statici. Ingresso massimo 20 MiB, 50 milioni di pixel e 12.000 px per lato.
  Maschera facoltativa della galleria, PNG grigio o alfa a 8 bit, 4 MiB e 50 MP. Bianco da cambiare, soglia 128
  sull'alfa quando esiste. `brush`, `auto` o `mixed`. Coordinate della foto mostrata. Entro lo 0,5% delle proporzioni
  si ridimensiona. Tutta bianca equivale all'intera foto, vuota si ferma prima del sì.
- Il chiamante applica l'orientamento e ricodifica **sempre** senza GPS, EXIF o XMP, anche se la posizione nelle
  altre esportazioni è ammessa. Se non riesce, niente offerta. Verificare anche la maschera. In più R38 orienta
  JPEG e WebP, ricodifica i pixel prima del servizio e dopo la risposta. Non affidarsi al recupero di `irot` HEIC.
  Uscita SDR. `B/AiAssistImageEditImaging.kt:52–79,123–151,190–203,381–403` e H 943–1012.
- R38 ritaglia con margine del 25% per lato, almeno 256 px dove c'è spazio, adatta alle proporzioni dichiarate,
  riduce e ricompone col bordo sfumato di 4–24 px. Solo Gemini diretto `gemini-nano-banana-3` riceve anche il PNG
  nativo in R38 (`E/provider/ImageEditProvider.kt:43–46,161–176`). Ricomposizione anche lì. Per gli altri mandare
  il ritaglio con la consegna fissa «Cambia solo quello che chiede l'istruzione. Lascia il resto identico» seguita
  da `call.prompt`, che ha già il recinto per il testo non fidato. Mai ricostruire il messaggio da `call.instruction`.
- Scarto oltre il 2% nelle proporzioni della risposta mascherata, con possibile spesa. Con maschera si conserva la
  misura di lavoro fino a 16 MP, oltre si campiona per potenze di due già leggendo. Senza maschera vale la risposta
  decodificata. `same` dà PNG da PNG, altrimenti JPEG. Oltre 20 MiB si passa a JPEG 95, poi 85, 75 ed eventualmente
  si riduce ancora, `recompressed=true`. Solo nel PNG non ridotto si garantiscono i pixel originali fuori dal bordo.
  Non promettere il mantenimento dei byte JPEG o del gainmap.

## 4. Chi autorizza e quando

Il sì per app e foto precede sempre i casi sotto. Non riprodurre le regole H2 in un secondo contatore.
H 527–562 è più aggiornato del commento H 43–45.

| Richiesta dopo il consenso | MyCloud Gallery | Fluid Keyboard |
|---|---|---|
| Tocco, fidata, gratuita | Parte | Parte |
| Tocco, fidata, prezzo noto a pagamento | Sì ogni volta, A2 | Parte, H2 |
| Tocco, fidata, prezzo ignoto senza tetto in denaro | Sì ogni volta | H4 la prima volta per quel servizio e modello, poi parte |
| Prezzo ignoto con tetto in denaro applicabile | Blocco prima della lettura anche se già autorizzata | Stesso blocco |
| `untrusted` anche gratuita, origine in secondo piano o, in .27b, `touched` | Sì puntuale | Sì puntuale |
| Dalla quarta richiesta della tastiera in 5 minuti | Restano A2 e A3 | Sì puntuale finché la finestra non si libera |

- Vale il caso più restrittivo. Raffica calcolata dalle altre accettazioni della tastiera, escluse le annullate
  senza spesa. Solo `unknownPriceFirstTime=true` mostra «Il prezzo non è noto. Se consenti, da ora questo modello
  potrà partire senza chiedertelo e senza un limite di spesa. Puoi cambiare idea in App che usano PampAI».
  Tasti «Consenti per questo modello» e «Annulla». Un sì puntuale per raffica, origine o testo non fidato **non
  salva H4**, neppure con prezzo ignoto (`R38P35RevisioneTest.kt:185–226` nelle prove di B).
- Un'attesa cancellabile per coppia pacchetto e `opId`, gettone casuale monouso e scadenza monotona. Tenere solo
  in memoria i dati necessari al foglio. Attività interna non esportata, esclusa dai recenti, tocco coperto
  rifiutato, nessuna risposta da schermo bloccato. Una sola finestra visibile per volta, altre richieste
  raggiungibili dalla propria notifica. Il tempo della coda delle finestre rientra nei 120 s. Se l'apertura
  non è consentita o non arriva il segnale di visibilità, pubblicare una sola notifica per richiesta, canale
  dedicato, `PendingIntent` esplicito immutabile e distinto. Una rotazione riaggancia la stessa attesa.
  Indietro, rifiuto o rimozione dell'avviso quando è l'unico accesso chiudono con no. A revoca, timeout o morte
  ritirare avvisi e invalidare gettoni, anche all'avvio seguente. Un vecchio tocco non conferma un nuovo lavoro.
- `B/AiAssistImages.kt:376–395` e H 471–475,519. Implementare `AiAssistImageEditApprovals` su
  `assist_model_approvals`. La chiave R38 è `servizio|modello`, quindi usare etichette stabili «Gemini» e
  «OpenRouter» e l'ID intero del modello, separare al primo `|` e salvare con `service=foto/<provider.id>`.
  Nessun nome abbreviato come chiave. Tenere i sì di modelli diversi anche passando da A a B e tornando ad A.
- Isolare **anche le query e la riconciliazione** G2. `C/assist/transcribe/TranscribeWiring.kt:141–145,160–163`
  oggi chiama `clearOtherModels` e scorre tutti i sì, `TranscribeModelApprovals.kt:10–13` cancella per servizio,
  `TranscriptionSettings.kt:178–205` mostra tutti quelli con la revisione Notes. Filtrare il prefisso foto
  nelle letture e cancellazioni di gruppo, inclusi `deleteFor` e la pulizia delle revoche della trascrizione.
  Modificare il modello di dettatura non deve togliere H4. «Chiedi di nuovo» revoca solo la riga mostrata,
  confrontando anche `approvedAtMillis`. Nessun recupero automatico di un sì scaduto.
- Proteggere H4 col numero di revisione foto del § 6. Il callback `approve` non ha `opId` e l'engine ne assorbe
  l'errore. Salvare la decisione esplicita H4 con la revisione del foglio ancora vivo, **prima** di restituire
  vero da `confirm`. Il successivo `approve` riconosce in modo idempotente quella registrazione, senza ricreare
  un sì tolto nel frattempo. Se non si può registrarla non dare il via. Mai inferire il sì dalla spesa.

## 5. Modello, prezzo e contabilità

### Una scelta condivisa fra interfaccia e ospite

Salvare insieme servizio e ID in `C/settings/PampaiSettingsStore.kt:45–46,119–125,166,246`, con una revisione
incrementata nella stessa modifica. Nessuna chiave e nessun cambio delle preferenze di chat o voce.
Un risolutore unico legge scelta, catalogo locale, disponibilità della chiave verificata, fatturazione, regola
dei gratuiti, prezzo e limiti. `capabilities` è sincrona, usarvi uno stato locale coerente e già caricato.
Se incompleto o in errore dare `ready=false`. Nessun aggiornamento del catalogo, verifica di chiave o ricerca
di prezzi scatenati da scope, consenso o lavoro. L'aggiornamento esplicito è nelle impostazioni.

- Solo `ProviderFactory.build(provider, settings)` con le impostazioni correnti, `ready.catalogue.image` e
  `ready.provider as? ImageEditProvider`. `Kind` ha solo `CHAT/STT`. Nessuna dipendenza da `chatModel`, nessun
  `forVerification`, nessun client diretto. `E/provider/ProviderFactory.kt:106–132,158–206,361–393` filtra e
  ricontrolla selezione, chiave e listino. Scartare modello scomparso, catalogo mancante, sezione in attesa di
  rinnovo o ID ambiguo. Non cambiare servizio, usare un modello di riserva o far ripartire da sé.
- `E/provider/ModelCatalog.kt:57–59,93–108,150–165,197–216` e `OpenRouterProvider.kt:177–187,240–252`.
  Gemini deve offrire `generateContent`. OpenRouter deve leggere **e** emettere immagini raster. Passare
  `imageOnly` dal catalogo, politica dei dati e instradamento scelti (PA-19). R38 usa `images` per il solo
  contenuto immagine, `chat/completions` per testo e immagine. Niente download da URL suggeriti dal modello.
- `E/keys/AiModelStyle.kt:315–319,332–368` e `AiSettingsStore.kt:55`. Con `AiFreeOnly.cost(…, AiKeyUse.Image, …)`,
  Gemini `free` è indisponibile perché l'elenco esplicito è vuoto. `unknown`, `billing` e `billing_assumed`
  contano a pagamento, anche al primo uso. «Non lo so» resta tale. Groq non modifica foto. Per OpenRouter vale
  `AiFreeOnly.isFreeImage`, con `prompt, completion, request, image, image_output, image_token, web_search`
  presenti e **tutte** le voci a zero. Il suffisso `:free` da solo non basta. Prezzo mancante, variabile,
  negativo, non interpretabile o `openrouter/auto` non dimostrano gratuità.
- Con «Solo modelli gratuiti» attivo e nessuna scelta gratuita valida, dare `image_free_only` prima di aprire
  la foto e di usare la rete (E2). Non perdere la scelta salvata. Col filtro spento e nessun modello idoneo,
  `image_no_model`. Rispettare prima di tutto la prontezza generale, che può dare `not_ready`. Distinguere
  **chiave di costo presunto a pagamento** e **prezzo del modello ignoto**. Il primo criterio esclude i
  gratuiti, il secondo determina H4 e il rifiuto con tetto.
- Esporre `service, model, cost, nativeMask, longSide, inputLongSide, aspectRatios, perDay, spendingCapActive`
  da un profilo del modello. Usare misure e proporzioni documentate quando disponibili, evitare opzioni
  non supportate, lasciare `size` assente se non accettata. I valori di serie R38 (2048 px, proporzioni
  libere) non provano le capacità del servizio. Listino per modifica datato in `CostTable` con ID esatto,
  risoluzione e fonte, separato dai token della chat. `free` solo se dimostrato, `paid` per una stima difendibile,
  `unknown` negli altri casi. Su OpenRouter distinguere l'ultimo costo osservato dello stesso modello, se
  disponibile, da una tariffa garantita. Un costo variabile resta ignoto ai fini dei tetti. Mai stimare da byte.

**Legare la scelta al lavoro.** Al primo `put(accepted)` fissare sotto la chiave della ricevuta un piano
immutabile in memoria con pacchetto, ID esatto, revisione scelta e chiave, fatturazione, classe e stima mostrate,
condizioni di invio e revisione del consenso. Escludere credenziali e contenuti. Rimuovere il piano a
ogni esito o ritiro. Se il foglio ricevuto non
corrisponde, fermarsi. Verificare di nuovo al sì, a `put(editing)` contro servizio, modello e costo che H scrive,
nell'editor per `(caller.packageName, call.opId)` e in ammissione. Mai una variabile «ultima richiesta».
Scelta o consenso cambiati invalidano i lavori precedenti anche dopo un ritorno alla scelta iniziale. Il cambio
in coda richiede un nuovo gesto. R38 non porta l'identità completa dall'ammissione all'invio (§ 8). Rifiutare
se non si può dimostrare la corrispondenza. Il controllo finale sulle revisioni proprie di PampAI e il segno
di partenza vanno serializzati con revoche e cambi, senza trattenere blocchi su HTTP.

### Un solo tentativo sul registro delle chat

1. **Prima della lettura** distinguere i tetti. AI-06 è il totale giornaliero delle **richieste** con giorno e
   fuso locali, compresa una richiesta per modifica inviata. Non attiva `spendingCapActive`. A5 è il limite
   separato di accettazioni per app. I tetti di Notes per cartella e lavoro non si applicano. Leggere i
   `BudgetCap` globali applicabili della finestra corrente, esclusi quelli solo per la ricerca in sottofondo.
   Con tetto monetario e `unknown` dare `price_unknown_with_cap` prima della foto, anche con H4. Con limite
   finito in token o denaro e senza massimi affidabili rifiutare già qui, spiegandolo in PampAI. Finestra
   configurata ma scaduta, dati incerti o budget indisponibile non autorizzano. Controllo preliminare soltanto,
   l'ammissione definitiva resta atomica.
2. **Nel worker**, alla chiamata P-33, aggiungere a `C/runtime/RuntimeBudgetCoordinator.kt` una via dedicata
   per le foto riusando esecuzione interattiva, priorità, `reserveGuard`, `BudgetLedger` e quota condivisa del
   servizio. `origin=background` riguarda il sì. Il lavoro rimane interattivo. Niente `jobId` di
   ricerca. A `fe82200b` vedere 62–84,103–123,300–401 e `BudgetLedger.kt:19,44–54`. Installare **un solo**
   `ProviderAttemptLifecycle` via `ProviderExecutionContext`, senza sommarlo a `foreground` con un altro adattatore.
   Non usare `foregroundSpeech`. Il controllo chat in `C/runtime/FreeOnly.kt:59–72,171–176,193–204` considera
   solo OpenRouter e il catalogo chat, il suo involucro perde l'interfaccia immagini. Usare la regola immagini.
3. **`beforeAttempt`** esige `kind=IMAGE_EDIT`, unico candidato, modello e servizio attesi, zero strumenti o web,
   dati pronti e piano ancora valido. Dentro la guardia giornaliera, un'unica transazione Room collega la
   ricevuta viva alla prenotazione `ledger.reserve`. Usare per il registro un ID stabile `foto/<key>` dall'impronta
   R38, associato a un solo `attemptId` fisico di P-33 nella ricevuta. `aria_attempts.attemptId` è già primario.
   Rifiutare il secondo tentativo prima della rete anche se il primo è incerto. Nessun nuovo addebito quando
   scade la ricevuta e il registro conosce ancora l'operazione. Niente prenotazioni al consenso o in coda.
   Conservare la quota `<PROVIDER.name>/configured-account`. Su rifiuto propagare l'attesa della .6d,
   senza avviare un altro servizio.
4. **Il limite reale della R38.** `E/provider/ProviderAttemptLifecycle.kt:276–304` dà `maxOutputTokens=null`.
   La politica corrente nega massimi non provati e `TariffValidator.Deny` non certifica un listino.
   `BudgetLedger` consente il solo limite richieste con massimi nulli, mentre con tetti di token o denaro chiede
   limiti affidabili e, per i soldi, una tariffa valida comprensiva di tutti i costi. Mai passare zeri inventati,
   usare una stima come massimo, rimuovere un tetto o arrotondare per difetto. Finché mancano queste prove,
   una modifica soggetta a tali tetti resta bloccata. Non aggiungere un finto tetto in dollari all'interfaccia.
5. **`ProviderTransportStart`** prima di HTTP controlla che il lavoro sia ancora attivo e il tentativo sia quello
   prenotato. Scrive in modo sincrono il segno «invio possibile» una volta sola. Fallimento locale chiude
   l'invio. Il trasporto ricontrolla anche le revisioni dell'engine (`E/provider/ProviderAttemptLifecycle.kt:181–199`,
   `E/net/AiHttp.kt:268–287`). `E/provider/ImageEditProvider.kt:28–82,124–151` esegue un invio e raccoglie i
   consumi anche con errori. Nessun secondo POST per cambiare un parametro, superare un 429 o riparare una risposta.
6. **`afterAttempt`** in `NonCancellable`, su IO. Saldo per ID stabile, inserimento di un solo `usage_events`
   e segno di contabilizzazione nella stessa transazione Room. Scrivere il ritardo 429 condiviso come in .6d
   (`RuntimeBudgetCoordinator.kt:378–401`), usare `retryAfterMillis` quando disponibile. Con certezza
   `NOT_DISPATCHED` e nessun importo osservato liberare la prenotazione, zero consumi. Coprire il caso in cui
   `beforeAttempt` fallisce dopo il commit con `releaseIfReserved` dell'esecuzione esatta, perché chi fallisce
   prima di entrare nella lista degli osservatori non riceve il saldo (`ProviderAttemptLifecycle.kt:307–335`).
   Una risposta o un invio possibile consumano una richiesta, anche se il modello rifiuta, il ritaglio non combacia,
   il chiamante annulla o il file non si salva. `MAY_HAVE_DISPATCHED` conserva il rischio. Su errore del saldo
   lasciare il tentativo da riconciliare, mai un nuovo invio.
7. **Numeri.** `kind=IMAGE_EDIT`, `callerApp` dal sistema, servizio e modello validati, data, durata, token e
   limiti se presenti, `conversationId=null`, categoria d'errore fissa. `usage.costUsd` finito e non negativo
   prevale, anche su Gemini. Altrimenti zero solo per gratuità provata, stima separata se attendibile o valore
   nullo e «Costo non noto». Per un'interruzione senza risposta «Addebito da verificare». Nessuna conversione
   implicita nei soldi del registro se manca la valuta certificata. Conservare i limiti riservati in caso di
   dubbio. Un callback ripetuto trova già saldo e segno. Azzerare i consumi non azzera tetti, ricevute o segni.
8. **Errori.** Intercettare `ProviderAdmissionDenied` e `ProviderObserverFailure` prima di `CancellationException`,
   rilanciare la cancellazione reale. Tradurre in `AiAssistException` con soli codici e motivi ammessi.
   `BLOCKED → image_refused`, testo solo, dati illeggibili o URL senza byte → `image_no_result`, 401 →
   `not_ready`, 429 o limite → `limit_reached`, altri errori di rete → `failed` o `timeout`. Conservare
   `image_free_only`, `image_no_model` e, per un cambio effettivo, `failed/model_changed`.
   Mai usare `providerMessage`, `Throwable.message` o il testo del modello.

## 6. Room v18 e recupero

**Serve la v18.** In `C/db/PampaiDatabase.kt:145–165,438–455,524–582`, lo schema esportato v17
(39 tabelle, `identityHash 775e29359675037ddfb821a7cba9a3af`) non conserva l'equivalente di
`B/AiAssistImageEdit.kt:659–700`. L'indice contiene solo file già pubblicati. Non distingue un lavoro
annullato prima dell'accettazione da uno interrotto dopo la partenza. `dictation_receipts` non ha né stato
intermedio né risultato. Le tabelle audio hanno altre scadenze. Una mappa o WorkManager non garantiscono
la scrittura prima della rete.

**Schema proposto, solo aggiunte.** `C/db/ModificheFoto.kt` per entità e DAO, `PAMPAI_DB_VERSION=18` e
`AutoMigration(from=17, to=18)`. Nomi delle colonne allineati ai tipi del ponte dove esistono. Nelle righe
seguenti `T` è TEXT NOT NULL DEFAULT '', `I` è INTEGER NOT NULL DEFAULT 0 (booleani 0/1 e tempi Long in ms),
`T?` e `I?` ammettono NULL con DEFAULT NULL. Indicare il valore di serie in `@ColumnInfo`. Scrivere sempre
i valori reali e rifiutare chiavi vuote. Nessuna foto, istruzione, frase, URI o copia del corpo JSON.

| Tabella | Colonne esatte e vincoli |
|---|---|
| `assist_image_edit_receipts`, campi del ponte | `key T PRIMARY KEY, packageName T, opId T, atMillis I, state T, accepted I, spent I, outcome T?, reason T?, retryAfterMillis I?, resultId T?, expiresAtMillis I?, service T?, model T?, cost T?, mask T?, recompressed I, mime T?, width I?, height I?, sourceKey T?, released I` |
| Stessa tabella, campi di PampAI | `consentRevision I, attemptId T?, dispatchAtMillis I?, accounted I`. Indice unico `(packageName,opId)`, indici `(atMillis)` e `(packageName,sourceKey,atMillis)`. `key` è quella passata dal ponte, `receiptKey` è interna. `mask` è solo il modo. |
| `assist_image_edit_policy` | `packageName T PRIMARY KEY, perDay INTEGER NOT NULL DEFAULT 30, consentRevision I, revoking I`. Una riga per app su primo uso. Permessi sempre nel deposito P-31c. Qui solo limite, versione e revoca da terminare dopo caduta. |
| `usage_events` | Aggiungere solo `costSource T?`. NULL conserva il trattamento preesistente. Per le foto `dichiarato`, `stimato`, `gratuito`, `ignoto` o `incerto`. L'importo in USD usa `costUsd` esistente. Propagare `costSource` anche in `UsageEvent` e `UsageRepository.toModel()`. |

- `get/put/all/removeBefore` bloccanti su IO. Scrittura condizionale e durevole prima di tornare. Aggiornare
  solo i campi del ponte al suo `put`. Mai far arretrare uno stato finale, azzerare `spent`, `released` o
  sovrascrivere un annullamento anticipato, né perdere il legame col tentativo. Un errore di lettura non
  è un via libera. H 251 e 546 trasforma un errore di `all()` in lista vuota. Se la lettura fallisce, il
  deposito segna la verifica come fallita e rifiuta l'accettazione o l'invio, fino a una riconciliazione
  completa. La quarta modifica non può passare senza conferma per un errore di Room.
- All'avvio riconciliare le operazioni del processo precedente prima di ammetterne altre, in modo idempotente.
  `accepted/scheduled` senza invio → `interrupted` senza spesa. `editing` → `interrupted, spent=true` come
  in H 153–164. Se l'operazione non ha prenotazione non scrivere consumi. Se ha riserva e manca il segno
  durevole di partenza, liberarla. Se il segno esiste senza saldo, chiudere una sola volta come invio possibile
  e costo incerto. Se già saldata non ricalcolare. Gestire la cancellazione fra segno e HTTP col saldo di R38
  quando c'è. Mai ricreare una richiesta dalla ricevuta. Nessun `Result.retry()`, nemmeno al riavvio del worker.
- Dopo `done` valido conservare la copia fino al termine originale. Se il processo muore fra pubblicazione e
  scrittura finale, non dedurre `done` dalla sola presenza del file. Riconciliare solo associazioni provate,
  ritirare le voci senza ricevuta valida tramite registro e segnalare l'interruzione con possibile spesa (§ 8).
  Con indice illeggibile non cancellare alla cieca e non esporre risultati non verificati.
- Revoca e «Dimentica» alzano la revisione foto, scrivono `revoking=1` e tolgono H4 sotto transazione, chiudono
  le attese, passano da `host.setNeedConsent`, `setAppConsent` o `forget` e ritirano permessi e copie anche
  dei lavori già finiti. Azzerare il segno solo dopo la pulizia verificata. Se la revoca è incompleta all'avvio,
  bloccare la consegna e ogni invio interessato e finire il ritiro prima di accettare un nuovo sì. Invalidare il
  bisogno foto se il vecchio permesso fosse ancora leggibile. Nessun rimborso implicito. Una revoca di sole
  foto non tocca audio, chat o altri permessi. Ripulire le ricevute oltre 24 ore dopo la riconciliazione, anche
  con l'app inattiva al primo risveglio utile. Conservare nel registro condiviso solo la normale contabilità.
- Esportare `core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/18.json`. Attese
  41 tabelle. Nessun cambiamento a `17.json`. Aggiornare `MigrationsTest.kt:22–34` e l'asserzione sull'apertura
  corrente in `Migration16To17Test.kt:51–56` mantenendo la prova mirata a 17 e la sua copia a 16.
  Come in `Migration16To17Test.kt:22–96` provare sia `MigrationTestHelper` sia l'apertura reale da v17
  (`C/di/DatabaseModule.kt:121,178–196,235–244`). Controllare `pampai.db.v17-backup` in sola lettura,
  versione 17, dati anche dal WAL, nessuna colonna v18. Sul nuovo archivio verificare vecchie righe, indici,
  integrità, chiavi esterne e valori di serie. Provare seconda apertura e errore di copia distinguendo una
  copia verificata da una grezza o fallita secondo PA-25. Non alterare la via di recupero. PA-14, un solo
  ramo sullo schema. La .27b prenderà il successivo per `touched`.

## 7. Durata, annullamento e riservatezza

| Momento | Se si annulla, si perde l'app o muore PampAI |
|---|---|
| Prima di `accepted` | Chiudere le offerte non prese. `cancelImageEdit` anticipato lascia una ricevuta `accepted=false, spent=false` che prevale sull'arrivo tardivo. Se è caduta la connessione chiedere lo stato con lo stesso ID prima di concludere che nulla è partito. |
| Lettura, sì, coda o `scheduled` | Annullare toglie attesa, notifica, temporanei e prenotazione di spazio, libera il posto, nessuna rete. Se muore PampAI si applica § 6. Se muore il chiamante, H 1239–1242 stacca solo il canale. Una sorgente non ancora copiata può interrompersi e dare `file_unreadable`. Con la copia pronta si prosegue, sempre rispettando il sì. |
| `editing` e composizione | Fermare la coroutine e il trasporto, nessun invio sostitutivo. Il confine economico è quello del § 5. Con Gallery chiusa il worker può finire. Con PampAI interrotta o worker rilanciato si conserva il rischio, si libera il posto e si consulta lo stato. |
| `done` e lettura | `imageEditStatus(opId)` ridà il permesso al proprietario per la parte restante dell'ora anche dopo riavvio. Dopo copia riuscita `releaseImageEdit`, ripetibile. `result_release` ritira il file, `image_edit_release` chiude anche l'operazione. Un annullamento tardivo elimina la copia e mantiene il consumo. |
| Revoca in qualunque fase | Blocco dell'app → `not_authorized`, solo foto → `consent_required` durante il lavoro. Nessun risultato dopo la revoca, nemmeno rinnovando il sì. Una copia già letta dall'app non può essere richiamata. |

- H 1111–1247 e `B/AiAssistHost.kt:370–391,482–517` per stato e revoche. Non confondere la chiusura del
  flusso di osservazione con l'annullamento. I file in ingresso spariscono a ogni esito e all'avvio dopo caduta.
  Verificare anche la cancellazione fisica, non basta l'evento `image deleted`.
- `B/AiAssistResults.kt:123–146,435–462,714–760,847–939,976–1015,1196–1229,1253–1276`.
  Solo `noBackupFilesDir/results/edit/`, nome casuale, voce `edit`, modo `ttl`. Un'ora dalla pubblicazione,
  mai prolungata dalla lettura. 64 voci e 200 MiB per app, 512 MiB totali, incluse le riserve. Si possono
  sacrificare miniature e immagini trovate, mai copie modificate o trascrizioni vive. Alla scadenza impedire nuove
  aperture anche se il timer è andato perso. Rimuovere alla prima pulizia utile, all'avvio e con `registry.sweep()`
  nel giro periodico già installato. Una sola pulizia iniziale. Mai svuotare `results` o `in` durante un lavoro vivo.
- Permesso di **sola lettura** sul singolo URI al pacchetto del sistema, secondo controllo UID su apertura,
  metadati e rinnovo. Un'altra app, anche firmata uguale, non legge né rilascia il risultato altrui. Provare
  anche UID cambiato dopo reinstallazione. `AiAssistResultReader(context, hostPackage).copyTo` controlla
  autorità, dimensione e SHA-256 prima di sostituire la copia locale (`B/AiAssistResultReader.kt:62–108,141–164`).
  Se la lettura si interrompe o l'impronta non torna, scartare il parziale e rileggere, senza rifare la modifica.
- A4, PA-15 e PA-21. Nessun passaggio da `AssistExecutor`, cronologia, indicizzazione, memoria, dopo-turno,
  strumenti, posizione o allegati di una chat. Nessun byte nei Bundle. Nessun contenuto, URI, gettone,
  identificativo di operazione, impronta, chiave o risposta grezza nei log, diagnostica, notifiche, `toString`
  o report. Non salvare richieste nel lavoro Android, nelle preferenze o nello stato ripristinabile delle
  attività. La sola eccezione a «nessuna storia» sono i dati tecnici e i consumi numerici indicati sopra.
  PA-03 e `strictToolExecution` restano invariati sui percorsi che hanno strumenti.

## 8. Richieste da passare all'engine

Testo per l'orchestratore. Nessun nuovo protocollo o duplicato dell'ospite in PampAI. Chiedere prove mirate
sulla R38 e un aggiornamento compatibile dove necessario (PA-01). Sono differenze lette nel codice, da
riprodurre prima di dichiarare un difetto osservato.

1. **Spesa e modello.** «Fornite un passaggio prima di `editing` con `opId`, identità e revisione della scelta
   accettata, costo e possibilità di rifiutare con codice e `spent=false`. Conservate la stessa identità in
   `edit(call)`. Provate due modelli a pagamento dello stesso servizio, cambio di prezzo e tetto esaurito
   durante la coda». H 597–598,799–854 assimila ignoto e pagato, confronta solo alcuni cambi e scrive `spent`
   prima dell'adattatore. `capabilities` non riceve l'ID del lavoro e `call` non contiene il modello.
   La protezione locale del § 5 evita l'invio, ma un veto tardivo può ancora apparire come spesa possibile
   o `failed` generico. Non falsificare la ricevuta per correggere la frase.
2. **Risultato durevole.** «Prima di annunciare `done` garantite l'abbinamento fra voce e ricevuta oppure un
   recupero dimostrabile per operazione. Provate scrittura dell'indice o della ricevuta fallita, caduta fra
   le due e revoca concorrente». `B/AiAssistResults.kt:598–605,633–651` può pubblicare solo in memoria.
   H 870–938 ignora l'errore del `put` finale e H 1140–1157 ridà la copia dalla ricevuta. La normale
   riconsegna non copre queste finestre. Se manca la prova, dichiarare il limite, mai pagare per ricostruire.
3. **Maschera e origine.** «Rifiutate una maschera presente ma non decodificabile già nel messaggio, senza
   trattarla come assente. Esponete la maschera solo a Gallery e respingetela dalla tastiera. Rendete esplicita
   l'origine nel client della tastiera». `B/AiAssistImageEditWire.kt:45–57,71–108,153` e H 239–248 accettano
   una maschera da entrambe le app. Un descrittore malformato può diventare null. Il client scrive sempre
   `origin`, predefinito `Foreground` (`AiAssistImageEdit.kt:274–282`). Solo se assente sul filo la tastiera
   è trattata in secondo piano. Le app devono validare origine e selezione prima di offrire il file.
4. **Coda e memoria.** «Verificate il caso di due modifiche di Gallery dietro una della tastiera, il conteggio
   delle attese nei limiti delle domande, una lettura che resta bloccata e la liberazione dei dati a fine lavoro».
   H 401–424,435–439,634–663,701–718,1244–1247 usa una lettura bloccante e pota su accessi successivi.
   Il minuto di `KeepMillis` non è un timer che azzera l'istruzione. Chiedere rilascio del contenuto a fine
   lavoro e termine effettivo anche con una sorgente ferma. Non promettere un limite di memoria misurato.
5. **Servizi e banco.** Chiedere profili verificati per dimensioni, proporzioni, maschera nativa e costi
   massimi, compresa l'eventuale opzione per fissare le proporzioni via P-33. `ImageEditRequest` offre
   `size` ma nessun parametro per il rapporto dei lati. Chiedere inoltre un chiamante Android P-32 firmato,
   con identità ammessa e destinazione bloccata alla prova. In R38 ho trovato il banco JVM
   `R38P32Kit.kt:191–209,235–275` con lavoro finto, non un APK P-32 già pronto per questa verifica.

**Linea di sicurezza.** Se una prova trova invio senza autorizzazione, maschera persa e foto intera partita,
secondo addebito, accesso altrui o revoca inefficace, non attivare il percorso coinvolto. Consegnare il resto
con la prova rossa e la richiesta puntuale. Un limite della frase economica non autorizza mai a saltare la guardia.

## 9. Tappe consegnabili e prove

Prove rosse prima del comportamento che proteggono. Ogni tappa si compila e si verifica da sola sulla precedente.
Un solo proprietario alla volta per schema, manifest, grafo, budget, consumi e navigazione. I nomi fra apici
in questa sezione sono metodi `@Test` proposti, sotto 50 caratteri. Usare orologio virtuale, Room vera su
Robolectric, sorgenti e servizi finti. `core-assistant/build.gradle:56–57,90–100` offre già WorkManager di
prova e le fixture del ponte. `FakeAiAssistImageEditor` è in `testing/AiAssistHostFixtures.kt:86–106`.
`R38P32Kit` è interno ai test dell'engine, usarlo come esempio. In PampAI esercitare il ponte pubblico
con `PampaiAssistHostTest.kt:69` in `app/src/test` come modello per `provider.call`. Gli adattatori finti
non devono simulare il risultato della verifica che si intende provare.

### Pacchetto 1 · Il percorso completo sul banco

**Tappa 1 — Ricevute e pulizia.** File del § 6, `C/assist/foto/RicevuteFoto.kt`, `RegoleFoto.kt`,
`PampaiResultIndex.kt` e prove in `C/test/db` e `C/test/assist/foto`. Migrazione e recupero, senza offrire
la capacità. In `Migration17To18Test`, `v17ConCopiaEVecchiDati`, `schema18SoloAggiunte`,
`catenaDa7ConRamiEAllegati` e `copiaFallitaNonDiventaValida`. Seminare chat ad albero, allegato, ricordo,
chiave palesemente finta, dati e saldo Notes, consenso G2, ricevuta dettatura e consumi v17.
`tuttiICampiDellaRicevuta`, `riavvioNonCancellaLeCopieVive`, `revocaIncompletaAlRiavvio`,
`indiceIlleggibileNonSvuotaIFile`, `ricevutaFinaleNonTornaIndietro`.

**Tappa 2 — Selezione, trasporto e soldi.** `C/assist/foto/ModelliFoto.kt`, `ModificaFotoPampai.kt`,
`C/settings/PampaiSettingsStore.kt`, `C/runtime/RuntimeBudgetCoordinator.kt`, `C/usage/UsageRepository.kt`,
DAO del § 6. Adattatore con ammissione vera e risposte simulate, senza schermate. Prove P-33 1–6 e
Allegato A 10–14, 37–39, 42 con cataloghi e risposte inventati nel formato dei due servizi, inclusi entrambi
gli indirizzi OpenRouter. Contare le chiamate sul trasporto, anche per 401, 429, blocco e solo testo.
`geminiEOpenRouterUnaChiamata`, `soloGratisZeroReteEZeroLetture`, `prezziMancantiMaiGratis`,
`quattroStatiGeminiECambioChiave`, `tettoEPrezzoIgnotoPrimaDelFile`, `nuovoModelloDopoIlSiNonParte`,
`tettoTokenSenzaMassimoFerma`, `chatEFotoUltimaRichiesta`, `cambioGiornoDuranteLaCoda`,
`errore429CondivisoSenzaRinvio`, `saldoRipetutoUnConsumo`, `annulloFraRiservaEInvio`,
`rispostaPersaCostoIncerto`, `nessunContenutoNeiRegistri`.

**Tappa 3 — Ospite e worker.** `C/assist/foto/OspiteFoto.kt`, `LavoroFoto.kt`, `ConfermeFoto.kt`,
`ApprovazioniFoto.kt`, `C/assist/PampaiAssistHosting.kt`, depositi e riconciliazione .5 del § 4.
Montare con dipendenze di prova e presentatore finto. Verificare P-31a 1, 3–5f, 8–12 e Allegato A 1–9,
15–36, 40–41, 43–50. `protocolloVecchioNessunaOfferta`, `soloAppAutorizzate`,
`appDiProvaSoloConOspiteDiProva`, `stessoIdDueAppSeparate`, `doppioneSimultaneoUnSoloInvio`,
`annulloPrimaEDopoAccettazione`, `annulloDuranteInvioEConsegna`, `limitiSeiTrentaECodaPiena`,
`atteseContanoPerLeDomandeEsterne`, `tuboRottoPesoMimePixelEProprietario`,
`sorgenteProtettaSenzaUri`, `quotaFinitaOLavoroTardivo`, `workerRilanciatoPrimaEDuranteInvio`,
`morteFraIndiceERicevuta`, `statoDopoRiavvioNonRipaga`, `riletturaImprontaERilascioDoppio`,
`altroUidNegatoAncheConIlGettone`, `scadeDopoUnOraSenzaRinnovo`, `spazioEsauritoSalvaLeCopieVive`,
`temporaneiVuotiPerOgniEsito`, `nessunByteNelPonte`, `nessunaStoriaAncheInErrore`.
Controllare anche rifiuto della settima, tetto cambiato, concorrenza per l'ultimo posto e persistenza al riavvio.

**Taglio fra i pacchetti.** Con le tre tappe verdi si può consegnare la parte interna. Nessun tasto morto,
nessuna capacità nelle build distribuite, nessuna spesa reale. Conservare tutti i casi del § 10 come condizione
per completare la .27a.

### Pacchetto 2 · I sì, le impostazioni e le app

**Tappa 4 — Fogli e avvisi.** `A/assist/AssistGateActivity.kt`, nuova `ConfermaFotoActivity.kt`,
`AvvisiFoto.kt`, `A/assist/AssistHostSource.kt`, `A/PampaiApplication.kt`, `app/src/main/AndroidManifest.xml`,
`C/assist/AssistRevocationCoordinator.kt`. Collegare §§ 1 e 4 con il design Fluid, parole italiane (PA-08),
notifica di riserva e revoca. `primoFoglioAppEFoto`, `noRicordatoEIndietroNeutro`,
`dueFogliNonSiScambianoIlSi`, `rotazioneEToccoVecchio`, `notificaPrivataSenzaPagamento`,
`notificheNegateNessunaSpesa`, `revocaDuranteOgniFase`, `quartaInCinqueMinutiChiede`,
`erroreLetturaNonSaltaLaRaffica`,
`prezzoIgnotoSoloPrimaVolta`, `siPuntualeNonSalvaH4`, `origineAssenteChiedeAllaTastiera`,
`cambioVoceNonCancellaH4`, `revocaFotoNonToccaNotes`, `treChatSessioneEFotoIndipendenti`.

**Tappa 5 — Pagine e integrazione.** `F/settings/SettingsRoute.kt`, `SettingsDirectory.kt`,
`AssistantSettingsItems.kt`, `AssistantSettingsViewModel.kt`, nuova `ModelliFoto.kt`,
`F/assist/AssistAppsRoute.kt` e `AssistAppsViewModel.kt`, `F/usage/UsageRoute.kt`,
`UsageViewModel.kt` e `UsageAmounts.kt`. Riga nel gruppo «Configurazione» di «Modelli» anche senza chiavi,
ricerca delle impostazioni e selettore Fluid con solo gli idonei. Riusare «Chiavi e privacy» e completare
`feature-assistant/src/main/res/values/strings.xml:81–90`. Oggi `billing_detail` parla solo di trascrizione.
Aggiungere «Per modificare foto con Gemini serve la fatturazione. Se non hai risposto o hai scelto
“Non lo so”, PampAI considera le modifiche a pagamento». Usare le stesse
componenti, colori, spazi e larghezza di lettura dell'app. Abilitare il collegamento nel grafo solo con
tutti i pezzi presenti. `sceltaFotoRestaDopoRiavvio`, `nessunGratuitoSpiegaLaScelta`,
`tettoPerAppModificabile`, `revocaDelSoloModelloMostrato`, `stimaNonDiventaAddebito`,
`importoIgnotoNonMostraZero`, `consumiFotoPerAppEServizio`, `telefonoTabletETestoGrande`,
`avvioLentoNessunSiInventato`. Verificare semantica, ordine del fuoco, caratteri al 200% e tema chiaro e scuro.

**Tappa 6 — Variante di prova e consegna.** `app/src/diProva/…/prova/CopioneAi.kt:96–110`,
`ScriptedProvider.kt:155–166,213–224` e se attivo `app/src/debug/…/debug/FaultyProvider.kt:29–35`.
I decoratori `ChatProvider by real` nascondono `ImageEditProvider`. Far supportare al copione catalogo immagini,
modifica deterministica, attese, rifiuto ed errore con attivazione esplicita delle stesse fasi di ammissione,
partenza e saldo finti. Mai delegare una foto di prova alla rete. `copioneFotoNonChiamaIlVero`,
`copioneAttraversaIlBudget`, `workerParteConGrafoFreddo`, `nessunaNotificaDopoRiavvio`. Conservare attivi
i limiti di `ProvaWrites`. Seguire § 10 prima di dichiarare completa la tappa.

## 10. Collaudo e condizioni d'uscita

### Banco senza chiavi

La matrice completa le tappe 3–6. Copre **tutte le prove P-32 § 11** sul percorso PampAI. Iniettare una
risposta a colore noto, il tempo e il trasporto. Contare letture, invii fisici, riserve, saldi, righe e permessi.
Non basta verificare che un metodo sia stato chiamato. Le prove R38 sono riferimenti per il comportamento.

| P-32 | Metodo o metodi | Risultato da dimostrare |
|---|---|---|
| 1–2 | `mascheraInScalaOProporzioniErrate`, `mascheraVuotaOPiena` | Ridimensionamento proporzionale, `mask_size` o `mask_empty` con zero invii, tutta bianca come senza maschera. |
| 3–5 | `pixelPngFuoriDalBordoIdentici`, `risposta1024TornaAllaMisuraDiLavoro`, `soloRitaglioConMargine` | Confrontare i pixel dentro e fuori dal bordo, misura finale e dimensioni effettivamente inviate per una selezione piccola. |
| 6–7 | `rispostaDisallineataGiaInviata`, `mascheraNativaERicomposizione` | `image_no_result/misaligned` con `spent=true`, un solo consumo. Solo il modello nativo riceve la maschera e anche lì si ricompone. |
| 8 e 15 | `orientamentoSeiComeFotoDritta`, `nienteGpsExifXmpInEntrambeLeDirezioni` | Stessa zona per JPEG già ruotato ed EXIF 6. Ispezionare i byte ricodificati in uscita verso il finto e quelli della copia. |
| 9–10 | `tastieraSiNotesNo`, `galleriaPrimoSiPoiSoloSeServe` | Primo foglio unico, seconda gratuita fidata senza conferma, pagata o ignota sempre confermata in Gallery. Tastiera diretta con H2 e H4 anche al riavvio. |
| 11 | `siDopo90Secondi`, `secondaConSiDopo50Secondi`, `secondaGiaConfermataInCoda50Secondi` | Tre esiti riusciti. Usare una sorgente che scade davvero a 60 s. Nella seconda prova ritardare il sì mentre la prima lavora. Nella terza il sì è immediato e poi si aspetta il posto. La prova R38 211–231 fa quest'ultima variante. |
| 12–13 | `nonFidataGratisNoSenzaSpesa`, `tastieraLavoraMentreGalleryAspetta` | Evento di conferma anche gratuita, no → `cancelled, spent=false`, nessuna rete. In parallelo la tastiera già autorizzata conclude prima del sì di Gallery. |
| 14 | `jpeg50MpConMaschera`, `pngOltre20MiBEsceJpeg` | Esercitare anche il limite reale con codec Android. JPEG ridotto entro il limite, PNG troppo pesante → JPEG e `recompressed=true`, nessun secondo invio. |
| 16 | `galleriaMuoreERiprendeEntroUnOra` | Dopo la partenza muore il chiamante, il worker conclude. Nuovo client e permesso, copia identica, scadenza invariata, una sola chiamata. |

Riferimenti in `B` sotto `src/test`, `R38P32ImageEditTest.kt:55–285,285–505,516–640,642–817`,
`R38P32RevisioneTest.kt:39–159` e `R38P32CompatTest.kt:38–109`. A 625–638 il JPEG è 800×600 e il limite
del PNG è abbassato a 60.000 byte. `R38P32Kit.kt:108–188,191–209` usa codec e lavoro finti.
In `E/provider` sotto `src/test` vedere anche `R38P33ImageModelsTest.kt:28–208`. Provare le regressioni
della .6d (`ParallelRuntimeTest`, `SharedCooldownTest`, `ReplyInboxTest`, `SpendCapTest`), Notes, import,
dettatura, `FreeOnlyTest`, `DataStartupWiringTest`, `PromptTokenBudgetTest` e gli argomenti stretti invariati.

### Tab S9 e spesa minima

- Solo nella finestra concordata dall'orchestratore con l'engine, copione, hash degli APK, ripristino e
  regole del brief comune. `--user 0`, dati inventati, app di sviluppo firmate. **Mai aprire, interrogare,
  aggiornare o toccare `dev.pampa.pampai`**, nemmeno per confronto. Usare solo `dev.pampa.pampai.debug`
  con variante `prova` R8 (`app/build.gradle:95–109,139–146`). Il client di sviluppo di serie prova anche
  il pacchetto vero (`B/AiAssistClient.kt:61–75,1317–1329`). Esigere nella build di prova del chiamante
  `hostPackage = "dev.pampa.pampai.debug"` e `devHostPackage = null`. Verificare anche la destinazione
  di «Apri PampAI». Se manca il pacchetto di prova, fermarsi. PA-17, PA-18, PA-23 e PA-24.
- **A costo zero** con client di prova dell'engine idoneo oppure Gallery di sviluppo e copione. Provare prima
  il blocco gratuito, primo sì, no, annullamento, passaggio di app, notifica e rotazione, stato dopo morte
  dei due processi separatamente, rilascio, revoca e altra app che tenta apertura, lettura dei metadati e
  rilascio con il riferimento di prova. Registrare esiti e contatori senza URI. Controllare TalkBack reale,
  focus, schermo bloccato senza dati, avvisi contemporanei delle chat e permessi effettivi. Provare Android
  29–30 sul banco per il ramo del primo piano precedente ad Android 12.
- **Memoria e foto grandi senza spesa.** JPEG sintetico 8.000×6.250 entro 20 MiB e maschera entro 4 MiB,
  prova distinta con PNG ad alta entropia in ricomposizione. Usare il codec Android, misurare picco di memoria
  Java e nativa, tempi, dimensioni e pulizia anche con le chat attive. Con un esaurimento di memoria verificare
  l'errore pulito e in quale fase è avvenuto. Vedere `docs/riferimento/moduli/ai-bridge.md:1591–1628`.
- **Un solo invio pagato** dopo l'approvazione esplicita di Alessio, con la **build di sviluppo di MyCloud
  Gallery** e il copione spento. Un'immagine quadrata inventata, una zona col pennello, istruzione breve,
  Gemini diretto `gemini-3.1-flash-lite-image` a 1K se presente e verificato. Controllare consenso, costo,
  copia, zona esterna, rilascio e singolo consumo. Secondo il [listino Google, tariffa standard](https://aistudio.google.com/docs/pricing#gemini-3.1-flash-lite-image)
  consultato il 16/12/2026, 0,0336 USD per l'immagine in uscita, più 0,25 USD per milione di token in ingresso
  e 1,50 USD per milione di token di testo e ragionamento in uscita. **Circa 0,04 USD complessivi** per
  questa prova, stima e non massimo garantito. Ricontrollare disponibilità e tariffa prima dell'ok. Se cambiano,
  rifare la proposta. Nessuna prova pagata OpenRouter, Keyboard, maschera nativa o ripetizione dopo errore
  o esito dubbio (A6, E7). Solo l'orchestratore gestisce i segreti con il canale privato e il caricatore
  di prova. Nessuna chiave vera in codice, file di lavoro, copioni, chat, schermate o registri.
- Se c'è solo il banco dell'engine, chiudere le verifiche di sua competenza e segnare **non verificata**
  la coppia Gallery + Gemini. Stesso criterio per l'IME reale, per i casi Android mancanti e se Alessio rimanda
  la spesa. Rimuovere la variante di prova e i soli dati di prova creati, ripristinare e restituire il dispositivo.

### Verifica di chi implementa

Build dal worktree assegnato con engine R38 predisposto dall'orchestratore. Solo coda `gradle-slots` e
regole comuni, un lotto per volta fino a `[gradle-slots] FINE`. Verifica finale fresca delle tre suite
`:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest` e
`:app:lintDebug :app:assembleDebug :app:verificaMetodiDexDebug :app:assembleProva` con risultati XML
del lotto corrente, `--rerun --continue --no-build-cache`. `git diff --check` pulito contro la base integrata.
Nel futuro `docs/piano-4.0/F27a-report.md` riportare tabella piano → metodi → esiti, migrazione e copia,
prove Android, ogni fallimento, difetti R38 con righe, spesa autorizzata ed effettiva se nota, cose non
verificate, difetti visivi e risorse restituite. Nessun aggiornamento del piano o dello stato da parte
dell'implementatore.

## 11. Accordi con le app e confini

**Chiedere a entrambe** un APK di sviluppo con pacchetto, versione, SHA-256, firma compatibile verificata,
commit dell'engine e copione ripetibile, destinazione di prova vincolata come sopra. `AiAssistClient` R38,
provider privato `<app>.ai.attach` con sola lettura, `AiAssistImageEditRequest` con `origin` e `untrusted`
espliciti, `lang=it` sul filo. Testo suggerito, letto dal campo o ricevuto da un'altra fonte va marcato non
fidato. Salvare l'ID del gesto prima dell'invio. Usare `observeImageEdit` e `imageEditStatus` per riagganciarsi,
`cancelImageEdit` per fermare e `releaseImageEdit` dopo la copia verificata. Un duplicato porta allo stato,
mai a un nuovo ID automatico. Nessuna chiave nell'app chiamante. Riferimento `B/AiAssistImageEditClient.kt:46–159`.

- **MyCloud Gallery** (`dev.pampa.mycloudgallery.debug` o variante di sviluppo ammessa). Chiedere prova
  dall'editor al confronto con l'originale e «Salva copia». Gallery prepara anteprima, maschera e avviso per
  riduzione, SDR e ricompressione. P-34 resta a Gallery, pennello ed eventuale selezione automatica al primo
  uso con avviso del peso (E5). Mai foto dei Nascosti o del visore protetto. Ricontrollare `HiddenMask`,
  gruppi di copie e blocco subito prima dell'offerta. Nel dubbio escludere. Se la foto diventa nascosta o
  scatta AppLock, annullare, eliminare cache e maschera, rilasciare un risultato tardivo senza mostrarlo.
- **Fluid Keyboard** (`dev.pampa.keyboard.debug`). Chiedere anche una piccola attività di prova per il
  tocco diretto senza cambiare la tastiera vera. Copia privata dritta e pulita, testo senza pennello,
  `foreground` solo dal gesto esplicito, prova di origine assente e raffica. Copiare con SHA-256 e offrire
  dal proprio provider in lettura per `commitContent` o pillola degli appunti (D5), senza inoltrare l'URI
  PampAI. Nessun inserimento in campi veri.
- **La .27b** aggiungerà il foglio unico web, immagini, modifica e interruttore facoltativo per Gallery,
  `AiAssistImagesHost`, `touched` persistente e lo strumento asincrono `modifica_immagine`. Riutilizzare
  `AiAssistHost.startImageEditFor(call,sink,Held,…)` (`B/AiAssistHost.kt:1454–1515`), una modifica per
  domanda, ID derivato da pacchetto, `sendId` o `requestId` e coppia immagine, recupero con
  `imageEditStatusFor(resultId,itemId)`. H 287–378,892–909,1117–1135 prevede già `sourceKey` ed
  `editItem`. La copia sorgente di un seguito è della .27b per la sua ora, separata dal rilascio della copia
  consegnata. Qui non attivare ricerche, strumenti o accesso alle foto della galleria. Nessuna eccezione a PA-21.
  Fuori anche generazione da zero (.25), nano, rifacimento di Notes, nuovi permessi, modifica dell'originale
  e pubblicazione.

## 12. Decisioni ancora utili e rischio residuo

1. **Alla prima configurazione, se c'è un solo modello adatto, lo scegli tu?** A, «Lo scelgo io»
   **(consigliata)**. Una volta toccata la riga sai quale servizio riceverà le foto e quanto può costare.
   B, «Usa l'unico disponibile». Meno passaggi, ma il servizio si seleziona da solo. Se ne esistono più
   di uno o la scelta salvata sparisce, chiedere sempre di scegliere. Nessun cambio automatico successivo.
2. **Autorizzi l'unica prova Gemini sul tablet quando il resto è verde?** A, «Sì, un invio da circa
   0,04 USD» **(consigliata)** per controllare che Gallery riceva davvero la copia. B, «Solo prove gratuite
   per ora». In quel caso rimane aperta la prova pagata del piano. L'approvazione va raccolta prima della
   spesa, senza chiedere le chiavi in chat.

Restano ferme A1–A8, E2, G3, H2, H4 e H5. La stima di due pacchetti presuppone che arrivino le build
client. Le principali incertezze sono la memoria del codec sul Tab, le proporzioni effettive della risposta
del servizio e la riconsegna se cade il processo durante la scrittura finale. Le eventuali correzioni dell'engine
e i tempi per ottenerle sono separati dalla stima PampAI.
