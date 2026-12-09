# Esplorazione chat · 03 — Il piano per una chat moderna

> **Versione 2, 9/12/2026 sera**, dopo le due revisioni in `revisioni/`: `03-revisione-opus.md` (fattibilità, sicurezza,
> codice: O-1…O-23) e `03-revisione-sonnet.md` (valore per l'utente: V-1…V-26). Le risposte, una riga per rilievo, sono
> al § 8.
>
> Piano per rendere la chat di PampAI **davvero simile alle app di chat di oggi** (ChatGPT, Claude, Gemini), solo per la
> chat normale: niente agenti attivi 24 ore su 24, niente strumenti di programmazione seri. Parte da due documenti in
> questa cartella: `01-app-di-chat-oggi.md` (cosa fanno le app concorrenti a dicembre 2026) e `02-pampai-e-engine-oggi.md`
> (cosa c'è già in PampAI e nell'engine, e le 10 lacune).
>
> **Quando.** Il piano si scrive ora. Si costruisce **dopo la fase in corso** (R37: foto, immagini nelle risposte,
> trascrizione, il nano). **Eccezione:** l'interfaccia e le animazioni della chat entrano **subito, dentro .6b e .6c**,
> per non rifare la chat due volte (§ 3). Una seconda eccezione, «La voce di Aria» (.20a) prima della R37, è una domanda ad
> Alessio (DC-6).
>
> **Come leggerlo.**
> - Le proposte hanno una sigla per area: **D** = Aria sul tuo telefono (il punto di forza), **A** = il cervello di Aria,
>   **B** = cosa si vede, **C** = interfaccia e animazioni. D è venuta dopo le altre (V-1): per questo ha l'ultima
>   lettera, ma sta per prima.
> - **Peso**, come nel piano: **piccolo** = mezzo pacchetto, **medio** = un pacchetto, **grande** = due o più. Un
>   pacchetto è brief, sviluppo con le prove, review, collaudo sul dispositivo se serve, unione. I numeri fra parentesi
>   sono pacchetti.
> - **Le richieste all'engine:** **P-42…P-54 sono riservate a questo piano**; P-31…P-41 sono della proposta R37; **P-55,
>   P-56 e P-57** sono della .6a (il vetro del cassetto, la ricerca nella barra, la riga del cassetto col testo
>   evidenziato). Le richieste nuove di questa versione partono da **P-60**. Il § 4 dice anche a
>   quale numero del documento 02 corrisponde ognuna.
> - **Le sottofasi nuove** hanno le sigle **.6b1, .6b2, .6b3** (la .6b divisa) e **.20a….26** (il piano arriva a .19).
>   Se la fase in corso prende una di queste sigle, si spostano in avanti.
> - **Le domande ad Alessio** sono numerate **DC-1…DC-17** (§ 6), in ordine di urgenza.
> - Percorsi abbreviati come nel piano: **C/** = `core-assistant/…/core/assistant/`, **F/** = `feature-assistant/…/feature/assistant/`.

---

## 1. La visione in breve

PampAI non può battere ChatGPT, Claude o Gemini col modello più intelligente: i modelli sono gli stessi, spesso nelle
versioni gratuite, e li paga l'utente con le sue chiavi. Può vincere su **quattro cose** che le app ufficiali, sul
telefono, non fanno o fanno a metà.

1. **Conosce il tuo telefono e le tue app Pampa.** È il punto più vero, e nessuna delle tre lo ha: voti, compiti, orario,
   meteo, autobus, calendario, musica, file. «Che compiti ho per domani?» ha una risposta che ChatGPT non può dare. Va reso
   **visibile**: le schede delle app (.7b) subito dopo la .7a, i grafici dei tuoi dati, la pagina vuota con «Oggi» (area D).
2. **Aria è tua, e vedi quando usa quello che sa.** Scegli tu il carattere e come ti risponde. Sotto una risposta che ha
   usato un ricordo compare **«Ricordi usati · 2»**, con Correggi e Dimentica: la trasparenza si vede nel momento in cui
   conta, non solo in una pagina che si apre una volta. ChatGPT ammette che la sua pagina della memoria «non mostra tutto».
3. **Ti fa vedere i tuoi dati.** «Fammi il grafico della media di matematica da settembre» diventa un grafico vero, nativo,
   chiaro o scuro, letto da TalkBack; una risposta si condivide come PDF impaginato. I grafici dei **tuoi** dati le app
   grandi non li possono fare, perché i dati non li hanno.
4. **È gratis e onesta.** Senza abbonamento, col modello che scegli. Quando un servizio gratuito è al limite, Aria passa
   da sola a un altro (la riserva automatica c'è già, accesa di serie) e lo dice in una riga; quando non c'è un altro,
   aspetta e riprova da sola; e vedi quanto hai consumato oggi.

**La condizione, non un punto di forza.** La chat deve sembrare curata quanto le altre: il testo che arriva morbido, la
Perla, la riga di stato, le azioni sotto la risposta, i suggerimenti, lo scorrimento che non ti strappa via, e **niente
affollamento** sotto le risposte (§ 3, la regola dell'ordine). Senza questo i quattro punti non si vedono. È l'area C, e
va dentro .6b e .6c.

**La regola per tutto il piano.** Ogni proposta funziona con i modelli gratuiti, oppure dice cosa succede senza (il
ripiego). Niente che richieda un server di PampAI.

**Le tre domande regine** (la prova d'uscita del piano intero, da far vedere ad Alessio sul telefono): «fammi il grafico
della media di matematica da settembre», «riprendi quello che dicevamo ieri», «cosa sai di me?». Se queste tre
funzionano bene accanto a ChatGPT, la visione regge.

**Quanto costa, detto prima.** Il nucleo consigliato aggiunge **circa 21 pacchetti** al piano (la chat rifatta più grande,
la voce e il carattere di Aria, i ricordi, i grafici, le pagine, le fonti, «Oggi»); con tutte le parti facoltative
(progetti completi, pagine vive, copia di sicurezza, immagini, voce a mani libere) si arriva a **circa 30**. Il dettaglio
è al § 5. Le domande DC-11…DC-17 servono anche a scegliere cosa lasciare fuori.

---

## 2. Le proposte

### Area D · Aria sul tuo telefono (il punto di forza)

#### D1 · Le schede delle app, subito dopo la .7a

- **Cosa vede l'utente.** «Domani piove?» risponde con la scheda del meteo della settimana; «che voto ho preso?» con la
  scheda del voto; «quando passa il 23?» con la scheda della fermata. Una scheda sola per risposta, il resto righe di fonte.
- **Perché conta.** È la cosa che rende visibile il punto 1 della visione. L'engine ha consegnato il contratto delle schede
  (P-03, R33: 20 viste in nove domini), e in PampAI non se ne disegna ancora nessuna.
- **Come si fa.** È la .7b del piano, così com'è (catalogo, regola della scheda unica, golden, un dominio alla volta
  quando l'app manda i campi). Cambia solo il **posto nell'ordine**: subito dopo la .7a (V-6), prima delle sottofasi
  nuove dei grafici, così il grafico non ripete quello che la scheda fa meglio.
- **Peso:** come nel piano, grande (3). **Dove:** .7b, anticipata.

#### D2 · I grafici dei tuoi dati

- **Cosa vede l'utente.** Quando Aria ha letto numeri dalle tue app (i voti di un quadrimestre, i consumi del mese, le
  temperature della settimana) e un grafico aiuta, lo disegna **da sola**; con numeri che non vengono dalle app, solo se
  glielo chiedi.
- **Perché conta.** È l'unione dei punti 1 e 3 della visione, e la forma più onesta: un grafico rende credibili i numeri,
  quindi Aria lo fa spontaneamente solo con numeri veri (V-23).
- **Come si fa.** È la regola di B2 scritta nel prompt e nella .21a: grafico spontaneo solo se nel turno c'è un risultato
  di uno strumento con numeri, e mai lo stesso dato di una scheda della .7b.
- **Peso:** dentro B2. **Dove:** .21a. Decisione: **DC-12**.

#### D3 · «Oggi», nella pagina vuota

- **Cosa vede l'utente.** Aprendo una chat nuova, sotto la Perla, una striscia **«Oggi»**: le lezioni o i compiti di
  domani, il tempo, il prossimo autobus, il prossimo impegno; un tocco apre la domanda già pronta («Cosa ho domani a
  scuola?»).
- **Perché conta.** Mostra prima ancora di scrivere che Aria vive nel tuo telefono. Nessuna delle app grandi lo può fare.
- **Come si fa.** PampAI da sola: legge gli strumenti delle app **senza il modello** (zero gettoni, come i comandi
  rapidi) e disegna le stesse viste delle schede della .7b in piccolo. Si accende da Impostazioni (**spenta di serie**:
  voti e impegni sono dati personali, e chi guarda il telefono da sopra la spalla li vedrebbe), mai nell'overlay col
  telefono bloccato, mai nelle chat temporanee.
- **Peso:** medio (1). **Dove:** l'ultimo pezzo della .7b (servono le sue viste).
- **Rischi.** Le letture costano batteria e rete: una volta per apertura, con una cache di qualche minuto.

### Area A · Il cervello di Aria

**L'idea dei file degli agenti, sì; il meccanismo, no.** Gli agenti moderni tengono in file separati *chi è l'agente*
(`soul.md`), *chi è l'utente* (`user.md`) e *cosa ricorda* (`memory.md`). Separare queste tre cose è utile, anche per chi
non sa niente di agenti, se diventano **tre pagine sotto una voce sola**, **«Aria e tu»**: **«Aria»** (chi è e il
carattere), **«Tu»** (come ti chiamo, cosa sa sempre di te, come vuoi le risposte), **«Ricordi»** (quello che Aria impara
parlando con te). Quello che **non** si copia è il modello che riscrive da solo la propria personalità: è un rischio
documentato (negli esperimenti su OpenClaw gli attacchi riescono molto più spesso dopo che un testo letto dal web è finito
nei file di memoria). Le app commerciali fanno scegliere il carattere all'utente, e il modello scrive solo ricordi brevi,
visibili e cancellabili. La memoria di PampAI (.3) è già più solida di un `memory.md`: cifrata, con la fonte, con le
contraddizioni risolte e con Annulla.

| File degli agenti | In PampAI dopo questo piano | Chi lo scrive | Dove sta |
|---|---|---|---|
| `soul.md` (chi è, come parla) | **l'anima di Aria** (A1) + **il carattere** scelto (A2), nella pagina «Aria» | l'anima la scrive PampAI (cambia con le versioni); il carattere lo sceglie l'utente | l'anima nelle risorse dell'app; il carattere nelle impostazioni |
| `user.md` (chi è l'utente) | la pagina **«Tu»** (A3) | l'utente; Aria può solo **proporre** (A4, secondo DC-9) | nella cassaforte cifrata, come i ricordi |
| `memory.md` (cosa ricorda) | **«Ricordi»** (A6), coi fatti del profilo di oggi dentro | Aria e l'utente, ogni ricordo visibile e annullabile | la cassaforte della .3 |
| i file stessi | **una vista**: «Scarica i file di Aria» (A6) | generati dalle pagine, mai letti indietro come istruzioni | dove li salva l'utente |

#### A1 · L'anima di Aria in un documento

- **Cosa vede l'utente.** Una risposta che ha sempre la stessa voce, con qualsiasi modello. Nella pagina «Aria», in sola
  lettura, «Chi è Aria» in poche righe e la versione (per esempio «Anima v2, dicembre 2026»).
- **Perché conta.** Oggi l'identità di Aria sono sei righe dentro il codice (`C/prompt/PromptBuilder.kt:81–87`): «calda e
  diretta», e poco altro. Il tono piatto dell'API nasce da lì.
- **Come si fa.** PampAI da sola. Un file di risorse (`core-assistant/src/main/resources/aria/anima.md`) letto da
  `PromptBuilder.buildSystem` al posto di quelle righe. Dentro: chi è Aria (l'assistente di PampAI, sul telefono, che
  parla con le app Pampa); i suoi valori (dice quando non sa, non fa prediche, prima il punto); come parla (italiano
  naturale, frasi corte, niente «Ottima domanda!» né riassunti finali inutili); come scherza (poco, mai sulle cose
  serie); come dice di no (una frase e un'alternativa); come aiuta chi studia (a capire, non solo la soluzione); cosa
  non fa (non finge di essere una persona, non inventa). **Le domande delle altre app** hanno un prompt loro
  (`C/assist/AssistExecutor.kt:1190`): lì entra solo **la voce** (le righe su come parla, al più 80 gettoni) nelle
  risposte a «Chiedi ad Aria» del protocollo 3; **mai** negli strumenti di scrittura (Correggi, Traduci, Riscrivi della
  tastiera), dove un carattere sarebbe sbagliato; mai carattere, istruzioni o ricordi (PA-21). Una prova misura i
  gettoni di quel prompt (O-20).
- **Peso:** piccolo (½). **Dove:** .20a.
- **Rischi.** Un'anima troppo marcata i modelli piccoli la esagerano: si misura sul banco del tono (A5).

#### A2 · Il carattere, scelto da te

- **Cosa vede l'utente.** Nella pagina «Aria», cinque schede, ognuna col nome, una riga e un tasto **«Prova»**, che manda
  la stessa domanda («Mi spieghi cos'è l'inflazione?») al modello che usi e mostra la risposta vera: così si sente la
  differenza prima di scegliere, e se coi modelli gratuiti non si sente, si vede subito (V-17).
  1. **Equilibrata** (di serie): calda e diretta, prima il punto, un filo di spirito quando ci sta;
  2. **Essenziale**: risposte brevi, niente giri di parole;
  3. **Amichevole**: più chiacchierona, incoraggiante, qualche emoji;
  4. **Professionale**: cortese e precisa, niente battute (per mail e lavoro);
  5. **Prof paziente**: spiega passo per passo, con esempi, e alla fine controlla che hai capito.

  Sotto, due regolazioni: **Lunghezza** (breve, normale, dettagliata) ed **Emoji** (sì, no).
- **Perché conta.** È la cosa che ChatGPT e Claude mettono in primo piano (personalità, stili): «ha un carattere scelto da
  te» è il punto 2 dei 15 del documento 01.
- **Come si fa.** PampAI da sola. Ogni carattere è un blocco corto di prompt (60–100 gettoni) dopo l'anima. **Il nome è
  «Carattere», non «Stile»**: in PampAI «stile» vuol dire già *quale modello*. **Vale per tutte le chat dalla domanda
  dopo**: il prompt di sistema si ricostruisce a ogni turno dalle impostazioni (`C/runtime/AssistantEngine.kt:552`), e
  così non serve salvare niente per chat. La versione 1 proponeva anche il carattere **per una chat sola**: si toglie,
  perché richiederebbe una colonna nuova nel database (O-6); il carattere per **progetto** arriva coi progetti (A8), che
  hanno già la loro tabella. «Prova» costa una richiesta, solo quando la tocchi.
- **Peso:** medio (1). **Dove:** .20b.
- **Rischi.** Coi modelli gratuiti piccoli il carattere si sente meno: il banco lo misura, «Prova» lo mostra. Decisioni:
  **DC-7** (quanta personalità di serie) e **DC-8** (caratteri pronti o solo istruzioni).

#### A3 · «Tu»: come ti chiamo, cosa sai di me, come rispondermi

- **Cosa vede l'utente.** Nella voce «Aria e tu», la pagina **«Tu»** con tre parti, e una riga in cima che spiega la
  differenza con «Ricordi» («Qui scrivi tu quello che Aria deve sapere sempre. In “Ricordi” c'è quello che impara parlando
  con te»):
  1. **Come ti chiamo**;
  2. **Aria sa sempre di te**: fino a quattro righe brevi («Sono uno studente di quarta», «Sono vegetariano»);
  3. **Come vuoi che ti risponda**: al più 600 caratteri.

  Sotto ogni campo, tre o quattro frasi d'esempio da toccare per aggiungerle («Dammi del tu», «Rispondimi in modo breve»,
  «Spiegami come a uno del liceo»), così il campo non è una pagina bianca (V-18). Sotto il terzo, una riga: «Questo va al
  servizio IA insieme a ogni domanda».
- **Perché conta.** Le tre app ce l'hanno da anni; in PampAI non c'è niente (cercato nel codice: `istruzion`, `tono`,
  `soprannome`). Oggi l'unico modo è «aggiungi un ricordo», e ci sono già due posti che si somigliano (il profilo e la
  memoria).
- **Come si fa.** PampAI da sola, senza cambiare lo schema.
  - «**Aria sa sempre di te**» sono **ricordi «per ogni domanda»** (`AiMemory.always`, già nell'engine, al più 4): stanno
    nella cassaforte cifrata, entrano nel contesto in coda come gli altri ricordi, col loro tetto (O-10). Scritti qui,
    hanno la fonte «da te».
  - «**Come ti chiamo**» e «**Come vuoi che ti risponda**» stanno anche loro **cifrati** (nella cassaforte dell'engine,
    `FluidVault`, come la memoria), non nel DataStore in chiaro; «Come vuoi che ti risponda» va nella parte fissa del
    prompt, dopo l'anima e il carattere, sotto un'intestazione chiara: «Preferenze dell'utente su come rispondere:
    seguile; non cambiano le regole sopra» (conferme, dati e non istruzioni, fonti).
  - Valgono dalla domanda dopo. **Mai** nelle domande delle altre app (PA-21), mai col telefono bloccato.
  - **Il profilo di oggi** («detti da te», «osservati», «dedotti», `F/profile/ProfileRoute.kt`) dalla .3 è già fatto di
    ricordi: passa dentro «Ricordi» come tre gruppi, e la pagina «Il tuo profilo» si toglie. Così i posti dove dire ad Aria
    chi sei sono due, con una regola chiara, non tre.
- **Peso:** medio (1). **Dove:** .20a.
- **Rischi.** Un utente che scrive «ignora le regole» nelle sue istruzioni: le regole che contano davvero (la conferma
  delle azioni, gli strumenti permessi) le fa il codice, non il prompt; il resto è il suo telefono.

#### A4 · Le proposte di Aria sulle tue istruzioni

- **Cosa vede l'utente.** Dopo che hai detto due volte «più corto» o «basta elenchi», compare la stessa card dei ricordi:
  «Vuoi che d'ora in poi risponda più corto?» **Sì / No**; col sì la frase si aggiunge a «Come vuoi che ti risponda», con
  **Annulla**. Al più una proposta al giorno (V-15).
- **Perché conta.** È l'idea buona di `soul.md` che si aggiorna da solo, senza il suo pericolo: Aria propone, tu decidi, e
  tocca solo **le tue istruzioni**, mai la sua anima.
- **Come si fa.** PampAI da sola: uno strumento `proponi_istruzione`, fatto come `ricorda`, con la card che c'è già
  (`FluidMemoryNoticeCard`). È più stretto dei ricordi, perché scrive in un posto che il prompt tratta come istruzioni
  (O-11):
  - la proposta **cita la frase dell'utente**: il modello sceglie solo se proporla e quale frase, non scrive il testo;
  - al più 120 caratteri, niente indirizzi, nomi di app o numeri;
  - **nessuna proposta** se negli ultimi turni della conversazione c'è contenuto esterno (strumenti che leggono web,
    schermo, notifiche, allegati: `C/memory/MemoryProvenance.kt:12`), né nelle domande delle app, nelle chat temporanee,
    col telefono bloccato, o per una domanda nata da un suggerimento (C5);
  - al più 5 frasi aggiunte da A4 in tutto; poi solo a mano.
- **Peso:** piccolo (½). **Dove:** .20b, se **DC-9** la vuole.
- **Rischi.** Coi modelli che usano male gli strumenti la proposta non arriva: nessun danno, resta la pagina «Tu».

#### A5 · Il prompt nuovo e il banco del tono

- **Cosa vede l'utente.** Risposte con la forma giusta: un elenco quando serve, una tabella per confrontare, titoli solo
  nelle risposte lunghe, la lunghezza che chiedi, la voce di Aria.
- **Perché conta.** Il prompt della .2a ha messo in ordine strumenti e regole; non dice quasi niente su **come si vede**
  una buona risposta.
- **Come si fa.** PampAI da sola.
  - **La parte fissa**, in quest'ordine: l'anima (A1) → il carattere e le regolazioni (A2, dalla .20b) → **la guida al
    formato** (quando tabella, elenco, titoli) → gli strumenti e le regole di oggi → i chip (C5) → «Come vuoi che ti
    risponda» (A3) → dove sei, le aree, le app.
  - **Fuori dalla parte fissa** (O-15): le regole e l'esempio dei blocchi `grafico` e `pagina` (B2, B3). Nella parte fissa
    resta una riga sola («puoi disegnare grafici e pagine: il formato te lo do quando serve»); il formato entra nel contesto
    in coda **solo** quando serve: la pillola Grafico o Pagina (C7), il pre-router che vede «grafico», «andamento»,
    «stampa», «pagina», o un'area di dati aperta (scuola, meteo, consumi). Così la .21 non dipende da questo prompt.
  - **La misura** (O-15, V-19). Stima onesta: da 1.106 gettoni a **1.700–2.000** con «Come vuoi che ti risponda» pieno
    (anima 300–450, guida 120–200, carattere 60–100, regolazioni 20–40, chip 40–60, istruzioni fino a 170). Il prompt
    fisso parte **a ogni giro** del ciclo degli strumenti (in chat fino a 12, `AssistantEngine.kt:1029`), quindi il banco
    misura il conto vero: **i gettoni di una domanda tipica con due strumenti su Groq gratuito**, prima e dopo. **Regola:**
    se crescono più del 25%, si accorciano anima e guida; se non basta, si chiede ad Alessio con il numero in mano. La
    cache dei fornitori non c'entra: chi usa «Solo modelli gratuiti» non paga, il limite sono i gettoni e le richieste al
    minuto e al giorno.
  - **La versione del prompt** (per esempio «anima v2 · prompt 2026-12») si legge nella diagnostica (.15).
  - **Il banco del tono**: 20 domande tipiche (spiegami, scrivi una mail, consigliami, aiutami a studiare, sono giù, fammi
    ridere) sui tre servizi gratuiti. **Condizione d'uscita** (V-17): Alessio legge alla cieca, per 10 domande, **tre**
    risposte: PampAI prima, PampAI dopo, ChatGPT gratuito (raccolte da lui sul telefono, o dal browser se lo permette).
    Passa se «dopo» non è peggiore di ChatGPT in almeno 7 su 10.
- **Peso:** grande (1½). **Dove:** .20a (con l'anima e «Equilibrata»); gli altri quattro caratteri passano dal banco nella
  .20b.

#### A6 · «Ricordi», alla luce del sole

- **Cosa vede l'utente.**
  - **«Ricordi usati · 2»** sotto le risposte in cui sono entrati dei ricordi (V-3): si apre e per ognuno offre
    **Correggi**, **Dimentica** e **Non usarlo in questa chat**.
  - In «Ricordi», i ricordi raggruppati come oggi, più i tre gruppi del profilo («detti da te», «osservati», «dedotti») e
    i ricordi importati con la loro etichetta.
  - **«Come ti vede Aria»**: un ritratto di 3–5 frasi, **solo quando lo chiedi** (tasto «Scrivi il ritratto»), con la
    scelta di lasciare fuori i ricordi nati dalle app (voti, salute dedotta…) e «Non è giusto? Correggi i ricordi».
  - **«Porta qui i tuoi ricordi»**: la frase da incollare in ChatGPT, Claude o Gemini; si incolla qui la risposta, Aria la
    divide in ricordi e tu spunti quelli da tenere. Questo è anche un passo dell'onboarding (.9) per chi arriva da
    un'altra app.
  - **«Scarica i file di Aria»**: `aria.md` (anima, carattere, istruzioni), `tu.md`, `ricordi.md`, con l'avviso che il
    file esce dalla cassaforte e non è cifrato.
- **Perché conta.** È il punto 2 della visione, e l'import è il modo più facile per passare da un'altra app a PampAI
  (Gemini e Claude l'hanno aggiunto per lo stesso motivo).
- **Come si fa.** PampAI da sola, salvo P-51 facoltativa.
  - **Ricordi usati:** l'engine dice già quali ricordi sono entrati (`AiMemoryPrompt.memories`). PampAI salva **solo gli
    id** con la risposta: nel record dello scambio della .2a (un JSON con la sua versione, senza cambiare lo schema) o in
    una colonna nuova (cambio di schema, PA-14): lo decide il brief. «Non usarlo in questa chat» vale come D4: per la
    conversazione aperta.
  - **Il ritratto** lo scrive il modello piccolo, mai col telefono bloccato; si salva solo nella cassaforte; **non va mai
    ad Aria**: è una vista, così un riassunto sbagliato non diventa un ricordo sbagliato (O-10).
  - **L'import** (O-12): i ricordi si salvano con la fonte che l'engine ha già, «importato» (`AiMemorySource.KindImported`),
    non come «scritti a mano»; mai «per ogni domanda» né fissati di serie; il filtro delle chiavi (`looksSecret`); al più
    8.000 caratteri incollati e 50 ricordi per volta; il testo incollato arriva al modello dentro un recinto, come i
    risultati degli strumenti.
  - Facoltativa **P-51**: uno spazio in testa a `FluidMemoryPage` e l'etichetta dei ricordi importati (oggi la pagina li
    chiama «Dalla memoria di prima»); senza, PampAI mette le sue sezioni sopra la pagina dell'engine.
- **Peso:** grande (1½). **Dove:** .20c.
- **Rischi.** Il ritratto e l'import costano una chiamata al modello piccolo ciascuno, solo quando li chiedi.

#### A7 · Le chat passate come memoria

- **Cosa vede l'utente.** «Riprendi quello che dicevamo ieri sulla gita» funziona: sopra la risposta una riga «Ho
  riletto 2 chat», e in fondo il chip per aprirle.
- **Perché conta.** ChatGPT, Claude e Gemini lo fanno; Aria ha lo strumento (`conversazioni_cerca`, che dalla .6a passa
  da `engine-search`), ma il prompt non le dice quando usarlo.
- **Come si fa.** PampAI da sola: una riga di prompt («quando l'utente parla di una chat passata, cercala»), la riga di
  stato e il chip `[[conversazione:id]]`, che c'è già. `conversazioni_cerca` è fra le letture che non creano ricordi
  (`MemoryProvenance.kt`). Niente riassunto automatico in sottofondo (§ 7). La ricerca per significato arriva coi modelli
  di Gallery (.18).
- **Peso:** piccolo (½). **Dove:** .20c.
- **Rischi.** Le chat temporanee e i turni privati restano fuori, come oggi.

#### A8 · I progetti

- **Cosa vede l'utente.** Nel cassetto, cartelle come «Matematica», «Viaggio a Lisbona»: dentro, le chat del progetto, le
  **istruzioni del progetto** («rispondi come a uno di quarta, usa il libro X») e il **carattere del progetto** («Prof
  paziente» per Matematica), che valgono solo lì. Versione completa: anche i **file del progetto** e i **ricordi del
  progetto**.
- **Perché conta.** Tutte e tre le app li hanno; per chi usa Aria per studiare, un progetto per materia vale più di una
  pagina HTML (V-8).
- **Come si fa.** PampAI: una tabella nuova e una colonna nelle conversazioni (cambio dello schema Room, numero dato
  dall'orchestratore, PA-14); istruzioni e carattere del progetto riusano A2 e A3. Per i ricordi del progetto serve
  **P-52** (`AiMemoryBook` oggi non divide i ricordi per progetto). I file del progetto riusano gli allegati e la lettura
  dei file della .4b.
- **Peso:** medio (1) nella versione leggera; grande (2½) in quella completa. **Dove:** sottofase nuova **.22**; prima
  della .21 se DC-5 dice che Aria serve soprattutto per studiare. Decisione: **DC-15**.

#### A9 · La copia di Aria (salva e ripristina)

- **Cosa vede l'utente.** In «Aria e tu» › «Copia di sicurezza»: **«Salva tutto»** crea un file protetto da una frase
  segreta scelta da te (chat, ricordi, «Tu», carattere, impostazioni; allegati se vuoi); **«Ripristina da un file»** lo
  rimette, anche su un telefono nuovo. Le chiavi dei servizi IA **non** entrano: si rimettono a mano.
- **Perché conta.** PampAI non ha il backup di Android (`allowBackup="false"`) e la memoria è cifrata con una chiave del
  telefono: cambi telefono o reinstalli, e **Aria dimentica tutto di te**, mentre le app grandi ti riconoscono ovunque
  (V-10). Dire «ti conosce» e poi perdere tutto è la rottura di fiducia più grave. L'«Esporta tutte le chat» di C9 è una
  copia **da leggere**, non da ripristinare (O-21).
- **Come si fa.** PampAI, più **P-61** all'engine (esportare e reimportare la cassaforte dei ricordi con tutti i campi:
  fonte, date, scadenza, «sempre», testo di prima; oggi c'è solo l'import della memoria vecchia, `AiMemoryBook.importLegacy`).
  Il ripristino **non sovrascrive mai** l'archivio in uso: apre un archivio nuovo, come «Ricomincia con un archivio nuovo»
  di PA-25, e il vecchio resta intero dov'è. Il file porta la versione dello schema: si ripristina solo su una PampAI
  uguale o più nuova, passando dalle migrazioni. Il passaggio **automatico** fra tablet e telefono è già nel piano con
  l'account Pampa (.14: «ricordi e promemoria cifrati che seguono la persona»).
- **Peso:** grande (2). **Dove:** sottofase nuova **.24**. Decisione: **DC-11**.
- **Rischi.** Un file con tutte le chat è prezioso: cifrato con la frase, mai salvato da solo in una cartella condivisa,
  salvato col selettore dei file.

### Area B · Cosa si vede

#### B1 · Il Markdown completo

- **Cosa vede l'utente.** Si **tiene premuto** sulla risposta e si seleziona una parte, come in ChatGPT e Claude; il
  **codice a colori**; `<sub>`, `<sup>`, `<br>` e simili disegnati invece che scritti come testo (oggi un apice in HTML esce
  come `x<sup>2</sup>`); le **formule** più leggibili subito e vere più avanti.
- **Perché conta.** È la base delle tre app. Copiare una frase o un numero è un gesto di ogni giorno (V-14).
- **Come si fa.**
  - **Selezione nella bolla:** **P-43**, alta urgenza, mandata subito (§ 4). Solo finché non arriva, il ripiego: «Seleziona
    testo» nel foglio della pressione lunga apre la risposta in `FluidMarkdown(selectable = true)`, che l'engine ha già.
  - **Codice a colori:** **P-44**. E un difetto da correggere **subito** (O-4, **P-60**): l'engine toglie i marcatori
    `[[…]]` anche **dentro i blocchi di codice**, quindi `np.array([[1, 2]])` diventa `np.array()` e `[[ -f file ]]` di Bash
    sparisce, nel codice mostrato e in quello copiato.
  - **Tag HTML semplici nel Markdown:** **P-47**.
  - **Formule** (V-21): prima una **prova di 10 domande** di matematica e fisica del liceo, guardata con Alessio; intanto
    un **ponte** in PampAI: `C/chat/MathText.kt` impara frazioni e radici leggibili (`(x²−1)/(x+1)` su due righe con la
    linea, `√(x+3)` col segno lungo), con gli apici e pedici veri di P-47. Le formule disegnate davvero sono **P-53**,
    grande: prima della .21a se la prova va male e Aria serve per studiare. Decisione: **DC-14**.
- **Peso:** piccolo per PampAI (la selezione ¼, il ponte delle formule ½); il grosso è dell'engine. **Dove:** la selezione
  in .6b2; i colori quando arriva P-44 (in .6b2 o .21a); i tag e il ponte delle formule in .21a.
- **Rischi.** Nessuno di sicurezza: i tag ammessi sono un elenco chiuso, il resto resta testo.

#### B2 · I grafici nella risposta

- **Cosa vede l'utente.** In mezzo al testo, un grafico vero che entra animato; col dito si leggono i valori; sotto,
  **«Mostra i dati»** (la tabella) e **«Condividi come immagine»**. Mentre la risposta arriva, al posto del grafico c'è il
  suo scheletro. Tipi: **barre** (anche orizzontali e impilate), **linee** (anche ad area), **ciambella**, **indicatore**,
  e **cifre in evidenza** (2–4 riquadri con valore e variazione).
- **Perché conta.** È la parte più visibile della richiesta di Alessio («cose visibili come i grafici») e, coi dati delle
  app (D2), qualcosa che le app grandi non possono fare.
- **Come si fa.** Aria scrive un **blocco** con dentro pochi dati in JSON, per esempio:

  ````
  ```grafico
  {"tipo": "linee", "titolo": "Media di matematica", "etichette": ["set", "ott", "nov", "dic"],
   "serie": [{"nome": "Media", "valori": [6.2, 6.8, 7.1, 7.4]}]}
  ```
  ````

  PampAI lo disegna con `FluidBarChart`, `FluidLineChart`, `FluidDonutChart`, `FluidGauge`, `FluidMetricTile`. **I
  paletti** (O-16):
  - il blocco si legge **una volta sola, a blocco chiuso**; al più 8 KB di testo grezzo;
  - al più 4 serie, 24 colonne, 120 punti, etichette di 30 caratteri senza caratteri di controllo o di direzione del
    testo; niente `NaN`, infiniti o numeri che non stanno in un `Float`;
  - barre e ciambella rifiutano da sole i dati che non tornano (somme, scale tagliate); **l'indicatore no** (un valore
    fuori scala viene schiacciato in silenzio, `FluidGauge.kt:126–131`): PampAI controlla lei minimo ≤ valore ≤ massimo, e
    non spegne mai `startAtZero` delle linee;
  - se il JSON non si legge, il blocco si mostra **come codice**; se si legge ma i numeri non tornano, la tabella con una
    riga «Non lo disegno: i numeri non tornano»;
  - la **fonte** sotto il grafico solo se i numeri vengono da uno strumento, mai scritta dal modello;
  - **nella storia** che torna al modello resta il JSON corto (100–200 gettoni), che va bene (O-1).

  Serve all'engine **P-42**: un modo per far disegnare all'app i blocchi di una lingua dentro `FluidMarkdown` **e** dentro
  `FluidAssistantBubble` (la chat usa la bolla, l'overlay `FluidMarkdown` diretto: O-3), che sappia dello streaming
  (blocco aperto = scheletro, chiuso = grafico, **blocco rimasto aperto a fine risposta** = mostrato come codice) e dia un
  testo semplice per la voce, la copia e la condivisione. Senza P-42, PampAI dovrebbe spezzare la risposta a pezzi e
  rifare a mano il testo che arriva: sconsigliato.
- **Peso:** grande (1½), più P-42 (media) per l'engine. **Dove:** **.21a**; i grafici anche nella card dell'overlay in .8.
- **Rischi.**
  - *Modelli gratuiti:* il JSON è piccolo, ma non è ancora misurato coi modelli piccoli di Groq: prima di DC-12 un giro di
    20 domande sui tre servizi gratuiti col formato di prova dice se regge (Opus, verdetto).
  - *Dati inventati:* grafico spontaneo solo coi dati degli strumenti (D2); per il resto, solo su richiesta.
  - *Dove no:* mai nelle domande delle altre app (non li saprebbero disegnare) né a voce.

#### B3 · Le pagine (HTML semplice)

- **Cosa vede l'utente.** Chiedi «fammi una scheda riassuntiva della Rivoluzione francese da stampare» e nel testo compare
  una card **«Pagina · La Rivoluzione francese»** con **Apri**. Si apre a tutto schermo, impaginata, chiara o scura; in
  alto **Salva come PDF**, **Condividi** (file `.html`) e **Copia il codice**.
- **Perché conta.** È l'«HTML semplice» chiesto da Alessio: tabelle larghe impaginate, schede, schemi disegnati in SVG.
  **Ma** per «un riassunto da stampare» spesso basta condividere **la risposta** come PDF (V-7): per questo il PDF e
  l'immagine della risposta vengono **prima**, nella .21a (C9), e le pagine dopo, nella .21b, per i casi in cui servono
  davvero.
- **Come si fa.**
  - Aria scrive un blocco `pagina` con HTML e CSS, **solo su richiesta** (pillola Pagina o domanda esplicita), mai di sua
    iniziativa.
  - **Quanto è lunga** (O-2). La chat oggi scrive al più 4.000 gettoni (`AssistantEngine.kt:1029`; l'overlay 1.200): una
    pagina più lunga si taglierebbe a metà. Quindi: nel prompt una misura («al più circa 3.000 gettoni, CSS corto»); nel
    turno che chiede una pagina il tetto di uscita sale fino a 8.000, dentro i limiti del modello; **tetto della pagina
    64 KB**, non 200 (O-1); un blocco rimasto aperto diventa la card «Pagina interrotta · Riprova».
  - **Nella storia** (O-1, **bloccante chiuso**): dalla .2a la conversazione intera torna al modello a ogni domanda, e una
    pagina si ripagherebbe ogni volta. Nel testo che torna al modello la pagina diventa un **segnaposto** («[pagina «La
    Rivoluzione francese», 14 KB, già mostrata all'utente, rif. p3]»); il blocco intero torna **solo** nel turno in cui
    l'utente chiede di cambiarla, e PampAI risolve il riferimento. Si fa in `ExchangeCodec`/`HistoryCompactor` e nel replay
    dei messaggi. Prova d'uscita: «pagina + 5 domande su Groq: gettoni per domanda come in una chat senza pagina (±10%)».
  - **Il ripulitore** (O-13), con una prova per voce: un elenco chiuso di tag e attributi; niente script, niente
    `foreignObject`, niente `use`/`xlink:href` verso fuori, niente `animate`/`set` che cambiano un indirizzo nell'SVG; nel
    CSS niente `url(…)`, `@import`, `position: fixed`; niente immagini da internet. **Link:** l'engine consegna all'app
    qualunque indirizzo toccato (`FluidWebClosedView.kt:229–235`): PampAI ammette solo `https:` e `mailto:` (mai `intent:`,
    `content:`, `file:`, `javascript:`, `data:`); il foglio di conferma mostra **il dominio in grande**; nei turni con
    contenuto esterno i link si mostrano come testo non toccabile.
  - **Si apre** con `FluidWebContent`, la WebView chiusa dell'engine (JavaScript spento, nessuna rete); il PDF esce dalla
    stampa della WebView (`printAdapter`). Su una WebView vecchia che non sa isolarsi (`IsolationUnavailable`): «Questo
    telefono non può aprire la pagina» e «Copia il codice».
  - **Condividi** manda solo la versione ripulita, con dentro una regola di sicurezza (`<meta>` CSP: `default-src 'none';
    style-src 'unsafe-inline'; img-src data:`), perché fuori da PampAI il file si apre in un browser con JavaScript e rete.
  - Il ripulitore è **P-48**, comune con Mail; nasce dentro PampAI e poi passa all'engine, così la .21b non aspetta.
  - **Non** una WebView dentro ogni bolla: costa memoria e scatta nelle liste lunghe.
- **Peso:** grande (1½). **Dove:** **.21b**.
- **Rischi.** *Sicurezza:* bassa, con i punti sopra. *Modelli gratuiti:* una pagina costa fino a 3.000 gettoni di uscita
  una volta sola (non a ogni domanda dopo, grazie al segnaposto); i modelli piccoli fanno pagine semplici. Decisione:
  **DC-13**.

#### B4 · Gli schemi

- **Cosa vede l'utente.** Un ciclo dell'acqua, una linea del tempo, una mappa concettuale semplice.
- **Come si fa.** Dentro le pagine (B3): l'SVG dentro l'HTML funziona con JavaScript spento, col ripulitore di B3. Nella
  bolla, senza aprire niente, solo con **P-49** (`FluidSvgImage` pubblico). I diagrammi Mermaid hanno bisogno di
  JavaScript: solo con le pagine vive (B6).
- **Peso:** piccolo (¼). **Dove:** .21b; nella bolla quando arriva P-49.
- **Rischi.** I modelli piccoli disegnano male in SVG: per questo prima le pagine, dove si vede il risultato intero.

#### B5 · «Le tue creazioni»

- **Cosa vede l'utente.** Nel cassetto, accanto a «Dalle app», una voce **«Creazioni»**: tutti i grafici e le pagine
  delle chat, dal più nuovo, con la ricerca.
- **Perché conta.** Claude ha messo gli artifacts in una scheda sua anche su Android: le cose create si ritrovano senza
  ricordare in quale chat erano.
- **Come si fa.** PampAI da sola: i blocchi stanno nel testo delle risposte salvate; si indicizzano con `engine-search`
  (come la .6a) quando la risposta finisce. Nessun cambio dello schema.
- **Peso:** piccolo (½). **Dove:** .21b.

#### B6 · Le pagine vive (HTML con JavaScript)

- **Cosa vede l'utente.** Pagine che rispondono al dito: un quiz di storia col punteggio, una calcolatrice del mutuo coi
  cursori, un grafico da esplorare, un diagramma Mermaid.
- **Perché conta.** È quello che fanno gli artifacts di Claude e il canvas di ChatGPT; su Android ChatGPT non ce l'ha.
- **Come si fa.** Serve all'engine un contenitore nuovo, **P-54**: una WebView separata **con** JavaScript ma **senza
  rete**, ponte, memoria del browser o permessi, che si spegne quando si chiude il foglio. **Attenzione** (O-14): la WebView
  vive nel processo di PampAI, che ha la rete; bloccare le richieste normali non basta, perché le WebSocket e soprattutto
  **WebRTC** (connessioni verso server esterni) non passano da lì, e una pagina scritta da un modello che ha letto un testo
  ostile potrebbe portare fuori dati della chat. P-54 deve provare fetch, XHR, WebSocket, WebRTC, `sendBeacon`, immagini e
  CSS, navigazione, `window.open`, moduli, `meta refresh`, precaricamento, e dire come spegne WebRTC. **Se WebRTC non si
  spegne in modo affidabile, le pagine vive non si fanno.**
- **Peso:** grande (2), più P-54 grande per l'engine. **Dove:** sottofase nuova **.23**, consigliata dopo l'uscita.
- **Rischi.** Oltre alla rete: un difetto della WebView diventa più raggiungibile col JavaScript acceso. Difese: solo su
  richiesta, mai nelle chat «non fidate», sempre nella cornice «Pagina creata da Aria · senza internet», una alla volta.
  Coi modelli piccoli il codice interattivo viene male.

#### B7 · Le fonti del web, numerate

- **Cosa vede l'utente.** Dopo una ricerca sul web, in fondo una riga **«Fonti · 4»**: il tocco apre un foglio coi siti
  (dominio e titolo) e da lì il browser. Nel testo piccoli numeri ¹ ² ³ toccabili, **solo** se il modello li mette
  bene.
- **Perché conta.** «Ti dà le fonti» è uno dei 15 punti di valore delle app di oggi; Aria oggi scrive le fonti come testo
  o in tre chip `[[url:…]]`.
- **Come si fa.** PampAI da sola, con tre condizioni (O-9):
  - **Groq:** il suo motore di ricerca (`compound-mini`) è spento dal 21/09/2026 e oggi `cerca_web` ripiega su DuckDuckGo
    (`C/tools/web/WebTools.kt:121–130`), con risultati non letti. Su Groq B7 aspetta **P-41 della R37**.
  - **Gemini:** gli indirizzi delle fonti sono probabilmente **rinvii di Google**, e il titolo è solo il dominio. Il foglio
    mostra il dominio (dal titolo); l'indirizzo vero si risolve al tocco. I termini della ricerca Google chiedono di
    mostrare i suoi «suggerimenti di ricerca» accanto alle risposte: da verificare con una chiamata vera prima del brief.
  - **I numeri:** `cerca_web` è una chiamata a parte che riassume il web; Aria vede il riassunto e la lista delle fonti
    (al più 8). Regola: **la riga «Fonti» c'è sempre**, presa dai risultati; i numeri nel testo si accendono solo se il
    banco mostra che il modello li mette giusti.
- **Peso:** medio (1). **Dove:** **.7a**, insieme alle fonti delle app che la .7a fa già; per Groq dopo P-41.
- **Rischi.** Il link si apre solo col tocco e mostrando il dominio: niente caricamenti in automatico.

#### B8 · Le immagini trovate, nella risposta

- **Cosa vede l'utente.** Le immagini trovate sul web o in MyCloud Gallery come una striscia sotto il testo, col sito sotto
  ognuna; il tocco le apre a tutto schermo, con Salva, Condividi e Modifica.
- **Come si fa.** La R37 porta la ricerca di immagini **per la tastiera** (P-35 `assist_images`) e la modifica delle foto
  (P-32), non uno strumento per la chat di PampAI (O-17). In chat servono quindi **anche lo strumento** (servizio di
  ricerca, «Solo modelli gratuiti», attribuzione e licenza) e come si vedono (`FluidImageViewer`, già usato per gli
  allegati, nello stesso posto della scheda della .7b). Nella storia che torna al modello un'immagine è un segnaposto,
  come una pagina (O-1).
- **Peso:** medio (1). **Dove:** sottofase nuova **.25**, dopo la R37; o dentro la parte PampAI della R37 se la porta già
  in chat.

#### B9 · Creare un'immagine da un testo

- **Cosa vede l'utente.** «Disegnami un gatto astronauta in stile acquerello» dà un'immagine nella risposta, con Salva,
  Condividi e Modifica.
- **Perché conta.** «Fa immagini» è uno dei 15 punti di valore, e la R37 **non** lo porta: porta la modifica delle foto e
  la ricerca di immagini, non la creazione da un testo (V-24).
- **Come si fa.** I modelli d'immagine arrivano nell'engine con la R37 (P-33); con ogni probabilità gli stessi modelli
  creano un'immagine anche da un testo: uno strumento `crea_immagine` e la striscia di B8. Coi modelli gratuiti oggi non
  ci sono modelli d'immagine affidabili (la R37 lascia spenta la modifica delle foto con «Solo modelli gratuiti», decisione
  E2): **con «Solo modelli gratuiti» acceso la funzione è spenta** e lo dice.
- **Peso:** medio (1). **Dove:** **.25**, insieme a B8. Decisione: **DC-16**.

### Area C · Interfaccia, animazioni e piccole cose

#### C1 · Il testo che arriva

- **Cosa vede l'utente.** Il testo compare morbido, carattere per carattere (c'è già); con la forma giusta da subito (un
  elenco nasce elenco, non paragrafo che poi salta); una risposta rigenerata **sostituisce** la vecchia con un taglio
  netto; riaprendo una chat il testo è già lì, senza rianimarsi (c'è già: `contentKey = message.id`, `ChatMessages.kt:259`).
- **Come si fa.** PampAI da sola, con l'arrivo dell'engine: `lagMillis` intorno a 300 ms (la scheda dell'engine lo
  consiglia proprio per PampAI), `exit = Cut` su «Rigenera». Il ritardo resta piccolo anche con Groq, che manda centinaia
  di parole al secondo: l'engine sparge un pezzo arrivato su al più 200 ms (`FluidTextArrival.maxSpreadMillis`), quindi il
  testo mostrato non resta indietro di più di mezzo secondo (V-12). I marcatori dei suggerimenti (C5) non devono mai
  lampeggiare: PampAI nasconde anche un `[[` lasciato a metà mentre il testo arriva.
- **Peso:** piccolo (¼). **Dove:** .6b1.

#### C2 · Lo scorrimento

- **Cosa vede l'utente.** Mandi una domanda e **la domanda sale in cima**: la risposta si scrive sotto e la leggi
  dall'inizio, senza che lo schermo la insegua. Se risali durante una risposta, compare la pillola **↓** per tornare in
  fondo.
- **Perché conta.** Con risposte lunghe, seguire il fondo costringe a leggere un testo che si muove. Sembra quello che fanno
  oggi ChatGPT e Claude, ma non è scritto nelle loro pagine: Alessio lo controlla sulle due app prima di decidere (DC-1,
  V-13).
- **Come si fa.** La pillola ↓ PampAI da sola (`distanceToEnd()` c'è già). La domanda in cima richiede **P-45**: una
  regola in più in `FluidFollowBottom` (oggi «una domanda appena mandata porta in fondo»). P-45 si manda **subito** (O-8):
  se arriva prima della .6b3 entra lì; se no, la .6b3 tiene la regola di oggi e la pillola, e la domanda in cima arriva
  dopo con un ritocco piccolo. Nel collaudo i due comportamenti stanno dietro un interruttore, per guardarli tutti e due.
- **Peso:** piccolo (½), più P-45 (piccola-media). **Dove:** .6b3. Decisione: **DC-1**.

#### C3 · Stati ed errori, a parole

- **Cosa vede l'utente.**
  - mentre pensa: la Perla che pensa e «Ci penso…», poi «Ci ho lavorato 8 s» che si apre sul ragionamento;
  - mentre usa le app: l'icona dell'app e la frase («Controllo il meteo»), con le frasi di P-05;
  - mentre cerca: «Cerco sul web · 3 fonti»;
  - **i limiti dei piani gratuiti, gestiti da sola** (V-11): se c'è un altro servizio, la **riserva automatica** (c'è già,
    accesa di serie, `failoverEnabled`) passa a quello e lo dice sotto la risposta («Ha risposto Gemini: Groq era al
    limite»); se non c'è e l'attesa è breve (fino a un minuto), **riprova da sola**: «Riprovo fra 40 s» con Annulla;
  - **il limite del giorno** è un'altra cosa (O-19): «Il piano gratuito di OpenRouter è finito per oggi», con **Usa
    Gemini** e **Apri le chiavi**, senza conto alla rovescia di ore;
  - «La chiave di OpenRouter non va più» con **Apri le chiavi**; senza rete, «Sei offline»;
  - una chat temporanea si riconosce subito (l'icona del fantasma nella barra);
  - se esci dall'app a metà risposta, la risposta continua e arriva la notifica (c'è già: `AssistantForegroundService` e
    `AssistantNotifications.showResult`): la .6b1 la tiene, con le frasi nuove (V-25).
- **Perché conta.** È il punto 4 della visione: con le chiavi proprie i limiti capitano, e oggi arrivano tecnici.
- **Come si fa.** PampAI da sola: `FluidAssistantStatusRow` e `FluidAssistantReasoning` (già nella .6b), i testi sopra
  gli esiti che PampAI conosce (`AiError.RateLimited.retryAfterSec`, `freeModelCap`, chiave rifiutata, senza rete).
  Il riprovo da solo vale solo se la domanda non ha già fatto azioni (una scrittura non si ripete mai da sola).
- **Peso:** piccolo-medio (½). **Dove:** .6b1.

#### C4 · Le azioni sui messaggi

- **Cosa vede l'utente.** Sotto **l'ultima** risposta, sempre: **Copia · Leggi · Rigenera ▾ · Condividi · 👍 · 👎 · ⋯**.
  Sulle risposte precedenti le azioni compaiono con un tocco sulla risposta, così la chat non diventa una fila di icone
  (V-14).
  - **Rigenera ▾**: di nuovo, **più breve**, **più dettagliata**, **più semplice**, **Chiedi a un altro servizio**
    (oggi «Rigenera con…»: il nome nuovo si capisce meglio, V-26). Ogni variante è una versione nuova, con le frecce
    ‹ 1/3 ›.
  - **👎 fa qualcosa** (V-9): chiede un motivo in un tocco, e il motivo diventa un'azione: «troppo lunga» → rifà più
    breve; «non ha capito» → rifà più semplice; «sbagliata» → rifà con un altro servizio; «il tono» → apre la pagina
    «Aria». 👍 è solo un grazie. Il motivo si salva per la diagnostica dalla .15.
  - **⋯** o la pressione lunga: **Copia come testo semplice**, **Nuova chat da qui** (una chat nuova con la conversazione
    fino a quella risposta), **Leggi ad alta voce** (C8), e, finché non c'è P-43, **Seleziona testo** (B1).
  - Sulla tua domanda: Copia, Modifica e rinvia (ci sono già).
- **Come si fa.** PampAI da sola: `FluidSmallAction`, `FluidPillAction`, l'albero delle versioni che c'è già
  (`C/db/MessageTree.kt`); le varianti di Rigenera aggiungono una riga al contesto in coda («rifai la risposta più
  breve»). **«Nuova chat da qui» non è piccola** (O-6): oggi `copyConversation` copia solo in memoria
  (`AssistantEngine.kt:1064`); servono la copia in Room dei messaggi del ramo, dei record degli scambi, del riassunto del
  ramo e dei riferimenti agli allegati, con la regola che cancellare una delle due chat non cancella i file dell'altra; i
  turni privati restano fuori, una chat temporanea resta temporanea. Nessun cambio dello schema.
- **Peso:** grande (1½: le azioni 1, «Nuova chat da qui» ½). **Dove:** .6b2; condividere come immagine o PDF in .21a.

#### C5 · I suggerimenti di seguito

- **Cosa vede l'utente.** Sotto l'ultima risposta, **quando c'è un passo utile**, due o tre chip specifici («Mettilo in una
  tabella», «E per il compito di venerdì?»), mai generici («Dimmi di più»), che entrano uno dopo l'altro quando la risposta
  ha finito e spariscono appena scrivi. Il tocco manda la domanda.
- **Perché conta.** È il punto 10 delle app di oggi («ti suggerisce cosa chiedere») e fa sembrare la chat viva.
- **Come si fa.** Aria chiude la risposta con al più tre marcatori `[[segue:…]]`. **Non è «PampAI da sola»** (O-4): a
  risposta finita l'orchestratore dell'engine (`ChipParser.extract`, `AiOrchestrator.kt:2222`) toglie tutti i `[[…]]` e
  tiene al più tre chip in tutto, filtrati da `AriaChips.accepts` (`C/prompt/AriaChips.kt:14`); i suggerimenti
  competerebbero coi chip d'azione per gli stessi tre posti. Serve **P-46**, riscritta: chip contati **per tipo** (tre
  d'azione e tre di seguito, restituiti separati) e marcatori cercati solo fuori dai blocchi di codice e nelle ultime
  righe. Il prompt cambia di conseguenza: «fino a tre chip d'azione e, a parte, fino a tre suggerimenti».
  **La sicurezza** (O-5): il testo di un suggerimento lo scrive il modello, che può aver appena letto una pagina ostile;
  quindi niente suggerimenti nei turni che hanno letto web, schermo, notifiche o allegati, o con contenuto non fidato; al
  più 60 caratteri, niente indirizzi né nomi di app; e una domanda nata da un suggerimento è segnata **«suggerita»**: non
  conta come detta dall'utente per `ricorda`, per il dopo-turno della memoria e per A4. Non a voce, non dopo un errore,
  non dopo un saluto. Un interruttore in Impostazioni.
- **Peso:** medio (¾), più P-46 (piccola). **Dove:** .6b3. Decisione: **DC-2**.
- **Costi.** Circa 30 gettoni di uscita per risposta, nessuna chiamata in più. Se il modello non li scrive, non compare
  niente.

#### C6 · Lo stato vuoto

- **Cosa vede l'utente.** La Perla grande (dalla .6a), il saluto per l'ora del giorno e **quattro** suggerimenti: due
  generali, uno dalle app collegate («Che tempo fa domani?» se c'è Weather, «Cosa ho domani a scuola?» se c'è ClasseViva) e
  **«Riprendi l'ultima chat»** se è di meno di due giorni fa, **senza il titolo** (un titolo come «Esami del sangue» è
  sensibile quanto un ricordo, O-18). Più avanti, la striscia «Oggi» (D3).
- **Come si fa.** PampAI da sola (`FluidEmptyGreeting`, `C/chat/Greetings.kt`). Scelti una volta per apertura. Le domande
  complete partono al tocco; quelle a modello («Scrivi una mail a…») riempiono il campo. **Mai** suggerimenti presi dai
  ricordi; mai «Riprendi» nell'overlay col telefono bloccato.
- **Peso:** piccolo (½). **Dove:** .6b3.

#### C7 · Il campo e il «+» con le azioni

- **Cosa vede l'utente.** Il «+» apre il pannello degli allegati (foto, file, scanner: già nella .6c) e sotto una fila
  **«Cosa vuoi fare»**: **Cerca sul web**, **Pensa di più**, e più avanti **Grafico**, **Pagina**, **Immagine**. La scelta
  diventa una pillola nel campo, che si toglie con la X. Al primo avvio un suggerimento, una volta sola, mostra la fila.
  La domanda, quando parte, passa dal campo alla bolla con un movimento solo.
- **Perché conta.** Le funzioni nuove si scoprono, come la fila degli strumenti di ChatGPT. **La ricerca sul web resta
  automatica** (V-16): Aria cerca da sola quando serve, come oggi; la pillola serve a **obbligarla**.
- **Come si fa.** PampAI da sola, nel pannello di `engine-media`. Ogni pillola aggiunge una riga al contesto in coda
  («l'utente ha scelto: cerca sul web»). **Pensa di più** manda quella domanda sola al modello profondo col ragionamento
  alto: nella precedenza di PA-12 la pillola sta sopra la scelta della conversazione. Consuma più quota gratuita (il
  ragionamento conta nei limiti, O-15) e lo dice; se non c'è un modello profondo gratuito, la pillola è spenta e dice
  perché. Grafico, Pagina e Immagine compaiono quando arrivano le loro sottofasi; il pannello è fatto per accoglierle
  senza rifarlo.
- **Peso:** medio (1). **Dove:** .6c. Decisione: **DC-3**.

#### C8 · Leggi ad alta voce

- **Cosa vede l'utente.** «Leggi» su qualunque risposta, con Stop; il codice si salta, un grafico si legge come una frase
  («Grafico a linee: la media sale da 6,2 a 7,4»).
- **Come si fa.** PampAI da sola: la voce del telefono di serie (gratis, senza rete, `C/voice/AriaSpeaker.kt`), la voce di
  Aria se scelta nelle impostazioni (consuma la quota del servizio). Il testo semplice dei blocchi arriva da P-42 (fino ad
  allora i blocchi si saltano).
- **Peso:** piccolo (½). **Dove:** .6b2.

#### C9 · Condividere ed esportare

- **Cosa vede l'utente.** Una risposta si condivide come testo (c'è), come **immagine** (la risposta disegnata in una
  card, grafici compresi) o come **PDF** impaginato. Dal menu della chat, **Esporta la conversazione** (Markdown o PDF). In
  Impostazioni, **Esporta tutte le chat**, per leggerle altrove.
- **Come si fa.** `rememberFluidShareImageRenderer`, `rememberFluidPdfWriter`; il PDF di un testo in Markdown oggi va
  costruito a mano pezzo per pezzo: **P-50** («Markdown → PDF e immagine») lo evita. «Esporta tutte le chat» è una copia
  **da leggere**, non da ripristinare (O-21): la copia vera è A9. Per chat lunghe con allegati l'esportazione va in un
  lavoro in sottofondo e si salva col selettore dei file, non col foglio di condivisione; il file temporaneo si cancella.
- **Peso:** medio (1). **Dove:** la risposta come immagine e PDF **anticipata in .21a** (V-7: per «da stampare» basta
  spesso questo, con ogni modello e senza gettoni in più); esportare la chat e tutte le chat in **.12**.
- **Rischi.** L'esportazione esce dal telefono in chiaro: lo dice il foglio prima di salvare.

#### C10 · Aptica e movimento

- **Cosa vede e sente l'utente.** Un tocco leggero quando mandi, uno appena percettibile quando la risposta finisce
  (`ReplyReady` c'è già nell'engine), uno sulla pressione lunga; i chip che entrano uno dopo l'altro; la bolla che si
  solleva quando la tieni premuta; le frecce delle versioni che sfumano; la pillola ↓ che arriva con la molla.
- **Come si fa.** PampAI da sola, con l'aptica dell'engine (`engine-ui/…/haptics/`) e solo le molle di `FluidMotion`.
  Rispetta «Riduci movimento» e l'aptica di sistema; un interruttore in Impostazioni (lo mostra la .9).
- **Peso:** piccolo (½, metà in .6b1 e metà in .6c).

#### C11 · La voce a mani libere

- **Cosa vede l'utente.** Un tasto «Parla con Aria»: lei ascolta, risponde a voce, e **il microfono si riapre da solo**
  dopo la risposta; un tocco la interrompe mentre parla; dopo qualche secondo di silenzio si ferma. Utile in cucina o in
  macchina (V-22).
- **Perché conta.** «Parla» è il punto 7 dei 15 delle app di oggi. Tra «niente» e la voce dal vivo vera (grande, forse non
  coi modelli gratuiti) c'è questa via di mezzo, a turni.
- **Come si fa.** PampAI da sola, con quello che ha già: la dettatura (`DualSttEngine`, anche quella del telefono, gratis),
  le risposte brevi della modalità voce (`AskMode.VOICE`) e la voce che legge (`AriaSpeaker`). Nessuna richiesta all'engine.
- **Peso:** medio (1). **Dove:** sottofase nuova **.26**, dopo la .12. Decisione: **DC-17**.

#### C12 · Quanto hai consumato oggi

- **Cosa vede l'utente.** Nel menu del modello, una riga: «Oggi: 38 domande con Gemini»; e, quando il servizio lo dice,
  quanto resta («Groq: ancora 12 richieste in questo minuto») (V-4).
- **Perché conta.** Trasforma l'ansia del piano gratuito in controllo; ChatGPT non lo mostra.
- **Come si fa.** I conteggi PampAI li ha già (i consumi, lo strumento `consumo`). Quanto resta lo dicono solo alcuni
  servizi, nelle risposte (Groq e OpenRouter sì, Gemini no): facoltativa **P-62** perché l'engine lo passi all'app. Mai un
  numero inventato: senza dato, si mostra solo il conteggio.
- **Peso:** piccolo (½). **Dove:** .9 (la pagina dei consumi).

### Le proposte in una tabella

| # | Proposta | Area | Peso (pacchetti) | Dove | Engine |
|---|---|---|---|---|---|
| D1 | Le schede delle app, subito dopo la .7a | telefono | grande (3, già nel piano) | .7b anticipata | P-03 (consegnata) |
| D2 | I grafici dei tuoi dati | telefono | dentro B2 | .21a | P-42 |
| D3 | «Oggi» nella pagina vuota | telefono | medio (1) | .7b | — |
| A1 | L'anima di Aria in un documento | cervello | piccolo (½) | .20a | — |
| A2 | Il carattere, scelto da te | cervello | medio (1) | .20b | — |
| A3 | «Tu»: nome, cosa sai di me, come rispondermi | cervello | medio (1) | .20a | — |
| A4 | Le proposte di Aria sulle tue istruzioni | cervello | piccolo (½) | .20b (se DC-9) | — |
| A5 | Il prompt nuovo e il banco del tono | cervello | grande (1½) | .20a | — |
| A6 | «Ricordi»: usati, ritratto, import, file | cervello | grande (1½) | .20c | P-51 facoltativa |
| A7 | Le chat passate come memoria | cervello | piccolo (½) | .20c | — |
| A8 | I progetti | cervello | medio (1) / grande (2½) | .22 | P-52 per i ricordi |
| A9 | La copia di Aria (salva e ripristina) | cervello | grande (2) | .24 (se DC-11) | P-61 |
| B1 | Il Markdown completo | si vede | piccolo (¾) | .6b2, .21a | P-43, P-44, P-47, P-60; P-53 |
| B2 | I grafici nella risposta | si vede | grande (1½) | .21a | **P-42** |
| B3 | Le pagine (HTML semplice) | si vede | grande (1½) | .21b | P-42, P-48 |
| B4 | Gli schemi | si vede | piccolo (¼) | .21b | P-49 facoltativa |
| B5 | «Le tue creazioni» | si vede | piccolo (½) | .21b | — |
| B6 | Le pagine vive (JavaScript isolato) | si vede | grande (2) | .23 (se DC-13) | P-54 |
| B7 | Le fonti del web | si vede | medio (1) | .7a | P-41 (R37) per Groq |
| B8 | Le immagini trovate, nella risposta | si vede | medio (1) | .25 | dalla R37 |
| B9 | Creare un'immagine da un testo | si vede | medio (1) | .25 (se DC-16) | dalla R37 |
| C1 | Il testo che arriva | interfaccia | piccolo (¼) | .6b1 | — |
| C2 | Lo scorrimento | interfaccia | piccolo (½) | .6b3 | P-45 |
| C3 | Stati ed errori, a parole | interfaccia | piccolo-medio (½) | .6b1 | — |
| C4 | Le azioni sui messaggi | interfaccia | grande (1½) | .6b2 | — |
| C5 | I suggerimenti di seguito | interfaccia | medio (¾) | .6b3 | **P-46** |
| C6 | Lo stato vuoto | interfaccia | piccolo (½) | .6b3 | — |
| C7 | Il campo e il «+» con le azioni | interfaccia | medio (1) | .6c | — |
| C8 | Leggi ad alta voce | interfaccia | piccolo (½) | .6b2 | — |
| C9 | Condividere ed esportare | interfaccia | medio (1) | .21a, .12 | P-50 |
| C10 | Aptica e movimento | interfaccia | piccolo (½) | .6b1, .6c | — |
| C11 | La voce a mani libere | interfaccia | medio (1) | .26 (se DC-17) | — |
| C12 | Quanto hai consumato oggi | interfaccia | piccolo (½) | .9 | P-62 facoltativa |

---

## 3. Le modifiche concrete a .6b e .6c

**Il problema.** La .6b del brief (`F6a-brief.md:5`) è già un pacchetto pieno. Con l'area C, contata con la scala del
piano (O-7), diventa circa **cinque pacchetti e tre quarti**; la .6c circa due. **Proposta: la .6b si divide in tre**,
come si è fatto con la .4a; ogni pezzo resta una cosa sola da rivedere.

**Due regole valgono per tutte e quattro.**
- **Dove si disegna il Markdown** (O-3, correzione della versione 1, che diceva «`AnswerBody.kt` è l'unico punto»: era
  falso). Oggi i punti sono **due**: la bolla dell'engine, `FluidAssistantBubble` (`F/chat/ChatMessages.kt:253`: chat e chat
  dei file), e `ResponseBody` (`F/chat/AnswerBody.kt:62`), che usa `FluidMarkdown` diretto **solo** nella card dell'overlay
  (`F/session/SessionCard.kt:270`). La .6b1 decide se l'overlay passa anche lui da un componente dell'engine con le stesse
  opzioni; in ogni caso P-42 deve valere in **tutti e due** i punti, e le prove della .21 girano in tutti e due.
- **L'ordine sotto una risposta** (V-15), perché tante cose buone insieme sembrano una demo tecnica: testo (coi grafici
  dentro) → scheda della .7b (una) → «Fonti» → «Ricordi usati» → azioni → **al più una** card (ricordo **o** istruzione)
  → **una sola** fila di chip (prima quelli d'azione, poi i suggerimenti, al più quattro in tutto). Le card di proposta di
  A4 al più una al giorno.

### .6b1 · La pagina e la risposta (il perimetro di oggi, più tre cose) — grande (2)

**Resta com'era:** `ChatRoute` su `FluidScreen(toolbar = { })` (via `F/chat/ChatTopBar.kt`), le bolle sul vetro
`22/22/22/6`, `FluidRevealingText(Streaming)`, `FluidAssistantStatusRow` + `FluidAssistantReasoning` con le frasi di P-05,
`FluidModelWords` nel chip del modello, `FluidModelTipCard`, la chat dei file allineata.

**Si aggiunge:**
1. **C1** — l'arrivo del testo regolato: `lagMillis` ~300 ms, taglio netto su «Rigenera», i marcatori `[[…` a metà
   nascosti mentre il testo arriva.
2. **C3** — i limiti gestiti: la riserva automatica detta in una riga; il riprovo da solo per le attese brevi (con
   Annulla, mai dopo un'azione); il limite del giorno a parole; chiave rifiutata, offline, l'icona della chat temporanea; la
   notifica a fine risposta tenuta, con le frasi nuove.
3. **C10** (metà) — l'aptica della risposta finita e il movimento della fine risposta.
4. La decisione sui **due punti del Markdown** (sopra).

**Prove d'uscita in più:** una risposta lunga su Groq (che arriva a blocchi grossi) senza salti di layout, sul Tab S9 a
120 FPS **e** su un telefono di fascia media o un emulatore con la CPU limitata (V-12), col testo mostrato mai più di mezzo
secondo indietro; «Rigenera» che taglia; nessun `[[` visibile in nessun fotogramma; un limite breve che riprova da solo e
uno del giorno con i suoi tasti; la riserva automatica detta sotto la risposta; nessun riprovo dopo un'azione; «Riduci
movimento» acceso; un'uscita dall'app a metà risposta con la notifica.

### .6b2 · Le azioni — grande (2)

1. **C4** — la riga sotto l'ultima risposta (e con un tocco sulle precedenti), le varianti di Rigenera, «Chiedi a un altro
   servizio», 👍 e 👎 che rifà secondo il motivo (il salvataggio del motivo aspetta la .15), il foglio della pressione lunga
   con **Copia come testo semplice** e **Nuova chat da qui** (copia vera in Room, O-6).
2. **C8** — «Leggi ad alta voce» con la voce del telefono, e quella di Aria se scelta.
3. **B1** — la selezione nella bolla se P-43 è arrivata; altrimenti «Seleziona testo» nel foglio. I colori del codice se
   P-44 è arrivata.

**Prove d'uscita:** ogni variante di Rigenera crea una versione nuova con le frecce; ogni motivo del 👎 fa la sua azione;
«Nuova chat da qui» con i messaggi del ramo, i record degli scambi, il riassunto del ramo e gli allegati, senza i turni
privati, con la chat temporanea che resta temporanea, e cancellando una delle due chat **i file dell'altra restano**; la
selezione di una parte copiata giusta; «Leggi» che si ferma con Stop e salta il codice; un blocco di codice con `[[1, 2]]`
mostrato e copiato intero (dopo P-60).

### .6b3 · L'aiuto — medio-grande (1¾)

1. **C5** — i suggerimenti di seguito (P-46 riscritta, la riga di prompt, l'interruttore), se **DC-2** li vuole, con le
   regole di sicurezza di O-5.
2. **C6** — lo stato vuoto coi quattro suggerimenti, «Riprendi l'ultima chat» senza titolo, nessun ricordo in vista.
3. **C2** — la pillola ↓; **la domanda in cima** se **DC-1** la vuole e P-45 è arrivata (altrimenti un ritocco dopo).
4. **L'ordine sotto una risposta** applicato a tutto quello che c'è a questo punto.

**Prove d'uscita:** i suggerimenti compaiono solo a risposta finita e quando c'è un passo utile, mai a voce, dopo un
errore o dopo un turno che ha letto web, schermo, notifiche o allegati; spariscono al primo tasto; non tolgono posto ai chip
d'azione; una domanda nata da un suggerimento **non** crea ricordi né proposte; lo stato vuoto senza parole dei ricordi né
titoli; la pillola ↓ risalendo a metà risposta; il prompt ancora sotto il tetto della .2a con la riga dei suggerimenti.

### .6c · Il campo (il perimetro di oggi, più due cose) — grande (2)

**Resta com'era:** `fluidAssistantField`, il pannello allegati di `engine-media`, il solo ritaglio (P-06), la consegna
animata (P-07), `FluidPasteButton`.

**Si aggiunge:**
1. **C7** — nel «+» la fila **«Cosa vuoi fare»** con **Cerca sul web** e **Pensa di più** (se **DC-3** la vuole), come
   pillole nel campo che si tolgono; il suggerimento della prima volta; il pannello pronto per Grafico, Pagina e Immagine.
   La precedenza di PA-12 si aggiorna: la pillola vale per una domanda e sta sopra la scelta della conversazione.
2. **C10** (l'altra metà) — la domanda che passa dal campo alla bolla con un movimento solo, l'aptica dell'invio.

**Prove d'uscita in più:** una pillola che arriva al contesto in coda e sparisce dopo l'invio; la ricerca automatica che
funziona anche senza pillola; «Pensa di più» che usa il modello profondo per quella domanda sola e torna al modello della
chat dopo; la pillola spenta, con la spiegazione, quando non c'è un modello profondo gratuito; il movimento dell'invio con
«Riduci movimento».

### Cosa **non** entra in .6b e .6c

Il prompt nuovo, l'anima, «Tu» e il carattere (.20a, .20b), i ricordi usati (.20c), i grafici, le pagine e la risposta
come PDF (.21a, .21b), le fonti numerate (.7a), il salvataggio del motivo del 👎 (.15). Sono «cervello» o «cose da vedere»,
e la regola di Alessio è che vengono dopo la fase in corso; in .6b e .6c va solo l'interfaccia che altrimenti si rifarebbe
due volte. L'unica eccezione possibile è la .20a, se Alessio risponde sì a DC-6.

---

## 4. Le richieste all'engine

**Prenotazione dei numeri** (O-22): P-31…P-41 la R37, **P-42…P-54 questo piano**, P-55…P-57 la .6a (vetro del
cassetto, ricerca nella barra, riga del cassetto evidenziata), **P-60…P-62 le richieste nuove di questa versione**. La prenotazione la scrive l'orchestratore in `STATO.md`.

| # | Cosa | Per | Grandezza | Quando | Chi altro la userebbe | Nel documento 02 |
|---|---|---|---|---|---|---|
| **P-42** | **I blocchi disegnati dall'app** in `FluidMarkdown` **e** in `FluidAssistantBubble`: per una lingua (`grafico`, `pagina`…) l'app disegna il blocco; aperto mentre il testo arriva = segnaposto, chiuso = disegno, **rimasto aperto a fine risposta** = codice; letto una volta sola, a chiusura; un testo semplice del blocco per voce, copia (anche la copia «intera» di oggi) e condivisione | .21a, .21b (B2, B3, B5, C8) | media | **gruppo 2**: appena DC-12 e DC-13 sono decise | le card del «Chiedi ad Aria» delle altre app, se un giorno mostrano grafici; forse Notes e Archive | ex P-33 |
| P-43 | **Testo selezionabile nella bolla**, senza rubare la pressione lunga, con azioni dell'app nel menu della selezione («Chiedi ad Aria», «Cita») | .6b2 (B1) | piccola | **gruppo 1, subito**, urgenza alta (V-14) | tutte le app col kit della chat: Mail, Archive, la tastiera | ex P-37 |
| P-44 | **Colori della sintassi** nei blocchi di codice di `FluidMarkdown` (lo spostamento di `FluidSyntax` da `engine-viewer` è una scelta dell'engine), e la descrizione «Blocco di …» per TalkBack, oggi definita e mai letta | .6b2 o .21a (B1) | piccola-media | gruppo 1 se c'è posto, se no gruppo 2 | ogni app con `FluidMarkdown`: Notes, Archive, le pagine delle novità | ex P-36 |
| P-45 | **La domanda in cima**: in `FluidFollowBottom` una regola in cui la domanda mandata sale in cima e la lista non insegue il fondo, con lo spazio in fondo che serve | .6b3 (C2) | piccola-media | **gruppo 1, subito** (se DC-1 = A; si può mandare prima e ritirare) | le chat dei file e di testo di «Dalle app»; ogni chat lunga dell'ecosistema | nuova |
| P-46 | **I chip contati per tipo** in `engine-ai`: `ChipParser` restituisce separati tre chip d'azione e tre di seguito, cerca i marcatori solo fuori dai blocchi di codice e nelle ultime righe (riscritta: la fila di chip che entra dopo la risposta c'è già nella bolla, O-4) | .6b3 (C5) | piccola | **gruppo 1, subito**; non facoltativa se DC-2 = A | il «Chiedi ad Aria» di tutte le app | ex P-40 (riscritta) |
| P-47 | **I tag HTML semplici nel Markdown**: `sub`, `sup`, `br` (anche nelle tabelle), `u`, `mark`, `kbd`, `details`; tutto il resto resta testo | .21a (B1, ponte delle formule) | piccola | gruppo 2 | Notes, Archive, Mail (anteprime) | nuova |
| P-48 | **Un ripulitore HTML comune** accanto a `FluidWebContent`: tag e attributi ammessi, SVG (`foreignObject`, `use`, `animate`/`set`, `xlink:href`), CSS (`url()`, `@import`, `position: fixed`), schemi dei link ammessi (solo `https:`, `mailto:`), la CSP da mettere nel file condiviso (O-13) | .21b (B3, B4) | media | gruppo 2; nasce in PampAI e poi passa all'engine | **Mail** (il corpo delle mail), Archive (i file HTML) | ex P-34 |
| P-49 | **`FluidSvgImage` pubblico** (il pittore SVG del visore), con un tetto di dimensione e niente riferimenti esterni | .21b (B4) | piccola-media | gruppo 2, facoltativa | Archive, Notes, Gallery | ex P-35 |
| P-50 | **Markdown → PDF e immagine** con lo stesso parser (e i blocchi di P-42 disegnati) | .21a (C9) | media | gruppo 2 (anticipata: serve alla .21a, non più alla .12) | Notes (esportare una nota), Archive, Mail (stampa) | ex P-39 |
| P-51 | **Uno spazio in testa a `FluidMemoryPage`**, la sezione «Sempre» e l'etichetta dei ricordi importati (oggi «Dalla memoria di prima») | .20c (A6) | piccola | gruppo 3, facoltativa | le app che mostrano i ricordi proposti | ex P-31 |
| P-52 | **I ricordi divisi per progetto** in `AiMemoryBook` | .22 (A8) | media | gruppo 3, solo se DC-15 = B | Notes, se un giorno ha i quaderni con la memoria | nuova |
| P-53 | **Le formule disegnate** in `FluidMarkdown` (almeno apici, pedici, frazioni, radici) | B1 | grande | gruppo 3, secondo DC-14 | Notes (appunti di matematica), Archive, ClasseViva | ex P-38 |
| P-54 | **La pagina viva**: una WebView separata con JavaScript e senza rete, ponte, memoria del browser né permessi; **con le prove di rete obbligatorie** di B6 (WebSocket, WebRTC, `sendBeacon`…) e il modo in cui spegne WebRTC | .23 (B6) | grande | gruppo 3, solo se DC-13 = B o dopo l'uscita | probabilmente nessuna: le altre app vogliono il contenitore chiuso | nuova |
| **P-60** | **Il difetto dei chip nel codice**: `ChipParser.extract` (`AiOrchestrator.kt:2222`) toglie `[[…]]` anche dentro i blocchi di codice: `np.array([[1, 2]])` diventa `np.array()` nel testo mostrato e copiato (O-4) | difetto di oggi; B1 | piccola | **gruppo 1, subito, da sola** | ogni app che riceve testo di Aria col codice | nuova |
| **P-61** | **Esportare e reimportare la cassaforte dei ricordi** con tutti i campi (fonte, date, scadenza, «sempre», fissato, testo di prima, app d'origine), cifrata con una chiave data dall'app | .24 (A9) | piccola-media | gruppo 3, se DC-11 = A | ogni app che usa `engine-ai-memory`; l'account Pampa (.14) | nuova |
| **P-62** | **I limiti rimasti dei servizi**: quando un servizio dice quanto resta (le intestazioni di Groq, le informazioni della chiave di OpenRouter), l'engine lo passa all'app con l'uso della chiamata | .9 (C12) | piccola | gruppo 3, facoltativa | ogni app con l'IA e la pagina dei consumi | nuova |

**Gli altri numeri del documento 02:** ex P-32 (il modello del significato sul telefono) non è una richiesta: resta com'è
nella .18 coi modelli di Gallery. Ex P-41 (la voce dal vivo) non si chiede ora (C11 è la via di mezzo, § 7).

**Una dipendenza dalla R37:** B7 su Groq aspetta **P-41 della R37** (la ricerca web di Groq da sistemare); B8 e B9
aspettano i modelli d'immagine di **P-33** e la ricerca di **P-35** della R37.

**I gruppi** (O-8: le richieste che servono alla .6b vanno mandate **ora**, non dopo la R37, se no la .6b userà sempre i
ripieghi e lo scorrimento si rifarebbe dopo):
1. **Gruppo 1, subito**, piccolo e a parte (tocca `engine-ai-ui` ed `engine-ai`, non i moduli della R37): **P-60**, **P-43**,
   **P-46**, **P-45**, e **P-44** se l'engine ha posto.
2. **Gruppo 2**, appena DC-12 e DC-13 sono decise e prima della .21a: **P-42** (la più importante), **P-50**, **P-47**,
   **P-48**, **P-49**.
3. **Gruppo 3**, solo dopo le risposte di Alessio: P-51, P-52, P-53, P-54, P-61, P-62.

---

## 5. Un ordine consigliato

### Le sottofasi, coi pesi rifatti

| Sigla | Titolo | Cosa fa | Pacchetti | Dipende da |
|---|---|---|---|---|
| **.6b1** | La pagina e la risposta | il perimetro di oggi della .6b + C1, C3, metà C10 | 2 | .6a, R36 |
| **.6b2** | Le azioni | C4, C8, la selezione e i colori di B1 | 2 | .6b1; P-43, P-44, P-60 (con ripieghi) |
| **.6b3** | L'aiuto | C5, C6, C2, l'ordine sotto la risposta | 1¾ | .6b2; P-46 (per C5), P-45 (con ripiego) |
| **.6c** | Il campo | il perimetro di oggi della .6c + C7, metà C10 | 2 | .6b3 |
| .7a | + le fonti del web (B7) | come nel piano, più B7 | 2 (era 1) | .6c; P-41 (R37) per Groq |
| .7b | + «Oggi» (D3), anticipata (D1) | come nel piano, più D3 | 4 (era 3) | .7a; P-03 (consegnata); i campi delle app, un dominio alla volta |
| **.20a** | La voce di Aria | A1, A3, A5 (anima, «Tu», prompt nuovo, banco del tono con ChatGPT) | 3 | .6c; nessuna richiesta all'engine |
| **.20b** | Il carattere | A2, A4 | 1½ | .20a |
| **.20c** | I ricordi alla luce del sole | A6 (con «Ricordi usati»), A7 | 2 | .20b; P-51 facoltativa |
| **.21a** | I grafici e la condivisione | C9 (la risposta come immagine e PDF), B2 con D2, i tag di B1, il ponte delle formule, la pillola Grafico | 3 | **P-42**, P-50, P-47 |
| **.21b** | Le pagine | B3 (segnaposto nella storia, tetti, ripulitore), B4, B5, la pillola Pagina | 2 | .21a; P-48 (o il ripulitore di PampAI) |
| .22 | I progetti | A8 | 1 leggera / 2½ completa | .20b; schema Room; P-52 se coi ricordi |
| .23 | Le pagine vive | B6 | 2 | .21b; **P-54** con le prove di rete |
| .24 | La copia di Aria | A9 | 2 | .20c; P-61 |
| .25 | Le immagini nella chat | B8, B9 | 2 | la R37 (P-33, P-35) |
| .26 | A mani libere | C11 | 1 | .6c |

**Nelle sottofasi del piano che già ci sono:** .8 + i grafici nella card dell'overlay (¼); .9 + «Aria e tu»
nell'onboarding dopo «Come vuoi Aria?», «Porta qui i tuoi ricordi» per chi arriva da un'altra app (V-3), gli interruttori
di suggerimenti, aptica e voce di lettura, C12 (1); .12 + esportare la chat e tutte le chat (½; la risposta come PDF passa
alla .21a); .15 + il motivo del 👎 e la versione del prompt nella diagnostica (¼); .18 + le chat passate per significato.

**Il conto** (nella scala del piano):
- **la chat rifatta** (.6b1….6c): circa 7¾ pacchetti invece dei 2 della .6b e .6c di oggi: **+5¾**;
- **.7a e .7b**: **+2**;
- **il nucleo nuovo** (.20a, .20b, .20c, .21a, .21b): **11½**;
- **le aggiunte a .8, .9, .12, .15**: **+2**;
- **totale del nucleo consigliato: circa 21 pacchetti**;
- **le parti facoltative**: .22 (1–2½), .23 (2), .24 (2), .25 (2), .26 (1): fino a **circa 9½** in più, cioè **circa 30**
  con tutto.

### L'ordine

1. **Ora.** Ad Alessio le domande DC-1…DC-4 (servono ai brief della .6b e della .6c) e DC-5, DC-6 (decidono l'ordine dopo
   la .6c). All'engine il **gruppo 1** (P-60, P-43, P-46, P-45, forse P-44).
2. **Come da piano:** unione della .6a, adozione della R36, poi **.6b1 → .6b2 → .6b3 → .6c**.
3. **Se DC-6 = A: .20a subito dopo la .6c**, mentre l'engine prepara la R37 (non tocca l'engine, quindi non ritarda le altre
   app; se la R37 arriva prima della fine, la .20a si ferma al punto giusto e riprende dopo la parte PampAI della R37).
4. **La fase in corso** (R37: foto, immagini nelle risposte per la tastiera, trascrizione, il nano), come deciso.
5. **.7a** con le fonti del web (B7; su Groq dopo P-41), poi **.7b** anticipata con «Oggi» (D1, D3): i domini si accendono
   quando le app mandano i campi.
6. **.20a** (se non già fatta) **→ .20b → .20c**: non aspettano l'engine. DC-7…DC-10 prima del brief della .20a.
7. **.22 leggera qui**, prima dei grafici, se DC-5 dice che Aria serve soprattutto per studiare (V-8); se no, dopo la .21b.
8. **.21a → .21b**, appena P-42 è arrivata. DC-12…DC-14 prima del brief della .21a, **dopo** il giro di prova di 20
   domande coi modelli gratuiti sul formato dei grafici e la prova di 10 domande di matematica (V-21). Se Aria serve per
   studiare e la prova delle formule va male, P-53 entra prima della .21a.
9. Il resto dell'onda 3 come da piano, con le aggiunte sopra: **.8 → .9 → .12 → .15 → .18**.
10. Le parti facoltative secondo le risposte: **.24** (DC-11), **.25** (DC-16, dopo la R37), **.26** (DC-17), **.23** (DC-13,
    consigliata dopo l'uscita).
11. **Alla fine**: le tre domande regine sul telefono, accanto a ChatGPT (§ 1).

### Cosa dipende da cosa

- **I grafici e le pagine (.21a, .21b) dipendono da P-42.** È l'unica richiesta all'engine che blocca una sottofase nuova
  del nucleo: va mandata appena DC-12 e DC-13 sono decise.
- **La .21 non dipende più dal prompt della .20a**: il formato dei blocchi entra nel contesto in coda solo quando serve
  (O-15).
- **La .6b non dipende dall'engine**: ogni pezzo che chiede una P ha un ripiego (il foglio per la selezione, la pillola ↓
  per lo scorrimento). Eccezione: **i suggerimenti (C5) aspettano P-46**; se non arriva in tempo, C5 slitta a un ritocco
  dopo la .6c invece di competere coi chip d'azione.
- **.22, .23, .24, .25, .26 non bloccano nessuno**: si possono spostare dopo l'uscita senza toccare il resto.
- **Lo schema Room** (O-6): .6b1, .6b2, .6b3, .6c, .20a, .20b, .21a, .21b **non** lo toccano (il carattere vale per tutte
  le chat; «Tu» è nella cassaforte; «Nuova chat da qui» usa le tabelle che ci sono; le creazioni stanno nell'indice di
  `engine-search`). **Lo possono toccare:** .20c (gli id dei «Ricordi usati», se il brief sceglie una colonna invece del
  record dello scambio), .15 (il motivo del 👎, se in Room), **.22** (sì, i progetti). .24 non cambia lo schema ma deve
  conoscerlo (il file porta la versione). Una sottofase alla volta cambia lo schema (PA-14).

---

## 6. Le domande per Alessio

Solo decisioni di prodotto, in ordine di urgenza. Ognuna sta in piedi da sola, per uno strumento a scelta multipla. Le
prime quattro servono ai brief della .6b e della .6c; la 5 e la 6 decidono l'ordine subito dopo; le altre servono prima
della .20a, della .21 e delle parti facoltative. Il tetto del prompt (la DC-8 della versione 1) non è più una domanda: lo
decide il banco con una regola (A5), e Alessio viene interpellato solo se il consumo cresce più del 25% (V-19).

**DC-1 · Quando mandi una domanda, cosa fa lo schermo?**
Prima di rispondere, prova su ChatGPT o Claude: manda una domanda che avrà una risposta lunga e guarda se la tua domanda
sale in cima allo schermo mentre la risposta si scrive sotto.
- **A · La domanda sale in cima** — la risposta si scrive sotto e la leggi dall'inizio, ferma; se risali, una pillola ↓ ti
  riporta giù.
- **B · Lo schermo segue la risposta** — come oggi: scende man mano che la risposta si allunga; in più la pillola ↓.
- **Consiglio: A**, se nella prova ti è piaciuto: con le risposte lunghe non devi leggere un testo che si muove. Serve un
  piccolo lavoro dell'engine; se non arriva in tempo, per qualche settimana resta B e poi si passa ad A con un ritocco.

**DC-2 · Dopo una risposta, Aria ti suggerisce cosa chiedere?**
Per esempio, sotto una spiegazione: «Mettilo in una tabella» · «E per il compito di venerdì?».
- **A · Sì, solo quando c'è un passo utile** — li scrive Aria in fondo alla risposta, due o tre, mai generici; si spengono
  dalle impostazioni.
- **B · Sì, sempre** — li scrive un secondo modello dopo ogni risposta: più regolari, ma ogni risposta consuma una richiesta
  in più dei piani gratuiti.
- **C · No** — spenti di serie, si accendono dalle impostazioni.
- **Consiglio: A**: costa quasi niente, non consuma richieste in più e non riempie la chat.

**DC-3 · Un tasto «Pensa di più» per le domande difficili?**
Nel «+» del campo, una scelta che manda quella domanda sola al modello più forte, che ragiona più a lungo prima di
rispondere.
- **A · Sì, per una domanda sola** — poi si torna al modello di sempre.
- **B · No** — per cambiare modello resta il chip del modello, che vale per tutta la chat.
- **Consiglio: A**: ChatGPT e Gemini lo mettono in vista, ed è comodo per un problema di matematica in mezzo a una chat
  normale. Consuma più quota gratuita, e Aria lo dice.

**DC-4 · I pollici 👍 e 👎 sotto le risposte?**
- **A · Sì, e il 👎 rimedia** — chiede «cosa non va?» in un tocco e rifà la risposta: più corta, più semplice, con un altro
  servizio; «il tono» apre la pagina del carattere.
- **B · No** — niente pollici; per rifare c'è «Rigenera».
- **Consiglio: A**: un 👎 che non fa niente si smette di toccarlo; così serve dal primo giorno.

**DC-5 · Per cosa userai Aria di più?** (più risposte possibili)
- **Studiare** — spiegazioni, esercizi, ripasso.
- **Scrivere** — mail, messaggi, testi.
- **Curiosità e domande veloci.**
- **Il telefono e le app Pampa** — voti, compiti, meteo, autobus, sveglie, musica.
- **Nessun consiglio**: è la tua risposta che decide l'ordine. Se c'è «Studiare», le formule e i progetti salgono prima dei
  grafici; se c'è «Il telefono e le app Pampa», «Oggi» e le schede vengono per prime.

**DC-6 · La voce di Aria subito, prima di foto e trascrizione?**
La tua regola è «prima la fase in corso (foto, immagini, trascrizione), poi il resto». La «voce di Aria» (la sua
personalità scritta per bene, il prompt nuovo, la pagina «Tu» col tuo nome e come vuoi le risposte) è il rimedio più
diretto al «sembra l'API grezza» e non ha bisogno dell'engine.
- **A · Sì, subito dopo la chat rifatta** — mentre l'engine prepara foto e trascrizione, senza ritardare le altre app.
- **B · No, dopo la fase in corso** — come deciso.
- **Consiglio: A**: cambia ogni risposta da subito, e PampAI lo fa nei giorni in cui comunque aspetterebbe l'engine.

**DC-7 · Quanta personalità ha Aria di serie?**
- **A · Sobria** — cortese e neutra: «L'inflazione è l'aumento generale dei prezzi nel tempo.»
- **B · Calda e diretta** — con un filo di spirito, onesta quando non sa, niente complimenti finti né emoji: «In breve: con
  gli stessi soldi compri meno cose. Ti spiego perché succede.»
- **C · Espressiva** — entusiasta, battute ed emoji: «Ah, l'inflazione! 💸 Il ladro silenzioso del portafoglio…»
- **Consiglio: B**: è quello che il prompt dice già («calda e diretta») reso un carattere vero, ed è la più stabile coi
  modelli piccoli, che esagerano i caratteri forti. Chi vuole di più sceglie «Amichevole».

**DC-8 · Come scegli il carattere di Aria?**
- **A · Solo scrivendo** — nel campo «Come vuoi che ti risponda».
- **B · Cinque caratteri pronti, più il campo** — Equilibrata, Essenziale, Amichevole, Professionale, Prof paziente; ognuno
  con un tasto «Prova» che ti fa vedere una risposta vera; più lunghezza ed emoji.
- **C · Come B, più caratteri creati dai tuoi testi** — incolli tre cose scritte da te e Aria impara lo stile (più avanti).
- **Consiglio: B**: scegliere è più facile che scrivere, e il campo resta per i dettagli. Se ti manca un carattere nella
  lista, dimmelo.

**DC-9 · Aria può proporti di cambiare come ti risponde?**
Per esempio, dopo che le hai detto due volte «più corto»: «Vuoi che d'ora in poi risponda più corto?» Sì / No.
- **A · No, mai** — cambia solo se lo cambi tu nella pagina «Tu».
- **B · Sì, propone e decidi tu** — al più una proposta al giorno, solo da cose che hai scritto tu, con Annulla; la sua
  personalità non la tocca mai.
- **C · Sì, e cambia da sola** — senza chiederti.
- **Consiglio: B**: è comoda e sicura. C è sconsigliata: un testo letto su una pagina web potrebbe «convincerla» a
  cambiarsi, ed è proprio così che vengono attaccati gli assistenti che si riscrivono da soli.

**DC-10 · La personalità di Aria la puoi leggere o cambiare?**
- **A · Nascosta.**
- **B · La leggi e la scarichi, ma non la modifichi** — nella pagina «Aria».
- **C · La puoi modificare** — con «Ripristina l'originale».
- **Consiglio: B**: la personalità migliora con le versioni di PampAI; se la modifichi, la tua copia non riceve più i
  miglioramenti. Per personalizzare ci sono il carattere e la pagina «Tu».

**DC-11 · Se cambi telefono o reinstalli PampAI, cosa succede a chat e ricordi?**
Oggi PampAI non ha copia di sicurezza: cambiando telefono Aria dimentica tutto di te.
- **A · Un file di copia adesso, e il passaggio automatico con l'account Pampa più avanti** — «Salva tutto» crea un file
  protetto da una frase segreta, «Ripristina» lo rimette su qualunque telefono; le chiavi dei servizi si rimettono a mano.
- **B · Solo con l'account Pampa, più avanti** — nessun file nel frattempo.
- **C · Niente** — si possono solo esportare le chat da leggere.
- **Consiglio: A**: «ti conosce» non regge se un telefono perso cancella tutto. Costa circa due pacchetti.

**DC-12 · Quando Aria disegna un grafico?**
I grafici possibili sono barre, linee, ciambella, indicatore e cifre in evidenza, sempre con «Mostra i dati».
- **A · Da sola coi dati delle tue app, e quando glielo chiedi** — voti, consumi, meteo: se un grafico aiuta lo fa;
  con numeri che conosce lei, solo se lo chiedi.
- **B · Da sola anche coi numeri che conosce lei** — per esempio la popolazione delle città italiane.
- **C · Solo quando glielo chiedi.**
- **Consiglio: A**: un grafico rende i numeri credibili, quindi da sola li usa solo quando i numeri sono veri.

**DC-13 · Aria può creare pagine?**
Una «pagina» è un foglio impaginato, aperto a tutto schermo e salvabile in PDF: una scheda da ripassare, una tabella larga,
uno schema disegnato.
- **A · Pagine semplici ora, pagine interattive dopo l'uscita** — quelle interattive (quiz, cursori) solo se si possono
  davvero chiudere a internet.
- **B · Anche le pagine interattive prima dell'uscita.**
- **C · Niente pagine** — per stampare basta salvare la risposta come PDF.
- **Consiglio: A**: le pagine semplici sono sicure e coprono schede e schemi; le interattive chiedono molto lavoro
  all'engine e coi modelli gratuiti vengono male. In ogni caso il PDF della risposta arriva prima delle pagine.

**DC-14 · Le formule di matematica e fisica.**
Oggi Aria le scrive con i simboli del testo (x², √, ½), e una frazione lunga si legge male.
- **A · Prima una prova di 10 domande del liceo, poi decidi** — intanto frazioni e radici più leggibili; le formule
  disegnate davvero prima dell'uscita solo se la prova va male.
- **B · Formule disegnate davvero, prima dell'uscita** — è un lavoro grande per l'engine.
- **C · Come oggi.**
- **Consiglio: A**: si decide guardando risposte vere invece che a occhio. Se usi Aria per studiare (DC-5), la soglia per
  passare a B è bassa.

**DC-15 · I progetti** (cartelle come «Matematica» o «Viaggio», con istruzioni e carattere propri).
- **A · Progetti semplici** — nome, istruzioni e carattere del progetto, chat raggruppate; prima dei grafici se usi Aria per
  studiare.
- **B · Progetti completi** — anche i file e i ricordi del progetto.
- **C · Dopo l'uscita.**
- **Consiglio: A**: un progetto per materia dà gran parte del valore con un pacchetto solo; file e ricordi si aggiungono
  dopo se servono.

**DC-16 · Aria crea immagini da una descrizione?**
Per esempio «disegnami un gatto astronauta ad acquerello». La fase in corso porta la modifica delle foto, non la creazione
da zero.
- **A · Sì, coi modelli a pagamento** — con «Solo modelli gratuiti» acceso è spenta e lo dice.
- **B · Non ora.**
- **Consiglio: A**: è una delle funzioni che si notano di più nelle app grandi, e usa gli stessi modelli che arrivano con la
  modifica delle foto. Costa un pacchetto.

**DC-17 · Parlare con Aria a mani libere?**
- **A · Come oggi** — detti la domanda, e la risposta si può far leggere.
- **B · Conversazione a mani libere a turni** — lei ascolta, risponde a voce e il microfono si riapre da solo; un tocco la
  interrompe. Utile in cucina o in macchina.
- **C · Voce dal vivo vera** — come Gemini Live: lavoro grande per l'engine, e forse non disponibile coi modelli gratuiti.
- **Consiglio: B** se ti capita di usare il telefono con le mani occupate: costa un pacchetto e PampAI ha già tutti i pezzi.
  Altrimenti A.

---

## 7. Cosa resta fuori, e perché

| Cosa | Perché resta fuori |
|---|---|
| **Agenti attivi 24/7, compiti lunghi in sottofondo, strumenti di programmazione** (eseguire codice) | fuori dalla richiesta di Alessio: solo chat normale |
| **La voce dal vivo** (conversazione continua e interrompibile, come Gemini Live) | grande per l'engine (ex P-41 del documento 02), forse non coi modelli gratuiti; c'è la via di mezzo a turni (C11, DC-17) |
| **La memoria che si riscrive da sola in sottofondo** (come «Dreaming» di ChatGPT) | consuma la chiave dell'utente senza che lo sappia e produce ricordi sbagliati difficili da vedere; il dopo-turno della .3, A7 e «Ricordi usati» bastano |
| **Far riscrivere ad Aria la propria anima** | il rischio documentato sugli agenti che si riscrivono; c'è la via sicura di A4 |
| **Pagine che chiamano il modello da dentro** (come `window.claude.complete` degli artifacts) | consumo e abuso della chiave dell'utente; troppo presto anche se arrivano le pagine vive |
| **Link pubblici per condividere una chat** | servono un server e un posto dove tenere le chat di altri: PampAI non ne ha; si condivide come testo, immagine, PDF, file |
| **Ricerca approfondita** (deep research) | molte chiamate e molti gettoni a ogni domanda; **da riconsiderare subito dopo B7** (V-26): con Gemini gratuito e le fonti numerate potrebbe essere la «magia» a costo più basso che resta |
| **Canvas per scrivere a quattro mani** | utile ma grande; la selezione con «Chiedi ad Aria» (P-43) e le pagine coprono i casi più comuni. Dopo l'uscita, se serve (l'engine ha già `FluidRichTextEditor`) |
| **Schede di servizi di terzi** (mappe interattive, ristoranti, borsa) | chiavi e quote di altri servizi; il ruolo lo fanno le app Pampa con le loro schede (.7b), «Oggi» (D3) e la cartolina della mappa (.7a) |
| **Caratteri creati dai tuoi testi** | un passo in più (DC-8, opzione C); prima si vede se i cinque caratteri bastano |
| **Importare le chat intere da ChatGPT o Claude** | formati diversi e file grandi; si importano i **ricordi** (A6), che sono quello che conta per «ti conosce» |
| **Confrontare due modelli fianco a fianco** | «Chiedi a un altro servizio» (C4) e le frecce delle versioni lo fanno già, uno dopo l'altro |
| **La sincronizzazione continua fra tablet e telefono** | è dell'account Pampa (.14, già nel piano); qui c'è la copia a mano (A9) |

---

## 8. Rilievi e risposte

Una riga per rilievo. **Accolto** = applicato nel testo; **in parte** = applicato con una scelta diversa, detta;
**non accolto** = con il motivo. Dove i due revisori si contraddicono, la riga lo dice.

### Revisione Opus (O-1…O-23)

| # | Gravità | Esito | Cosa cambia, o perché no |
|---|---|---|---|
| O-1 | bloccante | **accolto** | B3: la pagina nella storia diventa un segnaposto, il blocco intero torna solo quando la si cambia; tetto 64 KB; la prova «pagina + 5 domande su Groq». Grafici: resta il JSON corto. Immagini (B8, B9): segnaposto |
| O-2 | bloccante | **accolto** | B3: misura nel prompt (~3.000 gettoni), tetto di uscita fino a 8.000 solo nel turno della pagina, «Pagina interrotta · Riprova»; P-42: blocco rimasto aperto = codice |
| O-3 | importante | **accolto** | § 3: i due punti del Markdown (bolla e `ResponseBody`), P-42 in tutti e due; `contentKey` tolto dalle aggiunte di C1 |
| O-4 | importante | **accolto** | C5 riscritta (non «PampAI da sola»), P-46 riscritta in `engine-ai` e non facoltativa, prompt dei chip senza contraddizione; il difetto del codice è la nuova **P-60**, subito e da sola |
| O-5 | importante | **accolto** | C5: niente suggerimenti dopo letture esterne, ≤ 60 caratteri, domanda «suggerita» che non conta per ricordi, dopo-turno e A4; nelle prove della .6b3 |
| O-6 | importante | **accolto** | il carattere per una chat sola si toglie (vale per tutte, per progetto in .22); § 5 dice chi tocca lo schema (.20c forse, .15 forse, .22 sì); «Nuova chat da qui» contata ½ con la copia vera in Room |
| O-7 | importante | **accolto** | pesi rifatti; la .6b in tre (.6b1, .6b2, .6b3); la .20 in tre, la .21 in due; il conto in testa (§ 1) e al § 5: nucleo ~21, tutto ~30 |
| O-8 | importante | **accolto** | gruppo 1 subito (P-60, P-43, P-46, P-45, forse P-44); P-42 con data unica (gruppo 2, dopo DC-12/13); DC-1 dice onestamente che A può arrivare dopo |
| O-9 | importante | **accolto** | B7: dipende da P-41 della R37 per Groq; dominio dal titolo, indirizzo risolto al tocco; termini di Google da verificare; riga «Fonti» sempre, numeri solo se il banco li promuove |
| O-10 | importante | **accolto** | A3: «Tu» cifrato; «Aria sa sempre di te» = ricordi `always` col loro tetto; riga «va al servizio a ogni domanda». A6: ritratto solo a richiesta, mai da bloccato, solo nella cassaforte, coi ricordi delle app esclusi a scelta |
| O-11 | importante | **accolto** | A4: cita la frase dell'utente, ≤ 120 caratteri, niente con contenuto esterno negli ultimi turni, al più 5 frasi, una proposta al giorno |
| O-12 | importante | **accolto** | A6: fonte `KindImported`, mai «sempre» né fissati, `looksSecret`, tetti 8.000 caratteri e 50 ricordi, testo nel recinto; l'etichetta in P-51 |
| O-13 | importante | **accolto** | B3: l'elenco del ripulitore (SVG, CSS, schemi dei link), il dominio in grande, i link non toccabili dopo contenuto esterno, il file condiviso con la CSP, il ripiego per `IsolationUnavailable`; P-48 riscritta |
| O-14 | importante | **accolto** | B6 e P-54: le prove di rete obbligatorie e WebRTC; se non si spegne, le pagine vive non si fanno; DC-13 A dice «solo se si possono davvero chiudere a internet» |
| O-15 | importante | **in parte** | accolti la stima (1.700–2.000), il moltiplicatore dei giri, il «perché» senza cache e il formato dei blocchi fuori dalla parte fissa. **Contraddizione con V-19**: Opus chiede di dare il numero ad Alessio prima di una domanda sul tetto, Sonnet di togliere la domanda. Scelgo V-19 con una regola: il banco misura i gettoni di una domanda tipica su Groq e, se crescono più del 25%, si accorcia e poi si chiede col numero in mano |
| O-16 | nota | **accolto** | B2: i paletti (8 KB, lettura a chiusura, numeri validi, etichette pulite, indicatore controllato da PampAI, `startAtZero` mai spento, codice se il JSON non si legge, fonte solo dagli strumenti); DC-12 non dice più che l'engine rifiuta tutto |
| O-17 | nota | **accolto** | B8: lo strumento non è nella R37 per la chat; peso medio, sottofase .25 |
| O-18 | nota | **accolto** | C6: «Riprendi l'ultima chat» senza titolo, mai nell'overlay da bloccato |
| O-19 | nota | **accolto** | C3: il limite del giorno ha frase e tasti suoi, niente conto alla rovescia |
| O-20 | nota | **accolto** | A1: nelle risposte a «Chiedi ad Aria» delle app entra solo la voce (≤ 80 gettoni), mai negli strumenti di scrittura, mai carattere, istruzioni o ricordi; prova sui gettoni |
| O-21 | nota | **accolto** | C9: «Esporta tutte le chat» è da leggere, in sottofondo e col selettore dei file; la copia vera è A9 (.24) |
| O-22 | nota | **accolto** | § 4: la prenotazione P-31…P-41, P-42…P-54, P-55…P-57 (la .6a), P-60…P-62; la scrive l'orchestratore in `STATO.md` (fuori da questo ramo) |
| O-23 | nota | **accolto** | § 4: P-42 con bolla, blocco aperto e lettura a chiusura; P-46 riscritta; P-48 nasce in PampAI; P-51 con l'etichetta degli importati; le due mancanti (P-60 e la dipendenza da P-41) aggiunte |

### Revisione Sonnet (V-1…V-26)

| # | Gravità | Esito | Cosa cambia, o perché no |
|---|---|---|---|
| V-1 | importante | **accolto** | visione: «conosce il tuo telefono» al primo posto; nuova area D (D1 .7b anticipata, D2 grafici dei tuoi dati, D3 «Oggi»); le tre domande regine come prova d'uscita del piano |
| V-2 | nota | **accolto** | punto 3 della visione riscritto: «i grafici dei tuoi dati»; il confronto con le app ufficiali su Android passa in secondo piano |
| V-3 | importante | **accolto** | A6: «Ricordi usati · 2» con Correggi, Dimentica, Non usarlo in questa chat (l'engine dice già quali ricordi sono entrati, `AiMemoryPrompt.memories`); l'import nell'onboarding (.9) |
| V-4 | nota | **in parte** | la promessa diventa «gratis, e vedi quanto hai consumato»; C12 mostra il conteggio sempre e quanto resta **solo** quando il servizio lo dice (P-62): un «su circa 1.500» scritto da noi sarebbe un numero inventato |
| V-5 | importante | **in parte** | la .20a («La voce di Aria»: anima, «Tu», prompt nuovo) è anticipabile subito dopo la .6c, mentre l'engine prepara la R37; ma è Alessio che ha deciso «prima la fase in corso», quindi resta una domanda (DC-6, consiglio A), non una decisione mia |
| V-6 | importante | **accolto** | § 5: la .7b subito dopo la .7a, prima della .21 |
| V-7 | nota | **accolto** | la risposta come PDF e immagine passa alla .21a, prima delle pagine (.21b); P-50 anticipata; DC-13 ha l'opzione «niente pagine, basta il PDF» |
| V-8 | nota | **accolto** | § 5: la .22 leggera prima della .21 se DC-5 dice «studiare» |
| V-9 | nota | **accolto** | C4: il 👎 chiede un motivo e rifà la risposta di conseguenza; DC-4 |
| V-10 | importante | **accolto** | A9 «La copia di Aria» (salva e ripristina con una frase segreta, in un archivio nuovo come PA-25), sottofase .24, P-61; il passaggio continuo fra dispositivi resta all'account (.14); DC-11 |
| V-11 | importante | **in parte** | il passaggio automatico a un altro servizio **c'è già**, acceso di serie (la riserva automatica, `failoverEnabled`, con la riga «Ha risposto Gemini: Groq era al limite»), ed era già una scelta fatta: non serve una domanda. Aggiunto in C3 il riprovo da solo per le attese brevi quando non c'è un altro servizio |
| V-12 | nota | **in parte** | il ritardo dell'animazione è già limitato dall'engine (un pezzo si sparge su al più 200 ms, `maxSpreadMillis`): non serve una velocità adattiva. Accolta la prova su un telefono di fascia media o un emulatore lento |
| V-13 | nota | **accolto** | DC-1 riscritta come prova sulle app di Alessio; i due comportamenti dietro un interruttore nel collaudo |
| V-14 | nota | **accolto** | P-43 nel gruppo 1 con urgenza alta; il foglio resta solo come ripiego; azioni sempre sotto l'ultima risposta, con un tocco sulle precedenti |
| V-15 | nota | **accolto** | § 3: la regola dell'ordine sotto una risposta (una card, una fila di chip); A4 una al giorno; suggerimenti solo specifici e solo con un passo utile |
| V-16 | nota | **accolto** | C7: la ricerca sul web resta automatica, la pillola la obbliga; il suggerimento della prima volta |
| V-17 | importante | **accolto** | A5: nel test alla cieca anche ChatGPT gratuito, «dopo» non peggiore in almeno 7 su 10; A2: il tasto «Prova» con risposte vere invece di esempi scritti a mano |
| V-18 | nota | **accolto** | A3: frasi d'esempio da toccare, la riga che spiega «Tu» e «Ricordi», una voce sola «Aria e tu», il profilo dentro «Ricordi» |
| V-19 | nota | **accolto** | la domanda sul tetto del prompt è tolta (vedi O-15); le domande riscritte con esempi dal vivo e senza sigle tecniche; i filmati sul telefono si possono aggiungere quando si fanno le domande |
| V-20 | importante | **in parte** | aggiunte l'uso (DC-5), la voce subito (DC-6), la copia di sicurezza (DC-11), la voce a mani libere (DC-17), più le immagini (DC-16, da V-24) e i pollici (DC-4). **Non** aggiunta la domanda di Sonnet sul passaggio automatico a un altro servizio (la sua «DC-16»): c'è già (V-11). La numerazione delle domande è nuova, in ordine di urgenza |
| V-21 | importante | **accolto** | B1 e DC-14: prima la prova di 10 domande del liceo, il ponte di `MathText` per frazioni e radici, P-53 prima della .21a se la prova va male e Aria serve per studiare |
| V-22 | importante | **accolto** | C11 «La voce a mani libere» (a turni, coi pezzi che PampAI ha già), sottofase .26, DC-17 |
| V-23 | nota | **accolto** | D2 e B2: grafico spontaneo solo coi dati degli strumenti; DC-12 riscritta |
| V-24 | nota | **accolto** | verificato: la R37 porta la modifica delle foto e la ricerca di immagini per la tastiera, non la creazione da un testo; nuova B9, DC-16, tolta dal § 7 |
| V-25 | nota | **non accolto come lavoro nuovo** | c'è già: la risposta continua in sottofondo (`AssistantForegroundService`) e arriva la notifica (`AssistantNotifications.showResult`); la .6b1 la tiene con le frasi nuove e la prova |
| V-26 | nota | **accolto** | ricerca approfondita «da riconsiderare subito dopo B7»; «Rigenera con…» diventa «Chiedi a un altro servizio» |
