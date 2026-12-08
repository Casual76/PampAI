# F12.pampai.4c · Verifica giro 9 · Critico indipendente n. 2 (Opus)

- **Ramo:** `f12/4c-tastiera-dettatura`
- **HEAD verificato:** `59d683ce3ba88f916f2649d14baced66a7f9664c` (`59d683c`)
- **Micro-delta:** `git diff e44657a..59d683c`, un solo commit (`59d683c fix(f12.4c): parita Unicode p{N}, separatori consecutivi e zero substring quadratiche in scrubFieldEcho`)
- **Base del giudizio:** il mio verbale [F4c-verifica7-opus.md](F4c-verifica7-opus.md) (`SI UNISCE` su `e160a08`, note `N8-1`…`N8-4`) e [F4c-verifica7-sol.md](F4c-verifica7-sol.md) (`AB²-CD`, `XXX--AXQRZ--YYY`, `substring` quadratiche)
- **Gradle NV · dispositivo NV.** Non ho eseguito Gradle né aperto dispositivi o emulatori. La suite completa dei 3 moduli con `--rerun` su `59d683c` gira in parallelo. Non ho letto `local.properties` né segreti. Ho modificato solo questo verbale.

## Esito in breve

Il delta chiude le due regressioni di Sol (`AB²-CD` e `XXX--AXQRZ--YYY`) e le mie note `N8-1`, `N8-3` e `N8-4`. Ho seguito a mano il nuovo codice: tokenizzazione Unicode, rifilatura di un solo separatore per lato, somme prefisse e potatura degli intervalli annidati. Non perde nessun intervallo che `e160a08` redigeva. D-05 regge. Il diff tocca solo i 3 file attesi. Restano tre note **informative**, nessuna bloccante.

## 1. `scrubFieldEcho` su `59d683c`

### 1.1 Numeri Unicode (`AB²-CD`, mia `N8-4`)

[`isUnicodeLetterOrNumber` / `isUnicodeNumber`](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:804):

- `Character.isLetter(cp)` copre `Lu`, `Ll`, `Lt`, `Lm`, `Lo`. `isUnicodeNumber` copre `Nd`, `Nl` (`Ⅻ`) e `No` (`²`, `½`) con `Character.getType(int)`, quindi vale anche fuori dal piano base. È esattamente `[\p{L}\p{N}]`, la grammatica dichiarata nel § 14.
- È un sovrainsieme del vecchio `Character.isLetterOrDigit`, quindi nessun atomo prima riconosciuto si perde.
- La presenza di numeri ora si calcola **per atomo** (`FieldAtom.hasNumber`) sullo stesso punto di codice del tokenizer. Sparisce la differenza fra `Character.isDigit(int)` e `Char.isDigit` che avevo segnalato in `N8-4`.
- I surrogati isolati hanno tipo `SURROGATE`, quindi restano fuori dalle sequenze come prima. Gli indici restano in unità UTF-16.

Controprova: campo `Nota AB²-CD e PRE--AXQRZ--POST interna`, risposta `Ecco AB²-CD …`. Gli atomi sono `AB²` (con numero), `-`, `CD`. Su `CD` la corrispondenza è lunga 3 atomi. L'intervallo `AB²-CD` ha 6 caratteri, un numero e un separatore, quindi viene redatto. **Chiuso.**

### 1.2 Al più un separatore esterno per lato (`XXX--AXQRZ--YYY`)

[Righe 716–732](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:716). Ora il candidato si valuta su **ogni** atomo con `matched > 0`, anche su un separatore. Si toglie al più un separatore all'inizio e uno alla fine. Poi si richiede almeno un atomo parola (`hasWord`).

