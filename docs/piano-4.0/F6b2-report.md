# Report · F12.pampai.6b2 — Le azioni

Ramo `f12/6b2-azioni` nel worktree `D:\t3-worktrees\pampai\f12-6b2`, base `main @ 916db3c` (Engine R36 `9ef28de4`,
non toccato). Solo PC, **niente push** (l'aggiornamento dell'orchestratore del 12/12 vale sopra il § 12 del brief).
Nessun emulatore né dispositivo: i collaudi del § 10 li fa partire l'orchestratore.

## 0. In breve

- **Fatte le tappe 1–6** dell'ordine di consegna, un commit per tappa, più i copioni del § 10.1.
- **Linea di taglio usata:** la tappa 7 («Nuova chat da qui», con la v15) passa alla **`.6b2-bis`** sullo stesso ramo.
  **Room resta alla v14**; la v15 resta riservata alla `.6b2-bis` (§ 1).
- **Suite completa** (`--rerun`, XML freschi): **verde** sull'ultimo commit di codice `10d8fb9`: `core-assistant` 1.066 prove, `feature-assistant` 549,
  `app` 134, **0 fallite, 0 errori, 0 saltate**; `assembleDebug`, `assembleProva`, `lintVitalProva` riusciti,
  `verificaMetodiDex` verde su `debug` e `prova` (§ 5.4).
