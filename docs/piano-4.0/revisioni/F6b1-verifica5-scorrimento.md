# F6b1 · Verifica 5 dello scorrimento e della stabilità del testo

**NON UNISCE.** Il vecchio ritorno in fondo dopo il gesto lento è risolto nel percorso osservabile. Resta un salto introdotto da PampAI anche quando la risposta riesce. Basta tornare nella chat mentre Aria sta scrivendo dopo aver usato uno strumento. Il conto può anche tornare al numero iniziale al cambio di fase.

Ho confrontato `0ba2ed5..4925043` nel worktree a `4cef68b`. Dopo `4925043` cambiano solo tre verbali. Ho verificato la corrispondenza dei sorgenti e delle prove letti con il commit di produzione e la revisione R36 `9ef28de4`. Ho letto le due verifiche 4, il brief, il § 15 del report e il verbale delle prove fallite sul PC. Ho seguito a mano i rami del codice. Non ho eseguito Gradle, prove Compose, VM o collaudi su dispositivo. I **1.561 su 1.561** sono dichiarati nel § 15.4 e non includono i due casi istantanei. Le misure del PC riguardano il codice precedente.

I riferimenti brevi indicano le cartelle `chat` di feature-assistant, `runtime`, `prompt` e `db` di core-assistant e i file R36 citati per nome. Le distanze degli esempi sono ricavate dal codice, salvo dove indico una misura del verbale precedente.

## B1 · Bloccante · Tornando nella chat il testo già leggibile scende a fine risposta

In `ChatViewModel.kt:1202–1222,1482–1487,420–430` aprire un'altra chat lascia in corso la risposta della prima. L'osservatore della pagina riceve `Idle` mentre il proprietario è un altro. `AssistantRuntime.kt:381–385,439–440` conferma che il cambio della chat aperta non azzera un lavoro in corso.

1. In A Aria usa uno strumento, poi scrive a livello CHAT. Lo stato di lavoro ha `toolName`, mentre `Answering` porta solo domanda, testo, servizio e livello (`AiOrchestrator.kt:778–781,1928`, `AssistantState.kt:107`). Per ora `story` è vero.
2. Apro B, aspetto che sia mostrata, poi riapro A durante la stessa risposta. Dopo `Idle`, `LiveSteps.onState` tratta il primo `Answering` come una domanda nuova. Azzera `story` e non lo ripristina per CHAT (`ChatSteps.kt:89–94,133–145`). Con messaggio ancora in scrittura, senza run, `ChatRoute.kt:443–454` passa il valore falso. `AnswerHeader.kt:108,118,126–138` dà `None`. Il testo si legge senza intestazione.
3. Il run con lo strumento produce passi, anche se arriva prima di `Done` (`AssistantEngine.kt:910–912,991–995`, `ChatSteps.kt:48–58`). L'intestazione torna. A larghezza normale sono almeno 40 dp più 8 dp sopra il testo (`FluidAssistantStatusRow.kt:316–320`, `AnswerHeader.kt:212–217`, `FluidChatBubbles.kt:346–361`). Anche con il run in ritardo, `Done.toolsUsed` riattiva il blocco. La tenuta di 400 ms non può conservare uno spazio già rimosso.

È una regressione rispetto a `0ba2ed5`. Prima `Answering` teneva la riga anche al rientro e il run con strumento la sostituiva. Qui cambia la posizione **dentro la risposta**, anche con la lista immobile. Il movimento per tenere visibili i tasti sotto una risposta lunga è un altro fenomeno.

**Prova proposta.** Con `ChatVmFixture.kt:57–72` eseguire strumento → `Answering(CHAT)` → `showConversation(2)` → `showConversation(1)` → altro testo CHAT per un secondo → run con strumento e `Done`, nei due ordini. Usare una chat corta, lasciare un fotogramma a ogni passaggio e misurare la prima riga rispetto alla bolla entro ±1 dp. Verificare anche la presenza del blocco finale. `AnswerEndTest.kt:53–75,104–180` assegna `story` a mano e non attraversa il cambio di visita. Conservare il fatto che è stato usato uno strumento per la risposta in corso, anche quando si lascia la pagina, e azzerarlo all'effettivo cambio di domanda.

## C1 · Da correggere · Il conto torna indietro per 120 ms

