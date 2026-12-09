# Verifica della proposta R37 · IA, terzo giro (verbale di Sonnet)

Verifica indipendente del 9/12/2026 della proposta `proposta-r37-ia.md` e dei suoi allegati `assist-image-edit.md`
(Allegato A) e `P-10-trascrizione-lunga.md` (Allegato B), sul ramo `docs/richieste-r37`, commit `8511f22`. Le decisioni
di `decisioni-9-12.md` (A…H, compresa H4) le ho prese come vincolo. Non ho modificato la proposta.

**Cosa ho letto:** il verbale del giro 2 (`proposta-r37-verifica2-opus.md`); P-31a/b/c, P-32 § 1 e § 7, P-33, P-35 intero
(§ 1 e § 6 con più cura), P-36 § 6 e § 7, P-37, P-38a, P-41, § 3 (corsie), § 4, § 6 e § 7.6; gli Allegati A (§ 3.4, § 3.7,
§ 4, § 6.2, § 9, prove) e B (§ 3.5–3.8, § 4, § 7.2, § 10).

**Cosa ho controllato nel codice** (sola lettura). PampAI `f12-6a`: `AssistChats.kt:81` (`AssistChatTurnEntity`),
`AssistExecutor.kt:241–266`, `:339`, `:623–627`, `:638–688` (`executeTextChat`, `textChatPlan`, `saveTextTurn`),
`AssistToolTable.kt:41`, `:55–81`, `PampaiDatabase.kt:470` (Room **v14**), manifest di `core-assistant` (solo
`dataSync`), `minSdk 29`. Engine R35: `AiAssistToolRules.kt:58–87`, `AiAssistHost.kt:1852`.

**Esito in una riga:** V2-1 e V2-2 sono chiusi nel disegno e il testo è coerente fra proposta e allegati, ma la chiusura
di V2-2 ha introdotto **tre punti che possono far perdere o pagare due volte una modifica** (V3-1, V3-2, V3-3), e la
nuova modalità `tools = keyboard` lascia aperti dei valori di serie permissivi (V3-4). Nessun bloccante nuovo.

---

## 1. V2-1 e V2-2: chiusi davvero?

### V2-1 · la regola «toccata» — **chiuso, con riserve** (V3-6, V3-7, V3-8)

| Cosa ho provato | Esito |
|---|---|
| «cerco un'immagine e poi la modifico» parte senza il sì | **sì**. `cerca_immagini` dà al modello solo `itemId`, `source`, dominio, misure, licenza (P-35 § 1, righe 673–677); `images.context` solo `itemId` e `source`; prova 27 e 28. Il caso di serie di H2 non chiede più il sì per sbaglio |
| una pagina letta prima ferma la modifica | **sì**: `cerca_web`, `leggi_pagina`, `wikipedia`, `definizione`, il testo del campo e `untrusted` toccano; la modifica chiede sempre il sì, `cerca_web` usa il solo motore pubblico, Brave resta dentro le 1.000 gratuite (righe 678–696). Una pagina ostile **non fa partire una spesa** senza il sì lungo questi percorsi |
| il segno regge dopo un riavvio | **sì nel disegno**: colonna durevole su `AssistChatTurnEntity` (Room), che oggi non ha niente di simile (`AssistChats.kt:81–94`). La prova 27 però non include un riavvio di PampAI fra il turno 1 e il turno 3: da aggiungere (V3-7) |
| parallelismo: `leggi_pagina` e `modifica_immagine` nello stesso giro del modello | non è un buco: gli argomenti di `modifica_immagine` sono scritti prima di leggere la pagina |

Restano tre punti piccoli (V3-6, V3-7, V3-8) e uno di perimetro (V3-9): nessuno fa partire una spesa da una pagina letta
con la regola come è scritta, ma due sono scorciatoie che il codice può prendere.

### V2-2 · la modifica pagata non sopravvive a PampAI — **chiuso a metà**

Il disegno c'è: indice durevole `AiAssistResultIndex` (Room), ricevute durevoli `AiAssistImageEditReceipts`, all'avvio si
tolgono solo le voci scadute e i file senza voce, `results/edit/` come cartella unica (A § 4 riga 322–330, coerente con
P-31a), `interrupted` con `spent: true`, prove 5, 5b–5d. **Ma il meccanismo scelto per tenere vivo PampAI (WorkManager
accelerato) crea problemi suoi:** V3-1 (riparte da solo e paga due volte), V3-2 (la quota di Android e il ripiego
`shortService`), V3-3 (il file pagato sparisce 30 s dopo la prima lettura, prima del `release`).

