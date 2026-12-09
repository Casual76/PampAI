# F12.pampai.6a · Collaudo visivo sul Galaxy Tab S9

- **Dispositivo:** Galaxy Tab S9, 1600×2560, densità 340 (circa 2,1 px per dp), Android 17, tema chiaro, italiano.
- **Catture:** `D:\pampai-build\f12-6a\qa-screens\01…10` (01–08 debug, 09–10 variante `prova` con R8).
- **Riferimento:** `docs/piano-4.0/F6a-brief.md` §1–§3.
- **Metodo:** ho guardato solo le immagini. Il contrasto è stimato a occhio dai colori, non misurato con uno strumento. Le misure in dp sono calcolate dai pixel della cattura.
- **Gravità:** **bloccante** = rompe la .6a o all'utente sembra rotta; **da correggere** = si vede ma non rompe nulla; **nota** = dettaglio piccolo.

---

## 01 · Chat vuota con la Perla

**Cosa si vede.** Pagina vuota: menu in alto a sinistra, Perla di Aria al centro, sotto il titolo «Aria», il saluto «Che si fa nel pomeriggio?» e tre suggerimenti («Aiutami con i compiti», «Timer di 25 minuti», «Che tempo fa domani?»). In basso la pillola «Aggiungi una chiave» e il campo «Chiedi ad Aria…» con «Configura un modello».

**Cosa va bene.**
- La Perla c'è, è disegnata bene (sfera viola-azzurra con riflesso e satellite piccolo), non è tagliata ed è centrata sopra il titolo. Misura circa 58 dp: è la misura grande.
- Fra la 01 e la 03 il satellite è in un punto leggermente diverso: la Perla si muove, quindi è animata. È l'unica Perla della pagina.
- Il nome «Aria» è coerente: titolo, campo «Chiedi ad Aria…».
- Tutti i testi sono in italiano. Il saluto grigio sul fondo chiaro sta intorno a 4,5:1, al limite ma accettabile.

**Difetti.**
- **nota** — Il testo d'esempio «Chiedi ad Aria…» è grigio chiaro sul vetro del campo, stimato circa 3:1. Il campo è della .6c.
- **nota** — Fra i suggerimenti e il campo resta molto spazio vuoto: il blocco centrale sta un po' sopra la metà. Sul tablet va bene così, lo segno solo.

## 02 · Cassetto aperto sul tablet

**Cosa si vede.** Il cassetto si apre da sinistra. In alto ci sono «Nuova chat» e il campo «Cerca nelle conversazioni». Poi vengono la sezione «ARIA» (Dalle app, Cosa ricordo di te, Promemoria, Il tuo profilo, Consumi) e le sezioni «FISSATE» (Gita a Lucca in bicicletta), «OGGI» (Ricetta della torta di mele) e «IERI» (Compiti di fisica). Sotto c'è «Elimina tutte le conversazioni»; in fondo, dopo una riga divisoria, «Impostazioni». Il resto dello schermo è oscurato e sfocato.

**Cosa va bene.**
- È un **cassetto sopra il contenuto**, non un pannello fisso accanto: il fondo è oscurato e sfocato, e il cassetto ha angoli arrotondati e un margine dai bordi.
- La larghezza è di circa 764 px, cioè **360 dp**: coincide con `min(86%, 360dp)`.
- Le sezioni seguono l'ordine giusto: collegamenti, fissate, per data. Le righe dei collegamenti hanno icone viola coerenti, su riquadri lilla della stessa forma.
- I «…» delle azioni sono allineati a destra su tutte le conversazioni, e «Impostazioni» è ancorata in fondo.
- Le etichette di sezione (grigio scuro, maiuscolo piccolo) sono leggibili, circa 5:1.

