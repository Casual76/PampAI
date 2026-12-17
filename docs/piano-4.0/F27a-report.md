# F12.pampai.27a · Tappe 1 e 2 — ricevute, invio e conti

Ramo `f12/27a-modifica-foto`, base `f901ecc8`, engine `2f13ea06` (R38) in sola lettura. Solo le tappe 1 e 2 del
[brief](F27a-brief.md): **niente capacità pubblica, niente tasti, nessun invio vero, spesa zero.** Nessuno chiama ancora
queste classi, quindi in PampAI non cambia niente da vedere. I quattro file di ripiego R38 del § 8 non sono stati creati.

## Commit

| Commit | Cosa |
|---|---|
| `fcbc40c2` | Room v18: ricevute, regole per app, origine del costo nei consumi |
| `1d880681` | Regola di `put`, revoca in due tempi, conti chiusi all'avvio |
| `9b61fe90` | Modello delle foto scelto a mano con la sua revisione, listino datato |
| `38fb4ad0` | Scelta, via delle foto nel registro delle spese, invio |
| `8669db73` | Prova: la prenotazione passa dalla guardia del tetto giornaliero |
| `efd74b63` | Tolte le misure in pixel non verificate |
| `aa80a36c` | Attesa delle chat dopo un limite: al massimo un giorno |
| `538ac7f5` | Chiusi i punti del primo critico |
| `2dc0e6dd` | Brief: zero solo se gratuito, N1 nella tappa 3, N9 nella 5 |
| `5bb11963` | Attesa della dettatura dopo un limite: al massimo un giorno |
| `995bc7f9` | Chat: una risposta riuscita non si perde se fallisce la pulizia finale |
| `2a2b869f` | Chiusi i punti del secondo critico |
| `45b432a2` | Consumi delle chat: una riga che non si scrive non chiude l'app e non butta la risposta |
| `a4fe923c` | Correzioni per Notes: un consumo non scritto non butta la correzione arrivata |
| `3e4df6b0` | Chat: un salvataggio fallito non butta la risposta arrivata |

## Dopo il primo critico

Per il [primo critico](revisioni/F27a-verifica1-opus.md) reggono tutte e due le tappe, con otto punti da chiudere prima della terza.
Sono chiusi. La terza colonna è la prova che **cade sul codice di prima**: le ho scritte e viste cadere prima di correggere.
C5 e N4 stanno nella stessa prova, che prima si fermava già sullo zero: per N4 valgono gli interruttori qui sotto.

| Punto | Adesso | Prova caduta prima |
|---|---|---|
| **C1** foto pagata persa nella pulizia | Un errore nel togliere la riga del primo piano non esce più | `fotoPagataSopravviveAllaPulizia` |
| **C2** una lettura fallita spegne le foto | `ModelliFoto.stato()` prova da sola a rimettersi in pari, se i dati sono pronti. Se Room fallisce ancora resta `not_ready` | `letturaPersaSiRimetteInPari` |
| **C3** conto aperto fino al riavvio | Conta l'esecuzione viva (`active`). In più, un saldo o una liberazione non scritti segnano «da rivedere», e la prossima domanda sullo stato chiude il conto | `contoApertoSiChiudeDaVivo` |
| **C4** gratuito con un prezzo vecchio | Gratuito solo con un catalogo di meno di un giorno. Senza data, più vecchio o con la data nel futuro: `not_ready` | `gratuitoSoloConCatalogoFresco` |
| **C5** zero detto dal servizio | Vale solo se il modello è provato gratuito. Altrimenti stima, ignoto o incerto | `costoDettoSoloSeCredibile` |
| **C6** stesso piano inviato di nuovo | Il piano si consuma all'inizio di `invia`, anche se poi si ferma prima di prenotare | `pianoUsatoUnaVoltaSola` |
| **C7** attesa senza fine, foto | Al massimo 24 ore quando si scrive. Quando si legge: R2 | `attesaMassimaUnGiorno` |
| **C7** attesa senza fine, chat | Al massimo 24 ore. Nient'altro cambia | `chatWaitLastsOneDayAtMost` |
| **C8** protezioni senza prova | Vedi sotto | — |
| **N4** numeri impossibili | Token negativi o sopra 10 milioni non entrano né nel registro né nei consumi. Un costo detto sopra 100 USD non si crede | `costoDettoSoloSeCredibile` |
| **N5** gratuita interrotta dalla morte | 0, `gratuito`, letto dalla ricevuta | `gratuitaInterrottaCostaZero` |
| **N7** selezione e byte | Byte senza selezione dichiarata: mai. Selezione senza byte: mai, ai modelli che la usano da sé | `selezioneEByteVannoInsieme` |
| **N8** annullata che esce come «senza il sì» | Esce `cancelled` | `chiusaDopoLaPrenotazioneNonParte`, `chiusaPrimaNonPrenota` |
| **N10** codice inutile | Tolti `StatoFoto.editor`, `StatoFoto.catalogo` e `PHOTOS_UPDATED`. `editor()` dà solo il client | — |

