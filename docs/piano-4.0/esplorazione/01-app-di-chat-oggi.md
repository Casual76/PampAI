# 01 — Le app di chat oggi (ricognizione a dicembre 2026)

> Ricognizione fatta il 9 dicembre 2026 per PampAI 4.0. Riguarda **solo la chat normale** nelle app Android di ChatGPT, Claude e Gemini, con Le Chat (Mistral) e Perplexity dove servono.
>
> **Come leggerla.** Ogni funzione ha una stima di fattibilità per **un'app Android fatta da una persona sola, con le chiavi API dell'utente** (Gemini, OpenRouter, Groq):
> - **facile**: qualche giorno, solo lavoro sull'app, nessun servizio nuovo;
> - **media**: una o due settimane, serve una libreria o un pezzo di logica non banale;
> - **difficile**: si può fare, ma costa molto o dipende da cosa offrono le API;
> - **fuori portata**: servono server propri, modelli propri o accordi commerciali.
>
> **Limiti onesti.** Ho usato la ricerca web: pagine di aiuto e blog ufficiali, note di rilascio, articoli di stampa. Quasi sempre ho letto estratti delle pagine, non le pagine intere. Quando una cosa è confermata solo da terzi, o non l'ho trovata, lo scrivo. Alcuni nomi di modelli e prodotti del 2026 (per esempio «GPT-Live», «Gemini 4 Live», «Nano Banana 3», «Images 2.6») li ho visti solo in articoli o tracker: li riporto come li riportano loro.

---

## Quadro in breve

| | ChatGPT | Claude | Gemini | Le Chat / Vibe | Perplexity |
|---|---|---|---|---|---|
| Istruzioni personalizzate | sì | sì («preferenze del profilo») | sì («Istruzioni per Gemini») | sì | sì |
| Personalità / tono preimpostati | sì (preset di personalità) | stili (ora diventano «skills») | no come preset; Gem | non verificato | no |
| Progetti con istruzioni e file | sì | sì, con memoria propria | Gem (crearli solo dal web) | non verificato | Spaces |
| Memoria esplicita che l'utente vede e modifica | sì | sì, per argomenti | sì | sì (in uscita) | sì |
| Memoria implicita dalle chat passate | sì («Dreaming», giugno 2026) | sì, più ricerca nelle chat | sì («memoria», ex «past chats») | sì | sì |
| Chat temporanea / in incognito | sì | sì | sì | sì | sì |
| Grafici e visualizzazioni interattive in chat | sì (70+ concetti di matematica e scienze) | sì (visuals in linea, beta, solo web/desktop) | sì (dynamic view / visual layout, esperimenti) | non verificato | grafici semplici, non verificato |
| Canvas / artifacts su Android | canvas: «in arrivo» sul mobile | sì, scheda Artifacts | Canvas: apre progetti, creazione in parte | non verificato | no |
| Voce dal vivo dentro la chat | sì | sì (beta) | sì (Gemini Live, con fotocamera e schermo) | non verificato | sì |
| Ricerca web con fonti | sì, citazioni in linea e mappe | sì | sì | sì | è il prodotto |
| Rami di conversazione su Android | sì (pressione lunga) | modifica e rigenera | non confermato su Android | non verificato | no |

---

## 1. Identità e personalizzazione

### Cosa offrono

**ChatGPT.** Tre leve separate (pagina OpenAI Academy «Personalization», 10 aprile 2026):
- **Personalità preimpostate**: un menu con *Default* più alcune personalità con un nome. Le fonti non concordano sul numero: Tom's Guide ne conta otto, una guida su Substack sette. Cambiano **come** parla, non quello che sa.
- **Istruzioni personalizzate**: due campi, «cosa deve sapere di te» e «come vuoi che risponda». Si sommano alla personalità scelta.
- **Progetti**: cartelle con istruzioni proprie e file. Le istruzioni del progetto valgono solo lì dentro e **scavalcano** quelle globali. Sul telefono si crea un progetto con il «+».

**Claude** (centro assistenza Anthropic):
- **Preferenze del profilo**: un testo unico per tutto l'account, in Impostazioni.
- **Stili**: preset *Normal, Concise, Formal, Explanatory* più stili personali, creati descrivendoli o caricando esempi di scrittura. Novità: **gli stili stanno diventando «skills»**, richiamabili con un comando tipo `/concise-pirate-style`.
- **Progetti**: istruzioni, file, e ora una **memoria propria per progetto**, separata dalle altre. Il redesign dei progetti (fine 2026) li presenta come «conversazione» più che come cartella, con una libreria di file e artifacts.

**Gemini** (aiuto Google, febbraio e marzo 2026):
- **«Istruzioni per Gemini»**, nella pagina *Contesto personale*.
- **Gem**: assistenti personalizzati con istruzioni e file. Su Android **si usano ma non si creano**: si creano da gemini.google.com (9to5Google, marzo 2026). Nel codice dell'app Google di gennaio 2026 ci sono tracce della creazione su mobile, ma niente di ufficiale.
- I Gem **non vedono la memoria personale**.

**Perplexity**: *Spaces* per raggruppare ricerche e file per argomento. **Le Chat**: a maggio 2026 Mistral l'ha rinominata **Vibe**, con modalità Chat, Work e Code; da settembre 2026 la scheda Chat separata viene tolta e tutto è un'unica esperienza. Per la chat normale Mistral ormai insegue gli agenti.

