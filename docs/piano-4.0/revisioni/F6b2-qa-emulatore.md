# F6b2 · Collaudo sull'emulatore (commit `10d8fb9`, ramo `f12/6b2-azioni`)

Data: 13 dicembre 2026, dalle 00:51 alle 01:38 (ora del PC). L'emulatore segnava un'ora in meno, e i registri usano la sua ora.
Dispositivo: solo l'emulatore `Medium_Phone` (`emulator-5554`, 1080x2400, densità 420, gesti). L'ho acceso io, staccato, con `-gpu host -memory 4096 -cores 2 -no-snapshot-save` (MemTotal 4.009.228 kB), sotto il lucchetto `pampai-6b2-qa`. Nessun comando è andato a `R52X50DKRBW` o `RFCY61FZDHW`. Il pacchetto `dev.pampa.pampai` non è stato installato, aperto o toccato. Copia di lavoro solo letta.

APK, con lo SHA-256 ricalcolato prima di ogni installazione e uguale a quello atteso:

| Variante | File | SHA-256 |
|---|---|---|
| debug | `consegna\app-debug-10d8fb9.apk` | `17f8ca035a2c3d536161d2aabea353f62865292a6f437bc16c0a788ab69ca5f3` |
| prova (R8) | `consegna\app-prova-10d8fb9.apk` | `b951f6e70ab35684c521e4720d5d71181b59f53feb6e2aa26f3fd6e59ef95160` |

Tutte e due installano `dev.pampa.pampai.debug` (codice 11; la prova si chiama `1.4.0-prova`, senza `DEBUGGABLE`). Le risposte arrivano solo dal copione: nessuna chiave vera e nessuna rete verso servizi IA.

