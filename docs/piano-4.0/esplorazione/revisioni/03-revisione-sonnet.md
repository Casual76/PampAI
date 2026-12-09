# Revisione del piano «chat moderna» (03) · taglio: valore per l'utente

> Revisore: Sonnet 5.5, 9/12/2026. Ho letto `03-piano-chat-moderna.md`, `01-app-di-chat-oggi.md` e
> `02-pampai-e-engine-oggi.md`. Non ho toccato il piano. Mi sono messo nei panni di Alessio e di una persona che apre
> PampAI accanto a ChatGPT e Claude. La fattibilità e la sicurezza le guarda l'altro revisore: qui ne parlo solo dove
> cambiano quello che l'utente vede.
>
> **Gravità:** **importante** = va sistemato prima di fare le domande ad Alessio o prima di fissare l'ordine;
> **nota** = migliora il piano, non lo ferma. Nessun rilievo **bloccante**: il piano non porta fuori strada.

## Cosa regge (in breve)

- La scelta di non copiare «il modello che riscrive la propria anima» è giusta, e A4 (Aria *propone*, l'utente decide) è
  la parte buona dell'idea di Alessio senza il rischio.
- L'area C è scritta bene: sceglie le cose piccole che si notano subito (suggerimenti, azioni sotto la risposta, errori
  a parole, stato vuoto) e le mette per prime, dentro .6b e .6c.
- Il ripiego per ogni richiesta all'engine è una scelta sana: nessuna sottofase resta ferma ad aspettare, tranne la .21.
- La regola «funziona coi modelli gratuiti, o dice cosa succede senza» è quella giusta per questi utenti.

---

## 1. La visione

**V-1 · importante · § 1, punto 3 e struttura delle tre aree.**
*Problema.* Il punto di forza più vero e più unico di PampAI («conosce il tuo telefono e le tue app Pampa: voti, compiti,
autobus, meteo, calendario») è l'unico dei quattro che **non ha un'area di proposte**. A, B e C copiano le app grandi; il
piano dice che questo è «già il suo punto più forte» e poi non lo rafforza. Nell'ordine del § 5 la .7b (le schede delle
app, quelle che lo rendono *visibile*) non compare nemmeno: sta nascosta sotto «il resto dell'onda 3». Un utente che apre
PampAI accanto a ChatGPT e chiede «che compiti ho per domani?» riceve una risposta che ChatGPT non può dare: è lì che
nasce il «punto a favore» che Alessio dice che manca.
*Proposta.* (1) Mettere questo punto **per primo** nella visione. (2) Aggiungere una piccola lista «Aria sul tuo
telefono» (anche solo: la .7b in evidenza, lo stato vuoto con i suggerimenti dalle app, i grafici dei *tuoi* dati).
(3) Fissare tre «domande regine» come prova d'uscita del piano, da far vedere ad Alessio sul telefono: «fammi il grafico
della media di matematica da settembre», «riprendi quello che dicevamo ieri», «cosa sai di me?». Se queste tre
funzionano bene, la visione regge; se no, il resto è decorazione.

**V-2 · nota · § 1, punto 2 («PampAI può arrivare prima»).**
*Problema.* Il vantaggio dei grafici si appoggia su cose che il documento 01 stesso dice **non confermate** su Android
(visuals di Claude, canvas di ChatGPT «in arrivo»). Un vantaggio che dura fino al prossimo aggiornamento di ChatGPT non è
una ragione per scegliere PampAI, e l'utente normale non sa nemmeno cosa sia un «canvas».
*Proposta.* Riscrivere il punto così: «i grafici dei **tuoi** dati» (voti, consumi, spese, meteo). Quello le app grandi
non lo faranno mai, perché non hanno i dati.

**V-3 · importante · § 1, punto 1 («vedi tutto quello che sa di te»).**
*Problema.* È un buon argomento per chi legge una scheda del negozio, ma nell'uso di ogni giorno **non si nota**: la
trasparenza sta in una pagina che l'utente apre una volta. Quello che si nota è il contrario: Aria risponde «lo so, sei
vegetariana» e l'utente non capisce da dove arrivi. Nel piano c'è la riga «Ho riletto 2 chat» (A7) e la card quando un
ricordo si *salva*, ma nessun segno quando un ricordo viene *usato* in una risposta.
*Proposta.* Sotto le risposte in cui sono entrati dei ricordi, una piccola riga «Ricordi usati · 2» che si apre e permette
**Non usare** o **Dimentica** su ciascuno. È la trasparenza resa visibile *nel momento*, ed è l'unica cosa che le app
grandi non possono fare (ChatGPT ammette che non mostra tutto). Da verificare con l'engine che `book.prompt()` dica
quali ricordi ha messo. L'import dei ricordi da ChatGPT/Claude (A6) è invece un ottimo gancio per chi arriva da fuori:
metterlo in primo piano nell'onboarding (.9).

