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
- **Giro 1 di correzioni (13/12):** le due verifiche 1 e il collaudo sull'emulatore, in 12 commit fino a `c65b10d`;
  suite completa verde a parte la caduta nota di `ResearchSchedulerTest` (rifatta verde); APK nuovi
  `app-debug-c65b10d.apk` e `app-prova-c65b10d.apk` (§ 9).
- **La `.6b2-bis` (13/12):** «Nuova chat da qui» e **Room v15** (le due colonne `forkedFromId`, `forkedFromTitle`; la
  migrazione `14 → 15` nello stesso commit della copia), il punto 0 («Copia» su una fermata) e tre aggiunte della verifica 2, in
  tre commit fino a `ba20cca`; mutazioni tutte rosse; suite completa verde senza cadute (1.107 + 588 + 134 prove); APK
  `app-debug-ba20cca.apk` e `app-prova-ba20cca.apk` (§ 10). La riga «Room resta alla v14» qui sopra vale per la `.6b2`.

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
- **La riga:** Copia, Leggi (o Ferma), Rigenera ▾ (tutto il tasto, freccia e ▾, apre il menu: «Di nuovo» rifà la
  risposta, le altre voci sono le varianti; correzione del giro 1, nota 14 della verifica dell'interfaccia), Condividi,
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

## 9. Giro 1 di correzioni (13/12)

Sulla base `57bf40c`: le due verifiche 1 (`revisioni/F6b2-verifica1-logica.md`, `F6b2-verifica1-interfaccia.md`) e il
collaudo sull'emulatore di `10d8fb9` (`revisioni/F6b2-qa-emulatore.md`). Stesso ramo e stesso worktree, niente push,
nessun emulatore né dispositivo. Ogni lotto Gradle è partito da `gradle-slots`, **lanciato dalla cartella del worktree**
(`cd "D:/t3-worktrees/pampai/f12-6b2" && …`), con `--max-workers=2` e `--rerun` sui test.

**Invariati:** Room alla **v14** (`core-assistant/schemas` identica; `RunDao.updateGroups` è una query nuova, non una
tabella né una colonna), manifest e permessi, `AskInput(strictToolExecution = true)`, `engine/`, `engine.properties`,
`piano.md`, `STATO.md`, il `local.properties`. Non toccati, come chiesto: «Nuova chat da qui» e la v15 (`.6b2-bis`), la
lettura che continua mentre si scrive nel campo (la ferma «Zitta», come prima), N-B e N-C.

### 9.1 I commit

| Commit | Cosa | Punti |
|---|---|---|
| `ff1308f` | lo spezzone in linea resta nel suo paragrafo, i recinti come l'engine | logica: rilievo 1, nota 5 |
| `d4b1c91` | il file di Condividi: titolo ripulito, nomi senza percorso, selettore dopo la rotazione | logica: rilievo 2, note 8 e 9; interfaccia: nota 13 |
| `d704c38` | niente marcatori dei chip nelle risposte fermate, nel file e nella copia semplice | logica: rilievo 3 |
| `900cd66` | le prove che mancavano: varianti, N-15 dal motore, ricerca, archivio nuovo | logica: rilievo 4; interfaccia: nota 9 |
| `9efca1d` | il riprovo da solo di una variante rifà la stessa variante | logica: nota 6 |
| `5f426d3` | N-15 toglie anche i file degli allegati e tiene il limite del giorno | logica: nota 7 |
| `3d6028b` | la bolla con un'ancora sola, TalkBack su «Riprova», l'anteprima col margine, niente word joiner letto | interfaccia: rilievo 1, note 3 e 4; collaudo: N-A, N-D |
| `62ac0b3` | un tocco su un tasto spento non chiude la riga | interfaccia: rilievo 2 |
| `becf73b` | «Leggi» non resta «Ferma»: la voce segue le frasi, il paracadute, il microfono | collaudo: D-1; interfaccia: nota 11 |
| `65b85aa` | il foglio «Seleziona testo» coi margini, che scorre e resta girando lo schermo | collaudo: D-2; interfaccia: note 6 e 7 |
| `b82c26b` | le prove che mancavano sulla riga e su «Chiedi a…» | interfaccia: note 6 e 8 |
| `c65b10d` | il commento del tasto spento dice cosa si è visto; la prova del margine non si legge da sola | dopo le mutazioni (§ 9.3) |
| (questo) | questo paragrafo, e la frase su «Rigenera ▾» del § 2.3 | interfaccia: nota 14 |

Il messaggio di `65b85aa` nomina «FluidGlassModalSheet»: il componente usato è `FluidGlassSheet` dell'engine (che sotto usa
quello).

### 9.2 I punti e le loro prove

**Logica** (`F6b2-verifica1-logica.md`):