**C8, le protezioni.** Il critico ne ha contate 17 scoperte su 52, ma l'elenco completo non è nei suoi file: ne nomina sette righe.
Ho quindi rifatto il giro da capo, spezzando ogni condizione: **104 protezioni spente una alla volta, 55 scoperte** sul codice di prima.

- **41 hanno ora una prova**, comprese tutte e sette le righe del critico. Sono prove che passavano anche prima, perché la protezione
  c'era già, e cadono se la si toglie. Quella urgente, la modifica chiusa fra prenotazione e
  partenza, è `chiusaDopoLaPrenotazioneNonParte`.
- **14 tolte:**
  - `accepted` controllato in tre punti: una riga non accettata è sempre `failed`;
  - partenza già segnata, revoca e revisione alla prenotazione: le ferma il segno della partenza, all'ultimo istante;
  - annullamento dopo la prenotazione: lo guarda già l'engine prima di aprire la connessione;
  - revoca in corso nel confronto col piano: una revoca alza sempre la revisione;
  - riga esistente prima di inserire `accepted`: l'inserimento lancia da solo;
  - modello sparito con «Solo modelli gratuiti» e client assente: coperti dalla condizione accanto;
  - maschera tolta ai modelli che non la usano: lo fa già l'engine, e la prova guarda il corpo inviato;
  - due sostituite: il limite contro l'overflow dell'attesa (ora 24 ore) e quello sulla durata negativa (ora si misura con un
    orologio che non torna indietro).

Una l'avevo tolta e l'ho rimessa: il secondo trasporto nella stessa via. Il registro lo rifiuta, ma se Room fallisse proprio lì si
libererebbe il posto di quello già partito. Ora ha la sua prova (`saldoRipetutoUnConsumo`).

**Giro rifatto dopo le correzioni:** 105 interruttori, uno solo non visto, la maschera, che per questo è fra le tolte. Il secondo
trasporto, rimesso dopo, l'ho controllato a parte. Quindi ogni protezione rimasta, di quelle provate, fa cadere almeno una prova.

**Restano così, per scelta:**
- **N2:** chiave di OpenRouter cambiata e rimessa senza che nessuno guardi in mezzo. Il piano resta valido: stessa chiave, stesso prezzo.
- **N3:** un catalogo riscritto nei millisecondi dell'invio può dare un falso `model_changed`. Nessuna spesa, si riprova.
- **N6:** un tetto di token del Profilo messo dopo una foto senza token ferma le chat per quella finestra, come già dopo una dettatura.
- **N11:** `released` vince sullo stato nella ricevuta. Il ponte R38 non manda nessuna delle due combinazioni strane.

**Aggiunti dopo, decisi dall'orchestratore.** Le due prove sono cadute sul codice di prima.
- **Dettatura** (`foregroundSpeech`): l'attesa dopo un limite va sulla chiave delle chat, e ora ha lo stesso massimo di 24 ore.
  Prova: `dictationWaitLastsOneDayAtMost`.
- **Chat** (`foreground`): un errore nella pulizia finale non prende più il posto della risposta, di un annullamento o dell'errore
  vero. Prova: `failedCleanupKeepsChatOutcome`.

## Dopo il secondo critico

Il [secondo critico](revisioni/F27a-verifica2-opus.md) ha trovato un bloccante e altri punti più piccoli. Sono chiusi, ognuno con una
prova vista cadere prima.

