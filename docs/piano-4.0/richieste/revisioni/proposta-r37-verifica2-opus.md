# Verifica della proposta R37 · IA, secondo giro (verbale di Opus)

Verifica indipendente del 9/12/2026 della proposta `proposta-r37-ia.md` (P-31…P-41) e dei suoi allegati
`assist-image-edit.md` (Allegato A) e `P-10-trascrizione-lunga.md` (Allegato B), sul ramo `docs/richieste-r37`, commit
`1a32af0`. Le decisioni di `decisioni-9-12.md` (A…H) le ho prese come vincolo. Non ho modificato la proposta.

**Cosa ho confrontato:**

- i verbali del giro 1 in `revisioni/` (Opus R-1…R-22, Sonnet S-1…S-30, Notes, Gallery, Keyboard) con il § 7 della
  proposta, riga per riga, e con gli allegati;
- l'engine R36 (`9ef28de4`, `C:\Users\casua\.t3\worktrees\fluid-engine\t3-8663befb`): `AiAssistHost.kt` (`:421`,
  `:493–499`, `:1097–1104`), `AiAssistModel.kt` (`:300–305`, `:688–694`, `:750–758`), `AiAssistPolicy.kt` (`:125–165`),
  `AiAssistAttachment.kt` (`:155–160`, `:385–390`);
- l'engine R35 adottato da PampAI (`D:\t3-worktrees\pampai\f12-6a\engine\`): `AiAssistToolRules.kt` (`:58–73`),
  `ToolCallAssembler.kt` in `engine-ai`;
