# Decisioni di Alessio del 9/12/2026 per la proposta R37 (immagini, trascrizione, Cohere)

Raccolte dall'orchestratore di PampAI il 9/12 (fra le 13:15 e le 14:40), con lo strumento delle domande a scelta nel
thread di PampAI, più quelle che Alessio ha dato lo stesso giorno a Pampa Notes e a Fluid Keyboard (riportate dai loro
thread). Sono la base della **proposta unica di protocollo** che PampAI manda al thread dell'engine. Dove una decisione
non coincide con la raccomandazione delle bozze, vale la decisione.

## A. Modifica delle foto (`assist_image_edit`, bozza `assist-image-edit.md`)

| # | Domanda | Decisione |
|---|---|---|
| A1 | Servizio | Gemini **e** OpenRouter, **con la scelta del modello per le immagini** in «Modelli» |
| A2 | A pagamento con «Solo gratuiti» spento | sì, **con la conferma ogni volta** |
| A3 | Quando confermare in PampAI | **una volta per app**, poi solo se costa, se non è fidata o se parte in secondo piano |
| A4 | Storia in «Dalle app» | **niente** (`history: none`) |
| A5 | Limiti | quelli proposti: 1 in corso in tutto, 6 al minuto e 30 al giorno per app (tetto modificabile), 20 MiB, 50 MP |
| A6 | PampAI di prova | **come la vera**; per le prove a pagamento **modelli Gemini**, e solo le prove necessarie |
| A7 | Maschera | **sì nella versione 1**, e se si può la **selezione automatica dei bordi** (soggetto/oggetto, come la gomma magica) |
| A8 | App | MyCloud Gallery **e Fluid Keyboard** (dalla tastiera solo istruzione di testo, senza pennello) |

Fatto (verificato il 9/12 per la proposta): Gemini non ha un livello gratuito per l'uscita immagini, e **oggi OpenRouter
non ha nessun modello `:free` che modifica immagini** (78 modelli con uscita immagine nel catalogo del 9/12, nessuno
gratuito). Quello che c'era scritto qui prima («OpenRouter ha alcuni modelli `:free`») non è vero. Con «Solo gratuiti»
acceso la modifica delle foto resta spenta (E2).

## B. Cohere Transcribe 2 (idea 1)

| # | Domanda | Decisione |
|---|---|---|
| B1 | Il computer di casa | **resta in Notes, diretto** (Notes: il full di Cohere gira nel companion di Notes; a PampAI non serve niente sul PC) |
| B2 | WhisperX | **insieme**: Cohere motore di serie sul PC; WhisperX di ripiego (lingue fuori dalle 14, errore di Cohere, «per questa volta»); «chi parla» con pyannote nel companion |
| B3 | Sul telefono | **solo il nano**, via PampAI; **PampAI non supporta il full** |
| B4 | Scaricamento dei modelli | **anche coi dati mobili**, con un avviso sul peso |
| B5 | Cloud (detto a Notes) | **tutto il flusso cloud di trascrizione di Notes passa da PampAI**, con tutta la suite di modelli di trascrizione di OpenRouter e Gemini (oltre a Groq e Mistral); chiavi e registro delle spese in PampAI |
| B6 | Correzione con Aria (detto a Notes) | **spenta di serie**, accendibile; il Vocabolario nel prompt; il testo non cambia, non si tolgono frasi, l'incerto resta; Aria restituisce **solo sostituzioni** `{segmento, da, a}` e Notes le applica a una copia |
| B7 | Notes, «Chi trascrive» (detto a Notes) | c'è «Su questo dispositivo» (il nano); se il PC non risponde la sessione propone «Trascrivi qui», che parte **solo se l'utente tocca** |
| B8 | Dettatura col nano (detto a Keyboard, D-68) | le parole dal vivo restano del riconoscitore del telefono; l'audio si taglia **in una pausa prima dei ~35 s** (finestra del nano, da confermare sulla scheda ufficiale); il pezzo n si trascrive col nano mentre si parla nel n+1; il testo del nano sostituisce quello del telefono per quel pezzo; i pezzi aspettano in coda, in ordine |
| B9 | Pulizia (detto a Keyboard, D-68) | se il nano su Android ha la modalità `clean`, si usa quella e Aria corregge solo il vocabolario; altrimenti resta la pulizia completa di Aria («ehm» compresi) |
| B10 | Scelta del modello nella tastiera | solo il nano; in «Voce e Aria» un rimando all'installazione in PampAI, nessuna impostazione propria |

