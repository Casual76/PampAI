# F12.pampai.4a1 — Verifica su emulatore Android

**FAIL.** Con «Il tuo profilo» in primo piano, `OPEN_ASSIST_CHAT` con un ID inesistente lascia aperto il profilo. Il fallback previsto è Home. Riprodotto su `debug` e `prova` minificata. Il provider ha rifiutato tutte le chiamate dalla shell. Nei log della sessione risultano 0 crash e 0 ANR.

7 dicembre 2026 · T3 Device `local/emulator-5554` (`Medium_Phone`) · PampAI `dev.pampa.pampai.debug` · worktree `ae4d88c`. Ho usato gli APK già compilati di `.3` e `.4a1`, con lo stesso Application ID, versionCode 11 e certificato. Avvio, navigazione e catture sono passati da T3. Le chiamate Binder e gli intent di test sono passati da ADB.

| Scenario | Esito | Evidenza |
| --- | --- | --- |
| 1. Aggiornamento Room v8 → v9 | PASS | `install -r` riuscito. Backup v8 integro, schema v9 completo e chiave finta preservata. |
| 2. IPC e gate, debug | FAIL | Quattro metodi rifiutati e solo il processo principale. Il gate lascia Profilo aperto per l’ID inesistente. |
| 3. Variante `prova` R8 | FAIL | Avvio, navigazione e rifiuto IPC riusciti. Stesso difetto del gate da Profilo. |
| 4. Logcat e controllo visivo | Completato | 0 crash, 0 ANR, 0 occorrenze della chiave finta e del ricordo sintetico. Un difetto visivo minore già presente in v8. |

## 1. Aggiornamento Room v8 → v9

- Sulla v8 ho salvato una chiave Groq palesemente finta e completato l’onboarding con «Lo faccio dopo, dalle impostazioni». «Chiavi e privacy» mostrava «Chiave salvata, ancora da verificare». La v8 aveva zero conversazioni e messaggi. Ho usato la chiave e il flag di onboarding come dati da confrontare.
- Ho letto le copie SQLite ottenute con `run-as`, includendo il WAL quando presente. `PRAGMA user_version` ha restituito `8` prima e `9` dopo. `PRAGMA quick_check` ha restituito `ok` su entrambe e sul file di backup `pampai.db.v8-backup`, leggibile come v8. Logcat conferma la creazione della copia di sicurezza.
- `assist_history` ha 15 colonne. Sono `requestId`, `app`, `appName`, `atMillis`, `kind`, `style`, `question`, `inputChars`, `pageTitle`, `answer`, `receiptsJson`, `outcome`, `pageAddress`, `origin`, `untrusted`. SQLite riporta i due indici espliciti `index_assist_history_app` e `index_assist_history_atMillis`, oltre all’autoindice della chiave primaria.
- Lo SHA-256 di `ai_keys.preferences_pb` e di `pampai.preferences_pb` coincide prima e dopo l’aggiornamento. Home si apre senza ripetere l’onboarding e «Chiavi e privacy» mostra la chiave salvata, ancora da verificare. Ho confrontato il file cifrato senza estrarre il valore in chiaro.
- L’archivio è usabile dopo l’avvio dei dati. Home, Memoria e Consumi si sono aperti. Il rifiuto IPC nel codice dell’host conferma anche che l’istanza ottenuta tramite `AssistHostEntryPoint` si costruisce correttamente.

## 2. IPC, firme e AssistGateActivity

`dumpsys activity providers` associa `PampaiAssistHost` a `dev.pampa.pampai.debug` e all’autorità `dev.pampa.pampai.debug.ai.assist`. `ps -A` mostra un solo processo PampAI per variante, PID `30447` per debug e `32708` per prova. Nessun processo `:pampai` osservato.

Il protocollo dichiara `negotiate`, `assist_scope`, `assist_ask`, `assist_poll`, `assist_cancel`, `assist_chat`, `assist_import`, `dictate`, `dictate_status` e `dictate_cancel`. Ho chiamato `negotiate`, `assist_ask`, `assist_poll` e `dictate_status` dalla shell su entrambe le varianti. Il responso Binder per ciascun metodo è `SecurityException: chiamante con un'altra firma: PampAI risponde solo alle app firmate come lei`. Un ulteriore `assist_ask` con testo finto ha prodotto lo stesso rifiuto. Il log `DatabaseUtils` del processo PampAI contiene cinque rifiuti per variante. Lo stack debug passa da `AiAssistHostProvider.trustedCaller`. Lo stack `prova` è minificato.

