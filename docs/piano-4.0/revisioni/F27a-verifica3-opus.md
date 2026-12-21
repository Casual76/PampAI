# F12.pampai.27a · Verifica 3: quando una nostra scrittura fallisce (Opus, critico indipendente)

Ramo `f12/27a-modifica-foto`, differenza `61d7d853..a70fa1f1`, `engine` fermo a `2f13ea06`. Ho scritto i rilievi prima di aprire il
report e le verifiche 1 e 2. Solo servizi finti e locali: nessuna rete, nessuna chiave vera, nessun dispositivo, nessun commit. Le
prove aggiunte sono state tolte dal ramo.

## Verdetto: REGGE

**Nessun bloccante.** Non ho trovato un secondo invio, un modo per superare il tetto del giorno, un testo riservato che esce, o un
annullamento che diventa altro.

**C'è un difetto nuovo da correggere prima di unire.** In un caso raro PampAI si chiude all'avvio. Non tocca soldi né testi, e si
chiude con poche righe.

| Rilievo | Gravità |
|---|---|
| **A1** All'avvio due lavori puliscono le stesse righe e l'app si chiude | **da correggere** |
| **A2** La tabella del report sbaglia su «Riprova» di una ricerca, e su quali chat restano nascoste | da correggere, solo nel report |
| **N1–N8** | note |

## Rilievi

«Provato» vuol dire riprodotto con una prova eseguita. «Letto» vuol dire seguito nel codice.

### A1 · La pulizia delle righe può chiudere l'app all'avvio — **da correggere**, provato

`RuntimeBudgetCoordinator.kt:124-146`, `ResearchScheduler.kt:39`, `PampaiApplication.kt:49` e `:138`

- **Che cosa succede.** `ResearchScheduler.start` fa due passi separati: legge le righe abbandonate, poi chiede di toglierle.
  `recoverAbandonedForeground` pretende che ci siano ancora tutte (`require`, riga 144). Da questa differenza anche `hasForeground()`
  toglie quelle righe. Se lo fa fra i due passi, il `require` lancia.
- **Perché chiude l'app.** Quella riga sta fuori dal `try` di `start`, e `applicationScope` non ha un gestore degli errori. Su Android un
  errore così chiude l'app. Che esca l'ho visto, la chiusura su un telefono no.
- **Scenario concreto.** PampAI muore a metà di una chat e lascia la sua riga. Gli aggiornamenti automatici del Profilo sono accesi.
  WorkManager riapre il processo per il suo lavoro: avvio e lavoro partono insieme e si incrociano.
- **Prove.**
  - `a1`, ordine fisso: lettura, `hasForeground()`, recupero. Lancia sempre.
  - `a4`, pianificatore vero con area, piano e tetti veri: l'avvio parte da 0 a 24 ms dopo il lavoro. **3 volte su 200.** Con i due
    avvii nello stesso istante, 0 su 200.
  - `a2`, solo i due passi contro `hasForeground()`: 46, 48 e 61 volte su 300.
- **C'è una seconda strada.** `abandonedForeground` ora vede anche le righe di questo processo. `end()` toglie l'ID da `active` un
  attimo prima di cancellare la riga, quindi una chat che sta finendo sembra abbandonata. `a3`: centinaia di volte su 3.000. Nella vita
  vera serve una chat che finisce nei millisecondi dell'avvio, quindi quasi mai.
- **È nuovo.** In `61d7d853` `hasForeground()` leggeva soltanto, e le righe di questo processo erano escluse.
- **Ho provato a smentirlo.** Servono tre cose insieme: una riga rimasta, gli aggiornamenti automatici accesi e un incrocio di pochi
  millisecondi. È **raro**. All'avvio dopo la riga non c'è più, quindi non si ripete in giro. Resta una chiusura che prima non c'era.
- **Correzione.** In `recoverAbandonedForeground` togliere solo le righe chieste che sono ancora abbandonate, e ignorare quelle già
  sparite. Continuare a rifiutare solo le **vive** (`it in active`), che è quello che `recoveryRejectsActiveMarkerAndClearsOnlyAbandonedIds`
  protegge. In più, mettere la riga 39 di `ResearchScheduler` in un `try` che rilancia solo l'annullamento. Prova da tenere: `a1`.

