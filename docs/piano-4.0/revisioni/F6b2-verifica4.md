# F6b2 · Verifica 4: il giro 3 di correzioni (`831b092..32a7c2e`)

**Verdetto: UNISCE.**

Non ho trovato niente di bloccante. Il D-G1 regge ancora sul file vero del Tab. Con i frame col sale il nuovo ramo fa quello che
la verifica del D-G1 chiedeva, e non chiude fuori l'utente per sempre: resta «Ricomincia con un archivio nuovo» (rilievo 2). D-3,
N-E, N-T3, N-F, N-H e N-I fanno quello che dicono. Non ho trovato stati appesi né regressioni. Gli invarianti sono rispettati.

C'è un solo rilievo **da correggere**, e riguarda solo il report: quattro note dei collaudi non sono state registrate (rilievo 11).
Si sistema senza toccare il codice e non ferma l'unione. Tutto il resto sono **note**. Per le note del D-3 sulla lettura con
TalkBack (rilievo 5) consiglio una piccola correzione, ma si può fare anche nella `.6b2-bis`.

**Come ho lavorato.** Ho solo letto: `git diff 831b092 32a7c2e`, i sorgenti a `32a7c2e` (copia `D:\t3-worktrees\pampai\f12-6b2`,
testa verificata `32a7c2e5b0…`), il motore in `engine/` per l'ordine dell'Indietro, i quattro verbali indicati e i file in
`qa-tab\db\` e `qa-tab2\db\`.
- Non ho lanciato build, prove o dispositivi, e non ho usato la rete.
- Ho letto i byte del `-wal` del Tab con `xxd` e con un breve Python `-I` in sola lettura. Il Python rifà la regola di
  `hasSaltedFrames` sul file, senza il codice dell'app.

Riferimenti, tutti a `32a7c2e`:
- `DS` = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/di/DatabaseSafety.kt`;
- `DM` = `…/di/DatabaseModule.kt`;
- `WGR` = `core-assistant/src/test/…/di/WalGuardRulesTest.kt`;
- `CR` = `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt`;
- `VM` = `…/chat/ChatViewModel.kt`;
- `R` = `docs/piano-4.0/F6b2-report.md`.

---

## Rilievi

### 1. D-G1: sul file vero del Tab il `TRUNCATE` scatta ancora — **nota** (corretto)

