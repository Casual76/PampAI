# Aria sul Galaxy Watch · Cosa permette la piattaforma

**Studio del 15 dicembre 2026 per Alessio · Agente 1**

**Sì a una prova sul Galaxy Watch.** Ha senso costruire Aria come app da aprire con un gesto. Si parla o si scrive al polso, il telefono usa il modello e gli strumenti autorizzati, l'orologio mostra il risultato ed esegue le azioni locali. L'obiettivo è lasciare il telefono in tasca. Prima di decidere lo sviluppo completo vanno chiariti tre punti.

1. **Come si entra.** Proverei la doppia pressione del tasto Home e un pulsante sul quadrante. La pressione lunga e «Ehi Aria» a mani libere non sono promesse sostenibili su un Galaxy Watch (§1).
2. **Cosa accade a telefono bloccato.** Ricevere una domanda a schermo spento è possibile. Rispondere subito dopo ore di inattività va misurato. Oggi la protezione della sessione di PampAI esclude i dati delle altre app Pampa a telefono bloccato (§4).
3. **Dove parte il timer.** Va avviato dall'app sull'orologio. Bisogna verificare se Samsung accetta la richiesta. Un timer di Aria sul polso è una seconda via (§5).

**Come leggere le valutazioni.** *Sì* indica una possibilità documentata. *Con limiti* richiede condizioni, permessi o una prova sul modello. *No* indica che manca un percorso pubblico affidabile per una normale app oggi. Ogni link ha come data di consultazione il **15/12/2026**. Le altre date indicano l'annuncio, l'aggiornamento della guida o l'entrata in vigore di una regola. Le proposte e le prove future sono indicate come tali. Studio su documenti e codice (`main` a `0898fec3`, engine a `2f13ea06`), senza compilazioni né prove su dispositivi.

## Quale orologio stiamo valutando

| Dispositivo | Cosa risulta al 15/12/2026 |
|---|---|
| Galaxy Watch9 e Ultra2 | [Samsung, 22/07/2026][samsung] indica **Wear OS 7 e One UI 9 Watch**. Wear OS è il sistema di Google, One UI è la personalizzazione Samsung. [Wear OS 7][wear] usa Android 17, livello tecnico 37. |
| Galaxy Watch8 e 8 Classic | Esiste già un [aggiornamento del Watch8 SM-L335F del 19/11/2026][watch8] a Wear OS 7 e One UI 9 Watch. La distribuzione varia. Il [calendario Samsung del 15/12/2026][programma] distingue anche gli operatori, e riguarda il Giappone. |
| Generazioni precedenti | Per esempio, sul [Watch7 SM-L310 del 06/07/2026][watch7] è documentato Wear OS 6. Il calendario giapponese prevede aggiornamenti di Watch7, Ultra e altri modelli nel 2027. Non ne deduco la versione di un esemplare italiano. |
| Pixel Watch, solo confronto | [Google, 01/12/2026][pixel] ha avviato il rilascio di **Wear OS 7.1** per Pixel Watch 3, 4 e 5. È la [versione più recente verificata, Android 17 QPR2, livello 37.2][os]. Non la presuppongo sul Galaxy. |

Il modello di Alessio è ignoto. Prima della prova servono modello, versione installata, variante Bluetooth o con rete mobile (LTE), lingua, tastiera e versione Android del telefono. Come base sceglierei funzioni disponibili anche su Wear OS 6 e controlli specifici per le novità di 7 e 7.1.

## 1. Come aprire Aria

| Accesso | Esito e motivo |
|---|---|
| Icona e doppia pressione Home | **Sì** all'icona. **Con limiti** alla doppia pressione. In Galaxy Wearable si può scegliere un'app in Impostazioni orologio → Pulsanti e gesti → Home → Doppia pressione. Lo configura Alessio se Aria compare nell'elenco. [Samsung][pulsanti] · [Avvio delle app Wear][qualita] |
| Assistente predefinito e pressione lunga | **No come funzione garantita.** Samsung elenca Bixby, assistente Google o spegnimento e precisa che persino Alexa, installabile, resta esclusa. Android definisce il ruolo `ROLE_ASSISTANT`, ma la disponibilità va interrogata sul singolo orologio. Verificare anche la scelta effettiva nelle impostazioni e il tasto. Un ruolo disponibile da solo non prova che Samsung gli assegni il tasto. [Samsung][assistenti] · [Ruoli Android][ruolo] |
| «Ehi Aria» e sollevamento del polso per parlare | **No** come risveglio di sistema per un'app ordinaria. Non ho trovato un'interfaccia pubblica che assegni ad Aria l'ascolto privilegiato o il gesto di Gemini. Anche «Hey Google» richiede l'orologio sveglio. **Con limiti** ai gesti dentro Aria già aperta, se supportati. [Microfono e privilegi][audio] · [Google][gemini] · [Gesti dentro le app][gesti] |
| Tasto rapido aggiuntivo | **Con limiti.** Su Ultra e Watch8 Classic è separato da Home e propone una lista di funzioni. Va verificata la presenza dell'app. [Samsung][quick] |
| Riquadro (Tile) e quadrante | **Sì.** Un riquadro a scorrimento può aprire «Parla», «Scrivi» o «Cerca». Una *complicazione* è un piccolo elemento toccabile sul quadrante. Servono uno spazio compatibile e la scelta dell'utente. Se il quadrante offre già una scorciatoia per app, provare anche quella. [Riquadri][tocchi] · [Complicazioni][complicazioni] · [Tocco][tap] · [Quadranti][quickface] |
| Notifica e attività in corso | **Sì** per riaprire o rispondere. **Con limiti** per l'indicatore sul quadrante. `OngoingActivity` accompagna una notifica di un'attività lunga, per esempio un timer. Da Wear OS 7 esistono anche gli aggiornamenti in diretta (*Live Updates*). Google esclude come caso adatto il breve messaggio vocale. Non userei un indicatore permanente per tenere viva Aria. [Notifiche][notifiche] · [Attività in corso][ongoing] |

