# Verifica 2 · F12.pampai.6b1 «La pagina, la risposta e l'aptica» — Opus (le correzioni del giro 1)

- **Cosa ho rivisto:** il diff `0dcfdab..9b8f2e8` (33 file, due commit: `65553cd` codice e prove, `9b8f2e8` report e brief),
  contro i due verbali del giro 1 (`F6b1-verifica1-opus.md`, `F6b1-verifica1-sonnet.md`), il § 11 di `F6b1-report.md` e il
  brief, § 7.5 nuovo compreso. Dove le correzioni si appoggiano ad altro ho letto anche quello: l'engine R36 in sola lettura
  (`AiOrchestrator.kt`, il ciclo dell'attesa e l'ordine fra preparazione e conferma degli strumenti; `FluidAssistantHaptics.kt`)
  e il runtime di PampAI (`AssistantRuntime.selectConversation/track`, `AssistantEngine`, `OperationLedger`,
  `ConversationsRepository.observeMessages`).
- **Cosa non ho fatto:** nessuna build, nessuna prova lanciata, nessun dispositivo. Le mutazioni le ho controllate leggendo
  la prova e il codice, non rilanciandole. Non ho modificato codice e non ho fatto commit.

## Verdetto: **NON SI UNISCE**

Quasi tutto il giro 1 è chiuso bene, e le due parti più difficili sono fatte con cura: la pausa del riprovo alla rotazione
e il `MessageSlot` con un solo `AnimatedContent`. Ma la correzione di Opus 7 (il «Sì» del foglio) **rompe** una cosa che
al giro 1 funzionava. Ogni azione confermata col «Sì» (una sveglia, un promemoria, un evento) ora vibra **due volte**. In più
l'azione fidata dopo resta zitta, cioè il difetto che la correzione doveva togliere c'è ancora. Le prove non lo vedono,
perché nel finto la ricevuta compare solo dopo il «Sì», mentre nel runtime vero compare prima (rilievo 1). La correzione
costa poche righe. Gli altri rilievi sono non bloccanti; il 2 conviene chiuderlo insieme, perché tocca proprio la regola
nuova del 10/12.

---

## Rilievi

### 1. Il «Sì» del foglio vibra due volte e zittisce ancora l'azione fidata dopo — **bloccante** (regressione)

- **Dove:** `feature-assistant/.../chat/ChatViewModel.kt:716–745` (il raccoglitore delle ricevute, `appeared`/`closed`)
  e `:931–934` (`resolve`). La causa sta nell'ordine del runtime: `AiOrchestrator.kt:2070–2072` chiama
  `prepareToolExecution` **prima** di `tool.run`. `OperationLedger.prepare` scrive la riga `DISPATCHED` e la conferma con
  un commit (`OperationLedger.kt:47–49`). La conferma invece sta **dentro** `tool.run` (`ctx.confirm`, per esempio
  `ClockTools.kt:133`). `observeMessages` legge anche la tabella delle operazioni (`ConversationsRepository.kt:361–371`),
  quindi la riga diventa subito una ricevuta del messaggio, con l'esito provvisorio `UNCERTAIN` (`OperationLedger.kt:95`).
- **Il problema:** la ricevuta dell'azione da confermare X compare **prima** del «Sì». Ecco cosa succede col codice di
  adesso:
  1. compare X `DISPATCHED`: `appeared.add(X)` è vero, ma `confirmedActions` vale 0, quindi X non si lega a niente. Non è
     riuscita, quindi non si chiude;
  2. la persona tocca «Sì»: `confirmedActions = 1`, e suona `ActionConfirmed`;
  3. X diventa `COMPLETED`: X è già in `appeared`, quindi non si lega; l'esito è riuscito, quindi suona **di nuovo**
     `ActionConfirmed`. Sono due colpi per la stessa azione;
  4. `confirmedActions` resta a 1. La prossima azione fidata T della stessa domanda si lega al «Sì» appena compare
     (`DISPATCHED`) e non suona mai. È ancora il difetto di Opus 7, e c'è anche quando X fallisce.

  Il codice del giro 1 contava solo le ricevute riuscite, quindi il caso più comune (X confermata e riuscita: un colpo
  solo) era giusto. Le prove `yesInSheetAndReceiptSoundOnce` e `yesThenFailedActionKeepsTheNext` passano, perché la
  `ChatVmFixture` scrive la ricevuta solo dopo `resolve` e già con l'esito finale. Il report (§ 11.7) dice «il registro
  scrive la ricevuta prima di eseguire lo strumento» proprio per giustificare la scelta. È vero, ma la scrive anche prima
  della **conferma**, e da qui nasce il difetto.
