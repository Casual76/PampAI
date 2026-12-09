# F12.pampai.6a · Verifica giro 3 (Opus)

- **Revisore:** Claude Opus 5.5, revisore indipendente. Non ho cambiato codice.
- **Cosa ho rivisto:** il diff `f4177da..02af38f` del ramo `f12/6a-aria-drawer-search` (`eae1c12`, `5724d18`, `02af38f`):
  le correzioni del collaudo sul Tab S9 e i ritocchi del collaudo visivo.
- **Cosa ho letto:** `F6a-brief.md` (vincoli), `revisioni/F6a-qa-tabs9.md`, `revisioni/F6a-qa-tabs9-visivo.md`,
  `F6a-report.md` §5 e, nell'engine (solo lettura): `FluidSearchUi.kt` (`FluidSearchState`, `SearchField`,
  `toAnnotatedString`, `fluidSearchHighlight`), `SearchRanking.kt` (`SearchSnippets.build`), `FluidSearchIndex.kt`
  (`hit`), `FluidSidebar.kt`, `FluidDrawer.kt`, `FluidSearch.kt`, `toolbar/FluidToolbarSearch.kt` (`ToolbarSearchField`).
- **Cosa non ho fatto:** non ho lanciato Gradle. Mi baso sulla suite del report §5 (1345 prove, 0 fallite).

## Rilievi

### 1. **Non bloccante** · La domanda si svuota anche quando il campo si chiude da solo, con la tastiera che scende

**Dove:** `feature-assistant/.../assist/FromAppsRoute.kt:175` (`ClearQueryOnClose`) e `:117`; nell'engine
`toolbar/FluidToolbarSearch.kt:1580` e circa `:1597`.

**Il problema.** `ClearQueryOnClose` svuota la domanda a ogni passaggio di `active` da vero a falso. Nell'engine,
però, il campo della barra (`ToolbarSearchField`) si chiude da solo quando la tastiera scende:
`closesWithKeyboard = spec.showsAtRest`, che vale vero di serie per `FluidSearchSpec.search` (quello che dà
`state.spec(...)`). Quindi ora la ricerca si perde anche quando:

- la persona abbassa la tastiera (Back con la tastiera aperta, o il tasto della tastiera) per leggere i risultati;
- apre una chat trovata o tocca «Apri in <app>»: la tastiera scende prima che la pagina se ne vada, e tornando indietro
  la pagina è intera invece di mostrare i risultati.

Il comportamento è coerente («campo chiuso = niente filtro») ed è molto meglio dello stato rotto trovato dal collaudo
(campo chiuso, pagina filtrata, «1 risultato» senza gruppi). Però il KDoc parla solo di «Chiudi la ricerca» e del Back,
e questi casi sul tablet non sono stati provati.

**Correzione proposta (niente codice adesso):**
- scrivere nel KDoc di `ClearQueryOnClose` e nel report §5 che anche la tastiera che scende chiude il campo e quindi
  svuota la domanda;
- aggiungere al prossimo collaudo due passi: «scrivi, abbassa la tastiera, leggi i risultati» e «apri una chat trovata
  e torna indietro»;
- se dà fastidio, mandare una richiesta all'engine: un campo della barra che si chiude con la tastiera ma tiene la
  domanda in vista, oppure un modo per l'app di dire se il campo si chiude con la tastiera.

**Casi limite controllati, tutti a posto:**
- **prima composizione:** `wasOpen` nasce uguale ad `active`, quindi non svuota niente;
- **ricreazione dell'attività:** `SearchField` si salva con domanda e `active`, e `wasOpen` riparte dal valore salvato.
  Non si perde nulla, e un campo aperto resta aperto;
- **indice che passa da null a pronto:** nasce un `FluidSearchState` nuovo con lo stesso `SearchField`, `remember(this)`
  rifà `wasOpen` da `active` e non svuota;
- **campo che non si chiude mai:** se `active` non scende mai, non succede niente;
- **Back:** passa da `FluidBackHandler` → `toggle(false)` → `active = false`, che è il caso previsto.

### 2. **Non bloccante** · Il titolo della conversazione nei risultati è un bersaglio da 44 dp

**Dove:** `feature-assistant/.../history/AriaDrawer.kt:342-348`.

**Il problema.** Il titolo ora si può toccare, ma la `FluidSidebarRow` non passa `minHeight` e prende
`FluidSidebarDefaults.RowHeight` (44 dp). Tutte le altre righe toccabili del cassetto (Nuova chat, collegamenti,
conversazioni, «Elimina tutte», Impostazioni) e la nuova `DrawerHitRow` usano `ComfortableRowHeight` (48 dp, QLT-21).

