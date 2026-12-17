# F12.pampai.6d: nona verifica (critico indipendente, Claude Opus 5.5)

Data: 18/12/2026. Differenza guardata: `1f109ebf..d4f82616`, senza `docs`. Engine in sola lettura, `2f13ea06`.

## Verdetto: NON SI UNISCE

Le correzioni della verifica 8 reggono. In 550 sequenze casuali (circa 38.500 mosse), con una o due Activity e con le cancellazioni, ogni
domanda è rimasta sempre in un posto solo. Sull'emulatore «Elimina» sulla riga «Non inviata» funziona. Anche la domanda ripresa con la X
torna bolla quando l'Activity si chiude.

Restano però due rilievi da correggere. Il primo rompe la regola 4, quella scritta apposta per il suggerimento. Il secondo rompe le regole 2
e 5 con un solo guasto. Sono correzioni di poche righe: dopo, per me bastano le prove qui sotto, senza un altro giro completo.

## Rilievi

### 1. Un suggerimento manda le pillole della domanda ripresa e gliele toglie · da correggere

- **Dove:** `ChatViewModel.kt:1189` toglie dal suggerimento solo le foto. Le pillole le prendono comunque `:1200-1203` e le spengono
  `:1222-1224`. Lo stesso vale per `editAndResend` (`:1969`): `leaveField` rimette la bolla, ma lascia accese le pillole che `fillTray` aveva
  messo.
- **Scenario.** Domanda con «Cerca sul web» (o «Pensa più a fondo»), non partita. X: torna nel campo con la pillola. Tocco un suggerimento.
  Il suggerimento parte con «Cerca sul web» e con «Pensa più a fondo». La domanda resta nel campo senza le sue pillole: mandata da lì, parte
  senza.
- **Con «Modifica»:** X, poi «Modifica» sull'ultimo messaggio. La domanda torna bolla, ma «Cerca sul web» resta accesa nel campo e parte con la
  modifica, o con la prossima domanda scritta.
- **Il plugin** (letto): `plugin.value` parte col suggerimento allo stesso modo, ma resta acceso.
- **Prova:** `suggestionLeavesPills` ed `editAfterCrossLeavesPills` falliscono. Sull'emulatore (debug `357cd79b`) la pillola si vede
  prima del suggerimento e dopo non c'è più (`pillola-prima-del-suggerimento.png`, `pillola-dopo-il-suggerimento.png`).
- **Quanto capita:** poco. Servono una pillola, una domanda non partita, la X e poi un suggerimento o «Modifica». Sono tutti tocchi normali.
- **Correzione possibile:** con una domanda ripresa ancora nel campo, il suggerimento parte senza pillole e non le spegne. `leaveField`, quando
  rimette una bolla, spegne le pillole venute con lei.

### 2. Lasciata la chat temporanea, la notifica della sua domanda resta · da correggere

- **Dove:** `AssistantRuntime.kt:546`: `turns.leave(appKey)` dimentica la bolla della temporanea, ma non chiama `chatOpened`. La notifica è
  nuova, con il segno della chat (`AssistantNotifications.kt:159`).
- **Scenario.** In una chat temporanea nuova parlo e vado alla Home. La trascrizione finisce tardi e Android rifiuta il servizio. Arriva «La
  domanda non è partita. È rimasta nella chat: tocca Riprova quando vuoi.». Rientro da un'altra porta: l'avviso di un'altra chat, «Nuova chat»,
  «Condividi». La temporanea si lascia senza essere stata a schermo e la sua bolla sparisce, giustamente. La notifica invece resta e promette
  una domanda che non c'è più. Il tocco non apre niente (`resolveChat` torna null) e la notifica se ne va.
- **Prova:** `temporaryLeftTakesNotificationToo` fallisce: `cancelResult` arriva solo per l'altra chat.
- **Quanto capita:** raro. Servono la voce in una chat temporanea e il rifiuto di Android. Il resto sono tocchi normali.
- **Correzione possibile:** quando `selectConversation` dimentica una temporanea, chiamare anche `chatOpened` sulla sua chiave.

### 3. Note

