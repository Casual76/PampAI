# Verifica 3 · F12.pampai.6b1 «La pagina, la risposta e l'aptica» — Opus (le correzioni del giro 2)

- **Cosa ho rivisto:** il diff `9fdf885..1c58cbd` (24 file, commit `d2ec2cb` codice e prove, `1c58cbd` report e brief),
  contro i verbali del giro 2 (`F6b1-verifica2-opus.md`, `F6b1-verifica2-sonnet.md`) e il § 12 del report. Ho letto anche
  le parti su cui le correzioni si appoggiano, senza modificarle: `OperationLedger.prepare/record`,
  `PampaiToolContext.confirmSafety` (cosa scrive un «No» o un foglio scaduto), il ciclo dell'attesa in `AiOrchestrator.kt:1778–1785`,
  `AssistantState.isBusy`, `RemoteTools`/`SourceBridgePolicy` (chi chiede conferma senza essere una scrittura).
- **Cosa non ho fatto:** nessuna build e nessuna prova lanciata. Le mutazioni le ho controllate leggendo la prova e il
  codice. Non ho modificato codice e non ho fatto commit.

## Verdetto: **SI UNISCE**

Il bloccante del giro 2 è chiuso davvero. Le altre correzioni non rompono niente di quello che ho ricontrollato. Restano
quattro rilievi non bloccanti: un caso raro del «Sì» (rilievo 1) e tre ritocchi piccoli. Si possono fare nella `.6b2` o
con una riga nel report.

---

## 1. Il bloccante del giro 2: il «Sì» del foglio

**Com'è fatto ora.** `ToolReceipt.settled` (`OperationLedger.kt:97`, `:102`) vale `resultJson != null`. Tutte le strade che
chiudono una riga passano da `record` → `dao.finish`, che scrive `resultJson`, quindi `settled` è affidabile. Il raccoglitore
(`ChatViewModel.kt:795–806`) guarda solo le ricevute chiuse. `resolve` (`:999`) mette nel «Sì» le scritture aperte in quel
momento (`openWrites`). `bindYes` (`:692`) lega una scrittura che si chiude al primo «Sì» che l'aveva fra le candidate; se
nessuno l'aveva, la lega a un «Sì» senza candidate.

**L'ordine vero, passo per passo.** Riga X `DISPATCHED` → `openWrites = {X}` → foglio → «Sì» (`pendingYes = [{X}]`, un colpo)
→ X `COMPLETED` → legata, nessun colpo. Poi T fidata: `DISPATCHED` viene saltata, `COMPLETED` → nessun «Sì» la aspetta →
un colpo. È giusto.

**I casi limite che mi avete chiesto:**

| Caso | Cosa succede | Esito |
|---|---|---|
| X confermata e fallita | X legata in silenzio; T dopo suona | giusto |
| «No» al foglio, o foglio scaduto | `confirmSafety` chiude con `ERROR` (`confirmation_not_granted`); nessun «Sì», X non suona; T suona | giusto |
| Due scritture in parallelo già aperte prima del «Sì» | il legame può andare all'altra; il numero dei colpi è giusto se finiscono bene tutte e due | euristica dichiarata (§ 12.5) |
| Fidata partita **dopo** il «Sì» che si chiude **prima** di X | non è fra le candidate, quindi suona; X poi si lega | giusto |
| Riga che resta `DISPATCHED` per sempre (Stop, processo ucciso) | non si chiude mai, quindi non suona e non lega. Dopo la morte del processo entra nella `baseline` della domanda dopo (`operationId !in before`, `:795`), quindi non diventa candidata di un «Sì» nuovo. Un «Sì» rimasto in attesa lo svuota la domanda dopo (`pendingYes.clear()`) | giusto |
| Attività ricreata fra il «Sì» e l'esito | `pendingYes`, `openWrites` e il raccoglitore vivono nel ViewModel, che sopravvive alla rotazione; X si lega lo stesso. Se il ViewModel invece nasce nuovo, X è nella sua `baseline` e non suona | giusto |
| `AwaitingConfirmation` → `Working` dopo il «Sì» | `AwaitingConfirmation` è uno stato al lavoro (`AssistantState.kt:148`), quindi `pendingYes.clear()` non scatta dopo il «Sì» | giusto |

