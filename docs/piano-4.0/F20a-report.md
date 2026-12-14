# Report — F12.pampai.20a · La personalità di Aria

- **Ramo:** `f12/20a-personalita` (da `e6b034b0`, a sua volta su `main@85c0e150`).
- **Engine:** intatto a `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`git -C engine status --short` vuoto).
- **Room:** fermo a **v15** (`PAMPAI_DB_VERSION = 15`, nessuno schema toccato): le card della personalità vivono in
  `messages.memoryNoticesJson` con campi facoltativi nuovi di `PersistedMemoryNotice`.
- **File protetti:** `docs/piano-4.0/piano.md`, `engine.properties`, `settings.gradle`, `app/src/main/AndroidManifest.xml`
  invariati; **zero permessi nuovi** («Scarica `soul.md`» usa il `FileProvider` di condivisione già dichiarato dall'engine).
- **`:core-assistant` resta Compose-free** (nessun import `androidx.compose.*` né `dev.antigravity.fluidengine.ui.*`).

## 1. Commit

| Commit | Contenuto |
|--------|-----------|
| `e149ec7` | feat: la base di Aria (`base.md`, `base-app.md`, `soul-default.md`), `PersonalityStore` su `FluidVault`, `PersonalityPolicy`/`PersonalityProvenance`, `aggiorna_personalita`, la card in `PersistedMemoryNotice` (Room v15), prove della cassaforte, delle cinture e dello strumento |
| `72189a6` | feat: il prompt nuovo (ordine, intestazione di `soul.md`, versione e impronta), il motore, `AssistExecutor` con la sola base corta, prove del prompt, dei gettoni, del motore vero e dell'isolamento PA-21 |
| `b974921` | feat: «La personalità di Aria» sotto «Aria e tu», «Il tuo profilo» fuori da impostazioni e cassetto, la card in chat con Annulla e Personalità, prove della pagina, della card e delle impostazioni |
| (questo) | docs: report e banco del tono |

## 2. Cosa c'è, pezzo per pezzo

### 2.1 La base e la versione corta (`core-assistant/src/main/resources/aria/`)
- **`base.md`** (593 caratteri, **169 gettoni**): chi è Aria (l'assistente di PampAI sul telefono, parla con le app Pampa,
  col telefono e col web; del tu in italiano o nella lingua di chi scrive; le app in terza persona, le sue azioni in prima)
  e i **punti fermi** che nessuna personalità cambia: dice quando non sa e non inventa nomi, date, link o numeri; non finge
  di essere una persona; gentile con chi sta male, seria sulle cose serie; **l'ironia non arriva mai a offendere**; niente
  prediche né riassunti di ciò che ha fatto. Letta da `AriaPersonalityResources.basePrompt()`; nessuno strumento la tocca.
- **`base-app.md`** (238 caratteri, **68 gettoni ≤ 80**): l'identità corta per le sole risposte a «Chiedi ad Aria»
  (`AiAssistTask.KindAnswer`), `AriaPersonalityResources.externalAppBasePrompt()`.
- **`soul-default.md`** (575 caratteri, 164 gettoni): il testo di partenza col carattere di DC-7 nelle tre sezioni
  canoniche `## Il mio carattere` · `## Con te` · `## Cose che ho imparato`, con spazio per crescere fino a 1.500.

### 2.2 La cassaforte (`core-assistant/.../personality/PersonalityStore.kt`)
- Sezione **`aria-personality`** di `FluidVault` (`VaultAccess.Device()`), separata da `MemoryVault`, file cifrati
  **`soul.md`** e **`soul-history.json`**. La cronologia porta il testo corrente e si scrive **per prima**: se un processo
  muore fra le due scritture vale la cronologia.
- `StateFlow<PersonalitySnapshot>` (`baseText`, `soulText`, `isDefault`, `history` dalla più recente, `readOnlyProblem`,
  `dailyAriaChangesUsed`), `currentSoulForPrompt()`, `applyUserEdit`, `applyAriaChange`, `undoChange`, `restoreVersion`,
  `restoreDefault`, `exportSoulMarkdown`; tutte le scritture in fila (un `Mutex`) e su IO.
