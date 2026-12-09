# F12.pampai.6a · Verifica giro 4 (Opus 5.5)

- **Cosa ho guardato:** il diff `02af38f..68dca3e` (un commit, `68dca3e`) nel worktree `f12-6a`, ramo
  `f12/6a-aria-drawer-search`, dopo `git pull --ff-only` (già aggiornato). Ho letto in sola lettura l'engine R35
  (`engine/` a `5616b73c`): `toolbar/FluidToolbarSearch.kt` (`ToolbarSearchField`, `FluidToolbarPrincipalSearch`,
  `toolbarSearchKeyFace`), `FluidSearch.kt` (`fluidSearchSubmit`, `fluidSearchClosesOnSubmit`, il preset `search`),
  `engine-search/FluidSearchUi.kt` (`FluidSearchState.spec`, `SearchField.Saver`), `FluidWordFit.kt`, `FluidSidebar.kt`,
  `FluidGlassAdaptive.kt`. Ho letto anche i verbali del giro 3 e il § 6 di `F6a-report.md`.
- **Metodo:** solo lettura. Non ho fatto girare Gradle: per la suite mi baso sulla tabella del § 6.3 del report.
- **Gravità:** **bloccante** = va corretto prima di unire; **non bloccante** = da correggere o annotare, ma non ferma
  l'unione.

---

## Verdetto: **SI UNISCE**

I due bloccanti del giro 3 sono chiusi. L'Invio non svuota più la domanda. La regola sta in una funzione sola
(`rememberFromAppsSearch`), che usano sia la pagina sia le prove. Le prove premono la X vera dell'engine, mandano l'Invio
vero sul campo e il Back vero dal dispatcher. Ho controllato la decisione presa in `onActiveChange` contro l'ordine reale
degli eventi nell'engine e regge. Restano rilievi non bloccanti: due buchi nelle prove, la tastiera flottante del tablet
e la card a testo grande.

---

## 1. I bloccanti del giro 3

### Sonnet 1 · l'Invio svuotava · **chiuso**

Nell'engine il preset `FluidSearchSpec.search` ha `onSubmit = FluidSearchSubmit.Close` (`FluidSearch.kt:435`).
`fluidSearchSubmit` chiama prima `spec.onSearch` e poi `close()`, tutto nello stesso giro (`FluidSearch.kt:627-631`).
L'unico punto dell'engine che chiama `onSearch` nel campo della barra è questo: l'ho cercato e i suggerimenti non lo
chiamano. Quindi un `submitted = true` scritto in `onSearch` è ancora lì quando arriva `onActiveChange(false)`
(`FromAppsRoute.kt:203-212`), e la domanda resta.

Avvolgere `onSearch` non cambia il comportamento dell'engine. Il preset ha già un `onSearch` non nullo
(`saveRecent()`, `FluidSearchUi.kt:403`), quindi `fluidSearchClosesOnSubmit` e la faccia del tasto restano quelli di
prima. Per la stessa ragione il `copy` non porta il campo dal ramo «`onSubmit == null` → chiude se `onSearch == null`» a
un altro ramo.

### Sonnet 2 · le prove non passavano dalla pagina vera · **chiuso, con un resto (rilievo 2)**

`FromAppsRoute.kt:125` e `FromAppsSearchUiTest.showLive` (`:210`) chiamano la stessa `rememberFromAppsSearch`. Le prove
nuove usano i tasti veri:
- la X con la descrizione «Chiudi la ricerca», che è la `FluidCapsuleAction` di `ToolbarSearchTrailingKey`;
- `performImeAction` sul campo, che passa da `KeyboardActions(onSearch = { submit() })` (`FluidToolbarSearch.kt:1691`);
- `onBackPressedDispatcher.onBackPressed()`, che arriva al `FluidBackHandler` del campo.

Ho provato a pensare a una modifica sbagliata del codice:

| Modifica sbagliata | La prende |
|---|---|
| svuotare a ogni chiusura (il difetto del giro 3) | `enterKeepsResultsWithShowAll`, `closeWithKeyboardDownKeepsResults`, `closeKeyWithoutKeyboardKeepsResults` |
| non segnare l'invio in `onSearch` | `enterKeepsResultsWithShowAll`, `showAllBringsBackWholePage` |
| ignorare la tastiera (svuotare sempre senza invio) | `closeWithKeyboardDownKeepsResults`, `closeKeyWithoutKeyboardKeepsResults` |
| non svuotare mai | `closeKeyWhileTypingShowsWholePage` |
| togliere la card o «Mostra tutto», o `showAll()` che non svuota | `assertKeptResults`, `showAllBringsBackWholePage` |
| non azzerare `submitted` dopo una chiusura | **nessuna** (rilievo 1) |
| leggere la tastiera dopo che l'engine l'ha nascosta | **nessuna** (rilievo 1) |
| in `FromAppsRoute`, `searchOpen = true` o `onShowAll = {}` | **nessuna** (rilievo 2) |
| `rememberImeVisible` che legge male l'IME (per esempio `{ false }`) | **nessuna** (rilievo 3) |

## 2. La decisione in `onActiveChange` con lo stato della tastiera

Per «Dalle app» il campo è `ToolbarSearchField`: il piazzamento `Automatic` lo mette in basso sul telefono e in alto sul
tablet (`FluidToolbarSearch.kt:268-273`). `FluidToolbarPrincipalSearch` serve solo per `Principal`, che qui non si usa.
Caso per caso:

- **X mentre si scrive:** `close = { toggle(false) }` (`:1577`) viene chiamata subito nel clic. La tastiera la nasconde
  dopo `LaunchedEffect(active)` (`:1604-1612`), quando `active` è già falso. Anche allora l'inset dell'IME scende
  qualche fotogramma più tardi, perché la discesa è animata. Quindi nel callback `ime.getBottom > 0` vale vero e la domanda
  si svuota. ✔
- **Tastiera che scende:** la chiusura parte solo quando `hadIme && !visible` (`:1598`), cioè con l'IME già a 0, e
  `closesWithKeyboard` è vero (`showsAtRest` di serie). `keyboardUp()` vale falso, quindi i risultati restano. ✔
- **Back con la tastiera su:** su Android il Back va prima all'IME, anche con la gestione predittiva del Back, perché la
  finestra dell'IME riceve l'evento per prima. La tastiera scende e si torna al caso di sopra. Il Back dopo, con la
  tastiera giù, chiude dal `FluidBackHandler` con l'IME a 0: i risultati restano. ✔
- **Rotazione e ricreazione dell'attività:** `MainActivity` non dichiara `configChanges`, quindi l'attività si ricrea.
  `SearchField.Saver` rimette `query` e `active`, mentre `FromAppsSearchClosing` rinasce con `submitted = false`, che è
  giusto. Il campo riapre la tastiera da solo (`LaunchedEffect(active)` con `wasActive = active`). ✔
- **Modale che copre:** con `modals?.isOnScreen` il campo non si chiude e il Back è spento (`:1601`). Il modale fa
  scendere la tastiera, ma questo non chiude il campo (`resumeIme`). Nessuna strada arriva a `onActiveChange(false)`. ✔
- **Segno di invio azzerato a ogni cambio di `active`:** l'azzeramento avviene anche all'apertura. Dopo un Invio, una
  riapertura e la X, la X svuota. ✔ (ma nessuna prova lo controlla: rilievo 1)
- **Tastiera fisica, tastiera flottante o divisa:** l'IME è a 0, quindi la X tiene i risultati. Per la tastiera fisica
  il report lo dice; per la tastiera flottante no (rilievo 3).
- **`WindowInsets.ime` letto in un callback:** funziona perché l'app è edge-to-edge (`MainActivity.kt:99`,
  `adjustResize` nel manifest). `rememberImeVisible` chiama `WindowInsets.ime` durante la composizione, così il
  listener degli inset è registrato. Il callback gira sul filo principale e legge lo snapshot globale, che è già
  aggiornato. È la stessa fonte che usa l'engine. ✔

## 3. Rilievi

### 1. non bloccante · Le prove non controllano l'ordine degli eventi né l'azzeramento del segno di invio
`FromAppsSearchUiTest.kt:287-345`

`imeVisible` è una costante (`{ true }` o `{ false }`), e nelle prove la tastiera non scende quando l'engine la
nasconde. Per questo due modifiche sbagliate restano verdi:
- leggere la tastiera dopo la chiusura, per esempio in un `LaunchedEffect(state.active)` che gira dopo `keyboard.hide()`;
- togliere `closing.submitted = false` (`FromAppsRoute.kt:210`). In quel caso, dopo un Invio, una riapertura e la X, la
  X non svuoterebbe più.

