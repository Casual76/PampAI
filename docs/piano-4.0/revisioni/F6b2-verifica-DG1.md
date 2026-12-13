# F6b2 · Verifica della correzione D-G1 (il `-wal` dopo la migrazione sul Tab)

**Verdetto: UNISCE.**

Non c'è niente di bloccante. La guardia rivista non lascia passare un WAL che SQLite applicherebbe, e nemmeno un WAL con
dati che si possono ancora recuperare, salvo un caso stretto (rilievo 5) in cui la copia grezza si tenta comunque. Il `TRUNCATE` dopo
l'apertura non toglie righe. Due rilievi sono **da correggere** ma non fermano l'unione: il controllo dei frame prima del
`TRUNCATE` (1) e due casi della guardia che le prove non coprono (2). Si possono fare in un giro dopo, prima della chiusura del D-G1.

Ho letto solo dai commit fissati (`git diff 4681303 831b092`, `git show 831b092:…`) e dai file del collaudo in
`qa-tab\db\` e `qa-tab\log\`. Niente build, niente prove lanciate, niente dispositivi. I byte del `-wal` e del `-shm` li ho
letti con Python in sola lettura.

Riferimenti: `DS` = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/di/DatabaseSafety.kt`,
`DM` = `…/di/DatabaseModule.kt`, `WLT` = `core-assistant/src/test/…/di/WalLeftoverTest.kt`, `R` =
`docs/piano-4.0/F6b2-report.md`, tutti a `831b092`.

---

## Rilievi

### 1. Il `TRUNCATE` dopo l'apertura non guarda se nel file ci sono frame veri — **da correggere**

- **Dove:** `DS:840–854` (`settleWalAfterOpen`), chiamata da `DM:206`.
- **Cosa fa oggi:** tronca ogni `-wal` la cui intestazione SQLite butta per intero (`sqliteIgnoresWal`). Non fa la
  seconda prova della guardia, quella sui frame col sale (`hasSaltedFrames`).
- **Lo scenario:** il meccanismo dentro il SQLite di Samsung non lo conosciamo (R § 12.9). Supponiamo che una volta la
  chiusura di androidx dopo la migrazione **non** finisca il punto di controllo, ma lasci lo stesso il file senza firma.
  Allora nel `-wal` restano frame confermati della migrazione. Avrebbero il sale dei byte 16–23: è la stessa generazione,
  vedi rilievo 3. SQLite li ha già persi in quella sessione, e da lì non si torna indietro. Ma oggi il passo 6 cancella
  anche l'unica traccia, **senza copia grezza**. Al prossimo avvio la guardia non trova più niente da fermare. Prima della
  correzione, se la sessione non scriveva, l'avvio dopo si fermava con la copia grezza. Se invece scriveva, i frame
  venivano sovrascritti comunque. Rispetto a prima la protezione è quindi un po' minore, solo in questo caso.
- **Correzione proposta:** prima del `TRUNCATE`, `hasSaltedFrames(wal, 24L + db.pageSize)`. Legge solo il `-wal`, quindi si
  può fare anche ad archivio aperto. Se trova frame col sale: niente `TRUNCATE`, una riga `Log.e`, e si lascia il file alla
  guardia del prossimo avvio, che si ferma con la copia grezza. Costa poco e rende il passo 6 coerente con la guardia.
- **Quanto ne sono sicuro:** sicuro di cosa fa il codice. Lo scenario è ipotetico: con i dati del Tab non succede, e su
  AOSP `sqlite3WalClose` toglie il WAL solo dopo un punto di controllo completo. Probabilità bassa, ma il rimedio costa poco.

### 2. Le prove non separano le due metà della seconda prova della guardia — **da correggere**