| Caso | Esito a mano |
|---|---|
| Campo `PRE--AXQRZ--POST`, risposta `XXX--AXQRZ--YYY` | Nell'automa entrano `- - AXQRZ - -` (`PRE` e `POST` non sono condivisi). Su `AXQRZ` l'intervallo è `-AXQRZ` (6 caratteri, separatore: idoneo). Sul secondo `-` finale diventa `-AXQRZ-` e sostituisce il precedente. Risultato `XXX-[testo del campo non salvato]-YYY`. **Chiuso.** |
| `prefisso-AB-12_CD` con campo `AB-12_CD-EF` | `-AB` non è nel testo dell'automa, quindi la corrispondenza parte da `AB`. Redatto `AB-12_CD`, resta `prefisso-`. **Regge.** |
| `s0-…-s12-extra` con campo `Codice s0-…-s12 grazie` | Su `s12` la corrispondenza ha 25 atomi. Sul `-` seguente `s12-` non esiste nel campo, quindi si riparte da `-` solo: rifilato, nessuna parola, scartato. Resta `-extra!`. **Regge.** |
| `_prenotazione_` in campo e risposta | Rifilati i due `_`, resta `prenotazione`: niente numeri né separatori, non idoneo. **D-05 regge.** |
| `---` in campo e risposta | Rifilato diventa `-`, nessun atomo parola: scartato. Se nessuna parola è condivisa si esce ancora prima (`hasSharedWord`). **Regge.** |
| `AB-12x`, `xAB-12` | `12x` e `xAB` non sono atomi del campo. `AB`, `12` e `-AB`/`AB-` sono troppo corti. **Intatti.** |
| `prenotazione` nuda | Sequenza senza numeri né separatori: fuori da `outRuns`. **D-05 regge.** |

**Nessuna perdita rispetto a `e160a08`.** A parità di fine, il vecchio intervallo toglieva tutti i separatori iniziali. Il nuovo ne toglie al massimo uno, quindi contiene il vecchio. L'idoneità è monotona (numero e lunghezza ≥ 4, oppure separatore e lunghezza ≥ 6), quindi tutto ciò che `e160a08` redigeva resta redatto. Per lo stesso motivo, con la stessa fine `k`, il tratto rifilato più lungo contiene quello di ogni corrispondenza più corta. Basta valutare la corrispondenza più lunga per posizione, come prima.

### 1.3 Somme prefisse e potatura (`N8-3`)

[Righe 699–750](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:699):

