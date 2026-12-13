# Brief · F12.pampai.6b3 — La domanda e lo scorrimento

> **Riquadro dell'orchestratore (vale sopra il resto del brief):**
> - **Stato dell'engine (tappa 5 agganciata dall'orchestratore, 13/12):** `main` resta sulla **R36**
>   (`9ef28de445ab9ddf9c867226cbbfad3e2a9e6981`). In questo worktree (`D:\t3-worktrees\pampai\f12-6b3`) è installata
>   con `engine-install.ps1` l'**anteprima R38 + C-6b3** (`engine-doctor.ps1` OK, `engine/ENGINE_VERSION` = `4.0.0-dev`,
>   `git -C engine rev-parse HEAD` = `35bafaddc529c5329f5ecae57abae5e5f8b503af`, `HEAD^{tree}` =
>   `9301b4a2e3d4d805476e1be4cc495eb5ac6fd37e`) — **solo locale, niente push**.
>   Tutte le 10 correzioni di `D:\pampai-build\engine-anteprima\risposte-6b3.md` sono dentro `35bafadd`:
>   - **Q-1 A + P-83 (la codina NON si perde più!):** `FluidBubbleDefaults.neutralColors()` è ora il grigio neutro di
>     PampAI (`onSurface` al 9,5% sopra `background`), e **`tail = true`** su `FluidUserBubble`, `FluidQueuedBubble` e
>     `FluidLiveBubble` (con `shape = FluidBubbleDefaults.TailShape`, `glass = false`) disegna la codina sporgente
>     speculare in RTL; `FluidBubbleDefaults.SurfaceTestTag` identifica la superficie nelle prove.
>   - **E-1/E-2/E-3/E-9/E-10:** `fluidChatTurn` e `revealTurn` cercano l'ancora per chiave e sottraggono gli item dopo
>     il turno (tastiera come item e coda restano item); `revealTurn` ha tetto 5 s + `cancelReveal()` + `awaitingTurn`;
>     usare `androidx.compose.ui.test.junit4.v2.createComposeRule()` dove utile per `FluidScreen`.
>   - **E-4:** `FluidAssistantBubble.below` sta *prima* di `actions` → la fila chip/seguiti resta in fondo ad `actions`.
>   - **E-5/E-6:** con `followUps = 0`, `ChipParser` toglie sempre `[[segue:…]]` fuori dal codice e non crea mai chip
>     `segue` (mantenere comunque `AriaChips.accepts` stretto).
>   - **E-8:** `expanded`/`onExpandedChange` facoltativi, clic etichettato e testo intero per TalkBack; usare `messageKey`
>     univoco per conversazione anche su `"live"` e `"coda-$i"`.
>   - **P-84 (D8):** fuori da questa anteprima → tenere `suggestionCapsule` in `ChatMessages.kt`.
>   - **Breaking dalla R36 (commit 5b minimo):** `ProviderId.MISTRAL` (P-37), `ModelKind.IMAGE` (P-33, e `setModel("")`
>     per router automatico se usato), `P-60` (`AskInput.chipTypes` se PampAI usa tipi propri). Non toccare i ripieghi
>     `.6b1`/`.6b2` (P-43, P-44, P-72, P-82…).
> - **La base è la testa di `main` all'apertura del ramo**: il commit di questo brief corretto, sopra `9438fb6`.
>   Rispetto a `2712adb` ci sono solo documenti (P-80, il piano, questo brief), quindi le righe di codice citate qui
>   valgono uguali. Dentro c'è la `.6b2` unita (`41ccf92`, Room **v15**, D-G1) sull'Engine **R36**
>   `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981`. **`main` resta sulla R36** finché l'orchestratore non adotta la R38.
> - **Il ramo `f12/6b3-domanda-scorrimento` va su `main` solo all'adozione della R38**, non prima: le tappe 6–8 usano
>   l'anteprima della R38 (P-45, P-63, P-46, P-67), che `main` non ha.
> - **Il passaggio all'anteprima (tappa 5) lo fa l'orchestratore.** Chi implementa finisce le tappe 1–4 sulla R36, poi
>   controlla se l'anteprima è nel worktree (come dice la riga qui sopra). **Se non c'è, si ferma**, lo scrive nel report e
>   chiude il turno. Non installa niente nell'engine.
> - **Si lavora solo sul PC**, nel worktree `D:\t3-worktrees\pampai\f12-6b3`, build in `D:/pampai-build/f12-6b3`. **Niente
>   push.** Gradle solo dalla coda `gradle-slots`.
> - **I collaudi del § 10 (emulatore `Medium_Phone` e Tab S9) li fa partire l'orchestratore** con agenti a parte, dopo la
>   consegna: chi implementa prepara i copioni e gli APK, e non usa dispositivi né emulatori.
> - **I ritocchi grafici di Alessio e la `.6b2` non regrediscono** (elenco al § 11.2). Il limite D-B2 (in orizzontale con
>   la tastiera il velo copre il campo, P-77) resta fuori.
> - **Le domande del § 13 sono chiuse** (Alessio, 13/12): **Q-1 A**, **Q-2 A**, **Q-3 A**, tutte le raccomandate; **i punti del § 14** li
>   chiede all'engine prima della tappa 6. Finché non c'è risposta vale la raccomandazione scritta lì.

