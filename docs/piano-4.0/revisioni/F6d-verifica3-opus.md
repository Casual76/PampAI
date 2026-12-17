# F12.pampai.6d · Verifica 3 (Opus, revisore indipendente)

Ramo `f12/6d-piu-chat`, commit `1e78916a`. Ho rivisto solo le correzioni del giro 2 (codice fino a `19290822`), con i due
verbali del giro 2 e il report. Niente Gradle, niente dispositivi, niente commit.

## Verdetto: **SI UNISCE**

Nessun bloccante. G2-1, l'unico bloccante del giro 2, è chiuso. C2-1 e C2-2 sono chiusi. Non ho trovato una domanda
mandata due volte o nella chat di un altro, né un'attesa al posto di un rifiuto di spesa.

Restano **due rilievi da correggere**, portati dalle correzioni del giro 2. Sono poche righe ciascuno e consiglio di
chiuderli prima dell'unione. Il primo si vede a ogni chat nuova.

I comportamenti sono **letti** nel codice, non eseguiti. Dove scrivo **provato** ho usato Git.

## I rilievi del giro 2

| Rilievo | Esito | Dove |
| --- | --- | --- |
| **G2-1** Sonnet (bloccante), **N2-5** Opus: la chat nuova in coda sparisce | **Chiuso.** La riga è nel cassetto e nelle recenti, il tocco la riapre, la X e «Ferma» ridanno il testo, il fallimento resta come «Non inviata» con gli allegati. Porta F3-1 e F3-2. | `TurnQueue.kt:47-67`, `AssistantRuntime.kt:496-515`, `HistoryViewModel.kt` (`chatRows`), `ChatViewModel.kt` (`recoverUnsent`) |
| **C2-1** Opus: Aria legge ancora mentre scrivi | **Chiuso**, nell'app e nel pop-up. Un'altra chat non la zittisce. | `AssistantRuntime.kt:414-427` |
| **C2-2** Opus: microfono occupato dopo una cancellazione | **Chiuso** in tutti e due i casi (trascrizione tardiva e cancellazione). | `AssistantRuntime.kt:395-401`, `574-591` |
| **G2-4** Sonnet: voce persa dopo un ascolto vuoto | **Chiuso**, con una nota (N3-5). | `AssistantRuntime.kt:279-285` |
| **G2-2** Sonnet, **N2-1** Opus: limite e aiuto immagini | **Chiuso.** | `RuntimeBudgetCoordinator.kt` (`helper`, `context`) |
| **N2-2** Opus: limite locale nei Consumi | **Chiuso.** | `UsageRepository.kt:57-63`, `107-110` |
| **N2-3** Opus: titolo sotto limite | **Chiuso.** | `AssistantEngine.kt` (`autoTitle`) |
| **N2-4** Opus: tre permessi in fila | **Lasciato e dichiarato.** Serve una decisione. | report, «Limiti» |
| **G2-3** Sonnet: report superato | **Chiuso.** | |
| **G2-5** Sonnet, **N2-6** Opus: prove mancanti | **Chiuse**, tranne la ricreazione vera dell'Activity, che resta per il tablet. | `ParallelRuntimeTest`, `SharedCooldownTest`, `UtilityChatsTest` |
| **N2-7** Opus: `main` più avanti | **Chiuso.** Provato: dal codice della suite (`19290822`) a `1e78916a` cambiano solo due documenti. | |

## Rilievi nuovi

### F3-1 · Da correggere · Ogni chat nuova mostra per un attimo «In coda» con la X, poi la bolla ricompare
- **Dove:** `AssistantRuntime.kt:252` (`starting`), `ChatViewModel.kt` (`queue` e `starting` in `ChatUiState`),
  `ChatRoute.kt:744`.
- **Scenario:** nessuna chat al lavoro. Apri una chat nuova, scrivi e invii. Il posto è libero, ma finché il primo
  messaggio non è salvato `starting` è pieno: la pagina nasconde la bolla viva e disegna quella della coda, con la X e la
  scritta «In coda: parte quando Aria ha finito». Poi la toglie e disegna quella normale.
- **Perché si vede:** in mezzo ci sono il controllo iniziale, la riga della chat, la scrittura del modello scelto e il
  salvataggio degli allegati. Con le foto dura di più. La durata non l'ho misurata.
- **Effetto sul movimento:** all'invio il campo prepara la salita della bolla **viva** (`rise.arm` senza numero di coda).
  `claimQueued` quindi non la prende: la bolla della coda compare di colpo, sparisce, e quella vera risale dal basso da
  trasparente. Si rompe il «movimento solo» della .6c.
