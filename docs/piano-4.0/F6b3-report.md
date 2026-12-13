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
