# F12.pampai.6d · Permesso e suono delle notifiche, seconda verifica (critico Opus)

Codice guardato: `944a2402..25611738`, ramo `f12/6d-piu-chat`. Data: 17/12/2026.
I rilievi sono stati fissati **prima** di aprire `F6d-report.md` e `F6d-verifica-permesso-opus.md`; il confronto è in fondo.

## Verdetto

**NON SI UNISCE** così com'è. Non c'è nessun bloccante. Mancano tre correzioni piccole al codice (R1, R2, R3) e una alle prove (R4).
Quella di R1 è una riga, l'ho provata e regge. Quelle di R2 e R3 sono proposte, non provate.

I rilievi del primo giro sono chiusi, tranne due parti segnalate in R3 e R4.

## Rilievi

### R1 · Dopo un suono, un'uscita nuova può restare muta oltre i 20 secondi: **da correggere**

`AssistantNotifications.kt:66-77`. La pausa di 30 secondi fra due suoni (`soundAt`) non finisce quando si torna in PampAI.

Scenario: due chat al lavoro. La prima risponde e suona. Dopo 2 secondi apri PampAI, leggi per 4 ed esci di nuovo. La seconda risponde
21 secondi dopo questa uscita: **resta muta**. La decisione dice che dopo 20 secondi si sente. «Più risposte insieme» non è questo caso:
in mezzo sei tornato. Succede quando fra il suono e la nuova uscita passano meno di 10 secondi.

Dimostrato con una prova che fallisce. **Correzione provata:** in `appVisible`, `if (visible) soundAt = null`. Il caso passa e
nessuna prova dell'autore cade.

### R2 · Cambiando chat, la riga finisce in cima a quella nuova, dove non si vede: **da correggere**

`AlertsOfferRow.kt:77` e `ChatTurns.kt:19`. La riga ricorda il turno ma non la chat. Il primo turno si chiama `turn-0` in **ogni** chat.

Scenario: chat con una sola domanda, esci e torni, la riga si vede. Apri una chat lunga: la riga va sotto il **primo** turno, molto più in
alto, invece che in fondo. Chi risale la trova in mezzo a una conversazione vecchia. Il rapporto dice che la riga «segue l'utente»: qui non
lo fa. Una chat con una sola domanda è il caso più comune.

Dimostrato due volte: sulla funzione (`turn-0` invece di `turn-107`) e sulla pagina vera, dove la riga non è nemmeno disegnata. Nasce da
queste modifiche: prima `opened()` chiudeva la riga cambiando chat. `ignoredRowComesBackOnce` non se ne accorge perché «cambia chat»
lasciando gli stessi messaggi.

**Proposta, non provata:** ricordare anche l'id della chat in `Row`. Se è un'altra, la riga va in fondo. Oppure R3 fatta in modo che la riga
finisca anche cambiando chat.

### R3 · Una riga ignorata non finisce all'uscita successiva: **da correggere**

`MainActivity.kt:247` e `AlertsOffer.kt:37-40`. `left()` è l'unico punto che chiude una riga già vista, ma parte **solo se Aria sta rispondendo**.

Scenario: vedi la riga, la ignori e Aria ha finito. Da lì esci e torni quante volte vuoi: la riga è sempre lì, e anche nelle altre chat.
Cinque uscite, cinque ritorni con la riga, **una** sola volta contata. La regola era «compare al massimo due volte».

Il rapporto lo scrive («fino alla prossima uscita con una risposta in corso»), quindi è voluto. Però il commento di `AlertsOffer` e il punto 5
della lista per il tablet dicono altro: «fino alla prossima uscita», «torna una volta alla prossima uscita, poi basta». Il primo critico
proponeva di farla finire «alla prima uscita dopo che si è vista»: è stata tolta la parte che la legava alla chat, ma non è stata aggiunta questa.

**Proposta, non provata:** a ogni uscita vera la riga già vista finisce; una nuova nasce solo con una risposta in corso. Se Alessio
preferisce com'è ora, vanno corretti il commento e la lista, e la regola.

### R4 · Nove protezioni si possono togliere senza che una prova cada: **da correggere** (le prime quattro)

| Protezione tolta | Perché non si vede |
|---|---|
| 1. `rememberSaveable` su `refusedBefore` (`AlertsOfferRow.kt:132`) | `rotationUnderDialogKeepsRefusal` **non ruota niente**. L'orologio è fermo e la pagina non viene ricreata: contata, resta 1. Facendolo avanzare diventa 2, e la prova cade davvero |
| 2. `setSilent(true)` sull'avanzamento (`AssistantNotifications.kt:94`) | in `progressIsAlwaysMuted` l'aiuto `sounds` è falso per ogni notifica fuori da `aria_risposte`. La verifica è sempre vera |
| 3. `elapsedRealtime` al posto di un orologio che si ferma nel sonno | nessuna prova col telefono che dorme |
| 4. Soglia di 20 secondi portata a 19,1 | le prove saltano da 19 a 21 |
| 5. Pausa di 30 secondi portata a 3,5 | si provano solo 3 e 34 secondi |
| 6. «La domanda non è partita» del pop-up resa rumorosa | manca la prova in `AssistantRuntime.kt:486` |
| 7. «Avvisa una volta sola» aggiunto alle risposte | una risposta aggiornata nella stessa chat resterebbe muta |
| 8. `middle > 0f` nella riga | riga salita oltre il bordo alto |
| 9. `RESUMED` abbassato a `STARTED` | riga contata con PampAI visibile ma non davanti |