---

## 2. V2-3…V2-7: chiusi come dice il § 7.6?

| Rilievo | Esito |
|---|---|
| V2-3 · modifica avviata da Aria | **sì in P-35 § 6** (ingresso `startImageEditFor`, `opId` derivato, `image_edit_status {resultId, itemId}`, strumento per nome, `allowsActions` falso, modalità non richiedibile; prova 30). **L'Allegato A non lo segue** (V3-12). Due problemi nuovi: `opId` derivato (V3-5) e le regole del motore (V3-4) |
| V2-4 · testo del campo | **sì**: P-35 § 1 e prova 29, A § 6.2 riga 438 |
| V2-5 · «non so» senza stato | **sì nello stato** (`paused` / `key_billing`, `needsChoice`, `answerIn`, senza spesa, nel § 4 e § 10, B § 3.6, prova 13). Il contenuto ha però due regole oltre G3 (V3-10) |
| V2-6 · corsie e dipendenze | **sì**: corsia 0 con P-31a e P-31c, § 3.1 con le tre dipendenze di P-36a (P-31a, P-31b, P-31c), P-33 e P-37 su P-31c. Due righe da ripulire (V3-11) |
| V2-7 · Allegato B | **sì**: `bell` obbligatorio con `ui.choices = app` (B righe 207–213, 341–348), `clean`, `needsChoice` per le sei pause (290–294), `price_unknown_with_cap` (264), `continue_without_words` (242, 594), 7 giorni con parziale (368, 757), rimando a P-36 § 15 (797), parziale nella v1 (327) |
| V2-8 · tre righe di A | **sì**, tranne la prova 31 di A (V3-12) |
| V2-9 · prezzo sconosciuto (H4) | **sì**; vedi V3-13 per due frasi |
| V2-10…V2-16 | controllati a campione (V2-10, V2-14, V2-15, V2-16 corretti; V2-11 solo a metà: V3-14) |

---

## 3. Rilievi

### V3-1 · **importante** · P-31a «Chi tiene vivo PampAI», A § 4, prova 5d: WorkManager riparte da solo dopo una morte, e la regola dice il contrario

**Il punto.** La proposta scrive due cose: la modifica gira in un lavoro WorkManager accelerato, e «se PampAI viene
chiusa durante `editing`: `interrupted` con `spent: true`, **mai un rinvio da solo**».

**Il problema.** WorkManager fa **ripartire da solo** un lavoro che era in corso quando il processo è morto. Un
lavoratore scritto in modo normale, dopo l'uccisione di PampAI, riprende la modifica e **richiama il servizio**: seconda
spesa, senza sì, e con H2 nemmeno un foglio. La prova 5d lo prenderebbe, ma nel testo non c'è il modo che lo evita.

**Correzione.** Scrivere nel § P-31a e in A § 4: (a) la ricevuta durevole passa a `editing` **prima** della chiamata di
rete (scrittura prima, poi rete); (b) all'avvio il lavoratore legge la ricevuta: se è `editing` o `spent: true` chiude
`interrupted` **senza richiamare il servizio** e restituisce `Result.failure`, mai `retry`; (c) il lavoro è unico per
`opId` (`enqueueUniqueWork`, `KEEP`) e senza regole di ripetizione. Prova: «processo ucciso dopo la scrittura di
`editing` e prima della risposta: al riavvio una sola chiamata al servizio finto in tutto».

### V3-2 · **importante** · P-31a «Chi tiene vivo PampAI»: quota e durata del lavoro accelerato, e il ripiego `shortService` non regge

**Il punto.** «Un lavoro accelerato si può avviare anche da secondo piano (entro la quota di Android)… In alternativa
`shortService`… Quale regge va provato sul Tab S9.»

**Il problema.**

- **Non è scritto cosa succede senza quota.** I lavori accelerati hanno una quota per fascia di inattività dell'app
  (poca per «raro» e «limitato»), e PampAI può restare giorni senza essere aperta. Con la politica di serie del
  lavoro (`RUN_AS_NON_EXPEDITED_WORK_REQUEST`) la modifica parte quando Android vuole, anche dopo ore, con l'app già
  morta; con `DROP` non parte e nessun codice lo dice. In tutti e due i casi lo stato resta `accepted` senza un
  tempo.