- `wordPrefix`, `numPrefix` e `sepPrefix` sono lunghe `runSize + 1` e si leggono con `[endIdx + 1] - [startIdx]`. Indici corretti dopo la rifilatura (`startIdx <= endIdx` garantito dal `continue` prima). Lunghezza in caratteri `run[endIdx].end - run[startIdx].start`. Idoneità in O(1), nessuna `substring` nel ciclo.
- **Invariante `newEnd >= prevEnd`:** `endIdx` vale `k` o `k - 1`, e quello del passo precedente è al massimo `k - 1`. Quindi le fini non calano.
- **Anche gli inizi non calano:** nell'automa `matched(k) ≤ matched(k-1) + 1`, quindi l'inizio grezzo non arretra. La rifilatura lo sposta avanti di al più un atomo e solo se l'atomo è un separatore. Ne segue che l'inizio rifilato non arretra.
- Con inizi e fini non decrescenti, il nuovo intervallo è annidato nell'ultimo solo se ha la stessa fine (scartato), e contiene l'ultimo solo se ha lo stesso inizio (l'ultimo viene tolto). Il `while` toglie al più un elemento. `rawSpans` resta una catena con inizi e fini strettamente crescenti, senza annidamenti.
- **La potatura non cambia l'esito:** se `S2 ⊇ S1` e la domanda contiene `S2`, contiene anche `S1`. Se `S2` va redatto, copre già `S1`. Gli intervalli che si sovrappongono solo in parte restano tutti e due, e si controllano uno per uno come prima.
- La prova sulla domanda fa `substring` solo se l'intervallo non è più lungo della domanda. È corretta: una stringa più lunga della domanda non può esserci dentro.

Controprova sull'eco da 5.000 segmenti (`Ecco b-a-…-a.`, campo `Nota b-a-…-a fine`): il campo intero e la riga non sono nella risposta, quindi si arriva all'automa. L'inizio resta 0, la fine cresce: un solo intervallo massimale da 9.999 caratteri, saltato nella prova sulla domanda (21 caratteri). Una sola scrittura con `replaceSpans`. Lineare. **`N8-3` chiusa** per la parte che riguardava i candidati. Il secondo punto della mia nota (righe sostituite con `String.replace` una per volta, r. 670) non è stato toccato. Era già fuori dal minimo richiesto.

## 2. Test e report

### 2.1 `AssistTextChatEndToEndTest.fieldD24SentOnceNeverStored`

- **`N8-1` chiusa.** Il campo ora è `Codice $thirteenSegCode grazie` ([riga 551](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:551)). La sostituzione letterale del campo intero e quella per riga non scattano più, quindi la prova passa solo dall'automa e distingue davvero. Resta l'asserzione su `-extra!`.
- **Prova diretta `AB²-CD` e `XXX--AXQRZ--YYY`** ([righe 557–567](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:557)): `assertEquals` sull'intera stringa attesa, con `XXX-[testo del campo non salvato]-YYY`. Coincide con il mio calcolo a mano.
- **Percorso reale Room + WAL (passo 5).** Il campo ora porta anche `Q7_M8-R9-W0`, `Nota AB²-CD` e `PRE--AXQRZ--POST`. La risposta contiene `x1-…-x13-Q7_M8-R9-y1`, `AB²-CD`, `XXX--AXQRZ--YYY`, le 15 esche e `x1-ALFA-8927-z1`. Ho seguito a mano ogni bersaglio:
  - `Q7_M8-R9` compare solo dentro un token più lungo del campo e non altrove nella risposta. Lo redige l'automa (8 caratteri con numero), non la sostituzione letterale. Restano `x1-…-x13-` e `-y1`;
  - `x1-ALFA-8927-z1` ha meno di 12 separatori e segue le esche: isola il vecchio tetto di sonde, come chiedeva Sol;
  - le asserzioni controllano 9 frammenti su `lastAnswer` e `turn.answer`, più `XXX-[testo del campo non salvato]-YYY` e la frase con `AB-12x`/`xAB-12`/`prenotazione`.
- **Scansione binaria (passo 7):** `allSentinels` sale a 11 voci, con `Q7_M8-R9`, `AB²-CD`, `-AXQRZ-` e `AXQRZ`, in UTF-8 e UTF-16LE su DB, WAL (presenza asserita) e SHM.
- **Eco da 5.000 segmenti:** aggiunta l'asserzione `Ecco [testo del campo non salvato].` accanto a quella sulla risposta breve. Il campo è avvolto in `Nota … fine`, quindi la prova passa dall'automa.
- Nessun `@Test` aggiunto o tolto.

### 2.2 `F4c-report.md`

Il § 15 descrive i quattro interventi in modo fedele al codice: categorie `Nd`/`Nl`/`No`, un solo separatore per lato con `hasWord`, somme prefisse, potatura e salto della `substring` più lunga della domanda, prove rafforzate con 11 sentinelle. Riprende anche la mia precisazione di `N8-4`: `N7-2` riguardava `occursAtSegmentBoundary`, ora rimosso. La grammatica `[\p{L}\p{N}_-]+` del § 14 ora coincide con il codice. **`N8-4` chiusa.** In coda al § 14 c'è anche il conteggio della suite su `e160a08` (1.155/1.155). Non l'ho verificato (Gradle NV).

## 3. Integrità

- **Diff:** `git diff --stat e44657a..59d683c` tocca solo `AssistExecutor.kt`, `AssistTextChatEndToEndTest.kt` e `docs/piano-4.0/F4c-report.md` (+124/−40). Un solo commit.
- **Engine:** `git ls-tree HEAD engine` → `160000 commit 5616b73c29e1872aaee6a30436ce9ab4d1bf52db`.
- **File protetti:** `git diff --stat d39cfd9..59d683c` vuoto su `engine`, `engine.properties`, `docs/piano-4.0/piano.md` e `docs/piano-4.0/brief-comune.md`.
- **Codice rimosso:** `isEligibleFieldToken`, `hasDigit` e `isLetterOrDigit` non hanno più riferimenti in `AssistExecutor.kt`. La chiamata a `scrubFieldEcho` in `saveTextTurn` ([riga 599](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:599)) è invariata.
- **`git diff --check e44657a..59d683c`:** pulito.
- **Segreti e SEC-35:** nelle righe aggiunte non ci sono `sk-`, `AIza`, `api_key`, `secret`, `password`, `token = "`, `Log.` o `println`. Nessun nuovo log.

## 4. Note informative (non bloccanti)

### N9-1 · Separatori doppi intorno a una parola comune

Con `__prenotazione__` (grassetto Markdown con `_`) sia nel campo sia nella risposta, si toglie un solo `_` per lato. Resta `_prenotazione_`, idoneo per separatore e lunghezza: viene redatto. Vale anche per `x--parola`. È il prezzo voluto per `-AXQRZ-` ed era già così prima di `e160a08`. Serve il doppio separatore in entrambi i testi, e i modelli usano quasi sempre `**`. Va nella direzione della privacy. Lo segnalo solo perché tocca D-05 in un caso limite.

### N9-2 · L'esenzione della domanda si restringe sui separatori doppi

Ora l'intervallo può portare un separatore in più. Esempio: domanda `Che cos'è AB-12?`, campo `X--AB-12`, risposta `Y--AB-12`. Su `e160a08` `AB-12` era nella domanda e restava. Ora `-AB-12` non c'è e viene redatto. È un caso raro, va nella direzione della privacy e non tocca D-05.

### N9-3 · Costo residuo legato alla lunghezza della domanda

La prova sulla domanda costa `O(|domanda|)` per ogni intervallo massimale, con `substring` di al più `|domanda|` caratteri. Su una risposta periodica che ripete più volte un campo periodico (`b-a-b-a…` più lungo del campo) gli intervalli massimali si sovrappongono in parte e sono circa uno per atomo. Con una domanda lunga il costo diventa `O(|risposta| · |domanda|)`. Era già così su `e160a08` (lì per ogni parola con corrispondenza), quindi non è una regressione. Con domande brevi, il caso normale, il salto sulla lunghezza lo annulla. «Zero `substring` quadratiche» nel § 15 è vero per i candidati, non in assoluto per la prova sulla domanda.

## Riepilogo

| Punto | Esito |
|---|---|
| `AB²-CD` (Sol, giro 8) | **Chiuso** (`Nd`/`Nl`/`No`, prova diretta + Room/WAL) |
| `XXX--AXQRZ--YYY` (Sol, giro 8) | **Chiuso** (un separatore per lato, `-AXQRZ-` redatto, confini esterni intatti) |
| Tenuta su `prefisso-AB-12_CD`, `s0-…-s12-extra`, `_prenotazione_`, `---`, `AB-12x`/`xAB-12` | **Regge** |
| D-05 / `R6-01` | **Regge** (caso limite `__parola__` in N9-1) |
| Nessuna perdita rispetto a `e160a08` | **Confermato** (intervallo nuovo ⊇ vecchio, idoneità monotona) |
| `N8-1` (prova a 13 segmenti) | **Chiusa** |
| `N8-3` (`substring` quadratiche sui candidati) | **Chiusa** (somme prefisse, potatura, invarianti verificati); residuo N9-3 |
| `N8-4` (grammatica e report) | **Chiusa** |
| `N8-2` (separatore tolto, `ALFA-8927ZETA`) | Aperta, non chiesta, non bloccante |
| Diff a 3 file, engine `5616b73c`, file protetti, segreti e SEC-35 | **Integri** |
| Gradle / dispositivo | **NV / NV** |

**Verdetto: `SI UNISCE`** su `59d683c`, a condizione che la suite completa in corso sui 3 moduli con `--rerun` risulti verde. Le note N9-1…N9-3 sono informative e non sono condizioni per unire.
