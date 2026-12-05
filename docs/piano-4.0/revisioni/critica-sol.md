# Critica indipendente del piano PampAI 4.0

**Esito** — Rivedere il piano prima dell’approvazione. I problemi più urgenti riguardano il recupero dei dati, la spesa, la memoria cancellata e i limiti del servizio per le altre app.

Ho letto il piano, il brief, le tre analisi e le scelte del 27 novembre. Ho controllato i sorgenti di PampAI a 9a435ae, del ramo lavoro/contesto-anello a b6244f2 e dell’engine R29 a 217c2d52bf227bfef9ddc676bd4ecccb7ec72d8d. Ho consultato i piani locali di Archive, Keyboard e Mail. **Codice** indica una verifica statica, **Fonte** un documento e **Deduzione** una conseguenza attesa. Build, prove di esecuzione, rete e dispositivi sono rimasti fuori dalla revisione.

Nei riferimenti, C/, F/ e A/ indicano i package principali di core-assistant, feature-assistant e app in PampAI. AI/ e BR/ indicano i package Kotlin di engine-ai e engine-ai-bridge/…/assist in R29. Le righe citate appartengono a queste versioni.

## Rilievi gravi

### G1 · Grave — La copia di sicurezza promessa per Room v7 non esiste

- **Dove** — §2.1, PA-14, .2, .3, .17 e §12.
- **Codice** — C/di/DatabaseModule.kt:53–69 tenta la copia, apre Room e in caso di errore sposta i file e apre un database vuoto. La copia si chiama pampai.db.v3-backup e la funzione ritorna se la versione è diversa da 3 (:106–125). Se rinominare un file rotto fallisce, :136–139 tenta di copiarlo e cancella l’originale anche se la copia fallisce. Il downgrade è distruttivo (:73–80). La versione effettiva è 7, con migrazioni automatiche 4→7 (C/db/PampaiDatabase.kt:416–422).
- **Deduzione** — Un disco pieno o una migrazione v7 fallita possono lasciare una cronologia vuota e nessuna copia ripristinabile. MigrationTestHelper da solo salta il percorso che dovrebbe mettere al sicuro i dati.
- **Proposta** — Assegnare la correzione a .1, prima della prima migrazione. Provare l’apertura reale dell’app con dati inventati in un DB v7 anche nel WAL, la copia verificata e il recupero con copia o migrazione interrotta. Evitare il ripiego su un APK più vecchio. Verificare anche rami della chat, allegati, consumi, operazioni e richieste pagate in sospeso. Gli allegati sono anche file fuori dal DB (C/db/ConversationsRepository.kt:718–746).

### G2 · Grave — Il selettore già presente può scavalcare «Solo modelli gratuiti»

- **Dove** — §4.2, PA-05/06/13, .1, D1 e P-08.
- **Codice** — Il default è davvero acceso e vale per OpenRouter. ProviderFactory.build filtra chat, profondo, router e riserve in fase di costruzione, senza riscrivere le scelte. Senza gratuiti il client genera un limite locale, e un altro servizio può ancora rispondere (AI/keys/AiModelStyle.kt:272–295,323–335 e AI/provider/ProviderFactory.kt:73–105,120–141). Dopo la costruzione, PampAI rimette il modello scelto con pinTo oppure override.chatModel (C/runtime/AssistantEngine.kt:649–665 e C/runtime/ModelSelection.kt:135). L’aiuto per le immagini passa al client il proprio ID di modello (ModelSelection.kt:93–109). Se c’è un gratuito utilizzabile, il client costruito è quello normale. La funzione applyModelStyle riscrive a sua volta i modelli globali (AiModelStyle.kt:298–320).
- **Deduzione** — Portare il codice com’è può mandare una richiesta a pagamento con l’interruttore acceso. Cambiare solo il default o verificare una chat ordinaria lascia aperti chip, rigenerazione e passaggi ausiliari. Un ID salvato di prezzo sconosciuto non dimostra che l’utente abbia scelto di pagare.
- **Proposta** — Applicare il limite al modello effettivo prima di inviarlo, anche dopo le scelte locali. Provare chip salvato, «Rigenera con…», aiuto immagini, riserve e catalogo mancante. Per D1 gestire a parte nuova installazione, scelta esplicita, ID sconosciuto e migrazione già fatta. Tenere separata la migrazione della preferenza dalla riapplicazione di uno stile.

