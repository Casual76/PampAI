# F12.pampai.4b · QA su dispositivo

**Verdetto complessivo · FAIL.** La migrazione Room e le difese runtime hanno superato le prove eseguite. La Parte B non soddisfa il criterio letterale di zero occorrenze in logcat. Le occorrenze sono tutte attribuite ad `adbd`, che ha registrato i comandi del collaudo. La verifica di «Stile di Aria» e «Solo modelli gratuiti» resta NV perché l'interfaccia richiede un servizio verificato.

| Dato | Valore |
|---|---|
| Data | 8 dicembre 2026, ora del tablet |
| Snapshot | `cdb6a06`, ramo `f12/4b-file-chat` |
| Dispositivo | Samsung SM-X710, Android 17.0, `R52X50DKRBW`, utente Android 0 |
| Pacchetto in prova | `dev.pampa.pampai.debug` in tutti e tre gli APK |
| APK | Baseline `1.4.0` Room 10, debug `1.4.0` Room 11, prova `1.4.0-prova` R8. Version code 11 e firma APK v3 verificata per tutti e tre. |
| Condizioni UI | Italiano, tema chiaro, orientamento verticale, PNG 1600 × 2560. |
| Vincoli | Sorgenti e cronologia Git intatti. Zero invocazioni Gradle. Per la prova Groq è stato usato un valore sintetico. |

## Parte A · Migrazione Room 10 → 11 · PASS

| Controllo | Esito | Evidenza |
|---|---|---|
| Stato iniziale e disinstallazione preventiva | PASS | `pm path` iniziale presente per il pacchetto reale. Il pacchetto di test era assente per l'utente 0. |
| Baseline debug Room 10 | PASS | Installazione riuscita. Percorso onboarding «Iniziamo» → «Lo faccio dopo, dalle impostazioni» → Home. |
| Salvataggio Groq prima dell'upgrade | PASS | Uscire dalla pagina lascia cadere la bozza. «Verifica» salva il valore sintetico e il servizio lo rifiuta. La scheda mostra «Chiave salvata, ancora da verificare». [PNG](D:/pampai-build/f12-4b/qa-screenshots/A-v10-groq.png) |
| DB originale | PASS | Copia binaria da `run-as` con WAL, `user_version=10`, `quick_check=ok`. [v10.db](D:/pampai-build/f12-4b/qa-db/v10.db) |
| Upgrade `install -r` | PASS | Android ha accettato l'APK senza rimuovere i dati. Avvio completo fino alla Home. Nella finestra debug, 0 crash, 0 ANR e 0 `SQLiteException`. |
| Backup pre-migrazione | PASS | `databases/pampai.db.v10-backup` di 294.912 byte. Sulla copia, `user_version=10` e `quick_check=ok`. [v10-backup.db](D:/pampai-build/f12-4b/qa-db/v10-backup.db) |
| DB migrato | PASS | `user_version=11`, `quick_check=ok`. Presenti `assist_chats`, `assist_chat_turns`, `assist_pending_deletes`. [v11.db](D:/pampai-build/f12-4b/qa-db/v11.db) |
| Indici Room 11 | PASS | `index_assist_chats_owner` e `index_assist_chat_turns_chatId`. Presente anche `sqlite_autoindex_assist_chats_1`. |
| Groq dopo l'upgrade | PASS | La scheda riporta ancora «Chiave salvata, ancora da verificare» e offre «Rimuovi». Lo SHA-256 del DataStore cifrato coincide prima e dopo (`e3f31194…f25c6a9`). [PNG](D:/pampai-build/f12-4b/qa-screenshots/B-05-chiavi.png) |

## Parte B · Debug Room 11 · FAIL