Il codice di oggi è giusto in tutti e nove i casi. La 2 conta per chi ha alzato «Aria» a mano: senza quella riga l'avanzamento suonerebbe.

### Note (non bloccano)

- **R5 · Indietro al primo dialogo apre le impostazioni di Android** (`AlertsOfferRow.kt:141`). Il rapporto lo dichiara e non si salva nessun no.
  Però chi preme Indietro vuole uscire, e si trova in un'altra app. In più, se Aria sta ancora rispondendo, quel viaggio vale come uscita:
  al ritorno la riga conta per la **seconda** volta, e dopo non si ripresenta più. Dimostrato con «Sì» su Android 12 (contate 2, non 1).
- **R6 · La riga si conta anche se qualcosa la copre** (`AlertsOfferRow.kt:87`). Si guarda la posizione, non cosa c'è sopra. Con un velo
  opaco su tutta la chat si conta lo stesso. Dal codice può succedere tornando con una foto aperta a tutto schermo, o col pop-up di Aria sopra.
- **R7 · «Aria» ridotto a icona a mano** (`AssistantNotifications.kt:45`). Si eredita solo lo spento. Chi lo aveva abbassato al minimo riceve
  comunque risposte col suono. La regola parlava di «spento», quindi decide Alessio. Lo stesso vale al contrario: chi lo aveva alzato trova
  le risposte all'importanza normale e mute sotto i 20 secondi.
- **R8 · Domanda fatta nel pop-up e continuata in PampAI.** Se esci mentre risponde, la riga chiede «Vuoi che ti avvisi?» (`chatAnswering`
  la conta), ma la risposta resta muta per sempre, perché conta da dove è nata. Letto nel codice, non eseguito.
- **R9 · L'avanzamento ricompare.** Ora si rimanda a ogni uscita e a ogni ritorno in chat. Da Android 14 si può scartare a mano: tornerebbe ogni volta.
- **R10 · Una risposta che Android non mostra consuma il suono.** Solo se le notifiche erano spente e si accendono entro 30 secondi. La
  correzione di R1 copre anche il giro normale, che passa da PampAI.

## Che cosa ho provato a rompere

**64 tentativi: 48 eseguiti, 16 solo ragionati.** Sul codice pulito le prove dell'autore toccate sono tutte verdi: `ReplySoundTest`,
`AlertsOfferTest`, `ParallelRuntimeTest`, `AlertsOfferUiTest`, `AlertsPermissionRowTest`, `LeavingAppTest`.

### Prove nuove: 23 eseguite

| Tentativo | Esito |
|---|---|
| Risposta a 19,9 secondi | regge: muta |
| A 20,0 secondi | regge: suona |
| A 20,1 secondi | regge: suona |
| Suono, rientro, nuova uscita, 21 secondi | **rotto** (R1) |
| Risposta non mostrata e poi una mostrata | **rotto** (R10) |
| Tre risposte a 31 secondi l'una dall'altra | regge: tre suoni |
| Tre risposte a 20 secondi l'una dall'altra | regge: suonano la prima e la terza |
| Canale vecchio ridotto a icona | **rotto** (R7) |
| Canale vecchio alzato a mano | regge: avanzamento muto, risposte a importanza normale |
| Processo rinato, mai stato a schermo | muto, come dichiarato |
| Otto risposte insieme da fili diversi, 20 giri | regge: un suono solo |
| Errore e poi risposta dopo 2 secondi | regge: un suono |
| Notifica muta aggiornata con una che suona, stessa chat | regge |
| Gruppo delle notifiche mute | stesso gruppo «silent» per risposte e avanzamento, senza riepilogo: aspetto da guardare sul tablet |
| Android 10: 19,9 e 20,1 secondi | regge |
| Telefono che dorme 60 secondi | regge: il sonno conta |
| Altra chat, sulla pagina vera | **rotto** (R2) |
| Altra chat, sulla funzione | **rotto** (R2) |
| Cinque uscite senza risposta in corso | **rotto** (R3) |
| «Sì» che porta alle impostazioni, e ritorno | **rotto** (R5) |
| Riga sotto la barra in alto | solo misurata: nella chat corta sta ben dentro lo schermo |
| Riga coperta da un velo | **rotto** (R6) |
| Pagina ricreata davvero sotto il dialogo | il codice regge, la prova dell'autore no (R4) |

### Protezioni tolte: 24 eseguite