| Punto | Adesso | Prova caduta prima |
|---|---|---|
| **R1** foto arrivata, conto non scritto | La foto si consegna. Il conto resta aperto, ferma le foto nuove e si chiude come `incerto` alla prossima domanda sullo stato. Vale solo per una foto arrivata: prima della partenza un conto che non si scrive ferma tutto, e un invio finito male resta un errore | `contoApertoSiChiudeDaVivo`, `saldoNonScrittoNonRiparte` |
| **R1** chat, lavori e dettatura | Avevano lo stesso difetto, ora la stessa regola. Vedi sotto | `answerArrivesWhenAccountIsNotWritten`, `wholeChatSurvivesUnwrittenAccounts`, `imageDescriptionSurvivesUnwrittenUsage` |
| **R2** attese oltre 24 ore | Il massimo vale anche quando l'attesa si legge. Una più lontana si accorcia a un giorno da quando la si guarda **e si salva**, così poi scorre. `BudgetLedger.reserve` non cambia: l'attesa si sistema un attimo prima | Foto `attesaLontanaVistaComeUnGiorno`, chat e dettatura `farWaitIsReadAsOneDay`, aggiornamenti `farCooldownIsReadAsOneDay` |
| **R3** riga del primo piano rimasta | `hasForeground()` toglie le righe dei lavori finiti, quindi la prossima volta che un aggiornamento prova a partire. Se Room non risponde ancora si riprova dopo un minuto | `finishedForegroundRowDoesNotStopUpdates`, `leftoverForegroundRowIsRemoved` |
| **R4** «Solo modelli gratuiti» e catalogo | Per OpenRouter, con la chiave presente e il catalogo che manca o aspetta: `not_ready` con `daRinnovare`. Resta `image_free_only` se il modello costa davvero, se manca la chiave e per Gemini, dove decide la fatturazione | `soloGratuitiCatalogoDaRinnovare` |
| **N5** partenza già segnata | Esce `failed` e non «senza il sì» | `partenzaGiaSegnataNonEUnaRevoca` |
| **N6** pulizia di dettatura e lavori | Come le chat: un errore lì non prende il posto del risultato | `failedCleanupKeepsDictationAndJobs` |

**R1 nelle chat e nella dettatura: che cosa ho trovato.**
- **Chat e lavori di ricerca** (`Adapter`): se il saldo non si scriveva, la risposta arrivata si buttava. Corretto, anche per Gemini in
  dettatura e per le domande delle altre app, che passano da lì.
- **Dettatura** (`foregroundSpeech`): uguale, si buttava il testo. Corretto.
- **Riga dei consumi delle chat** (`UsageRepository`): si scrive a parte e l'errore non lo prendeva nessuno. Su Android
  questo **chiude l'app**: l'errore che esce l'ho visto nella prova, la chiusura su un telefono no. Nella descrizione di una foto
  per una chat buttava invece la descrizione. Corretto: il consumo non scritto si perde, come già per le altre app, e la risposta
  resta.
- **Differenza con le foto:** qui nessuno chiude il conto dopo. Nel registro resta come alla prenotazione, cioè una richiesta fatta che
  il tetto del giorno conta. È lo stesso che succedeva già se PampAI moriva a metà di una chat. I consumi di una chat hanno la loro
  riga, scritta una volta sola.

**Note che restano, una riga ciascuna:**
- **N1:** segno scritto, foto mai partita e saldo non scritto danno un consumo «Addebito da verificare» di troppo. Servono due guasti insieme.
- **N2:** lo zero letto dalla ricevuta non controlla servizio e modello: li confronta la tappa 3 prima di `editing`.
- **N3:** se il conto di un 429 non si scrive, l'attesa si perde con lui e l'app legge `failed`. Anche il costo detto dal servizio accanto
  a una foto consegnata si perde col conto, e il consumo è `incerto`.
