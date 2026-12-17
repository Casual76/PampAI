# F12.pampai.6d · Verifica 7 (Opus, critico indipendente)

- **Codice:** `3cefa530..0b926d06` (il codice è quello di `b3a7ebdb`), engine `2f13ea06`.
- **Data:** 17 dicembre 2026.
- **Come:** lettura, prove in Robolectric scritte apposta e poi tolte, app vera su un emulatore tablet mio (Android 15). Sull'emulatore ho confrontato sempre la build nuova (`b3a7ebdb`) con quella di prima (`3cefa530`).
- **Verdetto: NON SI UNISCE.** Un testo si perde ancora (1), e il campo ha due difetti nuovi (2 e 3).

La parte sulle due Activity, che era lo scopo della differenza, regge. Regge anche la lista della chat.

## Rilievi

### 1. Bloccante (regola 1) · Rientrando da un'altra porta, la domanda non partita sparisce

**Dove:** `ChatViewModel.kt:1251` (`onChatVisible`), `:1269` (`onActivityResumed`), `:1275` (`recoverUnsent`), `:1685` (`clearComposer`). Poi `ChatRoute.kt:198-201`.

**Cosa succede:**
1. Alessio manda una domanda in una chat e va alla Home. La domanda non parte, e aspetta nella sua chat.
2. Rientra con «Condividi», con la scorciatoia «Nuova chat» o dall'avviso di **un'altra** chat.
3. Appena PampAI torna davanti, la domanda viene tolta dalla memoria e rimessa nel campo.
4. Un fotogramma dopo arriva la richiesta da fuori, che cambia chat e svuota il campo.

La domanda non è più nel campo, non è nella chat e non torna riaprendola. Anche il pallino è sparito.

**Dimostrato sull'app vera**, aprendo poi la chat dal cassetto:

| Si rientra da | `b3a7ebdb` | `3cefa530` |
|---|---|---|
| Icona | torna nel campo | torna nel campo |
| «Nuova chat» | **persa** | **persa** |
| «Condividi» | **persa** (2 volte su 2) | **persa** |
| Avviso di un'altra chat | **persa** (2 volte su 2) | **persa** |

Dimostrato anche in Robolectric, con `vm.open(altra)` e con `vm.newConversation()` subito dopo il ritorno.

**Con «Condividi» si perde anche il testo condiviso.** Il campo arriva vuoto in tutte le prove, mentre «Condividi» da solo funziona. La causa più probabile, letta nel codice: l'effetto che riempie il campo finisce con `viewModel.draft.value = null`, e cancella il testo nuovo che la richiesta ci ha appena messo.

**Non è un difetto nuovo di questa differenza:** c'era già in `3cefa530`. Su `main` però il recupero delle domande non c'è ancora, quindi ci entrerebbe con questa unione.

**Quanto è probabile:** raro, perché serve una domanda che fallisce prima di essere salvata. Quando succede, però, rientrare dall'avviso di un'altra chat è un gesto normale.

**Come si può correggere:** se c'è una richiesta da fuori in attesa, va eseguita prima del recupero. All'apertura è già così: `EntryRequestEffect` viene prima di `ChatRoute`. E `draft` va azzerato solo se contiene ancora il testo appena messo (`compareAndSet(incoming, null)`).

### 2. Da correggere (regole 1 e 5, difetto nuovo) · La domanda che torna spezza la frase che si sta scrivendo

**Dove:** `AssistantComposer.kt:395`.

Ogni testo che arriva da fuori porta il cursore in fondo, anche se Alessio sta scrivendo. Il resto della frase finisce dopo la domanda tornata.

**Dimostrato sull'app vera**, scrivendo a ritmo normale mentre la domanda torna:

- **Adesso:** `Domani vogli⏎⏎Prima richiestao uscire presto e andare al mare…`
- **In `3cefa530`:** `Domani voglio uscire presto e andare al mare… ⏎⏎Prima richiesta`

**Quanto è probabile:** è il caso più facile da incontrare. Dopo aver mandato una domanda si scrive spesso la successiva, soprattutto se la prima era in coda.

**Correzione provata:** se il campo non è vuoto e il testo nuovo comincia con quello già scritto, il cursore resta dov'è, al massimo alla fine del testo scritto. Altrimenti va in fondo. Con questa modifica la frase resta intera. Delle 56 prove di `EmptyPageTest` ne cade una sola, `savedFailureReturnsToField`, alla riga 542: chiede il cursore in fondo anche con «Bozza» già scritta, cioè fissa proprio questo difetto. Va cambiata.

### 3. Da correggere (regola 5, difetto nuovo, raro) · Due tasti nello stesso fotogramma: il secondo si perde

**Dove:** `AssistantComposer.kt:394-402`. Vale per la chat e per il campo del pop-up.

