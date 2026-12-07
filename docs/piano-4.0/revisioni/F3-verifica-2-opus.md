# F12.pampai.3 · Verifica finale indipendente (giro 2) — Opus

- **Worktree:** `D:\t3-worktrees\pampai\f12-3` · ramo `f12/3-memoria`
- **Delta verificato:** `429ead8..745a7a9` (HEAD `745a7a9`, ultimo commit di codice `a19e733` — `2026-12-07T07:10:06Z`)
- **Build root:** `D:/pampai-build/f12-3`
- **Metodo:** lettura del codice reale del delta (diff + file completi di `MemoryVault`, `MemoryJournal`, `MemoryRepository`, `MemoryRoomSync`, `AssistantEngine`, `MemoryMigrationStartupStep`, `ResearchProfile`, `ResearchSources`, `ExclusionScopes`, `DatabaseRecovery`/`DatabaseArchive`, UI chat/profilo/sessione) e degli artefatti già prodotti. **Gradle non rilanciato**, nessun sorgente modificato, nessun commit, `local.properties` non letto.

---

## Verdetto

# ❌ NON SI UNISCE

Undici rilievi su dodici sono risolti bene e senza regressioni che io abbia trovato. Gli artefatti sono integri: 829/829 verdi, XML freschi, firme APK valide, schema v8 ed `engine/` intatti.

Resta però **un rilievo bloccante (B1)**, introdotto proprio dal fix **R7**. Dopo «Ricomincia con un archivio nuovo», e in generale per chiunque abbia la tabella `memories` vuota e una storia di recupero, la cassaforte della memoria **non si apre più, da nessun ingresso e per sempre**. Neanche `retryOpen()` la sblocca e la UI non offre alcuna via d'uscita. La memoria resta in sola lettura su una Room vuota e non accetta nuovi ricordi.

La correzione è circoscritta (vedi B1). Dopo il fix e un giro di prove mirate si può unire.

---

## Tabella R1–R12