- **Dove:** `WLT:162–198`, `DS:810–826` (`hasSaltedFrames`), `DS:759–772` (`walHasNothingToLose`).
- **Cosa manca:**
  - `frame veri - ferma` (`WLT:162`) ha **insieme** il sale dell'intestazione intatto e i sali ripetuti fra i frame. Se si
    toglie `salt == headerSalt`, la prova resta verde. Se si toglie `!seen.add(salt)`, resta verde lo stesso. Nessuna
    prova copre una sola delle due regole.
  - Manca il caso **«intestazione rovinata col suo sale»**: per esempio i primi 4096 byte a zero, frame veri ripetuti dopo, `-shm` a
    `mxFrame` 0. È il caso in cui conta solo la regola dei sali ripetuti.
  - Manca il caso **«un solo frame col sale dell'intestazione»**, in cui conta solo l'altra regola.
  - Manca il ramo `wal.length() < 32 + frameSize → true` (`DS:765`): un WAL troncato prima del primo frame intero, o
    troncato a metà frame.
  - Mancano le regole sul `-shm` oltre a «assente» e «3 frame»: le due copie dell'intestazione diverse, il checksum
    sbagliato, `isInit` 0 (`DS:789–804`).
  - Per `settleWalAfterOpen` mancano due prove: che un WAL valido con frame non si tronchi, e che un «occupato» non faccia
    danni.
- **Le prove vecchie:** in `WalGuardTest` `roomWal` copia solo `""` e `"-wal"`, **senza `-shm`**. Tutte le sue fermate ora
  scattano già alla prima prova («senza `-shm`, da proteggere»). Restano significative per il loro contratto («un WAL
  rovinato ferma, con la copia grezza, senza toccare i byte»). Però non provano più il caso «`-shm` presente che dice zero
  frame». `ArchiveSafetyTest:133` resta valida: si ferma già sull'intestazione del file principale. `DatabaseSafetyTest`,
  `Migration*` e `DataStartup*` non passano dal ramo nuovo e restano significative come prima.
- **Quanto ne sono sicuro:** alto. Il ragionamento è sul codice, le prove non le ho lanciate.

### 3. La causa: regge, ma la frase «il WAL di prima lasciato senza firma» dice più dei byte — **nota**

