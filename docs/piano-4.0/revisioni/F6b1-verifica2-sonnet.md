# F12.pampai.6b1 — Verifica 2 (taglio: quello che vede e sente l'utente, e il collaudo)

- **Ramo:** `f12/6b1-pagina-risposta-aptica`, diff `0dcfdab..9b8f2e8` (correzioni del giro 1 + report + brief § 7.5), `engine/` a `9ef28de4`.
- **Chi:** revisore indipendente (Sonnet 5.5), giro 2. Non ho modificato codice e non ho fatto commit.
- **Come ho lavorato:** ho letto i miei rilievi del giro 1, il § 11 del report e il § 7.5 del brief, e poi il codice e le prove
  toccate (`AriaFailures`, `AssistantTexts`, `ChatMessages`, `AnswerHeader`, `AutoRetry`, `ChatViewModel`, `ReplyHaptics`,
  `ExactModelPicker`, `ChatRoute`, `ScriptedProvider`, e le prove di bolle, aptica, riprovo, modelli, frasi).
  **Non ho eseguito niente** (né prove, né app, né Gradle: le build pesanti vanno sulla VM). Le «mutazioni» qui sotto sono
  fatte **leggendo**: dico quale prova cadrebbe e quale no, e va confermato lanciandole. Dove non sono sicuro lo scrivo.

## Verdetto: **SI UNISCE**

Nessun difetto che rompa dati, sicurezza, permessi o le decisioni di Alessio. La decisione del 10/12 sull'aptica d'attesa è
fatta come scritta; i miei rilievi 1–7 del giro 1 sono chiusi nel codice; le sei mutazioni M1–M6 sono prese dalle prove nuove.

**Ma prima della finestra sul Tab** conviene sistemare quattro cose che costano poco: i documenti ancora vecchi (rilievo 10, perché
un agente che segue il brief proverebbe la cosa sbagliata), la frase che dice un'attesa ormai falsa (rilievo 1), le due-tre
prove che mancano (rilievo 8) e soprattutto **il copione del collaudo, che così com'è non sta in 20–25 minuti** (rilievo 11).
Nessuno di questi è bloccante.

---

## A. Frasi, TalkBack, aptica

### 1. La frase del limite dice un'attesa che può essere già falsa — non bloccante (media)
- **Dove:** `ChatMessages.kt:284-286` (`autoRetrying = autoRetry != null`), `AriaFailures.kt:146,151,164`.
- **Cosa succede:** la frase sotto la risposta porta il numero («Puoi riprovare fra 1 min 15 s.») solo quando il conto del
  riprovo non c'è. Ma il numero è quello **del momento del fallimento** (`failure.retryAfterSec` dello stato vivo) e non scende.
  Tre casi in cui la persona lo legge sbagliato:
  1. **«Annulla» a 20 s dalla fine:** la riga del conto sparisce e la frase si allunga con «Puoi riprovare fra 1 min 15 s.»: sono 20 s, non 75.
  2. **Home e ritorno** (il conto si ferma davvero, `ChatViewModel.kt:845`): dopo due minuti la frase dice ancora «fra 1 min 15 s».
  3. **I primi istanti:** il conto parte dopo una lettura del database (`considerAutoRetry`, `ChatViewModel.kt:517`), quindi per qualche
     fotogramma la frase ha ancora la coda con il numero e poi si accorcia di colpo (salto di layout).
- **Correzione:** il numero nella frase solo se la risposta è appena arrivata, oppure dopo «Annulla»/Home dire «Puoi riprovare fra poco.»
  (come già fa la risposta salvata, dove `retryAfterSec` è null). Per il salto: decidere «senza numero» dalla regola del riprovo
  (`AutoRetryPolicy.delaySec(...) != null`) invece di aspettare che il conto esista.

