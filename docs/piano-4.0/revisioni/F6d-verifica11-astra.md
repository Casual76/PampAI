# F12.pampai.6d · Verifica 11 · Astra

18 dicembre 2026 · Critico indipendente · Solo `f3c440791556a227f15cc55e20ca2ed5a6c53155..0c91fb04f1f0b01d73d18afa4111b9e2e1794b83` su `f12/6d-piu-chat`.

## Verdetto

**Sì, si può unire la correzione della X.** Per una domanda rimasta intera nel campo, il ritaglio è escluso dalla richiesta del suggerimento e della voce già prima del controllo visivo. Vale anche a parole identiche. Il nuovo invio dal campo e «Riprova» usano la foto aggiornata. Non ho individuato regressioni bloccanti introdotte dal delta.

**Resta aperto un rischio di riservatezza nel controllo visivo di un invio esplicito già avviato** (rilievo 1). Lo tratterei con priorità alta prima di dichiarare che togliere una foto impedisce ogni successiva lettura esterna. Il percorso esisteva sulla base. Non richiede una X né un suggerimento.

## Cosa ho verificato direttamente

- Ho controllato ramo e HEAD, letto la differenza dei nove file, confrontato la base, seguito i chiamanti e letto i test e le ultime sezioni di `F6d-report.md` (1248–1347). `git diff --check f3c44079..0c91fb04` è uscito con codice 0.
- Ho verificato la base comune `3cefa530` con `fix/prova-ritaglio@60e43b46` e letto la simulazione a tre alberi con `git merge-tree 3cefa530 0c91fb04 60e43b46`. Nessun marcatore di conflitto. L'unico file modificato da entrambi i rami è `ChatComposer.kt`, già diverso prima di questo delta. La .6d interviene su campo e invio, l'altro ramo sulla durata del file temporaneo in `CropDialog` (950–972 sul ramo del ritaglio). Restano il callback e il nuovo oggetto restituito all'esportazione. Compatibilità statica, nessuna unione eseguita.
- Nessun dispositivo, compilazione, test eseguito da me, VM, servizio o accesso a un provider. I passaggi sotto sono deduzioni sul codice. Le righe si riferiscono a `0c91fb04` salvo diversa indicazione.

## Rilievi e obiezioni

### 1. Una foto rimossa può ancora raggiungere il modello di supporto · preesistente, priorità alta

`ChatViewModel.kt:1197–1207,1226–1231,1244–1251,1391–1403,2013–2027` controlla la presenza degli oggetti prima del controllo preliminare e prima della consegna. Questo chiude sia la rimozione durante il caricamento del modello sia l'invio finale con i vecchi byte. Tuttavia `SendAdmission.kt:7–11` ricontrolla la validità solo al ritorno da `preflight`. Dentro, `AssistantRuntime.kt:398–400,1075–1079` ricostruisce il contesto, poi `ImageInterpretationCache.kt:16–28` percorre le immagini in sequenza. Per ogni immagine fuori cache, `ModelSelection.kt:153–165` può avviare una chiamata distinta al provider. La rimozione o il ritaglio in `ChatViewModel.kt:2132–2149` non interrompe quel ciclo.

**Prova suggerita.** Usare un supporto finto, cache vuota e due immagini A e B diverse, assenti dalla cronologia. Dopo la X inviare dal campo, sospendere la prima risposta del supporto su A, rimuovere B o sostituirla con B2, poi liberare A. Registrare i byte di ogni chiamata e la coda finale. Mi aspetto una nuova chiamata con la vecchia B e nessun turno consegnato. La chiamata B inizia *dopo* la rimozione. L'obiezione che una chiamata già partita sia irrevocabile vale per A. La prova in `TakenBackTest.kt:414–434` sostituisce il controllo o ne conta gli ingressi, quindi non osserva questa sequenza. Suggerisco di invalidare la preparazione interessata e ricontrollarla prima di ogni nuova lettura esterna. Ripetere con «Modifica» e con eliminazione della chat durante A.

### 2. Annullare una modifica può lasciare la foto libera · caso limite già presente, da confermare

`ChatComposer.kt:183–190,778` svuota il testo se coincide con l'originale e toglie la modalità modifica. Non passa da `beforeRewrite`. Se la modifica aggiungeva solo una foto, l'originale salvato può avere lo stesso testo senza quella foto. A campo vuoto `ChatViewModel.kt:1200–1202,1296,1383–1384` non riconosce più la domanda intera. Il ritaglio rimasto visibile diventa disponibile all'invio indipendente. La condizione di testo intero era già sulla base. Qui non serve correggere una parola a mano.