Il telefono dichiara già il servizio di assistenza in [AndroidManifest.xml, righe 97–113](../../app/src/main/AndroidManifest.xml#L97). Quel servizio riguarda il telefono. La scelta dell'assistente sul polso va verificata a parte.

## 2. Parlare e vedere la trascrizione

**Prima scelta proposta** — tocco su «Parla», dettatura in italiano, testo visibile e correggibile, invio al telefono. Se manca il riconoscimento si può ancora scrivere. La seconda strada, da provare, è inviare direttamente il suono al telefono.

| Capacità | Esito e motivo |
|---|---|
| Microfono del polso | **Sì.** Wear OS documenta la registrazione come su Android. Per catturare direttamente il suono servono `RECORD_AUDIO` sull'orologio e il consenso. Chiedere il permesso quando serve e mostrare ascolto e stop. [Voce Wear, 23/10/2026][voce] · [Permessi Wear, 04/12/2026][permessi] |
| Dettatura di sistema | **Sì** con `ACTION_RECOGNIZE_SPEECH` se è presente l'app che la gestisce. Il sistema presenta la sua schermata e restituisce testo. **Con limiti** per la dettatura Samsung. È documentata tra i metodi di scrittura. Non ho trovato una garanzia che un'app possa richiamare direttamente il motore Samsung o Bixby e sceglierne il funzionamento senza rete. [Google][voce] · [Samsung, 24/06/2026][samscrive] |
| Trascrizione dentro la schermata di Aria | **Con limiti.** `SpeechRecognizer` richiede il permesso microfono. Verificare servizio disponibile, riconoscimento locale (`isOnDeviceRecognitionAvailable`) e supporto italiano. Il motore può usare server esterni. I risultati parziali e l'uso senza rete dipendono dall'implementazione. Evitare l'ascolto continuo. [Riconoscitore][stt] · [Opzioni][ingresso] |
| Audio inviato mentre si parla | **Sì, con collegamento attivo.** Il Data Layer è il collegamento gestito da Google Play services fra app del telefono Android e del polso. `ChannelClient` trasporta un flusso di byte, anche dal microfono. Se cade la connessione, il flusso si interrompe. Scartare il frammento, avvisare e offrire una nuova registrazione. [Tipi di collegamento, 14/12/2026][canali] |
| Far trascrivere al telefono quel flusso | **Con limiti.** Serve un motore che accetti l'audio ricevuto. Su Android dal livello 33 `EXTRA_AUDIO_SOURCE` consente di proporre una sorgente. Se il motore la ignora può aprire il microfono del **telefono**. Verificare questa possibilità prima di abilitarla, altrimenti usare la dettatura sul polso. [Android][ingresso] |
| Continuare se lo schermo del polso si spegne | **Con limiti.** Per una registrazione propria, partire mentre Aria è visibile, con permesso già concesso e servizio in primo piano di tipo `microphone` con notifica. Dal livello obiettivo 34 dichiarare anche `FOREGROUND_SERVICE_MICROPHONE`. È il modo previsto per proseguire in sottofondo. Imporre una durata massima e uno stop. Nessuna garanzia analoga per la schermata di dettatura di un'altra app. [Tipo microfono][tipi] · [Avvii consentiti][avvio] |
| Iniziare l'ascolto da un comando remoto a orologio inattivo | **No** come comportamento ordinario. Serve un avvio consapevole da parte dell'utente. Schermo attenuato, ritorno al quadrante e schermo spento vanno provati separatamente. [Modalità ambiente, 09/12/2026][ambient] · [Limiti del microfono][avvio] |

## 3. Scrivere, correggere e rispondere

- **Sì** alla tastiera scelta da Alessio. `RemoteInput` è la richiesta di testo al sistema, utilizzabile anche in una schermata di Aria. Restituisce la risposta, non l'audio originale. [Metodi di scrittura Wear][tastiere] · [Richiesta di testo nell'app][remoto]
- **Con limiti** alla scrittura con il dito e alla dettatura da tastiera. Samsung descrive entrambe. Controllare che la tastiera scelta le offra in italiano su quel modello. [Samsung][samscrive]
- **Sì** alle risposte rapide. Una notifica può proporre scelte con `setChoices()` e accettare testo o voce. Proporrei «Apri», «Ripeti» e «Annulla». Per operazioni sensibili aprire prima il dettaglio. [Risposte Wear, 09/12/2026][notifiche]

## 4. Telefono in tasca, schermo spento

**Con limiti.** Ci sono tre passaggi distinti. Una domanda può arrivare anche quando il telefono non può ancora completarla. E un telefono perfettamente raggiungibile può essere bloccato.

### Ricevere e rispondere

1. **Ricevere — sì.** `WearableListenerService` dichiarato con filtri mirati può far partire il processo di PampAI quando arriva un evento, senza aprire una schermata. È Android a gestire la durata del servizio. [Eventi Wear, 12/12/2026][eventi] · [Durata del servizio][listener]
2. **Sapere che la domanda è arrivata — con limiti.** `CapabilityClient` trova i dispositivi con la funzione richiesta. Raggiungibile può significare anche via internet. `MessageClient.sendMessage` riuscito non prova la consegna. `sendRequest` fallisce dopo un minuto senza risposta. Proporrei una ricevuta immediata e una risposta separata con lo stesso identificativo. Quel minuto non è tempo di calcolo garantito. [Dispositivi][nodi] · [Messaggi][messaggi]
3. **Proseguire — con limiti.** Per un compito breve richiesto dall'utente proverei il lavoro prioritario di Android (`WorkManager` accelerato), con scadenza, annullamento e avviso se la risposta tarda. È soggetto a quote. Per una sessione lunga serve verificare se si può usare un servizio in primo piano. Non affiderei una ricerca lunga al solo ritorno del servizio di ricezione. [Lavoro prioritario][lavoro] · [Quote][quote] · [Avvio dei servizi][avvio]
4. **Rimandare il risultato — sì se il polso è raggiungibile.** Inviare piccoli blocchi di testo, poi il risultato finale. Se il collegamento cade, consentire di chiedere lo stato della stessa domanda. Evitare di mettere in coda azioni che partirebbero ore dopo. Se il telefono è collegato ma senza internet, distinguere «ricerca senza rete» da «telefono irraggiungibile». [Canali, messaggi e dati persistenti][canali]