| ID | Esito | Note dalla verifica sul codice |
|---|---|---|
| **R1** | ✅ Solido | `excludedInResearch` ed `excludeAskInResearch` scrivono senza `grant` solo per i campi con `ExclusionScopes.family != null`; le chiavi di chat senza prove non scrivono nulla. `forgetPendingMatching` usa `blocksValue`, che per un campo di chat non è "related", quindi niente falsi positivi sui `PENDING` della ricerca. Residuo minore: vedi m3. |
| **R2** | ✅ Solido | `supersedeOtherActive` su `OutcomeUpdated` (in `settle` e in `activated`). `undo` rileva il ripristino a parità di `id` e chiama `reverted`, che rende `FORGOTTEN` la versione annullata e riattiva il `SUPERSEDED` più recente (`reactivateSuperseded` è **solo una `@Query` sul DAO**: nessuna entità o colonna nuova). `supersededInResearch` copre anche `USER_STATEMENT`. Il motore filtra `promptBlockWithout` contro il book vivo quando `bookReady()`. `ProfileRoute` nasconde i `PENDING` e mostra il titolo «Come iniziare». |
| **R3** | ✅ Solido | `correct` scrive nel book prima di Room e mappa ogni esito (Refused / NotAllowed / altro → `Failed`); se Room fallisce fa `undo` nel book. `forgetOnly` non scrive in `aria_exclusions` (lo fa ancora solo `forgetAndExclude`, che è esplicito). `FORGET_KEY` passa dal registro anche a cassaforte `Unreadable` e Room viene pulita subito. |
| **R4** | ✅ Solido | `prompt()` e `verifySourcedLive` controllano che tutti i grant delle prove siano `enabled` in `aria_grants` (un grant che manca = bloccato, fail-closed). Il motore ricontrolla prima dell'invio, in `memoryFenced` (a ogni dispatch), dopo lo stream e dentro `turnPrivacy.commit`; con ricordi di fonte bufferizza l'output, non scrive parziali e mette `turnSafe = false`. `keepCached` controlla `leafId == historyLeafId`. Tutte le revoche durevoli passano da `withDurableIntent`, cioè registro prima del book e rimozione dal registro solo a scrittura riuscita. `readOnly` usa `archiveOf(v)`. Residuo minore: vedi m1. |
| **R5** | ✅ Solido | Ordine dei lock: `ResearchSources.lock` → `MemoryVault.mutex` → `MemoryJournal.mutex`, sempre in questo verso. Dentro `MemoryJournal.locked{}` non si prende mai il mutex della cassaforte (`readState` e `onEmpty` toccano solo `StateFlow` e campi). **Nessun deadlock possibile** fra revoche e `retryOpen`. La gara è chiusa: `addIntentAndReadState` e `drainCheckOrPublish` lavorano sotto lo stesso `journal.mutex`, quindi una revoca o è vista dal ciclo di drenaggio prima di `Ready`, o vede `Ready` e si applica sotto `vault.mutex` (`hasIntent` evita la doppia applicazione). Il registro corrotto o vuoto fallisce chiuso (`load()` lancia, `openLocked` resta `Unreadable`, `readOnly` ripiega su `emptyList`). |
| **R6** | ✅ Solido | `SENTINEL` rimossa. Il controllo è in sola lettura (book senza ricordi né esclusioni + `hasMigratableRoomData`) e la rimozione dei segni usa `commit()`, che se fallisce porta a `BLOCKED_WRITE_FAILED` prima di scrivere nel book. Ogni `commit()==false` dà `BLOCKED_WRITE_FAILED`. Il contatore `preparerRuns` evita la seconda `migrateWith`. Un falso positivo (es. dopo «Dimentica tutto») non fa danni, perché reimporta solo righe ancora vive in Room. |
| **R7** | ❌ **Regressione (B1)** | Il meccanismo funziona: `beforeOpenGuards` gira prima di `opener`; nessun I/O nel costruttore `@Inject`, solo `Provider` letti dentro il guardiano, su IO; il preparatore fatale porta a `Unreadable`, mentre `UNMAPPED_EXCLUSIONS` resta `Ready`. Ma la condizione del guardiano blocca **per sempre** ogni archivio con `memories` vuota e una storia di recupero. Dettagli sotto. |
| **R8** | ✅ Solido | `corrected` calcola `oldKey` dalla riga legacy (o da `previousText`) prima dell'update e allinea tutte le righe vive (`listAll` = `forgotten = 0`) con lo stesso `textKey`. Usato anche da `reverted`. |
| **R9** | ✅ Solido | `appendMemoryNoticesIfOnActivePath` è transazionale e restituisce `Boolean`. Se la chat è stata cancellata o il ramo è cambiato, rollback nel book (`answer(false)` / `undo`) e pulizia dell'outbox. `replayOutboxOnce` è protetto da `Mutex`, parte da `ChatViewModel.init` e imposta `outboxReplayed` **solo a successo**. Residui minori: m4, m5. |
| **R10** | ✅ Solido | `onHide()` e il nuovo `onDestroy()` di `SessionController` chiamano `onSessionClosed`; `PampaiSession.onDestroy()` ha anche il fallback su `engine.closeConversation`. In `MemoryCards.sync`, una card con ricordo `edited` o con testo diverso diventa `stale`. `edited` vale `true` solo dopo `book.correct` (in `AiMemoryBook` torna `false` su remember/update), quindi nessun falso stale. |
| **R11** | ✅ Solido | `SharedMessageProvenance` usa `SharedPreferences` (schema v8 intatto) ed è pulito in `delete` e `deleteAll`. Su `Anchor.Regenerate` il motore rilegge la marcatura e `ChatViewModel.regenerate` passa `source="share"`. `draftSource` sta in `SavedStateHandle` (con costruttore secondario per i test); `ComposerState.Saver` salva `[text, source]`; `startVoice` riazzera la sorgente. Residuo minore: m6. |
| **R12** | ✅ Solido | Le app delle prove sono controllate in `rememberResearch`, in `answer(accept=true)` (mappa in memoria + join Room `aria_profile→dependencies→evidence→grants`, che regge anche dopo un riavvio) e in `setAppBlocked` (chiude i `pending` multi-app). `forgetAndBlockApp` è atomico ed è passato dal registro (`FORGET_AND_BLOCK_APP`). Igiene: `sectionFor` e `assertNotNull(res.answer)` presenti. |

---

## Rilievi bloccanti

### B1 — R7: il guardiano dell'archivio sospetto blocca la cassaforte per sempre dopo «Ricomincia» (e dopo qualsiasi recupero storico con `memories` vuota)

**Dove:** `MemoryVault.kt:103-106` (registrazione nel costruttore `@Inject`), `MemoryVault.kt:341-351` (`archiveDefenseReason`), `MemoryVault.kt:275-279` (`openLocked`), `MemoryMigrationStartupStep.kt` (`attachTo`, difesa ormai incondizionata).

