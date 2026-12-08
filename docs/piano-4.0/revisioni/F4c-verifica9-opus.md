# F12.pampai.4c · Verifica giro 10 · Critico indipendente n. 2 (Opus)

- **Ramo:** `f12/4c-tastiera-dettatura`
- **HEAD verificato:** `70219c16005888cde6ac0ba7ffda68d783db45f1` (`70219c1`)
- **Micro-delta:** `git diff 4d43c72..70219c1`, un solo commit (`70219c1 fix(f12.4c): delimitatori esterni discordanti e filtro domanda zero-substring via Sam<Int>`). `4d43c72` aggiunge solo i due verbali del giro 9 sopra `59d683c`.
- **Base del giudizio:** il mio verbale [F4c-verifica8-opus.md](F4c-verifica8-opus.md) (`SI UNISCE` su `59d683c`, note `N9-1`…`N9-3`) e [F4c-verifica8-sol.md](F4c-verifica8-sol.md) (delimitatori esterni discordanti, 5.001 `substring` con domanda lunga).
- **Gradle NV · dispositivo NV.** Non ho eseguito Gradle né aperto dispositivi o emulatori. La suite completa dei 3 moduli con `--rerun` su `70219c1` gira in parallelo. Non ho letto `local.properties` né segreti. Ho scritto solo questo verbale.

## Esito in breve

Il delta chiude i due punti aperti da Sol nel giro 9 e la mia nota `N9-3`. Ho seguito a mano la nuova rifilatura e il nuovo filtro sulla domanda. La rifilatura cambia qualcosa solo quando la risposta ha due separatori di fila al bordo del frammento. Su testo con separatori singoli si comporta come `59d683c`. Gli intervalli non si restringono mai, quindi non si perde nessuna redazione. Il filtro `Sam<Int>` dà gli stessi risultati di `question.contains(out.substring(s, e))` in tempo lineare. D-05 regge. Il diff tocca solo i 3 file attesi. Restano due note **informative**, nessuna bloccante.

## 1. `scrubFieldEcho` su `70219c1`

### 1.1 Rifilatura solo sul delimitatore davvero esterno

[Righe 723–724](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:723). Il separatore all'inizio del match si toglie solo se `startIdx == 0` oppure l'atomo prima è una parola. Quello in fondo si toglie solo se `endIdx == runSize - 1` oppure l'atomo dopo è una parola. Se fuori dal match c'è già un altro separatore, quello interno resta nell'intervallo.

**Tabella di Sol (giro 9), rifatta a mano su `70219c1`.** Domanda «Rispondi alla domanda».

| Campo | Risposta | Passaggi dell'automa | Esito |
|---|---|---|---|
| `PRE_-AXQRZ-_POST` | `XXX--AXQRZ--YYY` | Nell'automa entrano `- AXQRZ -` (i `_` e `PRE`/`POST` non sono nella risposta). Sul secondo `-` dopo `AXQRZ` il match è `-AXQRZ-` (3 atomi). Prima c'è `-`, dopo c'è `-`: non si toglie niente. 7 caratteri con separatore: idoneo. | `XXX-[testo del campo non salvato]-YYY` **Chiuso** |
| `PRE--AXQRZ--POST` | `XXX_-AXQRZ-_YYY` | Automa `- - AXQRZ - -`. Il match massimo è `-AXQRZ-`, chiuso fra due `_`. Non si toglie niente. | `XXX_[testo del campo non salvato]_YYY` **Chiuso** |
| `PRE_-AXQR--POST` | `XXX--AXQR--YYY` | `-AXQR` (5 caratteri) non è idoneo. Al passo dopo `-AXQR-` (6) sì. Con `-AXQR--` la fine si rifila perché dopo c'è `YYY`, e torna `-AXQR-`. Annidato, quindi scartato. | `XXX-[testo del campo non salvato]-YYY` **Chiuso** |

