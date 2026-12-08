# F12.pampai.4c · Verifica giro 8 · Critico indipendente n. 2 (Opus)

- **Ramo:** `f12/4c-tastiera-dettatura`
- **HEAD verificato:** `e160a08b55b19231788c8f69b54803c2d619cc47` (`e160a08`)
- **Micro-delta:** `git diff 21b6989..e160a08`, un solo commit (`e160a08 fix(f12.4c): scrubFieldEcho con AtomSam senza tetti e sostituzione single-pass`)
- **Base del giudizio:** il mio verbale precedente [F4c-verifica6-opus.md](F4c-verifica6-opus.md) (`SI UNISCE` su `efe6a09`, note `N7-1` e `N7-2`) e [F4c-verifica6-sol.md](F4c-verifica6-sol.md) (togliere i tetti di 12 separatori e 512 sonde)
- **Gradle NV · dispositivo NV.** Non ho eseguito Gradle né aperto dispositivi. La suite completa dei 3 moduli con `--rerun` su `e160a08` gira in parallelo. Non ho letto `local.properties` né segreti.

## Esito in breve

Il nuovo `scrubFieldEcho` è corretto. Ho seguito a mano l'automa dei suffissi su atomi (`AtomSam`), la divisione in sequenze (`tokenizeFieldRuns`), il filtro sugli atomi condivisi con la sentinella `\u0000` e la sostituzione in un solo passaggio (`replaceSpans`). I tetti di 12 separatori e 512 sonde non ci sono più, quindi il punto `G2-01` di Sol è chiuso alla radice. Il caso 1 della mia `N7-1` e la mia `N7-2` sono chiusi. `R6-01` (D-05, `prenotazione` intatta) regge. L'attesa sulla ricevuta della dettatura è corretta rispetto a `AiAssistHost.finish`. Il diff tocca solo i 4 file attesi. Restano quattro note **non bloccanti** (N8-1…N8-4).

## 1. `scrubFieldEcho` con `AtomSam` e `replaceSpans`

### 1.1 Divisione in sequenze e atomi

[`tokenizeFieldRuns`](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:724):

- una sequenza è un tratto massimo di lettere, cifre, `-` e `_`, letto per punto di codice (`Character.codePointAt`, avanzamento con `charCount`);
- dentro la sequenza, ogni `-` o `_` è un atomo separatore, e ogni tratto massimo di lettere e cifre è un atomo parola;
- gli indici `start`/`end` sono in unità UTF-16, coerenti con `substring` e `StringBuilder.append(text, a, b)`. Un surrogato isolato non è lettera né cifra e viene saltato di 1. Nessun indice fuori posto.

Sulla risposta si tengono solo le sequenze con almeno una cifra o un separatore (`onlyEligibleRuns = true`). Una parola nuda come `prenotazione` non entra mai nella ricerca. Sul campo si tengono tutte le sequenze. Le due stringhe passano per la **stessa** funzione, quindi gli atomi sono confrontati in modo coerente.

### 1.2 Costruzione dell'automa sui soli atomi condivisi

[Righe 671–697](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:671):

- `outAtoms` raccoglie i testi degli atomi delle sequenze idonee della risposta;
- si scorre il campo. Un atomo presente in `outAtoms` entra nell'automa. Un atomo assente, o la fine di una sequenza, chiede una pausa (`needBreak`). La pausa entra come `SAM_BREAK_ATOM = "\u0000"` solo prima del successivo atomo condiviso;
- `\u0000` non è mai un atomo della risposta (non è lettera, cifra né separatore), quindi la ricerca non attraversa mai una pausa. Una corrispondenza è sempre un tratto **contiguo** di atomi di **una sola** sequenza del campo;
- togliere gli atomi assenti da `outAtoms` non perde corrispondenze: qualunque tratto comune è fatto solo di atomi presenti nella risposta;
- se nessun atomo parola è condiviso (`hasSharedWord == false`), si esce subito. Con il campo da 5.000 segmenti e la risposta «Va bene, procedi pure.», `outRuns` è vuoto e l'automa non viene neppure costruito.

