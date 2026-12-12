# F6b1 · Collaudo del design sull'emulatore (testa `c200040`, ramo `design/aria-minimale`)

Data: 12 dicembre 2026, dalle 16:28 alle 18:09.
Dispositivo: solo l'emulatore `Medium_Phone` (`emulator-5554`, 1080x2400, densità 420, gesti), sotto il lucchetto `pampai-design-qa`. Nessun telefono vero è stato toccato. Il pacchetto `dev.pampa.pampai` non è stato installato, aperto o toccato.

APK, con SHA-256 verificato prima dell'installazione:

| Variante | File | SHA-256 |
|---|---|---|
| debug | `apk/app-debug-c200040.apk` | `9377c6f5…e4` |
| prova (R8) | `apk/app-prova-c200040.apk` | `a1396895be7c8688a91b7465be51b00e9ef07f2aeaa9066ea5fc8a07528358b0` |

Tutte e due installano `dev.pampa.pampai.debug` (codice 11; la prova si chiama `1.4.0-prova`). Le risposte arrivano solo dal copione: nessuna chiave vera e nessuna rete verso servizi IA.

## Esito per punto

| # | Punto | Esito | Motivo |
|---|---|---|---|
| 1 | Barra di scrittura | **PASS** | A riposo il campo finisce 20,2 dp sopra la zona dei gesti: (2400 − 2263 − 84 px) / 2,625. Con la tastiera aperta il campo si allunga fino al microfono e sta circa 8 dp sopra la tastiera. Invio prende il posto del microfono: disco viola di circa 88 px, cioè circa 33,5 dp (atteso 34). Con testo la barra diventa lilla (232,214,243); vuota torna neutra (243,243,245). A tastiera chiusa il campo torna separato. Catture 10–20; video `video/p1-barra-apertura-scrittura.mp4`. |
| 2 | Cronologia a pagina intera | **PASS** (comportamento), con il difetto D-A | La cronologia occupa tutta la pagina, in verticale e in orizzontale (31–33). La bozza resta intatta dopo la rotazione e dopo Indietro (34). «Nuova chat» svuota il campo. Aprendo la chat A dalla chat B, che aveva una bozza, il campo è vuoto e nessuna domanda parte da sola: nessun evento dopo il Tap (37–40). Il difetto D-A riguarda il «+», non la cronologia. |
| 3 | Menu «+» | **FALLITO in orizzontale** (D-B); PASS in verticale | In verticale, con una bozza di due righe, la bozza, Invio e «+»/«×» restano visibili mentre il menu si apre e si chiude (51–55; video `p3-menu-piu-due-righe.mp4` e `p3-menu-piu-chiusura.mp4`). Le icone sono Fotocamera (blu scuro), Foto (blu) e File (arancione). In orizzontale con tastiera e 4 righe di bozza, la bozza è già nascosta sotto la sfumatura della barra in alto (56). Aprendo il «+» il pannello si riduce a una striscia di circa 145 px che taglia le icone e quasi nasconde il «×» (57). Il pannello in sé non copre la bozza: la bozza era già nascosta prima. Fotocamera, Foto e File non sono mai stati scelti. |
| 4 | Copioni `lungo`, `strumento`, `errore` e registro `AriaHaptics` | **PASS** | `lungo`: il testo arriva a pezzi e la lista segue. Circa 32 FrequentTick a circa 100 ms l'uno dall'altro (16:42:30.056–33.599), poi ReplyReady alle 33.603 e nessun tick dopo. Toccando la risposta compaiono Copia, Condividi e Rigenera (61–65; video `p4-risposta-lunga.mp4`). `strumento`: riga «Ci ho lavorato meno di un secondo» e scheda «Richiesta inviata / Risultato dell'operazione»; eventi Tap, 2 FrequentTick, ReplyReady (66). `errore`: frase rossa, Riprova e Dettagli; eventi Tap, Error (67). |
| 5 | Copione `limite`: cronologia durante il conto | **FALLITO** (D-D) | Il conto «Riprovo fra 1 min 9 s · Annulla» si vede (71). Aprendo la cronologia e tornando, il conto **sparisce**: restano la frase, Riprova e Dettagli (72, 73). Alla scadenza non riprova di nascosto: dopo il WaitTick delle 16:44:13 non ci sono altri WaitTick né ReplyReady. |
| 6 | Impostazioni | **PASS con un difetto** (D-C) | «vibrazione», «permessi microfono», «modello» e «chiave» trovano la pagina giusta, e Indietro torna ai risultati con la ricerca intatta (82–95). **«cambio modello» non trova niente (88)**, mentre «cambiare modello» trova Modelli (90). La pagina Modelli mostra i loghi: Qwen, la «g» di Groq, OpenAI (96, 99). Il selettore del modello dalla chat mostra Qwen 3.8 27B (attivo), GPT-OSS 20B, «Tutti i modelli» e «Gestisci modelli» (104). «Gestisci modelli» apre Modelli; Indietro va all'indice e poi alla chat (105–107). «Trascrizione della voce» apre il foglio «Per la dettatura» con Whisper Large v3 (Groq), non vuoto (101, 101b). Il caso con solo OpenRouter non è riproducibile col copione. |
| 7 | Tema scuro e testo al 200% | **PASS**, con note | In scuro chat, «+», cronologia, menu di Aria, impostazioni e Modelli sono leggibili (110–116). Al 200% il menu «+» va in colonna e la cronologia diventa una lista. Note: suggerimenti quasi attaccati ai bordi (121) e segnaposto della ricerca troncato, «Cerca nelle impostazi…» (126). |
| 8 | TalkBack | **NV (verificato solo in parte)** | TalkBack era acceso, con il parlato in sovrimpressione (134, 135a). agent-device però attiva i comandi scavalcando TalkBack: un tocco attiva, e gli scorrimenti non spostano il fuoco (143). Inoltre il riquadro del parlato si mette proprio sopra la barra di scrittura e ne intercetta i tocchi (136, 144). Annunci sentiti davvero: «Modello della conversazione» quando si apre il selettore (141) e «PampAI debug» al ritorno (142). Nomi accessibili letti dall'albero: campo senza nome proprio, solo il suggerimento «Chiedi ad Aria»; «Invia»; «Parla»; il «+» si chiama **«Allega o scegli» sia chiuso sia aperto** (con la «×» il nome non cambia); il modello si chiama **«Modello: Qwen 3.8 27B, Qwen 3.8 27B»**, con il nome ripetuto. Inoltre TalkBack, appena torna all'app, mette il fuoco su tutta la fascia in alto (riquadro verde su tutta la larghezza, 135, 142), non sul singolo tasto. Da rifare a mano. |
| 9 | Variante prova (R8) | **PASS** | Ho disinstallato la debug, verificato che non ci fosse più e installato la prova. L'onboarding funziona: «Iniziamo», «Lo faccio dopo», chip, consenso, «Ho capito, accendi Aria» (150–155). Domanda col copione `testo` → risposta (157). Domanda col copione `lungo` → testo a pezzi, fine e chip «Impostazioni · chiavi» (159, 160). Menu di Aria, Impostazioni e Modelli a posto (162–164). Nessun crash né ANR. Nella prova i registri `AriaHaptics` e `Copione` non escono: R8 toglie i log. |