- **APK** in `D:\pampai-build\f12-6b2\consegna\`: `app-debug-10d8fb9.apk` (SHA-256
  `17f8ca035a2c3d536161d2aabea353f62865292a6f437bc16c0a788ab69ca5f3`) e `app-prova-10d8fb9.apk` (SHA-256
  `b951f6e70ab35684c521e4720d5d71181b59f53feb6e2aa26f3fd6e59ef95160`), firmati (schema v3, `apksigner verify`: «Verifies»).
- **Mutazioni** (§ 9.8): le cinque che riguardano le tappe 1–6, più quattro sulle note della tappa 1, tutte rosse (§ 5.3).

| Tappa | Commit | Cosa |
|---|---|---|
| 1 | `f7d4432` | le note aperte della `.6b1` (§ 8), N-15 e D-H |
| 2 | `d1549d1` | il testo giusto: il ripiego di P-60, «Copia», «Copia come testo semplice» |
| 3 | `701b262` | la riga delle azioni a richiesta, i menu, «Seleziona testo» (ripiego di P-43) e il contrasto (G4) |
| 4 | `4494d40` | «Leggi ad alta voce» e il registro `AriaVoce` |
| 5 | `0959052` | le varianti di «Rigenera ▾» |
| 6 | `c135f10` | «Condividi»: la chat come file Markdown |
| — | `1c29411` | i copioni `codice`, `varianti`, `link` (§ 10.1) |
| — | `10d8fb9` | la prova di D-H corretta (§ 5.4) |
| — | (questo) | questo report |

## 1. La linea di taglio: la tappa 7 passa alla `.6b2-bis`

**Perché.** La tappa 7 è la più grande del pacchetto e l'unica che tocca lo schema: la copia del ramo mostrato con gli
allegati e le scritture del registro per linea (§§ 6.1–6.3b), la v15 con `15.json`, `Migration14To15Test` e le prove
di migrazione aggiornate (§ 6.5), `keep` in `dropTemporary` (§ 6.6), la guardia `copying` (§ 6.7), il segno del ramo
nella barra e nel cassetto (§ 6.8), e le sue prove (§§ 9.5, 9.5b). Le tappe 1–6 hanno preso tutto il tempo di questo
giro. Fare la tappa 7 di corsa avrebbe voluto dire una migrazione dello schema senza il tempo per provarla bene, ed è
proprio il caso per cui il brief ha messo la linea di taglio. Nessun difetto dell'engine ha pesato sulla scelta.

**Cosa vuol dire, oggi, sul ramo:**
- `PAMPAI_DB_VERSION` resta **14**; nessuno schema toccato (`core-assistant/schemas` identica alla base); `14.json`
  **non** è ancora fra gli immutabili (lo diventa col commit della v15).
- Nella chat **non c'è** la voce «Nuova chat da qui», né l'azione di TalkBack, né il segno del ramo.
- Il file Markdown (tappa 6) sa già scrivere «Continuata da «‹nome›»» (`ChatMarkdownExport.Header.forkedFrom`, provato
  in `onlyTheShownBranchInOrder`), ma oggi nessuno lo riempie: lo collega la `.6b2-bis` con `forkOrigin`.
- Le mutazioni del § 9.8 legate al ramo (i file condivisi invece che copiati, i gettoni copiati, `dropTemporary` senza
  `keep`, `delete` che non azzera `forkedFromId`, le scritture del registro non copiate) passano alla `.6b2-bis`.
- Le decisioni D-2, D-5 e D-6 di Alessio entrano con la `.6b2-bis` (§ 4).

## 2. Le tappe

### 2.1 Tappa 1 · Le note aperte della `.6b1` (§ 8), N-15 e D-H

| Nota | Cosa si è fatto | Prova |
|---|---|---|
| V3, rilievo 1 (il «Sì» senza candidate) | `ToolReceipt.createdAtMillis` (dal campo che `OperationEntity` ha già: nessuno schema); il «Sì» ricorda l'ora del tocco (`YesTap`); un «Sì» senza candidate si lega solo a una scrittura nata **prima** del tocco | `ChatHapticsTest.yesWithoutCandidatesSparesLaterWrite` |
| V3, rilievo 2 (le due attese) | il commento di `waitTicks` corretto; la prova segue l'ordine vero | `ChatHapticsTest.twoEngineWaitsInRealOrder` |
| V3, rilievo 3 (l'annuncio e «min») | l'annuncio di TalkBack di un fallimento prende i servizi al limite della domanda (`limitedFor`: `limitedProviders` della domanda più i cambi di servizio della corsa, `switches`), la stessa frase della bolla; `durationWords` a parole intere («circa 40 secondi», «circa 7 minuti», «circa un'ora», «circa N ore») | `ChatHapticsTest.announcementNamesAllLimited`, `AriaFailuresTest.dayWaitsInWholeWords` e le attese aggiornate |
| V3, rilievo 4 (l'annunciatore con la chat dietro) | prova nuova | `ChatBubblesTest.announcerQuietWithPageBehind` |
| O1 / **D-4** (errore e tick d'inizio attesa insieme) | un colpo solo, quello d'errore: `emitWaitStart()` non suona se un `Error` è suonato da meno di 300 ms (`ERROR_QUIET_MS`), sia per il riprovo di PampAI sia per l'attesa dell'engine. Il tick di quando Aria riprova resta | `ChatHapticsTest.autoRetryTicksAtStartAndRetry` (aggiornata), `everyMomentLeavesItsEventOnce` |
| G4 della `.6a` | tappa 3 | § 2.3 |
| `FromAppsSearchUiTest.showAllBringsBackWholePage` | tenuta d'occhio nella suite completa | § 5.4 |
| **N-15** (la risposta dopo il riprovo automatico come «2/2») | **di serie il tentativo fallito non resta una versione se non ha testo.** `ConversationsRepository.dropEmptyFailedSiblings`: dopo una risposta riuscita di «Rigenera»/riprovo, toglie le sorelle della stessa domanda FAILED o CANCELLED, **senza testo**, **senza scritture** nel registro e senza messaggi figli; con loro se ne vanno le loro righe (registro, allegati, corse, scambi, riassunti) e le loro voci nell'indice della ricerca. Chiamata da `AssistantEngine.pruneFailedAttempts`, in una funzione sua, solo per `Anchor.Regenerate`, dopo `commitTurn` e dopo `acceptResearch`; un errore lì non tocca la risposta | `ConversationsTreeRepositoryTest.failedEmptyAttemptIsNoVersion`, `attemptsWithTextOrWriteStay` |
| **D-H** (lo sfarfallio del tasto dopo l'invio) | due cause: (1) il primo fotogramma dopo il tocco non aveva ancora la guardia (`AssistantComposer.tap` ora mette `guarded = true` subito, insieme a `guardStamp`); (2) fra l'invio e il primo `busy` della corsa il tasto tornava al microfono: `ChatComposer` tiene lo Stop per al più `SENT_HOLD_MS` = 1 s dopo un invio accettato, finché la corsa non parte o lo stato vivo non cambia; con del testo nuovo nel campo il tasto torna Invia | `StopGuardLookTest.noFlickerRightAfterSend`, `stopHoldEndsWithoutBusy` |

### 2.2 Tappa 2 · Il testo giusto (§§ 2.1, 2.2, 3)

- **Il ripiego di P-60** (`C/chat/AriaChips.kt`, nuovo; `C/chat/MarkdownCode.kt`, nuovo): `AssistantEngine.repairAnswer`,
  in una funzione sua, rilegge il testo grezzo della risposta (l'ultimo `Message.Assistant` dello scambio) e toglie i
  marcatori dei chip **solo fuori** dai blocchi recintati (anche non chiusi) e dagli spezzoni in linea. **La rete di
  sicurezza:** il testo riparato, ripulito come fa `ChipParser`, deve dare esattamente il testo dell'orchestratore; se no
  si tiene quello com'è. Un chip il cui marcatore sta solo nel codice si toglie (è codice, non un invito).
- **Mentre arriva** (`F/chat/AriaMarkdown.kt`): il chip aperto si taglia solo fuori dal codice; dentro uno spezzone in
  linea, e nella coda aperta di uno spezzone, fra le due `[` va un U+2060 (WORD JOINER) perché il Markdown dell'engine
  non lo prenda per un chip. Il testo salvato non cambia.
- **«Copia»** copia il testo salvato (Markdown, col codice intero); **«Copia come testo semplice»** passa da
  `FluidMarkdownParser.plainText(…, includeCode = true, bullets = true)` dopo `MathText.rewrite`.
- `PlainText.inline` (la voce) toglie i marcatori dei chip solo fuori dal codice in linea.
- Prove: `AriaChipsTest` (8), `AnswerFailureBranchesTest.codeAnswerKeepsDoubleBrackets`, `AriaMarkdownTest`
  (`inlineCodeKeepsDoubleBrackets`, `plainCopyKeepsCodeAndBullets`, `openCodeIsNotCutWhileArriving`; adattate
  `noOpenChipInAnyFrame` e `savedTextIsUnchanged`).

### 2.3 Tappa 3 · La riga delle azioni, i menu, «Seleziona testo», il contrasto (§§ 1, 7.1, G4)

- `F/chat/AnswerActions.kt` (nuovo): `AnswerActions` si sposta qui da `ChatMessages.kt`; `AnswerAction` (bersaglio
  48 dp, icona 20 dp); `RegenerateMenuButton` (la freccia e la piccola ▾), `MoreActionsButton`; i menu dell'engine
  (`rememberFluidContextMenu` + `FluidContextAction`, mai un `DropdownMenu`); le azioni di TalkBack.
- **La riga a richiesta anche sull'ultima risposta**: un tocco sulla bolla la apre e la chiude; un tocco su un chip non
  la apre; le versioni restano sempre visibili; sotto una risposta fallita restano Copia, «Riprova», Condividi e
  Dettagli. La riga è un `FlowRow` con `spacedBy(0.dp)`.
- **La riga:** Copia, Leggi (o Ferma), Rigenera ▾ (la freccia rifà la risposta, la ▾ apre le varianti), Condividi,
  **⋯** (Altre azioni). Un comando rapido non ha Rigenera; con Aria al lavoro altrove Rigenera è spento.
- **La pressione lunga** apre lo stesso menu di **⋯** (con `FluidHapticEvent.Open`, una vibrazione): Copia come testo
  semplice, Leggi (o Ferma la lettura), Seleziona testo; l'anteprima che si alza è la bolla, o le prime righe se la
  risposta passa i 600 caratteri. Niente menu mentre Aria scrive.
- **TalkBack** ha le stesse azioni senza aprire la riga: Copia, Copia come testo semplice, Leggi, «Rigenera: apre le
  varianti», Condividi, Seleziona testo, più le frecce delle versioni.
- **«Chiedi a ‹servizio›»** per i servizi pronti diversi da quello che ha risposto, con la regola «Solo modelli
  gratuiti» (`askableProviders`); oltre tre, nel sottomenu «Chiedi a un altro servizio».
- **«Seleziona testo»** (ripiego di P-43, `F/chat/SelectTextSheet.kt`, nuovo): un foglio
  `FluidGlassModalPortal(presentation = Sheet)` col testo salvato in `FluidMarkdown(selectable = true)`, «Copia tutto» e
  «Chiudi».
- **Il contrasto (G4):** l'icona è `onSurface` con l'alfa calcolata da `answerActionAlpha` per arrivare a **7:1** fra il
  colore dichiarato e il fondale del tema (`surfaceContainerLowest`), con un minimo di 0,72; spenta 0,38 come
  l'engine. Perché 7:1 e non 4,5:1: la prova al PC misura il colore dichiarato, mentre il criterio del brief è sul pixel
  del tratto, che l'antialiasing di un tratto sottile abbassa; il margine serve a stare sopra 4,5:1 sul pixel. Numeri
  della prova (`iconContrastInBothThemes`): in chiaro alfa 0,72 e **7,50:1**, in scuro alfa 0,72 e
  **9,02:1**: in tutti e due i temi basta il minimo. **Il pixel si misura nel collaudo** (A1 in chiaro, B5 in scuro).
- Prove: `AnswerActionsTest` (13), `UiCorrectionsTest` e `StopGuardLookTest` adattate.

### 2.4 Tappa 4 · «Leggi ad alta voce» (§ 4)

- `PlainText.reading`: ogni blocco recintato diventa la frase «Qui c'è un blocco di codice, lo trovi nella chat.»; il
  codice in linea si legge; i marcatori dei chip no. `AriaSpeaker.readAloud` riparte da capo e legge le frasi con la
  voce scelta (telefono o cloud).
- `ChatViewModel.reading` (l'id della risposta letta): «Leggi» diventa «Ferma» solo su quella risposta. La lettura si
  ferma col tasto, con «Zitta» nel campo, con una domanda nuova, «Rigenera» o una variante, aprendo un'altra chat o una
  nuova, e uscendo dalla chat (`ON_STOP`, non nella rotazione: **D-3**).
- **La fine della lettura** si decide col silenzio: `speaking` che torna falso e resta falso per 1,5 s (telefono) o 4,5 s
  (cloud). Fra due frasi la voce torna un attimo a «non parla», e la cloud sintetizza la frase dopo in al più 4 s.
  **Se la voce non parte**, «Leggi» torna dopo 5 s (telefono) o 15 s (cloud). `AriaSpeaker` non dice in modo semplice
  quando una lettura è in preparazione, quindi un tempo fisso [O].
- **Il registro `AriaVoce`** (`C/voice/AriaVoiceLog.kt`), senza contenuto: `inizio risposta=<id> frasi=<n>
  codice_saltato=<m>`, `fine`, `fermata motivo=<tasto|campo|domanda|uscita|altra>`. Va nel logcat solo nelle build con
  `BuildConfig.TEST_VARIANT` (`debug` e `prova`): l'aggancio è una riga in `PampaiApplication.onCreate`, non in
  `app/src/diProva`. Nella release il registro non scrive niente.
- Nessuna vibrazione nuova.
- Prove: `ReadAloudTest` (6), `AnswerActionsTest` aggiornata.

### 2.5 Tappa 5 · Le varianti di «Rigenera ▾» (§ 5)

- `C/runtime/AnswerRewrite.kt` (nuovo): Più breve, Più dettagliata, Più semplice, Più formale, con le frasi del brief.
  `AssistantRequest.rewrite`; la variante passa da `ChatViewModel.regenerate`, cioè dalla stessa strada di «Rigenera»
  (stesso modello, stesso livello, `strictToolExecution = true`).
- `PromptBuilder`: la riga della variante e la riga sulle azioni («Riscrivi solo il testo: non rifare azioni sul
  telefono o nelle app.»), poi la risposta di prima
  sotto la sua intestazione, **nel contesto in coda alla domanda** e **prima** del blocco dei ricordi, che resta
  l'ultimo. Il prompt di sistema non cambia. La risposta di prima viene da Room (`rewriteSourceOf`), al più 6.000
  caratteri col taglio; le righe uguali a un'intestazione del contesto si neutralizzano con «› ». Nessun testo di
  prima per le risposte non finite bene, per i turni privati o di ricerca e per gli scambi col sigillo (lì va solo la
  riga).
- **Il contesto «spogliato»** che resta nella storia si ricostruisce senza ricordi e senza la risposta di prima
  (`strippedTurnContext`): la riga della variante resta, così la domanda dopo sa perché la risposta è diversa.
- Il menu: le quattro varianti, poi «Chiedi a…». Niente varianti sotto una risposta di ricerca. Nessuna etichetta sulla
  versione (§ 5.6).
- Prove scritte **prima del codice** (`RewritePromptTest`, 6): `systemPromptSameWithAndWithoutRewrite`,
  `strippedContextSameAsTodayWithoutRewrite`, più `rewriteLineBeforeMemoryLast`, `everyRewriteHasItsLine`,
  `sourceCannotFakeAHeader`, `longSourceIsCutAtSixThousand`. `RewriteEngineTest` (3):
  `variantIsStrictAndCarriesItsLine`, `sourceDoesNotStayInHistory`, `variantDoesNotRedoTheAction` (la scrittura già
  fatta blocca con «serve un nuovo comando esplicito», nessuna seconda scrittura). `RegenerateVariantsTest` (5).

### 2.6 Tappa 6 · «Condividi»: la chat come file Markdown (§§ 2.3–2.6, D-1)

- `C/chat/ChatMarkdownExport.kt` (nuovo): il testo del file. «# ‹titolo›», «Chat con Aria in PampAI · esportata il
  ‹data› alle ‹ora›», «Chat temporanea» se lo è; per ogni domanda «### Tu · ‹data, ora›», il testo e «Allegati: ‹nomi›»
  (solo i nomi); per ogni risposta «### Aria» e il testo salvato (col codice intero, senza i marcatori dei chip, che il
  ripiego di P-60 ha già tolto). Una risposta fallita dice «_Risposta non riuscita._»; una fermata col suo testo e
  «_Risposta fermata._»; quelle in corso o vuote si saltano. Su titolo, domande, risposte e nomi:
  `AiCredentialText.scrub` («[chiave tolta]») e via gli U+2060. Solo il cammino mostrato (`observeMessages`, la stessa
  lista della pagina). Scrittura con `BufferedWriter`, annullabile, tetto **5 MB** [O] con la riga che lo dice.
- `C/chat/ChatShareFiles.kt` (nuovo): il file va in `cacheDir/fluid-share/chat-‹uuid›/‹titolo›.md`, cioè nella
  cartella del provider che l'engine dichiara già (`FluidShareFiles.Folder`, controllata da una prova in
  `feature-assistant`); l'Uri non porta id. L'indice cartella → chat sta **fuori** da `fluid-share`
  (`cacheDir/chat-share-index.json`). Il lavoro `ChatShareCleanupWorker` sta nello stesso file.
- **La pulizia:** la regola [O] toglie le cartelle `chat-*` con più di un'ora (le cartelle dell'engine restano);
  gira prima di ogni nuovo file, all'avvio (`PampaiApplication`, su IO) e con un lavoro unico a un'ora
  (`REPLACE`) quando il sistema lo permette. **Subito:** con `delete` della chat (anche la temporanea lasciata, che passa
  di lì), con `deleteAll` e col passaggio a un archivio nuovo (`FreshStart`, dopo `recovery.reload()`, il punto di
  PA-25).
- `F/chat/ChatShare.kt` (nuovo): il selettore, con `FluidShareItem.file(…, "text/markdown", titolo)`, l'oggetto della
  mail e «Condividi la chat»; sola lettura.
- **L'attesa:** mentre il file si prepara, il tasto Condividi è spento (un doppio tocco dà un selettore solo); si annulla
  cambiando chat, aprendone una nuova o uscendo, e la cartella a metà si toglie. Le notifiche: «Non sono riuscita a
  preparare il file della chat.» e «La chat è troppo lunga: il file si ferma a 5 MB.».
- Prove: `ChatMarkdownExportTest` (6), `ChatShareFilesTest` (6), `ChatShareTest` (2).

### 2.7 I copioni (§ 10.1)

- `codice`: un blocco Python con `np.array([[1, 2]])`, `grid[[0]]`, `[[0] * 3 for _ in range(3)]` e due righe vuote fra due
  funzioni, `np.array([[1, 2]])` in linea, `[[apri:Meteo]]` in fondo su una riga da solo. Niente link.
- `varianti`: la prima riga dice cosa ha letto nel contesto dell'**ultima** domanda («Versione: più breve», «Versione:
  la prima», «Versione: di nuovo», col numero della risposta del copione), poi un paragrafo e un piccolo blocco Kotlin.
  Niente link.
- `link`: un link Markdown e un indirizzo nudo (`example.com`, `example.org`), **solo per l'emulatore** (B3b).
- `testo` e `lungo` **non hanno link** (`lungo` finisce con il chip `[[impostazioni:chiavi]]`, che non è un link):
  si possono usare sul Tab così come sono.
- Prove: `CopioneAzioniTest` (4), con il giro vero di `codice` in `ChipParser` e nel ripiego di P-60.

## 3. Le scelte [O] coi numeri

| § | Scelta |
|---|---|
| 1.5 | icona `onSurface` con alfa per 7:1 sul colore dichiarato, minimo 0,72; spenta 0,38; bersaglio 48 dp, icona 20 dp, nessuno spazio fra i bersagli |
| 1 | anteprima della pressione lunga: oltre 600 caratteri, le prime righe (3) invece della bolla intera |
| 2.3 | il formato del file come al § 2.6 qui sopra; tetto 5 MB; scrub per messaggio; nome del file dal titolo (`ChatShareFiles.fileName`: solo lettere, cifre, spazi e `-_,()`, il resto diventa `_`; al più 60 caratteri; «Chat con Aria» se non resta niente) |
| 2.4 | l'attesa è il tasto spento finché il file non è pronto (niente rotella) |
| 2.5 | la regola di un'ora; il lavoro unico a un'ora (`REPLACE`), all'avvio e dopo ogni file |
| 4.1 | il codice letto come una frase sola, «Qui c'è un blocco di codice, lo trovi nella chat.» |
| 4.2 | voce che non parte: 5 s telefono, 15 s cloud; fine: 1,5 s telefono, 4,5 s cloud |
| 5.2 | le quattro frasi del brief, più «Riscrivi solo il testo: non rifare azioni sul telefono o nelle app.» |
| 5.3 | la risposta di prima al più 6.000 caratteri; neutralizzazione «› » |
| 5.6 | nessuna etichetta sulla versione |
| D-H | la tenuta dello Stop dopo l'invio, `SENT_HOLD_MS` = 1 s |
| D-4 | `ERROR_QUIET_MS` = 300 ms |
| 6.x | passano alla `.6b2-bis` |

## 4. Le decisioni di Alessio (§ 13)

- **D-1** (Condividi = la chat intera come file Markdown): fatta, tappa 6.
- **D-3** (Leggi si ferma uscendo dall'app): fatta, tappa 4 (motivo `uscita` nel registro), provata con la rotazione che
  **non** la ferma (`rotationKeepsReadingStopEnds`).
- **D-4** (un colpo solo, quello d'errore): fatta, tappa 1.
- **D-2, D-5, D-6** (il ramo, il nome, «Continuata da»): con la `.6b2-bis`. Oggi c'è solo la riga «Continuata da» nel file
  Markdown, pronta e non usata.

## 5. Le prove

### 5.1 Le prove nuove

72 metodi `@Test` nuovi, tutti sotto i 50 caratteri (il più lungo, `strippedContextSameAsTodayWithoutRewrite`, ne ha
40): `core-assistant` 33, `feature-assistant` 35, `app` 4. Elenco per file:

| Modulo | File | Nuove |
|---|---|---|
| core | `AriaChipsTest` | 8 |
| core | `ChatMarkdownExportTest` | 6 |
| core | `ChatShareFilesTest` | 6 |
| core | `RewritePromptTest` | 6 |
| core | `RewriteEngineTest` | 3 |
| core | `ConversationsTreeRepositoryTest` | 2 |
| core | `AriaFailuresTest`, `AnswerFailureBranchesTest` | 1 + 1 |
| feature | `AnswerActionsTest` | 13 |
| feature | `ReadAloudTest` | 6 |
| feature | `RegenerateVariantsTest` | 5 |
| feature | `ChatHapticsTest` | 3 |
| feature | `AriaMarkdownTest` | 3 |
| feature | `StopGuardLookTest` | 2 |
| feature | `ChatShareTest` | 2 |
| feature | `ChatBubblesTest` | 1 |
| app | `CopioneAzioniTest` | 4 |

Adattate: `AriaFailuresTest`, `FailureReturnTimeTest`, `AnswerEndTest` (le parole intere), `ChatHapticsTest`
(`everyMomentLeavesItsEventOnce`, `autoRetryTicksAtStartAndRetry`), `AriaMarkdownTest`, `UiCorrectionsTest`,
`StopGuardLookTest`.

### 5.2 «Rosso prima»

- **Viste rosse davvero durante il lavoro**, prima della correzione del codice: `ChatShareFilesTest`
  (`fileLivesInItsOwnChatFolder`, `deletedChatTakesItsFiles`, `temporaryLeftTakesItsFiles`: l'indice scritto prima della
  cartella, che lo filtrava via); `StopGuardLookTest.noFlickerRightAfterSend` sulla prima versione della guardia di D-H
  (il primo fotogramma, prima di `guarded = true` nel tocco).
- **Scritte prima del codice** (tappa 5, come chiede il brief): `RewritePromptTest.systemPromptSameWithAndWithoutRewrite`
  e `strippedContextSameAsTodayWithoutRewrite`. Non sono state lanciate rosse a parte: il codice è arrivato nello
  stesso giro.
- Per le altre il rosso lo danno le mutazioni del § 5.3.

### 5.3 Le mutazioni (§ 9.8)

Nove modifiche insieme, poi le prove mirate dei tre moduli (lotto `pampai-6b2-mutazioni`, `--continue`), poi il codice rimesso com'era
(`git checkout` dei file, albero pulito).

| # | Mutazione | Prove cadute |
|---|---|---|
| M1 | la riga delle azioni sotto tutte le risposte (`open = true`) | `AnswerActionsTest`: `rowHiddenUntilTapEvenOnLast`, `tapMovesAndClosesTheRow`, `chipTapOpensNoRow`, `longPressOpensTheMenu`, `noMenuWhileAriaWrites`, `noThumbsAndNoThinkMore`; `ReadAloudTest`: `stopButtonOnlyOnThatAnswer`, `rotationKeepsReadingStopEnds` |
| M2 | `repair` che toglie i marcatori anche nel codice | `AriaChipsTest`: `codeKeepsItsDoubleBrackets`, `chipOnlyInsideCodeIsDropped`, `openFenceKeepsEverythingAfterIt`; `AnswerFailureBranchesTest.codeAnswerKeepsDoubleBrackets`; `CopioneAzioniTest.codeCopioneSurvivesTheChipCleaning` |
| M3 | la risposta di prima lasciata nel contesto della storia | `RewriteEngineTest.sourceDoesNotStayInHistory` |
| M4 | la cartella `chat-*` non tolta con la sua chat (I5) | `ChatShareFilesTest`: `deletedChatTakesItsFiles`, `temporaryLeftTakesItsFiles` |
| M5 | N-15 spento (nessun tentativo vuoto tolto) | `ConversationsTreeRepositoryTest`: `failedEmptyAttemptIsNoVersion`, `attemptsWithTextOrWriteStay` |
| M6 | D-H spento (niente guardia al primo fotogramma, niente tenuta dopo l'invio) | `StopGuardLookTest`: `noFlickerRightAfterSend`, `stopHoldEndsWithoutBusy` |
| M7 | D-4 spento (il tick d'inizio attesa subito dopo l'errore) | `ChatHapticsTest.autoRetryTicksAtStartAndRetry` |
| M8 | il «Sì» senza candidate che prende anche le scritture nate dopo | `ChatHapticsTest.yesWithoutCandidatesSparesLaterWrite` |
| M9 | «Leggi» che legge il codice | `ReadAloudTest.readsWithoutTheCode` |

Esito del lotto: `core-assistant` 35 prove, 9 cadute; `feature-assistant` 41, 13 cadute; `app` 4, 1 caduta. Ogni
mutazione ne fa cadere almeno una. `StopGuardLookTest` è stata poi corretta (§ 5.4): la versione nuova l'ho rifatta
rossa con M6 da sola (lotto `pampai-6b2-m6`: cadono `noFlickerRightAfterSend` e `stopHoldEndsWithoutBusy`), e verde
col codice rimesso com'era.

Delle dieci mutazioni del § 9.8, cinque riguardano le tappe 1–6 (M1–M4 qui sopra, più «il file Markdown che prende
anche le versioni sorelle»). Quest'ultima **non si può fare senza inventare codice**: il file prende la lista di
`observeMessages`, la stessa che mostra la pagina, e non c'è una funzione del repository che dia tutte le versioni da
mettere al suo posto. Il cammino giusto è provato in `ChatMarkdownExportTest.onlyTheShownBranchInOrder` (lista data) e
dalle prove dell'albero di `observeMessages`. Le altre cinque sono della tappa 7 e passano alla `.6b2-bis`.

### 5.4 La suite completa

Comando, una volta per giro, da `gradle-slots`: `:core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva
:app:lintVitalProva --continue --max-workers=2`.

**Primo giro** (lotto `pampai-6b2-suite`, su `1c29411`):
- `core-assistant` 1.066 prove, 1 caduta: `ResearchSchedulerTest.applicationOwnedObserverReconcilesDisabledStartupAndRuntimeChanges`
  (`FileNotFoundException`: il DataStore aperto su Windows, la caduta nota). **Rifatta una volta** da sola (lotto
  `pampai-6b2-diag`): 21 prove, 0 cadute.
- `feature-assistant` 549 prove, 1 caduta: `StopGuardLookTest.noFlickerRightAfterSend`, la prova nuova di D-H. **Era un
  difetto della prova, non dell'app:** la prova cambiava lo stato della chat dal filo della prova senza avvisare la
  composizione (`Snapshot.sendApplyNotifications()`), quindi «Aria al lavoro» arrivava solo per caso (quando la tenuta
  finiva e scriveva il suo stato) e «Aria ha finito» non arrivava mai: il tasto restava lo Stop di una corsa che per la
  composizione non era finita (il segnaposto era ancora «Intanto scrivi la prossima…»). Nell'app lo stato arriva da
  `collectAsState`, che l'avviso lo manda. Corretta in `10d8fb9`, con un controllo in più (la tenuta finisce appena Aria
  si mette al lavoro); rossa con D-H spento, verde col codice.
- `app` 134 prove, 0 cadute.
- `assembleDebug`, `assembleProva` (con `compileProvaKotlin` e `minifyProvaWithR8`) e `lintVitalProva` riusciti.
- **La guardia del dex:** `verificaMetodiDexDebug` dà come metodo più grande 28.949 unità
  (`org.bouncycastle…FPREngine.<clinit>`, soglia 60.000) e, per PampAI, `ResearchRunner.runTranche` con 11.280 (soglia
  20.000); `verificaMetodiDexProva` 11.016 (`AiOrchestrator.askInternal`) e, per PampAI, 6.328. Il codice nuovo di
  `AssistantEngine` sta in funzioni sue (`repairAnswer`, `pruneFailedAttempts`, `rewriteSourceFor`).

**Secondo giro** (lotto `pampai-6b2-suite-2`, su `10d8fb9`), XML freschi:

| Modulo | File XML | Prove | Fallite | Errori | Saltate |
|---|---|---|---|---|---|
| `core-assistant` | 137 | 1.066 | 0 | 0 | 0 |
| `feature-assistant` | 82 | 549 | 0 | 0 | 0 |
| `app` | 17 | 134 | 0 | 0 | 0 |

`BUILD SUCCESSFUL`. Gli APK, R8 e la guardia del dex sono rimasti aggiornati dal primo giro (il codice dell'app è lo
stesso: fra i due giri è cambiata solo una prova); `lintVitalProva` è stato rifatto ed è riuscito.

- `FromAppsSearchUiTest` (con `showAllBringsBackWholePage`): verde in tutti e due i giri, 22 prove.
- **Il manifest risultante** (`processProvaManifest`): nessun permesso e nessun provider nuovo (nessun manifest e nessun
  file Gradle toccati sul ramo); c'è il provider dell'engine, `FluidShareFileProvider` con autorità
  `${applicationId}.fluid.share` ed `exported="false"`.
- **Invariati sul ramo:** `engine/` (`9ef28de4`), `engine.properties`, `core-assistant/schemas`, `piano.md`, `STATO.md`;
  `PAMPAI_DB_VERSION = 14`.
- Le prove dei ritocchi grafici che c'erano restano tutte e passano; quelle che ho cambiato sono al § 5.1 (le scritte
  nuove e le parole intere).

## 6. I ripieghi e le richieste all'engine

**I ripieghi rimasti** (li toglie la R dell'engine che porta la richiesta, poi la sottofase che la adotta):
- **P-60** (i `[[…]]` nel codice): `AriaChips.repair` in `AssistantEngine.repairAnswer` e il WORD JOINER in
  `AriaMarkdown` mentre arriva. Le risposte **già salvate** prima della `.6b2` restano col codice rotto (il testo grezzo non
  c'è più).
- **P-43** (la selezione del testo nella bolla): il foglio «Seleziona testo».
- **P-44**: nessun ripiego in questa sottofase.

**Note per l'engine nate qui** (le manda l'orchestratore):
- `FluidAssistantBubble` senza menu della pressione lunga né azioni di TalkBack (BUB:307–332): PampAI li mette da fuori
  con `combinedClickable` e `semantics { customActions }`.
- `FluidSmallAction` senza colore né misura (ACT:43–63): PampAI ha il suo `AnswerAction`.
- Un esito (`Error`) seguito entro pochi millisecondi da un tick continuo può essere troncato dal vibratore
  (`FluidHaptics.kt:350–361`): PampAI salta il tick (D-4).
- `FluidIcons` senza un'icona per «ramo» e per «seleziona»: per «Seleziona testo» c'è `Icons.Rounded.SelectAll`.
- Il titolo della barra (`FluidToolbar.title`, `FluidToolbar.kt:285`) senza un posto per un'icona (serve alla `.6b2-bis`).
- P-60 da allargare agli spazi nel codice (ORC:2231: `ChipParser` toglie gli spazi in fondo alle righe e le righe vuote
  anche nei blocchi) e a `fluidShareText` (ACT:119–125).

## 7. Per l'orchestratore

- **Il § 7.5 del brief della `.6b1`** («l'engine fonde errore e tick») non era vero per `Error` + `WaitTick`: lo corregge
  D-4 in PampAI.
- **N-15 toglie i tentativi falliti senza testo**: con loro se ne vanno le loro corse, quindi l'informazione «quali servizi
  erano al limite» di quel tentativo. La risposta riuscita ha la sua.
- **Il passaggio a un archivio nuovo** (`FreshStart`) toglie i file delle chat condivise: è il punto di PA-25.
- **Una bozza di mail aperta più di un'ora** può perdere il file allegato (la regola dell'ora, § 2.5): lo dice il brief,
  lo ripeto qui.
- **La `.12` e C9 dopo D-1** (§ 2.6): l'esportazione della chat ha ora un formato e un posto (`ChatMarkdownExport`,
  `ChatShareFiles`); la `.12` lo riprende.
- **Il piano, § 5 (riga `.6b2`) e § 6:** con la linea di taglio la `.6b2` **non** tocca lo schema; la v15 resta riservata
  alla `.6b2-bis`, e la prossima sottofase che cambia lo schema (la `.5` o la `.27a`) prende la v16 solo dopo.
- **La `.14` e `forkedFromId`** (§ 6.5): con la `.6b2-bis`.
- **Il push**: niente push, come dice il riquadro del 12/12; il ramo è solo sul PC.
- **Una nota su `gradle-slots`**: `gradle_prepare` dice «lancialo dalla cartella del progetto, o resta dove sei: il runner
  usa gradlew.bat di --progetto», ma Gradle prende come progetto **la cartella da cui si lancia**. Un mio lotto
  (`pampai-6b2-copioni`) partito dalla cartella principale `C:\VibeCoded Projects\PampAI` ha compilato e provato **quel**
  checkout (su `main`), non il worktree. Il checkout principale non è cambiato (solo i suoi file di build); il lotto l'ho
  rifatto dal worktree. Da correggere nel messaggio del runner, o con `-p <progetto>` aggiunto dal runner.

## 8. Punti aperti e cose non verificate

- **Da vedere sul dispositivo** (non c'era): l'alzata della bolla alla pressione lunga; il contrasto **sul pixel** (A1,
  B5); quali app del selettore accettano `text/markdown` sull'emulatore (B1); il registro `AriaVoce` vero.
- **I nomi delle due `AriaChips`**: `prompt/AriaChips` (il filtro dei chip ammessi, di prima) e `chat/AriaChips` (il
  ripiego di P-60, nuovo) hanno lo stesso nome in due pacchetti. Funziona, ma si legge male: da rinominare quando si
  toglie il ripiego.
- **Le scritte nuove** (per il collaudo e per Alessio): «Copia», «Copia come testo semplice», «Seleziona testo», «Leggi
  ad alta voce» / «Ferma la lettura», «Rigenera: apre le varianti», «Più breve», «Più dettagliata», «Più semplice», «Più
  formale», «Chiedi a ‹servizio›», «Chiedi a un altro servizio», «Condividi la chat come file», «Altre azioni», «Copia
  tutto», «Chiudi».
- **D-H sul dispositivo:** la prova al PC dice che il tasto resta Stop fra l'invio e la corsa, e che la tenuta finisce
  quando Aria si mette al lavoro; lo sfarfallio vero si vede solo sul Tab (il video `p8-stop.mp4` del giro 3).
- **Una cartella `chat-*` a metà** dopo un processo ucciso mentre scrive resta al più un'ora: la toglie la regola.
- `ChatShareCleanupWorker` sta nello stesso file di `ChatShareFiles`, non in un file suo accanto ad
  `AssistFileCleanupWorker`: piccolo, si sposta se serve.
- I file del § 12 del brief che non ho toccato perché sono della tappa 7 (`LongHistory`, `OperationEntity`,
  `PampaiDatabase`, gli schemi, `MemoryProvenance`, `OperationLedger` per la copia, `AriaDrawer`, `HistoryViewModel`):
  con la `.6b2-bis`.
