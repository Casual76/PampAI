# Verifica 1 della `.6b2` · La logica

Ramo `f12/6b2-azioni`, testa `3878e90`, intervallo `3e2487e..3878e90` (tappe 1–6). Revisione solo di lettura: niente build,
prove, dispositivi né rete. L'interfaccia (riga, menu, TalkBack, contrasto) la guarda l'altro revisore.

## Verdetto: **UNISCE**

Non ho trovato rilievi bloccanti. I rilievi 1–4 vanno corretti, anche nella `.6b2-bis`. Gli altri sono note.

Ho controllato queste cose e non ho rilievi: lo schema Room resta alla v14 (`PAMPAI_DB_VERSION = 14`,
`core-assistant/schemas` uguale alla base, niente `15.json`); nessun manifest né file Gradle toccati; `engine/`,
`engine.properties`, `piano.md` e `STATO.md` sono invariati; nelle prove non ci sono chiavi vere (`token:
valoreinventatoperlaprova1234` è inventata). Il prompt di sistema non dipende da `rewrite`/`rewriteSource`. Il contesto della
storia è ricostruito e non sottratto (`PromptBuilder.strippedTurnContext`). La variante passa dalla stessa strada di
«Rigenera» (stesso `ModelPolicy`, nessun `deep`). Il codice nuovo di `AssistantEngine` sta nelle sue funzioni
(`repairAnswer`, `rewriteSourceFor`, `pruneFailedAttempts`). «Copia» manda `message.text` e «Copia come testo semplice» usa le
opzioni di serie. Il registro `AriaVoce` non contiene testo. Il file condiviso sta sotto `cacheDir/fluid-share/chat-‹uuid›/`,
e l'indice è fuori da quella cartella.

---

## Rilievi

### 1. Un apice inverso isolato fa saltare il ripiego di P-60 per tutto il resto della risposta — **da correggere**

- **Dove:** `core-assistant/…/chat/MarkdownCode.kt:80–120` (`inline`, `closingRun`), usato da `AriaChips.repair`
  (`chat/AriaChips.kt:34–41`), `AriaMarkdown.protectInlineCode` (`F/chat/AriaMarkdown.kt:61`) e `PlainText.inline`.
- **Il difetto:** `inline` cerca la chiusura di uno spezzone su **tutto** il testo normale fra due blocchi recintati,
  attraversando le righe vuote. In CommonMark, e nel parser dell'engine (`FluidMarkdownParser.inlines`, un paragrafo per
  volta), uno spezzone non esce dal suo paragrafo. Un apice inverso senza compagno si accoppia quindi con l'apice
  d'apertura del primo spezzone vero dei paragrafi dopo, e da lì in avanti tutte le coppie sono sfasate.
- **Scenario:** il testo grezzo ha tre paragrafi:

  ```text
  Il tasto ` sta in alto a sinistra.

  Poi scrivi `x = a[[0]]` e premi Invio.

  [[apri:Terminale]]
  ```

  - `MarkdownCode` prende come «codice» il tratto da «tasto `» fino a «scrivi `», poi tratta `x = a[[0]]` come testo
    normale.
  - `repair` toglie `[[0]]` e la rete di sicurezza passa, perché `chipParserClean` dà lo stesso testo
    dell'orchestratore. In Room finisce `x = a`, cioè il difetto di P-60 che il ripiego doveva togliere, e nella bolla
    nessun U+2060 lo protegge.
  - Al contrario, se un chip vero cade dentro il tratto sbagliato resta come testo nel salvato. Il chip va perso e,
    mostrato, prende il U+2060 e si vede come `[⁠[apri:…]]`.
- **Correzione suggerita:** chiudere la ricerca dello spezzone alla prima riga vuota, come fa CommonMark. Aggiungere una
  prova con un apice isolato in un paragrafo prima del codice.
- **Sicurezza:** alta sul meccanismo (l'ho seguito sul codice). Il caso è raro: serve un apice inverso isolato nel testo
  normale.

### 2. Il nome del file e l'oggetto della condivisione portano il titolo non ripulito — **da correggere**

- **Dove:**
  - `core-assistant/…/chat/ChatShareFiles.kt:61`: `fileName(header.title)` sul titolo grezzo;
  - `F/chat/ChatShare.kt:21–22`: `subject` e `title` di `FluidShareItem` col titolo grezzo;
  - `F/chat/ChatViewModel.kt:1269`: `SharedChat(written.file, conversation.title)`.
- **Il difetto:** `AiCredentialText.scrub` si applica solo al `# titolo` dentro il file
  (`ChatMarkdownExport.kt:63`). Il nome del file tiene lettere, cifre, `-` e `_`, cioè proprio i caratteri di una chiave.
  Quel nome finisce nell'Uri che riceve l'altra app, e il titolo grezzo finisce nell'oggetto (`EXTRA_SUBJECT`) e
  nell'anteprima del selettore.