- **È nuovo:** al giro 1 e su `main` la bolla viva compariva subito. Pop-up e temporanee non sono toccati.
- **Ho provato a smentirlo:** il filtro di `queued` confronta nullo con nullo e la lascia passare. Nessuna prova copre
  questo caso: `starting` non è mai acceso nelle prove dell'interfaccia.
- **Correzione:** usare la bolla della coda solo se il turno ha davvero aspettato (`turn.waited`). Altrimenti bolla viva
  subito, come prima; «Ferma» ridà comunque la domanda. Prova: chat nuova con posto libero, controllo iniziale sospeso →
  nessun «In coda», una sola bolla, un solo movimento.

### F3-2 · Da correggere · In una chat che esiste già, un controllo fallito in secondo piano non avvisa più
- **Dove:** `AssistantRuntime.kt:650-653`.
- **Scenario:** domanda con una foto in una chat salvata, tre chat occupate, esci dall'app. Quando tocca a lei il
  controllo iniziale fallisce (per esempio il modello non accetta più immagini). Il motore risponde con id `-1`, perché
  non ha ancora segnato la chat.
- **Prima:** `id <= 0` faceva partire la notifica «Aria si è fermata». **Adesso** quella condizione è uscita dalla prima
  riga e sotto c'è `if (id <= 0 && turns.failed(id)?.request !== request) return false`. Per una chat salvata
  `failed(-1)` è sempre nullo: niente notifica, niente pallino.
- **Il report dice** che il trattamento delle chat già esistenti «resta invariato»: non è così.
- **Quanto pesa:** caso raro, perché lo stesso controllo è già passato all'invio. Però era l'unico segno: la domanda non è
  in Room, si ritrova solo riaprendo quella chat finché vive il processo.
- **Ho provato a smentirlo:** `deliverResult` assegna la chiave solo alle chat nuove, e nessuna prova passa una chat
  esistente con id `-1`.
- **Correzione:** in `deliverResult`, se il risultato non ha id e la richiesta ha `conversationId`, usare quello. Così
  tornano la notifica e anche il pallino. Come minimo, limitare il nuovo `return false` a `request.isNewHistoryChat`.

### Note

- **N3-1 · X o «Ferma» nell'istante in cui la chat nasce.** Fra il salvataggio del primo messaggio (`startTurn`) e
  `setActiveConversation` la X trova ancora `starting`. La domanda torna nel campo, ma la chat è già in Room. Vale anche
  fra `takeWaiting` e `cancel` in `ChatViewModel.cancel`, che sono due passi separati. Resta una chat in più con la stessa
  domanda; se `run.turn` non era ancora scritto, la sua risposta sembra in corso fino al riavvio. Finestra di pochi
  millisecondi, nessun doppio invio. Correzione: fermare il turno dentro `takeWaiting`, e cancellare la chat appena nata se
  il turno è stato fermato prima di ricevere la chiave.
- **N3-2 · «Ferma tutto» butta le domande mai partite.** Dalla notifica, e anche quando Android chiude il servizio per
  tempo scaduto, `cancelAll` scarta testo e allegati delle chat nuove. Nell'app «Ferma» li ridà. La prova
  `twoNewChatsThenStopAll` fissa questa scelta. Ora che «Non inviata» esiste si potrebbero lasciare lì. Decide Alessio.
- **N3-3 · «Non inviata» si recupera una volta sola.** Il tocco sposta domanda e foto nel campo e toglie la riga. Se poi si
  apre un'altra chat senza inviare, il campo si svuota e la domanda è persa. Il report lo dichiara in parte.
- **N3-4 · «Non inviata» non ha un limite.** Ogni riga tiene in memoria i byte degli allegati finché non la si apre, si usa
  «Cancella tutto» o muore il processo. Il caso è raro, quindi l'accumulo è improbabile. Inoltre, chiedendo ad Aria di
  cancellare la cronologia (`EngineConversationCleanup.deleteAll`) queste righe restano, mentre dal cassetto spariscono.
- **N3-5 · La lettura ridata riparte dall'inizio.** Dopo un ascolto vuoto `speaker.restart()` azzera il segno: Aria rilegge
  la risposta da capo. Accettabile, da scrivere nel report.
