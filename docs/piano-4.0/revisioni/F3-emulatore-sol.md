# F12.pampai.3 · La memoria che funziona

**Verdetto complessivo — NON PASSA.** Le due prove funzionali passano e i log sono puliti. Nel collaudo visivo della variante R8 restano la sovrapposizione della barra gestuale al testo del consenso e il troncamento dell’etichetta «Nuova chiave».

Verifica indipendente sull’emulatore del ramo `f12/3-memoria`, commit `c1f98ff8762f95aee41fce18a4917f88e24f869f`, con GPT-6.2 Sol xhigh.

## Verifica degli APK

`Get-FileHash -Algorithm SHA256` ha restituito i tre SHA-256 attesi. `apksigner verify` è uscito con codice 0 per tutti e tre gli APK. `aapt dump badging` ha identificato in tutti il pacchetto `dev.pampa.pampai.debug`, codice versione `11`.

| APK | Versione | SHA-256 |
| --- | --- | --- |
| `.1b` debug, Room 7 | `1.4.0` | `89DD39A74A77B38B3561E03DC8ADB75557F8FCD881B5AF879E840EE83835DCFB` |
| `.3` debug, Room 8 | `1.4.0` | `58ABD912D42209A0DD1AF033BB5B8C2E6757001105CFB66369F1169AF321B21E` |
| `.3` prova, Room 8 e R8 | `1.4.0-prova` | `5DAE26AA89C3F19C789F75CE570B9AC99F32F78B0F4855458E41FF4DE586624F` |

Nei DEX del primo APK compare l’identificatore Room dello schema esportato `7.json`. Nei DEX dei due APK `.3` compare quello di `8.json`. Il DEX della variante `prova` contiene il marcatore `~~R8{` e il mapping della build riporta R8 8.13.19.

## Configurazione ed esecuzione

Il 7 dicembre 2026 il lucchetto `pampai-f3-emu` è stato acquisito alle 06:28:24, ora locale, dopo l’attesa della sessione precedente. `device_list` ha trovato `Medium_Phone` già acceso su `emulator-5554`. `device_open` ha aperto il pannello per questo collaudo e `agent-device open` ha avviato il pacchetto di test. La configurazione globale di Android era `en-US`, con schermate da 1080 × 2400, tema chiaro e navigazione gestuale.

Ho usato `agent-device` per avvii, pressione, scorrimento, immissione di testo e catture. Ho acquisito un PNG prima di ciascuna delle 62 interazioni e cinque PNG di esito. Le operazioni ADB sul pacchetto di test sono state eseguite su utente 0. Il worktree è rimasto al commit indicato. L’unico file che ho scritto al suo interno è questo rapporto.

## Prova 1 — Aggiornamento reale Room 7 → 8 · PASSA

| Passo | Esito e prova |
| --- | --- |
| Installazione `.1b` debug | La disinstallazione iniziale ha restituito `Failure [not installed for 0]`, precondizione attesa. L’installazione pulita ha restituito `Success`. |
| Import della chiave finta | JSON passato su stdin a `run-as`. `KEYS op import` ha restituito `result=-1, data="caricate: groq · la verifica arriva nel registro"`. Prima della pulizia precauzionale, `ls files/keys-import.json` ha restituito `No such file or directory`. |
| Copione e dati di partenza | Il copione `testo` ha usato la sentinella interna su Gemini, con Groq già occupato dalla chiave di migrazione. Ho completato l’onboarding e raggiunto «Memoria» da Cassetto → Impostazioni → Profilo e memoria → Memorie e promemoria. I due ricordi sono stati scritti dall’interfaccia originale. La cattura 16 mostra la riga della fermata e quella del PIN inventato. |
| Spegnimento del copione e aggiornamento | `COPIONE op off` ha restituito `copione spento, il servizio torna quello vero; chiave finta tolta`. Prima e dopo `adb install -r --user 0`, `KEYS op status` ha restituito `chiavi: groq presente, gemini assente, openrouter assente`. L’installazione sopra la `.1b`, senza disinstallazione, ha restituito `Success`. |
| Avvio e import dei ricordi | La nuova build ha raggiunto la chat al primo avvio, cattura 17. DataStartup consente la visualizzazione di `PampaiRoot` quando i dati sono usabili. Aprendo «Cosa ricordo di te» dal Cassetto si vedono due righe distinte in «Dalla memoria di prima», entrambe in italiano, cattura 19. Il PIN inventato è presente con l’indicazione «sembra un codice: non entra nelle domande». La voce della fermata non mostra quell’indicazione. |
| Secondo avvio | `agent-device open dev.pampa.pampai.debug --relaunch` e riapertura di Memoria. Una sola riga per ciascun ricordo, cattura 22. |
| Dimenticanza e persistenza | Pressione lunga sul ricordo della fermata → «Dimentica». La voce è sparita subito, catture 25–26. Dopo un altro `--relaunch` e riapertura di Memoria è rimasto il solo ricordo del PIN, cattura 29. |

