# Aggiornamento di `piano.md`: la chat moderna e il lato PampAI della R38

Applicato a `piano.md` il 9/12/2026 (commit 91a9913).

Testo pronto da incollare in `docs/piano-4.0/piano.md`, scritto il 9/12/2026 sera. **Non tocca `piano.md`**: lo applica
l'orchestratore. Ogni blocco dice dove va e se **sostituisce** o **si aggiunge**.

Fonti: `esplorazione/03-piano-chat-moderna.md` (versione finale) e `esplorazione/decisioni-chat-9-12.md` (DC-1…DC-21,
**vincolanti**: dove il 03 dice altro, vale la decisione; succede in tre punti, scritti sotto: DC-18, DC-20, DC-21);
`richieste/proposta-r37-ia.md` § 1, § 2 (P-32 § 6, P-35 § 7 e § 11, P-36 § 14, P-40 § 6), § 3.3; `STATO.md` (la proposta
P-31…P-41 l'engine la mette nella **R38 «IA»**: qui si scrive R38).

---

## 1. § 0 «Come leggere» — sostituisce il secondo e il quarto punto

- **Le sigle** delle sottofasi restano `F12.pampai.N` (qui abbreviate **.N**), anche dove una sottofase è tolta (.13), così
  i rimandi degli altri piani tengono. La .2 si divide in **.2a–.2b**, la .4 in **.4a1, .4a2, .4b, .4c, .4d**, la .6 in
  **.6a, .6b1, .6b2, .6b3, .6c**, la .7 in **.7a–.7b**. Dal 9/12 ci sono le sottofasi della chat moderna (**.20a, .20b,
  .20c, .21a, .21b, .25, .26**; le .22, .23 e .24 della sua versione 2 sono cadute) e quelle del lato PampAI della R38
  (**.27a, .27b, .27c**).
- **Le richieste all'engine** sono numerate **P-01…** (§ 7). P-31…P-41 sono della proposta R38 «IA», **P-42…P-54** e
  **P-60…P-65** della chat moderna, P-55…P-57 della .6a. Le manda l'orchestratore al thread dell'engine.
- **Le decisioni di Alessio sulla chat** (9/12) si citano come **DC-1…DC-21** (§ 3.3).

## 2. § 1 «In breve» — sostituisce il punto 10 e aggiunge l'11

10. **Quanto è grande:** **40–44 pacchetti** nel piano del 6/12; con la chat moderna **circa 32 in più** e col lato PampAI
    della R38 **circa 4½**: **circa 77–81**, di cui una ventina aspettano l'engine (P-42, P-54, P-64, P-65, P-61 e la R38).
11. **La chat moderna (9/12).** Il piano «chat moderna» porta la chat al livello di ChatGPT, Claude e Gemini sul telefono
    e la fa vincere su quattro cose: conosce il telefono e le app Pampa, Aria ha una personalità vera che cresce con te,
    ti fa vedere le cose (grafici, pagine, immagini), è gratis, onesta e ti segue nell'account Pampa. Le decisioni di
    Alessio (DC-1…DC-21) sono al § 3.3; le sottofasi al § 5; l'ordine al § 6. **Le tre domande regine** (la prova d'uscita
    del piano intero, sul telefono accanto a ChatGPT): «fammi il grafico della media di matematica da settembre»,
    «riprendi quello che dicevamo ieri», «cosa sai di me?».

## 3. § 3 — si aggiunge il § 3.3

### 3.3 Le decisioni sulla chat moderna (9/12) [U]

Testo intero in `esplorazione/decisioni-chat-9-12.md`. In breve, e dove vanno:

| # | Decisione | Dove |
|---|---|---|
| DC-1 | La domanda sale in cima; la domanda in Markdown, compatta se è lunga; lo schermo segue la risposta ma si ferma a ogni risalita; un tick per carattere con un tetto al secondo, tick diversi per errore, fine e simili, con gli effetti dell'engine | .6b1 (aptica), .6b3, .6c; P-45, P-63 |
| DC-1b | Con «Riduci animazioni» acceso nel telefono il tick per carattere si spegne (restano fine risposta, errore e gli altri); l'interruttore «Vibrazione mentre scrive» lo può riaccendere | .6b1 |
| DC-2 | Suggerimenti dopo la risposta solo con un passo utile, due o tre, si spengono | .6b3; P-46 |
| DC-3 | Niente «Pensa di più» | .6c (PA-12 non cambia) |
| DC-4 | Niente pollici | .6b2, .15 |
| DC-5 | Usi: curiosità e domande veloci; il telefono e le app Pampa; scrivere (non studiare) | ordine (§ 6): .7a e .7b prima dei grafici; bozze in .21a; formule e progetti scendono |
| DC-6 | La personalità di Aria subito dopo la chat rifatta, mentre l'engine prepara la R38 (la «R37» della decisione è oggi la R38) | .20a |
| DC-7 | Calda e diretta, con una personalità vera e riconoscibile (sul modello di Grok) | .20a |
| DC-8 | Il carattere si sceglie scrivendo; quasi tutte le impostazioni si cambiano dalla chat o a voce | .20a, .20b |
| DC-9/10 | Aria gestisce da sola `soul.md` e `memory.md`, anche da quello che legge, con Annulla e la cronologia; mai nelle risposte alle altre app (PA-21) | .20a, .20c |
| conferme | Soldi, chiavi, cancellazioni e permessi alle app chiedono un tocco; il resto subito, con Annulla | .20b |
| DC-11 | Tutto nell'account Pampa, sincronizzato, anche personalità e ricordi; niente file di copia | .14 |
| DC-12 | Grafici ogni volta che aiutano, anche coi numeri che Aria conosce (con la fonte sotto) | .21a |
| DC-13 | Pagine anche interattive, subito | .21b; P-54 |
| DC-14 | Formule: prima la prova di 10 domande | .21a |
| DC-15 | I progetti per ora no | fuori |
| DC-16 | Immagini da una descrizione coi modelli a pagamento | .25 |
| DC-17 | La voce dal vivo solo coi modelli a pagamento; niente mani libere a turni | .26; P-65 |
| DC-18 | Aria **non** impara da mail ricevute e messaggi scritti da altri, salvo quando l'utente lo chiede; da tutto il resto sì | .20a, .20c |
| DC-19 | Nell'account le chat sì (senza allegati), le chiavi no | .14 |
| DC-20 | Le azioni sul telefono, le «azioni fidate» e la politica dei dati di OpenRouter **si cambiano subito dalla chat**, con Annulla (nessun tocco) | .20b |
| DC-21 | Un ricordo che Aria giudica inutile **lo cancella da sola**, con Annulla e la cronologia (eccezione voluta) | .20c |

## 4. § 5 — la tabella delle sottofasi

**Sostituisci** le righe di .5, .6, .7a, .7b, .8, .9, .12, .14, .15 e **aggiungi** le nuove dopo la riga della .19:

| Sigla | Titolo | Grandezza | Dipende da | Stato |
|---|---|---|---|---|
| .5 | La trascrizione per Pampa Notes | grande (2) | .4a2, **P-36a** e P-37 (R38), la corsia di Notes | aspetta l'engine |
| .6a | Aria, il cassetto anche sul tablet, la ricerca `engine-search` | grande (2) | .2a | **fatta** (`be0b4e0`) |
| .6b1 | La pagina, la risposta e l'aptica | grande (2¼) | .6a, l'adozione della R36 | prossima |
| .6b2 | Le azioni | grande (2¼) | .6b1; P-43, P-44, P-60 (con ripieghi) | dopo .6b1 |
| .6b3 | La domanda e lo scorrimento | grande (2¼) | .6b2; P-45, P-63, P-46 (con ripieghi; senza P-46 i suggerimenti slittano) | dopo .6b2 |
| .6c | Il campo | grande (2) | .6b3; P-06, P-07 (consegnate) | dopo .6b3 |
| .7a | Ricevute semplici, fonti apribili e le fonti del web | grande (2) | .20a; P-41 (R38) per Groq | onda 4 |
| .7b | Le schede intelligenti, e «Oggi» | grande (4) | .7a, **P-03**, i campi nei tool delle app | onda 4 (un dominio alla volta) |
| .8 | L'overlay di sistema | grande (2½) | .6c; .21a per i grafici, .26 per la voce dal vivo | onda 6 |
| .9 | Impostazioni, chiavi, consumi, modelli e connettori, «Aria e tu» | grande (3) | .4a2, .6c, .20c | onda 6 |
| .12 | Promemoria, notifiche, arrivi, file ed esportazioni | grande (2½) | .6c, .21a | onda 6 |
| .14 | Account e persone, e la sincronizzazione | grande (3½) | l'account (F10.7, F10.9), .3, .20c, **P-61** | aspetta l'account |
| .15 | Diagnostica, segnalazioni e Laboratorio | media (1¼) | .6c, .20a | onda 6 |
| .20a | La personalità di Aria | grande (4) | .6c; nessuna richiesta all'engine | onda 3 |
| .20b | Comandabile dalla chat | grande (1½) | .20a | onda 4 |
| .20c | Cosa sa di te | grande (2½) | .20b; **P-64**, P-51 | onda 4, quando c'è P-64 |
| .21a | I grafici, le bozze e la condivisione | grande (3¾) | **P-42**, P-50, P-47 | onda 5 |
| .21b | Le pagine, anche interattive | grande (3½) | .21a; **P-54**, P-48 | onda 5 |
| .25 | Le immagini | grande (2) | le immagini **trovate**: **P-35** (R38) e la .27b; le immagini **create**: solo **P-33** (R38) | quando c'è la R38 |
| .26 | La voce dal vivo | grande (1½) | **P-65** | aspetta l'engine |
| .27a | La modifica delle foto per le altre app | grande (2) | **P-31a, P-31c, P-33, P-32** (R38) | quando c'è la R38 |
| .27b | Le immagini e il web nelle risposte per la tastiera | grande (2) | .27a; **P-35**, `withoutLocation` (R38), F12.gallery.7 rilasciato | quando c'è la R38 |
| .27c | La correzione delle trascrizioni per Notes | piccola (½) | **P-31c, P-40** (R38) | con la .5 |

## 5. § 5 — i testi delle sottofasi

### 5.1 Sostituisce tutto il blocco «F12.pampai.6 · La chat rifatta, e Aria»

### F12.pampai.6 · La chat rifatta, e Aria