### G3 · Grave — D4 promette esiti che l’interruttore da solo non dà

- **Dove** — PA-09/14, §4.1, .2, .3 e D4.
- **Codice** — historyKeepsTurnContext decide come salvare il primo messaggio dello scambio. Gli altri messaggi e la risposta restano (AI/orchestrator/AiOrchestrator.kt:1232–1248). Il riassunto legge anche risposte, risultati degli strumenti e riassunti precedenti (AI/orchestrator/Conversation.kt:275–302 e AiOrchestrator.kt:1196–1229). Il replay riprende gli scambi già salvati (Conversation.kt:198–229). Oggi PampAI esclude dal replay i turni marcati come privati e segue il ramo attivo dell’albero (C/db/ConversationsRepository.kt:613–642).
- **Deduzione** — Il ricordo può sopravvivere al riassunto se è citato nella risposta o nei risultati dei tool. Cambiare flag non cancella le copie già scritte. Salvare tutti gli scambi senza una politica può anche riusare un riassunto del ramo sbagliato, reintrodurre dati che la chat attuale esclude o duplicare allegati binari in Room.
- **Proposta** — Separare contesto del singolo turno e storia da riusare. Definire cosa non serializzare, come ricostruire gli allegati da riferimenti, come associare riassunto e scambi al ramo e cosa invalidare quando si revoca un dato. Provare riavvio, modifica, rigenerazione, provenienza privata e cancellazione prima e dopo il riassunto. D4 deve distinguere i messaggi visibili dalle copie tecniche che Aria può riusare.

### G4 · Grave — La chat «temporanea» attuale conserva dati

- **Dove** — .4a, .4c, .15, .17 e §12.
- **Codice** — AssistantEngine crea una riga Room anche per una conversazione temporanea, poi salva domanda, risposta parziale e tracce (C/runtime/AssistantEngine.kt:219–253,437–445). UsageRepository salva errori che possono includere providerMessage (C/usage/UsageRepository.kt:49–70,117–127). R29 esclude il 5 dal registro ordinario e passa ToolsNone, history e prompt all’esecutore. In full salva la domanda senza il testo del campo e la risposta così com’è (BR/AiAssistHost.kt:936–958,1083–1103,1781–1793).
- **Deduzione** — Riutilizzare «temporanea» viola history = none anche se la UI non mostra nulla. Con full, la risposta o un log può contenere testo ripreso dal campo. Il testo può restare in RAM per la consegna o nei temporanei audio fino alla pulizia. La lettura del codice locale non dimostra la conservazione dei fornitori.
- **Proposta** — Prevedere già in .4a un percorso senza scritture di contenuto. In .4c usarlo per scrittura, incognito e dettatura. Per full chiarire con Keyboard come rendere sicura la risposta persistita se cita il campo. Usare un testo fittizio riconoscibile anche in errori e output che lo ripetono. Controllare DB, WAL, indice, report, registri, ricordi e temporanei dopo annullamento, scadenza e riavvio. Salvare solo i metadati ammessi per spesa e ricevuta tecnica. Nell’informativa dire quando testo o audio arrivano a un provider. [Keyboard, decisioni D-16/D-24/D-25](<C:/VibeCoded Projects/Fluid-keyboard/PIANO.md:185>)

### G5 · Grave — Il consenso e la cornice non applicano i limiti dei tool

