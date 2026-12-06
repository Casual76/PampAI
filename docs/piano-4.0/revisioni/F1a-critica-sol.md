# F12.pampai.1a · I dati al sicuro — critica indipendente

Ho esaminato il ramo `f12/1a-dati` al commit `953c704`, confrontandolo con `3be4f3e`. **Terrei il ramo fuori da `main` finché i tre rilievi gravi sono aperti.** Le azioni e le condizioni indicate come verificate vengono dal codice o dagli artefatti già prodotti. Gli effetti sul telefono sono dedotti. Non ho eseguito build, test, rete o prove su dispositivi.

## Rilievi gravi

### G1 · Grave — Il ritorno indietro può cancellare i dati senza una copia

- **Dove** — `DatabaseModule.kt:88`, `DatabaseModule.kt:95`, `DatabaseModule.kt:134`, `DatabaseRecovery.kt:50`.
- **Verificato nel codice** — `BackupResult.Failed` genera un avviso e passa allo stesso costruttore che abilita la cancellazione delle tabelle in downgrade. Il successo della copia non è una condizione per il reset. Anche la decisione «nessuna copia» si basa sulla versione letta dal solo header quando SQLite non apre. Una versione rimasta nel WAL può differire da quella dell'header. Se il downgrade riesce, il ramo di errore dell'apertura non scatta e manca un avviso specifico di reset. Il testo di `BACKUP_FAILED` assicura che le conversazioni siano ancora al loro posto.
- **Scenario dedotto** — Una versione più vecchia trova un archivio recente. La copia non si scrive per mancanza di spazio o fallisce il cambio di nome. Se SQLite riesce comunque a scrivere il reset, chat, memoria, profilo, promemoria e consumi spariscono dall'unico database che li conteneva. Lasciare proseguire una migrazione ordinaria dopo un avviso, come chiede il brief, qui autorizza anche una cancellazione.
- **Proporrei** di togliere il downgrade distruttivo automatico. Se si vuole mantenere un reset, deve partire solo con una copia verificata dello stato effettivo e deve avere un avviso dedicato. Provare una versione sul disco più nuova del Room che apre davvero, con guasto della copia, e verificare che file e dati rimangano leggibili.

### G2 · Grave — Una chiusura a metà di `moveAside` può separare il WAL dal database

- **Dove** — `DatabaseSafety.kt:27`, `DatabaseSafety.kt:153`, `DatabaseSafety.kt:170`, `DatabaseSafety.kt:189`, `DatabaseModule.kt:110`, `DatabaseModule.kt:117`.
- **Verificato nel codice** — Il file principale è il primo a essere rinominato. WAL, SHM e journal si spostano dopo, uno per volta, senza registrare l'operazione su disco. Se un passo fallisce, `undo` prova a ripristinare i file, ignora una copia di ritorno fallita e non restituisce un esito. Il chiamante può ricevere `KeptInPlace` con il gruppo diviso e prova comunque ad aprire sul percorso originale.
- **Scenario dedotto** — Il processo viene chiuso dopo il rename di `pampai.db`. Il WAL con le ultime chat o modifiche al profilo resta sul nome originale. Al prossimo avvio il codice vede che il file principale manca e apre Room senza sapere che il WAL appartiene all'archivio. Anche senza una chiusura, il WAL può non spostarsi e il ripristino del file principale può fallire. In entrambi i casi la riapertura mette a rischio la parte più recente dei dati. Lo stesso vale per un journal necessario a recuperare una transazione interrotta.
- **Proporrei** di registrare prima l'operazione, recuperarla al prossimo avvio e consentire un'apertura nuova solo dopo aver verificato il gruppo completo. Provare un'interruzione subito dopo il rename del principale e un guasto anche nel ripristino. Le prove attuali simulano un WAL bloccato con ripristino riuscito.

### G3 · Grave — La copia può risultare buona con dati vecchi o illeggibili

