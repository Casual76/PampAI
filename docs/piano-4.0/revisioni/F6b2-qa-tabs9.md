# F6b2 · Collaudo sul Galaxy Tab S9 (`R52X50DKRBW`), commit `4681303`

Data: 13 dicembre 2026, dalle 04:26 alle 05:05 (ora del PC e del tablet, uguali). Tablet libero dalle 01:47 per il VIA
dell'orchestratore dell'engine. Nessun comando è andato a `RFCY61FZDHW` o a `emulator-5554`: ogni `adb` aveva `-s R52X50DKRBW`.
Copia di lavoro `D:\t3-worktrees\pampai\f12-6b2` solo letta. Nessuna build, nessun commit, nessuna modifica al codice.

APK, con lo SHA-256 ricalcolato prima di ogni installazione, uguale all'atteso:

| Variante | File | SHA-256 | Pacchetto |
|---|---|---|---|
| base Room v14 | `aria-android\qa-design3\apk\app-debug-884415c.apk` | `7d52a3d4…f97a24b8` | `dev.pampa.pampai.debug` 11, `1.4.0` |
| debug `.6b2` | `consegna\app-debug-4681303.apk` | `ce30e754…16892` | `dev.pampa.pampai.debug` 11, `1.4.0` |
| prova (R8) | `consegna\app-prova-4681303.apk` | `1bbfa3a7…dc699b5` | `dev.pampa.pampai.debug` 11, `1.4.0-prova` |

**Prima di installare:** `dev.pampa.pampai.debug` **non era installato** (nessun uninstall da fare, nessun dubbio sui dati di Alessio).
Risposte solo dal servizio finto (copioni `testo`, `codice`, `varianti`, `lungo`, `limite`, alla fine `spento`; **mai `link`**).
`testo` e `lungo` non mostrano link: `lungo` ha solo il chip «Impostazioni · chiavi», non toccato.

