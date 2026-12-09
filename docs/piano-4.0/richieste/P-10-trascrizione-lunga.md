# P-10 · La trascrizione lunga: contratto `assist_transcribe` / `ScopeTranscribe` (bozza per la R37)

Bozza del 9/12/2026, scritta dal lato PampAI per il thread del Fluid Engine. Risponde alla domanda dell'engine: «limiti
di durata e dimensione, come il lavoro sopravvive a un riavvio, la forma dei tempi per parola, chi lo chiama». Questa
bozza non cambia codice.

> **Stato (9/12/2026 sera): Allegato B della proposta `proposta-r37-ia.md`, richiesta P-36.** Le decisioni di Alessio
> B1–B7 e C1–C5 (`decisioni-9-12.md`) sono applicate qui sotto e nel § 9. Le parti nuove (il nano con `where = device`,
> il prezzo sconosciuto, la quota dei tempi per parola, le notifiche) sono descritte per intero nella proposta, P-36;
> i servizi cloud in `engine-ai` sono P-37; il nano sul dispositivo è P-38. Dove la proposta dice altro, vale la
> proposta.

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
  Notes non vuole una riscrittura di un modello: non filtra né riscrive mai il testo pagato
  (`N/transcription/TranscriptStitcher.kt:79`). La modalità `clean` del nano non è una riscrittura: è il modello stesso
  che non scrive «ehm» e ripetizioni, e Notes la usa di serie (rilievo Notes 1, § 3.5).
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

- **Chi chiama: Pampa Notes, e solo lei nella R37.** Nella R36 la sua voce nella tabella è `AllScopes + ScopeFile`
  (`…/assist/AiAssistPolicy.kt:153` della R36). La sua coda (`TranscriptionQueueWorker`) chiamerà PampAI al posto di
  Groq, Mistral e OpenRouter (piano di Notes, F12.notes.7). **Deciso il 9/12 (B5): tutto il flusso cloud di
  trascrizione di Notes passa da PampAI**, con Groq, Mistral, tutta la suite di trascrizione di OpenRouter e Gemini; le
  chiavi e il registro delle spese stanno in PampAI. Sul telefono c'è anche **il nano di Cohere**, via PampAI (B3,
  `where = device`, proposta P-36 § 3).
- **Il computer di casa resta in Notes, diretto** (B1, B2): Cohere Transcribe 2 (il full) è il motore di serie del
  companion, WhisperX il ripiego, «chi parla» con pyannote. PampAI non lo chiama mai e non supporta il full.
- **Chi serve: PampAI**, con `AiAssistHost`.
- **PampAI non chiama questo contratto.** È il servizio. Per la sua voce usa `engine-ai` direttamente.
- **Altre app:** nessuna nella R37. Lo scope è per app: aggiungerne una è una riga della tabella.
- Lo scope nuovo è **separato da `ScopeFile`** (`AiAssistPolicy.kt:64`). Notes ha deciso di non mandare file delle chat a
  PampAI, e l'audio di un lavoro non passa da quel trasporto.
- **Il passaggio:** Notes finisce col vecchio percorso i lavori già cominciati, poi passa a PampAI (piano di Notes,
  rischi «Le richieste pagate durante il cambio» e «Le chiavi tolte troppo presto»). **Notes non cancella mai da sola le
  sue chiavi** (rilievo S-15): quando vede PampAI pronta propone all'utente «Usa PampAI e togli le chiavi da Notes», e
  dice cosa succede dopo («Se togli PampAI, dovrai rimettere le chiavi in Notes»). Il blocco `transcribe` del § 3.2, con
  `reason`, serve proprio a vederlo.

**Nell'engine (R37):**

