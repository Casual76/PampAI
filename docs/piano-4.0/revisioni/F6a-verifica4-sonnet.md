# F12.pampai.6a · Verifica giro 4 (Sonnet 5.5) · lato utente e forza delle prove

- **Cosa ho guardato:** il diff `02af38f..68dca3e` (commit `68dca3e`) nel worktree `f12-6a`: `FromAppsRoute.kt`, `AriaDrawer.kt` e le tre
  classi di prova (`FromAppsSearchUiTest`, `FromAppsHighlightsTest`, `AriaDrawerTabletTest`). In sola lettura ho riletto anche l'engine
  (`FluidToolbarSearch.kt` `ToolbarSearchField`, `FluidSearch.kt` `fluidSearchSubmit`, `FluidSidebar.kt`, `FluidGlassAdaptive.kt`) e il § 6 del report.
- **Metodo:** solo lettura. **Non ho fatto girare Gradle e non ho toccato il tablet.** I numeri di contrasto sono calcolati a mano; le
  misure del riepilogo a 200 % sono **stime**, non misure.
- **Gravità:** **bloccante** = va corretto prima di unire; **non bloccante** = va annotato o corretto, ma non ferma l'unione.

---

## Verdetto: **SI UNISCE**

I due bloccanti del giro 3 sono chiusi nel codice:
- L'Invio non svuota più la ricerca. In `FromAppsRoute.kt:205` l'`onSearch` avvolto segna l'invio, e in `:208-212` l'`onActiveChange` lo legge
  prima di decidere. L'ordine è quello dell'engine (`FluidSearch.kt:627-631`: prima `onSearch`, poi `close()`), quindi funziona.
- La regola sta in una funzione sola, `rememberFromAppsSearch`, che usano sia la pagina sia le prove. Le cinque prove di chiusura
  passano dal campo vero dell'engine (X vera, `performImeAction`, Back vero).

Restano rilievi non bloccanti. I primi tre (1, 2, 3) sono piccoli e conviene farli prima di unire, perché oggi un'eventuale regressione
sul **pezzo che parla con la tastiera vera** e sul **cablaggio della pagina** non farebbe cadere nessuna prova.

---

## Rilievi

### 1. non bloccante · La tastiera vera (`WindowInsets.ime`) non è provata da nessuna prova
`FromAppsRoute.kt:195-222` (`rememberFromAppsSearch`, `rememberImeVisible`); prove: `FromAppsSearchUiTest.kt:210` (`showLive`).

Tutte le prove passano `imeVisible` a mano (`{ true }` o `{ false }`). La sola riga che le prove non toccano mai è quella che la pagina usa
davvero: `ime.getBottom(density) > 0` dentro `rememberImeVisible`. È la riga da cui dipende tutto il difetto 1 del collaudo.

**Mutazione che lascia tutte le prove verdi:** `rememberImeVisible` che restituisce sempre `{ false }` (o `> 0` cambiato in `<= 0`). Sul telefono
la X premuta mentre si scrive smette di riportare la pagina intera: resta filtrata, con la card «Risultati per…». È proprio il difetto del collaudo,
in versione più morbida. Nessuna delle 16 prove nuove se ne accorge.

**Correzione.** Far prendere a `rememberFromAppsSearch` il parametro `ime: WindowInsets = WindowInsets.ime` (al posto della lambda) e leggerlo con
la densità. Nella prova passare `WindowInsets(bottom = 300.dp)` per «tastiera su» e `WindowInsets(0, 0, 0, 0)` per «giù»: un `WindowInsets` fisso
funziona in Robolectric, quindi la comparazione `> 0` e la conversione in pixel sarebbero provate. Se non si vuole cambiare la firma, almeno una
prova di `rememberImeVisible` con `WindowInsets` finto.

### 2. non bloccante · Il passaggio dei risultati alla pagina è ricopiato a mano nelle prove, e `searchOpen` ha un valore di serie pericoloso
`FromAppsRoute.kt:164-170` (la chiamata), `:383` (`searchOpen: Boolean = true`), `:385` (`onShowAll = {}`); prove: `FromAppsSearchUiTest.kt:215-222`.