### 2. «Sono al limite Groq e Gemini.» si legge male e il numero vale per uno solo — non bloccante (media)
- **Dove:** `AriaFailures.kt:147`.
- **Problema:** «Sono al limite Groq e Gemini» sembra che sia Aria a essere al limite (Aria parla in prima persona in tutta l'app).
  E se dopo c'è «Puoi riprovare fra 37 s.» (`:146`), 37 s è l'attesa dell'**ultimo** servizio: Groq, al limite del giorno, non torna in 37 s.
- **Correzione:** «Groq e Gemini hanno raggiunto il limite.» (la stessa forma della frase singola) e per due o più servizi niente numero:
  «Puoi riprovare più tardi.» Le prove `severalTriedNamesThemAll` e `severalLimitedOnlyWhenTrue` vanno ritoccate di conseguenza.

### 3. Piccoli ritocchi di parole — non bloccante (bassa)
- **Il limite del giorno non spiega il tasto** (`AriaFailures.kt:152-154`): «Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 7 min.»
  e sotto «Apri le chiavi»: perché? Aggiungere cosa fare: «…Puoi aspettare, o aggiungere un altro servizio.» Lo stesso con `NO_KEYS`, che invece è chiaro
  («aggiungine una nelle impostazioni» + «Apri le chiavi»).
- **«limite di richieste al minuto»** vale anche per il limite sui «token» al minuto (il copione `limite_breve` è proprio un TPM). Una persona normale non nota la differenza; se si vuole esattezza: «ha raggiunto il limite al minuto».
- **Tre modi di dire la stessa cosa:** riga di stato «Groq è al limite: riprovo fra 20 s», errore «Groq ha raggiunto il limite di richieste al minuto», Gemini «Gemini è al limite.». Va bene, ma conviene scegliere una forma sola per il verbo («ha raggiunto il limite»).
- **Cosa va bene:** nessuna frase contiene il testo del servizio; «Riprovo fra 1 min 15 s · Annulla» ha un numero solo che scende; «Prezzo non noto» è chiara; «Nessuna chiave verificata: aggiungine una nelle impostazioni» + «Apri le chiavi» e «Groq ha rifiutato la chiave: forse è scaduta o è stata tolta» + «Apri le chiavi» dicono cosa fare; «Niente rete: controlla la connessione. La domanda resta qui.» + «Riprova» è la migliore del gruppo.
- **Inglese:** non ci sono versioni inglesi di queste frasi (nessun `values-en`, tutto è scritto in italiano nel codice, come il resto di PampAI). Niente da controllare.

### 4. TalkBack legge «min» e «s», e la frase ferma invecchia — non bloccante (media)
- **Dove:** `ChatMessages.kt:447-458` e `:488` (`autoRetrySpoken` usa `waitWords`: «1 min 15 s»), e `AnswerHeader.kt` (riga di stato con `waitWords`).
- **Problema:** Non l'ho potuto sentire, ma «min» e «s» sono sigle, e le sigle sono il punto debole di ogni sintesi vocale (possono uscire come lettere sciolte).
  Inoltre la frase ferma (`remember(autoRetry.messageId)`) resta «fra 1 min 15 s» anche quando, scorrendo con TalkBack, la persona ci arriva a 10 s dalla fine.
- **Correzione:** per TalkBack parole intere: «Riprovo da sola fra 1 minuto e 15 secondi. Puoi annullare.»; e per chi ci arriva dopo, o niente numero («Riprovo da sola fra poco…»)
  o la `stateDescription` aggiornata (non una regione viva: il numero scende senza parlare). Per la riga di stato dell'attesa lo stesso: `contentDescription` con le parole intere.

### 5. TalkBack: nessuno dice che la risposta è finita o fallita — non bloccante (media, da provare sul Tab)
- **Dove:** nessun `liveRegion`/`announceForAccessibility` sull'esito (`FluidChatBubbles.kt`: l'esito è un testo semplice; `grep` nel ramo: la sola regione viva della chat è la riga di stato, che sparisce a fine risposta).
- **Cosa succede (da lettura):** la riga di stato parla («Penso…», «Rispondo…», «Groq è al limite: riprovo fra 20 s» una volta), poi alla fine la riga sparisce e **non parla nessuno**: né la risposta pronta, né «Groq ha rifiutato la chiave», né «Niente rete». Solo col conto del riprovo c'è una frase («Riprovo da sola fra …»), che però non dice **perché**.
  Non l'ha introdotto questo giro (è il disegno di `.6a`), ma ora che gli errori hanno frasi e tasti chiari («Apri le chiavi») è la mancanza più grossa per chi usa TalkBack.
