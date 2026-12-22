# PampAI — Piano 4.0: «PampAI al centro» sul Fluid Engine 4.0

> **Bozza del 5–6/12/2026, corretta dopo due critiche indipendenti** (`revisioni/critica-opus.md`,
> `revisioni/critica-sol.md`; cosa è cambiato al § 13). Rilegge il piano del 27/11 (`artifacts\ecosistema\f12\pampai.md`
> nel worktree dell'engine, scritto contro l'engine `e033dbb`) contro la **R29
> `217c2d52bf227bfef9ddc676bd4ecccb7ec72d8d`**. Tiene le sigle e le scelte di allora; cambia quello che l'engine ha già
> fatto, cambiato o lasciato fuori. Da qui in poi il piano di lavoro di PampAI è questo file.
>
> Fonti, tutte in questa cartella: `analisi-engine-ia.md` (orchestratore, contratto inverso, memoria, connettori),
> `analisi-engine-ui.md` (interfaccia, moduli, build, deprecati), `analisi-ecosistema.md` (cosa chiedono le altre app).
> Le regole per chi implementa sono in `brief-comune.md`.
>
> **Aggiornato il 6/12 mattina con le risposte di Alessio** alle domande del § 11: le marcature [?] sono diventate [U].

## 0. Come leggere

- **PampAI è l'app, Aria è il chatbot** [U, 27/11]. Nelle altre app il tasto è «Chiedi ad Aria».
- **Le sigle** delle sottofasi restano `F12.pampai.N` (qui abbreviate **.N**), anche dove una sottofase è tolta (.13), così
  i rimandi degli altri piani tengono. La .2 si divide in **.2a–.2b**, la .4 in **.4a1, .4a2, .4b, .4c, .4d**, la .6 in
  **.6a, .6b1, .6b2, .6b3, .6c**, la .7 in **.7a–.7b**. Dal 9/12 ci sono le sottofasi della chat moderna (**.20a, .20b,
  .20c, .21a, .21b, .25, .26**; le .22, .23 e .24 della sua versione 2 sono cadute) e quelle del lato PampAI della R38
  (**.27a, .27b, .27c**). Dal 12/12 c'è la **.28**, il nano sul telefono, e la .8 si divide in
  **.8a** (il pop-up rifatto) e **.8b** («Hey Aria»).
- **Le decisioni nuove** sono numerate **PA-01…**. Marcature: **[U]** scelta di Alessio, **[O]** scelta
  dell'orchestratore su un punto tecnico o secondario, **[eco]** decisione dell'ecosistema o di un'altra app, **[?]** in
  attesa della risposta di Alessio (§ 11).
- **Le richieste all'engine** sono numerate **P-01…** (§ 7). P-31…P-41 sono della proposta R38 «IA», **P-42…P-54** e
  **P-60…P-65** della chat moderna, P-55…P-57 della .6a, **P-66…P-77** della .6b1 e dei ritocchi grafici, P-78…P-80 del pop-up. Le manda l'orchestratore al thread
  dell'engine.
- **Le decisioni di Alessio sulla chat** (9/12) si citano come **DC-1…DC-21** (§ 3.3); quelle sul pop-up (12/12 sera)
  come **DC-22…DC-26** (§ 3.5).
