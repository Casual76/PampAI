# Analisi visiva F12.pampai.5b (Galaxy Tab S9, tema Fluid Engine)

Catture: `D:\pampai-build\f12-5b\qa-screens\` (11 file, tutte lette una per una). Schermo 1600x2560, tema chiaro, sfondo lilla sfumato. Non ho aperto il codice: tutto quello che segue viene solo da quello che si vede. Dove una cosa non si vede bene lo scrivo.

Gravità usate: **[DA CORREGGERE]** = da correggere prima dell'unione, **[RITOCCO]**, **[NOTA]** = solo nota.

---

## 01-v17-avvio (debug)
Schermata iniziale di Aria: sfera, titolo «Aria», saluto «Cosa facciamo questo pomeriggio?», 4 suggerimenti, barra «Chiedi ad Aria», selettore modello «Qwen 3.8 27B» in alto a destra.
- Nessun testo tagliato né sovrapposto, contrasto buono, simmetria corretta.
- Il suggerimento «Riprendi l'ultima chat» è presente (coerente con .6d). Non si vede se sia già una scorciatoia utile o solo un testo.
- [NOTA] Pagina senza griglia di spaziature comparabili con le altre (è la chat, ha un layout diverso): nessuna incoerenza evidente.
- Nessun rilievo.

## 02-trascrizione (debug)
Impostazioni, Modelli, «Trascrizione». Sezioni: «ORDINE DEI SERVIZI» (solo Groq, «Prima scelta», frecce su e giù), «MODELLI DI TRASCRIZIONE» con una scheda per servizio, poi «Chiavi e privacy» e «Modelli predefiniti».
- Titoli, sezioni e margini coerenti con le altre pagine (titolo grande, intestazioni in maiuscolo grigio, schede arrotondate). Nessun duplicato.
- [RITOCCO] La riga «Modello di Groq / Indica la fatturazione in «Chiavi e privacy»» non mostra alcun modello e non ha la freccia: sembra un'istruzione ma non è toccabile. L'utente deve uscire e cercare la pagina da solo. Meglio una riga toccabile che porti alla domanda sulla fatturazione. Non è chiaro, dalla cattura, se la riga sia davvero inerte.
- [RITOCCO] Per Gemini, OpenRouter e Mistral la riga dice «Verifica la chiave in «Chiavi e privacy»» e non c'è modo di capire quali modelli useranno. Comprensibile (senza chiave), ma sono tre schede vuote con lo stesso testo.
- [RITOCCO] Con un solo servizio in elenco compaiono comunque entrambe le frecce su e giù. Non si vede se siano disattivate: la cattura non mostra differenze di opacità.
- [RITOCCO] «Modelli predefiniti: Groq · Qwen 3.8 27B» nella pagina della trascrizione fa pensare che Qwen sia un modello di trascrizione. Non lo è (è il modello della chat). Potrebbe confondere.
- [NOTA] In nessuna cattura compare un nome di modello di trascrizione. Quindi il caso previsto dalla consegna («i modelli di trascrizione per servizio») non è documentato visivamente.
- Frase ««Solo modelli gratuiti» è attivo. Puoi cambiarlo in «Modelli predefiniti».»: chiara, ma si apre e si chiude con virgolette a caporale in modo un po' pesante («…» è attivo).

## 03-chiavi (debug)
«Chiavi e privacy»: scheda con Groq, Gemini, OpenRouter, Mistral; testo sulla privacy; nuova sezione «FATTURAZIONE DELLE CHIAVI» con la riga «Fatturazione di Groq / Non detto».
- La sezione c'è, con titolo e spiegazione, una sola riga (solo Groq perché è l'unica chiave verificata). Corrisponde a quanto atteso.
- [RITOCCO] «Non detto» è una formula poco naturale. Meglio «Non indicata» o «Da indicare».
- [RITOCCO] Il testo della sezione («Per le trascrizioni lunghe «Sì» e «Non lo so» contano a pagamento. Con «Solo modelli gratuiti» PampAI salta queste chiavi.») è corretto ma denso: due frasi, due citazioni, e dice «contano a pagamento» senza spiegare cosa significhi (che l'app le tratta come chiavi a pagamento).
- [RITOCCO] I campi di testo sono grigi pieni e scuri (circa #C9C9CB) in mezzo a schede quasi trasparenti: stonano con il resto del tema vetro e il testo segnaposto grigio su grigio ha contrasto debole (stimo meno di 3:1, a occhio). Può essere già così nelle versioni precedenti: non posso confrontare.
- [RITOCCO] Segnaposto incoerenti: «Nuova chiave» (Groq, già verificata), «Incolla la chiave AIza…» (con la «I» maiuscola che sembra una elle), «Incolla la chiave sk-or-…», «Incolla la chiave …» (con spazio prima dei puntini, solo Mistral).
- [NOTA] Il pulsante «Verifica» di Groq ha uno sfondo lilla, «Rimuovi» è solo testo viola: la differenza è voluta, ma «Rimuovi» in viola non segnala l'azione distruttiva.
- Nessun testo tagliato o sovrapposto.

## 03b-chiavi-domanda (debug)
Finestra «Questa chiave di Groq ha la fatturazione attiva?» con «Sì», «No», «Non lo so (conta a pagamento)», «Annulla».
- Tutto leggibile, finestra centrata, sfondo sfocato, nessun taglio.
- [RITOCCO] La spiegazione dice solo cosa succede con «No» («PampAI usa il livello gratuito fino al limite del servizio»). Non dice cosa succede con «Sì» né con «Non lo so»; per il secondo lo dice solo il pulsante, tra parentesi.
- [RITOCCO] «Annulla» ha lo stesso aspetto di «Sì»/«No»/«Non lo so»: quattro pulsanti identici, nessuna gerarchia. «Annulla» dovrebbe essere più discreto.
- [NOTA] «livello gratuito» e «limite del servizio» sono comprensibili per chi ha già usato Groq, meno per un utente non sviluppatore.

## 04-chiavi-non-lo-so (debug)
Stessa pagina dopo la risposta: la riga ora dice «Fatturazione di Groq / Non lo so (conta a pagamento)».
- La riga si aggiorna e il testo entra bene su una riga. Nessun taglio.
- [NOTA] La riga mostra la risposta scelta con la stessa dicitura del pulsante: coerente.
- Il resto della pagina è identico a 03: nessuna regressione visibile.

## 05-consumi (debug)
«Consumi»: riga «Trascrizione lunga», filtri Oggi / 7 giorni / 30 giorni, tre numeri (1 richieste, 30 token, 0 $), grafico, «TETTO GIORNALIERO» con le scelte, «PER APP» con PampAI e il gruppo Groq.
- La riga «Trascrizione lunga» c'è. Il suo testo è lungo: «Totale complessivo · Spesa 0 USD. Spese e tetti per app e cartella. Fuori dal tetto giornaliero delle richieste.» (tre righe e mezza, tre frasi attaccate con un punto e un punto elenco).
- [RITOCCO] «Spesa 0 USD» nella riga, ma «0 $» nel riquadro e «0,0000 $» nelle altre righe: tre formati diversi per la stessa cosa. «USD» è la sigla che la consegna segnalava.
- [RITOCCO] Errori di numero: «1 richieste» (nel riquadro in alto, in «PampAI: 1 richieste · 30 token», in «GROQ: 1 richieste…» e «chat · 1 richieste»). Dovrebbe essere «1 richiesta». Non so se l'errore c'era già prima di .5b.
- [RITOCCO] «PER APP / 1 origine»: «origine» è un termine tecnico, e «1 origine» è sotto un titolo che parla di app.
- [RITOCCO] Gerarchia confusa in fondo: dopo la scheda «PampAI» compare l'intestazione «GROQ» (con il logo che sporge fuori dal margine sinistro, a circa x=40 invece di 73 come le altre icone) e poi la scheda del modello. Sembra che Groq sia un'altra app, non il servizio usato da PampAI. Anche «a listino 0,0000 $» (minuscolo) in una riga e «A listino» (maiuscolo) nell'altra.
- [RITOCCO] «qwen/qwen3.8-27b» è l'identificativo grezzo del modello, mentre altrove si legge «Qwen 3.8 27B».
- [RITOCCO] Testi piccoli in grassetto grigio («Con le stime a listino il totale sarebbe 0,0000 $. Il costo effettivo dipende dalla chiave.», «Il tetto conta ogni singolo tentativo… passaggi con strumenti o riprove», «Avvisa all'80% e blocca al 100% prima della rete»): contrasto debole e linguaggio tecnico («a listino», «prima della rete», «riprove»). Grassetto non coerente con le altre descrizioni.
- [RITOCCO] Il grafico non ha etichette sull'asse delle ore né valori: si vede solo «token per ora». Con un solo picco non dà informazione.
- [NOTA] La pagina continua sotto il bordo (l'ultima scheda tocca la barra di navigazione): non so cosa ci sia dopo.
- Nessuna sovrapposizione di testo.

## 06-registro-spese (debug)
Pagina «Trascrizione lunga»: scheda con «Pampa Notes / Spesa 0 USD» e «Tetto per Pampa Notes / Nessun tetto»; sotto «NESSUNA TRASCRIZIONE / Le cartelle compaiono quando l'app le comunica con un lavoro.»
- Il tetto per app c'è (riga toccabile con freccia). Corrisponde a quanto atteso.
- [RITOCCO] Lo stato vuoto «NESSUNA TRASCRIZIONE: Le cartelle compaiono quando l'app le comunica con un lavoro» non spiega cosa fare e usa «cartelle» e «lavoro» senza dirne il senso. Un utente non sviluppatore non capisce. Va riscritto (es. «Nessuna trascrizione lunga finora. Qui compariranno quelle avviate dalle app.»).
- [RITOCCO] Anche il sottotitolo («I tetti valgono per la spesa complessiva, senza azzeramento giornaliero. Si applica il limite più basso tra app, cartella e lavoro.») è tecnico.
- [RITOCCO] «Spesa 0 USD» (come in 05): meglio «0 $» o «0,00 $».
- [RITOCCO] La scheda di Pampa Notes non ha icona, mentre nella pagina «App che usano PampAI» ce l'ha. Non grave.
- [NOTA] L'intestazione dell'avviso vuoto è in maiuscolo, come un titolo di sezione, ma non c'è nessuna sezione sotto: sembra un titolo senza contenuto.
- [NOTA] Metà pagina vuota: normale per pochi dati.
- [NOTA] In questa pagina gli apostrofi sono curvi (’), nelle altre dritti ('): differenza minima.

## 07-app-che-usano (debug)
«App che usano PampAI»: avviso «I tuoi ricordi restano privati» e elenco di app.
- Le app sono 9, come atteso: Classeviva Expressive, Convert to it!, Fluid Keyboard, FluidWeather, MyCloud Gallery, Pampa Notes, Fluid Transit, Pampa Archive, Pampa Mail.
- Le ultime tre hanno l'icona segnaposto (griglia grigia) e la scritta «non installata»: chiaro. Ma il loro testo parte un po' più a sinistra (circa x=170 contro 173 delle altre) e le schede sono più alte: lieve disallineamento.
- [RITOCCO] «Da chiedere · Tocca per gestire» è ripetuto identico 9 volte: «Da chiedere» è ambiguo (da chiedere a chi? cosa?). Non dà informazione utile.
- [NOTA] Non si capisce dalla cattura se le app «non installate» siano gestibili davvero: hanno la freccia.
- [NOTA] Nomi in inglese («Convert to it!», «Fluid Keyboard»): sono nomi di app, ok.
- Nessun testo tagliato.

## 08-prova-chat (variante prova)
Chat riaperta: messaggio «Prova migrazione diciassette» e risposta «Risposta di prova dal copione: il servizio finto funziona, niente rete e niente chiavi.»
- La conversazione si riapre con il messaggio e la risposta. Il selettore «Qwen 3.8 27B» è identico a 01.
- [RITOCCO] Nella barra di scrittura compare un cerchio vuoto a destra del campo (circa x=1193). Non si capisce cosa sia (stato di caricamento fermo? pulsante invio senza icona?). Nella cattura 01 non c'è. Non posso dire se sia un difetto o un indicatore temporaneo.
- [NOTA] Il testo «dal copione… servizio finto» è un testo della variante prova: va bene solo se in produzione non può comparire.
- [NOTA] La chat non ha titolo né azioni sulla risposta (copia ecc.): non so se siano previste.

## 09-prova-trascrizione (variante prova)
Stessa pagina di 02.
- Differenza rispetto a 02: la riga «Modello di Groq» dice «Nessun modello gratuito disponibile» (in 02: «Indica la fatturazione in «Chiavi e privacy»»). Il resto è identico, pixel per pixel a occhio. Non so dire da cosa derivi la differenza: probabilmente dallo stato della fatturazione e dal catalogo finto della variante prova.
- [RITOCCO] «Nessun modello gratuito disponibile» non dice cosa fare (togliere «Solo modelli gratuiti» o aggiornare il catalogo). Il suggerimento è due schede più sotto.
- [NOTA] Nella variante prova, con «Solo modelli gratuiti» attivo, nessun modello di trascrizione è scelto: il caso con un modello selezionato non è documentato.

## 10-prova-consumi (variante prova)
Stessa pagina di 05.
- Differenze rispetto a 05: nessuna visibile oltre all'ora e alla batteria. Stessi numeri (1 richiesta, 30 token, 0 $) e stesso grafico con il picco: coincidenza plausibile perché la chat di prova ha lo stesso scambio, ma non posso confermarlo.
- Stessi rilievi di 05 (formato di costo, «1 richieste», gruppo Groq, testi tecnici).
- Dopo la chat di prova compare la riga «chat · 1 richieste · 30 token» col modello Qwen: il consumo della chat riaperta viene registrato correttamente.

---

## Elenco finale dei rilievi per gravità

### Da correggere prima dell'unione
Nessuno. Non ho visto testo tagliato, sovrapposizioni, sezioni duplicate né stati rotti nelle 11 catture.

### Ritocco
1. 05, 06: costo scritto in tre modi («Spesa 0 USD», «0 $», «0,0000 $»). Usare un solo formato leggibile.
2. 05, 10: «1 richieste» (e simili). Serve il singolare.
3. 06: stato vuoto «NESSUNA TRASCRIZIONE / Le cartelle compaiono quando l'app le comunica con un lavoro» incomprensibile e senza indicazione su cosa fare; sottotitolo con «cartella», «lavoro».
4. 05: gerarchia «PER APP»: l'intestazione «GROQ» sotto la scheda PampAI sembra un'altra app; icona fuori allineamento; «A listino»/«a listino» e «qwen/qwen3.8-27b» (identificativo grezzo); «1 origine».
5. 05: testi piccoli in grassetto grigio con contrasto debole e gergo («a listino», «prima della rete», «riprove», «tetti»); riga «Trascrizione lunga» di tre righe e mezza.
6. 03: «Non detto» (meglio «Non indicata»/«Da indicare»).
7. 03: campi di testo grigi pieni, poco coerenti con il vetro e con segnaposto a basso contrasto; segnaposto incoerenti («Nuova chiave», «AIza…», «chiave …» con spazio).
8. 03b: la spiegazione della domanda copre solo «No»; «Annulla» non si distingue dagli altri pulsanti.
9. 03: testo della sezione «FATTURAZIONE DELLE CHIAVI» denso, «contano a pagamento» non spiegato.
10. 02, 09: la riga «Modello di X» non mostra mai un modello; in debug sembra un'istruzione ma non è toccabile; in prova dice «Nessun modello gratuito disponibile» senza azione. «Modelli predefiniti: Groq · Qwen 3.8 27B» può far pensare che Qwen sia un modello di trascrizione.
11. 02, 09: frecce su/giù visibili con un solo servizio.
12. 07: «Da chiedere · Tocca per gestire» ripetuto 9 volte e ambiguo; lieve disallineamento del testo nelle app non installate.
13. 08: cerchio vuoto nella barra di scrittura, non spiegato (potrebbe essere un indicatore passeggero).
14. 05/06: grafico senza etichette degli assi.

### Solo nota
- Nessun nome di modello di trascrizione visibile in nessuna cattura: il caso previsto non è documentato.
- 05/10: la pagina continua sotto il bordo, non so cosa ci sia.
- 08: testo «dal copione… servizio finto» solo della variante prova; controllare che non finisca in produzione.
- 06: apostrofi curvi in questa pagina, dritti nelle altre.
- 05 e 10 sono praticamente identici, come 02 e 09 salvo la riga del modello di Groq: le differenze debug/prova visibili sono solo di contenuto, non di layout.
- Non ho confrontato con le versioni precedenti: non so quali problemi esistessero già prima di .5b.

## Verdetto: SI UNISCE CON RITOCCHI
Le funzioni previste (ordine dei servizi, fatturazione delle chiavi con la domanda a quattro scelte, riga «Trascrizione lunga», registro con il tetto per app, 9 app) si vedono e funzionano a livello visivo. I problemi sono di testo e di rifinitura, non di funzionamento. I ritocchi 1, 2 e 3 sono i più utili da fare presto.
