# F12.pampai.6b1 — Secondo collaudo sull'emulatore (dopo la correzione di D1, § 13)

**Data:** 10/12/2026, circa 09:59–10:17 (ora del PC; l'orologio dell'emulatore è un'ora indietro: gli orari del registro sotto sono quelli dell'emulatore, 09:01–09:15).
**Chi:** sotto-agente di collaudo (Claude). Nessuna modifica al codice, nessun commit.

## Esito in breve

| Punto | Esito |
|---|---|
| **1** Copioni `limite`, `limite_giorno`, `chiave`, poi `rete`, `limite_breve`, `errore` | **PASS**, nessun crash |
| **2** Riprovo da solo (`limite`, 75 s): rotazione e «Annulla» | **PASS** |
| **3** TalkBack sul conto e sull'attesa | **PASS** (parlato letto davvero, non solo la semantica) |
| **4** Correzioni al 200 % (chip, tasti del consiglio, chat vuota) | **PASS** sulle tre correzioni; **un difetto nuovo, lieve** (D8: suggerimenti della chat vuota troncati) |
| **5** `prova` (R8): `limite` e `chiave` | **PASS**, nessun crash |

**Il crash D1 non si ripresenta.** `FATAL EXCEPTION`: due righe nel registro, tutte e due **mie** (`uiautomator dump` mentre l'aiutante di agent-device teneva `UiAutomation`: pid 3946 e 3975, `IllegalStateException: UiAutomationService … already registered!`), non dell'app. `unused-eb`: **0**. `Fatal signal`: **0**. `ANR`: **0**. Il processo della `debug` (pid 3143) è rimasto lo stesso dal primo avvio all'ultima domanda; quello della `prova` (pid 7957) pure.

## Ambiente

- **APK**, SHA-256 controllati prima di installare (coincidono):
  - debug `f1b92af5a61f76ef5d11b577f205df1d7b6676f88fb4dec83551b5e1927b5cc4` (`dev.pampa.pampai.debug` 1.4.0, versionCode 11);
  - prova R8 `d323eeedccee392e1fcb795ead3f15e89acc1069b5003eb51a5affb20fd1f826` (stesso pacchetto, versionName `1.4.0-prova`, non debuggable).
- **Emulatore:** `Medium_Phone` (`emulator-5554`), `google/sdk_gphone16k_x86_64:17/CP31.260623.012` (Android 17), avviato a mano con `-memory 4096 -cores 2 -gpu host -no-snapshot-save` (`MemTotal` 4.009.232 kB, `nproc` 2). Nessun Tab S9, nessun Galaxy S25.
- **Servizio finto:** solo i copioni (`am broadcast --user 0 --include-stopped-packages … --es copione <nome>`). Chiave finta di Groq salvata dal primo copione e tolta dal copione `spento` alla fine. Nessuna chiave vera, nessuna rete verso servizi IA.
- **Prima dell'inizio non c'era nessuna `dev.pampa.pampai.debug`** sull'emulatore (installazione pulita); ho fatto l'onboarding («Lo faccio dopo») e il consenso («Ho capito, accendi Aria»).
- **Registro:** mai `logcat -c`; sempre `logcat -d -T <ora>`. Intero registro della sessione in `log\logcat-intera-sessione.txt`; solo gli eventi `AriaHaptics` (senza i `FrequentTick`, che qui non c'entrano) in `log\ariahaptics-intera-sessione.txt`.
- **Semantica:** `uiautomator dump` funziona solo dopo `am force-stop com.callstack.agentdevice.snapshothelper` (con l'aiutante attivo muore con `rc=137` o con l'eccezione sopra). Per il resto ho usato `agent-device snapshot --raw`; i due strumenti danno le stesse descrizioni.

## Punto 1 — Copioni e frasi

Una domanda ciascuno, sempre con la `debug`. Nessun crash dopo nessuno.

| Copione | Frase vista | Tasti | Registro `AriaHaptics` | Catture |
|---|---|---|---|---|
| `limite` | «Groq ha raggiunto il limite al minuto.» (senza numero) + riga del conto «Riprovo fra 1 min 7 s» | «Annulla», «Riprova», «Dettagli» | `Error` 09:02:31.591, `WaitTick` 09:02:31.721 | `P1-limite-conto.png` |
| `limite_giorno` | «Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 7 min. Puoi aspettare, o aggiungere la chiave di un altro servizio.» | «Apri le chiavi», «Riprova», «Dettagli» | un `Error` 09:05:22.720 | `P1-limite_giorno.png` |
| `chiave` | «Groq ha rifiutato la chiave: forse è scaduta o è stata tolta.» | «Apri le chiavi» | un `Error` 09:05:39.356 | `P1-chiave.png` |
| `rete` | «Niente rete: controlla la connessione. La domanda resta qui.» | «Riprova» | un `Error` 09:05:54.959 | `P1-rete.png` |
| `limite_breve` | riga d'attesa «Groq ha raggiunto il limite: riprovo fra 19 secondi» (descrizione a parole intere), poi risposta | — | due `WaitTick` (09:06:15.032 all'inizio, 09:06:35.064 quando riprova), `ReplyReady` 74 ms dopo; nessuno al secondo | `P3-limite_breve-attesa.png` |
| `errore` | «Groq ha risposto con un errore: riprova, o rigenera con un altro servizio.» | «Riprova», «Dettagli» | un `Error` 09:06:03.017 | `P1-errore.png` |

Registri: `log\p1-*-haptics.txt`, `log\p1-limite-haptics.txt`.

**Esito: PASS.** `limite`, `limite_giorno` e `chiave` sono i tre che cadevano 5 volte su 5 al primo collaudo: ora nessuna delle tre.

## Punto 2 — Riprovo da solo (`limite`, 75 s)

**Rotazione a circa 60 s di conto** (`wm user-rotation lock 1`, poi `lock 0`; le letture sono della descrizione a parole del conto, dall'albero di accessibilità):

| Ora emulatore | Dove | Conto |
|---|---|---|
| 09:02:59 | verticale, prima | «Riprovo da sola fra 48 secondi.» |
| 09:03:01 | **orizzontale** (`P2-limite-ruotato-orizzontale.png`: frase e «Riprovo fra 47 s · Annulla» al loro posto) | 47 secondi |
| 09:03:05 | orizzontale | 43 secondi |
| 09:03:07 | di nuovo verticale (`P2-limite-ruotato-verticale.png`) | 42 secondi |
| … | | 36, 31, 27, 22, 18, 14, 9, 5, **1 secondo** (09:03:48) |
| 09:03:49.321 | **a zero** | `WaitTick` (il riprovo), `ReplyReady` 09:03:49.629 |

- Il conto **resta**, non riparte da 75 e non si perde; a zero riprova e arriva la risposta («Risposta di prova dopo il limite…», 2/2, `P2-limite-dopo-zero.png`).
- La rotazione ha tenuto il conto fermo per circa 2,5 s mentre l'attività si ricreava: dalla partenza (09:02:31.7) a zero sono passati 77,6 s; nelle due prove senza rotazione (09:07:09.37 → 09:08:24.48 e 09:10:35.65 → 09:11:50.75) 75,1 s. È la «pausa» di `onChatHidden(changingConfigurations)`: riparte dal secondo dov'era. **PASS.**
- Registro intero: `Error`, un `WaitTick` alla partenza, nessun tick ai secondi, un `WaitTick` al riprovo, `ReplyReady` (`log\p2-limite-haptics.txt`).

**`limite` di nuovo, «Annulla» a metà** (09:04:25; conto a 39 s):
- dopo «Annulla il riprovo»: sparisce la riga del conto, **la frase resta uguale, senza numero** («Groq ha raggiunto il limite al minuto.») con «Riprova» e «Dettagli» (`P2c-limite-dopo-annulla.png`);
- **nessun riprovo a scadenza**: il registro non ha né `WaitTick` né `ReplyReady` né altro dopo 09:04:26.352 (il riprovo sarebbe scattato alle 09:05:41); la domanda dopo (`limite_giorno`, 09:05:22) parte e finisce da sola.

**Esito punto 2: PASS.**

Controllo a margine (non chiesto): quando si esce dalla chat (nel mio caso, per aprire le impostazioni di TalkBack a conto in corso, 09:09:35) il conto non c'è più al ritorno e la frase resta senza numero, con «Riprova» attivo; nessun riprovo spurio a scadenza (nessun `WaitTick` alle 09:10:50). Come da § 11.2 (Opus 1).

## Punto 3 — TalkBack

TalkBack **si pilota**, e il parlato si vede davvero: Impostazioni di TalkBack › «Display speech output» mostra sullo schermo, in una fascia grigia, quello che dice. Sono andato a prendere l'attività con `am start … com.android.talkback.TalkBackPreferencesActivity`, ho acceso l'opzione, catturato lo schermo ogni 1–5 s durante il conto e l'attesa, e contato le raffiche di parlato con le richieste/rilasci del focus audio (`MediaFocusControl … SpeechControllerImpl`). A fine prova ho spento l'opzione (`P3-talkback-speechoutput-off2.png`) e TalkBack.

**Il conto del `limite` con TalkBack acceso** (`P3-tb-conto-sheet.png`, `P3-tb-late-sheet.png`, 09:10:34–09:12:05):
- parlato: «Prova tb due» (il mio testo nel campo), «Cleared text», poi **«Groq ha raggiunto il limite al minuto.»**, poi **«Riprovo da sola fra 1 minuto e 15 secondi. Puoi annullare.»** (parole intere, una volta sola);
- **la riga del conto non parla ogni secondo**: la fascia resta ferma su quella frase mentre la riga visibile scende «1 min 14 s … 57 s … 35 s … 8 s … 2 s». Una sola raffica di parlato fra 09:10:36.4 e 09:10:44.7; **nessuna per i 66 secondi successivi**; una nuova raffica solo a 09:11:51 (`ReplyReady` 09:11:50.885), con «Versione 2 di 2»;
- albero (`uiautomator dump`, `log\p3-conto-uiautomator.xml`): `content-desc="Riprovo da sola fra 1 minuto e 8 secondi. Puoi annullare."` sul `View` del conto e `content-desc="Annulla il riprovo"` sul tasto (il testo visibile «Annulla» non è la sua descrizione). La riga visibile («Riprovo fra 1 min 7 s») non ha descrizione propria. **La riga del conto non è una regione viva che parla a ogni cambio**: quello che parla è la frase ferma, una volta.

**L'attesa di `limite_breve` con TalkBack** (`P3-tb-breve-sheet.png`, 09:12:24–09:12:49):
- parlato: «Groq ha raggiunto il limite: riprovo fra 20 secondi» (secondi **a parole intere**, non «20 s»), **una volta sola** (una raffica 09:12:24.3–09:12:35.8, nessun'altra fino a 09:12:46); la riga visibile intanto scende «19 s, 17 s, … 1 s»;
- alla fine: **«Risposta pronta.»** (`P3-tb-breve-sheet.png`, ultima cella);
- albero (`uiautomator dump`, `log\p3-breve-uiautomator.xml`, 09:08:47, senza TalkBack): `content-desc="Groq ha raggiunto il limite: riprovo fra 17 secondi"` sul `View` della riga d'attesa: **D6 chiuso** (prima «16 s»).

**Esito punto 3: PASS.** Limite dell'osservazione: la regione viva (`liveRegion`) non si legge da `uiautomator`; che il conto non sia una regione viva lo si deduce dal parlato, non dal flag.

## Punto 4 — Correzioni al 200 %

`settings put system font_scale 2.0` (poi riportato a 1.0). Ho fatto le catture con la densità normale (420) **e** con `wm density 560` (come al primo collaudo, e perché a 420 i tasti stanno ancora sulla stessa riga). Densità e font riportati a 420 / 1.0.

| Correzione | Densità | Cosa si vede | Catture |
|---|---|---|---|
| **D2** chip del modello | 420 | «Qwen 3.8 27B ⌄» su una riga, parole intere, con l'anello del contesto accanto | `P4-200-risposta-1.png` |
| | 560 | «Qw… ⌄», una riga, **con l'ellissi**, mai a capo a metà parola (prima «Qwe / n 3....») | `P4-200-d560-risposta-consiglio.png`, `P4-200-d560-chat-vuota.png` («Qwen 3…») |
| **D3** tasti del consiglio | 420 | «Scegli» e «No, grazie» sulla stessa riga, interi | `P4-200-risposta-1.png` |
| | 560 | i tasti vanno a capo: «Scegli», sotto «No, grazie»; entrambi **interi** (prima «No,») | `P4-200-d560-risposta-consiglio.png` |
| **D4** chat vuota | 420 | saluto «Giornata lunga? Dimmi pure.» intero; con la domanda lunga nel composer (4 righe, poi scorre) il saluto e «Aria» non sono tagliati, il blocco sale | `P4-200-chat-vuota.png`, `P4-200-chat-vuota-domanda-lunga.png` |
| | 560 | il saluto va a capo («Cosa facciamo / questa mattina?»), non è tagliato; la lista scorre | `P4-200-d560-chat-vuota.png`, `P4-200-d560-chat-vuota-domanda-lunga.png` |

- Il consiglio è comparso **dopo la prima risposta `testo`** di quella conversazione (non servono 5 risposte nuove: nella sessione ne erano già passate più di 5 col copione `limite` che poi riesce), con il testo «Aria usa i modelli che ha scelto lei. Vuoi scegliere tu come risponde: svelta, equilibrata o accurata?».
- Tutti i nomi accessibili restano interi («Modello: Qwen 3.8 27B», «No, grazie»).

**Esito punto 4: PASS** per D2, D3 e D4 (saluto e altezza). Resta un difetto nuovo:

### D8 — Lieve (visivo, al 200 %): i suggerimenti della chat vuota sono troncati senza ellissi

Al 200 % i tre suggerimenti sotto il saluto stanno su **una riga** e il testo è **tagliato di netto** (senza «…»):
- 420: «Spiegami un argomento in» (manca «5 punti»);
- 560: «Che tempo fa» (manca «oggi?») e «Spiegami un» (manca «argomento in 5 punti»).

Il nome accessibile resta intero («Spiegami un argomento in 5 punti»), quindi non è un problema per TalkBack, ma una persona che ingrandisce il testo legge frasi spezzate. Non è D4 (quello era l'altezza: ora i riquadri sono alti il giusto). Probabile causa: `maxLines = 1` con taglio, nella pillola del suggerimento. Se si vuole, o si lascia andare a capo (come i tasti del consiglio), o si mette l'ellissi. Catture: `P4-200-chat-vuota.png`, `P4-200-d560-chat-vuota.png`.

## Punto 5 — `prova` (R8)

`adb install --user 0 -r app-prova.apk` (stessa firma, sostituisce la `debug`; i dati restano, quindi niente onboarding). `limite` e `chiave`, una domanda ciascuno:
- `limite`: «Groq ha raggiunto il limite al minuto.», «Riprovo da sola fra 1 minuto e 9 secondi. Puoi annullare.», «Annulla il riprovo» (`P5-prova-limite.png`); registro `Error` 09:15:10.266, `WaitTick` 09:15:10.271;
- `chiave`: «Groq ha rifiutato la chiave: forse è scaduta o è stata tolta.», «Apri le chiavi» (`P5-prova-chiave.png`); `Error` 09:15:19.627;
- registro: nessun `FATAL`, nessun `unused-eb`, né nel buffer `main` né nel `crash` (vuoto).

**Esito punto 5: PASS.**

## Difetti e osservazioni

| # | Gravità | Cosa |
|---|---|---|
| **D8** | Lieve | Suggerimenti della chat vuota troncati senza ellissi al 200 % (sopra). |
| **O1** | Da guardare, non blocca | `Error` e `WaitTick` ravvicinati: il § 11.1 dice che sotto i 70 ms l'engine li fonde (`Merged` nel registro). Nel registro compaiono **tutti e due `Played`** anche a **5 ms** (`prova`, 09:15:10.266 / .271) e **24 ms** (`debug`, 09:07:09.346 / .370); in altre prove 130–216 ms. Non c'è nessun `Merged` in tutta la sessione. Può essere che il registro scriva `Played` prima della fusione, o che la regola non scatti qui: lo dirà il Tab (si sente un colpo o due?). |
| **O2** | Nota | La frase di `limite_giorno` dello stesso messaggio è cambiata col tempo: alle 09:05:22 diceva «Tornano fra circa 7 min», alle 09:05:38 (stesso messaggio) «Tornano più tardi, di solito domani». Probabilmente dipende da quanto manca all'orario dato dal copione; non è un errore, ma vale la pena sapere che la frase non è ferma. |
| **O3** | Nota | I due `FATAL EXCEPTION` del registro sono dei miei `uiautomator dump` (conflitto con l'aiutante di agent-device), non dell'app. |
| **O4** | Nota | Il parlato di TalkBack «Riprovo da sola fra 1 minuto e 15 secondi» è detto una volta, ma al momento in cui il conto compare; se il parlato arriva con ritardo dice il valore di quando è comparso (non quello che si vede in quel momento). Normale per una frase ferma. |

## Impostazioni rimesse

Lette prima e dopo, uguali: `animator_duration_scale`, `transition_animation_scale`, `window_animation_scale` = 1; `font_scale` = 1.0; `haptic_feedback_enabled` = 1; `enabled_accessibility_services` = null; `accessibility_enabled` = 0 (agent-device l'aveva portato a 1 mentre era aperto: l'ho rimesso a 0 dopo `device_close`); `accelerometer_rotation` = 1; `user_rotation` = 0 (`wm user-rotation free`); `wm size` 1080x2400, `wm density` 420; `cmd uimode night` = no; tastiera `com.google.android.inputmethod.latin/…LatinIME`. TalkBack: «Display speech output» riportato a spento. Copione `spento` (chiave finta tolta). `uninstall --user 0 dev.pampa.pampai.debug` fatto (`pm list packages` senza `pampai`). `device_close` fatto, emulatore spento con `adb emu kill` (nessun salvataggio dello stato), `adb devices` vuoto. **Lucchetto `pampai-6b1-ricontrollo` rilasciato** («rilasciato (pampai-6b1-ricontrollo)», 10:16:53).

## Cosa resta

- **Per Alessio, sul Tab:** il parlato vero (con voce, non fascia) e se «1 minuto e 15 secondi» suona bene; l'`Error` + `WaitTick` (O1) si sentono uno o due colpi?
- **D7 (schermo diviso, fuoco della finestra), B3 al 200 % sul Tab, B1/B4/B5/B6:** non rifatti qui (non richiesti in questo ricontrollo; i passi B1, B4–B6 del primo collaudo erano già PASS e non toccati).
- **D8:** decidere se si corregge.

## Catture e registri

Cartella `D:\pampai-build\f12-6b1\qa-screens-emu2\`:

- **Punto 1:** `P1-limite-conto.png`, `P1-limite_giorno.png`, `P1-chiave.png`, `P1-rete.png`, `P1-errore.png`, `P3-limite_breve-attesa.png`
- **Punto 2:** `P2-limite-ruotato-orizzontale.png`, `P2-limite-ruotato-verticale.png`, `P2-limite-dopo-zero.png`, `P2b-limite-conto-prima-annulla.png`, `P2c-limite-dopo-annulla.png`
- **Punto 3:** `P3-tb-conto-01…10.png` e `P3-tb-conto-sheet.png`, `P3-tb-late-01…14.png` e `P3-tb-late-sheet.png`, `P3-tb-breve-01…14.png` e `P3-tb-breve-sheet.png`, `P3-talkback-conto-1.png`, `P3-talkback-speechoutput-off.png` / `-off2.png`
- **Punto 4:** `P4-200-chat-vuota.png`, `P4-200-chat-vuota-domanda-lunga.png`, `P4-200-risposta-1.png`, `P4-200-d560-risposta-consiglio.png`, `P4-200-d560-chat-vuota.png`, `P4-200-d560-chat-vuota-domanda-lunga.png`
- **Punto 5:** `P5-prova-limite.png`, `P5-prova-chiave.png`
- **Registri** (`log\`): `logcat-intera-sessione.txt`, `ariahaptics-intera-sessione.txt`, `p1-*-haptics.txt`, `p2-limite-haptics.txt`, `p2c-annulla-*.txt`, `p3-*-haptics.txt`, `p3-conto-uiautomator.xml`, `p3-breve-uiautomator.xml`, `p5-prova-*-haptics.txt`