Ho identificato gli schemi tramite gli hash Room incorporati nei due APK e ho verificato l’aggiornamento tramite i dati salvati in v7 e riaperti in v8. Il tentativo di leggere anche il pragma con `run-as … sqlite3 -readonly …` ha restituito `exec failed for sqlite3: No such file or directory`. La migrazione verso la cassaforte è verificata dal percorso di avvio e dalla provenienza mostrata sulle due nuove righe. La cifratura a livello di file resta fuori da questa verifica. [Avvio dei dati](<D:/t3-worktrees/pampai/f12-3/app/src/main/kotlin/dev/pampa/pampai/MainActivity.kt:139>) · [Import in cassaforte](<D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/startup/MemoryMigrationStartupStep.kt:203>)

## Prova 2 — Variante prova R8 · PASSA per i flussi funzionali

| Passo | Esito e prova |
| --- | --- |
| Installazione pulita | Disinstallazione del debug e installazione di `app-prova.apk` con `--user 0`, entrambe `Success`. `dumpsys package` ha riportato `versionName=1.4.0-prova` e `versionCode=11`. |
| Copione testo e chat | `COPIONE op on` ha acceso `testo` con sentinella interna Groq. Dopo l’onboarding, a «Dimmi una frase di prova» è arrivata la risposta «Risposta di prova dal copione: il servizio finto funziona, niente rete e niente chiavi.», cattura 37. |
| Il tuo profilo | Le due voci «Cosa ricordo di te» e «Promemoria» sono distinte e hanno descrizioni proprie, catture 39 e 41. |
| Promemoria dal Profilo | La voce apre una pagina con titolo «Promemoria» e stato «Nessun promemoria». Il ritorno riapre il Profilo, catture 40–41. Testi in italiano. |
| Memoria e interruttore | «Ricorda da solo» è spento alla prima apertura. Due tocchi producono `unchecked → checked → unchecked` e aggiornano la frase esplicativa, catture 42–44. |
| Aggiunta e modifica | Il ricordo del treno aggiunto a mano è apparso in «Da te», cattura 47. L’aggiornamento al treno regionale ha cambiato l’unica riga e mostrato «corretto», cattura 50. |
| Fissaggio e dimenticanza | Il menu della riga ha offerto «Fissa: sempre nelle domande». Dopo il tocco sono apparsi la stella e «fissato», catture 51–52. «Dimentica» ha riportato la pagina a «Niente per ora», catture 53–54. Il ricordo è rimasto assente riaprendo la pagina dai due percorsi successivi. |
| Cassetto | Aperte entrambe le destinazioni dalle voci del Cassetto, catture 57–61. |
| Impostazioni | Aperte entrambe le destinazioni dalle voci dirette di Impostazioni, catture 64–67. Ritorno da Memoria a Impostazioni verificato. |
| Lingua e spegnimento del copione | Memoria, i suoi dialoghi e il menu contestuale sono in italiano con Android `en-US`. `COPIONE op off` ha tolto la sentinella. `status` ha restituito `copione spento · chiavi: groq assente, gemini assente, openrouter assente · Aria accesa, consenso dato`. |

## Difetti visivi in tutta l'app

Ho ispezionato tutti i 67 PNG e l’anteprima iniziale di T3. Le catture coprono consenso e onboarding, chat, Cassetto, Impostazioni, Profilo, Promemoria, Memoria vecchia e nuova, editor e menu contestuali.