Le prove `realOrder…` (`ChatHapticsTest.kt:214–262`) seguono l'ordine vero: la riga `DISPATCHED` prima di
`AwaitingConfirmation`, poi «Sì», poi l'esito. `OperationLedgerTest.dispatchedReceiptIsNotSettled` prova `settled` sul
registro vero (Room in memoria), non sul finto. Rimane scoperto un solo caso, il rilievo 1.

## 2. Le altre correzioni: nessuna regressione

- **Il tick alla ripresa dell'engine (Opus 2).** L'engine pubblica `WaitingRateLimit(…, left)` e poi aspetta `delay(1_000)`
  anche dopo `left = 1`; non pubblica mai `0` (`AiOrchestrator.kt:1781–1785`). Quindi `secondsLeft <= 1` (`:754`) scatta una
  volta per attesa. Ogni stato nuovo cancella il lavoro (`restartTick?.cancel()`), quindi uno Stop o un errore nell'ultimo
  secondo non danno un tick in più. Se il primo stato dopo l'attesa arriva prima del secondo del ViewModel (la rete è molto
  veloce), il lavoro viene cancellato, `restartTicked` resta falso e il tick lo dà `waitTicks` all'uscita. In tutti e due i
  casi suona **un** tick. `restartTicked` si legge prima di essere azzerato (`:749–753`). Va bene. Vedi il rilievo 2 per la
  prova delle due attese.
- **`limitedByQuestion` con la cache svuotata (Opus 3).** `parents.clear()` sta dentro `flatMapLatest`. `transformLatest`
  cancella e aspetta il blocco di prima prima di far partire il nuovo, quindi nessuno scrive nella mappa mentre si
  svuota. «La versione più recente» è la più recente **fra quelle con un limite o un fallimento**: una versione riuscita
  dopo non azzera i limiti al minuto di prima. Non fa danni: «Usa …» compare solo sotto una risposta fallita, e quella è
  sempre fra le versioni contate, quindi è lei la più recente. Va bene.
- **`ChatAnnouncer` (Sonnet 5).** `repeatOnLifecycle(RESUMED)` dentro `LaunchedEffect`, e `touchExplorationOn` letto a ogni
  frase. Il flusso non tiene frasi (`MutableSharedFlow` senza replay), quindi quelle dette con la chat dietro si perdono,
  come deve essere. È montato solo in `ChatRoute.kt:197`. Va bene. Piccoli dettagli nel rilievo 3.
- **La riga del conto non più regione viva (Sonnet 4).** `clearAndSetSemantics { contentDescription = autoRetrySpoken(secondsLeft) }`
  (`ChatMessages.kt:454`) cambia ogni secondo ma non parla da sola. L'unico annuncio è quello del ViewModel alla partenza
  (`:537`). Se TalkBack rilegge il nodo a fuoco quando la descrizione cambia, si sente solo sul Tab: è già fra le cose di
  Alessio (§ 11.4 C).
- **`AutoRetryCountdown` con la domanda (Opus 5).** `run` aggiorna con `copy(secondsLeft = …)`, quindi `questionId` non si
  perde. `cancel()` toglie domanda e conto insieme. In pausa (rotazione) il conto e la domanda restano, e «Annulla» la segna
  ancora. Va bene.
- **Il resto.** `switched` con `previous?.isBusy` (Opus 4): aprire una chat fallita da riposo resta in silenzio, e la prova
  lo controlla. `WaitSpeech` contro l'ultimo valore (Sonnet 6). Le frasi `inChat` (Sonnet 1–3): la notifica tiene il
  numero, perché `inChat` vale falso di base. Il sottotitolo dell'interruttore (Opus 6). Nessuna regressione.

## 3. Le prove nuove

Ho contato 22 `@Test` nuove nel diff, come dice il report. Ho controllato quattro mutazioni del lotto leggendo prova e
codice:

- **Le ricevute aperte contate** (il difetto del giro 2) → `realOrderConfirmedDoneSoundsOnce`. Con il codice del giro 2, X
  compare prima del «Sì» e non si lega; quando diventa `COMPLETED` suona di nuovo, quindi la lista ha due `ActionConfirmed`
  e l'`assertEquals` con uno solo cade. Anche togliendo soltanto il `!receipt.settled` di `:798`, la riga `DISPATCHED` entra
  in `settledSeen` senza legarsi, e il `COMPLETED` dopo suona. Anche così cade. **Tiene.**
- **I limiti al minuto per sempre** → `LimitedProvidersTest.minuteLimitDoesNotStayForever`. Contando tutte le versioni, il
  secondo `assertEquals` riceve `{OPENROUTER, GROQ, GEMINI}` invece di `{GEMINI}`. **Tiene.**
- **Opus 4 tolto** → `newChatErrorWithSkippedStateVibrates`. Senza `previous?.isBusy`, lo stato `(Failed, 5)` dopo
  `(Working, null)` conta come cambio di conversazione e l'`Error` non suona. **Tiene.** Il filo `StandardTestDispatcher`
  rende davvero il salto di stato; `@After` chiama `resetMain`.
- **`isChangingConfigurations` sempre falso** → `ChatPageTest.rotationOnThePageKeepsCountdown`. `ON_STOP` chiamerebbe
  `cancel()` e il conto diventerebbe `null`. **Tiene.** La prova però non guarda la **ripresa** dopo la ricreazione: la
  pagina ricreata non ha il contenuto di `rule.setContent`. Va bene così, perché la ripresa la prova già `AutoRetryTest`.

Anche `AutoRetryTest.retryTapLeavesNoStaleQuestion` cadrebbe col `countdownQuestion` di prima. Le prove controllano il
comportamento, non il sorgente.

---

## Rilievi

### 1. Un «Sì» senza candidate zittisce ancora la prossima scrittura fidata — **non bloccante** (bassa)

- **Dove:** `ChatViewModel.kt:693` (il secondo ramo di `bindYes`, `pendingYes.indexOfFirst { it.isEmpty() }`) e `:999`.
- **Il problema:** un «Sì» senza candidate si lega alla **prima** scrittura che si chiude dopo di lui, qualunque sia. Il
  ramo serve per la corsa «il raccoglitore non ha ancora visto la riga aperta», ma prende anche due casi in cui la conferma
  **non** riguarda una scrittura:
  - uno strumento di un'app collegata che chiede conferma senza essere un'azione. `SourceBridgePolicy` abbassa
    `needsConfirmation` solo per i domini di `writes`; per gli altri il catalogo passa com'è (`SourceBridgePolicy.kt:41–45`),
    e la riga del registro ha `isWrite = false`;
  - in generale, un «Sì» toccato quando nella domanda non c'è nessuna scrittura aperta.

  In tutti e due i casi l'azione fidata T che arriva dopo nella stessa domanda si lega al «Sì» e non suona. È il sintomo di
  Opus 7, in un caso stretto. Oggi è raro: gli strumenti di PampAI che chiedono conferma sono tutti `isAction`, e MCP non è
  collegato.
