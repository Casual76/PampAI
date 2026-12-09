# Rapporto F12.pampai.6a — Aria (Perla PA-07 e WarmUp), `FluidDrawer` (PA-11) e ricerca `engine-search`

- **Ramo:** `f12/6a-aria-drawer-search` (da `origin/f12/6a-aria-drawer-search` @ `87d6954`, brief `F6a-brief.md`)
- **Submodule `engine/`:** `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (Fluid Engine R35, **non modificato**)
- **Room:** **invariato a v14** (zero migrazioni; `7.json..14.json` intatti). L'indice di ricerca vive fuori da Room, in
  `noBackupFilesDir/fluid-search/` (escluso dai backup), ed e' sempre ricostruibile da Room.
- **Invariati:** `engine/`, `engine.properties`, `settings.gradle`, `docs/piano-4.0/piano.md`, permessi di
  `AndroidManifest.xml` (cambia solo l'icona del tile).

---

## 1. Architettura

### 1.1 Ricerca: niente Compose in `:core-assistant`

```
:core-assistant (puro Kotlin, niente Compose)            :feature-assistant (engine-search, Hilt)
  search/PampaiSearch.kt                                    search/FluidPampaiSearch.kt
    PampaiSearchEngine  (contratto del brief)                 PampaiSearchSchemas (title 3, appName 2, body 1)
    PampaiSearchBackend (put/delete/ids/search/marker)  <---  FluidSearchBackend  (FluidSearchIndex FTS4)
    PampaiSearchBackends                                <---  FluidPampaiSearchBackends (FluidSearchIndex.open, pigro)
  search/InMemorySearchBackend.kt (prove e ripiego)           PampaiSearchModule (@Provides PampaiSearchEngine)
  search/PampaiSearchIndex.kt (fila, sync, privacy,
    documenti derivati da Room, ricontrollo su Room)