Registri (`log/logcat-sessione.txt`, `log/logcat-sessione-2.txt`):

- nessun `FATAL EXCEPTION` di `dev.pampa.pampai.debug`;
- un solo ANR, al primo avvio della debug (16:29:19, `Input dispatching timed out … FocusEvent`, `log/anr-primo-avvio-main.txt`, cattura 00). Il thread principale stava componendo `OnboardingRoute.kt:89` mentre la CPU era al 96%, occupata da Play Store e GMS dopo l'avvio dell'emulatore. Non si è ripetuto, quindi lo classifico come nota;
- il testo della chat non compare mai nei registri: ho cercato le bozze, le domande e le risposte di prova.

## Difetti visivi in tutta l'app

| ID | Classe | Dove | Cosa | Catture |
|---|---|---|---|---|
| D-B | **bloccante in orizzontale** | Chat, orizzontale con tastiera | Con 4 righe di bozza il campo scivola sotto la sfumatura bianca della barra in alto: si vede solo il bordo inferiore e il testo non si legge. Aprendo il «+» il pannello diventa una striscia di circa 145 px, copre il tasto Indietro, taglia le icone e lascia il «×» quasi nascosto. | `shots/56-orizz-tastiera-bozza4.png`, `shots/57-orizz-tastiera-menu-piu.png` (a confronto `59-orizz-tastiera-chiusa-bozza4.png`) |
| D-A | da correggere | Chat, dopo la cronologia | Se si ruota il telefono con la cronologia aperta e poi si torna con Indietro, il «+» diventa un disco bianco senza segno e sparisce dall'albero accessibile. Il tocco funziona ancora, e il segno ricompare dopo aver aperto e chiuso il menu. Riprodotto due volte; senza rotazione non succede. | `shots/34-…`, `37-…`, `38-…`, `40-chat-A-riaperta.png`, `41-chatA-bozza-piu.png`, `49-ritorno-dopo-rotazione-cronologia.png`, `50-ritorno-dopo-5s.png` (controllo: `45-ritorno-cronologia-1/2.png`, `46`, `47`) |
| D-D | da correggere | Chat, copione `limite` | Il conto «Riprovo fra … · Annulla» sparisce dopo un passaggio dalla cronologia. Al suo posto restano Riprova e Dettagli e non c'è più modo di sapere quando riproverebbe. Il collaudo precedente lo considerava «come da § 11.2» quando si esce dalla chat: va deciso se il passaggio dalla cronologia conta come uscita. | `shots/71-limite-conto.png`, `72-limite-cronologia.png`, `73-limite-ritorno.png` |
| D-C | da correggere | Impostazioni, ricerca | «cambio modello» non trova niente; «cambiare modello» trova Modelli. Manca il sinonimo. | `shots/88-cerca-cambio-modello-risultati.png`, `90-cerca-cambiare-modello-risultati.png` |
| D-E | da correggere | Testi | Apostrofo al posto dell'accento: «Aria e' spenta: accendila», «Non c'e' nessun server» nel consenso, «cosi'» in Voce e assistente. | `shots/03-chat-vuota-aria-spenta.png`, `152-prova-chat.png`, `153-prova-consenso.png`, `83-voce-assistente.png` |
| D-F | da correggere (accessibilità) | Barra di scrittura | Il «+» si chiama «Allega o scegli» anche quando è aperto e mostra la «×»: manca lo stato aperto/chiuso o un nome come «Chiudi». Il tasto del modello si annuncia «Modello: Qwen 3.8 27B, Qwen 3.8 27B», con il nome due volte. | albero accessibile; `shots/52-menu-piu-aperto.png`, `141-tb-modello.png` |
| N-1 | nota | TalkBack | Il primo fuoco di TalkBack prende tutta la fascia in alto, non il singolo tasto Indietro o il modello. | `shots/135-tb-chat.png`, `142-strip.png` |
| N-2 | nota | Chiavi e privacy | I campi delle chiavi sono grigi pieni (#c8c8c8) e sembrano disattivati. Mancano i loghi dei servizi (P-72, già noto). | `shots/92-chiavi-privacy.png`, `93-chiavi-privacy.png` |
| N-3 | nota | Foglio «Per la dettatura» | Dietro il foglio si vede testo sfocato che disturba. | `shots/101-trascrizione-voce.png`, `101b-trascrizione-zoom.png` |
| N-4 | nota | Ricerca «trascrizione» | Trova Modelli predefiniti e Ordine dei servizi, ma non Voce e assistente come dice la tabella del documento. | `shots/98-cerca-trascrizione-risultati.png` |
| N-5 | nota | Tema scuro | Il menu «+» aperto lascia passare strisce rosse del testo d'errore che sta sotto. | `shots/111-scuro-menu-piu.png` |
| N-6 | nota | Voce e assistente | Nella riga Microfono, «Consenti» è testo grigio e non sembra un tasto. | `shots/83-voce-assistente.png`, `86-permessi-microfono-apre.png` |
| N-7 | nota | Menu di Aria, selettore del modello | I due menu coprono il proprio tasto di apertura. | `shots/80-menu-aria.png`, `104-selettore-modello.png`, `141-tb-modello.png` |
| N-8 | nota | Cronologia in orizzontale | Le schede hanno molto spazio vuoto. | `shots/32-cronologia-orizzontale.png` |
| N-9 | nota | Azioni sotto la risposta | Le icone di Copia, Condividi e Rigenera sono chiare e hanno poco contrasto. | `shots/65-lungo-azioni.png` |
| N-10 | nota | Testo al 200% | Suggerimenti quasi attaccati ai bordi; segnaposto «Cerca nelle impostazi…» troncato. | `shots/121-200-scuro-chat-vuota.png`, `126-200-scuro-impostazioni.png` |
| N-11 | nota (ambiente) | Primo avvio della debug | ANR una volta sola, con la CPU occupata dall'avvio dell'emulatore. | `shots/00-anr-primo-avvio.png`, `log/anr-primo-avvio-main.txt` |

Non sono difetti dell'app: il suggerimento di Gboard «See more features» sopra il «+» viene dalla tastiera. Le parole senza accento dentro le risposte (per esempio «perche'») vengono dal testo del copione.