### A2 · Due righe della tabella dei risultati non dicono il vero — **da correggere nel report**

1. **«Ricerca nelle fonti, passo finale: “Riprova” la paga di nuovo».** Non la paga: **non funziona più.** Provato sul deposito (`h1`).
   - Se il salvataggio della sintesi fallisce, il lavoro resta `RUNNING`. `retryForeground` accetta solo `READY`
     (`DurableFoundation.kt:137`) e nessuno rimette a posto un lavoro in primo piano. «Riprova» esce `RETRY_FENCED`, anche dopo un'ora.
   - Per avere la risposta bisogna rifare la domanda, e lì si paga di nuovo. Per i soldi è meglio di quello che dice il report, per chi
     usa l'app è peggio.
   - Non nasce in questa differenza. Chi deciderà su «quello che resta» deve saperlo. Che il passo finale non prenda l'errore di Room l'ho
     letto (`ResearchRunner.kt:253-283`).
2. **«Chat coi dati del Profilo: la risposta si perde».** Le chat che si perdono sono **di più**: anche ogni turno con un **ricordo che ha
   una fonte** nel prompt (`sourcedMemoryFenced`). Provato (`b1`). È giusto che resti nascosta, ma un ricordo «sempre presente» può stare
   in molte domande normali. La decisione lasciata aperta pesa più di come è scritta.

### Note

- **N1 · La domanda dopo non conosce la risposta che si legge.** Provato (`e1`). Il testo tenuto resta a schermo, ma il turno è fallito,
  e nella storia entrano solo i turni riusciti (`ConversationsRepository.kt:1109`). Se Alessio scrive «ripeti il numero», Aria non ha né la
  domanda né la risposta. In RAM e su Room è lo stesso, quindi è coerente, e vale già per le risposte fermate a metà. Qui però la risposta
  sembra intera.
- **N2 · «Riprova» paga un'altra volta e non lo dice.** Provato (`e1`): un invio nuovo. Accanto a una risposta intera c'è solo «Qualcosa è
  andato storto». Una frase come «Risposta arrivata ma non salvata» eviterebbe di ripagarla. È una scelta di testo per la tappa con
  l'interfaccia. Da solo non riprova mai: il riprovo automatico vale solo per i limiti (`AutoRetry.kt:44`). La risposta tenuta non si
  cancella: resta come prima versione.
- **N3 · Telefono bloccato.** Provato (`b3`): il testo si tiene e si salva anche da bloccato. La regola 5, alla lettera, lo vieta. Nel codice
  però una domanda da bloccato **scorreva già** a schermo e su Room, e il suo salvataggio non ricontrolla nessun permesso. Quindi non esce
  niente di nuovo e non lo conto come difetto. Va solo deciso quale delle due è la regola. Il commento «mai per un turno riservato» oggi
  vale per Profilo, ricerca e ricordi con una fonte.
- **N4 · Un orologio indietro per un momento cancella un'attesa vera.** Provato (`f1`). Se il telefono si accende con una data vecchia, la
  lettura accorcia l'attesa **e la salva** (`BudgetLedger.kt:19`). Quando l'ora torna giusta l'attesa è già passata. Effetto: un 429 in più,
  che non si paga. Accorciare senza salvare non basta, perché allora non scorrerebbe. Lo lascerei così.
- **N5 · Nei consumi delle chat un invio può mancare per sempre.** Letto. Per le foto la riga si ricrea, per le chat no. La regola 2 chiede un
  consumo per ogni invio possibile. Prima però l'app si chiudeva e la riga mancava lo stesso. Il registro la richiesta ce l'ha, quindi il
  tetto non cambia: manca solo il costo nella pagina Consumi.