- **Dove** — PA-16, .4a–.4d, P-02 e .18.
- **Codice** — Per il 3 l’ospite passa la modalità all’esecutore (BR/AiAssistHost.kt:319–343). File, chat di tastiera e pulizia di dettatura ricevono ToolsNone (:765–775,936–947,1425–1439). AiAssistWriting.prompt monta i prompt v5 (BR/AiAssistWriting.kt:74–110). Nel motore di oggi il comando rapido può precedere perfino la scelta del provider (C/runtime/AssistantEngine.kt:257–270). Su testo di posta D-52 ammette al più strumenti **di lettura** di Mail. ToolsCallerOnly, citato in P-02, limita l’app e non distingue letture e scritture.
- **Deduzione** — Il catalogo «tool dell’app più ricerca di altri» di .4a, se applicato in generale, dà più poteri del contratto. .4a da sola non sblocca le domande su posta. Nelle continuazioni di Archive serve inoltre riconoscere le uscite di dati, che il nome «lettura» di uno strumento non esclude.
- **Proposta** — Mettere nel brief di .4a una tabella con compito, provenienza e capacità autorizzate. Applicarla all’ammissione e subito prima della chiamata, includendo precaricamento, ricerca, comandi rapidi, connettori, web, lettura e scrittura della memoria. Per Mail con dati non fidati ammettere al massimo letture di Mail senza uscite verso destinazioni estranee. Provare rifiuto, revoca mentre la domanda attende e continuazione. Per Archive distinguere la richiesta dal visore dalla continuazione avviata in PampAI. In P-02(a) mantenere il formato condiviso per il 3, riusando la cornice iniziale del piano. [Mail, D-52](<C:/VibeCoded Projects/Pampa mail/docs/piano-4.0/piano.md:81>) [Archive, D-36](<C:/VibeCoded Projects/Pampa archive/PIANO.md:99>)

### G6 · Grave — La scadenza di Archive può lasciare la copia sul disco

- **Dove** — PA-15, .4b e .17.
- **Codice** — DirectoryAiAssistFileStorage.delete ignora l’esito di File.delete() (BR/AiAssistChats.kt:139–146). expireIfDue recupera anche un’eccezione di cancellazione e poi scrive il record con file = null (BR/AiAssistHost.kt:455–482). Il rinnovo della scadenza nel flusso esterno è esplicito (:740–751), mentre chatQueue si occupa di mettere in fila i turni (:180–187).
- **Deduzione** — Se il disco rifiuta la cancellazione, la pulizia successiva non ha il riferimento per riprovare. Una copia fatta altrove, per esempio negli allegati ordinari o nello storico serializzato, sfuggirebbe alla scadenza. La prova del piano verifica il caso riuscito.
- **Proposta** — Aprire una richiesta engine per conservare un riferimento da riprovare, oppure assegnare a .4b un controllo verificato delle copie rimaste. Rinnovare il termine anche se l’ultima domanda con il file parte da PampAI. Provare pulizia concorrente a una domanda, cancellazione che fallisce, riavvio, rimozione manuale e rimando del file. Tenere domanda e risposta come deciso. [Archive, D-35](<C:/VibeCoded Projects/Pampa archive/PIANO.md:98>)

### G7 · Grave — Manca una consegna identificabile che sblocchi Archive in produzione

- **Dove** — §2.1/2.3, .4a–.4c, .17, D5, D7 e brief :49–64.
- **Codice** — Con la configurazione di serie, un client di sviluppo prova la debug prima e ripiega sul pacchetto vero se non risolve il primo. Un client di produzione cerca il pacchetto vero. Le scene del finto in galleria possono fissare un altro ospite (BR/AiAssistClient.kt:43–75,98–117,1029–1045 e sample/…/F9p1Scenes.kt:368–376). Il provider controlla firma e pacchetto. Le eccezioni note R29 sono nominative (BR/AiAssistHostProvider.kt:87–100 e BR/AiAssistPolicy.kt:38–57,80–83).
- **Fonte e deduzione** — .4b sblocca il collaudo con Archive, ma la debug non sblocca la sua uscita. D-32 richiede il file sulla coppia che verrà distribuita. Il piano colloca l’installazione della vera alla fine e lascia .17 in attesa di richieste engine senza data. «Una domanda da un’app vera (le build di sviluppo)» non indica quale variante chiami quale ospite.
- **Proposta** — Separare consegna al team cliente, integrazione verificata e rilascio coordinato. Mantenere intatta la vera di Alessio. Provare la coppia firmata di produzione in un ambiente dedicato con dati inventati. Nel collaudo dev fissare l’ospite a dev.pampa.pampai.debug e provare anche quando manca. Concordare se occorre anticipare il servizio distribuibile o se le uscite saranno congiunte. [Archive, D-32](<C:/VibeCoded Projects/Pampa archive/PIANO.md:95>)

### G8 · Grave — Il limite di richieste non garantisce il tetto di spesa di PampAI