| Area | Osservazione |
| --- | --- |
| Onboarding → Il consenso | Nelle catture 03 e 32 la barra gestuale attraversa la riga «Keystore del dispositivo. I consumi per servizio,» nella scheda «Cosa resta qui». La stessa riga diventa leggibile dopo lo scorrimento, catture 04 e 33. Al fondo il contenuto sfocato della scheda in uscita rimane visibile sotto il titolo compatto «Il consenso». Il difetto ricompare nella build R8. [Contenuto del consenso](<D:/t3-worktrees/pampai/f12-3/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/consent/ConsentContent.kt:31>) · [Inset inferiore di FluidScreen](<D:/t3-worktrees/pampai/f12-3/engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidScreen.kt:1251>) |
| Onboarding → Le chiavi | Nelle catture 02 e 31 «Nuova chiave» appare come «Nuova chia…» quando la stessa riga contiene l’occhio, «Verifica» e «Rimuovi». Lo snapshot di accessibilità conserva l’etichetta intera. [Testo dichiarato da PampAI](<D:/t3-worktrees/pampai/f12-3/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsItems.kt:75>) · [Campo dell’engine](<D:/t3-worktrees/pampai/f12-3/engine/engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/settings/FluidAiKeySetup.kt:144>) |
| Il tuo profilo | Le due schede informative distinte hanno entrambe il titolo «Da sapere», nelle catture 09, 39, 41 e 55. La ripetizione del titolo rende meno immediato distinguerne lo scopo. [Titolo delle schede](<D:/t3-worktrees/pampai/f12-3/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/profile/ProfileRoute.kt:96>) |
| Barra di stato | Nelle catture compaiono due glifi Wi-Fi adiacenti, anche nell’anteprima T3 al primo avvio. Il fenomeno è comune alle build e alle pagine osservate. L’attribuzione all’ambiente dell’emulatore o allo strato di cattura resta da verificare. |
| Chat, Cassetto e Impostazioni | La risposta del copione, le righe del Cassetto e le voci di Impostazioni sono leggibili. La barra gestuale resta sotto il compositore e fuori dalle righe del Cassetto. Il banner «Aggiungi una chiave» appare sul debug aggiornato con la chiave finta salvata e non verificata. Il banner e il compositore sono interamente visibili, catture 17, 20 e 27. |
| Memoria e Promemoria | Titoli, descrizioni, stati, sottotitoli dei ricordi e comandi restano leggibili, con ritorni a capo interi per le righe lunghe. L’interruttore mostra due stati distinguibili. I dialoghi e menu sfocano lo sfondo lasciando leggibili i comandi e senza incrociare le barre di sistema. I testi osservati sono tutti in italiano. |

L’origine precisa delle sovrapposizioni nell’onboarding resta da isolare tra layout della pagina e composizione delle barre dell’engine. Il giudizio visivo copre il tema chiaro e la navigazione gestuale di questo AVD.

## Comandi, logcat e restituzione

```text
adb -s emulator-5554 uninstall --user 0 dev.pampa.pampai.debug
adb -s emulator-5554 install --user 0 D:/pampai-build/f12-1b/app/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 shell -T "run-as dev.pampa.pampai.debug sh -c 'mkdir -p files && cat > files/keys-import.json'"
adb -s emulator-5554 shell run-as dev.pampa.pampai.debug ls files/keys-import.json
adb -s emulator-5554 shell run-as dev.pampa.pampai.debug rm -f files/keys-import.json
adb -s emulator-5554 install -r --user 0 D:/pampai-build/f12-3/app/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install --user 0 D:/pampai-build/f12-3/app/outputs/apk/prova/app-prova.apk
adb -s emulator-5554 shell am broadcast --user 0 --include-stopped-packages -a dev.pampa.pampai.debug.KEYS -p dev.pampa.pampai.debug --es op <import|status>
adb -s emulator-5554 shell am broadcast --user 0 --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es op <on|off|status>
agent-device open dev.pampa.pampai.debug --relaunch
adb -s emulator-5554 logcat -b all -d -T "12-07 05:28:13.606" -v threadtime
adb -s emulator-5554 logcat -b crash -d -T "12-07 05:28:13.606" -v threadtime
adb -s emulator-5554 shell dumpsys package dev.pampa.pampai.debug
```