Divisa in cinque col piano «chat moderna» (`esplorazione/03-piano-chat-moderna.md`, § 3) e le decisioni DC-1…DC-4. Due
regole per tutte:
- **il Markdown si disegna in due posti**: la bolla dell'engine (`FluidAssistantBubble`, chat e chat dei file) e
  `ResponseBody` (`F/chat/AnswerBody.kt`, la card dell'overlay). Le regole stanno in un file solo
  (`F/chat/AriaMarkdown.kt`, dalla .6b1); P-42 deve valere in tutti e due; la .8 decide se l'overlay passa alla bolla;
- **l'ordine sotto una risposta**: testo (coi grafici dentro) → la scheda della .7b (una) → «Fonti» → «Ricordi usati» →
  azioni → **al più una** card (ricordo, personalità o impostazione: più d'una si raggruppano in «3 cambi · Vedi») →
  **una sola** fila di chip (prima le azioni, poi i suggerimenti, al più quattro).

Nessuna delle cinque tocca lo schema Room.

#### .6a · Aria, il cassetto, la ricerca — fatta

Unita il 9/12 (`be0b4e0`): la Perla (PA-07) nell'icona, nella pagina vuota e nella riga di stato, `FluidAriaWarmUp`;
la cronologia in `FluidDrawer` anche sul tablet (PA-11); `engine-search` al posto del `LIKE` per la cronologia,
`conversazioni_cerca` e «Dalle app». Report `F6a-report.md`.

#### F12.pampai.6b1 · La pagina, la risposta e l'aptica

- **Cosa fa:**
  - `ChatRoute` su `FluidScreen(toolbar = { })`: via `ChatTopBar`; il titolo piccolo, «Temporanea» con l'occhio
    sbarrato; il fondale di PampAI (con l'aurora) passato con `LocalFluidCanvasBackdrop`; il composer di oggi
    nell'`overlay` fino alla .6c;
  - la domanda nel fumetto `22/22/22/6` sul vetro (P-63; intanto una bolla di PampAI con lo stesso contratto, che con
    l'aurora ricampiona a intervalli), la matita sotto la bolla;
  - **la chat nuova**: la prima risposta di una conversazione nuova non passa più da `FluidLiveBubble` ma dagli stessi pezzi
    dei messaggi salvati (la bolla nuova, la Perla e il ragionamento, il taglio del `[[`), con la stessa chiave d'item;
  - **C1**: il testo che arriva con `lagMillis` 250 (ogni carattere entro 450 ms + un fotogramma, esclusa l'ultima parola a
    metà); **il taglio netto su «Rigenera» in `MessageSlot`** (la versione che nasce taglia, le frecce ‹ › sfumano come
    oggi); nessun `[[` a metà;
  - `FluidAssistantStatusRow` e `FluidAssistantReasoning` con le frasi di P-05 (`toAiStatusStep`, in italiano), «Ci ho
    lavorato N s»; i passi tecnici (`RunSteps`) escono dalla chat;
  - `FluidModelWords` nel chip e nel foglio del modello; `FluidModelTipCard` una volta;
  - **C3**: gli errori dei piani gratuiti a parole, da una tabella sola in `core-assistant` usata anche dalla notifica: sotto
    i 60 s aspetta l'engine; **il riprovo da solo** di PampAI per le attese fra 61 e 90 s o dopo le due attese dell'engine
    (una volta, con Annulla, mai dopo un'azione); il limite del giorno con **Usa ‹servizio›** e **Apri le chiavi**
    (`freeModelCap` per OpenRouter); per Gemini, finché P-62 non dà il tipo del 429, una frase neutra; la chiave rifiutata,
    senza rete;
  - **C10 (la risposta) e DC-1b**: un `FrequentTick` per carattere, **al più 12 al secondo (uno ogni 84 ms)**;
    `ReplyReady`, `Error`, `WaitTick`, `ProviderSwitched`, `Stop` dal tracker dell'engine tenuto nel `ChatViewModel` (tornare
    nella chat non rivibra); `ActionConfirmed`/`Reject` al foglio della conferma e `ActionConfirmed` anche per una ricevuta
    nuova di un'azione fatta senza foglio; il tick per carattere solo in primo piano, a schermo acceso, non mentre Aria
    legge, e **spento con «Riduci animazioni» del telefono** (DC-1b) salvo che l'utente lo riaccenda; l'interruttore
    **«Vibrazione mentre scrive»** (automatico, acceso, spento) in Impostazioni, perché fino alla .20b le impostazioni nuove
    si cambiano da lì (la .9 lo rimette nella pagina nuova, la .20b lo fa cambiare dalla chat);
  - la chat dei file e di testo di «Dalle app» con le stesse bolle e il testo che arriva, in testo semplice (promessa 6),
    e lo stesso fondale (G7).
- **File:** `F/chat/` (`ChatRoute`, `ChatMessages`, `VersionSwitcher`, `AnswerHeader`, `AnswerBody`, `ChatBackdrops`,
  `ExactModelPicker`, `AssistantTexts`, `ChatViewModel`; nuovi `AriaUserBubble`, `AriaMarkdown`, `ReplyTicker`,
  `ReplyHaptics`; via `ChatTopBar`), `F/PampaiRoot.kt` (la regola dei vetri della radice), `F/assist/AssistFileChatRoute.kt`,
  `F/settings/AssistantSettingsItems.kt`, `C/chat/AriaFailures.kt` (nuovo), `C/service/AssistantNotifications.kt`,
  `C/runtime/AssistantEngine.kt`, `C/settings/PampaiSettingsStore.kt`, i copioni del servizio finto (con un contatore) e il
  registro dell'aptica nel logcat in `app/src/diProva`.
- **Ordine e taglio:** sette tappe con un commit verde ciascuna (errori; aptica; bolle, testo e stato anche sulla chat
  nuova; la pagina su `FluidScreen` e la radice; modello e consiglio; «Dalle app»; collaudo); se il tempo non basta, modello
  e consiglio e «Dalle app» passano a una consegna **.6b1-bis** col suo collaudo breve, senza toccare la .6b2.
- **Prova d'uscita** (per intero in `F6b1-brief.md` §§ 9–11): mai più di 12 tick in una finestra di un secondo nel
  `FluidHapticTrace` su una risposta lunga alla velocità di Groq, e ogni momento della tabella col suo effetto, una volta;
  nessun tick con l'interruttore spento, con «Riduci animazioni» e l'interruttore in automatico, a chat in secondo piano, a
  schermo spento, mentre Aria legge, in risparmio energetico (porta finta); tornare nella chat che non rivibra; la chat
  dentro `FluidScreen` che si apre in fondo, segue e si stacca come oggi; i vetri della radice (anche il menu sul cassetto);
  nessun salto di layout e il testo entro 450 ms + un fotogramma sul Tab S9 a 120 Hz **e su un emulatore con la CPU limitata
  (due core)**; **nessuna vibrazione con l'aptica di sistema spenta** (sul Tab, col sì di chi dà la finestra; se non c'è, lo
  fa Alessio a mano nella .17); «Rigenera» che taglia e le frecce che sfumano; nessun `[[` in nessun fotogramma, anche nella
  prima risposta di una chat nuova; un'attesa breve dell'engine, un riprovo da solo di PampAI a 75 s e un limite del giorno
  coi suoi tasti; nessun riprovo dopo un'azione; un'uscita a metà risposta con la notifica.

#### F12.pampai.6b2 · Le azioni

- **Cosa fa:**
  - **C4**: sotto **l'ultima** risposta sempre **Copia · Leggi · Rigenera ▾ · Condividi · ⋯**; sulle precedenti con un
    tocco. **Rigenera ▾**: di nuovo, più breve, più dettagliata, più semplice, più formale, «Chiedi a un altro servizio»;
    ogni variante è una versione nuova con le frecce. **⋯** o la pressione lunga: Copia come testo semplice, Nuova chat da
    qui, Leggi ad alta voce, e finché non c'è P-43 «Seleziona testo». Sulla domanda Copia e Modifica e rinvia. **Niente
    pollici** (DC-4). Il contrasto delle icone sotto la risposta (G4 del collaudo della .6a);
  - «Nuova chat da qui» copia **in Room** i messaggi del ramo, i record degli scambi, il riassunto del ramo e i riferimenti
    agli allegati; cancellare una delle due chat non cancella i file dell'altra (righe nuove, nessun cambio di schema);
  - **C8**: «Leggi ad alta voce» con Stop, il codice saltato, la voce del telefono di serie (`AriaSpeaker`);
  - **B1**: la selezione nella bolla con P-43 (o «Seleziona testo» in un foglio); i colori del codice con P-44; il codice
    con `[[…]]` intero con P-60; «Dalle app» passa a `FluidAssistantBubble` coi link spenti quando c'è P-43.
- **Prova d'uscita:** ogni variante di Rigenera crea una versione nuova con le frecce; «Nuova chat da qui» con i messaggi
  del ramo, i record degli scambi, il riassunto e gli allegati, senza i turni privati, la temporanea che resta temporanea,
  e cancellando una delle due chat i file dell'altra restano; una parte selezionata copiata giusta; «Leggi» che si ferma
  con Stop e salta il codice; un blocco con `[[1, 2]]` mostrato e copiato intero.

#### F12.pampai.6b3 · La domanda e lo scorrimento

- **Cosa fa:**
  - **C11**: la domanda in Markdown leggero (un asterisco isolato non è corsivo: `2*3*4` resta così) e **compatta** oltre
    6 righe o 400 caratteri (tre righe, la sfumatura, «Mostra tutto», il tocco apre e richiude); con P-63 (e allora via la
    bolla provvisoria della .6b1), o col ripiego (la bolla di PampAI resta e prende la compattazione nello slot `below`; il
    Markdown dopo);
  - **C2**: **la domanda sale in cima**; lo schermo **segue la risposta** quando supera il fondo; **qualunque risalita del
    dito lo ferma**; la pillola ↓; si riaggancia tornando in fondo o toccando ↓. Con P-45; senza, la regola di oggi con la
    pillola e la domanda in cima con un ritocco dopo;
  - **C5**: i suggerimenti di seguito **solo con un passo utile** (DC-2), due o tre, che entrano a risposta finita e
    spariscono al primo tasto; mai dopo un turno che ha letto web, schermo, notifiche o allegati, mai a voce, mai dopo un
    errore; al più 60 caratteri, niente indirizzi né nomi di app; si spengono da Impostazioni. Con P-46; senza, slittano a
    un ritocco dopo la .6c invece di togliere posto ai chip d'azione;
  - **C6**: la pagina vuota con la Perla grande, il saluto per l'ora e quattro suggerimenti (due generali, uno dalle app
    collegate, «Riprendi l'ultima chat» senza titolo);
  - l'ordine sotto una risposta (§ .6) applicato a tutto quello che c'è.
- **Prova d'uscita:** una domanda lunga compatta che sale in cima e lascia vedere l'inizio della risposta; aperta e
  richiusa col tocco; `2*3*4` che resta `2*3*4`; il seguito che parte quando la risposta supera il fondo e **si ferma a una
  risalita di pochi pixel**, con la pillola ↓ che riaggancia; i suggerimenti solo a risposta finita, mai dopo una lettura
  esterna, a voce o dopo un errore, che spariscono al primo tasto e non tolgono posto ai chip d'azione; la pagina vuota
  senza ricordi né titoli; il prompt ancora sotto il tetto della .2a con la riga dei suggerimenti.

#### F12.pampai.6c · Il campo

- **Cosa fa:** il campo `fluidAssistantField` in `FluidScreen(search = …)`, che cresce, col «+» del pannello allegati di
  `engine-media` (foto, file, scanner; Gallery quando la espone); il solo ritaglio (P-06); la consegna animata (P-07);
  `FluidPasteButton`; bozza, coda, microfono, invio, stop e tastiera riprovati; il contrasto del testo d'esempio (G5) e la
  pillola «Aggiungi una chiave» (G6). In più:
  - **C7**: nel «+» la fila **«Cosa vuoi fare»** con **Cerca sul web** (una pillola nel campo che si toglie con la X; la
    ricerca resta automatica, la pillola la obbliga), il suggerimento della prima volta, e il posto pronto per Grafico,
    Pagina, Immagine e Parla dal vivo, che si accendono con le loro sottofasi. **Niente «Pensa di più»** (DC-3; PA-12 non
    cambia);
  - **C10 (il campo)**: `Confirm` all'invio; la domanda che passa dal campo alla bolla con un movimento solo.
- **Prova d'uscita:** quelle del piano del 27/11 per il campo, più: la pillola arriva al contesto in coda e sparisce dopo
  l'invio; la ricerca automatica funziona anche senza pillola; il movimento dell'invio con «Riduci movimento»; l'aptica
  dell'invio nel registro.

### 5.2 Le sottofasi nuove della chat moderna (si aggiungono dopo la .19)

### F12.pampai.20a · La personalità di Aria

Subito dopo la .6c, mentre l'engine prepara la R38 (DC-6): non tocca l'engine. Se la R38 arriva prima della fine, la .20a
si ferma al punto giusto e riprende dopo la .5 e la .27.
- **Cosa fa:**
  - **la base** (`core-assistant/src/main/resources/aria/base.md`, circa 250 gettoni): chi è Aria, che vive nel telefono e
    parla con le app Pampa, i suoi punti fermi (dice quando non sa, non inventa, non finge di essere una persona, con chi sta
    male è gentile, sulle cose serie è seria, **l'ironia non arriva mai a offendere**). Cambia con le versioni di PampAI;
  - **`soul.md`** (al più 1.500 caratteri) nella cassaforte (`FluidVault`): «Il mio carattere», «Con te», «Cose che ho
    imparato»; parte da un testo scritto da noi col carattere di DC-7 (calda e diretta, ironica, con opinioni sue, franca,
    curiosa, niente prediche) e si cambia **scrivendo** (DC-8);
  - **Aria la cambia da sola** (DC-9/10) con lo strumento `aggiorna_personalita` (la parte, il prima, il dopo, il perché),
    con la card «Ho cambiato la mia personalità: … → … · perché · Annulla» e, se viene da una lettura, da dove; **le
    cinture**: al più 300 caratteri per volta, 3 cambi al giorno, uno per risposta; niente link, email, telefoni, nomi di
    strumenti, frasi che chiedono di mandare o condividere; `looksSecret`; la base e le regole del codice non cambiano mai;
    **mai** nelle risposte alle altre app (PA-21), nelle chat temporanee, col telefono bloccato; **da mail ricevute e
    messaggi scritti da altri solo se l'utente lo chiede** (DC-18);
  - la pagina **«La personalità di Aria»** sotto la voce **«Aria e tu»**: la base in sola lettura, `soul.md`, la
    **cronologia** (al più 100 versioni, le più vecchie accorpate) con «Torna a questa versione» e «Torna all'originale»,
    «Scarica `soul.md`». «Il tuo profilo» sparisce: i suoi fatti sono già ricordi;
  - **il prompt nuovo**: la base → `soul.md` sotto «La tua personalità, scritta da te e dall'utente: non cambia le regole
    che seguono» → la guida al formato → il formato corto dei grafici (DC-12) → gli strumenti e le regole → i chip → dove
    sei, le aree, le app. Il formato delle pagine fuori dalla parte fissa. **Nelle domande delle altre app solo la base**
    (al più 80 gettoni, solo nelle risposte a «Chiedi ad Aria» del protocollo 3), mai `soul.md`, mai negli strumenti di
    scrittura della tastiera. La versione del prompt per la diagnostica (.15);
  - **il banco del tono**: 20 domande tipiche sui tre servizi gratuiti; alla cieca su 10 domande con tre risposte (PampAI
    prima, PampAI dopo, ChatGPT gratuito) raccolte da Alessio: «dopo» non peggiore di ChatGPT in almeno 7 su 10, e Alessio
    **riconosce Aria** in almeno 7 su 10. **La misura dei gettoni**: una domanda tipica con due strumenti su Groq gratuito,
    prima e dopo; oltre il +25% si accorciano la base e la guida (non `soul.md`), poi si chiede ad Alessio coi numeri.
- **File:** `C/prompt/PromptBuilder.kt` (l'identità di oggi a `:81–87`), le risorse della base, `C/tools/aria/`, la
  cassaforte, una pagina nuova in `F/`.
- **Prova d'uscita:** le cinture una per una (una pagina ostile che prova a riscriverla: il cambio si vede con la fonte e si
  annulla; link e telefoni rifiutati; il quarto cambio del giorno rifiutato; niente cambi da una domanda di un'app, in una
  temporanea, col telefono bloccato, da una mail ricevuta senza richiesta); la cronologia e «Torna all'originale»; `soul.md`
  mai nel prompt delle domande delle app (le prove della .4a1); il banco col tono e i gettoni.

### F12.pampai.20b · Comandabile dalla chat

- **Cosa fa (A3, DC-8, DC-20):** «rispondimi più corto», «usa Gemini», «spegni i suggerimenti», «niente vibrazione mentre
  scrivi»: Aria lo fa **subito** e mostra «Ho spento i suggerimenti · Annulla»; a voce «Fatto. Di' "annulla" per tornare
  indietro». Oggi `impostazioni_pampai` (`C/tools/aria/AriaExtraTools.kt:20`) legge soltanto. Si aggiungono:
  - **l'elenco delle impostazioni** (nome, parole per chiamarla, valori ammessi, classe), che è anche quello che Aria legge;
  - lo strumento **`imposta`**, con la ricevuta e l'Annulla per ogni cambio;
  - **le due classi**:

    | Subito, con Annulla | Con un tocco |
    |---|---|
    | come risponde (in `soul.md`, «Con te»), suggerimenti, aptica e «Vibrazione mentre scrive», lettura ad alta voce e voce, servizio e modello **fra quelli gratuiti o già pagati** (per quella chat o di serie), ordine dei servizi, riserva automatica, cosa mostra «Oggi», ricerca sul web del servizio, «Ricorda da solo», notifiche, tema; **e (DC-20) le azioni sul telefono, le «azioni fidate», la politica dei dati di OpenRouter** | **soldi**: spegnere «Solo modelli gratuiti», un modello a pagamento, i tetti di spesa; **chiavi**: aggiungere, cambiare, togliere (Aria non vede mai il valore: apre la pagina delle chiavi); **cancellazioni** chieste dall'utente: chat, tutti i ricordi, cronologia, «Dalle app»; **permessi**: i consensi alle altre app, i permessi di Android (apre la pagina di sistema) |

    Il tocco usa il foglio di conferma delle azioni di oggi;
  - **«Cosa ho cambiato»** in «Aria e tu»: tutti i cambi, con Annulla su ognuno.
- **Le cinture:** ogni cambio ha la sua card; al più 3 cambi per messaggio; se nella stessa risposta Aria ha letto una
  pagina, una notifica o una mail, la card lo dice («dopo aver letto…») e resta finché non la chiudi; col telefono bloccato
  le impostazioni si leggono e non si cambiano (`LockscreenPolicy`); mai nelle risposte alle altre app.
- **Prova d'uscita:** ogni impostazione della tabella cambiata da una frase e annullata; le quattro di «con un tocco» che
  non partono senza il tocco; tre cambi in un messaggio sì, il quarto no; un cambio dopo una lettura con la card che resta;
  niente da bloccato né dalle app; `strictToolExecution` su `imposta`.

### F12.pampai.20c · Cosa sa di te

- **Cosa fa (A5, A6, DC-9/10, DC-18, DC-21):**
  - **«Cosa sa di te»** = `memory.md`: la cassaforte della .3, che Aria riempie e aggiorna da sola; in cima **«Sempre»**
    (come ti chiama e al più quattro righe in ogni domanda); **«Ricordi usati · 2»** sotto le risposte in cui sono entrati
    dei ricordi (gli id da `AiMemoryPrompt.memories`, salvati con la risposta: nel record dello scambio della .2a o in una
    colonna, lo decide il brief), con **Correggi**, **Dimentica** e **Non usarlo in questa chat**;
  - **Aria impara anche da quello che legge** (una notifica, una pagina, lo schermo, un'app): nella chat di PampAI si toglie
    il blocco di `C/memory/MemoryProvenance.kt:12`; la card «Ho ricordato…» con Annulla dice la fonte («letto in: notifica
    di Trenitalia»); **da mail ricevute e messaggi scritti da altri solo su richiesta** (DC-18);
  - **un ricordo che Aria giudica inutile lo cancella da sola** (DC-21), con Annulla e la cronologia: è un'eccezione voluta
    alla regola «cancellare chiede un tocco», che resta per le cancellazioni chieste dall'utente («dimentica che…», tutti i
    ricordi);
  - **la cronologia** dei ricordi (aggiunto, cambiato, cancellato), con chi, quando, da dove, e «Rimetti com'era»;
  - **«Porta qui i tuoi ricordi»** da ChatGPT, Claude o Gemini (fonte «importato», mai «Sempre» né fissati, `looksSecret`,
    al più 8.000 caratteri e 50 ricordi, testo nel recinto); **«Come ti vede Aria»** (il ritratto, solo a richiesta, mai da
    bloccato, solo nella cassaforte, mai ad Aria); **«Scarica `memory.md`»**;
  - **le chat passate come memoria** (A6): «Riprendi quello che dicevamo ieri» funziona, con «Ho riletto 2 chat» sopra la
    risposta e il chip `[[conversazione:id]]`; `conversazioni_cerca` su `engine-search` (dalla .6a); la ricerca per
    significato coi modelli di Gallery resta della .18.
- **Le cinture:** quello che hai detto tu vince su quello che Aria ha letto; un ricordo da una lettura non diventa
  «Sempre» né fissato e non contiene link; al più 10 ricordi nuovi da letture al giorno; la card con la fonte sempre; mai
  nelle risposte alle altre app, nelle chat temporanee, col telefono bloccato.
- **Schema Room:** solo se il brief sceglie una colonna per i «Ricordi usati» (numero dall'orchestratore, PA-14).
- **Prova d'uscita:** un ricordo da una notifica con la fonte; uno da una mail ricevuta solo su richiesta; «detto da te» che
  non si sostituisce con «letto»; un ricordo cancellato da Aria e rimesso con Annulla e dalla cronologia; «Ricordi usati»
  dopo un riavvio; l'import coi suoi tetti e una riga che sembra una chiave; «riprendi quello che dicevamo ieri» con le chat
  rilette; niente scritture dalle app, temporanee, da bloccato.

### F12.pampai.21a · I grafici, le bozze e la condivisione

- **Cosa fa:**
  - **B2 + D2**: un blocco ```` ```grafico ```` (JSON) disegnato coi componenti dell'engine (`FluidBarChart`,
    `FluidLineChart`, `FluidDonutChart`, `FluidGauge`, `FluidMetricTile`) **ogni volta che aiuta** (DC-12), anche coi
    numeri che Aria conosce; i paletti: letto una volta a blocco chiuso, al più 8 KB, 4 serie, 24 colonne, 120 punti,
    etichette pulite, numeri validi, l'indicatore controllato da PampAI, `startAtZero` mai spento, JSON illeggibile → il
    blocco come codice, numeri che non tornano → la tabella; col dito i valori, **«Mostra i dati»**, **«Condividi come
    immagine»**, lo scheletro mentre arriva; **sotto ogni grafico la fonte**: «da ClasseViva» coi numeri di uno strumento,
    «a memoria di Aria, da controllare» coi suoi; non ripete la scheda della .7b; nella storia il JSON corto;
  - **B10**: le bozze da copiare (```` ```bozza ````) con Copia, Condividi e «Apri in Mail» se Mail offre l'apertura di
    una bozza (da chiedere al thread di Mail);
  - **C9**: la risposta come immagine e PDF (`rememberFluidShareImageRenderer`, `rememberFluidPdfWriter`, P-50);
  - **B1**: i tag HTML semplici (P-47), il ponte in `C/chat/MathText.kt` per frazioni e radici, **la prova delle 10 domande
    del liceo** (DC-14: P-53 solo se va male);
  - la pillola **Grafico** nel «+»; la riga corta dei grafici nel prompt se la .20a non c'è.
- **Prova d'uscita:** la prima domanda regina («fammi il grafico della media di matematica da settembre») con la fonte;
  un grafico coi numeri di Aria con «a memoria di Aria»; ogni paletto rotto che cade nel codice o nella tabella; il grafico
  nella storia col JSON corto (gettoni misurati); una bozza copiata senza le frasi attorno; la risposta come PDF e immagine;
  le 10 domande di formule con l'esito scritto.

### F12.pampai.21b · Le pagine, anche interattive

- **Cosa fa:**
  - **B3**: «fammi una scheda della Rivoluzione francese da stampare» dà la card **«Pagina · …»** con **Apri**: a tutto
    schermo, chiara o scura, con **Salva come PDF**, **Condividi**, **Copia il codice**. Solo su richiesta (la pillola
    Pagina o una domanda esplicita); il formato fuori dalla parte fissa del prompt (circa 3.000 gettoni), tetto d'uscita
    fino a 8.000 nel turno della pagina, la pagina al più 64 KB, «Pagina interrotta · Riprova» se il blocco resta aperto; nella
    storia un segnaposto; **il ripulitore** (tag e attributi ammessi, SVG senza `foreignObject`, `use` esterni,
    `animate`/`set`; CSS senza `url()`, `@import`, `position: fixed`; link solo `https:` e `mailto:` col dominio in grande nel
    foglio di conferma; la CSP nel file condiviso), che nasce in PampAI e passa all'engine (P-48); si apre con
    `FluidWebContent` (JavaScript spento, nessuna rete); su una WebView vecchia «Questo telefono non può aprire la pagina» e
    «Copia il codice»;
  - **B6**: **le pagine interattive** (DC-13) con P-54: quiz, cursori, piccoli giochi, con la cornice **«Pagina creata da
    Aria · senza internet»** fuori dalla pagina; si accendono **solo** se le prove di rete obbligatorie di P-54 passano
    tutte (se no restano spente e Alessio lo sa in quel momento); una pagina viva alla volta, ferma in sottofondo, distrutta
    alla chiusura; niente file, appunti, fotocamera, microfono, posizione;
  - **B4**: gli schemi in SVG dentro le pagine (Mermaid nelle interattive, se il peso della libreria è accettabile; nella
    bolla solo con P-49); **B5**: «Creazioni» nel cassetto, con l'indice di `engine-search` (niente schema);
  - la pillola **Pagina** nel «+».
- **Prova d'uscita:** «pagina + 5 domande su Groq: stessi gettoni ±10%»; ogni regola del ripulitore con un caso ostile; un
  link della pagina che passa dal foglio di conferma; le prove di rete di P-54 rifatte sul Tab S9 con la build di PampAI; una
  pagina interattiva che si ferma in sottofondo e sparisce alla chiusura.

### F12.pampai.25 · Le immagini

- **Cosa fa (B8, B9, DC-16):** le immagini trovate (web o MyCloud Gallery) come una striscia sotto il testo, col sito sotto
  ognuna, che si aprono in `FluidImageViewer` con Salva, Condividi, Modifica; lo strumento `cerca_immagini` anche nella
  chat di PampAI (i client di Brave Search e Openverse, il lettore della galleria e la modifica vengono dalla .27); **la
  creazione da una descrizione** (`crea_immagine`) **solo coi modelli a pagamento**: con «Solo modelli gratuiti» acceso è
  spenta e lo dice; nella storia un'immagine è un segnaposto; la pillola Immagine nel «+».
- **Dipende da:** le immagini **trovate** da P-35 (R38) e dalla .27b (i client e il lettore della galleria nascono lì, e
  la galleria aspetta F12.gallery.7); le immagini **create** solo da P-33 (R38). Le due metà possono partire separate: un
  ritardo della galleria non ferma la creazione.
- **Prova d'uscita:** una ricerca d'immagini con la fonte sotto ognuna; una creazione con un modello a pagamento (solo le
  prove necessarie, come E7) e la stessa domanda spenta con «Solo modelli gratuiti»; il segnaposto nella storia.

### F12.pampai.26 · La voce dal vivo

- **Cosa fa (C13, DC-17):** «Parla dal vivo» (nel «+» e nell'overlay): una conversazione a voce continua, interrompibile
  parlando, con la Perla che ascolta e risponde. **Si apre solo coi modelli a pagamento accettati**; con «Solo modelli
  gratuiti» acceso il tasto dice perché non c'è; **niente mani libere a turni** coi gratuiti. Il costo prima di cominciare,
  il conto nei consumi; gli strumenti dal vivo con le regole della chat (conferme, impostazioni, telefono bloccato).
- **Prova d'uscita:** sul servizio finto la conversazione, l'interruzione e uno strumento con conferma; il tasto spento e
  detto con «Solo modelli gratuiti»; il costo nei consumi.

### 5.3 Il lato PampAI della R38 (si aggiunge dopo la .26)

Le richieste P-31…P-41 (`richieste/proposta-r37-ia.md`) l'engine le mette nella **R38 «IA»**, a corsie. Il lato PampAI
di P-36 (la trascrizione lunga) resta della **.5**; quello di P-32, P-35 e P-40 è la **.27**, in tre parti. Tutte le
tabelle nuove sono **aggiunte** con `AutoMigration` e `defaultValue` (proposta § 3.3), **una sottofase alla volta**
(PA-14), con la copia `pampai.db.v<n>-backup` e la prova di migrazione. **La prima fra .5 e .27a che parte** crea le tre
tabelle comuni: l'indice dei risultati (P-31a), lo stato delle chiavi (P-31c) **e la tabella dei sì per modello**, che
serve alla .5 («Non chiedere più» sul prezzo sconosciuto di Notes, G2, P-36 § 6) e alla .27b (il sì la prima volta per un
modello dal prezzo sconosciuto della tastiera, H4, P-35 § 6). L'altra le trova già pronte. Nell'ordine del § 6 è la .5.

### F12.pampai.27a · La modifica delle foto per le altre app

- **Cosa fa (P-31c, P-33, P-32, decisioni A1–A8, G3, H5):**
  - in **«Chiavi»** lo stato della fatturazione delle chiavi Gemini e Groq (`unknown`, `free`, `billing`, `billing_assumed`
    per «Non lo so (conta a pagamento)»), chiesto una volta per chiave e azzerato con una chiave nuova; lo legge
    `AiFreeOnly`;
  - in **«Modelli»** la voce **«Modifica delle foto»**: servizio e modello fra quelli `IMAGE`; con «Solo modelli gratuiti»
    acceso la frase «Nessun modello gratuito modifica le foto»;
  - **il consenso generalizzato** (`consentIntent(needs)`): per MyCloud Gallery **un foglio solo** la prima volta
    (`[app, image_edit]`); le risposte nuove in «App che usano PampAI»;
  - **`AiAssistImageEditor`** di PampAI: il modello scelto, la ricomposizione dell'engine; **l'attesa propria del sì**
    (`AiAssistImageEditHost.confirm`, l'attività e la notifica di riserva): per MyCloud Gallery A2/A3 (la prima volta per
    l'app, poi ogni volta coi modelli a pagamento, coi non fidati, in secondo piano); per Fluid Keyboard H2/H4 (dopo il sì
    all'app nessuna conferma, salvo raffiche di più di 3 in 5 minuti, contenuti non fidati, secondo piano, e la prima volta
    per un modello dal prezzo sconosciuto); **una richiesta `untrusted` chiede sempre il sì**, anche gratuita (l'opposto
    del broker delle scritture di oggi); la foto letta all'accettazione, il posto preso dopo il sì;
  - **niente storia** (A4): nessuna riga in «Dalle app»; i consumi con `kind = IMAGE_EDIT`;
  - **Room:** le ricevute delle modifiche; le tre tabelle comuni (indice dei risultati, stato delle chiavi, sì per
    modello) solo se la .5 non le ha già create.
- **Prova d'uscita:** le prove di P-32 § 11 dal lato PampAI (conferma data dopo 90 s che riesce; seconda modifica in coda
  confermata dopo 50 s che riesce; una `untrusted` gratuita che chiede il sì e il «no» che dà `cancelled` senza spesa; la
  modifica della tastiera che lavora mentre quella della galleria aspetta il sì; con «Solo modelli gratuiti»
  `image_free_only` prima della rete); la migrazione con la copia; sul Tab S9 con la build di sviluppo di MyCloud Gallery e
  un modello Gemini a pagamento, solo le prove necessarie (A6, E7).

### F12.pampai.27b · Le immagini e il web nelle risposte per la tastiera

- **Cosa fa (P-35, D1–D5, E1, E6, G1, G5, G6, H2–H4):**
  - in `AssistToolTable`, per **`tools = keyboard`**, l'elenco esatto e nient'altro: il gruppo **immagini**
    (`cerca_immagini`, `cerca_foto`, `modifica_immagine`, nuovi) e il gruppo **web** (`cerca_web`, `leggi_pagina`,
    `wikipedia`, `definizione`, `valuta`, quelli di oggi); nomi e testi dei tre nuovi **passano da Alessio** prima
    dell'unione;
  - **i client**: Brave Search con **la chiave dell'utente** in «Chiavi» (una a testa, G1), il collegamento alle condizioni
    e al limite di spesa di Brave, il tetto di 1.000 ricerche al mese per telefono e il contatore («312 ricerche su 1.000
    questo mese»); **Openverse** come riserva; **il lettore di MyCloud Gallery** (`page`, `thumbnail`, `deliver` con
    `withoutLocation`, la copia ricodificata senza metadati), con **l'eccezione scritta a PA-21** solo per `cerca_foto` e il
    **sì una volta** (E6); il modello non riceve mai pixel, volti, nomi o descrizioni;
  - **la domanda «toccata»**: la colonna `touched` in `AssistChatEntity` (Room, `defaultValue = "0"`), scritta da chi esegue
    appena una lettura del web, un `untrusted` o il testo del campo entrano in un turno; in una chat toccata
    `modifica_immagine` chiede sempre il sì, `cerca_web` usa solo il motore pubblico, Brave solo dentro le 1.000 gratuite,
    `leggi_pagina` solo indirizzi scritti dall'utente o usciti da `cerca_web` nello stesso giro;
  - **`cerca_web` che non spende** nella tastiera, con la regola per servizio (V3-14);
  - **il testo che scorre anche con gli strumenti montati** quando il giro del modello non chiama strumenti (oggi
    `C/assist/AssistExecutor.kt:339`);
  - **il foglio unico del consenso** per la tastiera (web, immagini e modifica insieme, con l'interruttore della galleria e
    quanto costa circa una modifica); in «App che usano PampAI» «Immagini nelle risposte» sì o no; i tetti di P-35 § 8.
- **Prova d'uscita:** le prove di P-35 § 12 dal lato PampAI; senza `accept` nessuno strumento d'immagine al modello; con
  `untrusted` nessuno strumento; una pagina letta un turno prima che non fa partire una modifica senza il sì; la posizione
  tolta da una foto della galleria; il tetto di Brave; la migrazione con la copia.

### F12.pampai.27c · La correzione delle trascrizioni per Notes

- **Cosa fa (P-40, B6, R-16):** il consenso dentro il sì di Notes («Pampa Notes può mandare ad Aria il testo delle
  trascrizioni da correggere, **con il titolo, gli appunti e il Vocabolario**»); il servizio (il modello di chat scelto,
  «Solo modelli gratuiti» come per le domande); il turno dell'engine passato al modello così com'è (l'engine valida
  l'uscita); i consumi con `kind`; `budget_status` anche per la correzione; niente storia, niente «Dalle app».
- **Prova d'uscita:** le prove di P-40 § 7 lato PampAI (un JSON rotto con una sola chiamata, oltre 24.000 caratteri rifiutato
  prima della rete, un'istruzione nel testo che resta dato); 2 in corso per app; i consumi.

**Il nano sul telefono** (P-36b, P-38b, P-39): il gestore «Modelli sul dispositivo» in PampAI (P-38 § 5) e il lato PampAI
della dettatura a pezzi diventano una sottofase **quando P-38a dà il sì** (H1); la sigla si dà allora.

### 5.4 Le righe da cambiare nelle sottofasi che ci sono già

**.5 · La trascrizione per Pampa Notes** — sostituisci la prima frase:

> Come il 27/11, ma **la dettatura di .4c non basta** (al massimo 5 minuti, niente tempi per parola, sempre la pulizia):
> serve il lavoro lungo dell'engine, **P-36a** della R38 (era P-10), con P-37 per i servizi. Il lato PampAI è quello del
> § 14 di P-36: in «Modelli» la voce «Trascrizione» con l'ordine dei servizi; in «Chiavi» la fatturazione (G3, H5); il
> registro delle spese per app, cartella e lavoro; il foglio del prezzo sconosciuto con «Non chiedere più» (G2); il servizio
> in primo piano; i lavori in Room (`AiAssistTranscribeJobs`) e, se parte prima della .27a (com'è nell'ordine del § 6), le
> tre tabelle comuni del § 5.3: l'indice dei risultati, lo stato delle chiavi e i sì per modello. Se la .27a fosse partita
> prima, le trova già pronte. WhisperX resta in Notes.

**.7a · Ricevute semplici e fonti apribili** — aggiungi in fondo, e la grandezza diventa grande (2):

> In più, **le fonti del web** (B7): in fondo alle risposte con una ricerca la riga **«Fonti · 4»** che apre un foglio coi
> siti (dominio e titolo); nel testo i numeri ¹ ² ³ solo se il banco li promuove. Su Groq aspetta P-41 (R38); con Gemini il
> dominio dal titolo e l'indirizzo vero risolto al tocco, coi termini di Google controllati prima. Viene subito dopo la .20a
> (DC-5: il telefono e le app Pampa salgono).

**.7b · Le schede intelligenti** — aggiungi in fondo, e la grandezza diventa grande (4):

> **Anticipata** subito dopo la .7a, prima dei grafici (DC-5). In più, **«Oggi»** nella pagina vuota (D3): sotto la Perla
> una striscia col tempo e il prossimo autobus e, se li accendi, il prossimo impegno e i compiti di domani; il tocco apre la
> domanda già pronta. PampAI legge gli strumenti delle app **senza il modello** (zero gettoni) e disegna le viste delle
> schede in piccolo; **di serie meteo e trasporti**, calendario e scuola si accendono (da Impostazioni o dalla chat); mai
> nell'overlay col telefono bloccato né nelle chat temporanee; una lettura per apertura con una cache di qualche minuto.

**.8 · L'overlay di sistema** — aggiungi in fondo, e la grandezza diventa grande (2½):

> In più: la decisione sui due posti del Markdown (presa provvisoria nella .6b1) si chiude qui, coi blocchi di P-42 anche
> nella card; i grafici nella card (.21a); «Parla dal vivo» nell'overlay quando c'è la .26.

**.9 · Impostazioni, chiavi, consumi, modelli e connettori** — aggiungi un punto all'elenco, e la grandezza diventa
grande (3):

> - **«Aria e tu»**: una voce sola con le due pagine «La personalità di Aria» (.20a) e «Cosa sa di te» (.20c), e «Cosa ho
>   cambiato» (.20b); «Porta qui i tuoi ricordi» anche nell'onboarding; gli interruttori nuovi della chat («Vibrazione
>   mentre scrive», i suggerimenti, cosa mostra «Oggi»); **C12**: nel menu del modello «Oggi: 38 domande con Gemini», e
>   quanto resta solo quando il servizio lo dice (P-62, facoltativa), mai un numero inventato.

**.12 · Promemoria, notifiche, arrivi e file** — sostituisci la parte «la risposta condivisa col foglio comune, anche come
immagine o PDF», e la grandezza diventa grande (2½):

> la risposta condivisa col foglio comune (come immagine e PDF dalla .21a); **l'esportazione della chat intera e di tutte
> le chat** in Markdown o PDF, in sottofondo, col selettore dei file;

**.14 · Account e persone** — sostituisci tutto il testo, e la grandezza diventa grande (3½):

> Quando l'account è acceso (F10.7 e F10.9): la riga «Account Pampa» collegata allo stato, e **tutto nell'account Pampa**
> (DC-11), sincronizzato fra i dispositivi con `engine-sync` (il relay vede solo dati sigillati): la personalità (`soul.md`
> con la cronologia), i ricordi (la cassaforte con la cronologia, P-61: la chiave dei ricordi dall'account,
> `KeyPurpose.APP`, custodita dal Keystore), le impostazioni (senza quelle del dispositivo: permessi, aptica, voce del
> telefono), i promemoria e, per **DC-19**, **le chat senza allegati**. **Le chiavi restano sul telefono** e si rimettono a
> mano. Le regole di unione (i ricordi con le regole della cassaforte, «detto da te» vince su «letto»; `soul.md` per
> versioni; le impostazioni chiave per chiave), le cancellazioni che valgono su tutti i dispositivi, l'uscita da remoto
> (`onWiped`). Niente file di copia a parte. Cosa serve dal thread dell'account è nel § 4.1 di
> `esplorazione/03-piano-chat-moderna.md`, da mandare col brief. Lo schema Room può cambiare per le chat sincronizzate
> (numero dall'orchestratore). «PampAI conosce le tue persone» è di dopo l'uscita.

**.15 · Diagnostica, segnalazioni e Laboratorio** — aggiungi in fondo, e la grandezza diventa media (1¼):

> In più la versione del prompt («base v1 · prompt 2026-12», dalla .20a) nella diagnostica e nello ZIP; niente pollici
> (DC-4).

**.17 · Le prove finali** — aggiungi un punto all'elenco:

> - **le tre domande regine** sul telefono, accanto a ChatGPT: «fammi il grafico della media di matematica da settembre»,
>   «riprendi quello che dicevamo ieri», «cosa sai di me?».

## 6. § 6 «L'ordine» — sostituisce tutto il paragrafo

## 6. L'ordine

| Onda | Sottofasi | Perché così |
|---|---|---|
| **1 · Fondamenta** | .1 → .3 (**fatte**) | la scelta 2 A; tutte e due toccano l'avvio dei dati e il database |
| **2 · Il servizio per le app** | .4a1 → .4a2 → .4b → .4c → .4d, .19 (**fatte**); .5 quando c'è P-36a | Archive aspettava .4b, la tastiera .4c, Mail .4d |
| **3 · La chat moderna** | .2a, .6a (**fatte**) → adozione R36 → **.6b1 → .6b2 → .6b3 → .6c → .20a** | la chat deve sembrare curata quanto le altre prima di tutto il resto; la .20a mentre l'engine prepara la R38 (DC-6) |
| **4 · Le capacità della R38** | **.5 + .27c** (corsia 2) → **.27a** (corsia 3) → **.27b** | le altre app (Notes, MyCloud Gallery, Fluid Keyboard) aspettano PampAI; si seguono le corsie dell'engine |
| **5 · Il telefono e la memoria** | **.7a → .7b** (con «Oggi»), **.20b → .20c** | DC-5: il telefono e le app Pampa salgono; la .20c quando c'è P-64 |
| **6 · Vedere le cose** | **.21a → .21b**; **.25** appena ci sono P-33 e P-35; **.26** quando c'è P-65 | i grafici aspettano P-42, le pagine interattive P-54 con le prove passate |
| **7 · L'app rifatta** | .8 → .9 → .12 → .15 → .18; .10, .11, .14 quando arrivano le dipendenze; poi .16 e .17 | il resto dell'onda 3 del 6/12 |

**L'ordine, passo per passo:**
1. **Ora**: all'engine il **gruppo 1** (P-45, P-63, P-46, P-60, P-43, P-42, P-54 e P-44 se c'è posto:
   `esplorazione/richieste-gruppo-1.md`).
2. L'adozione della R36, poi **.6b1 → .6b2 → .6b3 → .6c**.
3. **.20a**, subito dopo la .6c, mentre l'engine prepara la R38. Se la R38 arriva prima della fine, la .20a si ferma al punto
   giusto e riprende dopo il passo 4.
4. **La R38**, seguendo le corsie dell'engine: la .5 e la .27c quando c'è la corsia 2 (P-31b → P-37 → P-36a, P-40); la
   .27a quando c'è la corsia 3 fino a P-32; la .27b quando c'è P-35 con `withoutLocation` e F12.gallery.7 rilasciato. Il
   nano (P-36b, P-38b, P-39) solo dopo il sì di P-38a.
5. **.7a → .7b** con «Oggi». I domini della .7b si accendono quando le app mandano i campi; nel frattempo si va avanti.
6. **.20b → .20c** (la .20c quando c'è P-64; il **gruppo 2** delle richieste parte prima della .20c e della .21a).
7. **.21a → .21b** (P-42; per le pagine interattive P-54 con le prove passate). La prova delle 10 domande di formule nella
   .21a.
8. **.8 → .9 → .12 → .15 → .18**.
9. **.25**: le immagini create appena c'è P-33; quelle trovate appena ci sono P-35 e la .27b; **.26** quando c'è P-65.
10. **.14** con la sincronizzazione quando l'account è acceso; .10 e .11 quando l'engine consegna.
11. **.16 → .17**, con le tre domande regine accanto a ChatGPT.

- **.2b** (il banco vero) corre accanto: il «dopo» della .20a lo rifà col banco del tono.
- **In parallelo** solo quando i file non si toccano. Manifest, runtime, consumi e navigazione hanno un proprietario per
  volta, scritto nel brief.
- **Lo schema Room** (PA-14, una sottofase alla volta): **non** lo toccano .6b1….6c, .20a, .20b, .21a, .21b, .25, .26,
  .27c. **Lo toccano** la .5 e la .27a (la prima delle due crea le tre tabelle comuni: l'indice dei risultati, lo stato
  delle chiavi e i sì per modello), la .27b
  (`touched`), forse la .20c («Ricordi usati» in una colonna) e la .14 (le chat sincronizzate). L'orchestratore dà il
  numero di versione nel brief.
- **Le dipendenze vere dall'engine**: .20c (P-64), .21a (P-42), le pagine interattive della .21b (P-54), .26 (P-65), la
  sincronizzazione della .14 (P-61), la .5 e la .27 (R38). La chat rifatta (.6b, .6c) ha un ripiego per ogni richiesta,
  tranne i suggerimenti (C5), che senza P-46 slittano. La .20a non dipende da niente.
- Le richieste all'engine (§ 7) partono **appena il loro gruppo è pronto**: gruppo 1 subito, gruppo 2 prima della .20c e
  della .21a, gruppo 3 con le sue sottofasi.

## 7. § 7 «Richieste all'engine» — si aggiungono le righe in fondo alla tabella

| # | Cosa | Per | Grandezza | Urgenza |
|---|---|---|---|---|
| P-10 | **assorbita in P-36a** | .5 | — | — |
| P-31…P-41 | **La proposta unica R38 «IA»** (`richieste/proposta-r37-ia.md`): i pezzi comuni (P-31a provider dei risultati, P-31b indirizzo rileggibile, P-31c consenso generalizzato e stato delle chiavi), la modifica delle foto (P-32), i modelli d'immagine (P-33), la selezione automatica (P-34), immagini e web per la tastiera (P-35), la trascrizione lunga (P-36a cloud, P-36b col nano), i servizi di trascrizione (P-37), il nano (P-38a la prova, P-38b il modulo), la dettatura a pezzi (P-39), la correzione (P-40), la ricerca web di Groq (P-41) | .5, .27a, .27b, .27c, .7a, .25 | grande | mandate il 9/12, nella R38 a corsie |
| P-42 | I blocchi disegnati dall'app nel Markdown e nella bolla | .21a, .21b | media | gruppo 1 |
| P-43 | Il testo selezionabile nella bolla, e i link che si possono spegnere | .6b2 (e «Dalle app») | piccola | gruppo 1 |
| P-44 | I colori del codice e il blocco detto da TalkBack | .6b2 o .21a | piccola-media | gruppo 1 se c'è posto |
| P-45 | La domanda in cima e il seguito che si ferma a ogni risalita | .6b3 | piccola-media | gruppo 1 |
| P-46 | I chip contati per tipo, fuori dal codice | .6b3 | piccola | gruppo 1 |
| P-47 | I tag HTML semplici nel Markdown | .21a | piccola | gruppo 2 |
| P-48 | Un ripulitore HTML comune (nasce in PampAI) | .21b | media | gruppo 2 |
| P-49 | `FluidSvgImage` pubblico | .21b | piccola-media | gruppo 3, facoltativa |
| P-50 | Markdown → PDF e immagine | .21a | media | gruppo 2 |
| P-51 | Uno spazio in testa a `FluidMemoryPage`, «Sempre», le etichette | .20c | piccola | gruppo 2 |
| P-52 | ~~I ricordi per progetto~~ | — | — | non si chiede (DC-15) |
| P-53 | Le formule disegnate | .21a | grande | gruppo 3, solo se la prova va male |
| P-54 | La pagina viva: JavaScript acceso, nessuna rete, le prove obbligatorie | .21b | grande | gruppo 1 |
| P-55…P-57 | Il vetro del cassetto, la ricerca della barra, `FluidSidebarRow` con testo evidenziato | .6a (ritocchi) | piccole | mandate il 9/12 |
| P-60 | `[[…]]` tolto anche nel codice (difetto) | .6b2 | piccola | gruppo 1 |
| P-61 | La cassaforte dei ricordi nell'account | .14 | media | gruppo 3, con l'account |
| P-62 | I limiti rimasti dei servizi, e **il tipo del 429** (al minuto o del giorno), compreso quello di **Gemini** dai `details` (`quotaId`), che oggi non arriva all'app | .9, .6b1 (dove PampAI intanto usa una frase neutra per Gemini) | piccola | gruppo 3, facoltativa |
| P-63 | La bolla della domanda: Markdown leggero, compatta, forma `22/22/22/6` sul vetro | .6b1, .6b3 | piccola-media | gruppo 1 |
| P-64 | La cronologia e la provenienza dei ricordi | .20c | media | gruppo 2 |
| P-65 | La voce dal vivo | .26 | grande | gruppo 3 |

## 8. § 12 «Rischi» — si aggiungono

- **Aria che si riscrive da sola** (DC-9/10): è il meccanismo che negli esperimenti sugli agenti fa salire molto gli
  attacchi riusciti. Alessio lo sa e l'ha scelto; le cinture della .20a e della .20c rendono un cambio cattivo **visibile e
  reversibile**, non impossibile; da mail e messaggi di altri solo su richiesta (DC-18).
- **Le impostazioni dalla chat** (DC-8, DC-20): un testo ostile può spegnere la vibrazione o le conferme delle azioni
  fidate; la card dice «dopo aver letto…» e resta, e soldi, chiavi, cancellazioni e permessi chiedono un tocco.
- **Le pagine interattive** (DC-13): un difetto della WebView diventa più raggiungibile col JavaScript acceso; si
  accendono solo con le prove di rete di P-54 passate, si tiene aggiornata la WebView di sistema e si fallisce chiusi.
- **Il prompt che cresce**: da 1.106 gettoni a circa 1.800–2.100 con `soul.md` e i formati; la regola del +25% della .20a.
- **Le dipendenze nuove dall'engine**: P-42, P-54, P-64, P-65, P-61 bloccano .21a, .21b (interattive), .20c, .26 e la
  sincronizzazione della .14.
- **La batteria e l'aptica**: un tick per carattere su risposte lunghe; il tetto di 12 al secondo, il risparmio energetico
  dell'engine, «Riduci animazioni» (DC-1b) e l'interruttore.

## 9. § 13 «Cosa è cambiato» — si aggiunge in fondo

- **9/12, la chat moderna**: il piano «chat moderna» (`esplorazione/03-piano-chat-moderna.md`, due revisioni, poi la
  versione finale) e le decisioni di Alessio DC-1…DC-21 (§ 3.3). La .6 si divide in .6a (fatta), .6b1, .6b2, .6b3, .6c;
  nuove .20a, .20b, .20c, .21a, .21b, .25, .26; .7a, .7b, .8, .9, .12, .14, .15, .17 cresciute; la .7b anticipata; il § 6
  riscritto; le richieste P-42…P-54 e P-60…P-65, col gruppo 1 mandato insieme al brief della .6b1. Tre punti del piano
  «chat moderna» corretti dalle decisioni: da mail e messaggi di altri Aria impara solo su richiesta (DC-18); azioni sul
  telefono, azioni fidate e politica dei dati di OpenRouter si cambiano subito dalla chat (DC-20); un ricordo inutile Aria
  lo cancella da sola, con Annulla (DC-21). In più DC-1b (con «Riduci animazioni» il tick per carattere si spegne, e
  l'interruttore lo riaccende). L'interruttore «Vibrazione mentre scrive» nasce nelle Impostazioni di oggi già nella .6b1:
  non contraddice «in Impostazioni lo mostra la .9» del piano finale, che dice anche che gli interruttori nuovi si cambiano
  da lì finché non c'è la .20b. Il brief della .6b1 è stato corretto dopo la revisione di Opus
  (`revisioni/F6b1-brief-revisione-opus.md`): il taglio di «Rigenera» in `MessageSlot`, la chat nuova sugli stessi pezzi,
  12 tick al secondo come 84 ms, il riprovo di PampAI solo oltre le attese dell'engine, il tipo del 429 di Gemini in P-62.
- **9/12, la R38 «IA»**: la proposta unica P-31…P-41 (`richieste/proposta-r37-ia.md`) è nella R38 a corsie; la .5 aspetta
  P-36a (non più P-10); il lato PampAI di P-32, P-35 e P-40 è la nuova .27 (.27a, .27b, .27c).