- **N6 · Revoca e Room rotta insieme.** Provato (`b2`). Il testo non esce da nessuna parte. Il ramo `TurnPrivacyInvalidated` però chiama
  `conversations.fail` senza protezione (`AssistantEngine.kt:1330`), quindi l'errore esce da `execute`. Lo prende il servizio e lo
  stato `Failed` non arriva. C'era già prima, e servono due guasti insieme.
- **N7 · Una frase del servizio finisce nei consumi.** Letto, **fuori da questa differenza**. `DualSttEngine.kt:358` salva `e.message`, e
  nell'engine quel messaggio è la frase del servizio (`AiErrorMapper.kt:27`). Va contro la regola 7. Il microfono della chat lo usa.
- **N8 · Una prova dimostra meno di quello che sembra.** `unsavedChatAnswerStaysReadable` usa un deposito finto che **non apre una
  transazione vera**. Coi guasti su `runs` e su `exchange_records` il testo era già scritto e non torna indietro, quindi il controllo «salvato
  nel turno fallito» passerebbe comunque. Il primo guasto, su `messages`, prova davvero la correzione. Con la transazione vera regge (`b1`, `e1`).

## I posti che mancano nella tabella

| Punto | Se qualcosa fallisce dopo la risposta | Esito |
|---|---|---|
| **Chat con un ricordo che ha una fonte** | Come i dati del Profilo: si perde e non si mostra | **manca**, vedi A2 |
| **Turni riservati, controllo in rete dopo la risposta** | `TurnPrivacy.check` e `ResearchAcceptance.check` rinnovano il permesso **in rete** prima di salvare. Se l'app fonte non risponde, la risposta pagata si butta **col disco sano** | **manca**. Letto, c'era già. La frase «solo con il disco che non scrive» per questi turni non è vera |
| **Ricerca web dentro una chat** (`cerca_web`) | Il risultato pagato vive nel turno. Se il turno si ferma, «Riprova» lo ripaga | manca. Letto |
| **Riga dell'invio** (`recordDispatch`) | Si scrive prima della partenza: se fallisce non parte niente | regge. Letto |
| **Voce cloud** | L'audio si sente, il consumo si scrive a parte | regge. Letto |
| **Attesa dopo una risposta riuscita** | Con le richieste finite, se il saldo non si scrive si perde anche l'attesa. Un 429 in più | manca, innocuo. Letto |

**Righe «regge» controllate a campione.** D'accordo, dopo averle lette, su: titolo, ricordi, consumi delle altre app, chat dei file,
cronologia «Dalle app», ricevute degli strumenti, descrizione di una foto, dettatura. Anche su «Riprova» di una ricerca già salvata nel
lavoro: il lavoro è `DONE` e si rilegge senza pagare.

## Che cosa ho provato a rompere

**Eseguiti: 17 prove mie**, più le 9 di `ArrivedAnswerTest`, tutte verdi.

| Prova | Tentativo | Esito |
|---|---|---|
| `a1` | `hasForeground()` fra lettura e recupero delle righe | **A1** |
| `a2` | Uguale, in corsa vera, 300 volte | **A1** |
| `a3` | Recupero mentre una chat di questo processo finisce, 3.000 volte | **A1**, seconda strada |
| `a4` | Pianificatore vero: avvio e lavoro insieme, 200 volte | **A1**, 3 volte |
| `b1` | Ricordo con una fonte nel prompt, tre salvataggi diversi che falliscono, transazione vera | Regge: niente a schermo, nei messaggi, nei passaggi |
| `b2` | Fonte revocata fra la risposta e il salvataggio, con Room che non scrive neanche la chiusura, poi una seconda domanda | Regge, niente esce. N6 |
| `b3` | Telefono bloccato e salvataggio fallito | N3 |
| `c1` | «Ferma» a metà con tre scritture rotte, a turno | Regge: resta un annullamento |
| `c2` | 60 «Ferma» attorno al salvataggio che fallisce | Regge: ogni riga finisce fermata o fallita, nessuna resta aperta |
| `c3` | «Ferma» col client vero, saldo o pulizia che non si scrivono | Regge: fermata, col testo a metà |
| `d1` | Tetto di 3 richieste, saldi e consumi mai scritti, 4 chat e 4 dettature | Regge: 3 partite, 3 risposte |
| `d2` | Lavoro di ricerca pagato col saldo non scritto | Regge: conta come partito, non riparte da solo |
| `e1` | Risposta non salvata con un marcatore dentro, domanda dopo, «Riprova» | Testo pulito. N1 e N2 |
| `f1` | Orologio indietro un momento | N4 |
| `g1` | Chat cancellata da sotto mentre risponde | Regge su Room: zero righe. Lo stato porta ancora il testo, ma chi cancella dalle schermate ferma prima il lavoro e il turno non può più pubblicare (letto) |
| `g2` | Chat temporanea non salvata | Regge: si cancella con le altre temporanee |
| `h1` | «Riprova» su una ricerca rimasta `RUNNING` | **A2** |

