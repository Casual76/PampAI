# Brief · F12.pampai.6b1 — La pagina, la risposta e l'aptica

- **Pacchetto:** 1 di 3 della `.6b` («La chat rifatta»), dopo la `.6a` e prima di `.6b2` (le azioni), `.6b3` (la domanda
  e lo scorrimento) e `.6c` (il campo). Il perimetro è il § 3 di `esplorazione/03-piano-chat-moderna.md` (versione finale);
  le decisioni di Alessio in `esplorazione/decisioni-chat-9-12.md` **vincolano** (qui conta soprattutto **DC-1**).
- **Ramo / worktree:** `f12/6b1-pagina-risposta-aptica`. Il worktree lo crea l'orchestratore (sulla VM Cloud, come la
  `.6a`: `/home/builder/worktrees/pampai-f12-6b1`).
- **Base:** `main` **dopo l'adozione della R36** (`engine/` a `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981`). L'hash di `main`
  lo scrive qui l'orchestratore quando crea il worktree: `main @ ________`. Se la R36 non è ancora su `main`, la `.6b1` non
  parte (l'adozione è promessa all'engine prima della `.6b`). Tutte le API dell'engine citate qui sono state controllate
  sulla R36 (worktree dell'engine `t3-8663befb`, `skill/fluid-engine/references/`).
- **Room:** **invariato a v14**. Nessuna migrazione, `7.json..14.json` intatti. Una sola chiave nuova nel DataStore
  `pampai` (§ 7.4), fuori da Room.
- **Vincoli immutabili:**
  - NON modificare `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, `STATO.md`, gli schemi Room.
  - NON leggere, stampare né loggare `local.properties` o segreti. Niente chiavi vere: le prove usano il servizio finto.
  - NON aggiungere permessi in `AndroidManifest.xml` (l'aptica dell'engine non chiede `VIBRATE` a PampAI: c'è già nel
    manifest unito di `engine-ui`; controllalo nel manifest risultante e scrivilo nel report).
  - Ogni nuovo metodo `@Test` ha il nome **sotto i 50 caratteri**.
  - Gradle solo da `gradle-slots` (`gradle_prepare`), `--max-workers=2`, `--rerun` sui test.
  - `AskInput(strictToolExecution = true)` resta in ogni domanda: il riprovo da solo del § 6.3 passa dalla stessa strada di
    «Riprova» e lo riprova.
  - **PampAI è l'app, Aria è il chatbot** nei testi (regola di `brief-comune.md`).
- **Regole dell'engine** (`skill/fluid-engine/references/regole.md`): angoli `ContinuousCornerShape` (mai
  `RoundedCornerShape`); colori da `MaterialTheme.colorScheme` / `FluidTone`; tipografia da `MaterialTheme.typography`;
  movimento solo da `FluidMotion`, «Riduci movimento» rispettato; **al più una Perla animata per pagina** e mai nel campo
  (`moduli/ai-ui-perla.md:15–26`); il vetro va sul contenitore e nel contenuto solo con un canvas registrato a parte
  (`regole.md:172–191`); **una vibrazione per momento** (`regole.md:633–664`: i tick continui hanno il loro cancello a 40
  ms, esiti e allerte non si scartano mai); il codice dentro `engine/` non si tocca.

## Le richieste all'engine e i ripieghi (la `.6b1` non aspetta nessuno)

Il gruppo 1 (`esplorazione/richieste-gruppo-1.md`) parte insieme a questo brief. Per la `.6b1` conta così:

| Pezzo della `.6b1` | Richiesta | Se arriva prima della fine | Ripiego che PampAI usa intanto |
|---|---|---|---|
| la domanda nella forma `22/22/22/6` sul vetro | **P-63** (allargata: forma e vetro) | `FluidUserBubble(shape = …, glass = true)` | `AriaUserBubble` in PampAI (§ 2.1), da togliere all'arrivo di P-63 |
| nessun link attivo nelle risposte di «Dalle app» (promessa 6) | **P-43** (allargata: i link spenti) | `FluidAssistantBubble` coi link spenti | la risposta in testo semplice con `FluidRevealingText` (§ 8) |
| la chat dentro `FluidScreen` col seguito di oggi | **P-45** (le sue prove dentro `FluidScreen`) | — | `FluidFollowBottom` di oggi con `listState = scroll.list` (§ 1.5) e una prova di PampAI |
| `[[` nel codice | **P-60** | — | niente in `.6b1`: si nasconde solo il `[[` rimasto aperto in coda mentre il testo arriva (§ 3.2); il difetto del codice si chiude in `.6b2` |
| il limite del giorno distinto da quello breve | P-62 (gruppo 3, facoltativa) | — | la classificazione la fa PampAI dal 429 (§ 6.1) |
| il tick per carattere legato a quello che si vede | nessuna | — | il ritmo si stima coi numeri di `FluidTextArrival` (§ 7.2) |

Se una richiesta arriva **durante** la `.6b1`, la si adotta solo con una R nuova adottata da `main` (PA-01); altrimenti il
ripiego resta e lo toglie la sottofase che la usa (`.6b2` per P-43 e P-60, `.6b3` per P-45 e P-63).

---

## 0. Cosa vede Alessio alla fine

La chat ha la barra di vetro come le altre pagine (menu a sinistra, nuova chat a destra, il titolo piccolo, «Temporanea»
quando lo è); la sua domanda sta in un fumetto di vetro col beccuccio; la risposta arriva morbida, carattere per carattere,
mentre sotto il dito sente un tick leggero per ogni carattere (al più 12 al secondo); finita la risposta sente un colpo
diverso, e un altro ancora se c'è un problema. Sopra la risposta, mentre lavora, la Perla e la frase di cosa sta facendo
(con l'icona dell'app che usa); a risposta finita «Ci ho lavorato 8 s», che si apre sui passi. Il chip del modello dice
«Qwen 3.8 27B», non `groq / qwen/qwen3.8-27b`. Quando un servizio gratuito è al limite lo legge a parole: «Groq è al limite
per un minuto: riprovo fra 40 s · Annulla», oppure «Hai finito le domande gratuite di oggi con Groq» con **Usa Gemini** e
**Apri le chiavi**. Le chat dei file e di testo di «Dalle app» hanno le stesse bolle e lo stesso testo che arriva.

---

## 1. La pagina: `ChatRoute` su `FluidScreen(toolbar = { })`

Oggi la chat è una `LazyColumn` sua con `ChatTopBar` sopra (`F/chat/ChatRoute.kt:321–405`, `F/chat/ChatTopBar.kt`). Passa a
`FluidScreen` della R36 (`api/schermata.md:173`), come fa la scena dell'assistente della galleria
(`sample/…/dynamic/ComposerScenes.kt:242–303`). È il difetto G1 del collaudo della `.6a`
(`revisioni/F6a-qa3-tabs9-visivo.md`: «menu e "+" piatti, mentre "Dalle app" ha i pulsanti rotondi di vetro»).

### 1.1 La struttura

```kotlin
CompositionLocalProvider(LocalFluidCanvasBackdrop provides backdrops.canvas) {   // il fondale con l'aurora (§ 1.3)
  FluidScreen(
    title = state.conversation?.title.orEmpty(),
    listState = scroll.list,                       // la lista di FluidChatScroll, non una nuova
    horizontalPadding = 16.dp, itemSpacing = 20.dp,
    extraBottomPadding = composerHeightDp,          // § 1.4
    toolbar = { … },                                // § 1.2
    overlay = { _ -> /* il Composer di oggi, fino alla .6c (§ 1.4) */ },
    modifier = Modifier.drawWithContent { if (scroll.positioned) drawContent() },   // § 1.5
  ) {
    // gli item di oggi (ChatRoute.kt:334–388): banner remoto, saluto, messaggi, risposta viva, coda
  }
}
```

- **Il titolo non è grande**: `title(FluidToolbarTitleMode.Inline, …)`. Con `Inline` `FluidScreen` **non mette** l'item del
  titolo grande nella lista (`FluidScreen.kt:1835`, solo con `Large`): gli indici della lista restano quelli della chat. Con
  il titolo vuoto (chat nuova) `FluidToolbarTitleMode.None`.
- **La riga dei controlli toccata riporta in cima** (comportamento di serie di `FluidScreen`): va bene, ma il seguito deve
  staccarsi (`scroll.follow = false`) e la lista non deve tornare giù da sola. Una prova (§ 9.1).
- `ChatListPadding`, `headerHeight`, `barIntensity`, `ChatBarRamp` e `smoothStep` (`ChatRoute.kt:210–256, 452–543`)
  spariscono: il posto in alto e il vetro della barra li fa `FluidScreen` (il bordo dello scorrimento).
- `fluidReadingWidth()` sulla lista si toglie: la colonna la tiene `FluidScreen` (`contentMaxWidth`, 760 dp). Il composer
  nell'overlay la tiene ancora (`ChatRoute.kt:415`).

### 1.2 La barra dichiarata

```kotlin
toolbar = {
  button("menu", FluidIcons.Menu, "Conversazioni", onClick = onOpenMenu, placement = FluidToolbarPlacement.Navigation)
  title(if (title.isBlank()) FluidToolbarTitleMode.None else FluidToolbarTitleMode.Inline,
        subtitle = if (state.temporary) "Temporanea" else null)
  if (state.temporary) button("temporanea", FluidIcons.VisibilityOff, "Chat temporanea, non resta", onClick = spiegaTemporanea)
  if (!state.isNew) button("nuova", FluidIcons.Edit, "Nuova conversazione", onClick = viewModel::newConversation)
}
```

- Le etichette **«Conversazioni»** e **«Nuova conversazione»** restano quelle di oggi (`ChatTopBar.kt:102, 123`): TalkBack
  e le prove le trovano uguali.
- L'icona della nuova chat diventa la matita (`FluidIcons.Edit`, come la scena dell'engine): il «+» resta solo quello degli
  allegati nel campo, due «+» sulla stessa pagina confondono.
- **La chat temporanea** (C3): il sottotitolo «Temporanea» e l'occhio sbarrato; il tocco sull'occhio mostra una notifica
  della pagina (`LocalFluidNotificationHostState`, come `ChatRoute.kt:135–141`): «Questa chat non resta: sparisce quando ne
  apri un'altra». `TemporaryBadge` (`ChatTopBar.kt:135–158`) si toglie.
- **`ChatTopBar.kt` si cancella**, e con lui le due chiamate in `ChatScreenshots.kt:154, 204` (Roborazzi, fuori dal giro
  normale): si rifanno su `FluidScreen`.

### 1.3 Il fondale, l'aurora e i vetri

- **Il fondale resta di PampAI**: `backdrops.canvas` col fondo, `chatWash()` e l'aurora (`ChatRoute.kt:305–315`). Lo si
  passa a `FluidScreen` con `LocalFluidCanvasBackdrop provides backdrops.canvas` (`GlassMaterial.kt:468`): quando c'è un
  canvas ereditato la schermata **non dipinge il suo e non si rende opaca**, e la barra rifrange la pila canvas + corpo
  (`FluidScreen.kt:1404–1427`). Niente `ambient` su questa `FluidScreen`.
- **`backdrops.body` non serve più**: il corpo lo registra `FluidScreen`. `ChatBackdrops` (`F/chat/ChatBackdrops.kt`) resta
  col solo `canvas` (o si semplifica: scelta tua, scritta nel report).
- **La radice** (`F/PampaiRoot.kt:157–168, 293–314`): con la chat su `FluidScreen` la home **si registra** nel
  `LocalFluidChromeController`, quindi `chrome.activeBackdrop` è quello della chat. Le tre garanzie di oggi restano e si
  provano:
  1. il cassetto rifrange la pagina della chat, **mai sé stesso** (oggi `backdrop = chatBackdrops.chrome`, `:296`);
  2. un menu aperto sopra il cassetto rifrange il cassetto (`drawerBackdrop`, `:293`);
  3. modali e notifiche sopra la chat rifrangono la chat (`rootBackdrop`, `:168, 313–314`).
  `AriaDrawerTabletTest` (ordine alla radice, apertura, chiusura) resta verde.
- **Qualità del vetro**: la dà `FluidScreen` (`LocalFluidGlassQuality`, la connessione sullo scorrimento). Togli quella di
  PampAI (`ChatRoute.kt:234–236, 296`) solo se `FluidScreen` la copre anche per l'overlay; se no tienila sul composer.

### 1.4 Il composer, fino alla `.6c`

Il campo nuovo (`fluidAssistantField` in `search`) è della `.6c`. Qui il `Composer` di oggi (`ChatRoute.kt:407–435`) va
nello slot `overlay` della schermata, ancorato in basso come oggi (`navigationBarsPadding`, `imePadding`, la misura con
`onSizeChanged`).

- **Il fondo della lista** = l'altezza misurata del composer (`extraBottomPadding`) + la tastiera. `FluidScreen` mette già
  barra di sistema e 28 dp (`FluidScreen.kt:874`, `bottomContentPadding`); **non** mette la tastiera. La tastiera si
  gestisce **senza ricomporre la schermata a ogni fotogramma** dell'animazione dell'IME (oggi `ChatListPadding` legge gli
  inset in misura apposta: `ChatRoute.kt:455–466`). Strada consigliata: `extraBottomPadding` = altezza del composer
  (cambia solo per riga, pillola, allegato) e la tastiera con `Modifier.imePadding()` sul `modifier` della schermata.
  Se scegli un'altra strada, scrivila nel report con la misura delle ricomposizioni.
- Il composer rifrange il fondale che `overlay` riceve (canvas + corpo), non `backdrops.chrome`.
- `resampleIntervalMillis` con l'aurora resta come oggi (`ChatRoute.kt:403, 433`).

### 1.5 Il fondo e il primo fotogramma

- `rememberFluidChatScrollKeys` + `rememberFluidChatScroll` + `FluidFollowBottom(scroll)` restano come oggi
  (`ChatRoute.kt:167–171`), con `listState = scroll.list` passato a `FluidScreen`. La regola del fondo misura il padding
  in fondo della lista (`FluidFollowBottom.kt:247–252`, `distanceToEnd`): con `FluidScreen` è `bottomContentPadding`.
  **Nessuno l'ha ancora provato dentro `FluidScreen`** (la scena dell'engine non usa `FluidFollowBottom`): è il motivo
  delle prove del § 9.1 e della richiesta di prova in P-45.
- **La lista non si disegna finché non è in fondo** (`ChatRoute.kt:319–320, 329`): il `drawWithContent` va sul `modifier`
  di `FluidScreen`. La barra la disegna l'host (`FluidNavHost`) e il fondale sta fuori, quindi in quei uno o due
  fotogrammi si vede il fondale con la barra: va bene. Se invece si vede la cima della conversazione, scrivilo nel report
  come richiesta all'engine (un `positioned` nella schermata) e tieni il gesto di oggi.
- `scroll.revealLatest()` all'invio, a «Rigenera», ai suggerimenti resta dov'è oggi (`ChatRoute.kt:192–193, 265, 345`).

---

## 2. Le bolle sul vetro nuovo

### 2.1 La domanda: il fumetto `22/22/22/6` (ripiego di P-63)

`FluidUserBubble` della R36 disegna un fondo `primaryContainer` con 18 dp uguali (`FluidChatBubbles.kt:120–171`;
`glass` vale solo con `style = Card`). Il fumetto `22/22/22/6` sul vetro nuovo l'engine lo sa rendere a ogni altezza
(`FluidGlassModel.kt:172–178`, `GlassFieldPlan.kt:248`), ma la bolla non lo usa: è P-63.

Fino a P-63, **`F/chat/AriaUserBubble.kt`** (nuovo), con in testa il commento `// Ripiego P-63: si toglie quando
FluidUserBubble ha forma e vetro`:

- **lo stesso contratto** di `FluidUserBubble`: parametri `text`, `actions` (le stesse voci del menu di pressione lunga e di
  TalkBack), `extraAccessibilityActions`, `leading`, `attachments`, `below`, larghezza al più l'86% della riga, padding
  16/12 dp, testo `bodyLarge` in `onPrimaryContainer`;
- **la forma**: `ContinuousCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 22.dp)` (il
  beccuccio dal lato di chi parla; `start/end` lo specchiano da soli in RTL);
- **il vetro**: `Modifier.glassSurface(state = LocalFluidCanvasBackdrop.current, shape = …, role = GlassRole.Content,
  tint = …)` con la tinta che dà al vetro il colore `primaryContainer` (regola «una tinta a cui l'app ha dato un colore
  resta dipinta», `regole.md:1047`). **Mai** il corpo della lista come sorgente (si campionerebbe da sola). Senza canvas o
  sotto API 31: il fondo opaco `primaryContainer` con la stessa forma;
- `FluidQueuedBubble` (in coda) e la domanda dentro `FluidLiveBubble` (chat nuova) restano dell'engine: il cambio di
  forma fra la bolla viva e quella salvata si vede per un fotogramma. Scrivilo nel report; lo chiude P-63.

### 2.2 La matita attaccata (G2)

La matita «Modifica» fuori a sinistra (`ChatMessages.kt:129`) sembra «un'icona orfana» (G2). Va **sotto la bolla, a destra,
accanto alle frecce delle versioni**, nello slot `below` (`ChatMessages.kt:156`): `FluidSmallAction(FluidIcons.Edit,
"Modifica e rinvia", onEdit)`, solo sull'ultima domanda come oggi. «Modifica e rinvia» resta anche nel menu di pressione
lunga.

### 2.3 La risposta

Resta `FluidAssistantBubble` senza card (`ChatMessages.kt:254–292`). Nessun segno «Aria» su ogni risposta (G3 è una nota):
come nelle app di oggi, il segno di chi parla è la Perla mentre lavora e «Ci ho lavorato …» dopo (§ 4). Il contrasto delle
icone sotto la risposta (G4) è della `.6b2`.

---

## 3. Il testo che arriva (C1)

### 3.1 L'arrivo

- **Un arrivo solo per la chat**, in `F/chat/AriaMarkdown.kt` (nuovo):
  `val AriaArrival = FluidTextArrival.Streaming.copy(lagMillis = 300, exit = FluidTextExit.Cut)`
  (`FluidTextReveal.kt:144–163`; di serie `lagMillis` è 16 ms, `FluidTextMotion.kt:42`). Il ritardo lascia al Markdown il
  tempo di sapere che blocco è (un elenco nasce elenco); il taglio netto fa sì che una risposta rigenerata **sostituisca**
  la vecchia invece di sfumarla (la versione nuova ha un altro `contentKey`, `ChatMessages.kt:260`).
- `FluidAssistantBubble(arrival = AriaArrival)` e `FluidLiveBubble(arrival = AriaArrival)` (`ChatMessages.kt:254, 380`).
- L'engine sparge un pezzo arrivato su al più 200 ms (`maxSpreadMillis`, `FluidTextMotion.kt:34`): il testo mostrato non
  resta mai più di mezzo secondo indietro. Si prova (§ 9.2) e si misura sul Tab S9 (§ 10).
- «Riduci movimento»: il testo compare intero (lo fa l'engine), `streaming` e `animateSize` restano spenti come oggi
  (`ChatMessages.kt:257, 289`).

### 3.2 Nessun `[[` a metà

Mentre il testo arriva, il modello può aver scritto `[[segue:Fai` senza ancora `]]`: `hideChipMarkers` toglie solo i
marcatori chiusi (`FluidMarkdownParser.kt:617`). In `responseText` (`F/chat/AnswerBody.kt:38–47`), **solo per
`AssistantState.Answering`**: se negli ultimi 80 caratteri c'è un `[[` senza `]]` dopo, il testo mostrato si ferma prima di
lui. Il testo salvato non cambia. Un `[[` dentro un blocco di codice aperto sparisce per qualche centinaio di millisecondi
e torna appena arriva `]]`: va bene. Il difetto vero del codice (`np.array([[1, 2]])` che diventa `np.array()` nel testo
salvato) è P-60, in `.6b2`.

### 3.3 I due posti del Markdown (decisione)

Il Markdown di Aria si disegna in due posti: la bolla dell'engine (chat e, dal § 8, nient'altro) e `ResponseBody`
(`F/chat/AnswerBody.kt:61–74`), che usa solo la card dell'overlay (`F/session/SessionCard.kt:270`).

**Decisione per la `.6b1`:** i due posti restano due fino alla `.8` (che porta l'overlay su `FluidAssistantCard` e decide
lì se passare da `FluidAssistantBubble(style = Card)`), ma **le regole stanno in un posto solo**: `AriaMarkdown.kt` tiene
`AriaArrival`, `FluidAssistantMarkdownOptions`, `MathText.rewrite` e il taglio del § 3.2, e li usano tutti e due
(`ResponseBody` passa `arrival = AriaArrival` a `FluidMarkdown`, `FluidMarkdown.kt:222–233`). Quando arriva P-42 i blocchi
disegnati dall'app entrano dallo stesso file in tutti e due i posti. Scrivi la decisione nel report.

---

## 4. Lo stato e il ragionamento (P-05)

P-05 è consegnata: `AssistantState.toAiStatusStep(language, thoughtSummary, thinkingIndex, resolveToolApp)`
(`engine-ai/…/orchestrator/AssistantStateStatusStep.kt:21–58`) dà le stesse frasi del ponte (PA-20), con l'app dello
strumento (`AiStatusToolApp`, `:9`) e `Working.toolName`.

### 4.1 Mentre lavora

`AnswerHeader` (`F/chat/AnswerHeader.kt:99–137`) nello stato `Status`:

- la **Perla piccola** di oggi (`AriaStatusMark`, `Small`, animata, `announce = false`), la sola animata della pagina
  (`AriaPearlTest` resta verde);
- accanto, **`FluidAssistantReasoning(steps, working = true, headerModifier = Modifier.semantics { liveRegion = Polite })`**
  (`api/ai-ui.md:158`) al posto del `Text` di stato (`AnswerHeader.kt:125–131`): la riga chiusa mostra il passo in corso
  con l'icona dell'app (o il glifo), e al tocco si apre la sequenza;
- **i passi** li raccoglie il `ChatViewModel` dalla domanda in corso: a ogni stato nuovo `toAiStatusStep(…)`, aggiunto alla
  lista con la regola `AiStatusStep.continues(last, next)` (`AiStatusPhrases.kt:598`), al più `AiStatusStep.MaxSteps`;
- `resolveToolApp`: dal nome dello strumento al pacchetto e al nome dell'app, dal registro degli strumenti di PampAI (lo
  stesso che dà l'app alle tracce, `PampaiToolTrace.app`). Gli strumenti di PampAI stessi (telefono, web, calcolo) non
  hanno un'app: glifo;
- **due eccezioni [O]**, perché C3 vuole i servizi detti per nome: in `WaitingRateLimit` e `SwitchingProvider` la riga
  (`line`) è la frase di PampAI («Groq è al limite: riprovo fra 40 s», «Groq era al limite: passo a Gemini»,
  `AssistantTexts.statusLine`, `AssistantTexts.kt:72–73`), con `kind` e `icon` dell'engine. Il resto è dell'engine.

### 4.2 A risposta finita

- `FluidAssistantReasoning(steps, working = false, workMillis = run.finishedAtMillis - run.startedAtMillis)`, chiuso:
  «Ci ho lavorato 8 s», che si apre sui passi. Per una risposta salvata i passi si ricostruiscono dal `Run`
  (`run.tools` → `AiStatusPhrases.tool(trace.name, hasApp, appName)` → `AiStatusStep`), così una chat riaperta ha lo
  stesso blocco.
- **Quando non c'è niente da raccontare** (un comando rapido, una risposta senza strumenti né ragionamento: oggi
  `runHasSteps` falso, `RunSteps.kt:111–112`) il posto resta vuoto come oggi.
- **`RunSteps`** (modelli, gruppi, argomenti delle chiamate) **esce dalla chat**: resta nel foglio «Dettagli» delle risposte
  fallite (`FluidFailureDetailsSheet`, `ChatRoute.kt:449`) e nella card della sessione, finché la `.7a` lo porta nella
  diagnostica (.15). Se una prova lo cerca nella chat, aggiornala e scrivilo.
- La regola dei 400 ms fra `Done` e la riga del run (`AnswerHeader.kt:74–92`) resta: il posto non si stringe per poi
  riaprirsi.

---

## 5. Il modello in parole e il consiglio

### 5.1 `FluidModelWords` nel chip e nel foglio

- Il chip del modello nel composer oggi scrive `provider / model` (`F/chat/ExactModelPicker.kt:41`): diventa
  `FluidModelWords.name(provider, model, catalogue)` (`api/ai-ui.md:557`), col catalogo da `state.catalogues[provider]`
  («Qwen 3.8 27B», «Gratuiti a rotazione»).
- Nel foglio «Scegli modello» le righe (`ExactModelPicker.kt:46, 47, 54, 89, 95`): il nome umano in grande; sotto,
  `FluidModelWords.traits(…)` e `FluidModelWords.cost(…)` a parole («vede le foto · Gratis, con un tetto al giorno»); il
  codice `provider/model` resta solo in coda alla riga piccola, per chi lo cerca. Mai un numero inventato: `cost` lo dice
  solo dai dati.
- `ItalianOnEnglishPhoneTest`: le parole di `FluidModelWords` passano `FluidAiSettingsStrings.of(FluidLanguage.Italian)`
  (PampAI è in italiano, PA-08).

### 5.2 `FluidModelTipCard`, una volta

- Quando: `FluidModelTip.shouldShow(choice, answers)` (`api/ai-ui.md:301–305`): mai scelto, non già mostrato, almeno 5
  risposte. `answers` = le risposte riuscite in Room (una lettura all'apertura della chat); `choice` = l'`AiModelStyleChoice`
  del `AiSettingsStore`.
- Dove: sotto **l'ultima** risposta finita, **mai mentre Aria scrive**, nello slot `actions` della bolla dopo le card della
  memoria; se sotto quella risposta c'è già una card «Ho ricordato…», il consiglio aspetta la risposta dopo (una card per
  risposta, l'ordine di V-15).
- Mostrato una volta: alla prima comparsa `settingsStore.setModelStyle(choice.copy(tipShown = true))`
  (`api/ai-chiavi-rete-voce.md:133`).
- «Scegli» apre `FluidAiStyleGuide(…, inSheet = true)` (`api/ai-ui.md:545`) in un foglio (`FluidGlassModalPortal`,
  `Sheet`); «Va bene» applica lo stile con la stessa strada delle impostazioni (`AssistantSettingsViewModel.applyModelStyle`,
  `F/settings/AssistantSettingsViewModel.kt:160`: sposta il corpo in una funzione comune, non copiarlo). «No, grazie» la
  toglie per sempre. `rotating = FluidModelTip.rotating(provider, chatModel)`.

---

## 6. Gli errori dei piani gratuiti, a parole (C3)

### 6.1 Una tabella sola, in `core-assistant`

Oggi le frasi sono due copie: `AssistantTexts.failure` (`F/chat/AssistantTexts.kt:23–42`) e
`AssistantNotifications.failureText` (`C/service/AssistantNotifications.kt:139–152`), diverse fra loro. Diventano **una**:
`C/chat/AriaFailures.kt` (nuovo, Kotlin puro, senza Compose).

- `AriaFailures.classify(kind, retryAfterSec, provider, httpCode, providerMessage)` → uno di:

| Caso | Come si riconosce (dal 429 o dall'errore) | Frase (esempio) | Tasti |
|---|---|---|---|
| **limite breve** | `RATE_LIMITED`, messaggio «per minute», `RPM`, `TPM`, `PerMinute`, `free-models-per-min`, o senza indizi e `retryAfterSec` ≤ 15 min | «Groq è al limite per un minuto: riprovo fra 40 s» | Annulla (§ 6.3) |
| **limite del giorno** | messaggio «per day», `RPD`, `TPD`, `PerDay`, `free-models-per-day`, `daily`, o `retryAfterSec` > 15 min | «Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 7 min.» (col tempo solo se il servizio lo dice; se no «più tardi, di solito domani») | **Usa ‹altro servizio›**, **Apri le chiavi** |
| **chiave rifiutata** | `UNAUTHORIZED` | «Groq ha rifiutato la chiave: forse è scaduta o è stata tolta.» | **Apri le chiavi** |
| **senza rete** | `NETWORK` | «Niente rete: controlla la connessione. La domanda resta qui.» | Riprova |
| gli altri `FailureKind` | come oggi | le frasi di oggi di `AssistantTexts.failure`, ripulite | come oggi |

  Il messaggio del servizio arriva da `AssistantState.Failed.error?.providerMessage` (`AiError.kt:57–84`) mentre è vivo, e
  da `Run.failure.message` (`FailureDetail`, `C/db/ConversationsRepository.kt:218`) per le risposte salvate. **Non si
  mostra mai** il testo del servizio: serve solo a scegliere la frase. Le parole chiave sono quelle che danno oggi Groq,
  Gemini (`quotaId` `…PerDay…`/`…PerMinute…`) e OpenRouter (`free-models-per-day`/`-per-min`): mettine un esempio vero per
  servizio nelle prove (inventato nella forma, senza dati veri).
- **«Usa ‹altro servizio›»** c'è solo se un altro servizio ha la chiave verificata e non ha fallito in questa domanda
  (`AssistantTexts.tried`, `:101–102`): fa `onRegenerateWith(message, provider)` (`ChatMessages.kt:186`), la strada di
  «Rigenera con…». Con «Solo modelli gratuiti» acceso il servizio proposto deve avere un modello gratuito (PA-06).
- **«Apri le chiavi»** apre `openSettingsSection("chiavi")` (`PampaiRoot.kt:387`).
- Quando P-62 porterà dall'engine il tipo del limite, la classificazione passa a lui; le frasi restano qui.

### 6.2 La riserva automatica, in una riga

C'è già (`AssistantTexts.switchLine`, `:116–120`, sotto la risposta). Resta, con la frase di `AriaFailures` per il perché.
Nessun cambio di comportamento.

### 6.3 Il riprovo da solo, per le attese brevi

L'engine aspetta da solo fino a 60 s, due volte, quando non c'è un altro servizio (`FailoverPolicy.kt:97–103`); oltre,
la domanda fallisce con `RATE_LIMITED`. PampAI aggiunge **un** riprovo:

- **quando**: limite **breve** (§ 6.1) con `retryAfterSec` ≤ **90**; la chat è aperta e in primo piano; **nessuna azione**
  nella domanda fallita (nessuna ricevuta in `Message.receipts`, nessuna traccia con `ToolOutcome` di scrittura, nessuna
  conferma chiesta); **una volta sola** per domanda;
- **come**: sotto la risposta fallita la riga «Riprovo fra 40 s» che conta all'indietro, con **Annulla**; a zero, la stessa
  strada di «Riprova» (`viewModel.regenerate(message)`, `ChatViewModel.kt:890`), quindi con `strictToolExecution` e tutto il
  resto. Annulla, una domanda nuova, l'uscita dalla chat o un altro tocco su «Riprova» fermano il conto;
- **mai** per il limite del giorno, una chiave rifiutata, senza rete, dopo un'azione, in una chat temporanea chiusa.

### 6.4 La notifica a fine risposta

`AssistantNotifications.showResult` (`:85–99`) usa `AriaFailures` (stessa frase della chat). `ExecutionResult`
(`C/runtime/AssistantEngine.kt:129`) porta anche `provider`, `retryAfterSec` e il caso di `classify` (mai il messaggio del
servizio). Il titolo resta «Aria ha risposto» / «Aria si è fermata».

---

## 7. L'aptica della risposta (C10, DC-1)

### 7.1 I momenti

| Momento | Effetto (`FluidHapticEvent`, `engine-ui/…/haptics/FluidHaptics.kt:20–60`) | Chi lo decide |
|---|---|---|
| un carattere che arriva | `FrequentTick`, al più **uno ogni 80 ms** (12 al secondo) | PampAI (§ 7.2) |
| la risposta è finita | `ReplyReady` | `FluidAssistantHapticTracker` |
| un problema (errore, risposta fermata dal servizio) | `Error` | il tracker |
| in attesa per un limite del servizio | `WaitTick`, uno al secondo | il tracker per `WaitingRateLimit`; PampAI per il conto del § 6.3 |
| la riserva automatica ha cambiato servizio | `ProviderSwitched` | il tracker |
| Stop | `Stop` | il tracker (`Cancelled`) |
| un'azione confermata / rifiutata nel foglio della conferma | `ActionConfirmed` / `Reject` | PampAI, in `onConfirm` (come l'overlay dell'engine, `FluidAssistantOverlay.kt:376`) |
| il microfono si apre e si chiude | `ListenStart`, `ListenEnd` | il tracker |
| la domanda parte | `Confirm` | **`.6c`** (il campo) |

- **`FluidAssistantHapticTracker`** (`engine-ai-ui/…/aiui/overlay/FluidAssistantHaptics.kt:19–62`, pubblico): la
  macchina a stati dell'engine che dice «una volta sola» per ascolto, risposta pronta e secondi d'attesa. La chat la usa
  com'è, a ogni stato nuovo di `state.live`.
- Gli eventi passano da `rememberFluidHaptics()` (l'aptica del tema, con l'interruttore dell'app di `EngineSettings`).

### 7.2 Il tick per carattere

`F/chat/ReplyTicker.kt` (nuovo, **puro**, con un orologio iniettato):

- conta i **caratteri visibili nuovi** di ogni pezzo di `Answering.partial` (code point che non sono spazi; gli accenti interi
  contano uno);
- ogni carattere è un tick «dovuto» dopo `lagMillis` (300, come `AriaArrival`), spalmato su al più 200 ms come fa l'engine
  col testo (`maxSpreadMillis`): così i tick seguono quello che si vede, non quello che è arrivato;
- ne suona **al più uno ogni 80 ms**; i dovuti in più **si perdono** (non si accumulano): finito di arrivare il testo, i
  tick si fermano entro mezzo secondo;
- nessun ciclo di fotogrammi: una coroutine che si sveglia solo quando c'è un tick dovuto, ferma a riposo.

Lo monta `F/chat/ReplyHaptics.kt` (nuovo), un effetto accanto alla lista in `ChatRoute`.

### 7.3 I cancelli

- **Il tick per carattere** suona solo se: l'interruttore «Vibrazione mentre scrive» è acceso (§ 7.4); la chat è almeno
  `RESUMED`; lo schermo è acceso (`PowerManager.isInteractive`, letto al tick); Aria **non** sta leggendo ad alta voce
  (`viewModel.speaking`); **«Riduci movimento» spento** (con il movimento ridotto il testo compare intero, e un tick per
  carattere non ha più un carattere da seguire: restano gli altri momenti).
- **Gli altri momenti** suonano solo con la chat in primo piano (fuori, c'è la notifica del § 6.4).
- **Risparmio energetico**: `FrequentTick` e `WaitTick` sono continui, e l'engine li tace da solo
  (`AndroidFluidHaptics.kt:147–158`). PampAI non lo ricontrolla.
- **L'aptica di sistema spenta**: la decide Android. L'engine usa gli attributi del tocco e **di proposito non legge**
  `HAPTIC_FEEDBACK_ENABLED` (`AndroidFluidHaptics.kt:142–146`: su One UI resta a zero mentre il telefono vibra). Non si
  prova in Robolectric: si guarda sul Tab S9 (§ 10).
- **Il cancello dei 40 ms** dell'engine per i tick continui (`CONTINUOUS_MIN_GAP_MILLIS`) è più largo del nostro: il
  tetto degli 80 ms è di PampAI.

### 7.4 L'interruttore «Vibrazione mentre scrive»

- `PampaiSettings.typingHaptics: Boolean = true` e la chiave `typing_haptics` nel DataStore `pampai`
  (`C/settings/PampaiSettingsStore.kt:64–71, 145–158`, sul modello di `failoverEnabled`), `setTypingHaptics(enabled)`.
- Una riga in Impostazioni, nella sezione dell'assistente (`F/settings/AssistantSettingsItems.kt`), accanto alle altre
  dell'esperienza della chat: «Vibrazione mentre scrive · un tocco leggero mentre arriva la risposta». La `.9` la rimette
  nella pagina nuova; la `.20b` la fa cambiare dalla chat.

---

## 8. La chat dei file e di testo di «Dalle app», allineata

`AssistFileChatRoute` (`F/assist/AssistFileChatRoute.kt`) è già una `FluidScreen` (`:128–187`), coi turni in card di vetro
(`:297–310, 346–367`). Si allinea alla chat **per quello che è della `.6b1`** (il campo resta il suo fino alla `.6c`):

- **la domanda** di ogni turno: la stessa bolla della chat (`AriaUserBubble`, poi `FluidUserBubble` con P-63), con sopra,
  piccolo, il segno di oggi «Da ‹app›» / «In PampAI» (`FluidStatusBadge`, `:352–355`); un turno importato senza domanda
  resta senza bolla (`:360–363`);
- **la risposta**: testo a tutta larghezza senza card, come la risposta della chat, ma **in testo semplice**:
  `FluidRevealingText(AnnotatedString(answer), style = bodyLarge, arrival = AriaArrival)` (`api/contenuto.md:515`).
  **Non** `FluidAssistantBubble`: il suo Markdown apre i link col gestore di sistema (`FluidMarkdown.kt:214`) e trasforma
  in link anche gli indirizzi nudi (`FluidMarkdownParser.kt:422–426`), e qui vale la promessa 6 (testo semplice, niente
  link attivi: `AssistFileChatRoute.kt:98`). Con P-43 (i link spenti) si passa alla bolla col Markdown, in `.6b2`;
- **il testo che arriva**: `state.streaming` (`:301–310`) con lo stesso `FluidRevealingText` e `AriaArrival`, al posto
  della card «In PampAI»;
- **lo stato**: «Aria sta rispondendo…» (`:151–158`) diventa `FluidAssistantStatusRow(step)` (`api/ai-ui.md:151`), col
  passo fatto dalla frase fissa dell'engine: `AiStatusPhrases.tool(AiStatusPhrases.StepWrite, "it")` →
  `AiStatusStep(kind, line, icon = icon)` (`AiStatusPhrases.kt:55, 557, 576`; `StepQueued` quando è in coda); il testo
  «In coda…» e il suo tag `assist-chat-queued` restano;
- **gli esiti** non riusciti (`fileChatOutcomeLabel`, `:370–381`) restano, sotto la risposta, in rosso;
- **il fondale** (G7: «i fondi delle due pagine sono diversi»): lo stesso della chat (fondo + `chatWash()`, senza aurora)
  passato con `LocalFluidCanvasBackdrop`, al posto di `FluidAmbient(tone = Primary)` (`:139`);
- **niente aptica per carattere** qui (non è la chat di Aria in primo piano: è una chat nata in un'altra app); `ReplyReady`
  ed `Error` sì, alla fine della domanda;
- **tutti i tag** (`:385–395`, `assist-chat-turn-<seq>`) e le etichette restano: `AssistFileChatUiTest`,
  `AssistTextChatUiTest`, `AssistImportUiTest`, `AssistMailUiTest` verdi senza cambiarne le asserzioni (se una cambia per
  forza, dillo e motivalo).

---

## 9. Le prove (Robolectric e JVM, nomi `@Test` sotto i 50 caratteri)

Tutte quelle di oggi verdi, in particolare `DataStartupWiringTest`, `StartupScreenTest`, `EntryHomeTest`,
`ExperienceArchitectureTest`, `NavigationInputTest`, `ItalianOnEnglishPhoneTest`, `AriaPearlTest`, `AriaDrawerTabletTest`,
`FromAppsSearchUiTest`, `AssistUiTest`, `AssistFileChatUiTest`, `AssistTextChatUiTest`, `AssistImportUiTest`,
`AssistMailUiTest`, `RunEvidenceRenderTest`, `ToolResultCardsTest`, `UiCorrectionsTest`, `MigrationsTest`. In più:

### 9.1 La pagina (`ChatPageTest`, nuovo)
1. La barra ha «Conversazioni» a sinistra e «Nuova conversazione» a destra, coi tasti di vetro della barra dichiarata; con
   la chat temporanea il sottotitolo «Temporanea» e l'occhio, che al tocco mostra la frase.
2. Titolo `Inline`: nessun item `fluid:large-title` nella lista; chat nuova: titolo `None`.
3. Con 40 messaggi la chat si apre **in fondo** e il primo fotogramma disegnato è già in fondo (`scroll.positioned`).
4. Il seguito di oggi dentro `FluidScreen`: la risposta che cresce segue; un dito che risale oltre 48 dp stacca; tornare
   in fondo riaggancia; `revealLatest()` porta in fondo con la molla.
5. Il tocco sulla riga dei controlli porta in cima e **stacca** il seguito: la lista non torna giù mentre la risposta cresce.
6. Con un composer alto tre righe e l'IME simulato l'ultima riga resta sopra il composer; durante l'animazione dell'IME
   `FluidScreen` non si ricompone a ogni passo (conta le ricomposizioni).
7. La radice: il cassetto rifrange la chat e non sé stesso; un menu sul cassetto rifrange il cassetto; il modale sopra la
   chat rifrange la chat (`AriaDrawerTabletTest` esteso o una prova nuova).

### 9.2 Le bolle e il testo
1. `AriaUserBubble`: stesse azioni di `FluidUserBubble` nel menu e in TalkBack, larga al più l'86%, la forma
   `22/22/22/6` col beccuccio in basso a destra (e a sinistra in RTL), il vetro solo con il canvas, opaca senza.
2. La matita sta in `below`, accanto alle frecce, solo sull'ultima domanda.
3. `AriaArrival`: una risposta rigenerata **taglia** la vecchia (nessun fotogramma con le due); con un flusso finto alla
   velocità di Groq (pezzi da 12 caratteri ogni 15 ms) il testo mostrato non resta mai più di 500 ms indietro.
4. Nessun `[[` aperto in nessun fotogramma di una risposta che finisce con `[[segue:Fai qualcosa]]`; il testo salvato è
   quello di prima; un `[[` chiuso nel codice di una risposta salvata non cambia rispetto a oggi.
5. `ResponseBody` (overlay) usa `AriaArrival` e le stesse opzioni della bolla.

### 9.3 Lo stato e il modello
1. `Working` con `toolName` di un'app collegata: la riga mostra l'icona di quell'app (`FluidAssistantStatusAppIcon`);
   `Working` «thinking»: la frase di pensiero; `WaitingRateLimit`: «Groq è al limite: riprovo fra N s».
2. A risposta finita «Ci ho lavorato N s», chiuso, che si apre sui passi; una chat riaperta ricostruisce gli stessi passi dal
   `Run`; un comando rapido non ha il blocco.
3. Al più una Perla animata per pagina, con la riga di stato e il ragionamento accanto.
4. Il chip del modello dice il nome umano; nessun `provider / model` nel chip; nel foglio il nome in grande e il codice
   solo in coda.
5. `FluidModelTipCard`: compare dopo 5 risposte, una volta, mai mentre scrive, mai sotto una risposta con la card della
   memoria; `tipShown` salvato; «No, grazie» non la fa più tornare; «Scegli» apre la scelta guidata in un foglio.

### 9.4 Gli errori (`AriaFailuresTest` puro, `AutoRetryTest`)
1. Un esempio per servizio e per caso: Groq al minuto (`TPM`) → breve; Groq al giorno (`RPD`/`TPD`, «try again in
   7m12s») → giorno con «circa 7 min»; Gemini `…PerDay…` → giorno; Gemini `…PerMinute…` → breve; OpenRouter
   `free-models-per-day` → giorno; senza indizi e 20 min → giorno; senza niente → la frase generica; `UNAUTHORIZED` e
   `NETWORK` con le loro frasi.
2. Nessuna frase contiene il messaggio del servizio.
3. Chat e notifica danno la stessa frase per lo stesso errore.
4. «Usa ‹servizio›» solo con un altro servizio verificato e non già provato; con «Solo modelli gratuiti» acceso solo se ha
   un modello gratuito; il tocco rifà la domanda con quel servizio.
5. Il riprovo da solo: un limite breve di 20 s riprova **una volta** dopo il conto; Annulla lo ferma; **nessun riprovo** dopo
   un'azione (una ricevuta), per il limite del giorno, con la chat in secondo piano, oltre i 90 s; la domanda riprovata ha
   `strictToolExecution = true`.

### 9.5 L'aptica (`ReplyTickerTest` puro, `ReplyHapticsTest` Robolectric)
1. **Mai più di 12 tick al secondo**: una risposta da 4.000 caratteri a pezzi da 12 caratteri ogni 15 ms; nessuna finestra
   di 1.000 ms con più di 12 `FrequentTick` nel `FluidHapticTrace` (`ProvideFluidHapticTrace`, `api/aptica.md:41–62`).
2. I tick si fermano entro 500 ms dall'ultimo pezzo; gli spazi non contano; con «Riduci movimento» zero tick per carattere.
3. **Ogni momento della tabella del § 7.1** lascia il suo effetto nel registro, una volta: fine (`ReplyReady`), errore
   (`Error`), attesa (`WaitTick` una al secondo, anche durante il conto del § 6.3), cambio di servizio
   (`ProviderSwitched`), stop (`Stop`), conferma sì e no (`ActionConfirmed`, `Reject`), ascolto (`ListenStart`,
   `ListenEnd`).
4. I cancelli: interruttore spento → nessun `FrequentTick` ma `ReplyReady` sì; chat `STOPPED` → nessun evento; Aria che
   legge ad alta voce → nessun `FrequentTick`; schermo spento (finto) → nessun `FrequentTick`.
5. Risparmio energetico: con `FluidHapticsImpl` e una `HapticPort` finta con `powerSave = true` (`api/aptica.md:7–16`)
   `vibrate` non parte per `FrequentTick` e `WaitTick` e parte per `ReplyReady` ed `Error` (qui si conta la porta finta:
   il registro scrive anche quello che il motore poi tace).
6. L'interruttore «Vibrazione mentre scrive»: acceso di serie, si salva, la riga c'è in Impostazioni.

### 9.6 «Dalle app»
1. Domanda in bolla, risposta in testo semplice: **nessun `LinkAnnotation`** nel testo della risposta, anche con un
   `[link](https://…)` e un indirizzo nudo dentro (`assistAnswerHasNoLinks`).
2. Il testo che arriva da `state.streaming` cresce senza card; «In coda…» col suo tag.
3. Il fondale è quello della chat.

---

## 10. Il collaudo sul Tab S9

La finestra la chiede l'orchestratore al thread dell'engine, col copione (APK con SHA-256, passi, ripristino). Regole di
`brief-comune.md`: mai `dev.pampa.pampai`; `--user 0`; niente strumenti che scrivono; video analizzati con
`google/gemini-4-neon` come scritto lì, con la sezione «Difetti visivi in tutta l'app».

**Prima, nel ramo** (`app/src/diProva/…/prova/ScriptedProvider.kt:25–38, 67–84`): tre copioni nuovi del servizio finto,
senza rete e senza chiavi:
- `lungo`: una risposta di circa 4.000 caratteri con un elenco, una tabella e un blocco di codice, a pezzi da 12 caratteri
  ogni 15 ms (il passo di Groq);
- `limite`: un 429 col `retry-after` di 20 s;
- `limite_giorno`: un 429 con un messaggio «requests per day (RPD)» inventato nella forma di Groq e 7 minuti d'attesa.

**I passi** (variante `debug`, poi `prova` con R8):
1. La chat aperta: la barra coi tasti di vetro come «Dalle app» (G1); il fumetto `22/22/22/6` a una, due e sei righe, in
   chiaro e in scuro (G2); la matita sotto la bolla; i fondi di chat e «Dalle app» uguali (G7).
2. Copione `lungo`: il testo arriva morbido, l'elenco nasce elenco, nessun `[[`, nessun salto; **i fotogrammi a 120 Hz**
   (`dumpsys gfxinfo dev.pampa.pampai.debug framestats` prima e dopo; nel report i percentili e i fotogrammi oltre 8,3 ms);
   un video della risposta per misurare il ritardo del testo (mai oltre mezzo secondo).
3. L'aptica dal registro di sistema (`adb shell dumpsys vibrator_manager`, le vibrazioni recenti con l'ora): durante la
   risposta mai più di 12 al secondo; alla fine il colpo di `ReplyReady` diverso dai tick; con l'aptica di sistema spenta
   dalle impostazioni del Tab (solo se il copione lo permette: è un'impostazione del dispositivo condiviso; se no si salta e
   si scrive) niente tick.
4. Copione `limite`: «… al limite per un minuto: riprovo fra 20 s · Annulla», il conto, i `WaitTick`, la risposta dopo il
   riprovo; un secondo giro con Annulla.
5. Copione `limite_giorno`: la frase del giorno con «Apri le chiavi» (e «Usa ‹servizio›» se il copione ha messo due chiavi
   finte; altrimenti si prova solo al PC).
6. Copione `errore`: la frase dell'errore e il colpo di `Error`.
7. Uscire a metà risposta (Home): la notifica con la frase nuova; il tocco riapre la chat.
8. «Dalle app» con i dati di prova della `.6a` («App di prova», «Altra app»): una chat dei file e una di testo con le bolle,
   la risposta in testo semplice, il testo che arriva.
9. `prova` (R8): gli stessi passi 1, 2, 4 uguali alla `debug`; 0 crash, ANR, SEC-35; `.debug` disinstallata alla fine,
   produzione intatta.

Se il lock dell'emulatore è libero (`emu-lock.ps1`), un giro in più del passo 2 su `Medium_Phone` con `-gpu host` e due
core (`-cores 2`), per la CPU limitata. Se non lo è, si scrive.

---

## 11. Criteri d'uscita

- Suite completa `--rerun` sui tre moduli via `gradle-slots`, XML freschi: 0 falliti, 0 errori, 0 saltati; nomi `@Test`
  sotto i 50 caratteri; APK `debug` e `prova` (R8, `lintVitalProva`) firmati e verificati.
- Room fermo a v14, `engine/` a `9ef28de4` e `engine.properties` invariati, nessun permesso nuovo, `piano.md` invariato.
- `ChatTopBar.kt` non c'è più; nessun `provider / model` nel chip; una sola tabella delle frasi d'errore.
- Collaudo Tab S9 **PASS** e analisi visiva **PULITO** (o solo note); G1, G2, G7 chiusi; G3 e G4 con la decisione scritta.
- Nel report: le decisioni [O] prese qui (i due posti del Markdown, le frasi del limite e del riprovo, la strada della
  tastiera nel § 1.4), i ripieghi rimasti con la sottofase che li toglie, ogni difetto dell'engine con file e riga.

## 12. Consegna

- Commit sul ramo `f12/6b1-pagina-risposta-aptica`, in italiano, con la riga del co-autore; `git push -u origin
  f12/6b1-pagina-risposta-aptica` (mai su `main`).
- Report in `docs/piano-4.0/F6b1-report.md`: scelte, file toccati, conteggi delle prove, i numeri del collaudo (fotogrammi,
  vibrazioni al secondo, ritardo del testo), i ripieghi e le richieste all'engine nate qui.
