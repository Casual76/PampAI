# F12.pampai.1 — Verifica indipendente sull’emulatore

**Verdetto complessivo: NON PASSA.** La migrazione conserva la chiave finta e l’avvio arriva alla schermata prevista. La variante R8 risponde ai tre copioni e torna alla chat dopo il rifiuto del microfono, senza crash o valori di chiavi nei log. Restano sovrapposizioni di testo con le barre in più schermate, il segnaposto della chiave è troncato e Consumi mostra l’etichetta interna inglese «router».

- Ramo `f12/1b-engine-4`, commit `06baf7c9ed25bdcde7b78c1e79a4aa4d96454dca`. Fluid Engine 4.0.0-dev R32, gitlink `610f78c5cb09c16f31b7b37354e10be2e1ff4a08`.
- Collaudo del 6 dicembre 2026 con GPT-6.2 Sol xhigh su `Medium_Phone` / `emulator-5554`, schermate da 1080 × 2400. L’AVD era fermo ed è stato avviato con `emulator.exe -avd Medium_Phone -port 5554 -gpu host`, dopo aver acquisito `pampai-f1b-emu` alle 23:27:01 ora locale.
- Installazioni e operazioni sul pacchetto di test in utente Android 0. Avvii, gesti, testo e schermate con la sessione T3 e il suo `agent-device`. Una cattura prima di ogni tocco o scorrimento. Le 45 schermate sono state osservate tutte, comprese quelle intermedie. Nessun video.
- Solo `dev.pampa.pampai.debug`. I test in chat hanno usato il servizio finto e lo strumento di sola lettura `aiuto`. Nessun intervento sulle app o sui dati di Alessio, sulla scelta dell’assistente Android o sul foglio di condivisione. Ho scritto solo questo rapporto nel worktree e ho usato gli APK già consegnati per il commit indicato. Durante il collaudo sono comparse modifiche concorrenti nel worktree. HEAD è rimasto al commit verificato.

## APK verificati prima dell’installazione

`Get-FileHash -Algorithm SHA256` ha restituito i tre SHA-256 attesi dal brief. I due APK debug si presentano entrambi ad Android come `1.4.0`, codice 11. La prova distingue i binari tramite percorso, hash e ordine di installazione.

| APK | Percorso | SHA-256 |
| --- | --- | --- |
| 1.4.0, Engine 3.0.4 | `D:\pampai-build\f12-1a\app\outputs\apk\debug\app-debug.apk` | `3CC181C4E961FCAAE409B50F53EFC6A5A89D3CD837893EF57F38C269DF67313A` |
| Debug R32 | `D:\pampai-build\f12-1b\app\outputs\apk\debug\app-debug.apk` | `471CA80FFC93FE07E8E5815AD189FF77A974972C6659D6A14E1AC0E5B3C80DC0` |
| Prova R32 | `D:\pampai-build\f12-1b\app\outputs\apk\prova\app-prova.apk` | `D9FE8BC00B191D11BFDA939A58E6E30300E565038B76C2268EEE5D25B743FC9F` |

## Prova 1 — Chiave da 1.4.0 a R32 (PA-18 / PA-23) · PASSA

