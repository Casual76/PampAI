# F12.pampai.19 · Verifica 4 (micro-delta) · critico indipendente #2 (Opus 5.5 high)

- **Worktree:** `D:\t3-worktrees\pampai\f12-19`, ramo `f12/19-import-classeviva`, HEAD `feab605`
  (`feab6057dc4b1376672fda512a6c11cf334db511`), genitore unico `19e2bf0`.
- **Perimetro letto:** `git diff 19e2bf0..feab605`: `AssistExecutor.kt`, `AssistChatImportEndToEndTest.kt` e i due verbali del giro 3.
  Contesto engine in sola lettura: `Conversation.kt` (`HistoryCompactor` intero), `AiOrchestrator.kt` (`ask` con storia lunga,
  `historyFoldPoint`, `summarize`, `historySummary`, `historyFrame`, `historyBudget`, `classifyWithFailover`), `AiRouter.kt`
  (`summarizer`, `historySummary`). Lato PampAI: `FakeModel`/`ExecutorKit`, `textChatPlan`, DAO `AssistImportedThreadDao`, il brief `F19-brief.md`.
- **Modalità:** sola lettura. Ho scritto solo questo verbale. I conti li ho rifatti con uno script Python che replica alla lettera
  `digest`, `compact`, `shortened`, `estimateTokens`, `foldPoint` e `transcript` del pin. **Gradle NV · dispositivo NV**: niente build,
  prove o dispositivi. La suite `--rerun` su `feab605` gira a parte sulla Cloud VM.

## Verdetto: **NON SI UNISCE**

Le prove nuove sono giuste: ogni asserzione torna con il calcolo esatto. Il lettore del constant pool e la reflection chiudono N-a.
Il limite all'ingresso del riepilogo funziona per i fili importati. Però il pre-digest si applica a **tutte** le chat di testo, comprese
quelle normali di .4c. In quelle chat taglia il contesto molto prima di quanto faceva l'engine e sostituisce la storia vera con un digest
di poche righe (**G4-01**). Il brief chiede che le coppie complete restino «comportamento invariato» (`F19-brief.md:132`).
La correzione è piccola, ma serve un altro giro.

---

## 1. G3-01 + N3-a · `massiveOrphanRunStaysBoundedInBudget`: CHIUSO

Con `conversation.summary` già impostato dal builder, i valori esatti sono questi (indici reali, costanti del pin):

| | `keepFrom` / `covered` | `compact(2000)` | `compact(1000)` | `shortened(2000)` |
| --- | --- | --- | --- | --- |
| Orfani `User` (D = 1.906, R = 26) | 4.087 (15.648 car. scoperti) | 6 msg · 1.680 tok | n/d | 5 msg · 1.837 tok |
| Orfani `Assistant` (D = 38, R = 1.906) | 4.087 (15.744 car. scoperti) | 16 msg · 1.895 tok | 6 msg · 944 tok | 5 msg · 1.806 tok |

- `covered > 4_000`: vale 4.087 in entrambi i casi. `HistoryCompactor.covered` torna valido perché `lastAtMillis` e `lastQuestion`
  sono presi da `head.last()`, lo stesso oggetto di `exchanges[keepFrom-1]`.
- `compact` ignora il riassunto (prende `takeLast(MAX_PAIRS)`), quindi i numeri sono quelli del giro 3. La nuova asserzione
  `compactA.size in 2..16` accetta il risultato corretto. `compactA1k` scende a 3 coppie (944 ≤ 1.000).
- `shortened` mette davanti il messaggio del riassunto. Con l'intestazione «Riassunto delle prime 4087 domande…» vale 717 token (`User`)
  e 680 (`Assistant`). Il digest misura 2.379 e 2.249 caratteri. Poi entrano 2 coppie da 560 o 563 token. Totale 5 messaggi, sotto i 2.000.
- `assertNoBlanksAndKeepsTail`: nessun `User` o `Assistant` vuoto (i segnaposto non sono vuoti, il riassunto è un `User` non vuoto),
  e `U4095-`/`A4095-` stanno nell'ultimo scambio, che `compact` e `shortened` tengono sempre intero. N3-a è chiuso su tutti e cinque i rami.

