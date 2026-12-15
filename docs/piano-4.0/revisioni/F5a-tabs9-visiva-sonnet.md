# Analisi visiva · F12.pampai.5a · migrazione Room v15 → v16

Revisore: Claude Sonnet 5.5 (solo analisi visiva, nessun codice o dispositivo toccato)
Data: 2026-12-15 · Dispositivo: Galaxy Tab S9, 1600×2560, build di prova `dev.pampa.pampai.debug` con servizio IA «a copione»
Catture: `D:\pampai-build\f12-5a\qa-screens\` (6 PNG, tutte analizzate; nessuna contiene foto personali o altre app, quindi nessuna è «esclusa»)

Oltre a guardarle, ho fatto due misure sui pixel:

- **Confronto pixel-per-pixel** (barra di stato esclusa).
  - 01 contro 03: differiscono solo di 196 pixel, cioè il cursore lampeggiante nel campo (x 315–319, y 2284–2333).
  - 03 contro 06: **identiche, 0 pixel di differenza**.
- **Contrasto** calcolato sui colori reali, in WCAG (vedi sotto).

---

## 01 · `01-v15-chat.png` · chat prima dell'aggiornamento

**Cosa vedo.**

- Barra superiore con freccia indietro a sinistra (cerchio di vetro) e selettore modello «Qwen 3.8 27B ⌄» a destra.
- Bolla utente a destra: «Prova migrazione sedici».
- Sotto, la risposta finta a tutta riga: «Risposta di prova dal copione: il servizio finto funziona, niente rete e niente chiavi.» La riga va a capo con «chiavi.» da sola. Normale.
- In basso il campo «Chiedi ad Aria» con «+» a sinistra, microfono a destra e il cerchio vuoto del contatore dentro il campo. Il cursore viola lampeggia.

**Corrisponde?** Sì: chat «Prova migrazione sedici» con risposta finta.

**Difetti.**

- Nessuno nuovo.
- Il cerchio vuoto e la sfocatura in cima sono quelli già noti, invariati per dimensione e posizione.
- Il cursore viola è a contatto con la «C» di «Chiedi». È normale per un campo vuoto, ma il campo è a fuoco senza tastiera aperta (la tastiera era stata chiusa). Lo stato è un po' strano ma innocuo.
- Il titolo della chat («Testo») non compare da nessuna parte: l'intestazione mostra solo freccia e modello. Non posso verificarlo da questa cattura.
- La barra di stato mostra un'icona «T3»: viene dal tablet (altra app), non da PampAI.

## 02 · `02-v16-avvio.png` · app aperta dopo l'aggiornamento

**Cosa vedo.**

- Schermata di benvenuto di Aria: la sfera viola con la sfera satellite, il titolo «Aria» in grassetto e «Che si fa stasera?» in grigio.
- Quattro chip: «Svegliami alle 7», «Consigliami un film», «Che tempo fa domani?» (prima riga, centrata) e «Riprendi l'ultima chat» (seconda riga, da sola e centrata).
- In basso il campo vuoto, senza cerchio del contatore.
- **Nessun errore, nessun dialogo di migrazione, nessuna schermata di crash.**

**Corrisponde?** Sì: l'app è aperta dopo l'aggiornamento senza errori.

**Difetti.**

- Nessun difetto nuovo.
- Il contatore del contesto sparisce quando la chat è vuota e riappare con i messaggi (01, 03, 04, 06). È coerente: nel campo vuoto non c'è nulla da contare.
- Margini simmetrici: la prima riga di chip va da x≈262 a x≈1340 (margine ≈263 a sinistra e ≈263 a destra).
- Bassa: «Riprendi l'ultima chat» resta orfano sulla seconda riga. Su un tablet in verticale funziona, ma i 4 chip non sono bilanciati.
- Bassa, copy: l'apostrofo di «l'ultima» sembra dritto (`'`) e non tipografico (`’`). Da controllare a schermo intero.
- Il saluto «Che si fa stasera?» è coerente con l'ora (22:02).
- Su questa schermata, nell'angolo in alto a sinistra, c'è la freccia indietro e non un'icona del cassetto delle chat. Non posso vedere come si arriva alla cronologia, se non dal chip «Riprendi l'ultima chat».