La logica della chiusura ora è condivisa, ma i sei argomenti che portano `FromAppsSearch` dentro `FromAppsScreen` (`search`, `searchQuery`,
`searchHits`, `searchFailed`, `searchOpen`, `onShowAll`) sono scritti **due volte**: nella route e in `showLive`. `FromAppsRoute` non si prova
(vuole `hiltViewModel`).

**Mutazione che lascia tutto verde:** togliere `searchOpen = search.open` (e/o `onShowAll = search::showAll`) dalla route. `searchOpen` vale `true`
di serie, quindi dopo un Invio la pagina resta filtrata **senza la card e senza «Mostra tutto»**, e il campo chiuso mostra solo la lente: la parola
non si vede da nessuna parte. È lo stato rotto che il collaudo del 9/12 aveva trovato.

**Correzione (una riga, subito):** togliere i valori di serie di `searchOpen` e `onShowAll` (così dimenticarli non compila). Meglio ancora: far
prendere a `FromAppsScreen` un solo `search: FromAppsSearch?` invece dei sei argomenti, e usare lo stesso in route e prove.

### 3. non bloccante · Una mutazione sul segno dell'invio non cade: nessuna prova fa due giri
`FromAppsRoute.kt:210` (`closing.submitted = false`); prove `FromAppsSearchUiTest.kt:299-345`.

Ogni prova fa **una sola** chiusura. Se qualcuno toglie l'azzeramento di `submitted` (riga 210) tutte restano verdi, ma poi, **dopo un Invio**,
ogni X premuta scrivendo tiene i risultati invece di riportare la pagina intera. Si vede solo nell'uso: Invio, «Mostra tutto», riscrivo, X.

**Correzione.** Una prova in sequenza: scrivi, Invio, «Mostra tutto», riapri il campo, scrivi, X con la tastiera su → pagina intera. Aggiungere
anche il giro inverso (X, poi Invio) così il segno non resta attaccato in nessun verso.

### 4. non bloccante · Il riepilogo a campo chiuso, con il testo grande, può nascondere proprio la parola cercata
`FromAppsRoute.kt:703-735` (`FromAppsSearchRecap`: `Row` con `Column(weight(1f))` e `FluidButton` Small), titolo con `maxLines = 2`.

La card dice la parola cercata e, nello stesso rigo, ha il tasto «Mostra tutto». Con il testo al 200 % il tasto prende molto posto
(etichetta su una riga, circa 14 dp di margine per lato) e a un telefono stretto (360 dp) resta alla colonna del titolo una fascia di **poche
decine di dp**: il titolo «Risultati per «notaio»» va a capo di due o tre lettere per riga e finisce con i puntini. **Stima a mano, non
misurata.** TalkBack legge il testo intero (il `Text` ha il testo pieno anche se tagliato), quindi per chi lo usa il difetto è solo visivo; ma
chi usa il 200 % per vedere meglio è proprio chi non vede la parola. La prova non c'è: nessuna prova del riepilogo gira con `fontScale`.

**Correzione.** Con il testo grande (stessa soglia 1,3 usata in `drawerHitLines`) mettere il tasto **sotto** il testo (`Column` invece di `Row`),
oppure sempre in colonna. Una prova a `fontScale = 2f` su larghezza `w360dp` che controlli che il titolo non abbia `hasVisualOverflow` e che il
tasto sia visibile.

### 5. non bloccante · L'inchiostro del passaggio nel cassetto non arriva ai 4,5:1 che l'engine promette
`AriaDrawer.kt:445` (`onSurface.copy(alpha = DrawerHitInkAlpha)`), `:456` (`DrawerHitInkAlpha = 0.85f`); prova `AriaDrawerTabletTest.kt:138`.