| Pezzo | Cosa contiene |
|---|---|
| Protocollo | la capacità `assist_transcribe`; il blocco `transcribe` (versione 1) nella negoziazione e in `assist_scope`; i sei metodi del § 3.3; gli eventi; i codici d'errore nuovi; i testi IT/EN |
| Policy | `ScopeTranscribe = "transcribe"` in `AiAssistPolicy`; la voce di Notes diventa `AllScopes + ScopeTranscribe` |
| Cliente (Notes) | `AiAssistClient.transcribe`, `transcriptionStatus`, `observeTranscription`, `resumeTranscription`, `cancelTranscription`, `releaseTranscription`, `transcriptions`; l'audio come file rileggibile (§ 3.4); la lettura del risultato con l'impronta e il suo parser (§ 6) |
| Ospite (PampAI) | il lavoro durevole (§ 5): le interfacce della tabella dei lavori, il lavoratore WorkManager, il taglio, la cucitura dei tempi, il provider dei risultati, le scadenze, la pulizia |
| `engine-audio` | il taglio a pezzi: decodifica con `MediaExtractor`/`MediaCodec` come fa già `FluidAudioEnvelopes.decodeWith` (`engine-audio/.../FluidAudioEnvelopes.kt:152`), ricerca del silenzio, ricodifica AAC con `FluidAacWriter` (oggi `internal`, `FluidAudioWriters.kt:149`) |
| `engine-ai` | `transcribe` con segmenti e parole per Groq, OpenRouter (l'elenco di `/audio/transcriptions/models`), Gemini (`gemini-3.5-transcribe`) e Mistral (nuovo), la lingua rilevata, il modello servito (§ 7; proposta P-37) |
| `engine-ai-local` (nuovo) | il nano sul dispositivo: motore, archivio dei modelli, taglio a finestre ≤ 30 s, controlli di batteria e temperatura (proposta P-38) |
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
  "where": ["cloud", "device"],
  "cloud":  {"ready": true, "freeOnly": true, "timestamps": ["word", "segment"],
             "services": [{"service": "Groq", "model": "whisper-large-v3-turbo", "timing": "word",
                           "cost": "free", "vocabulary": true}]},
  "device": {"ready": false, "reason": "model_not_installed", "install": "pampai://modelli/trascrizione",
             "model": "cohere-transcribe-2-nano", "languages": ["it", "en", "…"], "timing": "word",
             "modes": ["verbatim", "clean"]},
  "formats": ["audio/mp4", "audio/aac", "audio/mpeg", "audio/ogg", "audio/flac", "audio/wav", "audio/3gpp", "audio/amr-wb", "audio/webm"],
  "maxBytes": 4294967296,
  "maxDurationMillis": 86400000,
  "currency": "EUR",
  "queue": {"running": 0, "waiting": 1, "maxPerApp": 20}
}
```

- `ready`: c'è almeno una strada usabile adesso (`cloud` o `device`).
- `cloud.services`: i servizi **scelti adesso** in PampAI, nell'ordine, con cosa danno (`timing`: con Groq `word`; dal
  9/12 anche `gemini-3.5-transcribe` dà `word`), il costo e se accettano il vocabolario. Notes sa prima di partire se
  dovrà stimare le parole.
- `cloud.freeOnly`: lo stato dell'interruttore. Non dice niente sui prezzi.
- `device`: il nano (B3). `install` apre il gestore dei modelli in PampAI (proposta P-38). Le 14 lingue del nano sono
  nella proposta, P-36 § 2.
- `currency`: la valuta del registro delle spese di PampAI, per il tetto del lavoro (§ 3.5).
- Nessun nome di chiave, nessuna cifra di spesa.

### 3.3 I metodi

Sei metodi nuovi in `AiAssistHostProvider.call`, dopo **lo stesso cancello** della dettatura: firma, pacchetto dato
dal sistema, tabella, blocco, consenso.

| Metodo | Cosa fa | Somiglia a |
|---|---|---|
| `transcribe` | accetta un lavoro, o restituisce lo stato di quello con lo stesso `jobId` | `dictate` |
| `transcribe_status` | lo stato intero da un `jobId`; se il lavoro è finito, anche il risultato (§ 3.7) | `dictate_status` |
| `transcribe_resume` | riprende un lavoro in pausa: un URI nuovo per `uri_lost`, la decisione per `uncertain_spend` (C2), la scelta per `words_quota` (C4) | nuovo |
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
 "where": "cloud",
 "language": "it",
 "mode": "clean",
 "vocabulary": ["Mazzini", "Statuto albertino"],
 "timestamps": "word",
 "onWordsQuota": "ask",
 "budget": {"key": "f:42", "label": "Storia", "maxMicros": 2000000, "currency": "EUR",
            "onUnknownCharge": "stop"},
 "ui": {"choices": "app", "bell": true},
 "uiLanguage": "it"}
```

- **`where`** (B3, B7): `cloud` (di serie) o `device` (il nano in PampAI). Con `device` e il nano non installato:
  `refused` con `model_not_installed` e il collegamento `install`, prima di leggere l'audio (proposta P-36 § 3).
- **`mode`**: `verbatim` (di serie per le app che non lo dicono) o `clean`. Notes lo manda sempre, e di serie `clean`
  (piano di Notes, T-08; rilievo Notes 1). Vale col nano e coi servizi cloud che hanno le due modalità.
- **`language`**: anche `auto`, solo per un servizio con `auto: true`. Il risultato dice `languageSource`: `service`,
  `requested`, `detected_text` (ricavata dal testo, sul telefono, con `TextClassifier.detectLanguage` di Android) o
  `unknown` (rilievo Notes 2; il nano non restituisce la lingua).
- **`ui`**: `choices` (`app` o `pampai`) e `bell` (proposta P-36 § 4).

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
  Va **solo ai servizi che lo accettano** (`vocabulary` nel blocco): il nano non lo accetta, e `gemini-3.5-transcribe`
  non lo accetta insieme ai tempi per parola. Lì il vocabolario passa dopo, con la correzione di Aria (proposta P-40).
