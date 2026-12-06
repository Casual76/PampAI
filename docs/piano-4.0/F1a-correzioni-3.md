# F12.pampai.1a · Terzo giro: le ultime correzioni — brief

La seconda verifica (`docs/piano-4.0/revisioni/F1a-verifica-2-neon.md`, **leggila per intera**) dice che il disegno nuovo
è solido e che si può unire dopo quattro correzioni (D1–D4); D5–D8 sono piccole e si fanno nello stesso giro.

## Le correzioni

1. **D1 · «Ricomincia» e l'avvio in fila.** Il cambio d'archivio diventa un metodo di `DataStartup`, dentro il suo `gate`
   (`Mutex`): dentro il lucchetto si controlla che l'ultimo giro sia finito in un fallimento che offre «Ricomincia» (passo
   del database), si porta subito lo stato a `Running`, si fa `startFreshArchive`, si aggiorna `recovery` e si fa il giro
   nuovo **prima** di rilasciare il lucchetto. `FreshStart.confirm` passa da lì e basta. Il database `@Singleton` non deve
   mai poter restare aperto su un archivio diverso da quello scritto nello stato: se è già aperto (un giro riuscito nel
   frattempo), «Ricomincia» non fa niente e la pagina si aggiorna. Nella UI il pulsante si disabilita durante il cambio.
   Prove di concorrenza: `confirm` contro `ensureStarted()` (worker, sessione, «Riprova»), e doppio `confirm`.

2. **D2 · La fotografia senza scrivere l'originale.** Togli l'unica eccezione alla regola: **l'originale non si apre mai
   in scrittura prima di Room**, nemmeno per il checkpoint. Al suo posto:
   - sotto il lucchetto, si copiano i byte di tutto il gruppo (`pampai.db`, `-wal`, `-shm` se c'è; con un `-journal`
     caldo vale la regola che c'è già) in una cartella temporanea, e si confrontano con l'originale (SHA-256 di ogni
     file);
   - si apre **la copia** (non l'originale) per `PRAGMA quick_check` e `user_version`: SQLite può fare il checkpoint della
     copia, ed è quello che si vuole; se va, la copia consolidata si promuove come «controllata»; se no, i byte copiati
     restano come copia «grezza»;
   - la prova di D2: v6 con un `-wal` dall'intestazione rovinata, e v6 con una pagina interna rovinata e un `-wal` pieno:
     i byte dell'originale e del suo `-wal` restano identici, e c'è la copia grezza.
   Se per qualche motivo questa strada non regge, scrivilo nel report prima di tornare al checkpoint sull'originale, e in
   quel caso fai prima i controlli di sola lettura che la verifica propone (`journal_mode`, firma del WAL, `quick_check`).

3. **D3 · Gli errori passeggeri non offrono «Ricomincia».** `freshStartOffered = false` per `OPEN_FAILED`, I/O, memoria
   finita, `DISK_FULL`, `BUSY` e `CHECK_UNAVAILABLE` (anche in `afterHotJournal`, nei due `catch`, e in
   `checkMarkedCorruption` con la risposta vuota di `quick_check`, che è «controllo non disponibile», non «rovinato»).
   «Ricomincia» solo per una corruzione confermata da SQLite. Prove per ognuno.

4. **D4 · Il caricatore delle chiavi senza attese sotto il lucchetto.** Sotto il `Mutex` solo i millisecondi di file e
   store; `finish()` subito; la verifica di rete fuori dal lucchetto, in un lavoro tracciato che si cancella prima di ogni
   nuova scrittura (così una verifica vecchia non finisce dopo un `clear` o un `import` nuovo). Prova: un secondo
   broadcast durante una verifica lenta cancella subito il file e chiude.

5. **D5–D8**, come propone la verifica:
   - D5: l'avviso di un problema legato al nome dell'archivio (o ignorato se l'archivio è un altro);
   - D6: se lo stato degli archivi non si legge, l'elenco «da parte» si ricostruisce dagli archivi `pampai*.db` presenti;
   - D7: niente lettura di file sul filo principale in `MainActivity`, e via la `reload` doppia;
   - D8: `CopyRegistry.read()` accetta solo `controllata`/`grezza` e un nome valido; i rinvii in sospeso legati
     all'archivio (o ripuliti con «Ricomincia»); gli errori di `AlarmManager` almeno nel registro.

## Cosa resta uguale

Tutto il resto del secondo giro. Schema fermo alla 7, niente engine, niente dispositivi, niente push. Le prove rosse sul
codice di `4bf90a1` dove il difetto c'era.

## Quando è finita

Il giro intero verde, gli APK con lo SHA-256, il report `docs/piano-4.0/F1a-correzioni-3-report.md` (tabella D1–D8), il
commit della verifica di Neon e di questo brief, e un messaggio breve.
