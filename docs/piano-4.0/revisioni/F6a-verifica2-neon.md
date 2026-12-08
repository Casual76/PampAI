# Verbale di Verifica Indipendente — PampAI `F12.pampai.6a` (Giro 2)

- **Critico:** Critico Indipendente 2 (Gemini 4 Neon xhigh)
- **Worktree:** `D:\t3-worktrees\pampai\f12-6a`
- **Commit verificato:** `c2a5f47021eedc83d530581a55c48ec02a4abce6`
  - Correzioni Giro 2: `cabc3c9..c2a5f47` (17 file: 15 file codice/test + 2 verbali Giro 1, +908/−116)
  - Delta complessivo: `87d6954..c2a5f47` (50 file, +4218/−492)
- **Modalità di verifica:** sola lettura su sorgenti, test, risorse, schemi e sorgenti dell'engine pinnato (**Gradle NV · dispositivo NV**; nessun accesso a `local.properties` o segreti)
- **Verdetto:** **SI UNISCE** (**0 rilievi BLOCCANTI**, 4 note **NON BLOCCANTI** residue)

---

## 1. Controlli meccanici e immutabilità

| Controllo | Esito | Evidenza |
|---|---|---|
| `git rev-parse HEAD` | **OK** | `c2a5f47021eedc83d530581a55c48ec02a4abce6` |
| `git status --short` (prima del verbale) | **OK** | Worktree pulito |
| `git diff --check 87d6954..c2a5f47` | **OK** | Exit 0, nessun errore di spazi o fine riga |
| `engine/` HEAD e stato | **OK** | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`, `git -C engine status --short` vuoto, assente dal diff |
| File immutabili (`engine.properties`, `settings.gradle`, `docs/piano-4.0/piano.md`, `core-assistant/schemas/7.json..14.json`) | **OK** | `git diff --name-only 87d6954..c2a5f47` vuoto su tutti i percorsi |
| Permessi in `AndroidManifest.xml` | **OK** | Zero nuovi permessi; unica riga modificata sull'intero delta resta `android:icon="@drawable/fluid_aria_mark_mono"` su `PampaiTileService` |
| ZERO Compose / `engine-ui` / `engine-search` / `engine-ai-ui` in `:core-assistant` | **OK** | `core-assistant/build.gradle` invariato; scansione import in `core-assistant/src/main/**/*.kt`: solo `fluidengine.ai.*` e `fluidengine.foundation.FluidUntrusted`, zero `androidx.compose` / `fluid.ui` / `fluid.search` / `fluid.aiui` |
| Tutti i nuovi `@Test` < 50 caratteri | **OK** | 42 nuovi `@Test` complessivi (10 aggiunti in `c2a5f47`), massimo 40 caratteri (`fts4ClearsRecentsOnForgetClearAndRebuild`); 0 test ≥ 50 |
| Regole token/forme/moto del design system sul diff `cabc3c9..c2a5f47` | **OK** | Zero occorrenze nuove di `RoundedCornerShape`, `Color(0x…)`, `.sp`, `spring(`, `tween(`, `keyframes(` |

---

## 2. Verifica puntuale di chiusura (B1–B4 e NB del Giro 1)

### Bloccanti del Giro 1: **tutti e 4 CHIUSI**

| ID | Oggetto | Esito | Evidenza nei sorgenti (`c2a5f47`) |
|---|---|---|---|
| **B1 / NB-4** | TalkBack sotto modali aperti dal cassetto (`fluidGlassModalObscured`) | **CHIUSO** | `PampaiRoot.kt:293`: `Box(Modifier.fillMaxSize().fluidGlassModalObscured().glassBackdropSource(drawerBackdrop))` dentro `CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost)`. Verificato con prova UI reale `AriaDrawerTabletTest.modalOverDrawerObscuresDrawerToTalkBack` (`AriaDrawerTabletTest.kt:144-186`) su `FluidAlert` + `FluidGlassModalHost` controllando `SemanticsProperties.HideFromAccessibility` prima e durante il modale, più asserzione aggiornata in `rootComposesDrawerBetweenNavAndModals` (`:199`). |
| **B2** | Starvation su chat lunghe col titolo corrispondente + falso duplicato title+body | **CHIUSO** | `offset: Int = 0` aggiunto in `PampaiSearchRequest` (`PampaiSearch.kt:90`), propagato in `FluidSearchBackend.search` (`FluidPampaiSearch.kt:101`, `offset.coerceAtLeast(0)`, `MaxLimit = 500` allineato a `MaxRequest = 500`) e `InMemorySearchBackend.search` (`InMemorySearchBackend.kt:102`, `.drop(request.offset.coerceAtLeast(0))`). In `PampaiSearchIndex.conversationsQuery` (`:436-508`): ciclo paginato `while (out.size < limit && offset < MaxScanDocs)` con uscita sicura su `matches.isEmpty()` e `matches.size < pageSize`, avanzamento `offset += matches.size` e `pageSize = MaxRequest`; `seenConversations` + `titleOnlySlot` impediscono falsi duplicati ed eseguono l'upgrade sul posto quando un match nel corpo arriva dopo un match solo-titolo (esercitato esplicitamente da `InMemorySearchBackend` a parità di punteggio). Anche `fromAppsQuery` (`:599-629`) è ora paginato con `offset`. Verificato su entrambi i backend da `PampaiSearchIndexTest.titleMatchLongChatDoesNotStarveOthers` (`:331`), `titleAndBodyMatchEmitsNoExtraTitleHit` (`:345`) e `FluidSearchEngineTest.fts4LongTitleChatDoesNotStarveOthers` (`:202`). |
| **B3** | Turni locali «Continua in PampAI» tagliati su fili importati lunghi (> 64 turni / > 32 KB) | **CHIUSO** | `AssistChatDao.localTurnExcerpts` (`AssistChats.kt:258-263`) filtra in SQL `WHERE chatId = :chatId AND origin != :excludedOrigin ORDER BY seq DESC, id DESC LIMIT :limit` con `substr(question/answer, 1, :chars)` (rispetta `CursorWindow`). `PampaiSearchIndex.assistChatDoc` (`:550-571`) riserva `ImportLocalChars = BodyChars / 2` (16.000 caratteri) ai turni locali più recenti e assegna il budget residuo (`snapshotBudget`, pieno a 32.000 se non ci sono turni locali) alla fotografia. La guardia `.19` su `assist_imported_threads` (`AssistImportedThreads.kt` invariato, `excerptByChatId` con `substr(turnsJson, 1, :chars)`, `AssistChatImportEndToEndTest.largeThreadOver2MbReopensAndRetries`) è intatta. Verificato da `PampaiSearchIndexTest.hugeImportKeepsLocalFollowUpTurns` (`:372`) e `FluidSearchEngineTest.fts4HugeImportFindsLocalContinuation` (`:257`, JSON > 2,5 MiB + 70 turni `app` + turno locale `pampai`). |
| **B4 / NB-5** | Leak privacy in `meta['recents']` di `FluidSearchIndex` | **CHIUSO** | `PampaiSearchBackend.clearRecents()` (`PampaiSearch.kt:129`) implementato in `FluidSearchBackend` (`FluidPampaiSearch.kt:76` → `index.clearRecents()`) e tracciato in `InMemorySearchBackend` (`:20, 24, 42-44`). Invocato in `PampaiSearchIndex` dentro `Op.ClearConversations` (`:252`), `Op.RemoveAssistApp` (`:263`, copre «Dimentica l'app» e «Togli la cronologia»), `Op.ClearAssist` (`:267`, copre «Svuota tutto») e `rebuild()` (`:316`, copre «Ricomincia» e ogni ricostruzione). Verificato su FTS4 reale da `FluidSearchEngineTest.fts4ClearsRecentsOnForgetClearAndRebuild` (`:224-254`). (Vedi R1 per un dettaglio residuo in memoria lato `engine-search`.) |

### Non bloccanti del Giro 1 chiusi in `c2a5f47`

| ID | Oggetto | Esito | Evidenza nei sorgenti (`c2a5f47`) |
|---|---|---|---|
| **NB-1 / NB1** | Worker resiliente a `CancellationException` locale | **CHIUSO** | `currentCoroutineContext().ensureActive()` applicato in `afterCommit` (`PampaiSearchIndex.kt:172-173`), nel loop worker (`:213-215`) e in `sync()` (`:298-300`), con log conforme a SEC-35 (solo `simpleName`). Verificato da `PampaiSearchIndexTest.workerSurvivesLocalCancellation` (`:423-449`). |
| **NB-2** | `dirty` separato per `PampaiSearchCorpus` | **CHIUSO** | `dirty: MutableSet<PampaiSearchCorpus> = ConcurrentHashMap.newKeySet()` (`PampaiSearchIndex.kt:64`), `markDirty(op)` + `Op.corpus` esaustivo (`:184-196`), `dirty.remove(corpus)` per corpus in `sync()` (`:291`), preservando il doppio controllo Dekker su `started`. |
| **NB-3** | `HistoryViewModel` senza `runCatching` che ingoia `CancellationException` | **CHIUSO** | `HistoryViewModel.kt:70-76` (`init` ricerca) e `:97-103` (`openHit`) usano `try / catch (e: CancellationException) { throw e } / catch (ignored: Exception)`. |
| **NB2** | `currentMarker()` legato all'archivio attivo | **CHIUSO** | `Marker = "pampai-room-sync-2"` (`:643`), `currentMarker()` (`:286`) include `db().openHelper.databaseName ?: "memory"` (intercetta `FreshStart` che cambia nome file archivio). Invocato solo in `sync()` (`:289`) e `Op.ClearConversations` (`:253`), quindi esclusivamente dentro il worker dopo `awaitReady()`: sicurezza su avvio pigro PA-22 intatta. |
| **NB3 / NB-9** | `FluidAriaWarmUp()` incondizionato dentro `PampaiTheme` | **CHIUSO** | `MainActivity.kt:147`: invocato dentro `PampaiTheme` prima del ramo `StartupScreen.Ready`, coprendo sia avvio a freddo sia avvio a caldo (idempotente via `remember(view, lens)`, zero accesso al DB). `AriaIdentityResourcesTest.startupPageWarmsUpThePerla` (`:78-86`) aggiornato. |
| **NB4** | Singolo call-site `DrawerWorkspace` + `hiltViewModel()` pigro | **CHIUSO** | `AriaDrawer.kt:104-145`: `val viewModel: HistoryViewModel? = if (enabled || onScreen) hiltViewModel() else null` resta pigro quando `!enabled && !onScreen` (es. onboarding), con un solo call-site `DrawerWorkspace` (`:126`) così `FluidDrawer` e il suo `LazyListState` non si distruggono navigando fuori dalla Home. |
| **NB5 + NB7** | Gestione `searchFailed` in `FromAppsRoute` + test su tutti e 3 gli stati | **CHIUSO** | `FromAppsRoute.kt:150-155, 203, 297`: espone `searchFailed = search.failure != null`, blocca `searchHits` quando `search.failure != null` e mostra `"Impossibile cercare adesso"` con priorità su «Cerco…» e «Nessun risultato». `FromAppsSearchUiTest.searchSaysPendingAndNoResults` (`:114-136`) verifica in sequenza tutti e 3 gli stati. |
| **NB6** | `YieldsToScroll`, `WHERE ready = 1`, protezione titolo privato di default | **CHIUSO** | 1) `AriaDrawer.kt:415`: `grip = FluidPressGrip.YieldsToScroll` sul tasto `…` (parametro verificato in `FluidInteractions.kt:152`). 2) `AssistChats.kt:236, 240` (`WHERE ready = 1` su `chatIds()` e `count()`, unico chiamante `PampaiSearchIndex`), più guardie `ready` in `rebuild` (`:334`), `reindexAssistChat` (`:534`) e `fromAppsQuery` (`:619`), coperto da `stagingUnreadyAssistChatNotIndexed` (`PampaiSearchIndexTest.kt:407`). 3) `hasPrivateDefaultTitle` (`PampaiSearchIndex.kt:399-408`) azzera `Title` sui turni pubblici nel doc indicizzato (`:424`), rinfresca la conversazione se il primo turno diventa privato (`:383-386`) e applica redazione `RedactedTitle = "Conversazione"` + filtro solo-titolo al ricontrollo su Room con `includePrivate = false` (`:470-479`), preservando la ricerca completa nel cassetto (`includePrivate = true`); coperto da `mixedPrivateTitleHiddenFromToolSearch` (`PampaiSearchIndexTest.kt:357`). |

---

## 3. Controllo regressioni e verifiche statiche di compilazione

Controllati staticamente tutti i 15 file modificati in `cabc3c9..c2a5f47`:
- **Firme e visibilità engine:** verificati `FluidPressGrip.YieldsToScroll` (`FluidButtonGesture.kt:101`, `FluidInteractions.kt:152`), `FluidSearchIndex.clearRecents/addRecent/recents` (`FluidSearchIndex.kt:683-696`), `FluidSearchQuery.MaxLimit == 500` e `offset` (`FluidSearchModel.kt:171, 197`), `FluidGlassModalHost` / `fluidGlassModalObscured` / `hideFromAccessibility()` (`FluidGlassModalHost.kt:421-425`), `SemanticsProperties.HideFromAccessibility` (Compose BOM `2026.03.00`, Compose UI 1.10+), `FluidAriaWarmUp()` (`FluidAriaMark.kt:344`).
- **Binding Room:** `AssistChatDao.localTurnExcerpts` (`:chars`, `:chatId`, `:excludedOrigin`, `:limit` → `AssistChatTurnExcerpt(origin, question, answer)`) e `chatIds()`/`count()` coerenti con `AssistChatEntity` e `AssistChatTurnEntity`.
- **Compatibilità chiamanti:** tutti i chiamanti di `PampaiSearchRequest` usano argomenti nominali; `searchFailed` in `FromAppsScreen` ha valore di default `false` (nessuna rottura negli altri test UI di `assist`).
- **Invarianti `conversationsQuery`:** `out.size <= limit` sempre garantito; `titleOnlySlot` indicizza solo posizioni valide di `out` (lista append-only/replace-in-place); nessun ciclo infinito (`matches.isEmpty()`, `matches.size < pageSize`, `offset < MaxScanDocs` con incremento positivo); nessuna duplicazione title+body.
- **Nessuna regressione bloccante introdotta da `c2a5f47`.**

---

## 4. Note residue NON BLOCCANTI (per `.6b` / prossimo aggiornamento engine)

1. **R1 · Cache in RAM `FluidSearchState.recents` mentre `FromAppsRoute` resta composta:** `FluidSearchIndex.clearRecents()` azzera subito `meta['recents']` su disco e incrementa `generation`, ma `rememberFluidSearchState` in `engine-search` (`engine/engine-search/.../FluidSearchUi.kt:439-444`) chiama `state.refreshRecents()` una sola volta in `LaunchedEffect(state)` (non sui cambi di `generation`) e `refreshRecents()` è `internal` all'engine. Se la persona svuota o toglie un'app e riapre subito il campo di ricerca **senza uscire da `FromAppsRoute`**, `state.recents` in memoria può mostrare ancora la lista precedente finché non si esce dalla pagina (su disco e al rientro sono già vuote). Da chiudere in `engine-search` aggiornando `recents` al cambio di `generation`.
2. **R2 · Micro-ottimizzazione in `conversationsQuery` (`PampaiSearchIndex.kt:463`):** il fast-skip controlla `out.size >= limit`, ma quando `out.size < limit` un messaggio duplicato solo-titolo di una conversazione già accettata in `seenConversations` esegue comunque `db().messages().get(messageId)` prima di essere scartato a riga 488. Anticipare `if (!match.bodyMatched && conversationId in seenConversations) continue` subito dopo riga 462 eviterebbe questi lookup PK su chat molto lunghe.
3. **R3 · `FromAppsRoute.kt:155` durante il debounce di retry (60 ms):** `searchFailed = search.failure != null` può mostrare per ~60 ms l'errore della query precedente mentre una nuova query è in corso; allinearlo a `FluidSearchUi.kt:538` (`search.failure != null && !search.searching && searchResults.query == search.query`) mostrerebbe «Cerco…» durante il retry.
4. **R4 · Portabilità Windows CRLF in `AriaIdentityResourcesTest.kt:83` (preesistente da `cabc3c9`):** `activity.indexOf("StartupPage(\n")` funziona su checkout Linux LF (`i/lf`, VM di validazione), ma restituisce `-1` su checkout Windows CRLF (`w/crlf`); usare `"StartupPage("` (occorrenza unica nel file) o normalizzare `\r\n`.

*(Restano invariate le verifiche **Gradle NV · dispositivo NV**: riesecuzione `--rerun` sulla VM di validazione e verifica sul dispositivo di Perla/monochrome, gesto/scrim cassetto, TalkBack e tempi di ricostruzione su archivio grande.)*

---

## 5. Verdetto finale

**SI UNISCE.**

Tutti e 4 i rilievi **BLOCCANTI** del Giro 1 (**B1–B4**) e i rilievi **NON BLOCCANTI** mirati (**NB-1/NB1, NB-2, NB-3, NB2, NB3/NB-9, NB4, NB5+NB7, NB6**) sono stati chiusi in modo pulito, coerente e coperto da test dedicati nei sorgenti reali al commit `c2a5f47021eedc83d530581a55c48ec02a4abce6`, senza introdurre regressioni né violare i vincoli di immutabilità, isolamento Compose di `:core-assistant`, avvio pigro PA-22 e guardia `CursorWindow` di `.19`.