- PampAI (`D:\t3-worktrees\pampai\f12-6a\`): `AssistToolTable.kt` (`:41`, `:68–81`), `AssistExecutor.kt` (`:176–266`,
  `:337–341`, `:628–676`), `AssistChatStore.kt`, `AssistConfirmationBroker.kt` (`:53–55`, `:122–128`),
  `WebTools.kt`, `BudgetLedger.kt:114`, il manifest di `core-assistant` (`:5–6`, `:34`),
  `AssistantForegroundService.kt`.

**Come stanno i riferimenti al codice.** Quelli nuovi di questo giro tornano: `askV5` con `ToolsNone`
(`AiAssistHost.kt:1101`), il cancello per scope (`:421`), `callerGone` che lascia continuare la dettatura (`:493–498`),
`fileOpenMillis` di serie (`AiAssistAttachment.kt:159`, `:388`), `WebTools` (`AssistToolTable.kt:41`), `admits`
(`:68–81`), lo scorrere solo senza strumenti (`AssistExecutor.kt:339`), il broker che rifiuta i non fidati
(`AssistConfirmationBroker.kt:126–128`), il manifest con il solo `dataSync`. Nessun problema di citazioni: i problemi
sono di disegno, e quasi tutti nelle parti nuove di H2 e H3.

---

## 1. I bloccanti del giro 1

| Rilievo | Chiuso? | Dove l'ho visto |
|---|---|---|
| **R-1** · la morte dell'app cancella il risultato | **sì nel testo, a metà nel processo** | P-31a ha la tabella per tipo (`transcript` e `edit` non si toccano, `image` e `thumb` sì); A § 3.4, § 3.7, § 4 e prova 32 sono coerenti; P-31a prove 5–7. **Ma** il risultato pagato si perde alla morte di PampAI, che dopo la morte dell'app è il caso più probabile: vedi **V2-2** |
| **R-2** · la foto letta dopo coda e conferma | **sì** | P-32 § 7 (prima la lettura, poi il sì, poi il posto); A § 3.6 (`receiving` subito dopo `accepted`, prima di `confirm` e `queued`); la maschera letta insieme; prova 11 di P-32. Nel seguito avviato da Aria non c'è un indirizzo dell'app (la foto la prende PampAI), quindi il problema non si pone |
| **S-1** · `tools = keyboard` | **sì** | P-35 § 1: la modalità la mette l'ospite, solo senza `untrusted`, per gruppo (immagini, web), con l'elenco esatto dei 3 + 5 strumenti, l'eccezione a PA-21 scritta, nient'altro (altre app, telefono, memoria); prova 16. Due dettagli da aggiungere sono in **V2-3** (`allowsActions` oggi sarebbe vero; l'app non deve poter chiedere la modalità) |

## 2. Gli importanti del giro 1: il § 7 dice «fatto», è vero?

Ne ho controllati 26, scegliendo quelli che toccano soldi, dati personali o il pezzo comune.

| Rilievo | Esito della verifica |
|---|---|
| R-3 · Brave, chiave in comune | **vero**: G1, i due presidi, la frase in «Chiavi»; i conti della tabella (2,50 $, 20 $) tornano. Una nota sul mese in **V2-12** |
| R-4 · «Solo gratuiti» aggirato dalla fatturazione | **vero in parte**: la regola G3 c'è, ma la domanda «non so» non ha uno stato (**V2-5**) |
| R-5 · prezzo sconosciuto con un tetto | **vero**: salto dei servizi, `price_unknown_with_cap`, prova 12. Il «rende usabile OpenRouter» è circolare (**V2-13**) |
| R-6 · `modifica_immagine` non fidata | **cambiato da H2**: recinto, una per domanda, id per pacchetto ci sono; la regola «toccata» che lo sostituisce non regge (**V2-1**) |
| R-7 · primo piano per il nano | **vero**: `waiting_foreground`, giri senza primo piano, `onTimeout`, `device_time_limit` all'apertura, il permesso `mediaProcessing`; prova 15 |
| R-8 · taglio della R37 | **vero**: P-38a coi criteri scritti prima, P-38b, P-36a/b, H1 |
| R-9 · cosa esce dalla galleria | **vero**: niente album, date e id opachi, il testo del sì dice della modifica, il permesso della consegna detto |
| R-10 · `ui.choices = app` senza notifiche | **vero nella proposta, non nell'Allegato B**, che dice ancora «campanello facoltativo» (**V2-7**) |
| S-2 · modifica persa alla morte dell'app | come R-1 (**V2-2**) |
| S-3 · tempo e ripetizioni della modifica nella domanda | **vero**: lavoro asincrono, una per domanda, un'ora. Il percorso nuovo ha però dei buchi suoi (**V2-3**) |
| S-4 · la risposta non scorre | **vero**: scorre se il giro non chiama strumenti; `ToolCallAssembler` esiste in `engine-ai`; prova 17 |
| S-5 · blocchi di `assist_scope` | **vero**: `images`, `web`, `dictateChunks` |
| S-6 · troppi fogli | **vero**, ma il consenso generalizzato è messo nella corsia sbagliata (**V2-6**) |
| S-7 · il broker rifiuta | **vero**: attesa propria, `untrusted` chiede sempre (P-32 § 7, A § 6.2) |
| S-9 · audio rileggibile | **vero**: P-31b, preparazione all'accettazione (B § 5.2), § 3.1 |
| S-10 · posto e 7 giorni | **vero** in P-36 § 10 e B § 4; una prova di B è rimasta vecchia (**V2-7**) |
| S-11 · ripresa dopo un riavvio | **vero** (come R-7) |
| S-12 · le cifre per Notes | **vero**: `spentMicros`, `transcribe_estimate`, `budget_status`, `expectedCurrency` |
| S-14 · scelte che nessuno mostra | **vero**: la riserva dopo un'ora di schermo acceso, prova 14 |
| S-15 · Notes toglie le chiavi | **vero**: mai da sola, `transcribe.reason` |
| S-16 · uscita oltre i 20 MiB | **vero**: JPEG 95 con `recompressed`, `maxOutputPixels` |
| S-17 · testo che sostituisce | **vero**: `empty`, rilevatore di voce, `failed` in `session_done`, fuori da `maxPerApp`; `phoneText` non accolto con un motivo che regge |
| Gallery 1, 2, 3 · Nascosti, AppLock, EXIF | **vero**: A § 6.4, P-32 § 9 |
| Keyboard · `words` e tempi di sessione | **vero**: P-39 § 2, prova 12 |
| Notes 1 · `mode` di serie | **vero in P-36 § 2**; l'esempio di B § 3.5 ha ancora `verbatim` (**V2-7**) |
| Notes 3 · riprese senza tocco | **vero** |

---

## 3. Rilievi

### V2-1 · **bloccante** · P-35 § 1 e § 6: la regola «toccata» o spegne H2 nel caso normale, o lascia un buco

**Il punto.** P-35 § 1 (righe 611–623) dice che sono contenuti non fidati anche «i titoli, i siti e gli autori di
`cerca_immagini`», e che una domanda è «toccata» appena un contenuto del web entra «in questo giro, o nella storia della
chat di testo». In una domanda toccata `modifica_immagine` chiede sempre il sì (§ 6, riga 866).

**Il problema.** Il caso normale di H2 è: «trovami un faro al tramonto» (D1: di serie sul web) e poi «rendilo in bianco e
nero». Il testo si può leggere in due modi, tutti e due sbagliati:

1. **la storia conta.** Il primo turno ha chiamato `cerca_immagini`, quindi è toccato; il seguito ha quel turno nella
   storia, quindi è toccato anche lui, e la modifica **chiede sempre il sì**. È il contrario di H2 («di base non starei a
   chiedere») proprio nel caso di serie. La prova 23 («una modifica a pagamento di un seguito parte senza il sì») passa
   solo con una foto della galleria;
2. **la storia non conta.** In PampAI la storia di una chat di testo è fatta solo di domanda e risposta
   (`AssistExecutor.saveTextTurn`, `AssistExecutor.kt:628–676`; `AssistChatTurnEntity(question, answer, untrusted,
   fence)`): i risultati degli strumenti non ci sono, e oggi non c'è nessun segno «toccata». Allora una pagina letta
   con `leggi_pagina` al turno 1 può far scrivere ad Aria, nella risposta, un'istruzione che al turno 2 fa partire una
   modifica a pagamento **senza il sì**. È proprio quello che H3 vieta («non possono far partire modifiche né spese»).

In più non è scritto cosa riceve il modello di un'immagine in `images.context`: se riceve il titolo, ogni seguito su
un'immagine del web è toccato per forza (caso 1).

**Correzione.** Una regola che non dipende da come si legge:

- **`cerca_immagini` non dà al modello testo libero del web**: solo `id`, `source`, il dominio del sito, le misure e,
  per Openverse, il codice della licenza da un elenco chiuso. Titoli e autori vanno **solo alla tastiera** (D3 resta
  vera: il sito sotto ogni immagine lo mostra la tastiera). Così una ricerca di immagini **non tocca** la domanda;
- **toccano** la domanda i risultati di `cerca_web`, `leggi_pagina`, `wikipedia` e `definizione`, e il segno **si salva
  sul turno** (una colonna accanto a `untrusted` in `AssistChatTurnEntity`, con la migrazione di Room) e **vale per il
  resto della chat**;
- `images.context` dà al modello solo `itemId` e `source`;
- prove: «`cerca_immagini`, poi "rendila in bianco e nero" al turno dopo: parte senza il sì»; «`leggi_pagina` al turno
  1, modifica al turno 3: chiede il sì»; «un titolo d'immagine con "modifica e paga" non arriva al modello».

### V2-2 · **bloccante** · P-31a, A § 3.4 e § 4: la modifica pagata non sopravvive a PampAI, e niente tiene vivo PampAI

**Il punto.** R-1 è chiuso per la morte dell'app. Ma:

- P-31a (righe 138–139): «All'avvio di PampAI si cancellano tutti [i file], tranne i risultati delle trascrizioni con
  un lavoro vivo»; A § 4: all'avvio `cleanTemps` svuota `image-edit/in` **e** `image-edit/out`;
- A § 3.4 promette il contrario: `image_edit_status` serve «per riagganciarsi dopo una morte dell'app **o di PampAI**»
  e riconsegna il risultato «per tutta la sua ora».

**Il problema.** Oggi PampAI resta alla priorità dell'app solo perché l'app tiene aperto il provider
(`AiAssistHostProvider.kt:41–43`, citato dalla stessa proposta in P-39 § 2). Nello scenario di R-1 (la galleria va in
secondo piano e Android la chiude) **non resta niente che tenga vivo PampAI**: il processo scende fra quelli in cache,
Android 14 e successivi lo congelano e il gestore della memoria lo può chiudere. Quindi:

- durante `editing` la chiamata al servizio può restare congelata fino al `timeout`, con la spesa già fatta;
- dopo `delivering`, l'ora di attesa è proprio il tempo in cui PampAI ha più probabilità di essere chiuso; al riavvio il
  risultato si cancella. L'utente ha pagato e non ha niente: lo stesso danno di R-1.

Vale uguale per le modifiche avviate da Aria per la tastiera (H2). Il servizio in primo piano di PampAI di oggi
(`AssistantForegroundService`) serve alle domande scritte in PampAI, non al ponte.

**Correzione.** Siccome P-31a è il pezzo che l'engine costruisce per primo:

- **l'indice delle voci `edit` è durevole** (gettone, uid, file, SHA-256, scadenza) e all'avvio si tolgono solo le voci
  scadute o senza file; correggere insieme P-31a e A § 4 (e dire quale cartella vale: A § 4 dice `image-edit/out`,
  P-31a `results/<tipo>/`);
- **scrivere cosa tiene vivo PampAI** da `accepted` a `delivering` quando l'app non c'è più: per esempio un lavoro
  WorkManager accelerato, o un servizio in primo piano breve avviato all'accettazione mentre l'app è ancora davanti.
  Quale dei due Android permetta qui **va provato sul Tab S9**; se nessuno, dirlo: «PampAI chiusa durante `editing` dà
  `interrupted` con `spent: true`», e la ricevuta lo dice;
- prove: «galleria chiusa durante `editing` e PampAI in cache: la modifica finisce»; «PampAI chiusa dopo `delivering`:
  entro l'ora `image_edit_status` riconsegna».

### V2-3 · **importante** · P-35 § 6 (H2): la modifica avviata da Aria non ha il suo pezzo, e il suo `opId` si può perdere

**Il problema.**

- **Manca il pezzo d'ingresso.** L'Allegato A descrive solo l'`image_edit` chiesto dall'app: indirizzo `ai.attach`,
  `opId` scelto dall'app, canale di ritorno. Nel seguito di H2 la modifica la avvia PampAI stessa, per conto della
  tastiera, da una foto che ha già, con un `opId` suo e con il motivo della conferma (raffica, toccata, secondo piano).
  Serve un ingresso dell'ospite (per esempio `AiAssistHost.startImageEditFor(caller, source, instruction, origin,
  confirm)`), che il § 3.1 non elenca: c'è solo l'evento `edit_started`.
- **L'`opId` arriva solo con `edit_started`.** Se la tastiera muore o il canale cade prima di quell'evento (la chat
  continua da sola: `callerGone`, `AiAssistHost.kt:496`), la tastiera non sa più l'`opId` e non può chiamare
  `image_edit_status`: la modifica pagata resta orfana per un'ora.
- **I doppioni.** Se la tastiera rimanda la stessa domanda dopo un errore, Aria può avviare una seconda modifica a
  pagamento, senza il sì.
- **La classe dello strumento.** `modifica_immagine` spende e dura: per `AssistToolTable` non è una lettura (`isRead`),
  e non è una scrittura confermata. Va scritto che entra **per nome**, solo nel gruppo immagini di `tools = keyboard`,
  così nessuno la segna come lettura per farla passare.
- **`allowsActions`.** Oggi vale `!untrusted && tools != ToolsNone` (`AiAssistToolRules.kt:64` della R35): con
  `tools = keyboard` sarebbe vero. La proposta dice che resta falso: serve la prova.

**Correzione.** L'ingresso dell'ospite nel § 3.1 (sotto P-32 o P-35); un `opId` **derivato** (dalla chat, dal turno e
da `itemId`), così la stessa domanda rimandata dà `duplicate: true`; l'`opId` salvato col turno della chat (o
`image_edit_status` cercabile per `resultId` e `itemId`), così la tastiera lo ritrova; prove: «tastiera morta prima di
`edit_started`: rinasce e ritrova la modifica», «la stessa domanda rimandata: una modifica sola», «con
`tools = keyboard` `allowsActions` è falso», «un'app che scrive `tools: "keyboard"` nella richiesta non la ottiene».

### V2-4 · **importante** · P-35 § 1 (H3): il testo del campo non rende la domanda «toccata»

**Il problema.** H3 vuole il controllo dei fatti «anche con un messaggio già pronto»: è il chip «Testo del campo»
(`AiAssistField`, il blocco `<field-…>` di `AssistExecutor`). Per la proposta «la domanda dell'utente è fidata», e fra i
contenuti che toccano la domanda il campo non c'è. Ma il campo spesso **non l'ha scritto l'utente**: in un'app di posta
la risposta contiene il messaggio originale citato, e si può incollare qualunque cosa. Quel testo può guidare una
modifica a pagamento senza il sì (se c'è un'immagine in `images.context`) o la ricerca del servizio a pagamento di
`cerca_web` (il plugin di OpenRouter costa a parte).

**Correzione.** Una domanda con il blocco del campo conta come **toccata** per le spese: `modifica_immagine` chiede il
sì, `cerca_web` usa solo il motore pubblico. Il controllo dei fatti funziona uguale, perché non spende. Una prova.

### V2-5 · **importante** · P-36 § 6 (G3): la domanda «non so» non ha uno stato

**Il punto.** G3: con la fatturazione «non so», «per i lavori lunghi PampAI fa la domanda la prima volta». P-36 § 6
dice «un foglio in PampAI all'accettazione del primo lavoro».

**Il problema.** Non c'è scritto cosa fa il lavoro **mentre** il foglio aspetta. Se gira con «la regola di oggi», una
chiave che in realtà ha la fatturazione spende per ore prima della risposta: è proprio il caso di R-4. Il motivo di
pausa non c'è nel § 4, nel § 13 né in B § 3.6; con `ui.choices = app` non è detto chi lo annuncia; non è detto cosa
succede se la risposta è ancora «non so», né se la risposta resta quando l'utente cambia la chiave.

In più tre frasi non dicono la stessa cosa: P-37 punto 3 («passano **solo con una chiave senza fatturazione**») si può
leggere come «solo `free`»; P-33 punto 4 tratta «non so» come «con fatturazione» per le immagini; P-36 § 6 lo tratta
come «la regola di oggi» per la trascrizione. La differenza può essere voluta (le immagini di Gemini non hanno un livello
gratuito), ma va detta.

**Correzione.** Lo stato `paused` / `key_billing` con `needsChoice`, `answerIn: "pampai"` e `confirmUri`, **prima del
primo pezzo** su quella chiave; cede il posto (§ 10); entra nella riserva di un'ora (§ 4); la risposta si salva per
chiave e si azzera con una chiave nuova; un secondo «non so» vale «sì» per i lavori lunghi. Scrivere in P-37 «passano con
una chiave `free` o `unknown`» (se è questo che si vuole) e in P-33 perché «non so» vale «sì». Prova: «chiave Groq "non
so": il lavoro si ferma in `key_billing` senza spendere; dopo "no" riparte».

### V2-6 · **importante** · § 3.2: le corsie non rispettano le dipendenze

**Il problema.** La corsia 2 (P-31b → P-37 → P-36a) deve sbloccare presto Notes e PampAI .5. Ma P-36a ha bisogno di:

- **P-31a**, perché il JSON della trascrizione passa dal provider dei risultati (lo dice la tabella del § 3.1);
- **il consenso generalizzato** (`consentIntent(needs)` con le risposte nuove `transcribe` e `correct`: B § 8.3, P-40
  § 6), che P-32 § 10 e il § 3.1 mettono **dentro P-32**, cioè nella corsia 3, la più lunga.

Così Notes aspetterebbe la corsia delle immagini, o l'engine costruirebbe il consenso due volte. Allo stesso modo P-33 e
P-37 cambiano tutte e due `AiFreeOnly` con lo stato della fatturazione delle chiavi (G3), in due corsie diverse.

**Correzione.** Un pezzo comune in testa a tutte e due le corsie: **P-31a più il consenso generalizzato** (per esempio
P-31c), e lo stato della chiave in `AiFreeOnly` come pezzo unico che P-33 e P-37 usano. Aggiornare il § 3.1 (P-36a, P-40
e P-35 dipendono dal consenso generalizzato) e il § 3.2.

### V2-7 · **importante** · Allegato B: non segue le correzioni di R-10, R-20 e S-10

La proposta dice che «il contratto completo è l'Allegato B»: l'engine leggerà i dettagli da lì. Ma lì:

- B § 3.8: «**Il campanello (facoltativo)**», e la sua lista di pause non ha `waiting_foreground`,
  `device_time_limit`, `charge_unresolved`. P-36 § 4 lo vuole **obbligatorio** con `ui.choices = app` (R-10);
- B § 3.5, l'esempio della richiesta di Notes: `"ui": {"choices": "app"}` **senza `bell`** (per P-36 § 2 diventa
  `pampai`) e `"mode": "verbatim"` (Notes manda `clean`, rilievo Notes 1);
- B § 3.6: `needsChoice` solo per tre pause; P-36 § 4 ci mette anche `waiting_foreground` e `device_time_limit`;
- B § 3.5, i rifiuti: manca `price_unknown_with_cap` (P-36 § 13);
- B § 7.2 (riga 583) e la prova della riga 769: `onWordsQuota = continue`; R-20 ha deciso un nome solo,
  `continue_without_words`;
- B § 10 (riga 746): «Lavoro oltre i 7 giorni → `expired`, file cancellati», contro B § 4 (risultato parziale, S-10);
- B § 10 (riga 784): «le prove complete sono nella proposta, P-36 § 10»: sono al § 15;
- B § 3.7: «Il risultato parziale (facoltativo) … Se costa troppo, si rimanda alla versione 2»: è una domanda aperta
  travestita. Decidere se `transcribe_status(partial = true)` è nella v1 o no.

**Correzione.** Allineare B su questi otto punti.

### V2-8 · **nota** · Allegato A: tre righe rimaste indietro

- A § 2, la tabella dei pezzi dell'engine: «`ScopeImageEdit` … nella voce di MyCloud Gallery». Manca Fluid Keyboard
  (P-32 § 2, A8);
- A § 9: la tabella delle decisioni non ha H2, che cambia la conferma per la tastiera;
- A § 4 e P-31a mettono il risultato in due cartelle diverse (vedi V2-2).

### V2-9 · **nota** · H2: il prezzo sconosciuto e il tetto, per la tastiera

H2 dice «nemmeno coi modelli a pagamento». Non dice cosa vale con `cost = unknown` (i prezzi variabili `-1` di
OpenRouter): così la tastiera spende una cifra che nessuno conosce, senza foglio, mentre per la trascrizione C3 chiede
sempre in questo caso. E con un tetto in denaro il registro rifiuta il prezzo sconosciuto (`BudgetLedger.kt:114`): con
quale codice finisce la modifica? Consiglio: con `unknown` la tastiera chiede il sì (come C3); se Alessio vuole H2 anche
lì, scriverlo. Con un tetto: `price_unknown_with_cap` anche per le immagini. P-33 punto 4 («"non so" … chiede il sì»)
va scritto «per MyCloud Gallery». Il foglio della tastiera deve dire chiaro che le modifiche partono senza chiedere e
quanto costa circa una modifica col modello scelto.

### V2-10 · **nota** · H2: il «secondo piano» è aperto di serie

`AiAssistOrigin.of` dà `foreground` quando il campo manca (`AiAssistModel.kt:300–305`, R36). Per le modifiche della
tastiera senza il sì conviene il contrario: **senza `origin` esplicito vale `background`** (chiede). Una prova. Poi
allineare la regola: P-35 § 6 dice «un tocco in "Chiedi ad Aria"», P-32 § 7 e A § 6.2 contano anche il tasto «Modifica».

### V2-11 · **nota** · H3: i limiti della ricerca web di testo

- «Ricerche per app: 20 al minuto, 200 al giorno» (P-35 § 8) non dice se comprende `cerca_web` e `leggi_pagina`.
  `cerca_web` passa prima dalla ricerca del servizio, che può costare (OpenRouter circa 7 $ ogni 1.000, P-35 § 3): dare
  agli strumenti web di testo un tetto per app al giorno, scritto;
- «se quella costa» (P-35 § 1) va reso una regola per servizio: OpenRouter sempre; Gemini secondo la fatturazione della
  chiave (G3); Groq secondo P-41;
- in una domanda toccata `cerca_immagini` usa Brave «dentro il tetto del mese». Se l'utente ha alzato il tetto oltre i
  crediti gratuiti, le ricerche oltre i 1.000 costano: in una domanda toccata Brave solo dentro i 1.000 gratuiti.

### V2-12 · **nota** · G1: il mese di Brave e il mese di PampAI

Il contatore di PampAI riparte «il primo del mese», i crediti di Brave forse seguono il ciclo dell'abbonamento (non
verificato, § 5.3 punto 8). Con un ciclo che parte il 15, 1.000 ricerche dal 15 al 31 e 1.000 dall'1 al 14 stanno nello
stesso mese di Brave: 5 $. E il tetto di serie è uguale ai crediti, senza margine. Consiglio: tetto di serie 900, oppure
il giorno di ripartenza scelto in «Chiavi», finché le intestazioni non danno il numero vero.

### V2-13 · **nota** · G2 e R-5: cosa vuol dire «prezzo noto»

- P-37 punto 4: dopo il primo pezzo `usage.cost` rende il prezzo «noto». Allora per quel modello C3 non chiede più, con
  o senza «Non chiedere più»: C3 chiede solo fino al primo uso. Se è voluto, scriverlo, e dirlo nel foglio di G2;
- con un tetto i modelli senza prezzo si saltano (R-5), quindi non arrivano mai al primo pezzo: la frase «dopo il primo
  pezzo il prezzo diventa noto» rende usabile la suite di OpenRouter **solo** se il prezzo c'è in `/api/v1/models`, o se
  il modello è già stato usato senza tetto. Scriverlo così;
- se un servizio non restituisce `usage.cost`, la riga di G2 «spesa del mese» cosa mostra? Scriverlo («non nota»).

### V2-14 · **nota** · H1: un sì su un solo telefono

H1 accetta il nano se regge sul Tab S9 **o** sul Galaxy S25. Se regge solo sul S25, il Tab S9 e gli altri telefoni
hanno bisogno di un cancello con le stesse soglie: oggi P-39 § 3 rifiuta solo con un fattore ≥ 1, mentre il criterio è
≤ 0,2, e con `targetMillis` tenuto a 6 s un fattore di 0,5 dà l'ultimo pezzo dopo 3 s. Scrivere: `dictateChunks.ready`
falso con `device_unsupported` se `LocalSpeechBenchmark` misura oltre la soglia di P-38a; per P-36b una soglia propria,
più larga.

### V2-15 · **nota** · Domande aperte travestite

- P-41: «passare a `browser_search` … **o** togliere la ricerca via Groq». Sceglierne una;
- B § 3.7, il risultato parziale facoltativo (in V2-7).

Il resto del § 5.3 sono verifiche da fare, non decisioni: va bene così.

### V2-16 · **nota** · P-31a: 64 voci tutte non togliibili

Se un'app ha 64 voci vive che non si tolgono mai (trascrizioni non rilasciate per 7 giorni, modifiche nella loro ora),
cosa succede alla 65ª? Scrivere: `no_space` (o `queue_full` per un lavoro nuovo), come per lo spazio.

---

## 4. Coerenza globale

- **Nomi e numeri.** Tornano fra le sezioni: gli otto strumenti, `battery`, `continue_without_words` nella proposta,
  `waiting_foreground`, le scadenze (un'ora per `edit` in P-31a, A § 3.3, § 3.7 e § 4), i limiti di A5, i conti di Brave.
  Le eccezioni sono nell'Allegato B (V2-7), nell'Allegato A (V2-8) e nella regola del tocco (V2-10).
- **L'ordine della R37.** Il § 3.1 ha le dipendenze giuste riga per riga; il § 3.2 le perde nelle corsie (V2-6).
- **Domande aperte.** Il § 4.3 dice «nessuna»: restano le due di V2-15 e quella di V2-9, che è di Alessio (il prezzo
  sconosciuto per la tastiera).

---

## 5. Verdetto

**DA CORREGGERE.** Due bloccanti, piccoli da sistemare ma da fare prima di mandarla all'engine:

- **V2-1** · la regola «toccata» o spegne H2 nel caso di serie (seguito su un'immagine del web), o lascia passare una
  modifica pagata guidata da una pagina letta al turno prima.
- **V2-2** · la modifica pagata non sopravvive alla morte di PampAI (l'avvio la cancella) e niente tiene vivo PampAI dopo
  la morte dell'app: R-1 è chiuso solo a metà, nel pezzo comune che l'engine fa per primo.

Importanti, nella stessa passata:

- **V2-3** · la modifica avviata da Aria: manca il suo ingresso nell'engine, l'`opId` si perde, i doppioni pagano due
  volte; `allowsActions` e la modalità chiesta dall'app vanno provati.
- **V2-4** · il testo del campo (un messaggio citato o incollato) non rende la domanda «toccata».
- **V2-5** · G3: la domanda «non so» non ha uno stato, e intanto il lavoro può spendere.
- **V2-6** · le corsie del § 3.2: Notes dipende da P-31a e dal consenso generalizzato, che stanno nella corsia delle
  immagini.
- **V2-7** · l'Allegato B non segue R-10, R-20 e S-10 (campanello facoltativo, esempio senza `bell`, nomi vecchi, una
  prova vecchia, un risultato parziale «facoltativo»).
