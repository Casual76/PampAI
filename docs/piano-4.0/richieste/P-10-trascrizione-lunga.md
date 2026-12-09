# P-10 · La trascrizione lunga: contratto `assist_transcribe` / `ScopeTranscribe` (bozza per la R37)

Bozza del 9/12/2026, scritta dal lato PampAI per il thread del Fluid Engine. Risponde alla domanda dell'engine: «limiti
di durata e dimensione, come il lavoro sopravvive a un riavvio, la forma dei tempi per parola, chi lo chiama». Questa
bozza non cambia codice. Le decisioni di prodotto ancora aperte sono nel § 9: finché Alessio non risponde, valgono le
raccomandazioni scritte lì.

I riferimenti al codice puntano all'engine adottato da PampAI con la R35 (`D:\t3-worktrees\pampai\f12-6a\engine\`).
Abbreviazioni dei percorsi:

- `…/assist/` = `engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/`
- `…/ai/` = `engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/`
- `C/` = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/` (PampAI)
- `N/` = `Pampa notes/core/src/main/kotlin/dev/pampa/pampanotes/core/` (Pampa Notes, `C:\VibeCoded Projects\`)

La bozza gemella è `assist-image-edit.md` (stessa cartella): qui si riusano il suo provider dei risultati e il suo modo
di riagganciarsi, per non avere due meccanismi.

---

## 1. In breve

**Cosa manca oggi.** L'unica strada per l'audio verso PampAI è la dettatura (`assist_dictate`), fatta per la tastiera:

- **Al più 5 minuti.** `MaxSeconds = 300` e `MaxWavBytes` (`…/assist/AiAssistDictation.kt:95`, `:98`), controllati
  mentre l'audio arriva (`AiAssistAudioGate`, `AiAssistDictation.kt:632`, `:667`).
- **Tre passi corti.** 60 s per ricevere, 60 s per trascrivere, 30 s per pulire (`AiAssistDictation.kt:409–411`,
  `…/assist/AiAssistHost.kt:71–73`). Una lezione di due ore non ci sta.
- **Sempre la pulizia.** Il testo passa da un modello di chat che lo ripulisce (`AiAssistDictation.kt:255–279`).
  Notes invece vuole il grezzo: non filtra né riscrive mai il testo pagato (`N/transcription/TranscriptStitcher.kt:79`).
- **Niente tempi.** Il ponte restituisce `AiAssistTranscript(text, language)` (`AiAssistDictation.kt:527`); sotto,
  `engine-ai` restituisce `Transcript(text, language)` (`…/ai/provider/Model.kt:250`). Groq è chiamato con
  `response_format=json` (`…/ai/provider/GroqProvider.kt:50`), OpenRouter pure (`OpenRouterProvider.kt:200`), Gemini
  risponde in testo libero (`GeminiProvider.kt:201–245`). Nessuno dà segmenti o parole. E la lingua restituita è quella
  chiesta, non quella rilevata (`GroqProvider.kt:61`).
- **Niente lavoro durevole.** La dettatura vive nella memoria dell'ospite. Il testo resta leggibile un minuto
  (`keepMillis`, `AiAssistHost.kt:65`). Dopo un riavvio di PampAI una dettatura presa e mai finita diventa «interrotta»
  e l'audio temporaneo si cancella tutto (`AiAssistHost.kt:224–231`, `AiAssistDictation.kt:570`).
- **L'audio arriva da una pipe usa e getta**, letta una volta (`AiAssistDictation.kt:304`,
  `…/assist/AiAssistAttachment.kt:427–433`). Non si può saltare nel file né rileggerlo.

**Cosa serve.** Un compito nuovo, `transcribe`, con:

- l'audio **per URI**, letto da PampAI quante volte serve, con il permesso rinnovabile;
- un **lavoro durevole a pezzi**: un punto di ripresa per ogni pezzo, nessun pezzo pagato due volte, nessuna spesa
  incerta ripetuta da sola;
- il **testo grezzo**, i **segmenti** e le **parole** con i tempi in millisecondi, nella forma di `engine-transcript`;
- lo **stato leggibile in ogni momento** dal suo identificativo, anche dopo che Notes, PampAI o il telefono si sono
  fermati.

---

## 2. Chi chiama e chi serve

- **Chi chiama: Pampa Notes, e solo lei nella R37.** Oggi la sua voce nella tabella è `AllScopes`
  (`…/assist/AiAssistPolicy.kt:146`). La sua coda (`TranscriptionQueueWorker`) chiamerà PampAI al posto di Groq,
  Mistral e OpenRouter (piano di Notes, F12.notes.7). Il computer di casa con **WhisperX resta in Notes**, diretto:
  PampAI non lo chiama mai.
- **Chi serve: PampAI**, con `AiAssistHost`.
- **PampAI non chiama questo contratto.** È il servizio. Per la sua voce usa `engine-ai` direttamente.
- **Altre app:** nessuna nella R37. Lo scope è per app: aggiungerne una è una riga della tabella.
- Lo scope nuovo è **separato da `ScopeFile`** (`AiAssistPolicy.kt:64`). Notes ha deciso di non mandare file delle chat a
  PampAI, e l'audio di un lavoro non passa da quel trasporto.
- **Il passaggio:** Notes finisce col vecchio percorso i lavori già cominciati, poi passa a PampAI. Cancella le sue
  chiavi solo quando vede PampAI pronta (piano di Notes, rischi «Le richieste pagate durante il cambio» e «Le chiavi
  tolte troppo presto»). Il blocco `transcribe` del § 3.2 serve proprio a vederlo.

**Nell'engine (R37):**

| Pezzo | Cosa contiene |
|---|---|
| Protocollo | la capacità `assist_transcribe`; il blocco `transcribe` (versione 1) nella negoziazione e in `assist_scope`; i sei metodi del § 3.3; gli eventi; i codici d'errore nuovi; i testi IT/EN |
| Policy | `ScopeTranscribe = "transcribe"` in `AiAssistPolicy`; la voce di Notes diventa `AllScopes + ScopeTranscribe` |
| Cliente (Notes) | `AiAssistClient.transcribe`, `transcriptionStatus`, `observeTranscription`, `resumeTranscription`, `cancelTranscription`, `releaseTranscription`, `transcriptions`; l'audio come file rileggibile (§ 3.4); la lettura del risultato con l'impronta e il suo parser (§ 6) |
| Ospite (PampAI) | il lavoro durevole (§ 5): le interfacce della tabella dei lavori, il lavoratore WorkManager, il taglio, la cucitura dei tempi, il provider dei risultati, le scadenze, la pulizia |
| `engine-audio` | il taglio a pezzi: decodifica con `MediaExtractor`/`MediaCodec` come fa già `FluidAudioEnvelopes.decodeWith` (`engine-audio/.../FluidAudioEnvelopes.kt:152`), ricerca del silenzio, ricodifica AAC con `FluidAacWriter` (oggi `internal`, `FluidAudioWriters.kt:149`) |
| `engine-ai` | `transcribe` con segmenti e parole per Groq e OpenRouter, la lingua rilevata, il modello servito (§ 7) |
| `engine-transcript` | il convertitore dai tipi del ponte a `FluidTimedSegment` (§ 6.3) |
| Prove | `FakeAiAssistLongTranscriber` in `testFixtures`, accanto a `FakeAiAssistTranscriber` (`engine-ai-bridge/src/testFixtures/.../testing/AiAssistHostFixtures.kt:47`); le prove del § 10 |

**In PampAI (F12.pampai.5):**

- il servizio a pezzi (`AiAssistLongTranscriber`, § 5.6): sceglie servizio e modello per ogni pezzo, controlla «Solo
  modelli gratuiti» prima dell'invio, chiama `engine-ai`;
- i budget per app, per cartella e per lavoro nel `BudgetLedger` (`C/durable/BudgetLedger.kt`), i tentativi, le pause
  per quota;
- le tabelle Room dei lavori e dei pezzi (implementano le interfacce dell'engine);
- il foglio del consenso, i Consumi per app e per cartella, la variante di prova.

**In Notes:** la coda, le versioni della trascrizione, la stima delle parole che mancano (`WordTimings`),
l'allineamento, la provenienza dei tempi, WhisperX. Fuori da questo documento.

---

## 3. Il protocollo

### 3.1 Dove sta: una capacità dentro il protocollo 5

Oggi i protocolli sono il 3, il 4 e il 5 (`…/assist/AiAssistProtocol.kt:45`, `:48`, `:51`). Le cose nuove entrano come
capacità negoziate. La dettatura è `assist_dictate` (`:63`), offerta solo col 5 (`:220`), con il blocco
`dictate.version` (`:225`).

La trascrizione lunga fa lo stesso:

- `CAP_TRANSCRIBE = "assist_transcribe"`, offerta **solo col 5** e solo se PampAI dà all'ospite le parti del § 5.6
  (come `dictationParts` per la dettatura);
- il blocco `transcribe: {"version": 1}` nella risposta della negoziazione;
- senza la capacità, il cliente non crea l'indirizzo dell'audio e Notes mostra «Aggiorna PampAI» (o resta sul vecchio
  percorso, finché ha le chiavi).

### 3.2 Il blocco `transcribe` di `assist_scope`

Un tipo nuovo, `AiAssistTranscribeCapabilities`, sul modello di `AiAssistDictationCapabilities`
(`AiAssistDictation.kt:400`). Sta anche in `AiAssistStatus.transcription`, così Notes sa se PampAI è pronta prima di
togliere le sue chiavi.

```json
"transcribe": {
  "version": 1,
  "ready": true,
  "formats": ["audio/mp4", "audio/aac", "audio/mpeg", "audio/ogg", "audio/flac", "audio/wav", "audio/3gpp", "audio/amr-wb", "audio/webm"],
  "maxBytes": 4294967296,
  "maxDurationMillis": 86400000,
  "languages": ["it", "en"],
  "auto": true,
  "timestamps": ["word", "segment"],
  "freeOnly": true,
  "queue": {"running": 0, "waiting": 1, "maxPerApp": 20}
}
```

- `ready`: c'è almeno un servizio di trascrizione usabile adesso (chiave verificata, ammesso da «Solo gratuiti»).
- `timestamps`: cosa danno **i servizi scelti adesso**. Con Groq `["word", "segment"]`; con solo Gemini `[]`. Notes sa
  prima di partire se dovrà stimare le parole.
- `freeOnly`: lo stato dell'interruttore. Non dice niente sui prezzi.
- Nessun nome di chiave, nessuna cifra di spesa.

### 3.3 I metodi

Sei metodi nuovi in `AiAssistHostProvider.call`, dopo **lo stesso cancello** della dettatura: firma, pacchetto dato
dal sistema, tabella, blocco, consenso.

| Metodo | Cosa fa | Somiglia a |
|---|---|---|
| `transcribe` | accetta un lavoro, o restituisce lo stato di quello con lo stesso `jobId` | `dictate` |
| `transcribe_status` | lo stato intero da un `jobId`; se il lavoro è finito, anche il risultato (§ 3.7) | `dictate_status` |
| `transcribe_resume` | riprende un lavoro in pausa: un URI nuovo per `uri_lost`, la decisione per `uncertain_spend` | nuovo |
| `transcribe_cancel` | annulla, in qualunque stato; si può ripetere | `dictate_cancel` |
| `transcribe_release` | Notes ha salvato il risultato: PampAI toglie il permesso e cancella il testo | `image_edit_release` |
| `transcribe_list` | i lavori di quest'app non ancora rilasciati (solo `jobId`, stato, date): per chi ha perso la sua riga | nuovo |

I metodi rispondono subito, con dati piccoli. Il lavoro vero gira dopo, nel lavoratore (§ 5).

### 3.4 L'audio per URI

- **Il file, non una pipe.** Notes offre la registrazione con un provider dell'engine in «modo file»: `openFile`
  restituisce `ParcelFileDescriptor.open(file, MODE_READ_ONLY)`. Si può saltare e riaprire. Oggi il provider dei file
  restituisce una pipe (`AiAssistAttachment.kt:427–433`): va bene per la dettatura, non qui. In un M4A l'indice
  (`moov`) sta spesso in fondo, e `MediaExtractor` deve saltarci.
- **Il permesso:** sola lettura, solo al pacchetto di PampAI, con `grantUriPermission` (come oggi,
  `AiAssistAttachment.kt:356–357`).
- **Un indirizzo stabile per lavoro.** Il gettone dell'URI sta nel database di Notes insieme al `jobId`. Dopo un riavvio
  di Notes lo stesso URI porta allo stesso file. Va aggiunto: oggi l'indirizzo è usa e getta, con una lettura
  (`AiAssistDictation.kt:304`).
- **Il permesso persistente.** Un permesso dato con `grantUriPermission` non sopravvive al riavvio del telefono. Android
  ha anche il permesso persistente (`FLAG_GRANT_PERSISTABLE_URI_PERMISSION` + `takePersistableUriPermission`), pensato
  per i documenti. Va provato sul dispositivo col provider di Notes prima di contarci. **Il contratto non ne dipende:**
  il rinnovo con `transcribe_resume` funziona sempre.
- **Quando serve l'URI: solo mentre PampAI prepara l'audio** (§ 5.2). PampAI taglia tutta la registrazione in pezzi
  compressi nel suo spazio, poi non la legge più. Lo stato dice `audioReleased: true` e Notes può togliere il permesso.
  Perché così: un lavoro può aspettare la quota per giorni (Groq gratis ha un tetto al giorno), e un permesso dura poco.
  E Notes può spostare o cancellare il file senza rompere un lavoro già preparato.
- **Il controllo del file.** `bytes` è obbligatorio. Alla prima apertura PampAI calcola un'impronta di controllo (sha256
  del primo MiB, dell'ultimo MiB e del peso). A ogni riapertura, e quindi a ogni rinnovo, la ricontrolla. Se cambia: il
  lavoro fallisce con `audio_changed`, e non si spende altro.

### 3.5 La richiesta (`transcribe`)

```json
{"jobId": "n7Yq3c0bQ1uW2pZt",
 "audio": {"uri": "content://dev.pampa.pampanotes.ai.attach/j/<gettone>",
           "mime": "audio/mp4", "bytes": 61234567, "durationMillis": 7260000},
 "language": "it",
 "vocabulary": ["Mazzini", "Statuto albertino"],
 "timestamps": "word",
 "withoutWords": "wait",
 "budget": {"key": "f:42", "label": "Storia"},
 "uiLanguage": "it"}