## 03 · `03-v16-chat-vecchia.png` · la stessa chat riaperta

**Cosa vedo.** Identica alla 01: bolla «Prova migrazione sedici», risposta finta, campo con cerchio del contatore. Il confronto a pixel dice che è uguale alla 01 tranne il cursore.

**Corrisponde?** Sì, i messaggi sono tutti presenti e uguali dopo la migrazione.

**Difetti.**

- Nessuno.
- Il cassetto con la lista delle chat **non è nella cattura**: non posso confermare visivamente che la chat sia stata riaperta «dal cassetto». Posso solo dire che il risultato è giusto.

## 04 · `04-v16-chat-nuova.png` · chat nuova dopo la migrazione

**Cosa vedo.**

- Bolla utente «Seconda prova dopo la migrazione», più larga della prima. Il bordo destro resta allineato a x≈1358, come in 01.
- La stessa risposta finta (è un copione, normale).
- Tastiera aperta (layout IT · EN, con il tasto «invio» a forma di aeroplano di carta). Sulla barra della tastiera c'è una piccola sfera viola, simile a quella di Aria: appartiene alla tastiera, non all'app.

**Corrisponde?** Sì: chat nuova con risposta.

**Difetti.**

- Nessun difetto nuovo.
- A tastiera aperta il campo si allarga fino a x≈1357 e il microfono entra *dentro* il campo (a tastiera chiusa è un cerchio separato). Il cerchio del contatore si sposta un po' a destra. È un cambio di layout, probabilmente voluto, ma il comportamento dipende dalla tastiera e non dal fuoco del campo (vedi 01: campo a fuoco, microfono fuori).
- Bassa: il campo sta a circa 20 px dalla tastiera (≈19 px nella cattura ridotta), poco più stretto del respiro che ha altrove.
- Nessun testo tagliato o sovrapposto.

## 05 · `05-v16-impostazioni.png` · Impostazioni

**Cosa vedo.**

- Titolo grande «Impostazioni», campo «Cerca nelle impostazioni», sfondo lilla che sfuma verso il bianco.
- Sezione **ARIA**: Modelli («Qwen 3.8 27B · Groq»), Chiavi e privacy («Groq»), Voce e assistente («Dettatura, lettura e vibrazione»), Stato di Aria («**Attiva**»), Consumi («Richieste, token e costi»).
- Sezione **ARIA E TU**: La personalità di Aria, Cosa ho cambiato, Ricordi, Promemoria.
- Sezione **APP E DISPOSITIVO**: App e azioni, Fonti e apprendimento, App che usano PampAI.
- Ogni riga ha un'icona a colori nel suo quadrato arrotondato e un chevron a destra.

**Corrisponde?** Sì: Modelli, Chiavi e privacy, Stato di Aria «Attiva» ci sono. Il database nuovo non ha rotto la lettura delle impostazioni.

**Difetti.**

- Nessun difetto nuovo. Niente inglese fuori posto (restano solo nomi propri come «Qwen», «Groq», «token»), niente messaggi d'errore.
- «Aria» e «PampAI» sono usati bene: Aria è il chatbot («Stato di Aria», «La personalità di Aria», «ciò che Aria ricorda»), PampAI è la piattaforma («App che usano PampAI»).
- Allineamenti puliti: la ricerca e le schede vanno da x≈41 a x≈1470 (margine ≈41 a destra e a sinistra). Le icone sono tutte alla stessa x, i testi tutti a x≈174.
- Bassa, contrasto: le etichette di sezione «ARIA», «ARIA E TU» e «APP E DISPOSITIVO» (grigio `#68686E` su lilla `#ECE1F6`) fanno **4,39:1**, appena sotto il 4,5:1 richiesto da WCAG AA per testo piccolo. Su «ARIA E TU» sale a 4,56:1, quindi dipende dal punto del gradiente. I sottotitoli delle righe fanno ≈4,9:1 (passano).
- Bassa: l'ultima riga visibile («App che usano PampAI» / «Consensi e cronologia per ogni app») è attraversata dalla barra dei gesti del sistema. La pagina è scorrevole e la barra è un overlay del sistema: non è un difetto dell'app, ma nella cattura sembra testo tagliato.
- Bassa, tablet: le righe sono larghe ≈1430 px, quindi il chevron è lontanissimo dal titolo (≈1250 px di vuoto). Per un tablet in verticale è accettabile, ma non c'è una larghezza massima come nella chat.
- Bassa, copy: «Cosa ho cambiato» parla in prima persona di Aria, mentre il sottotitolo dice «cambiate da Aria». È una piccola incoerenza di voce.