- **N4:** una scelta tolta fra l'ultimo veto e il primo byte spende col modello accettato.
- **N7:** le attese dette alle app da `PampaiAssistTranscriber` e `PampaiLongTranscriber` non passano dal registro e non hanno un massimo.
- **N8:** `daRinnovare` si riempie anche quando la chiave non si legge, e lì rinnovare non serve: la tappa 3 non deve riprovare a oltranza.
- **Visto in più, non toccato:** un aggiornamento automatico che ha già salvato una data lontana nel suo programma la aspetta tutta. Da
  un limite del servizio non ne nascono più.

## Risultati arrivati e nostri errori di scrittura

Una passata sola su tutti i punti dove, dopo una risposta pagata o arrivata, scriviamo noi: consumi, saldi, ricevute e salvataggi.
Ho corretto solo dove si perdeva qualcosa che si vede o si paga. Le tre correzioni nuove hanno una prova vista cadere prima.

| Punto | Se la scrittura fallisce | Esito |
|---|---|---|
| **Correzioni per Notes** | Notes riceveva `failed` al posto della correzione, o dell'errore vero del servizio. Adesso si perde solo la riga dei consumi, quindi quella spesa manca anche dal totale che Notes legge | **corretto qui** · `correctionSurvivesUnwrittenUsage` |
| **Chat, salvataggio finale** | La risposta spariva dallo schermo e dal disco. Adesso il testo resta, con sotto «Qualcosa è andato storto», e se Room scrive ancora si salva nel turno fallito | **corretto qui** · `unsavedChatAnswerStaysReadable` |
| **Chat, testo a metà** (ogni 300 ms) | L'errore fermava la risposta mentre arrivava. Adesso si va avanti e la risposta si salva intera | **corretto qui** · `unwrittenPartialDoesNotStopAnswer` |
| **Riassunto** della chat | Si salva insieme alla risposta, quindi vale la riga del salvataggio finale. Il riassunto si rifà alla domanda dopo | **corretto qui**, con la chat |
| **Trascrizione lunga** | Il processo tiene il pezzo e ripete la scrittura, mai l'invio. Se PampAI muore prima, il pezzo è `incerto` e decide l'utente | regge · `paidPieceSurvivesUnwrittenSave`, nuova |
| **Immagini**: foto per le app, descrizione di una foto | Corrette nei giri prima: la foto o la descrizione arriva | regge |
| **Dettatura, voce e domande delle altre app**: saldo e consumi | Corretti nei giri prima, o scritti a parte | regge |
| **Titolo** | La risposta non c'entra. Il titolo si richiede alla domanda dopo | regge |
| **Ricordi** | La risposta non c'entra. I ricordi di quel turno si perdono | regge |
| **Chat dei file e di testo delle altre app** | Il testo è già arrivato a pezzi. Poi si dice che il turno non è salvato: è la regola L6 della `.4b` | regge |
| **Cronologia «Dalle app»** | Si scrive a parte, si perde solo la voce | regge |
| **Ricevute degli strumenti** | Il turno si ferma e l'azione resta «esito non verificato». Non si ripete da sola: è la regola che c'era | regge |
| **Ricerca nelle fonti**, risposta nella chat | Il risultato è già nel lavoro: «Riprova» lo rilegge senza pagare. Nelle chat temporanee no, lì si perde | regge, tranne le temporanee |
| **Ricerca nelle fonti**, passo finale del lavoro | La sintesi pagata si perde e «Riprova» la paga di nuovo | **resta**, vedi sotto |
| **Chat coi dati del Profilo** | La risposta si perde e non si mostra | **resta**, vedi sotto · `unsavedPrivateAnswerStaysHidden` |

**Quello che resta: i turni riservati.** Ricerca nelle fonti e chat coi dati del Profilo si mostrano solo a salvataggio fatto, perché è
quella scrittura a ricontrollare il permesso sui dati. Mostrarli lo stesso cambierebbe una regola di riservatezza: non l'ho toccata, va
decisa a parte.

**Cosa cambia per chi usa l'app:** solo con il disco che non scrive. La frase d'errore è la stessa di prima; in più, sopra, c'è il testo arrivato.

## Cosa c'è