- **Dove** — .4a, .4d, .9, §9 e .17.
- **Codice e fonte** — R29 limita a 2 richieste simultanee per app, 4 totali, 30 partenze al minuto per app, 24.000 caratteri in ingresso, 32.000 in uscita e timeout ordinario entro 1–120 secondi (BR/AiAssistHost.kt:51–70,1713–1719). La chat locale passa da RuntimeBudgetCoordinator.foreground prima di eseguire il motore (C/runtime/AssistantEngine.kt:153–167). Il coordinatore riserva e salda tentativi (C/runtime/RuntimeBudgetCoordinator.kt:122–146). Il vecchio piano assegnava esplicitamente lo stesso coordinatore alle richieste esterne (:283–289).
- **Deduzione** — Un esecutore che aggiunge solo un contatore può contabilizzare dopo la spesa e aggirare i tetti durante richieste concorrenti. Il 429 del provider viene dopo l’ammissione.
- **Proposta** — Assegnare a .4a l’ammissione per costo prima di ogni tentativo, con la stessa politica di riserva della chat. Includere sintesi, riprove e servizi ausiliari, e in .4c dettatura e pulizia. Definire cosa succede quando la spesa di una chiamata interrotta è incerta. Provare chat e più app insieme. Per Mail verificare avviso all’80% e blocco al 100%. [Mail, AI-06](<C:/VibeCoded Projects/Pampa mail/docs/piano-4.0/piano.md:118>)

## Rilievi medi

### M1 · Medio — .4b dipende da scelte di modello che compaiono solo in .9

- **Dove** — §5–6, .4b, .4c e .9.
- **Codice** — L’ospite richiede all’app AiAssistFileModels.capabilities(caller, chatId) e ricontrolla la compatibilità quando esegue la domanda (BR/AiAssistChats.kt:185–196 e BR/AiAssistHost.kt:740–752). fileTokens riduce il budget della storia. nativeDocuments sceglie la modalità PDF della richiesta (AI/orchestrator/AiOrchestrator.kt:175–184,703–708,1182–1188).
- **Proposta** — Consegnare in .4b la selezione del profondo, il profilo dei formati compatibili e il ripiego su testo. Consumare le stesse scelte in .9. In .4c dichiarare cosa rende pronta la dettatura e provare assenza di STT, fallimento della pulizia, solo testo e limite WAV di 5 minuti (BR/AiAssistHost.kt:1154,1293–1362 e BR/AiAssistDictation.kt:94–98). Assegnare ai due pacchetti anche dipendenze e file Gradle.

### M2 · Medio — Il piano sottostima i file condivisi e i pacchetti

- **Dove** — PA-14, §5–6, §8 e brief :20–31.
- **Fonte e deduzione** — .3, .4a, .4b, .4c e .19 insistono su Room. .4a e .9 condividono impostazioni di consenso, consumi e navigazione, quindi dire che .9 tocca altri file mentre si integrano .4b–.4c vale solo per una parte della sua consegna. .4b e .4c aggiungono store e capacità allo stesso ospite, e cambiano il manifest dichiarato in .4a benché manchi dal loro elenco dei file. .4b e .6 devono concordare come la chat «Dalle app» si apre e si continua. La stima «40» non è ricostruibile dalla tabella, dove quasi tutte le voci grandi hanno solo un minimo.
- **Proposta** — Assegnare proprietà e ordine per manifest, schema, runtime, consumi e navigazione. Tenere .4a → .4b → .4c con prove intermedie. Anticipare da .9 solo l’interfaccia comune necessaria. Distinguere almeno esecutore/permessi e dati/interfaccia per .4a, file e continuazione per .4b, privacy/scrittura e dettatura per .4c. Per .4d stimare a parte contratto, conferma tra app e collaudo con Mail. Indicare intervalli e quali revisioni o prove inter-app sono incluse.

### M3 · Medio — La parità di ClasseViva e il trasloco delle chat hanno consegne diverse

