# Revisione · brief F12.pampai.6b1 e aggiornamento del piano «chat moderna» (Opus)

- **Data:** 9/12/2026, sera. Revisore indipendente (Opus 5.5), in sola lettura.
- **Cosa ho letto:** `F6b1-brief.md` e `piano-aggiornamento-chat-moderna.md` su `main` a `7972a12`; per i vincoli
  `esplorazione/decisioni-chat-9-12.md`, `esplorazione/03-piano-chat-moderna.md` (§ 2 area C, § 3, § 4, § 5),
  `esplorazione/richieste-gruppo-1.md`, `richieste/decisioni-9-12.md`, `richieste/proposta-r37-ia.md` § 3.3,
  `brief-comune.md`, `F6a-brief.md`, `STATO.md`.
- **Codice:** PampAI su `main` (`feature-assistant`, `core-assistant`, `app/src/diProva`); l'engine **R36** nel worktree
  `t3-8663befb` a `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981` (lo stesso hash del brief) e `skill/fluid-engine/`.
- **Gravità:** **bloccante** = l'implementatore sbaglierebbe o si fermerebbe; **importante** = da correggere prima di
  partire, ma non ferma; **nota** = precisazione.

## Verdetto

**DA CORREGGERE.** Il brief è ben costruito: le API citate esistono quasi tutte con la firma giusta, le righe di PampAI
sono esatte, i ripieghi non lasciano lavoro da buttare e il perimetro rispetta la divisione `.6b1 / .6b2 / .6b3 / .6c`.
Ma due punti, così come sono scritti, non possono funzionare: il taglio netto di «Rigenera» (R-1) e la prima risposta di
una chat nuova, che non passa da nessuno dei pezzi nuovi (R-2). Ci sono poi dieci punti importanti: tre sono numeri o prove
che falliranno per come sono scritti (R-3, R-4, R-8), gli altri sono strade che l'implementatore dovrebbe scoprire da solo
(radice dei vetri, tastiera, copione del limite, Gemini).

L'aggiornamento del piano è coerente con le decisioni e col piano finale; ha un buco sulla tabella dei «sì per modello»
fra .5 e .27a (R-15) e qualche nota.

---

## Le API dell'engine controllate (R36)

Tutte nel worktree dell'engine a `9ef28de`. ✓ = esiste con la firma che il brief usa.