- **Dove** — `DatabaseSafety.kt:126`, `DatabaseSafety.kt:205`, `DatabaseSafety.kt:258`, `DatabaseSafety.kt:295`, `DatabaseBackupTest.kt:168`.
- **Verificato nel codice** — Per dichiarare la copia buona bastano la versione e il numero di righe di ogni tabella. Due conteggi falliti valgono entrambi `-1` e risultano uguali. Se la lettura dell'originale fallisce del tutto, bastano header e uguaglianza dei byte disponibili, anche se la copia è illeggibile. Ogni esito positivo avvia la rotazione. La prova senza WAL usa righe presenti solo nel WAL e quindi fa cambiare i conteggi.
- **Scenario dedotto** — Il WAL contiene soltanto un aggiornamento del testo di una chat, del profilo o dell'orario di un promemoria. Se la copia del WAL manca, viene troncata o perde gli ultimi frame validi, la versione e i conteggi possono restare uguali. La copia passa con i valori vecchi e può far eliminare una copia precedente leggibile. Una copia byte per byte di un database illeggibile conserva materiale per un recupero manuale e può ugualmente prendere uno dei due posti riservati alle copie verificate.
- **Proporrei** di ottenere una fotografia coerente con SQLite, oppure copiare un gruppo di file stabile sotto esclusione delle scritture e verificarne la corrispondenza. Riaprire la copia pubblicata e controllarne l'integrità. Una lettura fallita deve escluderla dalla rotazione. Provare anche un WAL con soli aggiornamenti a righe esistenti, un journal attivo e una riga di `aria_profile`.

## Altri rilievi

### M1 · Medio — Due processi possono contendersi la stessa copia

- **Dove** — `DataStartup.kt:125`, `DatabaseSafety.kt:122`, `DatabaseSafety.kt:140`, `DatabaseSafety.kt:277`, `DatabaseSafety.kt:305`.
- **Verificato nel codice** — Il lavoro condiviso e il singleton Hilt valgono nel singolo processo. I due APK esaminati dichiarano un solo processo per i componenti dell'app. Il nome libero si sceglie con un controllo di esistenza e la pulizia può cancellare i temporanei di un altro tentativo. Il file viene sincronizzato su disco, mentre la pubblicazione del gruppo di file e la rotazione sono operazioni separate.
- **Scenario dedotto** — Se due processi arrivano allo stesso archivio, possono scegliere lo stesso nome o rimuovere i file che l'altro sta ancora scrivendo. In caso di arresto improvviso fra i rename possono restare file laterali senza il principale. Dopo una promozione fallita anche la cancellazione di questi resti può fallire senza un avviso.
- **Proporrei** di far rispettare un solo proprietario del database o di usare un lock fra processi lungo lettura della versione, copia, apertura e recupero. Usare nomi temporanei esclusivi e riprendere la pubblicazione interrotta prima della rotazione. Aggiungere `-journal` ai resti riconosciuti da `removeLeftovers` (`DatabaseSafety.kt:289`), preservando il gruppo storico `pampai.db.v3-backup`.

### M2 · Medio — L'avvio dà il via ai chiamanti anche quando il database è indisponibile

- **Dove** — `DatabaseModule.kt:105`, `DatabaseModule.kt:120`, `DataStartup.kt:133`, `DataStartup.kt:145`, `DataStartup.kt:171`, `PampaiApplication.kt:44`, `MainActivity.kt:86`, `MainActivity.kt:119`, `Reminders.kt:213`, `Reminders.kt:291`, `ResearchWorker.kt:28`.
- **Verificato nel codice** — L'apertura tratta anche errori transitori, come un file occupato o il disco pieno, come motivo per spostare l'archivio. Se fallisce anche l'apertura successiva, restituisce comunque un Room chiuso. Il primo passo chiede soltanto il provider e può concludersi con `Ready`. I chiamanti indicati proseguono anche dopo uno stato `Failed`. Inoltre lettura e scrittura dei segni sono fuori dal blocco che produce `Failed`. Un `commit()` che torna falso viene solo registrato come avviso.
- **Scenario dedotto** — Un archivio sano ma temporaneamente inaccessibile può finire in `.broken-…`. Con il database ancora inaccessibile, l'app crea le schermate, il worker tenta il lavoro e il riavvio del telefono può saltare la riprogrammazione dei promemoria. Un futuro passo può scrivere i propri dati e vedere fallire il segno. Deve poter essere ripetuto quando si riavvia.
- **Proporrei** di distinguere gli errori transitori da corruzione e incompatibilità, pubblicare `Ready` solo dopo un'apertura riuscita e usare esplicitamente l'esito in ogni porta. Mostrare lo stato di errore fuori dalle schermate che dipendono dai DAO. Gestire anche i guasti dei segni e provare un'apertura fallita attraverso un chiamante reale.

