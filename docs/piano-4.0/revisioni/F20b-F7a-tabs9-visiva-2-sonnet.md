# Analisi visiva 2 — PampAI debug `7ff9b9b3`, Galaxy Tab S9 (1600×2560), servizio IA «a copione»

Revisore: Sonnet 5.5. Solo lettura: non ho toccato codice né dispositivi.
Cartelle: `D:\pampai-build\f12-7a\qa-screens-2\` (9 PNG, tutte viste per intero).
Misure in pixel dell'originale 1600×2560. I dp li indico solo come stima, perché la densità del tablet non risulta dalle catture.
Nessuna cattura mostra foto personali o app diverse da PampAI: nessuna è «esclusa».

Colonna del contenuto, misurata in tutte le schermate di chat e in 07: da x≈162 a x≈1440, cioè 1278 px (80 % della larghezza), con margini di 162 px a sinistra e 160 px a destra. È simmetrica e identica nelle schermate.

---

## 01 — Mappa (`01-mappa.png`)

**Cosa vedo.** Il messaggio dell'utente «dove si trova Piazza della Signoria?», la riga «Ci ho lavorato meno di un secondo», la risposta «Sei in Piazza della Signoria, a Firenze (posizione di prova del copione).» e sotto la cartolina della mappa. Sotto la mappa c'è l'indirizzo «Piazza della Signoria, 50122 Firenze FI, Italia».

**Corrisponde?** Sì.
- La mappa è vera: l'Arno in diagonale, i palazzi in pianta e le etichette «Borgo San Jacopo», «Galleria degli Uffizi», «Vigna Nuova», «Pescaia di Santa Rosa».
- Il segnaposto viola è al centro esatto (la punta cade sul centro verticale e orizzontale della cartolina).
- L'attribuzione «OpenFreeMap © OpenMapTiles © OpenStreetMap» è completa, su fondo chiaro semitrasparente, in basso a sinistra, e si legge.
- L'indirizzo è allineato a sinistra con la colonna e in grigio leggibile.
- Larghezza della cartolina uguale alla colonna; angoli arrotondati coerenti con le altre card.

**Difetti.**
- (bassa) Le etichette in alto sono mozzate dal bordo della cartolina: «Piazza d'Ognissanti» e «Proconsolo» hanno la parte alta dei caratteri tagliata. «iano» a sinistra e «Malborghett(o)» a destra sono tagliate dal bordo. È il normale ritaglio della mappa, ma sulla cartolina piccola si nota.
- (bassa) L'icona dell'autobus accanto a «Borgo San Iacopo» (circa x 640, y 845) spunta dietro il bordo destro del riquadro dell'attribuzione e sembra mozzata.
- (bassa) L'attribuzione è piccola (circa 11 sp). È leggibile ma non ha margine da perdere.
- (bassa) La cartolina della mappa non ha il filo di bordo che hanno le altre card (ricevuta, scheda): i bordi delle card non sono tutti uguali, anche se sulla mappa scura non si nota.
- (bassa) Lo spazio fra la riga di testo e la cartolina è corto (circa 22 px, circa 11 dp). Lo stesso vale per 02 e 05, quindi è coerente, ma stretto rispetto allo spazio dopo la pillola in 03.
- Non so dire se l'attribuzione è toccabile: dalla cattura non si vede.

## 02 — Ricevuta (`02-ricevute.png`)

**Cosa vedo.** Una risposta di testo («Copione «strumento»: ho chiamato «app_collegate» e ho letto: ClasseViva Expressive: … Fluid Weather: meteo: adesso, previsioni, pioggia,») e sotto una card compatta con icona a griglia, titolo «App collegate» e sottotitolo «Verificato».

**Corrisponde?** Sì. La ricevuta è compatta, senza dettagli tecnici (niente nome dello strumento, niente argomenti, niente JSON). Ha il bordo e la superficie delle altre card, i margini sono simmetrici e l'icona e il testo sono centrati in verticale.

**Difetti.**
- (bassa, di contenuto) Il testo del copione mostra il nome tecnico `app_collegate` e finisce con una virgola («pioggia,»), senza puntini. Non è ritaglio dell'interfaccia (non c'è l'ellissi), quindi è il testo finto a essere tagliato. Se anche i modelli veri possono scrivere cose così, il ritocco dell'interfaccia non c'entra.
- (bassa) «Verificato» sta sulla riga sotto il titolo e non dopo un « · ». È coerente con le altre card, ma il testo richiesto era «App collegate · Verificato»: se si vuole una riga sola, non c'è.
- (bassa) La card non mostra nessun segno di toccabilità (niente chevron). Se si apre, non si capisce.
- (bassa) Il cursore viola del campo tocca la «C» di «Chiedi ad Aria» (caret lampeggiante a fuoco). È solo uno stato, non un difetto.

## 03 — Pillola «Fonti · 3» (`03-fonti-pillola.png`)

**Cosa vedo.** Il testo «Ecco cosa ho trovato su Firenze: le fonti sono qui sotto (risposta di prova del copione).» e sotto la pillola «🌐 Fonti · 3».

**Corrisponde?** Sì, per quello che si può giudicare.
- Spazio sopra la pillola: circa 39 px dall'ultima riga di testo, circa 20 dp. Sufficiente e più largo di quello delle card.
- La pillola è alta circa 100 px (circa 50 dp): bersaglio comodo.
- Il bordo sinistro è allineato al testo.
- Lo spazio sotto non si può verificare: dopo la pillola non c'è altro contenuto nella cattura.

**Difetti.**
- (bassa) La pillola ha un'ombra molto ampia e sfumata che sporge verso sinistra fino a circa x 90 e in basso fino a circa y 760, fuori dalla colonna del testo. Sembra un alone grigio, non un'ombra netta. Non è peggiorata, ma si vede.
- (bassa) Il nome non è uniforme: la pillola dice «Fonti», il foglio dice «Pagine web». Si capisce, ma sono due parole per la stessa cosa.

## 04 — Foglio «Pagine web» (`04-foglio-fonti.png`)

**Cosa vedo.** Fondo chat sfocato e schiarito, e in basso un foglio di vetro con maniglia, titolo «Pagine web», una lista con tre righe, la didascalia «Fonti trovate tramite Ricerca Google» e il pulsante lilla «Chiudi».

**Corrisponde?** Sì.
- Altezza del foglio: dal basso fino a y≈1677, circa 883 px, cioè il 34 % dello schermo. È alto quanto il contenuto, non a tutto schermo.
- Titolo in evidenza (grassetto grande, più forte delle righe).
- Tre righe: «Firenze - Wikipedia» (wikipedia.org · La voce di prova su Firenze.), «ansa.it» (Trovata con Ricerca Google), «OpenFreeMap» (openfreemap.org). `ansa.it` compare una sola volta.
- Il foglio è centrato (margini di 142 px a destra e a sinistra), largo circa 1319 px.
- I margini interni sono simmetrici (circa 106 px a destra e a sinistra), titolo, lista e pulsante allineati.
- Il foglio non copre nulla di quello che sta in alto.

**Difetti.**
- (media, da verificare) Nella cattura non si vedono né la freccia indietro né il chip «Qwen 3.8 27B»: lo sfondo sfocato non ha nessuna traccia dei due. Il foglio non li copre, ma sono spariti. Può essere voluto (la barra in alto si nasconde o si scurisce con il velo), oppure il velo li cancella del tutto. Va confermato sul dispositivo: se si deve poter cambiare modello con il foglio aperto, qui non si capisce che il chip esista. Se è il velo, sarebbe meglio che restassero sfocati, come la bolla e il testo.
- (bassa) Il velo grigio è pesante: tutto lo sfondo diventa uniforme grigio (circa #dfdfe0) e il contrasto della chat dietro cala molto. Non è un difetto di leggibilità (dietro c'è solo testo sfocato), ma l'effetto «vetro» del foglio perde un po' di colore.
- (bassa) La didascalia «Fonti trovate tramite Ricerca Google» è piccola (circa 11 sp) e in grigio medio, e in più ripete «Trovata con Ricerca Google» della riga di ansa.it: due diciture vicine con «con» e «tramite».
- (bassa) I chevron a destra delle righe sono chiari e sottili, a contrasto basso.
- (bassa) I divisori delle righe sono rientrati solo a sinistra (partono dal testo) e arrivano fino al bordo destro della lista. È normale in stile iOS, ma a destra toccano il bordo.
- (bassa) Il pulsante «Chiudi» è lilla chiaro con testo scuro: il contrasto è buono, ma è l'unico elemento lilla nel foglio e non ha bordo, quindi stacca poco dal grigio del foglio.

## 05 — Scheda «Ho spento i suggerimenti» (`05-scheda.png`)

**Cosa vedo.** Risposta «Fatto: ho spento i suggerimenti. Se vuoi, puoi annullare dalla scheda qui sotto.» e sotto la scheda: icona ingranaggio viola, titolo viola «Ho spento i suggerimenti», sottotitolo «Acceso → Spento» e due pillole, «Annulla» (icona di freccia indietro) e «Cronologia» (icona orologio).

**Corrisponde?** Sì.
- Bordo e superficie sono quelli della ricevuta di 02 e coerenti con le card Fluid.
- I margini esterni sono simmetrici (162 px a sinistra e 160 a destra).
- Titolo e ingranaggio sono centrati fra loro; il sottotitolo e le pillole sono allineati col titolo.

**Difetti.**
- (bassa) Il padding interno non è uniforme: circa 41 px sopra il titolo e circa 50 px sotto le pillole; a sinistra circa 36 px, a destra la card è vuota. Non si nota a occhio, è un'asimmetria di pochi pixel.
- (bassa) Le pillole sono alte circa 68 px (circa 34–40 dp): sotto i 48 dp raccomandati per i bersagli tattili, e «Annulla» è l'azione principale. Dalla cattura non so se l'area toccabile è più grande.
- (bassa) «Annulla» e «Cronologia» hanno lo stesso aspetto: l'azione principale non si distingue da quella secondaria.
- (bassa) Spazio fra il testo della risposta e la scheda corto (circa 22 px).

## 06 — Scheda annullata (`06-annullato.png`)

**Cosa vedo.** Ingranaggio grigio, titolo nero «Ho spento i suggerimenti» sopra, sotto «Cambio annullato» in viola, poi «Valore ripristinato: Acceso» in grigio, e le pillole «Cronologia» e «Chiudi» (con X).

**Corrisponde?** Sì, punto per punto: titolo sopra, «Cambio annullato», «Valore ripristinato: Acceso», «Cronologia» e «Chiudi». Il cambio di stato è chiaro: titolo da viola a nero, ingranaggio da viola a grigio, e il viola passa a «Cambio annullato».

**Difetti.**
- (bassa, di contenuto) Il testo della risposta sopra dice ancora «Fatto: ho spento i suggerimenti. Se vuoi, puoi annullare dalla scheda qui sotto.», cioè è rimasto quello di prima dell'annullamento. È coerente con una chat (i messaggi non cambiano), ma chi lo legge dopo l'annullamento vede una frase non più vera.
- (bassa) La scheda cresce in altezza (da circa 281 a circa 328 px) e spinge giù il resto: un piccolo salto di layout, in questo caso senza contenuto sotto.
- (bassa) Il contrasto del viola di «Cambio annullato» su fondo chiaro è buono, ma il grigio di «Valore ripristinato: Acceso» è un po' pallido.

## 07 — «Cosa ho cambiato» (`07-cosa-ho-cambiato.png`)

**Cosa vedo.** Sfondo sfumato lilla che sfuma in grigio chiaro in basso, freccia indietro a sinistra, titolo grande «Cosa ho cambiato», sottotitolo «Le impostazioni cambiate da Aria dalla chat o a voce.» e una card con «15 dic 2026, 19:55», «Suggerimenti dopo la risposta», «Ho spento i suggerimenti», «Acceso → Spento» e in fondo «Annullato».

**Corrisponde?** In gran parte.
- La lista è centrata: margini di 162 px e 160 px.
- La larghezza è contenuta: 1278 px su 1600, uguale alla colonna della chat, e non a tutto schermo.
- Il titolo e il sottotitolo sono allineati al bordo sinistro della lista.
- «Aria» è usato bene (il chatbot) e tutto è in italiano.

**Difetti.**
- (media) **Larghezza**: 1278 px sono circa 640 dp se la densità è 2,0 e circa 746 dp se è 1,71. Non posso confermare «circa 600 dp» dalle catture: il valore è più largo di 600 dp o, al massimo, uguale. Sul tablet in verticale la lista occupa ancora l'80 % della larghezza, quindi l'effetto «contenuto» è lieve. Se l'obiettivo è una lettura stretta, vale la pena controllare il valore nel codice (nota: ho verificato solo le catture).
- (bassa-media) **«Annullato» non è accanto** al cambio ma sotto, come ultima riga a sé, in grigio piccolo (circa 13 sp, contrasto circa 4:1 sul lilla). Non è un'etichetta o un badge e si perde. La richiesta diceva «accanto». Si vede, ma è l'elemento meno evidente della card, mentre è proprio quello che distingue questa riga dalle altre.
- (bassa) La card ha poco respiro verticale (circa 29 px sotto «Annullato», circa 28 px sopra la data) rispetto al lato sinistro (33 px): va bene, ma stretta rispetto al titolo enorme della pagina.
- (bassa) Il titolo è molto vicino alla freccia indietro (circa 23 px fra il bordo inferiore del cerchio e il titolo).
- (bassa) La freccia indietro sta a 35 px dal bordo, fuori dalla colonna (che comincia a 162 px): su tablet la freccia e il contenuto non sono allineati. È lo stesso schema del chip e della freccia nelle schermate di chat.

## 08 — Prova mappa, R8 (`08-prova-mappa.png`)

**Cosa vedo / corrisponde?** È la stessa schermata di 01: stessa mappa, stesso segnaposto, stessa attribuzione, stesso indirizzo, stessi margini. L'unica differenza è l'ora (19:56). Ho confrontato etichette, bordi tagliati e posizione del segnaposto: non vedo nessuna incoerenza fra debug e R8.

**Difetti.** Gli stessi di 01. Nessuno in più.

## 09 — Prova fonti, R8 (`09-prova-fonti.png`)

**Cosa vedo / corrisponde?** È la stessa schermata di 04: stesso foglio, stessa altezza, stesse tre righe, stessa didascalia, stesso «Chiudi». L'unica differenza è l'ora (19:57). Nessuna incoerenza fra debug e R8.

**Difetti.** Gli stessi di 04, compresa la scomparsa del chip e della freccia in alto (da verificare). Nessuno in più.

---

## Difetti visivi in tutta l'app

**Gravità alta**
- Nessuno trovato nelle nove catture: nessun testo tagliato o sovrapposto in modo che non si legga, nessun elemento fuori dallo schermo, nessun inglese al posto dell'italiano, nessun uso sbagliato di «Aria»/«PampAI».

**Gravità media**
1. Foglio «Pagine web» (04/09): freccia indietro e chip del modello non visibili dietro il velo. Da verificare sul dispositivo se sono nascosti o sfocati fino a sparire. Il foglio non li copre.
2. Lista «Cosa ho cambiato» (07): la larghezza è circa l'80 % dello schermo (circa 640 dp o più), non «circa 600 dp» e non molto più stretta della chat. «Annullato» sta sotto, non accanto, in grigio piccolo.

**Gravità bassa**
1. Su tablet la freccia indietro e il chip del modello stanno ai bordi dello schermo (circa 35 px) mentre la colonna del contenuto comincia a 162 px: il chip finisce a circa 122 px dal bordo destro della colonna. Non è nuovo, ma su un tablet largo si vede.
2. Pillola «Fonti · 3»: ombra molto ampia che esce dalla colonna.
3. Mappa (01/08): etichette tagliate dal bordo, icona dell'autobus sotto il bordo dell'attribuzione, attribuzione piccola, cartolina senza bordo.
4. Pillole «Annulla»/«Cronologia»/«Chiudi»: alte circa 34–40 dp, azione principale non distinta dalla secondaria.
5. Spazio corto fra testo e card (circa 11 dp) in 01, 02, 05, 06, contro circa 20 dp dopo la pillola in 03.
6. Termini diversi per la stessa cosa nelle fonti («Fonti» / «Pagine web» / «Trovata con» / «tramite»).
7. Testo di risposta in 06 non più vero dopo l'annullamento; testo di 02 con nome tecnico `app_collegate` e troncato a metà elenco (è il copione, non l'interfaccia).
8. Chevron delle righe delle fonti troppo chiari; didascalia del foglio piccola.
9. Cerchio vuoto del contatore del contesto nel campo e sfocatura in cima alla chat: **già noti, non peggiorati**. Il cerchio è identico (circa 48 px, grigio sottile) in tutte le schermate di chat; la sfocatura sotto la freccia e il chip ha lo stesso aspetto in 01, 02, 03, 05, 06 e 08.
10. L'indicatore grigio al centro in alto (circa y 38, in 08/09 circa y 33) è di sistema, non dell'app: non lo conto.

Non posso giudicare da queste catture: lo spazio sotto la pillola (nulla segue), il comportamento al tocco, l'animazione, la modalità scura, i caratteri più grandi, la rotazione e quello che succede con più righe nella lista di 07.

---

## Riepilogo

1. 9 catture su 9 esaminate, nessuna esclusa; debug (01, 04) e R8 (08, 09) sono identiche.
2. 01/08: mappa vera di Firenze, segnaposto centrato, attribuzione completa e leggibile, indirizzo presente.
3. 02: ricevuta compatta «App collegate · Verificato», senza dettagli tecnici, margini giusti.
4. 03: pillola «Fonti · 3» con circa 20 dp d'aria sopra; ombra troppo ampia.
5. 04/09: foglio alto quanto il contenuto (34 % dello schermo), centrato, titolo in evidenza, `ansa.it` una volta, didascalia e «Chiudi» presenti.
6. 04/09: freccia e chip del modello non visibili dietro il velo, ma non coperti dal foglio: da verificare sul dispositivo.
7. 05/06: schede nello stile Fluid, margini simmetrici, stati e testi esatti («Cambio annullato», «Valore ripristinato: Acceso»).
8. 07: lista centrata (margini 162/160 px) e contenuta, ma larga circa l'80 % dello schermo (circa 640 dp o più, non 600) e «Annullato» sta sotto, in piccolo.
9. Nessun difetto di gravità alta; due medi (chip/freccia nel foglio, larghezza e «Annullato» in 07); il resto sono ritocchi bassi.
10. Cerchio del contatore e sfocatura in cima: invariati, non peggiorati.

**Giudizio: i ritocchi sono a posto.** Le sette funzioni richieste si vedono come devono e non c'è nessuna regressione. Restano solo due punti da guardare, nessuno bloccante: confermare sul dispositivo che il chip del modello c'è ancora con il foglio aperto, e decidere se «Annullato» in 07 deve stare accanto al cambio e se la larghezza della lista deve scendere verso i 600 dp.
