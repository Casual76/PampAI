# F12.pampai.6a · Verifica giro 3 (Sonnet 5.5) · lato utente e prove

- **Cosa ho guardato:** il diff `f4177da..02af38f` (commit di codice `eae1c12` e `02af38f`) nel worktree `f12-6a`, con le API
  dell'engine in sola lettura (`engine-ui` `FluidSearch.kt`, `FluidSidebar.kt`, `FluidWordFit.kt`, `toolbar/FluidToolbarSearch.kt`,
  `engine-search` `FluidSearchUi.kt`, `SearchRanking.kt`) e i verbali del collaudo Tab S9.
- **Metodo:** solo lettura del codice e dei verbali. Non ho fatto girare Gradle e non ho toccato il tablet: i numeri di contrasto
  qui sotto sono calcolati a mano dai colori del tema, non misurati su uno schermo.
- **Gravità:** **bloccante** = va corretto prima di unire; **non bloccante** = va annotato o corretto, ma non ferma l'unione.

---

## Verdetto: **NON SI UNISCE**

Il difetto 2 del collaudo (titolo che non apre) è chiuso bene. Il difetto 1 («Dalle app» resta filtrata) è chiuso per «Chiudi la
ricerca» e per il Back, ma la correzione ha rotto il tasto Invio della tastiera (rilievo 1), e la riga che la applica nella pagina vera non
è coperta da nessuna prova (rilievo 2).

---

## Rilievi

### 1. **bloccante** · L'Invio della tastiera svuota la ricerca di «Dalle app»
`feature-assistant/.../assist/FromAppsRoute.kt:175-181` (la funzione) e `:117` (la chiamata).

`ClearQueryOnClose` svuota la domanda ogni volta che `active` passa da vero a falso. Ma `active` diventa falso anche quando la persona
**conferma** la ricerca. Nell'engine il preset `FluidSearchSpec.search` ha `onSubmit = FluidSearchSubmit.Close`
(`FluidSearch.kt:429-436`): «l'invio chiama `onSearch` e **chiude**, lasciando la parola nel campo a riposo». Il tasto Invio della
tastiera e il tasto «Invia» passano da `fluidSearchSubmit(spec) { close() }` (`FluidToolbarSearch.kt:1651`, `:2404-2405`), e `close()`
è lo stesso `toggle(false)` della X «Chiudi la ricerca» (`:1577`, `:2319-2322`, Back compreso, `:2324`). Dal lato di `FromAppsRoute`
le due strade sono identiche: arriva solo `active = false`.

Risultato per l'utente: scrive «notaio», preme Invio sulla tastiera, la tastiera scende e la pagina **torna intera con il campo
vuoto**. Sembra che la ricerca non abbia fatto niente. Su un telefono è il gesto più comune. Il collaudo sul Tab S9 non l'ha provato (ha
provato solo la X), quindi non l'ha visto.

**Correzione proposta.** Distinguere «annulla» da «conferma» con quello che l'engine già dà: `spec.onSearch` scatta **prima** di
`onActiveChange(false)` (è sincrono, in `fluidSearchSubmit`). Nella route:
```kotlin
var submitted = false   // remember
val spec = search.spec(prompt = "Cerca nelle app").let { s ->
  s.copy(
    onSearch = { submitted = true; s.onSearch?.invoke() },
    onActiveChange = { open -> if (!open) { if (!submitted) search.query = ""; submitted = false }; search.active = open },
  )
}
```
(`FluidSearchSpec` è una `data class`: `FluidToolbarSearch.kt:336` usa già `spec.copy`.) Con un'Invio la parola resta nel campo a riposo e i
risultati restano; con X o Back la pagina torna intera. Se si preferisce non copiare la spec, il flag può stare dentro `ClearQueryOnClose`,
ma allora la funzione deve poter vedere l'invio. Oppure, se la regola voluta fosse «chiudere vuol sempre dire tornare intera», va
scritto nel brief e nel report, perché va contro il comportamento documentato dell'engine (e di Mail/Note su iOS).

