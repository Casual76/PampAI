# F12.pampai.6a · Verifica 1 · critico indipendente #1 (Opus 5.5 high)

- **Ramo:** `f12/6a-aria-drawer-search` · **HEAD verificato:** `cabc3c92bb0e412022f600b5ffe78984d3224516`
- **Delta esaminato:** `git diff 87d6954..cabc3c9` (48 file, +3419/−485)
- **Metodo:** lettura statica del delta e dei sorgenti che lo circondano:
  - `DataStartup`, `PampaiApplication`, `MainActivity`, `ConversationsRepository`, i DAO, `AssistChatStore`, `AssistHistoryStore`, `PampaiAssistChatImporter`, `AriaTools`;
  - dell'engine pinnato: `engine-search` (`FluidSearchIndex`, `FluidSearchUi`), `engine-ui` (`FluidDrawer`, `FluidGlassModalHost`, `FluidTextField`, `GlassMaterial`), `engine-ai-ui` (`FluidAriaMark`, `FluidAriaWarmUp`, risorse `fluid_aria_*`);
  - il brief, il rapporto, `docs/aria-adaptive-layout.md` e `fluid-engine/references/regole.md`.
- **Gradle NV · dispositivo NV.** Non ho lanciato build, test né dispositivi. I conteggi del rapporto (1328 test, 0 falliti) non li ho verificati io.
  Non ho aperto `local.properties` né alcun segreto.

## Verdetto: **SI UNISCE**

**Nessun rilievo bloccante.** L'architettura regge sui punti che contano:
- **Room resta la verità.** Ogni risultato viene ricontrollato su Room, quindi l'indice non mostra mai una conversazione cancellata, temporanea o diventata privata.
- **Le scritture sono ordinate.** Ogni cancellazione entra nella coda dopo il commit di Room, e ogni indicizzazione rilegge Room. Per questo vince sempre Room, in qualunque ordine.
- **L'avvio è pigro e corretto.** Nessun percorso tocca Room prima di `DataStartup.usable`.
- **La guardia `CursorWindow` è rispettata.** Si leggono solo pezzi tagliati con `substr`.

Ho 12 rilievi non bloccanti. Consiglio di chiudere **NB-1** (una cancellazione che blocca la coda per sempre) in questo giro di correzione, perché costa due righe. Gli altri possono andare in `.6b`/`.6c` o nel registro.

---

## 1. Controlli meccanici e immutabilità: **tutti OK**