### M3 · Medio — Una query su un database corrotto non avvisa chi usa PampAI

- **Dove** — `DatabaseModule.kt:168`, `DatabaseRecovery.kt:81`, `ChatRoute.kt:322`, `F1a-report.md:310`.
- **Verificato nel codice** — Il callback personalizzato registra la corruzione e lascia il file. Solo il catch dell'apertura alimenta `DatabaseRecovery`. La scrittura di `.recovered` ignora gli errori e usa una scrittura diretta. Al riavvio anche un marker troncato può essere letto come `RESET`.
- **Scenario dedotto** — Una pagina danneggiata si incontra entrando in una chat ore dopo l'avvio. L'app non genera il banner e il prossimo avvio può aprire il file senza leggere la pagina danneggiata. Se la corruzione viene invece riconosciuta all'apertura e il disco è pieno, dopo il riavvio può sparire proprio l'avviso del recupero.
- **Proporrei** di segnalare la corruzione anche a database aperto, fermare nuove scritture e lasciare lo spostamento a un recupero che abbia prima chiuso le connessioni. Scrivere il marker in modo atomico e provare una corruzione incontrata da una query eseguita dopo l'apertura.

### M4 · Medio — La prima apertura può ancora bloccare il gesto dell'assistente

- **Dove** — `PampaiSessionService.kt:9`, `PampaiSession.kt:55`, `AssistantRuntime.kt:123`, `AssistantRuntime.kt:209`, `DataStartupWiringTest.kt:41`.
- **Verificato nel codice** — Il servizio di sessione costruisce l'overlay e il suo costruttore chiede il runtime senza aspettare l'avvio dei dati. Il runtime dipende dai DAO e, appena costruito, avvia operazioni di manutenzione. Il grafo Hilt archiviato usa un solo provider del database con `DoubleCheck`. Il test dei campi guarda due classi e una lista di tipi ammessi. Non osserva il gesto dell'assistente.
- **Scenario dedotto** — Al primo gesto dopo un aggiornamento, l'overlay può avviare copia e migrazione sul filo principale oppure attendere lì il lock di Hilt. Una copia lenta può bloccare la risposta del sistema. Quando si aggiungeranno altri passi, la manutenzione potrà partire mentre sono ancora in corso. Non ho trovato un ciclo di attesa nel grafo attuale.
- **Proporrei** di mostrare una sessione in attesa, completare l'avvio in una coroutine e solo dopo prendere il runtime. Aggiungere una prova di avvio a processo spento da quella porta. Il residuo è già dichiarato nel report e riguarda la garanzia di questa sottofase.

### M5 · Medio — Il caricatore può lasciare il file in chiaro e dichiarare successo

- **Dove** — `KeysImportReceiver.kt:65`, `KeysImportReceiver.kt:106`, `KeysImportReceiver.kt:140`, `KeysImportReceiver.kt:151`, `KeysImportReceiver.kt:171`, `KeysImportReceiverTest.kt:116`.
- **Verificato nel codice** — Se la cancellazione e lo svuotamento falliscono, `erase` scrive comunque che il file è stato svuotato. Il chiamante non riceve l'errore. L'import dichiara «caricate» tutte le voci parse anche quando tutti i salvataggi lanciano un'eccezione. Aggiunge poi le verifiche di rete una alla volta dentro il tempo di vita del broadcast. I messaggi emessi qui usano servizi riconosciuti ed esiti sintetici. Il rilevamento dei log nelle prove usa un verificatore finto.
- **Scenario dedotto** — Un problema ai permessi o al filesystem può lasciare `keys-import.json` in chiaro con un esito positivo. Un servizio lento può esaurire il tempo del ricevitore prima che vengano salvate le altre chiavi. Il caso riguarda il pacchetto di test, con credenziali che possono essere reali.
- **Proporrei** di verificare che il file sia sparito o sia effettivamente vuoto, fare fallire l'operazione se resta in chiaro e far corrispondere l'esito ai soli salvataggi riusciti. Tenere le verifiche lente fuori dal tratto con scadenza del broadcast. Provare cancellazione e svuotamento entrambi falliti, errore di salvataggio per servizio e import concorrente con `clear`.

