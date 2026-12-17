# F12.pampai.6d: ottava verifica (critico indipendente, Claude Opus 5.5)

Data: 17/12/2026. Differenza guardata: `0b926d06..4dfd87c3`, senza `docs`. Engine in sola lettura, `2f13ea06`.

## Verdetto: NON SI UNISCE

L'idea della bolla funziona: in 860 sequenze casuali (60.200 mosse) la domanda è rimasta sempre in un posto solo, anche con
due Activity.
Le quattro porte di rientro (icona, «Condividi», «Nuova chat», un'altra chat) sono chiuse. «Davanti» da `onResume` a
`onPause` si comporta bene.

Restano però tre buchi che rompono le regole 1, 3 e 6 con tocchi normali e un guasto solo. Due stanno **dopo la X**: è il
pezzo nuovo che rimette la bolla quando il campo si svuota. Il terzo riguarda la domanda detta a voce.

Sono correzioni di poche righe e il disegno non cambia. Dopo, per me basta rifare le prove qui sotto, senza un altro giro
completo.

## Rilievi

### 1. Dopo la X la domanda si perde con un suggerimento o con «Modifica» · da correggere

- **Dove:** `ChatViewModel.kt:1229` (`takenBack.clear()`), `ChatComposer.kt:172` (`startEditing`), `ChatRoute.kt:722`.
- **Primo modo.** In una chat nuova una domanda non parte. Tocco la X: il testo torna nel campo e la pagina ridiventa quella
  iniziale, con i suggerimenti. Tocco «Consigliami un film»: parte il suggerimento, e la mia domanda resta nel campo. Tocco
  «Nuova chat»: la domanda non c'è più, né nel campo, né come bolla, né nel cassetto.
- **Perché.** Ogni invio svuota l'elenco delle domande riprese, anche quando parte un testo diverso da quello del campo.
- **In più** (solo letto): `send` manda quello che c'è nel vassoio. Se la domanda ripresa aveva una foto, parte col suggerimento.
- **Secondo modo.** In una chat salvata tocco la X e poi «Modifica» sull'ultimo messaggio: il campo viene riscritto e la
  domanda ripresa sparisce subito.
- **Prova:** `crossThenSuggestionThenLeave` e `crossThenEditLastMessage` falliscono. Il primo modo l'ho rifatto
  sull'emulatore (`quarta-sparita.png`).
- **Quanto capita:** poco. Serve una domanda non partita o fermata, poi la X, poi uno di quei due tocchi.
- **Correzione possibile:** all'invio togliere dall'elenco solo le domande contenute nel testo mandato; prima di riscrivere il
  campo con «Modifica», rimettere le bolle come fa `leaveField`.

### 2. Dopo la X, una chat eliminata ricompare come «Non inviata» · da correggere

- **Dove:** `ChatViewModel.kt:1305` (`leaveField`) e `AssistantRuntime.kt:607` (`putBack`), che non guardano se la chat c'è
  ancora. `HistoryViewModel.kt:148` e `:157` non dicono alla chat di dimenticare le domande riprese.
- **Scenario.** In una chat salvata tocco la X, poi elimino quella chat, o scelgo «Elimina tutto». Poi «Nuova chat»: la
  domanda torna nel cassetto come «Non inviata», legata a una chat che non esiste più.
- **Perché conta.** La finestra dice «Non si può annullare», e un testo della chat eliminata ricompare. La riga si apre e
  «Riprova» funziona (nasce una chat nuova), quindi non è una riga morta. Però non si può eliminare direttamente.
- **Prova:** `crossThenDeleteChat`, `crossThenDeleteAll` e il fuzz con le cancellazioni (seme 28) falliscono. Rifatto a schermo
  sul telefono con la debug e sul tablet con la R8 (`riga-fantasma-telefono.png`, `riga-fantasma-tablet-R8.png`).
- **Quanto capita:** poco, ma bastano tocchi normali.
- **Correzione possibile:** quando una chat si dimentica, toglierla anche dalle domande riprese; oppure in `putBack` non
  rimettere niente in una chat cancellata.

### 3. Una domanda a voce che Android non lascia partire non resta da nessuna parte · da correggere

- **Dove:** `AssistantRuntime.kt:470`. Il commento dice che la domanda la possiede «il campo, o la bolla», ma una domanda a
  voce (`:834`) non ha né l'uno né l'altra.
- **Scenario.** Parlo e mando PampAI dietro. La rete è lenta, la trascrizione finisce tardi e Android rifiuta il servizio. Il
  caso è previsto dal commento di `showNotStarted`.
- **Cosa resta.** Solo una notifica che si cancella al tocco e apre la pagina iniziale, e niente se le notifiche sono spente.
- **Rispetto a prima** (letto): in una chat salvata l'errore almeno si vedeva nella pagina. Adesso non si vede niente.
- **Prova:** `spokenRefusedNew` e `spokenRefusedSaved` falliscono (bolle vuote, stato `Idle`). Non l'ho rifatto su un
  dispositivo: lì il rifiuto l'ho simulato.
- **Quanto capita:** raro. Subito dopo l'uscita Android di solito lascia partire il servizio.
- **Correzione possibile:** in quel ramo, se la domanda è a voce e viene dall'app, tenerla come bolla (`turns.keep`).

### 4. Note

- **4a. Doppia se Android distrugge l'Activity.** Con «Non conservare attività» acceso: X, Home, ritorno, e la domanda è sia
  nel campo sia come bolla. `onCleared` (`:1885`) la rimette nella chat, ma Android aveva salvato anche il campo. Rifatto
  sull'emulatore (`doppia-senza-attivita.png`). Senza quell'opzione è quasi impossibile. Basterebbe farlo solo quando
  l'Activity finisce davvero.
- **4b. Nella chat sbagliata.** Tre chat occupate, due domande in una chat nuova, X sulla seconda prima che la prima parta;
  poi la prima parte, la fermo e apro un'altra chat. La seconda torna in una riga sua, invece che nella chat della prima.
  `TurnQueue.resolve` salta i turni fermati. Non si perde. Prova: `crossBeforeIdStopped`.
- **4c. X mentre si corregge un messaggio.** La domanda normale si accoda al testo della modifica, e parte tutto come modifica
  (`crossWhileEditing`). Si vede nel campo. Era così anche prima per le domande in coda.
- **4d. Il cursore resta all'inizio.** Dopo la X, con il campo vuoto, quello che si scrive finisce davanti alla domanda
  («bySeconda»). È l'effetto del campo tornato quello di prima. Così cambiata, la domanda non è più protetta.
- **4e. Una bolla in una chat salvata non si vede dal cassetto.** Tolto il pallino, per ritrovarla bisogna aprire la chat.
- **4f. Una riga «Non inviata» non si può eliminare.** Si può solo aprirla, toccare la X e svuotare il campo a mano: se si
  lascia il testo lì e si esce, torna. Dopo «Ferma tutto» con più chat in attesa va fatto una per una. È una scelta di
  prodotto: la segnalo per Alessio.
- **4g. Una pagina nuova coperta da un dialogo** (solo letto). Se la vecchia Activity finisce mentre la nuova è in pausa,
  `onCleared` crede che PampAI sia chiusa e può cancellare la chat temporanea aperta. Servono due Activity e un dialogo nello
  stesso momento.

## L'aspetto

- Bolla, motivo, «Riprova» e X si leggono in tutte le 16 catture, in chiaro e in scuro. Al 200 % la bolla non è tagliata; la X e
  la freccia restano piccole, ma si vedono.
- **La barra di stato** si legge in sette catture chiare su otto. In `R8-tablet-1.0-chiaro.png` ora, icone e maniglia in basso
  sono bianche su bianco.
- **Non è di questa differenza**: quei colori li decide l'engine (`FluidTheme.kt`), che qui non cambia. **E non è un difetto che
  resta**: con lo stesso APK R8 sull'emulatore tablet ho cambiato tema tre volte. Con la debug, sull'emulatore telefono
  portato a 1600×2560, ho cambiato misura dieci volte e tema cinque. A cambio finito si leggeva sempre. Con ogni probabilità
  la cattura è stata presa durante il passaggio.
- Non ho confrontato con `main` a schermo.

## Dopo aver letto il rapporto

Ho scritto i rilievi prima di aprire `F6d-report.md` e le altre revisioni. Dove non sono d'accordo:

- **«Il campo si svuota solo in `clearComposer()` e in `onCleared()`».** No: anche «Modifica» lo riscrive. E ogni invio svuota
  l'elenco delle domande riprese, anche se quella domanda è ancora nel campo (rilievo 1).
- **La bolla «si toglie con «Riprova», con la X o cancellando la chat».** Se prima si è toccata la X, cancellare la chat non
  basta: la domanda torna (rilievo 2).
- **«Se Android rifiuta il servizio, resta».** Vale per «Riprova» e per quello che si scrive, non per la voce (rilievo 3).
- **`closingPagePutsQuestionBack`** prova solo l'Activity che finisce, non quella distrutta con il campo salvato (nota 4a).
- **Le catture.** Il rapporto dice «niente tagliato», ed è vero, ma non dice della barra di stato bianca.

D'accordo sul resto: il cursore all'inizio come deciso, le bolle in memoria, la chat temporanea che non lascia niente.
Le correzioni chieste dalla verifica 7 ci sono e reggono.

## Cosa ho provato a rompere

| # | Tentativo | Come | Esito |
| --- | --- | --- | --- |
| 1 | Mosse a caso (invio, coda, «Ferma», X, «Riprova» doppia, altra chat, «Condividi», modifica, guasti in ogni tappa) | eseguito: 560 sequenze, 39.200 mosse | regge |
| 2 | Lo stesso con due Activity e la vecchia che finisce dopo | eseguito: 300 sequenze, 21.000 mosse | regge |
| 3 | Lo stesso con chat eliminate | eseguito: 160 sequenze, 11.157 mosse | **rotto** (2) |
| 4 | X, poi «Elimina» la chat | eseguito (prova, telefono) | **rotto** (2) |
| 5 | X, poi «Elimina tutto» | eseguito (prova, tablet R8) | **rotto** (2) |
| 6 | X, poi un suggerimento, poi «Nuova chat» | eseguito (prova, telefono) | **rotto** (1) |
| 7 | X, poi «Modifica», poi un'altra chat | eseguito (prova) | **rotto** (1) |
| 8 | Domanda a voce con il servizio rifiutato, chat nuova e salvata | eseguito (2 prove) | **rotto** (3) |
| 9 | Activity distrutta da Android dopo la X | eseguito (telefono) | domanda doppia (4a) |
| 10 | X prima che la chat nuova abbia il suo id, poi «Ferma» | eseguito (prova) | riga sbagliata (4b) |
| 11 | X mentre si corregge un messaggio | eseguito (prova) | le due cose si uniscono (4c) |
| 12 | «Riprova» toccato tre volte di fila | eseguito (telefono, contando nel database) | regge: una domanda sola |
| 13 | «Riprova» sulla riga di una chat eliminata | eseguito (telefono) | funziona: chat nuova |
| 14 | X con una bozza già scritta, poi due rotazioni | eseguito (telefono) | regge |
| 15 | X, poi «Condividi» | eseguito (telefono) | regge: testo condiviso nel campo, bolla nella sua chat |
| 16 | X, poi `--activity-clear-task` | eseguito (telefono) | regge |
| 17 | X, poi «Nuova chat» | eseguito (tablet R8) | regge: bolla nella sua chat |
| 18 | «Ferma» con due domande in coda nella stessa chat | eseguito (telefono) | regge: due bolle «Fermata» |
| 19 | Tre chat occupate, quarta in coda, poi parte | eseguito (telefono) | regge |
| 20 | «Ferma tutto» dalla tendina con due chat in attesa | eseguito (telefono) | regge: due righe «Non inviata» |
| 21 | Risposta che finisce col dialogo del microfono aperto | eseguito (telefono) | regge: avviso e pallino, via aprendo la chat |
| 22 | Risposta che finisce scegliendo una foto | eseguito (telefono) | regge: avviso, via al ritorno |
| 23 | Risposta che finisce con la tendina abbassata | eseguito (telefono) | regge: nessun avviso |
| 24 | Risposta che finisce a schermo bloccato | eseguito (telefono) | regge: avviso, via allo sblocco |
| 25 | Schermo diviso, con il tocco sull'altra app | eseguito (telefono) | regge: nessun avviso |
| 26 | Modifica non partita in una chat temporanea, poi lasciata | eseguito (prova) | regge: non resta niente |
| 27 | Barra di stato con cambi di tema, misura e testo | eseguito (telefono, tablet R8) | regge |
| 28 | Le 70 prove di `EmptyPageTest` consegnate | eseguito | 70 su 70 |
| 29 | X o «Riprova» mentre la domanda comincia a salvarsi | solo letto | regge: tutto sotto lo stesso lucchetto |
| 30 | Blocchi fra `retry`, `unqueue` e la chiusura del lavoro | solo letto | nessuno trovato |
| 31 | Testo scritto subito dopo «Invia» (`sent`, `removePrefix`) | solo letto | regge |
| 32 | Due testi condivisi uno dietro l'altro | solo letto | regge, se fra i due passa un fotogramma |
| 33 | Conti e ricerca con righe di chat senza messaggi | solo letto | regge: restano fuori dalla cronologia |
| 34 | Riga «Vuoi che ti avvisi» con la nuova «davanti» | solo letto | regge |
| 35 | Vecchia Activity che finisce con la nuova coperta da un dialogo | solo letto | possibile, molto raro (4g) |

In tutto **35 tentativi: 28 eseguiti, 7 solo letti**.

La prima prova con due Activity dava un falso allarme per un errore del mio controllo: l'ho corretto e rifatta. Una prova più
lunga è finita senza memoria, sempre per colpa mia, e non l'ho contata.

## Cosa non ho verificato

- Il Tab S9 e il telefono di Alessio, che non ho toccato.
- La suite intera: ho eseguito solo `EmptyPageTest` e le mie prove.
- Le foto a schermo: il servizio finto non ha un modello che le legge. Il vassoio con la X l'ho solo letto.
- Il pop-up di Aria sopra PampAI, la voce vera e il suono dopo 20 secondi.
- La riga «Vuoi che ti avvisi» a schermo.
- TalkBack ascoltato, tastiere vere diverse da quella dell'emulatore.

## File di lavoro e pulizia

- Le mie prove (`CriticoTest.kt`) e sei catture sono in `D:\pampai-build\f12-6d-critico\verifica8\`. Per rifarle basta copiare
  il file in `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/`. Sette prove sono rosse oggi e devono
  diventare verdi: le due `crossThenDelete…`, `crossThenSuggestionThenLeave`, `crossThenEditLastMessage`, le due
  `spokenRefused…` e `fuzzDelete`. `crossBeforeIdStopped` è rossa per la nota 4b.
- Nel worktree resta solo questo verbale. APK disinstallati dai due emulatori, lucchetto rilasciato.
- Verso la fine l'emulatore del tablet, acceso da me, è caduto e quello del telefono si è bloccato per un paio di minuti.
  Il secondo si è ripreso da solo e non l'ho spento. Su tutti e due ho lasciato la rotazione automatica accesa.