`AnswerHeader.kt:286–311` avvia l'effetto con l'identità del passo. Risolve la mancata comparsa del passo aggiornato ogni 50 ms, ma dopo la prima assegnazione `settled` resta fermo. `rememberUpdatedState` aggiorna `current` senza rieseguire l'effetto terminato.

Con un'attesa già stabile a 20 s, `LiveSteps` sostituisce l'ultima voce per lo stesso servizio (`ChatSteps.kt:144–145,154–155`). A 19 s e poi a 1 s si vedono i valori correnti grazie a `immediate`. In memoria restano 20 s. Se il tentativo successivo passa a un altro servizio, il passo cambia, `immediate` diventa falso e la riga ripresenta **20 s** per il tempo di attesa del nuovo passo. È un percorso previsto da `AiOrchestrator.kt:1777–1787,1653–1657`. Prima l'effetto su `steps` conservava l'ultimo numero. La riga lavora con il moto azzerato, quindi mostra subito anche il valore vecchio.

**Prova proposta.** Estendere `StatusRowTest.kt:181–202` fino a 1 s e poi passare a `SwitchingProvider`. Leggere `FluidAssistantStatusShown` a ogni fotogramma per 200 ms. Sono ammesse l'ultima frase a 1 s e quella nuova. Il controllo dei pixel a righe 94–109 accetta anche un numero sbagliato. Tenere il ritardo legato all'identità e aggiornare separatamente l'ultima frase effettivamente mostrata.

## C2 · Da correggere · Fermare una risposta DEEP toglie di colpo la riga sopra il testo

`AssistantRuntime.kt:416–424` pubblica subito `Cancelled` con lo stesso testo parziale. `AnswerBody.kt:36–43` lo conserva. Durante `Answering(DEEP)` la riga era presente. In `AnswerHeader.kt:108–138,153–156` la tenuta riguarda solo `Done`. Senza run si passa subito a `None` con `snap()`. Anche il run di una risposta fermata senza strumenti resta senza passi (`TurnCancellation.kt:20–23`, `ConversationsRepository.kt:714–728`). Il testo già leggibile sale di una riga. La perdita del posto esisteva anche prima, il delta rende istantanea la chiusura pure quando il testo rimane. Il commento a righe 154–155 presuppone che sia il primo testo.

**Prova proposta.** Lasciare visibile un paragrafo DEEP senza strumenti, fermare la risposta, consegnare il run dopo 500 ms e misurare anche il primo fotogramma. Ripetere con `Failed(partial)` e con la bolla nuova. Separare la chiusura prima del primo testo dalla chiusura con testo già a schermo.

## DC-1 e P-67

**Chiusi nel delta i due rilievi principali del giro 4 per le sequenze coperte.** `ChatFollow.kt:76–85,104–112,134–145` non riaccende il seguito. Un gesto lento osservato oltre 48 dp spegne il seguito in R36 (`FluidFollowBottom.kt:84–89`). Il ritorno automatico di PampAI richiede il seguito acceso e una discesa. `ChatFollowTest.kt:112–164` tiene il dito abbassato per dieci fotogrammi dopo i piccoli passi e verifica anche la crescita successiva. L'azione semantica animata verifica il nuovo invio. Non prova una rotella reale né tutte le fasi del gesto.

La misura di **240 px** su PC a `0ba2ed5` e la riproduzione separata dell'engine sono riportate in `F6b1-verifica5-rosso-pc.md:9–25,32–36`. R36 misura la corsa all'inizio e assorbe il residuo in `lastDistance` (`FluidFollowBottom.kt:220–233,266–275`). Il nuovo recupero copre la crescita osservata durante la discesa con ultimo elemento visibile e residuo oltre 48 dp. `ChatFollowTest.kt:95–110,166–181` usa 110 dp al quarto fotogramma e controlla sia la distanza sia il registro. P-67 è già in carico all'engine.

### C3 · Da correggere · Una discesa interrotta può essere completata da PampAI senza alcuna crescita

`ChatFollow.kt:83–95,104–112,134–145` usa il dito solo per il registro. Non controlla che il contenuto sia cresciuto o che la corsa sia terminata normalmente. Ecco un controesempio alla regola, a parità di numero di elementi e con l'ultimo visibile.

