# F12.pampai.6b2-bis · Verifica 3 · «Nuova chat da qui», Room v15, il punto 0

**Revisore:** Opus, indipendente, solo lettura. **Data:** 13/12/2026.
**Cosa ho guardato:** `git diff 633c21d e06e6c6` (`359193c`, `17a9028`, `ba20cca`, `e06e6c6`) nel worktree
`D:\t3-worktrees\pampai\f12-6b2`, ramo `f12/6b2-azioni`. Ho letto il brief (riquadro, § 6 intero, §§ 9.5, 9.5b, § 13), la
verifica 2 (`D:\pampai-build\f12-6b2\qa\F6b2-verifica2.md`), `brief-comune.md` e il § 10 del report. Ho seguito anche il
codice fuori dal diff che la copia tocca: il registro (`receipts/OperationLedger.kt`, `ReceiptActions.kt`), la rilettura
delle playlist (`bridge/SignedPlaylistReader.kt`, `SourceBridgePolicy.kt`), la guardia della condivisione
(`AssistantEngine.kt:516–529`, `:689–698`), `DatabaseRecovery`/`DatabaseSafety`. Non ho lanciato build, prove, dispositivi
né rete. La suite (1.829 prove, 0 fallite) la prendo dal report.

Percorsi: **C/** = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`, **F/** =
`feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`. Le righe sono quelle di `e06e6c6`.

## Verdetto: **UNISCE**

Nessun rilievo bloccante. La migrazione è pulita, la copia del ramo fa quello che chiede il § 6 e la barriera contro le
azioni doppie (§ 6.3b) regge anche nei casi difficili (`UNCERTAIN`, versione sorella). Il punto 0 e le tre aggiunte della
verifica 2 sono chiusi.

Resta **una cosa da correggere**: nella copia, la card di una playlist Spotify non si rilegge più (rilievo 1). Non riapre
l'azione, ma al tocco rovina lo stato della ricevuta copiata. È piccola: si può fare prima dell'unione, oppure come primo
ritocco dopo. Il resto sono note.

---

## 1. La migrazione 14 → 15 — a posto

- **`AutoMigration(from = 14, to = 15)`** (`C/db/PampaiDatabase.kt:525–527`), `PAMPAI_DB_VERSION = 15` (`:501`). Le due
  colonne sono `@ColumnInfo(defaultValue = "NULL")`, nullabili, in fondo a `ConversationEntity` (`:62–71`).
- **`15.json` contro `14.json`, confrontati per struttura:** le stesse 32 tabelle. Cambia solo `conversations`, con
  `forkedFromId INTEGER DEFAULT NULL` e `forkedFromTitle TEXT DEFAULT NULL` in coda al `createSql`. Indici, chiavi esterne e
  viste sono uguali. Cambia anche la `setupQuery` dell'`identityHash`, com'è normale. In `core-assistant/schemas` l'unico
  file nuovo è `15.json`.
- **`14.json` fra gli immutabili:** lo SHA-256 a fine riga LF del file a `633c21d` l'ho ricalcolato io: è
  `f166dc2a…b3a1b450`, uguale a quello della prova (`Migration14To15Test.kt:194`).
- **`Migration14To15Test`:**
  - le righe v14 sono realistiche: l'albero con una sorella fallita, una temporanea, un allegato, uno scambio con
    `attachmentRef`, un riassunto, una scrittura, un consumo, un ricordo, una finta chiave;
  - controlla `user_version`, le colonne nullabili e a `NULL`, tutte le tabelle contate, otto tabelle confrontate riga per
    riga, `conversations` sulle colonne v14, `foreign_key_check`, `integrity_check`, nessun indice né chiave esterna nuovi e
    `runMigrationsAndValidate`;
  - poi usa davvero Room v15 e `repository.delete`.

  È fatta bene.
- **La copia di sicurezza:** `DatabaseSafety.kt:507` dà il nome dalla versione sul disco (`pampai.db.v14-backup`), senza
  cambi. Si guarda al passo M.
- **Tornare a un PampAI v14:** `DatabaseRecovery` vede la versione 15 sul disco, dà `BackupResult.Newer` e lancia
  `NEWER_DATA` (`C/di/DatabaseModule.kt:174`). Non c'è nessun `fallbackToDestructiveMigration` (`:225`). I dati restano
  intatti e PampAI v14 non li apre: è il comportamento già noto delle migrazioni di prima. Al Tab, alla fine, la v15 va
  disinstallata (§ 10.8 del report).
- **Nient'altro tocca lo schema:**
  - `clearForkedFrom` e `writesOf` sono query, non colonne;
  - l'unica strada che cancella una riga di `conversations` è `ConversationsRepository.delete`
    (`C/db/ConversationsRepository.kt:1245`), che azzera il legame (`:1247`). Anche `deleteTemporary` passa di lì;
  - `deleteAll` svuota tutto.

## 2. La copia del ramo — a posto, con il rilievo 1 e la nota 2

Ho controllato, in `C/db/ConversationsRepository.kt:1105–1226`:
- **Il cammino:** si copiano solo gli antenati della risposta scelta (`MessageTree.ancestors`), che deve essere `DONE`, e
  nessun messaggio del cammino può essere `PENDING`/`STREAMING`. Il cammino si rilegge dentro la transazione (`:1177`). I
  padri si rifanno e `memoryNoticesJson` va a null.
- **Gli allegati:**
  - ogni file ha un nome unico, `now-UUID8-nome` (`:1309–1310`), quindi due allegati con lo stesso nome non si scontrano;
  - un file che manca o non si apre si salta e si conta. Il file a metà si cancella (`:1119–1126`);
  - un errore di scrittura cancella i file già copiati, anche dentro `NonCancellable` (`:1129–1133`);
  - lo spazio si controlla prima, senza traboccare (`:1113`);
  - se la transazione fallisce, i file si cancellano (`:1135–1141`), e quelli rimasti senza riga anche (`:1142`);
  - solo le domande hanno allegati (`:577` è l'unico `insert` di prima), quindi non se ne perdono sulle risposte.
- **La storia lunga:** `remapRefs` rifà solo gli `attachmentId`, e mette `-1` per un allegato mancante. La chiave di
  `exchange_records` è `messageId`, quella di `branch_summaries` è `coveredMessageId`. Tutte e due sono rifatte, quindi
  l'`upsert` non può sovrascrivere le righe di partenza. Il `fence` è un segno a caso e si può copiare.
- **Il registro (6.3b):**
  - si copiano le scritture per linea, in ogni stato, con `operationId` nuovo e la linea sulla domanda nuova;
  - `messageId` va sulla risposta nuova, oppure sulla domanda;
  - l'indice unico non si può scontrare;
  - `priorWrite` (`C/db/OperationEntity.kt:31`) blocca, perché `attemptId != :attempt` vale per qualunque tentativo nuovo;
  - le letture non si copiano.

  Il filtro nuovo delle ricevute (`:466`, `it.messageId != node.message.parentId`) non cambia le chat di prima. Ho
  controllato che il registro scriva sempre `messageId = assistantId` (`C/runtime/AssistantEngine.kt:530`), e che l'altra
  `reserve` (`acceptRead`, `:749`) scriva solo letture. **Vedi il rilievo 1** per la card Spotify.
- **La transazione:** è una sola, coi messaggi per primi. `beforeCopyCommit` la prova a metà.
- **Non mentre Aria lavora:** lo controllano la pagina (`canBranch`, `F/chat/AnswerActions.kt:286–287`, e
  `newChatFromHere`, `F/chat/ChatViewModel.kt:1570`) e il repository (`copyablePath`).
- **La temporanea su tre livelli:** `keep` c'è in tutti e tre. Solo `newChatFromHere` lo passa. L'osservatore di `init`
  (`F/chat/ChatViewModel.kt:1011–1019`) non butta niente quando la chat aperta è temporanea, quindi non si porta via la copia.
- **D-5:** `delete` azzera `forkedFromId` nella stessa transazione e lascia `forkedFromTitle`.

## 3. La chat — a posto

- **La voce «Nuova chat da qui»:** c'è nel menu ⋯ e nella pressione lunga (`answerMenu`, `F/chat/AnswerActions.kt:273–279`),
  spenta mentre la copia è in corso. C'è anche in TalkBack (`:317`), ma non durante la copia. In tutti e tre i posti vale
  solo su una risposta `DONE` e senza Aria al lavoro su questa chat.
- **La barra:**
  - con un ramo, il titolo in linea e il sottotitolo «Continuata da «‹nome›»» o «Temporanea · Continuata da …»
    (`F/chat/ChatRoute.kt:410–419`, `:575–587`);
  - il tasto del ramo apre la chat di partenza, oppure è spento con `enabled = !fork.deleted`. Anche il tocco passa da
    `fork.id?.let`, quindi a chat cancellata non apre niente;
  - `ForkOrigin.observe` segue i cambi di nome e la cancellazione.
- **Il cassetto:**
  - il segno sta in `trailing`, prima di «…». `FluidSidebarRow` mette `trailing` in coda alla stessa riga
    (`engine/…/FluidSidebar.kt:465`), quindi il testo delle altre righe non si sposta;
  - sulle schede sta accanto alla data, nei risultati da `SearchHit`;
  - con il titolo nascosto, è nascosto anche il titolo di partenza (`C/search/PampaiSearchIndex.kt:494–497`);
  - nessuna query per riga.
- **Il file di Condividi:** `ForkOrigin.of` legge il nome di adesso, o quello di quando è nato il ramo. Un nome vuoto si
  scrive «una chat senza titolo» (`C/chat/ChatMarkdownExport.kt:65`).
- **D-2, D-5 e D-6 sono rispettate:**
  - lo stesso titolo, con `autoTitled = true`;
  - il nome si può cambiare;
  - a chat di partenza cancellata il nome resta e il tocco è spento;
  - la scritta è «Continuata da».
- **Regressioni:** non ne ho viste.
  - Nella riga delle azioni cambia solo l'anteprima (`F/chat/ChatMessages.kt:329`).
  - `AnswerActions` si rifà anche quando cambia `copying`.
  - L'osservatore delle ricevute (`F/chat/ChatViewModel.kt:975`) prende ora anche le righe legate a una domanda della
    copia, ma finiscono nella base e non suonano (nota 4).

## 4. Il punto 0 e le tre aggiunte della verifica 2 — chiusi

- **Punto 0 e verifica 2.1:** `AriaCopy.of` (`F/chat/MarkdownLite.kt:47–50`) passa da tre strade:
  - il tasto «Copia» (`F/chat/AnswerActions.kt:366`);
  - l'azione TalkBack «Copia» (`:309`, che chiama la stessa `onCopy`);
  - il foglio, cioè il testo mostrato e «Copia tutto» (`F/chat/SelectTextSheet.kt:52`, `:78`).

  Una riuscita resta identica. Una `CANCELLED`/`FAILED` perde i marcatori fuori dal codice, e il codice in linea `x[[1]]`
  resta intero. `stoppedCopyHasNoChipMarkers` controlla tutti e tre i punti, ed era rossa prima. **Chiuso.**
- **Verifica 2.2:** `remember(text, settled) { if (settled) liftPreview(text) else null }`.
  `previewWaitsForTheFinishedAnswer` era rossa prima (sei anteprime). **Chiuso.**
- **Verifica 2.3:** `talkBackRegenerateOpensItsMenu` controlla «Di nuovo» e le quattro varianti.
  `talkBackRetryMenuWithoutText` controlla il menu di «Riprova» con due servizi e nessun invio. **Chiuso** per il menu.
  Manca il ramo «un servizio solo = riprova subito» che la verifica 2 suggeriva: è nella nota 5.
- **Resta aperta**, ed era facoltativa: «Leggi» su una fermata dice ancora il pezzo di marcatore tagliato
  (`C/voice/PlainText.kt`, non toccato). Nota 6.

---

## Rilievi

### 1. Nella copia, la card di una playlist Spotify non si rilegge più e il tocco ne rovina lo stato — **da correggere**

- **Dove:**
  - `C/db/ConversationsRepository.kt:1206–1209`: la scrittura copiata prende un `operationId` nuovo, ma `resultJson` resta
    com'era, con `"operation":{"id":‹id di partenza›}`;
  - `C/bridge/SourceBridgePolicy.kt:75–80`: `forReceipt` lega la rilettura alla ricevuta solo se
    `original.operation?.id == operationId`;
  - `C/receipts/ReceiptActions.kt:43–51` (`open`) e `:22–27` (`reconcile`);
  - `C/bridge/SignedPlaylistReader.kt:26–30`, `:33–42`.

  Che `operation.id` sia l'id della riga del registro lo conferma `SourceReceiptPersistenceTest.kt:31`.
- **Scenario:**
  1. Nella chat di partenza Aria crea una playlist con Fluidify, e la ricevuta è `COMPLETED`.
  2. «Nuova chat da qui».
  3. Nella copia si tocca la card della playlist.
  4. `forReceipt` non riconosce la ricevuta (gli id non coincidono) e torna alle chiamate normali.
  5. Per una fonte protetta, una lettura fuori da un turno dà `TURN_READ_CONTEXT_REQUIRED`
     (`SourceBridgePolicy.kt:99–101`).
  6. `playlistReadFailure` mette `UNCERTAIN` con «Rilettura playlist non verificata».
  7. `ReceiptActions.open` lo **scrive** nella riga copiata (`db.operations().finish(...)`, `:49`).

  Nella copia la card passa da «fatta» a «incerta», mentre nell'originale lo stesso tocco funziona. Lo stesso
  `reconcile` parte anche quando «Rigenera» nella copia trova la scrittura precedente (`OperationLedger.kt:56–58`). Lì la
  lettura avviene dentro il turno, quindi forse passa come lettura normale del turno: non l'ho seguito fino in fondo.
- **Cosa non rompe:** la barriera. `priorWrite` blocca con qualunque stato, e lo strumento non riparte.
- **Correzione:** in `writeBranchCopy`, se `resultJson` ha `operation.id` uguale all'`operationId` di partenza, va
  riscritto con l'id nuovo, come fa `remapRefs` per gli allegati. La ricevuta della copia così appartiene alla sua riga,
  e il controllo di `forReceipt` resta quello che è.
- **Prova:** una scrittura Fluidify `COMPLETED` con `operation.id` copiata, poi `ReceiptActions.open` sulla riga della
  copia con un ponte finto. La rilettura deve essere legata alla ricevuta (richiesta `‹id nuovo›:read:playlist_details`),
  e lo stato deve restare `COMPLETED`.
- **Sicurezza:** alta sul meccanismo, perché ho seguito il codice riga per riga. Media sull'effetto visibile: non l'ho
  eseguito, e sui dispositivi gli strumenti che scrivono non si usano, quindi nessun collaudo lo vede.

### 2. Il segno della condivisione dopo la transazione non è protetto dalla cancellazione — **nota** (una riga)

- **Dove:** `C/db/ConversationsRepository.kt:1144–1146`: `withContext(Dispatchers.IO) { … markShared … }` dopo il commit.
- **Scenario:** la copia è già scritta. Se in quel momento si cancella `viewModelScope`, cioè si chiude la chat e il
  ViewModel finisce, `withContext` lancia `CancellationException`. La copia resta senza i segni sulle domande condivise e
  non confermate.

  Per una domanda condivisa che **non** è la prima di una chat `source = "share"`, la guardia vive solo nei segni
  (`AssistantEngine.kt:689–698`). «Rigenera» nella copia potrebbe quindi scrivere ricordi da testo non confermato. Il
  § 6.2.4 vuole che «una copia senza la guardia non resti».
- **Correzione:** il passo 4 dentro `withContext(NonCancellable + Dispatchers.IO)`, come già la pulizia dei file. Oppure,
  con la cancellazione, `delete(copy.conversationId)` dentro `NonCancellable`.
- **Sicurezza:** alta sul meccanismo. Molto bassa sulla probabilità: la finestra dura millisecondi, fra il commit e la
  scrittura delle preferenze.

### 3. Una domanda mandata durante la copia, e poi la pagina che salta alla copia — **nota**

- **Dove:** `F/chat/ChatViewModel.kt:1574–1578`. `copying` spegne solo la voce del menu, non il campo.
- **Scenario:** la copia ha allegati grossi e dura qualche secondo. Intanto si scrive e si manda una domanda nella chat di
  partenza. A copia finita la pagina apre la copia (`activeConversationId` è ancora quella), e la risposta continua nella
  chat lasciata. È lo stesso di aprire un'altra chat dal cassetto mentre Aria risponde, ma qui non l'ha chiesto chi usa
  l'app.
- **Correzione possibile:** prima di `openConversation`, ricontrollare `state.value.live?.isBusy`. Se è occupata, solo la
  notifica: la copia sta nel cassetto, come quando si è andati altrove.
- **Sicurezza:** alta sul meccanismo, bassa sul peso.

### 4. Le righe del registro legate a una domanda finiscono in `receipts` della domanda — **nota**

- **Dove:** `C/db/ConversationsRepository.kt:466`. La prima metà del filtro (`it.messageId == node.message.id`) attacca
  alla **domanda** della copia la scrittura della sorella non copiata, che lì ha `messageId` = la domanda.
- **Effetto oggi:** nessuno di visibile. Le bolle delle domande non disegnano ricevute, e l'osservatore di
  `ChatViewModel.kt:975` le mette nella base.

  Una differenza piccola c'è. In una copia, se un «Rigenera» della risposta fallisce, `acted` (`ChatViewModel.kt:614`)
  non vede la scrittura della sorella, quindi il riprovo automatico può partire dove nell'originale non partirebbe. Il
  registro lo ferma comunque.
- **Correzione possibile:** escludere dalla prima metà le righe `isWrite` su un nodo `USER`. Non è urgente.
- **Sicurezza:** media.

### 5. Manca la prova del «Riprova» di TalkBack con un servizio solo — **nota** (solo una prova)

- `talkBackRetryMenuWithoutText` prova il menu con due servizi. Il ramo «un servizio solo, quindi riprova subito», nuovo
  nel giro 1, resta senza prova. La verifica 2 lo suggeriva. Basta una riga in più nella stessa prova: `ChatVmFixture` con
  un servizio solo, e `submitted` cresce senza menu.
- **Sicurezza:** alta che la prova manchi, bassa su un difetto vero.

### 6. «Leggi» su una risposta fermata legge il pezzo di marcatore tagliato — **nota** (già facoltativa nella verifica 2)

- `C/voice/PlainText.kt:46`, `:54` togliono solo i marcatori interi, quindi «… [[segue:Fa» si legge «segue Fa». La
  correzione è `AriaChips.withoutMarkers` prima di `PlainText.reading` per le non riuscite, come `AriaCopy`. Può andare
  nella `.6b3`.
- **Sicurezza:** alta.

---

## 5. I punti aperti del § 10.10 — cosa raccomando

| Punto | Raccomandazione |
|---|---|
| **Il modello della chat di partenza non passa alla copia** | **Portarlo**, ma non qui: da chiedere ad Alessio con una riga nel report. `chat.‹id›` non è una chiave nuova: è la famiglia di chiavi che ogni chat scrive quando si sceglie un modello (`C/runtime/ModelSelection.kt:74–97`), e `forget` la pulisce già alla cancellazione. Il «nessuna chiave nuova» del brief parla di chiavi di tipo nuovo. Basta una chiamata in `newChatFromHere` per le copie non temporanee (le temporanee non salvano, `:85`). Oggi la copia prende `last`, che spesso è lo stesso modello: per questo non è urgente. |
| **La card della sveglia di una sorella non compare nella copia** | **Va bene così.** È quello che chiede il § 6.3b («blocca ma non mette una card sotto una risposta che non l'ha fatta»), e la barriera è provata dal motore (`copiedSisterWriteStillBlocks`). Se un giorno si vuole far vedere che sulla linea c'è un'azione fatta, va fatto con una riga apposta, non con la card di un'altra versione. |
| **«Non mentre Aria lavora» solo per questa conversazione** | **Va bene così**, e il brief va allineato. Il lavoro dell'overlay o su un'altra chat non tocca il cammino da copiare. L'apertura della copia è la stessa `open` che il cassetto fa già durante quel lavoro. Con `runtime.isBusy` la voce sparirebbe senza motivo. Il ricontrollo della nota 3 basta. |
| **I file copiati senza riga se il processo muore** | **Va bene così per ora**, come chiede il brief (PA-25 vieta di cancellare per esclusione). Se un giorno pesa: un piccolo registro dei file preparati (l'elenco **esplicito** dei percorsi, scritto prima della copia e tolto dopo il commit), che all'avvio cancella solo quei percorsi. Quella è cancellazione per elenco, non per esclusione. Vale anche per `stage` di oggi. Bassa priorità. |

## 6. Le prove e le mutazioni

- **Le 13 mutazioni guardano il comportamento giusto.** Ognuna rimette il difetto che il § 6 vuole evitare, e almeno una
  prova cade sul comportamento, non sulla forma:
  - T5a e T5b fanno partire lo strumento finto dal motore vero;
  - T7 fa partire l'estrattore;
  - T4 cade sia nella migrazione sia nel repository;
  - T3a e T3b separano la pagina dal repository.

  Il metodo (mutazioni dopo i commit, perché le funzioni nuove sul codice di prima non si compilano) è quello del § 9.3, e
  va bene. P0 e V2 erano rosse davvero prima.
- **I buchi:**
  - nessuna prova riapre una **ricevuta copiata** (`ReceiptActions.open`, `reconcile`): è il rilievo 1;
  - nessuna prova della cancellazione dopo il commit: nota 2;
  - il percorso della temporanea dalla pagina (`newChatFromHere`, poi `keep`, poi l'osservatore) è provato con un archivio
    finto. La parte vera è provata solo nel repository (`temporaryCopyKeptByKeep`). La somma regge, ma l'ordine fra
    `dropTemporary(keep)` e l'osservatore lo vede solo il collaudo (B3);
  - `deleteTemporary` che salta una cancellazione fallita (un comportamento nuovo) non ha una prova sua;
  - «Riprova» di TalkBack con un servizio solo: nota 5.

## 7. Invarianti — rispettati

- `AskInput(strictToolExecution = true)`: i tre punti (`C/runtime/AssistantEngine.kt:892`, `:1661`,
  `C/assist/AssistExecutor.kt:391`) non sono toccati.
- Niente pollici e niente «Pensa di più»: nel codice aggiunto non c'è nessuna stringa o voce del genere.
- La guardia del dex: il report dà gli stessi numeri del giro prima. In `AssistantEngine` cambia una riga
  (`dropTemporary(keep)`), e la copia sta nel repository, in funzioni sue.
- Il diff non tocca `engine/`, `engine.properties`, i file Gradle, i manifest, `piano.md` e `STATO.md`.
- Nessuna chiave vera: le righe che sembrano chiavi nelle prove sono finte e lo dicono. Nel codice aggiunto non c'è
  nessun segreto.
- I nomi dei `@Test` nuovi sono sotto i 50 caratteri: il più lungo ne ha 34.
