# F6b2 · Collaudo finale lampo sull'emulatore (commit `b2af9d9`, ramo `f12/6b2-azioni`)

Data: 13 dicembre 2026, dalle 06:47:55 (lucchetto preso) alle 07:11 (lucchetto rilasciato), ora del PC. L'emulatore segnava un'ora in meno, e i registri usano la sua ora (05:48 → 06:10).

**Dispositivo.** Solo l'emulatore `Medium_Phone` (`emulator-5554`, 1080x2400, densità 420, navigazione a gesti), sotto il lucchetto `pampai-6b2-finale`.
- Al mio turno era acceso con 2 GB (`MemTotal 2.013.368 kB`, lasciato da `f56-g1-c4`). L'ho spento con `emu kill` e riacceso staccato, con `Start-Process` e `-gpu host -memory 4096 -cores 2 -no-snapshot-save` (`MemTotal 4.009.232 kB`).
- Nessun comando è andato a `R52X50DKRBW` o `RFCY61FZDHW`. Il pacchetto `dev.pampa.pampai` non è stato installato, aperto o toccato. La copia di lavoro (`32a7c2e`, che contiene `b2af9d9`) è stata solo letta.
- Le risposte sono arrivate solo dai copioni (`testo`, `lungo`, `varianti`): nessuna chiave vera.

**APK.** Lo SHA-256 l'ho ricalcolato prima di ogni installazione, ed era uguale a quello atteso:

| Variante | File | SHA-256 | Installata |
|---|---|---|---|
| base Room v14 | `aria-android\qa-design3\apk\app-debug-884415c.apk` | `7d52a3d4…f97a24b8` | `install --user 0` |
| debug | `f12-6b2\consegna\app-debug-b2af9d9.apk` | `4172d5a3…85851103` | `install -r --user 0` sopra la base |
| prova (R8) | `f12-6b2\consegna\app-prova-b2af9d9.apk` | `435012b8…caea9e300e` | `install -r --user 0` sopra la debug (`1.4.0-prova`) |