```

- **`jobId`**: lo sceglie Notes **prima** di mandare, e lo salva prima di chiamare (come `opId` della dettatura,
  `AiAssistDictation.kt:369`). Da 16 a 64 caratteri `[A-Za-z0-9_-]`. Lo stesso `jobId` è lo stesso lavoro: non riparte
  mai, e la risposta è il suo stato. Lo stesso `jobId` con un altro audio (peso o impronta diversi) dà `job_conflict`.
- **`audio.mime`**: quello dichiarato. PampAI legge il formato vero dal contenitore. Se non coincidono:
  `audio_unreadable`.
- **`audio.durationMillis`**: la stima di Notes, facoltativa. Serve a rifiutare subito (`audio_too_long`). La durata vera
  la misura PampAI mentre prepara.
- **`language`**: `it`, `en`… oppure `auto` (solo se il blocco dice `auto: true`).
- **`vocabulary`**: le stesse regole della dettatura: al più 400 parole (`AiAssistDictation.kt:119`), tagliate al limite
  del servizio (Whisper: 224 gettoni, `:128`). Diventa il «prompt» di Whisper, uguale per ogni pezzo. Solo il
  vocabolario, senza frasi: Notes ha visto Whisper ripetere il prompt nei silenzi (`N/transcription/HallucinationFilter.kt:12–17`).
- **`timestamps`**: `word` (di serie), `segment` o `none`.
- **`withoutWords`**: cosa fare se il servizio che dà le parole non c'è più (quota finita): `wait` (di serie) aspetta,
  `continue` passa a un servizio senza parole. Vedi § 9, domanda 4.
- **`budget`**: la chiave della cartella (opaca e stabile) e il suo nome, mostrato solo nei Consumi di PampAI.
  Facoltativo: senza, vale il budget dell'app.
- **Niente pulizia, niente stile.** Non c'è un campo `style`. PampAI restituisce quello che il servizio ha dato, senza
  filtri. I filtri, se li vuole, li fa Notes (`HallucinationFilter`).
- **Niente «chi parla».** La separazione delle voci resta a WhisperX, in Notes.

**La risposta immediata:** `started` (con lo stato) oppure `refused` con un codice, **prima di leggere o spendere**:
consenso mancante, scope mancante, PampAI non pronta (`not_ready`, esiste già), coda piena (`queue_full`), file troppo
grande (`audio_too_large`), durata dichiarata oltre il tetto (`audio_too_long`, esiste già,
`…/assist/AiAssistModel.kt:539`), formato non leggibile (`audio_unreadable`, `:542`), spazio insufficiente
(`no_space`).

### 3.6 Gli stati

| Stato | Motivo (`reason`) | Cosa dice a Notes | Come esce |
|---|---|---|---|
| `queued` | — | in coda, con la posizione | tocca a lui |
| `preparing` | — | «Preparo l'audio»: `preparedMillis` su `durationMillis` | tutto tagliato → `transcribing` |
| `transcribing` | — | «Trascrivo»: pezzo `chunksDone` di `chunksTotal`, `coveredMillis` | ultimo pezzo → `done` |
| `paused` | `uri_lost` | l'URI non si apre (permesso tolto, telefono riavviato) | `transcribe_resume` con un URI |
| `paused` | `waiting_quota` | tetto orario o giornaliero del servizio; `eligibleAt` | da solo, a `eligibleAt` |
| `paused` | `waiting_network` | niente rete | da solo |
| `paused` | `busy` | la persona sta usando Aria: la spesa in sottofondo aspetta (`FOREGROUND_PRIORITY`, `C/durable/BudgetLedger.kt:49`) | da solo |
| `paused` | `not_ready` | la chiave del servizio è stata tolta o non vale più | da solo, quando torna |
| `paused` | `budget` | tetto dell'app, della cartella o del lavoro | la persona alza il tetto in PampAI, o annulla |
| `paused` | `uncertain_spend` | un pezzo forse pagato senza risposta (§ 5.4); `uncertainChunks` | `transcribe_resume` con la decisione, o annulla |
| `paused` | `no_space` | il disco si è riempito mentre preparava | da solo, quando c'è spazio |
| `done` | — | il risultato è pronto (§ 3.7) | `transcribe_release` |
| `failed` | il codice | `audio_unreadable`, `audio_changed`, `audio_too_long`, `language_unsupported`, `expired`, `failed` | — |
| `cancelled` | `by_app`, `consent_revoked` | — | — |

- `eligibleAt` viene solo da un `Retry-After` vero del servizio. Il registro dei budget non indovina mai la mezzanotte
  (`BudgetLedger.kt:35–39`).
- `no_speech` non è un fallimento. Un pezzo muto è un pezzo senza segmenti. Se tutti i pezzi sono muti, il lavoro finisce
  con il testo vuoto e `noSpeech: true`.
- **Gli eventi** sul canale di ritorno (`callback`) valgono solo mentre i due processi sono vivi. Sono piccoli e senza
  testo: `{"type": "progress", "seq": 14, "state": "transcribing", "chunksDone": 3, "chunksTotal": 12,
  "coveredMillis": 1801880}`, al più uno al secondo; poi `{"type": "done"}`. **La verità è sempre `transcribe_status`.**

### 3.7 Il ritorno

```json
{"jobId": "n7Yq3c0bQ1uW2pZt", "state": "done",
 "result": {"uri": "content://dev.pampa.pampai.ai.result/t/<gettone>",
            "mime": "application/json", "bytes": 812345,
            "sha256": "9f2c…64 esadecimali", "expiresInMillis": 600000},
 "receipt": {"spent": true, "cost": "free", "chunks": 12, "uncertainChunks": 0, "skippedChunks": 0}}