Video: i fogli di fotogrammi `video/fr/p1-sheet.png`, `p3-sheet.png` e `p3b-sheet.png` sono stati guardati a mano. L'analisi con Neon non è stata fatta.

## Incidente durante il collaudo

Alle 17:56 circa l'emulatore si è spento da solo: il processo in background che lo teneva acceso ha raggiunto il limite di 30 minuti dello strumento. Il lucchetto è rimasto mio per tutto il tempo. Ho riavviato `Medium_Phone` con gli stessi parametri (`-gpu host -memory 4096 -cores 2 -no-snapshot-save`) e ho verificato che le impostazioni cambiate e l'app installata ci fossero ancora. La bozza «Bozza al duecento per cento», che era solo nel campo, è andata persa con l'app chiusa a forza: l'ho annotato, ma non lo considero un difetto. Il registro continua in `log/logcat-sessione-2.txt`.

Prima del collaudo, alle 17:25:34, un altro emulatore `Medium_Phone` senza finestra e senza lucchetto era già acceso. L'ho spento e riavviato sotto il mio lucchetto. Al rilascio, alle 18:09:35, il lucchetto è stato preso subito da `f56-passo-a-device`, cioè `review-captures.ps1` della revisione F5.6 di Pampa mail, che ha avviato il suo emulatore senza finestra. Quell'emulatore non è mio e l'ho lasciato acceso.

