# Revisione del piano 03 · fattibilità, rischi e coerenza tecnica (Opus)

> Verbale del 9/12/2026 su `03-piano-chat-moderna.md`. Taglio: **se si può fare come è scritto**, quanto pesa, cosa
> rompe, cosa espone. Il valore per l'utente lo guarda l'altro revisore. Non ho modificato il piano.
>
> **Cosa ho letto.** Il piano 03 e le ricognizioni 01 e 02; `piano.md` (§ 5, § 6, § 7), `STATO.md`, `F6a-brief.md`;
> la proposta R37 (`D:\t3-worktrees\pampai\richieste-r37\docs\piano-4.0\richieste\proposta-r37-ia.md`, solo per i numeri
> P-31…P-41 e P-41). Il codice di PampAI su `main` a `87d6954` e il worktree della .6a; l'engine R36 a `9ef28de44`
> (`C:\Users\casua\.t3\worktrees\fluid-engine\t3-8663befb`), schede in `skill\fluid-engine\` e sorgenti.
>
> **Percorsi** come nel piano: **C/** = `core-assistant/…/core/assistant/`, **F/** = `feature-assistant/…/feature/assistant/`.
>
> **Gravità.** **Bloccante** = sbagliato o pericoloso così com'è scritto; **importante** = da correggere prima del brief
> della sottofase che lo contiene; **nota** = da tenere presente.

---

## 1. Le affermazioni controllate

Legenda: ✅ vero · 🟡 vero in parte · ❌ falso. Engine = `…\t3-8663befb\` (R36); i percorsi brevi dei moduli dell'engine
sono sotto `src/main/kotlin/dev/antigravity/fluidengine/`.

| # | Affermazione del piano | Esito | Dove |
|---|---|---|---|
| 1 | L'identità di Aria sono sei righe in `PromptBuilder.kt:81–87` | ✅ | riga 81 «Sei Aria…», 83–86 «Come rispondi» |
| 2 | Prompt di 1.106 gettoni, tetto 1.300 provato | ✅ | `PromptBuilderTest.kt:60–65`; `STATO.md` riga .2a |
| 3 | «Niente LaTeX» e i chip nel prompt | ✅ | `PromptBuilder.kt:102`, `:105` |
| 4 | Il prompt di sistema «resta fermo per conversazione» | 🟡 | si **ricostruisce a ogni turno** dalle impostazioni correnti (`AssistantEngine.kt:552`); è fermo solo perché i dati non cambiano. Non c'è una copia salvata per chat → O-6 |
| 5 | `F/chat/AnswerBody.kt` è l'unico punto del Markdown di una risposta | ❌ | la chat usa `FluidAssistantBubble` (`ChatMessages.kt:253`); `ResponseBody` solo l'overlay (`SessionCard.kt:270`) → O-3 |
| 6 | `[[segue:…]]` «il Markdown lo nasconde già» | 🟡 | a schermo sì (`hideChipMarkers`, `engine-ui …/FluidMarkdownParser.kt:617`); ma alla fine `ChipParser` dell'engine toglie tutti i `[[…]]` e tiene al più 3 chip ammessi da `AriaChips` → O-4 |
| 7 | `FluidMarkdown(selectable = true)` c'è, la bolla non lo passa | ✅ | `FluidMarkdown.kt:231`; `FluidChatBubbles.kt:362–370` |
| 8 | Grafici a barre, linee, ciambella, indicatore, cifre; «rifiutano da soli i dati che mentono» | 🟡 | esistono tutti, pubblici (`FluidCharts.kt:736, 1398, 1874`; `FluidGauge.kt:284`; `FluidMetricTile` in `theme/FluidComponents.kt:558`); ciambella e barre rifiutano davvero (`FluidChartMath.kt:152–167, 445–476`); **l'indicatore no**: un valore fuori scala viene schiacciato in silenzio (`FluidGauge.kt:126–131`) → O-16 |
| 9 | Barre orizzontali e impilate, linee ad area | ✅ | `horizontal`, `stacked`, `fill` (`FluidCharts.kt:1398–1416, 1874–1880`); la ciambella raggruppa oltre 8 fette in «Altro» |
| 10 | `FluidWebContent`: JavaScript spento, niente rete, profilo isolato, stampa in PDF, 2.048 dp | ✅ | `FluidWebContent.kt:79, 91–92, 124`; `FluidWebClosedView.kt:173–227` |
| 11 | «Link consegnati all'app, che chiede prima di aprirli» | 🟡 | l'engine consegna **qualunque** schema (`intent:`, `content:`, `file:`…) senza filtro (`FluidWebClosedView.kt:229–235`); la scheda dice che il controllo è dell'app (`contenuto-web.md:197`) → O-13 |
| 12 | Nessun ripulitore HTML nell'engine | ✅ | il più vicino è `FluidRichTextHtml.read` (`engine-richtext`), che converte in testo ricco, non per mostrare |
| 13 | `FluidSyntax` c'è solo nel visore; «Blocco di …» per TalkBack non letto | ✅ | `engine-viewer …/FluidSyntax.kt:93`; `codeBlockDescription` definita e mai usata (`FluidMarkdown.kt:79–80`) |
| 14 | Il pittore SVG è privato | ✅ | `FluidGraphicsFamily.kt:277` |
| 15 | Immagine e PDF ci sono, «Markdown → PDF» no | ✅ | `FluidShareImage.kt:148`, `FluidPdf.kt:121`, `FluidPdfDocument.kt:114` |
| 16 | `FluidFollowBottom`: «una domanda mandata porta in fondo»; la distanza dal fondo c'è | ✅ | `FluidFollowBottom.kt:30–38, 84`; `LazyListState.distanceToEnd()` `:247`. Nessuna modalità «domanda in cima», nessuna pillola ↓ |
| 17 | `lagMillis` ~300 ms consigliato per PampAI, `exit = Cut` | ✅ | `FluidMarkdown.kt:217–219`, `FluidTextReveal.kt:98–107, 131, 144–154`, `ai-ui-chat.md:173` |
| 18 | `contentKey` per messaggio da aggiungere (C1) | ❌ | c'è già: `contentKey = message.id` (`ChatMessages.kt:259`) |
| 19 | `AiMemory.always`, al più 4; `FluidMemoryPage` senza spazio per l'app | ✅ | `AiMemory.kt:163`; `AiMemoryPrompt.kt:22`; `FluidMemoryPage.kt:129–155` |
| 20 | `AiMemoryBook` non divide i ricordi per progetto (P-52) | ✅ | nessun campo di ambito in `AiMemory` |
| 21 | La fonte «importato» va inventata | ❌ | esiste già `AiMemorySource.KindImported = "imported"` (`AiMemory.kt:19–57`) → O-12 |
| 22 | `cerca_web` riceve titoli e indirizzi da Gemini, OpenRouter, Groq | 🟡 | sì da Gemini e OpenRouter (`WebTools.kt:96–120`); **Groq no**: `compound-mini` spento, ripiego su DuckDuckGo (R37 P-41) → O-9 |
| 23 | `MemoryProvenance.kt` è la regola di provenienza | ✅ | `C/memory/MemoryProvenance.kt:12`; comprende anche `conversazioni_cerca` (un turno di A7 non crea ricordi) |
| 24 | Errori di quota con l'attesa | ✅ | `AiError.RateLimited.retryAfterSec`, `freeModelCap` (`engine-ai …/net/AiError.kt:76–80`) |
| 25 | La voce del telefono per «Leggi» | ✅ | `TextToSpeech` in `C/voice/AriaSpeaker.kt:108–111` |
| 26 | Aptica e molle dell'engine | ✅ | `engine-ui …/haptics/FluidHaptics.kt` (c'è anche `ReplyReady`); `FluidMotion.kt:46` |
| 27 | `allowBackup="false"` | ✅ | `app/src/main/AndroidManifest.xml:26` |
| 28 | `FluidImageViewer`, `MessageTree.kt`, `Greetings.kt`, `MathText.kt`, `ExactModelPicker.kt:41` | ✅ | tutti presenti; `:41` scrive `provider / model` |
| 29 | P-31…P-41 sono della proposta R37 | 🟡 | vero nella bozza sul ramo `docs/richieste-r37` (`proposta-r37-ia.md:95–1921`); **non** ancora in `STATO.md` (arriva a P-30) né nell'engine → O-22 |
| 30 | «Nuova chat da qui» riusa ciò che c'è | 🟡 | `copyConversation` copia solo **in memoria** (`AssistantEngine.kt:1064`) → O-6 |

Il quadro è buono: **24 affermazioni su 30 sono giuste o quasi**, e nessun componente citato manca. Gli errori pesano
però sui punti in cui il piano dice «PampAI da sola» (C5, la regola del Markdown in un posto solo, B7).

---

## 2. I rilievi

### O-1 · Le pagine e i grafici tornano al modello a ogni domanda dopo · **bloccante**

- **Dove:** B3 («i blocchi stanno già nel testo delle risposte»), B2, B5; i costi di B3 e di DC-10.
- **Il problema.** Il blocco `pagina` (fino a 200 KB, dice il piano) resta nel testo della risposta salvata
  (`messages.text`, `PampaiDatabase.kt:281`). Dalla .2a la conversazione intera torna al modello a ogni domanda: lo
  scambio salvato in `exchange_records` ha un tetto di 128 KiB (`C/db/LongHistory.kt:131`), oltre il quale si rilegge come
  «domanda e risposta» col testo intero; poi `HistoryCompactor` riassume quando la storia sfora il budget (che per Groq è
  più stretto). Quindi una pagina da 4.000 gettoni **si paga di nuovo a ogni domanda successiva** della stessa chat, o
  costringe a un riassunto (una chiamata in più) dopo una o due domande. Il piano conta solo i gettoni di uscita
  («2.000–6.000, va bene sui piani gratuiti»): con la storia intera il conto vero è molto più alto, e sui piani gratuiti
  di Groq una chat con una pagina dentro diventa quasi inutilizzabile. Anche il tetto di 200 KB non torna: sono circa
  50.000 gettoni, che nessun modello gratuito scrive in una risposta.
- **Correzione.** Scrivere nella .21 la **regola della storia rigiocata**: nel testo che torna al modello una pagina
  diventa un segnaposto («[pagina «La Rivoluzione francese», 14 KB, già mostrata all'utente]»), un grafico il suo testo
  semplice (quello di P-42) o il JSON corto; il blocco intero torna solo quando l'utente chiede di cambiarlo (un
  riferimento che PampAI risolve). Va fatta in `ExchangeCodec`/`HistoryCompactor` e nel replay dei messaggi, con una prova
  «pagina + 5 domande su Groq: gettoni per domanda uguali a una chat senza pagina». Tetto della pagina coerente coi
  gettoni: 48–64 KB, non 200.

### O-2 · Le pagine non ci stanno nell'uscita della chat · **bloccante**

- **Dove:** B3 (rischi, «una pagina costa 2.000–6.000 gettoni di uscita»), P-42 (blocco aperto = segnaposto).
- **Il problema.** La chat ha `maxOutputTokens = 4_000` e l'overlay `1_200` (`C/runtime/AssistantEngine.kt:1026–1029`).
  Una pagina oltre i 4.000 gettoni si taglia a metà: il blocco ` ```pagina ` non si chiude mai e, con P-42 come è
  descritta, resta per sempre lo **scheletro**; la card «Apri» non arriva. Coi modelli gratuiti, che allungano l'HTML
  con CSS ripetuto, succederà spesso.