- **Dove:** `DS:865–889` (`settleWalAfterOpen`), `DS:817–839` (`hasSaltedFrames`), chiamata da `DM:206`.
- **Cosa ho misurato su `qa-tab\db\errore\pampai.db-wal`** (417.792 byte, uguale byte per byte a `grezza-wal` e a `dopo\pampai.db-wal`):
  - **Intestazione:** i byte 0–15 sono a zero, quindi firma `0x0`. `checkWalFileHeader` dà «firma WAL non riconosciuta» con
    `sqliteIgnoresWal = true`. Il sale dell'intestazione (byte 16–23) è `8adbb26638605a8b`.
  - **Frame:** con pagine da 4096 ci sono **101 posti di frame** interi, cioè (417.792 − 32) / 4120. Uno ha il sale a zero e si
    salta. Gli altri **100 hanno sali tutti diversi**. **Nessuno** è uguale al sale dell'intestazione.
  - **Esito:** `hasSaltedFrames` = falso. Quindi `settleWalAfterOpen` arriva al `TRUNCATE`, come con `44287df`.
  - **Controllo in più:** nessuna delle 102 intestazioni di frame del WAL v14 di `prima\` (21 col sale corrente) compare nel file
    rimasto. Il file rimasto non contiene frame veri del WAL di prima.
- **La riprova A del Tab** (`qa-tab2`, `configura 2`) ha la stessa forma:
  - 417.792 byte, cioè 102 × 4096;
  - i byte 0–15 a zero;
  - i byte 16–31 uguali al WAL v14 (`186e4ada…`).
  Quel file non è stato copiato (il `TRUNCATE` l'ha svuotato), quindi i suoi frame non li ho potuti leggere. Se ha la stessa
  struttura del file di `errore`, il ramo nuovo non scatta. Il report lo dice in § 13.6: se scattasse, nel registro comparirebbe il
  `Log.e` e l'avvio dopo si fermerebbe.
- **Equivalenza con la versione di prima:** la riscrittura con `Long` dà lo stesso risultato. In tutte e due le versioni si salta
  il sale a zero, un sale uguale a quello dell'intestazione basta, e altrimenti conta un sale ripetuto. `salts.size` è il numero dei
  posti di frame e `count` conta solo i sali diversi da zero, quindi non si sfora.
- **Quanto ne sono sicuro:** alto sul file di `errore`. Medio-alto sul file della riprova A, che non è stato conservato.

### 2. D-G1 con frame col sale: cosa vede l'utente, e «Riprova» — **nota**

- **Dove:**
  - `DS:872–876`: niente `TRUNCATE`, copia grezza, `Log.e`, poi l'apertura continua;
  - `DS:391–416`: la guardia all'avvio dopo;
  - `DatabaseRecovery.kt:104–107`: il problema `CORRUPT`;
  - `app/…/StartupPage.kt:118–124`: la pagina con i due tasti.
- **Lo scenario:** Samsung lascia, dopo la migrazione, un file senza firma ma con frame che portano il sale dell'intestazione.
  - **Nella sessione** in cui succede, l'app si apre normalmente: SQLite ha già ignorato il file. Si fa la copia grezza (stessa
    etichetta `v15` di quella che fa la guardia, quindi si riusa).
  - **Se la sessione scrive qualcosa,** SQLite riscrive l'intestazione del WAL con un sale nuovo. All'avvio dopo l'intestazione
    è valida e non si ferma niente.
  - **Se la sessione non scrive** (come è successo sul Tab in B2), all'avvio dopo la guardia trova `-shm` a zero e frame col sale,
    quindi «da proteggere». Mostra «Non riesco ad aprire le conversazioni» con il testo di `CORRUPT`: «Le conversazioni salvate
    sono rovinate: SQLite non riesce a leggerle…».
  - **«Riprova»** rifà la stessa guardia sugli stessi byte, quindi **si ferma ogni volta**: non sblocca mai.
  - **L'uscita c'è:** «Ricomincia con un archivio nuovo», con conferma. L'archivio resta da parte, intero, e c'è anche la copia
    grezza. L'utente non è chiuso fuori per sempre, ma le conversazioni nell'app non le vede più, se non con i passi a mano
    (`R` § 12.6, prova B).
- **Giudizio:** è il contratto di sempre per un WAL «da proteggere», ed è quello che chiedeva il rilievo 1 della verifica del D-G1.
  Lo scenario è ipotetico: sul Tab non succede (rilievo 1).
  Due cose sono un po' storte:
  - il testo dice «SQLite non riesce a leggerle», mentre il file principale si legge benissimo;
  - i frame li ha già salvati la copia grezza, quindi la seconda fermata non protegge niente in più.
- **Proposta, non per questa unione:**
  - in `R` § 13.6, dire chiaro che in questo caso «Riprova» non sblocca e serve «Ricomincia»;
  - se un giorno il ramo scatta sul campo, valutare una regola «copia grezza con gli stessi byte già fatta → si apre», oppure un
    avviso apposta.
- **Quanto ne sono sicuro:** alto sul codice, alto sul percorso dell'interfaccia. Lo scenario ha probabilità bassa.

### 3. D-G1: la copia grezza ad archivio aperto — **nota**

- **Dove:** `DS:873` (`rawCopyOrNull` → `RealDatabaseFiles.copy`, `DS:97–106`).
- **Cosa succede:** solo in questo ramo PampAI apre e chiude un suo descrittore sul file principale mentre la connessione di Room
  è aperta. Chiuderlo toglie al processo i lucchetti POSIX su quel file.
- **Perché va bene:**
  - Dentro un processo solo non succede niente: SQLite tiene traccia dei suoi lucchetti in memoria, e rimettere o togliere un
    lucchetto che il sistema ha già tolto non dà errori.
  - Il `-shm` non si apre.
  - Nel diff non c'è nessun processo nuovo. L'unico `android:process` del motore che entra nell'app è `:fluid_pdf`, il
    visualizzatore dei PDF, che non apre l'archivio.
  - Il commento in `DS:857–863` lo spiega bene.
- **Quanto ne sono sicuro:** medio-alto. Il SQLite di Samsung non l'ho potuto verificare.

### 4. D-G1: le prove separano davvero le due regole — **nota** (corretto)

- **Dove:** `WGR:80–100`, più le mutazioni M1 e M2 di `R` § 13.3.
- **La regola del sale dell'intestazione** (`WGR:81`): c'è un solo frame col sale, e dopo un frame di byte a caso. Se si toglie
  questa regola, il sale compare una volta sola e non c'è nessun doppione, quindi la prova cade. Se si toglie la regola del sale
  ripetuto, la prova resta verde.
- **La regola del sale ripetuto** (`WGR:93`): i primi 4096 byte sono a zero, quindi il sale dell'intestazione vale 0 e
  l'intestazione del primo frame è a zero e si salta. Restano due frame con lo stesso sale. Se si toglie questa regola, non ci
  sono altre prove positive e la prova cade.
- **Il resto della separazione:**
  - In `WalGuardTest` ora c'è un `-shm` che dice zero frame, e `assertStopsForTheFrames` controlla che la fermata venga dai
    frame e non dal `-shm` che manca.
  - `frame col sale dopo l'apertura` (`WGR:168`) controlla tre cose: nessuna domanda a SQLite, il `-wal` intatto, e la guardia
    dopo che si ferma riusando la stessa copia.