**Correzione proposta:** aggiungere `minHeight = FluidSidebarDefaults.ComfortableRowHeight`. È una riga.

### 3. **Non bloccante** · Nessuna prova controlla che la pagina vera chiami `ClearQueryOnClose`

**Dove:** `FromAppsRoute.kt:117` e `FromAppsSearchUiTest.kt:196`.

**Il problema.** `liveIndexFindsEntryByTyping` chiama `state.ClearQueryOnClose()` nella sua composizione. Così prova
l'aiuto, non il suo collegamento in `FromAppsRoute`: se qualcuno toglie la riga 117, il difetto 1 del collaudo torna e
nessuna prova cade. `FromAppsRoute` non si prova da solo, perché vuole `hiltViewModel`.

**Correzione proposta:** un piccolo `rememberFromAppsSearch(index)` che fa `rememberFluidSearchState(index)` e poi
`ClearQueryOnClose()`, usato sia dalla route sia dalla prova.

### 4. **Non bloccante** · `highlightsIn` non ha prove sui casi per cui è stata scritta

**Dove:** `FromAppsRoute.kt:210-249`; prove in `FromAppsSearchUiTest.foundCardHighlightsSearchedWord`.

**Il problema.** La prova usa un solo a capo fra domanda e risposta. Restano senza prova:
- spazi o a capo multipli (`"a  b"`, `"\n\n"`), cioè il caso che giustifica la tabella `back`;
- emoji e caratteri fatti di due unità UTF-16 prima della parola trovata;
- l'evidenza nel titolo della pagina (`titleMarks`, «Pagina: …»);
- il pezzo trovato nella card di una chat: nessuna prova cerca il segno `from-apps-chat-passage-*`.

Leggendo il codice la logica è giusta:
- lo spazio si riconosce con la stessa regola di `SearchSnippets.build` (`Char.isWhitespace()`, ogni gruppo di spazi
  diventa uno spazio);
- gli indici tornano al testo giusto (`h - a + at`);
- un'evidenza non può stare a cavallo fra domanda e risposta, perché le parole non contengono spazi;
- le due unità di un'emoji non sono spazi, quindi passano una a una e non spostano niente;
- gli intervalli fuori dal pezzo vengono saltati.

Però una regressione qui non la vedrebbe nessuno.

**Correzione proposta:**
- una prova pura di `highlightsIn` con `listOf("riassumi  la\n\nmail 😀 del notaio", "…")` e il pezzo fatto come
  nell'engine, che controlla l'intervallo dopo l'emoji e dopo gli spazi doppi;
- un controllo del pezzo della chat, per esempio in `foundCardsShowTheirApp` con uno `snippet`.

### 5. **Nota** · `DrawerHitRow` con il testo grande

**Dove:** `AriaDrawer.kt:421-441`.

`FluidSidebarRow` dal 130% in su va a capo fino a 3 righe (`fluidSidebarWrapLines`). `DrawerHitRow` resta a 2 righe a
ogni grandezza del testo. TalkBack legge comunque tutto il pezzo. Il ruolo è «Pulsante» e non «Scheda» come le altre
righe: va bene, perché un passaggio trovato non è una scheda.

Il resto è a posto:
- angoli `ContinuousCornerShape(FluidRadius.Control)` e `fluidClip`;
- `fluidPressable` con le misure della riga dell'engine (12 + 16 dp, 48 dp);
- colori e tipografia presi dal tema.

La riga a mano è giustificata (`FluidSidebarRow` vuole solo un `String`). Si può chiedere all'engine una
`FluidSidebarRow` che accetti un `AnnotatedString`, così questa riga sparisce. Non serve intervenire adesso.

### 6. **Nota** · Quando l'evidenza non c'è (e non si rompe niente)

In questi casi `highlightsIn` non ritrova il pezzo e lascia il testo senza evidenza, senza errori:
- una domanda più lunga di 16 000 caratteri (`BodyChars / 2`, `PampaiSearchIndex.kt:531`) quando il pezzo cade a
  cavallo del taglio;
