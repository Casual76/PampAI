# Chiedi ad Aria · Verifica indipendente 1 del 18 dicembre

**Non unire ancora.** La scheda può dire che Aria ha iniziato a ricevere dati dal modello anche quando il fornitore ha emesso soltanto un segnale di fine generato in locale. Correggere R1 e coprire il caso prima dell’unione. Non ho trovato incompatibilità nel delta con .6d o ritaglio.

Ho esaminato solo `44948ce5..57df6fab339430869b04247f3e88b357ebedab16` e la sua integrazione su `185c85c2` nell’albero `65372947f65072153678369a93bae10dd81a2f01`. Le righe di PampAI si riferiscono a quell’albero, quelle dell’Engine a R38 `2f13ea06`. I casi sotto sono deduzioni dai sorgenti con istruzioni per ripeterli. Non ho eseguito il codice.

## R1 · Un flusso vuoto può risultare come ricezione dal modello

In `AssistExecutor.kt:1325–1331` il primo evento di qualunque tipo imposta `RECEIVING`. In `FromAppsRoute.kt:1019` appare «Aria ha iniziato a ricevere dati dal modello». R38 può produrre quell’evento da solo. A fronte di HTTP 200 con flusso vuoto, `AiHttp.kt:215–237` chiude il flusso senza inviare contenuto. `GeminiProvider.kt:98–105,516–522` emette comunque `Finish(STOP, …)`. Anche l’orchestratore esclude esplicitamente `Finish` dal primo dato ricevuto (`AiOrchestrator.kt:2017–2019`).

La scadenza è possibile tra quel segnale e il ritorno del fornitore. Dopo l’emissione, `ProviderAttemptLifecycle.kt:210–245` aspetta ancora gli osservatori, fra cui la registrazione del consumo in `RuntimeBudgetCoordinator.kt:389–408`. La guardia dell’ospite può chiudere la domanda nel frattempo.

**Come ripeterlo senza rete.** Usare il banco di `AssistTimeoutTest.kt:124–146` con una sola domanda senza pagina. Impostare `kit.model.stream = { listOf(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY)) }` e `kit.model.afterStream = { awaitCancellation() }`, poi leggere `saved(ask())`. Il banco emette l’evento e attende davvero prima del ritorno (`AssistTestKit.kt:249–256`). Il codice attuale porta a `timeout` con `RECEIVING` pur senza un solo dato del modello. Verificare che in questo caso la scheda eviti l’attribuzione e che con testo parziale conservi il dettaglio.

**Correzione minima.** Distinguere il solo segnale di fine dai dati nel rilevatore, oppure descrivere esclusivamente l’evento osservato. Per un esito ambiguo va bene anche il solo «Tempo scaduto». Lasciare intatti `onAnswer`, l’inoltro degli eventi e il blocco delle riprove dopo una spesa incerta.

## Due precisazioni sui limiti

- **Attesa.** In `AssistExecutor.kt:1304–1307,1325–1326,1531–1536` l’attesa inizia all’ingresso nel fornitore. Per esempio, con OpenRouter si può sospendere la lettura delle impostazioni in `FreeOnly.kt:206–210,281–284` fino alla scadenza. La chiamata interna non è ancora partita. Anche dopo uno strumento, le frasi di `FromAppsRoute.kt:1018,1022` vanno quindi lette come attesa locale del primo evento. Per togliere il dubbio userei «Aria ha chiesto una risposta e non ha ancora ricevuto dati per questo passaggio». Nessuna prova che la rete o il modello abbiano causato l’attesa.
- **Dieci minuti a pagina aperta.** `AssistTimings.kt:87–91,127–134,150–165` rifiuta una nuova lettura a 600 s dall’ingresso. La pagina conserva però l’ultimo valore finché cambia il flusso (`AssistHistoryStore.kt:230–235`, `FromAppsViewModel.kt:105–133`). Avviare A a 0 s e B a 1 s, salvare entrambi i timeout e tenere aperta la lista senza altri aggiornamenti. Con pulizia regolare, a 600 s sparisce A, B è ancora valida. A 601 s B scade ma può rimanere visibile fino a 630 s. Il calcolo dà 29 s in più in questo esempio. `AssistTimingsTest.kt:126–142` controlla una lettura diretta e poi avanza di 30 s. Non verifica la scheda aperta. È un limite della pulizia periodica dichiarata. Se i dieci minuti sono tassativi anche a schermo, notificare alla prima scadenza effettiva.