- La molla sta scendendo. La distanza passa da 140 a 90 dp, il primo elemento avanza e `descending` diventa vero.
- L'utente arresta la corsa fra due campioni. Se R36 vede direttamente la lista ferma e la posizione non arretra rispetto all'ultimo campione, il seguito resta acceso. `guarded` accetta la cancellazione e `lastDistance` prende 90 dp. Senza nuova crescita, invio o elementi nuovi R36 sceglie `None` (`FluidFollowBottom.kt:87–89,228–229,284–289`).
- Il campione fermo alla stessa posizione conserva `descending`. Un fotogramma dopo ci sono ancora 90 dp. Solo PampAI chiama `jumpToEnd()`. Il vecchio ripiego richiedeva che il seguito si spegnesse.

La sequenza dimostra la decisione della regola. **Resta da verificare** con quale gesto e frequenza Compose produca questi campioni. Se R36 osserva il trascinamento oltre soglia o PampAI vede l'arretramento, il recupero è escluso.

**Prova proposta.** Ripetere la stessa discesa senza crescita con R36 sola e con `ChatFollow`. Interrompere con `stopScroll(MutatePriority.UserInput)` a ultimo elemento visibile oltre soglia, poi con tocco e rilascio rapido e con trascinamento mantenuto. Registrare posizione, seguito e chiamata locale. Confrontare con la crescita di 110 dp durante la corsa completa. Richiedere un indizio di crescita durante la corsa prima di correggere il residuo.

### Note sui limiti preesistenti e sulle prove mancanti

- **Due casi istantanei ancora aperti.** Da fermo a fermo `performScrollToIndex(10)` porta l'ultimo elemento fuori vista e R36 sceglie `ScrollToEnd`. Con `dispatchRawDelta(−90 dp)` cresce la distanza e R36 sceglie `ChaseGrowth` (`FluidFollowBottom.kt:85–88,213–233`). In entrambi i casi manca la precedente discesa richiesta da PampAI. Lo stesso limite può interessare una soglia superata solo al rilascio. Ripetere i due riproduttori del § 15.1 con e senza ripiego e verificare posizione e registro dopo 90 fotogrammi. Questi casi non motivano il verdetto.
- **Rientro dalle impostazioni.** R36 salva indice, scarto, posizionamento e seguito. Con `positioned=true` e ultimo elemento visibile, la distanza già presente al rientro diventa la base (`FluidFollowBottom.kt:130–144,203–224`). Il primo campione locale non ha una discesa precedente. Una misura successiva del campo può cambiare l'esito, perché l'altezza riparte da zero (`ChatRoute.kt:266,322,352,377`). Provare il ripristino a seguito acceso e spento, con risposta cresciuta durante l'assenza, prima a campo fisso e poi con la misura vera. Verificare anche che il campo temporaneamente a zero non riagganci chi aveva lasciato la lista appena oltre 48 dp. È un rischio preesistente, non una regressione accertata del delta.
- **Testo al 200%.** Il conto automatico ora va a capo e riserva l'altezza massima per larghezza (`ChatMessages.kt:469–484,510–528`, `FailureRowsTest.kt:71–111`). L'attesa breve nella riga dell'engine resta su una riga con puntini (`FluidAssistantStatusRow.kt:172–204,331–337`). Verificare a 220 dp il numero finale e la descrizione accessibile per entrambe le attese. La seconda limitazione è già in R36.
- **Ragionamento e comandi rapidi.** DEEP e ricerca salvata ora hanno il blocco anche senza strumenti. Il ripiego temporaneo da `Done` usa però tutti i nomi degli strumenti (`ChatSteps.kt:48–69,89–93`). Anche un timer locale porta `timer_crea` (`QuickCommands.kt:168–172`, `AssistantEngine.kt:1224,1241–1243,1261–1264`). Se la pagina non ha ancora ricevuto il run, dopo 400 ms può apparire un blocco che il run locale esclude. Il salvataggio precede `Done`, quindi la finestra effettiva dipende dalla consegna alla pagina. Provare `LiveBubble` e la chat salvata con run locale ritardato e verificare che il comando rapido resti senza blocco come da brief § 4.2.

Il verdetto dipende dal salto in B1. Per ricontrollarlo basta la sequenza di rientro con strumento e una misura relativa alla bolla. Le prove sulla lista vanno tenute separate, perché la comparsa delle azioni sotto il testo può far scorrere legittimamente l'intera pagina.