| Intent esplicito dalla shell | Esito su debug e prova |
| --- | --- |
| `ASSIST_CONSENT` senza chiamante valido | Il gate termina su richiesta dell’app. Nessuna finestra di consenso osservata. |
| Azione sconosciuta | Il gate termina e l’Activity precedente resta in primo piano. |
| `OPEN_ASSIST_CHAT` senza ID o con ID inesistente, da Home | `MainActivity` resta su Home. Nessuna chat o informazione sull’ID appare. |
| `OPEN_ASSIST_CHAT` con ID inesistente, da Profilo | `MainActivity` è in primo piano e mantiene «Il tuo profilo». Il gate sparisce senza esporre la chat. |

L’Activity usa `Theme.PampAI.Transparent`, con sfondo trasparente, finestra translucida e animazione disattivata. Nelle prove non è comparsa una superficie del gate da catturare. Il sorgente imposta `RESULT_CANCELED` nei rami di rifiuto. La shell conferma la chiusura dell’Activity, mentre `am start -W` restituisce lo stato di avvio e non il codice consegnato a un’Activity chiamante.

**Riproduzione del difetto.** Aprire Conversazioni → «Il tuo profilo». Avviare il gate con `OPEN_ASSIST_CHAT` e l’extra `dev.antigravity.fluidengine.ai.extra.ASSIST_CHAT` valorizzato con un ID inesistente. Dopo la chiusura del gate, Profilo rimane visibile. `AssistGateActivity.openChat()` rilancia `MainActivity` con `FLAG_ACTIVITY_NEW_TASK` e senza una destinazione esplicita per `Target.Home`. `MainActivity.onNewIntent()` aggiorna la destinazione solo se `entryOf(intent)` ne trova una. La verifica del difetto è visiva su entrambe le varianti. [Debug](screenshot-f4a1/11-v9-debug-gate-da-profilo.png), [prova](screenshot-f4a1/23-v9-prova-gate-da-profilo.png).

**Client in un secondo processo.** Il negativo è reale tra il processo `content` della shell e PampAI via Binder. Gli APK Fluid Weather 2.0.2 e `sample-debug.apk` sono stati ispezionati senza installarli. Nei loro DEX non compaiono i metodi e le azioni Assist cercati. Fluid Weather ha la stessa firma. Il sample ha firma diversa. Il successivo APK Fluidify `.e4` trovato su disco contiene il protocollo, ma usa un certificato fuori dalla policy per quel pacchetto.

Ho installato temporaneamente `dev.pampa.archive.debug`, assente dall’emulatore, dopo aver verificato stesso certificato e pacchetto previsto dalla policy. `ps` ha mostrato Archive (`3710`, UID `10258`) e PampAI prova (`32708`, UID `10257`) contemporaneamente. L’APK Archive si ferma all’onboarding che richiede accesso a tutti i file. Il modulo applicativo Aria nel checkout è predisposto per F9 e non espone un flusso Assist in questa build. Ho anche tentato `content call` con l’UID di Archive via `run-as`. Android ha rifiutato la CLI in `getContentProviderExternal` per assenza di `ACCESS_CONTENT_PROVIDERS_EXTERNALLY`, prima che arrivasse al provider. Negoziazione da un client autorizzato, risultato di consenso ricevuto via `startActivityForResult`, confronto con una chat altrui realmente esistente ed esecuzione dell’assistenza restano **NV**. Per questa release locale l’host dichiara anche il supporto chat di testo e file spento.

## 3. Variante `prova` R8

Installazione pulita di `1.4.0-prova`. Ho superato l’onboarding, navigato le schermate principali e salvato un ricordo sintetico da Memoria. Nessuna `ClassNotFoundException`, `NoSuchMethodError`, ANR o crash di PampAI. In questa variante Android blocca `run-as` perché l’app non è debuggable. Lo schema su disco è stato verificato nello scenario debug. I rifiuti Binder e gli esiti dell’Activity si sono ripetuti sotto R8, incluso il difetto da Profilo.

## 4. Logcat e controllo delle fughe

Analizzati tutti i buffer di Logcat dalle `11:33:50.999` alle `11:51:12.762`, ora del logcat, per 46.663 righe acquisite. Nell’intervallo risultano 0 `am_crash` e 0 `am_anr` globali, 0 eccezioni fatali di PampAI e 0 occorrenze della chiave finta e del ricordo sintetico salvato da UI. Il testo finto passato come argomento `--extra` compare tre volte, tutte nel tag `adbd` che registra il comando di test. Non compare nei log di PampAI. Nessun testo personale e nessuna chiave reale sono stati usati.

