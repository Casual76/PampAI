# F12.pampai.6d · Più chat insieme, e l'avvio sulle chat recenti — brief

**Prima di tutto leggi per intero `docs/piano-4.0/brief-comune.md`**, poi questo brief. Sono due richieste di Alessio del
16/12, nate usando l'app, con le sue scelte prese lo stesso giorno (domande a scelta multipla, tutte sulla raccomandazione).

## Le richieste e le scelte di Alessio
1. **L'avvio sulle chat recenti.** «Alla chiusura dell'applicazione la schermata home dev'essere quella delle chat recenti e
   non l'ultima chat in uso.» Scelta: **una chat nuova con le recenti**. Quando PampAI si riapre dopo essere stata chiusa si
   vede la pagina vuota di Aria (la Perla e i suggerimenti della .6b3, compreso «Riprendi l'ultima chat») e **sotto l'elenco
   delle ultime chat** da toccare.
2. **Più chat insieme.** «Oggi si può fare una chat per volta: se avvio una chat, esco, vado in un'altra e mando un messaggio,
   mi dice che è in coda dietro l'altra. Vorrei gestire più conversazioni contemporaneamente.» Scelte:
   - **fino a 3 chat rispondono insieme**: una quarta aspetta in coda finché una finisce. Dentro la stessa chat i messaggi
     restano in fila, uno dopo l'altro, come oggi;
   - **quando una chat finisce mentre sei in un'altra**: un **pallino** accanto a quella chat nel cassetto e un **avviso breve**
     dentro PampAI («Aria ha risposto in ‹titolo›», da toccare per aprirla); se sei fuori da PampAI, la notifica come oggi.

## Da leggere prima di scrivere codice
- Il runtime di oggi: `core-assistant/.../runtime/AssistantRuntime.kt` (una sola richiesta `pending`, `liveOwnerFlow`,
  `isBusy`, le generazioni), `AssistantEngine.kt`, `TurnCancellation.kt`, `RuntimeBudgetCoordinator.kt`,
  `usage/SpendCapCoordinator.kt`, `service/AssistantForegroundService.kt`, la cache delle conversazioni in memoria della .2a
  (`memoryConversations`, `copyConversation`), `LockscreenPolicy.kt`.
- La chat: `feature-assistant/.../chat/ChatViewModel.kt` (quale chat si apre all'avvio, «Riprendi l'ultima chat»),
  `ChatRoute.kt`, `ChatMessages.kt` (la pagina vuota e i suggerimenti, `EmptySuggestion`), `PampaiRoot.kt`
  (`startDestination`), il cassetto (`history/AriaDrawer.kt`, `HistoryViewModel.kt`), le chat di soli comandi escluse dalla
  cronologia (`UtilityChats`).
- Il pop-up (`app/.../assist/PampaiSessionService.kt`, `SessionController`) e la voce, che usano lo stesso runtime.
- I report delle sottofasi che hanno toccato questi pezzi: `F2a-report.md`, `F6b3-report.md`, `F6c-report.md`, `F8a-report.md`.

## Cosa fare
1. **L'avvio.**
   - Con un processo nuovo, o col compito tolto dai recenti e PampAI riaperta dal launcher, PampAI apre la **chat nuova**,
     non l'ultima chat. Se torni a PampAI mentre il compito è ancora vivo (cambio d'app, schermo spento), resti dove eri.
     Le scorciatoie, i link, le notifiche e «Continua in PampAI» che aprono una chat precisa la aprono come oggi.
   - Sulla pagina vuota, **sotto** i suggerimenti, l'elenco delle **chat recenti**: le ultime 5 per data, le fissate prima,
     senza le chat temporanee e senza quelle di soli comandi (`UtilityChats`). Titolo e data breve, tocco per aprirla, «Tutte
     le chat» che apre il cassetto. Componenti Fluid come il cassetto (`FluidSidebarRow` o la lista Fluid), niente effetto
     onda Material. Sul tablet, nella larghezza di lettura. Con lo schermo bloccato (pop-up sopra il blocco) l'elenco non
     compare.
   - «Riprendi l'ultima chat» resta.
