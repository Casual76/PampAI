# Verifica indipendente 2 (Neon) · Adozione Fluid Engine 4.0 · R38 RC (`2f13ea06`) in PampAI

> **Data:** 14/12/2026
> **Worktree:** `D:\t3-worktrees\pampai\f12-r38` (ramo `f12/r38-adozione`)
> **Commit verificato:** `HEAD` = `4d239610519363a0de19f9e2bef20230814a713b`
> **Micro-delta Giro 2:** `d1f1e20a..4d239610` (`0e1a7a7b`, `05def620`, `56e0a512`, `4d239610`)
> **Delta intero:** `c3098ae0..4d239610`
> **Sottomodulo `engine/`:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (tree `504fbdb61e2add3c141e98788df1ff5f4fe095f9`)
> **Riferimenti:** `docs/piano-4.0/revisioni/F-r38-verifica1-neon.md`, `docs/piano-4.0/F-r38-brief.md`, sorgenti R38 in `engine/`
> **Modalità:** sola lettura su codice e test · **Gradle NV · dispositivo NV**

---

## Verdetto: **PRONTO PER P-73 E COLLAUDO**

- **BLOCCANTI:** **0**
- **DA CORREGGERE:** **0** (`R-1` del Giro 1 chiuso completamente)
- **NOTE CHIUSE IN QUESTO GIRO:** **3** (`N-4`, `N-6`, `N-8`)
- **NOTE RESIDUE (non bloccanti, già note dal Giro 1):** `N-1`, `N-2`, `N-3`, `N-5`, `N-7`

Il micro-delta `d1f1e20a..4d239610` chiude in modo pulito e completo l'unico rilievo `DA CORREGGERE` del Giro 1 (`R-1` su `FreeOnlyGuard`), aggiunge due test realmente discriminanti in `FreeOnlyTest.kt`, recepisce le tre note `N-4`, `N-6`, `N-8` e non introduce alcuna regressione. A valle della verifica statica (con esito Gradle e prova sul dispositivo ancora da acquisire a cura dell'orchestratore), il ramo è pronto per il collaudo P-73 con chiave reale e sul dispositivo.

---

## 1. Controlli meccanici

| Controllo | Esito | Evidenza |
|---|---|---|
| `HEAD` esatto e working tree pulito | **OK** | Ramo `f12/r38-adozione`, `HEAD` = `4d239610519363a0de19f9e2bef20230814a713b`, `git status --short` vuoto prima della scrittura di questo verbale. |
| `git diff --check d1f1e20a..4d239610` | **OK** | Exit code `0`, output vuoto (zero spazi finali / conflitti, inclusa la pulizia `4d239610` su `F-r38-verifica1-neon.md`). |
| `git diff --check c3098ae0..4d239610` | **OK** | Exit code `0`, output vuoto sull'intero delta. |
| Sottomodulo `engine/` fermo e pulito | **OK** | `HEAD` = `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`, `HEAD^{tree}` = `504fbdb61e2add3c141e98788df1ff5f4fe095f9`, `git -C engine status --short` vuoto. |
| `engine-doctor.ps1` | **OK** | `powershell -ExecutionPolicy Bypass -File engine\tools\engine-doctor.ps1 -AppRoot D:\t3-worktrees\pampai\f12-r38` → **`Tutto a posto.`** |
| File intoccabili invariati (`c3098ae0..4d239610`) | **OK** | `git diff c3098ae0..4d239610 -- core-assistant/schemas engine.properties settings.gradle docs/piano-4.0/piano.md docs/piano-4.0/STATO.md app/src/main/AndroidManifest.xml` vuoto. |
| Lunghezza nuovi `@Test` `< 50` caratteri | **OK** | `dataPolicyChangeWithDormantFallbackStaysDenied` = **46** car.; `clearedFallbackAfterBuildStillGivesFreeCap` = **42** car. |

---

## 2. Chiusura completa di `R-1` (`FreeOnly.kt`, 5 siti di produzione, `FreeOnlyTest.kt`)

### 2.1 `FreeOnlyGuard.wrap` e `handleAdmissionDenied` (`FreeOnly.kt:187-268`)