**Cartelle** (in `D:\pampai-build\f12-6b2\qa-finale\`): `shots\` (ogni tocco ha la cattura `‹nome›-prima.png` o la cattura del passo prima), `log\` (registri, script, alberi accessibili), `db\b2-lingua-it\` (il file della prova 2b).

## Esito per punto

| # | Punto | Esito | Perché |
|---|---|---|---|
| 1 | Migrazione e D-G1 | **PASS** | Sulla v14: onboarding con «Lo faccio dopo», consenso accettato, due chat col copione `testo` («Prima domanda di prova finale», «Seconda chat di prova finale»), poi `force-stop` (`-wal` 420.272 B, m01…m11). `install -r` della debug, avvio, le due chat aperte dal cassetto **senza domande** (p1-02…p1-05), `force-stop`, due avvii a freddo (p1-freddo1, p1-freddo2). Nessuna pagina d'errore, le chat si aprono. `PampaiDatabase` (`log\p1-PampaiDatabase.txt`): `copia di sicurezza della versione 14`; `configura 1` col `-wal` v14 valido (`377f0682…`, 420.272 B); `dopo la migrazione 14 → 15`; **`configura 2`: `-wal 0 B`, intestazione vuota**; `Room aperto` con `-wal 0 B`. **Nessuna riga `TRUNCATE`**: sul SQLite AOSP la chiusura di androidx ha già tolto il WAL, quindi il passo 6 non ha niente da fare (come nel § 12.5b A). Dopo il `force-stop` il `-wal` è a 0 byte (`log\p1-ls-dopo-migr.txt`); i due avvii a freddo hanno solo le righe `file […]`, senza avvisi. |
| 2 | D-G1 caso B | **PASS** (con una nota sull'atteso) | `force-stop`, tolti `-wal` e `-shm`, poi i tre file di `qa-tab\db\errore\` con `exec-in run-as … cat >`: dimensioni 368.640 / 417.792 / 32.768 e SHA-256 uguali agli originali (`log\p2-ls-prima.txt`). Avvio a freddo (`log\p2-PampaiDatabase.txt`): due righe **«il WAL di pampai.db non e' un WAL (firma WAL non riconosciuta (0x0)) ma non ha frame da perdere: SQLite lo ignora, si apre»**, la copia grezza `pampai.db.v15-grezza-1797141193907` col suo `-wal`. Nessuna pagina d'errore (p2-01). Nel cassetto ci sono le due chat del collaudo del Tab, «Chat rinominata di prova» e «Domanda migrazione uno» (p2-02). Nessuna riga «frame col sale». **«TRUNCATE fatto» qui non compare**, e non può comparire: sull'emulatore la lingua dell'archivio (`it_IT`) è diversa da quella dell'app (`it`), quindi Android scrive aprendo e la prima scrittura riscrive l'intestazione (in `configura 1` il `-wal` ha già `377f0682…`). Il passo 6 trova un WAL valido e non lo tocca, come nel § 12.5b B. **2b, la prova vera del passo 6** (come il B2 del § 12.5b): una copia del `pampai.db` del Tab con `android_metadata` = `it` (`log\lingua_it.py`, Python `-I`, solo sulla copia, `db\b2-lingua-it\`), più il `-wal` e il `-shm` del Tab. Avvio a freddo (`log\p2b-PampaiDatabase.txt`): «non ha frame da perdere … si apre» (2 volte), copia grezza `…-1797141282162`, `configura 1` e `Room aperto` col `-wal` ancora senza firma (417.792 B), poi **«dopo l'apertura il -wal di pampai.db non era un WAL (firma WAL non riconosciuta (0x0)): punto di controllo TRUNCATE fatto, ora 0 byte»** e `file [WAL svuotato]` con `-wal 0 B`. Le due chat nel cassetto (p2b-02). `force-stop`: `-wal` 0 B; avvio a freddo pulito (`log\p2b-riapertura.txt`, solo righe `file […]`; p2b-03). Quindi il controllo nuovo dei frame col sale **non blocca** il caso del Tab. |
| 3 | D-3 | **PASS** (con due note) | Pressione lunga sulla seconda risposta di «Domanda migrazione uno», poi «Nuova chat da qui» (p3-02, p3-03). In cima alla copia, sopra il primo messaggio, c'è la riga piccola centrata col segno del ramo: **«Continuata da «Domanda migrazione uno»»** (p3-04). Il tocco sulla riga apre la partenza, con le tre domande (p3-05). Cancellata la partenza dal cassetto (p3-08…p3-10), nella copia la riga resta e il segno della barra è spento («… La chat di partenza è stata cancellata.», `disabled`). Un tocco sulla riga non fa niente: catture prima e dopo identiche sotto la barra di stato (p3-12-orfana-prima/-dopo). Nella chat temporanea la riga dice **«Temporanea»** (albero: «Domanda temporanea finale, temporanea»). La copia della temporanea dice **«Temporanea · Continuata da «Domanda temporanea finale»»** (p3-18). **L'albero accessibile** (`log\p3-snap-copia.json`): un nodo con la descrizione **«Domanda migrazione uno, continuata da «Domanda migrazione uno»»** (temporanea: «…, temporanea, continuata da «…»»). Che sia un'intestazione l'albero di `agent-device` non lo dice: **NV**, come il parlato vero. Note N-1 e N-2 sotto. |
| 4 | N-E | **PASS** | Dalla copia, la riga apre la partenza e Indietro **torna alla copia** (p3-05 → p4-02). Lo stesso col segno del ramo nella barra (p4-03 → p4-04). Un secondo Indietro dalla copia esce al launcher (p4-05), com'è giusto. |
| 5 | N-T3 | **PASS** | Copione `lungo`, una domanda; tocco sull'ultima risposta lunga. **Senza tastiera**: la pagina scorre e la riga delle azioni sta sopra il campo (p5-03). **Con la tastiera aperta** (Gboard): la riga sta sopra il campo, che sta sopra la tastiera (p5-07 → p5-08-tastiera). **Con la pagina non in fondo** (la fine della risposta sotto il campo, p5-10-non-in-fondo): dopo il tocco la riga va da y 1987 a 2113, sopra il campo che parte da y 2137 (p5-11). **Con «Riduci animazioni»** (le tre scale a 0) e la pagina non in fondo: la riga a y 1990–2116, sopra il campo, con un salto (p5-13-ridotte-prima/-aperta). Le scale le ho rimesse subito a 1, 1, 1. |
| 6 | N-H | **PASS** | Testo al 200 %: con la densità 420 «Copia tutto» sta su una riga, i due tasti sono alti 126 px (p6-02). Con la densità a 560, il caso del collaudo di prima, «Copia tutto» va su due righe e **i due tasti sono alti uguali, 276 px, con lo stesso bordo alto** (y 1998; `log\p6-05.json`, p6-05). Nota N-3. |
| 7 | Regressioni | **PASS** | **La riga delle azioni**: Copia · Leggi · Rigenera ▾ · Condividi · ⋯ (p7-02). **Rigenera ▾**: le cinque voci (p7-03); «Più breve» dà «Versione: più breve», 2/2, con «Versione precedente» attiva e «successiva» spenta (p7-04). **Leggi e Ferma**: il tasto passa a «Ferma la lettura» e poi torna «Leggi ad alta voce»; `AriaVoce`: `inizio risposta=21 frasi=5 codice_saltato=1`, poi `fermata motivo=tasto` (`log\p7-AriaVoce.txt`). **Condividi**: il sistema apre la configurazione di Quick Share, chiusa con Indietro senza scegliere app, e si torna a PampAI (p7-07, p7-08). **La barra di scrittura**: senza fuoco il microfono sta nel suo cerchio (p3-04), col fuoco va dentro il campo (p5-02). **Conversazioni** a pagina intera, a schede, col segno sulla copia (p3-07, p3-10). **Il menu «+»**: Fotocamera, Foto, File, Strumenti, Nuova conversazione, Nuova chat temporanea (m09). |
| 8 | Variante prova (R8) | **PASS** | `install -r` sopra la debug (`1.4.0-prova`): i dati restano. Avvio a freddo (p8-01), una domanda (`testo`), «Nuova chat da qui» dalla pressione lunga (p8-04, p8-05): la riga **«Continuata da «Domanda prova R8 finale»»** c'è (p8-06-riga), e c'è anche nell'albero. Nessuna caduta. |

**Registri.** Il registro continuo è `log\logcat-sessione.txt` (94.561 righe, dall'accensione delle 05:48 al ripristino, mai con `-c`). Le righe di `Copione`, `AriaVoce` e `PampaiDatabase` sono in `log\registri-copione-voce-db.txt`.
- Nessun `FATAL EXCEPTION`, `am_crash`, `ANR in` o `am_anr`, né con la debug né con la prova. Anche il buffer `crash` è vuoto.
- Nessuna riga «frame col sale».
- Il testo delle chat non è nei registri. Ho cercato 14 frasi (domande, risposte, titoli, «Continuata da», «riparti da qui», «Versione: pi», il codice del copione): 0 righe, tolte quelle di `adbd` coi miei comandi.

## Difetti

Nessun difetto bloccante e nessun punto fallito. Solo note:

| ID | Classe | Dove | Cosa | Catture |
|---|---|---|---|---|
| N-1 | nota (accessibilità, da sentire) | La riga della provenienza (`ChatOriginRow`) | Nell'albero il nodo che si tocca (cliccabile) non ha etichetta, e ha due figli: la descrizione «‹titolo›, continuata da «‹nome›»» e il testo visibile «Continuata da «‹nome›»». Se TalkBack unisce i figli, la frase si sente due volte («…, continuata da «X», Continuata da «X»»). Si aggiunge al titolo in linea letto due volte, già scritto nel § 13.6. Senza TalkBack acceso non l'ho sentito (NV). | `log\p3-snap-copia.json` (nodi 45–48) |
| N-2 | nota visiva minore | La riga della provenienza su due righe | Quando il testo va a capo («Temporanea · Continuata da «Domanda / temporanea finale»»), il segno del ramo resta a sinistra a metà altezza, staccato dal testo centrato. | `shots\p3-18-temp-copia.png` |
| N-3 | nota visiva minore | Foglio «Seleziona testo», 200 % con densità 560 | I due tasti ora sono pari (N-H risolto), ma «Copia tutto» su due righe riempie la capsula fino ai bordi, senza aria sopra e sotto. | `shots\p6-05.png` |
| N-4 | nota sull'atteso del brief | D-G1 caso B sull'emulatore | «TRUNCATE fatto» col file del Tab tale e quale non può comparire sull'emulatore, per la lingua diversa (§ 12.5b B). Il passo 6 l'ho provato con la variante 2b (lingua `it`), dove la riga c'è. | `log\p2-PampaiDatabase.txt`, `log\p2b-PampaiDatabase.txt` |

Non sono difetti dell'app:
- la configurazione di Quick Share che il sistema dell'emulatore mette davanti al selettore (p7-07): l'ha aperta Android, chiusa con Indietro;
- la card «Un consiglio» sui modelli (p3-11), che c'era già.

## Incidenti durante il collaudo

- **Un argomento sbagliato in `tap.sh`.** Un «12» è stato letto come «il dodicesimo nodo», e la voce «Nuova chat temporanea» non è stata toccata. Il menu era aperto: l'ho toccata al giro dopo.
- **«Leggi ad alta voce» cercato per testo.** Il primo tocco è finito sul testo della risposta, che contiene «Leggi ad alta voce», e ha chiuso la riga. Poi ho toccato il tasto per ruolo e nome.
- **Il metodo d'immissione.** `agent-device fill` mette il suo metodo d'immissione, che non ha una tastiera visibile. Per la prova con la tastiera ho rimesso Gboard (`ime set`, il valore iniziale) e ho acceso per poco `show_ime_with_hard_keyboard`. Più tardi, dopo un altro `fill`, un mio Indietro (pensato per chiudere la tastiera) ha chiuso PampAI prova. L'ho riaperta, la chat c'era. Non è un difetto.
- **`accessibility_enabled`.** A fine prova era passato da 0 a 1, senza nessun servizio acceso: probabilmente l'ha cambiato l'aiutante delle catture di `agent-device`. L'ho rimesso a 0.
- **Il lucchetto.** L'ho preso alle 06:47:55, dopo circa 5 minuti di attesa (lo teneva `f56-g1-c4`). Il lavoro è durato 23 minuti, quindi non è servito rinfrescarlo.

## Ripristino

Verificato alla fine:
- copione `spento` («il servizio torna quello vero; chiave finta tolta», 06:10:28 dell'emulatore);
- impostazioni come all'inizio: `log\impostazioni-prima.txt` e `log\impostazioni-dopo.txt` sono **identici** (testo 1.0, densità 420, 1080x2400, tema chiaro, rotazione 1/0, animazioni 1,1,1, vibrazione 1, accessibilità null/0, Gboard LatinIME, `show_ime_with_hard_keyboard` 0, gesti 2, nessun pacchetto `dev.pampa`);
- `adb -s emulator-5554 uninstall --user 0 dev.pampa.pampai.debug`: Success, e `pm list packages --user 0 dev.pampa` è vuoto;
- `device_close` (local / emulator-5554) fatto;
- emulatore spento con `adb -s emulator-5554 emu kill`, dopo un avvio con `-no-snapshot-save`; `adb devices` non lo elenca più; restano solo i due processi di servizio `emulator -kill … -sleep 20` dello spegnimento, che escono da soli;
- lucchetto rilasciato alle 07:11 (`-Release -Name pampai-6b2-finale`: «rilasciato»; `-Status`: «libero»);
- `git status` della repo e della copia di lavoro: nessun cambio mio. Nella repo restano solo i due file non tracciati che c'erano già.