**Tappa 1.**
- **Room v18.** Due tabelle nuove e una colonna, migrazione automatica 17 → 18, tutte aggiunte:
  - `assist_image_edit_receipts`: i 22 campi della ricevuta dell'engine più `dispatchAtMillis`, con indice unico su app e
    operazione;
  - `assist_image_edit_policy`: `perDay`, `consentRevision`, `revoking`;
  - `usage_events.costSource`, nullo per tutti i consumi di prima.

  41 tabelle, `identityHash` `3f36939344c25bc13a473049e423faa6`. `17.json` è identico. La copia `pampai.db.v17-backup` segue
  la strada esistente.
- **`RicevuteFoto`**, il deposito che il ponte userà. `accepted`, `scheduled` ed `editing` **lanciano** se la ricevuta è
  chiusa, se manca il passo prima, se l'app si sta revocando o se i conti non sono in pari. `done`, `failed` e `released`
  fuori ordine si ignorano.
- **`RegoleFoto`**: tetto per app, e revoca in due tempi. Se PampAI muore a metà, la porta resta chiusa.
- **Riconciliazione** come passo dell'avvio dei dati (ordine 40), prima che l'ospite possa nascere. Se fallisce l'app si apre
  lo stesso e restano ferme solo le foto.

**Tappa 2.**
- **`PampaiSettings.photoEdit`**: servizio, ID e revisione scritti insieme. Nessuna scelta automatica.
- **`ModelliFoto`**: l'unico posto che dice se si può, con quale modello e a che prezzo. `stato()` per le capacità, `piano()`
  per l'accettazione, `controlla()` subito prima di `editing`. Solo dati locali.
- **`RuntimeBudgetCoordinator.photo`**: una prenotazione (`foto/<chiave della ricevuta>`), un trasporto, un saldo. Quota
  `foto/<servizio>/<modello>`, tetto giornaliero di tutti. `BudgetLedger.reserve` non è cambiato.
- **`InvioFoto.invia(piano, foto)`**: fa il solo invio e chiude il conto. Non usa i tipi interni del ponte. Gli errori escono
  come `AiAssistException` con un codice, senza causa e senza testi.
- **Listino delle foto** in `CostTable`, per modello e misura, con la data. C'è **una sola voce verificata**:
  `gemini-3.1-flash-lite-image` a 1K. Tutti gli altri modelli hanno prezzo ignoto.

**Costo scritto nei consumi.** Nell'ordine: detto dal servizio, se è credibile e maggiore di zero (`dichiarato`), gratuito provato
(0, `gratuito`), senza risposta certa (vuoto, `incerto`), riuscito con prezzo a listino (`stimato`), altrimenti vuoto (`ignoto`).
Uno zero si scrive solo se il modello è provato gratuito, anche quando lo zero lo dice il servizio.

## Che cosa succede se muore il processo qui

| Dove muore | Cosa resta su disco | Al riavvio | Altro invio |
|---|---|---|---|
| Ricevuta `accepted` o `scheduled` | Nessuna prenotazione | Niente consumi. Il ponte chiude `interrupted`, senza spesa | Mai |
| `editing` scritto, prima di prenotare | Nessuna prenotazione, `spent=true` | Niente consumi. Il ponte R38 dice «forse speso»: è prudente, la R39 lo corregge | Mai |
| **Dopo la prenotazione, prima del segno** | Prenotazione aperta, nessuna ora di partenza | Si libera a zero, il posto del giorno torna, nessun consumo | Mai |
| **Dopo il segno, prima del primo byte** | Prenotazione aperta con l'ora di partenza | Vale come forse partita: un consumo `incerto` senza costo, posto occupato | Mai |
| **Invio in corso, o risposta arrivata e non saldata** | Uguale a sopra | Uguale a sopra. La foto, se c'era, è persa | Mai |
| **Saldo o liberazione non scritti, processo vivo** | Prenotazione aperta. Una foto arrivata si consegna lo stesso | Non serve: si chiude alla prossima domanda sullo stato, quando Room risponde. Intanto le foto sono ferme | Mai |
| **Durante il saldo** | Una sola transazione: tutto o niente | Uguale alla riga sopra o a quella sotto, mai a metà | Mai |
| **Dopo il saldo, prima di `done`** | Saldo e consumo scritti | Non si riscrive niente. Il ponte chiude `interrupted` con spesa | Mai |
| Durante la riconciliazione | Una transazione, si annulla intera | Si rifà. Due riavvii danno lo stesso conto di uno | Mai |
| Durante una revoca | `revoking=1` | Nessuna ricevuta avanza finché `finisciRevoca` non riesce | Mai |

