# Revisione del brief F12.pampai.6b2 «Le azioni» (Sonnet 5.5)

- **Cosa ho letto:** `docs/piano-4.0/F6b2-brief.md` (995 righe, tutto), il § 5 `.6b2` e il § 6 di `piano.md` come stanno su
  `main` (`a2cd3b7`: nel worktree c'è ancora la versione vecchia), `esplorazione/decisioni-chat-9-12.md`, `brief-comune.md`,
  `STATO.md`, `F6b1-report.md` e i verbali `revisioni/F6b1-*`.
- **Cosa ho controllato nel codice:** l'engine R36 (`engine/` a `9ef28de`, sola lettura) e il ramo `f12/6b1-pagina-risposta-aptica`
  a `c5c76a7`. Non ho eseguito niente (nessuna build, nessuna prova): è una lettura.
- **Ruolo:** revisore indipendente. Non ho toccato il brief.

## Verdetto: **DA CORREGGERE**

Il brief è costruito bene: le API dell'engine esistono quasi tutte con la firma giusta, le decisioni D-1…D-4 e DC-3/DC-4
sono rispettate, la `.6b3` e la `.6c` non entrano. Ma ci sono **2 bloccanti** (una prova che non può passare com'è scritta;
un buco di sicurezza nella copia della chat) e **8 importanti** (confini dei moduli, prove vecchie che si rompono, un livello
mancante in `dropTemporary`, privacy del file, ecc.). Sono tutti correggibili con poche righe nel brief.

**Riepilogo (una riga ciascuno):**

- **B1 (bloccante)** — Le prove e il collaudo dicono «nessun `[[`» nel file condiviso e insieme «`np.array([[1, 2]])` intero»: non possono passare tutte e due.
- **B2 (bloccante)** — «Nuova chat da qui» non copia `tool_operations`, quindi «Rigenera» nella copia può rifare un'azione (sveglia, messaggio) che nell'originale era bloccata dal registro.
- **I1** — `core-assistant` non vede `engine-ui`: il `ChatShareCleanupWorker` «accanto ad `AssistFileCleanupWorker`» non può usare `FluidShareFiles`.
- **I2** — `Migration13To14Test` ha `assertEquals(14, PAMPAI_DB_VERSION)` e `MigrationsTest` ha la catena scritta a mano: si rompono a v15, e il brief non lo dice né li mette fra i file.
- **I3** — `dropTemporary(keep = newId)` non basta nella `ChatViewModel`: `deleteTemporary()` non ha `keep` e `engine.dropTemporary()` è chiamata da 5 punti.
- **I4** — § 1.2 dice `Row` «non più `FlowRow`», ma B4 vuole che la riga «vada a capo»: una `Row` non va a capo, e con le frecce delle versioni a 360 dp sfora.
- **I5** — Il file `.md` di una chat temporanea o poi cancellata resta fino a un'ora nella cache: manca il legame fra chat e file.
- **I6** — Il blocco «risposta di prima» (§ 5.3) è su più righe e può somigliare all'intestazione dei ricordi: va tolto per costruzione, non cercandolo.
- **I7** — Il segno del ramo deve dipendere da `forkedFromTitle`, non da `forkedFromId` (che diventa `NULL` alla cancellazione); mancano la lista del cassetto in blocco e `SearchHit`.
- **I8** — La copia degli allegati ingoia gli errori (disco pieno, file a metà) e produce una copia senza allegati senza dirlo; manca la guardia del doppio tocco.
- **I9** — Sul Tab il passo A1 tocca un link: apre il browser (e forse un selettore «Apri con»), contro `brief-comune.md`.

---

## 1. API e file citati

Controllati: **38** punti (engine e PampAI). Sotto, quelli sbagliati o da precisare; quelli giusti sono in fondo.

**Differenze trovate**

| Citazione del brief | Com'è davvero | Gravità |
|---|---|---|
| `AssistFileCleanupWorker` «accanto» → `ChatShareCleanupWorker` in `C/` e `FluidShareFiles.root` | `AssistFileCleanupWorker` è in `C/assist/files/AssistFileCleanup.kt:158` (giusto), ma `core-assistant/build.gradle:59–65` **non ha `engine-ui`** (e `feature-assistant/build.gradle:63` lo dice: «che :core-assistant non deve vedere») | importante (I1) |
| `Modifier.fluidContextMenu` suona `Open` a `FluidContextMenu.kt:580` | la funzione è a `:580`, il `haptics.play(FluidHapticEvent.Open)` è a `:594` | nota |
| «`FluidShareItem.file(…, title)` … `EXTRA_SUBJECT` col titolo» | `FluidShareItem.file(...)` (`FluidShareItem.kt:107`) non ha il parametro `subject`; il campo c'è (`:53`) ma si mette con `.copy(subject = …)` | nota |
| `Migration13To14Test` non è fra i file toccati | `Migration13To14Test.kt:166` `assertEquals(14, PAMPAI_DB_VERSION)`; `MigrationsTest.kt:25–31` ha la lista dei passi scritta a mano | importante (I2) |
| § 6.4 «`delete` (e quindi anche `deleteTemporary`)» | `deleteTemporary()` (`ConversationsRepository.kt:935`) chiama `delete` per ogni id: vero, ma non ha `keep` | importante (I3) |
| Test «`[[0] * 3 for _ in range(3)]` resta intero» | quel testo **non contiene** `]]`, quindi non viene toccato né da `ChipParser` (`\[\[([^\]]+)]]`) né da `hideChipMarkers` (`\[\[[^\]\n]*]]`): la prova passa anche senza il ripiego | nota |

**Giusti (con riga):** `FluidShareFileProvider` + autorità `${applicationId}.fluid.share`, non esportato, `grantUriPermissions`
(`engine-ui/src/main/AndroidManifest.xml:41`), `fluid_share_paths.xml` (`cache-path fluid-share/`); `FluidShareFiles.root` (`:36`),
`fluidSafeFileName` internal (`:347`), `FluidShareFiles.clean` (`:133`, 24 h di serie); `FluidShareIntents.send` (`:32`),
`chooser` (`:61`, toglie le attività proprie con `EXTRA_EXCLUDE_COMPONENTS`), solo `FLAG_GRANT_READ_URI_PERMISSION`;
`AiCredentialText.scrub(text, replacement)` (`:43`) e `contains`; `rememberFluidContextMenu` (`:225`, ha anche `preview`),
`fluidContextMenuAnchor` (`:310`); `FluidContextAction` (`FluidGlassModalPortal.kt:121`, con `startsSection`, `children` a un livello);
`FluidGlassModalPortal` (`:260`); `FluidSplitButton` (`:212`); le icone `ContentCopy :254`, `ExpandMore :374`, `MoreHoriz :692`,
`Refresh :866`, `Share :950`, `Stop :1004`, `VolumeUp :1106`; `FluidSmallAction` (ACT `:43`, 18 dp, `onSurfaceVariant`, senza colore né misura),
`fluidCopyToClipboard` (`:104`), `fluidShareText` (`:119`, con `FluidAssistantMarkdownOptions`); `FluidAssistantBubble` senza tocco né
pressione lunga (BUB `:307–332`, `actions` solo con `settled` `:396–404`, `modifier` al `Box` `:415`); `FluidAssistantMarkdownOptions`
(`hideChipMarkers = true`); `ChipMarker` (`MDP:617`) applicata a tutto il testo in linea compreso il codice in linea (`:327`);
`plainText(markdown, includeCode, bullets, options)` (`:561`); `FluidMarkdown(selectable = true)` (`MD:222–233`, `SelectionContainer :269–270`);
`ChipParser` (`ORC:2219–2234`: toglie ogni `[[…]]` e tocca gli spazi ovunque, codice compreso); `AskResult` è una `data class` (`:57`);
`Message.Assistant(text = answer)` in `sentTurn` (`:1466–1478`); `historyKeepsTurnContext = true` di serie (`:350`).
In PampAI: `AnswerActionRow` (`ChatMessages.kt:404–432`), `RegenerateAction :603`, `copy`/`share` `:626/:629`, `onCopy/onShare` (`ChatRoute.kt:239–240`),
`toolbar` con `subtitle` e `button(…)` (`ChatRoute.kt:354–363`), `regenerate` (`ChatViewModel.kt:1264`), `open` (`:1136`), `dropTemporary` (`:1187`),
`PAMPAI_DB_VERSION = 14` (`PampaiDatabase.kt:477`), `@Database` con le `AutoMigration` (`:480–`), `loadedToolsJson` con `defaultValue = "NULL"` (precedente identico),
`delete` (`ConversationsRepository.kt:906`), `deleteAll :941`, `fileFor :966`, `copyAttachments :986`, `PRIVATE_OUTCOMES :1164`, `toModel` (`:1103`),
`AssistantRequest` (`AssistantRuntime.kt:57`), `AssistantEngine` `:455–465`, `:910`, `:992`, `:1035`, `:558`, `:676–684`,
`PromptBuilder.buildTurnContext :128`, `stripMemoryFromTurnContext :152`, `OperationEntity` (`:7`, indice unico), `AriaMarkdown` (`shown`, `cutOpenChip`),
`PlainText.inline` (toglie gli apici e poi i `[[…]]`), `ScriptedProvider` (enum `:28–40`, `step :152`), `compose-material-icons-extended` (`libs.versions.toml:39`), `ChatShare…` nessuno (nuovo).

**Il piano** (`main`): § 5 `.6b2` dice «nessun cambio di schema» e § 6 che «.6b1…6c non toccano lo schema»: il brief lo dichiara e
lo lascia all'orchestratore (§ 6.5 del brief). Bene. Dentro non ci sono pezzi della `.6b3` (domanda in cima, suggerimenti, pagina vuota) né
della `.6c` (campo, «+»): nemmeno un accenno. Le decisioni DC-3 e DC-4 sono rispettate (nessun `deep`, nessun pollice) e c'è una prova
(§ 9.1.6). D-1…D-4 sono riportate fedelmente (vedi § 5 sotto per un punto da segnare come [O]).

---

## 2. La migrazione Room v15

**L'impianto è giusto.** Due colonne nullabili `@ColumnInfo(defaultValue = "NULL")` in `conversations`, `AutoMigration(14, 15)`:
identico alla `13 → 14` (`loadedToolsJson`), che Room genera come due `ALTER TABLE … ADD COLUMN`. Niente chiave esterna e niente
indice è la scelta prudente (una FK verso la stessa tabella non si aggiunge con un `ALTER` che Room riconosca). `delete` che mette
`NULL` dentro la sua transazione è l'unico posto giusto: `deleteTemporary` passa da `delete` per ogni id, `deleteAll` le cancella tutte.
Per far funzionare l'`UPDATE conversations SET forkedFromId = NULL WHERE forkedFromId = :id` serve una query nuova nel DAO (il brief
non lo dice ma è ovvio; lo scrivo solo perché va nella lista dei file: `ConversationDao` sta in `PampaiDatabase.kt`, che c'è).

**Conflitti con le altre sottofasi.** Nessuno ramo aperto ha una versione sopra la 14 (ho guardato `main` e i rami `f12/*`: 7, 8, 9, 14).
`STATO.md` dice che la `.5` aspetta P-36a (R38) e la `.27a` non è iniziata, quindi la v15 è libera. Ma:

### I2 · Le prove vecchie che si rompono a v15 — **importante**
- **Dove:** `core-assistant/src/test/.../db/Migration13To14Test.kt:166` (`assertEquals(14, PAMPAI_DB_VERSION)`) e `MigrationsTest.kt:25–31`
  (la lista dei passi `listOf(… 13 to 14)` è scritta a mano e finisce con `assertEquals(PAMPAI_DB_VERSION, steps.last().second)`).
- **Il problema:** il brief dice «`MigrationsTest` va a 15» (giusto) ma non nomina `Migration13To14Test`, che cade con `expected:<14> but was:<15>`.
  Inoltre il § 12 elenca i file della sottofase e quel test non c'è: l'implementatore può credere di non poterlo toccare, mentre la regola
  «tutte quelle di oggi verdi» e «`7.json..14.json` intatti» lo spingono in due direzioni.
- **La correzione:** scrivere che `Migration13To14Test.schemasV7ToV13KeptAndV14Exported` passa da `assertEquals(14, …)` a `assertTrue(PAMPAI_DB_VERSION >= 14)`
  (come fanno `Migration9To10`…`12To13`), che `MigrationsTest` aggiunge `14 to 15` in entrambe le liste, e che `Migration14To15Test` mette **anche `14.json`**
  (identityHash `33b6f441…`, SHA-256 da calcolare) nella mappa dei file immutabili accanto a 7…13. Aggiungere i due test al § 12.

### Le prove di migrazione bastano? — in gran parte sì
Il § 9.5b copre: `user_version = 15`, le due colonne nullabili e `NULL`, righe di prima uguali, `foreign_key_check`, `integrity_check`, schema che
combacia con `15.json`, nessun vecchio schema cambiato. Due aggiunte utili (note):
- **N-2a:** dopo la migrazione, **usare davvero** il database: aprire con Room, inserire una conversazione con `forkedFromId`/`forkedFromTitle` e cancellare
  la conversazione di origine (la prova di `delete` che azzera il legame sta già in `CopyBranchTest`, ma una piccola nella migrazione dice che le colonne sono scrivibili).
- **N-2b:** la prova sul Tab (passo M) dipende da `adb exec-out run-as … cat databases/pampai.db` con il `-wal`. Dopo `am force-stop` il `-wal` può avere ancora righe non
  riportate nel file principale: scrivere di copiare **sempre** `pampai.db`, `-wal` e `-shm` insieme e di aprire la copia con `sqlite3` (così checkpoint fa il resto).
  Il brief dice «col `-wal` se c'è»: va bene, basta aggiungere `-shm`.

### Il collaudo dal APK della `.6b1` (passo M) — corretto
L'idea (installare la `.6b1`, fare i dati, `install -r` la `.6b2`, copiare il database prima e dopo) è la stessa che ha funzionato per `v13→v14`.
Controllato che `pampai.db.v14-backup` è il nome vero (`DatabaseSafety.kt:498–507`: `<nome>.v<versione>-backup`). Una cosa da precisare: «`versionCode`
uguale o più alto» — con `install -r` un `versionCode` **uguale** va bene, ma se la `debug` della `.6b2` ha un `versionCode` **più basso** `adb` rifiuta; il brief già lo dice. Basta.

### Nota — la v15 va riservata
Se si usa la linea di taglio, Room resta a v14 fino alla `.6b2-bis`: scrivere che **la v15 resta riservata alla `.6b2-bis`** (nessun altro ramo la prende nel frattempo),
altrimenti la regola «la prossima prende la v16» non regge. Oggi non c'è nessun candidato (le sottofasi che toccano lo schema sono dopo), quindi è una frase sola.

---

## 3. Il file `.md` condiviso

Il disegno è sicuro nelle parti che contano: provider non esportato, solo lettura (`FLAG_GRANT_READ_URI_PERMISSION`, mai `WRITE`), file sotto `cacheDir/fluid-share/`,
niente allegati (solo il nome), nessun record degli scambi, `AiCredentialText.scrub`. Manca questo:

### I5 · Il file sopravvive alla chat che l'ha generato — **importante** (privacy)
- **Dove:** § 2.4–2.5.
- **Il problema:** il file vive «al più un'ora», ma la cartella è `chat-‹uuid›` senza nessun legame con la conversazione. Se Alessio condivide una **chat temporanea**
  («sparisce quando la lasci») o **cancella la chat** o fa «Ricomincia con un archivio nuovo» (PA-25), il contenuto resta in chiaro nella cache fino a un'ora (e se il lavoro di
  WorkManager viene rimandato dal sistema, di più). È proprio il caso che la promessa delle temporanee e il gesto di cancellare vogliono evitare.