| Controllo | Esito | Evidenza |
|---|---|---|
| Protocollo host | PASS | Valore intero `4` nel manifest binario dell'APK installato. La baseline esponeva `3`. |
| Provider e Activity | PASS | Il dump del pacchetto installato registra `PampaiAssistHost`, che estende `AiAssistHostProvider`, con autorità `dev.pampa.pampai.debug.ai.assist`. `AssistGateActivity` ha i filtri `dev.antigravity.fluidengine.ai.action.ASSIST_CONSENT` e `dev.antigravity.fluidengine.ai.action.OPEN_ASSIST_CHAT`. |
| Processo | PASS | Un solo processo con nome del pacchetto di test, PID `12795`. |
| WorkManager | PASS | Job Android `0`. La query del DB WorkManager mostra `aria.assist.files.cleanup`, `AssistFileCleanupWorker`, intervallo 86.400.000 ms, stato `ENQUEUED`, 0 tentativi correnti e 1 ciclo completato. Log `Worker result SUCCESS`. [work.db](D:/pampai-build/f12-4b/qa-db/work.db) |
| Binder `negotiate` da `shell` | PASS | `SecurityException` con motivo «chiamante con un'altra firma». |
| L1, extra senza biglietto | PASS | L'intent esplicito da `shell` è stato consegnato a `MainActivity` mentre era aperta «Modelli predefiniti». Ritorno alla Home, con «Conversazioni» e «Chiedi ad Aria…» e senza apertura di chat. |
| `OPEN_ASSIST_CHAT` da `shell` | PASS | Dal Profilo, l'azione registrata risolve `AssistGateActivity` e porta alla Home senza informazioni sulla chat. L'azione del piano priva di `.action.` restituisce `No activity found`. La prova funzionale usa l'azione e l'extra dichiarati dal bridge. |
| Home, «Dalle app», «App che usano PampAI» | PASS | Tutte raggiunte e ispezionate nei PNG B-01–B-03. |
| Impostazioni e Chiavi | PASS | Entrambe raggiunte. Verificati anche gli stati senza provider abilitato di «Modelli predefiniti» e «Preferenze AI». |
| «Stile di Aria» e «Solo modelli gratuiti» | NV | «Modelli predefiniti» mostra «Verifica una chiave per scegliere i modelli». Il controllo `fluidAiShowsModels` richiede un provider verificato. Il valore sintetico soddisfa la prova di persistenza, ma non sblocca la schermata. |
| Profilo e Consumi | PASS | Entrambi raggiunti e ispezionati nei PNG B-07 e B-09, con profilo vuoto e consumi a zero. |
| Stabilità e log | PASS | 0 crash o `AndroidRuntime` attribuiti all'app, 0 ANR, 0 `SQLiteException`, 0 eccezioni non gestite attribuite a PampAI. Registrato un messaggio di `WindowManager` su `dispatchAppVisibility` della finestra `EXITING` durante il cambio di processo, senza crash dell'app. |
| SEC-35, assenza dai log attribuiti all'app | PASS | 0 occorrenze dei due valori sintetici fuori dal tag `adbd` nella finestra debug. |
| SEC-35, assenza letterale nell'intero logcat | FAIL | 2 occorrenze del valore Groq e 4 dell'identificativo chat, tutte nelle righe `adbd: adbd service requested`. Due invocazioni di filtro log hanno introdotto entrambi i valori e due `am start` hanno introdotto l'identificativo chat. Il trasporto via stdin usato nella Parte C evita l'eco degli argomenti. |

## Parte C · Prova R8 · PASS