| # | API | Dove | Esito |
|---|---|---|---|
| 1 | `FluidScreen(title, listState, horizontalPadding, itemSpacing, extraBottomPadding, toolbar, overlay, modifier, …)` | `engine-ui/…/FluidScreen.kt:1310` (firma senza `largeTitleMaxLines`) | ✓ |
| 2 | `FluidToolbarScope.button(id, icon, label, onClick, placement, …)`, `title(mode, subtitle)` | `toolbar/FluidToolbar.kt:285, 422` | ✓ |
| 3 | `FluidToolbarTitleMode.Inline` / `None`; con `Inline` niente item `fluid:large-title` | `FluidToolbar.kt:199–207`, `FluidScreen.kt:1835` | ✓ |
| 4 | `FluidToolbarPlacement.Navigation` | `toolbar/FluidToolbarModel.kt:7–8` | ✓ |
| 5 | `FluidIcons.Menu`, `FluidIcons.Edit`, `FluidIcons.VisibilityOff` | estensioni in `icons/` (righe 338, 668, 1094) | ✓ |
| 6 | `LocalFluidCanvasBackdrop`; con un canvas ereditato la schermata non dipinge il suo e non è opaca | `GlassMaterial.kt:468`, `FluidScreen.kt:1404–1427, 1771` | ✓ |
| 7 | `FluidScreenDefaults.bottomContentPadding` (barra di sistema + 28 dp, niente tastiera) | `FluidScreen.kt:874` | ✓ (vedi R-5) |
| 8 | `FluidUserBubble(text, actions, extraAccessibilityActions, leading, attachments, below, glass, maxWidthFraction = 0.86f)`; 18 dp, `glass` solo con `Card` | `aiui/chat/FluidChatBubbles.kt:121–171` | ✓ |
| 9 | `FluidAssistantBubble(…, contentKey, header, arrival)` e `FluidLiveBubble(…, arrival)` | `FluidChatBubbles.kt:307, 579` | ✓ (ma vedi R-1, R-2) |
| 10 | `FluidTextArrival.Streaming.copy(lagMillis, exit)`, `FluidTextExit.Cut`, `ArrivalLagMillis = 16`, `ArrivalSpreadMillis = 200` | `FluidTextReveal.kt:98–163`, `FluidTextMotion.kt:27–49` | ✓ |
| 11 | `FluidRevealingText(text, style, color, …, arrival)` | `FluidTextReveal.kt:216` | ✓ ma `color` è **obbligatorio** (N-1) |
| 12 | `FluidMarkdown(…)` con `arrival`; `FluidAssistantMarkdownOptions` (`hideChipMarkers = true`) | `FluidMarkdown.kt:222`; `aiui/markdown/FluidAssistantMarkdown.kt:15` | ✓ |
| 13 | `AssistantState.toAiStatusStep(language, thoughtSummary, thinkingIndex, resolveToolApp)`, `AiStatusToolApp` | `engine-ai/…/orchestrator/AssistantStateStatusStep.kt:9, 21–58` | ✓ |
| 14 | `AiStatusStep.continues`, `AiStatusStep.MaxSteps` (300) | `AiStatusPhrases.kt:592–620` | ✓ |
| 15 | `AiStatusPhrases.tool(name, language, hasApp, appName)`, `StepWrite`, `StepQueued` | `AiStatusPhrases.kt:55, 73, 134` | ✓ ma il § 4.2 la chiama con gli argomenti fuori posto (N-2) |
| 16 | `FluidAssistantStatusRow(step, …)` | `aiui/chat/FluidAssistantStatusRow.kt:150` | ✓ |
| 17 | `FluidAssistantReasoning(steps, working, modifier, workMillis, headerModifier, …)` | `FluidAssistantStatusRow.kt:290` | ✓ |
| 18 | `FluidAssistantStatusAppIcon` (chiave di semantica per le prove) | `FluidAssistantStatusRow.kt:389` | ✓ |
| 19 | `FluidModelWords.name(provider, id, catalogue, strings)`, `traits(provider, ModelInfo, …)`, `cost(ModelInfo?, FluidModelQuota?, …)` | `aiui/settings/FluidModelWords.kt:51, 87, 99` | ✓ (N-3 per `cost`) |
| 20 | `FluidModelTip.shouldShow(choice, answers)`, `rotating(provider, chatModel)`, `FluidModelTipCard(rotating, onChoose, onDismiss, …)` | `aiui/chat/FluidModelTipCard.kt:34–59` | ✓ |
| 21 | `FluidAiStyleGuide(provider, catalogue, initial, onDone, onManual, …, inSheet)` | `aiui/settings/FluidAiStyleGuide.kt:64` | ✓ |
| 22 | `FluidFollowBottom`, `rememberFluidChatScroll`, `FluidChatScroll.follow` (var pubblica), `distanceToEnd` | `aiui/chat/FluidFollowBottom.kt:115–252` | ✓ |
| 23 | `FluidHapticEvent.FrequentTick / WaitTick` (continui), `ReplyReady`, `Error`, `Stop`, `ProviderSwitched`, `ActionConfirmed`, `Reject`, `ListenStart`, `ListenEnd`, `Confirm` | `engine-ui/…/haptics/FluidHaptics.kt:20–60` | ✓ |
| 24 | `FluidAssistantHapticTracker` (pubblico, `onState`, `onSpeaking`) | `aiui/overlay/FluidAssistantHaptics.kt:19–62` | ✓ (vedi R-9) |
| 25 | `FluidHapticsImpl(port, enabled, clock, strength)`, `HapticPort.powerSave`, `CONTINUOUS_MIN_GAP_MILLIS = 40`, niente lettura di `HAPTIC_FEEDBACK_ENABLED` | `AndroidFluidHaptics.kt:27, 75, 142–158, 297` | ✓ |
| 26 | `FluidHapticTrace`, `ProvideFluidHapticTrace`, `rememberFluidHaptics()` | `FluidHapticTrace.kt:36, 326`; `FluidHaptics.kt:179` | ✓ |
| 27 | `Modifier.glassSurface(state, tint, shape, …, role, …, sampleOnce, resampleIntervalMillis)` | `GlassMaterial.kt:1641–1670` | ✓ ma `state` non è nullo e `sampleOnce` è acceso di serie per `Content` (R-12) |
| 28 | il fumetto `22/22/22/6` reso a ogni altezza | `FluidGlassModel.kt:172–178`, `glass/field/GlassFieldPlan.kt:244–248` | ✓ |
| 29 | `onConfirm` dell'overlay con `ActionConfirmed`/`Reject` | `aiui/overlay/FluidAssistantOverlay.kt:375–378` | ✓ |
| 30 | `VIBRATE` nel manifest di `engine-ui` | `engine-ui/src/main/AndroidManifest.xml:11` (anche in `engine/` di PampAI); `app/src/main/AndroidManifest.xml:4` lo ricorda | ✓: niente permessi nuovi |