[`AtomSam.extend`](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:795) è l'automa dei suffissi standard: `link[0] = -1`, risalita dei collegamenti, clone con copia delle transizioni, `len[p] + 1` e reindirizzamento delle transizioni verso il clone. L'ho confrontato riga per riga con la costruzione classica: nessuna differenza.

### 1.3 Ricerca nella risposta

[`step`](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:833) restituisce, per ogni posizione, la corrispondenza più lunga che finisce lì. Se manca la transizione risale i collegamenti con `l = len[v]`. Alla radice senza transizione torna a `(0, 0)`. È la ricerca classica.

Per ogni atomo **parola** con `matched > 0` ([righe 703–715](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:703)):

- i separatori iniziali vengono tolti, quindi il candidato comincia e finisce con una parola;
- sul campo l'occorrenza è allineata agli atomi. Un atomo parola è massimo, quindi ai lati c'è sempre un carattere che non è lettera né cifra. È lo stesso criterio di confine del vecchio `occursAtSegmentBoundary`;
- basta registrare la corrispondenza più lunga per posizione. Ogni tratto comune più corto che finisce nello stesso punto ci sta dentro;
- l'idoneità è monotona: se un tratto interno è idoneo (cifra e ≥ 4, oppure `-`/`_` e ≥ 6), lo è anche quello più lungo che lo contiene. Quindi non si perde nessun tratto idoneo;
- l'esenzione della domanda è coerente: se la domanda contiene il tratto più lungo, contiene anche ogni suo pezzo. Il vecchio codice dava lo stesso esito (`return@forEach` sul token intero).

### 1.4 Sostituzione in un solo passaggio

[`replaceSpans`](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:771) ordina gli intervalli, codificati come `(inizio shl 32) | fine` con valori non negativi, quindi per inizio e poi per fine. Fonde quelli sovrapposti e scrive tutto in un solo `StringBuilder`. Due intervalli non possono toccarsi senza sovrapporsi: due parole massime sono sempre separate da almeno un carattere. Quindi la fusione su `s <= curEnd` non unisce per errore due eco distinte. La lista non è mai vuota quando arriva qui (controllo `spans.isEmpty()` prima).

### 1.5 Controprove a mano

| Caso | Esito |
|---|---|
| **N7-1 caso 1**: campo `Codice s0-…-s12 grazie`, risposta `Ecco s0-…-s12-extra fine` | Su `s12` la corrispondenza è lunga 25 atomi: `s0-…-s12` viene redatto, `-extra` resta. **Chiuso.** |
| Passo 5 reale: `x1-…-x13-AB-12_CD-y1` (15 separatori), campo `AB-12_CD-EF ALFA-8927-ZETA prenotazione` | `x1…x13` non stanno nel campo. Su `CD` il candidato, tolto il `-` iniziale, è `AB-12_CD` e viene redatto. `-y1` resta. |
| 15 esche `d{i}s1-…-d{i}s11` prima di `x1-…-x13-ALFA-8927-z1` | Le esche non hanno atomi parola nel campo e non consumano niente. `-ALFA` non è nel testo dell'automa (prima di `ALFA` c'è `\u0000`), quindi si riparte da `ALFA` e si redige `ALFA-8927`. Sul vecchio codice le esche (15 × 65 sottointervalli) esaurivano le 512 sonde: la prova distingue davvero. |
| `AB-12x`, `xAB-12` | `12x` e `xAB` non sono atomi del campo. Gli unici candidati sono `AB` e `12`, troppo corti. Restano intatti. |
| `prenotazione` nel campo e nella risposta | Sequenza senza cifre né separatori: fuori da `outRuns`. Intatta (**R6-01 / D-05 regge**). |
| `prenotazione-2024` nella risposta, `prenotazione` nel campo | Candidato `prenotazione`: niente cifre né separatori, quindi non idoneo. Intatto. |
| **N7-2**: campo `1000-1001-…-5599` (~23.000 caratteri), risposta `n=1000 … n=2579` | `n` e i numeri sono sequenze diverse (`=` e spazio spezzano). `-` non è in `outAtoms`, quindi l'automa ha 1.580 atomi isolati da pause. 1.580 intervalli, una sola scrittura. **Chiuso.** |
| Il mio caso patologico di N7-2 (campo di 23.000 `1`, risposta a corse da 600 cifre) | Un solo atomo da 23.000 caratteri contro atomi da 600: nessuna transizione, costo lineare. `occursAtSegmentBoundary` non esiste più. |

