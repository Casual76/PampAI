# F12.pampai.6a · Collaudo visivo sul Galaxy Tab S9, giro 3

- **Dispositivo:** Galaxy Tab S9, 1600×2560, densità 340 (circa 2,1 px per dp), Android 17, tema chiaro, italiano.
- **Catture:** `D:\pampai-build\f12-6a\qa-screens-giro3\` — 01–08 debug `cd14fa1` (codice di `b4cc4a3`), 09–10 variante `prova` con R8.
- **Riferimenti:** il verbale del giro precedente `revisioni/F6a-qa-tabs9-visivo.md`, il copione `qa/copione-tabs9-giro3.md` e i §§ 5–7 di `F6a-report.md`.
- **Metodo:** ho guardato solo le immagini. Il contrasto è stimato a occhio dai colori, non misurato. Le misure in dp sono calcolate dai pixel.
- **Gravità:** **bloccante** = rompe la .6a o all'utente sembra rotta; **da correggere** = si vede ma non rompe nulla; **nota** = dettaglio piccolo.

---

## 01 · Cassetto aperto

**Cosa si vede.** Il cassetto è uguale a quello del giro precedente. In alto ci sono «Nuova chat» e «Cerca nelle conversazioni». Poi vengono la sezione «ARIA» con i cinque collegamenti, «FISSATE», «OGGI» e «IERI» con una conversazione ciascuna, «Elimina tutte le conversazioni» e, in fondo, «Impostazioni».

**Cosa va bene.**
- **«Nuova chat» adesso è allineata.** Il riquadro lilla del «+» occupa la stessa colonna delle icone di «Dalle app», «Cosa ricordo di te», «Promemoria», «Il tuo profilo», «Consumi», «Elimina tutte» e «Impostazioni» (bordo sinistro a circa 70 px nella cattura). Il testo «Nuova chat» parte nello stesso punto di «Dalle app» e delle altre righe. Il campo di ricerca è sullo stesso filo e i titoli delle conversazioni partono dal bordo delle icone. Il difetto di 12 dp del giro precedente è sparito.
- Larghezza, angoli, oscuramento e ordine delle sezioni sono uguali al giro precedente.

**Difetti.**
- **da correggere (dell'engine, già noto)** — Sul bordo destro del cassetto la Perla si vede ancora per metà, come un disco lilla tagliato netto, e la «ria» di «Aria» resta leggibile. Dentro il cassetto, all'altezza di «OGGI», si vedono sfocati i suggerimenti. Il § 5.4 del report lo affida all'engine: in PampAI non è cambiato nulla, come previsto. Non copre testi del cassetto.

## 02 · Ricerca «torat» con l'evidenza

**Cosa si vede.** Il campo contiene «torat» con la «X» rotonda a destra. Sotto ci sono la sezione «ARIA» e i collegamenti. Poi viene il titolo «Ricetta della torta di mele» e, rientrato, l'estratto «...Come si fa la **torta** di mele della nonna?...». La tastiera copre la parte bassa.

**Cosa va bene.**
- **La parola è evidenziata:** «torta» è in semigrassetto e con l'inchiostro pieno, mentre il resto dell'estratto è normale. Il refuso «torat» trova la parola giusta, e la parola giusta è quella evidenziata.
- **Il titolo è una riga vera.** «Ricetta della torta di mele» è nero, ha la stessa misura e lo stesso carattere dei titoli delle conversazioni in 01, e parte dallo stesso bordo. Non è più l'etichetta grigia piccola e spaziata del giro precedente, e sembra toccabile. La 03 conferma che il tocco apre la conversazione.
- **La gerarchia adesso è giusta.** Il titolo è grande, mentre l'estratto è più piccolo e rientrato di circa 15 dp, come un livello sotto.
- **L'estratto ha un buon contrasto.** Il testo è quasi nero, con lo stesso inchiostro del titolo, sul vetro chiaro: stimo più di 12:1. Il grigio pallido stimato 2,2:1 non c'è più.
- «FISSATE», «OGGI», «IERI» ed «Elimina tutte» spariscono durante la ricerca: è corretto.

**Difetti.**
- **da correggere (già noto, non toccato di proposito)** — Durante la ricerca restano i cinque collegamenti sopra i risultati. Sul tablet si vede tutto, ma su un telefono il risultato finirebbe vicino alla tastiera.
- **da correggere (dell'engine, già noto)** — La Perla è ancora tagliata sul bordo destro del cassetto e i suggerimenti si leggono sfocati, come in 01.
- **nota** — Fra il titolo e il suo estratto c'è parecchio spazio (circa 50 dp da una riga di testo all'altra), più di quanto separa il titolo dall'ultimo collegamento. Con un solo risultato non crea problemi. Con più conversazioni trovate l'estratto potrebbe sembrare staccato dal suo titolo e attaccato a quello successivo: va controllato con due o più risultati.
- **nota** — L'estratto ha i «...» sia all'inizio sia alla fine, anche se la frase è intera («Come si fa la torta di mele della nonna?»). Sembra tagliata anche quando non lo è.
- **nota** — Il titolo non ha l'evidenza, come dichiarato nel § 5.1 del report (`FluidSidebarRow` accetta solo testo semplice). Qui non pesa perché «torta» è nell'estratto, ma con «fisica» la parola trovata starebbe solo nel titolo e non sarebbe evidenziata da nessuna parte.

## 03 · Il titolo apre la conversazione

**Cosa si vede.** La conversazione «Ricetta della torta di mele»: la bolla lilla «Come si fa la torta di mele della nonna?» con la matita, e la risposta «Servono mele renette, farina, burro e cannella.» con le icone copia, condividi e rigenera.

**Cosa va bene.** Toccando il titolo si apre la conversazione giusta, con il titolo giusto in alto, e il cassetto si chiude del tutto. Il difetto funzionale del giro precedente (il titolo non apriva) è risolto.

**Difetti.** Nessuno della .6a. I difetti della pagina della chat (G1–G6) non sono cambiati: vedi la sezione finale.

## 04 · «Dalle app», ricerca «Pescia» con la tastiera su

**Cosa si vede.** Una barra di ricerca a tutta larghezza (lente, «Pescia», «ⓧ» grigia, «X» nera). Sotto ci sono il titolo «Dalle app», «2 risposte da 2 app.», «1 risultato» e una card. La card ha in testa l'icona a griglia e «**App di prova**», poi la data «10/12/26 11:53», «Completata», «Riassumi la nota sul mercato di **Pescia**», «Il mercato dei fiori di **Pescia** apre alle sei.» ed «Elimina».

**Cosa va bene.**
- **L'app nella card c'è:** icona e nome in testa alla card, in grassetto, ben leggibili.
- **«Pescia» è evidenziata** sia nella domanda sia nella risposta, in semigrassetto. La domanda perde il suo grassetto, quindi l'evidenza si vede bene.
- I filtri per app (chip) spariscono durante la ricerca: è giusto, perché la ricerca vale su tutte le app.

**Difetti.**
- **da correggere (già noto, non toccato di proposito)** — Restano due «X» affiancate nella barra: la «ⓧ» grigia cancella il testo, la «X» nera chiude la ricerca (G8).
- **nota (nuova)** — L'icona dell'app nella card trovata è una griglia nera senza riquadro. Nella pagina intera (05) la stessa app ha la griglia dentro un riquadro grigio arrotondato. Sono due disegni della stessa icona. Con le app vere l'icona sarà quella dell'app; qui si vede il disegno di ripiego perché le app di prova non sono installate.
- **nota (nuova)** — Cercando, la domanda perde il grassetto e diventa uguale alla risposta: stessa misura, stesso peso, stesso colore. Nella card trovata non si distingue più a colpo d'occhio la domanda dalla risposta. Si potrebbe dare alla risposta il colore secondario, oppure lasciare la domanda un po' più grande.
- **nota (già nota)** — La barra di ricerca è quasi attaccata al titolo «Dalle app» (circa 10 dp). Fra il testo e «Elimina» la card lascia molto spazio vuoto.

## 05 · Dopo la X con la tastiera su: pagina intera

**Cosa si vede.** La barra torna normale: indietro, una pillola con il filtro e il cestino rosso, la lente. Sotto ci sono «Dalle app», «2 risposte da 2 app.», i chip «Tutte (2)», «App di prova (1)» e «Altra app (1)». Poi vengono **due gruppi**: l'intestazione «App di prova · 1 voce salvata · Togli app» con la card di Pescia, e l'intestazione «Altra app · 1 voce salvata · Togli app» con la card «Orari del treno per Pistoia».

**Cosa va bene.**
- **Il bloccante del giro precedente è risolto.** Dopo la X la pagina torna intera, senza «1 risultato», con i due gruppi e i chip.
- Le card tornano al loro aspetto normale (domanda in grassetto, nessuna evidenza, nessuna riga dell'app dentro la card).
- Margini, angoli e allineamenti sono coerenti. Le intestazioni dei gruppi e le card hanno lo stesso bordo sinistro e destro.

**Difetti.**
- **nota (non della .6a)** — Il chip scelto «Tutte (2)» ha il testo scuro su un viola pieno abbastanza carico: stimo circa 3,5–4:1, sotto 4,5:1. Era già così, ma nel giro precedente la pagina era rimasta filtrata e non si vedeva.
- **nota (già nota, G9)** — «Elimina» e «Togli app» sono viola, mentre il cestino in alto è rosso.

## 06 · Invio su «Pistoia»: card «Risultati per «Pistoia»»

**Cosa si vede.** Il campo si è chiuso e la barra mostra la lente. Sotto il titolo e il sottotitolo c'è una card di vetro con «**Risultati per «Pistoia»**», sotto «1 risultato» in grigio e a destra il tasto lilla «Mostra tutto». Sotto ancora c'è la card trovata, con la griglia e «Altra app» in testa, «09/12/26 08:06», «Orari del treno per **Pistoia**», «Il primo treno parte alle sette.» ed «Elimina».

**Cosa va bene.**
- La card del riepilogo si legge bene. Il titolo è nero e in grassetto, e le virgolette basse «…» sono giuste per l'italiano. «1 risultato» è grigio scuro sul vetro chiaro, circa 5:1.
- **«Mostra tutto» è chiaro:** è una pillola lilla con il testo nero (circa 12:1), centrata in verticale nella card, con il bordo destro allineato a «Completata» della card sotto. Si capisce che è un tasto e che cosa fa.
- Il testo della card del riepilogo parte dallo stesso bordo del contenuto della card sotto. Le due card hanno gli stessi margini.
- La card trovata dice l'app giusta, «Altra app», diversa da quella di 04: ogni card mostra la sua app.
- «Pistoia» è evidenziata nella domanda. La risposta non contiene la parola e resta normale: è corretto.

**Difetti.**
- **nota (nuova)** — Passando dal campo aperto (04 e 08a: «1 risultato» come testo semplice, a circa 355 px) al campo chiuso (06 e 08: card del riepilogo), la card trovata scende di circa 120 px. Il salto è piccolo e voluto, ma si nota.
- **nota (nuova)** — La card del riepilogo ha lo stesso vetro e lo stesso bordo delle card dei risultati, quindi a prima vista sembra un risultato anch'essa. Un fondo leggermente diverso (tinta, o niente bordo) la separerebbe meglio. Non è necessario.

## 07 · Dopo «Mostra tutto»: pagina intera

**Cosa si vede.** Identica alla 05: chip, due gruppi, due card.

**Cosa va bene.** «Mostra tutto» riporta la pagina intera con i due gruppi «App di prova» e «Altra app». La card del riepilogo sparisce e non resta nessun filtro.

**Difetti.** Gli stessi della 05 (note).

## 08a · Ricerca «treno» con la tastiera su

**Cosa si vede.** Campo aperto con «treno», «1 risultato» e la card con «Altra app» in testa: «Orari del **treno** per Pistoia» e «Il primo **treno** parte alle sette.».

**Cosa va bene.** La parola è evidenziata sia nella domanda sia nella risposta, e la card dice da quale app arriva.

**Difetti.** Le due «X» (G8), come in 04.

## 08 · Tastiera giù: i risultati restano

**Cosa si vede.** Il campo si è chiuso. C'è la card «**Risultati per «treno»**», «1 risultato», «Mostra tutto», e sotto la card trovata con le due evidenze.

**Cosa va bene.** Con la tastiera abbassata i risultati restano, con la stessa card del riepilogo della 06. Impaginazione, contrasti e allineamenti sono uguali alla 06.

**Difetti.** Gli stessi della 06 (note).

## 09 · Variante `prova` (R8): il titolo apre «Compiti di fisica»

**Cosa si vede.** La conversazione «Compiti di fisica»: la bolla «Spiegami il moto parabolico» con la matita, la risposta «La traiettoria di un proiettile è una parabola.» e le tre icone.

**Cosa va bene.** Toccando il titolo nella variante R8 si apre la conversazione giusta. Impaginazione, caratteri, colori e icone sono identici alla debug (03).

**Difetti.**
- **nota (limite della prova)** — La cattura mostra la conversazione già aperta, non il cassetto. Per questo nella variante R8 non posso confermare a occhio l'allineamento di «Nuova chat» né l'evidenza nel cassetto: lo confermo solo nella debug (01, 02). Non c'è motivo di pensare che R8 lo cambi, perché è solo impaginazione.

## 10 · Variante `prova` (R8): X con la tastiera su, pagina intera

**Cosa si vede.** Identica alla 05 e alla 07: chip, due gruppi, due card.

**Cosa va bene.** È **identica alla debug** per impaginazione, colori, icone e caratteri. Nessuna icona manca e nessun testo è sostituito da un identificativo. La X con la tastiera su riporta la pagina intera anche con R8.

**Difetti.** Gli stessi della 05 (note).

---

## Esito dei punti da verificare

| # | Punto | Esito | Prova |
|---|-------|-------|-------|
| 1 | «Nuova chat» allineata | **OK** (debug); con R8 **non visibile** | 01, 02: il riquadro del «+» e il testo stanno sulla stessa colonna di «Dalle app» e delle altre righe. La 09 mostra la chat aperta, non il cassetto. |
| 2 | Parola cercata evidenziata | **OK** | 02: «**torta**» nell'estratto (dal refuso «torat»). 04: «**Pescia**» nella domanda e nella risposta. Anche 06 («Pistoia») e 08a/08 («treno»). Nel titolo del cassetto non c'è evidenza, come dichiarato. |
| 3 | Titolo dei risultati come riga vera | **OK** | 02: titolo nero, misura e bordo uguali alle righe delle conversazioni; l'estratto è più piccolo e rientrato. 03: il tocco apre la conversazione giusta. |
| 4 | App nelle card trovate | **OK** | 04: griglia e «App di prova». 06: griglia e «Altra app». Ogni card mostra la sua app. Nota sul disegno dell'icona diverso dall'intestazione del gruppo. |
| 5 | Card «Risultati per «…»» con «Mostra tutto» | **OK** | 06, 08: titolo nero in grassetto, «1 risultato» circa 5:1, tasto lilla con testo nero circa 12:1, allineato al bordo del contenuto delle card sotto. |
| 6 | Pagina intera dopo la X e dopo «Mostra tutto» | **OK** | 05, 07 (e 10 con R8): chip e due gruppi, «App di prova» e «Altra app». Il bloccante del giro precedente è risolto. |
| 7 | Contrasto dell'estratto nel cassetto | **OK** | 02: inchiostro pieno quasi nero sul vetro chiaro, stimato più di 12:1 (prima circa 2,2:1). |
| 8 | R8 uguale alla debug | **OK** | 09 è uguale alla 03 e 10 è uguale alla 05/07, pixel per pixel a occhio. |
| 9 | Difetti nuovi dalle correzioni | **Solo note** | Icona dell'app nella card trovata disegnata diversamente da quella del gruppo; domanda e risposta uguali nella card trovata; salto di circa 120 px fra campo aperto e card del riepilogo; card del riepilogo uguale alle card dei risultati; spazio largo fra titolo ed estratto nel cassetto. Nessun bloccante e niente da correggere. |

---

## Difetti visivi in tutta l'app

Rispetto al verbale precedente: il bloccante della 08 è **risolto**, così come i punti 2, 3, 5 e 8 dei «da correggere». G10 è **chiarito**: la data «10/12/26 11:53» viene dai dati di prova (`atMillis=1796900005000` = 10/12 alle 11:53 ora italiana), e «09/12/26 08:06» coincide esattamente con `1796800005000`. Il formato e il fuso orario sono giusti.

| # | Dove | Difetto | Gravità | Sottofase |
|---|------|---------|---------|-----------|
| G1 | Chat aperta (03, 09) | La barra in alto ha un menu e un «+» piatti, mentre «Dalle app» ha i pulsanti rotondi di vetro. | da correggere | .6b |
| G2 | Chat aperta (03, 09) | Le bolle dell'utente non hanno la forma `22/22/22/6`, e la matita grigia è staccata dalla bolla. | da correggere | .6b |
| G3 | Chat aperta (03, 09) | La risposta di Aria è testo nudo, senza un segno di chi parla. | nota | .6b |
| G4 | Chat aperta (03, 09) | Le icone copia, condividi e rigenera sono grigie chiare e molto distanziate, circa 3:1. | nota | .6b |
| G5 | Chat (03, 09) | Il testo d'esempio «Chiedi ad Aria…» è circa 3:1. | da correggere | .6c |
| G6 | Chat (03, 09) | La pillola «Aggiungi una chiave» occupa una riga intera sopra il campo anche in una conversazione aperta. | nota | .6c |
| G7 | Chat e «Dalle app» | I fondi delle due pagine sono diversi (quasi bianco e lilla carico). | nota | .6b |
| G8 | Ricerca del cassetto e di «Dalle app» (02, 04, 08a) | Ci sono due campi di ricerca disegnati in modo diverso; in «Dalle app» due «X» affiancate. Non toccato di proposito. | da correggere | .6a (se si riprende) oppure .6c |
| G9 | «Dalle app» (05, 06, 07) | «Elimina» e «Togli app» sono viola, il cestino in alto è rosso. | nota | rifinitura «Dalle app» |
| G11 | Cassetto (01, 02) | Il vetro lascia vedere la Perla tagliata netta sul bordo destro e i suggerimenti sfocati. Richiesta già fatta all'engine (§ 5 del report). | da correggere | engine (`FluidDrawer`), poi verifica in .6a/.6b |
| G12 | Cassetto in ricerca (02) | I cinque collegamenti restano sopra i risultati. Non toccato di proposito. | da correggere | .6a (se si riprende) oppure .9 |
| G13 | «Dalle app» (05, 07, 10) | Il chip scelto «Tutte (2)» ha il testo scuro su viola carico, circa 3,5–4:1. | nota | rifinitura «Dalle app» / engine (chip) |
| G14 | «Dalle app», card trovata (04, 06) | L'icona di ripiego dell'app è una griglia nera senza riquadro, mentre nell'intestazione del gruppo sta dentro un riquadro grigio. | nota | rifinitura «Dalle app» |
| G15 | «Dalle app», card trovata (04, 06, 08) | Cercando, domanda e risposta hanno lo stesso peso e lo stesso colore. | nota | rifinitura «Dalle app» |
| G16 | Cassetto in ricerca (02) | C'è molto spazio fra il titolo e il suo estratto; ci sono «...» anche sulle frasi intere; con «fisica» la parola sta solo nel titolo, che non ha l'evidenza. | nota | .6a (se si riprende) oppure engine (`FluidSidebarRow` con testo annotato) |

Non ho trovato testi in inglese nell'app (il «IT • EN» è la tastiera Samsung), né testi sovrapposti o tagliati per errore.

---

## Verdetto: **PULITO**

Nessun bloccante della .6a. Le correzioni dopo il giro precedente si vedono tutte sul tablet:
- «Nuova chat» è allineata;
- la parola cercata è evidenziata nel cassetto e in «Dalle app»;
- il titolo dei risultati è una riga vera e apre la conversazione;
- ogni card trovata dice la sua app;
- la card «Risultati per «…»» con «Mostra tutto» è chiara;
- la X con la tastiera su, Invio, la tastiera giù e «Mostra tutto» danno ciascuno il risultato atteso;
- l'estratto ha il contrasto pieno;
- la variante R8 è identica alla debug.

Restano solo:
- i «da correggere» già noti e lasciati di proposito (G8 due «X», G12 collegamenti in ricerca);
- il vetro del cassetto, affidato all'engine (G11);
- le note nuove G13–G16, nessuna delle quali ferma la .6a.