1. `adb -s emulator-5554 uninstall --user 0 dev.pampa.pampai.debug` ha risposto `Failure [not installed for 0]`, precondizione attesa. `adb -s emulator-5554 install --user 0 <APK 1.4.0>` ha risposto `Success`.
2. JSON inviato via stdin direttamente a `adb shell -T "run-as dev.pampa.pampai.debug sh -c 'cat > files/keys-import.json'"`. `run-as … wc -c files/keys-import.json` ha indicato 44 byte. Il broadcast `KEYS --es op import` ha risposto `result=-1, data="caricate: groq · la verifica arriva nel registro"`. `run-as … ls files/` ha poi confermato l’assenza di `keys-import.json`. La ricerca del valore finto in `logcat -d -s KeysImport` ha dato zero corrispondenze.
3. `adb -s emulator-5554 install -r --user 0 <APK debug R32>` ha risposto `Success`. Nessuna disinstallazione tra i due APK. Il broadcast `KEYS --es op status` ha risposto `result=-1, data="chiavi: groq presente, gemini assente, openrouter assente"`.
4. `agent-device open dev.pampa.pampai.debug` ha aperto «Ciao, sono Aria» (01). È una prova dell’avvio dati dal percorso effettivamente eseguito. `MainActivity` rende `PampaiRoot` quando lo stato di `DataStartup` è usabile. [MainActivity.kt](../../../app/src/main/kotlin/dev/pampa/pampai/MainActivity.kt#L139) · [StartupPage.kt](../../../app/src/main/kotlin/dev/pampa/pampai/StartupPage.kt#L63)
5. `KEYS --es op clear` ha risposto `tolte tutte le chiavi: groq, gemini, openrouter`. Lo `status` successivo ha mostrato tutti e tre assenti.

Il primo tentativo di importazione ha prodotto `JsonDecodingException` perché la funzione PowerShell usata per invocare ADB aveva scartato lo stdin. L’invio diretto ad ADB ha risolto l’errore prima dell’aggiornamento. Uno `status` aggiuntivo su 1.4.0 ha risposto `op sconosciuta: usa import o clear`. Il controllo richiesto di `status` è riuscito dopo l’aggiornamento.

I broadcast di questa sezione hanno usato `adb -s emulator-5554 shell am broadcast --user 0 --include-stopped-packages -a dev.pampa.pampai.debug.KEYS -p dev.pampa.pampai.debug --es op <import|status|clear>`.

## Prova 2 — Variante prova R8 · Flussi funzionali riusciti, difetti UI

- **Installazione e manifest.** Disinstallazione del debug e installazione pulita di `app-prova.apk` con `--user 0`, entrambe `Success`. `dumpsys package dev.pampa.pampai.debug` ha restituito `versionName=1.4.0-prova`, `versionCode=11`, `android.permission.RECORD_AUDIO`, `CopioneReceiver` e zero righe per `KeysImportReceiver`. Anche il manifest dell’APK (`aapt2 dump xmltree <APK> --file AndroidManifest.xml`) conferma l’assenza di `KeysImportReceiver` e di `FaultReceiver`. Il riferimento «CopioneReceiver / FaultReceiver» del copione va quindi letto tenendo conto che il ricevitore dei guasti è dichiarato nel solo manifest debug. Il mapping di prova riporta `# compiler: R8`, versione 8.13.19, e contiene `CopioneReceiver`. [build.gradle](../../../app/build.gradle#L140) · [Manifest prova](../../../app/src/diProva/AndroidManifest.xml#L17) · [Manifest debug](../../../app/src/debug/AndroidManifest.xml#L22)
- **Attivazione e onboarding.** `COPIONE --es op on --es copione testo` ha risposto `copione testo acceso … chiave finta salvata per groq`. `status` ha dato `copione testo · chiavi: groq finta … Aria spenta, consenso non dato`. Ho attraversato «Ciao, sono Aria», «Le chiavi», le due posizioni di «Il consenso» e «Voce e tasto di accensione», quindi «Fine, andiamo in chat» (02–07). La chat principale appare edge-to-edge, con sfondo chiaro continuo sotto la barra gestuale e compositore sopra di essa (07).
- **Testo.** A «Dimmi una frase di prova» è arrivato «Risposta di prova dal copione: il servizio finto funziona, niente rete e niente chiavi» (08–09).
- **Strumento.** `on strumento` e `status` hanno confermato `copione strumento`, `groq finta` e consenso dato. «Mostrami lo strumento di prova» ha prodotto «Ho usato aiuto» e la risposta «Copione “strumento”: ho chiamato “aiuto” e ho letto…», con il contenuto restituito (10–11). L’ultima parola spezzata è già nel testo generato dal copione, che limita il risultato a 160 caratteri. [ScriptedProvider.kt](../../../app/src/diProva/kotlin/dev/pampa/pampai/prova/ScriptedProvider.kt#L108)
- **Errore.** `on errore` e `status` hanno confermato `copione errore`. «Simula un errore di servizio» ha mostrato l’errore di Groq con «Riprova» e «Dettagli» (12–13). La navigazione ha continuato a funzionare.
- **Impostazioni.** Ho aperto «Impostazioni», «AI e modelli», «Modelli predefiniti», «Il tuo profilo», «Memoria», «Aggiornamenti del profilo» e «Consumi» (14–30). «Modelli predefiniti» mostra «Svelta», «Equilibrata», «Accurata» e «Solo modelli gratuiti». Toccando «Svelta» è cambiata la selezione da «Equilibrata» a «Svelta» e il modello di conversazione da Qwen 3.8 27B a GPT-OSS 20B. La scelta è rimasta dopo il riavvio (41). «Consumi» mostrava 8 richieste, 180 token e 0 $ di spesa nel copione (27).
- **Microfono.** Il tasto «Parla» ha aperto il dialogo di sistema `Allow PampAI debug to record audio?` con l’opzione `Don’t allow` (31). Dopo `agent-device alert dismiss` sono tornati chat e compositore utilizzabili (32). `dumpsys` ha dato `RECORD_AUDIO: granted=false, flags=[ USER_SET|USER_SENSITIVE_WHEN_GRANTED|USER_SENSITIVE_WHEN_DENIED]`. Il ritorno senza crash è verificato. L’avviso applicativo transitorio previsto dal codice non è visibile nel fotogramma dopo il rifiuto. [ChatViewModel.kt](../../../feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatViewModel.kt#L490)
- **Spegnimento.** `COPIONE --es op off` ha risposto `copione spento … chiave finta tolta`. `status` ha dato `copione spento · chiavi: groq assente, gemini assente, openrouter assente · Aria accesa, consenso dato`.

I broadcast del copione hanno usato `adb -s emulator-5554 shell am broadcast --user 0 --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es op <on|off|status>`, con `--es copione <testo|strumento|errore>` per `on`.

## Prova 3 — Italiano su Android in inglese (PA-08) · Etichetta da localizzare

`adb shell getprop persist.sys.locale` era vuoto. `adb shell settings --user 0 get system system_locales` ha restituito `en-US` prima delle prove e alla fine. Il dialogo microfono in inglese conferma anche visivamente la lingua di Android. Il riavvio di PampAI è avvenuto con l’equivalente T3 `agent-device open dev.pampa.pampai.debug --relaunch`.

- Dopo il riavvio, chat, menu conversazioni, profilo, impostazioni, stato «Configura i servizi», stili e «Chiavi e privacy» sono in italiano (33–45). Lo stesso `en-US` era attivo durante «Il consenso» (04–05). Anche le etichette di accessibilità campionate, fra cui «Torna all’inizio», «Indietro» e «Chiudi il menu di navigazione», erano in italiano.
- Ho riacceso brevemente il copione per rendere di nuovo visibili gli stili dopo il riavvio (41). Nessuna domanda in questa fase. Dopo le catture ho eseguito di nuovo `off` e `status`, con conferma `copione spento` e `groq assente`.
- Nessun blocco di testo in inglese dovuto al fallback del Fluid Engine nelle schermate percorse. «API Keys» e «Create API Key» (44–45) sono i nomi dei comandi del sito Groq nell’istruzione italiana dell’engine. «router» in Consumi (27) è invece un’etichetta grezza esposta da PampAI tramite `model.kind.lowercase()`, visibile anche sul sistema inglese. La richiesta di un’interfaccia integralmente localizzata rimane aperta per quella voce. [FluidAiSettingsStrings.kt](../../../engine/engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/strings/FluidAiSettingsStrings.kt#L45) · [UsageRoute.kt](../../../feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/usage/UsageRoute.kt#L119)

## Difetti visivi in tutta l’app

| Dove | Evidenza | Riferimento |
| --- | --- | --- |
| Consenso e Consumi | La barra gestuale attraversa una riga di testo, rispettivamente «Keystore del dispositivo. I consumi…» e «…per sapere cosa varrebbe» (04, 27). La riga del consenso diventa interamente leggibile scorrendo (05). In Modelli e Aggiornamenti del profilo (17–18, 23, 41) si vede affiorare il contenuto successivo sotto la fascia gestuale. | [OnboardingRoute.kt](../../../feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/onboarding/OnboardingRoute.kt#L121) · [UsageRoute.kt](../../../feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/usage/UsageRoute.kt#L58) · [FluidScreen.kt, padding inferiore](../../../engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidScreen.kt#L1255). L’attribuzione del difetto al singolo livello degli inset resta da verificare. |
| Chat con conversazione lunga | Dopo la terza domanda, la prima riga della risposta precedente affiora sotto la barra superiore e si sovrappone visivamente alla fascia del titolo. Resta visibile dopo il ritorno alla chat e dopo il rifiuto del permesso (13, 30, 32). In chat vuota, barra gestuale e compositore appaiono correttamente separati (07, 33). | [ChatRoute.kt, area e padding della lista](../../../feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt#L314). |
| Le chiavi e Chiavi e privacy | Con Groq già configurato, la riga con occhio, «Verifica» e «Rimuovi» accorcia «Nuova chiave» a «Nuova chia…» (03, 44–45). Il testo intero è presente nell’albero di accessibilità. | [FluidAiKeySetup.kt, composizione della riga](../../../engine/engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/settings/FluidAiKeySetup.kt#L143) · [AssistantSettingsItems.kt, testo di PampAI](../../../feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsItems.kt#L75). |
| Impostazioni | «Indietro» da «Modelli predefiniti» salta «AI e modelli» e torna a «Impostazioni» (19, 42). Da «Consumi», aperto dalla stessa pagina «AI e modelli», torna invece al genitore visibile (28). | [PampaiRoot.kt, apertura delle sottosezioni](../../../feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt#L365). |
| Consumi | Si vede «router · 3 richieste» mentre il resto della schermata è in italiano (27). | [UsageRoute.kt](../../../feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/usage/UsageRoute.kt#L119). |

Il contrasto delle azioni principali e delle icone è leggibile nelle catture di onboarding, chat, menu, impostazioni, profilo e memoria. Il vetro dei controlli, del compositore e delle schede è visibile. Il menu aperto oscura la chat a lato e il dialogo microfono oscura la schermata sottostante (14, 31, 34, 37). Ho controllato i fotogrammi in tema chiaro e con navigazione gestuale. Tema scuro, navigazione a tre tasti, animazioni, audio effettivo, dispositivi fisici e prestazioni restano fuori dalla prova.

## Logcat e restituzione

- `adb -s emulator-5554 logcat -b all -d -T '12-06 22:28:10.000' -v threadtime` ha restituito 54.163 righe fino alle 22:38:27 UTC. `FATAL EXCEPTION` 0, eventi crash/ANR di `dev.pampa.pampai.debug` 0, avvii del suo processo 4. Il buffer `-b crash` nello stesso intervallo è vuoto. `logcat -d -s KeysImport` conteneva 7 righe del tag e zero corrispondenze del valore di prova.
- Scansione finale di tutti i buffer dall’inizio della prova alle 22:41:54 UTC, sotto lucchetto. Su 57.796 righe, zero corrispondenze esatte del valore di migrazione, zero della sentinella interna di Copione e zero delle forme complete cercate per chiavi Groq, Gemini e OpenRouter. Ho salvato solo questi conteggi.
- `adb -s emulator-5554 uninstall --user 0 dev.pampa.pampai.debug` ha restituito `Success`. `dumpsys package` ha confermato `Unable to find package: dev.pampa.pampai.debug`, anche dopo il controllo finale. La lingua è rimasta `en-US`. La sessione Device di questo collaudo è stata chiusa lasciando l’AVD acceso. Il rilascio del lucchetto ha restituito `rilasciato (pampai-f1b-emu)` e lo stato successivo `emulatore: libero`.
- Altri errori del collaudo recuperati durante l’esecuzione: un comando `date` aveva un argomento suddiviso male e il marker UTC è stato riletto con un formato senza spazi. T3 ha inizialmente risposto `No device Medium_Phone on 'This machine' (hostId local). Call device_list for current ids.` dopo il boot. Il nuovo elenco ha dato `emulator-5554`, aperto al primo tentativo con quell’ID. Il selettore di «AI e modelli» è stato rifiutato per le virgolette sfuggite al passaggio PowerShell → CMD. Ho ripreso dal riferimento dello snapshot senza inviare il tocco fallito. Il primo filtro temporale di `logcat` ha ricevuto apici letterali e ha restituito `not in time format`. La scansione con il timestamp passato come unico argomento è riuscita.

## Indice delle schermate

Originali in `D:\pampai-build\f12-1b\emulatore-prove\`. Il numero identifica la cattura citata nel rapporto.


- [01-4-0-avvio-dopo-migrazione.png](<D:/pampai-build/f12-1b/emulatore-prove/01-4-0-avvio-dopo-migrazione.png>)
- [02-prova-benvenuto.png](<D:/pampai-build/f12-1b/emulatore-prove/02-prova-benvenuto.png>)
- [03-prova-dopo-iniziamo.png](<D:/pampai-build/f12-1b/emulatore-prove/03-prova-dopo-iniziamo.png>)
- [04-prova-consenso.png](<D:/pampai-build/f12-1b/emulatore-prove/04-prova-consenso.png>)
- [05-prova-consenso-in-fondo.png](<D:/pampai-build/f12-1b/emulatore-prove/05-prova-consenso-in-fondo.png>)
- [06-prova-dopo-consenso.png](<D:/pampai-build/f12-1b/emulatore-prove/06-prova-dopo-consenso.png>)
- [07-chat-principale.png](<D:/pampai-build/f12-1b/emulatore-prove/07-chat-principale.png>)
- [08-chat-domanda-testo.png](<D:/pampai-build/f12-1b/emulatore-prove/08-chat-domanda-testo.png>)
- [09-chat-risposta-testo.png](<D:/pampai-build/f12-1b/emulatore-prove/09-chat-risposta-testo.png>)
- [10-chat-domanda-strumento.png](<D:/pampai-build/f12-1b/emulatore-prove/10-chat-domanda-strumento.png>)
- [11-chat-risposta-strumento.png](<D:/pampai-build/f12-1b/emulatore-prove/11-chat-risposta-strumento.png>)
- [12-chat-domanda-errore.png](<D:/pampai-build/f12-1b/emulatore-prove/12-chat-domanda-errore.png>)
- [13-chat-risposta-errore.png](<D:/pampai-build/f12-1b/emulatore-prove/13-chat-risposta-errore.png>)
- [14-menu-conversazioni.png](<D:/pampai-build/f12-1b/emulatore-prove/14-menu-conversazioni.png>)
- [15-impostazioni.png](<D:/pampai-build/f12-1b/emulatore-prove/15-impostazioni.png>)
- [16-impostazioni-ai.png](<D:/pampai-build/f12-1b/emulatore-prove/16-impostazioni-ai.png>)
- [17-modelli.png](<D:/pampai-build/f12-1b/emulatore-prove/17-modelli.png>)
- [18-modelli-stile-scelto.png](<D:/pampai-build/f12-1b/emulatore-prove/18-modelli-stile-scelto.png>)
- [19-ai-per-consumi.png](<D:/pampai-build/f12-1b/emulatore-prove/19-ai-per-consumi.png>)
- [20-profilo-e-memoria.png](<D:/pampai-build/f12-1b/emulatore-prove/20-profilo-e-memoria.png>)
- [21-memorie-e-promemoria.png](<D:/pampai-build/f12-1b/emulatore-prove/21-memorie-e-promemoria.png>)
- [22-ritorno-da-memoria.png](<D:/pampai-build/f12-1b/emulatore-prove/22-ritorno-da-memoria.png>)
- [23-aggiornamenti-profilo.png](<D:/pampai-build/f12-1b/emulatore-prove/23-aggiornamenti-profilo.png>)
- [24-ritorno-da-aggiornamenti.png](<D:/pampai-build/f12-1b/emulatore-prove/24-ritorno-da-aggiornamenti.png>)
- [25-ritorno-impostazioni.png](<D:/pampai-build/f12-1b/emulatore-prove/25-ritorno-impostazioni.png>)
- [26-ai-per-consumi.png](<D:/pampai-build/f12-1b/emulatore-prove/26-ai-per-consumi.png>)
- [27-consumi.png](<D:/pampai-build/f12-1b/emulatore-prove/27-consumi.png>)
- [28-ritorno-da-consumi.png](<D:/pampai-build/f12-1b/emulatore-prove/28-ritorno-da-consumi.png>)
- [29-ritorno-chat-o-menu.png](<D:/pampai-build/f12-1b/emulatore-prove/29-ritorno-chat-o-menu.png>)
- [30-ritorno-chat.png](<D:/pampai-build/f12-1b/emulatore-prove/30-ritorno-chat.png>)
- [31-permesso-microfono-prima-di-negare.png](<D:/pampai-build/f12-1b/emulatore-prove/31-permesso-microfono-prima-di-negare.png>)
- [32-permesso-microfono-negato.png](<D:/pampai-build/f12-1b/emulatore-prove/32-permesso-microfono-negato.png>)
- [33-en-US-chat-dopo-riavvio.png](<D:/pampai-build/f12-1b/emulatore-prove/33-en-US-chat-dopo-riavvio.png>)
- [34-en-US-menu.png](<D:/pampai-build/f12-1b/emulatore-prove/34-en-US-menu.png>)
- [35-en-US-il-tuo-profilo.png](<D:/pampai-build/f12-1b/emulatore-prove/35-en-US-il-tuo-profilo.png>)
- [36-en-US-ritorno-da-profilo.png](<D:/pampai-build/f12-1b/emulatore-prove/36-en-US-ritorno-da-profilo.png>)
- [37-en-US-menu-per-impostazioni.png](<D:/pampai-build/f12-1b/emulatore-prove/37-en-US-menu-per-impostazioni.png>)
- [38-en-US-impostazioni.png](<D:/pampai-build/f12-1b/emulatore-prove/38-en-US-impostazioni.png>)
- [39-en-US-ai-e-modelli.png](<D:/pampai-build/f12-1b/emulatore-prove/39-en-US-ai-e-modelli.png>)
- [40-en-US-modelli-stili.png](<D:/pampai-build/f12-1b/emulatore-prove/40-en-US-modelli-stili.png>)
- [41-en-US-stili-con-copione.png](<D:/pampai-build/f12-1b/emulatore-prove/41-en-US-stili-con-copione.png>)
- [42-en-US-ritorno-da-modelli.png](<D:/pampai-build/f12-1b/emulatore-prove/42-en-US-ritorno-da-modelli.png>)
- [43-en-US-ai-per-privacy.png](<D:/pampai-build/f12-1b/emulatore-prove/43-en-US-ai-per-privacy.png>)
- [44-en-US-chiavi-e-privacy.png](<D:/pampai-build/f12-1b/emulatore-prove/44-en-US-chiavi-e-privacy.png>)
- [45-en-US-privacy-in-fondo.png](<D:/pampai-build/f12-1b/emulatore-prove/45-en-US-privacy-in-fondo.png>)
