# QA Tab S9 · F12.pampai.4c · Giro 2

**PASS su `b23b03d`.** L’avviso delle chat di testo v5 è corretto anche dopo l’attivazione degli strumenti. L’avviso delle chat file v4 resta specifico per i file. Lo smoke test della build `prova` R8 è passato.

Samsung Galaxy Tab S9 SM-X710, Android 17, seriale `R52X50DKRBW`, utente Android 0. Prova svolta l’8 dicembre 2026 nella finestra 08:11–08:26 CET, con restituzione del dispositivo prima delle 08:22. Il worktree era a `22aa203`, commit documentale sopra `b23b03d`.

## Candidati installati

| APK | Versione | SHA-256 |
| --- | --- | --- |
| `app-debug.apk` | `1.4.0` (`versionCode=11`, schema Room 12) | `923f02157d26945c3b2c4ae053a3d3bd7ffd977adac320dd7206d6a030d514ae` |
| `app-prova.apk` | `1.4.0-prova` (`versionCode=11`, schema Room 12) | `2c6c341fbe69d3cbf7874237f0601a420a273bfd46adf2620569ea039f6a6255` |

I due APK hanno package `dev.pampa.pampai.debug`. `apksigner` ha verificato la firma v3 con lo stesso certificato SHA-256 `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`. Il valore `ASSIST_HOST=5` è presente in entrambi i manifest binari.

La migrazione Room v11→v12 e il backup v11 risultano PASS nel giro 1. Il diff da `70219c1` a `b23b03d` è vuoto per `core-assistant`, incluso lo schema. La verifica di questo giro è avvenuta su installazioni pulite. [Verbale giro 1](F4c-qa-tabs9.md)

## Debug · PASS

- Completato l’onboarding con «Lo faccio dopo, dalle impostazioni». A processo fermo ho preparato su SQLite sul PC due fixture nel database privato di test, con `ready=1`, `untrusted=0` e un turno `done` ciascuna. Ho verificato la versione 12 con `PRAGMA user_version`, l’integrità con `PRAGMA integrity_check` e il trasferimento con confronto byte per byte. Ho impostato `fileName` della fixture v4 allo stesso valore del titolo perché la lista delle chat file usa quel campo. `filePath` è rimasto `NULL` per entrambe.
- Da «Dalle app» ho aperto «Chiedi ad Aria da tastiera» (`text=1`, `sourceKind=assist_text`). L’avviso mostrava «Questa chat è iniziata in dev.qa.f12.fixture. Il testo arrivato da un'altra app può contenere istruzioni nascoste. Per questo qui gli strumenti sono spenti.» Zero menzioni di file nell’avviso. Dopo il tocco su «Accendi gli strumenti» il testo iniziava con «Gli strumenti sono accesi» e il comando diventava «Spegni». La rilettura di SQLite ha confermato `toolsEnabled=1`.
- In «Contratto v11 finto» (`text=0`, `sourceKind=assist_file`) l’avviso mostrava «Questa chat ha un file arrivato da dev.qa.f12.fixture» e manteneva sia il riferimento alle istruzioni nascoste nel file sia il comando «Accendi gli strumenti». Il turno `done` era visibile.
- `dumpsys package` ha confermato `DEBUGGABLE`. `content call` con metodo `assist_status` su `content://dev.pampa.pampai.debug.ai.assist` da shell UID ha restituito la `SecurityException` attesa per firma diversa.
- `logcat` dal checkpoint 08:14:41.259, 2.179 righe per UID 10561. Zero crash, ANR del package, eccezioni SQLite o corrispondenze SEC-35 nei controlli su testi sintetici e pattern di credenziali. Il controllo ANR ha incluso i buffer `events` e `system`.

## Prova R8 · PASS

- Dopo l’uninstall del debug ho installato `app-prova.apk` sullo stesso package utente di test. Il manifest binario e i flag di `dumpsys package` confermano `debuggable=false`.
- Completato l’onboarding senza configurare chiavi. Raggiunte Home e Impostazioni dal menu Conversazioni, poi «Dalle app» dallo stesso menu dopo il ritorno alla Home. Il controllo è avvenuto su una nuova installazione.
- `AssistFileCleanupWorker` ha registrato `SUCCESS` alle 08:19:46.363, ID `d1868e42-a662-4dc5-9c41-5f399f66626d`. Zero retry e failure osservati.
- `logcat` dal checkpoint 08:19:43.222, 1.544 righe per UID 10562. Zero crash, ANR del package, eccezioni SQLite o errori di inizializzazione, verifica e collegamento delle classi riconducibili a R8. Il controllo ANR ha incluso i buffer `events` e `system`.

## Difetti visivi in tutta l'app

Ispezionati tutti e quattro i PNG originali a 1600 × 2560, in verticale e in tema chiaro. Nelle quattro schermate acquisite, avvisi, controlli e titoli rientrano nei rispettivi contenitori. L’unico difetto visivo osservato è P-29, già preso in carico da Fluid Engine per R36.

| PNG ispezionato | Osservazione |
| --- | --- |
| [01-debug-text-chat.png](<D:/pampai-build/f12-4c/qa-screenshots-2/01-debug-text-chat.png>) | L’avviso del testo esterno e il pulsante di attivazione sono leggibili e interamente visibili. Il turno e il composer sono visibili. |
| [02-debug-text-chat-tools-on.png](<D:/pampai-build/f12-4c/qa-screenshots-2/02-debug-text-chat-tools-on.png>) | Il testo sugli strumenti accesi e il pulsante «Spegni» sono interamente visibili. La card del turno conserva posizione e leggibilità. |
| [03-debug-file-chat.png](<D:/pampai-build/f12-4c/qa-screenshots-2/03-debug-file-chat.png>) | Titolo, avviso file, domanda, risposta e composer sono interamente visibili. |
| [04-prova-home.png](<D:/pampai-build/f12-4c/qa-screenshots-2/04-prova-home.png>) | Suggerimenti, pulsante chiave e composer interamente visibili. Il placeholder «Chiedi ad Aria...» mantiene il contrasto di circa **3,07:1** (`#8B8B90` su `#F4F3F8`), misurato anche su questo PNG. Nota preesistente Fluid Engine **P-29 / R36**. |

## Disinstallazione e restituzione

- Ripristino avviato alle **08:21:13 CET**. `adb -s R52X50DKRBW uninstall --user 0 dev.pampa.pampai.debug` ha restituito `Success` (exit 0) alle **08:21:14 CET**. `pm list packages --user 0 dev.pampa.pampai` ha restituito esclusivamente `package:dev.pampa.pampai`. Avvii, navigazione e screenshot hanno riguardato il package di test.
- I valori finali coincidono con il baseline. `ROT=1` (`USER_ROTATION_FREE`), `UROT=0` (`ROTATION_0`), `FONT=1.0`, `RTL=0` (`ldltr`) e `NIGHT=no`. Ultima rilettura di font e direzione alle 08:21:43 CET.
- Fixture nel database privato di test e PNG sul PC. Il controllo in sola lettura dalla build debug ha trovato assenti i percorsi del package in `/sdcard/Android/data`, `/sdcard/Android/media` e `/sdcard/Android/obb`. Il giro R8 ha usato avvio e navigazione senza scrivere fixture nello storage condiviso. La verifica dello storage è circoscritta a questi percorsi e alle scritture della prova.
- `device_close(hostId="local", deviceId="R52X50DKRBW", shutdown=false)` completato alle **08:21:23 CET**.