## 2. G3-02 di Sol · pre-digest + `massiveOrphansBoundSummaryRequest`: CORRETTO PER GLI IMPORT, ma vedi G4-01

**Matematica del limite.** `summarize(from = covered, to = fold)` manda `transcript(previous, exchanges[covered, fold))`.
`foldPoint` non supera mai `lastIndex`, quindi gli scambi riassunti stanno tutti in `[keepFrom, lastIndex)`. Il builder garantisce
Σ(D + R + 24) ≤ 16.000 su quell'intervallo. In `transcript` ogni scambio costa D + R + 23 in italiano («Utente: », `\n`,
«Assistente: », `\n\n`) e D + R + 20 in inglese. Gli scambi ricostruiti hanno `messages` vuoto, quindi niente righe strumento, e
`trim()` accorcia soltanto. `previous` è il digest locale: al massimo 2.400 caratteri, perché una riga ne misura al più
5 + 200 + 6 + 400 = 611 e la prima riga non può sforare. Con «Riassunto di prima:\n» e `\n\n` fanno 2.422. Il prompt `summarizer`
misura 554 caratteri. **Limite rigido ≈ 16.000 + 2.422 + 554 < 19.000**, sotto la tolleranza di 20.000 della prova. Il limite vale anche
su un secondo fornitore dopo un cambio: il riassunto del modello è limitato da `historySummaryTokens = 700` in uscita e `folded` resta nello stesso intervallo.

**`takeLast(DIGEST_TAIL_EXCHANGES = 200)` è equivalente al digest completo.** La riga più corta misura 13 caratteri più 1 per l'a capo
(domanda e risposta mai vuote dopo `trimStart`/segnaposto). 200 × 14 = 2.800 > 2.400, quindi `digest` si ferma sempre dentro le ultime 200 righe.
L'ho verificato anche in Python (`digest(head[-200:]) == digest(head)` su entrambe le fixture).

**Casi limite.**
- Chat corta (< 2 scambi, oppure tutto entro 16.000): nessun riassunto e comportamento identico a prima.
- 4.096 orfani: vedi tabella del §1.
- Penultimo scambio > 16.000 caratteri: il ciclo esce alla prima iterazione e `keepFrom = lastIndex`. Il riassunto copre tutto tranne
  l'ultimo, e `foldPoint` restituisce `covered` (resta 1 scambio), quindi nessuna chiamata remota.
- Lingua non `"it"`: `language` arriva fino al builder (`toConversation(..., language)` alla riga 308), etichette inglesi, overhead 20 ≤ 24.
- Turni `untrusted` con `fence`: la domanda incapsulata entra nel digest troncata a 200 caratteri, quindi il tag `<request-…>` può restare
  aperto. È lo stesso testo che produrrebbe il `digest` di ripiego dell'engine. In una domanda non fidata `historyFrame.summary` toglie i
  vecchi sigilli e chiude tutto in `<history-…>`. Non introduce niente di nuovo.

**Prova end-to-end col provider finto.** `FakeModel` è Groq senza catalogo, quindi `historyBudget` = 5.000. Conti esatti:
- Orfani `User`: costo della storia 717 + 5.040 = 5.757 > 5.000, quindi si piega. `fold` = 4.093 (6 scambi) e la richiesta di riepilogo
  misura 14.129 + 554 = **14.683 caratteri**.
- Orfani `Assistant`: 680 + 5.067 = 5.747 > 5.000, `fold` = 4.093 e la richiesta misura 14.071 + 554 = **14.625 caratteri**.

`completeRequests` non è vuota, e la chiamata del router porta solo l'ultima domanda (~1.906 caratteri). La richiesta finale contiene il
prompt di sistema, il riassunto finto, 3 scambi da 1.932 caratteri e la domanda: circa 8–9 mila caratteri, sotto 25.000. `textChatPlan`
carica tutti i turni `done`, quindi 4.097 turni dopo la domanda è coerente. Mi aspetto la prova verde.

## 3. N-a · reflection + constant pool: CHIUSO

