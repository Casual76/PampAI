# F12.pampai.6d: terzo collaudo sul Galaxy Tab S9

Tab S9 `R52X50DKRBW`, 18/12/2026, dalle 14:43:21 alle 15:06:38. Build `11f46e39`. Copione: `D:\pampai-build\f12-6d\qa\copione-tabs9-3.md` (SHA-256 `70c08831…0075`, ricontrollato).

VIA dal thread dell'engine, ricevuto verso le 14:43: si poteva partire subito, con il ripristino da cominciare entro le 15:43. Il ripristino è cominciato alle **15:06:27**.

## In breve
**Il difetto del 17/12 è risolto nella R8.** La domanda che non parte resta nella sua chat come bolla, con «Non è partita», «Riprova» e la X. Ci resta anche dopo l'aggiornamento, dopo `--activity-clear-task` e dopo i tre rientri da dietro. Le due cose rimaste NON VERIFICATE ora sono verificate: l'avviso col cassetto aperto si vede e non copre «Impostazioni», e la quarta domanda parte senza che la pagina o il campo spariscano. Nessun crash, nessun ANR. Il tablet è tornato com'era.

| Passo | Esito |
|---|---|
| 1. R8 pulita, senza Home | **PASS** |
| 2. R8, aggiornamento, clear-task, X, Elimina | **PASS** |
| 3. R8, errore con l'app dietro, tre rientri | **PASS** |
| 4. Avviso col cassetto aperto | **PASS** al secondo tentativo (il primo non era valido, vedi sotto) |
| 4. Quarta domanda, fotogramma per fotogramma | **PASS** |
| 5. Debug, stesso passo 1 più clear-task | **PASS** |
| 6. Registri | **PASS** |
| 7. Ripristino | **PASS**, cominciato alle 15:06:27 |

## Stato di partenza
**Dall'engine, letto alle 14:42:** sbloccato, Home davanti, verticale 1600×2560, tema chiaro; batteria 74%, 25,6 °C, nessun mirroring, nessuno `screenrecord`; `MemAvailable` 1,34 GiB; pacchetti `pampai`: solo `dev.pampa.pampai`; animazioni 1, `font_scale` 1,0, rotazione automatica accesa, `screen_off_timeout` 600000; tastiera `dev.pampa.keyboard/.ime.FluidKeyboardService`; assistente `dev.pampa.pampai/.assist.PampaiInteractionService`.

**Letto da me alle 14:43:21–24 (coincide):** `isKeyguardShowing=false`; davanti il launcher (letta solo la riga `topResumedActivity`); 1600×2560; Night mode: no; batteria 74%, 25,7 °C, USB collegato; `MemAvailable` 1.535.336 kB, cioè 1,46 GiB (normale oscillazione); animazioni 1/1/1; `font_scale` 1.0; `accelerometer_rotation` 1; `screen_off_timeout` 600000; tastiera e assistente come sopra; solo `package:dev.pampa.pampai`; `screenrecord` 0; scrcpy 0; `/sdcard` 88 voci; `agent-device-recording-active.json` assente.

## Passi

### 1. R8 pulita, mai passata da Home: PASS
- Ora del tablet prima dell'installazione: 14:43:45. SHA-256 di APK 1 ricontrollato (`96bd66ed…ecea6`). `install --user 0` alle 14:43:46, Success.
- `agent-device open` con `--activity dev.pampa.pampai.MainActivity` (14:43:52) **è fallito** («COMMAND_FAILED, adb exited with code 1», il launcher è rimasto davanti). Con il componente completo `dev.pampa.pampai.debug/dev.pampa.pampai.MainActivity` (14:44:10) si è aperto. Vedi le cose strane.
- Accoglienza: «Iniziamo», poi «Lo faccio dopo, dalle impostazioni».
- Copione `testo` alle 14:44:36. «Prima» **non partiva**: due tocchi su «Invia» (14:44:43, 14:45:00) senza effetto, e sopra il campo il chip «Aria è spenta: accendila». Nel codice è `blockedByConsent`: il copione finto non dà il consenso (`CopioneReceiver.kt:49-50`). Ho dato il consenso dentro l'app di prova (chip → pagina «Il consenso» → «Ho capito, accendi Aria»), poi «Prima» ha avuto la risposta finta (14:46:2x).
- Copione `controllo` e «Uno non parte» (14:46:4x). **Entro 3 s la bolla c'è**: «Uno non parte», sotto «Non è partita. Qualcosa è andato storto.», «Riprova» e la X; il campo è vuoto e non c'è nessun pallino (`01-r8-pulita.png`).
- «Riprova» (14:47:0x): parte e risponde, la bolla rossa non c'è più e «Uno non parte» compare una volta sola (`01a-riprova.png`).
- Notifiche oscurate, filtrate sul tablet per `dev.pampa.pampai.debug`: nessuna riga alle 14:46:53 e alle 14:47:09.