- **`timestamps`**: `word` (di serie), `segment` o `none`.
- **`onWordsQuota`** (C4, al posto di `withoutWords`): cosa fare se il servizio che dà le parole finisce la quota.
  `ask` (di serie): il lavoro va in `paused` / `words_quota` con le scelte, e **Notes** fa scegliere l'utente (dentro
  l'app se è aperta, altrimenti con una notifica del telefono); `wait` aspetta; `continue_without_words` passa a un
  servizio senza parole (un nome solo, uguale alla scelta; rilievo R-20). La risposta torna con
  `transcribe_resume(jobId, words = …)` (proposta P-36 § 7).
- **`budget`**: la chiave della cartella (opaca e stabile) e il suo nome, mostrato solo nei Consumi di PampAI. Dal 9/12
  (B5) anche **il tetto di questo lavoro**: `maxMicros` in micro-unità della valuta `currency` del blocco. Una valuta
  diversa dà `refused` con `budget_invalid`. Vale il più basso fra il tetto del lavoro, quello della cartella e quello
  dell'app. Tutto facoltativo: senza, vale il budget dell'app.
- **`budget.onUnknownCharge`** (Notes, 9/12; in Notes `on_unknown_charge`): `stop` (di serie) o `continue`, cosa fare
  con un pezzo forse pagato. È la regola del `SpendingLedger.check` di Notes (§ 5.4).
- **`ui.choices`** (Notes, 9/12): `app` se l'app mostra da sé le scelte all'utente (Notes), `pampai` (di serie) se le
  deve mostrare PampAI. Con `app` PampAI non mette notifiche per le pause che aspettano una scelta: le annuncia col
  campanello (§ 3.8) e con lo stato `needsChoice` (§ 3.6). Il sì a una spesa (`price_confirm`) resta comunque nel foglio
  di PampAI (proposta P-36 § 4).
- **Niente pulizia, niente stile.** Non c'è un campo `style`. PampAI restituisce quello che il servizio ha dato, senza
  filtri. I filtri, se li vuole, li fa Notes (`HallucinationFilter`).
- **Niente «chi parla».** La separazione delle voci resta a WhisperX, in Notes.

**La risposta immediata:** `started` (con lo stato) oppure `refused` con un codice, **prima di leggere o spendere**:
consenso mancante, scope mancante, PampAI non pronta (`not_ready`, esiste già), coda piena (`queue_full`), file troppo
grande (`audio_too_large`), durata dichiarata oltre il tetto (`audio_too_long`, esiste già,
`…/assist/AiAssistModel.kt:539`), formato non leggibile (`audio_unreadable`, `:542`), spazio insufficiente
(`no_space`), tetto del lavoro in un'altra valuta (`budget_invalid`), prezzo sconosciuto con un tetto in denaro e
nessun altro servizio dal prezzo noto (`price_unknown_with_cap`, proposta P-36 § 6). Con `where = device` anche
`model_not_installed` (con `install`), `device_unsupported`, `foreground_not_allowed`, `language_unsupported`.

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
| `paused` | `price_confirm` | C3: un modello a pagamento col prezzo sconosciuto e nessun tetto in denaro. Si chiede **all'accettazione**, anche se il lavoro è in coda, con l'evento `confirm` e il foglio di PampAI (con «Non chiedere più») | il sì in PampAI; il no chiude con `cancelled` / `price_refused`, senza spesa |
| `paused` | `words_quota` | C4: il servizio con le parole ha finito la quota; `choices` fra `wait`, `continue_without_words`, **`device`** («Trascrivi qui col nano», solo col nano installato, Notes 9/12) e `other_service`; `eligibleAt`, `fallback` | `transcribe_resume` con `words` |
| `paused` | `charge_unresolved` | un altro lavoro a pagamento della stessa app ha un pezzo forse pagato, con `onUnknownCharge = stop` (§ 5.4) | da solo, quando quel pezzo si chiarisce |
| `paused` | `battery`, `thermal`, `device_busy`, `device_time_limit`, `waiting_foreground`, `model_not_installed` | solo con `where = device` (proposta P-36 § 3) | da soli `battery`, `thermal`, `device_busy`; al tocco in Notes `device_time_limit` e `waiting_foreground`; dopo l'installazione `model_not_installed` |
| `done` | — | il risultato è pronto (§ 3.7) | `transcribe_release` |
| `failed` | il codice | `audio_unreadable`, `audio_changed`, `audio_too_long`, `language_unsupported`, `expired`, `failed` | — |
| `cancelled` | `by_app`, `consent_revoked`, `price_refused` | — | — |

- **Le pause che aspettano la persona** (`uncertain_spend`, `price_confirm`, `key_billing`, `words_quota`,
  `waiting_foreground`, `device_time_limit`) hanno nello stato `needsChoice: true`, `choices` e `answerIn` (`app`: si
  risponde con `transcribe_resume` o con un tocco in Notes; `pampai`: nel foglio di PampAI, con `confirmUri`), e
  `position` se il lavoro è ancora in coda. Proposta, P-36 § 4.