**Correzione.** In `showLive` dare al contenuto un `LocalSoftwareKeyboardController` finto, che mette una variabile
`ime` a vero in `show()` e a falso in `hide()`, e passare `imeVisible = { ime }`. Così la X della prova trova la tastiera
su solo se la decisione arriva prima che l'engine la nasconda. Aggiungere poi una prova `enterThenReopenCloseKeyClears`:
Invio, riapertura (`onActiveChange(true)`), X, pagina intera.

### 2. non bloccante · Il passaggio da `FromAppsRoute` a `FromAppsScreen` è ancora copiato nella prova
`FromAppsRoute.kt:164-169` e `FromAppsSearchUiTest.kt:218-219`

La regola è comune, ma i sei argomenti della ricerca (`search`, `searchQuery`, `searchHits`, `searchFailed`,
`searchOpen`, `onShowAll`) la prova li riscrive da sé. Se in `FromAppsRoute` si scrivesse `searchOpen = true` o si
dimenticasse `onShowAll`, tutte le prove resterebbero verdi. Sul tablet la card «Risultati per…» non comparirebbe, oppure
«Mostra tutto» non farebbe niente. È lo stesso tipo di buco del giro 3, ma molto più piccolo.

**Correzione.** Far prendere a `FromAppsScreen` un solo `search: FromAppsSearch?`, o creare un piccolo
`FromAppsSearchArgs` costruito da `FromAppsSearch`, così la route e la prova passano lo stesso oggetto. In alternativa,
una prova di `FromAppsRoute` con un ViewModel finto.

### 3. non bloccante · Tastiera flottante o divisa del Tab S9: la X tiene i risultati; `rememberImeVisible` non è provata
`FromAppsRoute.kt:218-223`, `F6a-report.md` § 6.1 («Limite noto»)

Con la tastiera flottante o divisa di Samsung, che sul Tab S9 si usa spesso, Android dà un inset IME a 0, come con la
tastiera fisica. Quindi la X tiene i risultati e compare la card. Non si perde niente: «Mostra tutto» c'è, e anche
l'engine in quel caso non chiude il campo quando la tastiera scende. Però il report cita solo la tastiera fisica, e il
collaudo potrebbe scambiarlo per un difetto. Inoltre nessuna prova passa da `rememberImeVisible`: se leggesse male
l'IME, il caso X → pagina intera si romperebbe sul dispositivo senza che una prova se ne accorga.

**Correzione.** Aggiungere al limite noto del § 6.1 «tastiera flottante o divisa», e farlo provare nel collaudo sul Tab
S9. Se costa poco, aggiungere una prova Robolectric che manda alla vista inset IME finti
(`ViewCompat.dispatchApplyWindowInsets` con `WindowInsetsCompat.Builder().setInsets(Type.ime(), …)`) e controlla
`rememberImeVisible()`.

### 4. non bloccante · Card «Risultati per…» a testo grande: la parola può finire sotto i puntini
`FromAppsRoute.kt:703-734`

Il titolo e «Mostra tutto» stanno sulla stessa `Row`. Al 200 % su un telefono da 360 dp il tasto Small prende quasi metà
della riga, e il titolo (`maxLines = 2`, `:716`) ha circa 10–12 caratteri per riga. Con «Risultati per «…»» la parola
cercata, che è l'unica cosa che il campo chiuso non mostra più, è la prima a finire tagliata. Il resto va bene:
- l'accessibilità: tre nodi letti in ordine, il conteggio in `liveRegion` Polite, «Mostra tutto» con il suo ruolo dal
  `FluidButton`;
- il tema scuro: `onSurface` e `onSurfaceVariant` sul `FluidCard(glass = true)`, come le altre card della pagina
  (`:784`, `:879`);
- le regole dell'engine: componenti dell'engine, forma della card dall'engine (`ContinuousCornerShape` interna),
  nessun colore scritto a mano.

**Correzione.** Dal 130 % (la stessa soglia `drawerHitLines`) mettere «Mostra tutto» sotto il testo, con una `Column`
invece della `Row`, e togliere il limite di due righe al titolo. Aggiungere una prova a `fontScale = 2f` che controlla
`isLineEllipsized` sul titolo.

### 5. non bloccante · Card con zero risultati: «Risultati per «x»» e sotto «Nessun risultato»
`FromAppsRoute.kt:485`, `:712`

Col campo chiuso e nessun risultato la card dice «Risultati per «notaro»» e poi «Nessun risultato». Le due righe si
contraddicono, e TalkBack le legge una dopo l'altra.