**Solo letti: 15.**

| Tentativo | Esito |
|---|---|
| `fenced` che cambia dopo che il testo è stato tenuto | Non può passare da vero a falso. `requiresPrivacyFence` è fisso, gli altri due si accendono prima dell'invio |
| Lettura privata in un turno partito pubblico | `TurnPrivacy.read` la rifiuta: regge |
| Ricerca nelle fonti che lascia un testo | `arrived` non viene mai scritto in quella strada: regge |
| Notifica, voce e pop-up | La notifica riceve `answer = null`, la voce si ferma su `Failed`, le altre app hanno la loro strada: regge |
| Testo tenuto che entra in titolo, ricordi o varianti di «Rigenera» | Vogliono un turno riuscito: regge |
| Testo a metà scritto sopra quello tenuto | Si aspetta chi scrive, poi la riga è chiusa e non si tocca: regge |
| Blocco dei ricordi dentro il testo | Sta nella domanda, non nella risposta: regge |
| `arrived()` che inghiotte un annullamento | Gira sempre in `NonCancellable`, anche dall'engine: regge |
| Altri `catch` nuovi (consumi, correzioni, testo a metà, pulizia) | Rilanciano l'annullamento o stanno in `NonCancellable`. Nel registro di Android va solo il tipo: regge |
| Correzioni: secondo invio dopo un consumo non scritto | `beforeDispatch` ne ammette uno: regge |
| Quanto si supera il tetto del giorno | **Zero**: conta le prenotazioni, non i consumi. Il totale in dollari che legge Notes perde invece una correzione per ogni riga non scritta |
| Tetto di token del Profilo con un saldo mancante | Resta il massimo prenotato, oppure si rifiuta: prudente |
| Attese: altri lettori o scrittori di `aria_cooldowns` | Tutti passano da `eligibility`: regge |
| `ModelliFoto`: un modello a pagamento con «Solo gratuiti» | Chi salta il primo no finisce per forza in `not_ready`: nessuna strada arriva al client |
| Foto arrivata, conto aperto e riconciliazione insieme | L'esecuzione esce da `active` dopo il saldo: regge |

## Dove non sono d'accordo

- **Col report:** le due righe di A2, e «cosa cambia solo con il disco che non scrive» per i turni riservati. D'accordo sul resto, e sul
  non mostrare i turni riservati senza salvataggio.
- **Con la verifica 2:** la correzione proposta in R3 (`abandonedForeground` che guarda solo `active`) è giusta ma incompleta. Non diceva che
  il recupero pretende di ritrovare tutte le righe: da lì nasce A1.
- **Con la verifica 1:** niente su questa parte.

## Cosa non ho verificato

- Telefono, tablet, rete e servizi veri, disco davvero pieno: i guasti di Room sono finti. La chiusura dell'app in A1 non l'ho vista su
  Android, ho visto l'errore che esce.
- Le schermate: che cosa si vede con un testo tenuto l'ho solo letto.
- La ricerca intera con la sintesi che non si salva: ho provato lo stato del lavoro, non tutto il percorso.
- Le suite complete dei tre moduli, `lintDebug` e l'APK. Non ho rifatto gli interruttori dell'autore.
- Una correzione di A1: l'ho descritta, non provata.
