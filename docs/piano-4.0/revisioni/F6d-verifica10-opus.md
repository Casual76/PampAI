# F12.pampai.6d: decima verifica (critico indipendente, Claude Opus 5.5)

Data: 18/12/2026. Differenza guardata: `37973a65..4f8fdab8`, senza `docs`. Engine in sola lettura, `2f13ea06`.

## Verdetto: SI UNISCE

Le correzioni della verifica 9 reggono, tutte e tre. Ho rifatto le sue prove: le cinque rosse per i rilievi 1 e 2 e per le note 3a e 3g
ora sono verdi. Restano rosse le due che dovevano restarlo (`popupRefusedState`, voluta; `closedAppForgetsTemporaryBubble`, nota 3b
lasciata com'è).

Poi ho scritto un gioco nuovo, con foto, pillole e voce: 600 sequenze casuali, con una o due Activity e con le cancellazioni. Dopo ogni
mossa controlla tre cose:
- nessuna foto parte con una domanda che non è la sua;
- nessuna pillola parte con una domanda che non l'aveva;
- una domanda ripresa e ancora intera nel campo ha sempre le sue pillole accese e le sue foto nel vassoio.

Regge in tutti i semi. Per sapere che non è cieco ho rimesso per poco il codice di prima su pillole e voce: cadono 43 semi su 250.

Non ho trovato niente di bloccante né da correggere dentro questa differenza. Restano note: quasi tutte c'erano già, o chiedono due
guasti insieme.

## Rilievi

### 1. La domanda ripresa e poi corretta a mano non è più «sua» · nota (da decidere con Alessio)

- **Dove:** `ChatViewModel.kt:1284` (`takenBack` vale solo per le domande intere nel campo), `ChatComposer.kt:175` (`startEditing`
  riscrive il campo).
- **Scenario A.** Domanda con foto e «Cerca sul web», non partita. Tocco la X e correggo una parola («Cerca con calma» → «Cerca con
  calma domani»). Poi tocco un suggerimento: la foto e tutte e due le pillole partono con il suggerimento.
- **Scenario B.** Stessa domanda corretta, poi «Modifica» su un altro messaggio. Il testo corretto sparisce: non è nel campo e non torna
  bolla. La foto e «Cerca sul web» partono con la modifica.
- **Perché:** è il disegno. Una domanda cambiata diventa una bozza come le altre, e «Modifica» ha sempre riscritto le bozze. C'era già
  prima di questa differenza. La foto e la pillola si vedono nel vassoio.
- **Però:** la X serve proprio «per correggerla». La regola 1 dice che le foto partono «solo con lei», e dopo una correzione per chi
  usa l'app è ancora lei. Nello scenario B una domanda sparisce (regola 4).
- **Prova:** `editedThenSuggestion` ed `editedThenModifica` falliscono.
- **Quanto capita:** poco. Serve la X, una correzione, e poi un suggerimento o «Modifica» invece di mandarla.
- **Se si vuole chiudere:** riconoscere la domanda ripresa per gettone, non per testo intero; oppure, prima di `startEditing`, rimettere
  come bolla anche quelle cambiate, con il loro testo nuovo.

### 2. «Elimina» su una di due bolle toglie la notifica che parla dell'altra · nota

- **Dove:** `TurnQueue.kt:99` e `:109`. La notifica ha un segno per chat. La riga del cassetto mostra la prima bolla (`newChats`,
  `distinctBy`), mentre la notifica è dell'ultima rifiutata.
- **Scenario.** In una chat nuova due domande a voce vengono rifiutate. Dal cassetto «Elimina» toglie la prima. La seconda resta, ma la
  sua notifica «È rimasta nella chat» se ne va.
- **Prova:** `twoBubblesDeleteRowKeepsLastNotice` fallisce, mentre la seconda bolla c'è ancora.
- **Quanto capita:** raro, servono due rifiuti di Android nella stessa chat. La bolla non si perde, si perde solo l'avviso.

### 3. Altre note

- **3a. Il segno è lo stesso per la risposta e per «non partita»** (lo dice anche il report). «Elimina» toglie anche l'avviso di una
  risposta arrivata nella stessa chat. Si vede solo in una chat di soli comandi. Prima faceva lo stesso (`chatOpened`), e in più
  toglieva il pallino. Prova: `deleteUnsentCancelsReplyNotification`, che mostra la chiamata.
- **3b. Pillola accesa a mano prima della X** su una domanda che ha la stessa pillola: «Modifica» la spegne, e un suggerimento parte
  senza. Il report lo dichiara: non si distingue chi l'ha accesa. Prova: `manualPillThenCrossThenModifica`.
- **3c. Pillola spenta a mano sulla domanda ripresa**, poi la domanda torna bolla: torna con la pillola di prima, e «Riprova» la manda
  così. Vale lo stesso per una foto tolta dal vassoio: la bolla torna com'era. È coerente, ma dalla bolla le pillole non si vedono.
  Prova: `pillOffThenBackStillHasIt`.
- **3d. Notifica rimasta con la chiave vecchia** (solo letto, c'era già). Se la bolla è nata in una chat nuova e poi `bind` le dà l'id,
  `unbubble` toglie la notifica col segno nuovo. Quella col segno provvisorio resta fino al tocco. Servono tre chat occupate e una domanda
  a voce rifiutata. La frase nuova «Se non la trovi, chiedimelo di nuovo» copre anche questo caso.
- **3e. X su un'altra bolla mentre un invio si prepara** (solo letto). `send` calcola `staying` prima di aspettare il modello e il
  controllo delle immagini. Se in quella finestra la X riporta nel campo una domanda con «Cerca sul web», la pillola può partire con
  l'invio e spegnersi. È una gara di pochi istanti, e prima di questa differenza andava peggio.

## Cosa ho provato a rompere

| # | Tentativo | Come | Esito |
| --- | --- | --- | --- |
| 1 | Pillole con un suggerimento (`suggestionLeavesPills`, v9) | eseguito | regge |
| 2 | Pillole con «Modifica» (`editAfterCrossLeavesPills`, v9) | eseguito | regge |
| 3 | Foto con la voce (`voiceAfterCrossLeavesPhoto`, v9) | eseguito | regge |
| 4 | Notifica della temporanea lasciata (`temporaryLeftTakesNotificationToo`, v9) | eseguito | regge |
| 5 | «Elimina» e il pallino (`deleteUnsentKeepsUnreadReply`, v9) | eseguito | regge |
| 6 | Le altre prove della v9: «Elimina» con due bolle, «Riprova» rifiutato due volte, X e «Riprova» rifiutato, Activity ricreata | eseguito | reggono |
| 7 | Temporanea nuova e PampAI chiusa (`closedAppForgetsTemporaryBubble`) | eseguito | rotta come prima (nota 3b della v9, lasciata) |
| 8 | Pop-up col servizio rifiutato (`popupRefusedState`) | eseguito | come voluto |
| 9 | Gioco della v9, 550 semi (2001–2200, 7001–7150, 301–500) | eseguito | regge |
| 10 | Gioco nuovo con foto, pillole e voce: 250 semi su una pagina, 150 con due Activity, 200 con le cancellazioni | eseguito | regge |
| 11 | Lo stesso gioco con il codice di prima su pillole e voce | eseguito | cadono 43 semi su 250: il gioco vede |
| 12 | X, correzione, suggerimento | eseguito | nota 1 |
| 13 | X, correzione, «Modifica» | eseguito | nota 1 |
| 14 | Pillola accesa a mano, X, «Modifica» | eseguito | nota 3b |
| 15 | «Elimina» e la notifica della stessa chat | eseguito | nota 3a |
| 16 | Due bolle rifiutate nella stessa chat, «Elimina» su una | eseguito | nota 2 |
| 17 | La voce con le pillole della domanda ripresa | eseguito | regge: partono senza, restano accese |
| 18 | X, suggerimento, poi la domanda ripresa mandata, poi una scritta a mano | eseguito | regge |
| 19 | Pillola spenta a mano, poi la domanda torna bolla | eseguito | nota 3c |
| 20 | `BubbleEdgesTest` e `TakenBackTest` consegnate | eseguito | 9 su 9, 14 su 14 |
| 21 | Una bolla che esce senza passare da `unbubble` | solo letto | regge: `unsent` cambia solo in `keep` e `unbubble` |
| 22 | `gone` sulla notifica di un'altra chat | solo letto | regge: usa la chiave della bolla stessa |
| 23 | Notifica col segno provvisorio dopo `bind` | solo letto | nota 3d, c'era già |
| 24 | «Riprova» rifiutato: notifica tolta e rimessa | solo letto (e prova 6) | regge: si toglie prima e si rimette dopo il rifiuto |
| 25 | X durante la preparazione di un invio | solo letto | nota 3e |
| 26 | Le chip sotto le risposte (luogo, seguito) | solo letto | regge: passano da `send` o finiscono nel campo |
| 27 | «Rigenera» con vassoio e pillole | solo letto | regge: non li usa |
| 28 | «Nuova chat», «Condividi», chat cambiata | solo letto | regge: `clearComposer` spegne comunque tutto dopo `leaveField` |
| 29 | `hold` all'Activity ricreata toglie la notifica | solo letto | regge: è la chat che torna a schermo |
| 30 | Testo della notifica nuova | solo letto | regge |

In tutto **30 tentativi: 20 eseguiti, 10 solo letti**.

## Dopo aver letto il report

Ho scritto i rilievi prima di aprire `F6d-report.md`. Dove non sono d'accordo:

- **«Tornata bolla, per esempio prima di «Modifica», la domanda si porta via le sue pillole».** Vale per la domanda intera. Se è stata
  corretta non torna bolla: il testo sparisce, e foto e pillola partono con la modifica (nota 1). Il report non lo dice.
- **«Ogni strada che toglie una bolla … toglie la notifica di quella chat».** È vero, ma con due bolle nella stessa chat la notifica
  tolta può essere quella dell'altra (nota 2). Con la chiave provvisoria, quella vecchia resta (nota 3d).
- **«Il gioco del critico, 550 semi, passa tutto».** Confermo, e passa anche il mio con foto, pillole e voce.

D'accordo sul resto: le pillole accese a mano (3b), il segno comune (3a), la frase nuova per la nota 3c della v9, e le due prove della v9
lasciate fuori.

## Cosa non ho verificato

- Nessun dispositivo né emulatore: tutto in Robolectric o letto. La notifica vera a schermo non l'ho vista.
- La suite intera, lint, la APK R8: ho eseguito solo le prove della chat elencate sopra.
- La pillola vista a schermo dopo il suggerimento. Il comportamento l'ho controllato solo nello stato del ViewModel.

## File di lavoro e pulizia

- Le mie prove sono in `D:\pampai-build\f12-6d-critico\verifica10\`. `Critico10Test.kt` ha le prove mirate: sei rosse, una per nota,
  le altre verdi. `Critico10GameTest.kt` è il gioco con foto, pillole e voce (`pills*`). Per rifarle, si copiano nel pacchetto `chat` delle
  prove di `feature-assistant`.
- Il codice di prima per la prova del gioco l'ho rimesso subito con `git checkout`. Nel worktree resta solo questo verbale.
- Un primo lotto dei giochi l'ha fermato il limite di tempo del mio comando: il posto Gradle si è liberato da solo, e l'ho rifatto per
  intero.