- **Reflection.** Il filtro non dipende più da `@Query` (retention `CLASS`, invisibile a runtime). `genericReturnType` intercetta un
  `fun` normale che restituisca l'entità, anche dentro `Flow<…>`/`List<…>`. Per i `suspend` il controllo `Continuation` + nome entità
  intercetta `Continuation<? super AssistImportedThreadEntity>`. `upsert(entity, Continuation<? super Unit>)` non dà un falso positivo,
  perché il parametro con l'entità non contiene «Continuation» e quello con `Continuation` non contiene l'entità. Il ritorno `Object`
  dei `suspend` non contiene il nome. Il controllo su `getMeta` impedisce che la lista vuota passi per caso.
- **Lettore `.class` (JVMS §4.4).** Magic `0xCAFEBABE`, minor/major, `constant_pool_count` con indici da 1 a count-1. Tag e larghezze
  sono corretti: 1 `Utf8` via `readUTF` (lunghezza u2 + UTF-8 modificato, lo stesso formato del class file); 3/4/9/10/11/12/17/18 da
  4 byte; 5/6 da 8 byte con doppio slot; 7/8/16/19/20 da u2; 15 da u1 + u2. Un tag sconosciuto fa fallire la prova invece di saltarla.
- **Fonte delle stringhe.** Il valore di `@Query` resta nel class file come `RuntimeInvisibleAnnotations`, con `const_value_index` verso un
  `CONSTANT_Utf8`. Le concatenazioni Kotlin di costanti si piegano in compilazione, quindi le 4 SELECT del DAO (`getMeta`, `metaByChatId`,
  `metaByOwner`, `turnsSlice`) compaiono intere. L'`_Impl` KSP aggiunge le stesse come `ldc`. `distinct()` porta a 4, quindi `>= 4` torna.
  `INSERT`/`UPDATE` dell'`@Upsert` e le `DELETE` sono scartate dal filtro `startsWith("SELECT ")`.
- **Regex.** Nessun falso positivo: `length(turnsJson)`, `CAST(turnsJson …)` e `substr(turnsJson …)` hanno `(` davanti, non `SELECT`
  né `,`. La regex intercetta `SELECT *`, `SELECT t.*`, `SELECT DISTINCT *`, `SELECT turnsJson`, `, turnsJson` e `` , `turnsJson` ``.
  - *Nota (non bloccante) N4-a:* restano fuori `SELECT CAST(turnsJson AS BLOB)`, `turnsJson || ''` e `tabella.turnsJson`, che leggerebbero
    comunque la colonna intera. È un controllo euristico. Lo segnalo solo per completezza.

## 4. Rafforzamenti e integrità

- **Caso 3 NUL.** `chatBeforeNul` è un `AssistChatEntity` (`data class`), quindi `assertEquals` confronta tutti i campi di `assist_chats`.
  `readTurnsBlob()` legge `CAST(turnsJson AS BLOB)` con `SupportSQLiteDatabase.query(sql, args)`, e `contentEquals` confronta i byte esatti
  della riga (JSON valido + NUL + `junk`, piccola e sotto `CursorWindow`). Chiude la lacuna segnalata da Sol al giro 3.
- **N3-b.** Il KDoc di `TextChatPlan.toConversation` non descrive più la fusione degli orfani. Il KDoc del builder ora dice «i turni Room e
  la fotografia `turnsJson` restano verbatim», che è esatto. È anche sparita la frase «I turni accoppiati di .4c restano identici»,
  e con il pre-digest non è più vera: vedi G4-01.
- `git diff --check 19e2bf0..feab605`: pulito.
- `engine/`: gitlink `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` e checkout identico. `git diff --stat` su `engine` è vuoto.
- Schemi `7..13.json`: blob identici fra `19e2bf0` e `feab605` (13 = `8926aa92…`).
- Nomi `@Test`: l'unico nuovo è `massiveOrphansBoundSummaryRequest` (33). Il più lungo dal brief `fef9ada` resta
  `clearAppHistoryGuardBlocksDuringHistory` (39). Sono tutti sotto 50.

---

## G4-01 (BLOCCANTE) · Il pre-digest cambia anche le chat di testo normali di .4c