- **Dove:** R righe 966–971 (§ 12.1, punto 3) e 987–989.
- **Cosa ho misurato sui file del Tab** (`db\prima\`, `db\dopo\`, `db\errore\`):
  - `errore\pampai.db-wal` = `dopo\pampai.db-wal` = `errore\grezza-wal` (stessi byte). Il `-shm` di `errore` è uguale a
    quello di `dopo`.
  - Il file nuovo ha i byte 0–15 a zero, i byte 16–31 = `8adbb26638605a8b 3d99de9d82dc167a` (sale e checksum del WAL di
    prima) e **i byte 32–4095 tutti a zero**. Il WAL di prima, in quel tratto, aveva 70 byte non nulli: il primo
    blocco è stato **riscritto per intero**, non solo i primi 16 byte.
  - Da 4096 in poi l'entropia è 8,0 bit/byte. **Nessuno** dei blocchi da 64 byte del file nuovo si trova nel WAL di prima o
    nel file principale. Quindi non sono i frame vecchi «senza firma»: del WAL di prima sopravvivono solo 16 byte.
  - La lunghezza è 417.792 = **102** × 4096. Il WAL di prima aveva proprio **102** posti di frame (420.272 = 32 + 102 × 4120).
    Può essere un indizio: un file preallocato in base al numero dei frame, con blocchi mai scritti che, sul file system
    cifrato, si leggono come byte a caso. Resta un'ipotesi, come dice il report.
  - Nel `-shm` di `dopo`: `mxFrame` 0, `nPage` 0, `iChange` 0, sale a zero, le due intestazioni uguali col checksum
    giusto. Nel `-shm` di `prima`: `mxFrame` 21. Nel WAL di prima: 21 frame col sale dell'intestazione, 79 con il sale
    della generazione precedente (`8adbb265…`), 2 a zero. Torna col report (riga 1034: «81 con due sali» = 79 + 2).
- **I sali uguali a quelli del WAL v14 si spiegano.** All'apertura di Room i 21 frame della v14 non erano ancora nel file
  principale: le chiusure in sola lettura non riescono a fare il punto di controllo (rilievo 4). Quindi SQLite non
  ricomincia il WAL, e i frame della migrazione si **aggiungono alla stessa generazione**, con lo stesso sale. I byte 16–31
  sono l'intestazione del WAL **al momento della chiusura**, non solo «del WAL v14». Questo dà forza alla guardia: se una
  chiusura lasciasse frame non ancora nel file principale, avrebbero quel sale, e la guardia li fermerebbe.
- **Cosa la causa non spiega:** chi riscrive il primo blocco e da dove vengono i 101 blocchi a caso. Il report lo dichiara
  (§ 12.9), e per la correzione non conta: il file ha zero frame validi per SQLite e il `-shm` dice zero.
- **Proposta:** al punto 3 scrivere «un file in cui del WAL di prima restano solo i byte 16–31; il resto non viene da
  nessun file dell'archivio». Aggiungere che 102 blocchi = 102 frame.
- **Quanto ne sono sicuro:** alto sulle misure, medio sull'ipotesi della preallocazione.

### 4. `POSIX Error 9` e `LOCK (4)`: la spiegazione è giusta — **nota**

- `SQLite Error : 3850` = `SQLITE_IOERR_LOCK` (10 | 15 << 8). Il lucchetto 4 è `EXCLUSIVE_LOCK`. In `sqlite3WalClose`
  l'ultima connessione chiede `EXCLUSIVE` sul file principale prima del punto di controllo. Su un descrittore aperto
  `O_RDONLY`, `fcntl(F_SETLK, F_WRLCK)` dà `EBADF` (9). Una chiusura doppia darebbe altri codici: errori di lettura,
  scrittura o `fstat`, e righe `fdsan`.
- Nei registri: 4 righe nella sessione della migrazione (04:32:02,349–,518, pid 25050), cioè le quattro aperture in sola
  lettura. Poi **una a ogni avvio a freddo** (27208 alle 04:37:57, 10438 alle 05:01:04, 10688 alle 05:01:10), anche quando
  va tutto bene. Nessuna riga `fdsan`.
- **Conseguenza:** quelle chiusure non fanno il punto di controllo e non toccano il WAL. Per questo all'apertura di Room il
  WAL v14 non era ancora nel file principale (rilievo 3).
- **Quanto ne sono sicuro:** alto.

### 5. La guardia rivista rispetto alle regole di SQLite — **nota** (corretta)

`sqliteIgnoresWal` (`DS:696–737`) segue `walIndexRecover`:

- meno di 32 byte, firma sconosciuta, pagina non potenza di due o fuori da 512…65536, checksum dell'intestazione
  sbagliato: SQLite butta il WAL (`mxFrame` 0);
- versione del formato diversa: SQLite dà `CANTOPEN`, e la guardia ferma;
- pagina diversa dal file principale: la guardia ferma.

SQLite controlla il checksum **prima** della versione, la guardia dopo. Con tutti e due sbagliati la guardia ferma, mentre
SQLite butterebbe il file: la differenza va dalla parte della prudenza.

Quando SQLite butta l'intestazione **non applica nessun frame**, con checksum giusti o no. Quindi «un WAL con frame che
SQLite applicherebbe» non può passare: passano solo file che SQLite ignora già. Resta da capire se passano **dati
confermati ma che SQLite non vede più**, cioè quelli che servono a un recupero a mano. Caso per caso:

| Caso | Esito | Perché |
|---|---|---|
| `-shm` assente | ferma | `shmFrameCount` null → `!= 0` → «da proteggere» (`DS:766`) |
| `-shm` con le due copie diverse, checksum sbagliato o `isInit` 0 | ferma | null, come sopra (`DS:789–804`) |
| `-shm` vecchio o rifatto con `mxFrame` 0, frame veri col sale dell'intestazione | ferma | `salt == headerSalt` |
| `-shm` a 0, intestazione rovinata **anche nel sale**, ≥ 2 frame della stessa generazione | ferma | sale ripetuto (tutti i frame di una generazione hanno lo stesso sale di 8 byte) |
| `-shm` a 0, sale dell'intestazione perso, **un solo** frame vero | **passa** | resta solo la copia grezza. Il frame da solo SQLite non lo recupera comunque |
| WAL troncato a metà frame | i frame interi si contano; quello a metà no, come in SQLite | `offset + frameSize <= length` |
| WAL più corto di un frame intero | passa | SQLite non può applicare niente; la copia grezza si tenta |
| processo morto a metà di un commit | invariato | l'intestazione è valida (`Ok`) e SQLite scarta da solo i frame senza commit. Se è stata scritta a metà, ha il sale nuovo dei frame e ferma (falso allarme, va bene) |
| sale a zero | si salta | un sale vero è casuale (`sqlite3_randomness`): a zero non capita in pratica |

`shmFrameCount` legge `WalIndexHdr` giusto: versione a 0, `isInit` a 12, `mxFrame` a 16, checksum nativo
(little-endian) sui primi 40 byte, con `s1 += a + s2; s2 += b + s1`. La prova `shm come quella del Tab` lo conferma sui
byte veri. Ho controllato anche le due costanti di `WLT` (`TAB_SHM_HEAD`, `TAB_OLD_SALT_AND_CHECKSUM`): sono uguali ai
byte di `db\errore\`.

Il `-shm` su disco, al momento della guardia, è quello dell'ultimo processo. La guardia gira prima di ogni apertura in sola
lettura (`DM:162`, e di nuovo `DS:365`). Una connessione in sola lettura apre comunque il `-shm` in scrittura e rifà il
recupero: se girasse prima, renderebbe inutile la prima prova. L'ordine giusto c'è.

**Quanto ne sono sicuro:** alto.

### 6. La copia grezza nel caso «niente da perdere» — **nota**

- **Dove:** `DS:396–403`.
- Se la copia grezza non riesce (disco pieno), `rawCopyOrNull` dà null e si apre lo stesso. Poi il passo 6 svuota il file.
  Per come è fatta la guardia va bene, ma nel report va detto chiaro: oggi R riga 1028 dice solo «si tenta».
- La guardia gira **due volte** a ogni apertura (`DM:162` e `DS:365`, dentro `backupBeforeMigration`). Finché il file
  resta, si hanno due righe `Log.w` e due confronti byte per byte con la copia grezza esistente. Il costo è piccolo, e
  sparisce dopo il passo 6.
- **Quanto ne sono sicuro:** alto.

### 7. `hasSaltedFrames` tiene i sali in `HashSet<List<Byte>>` — **nota**

- **Dove:** `DS:815`.
- Con un `-wal` di byte a caso molto grande non si esce presto, e ogni sale costa una lista di 8 `Byte` incapsulati. Un
  `OutOfMemoryError` non lo prende il `catch (e: Exception)` di `DS:769`. Il caso è improbabile: Android limita il WAL a
  512 KiB dopo i punti di controllo, e un WAL vero si ferma al secondo frame. Basta un `Long` (`intBE` dei due sali) o un
  `LongArray` ordinato.
- **Quanto ne sono sicuro:** alto sul codice, probabilità bassa.

### 8. Il `TRUNCATE`: quando scatta e cosa fa — **nota** (corretto)

- **Quando scatta:** solo se il `-wal` sul disco non è vuoto e la sua intestazione è di quelle che SQLite butta
  (`DS:842–844`). La dimensione della pagina la chiede a SQLite (`db.pageSize`). Gira a ogni apertura, dopo la
  migrazione e la riapertura di androidx: copre ogni versione.
- **Se toglie dati:** con `mxFrame` 0 (il caso del D-G1) `walCheckpoint` non ha niente da copiare. Con `nBackfill ==
  mxFrame`, in modo `TRUNCATE`, fa `walRestartHdr` e tronca a 0 byte. Se invece ci fossero frame nell'indice, SQLite li
  porterebbe prima nel file principale e troncherebbe solo a copia completa. Comunque una scrittura riscrive l'intestazione
  a 0, quindi «intestazione da buttare» e «frame nell'indice» non vanno insieme. Il limite resta quello del rilievo 1.
- **Se fallisce o è occupato:** con «occupato» scrive una riga e dà false; un'eccezione la cattura e la scrive nel
  registro. L'apertura va avanti, e la guardia rivista lascia passare il file al prossimo avvio. In quel momento non ci sono
  altre connessioni: il database non è ancora restituito né annotato in `OpenArchives` (`DM:216`). Con `mxFrame` 0
  `sqlite3WalCheckpoint` non dà `CORRUPT`, quindi non scatta `markCorrupted`.
- **Il descrittore sul `-wal` ad archivio aperto:** nel VFS unix di SQLite i lucchetti POSIX stanno sul file principale e
  sul `-shm`, mai sul `-wal`. Chiudere un nostro descrittore sul `-wal` non toglie niente a SQLite. Il file principale e il
  `-shm` ad archivio aperto non si aprono mai: `databaseFilesFacts(…, shmCounters = false)` usa solo `stat`, e
  `openDescriptors` solo `readlink`. Che il SQLite di Samsung non metta lucchetti sul `-wal` non si può verificare da qui:
  rischio basso.
- **Quanto ne sono sicuro:** alto. Il comportamento di `TRUNCATE` l'ha visto anche la prova B2 sull'emulatore.

### 9. Chi è già bloccato — **nota** (corretto)

- `DataStartup` ritenta l'apertura a ogni giro (`DataStartup.kt:311–319`). Lo stop della guardia arriva prima di Room, quindi
  non lascia `.corrupt` né altri segni che restano.
- Con la guardia nuova l'avvio passa. `existingRawCopy` confronta il file principale e il `-wal` (`DATA_SIDES` = `-wal`,
  `-journal`, senza `-shm`), quindi riusa `pampai.db.v15-grezza-1797132814635`. Le copie grezze la rotazione non le tocca.
  Poi il passo 6 svuota il `-wal`, e la copia grezza resta.
- Sul Tab l'utente ha già scelto «Ricomincia»: l'archivio è da parte, e per riaprirlo servono i passi a mano della prova B
  (R § 12.6). È detto.
- **Quanto ne sono sicuro:** alto.

### 10. Le righe in più nella `debug` — **nota** (corretto)

- Si scrivono solo se c'è `FLAG_DEBUGGABLE` (`DM:146`, `DM:333`). La `prova` ha `debuggable false`
  (`app/build.gradle:106`), la `release` non è collegabile. Nella `release` le lambda non fanno niente.
- Contenuto: nomi, dimensioni, ore di modifica, i 32 byte d'intestazione del `-wal` (firma, versione, pagina, sequenza,
  sale, checksum), `mxFrame`, i descrittori come «numero→nome». **Nessuna pagina, nessuna riga.** La prova
  `riga del collaudo` lo controlla sul titolo della chat.
- In tutte le varianti ci sono due `Log.w` nuove, con il nome del file e il motivo (per esempio «firma WAL non riconosciuta
  (0x0)»), e i byte finali del `TRUNCATE`. Niente contenuto.
- Un dettaglio: `openDescriptors` cerca per prefisso, quindi mostra anche le copie (`pampai.db.v14-backup`…). Non fa
  danni.
- **Quanto ne sono sicuro:** alto.

### 11. Le prove «rosse prima» — **nota**

- `il WAL del Tab non ferma l'avvio` era sicuramente rossa prima: la guardia vecchia si fermava su ogni firma sconosciuta.
- `dopo l'apertura il WAL e' pulito`, rossa anche con la sola guardia rivista, è plausibile: SQLite non tronca un WAL
  ignorato aprendo, e in Robolectric la lingua non cambia, quindi Android non scrive. Torna con la prova B2
  dell'emulatore. Non l'ho rifatta: era fuori dal mio compito.
- Le tre fermate di `WLT` (`frame veri`, `shm con frame`, `senza shm`) erano verdi prima per costruzione. Servono come
  protezione contro un ritorno indietro, non come «rosso prima».
- La prova A e la prova B sul Tab (R § 12.6) mancano ancora. Sono la condizione per chiudere il D-G1 sul telefono Samsung,
  non per unire: la guardia rivista da sola sblocca chi è fermo, qualunque cosa faccia il `TRUNCATE` di Samsung.

### 12. Invarianti — **nota** (rispettati)

- `git diff --name-only 4681303 831b092`: solo `DatabaseModule.kt`, `DatabaseSafety.kt`, `WalLeftoverTest.kt` e
  `F6b2-report.md`.
- Nessuno schema Room cambiato (v15 invariata), nessun manifest, niente in `engine/`. `44287df` tocca solo la riga dei
  descrittori in `DatabaseSafety.kt`.
