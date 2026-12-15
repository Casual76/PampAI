# PampAI · Il lock SQLite prima della copia v15 → v16

15 dicembre 2026 · Galaxy Tab S9, Android 17 · ramo `f12/5a-trascrizione`, commit `0e1fac7c228365eee940aa22eb0fd7360c4fab04`.

**Diagnosi ad alta confidenza.** SQLite prova a prendere un lock di scrittura sul file principale mentre chiude una connessione in sola lettura in modalità WAL. Il kernel lo rifiuta. Salta il checkpoint automatico di quella chiusura. La lettura è già finita e il checkpoint esplicito della copia ha una connessione diversa. **Non cambierei i permessi di apertura per far sparire il messaggio.**

Ho letto il codice del commit, i documenti e i log archiviati della .6b2. Per il 15 dicembre ho i dati del collaudo riportati nell’incarico. Non ho il log completo per processo, la traccia delle chiamate di sistema Samsung o il backup v15 da riaprire. Non ho eseguito Gradle né usato dispositivi. Le righe Kotlin sotto sono relative a `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/` nel worktree `D:\t3-worktrees\pampai\f12-5a`.

## 1. Da quale apertura viene

`startup/DataStartup.kt:327–338` chiede il database al primo passo. `di/DatabaseModule.kt:121,149–180,184–206` tiene il lucchetto, controlla WAL e marcatore di corruzione, chiama `backupBeforeMigration` e solo al ritorno scrive «in …» (187) o «già fatta» (188). **Room apre in scrittura alla riga 202.** Anche il trattamento del residuo WAL Samsung D-G1 (206) viene dopo.

Tutte le letture SQLite della tabella usano `di/DatabaseSafety.kt:1137–1143`, con `OPEN_READONLY`, `NO_LOCALIZED_COLLATORS` e un gestore che conserva il file in caso di corruzione. Il punto rilevante è l’uscita da `use`, che chiude normalmente la connessione.

| Percorso normale | Chiusure in sola lettura, nell’ordine, in DatabaseSafety.kt | Ultimo file candidato prima del log |
|---|---|---|
| DB esistente già alla versione dell’app | Versione, 368. Ritorno `NotNeeded` a 374 | `pampai.db`. Nessun log di copia |
| Copia già fatta | Versione, 368. Fotografia, 491 e 570. Riuso, 506 e 987–996 | `pampai.db` alla fine di `takeSnapshot`. Il backup viene solo letto per l’impronta |
| Copia nuova senza WAL con dati | Le due precedenti, poi `plainCopy` a 573–576 e `inspect` a 613–622 | File principale temporaneo, se in modo WAL |
| Copia nuova con WAL pieno | Le due sull’originale, poi `inspect` a 597 e 600 tramite 613–622, prima e dopo il checkpoint | File principale temporaneo consolidato, per esempio `pampai.db.v15-backup.0.tmp` |

Quindi **non c’è un unico descrittore per tutti i messaggi**. Quattro chiusure sono plausibili per una copia nuova con WAL, due per il riuso e una a versione corrente. Sono conteggi di aperture, non una garanzia sul numero di log. Un marcatore `.corrupt` può aggiungere una lettura (1071–1078) e una copia fallita può essere ritentata (511–537). Senza traccia per singola chiusura non si può attribuire una singola coppia di righe del 15 a un numero di descrittore.