- **Manca solo una cosa,** da poco: una prova di `settleWalAfterOpen` con soli sali ripetuti. Non serve, perché la funzione
  `hasSaltedFrames` è la stessa.
- **La modifica in `DM:206`** è una riga sola: passa `now()` e `files`. Sta dentro il `try`, e `settleWalAfterOpen` non lancia
  eccezioni: `hasSaltedFrames` è in `runCatching`, la copia in `rawCopyOrNull`. Quindi un errore non porta a una pagina d'errore.
- **Quanto ne sono sicuro:** alto. Le mutazioni del report sono coerenti con questa lettura.

### 5. D-3: la riga, il tocco, TalkBack, e il titolo letto due volte — **nota** (consiglio una piccola correzione)

- **Dove:** `CR:504–515` (la voce `provenienza`), `CR:637–642` (`originSpoken`), `CR:660–693` (`ChatOriginRow`), `CR:441`.
- **La riga va bene:**
  - testo `labelMedium` in `onSurfaceVariant`, al centro, con l'icona da 14 dp, senza card né vetro;
  - altezza minima 48 dp;
  - tocco solo se la partenza c'è, quindi né la riga solo «Temporanea» né quella con la partenza cancellata si toccano;
  - `mergeDescendants` e `heading()`.
  Ho controllato anche l'indice della lista: la chat non scorre mai per indice (solo `ChatFollow` legge
  `firstVisibleItemIndex`, e per altro). Quindi la voce in più in cima non sposta niente.
- **Il titolo letto due volte si può evitare** con una riga: `originSpoken` senza il titolo, cioè «Continuata da «‹nome›»»,
  «Temporanea» o «Temporanea, continuata da «‹nome›»». La barra legge già il titolo in linea come primo elemento. La riga
  aggiungerebbe solo la provenienza e resterebbe un'intestazione.
  Il prezzo: chi salta per intestazioni trova «Continuata da…» senza il titolo. Mi pare meglio della ripetizione, che nella prova
  diventa «Gita finta al lago, continuata da «Gita finta al lago»», perché la copia ha lo stesso titolo della partenza.
  Da cambiare: le tre stringhe attese in `NewChatFromHereTest` (`originRowShowsAboveTheFirstMessage`, `originRowSaysTemporary`,
  `originRowTemporaryBranch`).
