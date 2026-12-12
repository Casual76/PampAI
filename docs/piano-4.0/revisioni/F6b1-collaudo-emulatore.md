# F12.pampai.6b1 — Collaudo sull'emulatore (§ 11.4 B)

**Data:** 10/12/2026, circa 08:05–08:32 (ora del PC; l'orologio dell'emulatore è un'ora indietro, 07:05–07:31).
**Chi:** sotto-agente di collaudo (Claude), su richiesta dell'orchestratore. Nessuna modifica al codice, nessun commit.

## Ambiente

- **APK:** `D:\pampai-build\f12-6b1\app\outputs\apk\debug\app-debug.apk`, SHA-256 controllato prima dell'installazione:
  `d71c3a32092e39b55a88e217ac0060ae5faa1ccfff91cd42f5dcf394bdc25c82` (coincide). `dev.pampa.pampai.debug`, versionName 1.4.0,
  versionCode 11.
- **Emulatore:** `Medium_Phone` (`emulator-5554`), immagine `google/sdk_gphone16k_x86_64:17/CP31.260623.012` (Android 17, API 37),
  avviato con `-cores 2 -gpu host -no-snapshot-save` (`nproc` = 2). Al primo avvio aveva **2 GB di RAM** (`hw.ramSize=2048`): il
  lowmemorykiller ha chiuso la PampAI **in primo piano** durante il consenso (`lowmemorykiller: Kill 'dev.pampa.pampai.debug' … oom_score_adj 0 … min watermark is breached`).
  Non è un difetto dell'app. L'ho riavviato a freddo con `-memory 4096` (sempre 2 core) e tutto il collaudo si è svolto così.
- **Controprova:** `Pampa_Tablet` (`google/sdk_gphone64_x86_64:15`, Android 15, API 35), stesse opzioni, solo per riprodurre il crash del
  difetto D1.
- **Servizio finto:** solo i copioni (`am broadcast … COPIONE`, `--user 0`). Il primo copione ha salvato la chiave finta su Groq
  («chiave finta salvata per groq»), una sola chiave verificata, nessuna chiave vera, nessuna rete verso servizi IA. Alla fine
  `copione spento … chiave finta tolta`.
- **Aptica:** dal registro `AriaHaptics`, letto con `logcat -d -T '<ora>'` (mai `logcat -c`). Le analisi (conteggi, intervallo minimo,
  massimo in una finestra mobile di 1 s) sono fatte da script sui file in `log\`.
- **Strumenti:** tocchi, testo, catture e video con `agent-device` (da `device_open`); `adb -s emulator-5554` solo per `logcat`,
  `dumpsys`, `am broadcast`, `install`/`uninstall`, `settings`, `wm`, `cmd uimode`, `ime`, e un `keyevent APP_SWITCH` per aprire la
  panoramica (agent-device non ha il tasto delle app recenti).
- **Nota:** sull'emulatore c'era già una `dev.pampa.pampai.debug` 1.4.0 vecchia (installata il 07/12). L'ho disinstallata per partire
  da zero. Non si può rimettere.

## Esito per passo

| Passo | Esito | Prova |
|---|---|---|
| **B1** CPU limitata, `lungo` | **PASS** (con un difetto visivo lieve, D5) | Due risposte `lungo`. **Aptica** (`log\b1-haptics.txt`, `log\b1b-haptics.txt`): 58 e 65 `FrequentTick`, tutti `Played`; intervallo minimo **84 ms** (mediana 98–100 ms); al massimo **11** in un secondo; `ReplyReady` 111–129 ms dopo l'ultimo tick; nessun `Merged`/`Dropped`. I tick coprono 5,9–6,6 s per una risposta che arriva in circa 5 s (≈4.000 caratteri a 12 ogni 15 ms): il testo non resta indietro di molto. **Fotogrammi** (`gfxinfo … framestats`, emulatore a 60 Hz e 2 core): 400 fotogrammi, janky 31 %, percentili 50/90/95/99 = **28/77/101/150 ms**; seconda prova con video acceso 320 fotogrammi, janky 54 %, 48/93/105/133 ms. Quasi tutti oltre 8,3 ms: è la CPU dell'emulatore, non c'è un confronto col Tab (nel § A del Tab non ho dati). **Video** `B1-video-lungo.mp4` a fotogrammi: nessun `[[`, il chip `Impostazioni · chiavi` arriva intero alla fine, nessun salto della lista, il seguito resta in fondo. |
| **B2** rotazione | **FAIL / bloccato** per il copione `limite` (D1). **PASS** per la rotazione a metà risposta e con la tastiera | **`limite`:** al primo 429 la PampAI cade (D1), due volte su due. Il conto non compare, quindi la rotazione del conto **non si è potuta provare**. **Rotazione a metà risposta (`lungo`)**, `wm user-rotation lock 1` e ritorno: l'app non si ricrea vuota, la risposta arriva intera, `ReplyReady` uno, 45 `FrequentTick` invece di ~60 (il testo già visto non ritica, come vuole Sonnet 7), minimo 84 ms, massimo 11/s. **Con Gboard aperta** (`B2-verticale-tastiera-aperta-risposta.png`): il composer sta sopra la tastiera durante la risposta. Girando lo schermo **la tastiera si chiude** (`B2-orizzontale-tastiera-aperta.png`, `B2-verticale-tastiera-aperta-dopo.png`) e non torna (osservazione O2). Un intervallo di **83 ms** fra due tick (`log\b2kb-haptics.txt`, t=549011→549094): l'orologio del registro è a millisecondi interi, quindi sta dentro l'arrotondamento di ±1 ms; non lo conto come difetto. |
| **B3** testo al 200 % e schermo grande | **FAIL** (D2, D3, D4) | `font_scale 2.0` + `wm density 560`. **Composer:** cresce fino a quattro righe e poi scorre, va bene (`B3-testo200-composer.png`). **Chip del modello:** va a capo **a metà parola**, «Qwe / n 3....» (D2, `B3-testo200-risposta-fine.png`). **Riga dei tasti del consiglio del modello** («Scegli» · «No, grazie»): **non va a capo**, il secondo tasto è tagliato a «No,» (D3). **Chat vuota:** il primo suggerimento «Che tempo fa…» è tagliato a metà altezza, e scrivendo una domanda lunga anche il saluto sotto «Aria» viene tagliato orizzontalmente (D4, `B3-testo200-chat.png`, `B3-testo200-composer.png`). **Barra:** il titolo va in ellissi («Una dom…») fra i due tasti di vetro, va bene. **Schermo grande** (`wm size 1600x2560`, `wm density 320`): niente di rotto; il testo della risposta occupa tutta la larghezza, circa 100 caratteri per riga (osservazione O3, `B3-schermo-grande-risposta.png`). |
| **B4** tema scuro | **PASS** | `cmd uimode night yes`, catture durante la risposta (aurora accesa: in scuro è appena percettibile; non ho trovato un comando per metterla «al massimo», il picco è fisso a 0.18 in `ChatAmbient.kt`) e a risposta finita. Contrasti campionati dai pixel: **bolla della domanda** 12,1:1 (fondo `#442D48`, testo `#FDFDFF`); **titolo della risposta** 16,3:1; **riga di stato** 7,9:1; **testo della risposta** 16,9:1; **chip** 10,5:1. In chiaro, testo della risposta 16,1:1. Tutti sopra 4,5:1. |
| **B5** «Riduci animazioni» | **PASS** | Le tre scale a 0, `animator_duration_scale` letto = 0. **Interruttore su Auto:** nessun `FrequentTick`, `ReplyReady` sì (`log\b5a-haptics.txt`). **Riga** in Voce e assistente: spenta, «Spenta perché nel telefono è acceso «Riduci animazioni»: accendila qui per averla lo stesso.» (`B5-riga-vibrazione-auto-riduci.png`). **Accesa:** sottotitolo «Un tocco leggero mentre arriva la risposta e quando Aria aspetta un servizio.» (`B5-riga-vibrazione-accesa.png`), e i tick tornano: 65 `FrequentTick`, minimo 84 ms, massimo **12** in un secondo, `ReplyReady` (`log\b5b-haptics.txt`). **Tornare dalle impostazioni non rivibra:** fra la prima risposta e la domanda dopo, nel registro solo `Tap` dei tocchi e un `ToggleOn`, nessun `ReplyReady`. **Frecce:** dopo «Rigenera», ‹ e › cambiano versione **in un fotogramma** (video `B5-video-frecce-riduci.mp4`: 28 fotogrammi in 8 s, uno per cambio, nessuna dissolvenza). **Nome della voce sull'emulatore** (in inglese): Settings › Accessibility › **Color & motion** › «**Remove animations**». |
| **B6** aptica di sistema spenta | **PASS** | `haptic_feedback_enabled 0`, `lungo` con l'interruttore acceso: l'app non si rompe, nessuna riga `E`/`F` del suo processo; il registro scrive lo stesso: 62 `FrequentTick`, `ReplyReady` (`log\b6-haptics.txt`). L'emulatore non vibra: `dumpsys vibrator_manager` non dice niente di utile qui. |
| **B7** TalkBack | **Non verificato** il parlato; **FAIL probabile** sulla semantica della riga d'attesa (D6) | TalkBack si accende (`enabled_accessibility_services`) e l'app si comanda lo stesso (invio riuscito, `ReplyReady` nel registro), ma il testo detto **non finisce nel logcat** (si vede solo il motore TTS che parte): il parlato resta da sentire ad Alessio. `uiautomator dump` non funziona mentre è attivo l'aiutante di agent-device (viene ucciso, `rc=137`); ho letto la semantica dall'albero di accessibilità di agent-device (`snapshot --raw`). **Riga d'attesa di `limite_breve`:** il nodo visibile è un `View` con la descrizione «**Groq ha raggiunto il limite: riprovo fra 16 s**», non a parole intere (D6). **Errore `rete`:** «Niente rete: controlla la connessione. La domanda resta qui.» con i tasti «Riprova» e «Dettagli» (`B7-Prova_rete.png`). **`limite`, `Annulla il riprovo`, frase del conto:** non provati per il D1. **Due `WaitTick`** in `limite_breve` (all'inizio dell'attesa e quando Aria riprova, nessuno al secondo), `ReplyReady` 74 ms dopo il secondo (`log\b7wait-haptics.txt`). |
| **B8** schermo diviso | **FAIL** rispetto al copione (D7) | Schermo diviso dalla panoramica (PampAI sopra, Impostazioni sotto); invio della domanda `lungo` e subito un tocco sulle Impostazioni. Il primo piano passa alle Impostazioni dopo ~0,5 s (`wm_on_top_resumed_lost_called` della PampAI alle 07:26:57.401), ma la PampAI resta **`mResumed=true`** (Android 10+ riprende tutte le attività visibili) e il registro continua: **67 `FrequentTick` e `ReplyReady`** (`log\b8-haptics.txt`). Il copione chiede «niente tick, niente eventi nel registro». |
| **B9** pulizia | **PASS** | Copione `spento` (chiave finta tolta); `uninstall --user 0 dev.pampa.pampai.debug` su tutti e due gli emulatori; impostazioni rilette uguali a prima (sotto); `device_close`; emulatori spenti (`adb devices` vuoto); lucchetto rilasciato. |

## Difetti

| # | Gravità | Difetto | Prova |
|---|---|---|---|
| **D1** | **Bloccante** | **La PampAI cade alla prima risposta d'errore con un codice HTTP** (copioni `limite`, `limite_giorno`, `chiave`: 429 e 401). È un abort nativo dell'interprete ART: `F pa.pampai.debug: interpreter_common.cc:238] Unexpected instruction: unused-eb`, thread `DefaultDispatcher-worker`, in `dev.pampa.pampai.core.assistant.runtime.AssistantEngine$answer$2.invokeSuspend(AssistantEngine.kt:847)` (il `finally` dopo i `catch` di `AssistantFailure`). Riprodotto **5 volte su 5** (2 × `limite`, 1 × `limite_giorno`, 1 × `chiave` su Android 17; 1 × `limite` su **Android 15**, `Pampa_Tablet`). **Non** cadono `errore`, `rete` (frase giusta) e `limite_breve` (attesa dell'engine e risposta). Dopo il crash la conversazione mostra «Qualcosa è andato storto.» (`B7-Prova_limite_giorno.png`). **Una pista per chi corregge:** nel `classes10.dex` dell'APK il metodo non ha istruzioni non valide (`dexdump`), ma è enorme: **197.866 unità di codice, 899 registri, 1.067 blocchi catch**. L'ipotesi è che l'interprete ART non regga un salto (o un gestore d'eccezione) così lontano in un metodo di quelle dimensioni; una build `debug` è interpretata più spesso. Va provato se succede anche con la `prova` (R8) e sul Tab S9: **i passi del riprovo da solo (§ A, min 10–16) e gli errori (min 16–19) cadrebbero tutti**. | `log\b2-abort.txt`, `log\tombstone_06_chiave.txt`, `log\tombstone_android15_limite.txt`, `B2-crash-limite-torna-al-launcher.png`, `TAB15-limite-conto.png` |
| **D2** | Media (accessibilità) | Al 200 % il **chip del modello** nel composer va a capo a metà parola: «Qwe» / «n 3....». | `B3-testo200-risposta-fine.png`, `B3-testo200-risposta-meta.png` |
| **D3** | Media (accessibilità) | Al 200 % la **riga dei tasti del consiglio del modello** non va a capo: «No, grazie» è tagliato a «No,». Il § 11.4 B3 chiede che le righe dei tasti vadano a capo. | `B3-testo200-risposta-fine.png` |
| **D4** | Lieve | Al 200 % nella **chat vuota** il primo suggerimento («Che tempo fa oggi?») è tagliato a metà altezza in un riquadro di altezza fissa; con una domanda lunga nel composer anche il saluto sotto «Aria» viene tagliato a metà riga. | `B3-testo200-chat.png`, `B3-testo200-composer.png` |
| **D5** | Lieve (visivo) | Mentre arriva la risposta, la **tabella compare subito nitida** (intestazione e righe) mentre i punti dell'elenco sopra stanno ancora sfumando o non si vedono: in mezzo resta per circa 0,3–0,5 s una fascia vuota. Il testo sfuma, la tabella no, quindi la tabella «arriva prima» del testo che la precede. | `B1-meta-risposta.png`, `fotogrammi\sheet01.png` (riga 3), video `B1-video-lungo.mp4` intorno a 4,1–4,6 s |
| **D6** | Media (accessibilità), da confermare con TalkBack | Durante l'attesa dell'engine la riga visibile è quella dei **passi** (icona dell'orologio e freccia, ramo `FluidAssistantReasoning` di `AnswerHeader`), e la sua descrizione è «…riprovo fra 16 s». La descrizione a parole intere (`AssistantTexts.spokenStatus`, Sonnet 4 del giro 2) è messa solo sul ramo `Text` (`shown.steps.isEmpty()`, `AnswerHeader.kt:159`), che in questo caso non si vede. TalkBack quindi direbbe «16 s». | `B7-attesa-breve.png`; `snapshot --raw`: `{"type":"android.view.View","label":"Groq ha raggiunto il limite: riprovo fra 16 s","text":""}` |
| **D7** | Media, oppure è il copione da correggere | In **schermo diviso** la chat visibile ma non in primo piano continua a vibrare: l'app guarda `RESUMED`, e su Android 10+ in schermo diviso tutte e due le attività sono `RESUMED`; cambia solo il «top resumed». Se la regola giusta è «niente tick senza il primo piano», serve guardare anche il focus della finestra (`onTopResumedActivityChanged` / `hasWindowFocus`). Se invece è giusto che vibri finché la chat si vede, va corretto il § 11.4 B8. | `log\b8-haptics.txt`, `dumpsys activity top` (`mResumed=true` per tutte e due), `logcat -b events` (`wm_on_top_resumed_lost_called`) |

## Osservazioni (non difetti)

- **O1** — Con 2 GB di RAM l'immagine Android 17 di `Medium_Phone` chiude l'app in primo piano: per i prossimi collaudi su
  questo AVD serve `-memory 4096` (oppure `hw.ramSize` più alto).
- **O2** — Girando lo schermo con la tastiera aperta la tastiera si chiude e il campo perde il fuoco (l'attività si ricrea). Il
  composer resta al suo posto. Da decidere se il fuoco va tenuto.
- **O3** — Su schermo grande il testo della risposta non ha una larghezza massima (circa 100 caratteri per riga).
- **O4** — Su questo emulatore lento i fotogrammi sono pesanti (p50 28–48 ms). Senza i numeri del Tab non posso dire se il testo «resta
  indietro più che sul Tab»; dal registro, i tick (che seguono il testo mostrato) finiscono 0,9–1,6 s dopo la fine teorica dello
  streaming a 15 ms per pezzo.

## Impostazioni rimesse

`Medium_Phone`, lette prima e dopo: `animator_duration_scale`, `transition_animation_scale`, `window_animation_scale` = 1;
`font_scale` = 1.0; `haptic_feedback_enabled` = 1; `enabled_accessibility_services` vuoto/null; `accessibility_enabled` = 0;
`accelerometer_rotation` = 1, `user_rotation` = 0 (`wm user-rotation free`); `show_ime_with_hard_keyboard` = 0; tastiera
`com.google.android.inputmethod.latin/…LatinIME`; `cmd uimode night` = no; `wm size` 1080x2400, `wm density` 420.
`Pampa_Tablet`: solo installata e disinstallata la `debug`; tastiera, `accessibility_enabled` (0) e servizi uguali a prima; le altre
app Pampa già presenti non toccate. Tutti e due gli emulatori spenti (nessun salvataggio dello stato). Lucchetto `pampai-6b1`
rilasciato («emulatore: libero»).

## Catture e registri

Cartella `D:\pampai-build\f12-6b1\qa-screens-emu\`:

- **B0/B1:** `B0-chat-nuova.png`, `B1-meta-risposta.png`, `B1-fine-risposta.png`, `B1-video-lungo.mp4`
- **B2:** `B2-crash-limite-torna-al-launcher.png`, `B2-orizzontale-meta-risposta.png`, `B2-verticale-dopo.png`,
  `B2-verticale-tastiera-aperta-risposta.png`, `B2-orizzontale-tastiera-aperta.png`, `B2-verticale-tastiera-aperta-dopo.png`,
  `B2-video-rotazione-tastiera.mp4`, `B2-tentativo1-*.png` (primo tentativo, tastiera non aperta);
  errori a confronto: `B2x-errore.png`, `B2x-rete.png`, `B2x-limite_breve.png`, `B2x-limite_breve-fine.png`, `B2x-limite_giorno.png`,
  `B2x-chiave.png` (questi ultimi due: il launcher dopo il crash)
- **B3:** `B3-testo200-chat.png`, `B3-testo200-composer.png`, `B3-testo200-risposta-meta.png`, `B3-testo200-risposta-fine.png`,
  `B3-schermo-grande-chat.png`, `B3-schermo-grande-risposta.png`
- **B4:** `B4-scuro-aurora-meta.png`, `B4-scuro-aurora-meta2.png`, `B4-scuro-fine.png`
- **B5:** `B5-riduci-meta-risposta.png`, `B5-riga-vibrazione-auto-riduci.png`, `B5-riga-vibrazione-accesa.png`,
  `B5-versione-precedente.png`, `B5-video-frecce-riduci.mp4`
- **B6:** `B6-aptica-spenta.png`
- **B7:** `B7-attesa-breve.png`, `B7-Prova_rete.png`, `B7-Prova_limite_giorno.png`, `B7-Prova_chiave.png`
- **B8:** `B8-schermo-diviso.png`, `B8-schermo-diviso-risposta.png`, `B8-schermo-diviso-fine.png`
- **Android 15:** `TAB15-limite-conto.png`
- **Fotogrammi estratti:** `fotogrammi\sheet01.png`, `sheet02.png` (B1, 4 al secondo), `rot-sheet.png` (B2), `frecce.png`,
  `frecce2.png` (B5)
- **Registri** (`log\`): `*-haptics.txt` per passo (con l'ora di partenza in `*.t`), `b1-framestats.txt`, `b1b-framestats.txt`,
  `b2-abort.txt` (lo stack completo del primo abort), `tombstone_06_chiave.txt` (Android 17), `tombstone_android15_limite.txt`
  (Android 15)

## Cosa resta

- **D1 prima di tutto:** senza la correzione il § A del Tab (riprovo da solo, errori) non si può fare, e una `debug` sul telefono
  cadrebbe al primo limite vero. Dopo la correzione vanno rifatti qui: B2 (rotazione del conto a ~60 s, riprovo a zero) e la parte di
  B7 sul conto («Riprovo da sola fra 1 minuto e 15 secondi. Puoi annullare.», «Annulla il riprovo»).
- **Per Alessio (§ 11.4 C):** il parlato di TalkBack (fine risposta «Risposta pronta.», frase di `rete`, riga d'attesa una volta sola,
  e se dice «16 s» o «16 secondi», vedi D6).
- **D7:** decidere se è un difetto dell'app o del copione.