| Controllo | Esito | Evidenza |
|---|---|---|
| Installazione pulita e avvio | PASS | Disinstallato il debug v11. Installazione e onboarding della `1.4.0-prova` riusciti. Il dump del pacchetto conferma l'assenza del flag `DEBUGGABLE`. |
| Protocollo e componenti | PASS | Manifest binario `ASSIST_HOST=4`. Il pacchetto installato registra il provider all'autorità attesa e `AssistGateActivity` con entrambe le azioni. |
| Processo | PASS | Un solo processo di prova, PID `16190`. |
| WorkManager dopo R8 | PASS | `dumpsys jobscheduler` mostra `AssistFileCleanupWorker` per l'UID del pacchetto. Il job `0` registra `START` e `STOP` con `app called jobFinished`. Il job `1` è già registrato per il ciclo seguente. WorkManager riporta `Worker result SUCCESS` per l'ID `ec4a4106-dab8-4be8-936d-843d5d4e453b`. |
| Binder da `shell` | PASS | Stessa `SecurityException` per firma diversa. |
| L1, extra senza biglietto | PASS | Da «App che usano PampAI», l'intent esplicito riporta alla Home e il composer torna visibile. |
| `OPEN_ASSIST_CHAT` da `shell` | PASS | Dal Profilo, ritorno alla Home senza apertura di chat né informazioni sull'identificativo. Entrambi gli intent sono stati inviati allo stesso chiamante `shell` via stdin. |
| UI richiesta | PASS | Home, «Dalle app», «App che usano PampAI», Profilo, Impostazioni, Chiavi e Consumi visitati. Ispezionati tutti i PNG C-01–C-07. |
| Stabilità e linkage | PASS | 0 crash, 0 ANR, 0 `SQLiteException`, 0 errori di linkage o riflessione e 0 fallimenti WorkManager. Zero occorrenze dei due valori sintetici nel logcat della prova. Dopo la disinstallazione, `WindowManager` ha registrato una `DeadObjectException` della finestra `EXITING` durante la notifica di visibilità. |

Ho delimitato le acquisizioni logcat con l'ora del dispositivo e ho conservato i buffer di sistema. Le finestre epoch sono `1796688495–1796688756` per debug e `1796688761–1796688925` per prova. Le prove hanno usato scenari vuoti e accessi negati. «Pampa Archive» risulta non installata nella build di prova, quindi i PNG mostrano lo stato vuoto di «Dalle app» e la voce Archive nel registro. Il ciclo con un file e un chiamante Archive autorizzato resta NV.

## Difetti visivi in tutta l'app

Ho aperto e ispezionato tutti i 17 PNG originali salvati dal comando Device. In questa sessione il lettore locale disponibile era `view_image`. Ho controllato margini e impaginazione verticale, testo, sovrapposizioni, icone, bordi e leggibilità delle superfici in vetro nel tema chiaro. Zero tagli o sovrapposizioni osservati. Rimane un'ambiguità minore nella lista del debug. Due righe si chiamano «Fluid Keyboard», una con icona propria e l'altra con icona generica e indicazione «non installata». In prova compare la sola riga non installata. [Debug](D:/pampai-build/f12-4b/qa-screenshots/B-03-app.png) · [Prova](D:/pampai-build/f12-4b/qa-screenshots/C-03-app.png)

