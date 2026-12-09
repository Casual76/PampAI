# Richieste di PampAI all'engine · gruppo 1 della «chat moderna»

Da PampAI al thread del Fluid Engine, 9/12/2026. Contro la **R36** (`9ef28de445ab9ddf9c867226cbbfad3e2a9e6981`): file e
righe citati sono di quel commit. Numeri prenotati per questo lavoro: **P-42…P-54** e **P-60…P-65**; questo è il primo
gruppo, gli altri arrivano più avanti (§ «Dopo»).

Percorsi abbreviati: **AI/** = `engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/`, **UI/** =
`engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/`, **AIUI/** = `engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/`.

## In breve

| # | Cosa | Per PampAI | Grandezza | Priorità |
|---|---|---|---|---|
| **P-60** | `[[…]]` tolto anche dentro il codice: un difetto di oggi | `.6b2` | piccola | 1 · da sola, subito |
| **P-45** | la domanda che sale in cima e il seguito che si ferma a ogni risalita | `.6b3` | piccola-media | 1 |
| **P-63** | la bolla della domanda: Markdown leggero, compatta, e la forma `22/22/22/6` sul vetro | `.6b3` (la forma già in `.6b1`) | piccola-media | 1 |
| **P-46** | i chip contati per tipo (azioni e suggerimenti), fuori dal codice | `.6b3` | piccola | 1 |
| **P-43** | il testo selezionabile nella bolla, e i link che si possono spegnere | `.6b2` (i link spenti già per «Dalle app») | piccola | 1 |
| **P-44** | i colori del codice e il blocco detto bene da TalkBack | `.6b2` o `.21a` | piccola-media | 1 se c'è posto, se no 2 |
| **P-42** | i blocchi disegnati dall'app dentro il Markdown | `.21a`, `.21b` | media | 1 · lunga, da mettere in fila adesso |
| **P-54** | la pagina viva: JavaScript acceso e nessuna rete | `.21b` | grande | 1 · lunga, da mettere in fila adesso |

**L'ordine che ci aiuta di più:** P-60, P-45, P-63, P-46, P-43 (servono alle prossime sottofasi della chat: `.6b2`, poi
`.6b3`); P-44 se ci sta; P-42 e P-54 sono lunghe e servono dopo la R38 «IA», ma conviene che entrino in fila ora.
Dove possibile, nello stesso pacchetto d'interfaccia di P-55…P-57.

**Niente ci blocca subito:** per ognuna PampAI ha un ripiego finché non arriva (scritto sotto ogni richiesta). Le sole che
fermano una sottofase sono P-46 (senza, i suggerimenti dopo la risposta slittano) e, più avanti, P-42 (`.21a`) e P-54 (le
pagine interattive della `.21b`).

---

## P-60 · `[[…]]` tolto anche dentro il codice

**Cosa serve.** Oggi una risposta con `np.array([[1, 2]])` viene salvata come `np.array()`. È un difetto: i marcatori dei
chip si cercano anche dentro il codice.

**Dove sta.**
- `AI/orchestrator/AiOrchestrator.kt:2219–2234`, `ChipParser.extract`: la regex `\[\[([^\]]+)]]` (`:2220`) gira su tutto il
  testo, e `marker.replace(text, "")` (`:2231`) toglie ogni coppia di parentesi doppie, codice compreso. La chiama
  l'orchestratore sulla risposta finale (`:969`).
- `UI/fluid/FluidMarkdownParser.kt:326–329`: con `hideChipMarkers` la stessa pulizia (`ChipMarker`, `:617`) si fa prima di
  leggere il testo in linea, quindi anche dentro `` `codice` ``.

**Cosa chiediamo.** In tutti e due i posti, i marcatori si cercano e si tolgono **solo fuori** dai blocchi di codice
(recinti ```` ``` ```` e `~~~`, anche non chiusi) e dagli spezzoni `` `in linea` ``. Il resto come oggi.

**Chi la usa.** Ogni app che riceve codice da Aria: la chat di PampAI, il «Chiedi ad Aria» delle app, la condivisione.

**Ripiego di PampAI.** Nessuno: il testo salvato è già rovinato quando arriva a PampAI. Si chiude in `.6b2`.

**Prove.**
1. `np.array([[1, 2]])` in un recinto e in linea resta intero, nel testo salvato e nel testo mostrato.
2. `[[0] * 3 for _ in range(3)]` in Python resta intero.
3. Un `[[apri:Meteo]]` vero in fondo alla stessa risposta diventa ancora un chip, e sparisce dal testo.
4. Un recinto non chiuso fino alla fine: niente si toglie dopo la sua apertura.
5. `plainText` e la condivisione tengono il codice com'era.

---

## P-45 · La domanda in cima, e il seguito che si ferma a ogni risalita

**Cosa serve.** La scelta di Alessio (DC-1): quando si manda una domanda, **la domanda sale in cima** allo schermo e la
risposta si scrive sotto, così la si legge dall'inizio. Quando la risposta arriva in fondo allo schermo, **lo schermo la
segue**; ma **se il dito risale anche di poco, si ferma** dove l'utente sta guardando. Tornando in fondo (o con un tasto
«↓» dell'app) riprende a seguire. È come fanno oggi ChatGPT, Claude e Gemini.

**Dove sta.** `AIUI/chat/FluidFollowBottom.kt`:
- `FollowSlack = 48.dp` (`:47`) e `FluidFollowRule.decide` (`:74–90`): col dito che scorre il seguito resta se si è a meno
  di 48 dp dal fondo (`:85`), quindi una risalita piccola non lo stacca;
- `revealed` porta sempre **in fondo** (`:84`, `toEnd` a `:266–275`), non la domanda in cima;
- `FluidChatScroll.follow` è un `var` semplice (`:117`): l'app non può osservarlo per mostrare il tasto «↓»;
- `revealLatest()` (`:124–127`).

**Cosa chiediamo** (i nomi li scegliete voi):
1. **La domanda in cima.** Un modo di dire «questa è la domanda appena mandata» (per esempio `revealLatest(anchorKey)`):
   la lista porta quell'item in cima allo spazio visibile, sotto la barra, con la molla. Per poterlo fare anche quando la
   risposta è ancora corta, sotto la risposta c'è **lo spazio che serve**, che si accorcia mentre la risposta cresce e
   sparisce quando non serve più. Quello spazio non è contenuto: non sposta il fondo misurato da `distanceToEnd`, TalkBack
   non lo trova.
2. **Il seguito riparte solo quando la risposta supera il fondo.** Finché la risposta sta nello spazio sotto la domanda,
   niente scorre. Quando il suo bordo basso passa il fondo dello schermo, si insegue la crescita come oggi
   (`ChaseGrowth`).
3. **Qualunque risalita del dito stacca il seguito**, anche di pochi pixel (oltre lo scarto del tocco). Lo scarto dei
   48 dp resta solo per **riagganciarsi** tornando in fondo.
4. **Il seguito osservabile**: `follow` come stato (o una sua lettura) e un «vai in fondo e riaggancia» pubblico, così
   l'app mostra il tasto «↓» quando non si segue e il suo tocco riaggancia. Il tasto lo disegna l'app.
5. **Dentro `FluidScreen`.** PampAI passa la chat su `FluidScreen(listState = scroll.list, toolbar = { title(Inline) })`
   (la sua `.6b1`, adesso). La regola deve valere lì (la barra dell'host, il padding in fondo di `bottomContentPadding`,
   l'`overlay`) come in una `LazyColumn` semplice. Oggi nessuna prova la mette dentro `FluidScreen`.
6. Facoltativo: la stessa risalita che stacca in `FluidFollowAnswer` (la card dell'overlay, `:298–312`), per coerenza.

**Chi la usa.** PampAI `.6b3`; le chat dei file e di testo di «Dalle app»; ogni chat lunga dell'ecosistema che usa il kit.

**Ripiego di PampAI.** La regola di oggi, col tasto «↓» calcolato da `distanceToEnd()`; la domanda in cima arriva con un
ritocco quando c'è P-45.

**Prove.**
1. Regola pura: domanda mandata con risposta corta → la domanda in cima, nessuno scorrimento finché la risposta non supera
   il fondo; poi la crescita si insegue.
2. Il dito risale di 4 px durante la risposta → il seguito si ferma e la lista non si muove più da sola; tornato in fondo →
   riparte.
3. `revealLatest` da risaliti riporta la nuova domanda in cima e riaggancia.
4. Lo spazio sotto la risposta: non conta in `distanceToEnd`, non è un nodo per TalkBack, sparisce quando la risposta
   riempie lo schermo.
5. «Riduci movimento»: un salto, non la molla.
6. Il `Saver`: tornando da un'altra pagina a metà risposta, la domanda resta dov'era e il seguito com'era.
7. Robolectric dentro `FluidScreen` con titolo `Inline`, 40 messaggi e un overlay in basso alto 120 dp.

---

## P-63 · La bolla della domanda: Markdown leggero, compatta, e la forma sul vetro

**Cosa serve.** Tre cose della domanda dell'utente, scelte da Alessio (DC-1) o chieste dal collaudo della `.6a`:
- **la domanda si vede formattata** (grassetto, corsivo, codice, elenchi, link);
- una domanda **lunga si compatta** (tre righe con una sfumatura e «Mostra tutto») e si riapre e richiude toccandola, così
  quando sale in cima (P-45) lascia posto alla risposta;
- **il fumetto `22/22/22/6` sul vetro nuovo**: oggi la domanda è una pillola lilla con gli angoli tutti uguali.

**Dove sta.** `AIUI/chat/FluidChatBubbles.kt`:
- `FluidUserBubble` (`:120–171`): il testo è un `Text` semplice (`:161`); il fondo è `primaryContainer` con
  `ContinuousCornerShape(FluidRadius.Card)`, 18 dp uguali (`:158`); `glass` vale solo con `style = Card` (`:131–135`);
  `leading` sta in una riga centrata in verticale (`:151–152`);
- `FluidQueuedBubble` (`:178–212`) ripete lo stesso aspetto;
- `FluidLiveBubble` disegna la domanda con `FluidUserBubble` (`:595`).
- Il vetro sa già rendere il fumetto `22/22/22/6` a ogni altezza (`UI/fluid/FluidGlassModel.kt:172–178`,
  `UI/glass/field/GlassFieldPlan.kt:248`): manca solo che la bolla lo usi.

**Cosa chiediamo.**
1. **Il Markdown leggero**, acceso da un parametro: grassetto, corsivo, codice in linea e a blocchi, elenchi, citazioni,
   link (il tocco passa da un `onLinkClick`). **Un asterisco isolato non è corsivo**: `2*3*4` resta `2*3*4`, `snake_case`
   resta com'è; i segni valgono solo quando abbracciano una parola. Niente titoli né tabelle (una riga che comincia con
   `#` resta testo). I colori sul `primaryContainer` leggibili (almeno 4,5:1) nei due temi. Il testo che l'app copia resta
   quello scritto: la bolla non lo cambia.
2. **La compattazione**: oltre una soglia (di serie 6 righe o 400 caratteri) la bolla mostra 3 righe con la sfumatura e
   «Mostra tutto»; il **tocco** sulla bolla apre e richiude (la pressione lunga resta il menu delle azioni); lo stato si
   salva per messaggio; TalkBack ha l'azione «Mostra tutto» / «Mostra meno» e lo stato; con «Riduci movimento» niente
   altezza animata; funziona con `attachments` e `below`.
3. **La forma e il vetro**: un parametro `shape` (di serie quella di oggi) e, con `glass = true` anche nello stile
   `Bubble`, la superficie di vetro sul canvas della pagina (`LocalFluidCanvasBackdrop`), tinta `primaryContainer`, col
   fumetto `22/22/22/6` e l'angolo stretto **dal lato di chi parla** (`bottomEnd`, specchiato in RTL). Senza canvas o
   sotto API 31 la stessa forma opaca. **La stessa forma** per `FluidQueuedBubble` e per la domanda di `FluidLiveBubble`,
   così il passaggio dalla bolla viva a quella salvata non si vede.
4. Piccolo: `leading` allineato al bordo basso della bolla, non al centro (nel collaudo la matita staccata «sembra
   un'icona orfana»).

**Chi la usa.** PampAI (`.6b1` la forma, `.6b3` il Markdown e la compattazione); il «Chiedi ad Aria» delle app che mostrano
la domanda.

**Ripiego di PampAI.** Nella `.6b1` una bolla sua con la forma e il vetro, con lo stesso contratto di `FluidUserBubble`,
da togliere all'arrivo di P-63. Nella `.6b3`, senza P-63: la compattazione col testo tagliato da PampAI e «Mostra tutto»
nello slot `below`; il Markdown dopo.

**Prove.**
1. `**grassetto**`, `*corsivo*`, `` `codice` ``, un elenco e un link disegnati; `2*3*4`, `a*b`, `snake_case` restano
   testo; una riga con `#` resta testo.
2. Una domanda di 20 righe: 3 righe con la sfumatura; il tocco apre e richiude; la pressione lunga apre ancora il menu;
   TalkBack legge lo stato e ha l'azione.
3. Il fumetto a 40, 44 e 200 dp d'altezza nei due vetri, in chiaro e in scuro; in RTL l'angolo stretto passa a sinistra.
4. La bolla viva, quella in coda e quella salvata hanno la stessa forma.
5. Il contrasto dei link e del codice sul `primaryContainer`.

---

## P-46 · I chip contati per tipo, fuori dal codice

**Cosa serve.** Dopo la risposta Aria può proporre **due o tre suggerimenti di seguito** («Fammi un esempio», «E per
domani?»), solo quando c'è un passo utile (DC-2). Li scrive in fondo come `[[segue:…]]`. Oggi però i chip sono al più tre
**in tutto**: tre suggerimenti toglierebbero il posto ai chip d'azione (`[[apri:…]]`, `[[conversazione:…]]`).

**Dove sta.** `AI/orchestrator/AiOrchestrator.kt:2219–2234`: `ChipParser.extract(text, accept, max = 3)` dà una lista sola,
cercando in tutto il testo; `AssistantState.Done.chips` (`AI/orchestrator/AssistantState.kt:112–127`) è una lista sola.

**Cosa chiediamo.**
1. **I chip per tipo**: al più tre chip d'azione e al più tre suggerimenti di seguito, contati a parte e restituiti a parte
   (per esempio `Done.chips` come oggi e `Done.followUps`, o un campo `kind` in `AnswerChip`: scegliete voi).
2. **Solo fuori dal codice** (la regola di P-60) e **solo nelle ultime righe** della risposta (il blocco finale dopo
   l'ultimo paragrafo di testo): un `[[segue:…]]` nel mezzo non vale.
3. Un suggerimento al più di 60 caratteri, una riga, senza indirizzi né caratteri di controllo; quelli che non passano si
   scartano.
4. **Spento di serie** (per esempio `AskInput.followUps = 0`): chi non lo chiede vede tutto come oggi. PampAI lo accende.
5. `hideChipMarkers` toglie dal testo mostrato anche i `[[segue:…]]`, con la stessa regola.

**Chi la usa.** PampAI `.6b3`; il «Chiedi ad Aria» delle app, se un giorno vogliono i suggerimenti.

**Ripiego di PampAI.** Nessuno buono: rubare il posto ai chip d'azione no. Senza P-46 i suggerimenti slittano a un ritocco
dopo la `.6c`.

**Prove.** Tre azioni e tre suggerimenti contati a parte; il quarto di un tipo si scarta; i marcatori nel codice e nel mezzo
ignorati; un suggerimento di 80 caratteri scartato; spento di serie, il comportamento di oggi identico.

---

## P-43 · Il testo selezionabile nella bolla, e i link che si possono spegnere

**Cosa serve.**
- **Selezionare una parte della risposta** col dito, come nelle altre app, e copiarla; nel menu della selezione anche le
  azioni dell'app («Chiedi ad Aria su questo», «Condividi»).
- **Spegnere i link** in una risposta: PampAI mostra nella stessa forma anche le chat nate in altre app («Dalle app»), dove
  vale la promessa «testo semplice, niente link attivi» del contratto delle domande non fidate.

**Dove sta.**
- `AIUI/chat/FluidChatBubbles.kt:306–` (`FluidAssistantBubble`) chiama `FluidMarkdown` (`:362`) senza `selectable` e senza
  `onLinkClick`.
- `UI/fluid/FluidMarkdown.kt:214, 230–231, 269–272`: `selectable` (con `SelectionContainer`) e `onLinkClick` ci sono già;
  con `onLinkClick = null` un link si apre col gestore di sistema.
- `UI/fluid/FluidMarkdownParser.kt:422–426`: anche un indirizzo nudo `https://…` diventa un link.

**Cosa chiediamo.**
1. `selectable` in `FluidAssistantBubble` (e `FluidLiveBubble` a risposta finita): la selezione non prende mai i marcatori
   dei chip né i chip; mentre il testo arriva non si seleziona.
2. **Senza rubare la pressione lunga**: la pressione lunga sul testo comincia la selezione, ma chip, link e azioni sotto
   la risposta restano toccabili e la lista scorre come prima. Nel menu della selezione, oltre a «Copia» e «Seleziona
   tutto» del sistema, le azioni che l'app passa (una lista di `FluidMessageAction`).
3. **I link**: `onLinkClick` passato alla bolla, e un modo per spegnerli del tutto (i link si vedono come testo, gli
   indirizzi nudi non diventano link).

**Chi la usa.** PampAI (`.6b2`; «Dalle app» dalla `.6b1`); Mail, Archive, la tastiera dove mostrano risposte di Aria.

**Ripiego di PampAI.** Per la selezione: «Seleziona testo» nel menu della risposta apre il testo in un foglio con
`FluidMarkdown(selectable = true)`. Per «Dalle app»: la risposta in testo semplice con `FluidRevealingText`, senza
Markdown.

**Prove.** Una frase selezionata e copiata uguale; la selezione non contiene `[[…]]`; chip e link toccabili con la
selezione accesa; coi link spenti nessun `LinkAnnotation` anche con `[x](https://…)` e un indirizzo nudo; TalkBack.

---

## P-44 · I colori del codice, e il blocco detto bene da TalkBack

**Cosa serve.** Il codice nelle risposte (e nelle note, negli archivi, nelle novità) a colori, come nelle altre app; e
TalkBack che dice «Blocco di codice Kotlin, 12 righe» invece di leggere ogni simbolo.

**Dove sta.** `UI/fluid/FluidMarkdown.kt:479–530` (`MarkdownCode`): un colore solo, l'etichetta della lingua (`:481`), il
tasto «Copia» (`:522`).

**Cosa chiediamo.**
1. I colori per le lingue più comuni (Kotlin, Java, Python, JavaScript e TypeScript, JSON, HTML e XML, CSS, shell, SQL,
   C e C++, Go, Rust, Swift, YAML, Markdown, diff) con un tokenizer piccolo (parole chiave, stringhe, commenti, numeri,
   tipi e annotazioni); una lingua sconosciuta come oggi.
2. I colori dal tema, leggibili (almeno 4,5:1) sul fondo del codice in chiaro e in scuro.
3. Mentre il testo arriva, niente scatti: si colorano le righe finite (o in modo incrementale, a basso costo).
4. TalkBack: il blocco è un nodo con «Blocco di codice ‹lingua›, N righe» e l'azione «Copia il codice»; il codice si
   può ancora leggere riga per riga.

**Chi la usa.** PampAI (`.6b2` o `.21a`); Notes, Archive, le pagine delle novità.

**Ripiego di PampAI.** Il codice in un colore solo, come oggi.

**Prove.** Una lista di token attesa per lingua; una stringa o un commento non chiusi mentre il testo arriva; il contrasto
nei due temi; un blocco di 400 righe senza fotogrammi persi; la descrizione per TalkBack.

---

## P-42 · I blocchi disegnati dall'app dentro il Markdown

**Cosa serve.** Aria scriverà nella risposta dei blocchi con un nome (```` ```grafico ````, ```` ```pagina ````,
```` ```bozza ````) che **l'app disegna** al loro posto: un grafico vero, la card di una pagina, una bozza da copiare. Il
formato dei blocchi e il disegno sono di PampAI; all'engine chiediamo il posto nel Markdown.

**Dove sta.** Il lettore conosce già i blocchi recintati con la lingua e sa se sono chiusi:
`FluidMdBlock.CodeBlock(language, code, closed)` (`UI/fluid/FluidMarkdownParser.kt:58`, letti a `:117–131`); li disegna
`MarkdownCode` (`UI/fluid/FluidMarkdown.kt:479–530`); `plainText(includeCode = false)` li salta (`FluidMarkdownParser.kt:561–581`).

**Cosa chiediamo.**
1. **Un registro di blocchi dell'app** passato a `FluidMarkdown`, `FluidAssistantBubble` e `FluidLiveBubble`: per ogni
   nome di blocco registrato,
   - **aperto** (il testo sta arrivando, `closed = false`) → il segnaposto dell'app, alto e fermo (uno scheletro);
   - **chiuso** → il disegno dell'app, che riceve il testo del blocco **una volta** (non a ogni fotogramma);
   - **rimasto aperto** a risposta finita → un blocco di codice come oggi;
   - se il disegno dell'app non riesce (testo illeggibile), un blocco di codice come oggi.
2. **Il testo semplice del blocco** lo dà l'app (una frase per un grafico, la bozza per una bozza): lo usano `plainText`,
   la condivisione, la lettura ad alta voce, TalkBack.
3. **L'arrivo**: un blocco disegnato compare intero (sfumando), non carattere per carattere; il testo dopo continua ad
   arrivare.
4. La selezione (P-43) tratta il blocco come un pezzo solo, o lo salta.
5. Un tetto di dimensione del testo di un blocco oltre il quale vale il codice (l'app fa i suoi controlli).

**Chi la usa.** PampAI `.21a` (grafici, bozze, risposta come immagine e PDF) e `.21b` (pagine); le card del «Chiedi ad
Aria», Notes, Archive.

**Ripiego di PampAI.** Nessuno: la `.21a` aspetta P-42. Per questo conviene che entri in fila adesso.

**Prove.** Durante l'arrivo il segnaposto, alla chiusura il disegno, con il testo passato una volta sola (contato); un
blocco rimasto aperto diventa codice; due blocchi nella stessa risposta; un blocco dentro una voce d'elenco; il testo
semplice nella condivisione e nella voce; «Riduci movimento»; un blocco da 64 KB senza errori; in `FluidAssistantBubble`
e `FluidLiveBubble`.

---

## P-54 · La pagina viva: JavaScript acceso, nessuna rete

**Cosa serve.** Alessio vuole **subito** (DC-13, prima dell'uscita) le pagine interattive create da Aria: un quiz col
punteggio, una calcolatrice coi cursori, un piccolo gioco. Si aprono in un foglio a tutto schermo, con la cornice «Pagina
creata da Aria · senza internet» disegnata dall'app fuori dalla pagina. Serve una WebView **con** JavaScript e **senza
nessuna strada verso fuori**. La WebView vive nel processo di PampAI, che ha la rete: bloccare le richieste normali non
basta, perché WebSocket e WebRTC passano altrove.

**Dove sta.** `UI/fluid/FluidWebContent.kt` (`skill/…/api/contenuto-web.md:5–29`): HTML locale in una WebView chiusa, con
JavaScript **spento**, ogni risorsa che passa da `onRequest` (di serie `Block`), un profilo dedicato (`:165`, con
`MULTI_PROFILE`), la stampa. È la base giusta; la pagina viva è un componente (o un modo) nuovo.

**Cosa chiediamo.**
1. **JavaScript acceso**, e niente ponte verso l'app: nessun `addJavascriptInterface`, nessun canale di messaggi.
2. **Nessuna rete, di nessun tipo**: anche WebSocket, WebRTC (ICE, STUN, TURN), `EventSource`, `sendBeacon`,
   precaricamento e `dns-prefetch`, immagini, CSS e font esterni, `meta refresh`, cornici, worker. Una strada da valutare:
   `blockNetworkLoads`; una regola di sicurezza (`<meta>` CSP) messa dall'engine prima della pagina (`default-src 'none'`,
   `connect-src 'none'`, `frame-src 'none'`, `worker-src 'none'`, `form-action 'none'`, `base-uri 'none'`, script e stili
   solo in linea, immagini solo `data:`/`blob:`); e uno script d'inizio documento
   (`WebViewCompat.addDocumentStartJavaScript`) che toglie `RTCPeerConnection`, `WebSocket`, `EventSource`, `Worker`,
   `SharedWorker`, `navigator.serviceWorker`, `navigator.sendBeacon`, `fetch` e `XMLHttpRequest` prima degli script della
   pagina, in modo che la pagina non li possa ricreare.
3. **Nessuna memoria del browser**: un profilo nuovo a ogni apertura, cancellato alla chiusura (cookie, storage,
   IndexedDB, cache, service worker).
4. **Nessun permesso**: fotocamera, microfono, posizione, appunti in lettura, notifiche, file e contenuti, download: tutti
   negati, senza chiedere.
5. **Niente uscite dalla pagina**: niente `window.open`, niente navigazione della pagina; un link toccato va all'app
   (`onLinkClick`), che lo apre solo dopo la sua conferma (`https:` e `mailto:`). Niente schermo intero della pagina.
6. **Il ciclo di vita**: una pagina viva alla volta; ferma in sottofondo (timer compresi); distrutta quando il foglio si
   chiude; un tetto al tempo di CPU a foglio aperto, se lo potete dare; un renderer che cade dà un errore, mai un crash.
7. **Fallire chiusi**: su una WebView di sistema che non ha quello che serve (profili, script d'inizio documento) la pagina
   non si apre e lo dice (`FluidWebFailure`); l'app mostra «Questo telefono non può aprire la pagina» e «Copia il codice».

**Le prove obbligatorie** (automatiche, sull'emulatore, con un server di prova locale che registra ogni richiesta: una
richiesta registrata è una prova fallita). Le pagine interattive di PampAI si accendono **solo** quando passano tutte:
fetch; XHR; WebSocket; WebRTC con un server STUN di prova; `sendBeacon`; `EventSource`; immagini, CSS e font esterni;
navigazione (`location.href`, un link, un modulo, `meta refresh`); `window.open`; `dns-prefetch` e `preconnect`;
cornici (`src` e `srcdoc` con script); `Worker`, `SharedWorker`, `serviceWorker.register`; appunti in lettura; le
richieste di posizione e fotocamera. In più: una seconda pagina non vede niente della prima; chiuso il foglio, nessun timer
della pagina gira ancora.

**Chi la usa.** PampAI `.21b`. Per ora nessun'altra app.

**Ripiego di PampAI.** Senza P-54 con le prove passate, le pagine interattive restano spente (le pagine semplici, senza
JavaScript, usano `FluidWebContent` di oggi). È lunga: per questo la chiediamo adesso.

---

## Dopo

Gli altri numeri prenotati arrivano coi loro gruppi, senza fretta: **gruppo 2** prima della `.20c` e della `.21a`
(P-64 la cronologia e la provenienza dei ricordi, P-51 lo spazio in testa a `FluidMemoryPage`, P-50 Markdown → PDF e
immagine, P-47 i tag HTML semplici, P-48 il ripulitore HTML comune); **gruppo 3** con le loro sottofasi (P-65 la voce dal
vivo, P-61 la cassaforte dei ricordi nell'account, P-62 i limiti rimasti dei servizi e il tipo del 429 (al minuto o del
giorno, compreso quello di Gemini, il cui `quotaId` nei `details` oggi non arriva all'app), P-49 `FluidSvgImage`, P-53 le
formule disegnate solo se serve). P-52 non si chiede.