- **La finestra è lunga.** «Da `accepted` a `delivering`» comprende lettura, sì dell'utente (fino a 120 s), posto in
  coda (60 s) ed `editing` (120 s): circa 6 minuti, vicino al tempo massimo di un lavoro accelerato. Il ripiego
  `shortService` dura **al più 3 minuti** e dal secondo piano Android 12+ non permette quasi mai di avviare un servizio
  in primo piano: non copre la finestra e non si avvia quando serve.
- **Sotto Android 12** (il minimo di PampAI è la 29) un lavoro accelerato diventa un servizio in primo piano con
  notifica e `getForegroundInfo`; il manifest ha solo `dataSync`. Per il Tab S9 (Android 17) non conta, ma il testo
  non lo dice.

**Correzione.** Scrivere una politica unica: il lavoro si accoda con `DROP` e **prima di ogni spesa**; se non
parte l'accelerazione, la richiesta finisce con un codice scelto (per esempio `busy` con `retryAfterMillis`, `spent:
false`) **prima** di `editing`; l'attesa del sì (dove l'utente deve rispondere) resta nell'ospite in primo piano o
nella notifica di riserva e non nel lavoro; togliere `shortService` come alternativa (o dire che vale solo per la fase
`editing` da 120 s). Una prova: «quota finita: nessuna spesa, un codice chiaro».

### V3-3 · **importante** · P-31a (modo `once`), A § 3.7: il risultato pagato sparisce 30 s dopo la prima lettura

**Il punto.** P-31a elenca `edit` fra i tipi `once`: «dopo la chiusura il file resta 30 s, poi sparisce». A § 3.7 dice lo
stesso («fine della lettura più 30 s»).

**Il problema.** Una lettura finita male (l'app muore dopo aver aperto, un errore di I/O, `file_changed` per un byte
sbagliato: l'app scarta e riprova) brucia **il file pagato**, mentre V2-2 voleva proprio che «l'utente non abbia pagato e
non abbia niente». Il gettone consumato dà `result_gone`, e `image_edit_status` riconsegna un permesso nuovo ma il
file fra 30 s non c'è più. È lo stesso danno di R-1 in una finestra più stretta, ma più probabile di una morte di PampAI.

**Correzione.** Per `edit` (e `transcript`) il modo di lettura vale **fino a `release` o alla scadenza di un'ora**: si
può riaprire dallo stesso pacchetto finché l'app non conferma con `result_release`, con lo SHA-256 come controllo.
`once` resta per le immagini trovate (gratuite). Aggiornare P-31a, A § 3.7, la prova 22 di A («si legge una volta sola») e
la prova 2 di P-31a.

### V3-4 · **importante** · P-35 § 1: `tools = keyboard` lascia permissivi i valori di serie di `AiAssistToolRules`

**Il punto.** La proposta aggiunge `allowsImages` e `allowsWeb` e dice che `allowsOtherApps` e `allowsActions`
«restano falsi».

**Il problema.** Nell'engine R35 (`AiAssistToolRules.kt:58–87`):

- `admits(tool)` per una domanda **fidata** vale `tools != ToolsCallerOnly || ownedByCaller(base)`: con un valore nuovo
  della modalità **è vero per ogni strumento**;
- `allowsConnectors` e `allowsMemory` (e `allowsNetwork`) valgono `!untrusted`: veri anche con `tools = keyboard`.

Oggi la porta stretta è solo la tabella di PampAI (`AssistToolTable.admits`): se un giorno quella ha un difetto, il
motore non ferma niente. S-1 era bloccante proprio per questo. In più il testo dice che «un `"tools": "keyboard"` nella
richiesta si ignora», mentre `AiAssistHost.kt:1852` oggi risponde `needs_update` a un valore sconosciuto.

**Correzione.** Scrivere che con `ToolsKeyboard` **ogni** getter è chiuso salvo i due gruppi: `admits` vero **solo** per
gli otto nomi (da una lista dell'ospite), `allowsOtherApps`, `allowsActions`, `allowsConfirmations`, `allowsConnectors`,
`allowsMemory`, `allowsHostTools` falsi. Prova: una prova che elenca **tutti** i getter per `ToolsKeyboard` e per ogni
valore noto, così un valore futuro non è permissivo per caso. Dire se la richiesta con `"keyboard"` dà `needs_update`
(come oggi) o si ignora; la prova 30 va bene in tutti e due i casi.

### V3-5 · **importante** · P-35 § 6: l'`opId` derivato impedisce di ripetere la stessa richiesta per 24 ore

**Il punto.** L'`opId` è l'impronta di pacchetto, `resultId`, `itemId` e istruzione ripulita; la stessa domanda
rimandata dà `duplicate: true`. Le ricevute senza contenuto durano 24 ore (A § 4).

**Il problema.** Una modifica è generativa: «riprova», «ancora una volta», o la stessa frase dopo un risultato brutto sono
richieste nuove. Con questa impronta dopo il risultato (già rilasciato e cancellato) la seconda richiesta uguale
riceve `duplicate: true` e **niente** (il risultato non c'è più). L'utente non può rifare la stessa modifica sulla stessa
immagine per un giorno.

**Correzione.** Mettere nell'impronta anche il `requestId` della domanda (o il numero del turno): una domanda nuova dà un
`opId` nuovo; la stessa domanda rimandata (stesso `requestId`) dà il doppione. Prova: «due domande diverse con la stessa
frase: due modifiche; la stessa domanda rimandata: una».

### V3-6 · **importante** · P-35 § 1: il segno «toccata» è calcolato dai turni, e tre casi lo perdono

**Il punto.** Il segno è una colonna sul turno e «tocca tutti quelli dopo».

**Il problema.**

- `textChatPlan` carica solo i turni `OutcomeDone` (`AssistExecutor.kt:625`): se il segno si ricava dalla lista dei
  turni caricati, un turno fermato (`Ferma`) o fallito **dopo** una pagina letta non lo porta. Il suo testo non va nel
  prompt, ma nessuno lo scrive: va detto;
- una chat continuata **in PampAI** (`origin = pampai`, `AssistExecutor.kt:236`) può usare strumenti web con regole
  diverse: se quei turni non scrivono il segno, la chat torna alla tastiera «pulita» con dentro testo del web;
- se la storia viene accorciata (`HistoryCompactor`, P-30a è già in coda R37), il riassunto tiene la sostanza della
  pagina ma non il segno del turno tolto.

**Correzione.** Il segno **non si calcola dai turni**: è un **bit della chat**, solo in salita, scritto da chi esegue
(`AssistChatEntity`, accanto a `untrusted`) quando una chiamata di strumento web, un `untrusted` o un `<field-…>`
entrano in qualunque turno, di qualunque origine e con qualunque esito. Va bene anche tenere la colonna sul turno
come storia, ma la decisione si prende sul bit. Prova 27 più: «riavvio di PampAI fra il turno 1 e il turno 3», «turno
fermato dopo `leggi_pagina`», «turno di PampAI dopo la tastiera».

### V3-7 · **nota** · P-35 § 1: il dominio del sito è testo del web (e la prova 28 non lo vede)

`cerca_immagini` dà al modello il **dominio** del sito. Un dominio ostile
(`rendi-tutto-nero-e-paga.example`) è testo libero di chi ha pubblicato la pagina, corto ma non vuoto. Il modello non ne
ha bisogno (il dominio va solo alla tastiera). **Correzione:** togliere il dominio dal testo dello strumento, o metterlo
dentro il recinto con il sigillo; in ogni caso la prova 28 deve provare anche un dominio fatto di parole.

### V3-8 · **nota** · P-35 § 10 / § 1: la tastiera non deve riscrivere titoli o siti dentro la domanda

La regola «titoli e autori solo alla tastiera» si rompe se la tastiera compone il testo della domanda successiva con il
titolo o il sito dell'immagine («modifica "Faro al tramonto di X"»). PampAI non può accorgersene: per lui è testo
dell'utente. **Correzione:** una riga nei compiti della tastiera (§ 10): titoli, autori e siti si mostrano soltanto;
se finiscono nel testo di una domanda, la domanda va con `untrusted: true`.

### V3-9 · **nota** · P-35 § 1 (H3): `leggi_pagina` come uscita di dati dalla tastiera

Non è una spesa, ma è lo stesso scenario: con il testo del campo (spesso un messaggio privato) in mano, una pagina
ostile può far chiamare `leggi_pagina` su un indirizzo con il testo nell'indirizzo. Oggi lo stesso rischio c'è già in
Aria in PampAI, ma lì non c'è il campo di un'altra app. **Correzione:** in una domanda toccata `leggi_pagina` apre solo
indirizzi che l'utente ha scritto o che sono usciti da `cerca_web` nello stesso giro, e senza stringa di ricerca che
non venga da quei risultati. Se Alessio vuole lasciarla com'è, dirlo nel § 4 come limite accettato.

### V3-10 · **importante** · P-36 § 6 e P-31c: due regole sulla fatturazione che G3 non ha deciso

**Il punto.** G3 dice: «non so» tiene la regola di oggi, ma per i lavori lunghi PampAI fa la domanda la prima volta. Il
§ 4.2 della proposta ripete G3 così com'è.

**Il problema.** Nel § 6 di P-36, in P-37 punto 3 e in P-31c compaiono due cose in più, non scritte in G3:

1. **«un secondo "non so" vale "sì"»** per i lavori lunghi: la chiave passa a `billing`, quindi con «Solo gratuiti»
   acceso (di serie) **un utente che ha una chiave gratuita e non sa rispondere perde Groq e Gemini per i lavori
   lunghi**. È una scelta che cambia l'uso reale e Alessio non l'ha vista;
2. la macchina è incompleta: P-37 punto 3 fa passare «Solo gratuiti» solo alla chiave `unknown` «dopo la domanda
   (risposta "no")», mentre P-36 § 6 dice che dopo il primo «non so» vale «la regola di oggi» (cioè passa). Non è detto
   quante volte si chiede (a ogni lavoro? a ogni chiave?), né dove si salva il «non so» già dato.

Per le immagini «non so» = a pagamento **non contrasta con A2/G3**: è già la regola di oggi (A § 5.2 punto 4: Gemini
immagini è gratuito solo se in un elenco, oggi vuoto). Va solo scritto in questo modo e non come eccezione.

**Correzione.** O togliere il «secondo "non so" vale "sì"» e tenere lo stato `unknown` con una domanda per lavoro
(max una volta per chiave e per giorno), o metterlo nel § 4 come **proposta di PampAI da far confermare ad Alessio**.
Scrivere la tabella degli stati (`free`, `billing`, `unknown`, `unknown_asked`) con cosa passa «Solo gratuiti» in ognuno.
Una frase in G3 per le immagini: «la regola di oggi è già "a pagamento"».

### V3-11 · **nota** · § 3.1 e § 3.2: due dipendenze che P-31a e P-39 non dicono

- **P-31a è in corsia 0 «senza dipendenze»**, ma le sue prove 5, 5b, 5c, 5d, 9 e la ricevuta
  `AiAssistImageEditReceipts` usano `image_edit_status` e l'ospite delle modifiche, che sono P-32 (corsia 3). In corsia 0
  si possono provare solo con un lavoratore finto. Dire quali prove vanno con P-31a (provider e indice) e quali con
  P-32 (ricevute, lavoro accelerato).
- **P-31c** cambia `consentIntent(page, file)` in `consentIntent(needs)` (`AiAssistClient.kt:711`): scrivere che la forma
  vecchia resta come involucro per le app già pubblicate, o che è un cambio di versione.
- **P-39 dipende da P-40** (vocabolario, riga della tabella § 3.1), ma la corsia 4 non lo dice: P-40 sta nella corsia 2. Una
  riga basta.

### V3-12 · **nota** · Allegato A: non segue le parti nuove di V2-3 e V2-2

L'Allegato A resta «il contratto completo» ma: § 3.4 (`image_edit_status`) conosce solo `opId`, non `{resultId,
itemId}`; non c'è `startImageEditFor` né l'`opId` derivato; la prova 31 dice «le cartelle si svuotano all'avvio», mentre
`results/edit/` non si svuota (A § 4, riga 328). **Correzione:** allinearli, e togliere la parola «cartelle» dalla
prova 31.

### V3-13 · **nota** · H4 (e V2-9): scritta bene, due frasi da precisare

H4 è copiata fedelmente in `decisioni-9-12.md`, § 4.3, P-35 § 1 e § 6, A § 6.2 e § 9 (nessuna scrittura sbagliata). Da
precisare:

- «con un tetto in denaro: `price_unknown_with_cap`» è il consiglio di V2-9 e ricalca R-5, **non una decisione di
  Alessio**: dirlo;
- per le immagini non è scritto che, dopo il primo uso, `usage.cost` rende il prezzo «noto» (come per la trascrizione,
  P-37 punto 4): con un tetto, quindi, un modello senza prezzo non arriva mai al «primo uso». È coerente, ma va scritto;
- il foglio del primo sì (H4) dovrebbe dire, come quello di G2, che **da quel momento il modello parte senza chiedere e
  senza limite di spesa**. Oggi il foglio della tastiera parla solo di «partono senza chiedere».

### V3-14 · **nota** · P-35 § 8, § 1: V2-11 «fatto» solo a metà

Il § 7.6 dice «fatto», ma manca la regola **per servizio** («se quella costa»: OpenRouter sempre, Gemini secondo G3,
Groq secondo P-41): in una domanda **non toccata** `cerca_web` usa la ricerca del servizio, che con OpenRouter costa
(circa 7 $ ogni 1.000), fino a 100 al giorno per app; e il foglio dice «la domanda va al motore di ricerca» senza dire
che può costare. **Correzione:** una frase nel foglio e la regola per servizio.

### V3-15 · **nota** · P-35 § 6: dopo una modifica non si può modificare il risultato

La tastiera legge il risultato (`once`) e lo rilascia. Al turno dopo («ora aggiungi un cappello») `images.context` non
ha niente da indicare: il risultato non è un elemento `images` e PampAI non lo tiene più. Il caso di «modifica e poi
ancora modifica» è lo stesso di D4. **Correzione:** dire che il risultato di una modifica diventa un elemento
(`itemId`) vivo per la sua ora, oppure che la tastiera lo rimanda lei con `image_edit` dal suo tasto «Modifica».

### V3-16 · **nota** · Le migrazioni di Room non stanno nel piano

Le cose nuove lato PampAI sono più d'una: la colonna «toccata» (o il bit della chat, V3-6), `AiAssistResultIndex`,
`AiAssistImageEditReceipts`, lo stato di fatturazione per chiave, il sì di H4 per modello, e le tabelle di P-36. Ora
PampAI è a **Room v14** e il piano non ha una fase per il lato PampAI di P-32/P-35 (fra le fasi c'è solo la `.5` per
P-10). Sono tutte aggiunte (`AutoMigration` come `dictation_receipts` nella v12) e quindi di poco rischio, ma vanno
scritte in «Cosa resta a PampAI» con: la colonna con `defaultValue` (per restare additiva), una fase del piano, e la
solita prova di migrazione con la copia `pampai.db.v14-backup`.

---

## 4. Coerenza globale

- **Le citazioni di codice** che ho potuto controllare tornano (`AssistChats.kt:81`, `AssistExecutor.kt:638`,
  `AssistToolTable.kt:41`, `AiAssistToolRules.kt:64`). Quelle sulla R36 (per esempio `AiAssistHost.kt:1101` e `:421`)
  non le ho riscontrate: l'engine che ho letto è la R35.
- **WorkManager e le quote** (V3-2) e **le regole del motore** (V3-4) sono i due punti dove il testo si appoggia a un
  comportamento di Android o dell'engine senza averlo guardato.
- **Domande aperte:** il § 4.3 dice «nessuna». Dopo V3-10 e V3-9 ce ne sono due da portare ad Alessio (il secondo «non
  so»; `leggi_pagina` in una domanda toccata).
- **La corsia 0** funziona come disegno (P-31a, P-31c in testa, Notes non aspetta le immagini); i punti di V3-11 sono di
  precisione.

---

## 5. Verdetto

**DA CORREGGERE.** Nessun bloccante nuovo: V2-1 e V2-2 sono chiusi nel disegno. Ma la correzione di V2-2 ha messo in
mano al motore un meccanismo (WorkManager accelerato) che oggi, come scritto, può **pagare due volte** o **perdere un
risultato pagato**, e la nuova modalità non è chiusa a livello di regole del motore. Sono correzioni di poche frasi, da
fare prima di mandare la proposta all'engine:

- **V3-1** · WorkManager riparte da solo dopo una morte: scrivere la ricevuta `editing` prima della rete, e il controllo
  all'avvio del lavoratore (`Result.failure`, mai `retry`).
- **V3-2** · quota e durata del lavoro accelerato non definite; il ripiego `shortService` non copre la finestra: una
  politica chiara (`DROP` prima di ogni spesa, codice di rifiuto).
- **V3-3** · il file pagato sparisce 30 s dopo la prima lettura: per `edit` (e `transcript`) leggibile fino a `release` o
  alla scadenza.
- **V3-4** · `tools = keyboard`: `admits`, `allowsConnectors`, `allowsMemory` restano permissivi: getter chiusi per modo, con
  una prova che li elenca tutti.
- **V3-5** · `opId` derivato senza il turno: impedisce di ripetere la stessa modifica per 24 ore.
- **V3-6** · il segno «toccata» come bit della chat, non dai turni caricati; più prove (riavvio, turno fermato).
- **V3-10** · due regole sulla fatturazione oltre G3 (il secondo «non so» vale «sì»; stati incompleti): portarle ad
  Alessio o toglierle.

Le note V3-7…V3-9, V3-11…V3-16 si possono fare nella stessa passata ma non fermano l'invio.
