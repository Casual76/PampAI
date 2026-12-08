# QA Tab S9 · F12.pampai.4c

**Esito complessivo FAIL.** Nella chat di testo v5 compare un avviso che dichiara la presenza di un file. La migrazione Room, il rifiuto Binder, il worker periodico e lo smoke test R8 hanno superato le verifiche descritte sotto.

Samsung Galaxy Tab S9 SM-X710, Android 17, seriale `R52X50DKRBW`, utente Android 0. Test dell’8 dicembre 2026 in CET. Finestra 07:28–07:58. Apertura dopo le 07:28, disinstallazione finale alle 07:41 e chiusura T3 Device alle 07:41:04, entro il limite delle 07:53.

Il candidato di codice è `70219c1`. Il worktree era a `4d9daa1`, che aggiungeva solo documentazione sopra quel commit. Ho usato i tre APK forniti e verificato con `apksigner` la firma APK v3. Tutti e tre hanno package `dev.pampa.pampai.debug` e versionCode `11`.

| APK | SHA-256 |
| --- | --- |
| `D:/pampai-build/f12-4b/app/outputs/apk/debug/app-debug.apk` | `b5dbb8379905918599626908412bbc2f1d99e1c500a66c3670a3664ed05cb996` |
| `D:/pampai-build/f12-4c/app/outputs/apk/debug/app-debug.apk` | `b8392d1d6788743f99dffab8cb25c7746cd807934b0a1fc38deb7bcfe5d4ea90` |
| `D:/pampai-build/f12-4c/app/outputs/apk/prova/app-prova.apk` | `745966c28fa6c99b6b469c2441958fc121985e3738fc0a1aa2cacfbb02435c26` |

## A · Migrazione Room v11 → v12 · PASS

- Prima dell’installazione, `pm list packages --user 0 dev.pampa.pampai` restituiva solo `package:dev.pampa.pampai`. Il baseline ha creato `pampai.db` al primo avvio. Ho completato l’onboarding con «Lo faccio dopo, dalle impostazioni».
- Ho letto `PRAGMA user_version=11` e inserito la fixture `qa-f12-4c-file-v11`, con `text=0`, `ready=1`, titolo «Contratto v11 finto» e un turno `done` con «Riassumi v11» / «Risposta v11 intatta.». La fixture rappresenta una chat file senza copia.
- Il tablet rispondeva `run-as: exec failed for sqlite3: No such file or directory`. Ho letto il database privato e il WAL tramite `run-as` e usato SQLite sul PC per i due inserimenti sintetici. A processo fermo ho verificato `integrity_check=ok`, consolidato il WAL della fixture, verificato i byte trasferiti e riletto le righe dalla sandbox. Room ha eseguito la migrazione sul tablet dopo `adb install -r` e il riavvio tramite T3.
- Dopo il riavvio, `PRAGMA user_version=12` e `integrity_check=ok`. Le 31 colonne della riga `assist_chats` e le 12 del turno `assist_chat_turns` coincidono campo per campo prima e dopo l’aggiornamento.
- `databases/pampai.db.v11-backup` era presente (323.584 byte), con `user_version=11`, `integrity_check=ok` e le stesse due righe. SHA-256 del backup e del database v11 preparato identici, `f6fc97976a22fc1f2905873b5ed8b9a5b92cb9c2cf1860270d9fbc2ee1a60204`.
- `dictation_receipts` ha, in ordine, `key` (TEXT, chiave primaria), `atMillis` (INTEGER), `accepted` (INTEGER), `finished` (INTEGER), `outcome` (TEXT, nullable) e `spent` (INTEGER). L’indice `index_dictation_receipts_atMillis` indicizza `atMillis`. SQLite mostra anche l’autoindice della chiave primaria.

I tre SHA-256 DataStore coincidono prima e dopo l’aggiornamento.

| File in `files/datastore/` | SHA-256 prima e dopo |
| --- | --- |
| `ai.preferences_pb` | `96b81ddd1b482cc28873d8ec76bafd2520f25858ca367e62553388a9f78c9d7d` |
| `fluid_engine.preferences_pb` | `9d3f77633c734562391b56ea95a179a7c4cb243d8d70616433f4ccb8ebf88615` |
| `pampai.preferences_pb` | `dff35ecec2c2a5b874f82d18971c8b78543e2a5f94e1cbbbcad46b25a82c8b0c` |