- **Scenario:** in una **chat temporanea** il titolo resta per sempre la prima domanda troncata a 80 caratteri
  (`ConversationsRepository.rename`: «mai a una temporanea»; `AssistantEngine.kt:498–499`). Lo stesso succede in una chat
  normale quando il titolo automatico non arriva. Prendiamo come prima domanda «La mia chiave sk-proj-AbCd… non va,
  perché?». Con «Condividi»:
  - dentro il file c'è `# La mia chiave [chiave tolta] …`;
  - ma il file si chiama `La mia chiave sk-proj-AbCd… non va, perché_.md`;
  - e l'oggetto della mail è la chiave in chiaro.

  È il caso che il § 2.3 vuole evitare («una chiave o un gettone incollati per sbaglio non escono»).
- **Correzione suggerita:** passare il titolo da `ChatMarkdownExport`/`scrub` prima di `fileName`, e usare lo stesso
  titolo ripulito in `SharedChat`. Aggiungere una prova su nome e oggetto.
- **Sicurezza:** alta.

### 3. Le risposte fermate a metà portano nel file, e nelle due copie, i marcatori grezzi dei chip — **da correggere**

- **Dove:** `core-assistant/…/chat/ChatMarkdownExport.kt:98` (ramo `CANCELLED`) e `:104` (`clean` non tocca i marcatori);
  `F/chat/MarkdownLite.kt:27` (`AriaPlainText.of` con le opzioni di serie).
- **Il difetto:** una risposta fermata o fallita salva in Room `Answering.partial`, che è il testo **grezzo** del giro
  (`AssistantEngine.onAnswerCancelled`/`closeCancelledTurn` → `conversations.cancel(…, partial)`; brief § 3.1). Il file usa
  quel testo così com'è, mentre il § 2.3 chiede «niente marcatori dei chip fuori dal codice».
- **Scenario:** Aria scrive «…ecco fatto. [[apri:Meteo]]» e l'utente tocca Stop proprio mentre arrivano i chip.
  - Nel file c'è `[[apri:Meteo]]`, oppure un `[[segue:Fa` tagliato, seguito da «_(fermata a metà)_».
  - Lo stesso testo esce da «Copia come testo semplice», che dal ⋯ e dalla pressione lunga si apre anche su una risposta
    fermata con del testo. Da «Copia» esce già oggi.
- **Correzione suggerita:** per `CANCELLED` (e `FAILED` dove si mostra il testo) togliere i marcatori solo fuori dal codice,
  con `MarkdownCode.mapProse`, e tagliare il `[[` aperto in coda, come fa `AriaMarkdown.cutOpenChip`.
- **Sicurezza:** media. Il caso è raro, ma la regola del brief è esplicita.

### 4. Comportamenti nuovi senza una prova che cada se tolti — **da correggere**

- **`rewriteSourceOf`** (`ConversationsRepository.kt:627`): nessuna prova controlla che il testo di prima **non** parta
  - per un turno privato o di ricerca (`PRIVATE_OUTCOMES`);
  - per uno scambio col sigillo (`fence`);
  - per una risposta non `DONE`.

  Se si toglie una di queste righe, oggi le prove restano verdi. Il caso del turno privato è una regola di riservatezza:
  il testo di un turno privato andrebbe al modello nel contesto in coda.
- **Il collegamento di N-15 nel motore** (`AssistantEngine.kt:984`, chiamato dopo `commitTurn` e dopo `acceptResearch`): la
  mutazione M5 spegne `dropEmptyFailedSiblings`, ma nessuna prova passa da `execute`.
  - Se si toglie la chiamata `pruneFailedAttempts(run, begun)`, oppure il filtro `Anchor.Regenerate`, nessuna prova cade.
  - Manca anche il caso «tentativo fallito, poi la riuscita col riprovo» sul motore vero.
- **Riconoscere una risposta della ricerca dal `Run`** (`AnswerActions.kt:219`, `:334`): il brief § 5.4 chiede una prova.
  `RegenerateVariantsTest.researchAnswerHasNoVariants` prova solo il parametro `research = true`. Non c'è una prova che
  `acceptResearch` scriva davvero `outcome = "research"` sul `Run` che la riga riceve.
- **`MarkdownCode`** non ha prove sue per:
  - i recinti a tilde;
  - un recinto rientrato di 4 spazi;
  - uno spezzone che attraversa un paragrafo (rilievo 1);
  - un `[[` dentro il testo o l'indirizzo di un link.
- **La pulizia dell'archivio nuovo** (`FreshStart.afterFreshArchive`) e `deleteAll` sulle cartelle `chat-*` non hanno una
  prova.
- **Sicurezza:** alta. L'ho cercato con `grep` su `core-assistant/src/test` e `feature-assistant/src/test`.

### 5. `MarkdownCode` e il parser dell'engine non vedono il codice allo stesso modo — **nota**