- **Correzione:** una regione viva `Polite` sulla frase d'errore (la stessa del conto: prima la frase, poi «Riprovo da sola…»), e per la risposta pronta un annuncio breve («Risposta pronta») all'evento `ReplyReady` quando TalkBack è acceso. Se non si vuole toccare ora, scriverlo come dubbio per la `.6b2` e farlo sentire ad Alessio nel collaudo (§ 11, passo accessibilità).

### 6. La seconda attesa dell'engine può restare muta — non bloccante (bassa)
- **Dove:** `AnswerHeader.kt:183-197` (`WaitSpeech`).
- **Cosa succede:** «un'attesa nuova» è riconosciuta solo se il conto riparte **più in alto della prima partenza** (`secondsLeft > first`) o se in mezzo c'è passato uno stato non d'attesa. Se la prima attesa è partita da 60 s, la seconda da 30 s, e uno `StateFlow` ha saltato lo stato in mezzo (può succedere: il riprovo fallito dura pochi millisecondi), la seconda attesa è muta del tutto. La prova `waitIsSpokenOnceNotEverySecond` prova una sola attesa.
- **Correzione:** confrontare con l'**ultimo** valore visto (`secondsLeft > ultimo` = attesa nuova) e non con il primo. Una riga di prova con due attese di fila.

### 7. L'aptica d'attesa è fatta come deciso il 10/12; la fusione `Merged` è accettabile — nota
- **Verificato nel codice:** il tracker dell'engine dà un `WaitTick` al secondo e `ChatViewModel.kt:692` li **toglie tutti**; `waitTicks` (`:1318`) ne mette uno all'inizio dell'attesa e uno quando si passa a un altro stato al lavoro, mai nel cambio di servizio (ha il suo `ProviderSwitched`); il conto del riprovo ne suona uno alla partenza (`:541`) e uno quando scatta (`:536`); `ReplyHaptics.kt:65` fa suonare il `WaitTick` solo se `typing.allowsTicks(reducedMotion)`. `Error`, `ReplyReady` e tutto il resto restano sempre. Spento = nessuna vibrazione d'attesa, ma `Error` sì. È come scritto.
- **La fusione:** il tick d'inizio del conto parte dopo una lettura del database, quindi arriva da una decina a poche decine di millisecondi **dopo** l'`Error`. Se sono sotto i 70 ms l'engine li fonde e si sente solo l'`Error` (il colpo forte `THUD` + `LOW_TICK`, `FluidHaptics.kt:255`); se no si sentono due colpi vicini. È un'incertezza di ascolto, non un difetto: chi sente «errore → ripresa» capisce comunque, e la frase sotto dice «Riprovo». Il `WaitTick` è comunque il colpo più debole (`LOW_TICK` a 0,3, `:260`), e quello della ripresa cade insieme ai primi tick del testo: può passare inosservato. Va **sentito** da Alessio (passo 5).
- **Se non piace:** mettere il tick d'inizio 150–250 ms dopo l'`Error` (un `delay` nel `launch`), così non si fonde mai e si sentono sempre «colpo + tick».

---

## B. I miei rilievi del giro 1: sono chiusi davvero?