**V-4 · nota · § 1, punto 4 («nessun limite di messaggi»).**
*Problema.* È vero, ma i piani gratuiti di Groq, OpenRouter e Gemini hanno **limiti propri**, spesso più stretti di
quelli di ChatGPT gratuito. Se la visione promette «senza limiti» e poi l'utente vede «Groq è al limite», la promessa si
rompe proprio nel punto più frequente di frustrazione.
*Proposta.* Promettere altro: «gratis, senza abbonamento, e **vedi sempre quanto ti resta**». Aggiungere un piccolo
indicatore («Oggi: 38 richieste su circa 1.500 di Gemini gratuito», dallo strumento `consumo` che già c'è). Trasforma
l'ansia del piano gratuito in controllo, ed è qualcosa che ChatGPT non mostra.

---

## 2. Le priorità

**V-5 · importante · § 5, passo 5 (.20a dopo la fase in corso e la .7a).**
*Problema.* Alessio dice che PampAI è «un plain output dell'API». Il rimedio più diretto è l'anima, il carattere, «Tu» e
il prompt nuovo (A1, A2, A3, A5): costano poco (A1 e A3 sono «piccolo»), **non dipendono dall'engine** e cambiano
subito *ogni risposta*. Nell'ordine arrivano **dopo** .6b1, .6b2, .6c, la fase R37 e la .7a: cioè dopo mesi di lavoro
che Alessio vedrà come «la stessa app, ma più bella». Nel documento 01 «ha un carattere scelto da te» è il punto 2 dei
15; l'interfaccia curata è il punto 5.
*Proposta.* Staccare un **mini-.20a** (A1 anima + A3 «Tu» + una versione leggera di A5, senza i blocchi di grafici) e
farlo subito, in parallelo o subito dopo la .6b2. Aggiungere una domanda ad Alessio (DC-14): «La tua regola "prima la fase
in corso" vale anche per questi due pacchetti piccoli, che cambiano il tono di Aria da subito?».

**V-6 · importante · § 5, ordine e B2.**
*Problema.* La .7b (schede delle app) non è nell'ordine, ma B2 dà per scontato che esista quando arriva la .21 («se c'è
già la scheda della .7b, il grafico non ripete gli stessi dati»), e la visione la usa come argomento. Così com'è, l'ordine
può portare la .21 *prima* della .7b, e il grafico dei voti ripeterebbe quello che la scheda dei voti farebbe meglio.
*Proposta.* Scrivere la .7b nell'elenco, subito dopo la .7a (le due toccano lo stesso pezzo, la risposta con le app).

**V-7 · nota · § 5, .21 prima di C9, e B3 «pagine».**
*Problema.* B3 chiede ad Aria di scrivere 2.000–6.000 gettoni di HTML (lento, spoglio coi modelli piccoli) per ottenere
«una scheda da stampare». Per quasi tutti i casi («riassunto da stampare», «ricetta», «orario») basta **condividere la
risposta in Markdown come PDF** ben impaginato (C9, P-50): vale con ogni modello, non costa token in più, e «si condivide
facilmente» è il punto 14 dei 15. C9 sta nella .12, molto più tardi delle pagine.
*Proposta.* Anticipare il PDF/immagine della risposta (C9) prima delle pagine; tenere B3 come passo successivo, per i casi
in cui la pagina serve davvero (schemi in SVG, tabelle larghe). B4 e B5 diventano utili solo dopo.

**V-8 · nota · § 5, .22 (progetti) dopo .21.**
*Problema.* Se gli utenti sono studenti (ClasseViva, «Prof paziente», «quarto anno»), un progetto per materia con le sue
istruzioni vale più di una pagina HTML o di un grafico generato. La versione leggera (DC-12 A) è un pacchetto solo, senza
engine, e dà l'80% del valore (il piano lo dice da sé).
*Proposta.* Se la risposta alla domanda su «come usi Aria» (DC-13, V-20) conferma lo studio, portare i progetti leggeri **prima**
della .21.

