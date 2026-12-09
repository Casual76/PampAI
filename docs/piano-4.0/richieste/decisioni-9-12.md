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

Fatto: oggi Gemini non ha un livello gratuito per l'uscita immagini; OpenRouter ha alcuni modelli `:free` che
modificano immagini (da verificare sul catalogo del momento).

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