- **Firma compatibile (`FreeOnly.kt:193-195`):** `fun wrap(ready: ReadyProvider, built: AiSettings? = null): ReadyProvider` mantiene la compatibilità a 1 argomento per i test esistenti (`FreeOnlyTest.kt:426, 457`, `RouterKeepTurnModelTest.kt:113`, ecc.) e propaga `built` in `Guarded(ready.provider, ready.catalogue, built)`. Restano intatti il corto-circuito sui provider diversi da `ProviderId.OPENROUTER` e l'idempotenza su `ready.provider is Guarded`.
- **Preservazione barriera `CancellationException` di R38 P-85 (a):**
  - Se `e.reason != "selection_changed"`, rilancia subito `e` (`:252`).
  - Se `FreeOnly.blocks(current, inner.id, request, cat)` è `null` (richiesta con modello gratuito e `webSearch = false`), valuta `fallbackUpgrade = current.modelStyle.freeOnly && (built == null || !built.modelStyle.freeOnly)` (`:256`):
    - Quando `built` aveva già `freeOnly = true` (con `openRouterFallbacks = [PAID]` dormiente in DataStore) e a runtime avviene una revoca chiave o un cambio di `openRouterDataPolicy` / `openRouterRouting`, `fallbackUpgrade` è `false` → rilancia **`ProviderAdmissionDenied("selection_changed")`** senza conversione in `freeModelCap` e senza failover silenzioso.
    - Quando `built` aveva `freeOnly = false` ma `openRouterFallbacks = emptyList()` (es. i percorsi con `plain`) e `freeOnly` passa a `true` con fallback dormiente in DataStore, `mountedFallbacks` è `built.openRouterFallbacks` (`emptyList()`) → `blocksAttempt` restituisce `null` → rilancia **`ProviderAdmissionDenied("selection_changed")`**.
    - Quando `freeOnly` resta `false`, `fallbackUpgrade` è `false` → rilancia **`ProviderAdmissionDenied("selection_changed")`**.
- **Conversione a `freeModelCap` con fallback montati e svuotati dopo `build()` (b):**
  - Quando `built` aveva `freeOnly = false` e `openRouterFallbacks = [PAID]`, poi a runtime `freeOnly` passa a `true` e `openRouterFallbacks` viene svuotato in DataStore, `fallbackUpgrade` è `true` e `mountedFallbacks = built.openRouterFallbacks` (`[PAID]`) → `blocksAttempt` restituisce `"$PAID è a pagamento"` → lancia **`AiError.RateLimited(freeModelCap = true)`** (`FreeOnly.refusal`) con 0 POST HTTP.
  - Se nella finestra di gara tra `check(request)` e `DispatchCheck` la richiesta stessa diventa vietata (`request.model` a pagamento o `request.webSearch = true`), la riga `:255` (`FreeOnly.blocks(...)`) traduce immediatamente in `FreeOnly.refusal`.
- **`RuntimeBudgetCoordinator` (`C3 :410`) e compatibilità 1-argomento (c):**
  - In `C3 :410`, il blocco avviene dentro `RuntimeBudgetCoordinator.Adapter.beforeAttempt` dopo la sospensione in `ledger.reserve` con `ProviderAdmissionDenied("FREE_ONLY")`: `if (e.reason != "selection_changed") throw e` (`:252`) lo lascia propagare intatto.
  - Con `built == null` (1 argomento, `C3 :452`), `fallbackUpgrade` si riduce a `current.modelStyle.freeOnly` e `mountedFallbacks` a `current.openRouterFallbacks`, preservando il comportamento atteso dei test esistenti.
  - **PA-06 (0 POST a pagamento):** invariata — `handleAdmissionDenied` entra solo dopo il blocco di `ProviderFactory.DispatchCheck` prima della rete e termina sempre con `throw` (`Nothing`).

### 2.2 Verifica esaustiva dei siti di produzione (d)

Ricerca globale su `app/src/main`, `core-assistant/src/main`, `feature-assistant/src/main` confermata: i seguenti 5 file coprono **il 100 % dei siti di produzione** che chiamano `freeOnly.wrap` (`AssistantEngine.kt:1645` è `estimateContext` in sola anteprima `previewRequest`, senza invio; `DualSttEngine` / `PampaiAssistTranscriber` usano `freeOnly.blocksStt`).