**Meccanismo:**
1. `archiveDefenseReason` restituisce `BLOCKED_EMPTY_WITH_BROKEN` quando **`db.memories().countAll() == 0`** e c'è almeno una di queste condizioni: `persistentHistory() ∈ {RESET, KEPT_IN_PLACE, FRESH_START}`, `setAside` non vuoto, oppure file `broken-*` presenti.
2. Dopo F12.pampai.3 **la tabella `memories` di Room non riceve più righe nuove**. Con la cassaforte presente, `MemoryRepository.add` scrive solo nel book; `insertRoomLegacy` serve solo quando `vault == null`. Quindi un archivio nuovo, o un utente che non ha mai avuto ricordi legacy, ha `countAll() == 0` **per sempre**.
3. Le condizioni di storia non si azzerano mai. `startFreshArchive` aggiunge a `setAside` e niente toglie da lì; `persistentHistory()` restituisce `FRESH_START` se `setAside` non è vuoto; `dismissHistory()` "segna solo che la persona l'ha visto, e lo stato resta" (lo conferma anche `c5DismissedResetStillBlocks`); i file `broken-*` non vengono mai cancellati, per scelta.
4. Con R7 il guardiano gira su **ogni** `openLocked`, quindi su `ensureOpen` e su `retryOpen`, da qualsiasi chiamante, e anche con i segni a 7.

**Scenario concreto:** la persona usa «Ricomincia con un archivio nuovo» (`FreshStart.confirm`). L'archivio in uso diventa `pampai-2.db`, con `memories` vuota e `setAside = [pampai.db]`. Da quel momento ogni `ensureOpen` e ogni `retryOpen` vanno in `Unreadable`, in modo permanente:
- la pagina Memoria mostra «Non riesco a leggere la cassaforte…»;
- `add`, `remember`, `afterTurn` e `rememberResearch` restituiscono `-1` o `OutcomeNotAllowed`;
- il prompt ripiega su una Room vuota;
- `MemoryInboxHandle` rifiuta tutto.

Eppure la sezione da aprire (`ai-memory-pampai-2`) è **nuova e vuota**: aprirla non mette a rischio niente.

Lo stesso blocco permanente colpisce chi ha una storia `RESET`/`KEPT_IN_PLACE` o un file `broken-*` e non ha mai avuto righe legacy in `memories`. In quel caso può esserci perfino un book **pieno**, creato dopo la migrazione, che diventa invisibile. Prima di R7, con i segni a 7, la difesa veniva saltata e la cassaforte si apriva comunque dagli altri ingressi.

**Perché i test non lo vedono:**
- `r7SuspiciousBlocksDirectEnsure` e `c5FreshStartNoOpenNoMark` controllano solo che la cassaforte *non* si apra.
- Nessuna prova controlla che dopo «Ricomincia» la memoria torni utilizzabile, o che un utente senza righe legacy ma con una storia di recupero possa ancora aprire il proprio book.
- Le prove `MemoryR2VaultTest` che usano `pampai-2.db` non installano il guardiano.

**Correzione suggerita** (spetta a chi implementa scegliere quale):
- Limitare il guardiano al caso in cui c'è davvero qualcosa da perdere. In concreto: bloccare `opener` solo finché il passaggio per *quell'archivio* non è ancora fatto (segni ≠ 7) **e** l'archivio non è uno nuovo creato da `startFreshArchive`. Per un archivio nuovo la sezione `ai-memory-<archivio>` è vergine: va aperta, e i segni vanno messi a 7 con «niente da passare» (tenendo `c5FreshStartNoOpenNoMark` coerente con la nuova semantica, oppure aggiornandolo motivandolo).
- In alternativa, oppure in aggiunta: offrire una via d'uscita esplicita. Per esempio, la conferma della persona sull'avviso di storia (o un «Usa comunque la memoria» nella pagina Memoria) registra un consenso persistente per quell'archivio, e il guardiano lo rispetta.
- Prove rosse da aggiungere:
  1. `startFreshArchive` → `MemoryRepository.add`/`remember` riesce e la cassaforte è `Ready` sulla sezione `-pampai-2`;
  2. storia `RESET` + `memories` vuota + book già popolato con segni a 7 → la cassaforte si apre e i ricordi restano visibili;
  3. avviso di recupero **aperto** → resta bloccata (non deve regredire).

---

## Rilievi minori (non bloccanti)