- **Pacchetto:** 3 di 3 della `.6b` («La chat rifatta»), dopo la `.6b1` (la pagina, la risposta e l'aptica) e la `.6b2`
  (le azioni, con la `.6b2-bis` «Nuova chat da qui»), prima della `.6c` (il campo). Il perimetro è la sezione
  «F12.pampai.6b3 · La domanda e lo scorrimento» del § 5 di `piano.md` e il § 3 di `esplorazione/03-piano-chat-moderna.md`
  (C11, C2, C5, C6, l'ordine sotto una risposta). Le decisioni di Alessio in `esplorazione/decisioni-chat-9-12.md`
  **vincolano**: qui contano **DC-1** (la domanda in cima, in Markdown, compatta; lo schermo che segue e si ferma a ogni
  risalita) e **DC-2** (suggerimenti solo con un passo utile, due o tre, che si spengono); restano **DC-3** (niente «Pensa
  di più») e **DC-4** (niente pollici). La direzione visiva è quella del § 3.4 del piano e di `esplorazione/aria-minimale.md`
  (riga `.6b3`: «P-63 deve mantenere una forma personalizzabile e il fondo neutro per domanda viva, salvata e in coda. Con
  P-45 e P-67 provare crescita, risalita e tastiera. Suggerimenti solo quando portano a un passo utile.»).
- **Ramo / worktree:** `f12/6b3-domanda-scorrimento`, worktree `D:\t3-worktrees\pampai\f12-6b3` (lo crea l'orchestratore da
  la testa di `main`), build `D:/pampai-build/f12-6b3`. Solo PC, niente push.
- **Room:** **resta alla v15.** La `.6b3` non tocca lo schema (§ 6 del piano, PA-14): nessuna tabella, colonna, indice,
  migrazione o `*.json` nuovo; `core-assistant/schemas/` non cambia. I suggerimenti di seguito si salvano nella colonna che
  c'è già (`messages.chipsJson`, § 3.4). **Una chiave nuova nel DataStore** di PampAI: `follow_up_suggestions`
  (booleana, **di serie accesa**: chiave assente = accesa), § 3.7.
- **Vincoli immutabili** (quelli della `.6b2`, tutti):
  - NON modificare `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, `STATO.md`. L'anteprima della R38 la mette
    l'orchestratore (tappa 5).
  - NON leggere, stampare né loggare `local.properties` o segreti. **Nessuna chiave vera**: solo il servizio finto e i
    copioni (broadcast `dev.pampa.pampai.debug.COPIONE`); i copioni nuovi al § 10.1.
  - NON aggiungere permessi né provider nel manifest.
  - `AskInput(strictToolExecution = true)` resta in ogni domanda (`C/runtime/AssistantEngine.kt:892` e `:1661`); un
    suggerimento toccato passa da `send`, cioè dalla stessa strada, e una prova lo controlla (§ 9.8).
  - **Niente pollici** (DC-4) e **niente «Pensa di più»** (DC-3): `AnswerActionsTest` (DC-4/DC-3) resta verde.
  - **La guardia dei metodi del dex resta verde** (`verificaMetodiDex<Variante>`, `app/build.gradle:195–212`): il codice
    nuovo di `AssistantEngine` va in **funzioni sue**, non dentro le fasi di `answerTurn`.
  - Ogni nuovo metodo `@Test` ha il nome **sotto i 50 caratteri**.
  - Gradle solo da `gradle-slots` (`gradle_prepare`), `--max-workers=2`, `--rerun` sui test, lanciato da dentro il worktree.
  - **PampAI è l'app, Aria è il chatbot** nei testi (`brief-comune.md`).
- **Regole dell'engine**, come nella `.6b2`: angoli `ContinuousCornerShape`; colori da `MaterialTheme.colorScheme`;
  tipografia da `MaterialTheme.typography`; movimento solo da `FluidMotion`, «Riduci movimento» rispettato; **una
  vibrazione per momento**; menu `rememberFluidContextMenu` + `FluidContextAction`; fogli
  `FluidGlassModalPortal(presentation = Sheet)` (`engine-ui/…/ui/fluid/FluidGlassModalPortal.kt:260`).

**Percorsi abbreviati.** **C/** = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`, **F/** =
`feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`. Le righe di PampAI sono quelle della **base** scritta
nel riquadro: il suo codice è identico a `2712adb` (dopo ci sono solo documenti). Dove il brief dice «la base», vale questo.

- **Engine R36** (`engine/` a `9ef28de`, controllato qui): **FFB36** = `engine-ai-ui/…/aiui/chat/FluidFollowBottom.kt`,
  **BUB36** = `engine-ai-ui/…/aiui/chat/FluidChatBubbles.kt`, **UIF** = `engine-ui/…/ui/fluid/`.
- **Anteprima R38** (il codice non è su questo PC; firme e righe dall'estratto dell'engine
  `D:\pampai-build\engine-anteprima\api-6b3.md`, **EST**, letto con `git show` sui commit; «nessuna API di queste richieste
  cambia dopo `dc1dc4b6`», EST:14, quindi valgono fino a `cf4862a0`):
  - **FFB** = `engine-ai-ui/…/aiui/chat/FluidFollowBottom.kt` @ `dc1dc4b6` (P-45, P-67: pacchetto 5, `a91df67f`);
  - **FQ** = `engine-ai-ui/…/aiui/chat/FluidQuestion.kt` @ `dc1dc4b6` (nuovo, P-63: pacchetto 6, `804d016e`);
  - **BUB** = `engine-ai-ui/…/aiui/chat/FluidChatBubbles.kt` @ `dc1dc4b6`;
  - **FAM** = `engine-ai-ui/…/aiui/markdown/FluidAssistantMarkdown.kt` @ `dc1dc4b6`;
  - **CP** = `engine-ai/…/ai/orchestrator/ChipParser.kt` (nuovo; P-46 dati @ `a6e959b1`, pacchetto 1 `8d491636`; le righe
    dopo P6 @ `dc1dc4b6`); **ORC** = `AiOrchestrator.kt`, **AST** = `AssistantState.kt`, **CONV** = `Conversation.kt`,
    tutti in `engine-ai/…/ai/orchestrator/` @ `a6e959b1`.

  Quando l'anteprima è nel worktree, chi implementa **ricontrolla ogni firma** su file e riga e, dove non torna, lo scrive
  nel report prima di scrivere codice.

## Le richieste all'engine (la colonna principale è la R38)

L'engine ha consegnato P-45, P-63, P-46 e P-67 nel ramo della R38, non ancora una release (EST:18–26). La `.6b3` usa
l'anteprima. **Non c'è un ripiego sulla R36 da implementare**: la colonna di destra dice solo cosa succede alla linea di
taglio se l'anteprima tarda molto.

| Pezzo della `.6b3` | Richiesta | Con la R38 (si fa così) | Se l'anteprima tarda (solo linea di taglio) |
|---|---|---|---|
| la domanda in Markdown leggero e compatta (C11) | **P-63** | `FluidUserBubble(markdown = true, collapse = FluidBubbleCollapse(), shape, colors, glass = false, messageKey)` (BUB:139–140, FQ:70–89), anche per la domanda in coda e viva; via `AriaUserBubble` (§ 1) | resta la bolla della `.6b1` (`F/chat/AriaUserBubble.kt`) com'è: niente compattazione né Markdown fatti da PampAI |
| la domanda in cima, il seguito che si ferma a ogni risalita, la pillola ↓ (C2) | **P-45** | `fluidChatTurn(scroll, key)` (FFB:358), `scroll.revealTurn(key)` (FFB:270), `scroll.following` (FFB:128), `jumpToEndAndFollow()` (FFB:279); la pillola la disegna PampAI (§ 2) | resta la regola della R36 (FFB36:74–90) e il recupero di `F/chat/ChatFollow.kt`; niente pillola né domanda in cima |
| l'ultima fila sotto la risposta non coperta, i due movimenti istantanei | **P-67** | nessuna API nuova: la molla del seguito ricalcola il fondo (EST:279–293); PampAI toglie il suo recupero se le sue prove lo confermano (§ 2.5) | resta il recupero di `ChatFollow` |
| i suggerimenti di seguito (C5) | **P-46** | `AskInput.followUps` (ORC:124/:233), `AskResult.followUps` (ORC:57/:81), `Done.followUps` (AST:112/:132), `fluidAssistantMarkdownOptions(followUps)` (FAM:26), lo slot `below` (BUB:349–350); la regola e il filtro di PampAI (§ 3) | la regola, il filtro, la chiave e la riga del prompt restano **spenti** (`FollowUpPolicy.AVAILABLE = false`): niente di visibile; C5 dopo la R38 (piano § 5) |
| l'accessorio prima del tasto finale | P-70 | **non si usa**: è del campo, nella `.6c` (EST:297–368) | — |

**Le firme vecchie** di `FluidUserBubble`, `FluidQueuedBubble`, `FluidLiveBubble` e `FluidAssistantBubble` restano nascoste
per la compatibilità binaria (EST:189–193, :258): le chiamate per nome di PampAI compilano. **Gli altri pezzi della
R38** dentro l'anteprima (P-43 la bolla selezionabile, P-44 i colori del codice, P-60 il codice coi `[[…]]`, P-66, P-68,
P-69, P-72, P-75, P-76, P-77) **non sono della `.6b3`**: i ripieghi della `.6b1` e della `.6b2` che li aspettano
(«Seleziona testo», `AriaChips.repair`, la protezione del codice in linea, la riga della provenienza di P-82, il «+»…)
restano come sono; li toglie la sottofase dell'adozione della R38, che scrive l'orchestratore.

## L'ordine di consegna e la linea di taglio

Il piano stima 2¼. Con le note della `.6b2`, la lista che passa da un item per messaggio a un item per turno
(`fluidChatTurn`) e l'ordine sotto la risposta, la stima è **circa 3**. Si consegna a **tappe**, ognuna con un commit e la
suite dei moduli toccati verde. **Prima le tappe che stanno sulla R36**, poi il passaggio, poi quelle della R38:

1. **Le note aperte** (§ 7): TalkBack della riga della provenienza (il titolo una volta, l'etichetta e `onClickLabel`, la
   partenza cancellata detta), N-2, la nota 6 della verifica 3 («Leggi» su una fermata), la matita (nota 17), D8, N-T2 al
   PC. Sulla R36. **¼**
2. **La pagina vuota (C6) e la larghezza di lettura (O3)** (§§ 4, 6). Sulla R36. **¼**
3. **I suggerimenti in `core-assistant`, spenti** (§§ 3.1–3.4, 3.7): la regola (quando), il filtro (quali), la riga del
   prompt e la misura del tetto, i seguiti separati dai chip nel modello e nel salvataggio, la chiave del DataStore e la
   riga delle impostazioni, **tutto dietro `FollowUpPolicy.AVAILABLE = false`**. Sulla R36. **½**
4. **L'ordine sotto una risposta e i copioni** (§ 5, § 10.1): la fila dei chip in fondo, al più una card, i copioni
   `seguiti`, `seguiti_lettura`, `lento`. Sulla R36. **¼**
5. **Il passaggio all'anteprima della R38** (§ 8): lo fa l'orchestratore. Chi implementa controlla, poi lancia la suite
   intera sull'anteprima e fa solo gli adattamenti minimi in un commit a parte. **Se l'anteprima non c'è, si ferma qui.**
6. **La domanda (C11, P-63)** (§ 1). **½**
7. **Lo scorrimento (C2, P-45, P-67)** (§ 2): i turni, la domanda in cima a ogni invio partito (non a quelli in coda,
   `onStarted`), la pillola ↓, il recupero di PampAI tolto se P-67 basta, la nota 16; le prove sulla pagina vera o, se non
   si pilota, su una lista di prova coi pezzi veri. **¾ abbondante**
8. **I suggerimenti accesi (C5, P-46)** (§§ 3.5, 3.6, 3.7): `AVAILABLE = true`, `AskInput.followUps`, i `segue` tolti
   sempre da chip e testo, il salvataggio, la fila unica, il primo tasto, l'interruttore visibile. **½**
9. **Il collaudo** (§ 10): APK e copioni pronti; lo fa partire l'orchestratore.

**La linea di taglio.**
- **Se l'anteprima tarda molto:** le tappe 1–4 stanno in piedi da sole sulla R36 e non lasciano niente di mezzo fatto (i
  suggerimenti sono spenti e invisibili). L'orchestratore può aspettare, o unire le tappe 1–4 su `main` (R36) come
  **`.6b3-a`**, con un collaudo breve (E1 solo la riga della provenienza, E2 solo la pagina vuota e la riga a capo, E8 se si
  può, T1, T6 e T7 del Tab). C11, C2 e C5 aspettano la R38: **nessuna bolla compatta, nessuna regola di scorrimento e nessun
  suggerimento fatti da PampAI** (decisione dell'orchestratore del 13/12: niente ripieghi da buttare).
- **Se dopo il passaggio il tempo non basta:** la tappa 8 (C5) passa a una consegna **`.6b3-bis`** sullo stesso ramo, col
  suo collaudo breve (T5 del Tab, E1 solo i suggerimenti, E9), **senza toccare la `.6c`**; `AVAILABLE` resta falso e
  l'interruttore resta nascosto. Le tappe 6 e 7 sono il minimo della `.6b3` con la R38.
- **Se una tappa si blocca su un difetto dell'anteprima**, si scrive nel report con file e riga dell'anteprima, e
  l'orchestratore decide (taglio come sopra, o richiesta all'engine).

---

## 0. Cosa vede Alessio alla fine

Mandi una domanda e **la domanda sale in cima**, sotto la barra; la risposta si scrive sotto e la leggi dall'inizio. Una
domanda lunga si **compatta** in tre righe con la sfumatura e «Mostra tutto», e si apre e si richiude toccandola; il
grassetto e il `codice` si vedono, `2*3*4` resta `2*3*4`. Quando la risposta arriva in fondo allo schermo **lo schermo la
segue**; **se risali anche di pochi pixel si ferma** dove stai guardando, e compare la pillola **↓**: toccandola, o tornando
in fondo col dito, riprende a seguire. Su «Rigenera» la lista non salta più di colpo: la domanda resta in cima e la versione
nuova si scrive sotto. A risposta finita, **solo quando c'è un passo utile**, in fondo alla risposta compaiono **due o tre
suggerimenti** dopo i chip d'azione, in una fila sola; spariscono appena scrivi, e non compaiono mai dopo una lettura del
web, dello schermo, delle notifiche o di un allegato, a voce o dopo un errore; si spengono da Impostazioni. Sotto la
risposta l'ordine è sempre lo stesso: testo, ricevute, azioni, al più una card, i chip. La **pagina vuota** ha la Perla
grande, il saluto per l'ora e quattro suggerimenti: due generali, uno dalle app collegate e **«Riprendi l'ultima chat»**,
senza titoli né ricordi. Sul tablet la risposta sta in una colonna di lettura comoda. TalkBack legge il titolo della chat
una volta sola.

---

## 1. La domanda (C11, P-63)

### 1.1 La bolla dell'engine al posto di quella di PampAI

Oggi la domanda è `AriaUserBubble` (`F/chat/AriaUserBubble.kt`, «Ripiego P-63: si toglie quando FluidUserBubble ha forma e
vetro»), usata in quattro punti: `UserBubble` (`F/chat/ChatMessages.kt:173–224`), la domanda di `LiveBubble`
(`ChatMessages.kt:651–656`), «Dalle app» (`F/assist/AssistFileChatRoute.kt:415`); la domanda in coda è ancora
`FluidQueuedBubble` dell'engine con la forma della R36 (`ChatMessages.kt:239–242`). Con la R38 passano **tutti** a
`FluidUserBubble` / `FluidQueuedBubble` (BUB:139–140, :181–182) con gli stessi parametri, così domanda salvata, viva e in
coda hanno la stessa forma e il passaggio dall'una all'altra non si vede:

| Parametro | Valore | Note |
|---|---|---|
| `markdown` | `true` | il Markdown leggero (§ 1.4); **`false` in «Dalle app»**: la domanda viene da un'altra app, resta testo semplice come oggi |
| `collapse` | `FluidBubbleCollapse()` | i valori di serie: oltre 6 righe o 400 caratteri, 3 righe in anteprima (FQ:70) |
| `shape` | `FluidBubbleDefaults.TailShape` | 22/22/22/6, l'angolo stretto a `bottomEnd`, in RTL a sinistra (FQ:80) |
| `colors` | `AriaQuestion.colors()` | i colori di oggi, § 1.2 e domanda Q-1 del § 13 |
| `glass` | `false` | la domanda neutra senza vetro dell'11/12 (aria-minimale: «il vetro appartiene ai comandi flottanti») |
| `messageKey` | `message.id` (salvata), `"live"` (viva), `"coda-$index"` (in coda) | lo stato «compatta / aperta» si salva per chiave (EST:91, :203) |
| `links` / `onLinkClick` | `true` / `null` (il gestore di sistema, come le risposte); **`false` in «Dalle app»** | sul Tab i link non si toccano mai |
| `actions`, `extraAccessibilityActions`, `attachments`, `below` | quelli di oggi (`ChatMessages.kt:186–222`) | Copia, Modifica e rinvia, le versioni per TalkBack, le miniature, le frecce e la matita |
| `strings` | `AriaChatStrings` (`F/chat/AriaStrings.kt:24–30`) | **in tutti e quattro i punti**, come oggi la coda (`ChatMessages.kt:241`): il valore di serie di `FluidUserBubble` è `FluidChatStrings.of(fluidLanguage())` (EST:123), un'altra istanza, e le parole di «Mostra tutto» / «Mostra meno» verrebbero di lì |

- **Via `F/chat/AriaUserBubble.kt`** (forma, coda disegnata, chiave di semantica `ariaUserBubble`). Le prove che la usano
  si aggiornano: `ChatBubblesTest`, `ComposerPopoverTest`, `AssistChatAlignTest` (oggi leggono `AriaUserBubbleKey` o
  `AriaUserBubbleShape`).
- **Come le prove trovano la bolla.** **Non** con un tag sul `modifier`: in `FluidUserBubble` il `modifier` va sulla `Column`
  esterna a tutta larghezza, che contiene anche `below` (BUB36:148; nella R38 i parametri nuovi sono «aggiunti in coda»,
  EST:109, quindi è probabile che resti così), mentre la forma che si vede è una `Column` interna senza modificatore
  dell'app (BUB36:152–160). Un tag sul `modifier` misurerebbe la riga intera e farebbe cadere
  `userBubbleSameActionsShapeAndWidth` (la larghezza ≤ 86 %, `ChatBubblesTest.kt:83–84`), `pencilSitsBelowOnlyOnLastQuestion`
  (`:129–130`) e la misura della matita (§ 1.5). La bolla si trova **dal nodo che porta le azioni personalizzate** (Copia,
  Modifica e rinvia: la `Column` interna con `customActions`), oppure dal genitore del nodo del testo. Se nell'anteprima
  nessuno dei due è stabile, lo si scrive come nota per l'engine (un tag o un parametro per la superficie della bolla) e le
  prove usano il nodo del testo.
- **Come le prove leggono il colore.** Sui **pixel**: `captureToImage()` del nodo della bolla, il colore al centro di una
  zona senza testo, confrontato con `AriaQuestion.colors().container` entro una tolleranza di 2 per canale (come le catture
  del § 1.2). Confrontare il parametro con la funzione che lo produce non prova niente; oggi
  `neutralQuestionKeepsItsSurfaceAboveGlass` legge il colore disegnato attraverso la semantica (`AriaUserBubble.kt:65`), che
  con la bolla dell'engine non c'è più.
- **`AriaQuestion`** (nuovo, `F/chat/AriaQuestion.kt`): `colors()` = `FluidBubbleColors(container =
  onSurface.copy(alpha = 0.095f).compositeOver(surfaceContainerLowest), content = onSurface)`, lo stesso conto di
  `AriaUserBubble.kt:53` (FQ:76 per `FluidBubbleColors`), e i parametri comuni della tabella in una funzione sola, così i
  quattro punti non divergono.
- **Copia** copia `message.text` com'è (`ChatMessages.kt:187`): la bolla non cambia il testo (EST:201). Così anche
  «Modifica e rinvia» e il file di «Condividi» (`C/chat/ChatMarkdownExport.kt`).

### 1.2 La forma e i colori: il confronto prima (domanda Q-1)

`esplorazione/aria-minimale.md:82–85` chiede di **confrontare** `TailShape` e `neutralColors()` con la coda della prova
prima di passare. Le differenze che si vedono già dal codice:
- **il colore**: `neutralColors()` è `surfaceContainerHigh` / `onSurface` (FQ:88–89), che nel tema Fluid ha il 5,5 % di
  tinta d'accento (`engine-ui/…/ui/theme/FluidTheme.kt:850`); la domanda dei ritocchi è `onSurface` al 9,5 % sul fondo
  opaco (`AriaUserBubble.kt:53`, «il colore del testo a bassa opacità sul fondo opaco», aria-minimale riga 25), cioè grigia;
- **la coda**: `AriaUserBubble` dipinge una codina morbida che sporge oltre l'angolo (`questionTail`,
  `AriaUserBubble.kt:89–103`), un disegno **fuori** dalla forma; `TailShape` è l'angolo stretto di 6 dp. Senza vetro la
  bolla dell'engine è solo `background(color, shape)` (EST:107): il pennello che dipinge oltre l'angolo c'è solo per il
  vetro (`questionSurface`, con `glass = true`). Dall'esterno la codina non si rifà, perché il `modifier` copre tutta la
  riga (§ 1.1). **Quindi con Q-1 A la codina si perde**, finché l'engine non la dà come opzione della bolla.

**La codina: eccezione accettata.** La perdita della codina è l'**unica eccezione** alla regola «i ritocchi non regrediscono»
(§ 11.2): resta l'angolo stretto di 6 dp dal lato di chi parla. **Non** si tiene `AriaUserBubble` come ripiego (la decisione
del 13/12 è niente ripieghi). La **richiesta all'engine** (il numero P-… lo dà l'orchestratore) è fra le note del § 12: in
`FluidUserBubble`, `FluidQueuedBubble` e `FluidLiveBubble`, **un'opzione per la codina che sporge** (la forma di
`questionTail`, dipinta dal lato di chi parla e specchiata in RTL) anche senza vetro. Nella tappa 5 si rilegge la ricetta
della scheda: se il «raccordo da 6 dp» (EST:196) è proprio la codina, si usa e l'eccezione cade.

**Come si fa, all'inizio della tappa 6:** due catture Robolectric affiancate (`ChatScreenshots.kt`), la bolla di oggi (il
codice della base) e `FluidUserBubble` con `TailShape` e `AriaQuestion.colors()`, in chiaro e in scuro, con una riga, tre
righe e compatta; il colore misurato al centro della bolla e i pixel dell'angolo nel report. Vale **Q-1 A** (§ 13):
`TailShape` con i colori di oggi. Le catture vanno all'orchestratore, che le mostra ad Alessio con la perdita della codina.

### 1.3 Compatta

Lo fa l'engine (P-63); PampAI controlla con le prove (§ 9.6) che:
- oltre 6 righe **o** 400 caratteri la bolla mostra 3 righe con la sfumatura e «Mostra tutto»; sotto la soglia è intera;
- **il tocco** sulla bolla apre e richiude; **la pressione lunga** apre ancora il menu (Copia, Modifica e rinvia); il tocco
  sulla risposta (la riga delle azioni della `.6b2`) resta un'altra cosa;
- lo stato resta girando lo schermo (per `messageKey`), si azzera cambiando conversazione;
- TalkBack ha l'azione «Mostra tutto» / «Mostra meno» e lo stato (le parole sono i campi di `FluidChatStrings` della R38,
  presi da `AriaChatStrings` che la bolla riceve: la prova le legge di lì, non le scrive a mano; se `AriaChatStrings` non
  li sovrascrive, valgono quelli di serie dell'italiano, e lo si scrive);
- con «Riduci movimento» niente altezza animata;
- con gli allegati (le miniature) e con `below` (le frecce e la matita) la bolla resta giusta;
- **la domanda lunga che sale in cima (§ 2.2) è compatta**, quindi lascia vedere l'inizio della risposta (prova d'uscita del
  piano).

### 1.4 Il Markdown leggero

Con `markdown = true` la bolla usa `FluidMarkdownOptions(softBreak = "\n", links = links, lightweight = true)` (EST:187;
`FluidMarkdownParser.kt:93–99` della R38): grassetto, corsivo che abbraccia una parola, codice in linea e a blocchi,
elenchi, citazioni, link; **niente titoli, righe, tabelle né enfasi dentro le parole**. `2*3*4` e `snake_case` restano come
sono; una riga che comincia con `#` resta testo. Una domanda **mentre arriva da «Condividi con Aria»** o dalla coda resta
quella che è: la bolla non cambia mai il testo salvato.

### 1.5 La matita (nota 17 del Tab S9 della `.6b1`) — tappa 1

La matita «Modifica e rinvia» sotto l'ultima domanda con versioni (`ChatMessages.kt:217–222`) rientra di circa 16 dp dal
bordo della bolla (`revisioni/F6b1-qa-tabs9-visivo.md:80`): il bersaglio di `FluidSmallAction` è di 48 dp con l'icona di
18 dp al centro, quindi l'icona sta 15 dp dentro. **Il disegno dell'icona finisce al bordo della bolla**: la riga di `below`
si sposta verso la fine di (48 − 18) / 2 = 15 dp (specchiata in RTL); il bersaglio resta di 48 dp e sporge nel margine della
pagina (24 dp). Si fa nella tappa 1 sul `below` di oggi, e resta uguale quando `below` passa a `FluidUserBubble`.

### 1.6 In coda, viva, «Dalle app»

- **In coda:** `FluidQueuedBubble(text, onCancel, attachmentCount, strings = AriaChatStrings, markdown = true, collapse,
  shape, colors, messageKey = "coda-$index", glass = false)` (BUB:181–182). «In coda» e la X restano dell'engine.
- **Viva** (la prima domanda di una chat nuova, in `LiveBubble`): `FluidUserBubble` coi parametri della tabella,
  `messageKey = "live"`, `strings = AriaChatStrings`, solo l'azione Copia come oggi (`ChatMessages.kt:654`).
- **«Dalle app»** (`AssistFileChatRoute.kt:415`): `markdown = false`, `links = false`, `strings = AriaChatStrings`, la stessa
  forma e gli stessi colori, `collapse` sì. Nessun'altra modifica a «Dalle app» (né scorrimento né suggerimenti: P-45 lì è facoltativa).

---

## 2. Lo scorrimento (C2, P-45, P-67)

### 2.1 Cosa fa l'engine, e cosa resta a PampAI

Con la R38 (EST:34–36): con `fluidChatTurn(scroll, key)` **domanda e risposta stanno in un solo item**;
`scroll.revealTurn(key)` all'invio porta la domanda sotto la barra, la risposta riempie lo spazio libero e poi la lista
segue il fondo; **una risalita anche di pochi pixel sospende il seguito**; si riparte tornando entro 48 dp dal fondo, con una
domanda nuova o con `jumpToEndAndFollow()`; lo stato si legge da `scroll.following`. `distanceToEnd()` non conta lo spazio
libero (FFB:649). Il `Saver` tiene anche l'ancora (FFB:295). A PampAI restano (EST:76–80): **la pillola ↓**, **le chiavi
stabili dei turni**, **la chiamata a `revealTurn` all'invio**, **il padding in fondo pari al composer vero**. La ricetta è
nella scheda della R38, `skill/fluid-engine/references/moduli/ai-ui-chat.md`, «La domanda in cima (R38, P-45)» (riga 75) e
«Trappole» (EST:68–72): **chi implementa la legge per intera prima di scrivere la tappa 7**.

### 2.2 I turni: un item per domanda e risposta

Oggi la lista ha un item per messaggio, con la chiave del posto `slotKey(message)` = `"slot-${parentId ?: 0}-${role}"`
(`F/chat/VersionSwitcher.kt:138`; `ChatRoute.kt:526–574`). Diventa:

- **`chatTurns(messages)`** (nuovo, puro, `F/chat/ChatTurns.kt`): il cammino mostrato diviso in turni, `ChatTurn(question:
  Message?, answer: Message?, key: String)`; **la chiave è quella del posto della domanda: `turnKey(question.parentId)` =
  `"turn-${parentId ?: 0}"`**. È stabile come `slotKey`: le versioni di una domanda («Modifica e rinvia») e quelle della
  risposta («Rigenera», le varianti) hanno lo stesso padre, quindi restano nello stesso item e si scambiano dentro
  `MessageSlot` (`VersionSwitcher.kt:103`) col taglio e la dissolvenza della `.6b1`. Una risposta senza domanda nel cammino
  (non dovrebbe succedere) fa un turno da sola; una domanda senza risposta ancora, un turno con la sola domanda.
- **La lista:** per ogni turno `fluidChatTurn(scroll, key = turn.key) { … }` (FFB:358), dentro la domanda, uno `Spacer` di
  **26 dp** (lo spazio di oggi fra due item, `itemSpacing = 26.dp`, `ChatRoute.kt:427`) e la risposta, ognuna nel suo
  `MessageSlot` come oggi. Il primo turno tiene lo `Spacer` di 24 dp sopra se non c'è la riga della provenienza
  (`ChatRoute.kt:531`). **Nessun `contentType`**: la firma di `fluidChatTurn` non lo ha (EST:51, FFB:358), e non si
  inventa.
- **La chat nuova:** l'item `"live"` (`ChatRoute.kt:576–578`) diventa `fluidChatTurn(scroll, key = "turn-0")` con
  `LiveBubble` dentro: **la stessa chiave** del primo turno salvato, così quando Room scrive la conversazione l'item resta lo
  stesso e la lista non salta. Dentro `LiveBubble` lo spazio fra domanda e risposta passa da 20 dp
  (`ChatMessages.kt:650`) a **26 dp**, uguale ai turni salvati [O].
- **Restano item normali:** l'avviso remoto, la riga della provenienza, il saluto, le domande in coda (`"coda-$index"`) e
  l'ultimo item alto quanto la tastiera (`KEYBOARD_ITEM_KEY`, `ChatRoute.kt:585–587`).
- **Tutti i turni o solo l'ultimo?** La forma più semplice e stabile è un `fluidChatTurn` per **ogni** turno. Se la scheda
  dice di usarlo solo per il turno nuovo e lasciare i messaggi storici in item loro (EST:78: «chiavi stabili e salvabili per
  ogni turno e per i messaggi storici»), si segue la scheda e si scrive la scelta nel report. Punto **E-3** del § 14.
- `FluidFollowBottom(scroll)` resta composto **una volta sola, fuori dagli item** (trappola della scheda, EST:72): oggi lo
  fa `ChatFollow` (`ChatRoute.kt:230`, `F/chat/ChatFollow.kt:78`).

### 2.3 La domanda in cima: `revealTurn` a ogni domanda che parte

`scroll.revealTurn(key)` (FFB:270) **al posto di `scroll.revealLatest()`**, che nella R38 «toglie l'ancora e va in fondo»
(FFB:260) e non si usa più nella chat. La chiave si calcola **prima** di chiamare la `ChatViewModel`, perché la domanda è
asincrona e il ramo può cambiare intanto:

| Da dove parte | Oggi | La chiave |
|---|---|---|
| Invio dal campo (`onSend`), **partito subito** | `ChatRoute.kt:360` | `turnKey(foglia)`: la foglia è l'ultimo messaggio mostrato (`state.messages.lastOrNull()?.id`, `0` in una chat nuova) |
| «Modifica e rinvia» (stesso `onSend`, `edit != null`), **partito subito** | `ChatRoute.kt:349–355` | `turnKey(target.parentId)` |
| «Rigenera», «Chiedi a ‹servizio›», le varianti | `ChatRoute.kt:298–299`, `:318` | `turnKey(domanda.parentId)`, dove la domanda è il genitore della risposta (`message.parentId`) cercato in `state.messages` |
| Un suggerimento della pagina vuota | `ChatRoute.kt:521` | `"turn-0"` |
| Un suggerimento di seguito (§ 3.6) | — | `turnKey(foglia)` |
| **Una domanda in coda, quando parte davvero** (anche quella di un invio o di «Modifica e rinvia» fatti con Aria al lavoro) | — (oggi nessuno scorrimento) | [O] `turnKey(nuova.parentId)`, **solo se `scroll.following.value` è vero** quando la sua domanda compare in Room: chi sta rileggendo più in alto non viene spostato |

- Solo se la domanda è stata accettata (`send` e `editAndResend` tornano un `Boolean`), come oggi, **e solo se è partita
  subito, non in coda.** Oggi `send` torna `true` anche quando la mette in coda (`if (runtime.isBusy) queue.value = … else
  submitPrepared(…)`, `ChatViewModel.kt:1084`, poi `return true` a `:1091`), e così `editAndResend` (`:1745–1747`). Con Aria
  al lavoro la chiave della foglia è quella del turno che nascerà **dopo** la risposta in corso: chiamare `revealTurn`
  subito sposterebbe la lista quando la coda parte, anche se intanto chi legge è risalito. Per saperlo [O], `send` ed
  `editAndResend` prendono un parametro facoltativo **`onStarted: () -> Unit = {}`**, che la `ChatViewModel` chiama **solo**
  nel ramo in cui la domanda parte (`submitPrepared` riuscito), mai in quello della coda: la pagina ci mette
  `scroll.revealTurn(chiave)`. Il `Boolean` resta com'è, quindi gli altri chiamanti e le prove di oggi non cambiano (leggere
  `isBusy` prima di `send` non basta: fra il controllo e la coda `send` aspetta, `:1053–1080`). Una domanda in coda segue
  solo l'ultima riga della tabella.
- **Quando chiamarla.** Se `revealTurn(key)` accetta una chiave che non è ancora fra gli item (la domanda non è ancora in
  Room) si chiama subito; se no, la chiama un effetto quando la chiave compare fra gli item, con un tetto di 600 ms (come
  `FirstLayoutTimeoutMillis` della R38, EST:64). Punto **E-1** del § 14; la prova del § 9.7 copre il caso scelto.
- **Rigenera da una risposta di prima:** la versione nuova diventa l'ultima del ramo mostrato (i turni dopo escono dal
  cammino), quindi il suo turno è l'ultimo e `revealTurn` lo porta in cima. Nessun caso speciale.

### 2.4 Il seguito e la pillola ↓

- **La regola è dell'engine** (FFB:92 `FluidFollowRule.observe`, FFB:437–438): PampAI non scrive `scroll.follow` e non
  decide quando staccare o riagganciare.
- **La pillola** (nuovo, `F/chat/ChatJumpButton.kt`): un `FluidGlassIconButton` (`UIF/FluidGlassControls.kt:909`) rotondo con
  `FluidIcons.ArrowDownward` (`UIF/icons/FluidIconsOutline.kt:86`), nome per TalkBack **«Vai in fondo»** [O]. **Si vede ⇔
  `scroll.positioned && !scroll.following.value`** (`following` a FFB:128, EST:77; `positioned` è nella R36 a FFB36:116 e
  l'estratto non lo riporta: si ricontrolla nella tappa 5, § 8) e la lista ha almeno un turno; mai sulla pagina vuota.
  Il tocco: `scroll.jumpToEndAndFollow()` (FFB:279). La vibrazione è il `Tap` del tasto (una per momento).
- **Dove:** nell'`overlay` della `FluidScreen`, in basso al centro, **sopra il composer**, con la stessa catena di margini
  del composer (`ChatRoute.kt:463–473`: barra di sistema, tastiera, `bottomInset`) più l'altezza misurata del composer
  (`composerHeight`, `ChatRoute.kt:339`, `:469`) e 8 dp. Non copre mai il campo, il «+», l'anello, il microfono, la pillola
  «Modifico il messaggio» né, a tastiera aperta, la tastiera.
- **Entra ed esce** con una dissolvenza e una scala di `FluidMotion`; con «Riduci movimento» di colpo.

### 2.5 P-67 e il recupero di PampAI

`F/chat/ChatFollow.kt` ha due parti: il registro della `debug` (tag `ChatFollow`) e il **recupero del residuo**
(`FollowAtRestRule`, `:62–70`, e la `collect` di `:105–156`), scritto nella `.6b1` perché la R36 lasciava sopra il fondo la
crescita arrivata durante la molla (FFB36:220–233, 240 px misurati, `F6b1-report.md:1125–1128`). Con la R38 «la molla del
seguito ricalcola il fondo a ogni fotogramma» (EST:283). La frase «le risalite anche senza DragInteraction» (EST:287) è il
KDoc di una prova dell'engine (`R38P67FollowInputTest`), non una promessa del CHANGELOG.

- **Le prove che decidono sono le due della crescita**, non le altre. In `ChatFollowTest`:
  - `growthDuringAnimatedScrollEndsAtBottom` (`ChatFollowTest.kt:105–121`): la risposta cresce di ~110 dp durante la corsa
    animata (la frase d'errore e due file di tasti, KDoc a `:101–104`: è proprio il caso di **E-10**);
  - `growthWithKeyboardSlotReachesEnd` (`:123–139`), con l'item della tastiera.

  Si lanciano sull'anteprima **col recupero spento**, cioè montate con `FluidFollowBottom(scroll)` da solo invece di
  `ChatFollow(scroll)` (il parametro `local` di `mount`, `:59` e `:65`, lo fa già). Nella seconda la condizione sulla riga del
  registro di PampAI (`log.any { it.startsWith("torna in fondo da distanza=80dp") }`, `:136`) col recupero spento cade per
  forza: diventa `distance() == 0` e `scroll.follow`, e la riga del registro si controlla solo nella versione col recupero.
  **Se le due passano col recupero spento**, il recupero si toglie (`FollowAtRestRule` e la sua `collect`) e restano come
  prove del comportamento dell'engine nella chat; **se una cade**, il recupero resta e il report dice quale e perché.
- **La crescita va rifatta anche dentro un `fluidChatTurn`**, perché dalla tappa 7 è quello l'item che cresce: una terza
  prova con la stessa scena, la risposta dentro un turno ancorato con `revealTurn`, deve finire anch'essa col bordo basso
  sopra il fondo.
- **Le quattro prove `stopDescent`** (`engineStopKeepsPosition`, `userStopAfterGrowthStays`, `quickTouchDuringDescent`,
  `dragDuringDescentStays`, `:186–194`) controllano che il recupero **non** scatti (`log.none { … "torna in fondo" }`,
  `:173`): col recupero spento passano per forza, quindi **non** decidono niente su P-67. Restano finché il recupero resta,
  come prove che non scatta a sproposito; se il recupero si toglie, si tengono solo le loro parti sulla posizione e sul
  seguito.
- **Finché si decide, il recupero c'è anche nelle prove della domanda in cima** (§ 9.7.3, 9.7.4, 9.7.7): `ChatFollow`
  com'è nella pagina, recupero compreso. Il rischio da guardare: a fine corsa di `revealTurn`, con una distanza dal fondo
  sopra i 48 dp (lo spazio libero, l'item della tastiera), il recupero può chiamare `jumpToEnd()` (`ChatFollow.kt:66–70`,
  `:143–152`) e tirare giù la domanda. Se succede, il recupero si spegne mentre c'è un turno ancorato, o si toglie, e lo si
  scrive.
- **I due movimenti istantanei** della `.6b1` (`F6b1-report.md:1134–1148`; DC-1) diventano prove in `ChatFollowTest`:
  dal fondo, `performScrollToIndex(10)` (l'azione di TalkBack) → il primo indice resta 10 e il seguito è spento;
  `dispatchRawDelta(-90 dp)` → la distanza dal fondo resta 90 dp e la lista non torna giù. Sulla R36 cadevano perché lo
  spostamento si chiude fra due campioni. **Se sull'anteprima restano rosse**, si scrivono nel report col registro, come
  nota per l'engine accanto a E-10; **non bloccano la tappa 7** e restano escluse dal totale verde come oggi.
- **`requestReadingPosition(index, scrollOffset)`** (FFB:234, «sospende il seguito») è la strada dell'engine per un salto
  voluto dall'app: PampAI oggi non fa salti suoi, quindi non serve. Se un pezzo di PampAI deve portare la lista a un punto
  (per esempio il recupero, se resta), passa di lì e non da `scrollToItem`.
- **Il registro** resta (solo `debug`, mai testo dei messaggi) e dice anche `seguito spento` / `seguito acceso` letti da
  `scroll.following`, e `domanda in cima turno=<n>` quando PampAI chiama `revealTurn` (il numero del turno, non il testo).
  È la misura del collaudo (T3, E7).

### 2.6 Le cose che convivono con lo scorrimento

- **La tastiera.** Dalla `.6b1` la tastiera è l'ultimo item della lista (`KEYBOARD_ITEM_KEY`) e `extraBottomPadding` è il
  solo composer (`ChatRoute.kt:428–429`, `:582–587`; `F6b1-report.md:383–385`), per non ricomporre la pagina a ogni passo
  dell'animazione della tastiera. La scheda della R38 dice che «il padding in fondo deve essere l'altezza vera di composer,
  tastiera e barra» (EST:72). **Prima di cambiare qualcosa** una prova (§ 9.7, `questionOnTopWithKeyboard`): tastiera
  aperta, domanda mandata, la domanda sta sotto la barra **e si vede** sopra la tastiera, la risposta cresce e il fondo resta
  sopra la tastiera. Se passa, si resta come oggi. Se cade, si prova a passare la tastiera nel padding **solo** per la
  lista del turno ancorato, e si misura; se nemmeno così, ci si ferma e lo si scrive (punto **E-2** del § 14).
  **Robolectric non fa salire la tastiera** (KDoc di `keyboardItemLastAndWithoutSemantics`, `ChatPageTest.kt:311–314`):
  nella prova la tastiera si **simula**, in uno dei due modi che le prove hanno già: gli inset finti dell'IME di
  `simulateKeyboard(heightDp)` (`ComposerTestHost.kt:138–148`), che fanno crescere anche l'item della tastiera
  (`windowInsetsBottomHeight(ime)`), oppure, su una lista di prova, un item della tastiera di altezza fissa come in
  `ChatFollowTest` (`keyboardSlot`, `:69–76`). La pillola «sopra la tastiera» (§ 9.7.6) si prova allo stesso modo.
- **Le domande in coda** sono item dopo il turno: la stessa prova con una domanda in coda (lo spazio libero del turno non le
  copre).
- **La riga delle azioni che si apre sotto il campo** (N-T3, `F/chat/ChatReveal.kt`): resta; `ChatRevealTest` resta verde.
- **Dove girano le prove dello scorrimento (la pagina vera o una lista di prova).** Sulla R36 la pagina intera non si pilota
  in Robolectric: cade in `FluidFollowBottom.jumpToEnd` con «performMeasureAndLayout called during measure layout»
  (`F6b2-report.md:1230`), e per questo `ChatPageTest` ha solo una prova sul sorgente (`followBottomRunsOnTheScreenList`,
  `ChatPageTest.kt:299–308`). La R38 ha una prova dell'engine dentro `FluidScreen` (`R38P45FollowInScreenTest`, EST:74), e
  l'engine verifica il punto **E-9** anche con una prova. Due strade, decise **una volta**, all'inizio della tappa 7:
  - **la pagina si pilota** (lo dice la risposta a E-9, o lo mostra un primo tentativo): le prove del § 9.7 (3–7 e 10) e
    le due di N-T3 girano sulla **pagina vera** (`ChatRoute` con `ChatVmFixture`);
  - **la pagina non si pilota**: si usa il ripiego di N-T3 della `.6b2` (`ChatRevealTest`, `F6b2-report.md:1230`): una
    **lista di prova coi pezzi veri**, cioè `fluidChatTurn` coi turni di `chatTurns`, `FluidFollowBottom` dentro
    `ChatFollow`, `ChatJumpButton`, l'item della tastiera (simulata come sopra), lo stesso padding del composer; più una
    **prova sul sorgente** che controlla che `ChatRoute` usi quei pezzi (come `followBottomRunsOnTheScreenList`).

  In tutti e due i casi `followBottomRunsOnTheScreenList` si aggiorna: oggi controlla `if (accepted) scroll.revealLatest()`
  (`ChatPageTest.kt:307`), che dalla tappa 7 non c'è più; controlla invece `revealTurn`, `fluidChatTurn` e `ChatJumpButton`.
- **La fascia «Torna all'inizio»** dell'engine sopra la barra (`UIF/FluidLabels.kt:54`) porta in cima: con la R38 è una
  risalita, quindi il seguito si sospende. Si guarda nel collaudo (E7).
- **«Riduci movimento»:** `revealTurn` è un salto, non la molla (lo fa l'engine); la pillola entra di colpo.
- **La rotazione e il ritorno dalle impostazioni** a metà risposta: la domanda resta dov'era e il seguito com'era (il
  `Saver` della R38, FFB:295). Prova in § 9.7 con `StateRestorationTester`.

### 2.7 Il salto di «Rigenera» (nota 16 del Tab S9 della `.6b1`)

Nel fotogramma del taglio di «Rigenera» la lista saliva di circa 440 px in un colpo: la risposta lunga spariva (il taglio
netto voluto) e `revealLatest()` portava in vista la domanda (`revisioni/F6b1-qa-tabs9-visivo.md:203`). Con la R38 «Rigenera»
chiama `revealTurn` sul suo turno (§ 2.3): la domanda va in cima con la molla e lo spazio libero del turno prende il posto
della risposta tagliata. **Il taglio netto resta** (la versione vecchia e la nuova mai nello stesso fotogramma,
`slotCuts`, `ChatRoute.kt:729–730`). Prova al PC se Robolectric la regge (§ 9.7), misura vera nel video V2 del Tab (§ 10.2).

---

## 3. I suggerimenti di seguito (C5, DC-2, P-46)

### 3.1 Quando (la regola) — tappa 3

**`FollowUpPolicy`** (nuovo, Kotlin puro, `C/chat/FollowUps.kt`). I suggerimenti ci sono **solo se tutte** queste cose
sono vere. Si guardano in **due momenti** (colonna «Quando»):
- **prima del turno** (`FollowUpPolicy.beforeTurn`), **solo coi fatti stabili** per la conversazione: decide la riga del
  prompt di sistema e `AskInput.followUps`. Il prompt di sistema è «fermo per la conversazione» (`C/prompt/PromptBuilder.kt:59`)
  e non contiene mai allegati, schermo o telefono bloccato (KDoc di `buildSystem`, `:84–87`): una foto mandata a metà chat
  non deve togliere la riga e rompere la cache del fornitore due volte;
- **dopo il turno** (`FollowUpPolicy.afterTurn`), con tutto il resto, che cambia da una domanda all'altra: butta i seguiti
  che l'engine ha dato.

| Condizione | Quando | Da dove si sa | Perché |
|---|---|---|---|
| `AVAILABLE` (costante, `false` fino alla tappa 8) | prima | `FollowUpPolicy` | sulla R36 nessun suggerimento può nascere: `ChipParser` conta tre chip in tutto (`engine-ai/…/ai/orchestrator/AiOrchestrator.kt:2219–2234` della R36) e ruberebbe il posto ai chip d'azione |
| l'interruttore acceso | prima | `PampaiSettings.followUps` (§ 3.7) | DC-2: «si spengono dalle impostazioni» |
| la chat di PampAI | prima | `request.surface == Surface.APP` | non l'overlay, non «Dalle app», non le domande delle altre app |
| scritta, non a voce | prima | `request.mode == AskMode.TEXT` | «mai a voce»; il modo è già nel prompt di sistema (`:111–114`) |
| telefono non bloccato | dopo | `run.locked` falso | da bloccato niente dati personali, e niente proposte |
| nessuna lettura esterna nel turno | dopo | la stessa formula di `hasExternalReads` (`C/runtime/AssistantEngine.kt:1038–1040`, `MemoryProvenance.readsExternal`, `C/memory/MemoryProvenance.kt:12–27`), **tirata fuori in una funzione sua** usata dai due punti | «mai dopo un turno che ha letto web, schermo, notifiche…» (O-5): un testo scritto da altri non deve poter suggerire la domanda dopo |
| nessun allegato nella domanda | dopo | `history.parts.isEmpty()` | «… o allegati» |
| non una condivisione non confermata | dopo | `tools.isShareUnconfirmed` falso | è testo arrivato da fuori, come per i ricordi (`AssistantEngine.kt:1044`) |
| non da un'altra app | dopo | `request.fromExternalApp` falso | come sopra |
| non un turno privato né di ricerca | dopo | `history.turnPrivacy.privateTurn` falso; la ricerca nelle fonti (`answerResearch`, `:568`) non passa mai di qui (il suo `Done` ha `chips = emptyList()`, `:592`) | la ricerca legge il web |
| la risposta è finita bene | dopo | c'è un `Done`; un errore, uno Stop, un comando rapido (`:1310`, `:1330`) non hanno suggerimenti | «mai dopo un errore» |
| **almeno due** suggerimenti dopo il filtro | dopo | `FollowUpPolicy.clean` (§ 3.2) | DC-2: «due o tre». Se dopo il filtro ne resta **uno solo, non se ne tiene nessuno** [O]: vale come «nessun passo utile» |

La chat temporanea **non** li esclude [O]: niente in DC-2 lo chiede, e non resta niente su disco dopo.

**Quindi, nella stessa chat, una domanda con un allegato e una senza hanno lo stesso prompt di sistema e lo stesso
`AskInput.followUps`** (una prova lo controlla, § 9.3.3): il modello può scrivere i `[[segue:…]]` anche nella prima, e
`afterTurn` li butta. Per questo i `segue` si tolgono **sempre** dai chip e dal testo salvato (§ 3.5), qualunque cosa
faccia l'engine.

### 3.2 Quali (il filtro) — tappa 3

`FollowUpPolicy.clean(followUps, question, appNames): List<AnswerChip>`, puro:
- tiene solo i chip con `id == "segue"` (la costante `FollowUpPolicy.FOLLOW_UP_ID`; nella tappa 8 una prova controlla che
  sia uguale a `ChipParser.FOLLOW_UP_ID`, CP:42) e un valore non vuoto, rifilato;
- **al più 60 caratteri** (`FollowUpPolicy.MAX_CHARS`; nella tappa 8 uguale a `ChipParser.FOLLOW_UP_MAX_CHARS`, CP:45);
- **una riga**: niente a capo, niente caratteri di controllo né invisibili (le categorie `Character.CONTROL` e
  `Character.FORMAT`: U+200B, U+2060, i segni di direzione);
- **niente indirizzi**: niente `://`, `www.`, `@`, né una parola che finisce con un dominio (`\b[\p{L}\d-]+\.(it|com|org|net|
  io|app|dev|eu|info)\b`, senza distinguere maiuscole);
- niente `[[` né `]]`;
- **niente nomi di app** (O-5): nessuna parola intera, senza distinguere maiuscole e accenti, uguale a un'etichetta delle app
  collegate (`MountedCatalog.rawSets[*].catalog.appLabel`, `C/tools/RegistryBuilder.kt:59`) o a un nome proprio d'app
  della tabella di `apri_app` (`Device.KNOWN`, `C/tools/device/DeviceSupport.kt:47–59`), **solo i nomi propri** [O]:
  classeviva, fluid weather, fluidweather, fluid transit, convert to it, pampa store, fluidify, spotify, pampai, whatsapp,
  telegram, youtube, chrome, maps, gmail, instagram (`DeviceSupport.kt:56` ha «maps» e «mappe» per Google Maps: «maps» è un
  nome proprio, «mappe» no). Le parole comuni della stessa tabella («meteo», «musica», «registro», «calendario», «orologio»,
  «impostazioni», «mappe», «aria»…) **non** contano: «E il meteo di domani?» è un buon suggerimento;
- non uguale alla domanda appena fatta (senza distinguere maiuscole e spazi), niente doppioni, **al più tre** (`COUNT = 3`);
- **almeno due** (`MIN = 2`): se dopo tutte le regole qui sopra ne resta uno solo, `clean` torna la lista vuota [O] (DC-2:
  «due o tre»; uno solo vale come «nessun passo utile»).

### 3.3 La riga del prompt e il tetto della `.2a` — tappa 3

- **`PromptContext.followUps: Boolean = false`** (`C/prompt/PromptBuilder.kt:16–57`) e, in `buildSystem` (`:88`), dopo la
  riga dei chip (`:110`), **solo se `followUps && mode == AskMode.TEXT && surface == Surface.APP`**, la riga [O]:

  > `- Solo se c'è un passo utile, dopo i chip, da due a tre suggerimenti per continuare, uno per riga:
  > [[segue:una domanda breve che l'utente potrebbe farti]], al più 60 caratteri, senza indirizzi né nomi di app. Se non
  > c'è un passo utile, nessuno.`

  Il prompt di sistema dipende già da cose che cambiano di rado e non dentro una domanda (la superficie, il modo, le azioni
  accese: `:121–122`): l'interruttore è una di queste, e **nient'altro** decide la riga (§ 3.1, «prima»). Cambiarlo a metà
  conversazione rompe la cache del fornitore una volta, come oggi le azioni.
- **Con `followUps = false` il prompt di sistema è identico, byte per byte, a quello della base** (regola della `.2a`): una
  prova lo confronta col testo di oggi, salvato nella prova, per i due modi.
- **Il prompt resta identico byte per byte per tutta la conversazione** finché non cambiano l'interruttore, la superficie o
  il modo: una domanda con un allegato, una condivisa, una da bloccato o dopo una lettura esterna **non** lo cambiano.
- **Il tetto si misura in** `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/prompt/PromptBuilderTest.kt:60–67`
  (`prompt di sistema sotto i 1300 gettoni`, `HistoryCompactor.estimateTokens`, con le sette app collegate della prova):
  si estende a `followUps = true` nei due modi (a voce la riga non c'è). Deve restare **sotto i 1.300 gettoni**; il numero
  stimato con e senza la riga va nel report (la `.2a` misurava 1.106, `STATO.md`).
- **Dove si accende** (`C/runtime/AssistantEngine.kt`): `PromptContext(…)` a `:773–797` prende `followUps =
  FollowUpPolicy.beforeTurn(enabled, surface, mode)` (solo i quattro fatti stabili del § 3.1, `AVAILABLE` compreso), con
  l'interruttore letto da `pampaiSettings.current()` (`:811`, da spostare prima di `:773` se serve);
  **lo stesso valore** nel `PromptContext` dell'anello del contesto (`estimateContext`, `:1592`, `PromptContext` a `:1615`),
  così l'anello conta la riga come la domanda vera. Nella tappa 3 `beforeTurn` torna `false` (`AVAILABLE`), quindi il
  prompt non cambia.

### 3.4 Dove si tengono (Room resta v15) — tappa 3

I suggerimenti si salvano **nella colonna dei chip che c'è già**, `messages.chipsJson`
(`C/db/PampaiDatabase.kt:87`, scritta da `ConversationsRepository.complete`, `C/db/ConversationsRepository.kt:787–789`),
come chip con `id = "segue"`: è la forma dell'engine (EST:234), e niente schema nuovo.
- **`Message`** (`ConversationsRepository.kt:120–139`) prende `followUps: List<AnswerChip> = emptyList()`; in `toModel`
  (`:1483–1497`, oggi `chips = decodeChips(chipsJson)` a `:1488`) i chip con `id == "segue"` vanno in `followUps`, gli
  altri in `chips`. Così chi legge `chips` (la bolla, `copyBranch`, l'esportazione) non vede mai un suggerimento.
- **`complete(messageId, text, chips, followUps = emptyList())`**: scrive `chips + followUps` nello stesso JSON.
- **La storia per il modello** (`pathExchanges`, `:1006`, oggi `Exchange(…, decodeChips(message.chipsJson), …)`): gli stessi
  due elenchi separati; nella tappa 8 i seguiti vanno in `Exchange.followUps` (CONV:17/:44), nella tappa 3 restano fuori.
- «Nuova chat da qui» copia `chipsJson` com'è: i seguiti vengono con la copia. Va bene.
- Sulla R36 nessuno scrive un `segue`: le prove usano un `chipsJson` scritto a mano.

### 3.5 L'engine (P-46) — tappa 8

- `FollowUpPolicy.AVAILABLE = true`.
- **La domanda:** `AskInput(…, followUps = if (FollowUpPolicy.beforeTurn(…)) FollowUpPolicy.COUNT else 0)` (ORC:124/:233,
  @`a6e959b1`), **lo stesso valore della riga del prompt** (§ 3.3), in `askInput` (`AssistantEngine.kt:862–895`) **e** in
  `estimateContext` (`:1645–1662`). `chipTypes` resta quello di serie (`ChipParser.KnownTypes`, CP:53: `apri`, `url`,
  `conversazione`, `luogo`, `impostazioni`, `promemoria`, `segue`, gli stessi di `C/prompt/AriaChips.kt` più `segue`).
- **`chipFilter`** (`AriaChips.accepts`, `:875`; `C/prompt/AriaChips.kt:16–20`) è il filtro dei chip d'azione **per tutte le
  superfici**: `segue` ci entra **solo se serve davvero**, cioè se la prova sul motore vero del § 9.8.1 mostra che senza i
  seguiti non arrivano in `result.followUps` (`parse` li passa da `accept`, CP:203, punto **E-5**). Anche allora, i `segue`
  che finiscono fra i chip si tolgono sotto.
- **La risposta.** **Una funzione sua** (per esempio `followUpsApart`), chiamata **una volta subito dopo `repairAnswer`**
  (`AssistantEngine.kt:470`, la funzione a `:956–967`), prima di `commitTurn` (`:899`). Fa tre cose, **qualunque cosa
  rispondano E-5 ed E-6** e su ogni superficie (anche a voce, sull'overlay, con un allegato):
  1. **toglie sempre i `segue` da `result.chips`**: un `[[segue:…]]` non diventa mai un chip d'azione;
  2. **toglie sempre i `[[segue:…]]` dal testo della risposta fuori dal codice**: `MarkdownCode.mapProse(text)`
     (`C/chat/MarkdownCode.kt:197`) con un marcatore solo `segue`, poi gli spazi come `AriaChips` (via gli spazi in fondo
     alle righe, al più due a capo, `C/chat/AriaChips.kt:75`, `:81–82`). Così «Copia», «Leggi», il file di «Condividi» e il
     titolo non portano fuori un `[[segue:Nel mezzo]]`: su una risposta riuscita `AriaCopy.of` dà `message.text` com'è
     (`F/chat/MarkdownLite.kt:47–50`). Il testo pulito va **dove va già il testo riparato** di `repairAnswer` (Room, `Done`,
     `ExecutionResult`, il titolo) e nello scambio in memoria (`conversation.exchanges[base]`, come fa `repairAnswer` a
     `:965`);
  3. calcola `kept = if (FollowUpPolicy.afterTurn(…)) FollowUpPolicy.clean(result.followUps, question, appNames) else
     emptyList()`. `kept` va **nello stesso modo** in Room (`conversations.complete(messageId, answer, chips, kept)`, `:926`)
     e nel `Done` (`AssistantState.Done(…, followUps = kept)`, AST:112/:132, a `:1060`).

  I candidati sono **solo** `result.followUps`: i `segue` tolti dai chip non si recuperano come suggerimenti.
- **Il testo mostrato:** `FluidAssistantBubble(…, markdownOptions = fluidAssistantMarkdownOptions(followUps =
  FollowUpPolicy.COUNT))` (BUB:349–350, FAM:26), per le risposte salvate (`ChatMessages.kt:379`) e per `LiveBubble`
  (`:657`), **anche con l'interruttore spento** [O]: un `[[segue:…` scritto lo stesso dal modello non si vede mai, nemmeno
  mentre arriva. `AriaMarkdown.shown` (il taglio del `[[` aperto, `F/chat/AriaMarkdown.kt`) resta.

### 3.6 Nella chat: una fila sola, il primo tasto, il tocco — tappa 8

- **La fila** è quella del § 5 (`AnswerChipRow`, tappa 4): **prima i chip d'azione, poi i suggerimenti, al più quattro in
  tutto** [O, la lettura di «una sola fila di chip (prima quelli d'azione, poi i suggerimenti, al più quattro)», piano § .6]:
  con tre chip d'azione e tre suggerimenti si vedono i tre chip e un suggerimento; **i suggerimenti non tolgono mai posto ai
  chip d'azione**. Il minimo di due (§ 3.2) vale per i suggerimenti tenuti, non per la fila: con tre chip d'azione la fila
  corta (un suggerimento) resta così.
- **Dove:** nello slot `below` di `FluidAssistantBubble` (BUB:349–350, «il posto dei seguiti», EST:257) **se l'engine lo
  mette dopo lo slot `actions`**; se no, in fondo alla colonna di `actions` come nella tappa 4. Punto **E-4** del § 14.
- **Si vedono solo** sotto **l'ultima** risposta del cammino, `DONE` e finita (`settled`), con l'interruttore acceso
  (§ 3.7, letto adesso: spento dopo la risposta, spariscono), e **solo col campo vuoto**: niente testo, niente allegati,
  il microfono spento. **Al primo tasto spariscono**; tornano se il campo torna vuoto senza che sia partita una domanda [O].
  Lo stato «campo vuoto» si legge con un `derivedStateOf` solo nell'ultima risposta: a ogni tasto non si ricompone la lista.
  Entrano con la risposta finita (la dissolvenza di `settled`) ed escono con una dissolvenza di `FluidMotion`; con «Riduci
  movimento» di colpo. **Nessuna vibrazione** quando compaiono (c'è già `ReplyReady`).
- **Il tocco** fa quello dei suggerimenti della pagina vuota (`ChatRoute.kt:521`): con Aria al lavoro (anche per
  l'overlay) il testo va nel campo (`composer.fill`); se no parte come domanda (`viewModel.send(testo, onStarted = {
  scroll.revealTurn(turnKey(foglia)) })`, testo **in modo testo**, nessuna `source`; § 2.3).
- **Come si vedono** [O]: `FluidChip` come i chip d'azione, con davanti una freccina piccola
  **`Icons.Rounded.SubdirectoryArrowRight`** (da `compose-material-icons-extended` 1.7.8, che PampAI ha già,
  `gradle/libs.versions.toml:39`; la versione `AutoMirrored` **non esiste**): **specchiata a mano** quando il testo va da
  destra a sinistra (`Modifier.graphicsLayer { scaleX = -1f }` con `LocalLayoutDirection.current == LayoutDirection.Rtl`),
  con una prova in RTL (§ 9.8.10). Niente vetro (direzione minimale). **TalkBack**: «Suggerimento: ‹testo›», ruolo pulsante;
  l'icona senza descrizione.
- **`LiveBubble`** (la prima risposta di una chat nuova) non li mostra: dura un fotogramma prima che Room scriva la
  risposta, e da lì li mostra la risposta salvata.
- **Riaprendo la chat** i suggerimenti dell'ultima risposta ci sono ancora (sono in Room), finché si scrive o parte una
  domanda: **Q-3 A** del § 13.

### 3.7 L'interruttore — tappa 3 (nascosto), tappa 8 (visibile)

- **DataStore:** `PampaiSettings.followUps: Boolean = true` (`C/settings/PampaiSettingsStore.kt:45–86`), chiave
  **`follow_up_suggestions`** (`booleanPreferencesKey`, in `Keys`, `:165–179`), **chiave assente = acceso**, `setFollowUps(
  enabled)`, letto in `toSettings` (`:146–163`). Attenzione: c'è già `suggestions_seen` (gli esempi della prima chat): è
  un'altra cosa e non si tocca.
- **Impostazioni:** nella pagina «Cosa può fare Aria» (`SettingsPage.ACTIONS`, `F/settings/AssistantSettingsItems.kt:185–206`),
  dopo «Comandi rapidi», un `FluidToggleRow` **«Suggerimenti dopo la risposta»** con la riga [O] «Quando c'è un passo utile,
  Aria propone due o tre domande per continuare.». Nella ricerca delle impostazioni (`F/settings/SettingsDirectory.kt:125`,
  il collegamento «azioni») le parole «suggerimenti seguito proposte domande».
- **Nella tappa 3 la riga e le parole si vedono solo se `FollowUpPolicy.AVAILABLE`**, cioè mai sulla R36: un interruttore che
  non fa niente non si mostra. Nella tappa 8 si vedono.
- Dalla chat lo cambierà la `.20b` (DC-8): qui no.

---

## 4. La pagina vuota (C6) — tappa 2

Oggi (`EmptyGreeting`, `F/chat/ChatMessages.kt:116–157`): la Perla grande (`AriaGreetingMark`, `FluidAriaMarkDefaults.Large`
= 96 dp, `F/chat/AriaMark.kt:30–40`), «Aria», la frase dell'ora (`Greetings.greeting`, `C/chat/Greetings.kt`) e i tre
suggerimenti dell'ora (`Greetings.suggestions`, `:31–37`) in `FluidGlassButton` che vanno a capo. Diventa:

- **Quattro suggerimenti**, scelti **una volta per apertura** (come la frase, `remember`):
  1. e 2. **due generali** per la fascia dell'ora [O] (uno dal telefono, uno di curiosità o scrittura, DC-5), da
     `Greetings.general(band)` (nuovo, al posto di `suggestions`, che oggi mescola il meteo):

     | Fascia | Generali |
     |---|---|
     | mattina | «Timer di 10 minuti», «Spiegami un argomento in 5 punti» |
     | mezzogiorno | «Timer di 12 minuti per la pasta», «Idee veloci per il pranzo» |
     | pomeriggio | «Timer di 25 minuti», «Aiutami a scrivere un messaggio» |
     | sera | «Svegliami alle 7», «Consigliami un film» |
     | notte | «Svegliami alle 7:30», «Raccontami una curiosità» |
  3. **uno dalle app collegate** [O]: la prima, in quest'ordine, fra le app collegate per dominio
     (`MountedCatalog.rawSets[*].catalog.domain`, `C/tools/RegistryBuilder.kt:311–321`; la `ChatViewModel` ha già
     `registryHolder.catalog`, `F/chat/ChatViewModel.kt:285`): `meteo` → «Che tempo fa domani?», `cv` → «Cosa ho di compiti
     per domani?», `bus` → «Quando passa il prossimo autobus?», `mail` → «Riassumi le mail di oggi», `fy` → «Cosa ho
     ascoltato di più questa settimana?», `notes` → «Quali note ho scritto ieri?», `archive` → «Quali file ho salvato di
     recente?». **Senza app collegate**, «Che tempo fa oggi?» (va col web);
  4. **«Riprendi l'ultima chat»**, **senza titolo**: apre l'ultima conversazione non temporanea **per `updatedAtMillis`**.
     Attenzione: la lista che il ViewModel osserva mette **prima le fissate** (`observeAll`, `C/db/PampaiDatabase.kt:196`;
     `openLast` usa il primo di quella lista, `ChatViewModel.kt:1696–1699`): qui serve il massimo per `updatedAtMillis`
     (come `latest()`, `PampaiDatabase.kt:206`, `ConversationsRepository.kt:491`), letto dal flusso che c'è già
     (`observeConversations()`, `ConversationsRepository.kt:452`), senza una query nuova. Oggi la `ChatViewModel` quel flusso
     lo legge **una volta sola** (`openLast`, `.first()`, `ChatViewModel.kt:1697`) e non lo osserva: serve **una raccolta
     nuova** dello stesso flusso (uno `StateFlow` con l'id dell'ultima chat, `SharingStarted.WhileSubscribed`), così
     «Riprendi» compare o sparisce quando le chat cambiano. **Non c'è** se non ci sono
     conversazioni salvate, se l'ultima è quella aperta, o **in una chat temporanea** [O] (aprirne un'altra butterebbe la
     temporanea senza che lo si sia scelto).
- **`Greetings.emptyPage(band, domains, hasLastChat)`** (nuovo, puro, in `C/chat/Greetings.kt`) restituisce la lista
  (`EmptySuggestion.Ask(testo)` | `EmptySuggestion.ResumeLast`); `GreetingsTest` la prova.
- **Niente ricordi né titoli** (prova d'uscita): nessuna frase usa i ricordi, il profilo o i titoli delle chat; «Riprendi
  l'ultima chat» non dice quale.
- **La frase della notte** «Ancora sveglio? Dimmi pure.» (`Greetings.kt:65`) presume il genere: diventa «Ancora in piedi?
  Dimmi pure.» [O].
- Il tocco su un suggerimento fa quello di oggi (`ChatRoute.kt:519–522`), con `revealTurn("turn-0")` in `onStarted` (§ 2.3); «Riprendi
  l'ultima chat» chiama `open(id)` (`ChatViewModel.kt:1543`). TalkBack: ogni suggerimento è un pulsante col suo testo intero.
- **D8** (i suggerimenti tagliati senza puntini al 200 %) al § 6.

---

## 5. L'ordine sotto una risposta (piano § .6) — tappa 4

**La regola** (piano § .6, `03-piano-chat-moderna.md:579–581`): testo (coi grafici dentro) → la scheda della `.7b` (una) →
«Fonti» → «Ricordi usati» → azioni → **al più una** card (ricordo, personalità o impostazione: più d'una si raggruppano in
«3 cambi · Vedi») → **una sola** fila di chip (prima le azioni, poi i suggerimenti, al più quattro).

**Oggi** (`ChatMessages.kt:379–451` e BUB36:307–405, i chip a `:378–389`, `actions` a `:396–404`): intestazione → testo →
riga d'esito → **chip** (dentro la bolla dell'engine) → riga del servizio → slot `actions` = ricevute, card dei ricordi,
consiglio del modello, riga d'errore, riga delle azioni.

**Con quello che c'è oggi** (niente scheda della `.7b`, «Fonti» e «Ricordi usati` ancora) l'ordine diventa:

1. **il testo**, con la riga d'esito e la riga del servizio che ha risposto (fanno parte del testo; restano dove li mette
   l'engine);
2. **le ricevute** (`ToolResultCards`), al posto della scheda della `.7b`;
3. **le azioni**: la riga d'errore (`FailureActionRow`) e la riga delle azioni a richiesta della `.6b2`;
4. **al più una card**: la card del ricordo (`MemoryNoticeCards`, `:466–500`) **o** il consiglio del modello (che già non
   compare se ci sono card dei ricordi, `modelTipMessageId`, `:559–564`). **Con due o più card dei ricordi** una card sola
   [O] **«N cambi · Vedi»** (con «· 1 da confermare» se una aspetta il sì: una proposta «Vuoi che lo ricordi?» non si
   nasconde senza dirlo) che apre un foglio (`FluidGlassModalPortal(presentation = Sheet)`) con le card intere, ognuna coi
   suoi tasti (Annulla, Sì, No) come oggi. Con una card sola, la card com'è oggi;
5. **la fila dei chip** (`AnswerChipRow`, nuovo, `F/chat/AnswerChipRow.kt`): la bolla riceve `chips = emptyList()` e la
   fila la disegna PampAI **in fondo alla colonna di `actions`** (nella tappa 8 forse in `below`, § 3.6), coi chip d'azione
   (`message.chips`, `chipLabel = AssistantTexts::chipLabel`, `onChip` di oggi) e, dalla tappa 8, i suggerimenti. La fila
   compare con la risposta finita, come oggi i chip (la dissolvenza di `settled`).

- **TalkBack** legge nello stesso ordine.
- **La riga che si apre sotto il campo** (`ChatReveal`, N-T3) continua a far scorrere la pagina fino alla riga delle azioni;
  card e chip sotto possono restare sotto il campo, come oggi.
- `LiveBubble` (chat nuova) tiene i chip dentro la bolla come oggi: dura un fotogramma.

---

## 6. La larghezza di lettura (O3) e i suggerimenti al 200 % (D8) — tappa 2

- **O3** (primo collaudo della `.6b1`, `revisioni/F6b1-collaudo-emulatore.md:60`): sullo schermo grande la risposta arriva a
  circa 100 caratteri per riga, perché la chat usa la colonna di serie di `FluidScreen`, `ContentMaxWidth` = 760 dp
  (`UIF/FluidScreen.kt:823`). La chat passa **`contentMaxWidth = ChatReadingWidth`** (`UIF/FluidScreen.kt:1321`, la firma
  che PampAI usa) con **`ChatReadingWidth = 600.dp`** [O, domanda Q-2]: circa 70–75 caratteri a `bodyLarge`. **Il campo**
  si allinea alla stessa colonna: `.fluidReadingWidth(ChatReadingWidth)` al posto di `.fluidReadingWidth()`
  (`ChatRoute.kt:471`; `UIF/FluidReadingWidth.kt:42`). Sul telefono non cambia niente (la colonna è più larga dello
  schermo). Si controlla che i ritocchi del campo non regrediscano (§ 11.2) e lo si guarda sul Tab (T7) e sull'emulatore
  largo (E8).
- **D8** (secondo collaudo della `.6b1`, `revisioni/F6b1-collaudo-emulatore-2.md:105–113`): al 200 % i suggerimenti della
  chat vuota erano tagliati senza puntini. Dopo i ritocchi sono `FluidGlassButton` senza `maxLines` (di serie
  `Int.MAX_VALUE`, `UIF/FluidGlassControls.kt:1343`), quindi vanno a capo (`ChatMessages.kt:134–153`): **probabilmente è già
  chiuso**. La `.6b3` lo **prova** (§ 9.2) e lo guarda nel collaudo (E2); i quattro suggerimenti del § 4 usano lo stesso
  tasto.

---

## 7. Le note aperte — tappa 1 (salvo dove è scritto)

| Nota | Dove l'hanno lasciata | Cosa si fa | Prova |
|---|---|---|---|
| **Il titolo letto due volte** finché non arriva P-82 | `F6b2-report.md:1306–1310`, `revisioni/F6b2-verifica4.md:129–135` (nota 5) | `originSpoken` (`F/chat/ChatRoute.kt:637–642`) **senza il titolo**: «Continuata da «‹nome›»», «Temporanea», «Temporanea, continuata da «‹nome›»». La barra legge già il titolo in linea; la riga resta l'intestazione della pagina | in `NewChatFromHereTest` cambiano le tre frasi attese (`originRowShowsAboveTheFirstMessage`, `originRowSaysTemporary`, `originRowTemporaryBranch`) |
| **La riga senza etichetta e senza `onClickLabel`** (N-1) | `revisioni/F6b2-qa-finale.md:44` | `ChatOriginRow` (`ChatRoute.kt:660–693`) è **un nodo solo** per TalkBack: la frase come descrizione, l'intestazione, e se si tocca il ruolo pulsante con l'azione **«Apri la chat di partenza»**; il testo visibile non si legge una seconda volta (i figli senza semantica: `clearAndSetSemantics`, o dove serve nella catena) | nell'albero unito il nodo della riga ha una sola descrizione, nessun testo ripetuto, l'azione di tocco con quell'etichetta, `heading`; senza `onOpen` nessuna azione di tocco |
| **La partenza cancellata non si dice** | `F6b2-report.md:1346`, verifica 4 nota 5 | con `fork.deleted` la frase finisce con «La chat di partenza è stata cancellata.», come il segno della barra (`branchButtonLabel`, `ChatRoute.kt:630–631`) | `NewChatFromHereTest`: partenza cancellata → la frase lo dice |
| **N-2**: «Continuata da» su due righe, il segno staccato | `F6b2-qa-finale.md:45` | il segno del ramo (o l'occhio) **dentro il testo**, come `InlineTextContent` davanti alla prima parola, così va a capo col testo [O] | al 200 % su 320 dp il centro del segno sta nella prima riga del testo |
| **N-T2**: con una risposta molto lunga l'albero di `agent-device` non riportava il campo, «+», «Zitta» | `revisioni/F6b2-qa-tabs9.md:47`, `F6b2-report.md:1347` | al PC una prova; sull'emulatore TalkBack vero (E1). Se il campo non si raggiunge davvero, si cerca il perché (la descrizione della risposta, `spoken`, `ChatMessages.kt:376–383`, o un limite dell'albero) e si scrive; si corregge qui solo se è di PampAI | Robolectric: con una risposta di tre volte `LONG_TEXT`, il campo, «+» e il microfono ci sono nell'albero unito e sono raggiungibili |
| **Nota 6 della verifica 3**: «Leggi» su una risposta fermata legge «segue Fa» | `revisioni/F6b2-verifica3.md:222–226`, `F6b2-report.md:843`, `:929–930` | `ChatViewModel.readAloud` passa `AriaCopy.of(message)` (`F/chat/MarkdownLite.kt:47–50`) invece di `message.text` (`ChatViewModel.kt:1257`): su una non riuscita senza i marcatori tagliati, su una riuscita uguale | `ReadAloudTest`: una fermata con `… [[segue:Fa` in coda → il testo passato a `readAloud` non ha «segue» |
| **Nota 17**: la matita rientra di 16 dp | `revisioni/F6b1-qa-tabs9-visivo.md:80` | § 1.5 | il disegno della matita finisce entro 2 dp dal bordo della bolla (la bolla trovata come al § 1.1, non dal `modifier`); il bersaglio resta di 48 dp; in RTL specchiato |
| **D8** | `F6b1-collaudo-emulatore-2.md:105–113`; `F6b2-brief.md:863–864` | § 6 (tappa 2) | § 9.2 |
| **O3** | `F6b1-collaudo-emulatore.md:60`; `F6b2-brief.md:865–866` | § 6 (tappa 2) | § 9.2 |
| **Nota 16**: il salto di circa 440 px nel taglio di «Rigenera» | `F6b1-qa-tabs9-visivo.md:203`, `:289` | § 2.7 (tappa 7) | § 9.7 e video V2 |
| **N-T3 sul telefono**: la riga che si apre sotto il campo «va guardata… anche con la tastiera aperta e con Riduci movimento» | `F6b2-report.md:1311–1313` | la `.6b3` cambia proprio lo scorrimento: nessun codice nuovo per N-T3 (`ChatReveal` resta, § 2.6), ma si guarda nel collaudo | `ChatRevealTest` verde; collaudo E5 e E6 |

**Scartate, o di un'altra sottofase** (col motivo):
- **Nota 18** (il bordo sfocato della barra è corto, `F6b1-qa-tabs9-visivo.md:38`, `:291`): è il bordo dello scorrimento
  dell'engine (`FluidScrollEdgeDefaults.reach`, `UIF/FluidScrollEdge.kt:98`), uguale in tutte le pagine; `FluidScreen` non ha
  un parametro per allungarlo. Nota per l'engine se Alessio lo vuole. Nel collaudo si guarda la domanda in cima sotto la
  barra (T2), che è il caso nuovo.
- **N-3** («Copia tutto» su due righe senza margine, `F6b2-qa-finale.md:46`) e **N-H al 200 %** («va guardato»,
  `F6b2-report.md:1317`): sono nel foglio «Seleziona testo», il ripiego di P-43 che l'adozione della R38 toglie (P-43 è nel
  pacchetto 6 dell'anteprima). Correggerli o guardarli ora è lavoro da buttare.
- **Il ritorno di N-E di un passo solo** (`F6b2-report.md:1318–1320`), **la nota 4 della verifica 3** (la scrittura della
  versione sorella attaccata alla domanda copiata, `F6b2-report.md:929`, `:1357`) e **la notifica «La chat nuova è pronta: la
  trovi fra le chat.»** ([O] della `.6b2`, `F6b2-report.md:925–926`): sono della `.6b2` («Nuova chat da qui»), senza
  un'etichetta `.6b3`, e la `.6b3` non tocca quella parte. Restano note della `.6b2`.
- **N-4** (`F6b2-qa-finale.md:47`): è una nota sull'atteso del brief della `.6b2` per D-G1 sull'emulatore; niente da fare.
- **N-T4** (nell'anteprima sollevata la riga di codice arriva al bordo del blocco, `F6b2-qa-tabs9.md:49`): il blocco di
  codice è di `FluidMarkdown`, che P-44 cambia nella R38; si riguarda all'adozione della R38.
- **N-T5** (ogni variante consuma due risposte del copione, `F6b2-qa-tabs9.md:50`): è la domanda del titolo; nessun difetto.
- **N-G** (il banco finto senza un modello che legge le immagini) e **N-F** (il nome delle foto, decisione aperta,
  `F6b2-report.md:1314–1316`, `:1355`): riguardano gli allegati e il «+», cioè la `.6c`.
- **Dal § 18.8 di `F6b1-report.md`**: N-12, N-13, N-14, N-5 (il menu «+» e il campo) e le note della verifica 4 sul
  composer passano alla **`.6c`**; D-H e N-15 sono chiuse nella `.6b2`. **N-1 della `.6b1`** (il primo fuoco di TalkBack
  prende la fascia «Torna all'inizio» sopra la barra, `revisioni/F6b1-design-qa3-emulatore.md:49`) è della fascia
  dell'engine (`UIF/FluidLabels.kt:54`, `UIF/FluidCollapsingHeader.kt:186–219`): nota per l'engine, accanto a P-74.
- **La misura dei fotogrammi** proposta dall'analisi del Tab della `.6b1` (`F6b1-qa-tabs9-visivo.md:266`): non entra.
  Servirebbe `dumpsys gfxinfo`, che non è fra i comandi `adb` permessi da `brief-comune.md` (§ 10.2), e la `.6b3` non fa
  lavoro di prestazioni. Se l'orchestratore la vuole, la mette lui nel copione della finestra.
- **D-B2** (orizzontale con la tastiera, P-77): fuori.

---

## 8. Il passaggio all'anteprima della R38 — tappa 5

1. **L'orchestratore** installa l'anteprima nel worktree con `engine-install.ps1` (tocca `engine/` ed `engine.properties`:
   chi implementa **non** li tocca) e scrive nel riquadro in testa come riconoscerla.
2. **Chi implementa**, finita la tappa 4, controlla. **Se l'anteprima non c'è**: si ferma, scrive nel report a che punto
   sono le tappe 1–4 (commit, suite) e chiude il turno. Se c'è, legge anche le **risposte dell'engine ai punti del § 14**
   (`D:\pampai-build\engine-anteprima\risposte-6b3.md`), se ci sono, e scrive nel report quali strade del brief cambiano.
3. Se c'è: **ricontrolla le firme** che usa (le tabelle di EST e di questo brief) sui file veri dell'anteprima, **anche
   quelle che l'estratto non riporta**: `FluidChatScroll.positioned` (nella R36 `var positioned by mutableStateOf(…)`,
   FFB36:116; l'estratto dà solo il costruttore, EST:42), la `Column` interna di `FluidUserBubble` che porta le azioni (§ 1.1),
   la posizione dello slot `below` rispetto ad `actions` (E-4), e la ricetta del «raccordo da 6 dp» (§ 1.2). Legge le
   ricette della scheda (`moduli/ai-ui-chat.md` righe 69–246, 253, 616–621; `moduli/ai-orchestrator.md:122`, `:678`; `ai.md:114`;
   il CHANGELOG alle voci di P-45/P-67, P-63, P-46). Dove non torna, lo scrive nel report **prima** di scrivere codice.
4. **La suite intera** sull'anteprima (`--rerun`, tre moduli, `assembleDebug`, `assembleProva`, `lintVitalProva`,
   `verificaMetodiDex*`), **prima** di cambiare codice: ogni caduta nel report, una per una, con la causa.
5. **Solo gli adattamenti minimi**, in un commit a parte («Adatta all'anteprima della R38»), per ciò che l'anteprima rompe
   e che serve alla `.6b3` (una firma che non compila, una prova che legge un dettaglio cambiato). **Non** si tolgono i
   ripieghi della `.6b1` e della `.6b2`. Una caduta che non è della `.6b3` (per esempio in «Dalle app» per
   `FluidRevealingText`, cambiato dopo `dc1dc4b6`, EST:16, o nei loghi per P-72) si scrive nel report e la decide
   l'orchestratore.

---

## 9. Le prove (Robolectric e JVM, nomi `@Test` sotto i 50 caratteri)

Restano verdi tutte quelle di oggi, in particolare: `ChatBubblesTest`, `ChatPageTest`, `ChatFollowTest`, `ChatRevealTest`,
`ComposerPopoverTest`, `ComposerUnderVeilTest`, `ComposerLandscapeKeyboardTest`, `HistoryRetryTest`, `NewChatFromHereTest`,
`AnswerActionsTest` (DC-3/DC-4), `RegenerateVariantsTest`, `ReadAloudTest`, `SelectTextSheetTest`, `ChatShareTest`,
`LargeTextFixesTest`, `LargeTextRoundTwoTest`, `UiCorrectionsTest`, `FreeOnlyEverywhereTest`, `PlusAfterRotationTest`,
`PlusSignInkTest`, `NavigationInputTest`, `ChatHapticsTest`, `ReplyHapticsTest`, `AutoRetryTest`, `AssistChatAlignTest`,
`GreetingsTest`, `PromptBuilderTest`, `RewritePromptTest`, `StrictToolExecutionTest`, `LongHistoryEngineTest`,
`AnswerFailureBranchesTest`, `ConversationsTreeRepositoryTest`, `CopyBranchTest`, `ChatMarkdownExportTest`,
`Migration14To15Test`, `MigrationsTest` (lo schema non cambia), `CopioneTest`. Quelle che toccano `AriaUserBubble` si
aggiornano come al § 1.1.

### 9.1 Le note (tappa 1)
Le prove della tabella del § 7.

### 9.2 La pagina vuota e la larghezza (tappa 2)
1. `GreetingsTest`: `emptyPage` per ogni fascia: due generali, quello dell'app per ogni dominio nell'ordine del § 4 e il
   ripiego senza app, «Riprendi» solo con `hasLastChat`; nessuna frase della notte con «sveglio».
2. Sulla pagina: quattro suggerimenti; «Riprendi l'ultima chat» apre la più recente per `updatedAtMillis` **anche con una
   fissata più vecchia** in cima alla lista; non c'è senza conversazioni, in una temporanea, o se l'ultima è quella aperta.
3. **Niente ricordi né titoli:** con un ricordo «si chiama Luca» e una chat intitolata «Titolo di prova segreto», l'albero
   della pagina vuota non contiene né «Luca» né «Titolo di prova segreto».
4. **D8:** al 200 % su 320 dp, e con la densità di 560, ogni suggerimento ha il testo intero (`TextLayoutResult`
   senza `hasVisualOverflow`, nessuna ellissi) e l'altezza segue le righe.
5. **O3:** in una finestra di 1280 × 800 dp il testo della risposta è largo al più 600 dp (± 1) e centrato; il campo ha la
   stessa larghezza e lo stesso bordo sinistro della colonna; a 411 dp niente cambia rispetto a oggi.

### 9.3 I suggerimenti spenti (tappa 3; `FollowUpsTest` puro, `PromptBuilderTest`, `ConversationsTreeRepositoryTest` estesi)
1. `beforeTurn` e `afterTurn`: ogni riga della tabella del § 3.1 da sola toglie i suggerimenti (un caso per riga, nel
   momento della sua colonna «Quando»); tutte vere → sì; con `AVAILABLE = false` mai (la prova lo passa come parametro, non
   cambia la costante). **`beforeTurn` non prende** allegati, condivisione, altra app, blocco, letture esterne né turno
   privato (la firma lo dice).
2. `clean`: 61 caratteri via, 60 resta; a capo, U+200B, U+2060 via; `https://x`, `www.x`, `a@b`, `prova.it` via; `[[`
   via; «Apri Fluidify», «Chiedi a ClasseViva», «Apri Maps», un'etichetta di un catalogo di prova via; «E il meteo di
   domani?», «Che musica mi consigli?» e «Cerca sulle mappe» restano; doppioni e la domanda stessa via; al più tre,
   nell'ordine; **uno solo valido → lista vuota**, due validi → due.
3. Il prompt: con `followUps = false` **identico byte per byte** a quello della base (il testo salvato nella prova) nei due
   modi; con `followUps = true` la riga c'è solo in `TEXT` e su `APP`; **sotto i 1.300 gettoni** con le sette app; il numero
   stampato. **Nella stessa chat, una domanda con un allegato e una senza** (e una condivisa non confermata) **danno lo
   stesso prompt di sistema e lo stesso `AskInput.followUps`** (sul motore vero, come `LongHistoryEngineTest`).
4. Room: un `chipsJson` con `apri` e due `segue` → `Message.chips` ha solo `apri`, `Message.followUps` i due `segue`;
   `complete(…, followUps)` li riscrive tutti e due nello stesso JSON; `pathExchanges` non mette i `segue` fra i chip; lo
   schema non cambia (`git diff core-assistant/schemas` vuoto).
5. Il DataStore: chiave assente → acceso; `setFollowUps(false)` → spento; la chiave è `follow_up_suggestions` e
   `suggestions_seen` non cambia.
6. Le impostazioni: con `AVAILABLE = false` la riga e le parole della ricerca non ci sono.

### 9.4 L'ordine e i copioni (tappa 4)
1. Sotto una risposta con una ricevuta, due card dei ricordi, un chip `apri` e la riga aperta: dall'alto, testo → ricevuta →
   riga delle azioni → **una** card «2 cambi · Vedi» → la fila dei chip (posizioni in `boundsInRoot`, e lo stesso ordine
   nell'albero di TalkBack).
2. «Vedi» apre il foglio con le due card intere; Annulla e Sì/No funzionano come oggi; con una proposta in attesa la card
   dice «1 da confermare».
3. Con una card sola, la card di oggi; col consiglio del modello e nessun ricordo, il consiglio al posto della card.
4. I chip non sono più dentro la bolla dell'engine (la bolla riceve `chips = emptyList()`), compaiono a risposta finita e il
   tocco fa quello di oggi (`PampaiRoot.kt:499–511`).
5. `CopioneTest`: i copioni nuovi rispondono come al § 10.1 (`seguiti` col blocco finale, `seguiti_lettura` prima lo
   strumento poi il testo, `lento` al passo di 60 ms).

### 9.5 Il passaggio (tappa 5)
La suite intera sull'anteprima, prima e dopo il commit degli adattamenti: i numeri nel report.

### 9.6 La domanda (tappa 6)
1. `**grassetto**`, `*corsivo*`, `` `codice` ``, un elenco e una citazione disegnati; `2*3*4`, `a*b`, `snake_case`, `# titolo`
   restano testo (il testo dei nodi); in «Dalle app» niente Markdown e nessun `LinkAnnotation`.
2. Una domanda di 20 righe e una di 450 caratteri su una riga: 3 righe con la sfumatura e «Mostra tutto»; il tocco apre e
   richiude; la pressione lunga apre ancora Copia e Modifica e rinvia; Copia copia il testo scritto, uguale; TalkBack ha
   l'azione e lo stato. Una di 5 righe e 300 caratteri: intera.
3. Lo stato compatta / aperta resta con `StateRestorationTester` e si azzera cambiando conversazione.
4. Salvata, viva e in coda: la stessa forma (`TailShape`) e lo stesso colore, **misurato sui pixel** (`captureToImage`,
   § 1.1) contro `AriaQuestion.colors().container`; la bolla trovata dal nodo con le azioni personalizzate (§ 1.1), e su
   quella `userBubbleSameActionsShapeAndWidth` (≤ 86 %) e `pencilSitsBelowOnlyOnLastQuestion` restano verdi; le frecce e la
   matita in `below` come prima; le miniature in `attachments`; le parole di «Mostra tutto» da `AriaChatStrings`.
5. Il confronto del § 1.2: le catture, il colore misurato e i pixel dell'angolo nel report (la codina che non c'è più è
   l'eccezione del § 11.2).
6. `AriaUserBubble.kt` non c'è più; nessun riferimento.

### 9.7 Lo scorrimento (tappa 7; `ChatTurnsTest` puro, `ChatFollowTest` e `ChatPageTest` estesi)

**Dove girano** (§ 2.6): le prove 3–7 e 10 sulla **pagina vera** se si pilota in Robolectric con l'anteprima (risposta a
E-9, o un primo tentativo); se no su una **lista di prova coi pezzi veri** (`fluidChatTurn`, `FluidFollowBottom` dentro
`ChatFollow`, `ChatJumpButton`, l'item della tastiera, lo stesso padding), più una prova sul sorgente che controlla che
`ChatRoute` usi quei pezzi. La tastiera si **simula** (`simulateKeyboard`, o un item di altezza fissa). Le prove della
domanda in cima girano con `ChatFollow` com'è nella pagina, **recupero compreso**, finché il § 2.5 non decide.

1. `chatTurns`: un cammino di tre turni → tre turni con le chiavi `turn-0`, `turn-<risposta 1>`, `turn-<risposta 2>`; una
   versione nuova della domanda o della risposta **non** cambia la chiave; una domanda senza risposta fa un turno.
2. La chat nuova: l'item vivo ha la chiave `turn-0` e, quando Room scrive la conversazione, l'item resta lo stesso (nessun
   salto del primo indice visibile).
3. **La domanda in cima:** dopo un invio con una risposta corta (`testo`), il bordo alto della domanda sta sotto la barra
   (entro 2 dp dal bordo che la scheda indica) e la lista non scorre finché la risposta non supera il fondo; poi segue. La
   chiave passata a `revealTurn` è giusta per: invio, «Modifica e rinvia», «Rigenera», una variante, «Chiedi a», un
   suggerimento della pagina vuota, una domanda in coda che parte col seguito acceso (e **nessuna** chiamata col seguito
   spento). **Un invio (o «Modifica e rinvia») con Aria al lavoro non chiama `revealTurn`** quando va in coda (`onStarted`
   non scatta); la chiama solo quando quel turno parte, e solo col seguito acceso. `revealLatest` non è più chiamata nella
   chat.
4. **La domanda lunga** mandata: compatta, in cima, e sotto si vede l'intestazione della risposta.
5. **La risalita:** durante la risposta, un trascinamento di 4 px verso il basso (risalita) → `following` falso, la lista
   non si muove più per 2 s mentre la risposta cresce, la pillola c'è; il tocco sulla pillola → in fondo e `following` vero;
   tornando in fondo col dito, `following` vero e la pillola sparisce.
6. **La pillola:** non c'è sulla pagina vuota né col seguito acceso; sta sopra il composer (il suo bordo basso sopra il
   bordo alto del campo) anche a tastiera aperta; ha «Vai in fondo»; con «Riduci movimento» entra senza animazione.
7. **`questionOnTopWithKeyboard`** (§ 2.6, tastiera simulata) e la stessa con una domanda in coda.
8. **P-67** (§ 2.5): `growthDuringAnimatedScrollEndsAtBottom` e `growthWithKeyboardSlotReachesEnd` (questa con
   `distance() == 0` e `scroll.follow` al posto della riga del registro) **col recupero spento** (`mount(local = false)`); la
   stessa crescita dentro un `fluidChatTurn` ancorato; le quattro `stopDescent` solo come prove che il recupero non scatta;
   i due movimenti istantanei (se restano rossi: nel report, fuori dal totale, non bloccano).
9. **Nota 16:** se Robolectric lo regge, nel fotogramma del taglio di «Rigenera» su una risposta lunga in fondo il bordo
   alto della domanda non salta più di 48 dp; se no, lo si scrive e vale il video V2.
10. La rotazione a metà risposta (`StateRestorationTester` sulla lista, o `ActivityScenario.recreate()` sulla pagina vera
    se si pilota): la domanda resta in cima e il seguito com'era.
11. `ChatRevealTest` verde; se la pagina ora si pilota in Robolectric, le due prove di N-T3 sulla pagina vera (§ 2.6).
12. `followBottomRunsOnTheScreenList` (`ChatPageTest.kt:299–308`) aggiornata: `revealTurn`, `fluidChatTurn` e `ChatJumpButton`
    al posto di `if (accepted) scroll.revealLatest()`.

### 9.8 I suggerimenti accesi (tappa 8)
1. **Dal motore vero** (`AssistantEngine.execute` col servizio finto, come `AnswerFailureBranchesTest`): una risposta col
   blocco finale `[[apri:Meteo]]` e quattro `[[segue:…]]` validi → in Room `chips` = **solo** `apri` e `followUps` = i primi
   tre; il `Done` ha gli stessi; un `[[segue:…]]` dentro un blocco di codice resta nel codice e non conta; **uno nel mezzo
   non conta e non resta nel testo**; `AskInput.followUps = 3` e `strictToolExecution = true` (come
   `StrictToolExecutionTest`). **Il testo in Room** (e nel `Done`) non ha `[[segue:` fuori dal codice. Questa prova dice
   anche se `AriaChips.accepts` deve accettare `segue` (E-5): la si scrive prima di toccare `AriaChips`.
2. Lo stesso dopo una lettura esterna (`app_collegate`), con un allegato, a voce, sull'overlay, da bloccato, con
   l'interruttore spento, in un turno privato: `followUps` vuoto in Room e nel `Done`; **`chips` senza nessun `segue`** e
   **il testo salvato senza `[[segue:` fuori dal codice**, in Room e nel `Done`; `AskInput.followUps = 0` **solo** a voce,
   sull'overlay e con l'interruttore spento (gli altri casi hanno `3`, § 3.1). E la funzione del § 3.5 provata da sola, con
   un `AskResult` scritto a mano che ha un `segue` fra i `chips` e un `[[segue:…]]` nel testo fuori e dentro un blocco di
   codice → il chip sparisce, il marcatore fuori dal codice sparisce, quello nel codice resta.
3. **Uno solo valido** dopo il filtro → `followUps` vuoto in Room e nel `Done`.
4. `FollowUpPolicy.FOLLOW_UP_ID == ChipParser.FOLLOW_UP_ID` e `MAX_CHARS == ChipParser.FOLLOW_UP_MAX_CHARS`.
5. **La fila:** tre chip d'azione e tre suggerimenti → i tre chip e un suggerimento; un chip e tre suggerimenti → quattro;
   l'ordine è chip prima; solo sotto l'ultima risposta; non su una fallita, fermata o in corso.
6. **Il primo tasto:** una lettera nel campo → i suggerimenti spariscono; il campo svuotato → tornano; un allegato o il
   microfono → spariscono; scrivendo, la lista non si ricompone (un contatore di composizione sull'item di prima).
7. **Il tocco:** manda la domanda (in modo testo, `revealTurn` col suo turno in `onStarted`); con Aria al lavoro per
   l'overlay il testo va nel campo.
8. Il testo mostrato non ha mai `[[segue:` mentre arriva, anche con l'interruttore spento.
9. L'interruttore: visibile; spento → il prompt di sistema torna quello della base e i suggerimenti già salvati non si
   vedono.
10. TalkBack: «Suggerimento: ‹testo›», pulsante, l'icona senza descrizione. **In RTL** la freccina è specchiata (la prova
    legge lo `scaleX` del livello grafico o confronta i pixel con quelli in LTR).

### 9.9 Le mutazioni
Come nella `.6b2`: prima della consegna, **tredici** modifiche a parte (le undici della prima versione del brief più le due
nate con la revisione, 12 e 13), ognuna deve far cadere almeno una prova (scrivi quali nel report):
1. i suggerimenti tenuti dopo una lettura esterna;
2. tenuti a voce;
3. la riga del prompt sempre accesa (con `AVAILABLE` passato come parametro);
4. il filtro dei nomi d'app spento;
5. i suggerimenti prima dei chip d'azione nella fila;
6. `revealTurn` non chiamata su «Rigenera»;
7. la pillola visibile col seguito acceso;
8. `collapse = null`;
9. `originSpoken` di nuovo col titolo;
10. `readAloud` con `message.text`;
11. la chiave del turno presa dall'id del messaggio invece che dal padre;
12. i `segue` lasciati in `result.chips` (§ 3.5, punto 1);
13. la soglia di due tolta: uno solo valido resta (§ 3.2).

**Con la linea di taglio `.6b3-a`** (solo le tappe 1–4, sulla R36) valgono le mutazioni 3, 4, 9, 10 e 13: sono funzioni
pure o codice della tappa 1, e la 3 si prova con `AVAILABLE` passato come parametro. Le altre aspettano la R38.

---

## 10. Il collaudo

### 10.1 Prima, nel ramo

- **Copioni nuovi del servizio finto** (`app/src/diProva/kotlin/dev/pampa/pampai/prova/ScriptedProvider.kt`, enum `Copione`
  a `:26–93`, `step` a `:169`), senza rete né chiavi, **senza link**:
  - **`seguiti`**: un paragrafo; un blocco ```` ```kotlin ```` con dentro `[[segue:Dentro il codice]]`; un paragrafo con
    `[[segue:Nel mezzo]]` a metà frase; un paragrafo finale; poi, una riga ciascuno, `[[apri:Meteo]]`,
    `[[segue:Fammi un esempio]]`, `[[segue:E per domani?]]`, `[[segue:Spiegalo più semplice]]`,
    `[[segue:Questo suggerimento è troppo lungo perché supera di molto i sessanta caratteri]]`. Atteso con la R38: la fila
    «Apri Meteo», «Fammi un esempio», «E per domani?», «Spiegalo più semplice»; nessuno degli altri. Sulla R36: solo «Apri
    Meteo» (i `segue` non passano dal filtro di oggi);
  - **`seguiti_lettura`**: la prima chiamata chiede lo strumento `app_collegate` (un lettore esterno,
    `MemoryProvenance.kt:19`, offerto nel gruppo ARIA come gli altri di `READ_TOOLS`, `ScriptedProvider.kt:225`); la seconda
    risponde col testo di `seguiti`. Atteso: solo «Apri Meteo»;
  - **`lento`**: il testo di `lungo` (`LONG_TEXT`) a pezzi di 12 caratteri **ogni 60 ms** (circa 20 s): il tempo per i
    gesti sul Tab e sull'emulatore;
  - restano `testo`, `lungo`, `errore`, `varianti`, `codice` e gli altri.
- **La domanda lunga** per i dispositivi (si scrive col comando di `agent-device`, una riga sola, senza link, 470 caratteri
  circa):
  «Domanda lunga di prova per la compattazione. **Primo punto**: il conto 2*3*4 deve restare com'è, e anche snake_case.
  Secondo punto: `codice in linea` dentro la frase. Terzo punto: questa frase serve solo ad allungare la domanda oltre i
  quattrocento caratteri, così la bolla si compatta in tre righe con la sfumatura e Mostra tutto. Quarto punto: toccandola
  si apre e si richiude, e la pressione lunga apre ancora il menu con Copia.»
- **Il registro `ChatFollow`** aggiornato (§ 2.5), solo nella `debug`.
- **Gli APK** `debug` e `prova` (R8) firmati, con lo SHA-256, nella cartella di consegna; `versionCode` uguale o più alto di
  quello della `.6b2` (Room v15 uguale: nessuna migrazione).

### 10.2 Sul Tab S9 (circa 35 minuti, **senza cambiare impostazioni di sistema**)

La finestra la chiede l'orchestratore al thread dell'engine, col copione (APK con SHA-256, passi, ripristino). Regole di
`brief-comune.md`: mai `dev.pampa.pampai`; `--user 0`; niente strumenti che scrivono; **mai il selettore di condivisione**;
**mai la galleria né i file di Alessio**; **nessun tocco su un link**; una sola chiave verificata, quella finta; niente
TalkBack, aptica di sistema, «Riduci animazioni», rotazione, tema, volume (tutto questo è sull'emulatore); video e catture
analizzati come scritto lì, con la sezione «Difetti visivi in tutta l'app».

**`adb` solo come lo permette `brief-comune.md`** («per aprire app, toccare e catturare si usano gli strumenti dei
dispositivi di T3 … `adb` solo per installare e leggere i registri»): `install` / `uninstall --user 0` e `logcat`. Tutto il
resto (aprire, toccare, scrivere, catturare, il video, l'albero accessibile) passa da `device_open` e dal comando
`agent-device`. Sul Tab **nessuna impostazione di sistema si legge né si cambia**: non serve rileggerle alla fine.

| Min | Passo | Catture e registri | Cosa si guarda |
|---|---|---|---|
| 0–4 | **T0 Preparazione.** Se c'è, `uninstall --user 0 dev.pampa.pampai.debug`; `install --user 0` della `debug` della `.6b3` (SHA-256 controllato); primo avvio («Lo faccio dopo», il consenso); copione `testo` | — | niente di sporco all'avvio |
| 4–7 | **T1 La pagina vuota.** Chat nuova | **C1** | Perla grande, saluto, **tre** suggerimenti (niente «Riprendi»: nessuna chat ancora), testo intero; nessun titolo né ricordo |
| 7–12 | **T2 La domanda lunga.** Copione `lento`; si scrive la domanda lunga del § 10.1 e si manda; catture subito dopo; tocco sulla domanda; di nuovo; pressione lunga (poi Indietro, nessuna voce scelta) | **C2** subito dopo l'invio, **C3** aperta, **C4** richiusa, **C5** il menu | la domanda **in cima** sotto la barra, **compatta** in tre righe con la sfumatura e «Mostra tutto», sotto l'inizio della risposta; **grassetto** e `codice` disegnati, `2*3*4` e `snake_case` intatti; il tocco apre e richiude; il menu ha Copia e Modifica e rinvia; la forma e il colore (§ 1.2) |
| 12–18 | **T3 Lo scorrimento.** **Su una chat nuova** («Nuova chat»: la chat di T2 resta come chat **A**, questa è la chat **B**). Copione `lento`, domanda corta; video **V1** dall'invio alla fine (con `agent-device`); a metà, quando la lista segue, un trascinamento **di circa 30 px verso il basso** (risalita); 3 s fermi; tocco sulla pillola ↓; si lascia finire | **C6** dopo la risalita (la pillola), **C6b** 3 s dopo; registro `ChatFollow` | la domanda va in cima; la lista segue solo dopo che la risposta passa il fondo; **alla risalita si ferma** (`seguito spento` nel registro; C6 e C6b uguali nella zona della lista mentre la risposta cresce); la pillola sopra il campo; il tocco torna in fondo e riprende a seguire; a fine risposta l'ultima riga e la fila dei chip **sopra il campo** (P-67) |
| 18–21 | **T4 «Rigenera».** Nella chat B, sulla risposta di `lento` in fondo: «Rigenera ▾» → «Di nuovo»; video **V2** a 120 Hz | — | nel fotogramma del taglio **nessun salto di circa 440 px** (nota 16): la domanda resta o va in cima con la molla; mai le due versioni nello stesso fotogramma (il taglio della `.6b1`) |
| 21–27 | **T5 I suggerimenti.** Nella chat B. Copione `seguiti`: una domanda; si scrive una lettera nel campo, la si cancella; tocco su «Fammi un esempio». Poi `seguiti_lettura`, poi `errore`. Poi Impostazioni → «Cosa può fare Aria» → «Suggerimenti dopo la risposta» spento, `seguiti`; riacceso | **C7** la fila, **C8** con la lettera, **C9** dopo `seguiti_lettura`, **C10** dopo `errore`, **C11** a interruttore spento | la fila «Apri Meteo» + tre suggerimenti, nessuno di quelli che non valgono; spariscono alla lettera e tornano; il tocco manda la domanda (che va in cima); dopo la lettura, l'errore e a interruttore spento **nessun suggerimento** |
| 27–30 | **T6 L'ordine e «Riprendi».** Si fissa dal cassetto la chat **più vecchia, A** (fissare non cambia `updatedAtMillis`, `C/db/PampaiDatabase.kt:243`), così A sta in cima alla lista; «Nuova chat»; «Riprendi l'ultima chat» | **C12** la pagina vuota, **C13** dopo il tocco | quattro suggerimenti, «Riprendi» senza titolo; apre **B**, la più recente, **non A**, la fissata: in C13 c'è la domanda corta di T3 o la risposta di `seguiti`, non la domanda lunga di T2 |
| 30–31 | **T7 La larghezza.** Una risposta di `lungo` nell'orientamento in cui il Tab già sta | **C14** | il testo in una colonna di circa 70–75 caratteri; il campo allineato alla colonna |
| 31–35 | **T8 `prova` (R8) e pulizia.** `install --user 0` della `prova`, avvio a freddo, T2 (solo C2), T5 (solo C7); `logcat` senza `FATAL`, ANR, SEC-35. Copione `spento`, `uninstall --user 0` di `dev.pampa.pampai.debug` | **C15** | nessun crash; il Tab come prima |

**Da tagliare per primo, se il tempo stringe:** T7, poi T6. Da tenere sempre: T2, T3, T5.

### 10.3 Sull'emulatore (col lucchetto)

`Medium_Phone` con `-gpu host -memory 4096`, col lucchetto comune (`emu-lock.ps1`), `--user 0`, `debug` installata
all'inizio e disinstallata prima di rilasciarlo. Qui si cambiano le impostazioni di sistema, e alla fine si rimettono (o si
spegne l'emulatore senza salvare lo stato). **`adb` solo per installare, disinstallare e leggere i registri**, come sul Tab
(§ 10.2): le impostazioni di sistema (dimensione del testo e della visualizzazione, tema scuro, «Rimuovi animazioni»,
TalkBack e «Display speech output») si cambiano **dall'app Impostazioni di Android** con `agent-device`; l'albero
accessibile si legge con lo snapshot di `agent-device`; il permesso del microfono si dà dal suo dialogo nell'app.

1. **E1 TalkBack.** La domanda lunga compatta: TalkBack dice lo stato e ha «Mostra tutto», che la apre; la pillola ↓ si
   chiama «Vai in fondo» e funziona; i suggerimenti «Suggerimento: …»; **la riga della provenienza** (una copia fatta con
   «Nuova chat da qui»): il titolo **una volta** (la barra), la riga «Continuata da «…»» con «Apri la chat di partenza»;
   cancellata la partenza, «La chat di partenza è stata cancellata.»; **N-T2**: con `lungo` si arriva al campo scorrendo
   col dito. Con «Display speech output», o lo snapshot di `agent-device` se il parlato non si legge.
2. **E2 Testo al 200 % e densità 560.** La pagina vuota coi quattro suggerimenti interi (D8); la domanda compatta con
   «Mostra tutto» intero; la fila dei chip che va a capo; la pillola che non copre il campo; la riga «Temporanea ·
   Continuata da …» su due righe col segno dentro il testo (N-2).
3. **E3 Tema scuro.** La domanda (forma e colore, catture accanto a quelle della `debug` di `main`); i suggerimenti leggibili.
4. **E4 Rotazione** a metà risposta (`lento`): la domanda resta in cima, il seguito com'era; una domanda aperta resta
   aperta.
5. **E5 «Riduci animazioni»** («Rimuovi animazioni» nelle Impostazioni di accessibilità): la domanda va in cima con un
   salto; la pillola entra di colpo; la bolla si apre senza animare l'altezza; **N-T3**: su una risposta lunga di `lungo`,
   con la pagina non in fondo, il tocco sull'ultima risposta apre la riga delle azioni e la pagina salta fino a metterla
   sopra il campo.
6. **E6 Tastiera.** Con la tastiera aperta si manda una domanda: la domanda sta sotto la barra **e si vede**; la risposta
   cresce sopra la tastiera; la pillola sopra il campo e la tastiera. **N-T3** con la tastiera aperta: la riga delle azioni
   dell'ultima risposta lunga, aperta col tocco, finisce sopra il campo.
7. **E7 I movimenti senza dito.** Durante `lento`, con TalkBack acceso, il gesto di scorrimento all'indietro di TalkBack
   fatto col comando di `agent-device` (se `agent-device` non lo sa fare, questa metà si salta e resta la prova al PC,
   § 9.7.8), e il tocco sulla fascia «Torna all'inizio»: la lista resta dove la si porta, non torna in fondo; registro
   `ChatFollow` (dal `logcat`).
8. **E8 Schermo largo**: **solo se** `agent-device` sa cambiare la dimensione della finestra dell'emulatore (con `adb wm` no,
   § 10.2): la risposta in una colonna di circa 70–75 caratteri, il campo allineato (O3). Se no si salta: O3 si guarda sul
   Tab (T7) e al PC (§ 9.2.5).
9. **E9 La voce** (facoltativo): il permesso del microfono dato dal dialogo dell'app, copione `seguiti`, una domanda a voce:
   **nessun suggerimento**.
10. **E10 Pulizia.** Impostazioni rimesse dall'app Impostazioni (o l'emulatore spento senza salvare lo stato), copione
    `spento`, `uninstall --user 0`, lucchetto rilasciato.

### 10.4 Per Alessio, a mano, quando vuole (2–3 minuti)

- **Il dito sul Tab** durante una risposta di `lento`: si ferma davvero alla prima risalita? La pillola ↓ è comoda?
- **La domanda**: forma e colore (Q-1 A), con le catture del § 1.2; la codina che non c'è più (l'eccezione del § 11.2) gli
  va bene finché l'engine non la dà?

---

## 11. Criteri d'uscita

### 11.1 La `.6b3`
- Suite completa `--rerun` sui tre moduli via `gradle-slots`, sull'**anteprima della R38**, XML freschi: 0 falliti, 0 errori,
  0 saltati; nomi `@Test` sotto i 50 caratteri; `:app:compileProvaKotlin` e `:app:minifyProvaWithR8` riusciti; APK `debug`
  e `prova` firmati e verificati; **`verificaMetodiDex` verde** su `debug` e `prova` (il metodo più grande di PampAI nel
  report).
- **Room a v15**, `core-assistant/schemas/` identico alla base; una chiave nuova nel DataStore, `follow_up_suggestions`.
- `engine/` ed `engine.properties` toccati **solo** dall'orchestratore (l'anteprima); nessun permesso né provider nuovo;
  `piano.md` e `STATO.md` invariati.
- Il prompt di sistema identico a quello della base con i suggerimenti spenti, e fermo per la conversazione con la riga
  accesa (allegati, condivisioni, blocco e letture esterne non lo cambiano); **sotto i 1.300 gettoni** con la riga accesa
  (il numero nel report).
- Nessun `segue` fra i chip d'azione e nessun `[[segue:` fuori dal codice nel testo salvato, su nessuna superficie.
- Le prove d'uscita del piano: una domanda lunga compatta che sale in cima e lascia vedere l'inizio della risposta; aperta e
  richiusa col tocco; `2*3*4` che resta `2*3*4`; il seguito che parte quando la risposta supera il fondo e **si ferma a una
  risalita di pochi pixel**, con la pillola ↓ che riaggancia; i suggerimenti solo a risposta finita, mai dopo una lettura
  esterna, a voce o dopo un errore, che spariscono al primo tasto e non tolgono posto ai chip d'azione; la pagina vuota senza
  ricordi né titoli; il prompt sotto il tetto della `.2a` con la riga dei suggerimenti.
- Le note del § 7 chiuse, o scartate col motivo scritto lì.
- Nessun pollice e nessun «Pensa di più» nella chat.
- Collaudo Tab S9 **PASS** e analisi visiva **PULITO** (o solo note); emulatore **PASS**.
- **Le sole eccezioni accettate**, da scrivere nel report se capitano: (a) il lucchetto dell'emulatore non si libera: i passi
  E si fanno appena si libera, prima dell'unione; (b) il parlato di TalkBack non si legge: semantica con lo snapshot di
  `agent-device`, il parlato resta ad Alessio; (c) **la codina della domanda** (§ 11.2); (d) i due movimenti istantanei
  ancora rossi sull'anteprima (§ 2.5), fuori dal totale.
- Con la **linea di taglio**: la `.6b3-a` (tappe 1–4 sulla R36) o la `.6b3-bis` (tappa 8) hanno il loro report.

### 11.2 Cosa non deve regredire (si controlla nelle prove e nel collaudo)
- **I ritocchi di Alessio** (piano § 3.4, `F6b1-report.md` § 18): la barra in alto col menu a sinistra, il centro libero e
  il **modello in alto a destra** col menu a discesa; **Conversazioni a pagina intera** sul telefono e il cassetto sul
  tablet largo (PA-11); **la barra di scrittura** (la capsula che si allunga fino al microfono, Invio al suo posto, il «+»
  separato, l'**anello del contesto** subito prima di Invio, 20 dp sopra i gesti a tastiera chiusa e 8 dp sopra la tastiera);
  i pannelli del «+» che restano sopra la bozza; **il riprovo che non riparte da solo** (in pausa con «Conversazioni»
  davanti); **«Solo modelli gratuiti» ovunque**; gli accenti; la **domanda neutra a destra** (il grigio di oggi, l'angolo
  stretto dal lato di chi parla) e la risposta sul fondo libero, senza cornice; la Perla.
- **L'unica eccezione accettata: la codina.** La codina morbida che oggi sporge oltre l'angolo della domanda
  (`AriaUserBubble.kt:89–103`) si perde con la bolla dell'engine finché l'engine non la dà come opzione (§ 1.2): resta
  l'angolo di 6 dp di `TailShape`. La richiesta all'engine è fra le note del § 12; l'orchestratore la conferma con Alessio
  sulle catture del § 1.2.
- **La `.6b2`**: la riga delle azioni a richiesta (il tocco su una risposta, anche l'ultima) e il menu della pressione lunga;
  «Rigenera ▾» e le varianti; «Leggi» / «Ferma»; «Condividi» la chat come file; «Seleziona testo»; «Nuova chat da qui» con
  la riga della provenienza, il segno del ramo e Indietro che torna alla copia (N-E); la riga che si apre sotto il campo e
  scorre (N-T3); il contrasto delle icone (G4).
- **La `.6b1`**: l'aptica (al più 12 tick al secondo, «Riduci animazioni», «Vibrazione mentre scrive»), il testo che arriva
  entro 450 ms, il taglio netto di «Rigenera» e le frecce che sfumano, nessun `[[` in nessun fotogramma, la riga di stato e
  «Ci ho lavorato N s», gli errori a parole.

## 12. Consegna

- Commit sul ramo `f12/6b3-domanda-scorrimento`, in italiano, con la riga del co-autore, **uno per tappa** (più quello degli
  adattamenti della tappa 5). **Niente push.** Mai su `main`.
- Report in `docs/piano-4.0/F6b3-report.md`:
  - i commit e cosa coprono; i file toccati;
  - le scelte [O] di questo brief (§§ 1.1, 1.2, 2.2, 2.3, 2.4, 3.1, 3.2, 3.3, 3.6, 3.7, 4, 5, 6) e come sono state
    chiuse le domande del § 13;
  - **le firme dell'anteprima ricontrollate** (§ 8, punto 3) e le risposte ai punti del § 14;
  - la suite sull'R36 (tappe 1–4) e sull'anteprima, prima e dopo gli adattamenti; il rosso prima delle correzioni dove si
    può; le mutazioni del § 9.9 con le prove cadute;
  - i numeri: i gettoni del prompt con e senza la riga; il confronto della bolla (colori misurati, la coda); la larghezza
    della colonna; il recupero di `ChatFollow` tolto o no, e perché;
  - i ripieghi rimasti (quelli della `.6b1` e della `.6b2` per P-43, P-60, P-82…) con la sottofase che li toglie;
  - le note per l'engine nate qui, con file e riga. **Almeno queste** (il numero P-… lo dà l'orchestratore):
    - **la codina della domanda come opzione della bolla**: in `FluidUserBubble`, `FluidQueuedBubble` e `FluidLiveBubble`
      (BUB:139–140, :181–182, :664–665), anche senza vetro, la codina morbida che sporge dal lato di chi parla (la forma di
      `questionTail`, `F/chat/AriaUserBubble.kt:89–103`, specchiata in RTL), oggi impossibile dall'app perché senza vetro la
      bolla è solo `background(color, shape)` (EST:107) e il `modifier` copre la riga intera;
    - **un modo stabile per trovare la superficie della bolla della domanda** (un tag o un parametro), se le prove non la
      trovano dal nodo con le azioni (§ 1.1);
    - i due movimenti istantanei, se restano rossi (§ 2.5);
    - la fascia «Torna all'inizio» che prende il primo fuoco di TalkBack (§ 7);
  - per l'orchestratore: il § 5 del piano (C5 non slitta: la `.6b3` la chiude con P-46); il § .6 del piano (l'ordine sotto
    la risposta come applicato qui, la lettura di «al più quattro»); la riga di `STATO.md` sulla chiave nuova.
- **I file di questa sottofase:** `F/chat/` (`ChatRoute`, `ChatMessages`, `ChatFollow`, `ChatViewModel`, `VersionSwitcher` solo
  se serve, `AriaMarkdown` solo se serve; nuovi `AriaQuestion`, `ChatTurns`, `ChatJumpButton`, `AnswerChipRow`; **via**
  `AriaUserBubble`), `F/assist/AssistFileChatRoute.kt` (solo la bolla della domanda), `F/settings/AssistantSettingsItems.kt`,
  `F/settings/SettingsDirectory.kt`, `C/chat/FollowUps.kt` (nuovo), `C/chat/Greetings.kt`, `C/prompt/PromptBuilder.kt`,
  `C/prompt/AriaChips.kt` (solo per il punto E-5), `C/runtime/AssistantEngine.kt` (in funzioni sue), `C/db/ConversationsRepository.kt`
  (solo `Message`, `complete`, `toModel`, `pathExchanges`), `C/settings/PampaiSettingsStore.kt`, i copioni in `app/src/diProva`,
  le prove. **Non** si toccano: lo schema, il manifest, la navigazione, il campo (`ChatComposer`, `AssistantComposer`,
  `ComposerPopover`, `PlusMenu`, `ContextRing`: sono della `.6c`, salvo `.fluidReadingWidth(ChatReadingWidth)` del § 6).

---

## 13. Domande per Alessio

**Chiuse da Alessio il 13/12, tutte con l'opzione raccomandata:** Q-1 **A** (la bolla grigia come oggi, con la forma
`TailShape` e la codina se l'engine la disegna), Q-2 **A** (600 dp per la risposta e per il campo), Q-3 **A** (i
suggerimenti restano riaprendo la chat, finché non si scrive). Le catture affiancate del § 1.2 si fanno lo stesso, per il
report.

| # | Domanda | Opzioni | Raccomandazione | Dove entra |
|---|---|---|---|---|
| **Q-1** | La domanda con la bolla dell'engine (P-63): quale aspetto? | **A)** quello di oggi: la forma `TailShape` dell'engine coi colori di oggi (grigio neutro), e la codina che sporge se l'engine la disegna (se no, la si chiede all'engine come opzione); **B)** quello dell'engine: `TailShape` con `neutralColors()` (`surfaceContainerHigh`, un filo di lilla), uguale per tutte le app Pampa; **C)** decido guardando le due catture affiancate | **A**: i ritocchi non regrediscono, e la bolla è comunque quella dell'engine | § 1.2, tappa 6 |
| **Q-2** | Sullo schermo grande, quanto è larga la colonna della chat? | **A)** 600 dp per la risposta **e** per il campo (circa 70–75 caratteri per riga); **B)** 600 dp solo per la risposta, il campo resta largo come oggi (760 dp); **C)** 680 dp per tutti e due (circa 85 caratteri) | **A**: si legge meglio e campo e testo stanno allineati | § 6, tappa 2 |
| **Q-3** | Riaprendo una chat, i suggerimenti sotto l'ultima risposta ci sono ancora? | **A)** sì, finché non scrivi o non parte un'altra domanda; **B)** no, solo subito dopo la risposta | **A**: è più semplice da capire, e il primo tasto li toglie comunque | § 3.6, tappa 8 |

## 14. Punti da chiedere all'engine prima della tappa 6

Dall'estratto non si capiscono. L'engine li sta verificando sul codice della R38 (E-2 ed E-9 anche con prove); le risposte
arriveranno in `D:\pampai-build\engine-anteprima\risposte-6b3.md`, che alla revisione di questo brief non c'era ancora. **Chi
implementa lo legge all'inizio della tappa 5**; la risposta va nel report. Finché non c'è, vale la strada scritta nel
paragrafo citato. **Due cose valgono comunque**, qualunque sia la risposta: i `segue` si tolgono sempre dai chip e dal testo
salvato (E-5, E-6, § 3.5), e la codina è un'eccezione accettata finché l'engine non la dà (E-7, § 11.2).

| # | Il punto | Perché conta | Strada intanto |
|---|---|---|---|
| **E-1** | `scroll.revealTurn(key)` (FFB:270) accetta una chiave che non è ancora fra gli item (la domanda non è ancora in Room), e la aspetta? | PampAI calcola la chiave all'invio, prima che la domanda arrivi in Room | § 2.3: chiamata in `onStarted`, subito, o da un effetto che aspetta la chiave (600 ms); mai per una domanda finita in coda |
| **E-2** | Lo spazio libero di `fluidChatTurn` (FFB:358) tiene conto degli item **dopo** il turno (l'item della tastiera di PampAI, le domande in coda)? La scheda dice che il padding in fondo deve contenere anche la tastiera (EST:72), ma PampAI dalla `.6b1` mette la tastiera in un item per non ricomporre la pagina a ogni passo dell'animazione | con la tastiera aperta la domanda in cima potrebbe uscire di vista | § 2.6: prima la prova, poi si decide |
| **E-3** | `fluidChatTurn` per **ogni** turno, o solo per quello nuovo coi messaggi storici in item loro (EST:78)? Si possono mescolare con item normali (la riga della provenienza, la coda, la tastiera)? Serve un `contentType` (la firma non lo ha, EST:51)? | la forma della lista | § 2.2: ogni turno, salvo che la scheda dica altro; nessun `contentType` |
| **E-4** | Lo slot `below` di `FluidAssistantBubble` (BUB:349–350) sta **dopo** `actions` (e dopo chip e riga del servizio)? Compare solo con `settled`? | l'ordine sotto la risposta vuole i chip in fondo | § 3.6: `below` se sta dopo, se no in fondo alla colonna di `actions` |
| **E-5** | `ChipParser.parse(accept, …, followUps)` (CP:203) passa anche i seguiti da `accept` (`AskInput.chipFilter`)? Con `followUps = 0` (o un `segue` non valido) il `segue` può finire nei `chips`? | `AriaChips.accepts` è il filtro dei chip d'azione di tutte le superfici | § 3.5: i `segue` si tolgono **sempre** da `result.chips`; `AriaChips` accetta `segue` solo se la prova § 9.8.1 dice che serve |
| **E-6** | Con `followUps = 0`, o fuori dalle ultime righe, un `[[segue:…]]` scritto lo stesso (`segue` è fra i `KnownTypes`, CP:53) si toglie dal testo salvato o resta? | «Copia», «Leggi» e «Condividi» lo porterebbero fuori | § 3.5: PampAI lo toglie **sempre** dal testo fuori dal codice; prove § 9.8.1–2 sul testo in Room |
| **E-7** | Il «raccordo da 6 dp» della scheda (EST:196) è la codina che sporge? Si può avere la codina senza vetro? | i ritocchi non devono regredire | § 1.2: senza vetro la bolla è `background(color, shape)` (EST:107), quindi la codina si perde: **eccezione accettata** (§ 11.2) e richiesta all'engine (§ 12); i colori di oggi passano con `AriaQuestion.colors()` (Q-1 A) |
| **E-8** | Lo stato «compatta / aperta» lo salva la bolla per `messageKey` (con la rotazione e la morte del processo), o l'app deve tenerlo? Quali sono le parole di TalkBack? | prova § 9.6.3 | si prova; se non resta, l'app lo tiene in un `rememberSaveable` per conversazione |
| **E-9** | La R38 rende pilotabile in Robolectric `FluidFollowBottom` dentro `FluidScreen` (oggi cade in `jumpToEnd` con «performMeasureAndLayout called during measure layout», `F6b2-report.md:1230`)? | le prove della pagina vera (§ 9.7) | § 2.6: le due strade (la pagina vera, o la lista di prova coi pezzi veri e la prova sul sorgente) |
| **E-10** | P-67 copre «le due file di tasti sotto una risposta fallita» (l'estratto dice che non è scritto alla lettera, EST:287)? E i due movimenti istantanei? | il recupero di `ChatFollow` si toglie solo se sì | § 2.5: decidono `growthDuringAnimatedScrollEndsAtBottom` e `growthWithKeyboardSlotReachesEnd` col recupero spento; i movimenti istantanei rossi non bloccano |
