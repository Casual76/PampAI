# F12.pampai.6b2 · Verifica 1 · L'interfaccia

**Revisore:** Opus, indipendente, solo lettura. **Data:** 13/12/2026.
**Cosa ho guardato:** `git diff 3e2487e 3878e90` sul ramo `f12/6b2-azioni` (worktree `D:\t3-worktrees\pampai\f12-6b2`,
albero pulito a `3878e90`), solo la parte d'interfaccia: `AnswerActions.kt`, `ChatMessages.kt`, `ChatRoute.kt`,
`ChatViewModel.kt` (Leggi, Condividi, D-4), `ChatComposer.kt` e `AssistantComposer.kt` (D-H), `SelectTextSheet.kt`,
`ChatShare.kt`, `AriaMarkdown.kt`, `MarkdownLite.kt` e le prove di `feature-assistant`. Per i comportamenti dell'engine ho letto
`FluidContextMenu.kt`, `GlassInteraction.kt`, `FluidInteractions.kt`, `FluidMarkdown.kt` e `FluidGlassModalPortal.kt` della R36
nel worktree. Non ho lanciato build né prove.

Percorsi: **F/** = `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/`, **FT/** = lo stesso sotto
`src/test/`, **UIF/** = `engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/`. Le righe sono quelle di `3878e90`.

## Verdetto

**UNISCE.**

Non ci sono rilievi bloccanti. Due rilievi sono **da correggere** (1 e 2), meglio prima del collaudo A1, perché si vedono a
occhio sul Tab. Gli altri sono note, quasi tutte sulle prove.

Ho controllato anche queste cose, senza trovare problemi:
- con la linea di taglio, «Nuova chat da qui» non c'è da nessuna parte (menu, TalkBack, testi);
- niente pollici e niente «Pensa di più»;
- l'ordine delle voci di «⋯» e di «Rigenera ▾»;
- `fluidCopyToClipboard`, `FluidGlassModalPortal(Sheet)` e `rememberFluidContextMenu`;
- gli accenti nelle frasi nuove che si vedono.

Nei file dei ritocchi della `.6b1` (menu «+», anello, Conversazioni, riprovo da solo, selettore del modello) non è cambiato
niente. «Solo modelli gratuiti» ora vale anche per «Riprova ▸ Chiedi a…», e questo segue PA-06.

## Rilievi

### 1. Due ancore di menu sulla bolla: ogni dito sulla risposta la gonfia e la illumina, due volte — **da correggere**

- **Dove:** `F/ChatMessages.kt:318-337`. La bolla prende `fluidContextMenuAnchor(moreMenu)` **e**
  `fluidContextMenuAnchor(regenerateController)`.
- **Cosa fa l'engine:** ogni ancora non di lista accende il bagliore e il gonfiore del 2% **al contatto**
  (`UIF/glass/interaction/GlassInteraction.kt:585-593`, `inspectDragGestures` chiama `startPress` col primo `down`).
  Applica anche un `graphicsLayer` con la sua scala (`UIF/fluid/FluidContextMenu.kt:341-358`, `:463-475`). Mentre il dito
  è giù, registra la bolla in un layer (`:116-118`, `:512-555`).
- **Cosa succede in PampAI:** con due ancore, tutto questo succede due volte. La scala arriva a circa 1,04 attorno al centro,
  ci sono due bagliori e due registrazioni della risposta intera. Per le righe di lista l'engine aspetta 80 ms
  (`FluidContextRowHighlightDelayMillis`, `:478-482`), proprio per non avere «il lampo allo scorrimento». Qui quell'attesa
  non c'è. Nella `.6b1` la bolla aveva solo `clickable(indication = null)`. La seconda ancora serve solo all'azione
  «Rigenera» di TalkBack.
- **Scenario:** in una chat con una risposta lunga (2.000 px), si fa scorrere la pagina col dito sul testo. A ogni inizio di
  scorrimento la risposta si accende e si allarga di qualche decina di pixel per lato, poi torna com'era. Lo stesso succede a
  ogni tocco che apre la riga e a ogni tocco su un link o su un chip. Con «Riduci movimento» non succede.
- **Correzione proposta:**
  - un'ancora sola sulla bolla, quella del menu «⋯»;
  - il menu di «Rigenera» per TalkBack ancorato a un nodo piccolo, per esempio l'intestazione o un `Box` vuoto in fondo alla
    bolla;
  - nel collaudo A1, guardare lo scorrimento sulla risposta;
  - se il gonfiore resta brutto anche con un'ancora sola, chiedere all'engine un'ancora con l'attesa delle righe.
- **Sicurezza:** alta sul meccanismo, che ho letto nel codice. Media su quanto si vede: va confermato sul Tab.

### 2. Un tocco su un tasto spento chiude la riga — **da correggere**

- **Dove:** `F/AnswerActions.kt:155-160` (`fluidPressable(enabled = …)`) e `UIF/fluid/FluidInteractions.kt:302-307`
  (`clickable(enabled = false)`), con il `combinedClickable` della bolla in `F/ChatMessages.kt:330-337`.
- **Cosa succede:** un `clickable` spento non prende il dito, quindi il tocco arriva alla bolla, che chiude la riga
  (`expanded.value = null`). Succede con:
  - «Rigenera ▾», spento mentre Aria lavora;
  - «Condividi», spento mentre il file si prepara;
  - le frecce delle versioni, spente con `versionsLocked`.
- **Scenario:** Aria risponde nell'overlay. Nella chat si apre la riga di una risposta e si tocca «Rigenera» grigio per
  capire perché non va: la riga sparisce. Va contro il § 1.1: «un tocco su un tasto esegue solo la relativa azione».
- **Correzione proposta:** un tasto spento consuma comunque il tocco, per esempio con un `pointerInput` che consuma
  dentro `AnswerAction`, o con il `clickable` acceso e il `onClick` che non fa niente da spento.
- **Prova da aggiungere:** in `AnswerActionsTest`, con Aria al lavoro, un tocco su `REGENERATE_TAG` lascia la riga aperta.
- **Sicurezza:** medio-alta. Il comportamento di `clickable` spento è quello di Compose, ma non l'ho provato.

### 3. TalkBack sulle risposte fallite: un'etichetta sbagliata e un tocco che non fa niente — nota

- **L'etichetta:** `answerAccessibilityActions` mette «Rigenera: apre le varianti» anche quando `retry` è vero
  (`F/AnswerActions.kt:271`). Però il menu che si apre lì è «Riprova / Chiedi a…» (`F/ChatMessages.kt:320-323`).
- **Il tocco:** su una risposta fallita **con del testo**, la bolla è `combinedClickable` con un `onClick` che non fa
  niente e senza etichetta (`F/ChatMessages.kt:326-337`, `expandable` falso). TalkBack dice «tocca due volte per attivare» e
  non succede niente.
- **Scenario:** si ferma una risposta a metà. Con TalkBack, sulla bolla: «Rigenera: apre le varianti» apre «Riprova», e il
  doppio tocco è muto.
- **Correzione proposta:** con `retry` l'azione si chiama «Riprova». Il `combinedClickable` ha `onClick` solo con
  `expandable`. Se `combinedClickable` vuole per forza un `onClick`, si usa `onClickLabel` con una frase onesta, oppure solo
  `semantics { onLongClick }` più il gesto lungo.
- **Sicurezza:** alta sull'etichetta. Media su quello che dice TalkBack.

### 4. «Rigenera» da TalkBack solleva la risposta intera — nota

- **Dove:** `F/ChatMessages.kt:320-323`. Il menu ancorato alla bolla per TalkBack non ha `preview`, invece quello di «⋯» ha
  `liftPreview(text)` (`:319`, `F/AnswerActions.kt:369-383`).
- **Scenario:** su una risposta di trenta righe, l'azione «Rigenera: apre le varianti» di TalkBack solleva tutta la bolla.
  È il caso brutto che il § 1.3 voleva evitare.
- **Correzione proposta:** si passa lo stesso `liftPreview`, oppure si sistema insieme al rilievo 1.
- **Sicurezza:** alta.

### 5. La prova del contrasto misura la funzione, non l'icona disegnata — nota

- **Dove:** `FT/AnswerActionsTest.kt:234-253` chiama `answerActionTint()` e `chatBackground()` direttamente. Il colore viene
  appeso all'icona come semantica (`AnswerActionTint`, `F/AnswerActions.kt:162`, `:167-169`), ma nessuna prova lo legge.
- **Scenario:** qualcuno rimette `FluidSmallAction`, oppure dà un altro colore alla freccina ▾ o a una sola icona. La prova
  resta verde.
- **Il resto va bene:** il criterio sul colore dichiarato (≥ 7:1 sul colore dichiarato, al posto dei 4,5:1 chiesti) è il
  ripiego [O] che il § 1.5 permette. Il fondale usato è proprio quello della chat (`surfaceContainerLowest`,
  `F/ChatRoute.kt:378`). L'alfa si calcola mentre l'app gira, quindi vale anche coi colori dinamici. Le pillole «Riprova» e
  «Dettagli» e le frecce delle versioni non sono toccate (fuori da G4).
- **Correzione proposta:** si leggono i nodi con `AnswerActionTint` nella riga aperta, in chiaro e in scuro, e si controlla
  il rapporto su ognuno.
- **Sicurezza:** alta.

### 6. Le prove della riga: mancano dei comportamenti — nota

- **Link e intestazione (§ 9.1.3):** si prova solo il chip (`FT/AnswerActionsTest.kt:141-154`). Mancano il tocco su un link e
  su «Ci ho lavorato N s».
- **«Riduci movimento»:** nessuna prova. In più la riga compare con `animateContentSize`, cioè con l'altezza che si apre
  (`F/ChatMessages.kt:386-389`). Non è la dissolvenza del § 1.1. Il codice c'era già nella `.6b1`.
- **«Mentre Aria scrive la riga non c'è»:** in `noMenuWhileAriaWrites` (`:170-183`) il controllo `rows().isEmpty()` passa
  sempre, perché nessuno tocca la bolla. Manca un tocco sulla bolla mentre arriva il testo.
- **§ 9.1.8:** «con Aria al lavoro Leggi resta acceso» non si controlla. `busyElsewhereDisablesRegenerate` (`:266-280`)
  controlla solo Copia.
- **Correzione proposta:** quattro controlli piccoli in `AnswerActionsTest`.
- **Sicurezza:** alta.

### 7. «Seleziona testo»: la prova non vede la selezione né i link — nota

- **Il codice va bene:** `F/SelectTextSheet.kt:43-58` usa `FluidMarkdown(selectable = true, options = FluidMarkdownOptions())`
  col testo salvato. `onLinkClick` nullo apre il link col gestore di sistema (`UIF/fluid/FluidMarkdown.kt:214`), come nella
  bolla. Il foglio scorre.
- **La prova è debole:** `selectTextSheetShowsSavedText` (`FT/AnswerActionsTest.kt:300-318`):
  - non controlla che il testo sia selezionabile: la mutazione `selectable = false` resta verde;
  - non tocca un link, che il § 9.6 chiede;
  - il controllo «nessun U+2060» guarda solo i nodi già filtrati su `[[1, 2]]`, quindi dice poco.
- **Lo stato del foglio:** `selecting` è un `remember`, non un `rememberSaveable` (`F/ChatRoute.kt:226`). Girando lo schermo
  il foglio si chiude.
- **Sicurezza:** alta sulla prova. Il foglio che si chiude girando lo schermo è una cosa piccola.

### 8. «Solo modelli gratuiti»: la prova non lascia fuori nessuno — nota

- **Dove:** `FT/RegenerateVariantsTest.kt:75-81`, `freeOnlyLeavesPaidServicesOut`.
- **Cosa controlla:** che Groq resti, e che senza filtro restino tutti. **Non** controlla che OpenRouter (senza un modello
  gratuito nel catalogo) resti fuori.
- **Scenario:** `askableProviders` che torna sempre `ready` fa passare la prova.
- **Un caso simile:** `moreThanThreeGoInASubmenu` (`:59-66`) sta dentro un `if (many.size > 3)`, quindi con tre servizi
  non controlla niente.
- **Sicurezza:** alta.

### 9. N-15: il motore non è provato, e c'è un possibile lampo di «2/2» — nota

- **La prova:** chiama `dropEmptyFailedSiblings` direttamente, a livello di repository
  (`core-assistant/src/test/.../db/ConversationsTreeRepositoryTest.kt:285-316`).
- **Cosa manca:** nessuna prova passa dal motore. Si possono togliere le due chiamate
  `pruneFailedAttempts(run, begun)` (`core-assistant/src/main/.../runtime/AssistantEngine.kt:479`, `:582`) e la suite
  resta verde. La mutazione M5 del report spegne il repository, non il collegamento.
- **Nell'interfaccia:** le frecce non si vedono mentre Aria scrive (`if (settled)`, `F/ChatMessages.kt:390`). Però il `Done`
  si pubblica subito dopo la cancellazione, e Room avvisa la lista in modo asincrono. Può quindi esserci un fotogramma con
  «‹ 2/2 ›» che poi sparisce.
- **Correzione proposta:** una prova dal motore (sul modello di `AnswerFailureBranchesTest`): fallito senza testo, poi
  `Anchor.Regenerate` riuscito, poi in Room una risposta sola e `version == null`. Il lampo si guarda nel collaudo.
- **Sicurezza:** alta sulla prova che manca. Bassa sul lampo.

### 10. D-H: la correzione regge, con tre limiti — nota

- **La correzione:**
  - lo Stop «in attesa» dal primo fotogramma (`F/AssistantComposer.kt:245`);
  - la tenuta dello Stop dopo un invio accettato (`F/ChatComposer.kt:314-338`, `:360`, `SENT_HOLD_MS` a `:467`).
- **La prova:** `StopGuardLookTest.noFlickerRightAfterSend` e `stopHoldEndsWithoutBusy` (`FT/StopGuardLookTest.kt:61-109`)
  misurano davvero le due cause. Il primo fotogramma col codice di prima dà uno Stop pieno, e dopo la preparazione il
  microfono. Il report dice che le ha viste rosse.
- **Limite a) Invio dalla tastiera:** un invio dalla tastiera (azione IME, tasto Invio) passa da `submit()` e non da `tap`.
  Quindi non ha né la guardia di 400 ms né lo Stop «in attesa» dal primo fotogramma, ma solo la tenuta. Il limite c'era già.
- **Limite b) Stop durante la tenuta:** uno Stop toccato fra 400 ms e 1 s, prima che la corsa sia `busy`, chiama
  `cancel()`. Nessuna prova dice che la domanda appena accettata si ferma davvero. Se non si ferma, il tasto resta Stop fino
  alla fine della tenuta e poi la corsa parte lo stesso.
- **Limite c) Lo sfarfallio vero:** si vede solo sul Tab (lo dice il report, § 8).
- **Sicurezza:** media.

### 11. «Leggi»: tre punti piccoli — nota

- **a) Il microfono non toglie `reading`.**
  - `startVoice` (`F/ChatViewModel.kt:1116`) non chiama `silenceReading`. La voce la ferma il runtime, poi `reading` si toglie
    da solo dopo 1,5 s di silenzio, col motivo «fine» invece di «domanda».
  - Per quel tempo il tasto della riga dice ancora «Ferma la lettura».
- **b) Scrivendo nel campo la lettura continua.**
  - Appena c'è del testo, il tasto «Zitta» lascia il posto a Invio (`fluidComposerAction`: `hasInput` viene prima di
    `speaking`).
  - Il brief non chiede di fermare la lettura scrivendo. La fermano «Zitta», una domanda nuova e l'uscita, e queste ci
    sono e sono provate (`FT/ReadAloudTest.kt:103-193`).
  - Lo scrivo perché la richiesta di revisione lo nomina: se si vuole lo stop scrivendo, è una decisione nuova.
- **c) La voce finta delle prove è più semplice di quella vera.**
  - In `ReadAloudTest` la voce è un flusso finto, con `Dispatchers.Unconfined`.
  - Non riproduce la voce vera, che con «Leggi» su un'altra risposta passa da vero a falso a vero quasi insieme
    (`core-assistant/.../voice/AriaSpeaker.kt:190-197`, `:214-222`, su `Dispatchers.Default`).
  - Con `Main.immediate` chi raccoglie dovrebbe vedere il «falso» subito, mentre `reading` è già nullo, quindi oggi non
    vedo un difetto.
  - Se però perdesse il «falso», `readingStarted` resterebbe falso e dopo 5 s il tasto tornerebbe «Leggi» con la voce che
    legge ancora. Da guardare nel collaudo: «Leggi» su A, poi subito «Leggi» su B, e dopo 6 s il tasto di B dice ancora
    «Ferma».
- **Sicurezza:** alta su a) e b), bassa su c).

### 12. `AnswerActions` rinasce a ogni «Leggi» e a ogni «Condividi» — nota

- **Dove:** `F/ChatRoute.kt:260`. `remember(…, reading, sharing)` crea un oggetto nuovo a ogni lettura, a ogni fermata e
  all'inizio e alla fine di ogni condivisione.
- **Cosa succede:** si ricompongono tutte le risposte visibili, proprio quello che il commento a `:237` voleva evitare.
- **Correzione proposta:** passare `reading` e `sharing` come `State` letti dentro, oppure una lambda.
- **Sicurezza:** alta sul meccanismo, ma l'effetto è piccolo.

### 13. Il selettore di «Condividi» si può perdere girando lo schermo — nota

- **Dove:** `shareRequests` è un `MutableSharedFlow` senza `replay` (`F/ChatViewModel.kt:1240`, `tryEmit` a `:1269`). Lo
  raccoglie solo la pagina (`F/ChatRoute.kt:231-235`). La rotazione non annulla la preparazione (`:1071-1073`).
- **Scenario:** il file è pronto mentre l'attività si ricrea. `tryEmit` non trova nessuno, il selettore non si apre e il
  tasto torna acceso senza dire niente.
- **Correzione proposta:** un `Channel` bufferizzato letto con `receiveAsFlow`, oppure `replay = 1` consumato.
- **Sicurezza:** media, ed è un caso raro.

### 14. Il report descrive «Rigenera ▾» in modo diverso dal codice — nota

- **Il report:** § 2.3 dice «la freccia rifà la risposta, la ▾ apre le varianti».
- **Il codice:** tutto il tasto apre il menu (`F/AnswerActions.kt:176-191`), come chiede il brief (§ 1.2).
- **Correzione proposta:** correggere la frase del report, perché chi fa il collaudo A1 la seguirebbe.
- **Sicurezza:** alta.