### M6 · Medio — Il pacchetto di prova può ancora montare scritture delle app vere

- **Dove** — `brief-comune.md:56`, `app/build.gradle:80`, `app/build.gradle:108`, `RemoteCatalogs.kt:105`, `SourceBridgePolicy.kt:88`, `RegistryBuilder.kt:101`.
- **Verificato nel codice** — `TEST_VARIANT` è configurato ma il ponte non lo legge. Il filtro del catalogo controlla le capacità del servizio e lascia passare le azioni compatibili. Se due varianti offrono gli stessi strumenti, il registro preferisce quella vera. È un limite già presente nella debug, che la nuova `prova` eredita.
- **Scenario dedotto** — Un collaudo connesso a un'app reale può inviarle una scrittura se le normali condizioni dell'azione sono soddisfatte. La firma condivisa serve proprio a permettere il collegamento.
- **Proporrei** di chiudere PA-24 prima del collaudo con strumenti verso app vere, e di provare il rifiuto al punto che invia l'azione oltre al filtro del catalogo. Il brief specifico implementa la variante e il flag in .1a. La regola comune si applica al collaudo.

### P1 · Piccolo — Due nomi di prova promettono un passaggio più ampio di quello esercitato

- **Dove** — `DatabaseBackupTest.kt:201`, `DatabaseBackupTest.kt:221`, `DatabaseBackupTest.kt:352`, `F1a-report.md:203`.
- **Verificato nel codice** — `targetVersion` cambia solo la decisione di copia, non la versione del Room. Il caso «disco pieno» apre quindi v7 con Room v7. Il caso «migrazione andata male» scrive a mano un header guasto dopo aver fatto la copia. Il test di downgrade controlla solo l'esistenza della copia. I due rossi iniziali sono credibili. In `6c779fa` l'unico cambio al codice di produzione è la visibilità di `moveAside`. Il test del nome occupato passa oggi anche perché viene scelto un altro nome. `DatabaseBackupTest.kt:291` esercita invece il fallimento sia del rename sia della copia. Gli XML locali del giro finale riportano 356 test in core, 90 in feature e 25 in app, tutti verdi. I rossi della corruzione sono descritti nel report e non li ho rieseguiti.
- **Scenario dedotto** — I test possono restare verdi anche se un cambio di schema reale cancella i dati quando la copia fallisce.
- **Proporrei** di dare ai test di oggi il nome di ciò che verificano e aggiungere i casi effettivi elencati in G1–G3. La prova di ripristino recupera i record dell'allegato nel database. I file allegati restano nella directory separata e la prova non verifica di poterli aprire.

## Cosa va bene

- Il nome storico v3 e i relativi file laterali sono esclusi dalla rotazione. Sono coperti il caso stabile, la copia con righe presenti soltanto nel WAL, il tentativo aggiuntivo dopo una copia corta e la conservazione dei byte quando falliscono subito rename e copia. I due gestori di corruzione eliminano le cancellazioni automatiche riprodotte all'apertura.
- Lo stesso `Deferred` serve le chiamate concorrenti del processo e il primo passo prende il provider su IO. I cambi fuori lista sono motivati. `MainActivity` deve ritardare la richiesta del runtime, `ChatRoute` deve distinguere gli avvisi e le due classi di test della ricerca devono passare il nuovo argomento. I loro avvii finti verificano il comportamento precedente della ricerca.
- Ho verificato SHA-256, firma uguale fra i due APK, pacchetto `dev.pampa.pampai.debug`, nome, versione `1.4.0-prova` e icona adattiva inclusa. `prova` è non debuggable, usa le impostazioni R8 della release e conserva nelle classi compilate Hilt, Room, WorkManager, i serializzatori e il FileProvider. I due ricevitori di debug sono assenti. Non emerge una regola R8 mancante dalle ispezioni statiche. Avvio, riflessione e resa dell'icona su Android restano da verificare.
- Il caricatore è nel solo `src/debug`, con `exported=true` e permesso `DUMP`. Il controllo vale per chi possiede il permesso. I valori passano per il file privato e per lo store cifrato dell'engine. Le fixture usano testi come `chiave-di-prova-groq`, e il ricevitore evita di riportare i messaggi delle eccezioni che possono contenere il testo del JSON.
