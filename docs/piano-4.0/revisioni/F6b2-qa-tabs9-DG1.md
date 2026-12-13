# F6b2 · Riprova del D-G1 sul Galaxy Tab S9 (`R52X50DKRBW`), debug `44287df`

Data: 13 dicembre 2026, dalle 05:59 alle 06:08 (ora del PC e del tablet, uguali). VIA dell'orchestratore dell'engine.
Ogni `adb` aveva `-s R52X50DKRBW`. Al telefono `RFCY61FZDHW` e a `emulator-5554` non è andato nessun comando.
Passi letti dal § 12.6 di `docs/piano-4.0/F6b2-report.md` **al commit `831b092`** (`git show`), copia `D:\t3-worktrees\pampai\f12-6b2`
solo letta. Nessuna build, nessun commit, nessuna modifica al codice.

APK, con lo SHA-256 ricalcolato subito prima di installarli, uguale all'atteso:

| Variante | File | SHA-256 | Pacchetto |
|---|---|---|---|
| base Room v14 (`884415c`) | `aria-android\qa-design3\apk\app-debug-884415c.apk` | `7d52a3d4…f97a24b8` | `dev.pampa.pampai.debug` 11, `1.4.0` |
| debug corretta (`44287df`) | `f12-6b2\consegna\app-debug-44287df.apk` | `96df3877…2092fcd` | `dev.pampa.pampai.debug` 11, `1.4.0` |

**Prima di cominciare:** `dev.pampa.pampai.debug` **non era installato** (stanotte era stato tolto alla fine): nessun uninstall da fare,
nessun dubbio sui dati di Alessio. Ho usato solo il copione `testo`, e alla fine `spento`.