Cartelle in `D:\pampai-build\f12-6b2\qa-tab\`: `shots\` (97 catture, fogli di sintesi in `shots\fogli\`, ritagli in `shots\small\`),
`video\` (V1, P-81, D-H e fotogrammi in `video\fr\`), `log\` (registri, impostazioni, conteggi, script), `db\` (copie del database:
`prima\`, `dopo\`, `errore\`, `analisi\`, solo dati dei copioni).

## Esito per passo

| # | Passo | Esito | Perché |
|---|---|---|---|
| M | Migrazione 14 → 15 | **FALLITO** (D-G1, grave) | **I dati migrano giusti**: prima `user_version` 14, dopo 15; `pampai.db.v14-backup` c'è (v14, 2 conversazioni, 8 messaggi); `integrity_check` = ok e `foreign_key_check` vuoto prima e dopo; `forkedFromId INTEGER DEFAULT NULL` e `forkedFromTitle TEXT DEFAULT NULL`, NULL sulle due righe; tutte le tabelle con gli stessi conteggi; `conversations` (colonne v14) e `messages` (8 righe) identiche riga per riga (`log\migrazione-esito.txt`). Le due chat si aprono come prima (m17, m18), il cassetto C0 è giusto. **Ma** dopo `am force-stop` il primo avvio a freddo successivo si ferma su «Non riesco ad aprire le conversazioni … WAL non valido: firma WAL non riconosciuta (0x0)» (a1-00, a1-01). Vedi D-G1. |
| A0 | Preparazione | **PASS** | Lette all'inizio: `animator_duration_scale` 1, `font_scale` 1.0, `haptic_feedback_enabled` 1 (`log\impostazioni-prima.txt`). In più, solo lette: tastiera predefinita `dev.pampa.keyboard/.ime.FluidKeyboardService`, accessibilità, schermo acceso (`log\impostazioni-extra-prima.txt`). |
| A1 | La riga | **PASS** | Nessuna riga a riposo (a1-05, a1-06). Il tocco apre la riga sull'ultima (C1), poi sulla prima (C2) e sulla seconda (a1-07): sempre una sola riga. Copia · Leggi · Rigenera ▾ · Condividi · ⋯. Pressione lunga (C3): Copia come testo semplice, Leggi ad alta voce, Nuova chat da qui, Seleziona testo; anteprima sollevata con i margini (N-A dell'emulatore qui non si vede). Contrasto delle cinque icone 7,50:1 su (254,254,255) (`log\contrasto-C1.txt`). Nessun pollice. |
| A2 | Il codice | **PASS** | Bolla (C4): blocco e codice in linea interi, chip «Apri Meteo» senza marcatore. Tre paste nel campo di PampAI (C5, C6, C7; `log\incolla-*.txt`, `log\conteggi-paste.txt`): `np.array([[1, 2]])` 2, 2 e 1 volta; `grid[[0]]` e `[[0] * 3 for _ in range(3)]` interi in tutte e tre; `[[apri` 0; U+2060 0; le due righe vuote fra le funzioni ci sono. «Copia» dà il Markdown coi recinti, «testo semplice» li toglie. |
| A3 | Le varianti | **PASS** | Menu (C8): Di nuovo, Più breve, Più dettagliata, Più semplice, Più formale; niente «Chiedi a…», niente «Pensa di più». Versioni 2/2 … 6/6 con la prima riga giusta («di nuovo», «più breve», «più dettagliata», «più semplice», «più formale»; C9, a3-03…a3-07). ‹ porta a 5/6 «più semplice», › torna a 6/6 (a3-08, a3-09). Video V1 (`video\V1-variante.mp4`). |
| A4 | Leggi | **PASS** | `AriaVoce` (`log\A4-voce.txt`): `inizio risposta=25 frasi=36 codice_saltato=1` tre volte, poi `fermata motivo=tasto`, `fermata motivo=campo` (tasto «Zitta» nel campo, a4-07, a4-08), `fermata motivo=uscita` (Home, ritorno dopo 5 s, a4-10). Il tasto torna sempre «Leggi» (C10 durante). `FrequentTick` solo durante l'arrivo della risposta (04:52:18–23), nessuno durante le letture. |
| A4+ | D-1: «Leggi» alla prima lettura | **PASS** | Prima lettura dopo l'avvio dell'app, risposta breve: `inizio` 04:51:39,996, `fine` 04:51:50,343; dopo 9 s il tasto è di nuovo «Leggi» (a4-D1-01, a4-D1-02; `log\registri-A.txt`). |
| A4+ | P-81: scorrimento sulla risposta | **PASS** per il gonfiamento, **NV** per il sobbalzo | Video `video\P81-scorrimento.mp4`: tre trascinamenti che partono dal testo della risposta lunga. Margini sinistro e destro del testo fermi in tutti i 401 fotogrammi a 30 fps (13 e 383 su 400 px; `video\fr\p81-margini.txt`): la risposta **non si gonfia**. Il sobbalzo non l'ho potuto misurare: i paragrafi sono tutti uguali e i fotogrammi della registrazione hanno strappi (`video\fr\p81-inizio-pan.png`). Da guardare a occhio. |
| A5 | Nuova chat da qui | **PASS**, ma **non sulla chat migrata** | Fatto su una chat dell'archivio nuovo (dopo D-G1 la chat migrata non si apriva più). Prima della copia ho scelto **GPT-OSS 20B** per la chat di partenza (a5-02). Seconda risposta → ⋯ → «Nuova chat da qui»: la copia ha le due domande e le due risposte, non la terza; notifica «Nuova chat: riparti da qui.» (C11); barra col titolo uguale «Domanda A1 uno», segno del ramo, «Continuata da «Domanda A1 uno»», **modello GPT-OSS 20B come la partenza** (C11b). Domanda nuova nella copia; il segno apre l'originale, intatto (a5-07). Cassetto: segno sulla riga della copia, testo delle altre righe non spostato (C12). Rinominata «Copia rinominata»: segno e «Continuata da» restano (C13). Cancellata l'originale: «Continuata da «Domanda A1 uno»» resta, il segno c'è ma è spento («La chat di partenza è stata cancellata.», `[disabled]`), il tocco non apre niente (C13b e C13c uguali). Cancellata la copia. Nessun crash. Nota N-T1 sull'Indietro. |
| A6 | Seleziona testo | **NV** (tagliato per il tempo), foglio **PASS** | La selezione col dito e la pasta non le ho fatte. Il foglio (C14): margini laterali (circa 16 dp), si scorre (`scroll-area`), «Copia tutto» e «Chiudi» finiscono a y≈2502, sopra la barra di navigazione (2528–2560); entrano di circa 10 px nella fascia dei gesti obbligatori (2492–2560). «Chiudi» lo chiude. |
| N-15 | Riprovo dopo il limite | **PASS** | «Groq ha raggiunto il limite al minuto.», «Riprovo fra 1 min 11 s · Annulla», Riprova, Condividi, Dettagli (a9-01). Alla scadenza arriva «Risposta di prova dopo il limite…» **senza** «2/2» e senza frecce (a9-03; nessun nodo `n/n` nell'albero). `AriaHaptics`: un `Error`, un `WaitTick` alla ripartenza, poi la risposta (`log\N15.txt`). |
| D-H | Tre invii | **PASS** | Video `video\DH-tre-invii.mp4`, griglie a 10 fps `video\fr\dh-griglia.png` e `dh-griglia-2.png`. In tutti e tre: Invia viola → freccia grigia → Stop grigio (circa 300 ms) → Stop pieno → a fine corsa microfono. Mai il microfono fra l'invio e lo Stop. |
| A7 | Variante prova (R8) | **PASS** | Installata sopra la `debug` (`1.4.0-prova`, `flags=0x0`, i dati restano). Avvio a freddo pulito (C15a). Una variante «Più semplice» → 2/2 col testo giusto (C15). «Nuova chat da qui» → copia con la versione mostrata, segno, «Continuata da «Domanda prova R8»», modello GPT-OSS 20B (a7-02). `logcat` (`log\logcat-prova.txt`, 27.759 righe, e `log\logcat-sessione.txt`, 264.731 righe dalle 04:27:40): nessun `FATAL EXCEPTION`, `am_crash`, `am_anr`/`ANR in` di `dev.pampa.pampai.debug`; nessun testo della chat (cercate 17 frasi di domande e risposte: 0 righe). |

## Difetti

| ID | Classe | Dove | Cosa | Catture e file |
|---|---|---|---|---|
| D-G1 | **grave** (blocca l'app dopo l'aggiornamento) | migrazione 14 → 15 + `DatabaseSafety.guardWalBeforeRead` (`core-assistant/…/di/DatabaseSafety.kt:385–401`, controllo a `:667–683`) | Dopo la prima sessione della `.6b2` (migrazione v14 → v15 alle 04:32:02, copia `pampai.db.v14-backup` fatta) e un `am force-stop`, l'avvio a freddo successivo (04:33:34) si ferma: «Le conversazioni salvate sono rovinate … (causa: WAL non valido: firma WAL non riconosciuta (0x0) · copia grezza in pampai.db.v15-grezza-1797132814635)». «Riprova» dà lo stesso errore (04:34, 04:35, a1-02). **Il database non è rovinato:** il file principale è v15, `integrity_check` ok, righe identiche alla v14. Il `-wal` lasciato dalla sessione v15 è strano: **417.792 byte = 102 × 4096** (un WAL vero è 32 + n × 4120, come quello della v14 e quello dell'archivio nuovo, 420.272), i primi 16 byte a zero (firma, versione, pagina, sequenza), i byte 16–31 (sale e checksum) **uguali a quelli del WAL v14 di prima**, i byte 32–4095 a zero, e da 4096 in poi dati con entropia 8,0 bit/byte (casuali, nessuna pagina del database). Il `-shm` dice `mxFrame 0`, sale a zero: per SQLite il WAL è vuoto e lo ignorerebbe; la guardia di PampAI invece ferma tutto. Nel registro della sessione v15, durante la copia di sicurezza: `SQLiteLog: (10) POSIX Error : 9 SQLite Error : 3850` e `LOCK : Getting lock (4) failed due to (9)` quattro volte (04:32:02,349–,518), poi «copia di sicurezza della versione 14», poi «DB version upgrading from 14 to 15». **Riprodotto senza migrazione: no.** Sull'archivio nuovo (`pampai-2.db`, già v15) una domanda, `force-stop` e riapertura vanno bene: WAL con firma `377f0682`, lungo 420.272 (r01, r02). Quindi è legato alla sessione con la migrazione e la copia di sicurezza, su Samsung Android 17 (il SQLite di Samsung: `Database keying operation`, i `POSIX Error 9`). Chi scrive quei byte non l'ho trovato: il codice di `DatabaseSafety` dice che l'originale non si apre mai in scrittura (`copyBeforeMigration`, `:447–470`). Da chiarire con una prova che rifà M e confronta il `-wal` subito dopo la migrazione, prima e dopo `force-stop`. Uscita usata: «Ricomincia con un archivio nuovo» (a1-03, a1-04): l'archivio vecchio resta da parte in `pampai.db`, e gli altri passi sono andati sull'archivio nuovo. | `shots\a1-00-riposo.png`, `a1-01-errore-prima-riprova.png`, `a1-02-dopo-riprova.png`, `a1-03…a1-04`; `db\prima\`, `db\dopo\`, `db\errore\` (anche la copia grezza dell'app); `log\errore-wal-logcat.txt`, `log\sessione-v15-db.txt`, `log\databases-*.txt` |
| N-T1 | nota (navigazione) | segno del ramo nella barra | Il segno apre la chat di partenza, ma poi **Indietro esce dall'app** (alla Home) invece di tornare alla copia. Il copione del brief dice «apre l'originale, e indietro». | `shots\a5-07-originale-dal-segno.png` (la Home non l'ho catturata) |
| N-T2 | nota (accessibilità, da confermare) | barra di scrittura con una risposta molto lunga | Con la risposta di `lungo` sullo schermo, l'albero accessibile letto da `agent-device` (`snapshot -i`) non riporta né il campo, né «+», né il tasto «Zitta»/microfono; con risposte brevi sì. Può essere un limite dello strumento (il nodo della risposta ha un'etichetta lunghissima), ma se TalkBack vede lo stesso albero il campo non si raggiunge. Da guardare sull'emulatore con TalkBack. | `shots\a4-07-composer-lettura.png`, `a8-dh-dopo.png` |
| N-T3 | nota | riga delle azioni sull'ultima risposta lunga | Se la pagina non è in fondo, il tocco sull'ultima risposta apre la riga **sotto il campo**, fuori dalla vista, e la pagina non scorre per mostrarla. | `shots\a4-03-dopo-ferma.png`, `a4-05-riga-lungo.png` |
| N-T4 | nota | anteprima della pressione lunga col codice | Nell'anteprima sollevata la riga `return [[0] * 3 for _ in range(3)]` arriva al bordo destro del blocco di codice. | `shots\a2-06-menu-codice.png` |
| N-T5 | nota | contatore del copione | Ogni variante consuma due risposte del copione (risposta 3, 5, 7, 9, 11): forse un'altra chiamata (titolo o simile) per ogni Rigenera. Solo un'osservazione. | `shots\a3-03…a3-07` |

Non sono difetti dell'app:
- dopo «Copia», Samsung mostra «Copiato nei dispositivi connessi.» (`shots\a2-02-dopo-copia.png`, ritaglio `small\crop-toast.png`): il sistema del tablet condivide gli appunti con gli altri dispositivi di Alessio. Erano solo testi dei copioni, ma va saputo: **gli appunti del Tab arrivano agli altri dispositivi collegati**;
- la pressione lunga sul campo apre il menu di sistema «Incolla · Compilazione automatica» (a2-03): ho toccato solo «Incolla», mai il riempimento automatico;
- il messaggio «Un consiglio … svelta, equilibrata o accurata?» sotto la risposta di `codice`: è un suggerimento dell'app, non toccato;
- «e'», «cosi'», «perche'» nei testi: vengono dai copioni.

## Analisi visiva di tutte le catture

Ho guardato tutte le 97 catture sui cinque fogli `shots\fogli\foglio-1..5.png` e le più importanti a grandezza piena; i tre video coi fotogrammi in `video\fr\`. **L'analisi con Neon non è stata fatta** (tempo della finestra).

- **Onboarding e consenso** (m01–m05): pulito; «Lo faccio dopo, dalle impostazioni», poi «Aria è spenta: accendila» e il consenso con «Ho capito, accendi Aria». Accenti giusti.
- **Errore del database** (a1-00…a1-04): la pagina d'errore è chiara, centrata, con «Riprova» e «Ricomincia con un archivio nuovo»; la conferma spiega che le conversazioni restano in `pampai.db`; dopo, la notifica «Archivio nuovo». Il testo d'errore mostra il nome del file grezzo (`pampai.db.v15-grezza-1797132814635`): per una persona è tecnico, ma utile per il supporto.
- **Chat e riga** (C1, C2, a1-07, a3-*): riga allineata sotto la risposta, icone allo stesso passo, frecce ‹ n/n › a sinistra sotto la risposta. Contrasto 7,50:1.
- **Menu** (C3, C8, a2-06, a5-01, a7-01): menu dell'engine con lo sfondo sfocato, voci intere, icone a destra; anteprima sollevata con i margini. N-T4.
- **Codice** (C4–C7): blocco con le due righe vuote, codice in linea con fondo, chip separato; il campo cresce con le paste e resta leggibile.
- **Nuova chat da qui** (C11–C13c, a5-*, a7-02): barra col titolo al centro, «Continuata da …» sotto in grigio, segno del ramo nel suo cerchio accanto al selettore del modello; spento è più chiaro. Nel cassetto il segno sta prima di «…» senza spostare le righe. La notifica copre per qualche secondo il titolo (C11): normale.
- **Leggi** (C10, a4-*): il tasto della riga diventa un quadrato (Ferma); nel campo compare l'altoparlante barrato («Zitta»). Nessun salto della pagina.
- **Errore e riprovo** (a9-*): testo rosso, conto viola, «Annulla», «Riprova», Condividi, «Dettagli». La risposta arrivata dopo sta da sola, senza frecce.
- **Foglio Seleziona testo** (C14, a6): margini giusti, tasti sopra la barra di navigazione (il D-2 dell'emulatore al 100 % qui non si vede; al 200 % non provato, il Tab non cambia impostazioni).
- **Cassetto** (C0, C12, a5-09…a5-11, m11–m15): pagina laterale a sinistra sul tablet, chat aperta evidenziata, conferma «Eliminare la conversazione?» chiara, dialogo «Rinomina» con «Annulla» e «Salva».
- **Variante prova** (C15a, C15, a7-*): uguale alla debug.
- **Video**: V1, il cambio di versione è netto; D-H come sopra; P-81 senza gonfiamento. Strappi nei fotogrammi di P-81 dovuti alla registrazione a 120 Hz, non all'app (non si vedono nelle catture ferme).

## Incidenti durante il collaudo

- **Due «Indietro» finiti alla Home.** Con la tastiera già chiusa, l'Indietro che usavo per chiuderla ha portato fuori dall'app (04:41 e 04:54). La prima volta un tocco pensato per «Incolla» è finito sull'angolo in alto a sinistra della Home senza effetto; la seconda uno scorrimento ha aperto l'elenco delle app. **Nessuna app di Alessio aperta o toccata.** Le due catture con la Home e l'elenco delle app le ho **cancellate** (mostravano dati personali: calendario, registro, meteo). Da lì ho controllato la tastiera prima di ogni Indietro.
- **Il sottomenu «Strumenti»** del «+» aperto per sbaglio (a8-stato): richiuso con il suo «Indietro», nessuna scelta cambiata.
- **Il primo video D-H** è partito senza invii (il campo non c'era nell'albero, N-T2): cancellato e rifatto in una chat nuova.
- **Il segnaposto della registrazione** `agent-device-recording-active.json` era rimasto in `/sdcard` (scritto da `agent-device` alle 04:58, `"showTouches":true` nel file): letto e cancellato. `show_touches` è `null` (mai impostato), `pointer_location` 0.
- La tastiera predefinita non è mai cambiata (controllata dopo il primo `fill` e alla fine). L'aiutante `com.callstack.agentdevice.snapshothelper` c'era già prima: lasciato.

## Ripristino

Fatto alle 05:03–05:05 e verificato:

- copione `spento` («il servizio torna quello vero; chiave finta tolta»);
- `adb -s R52X50DKRBW uninstall --user 0 dev.pampa.pampai.debug`: **Success**; `pm list packages --user 0 dev.pampa.pampai.debug` vuoto. La v15 non resta sul tablet. I pacchetti `dev.pampa.*` sono gli stessi dell'inizio; `dev.pampa.pampai` non toccato (ultimo aggiornamento 12/12 10:33);
- le tre impostazioni rilette **uguali**, anche dopo `device_close`: `animator_duration_scale` 1, `font_scale` 1.0, `haptic_feedback_enabled` 1 (`log\impostazioni-prima.txt`, `-dopo.txt`, `-dopo-close.txt`); uguali anche tastiera predefinita, metodi di input, accessibilità, schermo acceso (`log\impostazioni-extra-*.txt`);
- nessun file mio sul tablet: `/sdcard` (con `Download`, `Pictures`, `Movies`) e `/data/local/tmp` uguali all'inizio (`log\sdcard-*.txt`, `log\tmp-*.txt`), dopo aver tolto il segnaposto di `agent-device`;
- `device_close(R52X50DKRBW, shutdown=false)` fatto;
- la repo principale ha solo i due file non tracciati che c'erano già.

**Tablet libero.**
