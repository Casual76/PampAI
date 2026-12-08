# Brief · F12.pampai.6a — Aria (Perla PA-07 e WarmUp), `FluidDrawer` (PA-11) e ricerca `engine-search`

- **Pacchetto:** 1 di 3 di `F12.pampai.6` («La chat rifatta, e Aria»):
  - **`.6a`** (questo brief): identità di Aria (Perla PA-07 + `FluidAriaWarmUp` + `FluidAriaMark`), cronologia in `FluidDrawer` anche su tablet (PA-11), ricerca `engine-search` derivata da Room (via `LIKE`) per cronologia, `conversazioni_cerca` e «Dalle app».
  - **`.6b`** (successivo): `ChatRoute` su `FluidScreen(toolbar = { })`, bolle vetro `22/22/22/6`, `FluidRevealingText(Streaming)`, `FluidAssistantStatusRow` + `FluidAssistantReasoning` (P-05), `FluidModelWords` + `FluidModelTipCard`, allineamento `AssistFileChatRoute`.
  - **`.6c`** (successivo): composer `fluidAssistantField`, pannello allegati `engine-media`, solo ritaglio `P-06` (`engine-editor`), consegna animata `P-07` (`FluidDeliveryThumbnailEffect`), `FluidPasteButton`.
- **Ramo / worktree:** `f12/6a-aria-drawer-search` (da `main` @ `dffa94a`, Engine **R35** `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`).
- **Room:** **invariato a v14** (l'indice `engine-search` vive in `noBackupFilesDir/fluid-search/`, derivato da Room; zero migrazione Room!).
- **Vincoli immutabili:**
  - NON modificare `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, né alcuno degli schemi Room `7.json..14.json`.
  - NON leggere, stampare né loggare `local.properties` o segreti.
  - NON aggiungere nuovi permessi Android in `AndroidManifest.xml`.
  - Ogni nuovo metodo `@Test` deve avere nome strettamente `< 50` caratteri (vincolo Windows path/XML).
  - Rispettare tutte le regole di `fluid-engine`: `ContinuousCornerShape` (mai `RoundedCornerShape`), colori da `MaterialTheme.colorScheme` / `FluidTone`, tipografia da `MaterialTheme.typography` / `FluidTextStyles`, animazioni da `FluidMotion`.
  - Gradle SEMPRE via `gradle-slots` (`gradle_prepare`), `--max-workers=2`, `--rerun` dopo ogni task di test.

---

## 1. Identità di Aria: Perla (PA-07), `FluidAriaWarmUp` e `FluidAriaMark`

### 1.1 Icona launcher e variante `prova` (PA-07)
- **`app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` e `ic_launcher_round.xml`:**
  - Usare le risorse adaptive della Perla già fornite da `engine-ai-ui`:
    - `<background android:drawable="@drawable/fluid_aria_launcher_background" />`
    - `<foreground android:drawable="@drawable/fluid_aria_launcher_foreground" />`
    - `<monochrome android:drawable="@drawable/fluid_aria_launcher_monochrome" />`
- **`app/src/diProva/res/` (build `debug` e `prova`, chiaramente riconoscibile):**
  - Mantenere lo sfondo arancione a strisce hazard di `diProva` (`@drawable/ic_launcher_background`).
  - Aggiornare `app/src/diProva/res/drawable/ic_launcher_foreground_prova.xml` per comporre `@drawable/fluid_aria_launcher_foreground` + `@drawable/ic_launcher_prova_badge`.
  - Aggiungere `app/src/diProva/res/drawable/ic_launcher_monochrome_prova.xml` che compone `@drawable/fluid_aria_launcher_monochrome` + `@drawable/ic_launcher_prova_badge` e collegarlo a `<monochrome>` in `app/src/diProva/res/mipmap-anydpi-v26/ic_launcher.xml` e `ic_launcher_round.xml`.
- **Quick Settings Tile e icone piccole:**
  - Aggiornare `PampaiTileService` (`AndroidManifest.xml`) e gli eventuali usi di `ic_tile_aria` (notifiche, `AndroidAssistConfirmationPresenter.kt`, `AssistantNotifications.kt`) alla Perla monocromatica (`@drawable/fluid_aria_mark_mono`, o aggiornando `ic_tile_aria.xml` se referenziato direttamente da codice/test).

### 1.2 `FluidAriaWarmUp` all'avvio e `FluidAriaMark` nella chat
- **`MainActivity.kt`:** chiamare il composable `FluidAriaWarmUp()` (`dev.antigravity.fluidengine.aiui.aria.FluidAriaWarmUp`) dentro `PampaiTheme` nella schermata d'avvio (`StartupPage`, mentre `DataStartup` prepara il DB) prima di montare `PampaiRoot`, **senza** introdurre alcuna dipendenza eager da `PampaiDatabase` (`DataStartupWiringTest` e `StartupScreenTest` devono restare 100% verdi!).
- **Sostituzione `AriaMark.kt` → `FluidAriaMark`:**
  - Sostituire il vecchio glifo canvas custom in `feature-assistant/.../chat/AriaMark.kt` con **`FluidAriaMark`** (`dev.antigravity.fluidengine.aiui.aria.FluidAriaMark` + `AssistantState.ariaState()`):
    - **Pagina vuota (`EmptyChatGreeting`, senza sfondo vivo, primo fotogramma pronto):** `FluidAriaMark(state = ..., size = FluidAriaMarkDefaults.Large, animated = true)`.
    - **Intestazione risposta viva / pillola di stato (`AnswerHeader.kt`):** `FluidAriaMark(state = ..., size = FluidAriaMarkDefaults.Small, animated = working, announce = false)` (mai doppio annuncio TalkBack quando il testo di stato è accanto!).
    - **Regola tassativa dell'engine:** al massimo **1 Perla animata per pagina** (nessuna Perla animata dentro i messaggi storici chiusi o dentro il campo del composer).
  - Verificare la coerenza del nome **«Aria»** su tutte le etichette di chat, saluto vuoto, cassetto e accessibilità.

---

## 2. Cronologia in `FluidDrawer` anche sul tablet (PA-11)

- **`PampaiRoot.kt`:**
  - Sostituire Material 3 `ModalNavigationDrawer` / `ModalDrawerSheet` con **`FluidDrawer`** (`dev.antigravity.fluidengine.ui.fluid.FluidDrawer` + `rememberFluidDrawerState()`):
    - Tenere `FluidDrawer` **sempre composto** nell'albero radice (dopo `FluidNavHost`, prima di `FluidGlassModalHost` e `FluidNotificationHost`), con `Modifier.fluidDrawerObscured(drawerState)` sul contenuto sottostante.
    - Larghezza coerente con `docs/aria-adaptive-layout.md` e PA-11: su schermi larghi / tablet resta un cassetto (mai pannello fisso permanente, `min(86%, 360.dp)` o `FluidDrawerDefaults.Width`), che si apre dal pulsante menu e si chiude con gesto, scrim o Back.
    - Passare il backdrop corretto (`glassBackdropSource` / `rememberGlassBackdrop`) senza auto-campionamento.
- **`AriaDrawer.kt`:**
  - Migrare le sezioni e le righe della cronologia e della navigazione a **`FluidSidebarSection`** e **`FluidSidebarRow`** (`dev.antigravity.fluidengine.ui.fluid.FluidSidebar`):
    - Mantenere tutte le funzionalità esistenti: Nuova chat, ricerca live (ora su `engine-search`, § 3), collegamenti rapidi (Memoria, Dalle app, Profilo, Consumi, Impostazioni), conversazioni fissate / raggruppate per data, azioni contestuali fissa / rinomina / elimina / elimina tutto.
    - Preservare le garanzie verificate da `ExperienceArchitectureTest`, `EntryHomeTest`, `NavigationInputTest`, `ItalianOnEnglishPhoneTest`.

---

## 3. Ricerca `engine-search` (indice FTS4 derivato da Room, via `LIKE`!)

### 3.1 Architettura moduli (ZERO Compose in `core-assistant`!)
- `:engine-search` è già dichiarato in `settings.gradle` e `engine.properties` (NON toccare `engine.properties`!).
- Poiché `engine-search` trascina `engine-ui` (Compose) mentre `core-assistant` deve restare **senza Compose** (`core-assistant/build.gradle:1`), adottare questa separazione pulita:
  1. Aggiungere `implementation project(':engine-search')` solo in `feature-assistant/build.gradle` (e `app/build.gradle` se serve per il modulo Hilt DI).
  2. In `core-assistant` (es. `core-assistant/.../search/PampaiSearchEngine.kt`): definire un'interfaccia Kotlin pura `PampaiSearchEngine` (senza import Compose/Android UI) con operazioni:
     - `suspend fun searchConversations(query: String, limit: Int, includePrivate: Boolean): List<SearchHit>`
     - `suspend fun indexConversation(conversationId: Long)` / `removeConversation(conversationId: Long)` / `clearConversations()`
     - `suspend fun indexAssistHistory(requestId: String)` / `removeAssistHistory(requestId: String)` / `removeAssistApp(app: String)` / `clearAssist()`
     - `suspend fun indexAssistChat(chatId: String)` / `removeAssistChat(chatId: String)`
     - `suspend fun indexAssistImport(chatId: String)` / `removeAssistImport(chatId: String)`
     - `suspend fun syncAll()` (sincronizzazione/ricostruzione completa derivata da Room, eseguibile solo dopo `DataStartup.usable`!).
  3. **`PampaiDatabase.kt` e `ConversationsRepository.kt`:**
     - **Rimuovere la query `LIKE`** `MessageDao.search(query, limit)` (`PampaiDatabase.kt:262`)!
     - `ConversationsRepository` accetta un `PampaiSearchEngine` opzionale (default in-memory puro Kotlin per i test unitari di `core-assistant` che istanziano `ConversationsRepository` direttamente senza Hilt; in produzione/DI iniettato con l'implementazione reale `FluidSearchIndex` via `dagger.Lazy` / provider lazy!).
     - **`AriaTools.kt:221` (`conversazioni_cerca`):** continua a chiamare `conversations.search(query, includePrivate = false)` → ora passa automaticamente da `engine-search` (con filtro stretto `includePrivate = false` e zero temporanee!).

### 3.2 Implementazione reale `FluidSearchIndex` (`feature-assistant` / `app` DI)
- Usare **`FluidSearchIndex.open(context, schema)`** (`dev.antigravity.fluidengine.search.FluidSearchIndex`) che salva l'indice FTS4 in `noBackupFilesDir/fluid-search/` (derivato da Room, ricreabile in qualsiasi momento, escluso dai backup cloud).
- **Wiring lazy obbligatorio (`DataStartupWiringTest`):**
  - MAI aprire o iniettare eagerly `PampaiDatabase` da `PampaiApplication` o `MainActivity`!
  - Avviare `syncAll()` (su `Dispatchers.IO`) **solo dopo** `dataStartup.state.first { it.usable }` (o alla prima chiamata di ricerca se non ancora sincronizzato).
- **Documenti indicizzati (`FluidSearchDocument`) e vincoli di privacy / sicurezza:**
  1. **`kind = "chat"`** (un documento per coppia/messaggio `DONE` di conversazioni **NON `temporary`**):
     - `id = "chat:$conversationId:$messageId"`
     - `fields`: `title` (peso maggiore), `body` (testo del messaggio)
     - `attributes`: `conversationId`, `messageId`, `private` (`"true"` se la conversazione/messaggio ha un run con `outcome in PRIVATE_OUTCOMES`, altrimenti `"false"`).
     - **Regole tassative:**
       - Le chat `temporary == true` **NON** entrano MAI nell'indice!
       - `searchConversations(..., includePrivate = false)` scarta SEMPRE i risultati con `private == "true"` (e verifica contro Room se serve che la conversazione non sia stata nel frattempo marcata temporanea/eliminata).
       - `ConversationsRepository.complete`, `rename`, `delete`, `deleteAll`, `deleteTemporary`, `discardVersion` aggiornano/rimuovono subito i documenti dall'indice!
  2. **`kind = "assist_history"`** (voci v3 di `assist_history`):
     - `id = "assist_h:$requestId"`, `fields`: `appName`, `title` (`pageTitle`), `body` (`question` + `answer`), `attributes`: `app`, `requestId`, `untrusted`.
     - **Promessa 6 (`untrustedContract`):** testo piano, nessuna anteprima/link attivo.
     - Rimossi subito su `deleteEntry`, `deleteApp`, `clearAll` / «Dimentica l'app» (`AssistHistoryStore`).
  3. **`kind = "assist_chat"`** (chat file/testo di `assist_chats` + `assist_chat_turns`):
     - `id = "assist_c:$chatId"`, `fields`: `appName`, `title`, `body` (turni), `attributes`: `app`, `chatId`, `untrusted`.
     - Rimossi subito su eliminazione chat / revoca app.
  4. **`kind = "assist_import"`** (fili importati di `assist_imported_threads`):
     - `id = "assist_i:$chatId"`, `fields`: `appName`, `title`, `body` (solo testo limitato/estratto sicuro — **MAI** `SELECT turnsJson` senza limiti su righe > 2 MiB per rispettare la guardia `CursorWindow` di `F12.pampai.19`! Usare una proiezione SQL leggera con `substr` o i metadati `title`/`appName` + estratto sicuro dei primi N KB!).
     - Rimossi subito su eliminazione chat / revoca app (e rispettando la cascata di `F12.pampai.19`).

### 3.3 UI ricerca in `AriaDrawer.kt` e `FromAppsRoute.kt`
- **`HistoryViewModel.kt` + `AriaDrawer.kt`:**
  - Sostituire la vecchia ricerca `LIKE` (che richiedeva `>= 3` caratteri e non gestiva typo/sinonimi) con `engine-search` (debounced, funziona già da 2 caratteri, tollerante a errori di battitura con `typos = true`, mostra snippet/titolo e `openHit` attiva il ramo esatto del messaggio trovato!).
- **`FromAppsRoute.kt` + `FromAppsViewModel.kt`:**
  - Integrare la ricerca in «Dalle app» tramite **`rememberFluidSearchState`** + **`state.spec(...)`** (passato a `FluidScreen(search = ...)`) filtrata sui kind `assist_history`, `assist_chat`, `assist_import` (con `FluidSearchResultRow` / apertura diretta del dettaglio chat o filtraggio pulito delle card).
  - **Vincolo tassativo:** preservare **TUTTI** i `testTag`, `contentDescription` e le etichette verificati dai test esistenti (`AssistUiTest`, `AssistFileChatUiTest`, `AssistTextChatUiTest`, `AssistImportUiTest`, `AssistMailUiTest`) quando la ricerca non è attiva!

---

## 4. Prove d'uscita obbligatorie (tutti i test verdi `--rerun` sui 3 moduli)

Tutti i test esistenti devono passare senza regressioni (`DataStartupWiringTest`, `StartupScreenTest`, `EntryHomeTest`, `ExperienceArchitectureTest`, `NavigationInputTest`, `ItalianOnEnglishPhoneTest`, `AssistUiTest`, `AssistFileChatUiTest`, `AssistTextChatUiTest`, `AssistImportUiTest`, `AssistMailUiTest`, `MigrationsTest`, `Migration13To14Test`, ecc.).

Aggiungere prove dedicate e deterministiche (nomi `@Test` strettamente `< 50` caratteri):
1. **Ricerca `engine-search` conversazioni (`FluidSearchIndex.inMemory` + Room reale):**
   - Trova conversazioni per titolo e testo, con tolleranza typo (`typos = true`).
   - Esclude **sempre** le conversazioni `temporary == true` (mai indicizzate).
   - Esclude le conversazioni/turni `private` / `research` / `privacy_invalidated` quando `includePrivate = false` (inclusa la verifica su `AriaTools` `conversazioni_cerca`).
   - Rimozione immediata dall'indice su `delete`, `deleteAll`, `discardVersion`.
   - Verifica che nessuna query `@Query("... LIKE ...")` per la ricerca messaggi esista più in `PampaiDatabase.kt` / `MessageDao`.
2. **Ricerca `engine-search` «Dalle app»:**
   - Indicizza e trova `assist_history`, `assist_chats` + `assist_chat_turns` e `assist_imported_threads` (incluso un filo importato grande senza errori `CursorWindow`, rispettando la guardia SQL di `.19`!).
   - Rimozione immediata su `deleteEntry`, `deleteApp`, `clearAll` / «Dimentica l'app».
   - UI `FromAppsRoute`: ricerca attiva trova le voci/chat di «Dalle app» e a ricerca vuota tutte le card e i `testTag` esistenti sono intatti.
3. **`FluidDrawer` (PA-11) & Perla (`FluidAriaMark`, PA-07, `FluidAriaWarmUp`):**
   - `PampaiRoot` / `AriaDrawer` usa `FluidDrawer` anche in configurazione tablet larga (`w1280dp-h800dp`): parte chiuso, si apre dal bottone menu, mostra `FluidSidebarSection`/`FluidSidebarRow`, si chiude senza lasciare un pannello fisso permanente.
   - `FluidAriaMark` nella pagina vuota (`Large`) e in `AnswerHeader` (`Small`, `announce = false`), verificando al più 1 Perla animata.
   - `DataStartupWiringTest` + `StartupScreenTest` verdi con `FluidAriaWarmUp` e `PampaiSearchIndex` lazy.
   - Verifica risorse adaptive PA-07 (Perla in `main`, Perla + badge `prova` in `diProva`, `fluid_aria_mark_mono` sul tile).

---

## 5. Consegna attesa dall'implementatore
- Lavorare nel worktree `/home/builder/worktrees/pampai-f12-6a` su ramo `f12/6a-aria-drawer-search` (rimuovendo prima il vecchio worktree chiuso `/home/builder/worktrees/pampai-f12-2a`).
- Eseguire via `gradle-slots` la suite completa `--rerun` sui 3 moduli (`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun --max-workers=2`) dopo aver cancellato le 3 cartelle `build/test-results/testDebugUnitTest`, con 0 falliti, 0 errori, 0 saltati e tutti gli XML freschi.
- Scrivere il rapporto `docs/piano-4.0/F6a-report.md` (scelte tecniche, file toccati, architettura `engine-search` senza Compose in `core-assistant`, risorse PA-07, conteggi test e punti d'attenzione per i critici).
- Committare sul ramo `f12/6a-aria-drawer-search` e fare `git push -u origin f12/6a-aria-drawer-search` (MAI su `main`).