Cartelle in `D:\pampai-build\f12-6b2\qa-tab2\`: `shots\` (catture, una prima di ogni tocco), `log\` (registri, elenchi dei file,
impostazioni, controlli), `db\` (`prima\` = v14 prima dell'aggiornamento, `A\` = dopo la migrazione e il `force-stop`, `B\` = lo stato
del D-G1 dopo l'apertura e il `force-stop`; solo dati dei copioni).

## Esito per passo

| # | Passo | Esito | Perché |
|---|---|---|---|
| A1 | Base v14, primo avvio, due chat | **PASS** | Installata alle 06:00:18. Onboarding: «Iniziamo» → «Lo faccio dopo, dalle impostazioni» → «Aria è spenta: accendila» → «Ho capito, accendi Aria» (a1-01…a1-06). Copione `testo` acceso («chiave finta salvata per groq»). Due chat: «Domanda DG1 uno» e «Domanda DG1 due», con la risposta del copione (a1-08, a1-13); il cassetto le mostra tutte e due (a1-14). Nessuna rinomina: il brief dell'orchestratore chiedeva solo due chat. |
| A2 | `force-stop`, `install -r` della corretta, avvio a freddo | **PASS** | Prima dell'aggiornamento `databases/`: `pampai.db` 368.640, `-wal` 420.272, `-shm` 32.768 (`log\databases-prima.txt`, copia in `db\prima\`). `install -r --user 0` alle 06:02:42: **Success**, `firstInstallTime` uguale, i dati restano. Avvio a freddo: schermata di benvenuto, nessuna pagina d'errore (a2-01). |
| A3 | Aprire le due chat senza domande | **PASS** | Cassetto (a3-01), «Domanda DG1 uno» (a3-02), «Domanda DG1 due» (a3-04): domanda e risposta ci sono. Nessuna scrittura. |
| A4 | Registro: `configura 2` e TRUNCATE | **PASS** | **Il difetto si è riprodotto e la correzione l'ha tolto.** `file [configura 2]`: `-wal 417792 B intestazione=0000…0000186e4ada714ef6c8b031712b320f9741`: 102 × 4096 byte, firma a zero, sale e checksum (byte 16–31) **uguali a quelli del WAL v14 di prima** (`377f0682…186e4ada714ef6c8b031712b320f9741`). Poi `Room aperto`, «**punto di controllo TRUNCATE fatto, ora 0 byte**» e `file [WAL svuotato]` con `-wal 0 B`. Prima di Room l'unico descrittore è `pampai.db.lock`. Righe sotto e in `log\g1-A-sessione.txt`. |
| A5 | `force-stop`, `-wal` di 0 byte, copia sul PC | **PASS** | `ls -l databases/`: `pampai.db` 368.640, **`pampai.db-wal` 0**, `-shm` 32.768, più `pampai.db.v14-backup` 368.640 e `pampai.db.copie` (`log\databases-A-dopo.txt`). Tre file copiati in `db\A\`. |
| A6 | Due avvii a freddo, ognuno con `force-stop` | **PASS** | Avvio 1 (06:03:53) e avvio 2 (06:04:43): benvenuto, nessuna pagina d'errore (a6-01, a6-06); tutte e due le chat si aprono ogni volta (a6-03, a6-05, a6-08, a6-10). Nel registro `-wal 0 B`, `mxFrame=0`, nessun «WAL non valido», nessuna riga di TRUNCATE perché non c'era niente da svuotare (`log\g1-A-avvio-1.txt`, `g1-A-avvio-2.txt`). Dopo ogni `force-stop` il `-wal` è ancora a 0 byte. |
| A7 | Controllo delle copie | **PASS** | Python `-I` su una copia temporanea di `db\A\`: `user_version` **15**, `integrity_check` **ok**, `foreign_key_check` vuoto, **2 conversazioni**, 4 messaggi, titoli «Domanda DG1 uno» e «Domanda DG1 due». `db\prima\`: v14, ok, le stesse 2 conversazioni e 4 messaggi (`log\A7-controllo-copie.txt`). |
| B1 | Rimettere i file del D-G1 | **PASS** | Archivio attivo: **`pampai.db`**. In `databases/` non c'è `pampai-archivio.txt`, e per `DatabaseArchive.kt` (al `831b092`) senza quel file l'archivio è `pampai.db`. La reinstallazione di A ha fatto ripartire il registro, quindi niente `pampai-2.db`. Dopo il `force-stop` ho tolto il `-wal` e il `-shm` di A, poi ho scritto i tre file di `qa-tab\db\errore\` con `exec-in run-as … sh -c 'cat > databases/<nome>'`. Le dimensioni sono giuste: 368.640, 417.792 e 32.768. Lo **SHA-256 sul tablet** (`sha256sum` di `run-as`) è uguale agli originali: `1d761d16…`, `bd336344…`, `fd4c9fda…` (`log\databases-B-messi.txt`, `log\B1-sha256-tablet.txt`). Nota: il `-wal` e il `-shm` nuovi avevano i permessi `0666`, quelli della shell di `run-as`. Dopo l'apertura sono `0660`, perché SQLite li ha rifatti. |
| B2 | Avvio a freddo sullo stato del D-G1 | **PASS** | Due righe «il WAL di pampai.db non e' un WAL (firma WAL non riconosciuta (0x0)) **ma non ha frame da perdere: SQLite lo ignora, si apre**», la copia grezza `pampai.db.v15-grezza-1797138361985` (368.640) col suo `-wal` (417.792), poi «**punto di controllo TRUNCATE fatto, ora 0 byte**» e `file [WAL svuotato]` `-wal 0 B` (`log\g1-B-sessione.txt`). **Nessuna pagina d'errore** (b2-01). Nel cassetto ci sono le chat di stanotte, «Chat rinominata di prova» e «Domanda migrazione uno» (b2-02). Si aprono tutte e due: la prima con le tre domande «migrazione uno/due/tre» e le risposte (b2-03), la seconda con «Domanda seconda chat» (b2-05). Qui Android non ha scritto aprendo: la lingua era la stessa, come sul Tab stanotte. Per questo ha lavorato il passo 6, il TRUNCATE, come nel B2 dell'emulatore. |
| B3 | `force-stop`, altro avvio a freddo | **PASS** | Dopo il `force-stop` il `-wal` è a **0 byte** (`log\databases-B3-dopo-stop.txt`, copia in `db\B\`). Avvio a freddo (06:07:00): benvenuto pulito (b3-01), cassetto con le due chat (b3-02), «Domanda migrazione uno» si apre (b3-03). Nel registro `-wal 0 B`, `mxFrame=0`, nessuna guardia scattata (`log\g1-B-riapertura.txt`). Copia `db\B\`: v15, `integrity_check` ok, 2 conversazioni, **8 messaggi**, come stanotte (`log\B-controllo-copie.txt`). |
| — | Crash e testo nei registri | **PASS** | `log\logcat-tutto.txt` va dalle 06:00:14 e ha 98.137 righe. Non contiene `FATAL EXCEPTION`, `am_crash`, `am_anr`/`ANR in`, `fdsan` o «WAL non valido» di `dev.pampa.pampai.debug`. Ho cercato anche i testi delle chat («Domanda DG1», «Domanda migrazione», «servizio finto funziona»): 0 righe. |

**Esito:** **A PASS**, **B PASS**. Il D-G1 è corretto sul Tab. Il SQLite di Samsung lascia davvero un `-wal` senza firma alla
riapertura dopo la migrazione: lo si vede già in `configura 2`, fra la chiusura e la riapertura di androidx e prima che Room lo usi.
Il `TRUNCATE` lo porta davvero a 0 byte anche sul SQLite di Samsung. Chi era già bloccato si riapre senza «Ricomincia».

## Righe di registro chiave

A, la sessione della migrazione (`log\g1-A-sessione.txt`, pid 23001):

```
06:02:48.657 I/PampaiDatabase: file [avvio]: pampai.db 368640 B; -wal 420272 B intestazione=377f0682002de2180000100000000001186e4ada714ef6c8b031712b320f9741; -shm 32768 B mxFrame=59; descrittori: 115→pampai.db.lock
06:02:48.691–.966 E/SQLiteLog: (10) POSIX Error : 9 SQLite Error : 3850 / LOCK : Getting lock (4) failed due to (9)   ×4
06:02:48.978 I/PampaiDatabase: copia di sicurezza della versione 14 in pampai.db.v14-backup
06:02:48.992 I/PampaiDatabase: file [prima di Room]: … -wal 420272 B intestazione=377f0682…; mxFrame=59; descrittori: 115→pampai.db.lock
06:02:49.065 I/PampaiDatabase: file [configura 1]: … -wal 420272 B intestazione=377f0682…; descrittori: 115→pampai.db.lock,160→pampai.db,163→pampai.db-wal,164→pampai.db-shm
06:02:49.144 I/PampaiDatabase: file [dopo la migrazione 14 → 15, prima di chiudere e riaprire]: … -wal 420272 B intestazione=377f0682…
06:02:49.170 I/PampaiDatabase: file [configura 2]: pampai.db 368640 B; -wal 417792 B intestazione=00000000000000000000000000000000186e4ada714ef6c8b031712b320f9741; -shm 32768 B; descrittori: 115→pampai.db.lock,146→pampai.db,160→pampai.db-wal,163→pampai.db-shm
06:02:49.181 I/PampaiDatabase: file [Room aperto]: … -wal 417792 B intestazione=0000…0000186e4ada714ef6c8b031712b320f9741
06:02:49.183 W/PampaiDatabase: dopo l'apertura il -wal di pampai.db non era un WAL (firma WAL non riconosciuta (0x0)): punto di controllo TRUNCATE fatto, ora 0 byte
06:02:49.186 I/PampaiDatabase: file [WAL svuotato]: pampai.db 368640 B; -wal 0 B intestazione=; -shm 32768 B
```

A, gli avvii a freddo dopo (`g1-A-avvio-1.txt`, `g1-A-avvio-2.txt`): `file [avvio]: … -wal 0 B intestazione=; … mxFrame=0`, poi
`prima di Room`, `configura 1`, `Room aperto`, sempre `-wal 0 B`. Un solo `POSIX Error : 9` per avvio, quello normale del § 12.1 punto 5.

B, lo stato del D-G1 (`log\g1-B-sessione.txt`, pid 24967):

```
06:06:01.981 I/PampaiDatabase: file [avvio]: pampai.db 368640 B; -wal 417792 B intestazione=000000000000000000000000000000008adbb26638605a8b3d99de9d82dc167a; -shm 32768 B mxFrame=0; descrittori: 116→pampai.db.lock
06:06:01.989 W/PampaiDatabase: il WAL di pampai.db non e' un WAL (firma WAL non riconosciuta (0x0)) ma non ha frame da perdere: SQLite lo ignora, si apre
06:06:02.176 W/PampaiDatabase: il WAL di pampai.db non e' un WAL (firma WAL non riconosciuta (0x0)) ma non ha frame da perdere: SQLite lo ignora, si apre
06:06:02.374 I/PampaiDatabase: file [prima di Room]: … -wal 417792 B intestazione=0000…8adbb266…; mxFrame=0; descrittori: 116→pampai.db.lock
06:06:02.408 I/PampaiDatabase: file [Room aperto]: … -wal 417792 B intestazione=0000…8adbb266…
06:06:02.409 W/PampaiDatabase: dopo l'apertura il -wal di pampai.db non era un WAL (firma WAL non riconosciuta (0x0)): punto di controllo TRUNCATE fatto, ora 0 byte
06:06:02.412 I/PampaiDatabase: file [WAL svuotato]: pampai.db 368640 B; -wal 0 B intestazione=; -shm 32768 B
```

E in `databases/`: `pampai.db.v15-grezza-1797138361985` (368.640) e `pampai.db.v15-grezza-1797138361985-wal` (417.792).
B, la riapertura (`g1-B-riapertura.txt`): `file [avvio]: … -wal 0 B … mxFrame=0`, nessuna guardia.

## Osservazioni

- **Il punto preciso del § 12.9, chiarito in parte.** Il file senza firma c'è già in `configura 2`: è lì subito dopo la chiusura e
  la riapertura di androidx, prima che Room lo usi. Il WAL di prima, a 420.272 byte, diventa 102 × 4096 = 417.792 byte, coi primi
  16 byte azzerati e i byte 16–31 rimasti. Su AOSP lo stesso passo lascia 0 byte (§ 12.5b A). La riga `configura 2` arriva quando
  la connessione nuova è già aperta. Quindi non dice se il file lo lascia la chiusura o lo rifà l'apertura: per questo servirebbe una
  riga fra le due, che la `debug` non ha.
- Il registro di prima del fix (stanotte) e quello di oggi hanno gli stessi quattro `POSIX Error : 9` durante le copie di sicurezza:
  non c'entrano col difetto, come dice il § 12.1 punto 5.
- In B la guardia è scattata due volte, come sull'emulatore (§ 12.5b B), e ha fatto una sola copia grezza.
- Le catture le ho guardate dall'albero accessibile a ogni passo, e la b2-03 anche a occhio: nessuna pagina d'errore, nessun difetto
  visivo nuovo.

## Incidenti

- `agent-device keyboard dismiss` non funziona con Fluid Keyboard senza «Indietro» (errore `UNSUPPORTED_OPERATION`): non ha fatto niente.
  Per chiudere la tastiera ho aperto il cassetto. Nessun «Indietro», nessuna uscita dall'app, nessuna app di Alessio toccata.
- Il `sleep 30` del passo A4 me l'ha bloccato lo strumento. Ho letto il registro alle 06:03:38, cioè circa 50 s dopo l'avvio a freddo:
  il passo 6 era già finito alle 06:02:49.
- Nessuna copia di testo, nessun selettore di condivisione, nessun file, link o allegato; tastiera predefinita mai cambiata.

## Ripristino

Fatto alle 06:07–06:08 e verificato:

- copione `spento` («copione spento, il servizio torna quello vero; chiave finta tolta»);
- `adb -s R52X50DKRBW uninstall --user 0 dev.pampa.pampai.debug`: **Success**. `pm list packages --user 0 dev.pampa.pampai.debug` è vuoto.
  I pacchetti `dev.pampa.*` sono gli stessi dell'inizio (`log\pacchetti-prima.txt` = `pacchetti-dopo.txt`). `dev.pampa.pampai` non è
  stato toccato (ultimo aggiornamento 12/12 10:33:12);
- le tre impostazioni rilette **uguali**, prima e dopo `device_close`: `animator_duration_scale` 1, `font_scale` 1.0,
  `haptic_feedback_enabled` 1 (`log\impostazioni-prima.txt`, `-dopo.txt`, `-dopo-close.txt`). Anche la tastiera predefinita è uguale:
  `dev.pampa.keyboard/.ime.FluidKeyboardService`;
- nessun file mio sul tablet: `/sdcard` e `/data/local/tmp` identici all'inizio (`diff` vuoto, `log\sdcard-*.txt`, `log\tmp-*.txt`). I
  file sono passati solo da `run-as` (nella cartella della `.debug`, tolta con l'uninstall), mai da `/sdcard` o da `/data/local/tmp`;
- `device_close(R52X50DKRBW, shutdown=false)` fatto;
- la repo principale ha solo i due file non tracciati che c'erano già.

**Tablet libero.**