## B · Debug v12 · FAIL per l’avviso della chat di testo

- `dumpsys package` ha mostrato il flag `DEBUGGABLE` e `versionName=1.4.0`. `pidof dev.pampa.pampai.debug` ha restituito un solo PID al controllo dopo la migrazione (`10436`). Il manifest binario dell’APK installato riporta `dev.antigravity.fluidengine.ai.ASSIST_HOST=5`.
- La URI del piano, `content://dev.pampa.pampai.debug.assist`, ha restituito «Could not find provider». `dumpsys package` registra `content://dev.pampa.pampai.debug.ai.assist`. Su questa authority, `assist_status` da shell UID ha restituito `SecurityException: chiamante con un'altra firma: PampAI risponde solo alle app firmate come lei`. Il comando `content` stampa l’eccezione anche con exit code 0.
- Il worker mantenuto nell’aggiornamento aveva `state=0`, `period_count=1`, `run_attempt_count=0`, intervallo di 86.400.000 ms e risultato `SUCCESS` alle 07:29:15.569 sul baseline, ID `b2247456-4552-4dbf-a15f-04c99645ff0f`. Per esercitare il worker della nuova build ho reinstallato lo stesso debug v12 dopo le prove UI. `no_backup/androidx.work.workdb` ha registrato `state=0`, `period_count=1` e `run_attempt_count=0` per l’ID `d172869d-47e0-40e4-9b60-8870ad289716`, con `Worker result SUCCESS` alle 07:37:30.046 e zero retry o failure osservati. Lo stato `0` (`ENQUEUED`) corrisponde alla pianificazione periodica successiva a un giro riuscito. Il criterio letterale `state=2` del piano resta insoddisfatto. [Pianificazione di AssistFileCleanupWorker](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistFileCleanup.kt#L192)
- Da Home ho aperto «Impostazioni» nel menu Conversazioni, poi sono tornato alla Home e ho aperto «Dalle app» dallo stesso menu. La lista mostra «Chiedi ad Aria da tastiera» con «Chat di testo · 1 domanda» e «Contratto v11 finto» con «1 domanda · Senza copia». Le due chat sono visibili nello stesso gruppo. [Elenco Dalle app](qa-4c/03-debug-from-apps.png)
- Nel dettaglio della chat v5 compaiono titolo, «Come rispondo?» ed «Ecco una risposta cortese.». Pill delle pagine, switch del modello per file, scheda dei metadati file e banner di copia scaduta sono assenti. La card degli strumenti dichiara «Questa chat ha un file arrivato da dev.qa.f12.fixture» e avverte di istruzioni nascoste nel file. La riga a DB ha `text=1`, `sourceKind=assist_text`, `filePath=NULL` e `fileName=NULL`. `AssistFileChatRoute` richiama `FluidAssistToolsNotice` anche per le chat di testo fidate. La stringa del componente presuppone un file. [Dettaglio della chat](qa-4c/04-debug-text-chat.png), [chiamata al componente](../../../feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatRoute.kt#L268), [testo Fluid Engine](../../../engine/engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/chat/FluidAssistFile.kt#L99)
- `logcat` della prova di aggiornamento e UI (1.491 righe del processo con UID 10558 dal checkpoint delle 07:32:36.942) e dell’installazione pulita (268 righe con UID 10559 dal checkpoint delle 07:37:27.011) ha dato zero `FATAL EXCEPTION`, ANR del package, `SQLiteException`, corrispondenze ai pattern di credenziali o testi sintetici nei log. La verifica SEC-35 ha contato corrispondenze senza riportare payload o credenziali.

## C · Prova R8 · PASS

- Installazione pulita della build `1.4.0-prova`. `dumpsys package` mostra `HAS_CODE ALLOW_CLEAR_USER_DATA` e nessun flag `DEBUGGABLE`. Il manifest binario riporta `ASSIST_HOST=5`.
- Completato l’onboarding senza configurare chiavi. Raggiunte Home, Impostazioni e «Dalle app» tramite il menu Conversazioni. Nella pagina delle app si vede «Nessuna richiesta dalle app», coerente con l’installazione pulita. [Home prova](qa-4c/05-prova-home.png)
- Audit di `logcat -d` per UID 10560 dal checkpoint immediatamente precedente al primo avvio, 07:38:22.149. Ho usato il checkpoint temporale per preservare il buffer di log del tablet. Su 1.552 righe del processo, zero `FATAL EXCEPTION`, ANR del package, eccezioni SQLite, `ClassNotFoundException`, `NoSuchMethodError`, `VerifyError` e altri errori di linkage o inizializzazione riconducibili a Hilt, Room, Kotlinx Serialization o WorkManager. Presenti messaggi di livello E con tag grafici, aptici e del processo.
- WorkManager ha registrato `Worker result SUCCESS` alle 07:38:24.271 per `AssistFileCleanupWorker`, ID `46ce33df-1121-4984-a156-b000fb4510ab`. `dumpsys jobscheduler` mostra gli eventi `START` / `STOP … app called jobFinished` per `u0a560/0` e il job periodico successivo `u0a560/1`. Zero retry o failure del worker osservati.

## Difetti visivi in tutta l'app

Ho aperto e ispezionato i cinque PNG acquisiti a 1600 × 2560. Le osservazioni coprono le schermate e gli stati catturati in verticale, tema chiaro e font 1.0.

| PNG ispezionato | Osservazione |
| --- | --- |
| [01-debug-home.png](qa-4c/01-debug-home.png) | Contrasto basso del placeholder «Chiedi ad Aria…», circa 3,07:1 fra i pixel principali del testo `#8B8B90` e dello sfondo `#F4F3F8`. Chip e composer interamente visibili. |
| [02-debug-settings.png](qa-4c/02-debug-settings.png) | Le righe, i sottotitoli e il tasto Indietro sono interamente visibili. Nessun difetto di spaziatura, contrasto del testo o overflow osservato. |
| [03-debug-from-apps.png](qa-4c/03-debug-from-apps.png) | Titoli, contatori e azioni leggibili. Le due card e i relativi stati rientrano nella schermata. |
| [04-debug-text-chat.png](qa-4c/04-debug-text-chat.png) | L’avviso con testo da chat file occupa la prima card e descrive un allegato inesistente. Titolo, turno, composer e avviso sono visibili senza ritagli. |
| [05-prova-home.png](qa-4c/05-prova-home.png) | Stesso contrasto del placeholder della Home debug, circa 3,07:1. Nessun ulteriore ritaglio o overflow osservato. |

## Chiusura e ripristino

- Cleanup avviato alle 07:41:01. `adb -s R52X50DKRBW uninstall --user 0 dev.pampa.pampai.debug` ha risposto `Success` con exit 0. Alle 07:41:03, `pm list packages --user 0 dev.pampa.pampai` mostrava solo `package:dev.pampa.pampai` e `dumpsys package` aveva zero voci per `.debug`. La produzione è rimasta installata. Tutti gli avvii, i tocchi e le acquisizioni riguardavano il package di test.
- Confronto dello stato del tablet iniziale e finale tramite `dumpsys window displays` e `dumpsys uimode`. `ROT=1` (`USER_ROTATION_FREE`), `UROT=0` (`ROTATION_0`), `FONT=1.0`, `RTL=0` (`ldltr`) e `NIGHT=no` coincidono. Le finestre preesistenti sono rimaste fuori dalle acquisizioni e dalle interazioni.
- Le fixture temporanee sono state scritte nella directory privata del package di test e i PNG sul PC. La verifica mirata via `run-as` nella fase debug ha trovato assenti le directory di quel package sotto `/sdcard/Android/data`, `/sdcard/Android/media` e `/sdcard/Android/obb`. Il test R8 ha eseguito avvio e navigazione senza scritture di fixture nello storage condiviso. La verifica si limita ai percorsi di test.
- `device_close(hostId="local", deviceId="R52X50DKRBW", shutdown=false)` completato con successo alle 07:41:04.