- `paused` / **`key_billing`**: l'utente non ha mai detto se la chiave Gemini o Groq ha la fatturazione (`unknown`) e il
  lavoro è lungo: PampAI chiede, **prima del primo pezzo** su quella chiave e **senza spendere** (decisioni G3 e H5,
  proposta P-36 § 6). Esce con la risposta nel foglio di PampAI: «no» riparte con la regola di oggi; «sì» e **«Non lo
  so»** (H5) contano a pagamento (stima e conferma), e con «Solo gratuiti» acceso il lavoro passa a un altro servizio
  gratuito.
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
- **`receipt`**: `spent`, `cost` (`free`, `paid` o `unknown`), il numero dei pezzi, e **le cifre** della spesa dell'app:
  `spentMicros`, `uncertainMicros`, `currency` (rilievo S-12: è la spesa dell'app che l'ha generata; prima c'era «mai
  cifre»). La stima prima di partire: `transcribe_estimate`; la cartella: `budget_status` (proposta P-36 § 9).
- **Il risultato parziale, nella v1** (deciso, verifica del giro 2, V2-7 e V2-15). `transcribe_status(partial = true)`
  durante `transcribing` dà lo stesso file con i soli pezzi finiti e `complete: false`, **al più una volta al minuto**
  per lavoro (oltre, torna l'ultimo file fatto). Notes mostra la lezione mentre arriva, come già fa col computer di casa
  (`PARTIAL`, `N/transcription/TranscriptionProvider.kt:255`). È lo stesso file che serve a `expired` (§ 4).

### 3.8 Riprendere a leggere lo stato dopo un arresto

- **Notes fermata.** Notes ha il `jobId` nel suo database, scritto prima di chiamare `transcribe`. La sua coda è un
  lavoro WorkManager: riparte anche dopo un riavvio del telefono. Chiama `transcribe_status(jobId)`; se ha perso la riga,
  `transcribe_list`.
- **PampAI fermata.** Il lavoro sta nel database di PampAI e nella coda di WorkManager: riparte da solo (§ 5.1). Una
  chiamata di Notes nel frattempo sveglia il processo di PampAI (è un provider) e trova la risposta nel database.
- **Tutte e due, o il telefono riavviato.** Lo stesso. In più l'URI può essersi perso: se PampAI stava ancora
  preparando, lo stato è `paused` / `uri_lost` e Notes rinnova.
- **Il campanello: obbligatorio con `ui.choices = app`** (rilievo R-10; proposta P-36 § 4). Quando il lavoro finisce,
  o si ferma su una pausa che chiede la persona (`budget`, `uncertain_spend`, `uri_lost`, `words_quota`,
  `price_confirm`, `key_billing`, `charge_unresolved`, `waiting_foreground`, `device_time_limit`,
  `model_not_installed`), PampAI manda un broadcast **esplicito** al solo pacchetto dell'app (`setPackage`), protetto da
  un permesso di firma. Dentro solo `jobId` e `state`. L'app si sveglia e legge lo stato. Un'app che lo riceve lo dice
  con `ui.bell: true`; **`ui.choices = app` vale solo con `ui.bell: true`**, altrimenti PampAI fa come con `pampai`. In
  più la riserva: se una pausa con `needsChoice` non viene letta entro un'ora di schermo acceso, PampAI mette **una** sua
  notifica. Senza `ui.choices = app` il campanello resta facoltativo, e l'app controlla col suo lavoratore a intervalli
  crescenti. Va aggiunto: oggi il ponte non ha niente del genere.

---

## 4. Limiti

| Cosa | Valore proposto | Perché |
|---|---|---|
| Durata massima di un lavoro | **24 ore** (deciso il 9/12, C1) | Notes ha registrazioni vere di 18–20 ore («Napoli 18h», `N/transcription/HallucinationFilter.kt:6–7`). La durata vera si misura prima di spendere (§ 5.2) |
| Dimensione massima del file | **4 GiB** | Il tetto vero è la durata; la dimensione è una difesa. Un M4A a 256 kbps di 20 ore pesa circa 2,3 GB. PampAI legge dal descrittore, non in memoria |
| Formati in ingresso | M4A/AAC, MP3, OGG/Opus, FLAC, WAV, AMR (3GPP), WebM audio | Quelli che `MediaExtractor` decodifica. Niente video nella versione 1 |
| Durata di un pezzo | **10 minuti** di obiettivo, taglio nel punto più silenzioso entro ±30 s, al minimo 60 s | Come Notes oggi: 10 minuti di serie (`N/settings/PampaSettingsStore.kt:55`), finestra di 30 s e minimo di 60 s (`N/audio/ChunkPlanner.kt:51–52`) |
| Sovrapposizione | **nessuna** | Notes in cloud non sovrappone (`N/transcription/TranscriptionRunner.kt:774`). Sovrapporre vuol dire pagare due volte lo stesso audio e scegliere fra due versioni dello stesso testo |
| Formato dei pezzi | AAC-LC mono 16 kHz a 48 kbps in M4A (circa 6,2 KB/s): 10 minuti ≈ 3,7 MB | Come Notes (`ChunkPlanner.kt:237`). Sta sotto i 25 MB di Groq gratis (`N/transcription/GroqWhisperProvider.kt:113`) e di OpenRouter (`N/transcription/OpenRouterTranscriptionProvider.kt:65`). Un pezzo non supera il 90% del tetto del servizio (`ChunkPlanner.kt:266`); WAV solo per un servizio che legge solo WAV |
| Cucitura dei tempi | tempo nel pezzo + inizio del pezzo nel file originale | Come `stitchCloud` di Notes (`TranscriptStitcher.kt:80–95`). L'inizio del pezzo è il tempo vero del taglio (dal decodificatore), non una stima. Niente confronto di testi |
| Lavori per app | 1 al lavoro, al più 20 in coda (`queue_full`) | Notes manda comunque una parte alla volta |
| Lavori in tutto | 1 al lavoro in tutta PampAI; un pezzo alla volta per lavoro. **Un lavoro in pausa per attesa o per scelta cede il posto** al successivo (rilievo S-10) | Le quote dei servizi sono della chiave, non dell'app |
| Tempo di una richiesta | 5 minuti | Come Notes per Groq (`GroqWhisperProvider.kt:130`) |
| Preparazione ferma | 2 minuti senza avanzare | L'URI non si apre → `uri_lost`; altrimenti un nuovo giro |
| Vita di un lavoro | **7 giorni dall'ultimo avanzamento** (`expiresAt` nello stato, si sposta a ogni pezzo finito; rilievo S-10) | Poi `expired`: niente più spesa, pezzi audio cancellati, **ma il testo dei pezzi `done` si consegna come risultato parziale** (`complete: false`): è già pagato |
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

**Fase 1, «preparo» (costa zero).** PampAI legge dall'URI, decodifica, trova i tagli, ricodifica i pezzi. **Si fa
all'accettazione, anche se il lavoro aspetta in coda per la trascrizione** (una preparazione alla volta; rilievo S-9,
proposta P-31b): così l'indirizzo dell'audio serve poco e subito, e un lavoro in coda per ore non finisce in `uri_lost`.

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
  (`BudgetLedger.kt:152`). Il pezzo diventa `uncertain`; cosa fa il lavoro lo dice **la regola di Notes**
  (`budget.onUnknownCharge`, più sotto e proposta P-36 § 5): con `stop` va in `paused` / `uncertain_spend`, con
  `continue` va avanti col pezzo `unresolved` (rilievo R-20). **Non si rimanda mai da solo.** È la stessa regola della dettatura: con `spent` non riparte da sola (`AiAssistDictation.kt:442`).