### 2. R8, le aperture che facevano sparire la domanda, mai passata da Home: PASS
- Con l'app davanti, `install --user 0 -r` APK 1 alle 14:47:20, Success. Poi `agent-device open` per componente (task t16513). Dal cassetto ho aperto la chat «Testo», poi `controllo` e «Due non parte»: la bolla c'è (`02-r8-aggiornata.png`).
- `am start --activity-clear-task` alle 14:48:08.8 (flg=0x8000; stesso task t16513, ActivityRecord nuovo). Dopo 3 s c'era la pagina iniziale dell'app. Dal cassetto ho riaperto «Testo»: la bolla «Due non parte» **c'è ancora**. Poi `controllo` e «Due bis non parte»: ci sono tutte e due, in ordine (`02b-r8-clear-task.png`).
- X su «Due bis non parte»: il testo è andato nel campo e la sua bolla è sparita (`02c0-x-nel-campo.png`). Poi ho aperto «Nuova chat» dal cassetto e sono tornato a «Testo»: «Due bis non parte» è **di nuovo bolla**, col campo vuoto (`02c-x.png`).
- In una chat nuova: `controllo` e «Da eliminare», la bolla c'è (`02d0-bolla.png`). Nel cassetto c'è la riga «Da eliminare, Non inviata». Da «Altre azioni» ho scelto «Elimina»: il dialogo diceva «Eliminare la domanda?» e «"Da eliminare" sparisce con i suoi allegati.». Dopo «Elimina» è sparita solo quella riga, «Testo» è rimasta (`02d-elimina.png`).

### 3. R8, errore con PampAI dietro e rientro da tre porte: PASS
Ogni volta nella chat salvata «Testo»: `controllo`, invio, subito Home, 5 s, rientro, poi «Testo» riaperta dal cassetto. In nessuno dei tre casi è comparsa una notifica del nostro pacchetto (letture alle 14:52:04, 14:53:04 e 14:53:55).

| Domanda | Invio | Home | Rientro | Esito |
|---|---|---|---|---|
| «Tre icona» | ~14:51:52 | 14:51:53.6 | `am start -n` alle 14:51:59.0 («task brought to front») | bolla c'è (`03-icona.png`) |
| «Tre nuova» | 14:52:55.3 | 14:52:56.8 | VIEW + `extra.NEW` alle 14:53:02.3: si apre la pagina nuova | bolla c'è (`03b-nuova.png`) |
| «Tre condividi» | 14:53:45.3 | 14:53:47.6 | SEND a `ShareActivity` alle 14:53:53.0: pagina nuova con «Condiviso» nel campo (`03c0-condiviso-nel-campo.png`) | bolla c'è, campo di «Testo» vuoto (`03c-condividi.png`) |

Prima di ogni rientro `topResumedActivity` era il launcher. Ho letto solo quella riga, niente catture.

### 4. L'avviso col cassetto aperto: PASS al secondo tentativo
- **Primo tentativo, non valido** (`V1-avviso-cassetto.mp4`): copione `lungo`, «Breve uno» nella chat «Testo», poi una chat nuova; `record start` alle 14:55:11.2 e cassetto a 3,3 s dall'inizio del video. Fra un comando e l'altro di `agent-device` passano 1,5–2 s, e la risposta era **già finita prima che partisse la registrazione**: l'avviso «Aria ha risposto in «Testo»» c'è dal fotogramma 0, sulla pagina nuova. Con il cassetto aperto l'avviso non si vede più e la riga «Testo» ha il pallino («Testo, Nuova risposta»). Non è la condizione del copione, quindi ho rifatto la prova.
- **Secondo tentativo** (`V1b-avviso-cassetto.mp4`, 12,85 s, 712 fotogrammi, circa 55 al secondo in media, con frequenza variabile): «Breve uno bis» alle 14:56:34.36, cassetto alle 14:56:35.79, «Nuova chat» alle 14:56:37.12. Poi `record start` (lanciato in background alle 14:56:38.25) e cassetto alle 14:56:38.70. Il cassetto comincia ad aprirsi a **1,228 s**. L'avviso compare a **1,243 s**, cioè circa 5,1 s dopo l'invio, mentre il cassetto si apre. Resta fino a 5,27 s e sparisce in dissolvenza a 5,435 s. Per gli istanti ho misurato fotogramma per fotogramma il colore dell'icona dell'avviso.
- **Esito: l'avviso si vede e non copre «Impostazioni»** (`V1b-3s-basso.png`, fotogramma a 3 s): sta sopra la riga «Impostazioni», che resta libera. Anche il cassetto mostra il pallino sulla riga «Testo».