**File e righe di PampAI:** tutti quelli citati esistono e fanno quello che dice il brief (`ChatRoute.kt` 135–141, 167–171,
192–193, 210–256, 265, 305–315, 319–329, 334–388, 403, 407–435, 449, 452–543; `ChatTopBar.kt` 102, 123, 135–158;
`ChatMessages.kt` 129, 156, 186, 254–292, 380; `AnswerHeader.kt` 74–137; `AnswerBody.kt` 38–74; `RunSteps.kt` 111–112;
`ExactModelPicker.kt` 41–95; `AssistantTexts.kt` 23–42, 72–73, 101–102, 116–120; `AssistantNotifications.kt` 85–99,
139–152; `AssistantEngine.kt:129`; `ConversationsRepository.kt:218`; `PampaiSettingsStore.kt` 64–71, 139–158;
`AssistantSettingsViewModel.kt:160`; `PampaiRoot.kt` 157–168, 293–314, 387; `AssistFileChatRoute.kt` 98, 128–187,
297–310, 346–395; `ScriptedProvider.kt` 25–38; `ChatScreenshots.kt` 154, 204). Le 18 prove da tenere verdi esistono
tutte. Room è a v14 (`core-assistant/schemas/…/14.json`), `main` ha ancora l'engine **R35** (`5616b73`): giusto il
paletto «senza R36 su `main` la .6b1 non parte».

---

## Rilievi sul brief

### R-1 · **bloccante** · § 3.1 e § 9.2.3: il taglio netto su «Rigenera» non passa da `AriaArrival`

**Il punto.** Il brief dice che `exit = FluidTextExit.Cut` fa sì che la risposta rigenerata «sostituisca la vecchia», perché
«la versione nuova ha un altro `contentKey`» (`ChatMessages.kt:260`). La prova 9.2.3 chiede «nessun fotogramma con le due».

**Il problema.** Una risposta rigenerata è un **messaggio nuovo**, fratello del primo (`ChatViewModel.regenerate`,
`:883–915`, `Anchor.Regenerate`), nello **stesso item** della lista (`slotKey` per padre e ruolo, `VersionSwitcher.kt:121`).
Il cambio di versione lo disegna `MessageSlot` (`VersionSwitcher.kt:97–114`): un `AnimatedContent` sull'id del messaggio con
`fadeIn togetherWith fadeOut` (crossfade) e `SizeTransform`. Quindi la vecchia risposta e la nuova sono **due bolle
diverse** che si sfumano una sull'altra per tutto il crossfade; `exit = Cut` vale solo dentro la stessa
`FluidAssistantBubble`, quando il testo di una stessa identità cambia (`BubbleAnswer.identity`,
`FluidChatBubbles.kt:330–333`), e qui non entra mai in gioco. La prova 9.2.3 fallirebbe, e l'implementatore non ha nel
brief la strada per farla passare.

**La correzione.** Nel § 3.1 dire dove sta davvero il taglio: in `MessageSlot`, quando la versione nuova è quella **viva
che nasce** (la rigenerazione: il nuovo id ha lo stato vivo, o il testo vuoto e lo stato non `DONE`) la transizione è
`EnterTransition.None togetherWith ExitTransition.None` (taglio), mentre il passaggio con le frecce ‹ › resta col crossfade
di oggi. `exit = Cut` in `AriaArrival` resta, ma per il motivo giusto: copre il caso in cui la stessa bolla torna vuota
(la `LiveBubble` della chat nuova, R-2). Aggiungere al § 9.2.3 «le frecce ‹ › sfumano ancora» e mettere `VersionSwitcher.kt`
fra i file toccati (anche nel § 5.1 dell'aggiornamento del piano).

### R-2 · **bloccante** · §§ 2.1, 3.2, 4.1: la prima risposta di una chat nuova non passa da nessuno dei pezzi nuovi

**Il punto.** Il brief rifà la bolla della domanda (§ 2.1), il taglio del `[[` aperto (§ 3.2, in `responseText`) e la riga
della Perla col ragionamento (§ 4.1, in `AnswerHeader`). Sulla `FluidLiveBubble` dice solo che «il cambio di forma fra la
bolla viva e quella salvata si vede per un fotogramma».

**Il problema.** In una conversazione nuova, finché il messaggio non è su disco, la lista mostra `LiveBubble`
(`ChatRoute.kt:381–383` → `ChatMessages.kt:378–389` → `FluidLiveBubble`, `FluidChatBubbles.kt:579–610`). Lì:
- la domanda è la `FluidUserBubble` dell'engine, 18 dp opaca, **per tutta la prima risposta**, non per un fotogramma;
- il testo viene da `FluidAssistantTexts.bodyText(state)`, **non** da `responseText`: il `[[segue:Fai` aperto si vede;
- `FluidLiveBubble` **non ha lo slot `header`**: niente Perla, niente `FluidAssistantReasoning`, niente frasi di C3; c'è
  solo `status = FluidAssistantTexts.statusLine(…)` dell'engine.

È la prima domanda di ogni chat, cioè la cosa che Alessio vede di più. Le prove 9.2.4, 9.3.1 e 9.3.3, se fatte su una chat
nuova, falliscono; se fatte su una chat vecchia, passano e lasciano il difetto.

**La correzione.** Nel § 2 o nel § 4 una sezione «La chat nuova»: `LiveBubble` non usa più `FluidLiveBubble` ma gli stessi
pezzi dei messaggi salvati, `AriaUserBubble(FluidAssistantTexts.question(live))` + `FluidAssistantBubble(text =
AriaMarkdown(responseText(null, live)), header = { AnswerHeader(rememberAnswerHeader(live, null, provider)) }, contentKey =
"live", arrival = AriaArrival, …)`, con la stessa chiave d'item `"live"` (così `FluidChatScrollKeys` e il seguito non
cambiano). Le prove 9.2.4, 9.3.1, 9.3.3 e 9.5.3 si fanno **anche** su una chat nuova. La frase «si vede per un fotogramma»
resta solo per `FluidQueuedBubble`, dove è vera.

