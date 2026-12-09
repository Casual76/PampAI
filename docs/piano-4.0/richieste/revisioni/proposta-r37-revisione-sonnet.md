# Revisione della proposta R37 · taglio «le tre app e l'utente» (Sonnet)

Revisore: Claude Sonnet 5.5, 9/12/2026. Ho letto `proposta-r37-ia.md` (P-31…P-41), i due allegati
(`assist-image-edit.md`, `P-10-trascrizione-lunga.md`) e `decisioni-9-12.md`. Ho confrontato i meccanismi riusati col
codice dell'engine R35 (`D:\t3-worktrees\pampai\f12-6a\engine\`) e con quello di PampAI (`f12-6a\core-assistant\`).
Non ho modificato niente. Non ho letto gli altri verbali della cartella, per restare indipendente.

Come ho guardato: per ognuna delle tre app (Pampa Notes, Fluid Keyboard, MyCloud Gallery) mi sono chiesto «con questo
contratto riesce a fare tutto quello che le decisioni promettono?», poi ho provato i casi che nella vita capitano
(app chiusa a metà, telefono riavviato, PampAI vecchia o assente, nano non installato, quota finita, consenso tolto, due
app insieme) e ho guardato cosa vede e paga l'utente.

**Verdetto: DA CORREGGERE.** Il disegno è buono e quasi tutto regge. C'è **un bloccante** (le immagini di Aria non
possono arrivare alla tastiera con le regole di oggi) e diversi punti **importanti**, soprattutto su costi, scelte che
nessuno mostra, modifiche pagate che si perdono e posti dove il contratto non dice abbastanza all'app. Nessuna delle
decisioni di Alessio è contraddetta in modo diretto; dove un punto le sfiora lo dico.

Gravità: **bloccante** = così com'è non si può realizzare; **importante** = si realizza ma l'app o l'utente si fa male;
**nota** = da sistemare, senza fretta.

---

## 1. Bloccante

### S-1 · Le immagini di Aria non entrano nelle domande della tastiera (bloccante)

**Dove:** P-35 § 1 («gli strumenti delle immagini si danno al modello solo se la domanda ha `accept: true`»), § 6, § 7.

**Problema.** La proposta dà per scontato che basti un campo `images.accept` per far arrivare ad Aria `cerca_immagini`,
`cerca_foto` e `modifica_immagine`. Nel codice di oggi non basta, per tre motivi che stanno uno sopra l'altro:

1. `AiAssistHost.kt:411–414`: `writing || ScopeTools !in entry.scopes -> ToolsNone`. Fluid Keyboard **non ha**
   `ScopeTools` (`AiAssistPolicy.kt:155`, solo `Answer, Rewrite, Translate, Dictate, Chat`), quindi ogni sua domanda
   gira oggi con `tools = none` e nessuno strumento (nemmeno `cerca_web`). D1 («Aria ha sia lo strumento di ricerca web
   sia quello della galleria») non può realizzarsi.
2. `AssistToolTable.admits` (PampAI, `assist/AssistToolTable.kt`): fuori dall'app che chiede passano solo le letture
   remote e i `WebTools` (`cerca_web`, `leggi_pagina`, …), **solo con `tools = caller`** e `allowsNetwork`. `cerca_immagini`
   e `cerca_foto` non sono nell'elenco. `modifica_immagine` costa, dura, chiede conferma: `isRead` è falso, e le
   scritture ammesse sono solo quelle «confermate dell'app che chiede».
3. Se per ripiego si desse alla tastiera `ScopeTools`, la modalità di serie `caller` aprirebbe **anche gli strumenti
   delle altre app collegate**: il contrario di D-25/D-69 della tastiera («gli altri strumenti delle app restano fuori»).

In più la stessa tabella ha una regola esplicita (PA-21, C3): «un'app legge i propri dati, mai … la libreria di un'altra»
(`SourceBridgePolicy.protectedSource`). `cerca_foto` fa leggere la galleria alla tastiera, tramite Aria. Alessio lo ha
deciso (D1, E6), ma l'eccezione va scritta come eccezione, non scoperta in fase di codice.

**Correzione.** Aggiungere a P-35 un paragrafo «Come entrano gli strumenti», con i pezzi dell'engine e di PampAI:
- una modalità nuova nelle regole degli strumenti (per esempio `tools = images`), che l'ospite imposta **solo** per
  un'app con `ScopeImages` e una domanda con `images.accept`, e che ammette **esattamente** i tre strumenti nuovi e il
  web pubblico, non gli strumenti delle altre app né quelli del telefono;
- le righe nuove in `AssistToolTable` per i tre strumenti, con la nota sull'eccezione alla regola della «libreria di
  un'altra app» e il motivo (sì della persona + miniature solo alla tastiera);
- cosa succede con `untrusted` vero (i tre strumenti non entrano mai: sono rete e spesa).

---

## 2. Importanti

### S-2 · Una modifica pagata si perde se l'app muore (importante)

**Dove:** P-31 («il file sparisce … con la morte dell'app che ha chiesto»), A § 3.4 (`image_edit_status` «per riagganciarsi
dopo una morte dell'app»), A prova 32 («morte dell'app: la modifica si ferma, i file spariscono»).