- **Dove:** `MarkdownCode.kt:31` e `:55–67`, contro `FluidMarkdownParser.kt:114–131` e `:274–275`.
- **Le differenze:**
  - l'engine accetta un recinto con **qualunque** rientro (`line.trim()`), `MarkdownCode` solo fino a 3 spazi;
  - l'engine accetta apici inversi nell'informazione del recinto, `MarkdownCode` no.
- **Scenario:**
  - In un elenco annidato con un blocco ```` ``` ```` rientrato di 4 spazi, il blocco si salva per caso: le due file da tre
    apici si accoppiano come «spezzone in linea».
  - Lo stesso blocco con `~~~`, invece, perde i `[[…]]` nel salvato, mentre l'engine lo mostra come codice.
  - «Leggi» lo legge ad alta voce: `PlainText.reading` (`PlainText.kt:70`) non lo vede come recinto, e `PlainText.of` sì
    (`trimStart().startsWith("```")`). Un blocco ```` ``` ```` rientrato di 4 spazi viene quindi letto riga per riga.
- Il codice rientrato senza recinto non lo riconosce nessuno dei due: lì i `[[…]]` si perdono come prima, senza
  regressione.
- **Sicurezza:** alta sul confronto; il caso è raro.

### 6. Il riprovo da solo di una variante fallita la trasforma in «Di nuovo» — **nota**

- **Dove:** `F/chat/ChatViewModel.kt:600–605` (`retryClock.start(…) { regenerateNow(message) }`, senza `rewrite`).
- **Scenario:** l'utente sceglie «Più breve» e la domanda finisce in un 429 al minuto. Il conto parte e riprova
  `Anchor.Regenerate(fallita)` senza variante; comunque `rewriteSourceOf` darebbe null, perché la fallita non è `DONE`.
  - Arriva una risposta lunga quanto la prima, senza che l'utente l'abbia chiesto.
  - N-15 toglie il tentativo vuoto, quindi non resta traccia che si era chiesta una variante.
- Il § 1.2 vuole «Riprova» senza varianti, ma qui la scelta la fa l'app da sola. **Correzione possibile:** ricordare
  `rewrite` e la risposta d'origine per la domanda, finché dura il conto, oppure non far partire il riprovo da solo dopo una
  variante.
- **Sicurezza:** alta sul comportamento.

### 7. N-15: cosa si perde insieme al tentativo — **nota**

- **Dove:** `ConversationsRepository.kt:596–620`.
- **Il limite del giorno:** con le corse dei tentativi tolti sparisce l'informazione sul limite del giorno, che
  `limitedByQuestion` (`ChatViewModel.kt:784`) legge dalle versioni di prima.
  - **Scenario:** Gemini fallisce col limite del giorno e senza testo; «Usa Groq» riesce; N-15 toglie il tentativo di
    Gemini.
  - Se poi la stessa domanda fallisce di nuovo, «Usa Gemini» torna proposto e la frase non nomina più Gemini. Il report lo
    dice solo a metà (§ 7).
- **I file degli allegati:** a differenza di `discardVersion` (`:568`, `:583`), le righe `attachments` dei tentativi tolti
  si cancellano (`:610`) **senza** cancellare i file su disco. Oggi le risposte di Aria di solito non hanno allegati,
  quindi il rischio è basso; ma se succede restano file senza nessuno che li usi.
- **Sicurezza:** media.

### 8. Nomi degli allegati che arrivano da `lastPathSegment` — **nota**

- **Dove:** `F/chat/ChatViewModel.kt:1659` (`… ?: uri.lastPathSegment ?: "allegato"`) e `ChatMarkdownExport.kt:86`.
- **Scenario:** un fornitore di documenti che non dà `DISPLAY_NAME` restituisce un `lastPathSegment` del tipo
  `primary:Download/Ricette/dispensa.jpg`. Nel file finisce «Allegati: primary:Download/Ricette/dispensa.jpg», cioè un
  percorso, che il § 2.3 esclude.
- **Correzione suggerita:** nel file tenere solo la parte dopo l'ultimo `/` o `:`.
- **Sicurezza:** bassa sulla frequenza, alta sul meccanismo.

### 9. Una condivisione pronta durante una rotazione può andare persa — **nota**

- **Dove:** `F/chat/ChatViewModel.kt:1269` (`shareRequests` è un `MutableSharedFlow` senza `replay`) e `F/chat/ChatRoute.kt:232`.
- **Scenario:** l'utente tocca «Condividi» e ruota lo schermo mentre il file si prepara. Il lavoro non si annulla
  (`isChangingConfigurations`), ma se `tryEmit` arriva quando il `LaunchedEffect` della pagina vecchia è finito e quello
  nuovo non è ancora partito, nessuno lo raccoglie.
  - Il selettore non si apre e il tasto torna acceso.
  - Il file resta, finché non lo toglie la regola dell'ora.
- Basta toccare di nuovo, quindi il danno è piccolo.
- **Sicurezza:** media.