### Cosa conta per PampAI

| Funzione | Esempio concreto | Fattibilità | Perché |
|---|---|---|---|
| Istruzioni personalizzate in due campi | «Chi sei / come rispondere» di ChatGPT | **facile** | Testo aggiunto al prompt di sistema. |
| Personalità preimpostate | 5–8 schede con nome, descrizione e un esempio di risposta | **facile** | Sono blocchi di prompt scritti bene. Il lavoro vero è scriverli e provarli con modelli diversi (Groq e OpenRouter reagiscono diversamente). |
| Stili di scrittura dall'esempio | Claude: «carica tre tuoi testi, crea lo stile» | **media** | Una chiamata al modello che riassume lo stile in istruzioni; poi è un preset come gli altri. |
| Profilo utente strutturato | nome, lavoro, lingua, cosa evitare | **facile** | Un modulo; diventa parte del prompt. |
| Progetti con istruzioni e file | Progetti di ChatGPT e Claude, Gem | **media** | Serve gestire file (testo, PDF) e decidere come metterli nel contesto: interi se piccoli, a pezzi se grandi. Il contesto lungo di Gemini aiuta molto. |
| Progetti con memoria propria | Claude, «project-only memory» di ChatGPT | **media** | Se la memoria è già fatta (sezione 2), è un filtro per progetto. |

---

## 2. Memoria

### Come funziona nelle app

**ChatGPT** (centro assistenza OpenAI e annuncio «Dreaming», 4 giugno 2026):
- Due tipi: **memorie salvate** (cose che hai chiesto di ricordare, o che il modello ha deciso di salvare) e **cronologia delle chat** (cose dedotte dalle chat passate).
- **«Dreaming»**: dal giugno 2026 un processo in background riordina e aggiorna la memoria dalle chat. OpenAI parla di richiamo dei fatti salito dal 41,5% all'82,8% (dati interni, non verificati da terzi). C'è una **pagina riassunto** dove vedere e correggere cosa ha imparato. Tom's Guide segnala che **OpenAI ammette che la pagina non mostra tutto**.
- Controlli: «Ricorda che…» e «Dimentica che…» nella chat; elenco in Impostazioni › Personalizzazione › Gestisci memorie, con **ricerca, ordinamento, priorità automatica e cronologia delle versioni** (secondo piano e piattaforma). Cancellare una chat **non** cancella le memorie nate da lei.
- **Chat temporanea**: non legge e non scrive la memoria.
- **Memoria solo del progetto**: c'è, ma le fonti si contraddicono su chi la ha (TechRadar: consumer, prima su web; OpenAI Academy: solo Business ed Enterprise).

**Claude** (centro assistenza Anthropic, articolo 11817273):
- Attiva di default su Free, Pro, Max e Ultra, anche su Android con l'app aggiornata.
- Salva la memoria **per argomenti durante la chat**, non riassumendo dopo. In Impostazioni › Memoria si leggono e si modificano gli argomenti.
- **Ricerca nelle chat passate** (piani a pagamento): Claude cerca da solo nelle vecchie chat quando serve; nei progetti cerca solo dentro il progetto.
- **Incognito** (icona del fantasma) e **memoria spenta per una sola chat**.
- **Importare ed esportare la memoria** da e verso altri assistenti.

**Gemini** (aiuto Google e blog, agosto 2025 → marzo 2026):
- «Le tue chat passate con Gemini», attivo di default, poi esteso agli utenti gratuiti (febbraio 2026) e rinominato **«memoria»** (marzo 2026), con **importazione** delle memorie da altre app.
- *Personal Intelligence*: usa anche app Google collegate (Gmail, ecc.), solo se l'utente le collega.
- Non vale nei Gem, in Gemini Live e nella generazione di immagini.

**Le Chat** (settembre 2025): registro delle memorie da modificare o cancellare, incognito, «dimentica». Oggi i documenti Mistral la chiamano **funzione legacy**. **Perplexity** (novembre 2025): memoria sintetizzata in automatico, separata dalla cronologia; si spegne, e l'incognito la disattiva.

### Lo schema comune

1. Il modello **propone o salva** fatti brevi («vive a Firenze», «preferisce risposte corte»).
2. L'utente li **vede in un elenco**, li corregge, li cancella.
3. C'è sempre un modo per **non usarla** (chat temporanea o incognito).
4. Le app più nuove aggiungono un **riassunto automatico** dalle chat passate e la **ricerca nelle chat**: è la parte più potente e anche la meno trasparente.

### I file di identità e memoria degli agenti