| # | Punto | Cosa si è fatto | Prove |
|---|---|---|---|
| 1 | Rilievo 1: l'apice isolato | `MarkdownCode.inline` cerca la chiusura di uno spezzone solo nel suo blocco: un blocco finisce a una riga vuota, a un titolo, a una voce d'elenco, a una riga orizzontale, dove comincia o finisce una citazione (dentro la citazione, le stesse regole). Un apice preceduto da `\` è testo, come nell'engine. Lo usano `AriaChips.repair`, `AriaMarkdown` (il word joiner, il `[[` aperto) e `PlainText`. | `MarkdownCodeTest` (7, nuovo): `loneTickStaysInItsParagraph`, `spanStopsAtBlockStarts`, `escapedTickIsText`, `tildeFenceIsCode`, `indentedFencesAreCode`, `indentedCodeWithoutFenceIsProse`, `doubleBracketInLinkIsProse`; `AriaChipsTest.loneTickDoesNotShiftLaterCode`, `loneTickKeepsLaterChips`; `AriaMarkdownTest.codeMatchesTheEngineParser` (gli stessi spezzoni e lo stesso numero di blocchi di `FluidMarkdownParser` su 13 testi difficili), `loneTickStillProtectsCode` |
| 1 | Nota 5: i recinti | Come l'engine: un recinto si apre con qualunque rientro (anche 4 spazi o più, dentro un elenco) e anche con apici nell'informazione, e si chiude con qualunque rientro. Così un `~~~` rientrato tiene i suoi `[[…]]` nel salvato, e «Leggi» salta il blocco rientrato. Il codice rientrato **senza** recinto resta testo per tutti e due, come prima. | le stesse |
| 2 | Rilievo 2: il titolo | `ChatMarkdownExport.title`: il titolo ripulito (`scrub`, niente word joiner) è lo stesso per il `# titolo`, per il nome del file (che finisce nell'Uri), per l'oggetto e per il titolo del selettore (`ChatShare.chooser`, `SharedChat`). | `ChatShareTest.secretTitleNeverLeaves` (nome del file, Uri, oggetto, titolo e anteprima del selettore, contenuto), `ChatShareFilesTest.fileNameFromScrubbedTitle` |
| 3 | Rilievo 3: le fermate | `AriaChips.withoutMarkers`: i marcatori interi via solo fuori dal codice, e un `[[` aperto negli ultimi 80 caratteri, fuori dal codice e non dopo un apice aperto sulla stessa riga, taglia il testo. Lo usano il file (`answerText`) e «Copia come testo semplice» (`AriaPlainText.of`). Su una risposta riuscita non cambia niente. | `AriaChipsTest.partialLosesMarkersOutsideCode`, `ChatMarkdownExportTest.stoppedAnswerHasNoChipMarkers`, `AriaMarkdownTest.plainCopyOfStoppedAnswer` |
| 4 | Rilievo 4: `rewriteSourceOf` | solo una prova | `ConversationsTreeRepositoryTest.rewriteSourceSkipsPrivateAndFenced` (privato, ricerca, `privacy_invalidated`, sigillo, fermata, fallita, altra conversazione, una domanda) |
| 4 | Rilievo 4: N-15 nel motore | solo una prova | `AnswerFailureBranchesTest.failedThenRetryLeavesOneVersion`: dal motore vero un tentativo fallito senza testo, poi `Anchor.Regenerate` riuscito: una risposta sola, `version == null`, il tentativo e la sua corsa non ci sono più |
| 4 | Rilievo 4: la ricerca dal `Run` | `RESEARCH_OUTCOME` è una costante sola del core (`runtime`), scritta da `acceptResearch` e letta dalla chat (prima la chat aveva due copie sue della stringa, `AnswerActions` e `ChatSteps`) | `ResearchAcceptanceTest` (l'esito del `Run` è la costante), `AnswerActionsTest.researchRunHasNoVariants` (la riga la riconosce dal `Run` e «Rigenera ▾» non ha varianti) |
| 4 | Rilievo 4: la pulizia | solo prove | `FreshStartTest` «archivio nuovo - via i file condivisi» (il costruttore di Hilt collega `ChatShareFiles.deleteAll`; con «Ricomincia» rifiutato i file restano; le uscite dell'engine restano), `ChatShareFilesTest.deleteAllKeepsEngineFolders` |
| 5 | Nota 6: la variante e il riprovo | `ChatViewModel` ricorda l'ultima variante chiesta (domanda, risposta d'origine, variante); il riprovo da solo la rifà sulla risposta d'origine. «Di nuovo», «Riprova» e «Usa ‹servizio›» toccati a mano la dimenticano. | `AutoRetryTest.variantRetryKeepsTheVariant` |
| 5 | Nota 7: i file | `dropEmptyFailedSiblings` cancella anche i file degli allegati dei tentativi tolti, come `discardVersion`. | `ConversationsTreeRepositoryTest.droppedAttemptKeepsDayLimitOnly` |
| 5 | Nota 7: il limite del giorno | I servizi al limite del giorno dei tentativi tolti (classificati come fa la chat) passano a `Run.dayLimitedBefore` della corsa della risposta riuscita: una chiave facoltativa nel JSON di `groupsJson`, scritta con `RunDao.updateGroups`, **nessuno schema nuovo**. `ChatViewModel.limitedProviders` la legge: «Usa ‹servizio›» non ripropone quel servizio e la frase lo nomina. | la stessa (il giorno resta, il minuto no), `LimitedProvidersTest.droppedDayLimitStaysLimited` |
| 5 | Nota 8: i nomi | `ChatMarkdownExport.attachmentName`: dopo l'ultima `/` o `\`, senza il prefisso del fornitore (`primary:`, `msf:`, `raw:`); vuoto, «allegato». Lo stesso quando l'allegato si carica senza `DISPLAY_NAME`. | `ChatMarkdownExportTest.unnamedAttachmentNeverAPath` |

**Interfaccia** (`F6b2-verifica1-interfaccia.md`):

| # | Punto | Cosa si è fatto | Prove |
|---|---|---|---|
| 6 | Rilievo 1: un'ancora sola | Sulla bolla resta solo l'ancora di «⋯». Il menu di «Rigenera» (o «Riprova») per TalkBack si ancora a un nodo alto zero in cima alle azioni (`RegenerateTalkBackAnchor`), che nessun dito tocca. | `AnswerActionsTest.oneAnchorOnTheBubble`: col dito sulla bolla la larghezza va a **1,02** (il gonfiore di un'ancora dell'engine, `FluidContextAnchorSwell`; con due ancore la prova cade, soglia 1,021), e l'ancora di TalkBack è alta 0 |
| 7 | Rilievo 2: il tasto spento | `Modifier.holdsTapWhenOff` consuma il rilascio sui tasti spenti (`AnswerAction`, le frecce delle versioni). **Il difetto non si riproduce:** con Compose 1.11.4, sotto Robolectric, il tocco su un `clickable` spento non arriva comunque alla bolla (la mutazione che toglie il modificatore lascia verde la prova, § 9.3). Il modificatore resta come garanzia; il commento lo dice. | `AnswerActionsTest.offButtonKeepsTheRow` («‹» della prima versione, «Rigenera» con Aria al lavoro altrove: la riga resta, il menu non si apre) |
| 8 | Nota 3: TalkBack sulle fallite | L'azione si chiama «Riprova» (`RETRY_LABEL`) e apre lo stesso menu della pillola (`retryMenu`); con un servizio solo riprova subito. La bolla di una fallita o fermata col suo testo non ha più un «tocca due volte» muto: solo la pressione lunga (`semantics(mergeDescendants = true) { onLongClick }`). | `AnswerActionsTest.talkBackRetryAndDoubleTap` |
| 8 | Nota 3: il doppio tocco | Su una risposta riuscita il doppio tocco di TalkBack (`OnClick`) apre e chiude la riga. | la stessa |
| 8 | Nota 4: il sollevamento | Il menu di TalkBack di «Rigenera» solleva l'anteprima corta (`liftPreview`), non la risposta intera. | (visivo, nel collaudo) |
| 8 | Nota 11: il microfono | `startVoice` ferma «Leggi» subito, motivo `domanda`. | `ReadAloudTest.micStopsReadingAtOnce` |
| 8 | Nota 13: la rotazione | I file pronti passano da un `Channel` (`receiveAsFlow`): se il file è pronto mentre l'attività si ricrea, la pagina nuova apre il selettore. | `ChatShareTest.readyWithoutPageWaits` |
| 8 | Nota 14: il report | La frase del § 2.3 su «Rigenera ▾» ora dice che tutto il tasto apre il menu. | — |
| 9 | Nota 6: le prove | — | `AnswerActionsTest.linkAndHeaderOpenNoRow` (il link apre `https://example.com/pampai/prova`, l'intestazione «Ci ho lavorato» fa la sua cosa, nessuna riga), `reducedMotionRowAtOnce` (con «Riduci movimento» la riga è intera al primo fotogramma), `noMenuWhileAriaWrites` (ora con un tocco), `busyElsewhereDisablesRegenerate` (anche «Leggi» acceso) |
| 9 | Nota 7: «Seleziona testo» selezionabile | — | `SelectTextSheetTest.sheetTextIsSelectable` (la pressione lunga apre la selezione: lente 1, maniglie 2), `sheetLinkOpens` |
| 9 | Nota 8: «Solo modelli gratuiti» | — | `RegenerateVariantsTest.freeOnlyLeavesPaidServicesOut` (OpenRouter con un catalogo solo a pagamento resta fuori da «Chiedi a…», con un gratuito torna), `moreThanThreeGoInASubmenu` (ora controlla anche con tre servizi) |
| 9 | Nota 9: N-15 dal motore | — | `AnswerFailureBranchesTest.failedThenRetryLeavesOneVersion` (sopra) |

**Collaudo** (`F6b2-qa-emulatore.md`):

| # | Punto | Cosa si è fatto | Prove |
|---|---|---|---|
| 10 | D-1: «Ferma» che resta | **La causa, dal codice:** `AriaSpeaker` nell'`onDone` rileggeva `TextToSpeech.isSpeaking`. Alla prima lettura dopo l'avvio il motore, appena acceso, diceva ancora «sto parlando» dentro l'`onDone` dell'ultima frase; dopo non arrivava più niente, e `speaking` restava vero per sempre (nel registro né `fine` né `fermata`). Ora `speaking` è vero finché c'è una frase chiesta al motore e non finita (detta, fermata o fallita: `onDone`, `onStop`, `onError`), più la frase cloud in riproduzione; una frase che `speak` rifiuta non resta in coda; uno stop svuota tutto. **Il paracadute:** `AriaSpeaker.signs` cresce a ogni frase che comincia o finisce; `ChatViewModel` riparte un conto di **30 s** [O] (`READ_STALL_MS`) a ogni segno e a ogni cambio di `speaking`; se scade con la lettura aperta, la voce si zittisce, il tasto torna «Leggi» e il registro scrive `fermata motivo=altra`. | `AriaSpeakerTest.speakingEndsWithTheLastSentence` (un motore finto che dice sempre «sto parlando»), `stoppedOrFailedSentencesEnd`; `ReadAloudTest.stalledVoiceGivesUp` |
| 11 | D-2: il foglio | Il foglio è un `FluidGlassSheet` dell'engine (lo stesso `FluidGlassModalPortal(Sheet)` sotto): il contenuto ha l'altezza del foglio e sta sopra la barra di navigazione (`FluidSheetBody`). Il testo scorre in uno spazio suo coi margini delle pagine (`FluidMetrics.ScreenEdgeMargin`, 16 dp); «Copia tutto» e «Chiudi» stanno sotto, fermi, coi margini. `ChatRoute` tiene l'id della risposta in un `rememberSaveable`: girando lo schermo il foglio resta. | `SelectTextSheetTest.bigTextScrollsToTheEnd` (al 200 %: margini, i due tasti sullo schermo, il testo che scorre fino a «Fine della risposta di prova.» sopra i tasti), `rotationKeepsTheSheet` |
| 12 | N-A: la prima lettera | L'anteprima della pressione lunga è sempre una card col suo margine di 16 dp (`PREVIEW_PADDING`): una risposta breve si solleva intera col suo Markdown, una lunga con le prime tre righe. | `AnswerActionsTest.liftPreviewHasItsMargin` |
| 12 | N-D: il word joiner | Quando il testo mostrato ha il WORD JOINER del codice in linea, la bolla ha una descrizione per TalkBack senza di lui (`AriaMarkdown.spoken`: il testo semplice coi `[[…]]` del codice interi, più le righe sotto il testo). Il testo mostrato e quello copiato non cambiano. | `AnswerActionsTest.talkBackReadsNoWordJoiner` |

### 9.3 Il rosso

Le prove nuove usano funzioni nuove (`withoutMarkers`, `title`, `signs`…), quindi sul codice di `57bf40c` non si
compilano. Il rosso l'ho preso come nel § 5.3: dopo i commit, venti mutazioni insieme, ognuna rimette **il comportamento di
prima** di un punto senza togliere le funzioni; poi le prove mirate dei due moduli (lotto `pampai-6b2-g1-mutazioni`,
`--continue`); poi il codice rimesso com'era (`git checkout` dei sorgenti).

| # | Mutazione (il comportamento di prima) | Prove cadute |
|---|---|---|
| L1 | lo spezzone che cerca la chiusura su tutto il testo; i recinti fino a 3 spazi; niente `\` | `MarkdownCodeTest`: `loneTickStaysInItsParagraph`, `spanStopsAtBlockStarts`, `escapedTickIsText`, `indentedFencesAreCode`; `AriaChipsTest`: `loneTickDoesNotShiftLaterCode`, `loneTickKeepsLaterChips`; `AriaMarkdownTest`: `codeMatchesTheEngineParser`, `loneTickStillProtectsCode` |
| L2 | il titolo grezzo nel nome, nell'oggetto e nel selettore | `ChatShareFilesTest.fileNameFromScrubbedTitle`, `ChatShareTest.secretTitleNeverLeaves` |
| L3 | i marcatori lasciati nelle fermate | `AriaChipsTest.partialLosesMarkersOutsideCode`, `ChatMarkdownExportTest.stoppedAnswerHasNoChipMarkers`, `AriaMarkdownTest.plainCopyOfStoppedAnswer` |
| L4 | `rewriteSourceOf` senza le righe dei turni privati e del sigillo | `ConversationsTreeRepositoryTest.rewriteSourceSkipsPrivateAndFenced` |
| L5 | `pruneFailedAttempts` non chiamato dopo `commitTurn` | `AnswerFailureBranchesTest.failedThenRetryLeavesOneVersion` |
| L6 | la ricerca che scrive un altro esito; la riga che non guarda il `Run` | `ResearchAcceptanceTest` (2), `AnswerActionsTest.researchRunHasNoVariants` |
| L7 | l'archivio nuovo che non toglie i file; `deleteAll` che non toglie le cartelle | `FreshStartTest` «archivio nuovo - via i file condivisi», `ChatShareFilesTest.deleteAllKeepsEngineFolders` (e `deletedChatTakesItsFiles`) |
| L8 | il riprovo che dimentica la variante | `AutoRetryTest.variantRetryKeepsTheVariant` |
| L9 | N-15 senza il limite del giorno e senza i file; la chat che non legge `dayLimitedBefore` | `ConversationsTreeRepositoryTest.droppedAttemptKeepsDayLimitOnly`, `LimitedProvidersTest.droppedDayLimitStaysLimited` |
| L10 | il nome dell'allegato così com'è | `ChatMarkdownExportTest.unnamedAttachmentNeverAPath` |
| U1 | di nuovo due ancore sulla bolla | `AnswerActionsTest.oneAnchorOnTheBubble` |
| U2 | `holdsTapWhenOff` che non fa niente | **nessuna**: vedi il punto 7 del § 9.2 |
| U3 | «Rigenera: apre le varianti» anche sulle fermate; il tocco muto | `AnswerActionsTest.talkBackRetryAndDoubleTap` |
| U4 | il microfono che non ferma «Leggi» | `ReadAloudTest.micStopsReadingAtOnce` |
| U5 | il `SharedFlow` senza `replay` | `ChatShareTest.readyWithoutPageWaits` |
| U6 | `speaking` da `isSpeaking` nell'`onDone`; niente paracadute | `AriaSpeakerTest.speakingEndsWithTheLastSentence`, `ReadAloudTest.stalledVoiceGivesUp` |
| U7 | il foglio senza scorrimento e senza margini; lo stato in un `remember` | `SelectTextSheetTest.bigTextScrollsToTheEnd`, `rotationKeepsTheSheet` |
| U8 | l'anteprima senza margine | nessuna nel lotto: la prova confrontava il margine con `PREVIEW_PADDING` stesso. Corretta in `c65b10d` (16 dp scritti nella prova) e rifatta rossa da sola (lotto `pampai-6b2-g1-m8`) |
| U9 | la descrizione per TalkBack tolta | `AnswerActionsTest.talkBackReadsNoWordJoiner` |
| U10 | il foglio non selezionabile | `SelectTextSheetTest.sheetTextIsSelectable` |

Esito del lotto delle mutazioni: `core-assistant` 76 prove, 19 cadute; `feature-assistant` 77, 16 cadute. Verdi anche sul
codice di prima, perché sono prove di copertura e non di un difetto: `tildeFenceIsCode`, `indentedCodeWithoutFenceIsProse`,
`doubleBracketInLinkIsProse`, `stoppedOrFailedSentencesEnd`, `sheetLinkOpens`, `linkAndHeaderOpenNoRow`,
`reducedMotionRowAtOnce`, il tocco in `noMenuWhileAriaWrites`, «Leggi» acceso in `busyElsewhereDisablesRegenerate`,
`freeOnlyLeavesPaidServicesOut`, `moreThanThreeGoInASubmenu`.

Cadute durante il lavoro e corrette nelle prove, non nell'app: `FreshStartTest` restituiva un `Boolean` (JUnit la
rifiutava); `liftPreviewHasItsMargin` misurava dal nodo già dentro il margine; `talkBackRetryAndDoubleTap` contava anche la
riga sempre aperta della fermata; `secretTitleNeverLeaves` cercava «Condividi» con la riga chiusa; `SelectTextSheetTest`:
la lente di Android cade sotto Robolectric quando si chiude (ora è finta, `QuietMagnifier`, e conta le volte che si
mostra), e al 200 % la pagina della chat intera cadeva in «performMeasureAndLayout called during measure layout» dallo
scorrimento della lista (ora il foglio si prova da solo; la pagina vera al 200 % la guarda il collaudo B4).

### 9.4 La suite completa

Una volta, sull'ultimo commit di codice `c65b10d`, lotto `pampai-6b2-g1-suite` dal worktree:
`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun
:app:assembleDebug :app:assembleProva :app:lintVitalProva --continue --max-workers=2`. Dagli XML
(`D:/pampai-build/f12-6b2/<modulo>/test-results/testDebugUnitTest/`):

| Modulo | File XML | Prove | Fallite | Errori | Saltate |
|---|---|---|---|---|---|
| `core-assistant` | 139 | 1.086 | 1 | 0 | 0 |
| `feature-assistant` | 83 | 570 | 0 | 0 | 0 |
| `app` | 17 | 134 | 0 | 0 | 0 |

- **La caduta, nota:** `ResearchSchedulerTest.applicationOwnedObserverReconcilesDisabledStartupAndRuntimeChanges`,
  `FileNotFoundException` sul file del DataStore usato da un altro processo (Windows), come nel § 5.4. **Rifatta una
  volta** da sola (lotto `pampai-6b2-g1-diag`): 21 prove, 0 cadute.
- `FromAppsSearchUiTest` (con `showAllBringsBackWholePage`): 22 prove, verde.
- `assembleDebug`, `assembleProva` (con `minifyProvaWithR8`) e `lintVitalProva` riusciti. La guardia del dex:
  `verificaMetodiDexDebug` 28.949 unità al più (`FPREngine.<clinit>`, soglia 60.000) e per PampAI 11.280
  (`ResearchRunner.runTranche`, soglia 20.000); `verificaMetodiDexProva` 11.016 (`AiOrchestrator.askInternal`) e per
  PampAI 6.328. Uguali al giro di prima: il codice nuovo di `AssistantEngine` non c'è (solo la costante
  `RESEARCH_OUTCOME`).
- Gradle: `BUILD FAILED` solo per quella prova (`--continue`: tutti i task sono girati).

### 9.5 Gli APK

In `D:\pampai-build\f12-6b2\consegna\`, dalla suite su `c65b10d`, firmati (`apksigner verify`: «Verifies», schema v3):

| Variante | File | SHA-256 |
|---|---|---|
| debug | `app-debug-c65b10d.apk` | `263a34bca65548b51d1b77e5c8c2d8e408757f801d84f4115cded731ff887f27` |
| prova (R8) | `app-prova-c65b10d.apk` | `239ab1ef358c7f4dc216aa35a39f15f0b20b275e2f4dbd7bf2fde43b24e06abd` |

Gli APK di `10d8fb9` restano accanto.

### 9.6 Punti aperti

- **Rilievo 2 dell'interfaccia, non riprodotto.** Con Compose 1.11.4, sotto Robolectric, il tocco su un tasto spento non
  arriva alla bolla anche senza la correzione. `holdsTapWhenOff` resta come garanzia; il collaudo A1 lo guarda sul Tab
  («Rigenera» grigio con Aria al lavoro nell'overlay).
- **Rilievo 1: il gonfiore di un'ancora resta.** Con un'ancora sola la bolla si accende e si gonfia del 2% a ogni contatto,
  anche all'inizio di uno scorrimento: è l'ancora dell'engine, senza l'attesa di 80 ms delle righe di lista
  (`FluidContextRowHighlightDelayMillis`, solo per `listRow`, API interna). Se nel collaudo A1 si vede brutto, la richiesta
  all'engine è un'ancora pubblica con quell'attesa.
- **N-D:** TalkBack legge la descrizione senza il WORD JOINER; il testo del nodo (`SemanticsProperties.Text`) lo ha ancora,
  perché lo disegna `FluidAssistantBubble` (che usa sempre `FluidAssistantMarkdownOptions`). L'effetto sul parlato non è
  verificato (niente dispositivo). Lo toglie P-60.
- **D-1:** la causa l'ho trovata leggendo il codice e l'ho rifatta con un motore della voce finto; sul dispositivo non è
  verificata. Il paracadute di 30 s è [O]: una frase di più di 30 s senza segni verrebbe fermata (le risposte di Aria non ne
  hanno).
- **D-2:** che i tasti stiano sopra la barra dei gesti viene da `FluidGlassSheet` (la barra di navigazione in
  `FluidSheetBody`); sotto Robolectric le barre misurano zero, quindi la prova controlla margini, scorrimento e tasti sullo
  schermo, non la barra. Va guardato al passo B4 (200 %, densità 560). La pagina della chat intera al 200 % cade sotto
  Robolectric nello scorrimento della lista, quindi la prova prende il foglio da solo.
- **Nota 7:** il limite del giorno si conserva solo per i tentativi tolti da qui in avanti. Un limite di Gemini resta «di tipo
  non noto» (P-62), quindi non si conserva, come già per le versioni di prima.
- **«Copia» su una risposta fermata** dà ancora `message.text`, cioè il testo grezzo coi marcatori (§ 2.1: «Copia» è il
  testo com'è). La consegna chiedeva il file e «Copia come testo semplice», che sono corretti. Toglierli anche da «Copia»
  è una decisione da prendere.
- **Note dell'interfaccia fuori da questo giro:** la 5 (la prova del contrasto sull'icona disegnata), la 10 (i tre limiti
  di D-H) e la 12 (`AnswerActions` ricreato a ogni «Leggi» e «Condividi»). Restano note.
- **I limiti di `MarkdownCode`:** un recinto dentro una citazione (`> ```…`) e uno spezzone che attraversa due celle di
  una tabella non si vedono come li vede l'engine. Sono casi rari.
- **`PampaiDatabase.kt`** (§ 8: «della tappa 7») è toccato solo per la query `RunDao.updateGroups`, che non cambia lo
  schema.
- Non toccati, come chiesto: N-B, N-C, «Nuova chat da qui» e la v15, la lettura che continua mentre si scrive nel campo.

## 10. La `.6b2-bis` (13/12): «Nuova chat da qui» e Room v15

La tappa 7 rimandata con la linea di taglio (§ 1), sullo stesso ramo e nello stesso worktree, dalla testa `633c21d`. Niente
push, nessun emulatore né dispositivo. Ogni lotto Gradle da `gradle-slots`, lanciato dalla cartella del worktree, con
`--max-workers=2` e `--rerun` sui test. Prima di tutto il punto 0 («Copia» su una fermata) e le tre aggiunte della verifica 2
del giro 1 (`D:\pampai-build\f12-6b2\qa\F6b2-verifica2.md`).

**Invariati** (controllati con `git diff 633c21d..HEAD`): `engine/`, `engine.properties`, `piano.md`, `STATO.md`, il manifest
(nessun permesso né provider nuovo), `AskInput(strictToolExecution = true)` (tre punti, non toccati), il `local.properties`.
Nessun pollice né «Pensa di più» nel codice nuovo; i nomi dei `@Test` nuovi sotto i 50 caratteri. **Lo schema cambia solo
come chiede il § 6.5**: in `core-assistant/schemas` l'unico file nuovo è `15.json`, gli altri sono identici.

### 10.1 I commit

| Commit | Cosa |
|---|---|
| `359193c` | punto 0: «Copia» e «Seleziona testo» senza marcatori su una risposta fermata; dalla verifica 2: l'anteprima della pressione lunga solo a risposta finita, le prove delle azioni TalkBack «Rigenera» e «Riprova» |
| `17a9028` | il core: Room v15 (le due colonne, `AutoMigration(14, 15)`, `15.json`, `Migration14To15Test`, `14.json` fra gli immutabili, `Migration13To14Test` e `MigrationsTest` aggiornate) **nello stesso commit** della copia del ramo (`copyBranch`), di `delete` che azzera il legame, di `keep` sulle temporanee e di `ForkOrigin` |
| `ba20cca` | la chat: la voce del menu e l'azione di TalkBack, `ChatViewModel.newChatFromHere`, la barra col segno del ramo e «Continuata da», il segno nel cassetto, «Continuata da» nel file di Condividi |
| (questo) | questo paragrafo |

### 10.2 Le scelte

**Punto 0 e verifica 2.**
- **«Copia» su una fermata** (`AriaCopy.of`, `F/chat/MarkdownLite.kt`): su una risposta riuscita resta `message.text`
  **identico** (§ 2.1: un `[[` rimasto nel testo di una riuscita è del testo, e la riparazione ha già tolto i marcatori); su
  una fermata, fallita o rimasta aperta il testo grezzo passa da `AriaChips.withoutMarkers` (i marcatori interi via solo fuori
  dal codice, quello tagliato in coda via) e perde gli spazi in fondo. Lo usano il tasto, l'azione di TalkBack «Copia» e il
  foglio «Seleziona testo» (il testo mostrato **e** «Copia tutto»: punto 1 della verifica 2).
- **L'anteprima della pressione lunga** (punto 2): `remember(text, settled) { if (settled) liftPreview(text) else null }`.
  I due menu che la usano esistono solo a risposta finita; prima si rifaceva a ogni pezzo di testo (sei volte in cinque pezzi,
  nella prova).
- **Le azioni di TalkBack** (punto 3): solo prove; il menu si apre dall'ancora alta zero anche su una fallita senza testo
  (senza anteprima).

**«Nuova chat da qui»** ([O] del brief e le scelte prese qui):
- **§ 6.1, cosa copia.** Come la tabella del brief. In più: **non** si copia il passaggio `research_checkpoint` (il segno di
  una ricerca in sospeso, legato con l'id alla domanda di partenza: nella copia `researchRetry` lo rifiuterebbe con
  `TURN_SCOPE_MISMATCH`). I turni privati si copiano come si vedono, col loro `run`: restano fuori da `branch()` e dalla ricerca
  senza i privati.
- **§ 6.2, i file.** Lo spazio prima: `usableSpace < somma + ⌈somma/10⌉` → «spazio», senza moltiplicare lo spazio libero (che
  con un valore enorme traboccava: l'ha trovato la prova del disco pieno, corretto prima del commit). Una sorgente che non si
  apre (`FileInputStream` che lancia) si salta e si conta; un errore di scrittura ferma tutto e cancella i file già copiati e
  quello a metà; «spazio» se il messaggio dell'errore o delle sue cause dice `ENOSPC` / «No space left». Il cammino si
  **rilegge dentro la transazione** (se nel frattempo è cambiato, la copia non si fa); un file copiato la cui riga è sparita
  intanto si cancella dopo.
- **§ 6.3.** `ExchangeCodec.remapRefs` rifà solo gli `attachmentId` (`-1` per un allegato non copiato); un JSON che non si
  legge diventa null (lo scambio si rilegge come domanda e risposta, come oggi per un JSON rotto).
- **§ 6.3b, il registro.** La strada 1: le scritture per linea, in ogni stato, coi quattro campi nuovi. **Una scelta in più:**
  in `observeMessages` una ricevuta di linea non si mostra sotto una risposta se la sua riga è legata alla domanda
  (`messageId` = la domanda: solo le righe della copia scritte da una versione sorella non copiata). Senza, la riga «che blocca
  ma non mette una card» del § 6.3b la metteva lo stesso, perché le ricevute si mostrano per linea sotto ogni versione. Le chat
  di prima non cambiano (nessuna riga vi ha `messageId` = una domanda). Così nella copia la card della sveglia fatta dalla
  sorella non compare, mentre nell'originale compare sotto ogni versione: è la differenza voluta dal § 6.3b.
- **§ 6.4, la condivisione.** Il segno si rimette sulle domande copiate che lo avevano; se `markShared` torna `false` la copia
  si cancella (con `delete`, che pulisce anche file e segni) e torna «copia». `source` resta, quindi resta anche la regola della
  prima domanda di una chat condivisa.
- **§ 6.6, le temporanee.** `keep` nei tre livelli; `deleteTemporary` cancella una per una e torna **solo** gli id davvero
  cancellati (una cancellazione che lancia non finisce più nella lista da dimenticare). Solo `ChatViewModel.newChatFromHere`
  passa `keep` (con `openConversation(id, keep)`, privato; `open(id)` resta senza).
- **§ 6.7, nella chat.** La guardia `copying` (un secondo tocco non fa niente; la voce del menu è spenta e TalkBack non la
  offre). «Non mentre Aria lavora su questa conversazione» è `state.live?.isBusy` (lo stato vivo di questa chat): **non**
  `runtime.isBusy`, perché il lavoro per l'overlay o su un'altra chat non tocca il ramo da copiare. **«Non mentre Aria lavora»
  vale per la conversazione mostrata, ed è voluto** (il § 6.1 del brief cita anche `runtime.isBusy`: qui non si segue, e la
  verifica 3 lo conferma). L'apertura della copia è la stessa che il cassetto fa già mentre Aria lavora altrove. In più il repository rifiuta
  un cammino con una risposta `PENDING`/`STREAMING`. Se intanto si è passati a un'altra chat, la copia non si apre (è nel
  cassetto) e la notifica c'è lo stesso. Le frasi: «Nuova chat: riparti da qui.», con «1 allegato non c'era più.» o «N allegati
  non c'erano più.», «Non c'è abbastanza spazio per la chat nuova.», «Non sono riuscita a fare la chat nuova.».
- **§ 6.8, il nome.** `ForkOrigin` (`C/db/ForkOrigin.kt`): il nome di adesso della chat di partenza, o `forkedFromTitle` se è
  stata cancellata (`id` null, D-5); vuoto → «una chat senza titolo». `ForkOrigin.observe` per la pagina (segue un cambio di
  nome e la cancellazione), `ForkOrigin.of` per il file di Condividi (una volta). Al posto di un `forkOrigin` nel repository
  [O]: la `ChatViewModel` lo costruisce dai flussi che legge già (`observeConversation`), e così le prove della pagina, che
  hanno un archivio finto, lo provano davvero.
- **§ 6.8, la barra.** La direzione minimale vuole il centro libero; il titolo in linea si mostra solo dove dice qualcosa in
  più: già per una temporanea, ora anche per un ramo. Il sottotitolo è «Continuata da «‹nome›»» (con le virgolette basse,
  come nel file: il nome di una chat dentro una frase si legge meglio), «Temporanea · Continuata da «‹nome›»» per una
  temporanea. Il segno del ramo è un tasto della barra (`button("ramo", Icons.AutoMirrored.Rounded.CallSplit, …)`): apre la
  chat di partenza; cancellata, `enabled = false`. I nomi per TalkBack: «Continuata da «‹nome›»: apri la chat di partenza» e
  «Continuata da «‹nome›». La chat di partenza è stata cancellata.».
- **§ 6.8, il cassetto.** Le righe delle chat non hanno icona: il segno (16 dp, `onSurfaceVariant`, la descrizione
  «Continuata da «‹nome›»») sta in `trailing`, prima di «…», quindi il testo delle righe non si sposta (provato). Sulle schede
  del telefono accanto alla data, sul titolo di un risultato della ricerca in `trailing`. Si legge da `forkedFromTitle` della
  lista (`Conversation`, `SearchHit`), nessuna query per riga. In `SearchHit` il titolo di partenza è nascosto quando è
  nascosto il titolo (un titolo che viene da un turno privato).
- **Il modello scelto per la chat di partenza** non passa alla copia (si apre col modello di serie): sarebbe una chiave in più
  nel DataStore (`chat.‹id›`), che il brief esclude. Vedi i punti aperti. **Superato nel giro 2 (§ 11):** `chat.‹id›` non è un
  tipo di chiave nuovo, e il modello ora passa.

### 10.3 La migrazione e le sue prove

- `PAMPAI_DB_VERSION = 15`; `AutoMigration(from = 14, to = 15)` col commento come le altre; due colonne
  `@ColumnInfo(defaultValue = "NULL")` in fondo a `ConversationEntity`: `forkedFromId INTEGER DEFAULT NULL`,
  `forkedFromTitle TEXT DEFAULT NULL`. Nessun indice, nessuna chiave esterna. `ConversationDao.clearForkedFrom` (una query,
  non una colonna) la usa `delete` nella sua transazione.
- **`15.json`** (identityHash `92704e3446dcc0dba7c3e4b052ac04b5`): confrontato per struttura con `14.json`, cambia solo
  `conversations`, con le due colonne; indici, chiavi esterne e viste uguali; le stesse 32 tabelle.
- **`Migration14To15Test`** (2): `migratesV14ToV15KeepingRows`, da un v14 con una chat ad albero e una versione sorella
  (fallita), una temporanea, un allegato, uno scambio salvato con un riferimento all'allegato, un riassunto del ramo, una
  scrittura nel registro, un consumo, un ricordo e una domanda con una riga che sembra una chiave (inventata): `user_version =
  15`, le due colonne nullabili e NULL sulle righe di prima, **tutte le tabelle contate** e le righe di otto tabelle (e di
  `conversations` sulle colonne v14) **confrontate una per una**, `foreign_key_check` vuoto, `integrity_check = ok`, nessun
  indice né chiave esterna nuovi su `conversations`, lo schema validato con `15.json` (`runMigrationsAndValidate`); poi Room v15
  sul file migrato: un ramo coi due campi si scrive e si rilegge, e `ConversationsRepository.delete` della chat di partenza
  mette il legame a NULL e lascia il nome. `schemasV7ToV14KeptAndV15Exported`: `7.json..14.json` immutati (identityHash e
  SHA-256 a fine riga LF; per `14.json` `33b6f441acfc69e010ff2ea26139177a` / `f166dc2a7fcd66c7d960511a59ac8dba6f4401167a93a31f80b2f190b3a1b450`,
  calcolati sul file di `main`), `15.json` esportato con le due colonne.
- **`Migration13To14Test`**: `assertTrue(PAMPAI_DB_VERSION >= 14)`. **`MigrationsTest`**: `14 to 15` nelle due liste.
- La copia di sicurezza prima della migrazione (`pampai.db.v14-backup`) la fa `DatabaseSafety` con `PAMPAI_DB_VERSION`,
  senza cambi (`DatabaseBackupTest` verde): si guarda sul Tab al passo M.

### 10.4 Le prove nuove

| Prova | Cosa (brief) |
|---|---|
| `AnswerActionsTest.stoppedCopyHasNoChipMarkers`, `doneSheetKeepsTheSavedText`; `AriaMarkdownTest.copyTouchesOnlyUnfinishedAnswers` | punto 0 e verifica 2.1: «Copia» e il foglio su una fermata senza marcatori, il codice intero; una riuscita identica |
| `AnswerActionsTest.previewWaitsForTheFinishedAnswer` | verifica 2.2: nessuna anteprima durante cinque pezzi, una a risposta finita, e il menu si apre |
| `AnswerActionsTest.talkBackRegenerateOpensItsMenu`, `talkBackRetryMenuWithoutText` | verifica 2.3 |
| `AnswerActionsTest.longPressOpensTheMenu`, `talkBackActionsWithoutTheRow` (estese) | § 9.1.4–5: la voce e l'azione «Nuova chat da qui» |
| `NewChatFromHereTest` (8): `menuOffersNewChatOnlyWhenAllowed`, `talkBackOffersNewChatOnDone`, `newChatOpensTheCopyWithNotice`, `copyNoticesTellWhatHappened`, `doubleTapMakesOneCopy`, `branchBarFollowsTheOrigin`, `temporaryBranchSubtitle`, `plainChatHasNoBranchMark` | § 9.1.4–5, § 9.5.8 (la pagina passa `keep`, gli altri chiamanti no), § 9.5.10–13: la voce solo su una riuscita e non con Aria al lavoro qui, spenta durante la copia; un doppio tocco, una copia; le notifiche; la barra col nome che segue i cambi, il tasto che apre la chat di partenza e, a chat cancellata, spento e detto da TalkBack |
| `BranchMarkTest` (3) | § 9.5.12: il segno sulle righe (anche a chat di partenza cancellata), il testo che non si sposta, le schede, i risultati della ricerca |
| `ChatShareTest.branchFileSaysContinuedFrom` | § 9.2b.1 e D-5: «Continuata da «‹nome›»» nel file, col nome di adesso e a chat cancellata |
| `CopyBranchTest` (15) | § 9.5.1–13 sul repository vero: `copiesOnlyTheShownPath`, `onlyFromAFinishedAnswer`, `recordsAndSummaryFollowTheCopy`, `attachmentsAreCopiedFiles`, `runsCopiedWithoutTokens`, `privateTurnStaysPrivate`, `ledgerWritesCopiedPerLineage`, `sharedQuestionStaysGuarded`, `temporaryCopyKeptByKeep`, `searchFindsTheBranch`, `failureMidCopyLeavesNothing`, `fullDiskStopsTheWholeCopy`, `lowSpaceDoesNotStart`, `missingFileIsSkippedAndCounted`, `originRenamedOrDeleted` |
| `RewriteEngineTest.copyDoesNotRedoTheActions`, `copiedSisterWriteStillBlocks` | § 9.5.6 e § 6.3b, **dal motore vero**: nella copia «Rigenera» e «Più breve» su una risposta con l'azione fatta (`COMPLETED`) e su una con l'esito incerto (`UNCERTAIN`) non chiamano lo strumento (contatore a zero), nessuna riga nuova né `DISPATCHED`, il rifiuto del registro («comando esplicito») nel risultato dello strumento, le card sotto le due risposte copiate; la sveglia della versione sorella blocca lo stesso e non mette una card |
| `MemoryR2EngineTest.copyKeepsTheShareGuard` | § 9.5.7 dal motore: la seconda domanda, condivisa e non confermata, rigenerata nella copia non fa partire l'estrattore |
| `ExchangeCodecTest.remapRefsRewritesOnlyAttachmentIds` | § 6.3 |
| `Migration14To15Test` (2), `Migration13To14Test`, `MigrationsTest` | § 9.5b |

### 10.5 Il rosso prima

- **Punto 0**, davvero prima: `stoppedCopyHasNoChipMarkers` scritta e lanciata sul codice di `633c21d` (lotto
  `pampai-6b2bis-0-rosso`): rossa, negli appunti `[[apri:Meteo]]` e `[[segue:Fa`. Poi la correzione e verde
  (`pampai-6b2bis-0-verde`).
- **Verifica 2.2**, davvero prima: `previewWaitsForTheFinishedAnswer` sul codice di prima (lotto `pampai-6b2bis-v2-rosso`):
  rossa, 6 anteprime durante l'arrivo. Le due prove di TalkBack (verifica 2.3) sono di copertura: verdi anche prima.
- **«Nuova chat da qui»**: le prove usano funzioni nuove (`copyBranch`, `ForkOrigin`, `newChatFromHere`), quindi sul codice di
  prima non si compilano. Il rosso l'ho preso come nel § 9.3: dopo i commit, ogni mutazione rimette il comportamento sbagliato
  senza togliere le funzioni; tre lotti (A con tutte insieme tranne quelle che si nascondono a vicenda; B e C da sole), poi i
  sorgenti rimessi con `git checkout`.

| # | Mutazione (§ 9.8 tappa 7, punto 0, verifica 2) | Lotto | Prove cadute |
|---|---|---|---|
| T1 | i file degli allegati condivisi invece che copiati | A | `CopyBranchTest`: `attachmentsAreCopiedFiles`, `failureMidCopyLeavesNothing` (la pulizia toglie i file dell'originale), `fullDiskStopsTheWholeCopy`, `missingFileIsSkippedAndCounted` |
| T2 | i gettoni e il costo copiati | A | `CopyBranchTest.runsCopiedWithoutTokens` (240 → 480) |
| T3a | la pagina che apre la copia senza `keep` | A | `NewChatFromHereTest.newChatOpensTheCopyWithNotice` |
| T3b | `deleteTemporary` che ignora `keep` | A | `CopyBranchTest.temporaryCopyKeptByKeep` |
| T4 | `delete` che non azzera `forkedFromId` | A | `Migration14To15Test.migratesV14ToV15KeepingRows`, `CopyBranchTest.originRenamedOrDeleted` |
| T5a | le scritture del registro non copiate | B | `CopyBranchTest.ledgerWritesCopiedPerLineage`, `RewriteEngineTest.copyDoesNotRedoTheActions`, `copiedSisterWriteStillBlocks` (lo strumento parte) |
| T5b | le scritture copiate per messaggio invece che per linea | A | `CopyBranchTest.ledgerWritesCopiedPerLineage`, `RewriteEngineTest.copiedSisterWriteStillBlocks` (lo strumento parte) |
| T6 | i riferimenti agli allegati non rifatti | A | `CopyBranchTest.recordsAndSummaryFollowTheCopy` |
| T7 | i segni della condivisione non copiati | A | `CopyBranchTest.sharedQuestionStaysGuarded`, `MemoryR2EngineTest.copyKeepsTheShareGuard` (l'estrattore parte) |
| T8 | la guardia `copying` tolta | A | `NewChatFromHereTest.doubleTapMakesOneCopy` |
| T9 | il filtro delle ricevute di prima (la card della sorella sotto la risposta copiata) | C | `CopyBranchTest.ledgerWritesCopiedPerLineage`, `RewriteEngineTest.copiedSisterWriteStillBlocks` |
| P0 | «Copia» col testo grezzo | A | `AnswerActionsTest.stoppedCopyHasNoChipMarkers`, `AriaMarkdownTest.copyTouchesOnlyUnfinishedAnswers` |
| V2 | l'anteprima a ogni pezzo | A | `AnswerActionsTest.previewWaitsForTheFinishedAnswer` (5 anteprime) |

Esito dei lotti: A (`pampai-6b2bis-mutazioni-A`) `core-assistant` 36 prove, 13 cadute; `feature-assistant` 47, 5 cadute.
B (`-B`) 20 prove, 3 cadute. C (`-C`) 20 prove, 2 cadute. Le mutazioni del file Markdown con le versioni sorelle e della
cartella `chat-*` (§ 9.8) sono della tappa 6, già nel § 5.3.

Cadute durante il lavoro e corrette **nell'app**: lo spazio libero moltiplicato per 10 traboccava (sopra). Corrette **nelle
prove**: `15.json` non era ancora fra le risorse delle prove nel lotto che l'ha generato (al lotto dopo c'era); la verifica di
`dropTemporary(null)` contava anche la chiamata dell'osservatore all'apertura della chat (ora si azzerano le chiamate dopo la
prima composizione); il filtro delle azioni di TalkBack per «Copia» prendeva anche le domande; la pagina di un ramo **vuota**
(che non esiste: una copia ha sempre il suo cammino) cade sotto Robolectric in `FluidFollowBottom.jumpToEnd`
(«performMeasureAndLayout called during measure layout», come nel § 9.3), e la prova ora ha i messaggi copiati.

### 10.6 La suite completa

Una volta, sull'ultimo commit di codice `ba20cca`, lotto `pampai-6b2bis-suite` dal worktree:
`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun
:app:assembleDebug :app:assembleProva :app:lintVitalProva --continue --max-workers=2`, `BUILD SUCCESSFUL` in 10 min 13 s.
Dagli XML (`D:/pampai-build/f12-6b2/<modulo>/test-results/testDebugUnitTest/`, tutti scritti fra le 02:31 e le 02:36 UTC
del 13/12, cioè da questo lotto):

| Modulo | File XML | Prove | Fallite | Errori | Saltate |
|---|---|---|---|---|---|
| `core-assistant` | 141 | 1.107 | 0 | 0 | 0 |
| `feature-assistant` | 85 | 588 | 0 | 0 | 0 |
| `app` | 17 | 134 | 0 | 0 | 0 |

- **Nessuna caduta**, nemmeno quella nota di `ResearchSchedulerTest` (non è servito rilanciarla).
- `assembleDebug`, `assembleProva` (con `minifyProvaWithR8`) e `lintVitalProva` riusciti. La guardia del dex:
  `verificaMetodiDexDebug` 28.949 unità al più (`FPREngine.<clinit>`, soglia 60.000), per PampAI 11.280
  (`ResearchRunner.runTranche`, soglia 20.000); `verificaMetodiDexProva` 11.016 (`AiOrchestrator.askInternal`), per PampAI
  6.328. **Uguali al giro di prima**: in `AssistantEngine` cambia solo `dropTemporary(keep)`, una riga; la copia sta nel
  repository, in funzioni sue (`copyBranch`, `copyablePath`, `writeBranchCopy`).

### 10.7 Gli APK

In `D:\pampai-build\f12-6b2\consegna\`, dalla suite su `ba20cca`, firmati (`apksigner verify`: «Verifies», schema v3, lo
stesso certificato `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43` delle consegne di prima e della `debug`
di `884415c`):

| Variante | File | SHA-256 | Pacchetto, `versionCode` |
|---|---|---|---|
| debug | `app-debug-ba20cca.apk` | `c600f2fe3ff8af8b8761a4cf61ebb66c44d3d3ac6429634ba2fc0c89ee3eaff1` | `dev.pampa.pampai.debug`, 11, `1.4.0` |
| prova (R8) | `app-prova-ba20cca.apk` | `87d9bd9ece20294ff33fcb852104ad0fec830a39a8ad5ffccc94946a5abbdedd` | `dev.pampa.pampai.debug`, 11, `1.4.0-prova` |

La base del passo M, `D:\pampai-build\aria-android\qa-design3\apk\app-debug-884415c.apk` (Room v14), ha lo SHA-256 del brief
(`7d52a3d4…f97a24b8`), lo stesso pacchetto, la stessa firma e `versionCode` 11: `install -r` della `debug` qui sopra la
aggiorna coi dati. **Da sapere per il copione:** anche la `prova` ha il pacchetto `dev.pampa.pampai.debug` (era così già in
`c65b10d`, non l'ho toccato), quindi al passo A7 la sua installazione sostituisce la `debug` coi dati invece di stare
accanto, e `dev.pampa.pampai.prova` non c'è da disinstallare. Gli APK di `10d8fb9` e `c65b10d` restano accanto.

### 10.8 Per l'orchestratore

- **Lo schema:** la `.6b2` (con la `.6b2-bis`) porta Room alla **v15**; la prossima sottofase che cambia lo schema (la `.5` o
  la `.27a`) prende la v16. Va scritto nel § 5 (riga `.6b2`) e nel § 6 del piano e in `STATO.md` (non li tocco).
- **La `.14`** (le chat nell'account, DC-19) dovrà tradurre `forkedFromId` fra un dispositivo e l'altro (§ 6.5).
- **Il collaudo breve della `.6b2-bis`** (linea di taglio): sul Tab i passi **M** (la migrazione dalla `debug` di `884415c`,
  v14, con `install -r` della `debug` qui sotto: stesso pacchetto `dev.pampa.pampai.debug`, `versionCode` 11, stessa firma) e
  **A5**; sull'emulatore **B2**, **B7**, **B7b**, e la parte «Nuova chat da qui» di **B3**. Nessun copione nuovo: bastano
  `testo` e `codice`. Alla fine del Tab la v15 va disinstallata (`brief-comune.md`).
- **Da guardare nel collaudo:** come TalkBack legge il titolo della barra col sottotitolo (B7b: il brief vuole «‹titolo›,
  continuata da ‹nome›»; titolo e sottotitolo li disegna `FluidToolbar` dell'engine e non ho modo di unirli da PampAI); il
  segno del ramo nel cassetto e nella barra (C11, C12) e che non sposti il testo delle altre righe; il foglio «Seleziona testo»
  su una fermata (punto 0).

### 10.9 Note per l'engine nate qui

- `FluidIcons` senza un'icona per il ramo (si usa `Icons.AutoMirrored.Rounded.CallSplit` di Material, come la voce del menu).
- `FluidToolbar.title` (`engine-ui/…/toolbar/FluidToolbar.kt:285`) senza un posto per un'icona accanto al titolo, e senza modo
  di far leggere titolo e sottotitolo come una frase sola a TalkBack.
- `FluidFollowBottom.jumpToEnd` (`engine-ai-ui/…/chat/FluidFollowBottom.kt:262`) sotto Robolectric lancia «performMeasureAndLayout
  called during measure layout» su una pagina della chat vuota col titolo in linea: solo nelle prove (sul dispositivo una copia
  ha sempre dei messaggi), ma è la stessa caduta del § 9.3 col testo al 200 %.

### 10.10 Punti aperti

- **I file senza riga** (§ 6.2.5): se il processo muore fra la copia dei file e la transazione, i file copiati restano in
  `files/attachments` senza una riga che li usi. Nessuna pulizia automatica dei file «senza padrone», come chiede il brief.
- **Il modello della chat di partenza** non passa alla copia: la copia usa il modello di serie finché non se ne sceglie uno.
  Portarlo vorrebbe una chiave `chat.‹id›` nel DataStore per la copia; il brief dice «nessuna chiave nuova». Da decidere.
  **Chiuso nel giro 2 (§ 11):** il modello passa, con le chiavi `chat.‹id›` di sempre.
- **La card di una sveglia fatta da una versione sorella** non c'è nella copia (§ 6.3b), mentre nell'originale si vede sotto
  ogni versione della stessa domanda. La sveglia resta bloccata nei due casi.
- **«Non mentre Aria lavora»** vale per la conversazione mostrata (`state.live`), non per il lavoro altrove (`runtime.isBusy`,
  che il § 6.1 cita), **ed è voluto**: il lavoro per l'overlay o su un'altra chat non tocca il cammino da copiare, e con
  `runtime.isBusy` la voce sparirebbe senza motivo. Il brief va letto così (verifica 3, § 5). Il ricontrollo a copia finita
  è nel giro 2 (§ 11, nota 3).
- **La lettura di TalkBack del titolo e del sottotitolo** non è verificata (niente dispositivo): B7b.
- **`liftPreviewBuilds`** è un contatore nel codice dell'app usato solo dalle prove (come `replayFileBytes` del repository).
- **Le note della verifica 2** fuori da queste tre restano nel suo verbale (`D:\pampai-build\f12-6b2\qa\F6b2-verifica2.md`), non
  toccate qui.
- **Chiusi qui** dal § 9.6: «Copia» su una risposta fermata (punto 0).


## 11. Giro 2 di correzioni (13/12)

Dal verbale della verifica 3 (`revisioni/F6b2-verifica3.md`, «UNISCE» con un rilievo e sei note) e dalla decisione sul modello
della copia. Stesso ramo e stesso worktree, base `ef7c99a`, niente push, nessun emulatore né dispositivo. Ogni lotto Gradle è
partito da `gradle-slots` lanciato dalla cartella del worktree, con `--max-workers=2` e `--rerun` sui test.

**Invariati:** Room alla **v15** (`core-assistant/schemas` non toccata), manifest e permessi, `AskInput(strictToolExecution =
true)` (i tre punti non toccati), `engine/`, `engine.properties`, `piano.md`, `STATO.md`, il `local.properties`. Nessun tipo
di chiave nuovo nel DataStore. Lasciate com'erano, come chiesto: la nota 4 (la scrittura della sorella nelle `receipts` della
domanda copiata) e la nota 6 («Leggi» su una risposta fermata, alla `.6b3`).

### 11.1 I commit

| Commit | Cosa | Punti |
|---|---|---|
| `cb6e4f9` | la copia del ramo: la ricevuta della sua riga, e niente annullamento a metà dal commit ai segni | rilievo 1, nota 2, la prova di `deleteTemporary` |
| `8725c27` | «Nuova chat da qui» non salta alla copia se Aria lavora qui; il modello della chat di partenza passa alla copia | nota 3, punto 5 |
| `4681303` | la prova del «Riprova» di TalkBack con un servizio solo | nota 5 |
| (questo) | questo paragrafo, e nel § 10 «Non mentre Aria lavora» e il modello | punto 6 |

### 11.2 I punti e le loro prove

| # | Punto | Cosa si è fatto | Prove |
|---|---|---|---|
| 1 | Rilievo 1: la card di una playlist copiata non si rileggeva | In `writeBranchCopy` ogni scrittura copiata prende il suo `operationId` nuovo **e** `resultJson.operation.id` riscritto con lo stesso id, se era quello della riga di partenza (`remapReceiptOperation`, come `ExchangeCodec.remapRefs` per gli allegati). Un `operation.id` diverso (della fonte), un JSON senza `operation` o che non si legge restano come sono. `forReceipt` (`SourceBridgePolicy.kt:75–80`) non cambia: la ricevuta della copia ora è della sua riga. | `CopyBranchTest.copiedPlaylistCardRereads`: la ricevuta copiata ha l'id della riga nuova, l'originale non cambia; la rilettura dal ponte finto passa legata (`‹id nuovo›:read:playlist_details`), fuori da un turno, e resta `COMPLETED`, senza errore e senza `playlist_create`. `CopyBranchTest.copiedPlaylistStillBlocks`: nella copia una nuova `fluidify_playlist_create` sulla stessa linea si ferma con `PreviousOperationRequiresDecision` sulla riga copiata (la barriera regge); la riconciliazione rilegge e la riga resta `COMPLETED` (coi due brani riletti), nessuna riga nuova, la playlist non si rifà. `ledgerWritesCopiedPerLineage` resta verde: lì `resultJson` non ha `operation` e resta identico. |
| 2 | Nota 2: i segni della condivisione dopo il commit | La transazione, la pulizia dei file non usati, i segni e la cancellazione di una copia senza segni stanno ora in un solo `withContext(NonCancellable)`. **Anche la transazione, e non solo il passo 4 come chiedeva la nota:** la prova ha mostrato che, annullata la coroutine **dentro** la transazione, Room fa il commit e poi lancia `CancellationException`; il `catch` di prima cancellava allora i file degli allegati di una copia già scritta (le righe restavano, i file no). Con la transazione dentro `NonCancellable` la copia finisce intera. | `CopyBranchTest.cancelAfterCommitKeepsTheGuard`: annullata appena dopo il commit (un gancio di prova, `afterCopyCommit`, come `beforeCopyCommit`), la copia resta col segno sulla domanda condivisa (la seconda, quindi la guardia vive solo nel segno) e col file dell'allegato; annullata dentro la transazione, o nessuna copia e nessun file, o una copia intera, col file e il segno. |
| 3 | Nota 3: la pagina che saltava alla copia | A copia finita la pagina apre la copia solo se è ancora su questa chat **e** `state.live?.isBusy` non è vero. Se no resta dov'è, e la notifica è «La chat nuova è pronta: la trovi fra le chat.» (con gli allegati mancanti dopo, come l'altra). La stessa notifica anche quando nel frattempo si è andati altrove: prima diceva «Nuova chat: riparti da qui.» anche se la copia non si apriva. | `NewChatFromHereTest.busyChatDoesNotJumpToTheCopy`: durante la copia parte una domanda (risposta `STREAMING`, `Answering`); a copia finita nessun `selectConversation` della copia, la chat aperta resta la 1, la notifica «pronta» con «1 allegato non c'era più.». |
| 4a | Nota 5: «Riprova» di TalkBack con un servizio solo | Solo la prova. | `AnswerActionsTest.talkBackRetryOneServiceRetries`: un servizio verificato, una risposta fallita senza testo; l'azione «Riprova» di TalkBack non apre il menu (nessun «Chiedi a Groq») e manda **una** domanda. Aria accesa nella prova: con una chiave e Aria spenta, «Riprova» si ferma sulla notifica del consenso. La domanda parte dopo un passo in `Dispatchers.IO`: la prova aspetta il looper principale. |
| 4b | `deleteTemporary` con una cancellazione fallita | Solo la prova. | `CopyBranchTest.deleteTemporarySkipsAFailure`: quattro temporanee e una normale, una tenuta con `keep`, una la cui cancellazione lancia (un `AttachmentDao` finto che lancia solo per lei): tornano solo le due cancellate, quella fallita e quella tenuta restano, la chat normale anche; poi senza il guasto si cancella. |
| 5 | Il modello della chat di partenza passa alla copia | `ModelSelection.copyChoice(from, to)` → `copyChatChoice(prefs, from, to)`: `chat.‹from›`, `chat.‹from›.effort` e `chat.‹from›.helper`, se ci sono, vanno su `chat.‹to›` con lo stesso suffisso. Nessun tipo di chiave nuovo (sono le chiavi che ogni chat scrive quando si sceglie un modello, e che `forget` pulisce alla cancellazione). Senza `chat.‹from›` non si scrive niente (la copia usa `last` o quello di serie, come prima); una temporanea non salva `chat.‹id›`, quindi la copia di una temporanea non scrive niente. `ChatViewModel.newChatFromHere` la chiama dopo la copia riuscita, **prima** di aprirla, anche quando non la apre; un errore lì non toglie la copia. | `CopyChatChoiceTest` (2, nuovo): `copyTakesTheOriginModel` (le tre chiavi, l'originale e le altre intatte, nessun'altra chiave; senza aiuto niente `.helper`), `noOriginModelWritesNothing`. `NewChatFromHereTest`: `newChatOpensTheCopyWithNotice` (`copyChoice(1, 7)` prima di `selectConversation(7)`), `copyNoticesTellWhatHappened` (solo per la copia riuscita), `busyChatDoesNotJumpToTheCopy` (anche senza aprirla). |
| 6 | Il testo del brief | Nel § 10.2 e nel § 10.10: «Non mentre Aria lavora» vale per la conversazione mostrata, ed è voluto. Nel § 10.2 e § 10.10 anche il modello, chiuso qui. | — |

### 11.3 Il rosso

- **Davvero prima**, sul codice di `ef7c99a` col solo gancio `afterCopyCommit` aggiunto (lotto `pampai-6b2-g2-rosso`):
  `copiedPlaylistCardRereads` rossa (l'`operation.id` della ricevuta copiata era quello di partenza),
  `copiedPlaylistStillBlocks` rossa (la riga copiata finiva `UNCERTAIN`), `cancelAfterCommitKeepsTheGuard` rossa (la copia
  restava senza il segno), `busyChatDoesNotJumpToTheCopy` rossa (`selectConversation(9)` chiamata).
- **Il secondo pezzo della nota 2** è caduto al primo lotto verde (`pampai-6b2-g2-verde`), col solo passo 4 dentro
  `NonCancellable`: «una copia intera ha il suo file» (il commit c'era, il file no). Da lì la transazione dentro `NonCancellable`.
- **Le prove di sola copertura** (nota 5, `deleteTemporary`) e quelle del modello (funzioni nuove) col metodo del § 9.3: dopo i
  commit, un lotto di mutazioni (`pampai-6b2-g2-mutazioni`), poi i sorgenti rimessi con `git checkout`:

| # | Mutazione | Prove cadute |
|---|---|---|
| M1 | «Riprova» di TalkBack apre sempre il menu (`if (false && …)` in `ChatMessages.kt`) | `AnswerActionsTest.talkBackRetryOneServiceRetries` |
| M2 | `deleteTemporary` di prima (cancella tutte e torna tutti gli id) | `CopyBranchTest.deleteTemporarySkipsAFailure` |
| M3a | la pagina senza `copyChoice` | `NewChatFromHereTest`: `newChatOpensTheCopyWithNotice`, `copyNoticesTellWhatHappened`, `busyChatDoesNotJumpToTheCopy` |
| M3b | `copyChatChoice` senza il controllo di `chat.‹from›` | `CopyChatChoiceTest.noOriginModelWritesNothing` |

- **Cadute corrette nelle prove:** la prova di TalkBack cercava «Chiedi a» in tutta la pagina e trovava un altro testo (ora il
  nome del servizio); Aria spenta nella fixture; l'attesa del passo in `Dispatchers.IO`; nelle verifiche di mockk la catena
  `f.runtime.modelSelection.copyChoice` registrava anche il getter (ora una variabile prima della verifica). Un lotto di
  diagnosi di una prova sola (`pampai-6b2-g2-debug`, passato) è partito dal runner senza il suo `gradle_prepare`: lo segnalo.

### 11.4 La suite completa

Una volta, sull'ultimo commit di codice `4681303`, lotto `pampai-6b2-g2-suite` dal worktree:
`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun
:app:assembleDebug :app:assembleProva :app:lintVitalProva --continue --max-workers=2`, `BUILD SUCCESSFUL` in 10 min 28 s. Dagli
XML (`D:/pampai-build/f12-6b2/<modulo>/test-results/testDebugUnitTest/`, tutti scritti fra le 03:14 e le 03:19 UTC del 13/12,
cioè da questo lotto):

| Modulo | File XML | Prove | Fallite | Errori | Saltate |
|---|---|---|---|---|---|
| `core-assistant` | 142 | 1.113 | 0 | 0 | 0 |
| `feature-assistant` | 85 | 590 | 0 | 0 | 0 |
| `app` | 17 | 134 | 0 | 0 | 0 |

- **1.837 prove, nessuna caduta** (8 in più del § 10.6: 4 in `CopyBranchTest`, 2 in `CopyChatChoiceTest`, 1 in
  `AnswerActionsTest`, 1 in `NewChatFromHereTest`). `ResearchSchedulerTest` non è caduta: non è servito rilanciarla.
- `assembleDebug`, `assembleProva` (con `minifyProvaWithR8`) e `lintVitalProva` riusciti. La guardia del dex: uguale al § 10.6
  (`verificaMetodiDexDebug` 28.949 unità, per PampAI 11.280 in `ResearchRunner.runTranche`; `verificaMetodiDexProva` 11.016,
  per PampAI 6.328).

### 11.5 Gli APK

In `D:\pampai-build\f12-6b2\consegna\`, dalla suite su `4681303`, firmati (`apksigner verify`: «Verifies», schema v3, lo stesso
certificato `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43` delle consegne di prima):

| Variante | File | SHA-256 | Pacchetto, `versionCode` |
|---|---|---|---|
| debug | `app-debug-4681303.apk` | `ce30e75454bd62fdb67d4fb6cba3d33061d70b9a8bb94158089f762cf6516892` | `dev.pampa.pampai.debug`, 11, `1.4.0` |
| prova (R8) | `app-prova-4681303.apk` | `1bbfa3a708f5cb13a3e93ea2e90840d685f1512c83ef61b25ae536d01dc699b5` | `dev.pampa.pampai.debug`, 11, `1.4.0-prova` |

Stessa base dati (Room v15) degli APK di `ba20cca`, che restano accanto: un `install -r` sopra di loro tiene i dati.

### 11.6 Punti aperti

- **Il rilievo 1 non è visto su un dispositivo:** sui dispositivi gli strumenti che scrivono non si usano, quindi nessun
  collaudo tocca una card di playlist copiata. Lo provano solo le due prove qui sopra, col ponte finto.
- **La notifica «La chat nuova è pronta: la trovi fra le chat.»** è nuova, e vale anche per il caso di prima (si è andati
  altrove durante la copia). Il testo è [O]: da guardare nel collaudo.
- **Il modello copiato** è quello salvato per la chat di partenza; una scelta fatta nel selettore ma non ancora salvata (il
  salvataggio è asincrono) può non arrivare alla copia se la copia parte nello stesso istante. Non provato su un dispositivo.
- **Restano come prima:** la nota 4 (la scrittura della sorella attaccata alla domanda copiata), la nota 6 («Leggi» su una
  risposta fermata, alla `.6b3`), i file copiati senza riga se il processo muore fra i file e la transazione (§ 10.10), la
  lettura di TalkBack del titolo e del sottotitolo (B7b).

## 12. D-G1: il WAL dopo la migrazione sul Tab (13/12)

Il difetto grave del collaudo sul Galaxy Tab S9 (`qa-tab\F6b2-qa-tabs9.md`, riga D-G1): dopo la migrazione 14 → 15, un
`force-stop` e un avvio a freddo, PampAI si fermava su «Le conversazioni salvate sono rovinate … (causa: WAL non valido:
firma WAL non riconosciuta (0x0) …)», anche dopo «Riprova». Il file principale era intero.

### 12.0 I commit

| Commit | Cosa |
|---|---|
| `ea2c782` | la correzione (`DatabaseSafety.kt`, `DatabaseModule.kt`) e `WalLeftoverTest` |
| `44287df` | le righe della `debug`: i descrittori si riconoscono dal nome (sull'emulatore dicevano sempre «nessuno») |
| questo | il report (§ 12) |

### 12.1 La causa

**In due righe:** dopo una migrazione (o una creazione) `FrameworkSQLiteOpenHelper` di androidx **chiude e riapre** il
database; la chiusura dell'ultima connessione fa il punto di controllo e toglie `-wal` e `-shm`. Sul SQLite di Samsung al
posto del `-wal` resta un file che non è un WAL. SQLite lo ignora (zero frame) e lo sovrascriverebbe alla prima scrittura.
Se la sessione non scrive niente e il processo muore, il file resta, e la nostra guardia lo prendeva per un WAL rovinato.

Come l'ho provato, passo per passo:

1. **La chiusura e la riapertura ci sono.** In `androidx.sqlite:sqlite-framework-android:2.6.2` (quella che usa Room
   2.8.4), `FrameworkSQLiteOpenHelper.OpenHelper.onUpgrade` (e `onCreate`, `onDowngrade`) mette `migrated = true`, e
   `getSupportDatabase` dopo `innerGetDatabase` fa `if (migrated) { close(); return getSupportDatabase(writable) }` (letto
   nel bytecode con `javap`). È l'unico punto che chiude l'archivio durante una sessione: «Ricomincia» si rifiuta con un
   archivio aperto (`OpenArchives`), e Room resta aperto per tutto il processo.
2. **La memoria condivisa lo dice.** Il `-shm` lasciato sul Tab (`db\dopo\pampai.db-shm`) ha le due intestazioni uguali e il
   checksum giusto, con `mxFrame` 0, `iChange` 0, sale a zero, `szPage` 0, `aReadMark[1]` libero: è quella che scrive
   `walIndexRecover` quando trova un WAL vuoto (o senza firma), e nessuna scrittura dopo. Il `-shm` è passato da `0600` a
   `0660`: è un file nuovo, cioè quello di prima era stato tolto (lo toglie solo SQLite, chiudendo l'ultima connessione dopo
   un punto di controllo completo). Il file principale è v15 con le righe migrate: il punto di controllo c'è stato.
3. **Sull'emulatore lo stesso giro lascia un WAL vuoto.** Nel collaudo dell'emulatore (`qa-bis\db\dopo\`, SQLite AOSP), dopo
   la stessa sessione v15, il `-shm` è **identico byte per byte nell'intestazione** a quello del Tab (`mxFrame` 0, sale a zero,
   `0660`) e il `-wal` è lungo **0 byte**. Sul Tab, al posto di quei 0 byte, c'è il file strano: 417.792 byte, i byte 0–15 a
   zero, ai byte 16–31 sale e checksum del WAL di prima, **i byte 32–4095 tutti a zero**, casuale da 4096. **Corretto nel
   giro 3** (§ 13, con le misure del revisore della verifica del D-G1): del WAL di prima in quel file **restano solo i byte
   16–31**. Il primo blocco è stato riscritto per intero (il WAL di prima, fra 32 e 4095, aveva 70 byte non nulli), e nessuno
   dei blocchi da 64 byte da 4096 in poi si trova nel WAL di prima o nel file principale: il resto **non viene da nessun file
   dell'archivio**. Non sono quindi i frame vecchi «senza firma». La lunghezza è **102 × 4096**, e il WAL di prima aveva
   proprio **102 posti di frame** (420.272 = 32 + 102 × 4120): un indizio di un file preallocato sul numero dei frame, coi
   blocchi mai scritti che sul file system cifrato si leggono come byte a caso (un'ipotesi). I byte 16–31 sono
   l'intestazione del WAL **al momento della chiusura**: i 21 frame della v14 non erano ancora nel file principale (le
   chiusure in sola lettura non fanno il punto di controllo, punto 5), quindi i frame della migrazione si sono aggiunti
   **alla stessa generazione, con lo stesso sale**. Per questo un frame vero lasciato lì avrebbe quel sale, e la guardia lo
   fermerebbe (§ 12.3).
4. **Senza migrazione non succede** perché senza migrazione non c'è la chiusura in mezzo; e su un archivio nuovo (`onCreate`)
   la chiusura c'è, ma poi la sessione scrive (una domanda), e la prima scrittura riscrive l'intestazione all'offset 0: il WAL
   torna valido (r01, r02 del Tab). Nella sessione del D-G1 dopo la migrazione si sono solo aperte due chat: nessuna scrittura
   (`mxFrame` 0, `iChange` 0), poi `force-stop`.
5. **I `POSIX Error : 9` / `LOCK : Getting lock (4) failed due to (9)` non sono la causa.** Sono le chiusure delle nostre
   connessioni in sola lettura: alla chiusura SQLite prova il lucchetto `EXCLUSIVE` (4) sul file principale per fare il punto
   di controllo, e su un descrittore aperto in sola lettura `fcntl(F_SETLK, F_WRLCK)` dà `EBADF` (9): niente punto di
   controllo, niente danno. Quattro nella sessione della migrazione = le quattro aperture in sola lettura (la versione, la
   fotografia, i due controlli della copia). **Ne compare uno a ogni avvio a freddo** anche senza migrazione e senza difetto
   (pid 27208 alle 04:37:57, pid 10438 e 10688 nella `prova` alle 05:01, `log\logcat-debug-sessione.txt` e `logcat-prova.txt`),
   e quegli avvii vanno bene. Il SQLite di Samsung lo scrive nel registro, quello AOSP no (e infatti sull'emulatore non c'è).
6. **Nessun descrittore chiuso due volte.** Il nostro codice legge gli originali solo in lettura (`FileInputStream`,
   `RandomAccessFile(…, "r")`), ogni descrittore in un `use {}` solo, e nessuno è aperto mentre Room lo è (le copie si fanno
   prima di Room, dentro `DatabaseLock`; sull'emulatore la riga dei descrittori lo mostra, § 12.5b C). Un descrittore chiuso due volte su Android lo ferma `fdsan` (nessuna riga `fdsan` in
   nessun registro del Tab). Un descrittore scambiato porterebbe nel WAL i byte di un altro file aperto in quel momento, ma
   quando Room apre e chiude l'archivio le nostre copie sono finite e i loro descrittori chiusi; e i byte 16–31 sono del WAL
   di prima, non di un altro file. Il casuale da 4096 in poi assomiglia a blocchi del file system cifrato (FBE) letti per
   un file che non li ha mai scritti: è un'ipotesi, non una prova. Quello che conta per la correzione è provato: SQLite
   non usa quel file (zero frame), il `-shm` dice zero, e nessun altro file riceve i suoi byte. Chi riscrive il primo blocco
   e da dove vengono i 101 blocchi a caso resta dentro il SQLite e il file system di Samsung (§ 12.9).

Il punto preciso (la chiusura lascia il file o la riapertura lo rifà) e il perché del contenuto restano dentro il SQLite e
il file system di Samsung, che da qui non si leggono: la `debug` nuova lo scrive nel registro (§ 12.5), e la prova sul Tab
lo dice. Perché sul Tab la sessione non ha scritto niente dopo la riapertura lo ha mostrato l'emulatore (§ 12.5b): Android
scrive aprendo solo se la lingua in `android_metadata` è cambiata, e sul Tab non lo era.

### 12.2 La correzione

Due parti, in `core-assistant/…/di/DatabaseSafety.kt` e `DatabaseModule.kt`:

1. **Dopo l'apertura di Room, il file si svuota** (`settleWalAfterOpen`, passo 6 di `openDatabase`): se sul disco c'è un
   `-wal` non vuoto con un'intestazione che SQLite butta per intero, si fa `PRAGMA wal_checkpoint(TRUNCATE)` sulla
   connessione di Room. SQLite, che quel file l'ha già ignorato (zero frame), lo tronca a 0 byte. Non cambia una riga, non è
   PampAI che tronca un file dell'archivio: è SQLite, come a ogni punto di controllo. Così un `force-stop` subito dopo la
   migrazione trova un WAL vuoto. Con l'archivio aperto si legge **solo il `-wal`** (la pagina la dice SQLite,
   `db.pageSize`): un nostro descrittore sul file principale o sul `-shm`, chiuso, toglierebbe a SQLite i suoi lucchetti POSIX
   su quel file (la pista 2 del brief); sul `-wal` SQLite non ne tiene.
2. **La guardia rivista** (§ 12.3), per chi c'è già dentro e per un processo che muore fra la riapertura e il passo 6.

Il resto non cambia: le copie, la copia grezza, i resti, i registri.

### 12.3 La guardia rivista

`checkWalHeader` dice ora anche **se SQLite butterebbe il WAL per intero** (`Damaged.sqliteIgnoresWal`), con le regole di
`walIndexRecover`: meno di 32 byte, firma sconosciuta, dimensione della pagina non valida, checksum dell'intestazione
sbagliato. Una versione del formato diversa (SQLite non apre) o una pagina diversa dal file principale restano danni che
fermano come prima.

Per un file che SQLite butta, `guardWalBeforeRead` si chiede se **c'è qualcosa da perdere** (`walHasNothingToLose`):

- **nessun frame intero** (il file è più corto di 32 + 24 + pagina): niente da perdere;
- se no servono **tutte e due** le prove:
  1. il `-shm` c'è, le sue due intestazioni sono uguali, inizializzate, alla versione 3007000 e col checksum giusto, e
     dicono **zero frame**: l'ultimo processo non aveva niente nel WAL. Senza `-shm` o con uno che non torna: «da proteggere»;
  2. **nessun frame** porta il sale dell'intestazione (byte 16–23), e **nessun sale si ripete** fra due frame: i frame veri di
     una sessione hanno tutti lo stesso sale di 8 byte, dei byte a caso no. Si leggono solo i 24 byte d'intestazione di ogni
     frame, mai le pagine.

Se non c'è niente da perdere, la copia grezza **si tenta lo stesso** (si riusa se ce n'è già una con gli stessi byte, come
sul Tab), una riga nel registro, e si apre; il passo 6 svuota poi il file. **Se la copia grezza non riesce** (disco pieno),
l'apertura va avanti lo stesso: il file non ha niente da perdere, e SQLite lo ignora (giro 3, nota 6 della verifica). Se no,
si ferma come prima: copia grezza e «rovinato». Dal giro 3 (§ 13) anche il passo 6 guarda i frame col sale prima di svuotare.

**Il perché, con le prove.** Sul Tab il `-shm` dice `mxFrame` 0 e nessuno dei 101 posti di frame del file ha il sale
dell'intestazione o un sale ripetuto (letto con Python sui file del Tab). Sul WAL v14 di prima (`db\prima\`), invece, 21
frame hanno il sale dell'intestazione (proprio `mxFrame` 21 del suo `-shm`), e gli altri 81 hanno due sali, ripetuti: con
la firma rovinata resterebbe fermo. Il pericolo che la guardia della `.1a` vuole evitare (un WAL con transazioni confermate
e l'intestazione rovinata, che SQLite butterebbe in silenzio) ha sempre i suoi frame col sale e un `-shm` che li conta; il
file di Samsung non ha né l'uno né l'altro.

**Chi c'è già dentro** (oggi solo il Tab, con `pampai.db` messo da parte): con la `debug` nuova, «Riprova» (o un avvio)
passa, la copia grezza `pampai.db.v15-grezza-…` di allora si riusa, e il passo 6 svuota il file. Non serve «Ricomincia». Per
riaprire quell'archivio sul Tab bisogna rimetterlo in uso a mano (§ 12.6, prova B), perché il Tab adesso usa `pampai-2.db`.

### 12.4 Il rischio per gli altri file e per le altre migrazioni

- **Gli altri file** (DataStore, cassaforte della memoria, chiavi, registri): nessun rischio da qui. Il difetto non sposta
  byte fra file; il nostro codice non tiene descrittori sugli originali mentre Room è aperto; nessuna chiusura doppia.
- **Le migrazioni v7 … v14 e la `.1a`**: stesso rischio latente da quando c'è la guardia (`.1a`, quarto giro B1), su ogni
  telefono il cui SQLite non toglie il WAL alla chiusura. Ogni migrazione (e ogni creazione, anche dopo «Ricomincia») passa
  dalla chiusura e riapertura di androidx. Sul Tab le migrazioni v10 → v14 sono passate perché dopo ognuna la sessione ha
  scritto. Il passo 6 copre tutte le versioni (gira a ogni apertura, non solo alla 14 → 15). Le prove che già c'erano
  (`DatabaseSafetyTest`, `DatabaseBackupTest`, `SnapshotCopyTest`, `WalGuardTest`, `ArchiveSafetyTest`,
  `DatabaseCorrectionsTest`, `TransientErrorsTest`, `Migration*Test`, `DataStartup*`) restano verdi senza cambiarle (§ 12.7).
- **Il S25 di Alessio** (Room v14): con la `.6b2` di prima il rischio c'era (migrazione, poi una sessione senza scritture,
  poi un processo ucciso dal sistema). Con questa no.

### 12.5 Le prove

`WalLeftoverTest` (nuova, 7 prove, Robolectric su file veri). Lo stato del Tab rifatto: un archivio v15 vero con una chat
inventata, il `-wal` del Tab (417.792 byte, firma a zero, i byte 16–31 del Tab, casuali da 4096 con un seme fisso) e i primi
136 byte veri del `-shm` del Tab (solo contatori).

| Prova | Cosa | Prima della correzione |
|---|---|---|
| `il WAL del Tab non ferma l'avvio` | `openDatabase` apre, le righe ci sono | **rossa**: «WAL non valido: firma WAL non riconosciuta (0x0) · copia grezza in pampai.db.v15-grezza-1000», lo stesso messaggio del Tab |
| `dopo l'apertura il WAL e' pulito` | subito dopo l'apertura il `-wal` sul disco è vuoto o valido; un `force-stop` lì e un avvio aprono | **rossa** prima; **rossa anche con la sola guardia rivista** (passo 6 spento): «sul disco resta un WAL senza firma valida (417792 byte, …)» |
| `frame veri - ferma` | un WAL vero con un ricordo solo nel WAL, la firma a zero come sul Tab e il `-shm` del Tab (zero frame): si ferma, copia grezza, byte uguali | verde (deve restarlo) |
| `shm con frame - ferma` | il file del Tab con un `-shm` che dice 3 frame: si ferma | verde |
| `senza shm - ferma` | il file del Tab senza `-shm`: si ferma | verde |
| `riga del collaudo` | la riga della `debug` ha dimensioni, intestazione e contatori, mai il testo della chat; senza contatori non legge il `-shm` | — |
| `shm come quella del Tab` | il `-shm` costruito nelle prove ha gli stessi byte di quello del Tab | — |

**Registri in più, solo nella `debug`** (`FLAG_DEBUGGABLE`; la `prova` no), etichetta `PampaiDatabase`, righe `file [passo]`:
`avvio`, `prima di Room` (coi contatori del `-shm`), `configura 1`, `dopo la migrazione 14 → 15, prima di chiudere e
riaprire`, `configura 2` (la riapertura: il `-wal` come l'ha lasciato la chiusura), `Room aperto`, `WAL svuotato`. Ogni riga:
nome, dimensione e ora del file principale, del `-wal` e del `-shm`; i 32 byte d'intestazione del `-wal` (firma, versione,
pagina, sequenza, sale, checksum); `mxFrame` del `-shm` solo quando nessuna connessione è aperta; i descrittori del processo
su quei file (`/proc/self/fd`, «numero→nome»). Mai pagine né righe. In più, in tutte le varianti, una riga di avviso quando la
guardia lascia passare un file che SQLite butta e quando il passo 6 lo svuota.

### 12.5b La prova sull'emulatore

`Medium_Phone` (`emulator-5554`, SQLite AOSP), riavviato con `-gpu host -memory 4096 -no-snapshot-save`, lucchetto
`pampai-dg1`; per A, B e B2 la `debug` di `ea2c782` (la logica è quella di `44287df`, cambia solo la riga dei descrittori),
per C quella di `44287df`. Registri, copie e catture in `D:\pampai-build\f12-6b2\qa-dg1\` (`log\`, `db\`, `shots\`).

- **A, la migrazione 14 → 15** (base `884415c`, poi `install -r`): `file [configura 2]` dice `pampai.db 368640 B`, `-wal 0 B`.
  La chiusura di androidx ha fatto il punto di controllo e tolto il WAL, la riapertura ne ha uno vuoto: è il meccanismo
  del § 12.1, visto dal vivo. Su AOSP il passo 6 non ha niente da fare (nessuna riga «non era un WAL»). Dopo `force-stop`
  il `-wal` è a 0 byte, e la riapertura va bene (`log\A-sessione.txt`, `log\A-riapertura.txt`).
- **B, lo stato del D-G1** (i tre file di `qa-tab\db\errore\` messi al posto dell'archivio, SHA-256 uguali): due righe «il WAL
  di pampai.db non e' un WAL (firma WAL non riconosciuta (0x0)) ma non ha frame da perdere: SQLite lo ignora, si apre», una
  copia grezza `pampai.db.v15-grezza-…` col suo `-wal`, e l'archivio si apre: 2 chat («Domanda migrazione uno», «Chat
  rinominata di prova»), 8 messaggi, v15, `integrity_check` ok. Qui però Android ha scritto aprendo (una pagina,
  `android_metadata`: l'archivio del Tab dice `it_IT`, l'app sull'emulatore `it`), e la prima scrittura ha riscritto
  l'intestazione: il passo 6 non è servito. **È anche il perché del Tab**: là la lingua era la stessa, Android non ha
  scritto niente, e il file è rimasto.
- **B2, lo stesso con la lingua uguale** (una copia del file principale del Tab con `android_metadata` = `it`, il `-wal` e il
  `-shm` del Tab): `file [configura 1]` e `file [Room aperto]` col `-wal` ancora senza firma (417.792 byte), poi **«dopo
  l'apertura il -wal di pampai.db non era un WAL (firma WAL non riconosciuta (0x0)): punto di controllo TRUNCATE fatto, ora
  0 byte»** e `file [WAL svuotato]` con `-wal 0 B`. `force-stop`: `-wal` a 0 byte; riapertura pulita; le stesse 2 chat e 8
  messaggi, `integrity_check` ok (`log\B2-sessione.txt`, `log\B2-riapertura.txt`, `shots\B2-riapertura.png`: l'app al
  benvenuto, nessuna pagina d'errore).
- **C, la riga dei descrittori con `44287df`** (`install -r` sopra B2): a `avvio` e `prima di Room` l'unico descrittore sui
  file dell'archivio è `pampai.db.lock` (le copie e le letture in sola lettura hanno chiuso tutto); da `configura 1` ci sono
  quelli di SQLite (`pampai.db`, `-wal`, `-shm`) (`log\C-44287df.txt`).
- Alla fine: `dev.pampa.pampai.debug` disinstallata, emulatore spento senza salvare lo stato, lucchetto rilasciato.

### 12.6 La prova da rifare sul Tab

Sul Galaxy Tab S9 (`-s R52X50DKRBW` in ogni comando; **mai** `dev.pampa.pampai`, mai il S25). APK da
`D:\pampai-build\f12-6b2\consegna\`, con lo SHA-256 ricalcolato prima di installare:
`aria-android\qa-design3\apk\app-debug-884415c.apk` (base v14) e `app-debug-44287df.apk` (§ 12.8). Prima di tutto copiare
`databases/` di `dev.pampa.pampai.debug` (sono dati dei copioni), poi `adb uninstall dev.pampa.pampai.debug`.

**A. La migrazione, come nel D-G1, con la correzione.**

1. `install` della base `884415c`; onboarding come nel collaudo; due chat col copione `testo`, una rinominata (come M).
2. `am force-stop dev.pampa.pampai.debug`; copia di `databases/` (`prima`).
3. `logcat -c`; `install -r app-debug-44287df.apk`; avvio a freddo; aprire le due chat **senza fare domande** (nessuna
   scrittura: è il caso del D-G1); aspettare 30 s.
4. `logcat -d -s PampaiDatabase:* SQLiteLog:*` nel file `log\g1-A-sessione.txt`. Righe attese, nell'ordine: `file [avvio]`,
   `file [prima di Room]`, `copia di sicurezza della versione 14`, `file [configura 1]`, `file [dopo la migrazione 14 → 15,
   prima di chiudere e riaprire]`, **`file [configura 2]`** (il `-wal` come l'ha lasciato la chiusura di androidx: se è il
   difetto, una dimensione non zero e `intestazione=00000000…`), `file [Room aperto]`, poi **`dopo l'apertura il -wal di
   pampai.db non era un WAL (firma WAL non riconosciuta (0x0)): punto di controllo TRUNCATE fatto, ora 0 byte`** e
   `file [WAL svuotato]` con `-wal 0 B`. Le righe dicono anche i descrittori aperti su quei file: prima di Room deve esserci
   solo `pampai.db.lock`. Se in `configura 2` il `-wal` è a 0 byte o valido e la riga del punto di controllo
   non c'è, il SQLite di Samsung questa volta l'ha tolto: annotarlo (la correzione non ha avuto niente da fare).
5. `am force-stop`; `run-as … ls -la databases/` e copia del gruppo (`dopo`). Atteso: `pampai.db-wal` di **0 byte** (o un WAL
   valido, con la firma `377f0682`).
6. Avvio a freddo: **nessuna pagina d'errore**, le due chat si aprono; nel registro nessun «WAL non valido». Ancora
   `force-stop` e avvio a freddo: uguale.

**B. Lo stato del D-G1, già dentro («Riprova» senza «Ricomincia»).**

1. Con `app-debug-44287df` installata (dopo A, archivio in uso `pampai.db`), `am force-stop`.
2. Rimettere i file del D-G1 al posto dell'archivio, coi byte di allora (`qa-tab\db\errore\`):
   `adb exec-in run-as dev.pampa.pampai.debug sh -c 'cat > databases/pampai.db' < errore\pampai.db`, e lo stesso per
   `pampai.db-wal` e `pampai.db-shm`. Controllare con `run-as … ls -la databases/` le dimensioni: 368.640, 417.792, 32.768.
3. `logcat -c`; avvio a freddo. Righe attese: `il WAL di pampai.db non e' un WAL (firma WAL non riconosciuta (0x0)) ma non ha
   frame da perdere: SQLite lo ignora, si apre`, una copia grezza `pampai.db.v15-grezza-…` (col suo `-wal`), poi il punto di
   controllo `TRUNCATE fatto, ora 0 byte`. **Nessuna pagina d'errore**; nel cassetto le chat del collaudo del D-G1
   («Domanda migrazione uno», «Chat rinominata di prova»).
4. `am force-stop`; `-wal` di 0 byte; avvio a freddo: uguale.

Alla fine: `logcat` senza `FATAL EXCEPTION`, `am_crash` o `ANR` di `dev.pampa.pampai.debug`; l'uninstall lo decide
l'orchestratore.

### 12.7 La suite completa

Sul codice finale (`44287df`), dalla coda `gradle-slots` (`pampai-dg1-suite-2`, 391 s):
`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun
:app:assembleDebug :app:assembleProva :app:lintVitalProva --max-workers=2`, **BUILD SUCCESSFUL**. (La stessa suite era già
verde su `ea2c782`, prima del ritocco della riga dei descrittori: rifatta per avere gli APK e la suite sul codice finale.)

- **1.844 prove, nessuna caduta** (core-assistant 1.120, feature-assistant 590, app 134): le 1.837 del § 11.4 più le 7 di
  `WalLeftoverTest`. Nessuna prova di prima è cambiata.
- `assembleDebug`, `assembleProva` e `lintVitalProva` riusciti. La guardia del dex uguale al § 11.4
  (`verificaMetodiDexDebug` 28.949, PampAI 11.280; `verificaMetodiDexProva` 11.016, PampAI 6.328).

### 12.8 Gli APK

In `D:\pampai-build\f12-6b2\consegna\`, dalla suite su `44287df`, firmati (`apksigner verify`: «Verifies», schema v3, lo
stesso certificato `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43` delle consegne di prima):

| Variante | File | SHA-256 | Pacchetto, `versionCode` |
|---|---|---|---|
| debug | `app-debug-44287df.apk` | `96df3877930367ae54f5c8af7c67374c031838fcdcf901137a7972f412092fcd` | `dev.pampa.pampai.debug`, 11, `1.4.0` |
| prova (R8) | `app-prova-44287df.apk` | `84bfda8ab7c2c12cb9fca1b14627092c398221528ee617f3e87f50a7d9df98e4` | `dev.pampa.pampai.debug`, 11, `1.4.0-prova` |

Stessa base dati (Room v15) degli APK di `4681303`, che restano accanto: un `install -r` sopra di loro tiene i dati. Quelli di
`ea2c782` (fatti a metà giro) li ho tolti, perché nessuno installi quelli senza il ritocco.

### 12.9 Punti aperti

- **Il punto preciso nel SQLite di Samsung** (la chiusura lascia il file o la riapertura lo rifà, e perché da 4096 in poi è
  casuale) non si legge da qui: lo dicono le righe `configura 2` e `Room aperto` della prova A sul Tab (§ 12.6).
- **Non provato su un telefono Samsung:** la correzione è provata sui file del Tab, rifatti in Robolectric e messi tali e
  quali sull'emulatore (SQLite AOSP, § 12.5b). Il `TRUNCATE` è il punto di controllo standard di SQLite; che il SQLite di
  Samsung tronchi davvero a 0 byte lo dicono le righe «ora 0 byte» delle prove A e B sul Tab (là la lingua dell'archivio è
  quella del tablet, quindi Android non scrive aprendo e il passo 6 lavora davvero).
- **Il S25 di Alessio** è a Room v14: va aggiornato con questa `.6b2`, non con quella di `4681303`.
- **La copia grezza nel caso «niente da perdere»** si fa ancora (regola della `.1a`): sul Tab si riusa quella di allora;
  altrove, una per volta (il passo 6 toglie il caso alla sessione stessa). La rotazione non tocca le copie grezze, come prima.
- **I `POSIX Error 9` a ogni avvio** restano (sono le chiusure delle connessioni in sola lettura sul SQLite di Samsung,
  innocue). Toglierli vorrebbe dire non leggere più in sola lettura prima di Room: non qui.

## 13. Giro 3 di correzioni (13/12)

Dai verbali dei due collaudi: emulatore, `qa-bis\F6b2-bis-qa-emulatore.md` (D-3, N-E, N-F, N-H, N-I); Tab S9,
`qa-tab\F6b2-qa-tabs9.md` (N-T1, N-T3). Poi, a verifica del D-G1 finita, i punti del suo verbale
(`qa-tab\F6b2-verifica-DG1.md`): rilievi 1 e 2, note 3, 6 e 7. Stesso ramo e stesso worktree, base `831b092`, niente push,
nessun dispositivo. Ogni lotto Gradle è passato da `gradle-slots`, lanciato dalla cartella del worktree, con `--max-workers=2` e
`--rerun` sui test.

**Invariati** (`git diff 831b092..HEAD`): `engine/`, `engine.properties`, `core-assistant/schemas` (Room alla **v15**), i
manifest e i permessi, `piano.md`, `STATO.md`, il `local.properties`. `AskInput(strictToolExecution = true)` è ancora nei suoi
tre punti, non toccati. I nomi dei `@Test` nuovi stanno sotto i 50 caratteri. `DatabaseSafety.kt` e `DatabaseModule.kt` li ho
toccati solo dopo il via dell'orchestratore, a verifica del D-G1 chiusa. Di `DatabaseModule.kt` cambia una riga: la chiamata
del passo 6 riceve l'ora e le operazioni sui file.

### 13.1 I commit

| Commit | Cosa |
|---|---|
| `c3a5a00` | D-3 (la riga della provenienza, ripiego di P-82) e N-E / N-T1 (dalla partenza, Indietro torna alla copia) |
| `6ae7948` | N-T3: la riga delle azioni che si apre sotto il campo fa scorrere la pagina |
| `4e64ef2` | N-H (i tasti del foglio alti uguali) e N-I (il titolo della scheda del ramo non scende) |
| `d6e2e9c` | D-G1: niente `TRUNCATE` su un `-wal` con frame col sale; le regole della guardia provate una per una; i sali come `Long` |
| `b2af9d9` | N-F: un'immagine dal selettore di foto non si chiama più col suo numero |
| questo | questo paragrafo, e nel § 12 i punti 3 del § 12.1 e il § 12.3 corretti (note 3 e 6 della verifica) |

### 13.2 I punti e le loro prove

| # | Punto | Cosa si è fatto | Prove |
|---|---|---|---|
| D-3 | «Continuata da» e «Temporanea» non si vedevano | **Ripiego di P-82.** Una riga piccola in cima alla conversazione, sopra il primo messaggio (`ChatOriginRow`, `F/chat/ChatRoute.kt`). Dice «Temporanea», «Continuata da «‹nome›»» o «Temporanea · Continuata da «‹nome›»» (lo stesso testo di `chatSubtitle`). La direzione minimale: niente card né vetro, testo `labelMedium` in `onSurfaceVariant`, al centro, col segno del ramo (o l'occhio della temporanea) da 14 dp davanti, come nella barra. Il tocco fa quello del segno del ramo: apre la chat di partenza, oppure niente se è cancellata (D-5); la riga solo «Temporanea» non si tocca. Per TalkBack la riga è l'**intestazione** della pagina (`heading()`) e si legge «‹titolo›, continuata da «‹nome›»», «‹titolo›, temporanea» oppure «‹titolo›, temporanea, continuata da «‹nome›»». Alla barra il sottotitolo non si passa più (sul Tab si sarebbe visto due volte). Il commento dice che con P-82 il sottotitolo torna lì e la riga si toglie. Il titolo in linea resta per i rami e le temporanee (D-2). | `NewChatFromHereTest`: `originRowShowsAboveTheFirstMessage` (la riga sullo schermo e sopra il primo messaggio; la descrizione e l'intestazione; il tocco apre la partenza, a partenza cancellata non apre niente), `originRowSaysTemporary`, `originRowTemporaryBranch`, `plainChatHasNoBranchMark` (estesa: nessuna riga). `branchBarFollowsTheOrigin` e `temporaryBranchSubtitle` ora trovano il testo nella riga. |
| N-E, N-T1 | Dalla copia il segno apriva la partenza, poi Indietro usciva dall'app | **La scelta.** La chat è una rotta sola (`Routes.Home` in `PampaiRoot`) che cambia conversazione nel ViewModel; «Conversazioni» è la pagina sopra di lei. Il ritorno quindi non è una voce nuova della pila di navigazione: è un passo solo, ricordato in `ChatViewModel`. Il segno del ramo e la riga chiamano `openForkOrigin()`, che apre la partenza e ricorda (copia, partenza). Indietro lo prende un `FluidBackHandler` acceso solo quando `ChatUiState.returnsToBranch` è vero, cioè quando la chat aperta è la partenza e la copia c'è ancora (`observeConversation`). Chiama `backToBranch()`, che riapre la copia. Ogni altra apertura (il cassetto, una notifica, un chip, «Nuova chat», «Nuova chat da qui») toglie il ritorno. Un menu, un foglio o il cassetto aperti sopra registrano il loro Indietro dopo, e passano prima. Con la pagina «Conversazioni» davanti, la rotta della chat è ferma e il suo Indietro è spento. | `NewChatFromHereTest.backFromTheOriginReturnsToTheCopy`: dal segno, Indietro torna alla copia e l'attività resta. Dalla riga si apre la partenza, poi un'altra chat: Indietro non riporta più alla copia. `backSkipsADeletedCopy`: con la copia cancellata intanto, Indietro esce come sempre. |
| N-T3 | Sull'ultima risposta lunga la riga si apriva sotto il campo | Il campo è disegnato sopra la lista (l'`overlay`), quindi `bringIntoView` non basta: per la lista la parte coperta è ancora «in vista». `ChatReveal` (`F/chat/ChatReveal.kt`) conosce il bordo alto del campo, in coordinate della radice (8 dp d'aria sopra la capsula compresi), e fa scorrere la lista di quanto la riga lo supera. `rememberRevealOnOpen` sta nella risposta. Solo quando la riga passa da chiusa ad aperta (non quando torna aperta da sola dopo una rotazione), aspetta la fine dell'apertura animata, poi scorre con la molla `FluidMotion.pixels(DampingChrome, ResponseStandard)`. Con «Riduci movimento» l'apertura non è animata e lo scorrimento è un salto (`scrollBy`) al primo fotogramma utile. | `ChatRevealTest` (4, nuovo): `openedRowScrollsAboveTheComposer` (la riga si apre 40 dp sotto il campo; finita l'apertura sta sopra), `reducedMotionRowScrollsAtOnce` (sopra il campo dopo tre fotogrammi), `alreadyOpenRowDoesNotScroll`, `answerAndPageUseTheReveal`. Le prove usano una lista come quella della chat, con lo stesso `rememberRevealOnOpen`. La pagina intera, con una risposta più lunga dello schermo, non si pilota in Robolectric: le prime prove sulla pagina sono cadute in `FluidFollowBottom.jumpToEnd` con «performMeasureAndLayout called during measure layout», anche con l'orologio a mano (è il caso di `ChatPageTest.followBottomRunsOnTheScreenList`). Che la risposta e la pagina usino questi pezzi lo controlla la quarta prova sul sorgente. |
| N-F | L'immagine allegata si chiamava «234.png» | **La causa:** PampAI chiedeva già `OpenableColumns.DISPLAY_NAME`. È il selettore di foto di Android che, per riservatezza, al posto del nome del file mette l'id e l'estensione del tipo: «234.png» per `content://media/picker/…/media/234`. Il nome vero non lo dà nessuna colonna del selettore. `AttachmentFiles.shownName` tiene `DISPLAY_NAME` quando è un nome vero. Per un Uri del selettore (`content://media/picker…`) il numero vale come nessun nome, e si usa il ripiego di sempre, «allegato» (lì anche l'ultimo pezzo dell'Uri è il numero). Gli altri fornitori restano come prima. | `AttachmentNameTest` (3, nuovo): `realNameOrTheFallback` (le regole: il numero del selettore, anche con `picker_get_content`; un nome vero dal selettore resta; fuori dal selettore «234.png» è un nome vero; senza nome il ripiego di prima), `pickerNumberIsNotTheName` e `providerNameIsTheName` (da `ChatViewModel.attach` con un fornitore finto, fino allo stato della pagina). Nel fixture il lettore degli allegati ora restituisce i byte dell'immagine: il mock rilassato di una `suspend` che dà un `ByteArray` lanciava `ClassCastException`. |
| N-H | Al 200 % «Copia tutto» più alto di «Chiudi» | La riga dei due tasti è alta quanto il più alto (`height(IntrinsicSize.Max)`), e i tasti la riempiono (`fillMaxHeight()`). | `SelectTextSheetTest.bigTextButtonsHaveOneHeight` (al 200 %, su 320 dp): stessa altezza e stesso bordo alto. |
| N-I | Il titolo della scheda del ramo scendeva di circa 6 px | Il segno del ramo da 16 dp, accanto alla data (`labelSmall`, riga più bassa), alzava la riga. Ora non conta in altezza: è misurato per intero e disegnato centrato sulla riga, ma per la riga è alto zero (`withoutHeight`, `F/history/AriaDrawer.kt`). | `BranchMarkTest.branchCardTitleDoesNotDrop`: il titolo della scheda del ramo sta alla stessa distanza dalla cima della scheda che nelle altre. Prima: 108 px contro 102, i 6 px del collaudo. |
| D-G1 r. 1 | Il `TRUNCATE` dopo l'apertura non guardava i frame | `settleWalAfterOpen` chiama `hasSaltedFrames`, che legge solo il `-wal`, prima del `TRUNCATE`. Se nel file ci sono frame col sale (o se leggerli dà errore): niente `TRUNCATE`, la **copia grezza** (`rawCopyOrNull` con l'ora e le operazioni sui file di `openDatabase`) e una riga `Log.e`. Il file resta, e al prossimo avvio la guardia si ferma come per ogni WAL da proteggere, riusando la stessa copia. Se la copia non riesce, l'apertura va avanti lo stesso. Questa copia legge anche il file principale ad archivio aperto: è l'unico ramo che lo fa, ed è raro. PampAI ha un processo solo e lì tiene il lucchetto dei database; il `-shm` non si apre. Un lucchetto POSIX tolto sul file principale conta solo fra processi. Lo dice il commento. | `WalGuardRulesTest`: `frame col sale dopo l'apertura - niente TRUNCATE` (nessuna domanda a SQLite, il `-wal` intatto, la copia grezza col suo `-wal`, poi la guardia che si ferma e riusa la copia), `copia grezza fallita - niente TRUNCATE`, `file del Tab - TRUNCATE chiesto`. |
| D-G1 r. 2 | Le prove non separavano le due regole | `WalGuardRulesTest` (12, nuovo), su file fatti a mano (`WalTestBytes`, condiviso con `WalLeftoverTest`). **Solo la regola del sale dell'intestazione:** un frame solo col sale, `-shm` a zero. **Solo quella del sale ripetuto:** i primi 4096 byte a zero (l'intestazione ha perso anche il sale, il primo frame la sua intestazione), poi due frame della stessa generazione. Poi il file del Tab in piccolo (passa); il WAL più corto di un frame (passa anche senza `-shm`); il WAL troncato a metà frame (il frame intero col sale ferma, il mezzo frame non si legge); il `-shm` con le copie diverse, il checksum sbagliato, non inizializzato o troppo corto (fermano), e con `mxFrame` 3; il `TRUNCATE` su un WAL valido di Room (non si tocca), occupato o con un errore (falso, il `-wal` intatto). **`WalGuardTest`** ha ora un `-shm` che dice zero frame, e prima di ogni fermata controlla il motivo (`assertStopsForTheFrames`): il `-shm` c'è e dice zero, e i frame hanno il sale. Le sue fermate scattano per i frame, non perché manca il `-shm`. | sopra; `WalGuardTest` (5 fermate col motivo), `WalLeftoverTest` invariata nel contenuto |
| D-G1 n. 7 | `HashSet<List<Byte>>` | I sali sono `Long` (gli 8 byte del sale) in un `LongArray`, ordinato alla fine: 8 byte per frame, nessun oggetto per frame. Il sale dell'intestazione esce subito. | `WalGuardRulesTest.WAL grande di byte a caso` (16 MiB, 4.096 posti di frame: passa) |
| D-G1 n. 3 e 6 | Il report | § 12.1, punto 3: le misure del revisore. I byte 32–4095 sono tutti a zero e del WAL di prima restano solo i byte 16–31; il resto non viene da nessun file dell'archivio. 102 blocchi = i 102 posti di frame del WAL di prima. I sali sono della stessa generazione, e un frame vero lasciato lì avrebbe quel sale. § 12.3: se la copia grezza non riesce, l'apertura va avanti. | — |

### 13.3 Il rosso

- **Davvero prima**, sul codice di `831b092`, con solo le prove nuove e `AttachmentFiles.shownName` estratta senza cambiare
  comportamento (lotto `pampai-6b2-g3-rosso`). Sono cadute `originRowShowsAboveTheFirstMessage` («not displayed»),
  `originRowSaysTemporary` e `originRowTemporaryBranch` (nessuna riga), `backFromTheOriginReturnsToTheCopy` (atteso 2, era 1:
  Indietro usciva), `realNameOrTheFallback` (atteso «allegato», era «234.png») e `branchCardTitleDoesNotDrop` (108 contro 102).
  `backSkipsADeletedCopy` è di sola copertura: verde anche prima.
- **Cadute non per il difetto**, nello stesso lotto. Le due prove di N-T3 sulla pagina intera e le due di `attach` sono cadute
  in `FluidFollowBottom.jumpToEnd` («performMeasureAndLayout called during measure layout»): la risposta più lunga dello
  schermo, e la pagina vuota. Le prime le ho rifatte su una lista (`ChatRevealTest`); alle seconde ho dato una chat con un
  messaggio. Nel lotto dopo le due di `attach` sono cadute per il mock rilassato del lettore (sopra) e per il fornitore finto
  senza `openFile`. Sistemato nelle prove; il codice dell'app non è cambiato per questo.
- **Le prove di funzioni nuove** (N-T3 e il rilievo 2), col metodo del § 9.3. Dopo i commit, due lotti di mutazioni
  (`pampai-6b2-g3-mutazioni-A`, `-B`), poi i sorgenti rimessi con `git checkout`:

| # | Mutazione | Lotto | Prove cadute |
|---|---|---|---|
| M1 | `hasSaltedFrames` senza la regola del sale dell'intestazione | A | `WalGuardRulesTest`: `un frame solo col sale dell'intestazione - ferma`, `WAL troncato a meta' di un frame`, `frame col sale dopo l'apertura - niente TRUNCATE`, `copia grezza fallita - niente TRUNCATE` |
| M2 | `hasSaltedFrames` senza la regola del sale ripetuto | B | `WalGuardRulesTest.intestazione rovinata col suo sale - ferma` |
| M3 | `settleWalAfterOpen` senza il controllo dei frame | B | `WalGuardRulesTest`: `frame col sale dopo l'apertura - niente TRUNCATE`, `copia grezza fallita - niente TRUNCATE` |
| M4 | `ChatReveal.reveal` che non scorre | A | `ChatRevealTest`: `openedRowScrollsAboveTheComposer`, `reducedMotionRowScrollsAtOnce` |
| M5 | il `FluidBackHandler` della chat sempre spento | A | `NewChatFromHereTest.backFromTheOriginReturnsToTheCopy` |
| M6 | il segno nella scheda di nuovo in un `Box` normale | A | `BranchMarkTest.branchCardTitleDoesNotDrop` |
| M7 | il foglio coi due tasti di prima (il codice di `831b092`) | B | **nessuna**: vedi sotto |

- **N-H non è rosso in Robolectric.** Col codice di prima, al 200 % e su 320 dp, i due tasti escono alti uguali: sotto
  Robolectric «Copia tutto» non va a capo, perché i caratteri non hanno le misure del telefono. La prova resta come guardia:
  stessa altezza e stesso bordo alto. Che sul telefono al 200 % i due tasti siano pari è da guardare nel collaudo. Un primo
  tentativo di M7, che toglieva solo `IntrinsicSize.Max` e lasciava `fillMaxHeight()`, faceva prendere ai tasti tutta
  l'altezza del foglio: sono cadute le altre tre prove del foglio. Era la mutazione a essere sbagliata, non il codice; rifatta
  col codice di prima intero.

### 13.4 La suite completa

Una volta, sull'ultimo commit di codice `b2af9d9`, lotto `pampai-6b2-g3-suite` dal worktree:
`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun
:app:assembleDebug :app:assembleProva :app:lintVitalProva --continue --max-workers=2`, **BUILD SUCCESSFUL** in 8 min 24 s.
Dagli XML (`D:/pampai-build/f12-6b2/<modulo>/test-results/testDebugUnitTest/`, scritti fra le 05:31 e le 05:35 UTC del 13/12,
cioè da questo lotto):

| Modulo | File XML | Prove | Fallite | Errori | Saltate |
|---|---|---|---|---|---|
| `core-assistant` | 144 | 1.132 | 0 | 0 | 0 |
| `feature-assistant` | 87 | 604 | 0 | 0 | 0 |
| `app` | 17 | 134 | 0 | 0 | 0 |

- **1.870 prove, nessuna caduta**: le 1.844 del § 12.7 più 26 nuove. In `core-assistant` le 12 di `WalGuardRulesTest`. In
  `feature-assistant` 5 in `NewChatFromHereTest`, 3 in `AttachmentNameTest`, 4 in `ChatRevealTest`, 1 in `SelectTextSheetTest`
  e 1 in `BranchMarkTest`.
- `assembleDebug`, `assembleProva` (con R8) e `lintVitalProva` riusciti. La guardia del dex è uguale al § 12.7:
  `verificaMetodiDexDebug` 28.949 unità, per PampAI 11.280 (`ResearchRunner.runTranche`); `verificaMetodiDexProva` 11.016,
  per PampAI 6.328.

### 13.5 Gli APK

In `D:\pampai-build\f12-6b2\consegna\`, dalla suite su `b2af9d9`. Sono firmati (`apksigner verify`: «Verifies», schema v3) con
lo stesso certificato `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43` delle consegne di prima:

| Variante | File | SHA-256 | Pacchetto, `versionCode` |
|---|---|---|---|
| debug | `app-debug-b2af9d9.apk` | `4172d5a3cd76c0f4f3cfa30e1a4a947b9b9367f08cbf6ed96d94293485851103` | `dev.pampa.pampai.debug`, 11, `1.4.0` |
| prova (R8) | `app-prova-b2af9d9.apk` | `435012b8801bb768d46f9ebb2602ad2d28cc6001b5debd69396955caea9e300e` | `dev.pampa.pampai.debug`, 11, `1.4.0-prova` |

Stessa base dati (Room v15) degli APK di `44287df`, che restano accanto: un `install -r` sopra di loro tiene i dati.

### 13.6 Punti aperti

- **Il ripiego del D-3 resta finché non arriva P-82** (R38). Allora la riga si toglie e torna `subtitle = chatSubtitle(…)`
  nella barra; il commento in `ChatRoute.kt` lo dice. Intanto **TalkBack legge due volte il titolo**: il titolo in linea della
  barra («‹titolo›», un testo dell'engine che da PampAI non si può nascondere né unire) e poi la riga, che è l'intestazione
  della pagina con la frase intera. Chi scorre per intestazioni trova la frase giusta. Il parlato vero è da sentire nel
  collaudo (B7b).
- **N-T3 non è provato sulla pagina intera** (Robolectric, sopra), ma su una lista uguale e coi pezzi veri. Sul telefono va
  guardato: la riga dell'ultima risposta lunga, con la pagina non in fondo, deve finire sopra il campo, anche con la tastiera
  aperta e con «Riduci movimento».
- **N-F: il nome vero di una foto non c'è.** Dal selettore di foto Android non lo dà. Ora l'allegato si chiama «allegato»
  invece di «234.png». Per avere il nome vero, «Foto» dovrebbe usare il selettore dei documenti (`OpenDocument`) invece del
  selettore di foto: è un cambio d'uso, e non l'ho fatto. Da decidere.
- **N-H** non è rosso in Robolectric (§ 13.3): sul telefono al 200 % va guardato.
- **Il ritorno di N-E è di un passo solo.** Dalla partenza, se si apre il suo segno del ramo (un ramo di un ramo), il ritorno
  diventa quello nuovo: non c'è una pila di ritorni. Con la pagina «Conversazioni» in mezzo il ritorno si perde, perché aprire
  una chat da lì è un'apertura come le altre. Mi pare giusto così; da guardare nel collaudo.
- **D-G1:** restano le prove A e B sul Tab (§ 12.6). Il nuovo ramo del rilievo 1 (frame col sale dopo l'apertura) sul Tab non
  dovrebbe scattare. Se scatta, nel registro c'è la riga `Log.e` «… ha frame col sale: niente TRUNCATE, copia grezza …», e
  l'avvio dopo si ferma su «rovinato» con la copia grezza.
- **Restano come prima:** la nota 4 e la nota 6 della verifica 3, i file copiati senza riga se il processo muore fra i file e
  la transazione (§ 10.10), i `POSIX Error 9` a ogni avvio (§ 12.9).

## 14. Chiusura e unione su `main` (13/12)

- **Verifiche indipendenti** (Opus `high` secondario), tutte **UNISCE**:
  - verifica 1, divisa in interfaccia e logica (`revisioni/F6b2-verifica1-*.md`);
  - verifica 2 sul giro 1;
  - verifica 3 sulla `.6b2-bis`;
  - verifica di D-G1 (`revisioni/F6b2-verifica-DG1.md`);
  - verifica 4 sul giro 3 (`revisioni/F6b2-verifica4.md`). Quest'ultima ha controllato sul `-wal` vero del Tab che `hasSaltedFrames` dà falso (101 posti di frame, nessuno col sale dell'intestazione), quindi la riprova sul Tab resta valida col codice finale.
- **Collaudi:**
  - emulatore su `10d8fb9` (`revisioni/F6b2-qa-emulatore.md`);
  - emulatore sulla `.6b2-bis` `ba20cca` (`revisioni/F6b2-bis-qa-emulatore.md`, dove è nato D-3);
  - **Tab S9 su `4681303`** (`revisioni/F6b2-qa-tabs9.md`, dove è nato **D-G1**);
  - **riprova di D-G1 sul Tab su `44287df`**, A e B **PASS** (`revisioni/F6b2-qa-tabs9-DG1.md`);
  - **collaudo lampo finale sull'emulatore su `b2af9d9`**, 8 punti su 8 **PASS** (`revisioni/F6b2-qa-finale.md`), comprese la migrazione, il caso B coi file del Tab e la variante con la lingua che fa scattare il `TRUNCATE`.
- **Suite finale** su `b2af9d9`: **1.870 prove, 0 fallite** (1.132 + 604 + 134); `assembleDebug`, `assembleProva`, `lintVitalProva` e la guardia del dex verdi. Room **v15**.
- **Note che restano** (nessuna blocca):
  - **TalkBack**:
    - fino a P-82 il titolo della pagina si legge due volte; si evita togliendo il titolo dalla frase letta della riga (verifica 4, nota 5);
    - la riga non ha un'etichetta sua e manca `onClickLabel` (collaudo finale, N-1);
    - con la partenza cancellata la riga non lo dice;
    - N-T2: con una risposta molto lunga l'albero accessibile non riporta il campo né «Zitta».

    Tutto da sentire con TalkBack vero, nella `.6b3`.
  - **Grafica:**
    - con la riga «Continuata da» su due righe il segno del ramo resta staccato (N-2);
    - «Copia tutto» su due righe non ha margine nella capsula (N-3);
    - N-T4 e N-T5 del collaudo sul Tab;
    - N-G: il banco finto non ha modelli che leggono le immagini, quindi un allegato immagine non si prova col copione.
  - **N-F:** il selettore delle foto non dà il nome vero. L'allegato si chiama «allegato». Proposta per dopo: «Foto», «Foto 2»… o la data dello scatto (`DATE_TAKEN`).
  - **D-G1, frame col sale** (ipotetico): l'avvio si ferma e «Riprova» non basta; l'uscita è «Ricomincia», con l'archivio intero da parte e la copia grezza (verifica 4, nota 2). Resta aperto anche il § 12.9: se il `-wal` lo lascia la chiusura o lo rifà l'apertura del SQLite di Samsung.
  - Le note 4 e 6 della verifica 3, i file senza riga del § 10.10 e il ritorno di N-E che si perde con la morte del processo.
- **Richieste all'engine nate qui:**
  - P-81, il gonfiore dell'ancora: dopo la R38;
  - P-82, il sottotitolo col titolo in linea: R38, gruppo 4, pacchetto 15.