Il rilievo 4 del giro 3 chiedeva di **misurare** nelle due modalità. Non risulta misurato: il report cita solo «`onSurface` con alfa 0,85 come
l'engine». Ma l'engine lo usa per lo sfondo vivo (`FluidGlassAdaptive.kt:419`, dove ammette il filo del 3:1), mentre la **riga della barra laterale**
usa l'inchiostro pieno (`FluidSidebar.kt:425-429`, `scheme.onSurface`) e la promessa del vetro è 4,5:1 con l'inchiostro **pieno** sul corpo peggiore
(`FluidSidebar.kt:100`). Con l'85 %, calcolato a mano:

| Caso | Pieno | All'85 % |
|---|---:|---:|
| Scuro, corpo peggiore `#6F6F6F`, inchiostro `#F2F2F5` | 4,50 | **3,75** |
| Scuro, corpo reso `#6E6E71` | 4,55 | **3,79** |
| Chiaro, corpo peggiore `#7C7C7C`, inchiostro `#121214` | 4,48 | **3,81** |

È meglio dei ~2,2:1 di prima ma resta sotto 4,5:1 per un testo da 14 sp. La prova confronta la costante con la costante (`onSurface.copy(alpha =
DrawerHitInkAlpha)` contro `DrawerHitInkAlpha`): cambiare l'alfa a 0,5 la lascia verde.

**Correzione.** Usare `onSurface` pieno come la riga dell'engine (l'evidenza resta il peso semibold, come per le altre righe), oppure una prova che
calcoli il contrasto con `sidebarWorstRowBody`-equivalente e fallisca sotto 4,5:1.

### 6. non bloccante · `DrawerHitRow`: ruolo e righe adesso come l'engine, ma altezza e rientro ancora senza prova
`AriaDrawer.kt:429-446`; `AriaDrawerTabletTest.kt:138` (`searchHitRowsMatchEngineRows`).

Chiuso: `Role.Tab`, `selected = false`, due/tre righe, titolo a 48 dp. Resta come nel giro 3:
- La prova controlla l'altezza **del titolo** (`hitTitle`), non quella della riga del passaggio (`DrawerTags.hit(21)`) e non il rientro. Portare
  `heightIn(min = 48.dp)` a 24 dp o togliere `start = 12.dp + IndentPerLevel` non fa cadere niente.
- La richiesta all'engine («`FluidSidebarRow` che accetta un `AnnotatedString`») non è nel registro del report (nel report c'è solo la richiesta
  sulla lastra del vetro). Senza, la riga locale resta per sempre.

**Correzione.** Nella stessa prova: `boundsInRoot` della riga del passaggio alta ≥ 48 dp e `left` del testo uguale a quello di una riga di livello 1
(la conversazione sotto). Aggiungere la richiesta all'engine al § 5 o al § 6 del report.

### 7. non bloccante · Tre righe col testo grande: pari all'engine, ma la prova conta le righe, non la parola
`AriaDrawer.kt:462` (`drawerHitLines`); `AriaDrawerTabletTest.kt:153`.

Chiuso quanto chiedeva il giro 3 (soglia 1,3, tre righe come `fluidSidebarWrapLines`). Resta: l'estratto è corto («soffritto, carne e pomodoro»),
quindi la prova non dice se a 200 % la parola in evidenza finisce sotto i puntini. L'engine mette la prima parola trovata intorno al 36° carattere del
pezzo; a 28 sp su ~300 dp di riga restano circa 21 caratteri per riga, 63 in tre righe: di solito basta, ma una parola lunga o un cassetto stretto la
tagliano. Non blocca perché è lo stesso limite della riga dell'engine; va ricordato nel collaudo (pagina cassetto a 200 %).

### 8. non bloccante · «Nuova chat»: la prova è valida, chiudo come dice il § 6
`AriaDrawerTabletTest.kt:162` (`newChatEdgeBandsAnswerTaps`).

Ho controllato che la prova sia vera. Il `click` parte a un terzo della fascia (4 dp) dal bordo del nodo, che è largo W + 24 dp; Robolectric manda un
`MotionEvent` vero alla vista, quindi il tocco passa dalla ricerca dei bersagli di Compose (non da una scorciatoia). Il nodo è dentro la testa
del cassetto (con i 12 dp di margine), quindi i 12 dp di fascia cadono dentro i limiti del genitore. La prova prova anche l'allineamento (`band` =
`field.left - newChat.left`). **Chiuso.** Solo una nota: non gira a `w360dp` né a `fontScale = 2f` (la riga è più alta e il margine non cambia).