Ho ripetuto il calcolo sulla prova diretta ([riga 568](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:568)). Lì il campo è unico, con `PRE--AXQRZ--POST PRE_-KLMNO-_POST PRE_-AXQR--POST`. Nel testo dell'automa entrano anche `--` e `_-`, quindi i match grezzi partono un atomo prima, per esempio `--AXQRZ-`. Il primo `-` segue però `XXX`, che è una parola, e viene tolto. Tutte e cinque le parti coincidono con la stringa attesa dall'`assertEquals`, compresa `XXX--KLMNO--YYY` → `XXX-[…]-YYY`.

**Casi D-05 e di tenuta, rifatti con la nuova regola:**

| Caso | Esito a mano |
|---|---|
| `prefisso-AB-12_CD`, campo `AB-12_CD-EF` | `-AB` non è nel testo dell'automa (`AB` apre una run del campo). Il match parte da `AB`. Redatto `AB-12_CD`, resta `prefisso-`. **Regge.** |
| `s0-…-s12-extra`, campo `Codice s0-…-s12 grazie` | Su `s12` match di 25 atomi, redatto. Sul `-` dopo, `s12-` non c'è: si riparte da `-` solo. Prima c'è `s12`, una parola, quindi si toglie e non resta niente. Resta `-extra!`. **Regge.** |
| `_prenotazione_` in campo e risposta | `startIdx == 0` e `endIdx == runSize - 1`: si tolgono tutti e due i `_`. Resta `prenotazione`, senza numeri né separatori: non idoneo. **D-05 regge.** |
| `---` | Nessun atomo parola: scartato da `hasWord`, o prima ancora da `hasSharedWord`. **Regge.** |
| `prenotazione` nuda | Sequenza senza numeri né separatori, fuori da `outRuns`. **D-05 regge.** |
| `AB-12x` / `xAB-12` (campo con `AB-12_CD-EF`) | `AB-`: dopo il `-` c'è `12x`, una parola, quindi si toglie e resta `AB` (2 caratteri). `-12`: prima del `-` c'è `xAB`, una parola, quindi resta `12` (2 caratteri). **Intatti.** |

**Nessuna perdita rispetto a `59d683c`.** A parità di match grezzo, la nuova regola toglie un sottoinsieme dei separatori che toglieva la vecchia. L'intervallo nuovo contiene quindi il vecchio. L'idoneità è monotona. Anche l'esenzione della domanda lo è: se la domanda contiene l'intervallo più grande, contiene anche il più piccolo. Per lasciare un separatore in più serve un doppio separatore nella risposta proprio al bordo del frammento. Senza separatori doppi l'esito è identico a `59d683c`.

**Invarianti della potatura.**

- **`endIdx_{k+1} >= endIdx_k`:** `endIdx_k` vale `k` o `k - 1`, mentre `endIdx_{k+1}` vale `k + 1` o `k`. Quindi la fine non cala, e vale anche per salti di più passi fra intervalli idonei.
- **L'inizio non cala:** l'inizio grezzo `k - matched + 1` non arretra, perché `matched(k+1) ≤ matched(k) + 1`. A parità di inizio grezzo, la decisione di rifilare dipende solo da `run[s]` e `run[s - 1]`, quindi è la stessa. Se l'inizio grezzo avanza, l'inizio rifilato resta almeno lì.
- Con inizi e fini non decrescenti restano valide le due regole della potatura: scartare il nuovo se è annidato nell'ultimo, togliere l'ultimo se il nuovo lo contiene. Per ogni fine `k` il match più lungo, dopo la rifilatura, contiene ancora quello di ogni match più corto. Il più corto inizia almeno un atomo dopo, e la rifilatura sposta l'inizio di un atomo al massimo.

### 1.2 `filterOutQuestionSpans` con `Sam<Int>` (Sol nota media, mia `N9-3`)

[Righe 760–817](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:760) · [`Sam<T>`, riga 903](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:903)