- **La correzione:** contare solo le ricevute **finali**. In `core-assistant` dai a `ToolReceipt` un campo che dice se
  l'esito è arrivato (`resultJson != null`, cioè non più `DISPATCHED`). Il «Sì» si lega alla prima ricevuta di scrittura
  che diventa finale dopo di lui, con qualunque esito, e quella non suona. Le altre suonano quando diventano finali e
  riuscite. Servono tre prove, che partono dall'ordine vero: la riga `DISPATCHED` prima di `AwaitingConfirmation`, poi
  «Sì», poi `COMPLETED`. (a) Deve suonare **un** `ActionConfirmed`. (b) Un'azione fidata dopo, prima `DISPATCHED` e poi
  `COMPLETED`, suona. (c) Lo stesso con X che finisce `ERROR`. Una nota per il report: con due scritture in parallelo nello
  stesso giro il legame resta un'euristica.

### 2. La seconda attesa dell'engine non vibra, e il tick «Aria riprova» arriva col primo testo — **non bloccante** (da chiudere col n. 1)

- **Dove:** `ChatViewModel.kt:1318–1323` (`waitTicks`). Nell'engine: `AiOrchestrator.kt:1778–1785`.
- **Il problema:** finito il conto dell'attesa (`left` arriva a 0), l'engine riprova la chiamata **senza pubblicare uno
  stato**. Lo stato resta `WaitingRateLimit(…, 1)` per tutta la nuova richiesta. Questo ha due effetti:
  - se la richiesta ripresa trova di nuovo il limite e l'engine aspetta una seconda volta, lo stato passa da
    `WaitingRateLimit(1)` a `WaitingRateLimit(60)`. `waitTicks` vede due attese di fila e non dà niente. Si perdono il
    tick «riprova» della prima attesa e il tick «comincia» della seconda. Il § 6.3 parla proprio di «due attese
    dell'engine». `LiveQuestionFacts` (`AutoRetry.kt:78`) e `WaitSpeech` (`AnswerHeader.kt:183`) usano già la regola «il
    conto riparte più in alto = attesa nuova»; `waitTicks` no, quindi le tre parti contano le attese in modi diversi;
  - il tick «quando Aria riprova» arriva solo col primo stato al lavoro dopo l'attesa. Di solito è `Answering`, dopo 24
    caratteri o 150 ms di testo, quindi il tick cade quando arriva la risposta, non quando la domanda riparte. Col copione
    `limite_breve` il registro mostrerà comunque due `WaitTick`, quindi il collaudo non lo nota.
