# F12.pampai.5a · La trascrizione lunga per Pampa Notes (il motore) — report

Ramo `f12/5a-trascrizione` (da `main@5c15c529`), engine `2f13ea06` (non toccato, `git -C engine status` vuoto).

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
