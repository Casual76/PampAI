# Brief · F12.pampai.6b1 — La pagina, la risposta e l'aptica

- **Pacchetto:** 1 di 3 della `.6b` («La chat rifatta»), dopo la `.6a` e prima di `.6b2` (le azioni), `.6b3` (la domanda
  e lo scorrimento) e `.6c` (il campo). Il perimetro è il § 3 di `esplorazione/03-piano-chat-moderna.md` (versione finale);
  le decisioni di Alessio in `esplorazione/decisioni-chat-9-12.md` **vincolano** (qui contano **DC-1** e **DC-1b**).
- **Ramo / worktree:** `f12/6b1-pagina-risposta-aptica`. Il worktree lo crea l'orchestratore (sulla VM Cloud, come la
  `.6a`: `/home/builder/worktrees/pampai-f12-6b1`).
- **Base:** **`main @ 9e7f6f1`**, con Engine **R36** `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981` (adottata su `main`). Tutte
  le API dell'engine citate qui sono state controllate su quel commit (worktree dell'engine `t3-8663befb`,
  `skill/fluid-engine/references/`, e la revisione `revisioni/F6b1-brief-revisione-opus.md`). Se nel frattempo esce la
  R36.1, il passaggio lo fa l'orchestratore a parte: il ramo resta sulla R36.
- **Room:** **invariato a v14**. Nessuna migrazione, `7.json..14.json` intatti. Una sola chiave nuova nel DataStore
  `pampai` (§ 7.4), fuori da Room.