**V-9 · nota · C4, il 👍/👎.**
*Problema.* «Restano sul telefono e servono alla diagnostica», in .15, molto dopo. Un pulsante che non fa nulla di visibile
l'utente impara a non toccarlo, e il 👎 che «chiede un motivo» e poi tace è peggio di niente.
*Proposta.* O non metterli, o far fare qualcosa al 👎: i motivi diventano subito una nuova versione («troppo lunga» →
rigenera più breve, «non ha capito» → rigenera «più semplice», «tono» → apri la pagina Aria). Così sono utili dal primo
giorno e si salvano anche per la diagnostica.

**V-10 · importante · § 7 e C9: backup e passaggio a un altro telefono.**
*Problema.* Il piano nota che PampAI ha `allowBackup="false"`, i ricordi sono cifrati con una chiave del Keystore e
«Esporta tutte le chat» è «l'unica copia di sicurezza». Ma si **esporta soltanto**: non c'è «Ripristina». Cambio telefono,
reinstallo o telefono perso: **Aria dimentica tutto di te**, mentre ChatGPT, Claude e Gemini ti riconoscono su ogni
dispositivo. Dire «ti conosce» (V-1, V-3) e poi perdere tutto è la rottura di fiducia più grave possibile. Il piano non ne
parla né in § 6 né in § 7. Alessio, tra l'altro, usa tablet e telefono: le chat non si seguono.
*Proposta.* Aggiungere a .20b (o alla .12) «Salva tutto di Aria» (chat, ricordi, istruzioni, in un file protetto da una
frase segreta) e **«Ripristina da un file»**. Chiedere ad Alessio (DC-15) se vuole anche un passaggio facile tra tablet e
telefono, e se ha già dove tenere il file (per esempio MyCloud).

---

## 3. L'esperienza nel dettaglio

### Area C

**V-11 · importante · C3, errori dei piani gratuiti.**
*Problema.* Il testo («Groq gratuito è al limite per un minuto», con conto alla rovescia e **tasti**) è molto meglio di
oggi, ma ChatGPT e Gemini non mostrano mai questo errore: lo gestiscono senza chiedere. Per chi usa chiavi gratuite
l'errore di limite è la delusione **più frequente di tutte**; due tasti sono ancora una richiesta di lavoro all'utente.
*Proposta.* Di serie: attesa breve (fino a ~60 s) → **riprova da sola** con la frase «Riprovo fra 40 s» e Annulla; limite
lungo o chiave rifiutata → **passa da sola al servizio successivo** (Gemini, ecc.) e lo dice in una riga sotto la risposta
(«Ho usato Gemini perché Groq era al limite»), con un interruttore in Impostazioni. I tasti restano come ripiego. Questa
scelta tocca la privacy (la domanda va a un altro servizio), quindi è una domanda ad Alessio (DC-16), non una decisione
tecnica.

**V-12 · nota · C1, il testo che arriva.**
*Problema.* Con `lagMillis` ~300 ms e il testo che compare carattere per carattere, su Groq (centinaia di parole al
secondo) l'animazione può essere **più lenta del modello**: l'utente aspetta un effetto invece di leggere. Il piano
prova «blocchi grossi senza salti», non «la risposta non arriva dopo di quanto potrebbe».
*Proposta.* Velocità adattiva: se il testo disponibile è molto più avanti di quello mostrato, accelerare fino a pareggiare
(mai più di ~1 secondo di ritardo); a risposta finita, mostrare subito il resto. Un tocco sul testo che arriva lo completa.
Provare anche su un telefono di fascia media, non solo sul Tab S9 a 120 FPS: gli utenti con chiavi gratuite non hanno
quasi mai un telefono di punta.

**V-13 · nota · C2 (la domanda in cima) e DC-1.**
*Problema.* In C2 il piano dice onestamente che il comportamento di ChatGPT e Claude «non è descritto nelle loro pagine
ufficiali, va guardato sul telefono». Poi, in DC-1, lo usa come argomento per Alessio come se fosse un fatto («è quello
che si vede oggi in ChatGPT e Claude»). Alessio ha le due app: può controllare in dieci secondi.
*Proposta.* Riscrivere DC-1 come una prova: «Apri ChatGPT, manda una domanda che avrà una risposta lunga: la domanda sale
in cima? Così vuoi che faccia Aria?». E, nel brief, tenere **entrambi i comportamenti dietro un interruttore** durante il
collaudo: sono due righe di scelta, non due rami di sviluppo.

