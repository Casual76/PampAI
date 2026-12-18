# F12.pampai.6d · Verifica del permesso delle notifiche (critico Opus)

Codice guardato: `ca54c33c..49099dee`, ramo `f12/6d-piu-chat`. Data: 17/12/2026.
I rilievi qui sotto sono stati scritti **prima** di aprire `F6d-report.md`; il confronto col rapporto è in fondo.

## Verdetto

**NON SI UNISCE** così com'è. Non c'è nessun bloccante: mancano due correzioni piccole (R1 e R2). Le ho provate e reggono.

## Rilievi

### R1 · La riga conta come «vista» anche quando nessuno l'ha vista — **da correggere**

`ChatRoute.kt:257-261` (il conto di 600 ms) e `AlertsOffer.kt`, `seen()`.

Il conto parte quando la riga ha un posto nella chat, non quando è sullo schermo. Le volte disponibili sono due e restano scritte per sempre: se si consumano a vuoto, PampAI non chiede più. L'ho dimostrato in tre casi:

| Caso | Riga sullo schermo | Volte contate |
|---|---|---|
| Stai rileggendo più in alto, esci e torni | no, non è nemmeno disegnata | 1 |
| Chat nuova con la domanda in coda (altre tre al lavoro) | no, quella pagina non la mostra | 1 |
| Torni in PampAI per 80 ms ed esci di nuovo | per 80 ms | 1 |

Conseguenza, ricavata dai tre casi e non provata da cima a fondo: se succede in due chat diverse, la domanda non è mai comparsa e non comparirà più. Va contro la regola «ignorare la riga non è un no».

La prova `readTextDoesNotMove` oggi **pretende** questo comportamento: controlla che la riga fuori schermo sia già assegnata alla chat. Va cambiata insieme al codice.

**Correzione provata:** spostare il conto da `ChatRoute` dentro `AlertsOfferCard`, con `Modifier.onVisibilityChanged(minFractionVisible = 0.5f)` e il conto di 600 ms solo con la pagina in `RESUMED`. I tre casi passano.

### R2 · «Sì, avvisami» può non fare niente — **da correggere**

`AlertsOfferRow.kt`, `rememberAlertsRequest` (`SILENT_ANSWER_MS = 500`).

Se Android ha già negato per sempre ma impiega più di mezzo secondo a rispondere, il codice crede che il dialogo sia stato chiuso senza scegliere: non salva e non apre niente. La prova con 700 ms: tre «Sì» di fila, tre richieste ad Android, nessun effetto. Lo stesso codice serve la riga delle impostazioni, quindi anche «Consenti» resta muto.

Quanto è probabile: poco. Serve un «mai più» dato prima che PampAI lo sapesse, e un telefono lento. Da Android 16 il sistema può rispondere subito in questo caso (`Activity.requestPermissions`, scorciatoia dietro un interruttore). Quanto ci metta un telefono vero non l'ho misurato.

**Correzione provata:** ricordare che una richiesta è finita senza risposta; al tocco dopo, se il no si ripete, si aprono le impostazioni. È l'idea di `asked`, già usata in `RuntimePermissionRow` nello stesso file delle impostazioni. Si può anche alzare la soglia a un secondo: un rifiuto vero si riconosce dal cambio di stato, non dal tempo.

### R3 · Dialogo chiuso senza scegliere, dopo un rifiuto precedente: vale come «no per sempre» — **nota**

`AlertsOfferRow.kt`, ramo `refused || refusedBefore -> answer(false)`.

Se Android ricorda già un rifiuto e stavolta il dialogo si chiude con Indietro, PampAI salva `Denied`. Il commento sopra la funzione dice il contrario («un dialogo chiuso senza scegliere non è una risposta»). Dimostrato. Danno piccolo: resta la riga nelle impostazioni.

**Correzione provata:** `refused != refusedBefore -> answer(false)`. Un rifiuto vero cambia sempre quello stato; una chiusura no. È anche più semplice.

### R4 · Uscendo da PampAI si perde il segnale «si sono appena accese» — **nota**

`AlertsOffer.kt`, `left()` chiama `refresh()` e butta il risultato.

Se accendi le notifiche dalle impostazioni di PampAI e vai a Home da lì, la notifica di avanzamento della risposta in corso non ricompare. «Aria ha risposto» arriva lo stesso, perché il permesso si rilegge a ogni avviso. Dimostrato sulla classe.

**Correzione provata:** in `left()`, `if (AssistantNotifications.allowed(context)) return` e poi `allowed.value = false`, senza `refresh()`.

### R5 · Con il dialogo della riga aperto, uno strumento di Aria riceve un «no» mai dato — **nota**

`MainActivity.kt:100-106` (`showPermission`), codice di prima.