| Sito di produzione | `ProviderFactory.build` / `ordered` | `built` passato a `freeOnly.wrap` | Esito |
|---|---|---|---|
| `AssistantEngine.kt:1388-1416` (`chosenProviders` ramo 1: `modelPolicy`) | `providers.build(policy.identity.provider, plain)` | `built = plain` (`settings.copy(openRouterFallbacks = emptyList())`) | **OK** |
| `AssistantEngine.kt:1388-1416` (`chosenProviders` ramo 2: `override`) | `providers.build(override.provider, settings)` | `built = settings` | **OK** |
| `AssistantEngine.kt:1388-1416` (`chosenProviders` ramo 3: default `ordered`) | `providers.ordered(ProviderFactory.Kind.CHAT)` | `built = settings` | **OK** |
| `AssistExecutor.kt:1514-1516` (`fileProvidersFor`) | `factory.build(choice.provider, plain)` | `built = plain` | **OK** |
| `AssistExecutor.kt:1521-1524` (`providersFor`) | `factory.build(it, plain)` | `built = plain` | **OK** |
| `ModelSelection.kt:134-140` (`interpretImages`) | `providers.build(helper.provider, plain)` | `built = plain` | **OK** |
| `MemoryExtractorFactory.kt:69-72` (`create`) | `providers.build(base.provider.id, plain)` oppure fallback `base` | `built = plain` se `builtProvider != null`, altrimenti `built = settings` (e se `preferred` è già `Guarded`, `wrap` lo restituisce invariato conservando il `built` originale) | **OK** |
| `ResearchModel.kt:38-40` (`ProviderResearchModel.generate`) | `factory.build(policy.identity.provider, plain)` | `built = plain` | **OK** |

### 2.3 Potere discriminante dei 2 nuovi test (`FreeOnlyTest.kt:479-531`) (e)

1. **`dataPolicyChangeWithDormantFallbackStaysDenied` (`:479-503`, 46 car.):** costruisce `ready` con `freeOnly = true` e `built.openRouterFallbacks = emptyList()` mentre in DataStore è presente `openRouterFallbacks = [PAID]`, poi cambia `openRouterDataPolicy` a `DENY` e verifica su `complete` e `stream` che l'eccezione resti `ProviderAdmissionDenied("selection_changed")` con 0 POST HTTP. **Sul codice `d1f1e20a` falliva su entrambe le chiamate**, perché il vecchio `handleAdmissionDenied` leggeva `[PAID]` da DataStore e trasformava il diniego in `AiError.RateLimited(freeModelCap = true)`.
2. **`clearedFallbackAfterBuildStillGivesFreeCap` (`:506-531`, 42 car.):** costruisce `ready` con `freeOnly = false` e `openRouterFallbacks = [PAID]`, poi accende `freeOnly = true` e svuota `openRouterFallbacks = emptyList()` prima di chiamare `complete` e `stream` con `FREE`, verificando `AiError.RateLimited(freeModelCap = true)` e 0 POST HTTP. **Sul codice `d1f1e20a` falliva su entrambe le chiamate**, perché il vecchio `handleAdmissionDenied` leggeva `emptyList()` da DataStore e rilanciava `ProviderAdmissionDenied("selection_changed")`.

---

## 3. Chiusura note `N-4`, `N-6`, `N-8` e controlli `0e1a7a7b..4d239610`

| Voce | File | Verifica | Esito |
|---|---|---|---|
| `0e1a7a7b` | `ChatMessages.kt:428-430` | Solo chiarimento nel commento su `InputMode.Keyboard` e `Ctrl+C` da tastiera fisica; nessuna riga eseguibile toccata, zero regressioni. | **OK** |
| `N-4` | `AssistFileChatRoute.kt:405-406` | KDoc di `AssistFileChatTurn` riallineato a *«in Markdown senza link attivi (R38 P-43, promessa 6: niente link ne' risorse remote)»*. | **CHIUSA** |
| `N-6` | `ChatStepsTest.kt:170-171` | Aggiunta asserzione esplicita su `ChatSteps.done` con frase custom `"Groq era al limite: passo a Gemini…"` in `Locale.ENGLISH` → `"Groq era al limite: passo a Gemini"`. | **CHIUSA** |
| `N-8` | `AriaBrands.kt:96-129` | Estratti gli helper privati `AriaBrand.tintFilter()` e `AriaBrand.tileSurface()` condivisi da `BrandMark` e `BrandTileFill`; colori, `testTag` e semantica TalkBack identici. | **CHIUSA** |
| `4d239610` | `docs/piano-4.0/revisioni/F-r38-verifica1-neon.md` | Rimossi i 5 spazi finali del verbale Giro 1; `git diff --check` pulito. | **OK** |

---

## 4. Stato finale per il passaggio successivo

- Nessun rilievo aperto nel codice o nei test; `R-1`, `N-4`, `N-6`, `N-8` chiusi e verificati.
- **Perimetro non verificato da questo giro (per consegna):** compilazione / suite test Gradle (**NV**, in corso presso l'orchestratore) e prova live P-73 / collaudo su dispositivo fisico (**NV**).
- **Verdetto:** **`PRONTO PER P-73 E COLLAUDO`**.