**Difetti.**
- **da correggere** — **«Nuova chat» non è allineata alle altre righe.** La sua icona parte circa 12 dp più a destra di quelle di «Dalle app», «Cosa ricordo di te» e delle altre, e lo stesso vale per il testo. Il campo di ricerca invece è allineato alle icone. Sembra un componente diverso con un margine suo.
- **da correggere** — **Il vetro del cassetto lascia vedere troppo la pagina sotto.** Sul bordo destro del cassetto la Perla si vede per metà, come un disco lilla pallido tagliato netto dal bordo, e la «A» di «Aria» si vede sbiadita. A metà altezza, dentro il cassetto, si leggono sfocati i suggerimenti («Aiutami con i compiti…») vicino a «OGGI». Non copre testi del cassetto, ma il taglio netto della Perla sembra un errore di disegno. Va aumentata l'opacità del vetro del cassetto, oppure va usato un fondo campionato senza la pagina.
- **nota** — La sezione dei collegamenti si chiama «ARIA». Va bene, ma può confondersi con il nome dell'assistente. Un'alternativa è «Strumenti» oppure nessuna etichetta.
- **nota** — «Elimina tutte le conversazioni» ha l'icona rossa ma il testo nero, e sta subito sotto la cronologia, staccata solo da uno spazio. Si potrebbe mettere il testo in rosso o spostare la riga più in basso, vicino a «Impostazioni».
- **nota** — Lo spazio verticale tra le righe dei collegamenti (circa 100 px) è più piccolo di quello tra le conversazioni (circa 190 px, contando l'intestazione di sezione). Va bene, ma il ritmo cambia molto a metà cassetto.

## 03 · Cassetto chiuso con Indietro

**Cosa si vede.** La pagina vuota torna identica alla 01.

**Cosa va bene.** Nessun resto del cassetto, nessuna ombra o scrim rimasti, nessun pannello fisso. La Perla è ancora intera e animata (satellite spostato rispetto alla 01).

**Difetti.** Nessuno.

## 04 · Ricerca con 2 caratteri («lu»)

**Cosa si vede.** Il campo contiene «lu», con un bottone rotondo «X» a destra. Sotto restano la sezione «ARIA» e i collegamenti. Poi compare un'intestazione piccola e grigia «Gita a Lucca in bicicletta» con il numero «2», seguita da due estratti: «…Circa quattro ore lungo la ciclabile …» e «…Quanto ci vuole da Firenze a Lucca…». La tastiera copre la parte bassa.

**Cosa va bene.**
- La ricerca funziona già con 2 caratteri, e i risultati sono raggruppati per conversazione con il conteggio.
- Al posto di «FISSATE», «OGGI» e «IERI» ci sono solo i risultati, e «Elimina tutte» sparisce: corretto.

**Difetti.**
- **da correggere** — **Gli estratti non sono evidenziati.** «lu» in «lungo» e in «Lucca» ha lo stesso peso e lo stesso colore del resto del testo. Il brief chiede estratti con il termine trovato in evidenza.
- **da correggere** — **La gerarchia è al contrario.** Il titolo della conversazione è un'etichetta piccola, grigia e spaziata, proprio come le intestazioni di sezione, mentre gli estratti sono grandi e neri. Il titolo non sembra toccabile, e infatti toccarlo non apre la conversazione: è il difetto funzionale già trovato, e qui si vede che anche il disegno lo nasconde. Il titolo va trattato come una riga (`FluidSidebarRow` o `FluidSearchResultRow`) con gli estratti sotto, più piccoli.
- **da correggere** — **Durante la ricerca restano i cinque collegamenti** (sezione «ARIA»), che spingono i risultati a metà del cassetto. Sul tablet si vedono ancora, ma su un telefono con la tastiera aperta i risultati rischiano di finire sotto la tastiera. Durante la ricerca i collegamenti andrebbero nascosti, o almeno messi dopo i risultati.
- **nota** — La ricerca del cassetto ha uno stile diverso da quella di «Dalle app» (07). Qui la pillola non ha la lente e la «X» è un cerchio a parte; lì la lente è dentro e ci sono due «X». Sarebbe meglio usare lo stesso componente in tutti e due i posti.
- **nota** — Il primo estratto finisce con «ciclabile …», con uno spazio prima dei puntini; il secondo con «Lucca…», senza spazio. Il taglio non è uniforme.

## 05 · Ricerca con un refuso («torat»)

**Cosa si vede.** Il campo contiene «torat». Sotto i collegamenti compare «Ricetta della torta di mele» con l'estratto «…Come si fa la torta di mele della no…».

**Cosa va bene.** Il refuso viene tollerato e trova «torta», come chiede il brief.

**Difetti.**
- **da correggere** — Come nella 04, «torta» non è evidenziata nell'estratto, e il titolo è un'etichetta grigia piccola che non sembra toccabile.
- **nota** — Con un solo risultato il conteggio a destra del titolo sparisce (nella 04 c'era «2»). Se è voluto va bene; altrimenti va reso coerente.
- **nota** — L'estratto è tagliato a metà parola («della no…»). Si legge, ma con due righe si capirebbe meglio.

## 06 · Apertura di un risultato

**Cosa si vede.** Si apre la conversazione «Ricetta della torta di mele». A destra c'è la bolla lilla «Come si fa la torta di mele della nonna?» con la matita accanto, poi la risposta «Servono mele renette, farina, burro e cannella.» con le icone copia, condividi e rigenera.

**Cosa va bene.**
- Si apre la conversazione giusta, con il titolo giusto in alto.
- Nessuna Perla animata nei messaggi chiusi: rispetta la regola «al massimo una animata».
- Il cassetto si è chiuso del tutto.

**Difetti.**
- **nota** — Non si capisce quale messaggio ha trovato la ricerca: manca un lampeggio o un'evidenza sul messaggio. Qui la conversazione è corta, quindi non pesa, ma in una conversazione lunga servirebbe. Può andare con la .6b.
- Per il resto della pagina (bolle, icone, barra in alto) vedi «Difetti visivi in tutta l'app»: è materia della .6b.

## 07 · «Dalle app» con la ricerca aperta («Pescia»)

**Cosa si vede.** In alto c'è la barra di ricerca a tutta larghezza: lente, «Pescia», una «ⓧ» grigia piena e una «X» nera. Sotto ci sono il titolo grande «Dalle app», «1 risposta da 1 app.», «1 risultato» e una scheda. La scheda contiene la data «10/12/26 11:53», «Completata», il titolo «Riassumi la nota sul mercato di Pescia», il testo «Il mercato dei fiori di Pescia apre alle sei.» e «Elimina».

**Cosa va bene.** La ricerca trova la voce giusta, il conteggio «1 risultato» è chiaro e la scheda ha angoli e bordo coerenti con le altre del vetro.

**Difetti.**
- **da correggere** — **Due «X» una accanto all'altra:** la «ⓧ» grigia cancella il testo, la «X» nera chiude la ricerca. Sembrano la stessa cosa e confondono. Ne basta una, oppure la seconda va resa con un testo («Chiudi») o con una freccia indietro.
- **da correggere** — **«Pescia» non è evidenziata** né nel titolo né nel testo della scheda.
- **da correggere** — **Nella scheda filtrata manca il nome dell'app:** sparisce l'intestazione del gruppo («App di prova») e non si sa da quale app arriva la risposta. Questo è collegato al difetto funzionale della 08.
- **nota** — La barra di ricerca è quasi attaccata al titolo «Dalle app»: restano circa 10 dp, contro i 20 o più della pagina normale.
- **nota** — La data della scheda è **10/12/26**, mentre il tablet segna **mer 9 dic**: è una data nel futuro. Probabilmente dipende dai dati di prova inseriti a mano. Se invece arriva dall'app, è un errore di fuso orario o di formato. Va controllata.
- **nota** — Sotto il testo, la scheda lascia un grande spazio vuoto prima di «Elimina». Inoltre «Elimina» è viola, mentre il cestino della barra (08) è rosso: l'azione distruttiva ha due colori diversi.

## 08 · «Dalle app» dopo aver chiuso la ricerca

**Cosa si vede.** La barra torna normale: indietro a sinistra; a destra una pillola con il filtro e il cestino rosso, più un cerchio con la lente. La pagina però mostra **ancora «1 risultato»** e la sola scheda di Pescia. Il gruppo «App di prova» è sparito.

**Cosa va bene.** Barra, pulsanti rotondi e titolo grande sono ordinati e allineati, con margini coerenti.

**Difetti.**
- **bloccante (difetto funzionale già noto, confermato qui)** — Senza la ricerca attiva, la pagina resta filtrata: c'è ancora «1 risultato» e manca il gruppo «App di prova». All'utente sembra che le altre voci siano sparite.
- **nota** — «1 risposta da 1 app.» e «1 risultato» sono grigi sul fondo lilla più carico in alto pagina: stimo circa 4,3:1, appena sotto 4,5:1.

## 09 · Variante `prova` (R8): cassetto con la ricerca «fisica»

**Cosa si vede.** Il cassetto è uguale alla 04: «Nuova chat», il campo con «fisica», la sezione «ARIA» con i cinque collegamenti, poi «Compiti di fisica» con l'estratto «…La traiettoria di un proiettile è una p…».

**Cosa va bene.**
- È **identica alla debug** per larghezza, margini, icone, caratteri, colori, angoli e oscuramento. Non vedo differenze dovute a R8: nessuna icona mancante, nessun testo sostituito da un identificativo, nessun carattere diverso.
- La Perla sotto il cassetto c'è ed è disegnata (sfocata dallo scrim).

**Difetti.**
- Gli stessi della 04 e della 05: nessuna evidenza, titolo come etichetta grigia, collegamenti che restano durante la ricerca, «Nuova chat» disallineata, Perla tagliata dal bordo del cassetto. Qui il termine cercato è nel titolo e non nell'estratto, quindi l'estratto mostra la risposta e non si vede dove sta «fisica».
- **nota** — Il saluto sotto il cassetto è diverso da quello della 01 («…ato. Dimmi pure.»): i saluti cambiano, è normale.

## 10 · Variante `prova` (R8): risultato aperto

**Cosa si vede.** La conversazione «Compiti di fisica»: bolla «Spiegami il moto parabolico», risposta «La traiettoria di un proiettile è una parabola.» con le tre icone.

**Cosa va bene.** È **identica alla 06** come impaginazione, colori e icone. R8 non ha rotto niente di visibile. La conversazione aperta è quella giusta.

**Difetti.** Gli stessi della 06 (vedi la sezione seguente).

---

## Difetti visivi in tutta l'app

Qui raccolgo anche i difetti che non sono della .6a, con la sottofase in cui andrebbero corretti.

| # | Dove | Difetto | Gravità | Sottofase |
|---|------|---------|---------|-----------|
| G1 | Chat aperta (06, 10) | La barra in alto ha un menu e un «+» piatti, mentre «Dalle app» (08) ha i pulsanti rotondi di vetro: due stili di barra nella stessa app. | da correggere | .6b (`ChatRoute` su `FluidScreen`) |
| G2 | Chat aperta (06, 10) | Le bolle dell'utente sono pillole lilla senza la forma `22/22/22/6`. La matita grigia sta staccata a sinistra della bolla e sembra un'icona orfana. | da correggere | .6b (bolle) |
| G3 | Chat aperta (06, 10) | La risposta di Aria è testo nudo, senza intestazione né nome «Aria» sopra. Va bene per un messaggio chiuso, ma manca un segno di chi parla. | nota | .6b (intestazione, riga di stato) |
| G4 | Chat aperta (06, 10) | Le icone copia, condividi e rigenera sono grigie chiare senza etichetta, molto distanziate, con contrasto al limite per le icone (circa 3:1). | nota | .6b |
| G5 | Tutte le chat (01, 03, 06, 10) | Il testo d'esempio «Chiedi ad Aria…» è circa 3:1, sotto 4,5:1. | da correggere | .6c (campo) |
| G6 | Tutte le chat (01, 06, 10) | La pillola «Aggiungi una chiave» resta sopra il campo anche dentro una conversazione già aperta e occupa una riga intera. Valutare se va spostata dentro il campo («Configura un modello» dice già la stessa cosa). | nota | .6c |
| G7 | Chat e «Dalle app» | I fondi sono diversi: la chat è quasi bianca con un velo lilla, «Dalle app» ha un lilla più carico in alto. Non è sbagliato, ma le due pagine sembrano di due app diverse. | nota | .6b |
| G8 | Ricerca cassetto e «Dalle app» (04, 07) | Ci sono due campi di ricerca disegnati in modo diverso (lente sì o no, una o due «X»). | da correggere | .6a (se si sistema ora) oppure .6c |
| G9 | «Dalle app» (07, 08) | «Elimina» nella scheda è viola, il cestino in alto è rosso: l'azione distruttiva non ha un colore unico. | nota | rifinitura «Dalle app» (non è della .6a) |
| G10 | «Dalle app» (07, 08) | La data è in formato numerico «10/12/26» mentre il cassetto usa «Oggi/Ieri»; e qui la data è nel futuro rispetto al dispositivo. | nota | da controllare (dati di prova o fuso orario) |

Non ho trovato testi in inglese nell'app (il «IT • EN» in basso è la tastiera Samsung). Non ho visto testi sovrapposti né tagliati in modo sbagliato, a parte gli estratti, che sono tagliati di proposito.

---

## Verdetto: **DA CORREGGERE**

Puramente sul disegno, la .6a funziona. La Perla c'è, è animata e non è tagliata nella pagina vuota. Il cassetto sul tablet sta sopra il contenuto, con il fondo oscurato e la larghezza giusta (360 dp). Le sezioni sono nell'ordine giusto. La variante `prova` con R8 è identica alla debug. Restano però:

**Bloccanti della .6a**
1. **08** — «Dalle app» resta filtrata dopo aver chiuso la ricerca: c'è ancora «1 risultato» e manca il gruppo «App di prova». È il difetto funzionale già noto; nelle catture si vede chiaramente.

**Da correggere (.6a)**
2. **04, 05, 07, 09** — Il termine cercato non è mai evidenziato, né negli estratti del cassetto né nelle schede di «Dalle app».
3. **04, 05, 09** — Nei risultati del cassetto il titolo della conversazione è un'etichetta grigia piccola, come un'intestazione di sezione: non sembra toccabile (e infatti non apre la conversazione, difetto già noto) e conta meno dell'estratto.
4. **04, 05, 09** — Durante la ricerca restano i cinque collegamenti sopra i risultati; sul telefono i risultati rischiano di finire sotto la tastiera.
5. **02, 04, 09** — «Nuova chat» è spostata di circa 12 dp a destra rispetto alle altre righe del cassetto.
6. **02, 04, 05, 09** — Il vetro del cassetto lascia vedere la Perla tagliata netta sul bordo destro e i suggerimenti sfocati dentro il cassetto.
7. **07** — Due «X» affiancate nella barra di ricerca di «Dalle app».
8. **07** — La scheda filtrata non dice più da quale app arriva la risposta.
9. **04, 07 (G8)** — I due campi di ricerca hanno stili diversi (si può anche rimandare).

Le note e i difetti delle altre sottofasi (G1–G7, G9, G10) non fermano la .6a.