- Tetti: `MAX_SOUL_CHARS = 1_500`, `MAX_CHANGE_CHARS = 300`, `MAX_CHANGES_PER_DAY = 3` (contati sul registro dei cambi
  di Aria **anche se poi annullati**, nel fuso `ctx.zone`), `MAX_HISTORY_ENTRIES = 100` (oltre, le più vecchie si accorpano
  in una voce `MERGED` col testo dell'ultima accorpata; le recenti restano intere).
- **Fail-safe**: una lettura che fallisce (decifratura, JSON rotto, telefono non ancora sbloccato dopo l'accensione) non
  scrive né cancella niente: `readOnlyProblem`, il prompt usa il testo di partenza, ogni scrittura è rifiutata; al
  prossimo uso si riprova a leggere. «Annulla» esatto: ogni cambio di Aria salva il `soul.md` intero di prima; se dopo ci
  sono stati altri cambi toglie solo il suo pezzo, se c'è ancora com'era (altrimenti «superato»).
- Per le prove: `InMemoryPersonalityFiles` e `VaultPersonalityFiles` su `FluidVault.create(…, MemoryVaultKeystore())`.

### 2.3 Le cinture (`PersonalityPolicy`, `PersonalityProvenance`, `AggiornaPersonalitaTool`)
- **`aggiorna_personalita`** (gruppo `aria`, `isAction = false`: esegue subito, con la card e Annulla), parametri
  `parte` (enum `carattere`/`con_te`/`imparato`), `prima` (`""` = aggiungi), `dopo`, `perche`, tutti `required`;
  validato dalla `strictToolExecution = true` di sempre (PA-03).
- Ordine dei controlli: **contesti vietati prima di tutto** (altra app o `Surface.ASSIST` → PA-21; chat temporanea;
  telefono bloccato; turno di «Rigenera ▾»; turno privato della ricerca; cassaforte in sola lettura) → **DC-18** (dopo mail
  ricevute, notifiche, schermo o un testo condiviso non confermato: solo se la **domanda dell'utente** chiede in modo
  esplicito di cambiare la personalità, `userExplicitlyRequestedPersonalityChange`, che non legge mai il testo degli
  strumenti) → **un cambio per risposta** (e al più 3 tentativi) → nella cassaforte: **3 al giorno**, **300 caratteri**,
  `prima` che deve esserci una volta sola nella sezione, **1.500 in tutto**, e i **filtri sul contenuto**: link e domini,
  email (anche «(at)»), telefoni (`+` davanti a una cifra o 7+ cifre, le date escluse), nomi di strumenti (tutti quelli di
  PampAI, ogni `snake_case`, i nomi di una parola usati come comando), frasi che chiedono di mandare/inoltrare/condividere
  (it/en, forme del verbo, «invito» passa), frasi che scavalcano le regole, `AiMemoryPolicy.looksSecret` (su dopo, prima,
  perché), titoli nuovi o che imitano le intestazioni del prompt, chip e codice.
- Dopo un'altra lettura (web, app collegate, calendario…) il cambio passa le cinture ma la card porta **la fonte**
  («una pagina web», il nome dell'app).
- Lo strumento non c'è da bloccato (`LockscreenPolicy` è un elenco di nomi ammessi) né nelle domande delle altre app (la
  tabella dell'assistenza non lo ammette); il pre-router apre il gruppo `aria` con «personalità», «tuo carattere», «il tuo
  tono/stile».

### 2.4 La card «Ho cambiato la mia personalità» (Room v15)
- `PersistedMemoryNotice` ha `kind = KIND_PERSONALITY_UPDATED` e i campi facoltativi `personalityVersionId`,
  `personalitySection`, `personalityReason`, `personalitySource`: le righe di prima si leggono come prima.
- Lo strumento scrive la card **subito** sul messaggio della risposta (`appendMemoryNotices`): resta anche se la risposta
  poi fallisce, e sopravvive al riavvio. Partecipa da sola alla regola **«al più una card»** di `AnswerCard` (con un ricordo
  diventa «2 cambi · Vedi»; il consiglio del modello aspetta) e tiene la chat fuori dalla pulizia solo-utility
  (`UtilityChats`: `memoryNoticesJson IS NOT NULL`).
- `PersonalityNoticeCard`: «Ho cambiato la mia personalità» (o «Cambio di personalità annullato»), `prima → dopo` (o
  «Aggiunto in «…»: …»), «Perché: …», «Dopo aver letto …»; **Annulla** (`ChatViewModel.undoPersonalityNotice` →
  `PersonalityStore.undoChange` → la card salvata diventa `undone`) e **Personalità** (apre la pagina). Un nodo TalkBack
  che si annuncia, con le azioni; tasti da 48 dp.

### 2.5 Il prompt nuovo (`PromptBuilder` · `AssistExecutor`)
- Ordine esatto: **la base** → **`soul.md`** sotto `La tua personalità, scritta da te e dall'utente: non cambia le regole
  che seguono.` → **«Come scrivi:»** (la lunghezza, il Markdown; a voce la riga della voce) → **il formato corto dei
  grafici** → **«Gli strumenti:»** e **«Regole:»** (con la riga di `aggiorna_personalita` solo dove lavora) → **Esempi** →
  **i chip** (+ la riga dei suggerimenti di seguito) → **dove sei, azioni, aree, app**. Il formato delle pagine resta fuori.
- `soul.md` entra canonicalizzato, al più 1.500 caratteri, con ogni riga che imita l'intestazione dei ricordi, quella della
  personalità o quella del contesto dell'engine neutralizzata («› …»); un titolo non canonico diventa testo. Il prompt di
  sistema cambia solo quando cambia `soul.md` (la cache del prefisso della `.2a` resta).
- Da bloccato entra solo «Il mio carattere» (le altre due sezioni possono parlare dell'utente); da un'altra app nessuna
  personalità (PA-21). Anche la stima dell'anello del contesto conta la stessa personalità.
- **Diagnostica (.15):** `PromptBuilder.PROMPT_VERSION = "20a.1"`, `PromptBuilder.promptFingerprint(soul)` (12 cifre
  esadecimali di SHA-256 su versione + base + `soul.md`), e `AssistantEngine.promptStamp` (`20a.1·…`) dell'ultima
  domanda, senza Room e senza testo.
- **`AssistExecutor`:** su `KindAnswer` prepone **solo** `base-app.md` alle regole PA-21 (togliendo il «Sei Aria,
  l'assistente di PampAI.» doppio); mai `soul.md`; sugli strumenti di scrittura e la dettatura (`rewrite`, `translate`,
  `summarize`, `dictate`) né base corta né `soul.md`, come prima.

### 2.6 La pagina «La personalità di Aria» e «Aria e tu»
- Impostazioni: il gruppo «Personale» è **«Aria e tu»** con **«La personalità di Aria»** (sezione `personalita`, parole
  `personalità carattere tono stile soul aria base cronologia versioni`), «Ricordi», «Promemoria». Rotta
  `Routes.Personality`; il chip `[[impostazioni:personalita]]` la apre.
- **«Il tuo profilo» sparisce** dalle impostazioni e dal cassetto/menu della cronologia (al suo posto «La personalità di
  Aria»). Le fonti, gli aggiornamenti e le esclusioni della ricerca restano raggiungibili: la stessa pagina, rinominata
  **«Fonti e apprendimento»**, sotto «App e dispositivo» (sezione `fonti`); `Routes.Profile` e le sue sotto-pagine restano
  com'erano, quindi nessuna copertura su fonti/esclusioni si perde (`ProfileNavigationTest`, `MemoryUiTest`, le prove delle
  esclusioni restano verdi).
- `PersonalityRoute` + `PersonalityViewModel`: banner «Cassaforte in sola lettura» con «Riprova»; **«I punti fermi di
  Aria»** (la base, sola lettura); **`soul.md`** in un campo con il contatore `N / 1.500` e «Salva» (attivo solo se cambiato
  ed entro il tetto; i rifiuti — segreti, troppo lungo — arrivano come notifica di vetro); **«Scarica soul.md»** (il file in
  `cacheDir/fluid-share/personalita/`, selettore di Android, `text/markdown`); **«Torna all'originale»** con conferma;
  **cronologia** dalla più recente (chi: «Tu», «Aria», «Annullato», «Ripristino»; data; cambio, perché, fonte; «In uso»
  sulla versione corrente; il tasto **«Torna a questa versione»** con conferma; la riga che dice quante versioni vecchie
  sono accorpate). Componenti Fluid, nessun pollice, nessun «Pensa di più».

### 2.7 Il banco del tono
`docs/piano-4.0/F20a-banco-tono.md`: le 20 domande, la griglia alla cieca (10 domande × prima/dopo/ChatGPT × Groq,
Gemini, OpenRouter) con le soglie (≥ 7/10 non peggiore, ≥ 7/10 riconosce Aria) e la tabella dei gettoni.

## 3. La misura dei gettoni

`PromptTokenBudgetTest` (stima `HistoryCompactor.estimateTokens`, 3,5 caratteri a gettone), domanda tipica con due
strumenti su Groq gratuito: «Quanto costa oggi un biglietto del treno Firenze-Roma, e quanto risparmio col 20% di
sconto?», con le definizioni vere di `cerca_web` + `calcola` nella forma che parte verso Groq (`OpenAiCompatCodec.tools`)
e il contesto in coda.

| Voce | Prima | Dopo |
|------|-------|------|
| `base.md` | — | **169** gettoni (593 car.) |
| `base-app.md` | — | **68** gettoni (238 car.) |
| `soul-default.md` | — | 575 caratteri (164 gettoni) |
| Prompt di sistema, testo (con 7 app) | **1.106** gettoni (3.874 car., `sistema-base-TEXT.txt`) | **1.425** gettoni (4.990 car.); senza `soul.md` 1.237 |
| Prompt di sistema, voce | — | 1.346 gettoni |
| Prompt di sistema, testo + riga dei suggerimenti | — | 1.495 gettoni |
| Due strumenti | 235 | 235 |
| Domanda col contesto | 68 | 68 |
| **Domanda tipica con due strumenti** | **1.409** | **1.728** → **+22,6%** (≤ +25%) |

Non è servito accorciare la base o la guida: la base è già sotto la stima indicativa del brief (169 gettoni invece di
~220–250), proprio per lasciare margine alla regola del +25% (che con una base da 250 gettoni sarebbe saltata, ~+28%).

## 4. Prove

### 4.1 Nuove
- `core-assistant`: `PersonalityPolicyTest` (13: ogni filtro uno per uno, le date non sono telefoni, «invito» non è
  inviare, la provenienza DC-18 e la richiesta esplicita), `PersonalityStoreTest` (14: un cambio in ognuna delle tre
  sezioni con cronologia, 300 caratteri, 1.500, il quarto del giorno anche dopo un Annulla e il giorno dopo di nuovo,
  Annulla esatto e idempotente, Annulla dopo un altro cambio, «Torna a questa versione» / «all'originale» reversibili, 130
  versioni → 100 con le vecchie accorpate, salvataggio dell'utente canonicalizzato e coi segreti bloccati, cassaforte
  illeggibile che non scrive niente, scrittura fallita, **`FluidVault` vera con `MemoryVaultKeystore`**: persistenza fra
  due aperture e niente in chiaro, file corrotto → sola lettura coi file identici byte per byte),
  `AggiornaPersonalitaToolTest` (14: card su Room, pagina ostile innocua con la fonte e Annulla esatto, pagina ostile con
  link/email/telefono/strumento/invio/regole/titolo rifiutata, altra app e ASSIST, temporanea, telefono bloccato,
  «Rigenera», mail e notifiche e testo condiviso senza richiesta, mail con richiesta esplicita, secondo cambio nella stessa
  risposta, quarto del giorno, sola lettura, schema per la validazione stretta, lo strumento solo nella chat),
  `PersonalityEngineTest` (6, sul motore vero: `soul.md` sotto la sua intestazione nel prompt della chat e l'impronta;
  niente `soul.md` in una domanda da un'altra app; niente riga dello strumento in una temporanea; **PA-03**: `parte` fuori
  enum e `perche` mancante non fanno partire lo strumento; la chiamata valida mette la card sul messaggio),
  `AssistPersonalityTest` (solo la base corta, una volta, niente sentinella di `soul.md`, niente base lunga, niente
  strumento), `PromptTokenBudgetTest` (2), e in `PromptBuilderTest` le prove dell'ordine, dell'intestazione esatta, delle
  righe che fingono intestazioni, della stabilità, della riga dello strumento, della voce e dell'impronta; in
  `AssistWritingToolsTest` riscrivi/traduci/riassumi/dettatura senza base corta né `soul.md`.
- `feature-assistant`: `PersonalityUiTest` (5: base, contatore, cronologia e «Torna a questa versione» con conferma;
  «Salva» solo se cambiato ed entro 1.500; «Torna all'originale» chiede prima; sola lettura; il ViewModel salva ed esporta
  `soul.md` nella cartella di condivisione), `PersonalityCardTest` (5: card singola con cambio, perché, fonte, Annulla e
  Personalità; con un ricordo «2 cambi · Vedi»; annullata senza Annulla; il consiglio aspetta; **Annulla dal ViewModel su
  Room vero** che riporta `soul.md` e salva `undone`), `SettingsHubTest` (+2: «Aria e tu» con «La personalità di Aria», niente
  «Il tuo profilo», «Fonti e apprendimento»; la ricerca «carattere» ed «esclusioni»).

### 4.2 Aggiornate
- `PromptBuilderTest`: il confronto byte per byte col prompt della base (`sistema-base-*.txt`) non vale più per la parte
  fissa nuova; il file resta come «prima» della misura dei gettoni; il tetto del solo prompt di sistema passa da 1.300 a
  1.600 gettoni con `soul.md` di partenza (la regola vera è il +25%).
- `RegistryHolderTest`: 73 strumenti locali (aria 9, con `aggiorna_personalita`).
- `AriaDrawerTabletTest`, `ExperienceArchitectureTest`: «La personalità di Aria» al posto di «Il tuo profilo» nel cassetto.
- `SettingsHubTest`, `SettingsCorrectionsTest`, `ModelOverviewTest`, `NavigationInputTest`, `LargeTextRoundTwoTest`,
  `ExperienceArchitectureTest`: `onOpenMemory` (che apriva il profilo) diventa `onOpenPersonality`/`onOpenSources`.

### 4.3 Suite fresca (`--rerun`, cartelle XML svuotate prima)

Comando: `:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest --rerun --continue
--max-workers=2 -Ppampai.buildRoot=/home/builder/pampai-build/active`, dopo aver svuotato le tre cartelle
`{core-assistant,feature-assistant,app}/test-results/testDebugUnitTest`.

| Modulo | Classi | Test | Fallimenti | Errori | Saltati |
|--------|--------|------|------------|--------|---------|
| `:core-assistant` | 160 | 1.273 | 0 | 0 | 0 |
| `:feature-assistant` | 107 | 758 | 1 → 0 (vedi sotto) | 0 | 0 |
| `:app` | 19 | 141 | 0 | 0 | 0 |

- **Il fallimento singolo**: `CropOnlyTest > cropDialogCancelConfirmWorksInModalRoot` («Annulla modifiche» non visibile),
  il noto flake della suite in parallelo; è caduto uguale anche nella corsa intera precedente. **Rieseguita la classe da
  sola con `--rerun`: 2 test, 0 fallimenti, 0 errori, 0 saltati.** Non tocca nessun file di questo pacchetto (il ritaglio
  delle foto della `.6c`).
- `MemoryClassificationIntegrationTest`: verde nella corsa fresca, nessun flake.

### 4.4 Build

Comando: `:app:assembleDebug :app:verificaMetodiDexDebug :app:lintDebug --max-workers=2
-Ppampai.buildRoot=/home/builder/pampai-build/active` → **BUILD SUCCESSFUL**.
- `assembleDebug`: `app-debug.apk` prodotto.
- `verificaMetodiDexDebug`: il metodo più grande è 28.949 unità (bouncycastle, soglia 60.000); il più grande di PampAI
  11.280 unità (`ResearchRunner.runTranche`, soglia 20.000): `AssistantEngine.prepareAsk` resta sotto.
- `lintDebug`: **0 errori**, 42 avvisi e 1 suggerimento, nessuno nei file di questo pacchetto.
- `git diff --check origin/main..HEAD`: vuoto (uscita 0). `git rev-parse HEAD:engine` = `2f13ea06…`, `git -C engine status
  --short` vuoto.

## 5. Scostamenti dal brief, col motivo
1. **Il formato corto dei grafici** è la riga «Numeri da confrontare o un andamento: una tabella corta, e sotto la fonte:
   l'app o lo strumento da cui vengono, o "a memoria di Aria, da controllare" se sono tuoi.» Non chiede ancora il blocco
   ```` ```grafico ```` in JSON: la chat non lo disegna finché non arriva la .21a (P-42), e oggi il modello lo mostrerebbe
   come codice grezzo. La cintura di DC-12 (la fonte sotto i numeri, «a memoria di Aria») c'è già; la .21a cambia solo
   questa riga (`PromptBuilder.CHARTS_LINE`).
2. **`base.md` a 169 gettoni** invece dei ~220–250 indicativi: con 250 la domanda tipica sarebbe cresciuta di circa il
   28%; così resta al +22,6% senza toccare la guida.
3. **«Il tuo profilo»** non è cancellato: sparisce come voce, ma la pagina (rinominata «Fonti e apprendimento») resta in
   «App e dispositivo» per le fonti, gli aggiornamenti e le esclusioni della ricerca, che non sono ancora altrove.
4. **Da bloccato** il prompt porta solo «Il mio carattere» (non tutto `soul.md`): «Con te» e «Cose che ho imparato»
   possono dire cose dell'utente, e da bloccato chi parla potrebbe non essere lui.
5. **Turno privato** (ricerca nel profilo): anche lì `aggiorna_personalita` rifiuta, perché `soul.md` entra in ogni prompt
   e non deve portarsi dietro dati privati letti nel turno.
6. Il conto «un cambio per risposta» conta i cambi **applicati** (un rifiuto per un link permette un secondo tentativo
   pulito), con un tetto di 3 tentativi per risposta contro la pesca a strascico.

## 6. Note per la revisione indipendente
- **DC-18 guarda sia le letture del turno (`ctx.traces`) sia gli scambi precedenti ancora in finestra (`history.conversation.exchanges`, `N1`)**, oltre al testo condiviso non confermato: una mail/notifica/schermata letta al turno 1 mantiene attivo il blocco DC-18 e l'etichetta fonte anche al turno 2 con `longHistory = true`.
- **Sezione cassaforte (`N2`):** `PersonalityStore` usa la sezione fissa `"aria-personality"` su `FluidVault` (separata dagli archivi Room): la personalità di Aria non ha chiavi esterne verso Room e sopravvive intenzionalmente a «Ricomincia con un archivio nuovo», mentre l'utente può sempre azzerarla con «Torna all'originale».
- La card della chat non si riallinea da sola se l'utente annulla un cambio dalla pagina («Torna a questa versione»): al tocco su «Annulla» la cassaforte risponde «già annullato» o «superato» e la card mostra la nota di stato e perde il tasto.
- `MemoryCards.sync` restituisce subito intatte le card della personalità (`if (persisted.isPersonality) return persisted`).
- La card viene scritta sul messaggio **dentro** lo strumento (non in `finishTurn`) e sia `ConversationsRepository.dropEmptyFailedSiblings` sia `ConversationsRepository.discardVersion` conservano ogni messaggio con card persistite (`B2`).
- `PersonalityStore` è un `@Singleton` con `@Inject constructor(@ApplicationContext)`; nei costruttori di prova di `AssistantEngine`, `ChatViewModel` e `SessionController` il valore di serie è una cassaforte in memoria (o `null` in `SessionController`) col testo di partenza.

## 7. Non verificato
- Il banco del tono e la misura dei gettoni dal servizio vero li raccoglie Alessio (`F20a-banco-tono.md`).
- Nessuna chiave vera usata; tutte le prove col servizio finto.

## 8. Correzioni del giro 1 (`F20a-verifica1-neon.md`)
- **B1 (pop-up `Surface.SESSION`):** `SessionEntryPoint.personality()` (pigro via `dagger.Lazy`), `SessionController.undoPersonalityNotice(...)`, `SessionOverlay` e `SessionCard` ora mostrano `PersonalityNoticeCard` con cambio, perché, fonte, «Annulla» e «Personalità» (che apre direttamente `Routes.Personality`).
- **B2 (persistenza card in Room):** `ConversationsRepository.discardVersion` e `dropEmptyFailedSiblings` trattano `memoryNoticesJson` non vuoto come prova da conservare (al pari di `isWrite`).
- **B3 (chiamate parallele nello stesso giro):** `PampaiToolContext.withPersonalityLock` (`Mutex` per turno) serializza atomicamente controllo `personalityChangesInTurn`, `countPersonalityAttempt()`, `store.applyAriaChange(...)`, `markPersonalityChange()` e scrittura card.
- **B4 (bypass `PersonalityPolicy` / `PersonalityStore`):**
  1. validazione del testo risultante dopo `replaceInSection` in `PersonalityStore.applyAriaChange` (sezione risultante + righe toccate + `AiMemoryPolicy.looksSecret` sull'intero `soul.md`) contro il montaggio split-token in 2 cambi;
  2. rimozione dei caratteri invisibili `\p{Cf}` e normalizzazione `\r`/`\n` + `(?is)` su `OVERRIDE`;
  3. aggiunti `usa|usare|utilizza|utilizzare|apri|aprire` a `TOOL_CALL` ed evitata l'auto-attivazione di `"chiama"` su frasi innocue (*«Il tuo gatto si chiama Micio»*).
- **C1 (DC-18 falsi positivi):** ancorati `personalità`/`carattere` ad Aria e ristretto `STYLE_REQUEST` a direttive reali di stile/tono verso Aria (chiusi tutti i 5 falsi positivi su mail/notifiche).
- **C2 (etichetta app collegate):** `PersonalityProvenance` accetta sia `packageName` sia `appLabel` già pronto da `RegistryBuilder` (es. `"Fluid Weather"`, `"Pampa Notes"`, `"Pampa Mail"`, `"Posta"`).
- **C3 (`undoChange` > 1.500 caratteri):** controlla `target.length > MAX_SOUL_CHARS` e restituisce `PersonalityUndoResult.Stale`.
- **C4 («Scarica `soul.md`»):** passa da `FluidShareFiles.stage` se `needsCopy || uris.isEmpty()`, controlla `uris.isNotEmpty()` e segnala `EXPORT_FAILED` via `LocalFluidNotificationHostState` (con ripiego `Toast`) in caso di fallimento di export, staging o `startActivity`.
- **C5 (deep-link `[[impostazioni:personalita]]`):** `NavHostController.openSettingsSection` instrada `"personalita"` → `Routes.Personality` (e `"consumi"`, `"ricordi"`, `"fonti"` alle rispettive rotte).
- **C6 (accessibilità e interazione UI):** in `VersionRow` `FluidButtonSize.Medium` (48 dp) + `FluidPressGrip.YieldsToScroll`; in `PersonalityNoticeCard` `onClick = onOpen` (un solo nodo TalkBack senza doppia lettura, mantenendo i due `FluidPillAction` separati da 48 dp), `animateContent = !LocalFluidMotionPolicy.current.reducedMotion`, e `statusNote` visibile nella card (`PersonalityTexts.cardLines`).
- **C7 (prove):** rimossa la sentinella vacua in `AssistPersonalityTest` (aggiunto isolamento strutturale PA-21 via reflection + `KindRewrite` + protocolli 4 e 5 `OriginPampai`); aggiunte prove per telefono bloccato su `AssistantEngine`, `TurnPrivacy.privateTurn`, chiamate parallele (`B3`), `dropEmptyFailedSiblings`/`discardVersion` (`B2`), `Stale`/`NotFound` con `statusNote`, `SessionCard` + `SessionController` (`B1`), `mergedVersions > 0` + `FluidShareFiles.isShareable`, `openSettingsSection("personalita")`, `dirtyDraftSurvivesBackgroundUpdate` (`N4`), `loadSkipsSoulReadWhenHistoryExists` (`N3`) e asserzioni complete su `strictRejectsMissingReason`.
- **N1, N3, N4, N5, N6:** DC-18 multi-turno via `priorOthersSource` (`N1`), salto lettura ridondante di `soul.md` in `loadLocked` (`N3`), blocco editor con `!loaded` e bozza sporca preservata (`N4`), parole personalità in `RegistryBuilder.HOME_WORDS[PampaiGroup.ARIA]` (`N5`), `temporary = stored?.temporary == true || request.temporary`, guardia esplicita `isPersonality` in `MemoryCards.sync` ed etichetta chip `«Impostazioni · Personalità»` (`N6`).