2. **Più chat insieme.**
   - Il runtime regge **fino a 3 turni di chat in parallelo, in 3 conversazioni diverse**. Il quarto va in coda (FIFO) e la sua
     chat mostra «In coda» come oggi, con una riga che spiega che aspetta che finisca una delle altre. Dentro la stessa
     conversazione resta la fila di oggi.
   - **Il pop-up e la voce non restano mai bloccati dalle chat**: hanno un posto loro, che non conta nei 3.
   - Ogni chat ha il suo stato vivo: la risposta che arriva, «Ferma», gli errori, la coda. Cambiando chat si vede lo stato di
     quella. «Ferma» ferma solo la sua chat.
   - Il servizio in primo piano resta uno; la sua notifica dice quante chat stanno rispondendo, **senza titoli né testi**.
   - Tutto quello che oggi presume un turno solo va reso sicuro coi turni insieme:
     - i budget e i tetti di spesa (prenotazioni atomiche, niente doppio conteggio, il tetto giornaliero vale sul totale);
     - «Solo modelli gratuiti»;
     - la cache delle conversazioni in memoria;
     - i ricordi estratti dopo il turno;
     - il titolo automatico;
     - i consumi;
     - le ricevute;
     - la memoria per turno;
     - lo schermo bloccato;
     - le domande delle altre app (`AiAssistHost`, che ha già i suoi limiti: non devono cambiare).
   - **Il pallino**: una chat che ha finito di rispondere mentre non era quella aperta ha un pallino nel cassetto (e
     nell'elenco delle recenti) finché non la apri. Basta tenerlo in memoria o in DataStore: **niente cambi allo schema Room**.
   - **L'avviso breve** dentro PampAI quando una chat finisce mentre sei in un'altra: il componente di avviso dell'engine
     usato già nell'app (`FluidNotificationHost` o quello che usa PampAI per gli avvisi), con «Aria ha risposto in ‹titolo›»
     e il tocco che apre la chat. Più chat che finiscono insieme non fanno una raffica: un avviso solo, che le conta. Fuori
     da PampAI, la notifica di oggi.
   - Un errore 429 o di rete in una chat non ferma le altre.

## Regole
- **Niente cambi allo schema Room** (oggi su `main` è la v16; la .5b sta facendo la v17 su un altro ramo).
- Nessun permesso nuovo. Il prompt non cambia (`PromptTokenBudgetTest` invariato). `strictToolExecution` ovunque come oggi.
- Design system Fluid, testi in italiano, TalkBack, telefono e tablet.

## Le prove (rosse prima per ogni comportamento nuovo che protegge)
- Il runtime:
  - 3 chat rispondono insieme e la quarta aspetta;
  - finita una, parte la quarta;
  - nella stessa chat l'ordine resta;
  - «Ferma» in una chat non tocca le altre;
  - il pop-up parte anche con 3 chat al lavoro;
  - due turni insieme non superano il tetto giornaliero né il tetto di spesa;
  - «Solo modelli gratuiti» vale in tutti;
  - la cache in memoria non mescola due conversazioni;
  - un 429 in una non ferma le altre;
  - lo schermo bloccato come oggi.
- L'avvio:
  - processo nuovo → chat nuova con le recenti;
  - compito vivo → la chat di prima;
  - link e notifica → la chat giusta;
  - le recenti senza temporanee né chat di soli comandi, fissate prima, al più 5;
  - niente recenti sullo schermo bloccato.
- Il pallino e l'avviso:
  - una chat che finisce in secondo piano ha il pallino;
  - aprendola sparisce;
  - l'avviso dentro PampAI e il tocco che apre la chat;
  - due che finiscono insieme danno un avviso solo;
  - fuori da PampAI la notifica.
- Le prove di oggi su chat, coda, pop-up e servizio restano verdi (quelle che presumono un turno solo si aggiornano dicendo
  perché nel report).

## Consegna
- Verifica finale fresca (le tre cartelle XML svuotate, `--rerun --continue`) di
  `:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:verificaMetodiDexDebug`:
  tutto verde.
- `git diff --check origin/main..HEAD` vuoto.
- Il report `docs/piano-4.0/F6d-report.md` come dice il brief comune, con in più:
  - com'è fatto il runtime coi turni insieme: i posti, la coda, il pop-up, il servizio;
  - cosa hai reso sicuro per la concorrenza, punto per punto;
  - le prove che sono cambiate e perché.
- Commit in italiano sul ramo `f12/6d-piu-chat`, spinti su `origin/f12/6d-piu-chat`.