`mortePuntoPerPunto` copia i file del database mentre l'invio vive e riapre la copia come un processo nuovo. Copre quattro
punti: prima di prenotare, dopo la prenotazione, a richiesta arrivata al servizio, dopo il saldo. La riga «dopo il segno, prima
del primo byte» ha su disco gli stessi dati dell'invio in corso. Revoca e riconciliazione ripetuta hanno prove loro. Non è
provato lo spegnimento improvviso del telefono: l'ultima scrittura di Room può perdersi, e una modifica partita può risultare
mai partita. Anche allora non riparte.

«Mai» vale per due motivi diversi. Dopo la prenotazione la stessa ricevuta la ferma il registro, anche dopo un riavvio. Prima della
prenotazione la ferma il piano, che si usa una volta e muore col processo.

## Prove

**Tappa 1, 11 prove** (le 8 del brief e 3 in più): `Migration17To18Test` (4) e `RicevuteFotoTest` (7). Le tre in più:
`letturaPersaChiudeLeAmmissioni`, `avvioGuastoFermaSoloLeFoto`, `avvioChiudeIContiUnaVolta`.

**Tappa 2, 13 prove** (le 9 del brief e 4 in più): `InvioFotoTest`. Fabbrica, deposito delle chiavi, cataloghi e client Gemini e
OpenRouter sono **quelli veri dell'engine**, con le connessioni portate su un server locale. Le quattro in più:
`cambioAncheTornatoFermaIlPiano`, `saldoNonScrittoNonRiparte`, `tempoScadutoNonEAnnullamento`, `mortePuntoPerPunto`.

**Dopo il critico, altre 17 prove:** `ProtezioniFotoTest` (14), due in `RicevuteFotoTest` (`gratuitaInterrottaCostaZero`,
`avvioTuttoONiente`), una in `SharedCooldownTest` per le chat. In più nuovi controlli dentro prove che c'erano già.

**Dopo le due aggiunte e il secondo critico, altre 15:** 4 in `ProtezioniFotoTest`, 6 in `ArrivedAnswerTest` (nuova), 3 in
`SharedCooldownTest`, 2 in `ResearchSchedulerTest`. Ho spento 14 protezioni nuove una alla volta: ognuna fa cadere almeno una prova.

**Dopo la passata sui risultati arrivati, altre 5:** 3 in `ArrivedAnswerTest`, una in `NotesCorrectionTest`, una in
`TranscribeDurableTest`. Tre sono cadute sul codice di prima. Le altre due, trascrizione lunga e turno riservato, erano già verdi e
fissano quello che deve restare così. Ho spento cinque pezzi uno alla volta, compreso quello che tiene nascosto il turno riservato:
ognuno fa cadere la sua prova.

**Cadono senza il codice?** Questa è la tabella del primo giro, coi pezzi principali. Il giro completo è in «Dopo il primo critico».

| Pezzo tolto | Cade |
|---|---|
| ID stabile della prenotazione | `geminiEOpenRouterUnSoloInvio`, `invioDubbioNonRiparte` e altre 5 |
| Quota propria delle foto | `atteseSeparatePerModelloEChat` |
| Guardia del tetto giornaliero | `chatEFotoUltimaRichiesta` |
| Veto dopo la prenotazione, rilascio, segno della partenza | `annulloFraRiservaEInvio` |
| Controllo del saldo già scritto, del modello fisico | `saldoRipetutoUnConsumo` |
| Consumo nella transazione del saldo | `contoApertoSiChiudeDaVivo`. Prima non cadeva niente: il critico aveva ragione |
| Limiti del Profilo anche scaduti, gratuito dal listino e non dal nome, niente zeri | `prezziIncompletiMaiGratis` |
| Regola della chiave senza fatturazione | `quattroStatiGeminiECambioChiave` |
| Revisione della scelta, selezione persa | `cambioAncheTornatoFermaIlPiano` |
| Categoria dell'errore al posto del testo | `erroriESaldoSenzaTesti` |
| Origine `incerto` | `invioDubbioNonRiparte`, `annulloFraRiservaEInvio` |
| Tempo scaduto distinto dall'annullamento | `tempoScadutoNonEAnnullamento` |
| `put` che lancia, prima chiusura che vince, annullo anticipato | `accettazioneDopoAnnullamentoLancia`, `invioDopoChiusuraORevocaLancia`, `esitoTardivoNonSovrascrive` |
| Potatura che salta i conti aperti, lettura persa, guasto all'avvio | `ricevutaCompletaETermine`, `letturaPersaChiudeLeAmmissioni`, `avvioGuastoFermaSoloLeFoto` |
| Differenza fra partita e mai partita al riavvio | `avvioChiudeIContiUnaVolta`, `mortePuntoPerPunto` |

