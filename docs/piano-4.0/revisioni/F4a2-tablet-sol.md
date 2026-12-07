# F12.pampai.4a2 · Collaudo sul tablet Samsung SM-X710

**Verdetto PASS.** Sul Samsung SM-X710 (`R52X50DKRBW`, Android 17.0, API 37) «Altro…» si apre e resta utilizzabile sia in Debug sia in `prova` R8. Lo spegnimento osservato su `Medium_Phone` API 37 al tocco su «Altro…» non si è riprodotto sul tablet. La causa dello spegnimento dell’AVD resta indeterminata. [Rapporto emulatore](D:/t3-worktrees/pampai/f12-4a2/docs/piano-4.0/revisioni/F4a2-emulatore-sol.md)

Collaudo del 7 dicembre 2026, dalle 19:40 alle 19:47 CET. Ho usato gli APK forniti per `d0eb1f5` su installazioni pulite di `dev.pampa.pampai.debug`, saltando la configurazione delle chiavi. Il worktree era a `bd6dac2`, che aggiunge un rapporto rispetto al commit in prova. Ho verificato la firma dei due APK con `apksigner`, che riporta lo stesso SHA-256 del certificato `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`.

| APK | Versione sul tablet | SHA-256 del file |
| --- | --- | --- |
| [app-debug.apk](D:/pampai-build/f12-4a2/app/outputs/apk/debug/app-debug.apk) | `1.4.0`, code 11 | `60693af7fd77bbbed60837d5ad3cf12ae243889ead37f6d6fa082d77ad990ffd` |
| [app-prova.apk](D:/pampai-build/f12-4a2/app/outputs/apk/prova/app-prova.apk) | `1.4.0-prova`, code 11. La variante eredita minificazione e riduzione delle risorse da `release`. | `ab36f867e4addafdec09e4373bc830a089eae5e5adb7857f73cc2bc21c079ba5` |

## Controlli

