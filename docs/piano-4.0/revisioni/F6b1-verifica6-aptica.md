# F6b1 · Verifica 6 indipendente dell’aptica

**UNISCE nel perimetro aptico di `ef20db5..8ce4f02`.** B1, C1, C2 e C3 della verifica 5 sono chiusi. Non ho individuato regressioni concrete introdotte da questo delta nei percorsi esaminati.

Ho confrontato `F6b1-verifica5-aptica.md:7–39`, `F6b1-brief.md:488–545,547–576,682–701` e `F6b1-report.md` § 16 con le modifiche di produzione e le prove. Le righe di codice e test si riferiscono a `8ce4f02`. Le conclusioni sul comportamento sono deduzioni statiche. Non ho eseguito build o test, né consultato la VM, l’engine o dispositivi.

## B1 · Bloccante · Chiuso

`ReplyHaptics.kt:87–109,169–188,195–207` conserva il ticker con `remember` fuori dai lavori cancellati per focus e ciclo di vita. Alla ripartenza svuota i dovuti e salta il primo testo visibile. In `ReplyTicker.kt:58–67,74–83,98–99` il reset lascia intatto `lastTickAt`. Sia il risveglio sia `poll` rispettano gli 84 ms. Una lettera arrivata a +64 ms deve quindi aspettare altri 20 ms. Il tredicesimo tick può cadere al più presto a +1.008 ms.

`ReplyHapticsTest.kt:274–302` ripete il caso con `On` e moto ridotto, sia per il focus sia per `RESUMED → STARTED → RESUMED`. Controlla la disiscrizione e la nuova iscrizione, la ripresa dei tick, ogni coppia e ogni finestra mobile di 1.000 ms. La VM dichiara il passaggio da 13 richieste in 988 ms al minimo di 84 ms e al massimo di 12 richieste per secondo (`F6b1-report.md:1364–1372`). La prova pura sui 4.000 caratteri rimane in `ReplyTickerTest.kt:20–55`.

## C1 · Da correggere · Chiuso

`ChatViewModel.kt:797–829` pubblica il campione prima dell’evento. Un nuovo stato occupato dopo `Done` cambia il numero di risposta nella stessa visita (`ReplyHaptics.kt:36–47`). L’attesa della prima fine termina al cambio di risposta e la consegna resta valida nella stessa visita. Il controllo del turno blocca i vecchi tick e impedisce alla prima fine di chiudere la seconda risposta (`ReplyHaptics.kt:103–131,179–188`).

`ReplyHapticsTest.kt:304–331` attraversa `send` e la coda del ViewModel, sblocca il controllo preliminare a +80 ms e verifica due fini con testi uguali e tick confinati alla seconda risposta. Il runtime è simulato e il test immette a mano il secondo `Working` dopo aver verificato l’invio (`ChatVmFixture.kt:99–112`). La VM dichiara due fini a 144 e 1.594 ms, prima solo la seconda (`F6b1-report.md:1374–1379`). A parità di millisecondo l’ordine della traccia è riportato dal verbale VM. L’asserzione a riga 330 verifica l’intervallo temporale inclusivo.

## C2 · Da correggere · Chiuso

Nel passaggio A → B → A con risposta in corso, `ChatViewModel.kt:806–823,1499–1505` distingue il cambio di conversazione dall’assegnazione del primo ID alla domanda dell’app. La visita di rientro conserva «Ciao» come testo già letto anche nei campioni successivi. Al cambio d’identità il ticker salta questa base prima di contare le aggiunte (`ReplyHaptics.kt:40–47,174–191`). La distinzione corrisponde alla selezione della sola chat aperta e all’assegnazione congiunta di chat e proprietario in `AssistantRuntime.kt:380–385,396–407`.

`ReplyHapticsTest.kt:338–356` verifica 600 ms di silenzio al rientro e un solo tick aggiuntivo per «!». Le righe 358–410 coprono il ritorno dalla chat vuota e il primo ID durante la scrittura o 80 ms dopo `Done`. La VM dichiara eliminata la ripetizione a 982 e 1.066 ms e conservata una sola fine in entrambi i casi di assegnazione dell’ID (`F6b1-report.md:1381–1388`).

## C3 · Da correggere · Chiuso

`ChatViewModel.kt:588–601,622–624,823–829` associa l’identità all’evento all’emissione. `ChatRoute.kt:189–194` passa i due flussi identificati. `ReplyHaptics.kt:103–131,207` verifica visita e primo piano alla ricezione e di nuovo dopo l’attesa. Per i tick verifica anche risposta corrente, presenza del testo e mancata chiusura. Due testi uguali in visite diverse non autorizzano la consegna. Per la fine basta la stessa visita, come richiesto da C1.

`ReplyHapticsTest.kt:105–119,412–451` trattiene l’evento prima del consumatore, cambia visita e solo allora lo libera. Verifica B vuota, B con lo stesso testo e tick propri, e A → B → A. La prova a righe 243–257 copre il cambio durante un’attesa già iniziata. La VM dichiara eliminate le fini indebite a 128 e 760 ms (`F6b1-report.md:1390–1397`).

## Limiti delle prove e regressioni

Il limite di B1 vale finché la pagina resta composta. Uno smontaggio completo ricrea il ticker. Un passaggio interamente saltato a monte da `StateFlow` non genera una visita osservabile. Non ho riscontrato in questi limiti un nuovo percorso di regressione del delta. Sul rischio temporale N1, `ReplyHaptics.kt:120–131` chiude il turno corrente anche dopo il timeout. `ReplyHapticsTest.kt:453–472` congela l’orologio del ticker e controlla sia il silenzio dopo la fine sia la risposta successiva. Questo non simula un blocco del filo principale (`F6b1-report.md:1448–1457`).

**Esiti dichiarati dalla VM.** Il § 16 documenta la base rossa e i lotti verdi da 105/105 e 108/108, poi 1.585/1.585 sull’intera suite (`F6b1-report.md:1337–1360,1486–1512`). Ho verificato nel diff che tra `4925043` ed `ef20db5` cambiano solo cinque verbali. Non ho verificato direttamente log o XML. Il registro conta le richieste aptiche. La vibrazione fisica resta non verificata.
