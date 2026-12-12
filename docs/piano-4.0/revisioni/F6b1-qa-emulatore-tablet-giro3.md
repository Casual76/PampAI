# F6b1 · Collaudo su Pampa_Tablet, giro 3

**Esito parziale, bloccato nell’onboarding.** Per due volte T3 ha registrato il tocco su «Lo faccio dopo, dalle impostazioni» e subito dopo ha perso il dispositivo. Entrambe le volte `device_list` ha trovato l’AVD spento. Nessuna domanda inviata. Non è possibile stabilire se PampAI sia andata in crash. **Ripristino completato.**

## Perimetro e preparazione

- 11 dicembre 2026, 22:34–22:42 CET. Codex GPT-6.3 Astra, QA locale. Ramo `f12/6b1-pagina-risposta-aptica`, codice `8ce4f02eb281499dc93f82efdaedb17e6be12067`. Durante la prova HEAD è avanzato a `df65067`. Il confronto con la base contiene solo il report e i due verbali della verifica 6.
- Riferimenti letti in `docs/piano-4.0` — `brief-comune.md`, `F6b1-report.md` §§ 11.4, 14–16, `revisioni/F6b1-qa-tabs9-visivo.md` e `revisioni/F6b1-collaudo-emulatore-2.md`. Prevale l’incarico mirato per Android 15. Nessuna modifica a sorgenti, Git, engine o VM. Nessuna build.
- Lucchetto libero, acquisito alle 22:34:08 come `pampai-6b1-emu3`. Solo `device_open(local, Pampa_Tablet)` e il suo `agent-device` per l’interfaccia. T3 ha identificato Android 15.0, emulatore locale, seriale `emulator-5556`, nome confermato da `emu avd name`. Nessun altro AVD o dispositivo. Profilo AVD letto su PC, 2560×1600 a 320 dpi nominali, `hw.gpu.enabled=no`, `hw.gpu.mode=auto`. T3 gestisce l’avvio senza opzione GPU. Il renderer effettivo è NV. Nessun cambio al profilo, alle impostazioni di sistema, alla rotazione o all’IME.
- SHA-256 ricalcolati prima dell’installazione. Entrambi coincidono con l’incarico. La verifica della firma v3 è quella già documentata al § 17.2.

| APK sotto `D:\pampai-build\f12-6b1\app\outputs\apk` | SHA-256 | Prova |
|---|---|---|
| `debug\app-debug.apk` | `F9FC592DBC3B0D50D3DB9CE3F793853E8C6B8EA4227D87EB3BD92F01588ED42E` | Installato una volta per l’utente 0 |
| `prova\app-prova.apk` | `5E6292D7DFC163846BBC156C138CA17317926FEF0CCA8F11691F83DE7B86675D` | Solo hash e metadati, nessuna installazione |

Il filtro per `dev.pampa.pampai.debug` con `pm list packages -u --user 0` era vuoto prima dell’installazione. L’installatore ha restituito `Success`. Il controllo locale in PowerShell ha inizialmente classificato male l’output su due righe. Ho confermato il pacchetto con una lettura, senza reinstallare. Prima dell’apertura, il ricevitore dedicato `COPIONE` ha confermato `lungo`, Groq finta, Gemini e OpenRouter assenti, Aria spenta e consenso non dato. Nessuna IA reale, chiave personale o apertura di PampAI vera.

## Passaggi e blocco ripetuto

1. Prima apertura della debug. Snapshot «Iniziamo», tocco sul relativo pulsante, nuovo snapshot con «Lo faccio dopo, dalle impostazioni». T3 ha confermato `Tapped @e22 (1280, 1266)`. L’osservazione automatica ha dato `adb.exe: device offline`. Lo snapshot consigliato alle **22:37:53** ha dato `Error (COMMAND_FAILED): Android snapshot helper failed: Failed to install Android snapshot helper: adb.exe: device 'emulator-5556' not found`. Alle 22:38:02 il seriale mancava e T3 indicava `booted=false`.
2. Un solo recupero secondo l’indicazione di T3. Riapertura dello stesso AVD, verifica del seriale e del nome, pacchetto ancora presente, `op status` invariato. La debug si è riaperta su «Iniziamo». Snapshot riuscito. Stessi due tocchi, ciascuno preceduto dallo snapshot. Al secondo passaggio ho richiesto lo snapshot dopo una pausa di 1,8 s senza osservazione automatica del tocco. Alle **22:39:52** stesso `COMMAND_FAILED`, stesso seriale assente. Alle 22:40:06 T3 indicava nuovamente `booted=false`.
3. Stop delle prove. L’ulteriore avvio è stato riservato al ripristino, senza aprire l’interfaccia dell’app. Nessuna via alternativa per pilotare il dispositivo. Non ho raggiunto il consenso.