- **Lo stesso** per una richiesta che scade dopo aver mandato l'audio.
- **La decisione** arriva con `transcribe_resume(jobId, uncertain = "retry" | "skip")`:
  - `retry` rimanda il pezzo. Può costare due volte: il foglio lo dice.
  - `skip` lascia un buco. Il risultato ha il pezzo con `status: "skipped"` e il suo intervallo. Notes mostra «manca da
    20:00 a 30:00» e può rifare solo quel tratto più tardi (con un lavoro nuovo sul tratto, o con WhisperX).
- **Gli errori con una risposta certa non sono incerti:** 429 → `waiting_quota`; 401 → `not_ready`; lingua rifiutata →
  `failed` / `language_unsupported`; 413 → il pezzo si taglia in due, una volta sola (è un nostro errore di stima).

**Deciso il 9/12 (C2): la decisione si prende in Notes**, che la passa a PampAI con `transcribe_resume`.

**La regola di Notes per ogni lavoro** (9/12, `budget.onUnknownCharge`, dal suo `SpendingLedger.check`, errore
`cloud_charge_unresolved`):

- **`stop`** (Notes lo manda quando c'è un tetto): il pezzo **resta contato come speso**; il lavoro va in `paused` /
  `uncertain_spend`; **anche gli altri lavori a pagamento dell'app si fermano** (`paused` / `charge_unresolved`) finché
  non si chiarisce; quelli gratuiti e `device` vanno avanti. Niente si rimanda da solo.
- **`continue`** (senza tetto): il lavoro va avanti coi pezzi dopo; il pezzo resta nel risultato con
  `status: "unresolved"` e il suo intervallo, e conta in `receipt.uncertainChunks`. Niente si rimanda da solo; Notes lo
  rifà più tardi con un lavoro nuovo sul tratto.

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
4. **`confidence`** (da 0 a 1) è **facoltativa**, per parola (rilievo Notes 8: sì, facoltativa; i segmenti del computer
   di casa non ce l'hanno, e non serve). Le API di Whisper oggi non la danno (le `words` hanno solo
   parola, inizio e fine): c'è per i servizi che la daranno. **`noSpeechProb` e `avgLogProb`** sono facoltativi, per
   segmento: Notes li usa per scartare le invenzioni (`TranscriptStitcher.kt:101–103`, `HallucinationFilter`).
5. **`text`** è il testo di ogni pezzo **esattamente come il servizio l'ha dato** (il `text` della risposta), uniti con
   `"\n\n"` come fa Notes (`TranscriptStitcher.kt:85–86`). Mai ricostruito dai segmenti. Notes tiene distinti il testo
   attestato e i segmenti coi tempi (`VerboseJson.kt:26–27`).
6. **`language`** in BCP-47. Va normalizzata: la risposta `verbose_json` di Whisper dà il nome della lingua, non il
   codice. `languageDetected` è vero solo se la lingua viene dal servizio; `languageSource` dice da dove viene
   (`service`, `requested`, `detected_text`, `unknown`).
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
| **OpenRouter** | JSON con `input_audio` in base64, `response_format=json` (`OpenRouterProvider.kt:181–205`) | **22 modelli su 36** il 9/12, letti da `/api/v1/audio/transcriptions/models`: i Whisper, `cohere/transcribe-2` e `-nano`, `microsoft/mai-transcribe-2` e `-2.5`, i Voxtral `transcribe-3-0`, `elevenlabs/scribe-v2`, `nvidia/parakeet-tdt-0.6b-v3` e altri. Nessuno è `:free`; i prezzi non sono nell'elenco | l'elenco giusto (oggi il catalogo li cerca in `/models` per nome, `ModelCatalog.kt:121`), `timing` per modello, la strada multipart (25 MB) che Notes usa già, `usage.cost` per la ricevuta (proposta P-37) |
| **Gemini** | `generateContent` con l'audio in linea e un prompt «verbatim» (`GeminiProvider.kt:201–245`) | **Sì, dal modello di trascrizione** `gemini-3.5-transcribe` (documentazione del 9/12): `word_info` con `start_offset` ed `end_offset`; gratuito nel livello gratuito; con i tempi al più 30 minuti per richiesta e niente `custom_vocabulary`. I modelli di chat restano senza tempi | la chiamata a `gemini-3.5-transcribe` con `timestamp_granularities: ["word"]` e il suo parser (proposta P-37) |

- OpenRouter e Gemini leggono tutto il file in memoria (`audio.readBytes()`, `OpenRouterProvider.kt:194`,
  `GeminiProvider.kt:224`). Con pezzi da 4 MB va bene: è un'altra ragione per i pezzi.
- **In `engine-ai`:** `TranscribeOptions` riceve `timestamps` (`none`, `segment`, `word`) e `Transcript` riceve
  `segments`, `durationMillis`, `detectedLanguage`, `servedModel` (`Model.kt:250–252`, `:299`). Campi nuovi con valori
  di serie, senza rompere chi chiama oggi: la dettatura resta su `json`.
- **Mistral** c'è in Notes (`N/transcription/MistralTranscriptionProvider.kt`), non nell'engine (`ProviderId` ha solo
  Groq, Gemini e OpenRouter, `…/ai/provider/ProviderId.kt:9–12`). **Dal 9/12 (B5) entra**: un `ProviderId` nuovo per la
  trascrizione (proposta P-37). Il 9/12 `voxtral-mini-transcribe-3` dà solo i segmenti (`timing: "segment"`).

### 7.2 Quale servizio per ogni pezzo

- **L'ordine** è quello della voce scelto dalla persona (`ProviderFactory.ordered(Kind.STT)`,
  `…/ai/provider/ProviderFactory.kt:116–123`), lo stesso della dettatura (`PampaiAssistTranscriber.kt:88`). Con
  `timestamps = word` vengono prima i servizi che danno le parole (Groq, `gemini-3.5-transcribe`, i modelli di
  OpenRouter con le parole), poi quelli coi soli segmenti (Mistral), poi gli altri.