**V-14 · nota · C4 e B1: selezionare una parte della risposta.**
*Problema.* Il documento 02 dava a P-37 (selezione nella bolla) urgenza **alta**; il 03 la declassa a **media** perché
c'è il ripiego («Seleziona testo» apre un foglio). Ma copiare una frase, un numero o un indirizzo da una risposta è un
gesto *quotidiano*: con il foglio sono due tocchi in più ogni volta, e in ChatGPT e Claude basta tenere premuto.
*Proposta.* Rimettere P-43 tra le più urgenti, alla pari con P-42. Meglio una selezione vera nella bolla che il foglio.
Nella riga delle azioni, stabilire inoltre dove stanno: sotto **l'ultima** risposta sempre visibili; sulle precedenti, solo
con un tocco (altrimenti la lista diventa una fila di icone).

**V-15 · nota · C5, C4, A4, A7, B7, B8, .7b: tutto sotto la risposta.**
*Problema.* Sotto una risposta il piano mette (alla fine) azioni, fonti numerate, «Ho riletto 2 chat», scheda dell'app,
grafico, striscia di immagini, card «Vuoi che lo ricordi?», card «Vuoi che risponda più corto?», chip di seguito. Presi uno
alla volta vanno bene; **insieme** sembra una demo tecnica, non la pulizia di ChatGPT o Claude.
*Proposta.* Una regola unica nel brief della .6b2: dopo una risposta, al più **un** blocco «extra» (card di ricordo o di
istruzione) e **una** riga di chip, in ordine fisso (scheda → fonti → azioni → chip); le card di proposta (A4) al più una al
giorno. I chip di seguito vanno anche **filtrati per qualità**: solo specifici alla risposta, mai generici («Dimmi di
più»), e non dopo ogni risposta, ma quando c'è davvero un passo logico.

**V-16 · nota · C7, il «+» con le azioni.**
*Problema.* Una pillola «Cerca sul web» che *forza* la ricerca è utile, ma l'utente normale si aspetta che Aria cerchi **da
sola** quando serve (in ChatGPT e Gemini è così). Se la ricerca scatta solo con la pillola, sembra una funzione nascosta
per esperti.
*Proposta.* Ricerca automatica di serie (con la riga di stato «Cerco sul web · 3 fonti» già prevista); la pillola serve a
*obbligare* la ricerca. Un primo avvio con un suggerimento una tantum che mostri la fila «Cosa vuoi fare».

### Area A

**V-17 · importante · A2, DC-4 e la condizione d'uscita di A5.**
*Problema.* La prova d'uscita è «Alessio legge alla cieca 10 coppie *prima / dopo*». Ma il suo metro è un altro: «non mi
verrebbe mai in mente di usare PampAI sopra ChatGPT o Claude». Migliorare rispetto a se stessa non basta se resta peggio
della concorrenza. E le cinque schede con «un esempio di risposta alla stessa domanda» rischiano di promettere una
differenza che coi modelli gratuiti piccoli non si sente.
*Proposta.* (1) Nel test alla cieca mettere **tre** risposte: PampAI prima, PampAI dopo, ChatGPT gratuito (stesse
domande). Criterio: «dopo» non peggiore di ChatGPT per almeno 7 domande su 10. (2) Gli esempi delle schede non scritti a
mano, ma **veri**: un tasto «Prova questo carattere» che manda la stessa domanda al modello scelto e mostra la differenza
dal vivo (una richiesta). Se non si sente, meglio saperlo prima di vendere cinque caratteri.

**V-18 · nota · A3, la pagina «Tu», e il nome delle tre pagine.**
*Problema.* Tre campi di testo vuoti spaventano chi non è sviluppatore («cosa deve sapere Aria di te?» è una pagina
bianca). Poi ci sono tre posti dove dire a Aria chi sei: «Tu», «Ricordi» e i fatti del profilo («detti da te», «osservati»,
«dedotti»). ChatGPT ha lo stesso difetto ed è noto per questo. E non è detto dove si trovano le tre pagine («Aria»,
«Tu», «Ricordi»): chi non le trova non le userà, e il punto debole di Alessio è proprio la personalizzazione che non si
nota.
*Proposta.* (1) Sotto ogni campo, 3–4 frasi d'esempio da toccare per aggiungerle («Sono uno studente di liceo»,
«Rispondimi in modo breve», «Dammi del tu»). (2) Una riga per pagina che spiega la differenza: «Tu = quello che vuoi che
Aria sappia sempre, scritto da te. Ricordi = quello che Aria impara parlando con te.» (3) Un'unica voce «Aria e tu» nel
cassetto o nelle Impostazioni con le tre pagine dentro. (4) Se il profilo di oggi resta, dire dove va (sotto «Tu»?).

