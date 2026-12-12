# F6b1 · Verifica 6 dello scorrimento e della stabilità del testo

**UNISCE nel perimetro `ef20db5..8ce4f02`.** Chiusi B1 (bloccante) e C1, C2, C3 (da correggere) della verifica 5. Nessun rilievo di queste due classi resta aperto. Non ho individuato altre regressioni concrete introdotte dal delta nei percorsi esaminati.

Ho confrontato il codice e le prove a `8ce4f02` con la base e con `F6b1-verifica5-scorrimento.md:9–33,41–51`. Criteri del brief ai §§ 1.5, 4.2, 9.1–9.3. I riferimenti Kotlin sono nelle cartelle `chat` di `feature-assistant`, sotto `src/main` e `src/test`.

La mia verifica è statica. Ho seguito i rami e controllato cosa misurano le asserzioni. Non ho eseguito Gradle, aperto la VM, letto gli XML, usato dispositivi o ispezionato l’engine. Le misure e gli esiti prima e dopo sono quelli dichiarati in `F6b1-report.md:1343–1360,1399–1444,1486–1512`. La VM riporta 1.585 prove superate su 1.585 nell’intera suite, incluse le prove di altri ambiti.

## B1 · Bloccante · Chiuso

In `ChatViewModel.kt:425–440,467–487,1499–1504` lo stesso oggetto `LiveSteps` riceve gli stati del runtime prima del filtro sulla chat aperta. Passando in B, il filtro emette un valore vuoto per la pagina. L’osservatore dei passi continua a seguire A. Al rientro, testo, passi e indicazione dello strumento attraversano insieme il ritardo di 66 ms. `ChatSteps.kt:89–94,133–146` conserva lo strumento durante `Answering(CHAT)` e azzera il dato al nuovo avvio dopo la fine.

Con la risposta ancora in scrittura, `ChatRoute.kt:442–454,518–528,551–555` le associa il lavoro vivo. In `AnswerHeader.kt:113–151` la riga è già presente quando si legge il testo. Se il run arriva prima, lo stato di lavoro ha precedenza fino alla fine. Se arriva prima `Done`, la tenuta di 400 ms e poi i passi ricavati da `Done` coprono l’attesa del run.

`AnswerEndTest.kt:84–90,107–174` attraversa il ViewModel con runtime simulato, smonta la bolla in B, torna in A, aggiunge testo e aspetta un secondo. Controlla 40 fotogrammi per consegna nei due ordini, il blocco finale e l’azzeramento alla risposta successiva. La colonna fissa isola il movimento interno. La VM dichiara una posizione iniziale di 48 dp, stabile entro ±1 dp. L’asserzione confronta con la posizione letta prima della fine, senza imporre 48 dp.

## C1 · Da correggere · Chiuso

`AnswerHeader.kt:291–326` registra con `SideEffect` anche l’ultimo numero mostrato subito. Al cambio di servizio il valore trattenuto è quindi 1 s. La chiave del ritardo di 120 ms continua a escludere le parole. `StatusRowTest.kt:58–68,112–135,201–227` legge il testo semantico da 19 a 1 s dopo l’avvio a 20 s. Nei 13 fotogrammi del cambio ammette solo 1 s o la nuova frase e alla fine esige quest’ultima. Resta il controllo separato degli aggiornamenti ogni 50 ms. La VM riferisce che sulla base i 20 s tornavano già al primo campione del cambio.

## C2 · Da correggere · Chiuso per il testo DEEP già visibile

`ChatMessages.kt:281–282,582–602` e `AnswerHeader.kt:121–143,225–230` conservano nella bolla l’ultimo stato di scrittura osservato. Se resta testo dopo stop o errore e il run non fornisce passi, la riga diventa un passo di pensiero chiuso. I passi salvati hanno precedenza. Il ripiego richiede un parziale DEEP già non vuoto e testo ancora presente secondo `AnswerBody.kt:36–43`.

`AnswerEndTest.kt:62–90,176–206` incrocia stop ed errore con bolla salvata e nuova. Misura dal primo fotogramma per 75 fotogrammi e verifica che alla fine sia sparita la riga di lavoro. Nella salvata consegna il run privo di livello e modelli dopo 32 fotogrammi. La VM riporta risolto lo scarto iniziale di 48 dp. Le prove mantengono lo stato terminale vivo. Il ramo con solo lo stato salvato è verificato per lettura. Dopo lo smontaggio della bolla, un run senza tracce né livello non ricostruisce il passo da solo, limite dichiarato al § 16.3.

## C3 · Da correggere · Chiuso

`ChatFollow.kt:68–69,84–117,139–155,172–181` memorizza la chiave di un elemento e lo scarto previsto al fondo iniziale. Un arresto anticipato lascia lo scarto lontano dal bersaglio anche se il seguito è acceso. Il salto locale richiede arrivo entro un pixel, residuo oltre 48 dp, campione invariato dopo un fotogramma e seguito ancora acceso. Trascinamento, risalita o cambio di numero degli elementi durante la corsa escludono il recupero. PampAI non riattiva il seguito.

`ChatFollowTest.kt:57–83,141–194` confronta R36 da sola e con PampAI per lo stop senza crescita. Con PampAI ripete dopo una crescita di 110 dp, con tocco rapido e con trascinamento mantenuto. Controlla distanza, seguito e assenza del ritorno locale dopo 90 fotogrammi. La VM dichiara 513 e 698 px conservati nei due stop. A corsa completa restano i controlli positivi di 110 dp e di 80 dp con spazio tastiera alto zero e padding di 180 dp (`ChatFollowTest.kt:100–139,250–265`). Il secondo esige sia il registro del recupero sia distanza zero.

**Limiti del giudizio.** Se il riferimento sparisce o la misura cambia nel fotogramma di conferma, il recupero locale si astiene. Che questo lasci i tasti coperti in una sequenza reale resta un’ipotesi. La prova con spazio tastiera non simula l’IME in movimento. I casi istantanei `performScrollToIndex(10)` e `dispatchRawDelta(−90 dp)` erano già documentati in `F6b1-report.md:1141–1145,1468–1472`. Da fermo a fermo manca il campione in corsa richiesto dal codice locale. Restano a P-67, fuori dal totale verde e dal verdetto.
