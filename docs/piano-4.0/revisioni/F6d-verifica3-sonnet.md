# F12.pampai.6d · Verifica 3 (Sonnet 5.5)

**Verdetto: NON SI UNISCE.** Le correzioni del giro 2 fanno quello che dicono. Quella di G2-1 porta però un difetto nel
percorso più usato: **la prima domanda di ogni chat nuova compare come «In coda», anche con tutti i posti liberi** (R3-1).
La correzione è piccola.

Commit `1e78916a`, `engine` a `2f13ea06` come `origin/main`. Sola lettura: niente Gradle, niente dispositivi, niente
commit. **Tutto quello che segue è letto nel codice e nelle prove, niente è stato eseguito da me.** Le 2.632 prove verdi e
le controprove sono quelle del report.

## Rilievi del giro 2

| Rilievo | Esito | Nota |
| --- | --- | --- |
| G2-1 Sonnet, N2-5 Opus: la quarta chat sparisce | **Chiuso** nella sostanza (si ritrova, si riapre, si toglie), ma porta R3-1 | |
| G2-2 Sonnet, N2-1 Opus: aiuto immagini e limite condiviso | **Chiuso** | Il limite passa solo dentro un turno di chat. Il rifiuto di «Solo modelli gratuiti» resta distinto |
| G2-3: report con le righe vecchie | **Chiuso** | |
| G2-4: microfono a vuoto zittisce Aria | **Chiuso**, con un effetto collaterale (R3-2) | |
| G2-5, N2-6: prove mancanti | **Chiuso** | Manca solo l'Activity vera ricreata da Android, dichiarato |
| C2-1 Opus: Aria legge mentre scrivo | **Chiuso** nella stessa chat e nel pop-up, continua se scrivo altrove | |
| C2-2 Opus: pop-up «occupato» dopo la cancellazione | **Chiuso** | Anche «Cancella tutto» chiude e attende l'ascolto |
| N2-2: limite locale nei Consumi come errore | **Chiuso** | Vedi sotto |
| N2-3: titolo sotto limite | **Chiuso** | |
| N2-4: tre permessi in fila | **Aperto**, dichiarato | |
| N2-7: `main` avanzato | **Chiuso** | |

## Rilievi nuovi

### R3-1 · **Bloccante** · La prima domanda di ogni chat nuova passa per la bolla «In coda»

- **Dove:** `AssistantRuntime.kt:251-252` (`starting`), `ChatViewModel.kt:392-393` e `:618`, `ChatRoute.kt:744`
  (`!state.starting`), `AriaDrawer.kt:672`.
- **Scenario:** app aperta, niente in corso. Scrivo «ciao» e invio.
- **Cosa succede:** il turno parte subito, ma `starting` è pieno per **qualunque** turno di chat nuova in corso, anche uno
  che non ha mai aspettato (non guarda `waited`). Il ViewModel lo mette in `state.queued`. La pagina quindi **nasconde la
  bolla viva** (niente stato di Aria) e mostra la bolla tenue con «In coda» e la X. Resta così finché il motore non ha
  fatto il controllo iniziale, creato la chat e scritto il primo messaggio. Poi la pagina cambia forma.
- **Anche l'animazione si rompe:** prima la bolla saliva dal campo all'invio (`claimLive`). Ora all'invio non si muove
  (`claimQueued` non è armata), la richiesta resta armata e la bolla **sale una seconda volta** quando Room scrive il
  messaggio (`claim`, `ChatRoute.kt:692`).
- **Anche le liste:** nel cassetto e nelle recenti la stessa domanda è «In coda» finché non è salvata, anche se sta già
  partendo. Lo stesso vale per la quarta chat appena promossa mentre la guardo.
- **Quanto dura:** non l'ho misurato. Con un testo semplice conta l'avvio del servizio, la creazione del motore e due
  scritture su disco; al primo invio dopo l'apertura o con l'aiuto immagini di più.
- **Ho provato a smentirlo:** ho cercato un filtro che tenesse fuori il primo turno. `queued(item)` porta
  `conversationId = null` e la pagina nuova ha `selected = null`, quindi il filtro lo lascia passare. In `main` e in
  `fe82200b` la riga 744 non aveva la condizione. `removeDuringPreflightRestoresQuestion` conferma che `starting` è pieno
  per un turno in corso. Nessuna prova manda la prima domanda di una chat nuova con posti liberi e guarda la pagina:
  `queuedDraft` parte sempre con tre posti pieni.
- **Correzione proposta:** `starting` serve solo a «Ferma» per restituire il testo (`takeWaiting`). Non metterlo in
  `state.queued` e togliere `!state.starting`: resta la bolla viva di prima. Il ramo di `unqueue` per `starting` e
  `ChatUiState.starting` diventano inutili (si perde la X durante il controllo, resta «Ferma»). In `NewChat` distinguere
  «aspetta» da «in corso» e scrivere «In coda» solo nel primo caso. Prova: posti liberi, primo invio, prima del primo
  salvataggio nessun «In coda» nella pagina né nel cassetto, e la bolla viva c'è.

### R3-2 · Nota · Dopo il microfono Aria ricomincia la lettura da capo

- **Dove:** `AssistantRuntime.kt:279-285` (`endListening`) e la raccolta a `:343-347`.
- **Scenario:** Aria sta leggendo una risposta lunga. Apro il microfono per **dettare nel campo** (o esce un ascolto a
  vuoto). Alla fine torna lo stato di prima e parte `speaker.restart()`, che azzera quanto già letto: Aria rilegge dalla
  prima frase, anche mentre correggo il testo dettato. Vale anche se la dettatura è riuscita.
- Accettarlo e scriverlo, oppure ripartire dal punto raggiunto, o non riprendere dopo una dettatura riuscita. Solo letto.