- **Correzione.** (a) Nel prompt una misura esplicita («una pagina: al più ~2.500 parole di HTML, CSS corto»); (b) un
  tetto di uscita più alto **solo** nel turno che chiede una pagina (la pillola «Pagina» di C7 o una richiesta esplicita
  riconosciuta dal pre-router), dentro i limiti del modello; (c) in P-42 e in PampAI il caso «blocco rimasto aperto a
  fine risposta»: segnaposto che diventa «Pagina interrotta · Riprova» e, per il grafico, il blocco mostrato come codice.

### O-3 · «`AnswerBody.kt` è l'unico punto del Markdown»: falso · **importante**

- **Dove:** § 3, «Un vincolo per dopo»; C1; la .21 «in un posto solo».
- **Il problema.** La bolla della chat **non** passa da `AnswerBody.kt`: disegna il Markdown dentro l'engine,
  `FluidAssistantBubble(text = shown, …)` (`F/chat/ChatMessages.kt:253`, lo stesso sul ramo della .6a a `02af38f`).
  `ResponseBody` (`F/chat/AnswerBody.kt:62`) lo usa **solo** la card dell'overlay (`F/session/SessionCard.kt:270`). Oggi i
  punti sono due, con due strade diverse (la bolla dell'engine e `FluidMarkdown` diretto). Un brief della .6b1 scritto su
  quel vincolo partirebbe da un fatto sbagliato; la .21 dovrebbe attaccare grafici e pagine in due posti. Anche C1 «il
  `contentKey` per messaggio» c'è già (`ChatMessages.kt:259`, `contentKey = message.id`).
- **Correzione.** Riscrivere il vincolo: «due punti oggi, la bolla dell'engine (chat e chat dei file) e `ResponseBody`
  (overlay); la .6b1 decide se l'overlay passa anche lui da un componente dell'engine con le stesse opzioni». P-42 deve
  valere **sia** in `FluidAssistantBubble` **sia** in `FluidMarkdown` (il piano lo scrive nella tabella del § 4: bene),
  e la prova della .21 deve girare in tutti e due. Togliere `contentKey` dalle aggiunte di C1.

### O-4 · I suggerimenti non sono «PampAI da sola», e il parser dei chip rompe il codice · **importante**

- **Dove:** C5 («Aria chiude con `[[segue:…]]`, che il Markdown nasconde già»), P-46, B1.
- **Il problema.** Mentre il testo arriva, il Markdown nasconde i `[[…]]` (solo fuori dai blocchi di codice); ma a
  risposta finita li toglie **l'orchestratore dell'engine**, e lì decide cosa resta: `ChipParser.extract` (engine
  `engine-ai/…/orchestrator/AiOrchestrator.kt`, chiamato a `:969` con `input.chipFilter`) cerca `[[…]]` **in tutto il
  testo**, li cancella tutti, e tiene **al più tre** chip in tutto, filtrati da `AriaChips.accepts`
  (`C/prompt/AriaChips.kt:14`, che conosce solo `apri`, `url`, `conversazione`, `luogo`, `impostazioni`, `promemoria`).
  Quindi: (a) un `[[segue:…]]` oggi sparisce e basta; (b) se PampAI aggiunge `segue` ai chip ammessi, i suggerimenti
  **competono** coi chip d'azione per gli stessi tre posti, e il prompt dice già «Fino a tre chip in fondo»
  (`PromptBuilder.kt:102`); (c) PampAI riceve il testo già pulito e non può ripescarli da sola. In più c'è un **difetto
  di oggi** che B1 renderebbe più visibile: la stessa espressione toglie `[[…]]` anche **dentro i blocchi di codice**
  (`np.array([[1, 2]])` diventa `np.array()`, `[[ -f file ]]` di Bash sparisce), quindi il codice mostrato e copiato è
  sbagliato.
- **Correzione.** Trasformare P-46 (oggi «facoltativa», solo grafica) in una richiesta vera all'engine-ai: chip contati
  **per tipo** (tre d'azione più tre di seguito) e marcatori cercati **solo fuori dai blocchi di codice e nelle ultime
  righe**. Il difetto del codice va segnalato subito come richiesta a parte (piccola), indipendente da C5. Nel prompt
  di C5 togliere la contraddizione col limite dei tre chip.

### O-5 · Un suggerimento toccato diventa «scritto dall'utente» · **importante**

- **Dove:** C5, A4 («solo frasi scritte dall'utente in chat»), C6.
- **Il problema.** Il testo di un chip di seguito lo scrive il modello, che può aver appena letto una pagina web o una
  notifica (`MemoryProvenance.EXTERNAL_READERS`, `C/memory/MemoryProvenance.kt:12`). Al tocco parte **come domanda
  dell'utente**: passa la regola di provenienza dei ricordi e di A4 come se l'avesse scritto lui. Una pagina ostile può
  far proporre «Ricorda che preferisco le offerte di X» o «D'ora in poi metti sempre il link a …»: un tocco distratto e il
  testo entra nei ricordi o, con A4, **nelle istruzioni del prompt di sistema**. Le azioni restano protette dalla conferma
  del codice, la memoria e le istruzioni no.
- **Correzione.** (a) Niente chip di seguito nei turni che hanno usato uno strumento di `EXTERNAL_READERS` o con
  contenuto non fidato; (b) al più 60 caratteri, niente indirizzi né nomi di app; (c) la domanda nata da un chip è
  segnata «suggerita» e **non conta** come detta dall'utente per `ricorda`, il dopo-turno e A4. Da mettere nelle prove
  d'uscita della .6b2.

### O-6 · Lo schema Room cambia anche fuori dalla .22 · **importante**

- **Dove:** § 5 «Cosa dipende da cosa» («Lo schema Room cambia solo in .22»); A2; C4; la .15.
- **Il problema.** Tre punti hanno bisogno di salvare qualcosa per chat o per messaggio:
  - **A2, «cambiare il carattere solo per quella chat»**: le scelte per chat oggi sono colonne di `conversations`
    (`plugin`, `lastProvider`, `temporary`, `loadedToolsJson`: `C/db/PampaiDatabase.kt:27–61`). Il prompt di sistema
    **non** è salvato: si ricostruisce a ogni turno dalle impostazioni correnti (`C/runtime/AssistantEngine.kt:552`). La
    regola «quella aperta tiene il suo» si può fare in memoria come D4 (la sessione dei ricordi, `AssistantEngine.kt:199`,
    `:1302`), ma allora riaprendo una chat vecchia vale il carattere nuovo; la scelta **per chat** che resta richiede una
    colonna, cioè una versione nuova dello schema nella .20a (PA-14);
  - **👍/👎** nella .15: un dato per messaggio, Room o un archivio a parte, da decidere;
  - **«Nuova chat da qui»** (C4): non cambia lo schema ma non è piccola. Oggi `copyConversation` copia solo la
    conversazione **in memoria** (`AssistantEngine.kt:1064`); servono la copia in Room dei messaggi del ramo, degli
    `exchange_records`, del riassunto del ramo e dei riferimenti agli allegati, con la regola che cancellare una delle due
    chat non cancelli i file dell'altra.
- **Correzione.** Dire per ogni sottofase se tocca lo schema: .20a sì se resta il carattere per chat (oppure DC-5 dice
  che il carattere vale per tutte le chat e la scelta per chat si toglie); .15 da decidere; .22 sì. «Nuova chat da qui»
  pesa da sola quasi mezzo pacchetto: spostarla dopo la .6b2 o contarla.

### O-7 · I pesi non tornano con la scala del piano stesso · **importante**

- **Dove:** § 5, tabella delle sottofasi.
- **Il problema.** Con la scala del piano (piccolo = ½ pacchetto, medio = 1):
  - **.6b2** = C4 (1) + C2, C5, C6, C8, la selezione di B1 (5 × ½) = **3,5 pacchetti**, dichiarata «media (1)»;
  - **.6b1** = la .6b di oggi (1, «già piena») + C1 (½) + C3 (½–1) + metà C10 (¼) = **2,25–2,75**, dichiarata «1–2»;
  - **.20a** = A1 ½ + A2 1 + A3 ½ + A4 ½ + A5 1 = **3,5**, dichiarata «grande (2)»;
  - **.20b** = A6 1 + A7 ½ = **1,5**, dichiarata «media (1)»;
  - **.21** = B2 1 + B3 1 + B4 ½ + B5 ½ + i tag di B1 + Grafico e Pagina nel «+» = **3+**, dichiarata «grande (2)»; e
    con O-1 e O-2 cresce.

  In tutto il piano aggiunge circa **18–20 pacchetti** (contando .7a con B7, .12 con C9, .22 leggera e .23), non la
  decina che si legge dalla tabella. Ad Alessio va detto prima che risponda a DC-9…DC-12.
- **Correzione.** Ricalcolare la tabella; dividere la .6b2 in due (per esempio **.6b2 «azioni»**: C4, C8, selezione;
  **.6b3 «aiuto»**: C5, C6, C2) o spostare C6 e C8 alla .9; mettere il totale in testa al § 5.

### O-8 · P-43…P-45 arrivano dopo la .6b2 che le aspetta · **importante**

- **Dove:** § 4 «Come mandarle» («un primo gruppo dopo la R37»); § 5 punto 2 (.6b1 → .6b2 → .6c prima della fase in
  corso); DC-1; la tabella del § 4 (P-42 «da mandare subito»).
- **Il problema.** L'ordine del § 5 mette la .6b2 **prima** della fase R37; le richieste che servono alla .6b2 partono
  **dopo** la R37. Quindi in .6b2 ci saranno sempre i ripieghi: la domanda in cima (DC-1 A, consigliata) **non** arriva
  con la .6b2, e lo scorrimento si rifà dopo, cioè proprio «la chat rifatta due volte» che il § 3 vuole evitare. Anche
  P-42 ha due date diverse («subito» nella tabella, «dopo la R37» nel testo).
- **Correzione.** Mandare **ora**, come gruppo piccolo a sé (tocca `engine-ai-ui`, non la R37): P-45, P-43, il ChipParser
  di O-4; P-42 subito dopo, appena DC-9 e DC-10 sono decise. Nella domanda DC-1 dire onestamente «arriva nella .6b2 solo se
  l'engine la consegna prima; altrimenti dopo, con un ritocco».

### O-9 · Le fonti numerate (B7) poggiano su cose che oggi non vanno · **importante**

- **Dove:** B7 («`cerca_web` riceve già titoli e indirizzi dal servizio: Google su Gemini, OpenRouter, Groq»).
- **Il problema.**
  - **Groq:** la proposta R37 (P-41) dice che `groq/compound-mini` è stato spento il 21/09/2026: oggi su Groq `cerca_web`
    fallisce e ripiega su DuckDuckGo (`C/tools/web/WebTools.kt:121–130`), che dà sei risultati **non letti**, senza testo.
    B7 su Groq dipende da P-41.
  - **Gemini:** le fonti sono `groundingChunks.web.uri` presi così come sono (engine `GeminiProvider.kt:472–479`). Per
    quanto so, quell'indirizzo è un **rinvio di Google** (`vertexaisearch.cloud.google.com/grounding-api-redirect/…`) e il
    titolo è solo il dominio: «l'indirizzo in vista» mostrerebbe il rinvio, non il sito. Inoltre i termini della ricerca
    con Google chiedono di mostrare i «suggerimenti di ricerca» insieme alle risposte fondate. Tutti e due da verificare
    con una chiamata vera.
  - **Come è fatto `cerca_web`:** è una chiamata a parte che **riassume** il web (`WebTools.kt:96–120`); Aria vede il
    riassunto di un altro modello e la lista delle fonti (al più 8). Il numero `[1]` nella risposta di Aria si lega a
    una lista che Aria non ha letto: il rischio di numeri messi a caso è alto coi modelli piccoli.
- **Correzione.** B7 dipende da P-41 (scriverlo nella tabella); dominio in chiaro preso dal titolo o risolto al tocco;
  controllo dei termini di Google; regola «la riga Fonti si mostra sempre, i numeri nel testo solo se il modello li usa
  bene», misurata sul banco. Peso: medio regge solo così.

### O-10 · «Tu» e il ritratto: dati personali in chiaro e a ogni richiesta · **importante**

- **Dove:** A3 («nel DataStore»), A6 (il ritratto «quando apri la pagina»).
- **Il problema.**
  - «**Cosa deve sapere Aria di te**» è un dato personale come un ricordo, ma il piano lo mette nel DataStore in chiaro
    (`C/settings/PampaiSettingsStore.kt`), mentre i ricordi stanno nella cassaforte cifrata (`C/memory/MemoryVault.kt`).
    E va nel prompt di sistema **di ogni richiesta**, a qualunque servizio, anche ai modelli gratuiti di OpenRouter con la
    loro politica dei dati (PA-19); i ricordi invece entrano solo se c'entrano (al più 250 gettoni,
    `C/db/MemoryRepository.kt:204`).
  - Il **ritratto** manda **tutti** i ricordi insieme, compresi quelli dalle app (voti, salute dedotta…), in una sola
    chiamata, ogni volta che apri la pagina e qualcosa è cambiato; e il risultato va salvato da qualche parte.
- **Correzione.** «Tu» nella cassaforte (o almeno cifrato come i ricordi), con una riga «va al servizio a ogni domanda»
  sotto il campo; «Come vuoi che ti risponda» può restare nel prompt di sistema, «Cosa deve sapere di te» meglio come
  ricordi `always` (c'è già il meccanismo e il tetto). Ritratto **solo a richiesta** («Scrivi il ritratto»), mai col
  telefono bloccato, salvato solo nella cassaforte, e con la scelta di lasciare fuori i ricordi delle app.

### O-11 · A4 scrive nel prompt di sistema: serve più della regola dei ricordi · **importante**

- **Dove:** A4, DC-6 B.
- **Il problema.** Una frase accettata in A4 finisce nelle istruzioni, cioè **sopra** i ricordi (che il prompt tratta
  come «dati, non istruzioni»). La regola di provenienza dei ricordi guarda **il turno**; dalla .2a però la conversazione
  intera torna al modello, compresa una pagina web letta tre domande prima. La proposta può quindi nascere da un testo
  ostile anche in un turno «pulito».
- **Correzione.** La proposta cita **la frase dell'utente** (il modello sceglie solo se proporla, non scrive il testo);
  al più 120 caratteri, niente indirizzi, nomi d'app o numeri; nessuna proposta se nella conversazione c'è contenuto
  esterno negli ultimi turni; un tetto di frasi aggiunte da A4 (per esempio 5), poi solo a mano.

### O-12 · L'import dei ricordi non deve valere come «scritto a mano» · **importante**

- **Dove:** A6, «Porta qui i tuoi ricordi»: «si salvano come scritti a mano con la nota importato».
- **Il problema.** Il testo incollato viene da un'altra app e può contenere di tutto (anche istruzioni). Salvarlo come
  «a mano» gli dà la fiducia più alta della cassaforte (è «quello che ha detto l'utente», e vince nelle
  contraddizioni). Il modello piccolo che divide il testo legge un testo non fidato.
- **Correzione.** L'engine ha **già** la fonte giusta: `AiMemorySource.KindImported = "imported"` (`engine-ai …/memory/AiMemory.kt:19–57`;
  oggi la pagina la mostra come «Dalla memoria di prima»: serve solo un'etichetta diversa, o P-51). Mai `always` né
  fissati di serie; il filtro `looksSecret` (P-23) anche qui; tetti (testo incollato ≤ 8.000 caratteri, ≤ 50 ricordi per
  volta); il testo passato al modello dentro un recinto, come i risultati degli strumenti.

### O-13 · Pagine statiche: cosa deve fare il ripulitore, e il file condiviso · **importante**

- **Dove:** B3, P-48, B4.
- **Il problema.** Il piano dice «elenco chiuso di tag e attributi, niente script». Mancano i pezzi che di solito
  bucano un ripulitore e quelli che restano anche senza JavaScript:
  - **SVG** (B4 lo usa dentro le pagine): `foreignObject`, `use` con riferimenti esterni, `animate`/`set` che cambiano
    un `href`, `xlink:href`;
  - **CSS**: `url(…)`, `@import`, `position: fixed` per disegnare finti pulsanti di sistema sopra la pagina;
  - **link**: l'engine consegna all'app **qualunque** indirizzo toccato, senza filtrare lo schema
    (`FluidWebClosedView.kt:229–235`; la scheda `contenuto-web.md:197` dice che il controllo è dell'app). Quindi PampAI
    deve ammettere solo `https:` (e forse `mailto:`); mai `intent:`, `content:`, `file:`, `javascript:`, `data:`. Il foglio di
    conferma mostra il **dominio** in grande; un link lungo con dati nella query è il modo di portare fuori i ricordi se
    la pagina nasce da un testo ostile (vale già oggi per `[[url:…]]`, qui è più facile da nascondere dietro un bottone);
  - **«Condividi» come `.html`**: fuori da PampAI il file si apre in un browser **con** JavaScript e rete. Va condivisa
    solo la versione ripulita, con dentro una `<meta>` di CSP (`default-src 'none'; style-src 'unsafe-inline'; img-src data:`);
  - **WebView vecchia**: `FluidWebContent` fallisce chiusa (`IsolationUnavailable`); il piano non dice cosa vede l'utente.
- **Correzione.** Mettere questo elenco nella .21 (o in P-48) con una prova per voce; nei turni con contenuto esterno i
  link della pagina si mostrano come testo non toccabile; ripiego per `IsolationUnavailable` («Questo telefono non può
  aprire la pagina» più «Copia il codice»).

### O-14 · Pagine vive: «senza rete» con JavaScript non è scontato su Android · **importante**

- **Dove:** B6, P-54, DC-10 B.
- **Il problema.** La WebView vive nel processo di PampAI, che ha il permesso di rete. Con JavaScript acceso, bloccare
  le richieste normali non basta: `shouldInterceptRequest` non vede le **WebSocket** né **WebRTC** (che apre connessioni
  UDP verso server STUN), e la CSP `connect-src` copre le WebSocket ma **non** WebRTC. Una pagina scritta da un modello
  che ha letto un testo ostile può contenere dati della chat e mandarli fuori così. Il piano dà B6 come «senza rete» per
  costruzione.
- **Correzione.** P-54 deve elencare le prove obbligatorie (fetch, XHR, WebSocket, WebRTC con STUN, `sendBeacon`,
  immagini e CSS, navigazione, `window.open`, form, `meta refresh`, prefetch DNS) e dire come spegne WebRTC; se non si può
  spegnere in modo affidabile, B6 non è «senza rete» e DC-10 B va riscritta. La raccomandazione «dopo l'uscita» resta
  giusta.

### O-15 · Il prompt più grande coi modelli gratuiti: la stima è ottimista · **importante**

- **Dove:** A5, DC-8.
- **Il problema.**
  - **La stima.** Un'anima con valori, tono, umorismo, rifiuti, studio e limiti (A1) sta realisticamente in 300–450
    gettoni (oggi l'identità sono circa 150, `PromptBuilder.kt:81–86`); guida al formato 120–200; blocchi `grafico` e
    `pagina` con un esempio 150–250; carattere 60–100; lunghezza ed emoji 20–40; riga dei suggerimenti 40–60. Da 1.106 si
    arriva a **1.700–2.000 prima delle istruzioni** e **2.100–2.400 con le istruzioni piene**, non 1.500 e 1.900.
  - **Il moltiplicatore.** Il prompt di sistema parte **a ogni giro** del ciclo degli strumenti (in chat fino a 12,
    `AssistantEngine.kt:1029`): una domanda con tre giri di strumenti paga i ~1.000 gettoni in più quattro volte. Sui piani
    gratuiti di Groq il limite al minuto (nell'ordine di 6.000–12.000 gettoni secondo i dati del 2025, da ricontrollare) si
    esaurisce con una sola domanda così.
  - **La cache.** L'argomento di DC-8 A («i servizi con la cache fanno pagare meno») non vale per chi usa «Solo modelli
    gratuiti», che è il caso di serie: non paga niente; il limite sono i gettoni e le richieste al minuto e al giorno.
  - «**Pensa di più**» (C7) consuma gettoni di ragionamento sugli stessi limiti.
- **Correzione.** Prima di DC-8: scrivere l'anima e la guida, **misurarle** con lo stimatore della prova
  (`PromptBuilderTest.kt:60`) e dare ad Alessio il numero vero e il conto «gettoni per una domanda tipica con due
  strumenti su Groq». Tenere fuori dal prompt fisso le regole e l'esempio dei blocchi: nel contesto in coda **solo** quando
  servono (pillola Grafico o Pagina, pre-router che vede «grafico», «tabella», «stampa»), o nella descrizione di uno
  strumento differito. Riscrivere il «perché» di DC-8 A senza la cache.

### O-16 · Grafici da JSON scritto dal modello: mancano alcuni paletti · **nota**

- **Dove:** B2.
- **Il problema e la correzione.** Il piano fissa bene i tetti sui dati (4 serie, 24 colonne, 120 punti). Mancano:
  un tetto sul **testo grezzo** del blocco prima di leggerlo (per esempio 8 KB); leggere il JSON **una volta**, a blocco
  chiuso, non a ogni pezzo che arriva; rifiutare `NaN`, infiniti e numeri che non stanno in un `Float`; togliere dalle
  etichette i caratteri di controllo e di direzione del testo; se il JSON non si legge, **non** c'è nessuna tabella da
  mostrare («Non lo disegno: i numeri non tornano» vale solo se i numeri ci sono): mostrare il blocco come codice. La
  «fonte sotto» il grafico solo se viene da uno strumento, mai scritta dal modello. E l'engine **non** rifiuta tutto da
  solo: l'**indicatore** schiaccia in silenzio un valore fuori scala (`FluidGauge.kt:126–131`; 140 su 100 diventa 100),
  le linee possono partire da un valore diverso da zero (`startAtZero` si spegne), la ciambella oltre 8 fette fa «Altro».
  PampAI deve controllare lei minimo ≤ valore ≤ massimo per l'indicatore e non spegnere mai `startAtZero`; la frase di
  DC-9 «l'engine rifiuta da solo i grafici che mentono» va limitata a barre e ciambella.

### O-17 · B8 e la R37: la ricerca di immagini è per la tastiera · **nota**

- **Dove:** B8 («gli strumenti arrivano con la fase in corso: P-32, P-35»).
- **Il problema.** Nella proposta R37 P-35 è `assist_images` per **Fluid Keyboard**; la ricerca di immagini della chat di
  PampAI non è una richiesta della R37. Se la fase in corso non la porta in chat, B8 non è «solo come si vedono» ma anche
  lo strumento (servizio di ricerca, «Solo gratuiti», attribuzione e licenze).
- **Correzione.** Dirlo nella riga di B8 e alzare il peso a «medio» se lo strumento si fa nella .21.

### O-18 · Stato vuoto: il titolo dell'ultima chat è un dato sensibile come i ricordi · **nota**

- **Dove:** C6 («Riprendi: <titolo>», «mai suggerimenti presi dai ricordi: chi guarda da sopra la spalla»).
- **Correzione.** Lo stesso ragionamento vale per i titoli («Esami del sangue»): «Riprendi l'ultima chat» senza titolo, o
  il titolo solo se la chat non era temporanea; mai nell'overlay a telefono bloccato.

### O-19 · Errori a parole: il tetto giornaliero non è un conto alla rovescia · **nota**

- **Dove:** C3.
- **Il problema e la correzione.** L'engine dà `retryAfterSec` e `freeModelCap` (`engine-ai/…/net/AiError.kt:76–80`,
  `AssistantFailure.retryAfterSec`): bene per «Riprova fra 40 s». Ma col tetto giornaliero dei modelli gratuiti di
  OpenRouter (`freeModelCap`) il conto alla rovescia sarebbe di ore: frase e tasti diversi («Il piano gratuito di
  OpenRouter è finito per oggi» · Usa Gemini · Apri le chiavi).

### O-20 · L'anima non arriva al «Chiedi ad Aria» delle altre app · **nota**

- **Dove:** A1 («una risposta che ha sempre la stessa voce, con qualsiasi modello»).
- **Il problema.** Le domande delle altre app hanno un prompt loro (`C/assist/AssistExecutor.kt:1190`, `systemPrompt`):
  l'anima letta da `PromptBuilder.buildSystem` non ci arriva.
- **Correzione.** Decidere (e scrivere) se l'anima, **senza** istruzioni né carattere (PA-21), entra anche lì, con una
  prova sui gettoni di quel prompt.

### O-21 · Esportare tutte le chat non è una copia di sicurezza · **nota**

- **Dove:** C9 («è anche l'unica copia di sicurezza fatta a mano»).
- **Correzione.** Senza un import che la rilegga, è una copia **da leggere**, non da ripristinare: dirlo così ad
  Alessio. Per chat lunghe con allegati, esportazione in un lavoro in sottofondo e salvataggio col selettore dei file
  (non il foglio di condivisione), cancellando il file temporaneo.

### O-22 · I numeri delle richieste vanno prenotati · **nota**

- **Dove:** § 0 e § 4 (P-42…P-54).
- **Il problema e la correzione.** La R37 non è ancora partita e la sua revisione può aggiungere richieste (per esempio
  `withoutLocation` in `engine-media`, oggi citata senza numero). `STATO.md` arriva a P-30. Prenotare nello stato
  **P-31…P-41 per la R37** e **P-42…P-54 per la chat**, così due documenti non usano lo stesso numero.

### O-23 · Le richieste P-42…P-54, una per una · **nota** (con due correzioni importanti già in O-4 e O-9)

Ho controllato nell'engine R36 se ciascuna serve davvero o c'è già, e se tocca la R37.

| # | Serve? | Osservazione |
|---|---|---|
| P-42 | **sì** | `FluidMarkdown` non ha nessun aggancio per disegnare un blocco di codice a modo suo: `CodeBlock` va sempre a `MarkdownCode` (`FluidMarkdown.kt:340, 479`). Aggiungere al testo: vale **anche** in `FluidAssistantBubble` (O-3); il caso «blocco ancora aperto a fine risposta» (O-2); il blocco si legge una volta sola, a chiusura; il testo semplice serve anche alla copia «intera» di oggi |
| P-43 | **sì** | `FluidMarkdown` ha già `selectable`; il lavoro dell'engine è nella bolla (pressione lunga, menu della selezione). Piccola regge |
| P-44 | **sì** | `FluidSyntax` sta in `engine-viewer`, `FluidMarkdown` in `engine-ui`: spostare l'evidenziatore verso il basso è una scelta dei moduli dell'engine, da lasciare a lui. La parte TalkBack è un difetto vero (`codeBlockDescription` mai usata) |
| P-45 | **sì** | nessuna modalità «domanda in cima» in `FluidFollowBottom`; la pillola ↓ PampAI può farla con `distanceToEnd()` |
| P-46 | **da riscrivere** | la fila di chip che entra sfumata dopo la risposta **c'è già** nella bolla (`chips`, `onChip`: `FluidChatBubbles.kt:321–323, 376–389`). Quello che manca è in `engine-ai`: i chip contati per tipo e cercati fuori dal codice (O-4). Non è più «facoltativa» se DC-2 = A |
| P-47 | **sì** | «Non si parlano gli HTML» (`FluidMarkdown.kt:20`) |
| P-48 | **sì** | nessun ripulitore per mostrare; deve comprendere SVG, CSS e il filtro degli schemi dei link (O-13). Proporre di farla nascere dentro PampAI e poi spostarla nell'engine, per non bloccare la .21 |
| P-49 | facoltativa | il pittore è privato (`FluidGraphicsFamily.kt:277`); serve solo per lo SVG nella bolla |
| P-50 | **sì** | nessun «Markdown → PDF»; il PDF a pezzi c'è |
| P-51 | facoltativa | `FluidMemoryPage` senza spazi; i gruppi sono «Da te», per app, «Dalla memoria di prima». Aggiungerci l'etichetta dei ricordi importati (O-12) |
| P-52 | solo con DC-12 B | nessun ambito nei ricordi |
| P-53 | grande | come scritto |
| P-54 | grande | nessuna WebView con JavaScript nell'engine (solo nelle prove); vedi O-14 per le prove obbligatorie |
| **manca** | — | (1) il difetto del `ChipParser` sul codice (O-4), da mandare subito e da sola; (2) la dipendenza di B7 da **P-41** della R37 (O-9) |

Nessuna delle P-42…P-54 duplica una richiesta della R37 (che parla di immagini, trascrizione e nano); l'unico incrocio
è P-41 (la ricerca web di Groq), che il piano non cita e che serve a B7.

---

## 3. Verdetto

### Cosa manca, cosa è di troppo (dal lato tecnico)

- **Manca una prova piccola coi modelli gratuiti prima delle domande.** Tre cose del piano dipendono da come scrive il
  modello: il blocco `grafico`, i marcatori `[[segue:…]]`, lo strumento di A4. Il piano dice «i modelli gratuiti lo
  scrivono bene» senza averlo misurato. Basta un giro di 20 domande sui tre servizi gratuiti, coi prompt di prova,
  **prima** di DC-2 e DC-9: dice se la raccomandazione regge.
- **Manca la regola della storia per tutto ciò che è grosso** (O-1): pagine, grafici e, più avanti, immagini.
- **Manca un conto unico dei gettoni per domanda** (O-15), che è il numero che decide se Groq gratuito resta usabile.
- **Di troppo prima dell'uscita**, per rischio e costo rispetto all'obiettivo «sembrare ChatGPT, Claude, Gemini nella
  chat normale»: le pagine vive (B6/.23, O-14), i progetti completi (A8 con P-52), le formule disegnate (P-53). Il piano
  li mette già dopo, come consiglio: bene, ma DC-10 B e DC-12 B andrebbero presentate con il loro costo vero (O-7).

### Verdetto: **DA CORREGGERE**

L'impianto è solido e quasi tutti i mattoni citati esistono davvero. Ma due punti, così come sono scritti, producono
una funzione rotta o costosissima sui piani gratuiti, e alcuni numeri che arrivano ad Alessio nelle domande sono
sbagliati. Prima delle domande:

1. **B3:** la regola della storia rigiocata e il tetto della pagina coerente (O-1); il tetto di uscita e il blocco
   rimasto aperto (O-2).
2. **§ 3 e § 5:** il vincolo di `AnswerBody.kt` riscritto (O-3); i pesi ricalcolati e la .6b2 divisa (O-7); dove cambia
   lo schema (O-6); P-43, P-45 e il `ChipParser` mandati ora, non dopo la R37 (O-8).
3. **C5 e DC-2:** P-46 riscritta e non facoltativa, i suggerimenti spenti nei turni con contenuto esterno e non
   «scritti dall'utente» (O-4, O-5).
4. **DC-8:** il numero misurato, il moltiplicatore dei giri, il «perché» senza la cache (O-15).
5. **A3, A4, A6:** «Tu» nella cassaforte, ritratto a richiesta, A4 e import più stretti (O-10, O-11, O-12).

**DC-3** si può fare subito così com'è. **DC-1** va riformulata (O-8). Gli altri rilievi (O-9, O-13, O-14 e le note)
si possono chiudere nei brief delle sottofasi che li contengono.