15 notate dalle prove dell'autore, 9 no (R4). Le ho tolte a gruppi; la 1 e la 2 anche in un giro a parte, con lo stesso esito.

Notate: pausa fra i suoni; conto che non riparte; pop-up muto; canale spento ereditato; conto una volta sola; riga dietro il campo; dialogo chiuso
che non apre le impostazioni dopo un rifiuto; testo del canale spento; avanzamento rimandato all'uscita; runtime che dice quando PampAI è
visibile; risposta muta che non consuma il suono; «Aria» guardato finché il canale nuovo non c'è; massimo due volte; attesa di 600 ms;
rifiuto riconosciuto dal cambio di stato.

### Correzione provata: 1 eseguita

R1, una riga: il caso passa e le prove dell'autore restano tutte verdi.

### Solo ragionati: 16

| Caso | Esito |
|---|---|
| Android 11–12 | regge: canali uguali, niente dialogo |
| Android 13, 14 e successivi | regge, salvo R9 |
| Aggiornamento con «Aria» acceso | regge |
| Canale nuovo spento | regge: la riga lo chiede e le impostazioni lo dicono |
| Canale nuovo reso muto a mano | regge: resta muto |
| «Aria» spento dopo l'aggiornamento | le risposte suonano ancora; scelta scritta dall'autore |
| Schermo spento | regge: vale come uscita e il tempo parte |
| Finestre affiancate, riquadri di altre app | regge: PampAI visibile, nessun avviso |
| Rotazione, dialoghi | regge |
| Scelta dei file aperta oltre 20 secondi | suona: PampAI non è visibile, secondo la regola |
| Ritorno nello stesso istante della risposta | regge: nei due ordini resta muta |
| Uscita entro 400 ms dalla risposta in un'altra chat | regge: muta |
| Processo ucciso con una domanda in corso | la domanda si perde, quindi niente da far suonare |
| «Non disturbare» e vibrazione | nessun codice li aggira: decide il canale |
| Promemoria, conferme, trascrizioni | canali propri, non toccati |
| Manifest, schema Room, `engine`, prompt, registri | invariati; nessun testo delle chat nei registri |

## Confronto con i due documenti

- **Non d'accordo, rapporto:** `rotationUnderDialogKeepsRefusal` «cade togliendo la protezione». Con `remember` al posto di
  `rememberSaveable`, cioè proprio la protezione dalla rotazione, resta verde (R4).
- **Non d'accordo, rapporto:** `progressIsAlwaysMuted` fra le prove «cadute togliendo il codice». Togliendo `setSilent` non cade (R4).
- **Non d'accordo, rapporto:** la riga «segue l'utente». Solo se il turno ha un nome diverso (R2).
- **Non d'accordo, rapporto:** dopo il legame tolto «è cambiata una cosa». Sono due: anche il posto nella chat nuova (R2).
- **Incompleto, rapporto:** «dopo un suono le altre restano mute per 30 secondi» non dice che vale anche dopo essere tornati (R1).
- **Non d'accordo, primo critico:** togliere il legame con la chat «non toglie una regola». Serviva anche a sapere **dove** mettere la riga (R2).
- **D'accordo:** il primo dialogo chiuso con Indietro non si distingue da un «già negato». Resta fastidioso (R5), ma non c'è un modo sicuro.
- **D'accordo** sul resto: conto dei 600 ms, «Sì» che apre sempre qualcosa, dialogo chiuso che non è un no, canale spento rispettato.

## Codice che si può togliere

Poco. La correzione ha già semplificato. Resta `ensureChannel()`, che riscrive il canale «Aria» a ogni avanzamento solo per
aggiornarne la descrizione: basta una volta per processo. Non provato.

## Cosa non ho verificato

- Niente dispositivi né emulatori: il suono, la vibrazione e «Non disturbare» veri non li ho sentiti. Robolectric dice solo come è fatta la notifica.
- Il gruppo «silent» su Android 16 e su Samsung.
- Non ho rieseguito le 2.767 prove, `lintDebug` e `assembleDebug`: solo le sei classi toccate.
- Le proposte per R2 e R3.

## Cosa guardare sul tablet

1. Due chat al lavoro. La prima suona: apri, leggi 4 secondi, esci. La seconda deve suonare (R1).
2. Vedi la riga in una chat con una domanda sola, poi apri una chat lunga: dov'è la riga? (R2)
3. Ignora la riga ed esci e rientra tre volte senza domande in corso: c'è ancora? (R3)
4. «Sì», poi Indietro sul dialogo: dà fastidio trovarsi nelle impostazioni? (R5)
5. Risposta a schermo spento da un minuto, e con «Non disturbare» acceso.
6. Aggiorna da una versione con «Aria» spento: nessuna risposta deve suonare.
7. Tre risposte mute e l'avanzamento insieme: come appaiono nella tendina?

## Stato del worktree

Modifiche di prova tolte tutte, niente commit. Resta solo questo verbale.