### R3-3 · Nota · Riaprire una «Non inviata» la consuma

- **Dove:** `ChatViewModel.kt:1225-1231` e `clearComposer()`.
- **Scenario:** tocco la riga «Non inviata» per vedere cos'era (con una foto). Testo e foto vanno nel campo, la riga
  sparisce. Apro un'altra chat senza inviare: il campo si svuota e **domanda e foto sono perse**.
- È il comportamento normale di una bozza, ma la riga sembrava un posto dove restava. Va almeno guardato sul tablet.

**Si può togliere una «Non inviata»?** Non resta per sempre. Non ha un comando «Elimina» (nessuna pressione lunga, giusto
così): si toglie aprendola e svuotando il campo, o con «Cancella tutto». Muore anche col processo, e senza turni in corso il
servizio non lo tiene vivo.

### R3-4 · Nota · La seconda domanda cambia chat se la prima non parte

Due domande di fila in una chat nuova, la prima fallisce prima di nascere: la seconda **sparisce dalla pagina** e prosegue
come chat a parte, senza il contesto della prima. Il report lo dichiara come scelta (`TurnQueue.kt:131-135`). Lo segnalo
perché chi guarda la pagina non ha nessun avviso di dove sia finita.

### R3-5 · Nota · Due limiti delle prove nuove

- `fourthReopensFromRecent` e `fourthReopensFromDrawer` montano a mano `QueuedBubble`: le condizioni di `ChatRoute` non
  sono provate (da qui R3-1).
- `oneRowThroughoutFirstSave` chiama ogni volta `history.first()`, cioè una sottoscrizione nuova: controlla le istantanee,
  non che il flusso tenuto aperto non sfarfalli al passaggio. Leggendo il codice il doppione è escluso (`creatingId`).

Nelle prove nuove non ho visto instabilità evidenti: la finestra dei 400 ms è diventata virtuale, le attese reali hanno
tetti di secondi.

## I percorsi di G2-1, a mano

| Percorso | Cosa si vede |
| --- | --- |
| Tre al lavoro, quarta nuova | Riga «Aria inizierà appena finirà…», bolla «In coda» con X, «Ferma» nel campo. Nel cassetto e nelle recenti una riga con l'inizio della domanda e «In coda» |
| Cambio pagina e ritorno (cassetto, recenti) | La riga resta, il tocco riporta la bolla, evidenziata nel cassetto. Niente in Room |
| Ricerca | La riga compare se il testo cercato è nei primi 80 caratteri |
| X | La domanda torna nel campo, la riga sparisce, le successive restano |
| «Ferma» | Tornano nel campo tutte le domande di quella chat. «Ferma tutto» dalla notifica le scarta, come prima per la coda |
| La quarta parte mentre sono altrove | La riga resta «In coda» fino al primo salvataggio (R3-1), poi è una chat salvata, col pallino a risposta finita |
| Parte mentre la guardo | Sparisce «Aria inizierà…», la bolla resta «In coda» fino al salvataggio (R3-1), poi domanda e risposta |
| Fallisce prima di nascere, sono sulla pagina | Bolla con l'errore e testo di nuovo nel campo |
| Fallisce, sono altrove con app davanti | «Non inviata» nelle liste e avviso con «Apri» |
| Fallisce, app dietro | Notifica senza il testo della domanda, il tocco apre la pagina |
| Due chat nuove con lo stesso testo | Due righe uguali, chiavi distinte, la X toglie quella giusta |
| Più domande nella stessa chat nuova | Tutte in fila, seguono l'id della chat quando nasce (caso del fallimento: R3-4) |
| App tolta dalle recenti e riaperta | Stesso processo: pagina nuova, righe presenti. Processo morto: si perdono, dichiarato |
| Rotazione | La coda è nel runtime, non cambia |
| Schermo bloccato | Cassetto e recenti senza righe né titoli |

## Il resto

- **Righe «In coda» e «Non inviata»:** `FluidSidebarRow` e `FluidQueuedBubble` dell'engine, testi in italiano. Sulle righe
  nuove nessuna azione oltre al tocco. Stanno sopra fissate e recenti, come dichiarato. Al passaggio a chat salvata non
  vedo doppioni. TalkBack si giudica solo sul dispositivo.
- **Voce:** domanda scritta nella stessa chat e nel pop-up ferma la lettura, in un'altra no. Ascolto a vuoto e cancellazione
  col microfono acceso tornano a riposo.
- **Consumi:** si escludono solo i tentativi senza uso e senza codice HTTP nati dal limite locale (o dal diniego
  `COOLDOWN`). I 429 veri hanno il codice HTTP, anche quelli ripuliti per la memoria (`stripText` lo conserva). Il tetto
  dei gratuiti resta. Non ho trovato invii veri persi.
- **Regole:** schema Room, manifest, Gradle ed `engine` senza differenze da `origin/main`. Il nome `@Test` nuovo più lungo è
  di 38 caratteri. Non ho trovato codice morto rimasto dal giro 1.

## Da guardare sul tablet

1. Primo invio di una chat nuova, con e senza foto: nessun «In coda», un solo movimento della bolla (dopo R3-1).
2. Tre posti pieni e due chat nuove: riaprirle dalle due liste, X sulla prima, passaggio della seconda a chat salvata.
3. Foto rifiutata prima della partenza: «Non inviata», avviso, notifica, ritorno nel campo.
4. Dettatura mentre Aria legge (R3-2), e domanda scritta mentre legge, nell'app e nel pop-up.
5. «Non conservare le attività», app tolta dalle recenti col servizio vivo, schermo bloccato.
6. TalkBack su stato, data, puntina e pallino; allineamento delle righe nuove.
