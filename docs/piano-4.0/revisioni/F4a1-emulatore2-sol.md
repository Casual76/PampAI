# F12.pampai.4a1 — Verifica finale su emulatore, Giro 2

**PASS per gli scenari richiesti.** `OPEN_ASSIST_CHAT` con ID inesistente chiude Profilo e ripristina la Home su `debug` e su `prova` R8. Lo stesso vale da Impostazioni su `debug`. Migrazione Room v8 → v9, rifiuto Binder, chiusura del gate di consenso e pulizia finale verificati.

7 dicembre 2026 · T3 `local/emulator-5554` (`Medium_Phone`) · `dev.pampa.pampai.debug`. APK già compilati per le correzioni `7c244c9`. Il worktree era a `1052069`, commit del rapporto sopra la correzione. Versione APK `1.4.0` per i due debug, `1.4.0-prova` per R8, versionCode 11 per tutti. Le versioni 8 e 9 qui indicano lo schema SQLite.

| APK | SHA-256 verificato |
| --- | --- |
| `.3` debug, schema v8 | `256533ff2c0ce9e63c88aced219b60cb8f3bdc8bdc75a487be44c5264d2b09e5` |
| `.4a1` debug, schema v9 | `55c52f8c12a61b9e54c58dbc19a05553ad822697d983bc693bfdd098a1627d69` |
| `.4a1` prova R8, schema v9 | `74c61de456d31382e0e6a412bbc88d79e62bea155858389543d06549583e9d2a` |

## Migrazione v8 → v9

Ho completato l’onboarding v8 con «Lo faccio dopo, dalle impostazioni» e salvato una chiave Groq finta da «Chiavi e privacy». La UI mostra «Chiave salvata, ancora da verificare». Ho letto copie SQLite tramite `run-as`, includendo il WAL v8.

| File | Prima di `install -r` | Dopo `install -r` e avvio |
| --- | --- | --- |
| `pampai.db` | `user_version = 8`, `quick_check = ok` | `user_version = 9`, `quick_check = ok` |
| `pampai.db.v8-backup` | Assente | `user_version = 8`, `quick_check = ok` |
| `ai_keys.preferences_pb` | SHA-256 `d238171a…` | Stesso SHA-256 |
| `pampai.preferences_pb` | SHA-256 `dff35ece…` | Stesso SHA-256 |

La v9 parte direttamente in Home. «Chiavi e privacy» mostra ancora la chiave salvata. La tabella `assist_history` ha 15 colonne, due indici espliciti e l’autoindice della chiave primaria. [Chiave in v8](screenshot-f4a1-fix1/02-v8-chiavi.png) · [Avvio v9](screenshot-f4a1-fix1/03-v9-debug-avvio-home.png) · [Chiave in v9](screenshot-f4a1-fix1/10-v9-debug-chiave-conservata.png).

## Ripetizione del difetto C10 e IPC da shell

Per le tre ripetizioni ho lanciato esplicitamente `AssistGateActivity` con azione `dev.antigravity.fluidengine.ai.action.OPEN_ASSIST_CHAT` ed extra stringa `dev.antigravity.fluidengine.ai.extra.ASSIST_CHAT = chat-inesistente-f4a1`. Dopo ogni lancio, `dumpsys activity activities` conferma `MainActivity` in primo piano e gli screenshot mostrano la Home con il composer della chat.

| Variante e schermata iniziale | Esito | Evidenza |
| --- | --- | --- |
| `debug`, Conversazioni → «Il tuo profilo» | PASS | [Prima](screenshot-f4a1-fix1/05-v9-debug-profilo-prima.png) · [Dopo](screenshot-f4a1-fix1/06-v9-debug-profilo-dopo.png) |
| `debug`, Conversazioni → Impostazioni | PASS | [Prima](screenshot-f4a1-fix1/07-v9-debug-impostazioni-prima.png) · [Dopo](screenshot-f4a1-fix1/08-v9-debug-impostazioni-dopo.png) |
| `prova` R8, Conversazioni → «Il tuo profilo» | PASS | [Prima](screenshot-f4a1-fix1/17-v9-prova-profilo-prima.png) · [Dopo](screenshot-f4a1-fix1/18-v9-prova-profilo-dopo.png) |

Ho installato `prova` dopo la disinstallazione di `debug` e completato l’onboarding. Il mapping dell’APK di prova riporta R8 8.13.19.

- `ps -A` mostra un solo processo del pacchetto per variante al momento del controllo, PID 21964 su debug e 23842 su prova.
- `negotiate` e `assist_ask` dalla shell su `content://dev.pampa.pampai.debug.ai.assist` restituiscono entrambi `SecurityException` per firma diversa su ciascuna variante. `assist_ask` includeva testo sintetico.
- `ASSIST_CONSENT` esplicito dalla shell termina su entrambe le varianti. Android riporta `MainActivity` ripresa e il log registra la chiusura del gate. Nessuna finestra di consenso osservata. [Debug](screenshot-f4a1-fix1/09-v9-debug-consenso-shell.png) · [Prova](screenshot-f4a1-fix1/19-v9-prova-consenso-shell.png).

