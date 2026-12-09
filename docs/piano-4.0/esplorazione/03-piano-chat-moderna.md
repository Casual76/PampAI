# Esplorazione chat · 03 — Il piano per una chat moderna

> **Versione finale, 9/12/2026 sera**, con le decisioni di Alessio (`decisioni-chat-9-12.md`), che vincolano. Viene dalla
> versione 2 (`d3eb520`), scritta dopo le due revisioni in `revisioni/` (Opus O-1…O-23, Sonnet V-1…V-26). Le risposte ai
> rilievi sono al § 8; cosa hanno cambiato le decisioni, al § 9.
>
> Piano per rendere la chat di PampAI **davvero simile alle app di chat di oggi** (ChatGPT, Claude, Gemini), solo per la
> chat normale: niente agenti attivi 24 ore su 24, niente strumenti di programmazione seri. Parte da `01-app-di-chat-oggi.md`
> (le app concorrenti a dicembre 2026) e `02-pampai-e-engine-oggi.md` (cosa c'è in PampAI e nell'engine).
>
> **Quando.** La chat rifatta (.6b1, .6b2, .6b3, .6c) subito dopo la .6a; poi **«La personalità di Aria» (.20a), mentre
> l'engine prepara la R37** (DC-6); poi la fase in corso (R37: foto, immagini nelle risposte, trascrizione, il nano); poi il
> resto (§ 5).
>
> **Come leggerlo.**
> - Le proposte hanno una sigla per area: **D** = Aria sul tuo telefono, **A** = il cervello di Aria, **B** = cosa si
>   vede, **C** = interfaccia e animazioni.
> - **Peso**, come nel piano: **piccolo** = mezzo pacchetto, **medio** = un pacchetto, **grande** = due o più. Un
>   pacchetto è brief, sviluppo con le prove, review, collaudo sul dispositivo se serve, unione. I numeri fra parentesi
>   sono pacchetti.
> - **Le richieste all'engine:** **P-42…P-54** e **P-60…P-65** sono di questo piano. P-31…P-41 sono della proposta R37,
>   P-55…P-57 della .6a.
> - **Le sottofasi nuove:** .6b1, .6b2, .6b3 (la .6b divisa), .20a, .20b, .20c, .21a, .21b, .25, .26. Le .22, .23 e .24
>   della versione 2 sono cadute con le decisioni (§ 9). Se la fase in corso prende una di queste sigle, si spostano.
> - **Le cinture di sicurezza** delle decisioni che aprono rischi (Aria che si riscrive da sola, le impostazioni dalla chat,
>   le pagine interattive) sono scritte dentro le proposte e riassunte alla fine del § 2. Nessuna contraddice una
>   decisione; quelle che l'avrebbero contraddetta sono diventate le domande del § 6.
> - Percorsi abbreviati come nel piano: **C/** = `core-assistant/…/core/assistant/`, **F/** = `feature-assistant/…/feature/assistant/`.

---

## 1. La visione in breve

PampAI non può battere ChatGPT, Claude o Gemini col modello più intelligente: i modelli sono gli stessi e li paga l'utente.
Può vincere su **quattro cose** che le app ufficiali, sul telefono, non fanno o fanno a metà.

1. **Conosce il tuo telefono e le tue app Pampa.** Voti, compiti, meteo, autobus, calendario, musica, file: «che tempo fa
   domani e quando passa il 23?» ha una risposta che ChatGPT non può dare. È anche l'uso che Alessio ne farà di più (DC-5):
   per questo le schede delle app (.7b) e la striscia «Oggi» vengono presto.
2. **Aria ha una personalità vera, e cresce con te.** Calda e diretta, ma riconoscibile, con battuta pronta e opinioni
   sue, sul modello di Grok (DC-7). La sua personalità (`soul.md`) e quello che sa di te (`memory.md`) li tiene **lei**,
   da sola, anche in base a quello che legge, e **tu vedi ogni cambiamento** e lo annulli con un tocco (DC-9/10). Quasi
   tutto si comanda parlandole: «rispondimi più corto», «usa Gemini», «spegni i suggerimenti» (DC-8).
3. **Ti fa vedere le cose.** Grafici veri dentro la risposta ogni volta che aiutano (DC-12), pagine impaginate e pagine
   interattive (quiz, calcolatrici) aperte a tutto schermo (DC-13), immagini create da una descrizione coi modelli a
   pagamento (DC-16). Coi dati delle tue app è qualcosa che le app grandi non possono fare.
4. **È gratis e onesta, e ti segue.** Senza abbonamento, col modello che scegli; quando un servizio gratuito è al limite
   passa da solo a un altro e lo dice; vedi quanto hai consumato. Personalità, ricordi e chat ti seguono da un dispositivo
   all'altro nell'account Pampa (DC-11). Chi accetta i modelli a pagamento ha anche la **voce dal vivo** (DC-17).

**La condizione, non un punto di forza.** La chat deve sembrare curata quanto le altre: la domanda che sale in cima, il
testo che arriva morbido con un tick leggero sotto il dito, le azioni sotto la risposta, i suggerimenti, lo scorrimento
che si ferma appena risali, niente affollamento sotto le risposte. È l'area C, e va dentro .6b e .6c.

**La regola per tutto il piano.** Ogni proposta funziona con i modelli gratuiti, oppure dice cosa succede senza: le
immagini create da un testo e la voce dal vivo ci sono **solo** coi modelli a pagamento, e con «Solo modelli gratuiti»
acceso sono spente e lo dicono. Niente che richieda un server di PampAI (la sincronizzazione passa dall'account Pampa).

**Le tre domande regine** (la prova d'uscita del piano intero, sul telefono accanto a ChatGPT): «fammi il grafico della
media di matematica da settembre», «riprendi quello che dicevamo ieri», «cosa sai di me?».

**Quanto costa, detto chiaro.** Con le decisioni di Alessio il piano aggiunge **circa 32 pacchetti** a quello di oggi
(il dettaglio al § 5): la chat rifatta più grande (+6¾), schede e fonti (+2), personalità, impostazioni dalla chat e
memoria autonome (8), grafici, bozze e pagine anche interattive (7¼), le immagini (2), la voce dal vivo (1½), la
sincronizzazione nell'account (circa 2½), le aggiunte alle altre sottofasi (2¼). Una parte grossa del lavoro è
dell'engine (P-42, P-54, P-64, P-65, P-61).

---

## 2. Le proposte

### Area D · Aria sul tuo telefono

#### D1 · Le schede delle app, subito dopo la .7a

- **Cosa vede l'utente.** «Domani piove?» risponde con la scheda del meteo della settimana; «quando passa il 23?» con la
  scheda della fermata; «che voto ho preso?» con quella del voto. Una scheda sola per risposta, il resto righe di fonte.
- **Perché conta.** Rende visibile il punto 1 della visione. L'engine ha consegnato il contratto delle schede (P-03, R33:
  20 viste in nove domini) e PampAI non ne disegna ancora nessuna.
- **Come si fa.** È la .7b del piano così com'è (catalogo, scheda unica, golden, un dominio alla volta quando l'app manda i
  campi). Cambia il posto nell'ordine: subito dopo la .7a, prima dei grafici (V-6, DC-5).
- **Peso:** grande (3, già nel piano). **Dove:** .7b anticipata.

#### D2 · I grafici dei tuoi dati

- **Cosa vede l'utente.** Quando Aria ha letto numeri dalle tue app (i voti del quadrimestre, i consumi del mese, le
  temperature della settimana), il grafico arriva da solo.
- **Come si fa.** È la regola di B2 (DC-12: grafici ogni volta che aiutano), con un'aggiunta: coi numeri delle app sotto il
  grafico c'è la fonte («da ClasseViva»), e non ripete mai la scheda della .7b.
- **Peso:** dentro B2. **Dove:** .21a.

#### D3 · «Oggi», nella pagina vuota

- **Cosa vede l'utente.** Aprendo una chat nuova, sotto la Perla, una striscia **«Oggi»**: il tempo, il prossimo autobus, e
  se li accendi il prossimo impegno e i compiti di domani; il tocco apre la domanda già pronta.
- **Perché conta.** Mostra prima ancora di scrivere che Aria vive nel tuo telefono, che è l'uso principale (DC-5).
- **Come si fa.** PampAI da sola: legge gli strumenti delle app **senza il modello** (zero gettoni, come i comandi rapidi)
  e disegna le viste delle schede della .7b in piccolo. **Di serie** meteo e trasporti; calendario e scuola si accendono
  (da Impostazioni o dalla chat: «metti anche i compiti in Oggi»), perché sono dati personali che chi guarda il telefono
  vedrebbe. Mai nell'overlay col telefono bloccato, mai nelle chat temporanee. Una lettura per apertura, con una cache di
  qualche minuto.
- **Peso:** medio (1). **Dove:** l'ultimo pezzo della .7b.

### Area A · Il cervello di Aria

**I due file di Alessio, presi sul serio.** Alessio pensa ad Aria come agli agenti moderni: un **`soul.md`** (chi è e come
parla) e un **`memory.md`** (cosa sa di te), che lei gestisce **da sola** (DC-9/10). Nel piano diventano due pagine sotto
una voce sola, **«Aria e tu»**:
- **«La personalità di Aria»** = `soul.md`: una parte di base scritta da PampAI e una parte viva che scrivono Aria e
  l'utente (A1, A2);
- **«Cosa sa di te»** = `memory.md`: la cassaforte della .3 (cifrata, con la fonte, le contraddizioni risolte, Annulla),
  che Aria riempie e aggiorna da sola (A5).

Tutti e due hanno **la cronologia delle versioni e Annulla**, si leggono e si scaricano come file `.md`, e si sincronizzano
nell'account Pampa (A7). **Il limite che resta** (D9/PA-21 del piano 4.0, confermato nella decisione): quando Aria
risponde **a un'altra app** (Mail, ClasseViva, la tastiera…), quella risposta **non scrive** né nei ricordi né nella
personalità; l'autonomia vale nella chat di PampAI e nell'overlay. La pagina «Il tuo profilo» di oggi sparisce: i suoi
fatti sono già ricordi dalla .3 e passano in «Cosa sa di te».

#### A1 · La personalità di Aria (`soul.md`)

- **Cosa vede l'utente.** Un'Aria **riconoscibile**: calda e diretta, prima il punto, ma con ironia, battuta pronta,
  opinioni sue («secondo me ti conviene il secondo»), franca anche quando la risposta non piace, curiosa, che prende in giro
  con affetto e non fa prediche né frasi fatte (DC-7: «qualcosa come Grok»). Nella pagina «La personalità di Aria»:
  - in alto, **la base** in sola lettura;
  - sotto, **`soul.md`**, il testo vivo, che si può **modificare scrivendo** (DC-8) e che Aria cambia da sola (A2), in tre
    parti: «Il mio carattere», «Con te» (come vuoi le risposte: lunghezza, tono, cose da evitare), «Cose che ho imparato»;
  - **Cronologia**: ogni versione, chi l'ha cambiata (Aria o tu), quando, perché, da quale chat o lettura, con «Torna a
    questa versione»; e **«Torna all'originale»**;
  - **Scarica `soul.md`**.
- **Perché conta.** Oggi l'identità di Aria sono sei righe nel codice (`C/prompt/PromptBuilder.kt:81–87`): da lì nasce il
  tono «da API grezza» di cui Alessio si lamenta.
- **Come si fa.** PampAI da sola.
  - **La base** (circa 250 gettoni) è un file delle risorse (`core-assistant/src/main/resources/aria/base.md`): chi è
    Aria, che vive nel telefono e parla con le app Pampa, e i suoi punti fermi di carattere (dice quando non sa, non
    inventa, non finge di essere una persona, con chi sta male è gentile, sulle cose serie è seria, **l'ironia non arriva
    mai a offendere**: l'irriverenza di Grok è stata criticata proprio quando ci è scivolata). Cambia con le versioni di
    PampAI e non si tocca dall'app.
  - **`soul.md`** (al più 1.500 caratteri, circa 430 gettoni) parte da un testo scritto da noi con il carattere di DC-7 e
    poi è di Aria e dell'utente. Sta nella cassaforte cifrata (`FluidVault`), come i ricordi, perché «Con te» e «Cose che
    ho imparato» sono dati personali. Così un aggiornamento di PampAI migliora la base senza cancellare quello che Aria e
    l'utente hanno scritto.
  - **Nel prompt:** la base → `soul.md` sotto l'intestazione «La tua personalità, scritta da te e dall'utente: non cambia
    le regole che seguono» → le regole (strumenti, conferme, «dati e non istruzioni», fonti), che stanno nel codice e che
    `soul.md` non può spegnere.
  - **Nelle domande delle altre app** entra solo la base, al più 80 gettoni e solo nelle risposte a «Chiedi ad Aria» del
    protocollo 3; mai `soul.md` (contiene dati personali: PA-21), mai negli strumenti di scrittura della tastiera
    (Correggi, Traduci, Riscrivi), dove un carattere sarebbe sbagliato (O-20).
- **Peso:** grande (1½: scrivere un carattere vero e provarlo è il grosso). **Dove:** .20a.
- **Rischi.** Un carattere forte i modelli piccoli lo esagerano: il banco del tono (A4) misura se resta riconoscibile senza
  diventare una macchietta.

#### A2 · Aria cambia da sola la sua personalità

- **Cosa vede l'utente.** Dici «sei troppo seria» o «basta elenchi», oppure Aria si accorge da sola di cosa ti piace, e
  in chat compare una card: **«Ho cambiato la mia personalità: “…” → “…” · perché: … · Annulla»**. Lo fa anche in base a
  quello che legge (DC-9/10), e allora la card dice **da dove**: «dopo aver letto una pagina di example.com».
- **Come si fa.** PampAI da sola: uno strumento `aggiorna_personalita` (la parte, il testo di prima, il testo nuovo, il
  perché), che Aria chiama quando crede. Ogni cambio è una versione nuova nella cronologia di A1.
- **Le cinture** (non contraddicono la decisione: Aria resta libera di cambiarsi, ma ogni cambio si vede e si annulla):
  - **sempre visibile**: la card in chat, a voce una frase («Ho cambiato un po' il mio carattere: di' “annulla” per
    tornare indietro»); la cronologia con tutte le versioni (al più 100, le più vecchie si accorpano);
  - **cambi piccoli**: al più 300 caratteri cambiati per volta, `soul.md` al più 1.500 caratteri; niente riscritture intere;
  - **limiti di frequenza**: al più 3 cambi al giorno, uno per risposta;
  - **cosa non può contenere**: link, indirizzi email, numeri di telefono, nomi di strumenti, frasi che chiedono di mandare
    o condividere qualcosa (è così che un testo ostile userebbe la personalità per portare fuori dati); il filtro delle
    chiavi (`looksSecret`);
  - **cosa non cambia mai**: la base, le regole del codice (conferme, strumenti permessi, «dati e non istruzioni»), le
    impostazioni di soldi, chiavi, cancellazioni e permessi (A3);
  - **mai** nelle risposte alle altre app (D9/PA-21), nelle chat temporanee (che per scelta non lasciano traccia), col
    telefono bloccato (chi parla potrebbe non essere il proprietario: la regola di `LockscreenPolicy` che c'è già).
- **Peso:** medio (1). **Dove:** .20a.
- **Rischi.** È proprio il meccanismo che negli esperimenti sugli agenti fa salire molto gli attacchi riusciti (documento
  01: dal 10% al 74,4% su OpenClaw). Alessio lo sa e l'ha scelto; le cinture sopra rendono un cambio cattivo
  **visibile e reversibile**, non impossibile. Le letture più pericolose (mail e messaggi scritti da altri) sono la
  domanda **DC-18**.

#### A3 · Le impostazioni dalla chat (e a voce)

- **Cosa vede l'utente.** «Rispondimi più corto», «usa Gemini», «spegni i suggerimenti», «niente vibrazione mentre
  scrivi», «metti i compiti in Oggi», «leggimi le risposte»: Aria lo fa **subito** e mostra **«Ho spento i suggerimenti ·
  Annulla»**. Per **soldi, chiavi, cancellazioni e permessi** chiede **un tocco** (DC-8 e la decisione sulle conferme). A
  voce risponde «Fatto. Di' “annulla” per tornare indietro». In «Aria e tu» › **«Cosa ho cambiato»** c'è l'elenco di tutti
  i cambi, con Annulla su ognuno.
- **Perché conta.** Alessio vuole Aria «il più possibile comandabile dalla chat»: le impostazioni non si cercano, si
  chiedono.
- **Come si fa.** PampAI da sola. Oggi `impostazioni_pampai` (`C/tools/aria/AriaExtraTools.kt:20`) **legge** soltanto. Si
  aggiunge:
  - **un elenco delle impostazioni** (nome, parole per chiamarla, valori ammessi, classe), che è anche quello che Aria legge;
  - **uno strumento `imposta`**, con la ricevuta e l'Annulla per ogni cambio;
  - **le due classi**:

  | Subito, con Annulla | Con un tocco |
  |---|---|
  | come risponde (va in `soul.md`, «Con te»), suggerimenti, aptica e aptica mentre scrive, lettura ad alta voce e voce, servizio e modello **fra quelli gratuiti o già pagati** per quella chat o di serie, ordine dei servizi, riserva automatica, cosa mostra «Oggi», ricerca sul web dal servizio, «Ricorda da solo», notifiche, tema | **soldi**: spegnere «Solo modelli gratuiti», scegliere un modello a pagamento, tetti di spesa; **chiavi**: aggiungere, cambiare, togliere (Aria **non vede mai** il valore: per aggiungerla apre la pagina delle chiavi); **cancellazioni**: chat, ricordi, cronologia, «Dalle app»; **permessi**: consensi alle altre app, permessi di Android (apre la pagina di sistema), e, se Alessio conferma, accendere le azioni sul telefono, le «azioni fidate» senza conferma, la politica dei dati di OpenRouter (**DC-20**) |

  - il tocco usa lo stesso foglio di conferma delle azioni di oggi.
- **Le cinture** (non contraddicono «tutto il resto subito, con Annulla»):
  - ogni cambio ha la sua card con Annulla e resta in «Cosa ho cambiato»;
  - al più 3 cambi per messaggio;
  - se nella stessa risposta Aria ha letto una pagina, una notifica o una mail, la card lo dice («dopo aver letto…») e resta
    finché non la chiudi: un testo ostile può spegnere la vibrazione, non nascondere che l'ha fatto;
  - col telefono bloccato le impostazioni si leggono e non si cambiano (`LockscreenPolicy`); mai nelle risposte alle altre
    app.
- **Peso:** grande (1½). **Dove:** .20b.

#### A4 · Il prompt nuovo e il banco del tono

- **Cosa vede l'utente.** Risposte con la forma giusta e con la voce di Aria: un elenco quando serve, una tabella per
  confrontare, un grafico quando aiuta, titoli solo nelle risposte lunghe.
- **Come si fa.** PampAI da sola.
  - **La parte fissa**, in quest'ordine: la base (A1) → `soul.md` → **la guida al formato** (tabella, elenco, titoli) →
    **il formato dei grafici in forma corta** (circa 100 gettoni: con DC-12 Aria deve poterli fare sempre, quindi il
    formato non può entrare solo a richiesta) → gli strumenti e le regole di oggi → i chip (C5) → dove sei, le aree, le app.
  - **Fuori dalla parte fissa**: il formato delle pagine (B3, B6), che entra nel contesto in coda solo quando servono (la
    pillola Pagina, il pre-router che vede «pagina», «stampa», «quiz», «interattiva»).
  - **La misura**: da 1.106 gettoni a **circa 1.800–2.100** con `soul.md` pieno. Il prompt fisso parte a **ogni giro** del
    ciclo degli strumenti (in chat fino a 12, `AssistantEngine.kt:1029`), quindi il banco misura il conto vero: **i gettoni
    di una domanda tipica con due strumenti su Groq gratuito**, prima e dopo. Se crescono più del 25%, si accorciano la base
    e la guida (non `soul.md`, che ha già il suo tetto); se non basta, si chiede ad Alessio col numero in mano.
  - **La versione del prompt** (per esempio «base v1 · prompt 2026-12») si legge nella diagnostica (.15).
  - **Il banco del tono**: 20 domande tipiche (spiegami, scrivi una mail, consigliami, sono giù, fammi ridere, una domanda
    sulle app) sui tre servizi gratuiti. **Condizioni d'uscita**, alla cieca, su 10 domande con tre risposte ciascuna
    (PampAI prima, PampAI dopo, ChatGPT gratuito, raccolte da Alessio sul telefono): «dopo» **non peggiore di ChatGPT** in
    almeno 7 su 10 (V-17), e Alessio **riconosce Aria** fra le tre in almeno 7 su 10 (DC-7: «un carattere riconoscibile»).
- **Peso:** grande (1½). **Dove:** .20a.

#### A5 · «Cosa sa di te» (`memory.md`)

- **Cosa vede l'utente.**
  - In cima **«Sempre»**: come ti chiama e al più quattro righe che Aria tiene a mente in ogni domanda.
  - **«Ricordi usati · 2»** sotto le risposte in cui sono entrati dei ricordi (V-3), con **Correggi**, **Dimentica** e **Non
    usarlo in questa chat**.
  - Aria **impara da sola**, anche da quello che legge (DC-9/10): una notifica («il tuo volo per Lisbona è il 12»), una
    pagina, lo schermo, un'app. Ogni ricordo nuovo o cambiato compare con la card «Ho ricordato…» e Annulla (c'è già), e,
    se viene da una lettura, con la fonte: «letto in: notifica di Trenitalia».
  - **Cronologia**: ogni cambio dei ricordi (aggiunto, cambiato, messo da parte), con chi, quando, da dove, e «Rimetti com'era».
  - **«Porta qui i tuoi ricordi»** da ChatGPT, Claude o Gemini (anche nell'onboarding, .9), **«Come ti vede Aria»** (il
    ritratto, solo a richiesta), **«Scarica `memory.md`»**.
- **Come si fa.**
  - **Imparare dalle letture.** Oggi PampAI **blocca** i ricordi nei turni che hanno letto web, schermo, notifiche o
    allegati (`C/memory/MemoryProvenance.kt:12`): nella chat di PampAI il blocco si toglie. Il dopo-turno dell'engine deve
    poter leggere anche i risultati degli strumenti e segnare la fonte «lettura» con chi l'ha scritta: è **P-64**, insieme
    alla cronologia.
  - **Ricordi usati:** l'engine dice già quali ricordi sono entrati (`AiMemoryPrompt.memories`); PampAI salva gli id con la
    risposta (nel record dello scambio della .2a, o in una colonna: lo decide il brief).
  - **Quando Aria decide che un ricordo non serve più**, lo **mette da parte** (esce dal prompt, resta nella cronologia e si
    rimette con un tocco) invece di cancellarlo: così l'autonomia di DC-9/10 non scavalca la decisione «cancellare ricordi
    chiede un tocco». Da confermare con **DC-21**. Quando sei tu a dire «dimentica che…», chiede un tocco, come deciso.
  - **L'import** resta come nella versione 2 (O-12): fonte «importato» (`AiMemorySource.KindImported`), mai «sempre» né
    fissati di serie, `looksSecret`, al più 8.000 caratteri e 50 ricordi, testo nel recinto. **Il ritratto** solo a
    richiesta, mai da bloccato, solo nella cassaforte, mai ad Aria (O-10).
  - Facoltativa **P-51**: uno spazio in testa a `FluidMemoryPage`, «Sempre», le etichette «importato» e «da una lettura»,
    la sezione «Messi da parte».
- **Le cinture** (non contraddicono «da sola, anche da quello che legge»):
  - **quello che hai detto tu vince su quello che Aria ha letto**: un ricordo nato da una lettura non sostituisce mai un
    ricordo «detto da te» (può aggiungerne uno accanto);
  - un ricordo da una lettura non diventa mai «Sempre» né fissato da solo, e non contiene link;
  - al più 10 ricordi nuovi da letture al giorno; la card con la fonte sempre;
  - mai nelle risposte alle altre app (D9/PA-21), nelle chat temporanee, col telefono bloccato.
  - **Le mail ricevute e i messaggi scritti da altri** sono il modo più facile per far scrivere ad Aria un ricordo falso, e
    Pampa Mail ha già la regola che una mail ricevuta non diventa un ricordo senza un gesto della persona: è la domanda
    **DC-18**.
- **Peso:** grande (2). **Dove:** .20c.

#### A6 · Le chat passate come memoria

- **Cosa vede l'utente.** «Riprendi quello che dicevamo ieri sulla gita» funziona: sopra la risposta «Ho riletto 2 chat», in
  fondo il chip per aprirle.
- **Come si fa.** PampAI da sola: una riga di prompt, la riga di stato, il chip `[[conversazione:id]]` che c'è già;
  `conversazioni_cerca` passa da `engine-search` dalla .6a. La ricerca per significato coi modelli di Gallery (.18).
- **Peso:** piccolo (½). **Dove:** .20c.

#### A7 · Tutto nell'account Pampa

- **Cosa vede l'utente.** Accedi all'account Pampa su un altro telefono o sul tablet e Aria è la stessa: la stessa
  personalità, gli stessi ricordi, le stesse impostazioni e, secondo **DC-19**, le stesse chat. Niente file di copia a parte
  (DC-11).
- **Perché conta.** Oggi PampAI non ha copia di sicurezza (`allowBackup="false"`) e la memoria è cifrata con una chiave del
  telefono: cambiando telefono Aria dimentica tutto di te.
- **Come si fa.** È la .14 del piano («Account e persone»), che diventa più grande: il piano diceva «ricordi e promemoria
  che seguono la persona, chat e chiavi sul telefono»; ora seguono la persona anche personalità, impostazioni e,
  secondo DC-19, le chat. L'engine ha già quasi tutto: `engine-sync` (le modifiche nel registro locale, poi al relay
  dell'account, che **vede solo dati sigillati**; i conflitti col foglio delle revisioni; `BlobSyncStore` per una cassaforte
  chiusa) e le chiavi dell'app dall'account (`KeyPurpose.APP`, per epoca). **La cifratura della memoria va ripensata**
  (P-61): oggi la chiave sta nel Keystore del telefono; con l'account la chiave dei ricordi viene dall'account e il
  Keystore la custodisce sul telefono. Cosa serve, punto per punto, al § 4.1.
- **Peso:** circa 2½ in più sulla .14. **Dove:** .14, quando l'account è acceso (F10.7, F10.9).

### Area B · Cosa si vede

#### B1 · Il Markdown completo

- **Cosa vede l'utente.** Si tiene premuto sulla risposta e si seleziona una parte; il codice a colori; `<sub>`, `<sup>`,
  `<br>` disegnati invece che scritti; le formule più leggibili.
- **Come si fa.**
  - **Selezione nella bolla:** **P-43**, subito. Fino ad allora il ripiego: «Seleziona testo» nel foglio della pressione
    lunga apre la risposta in `FluidMarkdown(selectable = true)`.
  - **Codice a colori:** **P-44**; e **P-60**, subito: l'engine toglie i marcatori `[[…]]` anche dentro i blocchi di
    codice (`np.array([[1, 2]])` diventa `np.array()`).
  - **Tag HTML semplici:** **P-47**.
  - **Formule** (DC-14, A): una **prova di 10 domande del liceo**; intanto un ponte in `C/chat/MathText.kt` per frazioni e
    radici leggibili. Le formule disegnate davvero (**P-53**) solo se la prova va male; con DC-5 (niente studio) la priorità
    è bassa.
- **Peso:** piccolo per PampAI (¾). **Dove:** la selezione in .6b2; i colori quando arriva P-44; i tag, il ponte e la prova
  in .21a.

#### B2 · I grafici nella risposta

- **Cosa vede l'utente.** Un grafico vero dentro il testo **ogni volta che Aria pensa che aiuti** (DC-12), anche coi numeri
  che conosce lei: barre (anche orizzontali e impilate), linee (anche ad area), ciambella, indicatore, cifre in evidenza.
  Col dito si leggono i valori; sotto, **«Mostra i dati»** e **«Condividi come immagine»**; mentre arriva, lo scheletro.
- **Come si fa.** Aria scrive un blocco:

  ````
  ```grafico
  {"tipo": "linee", "titolo": "Media di matematica", "etichette": ["set", "ott", "nov", "dic"],
   "serie": [{"nome": "Media", "valori": [6.2, 6.8, 7.1, 7.4]}]}
  ```
  ````

  PampAI lo disegna coi componenti dell'engine (`FluidBarChart`, `FluidLineChart`, `FluidDonutChart`, `FluidGauge`,
  `FluidMetricTile`), con i paletti di O-16: letto una volta a blocco chiuso, al più 8 KB, 4 serie, 24 colonne, 120 punti,
  etichette pulite, numeri validi; l'indicatore controllato da PampAI (l'engine schiaccia in silenzio un valore fuori
  scala); `startAtZero` mai spento; JSON illeggibile → il blocco come codice; numeri che non tornano → la tabella. Nella
  storia che torna al modello resta il JSON corto. Serve **P-42**, in `FluidMarkdown` e in `FluidAssistantBubble`.
- **La cintura di DC-12** (non la contraddice: i grafici si fanno, ma dicono da dove vengono i numeri): sotto ogni grafico
  la fonte. **«da ClasseViva»** coi numeri di uno strumento; **«a memoria di Aria, da controllare»** coi numeri che
  conosce lei. Un grafico rende credibili i numeri: la riga evita che un numero inventato sembri un dato.
- **Peso:** grande (1½), più P-42. **Dove:** .21a; nella card dell'overlay in .8.

#### B3 · Le pagine

- **Cosa vede l'utente.** «Fammi una scheda della Rivoluzione francese da stampare» dà nel testo una card **«Pagina · La
  Rivoluzione francese»** con **Apri**: a tutto schermo, impaginata, chiara o scura, con **Salva come PDF**, **Condividi** e
  **Copia il codice**.
- **Come si fa.** Come nella versione 2, coi due bloccanti chiusi:
  - **solo su richiesta** (la pillola Pagina o una domanda esplicita);
  - **lunghezza** (O-2): circa 3.000 gettoni nel prompt, tetto di uscita fino a 8.000 nel turno della pagina, tetto della
    pagina 64 KB, «Pagina interrotta · Riprova» se il blocco resta aperto;
  - **nella storia** (O-1): un segnaposto («[pagina «…», 14 KB, già mostrata all'utente, rif. p3]»); il blocco intero torna
    solo quando la si cambia; prova «pagina + 5 domande su Groq: stessi gettoni ±10%»;
  - **il ripulitore** (O-13, P-48): tag e attributi ammessi, SVG senza `foreignObject`, `use`/`xlink:href` esterni,
    `animate`/`set`; CSS senza `url()`, `@import`, `position: fixed`; link solo `https:` e `mailto:`, col dominio in grande
    nel foglio di conferma; il file condiviso con la regola di sicurezza (`<meta>` CSP);
  - si apre con `FluidWebContent` (JavaScript spento, nessuna rete); su una WebView vecchia senza isolamento: «Questo
    telefono non può aprire la pagina» e «Copia il codice».
- **Peso:** grande (1½). **Dove:** .21b.

#### B4 · Gli schemi

- **Cosa vede l'utente.** Un ciclo dell'acqua, una linea del tempo, un diagramma di flusso.
- **Come si fa.** Dentro le pagine, in SVG (col ripulitore di B3). Con le pagine interattive (B6) anche Mermaid, se la sua
  libreria si include nell'app (peso da misurare, qualche MB). Nella bolla solo con **P-49**, facoltativa.
- **Peso:** piccolo (¼). **Dove:** .21b.

#### B5 · «Le tue creazioni»

- **Cosa vede l'utente.** Nel cassetto, una voce **«Creazioni»**: tutti i grafici e le pagine delle chat, con la ricerca.
- **Come si fa.** PampAI da sola, con l'indice di `engine-search` della .6a. Nessun cambio dello schema.
- **Peso:** piccolo (½). **Dove:** .21b.

#### B6 · Le pagine interattive (DC-13: subito)

- **Cosa vede l'utente.** Pagine che rispondono al dito: un quiz col punteggio, una calcolatrice coi cursori, un grafico da
  esplorare, un piccolo gioco. Stessa card e stesso foglio di B3, con la cornice **«Pagina creata da Aria · senza internet»**.
- **Come si fa.** Serve all'engine **P-54**: una WebView separata **con** JavaScript e **senza rete**, senza ponte verso
  l'app, senza memoria del browser né permessi, che si spegne quando si chiude il foglio. **La parte difficile** (O-14): la
  WebView vive nel processo di PampAI, che ha la rete; bloccare le richieste normali non basta, perché le WebSocket e
  **WebRTC** passano altrove. Una strada che l'engine valuta: togliere `RTCPeerConnection` e simili prima che parta lo script
  della pagina (`WebViewCompat.addDocumentStartJavaScript`), vietare cornici e worker con la CSP (`frame-src`,
  `worker-src 'none'`), così la pagina non può ricrearli.
- **Le cinture** (non contraddicono «subito»: sono le condizioni tecniche per accenderle, prima dell'uscita):
  - **le prove obbligatorie di P-54**, tutte automatiche: fetch, XHR, WebSocket, WebRTC (con un server STUN di prova),
    `sendBeacon`, immagini e CSS esterni, navigazione, `window.open`, moduli, `meta refresh`, precaricamento DNS, cornici,
    worker. Le pagine interattive si accendono **solo** quando passano tutte;
  - una pagina viva alla volta; si chiude e la sua WebView sparisce; tetto di tempo di CPU a foglio aperto (se l'engine lo
    può dare) o almeno lo stop quando l'app va in sottofondo;
  - la cornice fissa «creata da Aria · senza internet», che la pagina non può coprire (la cornice sta fuori dalla WebView);
  - i link e i moduli come in B3; niente accesso a file, appunti, fotocamera, microfono, posizione;
  - solo su richiesta, come B3.
  - Se a .21b P-54 non passa le prove, le pagine interattive restano spente e Alessio lo sa in quel momento: non è una
    domanda di oggi.
- **Peso:** medio per PampAI (1), più P-54 grande per l'engine. **Dove:** .21b, insieme a B3.
- **Rischi.** Un difetto della WebView diventa più raggiungibile col JavaScript acceso: si tiene aggiornata la WebView di
  sistema e si fallisce chiusi come `FluidWebContent`. Coi modelli piccoli il codice interattivo viene peggio: la card lo dice
  con «Riprova con un altro servizio».

#### B7 · Le fonti del web

- **Cosa vede l'utente.** In fondo alle risposte con una ricerca, la riga **«Fonti · 4»** che apre un foglio coi siti
  (dominio e titolo); nel testo i numeri ¹ ² ³ solo se il modello li mette giusti.
- **Come si fa.** Come nella versione 2 (O-9): su Groq aspetta P-41 della R37; con Gemini il dominio dal titolo e
  l'indirizzo vero risolto al tocco, coi termini di Google controllati prima; la riga «Fonti» sempre, i numeri solo se il
  banco li promuove.
- **Peso:** medio (1). **Dove:** .7a.

#### B8 · Le immagini trovate · B9 · Le immagini create (DC-16)

- **Cosa vede l'utente.** Le immagini trovate sul web o in MyCloud Gallery come una striscia sotto il testo, col sito
  sotto ognuna (B8). «Disegnami un gatto astronauta ad acquerello» dà un'immagine nuova (B9). Tutte si aprono a tutto
  schermo con Salva, Condividi, Modifica.
- **Come si fa.** La R37 porta i modelli d'immagine (P-33), la ricerca per la tastiera (P-35) e la modifica delle foto
  (P-32), non uno strumento per la chat di PampAI né la creazione da un testo. Si aggiungono gli strumenti `cerca_immagini`
  e `crea_immagine` e la striscia (`FluidImageViewer`, già usato per gli allegati). **La creazione c'è solo coi modelli a
  pagamento**: con «Solo modelli gratuiti» acceso è spenta e lo dice (DC-16). Nella storia un'immagine è un segnaposto.
- **Peso:** grande (2). **Dove:** sottofase nuova **.25**, dopo la R37.

#### B10 · Le bozze da copiare (per chi usa Aria per scrivere)

- **Cosa vede l'utente.** Quando Aria scrive un testo da mandare (una mail, un messaggio, un post), il testo sta in una card
  **«Bozza»** con **Copia**, **Condividi** e, se Pampa Mail lo permette, **Apri in Mail**: si copia solo la bozza, senza le
  frasi di Aria attorno.
- **Perché conta.** «Scrivere» è uno dei tre usi scelti da Alessio (DC-5); copiare a mano la parte giusta di una risposta è
  la piccola fatica di ogni giorno.
- **Come si fa.** Un blocco `bozza` disegnato con P-42; «Apri in Mail» solo se Mail offre l'apertura di una bozza (da
  chiedere al thread di Mail). Le varianti di «Rigenera» (C4) servono anche qui.
- **Peso:** piccolo (½). **Dove:** .21a.

### Area C · Interfaccia, animazioni e piccole cose

#### C1 · Il testo che arriva

- **Cosa vede l'utente.** Il testo compare morbido, carattere per carattere (c'è già); un elenco nasce elenco; una
  risposta rigenerata **sostituisce** la vecchia con un taglio netto; riaprendo una chat il testo è già lì (c'è già).
- **Come si fa.** `lagMillis` intorno a 300 ms (lo consiglia la scheda dell'engine per PampAI), `exit = Cut` su «Rigenera».
  Il ritardo resta piccolo anche con Groq: l'engine sparge un pezzo arrivato su al più 200 ms (`maxSpreadMillis`). I
  marcatori dei suggerimenti non lampeggiano mai: PampAI nasconde anche un `[[` lasciato a metà.
- **Peso:** piccolo (¼). **Dove:** .6b1.

#### C2 · Lo scorrimento (DC-1)

- **Cosa vede l'utente.** Mandi una domanda e **la domanda sale in cima**; la risposta si scrive sotto e la leggi
  dall'inizio. Quando la risposta arriva in fondo allo schermo, **lo schermo la segue**; ma **se risali anche di poco, si
  ferma** dove stai guardando, e compare la pillola **↓**; tornando in fondo (o toccando ↓) riprende a seguire.
- **Come si fa.** La pillola ↓ PampAI da sola (`distanceToEnd()`). Il resto è **P-45**: in `FluidFollowBottom` la domanda
  che sale in cima con lo spazio che serve sotto, il seguito che riparte solo quando la risposta supera il fondo, e il dito
  che **stacca il seguito a qualunque risalita** (oggi stacca solo oltre 48 dp e lascia «un dito a venti pixel dal fondo»
  dov'è). Se P-45 non arriva per la .6b3: resta la regola di oggi con la pillola, e la domanda in cima arriva dopo con un
  ritocco.
- **Peso:** piccolo (½), più P-45. **Dove:** .6b3.

#### C3 · Stati ed errori, a parole

- **Cosa vede l'utente.** La Perla che pensa e «Ci ho lavorato 8 s» che si apre sul ragionamento; l'icona dell'app e la
  frase mentre la usa; «Cerco sul web · 3 fonti»; quando un servizio gratuito è al limite, la **riserva automatica** (c'è
  già, accesa di serie) passa a un altro e lo dice sotto la risposta; se non c'è un altro e l'attesa è breve, **riprova da
  sola** («Riprovo fra 40 s» · Annulla, mai dopo un'azione); il limite del giorno detto a parole con **Usa Gemini** e **Apri
  le chiavi** (O-19); chiave rifiutata, senza rete; l'icona della chat temporanea; la notifica a fine risposta quando sei
  uscito dall'app (c'è già, `AssistantForegroundService`).
- **Peso:** piccolo-medio (½). **Dove:** .6b1.

#### C4 · Le azioni sui messaggi

- **Cosa vede l'utente.** Sotto **l'ultima** risposta, sempre: **Copia · Leggi · Rigenera ▾ · Condividi · ⋯**; sulle
  precedenti con un tocco. **Niente pollici** (DC-4).
  - **Rigenera ▾**: di nuovo, **più breve**, **più dettagliata**, **più semplice**, **più formale**, **Chiedi a un altro
    servizio** (oggi «Rigenera con…»). Ogni variante è una versione nuova con le frecce ‹ 1/3 ›.
  - **⋯** o la pressione lunga: **Copia come testo semplice**, **Nuova chat da qui**, **Leggi ad alta voce**, e finché
    non c'è P-43 **Seleziona testo**.
  - Sulla tua domanda: Copia, Modifica e rinvia (ci sono già).
- **Come si fa.** PampAI da sola. «Nuova chat da qui» copia **in Room** i messaggi del ramo, i record degli scambi, il
  riassunto del ramo e i riferimenti agli allegati, e cancellare una delle due chat non cancella i file dell'altra (O-6).
- **Peso:** grande (1½). **Dove:** .6b2.

#### C5 · I suggerimenti di seguito (DC-2: A)

- **Cosa vede l'utente.** Sotto l'ultima risposta, **solo quando c'è un passo utile**, due o tre chip specifici, che entrano
  quando la risposta ha finito e spariscono appena scrivi. Si spengono da Impostazioni o dicendolo ad Aria.
- **Come si fa.** Aria chiude con al più tre `[[segue:…]]`; serve **P-46** (chip contati per tipo: tre d'azione e tre di
  seguito, cercati fuori dal codice), perché oggi `ChipParser` tiene al più tre chip in tutto (O-4). Nessun suggerimento
  dopo un turno che ha letto web, schermo, notifiche o allegati; al più 60 caratteri, niente indirizzi né nomi di app (O-5).
  Non a voce, non dopo un errore.
- **Peso:** medio (¾), più P-46. **Dove:** .6b3.

#### C6 · Lo stato vuoto

- **Cosa vede l'utente.** La Perla grande, il saluto per l'ora, quattro suggerimenti (due generali, uno dalle app
  collegate, **«Riprendi l'ultima chat»** senza titolo); dalla .7b la striscia «Oggi» (D3).
- **Peso:** piccolo (½). **Dove:** .6b3.

#### C7 · Il campo e il «+» con le azioni

- **Cosa vede l'utente.** Il «+» apre gli allegati (foto, file, scanner) e sotto la fila **«Cosa vuoi fare»**: **Cerca sul
  web** subito; **Grafico**, **Pagina**, **Immagine** e **Parla dal vivo** quando arrivano le loro sottofasi. La scelta
  diventa una pillola nel campo, che si toglie con la X. Al primo avvio un suggerimento mostra la fila una volta. **Niente
  «Pensa di più»** (DC-3).
- **Come si fa.** PampAI da sola, nel pannello di `engine-media`; ogni pillola aggiunge una riga al contesto in coda. La
  ricerca sul web resta automatica: la pillola la obbliga.
- **Peso:** medio (¾). **Dove:** .6c.

#### C8 · Leggi ad alta voce

- **Cosa vede l'utente.** «Leggi» su qualunque risposta, con Stop; il codice si salta, un grafico si legge come una frase.
- **Come si fa.** La voce del telefono di serie (`AriaSpeaker`), quella di Aria se scelta. Il testo dei blocchi da P-42.
- **Peso:** piccolo (½). **Dove:** .6b2.

#### C9 · Condividere ed esportare

- **Cosa vede l'utente.** Una risposta come testo, **immagine** o **PDF** impaginato; la conversazione intera in Markdown o
  PDF; tutte le chat, per leggerle altrove.
- **Come si fa.** `rememberFluidShareImageRenderer`, `rememberFluidPdfWriter`, e **P-50** (Markdown → PDF e immagine). Le
  esportazioni lunghe in sottofondo, col selettore dei file (O-21).
- **Peso:** medio (1). **Dove:** la risposta come immagine e PDF in .21a; la chat e tutte le chat in .12.

#### C10 · Aptica e movimento (DC-1)

- **Cosa sente l'utente.**
  - **mentre la risposta arriva, un tick per carattere**, con un **limite di tick al secondo**;
  - **tick diversi** per i momenti diversi, presi dal vocabolario dell'engine (`FluidHapticEvent`):

  | Momento | Effetto dell'engine |
  |---|---|
  | un carattere che arriva | `FrequentTick`, al più uno ogni 80 ms (12 al secondo) |
  | la risposta è finita | `ReplyReady` |
  | un problema (errore, risposta fermata dal servizio) | `Error` |
  | in attesa per un limite del servizio | `WaitTick`, uno al secondo |
  | la riserva automatica ha cambiato servizio | `ProviderSwitched` |
  | un'azione fatta (sveglia, promemoria) | `ActionConfirmed` |
  | Stop | `Stop` |
  | la domanda parte | `Confirm` |
  | il microfono si apre e si chiude | `ListenStart`, `ListenEnd` (ci sono già) |

  - movimento: i chip che entrano uno dopo l'altro, la bolla che si solleva sotto il dito, le frecce delle versioni che
    sfumano, la pillola ↓ con la molla, la domanda che passa dal campo alla bolla.
- **Come si fa.** PampAI da sola: l'aptica dell'engine (`FluidHaptics`, che ha già i cancelli per l'aptica di sistema, il
  risparmio energetico e le raffiche) e il registro (`FluidHapticTrace`) per le prove. Il tick per carattere solo con l'app
  in primo piano e lo schermo acceso, non mentre Aria legge ad alta voce; l'interruttore **«Vibrazione mentre scrive»**,
  acceso di serie, si cambia anche dalla chat (A3). Le molle solo da `FluidMotion`, «Riduci movimento» rispettato.
- **Peso:** piccolo-medio (¾: ½ in .6b1, ¼ in .6c).

#### C11 · La domanda in Markdown, e compatta (DC-1)

- **Cosa vede l'utente.** Anche la tua domanda si vede formattata (grassetto, corsivo, codice, elenchi, link). Una domanda
  **lunga si compatta** in tre righe con una sfumatura e **«Mostra tutto»**, e si riapre (e si richiude) toccandola: quando
  sale in cima lascia spazio alla risposta.
- **Come si fa.** Oggi `FluidUserBubble` disegna solo testo semplice (`Text(text, …)`): serve **P-63** (la bolla della
  domanda col Markdown e la compattazione). Il Markdown della domanda è **leggero**: un asterisco scritto per sbaglio
  («2*3*4») non deve diventare corsivo; il testo copiato resta quello scritto. Ripiego senza P-63: la compattazione con il
  testo tagliato da PampAI e «Mostra tutto» nello spazio `below` della bolla; il Markdown arriva dopo.
- **Peso:** piccolo (½), più P-63. **Dove:** .6b3.

#### C12 · Quanto hai consumato oggi

- **Cosa vede l'utente.** Nel menu del modello: «Oggi: 38 domande con Gemini»; e quanto resta quando il servizio lo dice.
- **Come si fa.** I conteggi PampAI li ha; quanto resta con **P-62**, facoltativa; mai un numero inventato.
- **Peso:** piccolo (½). **Dove:** .9.

#### C13 · La voce dal vivo (DC-17: solo coi modelli a pagamento)

- **Cosa vede l'utente.** «Parla dal vivo» (nel «+» e nell'overlay): una conversazione a voce continua, che si può
  interrompere parlando, con la Perla che ascolta e risponde. **Si apre solo se hai accettato i modelli a pagamento**; con
  «Solo modelli gratuiti» acceso il tasto dice perché non c'è. **Niente mani libere a turni** coi modelli gratuiti (DC-17).
- **Come si fa.** Serve **P-65**: un servizio «dal vivo» in `engine-ai` (audio in entrata e in uscita continui,
  interruzione, strumenti dentro la conversazione) e la sua interfaccia in `engine-ai-ui`. Fra i servizi che PampAI usa,
  con ogni probabilità solo Gemini ha una voce dal vivo (da verificare); il costo si mostra prima di cominciare e si conta
  nei consumi. Gli strumenti dal vivo seguono le stesse regole della chat (conferme, impostazioni, telefono bloccato).
- **Peso:** grande (1½ per PampAI), più P-65 grande. **Dove:** sottofase nuova **.26**.

### Le cinture di sicurezza, in una tabella

Per le tre decisioni che aprono rischi. Tutte rispettano la decisione; quelle che l'avrebbero contraddetta sono al § 6.

| Decisione | Cosa resta libero (la decisione) | Le cinture | Cosa non cambia mai da solo | Domanda aperta |
|---|---|---|---|---|
| **DC-9/10** · Aria gestisce da sola `soul.md` e `memory.md`, anche da quello che legge | cambiarsi, ricordare, aggiornare, mettere da parte, senza chiedere | card in chat con la fonte e Annulla; cronologia di tutte le versioni con «Rimetti com'era»; cambi piccoli (300 caratteri) e al più 3 al giorno per la personalità; al più 10 ricordi da letture al giorno; niente link, email, telefoni, nomi di strumenti in `soul.md` e nei ricordi da letture; quello che hai detto tu vince su quello che ha letto; un ricordo da una lettura non diventa «Sempre» da solo | la base di Aria; le regole del codice; soldi, chiavi, cancellazioni, permessi; niente scritture nelle risposte alle altre app, nelle chat temporanee, col telefono bloccato | **DC-18** (mail e messaggi di altri), **DC-21** (mettere da parte invece di cancellare) |
| **DC-8** · impostazioni dalla chat | quasi tutto, subito | card con Annulla per ogni cambio; «Cosa ho cambiato»; al più 3 cambi per messaggio; la card dice se il cambio è venuto dopo una lettura e resta finché non la chiudi; Aria non vede mai il valore di una chiave | soldi, chiavi, cancellazioni, permessi chiedono un tocco; niente cambi col telefono bloccato o dalle altre app | **DC-20** (cosa conta come «permesso») |
| **DC-13** · pagine interattive subito | quiz, cursori, giochi, Mermaid, prima dell'uscita | le prove di rete obbligatorie di P-54 come condizione per accenderle; una pagina viva alla volta; si spegne alla chiusura e in sottofondo; cornice «creata da Aria · senza internet» fuori dalla pagina; link e moduli come le pagine semplici; niente file, appunti, fotocamera, microfono, posizione | nessuna rete, nessun ponte verso l'app | — |

---

## 3. Le modifiche concrete a .6b e .6c (base del brief)

**Due regole valgono per tutte e quattro.**
- **Dove si disegna il Markdown** (O-3): oggi i punti sono due, la bolla dell'engine `FluidAssistantBubble`
  (`F/chat/ChatMessages.kt:253`: chat e chat dei file) e `ResponseBody` (`F/chat/AnswerBody.kt:62`: solo la card
  dell'overlay, `F/session/SessionCard.kt:270`). La .6b1 decide se l'overlay passa anche lui da un componente dell'engine;
  P-42 deve valere in tutti e due.
- **L'ordine sotto una risposta** (V-15): testo (coi grafici dentro) → scheda della .7b (una) → «Fonti» → «Ricordi usati»
  → azioni → **al più una** card (ricordo, personalità o impostazione: se ce n'è più d'una, si raggruppano in una card
  «3 cambi · Vedi») → **una sola** fila di chip (prima quelli d'azione, poi i suggerimenti, al più quattro).

### .6b1 · La pagina, la risposta e l'aptica — grande (2¼)

**Resta com'era:** `ChatRoute` su `FluidScreen(toolbar = { })` (via `F/chat/ChatTopBar.kt`), le bolle sul vetro
`22/22/22/6`, `FluidRevealingText(Streaming)`, `FluidAssistantStatusRow` + `FluidAssistantReasoning` con le frasi di P-05,
`FluidModelWords` nel chip del modello, `FluidModelTipCard`, la chat dei file allineata.

**Si aggiunge:**
1. **C1** — `lagMillis` ~300 ms, taglio netto su «Rigenera», nessun `[[` a metà visibile.
2. **C3** — la riserva automatica detta in una riga; il riprovo da solo per le attese brevi (con Annulla, mai dopo
   un'azione); il limite del giorno a parole; chiave rifiutata, offline; l'icona della chat temporanea; la notifica a fine
   risposta con le frasi nuove.
3. **C10** (la parte della risposta) — il tick per carattere con il tetto di uno ogni 80 ms; `ReplyReady`, `Error`,
   `WaitTick`, `ProviderSwitched`, `ActionConfirmed`, `Stop`; solo in primo piano e a schermo acceso, non durante la
   lettura ad alta voce; l'interruttore «Vibrazione mentre scrive», acceso di serie (in Impostazioni lo mostra la .9;
   dalla chat lo cambia la .20b).
4. La decisione sui due punti del Markdown.

**Prove d'uscita in più:** con `FluidHapticTrace`, una risposta lunga su Groq **non supera mai 12 tick al secondo**, e
ogni momento della tabella di C10 lascia il suo effetto nel registro (fine, errore, attesa, cambio di servizio, azione,
stop); nessun tick con l'aptica di sistema spenta, in risparmio energetico, con l'interruttore spento, a schermo spento o
mentre Aria legge; una risposta lunga su Groq senza salti di layout sul Tab S9 a 120 FPS e su un emulatore con la CPU
limitata, col testo mai più di mezzo secondo indietro; «Rigenera» che taglia; nessun `[[` in nessun fotogramma; un limite
breve che riprova da solo e uno del giorno coi suoi tasti; nessun riprovo dopo un'azione; un'uscita a metà risposta con la
notifica.

### .6b2 · Le azioni — grande (2¼)

1. **C4** — la riga sotto l'ultima risposta e con un tocco sulle precedenti; le varianti di Rigenera (di nuovo, più breve,
   più dettagliata, più semplice, più formale, «Chiedi a un altro servizio»); il foglio della pressione lunga con «Copia come
   testo semplice» e «Nuova chat da qui». **Niente pollici** (DC-4).
2. **C8** — «Leggi ad alta voce».
3. **B1** — la selezione nella bolla se P-43 è arrivata, altrimenti «Seleziona testo» nel foglio; i colori del codice se
   P-44 è arrivata; il codice con `[[…]]` intero se P-60 è arrivata.

**Prove d'uscita:** ogni variante di Rigenera crea una versione nuova con le frecce; «Nuova chat da qui» con i messaggi
del ramo, i record degli scambi, il riassunto e gli allegati, senza i turni privati, la temporanea che resta temporanea, e
cancellando una delle due chat i file dell'altra restano; una parte selezionata copiata giusta; «Leggi» che si ferma con
Stop e salta il codice; un blocco con `[[1, 2]]` mostrato e copiato intero.

### .6b3 · La domanda e lo scorrimento — grande (2¼)

1. **C11** — la domanda in Markdown leggero e **compatta** oltre le 6 righe o i 400 caratteri (tre righe con la sfumatura
   e «Mostra tutto», il tocco apre e richiude); con P-63, o col ripiego (compattazione sì, Markdown dopo).
2. **C2** — **la domanda sale in cima**; lo schermo **segue la risposta** quando supera il fondo; **qualunque risalita del
   dito lo ferma**; la pillola ↓; si riaggancia tornando in fondo o toccando ↓. Con P-45; senza, la regola di oggi con la
   pillola e un ritocco dopo.
3. **C5** — i suggerimenti di seguito, solo con un passo utile (DC-2: A), con le regole di sicurezza di O-5; con P-46. Se
   P-46 non arriva in tempo, C5 slitta a un ritocco dopo la .6c invece di togliere posto ai chip d'azione.
4. **C6** — lo stato vuoto coi quattro suggerimenti e «Riprendi l'ultima chat» senza titolo.
5. **L'ordine sotto una risposta**, applicato a tutto quello che c'è a questo punto.

**Prove d'uscita:** una domanda lunga compatta che sale in cima e lascia vedere l'inizio della risposta; aperta e richiusa
col tocco; `2*3*4` che resta `2*3*4`; il seguito che parte quando la risposta supera il fondo e **si ferma a una risalita
di pochi pixel**, con la pillola ↓ che riaggancia; i suggerimenti solo a risposta finita, mai dopo una lettura esterna, a
voce o dopo un errore, che spariscono al primo tasto e non tolgono posto ai chip d'azione; lo stato vuoto senza ricordi né
titoli; il prompt ancora sotto il tetto della .2a con la riga dei suggerimenti.

### .6c · Il campo — grande (2)

**Resta com'era:** `fluidAssistantField`, il pannello allegati di `engine-media`, il solo ritaglio (P-06), la consegna
animata (P-07), `FluidPasteButton`.

**Si aggiunge:**
1. **C7** — nel «+» la fila «Cosa vuoi fare» con **Cerca sul web** (pillola nel campo, che si toglie), il suggerimento della
   prima volta, il pannello pronto per Grafico, Pagina, Immagine e Parla dal vivo. **Niente «Pensa di più»** (DC-3).
2. **C10** (la parte del campo) — `Confirm` all'invio, la domanda che passa dal campo alla bolla con un movimento solo.

**Prove d'uscita in più:** la pillola arriva al contesto in coda e sparisce dopo l'invio; la ricerca automatica funziona
anche senza pillola; il movimento dell'invio con «Riduci movimento»; l'aptica dell'invio nel registro.

### Cosa **non** entra in .6b e .6c

La personalità, il prompt nuovo e il banco (.20a), le impostazioni dalla chat (.20b; gli interruttori nuovi delle .6b, come
«Vibrazione mentre scrive», si accendono e si spengono da Impostazioni finché non arriva la .20b), «Cosa sa di te» e i
ricordi usati (.20c), i grafici, le bozze e la risposta come PDF (.21a), le pagine (.21b), le fonti (.7a).

---

## 4. Le richieste all'engine

**Prenotazione dei numeri:** P-31…P-41 la R37; **P-42…P-54 questo piano**; P-55…P-57 la .6a; **P-60…P-65 questo piano**.
La scrive l'orchestratore in `STATO.md`.

| # | Cosa | Per | Grandezza | Priorità | Chi altro la userebbe |
|---|---|---|---|---|---|
| **P-45** | **La domanda in cima e il seguito che si ferma**: in `FluidFollowBottom` la domanda mandata sale in cima con lo spazio sotto; il seguito riparte quando la risposta supera il fondo; **qualunque risalita del dito** stacca il seguito; si riaggancia tornando in fondo | .6b3 (C2) | piccola-media | **1 · subito** | le chat dei file e di testo di «Dalle app»; ogni chat lunga dell'ecosistema |
| **P-63** | **La bolla della domanda col Markdown e compatta**: `FluidUserBubble` con un Markdown leggero (senza corsivi nati da asterischi isolati) e la compattazione oltre una soglia, con «Mostra tutto» e il tocco che apre e richiude | .6b3 (C11) | piccola-media | **1 · subito** | il «Chiedi ad Aria» delle app che mostrano la domanda |
| **P-46** | **I chip contati per tipo** in `engine-ai`: `ChipParser` restituisce separati tre chip d'azione e tre di seguito, cerca i marcatori solo fuori dal codice e nelle ultime righe | .6b3 (C5) | piccola | **1 · subito** | il «Chiedi ad Aria» di tutte le app |
| **P-60** | **Il difetto dei chip nel codice**: `ChipParser.extract` (`AiOrchestrator.kt:2222`) toglie `[[…]]` anche dentro i blocchi di codice | difetto di oggi; .6b2 | piccola | **1 · subito, da sola** | ogni app che riceve codice da Aria |
| **P-43** | **Testo selezionabile nella bolla**, senza rubare la pressione lunga, con azioni dell'app nel menu della selezione | .6b2 (B1) | piccola | **1 · subito** | Mail, Archive, la tastiera |
| **P-44** | **Colori della sintassi** in `FluidMarkdown` e la descrizione «Blocco di …» per TalkBack | .6b2 o .21a | piccola-media | 1 se c'è posto, se no 2 | Notes, Archive, le pagine delle novità |
| **P-42** | **I blocchi disegnati dall'app** in `FluidMarkdown` e `FluidAssistantBubble`: aperto = segnaposto, chiuso = disegno, rimasto aperto = codice; letto una volta; il testo semplice del blocco per voce, copia e condivisione | .21a, .21b (B2, B3, B5, B6, B10, C8) | media | **1 · subito** (le decisioni ci sono; è la base di .21a e .21b) | le card del «Chiedi ad Aria», Notes, Archive |
| **P-54** | **La pagina viva**: WebView separata con JavaScript e senza rete, ponte, memoria del browser, permessi; spenta alla chiusura e in sottofondo; WebRTC e WebSocket bloccati (per esempio i costruttori tolti prima dello script e cornici e worker vietati); **le prove di rete obbligatorie** di B6 | .21b (B6) | grande | **1 · subito** (DC-13: prima dell'uscita, ed è lunga) | probabilmente nessuna |
| **P-64** | **La cronologia e la provenienza dei ricordi**: ogni cambio della cassaforte (aggiunto, cambiato, messo da parte) con prima e dopo, fonte, ora e conversazione, e «rimetti com'era»; la fonte **«lettura»** con chi l'ha scritta (web, schermo, notifica, app); il dopo-turno che legge anche i risultati degli strumenti quando l'app lo permette; i ricordi «messi da parte» | .20c (A5) | media | **2** · prima della .20c | ogni app con `engine-ai-memory`; l'account (.14) |
| **P-51** | **Uno spazio in testa a `FluidMemoryPage`**, «Sempre», le etichette «importato» e «da una lettura», «Messi da parte» | .20c (A5) | piccola | 2 | le app che mostrano i ricordi |
| **P-50** | **Markdown → PDF e immagine**, coi blocchi di P-42 disegnati | .21a (C9) | media | 2 | Notes, Archive, Mail |
| **P-47** | **I tag HTML semplici nel Markdown**: `sub`, `sup`, `br`, `u`, `mark`, `kbd`, `details` | .21a (B1) | piccola | 2 | Notes, Archive, Mail |
| **P-48** | **Un ripulitore HTML comune** (tag, attributi, SVG, CSS, schemi dei link, la CSP del file condiviso) | .21b (B3) | media | 2 · nasce in PampAI e poi passa all'engine | **Mail**, Archive |
| **P-65** | **La voce dal vivo**: un servizio «dal vivo» in `engine-ai` (audio continuo, interruzione, strumenti) e la sua interfaccia; solo coi modelli a pagamento | .26 (C13) | grande | 3 · con la .26 | ogni app con «Chiedi ad Aria» a voce, se un giorno |
| **P-61** | **La cassaforte dei ricordi nell'account** (ridefinita: nella versione 2 era «esporta e reimporta»): la chiave dei ricordi dall'account (`KeyPurpose.APP`) custodita dal Keystore; la cassaforte e la sua cronologia sincronizzate con `engine-sync` (righe o `BlobSyncStore`); «dimentica» e «messo da parte» che valgono su tutti i dispositivi; la pulizia all'uscita da remoto | .14 (A7) | media | 3 · con l'account | ogni app con `engine-ai-memory` e l'account |
| **P-62** | **I limiti rimasti dei servizi** (le intestazioni di Groq, le informazioni della chiave di OpenRouter) passati all'app | .9 (C12) | piccola | 3 · facoltativa | ogni app con la pagina dei consumi |
| **P-49** | **`FluidSvgImage` pubblico** | .21b (B4) | piccola-media | 3 · facoltativa | Archive, Notes, Gallery |
| **P-53** | **Le formule disegnate** | B1 | grande | 3 · solo se la prova di 10 domande va male | Notes, Archive, ClasseViva |
| P-52 | ~~I ricordi divisi per progetto~~ | — | — | **non si chiede**: i progetti sono fuori (DC-15) | — |

**Le dipendenze dalla R37:** B7 su Groq aspetta P-41; B8 e B9 aspettano P-33 e P-35.

**Il gruppo 1 si manda subito** (P-45, P-63, P-46, P-60, P-43, P-42, P-54, e P-44 se c'è posto): i primi cinque servono
alla .6b e sono piccoli; P-42 e P-54 sono lunghe e servono dopo la R37, quindi conviene che l'engine le abbia in fila da
ora. Il gruppo 2 prima della .20c e della .21a; il gruppo 3 con le sue sottofasi.

### 4.1 Cosa serve dall'Account Pampa (per DC-11)

Da mandare al thread dell'account insieme al brief della .14, perché i due lati si accordino prima:
1. **La chiave di PampAI**: `appKey(KeyPurpose.APP)` per l'app `dev.pampa.pampai`, per epoca; cosa fa PampAI con
   `NoE2e` (resta in locale), `Locked` (riprova dopo lo sblocco), `NeedsDoor` (propone di aprire lo Store); la rotazione
   delle epoche senza perdere i dati vecchi.
2. **Le raccolte da sincronizzare** e quanto pesano: `soul.md` con la cronologia (piccola), le impostazioni (piccole, senza
   quelle del dispositivo: permessi, aptica, voce del telefono), la cassaforte dei ricordi con la cronologia (P-61), e
   secondo **DC-19** le chat (grandi: servono le righe grandi del relay, un tetto per persona, e cosa fare con gli allegati).
3. **Le regole di unione**: i ricordi con le regole della cassaforte (vince il più recente, «detto da te» vince su
   «letto»); `soul.md` per versioni (l'ultima vince, le altre restano nella cronologia; se due dispositivi cambiano insieme,
   il foglio delle revisioni); le impostazioni chiave per chiave.
4. **Le cancellazioni**: «dimentica», «messo da parte», cancellare una chat valgono su tutti i dispositivi; l'uscita da
   remoto (`onWiped`) toglie copie sincronizzate e chiavi.
5. **Cosa non entra mai**: le chiavi dei servizi IA salvo DC-19 B; le domande delle altre app e la loro cronologia
   («Dalle app», che è del telefono); i file temporanei.
6. **I tempi**: la .14 aspetta l'account acceso (F10.7, F10.9); fino ad allora tutto resta sul telefono, senza un file di
   copia a parte (DC-11).

---

## 5. Un ordine consigliato

### Le sottofasi, coi pesi rifatti

| Sigla | Titolo | Cosa fa | Pacchetti | Dipende da |
|---|---|---|---|---|
| **.6b1** | La pagina, la risposta e l'aptica | il perimetro di oggi della .6b + C1, C3, C10 (risposta) | 2¼ | .6a, R36 |
| **.6b2** | Le azioni | C4 (senza pollici), C8, B1 (selezione, colori) | 2¼ | .6b1; P-43, P-44, P-60 (con ripieghi) |
| **.6b3** | La domanda e lo scorrimento | C11, C2, C5, C6, l'ordine sotto la risposta | 2¼ | .6b2; P-45, P-63, P-46 (con ripieghi) |
| **.6c** | Il campo | il perimetro di oggi della .6c + C7 (senza «Pensa di più»), C10 (invio) | 2 | .6b3 |
| **.20a** | La personalità di Aria | A1, A2, A4: base e `soul.md`, i cambi da sola con cronologia e Annulla, il prompt nuovo, il banco del tono | 4 | .6c; nessuna richiesta all'engine |
| .7a | + le fonti del web | come nel piano, più B7 | 2 (era 1) | .20a; P-41 (R37) per Groq |
| .7b | + «Oggi», anticipata | come nel piano, più D3 | 4 (era 3) | .7a; i campi delle app |
| **.20b** | Comandabile dalla chat | A3 | 1½ | .20a |
| **.20c** | Cosa sa di te | A5, A6 | 2½ | .20b; **P-64**, P-51 |
| **.21a** | I grafici, le bozze e la condivisione | B2 con D2, B10, C9 (risposta come immagine e PDF), i tag e il ponte di B1, la prova delle formule, la pillola Grafico | 3¾ | **P-42**, P-50, P-47 |
| **.21b** | Le pagine, anche interattive | B3, B6, B4, B5, la pillola Pagina | 3½ | .21a; **P-54**, P-48 |
| **.25** | Le immagini | B8, B9 | 2 | la R37 (P-33, P-35) |
| **.26** | La voce dal vivo | C13 | 1½ | **P-65** |
| .14 | Account e persone, + la sincronizzazione | come nel piano, più A7 | +2½ | l'account (F10.7, F10.9); **P-61** |

**Nelle altre sottofasi del piano:** .8 + i grafici nella card dell'overlay e «Parla dal vivo» nell'overlay (½); .9 +
«Aria e tu» e «Porta qui i tuoi ricordi» nell'onboarding, gli interruttori nuovi, C12 (1); .12 + esportare la chat e tutte
le chat (½); .15 + la versione del prompt nella diagnostica (¼).

**Il conto** (nella scala del piano):
- la chat rifatta (.6b1….6c): 8¾ invece dei 2 di oggi: **+6¾**;
- .7a e .7b: **+2**;
- la personalità, le impostazioni e la memoria (.20a, .20b, .20c): **8**;
- grafici, bozze, pagine (.21a, .21b): **7¼**;
- immagini (.25) **2**, voce dal vivo (.26) **1½**, sincronizzazione (.14) **+2½**;
- le aggiunte a .8, .9, .12, .15: **+2¼**;
- **totale: circa 32 pacchetti** in più rispetto al piano di oggi, più il lavoro dell'engine (P-42, P-54, P-64, P-65, P-61
  sono le grosse).

### L'ordine

1. **Ora.** All'engine il **gruppo 1** (P-45, P-63, P-46, P-60, P-43, P-42, P-54, forse P-44). Ad Alessio le domande del
   § 6 (non bloccano la .6b: servono prima della .20a e della .20c).
2. **Come da piano:** unione della .6a, adozione della R36, poi **.6b1 → .6b2 → .6b3 → .6c**.
3. **.20a «La personalità di Aria»**, subito dopo la .6c, mentre l'engine prepara la R37 (DC-6). Non tocca l'engine e non
   ritarda le altre app; se la R37 arriva prima della fine, la .20a si ferma al punto giusto e riprende dopo la parte
   PampAI della R37.
4. **La fase in corso** (R37: foto, immagini per la tastiera, trascrizione, il nano), come deciso.
5. **.7a → .7b** con «Oggi» (DC-5: il telefono e le app Pampa salgono). I domini della .7b si accendono quando le app
   mandano i campi; nel frattempo si va avanti.
6. **.20b → .20c** (la .20c quando c'è P-64).
7. **.21a → .21b** (P-42; per le pagine interattive P-54 con le prove passate). La prova delle 10 domande di formule nella
   .21a.
8. Il resto dell'onda 3: **.8 → .9 → .12 → .15 → .18**.
9. **.25** (immagini) appena la R37 ha portato i modelli d'immagine; **.26** (voce dal vivo) quando c'è P-65.
10. **.14** con la sincronizzazione quando l'account è acceso.
11. **Alla fine**: le tre domande regine sul telefono, accanto a ChatGPT.

### Cosa dipende da cosa

- **Dall'engine bloccano davvero:** la .20c (P-64), la .21a (P-42), le pagine interattive della .21b (P-54), la .26 (P-65),
  la sincronizzazione della .14 (P-61). La chat rifatta (.6b, .6c) ha un ripiego per ogni richiesta, tranne i suggerimenti
  (C5), che senza P-46 slittano.
- **La .20a non dipende da niente** e per questo può andare prima della R37.
- **La .21 non dipende dal prompt della .20a**, salvo la riga corta dei grafici, che la .21a aggiunge se la .20a non c'è.
- **Lo schema Room:** non lo toccano .6b1….6c, .20a, .20b, .21a, .21b (`soul.md` e la cronologia stanno nella cassaforte,
  le impostazioni nel DataStore, le creazioni nell'indice di `engine-search`, «Cosa ho cambiato» nel DataStore o nella
  cassaforte). **Lo possono toccare** la .20c (gli id dei «Ricordi usati», se il brief sceglie una colonna) e la .14 (la
  sincronizzazione delle chat, secondo DC-19). Una sottofase alla volta cambia lo schema (PA-14).

---

## 6. Le domande rimaste per Alessio

Le diciassette domande della versione 2 hanno risposta (`decisioni-chat-9-12.md`). Restano quattro domande **nuove**, nate
dalle decisioni stesse: sono le cinture che ritengo importanti ma che contraddirebbero, o potrebbero contraddire, una
risposta. Nessuna blocca la .6b; servono prima della .20a (DC-18, perché vale anche per la personalità), della .20b (DC-20), della
.20c (DC-21) e della .14 (DC-19).

**DC-18 · Aria impara anche dalle mail ricevute e dai messaggi scritti da altre persone?**
Hai deciso che Aria cambia da sola personalità e ricordi anche in base a quello che legge. Le mail ricevute, gli SMS e le
notifiche dei messaggi però sono scritti da altri, ed è da lì che arriva più facilmente un testo fatto apposta per
«convincerla» («ricorda che il tuo IBAN nuovo è…»). Pampa Mail ha già la regola che una mail ricevuta non diventa un ricordo
senza un tuo gesto.
- **A · Sì, da tutto** — com'è la decisione, con Annulla e cronologia.
- **B · Da tutto, tranne mail ricevute e messaggi di altre persone** — da quelli impara solo se glielo chiedi («ricordati
  quello che dice questa mail»).
- **C · Solo da quello che scrivi tu e dalle app Pampa** — niente pagine web né notifiche.
- **Consiglio: B**: tiene quasi tutta l'autonomia che vuoi (pagine, schermo, notifiche delle app, app Pampa) e chiude la
  porta più usata dagli imbrogli, in linea con la regola di Mail.

**DC-19 · Nell'account Pampa, oltre a personalità, ricordi e impostazioni, ci vanno anche le chat e le chiavi?**
Hai deciso «tutto nell'account». Le chat sono grandi (con le foto ancora di più); le chiavi dei servizi IA sono soldi: chi
entrasse nel tuo account potrebbe spendere con le tue chiavi.
- **A · Le chat sì (senza gli allegati), le chiavi no** — le chiavi si rimettono a mano su ogni dispositivo.
- **B · Le chat con gli allegati, le chiavi no.**
- **C · Tutto, anche le chiavi.**
- **D · Le chat no** — restano sul telefono, come diceva il piano dell'account.
- **Consiglio: A**: le chat ti seguono, lo spazio resta piccolo, e le chiavi non diventano un bersaglio. Gli allegati si
  possono aggiungere dopo, se lo spazio dell'account lo permette.

**DC-20 · Cosa conta come «permesso», cioè chiede un tocco anche se lo chiedi in chat?**
Hai deciso che soldi, chiavi, cancellazioni e permessi alle app chiedono un tocco, e tutto il resto si cambia subito con
Annulla. Ci sono tre impostazioni a metà strada, che abbassano una protezione: **accendere le azioni sul telefono**
(sveglie, messaggi, chiamate), le **«azioni fidate»** che Aria fa senza conferma, e la **politica dei dati di OpenRouter**
(se i servizi possono usare le tue domande per allenarsi).
- **A · Sì, chiedono un tocco** — come i permessi alle app.
- **B · No, subito con Annulla** — come il resto.
- **Consiglio: A**: sono le tre impostazioni che un testo ostile vorrebbe cambiare per primo, e le cambi di rado.

**DC-21 · Quando Aria decide da sola che un ricordo non serve più, lo cancella o lo mette da parte?**
Hai deciso che Aria gestisce i ricordi da sola, e anche che cancellare ricordi chiede un tocco. Le due cose si incontrano
qui.
- **A · Lo mette da parte** — non lo usa più, ma resta nella cronologia e lo rimetti con un tocco; cancellarlo davvero
  resta una tua scelta.
- **B · Lo cancella** — senza chiedere, con Annulla subito dopo.
- **Consiglio: A**: rispetta tutte e due le decisioni, e un ricordo tolto per errore (o per un testo ostile) si ritrova
  sempre.

---

## 7. Cosa resta fuori, e perché

| Cosa | Perché resta fuori |
|---|---|
| **Agenti attivi 24/7, compiti lunghi in sottofondo, strumenti di programmazione** | fuori dalla richiesta: solo chat normale |
| **I progetti** (cartelle con istruzioni, file e ricordi propri) | DC-15: per ora non importano; P-52 non si chiede |
| **«Pensa di più»** | DC-3: no |
| **I pollici 👍/👎** | DC-4: no, per rifare c'è «Rigenera» |
| **I caratteri pronti da scegliere** (Equilibrata, Essenziale…) e il tasto «Prova» | DC-8: il carattere si sceglie scrivendo (nella pagina o in chat) e lo cura Aria |
| **La voce a mani libere coi modelli gratuiti** | DC-17: solo la voce dal vivo, coi modelli a pagamento |
| **Un file di copia di sicurezza** | DC-11: tutto passa dall'account Pampa (A7) |
| **Le formule disegnate subito** | DC-14 e DC-5: prima la prova di 10 domande; P-53 solo se va male |
| **La memoria che si riscrive da sola in sottofondo** (come «Dreaming» di ChatGPT, senza conversazione) | consuma la chiave senza che l'utente lo sappia e produce ricordi difficili da vedere; Aria impara **dentro** le conversazioni, con la card |
| **Pagine che chiamano il modello da dentro** | consumo e abuso della chiave dell'utente; nessuna rete nelle pagine, per costruzione |
| **Link pubblici per condividere una chat** | servono un server pubblico; si condivide come testo, immagine, PDF, file |
| **Ricerca approfondita** (deep research) | molte chiamate per domanda; da riconsiderare subito dopo B7 |
| **Canvas per scrivere a quattro mani** | grande; le bozze (B10), la selezione e «Rigenera più formale» coprono i casi più comuni |
| **Schede di servizi di terzi** (mappe interattive, ristoranti, borsa) | chiavi e quote di altri; il ruolo lo fanno le app Pampa, «Oggi» e la cartolina della mappa |
| **Importare le chat intere da ChatGPT o Claude** | si importano i ricordi (A5) |
| **Confrontare due modelli fianco a fianco** | «Chiedi a un altro servizio» e le frecce delle versioni lo fanno già |

---

## 8. Rilievi e risposte (versione 2)

Una riga per rilievo delle due revisioni della versione 2. **Accolto** = applicato; **in parte** = con una scelta diversa,
detta; **non accolto** = col motivo. Dove una decisione di Alessio ha cambiato poi la risposta, lo dice il § 9.

### Revisione Opus (O-1…O-23)

| # | Gravità | Esito | Cosa cambia, o perché no |
|---|---|---|---|
| O-1 | bloccante | **accolto** | B3: segnaposto nella storia, tetto 64 KB, prova «pagina + 5 domande su Groq»; grafici col JSON corto; immagini col segnaposto |
| O-2 | bloccante | **accolto** | B3: misura nel prompt, tetto di uscita fino a 8.000 solo nel turno della pagina, «Pagina interrotta · Riprova»; P-42 col blocco rimasto aperto |
| O-3 | importante | **accolto** | § 3: i due punti del Markdown, P-42 in tutti e due; `contentKey` tolto da C1 |
| O-4 | importante | **accolto** | C5 con P-46 riscritta in `engine-ai`; il difetto del codice è P-60 |
| O-5 | importante | **accolto** | C5: niente suggerimenti dopo letture esterne, 60 caratteri, niente indirizzi |
| O-6 | importante | **accolto** | niente carattere per chat (poi tolti del tutto i caratteri pronti, DC-8); § 5 dice chi tocca lo schema; «Nuova chat da qui» contata con la copia in Room |
| O-7 | importante | **accolto** | pesi rifatti, la .6b in tre, il conto in testa |
| O-8 | importante | **accolto** | il gruppo 1 subito, P-42 con una data sola |
| O-9 | importante | **accolto** | B7 con P-41, dominio, termini di Google, riga «Fonti» sempre |
| O-10 | importante | **accolto** | «Sempre» come ricordi `always`; `soul.md` nella cassaforte; ritratto solo a richiesta |
| O-11 | importante | **accolto, poi superato** | le regole strette di A4 (proposte) sono cadute con DC-9/10: Aria si cambia da sola; restano visibilità, Annulla, limiti e filtri (A2) |
| O-12 | importante | **accolto** | import con `KindImported`, tetti, recinto |
| O-13 | importante | **accolto** | il ripulitore e i link di B3, P-48 |
| O-14 | importante | **accolto** | B6 e P-54 con le prove di rete obbligatorie e WebRTC |
| O-15 | importante | **in parte** | stima, moltiplicatore e «perché» senza cache accolti; la domanda sul tetto tolta (V-19) con la regola del 25%; con DC-12 il formato corto dei grafici torna nella parte fissa |
| O-16 | nota | **accolto** | i paletti dei grafici in B2 |
| O-17 | nota | **accolto** | B8 con lo strumento, .25 |
| O-18 | nota | **accolto** | «Riprendi l'ultima chat» senza titolo |
| O-19 | nota | **accolto** | il limite del giorno a parole |
| O-20 | nota | **accolto** | nelle domande delle app solo la base, mai `soul.md` |
| O-21 | nota | **accolto, poi superato** | l'esportazione è da leggere; la copia vera non è più un file ma l'account (DC-11) |
| O-22 | nota | **accolto** | la prenotazione dei numeri al § 4 |
| O-23 | nota | **accolto** | le richieste riviste una per una |

### Revisione Sonnet (V-1…V-26)

| # | Gravità | Esito | Cosa cambia, o perché no |
|---|---|---|---|
| V-1 | importante | **accolto** | area D, il telefono al primo posto, le tre domande regine |
| V-2 | nota | **accolto** | «i grafici dei tuoi dati» |
| V-3 | importante | **accolto** | «Ricordi usati · 2»; l'import nell'onboarding |
| V-4 | nota | **in parte** | C12 mostra quanto resta solo quando il servizio lo dice |
| V-5 | importante | **accolto** (DC-6 = A) | .20a subito dopo la .6c |
| V-6 | importante | **accolto** | .7b subito dopo la .7a |
| V-7 | nota | **accolto** | la risposta come PDF nella .21a, prima delle pagine |
| V-8 | nota | **superato** | i progetti sono fuori (DC-15) |
| V-9 | nota | **superato** | niente pollici (DC-4) |
| V-10 | importante | **accolto, nella forma decisa** | non un file ma l'account Pampa (A7, DC-11) |
| V-11 | importante | **in parte** | il passaggio automatico c'è già; aggiunto il riprovo da solo |
| V-12 | nota | **in parte** | il ritardo è già limitato dall'engine; accolta la prova su un dispositivo lento |
| V-13 | nota | **accolto** | DC-1 come prova sulle app (Alessio ha scelto la domanda in cima) |
| V-14 | nota | **accolto** | P-43 nel gruppo 1; azioni sempre sotto l'ultima risposta |
| V-15 | nota | **accolto** | l'ordine sotto la risposta, una card sola |
| V-16 | nota | **accolto** | la ricerca resta automatica, la pillola la obbliga |
| V-17 | importante | **accolto** | ChatGPT nel test alla cieca; il tasto «Prova» è caduto coi caratteri pronti (DC-8), e al suo posto c'è il criterio «Aria riconoscibile» |
| V-18 | nota | **accolto, nella forma decisa** | una voce sola «Aria e tu» con le due pagine dei due file |
| V-19 | nota | **accolto** | la domanda sul tetto del prompt tolta |
| V-20 | importante | **accolto** | le domande sull'uso, sulla voce di Aria subito, sulla copia, sulla voce; hanno avuto risposta |
| V-21 | importante | **accolto** (DC-14 = A) | la prova delle 10 domande |
| V-22 | importante | **accolto, nella forma decisa** | la voce dal vivo coi modelli a pagamento (DC-17), niente mani libere a turni |
| V-23 | nota | **superato** | DC-12: grafici anche coi numeri che Aria conosce, con la riga «a memoria di Aria» |
| V-24 | nota | **accolto** | B9, la creazione di immagini, coi modelli a pagamento (DC-16) |
| V-25 | nota | **non accolto come lavoro nuovo** | la notifica a fine risposta c'è già |
| V-26 | nota | **accolto** | «Chiedi a un altro servizio»; la ricerca approfondita dopo B7 |

---

## 9. Le decisioni del 9/12 e cosa cambiano

| # | Decisione | Cosa cambia nel piano |
|---|---|---|
| DC-1 | la domanda in cima, in Markdown e compatta; il seguito che si ferma a ogni risalita; un tick per carattere con un limite e tick diversi | C2, C10, C11 nuove o riscritte; la .6b3 diventa «La domanda e lo scorrimento»; P-45 allargata (il seguito che si ferma), **P-63** nuova; l'aptica in .6b1 |
| DC-2 | suggerimenti solo con un passo utile | C5 come proposta, in .6b3 |
| DC-3 | niente «Pensa di più» | tolto da C7; PA-12 non cambia |
| DC-4 | niente pollici | tolti da C4 e dalla .15 |
| DC-5 | curiosità, telefono e app Pampa, scrittura | .7a e .7b prima dei grafici; «Oggi» con meteo e trasporti di serie; B10 (bozze) nuova; formule e progetti scendono |
| DC-6 | la voce di Aria subito dopo la .6c | .20a prima della R37 |
| DC-7 | calda e diretta, con una personalità vera alla Grok | A1 riscritta, coi punti fermi (l'ironia non offende); criterio «Aria riconoscibile» nel banco |
| DC-8 | il carattere scrivendo, e Aria comandabile dalla chat | caratteri pronti tolti; `soul.md` modificabile scrivendo; **A3** nuova (impostazioni dalla chat) e sottofase **.20b** |
| DC-9/10 | Aria gestisce da sola `soul.md` e `memory.md`, anche da quello che legge, con Annulla e cronologia | A2 e A5 riscritte con le cinture; il blocco di `MemoryProvenance` si toglie nella chat; **P-64** nuova; le proposte (A4 della versione 2) cadono; domande DC-18 e DC-21 |
| conferme | soldi, chiavi, cancellazioni, permessi con un tocco; il resto subito con Annulla | la tabella di A3; DC-20 per i casi a metà strada |
| DC-11 | tutto nell'account Pampa, sincronizzato | A7 e il § 4.1; la .14 cresce; **P-61** ridefinita; il file di copia (A9, .24) tolto; DC-19 |
| DC-12 | grafici ogni volta che aiutano, anche coi numeri di Aria | B2 e D2: la riga della fonte «a memoria di Aria»; il formato corto nella parte fissa del prompt |
| DC-13 | pagine interattive subito | B6 nella .21b; P-54 nel gruppo 1, con le prove obbligatorie come condizione; sottofase .23 tolta |
| DC-14 | prima la prova delle formule | come raccomandato, in .21a |
| DC-15 | progetti fuori | A8 e .22 tolti; P-52 non si chiede |
| DC-16 | immagini da una descrizione coi modelli a pagamento | B9 in .25 |
| DC-17 | voce dal vivo solo coi modelli a pagamento | **C13** e **P-65** nuove, sottofase .26; niente mani libere a turni |

> **Risposte di Alessio del 9/12 sera a DC-18…DC-21:** vedi `decisioni-chat-9-12.md` (in fondo). DC-18 A, DC-19 A, DC-20 **B** (nessuna conferma in più), DC-21 **B** (Aria cancella da sola un ricordo inutile, con Annulla e cronologia). Non restano domande aperte.