- **La correzione:** un piccolo registro delle cartelle `chat-*` create in questo processo (nome → id della conversazione, in memoria e/o in un file indice nella stessa cache),
  così: `dropTemporary`/`delete` della conversazione tolgono le sue cartelle; `deleteAll` e il «Ricomincia» tolgono **tutte** le `chat-*`. Se non si vuole il registro:
  almeno `deleteAll`/«Ricomincia» e `dropTemporary` fanno la pulizia di **tutte** le `chat-*` (si perde il file di un'altra chat condivisa da poco: è accettabile, il file era per
  un gesto già fatto). Una prova: condividi da una temporanea, lascia la chat, la cartella non c'è.
  (Non mettere l'id della conversazione nel percorso del `Uri`: il ricevente lo vedrebbe.)

### I1 · Dove vivono il lavoro e la pulizia — **importante**
- **Dove:** § 2.5 e § 12 («`ChatShareCleanupWorker` … accanto ad `AssistFileCleanupWorker`»), § 9.2b.6.
- **Il problema:** `core-assistant` non vede `engine-ui` (`core-assistant/build.gradle:59–65`; `feature-assistant/build.gradle:63`). `FluidShareFiles.root/clean/Folder`
  stanno in `engine-ui`. Il worker accanto all'altro, in `C/assist/files/`, non può chiamarle.
- **La correzione:** decidere. Strada semplice: il worker e la pulizia in `core-assistant` con la costante `"fluid-share"` (e `chat-`) scritta a mano, **più una prova nel modulo
  `feature-assistant`** che `FluidShareFiles.Folder == "fluid-share"`; la condivisione vera (`FluidShareItem`, `FluidShareIntents`) in `feature-assistant` (`F/chat/ChatShare.kt`,
  nuovo, da aggiungere al § 12). Lo schedulatore parte da `PampaiApplication.onCreate` come per `AssistFileCleanupWorker.schedule` (`app/…/PampaiApplication.kt:105`).

### Altri punti (note)
- **«Al più un'ora» non è garantito.** WorkManager può ritardare un lavoro di ore con Doze; la regola vera è «ogni condivisione e ogni avvio tolgono le cartelle vecchie di un'ora» + il
  lavoro; l'engine ha comunque `FluidShareFiles.clean` a 24 h. Il criterio § 11 dice «cancellato entro un'ora»: scrivere «la regola cancella tutto ciò che ha più di un'ora; il lavoro
  la fa girare a app chiusa, quando il sistema lo permette». Una conseguenza da dire nel report: una bozza di mail con il file allegato, riaperta dopo due ore, può non trovarlo più.
- **Il nome del file.** La regola «lettere, cifre, spazi e `-_.,()`, il resto `_`, al più 60» lascia casi brutti: un titolo di sole emoji diventa `____.md`; un titolo che comincia con `.`
  dà un file nascosto (`.md`); `CON`/`NUL` e nomi con punto finale sono un problema se il file va su un PC; il titolo con a capo; due `_` di fila. Aggiungere: «lettere» = `Character.isLetterOrDigit`
  (accenti sì), si comprimono i `_` ripetuti, si tolgono `.`, spazi e `_` agli estremi, e se resta vuoto o fatto di soli `_` il nome è «Chat con Aria». Una prova con questi casi. (Il titolo
  intero va invece nel `# …` del file, senza pulizia, solo con `scrub`.)
- **Chat enorme.** Nessun tetto, e il testo si prepara «su `Dispatchers.IO`» ma non si dice come. Scrivere: si legge solo `messages.text` del ramo (come fa la lista della chat, non i record degli scambi),
  si scrive in streaming con un `BufferedWriter` (non un `String` unico), `scrub` per messaggio (non sull'intero file), il lavoro è annullabile (uscendo dalla chat), e un tetto [O] (per esempio 5 MB):
  oltre, il file si ferma con una riga «_(chat troppo lunga: il file si ferma qui)_» e la notifica lo dice. Un messaggio solo molto grande è già gestito dalla `CursorWindow` come nella lista.
- **Doppio tocco.** «Condividi» mentre il file si prepara (≥ 300 ms) va spento, o apre due selettori e fa due cartelle.
- **Chat temporanea:** il § 2.3 la include con la riga «Chat temporanea»; va bene come scelta [O] **se** si fa I5 (se no il file la tradisce).
- **Prova dell'Intent in Robolectric (§ 9.2b.5).** Chiede un `Uri` `content://${applicationId}.fluid.share/…`. In un modulo libreria `${applicationId}` del provider non è risolto come nell'app, e
  l'engine stesso scrive che il `FileProvider` sul JVM di Windows non trova le sue radici (`FluidShareFiles.kt:123–126`, `overrideUrisForTesting`). Scrivere: la prova usa
  `FluidShareFiles.overrideUrisForTesting` per la forma dell'`Intent`, e l'autorità vera si controlla **nel manifest risultante dell'app** (il brief già lo chiede nel § 2.4: renderlo un controllo
  esplicito con `processDebugManifest`), più il collaudo B1 con `content read`.
- **Soggetto (`EXTRA_SUBJECT`).** `FluidShareItem.file(…)` non lo prende: `.copy(subject = titolo)`.
- **`scrub` sul titolo e sul nome degli allegati**, non solo sui testi: un allegato chiamato `token-….txt`/un titolo scritto da Aria con una chiave non devono uscire. Il § 2.3 dice «ogni testo»:
  chiarire che include titolo, «Continuato da» e nomi.
- **Condividi sotto una risposta fallita:** § 1.1 dice che la fallita «mostra quello che mostra oggi» (oggi **non** ha Condividi, `ChatMessages.kt:419`), § 1.2 e § 9.2b.7 dicono che c'è.
  Scegliere: Condividi sempre (e correggere la frase del § 1.1).

---

## 4. «Nuova chat da qui»

La tabella del § 6.1 è completa e le scelte sono sensate (id nuovi, `parentId` rifatti, file copiati, `runs` senza gettoni, record rifatti con `remapRefs`, riassunto, niente `memoryNoticesJson`).
Verificato nel codice: `exchange_records` e `branch_summaries` hanno chiavi esterne con cascata (`LongHistory.kt:35–77`): nella transazione le righe dei messaggi vanno scritte **prima**
(il brief lo lascia intendere: lo scrivo perché il commento di `delete` «non ci sono chiavi esterne» è vecchio e potrebbe confondere). `observeTotals` somma `promptTokens/completionTokens/costUsd` (`PampaiDatabase.kt:370–374`): i tre a `null` bastano.

### B2 · «Rigenera» nella copia può rifare un'azione — **bloccante**
- **Dove:** § 6.1 (riga «ricevute, chiamate, consumi: no»), § 5.5, § 9.5.6.
- **Il problema:** la rete contro le azioni doppie è `OperationLedger`: `lineageId` è l'**id del messaggio utente salvato**, indice unico `(conversationId, lineageId, equivalence)`
  (`OperationEntity.kt:7`, `OperationLedger.kt:10–16`; il § 5.5 del brief stesso la cita). La copia ha **id nuovi** e nessuna riga di `tool_operations`: la copia di una risposta che ha messo una sveglia
  o mandato un messaggio non ha più la guardia, e «Rigenera» / «Più breve» **su quella risposta, nella copia**, può rifare l'azione. Il § 9.5.6 («Non copiati: `tool_operations`») mette il buco in una prova.
  La riga «Riscrivi solo il testo» (§ 5.2) è una richiesta al modello, non una barriera. In più la card della ricevuta non c'è nella copia: Alessio non vedrebbe nemmeno che l'azione era già stata fatta.
- **La correzione:** scegliere e scrivere una delle due:
  1. copiare le righe `tool_operations` **di scrittura** (`isWrite`) del ramo con `conversationId`, `messageId` e `lineageId` nuovi (stato e `equivalence` uguali), tenendole nascoste dalle card se si
     vuole (il registro conta, la lista no); oppure
  2. nelle risposte copiate che nell'originale avevano una scrittura (un `run` con `toolTracesJson` di scrittura o una riga `isWrite`), la copia **non offre** «Rigenera» e le varianti (solo «Copia»…) e il
     menu lo dice in una riga.
  Con (1) la prova 9.5.6 diventa «le scritture sì, le letture e i consumi no» e si aggiunge «rigenerata nella copia, nessuna seconda operazione».

### I3 · `dropTemporary(keep = newId)`: manca un pezzo — **importante**
- **Dove:** § 6.6.
- **Il problema:** il brief lo mette in `ChatViewModel.dropTemporary` (`:1187`), ma quella è solo un involucro di `engine.dropTemporary()` (`AssistantEngine.kt:1861`), che chiama
  `conversations.deleteTemporary()` (`:935`), il quale butta **tutte** le temporanee. Il VM la chiama da `open` (`:1153`), `newConversation` (`:1121`), `onCleared` (`:1198`) e dall'osservatore in `init` (`:830`),
  più `HistoryViewModel:121`. La copia temporanea è creata prima di `open(newId)`: il `dropTemporary()` di `open` la butta via con l'originale. Serve il parametro in tre livelli
  (`ConversationsRepository.deleteTemporary(keep)`, `AssistantEngine.dropTemporary(keep)`, VM), e `forget` solo per gli id davvero cancellati.
- **La correzione:** scrivere i tre livelli e la lista dei chiamanti (almeno `open` e `onCleared`; gli altri non passano `keep`, ma la prova «aperta la copia l'originale sparisce e la copia resta, e il collegamento `forkedFromId` della
  copia diventa `NULL` perché l'originale è stata cancellata» le copre). Aggiungere `AssistantEngine.kt` (già nei file: la riga dice «§§ 3.2 e 5.3», aggiungere § 6.6) e `HistoryViewModel` se serve.

### I8 · Spazio disco, file a metà, doppio tocco — **importante**
- **Dove:** § 6.1 (allegati «un file che non si legge più si salta, come `copyAttachments`»), § 6.2.
- **Il problema:** `copyAttachments` (`ConversationsRepository.kt:986–997`) mette dentro `runCatching { … }.getOrNull()` **tutto**: un file che manca (giusto saltarlo) ma anche un `IOException`
  per disco pieno a metà copia. Il risultato: la copia nasce **senza** l'allegato, senza avviso, e un file parziale resta in `filesDir/attachments`. Per una «Nuova chat» questo è silenziosamente
  peggio che per una versione (dove l'allegato c'è nell'originale). Inoltre se il processo muore fra la copia dei file e la transazione, i file restano orfani (nessuno li riferisce).
- **La correzione:** distinguere «sorgente assente» (si salta, e si conta) da «errore di scrittura» (si interrompe tutto: cancella i file già copiati e il parziale, torna `null`, e la notifica dice
  «Non c'è abbastanza spazio» se è `ENOSPC`, altrimenti la frase del § 6.7). Controllare lo spazio prima (`usableSpace` ≥ somma dei byte × 1,1). Una guardia `copying` nella `ChatViewModel`
  contro il doppio tocco su «Nuova chat da qui». Scrivere nel report che i file orfani per un processo ucciso a metà restano (o aggiungere una piccola pulizia: file in `attachments/` non riferiti
  da nessuna riga più vecchi di un giorno). Una prova per «disco pieno» (un `File` finto che lancia) accanto al § 9.5.10.

### I7 · Il segno del ramo e il cassetto — **importante**
- **Dove:** § 6.4, § 6.8, § 9.5.12–13.
- **Il problema:** alla cancellazione dell'originale `forkedFromId` diventa `NULL` e resta `forkedFromTitle`. Se l'implementatore decide «è un ramo» con `forkedFromId != null`, il segno sparisce proprio nel
  caso che il brief vuole (cancellata l'originale: «Continuato da» resta). Inoltre `forkOrigin(conversationId)` (§ 6.8) è «una funzione sola usata dalla pagina, dal cassetto e dal file»: nel cassetto è una per riga (N query)
  e nella ricerca (`SearchHit`) non c'è il dato.
- **La correzione:** scrivere «**è un ramo ⇔ `forkedFromTitle != null`**» (e in coda, se il titolo di partenza era vuoto, «una chat senza titolo»), mettere `forkedFromId`/`forkedFromTitle` in `Conversation` e `SearchHit`
  (nel recheck su Room che `search` già fa), e dire che il cassetto legge i due campi dalla lista già caricata; `forkOrigin` serve solo per «il titolo di adesso» della pagina e del file.
- **Anche:** nella copia `createdAtMillis` e `updatedAtMillis` valgono `now` (la copia sta in cima al cassetto), mentre i messaggi tengono le ore di prima: scriverlo nel § 6.1.

### Altre note
- **«Dopo» la transazione le provenienze** (`markShared`): se `markShared` restituisce `false` (`commit()` di `SharedPreferences` fallito) o il processo muore fra transazione e segno, la copia perde la guardia
  della condivisione non confermata. Scrivere: se `markShared` fallisce si cancella la copia (stessa strada dell'errore a metà) e si dà la notifica d'errore.
- **«Conversazione al lavoro» (§ 6.2 punto 4):** il repository non lo sa; lo decide la `ChatViewModel` (`runtime.isBusy`). Scrivere dove si controlla.
- **`copyBranch` e l'indice di ricerca:** `indexConversation(newId)` dopo la transazione deve trovare già i `runs` (il flag `private` dei messaggi viene da lì, `PampaiSearchIndex.kt:44`): l'ordine del § 6.2 va bene,
  basta una prova (9.5.9) che una copia di un turno privato non esca da `search(includePrivate = false)`.
- **Privacy (D-2).** «Continuato da ‹nome›» anche dopo che l'originale è stata **cancellata** non è nella decisione D-2 (D-2 dice solo «lo stesso titolo, un segno di ramo, sotto "Continuato da ‹nome›", modificabile»).
  È una scelta [O] del brief (il § 11 la elenca fra le [O], bene), ma ha un effetto da dire ad Alessio: il nome di una chat cancellata resta scritto in un'altra (e nel file `.md`). Proporlo nel report come domanda,
  con l'alternativa «cancellata l'originale, il segno resta ma "Continuato da" sparisce».
- **Le temporanee:** la copia di una temporanea porta `forkedFromTitle` del titolo di una chat che sta per sparire; sparisce con la copia. Va bene.

---

## 5. Coerenza con le decisioni di Alessio e col piano

Nessuna decisione contraddetta, nessuna inventata senza il segno [O]. Una sola frase da riscrivere:

### B1 · «Nessun `[[`» contro «`np.array([[1, 2]])` intero» — **bloccante**
- **Dove:** § 9.2b.2 («nessun `[[`, nessun U+2060, `np.array([[1, 2]])` intero»), § 10.3 B1 («il codice intero, nessun `[[`»), § 11 (idem), tabella D-1 («risposte pulite senza `[[…]]`»).
- **Il problema:** il copione `codice` (§ 10.1) ha `np.array([[1, 2]])` nel codice: nel file **ci sono** dei `[[`. La prova e il passo B1 come scritti non possono passare tutte e due. D-1 dice «senza `[[…]]»
  pensando ai marcatori dei chip; il file giusto li tiene dentro il codice (è il senso di P-60).
- **La correzione:** ovunque «nessun marcatore di chip `[[…]]` **fuori dal codice**» e, per B1, un controllo preciso: nel file, `grep -c '\[\[apri:'` = 0, `np.array([[1, 2]])` presente una volta per ogni punto in cui sta nell'originale.
  Aggiungere al § 11 la stessa frase.

### Altri punti
- **DC-3 e DC-4:** rispettate. Il test 9.1.6 cerca «Mi piace», «Non mi piace» e «Pensa di più»: aggiungere «👍» e «👎» e le descrizioni (`contentDescription`), che il brief dice («né come testo né come descrizione») ma i caratteri emoji non sono nell'elenco.
  `AssistantRequest.deep` esiste ancora (`AssistantRuntime.kt:76`) e le varianti non lo toccano: bene; una prova che nessuna richiesta di variante ha `deep = true` c'è (§ 9.4.2).
- **D-3 (leggi, si ferma uscendo):** usa `ON_STOP` + `isChangingConfigurations`, lo stesso meccanismo che il verbale `F6b1-verifica2-opus.md` § 7 segnalava come **non provato nella pagina** (solo nel ViewModel).
  Qui la prova § 9.3.4 («la rotazione no») ha lo stesso limite: aggiungere una prova Robolectric con `ActivityScenario.recreate()` sulla chat montata (la `.6b1` l'ha lasciata «facoltativa»; qui conta per D-3).
- **D-4:** il § 8 lo applica bene, con la ragione giusta (`FluidHaptics.kt:355–361`, `coalescible`); la «300 ms» è fra le [O].
- **Il § 5 del piano** parla di «Chiedi a un altro servizio»: il brief lo fa («Chiedi a ‹servizio›»); con più di tre servizi il sottomenu. Coerente.
- **Il § 6 del piano e `STATO.md`:** il brief non li tocca (giusto) e chiede all'orchestratore di scrivere la v15 e il v16 della prossima; nel report l'orchestratore deve anche allineare la riga `.6b2` del § 5 («nessun cambio di schema»).

---

## 6. Tappe, linea di taglio, prove e collaudo

### Le tappe: realistiche, ordine buono
Dalla più sicura alla più incerta, un commit ciascuna, suite dei moduli verde. 2¾ pacchetti sono tanti ma la divisione in 8 tappe e la linea di taglio (tappa 7 → `.6b2-bis`) è fatta bene: **la migrazione viaggia sempre con
la copia** e non da sola. Tre cose da stringere:
- La tappa 3 («la riga e i menu») dipende dal testo giusto della tappa 2 solo per «Copia come testo semplice»: va bene com'è.
- La tappa 5 (varianti) cambia `AssistantEngine` e `PromptBuilder` (area delicata: prompt di sistema byte per byte): la guardia dei metodi del dex è già nei criteri, ma aggiungere che **la prova
  «prompt di sistema identico con e senza variante»** si scrive **prima** del codice.
- Se si taglia la tappa 7, il § 9.1.4 e il § 1.4 nominano ancora «Nuova chat da qui» (menu, azione TalkBack, prove): scrivere che con il taglio la voce e l'azione TalkBack non ci sono e le prove 9.5, 9.5b, 9.1.4(parte) e B3 (la parte «Nuova chat da qui»)
  passano alla `.6b2-bis`. Oggi lo dice solo il testo della linea di taglio.

### I4 · `Row` o `FlowRow`? — **importante**
- **Dove:** § 1.2 («In una `Row` (non più `FlowRow`: al 200 % va a capo come oggi, si prova sull'emulatore)») e § 10.3 B4 («la riga va a capo senza tagliare»).
- **Il problema:** una `Row` **non** va a capo. Con 5 tasti da 48 dp (240 dp) e le frecce delle versioni (dopo le varianti sono sempre presenti: «‹ 2/3 ›») su un telefono da 360 dp (328 dp utili) sfora; B4 chiede il contrario.
- **La correzione:** tenere `FlowRow` (con `spacedBy(0.dp)` orizzontale: i bersagli sono già uno accanto all'altro) e togliere «non più `FlowRow`»; il passo B4 resta com'è. Oppure `Row` con le frecce a parte: scegliere e scrivere.

### I6 · Il blocco «risposta di prima» e l'intestazione dei ricordi — **importante**
- **Dove:** § 5.3.
- **Il problema:** `buildTurnContext` tiene tutte le righe su una riga (`oneLine`) perché «un titolo con un a capo non può fingere l'intestazione dei ricordi» (`PromptBuilder.kt:121–125`). Il blocco nuovo è **su più righe, fino a 6.000 caratteri, scritte dal
  modello**: può contenere una riga uguale a `MEMORY_HEADER` o all'intestazione del contesto. `stripMemoryFromTurnContext` (`:152`) cerca la **prima** `\n<MEMORY_HEADER>\n` dopo l'ultima intestazione: con il blocco in mezzo taglierebbe nel posto sbagliato.
  Dove il testo della risposta di prima si legge non è scritto.
- **La correzione:** (a) il blocco si costruisce da `PromptContext` (campo nuovo, per esempio `rewriteSource`) e **`strippedTurnContextText` si costruisce per costruzione** (senza ricordi e senza blocco: il contesto ricostruito con quei due campi vuoti), non togliendo
  qualcosa da una stringa; (b) nel blocco una riga uguale a `MEMORY_HEADER` o a un'intestazione di contesto si neutralizza (per esempio un carattere davanti) e c'è una prova «la risposta di prima contiene `MEMORY_HEADER`: il ricordo non finisce nella storia e la storia non perde la domanda»;
  (c) il testo viene da Room (`message(replacing).text`, il testo salvato), non dalla UI; (d) dire che oltre 6.000 caratteri la variante riparte da zero (l'effetto è che «Più breve» su una risposta molto lunga, proprio dove serve, non vede la risposta: se non va bene, tenere i primi 6.000 con «(taglio)»).
  Il resto del § 5.3 (stesso `AiPrompts.turnContext(raw)` sostituito col suffisso esatto, come `stripMemory`, `PromptBuilder.kt:166–191`) funziona.

### Le prove (§ 9)
Complete e quasi sempre misurabili. Da correggere/aggiungere oltre ai rilievi sopra:
- **9.2.1 «cinque prove di P-60»:** `[[0] * 3 for _ in range(3)]` non contiene `]]`: non è toccato oggi, quindi non prova niente (nota). Usare per la seconda un caso che davvero si rompe, per esempio `grid[[0]]` o `m[[1, 2]]`, e tenere
  `[[0] * 3 …]` come prova di **non regressione** (che non venga riparato per sbaglio).
- **9.2.5 («dal motore vero»):** specificare che il servizio finto deve restituire `[[apri:Meteo]]` **e** il codice nello stesso testo grezzo, e la rete di sicurezza (`result.answer` ≠ testo riparato pulito → si tiene `result.answer`) va provata con un caso reale (turno con ricerca).
- **9.2b.4:** «`token: …` con un valore inventato» va bene (`AiCredentialText` ha `LabelledToken`, `TokenChars{16,}`): il valore deve avere ≥ 16 caratteri e **non** la forma `gsk_…`, come dice `brief-comune.md`.
- **Mutazioni (§ 9.8):** otto, tutte sensate; aggiungere una nona per I5 (la cartella `chat-*` non tolta con la chat) e una per B2 (la scrittura nella copia).

### Il collaudo sul Tab (§ 10.2)

### I9 · Il passo A1 tocca un link — **importante**
- **Dove:** § 10.2, A1 («un tocco su un link») e le regole di `brief-comune.md` («con "Apri con" non si sceglie mai un'app»).
- **Il problema:** su un Tab con più app di navigazione, un tocco su un link apre il browser o un selettore «Apri con». `AriaMarkdown` passa i link a `onLinkClick`/`ACTION_VIEW`. Anche il «Copia» del blocco dell'engine (A2) va bene, ma il link no.
- **La correzione:** nel Tab niente tocchi su link (la prova «il tocco su un link non apre la riga» è già in Robolectric § 9.1.3 e basta); se si vuole una prova visiva, sull'emulatore (B-passi), dove si può tornare indietro.

Il resto del collaudo Tab è **conforme**: A0 solo letture (`settings get`), nessun tocco su Condividi, nessun allegato, `--user 0`, `dev.pampa.pampai.debug`/`.prova` mai la vera, disinstallazione alla fine (e la ragione giusta: «la v15 non deve restare sul Tab»), nessuna chiave vera,
gli appunti si guardano incollando nel campo di PampAI. Il tempo (35 minuti con 8 passi, M + A0–A7) è stretto: il brief dice già cosa tagliare per primo (A6, poi la `prova` di A5). Aggiungere, nota: **la misura del contrasto sui pixel** (§ 1.5, A1 e B5)
va descritta (quale pixel: il più scuro del tratto contro la mediana di un riquadro di fondo 10×10 vicino; con un'icona sottile da 20 dp l'antialiasing non raggiunge mai il colore pieno, quindi «≥ 4,5:1 sul pixel più contrastato» è severo): scrivere il metodo e, se non si
raggiunge, il criterio di ripiego (≥ 3:1 sul pixel e 4,5:1 sul colore dichiarato nel tema).

### Il collaudo sull'emulatore (§ 10.3)
- B1 è ben fatto: selettore con `Indietro`, nessuna app scelta, lettura del file con `run-as`, rifiuto di `content read` senza permesso (il provider non è esportato). **Va corretto** per B1 (sopra) e va aggiunto: dopo la chiusura del selettore,
  `ls cache/fluid-share/` per vedere la cartella, e dopo «Ricomincia»/cancella chat, che non c'è più (I5).
- B2/B7: giusti; B7 («lasciata la copia, sparisce») prova I3.
- B6 (rotazione durante «Leggi»): va bene, in coppia con la prova `ActivityScenario.recreate()`.
- **Nota («Leggi» non parte entro 5 s):** § 4.2 toglie lo stato dopo 5 s. Con la voce cloud (Gemini) la latenza di rete più la sintesi può superarli e il tasto tornerebbe «Leggi» mentre la voce sta partendo. Usare 5 s per la voce di sistema e
  ~15 s per quella cloud, o meglio: aspettare un evento «sta preparando» dell'`AriaSpeaker`, non un tempo fisso.

---

## 7. Cose che il brief fa già bene (da non toccare)
- La guardia dei metodi del dex e il codice nuovo di `AssistantEngine` «in funzioni sue»; il rapporto fra `AriaChips.repair` e `result.answer` (la rete di sicurezza che cambia solo il contenuto del codice).
- Il confronto delle strade senza schema (§ 6.5) è onesto e convincente.
- L'ordine di consegna con la linea di taglio e il collaudo ridotto.
- Il file `.md` senza record degli scambi, senza ricordi, senza ricevute, con `AiCredentialText.scrub`, dal provider già dichiarato dall'engine, senza permessi nuovi e senza modificare il manifest.
- Niente decisione presa al posto di Alessio senza il segno [O], e il § 13 con D-1…D-4 che dice dove entra ciascuna.

## 8. Elenco delle correzioni da fare nel brief (in ordine)
1. **B1:** «nessun marcatore dei chip fuori dal codice» in § 9.2b.2, § 10.3 B1, § 11 e tabella D-1.
2. **B2:** scegliere (copiare le scritture del registro, o niente Rigenera/varianti sulle risposte copiate con scritture) e aggiornare § 6.1, § 5.5, § 9.5.6.
3. **I1:** dire dove stanno `ChatShareCleanupWorker`, la pulizia e la condivisione (core senza `engine-ui`); aggiornare § 12.
4. **I2:** `Migration13To14Test` e `MigrationsTest` (due liste) e la mappa dei file immutabili con `14.json`; § 12.
5. **I3:** `keep` in repository, engine e VM; elenco dei chiamanti.
6. **I4:** `FlowRow` o `Row`, e il passo B4 coerente.
7. **I5:** il legame fra chat e cartella `chat-*` per le temporanee e le cancellazioni; una prova.
8. **I6:** il blocco «risposta di prima» costruito per costruzione, con la prova di `MEMORY_HEADER`.
9. **I7:** «ramo ⇔ `forkedFromTitle != null`», `SearchHit`, `createdAt/updatedAt = now`.
10. **I8:** errori di copia degli allegati, disco pieno, doppio tocco.
11. **I9:** niente tocchi su link sul Tab.
12. Le note (nomi dei file, chat enorme, `subject`, WorkManager best effort, `[[0] * 3…]`, 5 s della voce cloud, il metodo di misura del contrasto, la v15 riservata, la domanda ad Alessio sul nome della chat cancellata, `markShared` che fallisce).