### 9. non bloccante · Gli altri punti del giro 3 che il § 6 non nomina
Il § 6 non dice niente su:
- Sonnet 10: il nome dell'app nelle card (`FromAppsRoute.kt:742-755`, `maxLines = 1`) ha ancora una riga sola a 200 % su un telefono stretto;
- Sonnet 12: i quattro punti del collaudo visivo restano aperti (collegamenti durante la ricerca nel cassetto, vetro del cassetto, le due «X» nella
  barra di «Dalle app», i due stili di campo): il § 5 dice «non toccati, come chiesto», ma non li mette fra quelli per .6b/.6c;
- Sonnet 9: l'evidenza nelle card è solo peso, e sparisce con «Testo in grassetto» di Android.
Sono note, non difetti di questo giro. Basta una riga nel report che dica «rimandati» o «accettati».

### 10. nota · Cosa vede l'utente: vie d'uscita dalla ricerca
Ripercorse con il codice di adesso (`FromAppsRoute.kt:195-215`, engine `FluidToolbarSearch.kt:1580-1598`):

| Gesto | Cosa vede | Ha senso? |
|---|---|---|
| X mentre scrive (tastiera su) | pagina intera, campo chiuso | sì |
| Invio | campo chiuso, card «Risultati per «…»» + «Mostra tutto» | sì |
| Abbasso la tastiera per leggere | come l'Invio: il campo si chiude da solo con l'IME a zero | sì, ora si legge |
| Back una volta (tastiera su) | la tastiera scende, il campo si chiude, i risultati restano | sì |
| Back due volte | la seconda esce dalla pagina; la ricerca resta nello stato salvato | accettabile (il tasto è «Mostra tutto», non Back) |
| Tocco un risultato e torno | la domanda resta (`SearchField` salva domanda e `active`), la card c'è | sì |
| Ruoto | domanda e campo salvati; `closing` si rifà, nessun azzeramento | sì |
| Esco dalla pagina e rientro | pagina intera (stato perso) o filtrata (stato salvato), mai stato rotto | sì |
| **Tastiera fisica / tastiera mobile (IME a 0 sempre)** | la X **tiene** i risultati (card + «Mostra tutto») | accettabile, **limite noto**: il KDoc e il § 6 lo dicono; è la tastiera cover del Tab S9 |

Il limite della tastiera fisica non è nel collaudo: il prossimo giro sul Tab S9 deve provare X, Invio, Back **con e senza** tastiera cover. È la
cosa più probabile da vedere sul telefono di prova.

### 11. nota · TalkBack nella card del riepilogo
`FromAppsRoute.kt:703-735`. La regione viva (`LiveRegionMode.Polite`) copre solo la riga «1 risultato», non il titolo con la parola; dopo l'Invio,
con la tastiera che sparisce e il fuoco che si perde, chi usa TalkBack sente «1 risultato» senza la parola. Il titolo non è un'intestazione
(`heading()`). Il tasto dice «Mostra tutto» senza dire che cosa: nel giro di lettura segue il titolo, quindi si capisce. Correzione piccola:
`semantics(mergeDescendants = true)` sulla colonna con `liveRegion`, così l'annuncio è «Risultati per «notaio», 1 risultato», e `heading()` sul titolo.
Inoltre, con errore o con «Cerco…» a campo chiuso il titolo resta «Risultati per «…»» (`:490-495`): il testo suona strano sopra «Impossibile cercare
adesso». Cosmetico.

