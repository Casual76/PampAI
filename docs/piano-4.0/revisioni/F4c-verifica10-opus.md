# F12.pampai.4c — Verifica 10 (Critico indipendente n. 2, Opus 5.5)

- **Worktree:** `D:\t3-worktrees\pampai\f12-4c`, ramo `f12/4c-tastiera-dettatura`
- **HEAD verificato:** `b23b03da71e5fc341f4fceb0c357f058ac2a0380` (`b23b03d`), albero pulito
- **Delta:** `git diff f765055..b23b03d`, 1 commit, +33/−0 su 3 file (`AssistFileChatRoute.kt`, `AssistTextChatUiTest.kt`, `docs/piano-4.0/F4c-report.md`)
- **Base precedente:** `SI UNISCE` su `70219c1` ([F4c-verifica9-opus.md](F4c-verifica9-opus.md)); difetto da QA Tab S9 in [F4c-qa-tabs9.md](F4c-qa-tabs9.md)
- **Gradle NV · dispositivo NV** (la suite completa a 3 moduli con `--rerun` su `b23b03d` gira in parallelo; questa verifica è solo lettura del codice)

## 1. `AssistFileChatRoute.kt` — PASS

- Nel ramo `else` di `state.untrusted` (item `"tools"`), con `state.isText == true` viene passato a `FluidAssistToolsNotice` il risultato di `FluidAssistFileStrings.of(fluidLanguage()).copy(toolsNoticeOff = lang.pick(italian = …, english = …))`.
  - `FluidAssistFileStrings` è una `data class` (`FluidAssistFile.kt:73`), quindi `copy` è valido. `of(FluidLanguage)` c'è (`:127`).
  - `FluidLanguage.pick(italian, english)` c'è (`engine-foundation/.../FluidLanguage.kt:32`) e `fluidLanguage()` c'è (`engine-ui/.../FluidLabels.kt:693`). I due nuovi import sono corretti.
  - Segnaposto: le due frasi nuove usano `%1\$s`, come quelle predefinite (`:99`, `:150`), e vengono formattate da `strings.toolsNoticeOff.f(appName)` (`FluidAssistFile.kt:295`). Con `appName = state.appLabel` il risultato è «Questa chat è iniziata in Fluid Keyboard. …».
  - Nessuna delle due frasi (IT/EN) contiene «file».
- Con `!state.isText` passa `baseStrings`, cioè le stesse stringhe predefinite che il componente usava prima (`FluidAssistFileStrings.of(fluidLanguage())`). Le chat con file non cambiano.
- `toolsNoticeOn`, `toolsOn` e `toolsOffAction` non sono toccati. Con gli strumenti accesi il testo è lo stesso di prima e non cita file. Le azioni del pulsante («Accendi gli strumenti» e «Spegni») non citano file.
- Le chat di testo non fidate (`state.untrusted`) restano su `tools-locked`, che non è stato toccato e non cita file.
- La `contentDescription` della card (TalkBack, `mergeDescendants`) usa lo stesso `text`. Anche lì il «file» sparisce.

## 2. `AssistTextChatUiTest.kt` — PASS

- In `textChatRouteHidesFileUiAndSends`:
  - `onNodeWithTag(ASSIST_CHAT_TOOLS_TAG).assertExists()`
  - `onAllNodesWithText("Questa chat è iniziata in ", substring = true, useUnmergedTree = true).onFirst().assertExists()`
  - `onAllNodesWithText("file", substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)`
- Gli import (`assertCountEquals`, `onAllNodesWithText`, `onFirst`) erano già presenti.
- I dati del test (titolo «Come scrivere una email formale», turni, `toolsOn = false` predefinito, `appLabel = "Fluid Keyboard"`) non contengono «file». Il mock `modelNameOf → "Modello file"` non viene mai mostrato, perché lo stesso test controlla `fileModelQueries == 0`. Il controllo «0 occorrenze» è quindi significativo: prima della correzione avrebbe fallito su «Questa chat ha un file arrivato da …».
- Limite noto, non bloccante: in una `LazyColumn` il conteggio copre solo gli item composti. L'item `"tools"` sta in alto e il test ne verifica l'esistenza, quindi copre proprio il difetto della QA. Il risultato effettivo dipende dalla suite in parallelo.

## 3. Integrità Git — PASS

- `git ls-tree HEAD engine` = `160000 commit 5616b73c29e1872aaee6a30436ce9ab4d1bf52db`. Il sottomodulo è allo stesso commit (`engine-3.0.6-444-g5616b73c2`) ed è invariato.
- Il delta tocca solo i 3 file dichiarati. Nessun file protetto è toccato su `main...b23b03d` (`local.properties`, keystore/`.jks`, `google-services`, `gradle.properties`, `engine.properties`, firma).
- La ricerca di segreti nel delta (`api key`, `secret`, `token`, `password`, `sk-`, `AIza`, chiavi private) non trova niente. Nessun contenuto SEC-35. `local.properties` non è stato letto.

## 4. Report (`F4c-report.md` § 17) — PASS

- Descrive la QA Tab S9 (A PASS, B con il difetto UI, C PASS), la nota preesistente sull'engine (contrasto placeholder ~3,07:1, rinviata a R36) e la correzione. Corrisponde al codice.

## Verdetto

**`SI UNISCE`**

La correzione è piccola e mirata. Le chat di testo non citano più alcun file nell'avviso strumenti, e le chat con file restano identiche. Il test di regressione blocca il difetto visto sul Tab S9. L'engine resta a `5616b73c` e il delta non contiene segreti. L'unione resta subordinata al verde della suite a 3 moduli `--rerun` su `b23b03d`, che gira in parallelo (Gradle NV · dispositivo NV).