- **3a. La voce si porta via le foto della domanda ripresa** (regola 4, c'era già prima). `startVoice` (`:1349`) prende tutto il vassoio.
  Con PampAI davanti e la domanda ripresa nel campo, il tasto dell'assistente (`PampaiSession`, senza `EXTRA_NEW`) fa partire la voce nella
  stessa chat. La foto parte con la domanda a voce. Dal campo il microfono non si vede, perché c'è il testo. Prova:
  `voiceAfterCrossLeavesPhoto` fallisce. Va corretta insieme al rilievo 1: basta togliere le stesse foto di `send`.
- **3b. Chiusa davvero PampAI, la bolla di una temporanea nuova resta** (regole 2 e 6, c'era già prima). In `onCleared` `dropTemporary`
  pulisce solo Room. La bolla con la chiave provvisoria resta nel runtime, e riaprendo dall'icona la chat temporanea ricompare con la sua
  domanda. Prova: `closedAppForgetsTemporaryBubble` fallisce su `d4f82616` e anche su `1f109ebf`. Con questa differenza ci arriva anche la
  domanda a voce rifiutata.
- **3c. Dopo la morte del processo la notifica promette troppo** (letto). Le bolle stanno solo in memoria. Se il rifiuto arriva con PampAI
  dietro e Android poi chiude il processo, «È rimasta nella chat» non è più vero. Il testo resta nella notifica fino al tocco. Prima del tocco
  si legge, dopo non c'è più. Si può dire «Se non la trovi, eccola: …» o togliere l'annullamento al tocco.
- **3d. Il pop-up con il servizio rifiutato mostra l'errore e tiene la bozza.** Su `1f109ebf` restava `Idle`, adesso è `Failed`
  (`popupRefusedState`). Il report dice che è voluto: torna com'era su `0b926d06`. Sono d'accordo. Segnalo solo che la domanda si vede due
  volte, come errore nella scheda e come bozza nel campo. Lo stesso per «Rigenera» (letto). Molto raro: con il pop-up a schermo Android di
  solito lascia partire il servizio.
- **3e. Due Activity e Android che distrugge la prima** (due eventi insieme). X nella prima, poi Android la distrugge e la domanda torna bolla.
  Nella seconda tocco «Riprova». Quando la prima torna, il suo campo ricreato ha di nuovo il testo, ma la domanda è già partita
  (`recreatedAfterOtherRetried`, che mostra lo stato). Non si perde niente. Si vede due volte.
- **3f. Dopo il suggerimento la domanda ripresa cambia chat.** La chat nuova prende l'id col suggerimento, e la domanda la segue (`bind`).
  Con «Nuova chat» torna bolla nella chat del suggerimento. Lì non ha la riga «Non inviata» e non si può eliminare dal cassetto (nota 4e).
  Visto sull'emulatore. Non si perde.
- **3g. «Elimina» toglie anche il pallino della chat** (`chatOpened` fa `replies.open`). Nella pratica una riga «Non inviata» è di una chat
  senza risposte, o di una chat di soli comandi. Solo in quest'ultima il pallino di una risposta può sparire (`deleteUnsentKeepsUnreadReply`).
- **3h. La notifica «non partita» e quella della risposta hanno lo stesso segno.** Se nella stessa chat la risposta e il rifiuto arrivano
  entrambi, uno sostituisce l'altro (letto). La chat aperta mostra tutti e due.

## Cosa ho provato a rompere

| # | Tentativo | Come | Esito |
| --- | --- | --- | --- |
| 1 | X, pillole, poi un suggerimento | eseguito (prova, emulatore debug) | **rotto** (1) |
| 2 | X, pillola, poi «Modifica» e invio della modifica | eseguito (prova) | **rotto** (1) |
| 3 | X con foto, poi la voce nella stessa chat | eseguito (prova) | **rotto** (3a, già prima) |
| 4 | Voce rifiutata in una temporanea, poi un'altra chat: la notifica | eseguito (prova) | **rotto** (2) |
| 5 | Bolla di una temporanea nuova, poi PampAI chiusa davvero | eseguito (prova su `d4f82616` e su `1f109ebf`) | **rotto** (3b, già prima) |
| 6 | Pop-up con il servizio rifiutato | eseguito (prova sui due commit) | cambiato, voluto (3d) |
| 7 | «Riprova» rifiutato due volte, poi accettato | eseguito (prova) | regge: una bolla sola, notifica sulla sua chat, via alla partenza |
| 8 | X su una bolla e «Riprova» rifiutato su un'altra della stessa chat | eseguito (prova) | regge |
| 9 | «Elimina» con due bolle nella stessa chat | eseguito (prova) | regge: ne toglie una, quella della riga |
| 10 | «Elimina» e il pallino della stessa chat | eseguito (prova) | toglie il pallino (3g) |
| 11 | Due Activity, Android distrugge la prima, la seconda riprova | eseguito (prova) | si vede due volte (3e) |
| 12 | Gioco a mosse casuali, una pagina | eseguito: 200 semi (2001–2200) | regge |
| 13 | Gioco con due Activity | eseguito: 150 semi (7001–7150) | regge |
| 14 | Gioco con cancellazioni ed «Elimina» | eseguito: 200 semi (301–500) | regge |
| 15 | `TakenBackTest` ed `EmptyPageTest` consegnate | eseguito | 14 su 14, 71 su 71 |
| 16 | X, poi Indietro (l'Activity finisce), poi l'icona | eseguito (emulatore) | regge: bolla nella sua chat, riga «Non inviata» |
| 17 | «Elimina» sulla riga, con il tasto «…» e la conferma | eseguito (emulatore) | regge: «Eliminare la domanda?», via solo lei |
| 18 | X, suggerimento, «Nuova chat»: dove finisce la domanda | eseguito (emulatore) | regge, ma cambia chat (3f) |
| 19 | Notifica dopo la morte del processo | solo letto | promette troppo (3c) |
| 20 | Stesso segno per la notifica della risposta e per quella «non partita» | solo letto | una sostituisce l'altra (3h) |
| 21 | Codice del `PendingIntent` con chiavi provvisorie negative | solo letto | regge: scontri trascurabili |
| 22 | Ripresa dopo la morte del processo: i gettoni ripartono da zero | solo letto | regge: all'avvio non ci sono bolle con cui confondersi |
| 23 | `pageAlive` e il `ChatViewModel` delle impostazioni | solo letto | regge: è lo stesso ViewModel della Home |
| 24 | Activity distrutta da Android con una temporanea aperta | solo letto | la temporanea si cancella. C'era già prima, e fuori da «Non conservare attività» è quasi impossibile |
| 25 | Chat aperta cancellata dal cassetto o da `imposta` con la domanda ripresa nel campo | solo letto | regge: il testo resta nel campo come bozza, la ripresa nel runtime se ne va |
| 26 | Domanda ripresa cambiata a mano e mandata | solo letto | regge: resta fra le riprese fino al prossimo svuotamento, poi esce come bozza |
| 27 | `stays` con la richiesta di «Riprova» | solo letto | regge: la richiesta è uguale, la bolla è fra le riprese |
| 28 | Testo nei registri | solo letto | regge: nessun registro nuovo |
| 29 | «Elimina» con la riga che cambia mentre la conferma è aperta | solo letto | regge: chiave e testo devono coincidere |

In tutto **29 tentativi: 18 eseguiti, 11 solo letti**.

## Dopo aver letto il report

Ho scritto i rilievi prima di aprire `F6d-report.md`. Dove non sono d'accordo:

- **«Restano: le pillole valgono per la prossima domanda che parte, anche se è un suggerimento».** Il report lo dichiara come limite, ma la
  regola 4 dice proprio il contrario: «un suggerimento non le porta via e non le manda». Il report non dice nemmeno che con «Modifica» la
  pillola della bolla parte con la modifica (rilievo 1).
- **«Una temporanea lasciata: le sue domande riprese se ne vanno con lei» e «la notifica se ne va quando la chat si apre…».** Vero per la
  bolla e per la ripresa, non per la notifica (rilievo 2).
- **«Un suggerimento non manda le loro foto».** Vero. La voce le manda ancora (3a).
- **«È rimasta nella chat».** Vale solo finché il processo vive (3c).

D'accordo sul resto. La ripresa dopo la ricreazione (4a) l'ho trovata più solida della mia idea della verifica 8. Il pop-up e «Rigenera»
tornati come su `0b926d06` sono voluti. La 4b regge, e anche «Elimina» solo per le righe non inviate.

## Le prove da aggiungere

Sono in `D:\pampai-build\f12-6d-critico\verifica9\Critico9Test.kt` e vanno copiate nel pacchetto `chat` delle prove di
`feature-assistant`. Oggi ne cadono sette, che dopo le correzioni devono passare tutte tranne `popupRefusedState`, che è voluta:

- `suggestionLeavesPills` ed `editAfterCrossLeavesPills` (rilievo 1);
- `temporaryLeftTakesNotificationToo` (rilievo 2);
- `voiceAfterCrossLeavesPhoto` (3a);
- `closedAppForgetsTemporaryBubble` (3b, se si decide di correggerla);
- `deleteUnsentKeepsUnreadReply` (3g, da decidere).

`Critico9GameTest.kt` è il gioco di `TakenBackTest` con 550 semi. `Critico9BaseTest.kt` è il confronto con `1f109ebf`.

## Cosa non ho verificato

- Il Tab S9 e il telefono di Alessio, che non ho toccato.
- La notifica vera a schermo: sull'emulatore il rifiuto di Android non si ottiene a comando. I rilievi 2 e 3c sono provati in Robolectric
  o solo letti.
- La APK R8: ho usato solo la debug.
- La suite intera: ho eseguito solo `TakenBackTest`, `EmptyPageTest` e le mie prove.
- Le foto e le pillole insieme a schermo: la foto l'ho provata solo in Robolectric.
- TalkBack sulla riga «Non inviata», ascoltato.

## File di lavoro e pulizia

- Prove e catture sono in `D:\pampai-build\f12-6d-critico\verifica9\`.
- Il confronto con `1f109ebf` l'ho fatto rimettendo per poco i due moduli a quel commit. Dopo li ho riportati a `HEAD` e `git status` era
  pulito.
- Nel worktree resta solo questo verbale. Ho usato l'emulatore `Medium_Phone` (`emulator-5554`), già acceso da altri. Non l'ho spento e non
  ho cambiato le impostazioni. La APK è disinstallata e il lucchetto rilasciato.