### R-3 · **importante** · § 7.2, § 9.5.1, § 10 passo 3: «uno ogni 80 ms» non dà «mai più di 12 al secondo»

**Il problema.** Con un tick ogni 80 ms, in una finestra di 1.000 ms ne cadono **13** (a 0, 80, …, 960 ms). La prova
9.5.1 («nessuna finestra di 1.000 ms con più di 12 `FrequentTick`») e il passo 3 del collaudo falliscono contro il
ticker scritto come chiede il brief.

**La correzione.** Il passo minimo a **84 ms** (12 tick in ogni finestra di un secondo: 0…924 ms, il tredicesimo a 1.008),
scritto come «al più 12 al secondo, cioè uno ogni 84 ms»; oppure tenere 80 ms e scrivere la prova sul passo («mai due tick
a meno di 80 ms») invece che sulla finestra. La prima tiene la decisione «12 al secondo» del piano finale (C10).

### R-4 · **importante** · § 6.3, § 9.4.5, § 10 passo 4: il riprovo da solo e il copione `limite` non si incontrano

**Il problema.** L'engine, quando non c'è un altro servizio, **aspetta da solo** fino a 60 s, due volte
(`FailoverPolicy.kt:78–79, 96–103`: `maxWaits = 2`, `maxWaitSec = 60`), mostrando `WaitingRateLimit`; fallisce con
`RATE_LIMITED` solo se l'attesa supera i 60 s o dopo due attese. Quindi:
- il copione `limite` del § 10 (un 429 con 20 s) dà **l'attesa dell'engine** («Groq è al limite: riprovo fra 20 s», con
  Stop e senza Annulla), **non** «… riprovo fra 20 s · Annulla» di PampAI: il passo 4 non vede mai il riprovo di PampAI;
- `ScriptedProvider` è senza stato (`ScriptedProvider.kt:101–114`: un copione, sempre lo stesso passo): un 429 fisso fa
  fallire anche ogni riprovo, quindi «la risposta dopo il riprovo» non arriva mai;
- in pratica il riprovo di PampAI scatta solo con attese **fra 61 e 90 s**, o dopo due attese dell'engine. Il § 0
  («riprovo fra 40 s · Annulla») descrive un caso che l'engine copre già da solo.

