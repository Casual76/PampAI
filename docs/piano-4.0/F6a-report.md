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