| Variante | Controllo | Esito | Evidenza |
| --- | --- | --- | --- |
| Tablet | Presenza iniziale dei pacchetti | PASS | La prima interrogazione ha trovato la produzione. La verifica esplicita sullo user 0 ha confermato il solo `dev.pampa.pampai` e l’assenza di `dev.pampa.pampai.debug` prima dell’installazione. |
| Debug | Installazione, avvio e Consumi | PASS | Installazione riuscita. Percorso Home → Conversazioni → Impostazioni → AI e modelli → Consumi. Il preset selezionato mostra `0 / 20 tentativi oggi (0%)`. PNG 01 e 03. |
| Debug | Apertura di «Altro…» sul tablet Android 17 | PASS | `FluidPromptAlert` si apre con `20` preselezionato, tastiera numerica e azioni disponibili. Nessun blocco o crash durante il percorso. PNG 01. |
| Debug | `abc`, Salva e Annulla | PASS | `abc` fa apparire subito «Inserisci solo cifre» e disabilita «Salva». Il tocco su «Salva» lascia il dialogo aperto. «Annulla» lo chiude e il preset resta `20/giorno`. PNG 02–03. |
| Debug | K1 in Profilo → Aggiornamenti del profilo → Limiti degli aggiornamenti | PASS | Con `20/giorno` attivo in Consumi, ho ispezionato il foglio dall’intestazione ai pulsanti finali. `spend-cap-daily` è assente. I limiti propri degli aggiornamenti sono visibili. PNG 03–05. |
| Prova R8 | Sostituzione di Debug e primo avvio | PASS | Disinstallazione Debug riuscita, poi installazione di `app-prova.apk` su user 0 e avvio di `1.4.0-prova`. |
| Prova R8 | Home e `AriaDrawer` | PASS | Home di Aria con suggerimenti e compositore. «Conversazioni» apre il drawer con «Dalle app». PNG 06–07. |
| Prova R8 | Dalle app | PASS | Una sola intestazione «Dalle app», stato «Nessuna richiesta dalle app». Il pulsante in alto a destra apre «App che usano PampAI». PNG 08–09. |
| Prova R8 | App che usano PampAI | PASS | Elenco caricato. Nella scheda Pampa Notes «Può chiedere» passa da spento ad acceso e la riga diventa «Consentita». «Può proporre ricordi» passa da acceso a spento e compare «ricordi bloccati». Modifiche applicate nelle impostazioni della build di prova. PNG 09–10. |
| Prova R8 | Consumi, periodi e preset | PASS | «Oggi» selezionato all’apertura. Passaggio a «7 giorni» e poi «30 giorni» confermato. Il preset `20/giorno` mostra `0 / 20 tentativi oggi (0%)`. PNG 11. |
| Prova R8 | Apertura di «Altro…» sul tablet Android 17 | PASS | Stessa apertura stabile con `20` preselezionato e tastiera numerica. PNG 12. |
| Prova R8 | `abc`, Salva e Annulla | PASS | Errore visibile, «Salva» disabilitato, dialogo ancora aperto dopo il tocco sul pulsante. Dopo «Annulla», lo snapshot conferma `20/giorno` selezionato. PNG 13. |
| Prova R8 | K1 in Profilo → Aggiornamenti del profilo → Limiti degli aggiornamenti | PASS | Con tetto 20 attivo, `spend-cap-daily` è assente in tutto il foglio, fino a «Chiudi». PNG 11, 14–15. |
| Prova R8 | Processo unico | PASS | `ps -A -o PID,NAME` mostra solo `26039 dev.pampa.pampai.debug` e nessun sottoprocesso del pacchetto, sia prima delle chiamate Binder sia dopo il deep link. Il PID precedente `25434` era già stato fermato dal sistema con motivo `SPEG` prima dell’avvio manuale. |
| Prova R8 | Binder · `assist_scope` | PASS | `content call` da shell su `content://dev.pampa.pampai.debug.ai.assist` restituisce `SecurityException` per firma diversa. |
| Prova R8 | Binder · `assist_ask` | PASS | Stesso rifiuto esplicito per firma diversa. |
| Prova R8 | Binder · `memory_propose` | PASS | Stesso rifiuto esplicito per firma diversa. |
| Prova R8 | `OPEN_ASSIST_CHAT` con ID inesistente | PASS | Da «Aggiornamenti del profilo», avvio tramite `agent-device` dell’activity `dev.pampa.pampai.debug/dev.pampa.pampai.assist.AssistGateActivity` con l’azione `OPEN_ASSIST_CHAT` e l’extra stringa `qa-4a2-chat-inesistente-0001`. Logcat registra l’intent della shell con gli extra, poi il nuovo intent a `MainActivity`. Home visibile e stesso PID. Verificato il percorso da shell. PNG 16. |
| Debug | Logcat | PASS | 3.960 righe pertinenti, incluso PID `23884`. Zero crash, ANR, `NoClassDefFoundError`, `NoSuchMethodError`, `AbstractMethodError` e corrispondenze con i pattern delle credenziali controllate. [Log Debug](D:/pampai-build/f12-4a2/qa-logcat-tablet-debug.txt) |
| Prova R8 | Logcat | PASS | 7.170 righe pertinenti, inclusi i PID `25434` e `26039`. Gli stessi controlli danno tutti zero. [Log Prova R8](D:/pampai-build/f12-4a2/qa-logcat-tablet-prova.txt) |
| Tablet | Pulizia finale | PASS | Sessione `agent-device` chiusa. `uninstall --user 0 dev.pampa.pampai.debug` restituisce `Success`. La lista filtrata dello user 0 alle 19:47:31 contiene solo `package:dev.pampa.pampai`, come all’inizio. Il pacchetto di produzione è stato solo enumerato. |

Per i tre test Binder il testo di `content call` riporta la `SecurityException` anche con codice di uscita shell 0. I log provengono da tutti i buffer per le finestre effettive di prova (Debug 19:40:54–19:43:53, R8 19:43:58–19:47:34), filtrati per PID o riferimento esatto al pacchetto di prova. Il controllo delle credenziali ha cercato il valore finto autorizzato e le forme attese Groq, Gemini, OpenRouter e Bearer. Entrambe le sessioni sul tablet sono state eseguite senza configurare credenziali.

La migrazione Room v9 → v10, il backup v9, colonna e indice `callerApp` e la conservazione del DataStore con chiave finta sono coperti dalla prova precedente su emulatore. Sul tablet, i dataset puliti hanno permesso di verificare gli stati vuoti. Il raggruppamento Consumi «Per app» con eventi reali è fuori dall’evidenza raccolta. [Rapporto emulatore](D:/t3-worktrees/pampai/f12-4a2/docs/piano-4.0/revisioni/F4a2-emulatore-sol.md)

## Difetti visivi in tutta l'app

Ho aperto e ispezionato singolarmente tutti i 16 PNG da 1600 × 2560 pixel salvati in `qa-screens-tablet`. Nessun difetto visivo bloccante nelle schermate del piano. In entrambe le build l’indicatore dei gesti si sovrappone a parte della nota quando questa raggiunge il bordo inferiore del foglio «Limiti degli aggiornamenti» (04 e 14). La nota si legge interamente dopo lo scorrimento (05 e 15). Lo stesso indicatore sfiora il testo della scheda Fluid Keyboard al bordo inferiore della lista consensi (10).