- **Dove** — §2.3, .18, .19 e P-04.
- **Codice e fonte** — ClasseViva è in AllScopes, che non include file (BR/AiAssistPolicy.kt:117,134–146). Le scelte approvano sia la domanda dall’allegato sia la possibilità di leggerlo partendo da PampAI. analisi-ecosistema.md:24–27 distingue le direzioni, ma il piano nuovo nomina un’estensione file solo per Mail. Il vecchio .19 chiede consenso e riscontro prima che ClasseViva tolga la copia (artifacts/ecosistema/f12/pampai.md:558–575).
- **Proposta** — Assegnare un lavoro preciso per l’ambito file di ClasseViva, con prova dal visore e prova dall’URI del tool richiesto in PampAI. Per P-04 legare identità e permessi al chiamante verificato e confermare quali ID sono stati salvati per intero. Un conto aggregato non basta a recuperare una risposta persa o un invio parziale. Provare la cancellazione lato ClasseViva solo dopo il riscontro durevole. Chiarire se il formato durevole comune è l’unica dipendenza da .4b, così da poter riusare lo store senza attendere il visore di Archive. [Scelte ClasseViva del 27/11](<C:/Users/casua/.t3/worktrees/fluid-engine/t3-8663befb/artifacts/ecosistema/f12/risposte-alessio.md:74>)

### M4 · Medio — Consenso, memoria e archivi devono concordare sulle revoche

- **Dove** — PA-15, .3, .4a, .6 e .14.
- **Codice** — AiAssistHost.forget azzera i consensi e ferma le richieste (:240–244). Il sistema delle proposte distingue setAppBlocked, forgetFromApp e forgetFromGrant (engine-ai-memory/…/AiMemoryBook.kt:530–550,598–608). Il provider rifiuta Denied sull’app, mentre il resto lo lascia alla memoria (BR/AiAssistHostProvider.kt:128–150). Il profilo importato può avere provenienza e prove distinte (AiMemoryBook.kt:710–774).
- **Proposta** — Dire cosa fanno «Dimentica l’app», «Togli cronologia», «Togli i ricordi» e «Revoca la fonte». Stabilire quali operazioni aggiornano indice, copie, cache e notifiche pendenti. Distinguere permesso di **proporre** ricordi e permesso di **usare** nel prompt ricordi personali mentre si parla con un’altra app. Trasferire i dati derivati mantenendo revoca ed esclusioni della fonte. Provare revoca tra estrazione e commit, import a metà, avvio ripetuto e assenza di reinserimento dalle tabelle vecchie.

### M5 · Medio — La precedenza fra le scelte di modello resta indefinita

- **Dove** — PA-05/12/13/19, .1, .2 e .9.
- **Codice** — Oggi la scelta di ragionamento per conversazione precede «Automatico», che quando è spento legge settings.thinking (C/runtime/AssistantEngine.kt:379–388). Lo stile riscrive a sua volta la preferenza di ragionamento (AI/keys/AiModelStyle.kt:307–320). Cambiare soltanto pinTo lascerebbe il ramo override che fissa anche il router. E il modello del router può essere la stessa chat, se manca un classifierModel (AI/provider/ProviderFactory.kt:21–34).
- **Proposta** — Definire la precedenza fra conversazione, impostazione esplicita, stile ed euristica. Conservare il livello esplicito già salvato finché l’utente conferma uno stile o il passaggio ad Automatico. Decidere il comportamento in assenza di router piccolo, incluso il riassunto locale. Provare verifica di una nuova chiave, stile «Su misura», chip per conversazione, failover e selezione delle attività. PA-19 è tecnica. Il setter di routing esiste (AI/keys/AiSettingsStore.kt:289), e la pagina può conservare il valore di serie rendendolo controllabile. [Scelte F9.12 del 29/11](<C:/Users/casua/.t3/worktrees/fluid-engine/t3-8663befb/artifacts/liquid-glass/sessioni/f9-12/rapporto.md:38>)

### M6 · Medio — Il banco e il contatore possono usare dati diversi dalla richiesta vera

- **Dove** — PA-02/03, .1, .2, .18 e P-09.
- **Codice** — Il limite di otto scambi passa sia da AssistantEngine.kt:708 sia da ConversationsRepository.kt:603, che serve il controllo prima dell’invio. Il ramo dell’anello ha anche un proprio percorso di stima a bozza vuota (AssistantEngine.kt:826–869 a b6244f2). In R29 AskResult offre lastCallUsage, lastCallModel e lastCallContextWindow. servedModel è letto a livelli sottostanti (AI/orchestrator/AiOrchestrator.kt:68–75,734–737,941–947).
- **Proposta** — Usare gli stessi dati per bozza, primo invio e completamento. Se P-09 resta opzionale, dichiarare quali valori sono stime e provare i cambi di allegati, ramo e modello effettivo. Fissare prima del banco reale riferimento, fixture, modello quando possibile, tetto di spesa e trattamento di 429 e risultati mancanti. Applicare strictToolExecution alle invocazioni effettive e aggiungere i test quando nasce ogni percorso. In .1 c’è un solo AskInput in produzione (C/runtime/AssistantEngine.kt:395–428) e c’è il percorso distinto dei comandi rapidi.