- il nome mostrato della chat (`chat.fileName`) diverso dal titolo indicizzato (`chat.title ?: fileName`, titolo
  dell'estratto per le chat importate). Lì il titolo resta senza evidenza;
- lo stesso pezzo ripetuto due volte nei testi: si evidenzia la prima volta che compare.

Sono casi rari e il testo resta giusto. Non serve intervenire.

### 7. **Nota** · Il ripiego in memoria evidenzia la parola intera

`InMemorySearchBackend.snippet` (il ripiego di `ConversationsRepository`) evidenzia tutta la parola. `engine-search`
evidenzia solo la parte scritta («riun» in «riunione»). Cambia solo l'aspetto, e solo nel ripiego.

### 8. **Nota** · Pulizia

In `FromAppsSearchUiTest.kt:230` e `:233` c'è `org.junit.Assert.assertEquals` scritto per intero, ma è già importato
alla riga 38.

## Controlli senza rilievi

**La gara in `PampaiSearchIndex.inQueue`.** `afterCommit` è `ConcurrentHashMap.newKeySet()` (un `KeySetView`):
- si scrive con `+=` in `enqueue...` e con `-=` in `invokeOnCompletion`;
- `ArrayList(afterCommit)` passa da `toArray()` della vista di `ConcurrentHashMap`, che non fallisce se l'insieme cambia
  mentre lo copia (si allarga o si accorcia da sola);
- `toList()` di Kotlin invece, con un solo elemento, legge `size` e poi `first()`, quindi la diagnosi del report è
  giusta e la correzione basta;
- un lavoro aggiunto dopo la copia non si aspetta, come prima.

È l'unica lettura di `afterCommit` (riga 231). Le altre collezioni concorrenti di `core-assistant` non si leggono con
`toList()`/`first()`: `AssistExecutor.operations`/`titles`, `SourceBridgePolicy.writeJobs` e le mappe di
`AssistHistoryStore`.

**`cleanSnippet`:**
- `lead` è calcolato bene;
- `replace('\n', ' ')` non cambia la lunghezza;
- gli intervalli tagliati o vuoti cadono.

Ho rifatto a mano la prova (`5..14` → `3..12`, `24..25` cade): è giusta. Anche in `InMemorySearchBackend.snippet` gli
intervalli tengono conto del «…» davanti e scartano le parole tagliate.

**`drawerHitSnippet`:** lo spostamento di uno e il filtro `1..snippet.length` sono giusti. In più
`toAnnotatedString` salta da sola gli intervalli fuori dal testo o sovrapposti.

**«Nuova chat» (`bleedHorizontally`):**
- con una larghezza senza limite non fa niente;
- da destra a sinistra resta simmetrica (`placeRelative(-px)` su una riga larga `W + 2px`);
- nella testa non c'è un ritaglio, quindi i tocchi arrivano anche nei 12 dp in più.

La prova controlla tutti e due i bordi e il campo di ricerca.

**`FoundAppLine`:**
- l'icona è decorativa (`clearAndSetSemantics {}`) e il nome si legge accanto;
- nella card della chat, che si tocca, il nome entra nella lettura della card;
- a campo vuoto non c'è.

**Accessibilità:**
- `modalOverDrawerObscuresDrawerToTalkBack` (`fluidGlassModalObscured`) non è cambiata;
- l'evidenza non è solo un colore: c'è anche il semibold;
- le icone restano decorative;
- la Promessa 6 è rispettata: le evidenze sono solo `SpanStyle`, mai link.

**Regole dell'engine:**
- nel diff non c'è nessun `RoundedCornerShape`;
- angoli con `ContinuousCornerShape`;
- colori da `MaterialTheme.colorScheme`;
- tipografia da `MaterialTheme.typography`;
- nessuna animazione nuova fuori da `fluidPressable`/`FluidMotion`.

**Prove esistenti cambiate:**
- `emptySearchKeepsEveryCardAndTag` aggiunge solo un controllo;
- `liveIndexFindsEntryByTyping` tiene tutti i controlli di prima e ne aggiunge altri.

Nessun controllo è stato indebolito.

**Prove nuove.** Sono 7:
- `snippetHighlightsReachSearchHit`
- `fts4HitCarriesHighlights`
- `searchHitTitleOpensConversation`
- `searchHitSnippetHighlightsWord`
- `newChatAlignsWithDrawerRows`
- `foundCardsShowTheirApp`
- `foundCardHighlightsSearchedWord`

Ognuna verifica davvero il comportamento: gli intervalli fino al cassetto con FTS4 vero e in memoria, il clic sul titolo,
il semibold letto dai `spanStyles`, i bordi in dp, l'app nella card con l'indice vero e il refuso. Mancano le prove dei
rilievi 3 e 4.

**Guardie:**
- il diff non tocca `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, gli schemi Room né gli `AndroidManifest.xml`;
- nessun permesso nuovo;
- i nomi `@Test` nuovi sono lunghi al massimo 31 caratteri.

## Verdetto

**SI UNISCE.**

Non ci sono rilievi bloccanti. Conviene fare prima di unire i rilievi 2 (una riga) e 3. Il rilievo 1 va scritto nel
report e controllato al prossimo collaudo. Il rilievo 4 si può fare insieme al 3.