- **La correzione:** dai a `ToolReceipt` anche `createdAtMillis` (c'è già in `OperationEntity`, senza schema nuovo). Salva
  l'ora del tocco nel «Sì» e lascia che un «Sì» senza candidate si leghi solo a una scrittura **nata prima del tocco**. La
  riga di X nasce prima del foglio, quella di T dopo. Serve una prova: «Sì» con `openWrites` vuoto, poi T `DISPATCHED` →
  `COMPLETED`, e T deve suonare. In alternativa basta una riga nel § 12.5 accanto all'euristica delle due scritture in
  parallelo.

### 2. La prova delle due attese non segue l'ordine vero, e il commento dice «un tick solo» — **non bloccante** (nit)

- **Dove:** `ChatHapticsTest.kt:268` (`secondEngineWaitTicksAgain`, con `engineRetryPause = awaitCancellation()`) e il
  commento di `waitTicks` (`ChatViewModel.kt:1385–1387`).
- **Il problema:** nel runtime il secondo dopo `WaitingRateLimit(…, 1)` passa davvero. Quindi la sequenza vera è: inizio
  della prima attesa, ripresa (il tick di `restartTick`), inizio della seconda attesa (il conto che risale), ripresa. Sono
  **quattro** `WaitTick`, non i tre della prova, e non «un tick solo per tutte e due» come dice il commento. Il
  comportamento va bene: sono due attese, ognuna con l'inizio e la ripresa, come vuole la decisione del 10/12, e fra la
  ripresa e la nuova attesa passa almeno il giro di rete, quindi non si fondono. Ma la prova copre un ordine che non
  succede, e il commento descrive un'altra regola.
- **La correzione:** riscrivi il commento («dopo una ripresa già suonata è l'inizio di un'altra attesa: un tick»). Aggiungi
  una prova col `Channel` di `engineRetryPause` che lascia passare il secondo fra le due attese: la sequenza attesa è
  `[WaitTick ×4, ReplyReady]`.

### 3. TalkBack: l'annuncio dell'errore non è sempre la frase della chat — **non bloccante** (nit)

- **Dove:** `ChatViewModel.kt:1401` (`announcementFor`).
- **Il problema:** due piccole differenze con quello che si legge nella bolla:
  - l'annuncio usa `AriaFailures.classify(current)` **senza** `limited`. Con due servizi al limite la bolla dice «Groq e
    Gemini hanno raggiunto il limite.», TalkBack invece «Gemini ha raggiunto il limite al minuto.»;
  - il limite del giorno porta «Tornano fra circa 7 min» (`durationWords`), quindi la sigla «min» che il Sonnet 4 voleva
    togliere torna nell'annuncio (e nella frase della bolla).
- **La correzione:** passa `limitedProviders.value[question]` nell'annuncio (o leggi la frase dalla bolla); fai una
  `durationWords` a parole intere per TalkBack, come `spokenWait`. Può andare nella `.6b2`.

### 4. `announcerSpeaksOnlyWithTalkBack` non prova la chat dietro — **non bloccante** (nit)

- **Dove:** `ChatBubblesTest.kt:324`.
- **Il problema:** la prova controlla solo TalkBack acceso o spento. Che con la pagina in `CREATED` o `STARTED` non parli
  nessuno è scritto nel codice (`repeatOnLifecycle(RESUMED)`, `ChatAnnouncer.kt:34`), ma nessuna prova lo controlla. Se
  qualcuno lo cambiasse in `STARTED`, tutto resterebbe verde.
- **La correzione:** una riga in più: TalkBack acceso, attività portata a `STARTED`, una frase emessa, e la lista deve
  restare vuota. Si può fare come `AssistChatAlignTest.noHapticsWithThePageBehind`.

---

## Guardie

- Room resta a v14 (`PampaiDatabase.kt:477`, `PAMPAI_DB_VERSION = 14`). Nel diff non c'è nessuno schema e nessuna
  migrazione: `settled` è un campo calcolato di `ToolReceipt`, non una colonna.
- Il sottomodulo `engine` è `9ef28de4` a tutti e due gli estremi. Nel diff non ci sono `engine/`, `engine.properties`,
  `piano.md`, `STATO.md`, manifest o permessi.
- Il worktree è pulito. Oltre a questo verbale non ho toccato niente.

## Riepilogo

| # | Gravità | Cosa |
|---|---|---|
| — | chiuso | Bloccante del giro 2: il «Sì» si lega alla ricevuta **chiusa**, un colpo solo, e la fidata dopo suona (anche con X fallita, «No», foglio scaduto, riga `DISPATCHED` per sempre, rotazione) |
| 1 | non bloccante (bassa) | Un «Sì» senza candidate (conferma non di scrittura) si lega alla prossima scrittura fidata e la zittisce |
| 2 | nit | `secondEngineWaitTicksAgain` non lascia passare il secondo della ripresa: nel runtime i tick sono 4, e il commento dice «uno solo» |
| 3 | nit | L'annuncio TalkBack dell'errore non usa `limited` e nel limite del giorno dice ancora «min» |
| 4 | nit | Nessuna prova che `ChatAnnouncer` resti zitto con la chat dietro |
