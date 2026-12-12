# F6b1 · Collaudo del design, giro 3, sull'emulatore (commit `884415c`, ramo `design/aria-minimale`)

Data: 12 dicembre 2026, dalle 21:24 alle 22:15 (ora del PC; l'emulatore segnava un'ora in meno, e i registri usano la sua ora).
Dispositivo: solo l'emulatore `Medium_Phone` (`emulator-5554`, 1080x2400, densità 420, gesti), sotto il lucchetto `pampai-design-qa3`. Nessun comando è andato a `RFCY61FZDHW` o `R52X50DKRBW`. Il pacchetto `dev.pampa.pampai` non è stato installato, aperto o toccato.

APK, con SHA-256 ricalcolato e uguale prima dell'installazione:

| Variante | File | SHA-256 |
|---|---|---|
| debug | `apk/app-debug-884415c.apk` | `7D52A3D454A8CC3F860A796383140C4054680712EC2AC75BDD3633DFF97A24B8` |
| prova (R8) | `apk/app-prova-884415c.apk` | `1856602A4D75A1FAFE06547FD2AFEE5E6D3ED6EF5BCD1DF5D6B73616C7BCA52E` |

Tutte e due installano `dev.pampa.pampai.debug` (codice 11; la prova si chiama `1.4.0-prova` e tra i suoi flag non c'è `DEBUGGABLE`). Le risposte arrivano solo dal copione: nessuna chiave vera e nessuna rete verso servizi IA.

Ambiente: quando ho preso il lucchetto, l'emulatore era già acceso, senza finestra, lasciato da un altro agente alle 20:37. L'ho usato così com'era, come chiede il brief. Aveva circa 2 GB di memoria (non 4096) e lo swap pieno, ma non ha dato rallentamenti visibili né ANR.

## Esito per punto

| # | Punto | Esito | Motivo |
|---|---|---|---|
| 1 | Orizzontale con la tastiera | **FALLITO** sul campo; PASS su «+», anello e verticale | Con la tastiera aperta in orizzontale il campo resta sotto il velo della barra in alto. Si vede solo una striscia lilla di circa 27 px (da 345 a 372 px, circa 10 dp). Da 100 a 340 px il velo è bianco pieno (254,254,255) e **la riga che si scrive non si vede**, né con una bozza lunga né col campo vuoto (12, 13, 17 e i ritagli). Il «+» invece fa quello che deve: la tastiera scende, il campo torna a 4 righe leggibili e poi il pannello si apre con Fotocamera, Foto, File e la «×» visibili (15a, 15b; video `p1-orizz-piu.mp4`, fotogrammi `video/fr/p1-orizz-piu-sheet.png`). Lo stesso vale per l'anello del contesto: tastiera giù, poi «Contesto usato» intero (18a, 18b; video `p1-orizz-anello.mp4`). In verticale il «+» si apre sopra la tastiera, che resta aperta, come prima (21). |
| 2 | Pillola «Modifico il messaggio» in orizzontale | **FALLITO** | «Modifica e rinvia» c'è: si apre con la pressione lunga sulla domanda (25, 26). Senza tastiera, in orizzontale, la pillola con la «×» si vede bene (27). Con la tastiera aperta **non si vede**: è sotto il velo bianco come il campo (28; nell'albero il suo testo occupa 13 px a y=187). Toccandola «alla cieca» dall'albero funziona: la modifica si annulla e il campo si svuota (29). Chi guarda lo schermo però non può sapere che c'è. |
| 3 | «+» dopo una rotazione | **PASS** | Tre giri: cronologia aperta, rotazione e Indietro. Il «+» ha sempre il segno, subito e dopo 5 s, in verticale e in orizzontale, ed è sempre nell'albero come «Allega o scegli» (33, 37/38 giro 2 e 3, ritagli `39-piu-dopo-rotazioni-ritagli.png`). Con la risposta lunga che scorre dietro, il segno si vede: scuro in tema chiaro e chiaro in tema scuro (43b, 47, `47b-piu-chiaro-scuro-ritagli.png`; video `p3-lungo-chiaro.mp4` e `p3-lungo-scuro.mp4`). |
| 4 | Menu «+» e chat nuova | **PASS**, con una nota | Dopo «Nuova chat» il menu è chiuso (60). La sequenza esatta del brief, cioè menu aperto e poi «Nuova chat» dalla cronologia, non si può fare col tocco: con il menu aperto il tocco su «Conversazioni» chiude solo il menu, come un tocco fuori (50, 58). Ho provato le due strade possibili. Dal menu «+» → «Nuova conversazione»: la chat nuova ha il menu chiuso (51, 52). Conversazione esistente, menu aperto, «Conversazioni» due volte, poi «Nuova chat»: il menu è chiuso (57–60). |
| 5 | Riprovo (copione `limite`) | **PASS** a, b, c | **a)** «Riprovo fra 1 min 3 s · Annulla» (65). Cronologia per alcuni secondi, poi Indietro: il conto è ancora lì, «Riprovo fra 43 s» (67). Alla scadenza la domanda viene rimandata: WaitTick alle 20:50:56.866, FrequentTick, ReplyReady alle 20:50:57.705 (68). Mentre la cronologia era aperta il conto era in pausa. **b)** Conto, cronologia, poi Home alle 20:52:28; riapertura alle 20:54:03, ben oltre la scadenza. Nessun invio: dopo il Tap delle 20:52:24 non ci sono altri eventi. L'app riapre sulla cronologia; con Indietro la chat mostra Riprova e Dettagli, senza conto, e non parte niente (70–74). **c)** Conto, cronologia, Menu di Aria, Impostazioni alle 20:55:39. Dopo più di 80 s nessun invio; tornando alla chat restano Riprova e Dettagli (75–80). Per caso ho visto anche un quarto caso: Home direttamente dalla chat durante il conto lo ferma, senza invii (63). |
| 6 | Accenti | **PASS** | Nessun «e'», «piu'», «puo'» nelle frasi dell'app. «Aria è spenta: accendila» (03). Consenso: «Non c'è nessun server» (04, 05). Errore del copione: «Groq ha raggiunto il limite al minuto.», poi in Dettagli «Cosa è successo» e «Groq è al limite di richieste…» (65, 81). Voce e assistente: «così Aria può leggere cosa c'è sotto» (84, 85). Permessi (87). Modelli (88). Modelli predefiniti: «Puoi cambiarli singolarmente più sotto», «può costare di più» (90). I «perche'» dentro la risposta lunga vengono dal testo del copione, non dall'app. |
| 7 | TalkBack | **PASS nell'albero**, parlato **NV** | TalkBack acceso via `adb` (96, 97) e spento alla fine. Nomi letti dall'albero accessibile, cioè quello che TalkBack legge: il modello è un nodo solo, «Modello: Qwen 3.8 27B», **senza il nome ripetuto** (prima era «Modello: Qwen 3.8 27B, Qwen 3.8 27B»). Il «+» chiuso si chiama «Allega o scegli», aperto «Chiudi il menu Allega o scegli». Il parlato vero non l'ho sentito: TalkBack non scrive nel registro quello che dice, «Mostra il parlato» era spento, e `agent-device` scavalca il fuoco di TalkBack. Da rifare a mano se serve la conferma a voce. |
| 8 | Stop | **PASS**, con una nota | Lo Stop appena comparso è grigio per alcuni fotogrammi (circa 0,4 s), poi diventa pieno (`video/fr/p8-stop-2-tasto-fotogrammi.png`, video `p8-stop-2.mp4`). Toccando «Ferma» la risposta si ferma subito: ultimo FrequentTick alle 21:07:52.031, poi Tap ed evento Stop alle 21:07:52.139, nessun ReplyReady. A schermo compaiono «Fermata qui.» e Riprova (105). Nella prima prova (`p8-stop.mp4`, `video/fr/p8-tasto-fotogrammi.png`) il tasto ha sfarfallato: freccia → Stop pieno e grande (circa 80 ms) → microfono (circa 300 ms) → sfocato → Stop grigio → Stop pieno. Vedi D-H. In quella prova avevo toccato per errore «Conversazioni» invece di Stop, quindi la risposta era arrivata fino in fondo. Non è un difetto, e la prova è stata rifatta. |
| 9 | Impostazioni | **PASS** (Consenti) / **NV** (gratuiti) | Voce e assistente, riga Microfono: «Consenti» è viola, seminegretto e con la freccia, e sembra un'azione (84, tema scuro). Non l'ho toccata. «Solo modelli gratuiti» è **già acceso di serie** (90). La frase «“Solo modelli gratuiti” è acceso: i modelli a pagamento non compaiono.» esce solo se il filtro nasconde davvero un modello a pagamento (`hiddenByFreeOnly`, `chat/ExactModelPicker.kt:216`). Col copione c'è solo la chiave finta di Groq, che ha solo modelli gratuiti, quindi la frase non compare né in «Risposte in chat» né in «Modelli → Cambia modello» (91, 92). Non verificabile col copione. L'interruttore non l'ho toccato, quindi è rimasto com'era. |
| 10 | Testo al 200 % | **PASS** | Suggerimenti della chat vuota: il testo ha aria sopra e sotto e non tocca più il bordo (110). Ricerca nelle impostazioni: il segnaposto è «Cerca», intero (113). Barra di scrittura: il campo cresce fino a tre righe, Invia resta dentro e il «+» resta accanto (111). Il nome del modello in alto diventa «Qwen …»: va bene a questa dimensione. |
| 11 | Variante prova (R8) | **PASS** | Ho disinstallato la debug e verificato che non ci fosse più, poi ho installato la prova. Onboarding: «Iniziamo», «Lo faccio dopo», «Aria è spenta: accendila», consenso, «Ho capito, accendi Aria» (150–155). Domanda col copione `testo` → risposta (156). Domanda col copione `lungo` → testo fino a «Fine della risposta lunga di prova.» e chip «Impostazioni · chiavi» (157, 158). Menu «+» (159), Impostazioni (160) e Modelli (161) a posto. Nessun crash né ANR. |