Cartelle: catture in `shots\` (fogli di sintesi in `shots\fogli\`), video e fotogrammi in `video\`, registri e file in `log\`.

## Esito per punto

| # | Punto | Esito | Perché |
|---|---|---|---|
| 1 | La riga delle azioni | **PASS** | A riposo non c'è (09–12). Un tocco la apre anche sull'ultima risposta (13), un secondo tocco la chiude (14), un tocco su un'altra risposta la sposta e ne resta una sola (15, 19). Mostra Copia · Leggi · Rigenera ▾ · Condividi · ⋯ («Copia», «Leggi ad alta voce», «Rigenera: apre le varianti», «Condividi la chat come file», «Altre azioni»). Il menu ⋯ (20) e la pressione lunga (22) mostrano Copia come testo semplice, Leggi ad alta voce, Seleziona testo. Né pollici né «Nuova chat da qui» in nessun albero letto in tutto il collaudo, né in debug né in prova. Nota visiva N-A sull'anteprima della pressione lunga. |
| 2 | Il codice (copione `codice`) | **PASS** | La bolla mostra il blocco e il codice in linea interi, col chip «Apri Meteo» e senza il suo marcatore (23). Le tre paste nel campo di PampAI (`log\incolla-1-copia.txt`, `-2-semplice.txt`, `-3-blocco.txt`): `np.array([[1, 2]])` 2, 2 e 1 volta (il blocco ha solo quella del codice), `grid[[0]]` e `[[0] * 3 for _ in range(3)]` interi in tutte e tre, `[[apri` 0, U+2060 0, le due righe vuote fra le funzioni ci sono in tutte e tre. «Copia» dà il Markdown con i recinti; «Copia come testo semplice» toglie recinti e apici. |
| 3 | Le varianti (copione `varianti`) | **PASS** | Rigenera ▾ apre Di nuovo, Più breve, Più dettagliata, Più semplice, Più formale (39); nessun «Chiedi a…» (una chiave sola), nessun «Pensa di più». Ogni voce fa una versione nuova: 2/2, 3/3, 4/4, 5/5, 6/6 (40–44). La prima riga dice la variante giusta: «Versione: di nuovo», «più breve», «più dettagliata», «più semplice», «più formale». ‹ porta a 5/6 «più semplice», › torna a 6/6 (45). |
| 4 | Leggi (copione `lungo`) | **PASS**, con un difetto visto una volta (D-1) | `AriaVoce`: `inizio risposta=17 frasi=36 codice_saltato=1`, poi `fermata motivo=tasto` (Ferma, 48→49), `fermata motivo=campo` («Zitta» nel campo, 52→53), `fermata motivo=uscita` (Home, 54→56). Il tasto torna sempre «Leggi». Nessun `FrequentTick` mentre legge. Scrivere nel campo **non** ferma la lettura (51): lo fa il tasto «Zitta», come dice il codice (`ChatViewModel.stopSpeaking`); con del testo nel campo «Zitta» lascia il posto a «Invia», e si ferma solo dalla riga. Due letture brevi finiscono bene con `fine` 1,5 s dopo la voce. La prima lettura del collaudo invece è rimasta su «Ferma» (D-1). |
| 5 | § 10.3 | vedi sotto | |
| 5.B1 | Condividi la chat | **PASS** (senza immagine) | Il selettore dei file mostrava file non miei (`breve.xml`, `conto.xml` del 10/12, 64): chiuso con Indietro, B1 fatto senza immagine, quindi la riga «Allegati:» resta **NV**. Condividi manda `ACTION_CHOOSER` con `text/markdown` (registro di sistema). Su questo emulatore il sistema mette subito davanti la configurazione di Quick Share (71, 73): chiusa con Indietro, nessuna app scelta, e quindi il nome del file nel selettore non si vede nella cattura. Il file (`log\b1-chat.md`, `Domanda per la lettura.md`): solo la versione mostrata (la 1/2 col codice, non la sorella col testo), `[[apri:`, `segue:`, `conversazione:`, `impostazioni:` tutti 0, `np.array([[1, 2]])` 2 volte, come nella risposta. `content read` dalla shell: `SecurityException … not exported`. Dopo il selettore, `cache/fluid-share/` ha le cartelle `chat-…` (una per condivisione); il lavoro `ChatShareCleanupWorker` è in coda a +59 min; chat cancellata → `fluid-share` vuota e l'indice tolto (78). |
| 5.B3 | TalkBack | **NV** (eccezione b del brief) | TalkBack acceso con le impostazioni e poi spento. I tocchi e i gesti di `agent-device` scavalcano TalkBack (il fuoco resta in alto, 99–100), e le azioni personalizzate non compaiono nell'albero che leggo. Il parlato e le azioni di TalkBack restano ad Alessio. Si vede ancora N-1: il primo fuoco prende tutta la fascia in alto (98). |
| 5.B3b | Tocco su un link (copione `link`) | **PASS** | Il tocco su «la pagina di prova» apre Chrome su `example.com/pampai/prova` (80, 81) e non la riga delle azioni. Due Indietro (il primo chiude il riquadro di benvenuto di Chrome, senza scelte) e PampAI torna senza riga aperta (82). |
| 5.B4 | Testo al 200 % e densità 560 | **FALLITO** (D-2) | La riga va a capo senza tagli; le frecce ‹ 2/2 › stanno su una riga loro sopra le azioni (109). Il menu di Rigenera (107) e il menu ⋯ (110) hanno le voci intere, a capo. Il foglio «Seleziona testo» invece ha il testo attaccato ai bordi e **non scorre**: il codice, «Fine della risposta di prova.», «Copia tutto» e «Chiudi» restano sotto lo schermo e non si raggiungono (111, 112). Nota N-C sull'etichetta «copia» del blocco. |
| 5.B5 | Contrasto in tema scuro | **PASS** | Misurato sui pixel (`log\contrasto.py`, tratto contro fondale): scuro 9,11:1 su (17,17,19) per tutte e cinque le icone (120); chiaro 7,50:1 su (254,254,255) (13). Uguali ai numeri del report (9,02 e 7,50). |
| 5.B6 | Rotazione | **PASS** | «Leggi» sulla risposta di `varianti` (5 frasi, 1 codice), rotazione in orizzontale dopo 1,5 s: la voce continua fino alla fine, `fine` alle 00:33:27, nessuna `fermata` (121, 122). Col menu di Rigenera aperto in orizzontale (124), la rotazione in verticale chiude il menu e l'app resta intera (125). |
| 5.B7 | La temporanea, Condividi e pulizia | **PASS** | Chat temporanea dal «+» (92, occhio sbarrato). Condividi → selettore → Indietro. Il file (`log\b7-temporanea.md`) dice «Chat temporanea». Con la pagina Conversazioni aperta sopra, la cartella c'è ancora (si può tornare alla temporanea con Indietro); aperta un'altra chat, `fluid-share` è vuota e la temporanea non è nell'elenco (96, 97). |
| 6 | D-H | **PASS** | Video `video\dh-tre-invii.mp4`, tre invii col copione `testo`. Fogli fotogramma per fotogramma: `video\fr\dh-griglia-prima-1..3.png` (prima della corsa) e `dh-griglia-1..3.png` (fine della corsa). In tutti e tre: Invia viola → freccia grigia → Stop grigio (circa 400 ms) → Stop pieno → a fine corsa microfono. Mai il microfono fra l'invio e lo Stop, mai lo Stop pieno e grande subito dopo l'invio. |
| 7 | N-15 (copione `limite`) | **PASS** | «Groq ha raggiunto il limite al minuto.», «Riprovo fra 1 min 9 s · Annulla» (83). Alla scadenza arriva «Risposta di prova dopo il limite…» **senza** frecce né «2/2» (84). `AriaHaptics`: un solo `Error` e nessun tick d'attesa subito dopo (D-4). |
| 8 | Regressioni della `.6b1` | **PASS** | Barra di scrittura: campo, anello e microfono dentro il campo con il fuoco, microfono nel suo cerchio senza fuoco, come nei ritocchi (`shots\zz-composer-confronto*.png`). Conversazioni a pagina intera (75, 86) e Indietro torna alla chat (89). Menu «+» con Fotocamera, Foto, File, Strumenti, Nuova conversazione, Nuova chat temporanea (63, 91). Riprovo: conto, Conversazioni, Home alle 00:21:16; dopo la scadenza (00:22:53) nessuna chiamata nel registro `Copione`/`AriaHaptics`; riapertura sulla cronologia, Indietro → la chat ha Riprova e Dettagli, senza conto, e non parte niente (88, 89). |
| 9 | Variante prova (R8) | **PASS** | Debug disinstallata (verificato), prova installata. Onboarding: Iniziamo, «Lo faccio dopo», «Aria è spenta: accendila», consenso (130–133). Domanda `testo` (134), riga delle azioni (135), «Più semplice» → 2/2 col testo giusto (136, 137), Condividi → selettore → Indietro (139, 140). Nessun crash. |

Registri (`log\logcat-sessione.txt`, 131.445 righe, da 23:50 a 00:37 dell'emulatore, continuo e senza `-c`; `log\registri-debug.txt` e `log\registri-prova.txt` con `Copione`, `AriaVoce`, `AriaHaptics`):

- nessun `FATAL EXCEPTION`, `am_crash` o `ANR` di `dev.pampa.pampai.debug`, né con la debug né con la prova;
- il testo della chat non è mai nei registri: cercati domande, bozze e risposte («Domanda di prova», «Domanda codice», «Domanda varianti», «Domanda lunga», «Domanda link», «Domanda riprovo», «Domanda temporanea», «Invio D-H», «Bozza durante», «Risposta di prova», «Paragrafo 7», «np.array», «Versione: più», «Varianti al 200», «Domanda prova R8», «Domanda per la lettura»): 0 righe, escluse quelle di `adbd` coi miei comandi `run-as cat`/`content read`.

## Difetti

| ID | Classe | Dove | Cosa | Catture |
|---|---|---|---|---|
| D-1 | **medio**, visto 1 volta su 4, non riprodotto | «Leggi ad alta voce» | La prima lettura del collaudo (prima volta che il motore della voce si accendeva dopo l'avvio dell'emulatore; nel registro due «Setting up the connection to TTS engine») è rimasta su «Ferma la lettura» per più di 90 s. La voce aveva finito: il lettore audio di `com.google.android.tts` si ferma alle 23:56:08. Nel registro `AriaVoce` c'è `inizio` alle 23:55:59 e poi niente, né `fine` né `fermata motivo=altra`, fino al mio Ferma (`fermata motivo=tasto` alle 23:57:33). Dal codice (`ChatViewModel.readAloud` e il raccoglitore di `runtime.speaking`) sembra che `speaking` sia diventato vero e non sia più tornato falso. Rifatto due volte, anche dopo aver riaperto l'app: `fine` arriva 1,5 s dopo la voce. Da guardare in `AriaSpeaker`, nel primo collegamento al motore della voce. | `shots\17-ferma-che-resta.png`, `17b-ferma-ritaglio.png`; `log\registri-debug.txt` |
| D-2 | **medio** (visivo e d'uso) | Foglio «Seleziona testo» (`F/chat/SelectTextSheet.kt`) | Il testo non ha margini laterali: le lettere toccano i bordi a sinistra e a destra, anche al 100 % (116). «Copia tutto» e «Chiudi» toccano i bordi e stanno sotto la barra dei gesti. Al 200 % / 560 il foglio **non scorre**: la fine della risposta e i due tasti restano fuori dallo schermo (111, 112), e il foglio si chiude solo con Indietro. | `shots\116-seleziona-normale.png`, `111-b4-seleziona.png`, `112-b4-seleziona-fondo.png` |
| N-A | nota | Pressione lunga su una risposta | Nell'anteprima sollevata il testo tocca il bordo sinistro della pillola: la «R» e la «f» sono tagliate. | `shots\22-pressione-lunga.png`, `22b-anteprima-bordo.png` |
| N-B | nota | «Leggi» e il campo | Con del testo nel campo il tasto «Zitta» diventa «Invia»: mentre Aria legge e c'è una bozza, la voce si ferma solo dalla riga della risposta. | `shots\51-scritto-nel-campo.png` |
| N-C | nota (engine, `FluidMarkdown`) | Blocco di codice al 200 % | L'etichetta «copia» nell'intestazione del blocco è tagliata in basso. | `shots\109b-copia-tagliato.png`, `109-b4-riga-frecce.png` |
| N-D | nota | Albero accessibile della risposta | Nel testo per TalkBack il codice in linea porta il WORD JOINER fra le due `[` (`np.array([⁠[1, 2]])`). È il ripiego di P-60 nella bolla; il testo copiato e il file non ce l'hanno. Effetto sul parlato **NV**. | `log\snap-27.json` |
| N-1 | nota (ancora presente) | TalkBack | Il primo fuoco prende tutta la fascia in alto. | `shots\98-talkback-acceso.png` |

Non sono difetti dell'app:
- la configurazione di Quick Share che il sistema dell'emulatore mette davanti al selettore (71, 73, 94, 139): l'ha aperta Android, non PampAI, e non ho scelto app;
- l'anteprima degli appunti di Android dopo la copia (25);
- «e'», «cosi'», «perche'» dentro le risposte, che vengono dal testo dei copioni.

## Analisi visiva di tutte le catture

Ho guardato le 155 catture sui sette fogli di sintesi (`shots\fogli\foglio-1..7.png`) e le più importanti a grandezza piena; il video D-H fotogramma per fotogramma sui fogli in `video\fr\`. L'analisi con Neon non è stata fatta.

- **Onboarding e consenso** (01–07, 130–133): pulito, accenti giusti («Non c'è nessun server», «È spenta finché non la accendi»).
- **Chat e riga** (09–22, 37–45, 114–120): bolle e riga allineate; le icone hanno lo stesso passo; la ▾ di Rigenera è piccola ma leggibile; le frecce delle versioni stanno a sinistra della riga in verticale. Unico difetto visivo qui: N-A.
- **Codice** (23–36): blocco con le righe vuote, codice in linea con fondo, chip «Apri Meteo» separato. Le paste si vedono nel campo che cresce (27, 32, 36).
- **Menu** (20, 22, 29, 39, 41c–44c, 59, 107, 110, 124, 136): menu dell'engine, sfondo sfocato, voci intere anche al 200 %.
- **Fogli** (111, 112, 116): D-2.
- **Errore e riprovo** (83–89): testo rosso, conto viola, «Annulla», «Riprova» e «Dettagli» come nella `.6b1`.
- **Conversazioni** (75–78, 86, 88, 96, 102): pagina intera, scheda della chat aperta evidenziata, conferma «Eliminare la conversazione?» chiara.
- **Temporanea** (92–95): occhio sbarrato accanto al titolo. Il titolo nella barra si riduce a «Domand…» perché il selettore del modello prende quasi tutta la larghezza (nota minore, non nuova della `.6b2`).
- **Al 200 %** (101–113): la barra in alto accorcia il modello in «Qwen …»; il campo diventa due righe («Chiedi / ad Aria») ed è stretto fra «+» e microfono; nel menu «+» al 200 % la parte «Conversazione» è un'area che scorre e taglia «Nuova conversazione» (104, come N-12 della `.6b1`). N-C e D-2.
- **Tema scuro** (118–125): contrasto buono, nessuna striscia o alone; in orizzontale (121–124) la riga e il menu restano interi.
- **Composer**: senza fuoco il microfono sta nel suo cerchio, col fuoco dentro il campo con l'anello; nessun salto strano fra i due stati nelle catture.

## Incidenti durante il collaudo

- **Un «Leggi» toccato per sbaglio.** Dopo l'apertura della riga sulla prima risposta i riferimenti erano cambiati, e il tocco pensato per la seconda risposta è finito su «Leggi» della prima. È da lì che ho visto D-1. Dopo ho sempre riletto l'albero prima di ogni tocco.
- **Quick Share.** Il selettore di Android su questo emulatore apre subito la configurazione di Quick Share (attività `com.google.android.gms/.nearby.sharing.main.MainActivity`, sopra `ChooserActivity`). Chiusa sempre con un Indietro, senza scegliere niente.
- **TalkBack.** `agent-device` non passa da TalkBack, quindi B3 è rimasto NV.
- **Chrome.** Il tocco sul link ha aperto Chrome per la prima volta sull'emulatore (riquadro di benvenuto chiuso con Indietro; resta una scheda `example.com`).
- **Video.** `agent-device record stop` ha salvato il video nella cartella corrente, che era già `qa\` (lo script `log\ad.sh` lavora da lì): niente è finito nella repo. `git status` della repo mostra solo i due file non tracciati che c'erano già prima (`p1-apertura-campo.mp4`, `recording-6d7acb07-…json`).

## Ripristino

Verificato alla fine; il confronto è fra `log\impostazioni-prima.txt` e `log\impostazioni-dopo.txt`, **identici**.

- Copione `spento` («il servizio torna quello vero; chiave finta tolta»), mandato prima di disinstallare sia la debug sia la prova.
- TalkBack spento: `enabled_accessibility_services` null, `accessibility_enabled` 0 (era tornato a 1 per il servizio di `agent-device`: rimesso a 0 dopo `device_close`), nessun servizio collegato.
- Impostazioni come all'inizio: `font_scale` 1.0, densità 420 (`wm density reset`), 1080x2400, tema chiaro, `accelerometer_rotation` 1 e `user_rotation` 0, animazioni 1,1,1, vibrazione al tocco 1, navigazione a gesti (2), tastiera Gboard LatinIME (rimessa con `ime set`: `agent-device` l'aveva cambiata con la sua), `show_ime_with_hard_keyboard` 0.
- L'immagine di prova che avevo messo in `Download` l'ho cancellata (`Download` è di nuovo vuota, come all'inizio).
- `adb -s emulator-5554 uninstall --user 0 dev.pampa.pampai.debug`: Success; `pm list packages --user 0 dev.pampa` vuoto.
- `device_close` (local / emulator-5554) fatto.
- Emulatore spento con `adb -s emulator-5554 emu kill`, avviato con `-no-snapshot-save`; i due processi di chiusura dell'emulatore sono usciti da soli, nessun processo `emulator`/`qemu` rimasto.
- Lucchetto rilasciato alle 01:38:15 (`emu-lock.ps1 -Release -Name pampai-6b2-qa`: «rilasciato»); il file del lucchetto non c'è più.