### 2. **bloccante** · Nessuna prova copre la riga nella pagina vera, né l'Invio, né il tasto vero
`FromAppsSearchUiTest.kt:178-236` (`liveIndexFindsEntryByTyping`), `FromAppsRoute.kt:117`.

La prova costruisce da sé la pagina (`rememberFluidSearchState` + `state.ClearQueryOnClose()`, riga ~196) e chiude il campo con
`state.active = false` scritto a mano. Quindi:
- **Cancellando la riga 117 di `FromAppsRoute.kt` tutte le prove restano verdi**, e il difetto torna. Lo stesso errore che aveva
  lasciato passare il difetto la prima volta.
- Una versione sbagliata che svuota la domanda **a ogni** `active == false` (o a ogni cambio) passa lo stesso: è proprio quella del
  rilievo 1, e nessuna prova prova il contrario.
- Non c'è un caso che prema davvero «Chiudi la ricerca» o l'Invio.

**Correzione proposta.** Spostare la regola in una funzione che la route e la prova usano **tutte e due** (per esempio
`rememberFromAppsSearch(index)` che dà stato e spec insieme), poi due prove che passano dalla spec vera:
`spec.onActiveChange(false)` dopo `spec.onSearch()` → la domanda resta e le card trovate restano; `spec.onActiveChange(false)` senza invio →
domanda vuota e pagina intera. Meglio ancora, una prova che tocca il bottone «Chiudi la ricerca» (`SearchLabels.close`) e una che manda
`performImeAction()` sul campo.

### 3. non bloccante · Col testo grande l'estratto del cassetto può nascondere proprio la parola trovata
`AriaDrawer.kt:431-440` (`DrawerHitRow`, `maxLines = 2`).

La riga dell'engine, da scala 1,3 in su, prende fino a **3 righe** (`FluidWordFit.kt:31`, `fluidSidebarWrapLines`) e va a capo a parola
intera. `DrawerHitRow` ha sempre 2 righe con i puntini. L'engine mette la prima parola trovata a circa un terzo del pezzo
(`SearchRanking.kt`, `LeadFraction = 0.3`, su 120 caratteri: la parola comincia verso il 36° carattere). Al 100% due righe da 14 sp
sul cassetto di 360 dp contengono circa 70 caratteri e la parola si vede. Al 200% (28 sp, circa 15–17 caratteri per riga) le due righe
arrivano a circa 30–34 caratteri: **la parola in evidenza finisce sotto i puntini**. Prima del ritocco, a 130%+, la riga dell'engine
mostrava 3 righe: è un passo indietro proprio dove l'evidenza serve.

**Correzione proposta.** `maxLines = if (LocalDensity.current.fontScale >= 1.3f) 5 else 2` (o senza limite col testo grande), con una prova
a `fontScale = 2f` che controlla che la parola in semibold sia visibile (nel nodo di testo, non tagliata: `TextLayoutResult.isLineEllipsized`).

### 4. non bloccante · Il testo dell'estratto è `onSurfaceVariant`: sul vetro scuro stima circa 2,2:1
`AriaDrawer.kt:436`.

L'engine promette 4,5:1 per l'**inchiostro** del tema (`onSurface`, `FluidGlassInkOnDark #F2F2F5`) sul corpo peggiore del vetro scuro
(`#6F6F6F`, `FluidSidebar.kt`, `sidebarWorstRowBody`). `onSurfaceVariant` scuro è `#AAAAB2` (`FluidTheme.kt:832`): sul `#6F6F6F` fa circa
2,2:1 (calcolato a mano). Le altre righe della barra usano `onSurfaceVariant` solo per il dettaglio piccolo; qui è il testo principale
del risultato, e a 14 sp. Nel collaudo era tema chiaro e il vetro chiaro non è il caso peggiore, quindi non si è visto. Il caso chiaro
(`#68686E` sul corpo peggiore chiaro) va misurato anche lui.

**Correzione proposta.** Misurare nelle due modalità; se il numero è sotto 4,5:1, usare `onSurface` per il testo dell'estratto e lasciare
la distinzione «più piccolo» alla taglia (`bodyMedium`) e al rientro, non al colore. L'evidenza resta solo il peso: vedi rilievo 9.