```

- **Il risultato è un file.** Due ore di lezione con le parole sono circa mezzo mega di JSON, e il buffer di Binder è di
  1 MB per processo (`AiAssistHost.kt:26`). Il file sta nel provider `<pampai>.ai.result` proposto per
  `assist_image_edit` (bozza gemella, § 3.7): non esportato, gettone a caso, permesso di sola lettura al **solo
  pacchetto che ha chiesto**.
- **Il permesso si dà a ogni `transcribe_status`** che trova il lavoro finito, e scade dopo 10 minuti. Il file resta in
  PampAI fino a `transcribe_release`, o 7 giorni dopo la fine. Dopo resta solo la ricevuta senza contenuto (30 giorni), e
  lo stato dice `done` con `resultGone: true`, come `textGone` della dettatura (`AiAssistDictation.kt:444`).
- **L'impronta.** Il cliente dell'engine ricalcola lo sha256 mentre legge. Se non coincide, scarta con `file_changed`.
- **Il contenuto**: § 6.
- **`receipt`**: `spent`, `cost` (`free`, `paid` o `unknown`), il numero dei pezzi. Mai cifre: quelle stanno in PampAI.
- **Il risultato parziale (facoltativo).** `transcribe_status(partial = true)` durante `transcribing` dà lo stesso file
  con i soli pezzi finiti e `complete: false`. Notes mostra la lezione mentre arriva, come già fa col computer di casa
  (`PARTIAL`, `N/transcription/TranscriptionProvider.kt:255`). Se costa troppo, si rimanda alla versione 2.

### 3.8 Riprendere a leggere lo stato dopo un arresto

- **Notes fermata.** Notes ha il `jobId` nel suo database, scritto prima di chiamare `transcribe`. La sua coda è un
  lavoro WorkManager: riparte anche dopo un riavvio del telefono. Chiama `transcribe_status(jobId)`; se ha perso la riga,
  `transcribe_list`.
- **PampAI fermata.** Il lavoro sta nel database di PampAI e nella coda di WorkManager: riparte da solo (§ 5.1). Una
  chiamata di Notes nel frattempo sveglia il processo di PampAI (è un provider) e trova la risposta nel database.
- **Tutte e due, o il telefono riavviato.** Lo stesso. In più l'URI può essersi perso: se PampAI stava ancora
  preparando, lo stato è `paused` / `uri_lost` e Notes rinnova.
- **Il campanello (facoltativo).** Quando il lavoro finisce, o si ferma su una pausa che chiede la persona (`budget`,
  `uncertain_spend`, `uri_lost`), PampAI manda un broadcast **esplicito** al solo pacchetto di Notes (`setPackage`),
  protetto da un permesso di firma. Dentro solo `jobId` e `state`. Notes si sveglia e legge lo stato. Senza campanello,
  Notes controlla col suo lavoratore, a intervalli crescenti. Va aggiunto: oggi il ponte non ha niente del genere.

---

## 4. Limiti

| Cosa | Valore proposto | Perché |
|---|---|---|
| Durata massima di un lavoro | **24 ore** (§ 9, domanda 1) | Notes ha registrazioni vere di 18–20 ore («Napoli 18h», `N/transcription/HallucinationFilter.kt:6–7`). La durata vera si misura prima di spendere (§ 5.2) |
| Dimensione massima del file | **4 GiB** | Il tetto vero è la durata; la dimensione è una difesa. Un M4A a 256 kbps di 20 ore pesa circa 2,3 GB. PampAI legge dal descrittore, non in memoria |
| Formati in ingresso | M4A/AAC, MP3, OGG/Opus, FLAC, WAV, AMR (3GPP), WebM audio | Quelli che `MediaExtractor` decodifica. Niente video nella versione 1 |
| Durata di un pezzo | **10 minuti** di obiettivo, taglio nel punto più silenzioso entro ±30 s, al minimo 60 s | Come Notes oggi: 10 minuti di serie (`N/settings/PampaSettingsStore.kt:55`), finestra di 30 s e minimo di 60 s (`N/audio/ChunkPlanner.kt:51–52`) |
| Sovrapposizione | **nessuna** | Notes in cloud non sovrappone (`N/transcription/TranscriptionRunner.kt:774`). Sovrapporre vuol dire pagare due volte lo stesso audio e scegliere fra due versioni dello stesso testo |
| Formato dei pezzi | AAC-LC mono 16 kHz a 48 kbps in M4A (circa 6,2 KB/s): 10 minuti ≈ 3,7 MB | Come Notes (`ChunkPlanner.kt:237`). Sta sotto i 25 MB di Groq gratis (`N/transcription/GroqWhisperProvider.kt:113`) e di OpenRouter (`N/transcription/OpenRouterTranscriptionProvider.kt:65`). Un pezzo non supera il 90% del tetto del servizio (`ChunkPlanner.kt:266`); WAV solo per un servizio che legge solo WAV |
| Cucitura dei tempi | tempo nel pezzo + inizio del pezzo nel file originale | Come `stitchCloud` di Notes (`TranscriptStitcher.kt:80–95`). L'inizio del pezzo è il tempo vero del taglio (dal decodificatore), non una stima. Niente confronto di testi |
| Lavori per app | 1 al lavoro, al più 20 in coda (`queue_full`) | Notes manda comunque una parte alla volta |
| Lavori in tutto | 1 al lavoro in tutta PampAI; un pezzo alla volta per lavoro | Le quote dei servizi sono della chiave, non dell'app |
| Tempo di una richiesta | 5 minuti | Come Notes per Groq (`GroqWhisperProvider.kt:130`) |
| Preparazione ferma | 2 minuti senza avanzare | L'URI non si apre → `uri_lost`; altrimenti un nuovo giro |
| Vita di un lavoro | 7 giorni dall'accettazione | Poi `expired`: pezzi cancellati, niente più spesa |
| Vita del risultato | 7 giorni dopo la fine, o fino al rilascio | § 3.7 |
| Spazio su disco | prima di preparare: liberi almeno i pezzi stimati (durata × 6,2 KB/s) più 200 MB | 24 ore ≈ 540 MB; una lezione di 2 ore ≈ 45 MB. Se manca: `no_space` |

**I file temporanei.** Stanno in `noBackupFilesDir/transcribe/<chiave del lavoro>/`, fuori dai backup, come la dettatura
(`noBackupFilesDir/dictation`, `C/assist/dictation/PampaiAssistAudioTemps.kt:18`). Ogni pezzo si cancella appena il suo
risultato è salvato. Tutto si cancella a `done`, `failed`, `cancelled` e alla revoca del consenso. All'avvio si tolgono
**solo** le cartelle senza un lavoro vivo nella tabella. Non tutto, come fa oggi `cleanTemps` della dettatura
(`AiAssistDictation.kt:570`): qui cancellerebbe lavoro già fatto e da riprendere.

---

## 5. Il lavoro durevole

### 5.1 Chi lo porta avanti

- **WorkManager.** Un lavoro unico per lavoro di trascrizione (`enqueueUniqueWork`, `ExistingWorkPolicy.KEEP`).
  WorkManager sopravvive alla morte del processo e al riavvio del telefono, e fa ripartire il lavoratore. Per la fase
  «trascrivo» il vincolo è la rete; la fase «preparo» non ne ha bisogno.
- **Giri corti.** Un lavoratore normale viene fermato da Android dopo 10 minuti. Ogni giro lavora al più circa 8
  minuti, salva, e si rimette in coda. I pezzi sono corti (una richiesta, al più 5 minuti), quindi ogni giro avanza.
- **Il primo piano, se c'è.** Come `FluidTransferWorker` (`engine-transfer/.../FluidTransferWork.kt:46–56`, tipo
  `DATA_SYNC` a `:160`): si prova `setForeground` con una notifica silenziosa. Se Android dice di no (da Android 12,
  con l'app in sottofondo), si va avanti senza, e si riprende da dov'era se il sistema ferma il giro (`:43–45`).
  Android 15 limita `dataSync` a 6 ore al giorno: un'altra ragione per i giri corti.
- **Il processo che parte da solo.** Un lavoratore può far partire PampAI. Prima l'avvio dei dati, poi il database: come
  `ResearchWorker`, che chiama `ensureStarted()` e rimanda con `Result.retry()` se i dati non sono pronti
  (`C/research/ResearchWorker.kt:28–31`, PA-22).
- **La costruzione.** La fabbrica dei lavoratori di PampAI conosce solo la ricerca (`C/reminders/Reminders.kt:630`). Il
  lavoratore dell'engine ha il costruttore pubblico `(Context, WorkerParameters)` e prende le sue parti da un registro,
  come `FluidTransfers.from(applicationContext)` (`FluidTransferWork.kt:48`).
- **La spinta.** Android può rimandare il lavoro di un'app poco usata. Ogni chiamata di Notes sveglia PampAI, e l'ospite
  fa ripartire subito il lavoro, se è il suo momento.

### 5.2 Le due fasi e i punti di ripresa

**Fase 1, «preparo» (costa zero).** PampAI legge dall'URI, decodifica, trova i tagli, ricodifica i pezzi.

- Ogni pezzo si scrive in un file temporaneo, poi si rinomina. Nello stesso passo si registra nella tabella: indice,
  `startMillis`, `endMillis`, peso, sha256.
- **Ripresa:** dalla fine dell'ultimo pezzo registrato. `MediaExtractor` salta al fotogramma chiave prima, e si
  decodifica scartando fino al millisecondo giusto. Se la sorgente non permette il salto, si riprepara da capo: non costa
  niente.
- **Alla fine della fase:** la durata vera è nota. PampAI controlla subito il tetto di durata (`audio_too_long`) e il
  budget dell'intero lavoro (§ 7.4), **prima del primo pezzo pagato**. Poi `audioReleased: true`.

**Fase 2, «trascrivo».** Un pezzo alla volta, in ordine. Gli stati di un pezzo: `cut` → `sending` → `done`, oppure
`uncertain` o `skipped`.

1. **Prima dell'invio:** il pezzo passa a `sending` con un `attemptId` (chiave del lavoro + indice + numero del
   tentativo), e la prenotazione entra nel `BudgetLedger` (`reserve`, `BudgetLedger.kt:44`). Tutte e due stanno nel Room
   di PampAI: la stessa transazione, dove si può.
2. **L'invio:** PampAI segna che la richiesta è partita, come già fa la dettatura con `onDispatch` dentro
   `foregroundSpeech` (`C/assist/dictation/PampaiAssistTranscriber.kt:163`).
3. **La risposta:** i segmenti vanno nella riga del pezzo e la spesa si chiude (`settle` con `RESPONSE_RECEIVED`,
   `BudgetLedger.kt:139`) nella stessa transazione. Il pezzo diventa `done`. Il suo file audio si cancella.

**Il punto di ripresa è la riga `done`.** Un pezzo `done` non si manda mai più: non si paga due volte.

### 5.3 Idempotenza

- **Il lavoro:** la chiave è l'impronta di pacchetto + `jobId`, come le ricevute della dettatura
  (`AiAssistDictation.kt:581`). Rimandarlo non lo fa ripartire.
- **Il pezzo:** `attemptId` unico. Il registro rifiuta un doppione (`DUPLICATE_ATTEMPT`, `BudgetLedger.kt:47`).
- **Il risultato:** uguale a ogni lettura, con lo stesso sha256.
- **Il rilascio e l'annullamento:** si possono ripetere senza effetti.

### 5.4 La spesa incerta

Quando un lavoro riparte e trova un pezzo in `sending`:

- **Prenotato ma mai partito** (l'invio non è stato segnato): si chiude come `NOT_DISPATCHED` (`releaseIfReserved`,
  `BudgetLedger.kt:161–168`). Niente è uscito da PampAI: il pezzo **si riprova da solo**.
- **Partito, senza risposta salvata:** si chiude come `MAY_HAVE_DISPATCHED`, che nel registro diventa `UNCERTAIN`
  (`BudgetLedger.kt:152`). Il pezzo diventa `uncertain` e il lavoro va in `paused` / `uncertain_spend`. **Non si
  rimanda mai da solo.** È la stessa regola della dettatura: con `spent` non riparte da sola (`AiAssistDictation.kt:442`).
- **Lo stesso** per una richiesta che scade dopo aver mandato l'audio.
- **La decisione** arriva con `transcribe_resume(jobId, uncertain = "retry" | "skip")`:
  - `retry` rimanda il pezzo. Può costare due volte: il foglio lo dice.
  - `skip` lascia un buco. Il risultato ha il pezzo con `status: "skipped"` e il suo intervallo. Notes mostra «manca da
    20:00 a 30:00» e può rifare solo quel tratto più tardi (con un lavoro nuovo sul tratto, o con WhisperX).
- **Gli errori con una risposta certa non sono incerti:** 429 → `waiting_quota`; 401 → `not_ready`; lingua rifiutata →
  `failed` / `language_unsupported`; 413 → il pezzo si taglia in due, una volta sola (è un nostro errore di stima).

Dove si prende la decisione (Notes o PampAI) è la domanda 2 del § 9.

### 5.5 L'annullamento

`transcribe_cancel` vale in ogni stato. La richiesta in volo si interrompe (con la disconnessione cooperativa di P-28a).
La sua spesa si chiude per quello che si è visto: se è incerta, resta incerta nei Consumi. Pezzi e risultato parziale si
cancellano; resta la ricevuta `cancelled`. La revoca del consenso fa lo stesso, con `consent_revoked`.

### 5.6 Cosa sta nell'engine e cosa in PampAI

L'engine definisce le interfacce; PampAI le implementa con Room. È lo stesso schema delle ricevute della dettatura:
`AiAssistDictationReceipts` (`AiAssistDictation.kt:594`) implementata da `C/assist/dictation/PampaiAssistDictationReceipts.kt`.
Tutte le interfacce sono **da aggiungere**:

- `AiAssistTranscribeJobs`: i lavori e i pezzi (stato, tagli, risultati dei pezzi, ricevuta). Con una versione in
  memoria per le prove, come `InMemoryAiAssistDictationReceipts`.
- `AiAssistLongTranscriber`: il servizio. Cosa sa fare adesso per un'app (il blocco del § 3.2), l'ammissione del lavoro
  (budget e consenso, dopo la preparazione), la trascrizione di un pezzo con il segnale d'invio, e la domanda «questo
  pezzo è partito?» per il § 5.4.
- `AiAssistTranscribeTemps`: le cartelle per lavoro, con la pulizia per tabella.
- `AiAssistTranscriptionHost`: le parti che PampAI dà all'ospite, come `AiAssistDictationHost`
  (`AiAssistDictation.kt:621`).

**Il testo dei pezzi vive nel database di PampAI fino al rilascio.** Serve per riprendere senza pagare di nuovo. Mai nei
registri; si cancella col lavoro.

---

## 6. La forma dei tempi per parola

### 6.1 Cosa c'è già

- **`engine-transcript`:** `FluidTimedSegment(text, startMillis, endMillis, words, speaker)` e
  `FluidTimedWord(text, startMillis, endMillis)` (`engine-transcript/.../FluidTranscript.kt:186–196`).
  `FluidTranscript.fromSegments` (`:127`) fa i paragrafi e cerca le parole nel testo del segmento, in ordine.
- **Notes:** `RawSegment(startMs, endMs, text, noSpeechProb, avgLogProb, words, speaker)` e
  `RawWord(startMs, endMs, text)` (`N/transcription/TranscriptionProvider.kt:71`, `:94`). Nel database le parole sono
  relative all'inizio della parte (`N/db/Entities.kt:232–239`), con `wordsEstimated` quando sono stimate (`:241–247`).
- **Tutti e due** usano millisecondi interi. Notes oggi chiede a Groq `verbose_json` senza `timestamp_granularities`
  (`N/transcription/GroqWhisperProvider.kt:85`): riceve solo i segmenti, e le parole le stima
  (`TranscriptionProvider.kt:78–85`).

### 6.2 La proposta

Gli stessi nomi di `engine-transcript`, in JSON:

```json
{"version": 1, "jobId": "n7Yq3c0bQ1uW2pZt", "complete": true,
 "durationMillis": 7260000,
 "language": "it", "languageDetected": false,
 "noSpeech": false,
 "timing": "word",
 "text": "Buongiorno a tutti. Oggi parliamo …\n\nRiprendiamo da …",
 "chunks": [
   {"index": 0, "startMillis": 0, "endMillis": 598420, "status": "done",
    "service": "Groq", "model": "whisper-large-v3-turbo", "timing": "word",
    "text": "Buongiorno a tutti. Oggi parliamo …"},
   {"index": 1, "startMillis": 598420, "endMillis": 1201880, "status": "skipped"}
 ],
 "segments": [
   {"chunk": 0, "startMillis": 0, "endMillis": 4180, "text": "Buongiorno a tutti.",
    "noSpeechProb": 0.01, "avgLogProb": -0.21,
    "words": [
      {"text": "Buongiorno", "startMillis": 0, "endMillis": 620},
      {"text": "a", "startMillis": 620, "endMillis": 700},
      {"text": "tutti.", "startMillis": 700, "endMillis": 1340, "confidence": 0.93}
    ]}
 ]}
