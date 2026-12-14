# Report · F12.pampai.6b3 — La domanda e lo scorrimento (tappe 1–4, sulla R36)

- **Ramo:** `f12/6b3-domanda-scorrimento`, worktree `D:\t3-worktrees\pampai\f12-6b3`, build `D:/pampai-build/f12-6b3`.
  Base `5e16433` (il brief corretto). Niente push.
- **Engine:** R36 `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981` (`engine/ENGINE_VERSION` = `4.0.0-dev`), non toccato.
- **In breve:** le tappe 1–4 sono fatte, una per commit, sulla R36. **La tappa 5 si ferma qui**: l'anteprima della R38 non
  è nel worktree (§ 9). Le tappe 6–8 partono con un turno nuovo, dopo che l'orchestratore installa l'anteprima.
- **Le risposte dell'engine** alle domande E-1…E-10 (`D:\pampai-build\engine-anteprima\risposte-6b3.md`, verificate sulla R38
  `cf4862a0`) sono arrivate durante il turno: cosa cambiano per le tappe 1–4 è nei §§ 3.3 e 4; per le tappe 6–8 al § 10.

## 1. I commit

| Commit | Tappa | Cosa copre |
|---|---|---|
| `51be565` | 1 · Le note aperte | la riga della provenienza (TalkBack, N-1, N-2, la partenza cancellata), «Leggi» su una fermata (nota 6), la matita (nota 17), N-T2 al PC |
| `a3e9319` | 2 · La pagina vuota e la larghezza | C6 (quattro suggerimenti, «Riprendi l'ultima chat»), O3 (600 dp), D8 (il respiro dei suggerimenti che vanno a capo) |
| `1686845` | 3 · I suggerimenti spenti | `FollowUpPolicy`, la riga del prompt, i seguiti nella colonna dei chip, la chiave `follow_up_suggestions`, l'interruttore nascosto, E-6 |
| `c6c9af0` | 4 · L'ordine sotto la risposta e i copioni | testo → ricevute → azioni → al più una card → la fila dei chip; i copioni `seguiti`, `seguiti_lettura`, `lento` |
| (questo) | report | `docs/piano-4.0/F6b3-report.md` |

## 2. I file toccati

**`feature-assistant`** (`F/` = `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`):
- `F/chat/ChatRoute.kt` — `originSpoken` senza il titolo, `ChatOriginRow` nodo unico col segno nel testo, `ChatEmptyPage`,
  `resumeTarget`, `ChatReadingWidth` (600 dp) per la lista e per il campo;
- `F/chat/ChatMessages.kt` — la riga sotto la domanda spostata di 15 dp (`BELOW_OUTDENT`), `EmptyGreeting` coi quattro
  suggerimenti e `suggestionCapsule` (D8), l'ordine sotto la risposta, la bolla con `chips = emptyList()`;
- `F/chat/ChatViewModel.kt` — `readAloud` col testo di «Copia», `lastChatId`, `connectedDomains`;
- `F/chat/AnswerChipRow.kt` (nuovo) — `AnswerChipRow`, `AnswerCard`, la card «N cambi · Vedi» col suo foglio;
- `F/settings/AssistantSettingsItems.kt`, `AssistantSettingsViewModel.kt`, `SettingsDirectory.kt` — l'interruttore e le parole
  della ricerca, nascosti finché `FollowUpPolicy.AVAILABLE` è falso.

**`core-assistant`** (`C/` = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`):
- `C/chat/Greetings.kt` — `general`, `APP_SUGGESTIONS`, `fromApps`, `emptyPage`, `EmptySuggestion`, «Ancora in piedi?»;
  `suggestions` non c'è più;
- `C/chat/FollowUps.kt` (nuovo) — `FollowUpPolicy`;
- `C/prompt/PromptBuilder.kt` — `PromptContext.followUps`, `FOLLOW_UPS_LINE`;
- `C/runtime/AssistantEngine.kt` — in funzioni sue: `readsExternal(…)` (la formula di `hasExternalReads`) e `followUpsBefore(…)`;
  una riga in più nei due `PromptContext` (la domanda e l'anello);
- `C/db/ConversationsRepository.kt` — `Message.followUps`, `complete(…, followUps)`, `toModel` e `pathExchanges` (via
  `actionChips` / `followUpChips`);
- `C/settings/PampaiSettingsStore.kt` — `followUps`, `setFollowUps`, la chiave `follow_up_suggestions` (`Keys` e `toSettings`
  diventano `internal` per la prova).

**`app`:** `app/src/diProva/…/prova/ScriptedProvider.kt` — i copioni `seguiti`, `seguiti_lettura`, `lento`.

**Prove** (nuove o estese): `NewChatFromHereTest`, `ReadAloudTest`, `ChatBubblesTest`, `ChatPageTest`, `LargeTextFixesTest`,
`EmptyPageTest` (nuova), `ReadingWidthTest` (nuova), `AnswerOrderTest` (nuova), `FollowUpSettingsTest` (nuova), `GreetingsTest`,
`FollowUpsTest` (nuova), `PromptBuilderTest` (con `src/test/resources/prompt/sistema-base-{TEXT,VOICE}.txt`, il prompt di
sistema della base salvato com'era), `FollowUpsEngineTest` (nuova), `FollowUpsStoreTest` (nuova),
`ConversationsTreeRepositoryTest`, `CopioneSeguitiTest` (nuova).

**Non toccati:** `engine/`, `engine.properties`, `piano.md`, `STATO.md`, il manifest, lo schema (`git diff 5e16433..HEAD --
core-assistant/schemas` è vuoto: **Room resta alla v15**), il campo (`ChatComposer`, `AssistantComposer`, `ComposerPopover`,
`PlusMenu`, `ContextRing`), la navigazione. `AskInput(strictToolExecution = true)` resta nei due `AskInput` di
`AssistantEngine` (non li ho toccati). Nessun permesso né provider nuovo. I nomi delle prove nuove sono al più di 39 caratteri.

## 3. Le scelte, tappa per tappa

### 3.1 Tappa 1 — le note aperte (§ 7)

- **Il titolo letto due volte** (nota 5 della verifica 4): `originSpoken(temporary, fork)` non prende più il titolo:
  «Continuata da «‹nome›»», «Temporanea», «Temporanea, continuata da «‹nome›»».
- **La partenza cancellata** si dice: la frase finisce con «La chat di partenza è stata cancellata.» (la costante
  `ORIGIN_DELETED`, la stessa del segno della barra, `branchButtonLabel`). *Da guardare in E1:* con la partenza cancellata la
  riga e il segno della barra dicono la stessa frase; il segno è spento, quindi TalkBack lo legge come «disattivato».
- **N-1, un nodo solo:** `clearAndSetSemantics` sulla riga, messo **prima** di `fluidPressable` nella catena (che non ha
  un'etichetta del tocco): la frase come descrizione, `heading`, e solo se si tocca `Role.Button` con
  `onClick(label = "Apri la chat di partenza")`. Il tag della prova sta prima ancora, se no si perde.
- **N-2:** il segno (ramo o occhio) è un `InlineTextContent` davanti alla prima parola (largo 1,7 em, alto 1,2 em: 14 dp di
  segno e i 6 dp di prima al testo di serie), quindi va a capo col testo e cresce col testo grande.
- **Nota 6 della verifica 3:** `readAloud` passa `AriaCopy.of(message)`.
- **Nota 17, la matita:** tutta la riga di `below` (le frecce e la matita) va verso la fine di (48 − 18) / 2 = 15 dp con
  `Modifier.offset`, che si specchia da solo in RTL. Il disegno dell'ultima icona finisce al bordo della bolla; il bersaglio
  resta di 48 dp e sporge 15 dp nel margine della pagina (24 dp). La bolla, nella prova, è il nodo che porta le azioni
  personalizzate (§ 1.1), non un tag sul `modifier`.
- **N-T2:** al PC, con una risposta di oltre 10.000 caratteri (tre volte una come `lungo`), il campo, «+» e il microfono ci
  sono nell'albero unito, come nodi loro, non nascosti, sullo schermo e col loro tocco. **Quindi non è la semantica di
  PampAI**: è probabile un limite dell'albero di `agent-device`. Resta da guardare con TalkBack vero (E1).
- **D8** l'ho fatto nella tappa 2, coi quattro suggerimenti nuovi.

### 3.2 Tappa 2 — la pagina vuota (§ 4) e la larghezza (§ 6)

- **I quattro suggerimenti:** `Greetings.emptyPage(band, domains, hasLastChat)` dà i due generali della fascia (la tabella
  del brief), quello dell'app (il primo dominio collegato nell'ordine `meteo`, `cv`, `bus`, `mail`, `fy`, `notes`, `archive`;
  senza app «Che tempo fa oggi?») e `EmptySuggestion.ResumeLast`. L'ora si sceglie una volta per apertura.
- **«Riprendi l'ultima chat»:** `ChatViewModel.lastChatId` è il massimo per `updatedAtMillis` del flusso che c'è già
  (`observeConversations()`), non il primo della lista (le fissate stanno prima). È uno `StateFlow` con
  `WhileSubscribed(5_000)`, **raccolto solo dentro l'item della pagina vuota** (`ChatEmptyPage`): finché la chat ha messaggi
  non si osserva niente. `resumeTarget(last, open, temporary)` lo toglie se l'ultima è quella aperta o se si è in una
  temporanea. Il tocco chiama `viewModel.open(id)`. I domini vengono da `registryHolder.catalog` (`rawSets[*].catalog.domain`).
- **La pagina vera con la lista vuota non si monta in Robolectric** con la regola v1 (lo diceva già `ChatPageTest`, e l'engine
  spiega perché in E-9): le prove montano l'item (`ChatEmptyPage`) col `ChatViewModel` vero sopra l'archivio finto, e una
  prova sul sorgente controlla che la pagina lo usi. Con la regola v2 (E-9) si potrà montare la pagina intera.
- **O3 (Q-2 A):** `FluidScreen(contentMaxWidth = ChatReadingWidth)` con `ChatReadingWidth = 600.dp`, e il campo
  `.fluidReadingWidth(ChatReadingWidth)`. A 1280 × 800 dp la risposta parte a 340 dp ed è larga al più 600 dp; il riquadro del
  campo è la stessa colonna di 600 dp, e la capsula sta dentro coi 12 dp di margine che ha anche sul telefono (quindi 576 dp,
  da 352 a 928). A 411 dp niente cambia (testo da 24 dp, campo da 12 dp). *Se si vuole la capsula larga esattamente quanto il
  testo*, basta `.fluidReadingWidth(ChatReadingWidth + 24.dp)`: non l'ho fatto perché il brief dice `ChatReadingWidth`.
- **D8, trovato e corretto.** Il brief pensava D8 già chiuso. Le catture al 200 % (320 dp, densità 560, e 360 dp xxhdpi)
  mostrano invece che **un suggerimento che va a capo ha la capsula alta quanto il testo**: le righe toccano il bordo sopra e
  sotto (il testo è intero, non tagliato). Con i suggerimenti nuovi capita a «Aiutami a scrivere un messaggio» e «Cosa ho
  ascoltato di più questa settimana?». La causa è nell'engine: `fluidCapsuleLabelPadding` dà il margine verticale solo per
  una riga (`vertical = 0`, `UIF/FluidCapsuleLabel.kt:103–130`, chiamato da `UIF/FluidGlassControls.kt:1403–1408`). La
  correzione è di PampAI: `suggestionCapsule` legge l'altezza del testo dalle misure intrinseche del tasto (le stesse che il
  tasto usa per i suoi margini) e, se va a capo, chiede 20 dp in più; su una riga resta la regola della `.6b1` (la riga più
  20 dp). Rosso prima: `LargeTextRoundTwoTest.suggestionsBreatheAtDoubleText` cadeva con «0,0 dp sopra e sotto»; dopo, verde.
  Nota per l'engine al § 11.
- **«Ancora sveglio?»** diventa «Ancora in piedi? Dimmi pure.».

### 3.3 Tappa 3 — i suggerimenti, spenti (§§ 3.1–3.4, 3.7)

- **`FollowUpPolicy`** (`C/chat/FollowUps.kt`), Kotlin puro:
  - `beforeTurn(enabled, surface, mode, available = AVAILABLE)`: **solo** i fatti stabili; la firma non prende altro (una
    prova lo controlla per riflessione);
  - `afterTurn(before, TurnFacts)`: blocco, letture esterne, allegati, condivisione non confermata, altra app, turno privato,
    risposta finita (`done`);
  - `clean(followUps, question, appNames)`: solo `segue` con un testo, rifilato; al più 60 caratteri (contati per code point);
    niente `CONTROL`, `FORMAT`, separatori di riga; niente `://`, `www.`, `@`, domini; niente `[[`/`]]`; niente nomi d'app come
    parole intere senza maiuscole e accenti (le etichette delle app collegate più `PROPER_APP_NAMES`, i nomi propri della
    tabella di `apri_app`; una prova controlla che siano tutti in `Device.KNOWN`); niente doppioni né la domanda; al più tre;
    **almeno due**, se no nessuno.
- **La riga del prompt** è il testo del brief, uguale (con gli accenti: il resto del prompt di sistema scrive gli apostrofi,
  «c'e'», «piu'»; se si preferisce lo stesso stile, cambia solo `FOLLOW_UPS_LINE`). Sta subito dopo la riga dei chip, solo con
  `followUps`, `TEXT` e `APP`.
- **In `AssistantEngine`** la riga dipende da `followUpsBefore(surface, mode)`, nella domanda (`prepareAsk`) e nell'anello
  (`estimateContext`), con lo stesso valore. Scelta: `followUpsBefore` comincia con `FollowUpPolicy.AVAILABLE &&`, quindi sulla
  R36 **non legge nemmeno l'impostazione** (l'anello prima non leggeva le impostazioni di PampAI). `AskInput.followUps` non c'è
  nella R36: entra nella tappa 8.
- **I seguiti nella colonna dei chip** (Room v15): `toModel` mette i `segue` in `Message.followUps` e gli altri in
  `Message.chips`; `complete(…, followUps)` scrive `chips + followUps` nello stesso JSON; `pathExchanges` non mette i `segue`
  fra i chip dello scambio.
- **La chiave:** `follow_up_suggestions`, assente = acceso; `setFollowUps(true)` **toglie** la chiave (torna al valore di
  serie, come `setTypingHaptics(Auto)`), `setFollowUps(false)` scrive `false`. `suggestions_seen` non cambia.
- **L'interruttore e le parole della ricerca** (`FollowUpsToggle`, `settingsLinks(…, followUpsAvailable)`) si vedono solo con
  `AVAILABLE`; le prove passano la disponibilità come parametro per controllare anche il caso acceso.
- **E-6 (risposta dell'engine):** `AriaChips.accepts` (`C/prompt/AriaChips.kt:16–20`) è già l'elenco esplicito dei tipi di
  PampAI, mai `{ true }`. `FollowUpsTest.segueIsNeverAnActionChip` lo fissa: `segue` non passa, `apri` sì, e ogni
  `chipFilter` di `AssistantEngine` è `AriaChips.accepts(chip)`.

### 3.4 Tappa 4 — l'ordine sotto la risposta (§ 5) e i copioni (§ 10.1)

- **L'ordine** dentro lo slot `actions` della bolla della R36: l'ancora di «Rigenera» per TalkBack (alta zero) → le ricevute →
  la riga d'errore → la riga delle azioni (animata come prima) → al più una card → la fila dei chip. Testo, riga d'esito e
  riga del servizio restano dove li mette l'engine, prima di `actions`.
- **Al più una card** (`AnswerCard`): un ricordo com'era, o il consiglio del modello se non ci sono ricordi (il consiglio
  quindi non compare mai insieme a una card dei ricordi, nemmeno con l'ancora del consiglio di prima); con **due o più**
  ricordi una card sola «N cambi · Vedi», «· N da confermare» se ce n'è che aspetta il sì (`AiMemoryNotice.asking`). «Vedi»
  apre un `FluidGlassSheet` (la presentazione `Sheet` di `FluidGlassModalPortal`) con le card intere e i loro tasti.
- **La fila dei chip** (`AnswerChipRow`): `FluidChip` come nella R36 (10 dp sopra, 8 dp fra i chip, a capo), al più quattro,
  in fondo alla colonna di `actions`, quindi compare con la dissolvenza di `settled` come prima. La bolla riceve
  `chips = emptyList()`. `LiveBubble` tiene i chip nella bolla (dura un fotogramma).
- **E-4 (risposta dell'engine) e la tappa 8:** nella R38 lo slot `below` sta **prima** di `actions` (header, status,
  confirmation, testo, esito, chip, riga del servizio, `below`, `actions`) e c'è solo con `settled && !streaming`. Messa in
  `below`, la fila dei chip (e dei suggerimenti) finirebbe **sopra** la riga delle azioni, contro l'ordine del § 5. **Quindi
  nella tappa 8 la fila resta in fondo alla colonna di `actions`**, come qui (la strada «se no» del § 3.6). Se l'orchestratore
  vuole lo slot dell'engine, serve uno slot **dopo** `actions` (nota per l'engine al § 11).
- **N-T3** non cambia: la riga che si apre sotto il campo fa ancora scorrere fino a sé; card e chip sotto possono restare
  sotto il campo, come dice il brief.
- **I copioni** (`ScriptedProvider`, niente link): `seguiti` (il testo del § 10.1, `FOLLOW_UPS_TEXT`), `seguiti_lettura`
  (prima lo strumento `app_collegate` se è offerto, poi il testo di `seguiti`), `lento` (il testo di `lungo`, 12 caratteri
  ogni 60 ms, circa 20 s). Sulla R36, dal filtro dei chip di PampAI, `seguiti` dà solo «Apri Meteo» (prova in
  `CopioneSeguitiTest`).

### 3.5 Le domande del § 13

Chiuse da Alessio il 13/12, tutte A: **Q-1 A** (entra nella tappa 6), **Q-2 A** (600 dp per la risposta e il campo, fatto
nella tappa 2), **Q-3 A** (entra nella tappa 8).

## 4. Le prove aggiunte (e il rosso prima)

| Prova | Cosa controlla | Rosso prima |
|---|---|---|
| `NewChatFromHereTest.originRowShowsAboveTheFirstMessage`, `originRowSaysTemporary`, `originRowTemporaryBranch` (aggiornate) | le frasi senza il titolo; un nodo solo (una descrizione, nessun testo, nessun figlio nell'albero unito), `heading`, `Role.Button` e «Apri la chat di partenza» | mutazione 9 (§ 5) |
| `NewChatFromHereTest.originRowSaysOriginWasDeleted` | la partenza cancellata nella frase, niente tocco né ruolo | mutazione 9 |
| `NewChatFromHereTest.originMarkWrapsWithTheText` | al 200 % su 320 dp il centro del segno sta nella prima riga del testo (grafica nativa) | per costruzione: prima il segno era un figlio della `Row`, fuori dal testo |
| `ReadAloudTest.stoppedAnswerReadsWithoutMarkers` | una fermata con `[[segue:Fa` in coda: alla voce va il testo senza «segue»; una riuscita com'è | mutazione 10 |
| `ChatBubblesTest.pencilDrawingEndsAtBubbleEdge` | l'icona finisce entro 2 dp dal bordo della bolla (trovata dalle azioni), bersaglio di 48 dp, RTL specchiato | per costruzione: prima stava 15 dp dentro |
| `ChatPageTest.longAnswerKeepsComposerReachable` | N-T2: campo, «+» e microfono nell'albero unito con una risposta di oltre 10.000 caratteri | — (verde anche prima: è la risposta a N-T2) |
| `ChatPageTest.barHasMenuNewAndTemporaryEye` (aggiornata) | «Temporanea» ora è la descrizione della riga | — |
| `GreetingsTest` (tre nuove) | i quattro suggerimenti per fascia, l'ordine dei domini, nessuna frase con «sveglio» | — |
| `EmptyPageTest` (otto) | quattro suggerimenti; «Riprendi» apre la più recente (7) e non la fissata più vecchia (5); non c'è senza chat, in una temporanea, se l'ultima è aperta; niente «Luca» né titoli; D8 a 320 dp e densità 560: testo intero e almeno 8 dp sopra e sotto anche su più righe; la pagina usa `ChatEmptyPage` | D8: `LargeTextRoundTwoTest.suggestionsBreatheAtDoubleText` rossa (0,0 dp) prima di `suggestionCapsule` |
| `ReadingWidthTest` (due) | O3 a 1280 × 800 dp; niente cambia a 411 dp | — |
| `FollowUpsTest` (nove) | ogni riga della tabella del § 3.1 nel suo momento, la firma di `beforeTurn`, il filtro (lunghezza, invisibili, indirizzi, marcatori, nomi d'app, doppioni, al più tre, almeno due), `PROPER_APP_NAMES` dentro `Device.KNOWN`, E-6 | mutazioni 3, 4, 13 |
| `PromptBuilderTest` (quattro nuove) | spenta = prompt della base byte per byte (TEXT e VOICE); la riga solo scrivendo nella chat, dopo i chip; sotto i 1.300 gettoni; ferma con allegato, blocco, ricordi, titolo | mutazione 3 |
| `FollowUpsEngineTest.samePromptWithAttachmentAndShare` | sul motore vero: domanda semplice, con allegato, condivisa non confermata, semplice → un solo prompt di sistema; sulla R36 la riga non c'è | — |
| `FollowUpsStoreTest` | la chiave, assente = acceso, spento si salva, `suggestions_seen` non cambia | — |
| `ConversationsTreeRepositoryTest.followUpsApartFromActionChips` | `chipsJson` scritto a mano con `apri` e due `segue`; `complete(…, followUps)`; la storia per il modello | — |
| `FollowUpSettingsTest` (tre) | riga e parole nascoste sulla R36, visibili con la disponibilità passata come parametro, il tocco | — |
| `AnswerOrderTest` (cinque) | l'ordine sullo schermo e nell'albero di TalkBack; «Vedi» e il foglio con Ricorda e Annulla; una card sola o il consiglio; i chip fuori dalla bolla | — |
| `CopioneSeguitiTest` (quattro) | i tre copioni, `seguiti` sulla R36 dà solo «Apri Meteo» | — |

## 5. Le mutazioni della `.6b3-a` (§ 9.9: 3, 4, 9, 10, 13)

Applicate tutte insieme su `c6c9af0` (ognuna colpisce prove diverse), lotto `pampai-6b3-mutazioni-a`, poi tolte
(`git status` pulito).

| # | Mutazione | Prove cadute |
|---|---|---|
| 3 (a) | `beforeTurn` ignora `available` passato come parametro | `FollowUpsTest.beforeTurnOneRowAtATime` («non ancora disponibile») |
| 3 (b) | la riga del prompt sempre accesa (scrivendo nella chat) | `PromptBuilderTest.suggerimenti spenti, prompt della base` |
| 4 | il filtro dei nomi d'app spento | `FollowUpsTest.cleanDropsAppNamesKeepsWords` («Apri Fluidify» resta) |
| 9 | `originSpoken` di nuovo col titolo | `NewChatFromHereTest.originRowShowsAboveTheFirstMessage`, `originRowSaysOriginWasDeleted`, `originRowSaysTemporary`, `originRowTemporaryBranch` |
| 10 | `readAloud` con `message.text` | `ReadAloudTest.stoppedAnswerReadsWithoutMarkers` (alla voce arriva `[[segue:Fa`) |
| 13 | la soglia di due tolta | `FollowUpsTest.cleanNeedsAtLeastTwo` (resta «Solo questo») |

Le mutazioni 1, 2, 5, 6, 7, 8, 11, 12 aspettano la R38 (tappe 6–8).

## 6. I numeri

- **Il prompt di sistema** (`HistoryCompactor.estimateTokens`, le sette app della prova): TEXT **1.106** gettoni senza la riga,
  **1.176** con la riga; VOICE **1.113** (la riga non c'è a voce). Sotto il tetto di 1.300.
- **La colonna di lettura:** 600 dp; a 1280 dp parte a 340 dp; la capsula del campo 576 dp (352–928 dp).
- **D8:** al 200 % su 320 dp con densità 560, le capsule dei suggerimenti su due e tre righe passano da 0 a 10 dp di margine
  sopra e sotto.
- **La guardia del dex** e la suite: § 7.

## 7. La suite completa

Sul commit `c6c9af0` (le tappe 1–4), lotto `pampai-6b3-suite-finale` da `gradle-slots`, `--max-workers=2`, `--rerun` su ogni
task di prova, `--continue`:

`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun
:app:assembleDebug :app:assembleProva :app:lintVitalProva` (la guardia `verificaMetodiDex*` gira dentro `assemble*`).

| Modulo | File XML | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|---:|
| core-assistant | 147 | 1.152 | **1** | 0 | 0 |
| feature-assistant | 91 | 627 | 0 | 0 | 0 |
| app | 18 | 138 | 0 | 0 | 0 |
| **Totale** | **256** | **1.917** | **1** | 0 | 0 |

- **La caduta:** `MemoryClassificationIntegrationTest.actualEngineNeverPublishesPrivateDoneBeforeDeferredSqliteCommitSucceeds`,
  «Foreign Key Constraints cannot be enabled or disabled while there are transactions in progress»
  (`MemoryClassificationIntegrationTest.kt:289`). La prova accende le chiavi esterne di SQLite subito dopo aver creato la
  conversazione: se un lavoro in sottofondo tiene ancora una transazione, cade. È la stessa caduta della suite della tappa 2,
  quando la `.6b3` aveva toccato solo `Greetings`; la memoria e la ricerca non sono toccate da nessuna tappa. **Rilancio una
  volta** di tutta la suite di `core-assistant` da sola (lotto `pampai-6b3-core-rilancio`): **1.152 prove, 0 fallite, 0 errori,
  0 saltate**. Le altre due prove instabili note (`ResearchSchedulerTest`, `FromAppsSearchUiTest.showAllBringsBackWholePage`)
  non sono cadute.
- **Quindi, con il rilancio: 1.917 prove, 0 fallite, 0 errori, 0 saltate.** Gli XML della suite (prima del rilancio) sono
  copiati in `D:\pampai-build\f12-6b3\xml-suite-finale\core`.
- `:app:assembleDebug`, `:app:assembleProva` (con `:app:compileProvaKotlin` e la minificazione R8) e `:app:lintVitalProva`:
  **riusciti**.
- **La guardia dei metodi del dex, verde:**
  - `debug`: il metodo più grande 28.949 unità (`org.bouncycastle…FPREngine.<clinit>`, soglia 60.000); il più grande di
    PampAI **11.280** unità (`ResearchRunner.runTranche`, soglia 20.000), come nella `.6b2`;
  - `prova`: il più grande 11.016 (`AiOrchestrator.askInternal`); il più grande di PampAI **6.328** (`ResearchRunner.runTranche`).
  Il codice nuovo di `AssistantEngine` (`readsExternal`, `followUpsBefore`) è in funzioni sue: nessuna fase di `answerTurn`
  cresce.
- Le suite delle singole tappe: tappa 1, `:feature-assistant` 609 prove, 0 fallite; tappa 2, `:core-assistant` 1.135 (1 caduta,
  la stessa prova instabile, verde al rilancio da sola: 11 su 11) e `:feature-assistant` 619, 0 fallite; tappa 3,
  `:core-assistant` 1.152 e `:feature-assistant` 622, 0 fallite; tappa 4, la suite completa qui sopra.

## 8. Gli APK

Costruiti dalla suite finale sul commit **`c6c9af0`** (il report dopo è solo un documento), copiati in
`D:\pampai-build\f12-6b3\consegna\`:

| File | Variante | SHA-256 |
|---|---|---|
| `app-debug-c6c9af0.apk` (127.223.691 byte) | `debug`, `dev.pampa.pampai.debug` 1.4.0, codice 11 | `5c990b290d436fc05314ab52487354e66a7fd3bd30df6ef13d2a79743d2fd1ea` |
| `app-prova-c6c9af0.apk` (19.391.894 byte) | `prova` (R8), `dev.pampa.pampai.debug` 1.4.0-prova, codice 11 | `780e5f2cbe5dea0e2763837c0cb8e36885f4e27e7dce5d3a31fab10f64f00131` |

- Firmati e verificati con `apksigner verify` (schema v3, un firmatario); le due varianti hanno lo stesso certificato (la
  firma di `local.properties`, non stampata).
- `versionCode` 11, uguale a quello della `.6b2`; Room v15 uguale: nessuna migrazione.
- **I copioni per il collaudo** ci sono già: `seguiti`, `seguiti_lettura`, `lento` (§ 3.4), più quelli di prima. La domanda
  lunga del § 10.1 non è nel codice (si scrive con `agent-device`).

## 9. La tappa 5

- **L'anteprima della R38 non c'è nel worktree:** `git -C engine rev-parse HEAD` = `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981`,
  `engine/ENGINE_VERSION` = `4.0.0-dev`, e la riga «Stato dell'engine» del riquadro del brief è ancora vuota.
- **Mi fermo qui**, come chiede il riquadro: non ho installato niente nell'engine, non ho ricontrollato firme della R38 (non ci
  sono i file), non ho lanciato la suite sull'anteprima.
- **Linea di taglio:** le tappe 1–4 stanno in piedi da sole sulla R36 (i suggerimenti sono spenti e invisibili). Se
  l'orchestratore vuole la **`.6b3-a`** su `main`, il ramo è pronto per il collaudo breve (E1 solo la riga della provenienza, E2
  solo la pagina vuota e la riga a capo, E8 se si può, T1, T6 e T7 del Tab). `main` è andato avanti di due commit di soli
  documenti (`80a9546`, `150c663`) dopo la base.

## 10. Le risposte dell'engine (E-1…E-10) e cosa cambia per le tappe 6–8

Le risposte sono verificate sulla R38 `cf4862a0`; l'anteprima arriverà col delta **C-6b3** (dal messaggio dell'orchestratore).
Qui solo cosa cambia nel brief; le correzioni al brief le fa l'orchestratore.

| Punto | Risposta, in breve | Cosa cambia nel brief |
|---|---|---|
| E-1 | `revealTurn` aspetta una chiave che arriva dopo; nella R38 senza tetto, con C-6b3 un tetto e `cancelReveal()`; la chiave va salvata (Long o String) | § 2.3: niente effetto da 600 ms di PampAI, `revealTurn` subito in `onStarted`. Se l'invio fallisce prima di Room, `cancelReveal()` (o `jumpToEndAndFollow()`). Le chiavi `turn-…` sono String: vanno bene |
| E-2 | nella R38 lo spazio libero del turno non conta gli item dopo (la domanda esce di vista con l'item della tastiera); C-6b3 lo corregge | § 2.6: si tiene la tastiera come item e le domande in coda dopo il turno; `questionOnTopWithKeyboard` resta la prova, ma il ripiego «la tastiera nel padding» non serve più |
| E-3 | `fluidChatTurn` su ogni turno va bene; item prima del turno sì; dopo no nella R38, sì con C-6b3 | § 2.2: un `fluidChatTurn` per ogni turno, la riga della provenienza e il saluto prima; nessun `contentType` |
| E-4 | `below` sta **prima** di `actions`, solo con `settled && !streaming`; C-6b3 gli dà la dissolvenza e 8 dp | § 3.6 e § 5: la fila dei chip e dei suggerimenti **resta in fondo alla colonna di `actions`** (tappa 4). `below` non si usa per loro |
| E-5 | con `followUps > 0` i `segue` passano prima di `accept`; un `[[segue:]]` a metà testo si toglie ma non conta | § 3.5: `AriaChips.accepts` **non** accetta `segue` (la prova § 9.8.1 lo conferma comunque) |
| E-6 | con `followUps = 0` e il filtro `{ true }` un `segue` diventava chip d'azione; C-6b3 lo impedisce sempre | nessun cambio: la pulizia del § 3.5 (via i `segue` da chip e testo) resta come sicurezza; il filtro esplicito c'è già (§ 3.3) |
| E-7 | `neutralColors()` era quasi uguale al fondo nel tema chiaro; C-6b3 lo fa uguale al nostro grigio; **P-83**: la codina come opzione della bolla, anche senza vetro, con un tag stabile della superficie | § 1.2 e § 11.2: **l'eccezione della codina cade**; `AriaQuestion.colors()` può restare esplicito o passare al valore di serie (decide l'orchestratore; la prova sui pixel vale uguale); § 1.1: le prove trovano la bolla dal tag dell'engine |
| E-8 | lo stato compatta/aperta lo salva la bolla per `messageKey` (rotazione e morte del processo); C-6b3 aggiunge `expanded`/`onExpandedChange` e l'etichetta del tocco «Mostra tutto»/«Mostra meno», e il testo intero leggibile da TalkBack | § 1.3 e § 9.6.2–3: niente `rememberSaveable` di PampAI; da guardare: le chiavi `"live"` e `"coda-$index"` si ripetono fra conversazioni diverse, quindi lo stato di una chat nuova potrebbe ritrovare quello di prima (vedi § 12) |
| E-9 | con la regola v2 (`androidx.compose.ui.test.junit4.v2.createComposeRule`) `FluidFollowBottom` dentro `FluidScreen` si pilota; C-6b3 aspetta un fotogramma anche per la v1 | § 2.6 e § 9.7: la strada «la pagina si pilota» (le prove sulla pagina vera); anche la pagina vuota e le prove della tappa 2 potrebbero passare alla pagina vera |
| E-10 | P-67 copre le due crescite in `FluidScreen` (prova dell'engine verde nelle tre varianti) | § 2.5: è probabile che il recupero di `ChatFollow` si tolga; decidono comunque le due prove della crescita col recupero spento |

## 11. Note per l'engine nate qui (il numero P-… lo dà l'orchestratore)

- **Il tasto di vetro con l'etichetta che va a capo non ha margine verticale** (D8): `UIF/FluidCapsuleLabel.kt:103–130`
  (`fluidCapsuleLabelPadding`, `vertical = 0`), chiamato da `UIF/FluidGlassControls.kt:1403–1408`. Su una riga la capsula è
  alta almeno quanto la taglia; su due o tre righe è alta quanto il testo e le righe toccano il bordo. Anche l'etichetta su più
  righe resta allineata all'inizio dentro la capsula. PampAI lo ripara da fuori con le misure intrinseche
  (`ChatMessages.kt`, `suggestionCapsule`); la richiesta: il margine verticale della taglia anche quando l'etichetta va a capo.
- **Uno slot dopo `actions` in `FluidAssistantBubble`** (E-4): per la fila dei chip e dei suggerimenti in fondo, nell'ordine
  del piano § .6. Oggi PampAI la mette in fondo alla colonna di `actions`, e va bene; lo slot servirebbe solo se si vuole la
  dissolvenza e la spaziatura dell'engine.
- **La codina come opzione della bolla e il tag stabile della superficie:** già presi dall'engine come **P-83** (C-6b3).
- **La fascia «Torna all'inizio» che prende il primo fuoco di TalkBack** (`UIF/FluidLabels.kt:54`,
  `UIF/FluidCollapsingHeader.kt:186–219`): resta come nel brief.
- **I due movimenti istantanei** (§ 2.5): da guardare nella tappa 7 sull'anteprima.

## 12. Punti aperti

- **Tappe 5–8** dopo l'installazione dell'anteprima (C-6b3), con le correzioni del brief del § 10.
- **`MemoryClassificationIntegrationTest.actualEngineNeverPublishesPrivateDoneBeforeDeferredSqliteCommitSucceeds` è
  instabile:** è caduta **due volte su quattro** suite di `core-assistant` (tappa 2 e suite finale), sempre con «Foreign Key
  Constraints cannot be enabled or disabled while there are transactions in progress» (`MemoryClassificationIntegrationTest.kt:289`),
  ed è passata nella suite della tappa 3, da sola (11 su 11) e nel rilancio della suite intera. Le due cadute sono arrivate
  quando `core-assistant` girava insieme agli altri moduli. Nessuna tappa tocca la memoria o la ricerca, e la prima caduta è
  con la sola tappa 2 (`Greetings`). Non è fra le due note del brief: la segnalo perché qualcuno la renda stabile (per
  esempio aspettando i lavori in sottofondo della conversazione prima di `setForeignKeyConstraintsEnabled`).
- **E-8, le chiavi della bolla:** `messageKey = "live"` e `"coda-$index"` sono le stesse in ogni conversazione; se la bolla
  salva lo stato per chiave, una domanda viva compatta aperta in una chat potrebbe ritrovarsi aperta nella chat nuova. Nella
  tappa 6 si può mettere l'id della conversazione nella chiave.
- **Da guardare nel collaudo:** con la partenza cancellata TalkBack sente la stessa frase dalla riga e dal segno della barra
  (E1); la capsula del campo larga 576 dp dentro la colonna di 600 dp sul Tab (T7); D8 con le capsule su più righe (E2).
- **Per l'orchestratore:** il § 5 del piano (C5 non slitta: la `.6b3` la chiude con P-46 nella tappa 8); il § .6 del piano
  (l'ordine sotto la risposta come applicato qui; «al più quattro» letto come la fila unica, chip d'azione prima); la riga di
  `STATO.md` sulla chiave nuova `follow_up_suggestions`; lo stile della riga del prompt (accenti o apostrofi, § 3.3).
- **I ripieghi rimasti**, che toglie la sottofase dell'adozione della R38 (o la tappa indicata): la riga della provenienza
  `ChatOriginRow` (P-82), «Seleziona testo» (P-43), `AriaChips.repair` e la protezione del codice in linea (P-60),
  `AriaUserBubble` (P-63, tappa 6), il recupero di `ChatFollow` (P-67, tappa 7), il «+» (`.6c`).

## 13. Cosa non ho verificato, risorse

- Niente emulatore né dispositivi (il collaudo lo fa partire l'orchestratore). Niente chiavi vere: solo il servizio finto e i
  copioni. `local.properties` non l'ho letto né stampato.
- La pagina vuota intera non è montata in Robolectric (regola v1, § 3.2).
- Le build sono passate tutte da `gradle-slots`, con `--max-workers=2`, una alla volta; nessuna build è rimasta accesa.

## 14. Verifica 1 sulle tappe 1–4 e correzioni (`DC-1`…`DC-4`)

- **Verbale:** `docs/piano-4.0/revisioni/F6b3-verifica1-neon.md` (Gemini 4 Neon `xhigh` su `9270b50`): **0 bloccanti**, **4 da correggere** (`DC-1`…`DC-4`), 9 note; confermato anche che l'instabilità sporadica di `MemoryClassificationIntegrationTest` è preesistente (avviene alla riga 289 prima di qualunque percorso delle tappe 1–4).
- **Correzioni applicate nel commit successivo:**
  - **DC-1:** `MemoryChangesCard` (`AnswerChipRow.kt`) chiude il `FluidGlassSheet` (`open = false`) prima di chiamare `onOpen()`, coperto in `AnswerOrderTest.seeOpensTheSheetWithBothCards`.
  - **DC-2:** `MemoryChangesCard` dichiara `.semantics(mergeDescendants = true) {}` sulla `FluidCard` (come `ModelTip`) e `contentDescription = "$MEMORY_CHANGES_OPEN, $label"` sul pulsante «Vedi», verificato sull'albero semantico unito in `AnswerOrderTest.belowAnswerTheOrderIsFixed`.
  - **DC-3:** `suggestionCapsule` (`ChatMessages.kt`) usa `TextMeasurer` (con `maxOf` su `minIntrinsicHeight` sopra i 48 dp) per garantire 10 dp di respiro sopra e sotto anche quando un suggerimento va su 2 righe a testo 100 %–115 %, coperto da `EmptyPageTest.suggestionsBreatheAtNormalTwoLines` (`w320dp`, `1.0×`).
  - **DC-4:** `EmptyPageTest.noMemoriesNorTitlesOnEmptyPage` popola un ricordo reale (`"L'utente si chiama Luca"`) in `observeMemories()`, `listAiMemories()` e `list()`.
  - **Note chiuse (`N-1`, `N-7`, `N-8`):** valore iniziale sincrono di `ChatViewModel.connectedDomains`, singola decodifica `decodeChips(chipsJson).partition` in `ConversationsRepository.toModel`, `Regex` hoisted in `FollowUpPolicy`, accento su `"a metà frase"` in `ScriptedProvider` / `CopioneSeguitiTest`.
- **Prove mirate `--rerun`** (`pampai-6b3-dc1-dc4-check`, `gradle-slots`, exit 0 in 323 s): **51 / 51 verdi** (`FollowUpsTest` 10, `ConversationsTreeRepositoryTest` 16, `AnswerOrderTest` 5, `EmptyPageTest` 9, `LargeTextFixesTest` 5, `LargeTextRoundTwoTest` 2, `CopioneSeguitiTest` 4; 0 fallite, 0 errori, 0 saltate). Gli APK in `D:\pampai-build\f12-6b3\consegna\` restano quelli di `c6c9af0`; prima di un eventuale collaudo su dispositivo senza passare dalla tappa 5 andranno ricostruiti su questa testa.

## 15. Tappa 5 — Passaggio all'anteprima R38 + C-6b3 (`35bafadd`)

Base di lavoro della tappa 5b: `HEAD` `b666a88` sul ramo `f12/6b3-domanda-scorrimento`, con `engine/` al commit locale `35bafaddc529c5329f5ecae57abae5e5f8b503af` (`HEAD^{tree}` `9301b4a2e3d4d805476e1be4cc495eb5ac6fd37e`, `git -C engine status` pulito). Nessuna modifica a `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, `STATO.md`, `core-assistant/schemas/` (Room resta v15) o permessi/provider del manifest; `AskInput(strictToolExecution = true)` è rimasto intatto (`AssistantEngine.kt:907`, `:1732` e `AssistExecutor.kt:391`).

### 15.1 Firme verificate nei sorgenti dell'anteprima (`35bafadd`) e differenze per le tappe 6–8

| API / Simbolo | File e righe in `engine/` (`35bafadd`) | Firma reale e comportamento verificato | Note / differenze rispetto a `F6b3-brief.md` e `risposte-6b3.md` per le tappe 6–8 |
|---|---|---|---|
| `FluidBubbleCollapse`, `FluidBubbleColors`, `FluidBubbleDefaults` | `engine-ai-ui/.../aiui/chat/FluidQuestion.kt:76–114` | `FluidBubbleCollapse(lines = 6, characters = 400, previewLines = 3)`; `TailShape` (`ContinuousCornerShape` `Group` × 3 + `bottomEnd = 6.dp`, specchiato in RTL); `SurfaceTestTag = "FluidBubbleSurface"` (applicato sulla `Column` interna della superficie a `:243`, **non** sul contenitore esterno `:274`); `NeutralTint = 0.095f`; `neutralColors()` calcola `onSurface.copy(alpha = NeutralTint).compositeOver(background)` su `onSurface` (`:111–113`). | **Differenza (tappa 6):** `neutralColors()` compone su `background` (chiaro `#DBDBE2`, contrasto 1,21), mentre `AriaUserBubble.kt:53` e `F6b3-brief.md:216` usavano `surfaceContainerLowest`. Usare `FluidBubbleDefaults.neutralColors()` (come indicato nel riquadro dell'orchestratore) e tenerne conto nelle prove cromatiche. |
| `bubbleTail`, `questionSurface`, `UserQuestion` | `engine-ai-ui/.../aiui/chat/FluidQuestion.kt:121–285` | `bubbleTail(tint)` disegna con `drawWithCache { onDrawBehind { drawPath(tail, tint) } }` prima del fondo/vetro **senza clip** (`:121–146`). `UserQuestion` ha `expanded: Boolean? = null`, `onExpandedChange: ((Boolean) -> Unit)? = null`, `tail: Boolean = false` (`:168–170`), `rememberSaveable(messageKey ?: text)` (`:186`), `Column` interna per superficie (`padding(horizontal = 16.dp, vertical = 12.dp)`, `animateContentSize(FluidMotion.snappy())` se `canToggle && !reduced`, `:244–247`) e `below` nella `Column` esterna (`:274–283`), `leading` allineato `Alignment.Bottom` (`:277`). TalkBack: `onClick(label)` + `contentDescription = compact.full` quando chiusa (`:231–234`), `stateDescription = state` + `CustomAccessibilityAction(label)` (`:238–242`). | **Differenze (tappa 6):** (1) le etichette «Mostra tutto»/«Mostra meno»/«Compatta»/«Espansa» **non** stanno in `FluidChatStrings` (`aiui/strings/FluidChatStrings.kt:16–56`), bensì in `stringResource(R.string.fluid_question_{show,hide,open,closed})` (`:226–227`, `values-it/fluid_bubble.xml`): diversamente da `F6b3-brief.md` § 1.1/1.3, le prove della tappa 6 devono leggere le risorse italiane o `R.string.fluid_question_*`, non `AriaChatStrings`; (2) padding verticale `12.dp` (vs `9.dp` in `AriaUserBubble.kt:69`). |
| `FluidUserBubble`, `FluidQueuedBubble`, `FluidLiveBubble` | `engine-ai-ui/.../aiui/chat/FluidChatBubbles.kt:145–170, 218–257, 741–805` | Tutti espongono `expanded: Boolean? = null`, `onExpandedChange: ((Boolean) -> Unit)? = null`, `tail: Boolean = false` (con overload `@Deprecated(HIDDEN)` per compatibilità binaria). In `FluidQueuedBubble` (`:239–242`), `legacy` diventa `false` appena `tail || markdown || glass || collapse != null || shape != Card || colors != default`: quindi niente `graphicsLayer(alpha = 0.6f)` né clip con la nostra bolla neutra con codina. `FluidLiveBubble` (`:771–774`) usa `Column(Arrangement.spacedBy(20.dp))` e passa `links = links && markdownOptions.links`. | Conforme al contratto C-6b3. In tappa 6 ricordare E-8 (`messageKey` con `conversationId` per `live` e `coda-$index`). |
| `FluidAssistantBubble` | `engine-ai-ui/.../aiui/chat/FluidChatBubbles.kt:413–545` | `below: (@Composable () -> Unit)? = null` (`:443`). Ordine interno (`:459–533`): `header` → `status` → `confirmation` → testo/Markdown → `lines` → `chips` → `switchLine` → **`below`** (`AnimatedVisibility(settled && !streaming)` + `Spacer(8.dp)`, `:512–523`) → **`actions`** (`AnimatedVisibility(settled)`, `:524–532`). | Conferma E-4 per la tappa 8: `below` sta **prima** di `actions`, quindi la fila unica di chip/seguiti resta in coda sotto `actions`. |
| `FluidChatScroll`, `FluidFollowBottom`, `fluidChatTurn` | `engine-ai-ui/.../aiui/chat/FluidFollowBottom.kt:125–488, 567–625, 811–864` | `var positioned` (`:126`), `val following: State<Boolean>` (`:130`), `var follow: Boolean` (`:131`), `val awaitingTurn: State<Boolean>` (`:270`), `revealTurn(anchorKey)` / `revealTurn(anchorKey, timeoutMillis)` (`:292–299`), `RevealTurnTimeoutMillis = 5_000L` (`:355`), `cancelReveal()` (`:320–324`), `jumpToEndAndFollow()` (`:334`). `LazyListScope.fluidChatTurn(scroll, key, content)` (`:446–462`) imposta `item(key = key, contentType = anchor)` (nessun parametro `contentType` pubblico: usato internamente per identità oggetto a `:811–812`). Gli item successivi al turno ancorato sono misurati da `LazyListLayoutInfo.trailingAfter(key)` (`:479–488`, inclusi gli spazi) e sottratti da `roomBefore(anchor, anchor.trailing)` (`:466–471`). `Saver` (`:360–407`) salva `anchor?.key?.takeIf { canBeSaved(it) }`. | **Nota (tappa 7):** `distanceToEnd()` (`:855–864`) misura fino in fondo all'ultimo item (`last`) della `LazyColumn` (quindi se `KEYBOARD_ITEM_KEY` o bolle in coda seguono il turno ancorato, misura al fondo del segnaposto dopo lo spazio `roomBefore`, non al testo breve del turno). |
| `ChipParser`, `AskInput`, `AskResult`, `Done`, `Exchange`, `fluidAssistantMarkdownOptions` | `engine-ai/.../orchestrator/ChipParser.kt:46–63, 164, 207–238, 461–468`; `AiOrchestrator.kt:81, 233, 242`; `AssistantState.kt:132`; `Conversation.kt:44`; `engine-ai-ui/.../markdown/FluidAssistantMarkdown.kt:27–33` | `FOLLOW_UP_ID = "segue"`, `FOLLOW_UP_MAX_CHARS = 60`, `KnownTypes = {apri, url, conversazione, luogo, impostazioni, promemoria, segue}`, `ValuelessTypes = {promemoria}`. `effectiveTypes(types, followUps)` restituisce sempre `types + FOLLOW_UP_ID` (`:164`), anche con `followUps = 0`. `parse(..., followUps = 0, outsideCode = true, types = KnownTypes)` non passa mai `segue` ad `accept` e con `followUps = 0` lo toglie dal testo senza esporlo; `extract` delega a `parse(..., followUps = 0)`. `AskInput.followUps: Int = 0`, `AskInput.chipTypes: Set<String> = KnownTypes`; `AskResult`/`Done`/`Exchange.followUps: List<AnswerChip> = emptyList()`. `fluidAssistantMarkdownOptions(chipTypes, followUps)` e `AskInput<*>.markdownOptions()`. | Conforme a C-6b3: in tappa 8 `AskInput.followUps` e `fluidAssistantMarkdownOptions` sono pronti all'uso. |

### 15.2 Errori di compilazione e cadute di test riscontrati *prima* degli adattamenti

1. **Prima compilazione sull'anteprima intatta** (`pampai-6b3-tappa5b-baseline`, `gradle-slots`): `:core-assistant:compileDebugKotlin` è fallito per i **`when` esaustivi su `ProviderId.MISTRAL`** (breaking R38 **P-37**): 11 errori complessivi su 4 file:
   - `core-assistant/.../assist/dictation/PampaiAssistTranscriber.kt:347, 360` (`providerLanguage`, `formatsFor`);
   - `core-assistant/.../runtime/ContextMeter.kt:232, 320` (`historyBudget`, `AttachmentTokens.image`);
   - `feature-assistant/.../theme/AriaBrands.kt:37` (`ProviderId.brand`);
   - `app/src/debug/.../debug/FaultWire.kt:86, 129, 171, 219, 285, 326` (tutti e 6 i `when` di simulazione guasti).
2. **Prima suite completa dopo i soli 4 fix di compilazione `MISTRAL`** (`pampai-6b3-tappa5b-suite1` + `pampai-6b3-5b-core-baseline`, `--rerun --continue`): tutti e 3 i moduli e i sorgenti di test compilano. Risultati prima degli adattamenti ai test/codice:
   - **`:app:testDebugUnitTest`** (138 prove, **1 fallita**):
     - `CopioneTest.kt:205` (`il ricevitore - la chiave finta solo se non ce n'e' nessuna, e via allo spegnimento`): stringa di stato attesa senza `, mistral assente`, perché `CopioneReceiver` (`app/src/diProva/.../prova/CopioneReceiver.kt:135, 137, 155, 194, 197`) itera `ProviderId.entries`.
   - **`:feature-assistant:testDebugUnitTest`** (628 prove, **8 fallite**):
     - `AriaMarkdownTest.kt:129` (`codeMatchesTheEngineParser`): fallisce su ```` ```js`x`\nm[[1]]\n```\n\nPoi `q`. ```` (`expected:<[x]> but was:<[q]>`), perché R38 `FluidMarkdownParser.fenceOpen` (`FluidMarkdownParser.kt:446`) non apre un recinto di apici se la riga di apertura contiene altri apici inversi (CommonMark), mentre `MarkdownCode.segments` (`MarkdownCode.kt:62–67`) lo apriva ancora;
     - `ChatFollowTest.kt:136, 175, 264` (**5 fallite**: `growthWithKeyboardSlotReachesEnd`, `debugLogTellsWhoScrolled`, `engineStopKeepsPosition`, `userStopKeepsPosition`, `userStopAfterGrowthStays`): con R38 **P-45/P-67** l'engine insegue già la crescita durante la discesa (il recupero `"torna in fondo da distanza=..."` di `ChatFollow` non serve più a `:136` e `:264`) e `stopScroll(MutatePriority.UserInput)` spegne `scroll.follow` mantenendo `before == after` (`FluidFollowBottom.kt:720`, `:175`);
     - `AriaDrawerTabletTest.kt:221, 322` (**2 fallite fuori `.6b3`**: `newChatAlignsWithDrawerRows` `20.0 vs 12.0`, `newChatEdgeBandsAnswerTaps` `24.0 vs 16.0`): regressione reale da R38 **P-55** (vedi § 15.4).
   - **`:core-assistant:testDebugUnitTest`** (1152 prove, **20 fallite** nel giro non bloccato; **blocco infinito / deadlock** in `FreeOnlyTest.kt:283` quando la reflection pescava l'overload a 6 parametri):
     - `AssistExecutorTest.kt:485` (`emptySinkUsesCleanFinalAnswer`): `[[chip:apri]]` resta nel testo perché R38 **P-60** ripulisce solo `ChipParser.KnownTypes` (`"chip"` non è un tipo noto);
     - `AriaChipsTest.kt:29, 37, 62, 89` (**3 fallite**: `codeKeepsItsDoubleBrackets`, `chipOnlyInsideCodeIsDropped`, `cleanMatchesTheEngineChipParser`): le asserzioni verificavano il vecchio difetto di R36 (che `ChipParser.extract` rompesse il codice o estraesse chip nel codice o togliesse `[[x]]` sconosciuti);
     - `FreeOnlyTest.kt:120–143` (**14 fallite** non deterministiche in `Net`, oppure blocco infinito a `:283`): R38 aggiunge un secondo overload `internal` a 7 parametri di `AiHttp.postJson(ByteArray, ..., onErrorBody)` (`AiHttp.kt:96`) accanto a quello a 6 parametri (`AiHttp.kt:88`). `declaredMethods.firstOrNull` pescava un overload a caso causando `IllegalArgumentException: wrong number of arguments` su 14/15 prove oppure mancato stub di `OpenRouterProvider.transcribe` (`C2 :333`) + deadlock infinito su `:283`;
     - `AssistProvidersTest.kt:133, 153` (**2 fallite fuori `.6b3`**) e `FreeOnlyTest.kt:283, 365, 427` (**3 fallite fuori `.6b3`**): regressioni reali da R38 **P-37** (vedi § 15.4).

### 15.3 Adattamenti minimi applicati (nessun ripiego `.6b1`/`.6b2` rimosso)

Sono stati modificati **solo 10 file** (5 di codice applicativo/debug + 5 di test):
1. **Rami `ProviderId.MISTRAL` nei `when` esaustivi (P-37):**
   - `core-assistant/.../assist/dictation/PampaiAssistTranscriber.kt:348, 364` (`MISTRAL` con `GROQ, OPENROUTER` per lingua ISO-639-1 a 2 lettere e `OPENROUTER_FORMATS`);
   - `core-assistant/.../runtime/ContextMeter.kt:234, 322` (`historyBudget = 60_000`, `AttachmentTokens.image = openAiStyle`);
   - `feature-assistant/.../theme/AriaBrands.kt:41` (`ProviderId.MISTRAL -> AriaBrand.Mistral`, già presente a `:28`);
   - `app/src/debug/.../debug/FaultWire.kt:95, 158, 198, 271, 309, 344` (`MISTRAL` sui 6 scenari di guasto).
2. **Allineamento di `MarkdownCode.segments` alla regola CommonMark di R38 (1 riga):**
   - `core-assistant/.../chat/MarkdownCode.kt:64–65`: non apre un recinto di apici se la riga di apertura contiene altri apici inversi, rispecchiando `FluidMarkdownParser.fenceOpen:446`. Il ripiego `.6b2` (`AriaChips.repair` + protezione del codice in linea) **resta intatto**.
3. **Adattamenti minimi ai 5 file di test:**
   - `app/src/testDebug/.../prova/CopioneTest.kt:211`: aggiornata la stringa di stato attesa con `, mistral assente`;
   - `core-assistant/.../assist/AssistExecutorTest.kt:487`: sostituito il marcatore di prova sconosciuto `[[chip:apri]]` con `[[apri:Meteo]]`;
   - `core-assistant/.../chat/AriaChipsTest.kt:26–99`: aggiornati i 3 test per verificare sia che R38 (`ChipParser.extract`) preservi già codice e scarti chip nel codice rendendo `AriaChips.repair` un no-op trasparente, sia che il ripiego `.6b2` ripari ancora input stile R36 (`AriaChips.chipParserClean`), e confrontando `chipParserClean` con `ChipParser.extract(..., outsideCode = false)` su marcatori noti. `AriaChips.kt` **non è stato toccato**;
   - `feature-assistant/.../chat/ChatFollowTest.kt:136, 175, 264`: aggiornate le 5 asserzioni al comportamento R38 P-45/P-67 (`scroll.follow` spento su `stopScroll(UserInput)` con posizione preservata; arrivo a distanza `0` senza invocare `"torna in fondo"`). `ChatFollow.kt` **non è stato toccato** (la sorte del recupero si decide in tappa 7);
   - `core-assistant/.../runtime/FreeOnlyTest.kt:120–167, 284`: stub riflessivo esplicito sia per l'overload a 6 parametri sia per quello a 7 parametri (`onErrorBody`) di `AiHttp.postJson(ByteArray)` (risolve il non-determinismo e sblocca le altre 12/15 prove PA-06 inclusa `C2 :333`), più `withTimeout(10_000)` su `:283` perché il deadlock reale su `ModelCatalogStore.writes` fallisca in modo deterministico invece di bloccare Gradle. Nessuna delle 3 cadute reali di `FreeOnlyTest` (`:283`, `:365`, `:427`) è stata mascherata.

**Conferma sui ripieghi `.6b1`/`.6b2`:** tutti mantenuti intatti — «Seleziona testo» (P-43), `AriaChips.repair` e protezione codice in linea (P-60), `ChatOriginRow` (P-82), `AriaUserBubble` (cambia in tappa 6), recupero `ChatFollow` (deciso in tappa 7), `suggestionCapsule` (D8 / P-84).

### 15.4 Cadute fuori `.6b3` lasciate alla decisione dell'orchestratore (7 fallite, non mascherate)

Tutte e 7 le prove rosse della suite finale sono **cadute reali fuori perimetro `.6b3`** (non errori meccanici di compilazione `MISTRAL`) che interessano codice di produzione di PampAI sull'anteprima R38:

1. **P-55 — `AriaDrawerTabletTest` (2 fallite: `newChatAlignsWithDrawerRows` `:322`, `newChatEdgeBandsAnswerTaps` `:221`)**
   - **Causa:** R38 **P-55** (`engine-ui/.../FluidDrawer.kt:533–534, 560`) ha portato il padding orizzontale della testata di `FluidDrawer` da `20.dp` a `8.dp` (`FluidDrawerContentInset`) per allinearla alla lista. Il vecchio ripiego `.6a` di PampAI (`DrawerHeaderRowBleed = 12.dp` + `bleedHorizontally` in `feature-assistant/.../history/AriaDrawer.kt:340, 376–379`) ora spinge «Nuova chat» di **12 dp troppo a sinistra** (`12.0` vs `20.0`, `16.0` vs `24.0`): è un disallineamento visivo reale nel cassetto.
   - **Opzioni per l'orchestratore:** (a) rimuovere subito `DrawerHeaderRowBleed`/`bleedHorizontally` in `AriaDrawer.kt` e aggiornare i bordi attesi in `AriaDrawerTabletTest.kt` in un micro-commit di adattamento R38 prima della tappa 6; oppure (b) lasciarlo aperto fino alla sottofase dedicata di adozione R38.

2. **P-37 (`DispatchCheck` / `openRouterFallbacks`) — `AssistProvidersTest` (2 fallite: `openRouterFallbacksStillAnswer` `:133`, `freeOnlyOffLetsPaidThrough` `:153`)**
   - **Causa e impatto in produzione:** in R38 (`engine-ai/.../provider/ProviderFactory.kt:152–177`), `DispatchCheck` confronta `settings.openRouterFallbacks` passati a `factory.build(provider, settings)` con `settingsStore.current().openRouterFallbacks` e lancia `ProviderAdmissionDenied("selection_changed")` se differiscono. **7 punti di produzione in PampAI** (`AssistExecutor.kt:1514, 1521`, `AssistantEngine.kt:1373, 1615`, `MemoryExtractorFactory.kt:70`, `ResearchModel.kt:38`, `ModelSelection.kt:134`) passano intenzionalmente `settings.copy(openRouterFallbacks = emptyList())` perché `RuntimeBudgetCoordinator.kt:308` rifiuta richieste multi-modello (`MODEL_NOT_ALLOWED`). **Con R38, qualunque utente abbia almeno una riserva OpenRouter salvata nelle impostazioni riceve `selection_changed` e fallisce tutte le chat OpenRouter su quei 7 percorsi.**
   - **Opzioni per l'orchestratore:** (a) chiedere all'engine un'opzione esplicita su `ProviderFactory.build` / `ChatRequest` (es. disabilitare le riserve per singola chiamata senza far scattare `selection_changed`); oppure (b) far rispettare le riserve in `RuntimeBudgetCoordinator` / rimuovere la copia `openRouterFallbacks = emptyList()` in adozione R38.

3. **P-37 (deadlock `ModelCatalogStore.writes` su Main Thread) — `FreeOnlyTest.kt:283` (`l'aiuto per le immagini - a pagamento non parte con l'interruttore acceso`, 1 fallita con `TimeoutCancellationException`)**
   - **Causa e impatto in produzione:** `ModelSelection.kt:72, 79–80` avvia `catalogs.load(it)` per tutti i provider su `Dispatchers.Main.immediate`. In R38 `ModelCatalogStore.load` (`engine-ai/.../keys/AiKeyVerifier.kt:85–89`) acquisisce `active.writes` (`Mutex`) sul Main Thread e sospende in `withContext(Dispatchers.IO)`: per rilasciare `writes` deve riprendere sul Main Looper. Quando un chiamante blocca o contende sul Main Thread (in Robolectric `runBlocking`, o con `ProviderFactory.build` che chiama `catalogs.forSelection` su `writes.withLock` a `AiKeyVerifier.kt:115`), si verifica un deadlock AB-BA su `writes`.
   - **Opzioni per l'orchestratore:** (a) nell'engine, spostare il `withContext(io)` fuori o attorno a `writes.withLock` in `ModelCatalogStore.load` / `forSelection`; (b) in PampAI, caricare i cataloghi in `ModelSelection` su `Dispatchers.IO` anziché `Dispatchers.Main.immediate`.

4. **P-37 (`ProviderAdmissionDenied("key_billing")` come `CancellationException`) — `FreeOnlyTest.kt:365` (`C2 - riserva STT dopo errore Groq`, 1 fallita)**
   - **Causa e impatto in produzione:** in R38 (`ProviderFactory.kt:303`), con `freeOnly = true` e chiave Groq con costo `AiKeyCost.Ask` (non classificato), l'engine lancia `ProviderAdmissionDenied("key_billing")`. Siccome `ProviderAdmissionDenied` estende `CancellationException`, `DualSttEngine.transcribe` (`DualSttEngine.kt:346`) la rilancia invece di gestirla o restituire `null` (e interrompe il flusso vocale).
   - **Opzioni per l'orchestratore:** (a) valutare in PampAI (adozione R38) la gestione esplicita di `ProviderAdmissionDenied` in `DualSttEngine.transcribe` (distinguendola dalla cancellazione del chiamante) e/o marcare il costo chiave nelle prove/migrazione R38; (b) verificare nell'engine se Groq STT debba essere bloccato da `key_billing` quando la chiave è verificata senza classificazione di costo.

5. **P-37 (`selection_changed` prima di `FreeOnlyGuard`) — `FreeOnlyTest.kt:427` (`C3 - turno iniziato con freeOnly spento e riserve a pagamento`, 1 fallita)**
   - **Causa:** quando `freeOnly` si accende a runtime su un `ReadyProvider` già costruito, R38 `ProviderFactory.kt:174–177` blocca correttamente la richiesta HTTP (0 POST in rete), ma lancia `ProviderAdmissionDenied("selection_changed")` prima che `FreeOnlyGuard` possa tradurlo in `AiError.RateLimited(freeModelCap = true)` (che la prova e la UI di PampAI si aspettano per il messaggio «Solo modelli gratuiti»).
   - **Opzioni per l'orchestratore:** (a) far catturare/mappare `ProviderAdmissionDenied` (o spostare il controllo di `FreeOnlyGuard` prima del wrapper `DispatchCheck`, oppure trattare `ProviderAdmissionDenied` nei chiamanti UI/test) nella sottofase di adozione R38.

*(Nota minore fuori `.6b3`: `CopioneReceiver.kt:135, 137, 155, 194, 197` usa `ProviderId.entries` invece di `ProviderId.defaultOrder`, includendo `mistral` nello stato del copione; già riflesso in `CopioneTest.kt:211`.)*

### 15.5 Esito della suite completa finale (`pampai-6b3-tappa5b-finale`)

Eseguita tramite `gradle-slots` (`--no-daemon --no-watch-fs --continue -Ppampai.buildRoot=D:/pampai-build/f12-6b3 --max-workers=2`, XML ripuliti prima dell'avvio, exit 1 in 768 s per le sole 7 cadute fuori `.6b3` del § 15.4; `MemoryClassificationIntegrationTest` **non** ha manifestato il flake preesistente):

| Modulo / Task | XML | Prove | Fallite | Errori | Saltate | Esito e note |
|---|---:|---:|---:|---:|---:|---|
| `:core-assistant:testDebugUnitTest --rerun` | 147 | 1152 | 5 | 0 | 0 | **1147 / 1152 verdi** — tutte e 5 le fallite sono fuori `.6b3` (§ 15.4: `AssistProvidersTest` 2, `FreeOnlyTest` 3) |
| `:feature-assistant:testDebugUnitTest --rerun` | 91 | 628 | 2 | 0 | 0 | **626 / 628 verdi** — tutte e 2 le fallite sono fuori `.6b3` (§ 15.4: `AriaDrawerTabletTest` 2) |
| `:app:testDebugUnitTest --rerun` | 18 | 138 | 0 | 0 | 0 | **VERDE (138 / 138)** |
| **Totale unit test** | **256** | **1918** | **7** | **0** | **0** | **1911 / 1918 verdi** (0 cadute in perimetro `.6b3`) |
| `:app:assembleDebug` | — | — | — | — | — | **VERDE** |
| `:app:assembleProva` | — | — | — | — | — | **VERDE** |
| `:app:lintVitalProva` | — | — | — | — | — | **VERDE** |

**Misure `verificaMetodiDex*`:**
- `verificaMetodiDexDebug`: metodo più grande **28.949** unità (`FPREngine.<clinit>`, `classes26.dex`, soglia 60.000); più grande di PampAI **11.280** unità (`ResearchRunner.runTranche`, `classes14.dex`, 114 catch, 56 registri, soglia 20.000).
- `verificaMetodiDexProva`: metodo più grande **11.060** unità (`AiOrchestrator.askInternal`, `classes.dex`, 0 catch, 232 registri, soglia 60.000); più grande di PampAI **6.328** unità (`ResearchRunner.runTranche`, `classes.dex`, 105 catch, 45 registri, soglia 20.000).

---

## 16. Tappa 6 — La domanda (C11, P-63 + P-83)

- **Commit:** `bf180ab` (`F12.pampai.6b3 (tappa 6): bolla domanda engine con codina P-83 e Markdown leggero`)
- **File toccati / aggiunti / rimossi:**
  - **Aggiunto:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AriaQuestion.kt` (centralizza `Shape = FluidBubbleDefaults.TailShape`, `Collapse = FluidBubbleCollapse()`, `Tail = true`, `Glass = false`, `Strings = AriaChatStrings`, `colors() = FluidBubbleDefaults.neutralColors()`, e le chiavi `messageKey` univoche per conversazione E-8: `messageKey`, `liveKey`, `queuedKey`, `assistKey`).
  - **Rimosso:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AriaUserBubble.kt` (**0 occorrenze** di `AriaUserBubble` in tutto il codice sorgente e di test).
  - **Modificati (produzione):** `feature-assistant/.../chat/ChatMessages.kt` (`UserBubble`, `LiveBubble`, `QueuedBubble`), `feature-assistant/.../chat/ChatRoute.kt` (passa `conversationId` a `LiveBubble` e `QueuedBubble` + `index` a `QueuedBubble`), `feature-assistant/.../assist/AssistFileChatRoute.kt` (`FluidUserBubble` con `markdown = false`, `links = false`, `messageKey = AriaQuestion.assistKey(chatId, turn.seq)`).
  - **Aggiunti / aggiornati (test):** `AriaQuestionTest.kt` (nuovo, 9 prove), `ChatBubblesTest.kt`, `ComposerPopoverTest.kt`, `AssistChatAlignTest.kt` (+1 prova) — tutti migrati a `FluidBubbleDefaults.SurfaceTestTag` (`"FluidBubbleSurface"`).

### 16.1 Confronto bolla vecchia vs nuova (§ 1.2) — l'eccezione della codina è CADUTA

Catture affiancate generate in Robolectric a grafica nativa prima della rimozione di `AriaUserBubble.kt`, con 1 riga, 3 righe e domanda lunga compatta (salvate in `D:\pampai-build\f12-6b3\confronto-bolla\`):
- `D:\pampai-build\f12-6b3\confronto-bolla\chiaro-confronto.png`
- `D:\pampai-build\f12-6b3\confronto-bolla\scuro-confronto.png`
- `D:\pampai-build\f12-6b3\confronto-bolla\rtl-confronto.png` (nuova `FluidUserBubble(tail = true)` affiancata LTR vs RTL)
- `D:\pampai-build\f12-6b3\confronto-bolla\misure.txt`

Misure pixel reali (`captureRoboImage` → `BitmapFactory.decodeFile`, sfondo chat `surfaceContainerLowest`):

| Tema / Direzione | Bolla | RGB atteso | RGB misurato al centro | Sfondo chat | Pixel codina `bottomEnd` | Pixel `bottomStart` |
|---|---|---|---|---|---:|---:|
| Chiaro · LTR | Vecchia `AriaUserBubble` | `rgb(232,232,233)` `#E8E8E9` | `rgb(232,232,233)` `#E8E8E9` | `#FEFEFF` | **44 px** | 0 px |
| Chiaro · LTR | Nuova `FluidUserBubble(tail=true)` | `rgb(220,219,226)` `#DCDBE2` | `rgb(220,219,226)` `#DCDBE2` | `#FEFEFF` | **44 px** | 0 px |
| Chiaro · RTL | Vecchia `AriaUserBubble` | `rgb(232,232,233)` `#E8E8E9` | `rgb(232,232,233)` `#E8E8E9` | `#FEFEFF` | **45 px** | 0 px |
| Chiaro · RTL | Nuova `FluidUserBubble(tail=true)` | `rgb(220,219,226)` `#DCDBE2` | `rgb(220,219,226)` `#DCDBE2` | `#FEFEFF` | **45 px** | 0 px |
| Scuro · LTR | Vecchia `AriaUserBubble` | `rgb(38,38,40)` `#262628` | `rgb(38,38,40)` `#262628` | `#111113` | **44 px** | 0 px |
| Scuro · LTR | Nuova `FluidUserBubble(tail=true)` | `rgb(36,35,38)` `#242326` | `rgb(36,35,38)` `#242326` | `#111113` | **44 px** | 0 px |
| Scuro · RTL | Vecchia `AriaUserBubble` | `rgb(38,38,40)` `#262628` | `rgb(38,38,40)` `#262628` | `#111113` | **45 px** | 0 px |
| Scuro · RTL | Nuova `FluidUserBubble(tail=true)` | `rgb(36,35,38)` `#242326` | `rgb(36,35,38)` `#242326` | `#111113` | **45 px** | 0 px |

**Conferma P-83:** la codina morbida sporgente oltre `bottomEnd` (specchiata in RTL) è identica al pixel fra vecchia e nuova bolla (44 px LTR / 45 px RTL, 0 px sul lato opposto) anche con `glass = false`. **L'eccezione della codina (§ 1.2 / § 11.2) è definitivamente CADUTA.** Le parole italiane di compattazione (`Mostra tutto`, `Mostra meno`, `Espansa`, `Compatta`) vengono dalle risorse dell'engine (`R.string.fluid_question_{show,hide,open,closed}`), verificate con qualificatore `it-rIT`. *(Nota tecnica Robolectric: in Robolectric `captureToImage()` scade su `WindowCapture.forceRedraw`, quindi le prove pixel usano `captureRoboImage` → `BitmapFactory.decodeFile`, coerente con `ComposerPopoverTest` e `StatusRowTest`.)*

### 16.2 Nuove prove `@Test` Tappa 6 (tutti i nomi < 50 caratteri) e conteggi XML

- `AriaQuestionTest` (9 prove, max 33 car.): `lightweightMarkdownAndPlainText` (31), `long20LinesCompactsTogglesAndMenu` (33), `long450CharsSingleLineCompacts` (30), `belowThresholdQuestionStaysFull` (31), `reducedMotionExpandsAtOnce` (26), `collapseRestoresAndResetsPerChat` (32), `savedLiveQueuedSameColorAndTail` (31), `attachmentsAndBelowStayIntact` (29), `noLegacyUserBubbleRemaining` (27).
- `AssistChatAlignTest` (+1 prova): `assistQuestionHasNoMdOrLinks` (28).
- **Lotto completo `:feature-assistant:testDebugUnitTest --rerun`** (`pampai-6b3-t6-full`, `gradle-slots`, 186 s): **92 XML, 638 prove, 636 verdi, 2 fallite** (0 errori, 0 saltate; le sole 2 fallite sono le pre-esistenti `AriaDrawerTabletTest` P-55 del § 15.4 fuori `.6b3`).

---

## 17. Tappa 7 — Lo scorrimento (C2, P-45, P-67)

- **Commit:** `9034a02` (`F12.pampai.6b3 (tappa 7): turni, domanda in cima, pillola e P-67`)
- **File toccati / aggiunti:**
  - **Aggiunti (produzione):**
    - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatTurns.kt` (`ChatTurn`, `turnKey`, `chatTurns`, `regenerateTurnKey`, `turnLogNumber`).
    - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatJumpButton.kt` (`FluidGlassIconButton` rotondo `FluidGlassSize.Compact` con `FluidIcons.ArrowDownward`, `"Vai in fondo"`, `Fade+Scale` da `FluidMotion`, istantaneo con «Riduci movimento»).
  - **Modificati (produzione):**
    - `feature-assistant/.../chat/ChatFollow.kt` (rimosso `FollowAtRestRule` e recupero P-67; resta `FluidFollowBottom(scroll)` + registro `debug` con `seguito acceso`/`seguito spento` da `scroll.following` e `logRevealTurn` → `domanda in cima turno=<n>`, mai testo dei messaggi).
    - `feature-assistant/.../chat/ChatViewModel.kt` (`onStarted: () -> Unit = {}` su `send` ed `editAndResend`, chiamato **solo** nel ramo `submitPrepared` immediato e mai in coda; `queuedStarts: StateFlow<Long>` incrementato solo quando `queuedAdmission` avvia davvero una domanda in coda).
    - `feature-assistant/.../chat/ChatRoute.kt` (turni con `fluidChatTurn(scroll, key = turn.key)` e chat nuova `fluidChatTurn(scroll, key = turnKey(null))`; tutti i 6 percorsi migrati a `scroll.revealTurn(key)` con sicurezza `cancelReveal()` su fallimento pre-Room e percorso 6 per la coda solo se `scroll.following.value` al momento della comparsa in Room; `ChatJumpButton` nell'`overlay` con stessa catena margini del composer + `composerHeightDp` + `8.dp`; **0 chiamate a `revealLatest`** in tutta la chat).
    - `feature-assistant/.../chat/ChatMessages.kt` (spazio in `LiveBubble` portato da `20.dp` a `26.dp`, pari ai turni salvati).
  - **Aggiunti / aggiornati (test):** `ChatTurnsTest.kt` (nuovo, 4 prove), `ChatScrollPageTest.kt` (nuovo, 13 prove sulla **pagina vera `ChatRoute`** con regola Compose v2), `ChatFollowTest.kt` (+2 prove, aggiornamento `debugLogTellsWhoScrolled`), `ChatPageTest.kt` (aggiornate `followBottomRunsOnTheScreenList` e `keyboardItemLastAndWithoutSemantics`), `ChatBubblesTest.kt` (chiave `"turn-0"` per la chat nuova).

### 17.1 Decisione su P-67 (`ChatFollow.kt`) e movimenti istantanei (§ 2.5)

1. **Tre prove decisive P-67 col recupero spento (`local = false`, solo `FluidFollowBottom(scroll)`):**
   - `growthDuringAnimatedScrollEndsAtBottom` → **VERDE** (`follow = true`, distanza ≤ 3 px).
   - `growthWithKeyboardSlotReachesEnd` → **VERDE** (`follow = true`, distanza = `0`).
   - `growthInAnchoredTurnReachesBottom` (crescita +110 dp dentro `fluidChatTurn` ancorato con `revealTurn` e `KEYBOARD_ITEM_KEY`) → **VERDE** (`following = true`, distanza ≤ 3 px).
   - **Decisione:** `FollowAtRestRule` e la sua `collect` di recupero sono state **rimosse** da `ChatFollow.kt`. Le prove `stopDescent` restano tutte verdi sui controlli di posizione e seguito.
2. **Due movimenti istantanei (§ 2.5 / § 11.1(d)):**
   - `dispatchRawDelta(-90 dp)` (`rawDeltaUpStopsFollow`) → **VERDE** (`distance=270 expected=270 follow=false`) — **inclusa nella suite verde** di `ChatFollowTest`.
   - `performScrollToIndex(10)` → **ancora ROSSA** sull'anteprima `35bafadd` (`INSTANT scrollToIndex(10): idx=25 follow=true distance=0`), tenuta fuori dal totale verde come da § 2.5 / § 11.1(d).
     - **Causa verificata nel sorgente dell'engine (`engine-ai-ui/.../FluidFollowBottom.kt:801, 826–827`):** `performScrollToIndex(10)` invoca `LazyListState.scrollToItem(10)`, che aggiorna `firstVisibleItemIndex = 10` prima della rimisura di `layoutInfo` (che espone ancora gli item `24..29` con `distance = 0`). Nel campione intermedio `FollowSample.readerDirection` vede `direction < 0 && distance == 0` e azzera `direction` a `0` (`:801`) salvando `previous.position.index = 10`; al fotogramma successivo (dopo la rimisura, con `distance = null` e `index == previous.index == 10`) `direction` risulta `0` e `FluidFollowRule.decide` sceglie `ScrollToEnd`, riportando la lista in fondo (`idx=25, follow=true`).

### 17.2 Esito E-9 (pagina vera `ChatRoute`), `questionOnTopWithKeyboard` e Nota 16

- **E-9 (regola Compose v2):** `androidx.compose.ui.test.junit4.v2.createAndroidComposeRule<ComponentActivity>()` pilota la **pagina vera `ChatRoute`** (con `FluidScreen`, `ChatFollow`, `fluidChatTurn`, `ChatJumpButton`, `Composer` e `ChatVmFixture`) senza nessun errore di misura annidata. Tutte le prove § 9.7.2–9.7.7, § 9.7.9 e le due prove N-T3 (`actionsRowRevealOnRealPage`, `actionsRowRevealReducedRealPage`) girano sulla pagina vera in `ChatScrollPageTest` (per § 9.7.10 la rotazione verifica `FluidChatScroll.Saver` con `StateRestorationTester` su `ChatFollow` + `fluidChatTurn` sia a seguito acceso sia a seguito spento).
- **`questionOnTopWithKeyboard` (§ 2.6 / § 9.7.7):** sia la versione con tastiera simulata (`simulateKeyboard(260)`) sia `questionOnTopWithKeyboardAndQueue` (con domanda in coda dopo il turno ancorato) **PASSANO sulla pagina vera** lasciando `KEYBOARD_ITEM_KEY` come ultimo item senza leggere la tastiera in composizione: la bolla domanda si posa sotto `FluidScreenDefaults.topBarHeight()` (`46.0 dp`, scarto `0.0 dp ≤ 2 dp`), visibile sopra il composer alzato, la crescita finisce sopra il composer e la bolla in coda non viene nascosta.
- **Nota 16 («Rigenera», § 2.7 / § 9.7.9):** `regenerateNoJumpNota16` **PASSA sulla pagina vera**: taglio netto preservato (`0` fotogrammi con versione vecchia e nuova insieme), superficie bolla domanda ancorata sotto la barra (`46.0 dp`, entro `2 dp`) e nessuno salto `> 48 dp` fra fotogrammi consecutivi.

### 17.3 Nuove prove `@Test` Tappa 7 (tutti i nomi < 50 caratteri) e conteggi XML freschi

- `ChatTurnsTest` (4 prove, max 29 car.): `threeTurnsStableKeys` (20), `versionsKeepSameTurnKey` (23), `partialAndOrphanTurns` (21), `onStartedNeverFiresWhenQueued` (29).
- `ChatFollowTest` (+2 prove, max 33 car.): `growthInAnchoredTurnReachesBottom` (33), `rawDeltaUpStopsFollow` (21).
- `ChatScrollPageTest` (13 prove, max 35 car.): `newChatLiveToSavedKeepsTurnZero` (31), `sendPutsQuestionOnTopThenFollows` (32), `revealTurnKeysAllPathsAndQueue` (30), `emptySuggestionRevealsTurnZero` (30), `longQuestionCompactAtTopShowsHeader` (35), `smallUpDragStopsFollowAndShowsPill` (34), `jumpPillRulesPositionAndReduced` (31), `questionOnTopWithKeyboard` (25), `questionOnTopWithKeyboardAndQueue` (33), `regenerateNoJumpNota16` (22), `rotationMidAnswerKeepsTopAndFollow` (34), `actionsRowRevealOnRealPage` (26), `actionsRowRevealReducedRealPage` (31).
- **Lotto completo `:feature-assistant:testDebugUnitTest --rerun`** (`pampai-6b3-t7-finale`, `gradle-slots`, 287 s, XML puliti prima dell'avvio):

| Modulo / Task | XML | Prove | Fallite | Errori | Saltate | Esito e note |
|---|---:|---:|---:|---:|---:|---|
| `:feature-assistant:testDebugUnitTest --rerun` | 94 | 657 | 2 | 0 | 0 | **655 / 657 verdi** — **0 fallite in perimetro `.6b3`**; le sole 2 fallite sono le pre-esistenti `AriaDrawerTabletTest` P-55 (§ 15.4) |

---

## 18. Tappa 8 — I suggerimenti di seguito accesi (C5, P-46)

- **Commit:** `93599f7e` (`F12.pampai.6b3 (tappa 8): suggerimenti di seguito P-46 accesi`)
- **File toccati / aggiunti (16 file):**
  - **`core-assistant` (produzione):**
    - `core-assistant/.../chat/FollowUps.kt` — `FollowUpPolicy.AVAILABLE = true`.
    - `core-assistant/.../runtime/AssistantEngine.kt` — passa lo stesso booleano `followUpsEnabled` sia in `PromptContext.followUps` sia in `AskInput.followUps` (`FollowUpPolicy.COUNT` = `3` oppure `0`) sia nella domanda (`prepareAsk`/`askInput`) sia in `estimateContext`, mantenendo `chipTypes` di serie (`ChipParser.KnownTypes`), `chipFilter = { AriaChips.accepts(chip) }` (stretto, senza `segue`) e `strictToolExecution = true`; aggiunte le funzioni dedicate fuori dalle fasi di `answerTurn` (guardia dex!) `applyFollowUps`, `followUpsApart` e `stripFollowUpMarkers`, invocate una volta subito dopo `repairAnswer` e prima di `commitTurn`, che su ogni superficie rimuovono sempre `segue` da `result.chips` (senza mai promuoverli a suggerimenti), rimuovono sempre `[[segue:…]]` fuori dal codice da `result.answer` via `MarkdownCode.mapProse` (preservando recinti e codice in linea, con normalizzazione spazi/a capo come `AriaChips`), filtrano `result.followUps` solo se `FollowUpPolicy.afterTurn` lo consente usando le `appLabel` di `run.catalog.rawSets`, e aggiornano Room (`conversations.complete(..., result.followUps)`), `AssistantState.Done(..., followUps = result.followUps)`, `ExecutionResult`, `autoTitle` e `conversation.exchanges[base]`.
    - `core-assistant/.../db/ConversationsRepository.kt` — in `pathExchanges` (e `toModel`, via `splitChips`) separa `actionOnly` e `followUps` passando `followUps = followUps` a `Exchange(...)` della R38 e mantenendo `Exchange.chips` privo di `segue`. **Room resta v15** (`core-assistant/schemas/` invariato).
  - **`feature-assistant` (produzione):**
    - `feature-assistant/.../chat/AriaMarkdown.kt` — `AriaMarkdownOptions = fluidAssistantMarkdownOptions(followUps = FollowUpPolicy.COUNT)`.
    - `feature-assistant/.../chat/ChatMessages.kt` — `FluidAssistantBubble` riceve `markdownOptions = fluidAssistantMarkdownOptions(followUps = FollowUpPolicy.COUNT)` sia per le risposte salvate (`AssistantMessage`) sia per `LiveBubble`, anche con l'interruttore spento (mantenendo `AriaMarkdown.shown`); `AssistantMessage` passa `followUps` ad `AnswerChipRow` solo quando `isLastAnswer && settled && message.status == MessageStatus.DONE && !failed && !cancelled`; `LiveBubble` non mostra mai suggerimenti.
    - `feature-assistant/.../chat/AnswerActions.kt` — aggiunta callback `onFollowUp: (String) -> Unit = {}`.
    - `feature-assistant/.../chat/AnswerChipRow.kt` — fila unica chip d'azione prima, poi suggerimenti di seguito, al più 4 (`ANSWER_CHIPS_MAX`, i suggerimenti non tolgono mai posto ai chip d'azione); `derivedStateOf` interno per leggere `showFollowUps()` solo nella fila dell'ultima risposta senza ricomporre la lista né gli item precedenti al primo tasto; `AnimatedVisibility` con dissolvenza `FluidMotion.fadeIn()/fadeOut()` (istantanea con «Riduci movimento») e zero vibrazioni alla comparsa; `FollowUpChip` in `FluidChip` (niente vetro) con freccina `Icons.Rounded.SubdirectoryArrowRight` (`contentDescription = null`, specchiata con `Modifier.graphicsLayer { scaleX = -1f }` in RTL) e semantica TalkBack `"Suggerimento: $text"` con `Role.Button`.
    - `feature-assistant/.../chat/ChatViewModel.kt` — esposto `followUpsEnabled: StateFlow<Boolean>` reattivo da `pampaiSettings.settings`.
    - `feature-assistant/.../chat/ChatRoute.kt` — raccoglie `followUpsEnabled` come `State<Boolean>` non delegato e costruisce `showFollowUps` (`followUpsEnabled && composer.text.isEmpty() && attachmentsEmpty && micOff`) letto solo dentro `AnswerChipRow` dell'ultima risposta (`lastTurnAnswerId`); tocco sul suggerimento chiama `composer.fill(suggestion)` con `anyBusy` (anche per l'overlay) oppure `viewModel.send(suggestion, onStarted = { currentRevealTurn(turnKey(foglia)) })` in modo testo senza `source` (`strictToolExecution = true`).
    - Impostazioni (`AssistantSettingsItems.kt`, `SettingsDirectory.kt`): con `FollowUpPolicy.AVAILABLE = true` l'interruttore «Suggerimenti dopo la risposta» in `SettingsPage.ACTIONS` e le parole della ricerca sono automaticamente visibili.
  - **Test aggiornati / aggiunti:**
    - `core-assistant/.../chat/FollowUpsTest.kt` (+1 prova § 9.8.4)
    - `core-assistant/.../db/ConversationsTreeRepositoryTest.kt` (estesa verifica `Exchange.followUps`)
    - `core-assistant/.../runtime/HistoryHarness.kt` (cattura `published` e `askInputs`)
    - `core-assistant/.../runtime/FollowUpsEngineTest.kt` (+4 prove § 9.8.1–3, incluso `estimateContext`)
    - `feature-assistant/.../chat/FollowUpsUiTest.kt` (nuovo, 7 prove § 9.8.5–10 sulla pagina vera `ChatRoute`, TalkBack e pixel RTL)
    - `feature-assistant/.../settings/FollowUpSettingsTest.kt` (aggiornato per `AVAILABLE = true`)
    - `app/src/testDebug/.../prova/CopioneSeguitiTest.kt` (aggiornato alla R38: `seguiti` dà «Apri Meteo» + i 3 suggerimenti validi; `seguiti_lettura` solo «Apri Meteo»)

### 18.1 Conferme E-4, E-5, E-6, Q-3 A e gettoni del prompt

- **E-4 confermato:** `FluidAssistantBubble.below` sta prima di `actions` (`FluidChatBubbles.kt:512–532`), quindi `AnswerChipRow` resta in fondo alla colonna di `actions` preservando l'ordine § 5 (testo → ricevute → azioni → al più una card → fila unica chip+suggerimenti).
- **E-5 confermato sul motore vero (`FollowUpsEngineTest.engineExtractsThreeFollowUpsCleanText`):** `AriaChips.accepts` resta stretto senza `segue`, e `ChipParser.parse` estrae correttamente `segue` in `followUps` con `followUps = 3` senza passarlo ad `accept`, scartandolo con `followUps = 0`.
- **E-6 confermato:** `followUpsApart` ripulisce sempre `segue` da `result.chips` (senza mai promuoverlo) e `[[segue:…]]` fuori dal codice da `result.answer` su ogni superficie (voce, overlay, allegati, bloccato, interruttore spento, turno privato).
- **Q-3 A confermato:** i suggerimenti salvati in Room restano sotto l'ultima risposta riaprendo la chat finché non si scrive, allega, accende il microfono, spegne l'interruttore o parte una domanda.
- **Gettoni del prompt di sistema** (`PromptBuilderTest`, `HistoryCompactor.estimateTokens`, suite finale fresca):
  - **TEXT:** **1.106** gettoni senza la riga (`3.874` car.), **1.176** gettoni con `FOLLOW_UPS_LINE` (**< 1.300**).
  - **VOICE:** **1.113** gettoni (`3.896` car.), invariato con/senza opzione (la riga non entra a voce).

### 18.2 Nuove prove `@Test` Tappa 8 (tutti i nomi < 50 caratteri)

- `FollowUpsTest` (+1): `constantsMatchEngineChipParser` (30 car.).
- `FollowUpsEngineTest` (+4, max 37 car.): `engineExtractsThreeFollowUpsCleanText` (37), `engineDropsFollowUpsOnBlockedCases` (34), `followUpsApartStripsChipsAndProse` (33), `singleValidFollowUpIsDropped` (28).
- `FollowUpSettingsTest` (3 aggiornate, max 27 car.): `rowShownByDefaultAndToggles` (27), `rowHiddenWhenUnavailable` (24), `searchWordsShownByDefault` (25).
- `FollowUpsUiTest` (7 nuove, max 36 car.): `rowCapAndOrderActionChipsFirst` (30), `followUpsOnlyUnderLastDoneSettled` (33), `firstKeyHidesWithoutRecomposingList` (35), `tapSendsTextOrFillsWhenOverlayBusy` (34), `streamingHidesFollowUpMarkersEvenOff` (36), `toggleOffHidesSavedFollowUpsLive` (32), `talkBackDescriptionRoleAndRtlArrow` (34).

---

## 19. Mutazioni complete (§ 9.9, 1–13)

Le mutazioni 3, 4, 9, 10 e 13 sono state provate sul commit `c6c9af0` (§ 5, lotto `pampai-6b3-mutazioni-a`); le 8 rimanenti (1, 2, 5, 6, 7, 8, 11, 12) sono state provate sul commit della Tappa 8 `93599f7e` in due lotti non sovrapposti via `gradle-slots` (`pampai-6b3-mut-batch-a` per 1, 5, 6, 8, 12 e `pampai-6b3-mut-batch-b` per 2, 7, 11), poi ripristinate con `git checkout -- .` (`git status` pulito). **Tutte e 13 le mutazioni hanno fatto cadere almeno una prova reale:**

| # | Mutazione (§ 9.9) | Lotto | Prove cadute |
|---|---|---|---|
| 1 | Suggerimenti tenuti dopo lettura esterna (`!facts.externalReads` tolto da `FollowUpPolicy.afterTurn`) | `pampai-6b3-mut-batch-a` | `FollowUpsTest.afterTurnOneRowAtATime` («dopo una lettura esterna»), `FollowUpsEngineTest.engineDropsFollowUpsOnBlockedCases` (`lettura_esterna`), `CopioneSeguitiTest.readingFirstThenFollowUps` |
| 2 | Suggerimenti tenuti a voce (`mode == AskMode.TEXT` tolto da `FollowUpPolicy.beforeTurn`) | `pampai-6b3-mut-batch-b` | `FollowUpsTest.beforeTurnOneRowAtATime` («a voce»), `FollowUpsEngineTest.engineDropsFollowUpsOnBlockedCases` (`voce: AskInput.followUps expected:<0> but was:<3>`) |
| 3 | (a) `beforeTurn` ignora `available`; (b) riga del prompt sempre accesa | `pampai-6b3-mutazioni-a` (§ 5) | `FollowUpsTest.beforeTurnOneRowAtATime` («non ancora disponibile»), `PromptBuilderTest.suggerimenti spenti, prompt della base` |
| 4 | Filtro dei nomi d'app spento | `pampai-6b3-mutazioni-a` (§ 5) | `FollowUpsTest.cleanDropsAppNamesKeepsWords` («Apri Fluidify» resta) |
| 5 | Suggerimenti prima dei chip d'azione nella fila (`AnswerChipRow`) | `pampai-6b3-mut-batch-a` | `FollowUpsUiTest.rowCapAndOrderActionChipsFirst` |
| 6 | `revealTurn` non chiamata su «Rigenera» (`ChatRoute.onRegenerate`) | `pampai-6b3-mut-batch-a` | `ChatScrollPageTest.revealTurnKeysAllPathsAndQueue`, `ChatScrollPageTest.regenerateNoJumpNota16` |
| 7 | Pillola ↓ visibile col seguito acceso (`!scroll.following.value` tolto in `ChatRoute`) | `pampai-6b3-mut-batch-b` | `ChatScrollPageTest.smallUpDragStopsFollowAndShowsPill` (`expected:<0> but was:<1>`), `ChatScrollPageTest.jumpPillRulesPositionAndReduced` |
| 8 | `collapse = null` nella bolla domanda (`UserBubble`) | `pampai-6b3-mut-batch-a` | `AriaQuestionTest.long20LinesCompactsTogglesAndMenu`, `long450CharsSingleLineCompacts`, `reducedMotionExpandsAtOnce`, `collapseRestoresAndResetsPerChat`, `attachmentsAndBelowStayIntact`, `ChatScrollPageTest.longQuestionCompactAtTopShowsHeader` |
| 9 | `originSpoken` di nuovo col titolo | `pampai-6b3-mutazioni-a` (§ 5) | `NewChatFromHereTest.originRowShowsAboveTheFirstMessage`, `originRowSaysOriginWasDeleted`, `originRowSaysTemporary`, `originRowTemporaryBranch` |
| 10 | `readAloud` con `message.text` | `pampai-6b3-mutazioni-a` (§ 5) | `ReadAloudTest.stoppedAnswerReadsWithoutMarkers` |
| 11 | Chiave del turno presa da `question.id` invece di `question.parentId` (`ChatTurns`) | `pampai-6b3-mut-batch-b` | `ChatTurnsTest.threeTurnsStableKeys`, `versionsKeepSameTurnKey`, `partialAndOrphanTurns`; `ChatScrollPageTest.newChatLiveToSavedKeepsTurnZero`, `sendPutsQuestionOnTopThenFollows`, `revealTurnKeysAllPathsAndQueue`, `longQuestionCompactAtTopShowsHeader`, `questionOnTopWithKeyboard` |
| 12 | `segue` lasciati in `result.chips` nella funzione `followUpsApart` | `pampai-6b3-mut-batch-a` | `FollowUpsEngineTest.followUpsApartStripsChipsAndProse` |
| 13 | Soglia minima di due tolta in `FollowUpPolicy.clean` | `pampai-6b3-mutazioni-a` (§ 5) | `FollowUpsTest.cleanNeedsAtLeastTwo` |

---

## 20. Suite completa finale, guardia dex e APK firmati su anteprima R38 (`35bafadd`)

### 20.1 Suite completa `--rerun` (`pampai-6b3-tappa8-suite-finale`)

Eseguita sul commit **`93599f7e`** (tappe 1–8 complete, `engine/` @ `35bafaddc529c5329f5ecae57abae5e5f8b503af`) tramite `gradle-slots` (`--no-daemon --no-watch-fs --continue -Ppampai.buildRoot=D:/pampai-build/f12-6b3 --max-workers=2`, vecchi XML svuotati prima dell'avvio, 595 s; `MemoryClassificationIntegrationTest` **verde** senza flake):

| Modulo / Task | XML | Prove | Fallite | Errori | Saltate | Esito e note |
|---|---:|---:|---:|---:|---:|---|
| `:core-assistant:testDebugUnitTest --rerun` | 147 | 1.157 | 5 | 0 | 0 | **1.152 / 1.157 verdi** — **0 cadute in `.6b3`**; solo le 5 fuori `.6b3` del § 15.4 (`AssistProvidersTest` × 2, `FreeOnlyTest` × 3) |
| `:feature-assistant:testDebugUnitTest --rerun` | 95 | 664 | 2 | 0 | 0 | **662 / 664 verdi** — **0 cadute in `.6b3`**; solo le 2 fuori `.6b3` del § 15.4 (`AriaDrawerTabletTest` × 2) |
| `:app:testDebugUnitTest --rerun` | 18 | 138 | 0 | 0 | 0 | **VERDE (138 / 138)** |
| **Totale unit test** | **260** | **1.959** | **7** | **0** | **0** | **1.952 / 1.959 verdi — 0 cadute in tutto il perimetro `.6b3`** |
| `:app:assembleDebug` | — | — | — | — | — | **VERDE** |
| `:app:assembleProva` (`compileProvaKotlin` + `minifyProvaWithR8`) | — | — | — | — | — | **VERDE** |
| `:app:lintVitalProva` | — | — | — | — | — | **VERDE** |

### 20.2 Guardia dei metodi dex (`verificaMetodiDex*`)

- **`verificaMetodiDexDebug` (VERDE):**
  - Metodo più grande globale: **28.949** unità (`0 catch, 24 registri`, `Lorg/bouncycastle/pqc/crypto/falcon/FPREngine;-><clinit>`, `classes26.dex`, soglia 60.000).
  - Metodo più grande di PampAI: **11.280** unità (`114 catch, 56 registri`, `Ldev/pampa/pampai/core/assistant/research/ResearchRunner;->runTranche`, `classes14.dex`, soglia 20.000) — invariato rispetto alla base (`+0` unità).
- **`verificaMetodiDexProva` (VERDE):**
  - Metodo più grande globale: **11.062** unità (`0 catch, 232 registri`, `Ldev/antigravity/fluidengine/ai/orchestrator/AiOrchestrator;->askInternal`, `classes.dex`, soglia 60.000).
  - Metodo più grande di PampAI: **6.328** unità (`105 catch, 45 registri`, `Ldev/pampa/pampai/core/assistant/research/ResearchRunner;->runTranche`, `classes.dex`, soglia 20.000) — invariato rispetto alla base (`+0` unità).

### 20.3 APK firmati finali (commit `93599f7e` su R38 `35bafadd`)

Copiati in `D:\pampai-build\f12-6b3\consegna\` e verificati con `apksigner verify --verbose` (Android SDK `build-tools/37.0.0`, senza leggere né stampare `local.properties` o segreti):

| File | Variante | Dimensione | SHA-256 | `apksigner verify` |
|---|---|---:|---|---|
| `D:\pampai-build\f12-6b3\consegna\app-debug-93599f7e.apk` | `debug` (`dev.pampa.pampai.debug`, codice 11) | **135.671.116 byte** | `4ad9f15a54db7c3c43d788e24ba4f5391ac10d94cb1df00be54319773954fbf9` | **Verifies** (schema v3 = `true`, 1 firmatario, exit 0) |
| `D:\pampai-build\f12-6b3\consegna\app-prova-93599f7e.apk` | `prova` R8 (`dev.pampa.pampai.debug`, codice 11) | **19.726.622 byte** | `ca6076d2fdb1721b1b8ffc5b74b53a9adb50c04ba4640b6f36507584718be396` | **Verifies** (schema v3 = `true`, 1 firmatario, exit 0) |

### 20.4 Riepilogo regole immutabili, fallimenti fuori `.6b3`, ripieghi e note finali

- **Regole immutabili confermate:** `engine/` (`35bafaddc529c5329f5ecae57abae5e5f8b503af`, `git -C engine status` pulito), `engine.properties`, `docs/piano-4.0/piano.md`, `STATO.md`, `core-assistant/schemas/` (`git diff 5e16433..HEAD -- core-assistant/schemas` vuoto: **Room v15 invariato**), permessi/provider del manifest e composer (`ChatComposer`, `AssistantComposer`, `ComposerPopover`, `PlusMenu`, `ContextRing`) non modificati; `AskInput(strictToolExecution = true)` intatto in tutti i percorsi; nessun pollice (DC-4) e nessun «Pensa di più» (DC-3); nessun `git push`, `main` non toccato.
- **7 fallimenti pre-esistenti fuori `.6b3` (non mascherati, § 15.4):** `AriaDrawerTabletTest` × 2 (R38 P-55, padding testata `FluidDrawer`), `AssistProvidersTest` × 2 (R38 P-37 `DispatchCheck`/`openRouterFallbacks`), `FreeOnlyTest` × 3 (R38 P-37 deadlock `ModelCatalogStore.writes` su Main Thread, `ProviderAdmissionDenied("key_billing")` in `DualSttEngine`, `selection_changed` prima di `FreeOnlyGuard`).
- **Ripieghi `.6b1`/`.6b2` lasciati intatti fino alla sottofase di adozione R38:** «Seleziona testo» (P-43), `AriaChips.repair` + protezione codice in linea (P-60), `ChatOriginRow` (P-82), `suggestionCapsule` (D8 / P-84). Rimossi in `.6b3`: `AriaUserBubble` (tappa 6, P-63 + P-83) e recupero locale `ChatFollow` (tappa 7, P-67).
- **Note finali per l'engine:**
  1. **`performScrollToIndex(10)` su `FluidFollowBottom` (§ 17.1 / § 11.1(d)):** nota per l'engine (`engine-ai-ui/.../FluidFollowBottom.kt:801, 826–827`, fuori dal totale verde). `dispatchRawDelta(-90 dp)` è invece verde e inclusa in suite. (Nota: `P-85` nell'engine è il bug P-37 in `ProviderFactory` / `ModelCatalogStore` emerso al § 15.4.)
  2. **D8 / P-84 (`UIF/FluidCapsuleLabel.kt:103–130`):** margine verticale sui `FluidGlassButton` con etichetta su più righe (oggi coperto da `suggestionCapsule`).
  3. **E-4 (`FluidChatBubbles.kt:512–532`):** eventuale slot dopo `actions` in `FluidAssistantBubble` se si vuole spostare lì `AnswerChipRow`.
  4. **Fascia «Torna all'inizio» e TalkBack (`UIF/FluidLabels.kt:54`, `UIF/FluidCollapsingHeader.kt:186–219`):** primo fuoco di TalkBack.
  5. **P-83 (chiusa):** la codina morbida della bolla domanda senza vetro e `FluidBubbleDefaults.SurfaceTestTag` funzionano al pixel in chiaro/scuro e LTR/RTL (§ 16.1); l'eccezione della codina (§ 11.2) è definitivamente caduta.

---

## 21. Verifica indipendente Tappe 5–8 e correzioni (`DC-1`, `DC-2`, `N-1`, `N-6`)

- **Verbale giro 1 Tappe 5–8:** `docs/piano-4.0/revisioni/F6b3-verifica-tappe5-8-neon.md` (Gemini 4 Neon `xhigh` su `bb09706`, sola lettura): **0 bloccanti**, **2 da correggere** (`DC-1`, `DC-2`), **6 note** (`N-1`…`N-6`).
- **Correzioni applicate nel commit `84414783`:**
  - **`DC-1` (`ChatRoute.kt:269–298`):** tracciati `queuedStartLive = state.live` e `queuedSawBusy` all'incremento di `queuedStarts`, condizionando il reset di `awaitingQueuedQuestion` su `((live is Failed || Cancelled) && live !== queuedStartLive) || (live == null && queuedSawBusy)` — risolve la race quando una domanda in coda parte subito dopo un turno `Failed` prima dell'emissione di `throttledState`. Prova dedicata: `ChatScrollPageTest.queuedAfterFailedStillRevealsTurn` (33 car.).
  - **`DC-2` (`ChatRoute.kt:244–264`):** rimosso il ramo morto `live is AssistantState.Idle` in `cancelReveal` (poiché `ChatUiState.live` trasforma `Idle` in `null`) e sostituito con `revealSawBusy` (`true` appena `live?.isBusy == true` mentre `awaitingTurn`) + `live == null && revealSawBusy`. Prova dedicata: `ChatScrollPageTest.cancelRevealWhenLiveReturnsIdle` (31 car.).
  - **`N-1` (`ChatScrollPageTest.kt:137–154, 439–441`):** parametro `settleFrames: Int = 25` su `dragList`, chiamato con `settleFrames = 0` in `jumpPillRulesPositionAndReduced` per verificare davvero la comparsa immediata della pillola con «Riduci movimento».
  - **`N-6` (`F6b3-report.md:357`):** citati tutti e 3 i siti di `AskInput(strictToolExecution = true)` (`AssistantEngine.kt:907`, `:1732`, `AssistExecutor.kt:391`).
- **Verifica mirata `--rerun` + rebuild APK firmati (`pampai-6b3-dc1-dc2-apks`, `gradle-slots`, 207 s, exit 0):**
  - `ChatScrollPageTest`: **15 / 15 verdi** (`0` fallite, `0` errori, `0` saltate).
  - `:app:assembleDebug`, `:app:assembleProva`, `:app:lintVitalProva`, `verificaMetodiDexDebug` (max PampAI **11.280**) e `verificaMetodiDexProva` (max PampAI **6.328**): **tutti verdi**.
- **APK firmati aggiornati per il collaudo (commit `84414783`, verificati `apksigner verify --verbose`, v3 = `true`, 1 firmatario):**
  - `D:\pampai-build\f12-6b3\consegna\app-debug-84414783.apk` — **135.675.052 byte** — SHA-256 `9346d207aea89d1b50a63a2e6ff942ba4800df0ec8307e801c5c08690890b656`
  - `D:\pampai-build\f12-6b3\consegna\app-prova-84414783.apk` — **19.726.627 byte** — SHA-256 `05c995d31628c4f1bb125a26deefadf34f0e393a82283844fc2eb5a7aa19e396`
- **Verbale giro 2 Tappe 5–8:** `docs/piano-4.0/revisioni/F6b3-verifica2-tappe5-8-neon.md` (Gemini 4 Neon `high` su `9c68fd6`, sola lettura): **0 bloccanti, 0 da correggere — verdetto `PRONTO PER COLLAUDO`**.
- **Note finali per l'orchestratore:**
  - **Piano § 5:** C5 non slitta — chiusa in `.6b3` con P-46 (tappa 8).
  - **Piano § .6:** confermato ordine sotto la risposta (testo → ricevute → azioni → al più una card → fila unica chip+seguiti) e lettura «al più quattro» (chip d'azione prima, i suggerimenti riempiono i posti liberi senza togliere posto ai chip d'azione).
  - **`STATO.md`:** registrare la nuova chiave DataStore `follow_up_suggestions` (assente = acceso, nessuna migrazione Room).
  - **Collaudo su dispositivi:** ramo e APK firmati (`app-debug-84414783.apk`, `app-prova-84414783.apk`) pronti per Tab S9 (§ 10.2) ed emulatore (§ 10.3), inclusi i copioni `seguiti`, `seguiti_lettura` e `lento`.

---

## 22. Collaudo Tab S9 (`T0–T8`), audit visivo/video e chiusura `DC-V1` / `DC-V2`

- **Emulatore `Medium_Phone` (tentativo `84414783`):** bloccato in P0 per instabilità del device hub / pressione `lowmemorykiller` sull'AVD `android-37.1` da 2 GB RAM (`hw.ramSize=2048`, 5/5 cadute dopo 40–100 s); pulizia E10 e rilascio `emu-lock.ps1` completati (`D:\pampai-build\f12-6b3\qa-emulatore\F6b3-collaudo-emulatore.md`).
- **Tab S9 (`R52X50DKRBW`, Android 17.0, `1600x2560`, APK `84414783` `debug` + `prova` R8):**
  - Tutti e 9 i passi **`T0..T8`** completati in ~13 min con **0 `FATAL`**, **0 `ANR`**, **0 `SEC-35`**, **0 testi chat in `logcat`** e rilascio pulito (`COPIONE=spento`, `uninstall --user 0` `Success`, `device_close(shutdown=false)`, 0 impostazioni toccate).
  - **Audit visivo/video offline** (`docs/piano-4.0/revisioni/F6b3-qa-tabs9-visivo.md`, 18 PNG `C0..C15` + video `V1-scorrimento.mp4` e `V2-rigenera.mp4` su 357 frame nativi):
    - **PASS** su onboarding (`C0`), pagina vuota + pillola modello (`C1`), domanda lunga compatta + codina P-83 + Markdown leggero + menu (`C2..C5`), scorrimento/risalita `0 px` in 3 s + pillola ↓ + P-67 (`C6..C6c`, `V1`), **Nota 16 taglio netto «Rigenera» senza salto da 440 px** (`V2`), logica C5 (`C7..C11`), «Riprendi l'ultima chat» (`C12..C13`), colonna `600 dp` (`C14`) e **`prova` R8** (`C15`).
    - Scovati **2 difetti reali in `.6b3`** (`DC-V1`, `DC-V2`), entrambi **già corretti nel commit `c88ea134`**:
      - **`DC-V1` (`ChatRoute.kt`):** spostati `ChatTurnTopClearance = 24.dp` in testa a ogni `fluidChatTurn` (e sopra `QueuedBubble`) con `itemSpacing = 2.dp` ed `extraBottomPadding = composerHeightDp + ChatTurnTopClearance`, così ogni turno ancorato (anche `index > 0` o con riga provenienza) resta sotto la sfocatura superiore mantenendo invariati i `26 dp` fra turni e lo stacco sopra il composer.
      - **`DC-V2` (`AnswerChipRow.kt`):** `FollowUpChip` avvolto in `Box` con `mergeDescendants = true` (`contentDescription`, `Role.Button`, `onClick`) + `clearAndSetSemantics {}` su `FluidChip`, eliminando la doppia lettura TalkBack («Suggerimento: X, X») e lo stato `[unchecked]`.
- **Verifica `--rerun` + rebuild APK (`pampai-6b3-dcv1-dcv2-apks-3`, `gradle-slots`, 178 s, exit 0):**
  - **65 / 65 verdi** su 6 classi (`ChatScrollPageTest` 15, `FollowUpsUiTest` 7, `AnswerOrderTest` 5, `NewChatFromHereTest` 16, `ChatPageTest` 18, `ChatRevealTest` 4).
  - `:app:assembleDebug`, `:app:assembleProva`, `:app:lintVitalProva`, `verificaMetodiDexDebug` (max PampAI **11.280**) e `verificaMetodiDexProva` (max PampAI **6.328**): **tutti verdi**.
- **APK firmati finali (commit `c88ea134`, verificati `apksigner verify --verbose`, v3 = `true`, 1 firmatario):**
  - `D:\pampai-build\f12-6b3\consegna\app-debug-c88ea134.apk` — **135.679.296 byte** — SHA-256 `dd79ad555fa4a8cb02278dfcf6c94086784043e47ffd255d4169f826809131e8`
  - `D:\pampai-build\f12-6b3\consegna\app-prova-c88ea134.apk` — **19.726.626 byte** — SHA-256 `8eba2557d8dd27232200c09032eab4dab2ea06a6dcc619209865e4fe4040d8c3`
- **Mini-verifica dal vivo su Tab S9 (`R52X50DKRBW`, 14/12 06:36–06:40 CET, `app-debug-c88ea134.apk`):** **100% PASS** (`D:\pampai-build\f12-6b3\qa-tabs9-fix\C7-dopo-fix.png` e `C7-snap-dopo-fix.txt`):
  - **`DC-V1` confermato:** sul turno 2 (`index = 1`) la domanda «Dimmi che meteo fa e cosa posso fare» si posa nitida ~24 dp sotto `Qwen 3.8 27B`, interamente fuori dalla sfocatura progressiva superiore, con codina P-83 nitida.
  - **`DC-V2` confermato:** nell'albero accessibile Android reale i 3 suggerimenti espongono `[button] "Suggerimento: Fammi un esempio"`, `[button] "Suggerimento: E per domani?"`, `[button] "Suggerimento: Spiegalo più semplice"` — zero doppia lettura e zero `[unchecked]`.
  - **Pulizia:** `COPIONE=spento`, `uninstall --user 0 dev.pampa.pampai.debug` (`Success`), `device_close(shutdown=false)`, `dev.pampa.pampai` release intatta, 0 impostazioni toccate.
- **Stato finale `.6b3`:** **COMPLETATA IN LOCALE** su `f12/6b3-domanda-scorrimento` (niente push, Room v15 invariato); pronta per l'unione su `main` al momento dell'adozione ufficiale di Fluid Engine 4.0 R38.