| PNG ispezionato | Osservazione |
| --- | --- |
| [01-debug-altro-dialogo.png](D:/pampai-build/f12-4a2/qa-screens-tablet/01-debug-altro-dialogo.png) | Titolo, valore `20`, azioni e tastiera numerica visibili. Il dialogo è sopra la tastiera. |
| [02-debug-altro-abc.png](D:/pampai-build/f12-4a2/qa-screens-tablet/02-debug-altro-abc.png) | Campo `abc`, messaggio rosso su due righe e «Salva» disabilitato. Entrambe le azioni restano visibili. |
| [03-debug-consumi-dopo-annulla.png](D:/pampai-build/f12-4a2/qa-screens-tablet/03-debug-consumi-dopo-annulla.png) | «Oggi» e `20/giorno` selezionati. Grafico e riepilogo `0 / 20` leggibili. |
| [04-debug-limiti-aggiornamenti.png](D:/pampai-build/f12-4a2/qa-screens-tablet/04-debug-limiti-aggiornamenti.png) | Inizio del foglio con campi richieste, token e spesa. Indicatore di navigazione sovrapposto alla nota al bordo inferiore. |
| [05-debug-limiti-aggiornamenti-fondo.png](D:/pampai-build/f12-4a2/qa-screens-tablet/05-debug-limiti-aggiornamenti-fondo.png) | Date e azioni «Salva questi limiti» e «Chiudi» visibili dopo lo scorrimento. Nota sulla spesa interamente leggibile. |
| [06-prova-home.png](D:/pampai-build/f12-4a2/qa-screens-tablet/06-prova-home.png) | Home di Aria, suggerimenti, ingresso al drawer e compositore leggibili. |
| [07-prova-drawer.png](D:/pampai-build/f12-4a2/qa-screens-tablet/07-prova-drawer.png) | «Dalle app» visibile come prima voce del gruppo. Nessuna voce troncata. |
| [08-prova-dalle-app.png](D:/pampai-build/f12-4a2/qa-screens-tablet/08-prova-dalle-app.png) | Titolo unico, stato vuoto e pulsante dei consensi in alto a destra visibili. |
| [09-prova-app-che-usano-pampai.png](D:/pampai-build/f12-4a2/qa-screens-tablet/09-prova-app-che-usano-pampai.png) | Elenco leggibile con icone per le app installate e dicitura per quelle assenti. |
| [10-prova-toggle-consensi.png](D:/pampai-build/f12-4a2/qa-screens-tablet/10-prova-toggle-consensi.png) | «Può chiedere» acceso, «Può proporre ricordi» spento e stato della riga aggiornato. L’indicatore dei gesti si sovrappone al testo della scheda in coda. |
| [11-prova-consumi-tetto-20.png](D:/pampai-build/f12-4a2/qa-screens-tablet/11-prova-consumi-tetto-20.png) | Tre periodi visibili, «30 giorni» e `20/giorno` selezionati. Conteggio `0 / 20` e grafico leggibili. |
| [12-prova-altro-dialogo.png](D:/pampai-build/f12-4a2/qa-screens-tablet/12-prova-altro-dialogo.png) | Dialogo R8 con `20` preselezionato e azioni visibili sopra la tastiera. |
| [13-prova-altro-abc.png](D:/pampai-build/f12-4a2/qa-screens-tablet/13-prova-altro-abc.png) | Errore completo con `abc` e «Salva» disabilitato, come in Debug. |
| [14-prova-limiti-aggiornamenti.png](D:/pampai-build/f12-4a2/qa-screens-tablet/14-prova-limiti-aggiornamenti.png) | Parte alta del foglio R8. Stessa sovrapposizione dell’indicatore alla nota sul bordo inferiore. |
| [15-prova-limiti-aggiornamenti-fondo.png](D:/pampai-build/f12-4a2/qa-screens-tablet/15-prova-limiti-aggiornamenti-fondo.png) | Parte finale del foglio R8, con date e azioni raggiungibili. Nota interamente leggibile. |
| [16-prova-open-assist-chat-home.png](D:/pampai-build/f12-4a2/qa-screens-tablet/16-prova-open-assist-chat-home.png) | Home ripristinata dal deep link. Suggerimenti, menu e compositore visibili. |