## Altri controlli e obiezioni

- **Voce e riservatezza.** R38 genera l’UUID e lo riporta nella voce (`AiAssistHost.kt:817,2594–2604,2623–2638`). `AssistTimings.kt:70–109,112–138` ammette solo risposta ordinaria fidata in primo piano, senza chat né campo history. Restano fuori none, full, file, dettatura, scrittura, background e richieste non fidate. Per la dettatura si vedano anche `AiAssistHost.kt:667,2199`. Niente abbinamenti per testo o vicinanza temporale. Fino a 32 posti complessivi, inclusi lavori e salvataggi in corso. Nessun nuovo contenuto in Room, indice, log o risposta al chiamante.
- **Salvataggio, revoca e ricerca.** `AssistHistoryStore.kt:125–129,157–189,246–264` pubblica dopo la scrittura riuscita e scarta su rifiuto, coda piena o rimozione. Il salvataggio tardivo cerca la stessa istanza e non ricrea una misura rimossa. Ho seguito revoca e dimenticanza in `AssistRevocationCoordinator.kt:123–130,146–175`, impostazioni in `SettingPorts.kt:196–199` e pagina in `AssistAppsViewModel.kt:186–190`. Lista e ricerca usano la voce Room attuale e il suo identificatore (`FromAppsRoute.kt:379–389,509–512,598–602,938–945`). L’avviso di mancata scrittura rimane separato.
- **Durata e comportamento.** `PampaiAssistHosting.kt:268–283` registra l’ingresso una volta prima della costruzione differita. La durata monotona termina alla consegna a `record`, prima della coda. Include eventuali conferme e riguarda l’intera parte osservata. Non misura la durata dell’ultimo passo né l’intervallo precedente all’esecutore. I 1.646 e 60.008 ms segnalati da FluidWeather senza pagina non bastano a ricostruire la causa. Nessuna attribuzione retroattiva.
- **Strumenti e costi.** `AssistExecutor.kt:375–393,1299–1351` mantiene la validazione stretta e la barriera contro nuove spese. R38 valida prima della preparazione (`AiOrchestrator.kt:2162–2180`). L’uscita conta solo se la preparazione ha restituito un’esecuzione. Il contatore delle letture parallele si chiude all’ultima uscita. Non ho trovato nuove chiamate al servizio, nuovi tentativi o cambi di limiti.

## Prove e confini della verifica

**Eseguito in sola lettura.** Confrontati i due delta Git con identificatori completi dei file e modalità. Sono identici su tutti i 15 percorsi. Entrambi superano `git diff --check`. Ho ricalcolato gli hash Java dei nove pacchetti della tabella R38 e delle varianti `.debug` e `.dev` ottenendo 27 valori distinti. L’UUID resta la chiave della domanda.

**Evidenza preesistente.** In `D:\pampai-build\assist-tempi-impl` ho letto i log e ricontato i 17 XML con prove. Il primo giro rosso fallisce a `FromAppsTimeoutTest.kt:84`. Il giro intermedio fallisce su larghezza e argomenti. L’ultimo, `assist-tempi-larghezza`, termina con PASS in 83 s, 140 prove core e 37 di interfaccia, zero fallimenti, errori o salti. La prova sugli argomenti ora controlla entrambi i rifiuti e zero esecuzioni del ponte (`AssistTimeoutTest.kt:260–275`).

Le due domande sovrapposte del banco usano lo stesso chiamante. Due app diverse sono coperte a livello del registro in `AssistTimingsTest.kt:89–112`. `AssistParallelTest.kt:61–65` chiama direttamente l’esecutore, senza la diagnostica dell’ospite. Manca quindi una prova completa di due app con timeout simultanei fino alla ricerca. Il test di ricerca a testo doppio usa una misura preparata. Gli XML documentano il banco del ramo, non una nuova esecuzione sull’albero integrato.

Nessuna build, rete, dispositivo, modifica al codice o commit. Resta non verificato il comportamento sul telefono.