`BasicTextField` con `TextFieldValue` scarta un cambiamento uguale all'ultimo valore disegnato. Se fra due fotogrammi si scrive una lettera e la si cancella, la cancellazione viene scartata e la lettera resta. Il campo con la sola stringa, usato prima, non ha questo limite.

**Dimostrato:**

- Robolectric, con gli stessi comandi della tastiera: prima `ciao`, adesso `ciaoa`.
- App vera, 20 volte lettera + Cancella senza pausa: in `3cefa530` resta `ciao` in 9 giri su 9. Adesso a riposo si rompe a ogni giro: `ciaoaaa`, `ciaaaa`, e anche `cia` o `c`, cioè si perdono lettere già scritte.
- 60 sequenze casuali di comandi della tastiera (scrittura, composizione, correzione, cancellazione, selezione): 58 uguali a prima, 2 diverse per questo motivo.
- Se la tastiera toglie e rimette la composizione nello stesso fotogramma, adesso viene riavviata. Prima no.

**Quanto è probabile:** poco. Con almeno 10 ms fra un tasto e l'altro non è mai successo, nemmeno mentre Aria risponde. Serve un intoppo del disegno nel momento giusto, o una tastiera che manda più comandi insieme.

**Come si può correggere:** con il campo basato su `TextFieldState`, che permette di mettere il cursore e non ha questo filtro. Non l'ho provato. Se si decide di tenere il limite, va scritto nel report.

### 4. Nota · Una domanda che fallisce con PampAI in pausa non lascia nessun segno

**Dove:** `AssistantRuntime.kt:743` e `ChatViewModel.kt:1275`.

In pausa la domanda non torna più nel campo, ma per gli avvisi la chat conta ancora come «davanti»: niente pallino, niente notifica, niente avviso breve. Se poi l'Activity si chiude, il testo c'è ancora nella sua chat, ma nessuno lo dice.

- Dimostrato in Robolectric: nessun pallino, domanda ancora in attesa.
- La finestra è il tempo fra pausa e arresto: circa 1 secondo a ogni uscita, secondo il registro del Tab S9. È più lunga se sopra c'è un dialogo o la scelta di una foto.
- Con due Activity il pallino invece c'è (visto 3 volte), perché la nuova apre subito un'altra chat.
- Tornando alla stessa Activity la domanda torna con il suo avviso.

### 5. Nota · Se la domanda è già tornata nel campo, chiudere l'Activity la perde