I due errori riguardano il recupero dello snapshot a emulatore già irraggiungibile. Non identificano la causa dello spegnimento. Il registro eventi Windows filtrato per errori applicativi di emulator e qemu non ha dato riscontri nella finestra osservata. Il brief comune avverte del rischio grafico con modalità diverse da `host`. Qui manca la prova del renderer e del nesso causale.

## Difetti visivi in tutta l’app

**NV.** Nessuna schermata della chat raggiunta. Per rispettare il perimetro non ho catturato l’onboarding o altre schermate. Zero immagini, nessun video o caricamento. Gli snapshot semantici confermano i pulsanti dell’onboarding. Non consentono valutazioni visive sui difetti precedenti.

| Controllo richiesto | Esito |
|---|---|
| `lungo`, risalita dal fondo, mantenimento della posizione durante la crescita, invio successivo e `ChatFollow` | NV, attivato solo il copione |
| C9 `limite_giorno`, rientro e frase salvata, C10 `chiave`, C12 `senza_chiave` | NV, nessuna misura dei bordi delle due file o del campo a tastiera chiusa |
| `limite` sopra e sotto un minuto, stabilità e azione di «Annulla» | NV |
| `limite_breve`, Perla, riga di stato, fine risposta, assenza del blocco «Ci ho lavorato» e consiglio unico | NV |
| Ordine di `FrequentTick` e `ReplyReady`, eventuali tick dopo la fine | NV. Solo `PressDown`, `PressRelease` e `PressClick` nel campione dell’onboarding. Nessuna deduzione sulle vibrazioni fisiche |
| R8, errore a due file, risposta e assenza di `ChatFollow` | NV |
| Crash, ANR, testo di prova nei log | Nessun crash o ANR nominativo nei campioni disponibili. Copertura dei due arresti NV. Nessun testo immesso, quindi esposizione del testo NV |

## Registri e ripristino

File esterni a Git in `D:\pampai-build\f12-6b1\qa-screens-emu3`. Orari T3 in UTC nei diagnostici, CET nelle osservazioni. Nessun azzeramento di logcat.

- `snapshot-errori.txt` contiene gli estratti filtrati dei due errori T3. `stati-t3.txt` riporta le osservazioni sulla sessione.
- `debug.dal` conserva l’istante iniziale di logcat. `prima-del-secondo-stop.txt` è la trascrizione filtrata del campione precedente al secondo tocco su «Lo faccio dopo». Dopo il riavvio il buffer corrente copre la pulizia. `logcat-attuale.txt` e `esito-buffers.txt` documentano anche il limite della lettura precedente con `-L`, che ha restituito `Logcat read failure: No such file or directory`. La terminazione per `deletePackageX` coincide con la disinstallazione.
- `ripristino.txt` conferma, sullo stesso AVD, `copione spento`, `chiave finta tolta`, tutti i servizi senza chiavi e consenso non dato. Disinstallata esclusivamente la debug installata in questo giro, `Success` e pacchetto assente per l’utente 0 alle 22:41:29. Chiusa la sola sessione propria con `agent-device close`, poi `device_close` sul tablet avviato qui. T3 ha confermato tablet spento e nessun pannello aperto per l’AVD. Rilasciato `pampai-6b1-emu3`, stato finale libero alle 22:42:35.

Il controllo visivo del giro 3 resta aperto. Prima di un nuovo collaudo va verificata la stabilità del passaggio oltre l’onboarding su questo AVD in T3. Nessun difetto attribuibile con certezza all’app o all’engine in questa sessione.