Registri (`log/logcat-sessione.txt`, 74.746 righe, dalle 20:25 alle 21:14 dell'emulatore):

- nessun `FATAL EXCEPTION`, `am_crash` o `ANR` di `dev.pampa.pampai.debug`, né con la debug né con la prova;
- il testo della chat non compare mai nei registri: ho cercato le domande, le bozze e le risposte di prova («Domanda di prova uno», «Bozza lunga», «Domanda riprovo», «Risposta di prova», «Paragrafo», «Domanda per lo Stop», «duecento per cento», «Domanda prova»), con 0 risultati.

## Difetti

| ID | Classe | Dove | Cosa | Catture |
|---|---|---|---|---|
| D-B2 | **bloccante in orizzontale** (serve l'engine, § 18.7.6) | Chat, orizzontale con la tastiera aperta | Il campo e la pillola «Modifico il messaggio» restano sotto il velo della barra in alto. Il velo lì è bianco pieno, quindi non si legge né quello che si scrive né la pillola con la «×». Del campo si vedono solo circa 10 dp di bordo inferiore. Il § 18.7.5 si aspettava la riga del testo a 106–130 dp (278–341 px) con un velo al massimo del 5 %: sull'emulatore, in quella fascia, il velo è opaco (254,254,255) e la riga non si vede. Il «+» e l'anello invece funzionano: chiudono prima la tastiera e il pannello si apre intero. | `shots/12-orizz-tastiera-bozza-lunga.png`, `13-orizz-bozza-dopo-fill.png`, `17-orizz-tastiera-di-nuovo.png`, `28-modifica-orizz-tastiera.png` (a confronto, senza tastiera: `27-modifica-orizz-senza-tastiera.png`, `15b-orizz-piu-aperto.png`) |
| D-H | nota (visto una volta su due) | Barra di scrittura, invio | Appena si invia, il tasto a destra può sfarfallare: Stop pieno e grande per circa 80 ms, poi microfono per circa 300 ms (mentre il segnaposto passa da «Chiedi ad Aria» a «Intanto scrivi la prossima…»), poi lo Stop grigio dei 400 ms e lo Stop pieno. Nella seconda prova il passaggio era pulito: freccia → Stop grigio → Stop pieno. | `video/p8-stop.mp4`, `video/fr/p8-tasto-fotogrammi.png`, `video/fr/p8-composer-sheet.png` (pulito: `video/fr/p8-stop-2-tasto-fotogrammi.png`) |
| N-12 | nota | Menu «+» in orizzontale | Il pannello si apre intero nelle icone, ma la parte «Conversazione» è un'area che scorre, tagliata a metà della voce «Strumenti». Il pannello copre anche il tasto Indietro. | `shots/15b-orizz-piu-aperto.png` |
| N-13 | nota | Campo di scrittura | Dopo la chiusura della tastiera nel campo resta visibile la goccia viola della maniglia del cursore. | `shots/18b-orizz-anello-aperto.png`, `28-modifica-orizz-tastiera.png` |
| N-14 | nota | Menu «+» con la cronologia | Con il menu aperto, il tocco su «Conversazioni» chiude solo il menu. Serve un secondo tocco per aprire la cronologia. | `shots/50-p4-cronologia.png`, `58-p4-dopo-tocco-conversazioni.png` |
| N-15 | nota | Riprovo | La risposta arrivata dopo il riprovo si mostra come «2/2»: la prima versione è il tentativo fallito. | `shots/68-p5a-dopo-scadenza.png` |
| N-5 | nota (ancora presente) | Tema scuro, menu «+» | Dietro il pannello aperto si vedono le strisce rosse del testo d'errore sfocato. | `shots/97-p7-tb-piu-aperto.png` |
| N-1 | nota (ancora presente) | TalkBack | Il primo fuoco prende tutta la fascia in alto. La causa si vede nell'albero: la fascia è un pulsante «Torna all'inizio» largo quanto lo schermo (0–1080 × 60–187 px), sopra i tasti Indietro e Modello. | `shots/96-p7-talkback-acceso.png` |

Non sono difetti dell'app:
- il riquadro di Gboard «Emoji and keyboard font size updated» al 200 % (111);
- i «perche'» dentro le risposte, che vengono dal testo del copione;
- la riga orizzontale sopra «Usa screenshot» in 84, che è la barra dei gesti di Android.

Video: ho guardato a mano i fotogrammi dei video (`video/fr/`). L'analisi con Neon non è stata fatta.

## Incidenti durante il collaudo

- **Un tocco sbagliato in orizzontale.** Il riferimento del «+» era cambiato e il tocco è finito su un suggerimento di Gboard: la bozza è finita con «ULTIMATE» invece di «ULTIMA». La prova è stata rifatta col riferimento giusto (`video/p1-orizz-piu-tocco-sbagliato.mp4`).
- **Due Indietro di troppo.** Li avevo dati per chiudere una tastiera che era già chiusa, e hanno portato l'app in secondo piano (53, 62). In un caso il conto del riprovo era in corso: si è fermato senza invii (63). Dopo, ho sempre controllato la tastiera prima di Indietro.
- **Il primo Stop ha toccato «Conversazioni».** Il riferimento era cambiato fra due letture dell'albero. Rifatto col selettore per nome.
- **Due file finiti nella repo.** `agent-device record stop` salva il video nella cartella corrente, quindi `p1-orizz-piu.mp4` e un file `recording-…gesture-telemetry.json` erano finiti in `C:\VibeCoded Projects\PampAI`. Li ho spostati subito in `video/`. Ora `git status` della repo mostra solo i due file non tracciati che c'erano già prima del collaudo, `p1-apertura-campo.mp4` e `recording-6d7acb07-…gesture-telemetry.json`, che non sono miei e che ho lasciato lì.
- **La tastiera di servizio di `agent-device`.** All'inizio era impostata quella al posto di Gboard. `type` con Gboard non scrive, quindi le bozze le ho scritte con `fill`, che usa la tastiera di servizio, e poi ho rimesso Gboard con `ime set` per avere la tastiera vera a schermo. Alla fine Gboard è la tastiera di sistema, come all'inizio.
- **Rotazione.** `agent-device` non ha un comando per ruotare: ho usato `adb` sulle impostazioni `accelerometer_rotation` e `user_rotation`, rimesse a 1 e 0 alla fine.

## Ripristino

Verificato alla fine; il confronto è in `log/impostazioni-prima.txt` e `log/impostazioni-dopo.txt`, identici.

- Copione `spento` («il servizio torna quello vero; chiave finta tolta»), mandato prima di disinstallare sia la debug sia la prova.
- TalkBack spento: `enabled_accessibility_services` null, `accessibility_enabled` 0 (era tornato a 1 dopo lo spegnimento; l'ho rimesso a 0), nessun servizio collegato.
- Impostazioni di sistema come all'inizio: navigazione a gesti (2), `font_scale` 1.0, tema chiaro, `accelerometer_rotation` 1 e `user_rotation` 0, 1080x2400 con densità 420, animazioni 1,1,1, vibrazione al tocco 1, tastiera Gboard LatinIME, `show_ime_with_hard_keyboard` 0.
- «Solo modelli gratuiti» non toccato (acceso di serie); comunque il pacchetto è stato disinstallato.
- `adb -s emulator-5554 uninstall --user 0 dev.pampa.pampai.debug`: Success; `pm list packages dev.pampa` è vuoto.
- `device_close` (local / emulator-5554) fatto.
- Emulatore spento con `adb -s emulator-5554 emu kill`, senza salvare lo stato; il registro continuo si è chiuso con lui.
- Lucchetto rilasciato alle 22:14:49: `emu-lock.ps1 -Release -Name pampai-design-qa3` ha risposto «rilasciato». Alle 22:15:04 l'ha preso `f56-g0-c3`, che ha avviato un suo emulatore senza finestra: non è mio e l'ho lasciato acceso.