## C. Trascrizione lunga (P-10, bozza `P-10-trascrizione-lunga.md`)

| # | Domanda | Decisione |
|---|---|---|
| C1 | Durata massima | **24 ore** |
| C2 | Un pezzo forse pagato senza risposta | si decide **in Notes**, che passa la scelta a PampAI |
| C3 | Modello a pagamento con prezzo sconosciuto e nessun tetto | **chiede prima**, una volta per lavoro, **anche per i lavori in coda**, con l'opzione **«Non chiedere più»** |
| C4 | Finita la quota del servizio che dà i tempi per parola | **una notifica che fa scegliere cosa fare**: dentro l'app se è aperta, altrimenti notifica del telefono (le scelte: aspettare la quota, continuare senza tempi per parola, …) |
| C5 | Chi mostra l'avanzamento | **Notes** (aggiornamento dal vivo); PampAI solo la notifica muta quando Android la pretende |

## D. Aria nella tastiera trova le immagini (idea 2)

| # | Domanda | Decisione |
|---|---|---|
| D1 | Dove cerca | **Aria sceglie in base alla domanda**: ha sia lo strumento di ricerca web sia quello di ricerca nella galleria (MyCloud Gallery); **di serie sul web** |
| D2 | Costo della ricerca web | se un servizio che PampAI usa già dà la ricerca web **anche per le immagini**, va bene quello; altrimenti **solo un servizio gratuito**. Uso previsto basso |
| D3 | Le immagini scaricate | **si cancellano presto**: restano in PampAI solo finché si usano (al massimo un'ora), mai in galleria se non lo si chiede; sotto ogni immagine il sito da cui viene |
| D4 | Dove si chiede (detto a Keyboard, D-69) | dentro «Chiedi ad Aria» (stesso campo), anche il seguito di modifica |
| D5 | Inserimento (detto a Keyboard, D-69) | `commitContent` nei campi che accettano immagini; negli altri l'immagine va negli appunti e resta visibile sopra i tasti (pillola come «Incolla da Foto» di iOS) |
| D6 | Quando (detto a Keyboard, D-70) | tutte e due le idee **prima dell'uscita**, subito dopo appunti, strumenti di Aria e «Chiedi ad Aria» della tastiera |

Accordo tecnico con Fluid Keyboard (9/12): la tastiera legge una volta l'URI di `<pampai>.ai.result`, controlla lo
SHA-256, copia l'immagine nella sua cache e la espone dal suo provider in sola lettura per `commitContent` o per la
pillola degli appunti, poi chiama `image_edit_release`.

## E. Risposte di Alessio alle domande della proposta (9/12, verso le 15)

Le domande del § 4 di `proposta-r37-ia.md`.

| # | Domanda | Decisione |
|---|---|---|
| E1 | Ricerca immagini sul web | **Openverse più uno fra Brave Search e Tavily**, scelto verificando sul web. Il criterio: «a noi basta trovare che ci siano le immagini, e che la quota basti per 5 persone» (circa 10 ricerche al giorno a testa, circa 1.500 al mese). La carta di Brave va bene, purché i 5 $ al mese bastino per molte ricerche. La chiave è dell'utente, in PampAI, come le altre. **Scelto Brave Search** (proposta, P-35 § 3) |
| E2 | «Solo gratuiti» acceso e modifica delle foto | **resta spenta** (A) |
| E3 | Motore del nano | **ONNX Runtime**, salvo numeri diversi dalla prova |
| E4 | Scaricamento dei modelli | **Hugging Face**, revisione fissata e SHA-256 nel manifesto |
| E5 | MagicTouch | **al primo uso**, con l'avviso del peso |
| E6 | Ricerca nelle foto di MyCloud Gallery | **un sì una volta in PampAI** (A) |
| E7 | Trascrizione nella PampAI di prova | **come la vera**. «Per il testo non dovrebbe davvero cambiare se selezioniamo a pagamento o gratuito»: le prove di trascrizione usano modelli gratuiti; le prove a pagamento restano solo quelle delle foto, con Gemini |

## F. Da Pampa Notes (9/12)

- **Pezzo forse pagato:** per ogni lavoro Notes passa `on_unknown_charge: "stop" | "continue"` insieme al `budget` (la
  regola del suo `SpendingLedger.check`, errore `cloud_charge_unresolved`). Con un tetto: il pezzo resta contato come
  speso, i lavori a pagamento si fermano finché non si chiarisce, niente si rimanda da solo. Senza tetto: si va avanti
  col pezzo segnato «non chiarito». Nel contratto: `budget.onUnknownCharge` (proposta, P-36 § 5).
- **Quota finita (C4):** una terza scelta, **«Trascrivi qui col nano»**, solo se il nano è installato, coerente con «a un
  tocco, mai da solo». «Continua senza tempi per parola» costa poco a Notes: poi i tempi li chiede al computer di casa
  (`forced_alignment_v1`). Nel contratto: la scelta `device` (P-36 § 7).
- **Chi mostra la scelta:** per i lavori di Notes, la scheda nell'app e la notifica del telefono sono **di Notes**. PampAI
  espone lo stato con le scelte e accetta la risposta, così non arrivano due notifiche per la stessa lezione; PampAI
  mostra una sua notifica solo se l'app che chiama non lo fa. Nel contratto: `ui.choices` e `needsChoice` (P-36 § 4); il
  sì a una spesa resta comunque nel foglio di PampAI.
- **Due avvertenze sul nano**, dalle prove di Notes con Cohere sul companion:
  - i tempi per parola sbagliano di secondi, senza errori, se il tokenizer dei tempi (`alignment_tokenizer/`) non viene
    caricato: Transformers ripiega in silenzio su quello del testo. La conversione per Android deve includerlo (P-38 § 3,
    prova 8);
  - il nano mette le prime parole dentro il silenzio quando il pezzo comincia con circa 5 s di silenzio (il full no): per
    la dettatura e per i pezzi si taglia il silenzio in testa (P-38 § 4, P-39 § 3, P-36 § 3).

## G. Decisioni di Alessio sulle revisioni della proposta (9/12, verso le 16)

Dopo le revisioni di Opus e Sonnet e i rilievi delle app (cartella `revisioni/`).

| # | Domanda | Decisione |
|---|---|---|
| G1 | Brave con più persone (R-3, S-8) | **una chiave a testa**: ognuno ha la sua chiave gratuita, quindi 0 $. In più il **limite di spesa nel pannello di Brave** (trovato da Opus su un forum del personale: **da verificare nel pannello**). PampAI tiene il tetto di **1.000 al mese per telefono**. Niente scenario «chiave in comune a 0 $»: con una chiave in comune il costo può salire |
| G2 | «Non chiedere più» sul prezzo sconosciuto senza tetto (S-13, R-11) | **resta anche senza tetto**: è una scelta consapevole. Il foglio di PampAI dice chiaro che da quel momento la spesa non ha limite, e l'impostazione si rivede e si spegne in PampAI |
| G3 | «Solo gratuiti» e le chiavi Gemini e Groq con la fatturazione (R-4) | **la fatturazione si dice in «Chiavi»**: per ogni chiave Gemini o Groq l'utente dice una volta se ha la fatturazione attiva. Se sì, per i lavori lunghi e per le immagini conta come a pagamento (stima, tetto, conferma) e «Solo gratuiti» la tratta di conseguenza. Se non lo dice, vale la regola di oggi, ma per i lavori lunghi PampAI fa la domanda la prima volta |
| G4 | Il taglio della R37 (R-8) | **accolto**: P-38a è la prova del nano con i criteri di sì o no, P-38b il modulo; P-36 si divide in cloud (P-36a) e dispositivo (P-36b) |
| G5 | MyCloud Gallery: Aria cerca anche per persona? (rilievi della galleria) | **sì**, anche per persona («foto con Marco»): le foto trovate le vede solo l'utente, il servizio di Aria non riceve né volti né foto. La galleria non spegne i chip «Persona» per le richieste di Aria |
| G6 | MyCloud Gallery: la posizione nelle foto consegnate ad Aria | **strada (b) più (a)**: `withoutLocation` (o uno scopo «assistente») in `FluidMediaRequest` nella R37, rispettato sempre dalla galleria, e la ricodifica di PampAI come seconda cintura |

## H. Ultime decisioni di Alessio (9/12, verso le 16:30)

| # | Domanda | Decisione |
|---|---|---|
| H1 | Se la prova del nano (P-38a) va male (era il § 4.3 della proposta) | **la domanda è rimandata**: Alessio pensa che un modello così piccolo funzionerà. Se sul Tab S9 non regge, **si riprova sul suo telefono** (Galaxy S25) prima di decidere. Se regge solo per i lavori lunghi di Notes e non per la dettatura dal vivo, **le parti sul telefono non si mettono proprio**: il full resta nel companion di Notes sul PC |
| H2 | Il seguito di modifica dalla tastiera: «Applica» o parte da solo? | **parte da solo**: «chiediamo solo se viene verificato che ci potrebbe essere qualche problema, tipo tante generazioni vicine; di base non starei a chiedere, l'utente ha già accettato di pagare». **Dopo il sì all'app (Fluid Keyboard) PampAI non chiede più**, nemmeno coi modelli a pagamento, **salvo raffiche** (per esempio più di 3 modifiche in 5 minuti), **testi non fidati** (anche un'istruzione che viene da una pagina web) o **richieste in secondo piano**. `modifica_immagine` avvia la modifica vera come lavoro asincrono, fuori dai 120 s della domanda; resta il tetto di una modifica per domanda. Vale per la tastiera; **per MyCloud Gallery resta A2** (conferma ogni volta coi modelli a pagamento): Alessio può decidere più avanti di uniformare |
| H3 | Nella tastiera anche la ricerca web di testo? | **sì, nella stessa release**: per trovare la fonte di un'informazione o fare un controllo rapido dei fatti, anche con un messaggio già pronto. Gli strumenti web di testo che PampAI ha già entrano nella modalità degli strumenti della tastiera, insieme ai tre delle immagini; le pagine lette sono non fidate e non possono far partire modifiche né spese |
| H4 | Modifica dalla tastiera con un modello dal **prezzo sconosciuto** (V2-9 della verifica del giro 2, verso le 17) | **chiede il sì la prima volta per quel modello**, poi per quel modello non chiede più. Restano valide le altre eccezioni di H2: raffiche, contenuti non fidati, richieste non nate da un tocco |
| H5 | Fatturazione di una chiave Gemini o Groq: cosa vale la risposta «Non lo so» (V3-10 della verifica del giro 3, verso le 17:30) | **la chiave conta come a pagamento** per i lavori lunghi (stima e conferma) finché l'utente non lo dice; con «Solo gratuiti» acceso PampAI usa altri servizi gratuiti. Niente regola «un secondo "non so" vale "sì"» |

## I. La modifica delle foto: le due scelte del brief `.27a` (16/12/2026, col tool delle domande)

- **I1 · Il primo modello lo sceglie Alessio.** Anche quando c'è un solo modello adatto PampAI non lo prende da sé: porta
  a «Modifica delle foto», dove si vedono il servizio e il costo indicativo. Nessun cambio automatico dopo.
- **I2 · Una sola prova a pagamento, autorizzata.** Un invio con Gemini da MyCloud Gallery sul Tab S9, foto inventata,
  stima circa 0,04 USD. Nessuna ripetizione, nemmeno se fallisce o se l'esito è dubbio. Prima di spendere si ricontrollano
  prezzo e disponibilità: se sono cambiati si richiede il sì. Serve una chiave Gemini di Alessio con la fatturazione
  attiva, chiesta al momento con la richiesta dei segreti, mai in chat né nei file.