### M7 · Medio — Il collaudo non prova ancora firma e migrazione delle chiavi

- **Dove** — §10, .4a–.4c, .17, D7–D8 e brief :49–72.
- **Codice** — app/build.gradle:72–90 firma la debug con la chiave di distribuzione solo quando configurata. Il provider avverte che Robolectric risponde «uguali» al confronto di firme (BR/AiAssistHostProvider.kt:165–167). L’Activity per l’apertura deve collegarsi a AiAssistChatLink.resolve(activity), che controlla chiamante, firma e proprietà (BR/AiAssistChatLink.kt:30–46). R29 conserva ai_keys, alias fluidengine.ai e formato v1, con implementazione Keystore cambiata (AI/keys/AiKeyStore.kt:26–28 e AI/keys/SecretCipher.kt:25–43,68–69).
- **Proposta** — Provare su due processi reali il rifiuto di firma errata, pacchetto escluso e chat di un altro proprietario, oltre ai percorsi positivi. Esplicitare l’istanza unica dell’ospite, l’autorità, le firme previste nei due versi del ponte e le prove con client e host di versioni diverse. Per il Keystore installare prima **1.4 debug**, poi aggiornarla con **4.0 debug con stesso ID e firma**, usando una chiave di prova. Inserirne una nuova direttamente nella 4.0 salta la migrazione.

### M8 · Medio — La consegna tecnica e le prove finali hanno criteri impliciti

- **Dove** — PA-01, .1, .6/.7, .16/.17 e brief :3–4,76–80.
- **Fonte** — La regola comune chiede di finire F7–F11 prima delle app e di adottare solo commit già spinti (risposte-alessio.md:5–8). Il piano marca .1 «pronta» senza registrare la verifica di questa condizione. Diversi pacchetti rimandano con «Come il 27/11» alle vecchie prove, e .17 attende tutte le consegne. Il brief permette all’incarico del singolo pacchetto di avere precedenza senza distinguere i vincoli sui dispositivi. Per le opzioni rimanda al §5, mentre sono nel §4.1. I 242 nomi sono stati controllati per nome, come spiega analisi-engine-ui.md:5–8.
- **Proposta** — Registrare lo stato di F7–F11 e la raggiungibilità del commit al via reale. Riportare negli incarichi le condizioni di uscita pertinenti, incluso come si misurano i 120 FPS su hardware. Dire esplicitamente quali consegne dipendenti dall’engine bloccano quale uscita. Tenere ferme le regole sui dati e sull’identità del dispositivo. Confermare gli obblighi di distribuzione e disponibilità dei sorgenti al gate di rilascio, oltre alla riga licenze (skill/fluid-engine/SKILL.md:196–212).

### M9 · Medio — «Dalle app» deve sapere quando la richiesta parte in sottofondo

- **Dove** — PA-15, .4a, §9 e .17.
- **Codice** — AiAssistCall e AiAssistHistoryEntry non hanno un campo dedicato alla provenienza in sottofondo (BR/AiAssistModel.kt:686–714,795–808). Il callback della cronologia è sincrono e deve tornare presto (:814–823). L’ospite può inviare la fine prima che il callback scriva il registro, e raccoglie gli errori di registrazione senza rimandarli al client (BR/AiAssistHost.kt:1781–1793).
- **Proposta** — Concordare con Weather un segnale esplicito, con un’estensione del contratto se serve nel ponte. Evitare di classificare per orario o per stringa della domanda. Stabilire come segnalare la mancata scrittura e provare richiesta periodica con e senza consenso, risposta meteo di ripiego, scrittura interrotta e ricomparsa dopo riavvio (analisi-ecosistema.md:36–42).

### M10 · Medio — I lavori lunghi hanno bisogno di una prova di ripresa e di un responsabile lato PampAI