- **Due dettagli piccoli:**
  - **Partenza cancellata:** la riga dice «‹titolo›, continuata da «‹nome›»» e non avvisa che la partenza non c'è più. Il segno
    nella barra invece lo dice (`branchButtonLabel`: «La chat di partenza è stata cancellata.»). Conviene la stessa coda anche
    qui, quando `fork.deleted`.
  - **Il tocco:** non ha un `onClickLabel`, quindi TalkBack dice «tocca due volte per attivare» invece di «apri la chat di
    partenza». E `haptic = null` (`CR:666`) spegne anche il colpo del tocco. Il segno nella barra, che fa la stessa cosa, il
    colpo lo dà, quindi qui ci starebbe il tocco normale.
- **Quanto ne sono sicuro:** alto sul codice. Il parlato vero è da sentire nel collaudo B7b, come dice `R` § 13.6.

### 6. D-3: il ripiego si toglie facilmente con P-82 — **nota**

- **Dove:** `CR:436–441` (il commento con la strada di ritorno), `CR:502–515`, `CR:531`, `CR:632–693`.
- **Cosa togliere:**
  - la voce `provenienza`;
  - `ChatOriginRow`, `originSpoken` e `CHAT_ORIGIN_ROW_TAG`;
  - la condizione `origin == null` sullo `Spacer`;
  - poi rimettere `subtitle = chatSubtitle(…)` in `title(…)`.
  `chatSubtitle` resta, quindi non si perde il testo.
- **Una cosa da non dimenticare:** anche `backFromTheOriginReturnsToTheCopy` usa la riga (`NewChatFromHereTest:340`,
  `originRow().performClick()`), non solo le tre prove del D-3. Togliendo la riga va cambiata anche quella prova. Conviene
  scriverlo nel commento di `CR:436`, o in P-82.
- **Quanto ne sono sicuro:** alto.

### 7. N-E / N-T1: il ritorno a un passo — **nota** (nessuno stato appeso)

- **Dove:** `VM:424–431` (`branchReturn`, `returnsToBranchFlow`), `VM:1551` (pulito a ogni apertura), `VM:1584–1600`
  (`openForkOrigin`, `backToBranch`), `CR:234`.
- **Caso per caso:**

| Caso | Esito | Perché |
|---|---|---|
| Copia cancellata mentre si guarda la partenza | Indietro esce come sempre | `observeConversation(copia)` → null → `returnsToBranch` falso. Il gestore si spegne, e `backToBranch` ricontrolla. Prova: `backSkipsADeletedCopy`. |
| Partenza cancellata mentre la si guarda | nessun ritorno appeso | Se la chat attiva cambia, il `combine` con `activeConversationId` dà falso. Se resta sulla partenza, Indietro riapre la copia, che c'è ancora: va bene. |
| Copia temporanea | non capita | Una copia nasce temporanea solo da una partenza temporanea, che `dropTemporary(keep = copia)` butta subito. Il segno è spento (D-5). |
| Rotazione | il ritorno resta | Il ViewModel sopravvive. Il `FluidBackHandler` si registra di nuovo. |
| Morte del processo | il ritorno si perde | `branchReturn` non è salvato. Indietro dalla partenza esce come prima della correzione: niente di rotto. Se si vuole, va in `SavedStateHandle`. |
| «Conversazioni» in mezzo | corretto | Mentre la pagina è davanti, la rotta della chat non è composta. Tornando con Indietro il ritorno resta. Scegliendo una chat, `open()` lo pulisce. |
| Cassetto, menu o foglio aperti sopra | passano prima | Ho letto il motore. `FluidDrawer` registra il suo Indietro solo da aperto (`FluidDrawer.kt:380`). Un modale lo registra a ogni apparizione, ed esce dalla composizione a uscita finita (`FluidGlassModalHost.kt:885–907`). I menu lo registrano di nuovo a ogni ritorno dal parcheggio (`FluidMenuLayer.kt:459–463`). Il gestore della chat è composto prima di tutti. Non c'è una prova, è da guardare nel collaudo. |
| Una domanda in corso | come un cambio di chat | Indietro passa da `openConversation`: il lavoro in corso continua (`VM:1562–1564`), come col cassetto. |
| Ramo di un ramo | un passo solo | Dichiarato in `R` § 13.6. |