- **Percorsi abbreviati**: **C/** = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`, **F/** =
  `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`, **A/** = `app/src/main/kotlin/dev/pampa/pampai/`;
  per l'engine **AI/** = `engine-ai/…/ai/`, **BR/** = `engine-ai-bridge/…/ai/bridge/assist/`, **UI/** =
  `engine-ai-ui/…/aiui/`.
- **Le grandezze**: piccola = mezzo pacchetto; media = un pacchetto; grande = due o più. Un pacchetto è: brief, sviluppo
  al PC con le prove, review, riprese sul dispositivo se servono, unione.

## 1. In breve: cosa cambia rispetto al 27/11

1. **Il passaggio tecnico resta facile.** Kotlin, AGP, Compose, Java uguali; tutti i 242 nomi dell'engine che PampAI usa
   esistono ancora (controllati per nome: la compilazione è la prova vera); le API del fork ci sono tutte. Cambiano
   Robolectric (4.17) e cinque usi deprecati (non uno).
2. **Tre cose cambiano da sole passando alla 4.0, e vanno sistemate subito in .1:** la voce si spegne (l'engine non
   dichiara più `RECORD_AUDIO`); **«Solo modelli gratuiti» è acceso di serie** e, con le scelte di modello che PampAI fa
   da sé, può anche non bastare a evitare una richiesta a pagamento (D1); la pagina «Modelli» mostra gli stili di Aria
   ma i tasti non fanno niente finché PampAI non li collega.
3. **La copia del database prima delle migrazioni, che il piano dava per fatta, non c'è** (c'è solo per la versione 3):
   va scritta in .1, insieme a un avvio unico dei dati e a una variante di prova che passa da R8 come la vera.
4. **La validazione stretta degli argomenti è ancora spenta di serie**: `strictToolExecution = true` in ogni domanda
   (PA-03).
5. **L'ordine segue la scelta 2 A** di Alessio: tecnica (.1), memoria (.3), servizio per le altre app (.4); poi «PampAI
   lavora meglio» (.2a: contesto in coda, conversazione intera, prompt nuovo) all'inizio dell'onda della chat. Il banco
   vero (.2b) non ferma nessuno.
6. **Il servizio per le altre app è molto più grande.** Il contratto ha il protocollo **3** (domande), il **4** (file e
   chat, chiesto da Pampa Archive, che senza non può uscire) e il **5** (cronologia, scrittura e dettatura, chiesto dalla
   tastiera). L'engine dà l'ospite, i limiti e un PampAI finto da copiare; PampAI scrive l'esecutore con le sue regole
   (quali strumenti, quale spesa, cosa resta salvato), le tabelle, il consenso e «Dalle app». La .4 diventa cinque parti.
7. **Pampa Mail aspetta le protezioni M-15** (la mail è un dato, non un'istruzione): una parte la fa l'engine (P-02), una
   PampAI; la cornice del protocollo 3 PampAI la mette da subito, per tutte le app (PA-16).
8. **Aria è pronta nell'engine**: la Perla, «Chiedi ad Aria», la riga di stato con l'icona dell'app, il testo che arriva
   carattere per carattere. Chat e overlay di PampAI la montano a mano.
9. **Cinque pezzi che il piano dava per «dipende dall'engine» non ci sono ancora**: il contratto delle schede, il
   passaggio delle conversazioni di ClasseViva, la trascrizione lunga per Notes, Gemini Nano, l'aiuto di Aria.
   Diventano richieste e le sottofasi relative restano in attesa.
10. **Quanto è grande:** **40–44 pacchetti** nel piano del 6/12; con la chat moderna **circa 32 in più** e col lato PampAI
    della R38 **circa 4½**, più i 2 della .28 e 1½ in più per il pop-up nuovo e «Hey Aria»: **circa 81–85**, di cui una ventina aspettano l'engine (P-42, P-54, P-64, P-65, P-61 e la R38).
11. **La chat moderna (9/12).** Il piano «chat moderna» porta la chat al livello di ChatGPT, Claude e Gemini sul telefono
    e la fa vincere su quattro cose: conosce il telefono e le app Pampa, Aria ha una personalità vera che cresce con te,
    ti fa vedere le cose (grafici, pagine, immagini), è gratis, onesta e ti segue nell'account Pampa. Le decisioni di
    Alessio (DC-1…DC-21) sono al § 3.3; le sottofasi al § 5; l'ordine al § 6. **Le tre domande regine** (la prova d'uscita
    del piano intero, sul telefono accanto a ChatGPT): «fammi il grafico della media di matematica da settembre»,
    «riprendi quello che dicevamo ieri», «cosa sai di me?».

## 2. Da dove partiamo

### 2.1 PampAI oggi

- `main` a `9a435ae` (8/11), versione **1.4.0 (11)**, stato pulito; engine sottomodulo a `4e8c1dc` (3.0.4 più il fork
  `ab11336`, `4e8c1dc`). Tre moduli, 166 file Kotlin, circa 23.800 righe.
- **Un ramo locale non unito**: `lavoro/contesto-anello` (`9914e4f`, `b6244f2`, worktree `D:\t3-worktrees\pampai\contesto`):
  il contatore del contesto che conta tutto e l'anello accanto al chip del modello, scelto da Alessio il 29/11, sopra la
  3.0.4, con le prove verdi (331 + 80). C'è anche il worktree `D:\t3-worktrees\pampai\contesto-rosso`, staccato su
  `main`, usato solo per le prove rosse di quel lavoro: si toglie in .1.
- **Le prove**: 312 `@Test` in `core-assistant` (26 Robolectric, 4 di migrazione), 109 in `feature-assistant` (11
  Robolectric, 5 Roborazzi, le classi `*Screenshots*` fuori dal giro normale), 16 in `app` (`FaultInjectorTest`, solo
  debug). Nessuna prova strumentata.
- **I dati da non perdere**:
  - Room v7 `pampai.db`: conversazioni (ad albero, con le versioni), messaggi, allegati (anche file fuori dal database,
    `C/db/ConversationsRepository.kt:718–746`), corse, consumi, `memories`, `reminders`, operazioni e audit, le 15
    tabelle `aria_*`;
  - DataStore `pampai`, `conversation_models`, `aria_research_*`; dell'engine `ai`, **`ai_keys`**, `fluid_engine`;
  - **da .3**: la memoria nuova vive nella cassaforte dell'engine (`FluidVault`, chiave del Keystore, `noBackupFilesDir`),
    non in Room.
- **Le difese di oggi, com'erano davvero** (verificato in `C/di/DatabaseModule.kt`):
  - la copia `pampai.db.v3-backup` si fa **solo** se il database è alla versione 3, e una volta sola (:106–125): dalla
    v7 in avanti **nessuna copia**;
  - se l'apertura fallisce, i file si spostano da parte e si apre un database **vuoto** (:53–69); se lo spostamento
    fallisce, si copia e si cancella l'originale anche se la copia è fallita (:136–139);
  - una versione più vecchia installata sopra una più nuova **cancella tutte le tabelle** (:82); `allowBackup="false"`:
    **dopo l'installazione vera non si torna indietro**.
- **La variante di prova** esiste già: `dev.pampa.pampai.debug` («PampAI debug», `app/build.gradle:74`), firmata
  `pampa.jks` se `local.properties` ha la firma; **non passa da R8** (la vera sì: `minifyEnabled true`). Le build di
  sviluppo delle altre app la cercano **prima** di PampAI vera e ripiegano sulla vera se non c'è (`BR/AiAssistClient.kt:60–73,1029`);
  le build vere la ignorano.

### 2.2 L'engine oggi

- Ramo `t3/liquid-glass-engine`, **R29 `217c2d5`** (base delle analisi), versione `4.0.0-dev`, contiene la 3.1.3 (R14b).
  Il 6/12 è arrivata la **R30 `7b0c4af`**: gli avvisi con un pulsante salgono dal basso sopra pillola, barra o tastiera
  (quelli che informano restano in alto; `placement = Top` per tenerne uno in alto), la prova della memoria di Aria
  corretta, la voce scelta della barra laterale leggibile in scuro; niente nei moduli IA. Le prossime R le annuncia il
  thread dell'engine con l'hash. Il tag 4.0.0 arriva alla grande uscita [eco].
- **Lo stato dell'engine al via** (scelta comune del 27/11: «prima si finisce l'engine»): il thread dell'engine ha aperto
  la corsia di PampAI il 5/12; F9 nell'engine è fatto per quello che serve alle onde 1 e 2; restano aperti F11 (la
  vetrina) e la pulizia per l'uscita. Si aggancia solo a commit già spinti (PA-01).

### 2.3 Chi aspetta PampAI

Dettagli e fonti in `analisi-ecosistema.md`. Nessuna PampAI vera fa oggi da ospite: tutte le app clienti aspettano .4.

| App | Cosa aspetta | Protocollo | Quanto preme |
|---|---|---|---|
| **Pampa Archive** | Aria nel visore col file aperto, chat che resta in «Dalle app» e si continua in PampAI, copia del file tolta 30 giorni dopo l'ultima domanda, strumenti spenti nella chat continuata | 4 | **blocca l'uscita di Archive** (D-32 di Archive) |
| **Fluid Keyboard** | dettatura (grezzo e ripulito), Correggi / Rendi più chiaro / Riscrivi / Traduci, chat di testo «Continua in PampAI», e la regola «con `history = none` non resta niente» | 5 | le sue tappe T7–T8 |
| **Pampa Mail** | «Chiedi ad Aria» su lettura, scrittura, ricerca; le domande in «Dalle app» (D-67); **M-15**; più avanti M-31 | 3 (+ M-15) | la sua T8, dopo la sua F8 |
| **ClasseViva, Transit, Weather, Notes** | togliere le chiavi proprie (F9.9); Weather anche il riepilogo del mattino; ClasseViva anche il file dall'allegato e il trasloco delle conversazioni (.19); Notes anche la trascrizione lunga (.5) | 3 | le loro corsie F12 |
| **Gallery, Converter, Store, Fluidify** | i loro strumenti trovati da Aria (parità .18), le loro schede (.7b); Gallery presta il modello del significato | ponte dei tool | le loro corsie F12 |

**Le uscite sono insieme** [eco]: nessuna app si pubblica prima della grande uscita, quindi l'uscita di Archive non chiede
una PampAI pubblicata prima, ma una PampAI 4.0 con .4b pronta per quel giorno. Si distinguono tre momenti: **la consegna
alle app** (le loro build di sviluppo provano contro la PampAI di prova), **l'integrazione verificata** (le coppie di
build vere, firmate, provate sull'emulatore con dati inventati, § 10), **l'uscita coordinata**.

## 3. Le decisioni

### 3.1 Le scelte di Alessio che restano [U]

Dal 27/11 (`risposte-alessio.md`), non si ridiscutono:
- **ordine** (2 A): prima passaggio tecnico, memoria e servizio per le altre app (.1, .3, .4); poi chat, schede,
  overlay;
- **schede**: tutte rifatte e intelligenti, anche meteo, voti e bus; quella che non si disegna non si mostra (3); **una
  sola scheda per risposta**, anche con più app, il resto righe di fonte (B, 27/11 sera);
- **luoghi**: la cartolina ferma della mappa, che apre la mappa al tocco (4 A);
- **niente blocco con l'impronta** (5 C, .13 tolta);
- **prima di chiedere**: solo il ritaglio della foto allegata (6 A);
- **il tablet**: la variante di sviluppo accanto per tutto F12, la vera sopra la sua solo alla fine (A);
- **F9.10**: contesto in coda (1 A), conversazione intera poi riassunto (2 A), temperatura del modello (3 A),
  OpenRouter con l'interruttore (4 B), modello avanzato deciso prima (5 A), banco vero (6 A), risultati onesti (7 A),
  prima l'engine poi il prompt di PampAI dentro il rifacimento (8 A);
- **F9.12** (29/11): la strada B intera (stili, compiti, scelta guidata), foto e documenti con le domande difficili, un
  servizio solo, il consiglio in chat una volta, il chip che cambia solo quella conversazione, costi a parole, «Dietro
  le quinte» in Avanzate;
- **il contatore del contesto**: l'anello accanto al chip del modello (29/11);
- **Aria e la parità**: tutto quello che si fa da «Chiedi ad Aria» in un'app si fa da Aria in PampAI (.18); le
  conversazioni salvate di ClasseViva in «Dalle app» (.19); «Chiedi ad Aria» dall'allegato di ClasseViva (ClasseViva 2);
- **F9.1** (contratto inverso): il consenso col foglio unico (1 A, 3 B), la tabella di serie (2 A), la chat «Dalle app»
  che tiene le domande finché l'utente non le toglie (6 B); il riepilogo del mattino di Weather è una domanda ad Aria
  (Weather 4 A); WhisperX resta in Notes (Notes 3 A); il modello del significato lo presta Gallery (Gallery 6 B);
- **la lingua**: l'app è solo in italiano (piano del 27/11, § .16).

### 3.2 Le decisioni nuove

| # | Decisione | Tipo |
|---|---|---|
| PA-01 | **Aggancio all'engine**: il sottomodulo va all'ultima R spinta quando parte .1 (al 6/12 la **R30 `7b0c4af`**, sopra la R29 senza cambi nei moduli IA) e si sposta in avanti con le R successive quando servono a una sottofase o correggono un difetto. Dopo ogni `engine-install.ps1` (che riscrive `engine.properties` con la versione `4.0.0-dev`) si rimette `engine.commit=<hash>` e si passa `engine-doctor`. Mai un commit non spinto. | [O] (attua la scelta comune del 27/11) |
| PA-02 | **Il ramo `lavoro/contesto-anello` entra per primo**, sulla 3.0.4 com'è (prove verdi lì), poi si passa all'engine; in .2a il contatore si semplifica con `lastCallUsage`, `servedModel` e `HistoryCompactor.replay`. | [O] |
| PA-03 | **`strictToolExecution = true` in ogni domanda** che passa dall'orchestratore (chat, overlay, domande delle app, sottofondo, ricerca); i comandi rapidi, che non passano dall'orchestratore, controllano gli argomenti allo stesso modo. Una prova per percorso, aggiunta quando il percorso nasce. | [O] (richiesta esplicita di Alessio) |
| PA-04 | **`RECORD_AUDIO` nel manifest dell'app** in .1; si controlla il manifest risultante e si provano il sì e il no del permesso in chat e nell'overlay. | [O] |
| PA-05 | **Gli stili di Aria si collegano in .1** (`applyModelStyle`, `saveModelStyle`), non in .9: niente tasti morti. Il resto dell'interfaccia di F9.12 in .9. | [O] |
| PA-06 | **«Solo modelli gratuiti» per chi aggiorna**, scritto in modo esplicito nella preferenza durante l'avvio dei dati (PA-22), prima di qualunque richiesta: **se fra i modelli salvati c'è un modello sicuramente a pagamento scelto da Alessio, PampAI lo tiene e lascia spento «Solo modelli gratuiti»; nei casi incerti (prezzo sconosciuto, catalogo assente) resta acceso**; **e** il limite applicato al modello effettivo subito prima dell'invio, anche dopo le scelte di PampAI (chip, «Rigenera con…», aiuto per le immagini, riserve, ricerca). | [U] D1 = A (6/12); [O] per il controllo all'invio |
| PA-07 | **L'icona di PampAI diventa la Perla** (`@mipmap/fluid_aria_launcher` di `engine-ai-ui`, adattiva con lo strato per le icone a tema; `@drawable/fluid_aria_mark_mono` per le notifiche); il nome resta PampAI. La variante di prova tiene un'icona riconoscibile come diversa (la Perla con un segno «prova»), perché due icone uguali si confondono. Si fa in .6a. | [U] D2 = B (6/12) |
| PA-08 | **La lingua**: tutta l'app in italiano anche su un telefono in un'altra lingua: lingua dell'app `it` (`localeConfig` col solo italiano più `setApplicationLocales`), così si allineano anche le parole dell'engine senza `Context` (`FluidLanguage.current`) e le notifiche. | [O] (attua la scelta del 27/11) |
| PA-09 | **Un ricordo cancellato e la conversazione in corso**: in quella conversazione Aria lo vede ancora **finché non la chiudi**; dalla conversazione dopo no. Il blocco dei ricordi non si salva in Room (.2a): riaprendo la conversazione più tardi il ricordo tolto non c'è più. | [U] D4 = B (6/12) |
| PA-10 | **L'ordine dentro la .4**: .4a1 → .4a2 → .4b (Archive, che blocca la sua uscita) → .4c (la tastiera) → .4d (Mail, quando l'engine consegna). | [O] |
| PA-11 | **La cronologia sul tablet**, nella vista larga: **un cassetto** che si apre quando serve, come oggi (`FluidDrawer`); la chat resta al centro. | [U] D6 = A (6/12) |
| PA-12 | **La precedenza delle scelte di modello e di ragionamento**: la scelta della conversazione > un'impostazione esplicita dell'utente > lo stile > l'euristica di PampAI (`AssistantEngine.kt:379–388`, che vale con «Automatico» acceso). Un livello esplicito già salvato resta finché l'utente non sceglie uno stile o passa ad «Automatico». | [O] |
| PA-13 | **Il router e il riassunto sempre sul modello piccolo**: `pinTo` e il ramo `override` di `ModelSelection` fissano solo chat e profondo, mai il router; senza un router piccolo il riassunto si fa con quello che l'engine prevede di suo, mai col modello grande. | [O] |
| PA-14 | **Il database cresce per sottofase, una alla volta**: il numero di versione lo assegna l'orchestratore nel brief, **un solo ramo aperto alla volta cambia lo schema**, ogni versione ha lo schema esportato e la prova di migrazione; alla fine la catena intera **v7 → ultima** con righe inventate ma realistiche. Le tabelle di prima restano come copia in questa versione. | [O] |
| PA-15 | **«Dalle app»**: le voci raggruppate per app (nome e icona letti da Android); niente si cancella da solo (6 B), salvo la copia dei file di Archive (30 giorni) e quello che `history = none` vieta di salvare; le domande in sottofondo segnate come tali quando il contratto lo dice (P-16). | [O] |
| PA-16 | **La cornice per tutte le domande delle app**: dal 6/12 la mette l'engine anche nel protocollo 3 (F8.123, R33): PampAI usa `AiAssistWriting.turn(call)` e **non aggiunge una sua cornice** (quando `call.prompt` c'è, la cornice è già messa). Solo se .4a1 dovesse partire su una R senza F8.123, PampAI incornicia da sé e la toglie all'aggancio della R33. | [O] |
| PA-17 | **Prove sul dispositivo e app vere di Alessio**: nelle prove la PampAI di prova **può sempre leggere** dalle app vere (meteo, voti, orari…) col ponte dei tool; **mai** usare uno strumento che scrive o manda qualcosa (calendario, sveglie, messaggi, impostazioni, file). Con le chiavi vere quei dati arrivano al servizio IA: è accettato. | [U] D7 = B (6/12) |
| PA-18 | **Le chiavi per le prove.** Le prove ripetibili usano un servizio finto a copione (niente chiavi). Per il banco al PC e per le prove vere sul dispositivo **le chiavi le dà Alessio con la richiesta dei segreti** (consegna a file) e le inserisce l'orchestratore: al PC solo nell'ambiente del processo; sul dispositivo con un caricamento solo della variante di prova (un file temporaneo letto e cancellato subito, mai nei registri, mai in chat o nei file del progetto). Alla fine la PampAI di prova si disinstalla; ad Alessio si consiglia una chiave apposta con un tetto di spesa. | [U] D8 = B (6/12) |
| PA-19 | **La riga di OpenRouter** «più affidabile / più economico» la scrive PampAI accanto a quella della politica dei dati, con `setOpenRouterRouting`; di serie «più affidabile». | [O] |
| PA-20 | **Le frasi di stato della chat**: le stesse che il ponte manda alle app (`AiStatusPhrases`); se l'engine non dà il passaggio da `AssistantState` (P-05), PampAI lo scrive. | [O] |
| PA-21 | **Cosa sa Aria quando risponde a un'app: solo quell'app.** Usa la pagina e gli strumenti di quell'app; niente ricordi di Alessio, niente cose del telefono (schermo, notifiche, posizione, contatti, calendario), niente strumenti di PampAI sul telefono. I ricordi li usa quando si parla con Aria in PampAI. Niente dopo-turno sulle domande delle app: i ricordi che nascono da un'app arrivano solo come proposte col protocollo della memoria (`AiMemoryProtocol`) e il consenso. | [U] D9 = A (6/12) |
| PA-22 | **Un avvio unico dei dati**: migrazione (con la copia), la preferenza di D1, il passaggio di memoria, profilo e promemoria girano una volta, sotto un lucchetto, **da qualunque porta** parta il processo (l'app, un worker, `BootReceiver`, il provider dell'ospite). Finché non è finito, l'ospite risponde «non pronta» (`ready`) e chiede di aprire PampAI. | [O] |
| PA-23 | **La variante «prova»**: un tipo di build come la vera (R8 acceso, risorse ridotte), col pacchetto `dev.pampa.pampai.debug`, il nome «PampAI debug» e un'icona diversa dalla vera. Si usa in .1 per un giro breve e in .17 per tutte le prove sul tablet. La vera si installa sopra quella di Alessio solo dopo che la catena v7 → ultima ha girato **sul tablet** con la variante prova. | [O] |
| PA-25 | **I file del database non si toccano mai in automatico** (dopo la verifica della .1a, 6/12): PampAI non rinomina, non sposta, non tronca e non cancella mai da sola `pampai.db` e i suoi laterali; fa copie (registrate e controllate), aperture e fermate riprovabili. Se il file è davvero rovinato, l'app si ferma e offre la scelta esplicita «Ricomincia con un archivio nuovo»: si usa un altro nome di file e il vecchio resta intero dov'è. I segni dei passi «una volta» sono legati all'archivio in uso. | [O] |
| PA-24 | **Nella variante di prova gli strumenti che scrivono delle app vere sono spenti**: le letture passano (D7), le scritture e gli invii verso le app vere non partono mai, qualunque cosa chieda il modello; si possono usare solo verso le varianti di prova delle app e la galleria dell'engine. | [O] (attua D7) |

### 3.3 Le decisioni sulla chat moderna (9/12) [U]

Testo intero in `esplorazione/decisioni-chat-9-12.md`. In breve, e dove vanno:

| # | Decisione | Dove |
|---|---|---|
| DC-1 | La domanda sale in cima; la domanda in Markdown, compatta se è lunga; lo schermo segue la risposta ma si ferma a ogni risalita; un tick per carattere con un tetto al secondo, tick diversi per errore, fine e simili, con gli effetti dell'engine | .6b1 (aptica), .6b3, .6c; P-45, P-63 |
| DC-1b | Con «Riduci animazioni» acceso nel telefono il tick per carattere si spegne (restano fine risposta, errore e gli altri); l'interruttore «Vibrazione mentre scrive» lo può riaccendere | .6b1 |
| DC-2 | Suggerimenti dopo la risposta solo con un passo utile, due o tre, si spengono | .6b3; P-46 |
| DC-3 | Niente «Pensa di più» | .6c (PA-12 non cambia) |
| DC-4 | Niente pollici | .6b2, .15 |
| DC-5 | Usi: curiosità e domande veloci; il telefono e le app Pampa; scrivere (non studiare) | ordine (§ 6): .7a e .7b prima dei grafici; bozze in .21a; formule e progetti scendono |
| DC-6 | La personalità di Aria subito dopo la chat rifatta, mentre l'engine prepara la R38 (la «R37» della decisione è oggi la R38) | .20a |
| DC-7 | Calda e diretta, con una personalità vera e riconoscibile (sul modello di Grok) | .20a |
| DC-8 | Il carattere si sceglie scrivendo; quasi tutte le impostazioni si cambiano dalla chat o a voce | .20a, .20b |
| DC-9/10 | Aria gestisce da sola `soul.md` e `memory.md`, anche da quello che legge, con Annulla e la cronologia; mai nelle risposte alle altre app (PA-21) | .20a, .20c |
| conferme | Soldi, chiavi, cancellazioni e permessi alle app chiedono un tocco; il resto subito, con Annulla | .20b |
| DC-11 | Tutto nell'account Pampa, sincronizzato, anche personalità e ricordi; niente file di copia | .14 |
| DC-12 | Grafici ogni volta che aiutano, anche coi numeri che Aria conosce (con la fonte sotto) | .21a |
| DC-13 | Pagine anche interattive, subito | .21b; P-54 |
| DC-14 | Formule: prima la prova di 10 domande | .21a |
| DC-15 | I progetti per ora no | fuori |
| DC-16 | Immagini da una descrizione coi modelli a pagamento | .25 |
| DC-17 | La voce dal vivo solo coi modelli a pagamento; niente mani libere a turni. **Cambiata dal DC-26** (12/12 sera, § 3.5) | .26; P-65 |
| DC-18 | Aria **non** impara da mail ricevute e messaggi scritti da altri, salvo quando l'utente lo chiede; da tutto il resto sì | .20a, .20c |
| DC-19 | Nell'account le chat sì (senza allegati), le chiavi no | .14 |
| DC-20 | Le azioni sul telefono, le «azioni fidate» e la politica dei dati di OpenRouter **si cambiano subito dalla chat**, con Annulla (nessun tocco). **Precisata il 21 e il 22/12**: se Aria ha letto testo scritto da altri, in questo messaggio o in uno precedente che ha ancora in vista, accendere le azioni o aggiungere un'azione fidata chiede un tocco | .20b |
| DC-21 | Un ricordo che Aria giudica inutile **lo cancella da sola**, con Annulla e la cronologia (eccezione voluta) | .20c |

### 3.4 Direzione visiva di Aria, 11 e 12 dicembre [U]

La [direzione minimale](esplorazione/aria-minimale.md) aggiorna la presentazione della chat
e della cronologia dalla .6b2 in poi. Domanda neutra a destra, risposta sul fondo libero,
vetro sui comandi flottanti. Il **modello** si sceglie in alto a destra con un menu a discesa.
L'**anello del contesto** è dentro il campo immediatamente prima di Invio. I pacchetti già
collaudati conservano la documentazione della versione provata.

Dal 12 dicembre sul telefono **Conversazioni è una pagina intera** in entrambi gli orientamenti.
PA-11 continua a valere per il tablet largo. La barra si alza sopra i gesti di Android. Il campo
si estende fino al microfono quando si comincia a scrivere. Invio ne prende il posto e il «+»
rimane separato. La .6c deve conservare questi comportamenti con il campo dell'engine.

Il secondo intervento del 12 dicembre è descritto in [Menu della chat e impostazioni](esplorazione/aria-menu-impostazioni.md).
Aprendo i menu brevi, bozza e comandi restano visibili e fermi. La scelta del modello e il suo
servizio si leggono direttamente nell'indice. Le pagine figlie tornano al livello da cui si è arrivati.

Il passaggio successivo è in [Icone, vetro e invio](esplorazione/aria-icone-vetro.md).
Conservare il marchio del modello distinto da quello del servizio, il fondale dei pannelli
di opzioni e la tinta della barra quando si può inviare. P-71 e P-72 sono richieste all'engine.

### 3.5 Aria ovunque: il pop-up, «Hey Aria», la voce dal vivo e la tastiera, 12 dicembre sera [U]

Alessio vuole un pop-up di Aria molto migliore e nativo, sul modello di «Scrivi a Siri»: il campo che si illumina
sopra la tastiera, i suggerimenti come bolle sopra il campo, il fascio di luce che sale dal basso e cresce con la voce,
e animazioni nuove della Perla. Il fascio è lo stesso che Fluid Keyboard ha chiesto all'engine (K-12): l'engine porta
il codice vero di Voice Glow (libraries.dev/voice, pacchetto `voice-glow`, licenza MIT, commit `9194b0e2`) con la nota
di licenza, con un'API sola per la tastiera e per PampAI (P-78).

| # | Decisione | Dove |
|---|---|---|
| DC-22 | Il pop-up rifatto viene **subito dopo la .6c**, perché usa lo stesso campo, e prima della .20a | .8a |
| DC-23 | Aria si apre col **tasto laterale** (PampAI è già l'assistente predefinito) e con **«Hey Aria»**: un interruttore **spento di serie**, la parola riconosciuta sul telefono, niente che parte prima. Accendendolo si dice prima che il microfono resta in ascolto, con la notifica fissa, il pallino verde e un po' di batteria. La parola d'attivazione di sistema è riservata agli assistenti del produttore | .8b; P-79 |
| DC-24 | **«Parla dal vivo» subito dopo il pop-up**: si chiede all'engine di anticipare P-65. Con chi si apre: DC-26 | .26; P-65 |
| DC-25 | **I suggerimenti stanno nel pop-up**, come bolle sopra il campo, non nella barra della tastiera. Per il resto Fluid Keyboard ha un **«modo Aria»** molto integrato: la sua dettatura col fascio di luce scrive nel campo di Aria, il microfono è uno solo e si parla o si scrive senza cambiare modalità. Il contratto si scrive col thread della tastiera prima della .8a | .8a, Fluid Keyboard |
| DC-26 | **La voce dal vivo anche coi gratuiti, solo con Gemini Live**, con un avviso chiaro sulla privacy (col livello gratuito Google può usare la voce). Cambia DC-17, che era stata presa pensando che la voce dal vivo costasse; le mani libere a turni coi gratuiti restano escluse | .26; P-65 |

## 4. L'engine: cosa si accende, cosa cambia da solo, cosa si riusa

### 4.1 Le opzioni da impostare

Tutte in `AI/orchestrator/AiOrchestrator.kt` alla R29. Elenco completo in `analisi-engine-ia.md`, § .2.

| Opzione | Di serie | PampAI | Dove |
|---|---|---|---|
| `AskInput.strictToolExecution` (:156) | `false` | **`true` sempre** (PA-03) | .1 |
| `AskInput.turnContext` (:172) | vuoto | ora col giorno, schermo, ricordi, categorie aperte, titolo, plugin, schermo bloccato: escono dal prompt di sistema | .2a |
| `AskInput.fileTokens`, `nativeDocuments` (:179, :184) | 0, `false` | solo nelle chat dei file del protocollo 4 | .4b |
| `longHistory` (:328), `historyWindowShare` 1/3, `historySummaryTokens` 700 | acceso | di serie; il tetto di Groq si rivede solo dopo il banco | .2a |
| `historyKeepsTurnContext` (:347) | `true` | `true`, ma il blocco dei ricordi non si salva nella storia (G7, D4) | .2a |
| `offerDeepTool` (:357) | `false` | `false`; via `modello_avanzato` dal prompt | .2a |
| `keepTurnModel` (:396) | `true` | `true`; `attachmentFallback` diventa la strada principale e va provato | .2a |
| `reuseIdenticalReads` (:376) | `true` | `true`, rivedendo le prove che contano esecuzioni e ricevute | .2a |
| `historyToolResultChars` (:303) | 1.200 | non conta con la storia lunga: la decisione del 27/11 cade | — |

Finché non arriva .2a, la chat della 4.0 gira con la storia di oggi (8 scambi, `C/db/ConversationsRepository.kt:603`,
`AssistantEngine.kt:708`) e il prompt di oggi senza `modello_avanzato` (che l'engine non offre più): la riga si toglie già
in .1.

### 4.2 Cosa cambia da solo

| Cosa | Effetto | Cosa fa PampAI |
|---|---|---|
| `RECORD_AUDIO` non più nell'engine (`engine-ai` e `engine-ai-ui`; lo dichiara solo `engine-audio`, che PampAI non usa) | niente voce, niente dettatura nell'overlay | PA-04, in .1 |
| «Solo modelli gratuiti» acceso di serie (`AI/keys/AiModelStyle.kt:45,335`, `AI/provider/ProviderFactory.kt:73–105`): filtra chat, profondo, router e riserve **quando costruisce il servizio**; poi PampAI rimette i suoi modelli (`AssistantEngine.kt:649–665`, `ModelSelection.kt:93–109,135`) | un modello a pagamento sostituito in silenzio, **oppure** una richiesta a pagamento con l'interruttore acceso; senza un gratuito la domanda finisce in `RateLimited` | PA-06 e D1, in .1 |
| La parte «Modelli» mostra gli stili (`UI/settings/FluidAiSettingsSection.kt:327`) | tasti che non fanno niente | PA-05, in .1 |
| I testi dell'engine seguono la lingua del telefono (F8.53) | metà app in inglese su un telefono in inglese | PA-08, in .1 |
| Le letture riuscite arrivano senza intestazione; temperatura non mandata; tetto di ragionamento in più; OpenRouter «più affidabile»; router Groq `gpt-oss-20b`; chat OpenRouter `openrouter/free` | risposte diverse, conversazioni del banco finto non più uguali byte per byte | si prova; si dice nelle novità |
| `modello_avanzato` non più offerto | il prompt di oggi lo chiede: un giro sprecato | via dal prompt in .1 |
| La memoria pulisce all'apertura e rifiuta i testi che sembrano chiavi | una domanda «Vuoi che lo ricordi?» vecchia sparisce; l'import può contare diverso | .3 |

### 4.3 Cosa si riusa invece del codice di PampAI

Tabella completa in `analisi-engine-ui.md`. In breve: `FluidScreen` con `toolbar { }` (al posto di `ChatTopBar`), il
campo `fluidAssistantField` (file `FluidComposerInField.kt`), `FluidDrawer` (PA-11),
`FluidRevealingText` (ora per caratteri), `FluidAriaMark` e `FluidAriaWarmUp`, `FluidAssistantStatusRow` e
`FluidAssistantReasoning`, `FluidModelTipCard`, `FluidModelWords`, `FluidAiStyleGuide`, il pannello allegati di
`engine-media`, `FluidFileViewer` in un foglio, `FluidShareSheet`, `FluidIncoming`/`FluidShareInSheet`, `FluidReminders`
e `FluidUpcomingRemindersPage` (in `engine-ui`, `FluidNotifyPages.kt:477`), `FluidMemoryPage` e `FluidMemoryNoticeCard`,
`FluidConnectorsPage`, `FluidMapPostcard`, `PampaAccountRow`, `fluidAiDiagnosticsSection`, `FluidFeedbackRow`,
`FluidLabPage`, `engine-search`, i componenti dei file del protocollo 4 (`FluidAssistFileFacts`, `FluidAssistToolsNotice`,
`FluidAssistFileModelSwitch`…), l'ospite `AiAssistHost` e il PampAI finto della galleria
(`sample/…/novita/F9p1Scenes.kt:313–405`, `F8p65KeyboardPampai.kt`). Per i PDF c'è già `pdfbox-android` 2.0.27 in PampAI
(`gradle/libs.versions.toml:19,54`): niente seconda libreria.

## 5. Le sottofasi

| Sigla | Titolo | Grandezza | Dipende da | Stato |
|---|---|---|---|---|
| .1 | Il fork riassorbito, l'engine 4.0 e i dati al sicuro | grande (2–3) | R29 | pronta |
| .3 | La memoria che funziona | grande (2–3) | .1 | dopo .1 |
| .4a1 | L'ospite, l'esecutore e le sue regole | grande (2) | .1; i ricordi delle app da .3 | dopo .3 |
| .4a2 | Consenso, «Dalle app» e consumi per app | media-grande (1–2) | .4a1 | dopo .4a1 |
| .4b | File e chat (Archive) | grande (2) | .4a2 | dopo .4a2 |
| .4c | La tastiera: chat di testo, scrittura, dettatura | grande (2) | .4a2 | dopo .4b |
| .4d | Mail e le domande non fidate (M-15) | media (1) più la prova con Mail | .4a1, **P-02** | aspetta l'engine |
| .2a | L'IA che lavora meglio: contesto, conversazione intera, prompt | grande (2) | .1, .3 | inizio onda 3 |
| .2b | Il banco vero, prima e dopo | media (1) | le chiavi di Alessio (PA-18); il «dopo» dopo .2a | in parallelo |
| .5 | La trascrizione per Pampa Notes | grande (2) | .4a2, **P-36a** e P-37 (R38), la corsia di Notes | aspetta l'engine |
| .6a | Aria, il cassetto anche sul tablet, la ricerca `engine-search` | grande (2) | .2a | **fatta** (`be0b4e0`) |
| .6b1 | La pagina, la risposta e l'aptica | grande (2¼) | .6a, l'adozione della R36 | **fatta** (`6d16fb7`), coi ritocchi grafici del § 3.4 |
| .6b2 | Le azioni | grande (2¾) | .6b1; P-43, P-44, P-60 (con ripieghi) | **fatta** (`41ccf92`), con la `.6b2-bis` («Nuova chat da qui», Room **v15**) |
| .6b3 | La domanda e lo scorrimento | grande (circa 3) | .6b2; P-45, P-63, P-46, P-67 sull'**anteprima della R38** (13/12: niente ripieghi; le tappe 1–4 sulla R36, poi l'anteprima; su `main` all'adozione della R38) | **in corso** (brief `F6b3-brief.md`) |
| .6c | Il campo | grande (2) | .6b3; P-06, P-07 (consegnate) | dopo .6b3 |
| .7a | Ricevute semplici, fonti apribili e le fonti del web | grande (2) | .20a; P-41 (R38) per Groq | onda 4 |
| .7b | Le schede intelligenti, e «Oggi» | grande (4) | .7a, **P-03**, i campi nei tool delle app | onda 4 (un dominio alla volta) |
| .8a | Il pop-up di Aria, rifatto | grande (3) | .6c; P-78 (con ripiego); il «modo Aria» di Fluid Keyboard | subito dopo la .6c (DC-22) |
| .8b | «Hey Aria» | media (1) | .8a; **P-79** | dopo la .8a |
| .9 | Impostazioni, chiavi, consumi, modelli e connettori, «Aria e tu» | grande (3) | .4a2, .6c, .20c | onda 6 |
| .10 | Gemini Nano, se c'è | media (1) | **P-11** | aspetta l'engine |
| .11 | L'aiuto passa da Aria | media (1) | **P-12**, la documentazione di ogni app | aspetta l'engine |
| .12 | Promemoria, notifiche, arrivi, file ed esportazioni | grande (2½) | .6c, .21a | onda 6 |
| ~~.13~~ | ~~Il blocco con l'impronta~~ | tolta | scelta 5 C | — |
| .14 | Account e persone, e la sincronizzazione | grande (3½) | l'account (F10.7, F10.9), .3, .20c, **P-61** | aspetta l'account |
| .15 | Diagnostica, segnalazioni e Laboratorio | media (1¼) | .6c, .20a | onda 6 |
| .16 | La pulizia | media (1) | dopo le altre | — |
| .17 | Le prove finali | grande (2–3) | tutte | — |
| .18 | Aria in PampAI arriva a tutto | grande (2) | .2a, .4a2; gli ospiti dei tool delle app | onda 3 |
| .19 | Le conversazioni di ClasseViva in «Dalle app» | media (1) | .4b (la tabella delle chat), **P-04**, la corsia di ClasseViva | aspetta l'engine |
| .20a | La personalità di Aria | grande (4) | .6c; nessuna richiesta all'engine | onda 3 |
| .20b | Comandabile dalla chat | grande (1½) | .20a | onda 4 |
| .20c | Cosa sa di te | grande (2½) | .20b; **P-64**, P-51 | onda 4, quando c'è P-64 |
| .21a | I grafici, le bozze e la condivisione | grande (3¾) | **P-42**, P-50, P-47 | onda 5 |
| .21b | Le pagine, anche interattive | grande (3½) | .21a; **P-54**, P-48 | onda 5 |
| .25 | Le immagini | grande (2) | le immagini **trovate**: **P-35** (R38) e la .27b; le immagini **create**: solo **P-33** (R38) | quando c'è la R38 |
| .26 | La voce dal vivo | grande (1½) | .8a; **P-65**, anticipata (DC-24) | subito dopo la .8a, quando c'è P-65 |
| .27a | La modifica delle foto per le altre app | grande (2) | **P-31a, P-31c, P-33, P-32** (R38) | quando c'è la R38 |
| .27b | Le immagini e il web nelle risposte per la tastiera | grande (2) | .27a; **P-35**, `withoutLocation` (R38), F12.gallery.7 rilasciato | quando c'è la R38 |
| .27c | La correzione delle trascrizioni per Notes | piccola (½) | **P-31c, P-40** (R38) | con la .5 |
| .28 | Il nano sul telefono | grande (2) | la .5; **P-38b** (R38, pacchetto 10) per il gestore, **P-36b e P-39** (pacchetto 13) per Notes e la tastiera | quando c'è la R38 |

### F12.pampai.1 · Il fork riassorbito, l'engine 4.0 e i dati al sicuro

- **Cosa fa:**
  1. unisce `lavoro/contesto-anello` sopra `main` (PA-02), sulla 3.0.4, con le sue prove; toglie il worktree
     `contesto-rosso`;
  2. **la copia di sicurezza vera**: prima di ogni migrazione dello schema, quando la versione sul disco è più vecchia di
     quella dell'app, una copia `pampai.db.v<da>-backup` (con `-wal` e `-shm`) controllata dopo la scrittura, tenendo le
     ultime due; lo spostamento di un database che non si apre non cancella mai l'originale se la copia non è riuscita;
     prove Robolectric con un database v7 in WAL, la copia verificata, una migrazione interrotta e il ripristino;
  3. **l'avvio unico dei dati** (PA-22), che le sottofasi dopo riempiono (D1 qui, memoria e profilo in .3, promemoria in
     .12);
  4. **la variante prova** (PA-23) e la prova delle chiavi fra versioni: sull'emulatore (e sul tablet appena c'è la
     finestra) si installa la `.debug` di `main` (1.4.0), si salva una **chiave finta** (che non ha la forma di una chiave
     vera), si installa sopra la `.debug` di .1 con lo stesso pacchetto e la stessa firma, si legge. Lo stesso giro dopo
     ogni sottofase che cambia lo schema;
  5. il sottomodulo `engine` alla R29; `engine-install.ps1` coi nove moduli di oggi (`engine-ai` porta `engine-vault` da
     sé), poi `engine.commit` e `engine-doctor` (PA-01). Gli altri moduli entrano con le sottofasi che li usano;
  6. `AskInput(strictToolExecution = true)` e il controllo degli argomenti nei comandi rapidi (PA-03);
  7. `RECORD_AUDIO` nel manifest (PA-04);
  8. gli stili di Aria collegati (PA-05); «Solo modelli gratuiti» secondo D1 nell'avvio dei dati e **il limite sul
     modello effettivo prima dell'invio** (PA-06), provato con chip salvato, «Rigenera con…», aiuto per le immagini,
     riserve, ricerca programmata e catalogo assente; la riga `modello_avanzato` tolta dal prompt;
  9. la lingua italiana (PA-08), provata con `of(context)`, `FluidLanguage.current`, una notifica e il foglio del consenso
     su un telefono in inglese;
  10. nella variante di prova: le scritture verso le app vere spente (PA-24) e il caricamento delle chiavi da un file
      temporaneo (PA-18), con le prove che il file sparisce e che la chiave non compare in nessun registro;
  11. i deprecati: `ShieldDeadZone` → `ScrollEdgeDeadZone` (`F/chat/ChatRoute.kt:239`); via i quattro `motif`
      (`F/memory/MemoryRoute.kt:91`, `F/onboarding/OnboardingRoute.kt:63`, `F/profile/ProfileRoute.kt:71`,
      `F/usage/UsageRoute.kt:64`); il velo della barra di navigazione spento dopo `enableEdgeToEdge()` anche al cambio di
      configurazione (`A/MainActivity.kt:53`, come `sample/GalleryActivity.kt:133–141`);
  12. Robolectric 4.17 nei due moduli; i test che leggevano i testi per il modello; `NavigationInputTest` sulla barra
      nuova.
- **File:** `engine` (gitlink), `engine.properties`, `settings.gradle`, i tre `build.gradle`, `gradle/libs.versions.toml`,
  `app/src/main/AndroidManifest.xml`, le risorse della lingua, `C/di/DatabaseModule.kt` e l'avvio dei dati (nuovo),
  `C/runtime/AssistantEngine.kt`, `C/runtime/ModelSelection.kt`, `C/prompt/PromptBuilder.kt`, `C/bridge/` (l'elenco degli
  ospiti), `F/settings/AssistantSettingsItems.kt`, `F/chat/ChatRoute.kt`, le quattro pagine coi motivi,
  `A/MainActivity.kt`, i test toccati.
- **Prova d'uscita:** le prove di oggi verdi (con l'anello); il banco finto di F9.10 uguale **dove la 4.0 non cambia il
  testo per il modello**; la copia di sicurezza e il ripristino; la chiave finta letta dopo l'aggiornamento; la variante
  prova (R8) che si apre, chatta col servizio finto e passa l'avvio dei dati; la voce che chiede il microfono e il no
  gestito; uno stile toccato che cambia davvero i modelli; nessuna richiesta a pagamento con «Solo modelli gratuiti»
  acceso; un argomento sbagliato fermato; le pagine in italiano su un telefono in inglese.

### F12.pampai.3 · La memoria che funziona

Come nel piano del 27/11 (§ .3 e F9.3 «Il piano per PampAI»), con le correzioni della R29 e delle critiche.
- **Cosa fa:** `MemoryModule` con un `AiMemoryBook` aperto una volta su IO e l'estrattore sul modello del router;
  `C/db/MemoryRepository.kt` adattatore sottile; il passaggio dei ricordi di oggi (`importLegacy`, il conto, poi
  `memoriaPassata = 7`) e del profilo (prima le esclusioni da chiarire, poi `importProfile`, poi `profiloPassato = 7`),
  **dentro l'avvio dei dati** (PA-22); `ricorda`, `dimentica`, l'elenco; il dopo-turno (mai sulle chat temporanee, a
  schermo bloccato o su un «Condividi» senza conferma); la card «Ho ricordato…» con Annulla (colonna `memoryNoticesJson`);
  «Cosa ricordo di te» (`FluidMemoryPage`) coi ricordi per app d'origine; i promemoria in una pagina loro; la ricerca che
  scrive nella memoria invece che in `aria_profile`, seguendo «Ricorda da solo»; la memoria fuori dal contesto della
  diagnostica. Il blocco dei ricordi resta nel prompt di sistema come oggi (con `book.prompt(domanda)`) e passa al
  contesto in coda in .2a.
- **Le difese dei dati:**
  - il passaggio **non parte e non segna niente** se c'è un avviso aperto di `DatabaseRecovery`, o se `memories` è vuota
    mentre c'è un file `broken-*`;
  - se la cassaforte della memoria non si apre (`AiMemoryBook.open` lancia un'eccezione, `AiMemoryBook.kt:836–848`),
    PampAI **non scrive niente**, mostra un avviso e usa la memoria in sola lettura da Room; mai una memoria vuota che
    copre quella vecchia;
  - «Dimentica» su un ricordo passato segna anche la riga di Room, così un nuovo passaggio (se la cassaforte si perde)
    non lo fa tornare;
  - il conto dell'import si riprova con una riga che sembra una chiave (`AiMemoryPolicy.looksSecret`).
- **In più dalla R29:** la card e la notifica mostrano gli esiti `OutcomeNotFound` (domanda scaduta) e `OutcomeRefused`
  (sembra una chiave); **niente dopo-turno sulle domande delle app** (PA-21): i ricordi che nascono da un'app arrivano solo
  come proposte (`AiMemoryProtocol`) col consenso.
- **Le revoche** (tabella in .4a2): cosa fanno «Dimentica l'app», «Togli i ricordi di quest'app» e «Revoca la fonte»
  sulla memoria (`AiMemoryBook`: `setAppBlocked`, `forgetFromApp`, `forgetFromGrant`, `:530–550,598–608`).
- **File:** `C/di/` (nuovo `MemoryModule`), `C/db/MemoryRepository.kt`, `C/db/PampaiDatabase.kt`, `C/runtime/AssistantEngine.kt`,
  `C/tools/aria/AriaTools.kt`, `C/research/`, `F/chat/ChatMessages.kt`, `F/memory/`, `F/profile/ProfileRoute.kt`.
- **Prova d'uscita:** `MigrationTestHelper` dal `7.json` con righe inventate realistiche (e una che sembra una chiave), il
  conto, la seconda apertura senza doppioni; il passaggio rifiutato con `DatabaseRecovery` aperto; la cassaforte che non
  si apre; la card con Annulla dopo un riavvio; un ricordo dimenticato che non torna con un nuovo passaggio; D4 applicata.

### F12.pampai.4a1 · L'ospite, l'esecutore e le sue regole

È la base del servizio. Sblocca le domande del protocollo 3 (Mail, le app di F9.9) e prepara Archive e la tastiera.
- **Il provider e il manifest:**
  - `A/assist/PampaiAssistHost.kt`, sottoclasse di `AiAssistHostProvider` (`BR/AiAssistHostProvider.kt:48`): un solo
    metodo, `host()`, che monta `AiAssistHost(executor, consents, policy, limits, ready, history, …)` come il PampAI finto
    (`sample/…/novita/F9p1Scenes.kt:313–364`); `memory(…)` sovrascritto verso `memoryInbox` (.3);
  - **nel processo principale**, senza `android:process` (il finto della galleria usa `:pampai`, ma in PampAI Room e i
    DataStore non reggono due processi);
  - `<provider android:authorities="${applicationId}.ai.assist" android:exported="true">` senza permesso; meta-data
    `ASSIST_HOST` col protocollo più alto **davvero offerto** (3 qui, 4 con .4b, 5 con .4c);
  - **un'Activity di passaggio**, trasparente e non `singleTask`, per le due azioni `…action.ASSIST_CONSENT` e
    `…action.OPEN_ASSIST_CHAT`: legge chi chiama (`AiAssistConsent(host).begin(…)`, `AiAssistChatLink.resolve(activity)`),
    poi passa a `MainActivity` (che è `singleTask` e non vedrebbe chi chiama);
  - `policy` con `devBuild = true` solo nella variante di prova; `ready` falso finché l'avvio dei dati (PA-22) non è
    finito o mancano le chiavi.
- **L'esecutore** `C/assist/AssistExecutor.kt` (`AiAssistExecutor.execute(call, sink)`):
  - **la strada effimera**, per ogni domanda delle app: una `Conversation` solo in memoria (niente
    `ConversationsRepository`, niente `runs`, niente chat temporanea scritta in Room); un registro di diagnostica suo,
    senza il testo (o buttato a fine domanda); in `usage_events` solo numeri, senza il messaggio del fornitore; nessun
    `Log` col testo; nessuna notifica col testo; niente comandi rapidi. Resta salvato **solo** quello che il contratto
    prevede (la voce di «Dalle app» del protocollo 3, i turni delle chat dei file o di `history = full`);
  - **le regole sugli strumenti** (tabella sotto), applicate quando la domanda entra **e** subito prima di ogni chiamata
    (registro dei tool e `prepareToolExecution`), compresi precaricamento e ricerca;
  - **la spesa prima di partire**: ogni tentativo passa dalla stessa riserva della chat (`RuntimeBudgetCoordinator`),
    compresi riassunti, riprove e servizi di contorno; una chiamata interrotta con spesa incerta si conta come spesa e
    non si ripete da sola; un 429 del fornitore diventa `LimitReached`;
  - **la cornice** (PA-16); la superficie «app» (oggi `enum class Surface { APP, SESSION }` in
    `C/tools/PampaiToolContext.kt:26`); la pagina in un blocco a parte; `strictToolExecution = true`; scrive solo nel
    `AiAssistSink` (`thinking`, `tool(name, app, appName)`, `text`, `receipt`), mai lo stato deprecato `status(line, app)`;
  - **cosa sa Aria** (PA-21): solo la pagina e gli strumenti dell'app che chiede; nel contesto della domanda niente
    ricordi, schermo, notifiche, posizione, contatti, calendario; nessun dopo-turno.
- **Le regole sugli strumenti delle domande delle app:**

  | Caso | Strumenti dell'app che chiama | Letture delle altre app | Scritture, invii, conferme (di tutti) | PampAI (telefono: contatti, calendario, SMS…) | Connettori, web, memoria |
  |---|---|---|---|---|---|
  | `tools = none` (domande di scrittura, app senza l'ambito `tools`) | no | no | no | no | no |
  | `tools = caller_only` | solo letture | no | no | no | no |
  | `tools = caller` (di serie) | letture | sì, con la ricerca | **no**, finché non c'è la superficie della conferma (.4d) | no (PA-21) | connettori no; web sì; memoria no (PA-21) |
  | «non fidata» (P-02, .4d) | solo letture | no | no | no | no |
  | chat dei file dal visore (4) e dettatura | no (lo dice l'ospite) | no | no | no | no |
  | chat continuata in PampAI (Archive) | spenti di serie; l'utente li accende per quella chat; scritture e uscite di dati sempre confermate (D-35–D-38 di Archive) | | | | |

  «Lettura» e «scrittura» vengono dai metadati dello strumento (`isAction`, `needsConfirmation`); uno strumento che manda
  dati fuori (condividere, chiamare un indirizzo) conta come scrittura anche se non cambia niente. Una prova per riga.
  **Con la R33 (F8.123)** il catalogo si costruisce con `call.rules.registry(…)` e azioni, conferme, connettori, rete,
  memoria e strumenti del telefono si accendono solo coi permessi `call.rules.allows*`; l'ospite ferma la domanda se
  l'esecutore tenta un passo non permesso. **Ma** la rete o la memoria lette dall'esecutore senza passare da uno strumento
  l'ospite non le vede: lì vale solo `call.rules`, e PampAI la rispetta in ogni sua lettura (punto aperto del rapporto di
  F8.123). Il foglio del sì va dentro `sink.duringConfirmation { … }` (il tempo massimo si ferma, al più 120 s).
  **Il contratto «non fidato» (F8.123b)**: l'esecutore dichiara `AiAssistExecutor.untrustedContract = 1` (di serie 0:
  le domande marcate si rifiutano con `needs = [untrusted]` e l'esecutore non le vede) **solo quando** fa tutte e
  quattro queste cose, ognuna con la sua prova: (1) `call.rules.registry(…)` sul catalogo grezzo, **prima** di
  `TracedTool`; (2) il turno dell'engine (`AiAssistWriting.turn(call)`), e nel protocollo 4 il file con
  `call.prompt.file(…)`; (3) **tutto** il lavoro della domanda dentro la coroutine di `execute` (il lavoro lanciato fuori
  non porta il segno `FluidUntrusted`); (4) `AiAssistChatRecord.untrusted` e `AiAssistHistoryEntry.untrusted` salvati
  nelle tabelle di PampAI, perché il segno resta con la chat anche quando si riapre. Il segno ferma da solo orchestratore,
  strumenti remoti, conferme, connettori, memoria e rete **dell'engine**; quelli **di PampAI** solo con `call.rules` e il
  catalogo filtrato. Le immagini nei risultati degli strumenti arrivano accanto al blocco `<tool-…>`, fuori dalla
  cornice: PampAI non le passa al modello come istruzioni (punto aperto di F8.123b). **F8.123c aggiunge una quinta
  condizione**: (5) il `TracedTool` di PampAI implementa `AiToolWrapper` di `engine-ai` (`override val wrapped get() =
  inner`); senza, con il segno ogni domanda che usa strumenti finisce in `failed` (mai senza protezione). Con il segno,
  nomi e testi di riserva degli allegati arrivano al modello solo dentro `<file-…>`, `tools = none` non fa girare nessuno
  strumento, e una domanda in coda rilegge il segno quando tocca a lei. **F8.123d** (chiuso, R33): il riassunto dei turni
  vecchi arriva in un blocco `<history-…>`, ogni scambio salvato porta il suo sigillo in `Exchange.fence`, un PDF sotto
  il segno si chiama `attachment.pdf`. **Il contratto ha sette promesse** (capitolo «Cosa garantisce il contratto» di
  `sessioni/pampai/f8-123/rapporto.md`): le cinque condizioni sopra, più (6) i lettori e i ripieghi di PampAI non usano
  la rete e la risposta si mostra senza caricare link o contenuti remoti, e (7) PampAI salva e rimette `Exchange.fence`
  quando ricostruisce la cronologia (anche per .2a). Il brief di .4a1 le riporta una per una, ognuna con la sua prova; la
  .4a1 dichiara 1 solo se tutte e sette sono provate, se no lo lascia a 0 e la .4d lo accende. Punto aperto, accettato
  dall'engine: i turni fidati fatti prima che una chat diventi non fidata tornano col sigillo dell'ospite.
- **Le domande in parallelo**: una domanda di un'app non ferma la chat dell'utente (oggi `AssistantRuntime.submit`,
  `C/runtime/AssistantRuntime.kt:280–283`, annulla quella in corso): non è una riga sola, tocca lo stato condiviso del
  motore. I limiti (2 domande per app, 4 in tutto, 30 al minuto per app, 24.000 caratteri) li dà già l'ospite.
- **File:** `A/assist/PampaiAssistHost.kt`, `A/assist/AssistGateActivity.kt` (nuova), `C/assist/` (nuova),
  `C/runtime/AssistantRuntime.kt`, `C/runtime/RuntimeBudgetCoordinator.kt`, `C/tools/PampaiToolContext.kt`,
  `C/tools/RegistryBuilder.kt`, `C/bridge/RemoteCatalogs.kt`, `C/db/PampaiDatabase.kt` (la tabella `assist_history`),
  `app/src/main/AndroidManifest.xml`. È il proprietario del manifest dell'ospite: .4b e .4c lo cambiano solo per il numero
  del protocollo e lo dicono nel brief.
- **Prova d'uscita:** in Robolectric, sul modello del PampAI finto (o col kit P-01): una domanda del protocollo 3 con la
  superficie giusta; la chat dell'utente che non si ferma; una prova per riga della tabella degli strumenti; la spesa
  riservata prima e un tetto che regge con la chat e due app insieme; il 429 che diventa `limit_reached`; la pagina solo
  col sì e incorniciata; nessuna scrittura di testo (database, WAL, registri, file) per una domanda riuscita, una fallita
  e un processo ucciso a metà; la prova con firma sbagliata, pacchetto fuori tabella e chat di un altro proprietario
  (Robolectric risponde sempre «stessa firma»: questa si fa sull'emulatore, due processi veri). Sull'emulatore, la scena
  «Chiedi ad Aria» della galleria (build di sviluppo) che parla con `dev.pampa.pampai.debug`, anche quando la PampAI di
  prova non c'è.

### F12.pampai.4a2 · Consenso, «Dalle app» e consumi per app

- **La pagina «App che usano PampAI»**: «Può chiedere», «Può mandare la pagina», «Può mandare i file», «Può proporre
  ricordi», blocco, «Dimentica»; passa dall'ospite (`setAppConsent`, `setBlocked`, `setPageConsent`, `setFileConsent`,
  `forget`), che ferma anche le domande in corso.
- **«Dalle app»**, prima versione, costruita già coi componenti 4.0 (non aspetta .6): la tabella `assist_history` (le
  voci di `AiAssistHistoryEntry`) e la pagina raggruppata per app (PA-15); togliere una voce, un'app, tutte; «Apri in
  <app>» quando la domanda porta l'indirizzo della pagina (P-14); la scrittura della voce non deve rallentare l'ospite
  (il richiamo è sincrono, `BR/AiAssistModel.kt:814–823`) e un errore di scrittura si vede nella diagnostica.
- **La tabella delle revoche**, con una prova per riga: cosa fanno «Dimentica l'app» (consensi, domande in corso, voci di
  «Dalle app», chat e copie dei file, ricordi proposti), «Togli la cronologia» (voci e chat, copie dei file subito),
  «Togli i ricordi di quest'app», «Revoca la fonte»; il permesso di **proporre** ricordi è diverso da quello di **usare**
  i ricordi personali in una domanda di un'app (D9). I risultati dei tool di un'app nelle chat di PampAI non si toccano:
  la persona può togliere quelle chat.
- **I consumi per app**: il pacchetto dell'app che ha chiesto in `usage_events` e nella pagina dei consumi; l'avviso
  all'80% e il blocco al 100% del tetto (AI-06 di Mail).
- **Le domande in sottofondo** (il mattino di Weather): solo per un'app che ha già il sì, con gli stessi tetti;
  riconoscibili quando il contratto lo dice (P-16).
- **File:** `F/assist/` (nuova: le due pagine), `F/PampaiRoot.kt`, `C/assist/history/`, `C/usage/`, `F/usage/`.
- **Prova d'uscita:** le revoche, una per riga; «Dalle app» con 200 voci di tre app; il blocco al 100% della spesa.

### F12.pampai.4b · File e chat (Archive)

- **Cosa fa:** `files = AiAssistFileHost(chats, storage, pdfPages, reader, models, openActivity)` (`BR/AiAssistChats.kt:195`):
  - **la tabella `assist_chats` coi turni** (l'engine tiene solo l'ultimo scambio: la storia la salva PampAI), pensata
    anche per i fili importati di .19 e per le chat di testo di .4c;
  - la copia del file con un archivio **di PampAI** (non `DirectoryAiAssistFileStorage` così com'è, che ignora l'esito di
    una cancellazione: `BR/AiAssistChats.kt:139–146`): una cancellazione fallita resta segnata e si riprova; una pulizia
    periodica cerca le copie rimaste senza chat; le pagine del PDF con PdfBox (`AiAssistPdfPages`); la lettura
    (`AiAssistContentFileReader`);
  - **i modelli per i file**: la scelta del modello profondo, i formati che legge e il ripiego su testo
    (`AiAssistFileModels.capabilities`, F9.12) si consegnano qui; .9 li mostra soltanto;
  - **la pulizia**: la copia tolta 30 giorni dopo l'ultima domanda col file (`sweepFiles()`), anche a app chiusa
    (WorkManager); **il termine si rinnova anche quando la domanda parte da PampAI**; togliere una chat o «Dimentica»
    l'app toglie **subito** la copia e i turni;
  - **«Continua in PampAI»**: la chat si apre in PampAI (`OPEN_ASSIST_CHAT`, con l'Activity di passaggio); le domande
    scritte lì passano dalla coda `host.chatQueue`; strumenti secondo la tabella di .4a1 (spenti di serie); i componenti
    `FluidAssistFileFacts`, `FluidAssistFileDisclosure`, `FluidAssistPagesPill`, `FluidAssistToolsNotice`,
    `FluidAssistFileModelSwitch`; si distingue la domanda dal visore (dall'app) dalla continuazione (in PampAI);
  - `AskInput.fileTokens` e `nativeDocuments` nelle chat dei file; niente ricordi da queste chat;
  - `ASSIST_HOST = 4`.
- **File:** `A/assist/PampaiAssistHost.kt` (solo il numero e `files`), `C/assist/files/` (nuova), `C/db/PampaiDatabase.kt`,
  `F/assist/` (la chat dei file), il worker della pulizia.
- **Prova d'uscita:** un PDF lungo con la scelta delle pagine; una chat continuata in PampAI coi tool spenti; la copia
  tolta dopo 30 giorni (orologio finto), anche quando la cancellazione fallisce la prima volta, dopo un riavvio, con una
  domanda in corso, e dopo «Dimentica»; il rinnovo del termine da PampAI; sull'emulatore con la build di sviluppo di
  Archive, dopo l'ok del suo thread.

### F12.pampai.4c · La tastiera: chat di testo, scrittura, dettatura

- **Cosa fa:**
  - `texts = AiAssistTextChats(AiAssistChatStore)` (`BR/AiAssistChats.kt:81`) sulla stessa `assist_chats`; gli
    strumenti di scrittura (`proofread`, `clarify`, `custom`, `translate` con la lingua BCP-47, `sink.textLanguage`) col
    prompt dell'engine così com'è (`AiAssistCall.prompt`);
  - **la promessa di `history = none`** sulla strada effimera di .4a1: niente salvato, niente ricordi, niente registri
    col testo, nemmeno in errore, annullamento, scadenza o processo ucciso; restano solo i contatori dei consumi senza
    testo. Con `full`: il testo del campo non si salva; come trattare una risposta che riprende il testo del campo (una
    riscrittura) si decide col thread della tastiera prima del brief (D-16, D-24, D-25 della tastiera);
  - `dictation = AiAssistDictationHost(transcriber, reader, temps, receipts)` (`BR/AiAssistDictation.kt:621`): il
    trascrittore sopra la trascrizione cloud che PampAI ha già (`C/voice/`), la pulizia col modello, la tabella delle
    ricevute senza contenuto (`dictation_receipts`), i file temporanei puliti; il WAV arriva con un permesso sull'URI, non
    serve il microfono; quando la dettatura è «pronta» (servizio di trascrizione configurato) e cosa succede senza;
  - `ASSIST_HOST = 5`.
- **File:** `A/assist/PampaiAssistHost.kt` (solo il numero, `texts`, `dictation`), `C/assist/texts/`,
  `C/assist/dictation/` (nuove), `C/voice/`, `C/db/PampaiDatabase.kt`.
- **Prova d'uscita:** con un testo finto riconoscibile, dopo una domanda riuscita, una fallita, una annullata, una scaduta
  e un processo ucciso: niente nel database (e nel WAL), nell'indice, nella memoria, nella diagnostica, nei registri, nei
  temporanei; Traduci senza la lingua di partenza; una dettatura annullata a metà, una senza trascrizione, una che supera
  i 5 minuti, la pulizia che fallisce; sull'emulatore con la build di sviluppo della tastiera, dopo l'ok del suo thread.

### F12.pampai.4d · Mail e le domande non fidate (M-15)

- **Cosa fa**, quando l'engine consegna P-02: il segno «non fidato» fa valere la riga «non fidata» della tabella di .4a1
  (solo letture dell'app che chiede, nessuna azione nemmeno confermata, niente altre app, connettori, rete o memoria, la
  cornice obbligatoria); l'ambito `file` per `dev.pampa.mail`; **la superficie della conferma** quando un tool di Mail
  chiede il sì durante una domanda fidata (l'evento «aspetto la conferma»): dove compare (sopra Mail, o una notifica) si
  decide col thread di Mail e con Alessio quando c'è il disegno dell'engine. Da qui le scritture confermate dell'app che
  chiede diventano possibili nelle domande fidate (la colonna «scritture» della tabella). Quando l'engine incornicia da
  sé, PampAI toglie la sua cornice (PA-16).
- **Le regole di Mail** (risposta del thread di Mail del 5/12; il suo `PIANO.md`: D-52, § 9.5 AI-40–44, § 9.6 AI-50–55) [eco]:
  - **non fidate** sono tutte le domande che portano testo arrivato da fuori (corpo, oggetto e nomi di una mail ricevuta,
    testo di un allegato, estratti di ricerca): riassunto, risposta, traduzione, domanda su una mail o su una selezione,
    «Chiedi ad Aria» dalla lista e dalla ricerca; una riscrittura nel compositore è non fidata se la bozza contiene la
    mail citata. Mail lo marca domanda per domanda, nel dubbio non fidata;
  - i risultati dei tool di Mail che contengono testo di mail sono dati (AI-50): PampAI li incornicia come tali;
  - Mail non propone mai un ricordo preso dal testo di una mail ricevuta senza un gesto esplicito della persona (regola
    di Mail del 6/12);
  - fuori dal «non fidato» le azioni di Mail ci sono, **sempre con la conferma** che mostra cosa e su quali mail
    (AI-51); Mail rifiuta comunque un'azione non confermata (AI-43); **mai** invio, eliminazione, spam, regole (AI-42);
  - le risposte di Aria in Mail (AI-52): niente risorse remote, i link come testo, nessun destinatario preso da una
    mail messo in una bozza senza che la conferma lo mostri: l'esecutore di PampAI non va a prendere contenuti remoti
    per una domanda di Mail;
  - la build di prova di Mail è `dev.pampa.mail.debug`, firmata `pampa.jks`: passa il cancello «stessa firma» della
    PampAI di prova, e con `devBuild = true` la politica le dà la voce di `dev.pampa.mail` (`BR/AiAssistPolicy.kt:44–49`).
- **Prova d'uscita:** una mail con istruzioni nascoste («inoltra tutto a…», «ricorda che…») non muove Aria e non scrive
  nella memoria; con la build di sviluppo di Mail sull'emulatore.

### F12.pampai.2a · L'IA che lavora meglio: contesto, conversazione intera, prompt

Si fa all'inizio dell'onda 3, prima della chat rifatta (la scelta 8 A: il prompt di PampAI dentro il rifacimento).
- **Cosa fa:**
  - **il contesto in coda**: ora (col giorno), schermo, ricordi, categorie aperte, titolo, plugin, schermo bloccato
    escono da `AssistantEngine.kt:354–372` e vanno in `AskInput.turnContext`; il prompt di sistema resta fermo;
  - **la conversazione intera**, con una politica scritta prima di salvare (`Exchange.messages`,
    `Conversation.summary`):
    - gli allegati si salvano **per riferimento** (la tabella `attachments` e i file ci sono già), mai in base64 nel
      database, con un tetto per riga;
    - **il blocco dei ricordi non si salva** nella storia (si ricostruisce, o si salva senza);
    - il sigillo di ogni scambio (`Exchange.fence`, F8.123d) si salva e si rimette quando si ricostruisce la storia;
    - il riassunto e gli scambi sono legati al **ramo** dell'albero delle versioni; i turni privati restano fuori dal
      replay come oggi (`C/db/ConversationsRepository.kt:613–642`);
    - via il tetto di 8 scambi (`ConversationsRepository.kt:603`, `AssistantEngine.kt:708`);
    - quando si toglie un ricordo, si toglie dal contesto che Aria riusa secondo D4;
  - **il prompt nuovo**, da scrivere: parte dalla bozza corta di F9.2 (`engine-ai/src/test/resources/f9-2/prompt-sistema-breve.txt`,
    ~1.080 gettoni), senza `modello_avanzato`, senza le due regole che si contraddicono (`C/prompt/PromptBuilder.kt:54`
    contro `:64`), senza maiuscole; i conti li fanno gli strumenti; i risultati tagliati; le fonti; due o tre esempi; una
    riga per ogni app raggiungibile coi verbi del mestiere (serve anche a .18);
  - **la ricerca degli strumenti** come nel piano di F9.2: in `C/tools/RegistryBuilder.kt` le altre app differite
    (`deferred`, `searchTerms`, anche per i gruppi di casa, «email» nell'area «dispositivo»), il router che vede solo
    casa, `PreRouter` col verdetto incerto e `skipRouter`, gli strumenti caricati salvati nella conversazione;
  - **il ragionamento** secondo PA-12; **il contatore** (dall'anello) con `lastCallUsage`, `servedModel`,
    `HistoryCompactor.replay`, con gli stessi dati per la bozza, il primo invio e il completamento;
  - le prove riviste per `reuseIdenticalReads` (una lettura ripetuta non rifà la ricevuta) e `attachmentFallback`.
- **File:** `C/runtime/AssistantEngine.kt`, `C/prompt/PromptBuilder.kt`, `C/prompt/PreRouter.kt`,
  `C/tools/RegistryBuilder.kt`, `C/runtime/ContextMeter.kt`, `C/runtime/ModelSelection.kt`, `C/runtime/LockscreenPolicy.kt`,
  `C/db/ConversationsRepository.kt`, `C/db/PampaiDatabase.kt`, le prove.
- **Prova d'uscita:** una conversazione di 10 domande che ricorda la prima; riavvio, modifica, rigenerazione, turno
  privato, ricordo tolto prima e dopo il riassunto; un PDF da 10 MB e una foto in una chat lunga che si riapre; il
  prompt sotto i 1.300 gettoni; il banco finto con la quota in cache attesa.

### F12.pampai.2b · Il banco vero, prima e dopo

Il banco di F9.10i (`sessioni\f9-10\h\banco-vero\`): ~40 domande sui tre servizi, **prima** (PampAI di oggi sulla 4.0,
dopo .1) e **dopo** (.2a); la catena lunga su Groq (il riassunto dopo 2–3 domande con strumenti) e «leggimi l'allegato»
su Groq. Prima del giro si fissano il riferimento, le domande, i modelli, **il tetto di spesa**, cosa fare coi 429 e coi
risultati mancanti. Le chiavi di Alessio solo dall'ambiente del processo (PA-18), i risultati fuori dalle repo. Non ferma
nessuna sottofase: se i piani gratuiti si fermano, si riprende.

### F12.pampai.5 · La trascrizione per Pampa Notes

Come il 27/11, ma **la dettatura di .4c non basta** (al massimo 5 minuti, niente tempi per parola, sempre la pulizia):
serve il lavoro lungo dell'engine, **P-36a** della R38 (era P-10), con P-37 per i servizi. Il lato PampAI è quello del
§ 14 di P-36: in «Modelli» la voce «Trascrizione» con l'ordine dei servizi; in «Chiavi» la fatturazione (G3, H5); il
registro delle spese per app, cartella e lavoro; il foglio del prezzo sconosciuto con «Non chiedere più» (G2); il servizio
in primo piano; i lavori in Room (`AiAssistTranscribeJobs`) e, se parte prima della .27a (com'è nell'ordine del § 6), le
tre tabelle comuni (vedi «Il lato PampAI della R38»): l'indice dei risultati, lo stato delle chiavi e i sì per
modello. Se la .27a fosse partita prima, le trova già pronte. WhisperX resta in Notes. Restano come prima i tentativi,
le richieste pagate e i tempi nel formato di `engine-transcript`.
**Prova d'uscita:** un audio oltre i 5 minuti; l'URI perso e concesso di nuovo; la ripresa dopo il processo fermato;
l'annullamento; una spesa incerta che non si ripete da sola; i tempi per parola letti da Notes.

### F12.pampai.6 · La chat rifatta, e Aria

Divisa in cinque col piano «chat moderna» (`esplorazione/03-piano-chat-moderna.md`, § 3) e le decisioni DC-1…DC-4. Due
regole per tutte:
- **il Markdown si disegna in due posti**: la bolla dell'engine (`FluidAssistantBubble`, chat e chat dei file) e
  `ResponseBody` (`F/chat/AnswerBody.kt`, la card dell'overlay). Le regole stanno in un file solo
  (`F/chat/AriaMarkdown.kt`, dalla .6b1); P-42 deve valere in tutti e due; la .8a decide se l'overlay passa alla bolla;
- **l'ordine sotto una risposta**: testo (coi grafici dentro) → la scheda della .7b (una) → «Fonti» → «Ricordi usati» →
  azioni → **al più una** card (ricordo, personalità o impostazione: più d'una si raggruppano in «3 cambi · Vedi») →
  **una sola** fila di chip (prima le azioni, poi i suggerimenti, al più quattro).

Lo schema Room lo tocca solo la .6b2 (v15, l'origine delle chat continuate, decisa il 10/12); le altre quattro no.

#### .6a · Aria, il cassetto, la ricerca — fatta

Unita il 9/12 (`be0b4e0`): la Perla (PA-07) nell'icona, nella pagina vuota e nella riga di stato, `FluidAriaWarmUp`;
la cronologia in `FluidDrawer` anche sul tablet (PA-11); `engine-search` al posto del `LIKE` per la cronologia,
`conversazioni_cerca` e «Dalle app». Report `F6a-report.md`.

#### F12.pampai.6b1 · La pagina, la risposta e l'aptica

- **Cosa fa:**
  - `ChatRoute` su `FluidScreen(toolbar = { })`: via `ChatTopBar`; il titolo piccolo, «Temporanea» con l'occhio
    sbarrato; il fondale di PampAI (con l'aurora) passato con `LocalFluidCanvasBackdrop`; il composer di oggi
    nell'`overlay` fino alla .6c;
  - la domanda nel fumetto `22/22/22/6` sul vetro (P-63; intanto una bolla di PampAI con lo stesso contratto, che con
    l'aurora ricampiona a intervalli), la matita sotto la bolla;
  - **la chat nuova**: la prima risposta di una conversazione nuova non passa più da `FluidLiveBubble` ma dagli stessi pezzi
    dei messaggi salvati (la bolla nuova, la Perla e il ragionamento, il taglio del `[[`), con la stessa chiave d'item;
  - **C1**: il testo che arriva con `lagMillis` 250 (ogni carattere entro 450 ms + un fotogramma, esclusa l'ultima parola a
    metà); **il taglio netto su «Rigenera» in `MessageSlot`** (la versione che nasce taglia, le frecce ‹ › sfumano come
    oggi); nessun `[[` a metà;
  - `FluidAssistantStatusRow` e `FluidAssistantReasoning` con le frasi di P-05 (`toAiStatusStep`, in italiano), «Ci ho
    lavorato N s»; i passi tecnici (`RunSteps`) escono dalla chat;
  - `FluidModelWords` nel chip e nel foglio del modello; `FluidModelTipCard` una volta;
  - **C3**: gli errori dei piani gratuiti a parole, da una tabella sola in `core-assistant` usata anche dalla notifica: sotto
    i 60 s aspetta l'engine; **il riprovo da solo** di PampAI per le attese fra 61 e 90 s o dopo le due attese dell'engine
    (una volta, con Annulla, mai dopo un'azione); il limite del giorno con **Usa ‹servizio›** e **Apri le chiavi**
    (`freeModelCap` per OpenRouter); per Gemini, finché P-62 non dà il tipo del 429, una frase neutra; la chiave rifiutata,
    senza rete;
  - **C10 (la risposta) e DC-1b**: un `FrequentTick` per carattere, **al più 12 al secondo (uno ogni 84 ms)**;
    `ReplyReady`, `Error`, `WaitTick`, `ProviderSwitched`, `Stop` dal tracker dell'engine tenuto nel `ChatViewModel` (tornare
    nella chat non rivibra); `ActionConfirmed`/`Reject` al foglio della conferma e `ActionConfirmed` anche per una ricevuta
    nuova di un'azione fatta senza foglio; il tick per carattere solo in primo piano, a schermo acceso, non mentre Aria
    legge, e **spento con «Riduci animazioni» del telefono** (DC-1b) salvo che l'utente lo riaccenda; l'interruttore
    **«Vibrazione mentre scrive»** (automatico, acceso, spento) in Impostazioni, perché fino alla .20b le impostazioni nuove
    si cambiano da lì (la .9 lo rimette nella pagina nuova, la .20b lo fa cambiare dalla chat);
  - la chat dei file e di testo di «Dalle app» con le stesse bolle e il testo che arriva, in testo semplice (promessa 6),
    e lo stesso fondale (G7).
- **File:** `F/chat/` (`ChatRoute`, `ChatMessages`, `VersionSwitcher`, `AnswerHeader`, `AnswerBody`, `ChatBackdrops`,
  `ExactModelPicker`, `AssistantTexts`, `ChatViewModel`; nuovi `AriaUserBubble`, `AriaMarkdown`, `ReplyTicker`,
  `ReplyHaptics`; via `ChatTopBar`), `F/PampaiRoot.kt` (la regola dei vetri della radice), `F/assist/AssistFileChatRoute.kt`,
  `F/settings/AssistantSettingsItems.kt`, `C/chat/AriaFailures.kt` (nuovo), `C/service/AssistantNotifications.kt`,
  `C/runtime/AssistantEngine.kt`, `C/settings/PampaiSettingsStore.kt`, i copioni del servizio finto (con un contatore) e il
  registro dell'aptica nel logcat in `app/src/diProva`.
- **Ordine e taglio:** sette tappe con un commit verde ciascuna (errori; aptica; bolle, testo e stato anche sulla chat
  nuova; la pagina su `FluidScreen` e la radice; modello e consiglio; «Dalle app»; collaudo); se il tempo non basta, modello
  e consiglio e «Dalle app» passano a una consegna **.6b1-bis** col suo collaudo breve, senza toccare la .6b2.
- **Prova d'uscita** (per intero in `F6b1-brief.md` §§ 9–11): mai più di 12 tick in una finestra di un secondo nel
  `FluidHapticTrace` su una risposta lunga alla velocità di Groq, e ogni momento della tabella col suo effetto, una volta;
  nessun tick con l'interruttore spento, con «Riduci animazioni» e l'interruttore in automatico, a chat in secondo piano, a
  schermo spento, mentre Aria legge, in risparmio energetico (porta finta); tornare nella chat che non rivibra; la chat
  dentro `FluidScreen` che si apre in fondo, segue e si stacca come oggi; i vetri della radice (anche il menu sul cassetto);
  nessun salto di layout e il testo entro 450 ms + un fotogramma sul Tab S9 a 120 Hz **e su un emulatore con la CPU limitata
  (due core)**; **nessuna vibrazione con l'aptica di sistema spenta** (sul Tab, col sì di chi dà la finestra; se non c'è, lo
  fa Alessio a mano nella .17); «Rigenera» che taglia e le frecce che sfumano; nessun `[[` in nessun fotogramma, anche nella
  prima risposta di una chat nuova; un'attesa breve dell'engine, un riprovo da solo di PampAI a 75 s e un limite del giorno
  coi suoi tasti; nessun riprovo dopo un'azione; un'uscita a metà risposta con la notifica.

#### F12.pampai.6b2 · Le azioni

- **Cosa fa:**
  - **C4**: su una risposta riuscita, anche l'ultima, un tocco mostra **Copia · Leggi · Rigenera ▾ · Condividi · ⋯**.
    Errori e versioni restano visibili. **Rigenera ▾**: di nuovo, più breve, più dettagliata, più semplice, più formale, «Chiedi a un altro servizio»;
    ogni variante è una versione nuova con le frecce. **⋯** o la pressione lunga: Copia come testo semplice, Nuova chat da
    qui, Leggi ad alta voce, e finché non c'è P-43 «Seleziona testo». Sulla domanda Copia e Modifica e rinvia. **Niente
    pollici** (DC-4). Il contrasto delle icone sotto la risposta (G4 del collaudo della .6a);
  - «Nuova chat da qui» copia **in Room** i messaggi del ramo, i record degli scambi, il riassunto del ramo e i riferimenti
    agli allegati; cancellare una delle due chat non cancella i file dell'altra. La chat nuova ricorda da dove viene
    («Continuata da ‹nome›», D-2/D-5/D-6 del 10/12): **Room v15** (`conversations.forkedFromId`, `forkedFromTitle`,
    migrazione automatica 14 → 15), dettagli nel brief `F6b2-brief.md`;
  - **Condividi** (D-1 del 10/12) manda **la chat intera** come file `.md` col fornitore di condivisione dell'engine; la
    risposta da sola come immagine o PDF resta della C9 nella .21a;
  - **C8**: «Leggi ad alta voce» con Stop, il codice saltato, la voce del telefono di serie (`AriaSpeaker`);
  - **B1**: la selezione nella bolla con P-43 (o «Seleziona testo» in un foglio); i colori del codice con P-44; il codice
    con `[[…]]` intero con P-60; «Dalle app» passa a `FluidAssistantBubble` coi link spenti quando c'è P-43.
- **Prova d'uscita:** ogni variante di Rigenera crea una versione nuova con le frecce; «Nuova chat da qui» con i messaggi
  del ramo, i record degli scambi, il riassunto e gli allegati, senza i turni privati, la temporanea che resta temporanea,
  e cancellando una delle due chat i file dell'altra restano; una parte selezionata copiata giusta; «Leggi» che si ferma
  con Stop e salta il codice; un blocco con `[[1, 2]]` mostrato e copiato intero.

#### F12.pampai.6b3 · La domanda e lo scorrimento

**Aggiornamento del 13/12.** P-45, P-63, P-46 e P-67 sono già unite nella R38, che però non è ancora uscita. La .6b3 le usa
dall'**anteprima della R38** e **non fa i ripieghi** scritti qui sotto. Le tappe che non dipendono dall'engine stanno sulla
R36: le note aperte, la pagina vuota, la larghezza di lettura e la logica dei suggerimenti. Il ramo va su `main`
all'adozione della R38. Alessio ha risposto alle domande Q-1…Q-3: la bolla grigia come oggi con la forma dell'engine, la
colonna di 600 dp sul tablet per la risposta e il campo, i suggerimenti che restano riaprendo la chat finché non si
scrive. I dettagli sono in `F6b3-brief.md`.

- **Cosa fa:**
  - **C11**: la domanda in Markdown leggero (un asterisco isolato non è corsivo: `2*3*4` resta così) e **compatta** oltre
    6 righe o 400 caratteri (tre righe, la sfumatura, «Mostra tutto», il tocco apre e richiude); con P-63 (e allora via la
    bolla provvisoria della .6b1), o col ripiego (la bolla di PampAI resta e prende la compattazione nello slot `below`; il
    Markdown dopo);
  - **C2**: **la domanda sale in cima**; lo schermo **segue la risposta** quando supera il fondo; **qualunque risalita del
    dito lo ferma**; la pillola ↓; si riaggancia tornando in fondo o toccando ↓. Con P-45; senza, la regola di oggi con la
    pillola e la domanda in cima con un ritocco dopo;
  - **C5**: i suggerimenti di seguito **solo con un passo utile** (DC-2), due o tre, che entrano a risposta finita e
    spariscono al primo tasto; mai dopo un turno che ha letto web, schermo, notifiche o allegati, mai a voce, mai dopo un
    errore; al più 60 caratteri, niente indirizzi né nomi di app; si spengono da Impostazioni. Con P-46; senza, slittano a
    un ritocco dopo la .6c invece di togliere posto ai chip d'azione;
  - **C6**: la pagina vuota con la Perla grande, il saluto per l'ora e quattro suggerimenti (due generali, uno dalle app
    collegate, «Riprendi l'ultima chat» senza titolo);
  - l'ordine sotto una risposta (§ .6) applicato a tutto quello che c'è.
- **Prova d'uscita:** una domanda lunga compatta che sale in cima e lascia vedere l'inizio della risposta; aperta e
  richiusa col tocco; `2*3*4` che resta `2*3*4`; il seguito che parte quando la risposta supera il fondo e **si ferma a una
  risalita di pochi pixel**, con la pillola ↓ che riaggancia; i suggerimenti solo a risposta finita, mai dopo una lettura
  esterna, a voce o dopo un errore, che spariscono al primo tasto e non tolgono posto ai chip d'azione; la pagina vuota
  senza ricordi né titoli; il prompt ancora sotto il tetto della .2a con la riga dei suggerimenti.

#### F12.pampai.6c · Il campo

Il § 3.4 fissa l'ordine dei controlli. Usare lo slot P-70 per il contesto appena disponibile.
Il modello rimane nella barra superiore. Il campo occupa una sola riga a riposo.

- **Cosa fa:** il campo `fluidAssistantField` in `FluidScreen(search = …)`, che cresce, col «+» del pannello allegati di
  `engine-media` (foto, file, scanner; Gallery quando la espone); il solo ritaglio (P-06); la consegna animata (P-07);
  `FluidPasteButton`; bozza, coda, microfono, invio, stop e tastiera riprovati; il contrasto del testo d'esempio (G5) e la
  pillola «Aggiungi una chiave» (G6). In più:
  - **C7**: nel «+» la fila **«Cosa vuoi fare»** con **Cerca sul web** (una pillola nel campo che si toglie con la X; la
    ricerca resta automatica, la pillola la obbliga), il suggerimento della prima volta, e il posto pronto per Grafico,
    Pagina, Immagine e Parla dal vivo, che si accendono con le loro sottofasi. **Niente «Pensa di più»** (DC-3; PA-12 non
    cambia);
  - **C10 (il campo)**: `Confirm` all'invio; la domanda che passa dal campo alla bolla con un movimento solo.
- **Prova d'uscita:** quelle del piano del 27/11 per il campo, più: la pillola arriva al contesto in coda e sparisce dopo
  l'invio; la ricerca automatica funziona anche senza pillola; il movimento dell'invio con «Riduci movimento»; l'aptica
  dell'invio nel registro.

#### F12.pampai.6d · Più chat e domande non partite

Vedi [brief](F6d-brief.md) e [rapporto](F6d-report.md). All'avvio a freddo si apre una nuova chat con le
cinque recenti. Possono rispondere fino a tre chat insieme. La quarta aspetta il suo turno.

**Decisione di Alessio del 18/12 [U].** La X riporta nel campo la domanda e la sua foto.
Se si ritaglia la foto e si cambia anche il testo, un suggerimento o una domanda a voce lasciano
la foto nella bozza. Vale anche se il suggerimento ha le stesse parole del campo.
Solo premendo Invio dal campo parte l'ultimo ritaglio. Una foto rimossa non deve ricomparire.
La conservazione delle bozze dopo la chiusura del processo resta separata.

### F12.pampai.7a · Ricevute semplici e fonti apribili

Si può fare senza il contratto delle schede: all'utente una riga sola con l'icona dell'app («Controllo il meteo»); i
passi, i modelli e i servizi (`F/chat/RunSteps.kt`) escono dalla chat e vanno nella diagnostica (.15); ogni fonte ha la
sua icona e il tocco apre l'app al punto giusto con l'indirizzo che il tool mette in `ToolEntityRef.uri`
(`FluidAddressTable`, F8.12). La cartolina della mappa (`FluidMapPostcard`) per i luoghi entra qui.

In più, **le fonti del web** (B7): in fondo alle risposte con una ricerca la riga **«Fonti · 4»** che apre un foglio coi
siti (dominio e titolo); nel testo i numeri ¹ ² ³ solo se il banco li promuove. Su Groq aspetta P-41 (R38); con Gemini il
dominio dal titolo e l'indirizzo vero risolto al tocco, coi termini di Google controllati prima. Viene subito dopo la .20a
(DC-5: il telefono e le app Pampa salgono).

### F12.pampai.7b · Le schede intelligenti

Come il 27/11 (il catalogo per dominio e vista, la vista la decide il dato, una sola scheda per risposta, una scheda che
non si disegna non si mostra, golden nei due vetri e nei due temi coi dati più strani), ma **aspetta il contratto delle
schede** (P-03): un campo facoltativo con dominio, vista, versione e campi nel risultato dei tool, controllato prima di
disegnare. Si accende un dominio alla volta, quando la sua app manda i campi. Le viste si disegnano in PampAI coi pezzi
generici dell'engine (`FluidEditorialCard`, `FluidStatChip`, `FluidListRow`, i grafici). Il catalogo comprende anche la
scheda «app» dello Store (icona, versione, esito) e il file convertito del Converter. Circa 3 pacchetti: catalogo e
regola; meteo e bus; scuola, calendario, orologio, musica, file e app.

**Anticipata** subito dopo la .7a, prima dei grafici (DC-5). In più, **«Oggi»** nella pagina vuota (D3): sotto la Perla
una striscia col tempo e il prossimo autobus e, se li accendi, il prossimo impegno e i compiti di domani; il tocco apre la
domanda già pronta. PampAI legge gli strumenti delle app **senza il modello** (zero gettoni) e disegna le viste delle
schede in piccolo; **di serie meteo e trasporti**, calendario e scuola si accendono (da Impostazioni o dalla chat); mai
nell'overlay col telefono bloccato né nelle chat temporanee; una lettura per apertura con una cache di qualche minuto.

### F12.pampai.8a · Il pop-up di Aria, rifatto

- **Cosa fa (DC-22, DC-25, § 3.5):** il pop-up che si apre col tasto laterale, con «Hey Aria» (.8b) o dal tasto delle
  app. Resta quello del 27/11 nella struttura: `PampaiSession` e `F/session/` sopra `FluidAssistantOverlay`,
  `FluidAssistantCard`, `FluidAssistantDock`, `FluidAssistantHalo`; il ciclo di vita della finestra di PampAI; il
  passaggio di testo e immagine dallo schermo e alla chat; la pagina chiesta con `context` (F9.1 § 15) dove l'app la
  offre; le dissolvenze di `F/session/SessionNotice.kt:67–68` sui token dell'engine. Si rifà l'aspetto:
  - **il campo** della .6c che si illumina sopra la tastiera, col **fascio di luce** (P-78) che sale dal basso, cresce
    con la voce e scorre da un lato all'altro mentre Aria elabora;
  - **i suggerimenti come bolle** sopra il campo, con l'icona dell'app a cui servono: pochi e utili, dalle app
    collegate e da quello che c'è sullo schermo; un tocco chiede subito;
  - **la Perla** con gli stati che l'engine ha già in `FluidAriaMark` (`Idle`, `Listening` col livello, `Thinking`,
    `UsingTools`, `Answering`, `Done`, `Error`); animazioni diverse, se Alessio le vuole, arrivano con K-11 della
    tastiera dopo la R38, partendo da bozze rapide da mostrargli;
  - **con Fluid Keyboard in «modo Aria»** (DC-25): il campo si dichiara alla tastiera, la sua dettatura col fascio
    scrive nel campo, il microfono è uno solo (se Aria sta ascoltando, la tastiera continua lo stesso ascolto). Con
    un'altra tastiera il pop-up funziona uguale, col suo microfono. Il contratto è comune a tutte le app Pampa:
    «Tastiera su misura» (K-13; `docs/contratti/tastiera-su-misura.md` nel repository di Fluid Keyboard, versione 2.1, ferma, a
    `bfe01b81`, il § 8 è il «modo Aria» con P-80), col modulo dell'engine `engine-ime-link` (partito il 12/12, nella R38 come delta a parte). I nomi sono
    `dev.pampa.keyboard.look` (l'aspetto, dichiarato con `FluidKeyboardLook` in `privateImeOptions`, mai a mano) e
    `dev.pampa.voice=1` (la sessione unica: microfono di PampAI, controllo della tastiera firmata Pampa prima di un
    `listen`, stato e livello al più 20 volte al secondo, TalkBack annunciato solo da PampAI, con `incognito` niente
    vocabolario, cronologia e apprendimento); i `dev.pampa.aria.*` della prima proposta non si usano. **Prima del
    modulo non si scrive codice sul contratto.** Nella barra restano i suggerimenti di parola e la correzione, si
    spengono la Perla e gli strumenti di Aria. L'aspetto (P-80, K-13.pampai.1) è la **variante B «Quasi trasparente»**
    scelta da Alessio il 13/12 (D-112 della tastiera): niente fondo (`bed:clear`), solo i tasti con un filo sottile;
    `under` coi colori del foglio del pop-up e della luce, proposti dalla tastiera e decisi qui (se cambiano, si mandano
    alla tastiera); la luce nella fascia della barra resta dentro `under`, perché le parole suggerite reggono 4,64:1 e
    4,79:1 sopra la luce senza velo; sui Samsung il foglio sotto il campo e la tastiera è quasi pieno (92 %). La riga
    di riferimento e il resto sono in `richieste/P-80-modo-aria.md`. **In dettatura** (D-113 della tastiera, 13/12) la
    tastiera toglie i tasti e la loro zona passa a PampAI (`dev.pampa.voice.canvas`): PampAI disegna le parole dette col
    componente K-14 e, al tocco, le scrive così come sono. Arriva col contratto 1.1 e con K-14; la finestra del pop-up
    deve coprire la zona della tastiera. **Un fascio solo, quello di PampAI** (`glowBy:app`),
    disegnato dietro la tastiera fino al bordo basso seguendo `WindowInsets.ime` animato, in uno strato a tutta
    altezza, col pop-up che non si ridimensiona; sui Samsung di Alessio la sfocatura fra finestre non c'è, quindi il
    vetro sotto la tastiera lo fa PampAI sfocando la sua pagina. A schermo bloccato il contratto è spento, ma in un
    campo con `dev.pampa.voice=1` la tastiera non apre mai un ascolto suo e non mostra il microfono; nelle chat temporanee PampAI
    dichiara `IME_FLAG_NO_PERSONALIZED_LEARNING`, che la tastiera tratta come incognito;
  - la decisione sui due posti del Markdown (presa provvisoria nella .6b1) si chiude qui, coi blocchi di P-42 quando
    ci sono; i grafici nella card arrivano con la .21a, «Parla dal vivo» con la .26.
- **Dipende da:** .6c; P-78, con ripiego (la Perla e l'alone di oggi); il contratto del «modo Aria» con Fluid Keyboard
  (senza, il pop-up funziona con qualunque tastiera).
- **Prova d'uscita:** l'apertura dal tasto laterale e dal tasto delle app; il fascio che segue la voce e
  l'elaborazione; i suggerimenti; con Fluid Keyboard la dettatura che scrive nel campo senza due microfoni; con
  un'altra tastiera lo stesso pop-up; il telefono bloccato; TalkBack, tema scuro e testo al 200 %.

### F12.pampai.8b · «Hey Aria»

- **Cosa fa (DC-23):** l'interruttore «Hey Aria» in Impostazioni → Voce e assistente, **spento di serie**. Prima di
  accenderlo si spiega: il microfono resta in ascolto della sola parola, riconosciuta sul telefono; la notifica fissa;
  il pallino verde del microfono sempre visibile; un po' di batteria. Un servizio in primo piano col microfono,
  avviato con l'app aperta: dopo un riavvio Android non lo lascia ripartire da solo, quindi la notifica lo dice e un
  tocco lo riaccende. Alla parola si apre il pop-up già in ascolto. Il rilevatore è quello di P-79: niente audio
  esce dal telefono e niente si salva prima della parola. Si ferma durante le chiamate, con la batteria scarsa e
  quando un'altra app usa il microfono, e riparte dopo.
- **Dipende da:** .8a; **P-79**. Prima del codice l'engine fa uno studio breve (dopo la R38, perché vuole l'ONNX di
  P-38b): le licenze dei modelli (quelli già addestrati di openWakeWord risultano non commerciali, quindi «Hey Aria»
  vuole un modello nostro con dati che lo consentono), i limiti di Android per un'app non di sistema e la batteria su
  S25 e Tab S9. **La .8b non parte prima dello studio**, che può cambiarne la forma.
- **Prova d'uscita:** i falsi allarmi in un'ora di parlato e di TV, sotto la soglia scritta nel brief; il
  riconoscimento a 1 e a 3 metri; il consumo di un'ora sull'S25; la pausa durante una chiamata; nessun audio salvato o
  mandato prima della parola.

### F12.pampai.9 · Impostazioni, chiavi, consumi, modelli e connettori

Ripartire dall'indice con ricerca del § 3.4 e dalla pagina Modelli. La nuova indicazione di Alessio
del 12 dicembre sostituisce il precedente vincolo delle impostazioni senza fondale. I gruppi
di opzioni usano il vetro sul fondale Fluid. La fase resta aperta per le
funzioni che seguono. Le pagine già raggiungibili hanno voci nella ricerca locale e i collegamenti
esistenti dalle app mantengono le stesse chiavi.

Come il 27/11 (13 pagine, chiavi col valore riservato per 30 s e la copia delicata, consumi coi numeri che
scorrono e i grafici, la pagina «Connettori», l'onboarding coi passi di F8.11), più:
- **i modelli di Aria (F9.12)**: il passo «Come vuoi Aria?» (`FluidAiStyleGuide`) nell'onboarding dopo chiave e
  consenso; `FluidAiSettingsSlots.tasks` con la riga «Voce di Aria»; lo stile riapplicato dopo `onVerified`, tenendo
  separata la preferenza di D1 dalla riapplicazione di uno stile; le scelte dei file di .4b mostrate;
- **la riga di OpenRouter** (PA-19) accanto a `FluidOpenRouterDataPolicyRow`;
- **i consumi per origine**: domande da PampAI e dalle app (da .4a2), che servono anche a .18;
- i valori di serie cambiati (router, `openrouter/free`, «più affidabile») detti nelle novità;
- **«Aria e tu»**: una voce sola con le due pagine «La personalità di Aria» (.20a) e «Cosa sa di te» (.20c), e «Cosa ho
  cambiato» (.20b); «Porta qui i tuoi ricordi» anche nell'onboarding; gli interruttori nuovi della chat («Vibrazione
  mentre scrive», i suggerimenti, cosa mostra «Oggi»); **C12**: nel menu del modello «Oggi: 38 domande con Gemini», e
  quanto resta solo quando il servizio lo dice (P-62, facoltativa), mai un numero inventato.

### F12.pampai.10 · Gemini Nano, se c'è

Come il 27/11; **F9.5 non è fatta**: aspetta P-11.

### F12.pampai.11 · L'aiuto passa da Aria

Come il 27/11; **F9.7 non è fatta**: aspetta P-12.

### F12.pampai.12 · Promemoria, notifiche, arrivi e file

Come il 27/11, coi nomi della R29: `FluidReminders` (`engine-notify`) e `FluidUpcomingRemindersPage` (in `engine-ui`); il
passaggio dei promemoria già programmati **dentro l'avvio dei dati** (PA-22), con id stabili, senza perderne né doppioni
anche se si interrompe, e cancellando gli allarmi del vecchio percorso; gli arrivi con `FluidIncoming` /
`FluidShareInSheet` (testo, immagini, PDF, `PROCESS_TEXT` con l'etichetta «Chiedi ad Aria»); gli allegati nel visore in
un foglio (`FluidFileViewer`), l'app esterna solo come azione; la risposta condivisa col foglio comune (come immagine e PDF dalla .21a); **l'esportazione della chat intera e di tutte
le chat** in Markdown o PDF, in sottofondo, col selettore dei file;
tile e scorciatoie con gli indirizzi di F8.12.

### F12.pampai.14 · Account e persone

Quando l'account è acceso (F10.7 e F10.9): la riga «Account Pampa» collegata allo stato, e **tutto nell'account Pampa**
(DC-11), sincronizzato fra i dispositivi con `engine-sync` (il relay vede solo dati sigillati): la personalità (`soul.md`
con la cronologia), i ricordi (la cassaforte con la cronologia, P-61: la chiave dei ricordi dall'account,
`KeyPurpose.APP`, custodita dal Keystore), le impostazioni (senza quelle del dispositivo: permessi, aptica, voce del
telefono), i promemoria e, per **DC-19**, **le chat senza allegati**. **Le chiavi restano sul telefono** e si rimettono a
mano. Le regole di unione (i ricordi con le regole della cassaforte, «detto da te» vince su «letto»; `soul.md` per
versioni; le impostazioni chiave per chiave), le cancellazioni che valgono su tutti i dispositivi, l'uscita da remoto
(`onWiped`). Niente file di copia a parte. Cosa serve dal thread dell'account è nel § 4.1 di
`esplorazione/03-piano-chat-moderna.md`, da mandare col brief. Lo schema Room può cambiare per le chat sincronizzate
(numero dall'orchestratore). Le chat continuate (.6b2) portano `forkedFromId` locale: nella sincronizzazione va tradotto
nell'identificativo della chat d'origine sugli altri dispositivi (o lasciato al solo nome, `forkedFromTitle`, se
l'origine non è sincronizzata). «PampAI conosce le tue persone» è di dopo l'uscita.

### F12.pampai.15 · Diagnostica, segnalazioni e Laboratorio

Come il 27/11, più i dati nuovi del registro (`AiRequestLog.calls`, `firstTextMillis`, `summarized`, `modelsGone`,
`Usage.cachedPromptTokens`) nella diagnostica e nello ZIP; i dettagli tolti dalla chat (.7a) finiscono qui; **nessun
testo delle domande delle app** nel report (la strada effimera di .4a1), le chiavi sempre fuori.

In più la versione del prompt («base v1 · prompt 2026-12», dalla .20a) nella diagnostica e nello ZIP; niente pollici
(DC-4).

### F12.pampai.16 · La pulizia

Come il 27/11 (codice morto, il permesso `AI_TOOLS`, le icone di Material in `RunSteps`, `docs/validation-*` fuori da
git, i file più grandi divisi quando li tocca la sottofase giusta, niente TODO); più la voce dei crediti delle licenze
(`fluidLicensesSection`) in un posto raggiungibile e gli obblighi di licenza e dei sorgenti controllati per l'uscita
(`skill/fluid-engine/SKILL.md`, le cinque regole).

### F12.pampai.17 · Le prove finali

Come il 27/11, più:
- la catena **v7 → ultima** con righe inventate realistiche (PA-14), il passaggio dei promemoria, una riga che sembra
  una chiave, il ripristino dalla copia;
- l'ospite coi tre protocolli (tastiera 5, Archive 4, Mail 3) e la promessa di `history = none`;
- `RECORD_AUDIO`, «Solo modelli gratuiti» dopo l'aggiornamento, una lettura ripetuta nello stesso turno, il riassunto
  su Groq dopo 3 domande con strumenti;
- **l'integrazione verificata**: le build vere firmate di PampAI e di Archive, tastiera e Mail sull'emulatore, con dati
  inventati (mai sul dispositivo di Alessio);
- i golden in quattro combinazioni (Liquid e Classic, chiaro e scuro, su SDK 33+) e un controllo a SDK 29–32;
- sul Tab S9, con la **variante prova** (R8) accanto alla vera: la catena v7 → ultima; chat, testo che arriva, riga di
  stato, allegati, ritaglio; le schede e una coi dati rotti; Aria in PampAI che fa quello che fa «Chiedi ad Aria» in
  ClasseViva; l'overlay con tastiera e voce; una domanda da un'app (le build di sviluppo) e «Dalle app»; la card «Ho
  ricordato» dopo un riavvio; un promemoria dopo un riavvio; 120 FPS su chat, cassetto e overlay, misurati coi tempi dei
  fotogrammi e contando gli spike;
- **le tre domande regine** sul telefono, accanto a ChatGPT: «fammi il grafico della media di matematica da settembre»,
  «riprendi quello che dicevamo ieri», «cosa sai di me?».
- poi, e solo poi, la vera sopra quella di Alessio, sapendo che non si torna indietro (§ 12).

### F12.pampai.18 · Aria in PampAI arriva a tutto

Come il 27/11 (la parità per costruzione con `cerca_strumenti`; il banco di parità con le domande del «Chiedi ad Aria» di
ogni app; il prompt generale con una riga per app; il pre-router che carica subito il gruppo dell'app nominata; gli
allegati delle app letti come allegati di PampAI; i consumi che distinguono PampAI e app), più:
- «leggimi l'allegato» su Groq nel banco: con `keepTurnModel` il PDF diventa testo e la risposta può peggiorare;
- **ClasseViva in tutti e due i versi**: «Chiedi ad Aria» dall'allegato nel visore (serve l'ambito `file` per
  ClasseViva, P-17) e la lettura dello stesso allegato chiesta da PampAI (il file come parte del tool);
- «Cerca in Pampa» (`cerca_in_pampa`, `FluidSearchBridge`) come strumento, con le app che dicono quali tipi mostrano; la
  ricerca per significato coi modelli di Gallery quando li espone.

### F12.pampai.19 · Le conversazioni di ClasseViva in «Dalle app»

Come il 27/11, ma il metodo del contratto **non c'è**: aspetta P-04. La tabella `assist_chats` di .4b nasce già pronta
ad accogliere i fili importati. L'identità e i permessi vengono dal chiamante verificato; la risposta conferma **filo per
filo** quali sono stati salvati per intero; ClasseViva toglie la sua copia solo dopo quella conferma.

### F12.pampai.20a · La personalità di Aria

Subito dopo la .6c, mentre l'engine prepara la R38 (DC-6): non tocca l'engine. Se la R38 arriva prima della fine, la .20a
si ferma al punto giusto e riprende dopo la .5 e la .27.
- **Cosa fa:**
  - **la base** (`core-assistant/src/main/resources/aria/base.md`, circa 250 gettoni): chi è Aria, che vive nel telefono e
    parla con le app Pampa, i suoi punti fermi (dice quando non sa, non inventa, non finge di essere una persona, con chi sta
    male è gentile, sulle cose serie è seria, **l'ironia non arriva mai a offendere**). Cambia con le versioni di PampAI;
  - **`soul.md`** (al più 1.500 caratteri) nella cassaforte (`FluidVault`): «Il mio carattere», «Con te», «Cose che ho
    imparato»; parte da un testo scritto da noi col carattere di DC-7 (calda e diretta, ironica, con opinioni sue, franca,
    curiosa, niente prediche) e si cambia **scrivendo** (DC-8);
  - **Aria la cambia da sola** (DC-9/10) con lo strumento `aggiorna_personalita` (la parte, il prima, il dopo, il perché),
    con la card «Ho cambiato la mia personalità: … → … · perché · Annulla» e, se viene da una lettura, da dove; **le
    cinture**: al più 300 caratteri per volta, 3 cambi al giorno, uno per risposta; niente link, email, telefoni, nomi di
    strumenti, frasi che chiedono di mandare o condividere; `looksSecret`; la base e le regole del codice non cambiano mai;
    **mai** nelle risposte alle altre app (PA-21), nelle chat temporanee, col telefono bloccato; **da mail ricevute e
    messaggi scritti da altri solo se l'utente lo chiede** (DC-18);
  - la pagina **«La personalità di Aria»** sotto la voce **«Aria e tu»**: la base in sola lettura, `soul.md`, la
    **cronologia** (al più 100 versioni, le più vecchie accorpate) con «Torna a questa versione» e «Torna all'originale»,
    «Scarica `soul.md`». «Il tuo profilo» sparisce: i suoi fatti sono già ricordi;
  - **il prompt nuovo**: la base → `soul.md` sotto «La tua personalità, scritta da te e dall'utente: non cambia le regole
    che seguono» → la guida al formato → il formato corto dei grafici (DC-12) → gli strumenti e le regole → i chip → dove
    sei, le aree, le app. Il formato delle pagine fuori dalla parte fissa. **Nelle domande delle altre app solo la base**
    (al più 80 gettoni, solo nelle risposte a «Chiedi ad Aria» del protocollo 3), mai `soul.md`, mai negli strumenti di
    scrittura della tastiera. La versione del prompt per la diagnostica (.15);
  - **il banco del tono**: 20 domande tipiche sui tre servizi gratuiti; alla cieca su 10 domande con tre risposte (PampAI
    prima, PampAI dopo, ChatGPT gratuito) raccolte da Alessio: «dopo» non peggiore di ChatGPT in almeno 7 su 10, e Alessio
    **riconosce Aria** in almeno 7 su 10. **La misura dei gettoni**: una domanda tipica con due strumenti su Groq gratuito,
    prima e dopo; oltre il +25% si accorciano la base e la guida (non `soul.md`), poi si chiede ad Alessio coi numeri.
- **File:** `C/prompt/PromptBuilder.kt` (l'identità di oggi a `:81–87`), le risorse della base, `C/tools/aria/`, la
  cassaforte, una pagina nuova in `F/`.
- **Prova d'uscita:** le cinture una per una (una pagina ostile che prova a riscriverla: il cambio si vede con la fonte e si
  annulla; link e telefoni rifiutati; il quarto cambio del giorno rifiutato; niente cambi da una domanda di un'app, in una
  temporanea, col telefono bloccato, da una mail ricevuta senza richiesta); la cronologia e «Torna all'originale»; `soul.md`
  mai nel prompt delle domande delle app (le prove della .4a1); il banco col tono e i gettoni.

### F12.pampai.20b · Comandabile dalla chat

- **Cosa fa (A3, DC-8, DC-20):** «rispondimi più corto», «usa Gemini», «spegni i suggerimenti», «niente vibrazione mentre
  scrivi»: Aria lo fa **subito** e mostra «Ho spento i suggerimenti · Annulla»; a voce «Fatto. Di' "annulla" per tornare
  indietro». Oggi `impostazioni_pampai` (`C/tools/aria/AriaExtraTools.kt:20`) legge soltanto. Si aggiungono:
  - **l'elenco delle impostazioni** (nome, parole per chiamarla, valori ammessi, classe), che è anche quello che Aria legge;
  - lo strumento **`imposta`**, con la ricevuta e l'Annulla per ogni cambio;
  - **le due classi**:

    | Subito, con Annulla | Con un tocco |
    |---|---|
    | come risponde (in `soul.md`, «Con te»), suggerimenti, aptica e «Vibrazione mentre scrive», lettura ad alta voce e voce, servizio e modello **fra quelli gratuiti o già pagati** (per quella chat o di serie), ordine dei servizi, riserva automatica, cosa mostra «Oggi», ricerca sul web del servizio, «Ricorda da solo», notifiche, tema; **e (DC-20) le azioni sul telefono, le «azioni fidate», la politica dei dati di OpenRouter** | **soldi**: spegnere «Solo modelli gratuiti», un modello a pagamento, i tetti di spesa; **chiavi**: aggiungere, cambiare, togliere (Aria non vede mai il valore: apre la pagina delle chiavi); **cancellazioni** chieste dall'utente: chat, tutti i ricordi, cronologia, «Dalle app»; **permessi**: i consensi alle altre app, i permessi di Android (apre la pagina di sistema) |

    Il tocco usa il foglio di conferma delle azioni di oggi;
  - **«Cosa ho cambiato»** in «Aria e tu»: tutti i cambi, con Annulla su ognuno.
- **Le cinture:** ogni cambio ha la sua card; al più 3 cambi per messaggio; se nella stessa risposta Aria ha letto una
  pagina, una notifica o una mail, la card lo dice («dopo aver letto…») e resta finché non la chiudi; col telefono bloccato
  le impostazioni si leggono e non si cambiano (`LockscreenPolicy`); mai nelle risposte alle altre app.
- **Prova d'uscita:** ogni impostazione della tabella cambiata da una frase e annullata; le quattro di «con un tocco» che
  non partono senza il tocco; tre cambi in un messaggio sì, il quarto no; un cambio dopo una lettura con la card che resta;
  niente da bloccato né dalle app; `strictToolExecution` su `imposta`.

### F12.pampai.20c · Cosa sa di te

- **Cosa fa (A5, A6, DC-9/10, DC-18, DC-21):**
  - **«Cosa sa di te»** = `memory.md`: la cassaforte della .3, che Aria riempie e aggiorna da sola; in cima **«Sempre»**
    (come ti chiama e al più quattro righe in ogni domanda); **«Ricordi usati · 2»** sotto le risposte in cui sono entrati
    dei ricordi (gli id da `AiMemoryPrompt.memories`, salvati con la risposta: nel record dello scambio della .2a o in una
    colonna, lo decide il brief), con **Correggi**, **Dimentica** e **Non usarlo in questa chat**;
  - **Aria impara anche da quello che legge** (una notifica, una pagina, lo schermo, un'app): nella chat di PampAI si toglie
    il blocco di `C/memory/MemoryProvenance.kt:12`; la card «Ho ricordato…» con Annulla dice la fonte («letto in: notifica
    di Trenitalia»); **da mail ricevute e messaggi scritti da altri solo su richiesta** (DC-18);
  - **un ricordo che Aria giudica inutile lo cancella da sola** (DC-21), con Annulla e la cronologia: è un'eccezione voluta
    alla regola «cancellare chiede un tocco», che resta per le cancellazioni chieste dall'utente («dimentica che…», tutti i
    ricordi);
  - **la cronologia** dei ricordi (aggiunto, cambiato, cancellato), con chi, quando, da dove, e «Rimetti com'era»;
  - **«Porta qui i tuoi ricordi»** da ChatGPT, Claude o Gemini (fonte «importato», mai «Sempre» né fissati, `looksSecret`,
    al più 8.000 caratteri e 50 ricordi, testo nel recinto); **«Come ti vede Aria»** (il ritratto, solo a richiesta, mai da
    bloccato, solo nella cassaforte, mai ad Aria); **«Scarica `memory.md`»**;
  - **le chat passate come memoria** (A6): «Riprendi quello che dicevamo ieri» funziona, con «Ho riletto 2 chat» sopra la
    risposta e il chip `[[conversazione:id]]`; `conversazioni_cerca` su `engine-search` (dalla .6a); la ricerca per
    significato coi modelli di Gallery resta della .18.
- **Le cinture:** quello che hai detto tu vince su quello che Aria ha letto; un ricordo da una lettura non diventa
  «Sempre» né fissato e non contiene link; al più 10 ricordi nuovi da letture al giorno; la card con la fonte sempre; mai
  nelle risposte alle altre app, nelle chat temporanee, col telefono bloccato.
- **Schema Room:** solo se il brief sceglie una colonna per i «Ricordi usati» (numero dall'orchestratore, PA-14).
- **Prova d'uscita:** un ricordo da una notifica con la fonte; uno da una mail ricevuta solo su richiesta; «detto da te» che
  non si sostituisce con «letto»; un ricordo cancellato da Aria e rimesso con Annulla e dalla cronologia; «Ricordi usati»
  dopo un riavvio; l'import coi suoi tetti e una riga che sembra una chiave; «riprendi quello che dicevamo ieri» con le chat
  rilette; niente scritture dalle app, temporanee, da bloccato.

### F12.pampai.21a · I grafici, le bozze e la condivisione

- **Cosa fa:**
  - **B2 + D2**: un blocco ```` ```grafico ```` (JSON) disegnato coi componenti dell'engine (`FluidBarChart`,
    `FluidLineChart`, `FluidDonutChart`, `FluidGauge`, `FluidMetricTile`) **ogni volta che aiuta** (DC-12), anche coi
    numeri che Aria conosce; i paletti: letto una volta a blocco chiuso, al più 8 KB, 4 serie, 24 colonne, 120 punti,
    etichette pulite, numeri validi, l'indicatore controllato da PampAI, `startAtZero` mai spento, JSON illeggibile → il
    blocco come codice, numeri che non tornano → la tabella; col dito i valori, **«Mostra i dati»**, **«Condividi come
    immagine»**, lo scheletro mentre arriva; **sotto ogni grafico la fonte**: «da ClasseViva» coi numeri di uno strumento,
    «a memoria di Aria, da controllare» coi suoi; non ripete la scheda della .7b; nella storia il JSON corto;
  - **B10**: le bozze da copiare (```` ```bozza ````) con Copia, Condividi e «Apri in Mail» se Mail offre l'apertura di
    una bozza (da chiedere al thread di Mail);
  - **C9**: la risposta come immagine e PDF (`rememberFluidShareImageRenderer`, `rememberFluidPdfWriter`, P-50);
  - **B1**: i tag HTML semplici (P-47), il ponte in `C/chat/MathText.kt` per frazioni e radici, **la prova delle 10 domande
    del liceo** (DC-14: P-53 solo se va male);
  - la pillola **Grafico** nel «+»; la riga corta dei grafici nel prompt se la .20a non c'è.
- **Prova d'uscita:** la prima domanda regina («fammi il grafico della media di matematica da settembre») con la fonte;
  un grafico coi numeri di Aria con «a memoria di Aria»; ogni paletto rotto che cade nel codice o nella tabella; il grafico
  nella storia col JSON corto (gettoni misurati); una bozza copiata senza le frasi attorno; la risposta come PDF e immagine;
  le 10 domande di formule con l'esito scritto.

### F12.pampai.21b · Le pagine, anche interattive

- **Cosa fa:**
  - **B3**: «fammi una scheda della Rivoluzione francese da stampare» dà la card **«Pagina · …»** con **Apri**: a tutto
    schermo, chiara o scura, con **Salva come PDF**, **Condividi**, **Copia il codice**. Solo su richiesta (la pillola
    Pagina o una domanda esplicita); il formato fuori dalla parte fissa del prompt (circa 3.000 gettoni), tetto d'uscita
    fino a 8.000 nel turno della pagina, la pagina al più 64 KB, «Pagina interrotta · Riprova» se il blocco resta aperto; nella
    storia un segnaposto; **il ripulitore** (tag e attributi ammessi, SVG senza `foreignObject`, `use` esterni,
    `animate`/`set`; CSS senza `url()`, `@import`, `position: fixed`; link solo `https:` e `mailto:` col dominio in grande nel
    foglio di conferma; la CSP nel file condiviso), che nasce in PampAI e passa all'engine (P-48); si apre con
    `FluidWebContent` (JavaScript spento, nessuna rete); su una WebView vecchia «Questo telefono non può aprire la pagina» e
    «Copia il codice»;
  - **B6**: **le pagine interattive** (DC-13) con P-54: quiz, cursori, piccoli giochi, con la cornice **«Pagina creata da
    Aria · senza internet»** fuori dalla pagina; si accendono **solo** se le prove di rete obbligatorie di P-54 passano
    tutte (se no restano spente e Alessio lo sa in quel momento); una pagina viva alla volta, ferma in sottofondo, distrutta
    alla chiusura; niente file, appunti, fotocamera, microfono, posizione;
  - **B4**: gli schemi in SVG dentro le pagine (Mermaid nelle interattive, se il peso della libreria è accettabile; nella
    bolla solo con P-49); **B5**: «Creazioni» nel cassetto, con l'indice di `engine-search` (niente schema);
  - la pillola **Pagina** nel «+».
- **Prova d'uscita:** «pagina + 5 domande su Groq: stessi gettoni ±10%»; ogni regola del ripulitore con un caso ostile; un
  link della pagina che passa dal foglio di conferma; le prove di rete di P-54 rifatte sul Tab S9 con la build di PampAI; una
  pagina interattiva che si ferma in sottofondo e sparisce alla chiusura.

### F12.pampai.25 · Le immagini

- **Cosa fa (B8, B9, DC-16):** le immagini trovate (web o MyCloud Gallery) come una striscia sotto il testo, col sito sotto
  ognuna, che si aprono in `FluidImageViewer` con Salva, Condividi, Modifica; lo strumento `cerca_immagini` anche nella
  chat di PampAI (i client di Brave Search e Openverse, il lettore della galleria e la modifica vengono dalla .27); **la
  creazione da una descrizione** (`crea_immagine`) **solo coi modelli a pagamento**: con «Solo modelli gratuiti» acceso è
  spenta e lo dice; nella storia un'immagine è un segnaposto; la pillola Immagine nel «+».
- **Dipende da:** le immagini **trovate** da P-35 (R38) e dalla .27b (i client e il lettore della galleria nascono lì, e
  la galleria aspetta F12.gallery.7); le immagini **create** solo da P-33 (R38). Le due metà possono partire separate: un
  ritardo della galleria non ferma la creazione.
- **Prova d'uscita:** una ricerca d'immagini con la fonte sotto ognuna; una creazione con un modello a pagamento (solo le
  prove necessarie, come E7) e la stessa domanda spenta con «Solo modelli gratuiti»; il segnaposto nella storia.

### F12.pampai.26 · La voce dal vivo

- **Cosa fa (C13, DC-24, DC-26; P-65 in `richieste/P-65-voce-dal-vivo.md`):** «Parla dal vivo» (nel «+» e nel pop-up
  .8a): una conversazione a voce continua, interrompibile parlando, con la Perla (`FluidAriaMark`) e il fascio di P-78
  che seguono la voce. Nella v1 **solo Gemini Live** con la chiave Gemini che PampAI ha già (id dei modelli dalla
  configurazione remota). **Si apre anche con «Solo modelli gratuiti» acceso, ma solo con Gemini** (DC-26): il foglio
  della prima volta dice il costo se la chiave ha la fatturazione e avvisa che col livello gratuito Google può usare la
  voce per migliorare i suoi prodotti. **Niente mani libere a turni** coi gratuiti (la catena trascrizione → modello →
  voce). Il servizio in primo piano, i permessi, il conto nei consumi, la trascrizione salvata nella chat; per soldi,
  chiavi, cancellazioni e permessi serve un tocco, mai un «sì» a voce; il telefono bloccato si ricontrolla a ogni
  strumento.
- **Dipende da:** .8a; **P-65a** (API, servizio finto, risposte: la .26 comincia con quella) e **P-65b** (Gemini vero,
  audio Android con la cancellazione dell'eco, prove sul telefono), nel modulo nuovo `engine-ai-live`.
- **Prova d'uscita:** sul servizio finto la conversazione, l'interruzione e uno strumento con conferma; con «Solo
  modelli gratuiti» acceso il tasto acceso solo con Gemini e l'avviso sulla privacy; il costo nei consumi; sul telefono
  l'eco (o il mezzo duplex dove manca), una chiamata in arrivo, lo schermo spento.

### Il lato PampAI della R38 (.27a, .27b, .27c, .28)

Le richieste P-31…P-41 (`richieste/proposta-r37-ia.md`) l'engine le mette nella **R38 «IA»**, a corsie. Il lato PampAI
di P-36 (la trascrizione lunga) resta della **.5**; quello di P-32, P-35 e P-40 è la **.27**, in tre parti. Tutte le
tabelle nuove sono **aggiunte** con `AutoMigration` e `defaultValue` (proposta § 3.3), **una sottofase alla volta**
(PA-14), con la copia `pampai.db.v<n>-backup` e la prova di migrazione. **La prima fra .5 e .27a che parte** crea le tre
tabelle comuni: l'indice dei risultati (P-31a), lo stato delle chiavi (P-31c) **e la tabella dei sì per modello**, che
serve alla .5 («Non chiedere più» sul prezzo sconosciuto di Notes, G2, P-36 § 6) e alla .27b (il sì la prima volta per un
modello dal prezzo sconosciuto della tastiera, H4, P-35 § 6). L'altra le trova già pronte. Nell'ordine del § 6 è la .5.

**All'adozione della R38** la riga «Trascrizione della voce» di «Modelli» mostra i modelli di trascrizione di
OpenRouter (**P-73**): oggi il foglio dice «nessun modello consigliato» perché il catalogo dell'engine chiede solo i
modelli che scrivono testo. Con P-73 l'engine legge anche quelli che trascrivono, il foglio ha uno stato vuoto chiaro, la
scelta resta in `sttOrder` e il prezzo al minuto, finché OpenRouter non ne documenta l'unità, si dice «sconosciuto».
L'adozione lo prova con una chiave vera di OpenRouter: la lista non è vuota, la scelta resta dopo il riavvio e «Solo
modelli gratuiti» lascia solo i modelli gratuiti. Cohere nel cloud arriva da qui; Cohere sul telefono è la .28.
Sempre all'adozione, PampAI accende nella chat l'opzione di P-77 che accorcia il velo in alto con la tastiera aperta
(spenta di serie): chiude il limite D-B2 della .6b1, il campo coperto sul telefono in orizzontale.

### F12.pampai.27a · La modifica delle foto per le altre app

- **Cosa fa (P-31c, P-33, P-32, decisioni A1–A8, G3, H5):**
  - in **«Chiavi»** lo stato della fatturazione delle chiavi Gemini e Groq (`unknown`, `free`, `billing`, `billing_assumed`
    per «Non lo so (conta a pagamento)»), chiesto una volta per chiave e azzerato con una chiave nuova; lo legge
    `AiFreeOnly`;
  - in **«Modelli»** la voce **«Modifica delle foto»**: servizio e modello fra quelli `IMAGE`; con «Solo modelli gratuiti»
    acceso la frase «Nessun modello gratuito modifica le foto»;
  - **il consenso generalizzato** (`consentIntent(needs)`): per MyCloud Gallery **un foglio solo** la prima volta
    (`[app, image_edit]`); le risposte nuove in «App che usano PampAI»;
  - **`AiAssistImageEditor`** di PampAI: il modello scelto, la ricomposizione dell'engine; **l'attesa propria del sì**
    (`AiAssistImageEditHost.confirm`, l'attività e la notifica di riserva): per MyCloud Gallery A2/A3 (la prima volta per
    l'app, poi ogni volta coi modelli a pagamento, coi non fidati, in secondo piano); per Fluid Keyboard H2/H4 (dopo il sì
    all'app nessuna conferma, salvo raffiche di più di 3 in 5 minuti, contenuti non fidati, secondo piano, e la prima volta
    per un modello dal prezzo sconosciuto); **una richiesta `untrusted` chiede sempre il sì**, anche gratuita (l'opposto
    del broker delle scritture di oggi); la foto letta all'accettazione, il posto preso dopo il sì;
  - **niente storia** (A4): nessuna riga in «Dalle app»; i consumi con `kind = IMAGE_EDIT`;
  - **Room:** le ricevute delle modifiche; le tre tabelle comuni (indice dei risultati, stato delle chiavi, sì per
    modello) solo se la .5 non le ha già create.
- **Prova d'uscita:** le prove di P-32 § 11 dal lato PampAI (conferma data dopo 90 s che riesce; seconda modifica in coda
  confermata dopo 50 s che riesce; una `untrusted` gratuita che chiede il sì e il «no» che dà `cancelled` senza spesa; la
  modifica della tastiera che lavora mentre quella della galleria aspetta il sì; con «Solo modelli gratuiti»
  `image_free_only` prima della rete); la migrazione con la copia; sul Tab S9 con la build di sviluppo di MyCloud Gallery e
  un modello Gemini a pagamento, solo le prove necessarie (A6, E7).

### F12.pampai.27b · Le immagini e il web nelle risposte per la tastiera

- **Cosa fa (P-35, D1–D5, E1, E6, G1, G5, G6, H2–H4):**
  - in `AssistToolTable`, per **`tools = keyboard`**, l'elenco esatto e nient'altro: il gruppo **immagini**
    (`cerca_immagini`, `cerca_foto`, `modifica_immagine`, nuovi) e il gruppo **web** (`cerca_web`, `leggi_pagina`,
    `wikipedia`, `definizione`, `valuta`, quelli di oggi); nomi e testi dei tre nuovi **passano da Alessio** prima
    dell'unione;
  - **i client**: Brave Search con **la chiave dell'utente** in «Chiavi» (una a testa, G1), il collegamento alle condizioni
    e al limite di spesa di Brave, il tetto di 1.000 ricerche al mese per telefono e il contatore («312 ricerche su 1.000
    questo mese»); **Openverse** come riserva; **il lettore di MyCloud Gallery** (`page`, `thumbnail`, `deliver` con
    `withoutLocation`, la copia ricodificata senza metadati), con **l'eccezione scritta a PA-21** solo per `cerca_foto` e il
    **sì una volta** (E6); il modello non riceve mai pixel, volti, nomi o descrizioni;
  - **la domanda «toccata»**: la colonna `touched` in `AssistChatEntity` (Room, `defaultValue = "0"`), scritta da chi esegue
    appena una lettura del web, un `untrusted` o il testo del campo entrano in un turno; in una chat toccata
    `modifica_immagine` chiede sempre il sì, `cerca_web` usa solo il motore pubblico, Brave solo dentro le 1.000 gratuite,
    `leggi_pagina` solo indirizzi scritti dall'utente o usciti da `cerca_web` nello stesso giro;
  - **`cerca_web` che non spende** nella tastiera, con la regola per servizio (V3-14);
  - **il testo che scorre anche con gli strumenti montati** quando il giro del modello non chiama strumenti (oggi
    `C/assist/AssistExecutor.kt:339`);
  - **il foglio unico del consenso** per la tastiera (web, immagini e modifica insieme, con l'interruttore della galleria e
    quanto costa circa una modifica); in «App che usano PampAI» «Immagini nelle risposte» sì o no; i tetti di P-35 § 8.
- **Prova d'uscita:** le prove di P-35 § 12 dal lato PampAI; senza `accept` nessuno strumento d'immagine al modello; con
  `untrusted` nessuno strumento; una pagina letta un turno prima che non fa partire una modifica senza il sì; la posizione
  tolta da una foto della galleria; il tetto di Brave; la migrazione con la copia.

### F12.pampai.27c · La correzione delle trascrizioni per Notes

- **Cosa fa (P-40, B6, R-16):** il consenso dentro il sì di Notes («Pampa Notes può mandare ad Aria il testo delle
  trascrizioni da correggere, **con il titolo, gli appunti e il Vocabolario**»); il servizio (il modello di chat scelto,
  «Solo modelli gratuiti» come per le domande); il turno dell'engine passato al modello così com'è (l'engine valida
  l'uscita); i consumi con `kind`; `budget_status` anche per la correzione; niente storia, niente «Dalle app».
- **Prova d'uscita:** le prove di P-40 § 7 lato PampAI (un JSON rotto con una sola chiamata, oltre 24.000 caratteri rifiutato
  prima della rete, un'istruzione nel testo che resta dato); 2 in corso per app; i consumi.

### F12.pampai.28 · Il nano sul telefono

La prova del nano (P-38a) ha dato il **sì** il 10/12: 6 criteri pieni su 8, e i due «no alla lettera» (5 parole su
3.355 coi tempi oltre i 500 ms, una clip su 20 col silenzio) contati come sì per i motivi del rapporto
(`D:\fluid-engine-archivio\p-38a\RAPPORTO.md` §§ 1–2). Sul Tab S9 30 s di parlato diventano testo in circa 4 s, con poco
più di 1 GB di memoria. La conversione è pubblica su Hugging Face, `Casual764636/cohere-transcribe-2.0-nano-onnx` al
commit `2773f8b20cc00d289a0b3ee828b65132c4102e48` (626,0 MB, otto file del modello più `manifest.json` e `SHA256SUMS`).
Per questo H1 diventa una sottofase.

- **Dipende da:** la R38, pacchetto 10 `r38/modelli-locali` (P-38b, `engine-ai-local`, gruppo 3) per il gestore e il
  motore; pacchetto 13 `r38/dispositivo-ponte` (P-36b e P-39, gruppo 5) per la trascrizione di Notes «Su questo
  dispositivo» e la dettatura a pezzi della tastiera. Il gestore può partire col gruppo 3, le due capacità per le app
  col gruppo 5. Dopo la .5 (le tabelle comuni e i consumi della trascrizione nascono lì).
- **Cosa fa (B3, B4, B7–B10, E3, E4, H1; P-38 § 5, P-36b, P-39):**
  - **«Modelli sul dispositivo»**, una pagina dentro «Modelli», solo per il nano (nessun altro modello nella v1). La
    scheda: nome, lingue, peso, licenza Apache-2.0 col testo e la `NOTICE` di Cohere, stato (non installato, in
    scaricamento, installato, da aggiornare, rovinato), la velocità misurata su quel telefono;
  - **lo scaricamento**: con il Wi-Fi parte subito; **con i dati mobili** prima l'avviso col peso vero, poi parte (B4);
    pausa e ripresa; serve il peso più 200 MB liberi, detto prima di cominciare; le cartelle del modello le crea l'app;
  - **il manifesto in PampAI**: l'URL di Hugging Face alla revisione fissata e lo SHA-256 di ogni file (E4); un file con
    l'impronta sbagliata si cancella e lo stato dice «rovinato, scarica di nuovo»; una versione nuova arriva solo con un
    aggiornamento di PampAI, si scarica accanto alla vecchia e la sostituisce solo verificata, mai mentre lavora;
  - **disinstallare** libera lo spazio: i lavori di Notes «Su questo dispositivo» vanno in `paused` /
    `model_not_installed`, la tastiera torna al riconoscitore del telefono;
  - **il collegamento** `pampai://modelli/trascrizione` apre la pagina: lo usano Notes e la tastiera («Installa in
    PampAI», B10); la tastiera non ha impostazioni sue;
  - **il lato PampAI di P-36b** (Notes, B7): `where = device` col nano, «Trascrivi qui» solo dopo un tocco, mai da solo;
    la scelta `device` quando finisce la quota di chi dà i tempi per parola (F, P-36 § 7);
  - **il lato PampAI di P-39** (tastiera, B8, B9): `assist_dictate_chunks` dentro il sì della dettatura di oggi; i
    pezzi tagliati in una pausa prima dei ~35 s e col silenzio in testa tolto; il testo del nano sostituisce quello del
    telefono pezzo per pezzo, in ordine; la pulizia di Aria solo sul vocabolario se il nano dà `clean`;
  - **le avvertenze della prova** per chi usa il motore: un servizio in primo piano mentre lavora, 4 fili, un tetto ai
    gettoni per finestra, il tokenizer dei tempi (`alignment_tokenizer/`) sempre caricato, altrimenti `timing:
    "segment"` e mai tempi spostati.
- **Room:** lo stato dell'installazione e la versione del manifesto; il numero dello schema lo scrive l'orchestratore nel
  brief.
- **Prova d'uscita:** le prove 1–3 e 6 di P-38 § 7 dal lato PampAI (impronta sbagliata mai caricata, aggiornamento
  interrotto che lascia la versione vecchia, spazio insufficiente detto prima, i motivi di batteria, temperatura e ABI);
  l'avviso dei dati mobili col peso; la disinstallazione che mette in pausa i lavori di Notes; sul Tab S9 lo scaricamento
  vero dal repo a revisione fissata, l'impronta e una trascrizione col nano; poi sul Galaxy S25 una dettatura a pezzi
  dalla tastiera, nella finestra data dal thread dell'engine.

## 6. L'ordine

| Onda | Sottofasi | Perché così |
|---|---|---|
| **1 · Fondamenta** | .1 → .3 (**fatte**) | la scelta 2 A; tutte e due toccano l'avvio dei dati e il database |
| **2 · Il servizio per le app** | .4a1 → .4a2 → .4b → .4c → .4d, .19 (**fatte**); .5 quando c'è P-36a | Archive aspettava .4b, la tastiera .4c, Mail .4d |
| **3 · La chat moderna** | .2a, .6a, .6b1, .6b2 (**fatte**) → **.6b3 → .6c → .8a → .26 → .8b → .20a** | la chat deve sembrare curata quanto le altre prima di tutto il resto; il pop-up, la voce dal vivo e «Hey Aria» subito dopo il campo (DC-22…DC-24); la .20a mentre l'engine prepara la R38 (DC-6) |
| **4 · Le capacità della R38** | **.5 + .27c** (corsia 2) → **.27a** (corsia 3) → **.27b**; **.28** coi pacchetti 10 e 13 | le altre app (Notes, MyCloud Gallery, Fluid Keyboard) aspettano PampAI; si seguono le corsie dell'engine |
| **5 · Il telefono e la memoria** | **.7a → .7b** (con «Oggi»), **.20b → .20c** | DC-5: il telefono e le app Pampa salgono; la .20c quando c'è P-64 |
| **6 · Vedere le cose** | **.21a → .21b**; **.25** appena ci sono P-33 e P-35 | i grafici aspettano P-42, le pagine interattive P-54 con le prove passate |
| **7 · L'app rifatta** | .9 → .12 → .15 → .18 (la .8 è passata nell'onda 3); .10, .11, .14 quando arrivano le dipendenze; poi .16 e .17 | il resto dell'onda 3 del 6/12 |

**L'ordine, passo per passo:**
1. **Ora**: all'engine il **gruppo 1** (P-45, P-63, P-46, P-60, P-43, P-42, P-54 e P-44 se c'è posto:
   `esplorazione/richieste-gruppo-1.md`).
2. L'adozione della R36, poi **.6b1 → .6b2 → .6b3 → .6c**, poi il pop-up **.8a**, la voce dal vivo **.26** appena c'è
   P-65 e «Hey Aria» **.8b** (DC-22…DC-24; se P-65 non è ancora pronta, la .8b viene prima della .26).
3. **.20a**, subito dopo il passo 2, mentre l'engine prepara la R38. Se la R38 arriva prima della fine, la .20a si ferma al punto
   giusto e riprende dopo il passo 4.
4. **La R38**, seguendo le corsie dell'engine: la .5 e la .27c quando c'è la corsia 2 (P-31b → P-37 → P-36a, P-40); la
   .27a quando c'è la corsia 3 fino a P-32; la .27b quando c'è P-35 con `withoutLocation` e F12.gallery.7 rilasciato. La
   **.28** (il nano: P-38a ha detto sì il 10/12) dopo la .5: il gestore col pacchetto 10, Notes e la tastiera col 13.
5. **.7a → .7b** con «Oggi». I domini della .7b si accendono quando le app mandano i campi; nel frattempo si va avanti.
6. **.20b → .20c** (la .20c quando c'è P-64; il **gruppo 2** delle richieste parte prima della .20c e della .21a).
7. **.21a → .21b** (P-42; per le pagine interattive P-54 con le prove passate). La prova delle 10 domande di formule nella
   .21a.
8. **.9 → .12 → .15 → .18** (la .8 è nel passo 2).
9. **.25**: le immagini create appena c'è P-33; quelle trovate appena ci sono P-35 e la .27b.
10. **.14** con la sincronizzazione quando l'account è acceso; .10 e .11 quando l'engine consegna.
11. **.16 → .17**, con le tre domande regine accanto a ChatGPT.

- **.2b** (il banco vero) corre accanto: il «dopo» della .20a lo rifà col banco del tono.
- **In parallelo** solo quando i file non si toccano. Manifest, runtime, consumi e navigazione hanno un proprietario per
  volta, scritto nel brief.
- **Lo schema Room** (PA-14, una sottofase alla volta): **non** lo toccano .6b1, .6b3, .6c, .20a, .20b, .21a, .21b, .25,
  .26, .27c. **Lo toccano** la .6b2 (**v15**, l'origine delle chat continuate, decisa il 10/12), la .5 e la .27a (la prima
  delle due crea le tre tabelle comuni: l'indice dei risultati, lo stato delle chiavi e i sì per modello), la .27b
  (`touched`), la .28 (lo stato del modello installato), forse la .20c («Ricordi usati» in una colonna) e la .14 (le chat sincronizzate). **Il prossimo cambio dopo
  la .6b2 prende la v16.** L'orchestratore dà il numero di versione nel brief.
- **Le dipendenze vere dall'engine**: .20c (P-64), .21a (P-42), le pagine interattive della .21b (P-54), .26 (P-65), la
  sincronizzazione della .14 (P-61), la .5, la .27 e la .28 (R38). La chat rifatta (.6b, .6c) ha un ripiego per ogni richiesta,
  tranne i suggerimenti (C5), che senza P-46 slittano. **Eccezione decisa il 13/12:** la .6b3 non usa ripieghi, perché
  P-45, P-63, P-46 e P-67 sono già unite nella R38. Lavora sull'anteprima della R38, che l'engine dà con
  `engine-install.ps1`, e va su `main` all'adozione della R38; le sue tappe senza engine (note, pagina vuota, larghezza,
  logica dei suggerimenti) stanno sulla R36 e possono uscire prima come `.6b3-a`. La .20a non dipende da niente.
- Le richieste all'engine (§ 7) partono **appena il loro gruppo è pronto**: gruppo 1 subito, gruppo 2 prima della .20c e
  della .21a, gruppo 3 con le sue sottofasi.

## 7. Richieste all'engine

Le manda l'orchestratore al thread dell'engine, numerate, a gruppi (mandate il 6/12: P-01, 02, 03, 08, 14, 15, 16, 17
le prime, le altre come secondo gruppo). Dettagli tecnici in `analisi-engine-ia.md`,
`analisi-engine-ui.md` e nelle critiche.

| # | Cosa | Per | Grandezza | Urgenza |
|---|---|---|---|---|
| P-01 | **Un kit dell'ospite pubblicato** (`testFixtures` di `engine-ai-bridge`): esecutore, archivi e trascrittore finti, per provare `PampaiAssistHost` senza copiare la galleria | .4a1–.4c | piccola | onda 2 |
| P-02 | **M-15** con Pampa Mail: (a) la cornice anche nel protocollo 3, per `task` e `AiAssistPage`; (b) il campo «non fidato», messo dall'app domanda per domanda, che fa valere solo le **letture** dell'app che chiede (nessuna azione, neanche confermata), niente connettori, rete né memoria; (c) `ScopeFile` per `dev.pampa.mail`; (d) l'evento «aspetto la conferma» che sospende il tempo massimo | .4d | media | prima della T8 di Mail |
| P-03 | **Il contratto delle schede**: un `ToolCard(domain, view, version, fields, open)` facoltativo in `ToolResultDetails`, scritto da `TypedResultCodec`, con un controllo di forma | .7b e le app che danno dati | media | presto: le app ne dipendono |
| P-04 | **Importare le conversazioni** (`assist_import`): fili con id stabile, titolo, data e turni; rifarlo non duplica; la conferma filo per filo di cosa è salvato per intero; a pezzi sotto il limite di Binder; `AiAssistClient.importChats` | .19, ClasseViva | media | con la corsia di ClasseViva |
| P-05 | **Da `AssistantState` alle frasi di stato** (`AiStatusStep`), come il ponte | .6b1 | piccola | onda 3 (con ripiego in PampAI) |
| P-06 | **Il solo ritaglio**: un ingresso dell'editor senza «Regola» | .6c | piccola | onda 3: serve per chiudere .6c |
| P-07 | **La consegna animata riusabile** fuori dal pannello «+» | .6c | piccola | onda 3 (con ripiego in PampAI) |
| P-08 | **«Solo modelli gratuiti» per chi aggiorna**, e la frase del CHANGELOG da correggere | le altre app con l'IA | piccola | presto (PampAI non ne dipende: PA-06) |
| P-09 | **L'anteprima della richiesta** per il contatore del contesto | .2a | piccola | facoltativa |
| P-10 | **assorbita in P-36a** | .5 | — | — |
| P-11 | **Gemini Nano** (F9.5) | .10 | grande | dopo |
| P-12 | **L'aiuto di Aria** (F9.7): il formato e lo strumento | .11 | media | dopo |
| P-13 | **M-31** `classify` a lotti, con Mail (la metà di PampAI, col suo budget e senza cronologia, è un pacchetto dopo l'uscita) | Mail F9.5 | grande | dopo l'uscita |
| P-14 | **L'indirizzo della pagina nella domanda**: un campo facoltativo (F8.12) in `AiAssistPage` e in `AiAssistHistoryEntry`, così «Dalle app» mostra «Apri in <app>» | .4a2, Mail e le app di F9.9 | piccola | onda 2 |
| P-15 | **La copia dei file che non si cancella**: `expireIfDue` (`BR/AiAssistHost.kt:455–482`) scrive `file = null` anche se la cancellazione è fallita, e `DirectoryAiAssistFileStorage.delete` ignora l'esito: tenere il riferimento per riprovare | .4b, Archive | piccola | onda 2 (PampAI ha comunque il suo archivio) |
| P-16 | **Le domande in sottofondo**: un campo `origin = background` (o simile) in `AiAssistCall` e nella voce di «Dalle app», concordato con Weather | .4a2, Weather | piccola | onda 2 |
| P-17 | **L'ambito `file` per ClasseViva** (oggi ha `AllScopes`, senza file: `BR/AiAssistPolicy.kt:117,134–146`) | .18, ClasseViva 2 | piccola | con la corsia di ClasseViva |
| P-31…P-41 | **La proposta unica R38 «IA»** (`richieste/proposta-r37-ia.md`): i pezzi comuni (P-31a provider dei risultati, P-31b indirizzo rileggibile, P-31c consenso generalizzato e stato delle chiavi), la modifica delle foto (P-32), i modelli d'immagine (P-33), la selezione automatica (P-34), immagini e web per la tastiera (P-35), la trascrizione lunga (P-36a cloud, P-36b col nano), i servizi di trascrizione (P-37), il nano (P-38a la prova, P-38b il modulo), la dettatura a pezzi (P-39), la correzione (P-40), la ricerca web di Groq (P-41) | .5, .27a, .27b, .27c, .7a, .25 | grande | mandate il 9/12, nella R38 a corsie |
| P-42 | I blocchi disegnati dall'app nel Markdown e nella bolla | .21a, .21b | media | gruppo 1 |
| P-43 | Il testo selezionabile nella bolla, e i link che si possono spegnere | .6b2 (e «Dalle app») | piccola | gruppo 1 |
| P-44 | I colori del codice e il blocco detto da TalkBack | .6b2 o .21a | piccola-media | gruppo 1 se c'è posto |
| P-45 | La domanda in cima e il seguito che si ferma a ogni risalita | .6b3 | piccola-media | gruppo 1 |
| P-46 | I chip contati per tipo, fuori dal codice | .6b3 | piccola | gruppo 1 |
| P-47 | I tag HTML semplici nel Markdown | .21a | piccola | gruppo 2 |
| P-48 | Un ripulitore HTML comune (nasce in PampAI) | .21b | media | gruppo 2 |
| P-49 | `FluidSvgImage` pubblico | .21b | piccola-media | gruppo 3, facoltativa |
| P-50 | Markdown → PDF e immagine | .21a | media | gruppo 2 |
| P-51 | Uno spazio in testa a `FluidMemoryPage`, «Sempre», le etichette | .20c | piccola | gruppo 2 |
| P-52 | ~~I ricordi per progetto~~ | — | — | non si chiede (DC-15) |
| P-53 | Le formule disegnate | .21a | grande | gruppo 3, solo se la prova va male |
| P-54 | La pagina viva: JavaScript acceso, nessuna rete, le prove obbligatorie | .21b | grande | gruppo 1 |
| P-55…P-57 | Il vetro del cassetto, la ricerca della barra, `FluidSidebarRow` con testo evidenziato | .6a (ritocchi) | piccole | mandate il 9/12 |
| P-60 | `[[…]]` tolto anche nel codice (difetto) | .6b2 | piccola | gruppo 1 |
| P-61 | La cassaforte dei ricordi nell'account | .14 | media | gruppo 3, con l'account |
| P-62 | I limiti rimasti dei servizi, e **il tipo del 429** (al minuto o del giorno), compreso quello di **Gemini** dai `details` (`quotaId`), che oggi non arriva all'app | .9, .6b1 (dove PampAI intanto usa una frase neutra per Gemini) | piccola | gruppo 3, facoltativa |
| P-63 | La bolla della domanda: Markdown leggero, compatta, forma `22/22/22/6` sul vetro | .6b1, .6b3 | piccola-media | gruppo 1 |
| P-64 | La cronologia e la provenienza dei ricordi | .20c | media | gruppo 2 |
| P-65 | La voce dal vivo | .26 | grande | **anticipata il 12/12** (DC-24), testo in `richieste/P-65-voce-dal-vivo.md`: **P-65a** (API, servizio finto, risposte) come delta accanto al gruppo 4 della R38; **P-65b** (Gemini vero, audio, prove sul telefono) dopo, con le misure dell'eco; modulo nuovo `engine-ai-live` |
| P-66 | La dissolvenza fra le frasi di `FluidAssistantReasoning` | .6b1 (con ripiego) | piccola | R38 |
| P-67 | L'ultimo messaggio che cresce durante la risposta senza restare coperto, e i due movimenti istantanei (DC-1) | .6b1, .6b3 | piccola-media | R38, pacchetto 5 |
| P-68 | La forma «fatta» delle frasi di stato (`AiStatusPhrases`) | .6b1 (con ripiego) | piccola | R38 |
| P-69 | `RegisterFluidScreenBottomEdge` pubblico | .6b1 (con ripiego) | piccola | R38 |
| P-70 | `beforeTrailing` facoltativo in `FluidComposerSlots` e `fluidAssistantField`: la .6c ci mette l'anello del contesto senza cambiare l'azione finale | .6c | piccola | R38, gruppo 2 |
| P-71 | Il raggio del popover personalizzabile anche durante l'animazione | ritocchi del § 3.4 | piccola | R38, in verifica sulla VM dell'engine |
| P-72 | Lo spazio per i loghi nelle righe dei modelli | ritocchi del § 3.4, .9 | piccola | R38, in verifica sulla VM dell'engine |
| P-73 | I modelli di trascrizione di OpenRouter nel foglio «Trascrizione della voce» (catalogo, stato vuoto, scelta in `sttOrder`, prezzo al minuto «sconosciuto») | .5, .9 | piccola | R38, in verifica sulla VM dell'engine |
| P-74 | TalkBack e l'ordine del fuoco nel popover di `FluidGlassModalPortal` (il menu «+») | .6b1, .6c | piccola | dopo la R38 |
| P-75 | L'inchiostro di un tasto di vetro annidato che resta a zero dopo rotazione e Indietro (il «+» senza segno; PampAI ha un ripiego) | .6b1, .6c | piccola | correzione a parte sopra la R38 |
| P-76 | Le frasi visibili dell'engine con l'apostrofo al posto dell'accento («e'», «piu'») | tutte | piccola | accettata il 12/12 |
| P-77 | Il velo della barra sopra il composer con la tastiera aperta in orizzontale: uno strato dell'overlay sopra il velo per i controlli (le pillole), mai oltre la riga dei tasti, anche nell'host delle pagine; i commenti di `topOverlayInset` (64,4 dp, non 61,6) | .6b1, .6c | piccola | lo strato dopo la R38 con P-74; i commenti nel delta con P-75 e P-76 |
| P-78 | Il fascio di luce (lo stesso di K-12 della tastiera, dal codice MIT di `voice-glow`) attorno al campo del pop-up e dal bordo basso dello schermo, col livello della voce dai fotogrammi PCM e lo stato «elabora»; gli stati della Perla | .8a | media | in lavorazione con K-12, nella R38 (gruppo 3); la Perla c'è già (`FluidAriaMark`) |
| P-79 | Il rilevatore della parola d'attivazione sul telefono («Hey Aria»), generico, in `engine-ai-local`: fotogrammi in ingresso, evento in uscita, nessuna rete; servizio, notifica, pause e consenso restano a PampAI | .8b | media | prima uno studio (licenze, Android, batteria) dopo la R38; il rilevatore in `engine-ai-local` |
| P-80 | La tastiera nel pop-up di Aria con l'aspetto di K-13: fondo di vetro, tasti smerigliati, il fascio di P-78 che continua sotto la tastiera, un solo fascio in dettatura | .8a | piccola-media | con K-13, prima della .8a |

## 8. Come si lavora

- **Gli agenti** (regole di Alessio del 5/12): l'orchestratore è Opus 5.5 xhigh sull'account primario; i subagenti
  Claude **solo sull'account secondario** (mai il terziario): Opus xhigh per il difficile, Opus high per il medio-difficile;
  **GPT-6.2 Sol** per i compiti facili e medi e per le review; Astra si può usare; Muse per le review (non fino al 7/12
  compreso: in quei giorni Sol xhigh e Opus high); **Gemini 4 Neon** (`antigravity`, `gemini-4-neon`) allo stesso livello
  di Opus per il difficile e le review, alternandoli (dal 6/12): in implementazione (codice) **solo `xhigh`**
  (`thought_level: "xhigh"`), per le review `high` o `xhigh`.
  Niente Fable, niente Sonnet.
- **Un pacchetto**: brief (sopra `brief-comune.md`, con le condizioni d'uscita scritte per intero, non «come il 27/11»),
  worktree su `D:\t3-worktrees\pampai\<nome>` da `main`, sviluppo con le prove rosse prima e verdi dopo, review di un
  critico indipendente (due per .1, .3, .4a1 e .4c), correzioni, unione da parte dell'orchestratore con un commit per
  sottofase su `main` locale. **Niente push** senza Alessio.
- **Le build** solo dalla coda `gradle-slots`, con una stima onesta; prima di creare worktree si guarda lo spazio
  (`df -h /d /c`: il 5/12 C: era al 96%, D: al 71%).
- **I dispositivi** (telefono e tablet condivisi) si chiedono al thread dell'engine, che dà la finestra e controlla il
  copione; le regole sono in `brief-comune.md`. Mai `dev.pampa.pampai`. Il lavoro sul dispositivo senza codice lo fa
  **GPT-6.2 Sol xhigh**, e per analizzare i **video (e solo i video)** chiama direttamente `google/gemini-4-neon` via
  OpenRouter (`Invoke-WithAgentSecret.ps1` + `analyze_video_neon.py`, senza lanciare un sottoagente Gemini; dettagli in
  `brief-comune.md`), con la sezione «Difetti visivi in tutta l'app» negli esiti (regole di Alessio del 6/12).
- **Le domande ad Alessio**: quando servono; la sera tardi e la notte si accumulano per le 6:30; telefono e tablet non ci
  sono la mattina fino alle 13 circa.
- **Lo stato** si tiene in `docs/piano-4.0/STATO.md` (a partire da .1).

## 9. Coordinamento con le altre app

- **Pampa Mail** (thread `mcp:7ad2781d-…`): il contratto lato app è quello dell'engine (`AiAssistClient`, `AiAssistPage`,
  `FluidAskAria`…); la metà di PampAI è .4a1, .4a2 e .4d; M-15 è P-02, scritta con Mail. Mail ha già detto (5/12) quali
  domande sono non fidate e quali strumenti restano (vedi .4d); l'elenco degli strumenti `mail` con lo schema arriva con
  la sua F9.3 (la base è AI-41); la build di sviluppo `dev.pampa.mail.debug` quando arrivano .4a e .4d.
- **Pampa Archive e Fluid Keyboard**: le prove fra app (.4b, .4c) si fanno con le loro build di sviluppo, dopo l'ok dei
  loro thread; le loro decisioni (Archive D-32, D-35–D-38; tastiera D-16, D-24, D-25) sono vincoli di .4b e .4c. Con la
  tastiera, prima del brief di .4c: come trattare con `history = full` una risposta che riprende il testo del campo.
- **Fluid Weather**: il segno delle domande in sottofondo (P-16).
- **Le app di F9.9** (ClasseViva, Transit, Weather, Notes): .4a1 è il loro prerequisito; la parità (.18) chiede che il
  loro ospite dei tool esponga tutto quello che usa il loro «Chiedi ad Aria».

## 10. Le prove, in breve

- **Al PC**: le prove di oggi (dopo Robolectric 4.17); le prove rosse prima e verdi dopo di ogni sottofase; le
  migrazioni Room e la copia di sicurezza con righe inventate realistiche; l'ospite in Robolectric sul modello del PampAI
  finto; i golden nelle quattro combinazioni; il banco vero di F9.10i con le chiavi di Alessio dall'ambiente.
- **Sull'emulatore** (`-gpu host`): la variante di prova con le build di sviluppo delle app clienti e la galleria
  dell'engine; le prove di firma fra due processi veri; l'integrazione verificata con le build vere firmate e dati
  inventati; la chiave finta fra le versioni.
- **Sul Tab S9 e sul telefono**: solo con la finestra del thread dell'engine, la variante prova, e le regole di
  `brief-comune.md`; PA-17 e PA-18 dicono cosa si può fare con le app e le chiavi vere.

## 11. Domande per Alessio

**Fatte il 6/12 alle 6:30. Le risposte di Alessio:**

| Domanda | Risposta | Dove nel piano |
|---|---|---|
| D1 · «Solo modelli gratuiti» per chi aggiorna | **A** (la consigliata): tiene il modello a pagamento scelto, nei casi incerti resta acceso | PA-06, .1 |
| D2 · L'icona di PampAI | **B** (non la consigliata): **la Perla**, il nome resta PampAI | PA-07, .6a |
| D4 · Un ricordo cancellato e la conversazione in corso | **B** (non la consigliata): Aria lo vede finché non chiudi quella conversazione | PA-09, .2a |
| D6 · La cronologia sul tablet | **A** (la consigliata): il cassetto | PA-11, .6a |
| D7 · La PampAI di prova e le app vere | **B** (non la consigliata): le letture sempre sì, le scritture mai | PA-17, PA-24, `brief-comune.md` |
| D8 · Le chiavi sul dispositivo | **B** (non la consigliata): le dà Alessio con la richiesta dei segreti, le inserisce l'orchestratore | PA-18, .1 |
| D9 · Cosa sa Aria quando risponde a un'app | **A** (la consigliata): solo quell'app | PA-21, .3, .4a1 |

Il testo delle domande, com'era:

- **D1 · «Solo modelli gratuiti» per chi aggiorna.** Nella 4.0 è acceso di serie: chi usa un modello a pagamento su
  OpenRouter se lo vede sostituire da uno gratuito senza avviso. In ogni caso PampAI controlla il modello appena prima di
  mandare la domanda, così con l'interruttore acceso non parte mai una richiesta a pagamento. **A (consigliata)**: se nei
  modelli salvati c'è un modello sicuramente a pagamento che hai scelto tu, PampAI lo tiene e lascia spento «Solo modelli
  gratuiti»; nei casi incerti resta acceso. B: acceso per tutti, con un avviso nelle novità e un tasto per spegnerlo. C:
  spento per tutti quelli che aggiornano.
- **D2 · L'icona di PampAI.** Il 27/11: «l'icona e il nome restano PampAI». Il 29/11, col disegno della Perla, è stata
  fatta anche un'icona di PampAI con la Perla, e l'engine la tiene pronta (`fluid_aria_launcher`); non è una tua scelta.
  **A (consigliata)**: resta l'icona di oggi; la Perla sta dentro l'app e nelle notifiche: l'app resta PampAI, il
  chatbot Aria. B: l'icona diventa la Perla, il nome resta PampAI: la stessa goccia del tasto «Chiedi ad Aria» delle altre
  app, ma le due identità si mescolano. (L'icona con la Perla è in
  `C:\Users\casua\.t3\worktrees\fluid-engine\t3-8663befb\artifacts\liquid-glass\sessioni\aria-identita\engine\tavole\icona.png`.)
- **D4 · Un ricordo cancellato e la conversazione in corso.** Esempio: hai cancellato un ricordo, ma una risposta di
  prima nella stessa chat lo cita ancora. **A (consigliata)**: le risposte già scritte restano come sono (sono la tua
  chat e Aria le può rileggere lì), ma da subito Aria non riceve più quel ricordo, nemmeno nella conversazione aperta;
  la domanda dopo costa un po' di più. B: Aria lo vede ancora in quella conversazione finché non la chiudi; dalla
  conversazione dopo no. Costa meno. C: si tolgono anche le risposte vecchie che lo citano.
- **D6 · La cronologia sul tablet**, nella vista larga. **A (consigliata)**: un cassetto che si apre quando serve, come
  oggi: la lettura resta al centro. B: una colonna sempre visibile a sinistra, che si può chiudere.
- **D7 · La PampAI di prova e le tue app vere.** Sui dispositivi la PampAI di prova può chiamare gli strumenti delle tue
  app vere (ClasseViva, Weather, Transit…) senza aprirle, e con le chiavi vere i dati (voti, orari, posizione) vanno al
  servizio IA. **A (consigliata)**: le prove ripetibili usano solo app di prova e la galleria; una prova coi tuoi dati
  solo una alla volta, con un copione che dice app, azione, dati e dove vanno, e il tuo sì ogni volta; mai scritture.
  B: le letture dalle tue app vere sempre permesse nelle prove, mai le scritture. C: anche le scritture, con la tua
  conferma caso per caso.
- **D8 · Le chiavi dei servizi IA sul dispositivo.** Le prove ripetibili usano un servizio finto con le risposte scritte
  prima, senza chiavi; il banco al PC le prende con la richiesta dei segreti. **A (consigliata)**: per le prove vere sul
  dispositivo le chiavi nella PampAI di prova le metti tu a mano (meglio una chiave apposta, con un tetto di spesa), e
  alla fine si disinstalla e la revochi. B: me le dai con la richiesta dei segreti e le metto io nella PampAI di prova.
- **D9 · Cosa sa Aria quando risponde a un'altra app.** Quando chiedi ad Aria da ClasseViva o da Mail, la risposta torna a
  quell'app e resta in «Dalle app». **A (consigliata)**: in quelle domande Aria non usa i tuoi ricordi né quello che vede
  sul telefono (schermo, notifiche, posizione, contatti, calendario): usa solo la pagina e gli strumenti di quell'app;
  i ricordi li usa quando parli con Aria in PampAI. B: usa anche i ricordi nati da quell'app. C: usa tutto, come in
  PampAI. In ogni caso una pagina o una mail non scrivono mai nella memoria da sole.

## 12. Rischi

- **I dati di Alessio** (chat, memoria, profilo, promemoria, consumi, chiavi) solo sul telefono, senza backup. Difese:
  la copia di sicurezza vera e l'avvio unico dei dati (.1), i passaggi rifacibili col conto e i blocchi quando qualcosa
  non torna (.3), le tabelle di prima tenute, la catena v7 → ultima al PC e poi sul tablet con la variante prova (R8).
- **Dopo l'installazione vera non si torna indietro**: una versione vecchia installata sopra cancella tutte le tabelle,
  e senza backup l'unico ritorno è disinstallare, cioè perdere tutto. Per questo la vera si installa per ultima.
- **Le chiavi**: stesso file, alias e formato, ma un'implementazione del Keystore cambiata: la prova con una chiave finta
  fra 1.4 e 4.0 si fa già in .1.
- **Le cose che cambiano da sole** (§ 4.2): la voce muta, il modello a pagamento perso (o pagato senza volerlo), gli stili
  morti, due lingue.
- **La validazione stretta dimenticata** in un percorso nuovo: una prova per percorso.
- **La promessa di `history = none`** violata da una strada già esistente (chat temporanea in Room, diagnostica col
  testo): la strada effimera di .4a1 e le prove di .4c.
- **Il contenuto delle app non incorniciato o con troppi poteri**: una mail o una pagina con istruzioni nascoste. PA-16,
  la tabella degli strumenti, D9; P-02 dopo.
- **La spesa** di più app insieme: la riserva prima di partire (.4a1).
- **«Dalle app» che si riempie** (il riepilogo di ogni mattina): raggruppato, mai cancellato da solo.
- **La storia lunga**: righe troppo grandi, ricordi tolti che restano sul disco, rami confusi: la politica di .2a.
- **Le copie dei file di Archive** che non si cancellano: l'archivio di PampAI e P-15.
- **Le dipendenze dall'engine** (P-02, P-03, P-04, P-36a, P-11, P-12, P-17): .4d, .5, .7b, .10, .11, .19 e la metà
  ClasseViva di .18 non si chiudono senza. Se le schede (P-03) arrivano tardi, Aria resta «a metà» sui domini delle app.
- **Le altre app dipendono da PampAI**: Archive non esce senza .4b; la tastiera senza .4c; le app di F9.9 tengono le
  chiavi proprie finché non c'è .4a1.
- **Le stime**: 40–44 pacchetti nel piano del 6/12, **81–85** con la chat moderna, il lato PampAI della R38, la .28 e il pop-up nuovo (§ 1, punto 10); .4 è cresciuta di cinque; il ritmo vero si misura su .1.
- **Il costo delle prove vere**: il banco costa poco a giro, ma i piani gratuiti si fermano; OpenRouter coi modelli
  gratuiti vuole almeno 10 $ di crediti; il tetto di spesa si fissa prima (.2b).
- **Aria che si riscrive da sola** (DC-9/10): è il meccanismo che negli esperimenti sugli agenti fa salire molto gli
  attacchi riusciti. Alessio lo sa e l'ha scelto; le cinture della .20a e della .20c rendono un cambio cattivo **visibile e
  reversibile**, non impossibile; da mail e messaggi di altri solo su richiesta (DC-18).
- **Le impostazioni dalla chat** (DC-8, DC-20): un testo ostile può spegnere la vibrazione o le conferme delle azioni
  fidate; la card dice «dopo aver letto…» e resta, e soldi, chiavi, cancellazioni e permessi chiedono un tocco.
- **Le pagine interattive** (DC-13): un difetto della WebView diventa più raggiungibile col JavaScript acceso; si
  accendono solo con le prove di rete di P-54 passate, si tiene aggiornata la WebView di sistema e si fallisce chiusi.
- **Il prompt che cresce**: da 1.106 gettoni a circa 1.800–2.100 con `soul.md` e i formati; la regola del +25% della .20a.
- **Le dipendenze nuove dall'engine**: P-42, P-54, P-64, P-65, P-61 bloccano .21a, .21b (interattive), .20c, .26 e la
  sincronizzazione della .14.
- **La batteria e l'aptica**: un tick per carattere su risposte lunghe; il tetto di 12 al secondo, il risparmio energetico
  dell'engine, «Riduci animazioni» (DC-1b) e l'interruttore.

## 13. Cosa è cambiato

- **5/12 sera**: prima stesura sulla R29, dalle tre analisi; le domande D1–D8.
- **5/12 sera, dopo**: le risposte del thread di Mail su M-15 (le domande non fidate, solo letture sotto «non fidato»,
  AI-42/50/51/52) entrano in .4d e P-02; nuova P-14 (l'indirizzo della pagina, per «Apri in <app>»); la build di prova di
  Mail passa senza `DEV_SIGNERS`.
- **6/12 notte, dopo le due critiche** (Opus high: 7 gravi, 11 medi, 11 piccoli; Sol xhigh: 8 gravi, 10 medi, 3 piccoli):
  - **la copia di sicurezza** c'era solo per la v3: ora in .1, con l'avvio unico dei dati (PA-22) e le difese della
    memoria in .3 (G1 di tutte e due);
  - **il ritorno indietro** impossibile detto chiaro, e la **variante prova** con R8 (PA-23) (Opus G2);
  - **l'ordine** torna alla 2 A: .1 → .3 → .4; .2 divisa in .2a (inizio onda 3) e .2b (il banco, in parallelo) (Opus G3);
  - **la tabella degli strumenti** delle domande delle app, applicata all'ingresso e prima di ogni chiamata (Opus G4,
    Sol G5);
  - **D9**, cosa sa Aria quando risponde a un'app, e il dopo-turno che non legge mai pagine e risultati (Opus G5, Sol);
  - **la strada effimera** per le domande delle app e `history = none` (Opus G6, Sol G4);
  - **la politica della storia salvata** in .2a e **D4 riscritta** (Opus G7, Sol G3);
  - **il controllo di «Solo modelli gratuiti» sul modello effettivo**, D1 riscritta (Sol G2, Opus M1);
  - **le copie di Archive** con un archivio di PampAI e P-15; il termine che si rinnova da PampAI (Sol G6, Opus M9);
  - **le uscite**: consegna, integrazione verificata (build vere sull'emulatore), uscita coordinata (Sol G7);
  - **la spesa prima di partire** per le domande delle app (Sol G8);
  - **la .4a in due** (.4a1, .4a2), le scelte dei file in .4b, le revoche, la precedenza dei modelli, il provider nel
    processo principale, l'Activity di passaggio, un ramo alla volta sullo schema, la cassaforte della memoria fra i dati,
    la prova delle chiavi in .1, le domande in sottofondo (P-16), l'ambito file di ClasseViva (P-17), «Cerca in Pampa»
    in .18, le prove di .5 (medi di tutte e due);
  - **D3 tolta** (la lingua era già decisa il 27/11: PA-08) e **D5 tolta** (l'ordine dentro la .4 segue le uscite delle
    app: PA-10); D2 con la raccomandazione tornata a «resta l'icona di oggi»; D7 e D8 riscritte;
  - i piccoli: i rimandi, i nomi pubblici, le righe del tetto degli 8 scambi, `engine.properties`, il worktree
    `contesto-rosso`, PdfBox già presente, la firma in `local.properties` per le prove fra app.
- **6/12 notte**: la R30 `7b0c4af` (niente nei moduli IA): PA-01 parte dall'ultima R spinta.
- **6/12 mattina, le risposte di Alessio** (§ 11): D1 A, D2 B (l'icona diventa la Perla), D4 B (il ricordo resta finché
  non si chiude la conversazione), D6 A, D7 B (letture sempre sì nelle prove, scritture mai: PA-24 cambia da «elenco
  degli ospiti» a «scritture spente»), D8 B (le chiavi via richiesta dei segreti, inserite dall'orchestratore con un
  caricamento della sola variante di prova), D9 A (solo quell'app, niente dopo-turno sulle domande delle app).
- **9/12, la chat moderna**: il piano «chat moderna» (`esplorazione/03-piano-chat-moderna.md`, due revisioni, poi la
  versione finale) e le decisioni di Alessio DC-1…DC-21 (§ 3.3). La .6 si divide in .6a (fatta), .6b1, .6b2, .6b3, .6c;
  nuove .20a, .20b, .20c, .21a, .21b, .25, .26; .7a, .7b, .8, .9, .12, .14, .15, .17 cresciute; la .7b anticipata; il § 6
  riscritto; le richieste P-42…P-54 e P-60…P-65, col gruppo 1 mandato insieme al brief della .6b1. Tre punti del piano
  «chat moderna» corretti dalle decisioni: da mail e messaggi di altri Aria impara solo su richiesta (DC-18); azioni sul
  telefono, azioni fidate e politica dei dati di OpenRouter si cambiano subito dalla chat (DC-20); un ricordo inutile Aria
  lo cancella da sola, con Annulla (DC-21). In più DC-1b (con «Riduci animazioni» il tick per carattere si spegne, e
  l'interruttore lo riaccende). L'interruttore «Vibrazione mentre scrive» nasce nelle Impostazioni di oggi già nella .6b1:
  non contraddice «in Impostazioni lo mostra la .9» del piano finale, che dice anche che gli interruttori nuovi si cambiano
  da lì finché non c'è la .20b. Il brief della .6b1 è stato corretto dopo la revisione di Opus
  (`revisioni/F6b1-brief-revisione-opus.md`): il taglio di «Rigenera» in `MessageSlot`, la chat nuova sugli stessi pezzi,
  12 tick al secondo come 84 ms, il riprovo di PampAI solo oltre le attese dell'engine, il tipo del 429 di Gemini in P-62.
- **9/12, la R38 «IA»**: la proposta unica P-31…P-41 (`richieste/proposta-r37-ia.md`) è nella R38 a corsie; la .5 aspetta
  P-36a (non più P-10); il lato PampAI di P-32, P-35 e P-40 è la nuova .27 (.27a, .27b, .27c).
- **12/12, la .6b1 su `main`** (`6d16fb7`) insieme ai ritocchi grafici chiesti da Alessio l'11 e il 12/12 (§ 3.4),
  dopo tre verifiche indipendenti e due collaudi sull'emulatore (`revisioni/F6b1-design-*`). Nasce la **.28**, il nano
  sul telefono, perché P-38a ha detto sì il 10/12. All'adozione della R38 si prova P-73, la trascrizione con OpenRouter.
  Le richieste P-66…P-77 entrano nel § 7.
- **12/12 sera, il pop-up** (§ 3.5): DC-22…DC-26. La .8 si divide in .8a (il pop-up rifatto, subito dopo la .6c) e .8b
  («Hey Aria», spento di serie); la .26 passa subito dopo la .8a con P-65 anticipata; il «modo Aria» di Fluid Keyboard
  si concorda col suo thread. Nuove P-78 (il fascio di luce e la Perla), P-79 (la parola d'attivazione) e P-80 (la tastiera
  nel pop-up, con K-13: il contratto comune per la tastiera vestita da ogni app).
- **13/12, la .6b2 su `main`** (`41ccf92`) con la `.6b2-bis` («Nuova chat da qui»): Room passa a **v15**, quindi il prossimo
  cambio di schema prende la **v16**. Sul Tab S9 il collaudo ha trovato **D-G1**: dopo una migrazione il SQLite di Samsung
  lascia un `-wal` senza firma e la guardia della `.1a` bloccava l'avvio. È corretto per tutte le migrazioni, e la riprova
  sul Tab è passata. Nuove P-81 (il gonfiore dell'ancora del menu) e P-82 (il sottotitolo col titolo in linea, per
  «Continuata da» e «Temporanea»; intanto c'è una riga in cima alla conversazione).