### 5. non bloccante · «Nuova chat»: le due strisce da 12 dp ai lati probabilmente non rispondono al tocco
`AriaDrawer.kt:259`, `:298-306` (`bleedHorizontally`).

Il modificatore dice al genitore che la riga è larga W, ma la disegna larga W+24 dp spostata di −12. In Compose un figlio fuori dai
limiti del genitore non riceve i tocchi (il controllo dei limiti lo fa la coordinata più esterna, quella di questo `layout`). Quindi la
riga **si vede** sul filo delle altre, ma le due fasce da 12 dp ai lati della riga (dove nelle altre righe si tocca) non sono toccabili.
Questa è una deduzione dal codice di Compose, non una prova sul tablet. La prova `newChatAlignsWithDrawerRows` misura solo i
`boundsInRoot` del nodo semantico (che sono quelli larghi) e non tocca mai il bordo, quindi non può accorgersene. Anche il rettangolo di
messa a fuoco di TalkBack segue il nodo semantico, quindi lì va bene.

**Correzione proposta.** Aggiungere una prova che tocca a 2 dp dal bordo sinistro e destro della riga e controlla che `onNewChat`
scatti. Se fallisce: mettere «Nuova chat» come **prima riga della lista** (che ha già il margine di 8 dp) tenendo nella testa solo il
campo, oppure chiedere all'engine un `headerPadding` di `FluidDrawer` (vedi rilievo 6).

### 6. non bloccante · `DrawerHitRow`: misure uguali, semantica e testo no, e nessuna prova la confronta con la riga dell'engine
`AriaDrawer.kt:421-441`, contro `FluidSidebar.kt` (`FluidSidebarRow`).

Cosa è uguale: forma `ContinuousCornerShape(FluidRadius.Control)`, `fluidClip`, `fluidPressable(pressedScale = 0.98f)`, altezza minima
48 dp, rientro `12 dp + IndentPerLevel`, margini verticali 8 dp, stessa catena di modificatori (la scala di pressione è la stessa, il
`testTag` sta fuori come nell'altra). Cosa cambia:
- **Ruolo:** `Role.Button`; la riga del titolo sopra e tutte le altre righe del cassetto sono `Role.Tab`. Per TalkBack «pulsante» per un
  estratto è anche più giusto che «scheda», ma nella stessa lista ora ci sono due ruoli diversi per lo stesso tipo di riga.
- **Testo:** `bodyMedium` e non `bodyLarge`, `onSurfaceVariant` (rilievo 4), 2 righe fisse (rilievo 3), niente `FluidWrappedLabel` (che a testo
  grande non spezza le parole).
- Non porta `semantics { selected }`, `contextActions` né `badge`/`detail`: giusto, la riga non li usa.

**Va chiesta all'engine?** Sì, come richiesta, ma non come blocco: `FluidSidebarRow` con `label: String` non può evidenziare nulla, e
altre app avranno lo stesso bisogno (cassetto con ricerca). Proposta da mettere nel registro delle richieste: `FluidSidebarRow(label:
AnnotatedString, maxLines/..., role)` o `FluidSidebarTextRow`. Finché non c'è, la riga locale è accettabile **se** una prova la
confronta con la riga vera: stessa altezza minima, stessa `left` del testo di una riga di livello 1, stessa risposta al tocco.
Oggi `tabletDrawerShowsSearchHitsBySection` e `searchHitSnippetHighlightsWord` non le controllano: portare `heightIn(min = 48.dp)` a 24 dp o
togliere il rientro non fa fallire niente.

### 7. non bloccante · Nelle card trovate la domanda diventa uguale alla risposta
`FromAppsRoute.kt:664` (chat), `:786` (voce).

Cercando, la domanda passa da `SemiBold` a `Normal` «così l'evidenza si vede». Ma `titleSmall` e `bodyMedium` sono tutti e due 14 sp e,
con `Normal`, la domanda ha lo stesso peso, la stessa taglia e lo stesso colore (`onSurface`) della risposta sotto: la gerarchia della card
sparisce. Succede anche quando `found != null` ma non c'è nessuna parola da evidenziare (trovata solo per refuso nel titolo, pezzo non
ritrovato): resta la card piatta senza nessun vantaggio.