| Build e schermata | Osservazione dal PNG | Evidenza |
|---|---|---|
| A · Chiavi v10 | Campo Groq mascherato, messaggio rosso leggibile e in riga propria. Icone, pulsante e testo esplicativo non si sovrappongono. | [A-v10-groq.png](D:/pampai-build/f12-4b/qa-screenshots/A-v10-groq.png) |
| B · Home | Logo e suggerimenti centrati. Composer in vetro separato dalla CTA, con icone di allegato e microfono integre. | [B-01-home.png](D:/pampai-build/f12-4b/qa-screenshots/B-01-home.png) |
| B · Dalle app | Stato vuoto per intero, sottotitolo su due righe e azione con icona in alto a destra ben separata. | [B-02-dalle-app.png](D:/pampai-build/f12-4b/qa-screenshots/B-02-dalle-app.png) |
| B · App che usano PampAI | Righe in vetro leggibili, icone affiancate e riga Archive completa. Due righe omonime «Fluid Keyboard». | [B-03-app.png](D:/pampai-build/f12-4b/qa-screenshots/B-03-app.png) |
| B · Impostazioni | Titolo, due gruppi, sottotitoli e frecce allineati. I divisori lasciano separate le righe. | [B-04-impostazioni.png](D:/pampai-build/f12-4b/qa-screenshots/B-04-impostazioni.png) |
| B · Chiavi | Lo stato Groq è leggibile. «Nuova chiave», icona occhio, «Verifica» e «Rimuovi» entrano sulla stessa riga. | [B-05-chiavi.png](D:/pampai-build/f12-4b/qa-screenshots/B-05-chiavi.png) |
| B · Modelli predefiniti | Il riquadro «Configura i servizi» mostra integralmente il prerequisito. Nessuna opzione di stile o modelli gratuiti visibile in questo stato. | [B-06-stile-gratuiti.png](D:/pampai-build/f12-4b/qa-screenshots/B-06-stile-gratuiti.png) |
| B · Profilo | Voci e frecce allineate. I due riquadri informativi hanno testo completo e leggibile. | [B-07-profilo.png](D:/pampai-build/f12-4b/qa-screenshots/B-07-profilo.png) |
| B · Preferenze AI | Il paragrafo va a capo entro la scheda. Selettore e freccia occupano una riga distinta. | [B-08-preferenze-ai.png](D:/pampai-build/f12-4b/qa-screenshots/B-08-preferenze-ai.png) |
| B · Consumi | Tre contatori allineati, grafico a zero leggibile, selezioni viola riconoscibili e pulsante finale intero. | [B-09-consumi.png](D:/pampai-build/f12-4b/qa-screenshots/B-09-consumi.png) |
| C · Home | Saluto, tre suggerimenti e pulsante della chiave leggibili. Composer dentro l'area utile e lontano dalla barra di sistema. | [C-01-home.png](D:/pampai-build/f12-4b/qa-screenshots/C-01-home.png) |
| C · Dalle app | Stato vuoto integro e a contrasto leggibile sul vetro. Icone di indietro e impostazioni chiaramente distinte. | [C-02-dalle-app.png](D:/pampai-build/f12-4b/qa-screenshots/C-02-dalle-app.png) |
| C · App che usano PampAI | Icone installate e segnaposti distinti. Titolo, testo privacy e dicitura di Archive leggibili per intero. | [C-03-app.png](D:/pampai-build/f12-4b/qa-screenshots/C-03-app.png) |
| C · Profilo | Cornice del gruppo in vetro visibile. I sottotitoli più lunghi restano entro i margini e le frecce. | [C-04-profilo.png](D:/pampai-build/f12-4b/qa-screenshots/C-04-profilo.png) |
| C · Impostazioni | Gruppi, frecce e secondi livelli di testo sono allineati, con margini laterali costanti. | [C-05-impostazioni.png](D:/pampai-build/f12-4b/qa-screenshots/C-05-impostazioni.png) |
| C · Chiavi | Tre provider vuoti dopo installazione pulita. I segnaposto sono leggibili, gli occhi si allineano a destra e la nota privacy è intera. | [C-06-chiavi.png](D:/pampai-build/f12-4b/qa-screenshots/C-06-chiavi.png) |
| C · Consumi | Contatori a zero, linea del grafico e opzioni di limite visibili. Il testo in basso e «Azzera il tracker» restano separati. | [C-07-consumi.png](D:/pampai-build/f12-4b/qa-screenshots/C-07-consumi.png) |

## Pulizia finale · PASS

| Controllo | Esito | Evidenza |
|---|---|---|
| Disinstallazione di `dev.pampa.pampai.debug` per l'utente 0 | PASS | `Success`, codice 0. |
| `pm path dev.pampa.pampai.debug` | PASS | Output vuoto, codice 1 per pacchetto assente. |
| `pm path dev.pampa.pampai` | PASS | Percorso identico all'iniziale per confronto ordinale. Sul pacchetto reale sono state eseguite solo interrogazioni `pm path`. |

```text
package:/data/app/~~Rp9lPeFPpeJn8CW6pbcduQ==/dev.pampa.pampai-GvebnH3kZr3Yy82Etyar1g==/base.apk
```