---

## 4. Le domande ad Alessio (DC-1…DC-12)

**V-19 · nota · linguaggio delle domande.**
*Problema.* Alessio vuole tante domande (è scritto), quindi il numero va bene. Ma alcune non sono scelte di prodotto, o
usano parole che non dicono niente a chi non è sviluppatore: DC-8 («tetto di 1.900 gettoni», «cache», «gettoni al
minuto») non è una decisione sua, è una misura del banco; DC-2 (B) parla di «richiesta in più dei piani gratuiti»;
DC-1 cita «P-45»; DC-6 C cita «OpenClaw» e «74,4%», e per Alessio sono numeri senza contesto.
*Proposta.* Togliere DC-8 dalle domande (lo decide il banco, entro il tetto di ~1.900) e lasciarne solo la conseguenza in
parole: «Aria potrebbe consumare un po' più della quota gratuita». Riscrivere DC-2, DC-6 e DC-11 con una frase d'esempio
dal vivo invece del termine tecnico («vedresti questo: …»). Dove è possibile, accompagnare la domanda con uno
schermo o un breve filmato fatto sul telefono, non solo con parole: DC-1, DC-2, DC-4, DC-5 sono scelte da vedere.

**V-20 · importante · domande che mancano.**
*Problema.* Le dodici domande decidono il «come», ma nessuna chiede **cosa Alessio e gli altri facciano davvero con
Aria**: studio, scrivere mail, domande veloci, comandi al telefono, app Pampa. È la risposta che decide metà dell'ordine
(formule V-21, progetti V-8, pagine V-7, voce V-22). Inoltre mancano le scelte che emergono sopra.
*Proposta.* Aggiungere:
- **DC-13** · «Per cosa usi Aria di più, e chi altro la userà?» (più risposte possibili: studio, scrittura, curiosità,
  comandi sul telefono, app Pampa; telefono, tablet o entrambi);
- **DC-14** · il carattere e «Tu» subito, prima della fase in corso? (V-5);
- **DC-15** · backup e passaggio tra dispositivi (V-10);
- **DC-16** · passaggio automatico a un altro servizio quando uno è al limite (V-11);
- **DC-17** · la voce (V-22).
Rinumerare di conseguenza. DC-3, DC-7, DC-9 e DC-12 sono buone: non toccarle.

**V-21 · importante · DC-11, le formule.**
*Problema.* La raccomandazione «per ora Unicode, il grosso delle domande di scuola si legge bene così» è un'affermazione
**non provata**. Il piano stesso tratta Aria come aiuto allo studio («Prof paziente», «quarto anno», ClasseViva). In un
liceo italiano, frazioni, radici, sistemi, limiti e integrali sono il pane quotidiano, e `(x²−1)/(x+1)` o `√(x+3)` scritti
in Unicode si leggono male. Nel documento 01 le formule sono nella «base delle tre app»; chi apre PampAI accanto a ChatGPT
e vede formule storte, pensa subito «app amatoriale».
*Proposta.* Prima di scegliere A: far provare ad Aria 10 domande tipiche di matematica e fisica e guardare il risultato
con Alessio. Se studiare conta (V-20), portare **P-53 prima della .21** (le formule servono a più persone dei grafici) e,
come soluzione ponte, migliorare `MathText` per frazioni e radici in forma leggibile.

**V-22 · importante · § 7, la voce dal vivo e DC mancante.**
*Problema.* Il piano scrive che la voce dal vivo «si riapre solo se Alessio la vuole davvero» e poi non gliela chiede in
nessuna delle 12 domande. Nel documento 01 «Parla» è il punto 7 dei 15, ed è la funzione più mostrata nelle pubblicità di
ChatGPT e Gemini. Tra «niente» e «Live vera» c'è una via di mezzo a costo basso: **conversazione a mani libere a turni**,
col microfono che si riapre da solo dopo la lettura della risposta e un tocco per interrompere, usando STT e TTS che
PampAI ha già (`AskMode.VOICE`).
*Proposta.* DC-17: A) com'è oggi (dettatura e «Leggi»); B) **mani libere a turni**, un pacchetto piccolo-medio sulla parte
PampAI, nessuna richiesta all'engine; C) voce dal vivo vera (P-41, grande, forse non disponibile con i modelli gratuiti).
Raccomandare B se Alessio la usa in macchina o in cucina.