Con due Activity e la domanda già tornata nel campo della vecchia, quella domanda se ne va con il campo, come ogni bozza non mandata (visto sull'emulatore da 3 secondi in su). Non è nuovo, ma è il confine della correzione.

### 6. Nota, fuori dalla differenza · Scrivere subito dopo «Invia» lascia nel campo la domanda mandata

Se si ricomincia a scrivere mentre la domanda si prepara, il campo non si svuota: `Prima richiestaDomani voglio…`. Succede anche in `3cefa530`, perché `submit()` svuota il campo solo se il testo non è cambiato.

## Cosa ho provato a rompere

| # | Tentativo | Come | Esito |
|---|---|---|---|
| 1 | Rientro da «Nuova chat» con una domanda non partita | eseguito (app vera, Robolectric) | **rotto** (1) |
| 2 | Rientro da «Condividi» | eseguito (app vera) | **rotto** (1) |
| 3 | Rientro dall'avviso di un'altra chat | eseguito (app vera, Robolectric) | **rotto** (1) |
| 4 | Rientro dall'icona | eseguito (app vera) | regge |
| 5 | «Condividi» da solo: app davanti, dietro, chiusa | eseguito (app vera) | regge |
| 6 | Domanda che torna mentre si scrive | eseguito (app vera, Robolectric) | **rotto** (2) |
| 7 | Comandi della tastiera a caso, campo della chat | eseguito, 60 sequenze | **rotto** in 2 (3) |
| 8 | Comandi della tastiera a caso, campo del pop-up | eseguito, 60 sequenze | **rotto** in 2 (3) |
| 9 | Lettera e Cancella senza pausa | eseguito (app vera, debug e R8) | **rotto** (3) |
| 10 | Lettera e Cancella con pause da 10 a 120 ms, a riposo | eseguito (app vera, R8) | regge |
| 11 | Lettera e Cancella con pause da 10 a 50 ms, mentre Aria risponde | eseguito (app vera, R8) | regge |
| 12 | Composizione tolta e rimessa nello stesso fotogramma | eseguito | **riavvia la tastiera** (3) |
| 13 | Domanda che fallisce in pausa, poi Activity chiusa | eseguito (Robolectric) | testo salvo, nessun segno (4) |
| 14 | Due Activity, riapertura 0,1–1 s dopo l'invio | eseguito, 3 volte (app vera) | regge: domanda ritrovata, col pallino |
| 15 | Due Activity, riapertura 3–6 s dopo l'invio | eseguito, 3 volte (app vera) | persa col campo vecchio (5) |
| 16 | Presenza falsa: dopo due Activity si esce mentre Aria risponde | eseguito, 6 volte (app vera) | regge: la notifica arriva sempre |
| 17 | `PageId.isSame` e `ChatPageKeys` con eventi a caso sul runtime vero | eseguito: 4.731 stati, 15.576 coppie, 18 chat nate a schermo | regge: nessuno scambio, la lista resta |
| 18 | `OnScreen`: Activity trattenuta se i dati smettono di essere pronti | solo letto | regge: da «pronti» non si torna indietro |
| 19 | `OnScreen`: `onStop` e `onDestroy` ripetuti, conto dei 20 secondi | solo letto | regge: ripetere non cambia il conto |
| 20 | Uscita anticipata in `onCleared`, chat temporanea e memoria | solo letto | regge: la nuova apre «Nuova chat», che cancella e chiude |
| 21 | `onCleared` con la nuova Activity già ferma | solo letto | possibile in teoria, finestra molto piccola |
| 22 | Ordine degli effetti con una nuova Activity | solo letto | regge: la richiesta viene prima del recupero |
| 23 | Avvisi brevi solo in `RESUMED` | solo letto | regge: l'engine li mostra già solo con la finestra attiva |
| 24 | `paused` che resta vero dopo un cambio di pagina | solo letto | regge |
| 25 | Schermo diviso e tendina abbassata | solo letto | regge: con Android 10 o più le app affiancate restano attive |

## Dopo aver letto il report

Ho scritto i rilievi prima di aprire `F6d-report.md` e le altre revisioni. Dove non sono d'accordo:

- **«Il testo tornato nel campo si perde cambiando chat, come ogni bozza» (R8 del giro 5).** Il rilievo 1 non è quel limite. Lì Alessio vede la domanda tornata e poi cambia chat. Qui la domanda era al sicuro nella sua chat e nessuno ha toccato niente: PampAI la toglie da lì e la butta prima di mostrarla. La regola del giro 5, «prima si svuota, poi si apre», è giusta, ma non copre il recupero che parte al ritorno davanti.
- **«Condivisione con PampAI davanti: a posto».** Vero. Con PampAI dietro e una domanda in attesa, no.
- **«Cursore in fondo per ogni testo messo da fuori».** Giusto con il campo vuoto, che era il caso visto sul Tab, e per «Modifica e rinvia». Sbagliato se Alessio sta scrivendo (rilievo 2).
- **«Il pop-up resta com'era».** Non del tutto: ha cambiato anche lui tipo di campo, e prende il rilievo 3.
- **«Una domanda fallita mentre PampAI si chiudeva ha lasciato il pallino».** Dipende da quando fallisce: fra la pausa e l'arresto, con una sola Activity, non lo lascia (rilievo 4).

D'accordo sul resto: la causa delle due Activity, la compilazione R8 che non c’entra, la causa della pagina vuota e il limite del rilievo 5, già dichiarato.

## Le prove da aggiungere

- **Rilievo 1.** Chat salvata aperta, domanda mandata, `onActivityPaused`, `onChatHidden`, controllo fallito. Poi `onChatVisible`, `onActivityResumed` e, senza altri fotogrammi, `vm.open(altra)`. Riaperta la prima chat, il campo deve avere la domanda. Lo stesso con `newConversation()` e con un testo condiviso, che deve restare anche lui.
- **Rilievo 2.** Domanda mandata, `Domani vo` nel campo, controllo fallito, poi `glio uscire`. Atteso: `Domani voglio uscire⏎⏎Prima richiesta`.
- **Rilievo 3.** `commitText("a", 1)` e `deleteSurroundingText(1, 0)` senza fotogrammi in mezzo: il testo deve restare quello di prima.

## Cosa non ho verificato

- Il Tab S9 e il telefono di Alessio, che non ho toccato.
- Tastiere vere (Gboard, Samsung, Fluid): i comandi li ho mandati io, o come tastiera fisica.
- TalkBack, testo al 200 %, rotazione, dettatura e incolla: solo letti, e non ho trovato differenze oltre al cursore in fondo.
- Il dialogo dei permessi e il pop-up di Aria sopra l'app, dal vivo.
- I 76 ms di pagina vuota, rimisurati a schermo: ho provato solo la logica della lista.
- La causa del testo condiviso perso (1): l'effetto è dimostrato, la spiegazione è letta nel codice.
- Un giro con il ritardo di 2 secondi, e il primo con «Nuova chat», sono falsati dal cassetto rimasto aperto. Non li ho contati; «Nuova chat» l'ho rifatto.