- **Vincoli immutabili:**
  - NON modificare `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, `STATO.md`, gli schemi Room.
  - NON leggere, stampare né loggare `local.properties` o segreti. Niente chiavi vere: le prove usano il servizio finto.
  - NON aggiungere permessi in `AndroidManifest.xml` (`VIBRATE` arriva già con `engine-ui`: controllalo nel manifest
    risultante e scrivilo nel report).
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

Il gruppo 1 (`esplorazione/richieste-gruppo-1.md`) è partito col brief. Per la `.6b1` conta così:

| Pezzo della `.6b1` | Richiesta | Se arriva prima della fine | Ripiego che PampAI usa intanto |
|---|---|---|---|
| la domanda nella forma `22/22/22/6` sul vetro | **P-63** (allargata: forma e vetro) | `FluidUserBubble(shape = …, glass = true)` | `AriaUserBubble` in PampAI (§ 2.1), da togliere all'arrivo di P-63 |
| nessun link attivo nelle risposte di «Dalle app» (promessa 6) | **P-43** (allargata: i link spenti) | `FluidAssistantBubble` coi link spenti | la risposta in testo semplice con `FluidRevealingText` (§ 8) |
| la chat dentro `FluidScreen` col seguito di oggi | **P-45** (le sue prove dentro `FluidScreen`) | — | `FluidFollowBottom` di oggi con `listState = scroll.list` (§ 1.5) e una prova di PampAI |
| `[[` nel codice | **P-60** | — | niente in `.6b1`: si nasconde solo il `[[` rimasto aperto in coda mentre il testo arriva (§ 3.2); il difetto del codice si chiude in `.6b2` |
| il limite del giorno distinto da quello breve | **P-62** (gruppo 3; allargata al tipo del 429 di Gemini) | — | la classificazione la fa PampAI dal 429; per Gemini una frase neutra (§ 6.1) |
| il tick per carattere legato a quello che si vede | nessuna | — | il ritmo si stima coi numeri di `FluidTextArrival` (§ 7.2) |

Se una richiesta arriva **durante** la `.6b1`, la si adotta solo con una R nuova adottata da `main` (PA-01); altrimenti il
ripiego resta e lo toglie la sottofase che la usa (`.6b2` per P-43 e P-60, `.6b3` per P-45 e P-63).

## L'ordine di consegna e la linea di taglio

Il pacchetto è grande (2¼). Si consegna a **tappe**, ognuna con un commit e la suite dei moduli toccati verde, in
quest'ordine (dalla più sicura alla più incerta):

1. **Gli errori** (§ 6): `AriaFailures`, la notifica, il riprovo da solo, i copioni del servizio finto (§ 10). Puri e
   indipendenti.
2. **L'aptica** (§ 7): `ReplyTicker`, il tracker nel `ChatViewModel`, `ReplyHaptics`, l'interruttore con DC-1b.
3. **Le bolle, il testo e lo stato** (§§ 2, 3, 4), **anche sulla chat nuova** (§ 2.4), e il taglio di «Rigenera» in
   `MessageSlot` (§ 3.1). Ancora sulla `LazyColumn` di oggi.
4. **La pagina su `FluidScreen` e la radice dei vetri** (§ 1). È la tappa più incerta: nessuno ha ancora messo
   `FluidFollowBottom` dentro `FluidScreen`.
5. **Il modello in parole e il consiglio** (§ 5).
6. **«Dalle app»** (§ 8).
7. **Il collaudo** sul Tab S9 e sull'emulatore (§ 10).

**La linea di taglio:** se il tempo non basta, le tappe **5 e 6** passano a una consegna **`.6b1-bis`** con un suo
collaudo breve (passi 1, 8 e 9 del § 10), sullo stesso ramo, **senza toccare la `.6b2`**. Le tappe 1–4 e il collaudo dei
loro passi sono il minimo della `.6b1`. Se la tappa 4 si blocca su un difetto dell'engine, si scrive nel report con file e
riga e l'orchestratore decide se tagliarla allo stesso modo.

---

## 0. Cosa vede Alessio alla fine

La chat ha la barra di vetro come le altre pagine (menu a sinistra, nuova chat a destra, il titolo piccolo, «Temporanea»
quando lo è); la sua domanda sta in un fumetto di vetro col beccuccio, anche nella prima domanda di una chat nuova; la
risposta arriva morbida, carattere per carattere, mentre sotto il dito sente un tick leggero per ogni carattere (al più
12 al secondo; niente tick se nel telefono è acceso «Riduci animazioni», salvo che lo riaccenda lui); finita la risposta
sente un colpo diverso, e un altro ancora se c'è un problema. «Rigenera» sostituisce la risposta di colpo; le frecce delle
versioni sfumano come oggi. Sopra la risposta, mentre lavora, la Perla e la frase di cosa sta facendo (con l'icona dell'app
che usa); a risposta finita «Ci ho lavorato 8 s», che si apre sui passi. Il chip del modello dice «Qwen 3.8 27B», non
`groq / qwen/qwen3.8-27b`. Quando un servizio gratuito è al limite lo legge a parole: per un'attesa breve aspetta l'engine
(«Groq ha raggiunto il limite: riprovo fra 20 s»); per una più lunga riprova PampAI («… riprovo fra 75 s · Annulla»); col limite del
giorno «Hai finito le domande gratuite di oggi con Groq» con **Usa Gemini** e **Apri le chiavi**. Le chat dei file e di
testo di «Dalle app» hanno le stesse bolle e lo stesso testo che arriva.

---

## 1. La pagina: `ChatRoute` su `FluidScreen(toolbar = { })`

Oggi la chat è una `LazyColumn` sua con `ChatTopBar` sopra (`F/chat/ChatRoute.kt:321–405`, `F/chat/ChatTopBar.kt`). Passa a
`FluidScreen` della R36 (`api/schermata.md:173`, `FluidScreen.kt:1310`), come fa la scena dell'assistente della galleria
(`sample/…/dynamic/ComposerScenes.kt:242–303`). È il difetto G1 del collaudo della `.6a`
(`revisioni/F6a-qa3-tabs9-visivo.md`: «menu e "+" piatti, mentre "Dalle app" ha i pulsanti rotondi di vetro»).

### 1.1 La struttura

```kotlin
CompositionLocalProvider(LocalFluidCanvasBackdrop provides backdrops.canvas) {   // il fondale con l'aurora (§ 1.3)
  FluidScreen(
    title = state.conversation?.title.orEmpty(),
    listState = scroll.list,                       // la lista di FluidChatScroll, non una nuova
    horizontalPadding = 16.dp, itemSpacing = 20.dp,
    extraBottomPadding = composerHeightDp,          // solo il composer (§ 1.4)
    toolbar = { … },                                // § 1.2
    overlay = { stack -> /* il Composer di oggi, fino alla .6c (§ 1.4) */ },
    modifier = Modifier.drawWithContent { if (scroll.positioned) drawContent() },   // § 1.5
  ) {
    // gli item di oggi (ChatRoute.kt:334–388): banner remoto, saluto, messaggi, la chat nuova (§ 2.4), coda;
    // in fondo l'item della tastiera (§ 1.4)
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

### 1.3 Il fondale, l'aurora e la radice dei vetri

- **Il fondale resta di PampAI**: `backdrops.canvas` col fondo, `chatWash()` e l'aurora (`ChatRoute.kt:305–315`). Lo si
  passa a `FluidScreen` con `LocalFluidCanvasBackdrop provides backdrops.canvas` (`GlassMaterial.kt:468`): quando c'è un
  canvas ereditato la schermata **non dipinge il suo e non si rende opaca**, e la barra rifrange la pila canvas + corpo
  (`FluidScreen.kt:1404–1427`). Niente `ambient` su questa `FluidScreen`.
- **`ChatBackdrops` si riduce al solo `canvas`** (`F/chat/ChatBackdrops.kt`): il corpo lo registra `FluidScreen` nel suo
  `bodyBackdrop` interno (`FluidScreen.kt:1396`), quindi `body` e `chrome` di oggi resterebbero vuoti, e chi li rifrange
  vedrebbe solo il fondale, senza i messaggi.
- **La radice** (`F/PampaiRoot.kt:157–168, 293–314`): con la chat su `FluidScreen` la home **si registra** nel
  `LocalFluidChromeController`, quindi `chrome.activeBackdrop` è la pila canvas + corpo della chat. La regola:

  ```kotlin
  val active = chrome.activeBackdrop.value                       // la pagina davanti: la chat, quando la home è davanti
  val chatStack = active ?: chatBackdrops.canvas                  // il primo fotogramma, prima che la chat si registri
  val homeBackdrop = rememberCombinedGlassBackdrop(chatStack, drawerBackdrop)
  val rootBackdrop = if (currentRoute == Routes.Home) homeBackdrop else chatStack
  AriaDrawer(backdrop = chatStack, …)                             // il cassetto rifrange la chat, mai sé stesso
  ```

  Le tre garanzie di oggi restano e si provano (§ 9.1.7), **con il caso del menu sul cassetto esplicito**:
  1. il cassetto rifrange la pagina della chat (messaggi compresi), **mai sé stesso**;
  2. un menu aperto sopra il cassetto rifrange il cassetto (`drawerBackdrop`, `:293`);
  3. modali e notifiche sopra la chat rifrangono la chat; sulle altre pagine rifrangono quella pagina.
  `AriaDrawerTabletTest` (ordine alla radice, apertura, chiusura) resta verde.
- **Qualità del vetro**: la dà `FluidScreen` (`LocalFluidGlassQuality`, la connessione sullo scorrimento). Togli quella di
  PampAI (`ChatRoute.kt:234–236, 296`) solo se `FluidScreen` la copre anche per l'overlay; se no tienila sul composer.

### 1.4 Il composer e la tastiera, fino alla `.6c`

Il campo nuovo (`fluidAssistantField` in `search`) è della `.6c`. Qui il `Composer` di oggi (`ChatRoute.kt:407–435`) va
nello slot `overlay` della schermata, ancorato in basso come oggi (`navigationBarsPadding`, il **suo** `imePadding`, la
misura con `onSizeChanged`), e rifrange la pila che `overlay` riceve (canvas + corpo), non `backdrops.chrome`.

- **Il fondo della lista** = barra di sistema e 28 dp (li mette `FluidScreen`, `FluidScreen.kt:874`) + l'altezza misurata
  del composer (`extraBottomPadding`, che cambia solo per riga, pillola, allegato) + **la tastiera**, che `FluidScreen` non
  conta.
- **La tastiera si legge nella misura, non in composizione** (oggi `ChatListPadding` lo fa apposta: `ChatRoute.kt:455–466`):
  **l'ultimo item della lista** è
  `Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime.exclude(WindowInsets.navigationBars)))`, con una chiave sua
  (`"tastiera"`) e senza semantica. Così `FluidScreen` non si ricompone a ogni passo dell'animazione dell'IME, e
  `FluidFollowBottom` insegue già il fondo che si allontana quando la tastiera sale (`FluidFollowBottom.kt:218–233`).
- **Non** `Modifier.imePadding()` sul `modifier` di `FluidScreen`: va su un `BoxWithConstraints` (`FluidScreen.kt:1244`),
  che ricompone il contenuto a ogni cambio di vincoli, cioè a ogni fotogramma della tastiera. Se per un motivo serio scegli
  un'altra strada, misura prima le ricomposizioni (§ 9.1.6) e scrivile nel report.
- `resampleIntervalMillis` con l'aurora resta come oggi (`ChatRoute.kt:403, 433`).

### 1.5 Il fondo e il primo fotogramma

- `rememberFluidChatScrollKeys` + `rememberFluidChatScroll` + `FluidFollowBottom(scroll)` restano come oggi
  (`ChatRoute.kt:167–171`), con `listState = scroll.list` passato a `FluidScreen`. La regola del fondo misura il padding
  in fondo della lista e l'ultimo item (`FluidFollowBottom.kt:247–252`, `distanceToEnd`): con `FluidScreen` sono
  `bottomContentPadding` e l'item della tastiera. **Nessuno l'ha ancora provato dentro `FluidScreen`** (la scena dell'engine
  non usa `FluidFollowBottom`): è il motivo delle prove del § 9.1 e della richiesta di prova in P-45.
- **La lista non si disegna finché non è in fondo** (`ChatRoute.kt:319–320, 329`): il `drawWithContent` va sul `modifier`
  di `FluidScreen`. La barra la disegna l'host (`FluidNavHost`) e il fondale sta fuori, quindi in quei uno o due
  fotogrammi si vede il fondale con la barra. **Si nasconde anche l'`overlay`, cioè il composer**, all'apertura di una chat:
  va bene, ma si guarda nel collaudo (§ 10, passo 1). Se invece si vede la cima della conversazione, scrivilo nel report
  come richiesta all'engine (un `positioned` nella schermata) e tieni il gesto di oggi.
- `scroll.revealLatest()` all'invio, a «Rigenera», ai suggerimenti resta dov'è oggi (`ChatRoute.kt:192–193, 265, 345`).

---

## 2. Le bolle sul vetro nuovo

### 2.1 La domanda: il fumetto `22/22/22/6` (ripiego di P-63)

`FluidUserBubble` della R36 disegna un fondo `primaryContainer` con 18 dp uguali (`FluidChatBubbles.kt:120–171`;
`glass` vale solo con `style = Card`). Il fumetto `22/22/22/6` sul vetro nuovo l'engine lo sa rendere a ogni altezza
(`FluidGlassModel.kt:172–178`, `GlassFieldPlan.kt:244–248`), ma la bolla non lo usa: è P-63.

Fino a P-63, **`F/chat/AriaUserBubble.kt`** (nuovo), con in testa il commento `// Ripiego P-63: si toglie quando
FluidUserBubble ha forma e vetro`:

- **lo stesso contratto** di `FluidUserBubble`: parametri `text`, `actions` (le stesse voci del menu di pressione lunga e di
  TalkBack), `extraAccessibilityActions`, `leading`, `attachments`, `below`, larghezza al più l'86% della riga, padding
  16/12 dp, testo `bodyLarge` in `onPrimaryContainer`;
- **la forma**: `ContinuousCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 22.dp)` (il
  beccuccio dal lato di chi parla; `start/end` lo specchiano da soli in RTL);
- **il vetro**: `glassSurface(state, …)` vuole uno stato **non nullo** (`GlassMaterial.kt:1641–1670`), quindi è un `if`:
  ```kotlin
  val canvas = LocalFluidCanvasBackdrop.current
  val surface = if (canvas != null && Build.VERSION.SDK_INT >= 31)
    Modifier.glassSurface(state = canvas, shape = shape, role = GlassRole.Content, tint = …,
      sampleOnce = !auroraPresent, resampleIntervalMillis = if (auroraPresent) ChatGlassResampleMillis else 0L)
  else Modifier.background(MaterialTheme.colorScheme.primaryContainer, shape)
  ```
  la tinta dà al vetro il colore `primaryContainer` (regola «una tinta a cui l'app ha dato un colore resta dipinta»,
  `regole.md:1047`). **Mai** il corpo della lista come sorgente (si campionerebbe da sola);
- **il vetro sopra l'aurora**: con `role = GlassRole.Content` `sampleOnce` è acceso di serie, pensato per un fondale fermo.
  Il fondale della chat ha l'aurora **proprio mentre Aria lavora**: con un campione solo le bolle mostrerebbero un'aurora
  ferma. Quindi, come la barra e il composer di oggi (`ChatRoute.kt:403, 433`): **con l'aurora** `sampleOnce = false` e
  `resampleIntervalMillis = ChatGlassResampleMillis` (100 ms, `ChatAmbient.kt:54`); **a riposo** il campione unico di
  serie. `auroraPresent` scende da `ChatRoute` (`aurora.present`). Le bolle entrano nella misura dei fotogrammi con l'aurora
  accesa (§ 10, passo 2);
- `FluidQueuedBubble` (in coda) resta dell'engine: quando la domanda in coda parte, la bolla cambia forma (sono due item
  diversi). Scrivilo nel report; lo chiude P-63.

### 2.2 La matita attaccata (G2)

La matita «Modifica» fuori a sinistra (`ChatMessages.kt:129`) sembra «un'icona orfana» (G2). Va **sotto la bolla, a destra,
accanto alle frecce delle versioni**, nello slot `below` (`ChatMessages.kt:156`): `FluidSmallAction(FluidIcons.Edit,
"Modifica e rinvia", onEdit)`, solo sull'ultima domanda come oggi. «Modifica e rinvia» resta anche nel menu di pressione
lunga. Quando arriva P-63 la matita resta in `below`.

### 2.3 La risposta

Resta `FluidAssistantBubble` senza card (`ChatMessages.kt:254–292`). Nessun segno «Aria» su ogni risposta (G3 è una nota):
come nelle app di oggi, il segno di chi parla è la Perla mentre lavora e «Ci ho lavorato …» dopo (§ 4). Il contrasto delle
icone sotto la risposta (G4) è della `.6b2`.

### 2.4 La chat nuova: la prima risposta passa dagli stessi pezzi

In una conversazione nuova, finché il messaggio non è su disco, la lista mostra la risposta viva
(`ChatRoute.kt:382–385` → `LiveBubble`, `ChatMessages.kt:378–389` → `FluidLiveBubble`, `FluidChatBubbles.kt:579–610`). Lì
oggi la domanda è la `FluidUserBubble` dell'engine (per **tutta** la prima risposta), il testo viene da
`FluidAssistantTexts.bodyText(state)` e non da `responseText` (quindi il `[[` aperto si vede), e non c'è lo slot
`header` (niente Perla, niente ragionamento, solo la riga di stato dell'engine). È la prima domanda di ogni chat.

**`LiveBubble` non usa più `FluidLiveBubble`**: usa gli stessi pezzi dei messaggi salvati, con la stessa chiave d'item
`"live"` (così `FluidChatScrollKeys` e il seguito non cambiano):

```kotlin
Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
  live.questionOrNull()?.takeIf { it.isNotBlank() }?.let { AriaUserBubble(text = it, actions = …) }
  FluidAssistantBubble(
    text = AriaMarkdown.shown(responseText(null, live), live),     // § 3.2 e § 3.3
    contentKey = "live", arrival = AriaArrival,
    streaming = live is AssistantState.Answering && !reducedMotion, settled = !live.isBusy, busy = live.isBusy,
    header = { AnswerHeader(rememberAnswerHeader(live, run = null, provider, steps = state.liveSteps)) },
    confirmation = pending.takeIf { live is AssistantState.AwaitingConfirmation }, onConfirm = …,
    outcome = …, chips = (live as? AssistantState.Done)?.chips.orEmpty(), switchLine = …,   // come AssistantMessage
    animateSize = !reducedMotion, strings = AriaChatStrings, assistantStrings = AriaAssistantStrings,
  )
}
```

(`questionOrNull` è di `engine-ai`, `AssistantState.kt:157–168`.) L'esito e le frasi d'errore sono quelle di
`AssistantMessage` (§ 6): conviene una funzione comune per `outcome` e `switchLine`. Le prove 9.2.4, 9.3.1, 9.3.3 e
9.5.3 si fanno **sulla chat nuova e su una chat già salvata**.

---

## 3. Il testo che arriva (C1)

### 3.1 L'arrivo, e il taglio di «Rigenera»

- **Un arrivo solo per la chat**, in `F/chat/AriaMarkdown.kt` (nuovo):
  `val AriaArrival = FluidTextArrival.Streaming.copy(lagMillis = 250, exit = FluidTextExit.Cut)`
  (`FluidTextReveal.kt:144–163`; di serie `lagMillis` è 16 ms, `FluidTextMotion.kt:42`). Il ritardo lascia al Markdown il
  tempo di sapere che blocco è (un elenco nasce elenco). **250 ms e non 300 [O]**: l'engine sparge un pezzo su al più
  200 ms (`maxSpreadMillis`, `FluidTextMotion.kt:34`), quindi con 250 ogni carattere comincia a comparire entro 450 ms + un
  fotogramma dal suo arrivo, sotto il mezzo secondo del piano finale anche col margine. Se nel collaudo un elenco o una
  tabella nascono male, si torna a 300 e si scrive la misura come «entro `lag + spread` + un fotogramma».
- **L'ultima parola a metà** aspetta in più fino a `TailHoldMillis` = 200 ms (`FluidTextMotion.kt:49`) finché il testo
  arriva: è voluto (la parola non salta a capo), ed è **esclusa** dalla misura del ritardo.
- `FluidAssistantBubble(arrival = AriaArrival)` per i messaggi salvati e per la chat nuova (§ 2.4).
- **Il taglio netto di «Rigenera» sta in `MessageSlot`, non nell'arrivo.** Una risposta rigenerata è un **messaggio nuovo**,
  fratello del primo (`ChatViewModel.regenerate`, `:883–915`), nello **stesso item** della lista (`slotKey`,
  `VersionSwitcher.kt:121`); il cambio lo disegna `MessageSlot` (`VersionSwitcher.kt:97–114`) con un crossfade
  (`fadeIn togetherWith fadeOut`). `exit = Cut` vale solo dentro la stessa bolla e qui non entra in gioco. Quindi:
  - `MessageSlot(message, cut: Boolean, …)`: `ChatRoute` passa `cut = message.id == liveId` (la versione che sta nascendo,
    `LiveAnchor`, `ChatRoute.kt:476–487`): per lei la transizione è `EnterTransition.None togetherWith ExitTransition.None`
    (la vecchia sparisce, la nuova parte dal vuoto);
  - le frecce ‹ › (una versione già scritta, non viva) **restano col crossfade di oggi**; con «Riduci movimento» il cambio
    è immediato come oggi;
  - `exit = Cut` in `AriaArrival` resta per il caso in cui la stessa bolla torna vuota (la bolla `"live"` della chat nuova
    quando una domanda riparte).
- «Riduci movimento»: il testo compare intero (lo fa l'engine), `streaming` e `animateSize` restano spenti come oggi
  (`ChatMessages.kt:257, 289`).

### 3.2 Nessun `[[` a metà

Mentre il testo arriva, il modello può aver scritto `[[segue:Fai` senza ancora `]]`: `hideChipMarkers` toglie solo i
marcatori chiusi (`FluidMarkdownParser.kt:617`). In `AriaMarkdown.shown(text, live)`, usata da `AssistantMessage`, dalla chat
nuova (§ 2.4) e da `ResponseBody`, **solo per `AssistantState.Answering`**: se negli ultimi 80 caratteri c'è un `[[` senza
`]]` dopo, il testo mostrato si ferma prima di lui. Il testo salvato non cambia. Un `[[` dentro un blocco di codice aperto
sparisce per qualche centinaio di millisecondi e torna appena arriva `]]`: va bene. Il difetto vero del codice
(`np.array([[1, 2]])` che diventa `np.array()` nel testo salvato) è P-60, in `.6b2`.

### 3.3 I due posti del Markdown (decisione)

Il Markdown di Aria si disegna in due posti: la bolla dell'engine (chat, chat nuova) e `ResponseBody`
(`F/chat/AnswerBody.kt:61–74`), che usa solo la card dell'overlay (`F/session/SessionCard.kt:270`).

**Decisione per la `.6b1` [O]:** i due posti restano due fino alla `.8` (che porta l'overlay su `FluidAssistantCard` e
decide lì se passare da `FluidAssistantBubble(style = Card)`), ma **le regole stanno in un posto solo**: `AriaMarkdown.kt`
tiene `AriaArrival`, `FluidAssistantMarkdownOptions`, `MathText.rewrite` e il taglio del § 3.2 (`shown`), e li usano tutti
(`ResponseBody` passa `arrival = AriaArrival` a `FluidMarkdown`, `FluidMarkdown.kt:222–233`). Quando arriva P-42 i blocchi
disegnati dall'app entrano dallo stesso file in tutti e due i posti. Scrivi la decisione nel report.

---

## 4. Lo stato e il ragionamento (P-05)

P-05 è consegnata: `AssistantState.toAiStatusStep(language, thoughtSummary, thinkingIndex, resolveToolApp)`
(`engine-ai/…/orchestrator/AssistantStateStatusStep.kt:21–58`) dà le stesse frasi del ponte (PA-20), con l'app dello
strumento (`AiStatusToolApp`, `:9`) e `Working.toolName`. **La lingua si passa sempre**: `language =
PampaiLanguage.TAG` (`C/language/PampaiLanguage.kt:29`); di serie legge `FluidLanguage.current`, che in una prova su un
telefono inglese può non essere italiana (`ItalianOnEnglishPhoneTest` prende un caso di stato).

### 4.1 Mentre lavora

`AnswerHeader` (`F/chat/AnswerHeader.kt:99–137`) nello stato `Status`, per i messaggi salvati e per la chat nuova:

- la **Perla piccola** di oggi (`AriaStatusMark`, `Small`, animata, `announce = false`), la sola animata della pagina
  (`AriaPearlTest` resta verde);
- accanto, **`FluidAssistantReasoning(steps, working = true, headerModifier = Modifier.semantics { liveRegion = Polite })`**
  (`api/ai-ui.md:158`) al posto del `Text` di stato (`AnswerHeader.kt:125–131`): la riga chiusa mostra il passo in corso
  con l'icona dell'app (o il glifo), e al tocco si apre la sequenza. Due segni accanto (la Perla e l'icona o il glifo):
  si guardano nel collaudo visivo;
- **i passi** li raccoglie il `ChatViewModel` dalla domanda in corso (`ChatUiState.liveSteps`): a ogni stato nuovo
  `toAiStatusStep(…)`, aggiunto alla lista con la regola `AiStatusStep.continues(last, next)` (`AiStatusPhrases.kt:598`),
  al più `AiStatusStep.MaxSteps`; `rememberAnswerHeader` (`AnswerHeader.kt:74–92`) li riceve come parametro;
- `resolveToolApp`: dal nome dello strumento al pacchetto e al nome dell'app, dal registro degli strumenti di PampAI (lo
  stesso che dà l'app alle tracce, `PampaiToolTrace.app`). Gli strumenti di PampAI stessi (telefono, web, calcolo) non
  hanno un'app: glifo;
- **due eccezioni [O]**, perché C3 vuole i servizi detti per nome: in `WaitingRateLimit` e `SwitchingProvider` la riga
  (`line`) è la frase di PampAI («Groq ha raggiunto il limite: riprovo fra 20 s», «Groq era al limite: passo a Gemini»,
  `AssistantTexts.statusLine`, `AssistantTexts.kt:72–73`), con `kind` e `icon` dell'engine. Il resto è dell'engine.

### 4.2 A risposta finita

- `FluidAssistantReasoning(steps, working = false, workMillis = run.finishedAtMillis - run.startedAtMillis)`, chiuso:
  «Ci ho lavorato 8 s», che si apre sui passi. Per una risposta salvata i passi si ricostruiscono dal `Run`, con gli
  argomenti per nome (la firma è `tool(name, language, hasApp, appName)`, `AiStatusPhrases.kt:134`):
  ```kotlin
  val phrase = AiStatusPhrases.tool(name = trace.name, language = PampaiLanguage.TAG, hasApp = pkg != null, appName = appName)
  AiStatusStep(kind = phrase.kind, line = phrase.line, app = pkg, icon = phrase.icon)   // come AssistantStateStatusStep.kt:43
  ```
  così una chat riaperta ha lo stesso blocco.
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
  `FluidModelWords.name(provider, model, catalogue)` (`aiui/settings/FluidModelWords.kt:51`), col catalogo da
  `state.catalogues[provider]` («Qwen 3.8 27B», «Gratuiti a rotazione»).
- Nel foglio «Scegli modello» le righe (`ExactModelPicker.kt:46, 47, 54, 89, 95`): il nome umano in grande; sotto,
  `FluidModelWords.traits(provider, modelInfo)` (`:87`, il `ModelInfo` è la voce del catalogo di `state.catalogues` con
  quell'id) e `FluidModelWords.cost(modelInfo, quota = null)` (`:99`: senza la quota, che vorrebbe un
  `FluidAiSettingsState`, dice solo il prezzo a parole: «Gratis, con un tetto al giorno», «Circa 0,3 centesimi a domanda»);
  il codice `provider/model` resta solo in coda alla riga piccola, per chi lo cerca. Mai un numero inventato.
- `ItalianOnEnglishPhoneTest`: le parole di `FluidModelWords` passano `FluidAiSettingsStrings.of(FluidLanguage.Italian)`
  (PampAI è in italiano, PA-08).

### 5.2 `FluidModelTipCard`, una volta

- Quando: `FluidModelTip.shouldShow(choice, answers)` (`aiui/chat/FluidModelTipCard.kt:34–59`): mai scelto, non già
  mostrato, almeno 5 risposte. `answers` = le risposte riuscite in Room (una lettura all'apertura della chat); `choice` =
  l'`AiModelStyleChoice` del `AiSettingsStore`.
- Dove: sotto **l'ultima** risposta finita, **mai mentre Aria scrive**, nello slot `actions` della bolla dopo le card della
  memoria; se sotto quella risposta c'è già una card «Ho ricordato…», il consiglio aspetta la risposta dopo (una card per
  risposta, l'ordine di V-15). La card è di vetro di serie: compare quando l'aurora non c'è; se una domanda nuova la accende
  con la card ancora in vista, si guarda nel collaudo, e se il campione fermo si vede, `glass = false` mentre l'aurora c'è.
- Mostrato una volta: alla prima comparsa `settingsStore.setModelStyle(choice.copy(tipShown = true))`
  (`api/ai-chiavi-rete-voce.md:133`).
- **I tasti della card** sono «Scegli» e «No, grazie», e tutti e due la tolgono per sempre (`FluidModelTipCard.kt:52–55`).
  «Scegli» apre `FluidAiStyleGuide(…, inSheet = true)` (`aiui/settings/FluidAiStyleGuide.kt:64`) in un foglio
  (`FluidGlassModalPortal`, `Sheet`). Nella scelta guidata: **`onDone`** applica lo stile con la stessa strada delle
  impostazioni (`AssistantSettingsViewModel.applyModelStyle`, `F/settings/AssistantSettingsViewModel.kt:160`: sposta il
  corpo in una funzione comune, non copiarlo); **`onManual`** chiude il foglio e apre la sezione dei modelli nelle
  impostazioni (`openSettingsSection`, la strada del chip `[[impostazioni:…]]`, `PampaiRoot.kt:372`).
  `rotating = FluidModelTip.rotating(provider, chatModel)`.

---

## 6. Gli errori dei piani gratuiti, a parole (C3)

### 6.1 Una tabella sola, in `core-assistant`

Oggi le frasi sono due copie: `AssistantTexts.failure` (`F/chat/AssistantTexts.kt:23–42`) e
`AssistantNotifications.failureText` (`C/service/AssistantNotifications.kt:139–152`), diverse fra loro. Diventano **una**:
`C/chat/AriaFailures.kt` (nuovo, Kotlin puro, senza Compose).

`AriaFailures.classify(kind, retryAfterSec, provider, httpCode, providerMessage, freeModelCap)` → uno di:

| Caso | Come si riconosce | Frase (esempio) | Tasti |
|---|---|---|---|
| **limite breve** | `RATE_LIMITED`; Groq «per minute», `RPM`, `TPM`; OpenRouter `free-models-per-min` | «Groq ha raggiunto il limite al minuto.» e sotto il conto «Riprovo fra 1 min 15 s · Annulla» (§ 6.3); nella chat la frase non porta l'attesa (giro 2) | Annulla |
| **limite del giorno** | OpenRouter **`freeModelCap`** prima di tutto (`AiError.RateLimited.freeModelCap`, `AiError.kt:79–80`, `AiErrorMapper.kt:219–224`), poi `free-models-per-day`; Groq «per day», `RPD`, `TPD`; qualunque servizio con `retryAfterSec` > 15 min | «Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 7 min. Puoi aspettare, o aggiungere la chiave di un altro servizio.» (col tempo solo se il servizio lo dice; se no «più tardi, di solito domani») | **Usa ‹altro servizio›**, **Apri le chiavi** |
| **limite, tipo non noto** | `RATE_LIMITED` senza indizi; **sempre per Gemini** (sotto) | «Gemini ha raggiunto il limite.» (nella notifica «… Puoi riprovare fra 40 s.» o «più tardi»): niente «per un minuto», niente «di oggi» | **Usa ‹altro servizio›**; Annulla se scatta il riprovo |
| **chiave rifiutata** | `UNAUTHORIZED` | «Groq ha rifiutato la chiave: forse è scaduta o è stata tolta.» | **Apri le chiavi** |
| **senza rete** | `NETWORK` | «Niente rete: controlla la connessione. La domanda resta qui.» | Riprova |
| gli altri `FailureKind` | come oggi | le frasi di oggi di `AssistantTexts.failure`, ripulite | come oggi |

- **Da dove vengono i dati.** Mentre è viva: `AssistantState.Failed.error` (`AiError.kt:57–84`: `providerMessage`,
  `RateLimited.retryAfterSec`, `RateLimited.freeModelCap`). Per una risposta salvata: `Run.failure` (`FailureDetail`,
  `C/db/ConversationsRepository.kt:218`: solo `provider`, `httpCode` e il messaggio; `freeModelCap` non c'è, quindi vale la
  parola chiave). **Non si mostra mai** il testo del servizio: serve solo a scegliere la frase.
- **Gemini.** `providerMessage` è `AiErrorMapper.providerDetails` (`AiErrorMapper.kt:107–118`: codice o stato, il messaggio
  e `metadata.raw`, al più 300 caratteri): il `quotaId` di Gemini (`…PerDay…`/`…PerMinute…`) sta in
  `error.details[].violations[]`, che **non arriva**; e Gemini mette un `retryDelay` di pochi secondi anche sul limite del
  giorno. Quindi per Gemini il tipo del limite oggi **non si sa**: la frase neutra. La richiesta è in **P-62** (allargata
  al tipo del 429 di Gemini dai `details`); quando arriva, la classificazione passa all'engine e le frasi restano qui.
- **«Usa ‹altro servizio›»** c'è solo se un altro servizio ha la chiave verificata e non ha fallito in questa domanda
  (`AssistantTexts.tried`, `:101–102`): fa `onRegenerateWith(message, provider)` (`ChatMessages.kt:186`), la strada di
  «Rigenera con…». Con «Solo modelli gratuiti» acceso il servizio proposto deve avere un modello gratuito (PA-06).
- **«Apri le chiavi»** apre `openSettingsSection("chiavi")` (`PampaiRoot.kt:387`).

### 6.2 La riserva automatica, in una riga

C'è già (`AssistantTexts.switchLine`, `:116–120`, sotto la risposta). Resta, con la frase di `AriaFailures` per il perché.
Nessun cambio di comportamento.

### 6.3 Il riprovo da solo, per le attese più lunghe dell'engine

**L'engine aspetta già da solo** quando non c'è un altro servizio: fino a 60 s, al più due volte
(`FailoverPolicy.kt:78–79, 96–103`, `maxWaits = 2`, `maxWaitSec = 60`), mostrando `WaitingRateLimit` («… riprovo fra 20 s»,
con Stop, coi `WaitTick`). Fallisce con `RATE_LIMITED` solo se l'attesa supera i 60 s o dopo le due attese. PampAI
aggiunge **un** riprovo per quello che l'engine lascia:

- **quando**: limite **breve** o **di tipo non noto** (§ 6.1, mai quello del giorno) con `retryAfterSec` noto e **fra 61 e
  90 s**, oppure di qualunque durata fino a 90 s **dopo le due attese dell'engine**; la chat aperta e in primo piano;
  **nessuna azione** nella domanda fallita (nessuna ricevuta in `Message.receipts`, nessuna traccia con `ToolOutcome` di
  scrittura, nessuna conferma chiesta); **una volta sola** per domanda;
- **come**: sotto la risposta fallita la riga «Riprovo fra 75 s» che conta all'indietro, con **Annulla** e un `WaitTick`
  quando il conto comincia e uno quando Aria riprova (§ 7.5, decisione del 10/12); a zero, la stessa strada di «Riprova» (`viewModel.regenerate(message)`, `ChatViewModel.kt:890`), quindi
  con `strictToolExecution` e tutto il resto. Annulla, una domanda nuova, l'uscita dalla chat o un tocco su «Riprova»
  fermano il conto;
- **mai** per il limite del giorno, una chiave rifiutata, senza rete, dopo un'azione, in una chat temporanea chiusa;
- **con Gemini** il riprovo può fallire di nuovo (il limite del giorno non si distingue): è una volta sola, poi resta la
  frase neutra coi tasti.

### 6.4 La notifica a fine risposta

`AssistantNotifications.showResult` (`:85–99`) usa `AriaFailures` (stessa frase della chat). `ExecutionResult`
(`C/runtime/AssistantEngine.kt:129`) porta anche `provider`, `retryAfterSec`, `freeModelCap` e il caso di `classify`
(mai il messaggio del servizio). Il titolo resta «Aria ha risposto» / «Aria si è fermata».

---

## 7. L'aptica della risposta (C10, DC-1, DC-1b)

### 7.1 I momenti

| Momento | Effetto (`FluidHapticEvent`, `engine-ui/…/haptics/FluidHaptics.kt:20–60`) | Chi lo decide |
|---|---|---|
| un carattere che arriva | `FrequentTick`, **al più 12 al secondo, cioè uno ogni 84 ms** | PampAI (§ 7.2) |
| la risposta è finita | `ReplyReady` | `FluidAssistantHapticTracker` |
| un problema (errore, risposta fermata dal servizio) | `Error` | il tracker |
| in attesa per un limite del servizio | `WaitTick`, **uno quando l'attesa comincia e uno quando Aria riprova** (§ 7.5) | PampAI: dagli stati `WaitingRateLimit` (il tracker ne darebbe uno al secondo) e dal conto del § 6.3 |
| la riserva automatica ha cambiato servizio | `ProviderSwitched` | il tracker |
| Stop | `Stop` | il tracker (`Cancelled`) |
| un'azione fatta: il «Sì» nel foglio della conferma, o una ricevuta nuova di un'azione riuscita | `ActionConfirmed` (`Reject` al «No») | PampAI (sotto) |
| il microfono si apre e si chiude | `ListenStart`, `ListenEnd` | il tracker |
| la domanda parte | `Confirm` | **`.6c`** (il campo) |

- **`FluidAssistantHapticTracker`** (`engine-ai-ui/…/aiui/overlay/FluidAssistantHaptics.kt:19–62`, pubblico) dice «una
  volta» **per istanza**, e con `Failed` dà `Error` a **ogni** chiamata (`:50`); e `state.live` resta `Done` o `Failed`
  finché non parte la domanda dopo (`ChatMessages.kt:206–210`). Quindi **il tracker vive nel `ChatViewModel`**, non nella
  composizione: il ViewModel osserva gli stati del runtime per la conversazione aperta, **il primo stato che vede quando
  nasce non suona** (lo dà al tracker in silenzio), e da lì passa al tracker solo gli stati che cambiano davvero. Gli eventi
  escono da un flusso del ViewModel (`hapticEvents`), che la chat suona solo in primo piano (§ 7.3). Tornare dalle
  impostazioni, ruotare o riaprire l'app dopo una risposta finita o fallita **non vibra**.
- **`ActionConfirmed`**: al «Sì» nel foglio della conferma (in `onConfirm`, come l'overlay dell'engine,
  `FluidAssistantOverlay.kt:375–378`), `Reject` al «No»; e **quando la risposta viva riceve una ricevuta nuova di
  un'azione di scrittura riuscita** (`Message.receipts`, `ToolOutcome`: sveglie, promemoria, le «azioni fidate» che
  partono senza foglio), salvo se il «Sì» del foglio l'ha già suonato per la stessa azione. Una per azione.
- Gli eventi passano da `rememberFluidHaptics()` (l'aptica del tema, con l'interruttore dell'app di `EngineSettings`).

### 7.2 Il tick per carattere

`F/chat/ReplyTicker.kt` (nuovo, **puro**, con un orologio iniettato):

- conta i **caratteri visibili nuovi** di ogni pezzo di `Answering.partial` (code point che non sono spazi; gli accenti interi
  contano uno);
- ogni carattere è un tick «dovuto» dopo `lagMillis` (250, come `AriaArrival`), spalmato su al più 200 ms come fa l'engine
  col testo (`maxSpreadMillis`): così i tick seguono quello che si vede, non quello che è arrivato. L'attesa dell'ultima
  parola a metà (`TailHoldMillis`) non si segue: va bene così;
- ne suona **al più uno ogni 84 ms** (12 in ogni finestra di un secondo: 0…924 ms, il tredicesimo a 1.008); i dovuti in
  più **si perdono** (non si accumulano): finito di arrivare il testo, i tick si fermano entro mezzo secondo;
- con «Riduci animazioni» acceso (e il tick riacceso dall'interruttore, § 7.4) il testo compare intero: i tick seguono i
  caratteri arrivati senza il ritardo dell'arrivo;
- nessun ciclo di fotogrammi: una coroutine che si sveglia solo quando c'è un tick dovuto, ferma a riposo.

Lo monta `F/chat/ReplyHaptics.kt` (nuovo), un effetto accanto alla lista in `ChatRoute`, insieme agli eventi del tracker.

### 7.3 I cancelli

- **Il tick per carattere** suona solo se: l'interruttore «Vibrazione mentre scrive» lo vuole (§ 7.4, con DC-1b); la chat è
  almeno `RESUMED`; lo schermo è acceso (`PowerManager.isInteractive`, letto al tick); Aria **non** sta leggendo ad alta
  voce (`viewModel.speaking`).
- **Gli altri momenti** suonano solo con la chat in primo piano (fuori, c'è la notifica del § 6.4), e **anche con «Riduci
  animazioni»** acceso (DC-1b: restano i tick di fine risposta, errore e gli altri).
- **Risparmio energetico**: `FrequentTick` e `WaitTick` sono continui, e l'engine li tace da solo
  (`AndroidFluidHaptics.kt:147–158`). PampAI non lo ricontrolla.
- **L'aptica di sistema spenta**: la decide Android. L'engine usa gli attributi del tocco e **di proposito non legge**
  `HAPTIC_FEEDBACK_ENABLED` (`AndroidFluidHaptics.kt:142–146`: su One UI resta a zero mentre il telefono vibra). Non si
  prova in Robolectric: si prova sul Tab S9 (§ 10, passo 3).
- **Il cancello dei 40 ms** dell'engine per i tick continui (`CONTINUOUS_MIN_GAP_MILLIS`) è più largo del nostro: il
  tetto degli 84 ms è di PampAI.

### 7.4 L'interruttore «Vibrazione mentre scrive» e «Riduci animazioni» (DC-1b)

**Decisione di Alessio (9/12 sera, DC-1b):** con **«Riduci animazioni»** acceso nel telefono **il tick per carattere si
spegne**; restano i tick di fine risposta, errore e gli altri. L'interruttore «Vibrazione mentre scrive» di PampAI **lo può
riaccendere**.

- «Riduci animazioni» (o «Rimuovi animazioni») del telefono è la scala delle animazioni a zero, che l'engine legge in
  `LocalFluidMotionPolicy.current.reducedMotion` (`FluidMotionPolicy.kt:33`). Sul Tab S9 si controlla una volta che
  l'interruttore di One UI porti davvero la scala a zero (`settings get global animator_duration_scale`).
- **L'interruttore ha tre stati salvati**, due visibili: `PampaiSettings.typingHaptics: TypingHaptics = Auto` (`Auto`,
  `On`, `Off`) con la chiave `typing_haptics` nel DataStore `pampai` (`C/settings/PampaiSettingsStore.kt:64–71, 145–158`,
  sul modello di `failoverEnabled`; chiave assente = `Auto`), `setTypingHaptics(…)`. Il tick suona con `On`, o con `Auto`
  e «Riduci animazioni» spento; mai con `Off`.
- **La riga** in Impostazioni, nella sezione dell'assistente (`F/settings/AssistantSettingsItems.kt`): «Vibrazione mentre
  scrive · un tocco leggero mentre arriva la risposta». L'interruttore mostra lo stato **effettivo**; toccarlo scrive `On` o
  `Off`. Con `Auto` e «Riduci animazioni» acceso la riga lo dice: «Spenta perché nel telefono è acceso "Riduci
  animazioni": accendila qui per averla lo stesso». La `.9` la rimette nella pagina nuova; la `.20b` la fa cambiare dalla
  chat.

### 7.5 La vibrazione durante un'attesa per un limite (decisione di Alessio, 10/12 notte)

**Decisione di Alessio (10/12, notte):** durante un'attesa per un limite **niente tick ogni secondo**.

- C'è **un tick quando l'attesa comincia** e **uno quando Aria riprova**. Vale per le attese dell'engine
  (`WaitingRateLimit`: il primo stato d'attesa, e il passaggio dall'attesa a un altro stato al lavoro; se l'attesa finisce
  con un cambio di servizio c'è il suo `ProviderSwitched`, con uno stop o un errore i loro colpi) e per il conto del riprovo
  da solo del § 6.3 (quando parte e quando scatta).
- **Anche questi due tick seguono l'interruttore «Vibrazione mentre scrive»** (§ 7.4, con DC-1b): spento (o `Auto` con
  «Riduci animazioni» acceso) = nessuna vibrazione d'attesa.
- **Fine risposta ed errori restano come sono** (sempre, anche con l'interruttore spento).
- Il tick d'inizio del conto del § 6.3 cade subito dopo il colpo `Error` della risposta fallita: se i due sono a meno di
  70 ms l'engine li fonde (`Merged` nel registro `AriaHaptics`), e si sente un colpo solo. Va bene così.

---

## 8. La chat dei file e di testo di «Dalle app», allineata

`AssistFileChatRoute` (`F/assist/AssistFileChatRoute.kt`) è già una `FluidScreen` (`:128–187`), coi turni in card di vetro
(`:297–310, 346–367`). Si allinea alla chat **per quello che è della `.6b1`** (il campo resta il suo fino alla `.6c`):

- **la domanda** di ogni turno: la stessa bolla della chat (`AriaUserBubble`, poi `FluidUserBubble` con P-63), con sopra,
  piccolo, il segno di oggi «Da ‹app›» / «In PampAI» (`FluidStatusBadge`, `:352–355`); un turno importato senza domanda
  resta senza bolla (`:360–363`);
- **la risposta**: testo a tutta larghezza senza card, come la risposta della chat, ma **in testo semplice**:
  `FluidRevealingText(AnnotatedString(answer), style = MaterialTheme.typography.bodyLarge,
  color = MaterialTheme.colorScheme.onSurface, arrival = AriaArrival)` (`FluidTextReveal.kt:216`: `color` non ha valore di
  serie). **Non** `FluidAssistantBubble`: il suo Markdown apre i link col gestore di sistema (`FluidMarkdown.kt:214`) e
  trasforma in link anche gli indirizzi nudi (`FluidMarkdownParser.kt:422–426`), e qui vale la promessa 6 (testo semplice,
  niente link attivi: `AssistFileChatRoute.kt:98`). Con P-43 (i link spenti) si passa alla bolla col Markdown, in `.6b2`;
- **il testo che arriva**: `state.streaming` (`:301–310`) con lo stesso `FluidRevealingText` e `AriaArrival`, al posto
  della card «In PampAI»;
- **lo stato** resta dov'è oggi, nell'`overlay` sopra il campo (`:151–158`): «Aria sta rispondendo…» diventa
  `FluidAssistantStatusRow(step)` (`api/ai-ui.md:151`), col passo fatto dalla frase fissa dell'engine:
  `AiStatusPhrases.tool(name = AiStatusPhrases.StepWrite, language = PampaiLanguage.TAG)` →
  `AiStatusStep(kind = phrase.kind, line = phrase.line, icon = phrase.icon)` (`AiStatusPhrases.kt:55, 557, 576`;
  `StepQueued` quando è in coda); il testo «In coda…» e il suo tag `assist-chat-queued` restano. La `.6c` decide se scende
  nella lista;
- **gli esiti** non riusciti (`fileChatOutcomeLabel`, `:370–381`) restano, sotto la risposta, in rosso;
- **il fondale** (G7: «i fondi delle due pagine sono diversi»): lo stesso della chat (fondo + `chatWash()`, senza aurora)
  passato con `LocalFluidCanvasBackdrop`, al posto di `FluidAmbient(tone = Primary)` (`:139`);
- **l'aptica**: niente tick per carattere qui (è una chat nata in un'altra app). Qui non c'è un `AssistantState`: gli
  eventi nascono dal **passaggio di `state.busy` da vero a falso** visto con la pagina aperta (mai al montaggio), con
  l'esito dell'ultimo turno: `done` → `ReplyReady`, `cancelled` → `Stop`, gli altri → `Error`;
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
   `FluidScreen` non si ricompone a ogni passo (conta le ricomposizioni); l'item della tastiera non ha semantica.
7. La radice: il cassetto rifrange la chat coi messaggi e non sé stesso; **un menu aperto sopra il cassetto rifrange il
   cassetto**; un modale sopra la chat rifrange la chat; su un'altra pagina rifrange quella pagina
   (`AriaDrawerTabletTest` esteso o una prova nuova).

### 9.2 Le bolle e il testo (su una chat già salvata **e** sulla chat nuova)
1. `AriaUserBubble`: stesse azioni di `FluidUserBubble` nel menu e in TalkBack, larga al più l'86%, la forma
   `22/22/22/6` col beccuccio in basso a destra (e a sinistra in RTL), il vetro solo con il canvas, opaca senza; con
   l'aurora ricampiona a 100 ms, a riposo un campione solo.
2. La matita sta in `below`, accanto alle frecce, solo sull'ultima domanda.
3. **«Rigenera» taglia**: nessun fotogramma con la vecchia e la nuova risposta insieme; **le frecce ‹ › sfumano ancora**
   (crossfade); con «Riduci movimento» il cambio è immediato in tutti e due i casi.
4. Nessun `[[` aperto in nessun fotogramma di una risposta che finisce con `[[segue:Fai qualcosa]]`, **anche nella prima
   risposta di una chat nuova**; il testo salvato è quello di prima; un `[[` chiuso nel codice di una risposta salvata non
   cambia rispetto a oggi.
5. Il ritardo del testo: con un flusso finto alla velocità di Groq (pezzi da 12 caratteri ogni 15 ms), **ogni carattere
   comincia a comparire entro 450 ms + un fotogramma dal suo arrivo, esclusa l'ultima parola a metà**.
6. La chat nuova: la domanda è `AriaUserBubble`, la risposta ha la Perla e il ragionamento nell'intestazione, e quando il
   messaggio arriva su disco la lista non salta (chiave `"live"`).
7. `ResponseBody` (overlay) usa `AriaArrival`, le stesse opzioni e lo stesso taglio del `[[`.

### 9.3 Lo stato e il modello (su una chat già salvata **e** sulla chat nuova)
1. `Working` con `toolName` di un'app collegata: la riga mostra l'icona di quell'app (`FluidAssistantStatusAppIcon`);
   `Working` «thinking»: la frase di pensiero, in italiano anche su un telefono inglese; `WaitingRateLimit`: «Groq è al
   limite: riprovo fra N s».
2. A risposta finita «Ci ho lavorato N s», chiuso, che si apre sui passi; una chat riaperta ricostruisce gli stessi passi dal
   `Run`; un comando rapido non ha il blocco.
3. Al più una Perla animata per pagina, con la riga di stato e il ragionamento accanto.
4. Il chip del modello dice il nome umano; nessun `provider / model` nel chip; nel foglio il nome in grande, i tratti e il
   prezzo a parole, il codice solo in coda.
5. `FluidModelTipCard`: compare dopo 5 risposte, una volta, mai mentre scrive, mai sotto una risposta con la card della
   memoria; `tipShown` salvato; «No, grazie» e «Scegli» la tolgono per sempre; «Scegli» apre la scelta guidata in un
   foglio, `onDone` applica lo stile, `onManual` apre i modelli nelle impostazioni.

### 9.4 Gli errori (`AriaFailuresTest` puro, `AutoRetryTest`)
1. **I corpi veri, non stringhe pronte**: per ogni servizio un 429 nella forma vera (contenuto inventato) passato da
   `AiErrorMapper.map(429, headers, body)`, poi a `classify`: Groq al minuto (`TPM`) → breve; Groq al giorno
   (`RPD`/`TPD`, «try again in 7m12s») → giorno con «circa 7 min»; OpenRouter `freeModelCap` → giorno; OpenRouter
   `free-models-per-min` → breve; **Gemini (anche con un `quotaId` …PerDay… nei `details`) → tipo non noto**, frase neutra;
   senza indizi e 20 min → giorno; senza niente → la frase neutra; `UNAUTHORIZED` e `NETWORK` con le loro frasi. Una
   risposta salvata (`Run.failure`) classificata come quella viva, salvo `freeModelCap` (parola chiave).
2. Nessuna frase contiene il messaggio del servizio.
3. Chat e notifica danno la stessa frase per lo stesso errore.
4. «Usa ‹servizio›» solo con un altro servizio verificato e non già provato; con «Solo modelli gratuiti» acceso solo se ha
   un modello gratuito; il tocco rifà la domanda con quel servizio.
5. Il riprovo da solo, con `Failed(RATE_LIMITED, retryAfterSec = 75)`: riprova **una volta** dopo il conto, coi `WaitTick`;
   Annulla lo ferma; **nessun riprovo** con 30 s (l'ha già aspettato l'engine), oltre i 90 s, per il limite del giorno, dopo
   un'azione (una ricevuta), con la chat in secondo piano; riprova con 30 s **dopo le due attese dell'engine**; la domanda
   riprovata ha `strictToolExecution = true`.

### 9.5 L'aptica (`ReplyTickerTest` puro, `ReplyHapticsTest` Robolectric, su una chat salvata **e** sulla chat nuova)
1. **Mai più di 12 tick al secondo**: una risposta da 4.000 caratteri a pezzi da 12 caratteri ogni 15 ms; in nessuna
   finestra di 1.000 ms più di 12 `FrequentTick` nel `FluidHapticTrace` (`ProvideFluidHapticTrace`, `api/aptica.md:41–62`),
   e mai due a meno di 84 ms.
2. I tick si fermano entro 500 ms dall'ultimo pezzo; gli spazi non contano.
3. **Ogni momento della tabella del § 7.1** lascia il suo effetto nel registro, una volta: fine (`ReplyReady`), errore
   (`Error`), attesa (`WaitTick` **uno quando l'attesa comincia e uno quando Aria riprova**, mai uno al secondo, anche per il conto del § 6.3: decisione del 10/12, § 7.5), cambio di servizio
   (`ProviderSwitched`), stop (`Stop`), conferma sì e no (`ActionConfirmed`, `Reject`), **una ricevuta di un'azione fidata
   senza foglio (`ActionConfirmed`, una volta sola, e non due se c'era anche il «Sì»)**, ascolto (`ListenStart`,
   `ListenEnd`).
4. **Tornare nella chat non rivibra**: dopo una risposta finita e dopo una fallita, tornare dalle impostazioni, ruotare e
   ricreare il ViewModel non suonano `ReplyReady` né `Error`.
5. I cancelli: `Off` → nessun `FrequentTick` ma `ReplyReady` sì; chat `STOPPED` → nessun evento; Aria che legge ad alta voce
   → nessun `FrequentTick`; schermo spento (finto) → nessun `FrequentTick`.
6. **DC-1b**: con `reducedMotion` e `Auto` → nessun `FrequentTick`, `ReplyReady` ed `Error` sì; con `reducedMotion` e `On` →
   i `FrequentTick` tornano (sempre al più 12 al secondo); la riga delle impostazioni mostra lo stato effettivo e la frase.
7. Risparmio energetico: con `FluidHapticsImpl` e una `HapticPort` finta con `powerSave = true` (`api/aptica.md:7–16`)
   `vibrate` non parte per `FrequentTick` e `WaitTick` e parte per `ReplyReady` ed `Error` (qui si conta la porta finta:
   il registro scrive anche quello che il motore poi tace).
8. L'interruttore: `Auto` di serie (chiave assente), si salva `On` e `Off`, la riga c'è in Impostazioni.

### 9.6 «Dalle app»
1. Domanda in bolla, risposta in testo semplice: **nessun `LinkAnnotation`** nel testo della risposta, anche con un
   `[link](https://…)` e un indirizzo nudo dentro (`assistAnswerHasNoLinks`).
2. Il testo che arriva da `state.streaming` cresce senza card; «In coda…» col suo tag; la riga di stato nell'`overlay`.
3. Il fondale è quello della chat.
4. `ReplyReady` / `Stop` / `Error` al passaggio di `busy` a falso con la pagina aperta; niente al montaggio.

---

## 10. Il collaudo

### 10.1 Prima, nel ramo

- **I copioni del servizio finto** (`app/src/diProva/…/prova/ScriptedProvider.kt:25–38, 67–84, 101–114`), senza rete e
  senza chiavi. Oggi il servizio finto è senza stato (un copione, sempre lo stesso passo): i copioni del limite hanno **un
  contatore di chiamate** nel `CopioneState` (le preferenze del copione), azzerato a ogni cambio di copione.
  - `lungo`: una risposta di circa 4.000 caratteri con un elenco, una tabella e un blocco di codice, a pezzi da 12 caratteri
    ogni 15 ms (il passo di Groq);
  - `limite_breve`: la prima chiamata un 429 col `retry-after` di 20 s, la seconda la risposta (mostra **l'attesa
    dell'engine** coi `WaitTick`);
  - `limite`: la prima chiamata un 429 col `retry-after` di **75 s**, la seconda la risposta (mostra **il riprovo di
    PampAI**);
  - `limite_giorno`: sempre un 429 con un messaggio «requests per day (RPD)» inventato nella forma di Groq e 7 minuti
    d'attesa.
- **Il registro dell'aptica nel logcat**, solo nelle build `diProva` (`debug` e `prova`): ogni evento del `FluidHapticTrace`
  con l'ora e l'esito, sotto il tag `AriaHaptics`, senza contenuto. È **la misura principale** delle vibrazioni;
  `dumpsys vibrator_manager` è il controllo incrociato (il suo storico è corto e su Android recenti può raggruppare le
  vibrazioni vicine): **prima del collaudo** si prova una volta cosa stampa sul Tab S9 e si scrive nel copione della finestra.

### 10.2 Sul Tab S9

La finestra la chiede l'orchestratore al thread dell'engine, col copione (APK con SHA-256, passi, ripristino). Regole di
`brief-comune.md`: mai `dev.pampa.pampai`; `--user 0`; niente strumenti che scrivono; video analizzati con
`google/gemini-4-neon` come scritto lì, con la sezione «Difetti visivi in tutta l'app». **Due passi toccano impostazioni
del Tab condiviso** (l'aptica di sistema al passo 3, «Riduci animazioni» al passo 4): stanno nel copione della finestra,
col valore letto prima e rimesso alla fine, e servono il sì di chi dà la finestra.

I passi (variante `debug`, poi `prova` con R8):
1. La chat aperta: la barra coi tasti di vetro come «Dalle app» (G1); il fumetto `22/22/22/6` a una, due e sei righe, in
   chiaro e in scuro (G2), anche nella prima domanda di una chat nuova; la matita sotto la bolla; i fondi di chat e «Dalle
   app» uguali (G7); all'apertura di una chat lunga, che cosa si vede nei primi fotogrammi (composer compreso); i due segni
   accanto nella riga di stato (la Perla e l'icona o il glifo).
2. Copione `lungo`, **con l'aurora accesa e le bolle di vetro in vista**: il testo arriva morbido, l'elenco nasce elenco,
   nessun `[[`, nessun salto; **i fotogrammi a 120 Hz** (`dumpsys gfxinfo dev.pampa.pampai.debug framestats` prima e
   dopo; nel report i percentili e i fotogrammi oltre 8,3 ms); un video della risposta per misurare il ritardo del testo
   (entro 450 ms + un fotogramma, esclusa l'ultima parola). «Rigenera» taglia, le frecce sfumano.
3. **L'aptica** dal registro `AriaHaptics` (e `dumpsys vibrator_manager` accanto): durante la risposta mai più di 12 tick
   al secondo; alla fine il colpo di `ReplyReady` diverso dai tick; tornare dalle impostazioni non rivibra; **con l'aptica
   di sistema spenta** dalle impostazioni di One UI niente vibrazioni (il registro di PampAI scrive lo stesso: qui conta
   `dumpsys`, e se non basta lo si dice).
4. **DC-1b**: con «Riduci animazioni» acceso (e la scala delle animazioni a zero, controllata) niente tick per carattere e il
   colpo di fine sì; con «Vibrazione mentre scrive» acceso nelle impostazioni di PampAI i tick tornano.
5. Copione `limite_breve`: l'attesa dell'engine «… riprovo fra 20 s» coi `WaitTick`, poi la risposta. Copione `limite`:
   «… riprovo fra 75 s · Annulla», il conto, i `WaitTick`, la risposta dopo il riprovo; un secondo giro con Annulla.
6. Copione `limite_giorno`: la frase del giorno con «Apri le chiavi» (e «Usa ‹servizio›» se il copione ha messo due chiavi
   finte; altrimenti si prova solo al PC). Copione `errore`: la frase dell'errore e il colpo di `Error`.
7. Uscire a metà risposta (Home): la notifica con la frase nuova; il tocco riapre la chat.
8. «Dalle app» con i dati di prova della `.6a` («App di prova», «Altra app»): una chat dei file e una di testo con le bolle,
   la risposta in testo semplice, il testo che arriva.
9. `prova` (R8): gli stessi passi 1, 2, 5 uguali alla `debug`; 0 crash, ANR, SEC-35; `.debug` disinstallata alla fine,
   produzione intatta, le impostazioni del Tab rimesse com'erano.

### 10.3 Sull'emulatore con la CPU limitata (obbligatorio)

Il passo 2 su `Medium_Phone` con `-gpu host` e **due core** (`-cores 2`), col lucchetto comune (`emu-lock.ps1`): **si aspetta
il lucchetto**. Il testo non resta indietro più che sul Tab, nessun salto di layout, i fotogrammi nel report. Prima di
rilasciarlo si disinstalla quello che si è installato.

---

## 11. Criteri d'uscita

- Suite completa `--rerun` sui tre moduli via `gradle-slots`, XML freschi: 0 falliti, 0 errori, 0 saltati; nomi `@Test`
  sotto i 50 caratteri; APK `debug` e `prova` (R8, `lintVitalProva`) firmati e verificati.
- Room fermo a v14, `engine/` a `9ef28de4` e `engine.properties` invariati, nessun permesso nuovo, `piano.md` invariato.
- `ChatTopBar.kt` non c'è più; `FluidLiveBubble` non è più usata dalla chat; nessun `provider / model` nel chip; una sola
  tabella delle frasi d'errore.
- Collaudo Tab S9 **PASS** e analisi visiva **PULITO** (o solo note); G1, G2, G7 chiusi; G3 e G4 con la decisione scritta.
  Emulatore con due core **PASS**.
- **Le sole eccezioni accettate**, da scrivere nel report se capitano: (a) chi dà la finestra non permette di cambiare
  l'aptica di sistema o «Riduci animazioni» sul Tab condiviso: quel passo si salta, la prova resta al PC per quello che si
  può, e Alessio la fa a mano nella `.17`; (b) il lucchetto dell'emulatore non si libera entro la fine del lavoro: il passo
  si fa appena si libera, prima dell'unione.
- Se si è usata la **linea di taglio**, la `.6b1` chiude con le tappe 1–4 e la `.6b1-bis` ha il suo report.
- Nel report: le decisioni [O] prese qui (i due posti del Markdown, `lagMillis` 250, le frasi del limite e del riprovo, la
  strada della tastiera), i ripieghi rimasti con la sottofase che li toglie, ogni difetto dell'engine con file e riga.

## 12. Consegna

- Commit sul ramo `f12/6b1-pagina-risposta-aptica`, in italiano, con la riga del co-autore, uno per tappa.
- **`git push -u origin f12/6b1-pagina-risposta-aptica`**: è un'**eccezione voluta** alla regola «niente push» di
  `brief-comune.md`, perché il lavoro gira sulla VM Cloud e l'orchestratore lo prende da lì. Mai su `main`.
- Report in `docs/piano-4.0/F6b1-report.md`: scelte, file toccati, conteggi delle prove, i numeri del collaudo (fotogrammi,
  vibrazioni al secondo, ritardo del testo), i ripieghi e le richieste all'engine nate qui.

---

## 13. Rilievi della revisione e risposte

Revisione di Opus del 9/12 sera (`revisioni/F6b1-brief-revisione-opus.md`). **Accolto** = applicato qui.

| # | Gravità | Esito | Dove e come |
|---|---|---|---|
| R-1 | bloccante | **accolto** | § 3.1: il taglio di «Rigenera» in `MessageSlot` (`cut` per la versione viva, crossfade per le frecce); `exit = Cut` resta per la bolla che torna vuota; § 9.2.3 con le frecce che sfumano; `VersionSwitcher.kt` fra i file |
| R-2 | bloccante | **accolto** | § 2.4 nuovo: la chat nuova non usa più `FluidLiveBubble` ma `AriaUserBubble` + `FluidAssistantBubble` con `header`, `shown` e `AriaArrival`, chiave `"live"`; prove 9.2, 9.3, 9.5 anche sulla chat nuova |
| R-3 | importante | **accolto** | § 7.1, § 7.2, § 9.5.1: al più 12 al secondo, uno ogni 84 ms |
| R-4 | importante | **accolto** | § 6.3: sotto i 60 s aspetta l'engine; PampAI riprova fra 61 e 90 s o dopo le due attese; § 10.1: copioni con un contatore, `limite_breve` (20 s, engine) e `limite` (75 s, PampAI); § 9.4.5 con 75 s |
| R-5 | importante | **accolto** | § 1.4: la tastiera in un ultimo item misurato (`windowInsetsBottomHeight`), mai `imePadding` sulla schermata |
| R-6 | importante | **accolto** | § 1.3: `ChatBackdrops` col solo `canvas`, la regola di `PampaiRoot` scritta; § 9.1.7 col menu sul cassetto |
| R-7 | importante | **accolto** | § 6.1: `freeModelCap` per OpenRouter, Gemini «tipo non noto» con la frase neutra, P-62 allargata; § 9.4.1 coi corpi passati da `AiErrorMapper.map` |
| R-8 | importante | **accolto** | § 3.1: `lagMillis` 250 [O], la misura «entro 450 ms + un fotogramma, esclusa l'ultima parola»; § 9.2.5, § 10.2 |
| R-9 | importante | **accolto** | § 7.1: il tracker nel `ChatViewModel`, il primo stato non suona; § 9.5.4 |
| R-10 | importante | **accolto** | § 7.1: `ActionConfirmed` anche per una ricevuta nuova di un'azione riuscita, una per azione; § 9.5.3 |
| R-11 | importante | **accolto** | § 10.2: aptica di sistema e «Riduci animazioni» nel copione della finestra col sì; § 10.3: emulatore obbligatorio; § 10.1: il registro `AriaHaptics` come misura principale, `dumpsys` provato prima; § 11: le sole eccezioni scritte |
| R-12 | importante | **accolto** | § 2.1: `glassSurface` in un `if`, ricampionamento a 100 ms con l'aurora e campione unico a riposo; § 5.2 per la card del consiglio; § 10.2 passo 2 |
| R-13 | importante | **accolto** | «L'ordine di consegna e la linea di taglio», in testa: sette tappe, la `.6b1-bis` per le tappe 5 e 6 |
| R-14 | importante | **accolto** | nell'aggiornamento del piano (.6b1 e § 7) |
| R-15 | importante | **accolto** | nell'aggiornamento del piano (§ 5.3, .5) |
| N-1 | nota | **accolto** | § 8: `color` in `FluidRevealingText` |
| N-2 | nota | **accolto** | § 4.2 e § 8: `AiStatusPhrases.tool` con gli argomenti per nome e il passo come l'engine |
| N-3 | nota | **accolto** | § 5.1: `traits` col `ModelInfo` del catalogo, `cost` senza quota |
| N-4 | nota | **accolto** | § 4: `language = PampaiLanguage.TAG` sempre |
| N-5 | nota | **superato** | la regola su «Riduci movimento» ora è la decisione di Alessio **DC-1b** (§ 7.4) |
| N-6 | nota | **accolto** | § 1.5 e § 10.2 passo 1: il composer nascosto nei primi fotogrammi si guarda nel collaudo |
| N-7 | nota | **accolto** | § 8: la riga di stato resta nell'`overlay`; gli eventi dell'aptica dal passaggio di `busy` |
| N-8 | nota | **accolto** | § 5.2: i tasti della card, `onDone` e `onManual` |
| N-9 | nota | **accolto** | § 12: il push come eccezione voluta |
| N-10 | nota | **accolto** | § 2.2: la matita resta in `below` anche con P-63; § 4.1 e § 10.2: i due segni accanto si guardano |
| N-11 | nota | — | conferma dei ripieghi: niente da cambiare |
| N-12…N-15 | note | **accolte** | nell'aggiornamento del piano |