```

Le regole:

1. **I tempi** sono millisecondi interi (`Long`), **assoluti** dall'inizio del file originale: già cuciti. Sempre
   `startMillis ≤ endMillis`, segmenti in ordine. Se il servizio dà una parola un po' fuori dal suo segmento, PampAI non
   la sposta (non inventa dati). Notes già filtra le parole col punto medio (`N/transcription/VerboseJson.kt:50–51`).
2. **Le parole sono solo quelle che il servizio ha dato.** PampAI non stima mai. Senza parole: `words: []` e il pezzo ha
   `timing: "segment"`. La stima, e il suo segno `wordsEstimated`, restano in Notes, che conosce la provenienza.
3. **`timing`** c'è per ogni pezzo e per il risultato intero (il più debole fra i pezzi). Un ripiego può cambiare
   servizio fra un pezzo e l'altro.
4. **`confidence`** (da 0 a 1) è facoltativa, per parola. Le API di Whisper oggi non la danno (le `words` hanno solo
   parola, inizio e fine): c'è per i servizi che la daranno. **`noSpeechProb` e `avgLogProb`** sono facoltativi, per
   segmento: Notes li usa per scartare le invenzioni (`TranscriptStitcher.kt:101–103`, `HallucinationFilter`).
5. **`text`** è il testo di ogni pezzo **esattamente come il servizio l'ha dato** (il `text` della risposta), uniti con
   `"\n\n"` come fa Notes (`TranscriptStitcher.kt:85–86`). Mai ricostruito dai segmenti. Notes tiene distinti il testo
   attestato e i segmenti coi tempi (`VerboseJson.kt:26–27`).
6. **`language`** in BCP-47. Va normalizzata: la risposta `verbose_json` di Whisper dà il nome della lingua, non il
   codice. `languageDetected` è vero solo se la lingua viene dal servizio.
7. **`speaker`** non c'è: niente separazione delle voci qui.
8. **Niente HTML, niente Markdown.** Il testo grezzo.

### 6.3 I tipi nell'engine

- **Nel ponte** (Kotlin puro, senza interfaccia grafica): `AiAssistTranscriptionResult`, `AiAssistTranscriptionChunk`,
  `AiAssistTimedSegment`, `AiAssistTimedWord`, e il parser che controlla `version`. Da aggiungere.
- **Il convertitore** verso `FluidTimedSegment`, così Notes passa dritta a `FluidTranscript.fromSegments`. Il ponte non
  deve dipendere da `engine-transcript`, che usa Compose (`FluidTranscript.kt:3–4`). Il convertitore sta quindi in
  `engine-transcript`, se l'engine accetta che dipenda dal ponte; altrimenti in Notes (una decina di righe).

---

## 7. Modelli e costi

### 7.1 Cosa danno i servizi

| Servizio | Come lo chiama l'engine oggi | Tempi per parola | Cosa va aggiunto |
|---|---|---|---|
| **Groq** (`whisper-large-v3`, `-turbo`) | multipart, `response_format=json` (`GroqProvider.kt:49–62`) | **Sì.** `verbose_json` con `timestamp_granularities[]` = `word` e/o `segment`, secondo la [documentazione di Groq](https://console.groq.com/docs/speech-to-text) letta il 9/12/2026. La stessa pagina ha un esempio con un commento che dice il contrario («json»): va provato con una chiamata vera prima di chiudere | `verbose_json` + `word` e `segment`; il parser di `segments` e `words`; `language` e `duration` della risposta |
| **OpenRouter** | JSON con `input_audio` in base64, `response_format=json` (`OpenRouterProvider.kt:181–205`) | **Solo per alcuni modelli.** Notes chiede `verbose_json` + `word` per `openai/whisper-1`, `openai/whisper-large-v3`, `openai/whisper-large-v3-turbo`, `microsoft/mai-transcribe-2`, in multipart (`N/transcription/OpenRouterTranscriptionProvider.kt:49`, `:68–82`); per gli altri JSON semplice | l'elenco dei modelli strutturati (da Notes, da riverificare) e la strada multipart che Notes usa già; la strada JSON in base64 non promette tempi |
| **Gemini** | `generateContent` con l'audio in linea e un prompt «verbatim» (`GeminiProvider.kt:201–245`) | **No.** Solo testo. Chiedergli di scrivere i tempi nel testo non è una misura | niente: `timing: "none"` |

- OpenRouter e Gemini leggono tutto il file in memoria (`audio.readBytes()`, `OpenRouterProvider.kt:194`,
  `GeminiProvider.kt:224`). Con pezzi da 4 MB va bene: è un'altra ragione per i pezzi.
- **In `engine-ai`:** `TranscribeOptions` riceve `timestamps` (`none`, `segment`, `word`) e `Transcript` riceve
  `segments`, `durationMillis`, `detectedLanguage`, `servedModel` (`Model.kt:250–252`, `:299`). Campi nuovi con valori
  di serie, senza rompere chi chiama oggi: la dettatura resta su `json`.
- **Mistral** c'è in Notes (`N/transcription/MistralTranscriptionProvider.kt`), non nell'engine (`ProviderId` ha solo
  Groq, Gemini e OpenRouter, `…/ai/provider/ProviderId.kt:9–12`). Fuori da P-10.

### 7.2 Quale servizio per ogni pezzo

- **L'ordine** è quello della voce scelto dalla persona (`ProviderFactory.ordered(Kind.STT)`,
  `…/ai/provider/ProviderFactory.kt:116–123`), lo stesso della dettatura (`PampaiAssistTranscriber.kt:88`). Con
  `timestamps = word` vengono prima i servizi che danno le parole (Groq, poi i modelli strutturati di OpenRouter),
  Gemini per ultimo.
- **Il modello si fissa al primo pezzo** e resta. Cambia solo per un ripiego (quota, chiave), e il cambio si scrive nel
  pezzo.
- **Il ripiego senza parole** solo con `withoutWords = continue`. Altrimenti `paused` / `waiting_quota` finché il primo
  servizio torna.

### 7.3 Con «Solo modelli gratuiti» acceso (di serie)

- `AiFreeOnly` vale **solo per OpenRouter**: Groq e Gemini sono gratuiti fino al tetto del giorno della chiave
  (`…/ai/keys/AiModelStyle.kt:270`).
- Su OpenRouter la trascrizione passa solo con un modello che il catalogo dichiara gratuito (`isFreeStt`,
  `AiModelStyle.kt:300`; catalogo in `ModelCatalog.kt:121–132`). Il provider rifiuta **prima della rete**
  (`FreeOnlyChatProvider.transcribe`, `ProviderFactory.kt:158`).
- **In pratica, con l'interruttore acceso la strada è Groq gratis:** le parole ci sono, ma la chiave ha tetti orari e
  giornalieri di secondi d'audio. Una lezione lunga può fermarsi su `waiting_quota` e ripartire da sola a `eligibleAt`.
- **Prima di accettare**, PampAI controlla che ci sia almeno un servizio usabile. Se no, `not_ready`, come la dettatura
  (`PampaiAssistTranscriber.kt:247`).

### 7.4 Il budget (lato PampAI)

- **Per app, per cartella, per lavoro**, nel `BudgetLedger`. Ogni pezzo è un tentativo con `jobId` e area
  (`AttemptReservation`, `BudgetLedger.kt:16–18`), in sottofondo (`background = true`). Il registro vuole una finestra e
  un'area per il sottofondo (`NO_BACKGROUND_WINDOW`, `SETUP_REQUIRED`, `BudgetLedger.kt:78–80`): le aree della
  trascrizione le crea PampAI nella .5.
- **L'unità.** Il registro conta richieste, gettoni e denaro per gettone (`TariffProof.inputPerToken`,
  `BudgetLedger.kt:10–11`). La trascrizione si paga a secondi d'audio. PampAI deve rappresentarli (per esempio con
  `boundedFeatureCharge`, o un'unità nuova). È lavoro di PampAI; il contratto non cambia.
- **L'ammissione prima di spendere.** Finita la preparazione, la durata vera dà il tetto di spesa dell'intero lavoro. Se
  non sta nel tetto del lavoro: `paused` / `budget` prima del primo pezzo, e decide la persona. Poi ogni pezzo prenota il
  suo.
- **Un prezzo sconosciuto** su un modello a pagamento oggi viene rifiutato se esiste un tetto in denaro
  (`UNTRUSTED_OR_UNBOUNDED_TARIFF`, `BudgetLedger.kt:114`). Cosa fare senza tetto è la domanda 3 del § 9.

---

## 8. Privacy

### 8.1 Cosa non si scrive mai

- **Niente audio e niente testo** nei registri, nei crash, nei `toString` (come `AiAssistDictationRequest.toString`,
  `AiAssistDictation.kt:382–384`). Anche il nome della cartella è contenuto: niente registri.
- **Le notifiche.** L'eventuale notifica di PampAI dice solo «PampAI trascrive per Pampa Notes · pezzo 3 di 12». Niente
  titolo della registrazione, niente cartella, niente testo.
- **Il campanello** porta solo `jobId` e `state`.
- **La ricevuta senza contenuto:** chiave, date, esito, `spent`, numero dei pezzi.

### 8.2 Cosa resta, e per quanto

| Cosa | Dove | Fino a quando |
|---|---|---|
| I pezzi audio (compressi) | `noBackupFilesDir/transcribe/` | appena il pezzo è trascritto |
| L'originale | mai copiato intero | — |
| Il testo dei pezzi | database di PampAI | rilascio, o 7 giorni dopo la fine |
| Il file del risultato | provider `<pampai>.ai.result` | come sopra |
| La ricevuta senza contenuto | database di PampAI | 30 giorni |

Tutto fuori dai backup.

### 8.3 Il consenso per app

- Al primo `transcribe` di Notes, il foglio di PampAI (`AiAssistConsent`, `…/assist/AiAssistConsent.kt:111`) chiede una
  volta: «Pampa Notes può mandare a PampAI le registrazioni da trascrivere. L'audio va al servizio scelto in PampAI.»
  Dice anche che il servizio esterno ha le sue regole, come la dettatura (`AiAssistDictation.kt:539`).
- È una risposta a parte, accanto a quelle dell'app, della pagina e dei file (`AiAssistConsentAnswer(app, page, file)`,
  `AiAssistConsent.kt:92`): uno stato nuovo, `transcribe`. Da aggiungere.
- **La revoca** annulla i lavori dell'app (`consent_revoked`) e cancella pezzi e risultati.

### 8.4 Il testo non si «ripulisce dalle chiavi»

Il testo che esce dal ponte passa da `AiAssistRedaction.scrub` (`…/assist/AiAssistRedaction.kt:31`), contro le chiavi
che un modello potrebbe copiare. Per la trascrizione propongo di **non** applicarlo. È quello che la persona ha detto,
restituito all'app che possiede l'audio, e Notes non riscrive mai il testo pagato. Una chiave dettata ad alta voce non è
una chiave letta da PampAI. Decide l'engine; se lo tiene, deve segnare i segmenti toccati.

### 8.5 La variante di prova (PA-24)

PA-24 spegne le scritture **verso le app vere** (`C/bridge/ProvaWrites.kt`). Qui PampAI **legge** l'audio (una lettura:
D7 la permette) e **consegna** un file all'app che l'ha chiesto, che lo salva da sé. Alla lettera PA-24 non la tocca.
Restano la spesa e l'audio vero che va al servizio. Propongo, come per la modifica delle foto (bozza gemella, § 6.6):

- nella PampAI di prova la trascrizione è **accesa**;
- vale **sempre «Solo gratuiti»**, qualunque cosa dica l'impostazione;
- il foglio del consenso dice «PampAI di prova».

---

## 9. Domande aperte per Alessio

Solo decisioni di prodotto. Le scelte tecniche sono già nei paragrafi sopra.

**1. Quanto può durare una registrazione da trascrivere?**

- A. 4 ore (una lezione lunga).
- **B. 24 ore** — *raccomandata*. Copre le registrazioni vere di Notes da 18–20 ore. La durata si misura prima di
  spendere, e il budget del lavoro fa da freno.
- C. Nessun tetto.

**2. Un pezzo forse pagato senza risposta: dove decide la persona se rifarlo?**

- **A. In Notes** — *raccomandata*. La persona è lì, vede la lezione e il buco. Notes manda la scelta con
  `transcribe_resume`. Il tetto per lavoro in PampAI limita comunque il danno.
- B. In PampAI: una notifica apre un foglio di PampAI. Più sicuro sulla spesa, ma la persona salta da un'app all'altra.

**3. Un modello a pagamento con prezzo sconosciuto, senza un tetto in denaro.**

- **A. Chiedere prima del lavoro** — *raccomandata*. Una volta per lavoro, prima del primo pezzo.
- B. Permettere, come Notes oggi (`unknownAction = ALLOW`, `N/spending/CloudCosts.kt:36`).
- C. Bloccare sempre.

**4. Finita la quota del servizio che dà le parole: aspettare o continuare senza tempi per parola?**

- **A. Aspettare di serie; Notes offre per il singolo lavoro «Continua senza tempi per parola»** — *raccomandata*. Il
  campo `withoutWords` della richiesta. Con «Solo gratuiti» acceso l'attesa può essere di un giorno.
- B. Continuare sempre: il testo arriva prima, e Notes stima le parole che mancano.

**5. Chi mostra la trascrizione in corso fuori dalle app?**

- **A. Notes** (con il Live Update già nel suo piano: `artifacts/ecosistema/f12/pampa-notes.md:383` nel worktree del Fluid Engine); **PampAI solo
  quando Android lo chiede** per il primo piano, con la notifica muta del § 8.1 — *raccomandata*.
- B. Anche PampAI, sempre, con la sua notifica.

---

## 10. Prove che l'engine dovrebbe avere

**Protocollo e policy**

- La capacità c'è solo col 5, con le parti dell'ospite e con lo scope `transcribe`. Un'app senza scope viene rifiutata
  prima di aprire l'URI.
- Lo stesso `jobId` due volte è lo stesso lavoro. Lo stesso `jobId` con un altro file dà `job_conflict`.
- I rifiuti immediati (`queue_full`, `audio_too_large`, `audio_too_long` dichiarato, `not_ready`, `no_space`) non
  aprono l'URI e non spendono.
- Gli eventi restano piccoli (tetto in byte provato), senza testo.

**Audio e URI**

- Un M4A con l'indice in fondo si legge (serve il salto: con una pipe fallirebbe).
- Permesso tolto durante la preparazione → `paused` / `uri_lost`; rinnovo → riprende dall'ultimo pezzo tagliato.
- Rinnovo con un file diverso (peso o impronta) → `failed` / `audio_changed`, nessuna spesa.
- `audioReleased` arriva solo a preparazione finita; dopo, togliere il permesso non ferma il lavoro.

**Taglio e cucitura**

- Un audio di **25 minuti** (oltre i 5 della dettatura) diventa 3 pezzi; tempi in ordine; l'ultima fine coincide con la
  durata entro un fotogramma.
- Un audio sintetico con silenzi noti: i tagli cadono nei silenzi entro ±30 s; nessun pezzo sotto i 60 s, tranne
  l'ultimo.
- Senza sovrapposizione: nessun millisecondo pagato due volte.
- Un pezzo che supera il tetto in byte del servizio non parte; un 413 lo taglia in due una volta.

**Lavoro durevole**

- Il processo ucciso (l'ospite ricreato con le stesse tabelle) in ogni fase: durante la preparazione, fra due pezzi,
  durante l'invio. Riprende; i pezzi `done` non si rimandano (il trascrittore finto conta le chiamate).
- Pezzo in `sending` senza invio segnato → si riprova da solo. Con l'invio segnato → `uncertain_spend`, **nessuna
  seconda chiamata** finché non arriva `transcribe_resume`.
- `retry` rimanda solo quel pezzo; `skip` dà un risultato con il pezzo `skipped` e il suo intervallo.
- 429 con `Retry-After` → `waiting_quota` con `eligibleAt`, e nessun tentativo prima.
- WorkManager: lavoro unico con `KEEP`; riavvio simulato (`WorkManagerTestInitHelper`); un giro che supera il suo tempo
  si rimette in coda e riprende.
- Avvio con cartelle orfane: si tolgono; quelle dei lavori vivi restano.
- Lavoro oltre i 7 giorni → `expired`, file cancellati.

**Annullamento e consenso**

- `transcribe_cancel` in ogni stato, anche due volte. Dopo: cartella vuota, risultato assente, ricevuta `cancelled`.
- Revoca del consenso a lavoro in corso → `cancelled` / `consent_revoked`, tutto cancellato.

**Risultato e formato**

- Lo schema JSON del § 6.2 (con `version`), letto dal parser; sha256 controllato; `file_changed` se un byte cambia.
- Il permesso sul risultato scade dopo 10 minuti e torna a ogni `transcribe_status`; dopo `transcribe_release`,
  `resultGone: true`.
- Il risultato parziale, se c'è: solo pezzi `done`, `complete: false`.
- Il convertitore: `FluidTranscript.fromSegments` sul risultato fa saltare il tocco **alla parola**.
- Nessuna parola inventata: un pezzo da Gemini ha `words: []` e `timing: "none"`; un risultato misto ha `timing` del
  pezzo più debole.

**Modelli**

- Risposte registrate (`verbose_json` di Groq con `words` e `segments`; OpenRouter strutturato; Gemini testo): il parser
  dà segmenti e parole giusti; `language: "italian"` diventa `it`.
- «Solo gratuiti» acceso: un modello OpenRouter a pagamento viene rifiutato prima della rete; Groq passa; nessun
  servizio gratuito → `not_ready`.
- Il ripiego a metà lavoro, con `withoutWords = continue`: il pezzo 3 da un altro servizio, scritto nel pezzo.
- **Una chiamata vera a Groq** (chiave solo dall'ambiente del processo, PA-18) con `timestamp_granularities[]=word`,
  per chiudere il dubbio della documentazione del § 7.1.

**Privacy**

- `toString` di richiesta, lavoro, pezzo e risultato senza testo né nome della cartella.
- La notifica e il campanello senza titolo né testo.

**Sul dispositivo**

- Una lezione vera di 2 ore sull'emulatore con il trascrittore finto (niente spesa); un riavvio dell'emulatore durante la
  preparazione e uno durante la trascrizione.
- Il caso «PampAI non c'è» lato Notes: il cliente dice «Installa PampAI» senza creare l'indirizzo dell'audio.