**La correzione.** Nel § 6.3 dirlo («sotto i 60 s aspetta l'engine; PampAI riprova le attese fra 61 e 90 s, e quelle
rimaste dopo le due attese dell'engine») e scegliere i numeri delle frasi di conseguenza. Il copione `limite` diventa
**con stato**: la prima chiamata dà 429 con `retry-after` di 75 s, la seconda la risposta (oppure un contatore di
chiamate scritto nel copione); un secondo copione `limite_breve` con 20 s mostra l'attesa dell'engine coi `WaitTick`. Le
prove 9.4.5 su `AutoRetryTest` costruiscono pure `Failed(RATE_LIMITED, retryAfterSec = 75)`, non 20.

### R-5 · **importante** · § 1.4: la strada consigliata per la tastiera ricompone la schermata a ogni fotogramma

**Il problema.** `Modifier.imePadding()` sul `modifier` di `FluidScreen` cambia l'altezza della schermata a ogni fotogramma
dell'animazione dell'IME. Il `modifier` va su un `BoxWithConstraints` (`FluidScreen.kt:1244`), che **ricompone il suo
contenuto a ogni cambio di vincoli**: con ogni probabilità tutta `FluidScreenLayout` si ricompone a ogni passo, cioè proprio
quello che il § 1.4 vuole evitare (e che la prova 9.1.6 conta). Inoltre il composer nell'`overlay` ha già il suo
`imePadding()`.

**La correzione.** Consigliare una strada che legge la tastiera nella fase di misura e non in composizione: un **ultimo item**
della lista `Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))` (meno la barra di sistema, che `FluidScreen`
conta già) e `extraBottomPadding` = solo l'altezza del composer. `FluidFollowBottom` insegue già il fondo che si allontana
«quando il composer o la tastiera si alzano» (`FluidFollowBottom.kt:224–227`). Tenere la prova 9.1.6 e scrivere che, se
`imePadding` sulla schermata viene scelto lo stesso, va misurato prima.

### R-6 · **importante** · § 1.3: la radice dei vetri si rompe senza una regola scritta

**Il problema.** Il brief elenca le tre garanzie della radice ma non dice come tenerle, e due si rompono da sole:
- `chatBackdrops.body` non lo registra più nessuno (il corpo lo registra `FluidScreen` nel suo `bodyBackdrop` interno,
  `FluidScreen.kt:1396`): `chatBackdrops.chrome` = canvas + corpo vuoto. Il cassetto (`PampaiRoot.kt:296`, `backdrop =
  chatBackdrops.chrome`) e `homeBackdrop` (`:159`) rifrangerebbero **solo il fondale**, senza i messaggi;
- con la chat registrata nel chrome, `rootBackdrop = chrome.activeBackdrop.value ?: homeBackdrop` (`:168`) diventa la sola
  chat: un menu aperto **sopra il cassetto** non rifrange più il cassetto (garanzia 2).

**La correzione.** Scrivere la regola: il cassetto rifrange `chrome.activeBackdrop` quando la home è davanti (la pila
canvas + corpo della `FluidScreen` della chat); `rootBackdrop` = la combinazione `activeBackdrop` + `drawerBackdrop` quando la
rotta corrente è `Routes.Home`, `activeBackdrop` sulle altre pagine. `ChatBackdrops` si riduce al solo `canvas`. Le tre
prove del § 9.1.7 restano, con il caso «menu sul cassetto» esplicito.

### R-7 · **importante** · § 6.1, § 9.4.1: per Gemini il `quotaId` non arriva a PampAI

**Il problema.** Il brief classifica il limite di Gemini dal `quotaId` (`…PerDay…`/`…PerMinute…`) letto in
`providerMessage`. Ma `providerMessage` è `AiErrorMapper.providerDetails` (`AiErrorMapper.kt:107–118`): codice o stato +
`error.message` + `metadata.raw`, accorciato a 300 caratteri. Il `quotaId` di Gemini sta in `error.details[].violations[]`,
che non viene letto; e Gemini mette un `retryDelay` di pochi secondi anche sul limite del giorno. Una prova scritta con un
`providerMessage` inventato che contiene `PerDay` passa, e il telefono sbaglia. Inoltre l'engine ha già
`AiError.RateLimited.freeModelCap` per il tetto giornaliero dei gratuiti di OpenRouter (`AiError.kt:79–80`,
`AiErrorMapper.kt:219–224`), che il brief non usa.

**La correzione.** Le prove 9.4.1 passano i **corpi** nella forma vera dei tre servizi da `AiErrorMapper.map(429, headers,
body)` (inventati nel contenuto), non stringhe già pronte. Groq: dal messaggio («requests per day (RPD)») va bene.
OpenRouter: `freeModelCap` prima delle parole chiave. Gemini: dire che oggi il tipo del limite non si sa; il ripiego è il
caso «senza indizi» (frase neutra, niente «per un minuto») e la richiesta va in **P-62** (aggiungere «il tipo del 429 di
Gemini dai `details`»), anche nel § 7 dell'aggiornamento del piano.

### R-8 · **importante** · § 3.1, § 9.2.3, § 10 passo 2: «mai più di mezzo secondo indietro» è proprio al limite

**Il problema.** `lagMillis = 300` + `maxSpreadMillis = 200` = 500 ms esatti; in più, mentre il testo arriva, l'ultima parola
a metà aspetta fino a `TailHoldMillis = 200` ms (`FluidTextMotion.kt:49`). Una prova «mai oltre 500 ms» fallisce per un
fotogramma o per la parola in coda.

**La correzione.** Scrivere la misura in modo che si possa passare: «ogni carattere comincia a comparire entro `lag +
spread` + un fotogramma, esclusa l'ultima parola a metà», oppure abbassare `lagMillis` a 250 ms (ancora abbastanza per il
Markdown, da confermare nel collaudo). Lo stesso numero nel § 7.2 per il ticker (che oggi ignora l'attesa della parola: va
bene, ma va scritto).

### R-9 · **importante** · § 7.1: il tracker dell'engine rivibra tornando nella chat

**Il problema.** `FluidAssistantHapticTracker` dice «una volta» **per istanza**; con `Failed` dà `Error` a **ogni** chiamata
(`FluidAssistantHaptics.kt:50`). E `state.live` resta `Done` (o `Failed`) finché non parte la domanda dopo (commento di
`AssistantMessage`, `ChatMessages.kt:206–210`). Un tracker nuovo, a ogni ritorno nella chat (dalle impostazioni, dopo una
rotazione o un ripristino), suona di nuovo `ReplyReady` o `Error` per una risposta vecchia.

**La correzione.** Il tracker vive nel `ChatViewModel` (o si ricorda, e **il primo stato visto al montaggio non suona**); si
chiama solo sugli stati che cambiano davvero. Una prova in 9.5.3: «tornare dalle impostazioni dopo una risposta finita o
fallita non vibra».

### R-10 · **importante** · § 7.1: `ActionConfirmed` solo dal foglio della conferma non è «un'azione fatta»