- **Dove** — .5, P-10 e P-13.
- **Fonte e deduzione** — Il vecchio .5 assegna a PampAI budget per cartella, tentativi e richieste pagate (artifacts/ecosistema/f12/pampai.md:311–322), ripresi nel nuovo piano ma senza condizioni di uscita. P-13 assegna il contratto dei lotti all’engine e la fase a Mail. Il tetto per i lotti resta di PampAI, secondo lo stato M-31 (artifacts/liquid-glass/sessioni/mail/piano-f4-f10/stato-richieste.md:173).
- **Proposta** — In .5 provare audio oltre cinque minuti, perdita e nuova concessione dell’URI, ripresa dopo arresto del processo, annullamento, spesa incerta senza ripetizione automatica e tempi per parola riconosciuti da Notes. Per M-31 lasciare il rinvio già previsto e indicare chi consegnerà la metà PampAI, con budget separato e senza cronologia.

## Rilievi piccoli

### P1 · Piccolo — Due nomi del catalogo sono fuorvianti

- **Dove** — §1, §4.3, .6 e .12.
- **Codice** — FluidComposerInField.kt espone fluidAssistantField (:96–110). «Chiedi ad Aria» monta già la Perla tramite FluidAskAriaState.kt:685. Chat e overlay propri di PampAI devono collegarla. Ho riscontrato anche FluidDrawer (:306), FluidAdaptiveNavigation (:562), FluidRevealingText (FluidTextReveal.kt:216), FluidUpcomingRemindersPage (FluidNotifyPages.kt:477), FluidReminders (FluidReminders.kt:162) e FluidFileViewer (FluidFileViewer.kt:116).
- **Proposta** — Usare nomi pubblici e moduli nei brief. Per P-05 e P-07 dare una scadenza con il ripiego locale già previsto. Per P-06 serve il solo ritaglio prima di accettare .6. P-01 è utile e può restare facoltativa se il banco locale copre gli stessi confini di servizio.

### P2 · Piccolo — Il permesso voce è corretto, la prova va precisata

- **Dove** — PA-04, §4.2 e .1.
- **Codice** — Il manifest di PampAI riceveva il permesso da engine-ai (app/src/main/AndroidManifest.xml:4). R29 lo toglie da AI e AI UI, mentre engine-audio lo dichiara ancora (engine-ai/src/main/AndroidManifest.xml:3–7, engine-ai-ui/src/main/AndroidManifest.xml:3–5 e engine-audio/src/main/AndroidManifest.xml:5). PampAI non include quel modulo all’aggancio (settings.gradle:27–35).
- **Proposta** — Dichiararlo nel manifest app, verificare il manifest risultante e provare concessione e diniego su chat e overlay. Chiarire che ricevere un WAV dalla tastiera usa un permesso URI.

### P3 · Piccolo — Il richiamo a «Cerca in Pampa» va assegnato

- **Dove** — .2, .3 e .18.
- **Fonte e codice** — Il piano del 27/11 :590 assegnava «Cerca in Pampa» come strumento a .2. La ricerca di altri strumenti del piano nuovo è una funzione diversa. Il ponte ha già FluidSearchBridge.ToolName = "cerca_in_pampa" (engine-search/…/FluidSearchBridge.kt:70). Il prestito del modello da Gallery è una scelta per quell’app. L’uso in memoria era facoltativo per PampAI.
- **Proposta** — Assegnare le fonti e la prova della ricerca fra app, oppure rendere esplicito il rinvio. La ricerca per parole per la memoria può proseguire durante l’attesa.

## D1–D8 e decisioni da confermare

