# Critica indipendente del piano 4.0 di PampAI (Opus)

5/12/2026, sera. **Solo lettura**: ho letto `piano.md`, `brief-comune.md`, le tre analisi, il piano del 27/11 e
`risposte-alessio.md`, e ho controllato nel codice l'engine alla R29 `217c2d5` (worktree `t3-8663befb`) e PampAI su `main`
`9a435ae`. Non ho cambiato altri file, non ho lanciato build, niente dispositivi, niente rete, niente commit.

**Come leggere i segni**
- **[verificato]**: ho aperto il file e letto la riga citata.
- **[dedotto]**: è una mia conclusione dal codice o dalla conoscenza di Android, non provata qui.
- Percorsi: **E/** = `C:\Users\casua\.t3\worktrees\fluid-engine\t3-8663befb\`, **BR/** =
  `E/engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/`, **C/** = come nel piano.

## In breve: i rilievi gravi

1. **La «copia prima di ogni migrazione» non esiste.** Il codice copia il database solo se è alla versione 3. Dalla v7
   alla v8 e oltre non si fa nessuna copia (G1).
2. **Dopo l'installazione vera non si torna indietro, e il codice ridotto da R8 non si prova mai prima.** Un ritorno
   alla versione vecchia cancella tutte le tabelle; la variante di prova non passa da R8 (G2).
3. **L'ordine non è quello scelto da Alessio (2 A)**: la .2, col banco vero che non si è mai chiuso, passa davanti a
   memoria e servizio. Archive, che senza .4b non esce, aspetta di più (G3).
4. **L'esecutore non ha regole sugli strumenti.** Il piano non dice di rispettare `call.tools` (`caller`, `caller_only`,
   `none`) né cosa può fare una domanda di un'app che non ha modo di chiedere conferma (G4).
5. **Il piano non dice cosa entra nel contesto di una domanda di un'app**: ricordi, schermo, notifiche. Tutto quello
   che entra può finire nella risposta che torna a quell'app (G5).
6. **`history = none` si rompe con le strade che PampAI ha già.** Le chat temporanee si scrivono in Room, e
   l'orchestratore scrive la domanda nella diagnostica. Il piano dà la prova finale ma non la strada (G6).
7. **Salvare `Exchange.messages` in Room (.2)** porta nel database allegati interi, i ricordi del contesto e i dati
   delle altre app. Il rischio è avere righe troppo grandi da leggere e ricordi «dimenticati» che restano sul disco (G7).

---

## Gravi

### G1 · La copia di sicurezza c'è solo per la versione 3
- **Dove:** § 2.1 («Room v7 … con la copia prima di ogni migrazione»), PA-14, § 12 «I dati di Alessio».
- **Cosa non va:** `backupBeforeMigration` copia il database **solo se `user_version == 3`**, e lo fa una volta sola: se
  `pampai.db.v3-backup` c'è già, non fa niente. Per v7 → v8, v9… non c'è nessuna copia. In più, se l'apertura fallisce,
  il database si sposta in `pampai.db.broken-<ora>` e **si riparte da un database vuoto**: l'app si apre, ma vuota.
  Allora il passaggio della memoria di .3 (`importLegacy` «alla prima apertura») gira su una tabella `memories` vuota.
  Così si segna `memoriaPassata = 7` con zero righe, e i ricordi veri restano nel file spostato da parte [dedotto].
- **Prova [verificato]:** `core-assistant/…/di/DatabaseModule.kt:54` (la chiamata), `:106–121` (`if (version != 3)
  return`, `if (backup.exists()) return`), `:57–69` (database spostato e nuovo vuoto), `:82`
  (`fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)`). Nessun test di `backupBeforeMigration` (grep).
- **Proposta:** in **.1**, prima di ogni cambio di schema: una copia `pampai.db.v<da>-backup` quando la versione sul
  disco è più vecchia di `PAMPAI_DB_VERSION`, tenendo le ultime due, con una prova Robolectric. In .3: l'import non parte
  (e non segna niente) se `DatabaseRecovery` ha un avviso aperto o se la tabella è vuota mentre c'è un file `broken-*`.
  Va corretta la frase nel § 2.1 e nel § 12.

### G2 · Niente ritorno indietro, e R8 provato solo sui dati veri
- **Dove:** § 12, § 10, .17, scelta A del tablet.
- **Cosa non va:**
  - `allowBackup="false"` e la cancellazione di tutte le tabelle quando si installa una versione più vecchia (G1):
    se la 4.0 vera ha un problema dopo la migrazione, l'unico ritorno alla 1.4.0 è disinstallare, cioè perdere tutto.
  - La variante di prova (`.debug`) **non passa da R8**, la vera sì (`minifyEnabled true`). Il provider dell'ospite, la
    serializzazione del protocollo, Room e Hilt nel codice ridotto si vedono per la prima volta sul telefono di Alessio
    [dedotto].
- **Prova [verificato]:** `app/build.gradle:72–90` (`debug` senza minify, `release` con `minifyEnabled true`,
  `shrinkResources true`), `app/src/main/AndroidManifest.xml:24`, `DatabaseModule.kt:82`.
- **Proposta:**
  - Una build della variante `.debug` **con R8 acceso** (una proprietà Gradle, o un tipo di build `prova` che parte dalla
    release col suffisso `.debug`), usata in .1 per un giro breve e in .17 per tutta la prova sul tablet.
  - Nel § 12 una riga chiara: «dopo l'installazione vera non si torna indietro».
  - La versione vera si installa solo dopo che la catena v7 → ultima ha girato **sul tablet** con la variante di prova
    ridotta da R8.

### G3 · L'ordine cambia la scelta 2 A senza dirlo, e ritarda Archive
- **Dove:** § 6, onda 1 (`.1 → .2 → .3`); tabella § 5 (.3 dipende da .2; .4a da .3); § 3.1 (la 2 A riassunta senza le
  sigle).
- **Cosa non va:**
  - Alessio ha scelto «prima passaggio tecnico, memoria e servizio per le altre app». Il piano del 27/11 lo traduceva in
    **.1, .3, .4**. Il piano nuovo mette davanti la .2, grande, con un'uscita legata al banco vero («meglio o uguale su
    ogni servizio»). Quel banco non si è mai chiuso: il 27/11 si sono fermati i piani gratuiti, il 29/11 c'è stato solo il
    giro del router.
  - Ogni ritardo della .2 sposta la .4b, e la .4b blocca l'uscita di Archive.
  - La .4a dipende dalla .3 solo per `memory(…)`, che di serie risponde `null` («metodo sconosciuto»): si può collegare
    dopo.
- **Prova:** `risposte-alessio.md` (PampAI 2 A); `pampai.md` del 27/11, § 5 punto 2 [verificato];
  `analisi-engine-ia.md:171` sul banco mai finito; `BR/AiAssistHostProvider.kt:143` (`memory(…) = null`) [verificato].
- **Proposta:**
  - Onda 1: **.1 → .3 → .4a → .4b**. In .3 il blocco dei ricordi resta nel prompt di sistema, come oggi, e passa a
    `turnContext` in .2.
  - La .2 si divide in **.2a** (contesto in coda, storia in Room, prompt, ricerca degli strumenti) dopo .4b o in mezzo,
    e **.2b** (il banco vero), che non ferma nessuno.
  - Se l'orchestratore preferisce l'ordine del piano, è un cambio della 2 A: va chiesto ad Alessio come domanda a sé.

### G4 · L'esecutore non ha regole sugli strumenti
- **Dove:** .4a, «l'esecutore … gli strumenti di base dell'app che chiama e gli altri con la ricerca»; .4d.
- **Cosa non va:**
  - La domanda arriva con `call.tools`, che vale `caller`, `caller_only` o `none`. L'ospite mette `none` quando l'app
    non ha l'ambito `tools` o quando la domanda è di scrittura, ma **a rispettarlo è l'esecutore di PampAI**. Il piano
    descrive solo il caso `caller`.
  - Il piano non dice nemmeno se una domanda di un'app può usare gli strumenti di PampAI che scrivono o mandano qualcosa
    (SMS, chiamate, impostazioni, calendario), né cosa succede a uno strumento che chiede conferma. Fino a M-15 d non c'è
    una superficie per la conferma, e nel riepilogo del mattino di Weather non c'è nemmeno qualcuno davanti allo
    schermo.
- **Prova [verificato]:** `BR/AiAssistModel.kt:275–316` (i tre valori e il loro significato), `BR/AiAssistHost.kt:324`
  (`none` forzato), `:1681` (valori ammessi); `analisi-engine-ia.md:454` («lo rispetta l'esecutore»).
- **Proposta:** in .4a una tabella di regole, con **una prova per valore**:
  - `none` → nessuno strumento;
  - `caller_only` → solo il catalogo dell'app che chiama;
  - `caller` → l'app che chiama più le **letture** delle altre, trovate con la ricerca;
  - nelle domande delle app gli strumenti che scrivono, mandano o chiedono conferma (di PampAI e delle altre app) sono
    spenti finché non c'è la superficie della conferma (.4d);
  - niente connettori MCP (quando arriveranno con .9).

### G5 · Cosa sa Aria quando risponde a un'app: una scelta di prodotto non fatta
- **Dove:** .3 («il dopo-turno vale per le domande del protocollo 3»), .4a (l'esecutore), § 11 (manca la domanda).
- **Cosa non va:**
  - Oggi il prompt di PampAI contiene i ricordi e il profilo, escluso solo a schermo bloccato. Con la 4.0 entrano anche
    ora, schermo, plugin e altro col contesto in coda. Un esecutore costruito sopra `AssistantEngine` li darebbe a ogni
    domanda di un'app, e la risposta **torna a quell'app** e resta in «Dalle app». Per esempio, il riepilogo del mattino
    di Weather potrebbe citare un ricordo nato da ClasseViva.
  - Nel verso opposto, il dopo-turno sulle domande delle app legge anche la pagina mandata dall'app: una mail o una
    circolare con «ricorda che…» può scrivere nella memoria (ricordi avvelenati) [dedotto].
- **Prova:** `C/runtime/AssistantEngine.kt:357–359` (la memoria nel prompt salvo schermo bloccato) [verificato]. Nel
  codice dell'engine non ho trovato una regola su cosa ricevono le app.
- **Proposta:** una domanda nuova, **D9**, per Alessio. **A (consigliata):** a una domanda di un'app Aria non usa i
  tuoi ricordi né quello che vede sul telefono (schermo, notifiche, posizione). Usa solo la pagina e gli strumenti di
  quell'app; i ricordi li usa solo quando parli tu con Aria in PampAI. **B:** usa anche i ricordi nati da quell'app.
  **C:** usa tutto. In ogni caso il dopo-turno non legge la pagina né il testo mandato dall'app, e non gira sulle
  domande in sottofondo.

### G6 · `history = none`: la strada naturale la viola
- **Dove:** .4a («la conversazione temporanea»), .4c («la promessa di `history = none`»).
- **Cosa non va:**
  - In PampAI una chat temporanea **si scrive in Room** e si cancella dopo: se il processo muore a metà, resta.
  - L'orchestratore scrive `question` in `AiDiagnosticsLog`, che finisce nella pagina della diagnostica e nello ZIP
    delle segnalazioni (.15).
  - Il piano promette «niente salvato, niente registri» e dà la prova d'uscita, ma non dice **come**. Un agente che
    riusa la chat temporanea e il `diagnostics` comune la rompe, e se ne accorge solo alla prova (se la prova copre la
    morte a metà).
- **Prova [verificato]:** `C/db/ConversationsRepository.kt:282–283` (`createConversation(…, temporary)`), `:695–699`
  (`deleteTemporary`); `E/engine-ai/…/orchestrator/AiDiagnosticsLog.kt:107` (`val question: String`),
  `AiOrchestrator.kt:942` (`diagnostics.add(log)`).
- **Proposta:** decidere già in .4a la **strada effimera** dell'esecutore, usata da `none` e da ogni domanda delle app:
  - una `Conversation` solo in memoria, niente `ConversationsRepository` e niente `runs`;
  - un `AiDiagnosticsLog` suo, buttato alla fine della domanda (o uno che non tiene il testo);
  - in `usage_events` solo numeri;
  - nessun `Log` col testo e nessuna notifica del servizio in primo piano col testo.
  - Alla prova di .4c si aggiunge «processo ucciso a metà domanda: nessuna riga, nessun file».

### G7 · Salvare gli scambi interi in Room
- **Dove:** .2, «la conversazione intera: si salvano in Room `Exchange.messages`»; D4.
- **Cosa non va:** `Exchange.messages` contiene «il messaggio della domanda **col suo contesto e i suoi allegati**, le
  chiamate e i risultati dei tool». Salvato così com'è:
  1. entrano in una colonna immagini e PDF in base64. Una riga oltre la finestra del cursore di Android (circa 2 MB)
     non si legge più, e la conversazione non si apre [dedotto];
  2. il contesto salvato contiene i ricordi. Un ricordo «dimenticato» resta **sul disco** in quella conversazione, e può
     finire nel riassunto (`Conversation.summary`) e durare per sempre. La D4 parla solo di «visibile ad Aria finché non
     si riassume»;
  3. i risultati dei tool (voti, mail, notifiche, contatti) restano nel database di PampAI senza scadenza, anche dopo
     «Dimentica» di quell'app [dedotto].
- **Prova [verificato]:** `E/engine-ai/…/orchestrator/Conversation.kt:17–33` (il KDoc di `messages`).
- **Proposta:**
  - in .2 gli allegati si salvano **per riferimento** (i file ci sono già, tabella `attachments`), con un tetto per
    riga e una prova con un PDF da 10 MB e una foto;
  - il blocco dei ricordi non si salva nel contesto in Room (si ricostruisce, o si salva senza);
  - la D4 va riscritta dicendo anche «resta salvato nella chat»;
  - «Dimentica» di un'app toglie anche i suoi risultati dalle chat salvate, o il piano dice che non lo fa.

---

## Medi

### M1 · D1 «alla prima apertura» arriva tardi
- **Dove:** D1, .1 punto 5, PA-06.
- **Cosa non va:** «Solo modelli gratuiti» vale a ogni richiesta, anche in sottofondo. La ricerca programmata
  (`ResearchWorker`), i promemoria e, da .4a, le domande delle altre app possono partire prima che Alessio apra
  PampAI. La ricerca usa `factory.build`, quindi anche il suo modello a pagamento viene sostituito.
- **Prova [verificato]:** `E/engine-ai/…/provider/ProviderFactory.kt:73–79`, `keys/AiModelStyle.kt:45,335`
  (`?: defaults.freeOnly`, cioè `true`); `C/research/ResearchModel.kt:36`; `C/research/ResearchWorker.kt`.
- **Proposta:**
  - La scelta di D1 si scrive **esplicitamente** nella preferenza (`model_style_free_only`) in un passo d'avvio unico,
    prima del primo `ProviderFactory`, qualunque sia la porta d'ingresso (`Application`, worker, provider).
  - Senza catalogo (rete assente) si usa il suffisso `:free` del modello salvato.
  - P-08 resta per le altre app: PampAI non deve dipendere dal nuovo valore di serie.
  - Nel testo di D1 «lo spegne» è ambiguo per chi non sviluppa: meglio «PampAI tiene il tuo modello a pagamento e
    lascia spento “Solo modelli gratuiti”».

### M2 · D3: il modo proposto lascia pezzi in inglese
- **Dove:** .1 punto 6, D3.
- **Cosa non va:** il piano cambia `fluid_language` nelle risorse e la lingua di Compose. Ma
  `FluidLanguage.current`, usato dove non c'è un `Context` (impostazioni dei modelli, PDF, errori), legge
  `Locale.getDefault()`. Con la sola risorsa cambiata restano frasi in inglese.
- **Prova [verificato]:** `E/engine-foundation/…/FluidLanguage.kt:15–19` (il KDoc indica `setApplicationLocales` e
  `resourceConfigurations`), `:55` (la risorsa), `:68` (`current` da `Locale.getDefault()`).
- **Proposta:**
  - Usare la lingua dell'app (`localeConfig` con solo `it`, più `setApplicationLocales`) e provare sia `of(context)`
    sia `current`, anche in una notifica.
  - D3 si può togliere dalle domande: il piano approvato del 27/11 dice già «l'app è solo in italiano». Diventa [O].

### M3 · Il provider dell'ospite nel processo sbagliato
- **Dove:** .4a, «il manifest».
- **Cosa non va:** il PampAI finto della galleria mette provider e Activity in `android:process=":pampai"`, e l'analisi
  dice che il manifest «si copia quasi uguale». In PampAI un secondo processo aprirebbe Room e i DataStore (`ai`,
  `ai_keys`, `pampai`) in due processi, e un DataStore normale non regge due processi [dedotto].
- **Prova [verificato]:** `E/sample/src/debug/AndroidManifest.xml:59–61,74–76`; `analisi-engine-ia.md:326`.
- **Proposta:** in .4a una riga esplicita: «provider e Activity dell'ospite nel processo principale, niente
  `android:process`». Più una prova che legge una chiave dall'esecutore.

### M4 · L'Activity che apre la chat non può essere `MainActivity`
- **Dove:** .4a (manifest), .4b («Continua in PampAI»).
- **Cosa non va:** consenso e apertura della chat leggono `Activity.callingPackage`, che c'è solo con
  `startActivityForResult` e non con un'Activity `singleTask`. `MainActivity` è `singleTask`: se l'azione
  `OPEN_ASSIST_CHAT` va lì, `resolve` dà sempre `Target.Home` e la chat non si apre mai [dedotto dal comportamento di
  Android].
- **Prova [verificato]:** `BR/AiAssistConsent.kt:106,222,289`; `BR/AiAssistChatLink.kt:31–46`;
  `app/src/main/AndroidManifest.xml:37–39`.
- **Proposta:** un'Activity di passaggio, trasparente e non `singleTask`, per le due azioni. Legge chi chiama, poi
  passa a `MainActivity` con l'id della chat. Va scritto nel piano.

### M5 · La prima migrazione può partire da un'altra app
- **Dove:** .3 («alla prima apertura»), .4a.
- **Cosa non va:** il database si apre subito, all'iniezione. Dopo l'aggiornamento la prima apertura può arrivare da una
  chiamata del provider, sul filo di Binder (il gancio della memoria ha un tempo massimo), da un worker o da
  `BootReceiver`. La migrazione, l'import della memoria e del profilo e la scelta di D1 girerebbero lì [dedotto].
- **Prova:** `DatabaseModule.kt:40–56` (apertura subito) [verificato]; `BR/AiAssistHostProvider.kt:140`
  (`MemoryTimeoutMillis`) [verificato].
- **Proposta:** un solo «avvio dei dati» (migrazione, D1, import di memoria e profilo) con un lucchetto, che parte da
  qualunque porta. Finché non è finito, l'ospite risponde `ready = false` («apri PampAI»). Va provato col provider come
  prima porta.

### M6 · Versioni del database in parallelo
- **Dove:** PA-14, § 6 («la .9 può partire nell'onda 2 accanto a .4b–.4c»).
- **Cosa non va:** ogni sottofase porta la sua versione. .4a e .9 toccano entrambe i consumi per app (`C/usage/`,
  forse `usage_events`), e i rami paralleli finirebbero per creare due «v10» diverse. Si toccano anche `PampaiRoot.kt` e
  `core-assistant/schemas/` [dedotto].
- **Proposta:** il numero di versione lo assegna l'orchestratore nel brief, e **un solo ramo aperto alla volta può
  cambiare lo schema**. La .9 parallela senza cambi di schema, o dopo .4c. Nel `brief-comune.md` va aggiunto: sul tablet,
  passando fra rami con schemi diversi, si disinstalla la variante di prova. Altrimenti una versione più vecchia
  cancella tutte le tabelle (`DatabaseModule.kt:82`).

### M7 · La memoria nuova ha un deposito suo, che manca nell'elenco dei dati
- **Dove:** § 2.1 «I dati da non perdere», .3, .17.
- **Cosa non va:**
  - Dopo .3 i ricordi vivono nella cassaforte dell'engine (`FluidVault`, chiave del Keystore, `noBackupFilesDir`), non in
    Room.
  - `open` **lancia un'eccezione** se il file non si legge. Il piano non dice cosa fa PampAI in quel caso: se crea una
    memoria vuota e ci scrive sopra, perde tutto.
  - Se la cassaforte va persa, un nuovo import da Room fa tornare i ricordi che Alessio aveva dimenticato. I segni
    `room7:<id>` stanno nella cassaforte stessa.
- **Prova [verificato]:** `E/engine-ai-memory/…/AiMemoryBook.kt:836–848`, `:671–697` (i segni in `state.imported`);
  `AiMemoryStore.kt:21`.
- **Proposta:**
  - Aggiungere la cassaforte all'elenco del § 2.1.
  - In .3: se `open` fallisce, non si scrive niente, si mostra un avviso e la memoria si usa in sola lettura da Room.
  - «Dimentica» su un ricordo passato segna anche la riga di Room.
  - In .17 la prova delle chiavi copre anche la cassaforte.

### M8 · La prova delle chiavi arriva troppo tardi
- **Dove:** .17 («la chiave salvata dalla 3.0.4 letta dalla 4.0 sul tablet»), § 12.
- **Cosa non va:** il formato delle chiavi cambia con l'engine, cioè in .1. Scoprirlo in .17, dopo circa 38 pacchetti, è
  tardi.
- **Prova [verificato]:** `analisi-engine-ia.md:391` (nessuna prova fra versioni; il test gira su un Keystore finto).
- **Proposta:** in .1, sul tablet: si installa la `.debug` di `main` (1.4.0), si salva una chiave finta, si installa sopra
  la `.debug` di .1, si legge. Non servono chiavi vere (niente D8). Poi lo stesso giro in place dopo ogni sottofase che
  cambia lo schema.

### M9 · La pulizia di «Dalle app» e delle copie dei file
- **Dove:** .4a (togliere una voce, un'app, tutte; «Dimentica»), .4b (la copia di 30 giorni).
- **Cosa non va:** il piano non dice che togliere una chat di Archive o fare «Dimentica» di un'app toglie **anche la copia
  del file e i turni** in `assist_chats`. Il piano ha solo la scadenza dei 30 giorni [non verificato se `forget`
  dell'ospite lo fa da solo].
- **Proposta:** una riga e una prova in .4b: tolta la chat, il file sparisce subito.

### M10 · Le domande «in sottofondo» non si riconoscono
- **Dove:** PA-15 («le risposte in sottofondo segnate come tali»), .4a.
- **Cosa non va:** nella domanda non c'è nessun campo che dica «in sottofondo». Ci sono task, page, tools, language,
  timeout, chat, file, history e field.
- **Prova [verificato]:** `BR/AiAssistModel.kt:296–306`.
- **Proposta:** togliere la promessa, o aggiungere una richiesta all'engine (un campo `background`, piccola).

### M11 · .4a è più grande di «grande»
- **Dove:** tabella § 5, .4a.
- **Cosa non va:** in .4a ci sono provider, manifest, due Activity, l'esecutore con la strada effimera (G6) e le regole
  sugli strumenti (G4), il cambio di `AssistantRuntime` per le domande in parallelo, la pagina del consenso, la tabella e
  la pagina di «Dalle app», il sottofondo, i consumi e la cornice PA-16.
  - `AssistantRuntime.submit` oggi annulla la domanda in corso. Renderlo parallelo tocca lo stato condiviso del motore,
    e non è una riga sola [dedotto].
- **Prova:** `C/runtime/AssistantRuntime.kt:280–283` [verificato].
- **Proposta:** dividere in **.4a1** (ospite, esecutore, manifest, prove sul PampAI finto) e **.4a2** (le due pagine e i
  consumi). Archive ha bisogno solo della prima per partire con .4b.

---

## Piccoli

1. **`brief-comune.md`** rimanda all'elenco delle opzioni «nel § 5», ma l'elenco è nel **§ 4.1**.
2. **Tabella § 5:** la .4a è «pronta» ma dipende dalla .3. La .6 è «pronta dopo l'onda 2» ma dipende solo da .1 e .2
   (va bene per la 2 A, ma conviene scrivere il motivo).
3. **Il tetto degli 8 scambi** non è a `ConversationsRepository.kt:613` (lì c'è il parametro `limit`), ma a `:603` e a
   `AssistantEngine.kt:708` [verificato].
4. **`engine.properties`** dice `engine.version=3.0.4` ed `engine.channel=stable`. Va detto in .1 cosa scrivere per un
   commit `4.0.0-dev` del ramo, perché `engine-doctor` lo accetti [verificato il file; non ho provato `engine-doctor`].
5. **`analisi-ecosistema.md`** scrive che il contatore è «assente dal ramo locale censito»: è sbagliato. Il ramo
   `lavoro/contesto-anello` c'è (`9914e4f`, `b6244f2`) [verificato]. C'è anche un worktree in più,
   `D:/t3-worktrees/pampai/contesto-rosso` (staccato su `9a435ae`), che il piano non nomina: da chiudere o da spiegare.
6. **D2:** la raccomandazione è passata da «resta l'icona di PampAI» (analisi) alla Perla senza fatti nuovi. La riga del
   CHANGELOG («PampAI le adotta in F12», `CHANGELOG.md:516`) è una nota dell'engine, non una scelta di Alessio.
   Conviene dire ad Alessio anche il contro: l'icona di Aria sull'app che si chiama PampAI mescola le due identità che
   lui ha separato. Qualunque sia la risposta, la variante `.debug` deve tenere un'icona diversa
   (`app/build.gradle:74–77`).
7. **PA-16 e P-02 a:** quando l'engine incornicia anche il protocollo 3, PampAI deve togliere la sua cornice, se no il
   testo arriva incorniciato due volte. Una riga in .4d.
8. **D5:** l'opzione C («tutto insieme, una sola prova») non è un'alternativa vera. Basterebbero A e B.
9. **D4:** l'opzione B usa `historyKeepsTurnContext = false`, che toglie dalla storia **tutto** il contesto vecchio (ora,
   schermo), non solo i ricordi. Va detto nell'opzione (vedi anche G7).
10. **PDF:** PampAI ha già `pdfbox-android` 2.0.27 (`gradle/libs.versions.toml:19,54`) [verificato]. Va bene per
    `AiAssistPdfPages`; il brief lo dica, così nessuno aggiunge una seconda libreria.
11. **La variante di prova e la firma:** il cancello dell'ospite fa passare chi ha la firma di PampAI, quindi la
    `.debug` firmata con `pampa.jks` funziona con le app solo se il worktree ha `local.properties` con la firma
    (`app/build.gradle:79`). Altrimenti tutte le domande vengono rifiutate senza un motivo chiaro. Il brief lo dice per
    la build; va ripetuto per le prove fra app.

---

## Le domande per Alessio, in sintesi
- **Necessarie e chiare:** D1 (con il testo di M1), D2 (con il contro del piccolo 6), D4 (da riscrivere, G7), D6, D7,
  D8.
- **Si possono togliere:** D3 (già deciso nel piano approvato: solo italiano, M2). D5 si può ridurre ad A o B, e
  dipende da G3.
- **Mancano:** **D9**, cosa sa Aria quando risponde a un'app (G5). E, se l'orchestratore tiene la .2 davanti a .3 e
  .4, una domanda sull'ordine (G3).

## Cosa va bene e non va toccato
- **Le opzioni dell'orchestratore e i loro valori di serie** del § 4.1 sono giusti, riga per riga [verificato]:
  `strictToolExecution` :156 `false`, `turnContext` :172, `fileTokens` :179, `nativeDocuments` :184,
  `historyToolResultChars` :303, `longHistory` :328, `historyKeepsTurnContext` :347, `offerDeepTool` :357,
  `reuseIdenticalReads` :376, `keepTurnModel` :396.
- **`RECORD_AUDIO`** tolto dall'engine (`engine-ai/src/main/AndroidManifest.xml`), **«Solo modelli gratuiti» acceso di
  serie**, **la variante di prova cercata per prima** dalle build di sviluppo (`AiAssistClient.kt:60–73,1029–1035`),
  **il costruttore di `AiAssistHost`** e **i limiti** (2/4/30 al minuto/24.000): tutto vero [verificato].
- **PA-03** (validazione stretta ovunque, una prova per percorso), **PA-04**, **PA-05** (stili collegati subito),
  **PA-13** (`pinTo` fissa davvero anche il router: `ModelSelection.kt:135`) sono decisioni giuste.
- **Le tabelle di prima tenute come copia** e i passaggi della memoria che si possono rifare: `importLegacy` non fa
  doppioni e non rimette i ricordi già passati e poi tolti, finché la cassaforte c'è [verificato, `AiMemoryBook.kt:671–697`].
- **Le richieste all'engine P-01–P-13**: complete per quello che ho visto. P-01 (il kit dell'ospite) è la più utile e
  la più economica.
- **Le regole sui dispositivi e sulle chiavi** del `brief-comune.md` (mai `dev.pampa.pampai`, chiavi finte che non
  sembrano vere, niente strumenti che scrivono) sono chiare e vanno tenute così.
- **La divisione di .4 in .4a–.4d** e lo stato «aspetta l'engine» di .4d, .5, .7b, .10, .11, .19 sono onesti.