Per `COPIONE op on` ho aggiunto `--es copione testo`. I risultati di installazione, import, attivazione, riavvio e stato sono riportati nelle due prove. Per il locale ho estratto solo la lingua da `adb -s emulator-5554 shell dumpsys activity`, riga `mGlobalConfiguration`.

- Il primo checkpoint di `logcat` ha scansionato 38.132 righe, dalle 05:28:13.606 alle 05:32:55.417, tempo dell’emulatore. La scansione finale ha coperto 84.243 righe, dalle 05:28:13.606 alle 05:38:07.362, includendo la disinstallazione. Ho letto tutti i buffer accessibili con `-b all`.
- **Zero** `FATAL EXCEPTION`, **zero** eventi di crash o ANR per `dev.pampa.pampai.debug`, **zero** righe nel buffer `crash` nell’intervallo. Il filtro del pacchetto ha rilevato sette avvii di processo.
- **Zero** occorrenze del valore di migrazione, della sentinella del copione, delle forme complete cercate per chiavi Groq, Gemini e OpenRouter o dei testi di prova. I filtri hanno incluso «Piazza Dalmazia», il PIN numerico, «PIN bici di prova», «treno alla macchina» e «treno regionale». Ho conservato i conteggi.
- `adb uninstall --user 0 dev.pampa.pampai.debug` ha restituito `Success`. `dumpsys package` ha confermato `Unable to find package: dev.pampa.pampai.debug`. La lingua globale era `en_US` prima e dopo. Ho chiuso il pannello T3 di questo collaudo lasciando acceso l’AVD. `emu-lock.ps1 -Release -Name pampai-f3-emu` ha restituito `rilasciato (pampai-f3-emu)`. Il successivo `-Status` ha restituito `emulatore: libero`.

## Indice delle schermate

