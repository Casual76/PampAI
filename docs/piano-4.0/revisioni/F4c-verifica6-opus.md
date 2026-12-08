# F12.pampai.4c — Verifica 6 (Critico indipendente n. 2, Opus) — Giro 7

- **HEAD verificato:** `efe6a09eb61ce4bec4d4f738ffd79b2f84c909c0` (`efe6a09`), ramo `f12/4c-tastiera-dettatura`
- **Micro-delta:** `fcc1749..efe6a09`, 3 file (`AssistExecutor.kt`, `AssistTextChatEndToEndTest.kt`, `F4c-report.md`), +140/−42
- **Engine:** `engine/` = `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (R35), invariato
- **Gradle: NV · Dispositivo: NV.** Ho letto il sorgente e verificato l'integrità con Git. Ho controllato le sostituzioni con una copia fedele di `scrubFieldEcho` in Node, isolata nella scratchpad (fuori dal repo), su 18 casi. L'esito della suite su `efe6a09` (in corso in parallelo) e i tempi su ART restano NV.

## Verdetto: **`SI UNISCE`**

`R6-01` è chiuso. Anche `N6-1`, il rilievo Medio di Sol sul costo e `G2-01` sui separatori misti sono chiusi. Le parole comuni della risposta di Aria tornano intatte (D-05). I prefissi e le sottosequenze miste vengono redatti prima di Room e del WAL. Il campo non viene più enumerato a coppie. Restano quattro note **non bloccanti** (N7-1…N7-4). Sono casi costruiti, non un percorso d'uso realistico. Le propongo come rinforzo in un passaggio successivo, non come condizione per unire.

## 1. Chiusura di `R6-01` (D-05)

- [`isEligibleFieldToken`](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:707) accetta solo:
  - token con almeno una cifra e lunghi almeno 4 caratteri;
  - token con `-` o `_` lunghi almeno 6 caratteri.
  
  Il ramo `|| token.length >= FIELD_LINE_MIN_CHARS` non esiste più, quindi una parola comune non è mai idonea.
- Il filtro sulle righe ([riga 665](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:665)) prende solo righe del campo di almeno 8 caratteri che compaiono **intere** nella risposta. Le singole parole in comune restano fuori.
- **Il mio controesempio del giro 6 (riprodotto):**

  | Campo | Domanda | Risposta di Aria | Salvato |
  |---|---|---|---|
  | `Buongiorno Marco, ti confermo la prenotazione per giovedì.` | `Rispondi in modo cortese` | `Grazie Marco, ho ricevuto la conferma della prenotazione per giovedì.` | **identica**, nessun segnaposto |
  | `ALFA-8927-ZETA prenotazione` | `Rispondi alla domanda` | `Ho letto ALFA-8927, la prenotazione è confermata.` | `Ho letto [testo del campo non salvato], la prenotazione è confermata.` |

  Anche un campo con più righe e parole lunghe (`appuntamento`, `documentazione`) lascia intatta una risposta che le riusa in un ordine diverso.
- **Asserzione D-05 nel test:** [`AssistTextChatEndToEndTest.kt:531`](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:531) controlla proprio `ALFA-8927-ZETA prenotazione`: `ALFA-8927` deve mancare e `la prenotazione è confermata.` deve restare. Il test discrimina: col ramo `>= 8` di `74b7a88`, `prenotazione` (12 lettere, presente nel campo e assente dalla domanda) sarebbe stato redatto e l'asserzione fallirebbe. Il passo 5 lo ripete sul percorso reale `assist_ask` → `saveTextTurn` → `appendTurn` (`turn4.answer` e `lastAnswer`).

**`R6-01`: chiuso.**

## 2. Chiusura di `N6-1`, del Medio di Sol e di `G2-01` sui separatori misti

### Come funziona ora

- [Riga 673](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:673): si scorrono i token della **risposta** (`FIELD_TOKEN_REGEX.findAll(out)`), non quelli del campo. Per ognuno si controlla:
  1. il token intero: se è idoneo e compare nel campo su un confine di segmento ([`occursAtSegmentBoundary`](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:712): a sinistra e a destra non ci sono lettere o cifre, quindi valgono come confine anche `-`, `_` e lo spazio), viene redatto;
  2. altrimenti, solo se il token ha da 1 a 12 separatori ([riga 683](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:683)), i suoi sottointervalli **ritagliati dal token originale**, con i separatori com'erano, fino a 512 prove in tutta la risposta.
- [`replaceFieldFragment`](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:726) sotto gli 8 caratteri usa `(?<![\p{L}\p{N}])…(?![\p{L}\p{N}])`. Ora tratta `_` come `-`. Prima l'`_` contava come lettera, quindi `12_CD` dentro `AB-12_CD` non si poteva sostituire.

### Casi riprodotti

| Campo | Risposta | Esito |
|---|---|---|
| `AB-12_CD-EF prenotazione` | `Ho letto AB-12_CD e 12_CD-EF, la prenotazione è confermata e rispondo alla domanda.` | entrambi redatti, la frase con `prenotazione` resta intatta |
| `AB-12_CD-EF` | `Ho letto AB-12_CD e rispondo alla domanda.` (caso di Sol) | redatto |
| `ALFA-8927-ZETA` | `Ho letto ALFA-8927 e rispondo alla domanda.` (giro 5) | redatto |
| `ALFA-8927-ZETA nota` | `Ho letto ALFA-8927-XYZ oggi.` | `ALFA-8927` redatto tramite sottointervallo, resta `-XYZ` |
| `ALFA-8927-ZETA nota` | domanda `Cosa vuol dire ALFA-8927?` | non redatto, perché è già salvato in chiaro nella domanda (come prima) |

### Costo

- Il doppio ciclo O(p²) sul campo non c'è più.
- Con un campo di 5.000 segmenti:
  - risposta breve: 0 ms nella copia;
  - risposta che ne riecheggia 3.000 caratteri: tutto redatto, 0 ms. Il token intero è una sottostringa del campo su confine e viene catturato dalla prova esatta, che non ha tetti.
- Il test a [riga 533](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:533) copre il caso della risposta breve.

### ReDoS

- `FIELD_TOKEN_REGEX` non è cambiata. È lineare, come avevo verificato al giro 6: 50.000 trattini richiedono 1 ms nella copia.
- I frammenti entrano nel motore regex solo dopo `Regex.escape` e con lookaround a larghezza fissa.
- `occursAtSegmentBoundary` usa `indexOf`, non regex.

### Falsi positivi D-05

Non ce ne sono di nuovi fra le **parole comuni**. Le uniche parole redatte sono i composti con trattino di almeno 6 caratteri presenti nel campo, come `e-mail`. Lo erano già su `74b7a88` (vedi N7-4).

**`N6-1`, Medio di Sol e `G2-01` misto: chiusi.**

## 3. Note non bloccanti

### N7-1 · Basso · Due fughe costruite rispetto a `74b7a88`

`74b7a88` sostituiva alla lettera i frammenti del campo **dovunque** nella risposta. Il nuovo codice parte dai token della risposta, quindi perde due casi che prima catturava:

- **Identificativo di almeno 13 segmenti, allungato dal modello.** Campo `Codice s0-s1-…-s12 grazie`, risposta `Ecco s0-s1-…-s12-extra fine`. Il token della risposta ha 13 separatori, oltre il tetto di 12, quindi la prova sui sottointervalli si salta. Il token non compare nel campo, e la riga intera non è nella risposta. L'identificativo del campo resta per intero.
- **Separatore tolto dal modello.** Campo `ALFA-8927-ZETA`, risposta `ALFA-8927ZETA`: `ALFA-8927` non chiude su un confine dentro il token della risposta, quindi non viene redatto.

In entrambi i casi il modello deve **modificare** l'identificativo (allungarlo o togliergli un separatore), non solo citarlo o troncarlo. Un troncamento dello stream produce un prefisso, che la prova esatta cattura senza tetto. Su esiti diversi da `done` la risposta viene comunque azzerata. Per questo non blocco.

**Rinforzo proposto:**

- oltre il tetto dei separatori, provare solo i prefissi e i suffissi del token (O(p) prove);
- in più, un ultimo passaggio letterale sui soli **token** idonei del campo (non sulle coppie), con un tetto sul loro numero.

### N7-2 · Basso · Il costo non è lineare nel caso peggiore

Ogni prova costa `occursAtSegmentBoundary`, cioè O(|campo|·|candidato|) nel caso peggiore (`indexOf` ingenuo, ripetuto finché trova un'occorrenza su confine), fino a circa 1 + 512 prove per risposta.

Caso patologico costruito:

- campo di 23.000 cifre `1`;
- risposta con un solo token di 13 corse di circa 600 cifre separate da `-` (7.890 caratteri).

Nella copia su V8 richiede **510 ms**. Su ART è probabilmente più lento (NV). Il calcolo è limitato e non si blocca, ma gira sotto `chatQueue` in `NonCancellable`.

Il § 13 del report dice «tempo lineare sull'output»: vale per il caso dei 5.000 segmenti, non in generale. Per rinforzarlo, si può saltare la prova sui sottointervalli per i token oltre una certa lunghezza (per esempio 256 caratteri), oppure controllare le occorrenze solo dove nel campo c'è un confine.

### N7-3 · Informativa · Più numeri redatti

Un numero di almeno 4 cifre che nel campo compare dentro un composto con `-` o `_` ora viene redatto anche da solo. Per esempio, campo `scadenza 2026-12-08`, risposta `Nel 2026 faremo meglio.` → `Nel [testo del campo non salvato] …`. Su `74b7a88` restava. È la stessa famiglia di `N6-3`, che avevo già accettato: non sono parole comuni. La segnalo solo se dopo il rilascio arrivano lamentele su D-05.

### N7-4 · Informativa, già presente su `74b7a88` · Composti comuni con trattino

`e-mail`, `check-in`, `know-how` e simili, se presenti nel campo e nella risposta, vengono redatti: `Grazie per la tua [testo del campo non salvato] di oggi.`. Il costo è accettato per non perdere identificativi come `PROGETTO-AURORA` (composti senza cifre).

## 4. Integrità e assenza di regressioni

- **Diff:** `git diff --stat fcc1749..efe6a09` tocca solo i 3 file attesi. `fcc1749` rispetto a `74b7a88` aggiunge solo i due verbali del giro 6.
- **Engine:** `git ls-tree HEAD engine` restituisce `160000 commit 5616b73c29e1872aaee6a30436ce9ab4d1bf52db`.
- **File protetti:** il diff rispetto a `d39cfd9` è vuoto su `engine/`, `engine.properties`, `docs/piano-4.0/piano.md` e `docs/piano-4.0/brief-comune.md`. Fra gli schemi Room c'è solo l'aggiunta `12.json` (già nota), nessuna modifica a 7–11.
- **`AssistChatStore`, `appendTurn(..., clearAnswerOnTimeout)` e `saveTextTurn`:** fuori dal delta, quindi intatti. [Riga 599](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:599) passa ancora `question`, e `clearAnswerOnTimeout = hasField` non è cambiato.
- **Test:**
  - nessun `@Test` aggiunto né rimosso nel micro-delta;
  - il passo 5 ora attraversa davvero il protocollo 5 col campo, come chiedeva Sol;
  - gli ordini (a)/(b) e la scansione binaria di DB, WAL e SHM ([riga 601](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:601)) includono `AB-12_CD-EF`, `AB-12_CD` e `12_CD-EF`;
  - i conteggi `questions` (4 dopo il passo 5, poi 5 e 7 nelle chiamate dirette allo store) sono coerenti con i passi precedenti.
- **`git diff --check fcc1749..efe6a09`:** pulito.
- **Segreti e SEC-35:** nel delta non ci sono righe aggiunte con `sk-`, `AIza`, `api_key`, `secret`, `password` o `token = "`, né nuove chiamate di log. Non ho letto `local.properties`.

## Riepilogo

| Punto | Esito |
|---|---|
| `R6-01`: parole comuni ≥ 8 lettere preservate (D-05) | **Chiuso** (controesempio e asserzione discriminante) |
| `N6-1` / Medio Sol: niente O(p²) sul campo | **Chiuso** (5.000 segmenti: istantaneo) |
| `G2-01` misto: `AB-12_CD` / `12_CD-EF` da `AB-12_CD-EF` | **Chiuso** (anche sul percorso reale `assist_ask` → Room WAL) |
| `ALFA-8927` (giro 5) | Ancora chiuso |
| ReDoS | Nessun rischio |
| Nuovi falsi positivi D-05 su parole comuni | Nessuno |
| Engine, file protetti, `AssistChatStore`, `clearAnswerOnTimeout`, segreti | Integri |
| Note | N7-1 (2 fughe costruite), N7-2 (costo patologico limitato), N7-3/N7-4 informative |
| Gradle / dispositivo | **NV / NV** |

**Verdetto: `SI UNISCE`** su `efe6a09`, a condizione che la suite completa in corso sui 3 moduli con `--rerun` risulti verde. N7-1 e N7-2 vanno annotate come rinforzo per un blocco successivo.