Il costo dell'automa è lineare nel numero di atomi condivisi. Il campo è limitato dall'engine sotto i 24.000 caratteri (`AiAssistLimits.maxInputChars`, [AiAssistModel.kt:154](../../../engine/engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/AiAssistModel.kt:154)), quindi al massimo circa 48.000 stati con la loro `HashMap`: qualche MB, accettabile.

## 2. `AssistDictationEndToEndTest.wavDictateFlowsRawToClean`

In [`AiAssistHost.finish`](../../../engine/engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/AiAssistHost.kt:1981), r. 1981 `flush(s, urgent = true)` consegna l'evento `done`. Solo dopo, a r. 1983, `dictation?.receipts?.put(r)` scrive la ricevuta con `finished = true` (costruita a r. 1957). Il test vedeva `done` e poteva leggere la ricevuta prima della scrittura: la corsa era reale.

L'attesa ([riga 365](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/dictation/AssistDictationEndToEndTest.kt:365)) gira in `runBlocking`, quindi `delay(20)` è un'attesa vera e `System.currentTimeMillis()` avanza. Esce appena c'è una sola ricevuta con `finished == true`, al massimo dopo 3 s. Le asserzioni che seguono (`size == 1`, `accepted && finished && spent`, esito `clean`) sono quelle di prima, non indebolite. Se la scrittura non arriva, il test fallisce con un messaggio chiaro. **Corretto.**

## 3. Integrità

- **Diff:** `git diff --stat 21b6989..e160a08` tocca solo `AssistExecutor.kt`, `AssistTextChatEndToEndTest.kt`, `AssistDictationEndToEndTest.kt` e `docs/piano-4.0/F4c-report.md`.
- **Engine:** `git ls-tree HEAD engine` → `160000 commit 5616b73c29e1872aaee6a30436ce9ab4d1bf52db`.
- **File protetti:** diff vuoto rispetto a `d39cfd9` su `engine/`, `engine.properties`, `docs/piano-4.0/piano.md` e `docs/piano-4.0/brief-comune.md`.
- **`AssistChatStore`:** fuori dal micro-delta, quindi intatto. Chiamata a [riga 599](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:599) invariata (passa ancora `question`).
- **Test:** nessun `@Test` aggiunto o tolto. Il passo 5 ora mette anche `ALFA-8927-ZETA` nel campo e controlla 5 frammenti, oltre ad `AB-12x`/`xAB-12` e alla frase con `prenotazione`. I conteggi `questions` non cambiano.
- **`git diff --check 21b6989..e160a08`:** pulito.
- **Segreti e SEC-35:** nelle righe aggiunte non ci sono `sk-`, `AIza`, `api_key`, `secret`, `password`, `token = "`, `Log.` o `println`. Nessun nuovo log.

## 4. Note non bloccanti

### N8-1 · Informativa · La prova diretta a 13 segmenti non distingue

In [riga 539](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:539) il campo è **solo** `s0-…-s12`. Allora la sostituzione letterale del campo intero (r. 660) lo toglie prima dell'automa, e la prova passerebbe anche sul vecchio codice. Il mio caso N7-1 aveva il campo `Codice s0-…-s12 grazie`. Non blocca: il passo 5 sul percorso reale (`x1-…-x13-AB-12_CD-y1` più le esche) distingue davvero, e la mia controprova a mano (§ 1.5) chiude il caso. Rinforzo: mettere una parola prima e dopo il codice nel campo.

