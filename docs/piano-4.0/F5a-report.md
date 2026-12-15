# F12.pampai.5a · La trascrizione lunga per Pampa Notes (il motore) — report

Ramo `f12/5a-trascrizione` (da `main@5c15c529`), engine `2f13ea06` (non toccato, `git -C engine status` vuoto).

> Le sezioni 1–9 documentano la prima consegna. Per il comportamento attuale, lo schema aggiornato,
> gli esiti e i limiti residui valgono **Correzioni giro 1** e **Ritocchi giro 2** in fondo.

## 1. Commit

| Commit | Contenuto |
|---|---|
| `12233a8` | Room v16: le sei tabelle nuove, `AutoMigration(15, 16)`, `16.json`, prova 15 → 16 con righe inventate e copia `pampai.db.v15-backup` |
| `399428b` | L'ospite della trascrizione coi pezzi di PampAI (lavori, registro delle spese, indice dei risultati, stato delle chiavi, trascrittore lungo, preparatore, codec Android, eventi, lavoratore WorkManager, provider dei risultati) e le prove di core-assistant |
| `9b26207` | I fogli delle scelte (`TranscribeChoices` + `TranscribeChoiceActivity`), il copione a pezzi del servizio finto, le prove dell'app |
| `b3355eb` | Il preparatore rifiuta un file di peso diverso al rinnovo (`audio_changed`), con la prova rafforzata |
| (questo) | Questo report |

## 2. Cosa c'è, e come è provato

### 2.1 L'ospite (brief § 1)
- `PampaiAssistHosting` passa ad `AiAssistHost` l'`AiAssistTranscriptionHost` dell'engine (`parts`) e il registro dei
  risultati (`results`). Nasce **solo a dati usabili** (attende al più 4 s l'avvio dei dati, mai sul filo principale;
  se l'ospite si costruisse sul filo principale la nascita della trascrizione passa su `Dispatchers.IO`): alla nascita
  l'engine legge subito i lavori, riconcilia i risultati e pulisce i temporanei, e con un elenco vuoto per errore
  cancellerebbe tutto. Se la nascita fallisce, l'ospite nasce come prima, senza `assist_transcribe`.
- `assist_scope` offre `transcribe` con `where: ["cloud"]`; nessun `AiAssistDeviceTranscriber` (niente `device`, è della
  .28). Prova: `TranscribeConsentTest.scopeOffersTranscribeFromCloudOnly`.
- **Trascrittore lungo** (`PampaiLongTranscriber`): i servizi di P-37 nell'ordine di «Voce» (`ProviderFactory.ordered(STT)`
  → `sttOrder`), un servizio per fornitore col modello di voce scelto, «Solo modelli gratuiti» dalle impostazioni. Il
  costo è quello **del modello** (`TranscriptionModels.cost`); per Gemini e Groq la fatturazione della chiave va in
  `billing` e la domanda la fa l'engine. **Nessun prezzo nel codice**: un modello a pagamento ha la tariffa osservata nel
  registro delle spese (ultimi 5 pezzi con costo attestato), altrimenti è «prezzo sconosciuto». Una richiesta per pezzo
  con `ProviderExecutionContext` (l'`attemptId` dell'engine) e `ProviderTransportStart` (il segno di partenza);
  diniego locale → `AiAssistNotDispatched`; dopo la partenza: 429 → `refused(429, eligibleAt)`, 401/400/413 → rifiuto,
  rete o tempo scaduto → **esito economico incerto**, 2xx illeggibile → risposta (gratis 0, altrimenti costo attestato).
- **Preparatore** (`PampaiTranscribeTemps` + `AndroidTranscribeCodec`): pezzi di circa 10 minuti tagliati sul silenzio
  più vicino (±30 s, almeno 60 s salvo l'ultimo), M4A AAC-LC mono 16 kHz 48 kbps in `noBackupFilesDir/transcribe/<impronta>/`,
  checkpoint cumulativo (riparte dalla fine di `job.parts`, almeno un pezzo per giro, entro 60 s), temporaneo +
  `fsync` + rinomina atomica, SHA-256 per pezzo, divisione in due una volta sola dopo un 413, cartelle orfane tolte.
  Il codec Android (MediaExtractor/MediaCodec, ricampionamento a 16 kHz mono, silenzi a 20 ms) **non è provato in JVM**:
  le prove usano un codec finto (vedi § 6).
- **Eventi** (`PampaiTranscribeEvents`): lavoro unico per lavoro in WorkManager (`KEEP`, nome = impronta), campanello
  dell'engine (`AiAssistTranscribeEvents.ring`), notifica della pausa con una scelta, tempo di schermo acceso cumulativo
  e persistente per la riserva di un'ora.

### 2.2 Il sì (brief § 2)
Il bisogno «trascrivere» è dell'engine: il registro dei sì di PampAI (`SharedPreferencesAiAssistConsentStore`, lo
stesso dei consensi di prima) dice `supportsNeed("transcribe")`, lo salva e ricorda il no; il foglio unico e il testo
sono quelli dell'engine. Senza il sì l'app è rifiutata **prima di aprire l'audio**; revocarlo ferma e pulisce i lavori
dell'app (`consent_revoked`). Prove: `TranscribeConsentTest.consentStoreKeepsTranscribeNeed`,
`withoutConsentRefusedBeforeOpening`, `TranscribeDurableTest.consentRevokedCancelsAndCleans`.

### 2.3 Room v16 (brief § 3)
Solo aggiunte, `AutoMigration(from = 15, to = 16)`, `defaultValue` su ogni colonna facoltativa, `16.json` esportato
(identityHash `3e085f25c0ca843a6bc4c1ddba463b8d`), schemi 7–15 immutati (hash controllati nella prova).