La prima volta la guardia del tetto giornaliero non faceva cadere niente: ho aggiunto il controllo che mancava.

**Rosso prima.** Le prove di migrazione sono state viste cadere prima del codice. Quelle della **tappa 2 no**: le ho scritte
insieme al codice, e le prove al contrario qui sopra sono il loro controllo.

## Verifica

**Ultimo giro, su `3e4df6b0`** (XML svuotati, `--rerun --no-build-cache`): `:core-assistant` **1.744 prove, 0 cadute**, cioè le 1.739 di
prima più 5. Lint dei tre moduli: solo i 7 errori già noti, nei miei file nessun errore e nessun avviso. Metodo più grande di PampAI
ancora 12.272 unità. `:app` e `:feature-assistant` non sono cambiati e le loro prove non le ho rifatte.

Il giro completo è di `45b432a2`, dopo il secondo critico, con gli XML svuotati e `--rerun --no-build-cache`.

| Controllo | Esito |
|---|---|
| `testDebugUnitTest` dei tre moduli | **2.837 prove, 0 cadute**: `:app` 187, `:core-assistant` 1.739, `:feature-assistant` 911. Sono le 2.805 del primo giro più 32. È passata anche la prova instabile del ritaglio |
| `lintDebug` dei tre moduli | `:app` 0 errori. 2 in `:core-assistant` e 5 in `:feature-assistant`: sono i **7 già noti**, che un altro agente sta correggendo su `fix/prova-ritaglio`. **Nei file di questo ramo nessun errore e nessun avviso** |
| `:app:assembleDebug`, `:app:verificaMetodiDexDebug` | Riusciti. Il metodo più grande di PampAI è 12.272 unità su 20.000 |
| `git diff --check`, `engine`, `17.json` | Puliti e invariati |

Non fatti: `:app:assembleProva` (non richiesto per queste due tappe), prove su telefono o tablet, invii veri.

## Scostamenti dal brief e scelte sui punti ambigui

1. **Una foto arrivata durante una revoca** si chiude come `done` già rilasciata, invece di essere ignorata. La spesa si ricorda,
   la copia non si consegna e la ricevuta non resta aperta per sempre.
2. **L'ultimo veto si chiede due volte**, prima e dopo la prenotazione, e non dentro la guardia giornaliera. Dentro avrebbe letto
   impostazioni e chiavi tenendo fermo il tetto di tutte le chat. Ricevuta viva, consenso, limiti del Profilo e prenotazione
   stanno invece nella stessa transazione.
   La revoca la decide il segno della partenza, all'ultimo istante.
3. **Chiave Gemini dichiarata senza fatturazione:** `image_no_model` col motivo «La chiave scelta non ha la fatturazione». Il brief
   dava la frase e non il codice. Ho seguito P-33.
4. **Chiave da verificare, catalogo assente o in attesa:** `not_ready`, perché fra poco potrebbe andare. Con «Solo modelli
   gratuiti» vince `image_free_only`, tranne quando è il catalogo di OpenRouter a mancare o ad aspettare: lì non si sa se costa (R4).
5. **Stessa chiave tolta e rimessa:** se nel mezzo nessuno guarda, il piano resta valido. È la stessa chiave, quindi stesso conto
   e stesso prezzo. Usare l'ora di verifica avrebbe fermato modifiche buone a ogni verifica periodica.
6. **Attesa dopo un limite:** vale la regola della chat, anche senza un 429 se il servizio dice che le richieste sono finite. Al
   massimo 24 ore, per le foto, le chat e la dettatura, sia quando si scrive sia quando si legge.