| Domanda | Valutazione e raccomandazione |
|---|---|
| D1 · Modelli gratuiti | Scelta di spesa necessaria. Prima correggere G2. Formulare A come conservazione di una scelta a pagamento **riconosciuta e confermata**, B come avvio in modalità gratuita con avviso, C come conservazione dell’accesso a pagamento per chi aggiorna. Raccomando A con il filtro attivo nei casi incerti. |
| D2 · Icona | La raccomandazione nuova è opposta a quella dell’analisi IA (:496–500). Il piano precedente dice che l’icona resta PampAI. Nelle risposte del 27/11 ho verificato la distinzione app/chatbot, senza trovare un voto specifico sull’icona. Conservare quella esistente come base. Per cambiarla, mostrare le due icone fianco a fianco. |
| D3 · Lingua | Le opzioni sono diverse. Raccomando l’italiano uniforme perché oggi l’app è italiana, spiegando il risultato su un telefono impostato in inglese. Provare risorse Android, notifiche, consenso e accessi senza contesto Compose (engine-foundation/…/FluidLanguage.kt:44–75 e engine-ui/…/FluidLabels.kt:677–688). |
| D4 · Ricordo cancellato | Usare l’esempio «Hai cancellato un ricordo. Una risposta precedente lo cita ancora». Chiedere se la citazione resta visibile e se Aria può riutilizzarla in quella chat. Raccomando di conservare la trascrizione visibile e azzerare subito il riuso automatico del ricordo. Il confronto sui costi è da misurare. |
| D5 · Ordine | L’ordine tecnico segue Archive, poi Keyboard, poi Mail con M-15. Rimuovere l’alternativa «una sola prova finale», che è un metodo di lavoro. Chiedere solo se anticipare un servizio distribuibile o aspettare la grande uscita con Archive, quando i calendari divergono. |
| D6 · Cronologia tablet | Scelta visiva sensata, eventualmente davanti a due prove sul tablet. Raccomando il cassetto per continuità con l’uso di oggi. Specificare che la colonna richiudibile riguarda la sola larghezza ampia. |
| D7 · App personali | È un’autorizzazione sul dato. «Solo lettura» può portare voti, posizione o orari al fornitore. Raccomando B per le prove ripetibili. Per una prova con dati suoi indicare singola app, azione, dati e destinazione prima di chiedere il sì. Una scrittura su un’app vera richiede un copione distinto. |
| D8 · Chiavi | A e B cambiano soprattutto chi inserisce la chiave. Fissare un servizio simulato per la suite. Per le prove vere indicare provider, tetto e uso di una chiave di test. Sul dispositivo raccomando l’inserimento da parte di Alessio nella debug, con cancellazione o revoca al termine. Il banco PC può usare la richiesta di segreti prevista. |

PA-15 applica la conservazione approvata delle domande ordinarie. Serve chiedere ad Alessio se **i ricordi personali possono entrare in una domanda avviata da un’altra app** e quali dati possa ricevere la risposta. Consenso per l’uso di PampAI, consenso per la pagina e consenso per proporre un ricordo rispondono a domande diverse. Per le richieste esterne raccomando di tenere fuori i ricordi personali di altri contesti di serie. Per Archive e Keyboard rimangono valide le scelte già prese.

## Cosa va bene e non va toccato

- PampAI è l’app, Aria è l’assistente. Tenere passaggio tecnico, memoria e servizio prima della riscrittura della chat. Mantenere la parità con «Chiedi ad Aria» con le eccezioni esplicite di Archive e Keyboard.
- Una scheda sola per risposta, fonti apribili, nessuna scheda rotta, cartolina ferma per la mappa, solo ritaglio prima di chiedere e nessun blocco con impronta.
- R29 offre 3/4/5 e negozia le capacità effettivamente montate (BR/AiAssistHost.kt:260–293 e BR/AiAssistProtocol.kt:155–206). Registro delle domande, store per chat e turni, ricevute di dettatura sono tre responsabilità distinte. Il contratto non impone tre tabelle fisiche esatte (BR/AiAssistModel.kt:822–823, BR/AiAssistChats.kt:43–59,87–92 e BR/AiAssistDictation.kt:594–625).
- Verificati i valori dell’orchestratore (AI/orchestrator/AiOrchestrator.kt:156–184,303–396). Contesto vuoto, fileTokens a zero e nativeDocuments falso. Validazione stretta e strumento del profondo spenti. Storia lunga, conservazione del contesto, riuso letture e modello stabile accesi. Finestra di storia a un terzo, riassunto da 700 token al livello router. Il limite di 1.200 caratteri resta per la storia corta. Mantenere l’attivazione esplicita della validazione in PampAI.
- Variante di prova accanto all’app di Alessio, aggiornamento della sua copia soltanto alla fine. WhisperX resta a Notes. Lavori lunghi, import di ClasseViva e contratto delle schede hanno bisogno delle dipendenze esplicite già impostate.