**Correzione proposta.** Togliere il grassetto solo se ci sono davvero intervalli da evidenziare (`bodyMarks[0].isNotEmpty()`). E per la
domanda scegliere un'evidenza che si distingua anche dal grassetto: lo `SpanStyle` di `toAnnotatedString` accetta qualsiasi stile, per
esempio `fluidSearchHighlight().copy(background = primary.copy(alpha = .18f))` solo per le righe già in grassetto, e lasciare invariata la
domanda.

### 8. non bloccante · Le prove nuove controllano meno di quel che dicono
- `foundCardsShowTheirApp` (`FromAppsSearchUiTest.kt:123`): nel test c'è **un solo gruppo** («Pampa Mail»). Una versione che mostra
  sempre il nome del primo gruppo, o l'icona sbagliata, passa. Aggiungere un secondo gruppo con un'altra app e controllare che ogni card
  abbia il suo nome.
- `foundCardHighlightsSearchedWord` (`:133`): controlla gli `spanStyles` con `SemiBold`, non il peso base. Rimettere `fontWeight =
  SemiBold` alla domanda, o lasciare tutto grassetto, non lo scopre il test sul peso (anche se, per la parola unica, i soli intervalli
  contano). E non c'è **nessuna prova** per il pezzo della chat (`from-apps-chat-passage-*`), né per il nome del file evidenziato, né per il
  titolo «Pagina: …». Il tag `from-apps-chat-passage-` non è usato in nessun test.
- `searchHitSnippetHighlightsWord` (`AriaDrawerTabletTest.kt:161`): il colore dell'evidenza (`onSurface`) non è controllato, solo
  il peso; e non c'è il caso «risultato trovato solo nel titolo» (`!bodyMatched`: l'estratto è il testo senza intervalli, e il titolo
  della conversazione non è evidenziato).
- `snippetHighlightsReachSearchHit` / `cleanSnippet` (`PampaiSearchIndexTest.kt:107`): il caso «intervallo tagliato» è colpito dal «…»
  finale: è corretto ma dimostra solo un tipo di taglio. Manca un pezzo che comincia con uno spazio e con «\n» in mezzo.
- `newChatAlignsWithDrawerRows` (`AriaDrawerTabletTest.kt:178`): buona sul filo sinistro/destro (se il `bleed` è sbagliato di 1 dp, cade), ma
  non tocca i bordi (rilievo 5) e gira solo sul tablet largo: aggiungere una variante `w360dp` e una a `fontScale = 2f`.
- `highlightsIn`: nessun caso con la domanda lunga più di `BodyChars / 2` (`PampaiSearchIndex.kt:531`, il corpo indicizzato la taglia) o
  con la domanda vuota. Qui il comportamento (nessuna evidenza) è quello giusto, ma non è provato.