- **m1 — R4, finestra dopo una scrittura fallita a cassaforte `Ready`.** Se `applyOnReady` lancia (I/O, disco pieno), Room è già pulita e l'intento resta nel registro, che però si drena solo al prossimo `openLocked`, cioè al riavvio del processo. Fino ad allora `forgetAll`/`forgetFromApp`/`forgetKey` lasciano i ricordi vivi nel book, quindi nel prompt e nella pagina Memoria. `forgetFromGrant` è invece coperto dal filtro su `aria_grants`. R4.2 è rispettato alla lettera (la revoca non si perde); come rinforzo si potrebbe far filtrare `prompt`/`listAiMemories` anche sugli intenti ancora presenti nel registro.
- **m2 — Cambio d'archivio contemporaneo a una revoca.** In `withDurableIntent`, ramo `Ready`: se `bindArchive` chiude e riapre la cassaforte su un altro archivio fra `addIntentAndReadState` e `vault.mutex`, l'intento (marcato col vecchio archivio) viene applicato al book del **nuovo** archivio. È estremamente raro e porta al massimo a una revoca in più, non a una fuga di dati.
- **m3 — R1, esclusione per singolo grant con campo non mappato.** Il ramo «per grant dalle prove» scrive `ProfileExclusion(field = <chiave di chat>, grantId = g)`. In `blocksRead`, `family(field) == null → true` blocca **tutte** le letture di quella fonte (e delle fonti gemelle). Oggi è un caso limite, perché i fatti della ricerca hanno sempre campi di famiglia (`dependencies.all { it.field == field }`), però va tenuto presente se in futuro nasceranno ricordi di chat con prove.
- **m4 — R9, finestre residue.** (a) Fra `memory.afterTurn` e `recordOutbox` c'è ancora una query (`isOnActivePath`): se il processo muore lì, resta un ricordo orfano senza traccia nell'outbox. Il piano chiedeva di scrivere l'outbox subito dopo il risultato del book. (b) `rollbackAfterTurnNotices` ingoia gli errori con `runCatching` e poi `deliverNotices` pulisce comunque l'outbox: se `undo` fallisce, l'orfano resta senza alcuna traccia.
- **m5 — `replayOutboxOnce` controlla solo che il messaggio esista, non che sia sul ramo attivo.** Le card di un ramo abbandonato finiscono su quel messaggio invece di essere annullate. Era già così prima di questo delta.
- **m6 — R11, composer e voce.** `startVoice` riazzera `draftSource` nel ViewModel, ma `ComposerState.source` resta `share` se il testo condiviso rimane nel campo. `LaunchedEffect(composer.source)` non riparte perché la chiave non cambia, quindi un invio testuale successivo dello stesso testo condiviso partirebbe come `app`. È coerente con la lettera di R11.3, ma andrebbe allineato riazzerando anche `composer.source`, oppure tenendo `share` finché quel testo resta nel campo.
- **m7 — Ipotesi teorica di stallo fra Room e cassaforte.** `turnPrivacy.commit { verifySourcedLive(...) }` gira dentro una transazione Room. Se in quel momento la cassaforte è `NotOpened` (solo dopo un `bindArchive` a metà turno), `ensureOpen` attende `vault.mutex` mentre un altro `openLocked` lo tiene e aspetta la connessione di scrittura di Room per i preparatori. Si può evitare leggendo `memory.listAiMemories()` prima della transazione e, dentro, ricontrollando solo `aria_grants` e lo stato `Ready` senza aprire la cassaforte.

---

## Integrità degli artefatti (verificata sul PC, senza Gradle)

| Controllo | Esito |
|---|---|
| XML `D:\pampai-build\f12-3\{core-assistant,feature-assistant,app}\test-results\testDebugUnitTest\TEST-*.xml` | **125 file, 829 test, 0 fallite, 0 errori, 0 saltate.** `core-assistant` 88/618 (`07:22:08Z`–`07:23:30Z`), `feature-assistant` 28/141 (`07:28:29Z`–`07:30:14Z`), `app` 9/70 (`07:22:14Z`–`07:22:27Z`). **0 XML stale** rispetto ad `a19e733` (`07:10:06Z`). |
| Nuove suite | `MemoryR2VaultTest` 24/24, `MemoryR2EngineTest` 9/9, `MemoryR2UiTest` 6/6, tutte verdi. |
| `app-debug.apk` | 123 698 182 B, SHA-256 `9B37B0C6…7243BB03` (coincide con il rapporto). `apksigner` 37.0.0: **Verifies**, v3 = true, DN `CN=Pampa, O=PampaStore, C=IT`, cert `825738500ce9…25637e43`. |
| `app-prova.apk` | 17 689 119 B, SHA-256 `677B3337…68D32B1B` (coincide). **Verifies**, v3 = true, stesso firmatario. |
| Schema Room | `PAMPAI_DB_VERSION = 8`; `8.json` SHA-256 `80a057a1…71b8db55`, identico a `429ead8`. Nel delta `DurableEntities.kt` ha solo una nuova `@Query` sul DAO (nessuna entità o colonna). |
| `engine/` + `engine.properties` + `core-assistant/schemas` | `git diff 429ead8..745a7a9` vuoto. |
| Worktree | pulito, HEAD `745a7a9`. |

---

## Cosa serve per unire

1. Correggere **B1** (guardiano R7) aggiungendo le tre prove rosse indicate (archivio nuovo utilizzabile, storia + book pieno con segni a 7 utilizzabile, avviso aperto ancora bloccante).
2. Rilanciare la suite completa via `gradle-slots` e rifare il conteggio degli XML.
3. I rilievi minori m1–m7 si possono rimandare a una fase successiva; m4(a) e m6 costano poco e conviene chiuderli insieme a B1.