| Tabella | Chiave | Colonne | A cosa serve |
|---|---|---|---|
| `assist_results` | `id` (indici `packageName`, `expiresAtMillis`) | packageName, uid, kind, mime, file, bytes, sha256, mode, createdAtMillis, expiresAtMillis, grantUntilMillis, opId, name, need | L'indice dei risultati di P-31a (`AiAssistResultIndex` → `AiAssistResults.registry(context, indice)`); pulizia all'avvio la fa l'engine |
| `ai_key_states` | `provider` | keyPrint (impronta dell'impronta, mai la chiave), keyRevision, billing (`unknown` di serie), updatedAtMillis | Lo stato delle chiavi (P-31c / G3): una chiave nuova alza la revisione |
| `assist_model_approvals` | packageName + service + model | approvedAtMillis | I sì per **modello** del «Non chiedere più» (G2) |
| `assist_transcribe_jobs` | packageName + jobId (indici `state`, `attemptId`) | createdAt, state, reason, folderKey, chunksDone, chunksTotal, spentMicros, reservedMicros, uncertainMicros, currency, expiresAt, finishedAt, attemptId, dispatched, partialAt, resultId, released, updatedAtMillis, body | I lavori (`AiAssistAtomicTranscribeJobs`): le colonne per leggere e contare, il lavoro intero in `body` (JSON versionato) |
| `assist_transcribe_spend` | `attemptId` (indici packageName+folderKey, packageName+jobId) | packageName, folderKey, jobId, service, model, keyRevision, pieceIndex, durationMillis, reservedMicros, chargedMicros, currency, outcome (`reserved`/`dispatched`/`charged`/`not_dispatched`/`uncertain`), createdAtMillis, settledAtMillis | Il registro delle spese per app, cartella e lavoro: ogni tentativo, il suo saldo, gli incerti |
| `assist_transcribe_caps` | packageName + folderKey (`""` = l'app) | capMicros, currency, updatedAtMillis | I tetti di spesa per app e cartella (la pagina per sceglierli è della .5b) |

Prove: `Migration15To16Test.migratesV15ToV16KeepingRows`, `schemasKeptAndV16Exported`,
`Migration15To16BackupTest.backupV15MadeBeforeOpeningV16` (la copia `pampai.db.v15-backup` a versione 15, con la riga e
senza le tabelle nuove, fatta da `DatabaseModule.provideDatabase` prima di aprire la 16). Toccate due prove esistenti:
`Migration14To15Test` (`PAMPAI_DB_VERSION >= 15` invece di `== 15`) e `MigrationsTest` (il passo `15 to 16`).

**Il registro delle spese.** `reserve` scrive la riga del lavoro e la prenotazione in **una** transazione, dopo aver
ricontrollato tetto dell'app, tetto della cartella e spesa incerta dell'app (`Refused("budget")`,
`Refused("charge_unresolved")`; un rifiuto non scrive niente). `put` salda il tentativo precedente nella stessa
transazione della riga: `NOT_DISPATCHED` a zero, `RESPONSE_RECEIVED` col costo che la ricevuta aggiunge,
`MAY_HAVE_DISPATCHED` incerto (conta come speso). Prove: `TranscribeAdaptersTest` (10).

### 2.4 Il lavoro durevole (brief § 4)
`TranscribeWorker` (CoroutineWorker): avvia i dati (PA-22, altrimenti `retry`), chiede il servizio in primo piano
`dataSync` (già dichiarato; un rifiuto di Android non ferma il giro), chiama `AiAssistTranscriptionHost.runWorker()`
e, se restano lavori, mette in coda un seguito unico (`APPEND_OR_REPLACE`) col ritardo giusto: subito se si può, con
la rete se manca (`CONNECTED`), all'ora del riesame, fra 30 minuti per la riserva del tempo di schermo, fra 6 ore se
non c'è un orario. La ripresa la decide l'engine dalla riga in Room: **un pezzo pagato non si ripaga, un incerto non si
ripete da solo** (prove sotto). `onTimeout`: il limite di Android lo gestisce `SystemForegroundService` di WorkManager,
che ferma il lavoratore come una cancellazione e lo rimette in coda; la riga in Room fa riprendere dal pezzo giusto.
**Non c'è una prova che simuli `onTimeout`** (vedi § 6). Notifica del servizio: canale silenzioso «Trascrizioni»,
solo «PampAI trascrive per <app>» (frase dell'engine), barra indeterminata, nessun titolo, cartella o numero.

### 2.5 Le scelte e i fogli (brief § 5)
- `TranscribeChoices` (core-assistant) costruisce il foglio dal lavoro in Room e risponde all'ospite;
  `TranscribeChoiceActivity` (app) è il foglio, trasparente, fuori dai recenti, nello stile di `AssistConfirmActivity`,
  aperto da `pampai://transcribe/confirm/<jobId>` (la notifica di PampAI e il `confirmUri` dell'engine). Dall'indirizzo
  prende solo il `jobId`; Indietro chiude senza rispondere; difesa dal tapjacking sui tasti.
- Prezzo sconosciuto (C3): «Trascrivi», «Non chiedere più» (sì per quel modello in `assist_model_approvals`, poi
  trascrive), «Annulla» (`price_refused`, zero spesa).
- Fatturazione della chiave (G3, H5): «Sì» / «No» / «Non lo so» → `AiKeyStore.setBilling` sotto `KeyStoreWriteLock`,
  stato delle chiavi, `billingChanged`.
- Quota delle parole (C4): «Aspetta», «Continua senza i tempi», «Usa un altro servizio» quando l'engine lo offre.
- Pezzo forse pagato (§ 5): «Riprova» / «Salta il pezzo»; con `onUnknownCharge = continue` il lavoro finisce col pezzo
  `unresolved`.
- Notifiche: con `ui.choices = pampai` una notifica subito, una sola; con `ui.choices = app` e campanello nessuna
  notifica finché Notes legge lo stato, una sola dopo un'ora di schermo acceso se non lo legge (regola dell'engine,
  `AiAssistTranscribeHost.kt:1080-1084`); con `app` senza campanello come `pampai`.

### 2.6 Privacy e prova (brief § 6)
Nessun audio, testo o titolo nei log (solo nomi di eccezioni), nelle notifiche (nome dell'app e frase dell'engine) o nei
consumi. Niente in «Dalle app» (`TranscribeDurableTest.longAudioBecomesThreeContiguousPieces` controlla che
`assist_history` resti vuota). I `toString` dei pezzi nuovi non stampano `body` né testi. **Il testo dei pezzi fatti sta
in `assist_transcribe_jobs.body`** finché l'engine non ritira il lavoro (serve per il risultato parziale e la ripresa):
è nel database privato di PampAI, come le chat. Nella variante `prova` la trascrizione resta accesa (sono d'accordo col
brief). Il copione del servizio finto trascrive a pezzi: tre frasi con parole e tempi relativi al pezzo
(`ScriptedProvider.piece`), solo per i lavori lunghi (`longJob`); la dettatura resta com'era.

## 3. Le prove di P-36 § 15

| # | Prova | Nome |
|---|---|---|
| 5 | C3 prezzo sconosciuto all'accettazione, in coda, sì per modello | `TranscribeChoicesTest.p5PriceConfirmAtAcceptPerModel`, `TranscribeChoicesSheetTest.priceSheetRememberAppliesToModel` |
| 6 | C3 il no: `price_refused`, zero spesa, nessuna notifica con `app` | `p6PriceRefusedZeroSpendNoNotice`, `priceSheetCancelRefusesWithoutSpend` |
| 7 | C4 429 con le parole: `words_quota`, scelte giuste, nessuna notifica con `app` | `p7WordsQuotaChoicesAndAppNoNotice`, `p7WordsQuotaWaitHonoursRetryAfter`, `wordsSheetOffersOtherService` |
| 8 | Pezzo forse pagato, `stop`: fermi i lavori a pagamento dell'app, il gratuito no, contato come speso, zero rinvii | `p8UncertainStopHaltsPaidJobsOfApp` |
| 9 | Pezzo forse pagato, `continue`: `done` col pezzo `unresolved`, zero rinvii | `p9UncertainContinueEndsUnresolved` |
| 10 | `maxMicros` e tetto della cartella: vale il più basso; valuta sbagliata → `budget_invalid` con `expectedCurrency` | `p10LowestBudgetWinsAndCurrency` |
| 11 | Notifica del servizio senza titolo, cartella, numeri | `TranscribeWorkerTest.foregroundNoticeHasNoTitleOrNumbers` |
| 12 | Tetto e solo OpenRouter senza prezzo: `price_unknown_with_cap`, zero rete; col secondo servizio prezzato usa quello | `p12CapAndUnpricedRouterNoNetwork` |
| 13 | Gemini con fatturazione e «Solo gratuiti»: zero chiamate; Groq mai dichiarata: `key_billing` senza spesa, «No» riparte, «Non lo so» conta a pagamento e passa a un gratuito, la domanda non torna, chiave nuova → revisione nuova | `p13GeminiBilledFreeOnlyNeverCalled`, `p13GroqUndeclaredAsksBeforeSpending`, `p13DontKnowIsPaidAndFreeOnlyMoves`, `billingSheetNoLetsJobRun` |
| 14 | Un'ora di schermo senza lettura: una sola notifica; `app` senza campanello come `pampai` | `p14OneNoticeAfterHourOfScreen` |
| 16 | `words_quota` lascia girare il lavoro dopo; a scelta fatta riprende prima | `p16WordsQuotaLetsNextJobRun` |
| 17 | Fermo 6 giorni poi avanzato non scade; fermo 7 giorni dopo l'ultimo pezzo → `failed/expired` col parziale | `p17ExpiryCountsFromLastProgress` |
| 18 | `transcribe_estimate` e `budget_status` coerenti con la ricevuta | `p18EstimateAndBudgetMatchReceipt` |
| 19 | `languageSource`: `service` con Groq, `requested` con la lingua chiesta (`detected_text` è del nano, .28) | `p19LanguageSourceServiceOrRequested` |

Le 1–4 e la 15 sono del nano (.28), come dice il brief.

**Prove del brief e dell'Allegato B § 10 (parte di PampAI):** audio di 25 minuti in 3 pezzi contigui
(`longAudioBecomesThreeContiguousPieces`, `TranscribeTempsTest.cutsLandInSilencesWithinWindow`,
`withoutSilenceCutsEveryTenMinutes`); URI perso e ridato, riprende dall'ultimo taglio
(`uriLostThenGrantedResumesFromCut`); file cambiato al rinnovo → `failed/audio_changed`, zero spesa
(`changedFileOnRenewalFailsWithoutSpend`); processo fermato fra due pezzi, durante la preparazione, dopo la partenza
(`processKilledBetweenPiecesNoRepay`, `processKilledDuringPreparationResumes`, `killedAfterDispatchIsUncertainNoResend`);
annullamento in ogni stato, due volte (`cancelInAnyStateTwiceLeavesNothing`); tempi per parola nel formato di Notes
(`wordTimingsInNotesResultFormat`: `version` 1, `timing` `word`, parole con tempi **assoluti**); `no_space` prima di
aprire l'URI (`noSpaceRefusedBeforeOpeningUri`); 5xx senza spesa (`pieceRefusedByServiceErrorIsNotRetriedBlind`);
checkpoint, divisione, orfani, impronta (`TranscribeTempsTest`, 8); ritmo, `KEEP`, un giro vero, avvio dei dati,
tempo di schermo (`TranscribeWorkerTest`, 6); fogli (`TranscribeChoicesSheetTest`, 7; `TranscribeChoiceActivityTest`, 5);
copione (`CopioneTrascrizioneTest`, 4).

`strictToolExecution`: nessun file che lo contiene è cambiato (`git diff origin/main` non li tocca);
`StrictToolExecutionTest` è nella suite. `PromptTokenBudgetTest`: la .5a non aggiunge niente al prompt; la prova è nella
suite (esito sotto).

## 4. Verifica finale fresca

**La cartella di build `active` è condivisa col ramo 7a, e le due build si sono sovrapposte.** La prima verifica fresca
(`f5a-verifica-finale-2`, su `/home/builder/pampai-build/active` con le 3 cartelle XML svuotate) è partita alle 13:00.
Fra le 12:59 e le 13:01 la build `pampai-7a-copioni-rosso` della worktree `/home/builder/pampai-7a-copioni`
(`f12/7a-ricevute-fonti`) ha scritto nella stessa cartella. Ha lasciato in `core-assistant/intermediates/javac/…/hilt_aggregated_deps`
i moduli `ProvaPlaceModule` e `SettingPortsModule`, che su questo ramo non esistono. Esito: `:app:hiltJavaCompileDebug`
FAILED («Could not get element for dev.pampa.pampai.core.assistant.debug.ProvaPlaceModule»), quindi niente
test dell'app, lint, assemble e dex. In più è fallita `CropOnlyTest.cropDialogCancelConfirmWorksInModalRoot`
(feature-assistant, non toccato dalla .5a: «Annulla modifiche» non visibile a `CropOnlyTest.kt:139`, prova di tempi Compose con l'host
carico). Non ho cancellato niente nella cartella condivisa. Vale anche al contrario: la build della 7a in `active` troverà i
miei `hilt_aggregated_deps` di `TranscribeWorkerEntryPoint`.

La verifica che vale (`f5a-verifica-finale-3`) usa quindi una cartella di build solo mia, nuova e vuota:
`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun
:app:lintDebug :app:assembleDebug :app:verificaMetodiDexDebug --continue -Ppampai.buildRoot=/home/builder/pampai-build/f5a --max-workers=2`.

Esito (`f5a-verifica-finale-3`, BUILD SUCCESSFUL in 13 min 17 s dopo 51 min di coda), dagli XML freschi:

| Modulo | File XML | Prove | Fallite | Errori | Saltate |
|---|---|---|---|---|---|
| `core-assistant` | 169 | 1353 | 0 | 0 | 0 |
| `feature-assistant` | 108 | 764 | 0 | 0 | 0 |
| `app` | 21 | 150 | 0 | 0 | 0 |

- `:app:lintDebug`: 0 errori, 42 avvisi, 1 suggerimento. Tutti c'erano già: versioni delle dipendenze, attributi
  dell'`<application>`, il provider dell'ospite già esportato, `TrustAllX509TrustManager` nelle librerie. Nessuno è su
  righe toccate dalla .5a.
- `:app:assembleDebug`: verde (`app-debug.apk`).
- `:app:verificaMetodiDexDebug`: verde. Il metodo più grande è 28.949 unità (BouncyCastle, soglia 60.000), quello di
  PampAI 11.280 (`ResearchRunner.runTranche`, soglia 20.000). `PampaiDatabase_Impl…onValidateSchema` con le tabelle
  nuove arriva a 11.141.
- `PromptTokenBudgetTest`: 2/2 verdi. `StrictToolExecutionTest`: 5/5 verdi.
- Le prove della .5a: `TranscribeChoicesTest` 16, `TranscribeDurableTest` 12 (anche `changedFileOnRenewalFailsWithoutSpend`
  rafforzata), `TranscribeAdaptersTest` 10, `TranscribeTempsTest` 8, `TranscribeChoicesSheetTest` 7,
  `TranscribeWorkerTest` 6, `TranscribeConsentTest` 3, `Migration15To16Test` 2, `Migration15To16BackupTest` 1,
  `TranscribeChoiceActivityTest` 5, `CopioneTrascrizioneTest` 4: tutte verdi. `CropOnlyTest` 2/2 verde nella cartella pulita.

`git diff --check origin/main..HEAD`: vuoto.

## 5. Permessi

Nessun `uses-permission` nuovo (manifesto unito confrontato con quello di prima: 25 `uses-permission` prima e 25 dopo, gli stessi). Dichiarato un
`<permission>` di firma, `${applicationId}.permission.TRANSCRIPTION`: è il permesso con cui l'engine manda il campanello
(`AiAssistTranscribeJobs.kt:391-392`), così lo riceve solo un'app con la stessa firma. Nuovi nel manifesto: il provider
dei risultati (non esportato, `grantUriPermissions`), il tipo `dataSync` sul `SystemForegroundService` di WorkManager
(`tools:node="merge"`), l'Activity del foglio (esportata, solo `VIEW` su `pampai://transcribe/confirm/`).

## 6. Scostamenti, ipotesi e cosa non è verificato

- **Rosso prima: non rispettato alla lettera.** Gli adattatori sono stati scritti prima delle prove; le prove di
  integrazione sono state scritte dopo, e i loro primi rossi erano del banco (consenso, `texts`, forme del filo), non
  del comportamento. Lo dico com'è: nessuna prova di questo pacchetto è nata rossa contro un comportamento mancante.
- Il codec Android vero (`AndroidTranscribeCodec`) non è provato: niente MediaCodec in JVM e niente dispositivo in questo
  giro. Da provare sul Tab S9 (una lezione vera, Allegato B § 10 «Sul dispositivo»).
- `onTimeout` non è simulato da una prova (lo gestisce WorkManager, § 2.4).
- Ipotesi: un 5xx dopo la partenza è un rifiuto senza costo (i servizi di P-37 non fatturano un 5xx), salvo costo
  attestato. Il rifiuto `busy` non c'è.
- La trascrizione lunga **non** passa dal tetto giornaliero AI-06 e **non** scrive righe in `usage_events`: ha il suo
  registro delle spese e i suoi tetti (la pagina è della .5b). Da decidere con la .5b se deve contare anche lì.
- Il preparatore controlla di nuovo peso e impronta (l'engine lo fa già in `AiAssistTranscribeAudio.open`), per un
  rinnovo con un file diverso.
- `PampaiAssistHosting`: il costruttore `@Inject` ha 4 parametri nuovi facoltativi (null = niente trascrizione), così le
  prove di prima che lo costruiscono restano com'erano.

## 7. Difetti e limiti dell'engine trovati (non toccato)

1. `AiAssistHost.kt:283` chiama `attach` delle parti senza protezione, e `AiAssistTranscribeHost.kt:52` legge subito i
   lavori: se Room non è pronta l'ospite intero non nasce. PampAI costruisce la parte solo a dati usabili e, se la
   nascita fallisce, rifà l'ospite senza trascrizione.
2. `audioFingerprint` è `internal` (`AiAssistFileOffers.kt:33`): PampAI lo ricopia in `PampaiTranscribeTemps.fingerprint`
   e deve restare identico (prova `fingerprintFollowsEngineRule`, che rifà la regola, non chiama l'engine).
3. L'engine non ha un preparatore né un codec per la trascrizione lunga; `FluidAacWriter` è `internal`
   (`engine-audio/.../FluidAudioWriters.kt:149`): PampAI ha il suo scrittore AAC.
4. `AiAssistTranscribeWire` è `internal` (`AiAssistTranscribeWire.kt:5`), come `AiAssistClient`: le prove di PampAI
   parlano al provider col JSON scritto a mano.
5. `confirmUri` (`AiAssistTranscribeJobs.kt:383`) non porta il pacchetto: il foglio cerca il lavoro per `jobId` fra tutte
   le app (gli id sono casuali, la collisione è trascurabile).
6. Da chiarire con l'engine: con solo servizi a tempi per parola (Groq + Gemini), «Continua senza i tempi» porta a
   `waiting_quota` invece di continuare (`AiAssistTranscribeHost.kt:749-765`); l'altro servizio si sceglie con
   `other_service`. E la riserva di un'ora (`:1080-1084`) notifica anche con `ui.choices = app`, che P-36 § 15.6–7
   descrive come «nessuna notifica»: le prove seguono l'engine (nessuna notifica finché Notes legge).

## 8. Cosa resta per la .5b (e oltre)

- «Modelli» → «Trascrizione» con l'ordine dei servizi (oggi vale `sttOrder` di «Voce»).
- «Chiavi» con la fatturazione G3 da scegliere a mano (oggi la domanda arriva solo dal foglio della pausa).
- Il registro delle spese da vedere, i tetti per app e cartella da scegliere (la tabella c'è, la pagina no).
- La riga di «App che usano PampAI» (G2): vedere e togliere i sì per modello.
- La .27c (P-40). Il nano (`where = device`, P-36b) è della .28.
- Sul dispositivo: una lezione vera di 2 ore col codec Android, un riavvio durante la preparazione e uno durante la
  trascrizione.

## 9. Richieste all'orchestratore
- Decidere se la spesa della trascrizione lunga deve contare anche nel tetto giornaliero AI-06 (§ 6).
- Portare all'engine i punti 1, 2 e 6 del § 7.
- Dare a ogni worktree di PampAI la sua cartella di build (`pampai.buildRoot`): con `active` condivisa fra la .5a e la 7a,
  due build contemporanee si sporcano le uscite di Hilt a vicenda (§ 4).

Risorse: nessun emulatore o dispositivo usato.

## Correzioni giro 1

Base `c640bea4` sul ramo `f12/5a-trascrizione`. Engine R38 fermo a
`2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`. Le sigle O e A distinguono i verbali Opus e Astra.

### Rilievi e prove

| Sigla | Correzione | Prova di regressione | Commit |
|---|---|---|---|
| O B-1, A B-8 | Stato piccolo in Room, testo e tempi in pagine da 128 KiB per generazione e pezzo. Scrittura con il saldo, caricamento su richiesta e ritiro con il lavoro. | `sixHoursFitCursorWindow`, `sixHoursPartialFromDiskThenCancel`, `migratesV15ToV16KeepingRows` | `50a96e6`, `cfa6237`, `3022f73` |
| O B-2, A B-2 | Il foglio reale verifica il chiamante, legge `needsOf` prima di scartare gli extra, filtra le capacità disponibili e passa i bisogni al foglio unico. Attende la scrittura su IO e restituisce anche il no ricordato. | `notesFirstConsent`, `notesNewNeed`, `notesRemembersDenial`, `fileConsentNeedsFileHost` | `149d8cf` |
| O B-3, A B-3 | Un solo tentativo fisico correlato a `executionId`. La prova di mancato invio prevale sul marcatore. HTTP, stato applicativo, termine e costo viaggiano insieme. Un 429 o 413 fatturato non riapre il pezzo. Un 408 o 5xx senza prova dopo l'invio passa alla regola di spesa incerta, con i pezzi precedenti leggibili. | `paidQuotaKeepsCostAndNeverRetries`, `billed413CannotSplitPaidAudio`, `serverErrorKeepsPaidPiece`, `provenNoSendBeatsMarkerEvenOnCancel` | `4e15b09`, `cfa6237`, `3022f73` |
| O C-1, A B-4 | Classificazione di P-37 con la fatturazione effettiva. Costo comunicato prioritario, altrimenti riserva prudente se la tariffa è nota. Minimo Groq di dieci secondi. Nessun prezzo inventato per un modello mai prezzato. | `billedKeysUseActualThenEstimatedCost`, `billedParseIsNotFree`, `unknownAmountCannotSeedPriceOrCap` | `4e15b09`, `cfa6237`, `3022f73` |
| O C-2, A B-1 | La pulizia iniziale non aspetta la conclusione del proprio avvio. Application avvia il grafo su IO a dati utilizzabili. Un primo accesso anticipato o un errore temporaneo non cristallizza l'assenza. Worker e provider riusano lo stesso registro. | `startupCleanupDoesNotFreezeTheGraph`, `hostUpgradesAfterDataStartup`, `absentHostMustRetry`, `rebootRegrantsSameResultWithoutSending` | `4e15b09`, `149d8cf`, `cfa6237`, `b200c2b` |
| O C-3, A B-7 | Un solo drenaggio finale AAC, EOS memorizzato, cancellazione e limiti monotoni di cinque secondi senza progresso o per la fine, 110 secondi in tutto per codifica. Nessun avanzamento sintetico di un millisecondo. | `aacEndImmediateDeferredOrAbsent`, `noSyntheticTailOrDeclaredDuration` | `4e15b09`, `cfa6237` |
| O C-4, A B-5 | La pausa fissa fornitore, modello, revisione e impronta derivata prima del foglio. Al tocco si confrontano lavoro, decisione e chiave ancora non dichiarata sotto il lucchetto delle scritture. Un sì valido risveglia anche le altre domande sulla stessa chiave. | `billingLockedToAskedKeyAndDecision`, `billingTargetSurvivesReorderAndRestart`, `billingSheetNoLetsJobRun` | `cfa6237` |
| O C-5 | Chiusura e riapertura di Room su disco, nuovi adattatori, nuovo ospite e directory dei riscontri distinta. Nessuna riscrittura del consenso al riavvio. Righe ferme prima e dopo il marcatore e checkpoint reali fra due tagli e due invii. | `onlyRoomBeforeAndAfterDispatch`, `processKilledBetweenPiecesNoRepay`, `processKilledDuringPreparationResumes` | `cfa6237`, `3022f73` |
| O C-6, A B-6 | La casella conferma solo la proposta mostrata. Il sì permanente nasce nella transazione di ripresa accettata dall'engine. Revoca, Dimentica e cambio di modello lo invalidano. | `lateTapCannotApproveNewQuote`, `approvalAndWakeRollBackTogether`, `modelChangeAndRevocationForgetYes`, `changingSttClearsApprovalOnEverySwitch` | `cfa6237`, `3022f73` |
| O C-7, A C-5 | `FluidAlert` e `FluidCheckbox` distinguono preventivo noto e ignoto. Durata disponibile, spesa precedente, stima residua e valuta restano nel foglio. Il primo uso insegna il prezzo solo se il servizio lo comunica. | `knownQuoteShowsMoneyAndDuration`, `priceSheetRememberAppliesToModel`, `priceSheetShowsChoicesAndAnswers` | `cfa6237` |
| O C-8, A B-9 | Seguiti senza dipendenze da timer lunghi o rete. Nome separato per risveglio, scadenza e rete, pacchetto del lavoro, attesa dell'Operation e retry sugli errori. Riconciliazione periodica indipendente. | `wakeBypassesDelayedAndOfflineWork`, `offlineDoesNotDelayLocalWork`, `workerRetriesFailedReread`, `workerRunsHostUntilDone` | `4e15b09`, `cfa6237` |
| A C-1 | Intervalli monotoni delimitati dagli eventi di accensione e spegnimento, totale persistente, timer sul residuo. Verifica delle pubblicazioni effettive a 59, 60 e 61 minuti di schermo. | `screenTimeCountsOnlyWhileOn`, `p14OneNoticeAfterHourOfScreen`, `p6PriceRefusedZeroSpendNoNotice` | `4e15b09`, `cfa6237` |
| A C-2 | Avviso persistente per decisione, riscontro di pubblicazione separato dal flag del ponte e recupero dopo il permesso. Indietro conserva la pausa. Anche URI, tetto e addebito di un altro lavoro hanno un testo utile. Ritiro dopo il commit anche con risposta da Notes. | `noticeRecoversAndEndsWithPause`, `backClosesWithoutAnswering`, `approvalAndWakeRollBackTogether` | `4e15b09`, `cfa6237`, `b200c2b` |
| A C-3 | Il lavoro periodico senza vincolo di rete visita anche i lavori finiti. A sette giorni spariscono contenuto e riferimenti, a trenta la ricevuta. I saldi restano nel registro. | `periodicSweepRetiresLastResult`, `p17ExpiryCountsFromLastProgress` | `4e15b09`, `149d8cf`, `cfa6237` |
| A C-4 | Nella transazione valgono generazione, stato, tentativo corrente e termine precedente. Ripetizione ammessa solo per la stessa prenotazione aperta. Un pezzo saldato oltre il termine resta senza proroga. | `oldDeadlineWinsAtCommit`, `cannotReopenSettledAttempt`, `wrongGenerationCannotReserve` | `50a96e6`, `cfa6237` |
| A C-6 | Le impostazioni mostrano numero e spesa prima della revoca. Il coordinatore su IO ritira anche i parziali, controlla il rilascio, cancella il sì e lascia al ponte il saldo tardivo. Room senza deroga al filo principale. | `warnBeforeStoppingTranscription`, `settingsRetirePartialAndKeepLateCharge`, `unblockAppReturnsToNotAskedBlocksBackground` | `3022f73` |
| A C-7 | PampAI produce un URI opaco per app, lavoro e decisione. L'Activity richiede il permesso di firma, verifica lo scope e rifiuta indirizzi vecchi o ambigui. Il PendingIntent è esplicito e immutabile. | `confirmUriParsedStrictly`, `confirmAddressOpensTheSheet`, `foreignAddressShowsNothing` | `4e15b09`, `cfa6237` |
| A C-8 | Controllo di contenitore, durata e campioni. La coda finale misurata può correggere l'intestazione entro due secondi. Prima di inviare o dividere un pezzo si controllano peso e SHA-256. | `noSyntheticTailOrDeclaredDuration`, `corruptPieceNeverReachesProvider`, `missingPieceAfterReleaseStopsBeforeCloud` | `4e15b09`, `3022f73` |
| A C-9 | `language_unsupported` rimane distinto. Addebito nullo, zero e stima hanno significati distinti nel registro. Il massimo delle ultime cinque tariffe attestate su successi alimenta la stima. | `languageRefusalKept`, `observedPriceFromChargedPiecesOnly`, `billedKeysUseActualThenEstimatedCost`, `billed413CannotSplitPaidAudio` | `4e15b09`, `cfa6237`, `3022f73` |

### Room e indicazioni per Notes

Lo schema resta **v16** con `AutoMigration(15, 16)`. Hash esportato `9c29d339af990b7858b60f145c1d2819`.
Il confronto dei JSON conserva tutte le 32 entità della v15, con 39 in totale. Restano le sei aggiunte del § 2.3 con le variazioni seguenti.

- `assist_transcribe_pieces` aggiunge la chiave composta da pacchetto, lavoro, creazione, indice del pezzo e pagina. Ogni blocco contiene al più 131.072 byte. Le pagine non entrano nella lettura dei soli stati.
- `assist_transcribe_jobs` contiene il contatore dei segmenti. Il corpo conserva i metadati e, durante la domanda di fatturazione, il riferimento alla chiave. Per l'impronta si usa solo il derivato già previsto per lo stato delle chiavi.
- `assist_transcribe_spend` distingue le osservazioni valide con `tariffSample` e le cerca per servizio, modello e data. Se `chargedMicros` è nullo su un successo, la stima è in `reservedMicros`. In assenza di tariffa il prezzo rimane ignoto. La spesa stimata non diventa un'osservazione.
- `assist_model_approvals` memorizza anche la revisione del consenso. L'indice dei risultati, lo stato delle chiavi e i tetti mantengono lo schema del § 2.3.
- La migrazione verifica anche rami fratelli, allegato e una stringa palesemente fittizia. La copia preventiva rimane alla v15.

Notes deve usare il `confirmUri` restituito dal ponte, senza costruirlo dal solo ID. La forma è
`pampai://transcribe/confirm/<pacchetto>/<lavoro>/<decisione>`. Il permesso di firma
`<applicationId di PampAI>.permission.TRANSCRIPTION`, già previsto per il campanello, protegge anche l'Activity.
Nessun nuovo `uses-permission` in PampAI. Verificare insieme a Notes la dichiarazione della variante, la firma e l'ordine di installazione.

### Note dei revisori e limiti

- O N-1, N-4, N-6, N-7, N-8 e N-10…N-12, A N-1 e N-2. Allineati il filtro dei gratuiti nel deposito, la query limitata per le osservazioni, i canali distinti (MIN in primo piano e DEFAULT silenzioso per le scelte), i collegamenti, Fluid, i commenti, la coda vera di P-36.5 e le righe della migrazione. La prova della scadenza verifica un lavoro ancora vivo al giorno 8, il nuovo termine e il contenuto mancante alla scadenza esatta.
- O N-2 e N-3. Restano da misurare sul Tab il ricampionamento, il ritardo iniziale AAC, i file VBR e i tempi della divisione dopo 413. Il ponte R38 chiama `split` sotto il monitor in `AiAssistTranscribeHost.kt:1283–1294`. La codifica ha un termine e può ancora ritardare una lettura di stato durante il taglio.
- O N-5 e A N-4. La scelta sul periodo del tetto dell'app e sul contatore AI-06 rimane di prodotto per la .5b. La spesa resta separata da `usage_events`. P-40, impostazioni specifiche e nano restano fuori da questa fase.
- O N-9 e A N-3. Mancano la coppia di APK firmata, Binder tra processi, riavvio Android, tempo massimo reale del primo piano e prove cloud. Nessun dispositivo, emulatore o servizio a pagamento usato. Le prove di arresto isolano i riscontri dell'engine in una directory nuova e riaprono il database nello stesso processo JVM.
- Il tempo interattivo riparte dal totale osservato. Senza osservatore vivo Android non fornisce qui lo storico degli intervalli e il contatore non accredita il tempo ignoto. Doze può ritardare l'esecuzione di WorkManager. Se manca un pezzo dopo il rilascio dell'URI, non si riapre il file di Notes senza permesso. Il ponte riceve un diniego locale prima della rete. Per un file senza durata verificabile il preparatore risponde `audio_unreadable`.
- R38 non esporta il servizio in `key_billing` (`AiAssistTranscribeHost.kt:297–298,519`). PampAI conserva con la pausa la selezione ricavata dall'offerta del ponte. Conviene esporla direttamente nell'engine. Il metodo `confirmUri` è già ridefinibile. La riserva di un'ora è prevista da P-36 § 4. Entrambi i chiarimenti sostituiscono le osservazioni del § 7.
- Per gli errori con addebito positivo dimostrato R38 contabilizza e chiude il lavoro (`AiAssistTranscribeHost.kt:1576–1585`). Non ripete il pezzo. La pausa di P-36 § 5 si applica al 5xx con esito economico incerto. Con sole alternative a parole resta da chiarire il comportamento di `continue_without_words` descritto al § 7. Con un servizio a segmenti la prova è `p7ContinueUsesOfferedSegments` (`b200c2b`, `e3cf737`).

### Verifiche del giro 1

Tutti i lotti sono passati da `gradle-slots` nella cartella di build `/home/builder/pampai-build/f5a` con
`--no-daemon --no-watch-fs --max-workers=2`. I conteggi dei lotti mirati sono parziali.

| Lotto | Esito e intervento |
|---|---|
| `f5a-g1-rosso` | Prima delle correzioni, 12 fallimenti su 75 in core e 3 su 25 in app. Riprodotti tra gli altri quota fatturata, 5xx, chiavi fatturate, scadenza, dimensione della riga, caricamento tardivo e consenso. Le ulteriori prove, fra cui il drenaggio AAC estratto dal codec, sono state aggiunte durante l'implementazione e non tutte hanno un'esecuzione rossa separata. |
| `f5a-g1-dati` | Ticket scaduto al riavvio del server durante la coda. Nessuna seconda build simultanea. |
| `f5a-g1-dati2` | 57/58 verdi. `migratesV15ToV16KeepingRows` ha confrontato il nuovo database con l'asset v16 copiato prima dell'esportazione KSP. Verificati i due hash differenti. Nel lotto successivo la copia aggiornata ha superato la migrazione. |
| `f5a-g1-integrazione` | 87/87 verdi in core. Errore di compilazione in feature per l'accesso diretto a Room, che la feature non ha nel classpath. Spostata l'operazione in `TranscribeModelApprovals` in core. L'app dipendente non è stata provata in questo lotto. |
| `f5a-g1-integrazione2` | Core 95/95, feature 7/7, app 24/25. `backClosesWithoutAnswering` usava `Dialog.cancel()` sul dialogo Compose. La prova ora invia Indietro al dispatcher del dialogo. |
| `f5a-g1-fogli` | App 5/5, feature 6/6, core 17/18. La nuova prova del passaggio a Mistral ha trovato `word` nonostante il contratto a segmenti. Il finto restituisce parole aggiuntive. PampAI ora limita la precisione dichiarata al minimo fra tempi effettivi e tempi concordati (`e3cf737`). |
| `f5a-g1-finale` | Prima esecuzione completa a XML svuotati, dopo 64 min 6 s di coda. Core 1.385/1.385, app 153/153, feature 765/766, lint senza errori, assemble e dex verdi. Unico errore in `CropOnlyTest.cropDialogCancelConfirmWorksInModalRoot`, alla conferma «Annulla modifiche», come nella prima consegna. L'editor mostra il comando prima di abilitarlo (`FluidImageEditor.kt:336`). In `f75dca5` ho corretto la sincronizzazione della prova fuori dalla .5a. La prova attende il comando abilitato e la comparsa del foglio, verifica anche il ripristino abilitato dopo la rotazione e conserva tutte le asserzioni di scarto. Il codice del ritaglio è invariato. |
| `f5a-g1-finale2` | **PASS** sul codice `f75dca5`. Nuovo svuotamento verificato delle tre cartelle XML. Tutti i sei task con `--rerun` e `--continue`. Dopo 26 min 23 s di coda, Gradle ha concluso in 10 min 13 s. Slot rilasciato. |

### Esito finale

| Modulo | XML | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|---:|
| `core-assistant` | 169 | 1.385 | 0 | 0 | 0 |
| `feature-assistant` | 108 | 766 | 0 | 0 | 0 |
| `app` | 21 | 153 | 0 | 0 | 0 |
| **Totale** | **298** | **2.304** | **0** | **0** | **0** |

- `PromptTokenBudgetTest` 2/2, `StrictToolExecutionTest` 5/5, `CropOnlyTest` 2/2 e `AssistGateActivityTest` 20/20.
- `:app:lintDebug` superato con 0 errori, 42 avvisi e 1 suggerimento. `:app:assembleDebug` superato. APK di debug, senza prova di interoperabilità fra APK con firma Pampa.
- `:app:verificaMetodiDexDebug` superato. Massimo complessivo 28.949 unità su 60.000. Massimo di PampAI 11.453 su 20.000 in `PampaiDatabase_Impl…onValidateSchema`.
- `git diff --check origin/main..HEAD` vuoto. Sottomodulo invariato. Nessuna risorsa di prova da restituire.

**Chiusi** O B-1…B-3 e C-1…C-8, A B-1…B-9 e C-1…C-9. Nessun bloccante o «da correggere» aperto.
Le verifiche su hardware, il coordinamento con Notes e le decisioni di prodotto ancora da prendere sono elencati sopra.

## Ritocchi giro 2

Base `93f7dde9` sul ramo `f12/5a-trascrizione`. Engine R38 invariato a
`2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`. O indica Opus e S Sonnet. Questa sezione aggiorna i comportamenti
descritti nei giri precedenti.

| Sigla | Correzione | Prova di regressione | Commit |
|---|---|---|---|
| O C-1, S N-10 | Solo il grafo nato prima dei dati può essere sostituito. Rimane sempre non pronto anche per chi ne conserva il riferimento. Dopo l'avvio l'ospite è definitivo anche se la fabbrica fallisce. La prova tiene aperta una domanda, ripete lo stesso `sendId`, controlla una sola esecuzione e annulla la domanda. La ricevuta della dettatura resta aperta. | `failedFactoryKeepsSessionAndDictation`, `hostUpgradesAfterDataStartup`, `startupCleanupDoesNotFreezeTheGraph` | `30b0685` |
| O N-7, S N-2 | Se le parti mancano, il no resta valido. Il prossimo aggancio dell'engine ritira le righe con revisione superata. | `revokeWithoutPartsStillSavesDenial`, `settingsRetirePartialAndKeepLateCharge` | `30b0685` |
| S C-3, O N-6 | Firma e tabella prima degli extra. Solo `transcribe` aspetta l'avvio dei dati. Il foglio mostra l'attesa. Dopo quattro secondi o in caso di errore spiega che nessun permesso è cambiato. «Chiudi» restituisce `RESULT_OK` con `NotAsked` senza scrivere. Indietro conserva il significato di annullamento. | `pageDoesNotWaitForData`, `failedStartupExplainsMissingConsent`, `slowStartupShowsWaitThenTimesOut`, `notesNewNeed` | `30b0685` |
| O C-2 | Nome stabile per lavoro con suffisso `-pronto`. Un seguito al massimo, anche quando il lavoratore stesso deve accodarlo. Il giro che trova l'invio occupato lascia la rilettura al proprietario. Restano indipendenti i timer veri e i risvegli immediati e di rete. | `threeRoundsKeepOneReadyWake`, `busySenderNeedsNoFiveSecondLoop`, `wakeBypassesDelayedAndOfflineWork` | `02e74b6` |
| S C-1, O N-4 | Solo un lavoro eseguibile chiede il primo piano. Le scelte ferme passano da pulizia, riconciliazione e programmazione. Con il prezzo o la fatturazione ancora da confermare R38 può preparare l'audio fino al rilascio, senza inviarlo. Spazio e disponibilità del servizio si ricontrollano senza avviso. | `pausedJobsSkipForeground`, `workerRunsHostUntilDone`, `periodicSweepRetiresLastResult` | `02e74b6` |
| S N-4 e N-5 | Un errore di accodamento dopo il salvataggio non trasforma in rifiuto un lavoro già accettato. Il periodico recupera le omissioni. Anche gli errori Android di pubblicazione sono isolati. Se il lavoratore di rete ritrova lo stesso lavoro offline chiede la ripetizione con attesa crescente. | `schedulerFailureKeepsAcceptedJob`, `networkWorkerRetriesIfStillOffline`, `workerRetriesFailedReread` | `02e74b6` |
| S C-2 | Totale, accensione, avvio del telefono e due orologi monotoni nello stesso salvataggio. Ripresa prudente fra processi descritta sotto. | `screenReserveSurvivesProcessDeath`, `screenGapIsBoundedAndSkipsReboot`, `screenTimeCountsOnlyWhileOn`, `p14OneNoticeAfterHourOfScreen` | `02e74b6` |
| S C-4, O N-3 | Il riscontro di pubblicazione resta fino alla fine della decisione anche se l'avviso non è più attivo. Vale anche dopo il riavvio del telefono. Una pubblicazione impedita dal permesso rimane recuperabile. | `dismissedChoiceStaysDismissed`, `noticeRecoversAndEndsWithPause` | `02e74b6` |
| O N-1 e N-2, S N-6 | Stato e tempi dei pezzi nel corpo piccolo, testi semplici e parole su pagine distinte. Documentata la durata delle liste differite sotto il monitor. | `statusSkipsWordPagesAfterRestart`, `progressHeaderKeepsTimesWithoutText`, `oldAndNewPiecesCanCoexist`, `sixHoursPartialFromDiskThenCancel` | `2a383d2` |
| O N-5, S N-7 (parte) | Ricampionamento in `ShortArray`, dimensione calcolata in `Long`. I cinque secondi di stallo decorrono dal primo giro del decoder, dopo il posizionamento. | `largePcmBufferKeepsSampleCount`, `slowSeekIsNotACodecStall`, `aacEndImmediateDeferredOrAbsent` | `fdde6e3` |

### Scelte e limiti

- **Schermo.** A processo vivo contano gli intervalli fra gli eventi di schermo. Dopo un arresto non abbiamo lo storico
  esatto. Se l'ultima osservazione e la nuova sono entrambe interattive e il contatore di avvio è lo stesso e disponibile,
  accreditiamo il minore fra tempo monotono trascorso, tempo di attività senza sonno profondo e 15 minuti (un periodo).
  A ogni ripartenza si sposta il riferimento. Dopo un riavvio del telefono resta solo il totale salvato. Lo schermo spento
  con CPU attiva fra due osservazioni può anticipare l'avviso, i lunghi intervalli senza osservazioni possono ritardarlo.
  È solo il promemoria di una pausa che Notes non ha ancora consultato. Il calcolo non conferma prezzi,
  non modifica consensi e non fa ripartire invii. La prova riparte da 15 minuti già contati e ricrea tre volte contatore,
  adattatori e ospite fino alla singola pubblicazione all'ora.
- **Room.** Versione 16 e hash `9c29d339af990b7858b60f145c1d2819` invariati. Nessuna modifica alle entità, a
  `16.json` o alla migrazione 15 → 16. Le pagine negative di ogni pezzo contengono il testo semplice, quelle da zero
  in poi segmenti e parole. R38 in `AiAssistTranscribeHost.kt:360,562–563` itera sugli oggetti dei pezzi e richiede
  il testo per un pezzo riuscito (`AiAssistTranscribeResult.kt:29–37`). Alla prima lettura per avanzamento si caricano
  i testi semplici. La cache conserva fino a 2.097.152 caratteri, meno 128 per pezzo e si svuota per quel lavoro al rilascio.
  Stati e tempi sono nel corpo anche per pezzi saltati o irrisolti. La prova di stato rende illeggibili prima le pagine
  delle parole, poi quelle dei testi. Il parziale e il risultato completo continuano a richiedere i contenuti. Le vecchie
  pagine miste del giro 1 restano leggibili e richiedono ancora la decodifica completa a cache fredda.
- **Codec.** Il limite di 110 secondi include l'apertura. Aumentarlo per pezzi lunghi esporrebbe al termine di 120 secondi
  dell'intero `prepare` di R38 (`AiAssistTranscribeHost.kt:1149`), interpretato come `uri_lost`. Il limite protegge
  anche lo `split` sincrono sotto il monitor. Con 144.000 campioni il vecchio calcolo della capacità traboccava e passava
  −41.476 ad `ArrayList`. Restano da misurare su hardware i tempi, la qualità del ricampionamento, il ritardo AAC, VBR,
  l'avanzamento sul file lungo e la divisione dopo 413. Il controllo esatto della seconda metà resta per evitare di
  dichiarare coperti campioni mancanti senza una misura su file reali.

### Altre note dei verbali

- S N-1, O C-1. Il percorso sincrono può ancora attendere la prima costruzione su IO, per esempio da `openChat`.
  Con errore della fabbrica dopo l'avvio, la trascrizione riprova al prossimo processo. Il lavoratore chiede `retry`.
  Una registrazione tardiva delle parti in R38 eviterebbe la necessità del grafo provvisorio (`AiAssistHost.kt:283–297`).
- O N-8. In R38 `AiModelStyle.kt:407` applica chat, modello profondo, classificatore, ragionamento e stile. Non scrive
  il modello di trascrizione. La scelta diretta resta protetta da `changingSttClearsApprovalOnEverySwitch`.
- S N-3, O N-10. Restano richiesti all'engine un esito transitorio con costo zero dimostrato e ripresa del solo pezzo
  (`AiAssistTranscribeHost.kt:1576–1585`), e il servizio esplicito nella pausa di fatturazione
  (`AiAssistTranscribeHost.kt:297–298,519`). S N-9. Un pezzo mancante o corrotto a URI rilasciato resta fermo prima
  della rete, potenzialmente fino alla scadenza a sette giorni.
- O N-9. Notes deve dichiarare il permesso di firma per ogni variante, gestire `SecurityException` all'apertura di
  `confirmUri` e verificare l'ordine d'installazione con PampAI. O N-11. Prima dei tetti della .5b va deciso come
  chiudere una spesa senza importo né stima, che altrimenti bloccherebbe i lavori a pagamento con tetto.
- O N-12, S N-8. La prima v16 sperimentale di `c64ec633` aveva un altro hash. Prima delle prove verificare che la
  variante di prova con quella versione non sia installata. O N-13, S N-11. Verificati limiti delle pagine e rilettura,
  senza simulare una finestra nativa da 2 MiB.
- Nessun dispositivo, emulatore o servizio cloud usato. Restano le prove sul Tab S9, Doze, riavvio reale, `onTimeout`,
  interoperabilità Binder e coppia di APK con firma Pampa. Nessuna risorsa di prova da restituire.

### Verifiche del giro 2

Tutti i lotti sono passati da `gradle-slots` su `/home/builder/pampai-build/f5a` con
`--no-daemon --no-watch-fs --max-workers=2 --continue`. Le prime esecuzioni sono mirate.

| Lotto | Esito |
|---|---|
| `f5a-g2-rosso` | Prima delle modifiche, 8 fallimenti su 86 in core e 3 su 23 in app. Riprodotti il secondo ospite con dettatura interrotta, il nome instabile, il primo piano durante la pausa, la riserva mancante, l'avviso ripetuto, la lettura delle parole nello stato, la revoca senza parti e l'eccezione di accodamento. Nell'app sono fallite le tre prove nuove del consenso. |
| `f5a-g2-mirato` | App 23/23, core 89/90. Tutte le prove rosse del lotto precedente sono passate. Nuovo fallimento in `largePcmBufferKeepsSampleCount` per capacità negativa del ricampionatore. |
| `f5a-g2-limiti` | Core 43/47 prima degli ultimi ritocchi. Oltre al ricampionatore, `slowSeekIsNotACodecStall` ha riprodotto il falso stallo, `busySenderNeedsNoFiveSecondLoop` ha contato quattro richieste di primo piano al posto di una, `statusSkipsWordPagesAfterRestart` ha rilevato la rilettura del testo semplice allo stesso avanzamento. |
| `f5a-g2-core` | 112/112 in core, comprese le prove di migrazione e copia preventiva e la rilettura di un lavoro misto vecchio e nuovo. |
| `f5a-g2-finale` | Prima corsa completa su `fdde6e3`, tre cartelle XML svuotate e tutti e sei i task con `--rerun`. Dopo 31 min 25 s di coda, Gradle ha concluso in 17 min 29 s. Core 1.400/1.400, app 156/156, feature 765/766. Unico errore in `CropOnlyTest.cropDialogCancelConfirmWorksInModalRoot`, scaduti i 10 s di attesa della rotazione abilitata a riga 135. Lint senza errori, assemble e dex verdi. |
| `f5a-g2-finale2` | **PASS** sullo stesso `fdde6e3`, senza modifiche al ritaglio o alle prove. Nuovo svuotamento verificato delle tre cartelle XML. Tutti e sei i task con `--rerun` e `--continue`. Dopo 24 min 38 s di coda, Gradle ha concluso in 8 min 39 s. Posto 3 rilasciato. |

### Esito finale del giro 2

| Modulo | XML | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|---:|
| `core-assistant` | 169 | 1.400 | 0 | 0 | 0 |
| `feature-assistant` | 108 | 766 | 0 | 0 | 0 |
| `app` | 21 | 156 | 0 | 0 | 0 |
| **Totale** | **298** | **2.322** | **0** | **0** | **0** |

- 18 prove nuove, nome più lungo di 37 caratteri. Alcune verifiche aggiuntive, fra cui il recupero del lavoratore
  di rete e la compatibilità delle pagine miste, non hanno avuto un'esecuzione rossa separata.
  `AssistGateActivityTest` 23/23, `CropOnlyTest` 2/2, `Migration15To16Test` 2/2,
  `StrictToolExecutionTest` 5/5 e `PromptTokenBudgetTest` 2/2.
- `:app:lintDebug` superato con 0 errori, 42 avvisi e 1 suggerimento. `:app:assembleDebug` superato.
  `:app:verificaMetodiDexDebug` superato, massimo 28.949 su 60.000 e massimo di PampAI 11.453 su 20.000.
- `git diff --check origin/main..HEAD` vuoto, con `origin/main` aggiornato a `745920b`. Il codice provato è quello
  del ramo della .5a. Nessuna integrazione di main in questo giro.

Chiusi O C-1 e C-2 e S C-1…C-4. Nessun «da correggere» rimasto aperto.