- **Un caso al limite:** se una strada fuori dal ViewModel cambia la chat attiva (per esempio la voce o una notifica che passa
  direttamente da `runtime.selectConversation`), `branchReturn` resta pieno ma spento. Si accenderebbe di nuovo solo tornando
  sulla partenza senza passare da `openConversation`, e oggi nessuna strada lo fa. Non fa danni.
- **Quanto ne sono sicuro:** alto sul ViewModel. Medio-alto sull'ordine dell'Indietro, che ho ricavato leggendo il motore e
  non ho provato.

### 8. N-T3: lo scorrimento sopra il campo — **nota** (corretto)

- **Dove:** `feature-assistant/…/chat/ChatReveal.kt:33–79`, `ChatMessages.kt:428–445`, `CR:237–239` e `CR:470`.
- **Lo scorrimento:**
  - Parte solo quando la riga passa da chiusa ad aperta. Dopo una rotazione, o se la voce della lista si ricrea scorrendo, la
    riga è già aperta e la pagina non si muove.
  - Aspetta la fine dell'apertura animata, con un limite di 1,5 s.
  - Con «Riduci movimento» non c'è apertura animata, e lo scorrimento è un salto (`scrollBy`).
- **Con la tastiera aperta:** il bordo del campo si legge in coordinate della radice con `onGloballyPositioned`, quindi segue il
  campo che sale.
  Se la riga si apre mentre `ChatFollow` sta seguendo il fondo, le due animazioni si interrompono a vicenda (stessa priorità),
  ma tutte e due vanno verso il fondo, quindi il risultato è giusto.
  Se il campo sta più in alto dell'inizio della risposta (orizzontale con la tastiera), lo scorrimento può portare la cima della
  risposta fuori dalla vista. È accettabile.
- **Le parti tolte di nuovo:**
  - nella risposta, il `Box` in più attorno ad `AnswerActionRow` non cambia la disposizione;
  - con `!expandable` la riga resta sempre «aperta» e non scorre mai.
- **Non è provato sulla pagina intera** (Robolectric, `R` § 13.3). Va guardato sul telefono: pagina non in fondo, con la tastiera
  e con «Riduci movimento».
- **Quanto ne sono sicuro:** alto sul codice. Il comportamento sul dispositivo è da collaudare.

### 9. N-F: «allegato» al posto del numero del selettore — **nota** (accettabile, raccomando un nome più utile)

- **Dove:** `feature-assistant/…/chat/AttachmentFiles.kt:35–44`, `VM:1847`.
- **Il riconoscimento del selettore è giusto:** autorità `media` e primo pezzo del percorso che comincia con `picker` (vale anche
  per `picker_get_content`). Un nome vero dal selettore resta, e gli altri fornitori non cambiano. Il tipo dell'immagine non
  dipende dal nome: diventa `image/jpeg` dopo `shrinkImage`.
- **Il limite:** con più foto nello stesso messaggio, tutte si chiamano «allegato». Nelle schede del campo e nel testo che va al
  modello non si distinguono, e «allegato» non dice nemmeno che è una foto.
- **Raccomandazione:**
  - **Si unisce così.** È meglio di «234.png».
  - **Nella `.6b2-bis`:** un nome per tipo e posizione, per esempio «Foto», «Foto 2», «Foto 3», con l'estensione `.jpg` se
    serve all'esportazione.
  - **Oppure:** la data dello scatto, che il selettore dà (`MediaStore.MediaColumns.DATE_TAKEN`, nelle colonne di
    `PickerMediaColumns`): «Foto del 12 dic, 10:33».
  - **Il cambio a `OpenDocument`** (`R` § 13.6) non lo consiglio solo per il nome: si perde il selettore di foto del sistema, che
    è la scelta giusta per «Foto».
- **Quanto ne sono sicuro:** alto sul codice. Che `DATE_TAKEN` ci sia su ogni versione del selettore è da verificare: medio.

### 10. N-H e N-I — **nota** (corretti)

- **N-H** (`SelectTextSheet.kt:79–85`): `height(IntrinsicSize.Max)` sta prima dei `padding`, quindi i tasti con
  `fillMaxHeight()` riempiono esattamente l'altezza del tasto più alto. La prova Robolectric ha disegnato il foglio senza errori,
  quindi `FluidButton` regge la misura intrinseca. Come dice il report, non è rossa in Robolectric: va guardata al 200 % sul
  telefono.