**Il problema.** Il piano finale (C10) dà `ActionConfirmed` a «un'azione fatta (sveglia, promemoria)». Il brief lo suona
solo al «Sì» nel foglio della conferma. Le azioni che partono senza foglio (le «azioni fidate», che con DC-20 si cambiano
pure dalla chat) restano mute.

**La correzione.** `ActionConfirmed` anche quando una risposta riceve una ricevuta nuova di un'azione di scrittura riuscita
(`Message.receipts` / `ToolOutcome`), salvo se il «Sì» del foglio l'ha già suonato per quella stessa azione. Una prova in
9.5.3.

### R-11 · **importante** · § 10 e § 11: due prove d'uscita del piano finale diventano facoltative

**Il problema.** Il piano finale (§ 3, .6b1) chiede «nessun tick con l'aptica di sistema spenta» e la risposta lunga «su un
emulatore con la CPU limitata». Il brief le rende facoltative («solo se il copione lo permette», «se il lock è libero»).
Inoltre la misura principale delle vibrazioni è `dumpsys vibrator_manager`, il cui storico è corto e su Android recenti può
raggruppare le vibrazioni vicine dello stesso tipo: per contare 12 al secondo può non bastare.

**La correzione.** Decidere e scrivere: (a) l'aptica di sistema spenta entra nel copione della finestra, con il valore
salvato e rimesso alla fine (è un'impostazione del Tab condiviso: serve il sì di chi dà la finestra), oppure la sua
mancanza è un'eccezione accettata, scritta nel § 11; (b) l'emulatore con due core è obbligatorio (si aspetta il lucchetto)
o è un'eccezione accettata; (c) la misura principale è il registro di PampAI (`FluidHapticTrace` scritto nel logcat
solo nelle build `diProva`, con l'ora di ogni evento e l'esito), e `dumpsys vibrator_manager` è il controllo incrociato:
prima del collaudo provare una volta cosa stampa sul Tab S9.

### R-12 · **importante** · § 2.1: il vetro della domanda sopra l'aurora che si muove

**Il problema.** `glassSurface` con `role = GlassRole.Content` ha `sampleOnce` acceso di serie, pensato per un fondale fermo
(`GlassMaterial.kt` alla firma, KDoc di `sampleOnce`). Il fondale della chat ha l'aurora **proprio mentre Aria lavora**:
le bolle mostrerebbero un'aurora ferma; con `sampleOnce = false` invece ogni bolla visibile ricampiona a ogni fotogramma a
120 Hz. Lo stesso vale per `FluidModelTipCard` (`glass = true` di serie).

**La correzione.** Scrivere la scelta: `sampleOnce = false` con `resampleIntervalMillis = ChatGlassResampleMillis` quando
l'aurora c'è (come il composer e la barra di oggi, `ChatRoute.kt:403, 433`), e 0 / `sampleOnce` a riposo; le bolle
entrano nella misura dei fotogrammi del § 10 passo 2 con l'aurora accesa. Anche: `state` di `glassSurface` non è nullo,
quindi il ramo «senza canvas» è un `if`, non un argomento.

### R-13 · **importante** · intestazione e § 11: il pacchetto è grande, senza un ordine né una linea di taglio

**Il problema.** La `.6b1` pesa 2¼ pacchetti ma è un brief solo: pagina e radice dei vetri, bolle, testo che arriva, stato e
ragionamento, modello e consiglio, errori con riprovo e notifica, aptica con l'interruttore, «Dalle app», tre copioni, un
collaudo lungo. Senza un ordine, un intoppo su `FluidScreen` (le prove 9.1 sono le più incerte: nessuno ha mai messo
`FluidFollowBottom` dentro `FluidScreen`) blocca tutto il resto.

**La correzione.** Un ordine di consegna con i commit verdi a ogni tappa: (1) `AriaFailures`, notifica e riprovo (puri,
indipendenti); (2) aptica e interruttore; (3) bolle, testo e stato (anche sulla chat nuova, R-2); (4) la pagina su
`FluidScreen` e la radice; (5) modello e consiglio; (6) «Dalle app»; (7) collaudo. E una linea di taglio scritta: se il
tempo non basta, (5) e (6) passano a una consegna «.6b1-bis» col suo collaudo breve, senza toccare `.6b2`.

---

## Note sul brief

- **N-1 · § 8.** `FluidRevealingText` vuole `color` (non ha valore di serie, `FluidTextReveal.kt:216–220`): aggiungere
  `color = MaterialTheme.colorScheme.onSurface` all'esempio.
- **N-2 · § 4.2.** `AiStatusPhrases.tool(trace.name, hasApp, appName)` mette `hasApp` al posto di `language` (la firma è
  `tool(name, language, hasApp, appName)`): scriverla con gli argomenti per nome, e il passo con `phrase.step(pacchetto)`
  come fa l'engine (`AssistantStateStatusStep.kt:43`). Nel § 8 lo stesso per `StepWrite`.