`buildTextChatConversation` è l'unico costruttore della `Conversation` per **ogni** chat di testo (`textChatPlan`, riga 568), non solo per
quelle importate. La soglia di 16.000 caratteri è fissa e non dipende dal fornitore. Oltre la soglia gli scambi vecchi diventano un digest
di ≤ 2.400 caratteri. Il digest contiene 200 caratteri di domanda e 400 di risposta per riga, e solo le **ultime ~5–10** righe: i primi
scambi spariscono del tutto. Prima di `feab605` l'engine li mandava interi finché la storia stava nel budget. Se non ci stava, li
riassumeva col modello.

**Scenario concreto (nessun import).** Chat di testo .4c su Gemini o OpenRouter, budget storia 60.000 token:
1. L'utente incolla un testo di 12.000 caratteri e Aria risponde con 4.000.
2. Domanda breve, risposta di 3.000 caratteri.
3. Terza domanda: «e nel secondo paragrafo cosa dice?».

Al terzo turno il penultimo scambio costa 3.224 e il primo 16.024, quindi 19.248 > 16.000. Risultato: `keepFrom = 1` e il primo scambio
diventa la riga «- D: ‹primi 200 caratteri del testo› — R: ‹400 caratteri›». La storia intera vale circa 6.200 token, molto sotto 60.000,
quindi `foldPoint` non riassume niente. Il modello non vede più il testo incollato.
- **Prima:** il testo arrivava intero.
- **Su Groq** (budget 5.000): prima il router-model ne scriveva un riassunto vero, conservando «alla lettera le parti importanti».
  Adesso resta il digest di 200 caratteri.

**Conseguenze.**
- Perdita di contesto visibile all'utente nelle chat lunghe o con testi incollati, che sono il caso d'uso di .4c.
- Violazione del brief (`F19-brief.md:132`: per le coppie complete «comportamento invariato»).
- Il riassunto cambia a ogni domanda, perché `keepFrom` scorre. Il prefisso della richiesta non si ripete più e si perde la cache dei
  fornitori su cui si basa la storia lunga (F9.10e). Prima, sotto budget, il prefisso era stabile.
- Nessuna prova copre il caso: le prove nuove usano solo orfani importati.

**Correzione suggerita** (una delle due, più una prova):
- **(a)** Attivare il pre-digest solo per le chat che hanno un filo importato. Per esempio, `textChatPlan` lo decide con
  `assistImportedThreads().metaByChatId(chatId) != null` e passa un flag al builder. L'`origin` non basta: i turni importati hanno
  `OriginApp` come quelli .4c arrivati dall'app.
- **(b)** Far scattare il pre-digest solo oltre il budget della storia. Per esempio, coprire soltanto la parte più vecchia di
  `historyBudget × 3,5 + MAX_SUMMARY_INPUT_CHARS` caratteri. Così sotto budget non cambia niente, e l'ingresso del riepilogo resta comunque
  limitato a una finestra fissa invece che a 8 MiB.
- **Prova:** chat .4c senza import con 3 coppie (la prima da ~16.000 caratteri), provider finto con catalogo a finestra ampia.
  Attese: `conversation.summary == null` e il testo del primo scambio presente intero nella richiesta `stream`.

`massiveOrphansBoundSummaryRequest` e `massiveOrphanRunStaysBoundedInBudget` restano valide con (a) e anche con (b), purché il limite sia
calibrato sul budget Groq del provider finto.

## Esito

| Punto | Esito |
| --- | --- |
| G3-01 + N3-a (`massiveOrphanRunStaysBoundedInBudget`) | Chiuso: tutte le asserzioni tornano col conto esatto |
| G3-02 Sol (limite all'ingresso del riepilogo + prova e2e) | Chiuso per i fili importati (≤ ~19.000 caratteri rigidi, 14.683/14.625 nella prova) |
| G3-02 Opus / N-a (reflection + constant pool + regex) | Chiuso · nota N4-a non bloccante |
| Caso 3 NUL (`assist_chats` + BLOB esatto), KDoc N3-b | Chiusi |
| `git diff --check`, `engine/` a `5616b73`, schemi 7..13, nomi `@Test` < 50 | Rispettati |
| **G4-01** pre-digest applicato anche alle chat .4c normali | **Bloccante** |

- **Verdetto:** **NON SI UNISCE**. Bloccante G4-01. Nota N4-a.
- **Gradle NV · dispositivo NV.**