### 12. nota · L'altezza del tasto «Mostra tutto»
`FromAppsRoute.kt:726-733`. `FluidButtonSize.Small` ha il margine di 14 dp e la riga da 14 sp, ma non ho trovato nell'engine un bersaglio minimo
da 48 dp (il chip lo ha: `FluidChipMinTarget`). Non l'ho misurato. Da verificare sul tablet: se il tasto è sotto i 48 dp, mettere `heightIn(min =
48.dp)` o `minimumInteractiveComponentSize()`.

---

## Risposte alle tre domande

**1. Vie d'uscita dalla ricerca.** Tutte hanno un risultato leggibile. Il rischio vero è la **tastiera fisica** (X tiene i risultati: coerente con
il KDoc) e il **riepilogo a 200 %** (rilievo 4). La card si capisce a 100 %: titolo con la parola, numero, tasto che toglie il filtro. A 200 % è da
rifare (rilievo 4). TalkBack: i testi si leggono, l'annuncio non dice la parola (rilievo 11).

**2. Forza delle 16 prove.** Le cinque prove di chiusura e `showAllBringsBackWholePage` sono forti sul **comportamento**: togliere `submitted`,
togliere il controllo della tastiera, o svuotare sempre, le fa cadere (le ho riscontrate una per una sul codice). `FromAppsHighlightsTest` (5) è forte:
sono funzioni pure con indici e testi veri. `foundCardsShowTheirOwnApp`, `chatCardHighlightsNameAndPassage`, `questionKeepsBoldWithoutHighlights`
cadono se il codice sbaglia. **Mutazioni che le lasciano tutte verdi:** (a) `rememberImeVisible` sempre `false` (rilievo 1); (b) togliere
`searchOpen = search.open` o `onShowAll` dalla route (rilievo 2); (c) non azzerare `submitted` (rilievo 3); (d) `DrawerHitInkAlpha = 0.5f` (rilievo 5);
(e) altezza e rientro di `DrawerHitRow` (rilievo 6).

**3. Rilievi non bloccanti del giro 3.**

| Rilievo | Stato |
|---|---|
| Sonnet 3 (testo grande) | chiuso come l'engine (rilievo 7: la prova conta le righe) |
| Sonnet 4 (contrasto) | **non chiuso**: 3,8:1, non misurato (rilievo 5) |
| Sonnet 5 («Nuova chat») | chiuso, la prova è vera (rilievo 8) |
| Sonnet 6 (`DrawerHitRow`) | ruolo e righe sì; altezza, rientro e richiesta all'engine no (rilievo 6) |
| Sonnet 7 (grassetto) | chiuso, con prova |
| Sonnet 8 (prove) | quasi tutto chiuso; resta la forza del cablaggio (rilievi 1–3) |
| Sonnet 9–12 | non nominati nel § 6 (rilievo 9) |
| Opus 1, 3 | chiusi, con la nota del rilievo 2 |
| Opus 2, 4, 8 | chiusi, con prove |
| Opus 5 | chiuso come l'engine |
| Opus 6, 7 | note, nessuna azione |

---

## Cose verificate e a posto
- Ordine `onSearch` → `onActiveChange(false)` nell'engine (`FluidSearch.kt:627-631`, `FluidToolbarSearch.kt:2404-2405`): vero per l'Invio da tastiera e per il tasto «Invia».
- `base.onSearch` (salva i recenti) è ancora chiamato dentro l'`onSearch` avvolto; l'avvolgere non toglie il «Recenti».
- `state.active` nella guardia: una chiusura ripetuta con il campo già chiuso non svuota niente.
- Edge-to-edge attivo (`MainActivity.kt:99`): `WindowInsets.ime` vede la tastiera, come per la chiusura propria dell'engine.
- `FromAppsSearchClosing` non è uno stato osservato: si legge e scrive solo nei callback; nessuna ricomposizione inutile.
- `searchHits` e `found`: la lista si ricalcola a ogni ricomposizione, ma `FromAppsHitKey` è una classe dati, quindi il `remember(groups, searchHits)` regge.
- Il nome «Mostra tutto» e il tag `from-apps-search-show-all` sono unici; `FROM_APPS_SEARCH_SUMMARY_TAG` è ancora un solo nodo a campo chiuso o aperto.
- Nessun `RoundedCornerShape` nuovo, colori e tipografia dal tema, nessuna animazione nuova.