## Ripristino

Verificato alla fine; il confronto è in `log/impostazioni-prima.txt` e `log/impostazioni-dopo.txt`.

- Copione `spento` («il servizio torna quello vero; chiave finta tolta»).
- TalkBack spento: `enabled_accessibility_services` null, `accessibility_enabled` 0, nessun servizio collegato. Nelle impostazioni di TalkBack ho rispento «Display speech output» e riacceso «Speak usage hints», che avevo spento durante la prova.
- Impostazioni di sistema come all'inizio: navigazione a gesti, `font_scale` 1.0, tema chiaro, rotazione automatica 1 / `user_rotation` 0, 1080x2400 con densità 420, animazioni 1,1,1, vibrazione al tocco 1, tastiera Gboard LatinIME (agent-device aveva messo la sua), `show_ime_with_hard_keyboard` 0.
- `adb uninstall --user 0 dev.pampa.pampai.debug`: Success; `pm list packages dev.pampa` è vuoto.
- `device_close` (local / emulator-5554) fatto.
- Registro continuo fermato con lo spegnimento.
- Emulatore spento con `emu kill`, senza salvare lo stato (`-no-snapshot-save`).
- Lucchetto rilasciato: `emu-lock.ps1 -Release -Name pampai-design-qa` ha risposto «rilasciato».