- **N-I** (`AriaDrawer.kt:296–299`, `:651`): il segno è alto zero per la riga e disegnato centrato. Non è toccabile, e la sua
  descrizione resta. Al 100 % sborda di circa 1 dp sopra e sotto la riga della data, senza tagli. Al 200 % la riga del testo è più
  alta del segno.
- **Quanto ne sono sicuro:** alto.

### 11. Quattro note dei collaudi mancano nel report — **da correggere** (solo il report)

- **Dove:** `R` § 13 e § 13.6. Le note sono in `qa-tab\F6b2-qa-tabs9.md:47,49,50` e `qa-bis\F6b2-bis-qa-emulatore.md:50`.
- **Cosa manca:** il giro 3 tratta D-3, N-E, N-F, N-H, N-I, N-T1 e N-T3. **N-T2, N-T4, N-T5 e N-G** non compaiono da nessuna
  parte nel report (`grep` vuoto).
  - **N-T2:** con una risposta molto lunga, l'albero accessibile non riporta né il campo né il «+». Va almeno registrata e
    controllata con TalkBack vero: se il campo non si raggiunge, è un problema di accessibilità e non del banco di prova.
  - **N-T4, N-T5 e N-G:** sono osservazioni del banco o note visive minori. Basta scriverle fra i punti aperti, con «nessuna
    azione», se è così.
- **Proposta:** una riga per ognuna in § 13.6. N-T2 va nel collaudo successivo.
- **Quanto ne sono sicuro:** alto che manchino. Che N-T2 sia un difetto vero non lo so: basso o medio.

### 12. Invarianti — **nota** (rispettati)

- `git diff --name-only 831b092 32a7c2e`: nessun file sotto `engine/`, niente in `core-assistant/schemas`, nessun manifest,
  nessun `*.gradle*` o `*.properties`. Lo schema resta alla **v15**.
- `AskInput(strictToolExecution = true)` è ancora nei tre punti, fuori dal diff: `AssistExecutor.kt:391`,
  `AssistantEngine.kt:892` e `:1661`.
- La guardia del dex: Gradle non è cambiato. Le misure in `R` § 13.4 sono uguali al § 12.7. Non l'ho rifatta: era fuori dal mio
  compito.
- Nessuna chiave vera: nelle righe aggiunte del diff non ci sono stringhe che sembrano chiavi (`sk-…`, `gsk_…`, `AIza…`). Le prove
  usano solo il copione e i dati inventati.
- **Quanto ne sono sicuro:** alto, tranne la guardia del dex, che ho preso dal report.

---

## In breve

| # | Classe | Tema |
|---|---|---|
| 1 | nota | D-G1: sul file del Tab `hasSaltedFrames` è falso (0 su 100 frame col sale dell'intestazione, nessun sale ripetuto), quindi il `TRUNCATE` scatta |
| 2 | nota | Con frame col sale: «Riprova» non sblocca mai, l'uscita è «Ricomincia»; scenario ipotetico |
| 3 | nota | La copia grezza ad archivio aperto: va bene con un processo solo |
| 4 | nota | Le due regole sono separate davvero; la riga cambiata in `DatabaseModule.kt` è giusta |
| 5 | nota | D-3: il titolo letto due volte si toglie con `originSpoken` senza titolo; la partenza cancellata non viene detta; manca `onClickLabel`; manca il colpo del tocco |
| 6 | nota | D-3: il ripiego si toglie facilmente, ma insieme va cambiata anche una prova di N-E |
| 7 | nota | N-E: nessuno stato appeso; con la morte del processo il ritorno si perde |
| 8 | nota | N-T3: corretto, da guardare sul telefono |
| 9 | nota | N-F: si unisce così; meglio «Foto», «Foto 2»… oppure la data dello scatto |
| 10 | nota | N-H e N-I corretti; N-H da guardare al 200 % |
| 11 | **da correggere** | N-T2, N-T4, N-T5 e N-G da registrare nel report; N-T2 da controllare con TalkBack |
| 12 | nota | Invarianti rispettati |