- **N-3 · § 5.1.** `FluidModelWords.cost` vuole un `FluidModelQuota` (da `FluidModelWords.quota(FluidAiSettingsState, …)`)
  e `traits` un `ModelInfo`: dire da dove li prende il foglio «Scegli modello» (il catalogo di `state.catalogues`; la quota
  può restare nulla, e allora `cost` dice solo il prezzo).
- **N-4 · § 4.1.** Passare la lingua a `toAiStatusStep` in modo esplicito (`PampaiLanguage.TAG`): di serie legge
  `FluidLanguage.current`, che in app è italiana per `PampaiLanguage.applyDefault`, ma in una prova Robolectric su un
  telefono inglese può non esserlo. `ItalianOnEnglishPhoneTest` lo copre se si aggiunge un caso di stato.
- **N-5 · § 7.3.** «Niente tick per carattere con Riduci movimento» non viene né da DC-1 né dal piano finale: è una scelta
  ragionevole, ma è dell'orchestratore. Marcarla [O], scriverla nel report e dirla ad Alessio (è anche nel § 5.1
  dell'aggiornamento del piano come se fosse decisa).
- **N-6 · § 1.5.** `drawWithContent` sul `modifier` di `FluidScreen` nasconde per uno o due fotogrammi anche l'`overlay`, cioè
  il composer, all'apertura di una chat: va bene, ma va scritto fra le cose da guardare nel collaudo.
- **N-7 · § 8.** Dove va `FluidAssistantStatusRow` in «Dalle app»: oggi la riga «Aria sta rispondendo…» sta nell'`overlay`
  sopra il campo (`AssistFileChatRoute.kt:151–158`). Dire se resta lì o scende nella lista; e da cosa nascono `ReplyReady`
  ed `Error` (il passaggio di `state.busy` a falso con l'esito del turno), perché lì non c'è un `AssistantState`.
- **N-8 · § 5.2.** `FluidAiStyleGuide` ha anche `onManual`: dire cosa fa (aprire «Modelli» nelle impostazioni). Il «Va bene»
  del § 5.2 è l'`onDone` della scelta guidata, non un tasto della card (la card ha «Scegli» e «No, grazie», e tutti e due la
  tolgono per sempre, `FluidModelTipCard.kt:52–55`).
- **N-9 · § 12.** `brief-comune.md` dice «niente push»; il brief chiede `git push -u origin …` (serve dalla VM Cloud).
  Scriverlo come eccezione voluta, perché vince il brief solo se lo dice.
- **N-10 · § 2.2 e § 4.1.** Con la matita sotto la bolla, P-63 chiede ancora «`leading` allineato in basso»: quando arriva,
  la matita resta in `below`. E nella riga di stato ci saranno due segni accanto (la Perla piccola e l'icona o il glifo di
  `FluidAssistantReasoning`): guardarlo nel collaudo visivo.
- **N-11 · intestazione.** I ripieghi sono realistici e non creano lavoro da buttare: `AriaUserBubble` ha lo stesso
  contratto di `FluidUserBubble` e si toglie con P-63; «Dalle app» in testo semplice è già oggi così (promessa 6) e passa
  alla bolla con P-43 in `.6b2`; il `[[` aperto è un taglio di poche righe che P-60 non tocca. Nessun pezzo di `.6b2`,
  `.6b3` o `.6c` dentro, e nessun pezzo del piano finale per la `.6b1` lasciato fuori (salvo R-11).

---

## Rilievi sull'aggiornamento del piano

### R-14 · **importante** · § 5.1 (.6b1) e § 7: riportare le correzioni del brief

Le correzioni di R-1 (il taglio in `MessageSlot`: `VersionSwitcher.kt` fra i file), R-3 (12 al secondo = 84 ms) e R-7 (il
tipo del 429 di Gemini dentro **P-62**, la cui riga oggi dice solo «.9, .6b1») vanno anche nel testo da incollare, così
piano e brief dicono la stessa cosa. Se R-11 si chiude con un'eccezione, la prova d'uscita della .6b1 nel piano la scrive
(oggi omette, come il brief, «con l'aptica di sistema spenta» e «l'emulatore con la CPU limitata» del piano finale).

### R-15 · **importante** · § 5.3 e § 5.4 (.5): la tabella dei «sì per modello» non ha un padrone sicuro

**Il problema.** La proposta (§ 3.3) mette la tabella «dei sì per modello» al servizio di **due** sottofasi: P-35 § 6 (H4,
la tastiera, cioè la .27b) e P-36 § 6 (G2, «Non chiedere più» di Notes, cioè la .5). L'aggiornamento la mette solo nella
Room della .27a, e la regola «la prima fra .5 e .27a crea l'indice dei risultati e lo stato delle chiavi» non la nomina. Ma
nell'onda 4 la .5 viene **prima** della .27a, e le serve. Con PA-14 (una sottofase alla volta cambia lo schema) è il tipo di
buco che fa nascere due migrazioni della stessa tabella.