**Prova suggerita.** Modificare un messaggio lasciando identico il testo, aggiungere una foto, fermare prima del salvataggio, riprendere con la X, ritagliare, toccare «Modifico il messaggio», poi un seguito disponibile. Controllare testo, vassoio e allegati al primo ingresso in `preflight`. Se annullare deve anche restituire la domanda alla bolla, occorre trattare esplicitamente questa azione. Non attribuisco al delta la scelta su cosa conservare all'annullamento.

### 3. Seconda X mentre si prepara un invio · foto protetta, pillole ancora condivise

`ChatViewModel.kt:1197–1217,1235–1237,1326–1346,1356–1367` fissa foto e domande prima dell'attesa del modello. Una seconda X durante l'attesa non aggiunge la foto alla prima richiesta e la chiusura usa le domande catturate, anche con due testi uguali. Le pillole sono lette dopo l'attesa usando l'elenco precedente. Sospendere `loaded`, avviare un invio semplice, riprendere una bolla con «Cerca sul web» e foto, liberare `loaded`. Verificare che il primo invio possa prendere la pillola e spegnerla lasciando la foto al secondo. È la nota 3e della verifica 10, già sulla base. Anche il ripristino delle pillole originarie tornando in bolla resta invariato. La rimozione della foto ora invece è definitiva.

## Altri percorsi controllati per lettura

- **Testo uguale e voce.** `ChatRoute.kt:450–453,476–491,702–705` e `PampaiRoot.kt:544` distinguono i tre invii da suggerimento dall'invio del campo. Se Aria lavora, i suggerimenti di pagina aggiungono testo. La voce esclude le domande intere prima della trascrizione. Foto libere e bozza cambiata a mano seguono la regola richiesta. La cronologia può fornire altre immagini al supporto (`ConversationsRepository.kt:1025–1034`). Per verificare la riservatezza occorre distinguere i byte del ritaglio da quelli già salvati.
- **Due domande, ritagli e seconda X dopo errore.** `PendingAttachment` usa identità di oggetto (`Attachments.kt:19–24`). `TurnQueue.kt:98–105,178–185` aggiorna solo il file ancora presente nel gettone trattenuto, anche dopo l'assegnazione dell'id. Nome e byte uguali non fondono oggetti distinti. `ChatViewModel.kt:1363–1366,2141–2149` aggiorna la copia locale e scioglie anche il vecchio legame della bozza corretta quando la foto parte. Il successivo errore può così consegnarla al secondo gettone. Due domande identiche ancora intere risultano entrambe presenti finché rimane un paragrafo identico. È il criterio testuale preesistente.
- **Modifica e invio.** `ChatComposer.kt:175–180,717–732` e `ChatViewModel.kt:1284–1288,1356–1362,1998–2030` restituiscono la domanda intera prima della riscrittura. Per una modifica si controlla l'intero vassoio selezionato, anche quando il confronto con le foto salvate riduce i nuovi allegati. Un vecchio oggetto sostituito fa fallire la consegna e il campo non viene svuotato.
- **Cambio chat, ricreazione, annullamento e cancellazione.** `ChatViewModel.kt:386–393,1012–1015,1157–1159,1263–1268,1299–1310,1604–1609,1750–1763,1822–1826,1950–1954` e `AssistantRuntime.kt:610–624,647–665` distinguono restituzione, ripresa per gettone e rimozione. Il cambio esplicito invalida la preparazione. Lo Stop del testo in preparazione cancella il lavoro del composer (`ChatComposer.kt:770`), la voce ricontrolla anche la generazione (`VoicePreparation.kt:17–38`). Dopo la cancellazione, il cambio pagina e l'inizio di un nuovo invio eliminano gli allegati dimenticati. La ricreazione coperta mantiene vivo il processo. Suggerisco anche una prova con due X, rotazione, rimozione di una foto e «Riprova» di entrambe, controllando ordine e byte.

## Peso delle prove ricevute

`557ea464` cambia solo test e da `5a8a139f` a HEAD cambia solo il report. Il report (1320–1337) registra 10 fallimenti su 34 sulla base, due ulteriori prove rosse separate e 232 superate nel lotto finale. Non ho trovato nel worktree gli XML del lotto per ricontarli. Ho letto in particolare `EmptyPageTest.kt:714–740` (tocco Compose omonimo e invio successivo), `TakenBackTest.kt:263–434` e `ParallelRuntimeTest.kt:974–994`. Diversi test chiamano `send("Altro")` senza il flag del suggerimento. Provano l'esclusione per testo diverso. La prova Compose copre il flag reale sulla pagina vuota. Aggiungerei la stessa verifica su seguito e luogo, oltre alla prova del rilievo 1. Il lotto descritto non certifica l'editor integrato, la morte del processo o le chiamate effettive del supporto.