| File | Dove | Chi lo scrive | Cosa contiene | Garanzie |
|---|---|---|---|---|
| `SOUL.md` | OpenClaw (ex Clawdbot/Moltbot) | utente, e spesso l'agente stesso | personalità, tono, limiti | caricato a ogni sessione; nessuna protezione nativa se l'agente lo riscrive |
| `USER.md` | OpenClaw | utente e agente | profilo dell'utente, preferenze stabili, progetti in corso | tetto di 4.000 caratteri |
| `IDENTITY.md` | OpenClaw | agente/utente | nome e identità dell'agente | — |
| `AGENTS.md` | OpenClaw, Codex, molti strumenti | utente | regole di comportamento, come usare la memoria | OpenClaw lo carica sempre; Codex taglia oltre 32 KiB (secondo Mem0) |
| `MEMORY.md` + `memory/AAAA-MM-GG.md` | OpenClaw | agente | note del giorno, poi distillate in una memoria lunga | facoltativo; i file di avvio sono tagliati oltre 20.000 caratteri |
| `CLAUDE.md` | Claude Code | utente | istruzioni del progetto | la documentazione dice che sono **contesto, non regole imposte**: per bloccare davvero un'azione servono gli hook |
| memoria automatica (`MEMORY.md` come indice) | Claude Code | il modello | correzioni e preferenze che l'utente ha dato | attiva di default, si spegne; il modello salva solo ciò che sembra stabile |
| Memories di Codex (`~/.codex/memories/`) | Codex | il modello | note generate dai compiti passati | **spente di default**; OpenAI le chiama «stato generato», toglie i segreti, consiglia di rileggerle prima di condividerle |

**Rischi documentati.** Una nota della Cloud Security Alliance (giugno 2026) e un articolo su arXiv mostrano che **avvelenare `SOUL.md` e `MEMORY.md`** funziona: un testo letto dal web o da un file può finire nella memoria e da lì nel contesto di tutte le sessioni dopo. Nell'esperimento citato, gli attacchi sulla memoria passano dal 10% al 74,4% di successo dopo l'avvelenamento, e nessuna difesa da sola li ferma. Palo Alto Networks nota che in OpenClaw ciò che arriva dal web, dall'utente e dagli strumenti viene salvato **allo stesso modo, senza livelli di fiducia né scadenza**.

### Si porta bene in un'app di chat per tutti?

Sì, **l'idea**; no, **i file grezzi**.

- **Buona idea**: separare *chi è Aria* (anima), *chi è l'utente* (profilo), *cosa ricorda* (memoria) e *regole della casa*. È chiaro anche per chi non sa niente di agenti, se mostrato come tre schermate: «Aria», «Tu», «Ricordi».
- **Da non copiare**: far riscrivere al modello la propria anima liberamente. Le app commerciali **non lo fanno**: la personalità la sceglie l'utente; il modello scrive solo nella memoria, a voci brevi, visibili e cancellabili.
- **Garanzie da mettere**: ogni ricordo nuovo si vede (un avviso tipo «Ricordo salvato» nella chat, come fa ChatGPT); niente ricordi da testo che viene dal web o da file allegati senza conferma; un tetto di dimensione; un'esportazione in Markdown (così l'idea dei file resta, ma come vista, non come meccanismo).

| Funzione | Fattibilità | Perché |
|---|---|---|
| Memoria esplicita: «ricorda / dimentica», elenco modificabile | **facile–media** | Una tabella Room e uno strumento (tool call) «salva ricordo». Con modelli che non supportano bene gli strumenti (alcuni su Groq) serve un ripiego: un secondo passaggio che estrae i ricordi. |
| Avviso «Ricordo salvato» nella chat, con annulla | **facile** | Puro lavoro di interfaccia. |
| Chat temporanea / incognito | **facile** | Un interruttore che salta lettura e scrittura della memoria e non salva la chat. |
| Ricerca nelle chat passate fatta dal modello | **media** | Ricerca testuale (FTS di Room) esposta come strumento. Con gli embedding di Gemini si fa anche ricerca per significato, ma costa chiamate sulla chiave dell'utente. |
| Riassunto automatico «alla Dreaming» | **media–difficile** | Va fatto in background (WorkManager), consuma token dell'utente, e va reso trasparente. Rischio di ricordi sbagliati. |
| Importare la memoria da ChatGPT/Claude/Gemini | **facile** | Le app permettono di esportare; basta incollare il testo e farlo spezzare in voci. |
| File `SOUL.md`/`USER.md`/`MEMORY.md` visibili ed esportabili | **facile** | Generati dalle tabelle; utili a chi è curioso, non obbligatori. |

---

## 3. Visualizzazione nella chat

### Cosa mostrano oggi