**La correzione.** Nella regola del § 5.3: «la prima fra .5 e .27a che parte crea l'indice dei risultati (P-31a), lo stato
delle chiavi (P-31c) **e la tabella dei sì per modello**»; nella .5 togliere «se non la porta già la .27a» o renderlo
simmetrico.

### Note sull'aggiornamento

- **N-12 · § 5.1 (.6b3).** «via la bolla provvisoria della .6b1» va scritto «con P-63»: senza P-63 la bolla di PampAI
  resta e prende la compattazione nello slot `below` (come dice lo stesso punto due righe sopra).
- **N-13 · § 4 (.25).** La dipendenza dalla .27b è nuova rispetto al piano finale (che diceva solo R37: P-33, P-35). È
  giustificata per le immagini **trovate** (i client di Brave, Openverse e della galleria nascono nella .27), ma la
  **creazione** (B9) chiede solo P-33: scrivere le due dipendenze separate, così un ritardo di F12.gallery.7 non ferma
  anche le immagini create.
- **N-14 · § 5.1 (.6b1).** «L'interruttore in Impostazioni» contraddice in apparenza il piano finale («in Impostazioni lo
  mostra la .9»), ma è coerente col suo «Cosa non entra» («si accendono e si spengono da Impostazioni finché non arriva la
  .20b»). La scelta del brief va bene; una mezza riga nel § 13 «Cosa è cambiato» evita la domanda.
- **N-15 · § 3.3.** DC-6 nel testo di Alessio dice «R37»: l'aggiornamento scrive «R38» per coerenza con `STATO.md`, ed è
  giusto; basta un «(la R37 della decisione è oggi la R38)» nella riga di DC-6 della tabella.

**Coerenza con le decisioni:** nessuna decisione di Alessio contraddetta o inventata nell'aggiornamento. DC-1…DC-4 sono
dove le mette il piano finale (aptica in .6b1; domanda in cima, Markdown e compattazione in .6b3; suggerimenti in .6b3 con
P-46; niente «Pensa di più» in .6c; niente pollici in .6b2 e .15). DC-18, DC-20 e DC-21 sono riportati come decisi e non
come le domande del piano finale. L'ordine (onde 3 → 7) e le dipendenze dall'engine seguono il § 5 del piano finale, con
la fase in corso diventata R38 a corsie (`STATO.md`) e il suo lato PampAI nella .27; le migrazioni seguono la proposta
§ 3.3 (aggiunte, `AutoMigration`, `defaultValue`, copia di backup). Il conto dei pacchetti torna (40–44 + 32 + 4½ ≈
77–81). L'unica regola nuova senza fonte è quella di N-5 («non con Riduci movimento»).

---

## Riepilogo

| # | Gravità | Dove | In una riga |
|---|---|---|---|
| R-1 | bloccante | brief § 3.1, § 9.2.3 | «Rigenera» crea un messaggio nuovo e `MessageSlot` fa il crossfade: il taglio va lì, non in `AriaArrival` |
| R-2 | bloccante | brief §§ 2.1, 3.2, 4.1 | la prima risposta di una chat nuova passa da `FluidLiveBubble`: niente bolla nuova, niente Perla e passi, `[[` visibile |
| R-3 | importante | brief § 7.2, § 9.5.1 | un tick ogni 80 ms fa 13 tick in un secondo: 84 ms |
| R-4 | importante | brief § 6.3, § 10 | sotto i 60 s aspetta l'engine; il copione `limite` deve avere stato e 61–90 s |
| R-5 | importante | brief § 1.4 | `imePadding` sulla schermata ricompone a ogni fotogramma: la tastiera in un ultimo item misurato |
| R-6 | importante | brief § 1.3 | cassetto e menu sul cassetto perdono la rifrazione giusta: scrivere la regola di `PampaiRoot` |
| R-7 | importante | brief § 6.1, § 9.4.1 | il `quotaId` di Gemini non arriva a PampAI; usare `freeModelCap` per OpenRouter; Gemini in P-62 |
| R-8 | importante | brief § 3.1, § 9.2.3 | 300 + 200 ms + attesa della parola: «mai oltre 500 ms» va riscritto o il ritardo abbassato |
| R-9 | importante | brief § 7.1 | il tracker rivibra `ReplyReady`/`Error` tornando nella chat |
| R-10 | importante | brief § 7.1 | `ActionConfirmed` anche per le azioni fatte senza foglio |
| R-11 | importante | brief § 10, § 11 | aptica di sistema spenta ed emulatore limitato facoltativi; `dumpsys` da affiancare al registro |
| R-12 | importante | brief § 2.1 | il vetro `Content` campiona una volta sola: con l'aurora serve il ricampionamento a intervalli |
| R-13 | importante | brief intestazione | pacchetto grande: un ordine di consegna e una linea di taglio |
| R-14 | importante | piano § 5.1, § 7 | riportare nel piano R-1, R-3, R-7 (e R-11) |
| R-15 | importante | piano § 5.3, § 5.4 | la tabella dei «sì per modello» serve anche alla .5, che viene prima della .27a |