- **Il modello si fissa al primo pezzo** e resta. Cambia solo per un ripiego (quota, chiave), e il cambio si scrive nel
  pezzo.
- **Il ripiego senza parole** solo con `onWordsQuota = continue_without_words`, o con la scelta della persona dopo `words_quota`
  (C4). Con `wait`, `paused` / `waiting_quota` finché il primo servizio torna.

### 7.3 Con «Solo modelli gratuiti» acceso (di serie)

- Oggi `AiFreeOnly` vale **solo per OpenRouter**: Groq e Gemini sono gratuiti fino al tetto del giorno della chiave
  (`…/ai/keys/AiModelStyle.kt:270`). **Dal 9/12 (decisione G3, rilievo R-4)** per i lavori lunghi conta anche la
  fatturazione della chiave, che l'utente dice una volta in «Chiavi»: una chiave Groq o Gemini **con** fatturazione conta
  a pagamento (stima, tetto, conferma; con «Solo gratuiti» acceso PampAI usa altri servizi gratuiti); **senza** vale la
  regola di oggi; **«Non lo so»** conta **come con** fatturazione finché l'utente non lo dice (decisione H5); **mai
  detto** fa chiedere PampAI al primo lavoro lungo (`key_billing`). La tabella degli stati è nel pezzo comune P-31c
  della proposta.
- Su OpenRouter la trascrizione passa solo con un modello che il catalogo dichiara gratuito (`isFreeStt`,
  `AiModelStyle.kt:300`; catalogo in `ModelCatalog.kt:121–132`). Il provider rifiuta **prima della rete**
  (`FreeOnlyChatProvider.transcribe`, `ProviderFactory.kt:158`).
