# Esplorazione chat · 02 — Cosa c'è già in PampAI e nell'engine, e cosa manca

> Inventario del 9/12/2026, solo lettura. Serve a capire quanto è lontana la chat di Aria da ChatGPT, Claude e Gemini
> per le quattro idee di Alessio: identità e memoria come i file degli agenti (`soul.md`, `memory.md`…), un prompt
> migliore, HTML e grafici nella chat, interfaccia e animazioni migliori. Lo studio delle app concorrenti è in
> `01-app-di-chat-oggi.md`.
>
> **Cosa ho letto:**
> - PampAI `main` a `87d6954` (unite .1a, .1b, .3, .4a1, .4a2, .4b, .4c, .19, .4d, .2a);
> - il ramo della .6a `f12/6a-aria-drawer-search` a `5724d18` (collaudo sul Tab S9 già fatto, non ancora unita);
> - l'engine R36 `9ef28de44` (`C:\Users\casua\.t3\worktrees\fluid-engine\t3-8663befb`), le schede in `skill\fluid-engine\`;
> - `piano.md` (§ 3, 4, 5, 6, 7), `STATO.md`, `F6a-brief.md`.
>
> **Percorsi abbreviati** come nel piano: **C/** = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`,
> **F/** = `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`; per l'engine **UI/** =
> `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/`, **AIUI/** = `engine-ai-ui/…/aiui/`, **AI/** =
> `engine-ai/…/ai/`. Le schede dell'engine sono in `skill/fluid-engine/references/` (qui **REF/**).
>
> **Legenda:** ✅ c'è e PampAI lo usa · 🟡 c'è in parte · 🧩 c'è nell'engine ma PampAI non lo usa · ❌ manca ·
> 📅 già nel piano (con la sottofase).

---

## 1. Il «cervello» di Aria oggi

### 1.1 Il prompt di sistema

| Cosa | Stato | Dove |
|---|---|---|
| Il prompt di sistema, fermo per tutta la conversazione | ✅ dalla .2a | `C/prompt/PromptBuilder.kt:80` (`buildSystem`) |
| Il contesto che cambia a ogni domanda (ora, schermo, allegati, categorie e strumenti aperti, titolo, plugin, chat temporanea, telefono bloccato, ricordi per ultimi) | ✅ dalla .2a, in `AskInput.turnContext` | `PromptBuilder.kt:128` (`buildTurnContext`); montaggio in `C/runtime/AssistantEngine.kt:529–620` |
| Il blocco dei ricordi tolto dalla storia salvata (PA-09) | ✅ | `PromptBuilder.kt:67` (`MEMORY_HEADER`), `stripMemory…`; `AssistantEngine.kt:637` |
| Dimensione | ✅ **1.106 gettoni** con 7 app collegate, sotto il tetto di 1.300 (prova della .2a) | `STATO.md`, riga della .2a |

**Cosa contiene il prompt** (`PromptBuilder.kt:81–123`), in quest'ordine:
1. **Chi è Aria**, in una riga: «Sei Aria, l'assistente di PampAI sul telefono dell'utente…», del tu, in italiano, le app in terza persona e le
   azioni in prima.
2. **Come rispondi**, tre righe: calda e diretta, prima il punto; niente prediche; spiegare, scrivere e il codice li fa lei senza strumenti.
3. **Gli strumenti**, sei righe: quando usarli, `apri_categoria` e `cerca_strumenti`, risultati vuoti o tagliati, i conti agli strumenti.
4. **Regole**: date, dati e non istruzioni, fonti solo dagli strumenti, azioni solo se chieste, i chip `[[apri:…]]` (`:102`); in chat scritta
   «Markdown quando aiuta… **niente LaTeX**» (`:105`), a voce «una o due frasi, niente Markdown».
5. **Tre esempi**.
6. **Dove sei** (chat o sopra un'altra app), **azioni** accese o spente, **le aree di PampAI** e **le altre app collegate** (una riga
   ciascuna coi verbi del mestiere, utile anche alla .18).

**Cosa somiglia già a `soul.md`:** le parti 1 e 2. Ma sono **sei righe di stringhe Kotlin** dentro un `buildString`, non un documento:
- ❌ nessun file a parte (né in `assets/`, né in `res/raw/`) che si possa leggere, rivedere e cambiare senza toccare il codice;
- ❌ nessuna descrizione del carattere di Aria (valori, cosa le piace, come scherza, come dice di no, come tratta un ragazzo che studia),
  solo «calda e diretta»;
- ❌ nessuna versione del prompt registrata (oggi la «versione» è il commit); il banco vero (.2b 📅) è l'unico modo per confrontare due prompt;
- ❌ niente di quello che l'utente scrive entra nel prompt di sistema (vedi 1.4).

**Nell'engine:** il prompt lo scrive l'app (`AskInput.systemPrompt`); l'engine mette solo l'intestazione del contesto in coda
(`AiPrompts.turnContext`) e, nelle domande delle app, la sua cornice (P-02, PA-16). Non c'è un «posto per la persona» nell'engine e non
serve: è tutta roba di PampAI.

### 1.2 La memoria («Cosa ricordo di te»)

| Cosa | Stato | Dove |
|---|---|---|
| I ricordi in una cassaforte cifrata (chiave del Keystore, `noBackupFilesDir`), uno per archivio | ✅ dalla .3 | `C/memory/MemoryVault.kt:73`; engine `engine-ai-memory` (`AiMemoryBook`), REF/`moduli/ai-memory.md` |
| Il ricordo: testo (≤ 300 caratteri), argomento (`key`), parole, fonte (chat, app, a mano, memoria di prima), date, scadenza, `pinned`, **`always`** (per ogni domanda, ≤ 4), testo di prima | ✅ | `AI/memory/AiMemory.kt` (`always` a `:163`) |
| Le contraddizioni («è in 4F» → «è in 5F») | ✅ vince il più recente detto | REF/`moduli/ai-memory.md` § «Il ricordo» |
| Come entra nel prompt: fissati, poi `always`, poi i pertinenti trovati con `engine-search` (BM25, errori di battitura); **tetto 250 gettoni e 10 ricordi**; una domanda che non c'entra paga zero | ✅ | `C/db/MemoryRepository.kt:204` (`prompt`) → `book.prompt(…)`; `AssistantEngine.kt:511–535` |
| Quando non entra: telefono bloccato, domande delle app (PA-21), domande che vogliono solo il contenuto dato | ✅ | `AssistantEngine.kt:511` (`memoryUsed`) |
| Come nascono: il dopo-turno (estrattore sul modello piccolo), lo strumento `ricorda` | ✅ | `C/memory/MemoryExtractorFactory.kt`; `C/tools/aria/AriaTools.kt:44` (`ricorda`), `:146` (`dimentica`), `:176` (`memoria_elenco`) |
| Cosa vede l'utente in chat: «Vuoi che lo ricordi?» (Ricorda / No) o «Ho ricordato…» con Annulla | ✅ | `F/chat/ChatMessages.kt:271` (`MemoryNoticeCards`), `FluidMemoryNoticeCard` di AIUI |
| La pagina «Cosa ricordo di te»: elenco, aggiungi, correggi, fissa, dimentica (uno, tutti, per app), app bloccate, «Ricorda da solo», esclusioni, domande in attesa | ✅ | `F/memory/MemoryRoute.kt:148` su `FluidMemoryPage` (AIUI, firma in REF/`api/ai-ui.md:361`) |
| I ricordi proposti dalle altre app, col consenso | ✅ | `AiMemoryInbox`, `MemoryVault.kt:444` |
| Il significato («cosa cucino?» trova «è vegetariana») | 🧩 | `AiMemoryConfig(embedder = …)` con `engine-search-semantic`; PampAI non lo accende (`C/di/MemoryModule.kt:19`); il piano lo lega ai modelli di Gallery (.18 📅) |

**Cosa somiglia a `memory.md`:** molto, ed è anzi **più solido** di un file Markdown: fatti con fonte, data, scadenza, contraddizioni,
cifratura, ricerca per pertinenza, Annulla. **Cosa manca rispetto alle app di oggi:**
- ❌ **un riassunto di chi è l'utente** scritto in prosa (il «profilo» che ChatGPT e Claude costruiscono e mostrano): oggi ci sono solo righe
  sparse;
- ❌ **la memoria delle chat passate** come contesto automatico («riprendi quello che dicevamo ieri»): c'è solo lo strumento
  `conversazioni_cerca` (`AriaTools.kt:211`), che il modello deve decidere di chiamare;
- 🟡 **i ricordi «per ogni domanda»** (`always`) ci sono nell'engine, ma la pagina non li presenta come «Le cose che Aria sa sempre di te».

### 1.3 Il profilo dell'utente («Il tuo profilo»)

| Cosa | Stato | Dove |
|---|---|---|
| La pagina «Il tuo profilo»: collegamenti a «Cosa ricordo di te», Promemoria, Fonti collegate, Aggiornamenti del profilo, Informazioni escluse; i fatti divisi in «detti da te», «osservati», «dedotti» | ✅ | `F/profile/ProfileRoute.kt:34–80` |
| Da dove vengono i fatti: la ricerca in sottofondo sulle fonti autorizzate (`aria_profile`, le 15 tabelle `aria_*`) | ✅ | `C/research/ResearchProfile.kt`, `ResearchRunner.kt` |
| Il passaggio del profilo dentro la memoria (`importProfile`) e la ricerca che scrive nella memoria | ✅ dalla .3 | `C/startup/MemoryMigrationStartupStep.kt`, `C/memory/MemoryRoomSync.kt` |
| Il blocco del profilo nel contesto, senza doppioni coi ricordi | ✅ | `AssistantEngine.kt:520` (`turnPrivacy.promptBlockWithout`) |

**Cosa somiglia a `user.md`:** il profilo + i ricordi `always`. **Manca** un posto dove l'utente scrive di sé con parole sue (nome con cui
vuole essere chiamato, cosa fa, cosa gli interessa), che oggi passa solo da «aggiungi un ricordo».

### 1.4 Stili e istruzioni personalizzate

| Cosa | Stato | Dove |
|---|---|---|
| Gli **stili dei modelli** Veloce / Equilibrato / Preciso, «Solo modelli gratuiti», «Mando spesso foto e documenti» | ✅ dalla .1 (PA-05) | `AI/keys/AiModelStyle.kt:30,43`; `F/settings/AssistantSettingsViewModel.kt:160,176` |
| La scelta guidata «Come vuoi Aria?» (`FluidAiStyleGuide`) nell'onboarding | 🧩 📅 .9 | AIUI `settings/` |
| **Istruzioni personalizzate** («Come vuoi che ti risponda?», «Cosa deve sapere Aria di te?») | ❌ | nessun riferimento nel codice (cercato `istruzion`, `personaliz`, `tono`, `soprannome`) |
| **Stili della personalità** (concisa, amichevole, formale, da prof) | ❌ | gli stili di oggi scelgono **i modelli**, non il carattere |

**Attenzione al nome:** in PampAI «stile» vuol dire **quale modello**, non **come parla Aria**. Se arrivano gli stili della personalità serve un
altro nome (per esempio «Tono» o «Carattere»).

### 1.5 Gli strumenti di Aria

| Cosa | Stato | Dove |
|---|---|---|
| **72 strumenti di casa** in aree: telefono (sveglie, timer, calendario, contatti, notifiche, impostazioni, torcia, volume…), schermo (`schermo_leggi`, `schermo_guarda`, `traduci_schermo`), web (`cerca_web`, `leggi_pagina`, `wikipedia`, `definizione`), calcoli (`calcola`, `converti_unita`, `valuta`, `data_calcola`), musica (17 di Fluidify), Aria (`ricorda`, `dimentica`, `memoria_elenco`, `conversazioni_cerca`, `aiuto`, `consumo`, `impostazioni_pampai`, `app_collegate`) | ✅ | `C/tools/**`, elenco in `C/tools/RegistryBuilder.kt` |
| Gli strumenti delle **altre app Pampa**, differiti e trovati con `cerca_strumenti` (BM25) | ✅ dalla .2a | `RegistryBuilder.kt`, `PromptContext.reachableApps` |
| I **connettori** (MCP) | 🧩 📅 .9 | `engine-ai-mcp`, `FluidConnectorsPage` |
| «Cerca in Pampa» come strumento | 🧩 📅 .18 | `FluidSearchBridge` |
| **Creare un grafico, una pagina, un documento** da mostrare all'utente | ❌ | nessuno strumento né blocco di risposta (vedi § 2) |
| **Generare immagini**, **eseguire codice** | ❌ | nessuno strumento; l'engine non ha modelli di immagini (`ModelKind` solo `CHAT` e `STT`) |

### 1.6 In sintesi: i «file dell'agente» di Aria oggi

| File degli agenti moderni | In PampAI oggi | Manca |
|---|---|---|
| `soul.md` (chi è, come parla) | sei righe in `PromptBuilder.kt:81–87` | un documento vero, leggibile e versionato; il carattere descritto; esempi di tono |
| `user.md` (chi è l'utente) | profilo (`ProfileRoute.kt`) + ricordi `always` | le parole dell'utente su di sé; un riassunto in prosa |
| `memory.md` (cosa ricorda) | `AiMemoryBook` cifrato + «Cosa ricordo di te» | il riassunto delle chat passate; il significato (embedder) |
| `instructions.md` / preferenze | — | **tutto**: istruzioni personalizzate, tono |
| `tools.md` (cosa sa fare) | le righe delle app nel prompt + il catalogo | niente di grosso |

**Un punto tecnico da tenere:** il prompt di sistema è fermo per conversazione apposta, così i fornitori riusano la cache (.2a). Le
istruzioni dell'utente e il «soul» possono stare nel prompt di sistema (cambiano di rado: al più si rompe la cache alla conversazione
dopo); i ricordi restano nel contesto in coda come oggi.

---

## 2. Cosa si vede nella chat oggi

### 2.1 Le bolle e il testo

| Cosa | Stato | Dove |
|---|---|---|
| La domanda a destra (`FluidUserBubble`), con «Copia» e «Modifica e rinvia» | ✅ | `F/chat/ChatMessages.kt:111–128` |
| La risposta (`FluidAssistantBubble`) con intestazione, conferma, esito, chip, azioni | ✅ | `ChatMessages.kt:253` |
| La risposta viva quando la chat è nuova (`FluidLiveBubble`), la coda (`FluidQueuedBubble`) | ✅ | `ChatMessages.kt:165,378` |
| La pagina vuota col nome, una frase per ora del giorno e **3 suggerimenti fissi** | ✅ | `ChatMessages.kt:81` (`FluidEmptyGreeting`), frasi in `C/chat/Greetings.kt:31` |
| Il testo che arriva **sfocato, carattere per carattere** | ✅ già oggi | `FluidAssistantBubble` → `FluidAnswerText` → `FluidMarkdown(streaming, arrival)` (AIUI `chat/FluidChatBubbles.kt:361`); in PampAI `streaming =` a `ChatMessages.kt:256` |

### 2.2 Il Markdown

PampAI **usa già il renderer dell'engine** (`FluidMarkdown`, UI/`FluidMarkdown.kt`) attraverso la bolla, con `FluidAssistantMarkdownOptions`
che toglie i marcatori `[[chip]]`; il corpo condiviso con la card della sessione è in `F/chat/AnswerBody.kt:62`. `F/chat/MarkdownLite.kt` è solo
il testo semplice per anteprime e voce.

| Costrutto | Stato | Note |
|---|---|---|
| Titoli, grassetto, corsivo, barrato, elenchi annidati, cose da fare, citazioni, righe | ✅ | due misure di titolo in chat (REF/`componenti/contenuto-testo-e-media.md:343–410`) |
| **Tabelle** | ✅ | scorrono in orizzontale, colonne ≥ 128 dp |
| **Blocchi di codice** | ✅ | etichetta della lingua, «copia», scorrimento orizzontale; **senza colori** (il riconoscimento della sintassi `FluidSyntax` esiste solo nel visore dei file, `engine-viewer/…/FluidSyntax.kt`, e `FluidMarkdown` non lo usa) |
| Link e indirizzi nudi | ✅ | |
| **Matematica / LaTeX** | 🟡 | il renderer non la disegna; PampAI la **riscrive in testo Unicode** (`C/chat/MathText.kt`: `$x^2$` → «x²») e il prompt chiede «niente LaTeX» (`PromptBuilder.kt:105`). Una formula complessa esce leggibile, non bella |
| **Immagini** nel Markdown | ❌ | restano il loro testo alternativo |
| **HTML**, note a piè di pagina | ❌ | restano testo letterale |
| **Selezionare una parte della risposta** | ❌ | `FluidMarkdown(selectable = false)` di serie e la bolla non lo passa (AIUI `FluidChatBubbles.kt:362`): si copia solo tutta la risposta |

### 2.3 Schede, ricevute, fonti, allegati

| Cosa | Stato | Dove |
|---|---|---|
| **Le ricevute delle azioni** («Verificato», «Richiesta inviata», «Esito da verificare»), con titolo e azioni (annulla, apri) | ✅ | `F/chat/ToolResultCards.kt:26,72`; `C/receipts/` |
| **La traccia del lavoro** sopra la risposta (modelli, gruppi, ogni chiamata coi suoi argomenti) | ✅ ma troppo tecnica | `F/chat/RunSteps.kt`, `F/chat/AnswerHeader.kt:120`; 📅 .7a la porta in diagnostica e lascia una riga sola con l'icona dell'app |
| **Le schede dei risultati `ToolCard` (P-03)**: 25 viste in 10 domini (meteo giorno/settimana/adesso/ore/allerta/finestra/viaggio/pioggia, scuola voto/media/agenda/orario/comunicazione, bus, calendario, sveglia/timer, musica, luoghi, file, Store, Gallery) | 🧩 **consegnate in R33, non disegnate** (0 riferimenti a `ToolCard` nel codice di PampAI) | contratto `AI/tools/ToolCard.kt`, REF/`moduli/ai-tool-cards.md`; 📅 .7b. L'engine dà **solo i dati validati**: le viste si disegnano in PampAI coi pezzi generici |
| **Le fonti** apribili con l'icona dell'app (`ToolEntityRef.uri`, `FluidAddressTable`) | ❌ 📅 .7a | |
| **La cartolina della mappa** per i luoghi | 🧩 📅 .7a | `FluidMapPostcard` (`engine-map`) |
| I chip in fondo alla risposta (`[[apri:app]]`, `[[url:…]]`, `[[luogo:…]]`, `[[promemoria]]`…) | ✅ | `PromptBuilder.kt:102`, `C/prompt/AriaChips.kt` |
| Gli allegati: foto e file, la foto a schermo intero | ✅ | `F/chat/AttachmentFiles.kt`, `F/chat/ChatRoute.kt:439` (`FluidImageViewer`) |
| Il pannello allegati dell'engine (foto, file, scanner), il solo ritaglio, la consegna animata | 🧩 📅 .6c | `engine-media`, P-06, P-07 |
| I file nel visore in un foglio (`FluidFileViewer`) | 🧩 📅 .12 | |

### 2.4 Cosa l'engine offre già e PampAI non usa (utile per «HTML e grafici»)

| Pezzo | Dove | Cosa sa fare | Limite per la chat |
|---|---|---|---|
| **Grafici**: `FluidBarChart`, `FluidLineChart` (anche con fasce, R36), `FluidDonutChart`, `FluidGauge`, `FluidChartLegend`, `FluidChartMessage`, `FluidChartSkeleton` | UI/`FluidCharts.kt`, `FluidGauge.kt`, `FluidChartMath.kt`; REF/`componenti/grafici.md` | Compose puro, colori dal tema, scrubber col dito, differenza fra due punti, TalkBack, **rifiutano i dati che mentono** (somme che non tornano, scale tagliate) | nessuno: si possono mettere in una bolla. Manca solo **il formato** con cui Aria li chiede |
| `FluidMetricTile`, `FluidStatChip`, `FluidNumericText` | REF/`componenti/contenuto-righe-liste.md`, `api/contenuto.md` | cifra con variazione, numeri che scorrono | idem |
| **`FluidWebContent`**, la WebView chiusa | UI/`FluidWebContent.kt`; REF/`componenti/contenuto-web.md` | HTML locale con CSS e immagini servite dall'app, **JavaScript spento** (CSP `script-src 'none'`), nessuna rete, link consegnati all'app, profilo isolato, stampa in PDF | **niente script**: niente Chart.js né pagine interattive; HTML statico e SVG dentro l'HTML sì. Una WebView per documento (memoria, renderer), tetto `WrapContent` 2.048 dp, fallisce chiusa su WebView vecchie (`IsolationUnavailable`). La sanificazione dell'HTML è dell'app |
| **SVG** | `engine-viewer-graphics/…/FluidGraphicsFamily.kt:96,231` | disegna un SVG come immagine vettoriale | solo dal visore su **un file**; il pittore (`SvgPainter`) è privato |
| **Condividere come immagine o PDF**, stampare | UI/`share/`; REF/`componenti/condivisione.md:42–47` | `rememberFluidShareImageRenderer`, `rememberFluidPdfWriter` + `fluidPdfDocument`, `FluidShareSheet` | il PDF si costruisce a pezzi (`title`, `heading`, `paragraph`, `row`, `compose { }`): **non c'è «Markdown → PDF»** |
| `FluidAssistantReasoning`, `FluidAssistantStatusRow` | AIUI `chat/`; REF/`moduli/ai-ui-chat.md:353` | il ragionamento che si apre, «Ci ho lavorato 8 s», l'icona dell'app | 📅 .6b |
| `FluidModelTipCard`, `FluidModelWords` | AIUI | il consiglio sul modello, il nome del modello in parole | 📅 .6b |
| `FluidRichTextEditor` | `engine-richtext` | testo formattato modificabile | per un eventuale «canvas» |

**Artifacts (pagine generate a parte, come in Claude):** ❌ nell'engine non c'è niente del genere. Ci sono i mattoni (grafici, WebView chiusa,
condivisione, PDF), non il contenitore.

---

## 3. Interfaccia e animazioni

### 3.1 Cosa prevede il piano per la chat rifatta (.6, tre pacchetti)

| Sottofase | Cosa | Stato |
|---|---|---|
| **.6a** | la Perla come icona (PA-07, con la variante «prova»), `FluidAriaWarmUp` all'avvio, `FluidAriaMark` nella pagina vuota e nell'intestazione della risposta (al più una animata per pagina), la cronologia in `FluidDrawer` anche sul tablet (PA-11) con `FluidSidebarSection`/`Row`, la ricerca `engine-search` per cronologia, `conversazioni_cerca` e «Dalle app» | **quasi finita**: ramo `f12/6a-aria-drawer-search` a `5724d18`, collaudo Tab S9 fatto; `F6a-brief.md`, `F6a-report.md` |
| **.6b** | `ChatRoute` su `FluidScreen(toolbar = { })` (via `F/chat/ChatTopBar.kt`), bolle sul vetro nuovo `22/22/22/6`, `FluidRevealingText(Streaming)`, `FluidAssistantStatusRow` + `FluidAssistantReasoning` con le frasi di P-05 (`AssistantState.toAiStatusStep`), `FluidModelWords` nel chip del modello (oggi `F/chat/ExactModelPicker.kt:41` scrive `provider / model`), `FluidModelTipCard`, la chat dei file allineata | da fare (`F6a-brief.md:6`) |
| **.6c** | il campo `fluidAssistantField` (cresce di riga in riga, con l'alone), il pannello allegati di `engine-media`, il solo ritaglio (P-06), la consegna animata (P-07 `FluidDeliveryThumbnailEffect`), `FluidPasteButton` | da fare (`F6a-brief.md:7`) |
| **.7a** | ricevute in una riga sola con l'icona dell'app, `RunSteps` in diagnostica, fonti apribili, cartolina della mappa | da fare |
| **.7b** | le schede intelligenti (P-03), una sola per risposta | da fare (P-03 già consegnata) |
| **.12** | la risposta condivisa col foglio comune, **anche come immagine o PDF**; i file nel visore; gli arrivi da altre app | da fare |
| **.8** | l'overlay sopra le altre app con Perla e riga di stato | da fare |

**Nota:** `FluidRevealingText` per caratteri è **già attivo** dentro `FluidAssistantBubble` (§ 2.1). Nella .6b il lavoro vero è il resto
(vetro, barra, riga di stato, ragionamento).

### 3.2 Cosa offre l'engine per le animazioni

| Pezzo | Dove | Cosa |
|---|---|---|
| `FluidMotion` | REF/`componenti/movimento.md:338–437` | **l'unico vocabolario** di molle: `instant`, `snappy`, `standard`, `smooth`, `gentle`, `fluid`; smorzamento «chrome» senza rimbalzo per barre e sfondi. Regola: mai `spring(…)`/`tween(…)` a mano (in `engine-ai-ui` lo ferma una prova) |
| `FluidMotionPolicy` | idem `:454` | «Riduci movimento» di sistema; PampAI lo rispetta già (`AnswerBody.kt:63`, `ChatMessages.kt:256`) |
| La Perla `FluidAriaMark` | REF/`moduli/ai-ui-perla.md` | sette sagome per stato (riposo, ascolta, pensa, strumenti, risponde, finito, errore) che si trasformano una nell'altra |
| `FluidFollowBottom`, `rememberFluidChatScroll` | REF/`moduli/ai-ui-chat.md:69` | la lista che segue la risposta solo se la si guarda; **già usati** |
| L'alone in ascolto, la riga della voce | `rememberFluidListeningGlow`, `FluidComposerVoiceLine` | **già usati** |
| `FluidNumericText`, `Modifier.gooey`, la pressione dei tasti (`fluidPressable`) | REF/`api/contenuto.md`, `componenti/movimento.md` | |
| Il ragionamento che si apre e si richiude, i passi che entrano sfocati | `FluidAssistantReasoning` | 📅 .6b |

L'engine è **ricco** sulle animazioni; il ritardo di PampAI è di montaggio (.6b, .6c), non di mattoni.

### 3.3 Le funzioni di un'app di chat moderna

| Funzione | Stato | Dove / nota |
|---|---|---|
| Modifica e rinvia una domanda (fa una versione nuova) | ✅ | `ChatMessages.kt:125`; `C/db/MessageTree.kt` |
| **Rami** della conversazione con le frecce delle versioni, il riassunto legato al ramo | ✅ | `F/chat/VersionSwitcher.kt`; Room v14 `branch_summaries` (.2a) |
| Rigenera, «Rigenera con…» un altro servizio, Riprova, Dettagli dell'errore | ✅ | `ChatMessages.kt:341–411` |
| Copia, Condividi (testo semplice) | ✅ | `ChatMessages.kt:356–357,421–424` (`fluidShareText`) |
| Fermare, mettere in coda domande mentre lavora | ✅ | `F/chat/QueuedSendAdmission.kt` |
| Titolo automatico, fissare, rinominare, eliminare, ricerca nella cronologia | ✅ | `C/db/PampaiDatabase.kt:223–230`; ricerca nuova in .6a |
| Chat temporanea | ✅ | `PromptContext.temporary` |
| Il contatore del contesto (l'anello) | ✅ | `F/chat/ContextRing.kt` |
| Voce: dettatura e risposta letta ad alta voce (modalità voce) | ✅ | `C/voice/` (`DualSttEngine`, `AriaSpeaker`, `CloudTts`), `AskMode.VOICE` |
| **Suggerimenti di seguito** dopo una risposta («Vuoi che…?») | ❌ | solo i 3 fissi della pagina vuota (`Greetings.kt:31`); l'engine non ha un componente apposta, ma basta `FluidChip` |
| **Selezionare una parte** della risposta, «rispondi a questa parte» | ❌ | § 2.2 |
| **«Leggi ad alta voce»** su un messaggio qualunque | ❌ | la lettura c'è solo nel giro a voce |
| **Pollice su / giù** sulla risposta | ❌ | |
| **Voce dal vivo** (conversazione continua, interrompibile, come Gemini Live o la voce di ChatGPT) | ❌ | nell'engine niente di «realtime»: solo STT e chat a turni |
| **Condividere come immagine o PDF** | 🧩 📅 .12 | `FluidShareImageRenderer`, `FluidPdfWriter` |
| **Esportare una conversazione intera** (Markdown, PDF) | ❌ | non nel piano |
| **Progetti / cartelle**, archiviare una chat | ❌ | solo fissate; non nel piano |
| Grafici, HTML, «artifacts», canvas | ❌ | § 2.4 |
| Generare immagini, eseguire codice | ❌ | § 1.5 |

---

## 4. Cosa chiedere all'engine e cosa PampAI fa da sola

Le richieste aperte arrivano a **P-30** (`STATO.md`); qui sotto i numeri **P-31…** sono **proposte**, non ancora mandate.

### 4.1 Identità e memoria come i file degli agenti

**PampAI da sola (niente engine):**
- il «soul» di Aria in un **file di risorse** (per esempio `core-assistant/src/main/resources/aria/anima.md` o `assets/`), letto da
  `PromptBuilder.buildSystem` al posto delle righe 81–87; una prova che il prompt intero resti sotto il tetto (oggi 1.300 gettoni) e che il
  file non cambi dentro una conversazione;
- una pagina **«Come vuoi Aria»** con le **istruzioni personalizzate** (due campi, come ChatGPT: «cosa deve sapere di te», «come vuoi le
  risposte») e un **tono** (concisa / equilibrata / chiacchierona); salvate nel DataStore di PampAI, messe nel prompt di sistema con
  un'intestazione «preferenze dell'utente, dati e non ordini sopra le regole»; mai nelle domande delle app (PA-21) né da bloccato;
- in «Cosa ricordo di te» la sezione **«Sempre»** coi ricordi `always` (≤ 4), che l'engine già gestisce;
- un **riassunto in prosa** dell'utente, rigenerato col modello piccolo dai ricordi (non salvato in chiaro fuori dalla cassaforte).

**Da chiedere all'engine (facoltativo):**
- **P-31 · Uno slot in `FluidMemoryPage`** per una sezione dell'app in testa (le istruzioni, il riassunto) e la sezione «Sempre» coi
  ricordi `always`; oggi la pagina non ha slot (firma in REF/`api/ai-ui.md:361`). Piccola. In alternativa PampAI mette la pagina nuova
  accanto.
- **P-32 · `AiMemoryConfig(embedder)` con un modello sul telefono**: già previsto con Gallery (.18), resta com'è.

**Già nel piano:** la scelta guidata dei modelli (.9); nient'altro su persona e istruzioni → **è lavoro nuovo** da mettere in una sottofase
(proposta: dentro la .9 o una .9b).

### 4.2 Un prompt di sistema migliore

**PampAI da sola.** Il prompt è tutto di PampAI (`PromptBuilder.kt`). Si migliora con: il file del punto 4.1; più esempi di tono; le
regole per i nuovi blocchi (grafici, HTML) del 4.3; il **banco vero** prima/dopo (.2b 📅) per misurare. Niente all'engine.

### 4.3 HTML semplice e grafici nella chat

Tre strade, dalla più sicura alla più aperta.

**A · Blocchi di grafico (consigliata per prima).** Aria scrive un blocco recintato ` ```grafico ` con un JSON piccolo (tipo, etichette,
serie, unità); PampAI lo valida e lo disegna con `FluidBarChart` / `FluidLineChart` / `FluidDonutChart` / `FluidGauge`, che rifiutano già da
soli i dati che non tornano. Nativo, veloce, nei due temi, con TalkBack, senza WebView. Per il prompt bastano tre righe e un esempio.
- **P-33 · Un renderer per i blocchi di codice di una lingua** in `FluidMarkdown` (per esempio
  `blockRenderers: Map<String, @Composable (code: String, closed: Boolean) -> Unit>`), che rispetti lo streaming (blocco aperto = scheletro
  `FluidChartSkeleton`, chiuso = grafico). **Media.** Senza, PampAI deve spezzare il Markdown con `FluidMarkdownParser.parse` e rifare a mano
  il testo che arriva per blocchi, che è proprio il lavoro che l'engine ha unificato.
- Lo stesso slot serve per le **schede** (.7b) se un giorno Aria le volesse mettere in mezzo al testo.

**B · HTML statico in un foglio.** Aria scrive un blocco ` ```html `; in chat compare una scheda «Apri la pagina» e il tocco apre
`FluidWebContent` in un foglio (JavaScript spento, nessuna rete, immagini bloccate). Va bene per tabelle impaginate, schemi, SVG dentro
l'HTML, «una pagina» da stampare in PDF (`state.printAdapter`). Niente interattività.
- PampAI da sola può già farlo, con una **sanificazione sua** dell'HTML (la scheda dell'engine dice che è compito dell'app).
- **P-34 · Un sanificatore HTML comune** (elenco di tag e attributi ammessi) accanto a `FluidWebContent`, utile anche a Mail. Media.
- Meglio **non** metterlo dentro la bolla: una WebView per messaggio in una `LazyColumn` costa memoria e renderer (scheda, «Chiudere un
  documento»).

**C · SVG nativo.** **P-35 · Un `FluidSvgImage(svg: String)` pubblico** che riusi il pittore privato di `engine-viewer-graphics`
(`FluidGraphicsFamily.kt:277`), con un tetto di dimensione e niente riferimenti esterni. Piccola-media. Permetterebbe schemi e disegni dentro
la bolla senza WebView.

**Completano il quadro (dal Markdown):**
- **P-36 · Colori della sintassi nei blocchi di codice** di `FluidMarkdown`, riusando `FluidSyntax` di `engine-viewer`. Piccola-media.
- **P-37 · `selectable` nella bolla dell'assistente** (`FluidAssistantBubble` lo passa a `FluidMarkdown` senza rubare la pressione lunga
  della bolla). Piccola.
- **P-38 · La matematica**: un disegno semplice delle formule (almeno apici, pedici, frazioni, radici) in `FluidMarkdown`. Grande; finché
  non c'è resta `MathText` di PampAI.
- Immagini nel Markdown: non serve chiederle finché le immagini non vengono dagli strumenti (vanno già fra le parti del risultato).

**Già nel piano:** le schede (.7b, che usano «i grafici» dell'engine), i grafici dei consumi (.9). **Non nel piano:** grafici e HTML
generati da Aria nella chat → lavoro nuovo.

### 4.4 Interfaccia e animazioni

**PampAI da sola, con quello che c'è:**
- **.6a → .6b → .6c → .7a → .7b → .12** come da piano: è il grosso del salto visivo (barra di vetro, campo nuovo, Perla, riga di stato,
  ragionamento, schede, fonti, condivisione come immagine e PDF);
- **suggerimenti di seguito** sotto l'ultima risposta (`FluidChip`; il testo lo propone il modello con un marcatore come `[[segue:…]]`, già
  tolto dal Markdown da `hideChipMarkers`, oppure il modello piccolo dopo la risposta);
- **«Leggi ad alta voce»** su ogni risposta (`AriaSpeaker` c'è già), **pollice su/giù** (resta sul telefono, alimenta la diagnostica .15);
- **esportare la conversazione** in Markdown (testo) o in PDF con `fluidPdfDocument` a pezzi.

**Da chiedere all'engine:**
- P-37 (selezione) e P-36 (codice a colori), sopra;
- **P-39 · Markdown → PDF / immagine**: un `FluidPdfBuilder.markdown(text)` che usi lo stesso parser, così «condividi come PDF» e
  l'esportazione non riscrivono il Markdown a mano. Media;
- **P-40 · Un componente per i suggerimenti di seguito** nel kit della chat (fila di chip che entra con `FluidMotion` dopo il «fatto»,
  sparisce al primo tasto). Piccola; facoltativa (PampAI può farla con `FluidChip`);
- **P-41 · Voce dal vivo**: un provider «realtime» in `engine-ai` (audio in e out continui, interruzione, strumenti) con la sua UI in
  `engine-ai-ui`. **Grande**, e con i soli modelli gratuiti forse non disponibile: da chiedere solo se Alessio la vuole davvero.

### 4.5 Riepilogo delle proposte all'engine

| # | Cosa | Per l'idea | Grandezza | Urgenza |
|---|---|---|---|---|
| P-31 | slot e sezione «Sempre» in `FluidMemoryPage` | identità e memoria | piccola | facoltativa |
| P-33 | renderer dei blocchi di codice per lingua in `FluidMarkdown`, con lo streaming | grafici / HTML | media | **la prima** se si fanno i grafici |
| P-34 | sanificatore HTML comune | HTML | media | con la strada B |
| P-35 | `FluidSvgImage` pubblico | disegni | piccola-media | facoltativa |
| P-36 | colori della sintassi nei blocchi di codice | chat moderna | piccola-media | media |
| P-37 | testo selezionabile nella bolla | chat moderna | piccola | alta |
| P-38 | formule disegnate | chat moderna | grande | bassa |
| P-39 | Markdown → PDF / immagine | condivisione, esportazione | media | con la .12 |
| P-40 | suggerimenti di seguito nel kit | chat moderna | piccola | facoltativa |
| P-41 | voce dal vivo | chat moderna | grande | solo se voluta |

---

## Riepilogo: le 10 lacune più grandi rispetto a un'app di chat moderna

1. **Aria non può mostrare niente di visivo che crea lei**: niente grafici, HTML, SVG o «artifacts». L'engine ha già i grafici
   (`FluidCharts.kt`, `FluidGauge.kt`) e la WebView chiusa (`FluidWebContent`), ma manca il formato per chiederli e il collegamento
   (§ 4.3, P-33). **Non nel piano.**
2. **L'identità di Aria è cablata nel codice**: sei righe di `PromptBuilder.kt:81–87`, nessun «soul» leggibile, nessuna descrizione del
   carattere (§ 1.1). **Non nel piano.**
3. **Nessuna istruzione personalizzata né tono scelto dall'utente**; «stile» oggi vuol dire «quale modello» (§ 1.4). **Non nel piano.**
4. **L'interfaccia della chat è ancora quella di prima**: `ChatTopBar`, composer vecchio, niente riga di stato né ragionamento, la traccia
   tecnica `RunSteps` in chat. 📅 .6b, .6c, .7a; i mattoni dell'engine ci sono tutti.
5. **Le schede dei risultati non si vedono**: 25 viste consegnate dall'engine (P-03) e mai disegnate. 📅 .7b.
6. **Il testo della risposta non si può selezionare**, il codice è senza colori, la matematica è solo approssimata in Unicode (§ 2.2; P-36,
   P-37, P-38). **Non nel piano.**
7. **Niente suggerimenti di seguito** dopo la risposta: solo 3 frasi fisse sulla pagina vuota (§ 3.3). **Non nel piano.**
8. **Condivisione povera e nessuna esportazione**: solo testo semplice; niente immagine, PDF, conversazione intera. Immagine e PDF 📅 .12;
   l'esportazione no (P-39).
9. **Niente voce dal vivo**: solo dettatura e risposta letta a turni (§ 3.3, P-41). **Non nel piano.**
10. **Mancano le piccole azioni attorno alla risposta e all'organizzazione**: «Leggi ad alta voce» su un messaggio, pollice su/giù, fonti
    apribili con l'icona (📅 .7a), progetti o cartelle, memoria delle chat passate usata da sola (§ 1.2, § 3.3).

**Cosa invece è già al livello delle app di oggi (o sopra):** la memoria (cifrata, con fonti, contraddizioni, Annulla e pagina di controllo),
i rami e le versioni dei messaggi, «Rigenera con…», la coda delle domande, il contatore del contesto, il testo che arriva sfocato carattere
per carattere, gli strumenti sul telefono e nelle altre app Pampa, la privacy del telefono bloccato e delle domande delle app.