**V-23 · nota · DC-9, i grafici «anche senza che glieli chiedi».**
*Problema.* «Quattro o più numeri da confrontare» fa scattare un grafico spesso inutile; con i modelli gratuiti i numeri
sono spesso inventati o approssimati, e un grafico lo rende più credibile di una tabella. ChatGPT usa una tabella.
*Proposta.* Di serie: grafico spontaneo **solo con dati degli strumenti** (voti, consumi, meteo) o su richiesta; per il resto
una tabella. È la forma che l'utente apprezza di più e anche quella più onesta.

---

## 5. Cosa resta fuori (§ 7)

**V-24 · nota · immagini generate, § 7 e B8.**
*Problema.* La riga «Generare e modificare immagini: è la fase in corso (R37)» può far credere ad Alessio che Aria potrà
*creare* immagini da un testo. Il documento 02 dice che l'engine non ha modelli di immagini (`ModelKind` solo `CHAT` e
`STT`) e che R37 porta foto, immagini nelle risposte e trascrizione; non è chiaro che includa la generazione. «Fa immagini»
è il punto 9 dei 15, e si vede subito.
*Proposta.* Verificare cosa porta davvero R37. Se è solo «mostrare immagini trovate o modificate», dirlo senza giri (e
aggiungere «creare un'immagine da un testo» come domanda ad Alessio, con Gemini come candidato).

**V-25 · nota · § 7: la notifica a fine risposta.**
*Problema.* Non è né nel piano né nelle esclusioni. Con i modelli gratuiti, spesso lenti, l'utente lancia una domanda e
passa a un'altra app: se la risposta non arriva quando torna, sembra che PampAI si sia fermata. Gemini ha aggiunto la
notifica a luglio 2026 (documento 01, punto 15 dei 15).
*Proposta.* Verificare cosa succede oggi quando si esce dall'app a metà risposta; se si interrompe, è un problema serio e
va in .6b1; se continua, una notifica «Aria ha finito» è un pacchetto piccolo, da aggiungere alla .15 o alla .9.

**V-26 · nota · le altre esclusioni.**
*Giudizio.* Il resto regge: agenti e programmazione, la memoria che si riscrive da sola, anima modificata da Aria, link
pubblici, schede di terzi. Sulla **ricerca approfondita** il motivo (consumo) è vero, ma con Gemini gratuito e le fonti
numerate (B7) è probabilmente la «magia» a più basso costo che resta; da riconsiderare subito dopo B7, non «dopo
l'uscita». Il confronto tra due modelli fianco a fianco è già coperto, ma conviene chiamare il tasto «Chiedi anche a…»,
non «Rigenera con…» (chi non è sviluppatore capisce subito la differenza).

---

## Un ordine che terrebbe conto di tutto

1. **.6b1 → .6b2 → .6c** (come nel piano, con V-12, V-14, V-15, V-16).
2. **Mini-.20a** (A1 anima, A3 «Tu», A5 leggero): se Alessio accetta DC-14.
3. Fase R37.
4. **.7a + .7b** insieme (fonti numerate, schede delle app).
5. **.20a** completo, **.20b** con **backup e ripristino**.
6. **C9 (PDF e immagine)**, poi **.22 leggera** (progetti) se l'uso è studio.
7. **.21** (grafici dei dati, pagine) dopo P-42; **P-53** (formule) prima o con la .21 se studiare conta.
8. Il resto come nel piano; voce a mani libere (DC-17 B) dopo la .12.

---

## Verdetto

**DA CORREGGERE.** Il piano è solido e l'area C è in gran parte pronta. Ma l'ordine e le domande, che sono le due cose che
Alessio leggerà, hanno punti che vanno sistemati *prima* di consegnarglieli: il punto di forza più vero (le app Pampa) non
ha proposte e la .7b manca dall'ordine; il carattere di Aria, che risolve la sua lamentela di oggi, arriva troppo tardi;
mancano cinque domande che cambiano l'ordine (DC-13…DC-17: uso reale, carattere subito, backup, passaggio automatico, voce) e le formule
sono rimandate con un'affermazione non provata. Nessuno di questi punti richiede di rifare il piano: bastano le correzioni
V-1, V-3, V-5, V-6, V-10, V-11, V-17, V-20, V-21, V-22 e poi si può chiedere.