- **Markdown ricco, tabelle, codice evidenziato, LaTeX**: ormai la base in tutte e tre le app. Non ho trovato pagine ufficiali che lo descrivano su Android: è un dato di uso comune, non una novità 2026.
- **Grafici e visuals interattivi in linea**
  - **ChatGPT** (10 marzo 2026, tutti i piani): spiegazioni visive interattive per **oltre 70 concetti** di matematica e scienze (Pitagora, legge di Coulomb, interesse composto…), con cursori per cambiare le variabili.
  - **Claude** (12 marzo 2026, beta, tutti i piani): **grafici, diagrammi e piccole interfacce in HTML/SVG** dentro la risposta, con passaggio del mouse, pulsanti e cursori; esportabili in .svg o .html. Sono **temporanei**, separati dagli artifacts. Secondo la stampa **solo su web e desktop**: su Android non è confermato.
  - **Gemini** (novembre 2025, esperimenti): **dynamic view** (Gemini progetta e scrive un'interfaccia apposta per la domanda) e **visual layout** (impaginazione tipo rivista con cursori e filtri). Vanno attivati a mano; su Android non ho trovato conferma.
- **Artifacts / Canvas**
  - **Claude**: artifacts (pagine HTML, React, documenti, SVG, Mermaid) visibili e creabili su Android dal 2025; dal **20 novembre 2026** l'app mobile ha una **scheda Artifacts** nella barra in basso (su Android con design Material 3 Expressive). Gli artifacts possono anche chiamare Claude da dentro (`window.claude.complete`).
  - **ChatGPT**: canvas su web e desktop esegue HTML/React in una sandbox; la pagina di aiuto dice ancora **«in arrivo sul mobile»** (iOS e Android).
  - **Gemini**: Canvas crea pagine web, quiz, infografiche; l'app mobile **apre** progetti Canvas e Google ha provato l'anteprima dentro l'app; i link condivisi si aprono solo sul web (fonti 2025, nessuna conferma 2026).
- **Schede ricche nella ricerca** (ChatGPT): **mappe** su iOS e Android quando serve, immagini in alto, ristoranti con pulsante di prenotazione, schede per meteo, borsa, sport, notizie.

### Come li mettono in sicurezza

- **Claude**: ogni artifact gira in un **iframe isolato su un altro dominio**, con **Content Security Policy** severa: niente `fetch()` verso API esterne, accesso limitato a `localStorage`. Lo scopo dichiarato da Anthropic è proteggere la sessione principale dell'utente. Su Cowork le segnalazioni dicono che **tutto il traffico in uscita è bloccato**.
- **ChatGPT canvas**: «sandbox» in cui funzionano i pacchetti npm; i dettagli sulla rete non li ho trovati.
- **Gemini Canvas**: non ho trovato dettagli tecnici pubblici.

### Cosa conta per PampAI

| Funzione | Fattibilità | Perché |
|---|---|---|
| Markdown completo, tabelle scorrevoli, codice con evidenziazione e copia | **facile–media** | Librerie Compose/Android esistono; il lavoro è sul rendering **durante lo streaming** (Markdown a metà) e sulle tabelle larghe. |
| LaTeX | **media** | Servono una libreria nativa o una WebView con KaTeX; difficile farlo bene nel mezzo del testo. |
| Mermaid | **media** | WebView isolata con mermaid.js incluso nell'app; si mostra a fine blocco. |
| **Grafici dai dati** | **media** | Il modo più sicuro: il modello restituisce **JSON** (tipo, serie, etichette) e l'app disegna con una libreria nativa. Nessun JavaScript arbitrario, funziona con tutti i modelli. |
| Visuals interattivi in HTML in linea (alla Claude) | **media–difficile** | WebView in un riquadro con JavaScript, **senza rete**, senza accesso a file e ponti Java, origine nulla. Il difficile è l'altezza automatica, le prestazioni con più riquadri in una chat e la qualità dell'HTML con modelli piccoli. |
| Artifacts a schermo intero (pagine HTML/React) | **media** | Stessa sandbox, a tutta pagina; React richiede di includere React/Babel nell'app. Condivisione come file .html: facile. |
| Artifacts che chiamano il modello da dentro | **difficile** | Bisogna esporre un ponte controllato verso la chiave dell'utente; rischio di consumo e di abuso. Da rimandare. |
| Mappe e schede (meteo, luoghi) | **difficile** | Servono API di terzi (mappe, meteo) con chiavi e quote; si può fare solo per casi semplici. |

---

## 4. Interfaccia e animazioni su Android

### Cosa ho trovato

- **Barra in basso e struttura.** Claude (20 novembre 2026): schede Chat, Progetti, Code, Artifacts; su Android design Material 3 Expressive, con un difetto segnalato sul gesto «indietro» predittivo. ChatGPT (2 dicembre 2026, solo secondo Releasebot): app mobile rinnovata con **preferiti fissati** e una scheda «Altro».
- **Rami e modifica.** ChatGPT su Android: **pressione lunga su un messaggio → «Ramifica in una nuova chat»** (TechRadar), dopo il lancio su web a settembre 2025. Modificare un messaggio crea un nuovo ramo. Ci sono segnalazioni di errori di permesso sui rami.
- **Suggerimenti del prossimo messaggio.** ChatGPT (4 dicembre 2026, Pro): *composer predictions*, il prossimo messaggio suggerito si accetta con la **barra spaziatrice** sul telefono. Gemini ha provato domande di seguito suggerite (APK di settembre 2025), toccandole finiscono nel campo di testo.
- **Ragionamento visibile.** Gemini: «Mostra ragionamento» si apre in linea sopra la risposta; una beta lo sposta in un **foglio dal basso**. Da luglio 2026 il selettore offre un solo livello «Extended Thinking», e una **notifica** quando il ragionamento lungo finisce (9to5Google, 27 luglio 2026).
- **Come arriva il testo.** Nessuna fonte ufficiale descrive l'animazione di ChatGPT o Claude. Il modello che si vede in giro (LibreChat «smooth streaming», Streamdown, componenti 21st.dev): **dissolvenza parola per parola**, niente cursore lampeggiante quando c'è la dissolvenza, **nessuna animazione dentro codice, formule e tabelle**, **livellamento** dei pezzi che arrivano a scatti, rispetto della preferenza «riduci animazioni». Un articolo di Smashing Magazine (maggio 2026) insiste sulla **stabilità del layout** durante lo streaming.
- **Aptica.** ChatGPT Android ha un interruttore apposito (Personalizzazione), visibile solo da Android 12 e solo se il telefono supporta i suoi schemi di vibrazione.
- **Voce dentro la chat.** ChatGPT da novembre 2025: la voce non apre più la schermata della sfera blu, si parla **nella chat** e si vedono testo e immagini; la vecchia modalità separata resta nelle impostazioni. Claude: icona a onda accanto al microfono, scelta della voce e della velocità.
- **Dettatura dal vivo.** ChatGPT (novembre 2026, secondo Releasebot): dettatura in tempo reale su tutti i piani; tolto il limite di 10 minuti (note ufficiali).
- **Stato vuoto, ricerca nelle chat, cartelle, temi.** Esistono in tutte e tre, ma non ho trovato fonti 2026 che li descrivano nel dettaglio su Android.

### Cosa conta per PampAI

| Funzione | Fattibilità | Perché |
|---|---|---|
| Testo a dissolvenza per parola, con livellamento | **media** | In Compose si fa animando solo le parole nuove. Va escluso il codice, va limitato il lavoro a ogni token per non scattare. |
| Scorrimento «intelligente» | **facile–media** | Segue la risposta solo se l'utente è in fondo; pulsante «vai giù» se ha scrollato su. Errore comune dei client grezzi. |
| Indicatore «sta pensando» e ragionamento richiudibile | **facile** | Gemini e alcuni modelli OpenRouter restituiscono il ragionamento o un riassunto; se non c'è, solo l'indicatore con il tempo trascorso. |
| Rigenera, modifica, rami con frecce ‹ 1/3 › | **media** | Il salvataggio a albero dei messaggi è il pezzo vero; l'interfaccia è poi semplice. |
| Azioni sul messaggio (copia, condividi, leggi ad alta voce, seleziona testo, 👍/👎) | **facile** | Lavoro di interfaccia. |
| Suggerimenti di seguito (2–3 chip sotto la risposta) | **facile–media** | Una chiamata breve a un modello veloce (Groq è perfetto) dopo la risposta; da poter spegnere perché consuma token. |
| Aptica leggera (invio, fine risposta, pressione lunga) | **facile** | API standard di Android; con interruttore. |
| Stato vuoto con saluto e suggerimenti iniziali | **facile** | Statici o personalizzati dalla memoria. |
| Ricerca nelle chat, cartelle/progetti, preferiti | **facile–media** | FTS di Room. |
| Temi, colori dinamici Material You | **facile** | Già nativo in Compose. |
| Notifica quando una risposta lunga finisce in background | **media** | Servizio in primo piano o WorkManager; attenzione alle regole di Android sui servizi. |
| Voce dal vivo con animazione | vedi sezione 5 | |

---

## 5. Capacità di chat normale

| Capacità | ChatGPT | Claude | Gemini | Fattibilità per PampAI | Perché |
|---|---|---|---|---|---|
| **Ricerca web con fonti** | citazioni in linea, pannello Fonti, mappe, immagini | sì, anche in voce | sì (Google) | **facile con Gemini, media in generale** | Gemini ha il *grounding* con Google Search nell'API, con le fonti. Per OpenRouter/Groq serve un motore di ricerca esterno con chiave sua (o i modelli «online» di OpenRouter). Le citazioni vanno disegnate come chip numerati. |
| **Lettura di file e immagini** | sì | sì | sì | **facile–media** | Immagini e PDF li leggono direttamente Gemini e molti modelli OpenRouter; per Groq solo modelli con visione. Serve sapere quale modello accetta cosa. |
| **Generazione di immagini** | sì, con modifica di zone e scheda Immagini | non ho trovato una generazione di immagini nativa | sì, «Nano Banana 3» (8 dic. 2026, secondo un tracker) con galleria e modifica per oggetto | **media** | Le API di Gemini per le immagini (e alcuni modelli su OpenRouter) lo permettono. Una galleria è facile; la modifica a zone è difficile. |
| **Dettatura** | dal vivo, senza limite di 10 minuti | sì | sì | **facile** | Riconoscimento vocale di Android, gratis e sul telefono. Meglio: trascrizione con Whisper su Groq (veloce ed economica). |
| **Conversazione vocale dal vivo** | «GPT-Live» nella chat; il 11/12/2026 tolte le vecchie voci (pagina di aiuto) | beta, tutti i piani, con ricerca web | Gemini Live con fotocamera e schermo; anche in Android Auto | **media** (a turni) / **difficile** (dal vivo) | A turni: dettatura → modello → sintesi vocale di Android, con un'animazione che segue il volume. Dal vivo: la Live API di Gemini esiste, ma audio bidirezionale, interruzioni e consumo sono un lavoro grande. |
| **Condivisione** | link pubblico, anche di una sola risposta | link | link | **facile** come file/testo/immagine; **fuori portata** come link pubblico | Un link pubblico richiede un server. Si può condividere come immagine, PDF, Markdown o HTML. |
| **Esportazione** | zip via email | sì | via Google Takeout | **facile** | Esportazione locale in JSON/Markdown. |
| **Risposte lunghe e «deep research» leggera** | versione leggera dal 2025, 5 al mese gratis | ricerca | Deep Research | **media** | Un ciclo: piano → 5–10 ricerche → lettura → rapporto con fonti. Con Gemini e il grounding si fa; costa token all'utente e va mostrato il progresso. |
| **Canvas per scrivere/modificare un testo lungo** | canvas (non su mobile) | artifacts | Canvas | **media** | Un editor a tutto schermo dove il modello modifica sezioni; utile per lettere ed email. |

---

## 6. Cosa fa davvero la differenza

Le recensioni 2026 che ho trovato non confrontano mai direttamente le app ufficiali con i client a chiave propria (BYOK). Il confronto Zemith di novembre 2026 elenca solo Chatbox, LobeHub e Zemith come client BYOK con app Android vere, e TypingMind non ha un'app per telefono: **lo spazio su Android è quasi vuoto**. I punti sotto vengono da ciò che le recensioni lodano delle app ufficiali, da cosa i giornali raccontano come «novità che cambia l'uso», e da cosa manca a un client grezzo.

1. **Ti conosce.** Memoria visibile e correggibile + istruzioni: non devi rispiegare chi sei (ChatGPT, Claude, Gemini; tutte hanno investito nel 2026).
2. **Ha un carattere scelto da te.** Personalità e stili invece del tono piatto dell'API.
3. **Ti dà le fonti.** Ricerca web con citazioni toccabili, non testo senza prove.
4. **Ti fa vedere le cose.** Tabelle, formule, grafici e visual interattivi (ChatGPT e Claude a marzo 2026, Gemini prima).
5. **Si legge bene mentre arriva.** Streaming morbido, layout che non salta, scorrimento che non ti strappa via.
6. **Ti lascia tornare indietro.** Modifica, rigenera, rami (su Android ChatGPT li ha portati nel 2026).
7. **Parla.** Dettatura dal vivo e voce dentro la chat.
8. **Capisce file e foto.** Scatta una foto, allega un PDF, chiedi.
9. **Fa immagini.** E le modifica a voce.
10. **Ti suggerisce cosa chiedere.** Chip di seguito e stato vuoto con idee.
11. **Tiene in ordine.** Progetti, ricerca nelle chat, preferiti fissati.
12. **Rispetta la privacy quando vuoi.** Chat temporanea, memoria spegnibile.
13. **Produce cose da tenere.** Artifacts/canvas: una pagina, un quiz, una tabella da riusare.
14. **Si condivide facilmente.** Risposta o chat in un tocco.
15. **Pensa quando serve.** Ragionamento visibile e scelta tra veloce e approfondito, con avviso quando ha finito.

**Dove una app BYOK può vincere** (non dalle recensioni, ma dai limiti che le recensioni stesse segnalano): scelta libera fra molti modelli nella stessa chat, nessun limite di messaggi oltre al proprio credito, memoria **del tutto trasparente** (la pagina di ChatGPT «non mostra tutto»), nessun dato sul server dell'app, funzioni che le app ufficiali tengono solo su web (canvas di ChatGPT, visuals di Claude, creazione dei Gem).

---

## Fonti

Consultate tra il 9 dicembre 2026 e i giorni immediatamente precedenti, tramite ricerca web. Le date sono quelle indicate dalle fonti o dalla stampa; «s.d.» = data non visibile.

### Ufficiali

**OpenAI**
- ChatGPT release notes — https://help.openai.com/en/articles/6825453-chatgpt-release-notes (voci del 2 e 4 dicembre 2026, 18 novembre 2026)
- OpenAI Academy, Personalization — https://openai.com/academy/personalization (10 aprile 2026)
- Customizing your ChatGPT personality — https://help-lb.openai.com/en/articles/11899719-customizing-your-chatgpt-personality (s.d.)
- Memory FAQ / Memory in ChatGPT — https://help.openai.com/en/articles/8590148-memory-faq (s.d., aggiornata 2026)
- How does memory use past conversations — https://help.openai.com/en/articles/10303002-how-does-memory-use-pastconversations (s.d.)
- ChatGPT memory «Dreaming» — https://openai.com/index/chatgpt-memory-dreaming (giugno 2026)
- Temporary chat — https://help.openai.com/en/articles/8983136-what-is-chatgpt-temporary-chat (s.d.)
- Projects in ChatGPT — https://help.openai.com/en/articles/10169521-projects-in-chatgpt (s.d.)
- OpenAI Academy, Projects — https://academy.openai.com/public/resources/projects (s.d.)
- Canvas — https://help.openai.com/en/articles/9930697-what-is-the-canvas-feature-in-chatgpt-and-how-do-i-use-it (s.d.; dice «coming soon» per il mobile)
- New ways to learn math and science in ChatGPT — https://openai.com/index/new-ways-to-learn-math-and-science-in-chatgpt (10 marzo 2026)
- ChatGPT search — https://help.openai.com/en/articles/9237897-chatgpt-search (s.d.); Introducing ChatGPT search — https://openai.com/index/introducing-chatgpt-search/ (ottobre 2024)
- ChatGPT Voice FAQ — https://help.openai.com/en/articles/20001274-chatgpt-voice-mode-faq (2026)
- Images in ChatGPT — https://help.openai.com/en/articles/11084440-images-chatgpt ; Editing images — https://help.openai.com/en/articles/9055440-editing-your-images-with-chatgpt-images (2026)
- Shared links / data export — https://help.openai.com/en/articles/7925741 ; https://help.openai.com/en/articles/7943616 (s.d.)
- Haptic feedback in the ChatGPT Android app — https://help.openai.com/en/articles/8144762-haptic-feedback-in-the-chatgpt-android-app (aggiornata circa ottobre 2026)
- Codex Memories — https://developers.openai.com/codex/memories (2026)

**Anthropic**
- Memoria e ricerca nelle chat — https://support.claude.com/en/articles/11817273 (versioni 2026)
- Stili / passaggio alle skills — https://support.claude.com/en/articles/10181068-styles-are-moving-to-skills (2026)
- Funzioni di personalizzazione — https://support.claude.com/en/articles/10185728-understanding-claude-s-personalization-features (s.d.)
- Voice mode — https://support.claude.com/en/articles/11101966-use-voice-mode (2026)
- Projects redesigned — https://claude.com/resources/articles/projects-redesigned (2026)
- Build artifacts — https://claude.com/resources/articles/build-artifacts (2026)
- Artifacts generally available — https://www.anthropic.com/news/artifacts (2024)
- Claude Code memory / CLAUDE.md — https://code.claude.com/docs/en/memory (2026)

**Google**
- Memoria delle chat passate — https://support.google.com/gemini/answer/16598469 ; https://support.google.com/gemini/answer/16413516 (2026)
- Temporary Chats e personalizzazione — https://blog.google/products/gemini/temporary-chats-privacy-controls/ (agosto 2025)
- Make the switch: bring your AI memories — https://blog.google/innovation-and-ai/products/gemini-app/switch-to-gemini-app/ (marzo 2026)
- Canvas — https://support.google.com/gemini/answer/16047321 (s.d.); https://gemini.google/ag/overview/canvas/
- Generative UI — https://research.google/blog/generative-ui-a-rich-custom-visual-interactive-user-experience-for-any-prompt/ (novembre 2025)
- Gemini Live con fotocamera e schermo — https://blog.google/products/gemini/gemini-live-android-tips/ (2025)
- App mobile Gemini — https://support.google.com/gemini/answer/14554984 (s.d.)

**Mistral, Perplexity, OpenClaw**
- Mistral, Memories — https://mistral.ai/news/le-chat-mcp-connectors-memories (settembre 2025)
- Mistral, Le Chat diventa Vibe — https://help.mistral.ai/en/articles/682992-le-chat-is-now-vibe ; https://docs.mistral.ai/resources/release-note/2026-05-28-vibe-unified-agent-launch (28 maggio 2026); https://docs.mistral.ai/resources/release-note/2026-09-22-a-simpler-vibe-experience (22 settembre 2026)
- Perplexity, Introducing AI assistants with memory — https://www.perplexity.ai/hub/blog/introducing-ai-assistants-with-memory (novembre 2025)
- OpenClaw, Agent workspace — https://docs.openclaw.ai/concepts/agent-workspace (2026)
- NVIDIA NemoClaw, Workspace files — https://docs.nvidia.com/nemoclaw/manage-sandboxes/workspace-files (2026)

### Di terzi

- Releasebot, ChatGPT updates dicembre 2026 — https://releasebot.io/updates/openai/chatgpt (dicembre 2026)
- Tom's Guide, personalità di ChatGPT — https://www.tomsguide.com/ai/chatgpt/chatgpt-can-act-like-different-assistants-heres-how-to-use-each-one (2026)
- Tom's Guide, la nuova memoria non mostra tutto — https://tomsguide.com/ai/chatgpts-new-memory-builds-a-profile-of-you-on-its-own-and-openai-admits-you-cant-see-all-of-it (giugno 2026)
- Engadget e Digital Trends su «Dreaming» — https://engadget.com/2187811/chatgpt-s-memory-is-getting-better-especially-if-you-re-on-the-free-tier ; https://www.digitaltrends.com/computing/chatgpt-is-getting-better-at-memorizing-your-life-so-your-chats-dont-sound-strange/ (giugno 2026)
- TechRadar, memoria solo del progetto — https://www.techradar.com/ai-platforms-assistants/chatgpt/chatgpt-project-only-memory-is-live-and-it-might-change-how-you-work-with-ai (2025)
- TechRadar, rami su iOS e Android — https://techradar.com/ai-platforms-assistants/chatgpt/the-chatgpt-app-just-got-a-big-upgrade-on-ios-and-android-to-stop-your-chats-spiraling-out-of-control (2026)
- TechCrunch e MacRumors, voce dentro la chat — https://techcrunch.com/2025/11/25/chatgpts-voice-mode-is-no-longer-a-separate-interface/ ; https://www.macrumors.com/2025/11/26/chatgpt-voice-mode-update-seamless-chat/ (novembre 2025)
- TechCrunch, visuals di matematica e scienze — https://www.techcrunch.com/2026/03/10/chatgpt-can-now-create-interactive-visuals-to-help-you-understand-math-and-science-concepts (10 marzo 2026)
- The New Stack, visuals interattivi di Claude — https://thenewstack.io/anthropics-claude-interactive-visualizations/ (marzo 2026); Winbuzzer — https://winbuzzer.com/2026/03/13/claude-now-builds-interactive-charts-and-diagrams-in-chat-xcxwbn/ (13 marzo 2026)
- Design Compass, redesign mobile di Claude — https://designcompass.org/en/2026/11/23/claude-mobile-app-tab-bar-redesign/ (23 novembre 2026); Runtimewire — https://runtimewire.com/article/claude-mobile-redesign-code-projects-artifacts-tab-bar (novembre 2026); MacObserver, Material 3 Expressive — https://www.macobserver.com/?p=496231 (s.d.)
- Coursera, canvas solo web/desktop — https://www.coursera.org/articles/canvas-chatgpt (marzo 2026)
- Simon Willison, CSP e iframe — https://simonwillison.net/2026/Apr/3/test-csp-iframe-escape/ (3 aprile 2026); How Anthropic built artifacts — https://simonwillison.net/2024/Aug/28/how-anthropic-built-artifacts (2024)
- GitHub, artifacts di Cowork senza rete — https://github.com/anthropics/claude-code/issues/49182 (2026)
- 9to5Google, past chats gratis — https://9to5google.com/2026/02/26/gemini-past-chats-free/ (26 febbraio 2026)
- 9to5Google, Gem su mobile — https://9to5google.com/2026/03/25/gemini-gems-free-mobile/ (25 marzo 2026); Jetstream, creazione Gem su Android in arrivo — https://jetstream.blog/en/android-gemini-app-gem-creation-soon/ (gennaio 2026)
- 9to5Google, notifiche del ragionamento — https://9to5google.com/2026/07/27/gemini-app-thinking-notifications/ (27 luglio 2026)
- Android Authority, suggerimenti di seguito in Gemini — https://www.androidauthority.com/google-gemini-follow-up-question-suggestions-3595747/ (settembre 2025); UI del ragionamento — https://www.androidauthority.com/gemini-ui-changes-apk-teardown-3650199 (2026)
- Android Authority, Canvas su Android — https://www.androidauthority.com/gemini-canvas-create-3586533/ ; https://www.androidauthority.com/gemini-canvas-previews-3577374/ (2025)
- 9to5Google, dynamic view / visual layout — https://9to5google.com/2025/11/25/gemini-generative-uis-apps/ (25 novembre 2025)
- Momentic, cronologia Gemini (Gemini 4 Live 2/12, Nano Banana 3 8/12/2026) — https://momenticmarketing.com/ai-platforms/gemini (dicembre 2026, tracker non ufficiale)
- Android Authority, Android Drop di dicembre — https://www.androidauthority.com/google-december-android-drop-all-new-features-3741530/ (1 dicembre 2026)
- Android Authority, ChatGPT Images 2.5 — https://www.androidauthority.com/openai-chatgpt-images-2-5-model-3709062/ (9 settembre 2026)
- TechCrunch, deep research leggera — https://techcrunch.com/2025/04/24/openai-rolls-out-a-lightweight-version-of-its-chatgpt-deep-research-tool/ (aprile 2025)
- The Decoder, Le Chat diventa Vibe — https://the-decoder.com/mistral-rebrands-lechat-as-vibe-betting-its-chatbots-future-is-as-a-full-blown-work-agent/ (maggio 2026)
- Android Police, da Gemini a Claude su Android — https://www.androidpolice.com/switched-from-gemini-to-claude-on-android-and-trade-offs-surprised-me/ (2026)
- Tom's Guide, «uso ChatGPT ogni giorno ma Gemini e Claude lo battono» — https://tomsguide.com/ai/i-use-chatgpt-every-day-but-gemini-and-claude-keep-beating-it-in-these-key-areas (2026)
- Zemith, client BYOK su telefono — https://www.zemith.com/contents/best-byok-ai-chat-apps (novembre 2026; è uno dei prodotti confrontati)
- LibreChat, smooth streaming — https://www.librechat.ai/docs/features/smooth_streaming (2026); Streamdown, animazione — https://streamdown.ai/docs/animation (2026); Smashing Magazine, interfacce stabili per lo streaming — https://smashingmagazine.com/2026/05/designing-stable-interfaces-streaming-content/ (maggio 2026)
- Cloud Security Alliance, nota su OpenClaw e prompt injection indiretta — https://labs.cloudsecurityalliance.org/wp-content/uploads/2026/06/CSA_research_note_openclaw_indirect_prompt_injection_20260613-csa-styled.pdf (13 giugno 2026)
- arXiv, stato persistente di OpenClaw — https://arxiv.org/pdf/2604.04759 (aprile 2026)
- Palo Alto Networks, OpenClaw/Moltbot — https://www.paloaltonetworks.com/blog/network-security/why-moltbot-may-signal-ai-crisis/ (2026)
- Mem0, memoria in Codex CLI — https://mem0.ai/blog/how-memory-works-in-codex-cli (2026)

### Non confermato o in conflitto

- Numero esatto delle personalità di ChatGPT (sette o otto).
- Chi ha la «memoria solo del progetto» in ChatGPT e se c'è su Android.
- Visuals in linea di Claude e dynamic view di Gemini **su Android**.
- Canvas di ChatGPT sul mobile (la pagina ufficiale dice ancora «in arrivo»).
- Creazione dei Gem nell'app Android.
- Il rinnovo mobile di ChatGPT del 2 dicembre 2026 (solo Releasebot).
- I nomi «Gemini 4 Live» e «Nano Banana 3» (solo un tracker); la versione esatta di ChatGPT Images (2.5 o 2.6).
- Come ChatGPT, Claude e Gemini animano davvero il testo che arriva: nessuna fonte ufficiale.