- **In pratica, con l'interruttore acceso le strade sono Groq gratis e `gemini-3.5-transcribe` nel livello gratuito**
  (tutti e due con le parole, il 9/12). Su OpenRouter **nessun** modello di trascrizione è `:free`; Mistral conta a
  pagamento finché non si verifica un suo livello gratuito. Le chiavi gratuite hanno tetti orari e giornalieri: una
  lezione lunga può fermarsi su `words_quota` o `waiting_quota` e ripartire (C4).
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
  (`UNTRUSTED_OR_UNBOUNDED_TARIFF`, `BudgetLedger.kt:114`). **Senza tetto, deciso il 9/12 (C3): PampAI chiede prima**,
  una volta per lavoro, **anche per i lavori in coda** (si chiede quando il lavoro viene accettato, perché lì l'utente
  c'è), con l'opzione **«Non chiedere più»** per l'app. Stato `paused` / `price_confirm`, l'evento `confirm` e il
  foglio di PampAI (proposta P-36 § 4). Il caso è frequente: l'elenco delle trascrizioni di OpenRouter non porta i
  prezzi.
- **Dal 9/12 (B5) il lavoro può portare il suo tetto** in denaro (`budget.maxMicros`, § 3.5).
- **Prezzo sconosciuto con un tetto** (rilievo R-5): il registro lo rifiuterebbe (`BudgetLedger.kt:114`). Quindi
  all'accettazione i servizi dal prezzo sconosciuto si saltano e il lavoro usa il primo con un prezzo noto; se non ce
  n'è nessuno, `refused` con `price_unknown_with_cap`, prima di leggere l'audio. `usage.cost` di ogni risposta di
  OpenRouter va nel registro: dopo il primo pezzo il prezzo diventa noto (proposta P-36 § 6, P-37).
- **La fatturazione delle chiavi** (decisioni G3 e H5): in «Chiavi» l'utente dice se la chiave Gemini o Groq ha la
  fatturazione; «sì» e «Non lo so» contano a pagamento per i lavori lunghi, «no» tiene la regola di oggi, e se non l'ha
  mai detto PampAI chiede al primo lavoro lungo (§ 7.3).
- La R36 ha messo la trascrizione dentro l'ammissione di `ProviderWireAttempt` (`beginTranscription`,
  `…/ai/provider/ProviderAttemptLifecycle.kt:150`): la prenotazione per pezzo parte da lì.

---

## 8. Privacy

### 8.1 Cosa non si scrive mai

- **Niente audio e niente testo** nei registri, nei crash, nei `toString` (come `AiAssistDictationRequest.toString`,
  `AiAssistDictation.kt:382–384`). Anche il nome della cartella è contenuto: niente registri.
- **Le notifiche (deciso il 9/12, C5).** L'avanzamento lo mostra **Notes**. PampAI mostra **solo la notifica muta**
  che Android pretende per il servizio in primo piano: «PampAI trascrive per Pampa Notes». Niente titolo della
  registrazione, niente cartella, niente numero dei pezzi, niente testo. Le scelte di C2 e C4 le fa vedere Notes.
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
Restano la spesa e l'audio vero che va al servizio. **Deciso da Alessio il 9/12 (E7): come la PampAI vera**, come per le
foto (A6, bozza gemella, § 6.6):

- nella PampAI di prova la trascrizione è **accesa**, con le impostazioni dell'utente;
- il foglio del consenso dice «PampAI di prova»;
- **le prove di trascrizione usano modelli gratuiti** (Groq, `gemini-3.5-transcribe` nel livello gratuito, il nano):
  «per il testo non dovrebbe davvero cambiare se selezioniamo a pagamento o gratuito». Le sole prove a pagamento sono
  quelle delle foto, con Gemini.

---

## 9. Decisioni (Alessio, 9/12/2026)

Le domande di questa bozza sono **chiuse** (`decisioni-9-12.md`, C1–C5, più B5–B7 dette a Notes). Sono già nei
paragrafi qui sopra e nella proposta (P-36):