**Problema.** Il contratto dice due cose opposte. Lo stato serve a riagganciarsi dopo la morte dell'app, ma la morte
dell'app cancella il lavoro e il risultato. Il precedente della dettatura va nell'altro verso:
`AiAssistHost.callerGone` (`AiAssistHost.kt:484–490`) lascia **continuare** una dettatura presa («si riprende con
`dictate_status`; la fermano solo l'annullamento, la revoca, il tempo»), proprio perché `spent` non si butta. Una modifica
dura fino a 120 s più coda e conferma, costa, e Gallery può essere uccisa da Android in quel tempo (l'utente apre un'altra
app mentre aspetta). Risultato per l'utente: ha pagato e non ha niente.

**Correzione.** Allineare la modifica alla dettatura: dopo `editing` la morte dell'app **non** annulla; il risultato resta
fino a `expiresInMillis` (5 min) e `image_edit_status(opId)` lo restituisce quando l'app torna. Annullano solo
`image_edit_cancel`, la revoca, il tempo. Prima di `editing` (niente speso) la morte dell'app può ancora cancellare.
Correggere P-31 (elenco «sparisce alla prima di queste cose») e la prova 32.

### S-3 · `modifica_immagine` dentro una domanda: il tempo non basta e può ripetersi (importante)

**Dove:** P-35 § 6; A § 4 («modifica 120 s»).

**Problema.** La domanda di Aria ha un tetto di 120 s in tutto (`AiAssistHost.kt:416`:
`timeoutMillis.coerceIn(min, maxTimeoutMillis = 120_000)`, e `AiAssistLimits.maxTimeoutMillis`). La sola chiamata al
servizio d'immagine può durare 120 s, più i giri del modello prima e dopo. Se il tempo scade a metà, `timeout` arriva con
la modifica già pagata e il risultato perso. Inoltre nessun punto dice quante `modifica_immagine` può chiamare il modello
**in una stessa domanda**: il limite «3 ricerche per domanda» riguarda solo le ricerche. Un modello che insiste potrebbe
ordinare più modifiche a pagamento, ognuna con la sua conferma.

**Correzione.** (a) Dare alle domande con `images.accept` un tetto proprio (per esempio 240 s) che non conta il tempo di
attesa della conferma, o far partire la modifica fuori dalla domanda (lo strumento ritorna subito «avviata», e l'evento
`images` con `source: "edit"` arriva dopo); (b) al più **una** `modifica_immagine` per domanda; (c) il risultato di una
modifica già pagata si tiene 1 ora come le immagini trovate (oggi la foto modificata dura 5 min, § P-31: se l'utente
non tocca subito, si ripaga).

### S-4 · Con gli strumenti montati la risposta non scorre più, e ogni domanda costa di più (importante)

**Dove:** P-35 § 1 e § 7; `AssistExecutor.kt:339` (`val streamText = registry.tools.isEmpty()`).

**Problema.** PampAI fa scorrere il testo «a pezzi» solo se la domanda non ha strumenti; con gli strumenti arriva «solo la
risposta finale, intera» (commento di `AssistExecutor.kt`). La tastiera, per D4 («stesso campo»), manderà
`accept: true` a **ogni** domanda di «Chiedi ad Aria», anche «come si dice grazie in tedesco». Quindi ogni risposta
dell'utente perde lo scorrere, aspetta un giro in più di modello, e paga i gettoni delle descrizioni dei tre strumenti.

**Correzione.** Scrivere nella proposta come si evita: o PampAI fa scorrere anche il testo finale quando gli strumenti
non sono stati chiamati (un solo giro senza chiamate = risposta a pezzi), o la tastiera manda `accept: true` solo quando
la domanda ha l'aria di chiedere un'immagine (decisione della tastiera, con un tasto «Immagini» come ripiego). In ogni
caso gli eventi `tool` (già esistenti sul sink) devono dire «sto cercando immagini…» perché l'utente non guardi uno
schermo fermo per 20 s.

### S-5 · Mancano i blocchi di `assist_scope` per le immagini e per la dettatura a pezzi (importante)

**Dove:** P-35 § 1 e § 9; P-39 § 2.

**Problema.** Per la modifica delle foto c'è un blocco `imageEdit` con `ready`, `reason`, `cost`: l'app può spegnere il
tasto prima. Per le due capacità nuove della tastiera **non c'è niente di simile**:
- `images`: la tastiera non può sapere prima se esiste almeno una fonte (chiave Brave o solo Openverse, galleria
  consentita/bloccata/assente), se il modello di Aria usa gli strumenti, se la modifica è accesa. Lo scopre quando
  l'utente scrive «trovami un faro» e Aria risponde in testo che non può.
- `dictateChunks`: `model_not_installed`, `battery_low`, `device_unsupported` arrivano solo da `dictate_session_open`,
  cioè **quando l'utente preme il microfono**. B10 vuole in «Voce e Aria» un rimando «Installa in PampAI»: la tastiera
  deve poterlo mostrare prima, senza aprire una sessione e senza caricare il modello.

**Correzione.** Aggiungere ad `assist_scope` due blocchi: `images: {version, ready, reason, sources: {web: {ready,
service}, gallery: {ready, reason}}, max, edit: {ready, reason}}` e `dictateChunks: {version, ready, reason, install,
model, clean, rtf}` (con `rtf` quando c'è, per scegliere `targetMillis`). Come per `imageEdit`, nessuna cifra e nessun
nome di chiave.

### S-6 · Troppi fogli di consenso, e uno a metà conversazione (importante)

**Dove:** P-32 § 1 (A3), P-35 § 4 e § 11, P-36, P-40 § 6; codice `AiAssistConsent.kt`.

**Problema.**
1. **Quanti sì.** Il codice oggi ha tre risposte per app (`app`, `page`, `file`: `AiAssistConsentStore`,
   `AiAssistConsentAnswer`, `Choice(allowApp, allowPage, allowFile)`). La proposta ne aggiunge cinque: `image_edit`,
   `transcribe`, `correct`, `images`, e il sì alla galleria. La tastiera potrebbe vedere quattro fogli nei primi giorni
   (app → immagini → modifica → galleria). L'utente li vive come interruzioni a ripetizione.
2. **Il sì alla galleria arriva a metà conversazione** («la prima volta che Aria vuole cercare nella galleria»). La
   tastiera è una tastiera: sopra c'è un'altra app. PampAI deve aprire un foglio da dietro (`AssistConfirmActivity`
   «se si può», se no una notifica: `AssistConfirmationBroker.showFallbackNotification`). Sul telefono, con Android che
   blocca gli avvii dallo sfondo, sarà spesso la notifica.
3. **L'estensione del codice del consenso non è fra i pezzi dell'engine:** `consentIntent(page, file)`
   (`AiAssistClient.kt:711`), `Step.Ask`, `begin(...)`, gli extra dell'Intent, `forget`, `known()`, l'elenco «App che
   usano PampAI». P-32 scrive `needs = [image_edit]`, ma nessun punto dice come l'app chiede quel sì.

**Correzione.** (a) Un foglio solo per capacità «immagini»: `images` + `image_edit` insieme, con la galleria come
interruttore **dentro lo stesso foglio** («Cercare anche nelle tue foto di MyCloud Gallery»), non una domanda a metà
chat; E6 («un sì una volta») resta vera. (b) Il sì del nano per la dettatura va dentro quello della dettatura di oggi
(l'audio resta sul telefono: è un miglioramento di privacy, non serve un sì nuovo). (c) Elencare tra i pezzi dell'engine
`consentIntent(imageEdit, images, transcribe, correct)` e la generalizzazione di `Step.Ask`.

### S-7 · «Conferma se `untrusted` o in secondo piano»: il meccanismo riusato non fa quello (importante)

**Dove:** A § 6.2; P-32 § 1 (A3); P-35 § 6 e prova 9.

**Problema.** A § 6.2 dice che con `untrusted` vero «PampAI chiede la conferma ogni volta con `AssistConfirmActivity` e
l'evento `confirm`». Nel codice il broker fa l'opposto: «una domanda **non fidata non chiede mai niente**: torna
`REJECTED` senza toccare la superficie» (`AssistConfirmationBroker.kt`, punto 1; e `AiAssistToolRules.allowsConfirmations`
= falso se `untrusted`). Inoltre l'attesa del sì (`duringConfirmation`) sta dentro una **domanda con strumenti** e dentro
il tetto di 120 s (`confirmMillis`): per `image_edit`, che non è una domanda, serve una strada nuova. Per l'utente il
rischio è doppio: o una modifica non fidata (testo che non ha scritto lui) parte senza conferma, o viene rifiutata muta.

**Correzione.** Nella proposta: dire che `image_edit` usa un'attesa del sì propria (non quella degli strumenti), e che per
`untrusted` la regola è «conferma sempre», **diversa** dal broker delle scritture; elencare i due pezzi come lavoro
dell'engine/PampAI. Per la tastiera aggiungere: la conferma di una modifica **chiamata da un modello** (S-1) conta come
`untrusted` (l'istruzione non l'ha scritta l'utente in quel momento): confermare sempre, anche se gratuita.

### S-8 · Brave: il «0 $» non è vero per cinque telefoni con una chiave sola (importante)

**Dove:** P-35 § 3, il punto 3 della scelta e l'elenco «una chiave in comune».

**Problema.** E1 vuole «una quota che basti per 5 persone», cioè probabilmente **una chiave in comune**. La proposta dice
che con la chiave in comune «le prime 1.000 passano da Brave e il resto da Openverse: 0 $». Ma poche righe dopo ammette
che «il contatore di ogni PampAI vede solo le sue ricerche», e il tetto di serie è **1.000 per telefono**. Con cinque
telefoni il tetto vero è 5.000 ricerche al mese: 4.000 a pagamento a 0,005 $ = **20 $ al mese** sulla carta
dell'utente che ha messo la chiave. Il costo a sorpresa è proprio quello che la decisione voleva evitare.

**Correzione.** Il tetto di serie per telefono non deve essere 1.000. O (a) 200 al mese di serie (1.000 diviso 5), con il
numero che l'utente alza quando sa di avere una chiave sua; o (b) PampAI chiede «quante persone usano questa chiave?» al
momento di inserirla e divide da sola. Nel foglio «Chiavi» la frase «dividi il tetto» da sola non basta.

### S-9 · L'audio di Notes «per indirizzo stabile» non è un pezzo dell'engine nominato (importante)

**Dove:** P-36 § 9 («Come l'Allegato B»), B § 3.4; P-31; § 3.1 della proposta (tabella delle dipendenze).

**Problema.** Il contratto della trascrizione lunga ha bisogno di una cosa che oggi **non esiste**: un indirizzo per
l'audio che si riapre più volte, con salto nel file (`MediaExtractor` su un M4A con l'indice in fondo) e che sopravvive
alla morte di Notes. Il registro di oggi (`AiAssistAttachmentRegistry`) è tutto il contrario: i gettoni stanno solo in
memoria («spariscono col processo»), si apre **una sola volta** (`entry.state != Offered → FileNotFound`), serve una
**pipe** (`createReliablePipe`), e `grantUriPermission` non regge un riavvio. B § 3.4 lo dice («Va aggiunto»), ma nella
proposta unica questo pezzo non ha una richiesta sua, non è nella tabella delle dipendenze e non è nelle prove di
P-31. P-31 descrive il verso opposto e dice «va solo esposto per i due versi», che è troppo poco anche per quello: i
risultati `ttl` con più aperture e il file vero al posto della pipe sono codice nuovo, non un'esposizione.

Per l'utente: un lavoro in coda dietro un altro (uno solo alla volta in tutta PampAI) aspetta ore; nel frattempo Notes
viene chiusa da Android e l'indirizzo muore. Ogni lavoro in coda finirà in `uri_lost`, e l'utente vedrà «rinnova»
senza capire perché.

**Correzione.** Aggiungere a P-36 (o come P-31b) il pezzo «audio rileggibile»: un provider in «modo file» del lato
cliente, gettone ricreabile da Notes a ogni avvio (con lo stesso `jobId`), con la sua prova (M4A con `moov` in fondo, Notes
uccisa e ripartita, telefono riavviato). In P-31 correggere «va solo esposto» e mettere `ttl` e il file vero fra le novità.
Per la coda: far **preparare l'audio all'accettazione** (taglio in pezzi nel posto di PampAI, costa solo spazio e lo
spazio è già nel conto di `no_space`) invece che al proprio turno, così l'indirizzo serve poco e subito.

### S-10 · Un lavoro fermo tiene occupato l'unico posto, e 7 giorni possono non bastare (importante)

**Dove:** B § 4 («Lavori in tutto: 1 al lavoro in tutta PampAI»; «Vita di un lavoro: 7 giorni dall'accettazione»);
P-36 §§ 5–7.

**Problema.**
1. Se il lavoro in esecuzione va in `paused` per `words_quota`, `waiting_quota`, `budget`, `price_confirm` o per una
   scelta che nessuno ha ancora fatto, il contratto non dice se **lascia il posto**. Se non lo lascia, uno `words_quota`
   aperto per due giorni blocca la lezione di domani di un'altra cartella.
2. «7 giorni dall'accettazione» comprende l'attesa in coda e le pause. Una registrazione di 24 ore sono 86.400 s di
   audio: con qualunque tetto orario/giornaliero basso (il documento stesso, § 5.3 punto 6, dice di non conoscere quelli
   di Groq gratis) il lavoro passa giorni in `waiting_quota`, e può arrivare a `expired` dopo aver speso, con il testo già
   trascritto buttato.

**Correzione.** (a) Scrivere che un lavoro in `paused` per motivo di attesa o di scelta **cede il posto** al lavoro
successivo che può girare; (b) far contare i 7 giorni dall'ultimo avanzamento (non dall'accettazione), oppure
dichiarare in `transcribe_status` una `expiresAt` che si sposta; (c) all'`expired` il testo dei pezzi `done` va
comunque consegnato come risultato parziale (`complete: false`), non cancellato: è già stato pagato.

### S-11 · Il servizio in primo piano dopo un riavvio: nessuno stato per «non posso partire» (importante)

**Dove:** P-36 § 3 (`foreground_not_allowed` è solo un **rifiuto all'accettazione**).

**Problema.** Per `where = device` la proposta riconosce che Android limita l'avvio di un servizio in primo piano dallo
sfondo e che «va provato sul Tab S9». Le strade note (esenzione dalla batteria, avvio al tocco in Notes) coprono solo
l'avvio iniziale. Dopo un riavvio del telefono, o quando WorkManager riprende un lavoro già accettato, **non c'è nessun
tocco dell'utente**: se Android rifiuta il servizio, il lavoro è accettato ma non ha uno stato in cui dirlo. (Il
manifest di PampAI oggi dichiara solo `FOREGROUND_SERVICE_DATA_SYNC`: `core-assistant/src/main/AndroidManifest.xml:6`;
`mediaProcessing` dell'Android 15 va aggiunto.)

**Correzione.** Aggiungere il motivo di pausa `needs_foreground` (o `open_pampai`) con `needsChoice: true` e un modo per
farlo riprendere con un tocco (Notes mostra «Tocca per riprendere», che apre PampAI). E dire cosa fa il lavoro nel
frattempo: sta fermo, non spreca niente, riprende da dove era (i pezzi `done` restano).

### S-12 · Notes non vede le cifre né può stimare prima (importante)

**Dove:** B § 3.7 («Mai cifre: quelle stanno in PampAI»); P-36 § 2 (`cost: free|paid|unknown`); C2, C3, B5.

**Problema.** Le decisioni mettono in PampAI «le chiavi e il registro delle spese» (B5), ma Notes continua ad avere
**tetti per cartella e per lavoro** (`budget.key`, `maxMicros`) e un suo registro (`SpendingLedger`). Da questo contratto
Notes non può:
- sapere **quanto costerà** prima di far partire una registrazione di 20 ore (non c'è un metodo di stima; il foglio
  `price_confirm` esiste solo se il prezzo è sconosciuto e non c'è tetto). Un modello a pagamento con prezzo noto parte
  senza che l'utente veda una cifra, se non c'è un tetto;
- sapere **quanto ha speso** un lavoro o una cartella (la ricevuta ha solo `cost: paid`);
- mostrare «Storia: 1,20 € di 5 €», che è quello che fa oggi;
- convertire il suo tetto: se `currency` del blocco è diversa dalla sua, riceve `budget_invalid` e basta.

L'utente lo vive come «ho dato un tetto a Notes e Notes non sa quanto ho speso». Una spesa propria dell'app, non un
contenuto: non c'è ragione di privacy per nasconderla all'app che l'ha generata.

**Correzione.** (a) `receipt.spentMicros`, `reservedMicros`, `currency` nello stato e nel risultato; (b) un metodo
`transcribe_estimate(durationMillis, where)` che dà `minMicros/maxMicros/unknown`, usato da Notes prima di chiedere
«Trascrivi?»; (c) `budget_invalid` con il campo `expectedCurrency`; (d) un metodo `budget_status(key)` per le cartelle.

### S-13 · «Non chiedere più» + prezzo sconosciuto + nessun tetto = spesa senza limite (importante)

**Dove:** P-36 § 6 (C3).

**Problema.** C3 chiede una volta e poi lascia «Non chiedere più». Il caso scelto per la domanda è proprio quello
**senza tetto** e con **prezzo sconosciuto** (i modelli di trascrizione di OpenRouter non portano il prezzo). Dopo la
casella, ogni lavoro successivo di Notes, anche di 24 ore, parte senza nessun freno e senza nessun foglio. È il
«costo a sorpresa» più grosso della proposta.

**Correzione.** Senza cambiare C3: la casella «Non chiedere più» **mette un tetto**, che l'utente vede e può cambiare
(per esempio «fino a 5 € al mese per Pampa Notes»), e quando il tetto sta per finire PampAI si ferma con `budget`. In
alternativa, il foglio chiede il tetto accanto alla casella.

### S-14 · Le scelte che nessuno mostra (importante)

**Dove:** P-36 § 4 (`ui.choices = app`); C4; B § 3.8 (campanello).

**Problema.** Con `ui.choices = app` PampAI **non mostra niente** e si fida che Notes lo faccia. Ma il campanello è un
broadcast al pacchetto di Notes: non arriva se Notes è stata fermata a forza, e Notes può non aver ancora riaperto il
suo lavoratore. In quel caso la persona non sa che `words_quota` o `price_confirm` la aspettano: il lavoro resta fermo
fino a `expired`, in silenzio. Per `price_confirm` il sì deve comunque stare in PampAI (§ 4): se Notes non lo annuncia,
nessuno lo chiede.

**Correzione.** Un'ancora di sicurezza: se una pausa con `needsChoice` non è stata **letta** da Notes
(`transcribe_status`) entro un tempo (per esempio 30 minuti di telefono acceso), PampAI mostra la sua notifica. È
l'unico caso in cui la decisione «PampAI mostra una notifica solo se l'app non lo fa» ha bisogno di sapere se l'app lo
sta davvero facendo.

### S-15 · Notes toglie le chiavi, poi PampAI può non esserci più (importante)

**Dove:** B § 2 («Il passaggio»: «cancella le sue chiavi solo quando vede PampAI pronta»).

**Problema.** `transcribe.ready` può tornare falso più tardi: l'utente toglie la chiave in PampAI, disinstalla PampAI,
accende «Solo gratuiti» e Groq ha finito la quota, revoca il consenso a Notes. Se Notes ha già cancellato le sue chiavi,
non ha più nessun ripiego: il pulsante «Trascrivi» diventa un muro. Per Notes c'è anche un caso più semplice:
**PampAI non installata o vecchia**, dove B dice solo «Aggiorna PampAI o resta sul vecchio percorso, finché ha le chiavi».

**Correzione.** Scrivere nel contratto che Notes **non cancella mai da sola** le sue chiavi: propone «Usa PampAI e togli
le chiavi da Notes» come scelta dell'utente, e dice cosa succede dopo («Se togli PampAI, dovrai rimettere le chiavi»).
In `transcribe` aggiungere i motivi per cui `ready` è falso (`no_key`, `free_only_blocked`, `consent_missing`) così Notes
dice la cosa giusta.

### S-16 · Modifica con la maschera: l'uscita può superare i 20 MiB e il JPEG si ricomprime (importante)

**Dove:** P-32 § 3 («il risultato ha la misura dell'originale»); A § 4 (byte in uscita 20 MiB).

**Problema.** Con la maschera il risultato torna **alla misura dell'originale**, fino a 12.000 px di lato / 50 MP. Un PNG
di una foto da 12 MP pesa facilmente 20–25 MiB, e uno da 50 MP molte decine: oltre il tetto di uscita. La proposta non dice
cosa fa PampAI: se rifiuta dopo aver speso, l'utente perde i soldi; se passa a JPEG senza dirlo, la promessa dei
«pixel identici fuori dalla maschera» (vera solo per PNG) non regge. Anche per JPEG, la ricomposizione ricodifica **tutta**
la foto: le zone che l'utente non ha toccato subiscono una seconda compressione.

**Correzione.** Dire cosa succede: se il PNG supera il tetto, PampAI esce in JPEG qualità 95 (o in WebP senza perdita) e
lo scrive nella ricevuta (`output.mime` effettivo, `recompressed: true`). Nel blocco `assist_scope.imageEdit` mettere
`maxOutputPixels`, così Gallery avvisa **prima** («foto troppo grande per tenere la maschera: verrà ridotta»). Dire anche
che le modifiche con maschera su JPEG ricodificano tutta l'immagine.

### S-17 · Dettatura a pezzi: regole mancanti per il testo che sostituisce (importante)

**Dove:** P-39 §§ 2–5 e 7.

**Problema.** «Il testo del nano sostituisce quello del telefono per quel pezzo» lascia cinque casi senza regola, e la
tastiera li incontra subito:
1. il pezzo del nano è **vuoto** (rumore, o solo «ehm» con `clean`) mentre il telefono ha sentito parole: vince il
   nano, e le parole spariscono? Il contratto suggerisce di sì;
2. il pezzo è **rumore senza voce**: `SilencePeak = 32` (`AiAssistDictation.kt:105`) intercetta solo silenzio quasi
   digitale. Un pezzo di rumore d'ambiente passa e può tornare con testo inventato (come Whisper nei silenzi), che
   **sostituisce** un testo del telefono giusto («niente»);
3. l'utente ha **modificato a mano** il testo del pezzo nel frattempo: il contratto non dice nulla, e la tastiera non
   ha niente per capire se sostituire (non c'è un `phoneText` da confrontare);
4. nel `done` finale mancano i pezzi `failed`: la tastiera non sa quali pezzi hanno il testo del telefono e quali quello
   del nano per un eventuale «torna al testo del telefono»;
5. conteggio: la sessione resta aperta fino a 60 minuti e conta fra le «domande in corso» (`maxPerApp = 2`,
   `AiAssistLimits`)? Se sì, la tastiera ha un posto solo per «Chiedi ad Aria» e per le modifiche. Il documento non lo dice.

**Correzione.** Aggiungere: (a) `chunk.clean` con `empty: true` quando non c'è voce, e la regola «testo vuoto del nano =
si tiene quello del telefono»; (b) una soglia di rumore migliore del picco (energia sulla finestra, non il solo picco)
oppure `no_speech` come esito; (c) `phoneText` facoltativo nel pezzo, per il confronto; (d) dire che la sessione di
dettatura **non** conta fra le domande in corso, o alzare per la tastiera `maxPerApp` a 3.

---

## 3. Note

### S-18 · La galleria non dà «l'album» e la ricerca per data è solo testo (nota)
P-35 § 4: «lo strumento restituisce … la data e l'album di ognuna». `FluidMediaItem` (`FluidMediaModel.kt:60–74`) ha
`takenAtMillis`, `name`, `description`, **non ha l'album**; la query ha `album` e `text`, **nessun intervallo di date**.
«La foto del cane al mare dell'estate scorsa» dipende da come la galleria capisce il testo (`interpretation`). Togliere
«album» o aggiungerlo al contratto delle sorgenti; dire che la data si cerca scrivendola nel testo.

### S-19 · `source_refused` mette insieme cose diverse (nota)
P-35 § 9: la consegna della galleria può fallire perché la galleria è **bloccata** (`NeedsUnlock`), perché la foto è
**solo sul NAS** e si è fuori casa (`Unreachable`), o perché l'ha **rifiutata** (nascosta). L'utente deve fare tre cose
diverse. Usare `reason`: `locked`, `unreachable`, `refused`, e il testo di Aria deve dire «sblocca la galleria» / «collegati
alla rete di casa» / «questa foto non si può dare».

### S-20 · La ricerca nella galleria si apre a tutte le app firmate Pampa (nota)
`FluidMediaSourceProvider.isCallerAllowed` (`FluidMediaSourceProvider.kt:76`) ammette **qualunque app firmata `pampa.jks`**,
tastiera compresa. Il sì dell'utente (E6) lo applica PampAI, non la galleria: un'altra app firmata potrebbe leggere
la libreria senza passare da PampAI. Chiedere a Gallery, in F12.gallery.7, di sostituirlo con `CallerGuard` che ammette
solo `dev.pampa.pampai`. Anche: `grantUriPermission` delle foto consegnate dura fino al riavvio
(`FluidMediaSourceProvider.kt:41–45`); dire se Gallery le revoca dopo che PampAI ha ricodificato.

### S-21 · Due app insieme: la coda delle modifiche e la conferma (nota)
Una modifica a pagamento aspetta il sì fino a 120 s (`confirmMillis`) e il tempo di richiesta resta fermo. Se il suo
posto è «l'unico in tutto PampAI», la modifica della seconda app resta in coda al massimo 60 s e poi ottiene `busy`
mentre l'utente non ha ancora toccato il foglio della prima. Far prendere il posto **dopo** il sì; o tenere l'attesa in
coda uguale al tempo di conferma.

### S-22 · «Solo gratuiti» è un interruttore solo, e per le foto va spento (nota)
Per E2 le foto restano spente con «Solo gratuiti» acceso, e oggi nessun modello d'immagine è gratuito: con le impostazioni
di serie la modifica non c'è per nessuna app. Per attivarla l'utente deve spegnere l'interruttore **di tutta PampAI**, e
con lui spegne la guardia anche per la trascrizione, per Aria e per i modelli a pagamento di OpenRouter (`AiFreeOnly`
vale per tutto, `keys/AiModelStyle.kt:272`). Non cambia E2, ma il testo di `image_free_only` e il foglio di «Apri
PampAI» devono dire questa conseguenza, o l'utente la scopre dalla spesa.

### S-23 · I codici d'errore nuovi non dicono «cosa fare» (nota)
L'engine ha già `action` (`install`, `update`, `open`: `AiAssistModel.kt:690–692`) e i testi `AiAssistTexts`. I codici
nuovi (`model_not_installed`, `device_unsupported`, `foreground_not_allowed`, `no_space`, `queue_full`, `budget_invalid`,
`image_no_model`, `image_free_only`, `image_no_result`, `misaligned`, `mask_empty`, `mask_size`) vanno elencati con
`action` e frase in italiano e inglese. Esempi: `no_space` = «Libera 300 MB e riprova» (con i MB), `mask_empty` =
«Seleziona qualcosa da cambiare», `queue_full` = «Aspetta che finisca un'altra trascrizione».

### S-24 · Revocare il consenso butta lavoro già pagato, senza avvisare (nota)
B § 5.5 e P-36: la revoca fa `cancelled` / `consent_revoked` e cancella pezzi e risultati. Chi toglie il sì a Notes da
«App che usano PampAI» con un lavoro a metà perde ore di trascrizione. Il foglio di PampAI deve dire «hai 1 lavoro in
corso, già speso 0,80 €: toglierlo lo annulla», e Notes deve ricevere `consent_revoked` col motivo.

### S-25 · Orientamento EXIF e misure dichiarate (nota)
P-32 § 3: le coordinate della maschera sono quelle «della foto come si vede». Ma Gallery toglie gli EXIF **prima** di
offrire la foto (A § 6.4): se toglie anche `Orientation` senza ruotare i pixel, la foto arriva ruotata. Dire nel
contratto: «`width/height` dichiarati sono quelli dopo l'orientamento; PampAI applica l'EXIF prima di confrontare con la
maschera»; mettere la prova con una foto già privata di EXIF.

### S-26 · Correzione di Aria: tetti e visibilità (nota)
P-40 § 2: `segments` ≤ 24.000 caratteri (`maxInputChars`), ma `vocabulary` può pesare fino a 25.600 caratteri (400 × 64) e
`notes` 4.000: la richiesta può superare il tetto prima di aggiungere i segmenti. Dire se il tetto vale per i soli
segmenti. Una lezione di 24 ore sono circa 60 chiamate: la proposta non dà a Notes un modo di stimare il costo
(vedi S-12) né di sapere quante ne restano al minuto.

### S-27 · `language: auto` e lingua del nano (nota)
B § 3.5: `auto` «solo se il blocco dice `auto: true`», ma il blocco di P-36 § 2 non ha quel campo. Col nano la lingua
rilevata **non viene restituita** (P-38 § 1): `languageDetected` sarà sempre falso, e Notes non può scegliere il
vocabolario giusto. Aggiungere `cloud.auto` e `device.auto: false`.

### S-28 · Immagini del web: diritti e inserimento (nota)
P-35: `credit` dice autore e licenza (solo Openverse), e il consenso avvisa dei diritti d'autore. Non dice se la tastiera
**inserisce** il credito con l'immagine quando la licenza lo richiede (CC BY, CC BY-SA). Decisione di prodotto da
scrivere (almeno: «la tastiera mostra il credito sull'etichetta; se la licenza vuole l'attribuzione lo segna e
propone di inserire il testo»). Per le immagini di Brave non c'è nessuna licenza: lo dice l'etichetta.

### S-29 · Il provider dei risultati «girato al contrario» non è solo esposto (nota)
P-31 e A § 3.7: il registro dei file oggi (`AiAssistAttachment.kt:117–332`) copia da una `AiAssistFileSource` su una
pipe, **una volta**. Per P-31 serve `openFile` su un file vero, `once` con la finestra dei 30 s e `ttl` con più aperture,
`getType`, `query` con `OpenableColumns` (che oggi sono volutamente `null`), limiti per voce e per spazio, pulizia
all'avvio. È un componente nuovo; la stima della corsia 1 (§ 3.2) va scritta con questo peso.

### S-30 · Cosa regge davvero (verificato sul codice)
Non sono rilievi; li scrivo perché la proposta li assume e sono giusti:
- **Capacità negoziate con blocco `{"version": 1}` e `KnownVersions`:** `negotiate` fa `offered.intersect(requested)`
  (`AiAssistProtocol.kt:223`), `Agreement.dictate` richiede `dictateVersion in KnownVersions` (`:252`). L'argomento di
  P-39 (capacità separata, le tastiere vecchie non vedono «Aggiorna PampAI») è corretto.
- **Il provider degli allegati:** non esportato, gettone a caso, permesso di sola lettura al solo uid di PampAI, una
  lettura, chiusure attive, `file_sensitive` prima di creare l'indirizzo, niente indirizzi nei registri
  (`AiAssistAttachment.kt:98, 162, 192–197`). Funziona come A e P-39 assumono.
- **I limiti:** `maxPerApp = 2`, `maxTotal = 4`, `startsPerMinute = 30`, `maxTimeoutMillis = 120 s`,
  `confirmMillis = 120 s` (`AiAssistHost.kt:56–76`) coincidono con le citazioni.
- **«Solo gratuiti» vale solo per OpenRouter** (`AiFreeOnly.applies`, `AiModelStyle.kt:293`): la correzione di P-33 per
  Gemini è giustificata. **Il catalogo scarta le immagini e le trascrizioni** (`ModelCatalog.kt:20–21`): giusto.
- **`FluidMediaSourceProvider.isCallerAllowed` per firma:** PampAI può leggere la sorgente di Gallery (vedi S-20 per
  il lato debole).
- **`GroqProvider.SEARCH_MODEL = groq/compound-mini`** (`GroqProvider.kt:68` nella R35): P-41 è corretto.

---

## 4. Per app: cosa manca

**Pampa Notes.** Non riesce ancora a fare tutto con questo contratto: un indirizzo audio che sopravvive (S-9), le cifre e
la stima del costo (S-12), un posto in coda che si libera (S-10), uno stato per «non riesco a far partire il nano» dopo un
riavvio (S-11), la sicurezza contro «nessuno mostra la scelta» (S-14), il ripiego se PampAI sparisce (S-15), e gli errori
con l'azione (S-23). Per la correzione con Aria: S-26, S-27.

**Fluid Keyboard.** Bloccata dal punto S-1. Poi: i blocchi di `assist_scope` (S-5), i consensi in un foglio (S-6), la
risposta che non scorre più (S-4), il tempo della modifica dentro la domanda (S-3), le regole per sostituire il testo
(S-17), la conferma delle modifiche chiamate dal modello (S-7).

**MyCloud Gallery.** Per la modifica: la morte dell'app a metà (S-2), l'uscita troppo grande (S-16), l'orientamento
(S-25), i due posti con la conferma (S-21). Per la ricerca da parte di Aria: l'album che non c'è (S-18), il rifiuto
generico (S-19), il controllo di chi chiama (S-20). Foto nascoste e cassaforte restano al sicuro nella modifica
(`file_sensitive` è nell'app, verificato); nella ricerca il confine è solo il filtro della sorgente di Gallery: nessun
controllo lato PampAI, e il contratto dice che va in F12.gallery.7, che il documento ammette di non aver verificato.

---

## 5. Elenco finale

**Bloccante**
- S-1 · gli strumenti delle immagini non entrano nelle domande della tastiera (`tools = none` per scope, tabella degli strumenti chiusa).

**Importanti**
- S-2 · una modifica pagata si perde se l'app muore (contraddizione tra P-31/prova 32 e `image_edit_status`; la dettatura fa l'opposto).
- S-3 · `modifica_immagine` dentro la domanda: tetto di 120 s, nessun limite per domanda, risultato di 5 min.
- S-4 · con gli strumenti montati la risposta non scorre e ogni domanda costa di più.
- S-5 · mancano i blocchi di `assist_scope` per `images` e `dictateChunks`.
- S-6 · troppi fogli di consenso, il sì alla galleria arriva a metà chat, estensione del consenso non elencata.
- S-7 · conferma per `untrusted`/secondo piano: il broker riusato rifiuta invece di chiedere.
- S-8 · Brave: con una chiave per cinque telefoni il tetto reale è 5.000 e costa fino a 20 $, non 0 $.
- S-9 · l'audio rileggibile e stabile di Notes non è un pezzo dell'engine nominato; il registro è in memoria e a una lettura.
- S-10 · un lavoro fermo tiene il posto unico, e 7 giorni dall'accettazione possono far scadere un lavoro già pagato.
- S-11 · dopo un riavvio il servizio in primo piano può non partire e non c'è uno stato per dirlo.
- S-12 · Notes non vede le cifre né può stimare il costo prima.
- S-13 · «Non chiedere più» con prezzo sconosciuto e senza tetto è una spesa senza limite.
- S-14 · se Notes non mostra la scelta, nessuno la mostra: serve una notifica di sicurezza di PampAI.
- S-15 · Notes toglie le chiavi e poi PampAI può non essere più pronta o installata.
- S-16 · maschera: l'uscita può passare i 20 MiB; il JPEG si ricomprime tutto.
- S-17 · dettatura a pezzi: mancano le regole per testo vuoto, rumore, testo modificato a mano e conteggio sessione.

**Note:** S-18…S-29 (e S-30, ciò che regge).

**Verdetto: DA CORREGGERE.**