## 06 · `06-prova-r8.png` · variante R8

**Cosa vedo.** Chat «Prova migrazione sedici» con la risposta finta. A pixel è **identica alla 03** (0 pixel di differenza fuori dalla barra di stato) e alla 01 (stessa differenza del solo cursore). Stesse icone, stesso selettore modello «Qwen 3.8 27B», stesso campo e contatore.

**Corrisponde?** In parte. La chat c'è e il rendering è uguale al debug, quindi **nessuna incoerenza debug/R8** (niente icone o risorse perse dallo shrinking). La cattura però mostra una sola chat: non vedo «le chat» al plurale, e nulla nell'immagine dice che sia il pacchetto R8. Lo deduco dal nome del file.

**Difetti.** Nessuno.

---

## Difetti visivi in tutta l'app

### Alta

Nessuno.

### Media

Nessuno.

### Bassa

1. Contrasto delle etichette di sezione in Impostazioni: 4,39:1, appena sotto AA (4,5:1). Va misurato sul punto peggiore del gradiente.
2. Il campo del messaggio cambia forma con la tastiera (microfono dentro il campo, cerchio del contatore spostato), e il cambio segue la tastiera e non il fuoco. Da confermare come voluto. A tastiera aperta il campo è a ≈20 px dai tasti.
3. «Riprendi l'ultima chat» da solo sulla seconda riga dei chip.
4. Apostrofo dritto in «l'ultima» al posto di `’` (da verificare a schermo intero).
5. Impostazioni a tutta larghezza sul tablet, senza limite di larghezza.
6. «Cosa ho cambiato» (prima persona) e «cambiate da Aria» (terza persona) nello stesso sottotitolo.
7. Già noti, non peggiorati: il cerchio vuoto del contatore nel campo (01, 03, 04, 06) e la sfocatura in cima alla chat.

### Cose che le catture non mostrano (non sono difetti visivi)

- Il titolo delle chat («Testo») non compare in nessuna schermata.
- Il cassetto con la lista delle chat non compare in 03 né in 06.
- Dalla schermata di benvenuto non si vede come aprire la cronologia, a parte il chip «Riprendi l'ultima chat».

---

## Riepilogo

1. Le 6 catture sono tutte pertinenti: nessuna con foto personali o app diverse da PampAI.
2. 01 e 03 sono uguali a meno del cursore (196 pixel): la chat migrata ha gli stessi messaggi di prima.
3. 02 si apre senza errori né dialoghi di migrazione, con la schermata di benvenuto di Aria.
4. 04 mostra la chat nuova «Seconda prova dopo la migrazione» con risposta e tastiera aperta, senza tagli o sovrapposizioni.
5. 05 mostra le Impostazioni complete (Modelli, Chiavi e privacy, Stato di Aria «Attiva»…) con margini e allineamenti puliti e testi tutti in italiano.
6. 06 (R8) è identica a pixel alla 03: nessuna differenza fra debug e R8.
7. Nessun difetto di gravità alta o media; solo ritocchi bassi (contrasto 4,39:1 sulle etichette di sezione, chip orfano, apostrofo dritto, voce di un sottotitolo).
8. Il contatore vuoto e la sfocatura in alto sono quelli già noti e non peggiorati; le catture non mostrano il cassetto né il titolo delle chat, quindi quei due punti restano non verificati.

**Giudizio: nessun difetto nuovo.**