Android accetta una richiesta di permesso alla volta: alla seconda risponde subito vuoto (verificato nel sorgente di Android 36.1), e `permissionLauncher` lo traduce in un rifiuto. Succedeva già col microfono. Ora è un po' più facile, perché la riga compare proprio mentre Aria può essere al lavoro. Non sono riuscito a riprodurlo in Robolectric, che non simula quel caso. Non blocca questa tappa.

### R6 · Dal selettore dei file a Home non conta come uscita — **nota**

`MainActivity.kt`, `awaitingResult`. Con il selettore aperto PampAI è già ferma, quindi andare a Home non fa arrivare niente. Si perde un'occasione, non si sbaglia: va bene così.

### R7 · Le parole della riga nelle impostazioni — **nota**

`PermissionsSettings.kt`, `ALERTS_WHY`: «quando Aria ha risposto o aspetta una conferma».

- Lo stesso permesso serve anche ai **promemoria**, che senza non si vedono: la riga non lo dice, ed è il motivo più forte per accenderlo.
- Le conferme e i promemoria hanno canali propri. Spegnendo solo il canale «Aria» la riga dice «Spente», ma quelli arrivano.

### R8 · L'avviso promesso è silenzioso — **nota, scelta di Alessio**

Il canale «Aria» ha importanza bassa (`AssistantNotifications.kt:45`), com'era già. Chi risponde «Sì, avvisami» trova l'avviso nella tendina, senza suono né vibrazione. Una volta creato il canale, l'app non può alzarne l'importanza da sola.

### R9 · Protezioni senza una prova — **nota**

Le ho tolte e nessuna prova si è accorta di niente:

1. la riga delle impostazioni che guarda anche il canale spento (`delivered` sostituito da `allowed`): la prova esiste solo sulla funzione;
2. il controllo `dataStartup.usable` all'uscita;
3. `awaitingResult = false` prima di `super`: il caso «un selettore ne apre un altro»;
4. e 5. `askedAt` e `refusedBefore` conservati se lo schermo ruota col dialogo aperto;
6. il salvataggio che sopravvive alla chiusura della chat (`NonCancellable`);
7. il secondo rifiuto vero, dopo uno già dato (`refusedBefore`);
8. e 9. il permesso ricontrollato in `left()` e la riga azzerata in `refresh()`: ognuno copre l'altro, e il filtro di `row` copre entrambi.

Prima di unire basterebbero la 1 e la 7.

## Il codice è più complicato del necessario?

Un po', non molto. Delle 406 righe aggiunte, 237 sono codice, 60 commenti, 67 `import` e 42 vuote. Si può togliere, senza perdere una regola:

- **Provato:** il `LaunchedEffect` in `ChatRoute` (va nella scheda, vedi R1) e il doppio controllo su `refusedBefore` (vedi R3).
- **Provato togliendolo:** `if (on) current.value = null` in `refresh()`. Nessuna prova cambia, perché `row` filtra già.
- **Non provato:** il legame fra riga e chat (`Row.page`, `opened()`, la regola `bornAs`, la raccolta nell'`init` del ViewModel), circa 15 righe. Nessuna regola chiede che la riga appartenga a una chat. Farla finire alla prima uscita dopo che si è vista direbbe alla lettera «ricompare al massimo un'altra volta». In cambio, la riga seguirebbe l'utente da una chat all'altra fino a quell'uscita.
- **Non provato:** `alertsTurnedOn()` e il valore restituito da `refresh()`, circa 10 righe. Servono solo a far ricomparire subito la notifica di avanzamento.

Lascerei stare il resto: la riga nella pagina vuota, la distinzione fra `No` e `Denied` (serve alle impostazioni) e le due sostituzioni in `MainActivity`.

## Che cosa ho provato a rompere

**55 tentativi: 42 eseguiti, 13 solo ragionati sul codice.** Prima di cominciare le prove dell'autore erano tutte verdi (109 eseguite nelle cinque classi).

### Prove nuove, scritte per fallire: 12 eseguite

| Tentativo | Esito |
|---|---|
| Esci e torna mentre rileggi in alto | **rotto** (R1) |
| Chat nuova con la domanda in coda | **rotto** (R1) |
| Ritorno di 80 ms | **rotto** (R1) |
| No silenzioso di Android in 700 ms | **rotto** (R2) |
| Dialogo chiuso dopo un rifiuto precedente | **rotto** (R3) |
| Notifiche accese e poi Home, senza tornare in chat | **rotto** (R4) |
| Secondo tocco su «Sì» | regge: una richiesta sola, ma col dialogo finto |
| Domanda nuova dalla pagina vuota con la riga a schermo | regge: la riga segue il turno, contata una volta |
| Uscita e «No» nello stesso istante, 300 volte | regge |
| Selettore dei file che non si apre | regge: l'uscita dopo conta |
| Home dal selettore dei file | non conta, come previsto (R6) |
| Due richieste di permesso insieme | non riproducibile qui; confermato dal sorgente di Android (R5) |

### Protezioni tolte: 30 eseguite

21 scoperte dalle prove dell'autore, 9 no (elenco in R9). Una trentunesima non cambiava il comportamento e non la conto.

Scoperte: rotazione; permesso in attesa; foglio dei file; link aperto; risposta fermata o finita; numero massimo di volte; conto una volta sola; schermo bloccato; no silenzioso; rilettura al ritorno; «Notifiche delle risposte» spenta; riga già vista sovrascritta; fine della riga in un'altra chat; chat nuova salvata in Room; riga ferma sul suo turno; messaggi ancora da leggere; attesa di 600 ms; avanzamento rimandato; rifiuto salvato dalle impostazioni; rifiuto che porta alle impostazioni di Android; stato riletto dopo il sì.

### Solo ragionati sul codice: 13

| Caso | Esito |
|---|---|
| Android 12 e precedenti | regge: niente dialogo, si va alle impostazioni solo se l'app è silenziata |
| Permesso dato o tolto da Android con l'app viva | regge: riletto al ritorno e a ogni avviso |
| Canale «Aria» spento | la riga in chat non compare (il permesso c'è); le impostazioni lo dicono |
| Due o tre chat insieme, risposta in una non aperta | regge |
| Risposta fallita o fermata prima del ritorno | la riga compare lo stesso, come chiesto |
| Uscita dalle impostazioni o da «Conversazioni» | regge: la riga aspetta la chat |
| Chat temporanea | regge: l'avviso arriva anche lì |
| Processo ucciso | la riga si perde, il conto e il «No» restano |
| Notifica di avanzamento rimasta senza servizio | regge: accensione e chiusura passano dallo stesso filo |
| Finestre affiancate | regge: PampAI resta visibile e non conta come uscita |
| Due accensioni contate per la stessa risposta al dialogo | regge: solo la prima vale |
| Testo delle chat nei registri | non ce n'è |
| Manifest, schema Room, `engine`, prompt, `strictToolExecution` | invariati nella differenza |

## Confronto con `F6d-report.md`

- **Non d'accordo:** «Si conta dopo 600 ms a schermo». Si conta 600 ms dopo che la riga ha un posto, anche fuori schermo (R1). Nei limiti c'è «trova la riga solo scendendo», ma non che intanto una delle due volte è già spesa.
- **Non d'accordo:** «Chiudere il dialogo senza scegliere non è un no: la riga resta». Non è vero dopo un rifiuto precedente (R3).
- **Incompleto:** il limite sul mezzo secondo guarda solo l'errore meno dannoso, il no troppo veloce. Manca quello opposto, il no lento che lascia «Sì» senza effetto (R2).
- **Da far sapere ad Alessio:** chi è fermo in fondo a una chat lunga vede il testo salire al ritorno. Il rapporto lo dice. È il normale seguito del fondo e non lo conto come rilievo, ma alla lettera la regola era «non sposta il testo che si sta leggendo».
- **D'accordo** sul resto: spegnere lo schermo vale come uscita, e va bene perché è lì che un avviso serve. Le 48 prove nuove ci sono.

## Cosa non ho verificato

- Niente dispositivi né emulatori: il dialogo vero di Android, i suoi tempi e la pagina delle notifiche non li ho visti.
- TalkBack parlato, testo al 200 % e tablet: ho solo rieseguito le prove dell'autore, senza guardare le immagini.
- Non ho rieseguito le 2.721 prove, `lintDebug` e `assembleDebug`: solo le cinque classi toccate.
- Le due semplificazioni segnate «non provato».

## Cosa guardare sul tablet

Oltre ai sette punti del rapporto:

1. Risali in una chat lunga, esci mentre Aria risponde e torna: la riga si trova scendendo. Poi cambia chat e rifallo.
2. Nega due volte di fila il dialogo da uno stato pulito, poi tocca la riga nelle impostazioni: deve sempre aprirsi qualcosa.
3. Apri il dialogo da «Sì» e ruota il tablet prima di rispondere.
4. Tocca «Sì» mentre Aria sta per chiedere il calendario o i contatti (R5).
5. Dopo il sì, guarda se l'avviso silenzioso basta o passa inosservato (R8).

## Prova delle correzioni

Con le correzioni di R1, R2, R3 e R4 insieme: 121 prove eseguite, 120 verdi. L'unica rossa è `readTextDoesNotMove`, che pretende la riga contata fuori schermo e va aggiornata. Ho poi tolto tutto: nel worktree resta solo questo verbale.
