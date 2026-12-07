# F12.pampai.4a2 · Verifica su emulatore

**Verdetto: FAIL.** La migrazione Room e la conservazione della chiave finta sono verificate. `Medium_Phone` si è spento due volte subito dopo il tocco su «Altro…» in Consumi. Il secondo spegnimento ha interrotto il collaudo prima della validazione del dialogo, del controllo K1 e della variante `prova` R8. La causa dello spegnimento resta indeterminata.

- **Data e dispositivo:** 7 dicembre 2026, `Medium_Phone`, Android API 37, `emulator-5554`.
- **Pacchetto:** `dev.pampa.pampai.debug`. I tre APK hanno lo stesso application ID e `versionCode = 11`. La variante R8 riporta `1.4.0-prova`.
- **Revisione:** APK target forniti per `d0eb1f5`. Ho verificato la corrispondenza delle loro impronte SHA-256 con quelle comunicate nel thread di coordinamento. Il worktree era a `bd6dac2`, che aggiunge solo un rapporto rispetto a `d0eb1f5`. [Thread di coordinamento](t3-thread://v2/0c1f503b-15df-4bc4-b7b1-2a6da10718fe/mcp:b2baa476-2290-4273-bd30-ff7656eab772)

## Controlli

| Controllo | Esito | Evidenza |
| --- | --- | --- |
| Migrazione in-place Room v9 → v10 | PASS | Installazione della baseline su pacchetto assente, avvio e `PRAGMA user_version = 9`. `adb install -r` del debug target, avvio e `user_version = 10`. `PRAGMA quick_check = ok` su entrambe le versioni. Ho letto il DB e il WAL tramite `run-as` e interrogato copie temporanee con SQLite. |
| Backup Room v9 | PASS | `pampai.db.v9-backup` di 290.816 byte, `user_version = 9` e `quick_check = ok`. |
| Colonna e indice `callerApp` | PASS | In v10 `PRAGMA table_info(usage_events)` contiene `callerApp`. `PRAGMA index_info(index_usage_events_callerApp)` restituisce `callerApp` come unica colonna. La baseline v9 e il backup v9 hanno lo schema precedente. |
| Chiave finta Groq | PASS | «Chiave salvata, ancora da verificare» visibile prima e dopo l’aggiornamento. Stessa SHA-256 del DataStore cifrato `ai_keys.preferences_pb` nelle due versioni. Verifica senza esporre il valore. PNG 01 e 03. |
| Debug · Home e AriaDrawer | PASS | Home di Aria aperta. Drawer accessibile da «Conversazioni», con voce «Dalle app». PNG 02 e 04. |
| Debug · Dalle app | PASS | Una sola intestazione, stato «Nessuna richiesta dalle app» e pulsante in alto a destra che apre «App che usano PampAI». PNG 05–06. |
| Debug · App che usano PampAI | PASS | Elenco app e interruttori verificati. Su ClasseViva Expressive «Può chiedere» passa da spento ad acceso e la riga da «Da chiedere» a «Consentita». Visibili «Blocca app», «Può mandare la pagina» e «Può mandare i file». Su Pampa Notes è visibile «Può proporre ricordi». PNG 06–10. |
| Debug · Consumi, periodi e tetto | PASS | Selezionati «Oggi», «7 giorni» e «30 giorni». Dopo il preset `20/giorno` l’interfaccia mostra «0 / 20 tentativi oggi (0%)». Il preset risultava ancora selezionato al riavvio dell’AVD. PNG 12–13. |
| Debug · Consumi, «Per app» | NV | Il dataset era vuoto e Consumi mostrava «Niente nel periodo». Il raggruppamento con dati non è stato osservato. |
| Debug · Consumi, «Altro…», `abc`, errore e Annulla | FAIL per interruzione | «Altro…» raggiungibile scorrendo la riga dei preset. Due tocchi, dopo due avvii distinti di Medium_Phone, sono stati seguiti dalla scomparsa dell’intero emulatore. Dialogo stabile, input `abc`, messaggio di errore e annullamento non verificati. |
| Debug · Profilo → Limiti degli aggiornamenti (K1) | NV | Tetto 20 confermato in Consumi. La navigazione fino a `UpdatesRoute` non è stata eseguita dopo l’interruzione. |
| Prova R8 · Installazione e avvio | NV | Verificati application ID, versione e impronta SHA-256 dell’APK fornito. Installazione e avvio non eseguiti. |
| Prova R8 · Home, Drawer, Dalle app, App che usano PampAI, Consumi e Profilo | NV | Nessuna schermata della variante R8 raggiunta. Tetto e dialogo «Altro…» non provati su questa variante. |
| Prova R8 · Processo unico, Binder e `OPEN_ASSIST_CHAT` | NV | `ps`, `content call` da shell per `assist_scope`, `assist_ask` e `memory_propose` e apertura con ID inesistente non eseguiti. |
| Logcat · Baseline e debug | Parziale | Due acquisizioni in streaming di tutti i buffer fino alla perdita del dispositivo. Su 53.374 righe raccolte e nelle righe attribuite al pacchetto, UID o PID di PampAI, nessun crash, ANR o errore di linkage richiesto. Nessuna occorrenza del valore della chiave finta nell’intero log raccolto. |
| Logcat · Prova R8 | NV | Nessuna acquisizione R8, perché la variante non è stata avviata. |
| Disinstallazione finale | NV | Dopo il secondo errore T3, `device_list` ha riportato `booted: false` e `adb -s emulator-5554 get-state` ha restituito `device 'emulator-5554' not found`. Il pacchetto debug era installato all’ultimo avvio riuscito. Disinstallazione e verifica dell’assenza non eseguite. |

## Difetti visivi in tutta l'app

Ho aperto e ispezionato singolarmente tutti i 13 PNG salvati. Il perimetro verificato in questa sezione comprende le schermate raggiunte su baseline e debug.

**Bloccanti.** Due interruzioni dell’emulatore dopo il tocco su «Altro…» impediscono qualsiasi giudizio visivo sul dialogo. T3 ha restituito due volte `Android snapshot helper failed before returning parseable output: adb.exe: device 'emulator-5554' not found`. Dopo il primo errore ho riaperto lo stesso AVD tramite `device_open`, verificato il tetto da 20 e ripetuto il percorso. Dopo il secondo errore T3 ha confermato l’AVD spento. Nessun blocco di layout visibile nei PNG raccolti.

**Cosmetici.** In «Chiavi e privacy» il segnaposto Groq viene troncato a «Nuova chia…» quando sono visibili anche «Verifica» e «Rimuovi» (01, 03). Su liste e pagine scorrevoli l’indicatore dei gesti si sovrappone al contenuto che raggiunge il bordo inferiore del viewport (06, 07, 08, 10, 12, 13). Le righe e i controlli si possono portare in vista scorrendo.

| PNG ispezionato | Osservazione |
| --- | --- |
| [01-baseline-v9-chiave-groq.png](D:/pampai-build/f12-4a2/qa-screens/01-baseline-v9-chiave-groq.png) | Stato Groq salvato, segnaposto troncato. |
| [02-debug-home.png](D:/pampai-build/f12-4a2/qa-screens/02-debug-home.png) | Home di Aria, suggerimenti, composer e ingresso al drawer leggibili. |
| [03-debug-chiave-groq-migrata.png](D:/pampai-build/f12-4a2/qa-screens/03-debug-chiave-groq-migrata.png) | Stato Groq preservato, stesso troncamento del segnaposto. |
| [04-debug-drawer.png](D:/pampai-build/f12-4a2/qa-screens/04-debug-drawer.png) | Voce «Dalle app» visibile nel drawer. |
| [05-debug-dalle-app.png](D:/pampai-build/f12-4a2/qa-screens/05-debug-dalle-app.png) | Titolo unico, stato vuoto e pulsante dei consensi in alto. |
| [06-debug-app-che-usano-pampai.png](D:/pampai-build/f12-4a2/qa-screens/06-debug-app-che-usano-pampai.png) | Elenco iniziale delle app, ultima scheda parzialmente visibile. |
| [07-debug-consensi.png](D:/pampai-build/f12-4a2/qa-screens/07-debug-consensi.png) | ClasseViva Expressive espansa, controlli per domande, blocco, pagina e file. |
| [08-debug-puo-chiedere-attivo.png](D:/pampai-build/f12-4a2/qa-screens/08-debug-puo-chiedere-attivo.png) | «Può chiedere» acceso, stato «Consentita» e testo aggiornato. |
| [09-debug-elenco-app-in-fondo.png](D:/pampai-build/f12-4a2/qa-screens/09-debug-elenco-app-in-fondo.png) | Fondo dell’elenco, fino a Universal Converter. |
| [10-debug-consenso-ricordi.png](D:/pampai-build/f12-4a2/qa-screens/10-debug-consenso-ricordi.png) | Pampa Notes espansa, «Può proporre ricordi» visibile e attivo. |
| [11-debug-ai-e-modelli.png](D:/pampai-build/f12-4a2/qa-screens/11-debug-ai-e-modelli.png) | Menu da cui si apre «Consumi». |
| [12-debug-consumi-oggi.png](D:/pampai-build/f12-4a2/qa-screens/12-debug-consumi-oggi.png) | Periodi, grafico a zero, preset e stato vuoto. |
| [13-debug-consumi-tetto-20.png](D:/pampai-build/f12-4a2/qa-screens/13-debug-consumi-tetto-20.png) | «30 giorni» selezionato e tetto «20/giorno» attivo. |

## Log conservati

- Baseline e debug, dal primo avvio fino alla prima caduta di ADB. [qa-logcat-debug.txt](D:/pampai-build/f12-4a2/qa-logcat-debug.txt)
- Debug dopo il riavvio dell’AVD, fino alla seconda caduta di ADB. [qa-logcat-debug-ripresa.txt](D:/pampai-build/f12-4a2/qa-logcat-debug-ripresa.txt)