- **Stesso risultato del vecchio controllo.** `neededChars` raccoglie tutti i caratteri delle run candidate. Ogni intervallo è dentro una run, quindi ha solo caratteri di `neededChars`. Se l'intervallo compare nella domanda, compare in un tratto fatto solo di caratteri condivisi, senza pause. Al contrario, `-1` separa nell'automa i tratti di domanda staccati da caratteri non condivisi. Un match senza `-1` è quindi un tratto contiguo della domanda vera. Ne segue che l'intervallo è nella domanda esattamente quando è nel testo di `qSam`.
- **Lettura in O(1).** `qMatched[i - rs]` è il suffisso più lungo di `out[rs..i]` presente nel testo di `qSam`. L'insieme dei sottotesti è chiuso per suffisso, quindi `qMatched[e - 1 - rs] >= e - s` vale esattamente quando `out[s, e)` è nella domanda. Gli indici sono validi perché `rs ≤ s < e ≤ re`.
- **Sentinella `-1`:** `Char.code` vale da 0 a 65535, quindi `-1` non coincide con nessun carattere. Il confronto avviene unità per unità UTF-16, come in `String.contains`, quindi anche le coppie surrogate si comportano allo stesso modo.
- **Le scorciatoie non cambiano l'esito.** `needsQuestionFilter` è vero se almeno un intervallo inserito non è più lungo della domanda (riga 743). Qualche intervallo segnato può poi essere stato potato, ma lo scarto è solo prudente. Se nessun carattere della domanda è condiviso (`!qHasShared`), nessun intervallo, che non è mai vuoto, può esserci dentro. Resta la condizione `e - s <= question.length`, come prima.
- **Zero `substring`.** Nella regione di `scrubFieldEcho` e del filtro non c'è più nessuna `substring`. Le uniche `contains` sono quelle sulle righe intere (r. 666), fuori dal tema e già note in `N8-3`. Le `substring` per atomo di `tokenizeFieldRuns` sono lineari. Costo complessivo `O(|risposta| + |domanda|)`, più il boxing di `HashMap<Int, Int>`. **`N9-3` chiusa** e chiusa la nota media di Sol.
- **Compilazione (lettura, Gradle NV):** `Sam<T>` generico con `companion object` è valido in Kotlin. `Sam.stateOf`/`Sam.pack` senza argomenti di tipo si risolvono sul companion. Destrutturazione di `Pair` corretta. Non resta nessun riferimento ad `AtomSam`.

## 2. Test e report

### 2.1 `AssistTextChatEndToEndTest.fieldD24SentOnceNeverStored`

- **Percorso reale `assist_ask` → Room + WAL.** Ora il campo ha `PRE_-AXQRZ-_POST` e `PRE--BQWXY--POST` ([riga 506](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:506)). La risposta ha `XXX--AXQRZ--YYY, XXX_-BQWXY-_YYY`, cioè i primi due casi misti di Sol, in tutti e due i versi. Ho seguito a mano tutti e due: si ottiene `XXX-[…]-YYY, XXX_[…]_YYY`, la stringa asserita. Si controllano 10 frammenti, con `BQWXY` in più, su `lastAnswer` e `turn.answer`. La frase D-05 `AB-12x e xAB-12 ok, la prenotazione è confermata…` resta asserita intera.
- **Prova diretta** ([righe 563–572](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:563)): `assertEquals` sull'intera stringa. Copre `AB²-CD` e tutti e tre i casi misti, più `XXX--AXQRZ--YYY` con `--` anche nel campo e `XXX--KLMNO--YYY`. Coincide con il mio calcolo (§ 1.1).
- **Prove da 5.000/10.000 `a`** ([righe 591–603](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:591)). Il campo è `Nota a-…-a fine` (9.999 caratteri), la risposta `a-…-a` (19.999). Nella risposta gli intervalli massimali iniziano sulle `a` di posto pari, quindi sono 5.001 intervalli sovrapposti da 9.999 caratteri, tutti non più lunghi della domanda. Ho controllato i due esiti:
  - domanda `"z".repeat(9_999)`: nessun carattere condiviso, quindi passa dalla scorciatoia `!qHasShared`. Tutto redatto, un solo segnaposto. Corretto;
  - domanda `fiveKAs.dropLast(1) + "z"`: `qSam` costruito su `a-…-a-` (9.998 caratteri, 4.999 `a`). `qMatched` arriva al massimo a 9.998 < 9.999, quindi nessun intervallo è esente. Tutto redatto. Corretto. Questa è la prova che esercita davvero l'automa.