PNG originali in `D:\pampai-build\f12-3\emulatore-prove\`. Il prefisso numerico corrisponde ai riferimenti nel rapporto.

- [01-v7-benvenuto.png](<D:/pampai-build/f12-3/emulatore-prove/01-v7-benvenuto.png>)
- [02-v7-chiavi.png](<D:/pampai-build/f12-3/emulatore-prove/02-v7-chiavi.png>)
- [03-v7-consenso-prima.png](<D:/pampai-build/f12-3/emulatore-prove/03-v7-consenso-prima.png>)
- [04-v7-consenso-in-fondo.png](<D:/pampai-build/f12-3/emulatore-prove/04-v7-consenso-in-fondo.png>)
- [05-v7-fine-onboarding.png](<D:/pampai-build/f12-3/emulatore-prove/05-v7-fine-onboarding.png>)
- [06-v7-chat.png](<D:/pampai-build/f12-3/emulatore-prove/06-v7-chat.png>)
- [07-v7-cassetto.png](<D:/pampai-build/f12-3/emulatore-prove/07-v7-cassetto.png>)
- [08-v7-impostazioni.png](<D:/pampai-build/f12-3/emulatore-prove/08-v7-impostazioni.png>)
- [09-v7-profilo.png](<D:/pampai-build/f12-3/emulatore-prove/09-v7-profilo.png>)
- [10-v7-memoria-vuota.png](<D:/pampai-build/f12-3/emulatore-prove/10-v7-memoria-vuota.png>)
- [11-v7-form-ricordo-normale.png](<D:/pampai-build/f12-3/emulatore-prove/11-v7-form-ricordo-normale.png>)
- [12-v7-ricordo-normale-compilato.png](<D:/pampai-build/f12-3/emulatore-prove/12-v7-ricordo-normale-compilato.png>)
- [13-v7-ricordo-normale-salvato.png](<D:/pampai-build/f12-3/emulatore-prove/13-v7-ricordo-normale-salvato.png>)
- [14-v7-form-ricordo-pin.png](<D:/pampai-build/f12-3/emulatore-prove/14-v7-form-ricordo-pin.png>)
- [15-v7-ricordo-pin-compilato.png](<D:/pampai-build/f12-3/emulatore-prove/15-v7-ricordo-pin-compilato.png>)
- [16-v7-due-ricordi-salvati.png](<D:/pampai-build/f12-3/emulatore-prove/16-v7-due-ricordi-salvati.png>)
- [17-v8-avvio-dopo-aggiornamento.png](<D:/pampai-build/f12-3/emulatore-prove/17-v8-avvio-dopo-aggiornamento.png>)
- [18-v8-cassetto-primo-avvio.png](<D:/pampai-build/f12-3/emulatore-prove/18-v8-cassetto-primo-avvio.png>)
- [19-v8-due-ricordi-importati.png](<D:/pampai-build/f12-3/emulatore-prove/19-v8-due-ricordi-importati.png>)
- [20-v8-chat-secondo-avvio.png](<D:/pampai-build/f12-3/emulatore-prove/20-v8-chat-secondo-avvio.png>)
- [21-v8-cassetto-secondo-avvio.png](<D:/pampai-build/f12-3/emulatore-prove/21-v8-cassetto-secondo-avvio.png>)
- [22-v8-ricordi-senza-duplicati.png](<D:/pampai-build/f12-3/emulatore-prove/22-v8-ricordi-senza-duplicati.png>)
- [23-v8-modifica-ricordo-importato.png](<D:/pampai-build/f12-3/emulatore-prove/23-v8-modifica-ricordo-importato.png>)
- [24-v8-ricordo-prima-pressione-lunga.png](<D:/pampai-build/f12-3/emulatore-prove/24-v8-ricordo-prima-pressione-lunga.png>)
- [25-v8-menu-dimentica.png](<D:/pampai-build/f12-3/emulatore-prove/25-v8-menu-dimentica.png>)
- [26-v8-ricordo-dimenticato.png](<D:/pampai-build/f12-3/emulatore-prove/26-v8-ricordo-dimenticato.png>)
- [27-v8-chat-terzo-avvio.png](<D:/pampai-build/f12-3/emulatore-prove/27-v8-chat-terzo-avvio.png>)
- [28-v8-cassetto-terzo-avvio.png](<D:/pampai-build/f12-3/emulatore-prove/28-v8-cassetto-terzo-avvio.png>)
- [29-v8-assenza-dopo-riavvio.png](<D:/pampai-build/f12-3/emulatore-prove/29-v8-assenza-dopo-riavvio.png>)
- [30-r8-benvenuto.png](<D:/pampai-build/f12-3/emulatore-prove/30-r8-benvenuto.png>)
- [31-r8-chiavi.png](<D:/pampai-build/f12-3/emulatore-prove/31-r8-chiavi.png>)
- [32-r8-consenso-prima.png](<D:/pampai-build/f12-3/emulatore-prove/32-r8-consenso-prima.png>)
- [33-r8-consenso-in-fondo.png](<D:/pampai-build/f12-3/emulatore-prove/33-r8-consenso-in-fondo.png>)
- [34-r8-fine-onboarding.png](<D:/pampai-build/f12-3/emulatore-prove/34-r8-fine-onboarding.png>)
- [35-r8-chat-vuota.png](<D:/pampai-build/f12-3/emulatore-prove/35-r8-chat-vuota.png>)
- [36-r8-domanda-compilata.png](<D:/pampai-build/f12-3/emulatore-prove/36-r8-domanda-compilata.png>)
- [37-r8-risposta-copione.png](<D:/pampai-build/f12-3/emulatore-prove/37-r8-risposta-copione.png>)
- [38-r8-cassetto-da-chat.png](<D:/pampai-build/f12-3/emulatore-prove/38-r8-cassetto-da-chat.png>)
- [39-r8-profilo-voci-separate.png](<D:/pampai-build/f12-3/emulatore-prove/39-r8-profilo-voci-separate.png>)
- [40-r8-promemoria-da-profilo.png](<D:/pampai-build/f12-3/emulatore-prove/40-r8-promemoria-da-profilo.png>)
- [41-r8-profilo-ritorno-da-promemoria.png](<D:/pampai-build/f12-3/emulatore-prove/41-r8-profilo-ritorno-da-promemoria.png>)
- [42-r8-memoria-interruttore-default-spento.png](<D:/pampai-build/f12-3/emulatore-prove/42-r8-memoria-interruttore-default-spento.png>)
- [43-r8-memoria-interruttore-acceso.png](<D:/pampai-build/f12-3/emulatore-prove/43-r8-memoria-interruttore-acceso.png>)
- [44-r8-memoria-interruttore-rispento.png](<D:/pampai-build/f12-3/emulatore-prove/44-r8-memoria-interruttore-rispento.png>)
- [45-r8-nuovo-ricordo-form.png](<D:/pampai-build/f12-3/emulatore-prove/45-r8-nuovo-ricordo-form.png>)
- [46-r8-nuovo-ricordo-compilato.png](<D:/pampai-build/f12-3/emulatore-prove/46-r8-nuovo-ricordo-compilato.png>)
- [47-r8-ricordo-aggiunto.png](<D:/pampai-build/f12-3/emulatore-prove/47-r8-ricordo-aggiunto.png>)
- [48-r8-modifica-ricordo-form.png](<D:/pampai-build/f12-3/emulatore-prove/48-r8-modifica-ricordo-form.png>)
- [49-r8-modifica-compilata.png](<D:/pampai-build/f12-3/emulatore-prove/49-r8-modifica-compilata.png>)
- [50-r8-ricordo-modificato.png](<D:/pampai-build/f12-3/emulatore-prove/50-r8-ricordo-modificato.png>)
- [51-r8-menu-fissa.png](<D:/pampai-build/f12-3/emulatore-prove/51-r8-menu-fissa.png>)
- [52-r8-ricordo-fissato.png](<D:/pampai-build/f12-3/emulatore-prove/52-r8-ricordo-fissato.png>)
- [53-r8-menu-dimentica.png](<D:/pampai-build/f12-3/emulatore-prove/53-r8-menu-dimentica.png>)
- [54-r8-ricordo-dimenticato.png](<D:/pampai-build/f12-3/emulatore-prove/54-r8-ricordo-dimenticato.png>)
- [55-r8-profilo-ritorno-da-memoria.png](<D:/pampai-build/f12-3/emulatore-prove/55-r8-profilo-ritorno-da-memoria.png>)
- [56-r8-chat-per-cassetto-memoria.png](<D:/pampai-build/f12-3/emulatore-prove/56-r8-chat-per-cassetto-memoria.png>)
- [57-r8-cassetto-collegamento-memoria.png](<D:/pampai-build/f12-3/emulatore-prove/57-r8-cassetto-collegamento-memoria.png>)
- [58-r8-memoria-da-cassetto.png](<D:/pampai-build/f12-3/emulatore-prove/58-r8-memoria-da-cassetto.png>)
- [59-r8-chat-per-cassetto-promemoria.png](<D:/pampai-build/f12-3/emulatore-prove/59-r8-chat-per-cassetto-promemoria.png>)
- [60-r8-cassetto-collegamento-promemoria.png](<D:/pampai-build/f12-3/emulatore-prove/60-r8-cassetto-collegamento-promemoria.png>)
- [61-r8-promemoria-da-cassetto.png](<D:/pampai-build/f12-3/emulatore-prove/61-r8-promemoria-da-cassetto.png>)
- [62-r8-chat-per-impostazioni.png](<D:/pampai-build/f12-3/emulatore-prove/62-r8-chat-per-impostazioni.png>)
- [63-r8-cassetto-collegamento-impostazioni.png](<D:/pampai-build/f12-3/emulatore-prove/63-r8-cassetto-collegamento-impostazioni.png>)
- [64-r8-impostazioni-collegamenti.png](<D:/pampai-build/f12-3/emulatore-prove/64-r8-impostazioni-collegamenti.png>)
- [65-r8-memoria-da-impostazioni.png](<D:/pampai-build/f12-3/emulatore-prove/65-r8-memoria-da-impostazioni.png>)
- [66-r8-impostazioni-ritorno-da-memoria.png](<D:/pampai-build/f12-3/emulatore-prove/66-r8-impostazioni-ritorno-da-memoria.png>)
- [67-r8-promemoria-da-impostazioni.png](<D:/pampai-build/f12-3/emulatore-prove/67-r8-promemoria-da-impostazioni.png>)