Lo snapshot T3 immediatamente dopo due tocchi ha restituito `Android snapshot helper returned insufficient foreground app content`. In entrambi i casi lo snapshot successivo, a schermata stabile, è riuscito. L’evento è stato segnalato a T3 e il collaudo UI è proseguito.

## Difetti visivi in tutta l'app

- **Minore, già presente in v8.** In «Chiavi e privacy», con una chiave salvata, la riga Groq mostra `Nuova chia…` accanto ai comandi «Verifica» e «Rimuovi». L’albero UI riporta l’etichetta intera «Nuova chiave». Visibile sia prima sia dopo la migrazione. [v8](screenshot-f4a1/01-v8-chiave-salvata.png), [debug v9](screenshot-f4a1/07-v9-debug-chiave-salvata.png).
- Nelle altre schermate PampAI catturate non ho rilevato sovrapposizioni o contenuti illeggibili. La stringa senza spazi del ricordo sintetico va a capo e rimane leggibile. Il fallback da Profilo è un difetto di navigazione visibile negli screenshot prima/dopo.

Ho ispezionato tutte le 27 immagini PNG a schermo intero o su tavole di confronto, riprese in tema chiaro sullo stesso emulatore a 1080 × 2400.

| Schermata | v8 | v9 debug | v9 prova |
| --- | --- | --- | --- |
| Benvenuto e onboarding chiavi | [Benvenuto](screenshot-f4a1/00-v8-avvio.png) | — | [Benvenuto](screenshot-f4a1/12-v9-prova-avvio.png), [chiavi onboarding](screenshot-f4a1/13-v9-prova-onboarding-chiavi.png) |
| Home / Chat | — | [Home](screenshot-f4a1/02-v9-debug-chat.png), [dopo il gate](screenshot-f4a1/03-v9-debug-gate-home.png) | [Home](screenshot-f4a1/14-v9-prova-chat.png), [dopo il gate](screenshot-f4a1/15-v9-prova-gate-home.png) |
| Conversazioni | — | [Pannello](screenshot-f4a1/04-v9-debug-conversazioni.png) | [Pannello](screenshot-f4a1/16-v9-prova-conversazioni.png) |
| Impostazioni | — | [Impostazioni](screenshot-f4a1/05-v9-debug-impostazioni.png), [AI e modelli](screenshot-f4a1/06-v9-debug-ai-modelli.png) | [Impostazioni](screenshot-f4a1/17-v9-prova-impostazioni.png), [AI e modelli](screenshot-f4a1/18-v9-prova-ai-modelli.png) |
| Chiavi e privacy | [Chiave salvata](screenshot-f4a1/01-v8-chiave-salvata.png) | [Chiave salvata](screenshot-f4a1/07-v9-debug-chiave-salvata.png) | [Archivio pulito](screenshot-f4a1/19-v9-prova-chiavi.png) |
| Consumi | — | [Consumi](screenshot-f4a1/08-v9-debug-consumi.png) | [Consumi](screenshot-f4a1/20-v9-prova-consumi.png) |
| Memoria | — | [Memoria vuota](screenshot-f4a1/09-v9-debug-memoria.png) | [Memoria vuota](screenshot-f4a1/21-v9-prova-memoria.png), [ricordo sintetico](screenshot-f4a1/26-v9-prova-memoria-sintetica.png) |
| Profilo | — | [Prima](screenshot-f4a1/10-v9-debug-profilo.png), [dopo il gate](screenshot-f4a1/11-v9-debug-gate-da-profilo.png) | [Prima](screenshot-f4a1/22-v9-prova-profilo.png), [dopo il gate](screenshot-f4a1/23-v9-prova-gate-da-profilo.png) |

Anche le due catture del client temporaneo sono state ispezionate. [Benvenuto Archive](screenshot-f4a1/24-client-archive.png), [richiesta accesso ai file](screenshot-f4a1/25-client-archive-home.png).

## Pulizia finale

Sessione `agent-device` chiusa. `adb -s emulator-5554 uninstall --user 0` ha restituito `Success` per `dev.pampa.pampai.debug` e `dev.pampa.archive.debug`. `pm list packages --user 0` conferma che entrambi sono assenti e l’elenco coincide con quello iniziale, 260 pacchetti e zero differenze. L’unico dispositivo usato è l’emulatore assegnato. Il worktree contiene il rapporto e le catture di prova.