**Correzione.** Se `found` è vuoto, usare come titolo «Nessun risultato per «x»» e togliere la seconda riga. Si può anche
mettere `heading()` sul titolo della card, così con TalkBack si salta lì dalla lista.

### 6. non bloccante · `severalWordsOfOneQuery` non prova una parola che compare due volte
`FromAppsHighlightsTest.kt:46-50`

`snippet()` usa `indexOf`, quindi segna solo la prima «lista». La seconda «lista» del pezzo, quella nella risposta, non
ha un intervallo, e l'`emptyList()` atteso per la risposta lo conferma. La prova controlla «più parole», ma non «la
stessa parola in domanda e risposta», che col ranking dell'engine è il caso comune.

**Correzione.** Una variante che segna tutte e due le «lista» (intervalli scritti a mano) e si aspetta un intervallo
anche nella risposta.

## 4. `DrawerHitRow` e i valori dell'engine

Ho confrontato i valori di PampAI con quelli dell'engine R35 (`5616b73c`):

| PampAI | Engine | Corrisponde |
|---|---|---|
| `DrawerHitInkAlpha = 0.85f` (`AriaDrawer.kt`) | `FluidSecondaryInkOnBusy = 0.85f` (`FluidGlassAdaptive.kt:419`, `internal`) | ✔ |
| soglia `1.3f` in `drawerHitLines` | `FluidSidebarLargeTextScale = 1.3f` (`FluidWordFit.kt:25`) | ✔ |
| 3 righe dal 130 % | `FluidSidebarWrapLines = 3` (`FluidWordFit.kt:28`) | ✔ |
| `Role.Tab` e `selected = false` dopo `fluidPressable` | `FluidSidebar.kt:395-397`, stesso ordine | ✔ |
| 48 dp, rientro 12 + 16 dp | `ComfortableRowHeight = 48.dp`, `IndentPerLevel = 16.dp` (`FluidSidebar.kt:145-148`) | ✔ |

Una nota, non un rilievo. `FluidSidebarRow` scrive l'etichetta in `onSurface` pieno, e sotto il 130 % la tiene su una
riga. Il passaggio trovato, che è testo secondario, prende invece l'85 % e due righe. Questo segue la regola del testo
secondario sul vetro, e il KDoc lo dice in modo corretto. Le prove `searchHitRowsMatchEngineRows` e
`searchHitWrapsThreeLinesWhenLarge` controllano davvero ruolo, stato, colore, righe e altezza del titolo.

## 5. Le 16 prove nuove

`FromAppsSearchUiTest` ne ha 8, `FromAppsHighlightsTest` 5 e `AriaDrawerTabletTest` 3. Il totale è 16 e corrisponde al
report. Ogni prova controlla quello che dice il suo nome, con i limiti scritti nei rilievi 1, 2 e 6. Alcune sono fatte
particolarmente bene:
- `questionKeepsBoldWithoutHighlights` cambia l'evidenza sullo stesso nodo e legge il `fontWeight` vero dal layout;
- `newChatEdgeBandsAnswerTaps` misura la fascia dai limiti veri prima di toccare.

## 6. Guardie

- `git diff --stat 02af38f..68dca3e` tocca 6 file, nessuno in `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`,
  negli schemi Room o nel manifest. Il sottomodulo `engine` è a `5616b73c`. ✔
- Nessun permesso nuovo. ✔
- Il nome di metodo `@Test` più lungo tra quelli nuovi è `closeKeyWithoutKeyboardKeepsResults`, con 35 caratteri: tutti
  sotto i 50. ✔

---

## Riepilogo

**SI UNISCE.** Bloccanti del giro 3 chiusi: l'Invio tiene i risultati, e regola e tasti veri sono provati.

1. non bloccante: l'IME finto è fisso, quindi le prove non vedono l'ordine degli eventi né un `submitted` che resta su.
2. non bloccante: la prova ricopia gli argomenti della route, quindi `searchOpen` o `onShowAll` sbagliati nella route
   restano verdi.
3. non bloccante: con la tastiera flottante o divisa del Tab S9 la X tiene i risultati; il caso non è nel report e
   `rememberImeVisible` non è provata.
4. non bloccante: a testo grande, nella card «Risultati per…», la parola può finire sotto i puntini.
5. non bloccante: con zero risultati la card dice «Risultati per «x»» e poi «Nessun risultato».
6. non bloccante: `severalWordsOfOneQuery` non prova una parola che compare sia nella domanda sia nella risposta.