**Perché proprio 9 e 3850.** Nel sorgente pubblico SQLite 3.49.1, usato come riferimento e senza assumere che sia la versione Samsung, [sqlite3PagerClose, pager.c 3933–3952](https://github.com/sqlite/sqlite/blob/version-3.49.1/src/pager.c#L3933-L3952) chiama `sqlite3WalClose` senza propagare il suo risultato. Se il checkpoint alla chiusura è abilitato e c’è un WAL aperto, [wal.c 2350–2402](https://github.com/sqlite/sqlite/blob/version-3.49.1/src/wal.c#L2350-L2402) prova `SQLITE_LOCK_EXCLUSIVE` (4) su `pWal->pDbFd`, cioè **il file principale**. Solo se lo ottiene procede al checkpoint passivo e all’eventuale rimozione dei file laterali. Il ramo Unix usa [F_WRLCK, os_unix.c 1779–1799](https://github.com/sqlite/sqlite/blob/version-3.49.1/src/os_unix.c#L1779-L1799). Su un descrittore valido aperto solo per leggere, [fcntl restituisce EBADF](https://man7.org/linux/man-pages/man2/fcntl_locking.2.html#ERRORS). SQLite lo classifica come [SQLITE_IOERR_LOCK, 3850](https://www.sqlite.org/rescode.html#ioerr_lock), codice base 10. Il 4 indica il livello di lock e il 9 l’errore POSIX. Nessuno dei due identifica il descrittore.

Il lucchetto dell’app riguarda un altro file, `pampai.db.lock`, aperto in `rw` e rilasciato dopo il blocco (78, 173–195). Gli stream per copiare e calcolare gli hash (97–105, 1301–1314) hanno descrittori propri. Sul percorso esaminato la fotografia si chiude prima di leggere i byte e il controllo della copia si chiude prima del suo checkpoint. Nessun indizio di doppia chiusura o contesa. La regola POSIX per cui chiudere un altro descrittore dello stesso file può liberarne i blocchi è un rischio distinto (691–695, 853–863).

## 2. Riscontro sul Tab e limite della cronologia

Ho ricontrollato direttamente [il log del Tab del 13 dicembre](D:/pampai-build/f12-6b2/qa-tab2/log/logcat-tutto.txt:42496), relativo alla **14 → 15**.

- PID 23001, righe 42496–43060. Quattro coppie alle righe 42514–15, 42539–40, 42745–46 e 42979–80. La copia v14 è annunciata a 43001. Fra «avvio» e «prima di Room» restano uguali dimensioni e tempi del DB e del WAL, intestazione WAL e `mxFrame=59`. Cambia l’ora del `-shm`. Ai due estremi compare solo il descrittore 115 del lucchetto dell’app. Sono metadati, non una verifica byte per byte.
- PID 23714, righe 54029–54045. **Un solo errore con WAL di 0 byte**, senza copia. Lo stesso al PID 24262, righe 64821–64837. Anche [nella prova R8 precedente](D:/pampai-build/f12-6b2/qa-tab/log/logcat-prova.txt:4798) c’è una coppia per PID a 4798–99 e 9963–64. Conferma indipendente del conteggio riportato in `docs/piano-4.0/F6b2-report.md:984–993,1196–1197`. Il residuo anomalo descritto a 949–979 è un altro fenomeno, successivo all’apertura di Room.

**Attenzione a «ogni avvio».** La base v15 `7ff9b9b3` e la v16 hanno identici `DatabaseSafety.kt` e `DatabaseModule.kt`. Al primo avvio senza file si esce prima di SQLite (355–359). Con un archivio esistente in WAL il messaggio nativo può già apparire in v15. In v16 (`db/PampaiDatabase.kt:521`), se SQLite legge 16, il ramo 374 esclude anche «v15 già fatta». Quel messaggio richiede una sorgente ancora letta come v15 e una copia riusabile. Il [copione del 15, righe 26–35](D:/pampai-build/f12-5a/qa/copione-tabs9.md:26) prevede R8 sopra la v16 e log raccolti dall’inizio. Separare PID, ora e nome dell’archivio. Se nello stesso nuovo processo ricompare davvero la riga v15, verificare quale gruppo DB+WAL è stato aperto o ripristinato. La sola presenza del backup su disco non basta a produrla.

## 3. Che cosa è garantito

**Sul percorso osservato è rumore diagnostico.** Il tentativo fallito non esegue il checkpoint dell’originale e non invalida la query già conclusa. La modalità WAL può restare attiva anche con zero frame. La [lettura in modalità WAL](https://www.sqlite.org/wal.html#read_only_databases) può usare o creare file laterali e aggiornare l’indice condiviso `-shm`. PA-25 protegge l’originale dall’apertura in scrittura prima di Room. Non implica che ogni metadato della cartella resti identico.

**La copia nuova è progettata per essere autonoma.** Sotto il vincolo di un solo processo senza altri scrittori, il percorso è il seguente.

1. Guardia del WAL prima di leggere la versione (365, 391–416, 664–738). Se il WAL sospetto può contenere dati, si tenta la copia grezza e si ferma Room. L’eccezione Samsung per un file che SQLite ignora e senza frame da salvare ha verifiche proprie (396–402, 759–772).
2. Senza WAL pieno si confronta lo SHA-256 del principale e si esegue `inspect` (573–576). Con WAL pieno si copiano DB, WAL e SHM se presente e si confrontano gli SHA-256 **per file** (590–597). Un giornale di rollback caldo segue il percorso separato 369–370, 431–462.
3. Il primo controllo richiede esattamente `quick_check = ok`, versione e conteggi corrispondenti (612–625). Il checkpoint esplicito (598, 632–643) apre **solo il temporaneo** in scrittura con WAL. `PRAGMA wal_checkpoint(TRUNCATE)` deve restituire una riga con primo campo zero e dopo la chiusura il WAL deve essere assente o vuoto. Un errore qui interrompe il tentativo. Dopo la pulizia dei laterali si ripete il controllo e si calcola l’impronta finale (599–604). Solo `Good` porta alla rinomina (519–525).
4. «Già fatta» verifica registro, versione, impronta della sorgente o equivalenza col file consolidato, SHA-256 del backup e assenza di WAL o journal pieni (959–962, 987–996). Non ripete il checkpoint né `quick_check`.

**Può passare una verifica incompleta?** Sì, in un punto distinto dal lock. `readFacts(db)` (1115–1124) trasforma un errore di `COUNT(*)` o un cursore vuoto in `-1`. Due `-1` per la stessa tabella risultano uguali a 619. Si perde quella verifica, pur restando gli altri controlli. Inoltre un conteggio uguale non prova il contenuto di un `UPDATE`, e la guardia dell’intestazione non certifica ogni frame. Nessuna prova che ciò sia accaduto il 15. Il ripiego sull’intestazione a 1128–1130 è usato per classificare un errore di apertura (DatabaseModule 226–232), non per decidere la copia a 368.

Una vera eccezione durante la lettura iniziale porta alla fermata o al percorso per giornale caldo. Errori della fotografia o della copia possono dare `Raw`, `Failed` o `Stop` (490–496, 527–540, 998–1002). `Raw` e `Failed` consentono di proseguire con avviso, ma solo `Done` e `AlreadyThere` valgono come copia verificata (DatabaseModule 184–196). **La migrazione riuscita da sola non certifica il backup.** I 368.640 byte riferiti ne indicano la dimensione. `user_version=16` e `integrity_check=ok` riguardano il database migrato. Per certificare il backup specifico serve verificare il solo file copiato in una cartella vuota, aspettandosi **15**, integrità e contenuti precedenti, inclusi quelli confermati solo nel WAL.

## 4. Prova che distingue lettura, chiusura e checkpoint

`core-assistant/build.gradle:93` usa Robolectric 4.17. In `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/di/`, `SnapshotCopyTest.kt:31–32,55–62,73–94,143–152` usa SDK 35, confronta i byte dei file dati e verifica una nota solo nel WAL. `DatabaseCorrectionsTest.kt:293–319` controlla aggiornamenti a conteggi invariati e simula la perdita del WAL al primo tentativo. Queste prove su Windows non eseguono il binario Samsung con i suoi log POSIX e non asseriscono l’assenza del messaggio. Anche nel [log AOSP archiviato](D:/pampai-build/f12-6b2/qa-bis/log/logcat-sessione.txt:36793) c’è la copia alla riga 36793 senza quella firma. Il silenzio del log non dimostra che SQLite abbia saltato il tentativo.

**Prova strumentata proposta, non eseguita.**

1. Su Tab S9, usare dati inventati e una cartella isolata. Preparare una v15 in WAL con una riga consolidata, poi un inserimento e un aggiornamento confermati solo nel WAL. Conservare il gruppo a scrittore fermo prima della chiusura finale che potrebbe consolidarlo. Preparare anche WAL vuoto e modalità DELETE.
2. Isolare prima la sola apertura di riga 1138 e `db.version`. Segnare PID, thread, nome file, ora, fine lettura, subito prima e subito dopo `close()`. Ripetere per fotografia, entrambi gli `inspect` e checkpoint in scrittura. Usare nomi e contatori, senza contenuti. La predizione è la coppia di log **dentro la chiusura in sola lettura WAL**, anche senza Room e senza copia. Se compare prima di chiudere o nel checkpoint esplicito, riaprire la diagnosi. Se disponibile una traccia nativa, associare sullo stesso fd apertura `O_RDONLY`, `F_SETLK/F_WRLCK → EBADF` e successiva chiusura.
3. Eseguire due volte la sola preparazione sulla stessa v15 senza Room fra i giri, aspettandosi `Done` poi `AlreadyThere`. Confrontare gli hash di DB e WAL prima e dopo a connessioni chiuse. Verificare su un duplicato del solo backup v15 sia l’inserimento sia il valore aggiornato, `integrity_check` e `foreign_key_check`. Poi migrare con Room e riaprire la v16, aspettandosi `NotNeeded`. Separare debug, R8 e confronto AOSP. Iniettare anche un errore di conteggio su entrambe le letture e un checkpoint occupato, verificando che nessuno dei due casi promuova il temporaneo dopo la correzione.

## 5. Correzione minima consigliata

- **Per il log** manterrei le aperture attuali e documenterei a 570 e 1137 che la chiusura può tentare il lock senza consolidare. Nel collaudo distinguerei solo la coppia correlata alla chiusura riuscita. Non filtrerei globalmente `3850`. La [configurazione nativa SQLITE_DBCONFIG_NO_CKPT_ON_CLOSE](https://github.com/sqlite/sqlite/blob/version-3.49.1/src/sqlite.h.in#L2313-L2327) è per connessione. Le API pubbliche Android usate qui, [SQLiteDatabase](https://developer.android.com/reference/android/database/sqlite/SQLiteDatabase) e [OpenParams.Builder](https://developer.android.com/reference/android/database/sqlite/SQLiteDatabase.OpenParams.Builder), non offrono un equivalente diretto. Disabilitare l’autocheckpoint a soglia non risolve il tentativo alla chiusura.
- **Per evitare una chiusura superflua in migrazione**, si può leggere la versione e, soltanto se vecchia, ricavare la fotografia nella stessa `use` di 368. Chiudere prima di hash e copie, preservando la gestione separata degli errori di versione e fotografia. Riduce di uno i tentativi e non elimina quello a versione corrente. Eviterei di aprire l’originale in scrittura o leggere soltanto l’offset 60, che può essere superato dal WAL.
- **Per la verifica incompleta**, nella sola preparazione e in `inspect` propagare l’errore di conteggio e trattare un cursore vuoto come controllo non disponibile. Come modifica minima, rifiutare qualsiasi conteggio negativo prima del confronto a 619. Nessun `Good` con dati ignoti. Conservare i rami esistenti di nuovo tentativo, grezza e fermata. È una difesa distinta dal rumore Samsung.

Questa scelta segue `docs/piano-4.0/F1a-report.md:46–50`, la correzione D2 in `F1a-correzioni-3.md:16–25` e `F1a-correzioni-3-report.md:168–192`, e la guardia B1 di `F1a-correzioni-4.md:22–32`. L’eccezione precedente di `F1a-correzioni-2.md:45–46` è superata.

## Riepilogo in 8 righe

1. Causa più probabile — SQLite tenta il lock esclusivo alla chiusura di una lettura WAL.
2. Il file principale è aperto in sola lettura e il kernel rifiuta il lock di scrittura con EBADF.
3. Le chiusure riguardano versione, fotografia e, solo per una copia nuova, controlli del temporaneo.
4. Danno all’originale per questo errore — no. Il checkpoint automatico non parte.
5. Perdita del WAL per questo errore — no. La copia nuova consolida il WAL separatamente.
6. Backup v15 del 15 verificato direttamente — no. I controlli sulla v16 non bastano.
7. Controllo incompleto possibile — sì. Due conteggi falliti possono risultare uguali.
8. Correzione — mantenere PA-25, rifiutare conteggi ignoti e verificare le chiusure sul Tab.