### 9. nota · L'evidenza nelle card è solo un cambio di peso, e salta con «Testo in grassetto» di Android
`FromAppsRoute.kt` (domanda, risposta, titolo: tutti `onSurface`, stesso colore dell'evidenza `onSurface`). Nel cassetto e nel pezzo della chat il
corpo è grigio e l'evidenza lo schiarisce (peso e colore), nelle card della voce il colore è lo stesso, quindi resta solo il peso. Con la
opzione di sistema «Testo in grassetto» tutto il testo è già pesante e l'evidenza si perde. Non è un difetto di questa modifica (è la
scelta dell'engine, `fluidSearchHighlight` dice «non solo il colore»); lo segno perché il collaudo non lo ha provato.

### 10. nota · Il nome dell'app nella card è su una riga sola
`FromAppsRoute.kt:617`. A 200% e su un telefono stretto (320 dp) un nome lungo viene tagliato con i puntini; TalkBack lo legge intero
(l'icona è nascosta ai servizi di accessibilità con `clearAndSetSemantics`, giusto). Consentire due righe col testo grande.

### 11. nota · `highlightsIn` con il backend in memoria
`InMemorySearchBackend` non appiattisce gli a capo nel pezzo (a differenza di `SearchSnippets.build`); `highlightsIn` non lo ritrova e
lascia i testi senza evidenza. Succede solo nelle prove con `FluidPampaiSearchBackends.inMemory()`, mai in produzione, e il
comportamento è quello giusto (nessuna evidenza al posto di un'evidenza sbagliata). Nessuna azione.

### 12. nota · Restano aperti, e non sono in questo diff, quattro punti del collaudo visivo
Dal verbale `F6a-qa-tabs9-visivo.md`: i cinque collegamenti che restano durante la ricerca nel cassetto (04), il vetro del cassetto che lascia
vedere la Perla tagliata (02), le due «X» nella barra di «Dalle app» (07), i due stili di campo di ricerca (G8). Se sono stati rimandati
di proposito, va scritto nel report; il report oggi (sezione 5) non lo dice per tutti.

---

## Risposte alle tue quattro domande

**1. Difetti chiusi davvero?**

| Modo di arrivarci | «Dalle app» filtrata | Titolo che apre |
|---|---|---|
| X «Chiudi la ricerca» | chiuso | — |
| Back (`FluidBackHandler` → `close()`) | chiuso | — |
| **Invio della tastiera** | **rotto: svuota** (rilievo 1) | — |
| Rotazione a campo aperto (`SearchField.Saver` salva domanda e `active`) | chiuso | — |
| Uscita e ritorno (stesso Saver) | chiuso | — |
| Domanda cancellata a mano (cerchio) | invariato, corretto | — |
| Titolo toccato (`actions.open`, chiude il cassetto) | — | chiuso; la prova è valida: se il titolo usasse `openHit` fallirebbe, perché `openHit` di prova è vuoto |

**2. Ritocchi visivi.** Evidenza: corretta come intervalli (`cleanSnippet`, `drawerHitSnippet`, `highlightsIn` fanno i conti giusti,
li ho riscontrati a mano sui casi della prova e su `SearchSnippets.build`); tre problemi: testo grande (3), contrasto scuro (4),
evidenza solo di peso (9). «Nuova chat»: allineata a vista, tocco ai bordi da verificare (5). App nelle card: semantica giusta
(icona nascosta, nome letto), da allargare a due righe (10); prova con un solo gruppo (8).

**3. `DrawerHitRow`.** Rilievo 6. Misure e pressione uguali, ruolo e testo diversi, nessuna prova di confronto; chiedere all'engine una riga
con `AnnotatedString` e intanto aggiungere la prova.

**4. Prove.** Rilievi 2 e 8. Una modifica sbagliata che le fa passare lo stesso: togliere `FromAppsRoute.kt:117`; svuotare la domanda a
ogni chiusura (anche con Invio); mostrare sempre il primo gruppo nelle card; togliere il rientro o abbassare l'altezza di `DrawerHitRow`.

---

## Cose verificate e a posto
- `eae1c12` `inQueue`: `ArrayList(afterCommit)` usa `toArray()` della `ConcurrentHashMap.newKeySet()`: regge i lavori che finiscono durante
  la copia. Correzione giusta del `NoSuchElementException`.
- `SearchHit.snippetHighlights` ha un valore di serie vuoto: le chiamate esistenti non si rompono.
- Titolo del cassetto: `FluidSidebarRow` con `actions.open`, stesso gesto delle conversazioni; la chiave `hits-h-$id` e il `testTag` sono unici.
- `highlightsIn` e `cleanSnippet`: gli indici tornano nei casi con spazi doppi, a capo e «…» ai bordi; un pezzo non ritrovato lascia i testi
  senza evidenza (mai un'evidenza sbagliata). Nessun testo delle chat nelle tracce.
- `bleedHorizontally`: guarda il caso senza larghezza limitata e usa `placeRelative` (regge anche da destra a sinistra).