| Controllo | Esito |
|---|---|
| `git rev-parse HEAD` | `cabc3c92bb0e412022f600b5ffe78984d3224516` ✔ |
| `git diff --check 87d6954..cabc3c9` | pulito (exit 0) ✔ |
| `engine/` | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`, `git status` pulito, assente dal diff ✔ |
| `engine.properties`, `settings.gradle`, `docs/piano-4.0/piano.md`, schemi `*.json` | assenti dal diff (nessun `15.json`, Room resta v14) ✔ |
| `AndroidManifest.xml` | cambia solo `android:icon` del tile (`@drawable/fluid_aria_mark_mono`), zero permessi nuovi ✔ |
| Compose in `:core-assistant` | nessun `androidx.compose` in `src/main`. L'unica occorrenza in `build.gradle` è un commento. `engine-search` sta solo in `feature-assistant/build.gradle` ✔ |
| Nomi `@Test` nuovi | il più lungo è `rootComposesDrawerBetweenNavAndModals` (37 caratteri), tutti < 50 ✔ |
| `LIKE` sui messaggi | `MessageDao.search` è stato tolto. In `PampaiDatabase.kt` `LIKE` compare solo in un KDoc (`:269`), mai in una stringa SQL. Nessun chiamante residuo ✔ |
| `minSdk` | 29: basta `mipmap-anydpi-v26`, non servono PNG di ripiego ✔ |

## 2. Specifica e rapporto: **conformi**

Il rapporto descrive il codice con fedeltà, con due scelte motivate in più rispetto al brief:
- **Due indici separati:** `pampai-conversations` e `pampai-from-apps`.
- **«Dalle app» usa le stesse card.** Riconosce i risultati fra quelle lette da Room invece di usare `FluidSearchResultRow`. Il brief lo consentiva («o filtraggio pulito delle card»), e così la Promessa 6 vale per costruzione.

**Il contratto `PampaiSearchEngine`** contiene tutte le operazioni del brief, più `searchFromApps`, `indexMessage`, `removeMessages` e `flush`. Il repository costruito a mano ricade su `PampaiSearchIndex.inMemory`, in puro Kotlin.

**I quattro punti d'attenzione del rapporto (§4)** sono onesti e coincidono con quello che ho trovato. Ne riprendo due in NB-2 e NB-12.

## 3. Analisi critica

### 3.1 `PampaiSearchIndex` / `FluidPampaiSearch`: verificato

**La coda a lavoratore unico** (`PampaiSearchIndex.kt:157-223`) si comporta come descritto:
- `Channel.UNLIMITED`: `trySend` non sospende e non fallisce mai, perché il canale non viene mai chiuso.
- `ensureStarted` è serializzato da `startLock`.
- Ho controllato a mano la corsa fra «scrittura prima dell'avvio» e avvio (`:158-162` contro `:191-192`). `dirty.set(true)` avviene sempre prima di `started.set(true)`, e quindi prima che `Sync` legga `dirty`. Nessuna scrittura va persa senza che segua una ricostruzione.

**`withTransaction { }` dopo il commit** (`:167-179`):
- La transazione vuota gira in una coroutine separata (`scope.launch`) e aspetta solo il lock di scrittura.
- Chi scrive non aspetta mai l'indice, quindi non c'è stallo.
- Solo `inQueue` fa `join()` dei job in attesa (`:211`). Ho cercato i chiamanti di `search`, `flush`, `syncAll` e `backend`: nessuno gira dentro una transazione di Room (`AriaTools.kt:221`, `HistoryViewModel.kt:69`, `FromAppsViewModel.kt:93`, `PampaiApplication.kt:110`).
- Rischio di rientro: nessuno.

**Coerenza Room ↔ FTS4.**
- **Tutte le scritture di messaggi, run e titoli passano dal repository.** Il `grep` su `messages()/runs()/conversations()` e sui DAO non trova altri scrittori. `outcome` nasce solo con `insert`, non esistono `UPDATE runs SET outcome`. `temporary` non cambia mai dopo la creazione.
- **`complete`, `rename`, `addRun`/`addFailedRun` (privati), `startTurn`:** reindicizzano. `addRun` aggiorna la risposta e la sua domanda.
- **`delete`, `deleteAll`, `deleteTemporary` (via `delete`), `discardVersion`:** la rimozione entra in coda dopo il commit.
- **«Dalle app»:**
  - `assist_chats` si cancella solo da `removeChat`, che serve anche le revoche e «Svuota tutto».
  - `assist_history` si scrive solo con `record`/`upsert`.
  - Il filo importato si indicizza dopo `runImportWrite`.
- **«Ricomincia» / recupero.** `replaceArchive` si applica solo a un avvio `Failed`, quindi la coda non è ancora partita (`awaitReady`). Il primo `Sync` trova il conto di Room diverso da quello dell'indice e ricostruisce. Lo stesso vale per una copia di sicurezza ripristinata.
- **La sincronizzazione converge.** `countSearchable` (`PampaiDatabase.kt:271-275`) è esattamente il filtro di `searchable()` sulle conversazioni non temporanee. Il conto di «Dalle app» è un documento per riga. Quindi non c'è una ricostruzione a ogni avvio.

**Avvio pigro.**
- `PampaiApplication` tiene `dagger.Lazy` e chiama `syncAll()` solo dopo `state.first { usable }`.
- `PampaiSearchModule` prende `Lazy<PampaiDatabase>` e `DataStartup`. `FluidPampaiSearchBackends` prende solo `Context`.
- `PampaiRoot`, e quindi `HistoryViewModel` e «Dalle app», si compone solo con `StartupScreen.Ready`.
- `DataStartupWiringTest.searchStaysLazyUntilDataStartup` lo blocca per riflessione.

**Thread-safety.**
- `FluidSearchIndex` serializza tutto con un proprio `Mutex` e un proprio dispatcher (`FluidSearchIndex.kt:90-97`).
- `FluidPampaiSearchBackends` è `@Singleton`, con apertura protetta da `Mutex`. Esiste quindi un solo `FluidSearchIndex` per corpus e per processo, mai chiuso.
- `rememberFluidSearchState` e il lavoratore lo condividono senza rischi.
- PampAI non dichiara `android:process`, quindi non esistono due processi sullo stesso file FTS.

**Privacy.**
- **Temporanee:** non entrano mai nell'indice e vengono escluse al ricontrollo.
- **`includePrivate = false`:** filtra nell'indice prima del limite e poi ricontrolla su Room. È più severo del vecchio `LIKE`, perché nasconde anche la domanda.
- **`toString`:** nessun testo, conforme a SEC-35.
- **Vocabolario:** le forme a `n = 0` vengono rimosse a ogni scrittura (`FluidSearchIndex.kt:276`), quindi i suggerimenti di completamento non riportano parole di voci cancellate.

**Guardia `CursorWindow`.**
- `excerptByChatId` usa `substr(turnsJson, 1, 32768)`.
- `turnExcerpts` usa `substr` su domanda e risposta, con `LIMIT 64`.
- `importTexts` legge in modo tollerante un pezzo tagliato. L'ho controllato sugli escape `\uXXXX` troncati e sulle virgolette protette: un `"text"` dentro un valore è sempre preceduto da `\`, quindi non dà falsi positivi.

### 3.2 `FluidDrawer` (PA-11), `AriaDrawer`, `PampaiRoot`: verificato

**Ordine e struttura.**
- L'ordine alla radice è `FluidNavHost` → `AriaDrawer`/`FluidDrawer` → `FluidGlassModalHost` → `FluidNotificationHost`.
- `fluidDrawerObscured(drawerState)` sta sul contenitore delle pagine (`PampaiRoot.kt:202`).
- Il cassetto rifrange `chatBackdrops.chrome` ed è registrato in `drawerBackdrop` dal suo contenitore (`:292`). Non campiona se stesso.

**Back e chiusura.**
- Il `FluidPredictiveBackHandler` esiste solo da aperto, quindi è sempre l'ultimo registrato e ha la precedenza.
- `LaunchedEffect(currentRoute)` (`:165`) chiude il cassetto quando un'altra rotta arriva sopra.
- Lo stato è `rememberSaveable` e sopravvive alla rotazione.
- `HomeDrawerActions` viene ri-registrata dalla `Home` e rimossa solo dalla sua proprietaria (`registerDrawer`).

**Larghezza.** 360 dp, con il tetto dell'85% dell'engine, anche a `w1280dp-h800dp`.

**`HistoryViewModel`.**
- Il debounce è di 200 ms, da 2 lettere.
- `results.query == asked` evita di mostrare risultati vecchi.
- `openHit` attiva il ramo (`activateMessage`) prima di aprire.

**Regole fluid-engine.** Nessun `RoundedCornerShape`, nessun `Color(0x…)`, nessuno `sp`/`tween`/`spring` aggiunti. Colori e tipografia vengono da `MaterialTheme`.

### 3.3 Perla PA-07, `FluidAriaWarmUp`, `FluidAriaMark`: verificato

**Launcher `main`:** usa le tre risorse di `engine-ai-ui`.

**Launcher `diProva`:**
- Fondo a strisce, poi `layer-list` (Perla + segno), più un nuovo `monochrome` (sagoma + segno).
- Il triangolo occupa x 47–61, y 23–35: resta nella zona sicura e non tocca le due gocce (grande in (46, 62) r 21, piccola in (72, 36) r 7).

**Tile e notifiche.**
- Il tile usa `fluid_aria_mark_mono`.
- `ic_tile_aria` e `ic_stat_aria` hanno le stesse due gocce, in bianco.

**Risorse e R8.** Le risorse sono riferite da manifest, XML e `R`, quindi `shrinkResources` le mantiene. Non c'è riflessione da proteggere con R8.

**Perla nella chat.**
- Nella pagina vuota è `Large`, animata, con `announce = false`: sotto c'è già il titolo «Aria».
- In `AnswerHeader` è `Small`, animata solo con `live.isBusy`, con `announce = false`.
- Non compare nei messaggi chiusi né nel composer, e le due Perle non convivono mai.
- In più l'engine fa muovere solo l'ultima arrivata (`FluidAriaMark.kt:184`).

## 4. Rilievi

### Bloccanti

Nessuno.

### Non bloccanti

1. **NB-1 · Il lavoratore della coda muore su una `CancellationException` estranea** (`PampaiSearchIndex.kt:197-198`; schema analogo in `sync`, `:272-273`).
   - **Il problema.** Il ciclo `for (op in ops)` rilancia qualunque `CancellationException`, anche se il suo scope è vivo. Così il ciclo esce per sempre.
   - **L'effetto.** `started` resta `true` e nessuno riavvia il lavoratore. Ogni `inQueue` successivo resta fermo per sempre su `done.await()`. In pratica `conversazioni_cerca` blocca il turno di Aria, il cassetto non trova più nulla e «Dalle app» non mostra più il campo.
   - **Quanto è probabile.** Oggi l'innesco è teorico: l'indice non viene mai chiuso, non ci sono `withTimeout` e Room non annulla. Ma un indice chiuso, per esempio, produce proprio un annullo («The task was rejected», `FluidSearchIndex.kt:91-95`).
   - **Correzione attesa.** Nel ciclo e in `sync`, scrivere `catch (e: CancellationException) { currentCoroutineContext().ensureActive(); note(…) }`, come fa già `DataStartup.runSteps`. Facoltativo: un test con un backend che lancia `CancellationException` una volta.
2. **NB-2 · `dirty` è unico per entrambi gli indici** (`:159-162`, `:263-270`).
   - **Il problema.** Una qualunque scrittura arrivata prima dell'avvio della coda, anche solo una voce di «Dalle app», fa ricostruire da capo anche l'indice di tutte le conversazioni.
   - **L'impatto.** La finestra è breve (`syncAll` parte subito dopo `usable` in ogni processo), ma su archivi grandi è lavoro sprecato e le ricerche restano in coda dietro la ricostruzione.
   - **Correzione attesa.** Un flag `dirty` per ciascun `PampaiSearchCorpus`.
3. **NB-3 · `HistoryViewModel.kt:69` ingoia la `CancellationException`** con `runCatching` dentro `collectLatest`.
   - **L'effetto.** Quando una nuova domanda annulla la precedente, viene scritto `HistorySearch(vecchiaQuery, emptyList())`. Oggi è innocuo grazie al controllo `results.query == asked`, ma nasconde anche gli errori veri.
   - **Correzione attesa.** Un `try`/`catch (e: Exception)` che rilanci la `CancellationException`.
4. **NB-4 · Accessibilità: il cassetto sta fuori da `fluidGlassModalObscured()`** (`PampaiRoot.kt:292`).
   - **Prima.** Il cassetto stava dentro la scatola nascosta della radice.
   - **Ora.** Con «Eliminare la conversazione?», «Rinomina» o il menu di una riga aperti sopra il cassetto, le righe del cassetto restano nell'albero dell'accessibilità. L'engine stesso dice che ciò che sta fuori va coperto a mano (`menu-modali.md:188`).
   - **Correzione attesa.** `Box(Modifier.fillMaxSize().fluidGlassModalObscured().glassBackdropSource(drawerBackdrop))`. Da verificare con TalkBack sul telefono (NV).
5. **NB-5 · Le ricerche recenti di «Dalle app» sopravvivono a «Svuota tutto» e «Dimentica l'app»** (`FromAppsRoute.kt:147`).
   - **Il problema.** `state.spec(...)` salva la domanda all'invio (`FluidSearchUi.kt:403`, `saveRecent`) nel `meta` del file FTS. `deleteAll()` dell'engine toglie solo i `cursor:%`, e `ClearAssist`, `removeAssistApp` e `removeChat` non toccano le recenti.
   - **L'effetto.** Le domande della persona sulle app dimenticate restano su disco e riappaiono come suggerimenti.
   - **Correzione attesa.** Chiamare `FluidSearchIndex.clearRecents()` sulle due azioni, per esempio con un metodo `clearRecentQueries()` in `PampaiSearchEngine`. In alternativa, non salvare le recenti.
6. **NB-6 · Il frammento mostrato viene dall'indice, non da Room** (`PampaiSearchIndex.kt:408`).
   - **Il problema.** Il ricontrollo su Room verifica esistenza, privacy e stato, ma non il contenuto. Il frammento arriva anche al modello tramite `conversazioni_cerca` (`AriaTools.kt:228`).
   - **Perché oggi è corretto.** Il corpo di un messaggio `DONE` non cambia più dopo. Ma questa è un'ipotesi da documentare.
   - **Correzione attesa.** In alternativa, ricavare il frammento da `message.text`, che è già caricato.
7. **NB-7 · L'euristica del conto non ripara mai un attributo `private` vecchio.**
   - **Lo scenario.** Il processo viene ucciso fra il commit di `addRun(private)` e la riscrittura nell'indice.
   - **Perché la privacy tiene.** Il ricontrollo su Room esclude comunque il messaggio.
   - **Il costo.** Quel documento consuma posti dell'overfetch finché un'altra causa non fa ricostruire l'indice.
   - **Correzione attesa.** Un segno più fine, per esempio `max(runs.id)` o `max(messages.id)` salvato insieme al marker.
8. **NB-8 · Lacune nelle prove.**
   - **Cassetto.** `AriaDrawerTabletTest` prova `DrawerWorkspace`, non il cablaggio vero di `PampaiRoot`: registrazione di `HomeDrawerActions`, `enabled`, chiusura al cambio di rotta, ☰ → `ChatViewModel.open`.
   - **Prove sul sorgente.** `rootComposesDrawerBetweenNavAndModals` e `startupPageWarmsUpThePerla` leggono i file `.kt` e sono fragili rispetto alla formattazione.
   - **Coda.** Nessuna prova copre la resistenza del lavoratore (NB-1).
   - **Proposta.** Una prova Robolectric al livello di `PampaiRoot` in `.6b`.
9. **NB-9 · `FluidAriaWarmUp` gira solo nel ramo della pagina d'avvio** (`MainActivity.kt:160`).
   - **Il limite.** In un avvio a caldo, con `DataStartup` già `Ready` al primo fotogramma, non viene mai chiamato.
   - **Perché è accettabile.** L'engine lo considera ammesso: la Perla compila il programma nel suo primo fotogramma (`FluidAriaMark.kt:338-341`). Va solo annotato, perché è il caso più frequente.
10. **NB-10 · Il testo cancellato resta su disco.**
    - **Il limite.** Le righe cancellate da FTS4 e dalle tabelle restano nei segmenti e nelle pagine libere finché non avviene un merge o un vacuum (non c'è `secure_delete`).
    - **Il contesto.** Room ha la stessa postura e non è cifrato. Il rapporto (§4.3) lo dichiara.
    - **Proposta.** Da valutare con `engine-vault` o con un `optimize` dopo `deleteAll`/`deleteApp`.
11. **NB-11 · La prima ricostruzione dopo l'aggiornamento blocca la coda.**
    - **L'effetto.** Il primo `conversazioni_cerca` aspetta la fine della ricostruzione completa, senza timeout lato strumento.
    - **Proposta.** Un tetto di tempo nello strumento («l'indice si sta preparando»), oppure ricerche che girano con un indice parziale durante la prima costruzione.
12. **NB-12 · Il campo di ricerca del cassetto non rifrange niente.**
    - **Il comportamento.** `FluidTextField` (`glass = true` di serie) nel cassetto risolve il fondale tramite `LocalGlassBackdrop`. Alla radice, fuori da `ProvideFluidChrome`, non c'è un provider, quindi ottiene il fondale vuoto. Non c'è auto-campionamento.
    - **Il contesto.** È lo stesso comportamento di prima, quando il cassetto stava in `Home`.
    - **Proposta.** Da guardare sul telefono (NV). Se si vuole che rifranga il pannello, serve un provider di `LocalFluidCanvasBackdrop` dentro `FluidDrawer`, come fanno i fogli: è un intervento sull'engine.

## 5. Cosa non ho potuto verificare

- **Suite `--rerun` sui tre moduli e XML freschi.** Gradle NV: mi affido al lotto `pampai-6a-full` riportato nel rapporto, da rifare sulla VM.
- **Sul dispositivo** (NV):
  - aspetto della Perla, della lente e dell'icona a tema Android 13+ (`monochrome` in `diProva`);
  - gesto, scrim e back predittivo del cassetto su telefono e tablet;
  - TalkBack: NB-4 e il doppio annuncio della Perla;
  - tempi della prima ricostruzione su un archivio grande.
