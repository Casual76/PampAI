# F12.pampai.4c — Verifica 4 (Critico indipendente n. 2, Opus) — Giro 5

- **HEAD verificato:** `02c2a97b52638689d8ddb26d77ae9c0974b485c6` (`02c2a97`), stesso SHA di Sol
- **Micro-delta:** `7c1fa00..02c2a97` (4 file: `AssistExecutor.kt`, `AssistChatStore.kt`, `AssistTextChatEndToEndTest.kt`, `F4c-report.md`)
- **Engine:** gitlink `engine` = `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (R35), non toccato dal delta
- **Gradle:** NV · **Dispositivo:** NV (la suite completa dei 3 moduli gira in parallelo su `02c2a97`)
- **Metodo:** lettura del diff e del codice intorno (`saveTextTurn`, `scrubFieldEcho`, `AssistChatStore.put`, `appendTurn`, `recordLast`, `toEntity`). Nessun file di codice o test modificato. `local.properties` e le chiavi non sono stati letti.

## Verdetto

**`SI UNISCE`**: 0 bloccanti, 0 gravi, 0 medi. Il micro-delta chiude i due casi limite segnalati da Sol e non introduce regressioni. Il merge resta condizionato, come da protocollo, alla suite verde dei 3 moduli su `02c2a97`, da registrare nel report.

## 1. `AssistExecutor.saveTextTurn` (Sol G2-01: prefisso nudo su turno interrotto)

- `hasField` usa la stessa `FIELD_TRAILING_BLOCK_REGEX` ancorata in coda (`\n\n<field-FENCE>\n…\n</field-FENCE>\z`) che usa `scrubFieldEcho`. Il criterio è quindi lo stesso nei due rami e non scatta per un tag esca nella domanda.
- **Turno con campo e `outcome != OutcomeDone`** (Ferma, watchdog, errore a metà stream): `safeAnswer = ""`. La stessa stringa vuota finisce sia in `AssistChatTurnEntity.answer` sia in `AiAssistChatLast.answer`, cioè `lastAnswer`. Un prefisso troncato come `ALFA-8927` non arriva più in Room né nel WAL.
- **Turno con campo e `OutcomeDone`:** passa ancora da `scrubFieldEcho(answer, call.prompt)` e la risposta completa ripulita resta salvata. D-05 è intatto.
- **Turno senza campo** (qualsiasi esito): il comportamento non cambia. Passa da `scrubFieldEcho`, che con `prompt == null` o senza blocco restituisce `answer` così com'è, e la risposta parziale di un «Ferma» resta visibile come prima.
- La storia mandata al modello (`textChatPlan`) filtra già solo i turni `done`, quindi un turno interrotto con risposta vuota non cambia il contesto dei turni successivi.

## 2. `AssistChatStore.appendTurn` (Sol G2-02: watchdog prima di `done`)

- `effectiveOutcome = if (watchdogTimedOut) AiAssistError.Timeout else turn.outcome`. È tolta la restrizione `&& turn.outcome == Cancelled`.
- `hostTimeouts.remove(...)` consuma la marca una sola volta, sotto `synchronized` e dentro la transazione. `effectiveLast` copia l'esito sul `last` solo se diverso, così turno e `lastOutcome` restano coerenti.
- **Ordine (a), `put(timeout)` e poi `appendTurn(done)`:** `put`, nel ramo `record.text && old != null`, non trova il turno (`turnSeq == null`) e annota la marca. `appendTurn` la consuma e salva `timeout`. `recordLast` conta una volta (3→4).
- **Ordine (b), `appendTurn(done)` e poi `put(timeout)`:** `put` trova il turno e chiama `updateTurnOutcome` e `updateLastOutcome` con `timeout`. `questions` resta quello di `old` (5), non quello in arrivo (6). Per questo ordine il codice era già corretto prima del delta: il test ora lo fissa.
- Conseguenza accettabile, non un difetto: nel caso (a) con esito locale `done`, il turno resta salvato con la risposta completa e ripulita da `scrubFieldEcho`, ma con esito `timeout`. Non c'è fuga, perché la risposta è completa e ripulita, e il turno esce dalla storia del modello come ogni turno non `done`. Si allinea a quello che l'ospite ha già mostrato all'utente.

## 3. Test e report

- **`fieldD24SentOnceNeverStored`, passo 4:** il controesempio è ora esatto, con campo `ALFA-8927-ZETA` e stream `…ho letto ALFA-8927…` senza tag.
  - È discriminante. Prima del fix `scrubFieldEcho` non avrebbe tolto il prefisso, perché il campo intero non compare e l'unica riga (`ALFA-8927-ZETA`) nemmeno. Quindi il test sarebbe fallito su `answer == ""`.
  - Il vecchio `delay(50)` è sostituito da un'attesa deterministica via `assist_poll`, con scadenza di 5 s, prima di `assist_cancel`.
  - Il test verifica:
    - che il terzo turno esista (`size == 3`);
    - che `beforePut` abbia visto il prefisso;
    - che `turn.answer` sia `""`;
    - che `lastAnswer` non contenga il prefisso;
    - che il file `-wal` sia davvero presente su disco;
    - che `cancelPrefix` compaia zero volte nei byte di DB, WAL e SHM.
- **`cancelDuringModelCountsOnceAndUpdatesLast`, passo 4:** copre gli ordini (a) e (b). I valori attesi (`questions` 4 e poi 5, `lastOutcome` e `turn.outcome` = `timeout`) corrispondono alla mia lettura del codice al § 2.
- **`F4c-report.md`:**
  - § 10 registra la suite su `b905e40` (1.155/1.155: 868 + 182 + 105, 164 XML freschi), che era la richiesta del mio giro 4.
  - La riga G2-01/G2-02 del § 10 ora dice che `put` tocca anche `untrusted`/`toolsEnabled` e `title` se assente. L'ho confrontata con `toEntity`, che contiene `marked`, `toolsEnabled && !marked` e `old?.title ?: derive(...)`, ed è esatta.
  - Il § 11 descrive fedelmente i due interventi.
- **Integrità:**
  - Il delta tocca solo i 4 file attesi e `engine/` resta a `5616b73c`.
  - Il delta non aggiunge né toglie `@Test`. Il nome più lungo dei test aggiunti nel diff `main...02c2a97` è di 41 caratteri (`cancelDuringModelCountsOnceAndUpdatesLast`).
  - Nel delta non ci sono segreti (grep su `sk-`, `AIza`, `api_key`, `secret`, `token`, `password`: 0 risultati). Non ci sono nemmeno contenuti SEC-35: le sentinelle dei test sono stringhe finte.

## Note non bloccanti

- **N4-1 (informativa):** se il watchdog non viene mai seguito da `appendTurn` (chat tolta), la marca in `hostTimeouts` resta fino allo sfratto della mappa `bounded`. Viene da prima del delta, contiene solo ID e nessun testo: nessuna azione richiesta.