7. **Stima dopo l'invio:** foto più token d'ingresso. Il testo d'uscita non si somma, perché nei token d'uscita c'è già la foto.
   Prima dell'invio si mostra il prezzo arrotondato al centesimo per eccesso, 0,04 USD.
8. **`ProfiliFotoR38` non contiene i lati in pixel e le proporzioni:** non li ho verificati e non li ho inventati.
9. **Riconciliazione già collegata all'avvio**, perché deve girare prima dell'ospite. Oggi non trova niente.

## Cosa serve alla tappa 3

- Ordine: `modelli.piano()` → `put(accepted)` → `put(scheduled)` → `modelli.controlla(piano)` → `put(editing)` → `invio.invia()`.
  Con la R39 `controlla` va in `prepare`.
- `capabilities` è sincrona e `ModelliFoto.stato()` no: va chiamata fuori dal filo principale.
- **Rinnovo del catalogo (C4), il punto di aggancio.** `ModelliFoto` non va in rete. Quando il no viene solo dal catalogo (manca,
  aspetta, o uno zero ha più di un giorno), `StatoFoto.daRinnovare` dice cosa rinnovare: servizio e `forza`. La tappa 3 lo legge dopo
  `stato()` e chiama `AiKeyVerifier.refreshIfStale(servizio, force = forza)`, uno alla volta e fuori dalla risposta all'app.
  `forza` è vera solo se la data salvata è nel futuro, perché l'engine la crederebbe fresca. Senza questo, in un processo vivo da più
  di un giorno le foto gratuite restano ferme.
- Dopo una lettura fallita non serve richiamare niente: `stato()` ci riprova da sola. `put(accepted)` però lancia finché nessuno
  chiede lo stato, quindi `stato()`, `piano()` o `controlla()` vanno sempre prima.
- Un piano si usa una volta. Se `invia` si ferma, anche prima della rete, la modifica è chiusa: non si richiama con lo stesso piano.
- Il ponte R38 consegna il risultato anche se il deposito lo segna rilasciato: chi revoca deve fermarlo.
- `RegoleFoto`: `cominciaRevoca` prima di salvare il no, `finisciRevoca` dopo la pulizia, `revocheDaFinire` all'avvio.
- `AssistModelApprovalDao.deleteFor` di Notes cancella anche i sì delle foto (`service` che comincia per `foto/`): va messo il
  filtro, come nell'elenco delle impostazioni.
- `FotoDaInviare.conSelezione` va preso da `call.maskMode`, non dalla presenza dei byte della maschera. Coi byte e senza
  selezione dichiarata `invia` rifiuta.
- **Senza rete (N1, obbligatorio).** Il segno della partenza si scrive lo stesso, perché l'engine lo chiede prima di aprire la
  connessione: risulta «Addebito da verificare» e occupa un posto del giorno. La rete si guarda prima di `editing`. È nel brief, con
  la prova `senzaReteNessunaModificaParte`.
- Il prezzo va ricontrollato prima dell'invio pagato del § 10.

## Dove attaccare per primi

1. **Un secondo invio pagato.** Tutto poggia su tre cose: chiave della ricevuta stabile, riga in `aria_attempts` mai cancellata,
   `setFixedLengthStreamingMode` dell'engine che vieta al sistema di ripetere la richiesta.
2. **La finestra fra l'ultimo veto e il primo byte.** Lì la ricevuta e il consenso si ricontrollano, la scelta del modello no:
   un cambio in quei millisecondi spende col modello accettato.
3. **Il saldo che non si scrive.** Se il database fallisce dopo una risposta buona la foto arriva e il conto resta aperto. Va guardato
   che prima della partenza un conto non scritto fermi sempre tutto, e che i consumi restino uno solo.
4. **La riconciliazione a processo vivo.** Gira mentre un altro invio può essere in corso: deve leggere prima i conti aperti e
   chiedere dopo chi è vivo. Al contrario chiuderebbe un invio appena nato.
5. **La regola prudente sui limiti del Profilo.** Anche un limite scaduto blocca le foto, e l'utente deve toglierlo.