```

- `implementation project(":engine-search")` **solo** in `feature-assistant/build.gradle`; `:core-assistant` conosce solo
  l'interfaccia `PampaiSearchEngine` e i tipi puri. `app/build.gradle` aggiunge solo `:engine-ai-ui` (per
  `FluidAriaWarmUp` e le risorse della Perla), non `engine-search`.
- **Due indici separati** (`PampaiSearchCorpus`): `pampai-conversations` (kind `chat`) e `pampai-from-apps` (kind
  `assist_history`, `assist_chat`, `assist_import`). Cosi' «Dalle app» cerca solo nei suoi tipi anche senza gettoni, e una
  conversazione non finisce mai fra le app.
- **Documenti** (id come nel brief): `chat:$conversationId:$messageId` (title = titolo conversazione, body = messaggio
  `DONE`, attributi `conversationId`, `messageId`, `role`, `private`); `assist_h:$requestId` (title = `pageTitle`,
  appName, body = domanda + risposta, attributi `app`, `requestId`, `untrusted`); `assist_c:$chatId` (turni letti con
  `substr` in SQL, al piu' 64 turni x 4.000 caratteri); `assist_i:$chatId` (solo i primi 32.768 caratteri della
  fotografia, `AssistImportedThreadDao.excerptByChatId`, `substr(turnsJson, 1, :chars)`; i testi si estraggono con un
  lettore JSON tollerante al taglio, `PampaiSearchIndex.importTexts`).

### 1.2 La fila e la pigrizia (PA-22, `DataStartupWiringTest`)

- Ogni operazione passa da **una fila servita da un solo lavoratore** (`Channel` + una coroutine su IO). Le scritture si
  accodano e tornano subito; ricerche, `flush()` e `syncAll()` aspettano il loro turno, quindi vedono ogni scrittura
  accodata prima (le cancellazioni sono «immediate» per qualunque ricerca successiva).
- **Dopo il commit:** le operazioni che rileggono Room (indicizzare un messaggio, una conversazione, una voce, una chat)
  passano prima da una transazione vuota (`withTransaction { }`), che aspetta la fine della transazione in corso. Serve
  perche' la risposta conclusa si scrive dentro `TurnPrivacy.commit` (una transazione): in WAL il lavoratore avrebbe
  letto la riga di prima. Le cancellazioni vanno in fila subito. Rileggere Room e' idempotente, l'ordine non conta.
  Prova: `PampaiSearchIndexTest.indexesAfterTransactionCommit` (database su file in WAL, lavoratore volutamente in anticipo).
- **Niente Room prima dell'avvio dei dati:** la fila parte alla prima ricerca/`syncAll()`/`flush()` e prima aspetta
  `DataStartup.state.first { it.usable }`; le scritture arrivate prima non toccano Room e segnano l'indice da rifare.
  `PampaiApplication` lancia `search.get().syncAll()` (campo `dagger.Lazy`) solo dopo `dataStartup.state.first { usable }`.
  `ConversationsRepository`, `AssistHistoryStore`, `AssistChatStore` e `FromAppsViewModel` ricevono la ricerca solo dietro
  `dagger.Lazy` (prova `DataStartupWiringTest.searchStaysLazyUntilDataStartup`).
- **Sincronizzazione** (`syncAll`): per ogni indice, ricostruzione completa da Room se l'indice e' nuovo/buttato
  (`FluidSearchIndex.rebuilt`), se manca il segno `pampai-room-sync-1` (cursor della sorgente `pampai-room`), se qualche
  scrittura era arrivata prima dell'avvio, o se il numero dei documenti differisce dal conto di Room
  (`MessageDao.countSearchable`, `AssistHistoryDao.count + AssistChatDao.count`). Altrimenti niente.

### 1.3 Privacy e sicurezza

- **Temporanee mai indicizzate** (il documento non nasce, e una scrittura su una temporanea toglie i suoi documenti) e
  **mai restituite** (ricontrollo su Room di ogni risultato: conversazione esistente, non temporanea, messaggio `DONE`).
- **`includePrivate = false`** (`conversazioni_cerca`): filtro `private = "false"` **nell'indice prima del limite** e
  ricontrollo su Room dei run `private`/`research`/`privacy_invalidated`. E' privato sia il messaggio del run sia la sua
  domanda. Un run privato aggiunto dopo (`addRun`/`addFailedRun`) reindicizza subito risposta e domanda.
- **Cancellazioni immediate:** `ConversationsRepository.delete`, `deleteAll` (svuota l'indice), `deleteTemporary` (via
  `delete`), `discardVersion` (gli id davvero tolti); `AssistHistoryStore.delete`, `deleteApp` («Togli la cronologia» e
  «Dimentica l'app»), `clear` («Svuota tutto»); `AssistChatStore.removeChat` (elimina dalla pagina, revoche, «Svuota
  tutto», cascata dei fili importati). Inserimenti/aggiornamenti: `startTurn` (la domanda), `complete`, `rename`,
  `AssistHistoryStore.record`, `AssistChatStore.put`/`appendTurn`/`recordQuestion`, `PampaiAssistChatImporter.saveComplete`
  (dopo la transazione).
- **Guardia `CursorWindow` di F12.pampai.19:** nessuna lettura di `turnsJson` intero; la nuova query passa la verifica
  strutturale esistente di `AssistChatImportEndToEndTest.largeThreadOver2MbReopensAndRetries` (proiezioni ammesse solo
  `length`/`instr`/`substr`). Prove con un filo > 2,5 MiB: `PampaiSearchIndexTest.chatsAndHugeImportIndexedSafely` (via
  importatore vero) e `FluidSearchEngineTest.fts4IndexesImportOver2MbSafely` (FTS4 vero, anche ricostruito da capo).
- **Promessa 6:** «Dalle app» cercando mostra **le stesse card** (testo semplice, «Non fidata», nessun «Apri in» per le
  voci non fidate), riconosciute fra quelle lette da Room: una voce tolta non appare nemmeno se l'indice la avesse.
  Nessun `link` nei documenti.
- **`MessageDao.search` (`LIKE`) eliminato.** Prova `noLikeQueryLeftForMessages`: nessun metodo `search`, nessun `LIKE`
  nelle costanti SQL di `MessageDao`/`ConversationDao` e dei loro `_Impl`, nessun `LIKE` nelle stringhe di
  `PampaiDatabase.kt`.

### 1.4 UI

- **Cassetto (PA-11):** `AriaDrawer` e' un `FluidDrawer` (larghezza 360 dp, al piu' l'85% della finestra), composto
  **alla radice** in `PampaiRoot` dopo `FluidNavHost` e prima di `FluidGlassModalHost`/`FluidNotificationHost`, con
  `Modifier.fluidDrawerObscured(drawerState)` sul contenitore delle pagine. Rifrange `chatBackdrops.chrome` (mai se
  stesso); il contenitore del cassetto e' registrato in `drawerBackdrop`, cosi' il menu di una riga rifrange il cassetto.
  Anche sul tablet resta un cassetto. Righe e sezioni: `FluidSidebarSection`/`FluidSidebarRow` a 48 dp. In testa
  «Nuova chat» e la ricerca, nella lista la sezione «Aria» (Dalle app, Cosa ricordo di te, Promemoria, Il tuo profilo,
  Consumi), poi Fissate/giorni o i passaggi trovati (raggruppati per conversazione), in fondo «Impostazioni». Menu
  contestuale, tasto «Altre azioni» e azioni TalkBack fissa/rinomina/elimina conservati; «Elimina tutte» resta.
  La home registra presso la radice `HomeDrawerActions` (apri/nuova chat passano dal `ChatViewModel`); una pagina che
  arriva sopra la home chiude il cassetto. `HistoryViewModel` si prende solo quando la home c'e' (o il cassetto e' in
  scena), come prima.
- **Ricerca nel cassetto:** debounce 200 ms, da 2 lettere, errori di battitura; `openHit` attiva il ramo esatto.
- **Perla (PA-07):** `AriaMark.kt` ora avvolge `FluidAriaMark`: pagina vuota `Large`, animata (con `announce = false`
  perche' sotto c'e' il titolo «Aria», che altrimenti TalkBack direbbe due volte); `AnswerHeader` `Small`, animata solo
  mentre lavora, `announce = false`, stato da `AssistantState.ariaState()`. Mai nei messaggi chiusi ne' nel composer.
- **Avvio:** `FluidAriaWarmUp()` in `MainActivity`, dentro `PampaiTheme`, nel ramo della pagina d'avvio (prima di
  `StartupPage`), senza toccare il database.
- **Icone:** launcher `main` = `fluid_aria_launcher_background/foreground/monochrome`; `diProva` = fondo a strisce +
  `ic_launcher_foreground_prova` (Perla + badge) + nuovo `ic_launcher_monochrome_prova` (sagoma + badge); tile =
  `@drawable/fluid_aria_mark_mono`; `ic_tile_aria` (notifiche dell'assistenza) e `ic_stat_aria` (core) ridisegnati con le
  stesse due gocce della Perla monocromatica (`AriaIdentityResourcesTest` le tiene uguali). Tolti `ic_launcher_foreground`
  e `ic_launcher_background` di `main` (non piu' usati; `diProva` ha il suo fondo).
- **«Dalle app»:** `FromAppsRoute` usa `rememberFluidSearchState(index)` e passa `state.spec(prompt = "Cerca nelle app")`
  a `FluidScreen(search = …)`; l'indice arriva da `FromAppsViewModel.searchIndex` (dopo `flush()`). A campo vuoto la
  pagina e' quella di prima (tutti i `testTag`/etichette); cercando: riassunto (`from-apps-search-summary`, «N risultati»,
  «Nessun risultato per «…»», «Cerco…») e le card trovate.

---

## 2. File

### `:core-assistant`
- **Creati:** `search/PampaiSearch.kt`, `search/InMemorySearchBackend.kt`, `search/PampaiSearchIndex.kt`,
  `test/.../search/PampaiSearchIndexTest.kt`.
- **Modificati:** `db/PampaiDatabase.kt` (via `MessageDao.search`; `countSearchable`, `ConversationDao.searchableIds`),
  `db/AssistHistory.kt` (`requestIds`, `count`, `latestAppName`), `db/AssistChats.kt` (`AssistChatTurnExcerpt`,
  `chatIds`, `count`, `turnExcerpts` con `substr`), `db/AssistImportedThreads.kt` (`AssistImportedThreadExcerpt`,
  `excerptByChatId` con `substr`), `db/ConversationsRepository.kt` (costruttori, ganci, `search` su engine-search,
  `PRIVATE_OUTCOMES` interno), `assist/AssistHistoryStore.kt`, `assist/files/AssistChatStore.kt`,
  `assist/imports/PampaiAssistChatImporter.kt`, `res/drawable/ic_stat_aria.xml`,
  `test/.../assist/AssistParallelTest.kt` (non usa piu' `MessageDao.search`).

### `:feature-assistant`
- **Creati:** `search/FluidPampaiSearch.kt`, prove `search/FluidSearchEngineTest.kt`,
  `assist/FromAppsSearchUiTest.kt`, `history/AriaDrawerTabletTest.kt`, `chat/AriaPearlTest.kt`.
- **Modificati:** `build.gradle` (`:engine-search`; Room solo `testImplementation`), `PampaiRoot.kt`,
  `history/AriaDrawer.kt`, `history/HistoryViewModel.kt`, `chat/AriaMark.kt`, `chat/AnswerHeader.kt`,
  `chat/ChatMessages.kt`, `assist/FromAppsRoute.kt`, `assist/FromAppsViewModel.kt`, prove
  `chat/ExperienceArchitectureTest.kt` (nuova firma di `DrawerWorkspace`, stessa garanzia) e
  `assist/AssistViewModelsTest.kt` (il DAO finto implementa i tre metodi nuovi).

### `:app`
- **Creati:** `src/diProva/res/drawable/ic_launcher_monochrome_prova.xml`, prova `AriaIdentityResourcesTest.kt`.
- **Modificati:** `build.gradle` (`:engine-ai-ui`), `MainActivity.kt`, `PampaiApplication.kt`, `AndroidManifest.xml`
  (solo l'icona del tile), `res/mipmap-anydpi-v26/ic_launcher*.xml` (main e diProva),
  `diProva/res/drawable/ic_launcher_foreground_prova.xml`, `ic_launcher_prova_badge.xml` e `ic_launcher_background.xml`
  (commenti), `res/drawable/ic_tile_aria.xml`, prova `DataStartupWiringTest.kt` (nuovo `@Test`).
- **Tolti:** `src/main/res/drawable/ic_launcher_foreground.xml`, `src/main/res/drawable/ic_launcher_background.xml`.

---

## 3. Prove (gradle-slots, `--rerun`, `--max-workers=2`, XML freschi)

Lotto finale `pampai-6a-full` (gradle-slots, PASS, 335 s): `:core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun --max-workers=2`, dopo aver cancellato le tre
cartelle `build/test-results/testDebugUnitTest`.

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 128 | 996 | 0 | 0 | 0 |
| `:feature-assistant` | 42 | 208 | 0 | 0 | 0 |
| `:app` | 15 | 124 | 0 | 0 | 0 |
| **Totale** | **185** | **1328** | **0** | **0** | **0** |

Verdi fra le altre: `DataStartupWiringTest`, `StartupScreenTest`, `EntryHomeTest`, `ExperienceArchitectureTest`,
`NavigationInputTest`, `ItalianOnEnglishPhoneTest`, `AssistUiTest`, `AssistFileChatUiTest`, `AssistTextChatUiTest`,
`AssistImportUiTest`, `AssistMailUiTest`, `AssistChatImportEndToEndTest` (verifica strutturale delle `SELECT` su
`assist_imported_threads`, ora 5), `MigrationsTest`, `Migration13To14Test`, `OrdinaryTurnPrivacyTest`,
`ResearchAcceptanceTest`. Gli screenshot Roborazzi (`*Screenshots*`) restano esclusi come sempre (solo con
`-Pscreenshots`).

Nuove prove (nomi `@Test` < 50 caratteri):
- `PampaiSearchIndexTest` (11): titolo/testo/typo/prefisso; temporanee mai; privati esclusi anche per
  `ConversazioniCercaTool`; `delete`/`deleteAll`; `discardVersion`/`rename`; commit in WAL; niente `LIKE`;
  sync che recupera; «Dalle app» `record`/`delete`/`deleteApp`/`clear`; chat + filo importato > 2,5 MiB (importatore vero)
  + rimozione; lettore della fotografia tagliata.
- `FluidSearchEngineTest` (6, `FluidSearchIndex.inMemory` + Room): FTS4 titolo/typo/plurale/prefisso; temporanee e
  privati (anche lo strumento); rimozioni su `discardVersion`/`delete`/`deleteAll`; «Dalle app» `deleteApp`/`clear`;
  filo > 2,5 MiB ricostruito da capo; paginazione degli id.
- `FromAppsSearchUiTest` (4): campo vuoto = tutti i tag; ricerca = solo le card trovate (e non quelle tolte); nessun
  risultato; indice vivo con `rememberFluidSearchState` e un errore di battitura.
- `AriaDrawerTabletTest` (3, `w1280dp-h800dp`): chiuso, si apre dal menu, righe `FluidSidebarRow`, stretto, Indietro e
  una scelta lo chiudono; passaggi trovati per sezione; ordine alla radice.
- `AriaPearlTest` (3): `Large` animata sulla pagina vuota; `Small` muta nell'intestazione; al piu' una animata.
- `AriaIdentityResourcesTest` (4): Perla in `main`, Perla + badge in `diProva` (anche caricata), tile/notifiche con
  la Perla mono, `FluidAriaWarmUp` nella pagina d'avvio.
- `DataStartupWiringTest.searchStaysLazyUntilDataStartup`.

---

## 4. Punti d'attenzione per i critici

1. **Prima sincronizzazione:** al primo avvio dopo l'aggiornamento gli indici sono vuoti e si costruiscono da Room in
   background (IO, dopo `DataStartup.usable`). Le ricerche aspettano la fila: su archivi molto grandi la prima ricerca
   puo' attendere la fine della costruzione.
2. **Euristica del conto:** all'avvio un indice si rifa' solo se il conto dei documenti differisce da Room (o manca il
   segno). Un processo ucciso fra la scrittura in Room e quella nell'indice puo' lasciare un documento in piu' o in meno
   con lo stesso conto: un documento in piu' non esce mai (ogni risultato e' ricontrollato su Room, e «Dalle app» mostra
   solo le card lette da Room); uno in meno si recupera alla prima ricostruzione.
3. **Testo nell'indice:** l'indice FTS4 contiene in chiaro testi gia' in chiaro in Room (messaggi non temporanei, voci
   di «Dalle app»), in `noBackupFilesDir` (fuori dai backup). Niente cifratura con `engine-vault` in questo pacchetto.
4. **`announce = false` anche sulla Perla grande** della pagina vuota: sotto c'e' il titolo «Aria» (scelta motivata
   dalla regola dell'engine sui testi accanto); lo stato a riposo non ha nulla da annunciare.
5. **Titolo-solo:** una parola trovata solo nel titolo restituisce un risultato per conversazione (non uno per messaggio).
6. Le prove della Perla in movimento usano `mainClock.autoAdvance = false` (la Perla che lavora chiede fotogrammi per
   sempre); i test sorgente (ordine in `PampaiRoot`, `FluidAriaWarmUp` in `MainActivity`) leggono i file Kotlin.

---

## 5. Ritocchi dopo il collaudo visivo sul Tab S9 (`revisioni/F6a-qa-tabs9-visivo.md`)

**L'errore di compilazione di `eae1c12`** (`Unresolved reference` su `FROM_APPS_ERROR_TAG`, `FROM_APPS_DIAGNOSTICS_TAG`,
`AppIconGlyph` in `FromAppsRoute.kt`) era la cache incrementale di Kotlin: con `:feature-assistant:clean
:feature-assistant:compileDebugKotlin` lo stesso codice compila (BUILD SUCCESSFUL, nessuna modifica).

1. **La parola cercata in evidenza** (catture 04, 05, 07, 09). Gli intervalli di `engine-search`
   (`FluidSearchSnippet.highlights`) ora arrivano fino alla UI e si disegnano con l'aiuto dell'engine
   (`FluidSearchSnippet.toAnnotatedString(fluidSearchHighlight())`: semibold e inchiostro pieno, come
   `FluidSearchResultRow`).
   - Cassetto: `PampaiSearchMatch.snippetHighlights` (riempito da `FluidSearchBackend.toMatch` e da
     `InMemorySearchBackend`), `cleanSnippet` sposta gli intervalli quando il pezzo perde i «…» ai bordi,
     `SearchHit.snippetHighlights` li porta al cassetto. L'estratto e' una riga `DrawerHitRow` (rientrata come il livello
     1 della barra laterale, `bodyMedium` grigio, due righe al piu'): `FluidSidebarRow` scrive solo un `String`.
   - «Dalle app»: `FromAppsHitKey` porta titolo e pezzo del `FluidSearchHit`; `highlightsIn` rifa' sui testi della card
     la stessa regola del pezzo dell'engine (`SearchSnippets.build`: spazi e a capo diventano uno spazio) e riporta ogni
     intervallo nella domanda, nella risposta o nel titolo. Cercando, la domanda e il nome della chat perdono il
     grassetto (se no il semibold dell'evidenza non si vedrebbe). Le chat (i turni non stanno nella card) mostrano il
     pezzo trovato sotto il titolo.
   - **Senza evidenza:** il titolo della conversazione nel cassetto (`FluidSidebarRow` accetta solo testo semplice) e i
     risultati di `conversazioni_cerca` (testo per il modello, non UI).
2. **«Nuova chat» allineata** (02, 04, 09). Il margine in piu' era dell'engine: la testa di `FluidDrawer` ha
   `padding(horizontal = 20.dp)`, la lista `contentPadding = PaddingValues(horizontal = 8.dp)`. In PampAI la riga esce
   dal margine della testa di 12 dp per lato (`bleedHorizontally(DrawerHeaderRowBleed)`), il campo di ricerca resta dov'era.
3. **L'app nella card trovata** (07). Cercando spariscono le intestazioni dei gruppi: ogni card trovata ha in testa
   l'icona (`AppIconGlyph`, decorativa) e il nome dell'app (`from-apps-found-app-<chiave>`). A campo vuoto non c'e'.
4. **Il vetro del cassetto** (02, 04, 05, 09). `PampaiRoot` passa a `FluidDrawer` il fondale della chat
   (`chatBackdrops.chrome`, fondo + corpo) e registra il cassetto in un fondale a parte (`drawerBackdrop`) che usano solo
   i modali sopra: niente auto-campionamento, come chiede l'engine. L'aspetto (la Perla tagliata netta sul bordo, i
   suggerimenti leggibili sfocati) e' quello di serie della lastra (`GlassDefaults.panelOptics(overSharpPage = true)`,
   `FluidDrawer.kt`): **richiesta all'engine** qui sotto, nessuna modifica in PampAI.
5. Non toccati, come chiesto: i collegamenti sopra i risultati, le due «X» e lo stile diverso dei due campi, i punti
   della .6b, .6c e .9.

**Richiesta per l'engine (senza numero).** Sul Tab S9 (tema chiaro, 360 dp di cassetto su 753 dp di finestra in
verticale) la lastra di `FluidDrawer` lascia leggere troppo la pagina: la Perla di Aria, al centro della pagina vuota,
cade a cavallo del bordo destro del cassetto e dentro si vede come un disco lilla pallido tagliato netto dal bordo; a
meta' altezza si leggono, sfocati, i suggerimenti della pagina vicino a «OGGI». Il testo del cassetto resta leggibile, ma
il taglio netto sembra un errore di disegno. Servirebbe una lastra piu' coprente per i pannelli che contengono un elenco
(piu' smerigliatura o piu' tinta in `GlassDefaults.panelOptics(overSharpPage = true)` per `FluidDrawer`), oppure un
parametro di `FluidDrawer` per scegliere l'opacita' o le ottiche della lastra. Secondo punto, minore: la testa di
`FluidDrawer` (20 dp) e la lista (8 dp) hanno margini diversi, quindi una `FluidSidebarRow` messa in `header` non sta
sul filo delle righe; PampAI la allarga a mano.

**Prove nuove** (nomi < 50 caratteri): `PampaiSearchIndexTest.snippetHighlightsReachSearchHit`,
`FluidSearchEngineTest.fts4HitCarriesHighlights` (FTS4 vero), `AriaDrawerTabletTest.searchHitSnippetHighlightsWord` e
`newChatAlignsWithDrawerRows`, `FromAppsSearchUiTest.foundCardsShowTheirApp` e `foundCardHighlightsSearchedWord`;
`FromAppsSearchUiTest.liveIndexFindsEntryByTyping` controlla anche, con l'indice vero e il refuso «notaro», l'app nella
card e «notaio» in evidenza; `emptySearchKeepsEveryCardAndTag` che a campo vuoto la riga dell'app non c'e'.

**Una corsa trovata dalla suite** (non dei ritocchi): alla prima corsa completa `chatsAndHugeImportIndexedSafely` e'
caduta con `NoSuchElementException` in `PampaiSearchIndex.inQueue`: `afterCommit.toList()` (un insieme di
`ConcurrentHashMap`) legge `size` e poi `first()`, e se il lavoro finisce nel mezzo la ricerca fallisce, anche in
produzione. Ora la copia e' `ArrayList(afterCommit)` (passa da `toArray()`, che regge le modifiche concorrenti).

**Suite completa** (`:feature-assistant:clean :app:clean :core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun --max-workers=2`, XML vecchi cancellati prima):

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 128 | 1003 | 0 | 0 | 0 |
| `:feature-assistant` | 42 | 218 | 0 | 0 | 0 |
| `:app` | 15 | 124 | 0 | 0 | 0 |
| **Totale** | **185** | **1345** | **0** | **0** | **0** |

Guardie: Room fermo a v14 (nessuno schema nuovo), `engine/` a `5616b73c` e `engine.properties` invariati, nessun
permesso nuovo, `docs/piano-4.0/piano.md` invariato.

---

## 6. Giro 3 delle verifiche (`revisioni/F6a-verifica3-sonnet.md`, `F6a-verifica3-opus.md`)

### 6.1 «Dalle app»: la domanda quando il campo si chiude (Sonnet 1 e 2, Opus 1 e 3)

`ClearQueryOnClose` svuotava la domanda a ogni chiusura del campo. Ma il campo della barra dell'engine si chiude con lo
stesso `onActiveChange(false)` in quattro casi (`FluidToolbarSearch.kt`, `ToolbarSearchField`; `FluidSearch.kt`,
`fluidSearchSubmit`): la X «Chiudi la ricerca», il Back, l'Invio (dopo `onSearch`) e la tastiera che scende (solo
quando l'IME e' gia' a zero). Con l'Invio e con la tastiera che scende l'utente perdeva i risultati che voleva leggere.

Ora c'e' una funzione sola, `rememberFromAppsSearch(index, imeVisible)` in `FromAppsRoute.kt`, che usano sia
`FromAppsRoute` sia le prove. Restituisce `FromAppsSearch`: lo stato, la spec gia' avvolta, la domanda, i risultati
(`hits`), `failed`, `open` e `showAll()`.

- **Si svuota** solo se il campo si chiude con la tastiera ancora su e senza un invio: e' la X premuta mentre si
  scrive. La decisione si prende dentro `onActiveChange` della spec, nell'istante in cui l'engine chiude: li' la
  tastiera della X e' ancora su (l'engine la nasconde dopo). `onSearch` avvolto segna l'invio, che l'engine chiama
  subito prima di chiudere; il segno si azzera a ogni cambio di `active`.
- **Si tiene** negli altri casi (Invio, tastiera scesa, Back a tastiera gia' giu'). Col campo chiuso la barra mostra
  solo la lente, quindi il riepilogo in cima alla lista diventa una card di vetro (`FluidCard`): «Risultati per
  «Pescia»», il numero, e il tasto **«Mostra tutto»** (`FluidButton` Tinted, piccolo) che svuota la domanda. Col campo
  aperto il riepilogo e' quello di prima.
- `imeVisible` di serie legge `WindowInsets.ime`; le prove lo forzano (in Robolectric la tastiera non sale mai).
- Limite noto: con una tastiera fisica (IME mai su) anche la X tiene i risultati; «Mostra tutto» li toglie.

Prove (`FromAppsSearchUiTest`, campo vero della barra dell'engine): `closeKeyWhileTypingShowsWholePage` (la X vera
«Chiudi la ricerca» con IME su), `enterKeepsResultsWithShowAll` (`performImeAction` sul campo), `closeWithKeyboardDownKeepsResults`
(Back vero con IME giu'), `closeKeyWithoutKeyboardKeepsResults`, `showAllBringsBackWholePage`; `liveIndexFindsEntryByTyping`
ora passa da `rememberFromAppsSearch`. La sola cosa che Robolectric non sa fare e' far scendere la tastiera vera: il caso
«tastiera che scende» e' provato con la stessa chiusura (IME a zero) dal Back e dalla X.

### 6.2 Le altre correzioni

- **Titolo dei risultati del cassetto** (Opus 2): `minHeight = FluidSidebarDefaults.ComfortableRowHeight` (48 dp).
- **`DrawerHitRow`** (Sonnet 3, 4, 6; Opus 5): tre righe col testo grande (dal 130%, la soglia di `fluidSidebarWrapLines`,
  `drawerHitLines`), due al testo di serie; l'inchiostro `onSurface` con l'alfa 0,85 dell'engine
  (`FluidSecondaryInkOnBusy`, `DrawerHitInkAlpha`) al posto di `onSurfaceVariant`; ruolo `Role.Tab` e non scelta, come
  `FluidSidebarRow`. Le due costanti dell'engine sono `internal`: PampAI ripete i valori, col riferimento.
- **«Nuova chat»** (Sonnet 5): la prova `newChatEdgeBandsAnswerTaps` tocca a 4 dp dai due bordi, dentro le fasce di
  12 dp fuori dal margine della testa, e la riga risponde. Il codice non e' cambiato: il nodo che riceve il tocco e'
  quello largo (le fasce comprese), e il genitore non taglia.
- **Grassetto in «Dalle app»** (Sonnet 7): cercando, la domanda (e il nome del file) perde il grassetto solo se ha
  un'evidenza; senza resta in grassetto.
- **Prove piu' forti** (Sonnet 8, Opus 4, Opus 8): `foundCardsShowTheirOwnApp` (due app diverse),
  `chatCardHighlightsNameAndPassage`, `questionKeepsBoldWithoutHighlights`; `FromAppsHighlightsTest` (spazi e a capo
  multipli, emoji, domanda lunga col pezzo tagliato, piu' parole, intervallo a cavallo fra domanda e risposta);
  `AriaDrawerTabletTest.searchHitRowsMatchEngineRows`, `searchHitWrapsThreeLinesWhenLarge`; in `FromAppsSearchUiTest`
  niente piu' `org.junit.Assert.assertEquals` scritto per intero.

### 6.3 Suite completa

`:feature-assistant:clean :core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun
:app:testDebugUnitTest --rerun --max-workers=2` (gradle-slots), XML vecchi cancellati prima:

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 128 | 1003 | 0 | 0 | 0 |
| `:feature-assistant` | 43 | 234 | 0 | 0 | 0 |
| `:app` | 15 | 124 | 0 | 0 | 0 |
| **Totale** | **186** | **1361** | **0** | **0** | **0** |

16 prove nuove. Guardie: Room fermo a v14, `engine/` a `5616b73c` e `engine.properties` invariati, nessun permesso
nuovo, `docs/piano-4.0/piano.md` invariato, nomi dei metodi `@Test` sotto i 50 caratteri.

## 7. Giro 5: rifinitura dopo le verifiche del giro 4 (SI UNISCE)

Le due verifiche del giro 4 hanno detto SI UNISCE. Qui si correggono solo le note non bloccanti. Il sottomodulo `engine/`
non e' toccato (`5616b73c`).

1. **Contrasto dell'estratto nel cassetto** (`AriaDrawer.kt`, `DrawerHitRow`): il testo usa `onSurface` **pieno**, lo stesso
   di `FluidSidebarRow`. Con l'alfa 0,85 sul vetro faceva circa 3,8:1, sotto i 4,5:1 dell'engine. La costante
   `DrawerHitInkAlpha` e' stata tolta. Prova: `searchHitRowsMatchEngineRows` ora controlla il colore vero del testo
   misurato (`onSurface`, alfa 1) e non piu' la costante contro se stessa.
2. **Card «Risultati per «…»» col testo grande** (`FromAppsRoute.kt`, `FromAppsSearchRecap`): dal 130% (la stessa soglia del
   cassetto, ora la costante `LargeTextScale` in `AriaDrawer.kt`) il tasto «Mostra tutto» sta **sotto** il testo e il
   titolo puo' andare a capo fino a quattro righe; al testo di serie resta accanto. Prova: `recapTitleNotCutAtDoubleText`
   (`fontScale` 2 su `w360dp`: titolo che puo' andare a capo, ultima riga visibile fino alla fine del testo, titolo a tutta larghezza e tasto sotto; Robolectric misura il testo a ~1 px per carattere, quindi `hasVisualOverflow` non vale) e `recapButtonBesideAtNormalText`.
3. **Zero risultati:** col campo chiuso la card dice una frase sola, «Nessun risultato per «x»», con «Mostra tutto»; non c'e'
   piu' «Risultati per» sopra. Prova: `zeroResultsClosedSayOneSentence`. Col campo aperto il testo era gia' quello.
4. **TalkBack:** il titolo della card e' un'intestazione (`heading()`); la regione viva legge anche la parola cercata
   («1 risultato per Pescia», «Nessun risultato per x»), col campo chiuso e aperto. Prove: `recapIsHeadingAndSpeaksTheWord`,
   `openSummarySpeaksTheWord`.
5. **«Mostra tutto» da 48 dp:** `FluidButtonSize.Small` e' alto 40 dp, quindi il tasto sta in un riquadro
   `minimumInteractiveComponentSize()`. Prove: `showAllHasA48dpTarget` e `showAllTargetAtDoubleText` (bersaglio di tocco
   almeno 48 dp per lato).
6. **Prove piu' strette:**
   - `FromAppsScreen` non ha piu' valori di serie per `search`, `searchQuery`, `searchHits`, `searchFailed`, `searchOpen` e
     `onShowAll`: una prova che li dimentica non compila. Le prove delle altre pagine passano «nessuna ricerca» in modo
     esplicito. Le prove della ricerca dal vivo passano da `rememberFromAppsSearch`, la stessa funzione di `FromAppsRoute`.
   - `enterShowAllThenCloseKeyClears`: Invio → «Mostra tutto» → riscrivo → X con la tastiera su → la pagina torna intera
     (il segno dell'invio si azzera).
   - `sameWordInQuestionAndAnswer` in `FromAppsHighlightsTest`: la stessa parola nella domanda e nella risposta.

### 7.1 Limiti noti da provare sul tablet

- **Tastiera flottante o divisa del Tab S9** e **tastiera cover**: l'altezza dell'IME puo' essere zero (o non coprire il
  campo) anche mentre si scrive. In quei casi la X «Chiudi la ricerca» **tiene i risultati** invece di svuotare la
  domanda; per tornare alla pagina intera resta il tasto «Mostra tutto». Da controllare a mano con le tre tastiere.
- Robolectric non fa salire ne' scendere la tastiera vera: il comportamento con l'IME vero resta da vedere sul dispositivo.

### 7.2 Suite completa

`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun
--max-workers=2` (gradle-slots), XML vecchi cancellati prima:

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 128 | 1003 | 0 | 0 | 0 |
| `:feature-assistant` | 43 | 243 | 0 | 0 | 0 |
| `:app` | 15 | 124 | 0 | 0 | 0 |
| **Totale** | **186** | **1370** | **0** | **0** | **0** |

9 prove nuove. Guardie: Room fermo a v14, `engine/` a `5616b73c` e `engine.properties` invariati, nessun permesso nuovo,
`docs/piano-4.0/piano.md` invariato, nomi dei metodi `@Test` sotto i 50 caratteri.