- **Scansione binaria:** `allSentinels` sale a 12 voci con `BQWXY` ([riga 673](../../../core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt:673)).
- Nessun `@Test` aggiunto o tolto.

### 2.2 `F4c-report.md` § 16

[§ 16](../F4c-report.md:289) descrive fedelmente la regola di rifilatura (condizioni identiche al codice), il filtro `Sam<Int>` con sentinella `-1` e lookup `qMatched[e - 1 - rs]`, le tre varianti miste e le 12 sentinelle. In coda al § 15 c'è il conteggio della suite su `59d683c` (1.155/1.155), che non ho verificato (Gradle NV).

## 3. Integrità

- **Diff:** `git diff --name-only 4d43c72..70219c1` dà solo `AssistExecutor.kt`, `AssistTextChatEndToEndTest.kt` e `docs/piano-4.0/F4c-report.md` (+143/−45). Un solo commit.
- **Engine:** `git ls-tree HEAD engine` → `160000 commit 5616b73c29e1872aaee6a30436ce9ab4d1bf52db`.
- **File protetti:** `git diff --stat d39cfd9..70219c1` è vuoto su `engine`, `engine.properties`, `docs/piano-4.0/piano.md` e `docs/piano-4.0/brief-comune.md`.
- **Chiamata:** `scrubFieldEcho(answer, call.prompt, question)` in `saveTextTurn` ([riga 599](../../../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:599)) è invariata.
- **`git diff --check 4d43c72..70219c1`:** pulito.
- **Segreti e SEC-35:** nelle righe aggiunte non ci sono `sk-`, `AIza`, `api_key`, `secret`, `password`, `token = "`, `Log.` né `println`. Nessun nuovo log.

## 4. Note informative (non bloccanti)

### N10-1 · I separatori discordanti allargano anche il caso `N9-1`

Con la nuova regola basta un doppio separatore misto per redigere una parola comune. Esempio: campo `x_-prenotazione-_y`, risposta `a--prenotazione--b`. Diventa `a-[…]-b`. Su `59d683c` restava. È lo stesso prezzo già accettato in `N9-1` per `--parola--`. Serve un doppio separatore intorno alla stessa parola in tutti e due i testi, e va nella direzione della privacy. Su testo normale e con separatori singoli D-05 non cambia.

### N10-2 · Commento KDoc impreciso

Il KDoc di `filterOutQuestionSpans` scrive `qMatched[e - 1] >= e - s`. Il codice usa giustamente l'indice relativo alla run, `qMatched[e - 1 - rs]`. Il report § 16 riporta la forma giusta. È solo una svista nel commento.

## Riepilogo

| Punto | Esito |
|---|---|
| Delimitatori esterni discordanti (Sol, giro 9): `PRE_-AXQRZ-_POST`/`XXX--AXQRZ--YYY`, `PRE--AXQRZ--POST`/`XXX_-AXQRZ-_YYY`, `PRE_-AXQR--POST`/`XXX--AXQR--YYY` | **Chiusi** (delimitatori esterni conservati) |
| `endIdx_{k+1} >= endIdx_k`, inizi non decrescenti, potatura | **Confermati** |
| Tenuta su `_prenotazione_`, `prefisso-AB-12_CD`, `s0-…-s12-extra`, `---`, `prenotazione`, `AB-12x`/`xAB-12` | **Regge** |
| Nessuna perdita rispetto a `59d683c` | **Confermato** (intervallo nuovo ⊇ vecchio) |
| `filterOutQuestionSpans` con `Sam<Int>` (stesso esito del vecchio `contains`, zero `substring`, lineare) | **Confermato**: `N9-3` e la nota media di Sol **chiuse** |
| 3 casi misti, prove da 5.000/10.000 `a`, 12 sentinelle, § 16 | **Verificati a sorgente** |
| Diff a 3 file, engine `5616b73c`, file protetti, segreti e SEC-35 | **Integri** |
| Gradle / dispositivo | **NV / NV** |

**Verdetto: `SI UNISCE`** su `70219c1`, a condizione che la suite completa in corso sui 3 moduli con `--rerun` risulti verde. Le note `N10-1` e `N10-2` sono informative e non servono per unire.