- **La correzione:** in `waitTicks` aggiungi il caso `current is WaitingRateLimit && before is WaitingRateLimit &&
  current.secondsLeft > before.secondsLeft`, che dà un tick solo (vale per la ripresa e per l'attesa nuova insieme). La
  prova va in `ChatHapticsTest`: attesa 3…1, poi 60…1, poi `answering`, poi `done` deve dare `[WaitTick, WaitTick, WaitTick,
  ReplyReady]`. Sul momento del tick «riprova» basta una riga nel brief § 7.5 e nel report («arriva col primo segno della
  risposta ripresa»). In alternativa si chiede all'engine uno stato `Working` alla ripresa, ma quella è una richiesta R.

### 3. I servizi al limite letti dai run salvati non hanno nessuna prova — **non bloccante**

- **Dove:** `ChatViewModel.kt:626–652` (`limitedProviders`, `limitedByQuestion`).
- **Il problema:** il codice mi sembra giusto. Raggruppa per domanda (`message.parentId`), quindi prende anche le versioni
  sorelle. Conta solo i cambi `RATE_LIMITED` e i fallimenti che `AriaFailures.classify` chiama limite. Una risposta chiusa
  la rilegge una volta sola (`parents`). Però è la parte nuova più delicata di Sonnet 4, e la tabella del report porta come
  prova solo `AriaFailuresTest.severalLimitedOnlyWhenTrue`, che prova la frase con la lista già pronta. Nessuna prova
  monta la lettura dei run. Se si rompe il raggruppamento per domanda, o il filtro sul motivo del cambio, «Usa ‹servizio›»
  torna a rimbalzare e tutte le prove restano verdi. C'è anche un effetto da sapere. L'insieme comprende i limiti **al
  minuto** di qualunque versione della domanda, per sempre. Un limite al minuto di Gemini in una versione di dieci minuti
  prima toglie per sempre «Usa Gemini» a quella domanda, anche quando Gemini si è già ripreso. È raro, e oggi «Usa …»
  compare solo per il limite del giorno o di tipo non noto, ma va scritto nel report.
- **La correzione:** una prova in `AutoRetryTest`, o in un file nuovo, con i `runs` della `ChatVmFixture`. Domanda 10;
  risposta 11 fallita per il limite del giorno di Groq; risposta 12, sorella, fallita per il limite di Gemini; un cambio
  `SERVER` da OpenRouter. Deve uscire `limitedProviders.value[10] == {GROQ, GEMINI}`, senza OpenRouter. Facoltativo:
  contare solo i limiti del giorno e di tipo non noto, oppure solo l'ultima versione fallita.

### 4. Il primo stato in silenzio può zittire l'errore della prima domanda di una chat nuova — **non bloccante** (bassa)

- **Dove:** `ChatViewModel.kt:688` (`switched = !first && app != seenApp && !(seenApp == null && current.isBusy)`).
- **Il problema:** l'eccezione per la chat nuova vale solo se lo stato che arriva insieme al nuovo id è **al lavoro**. Lo
  `StateFlow` però può saltare stati. Se il raccoglitore vede `(Working, null)` e poi direttamente `(Failed, id)`, conta un
  cambio di conversazione. Così l'`Error` della prima domanda non suona, e `considerAutoRetry` non parte. Succede quando
  l'errore arriva in fretta e il filo principale è occupato a comporre la chat nuova. Il caso tipico è `NO_KEYS`, che
  l'orchestratore lancia prima di qualunque chiamata (`AiOrchestrator.kt:541, 585`). Il copione `senza_chiave` non lo
  riproduce: lancia dal servizio finto, quindi dopo uno stato `Working`.
- **La correzione:** `!(seenApp == null && (current.isBusy || previous?.isBusy == true))`. Se prima si vedeva una domanda
  al lavoro, il passaggio da nessun id al suo è la stessa conversazione. Aprire una chat finita dalla pagina della chat
  nuova (prima `Idle`) resta in silenzio. La prova va in `ChatHapticsTest`: fixture senza conversazione, `working()`, poi
  in un colpo `showConversation(5)` e `Failed`; deve suonare `Error` una volta.

### 5. `countdownQuestion` resta vecchio dopo «Riprova», una domanda nuova o uno stato al lavoro — **non bloccante** (nit)

- **Dove:** `ChatViewModel.kt:493, 530`. Lo azzerano solo `cancelAutoRetry`, `onFire`, `onChatHidden`, `open` e
  `newConversation`. Non lo azzerano `regenerate` (`:1201`), `send` (`:783`), `editAndResend` (`:1171`) e lo stop dal
  raccoglitore (`:701`).
- **Il problema:** oggi non fa danni. «Annulla» si vede solo col conto attivo, e `start` riscrive il valore. Però sono due
  stati che devono andare insieme e stanno in due posti, e un domani un'altra strada verso `cancelAutoRetry` segnerebbe la
  domanda sbagliata come già riprovata.
- **La correzione:** metti la domanda dentro `AutoRetryCountdown` (o dentro `AutoRetryClock`), così `cancel()` la toglie
  insieme al conto.

### 6. Il sottotitolo di «Vibrazione mentre scrive» non dice che ora comanda anche le attese — **non bloccante** (nit)

- **Dove:** `feature-assistant/.../settings/AssistantSettingsItems.kt:216–221`.
- **Il problema:** con la decisione del 10/12 l'interruttore spegne anche i due tick d'attesa, ma la riga dice solo «Un
  tocco leggero mentre arriva la risposta.». Chi lo spegne per non sentire i tick del testo non sa che spegne anche quelli
  dell'attesa.
- **La correzione:** per esempio «Un tocco leggero mentre arriva la risposta e quando Aria aspetta un servizio.». La frase
  la decide Alessio; può andare nella `.6b2`.

### 7. La rotazione è provata nel ViewModel, non nella pagina — **non bloccante** (nit)

- **Dove:** `ChatRoute.kt:136–146` (`findActivity()`, `isChangingConfigurations`); la prova è
  `AutoRetryTest.rotationKeepsTheCountdown`.
- **Il problema:** la prova chiama `onChatHidden(changingConfigurations = true)` a mano. Il pezzo che può rompersi davvero è
  la lettura di `isChangingConfigurations` dentro `ON_STOP` e `onDispose` di `ChatRoute`, e quello non lo prova nessuno. Ho
  letto il codice e l'ordine è giusto: `ON_STOP` mette in pausa, `onDispose` non fa niente, la nuova attività in `STARTED`
  chiama `resume`. Resta comunque solo il collaudo (passo 5).
- **La correzione:** facoltativa. Una prova Robolectric con `ActivityScenario.recreate()` su `ChatRoute` montata: il conto
  c'è ancora dopo la ricreazione. Altrimenti basta il passo del collaudo, che c'è già.

---

## Il giro 1, rilievo per rilievo (guardando il codice)

| Rilievo | Stato | Cosa ho visto nel codice |
|---|---|---|
| **Opus 1 / Sonnet 1** — rotazione | **chiuso** | `hold()`/`resume()` (`AutoRetry.kt:140–154`): la pausa tiene `fire`, `resume` riparte da `secondsLeft`, `cancel` azzera tutto. `onChatHidden(changing)` (`ChatViewModel.kt:845–851`). L'ordine `ON_STOP` → `onDispose` → nuovo `STARTED` è giusto. L'unico riprovo si consuma solo in `onFire`, se scatta davvero (`:534`), o con «Annulla» (`:499–503`). Rilievi 5 e 7 |
| **Opus 2 / Sonnet 5** — frasi del limite | **chiuso** | `AriaFailures.text(failure, limited, autoRetrying)`: «Puoi riprovare fra …», mai «per un minuto», `waitWords` anche nella riga del conto e nella riga di stato; col conto sotto nessun numero (`ChatMessages.kt:286`); «Annulla il riprovo»; `NO_KEYS` con «Apri le chiavi». La notifica resta col testo pieno (`autoRetrying` falso di base) |
| **Opus 3 / Sonnet 2** — taglio | **chiuso** | Vedi «Le parti delicate» |
| **Opus 4** — «Dalle app» dietro | **chiuso** | `AssistFileChatRoute.kt:155–161`; `wasBusy` si aggiorna sempre; la prova monta la pagina in `CREATED` |
| **Opus 5** — consiglio del modello | **chiuso** | `tipHere` a falso in `open` (solo se cambia conversazione) e in `newConversation`; `temporaryOpen` guarda la conversazione aperta o la prossima temporanea |
| **Opus 6** — risposta fallita vecchia | **chiuso** | `lastOrNull { ASSISTANT }?.takeIf { FAILED }` (`:522`) |
| **Opus 7** — «Sì» e azione fallita | **riaperto** | Rilievo 1: nel runtime vero la ricevuta compare prima del «Sì» |
| **Opus 8** — tracker e `reset()` | **chiuso** | Il raccoglitore guarda `(stato posseduto, track.app)`: dopo un cambio il tracker riceve lo stato ma non suona, e `considerAutoRetry` non parte (`before = null`). Rilievo 4 per un caso al bordo |
| **Opus 9** — prove sul sorgente | **chiuso in gran parte** | Il riprovo confronta l'`AssistantRequest` vera; `StrictToolExecutionTest` su «Rigenera» col motore vero; la tastiera con `IndexForKey`; i vetri con `rememberRootGlass`. Restano strutturali, come dichiarato, il seguito, `imePadding` e il titolo `None`; § 9.1.5 resta al collaudo |
| **Opus 10** — KDoc | **chiuso** | `RegistryBuilder.kt:44` |
| **Sonnet 3** — «Gratis» senza dati | **chiuso** | `modelCost` (`ExactModelPicker.kt:62–68`): «Prezzo non noto» senza dati, «Gratis» solo per un modello gratuito o del catalogo di Groq/Gemini |
| **Sonnet 4** — «Usa» che rimbalza | **chiuso nel codice, senza prova** | `limitedProviders` più `tried`, che esclude i servizi al limite (`ChatMessages.kt:283–284`, `FailureActions.kt:51`); la frase conta solo i servizi davvero al limite. Rilievo 3 |
| **Sonnet 6** — TalkBack | **chiuso** (semantica) | `WaitSpeech` ha `contentKey = slot`, quindi resta vivo per tutta l'attesa; il conto ha una frase ferma con `remember(messageId)`. Cosa dice davvero TalkBack si sente solo sul Tab |
| **Sonnet 7** — raffica alla ricomposizione | **chiuso** | `ReplyTicker.skip` sul primo valore non nullo (`ReplyHaptics.kt:95–104`) |
| **Sonnet 8** — nome di «Riduci animazioni» | **al collaudo** | Come dichiarato (§ 11.3) |
| **Sonnet 9** — ritmo dell'attesa | **chiuso con rilievo** | Decisione del 10/12 applicata: il filtro dei `WaitTick` dell'engine, `waitTicks`, i due tick del conto, il cancello dell'interruttore in `ReplyHaptics.kt:65`. Rilievo 2 |
| **M1–M6** | **chiuse** | Vedi «Le prove nuove» |
| **M7** | **chiusa** | Il ciclo di scadenza è tolto: il ciclo dopo (`ReplyTicker.kt:75`) toglie già tutti i dovuti passati; `ticksStopWithin500msOfLastPiece` resta |

## Le parti delicate

**La pausa del riprovo.** È giusta. `hold()` esce subito se non c'è un conto, quindi il secondo `onChatHidden(true)` da
`onDispose` non fa niente. `held` lo azzera solo `resume` o `cancel`. `onFire` tiene ancora i tre controlli (`chatVisible`,
la conversazione, `!isBusy`) e consuma il riprovo solo se scatta. Uno stato al lavoro durante la pausa (una domanda nuova
dall'overlay sulla stessa chat) chiama `cancel()` dal raccoglitore, e `resume` poi non trova niente. Un'uscita vera (Home,
un'altra pagina, `isChangingConfigurations` falso) ferma il conto senza consumarlo. «Riprova» a mano, se fallisce di nuovo
col limite, fa ripartire il conto, come dice il collaudo. Il secondo che si perde alla ripresa (si riparte dal valore
mostrato) è al più uno, e va bene.

**`MessageSlot`.** I due difetti trovati dall'implementatore sono corretti davvero:
- il taglio si legge con `rememberUpdatedState`. L'aggiornamento avviene nella stessa composizione in cui cambia
  `targetState`, prima che `AnimatedContent` chiami `transitionSpec`, quindi la prima freccia dopo «Rigenera» legge
  `cut = false` e sfuma;
- c'è una sola chiamata a `content` nel figlio, nello stesso punto per la versione che entra e per quella che esce. Il
  figlio che resta (la risposta che smette di essere `STREAMING`) si ricompone senza perdere quello che ricorda.

La versione che esce col taglio non si disegna, quindi le due versioni non sono mai insieme. `slotCuts` (`PENDING` o
`STREAMING`) non tocca le domande: le domande nascono `DONE` (`ConversationsRepository.kt:960`), quindi «Modifica e rinvia»
sfuma come prima. La risposta di prima non cambia più ramo quando parte la domanda dopo. Due casi al bordo, accettabili: una
freccia verso una versione ancora in scrittura taglia, invece di sfumare; un messaggio rimasto `STREAMING` dopo un crash
taglia sempre.

**I servizi al limite.** Vedi il rilievo 3. Lo stato vive in `viewModelScope` con `Eagerly`, e la mappa `parents` non si
svuota mai: cresce coi messaggi falliti o cambiati delle chat aperte. È poco, ma la si può svuotare a ogni cambio di
conversazione.

**Il tracker e il primo stato.** È giusto per le strade che il rilievo Opus 8 temeva: notifica, overlay, apertura senza
`reset()`. Lo prova `backToFinishedChatWithoutReset`, che col codice del giro 1 cadrebbe. Resta il caso al bordo del
rilievo 4.

**Il tick d'attesa e la fusione con l'errore.** L'`Error` parte subito dal raccoglitore. Il `WaitTick` d'inizio del conto
parte dopo la lettura del messaggio da Room (`considerAutoRetry`), quindi si fonde solo se la lettura dura meno di 70 ms.
Il brief accetta tutti e due i casi. Il `WaitTick` passa dal cancello dell'interruttore (`currentTicks`), mentre `Error` e
`ReplyReady` no. Per le attese dell'engine vedi il rilievo 2.

## Regressioni rispetto al giro 1

- **Sì:** il rilievo 1 (doppio `ActionConfirmed` per ogni azione confermata).
- **No**, nelle altre cose che ho ricontrollato: il cambio immediato col moto ridotto (ora transizioni nulle, con la versione
  che esce non disegnata), i tick che si fermano entro mezzo secondo senza il ciclo di scadenza, l'azione fidata senza
  foglio (prima `DISPATCHED` poi `COMPLETED`: un colpo), il primo stato del ViewModel che non suona, la notifica che usa
  ancora la frase con l'attesa, la card della sessione che passa `AssistantTexts.limited`. Nessun altro posto di PampAI
  suona `WaitTick`: l'overlay dell'engine, che ne darebbe uno al secondo, PampAI non lo usa.

## Le prove nuove

Nel complesso verificano il comportamento, non il sorgente. Gli accoppiamenti con le mutazioni che ho controllato leggendo:

- **M1** (distacco a 100 ms) → `ReplyTickerTest.groqPaceTicksAtFullRate`: `assertEquals(84L, gaps.min())` cade subito, e
  la media ≤ 90 ms cade anche lei. **Tiene.**
- **M2** (`cut = false` nella pagina) → `ChatPageTest.regenerateCutsOnThePage`: senza taglio il crossfade tiene «Risposta
  vecchia» e «Risposta nuova» insieme per qualche fotogramma, quindi `together > 0`. È montata sulla `ChatRoute` vera.
  **Tiene.**
- **M3** (`immediate = false`) → `ReplyHapticsTest.reducedMotionOnTicksAtOnce`: senza `immediate` il primo dovuto è dopo
  il ritardo dell'arrivo (250 ms), oltre i 32 ms della prova. **Tiene.**
- **M4** (`STARTED`) → `ReplyHapticsTest.startedButNotResumedPlaysNothing`: con `STARTED` suonerebbero `ReplyReady` ed
  `Error`, e la traccia non sarebbe vuota. **Tiene.**

Anche `backToFinishedChatWithoutReset` e `AssistChatAlignTest.noHapticsWithThePageBehind` cadrebbero col codice di prima.
I buchi sono tre: le prove del «Sì» con l'ordine finto delle ricevute (rilievo 1), le attese dell'engine di fila (rilievo 2)
e `limitedProviders` (rilievo 3). Non ho contato a mano le 25 prove nuove.

## Guardie

- Room resta a v14 (`PampaiDatabase.kt:477`); nel diff non c'è nessuno schema e nessuna migrazione.
- Il sottomodulo `engine` è `9ef28de4` a tutti e due gli estremi del diff; nel diff non ci sono `engine/`,
  `engine.properties`, `piano.md`, `STATO.md`, manifest o permessi.
- I copioni nuovi (`chiave`, `rete`, `senza_chiave`) stanno solo in `app/src/diProva`, senza rete e senza chiavi vere.
- Non ho toccato altri file del worktree: oltre a questo verbale c'è solo quello dell'altro revisore (`F6b1-verifica2-sonnet.md`).

## Riepilogo

| # | Gravità | Cosa |
|---|---|---|
| 1 | **bloccante** | Il «Sì» del foglio vibra due volte, e l'azione fidata dopo resta zitta: la ricevuta compare prima della conferma |
| 2 | non bloccante (con l'1) | La seconda attesa dell'engine non vibra; il tick «riprova» arriva col primo testo |
| 3 | non bloccante | `limitedProviders` (run salvati e versioni sorelle) senza nessuna prova; i limiti al minuto restano per sempre |
| 4 | non bloccante (bassa) | Chat nuova: se lo stato salta, l'errore della prima domanda può non vibrare |
| 5 | nit | `countdownQuestion` resta vecchio fuori da `AutoRetryClock` |
| 6 | nit | Il sottotitolo dell'interruttore non dice delle attese |
| 7 | nit | La rotazione è provata nel ViewModel, non nella `ChatRoute` |
