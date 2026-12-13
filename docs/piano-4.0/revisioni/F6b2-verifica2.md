# F12.pampai.6b2 · Verifica 2 · Il giro 1 di correzioni

**Revisore:** Opus, indipendente, solo lettura. **Data:** 13/12/2026.
**Cosa ho guardato:** `git diff 57bf40c 633c21d` (12 commit di codice, da `ff1308f` a `c65b10d`, più il report a `633c21d`),
letto **solo dai commit**, mai dal disco. Il parser dell'engine l'ho letto dal sottomodulo `engine` a `9ef28de`, che è lo
stesso a `57bf40c` e a `633c21d`. Non ho lanciato build, prove, dispositivi né rete.

Percorsi: **C/** = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`, **F/** =
`feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/`, **MDP** =
`engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidMarkdownParser.kt`. Le righe sono quelle di `633c21d`.

## Verdetto: **UNISCE**

Non ho trovato rilievi bloccanti. Quasi tutti i rilievi dei tre verbali sono chiusi davvero nel codice, e quasi sempre con
una prova che cade sul comportamento di prima. Restano tre cose **da correggere**, piccole, anche nella `.6b2-bis`:
- i marcatori dei chip in «Seleziona testo» e in «Copia» su una risposta fermata (rilievo nuovo 1, che chiude il rilievo 3);
- l'anteprima calcolata a ogni pezzo di testo mentre Aria scrive (rilievo nuovo 2);
- una prova per l'azione TalkBack «Rigenera / Riprova» con la sua ancora nuova (rilievo nuovo 3).

Le altre sono note.

**Le cose da non cambiare** sono invariate rispetto a `57bf40c`. Nel diff non ci sono:
- file Gradle, manifest, `engine/` (il puntatore del sottomodulo è lo stesso, `9ef28de`) ed `engine.properties`;
- `core-assistant/schemas`.

Room resta alla **v14**. `PampaiDatabase.kt` ha in più solo la query `RunDao.updateGroups` (un `UPDATE` di una colonna che
c'era già). La chiave nuova `dayLimitedBefore` sta nel JSON di `groupsJson` e ha un valore di serie, quindi le righe vecchie
si leggono come prima.

---

## I rilievi dei tre verbali

### La logica (`F6b2-verifica1-logica.md`)

| # | Rilievo | Stato | Note |
|---|---|---|---|
| 1 | Un apice isolato sfasa gli spezzoni | **chiuso** | La chiusura si cerca solo nel suo blocco (`C/chat/MarkdownCode.kt:91–123`, `blockEnds` a `:148–167`). Ho confrontato le regole con `MDP:93–188`. Il confronto diretto col parser vero (`AriaMarkdownTest.codeMatchesTheEngineParser`) è una buona prova. Resta un caso diverso dall'engine: la nota nuova 4. |
| 2 | Titolo non ripulito nel nome, nell'Uri e nell'oggetto | **chiuso** | `ChatMarkdownExport.title` si usa per il `# titolo`, per `fileName` (`ChatShareFiles.kt:62`), per `SharedChat` e per `ChatShare.chooser`. `secretTitleNeverLeaves` controlla il nome del file, l'Uri, `EXTRA_SUBJECT`, `EXTRA_TITLE`, l'etichetta di `ClipData` e il contenuto. |
| 3 | Marcatori nelle risposte fermate | **parziale** | Il file e «Copia come testo semplice» sono a posto (`AriaChips.withoutMarkers`). «Copia» li dà ancora (punto aperto del report), e così il foglio «Seleziona testo», che il report non nomina: rilievo nuovo 1. |
| 4 | Comportamenti nuovi senza prova | **chiuso** | Le prove nuove ci sono tutte: `rewriteSourceSkipsPrivateAndFenced`, `failedThenRetryLeavesOneVersion` dal motore, `RESEARCH_OUTCOME` unica (con `researchRunHasNoVariants`), `MarkdownCodeTest`, `FreshStartTest` e `deleteAllKeepsEngineFolders`. Il report dice che L4–L7 cadono. |
| 5 | `MarkdownCode` diverso dall'engine sui recinti | **chiuso** | Un recinto si apre con qualunque rientro e anche con apici nell'informazione; si chiude come in `MDP:123`. Restano diversi la citazione con un recinto e le celle delle tabelle, come dichiarato. |
| 6 | Il riprovo da solo di una variante | **chiuso** | `askedVariant` (`F/ChatViewModel.kt:608–609`, `:1638–1641`). Tutte le strade di «Rigenera», «Riprova» e «Usa ‹servizio›» passano da `regenerate`, quindi la variante si dimentica quando deve. |
| 7 | N-15: file degli allegati e limite del giorno | **chiuso** | I file si cancellano dopo la transazione, come in `discardVersion`. `keepDayLimits` scrive su `groupsJson`, che solo l'inserimento riscrive: niente sovrascritture dopo. Il limite resta «per sempre» per quella domanda, come già per le versioni di prima. |
| 8 | Nome dell'allegato preso da `lastPathSegment` | **chiuso** | `attachmentName` nel file e nel caricamento (`F/ChatViewModel.kt:1721–1725`). |
| 9 | La condivisione persa girando lo schermo | **chiuso** | Ora è un `Channel(BUFFERED)` con `receiveAsFlow` (`readyWithoutPageWaits`). |

### L'interfaccia (`F6b2-verifica1-interfaccia.md`)

| # | Rilievo | Stato | Note |
|---|---|---|---|
| 1 | Due ancore sulla bolla | **chiuso** | Sulla bolla resta un'ancora sola. Il menu di TalkBack ha la sua ancora, alta 0 (`F/ChatMessages.kt:453–455`). `oneAnchorOnTheBubble` cade con due ancore. Resta il 2% di un'ancora sola: punto aperto B, qui sotto. |
| 2 | Il tocco su un tasto spento chiude la riga | **chiuso come garanzia** | Il difetto non si riproduce (U2 resta verde). `holdsTapWhenOff` (`F/AnswerActions.kt:185–190`) consuma solo il rilascio: lo scorrimento e la pressione lunga restano liberi. Non fa danni; si guarda nel collaudo A1. |
| 3 | TalkBack sulle fallite | **chiuso** | Si chiama «Riprova», e con un servizio solo riprova subito. Il «tocca due volte» muto non c'è più (`talkBackRetryAndDoubleTap`). |
| 4 | «Rigenera» di TalkBack solleva la risposta intera | **chiuso, senza prova** | L'anteprima corta ora c'è (`:336`). Manca una prova che l'azione apra il menu: rilievo nuovo 3. |
| 5 | La prova del contrasto | aperto (nota) | Fuori dal giro, come dichiarato. |
| 6 | Prove della riga | **chiuso** | Link, intestazione, «Riduci movimento», il tocco durante la scrittura, «Leggi» acceso. |
| 7 | «Seleziona testo»: prova debole e stato del foglio | **chiuso** | `sheetTextIsSelectable` (lente e maniglie), `sheetLinkOpens` e `rememberSaveable` dell'id. |
| 8 | «Solo modelli gratuiti» | **chiuso** | OpenRouter resta fuori; il `if` che non controllava niente è tolto. |
| 9 | N-15 dal motore | **chiuso** | Il lampo di «2/2» resta da guardare nel collaudo. |
| 10 | I limiti di D-H | aperto (nota) | Dichiarato. |
| 11 | «Leggi»: tre punti | **chiuso** a), b) **lasciato per decisione**, c) **coperto** | a) `micStopsReadingAtOnce`. c) Con `speaking` che segue le frasi e col paracadute, il «falso» perso non lascia più «Ferma» per sempre. |
| 12 | `AnswerActions` rinasce | aperto (nota) | Dichiarato. |
| 13 | Il selettore perso girando lo schermo | **chiuso** | Come la logica 9. |
| 14 | La frase del report su «Rigenera ▾» | **chiuso** | |

### Il collaudo sull'emulatore (`F6b2-qa-emulatore.md`)

| ID | Stato | Note |
|---|---|---|
| D-1 | **chiuso nel codice**, da confermare sul dispositivo | Vedi sotto, «D-1 in dettaglio». |
| D-2 | **chiuso nel codice** | `FluidGlassSheet` con margini, lo scorrimento e i tasti fermi. La barra dei gesti si guarda al passo B4. |
| N-A | **chiuso** | La card ha il suo margine di 16 dp; la prova (corretta in `c65b10d`) usa un numero scritto lei. |
| N-B | non toccato | Per decisione. |
| N-C | non toccato | È dell'engine. |
| N-D | **parziale** | TalkBack legge la descrizione senza il WORD JOINER. Il nodo `Text` lo ha ancora, come dichiarato. Effetto collaterale: nota nuova 5. |
| N-1 | non toccato | C'era già. |

### D-1 in dettaglio

La causa trovata è credibile: `isSpeaking` letto dentro `onDone`. La correzione non dipende più da `isSpeaking`:
- `systemPending` segue le frasi chieste e quelle finite, con `onDone`, `onStop` e `onError`;
- una frase rifiutata da `speak` esce subito dalla coda;
- `stop()` svuota tutto;
- un `onStart` vecchio, arrivato dopo uno stop, non rimette «parla».

Il paracadute di 30 s riparte a ogni segno della voce e a ogni cambio di `speaking`. `endReading` lo spegne.

Ho cercato una gara fra il thread di `speak` e quello delle risposte del motore in `publishSpeaking`, che non è atomico.
Perché `speaking` resti vero, il thread di `speak` dovrebbe restare fermo per tutta la durata di una frase, fra il calcolo e la
scrittura. È trascurabile, e per «Leggi» c'è comunque il paracadute.

---

## Rilievi nuovi

### 1. «Seleziona testo» e «Copia» su una risposta fermata danno i marcatori dei chip — **da correggere**

Chiude il rilievo 3 della logica, che oggi è a metà.

- **Dove:**
  - `F/SelectTextSheet.kt:51` e `:66–71`: `FluidMarkdown` con le opzioni di serie sul testo salvato grezzo;
  - `F/SelectTextSheet.kt:77`: «Copia tutto» copia `text` così com'è;
  - `F/ChatRoute.kt:272`: `onCopy` copia `message.text`;
  - per vedere quando si apre: `F/AnswerActions.kt:267–271` (`answerMenu` ha «Seleziona testo») e `F/ChatMessages.kt:326–328`
    (il menu c'è con `settled && hasText`, quindi anche su una fermata).
- **Scenario:** Aria scrive «…ecco fatto. [[apri:Meteo]][[segue:Fa» e l'utente tocca Stop. Nella bolla i marcatori non si
  vedono: li nasconde `AriaMarkdown.shown`. Poi pressione lunga › «Seleziona testo»:
  - il foglio mostra `[[apri:Meteo]][[segue:Fa` come testo, con le opzioni di serie, che non nascondono i marcatori;
  - «Copia tutto» li copia;
  - «Copia» dalla riga, che sotto una fermata c'è sempre, li copia anche lui.

  Anche «Leggi» dice il pezzo tagliato «segue Fa». `PlainText.inline` toglie solo i marcatori interi
  (`C/voice/PlainText.kt:46`, `:54`).
- **Cosa raccomando sul punto aperto del report («Copia»): correggerlo.**
  - Il § 2.1 dice «il testo come l'ha scritto Aria» perché parte dall'idea, scritta lì, che il testo salvato non abbia
    marcatori. Per le fermate quell'idea non vale più (§ 3.1).
  - Un marcatore non è mai stato testo per l'utente: nella bolla non si vede.
  - Su una risposta riuscita «Copia» non li dà, quindi oggi le due risposte si copiano in modo diverso.
  - La correzione costa una riga: `AriaChips.withoutMarkers(message.text)` in `onCopy`, nell'azione TalkBack «Copia» (che passa
    dalla stessa `onCopy`), in `SelectTextSheet` (il testo mostrato e «Copia tutto») e, se si vuole, in `PlainText.reading`
    per il `[[` tagliato.
  - Su una riuscita non cambia niente, come già per il file.
  - **Prova:** una fermata con `[[apri:Meteo]]`; «Copia», «Copia tutto» e il nodo del foglio senza `[[apri`; il codice in linea
    `x[[1]]` intero.
- **Sicurezza:** alta. Ho seguito il codice; non l'ho provato.

### 2. L'anteprima della pressione lunga si ricalcola a ogni pezzo di testo mentre Aria scrive — **da correggere**

- **Dove:** `F/ChatMessages.kt:327`, `val preview = remember(text) { liftPreview(text) }`, ora fuori da `if (withMenu)`.
  `liftPreview` calcola subito:
  - `AriaMarkdown.shown` fino a 600 caratteri (`F/AnswerActions.kt:406`);
  - `AriaPlainText.of(text)` oltre i 600 (`:413`), cioè `withoutMarkers`, due passate di `MarkdownCode`, `MathText.rewrite` e un
    `FluidMarkdownParser.plainText` del testo intero.
- **Scenario:** prima l'anteprima si calcolava solo a risposta finita. Ora, per una risposta lunga che arriva, a ogni pezzo
  che cambia `text` (decine al secondo) si rifà l'analisi del Markdown di tutto il testo, sul thread principale. È in più
  rispetto a quella della bolla.
  - Il risultato non serve a niente: i due menu esistono solo con `settled`.
  - L'effetto è un lavoro doppio sul percorso più caldo della chat, proprio quando scorre il testo. Un crash no.
- **Correzione:** `val preview = if (settled) remember(text) { liftPreview(text) } else null`, oppure il calcolo dentro la
  lambda.
- **Sicurezza:** alta sul meccanismo; media su quanto si nota, che dipende dal telefono.

### 3. L'azione TalkBack «Rigenera» / «Riprova» con l'ancora nuova non ha una prova che apra il menu — **da correggere** (solo una prova)

- **Dove:**
  - `F/ChatMessages.kt:363–369` (`openRegenerate`) e `:401`, `:453–455` (`RegenerateTalkBackAnchor`, alta 0);
  - le prove: `talkBackRetryAndDoubleTap` guarda solo le etichette, `oneAnchorOnTheBubble` solo l'altezza dell'ancora, e
    `UiCorrectionsTest:138` solo i tasti della riga.
- **Il rischio:** il giro ha cambiato l'ancora di un percorso che andava (prima era la bolla). Ora il menu si apre da un nodo
  alto zero, e nessuna prova esegue l'azione per vedere «Di nuovo», «Più breve» o «Chiedi a…». Non è provato neanche il ramo
  nuovo «Riprova con un servizio solo = riprova subito».
- **Un caso che non torna:** su una fallita **senza testo** `liftPreview` dà null (`:404`). Il menu di «Riprova» (con più
  servizi) solleva allora l'ancora stessa, alta zero, senza anteprima. Non so come la disegna l'engine: forse una card
  vuota. Va guardato nel collaudo con TalkBack, oppure si passa un'anteprima con la frase dell'errore.
- **Prova da aggiungere:** `performSemanticsAction(CustomActions › REGENERATE_LABEL)` su una riuscita → «Più breve» esiste;
  su una fermata con un servizio solo → `submitted` cresce, senza menu.
- **Sicurezza:** alta che la prova manca; bassa su un difetto vero.

### 4. Un elenco seguito da una riga non rientrata: `MarkdownCode` e l'engine dividono i blocchi in modo diverso — **nota**

- **Dove:** `C/chat/MarkdownCode.kt:157–158` (una riga qualunque dopo una voce d'elenco continua il blocco) contro `MDP:224–230`.
  Nell'engine una riga non rientrata dopo una voce chiude l'elenco e diventa un paragrafo nuovo.
- **Scenario:** `- Premi il tasto ` in alto\nPoi scrivi `x = a[[0]]`` (senza una riga vuota in mezzo).
  - L'engine vede lo spezzone `x = a[[0]]`.
  - `MarkdownCode` accoppia l'apice della voce con quello di «Poi scrivi», e `x = a[[0]]` resta testo. `repair` toglie `[[0]]`:
    è proprio il caso del rilievo 1, dentro un elenco.
  - Al contrario: «Testo `a» seguito da «2. b` c». Per l'engine un numero diverso da 1 non interrompe un paragrafo
    (`MDP:173`); per `MarkdownCode` sì (`ListLine`).
- **Correzione possibile:** in `blockEnds`, una riga non rientrata che non è una voce, dopo una voce d'elenco, chiude il
  blocco. Una voce numerata diversa da 1 non chiude un paragrafo. Si aggiungono i due testi a `codeMatchesTheEngineParser`.
- **Sicurezza:** alta sul meccanismo, letto sui due codici. Il caso è raro: servono un apice isolato e una riga attaccata
  all'elenco.

### 5. Con il WORD JOINER la descrizione di TalkBack sostituisce anche i testi delle card dentro la bolla — **nota**

- **Dove:** `F/ChatMessages.kt:374–381`.
  - `contentDescription` contiene il testo, la riga dell'esito e la riga del cambio.
  - Il nodo della bolla unisce i figli (`combinedClickable`, o `mergeDescendants` a `:360`).
  - TalkBack legge `contentDescription` al posto dei testi uniti.
- **Scenario:** una risposta con `` `np.array([[1, 2]])` `` e, sotto, una card della memoria o una ricevuta di uno strumento,
  con un testo senza un nodo cliccabile suo. Con TalkBack la bolla dice il testo della risposta, ma non più il testo della
  card, che prima diceva. Succede solo quando c'è il WORD JOINER.
- **Correzione possibile:** mettere la descrizione sul solo nodo del testo, quando lo permette `FluidAssistantBubble`,
  oppure aggiungere alla descrizione i testi delle card. Va guardato nel collaudo con TalkBack, insieme a N-D.
- **Sicurezza:** media. Dipende da come l'engine unisce i nodi delle card: non l'ho seguito fino in fondo.

### 6. `withoutMarkers`: due casi limite — **nota**

- **Dove:** `C/chat/AriaChips.kt:54–64`.
- **a) Fermata dentro uno spezzone aperto dopo un `]]`.** Il testo grezzo «Ecco `np.array([[1, 2]])» è fermato prima
  dell'apice di chiusura.
  - Lo spezzone aperto è testo per `MarkdownCode`, quindi la regex toglie `[[1, 2]]` come se fosse un marcatore.
  - Nel file e nella copia semplice resta «Ecco `np.array()».
  - La regola dell'apice aperto sulla stessa riga c'è solo per il `[[` tagliato in coda, non per i marcatori interi.
- **b) Una riuscita con un `[[` vero nel testo normale negli ultimi 80 caratteri e senza `]]`** (per esempio «In Lua una
  stringa lunga si apre con [[»):
  - il file e la copia semplice ora la tagliano lì;
  - prima del giro restava intera.
- Tutti e due sono rari.
- **Sicurezza:** alta sul meccanismo.

### 7. Il canale delle condivisioni può aprire il selettore più tardi — **nota**

- **Dove:** `F/ChatViewModel.kt:1299–1300` e `:1329`. Il canale serve una sola pagina e aspetta finché arriva.
- **Scenario:** il file è pronto mentre la pagina della chat **non è composta** e la chat non è stata «nascosta»
  (`onChatHidden` annulla il lavoro solo fuori dalla rotazione). Il selettore si apre quando la pagina torna, anche molto
  dopo.
  - Prima il file andava perso; ora arriva in ritardo.
  - Se nel frattempo la regola dell'ora ha tolto il file, `runCatching` nasconde l'errore e non si apre niente.
- Non so se nell'app c'è una navigazione che toglie la pagina senza `onChatHidden`. Se c'è, conviene scartare una richiesta
  più vecchia di qualche secondo.
- **Sicurezza:** bassa.

---

## Le prove

- **Il metodo del rosso è valido.** Le prove nuove usano funzioni nuove, quindi sul codice di prima non si compilano. Per
  questo il report ha rimesso **il comportamento di prima** dentro le funzioni nuove, con 20 mutazioni. Ho controllato su
  questi punti che le prove guardino proprio il comportamento corretto:
  - L1: lo scenario del rilievo 1, più il confronto con l'engine;
  - L2: il nome, l'Uri e l'oggetto;
  - L3: i marcatori;
  - L5: la chiamata a `pruneFailedAttempts` dal motore;
  - L8: l'àncora e la variante del riprovo;
  - U1: la soglia 1,021 contro circa 1,04;
  - U5: il canale;
  - U6: il motore finto che dice sempre «sto parlando»;
  - U7: lo scorrimento al 200 %.

  Va bene anche che le prove di sola copertura siano dichiarate verdi anche sul codice di prima.
- **U2 non ha una prova rossa**, come dichiarato: il modificatore è una difesa senza difetto riprodotto. Lo accetto,
  col collaudo A1.
- **Comportamenti nuovi senza prova:**
  - l'azione TalkBack «Rigenera / Riprova» dall'ancora nuova (rilievo 3);
  - `liftPreview` non calcolata durante la scrittura (rilievo 2, se si corregge);
  - `attachmentName` nel caricamento di `ChatViewModel` (`:1725`): è una difesa doppia, perché il file la applica comunque;
  - il paracadute che riparte col cambio di `speaking` (in `stalledVoiceGivesUp` riparte, ma la prova non distingue quale
    dei due segnali lo fa ripartire);
  - `keepDayLimits` quando `groupsJson` non si legge (cade su `GroupsJson()` e lo riscrive vuoto più il limite). Sulle righe
    vere non succede, perché `decodeGroups` legge le due forme.

## I due punti aperti del report

- **«Copia» su una risposta fermata:** **va corretto**, insieme al foglio «Seleziona testo». Il perché è nel rilievo nuovo 1.
- **Il gonfiore del 2% di un'ancora:** **sì, conviene chiedere all'engine**, senza bloccare l'unione.
  - Ci sono già l'attesa di 80 ms (`FluidContextRowHighlightDelayMillis`) e il ritaglio delle righe di lista, ma solo per
    `listRow`, che è interno.
  - Su una bolla di 2.000 px il 2% vuol dire circa 20 px in più per lato all'inizio di ogni scorrimento fatto col dito sul
    testo.
  - Chiederei un parametro pubblico di `fluidContextMenuAnchor`: «attesa prima del bagliore e del gonfiore», oppure «niente
    gonfiore, solo il sollevamento».
  - Si scrive ora come richiesta P-xx, a bassa priorità. Se nel collaudo A1 lo scorrimento sulla risposta si vede saltare, la
    priorità sale.
  - In PampAI non vedo un ripiego pulito: togliere l'ancora toglierebbe il sollevamento della pressione lunga.