### 4. La quarta domanda, fotogramma per fotogramma: PASS
- Copione `lentissimo`, mandato prima di ogni domanda, e tre domande in tre chat nuove: «Lenta uno» alle 14:59:06.8, «Lenta due» alle 14:59:29.7, «Lenta tre» alle 14:59:44.7. Poi la quarta, «Quattro in attesa», alle 15:00:25.5. Il primo `fill` della quarta è andato a vuoto per un riferimento vuoto (errore mio, nessun effetto sull'app). La pagina della quarta mostra «Aria inizierà appena finirà di rispondere in una delle altre chat.», «In coda: parte quando Aria ha finito» e «Togli dalla coda» (`04b0-quarta-in-attesa.png`).
- Sono rimasto sulla pagina della quarta e ho registrato `V2-quarta-parte.mp4` (60,37 s, 4.511 fotogrammi, circa 75 al secondo in media, con un buco massimo di 48 ms). Ho aspettato che «Lenta uno» finisse da sola; la quarta è partita prima delle 15:01:27.9.
- **Passaggio fra 40,673 s e 40,704 s, in un solo fotogramma:** «In coda…» diventa «Cesello la risposta…», e la bolla «Quattro in attesa» sale di poco (`V2-40_6-40_76.png`, `V2-transizione.png`). Ho misurato per ogni fotogramma la zona del campo e la zona della bolla: ci sono solo i due stati, prima e dopo, e **nessun fotogramma con la pagina o il campo spariti**. Il 17/12 la pagina spariva per circa 76 ms.
- Alla fine compare l'avviso «Aria ha risposto in «Lenta uno»».

### 5. Debug, stesso passo 1: PASS
- SHA-256 di APK 2 ricontrollato (`07e0166e…5b47`). Ora del tablet 15:03:24. Disinstallazione alle 15:03:25.3 e `install --user 0` alle 15:03:25.9, Success; apertura per componente (task t16514).
- Accoglienza, `testo`, consenso dal chip come nella R8, «Prima» alle 15:04:34.8 con la risposta. Poi `controllo` e «Sei non parte» alle 15:04:49.5: dopo 3 s la bolla c'è (`05a-debug-bolla.png`). Nessuna notifica alle 15:04:57.
- `--activity-clear-task` alle 15:05:01.0, poi «Testo» dal cassetto: «Sei non parte» è ancora bolla con «Riprova» (`05-debug.png`).

### 6. Registri: PASS
`logcat -d -T '12-18 14:43:45.000'`, filtrato in memoria alle 15:05:25: **0 FATAL EXCEPTION, 0 ANR, 0 `ForegroundServiceDidNotStartInTimeException`**. Ho cercato anche i testi delle chat: 80 righe trovate, ma sono tutte falsi positivi. Sono «Primary» o «IsPrimary» del sistema (rete, MediaProvider, Autofill, posizione), più una riga di `adbd` col mio `am start … Condiviso`. **Nessun testo delle chat scritto dall'app.**

### 7. Ripristino: PASS
- Alle 15:06:27.9 copione `spento` («copione spento, il servizio torna quello vero; chiave finta tolta»).
- Alle 15:06:28.2 `uninstall --user 0 dev.pampa.pampai.debug`, Success.
- `pm list packages --user 0 pampai` dà solo `package:dev.pampa.pampai`.
- `/sdcard/agent-device-recording-active.json` c'era ed è stato **tolto**; `/sdcard` ha 88 voci.
- **`device_close(shutdown=false)`: chiamato dopo le 15:06:29.3, risposta ricevuta prima delle 15:06:36.** L'ora al secondo non l'ho presa.
- Dopo la chiusura, alle 15:06:36.3, `pkill -f '[g]enymobile.scrcpy'` ha restituito 0, cioè ha trovato e chiuso un processo. Poi il conteggio di scrcpy dà **0**.
- Rilettura alle 15:06:36–38, **coincide con la partenza**: sbloccato; davanti il launcher (letta solo `topResumedActivity`); 1600×2560; tema chiaro; batteria 75%, 25,5 °C, USB collegato; `MemAvailable` 1.421.808 kB; animazioni 1/1/1; `font_scale` 1.0; rotazione automatica 1; `screen_off_timeout` 600000; tastiera e assistente invariati; solo `dev.pampa.pampai`; `screenrecord` 0; `/sdcard` 88 voci; file di registrazione assente.
- «Tablet libero», con questi valori, mandato all'engine subito dopo.

## Cose strane (anche se i passi passano)
1. **Il copione finto non dà il consenso**, quindi dopo «Lo faccio dopo» la prima domanda non parte. Il tocco su «Invia» non fa niente e non compare nessun messaggio: resta solo il chip «Aria è spenta: accendila» sopra il campo. Ho dato il consenso dall'app. Il copione del collaudo non lo dice: va aggiunto.
2. **`agent-device open --activity dev.pampa.pampai.MainActivity` fallisce** senza spiegazione («adb exited with code 1»). Funziona con il componente completo `dev.pampa.pampai.debug/dev.pampa.pampai.MainActivity`.
3. **La scheda «Vuoi che ti avvisi quando ho finito? Sì, avvisami / No» è comparsa a metà della chat**, fra la risposta a «Uno non parte» e la bolla «Due non parte», dopo il rientro da Home con «Tre icona», mentre non c'era nessuna risposta in corso (`03-0-rientro.png`, `03-icona.png`). È comparsa anche sulla pagina nuova (`03b0-pagina-nuova.png`). Non l'ho toccata. Dopo il rientro dalla condivisione non c'era più (`03c-condividi.png`).
4. **La riga «Testo» nel cassetto non mostra «Non inviata»**, anche se in fondo alla chat ci sono domande non partite. La riga «Da eliminare» invece lo mostrava. Forse è voluto (in «Testo» ci sono anche risposte), ma lo segnalo.
5. **Il motivo è sempre «Qualcosa è andato storto.»** per le domande fermate da `controllo`. Il testo non dice niente di più.
6. **Accessibilità:** negli snapshot la bolla non partita a volte non compare come gruppo col suo testo; restano solo «Riprova» e «Riporta nel campo». Così è stato nella cattura `01`, e anche con «Tre nuova» in `03c` c'era solo il testo «Non è partita». Dipende dallo snapshot.
7. **`agent-device record stop` senza percorso salva il video nella cartella di lavoro**: `V1` e la sua telemetria sono finiti in `C:\VibeCoded Projects\PampAI` e li ho spostati in `qa-screens-3`. Nel repo c'erano già `p1-apertura-campo.mp4` e `recording-6d7acb07-….gesture-telemetry.json`, non tracciati e non miei: li ho lasciati dove sono.
8. Dopo il tocco su «Iniziamo» la tastiera è rimasta aperta anche sulla pagina «Il consenso».
9. Dopo `device_close` era ancora vivo un processo scrcpy, chiuso dal `pkill` del copione.

## File
Catture e video in `D:\pampai-build\f12-6d\qa-screens-3\`: `01-r8-pulita.png`, `01a-riprova.png`, `02-r8-aggiornata.png`, `02b-r8-clear-task.png`, `02c0-x-nel-campo.png`, `02c-x.png`, `02d0-bolla.png`, `02d-elimina.png`, `03-0-rientro.png`, `03-icona.png`, `03b0-pagina-nuova.png`, `03b-nuova.png`, `03c0-condiviso-nel-campo.png`, `03c-condividi.png`, `04b0-quarta-in-attesa.png`, `05a-debug-bolla.png`, `05-debug.png`, `V1-avviso-cassetto.mp4` (non valido), `V1-provino.png`, `V1b-avviso-cassetto.mp4`, `V1b-provino.png`, `V1b-3s-basso.png`, `V2-quarta-parte.mp4`, `V2-transizione.png`, `V2-40_6-40_76.png`, più le misure per fotogramma `v2-campo.txt` e `v2-bolla.txt` e le telemetrie `recording-*.json`.