Nel Fluid Engine il [trasporto, righe 38–72](../../engine/engine-wear-sync/src/main/kotlin/dev/antigravity/fluidengine/wear/sync/FluidWearDataLayer.kt#L38) usa elementi di dati persistenti e il [servizio, righe 157–187](../../engine/engine-wear-sync/src/main/kotlin/dev/antigravity/fluidengine/wear/sync/FluidWearDataLayer.kt#L157) li elabora con ricevute. È utile per uno stato sintetico. Per voce e dialogo in tempo reale servono i percorsi descritti sopra.

### Quando Android lascia lavorare il telefono

Un *servizio in primo piano* (FGS) è un lavoro percepibile dall'utente, accompagnato da una notifica. Può proseguire anche senza una schermata aperta. **Avviarlo da un'app in sottofondo è limitato già da Android 12.** Google ammette eccezioni per azioni dell'utente, per esempio un tocco su una notifica. Non ho trovato una garanzia che un messaggio del Data Layer trasferisca al telefono il diritto di avvio ottenuto dal tocco sul polso. [Regole al 10/12/2026][avvio] · [Notifica del servizio][notifica]

**Due strade da provare.** La prima è una sessione visibile avviata esplicitamente dal telefono, se corrisponde a un tipo consentito, con un comando per fermarla. La seconda, da valutare solo se necessaria, è un'associazione specifica di PampAI con l'orologio tramite `CompanionDeviceManager`, con consenso e `REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND`. È un'eccezione documentata al divieto di avvio. L'abbinamento fatto da Galaxy Wearable non dimostra che PampAI ce l'abbia. Prima va verificato se questa seconda associazione è disponibile e appropriata su quel Galaxy. [Associazione per app][cdm] · [Eccezioni][avvio]

Se Aria è l'assistente **selezionato sul telefono**, Android mantiene attivo il relativo `VoiceInteractionService` e documenta un'eccezione specifica per alcuni permessi validi durante l'uso. Questo può cambiare il risultato delle prove. Non garantisce una connessione continua, né vale automaticamente per una normale app sul polso. Provare sia con Aria selezionata sia con un altro assistente. [Servizio vocale][vis] · [Permessi durante l'uso][avvio]

| Versione e condizione | Conseguenza per Aria |
|---|---|
| Android 14, app che puntano al livello 34 o superiore | Specificare il tipo di FGS e il permesso corrispondente. I controlli per microfono, posizione e alcuni sensori possono bloccare l'avvio stesso se l'app è nascosta. Ricevere audio già acquisito sul polso non richiede di accendere il microfono del telefono. [Tipi][tipi] · [Controlli][avvio] |
| Android 15, livello obiettivo 35 o superiore | `dataSync` e `mediaProcessing` hanno ciascuno un massimo complessivo di 6 ore su 24 in sottofondo, condiviso fra i servizi dello stesso tipo. Ci sono altri vincoli all'avvio dopo riavvio. [Durate][limiti] · [Cambiamenti][cambi] |
| Android 16 | Anche con un FGS in corso, i lavori programmati hanno quote di esecuzione. Un trasferimento lungo avviato dall'utente ha regole proprie, senza garanzia che il tocco remoto basti. [Quote, 19/05/2026][quote] · [Trasferimenti][trasferimento] |
| Android 17, anche Wear OS 7 | Per riprodurre audio, richiederne la priorità o modificare il volume in sottofondo serve di norma un FGS diverso da `shortService`. Per app che puntano al livello 37 serve anche il diritto di operare durante l'uso. Eccezione a quest'ultimo requisito per suoni di allarme con permesso esatto. L'audio può fallire senza un errore visibile. [Audio, 04/12/2026][audio17] · [Wear OS 7][wear] |

**Quale servizio sarebbe legittimo?** Oltre al permesso di base `FOREGROUND_SERVICE` valgono le [condizioni di ciascun tipo][tipi]. Nessun tipo, da solo, autorizza l'avvio in sottofondo.

| Uso | Valutazione |
|---|---|
| `connectedDevice` | **Con limiti.** Per uno scambio effettivo con un dispositivo esterno. Occorrono il permesso di tipo e almeno un requisito previsto, per esempio `BLUETOOTH_CONNECT` concesso se si usa davvero. Il solo uso di Play services non dimostra il requisito. |
| `shortService` | **Con limiti.** Lavoro critico e breve, circa tre minuti. Non può avviare altri FGS. Non risolve il problema dell'avvio né quello della voce in uscita su Android 17. |
| `dataSync` | **Con limiti.** Per trasferimenti o recuperi di dati reali. Non baserei su questo tipo l'intera conversazione con il modello. |
| `microphone`, `mediaPlayback`, `health`, `location` | **Con limiti.** Solo sul dispositivo che sta rispettivamente registrando, riproducendo, seguendo l'attività fisica o usando la posizione per un compito prolungato. Servono i requisiti specifici. |
| `remoteMessaging`, `specialUse` | **No** al primo come permesso generico per l'IA. Serve alla continuità dei messaggi fra dispositivi. **Con limiti** al secondo per un uso valido non coperto altrove, motivato nella dichiarazione dell'app e valutato da Play. [Dichiarazioni Play][playfgs] |

**Quando aspettarsi ritardi.** A schermo spento il telefono può funzionare normalmente. Dopo inattività prolungata, fermo e fuori carica, *Doze* può sospendere rete e lavori fino a una finestra di risveglio. Su un telefono Samsung le app in sospensione avanzata possono funzionare solo quando vengono aperte. Arresto forzato e riavvio prima del primo sblocco sono casi distinti. In questi casi prevedere un messaggio chiaro, senza tentativi infiniti. [Doze][doze] · [Samsung][standby] · [Arresto forzato][stop] · [Primo sblocco][boot]

### Il limite sui dati delle app Pampa

