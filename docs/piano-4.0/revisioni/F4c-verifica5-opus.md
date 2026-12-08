# F12.pampai.4c — Verifica 5 (Critico indipendente n. 2, Opus) — Giro 6

- **HEAD verificato:** `74b7a889b2aa60fd54fc4635747202cfea7dc5d0` (`74b7a88`)
- **Micro-delta:** `1540274..74b7a88`, 4 file (`AssistExecutor.kt`, `AssistChatStore.kt`, `AssistTextChatEndToEndTest.kt`, `F4c-report.md`)
- **Engine:** `engine/` = `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (R35), invariato
- **Gradle: NV · Dispositivo: NV** (lettura statica; la suite completa su `74b7a88` gira in parallelo)

## Verdetto: **`NON SI UNISCE`**

Un solo bloccante, chirurgico (**R6-01**): la nuova regola sui token di `scrubFieldEcho` redige anche le **parole comuni ≥ 8 lettere** del campo, non solo gli identificativi. Sul ramo `OutcomeDone` la risposta salvata di Aria perde parole normali, contro D-05 e contro quanto dichiara il § 12 del report. La correzione è di una riga più un'asserzione di test. Il resto del delta (watchdog, `clearAnswerOnTimeout`, ReDoS, integrità) è corretto: con R6-01 chiuso il mio verdetto torna `SI UNISCE` senza altro giro di lettura del codice.

## 1. `AssistExecutor.scrubFieldEcho(answer, prompt, question)`

### Cosa è corretto

- **Risposte senza `<field-…>`:** invariate. Con `prompt == null` o senza `FIELD_TRAILING_BLOCK_REGEX` in coda la funzione restituisce `answer` com'è.
- **Il caso G2-01 incrociato è chiuso.** Campo `ALFA-8927-ZETA`:
  - il token intero ha cifre ed è ≥ 4 caratteri, quindi entra;
  - `parts = [ALFA, 8927, ZETA]` produce `ALFA-8927` e `8927-ZETA` (≥ 6), che entrano se assenti da `question`;
  - `"Ho letto ALFA-8927 e rispondo alla domanda."` diventa `"Ho letto [testo del campo non salvato] e rispondo alla domanda."`.
- **Nessun ReDoS.**
  - `FIELD_TOKEN_REGEX = [\p{L}\p{N}][\p{L}\p{N}_-]{2,}[\p{L}\p{N}]` ha un solo quantificatore, senza annidamenti né alternanze. Una partenza fallisce solo se la corsa dopo il primo carattere non contiene alfanumerici, e in quel caso le partenze seguenti (su `_`/`-`) falliscono subito. Il costo è lineare.
  - `replaceFieldFragment` usa `String.replace` letterale per i frammenti ≥ 8 caratteri. Sotto gli 8 usa `Regex.escape(fragment)` con lookbehind e lookahead a larghezza fissa. Nessun dato del campo arriva mai al motore regex senza escape.
- **Filtro `!question.contains(...)` su righe e token.** È corretto: `question` è `call.task.text`, che si salva già in chiaro in `assist_chat_turns.question`. Non redigere ciò che sta nella domanda non apre fughe nuove. La sostituzione del campo intero resta senza filtro, come prima.
- **Ordinamento `sortedByDescending { it.length }`.** Evita che un sottotoken corto spezzi un frammento lungo prima che questo venga redatto.
- **Visibilità `internal` e `question = ""` di default:** compatibile. L'unico chiamante di produzione è `saveTextTurn` (riga 599). Il test usa `internal`.

### R6-01 (bloccante, D-05): redazione di parole comuni ≥ 8 lettere

```kotlin
if ((hasDigit && token.length >= FIELD_SHORT_MIN_CHARS) || token.length >= FIELD_LINE_MIN_CHARS) {
  if (!question.contains(token)) fragments += token
}
```

`FIELD_TOKEN_REGEX` intercetta anche le parole normali, e il secondo ramo (`token.length >= 8`) le aggiunge tutte. Ogni parola di 8 o più lettere presente nel campo e assente dalla domanda viene quindi tolta dalla risposta salvata.

**Controesempio (ramo `OutcomeDone`, chip «Testo del campo»):**

- campo: `Buongiorno Marco, ti confermo la prenotazione per giovedì.`
- domanda: `Rispondi in modo cortese`
- risposta di Aria: `Grazie Marco, ho ricevuto la conferma della prenotazione per giovedì.`
- salvato in `assist_chat_turns.answer` e `lastAnswer`: `Grazie Marco, ho ricevuto la conferma della [testo del campo non salvato] per giovedì.`

Con un testo appena più lungo («Come miglioro questa mail?», «Riassumi») la risposta salvata si riempie di segnaposto. Le conseguenze:

- «Continua in PampAI» (D-05) mostra una cronologia mutilata;
- `textChatPlan` rimanda al modello i turni `done` con i segnaposto, quindi Aria perde il proprio contesto al turno successivo;
- il § 12 del report («preservando il resto della risposta di Aria (D-05)») non è esatto.

Prima del delta si redigevano solo il campo intero e le righe intere ≥ 8 caratteri. È un regresso introdotto da questo commit. L'accordo D-24 con Fluid Keyboard dice di salvare **la risposta di Aria** e mai il blocco del campo. Non chiede di togliere ogni parola in comune.

Il secondo ramo non serve a chiudere G2-01:

- i token con cifre restano coperti da `hasDigit`;
- i token multi-segmento senza cifre (es. `PROGETTO-AURORA`) restano coperti dal ciclo sui sottointervalli, che include l'intervallo completo `start = 0, end = parts.lastIndex` (≥ 6 caratteri).

**Correzione proposta (minima):**

```kotlin
val identifierLike = hasDigit || token.contains('-') || token.contains('_')
if (identifierLike && token.length >= FIELD_SHORT_MIN_CHARS) {
  if (!question.contains(token)) fragments += token
}
```

Basta anche togliere `|| token.length >= FIELD_LINE_MIN_CHARS`. Nel test va aggiunta un'asserzione D-05 discriminante, per esempio con campo `ALFA-8927-ZETA prenotazione` e risposta `Ho letto ALFA-8927, la prenotazione è confermata.`:

- `ALFA-8927` assente;
- `la prenotazione è confermata.` presente.

Il test attuale non lo coglie. `"e rispondo alla domanda."` contiene `rispondo` (8 lettere), ma la parola non sta nel campo `ALFA-8927-ZETA`.

### Note non bloccanti su `scrubFieldEcho`

- **N6-1 (robustezza, costo):** il ciclo sui sottointervalli è O(p²) per token, con 2 candidati per intervallo e un `cand in token` ciascuno. Ogni frammento accettato costa poi un passaggio sulla risposta, con una `Regex` compilata sotto gli 8 caratteri. Un campo con un token di centinaia di segmenti (slug, elenchi `a-b-c-…`, base64 con `-`/`_`) può produrre decine di migliaia di frammenti. Tutto questo gira sotto `chatQueue` prima di `done`. Non è ReDoS, ma conviene un tetto, per esempio `parts.size <= 8` per l'enumerazione o un limite al numero di `fragments`.
- **N6-2 (informativa):** la redazione distingue maiuscole e minuscole (`alfa-8927` non viene tolto). Il comportamento letterale è uguale a quello di prima del delta. Lo segnalo come limite noto, non come regresso.
- **N6-3 (informativa):** i numeri ≥ 4 cifre in comune col campo (anni come `2026`, importi) vengono redatti. Lo accetto come costo per gli identificativi. Va tenuto presente se emergono lamentele su D-05 dopo R6-01.

## 2. `AssistChatStore.appendTurn(..., clearAnswerOnTimeout)`

- **Default `false`:** il chiamante v4 (`AssistExecutor.kt:543`) e tutti i chiamanti dei test non passano il parametro, quindi `effectiveAnswer = turn.answer`. Con `clearAnswerOnTimeout = false`, il nuovo `effectiveLast = l.copy(answer = l.answer, outcome = effectiveOutcome)` è equivalente al vecchio `if (effectiveOutcome != l.outcome) l.copy(outcome = …) else l`. Nessun cambiamento per v4 e per i chiamanti esistenti.
- **`watchdogTimedOut && clearAnswerOnTimeout`:** azzera `saved.answer` e `last.answer` dentro la stessa `withTransaction`, prima di `insertTurn` e `recordLast`. Nessun testo parziale tocca Room o il WAL.
- **Ordine (a), `put(timeout)` e poi `appendTurn(done)`:** `put`, nel ramo `record.text && old != null`, non trova il turno, annota `hostTimeouts` e non scrive `record.last.answer` (`keepLast = true`). `appendTurn` consuma la marca, salva `timeout` e la risposta vuota. Corretto.
- **Ordine (b), `appendTurn(done)` e poi `put(timeout)`:** il turno salvato ha già la risposta ripulita da `scrubFieldEcho`. `put` aggiorna solo gli esiti (`updateTurnOutcome`/`updateLastOutcome`) e mantiene `last*`, quindi la risposta grezza dell'ospite non entra. Resta un'asimmetria: in (b) la risposta ripulita viene mantenuta con esito `timeout`, in (a) diventa `""`. Non è una fuga e il turno esce comunque dalla storia del modello (solo `done`). Accettabile.

## 3. Test, report e integrità

- **`fieldD24SentOnceNeverStored`, passo 5:**
  - esercita `scrubFieldEcho` col prompt reale di `AiAssistWriting.prompt(..., field = cancelField)`;
  - copre gli ordini (a) e (b) sul DB WAL reale;
  - il passo 6 (byte di DB, WAL e SHM) include `cancelPrefix` fra le sentinelle.
  - I valori attesi (`timeout`, `""` in (a), assenza del prefisso in (b)) corrispondono alla mia lettura del § 2. Manca l'asserzione D-05 discriminante chiesta in R6-01.
- **`F4c-report.md`:**
  - il § 11 registra la suite su `02c2a97` (1.155/1.155);
  - il § 12 descrive bene i due interventi, tranne l'affermazione su D-05 (vedi R6-01);
  - la suite su `74b7a88` va aggiunta quando finisce.
- **Integrità:**
  - il delta tocca solo i 4 file attesi;
  - `git ls-tree HEAD engine` restituisce `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`;
  - nessun file protetto, Gradle o manifest è nel diff.
- **Segreti e SEC-35:** grep sul delta per `sk-`, `AIza`, `api_key`, `secret`, `token = "`: 0 risultati. Le sentinelle sono stringhe finte. Non ho letto `local.properties`.

## Riepilogo

| Punto | Esito |
|---|---|
| G2-01 incrociato watchdog+`done` (`ALFA-8927`) | Chiuso |
| `clearAnswerOnTimeout` (default, ordini a/b, prima del commit Room) | Corretto |
| ReDoS / `Regex.escape` | Nessun rischio |
| D-05 su risposte con campo (`OutcomeDone`) | **R6-01 bloccante**: parole comuni ≥ 8 lettere redatte |
| Risposte senza campo | Invariate |
| Engine, file protetti, segreti | Integri |
| Note | N6-1 (tetto ai segmenti), N6-2, N6-3 informative |

**Verdetto: `NON SI UNISCE`** su `74b7a88`. Basta chiudere R6-01 (una riga e un'asserzione) con la suite verde per arrivare a `SI UNISCE`.