La verifica IPC copre il chiamante shell e il fallback all’ID inesistente. Consenso e assistenza di un client autorizzato sono fuori da questi scenari.

## Logcat e pulizia

Analizzati tutti i buffer di Logcat dalle 13:29:55.500 alle 13:43:52.011 del 7 dicembre 2026, 31.540 righe di eventi e messaggi. Risultano 0 `am_crash`, 0 `am_anr`, 0 `FATAL EXCEPTION`, 0 `ClassNotFoundException` e 0 `NoSuchMethodError`. I processi PampAI registrano quattro rifiuti Binder attesi e zero occorrenze della chiave finta, del testo IPC sintetico e dell’ID di test. Le due occorrenze del testo e le tre dell’ID in Logcat sono tutte nel tag `adbd` che registra i comandi di collaudo.

T3 ha riportato un errore temporaneo del device hub e catture di accessibilità incomplete. La verifica del dispositivo e gli snapshot a UI stabile hanno permesso di completare i percorsi. Interazioni e screenshot sono passati da T3. Per installazioni, dati SQLite, IPC, processi e log ho usato ADB vincolato a `emulator-5554`.

`adb -s emulator-5554 uninstall --user 0 dev.pampa.pampai.debug` ha restituito `Success`. `pm list packages --user 0` conferma il pacchetto assente. Nel worktree ho scritto il rapporto e le catture del collaudo.

## Difetti visivi in tutta l'app

- **Profilo, v9 debug.** Il pulsante Indietro copre l’inizio di «Il tuo profilo» nella cattura prima del gate. Nella cattura `prova` eseguita dopo un’attesa più lunga il titolo è interamente visibile. La singola cattura su debug documenta la sovrapposizione, con durata e ripetibilità da verificare. [Debug](screenshot-f4a1-fix1/05-v9-debug-profilo-prima.png) · [Prova](screenshot-f4a1-fix1/17-v9-prova-profilo-prima.png).
- **Chiavi e privacy, minore, già presente in v8.** Con una chiave salvata, il campo Groq mostra «Nuova chia…» accanto a «Verifica» e «Rimuovi». [v8 del Giro 1](screenshot-f4a1/01-v8-chiave-salvata.png) · [v9 del Giro 2](screenshot-f4a1-fix1/10-v9-debug-chiave-conservata.png).

Ho ispezionato visivamente tutti i 19 PNG a 1080 × 2400 in tema chiaro. Nelle altre schermate catturate non ho osservato sovrapposizioni o contenuti tagliati.

| Schermata | Catture ispezionate |
| --- | --- |
| Benvenuto e onboarding | [Benvenuto v8](screenshot-f4a1-fix1/01-v8-benvenuto.png) · [Benvenuto prova](screenshot-f4a1-fix1/14-v9-prova-benvenuto.png) · [Chiavi onboarding prova](screenshot-f4a1-fix1/15-v9-prova-onboarding-chiavi.png) |
| Home e Conversazioni | [Avvio debug](screenshot-f4a1-fix1/03-v9-debug-avvio-home.png) · [Conversazioni debug](screenshot-f4a1-fix1/04-v9-debug-conversazioni.png) · [Avvio prova](screenshot-f4a1-fix1/16-v9-prova-home.png) |
| Profilo e fallback | [Prima debug](screenshot-f4a1-fix1/05-v9-debug-profilo-prima.png) · [Dopo debug](screenshot-f4a1-fix1/06-v9-debug-profilo-dopo.png) · [Prima prova](screenshot-f4a1-fix1/17-v9-prova-profilo-prima.png) · [Dopo prova](screenshot-f4a1-fix1/18-v9-prova-profilo-dopo.png) |
| Impostazioni e fallback | [Prima](screenshot-f4a1-fix1/07-v9-debug-impostazioni-prima.png) · [Dopo](screenshot-f4a1-fix1/08-v9-debug-impostazioni-dopo.png) |
| Consenso da shell | [Debug](screenshot-f4a1-fix1/09-v9-debug-consenso-shell.png) · [Prova](screenshot-f4a1-fix1/19-v9-prova-consenso-shell.png) |
| Chiave salvata | [v8](screenshot-f4a1-fix1/02-v8-chiavi.png) · [v9](screenshot-f4a1-fix1/10-v9-debug-chiave-conservata.png) |
| Altre pagine | [Memoria](screenshot-f4a1-fix1/11-v9-debug-memoria.png) · [AI e modelli](screenshot-f4a1-fix1/12-v9-debug-ai-modelli.png) · [Consumi](screenshot-f4a1-fix1/13-v9-debug-consumi.png) |