| # | Cosa chiedevo | Stato | Note |
|---|---|---|---|
| 1 | rotazione che uccide il riprovo | **chiuso** nel codice | `ChatRoute.kt:140` passa `isChangingConfigurations`; `hold`/`resume` (`AutoRetry.kt:140`); `retriedQuestions` si scrive solo quando scatta (`ChatViewModel.kt:534`) o con «Annulla». Prove: `rotationKeepsTheCountdown`, `leavingDoesNotSpendTheRetry`, `cancelSpendsTheRetry`. **Va visto sul Tab**: Robolectric non ricrea l'attività vera. |
| 2 | prima freccia dopo «Rigenera» | **chiuso**, con un buco | `slotCuts` guarda lo stato del messaggio (`ChatRoute.kt:535`). La prova usa solo `STREAMING`; la risposta nuova di «Rigenera» nasce `PENDING` (`ConversationsRepository.kt:486`): vedi mutazione N3. |
| 3 | prezzo senza dati | **chiuso** | `modelCost` (`ExactModelPicker.kt:62`): «Prezzo non noto». Gemini non è nelle prove (mutazione N2). |
| 4 | «Usa …» che rimbalza; «Sono al limite» non vero | **chiuso nel codice, non provato** | La logica (`limitedProviders`, `ChatViewModel.kt:626`; `AssistantTexts.limited`, `:93`; `alternativeProvider`, `FailureActions.kt:42`) la leggo corretta, ma **nessuna prova la tocca** (solo il testo di `AriaFailures.text`, con elenchi dati a mano) e il collaudo non può provarla (rilievo 9). Mutazione N1. |
| 5 | frasi dei limiti | **chiuso**, con ritocchi | rilievi 1–3. |
| 6 | TalkBack ogni secondo | **chiuso** nel codice | `WaitSpeech` e frase ferma; restano i rilievi 4, 5, 6. |
| 7 | raffica di tick a vuoto | **chiuso** | `ReplyTicker.skip` + `runReplyTicks` (`ReplyHaptics.kt:97`); prove `textAlreadyShownDoesNotTick`, `recomposedMidAnswerNoBurst`. |
| 8 | nome di «Riduci animazioni» | **aperto di proposito** | il report dice di verificarlo sul Tab. Non lo conferma nessuno qui; il report stesso ammette che il nome «vecchio» e quello «nuovo» possono essere scambiati. Basta leggerlo sul Tab (un minuto, senza toccare niente). |
| M1–M6 | pavimento dei tick, `cut` dalla pagina, `immediate`, `STARTED`, finestra dei chip, `liveRegion` | **chiuse** | ogni prova nuova cadrebbe con la mutazione (le ho rilette una per una; il report dice di averle rifatte a mano). |
| M7 | codice morto in `ReplyTicker.poll` | **chiuso** | il ciclo di scadenza non c'è più (`ReplyTicker.kt:60-67`). |

### Mutazioni nuove (diverse da M1–M7), fatte leggendo
Nessuna l'ho lanciata: servono ~10 minuti di Gradle sulla VM per confermarle.

| # | Modifica plausibile | Le prove la prendono? | Cosa aggiungere |
|---|---|---|---|
| N1 | in `AssistantTexts.limited` (`AssistantTexts.kt:93`) togliere il filtro `reason == RATE_LIMITED` | **No.** Nessuna prova la chiama. Effetto: «Sono al limite Groq e Gemini» anche se Groq aveva passato la mano per un errore del server. | Una prova su `AssistantTexts.limited` con tre cambi (limite, server, tempo scaduto). |
| N2 | in `modelCost` (`ExactModelPicker.kt:62`) togliere `\|\| provider == ProviderId.GEMINI` | **No.** Le prove usano Groq e OpenRouter. Effetto: un modello Gemini senza prezzo dice «Prezzo non noto» invece di «Gratis, con un tetto al giorno». | Un caso Gemini nel catalogo in `noPriceDataIsNeverFree`. |
| N3 | in `slotCuts` (`ChatRoute.kt:535`) togliere `PENDING` | **No.** `regenerateThenFirstArrowFades` e `regenerateCutsOnThePage` usano `STREAMING`. Effetto: per i primi fotogrammi di «Rigenera» (messaggio ancora vuoto, `PENDING`) la vecchia e la nuova risposta sfumano insieme. | Le stesse due prove, con `PENDING` al primo passo. |
| N4 | in `waitTicks` (`ChatViewModel.kt:1321`) togliere `current.isBusy` | **No.** Nessuna prova ha «attesa → errore» o «attesa → fermato» di seguito. Effetto: un `WaitTick` in più accanto a `Error` o `Stop` (si fonde, impercettibile). | Una riga in `everyMomentLeavesItsEventOnce`: attesa → `Failed` = solo `Error`. |
| N5 | togliere `remember(autoRetry.messageId)` in `FailureActionRow` (`ChatMessages.kt:447`) | **Sì**: `autoRetrySpokenOnceAndCancelIsClear` controlla che la descrizione non cambi a ogni secondo. | — |
| N6 | `onChatHidden(changing)`: scambiare `hold()` e `cancel()` | **Sì**: `rotationKeepsTheCountdown` e `leavingDoesNotSpendTheRetry`. | — |
| N7 | `ReplyHaptics.kt:65`: far suonare sempre il `WaitTick` | **Sì**: `offSilencesTicksNotTheEnd`. | — |
| N8 | `WaitSpeech.speaks` (`AnswerHeader.kt:194`): ritornare sempre `true` | **Sì**: `waitIsSpokenOnceNotEverySecond`. | — |