### N8-2 · Informativa · Il caso 2 di N7-1 resta aperto

Campo `ALFA-8927-ZETA`, risposta `ALFA-8927ZETA`: l'atomo `8927ZETA` non è nel campo e `ALFA` da solo non è idoneo, quindi `ALFA-8927` passa. Il brief non lo chiedeva. Il modello deve modificare l'identificativo, non solo citarlo. Resta una nota per un blocco successivo, come nel giro 7.

### N8-3 · Bassa · Costo residuo legato alla lunghezza della risposta

- Per ogni atomo parola con corrispondenza si crea `out.substring(...)` ([riga 711](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:711)) e si controlla l'idoneità su tutta la stringa. Se la risposta ripete un lungo pezzo di una sequenza del campo (non il campo intero né una riga intera), il costo è la somma delle lunghezze delle corrispondenze, cioè quadratico nella **risposta**. Il campo è sotto i 24.000 caratteri e la risposta è limitata. Stimo decine di millisecondi nel caso peggiore realistico (NV su ART). Rinforzo: tenere lunghezza, presenza di cifre e di separatori in modo incrementale, e fare `substring` solo per la prova sulla domanda.
- Le righe del campo presenti nella risposta si sostituiscono ancora con `String.replace` una per volta ([riga 670](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:670)). Era già così e il numero è limitato dalle righe davvero presenti. Si potrebbe riusare `replaceSpans` anche qui.

### N8-4 · Informativa · Precisazioni sul report § 14

- Il § 14 descrive la mia `N7-2` come «ripetuti `String.replace`». La mia nota riguardava il costo di `occursAtSegmentBoundary`, O(|campo|·|candidato|) per sonda, fino a 513 sonde. Il nuovo codice risolve anche quello (la funzione non esiste più), quindi l'esito non cambia. Cambia solo la descrizione.
- Il § 14 scrive `[\p{L}\p{N}_-]+`, ma il codice usa `Character.isLetterOrDigit`, che non comprende i numeri `Nl`/`No` (`²`, `Ⅻ`, `½`) e i segni combinanti. Inoltre `hasDigit` usa `Character.isDigit(codePoint)`, mentre `isEligibleFieldToken` usa `Char.isDigit` (le cifre fuori dal piano base non contano). Gli effetti sono trascurabili, perché campo e risposta passano per la stessa funzione. Basta allineare il testo.

## Riepilogo

| Punto | Esito |
|---|---|
| `G2-01` (Sol): niente tetti di separatori o sonde | **Chiuso** (automa senza tetti, prova con esche che distingue) |
| `N7-1` caso 1 (13+ separatori con suffisso) | **Chiuso** (controprova a mano; prova diretta debole, N8-1) |
| `N7-1` caso 2 (separatore tolto) | Aperto, non chiesto, non bloccante (N8-2) |
| `N7-2` (costo non lineare) | **Chiuso** (automa lineare, un solo `StringBuilder`); residuo minore N8-3 |
| `R6-01` / D-05 (`prenotazione` intatta) | **Regge** |
| Correttezza di `AtomSam`, `tokenizeFieldRuns`, sentinella `\u0000`, `replaceSpans` | **Corretti** |
| Attesa della ricevuta di dettatura | **Corretta** rispetto a `AiAssistHost.finish` r. 1981–1983 |
| Diff a 4 file, engine `5616b73c`, file protetti, `AssistChatStore`, segreti e SEC-35 | **Integri** |
| Gradle / dispositivo | **NV / NV** |

**Verdetto: `SI UNISCE`** su `e160a08`, a condizione che la suite completa in corso sui 3 moduli con `--rerun` risulti verde. Le note N8-1…N8-4 sono rinforzi per un blocco successivo, non condizioni per unire.