- **N3-6 · Più domande nella stessa chat nuova.** Se la prima fallisce, le altre partono da sole in un'altra chat, senza il
  contesto della prima («E domani?» resta sola). Niente si perde e il report lo dice. Da far sapere ad Alessio.

## Cosa ho controllato e regge

### La chat nuova in coda
- **Due chat nuove insieme**, anche con lo stesso testo: ogni pagina ha la sua chiave e il gettone distingue le domande.
- **Cambio pagina mentre la chat nasce.** L'id segue solo la pagina che mostrava la domanda. Un tocco già partito con la
  vecchia chiave arriva alla chat giusta (`resolve` guarda `originalKey`).
- **Una riga sola.** `creatingId` esclude il doppione se Room arriva prima. Dopo il cambio di chiave la lista si rilegge.
- **La X sulla prima di più domande.** Le altre restano in fila e partono. Nessuna viene scartata.
- **Doppio avviso.** Se la pagina è davanti la domanda torna nel campo senza avviso; se è altrove arriva un avviso solo.
- **Cancellazione.** «Cancella tutto» dal cassetto ferma i lavori, li aspetta e solo dopo svuota le «Non inviate».
- **Temporanee.** Non entrano nelle liste e lasciando la pagina si fermano, anche in coda.
- **Schermo bloccato.** Cassetto, recenti e avvisi non mostrano testo. La notifica di una «Non inviata» ha solo la causa.
- **Notifica vecchia dopo la morte del processo.** Le chiavi partono da un numero a caso: non apre la bozza sbagliata.

### La voce
- Le attese in `cancelBeforeDelete` e `cancelAllBeforeDelete` sono sospensioni: il filo principale resta libero.
- `endListening` è l'unica uscita dall'ascolto senza domanda. Errore, silenzio e annullamento passano da lì.
- Il «sì» vale solo se l'id è ancora quello della conferma dell'ultima domanda a voce, ricontrollato sotto il lucchetto.
  Durante un ascolto una conferma nuova non si appropria della voce.
- Una lettura già finita non riparte: `listen` tiene il turno solo se sta ancora lavorando.

### Il limite condiviso
- L'aiuto per le immagini eredita la regola solo dalla chat. Controllo iniziale e lavori durevoli tengono i loro dinieghi.
- Si converte solo `COOLDOWN`. `FREE_ONLY`, i tetti e `MODEL_NOT_ALLOWED` restano rifiuti. Il limite dei gratuiti
  (`freeModelCap`) è rilanciato com'è.
- **Nessun invio vero sparisce dai Consumi.** Nell'engine un 429 ricevuto ha sempre il codice HTTP. Gli errori dentro una
  risposta 200 sono di un altro tipo. L'unico limite senza codice è quello dei gratuiti, che resta contato.
- Il titolo passa al servizio dopo solo per `COOLDOWN`. Un annullamento vero lo ferma ancora.

### Lucchetti
- L'ordine è sempre runtime → `ReplyInbox`. La voce non chiama mai il runtime, quindi usarla sotto il lucchetto non crea
  un blocco reciproco. Il lucchetto resta preso qualche istante in più mentre si ferma la voce di Android.
- La X durante l'avvio e l'arrivo dell'id si escludono sotto lo stesso lucchetto.
- Un turno fermato resta al suo posto finché il lavoro non si chiude. Nessun posto perso.

### Regole
- **Provato:** rispetto a `origin/main` (`4f29df3a`) schemi Room, manifest e file Gradle non cambiano; `engine` è fermo a
  `2f13ea06`; `git diff --check` è vuoto. I tre `strictToolExecution = true` ci sono.
- I registri aggiunti non contengono testo delle chat.

## Cosa non ho verificato
- Nessuna prova e nessuna build eseguite da me. Le 2.632 prove verdi e le controprove sono quelle del report.
- F3-1, F3-2 e le note vengono dalla lettura. Di F3-1 non ho misurato quanto dura.
- Ricreazione vera dell'Activity, TalkBack, servizi e limiti reali.

## Da guardare sul tablet
1. Chat nuova con Aria libera, anche con tre foto: la bolla sale una volta sola, senza «In coda» (F3-1).
2. Quarta chat nuova: riaprirla dalle recenti e dal cassetto, X, «Ferma», poi il passaggio a chat salvata.
3. Domanda con foto in una chat salvata, app in secondo piano, modello senza immagini: deve arrivare la notifica (F3-2).
4. Risposta a voce lunga, poi microfono aperto e chiuso senza parlare in un'altra chat (N3-5).