---

## C. Cose da correggere nei documenti e nel collaudo

### 8. Tre prove mancanti (da N1, N2, N3, N4) — non bloccante (media)
Sono piccole e si fanno in JVM: `AssistantTexts.limited`, un caso Gemini in `ModelWordsTest`, `PENDING` nelle due prove di «Rigenera», una riga in `ChatHapticsTest`.
In più, **`ChatViewModel.limitedProviders` e `alternativeProvider` non hanno nessuna prova**: con il collaudo che non può farle (rilievo 9), sono la sola protezione contro il rimbalzo «Usa …» fra due servizi già al limite. Una prova per ciascuna (due run salvati: il primo con un cambio `RATE_LIMITED` da Groq, il secondo fallito su Gemini → `alternativeProvider` restituisce null con Groq e Gemini pronti).

### 9. «Usa ‹servizio›» e «Sono al limite X e Y» non si possono collaudare sul Tab — non bloccante (media)
- **Dove:** `F6b1-report.md:§ 11.4` (passo 6) e `CopioneReceiver.kt:36-39`.
- Il ricevitore salva **una sola chiave finta**, e solo se nessun servizio è verificato; due chiavi verificate vogliono due chiavi vere (e sono segreti: un agente non le ha né le deve cercare). In più, con la riserva automatica accesa e due servizi, l'engine passa da solo all'altro e «Usa …» non compare; servirebbe spegnere la riserva nelle impostazioni della PampAI di prova.
- **Correzione:** togliere questo punto dalla finestra e metterlo nelle prove JVM del rilievo 8 (o, più tardi, un'opzione del ricevitore che finge un secondo servizio).

### 10. Documenti che dicono ancora la cosa vecchia — non bloccante (alta per chi esegue il collaudo)
- `F6b1-brief.md:688` (criterio di accettazione 9.3): «attesa (`WaitTick` **uno al secondo**, anche durante il conto del § 6.3)» contraddice il § 7.5 (decisione del 10/12). Un agente che prova per criteri darebbe «fallito» a una cosa giusta. Scrivere: «uno quando l'attesa comincia e uno quando Aria riprova».
- `F6b1-brief.md:433` e `:435`: ancora «Groq è al limite per un minuto: riprovo fra 75 s» e «Gemini è al limite: riprova fra 40 s». Sono le frasi di prima.
- `F6b1-report.md:41`, `:43`, `:89` (§§ 1 e 2) e soprattutto **§ 7.3, passo 5 (`:348-349`)**: «`WaitTick` (uno al secondo nel registro)» e «Groq è al limite per un minuto: riprova fra 75 s». Il § 11.4 dice che «sostituisce i passi dove li tocca», ma chi legge il passo 5 non lo sa. Riscrivere il passo 5 con le frasi e i tick nuovi (due `WaitTick`, non uno al secondo).
- `F6b1-report.md:§ 7.1/§ 11.4`: i comandi `adb shell am broadcast …` **non hanno `--user 0`** (regola dei dispositivi). Aggiungerlo a tutti (`am broadcast --user 0 …`, `install --user 0`, `uninstall --user 0`).

### 11. Il collaudo del § 11.4: così com'è non sta in 20–25 minuti — non bloccante (alta)
**Conto onesto** (per ognuno ho stimato il tempo di un agente che usa `agent-device` per ogni tocco, schermata e video, e `adb` solo per `logcat`, `dumpsys`, `am broadcast`, `install`):
passo 1 (barra, bolle a 1/2/6 righe, chiaro e scuro, chat nuova) 5 min · passo 2 con tastiera, `gfxinfo`, video, «Rigenera», seconda domanda col blocco aperto, dito che risale 8 min · passo 3 aptica con le varianti di sistema 6 min · passo 4 «Riduci animazioni» (navigare in One UI) 4 min · passo 5 limiti con rotazione, Home, TalkBack, «Annulla», secondo giro 10 min · passo 6 con cinque copioni 5 min · passi 7 e 8 5 min · accessibilità (200 %, scuro, tocchi, TalkBack) 8 min · rotazione e schermo diviso 4 min · passo 9 `prova` con R8 4 min · consiglio del modello (5 domande) 2 min. **Totale ~60 min**, più la parte sul PC.

**Perché non si può stringere solo accorciando:** quasi tutto il tempo va in passi che **cambiano impostazioni di sistema del Tab condiviso**: tema chiaro/scuro di sistema, dimensione del testo e dello schermo al massimo, TalkBack, «Riduci animazioni», aptica di sistema e intensità, rotazione, schermo diviso. Il vostro regolamento dice di non farlo senza un sì esplicito, e per gli strumenti dei dispositivi di T3 i **cambi di impostazioni passano da `agent-device`** (non da `adb shell settings put`): cioè tocchi a mano dentro One UI, lenti e rischiosi. In più TalkBack acceso **prende il controllo dei tocchi**: un agente non può più guidare il tablet. Il video si analizza con Neon, la cui quota è finita fino a circa il 13/12 (memoria dell'orchestratore): per la finestra serve una misura che non lo richieda.

**Proposta: due finestre e una prova a mano**
- **Tab (20–25 min):** solo ciò che richiede un tablet vero e non cambia impostazioni di sistema (script qui sotto).
- **Emulatore `Medium_Phone` (col lucchetto, come già per il passo 2):** tutto ciò che cambia impostazioni, perché lì si può: testo al 200 % e schermo grande, scuro di sistema, rotazione con la tastiera aperta, schermo diviso, TalkBack (per la semantica, non per il parlato), il nome vero di «Riduci animazioni» nei menu dell'emulatore (solo come promemoria: la One UI è un'altra).
- **Alessio a mano, 3–4 minuti, quando vuole:** TalkBack sul Tab (rilievi 4 e 5: il parlato vero non si prova in altro modo) e l'ascolto delle vibrazioni (il ritmo dei tick a 84 ms: ronzio o ritmo?).

#### Copione ridotto per il Tab (≈ 23 minuti)
Regole: `--user 0` su tutto; solo il pacchetto `dev.pampa.pampai.debug` (e `prova` al passo 6); niente rotazione senza il sì (chiederlo prima dell'inizio, una volta sola: serve a un passo); niente cambio di tastiera; i video con `agent-device`.

| Min | Cosa | Cosa si guarda | Tolto / spostato |
|---|---|---|---|
| 0–2 | **Preparazione.** `device_list`/`device_open`; installare la `debug`; **solo letture** di riferimento (`settings get global animator_duration_scale`, `settings get system accelerometer_rotation` e `user_rotation`, `settings get system font_scale`), annotate per rimetterle; `logcat -c`; `copione status` | niente schermata sporca | — |
| 2–6 | **Passo 2 «lungo».** `gfxinfo reset` → copione `lungo` con aurora accesa → `framestats`; `logcat -s AriaHaptics` contando `Played`/`Merged`/`Dropped` dei `FrequentTick` (intervallo minimo, massimo al secondo); **un** video di 15 s con `agent-device` (si taglia in fotogrammi dopo); «Rigenera» (nessun fotogramma con le due risposte) e **la prima freccia ‹** (sfuma); seconda domanda con «Ci ho lavorato» aperto; tastiera a schermo su e giù a metà risposta; il dito che risale | il «ritardo del testo» si ricava dal registro (aggiungere l'ora del pezzo al log di prova) e dal video, senza aspettare Neon | tastiera fisica; `dumpsys` di sistema con aptica spenta |
| 6–9 | **Passo 3/4 con l'interruttore dell'app.** In «Vibrazione mentre scrive» (impostazione della PampAI di prova): **Spento** → `limite_breve`: nel registro **nessun** `WaitTick`, `Error` e `ReplyReady` sì; **Acceso** → `limite_breve`: due `WaitTick` (inizio attesa e ripresa), nessuno al secondo; rimettere **Auto**. In più `settings get global animator_duration_scale` (sola lettura) | l'aptica d'attesa come decisa il 10/12 | l'accensione di «Riduci animazioni» di One UI: si prova con `Auto` + scala a zero sull'emulatore; sul Tab solo se Alessio dà il sì per un'unica accensione |
| 9–15 | **Passo 5 `limite` (75 s).** Frase «Groq ha raggiunto il limite di richieste al minuto.» senza numero; riga «Riprovo fra 1 min 15 s · Annulla» che scende; registro: `Error` (forse `Merged`), `WaitTick` alla partenza, nessuno al secondo, `WaitTick` e riprova a zero, `ReplyReady`. **A circa 60 s di conto: una rotazione del Tab** (col sì): il conto resta e prosegue. Poi copione `limite` di nuovo: «Annulla» a metà e **guardare la frase** (rilievo 1: dice un numero falso?); «Riprova» a mano: niente riprovo da solo | rilievo 1 della verifica 1: l'unica prova **vera** (attività ricreata) | Home durante il conto: lo dice il codice, lo si fa solo se avanzano 30 s; il secondo giro intero |
| 15–18 | **Passo 6, quattro copioni uno dopo l'altro** (`limite_giorno`, `chiave`, `rete`, `senza_chiave`), ognuno: una schermata, tocco sul tasto («Apri le chiavi» apre le chiavi, «Riprova» riprova), indietro | le frasi nuove e i tasti | «Usa ‹servizio›» e «Sono al limite X e Y» (rilievo 9: due chiavi, non si può) |
| 18–21 | **Passo 7/8.** Home a metà risposta: notifica con la stessa frase, tocco la riapre. «Dalle app» con i dati di prova: una chat dei file, il momento in cui la risposta finisce, **tornare nell'app di prova a metà risposta**: nel registro nessun colpo di fine | notifica e «Dalle app» | — |
| 21–24 | **Passo 9 `prova` (R8).** Installare la `prova`, avvio a freddo, un `lungo`, un `limite_breve`; `logcat` senza `FATAL`/ANR/SEC-35; **rimettere tutto**: `copione spento`, interruttore su Auto, disinstallare `debug` e `prova` con `--user 0` | chiusura pulita | il resto del passo 9 (passi 1 e 5 ripetuti) |

**Riordino, se serve tagliare ancora:** dal più prezioso al meno: la rotazione a metà conto (unica prova vera del rilievo 1), le frasi dei quattro copioni d'errore, il registro dell'aptica con l'interruttore, «Rigenera» con la prima freccia, i fotogrammi del lungo, «Dalle app», la `prova`.
**Da fare prima della finestra** (sul PC o in una riga di prompt): aggiungere l'ora del pezzo al log di prova (per misurare il ritardo del testo senza il video); `--user 0` nei comandi; i documenti del rilievo 10.

---

## D. Riepilogo

| # | Gravità | Cosa |
|---|---|---|
| 1 | non bloccante (media) | La frase del limite può dire un'attesa ormai falsa (dopo «Annulla», Home) e salta quando parte il conto |
| 2 | non bloccante (media) | «Sono al limite Groq e Gemini»: si legge come se fosse Aria; il numero vale per uno solo |
| 3 | non bloccante (bassa) | Ritocchi: il limite del giorno non spiega «Apri le chiavi»; verbo diverso fra riga di stato ed errore |
| 4 | non bloccante (media) | TalkBack legge «min»/«s» a lettere; la frase ferma invecchia |
| 5 | non bloccante (media, da provare) | TalkBack: nessun annuncio dell'errore né della risposta pronta |
| 6 | non bloccante (bassa) | La seconda attesa dell'engine può restare muta (`WaitSpeech` confronta col primo valore) |
| 7 | nota | Aptica d'attesa fatta come deciso; `Merged` accettabile, ma dipende da pochi ms: da sentire |
| 8 | non bloccante (media) | Mancano prove: `AssistantTexts.limited`, `limitedProviders`/`alternativeProvider`, Gemini in `modelCost`, `PENDING` in «Rigenera», attesa → errore |
| 9 | non bloccante (media) | «Usa ‹servizio›» non si collauda sul Tab (una sola chiave finta) |
| 10 | non bloccante (alta per chi collauda) | Brief `:688`, `:433`, `:435` e report `:41,:43,:89,:348-349` dicono ancora «un tick al secondo» e le frasi vecchie; mancano `--user 0` nei comandi |
| 11 | non bloccante (alta) | Il collaudo è ~60 min e quasi tutto cambia impostazioni di sistema: due finestre (Tab 23 min + emulatore) e TalkBack a mano da Alessio; copione ridotto sopra |
| — | chiusi | Giro 1: Sonnet 1–7 e M1–M7 chiusi; il 8 (nome della voce) resta al collaudo; quattro mutazioni nuove non prese (N1–N4), quattro prese (N5–N8) |