| # | Domanda | Decisione | Dove |
|---|---|---|---|
| C1 | Durata massima | **24 ore** | § 4 |
| C2 | Pezzo forse pagato senza risposta | si decide **in Notes**, che passa la scelta a PampAI | § 5.4 (`transcribe_resume`) |
| C3 | Prezzo sconosciuto senza tetto | **chiede prima**, una volta per lavoro, anche per i lavori in coda, con «Non chiedere più» (G2: resta anche senza tetto, col foglio chiaro e l'impostazione da spegnere) | § 3.6 (`price_confirm`), § 7.4; proposta P-36 § 6 |
| C4 | Finita la quota del servizio con le parole | **una notifica che fa scegliere** (dentro l'app se è aperta, altrimenti del telefono) | § 3.5 (`onWordsQuota`), § 3.6 (`words_quota`); proposta P-36 § 7 |
| C5 | Chi mostra l'avanzamento | **Notes**; PampAI solo la notifica muta quando Android la pretende | § 8.1; proposta P-36 § 8 |
| B5 | Il cloud di Notes | tutto da PampAI: Groq, Mistral, OpenRouter, Gemini; chiavi e spese in PampAI; `budget` per lavoro | § 2, § 3.5, § 7; proposta P-37 |
| B6 | Correzione con Aria | spenta di serie; solo sostituzioni `{segmento, da, a}` | proposta P-40 |
| B7 | «Su questo dispositivo» | il nano via PampAI; «Trascrivi qui» parte solo al tocco | § 3.5 (`where`); proposta P-36 § 3 |
| E7 | La variante di prova | come la vera; le prove di trascrizione con modelli gratuiti | § 8.5 |
| Notes 9/12 | Pezzo forse pagato, terza scelta col nano, chi mostra le scelte, avvertenze sul nano | `budget.onUnknownCharge`, `device` fra le scelte di `words_quota`, `ui.choices` e `needsChoice`, tokenizer dei tempi e silenzio in testa | § 3.5, § 3.6, § 5.4; proposta P-36, P-38 |

Nessuna domanda resta aperta.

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
- Lavoro fermo oltre 7 giorni **dall'ultimo avanzamento** → `expired`: pezzi audio cancellati, **risultato parziale
  consegnato** (`complete: false`, gli intervalli mancanti segnati); un lavoro che avanza non scade (rilievo S-10).

**Annullamento e consenso**

- `transcribe_cancel` in ogni stato, anche due volte. Dopo: cartella vuota, risultato assente, ricevuta `cancelled`.
- Revoca del consenso a lavoro in corso → `cancelled` / `consent_revoked`, tutto cancellato.

**Risultato e formato**

- Lo schema JSON del § 6.2 (con `version`), letto dal parser; sha256 controllato; `file_changed` se un byte cambia.
- Il permesso sul risultato scade dopo 10 minuti e torna a ogni `transcribe_status`; dopo `transcribe_release`,
  `resultGone: true`.
- Il risultato parziale, se c'è: solo pezzi `done`, `complete: false`.
- Il convertitore: `FluidTranscript.fromSegments` sul risultato fa saltare il tocco **alla parola**.
- Nessuna parola inventata: un pezzo da un modello di chat di Gemini (il ripiego di oggi) ha `words: []` e
  `timing: "none"`; un pezzo da Mistral ha `timing: "segment"`; un risultato misto ha `timing` del pezzo più debole.

**Modelli**

- Risposte registrate (`verbose_json` di Groq con `words` e `segments`; OpenRouter strutturato; `gemini-3.5-transcribe`
  con `word_info`; Mistral coi segmenti): il parser dà segmenti e parole giusti; `language: "italian"` diventa `it`.
- «Solo gratuiti» acceso: un modello OpenRouter a pagamento viene rifiutato prima della rete; Groq e
  `gemini-3.5-transcribe` passano; nessun servizio gratuito → `not_ready`.
- Il ripiego a metà lavoro, con `onWordsQuota = continue_without_words`: il pezzo 3 da un altro servizio, scritto nel
  pezzo.
- **Una chiamata vera a Groq** (chiave solo dall'ambiente del processo, PA-18) con `timestamp_granularities[]=word`,
  per chiudere il dubbio della documentazione del § 7.1.

**Privacy**

- `toString` di richiesta, lavoro, pezzo e risultato senza testo né nome della cartella.
- La notifica e il campanello senza titolo né testo.

**Sul dispositivo**

- Una lezione vera di 2 ore sull'emulatore con il trascrittore finto (niente spesa); un riavvio dell'emulatore durante la
  preparazione e uno durante la trascrizione.
- Il caso «PampAI non c'è» lato Notes: il cliente dice «Installa PampAI» senza creare l'indirizzo dell'audio.

**Le decisioni del 9/12** (le prove complete sono nella proposta, P-36 § 15 e P-37)

- `where = device` senza il nano: `model_not_installed` con `install`, senza aprire l'URI; con il nano, zero chiamate
  di rete in tutto il lavoro.
- C3: `price_confirm` all'accettazione anche per un lavoro in coda; nessuna spesa prima del sì; il no dà `cancelled` /
  `price_refused`; «Non chiedere più» vale per i lavori dopo.
- C4: 429 del servizio con le parole e `onWordsQuota = ask` dà `words_quota` con le scelte; ogni scelta fa la cosa
  giusta; nessuna notifica di PampAI.
- C5: la notifica del servizio in primo piano non ha titolo, cartella né numeri.
- B5: `budget.maxMicros` più basso del tetto della cartella vince; una valuta sbagliata dà `budget_invalid`.
- Notes 9/12: `onUnknownCharge = stop` ferma anche gli altri lavori a pagamento dell'app (`charge_unresolved`) e zero
  rinvii; `continue` finisce `done` col pezzo `unresolved`; con `ui.choices = app` PampAI non mette notifiche per le
  scelte; `device` compare fra le scelte di `words_quota` solo col nano installato.