**Sì** alle ricerche web consentite quando la rete funziona. **No** alla lettura automatica dei dati delle altre app con la protezione attuale della sessione bloccata. La [lista di Aria, righe 29–47](../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/LockscreenPolicy.kt#L29) ammette per esempio ricerca, calcoli e creazione di timer. Il [catalogo ridotto, righe 86–95](../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/RegistryBuilder.kt#L86) esclude le app collegate.

**Attenzione per l'integrazione.** La scelta del catalogo ridotto in [AssistantEngine.kt, righe 425–430](../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt#L425) dipende oggi da `Surface.SESSION`. Un nuovo ingresso dall'orologio deve verificare esplicitamente il blocco sul telefono. Ripetere il controllo prima dell'azione e prima di inviare dati privati. Per la prima versione chiederei lo sblocco del telefono per i dati personali. Accettare in futuro un'autenticazione sul polso sarebbe una decisione di prodotto separata.

## 5. Che cosa può fare l'orologio su richiesta del telefono

Il telefono decide quale strumento chiedere. L'app **sull'orologio** controlla permessi, scadenza, destinazione e conferma, poi lo esegue. Se per procedere serve aprire un'altra app e Aria è già sparita dallo schermo, mostrare un pulsante all'utente. Android limita [l'apertura di schermate dal sottofondo][bal], e Wear OS [non supporta le notifiche che impongono lo schermo intero][notifiche].

### Il caso decisivo · «Metti un timer di dieci minuti qui»

**Con limiti per il timer Samsung.** Android permette di chiedere a un'app Orologio di avviare un timer con `AlarmClock.ACTION_SET_TIMER` e `EXTRA_LENGTH` in secondi. Per una sveglia si usa `ACTION_SET_ALARM` con ora e minuti. Per entrambi si dichiara `com.android.alarm.permission.SET_ALARM`. `EXTRA_SKIP_UI` chiede di evitare la schermata intermedia. Non dà una ricevuta dell'avvio. [Comandi Android][intenti] · [Contratto AlarmClock][orologio]

Samsung documenta [timer e cronometro][compat] e distingue le [sveglie locali][sveglie] da quelle del telefono. Una sveglia del telefono può avvisare anche al polso. Non basta per dire che è stata creata sul polso. Non ho trovato una specifica Samsung che garantisca la gestione di questi due comandi da app esterne su One UI 9 Watch.

**Prova proposta.** Con Aria visibile sul Galaxy, chiedere conferma indicando «sull'orologio». Verificare che esista un'app compatibile, gestire anche il rifiuto o l'assenza e provare con e senza schermata intermedia. Controllare il conto alla rovescia o la sveglia nell'app locale. Scollegare il telefono dopo l'avvio e verificare vibrazione, suono e arresto. Se manca un riscontro affidabile, Aria deve dire **«Richiesta inviata a Orologio»**. Dopo un esito dubbio, evitare sia il reinvio sia l'avvio di un secondo timer.

**Alternativa con limiti.** Un timer di Aria può salvare la scadenza sul polso e mostrarla come attività in corso. Per un avviso puntuale anche durante il riposo valutare `AlarmManager`, `canScheduleExactAlarms()` e l'accesso speciale `SCHEDULE_EXACT_ALARM`, spesso negato di partenza sulle nuove installazioni Android 14 e successive. Se manca, offrire l'app Orologio. Play riserva `USE_EXACT_ALARM` alle funzioni centrali ammesse, come app dedicate a timer o sveglie. Non lo darei per acquisito per un assistente. Pianificare lo scatto e far udire l'avviso sono due prove separate. [Allarmi esatti][precisi] · [Android 14][timerperm] · [Regola Play][uso] · [Audio Android 17][audio17]

In PampAI i comandi attuali partono **dal telefono**. Vedi [sveglia, righe 65–79](../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/device/ClockTools.kt#L65) e [timer, righe 174–190](../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/device/ClockTools.kt#L174). Il timer del telefono dichiara `needsConfirmation = false`. Chiedere conferma per il nuovo comando remoto è una proposta esplicita, anche per evitare errori di destinazione.

### Gli altri strumenti

| Richiesta | Esito e confine |
|---|---|
| Avvia un cronometro | **Sì** a un cronometro di Aria. Un orologio interno (`elapsedRealtime`) conta anche in riposo fino al riavvio. Salvare partenza e pause. **Con limiti** al controllo del cronometro Samsung, per cui non ho trovato un comando pubblico equivalente. [Conteggio Android][crono] · [Samsung][compat] |
| Misura il battito o mostra i passi | **Con limiti.** Health Services offre misure brevi (`MeasureClient`), aggiornamenti periodici (`PassiveMonitoringClient`) e dati di allenamento. Verificare quali misure sono disponibili per ogni modalità. Dal livello obiettivo 36 servono permessi specifici come `READ_HEART_RATE` e, per i sensori in sottofondo, `READ_HEALTH_DATA_IN_BACKGROUND`. Sui sistemi precedenti valgono i permessi compatibili come `BODY_SENSORS`. Per i passi controllare `ACTIVITY_RECOGNITION`. [Misure][salute] · [Permessi][permessisalute] |
| Avvia un allenamento | **Sì, con limiti** per un allenamento gestito da Aria con `ExerciseClient`, permessi, servizio `health` ove necessario e indicatore in corso. **No** al controllo garantito di una sessione privata di Samsung Health. [Health Services][salute] · [Servizi][tipi] · [Attività][ongoing] |
| Leggi lo storico Samsung Health | **Con limiti.** Il *Data SDK* legge dati selezionati sul telefono con consenso. Il *Sensor SDK* accede a sensori compatibili su Galaxy Watch4 e successivi. Samsung distingue prove in modalità sviluppatore e distribuzione, per cui richiede di diventare partner. Non dare per accessibile qualunque misura Samsung. [Dati e condizioni][archivio] · [Sensori][sensori] · [Distribuzione][partner] |
| Dove sono? | **Sì, con permesso.** La posizione può provenire dall'orologio o dal telefono. Controllare quanto è recente la posizione e con quale precisione è stata rilevata, soprattutto dopo una disconnessione. Per il tracciamento continuo valgono altre condizioni. [Posizione, 09/12/2026][gps] · [Servizi][tipi] |
| Metti in pausa la musica | **Con limiti.** Controllo diretto per le proprie sessioni. Per quelle di altre app servono comandi esposti e accesso autorizzato, per esempio come lettore di notifiche se disponibile. Wear OS 7.1 permette di vedere dal polso la sessione del telefono della **stessa app** con firma coincidente e schermata dedicata. Non apre tutti i lettori ad Aria. [Sessioni][media] · [Novità 7.1][os] |
| Mostra o leggi notifiche | **Sì** per le proprie, con autorizzazione. **Con limiti** per quelle altrui. Occorre un servizio di lettura autorizzato dall'utente, dove disponibile. Eviterei l'accesso generale. Le notifiche replicate dal telefono non danno ad Aria il permesso di leggerle. [Notifiche Wear][notifiche] · [Autorizzazione][gestorenotifiche] |
| Attiva Non disturbare | **Con limiti.** Se il dispositivo permette l'accesso speciale, dal livello obiettivo 35 una normale app può attivare una propria regola. **No** al comando globale garantito che annulla anche le altre regole. [Android, setInterruptionFilter][dnd] |
| Accendi la torcia | **Sì** a una schermata bianca luminosa di Aria finché è visibile, con spegnimento automatico. **No** al comando garantito della torcia Samsung. Il fatto che sia assegnabile a un tasto su Ultra non implica un comando per app esterne. [Luminosità della finestra][luminosita] · [Samsung][torcia] |
| Trova il telefono | **Con limiti.** Se raggiungibile si può chiedere a PampAI un avviso, soggetto a volume, permessi, regole audio e silenzioso. Per la vera funzione «Squilla» indicare [Samsung Find][trova]. Non ho trovato un comando pubblico equivalente per Aria. [Limiti audio][audio17] |
| Chiama o scrivi | **Con limiti.** Con un'app compatibile, `ACTION_DIAL` prepara il numero e `ACTION_SENDTO` con `smsto:` apre una bozza. Conferma dell'utente, telefono collegato o servizio LTE adeguato. Nessuna promessa di invio invisibile in qualunque app. Play limita accesso diretto a SMS e registro chiamate. [Comandi][intenti] · [Wear OS][wearhelp] · [Regole][uso] |
| Apri un'app del polso | **Sì** se installata e avviabile dalla schermata visibile, con eventuali collegamenti interni pubblici. **Con limiti** se il polso è inattivo. `RemoteActivityHelper` supporta collegamenti `ACTION_VIEW` navigabili, non comandi arbitrari per le altre app. [Avvio locale][app] · [Avvio remoto][remoteapp] · [Limiti][bal] |

**Una possibilità futura.** Con [Wear OS 7, 19/05/2026][wearai] Google promuove *AppFunctions*, azioni che un'app decide di offrire agli assistenti. [La guida][funzioni] le descrive ancora come sperimentali. Per chiamare le funzioni altrui esistono [permessi e controlli sull'elenco dei chiamanti ammessi][esecuzione]. Non ho trovato conferma dell'abilitazione di PampAI, né di un timer Samsung esposto in questo modo. Non ne farei una dipendenza.

## 6. Come risponde Aria sul polso

| Risposta | Esito e proposta |
|---|---|
| Testo e schede | **Sì.** Prima la risposta breve, poi una scheda scorrevole con dettagli, fonti della ricerca e comandi. L'interfaccia completa resta nell'app. [Superfici Wear][ui] |
| Voce sull'altoparlante o cuffie | **Con limiti.** Usare `TextToSpeech` dopo aver controllato voce italiana e uscita disponibile. Proporrei «Leggi» su tocco. Fermarsi in caso di chiamata o cambio di uscita, senza leggere a voce alta dati privati. Mantenere sempre il testo. [Sintesi][tts] · [Audio sul polso][altoparlante] · [Android 17][audio17] |
| Vibrazione | **Sì** per una conferma breve, rispettando le preferenze. Per gli effetti espliciti occorre `VIBRATE`. [Vibrazione Android][vibra] |
| Riquadro e complicazione | **Sì** per accesso e stato sintetico, per esempio «Risposta pronta». Evitare testo privato e aggiornamenti parola per parola. Google raccomanda di non fare lavori lunghi nel riquadro. Esistono anche i nuovi *Wear Widgets*, da valutare senza renderli obbligatori. [Tiles][tile] · [Widget][widget] |
| Notifica con risposta | **Sì, con limiti.** Si può replicare quella del telefono o crearla localmente. Evitare duplicati. Da Android 13 le normali notifiche richiedono `POST_NOTIFICATIONS`. Se negate, lasciare il risultato dentro Aria. [Wear][notifiche] · [Permesso][notifica] |

Per i due accessi rapidi esistono basi locali in [FluidTileService.kt, righe 31–88](../../engine/engine-wear/src/main/kotlin/dev/antigravity/fluidengine/wear/tiles/FluidTileService.kt#L31) e [FluidComplications.kt, righe 122–133](../../engine/engine-wear/src/main/kotlin/dev/antigravity/fluidengine/wear/tiles/FluidComplications.kt#L122). Sono punti di partenza per il progetto.

## 7. Quanto è vicino Gemini

Secondo [Google in italiano][gemini], per usare Gemini sull'orologio servono Wear OS 4 o successivo, Android abbinato, paese e lingua supportati e **Gemini come assistente digitale sul telefono**. Tenere Aria predefinita sul telefono e dare per scontato che Gemini resti pienamente operativo al polso sarebbe quindi rischioso. Per usare la futura app di Aria aperta da un tocco non imposterei questo vincolo.

| Riferimento | Dove può arrivare Aria |
|---|---|
| [Samsung Italia, 04/08/2026][geminiit] documenta domande, ricerche, riepiloghi di email, promemoria, calendario, chiamate, musica, itinerari e SmartThings. [Google Wear][wearhelp] include timer, sveglie e messaggi con app compatibili. | **Vicina** per chiedere, correggere e leggere una risposta. **Con limiti** per ogni azione che richiede l'accesso a un'altra app. Il vantaggio possibile sono le azioni sulle app Pampa già autorizzate dal telefono. Qualità e velocità delle risposte vanno confrontate sul campo. |
| Samsung indica il gesto «solleva e parla» per Watch9 e Ultra2. [Bixby][assistenti] controlla anche impostazioni dell'orologio e [funzioni come timer e sveglie][compat]. | **Divario reale** nell'accesso senza mani, nella pressione lunga e nei comandi di sistema. Non ho trovato un diritto pubblico equivalente per un'app indipendente da Google e Samsung. Il giudizio riguarda le interfacce pubbliche di oggi. |
| [Google Pixel Watch][pixelai] documenta il gesto sui modelli 4 e 5 e comandi vocali offline, per esempio timer, sul solo Pixel Watch 5. | **Fuori obiettivo** un assistente indipendente dal telefono. Non attribuisco al Galaxy la modalità offline del Pixel. Un timer già partito localmente può continuare anche se il collegamento cade. |

## 8. Installazione e aggiornamenti

**Stesso pacchetto e stessa firma, sì, entrambi obbligatori.** Lo impongono [Google Play services per il Data Layer, 14/12/2026][ponte] e il criterio [Play WO-G7][qualita]. Si possono produrre due file di installazione (APK) diversi. L'identità deve coincidere sul telefono e sull'orologio. La pubblicazione su Play non figura tra i requisiti del collegamento. Devono esserci i servizi Google e una coppia Wear OS e Android compatibile.

PampAI usa `dev.pampa.pampai` e punta al livello 36 ([app/build.gradle, righe 41–48](../../app/build.gradle#L41)). Le versioni `debug` e `prova` aggiungono `.debug` ([righe 71–80](../../app/build.gradle#L71) e [102–108](../../app/build.gradle#L102)). Verificare su entrambi i file il pacchetto e il certificato effettivo. Una versione di prova e una pubblica non comunicano neppure se la firma coincide.

| Canale | Esito pratico |
|---|---|
| Pampa Store sul telefono | **No** all'installazione automatica del secondo APK come conseguenza dell'installazione sul telefono. Google descrive [pacchetti separati][pacchetti] e [apertura dello Store sul dispositivo abbinato][dipendenza]. Non ho trovato una funzione pubblica per spingere e installare in silenzio un APK privato sull'orologio. **Sì** a offrire il file Wear firmato, istruzioni e controllo delle versioni. Anche gli aggiornamenti Wear vanno distribuiti. |
| Computer e Wi-Fi | **Sì** per la prova privata. Attivare sul polso opzioni sviluppatore e debug wireless, usare la stessa rete, abbinare il computer (`adb pair`), connettersi alla porta di debug (`adb connect`), indirizzare `adb install -r` all'orologio e disattivare il debug al termine. ADB è lo strumento Android per le prove. [Guida Wear, 08/09/2026][debug] · [Installazione APK][adb] |
| Solo telefono, fuori Play | **Con limiti.** Un'app sul telefono può fare da client ADB via Wi-Fi. Il produttore di [Wear Installer 2][telefono] documenta abbinamento e scelta di un APK scaricato. È un esempio di terze parti, non una verifica di compatibilità con One UI 9. Richiede intervento sul polso. Per utenti comuni è un ostacolo. |
| Play sul telefono o sul polso | **Sì** per una futura versione pubblicata. L'utente può scegliere il dispositivo anche dal telefono. La versione per orologio può essere installata per prima. Mostrare allora come installare e configurare PampAI sul telefono. [Google Play][distribuzione] · [App dipendenti][dipendenza] |

**Per pubblicare su Play**, preparare un [Android App Bundle per la nuova app][aab] e il [canale separato Wear OS][track]. Dichiarare `android.hardware.type.watch` e `com.google.android.wearable.standalone=false`, usare codici versione distinti e controllare il primo avvio senza telefono configurato. [Pacchetto Wear][pacchetti]

- Dal **31/08/2026**, [Play Console][target] indica per nuove app e aggiornamenti almeno **livello 35 su Wear** e **36 sul telefono**. La pagina generale di qualità riporta ancora una soglia del 2025. Per l'ammissione prevale la tabella datata di Play. La [guida a Wear OS 7][wear] raccomanda di puntare al 37 e provarlo.
- Dal **15/09/2026** serve supporto a 64 bit. Verificare schermo rotondo piccolo, navigazione, anteprima della Tile, operazioni lunghe, collegamento all'app del telefono e almeno una schermata reale quadrata nella scheda. [Qualità Wear][qualita] · [Dichiarazioni e dimostrazione dei servizi][playfgs]
- Per mescolare Pampa Store e Play concordare **prima** la firma finale. Google raccomanda di fornire la propria chiave di firma nella configurazione di Play App Signing se serve la stessa firma su più negozi. La chiave usata solo per caricare il file su Play non determina la firma finale. Va valutata questa scelta prima di aderire. [Firma Android][firma]
- La [verifica sviluppatori Android, FAQ del 03/12/2026][verifica] distingue installazioni via ADB per prove e distribuzione tramite negozi partecipanti nei paesi interessati. L'esenzione delle prove ADB non assicura la distribuzione pubblica. Non ho trovato conferma di un obbligo specifico per Pampa Store sul Galaxy di Alessio in Italia a questa data.

## 9. Batteria, riservatezza e sicurezza

- **Batteria.** La [guida Wear del 15/10/2026][energia] segnala in particolare radio e GPS. Proporrei testo come prima scelta di trasporto, audio solo durante la domanda, niente ascolto permanente né controlli periodici a orologio fermo. Ridurre i ridisegni in modalità ambiente e chiudere entrambi i lati della sessione quando finisce. Misurare anche il consumo sul telefono.
- **Percorso dei dati.** Il [Data Layer][ponte] usa il collegamento Bluetooth cifrato se disponibile. Può passare per server Google con cifratura da un capo all'altro. Anche con Bluetooth gli [elementi persistenti][canali] possono essere copiati nel cloud. Eviterei di mettervi audio, cronologia o risposte private. Una verifica di [vicinanza][nodi] non garantisce da sola l'intero percorso futuro. Anche il [riconoscitore vocale][stt] e l'eventuale fornitore del modello possono usare la rete separatamente.
- **Identità e autorizzazione.** La [firma][ponte] separa le app. Non prova chi stia indossando il dispositivo. Tenere chiavi, memoria e autorizzazioni sul telefono. Associare ogni azione a un solo orologio scelto, con identificativo e scadenza. Rifiutare richieste vecchie o duplicate. Revocare il consenso al cambio di telefono o orologio. Niente trascrizioni nei registri diagnostici.
- **Dati sul polso.** Proporrei di nascondere le risposte sensibili quando il polso è bloccato, con una [notifica riservata][privacy] e una richiesta di sblocco. Niente contenuti personali sul quadrante o lettura automatica. [Autenticazione Wear][auth] · [Permessi distinti per dispositivo][permessi]
- **Salute.** Rimanderei l'accesso ai dati sanitari. Per Play servono una funzione ammessa con beneficio chiaro, dichiarazione, informativa e consenso, anche per gli agenti IA. Richiedere solo i dati indispensabili ed escluderli dai normali messaggi al modello esterno. [Regole Google sui dati sanitari][regolesalute]

## 10. Decisione e prove che potrebbero cambiarla

**Procederei con una prova circoscritta prima di impegnare il piano 4.0.** Per avvicinarsi a Gemini conta soprattutto quanto spesso si riesce a terminare una richiesta senza prendere il telefono. Queste prove sono proposte, nessuna è stata eseguita.

| Prova sul Galaxy reale | Cosa deve risultare |
|---|---|
| 1. Configurazione da zero | Due app con identità coincidente si riconoscono. Una coppia incompatibile dà istruzioni utili. Verificare aggiornamento separato, doppia pressione Home, quadrante e Tile. |
| 2. «Cerca una cosa» dalla tasca | Confrontare telefono acceso, appena spento, bloccato, processo chiuso, riposo prolungato e risparmio energetico. Ripetere con e senza Aria predefinita. Misurare su ciascun caso domande ricevute, tempo alla prima risposta e risposte complete senza toccare il telefono. Provare anche ricerca senza rete e perdita del collegamento. |
| 3. Voce italiana | Confrontare dettatura di sistema e audio dal polso. Abbassare il braccio a metà frase, spegnere lo schermo, negare il microfono, provare cuffie e interruzioni. Verificare che il telefono non registri e che lo stop funzioni sempre. |
| 4. «Timer qui» | Verificare durata, destinazione e avviso reale anche senza telefono dopo l'avvio. Provare richiesta ripetuta, conferma persa e permesso esatto negato. Un solo timer, nessun successo inventato. |
| 5. «Leggi una mia nota» e consumi | Usare dati fittizi. Bloccare il telefono durante la risposta, togliere l'orologio dal polso, cambiare dispositivo. Nessun contenuto privato deve uscire dopo il blocco. Confrontare consumo sui due dispositivi a riposo e dopo la stessa serie di domande. |

**Sì** se bastano un gesto, voce o testo, ricerca e strumenti autorizzati con il telefono raggiungibile. **Con limiti** per la prontezza in riposo profondo, il timer Samsung e l'accesso ai dati personali a telefono bloccato. **No** se sono indispensabili fin dall'inizio l'attivazione di sistema a mani libere o ogni comando proprietario di Gemini e Bixby. Se la prova 2 richiede spesso di estrarre il telefono, fermerei lo sviluppo completo per rivedere quel requisito.

[samsung]: https://news.samsung.com/global/samsung-galaxy-watch-ultra2-and-watch9-your-health-companion-on-the-wrist "Fonte del 22/07/2026. Consultazione 15/12/2026"
[wear]: https://developer.android.com/training/wearables/versions/7/changes?hl=en "Fonte del 19/05/2026. Consultazione 15/12/2026"
[watch8]: https://doc.samsungmobile.com/SM-L335F/034938250813/roh.html "Fonte del 19/11/2026. Consultazione 15/12/2026"
[programma]: https://news.samsung.com/jp/one-ui-9-watch2612 "Fonte del 15/12/2026. Consultazione 15/12/2026"
[watch7]: https://doc.samsungmobile.com/SM-L310/030304240801/eng.html "Fonte del 06/07/2026. Consultazione 15/12/2026"
[pixel]: https://support.google.com/googlepixelwatch/thread/479824657/google-pixel-watch-update-december-2026 "Fonte del 01/12/2026. Consultazione 15/12/2026"
[os]: https://developer.android.com/training/wearables/versions/7-1 "Fonte del 13/12/2026. Consultazione 15/12/2026"
[pulsanti]: https://www.samsung.com/us/support/answer/ANS10003406/ "Consultazione 15/12/2026"
[qualita]: https://developer.android.com/docs/quality-guidelines/wear-app-quality "Fonte del 06/08/2026. Consultazione 15/12/2026"
[assistenti]: https://www.samsung.com/us/support/answer/ANS10003405/ "Consultazione 15/12/2026"
[ruolo]: https://developer.android.com/reference/android/app/role/RoleManager#ROLE_ASSISTANT "Consultazione 15/12/2026"
[audio]: https://developer.android.com/media/platform/sharing-audio-input "Consultazione 15/12/2026"
[gemini]: https://support.google.com/gemini/answer/16401122?hl=it "Consultazione 15/12/2026"
[gesti]: https://developer.android.com/training/wearables/compose/one-handed-gestures "Fonte del 09/12/2026. Consultazione 15/12/2026"
[quick]: https://www.samsung.com/us/support/answer/ANS10007058/ "Consultazione 15/12/2026"
[tocchi]: https://developer.android.com/training/wearables/tiles/interactions "Fonte del 12/12/2026. Consultazione 15/12/2026"
[complicazioni]: https://developer.android.com/training/wearables/complications/exposing-data "Consultazione 15/12/2026"
[tap]: https://developer.android.com/reference/androidx/wear/watchface/complications/data/ComplicationData "Consultazione 15/12/2026"
[quickface]: https://support.google.com/wearos/answer/6140435 "Consultazione 15/12/2026"
[notifiche]: https://developer.android.com/training/wearables/notifications "Fonte del 09/12/2026. Consultazione 15/12/2026"
[ongoing]: https://developer.android.com/training/wearables/notifications/ongoing-activity "Consultazione 15/12/2026"
[voce]: https://developer.android.com/training/wearables/user-input/voice "Fonte del 23/10/2026. Consultazione 15/12/2026"
[permessi]: https://developer.android.com/training/wearables/apps/permissions "Fonte del 04/12/2026. Consultazione 15/12/2026"
[samscrive]: https://www.samsung.com/ae/support/mobile-devices/how-to-input-text-on-your-samsung-watch/ "Fonte del 24/06/2026. Consultazione 15/12/2026"
[stt]: https://developer.android.com/reference/android/speech/SpeechRecognizer "Consultazione 15/12/2026"
[ingresso]: https://developer.android.com/reference/android/speech/RecognizerIntent#EXTRA_AUDIO_SOURCE "Consultazione 15/12/2026"
[canali]: https://developer.android.com/training/wearables/data/client-types "Fonte del 14/12/2026. Consultazione 15/12/2026"
[tipi]: https://developer.android.com/develop/background-work/services/fgs/service-types "Consultazione 15/12/2026"
[avvio]: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start "Fonte del 10/12/2026. Consultazione 15/12/2026"
[ambient]: https://developer.android.com/training/wearables/always-on "Fonte del 09/12/2026. Consultazione 15/12/2026"
[tastiere]: https://developer.android.com/training/wearables/user-input/wear-ime "Fonte del 25/08/2026. Consultazione 15/12/2026"
[remoto]: https://developer.android.com/reference/androidx/wear/input/RemoteInputIntentHelper "Consultazione 15/12/2026"
[eventi]: https://developer.android.com/training/wearables/data/events "Fonte del 12/12/2026. Consultazione 15/12/2026"
[listener]: https://developers.google.com/android/reference/com/google/android/gms/wearable/WearableListenerService "Fonte del 28/04/2026. Consultazione 15/12/2026"
[nodi]: https://developer.android.com/training/wearables/data/discover-devices?hl=en "Fonte del 19/11/2026. Consultazione 15/12/2026"
[messaggi]: https://developers.google.com/android/reference/com/google/android/gms/wearable/MessageClient "Fonte del 21/11/2024. Consultazione 15/12/2026"
[lavoro]: https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work "Consultazione 15/12/2026"
[quote]: https://developer.android.com/topic/performance/power/power-details "Fonte del 19/05/2026. Consultazione 15/12/2026"
[notifica]: https://developer.android.com/develop/ui/compose/notifications/notification-permission "Consultazione 15/12/2026"
[cdm]: https://developer.android.com/develop/connectivity/bluetooth/companion-device-pairing "Consultazione 15/12/2026"
[vis]: https://developer.android.com/reference/android/service/voice/VoiceInteractionService "Consultazione 15/12/2026"
[limiti]: https://developer.android.com/develop/background-work/services/fgs/timeout "Consultazione 15/12/2026"
[cambi]: https://developer.android.com/develop/background-work/services/fgs/changes "Consultazione 15/12/2026"
[trasferimento]: https://developer.android.com/develop/background-work/background-tasks/uidt?hl=en "Fonte del 04/12/2026. Consultazione 15/12/2026"
[audio17]: https://developer.android.com/about/versions/17/changes/bg-audio?hl=en "Fonte del 04/12/2026. Consultazione 15/12/2026"
[playfgs]: https://support.google.com/googleplay/android-developer/answer/13392821?hl=en-EN "Consultazione 15/12/2026"
[doze]: https://developer.android.com/training/monitoring-device-state/doze-standby "Consultazione 15/12/2026"
[standby]: https://www.samsung.com/us/support/answer/ANS10002534/ "Consultazione 15/12/2026"
[stop]: https://developer.android.com/about/versions/15/behavior-changes-all "Consultazione 15/12/2026"
[boot]: https://developer.android.com/privacy-and-security/direct-boot "Consultazione 15/12/2026"
[bal]: https://developer.android.com/guide/components/activities/secure-bal "Fonte del 02/12/2026. Consultazione 15/12/2026"
[intenti]: https://developer.android.com/guide/components/intents-common "Consultazione 15/12/2026"
[orologio]: https://developer.android.com/reference/android/provider/AlarmClock "Consultazione 15/12/2026"
[compat]: https://www.samsung.com/us/support/answer/ANS10004668/ "Consultazione 15/12/2026"
[sveglie]: https://www.samsung.com/us/support/answer/ANS10003350/ "Consultazione 15/12/2026"
[precisi]: https://developer.android.com/develop/background-work/services/alarms "Consultazione 15/12/2026"
[timerperm]: https://developer.android.com/about/versions/14/changes/schedule-exact-alarms?hl=en "Fonte del 03/03/2026. Consultazione 15/12/2026"
[uso]: https://support.google.com/googleplay/android-developer/answer/16558241?hl=en "Consultazione 15/12/2026"
[crono]: https://developer.android.com/reference/android/os/SystemClock "Consultazione 15/12/2026"
[salute]: https://developer.android.com/health-and-fitness/health-services "Fonte del 09/12/2026. Consultazione 15/12/2026"
[permessisalute]: https://developer.android.com/health-and-fitness/health-services/permissions "Fonte del 19/01/2026. Consultazione 15/12/2026"
[archivio]: https://developer.samsung.com/health/data/migration-guide/overview.html "Consultazione 15/12/2026"
[sensori]: https://developer.samsung.com/health/sensor/guide/introduction.html "Consultazione 15/12/2026"
[partner]: https://developer.samsung.com/health/sensor/process.html "Consultazione 15/12/2026"
[gps]: https://developer.android.com/training/wearables/apps/location-detection "Fonte del 09/12/2026. Consultazione 15/12/2026"
[media]: https://developer.android.com/reference/android/media/session/MediaSessionManager "Consultazione 15/12/2026"
[gestorenotifiche]: https://developer.android.com/reference/android/app/NotificationManager#isNotificationListenerAccessGranted(android.content.ComponentName) "Consultazione 15/12/2026"
[dnd]: https://developer.android.com/reference/android/app/NotificationManager#setInterruptionFilter(int) "Consultazione 15/12/2026"
[luminosita]: https://developer.android.com/reference/android/view/WindowManager.LayoutParams#screenBrightness "Consultazione 15/12/2026"
[torcia]: https://www.samsung.com/ae/support/mobile-devices/quick-button-features-on-galaxy-watch-ultra/ "Consultazione 15/12/2026"
[trova]: https://www.samsung.com/us/support/answer/ANS10003600/ "Consultazione 15/12/2026"
[wearhelp]: https://support.google.com/wearos/answer/6056824 "Consultazione 15/12/2026"
[app]: https://developer.android.com/reference/android/content/pm/PackageManager#getLaunchIntentForPackage(java.lang.String) "Consultazione 15/12/2026"
[remoteapp]: https://developer.android.com/reference/androidx/wear/remote/interactions/RemoteActivityHelper "Consultazione 15/12/2026"
[wearai]: https://developer.android.com/blog/posts/what-s-new-in-wear-os-7?hl=en "Fonte del 19/05/2026. Consultazione 15/12/2026"
[funzioni]: https://developer.android.com/ai/appfunctions "Consultazione 15/12/2026"
[esecuzione]: https://developer.android.com/reference/android/Manifest.permission#EXECUTE_APP_FUNCTIONS "Consultazione 15/12/2026"
[ui]: https://developer.android.com/training/wearables/user-interfaces "Fonte del 25/06/2026. Consultazione 15/12/2026"
[tts]: https://developer.android.com/reference/android/speech/tts/TextToSpeech "Consultazione 15/12/2026"
[altoparlante]: https://developer.android.com/training/wearables/apps/audio "Consultazione 15/12/2026"
[vibra]: https://developer.android.com/develop/ui/views/haptics/haptics-apis "Consultazione 15/12/2026"
[tile]: https://developer.android.com/training/wearables/tiles "Fonte del 23/10/2026. Consultazione 15/12/2026"
[widget]: https://developer.android.com/training/wearables/widgets "Fonte del 23/10/2026. Consultazione 15/12/2026"
[geminiit]: https://news.samsung.com/it/cosa-puoi-fare-con-gemini-su-galaxy-watch-ultra2-e-galaxy-watch9 "Fonte del 04/08/2026. Consultazione 15/12/2026"
[pixelai]: https://support.google.com/googlepixelwatch/answer/16393978?hl=en "Consultazione 15/12/2026"
[ponte]: https://developer.android.com/training/wearables/data/overview "Fonte del 14/12/2026. Consultazione 15/12/2026"
[pacchetti]: https://developer.android.com/training/wearables/packaging "Consultazione 15/12/2026"
[dipendenza]: https://developer.android.com/training/wearables/apps/standalone-apps "Fonte del 09/12/2026. Consultazione 15/12/2026"
[debug]: https://developer.android.com/training/wearables/get-started/debug-wifi "Fonte del 08/09/2026. Consultazione 15/12/2026"
[adb]: https://developer.android.com/tools/adb "Consultazione 15/12/2026"
[telefono]: https://freepoc.org/wear-installer-2-help-page/ "Consultazione 15/12/2026"
[distribuzione]: https://support.google.com/googleplay/answer/7314788 "Consultazione 15/12/2026"
[aab]: https://support.google.com/googleplay/android-developer/answer/9844279?hl=en-EN "Consultazione 15/12/2026"
[track]: https://support.google.com/googleplay/android-developer/answer/13295490?hl=en "Consultazione 15/12/2026"
[target]: https://support.google.com/googleplay/android-developer/answer/11926878?hl=en "Consultazione 15/12/2026"
[firma]: https://developer.android.com/studio/publish/app-signing "Consultazione 15/12/2026"
[verifica]: https://developer.android.com/developer-verification/guides/faq "Fonte del 03/12/2026. Consultazione 15/12/2026"
[energia]: https://developer.android.com/training/wearables/apps/power "Fonte del 15/10/2026. Consultazione 15/12/2026"
[privacy]: https://developer.android.com/reference/kotlin/android/app/Notification "Consultazione 15/12/2026"
[auth]: https://developer.android.com/training/wearables/apps/auth-wear?hl=en "Consultazione 15/12/2026"
[regolesalute]: https://support.google.com/googleplay/android-developer/answer/12991134?hl=en "Consultazione 15/12/2026"
