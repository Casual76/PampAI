# Brief · F12.pampai.6b2 — Le azioni

> **Aggiornamento dell'orchestratore, 12/12 sera (vale sopra il resto del brief):**
> - **La base è `main @ 916db3c`**: contiene la `.6b1` **e i quattro giri di ritocchi grafici** di Alessio
>   (`piano.md` § 3.4; § 18 di `F6b1-report.md`). Le righe di PampAI citate qui (ramo della `.6b1` a `c5c76a7`) si sono
>   spostate parecchio: rileggi i file. In particolare `ChatTopBar.kt` non c'è più (la barra è quella di `FluidScreen`,
>   col selettore del modello a destra: il segno del ramo e «Continuata da» del § 6.8 vanno lì) e la riga a richiesta
>   esiste già per le risposte di prima (`actionsOpen`, `F/chat/ChatMessages.kt:398`): il § 1.1 la estende all'ultima.
> - **Si lavora solo sul PC**, nel worktree `D:\t3-worktrees\pampai\f12-6b2`, build in `D:/pampai-build/f12-6b2`. Niente
>   VM Cloud, quindi **niente push** del ramo (l'eccezione del § 12 non vale).
> - **I comportamenti dei ritocchi non regrediscono**: la barra di scrittura, Conversazioni a pagina intera sul
>   telefono, il menu «+» e l'anello, il riprovo che non riparte da solo, «Solo modelli gratuiti» ovunque, gli accenti.
>   Il limite dell'orizzontale con la tastiera (D-B2, P-77) è noto e **fuori da questa sottofase**.
> - **Due note del collaudo del giro 3 entrano nella tappa 1** (§ 8): **N-15**, la risposta arrivata dopo il riprovo
>   automatico si mostra come «2/2» (capire se il tentativo fallito deve restare una versione; di serie no, se non ha
>   testo); **D-H**, subito dopo l'invio il tasto a destra a volte sfarfalla (Stop pieno, microfono per circa 300 ms, poi
>   lo Stop grigio dei primi 400 ms; `D:\pampai-build\aria-android\qa-design3\video\p8-stop.mp4`). Le altre note di quel
>   collaudo e della verifica 4 (§ 18.8 di `F6b1-report.md`) sono della `.6b3` e della `.6c`.
> - **I collaudi del § 10 (Tab S9 ed emulatore) li fa partire l'orchestratore** con agenti a parte, dopo la consegna:
>   chi implementa prepara i copioni del § 10.1 e gli APK, e non usa dispositivi.

- **Pacchetto:** 2 di 3 della `.6b` («La chat rifatta»), dopo la `.6b1` (la pagina, la risposta e l'aptica) e prima della
  `.6b3` (la domanda e lo scorrimento) e della `.6c` (il campo). Il perimetro è la sezione «F12.pampai.6b2 · Le azioni»
  del § 5 di `piano.md` (su `main` da `a2cd3b7`; nel worktree della `.6b1` c'è ancora la versione di prima) e il § 3 di
  `esplorazione/03-piano-chat-moderna.md` (C4, C8, B1). Le decisioni di Alessio in `esplorazione/decisioni-chat-9-12.md`
  **vincolano**: qui contano **DC-4** (niente pollici) e **DC-3** (niente «Pensa di più»).
- **Ramo / worktree:** `f12/6b2-azioni`. I worktree li crea l'orchestratore: sulla VM Cloud
  `/home/builder/worktrees/pampai-f12-6b2` (build e prove), sul PC `D:\t3-worktrees\pampai\f12-6b2` (APK firmati,
  dispositivi). Build sul PC in `D:/pampai-build/f12-6b2`.
- **Base:** **`main` dopo l'unione della `.6b1`, `main @ 916db3c` (unione della `.6b1` in `6d16fb7`)** (lo scrive l'orchestratore quando apre il
  ramo), con Engine **R36** `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981`. Tutte le API dell'engine citate qui sono
  controllate su quel commit. Se l'orchestratore adotta prima la **R36.1** (`e0466b466e21a56c6e294784b353d27005920a12`),
  il brief vale uguale: la R36.1 tocca solo `FluidOverscroll`, `FluidScrollPhysics` e `FluidPageHost`, nessuna API di
  questo brief. Se invece su `main` arriva una R con **P-43, P-60 o P-44**, vale la colonna «con l'engine» della tabella
  qui sotto.
- **Room:** **passa a v15** (decisione D-2 di Alessio, 10/12: la chat nata con «Nuova chat da qui» sa da quale chat
  viene). **Due colonne nuove in `conversations`**, `forkedFromId` e `forkedFromTitle`, entrambe nulle di serie; la
  migrazione **`14 → 15`** è un'`AutoMigration` di sole aggiunte, come le `8 → 14`; lo schema **`15.json`** esportato e
  **`Migration14To15Test`** nello stesso commit, con **`14.json` aggiunto ai file immutabili** accanto a `7.json..13.json`;
  `Migration13To14Test` e `MigrationsTest` si aggiornano (§ 6.5). Il perché e il confronto con le strade senza schema sono
  al § 6.5. **Cambia la regola del § 6 del piano** («le `.6b1`…`.6c` non toccano lo schema») e la riga `.6b2` del § 5
  («nessun cambio di schema»): la `.6b2` lo tocca, una volta, e la prossima sottofase che lo cambia (la `.5` o la `.27a`)
  prende la v16. Lo scrive l'orchestratore in `piano.md` e in `STATO.md`. **Nessun altro ramo cambia lo schema mentre la
  `.6b2` è aperta** (PA-14; la `.6b3` non lo tocca). Se si usa la linea di taglio, **la v15 resta riservata alla
  `.6b2-bis`**. Il resto di «Nuova chat da qui» sono righe nuove nelle tabelle di oggi; la variante di «Rigenera» non si
  salva (§ 5.6). Nessuna chiave nuova nel DataStore.
- **Vincoli immutabili:**
  - NON modificare `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, `STATO.md`. Lo schema Room cambia **solo**
    come al § 6.5 (v15, due colonne nullabili in `conversations`): nessun'altra tabella, colonna o indice.
  - NON leggere, stampare né loggare `local.properties` o segreti. Niente chiavi vere: le prove usano il servizio finto.
  - NON aggiungere permessi in `AndroidManifest.xml`, né provider: il file della chat condivisa passa dal provider di
    condivisione che l'engine dichiara già nel manifest di PampAI (§ 2.4).
  - Ogni nuovo metodo `@Test` ha il nome **sotto i 50 caratteri**.
  - Gradle solo da `gradle-slots` (`gradle_prepare`), `--max-workers=2`, `--rerun` sui test.
  - `AskInput(strictToolExecution = true)` resta in ogni domanda: le varianti di «Rigenera» passano dalla stessa strada di
    «Rigenera» (§ 5.2) e una prova lo controlla.
  - **La guardia dei metodi del dex resta verde** (`verificaMetodiDex<Variante>`, report della `.6b1` § 13.2: 60.000
    unità per l'APK, 20.000 per le classi `Ldev/pampa/`). Il codice nuovo di `AssistantEngine` va in **funzioni sue**, non
    dentro le fasi di `answerTurn`.
  - **Niente pollici** (DC-4): nessun tasto, voce di menu, azione di TalkBack o stringa «Mi piace» / «Non mi piace» / 👍 /
    👎.
    **Niente «Pensa di più»** (DC-3): le varianti di «Rigenera» non cambiano modello né livello (niente `deep`, niente
    profondo), e nessuna si chiama così.
  - **PampAI è l'app, Aria è il chatbot** nei testi (regola di `brief-comune.md`).
- **Regole dell'engine** (`skill/fluid-engine/references/regole.md`), come nella `.6b1`: angoli `ContinuousCornerShape`;
  colori da `MaterialTheme.colorScheme`; tipografia da `MaterialTheme.typography`; movimento solo da `FluidMotion`, «Riduci
  movimento» rispettato; **una vibrazione per momento**. In più, per questa sottofase: i menu sono quelli dell'engine
  (`rememberFluidContextMenu` + `FluidContextAction`, mai un `DropdownMenu` di Material); i fogli sono
  `FluidGlassModalPortal(presentation = Sheet)` (`FluidSheet` è deprecato); la copia passa da `fluidCopyToClipboard`; le
  notifiche della pagina da `LocalFluidNotificationHostState`.

**Percorsi abbreviati** (come nel piano): **C/** = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`,
**F/** = `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`. Per l'engine (relativi a `engine/`):
**BUB** = `engine-ai-ui/…/aiui/chat/FluidChatBubbles.kt`, **ACT** = `engine-ai-ui/…/aiui/chat/FluidChatActions.kt`,
**MD** = `engine-ui/…/ui/fluid/FluidMarkdown.kt`, **MDP** = `engine-ui/…/ui/fluid/FluidMarkdownParser.kt`, **ORC** =
`engine-ai/…/ai/orchestrator/AiOrchestrator.kt`, **UIF** = `engine-ui/…/ui/fluid/`. Le righe di PampAI sono quelle del
ramo della `.6b1` a `c5c76a7`: dopo l'unione possono spostarsi di poco.

## Le richieste all'engine e i ripieghi (la `.6b2` non aspetta nessuno)

Il gruppo 1 (`esplorazione/richieste-gruppo-1.md`) è partito il 9/12; l'engine lo mette nel primo pacchetto d'interfaccia
della R38. Per la `.6b2` conta così:

| Pezzo della `.6b2` | Richiesta | Con l'engine (se una R che la contiene è su `main` quando si apre il ramo) | Ripiego che PampAI usa intanto |
|---|---|---|---|
| il codice con `[[…]]` intero, salvato e mostrato | **P-60** | il testo di `AskResult.answer` è già giusto; via il § 3.2, il § 3.3 resta solo se l'engine non tocca il codice in linea | § 3: PampAI ripara il testo dalla risposta grezza della storia, e protegge il codice in linea nella bolla |
| selezionare una parte della risposta | **P-43** | `FluidAssistantBubble` selezionabile; via «Seleziona testo» | § 7.1: «Seleziona testo» apre la risposta in un foglio con `FluidMarkdown(selectable = true)` |
| «Dalle app» col Markdown e i link spenti | **P-43** (i link spenti) | `AssistPlainAnswer` diventa la bolla coi link spenti (§ 7.3) | resta il testo semplice della `.6b1` (promessa 6) |
| il codice a colori, e detto bene da TalkBack | **P-44** | niente da fare in PampAI: lo fa `FluidMarkdown`; si guarda nel collaudo | il codice in un colore solo, come oggi |

Se una richiesta arriva **durante** la `.6b2`, la si adotta solo con una R nuova adottata da `main` (PA-01). Altrimenti il
ripiego resta, e lo toglie la sottofase dopo che la adotta. Se nessuna arriva, la `.6b2` chiude coi ripieghi: non ne
dipende.

## L'ordine di consegna e la linea di taglio

Il pacchetto era grande (2¼); con le decisioni del 10/12 (la chat condivisa come file e lo schema v15) sale a circa
**2¾**. Si consegna a **tappe**, ognuna con un commit e la suite dei moduli toccati verde, dalla più sicura alla più
incerta:

1. **Le note aperte della `.6b1`** (§ 8). Piccole, separate, con le loro prove.
2. **Il testo giusto** (§§ 2.1, 2.2 e 3): il ripiego di P-60, «Copia», «Copia come testo semplice». Funzioni pure, più un
   punto in `AssistantEngine`.
3. **La riga delle azioni e i menu** (§ 1), con «Seleziona testo» (§ 7.1) e il contrasto (G4).
4. **«Leggi ad alta voce»** (§ 4).
5. **Le varianti di «Rigenera»** (§ 5): la domanda, il contesto, la risposta di prima. **Prima del codice** si scrivono le
   prove «prompt di sistema identico con e senza variante» e «la risposta di prima non resta nella storia» (§ 9.4.3–4).
6. **«Condividi»: la chat come file Markdown** (§§ 2.3–2.6): il testo del file, il file nella cache legato alla sua chat,
   il selettore, la pulizia.
7. **«Nuova chat da qui» e lo schema v15** (§ 6): la migrazione `14 → 15` con la sua prova (e le prove vecchie
   aggiornate), la copia in Room **con le scritture del registro** (§ 6.3b), i file con gli errori di disco, la temporanea
   su tre livelli, il segno del ramo e «Continuata da».
8. **Il collaudo** sul Tab S9 (con la migrazione dall'APK della `.6b1`) e sull'emulatore (§ 10).

**La linea di taglio:** se il tempo non basta, la tappa **7** («Nuova chat da qui» **con** la migrazione) passa a una
consegna **`.6b2-bis`** sullo stesso ramo, col suo collaudo breve (passi M e A5 del Tab, B2, B7 e B7b dell'emulatore),
**senza toccare la `.6b3`**: la migrazione e la sua prova viaggiano sempre insieme alla copia, mai da sole, e la v15 resta
riservata. Con il taglio, nella `.6b2` **non ci sono** la voce «Nuova chat da qui» del menu, la sua azione di TalkBack e il
segno del ramo; le prove §§ 9.5 e 9.5b, la parte «Nuova chat da qui» delle §§ 9.1.4 e 9.1.5 e del passo B3 passano alla
`.6b2-bis`; Room resta a v14. Le tappe 1–6 e il collaudo dei loro passi sono il minimo della `.6b2`. Se una tappa si blocca
su un difetto dell'engine, si scrive nel report con file e riga, e l'orchestratore decide se tagliarla allo stesso modo.

---

## 0. Cosa vede Alessio alla fine

Secondo la [direzione dell'11 dicembre](esplorazione/aria-minimale.md), un tocco su una risposta riuscita,
anche l'ultima, mostra **Copia · Leggi · Rigenera ▾ · Condividi · ⋯**. Un secondo tocco la chiude. **Rigenera ▾**
apre un menu: *Di nuovo*, *Più breve*, *Più dettagliata*, *Più semplice*, *Più formale* e, con più di un servizio,
*Chiedi a Gemini* (o agli altri). Ogni scelta fa una versione nuova, con le frecce ‹ 2/3 ›. **⋯**, o la pressione lunga
sulla risposta, apre: *Copia come testo semplice*, *Leggi ad alta voce*, *Nuova chat da qui*, *Seleziona testo*.
**Leggi** fa parlare la voce scelta nelle impostazioni (di serie quella del telefono) e salta i blocchi di codice; il tasto
diventa **Ferma**, e uscendo dall'app la lettura si ferma. **Condividi** manda **tutta la chat** come file Markdown
(`‹titolo›.md`) col selettore di Android; per mandare il testo di una risposta sola c'è Copia. **Nuova chat da qui** apre
una chat nuova che contiene la conversazione fino a quella risposta, coi suoi allegati, **con lo stesso titolo**, il segno
del ramo accanto e sotto «Continuata da ‹chat di partenza›»; il titolo si può cambiare come quello di ogni chat, e si
continua di lì senza toccare l'altra. Le azioni già fatte nella chat di partenza (una sveglia) restano fatte: nella copia
«Rigenera» non le rifà. Una risposta con `np.array([[1, 2]])` nel codice si vede e si copia intera. Sulla
domanda restano Copia e Modifica e rinvia. Nessun pollice.

---

## 1. La riga delle azioni (C4)

### 1.1 Dove sta, e quando

Oggi ogni risposta finita ha la sua riga (`AnswerActionRow`, `F/chat/ChatMessages.kt:404–432`): le frecce, Copia,
Condividi, Rigenera (o Riprova) e Dettagli. Diventa così:

- **Ogni risposta riuscita**, compresa l'ultima, parte con la riga chiusa.
  **Un tocco sulla risposta** la fa comparire. Un secondo tocco, il tocco su
  un'altra risposta (che prende lei la riga) o una domanda nuova la tolgono. Lo stato è in `ChatRoute`
  (`rememberSaveable`, l'id della risposta aperta o null), si azzera cambiando conversazione. Compare con una dissolvenza
  di `FluidMotion`; con «Riduci movimento» di colpo.
- **Restano sempre**, anche sulle risposte di prima: le frecce delle versioni (`VersionSwitcher`, sono navigazione, non
  azioni), la riga d'errore della `.6b1` (`FailureActionRow`) e, su una risposta fallita o fermata, «Riprova» e
  «Dettagli». Una risposta fallita mostra quello che mostra oggi, **più «Condividi»** (che manda la chat intera, § 2.3: oggi
  sotto una fallita non c'è, `ChatMessages.kt:419–421`).
- **Mentre Aria scrive** la riga non c'è (lo slot `actions` della bolla compare solo con `settled`, BUB:396–404).
- **L'ordine sotto la risposta** resta quello di oggi (card delle ricevute, card della memoria, consiglio, riga d'errore,
  riga delle azioni: `ChatMessages.kt:317–351`). Riordinare tutto secondo il § .6 del piano è della `.6b3`.

**Il tocco.** Il contenitore di `FluidAssistantBubble` apre e chiude le azioni al tocco, con Invio da tastiera
e con TalkBack. Conservare il fuoco e l'etichetta dell'azione quando si aggiunge la pressione lunga.
Evitare di comprimere l'intera risposta. Un tocco su un link, su un chip, sull'intestazione
(«Ci ho lavorato N s») o su un tasto esegue solo la relativa azione (§ 9.1.3).

### 1.2 I tasti

In una **`FlowRow`** come oggi, con `spacedBy(0.dp)` in orizzontale (i bersagli da 48 dp stanno già uno accanto all'altro):
coi cinque tasti (240 dp) e le frecce delle versioni, su un telefono da 360 dp o al 200 % la riga deve andare a capo, e una
`Row` sfora. Si prova sull'emulatore (B4). Nell'ordine:

| Tasto | Icona | Cosa fa | Quando |
|---|---|---|---|
| **Copia** | `FluidIcons.ContentCopy` (`FluidIconsOutline.kt:254`) | il testo come l'ha scritto Aria (§ 2.1) | c'è del testo |
| **Leggi** / **Ferma** | `VolumeUp` (`:1106`) / `Stop` (`:1004`) | § 4 | c'è del testo, risposta finita |
| **Rigenera ▾** | `Refresh` (`:866`) con `ExpandMore` (`:374`) piccolo accanto | apre il menu delle varianti (§ 5.1) | come oggi: non su un comando rapido (`LOCAL_OUTCOME`, `STOPPED_OUTCOME`), spento mentre Aria lavora (`locked`) |
| **Condividi** | `Share` (`:950`) | **tutta la chat** come file Markdown (§ 2.3); il nome per TalkBack «Condividi la chat come file» | sempre, se la chat ha almeno una risposta finita (anche sotto una risposta fallita) |
| **⋯** | `MoreHoriz` (`:692`) | il menu del § 1.3 | sempre |

- **Rigenera ▾** è un composable di PampAI (`RegenerateMenuButton`): bersaglio di 48 dp, l'icona e la freccina, il tocco
  apre il menu con `rememberFluidContextMenu` (`UIF/FluidContextMenu.kt:225`) e `Modifier.fluidContextMenuAnchor`
  (`:310`), come `RegenerateAction` oggi (`ChatMessages.kt:602–624`). **Non** `FluidSplitButton` (`UIF/FluidSplitButton.kt:212`):
  è una capsula di vetro da barra, troppo pesante sotto una risposta. Il nome per TalkBack: «Rigenera: apre le varianti».
- Su una risposta **fallita, fermata o vuota** resta la pillola **«Riprova»** di oggi (riprova subito) col menu «Chiedi a
  ‹servizio›» quando ci sono più servizi: niente varianti, non c'è un testo da riscrivere.

### 1.3 Il menu «⋯» e la pressione lunga

Lo stesso menu, aperto dal tasto ⋯ o dalla pressione lunga su qualunque risposta finita (anche le precedenti, senza aprire
la riga):

1. **Copia come testo semplice** (§ 2.2);
2. **Leggi ad alta voce**, o **Ferma la lettura** se sta leggendo questa (§ 4);
3. **Nuova chat da qui** (§ 6), solo su una risposta `DONE` e non mentre Aria lavora su questa conversazione;
4. **Seleziona testo** (§ 7.1), **solo finché non c'è P-43**.

- Il menu è `rememberFluidContextMenu(actions = { listOf(FluidContextAction(…)) })` (`FluidContextAction`:
  `UIF/FluidGlassModalPortal.kt:121–164`). La pressione lunga suona `FluidHapticEvent.Open`, come fa
  `Modifier.fluidContextMenu` dell'engine (la funzione a `UIF/FluidContextMenu.kt:580`, il colpo a `:594`).
- **Il menu «sollevato» su una risposta lunga.** `rememberFluidContextMenu` solleva l'elemento ancorato
  (`presentation = ContextMenu`): con una risposta di trenta righe il sollevamento può essere brutto. Si guarda nel collaudo
  (§ 10.2, passo A1); se lo è, si passa `preview` con un'anteprima corta (le prime tre righe) o si ancora il menu al punto
  del dito. Scrivi la scelta nel report.
- Per «Seleziona testo» e «Nuova chat da qui» `FluidIcons` non ha un'icona (niente `SelectAll`, `CallSplit`, `AltRoute`):
  si usano `Icons.Rounded.SelectAll` e `Icons.Rounded.CallSplit` di Material, che PampAI ha già
  (`compose-material-icons-extended`, `gradle/libs.versions.toml:39`). Nota per l'engine nel report.

### 1.4 TalkBack

- **Ogni risposta finita** (anche quelle senza riga) ha le azioni personalizzate **Copia**, **Copia come testo semplice**,
  **Leggi ad alta voce** (o **Ferma la lettura**), **Rigenera** (apre il menu), **Condividi la chat come file**, **Nuova
  chat da qui**, più le versioni di oggi (`versionAccessibilityActions`, `ChatMessages.kt:302`). Chi usa TalkBack non deve
  passare dal tocco che apre la riga.
- I tasti hanno nomi a parole intere («Leggi ad alta voce», «Ferma la lettura», «Altre azioni»), non solo l'icona.

### 1.5 Il contrasto delle icone (G4 della `.6a`)

Il difetto: «le icone copia, condividi e rigenera sono grigie chiare e molto distanziate, circa 3:1»
(`revisioni/F6a-qa3-tabs9-visivo.md:159`). `FluidSmallAction` (ACT:43–63) ha l'icona di 18 dp in `onSurfaceVariant`
(`0xFF68686E` chiaro, `0xFFAAAAB2` scuro, `FluidTheme.kt:832`) e non accetta né colore né misura; sul fondale della chat (il
velo e l'aurora) il tratto sottile resta sotto.

- **`AnswerAction`** (composable di PampAI, in `F/chat/AnswerActions.kt` nuovo): bersaglio di 48 dp come
  `FluidSmallAction`, **icona di 20 dp**, colore `onSurface` con l'alfa che serve perché **il tratto misurato sui pixel**
  stia ad almeno **4,5:1** sul fondale della chat, in chiaro e in scuro, a riposo (senza aurora). **[O]**: 4,5:1 e non il
  minimo di 3:1 delle icone, perché sono piccole e sottili. Spento (Aria al lavoro): alfa 0,38 come l'engine.
- **La distanza:** i bersagli uno accanto all'altro senza spazio in mezzo (oggi `spacedBy(4.dp)` più i 48 dp: icone a 52 dp
  l'una dall'altra). Le frecce delle versioni restano dove sono.
- **Come si misura** (collaudo, § 10.2 passo A1 in chiaro, § 10.3 passo B5 in scuro): sulla cattura a piena risoluzione, il
  pixel più scuro (in chiaro; più chiaro in scuro) del tratto di ogni icona contro la mediana di un riquadro di fondo di
  10×10 pixel accanto all'icona, senza aurora. **Criterio:** ≥ 4,5:1 così misurato. Se con l'antialiasing di un tratto
  sottile non si arriva, **ripiego** [O]: ≥ 3:1 sul pixel e ≥ 4,5:1 fra il colore dichiarato (`onSurface` con la sua alfa) e
  il colore del fondale del tema; i numeri vanno nel report. Nota per l'engine: un colore e una misura in
  `FluidSmallAction`.

### 1.6 La domanda

La pressione lunga sulla bolla dà **Copia** e **Modifica e rinvia**. La matita compare accanto alle frecce
quando l'ultima domanda ha più versioni. Nessun comando fisso sotto una domanda ordinaria.

---

## 2. Copia, Copia come testo semplice, e Condividi la chat

### 2.1 Copia

**Il testo come l'ha scritto Aria**: `message.text`, col Markdown e le formule com'erano, con
`fluidCopyToClipboard(context, text, label = "Aria", confirmation = "Copiato")` (ACT:104–113; il messaggio «Copiato» lo
mostra l'engine solo sotto Android 13, da Android 13 c'è quello di sistema). È quello che fa oggi (`ChatRoute.kt:239`,
`ChatMessages.kt:626`). Col ripiego di P-60 (§ 3) il testo salvato ha il codice intero.

### 2.2 Copia come testo semplice

Il testo senza il Markdown, col **codice intero** e gli elenchi coi puntini:
`FluidMarkdownParser.plainText(MathText.rewrite(text), includeCode = true, bullets = true, options =
FluidMarkdownOptions())` (MDP:561–592). **Le opzioni di serie, non quelle dell'assistente:** con
`FluidAssistantMarkdownOptions` (`hideChipMarkers = true`, `engine-ai-ui/…/aiui/markdown/FluidAssistantMarkdown.kt:15`)
il parser toglie i `[[…]]` anche dal codice in linea (MDP:327), e `np.array([[1, 2]])` diventerebbe `np.array()`. Il testo
salvato non ha marcatori dei chip fuori dal codice (li toglie l'orchestratore, o il § 3.2), quindi le opzioni di serie non
lasciano niente in più. La funzione sta in `F/chat/MarkdownLite.kt` (`AriaPlainText.of(text)`).

### 2.3 Condividi: tutta la chat come file Markdown (decisione D-1)

**Decisione di Alessio (10/12):** «Condividi» manda **tutta la chat come file Markdown (`.md`)**, col selettore di
condivisione di Android. Per mandare il testo di una risposta sola c'è **Copia**. Il tasto sta nella riga di ogni risposta
(§ 1.2) e manda sempre **la chat intera**, qualunque sia la risposta da cui lo si tocca. Oggi «Condividi» manda il testo
di una risposta (`fluidShareText`, `ChatMessages.kt:629`, `ChatRoute.kt:240`): quella strada si toglie.

**Cosa c'è nel file** (`ChatMarkdownExport.build(…)`, nuovo, Kotlin puro in `C/chat/ChatMarkdownExport.kt`):

```markdown
# Ricetta della carbonara

Chat con Aria in PampAI · esportata il 10 dicembre 2026 alle 10:52
Continuata da «Cosa cucino stasera»        ← solo se la chat è nata con «Nuova chat da qui» (§ 6.8)
Chat temporanea                              ← solo se lo è

---

### Tu · 10 dic 2026, 10:31

Come si fa la carbonara per quattro?

Allegati: dispensa.jpg                       ← solo i nomi, mai il file

### Aria

Per quattro persone ti servono…

---

### Tu · 10 dic 2026, 10:35

…
```

- **La versione visibile e basta:** le domande e le risposte del ramo mostrato (`MessageTree.path` sulla foglia attiva, come
  la lista della chat), nell'ordine; le altre versioni no, e nessun «versione 2 di 3».
- **Le domande** come le ha scritte l'utente. **Gli allegati:** solo la riga «Allegati: ‹nome›, ‹nome›», mai il file, mai il
  percorso.
- **Le risposte in forma pulita:** il testo salvato (`message.text`), che non ha **marcatori dei chip fuori dal codice** e,
  col § 3.2, ha il codice intero (quindi un `[[` **dentro** il codice, come `np.array([[1, 2]])`, c'è: è codice, non un
  marcatore); mai il U+2060 del § 3.3; il Markdown e le formule come le ha scritte Aria. Una risposta fallita è la riga in
  corsivo «_Risposta non riuscita._»; una fermata a metà, il testo che c'è e «_(fermata a metà)_»; una vuota o in corso non
  c'è.
- **Niente segreti e niente dati interni:** si legge **solo** `messages.text` del ramo (come la lista della chat) e i nomi
  degli allegati, mai i record degli scambi (`exchange_records`: il contesto della domanda, i risultati degli strumenti), mai
  i ricordi o le loro card, le ricevute, i passaggi (modelli, servizi, consumi), gli id interni. In più **ogni testo che
  finisce nel file** (il titolo, «Continuata da», le domande, le risposte, i nomi degli allegati) passa da
  **`AiCredentialText.scrub(text, "[chiave tolta]")`** (`engine-ai/…/ai/keys/AiCredentialText.kt:43`), messaggio per
  messaggio: una chiave o un gettone incollati per sbaglio non escono [O]. IBAN e codice fiscale no: sono contenuto
  dell'utente.
- I turni privati che si vedono nella chat ci sono (sono quello che l'utente ha davanti, e condividere è un suo gesto) [O].
  Una chat temporanea c'è, con la riga «Chat temporanea»; il file sparisce con lei (§ 2.5).
- **Una chat enorme:** il file si scrive a pezzi con un `BufferedWriter` (mai una `String` unica), un messaggio alla volta
  letto dal ramo; il lavoro si annulla uscendo dalla chat (la cartella a metà si cancella); oltre **5 MB** [O] il file si
  ferma con la riga «_(chat troppo lunga: il file si ferma qui)_» e la notifica della pagina lo dice.
- **Il nome del file** (`ChatShareFiles.fileName(title)`): le lettere e cifre di `Character.isLetterOrDigit` (accenti
  compresi), gli spazi e `-_,()`; il resto diventa `_`; i `_` di fila diventano uno; via `.`, spazi e `_` ai due capi; al più
  60 caratteri, poi `.md`. Se resta vuoto o di soli `_` (un titolo di sole emoji, un titolo che era solo un punto), «Chat con
  Aria.md». Il titolo intero, non ripulito (solo con `scrub`), va nel `# …` dentro il file. La pulizia dell'engine
  (`fluidSafeFileName`, `FluidShareFiles.kt:347`) è `internal`, e `FluidShareFiles.newFile` mette il file in una cartella a
  caso che il § 2.5 non saprebbe riconoscere: per questo cartella e nome li fa PampAI.

### 2.4 Il file: nella cache, dal provider, in sola lettura

- **Dove:** nella **cache** dell'app, mai in `/sdcard` né in una cartella condivisa: sotto la radice delle uscite
  dell'engine, `cacheDir/fluid-share/` (`FluidShareFiles.root`, `engine-ui/…/ui/fluid/share/FluidShareFiles.kt:36`), in una
  cartella sua `chat-‹uuid›/‹nome›.md`, così la pulizia del § 2.5 tocca solo i file della chat. **Nel percorso non c'è l'id
  della conversazione** (chi riceve vede l'Uri).
- **Chi fa cosa, fra i moduli** (`core-assistant` non vede `engine-ui`: `core-assistant/build.gradle:59–65`,
  `feature-assistant/build.gradle:63`):
  - in **`core-assistant`**, `C/chat/ChatMarkdownExport.kt` (il testo) e `C/chat/ChatShareFiles.kt` (le cartelle `chat-*`,
    il loro indice per conversazione, la scrittura, il nome, la pulizia) e il lavoro `ChatShareCleanupWorker` accanto ad
    `AssistFileCleanupWorker`; la cartella `"fluid-share"` vi è **scritta a mano**, e **una prova in `feature-assistant`**
    controlla che sia uguale a `FluidShareFiles.Folder` (se l'engine la cambia, la prova cade);
  - in **`feature-assistant`**, `F/chat/ChatShare.kt` (nuovo): `FluidShareItem`, `FluidShareIntents`, il selettore;
  - il lavoro si mette in coda da `PampaiApplication.onCreate`, come `AssistFileCleanupWorker.schedule`
    (`app/src/main/kotlin/dev/pampa/pampai/PampaiApplication.kt:105`), e a ogni condivisione.
- **Chi lo espone:** il `FileProvider` di condivisione che l'engine dichiara **già** nel manifest di PampAI, con l'autorità
  di PampAI: `FluidShareFileProvider`, `${applicationId}.fluid.share`, **non esportato**, solo la cartella `fluid-share/`
  (`engine-ui/src/main/AndroidManifest.xml:41–44`, `res/xml/fluid_share_paths.xml`). Niente provider nuovo, niente
  modifica al manifest: controlla nel manifest risultante e scrivilo nel report. Non il `FileProvider` di PampAI
  (`${applicationId}.files`, `feature-assistant/src/main/AndroidManifest.xml:7–15`), che espone gli allegati: le uscite
  stanno separate.
- **In sola lettura:** chi riceve ha solo il permesso di lettura dell'Uri che gli si passa (`FLAG_GRANT_READ_URI_PERMISSION`
  col `ClipData`, `FluidShareIntents.send`, `UIF/share/FluidShareIntents.kt:32–52`); nessun permesso di scrittura, mai.
- **Come parte:** `FluidShareItem.file(context, file, mimeType = "text/markdown", title = ‹titolo›)`
  (`UIF/share/FluidShareItem.kt:107`) **`.copy(subject = ‹titolo›)`** (`file(…)` non prende l'oggetto; il campo è a `:53`), e
  `FluidShareIntents.chooser(context, item, title = "Condividi la chat")` (`:61`), che toglie dal selettore le attività di
  PampAI che ricevono condivisioni (mandarsi la chat da soli non serve). Il testo del file si prepara su `Dispatchers.IO`;
  **mentre si prepara il tasto Condividi è spento** (un secondo tocco non apre due selettori né fa due cartelle), e se ci
  mette più di 300 ms il tasto mostra l'attesa. Se sull'emulatore il selettore con `text/markdown` mostra poche app, si prova
  `text/plain` col nome `.md` e si scrive la scelta nel report.

### 2.5 Il file si cancella

**La regola** [O]: si cancella tutto ciò che ha più di un'ora (chi riceve può leggerlo un po' dopo: la mail che si scrive,
il messaggio che parte), e **subito** il file di una chat che non c'è più. Chi la fa girare:
- a ogni nuova condivisione, prima di scrivere il file nuovo, le cartelle `chat-*` più vecchie di un'ora;
- all'avvio dell'app, lo stesso;
- **un lavoro una volta** di WorkManager (`ChatShareCleanupWorker`, nome unico, `REPLACE`, ritardo di un'ora), sul modello
  di `AssistFileCleanupWorker` della `.4b` (`C/assist/files/AssistFileCleanup.kt:158`), per quando l'app non si riapre. È
  «quando il sistema lo permette»: con Doze può partire più tardi (e c'è sempre la pulizia di un giorno dell'engine,
  `FluidShareFiles.clean`, `:133`);
- **il legame con la chat:** `ChatShareFiles` tiene un piccolo indice (cartella → id della conversazione) in un file della
  cache **fuori** da `fluid-share/` (`cacheDir/chat-share-index.json`), così nessuno che riceve un Uri lo vede. `delete` di
  una conversazione (e quindi l'uscita da una **temporanea**, che passa da `deleteTemporary` → `delete`) toglie le sue
  cartelle; `deleteAll` e il passaggio a un archivio nuovo (PA-25, «Ricomincia con un archivio nuovo»: chi implementa trova
  il punto e lo scrive nel report) tolgono **tutte** le `chat-*` e l'indice. Una cartella che non è nell'indice (indice perso)
  segue la regola dell'ora.
Le altre uscite dell'engine sotto `fluid-share/` non si toccano. **Da dire nel report:** una bozza di mail con il file
allegato, riaperta dopo più di un'ora, può non trovarlo più (dipende dall'app che l'ha ricevuto: molte lo copiano subito).

### 2.6 E l'esportazione della `.12`

**La `.6b2` ne fa la prima parte**, la `.12` la riprende. Qui nascono `ChatMarkdownExport` (il testo, provato da solo), il
file nella cache con la pulizia, e la condivisione di **una** chat col selettore di Android. La `.12` aggiunge, sullo stesso
`ChatMarkdownExport`: «Salva come file» col selettore dei file (`FluidShareIntents.createDocument`), il PDF (P-50), tutte
le chat insieme, il lavoro in sottofondo per le esportazioni lunghe, il foglio comune `FluidShareSheet`. Da aggiornare nel
piano (lo fa l'orchestratore): nella `.12` «la risposta condivisa col foglio comune» non c'è più, la condivide Copia; e la
riga di C9 sulla risposta come immagine e PDF (`.21a`) va riletta con D-1.

- Sul Tab il selettore di sistema **non si apre mai** (`brief-comune.md`): Condividi si prova al PC (il testo, l'`Intent`, il
  file e il suo permesso), nel **manifest risultante dell'app** (`processDebugManifest`: c'è `FluidShareFileProvider` con
  `${applicationId}.fluid.share`, `exported="false"`) e sull'emulatore (§ 10.3, B1).

---

## 3. Il codice con `[[…]]` (P-60) e il ripiego

### 3.1 Dove si rompe

- **Il testo salvato.** `ChipParser.extract` (ORC:2219–2234, chiamato su `finalAnswer` a ORC:969) toglie ogni `[[…]]`
  (regex `\[\[([^\]]+)]]`, ORC:2220) **anche dentro i blocchi di codice**, e in più tocca gli spazi **dappertutto, codice
  compreso**: via gli spazi in fondo alle righe, tre o più a capo diventano due, testo rifilato. Il risultato va in
  `AskResult.answer` e in `Exchange.answer`, e PampAI lo salva (`C/runtime/AssistantEngine.kt:910`,
  `conversations.complete(messageId, result.answer, result.chips)`) e lo pubblica nel `Done` (`:992`).
- **Il testo grezzo c'è.** L'orchestratore mette in fondo allo scambio la risposta **com'è stata scritta**, coi marcatori:
  `Message.Assistant(text = finalAnswer)` in `Exchange.messages` (ORC:972, :1466–1478; `Conversation.kt:24–31`). PampAI
  lo legge già, subito dopo la domanda, per togliere i ricordi (`stripTurnMemory(conversation, run.turnBase, …)`,
  `AssistantEngine.kt:465`).
- **Il testo mostrato.** `hideChipMarkers` nasconde i marcatori solo nel testo in linea (paragrafi, titoli, elenchi, celle,
  e **anche dentro gli spezzoni di codice in linea**), non nei blocchi di codice (MDP:81–84, :114–131, :327, :617). La bolla
  passa sempre `FluidAssistantMarkdownOptions` e non accetta altre opzioni (BUB:362–370).
- **Mentre arriva.** `Answering.partial` è il testo **grezzo** del giro (ORC:1924–1938): coi marcatori, coi `[[` del codice.

### 3.2 Il testo salvato: `AriaChips.repair` (nuovo, `C/chat/AriaChips.kt`, Kotlin puro)

Subito dopo `askWithRequestPreview` (`AssistantEngine.kt:455–460`), in una funzione sua:

```kotlin
val raw = (history.conversation.exchanges.getOrNull(run.turnBase)?.messages?.lastOrNull() as? Message.Assistant)?.text
val repaired = AriaChips.repair(cleaned = result.answer, raw = raw, chips = result.chips)   // testo e chip
```

- **`repair`:** dal testo grezzo toglie i marcatori `[[…]]` **solo fuori** dai blocchi di codice (recinti ```` ``` ```` e
  `~~~`, anche non chiusi fino alla fine) e dagli spezzoni `` `in linea` ``, e mette a posto gli spazi come `ChipParser`
  **solo fuori dai blocchi**.
- **La rete di sicurezza:** il testo riparato passato dalla stessa pulizia di `ChipParser` (tutti i marcatori via, gli spazi
  normalizzati) deve dare **esattamente** `result.answer`. Se no (un testo grezzo che non è quello della risposta: un turno
  di ricerca, un recinto strano), si tiene `result.answer` com'è. Così la riparazione cambia solo il contenuto del codice.
- **I chip nati dentro il codice:** un `[[apri:Meteo]]` scritto in un blocco di codice oggi diventa un chip. Se il marcatore
  di un chip compare **solo** dentro il codice nel testo grezzo, il chip si toglie.
- **Dove vale:** lo stesso testo riparato va in `conversations.complete` (`:910`), nel `Done` (`:992`), in
  `ExecutionResult` (`:1035`) e al titolo (`:1030`); e `Exchange.answer` della conversazione in memoria si aggiorna (una
  copia dello scambio), così riassunto e titoli vedono lo stesso testo. Se `AskResult` è una `data class` (ORC:57–79), basta
  `result.copy(answer = …, chips = …)`; se no, il testo e i chip passano a `commitTurn` e `finishTurn`.
- **Le risposte già salvate** prima della `.6b2` restano rotte: il testo grezzo di allora non c'è più su disco in modo
  affidabile. Scrivilo nel report.
- **La storia per il modello** non cambia: con la storia lunga l'orchestratore rimanda `Exchange.messages`, cioè già il
  grezzo.

### 3.3 Il testo mostrato: `AriaMarkdown.shown`

In `F/chat/AriaMarkdown.kt` (`shown`, `:41–44`; `cutOpenChip`, `:52–61`):

- **Il `[[` aperto in coda** si taglia solo **fuori dal codice**: un `[[` dentro un blocco aperto o uno spezzone in linea
  aperto resta (oggi sparisce per qualche centinaio di millisecondi: il commento di `:49` lo dice).
- **Il codice in linea protetto:** dentro gli spezzoni `` `…` `` fra le due `[` si mette un **U+2060** (word joiner,
  invisibile), così la regex dell'engine (`\[\[[^\]\n]*]]`, MDP:617) non lo prende e la bolla mostra `np.array([[1, 2]])`.
  Solo nel testo **mostrato**: il testo salvato, copiato, condiviso e letto non lo ha mai. I blocchi di codice non serve
  toccarli (l'engine non li pulisce).
- Vale per la bolla della chat, per la chat nuova e per `ResponseBody` dell'overlay (che usa `AriaMarkdownOptions`), perché
  passano tutti da `shown`.

### 3.4 Il testo semplice di PampAI

`PlainText` (`C/voice/PlainText.kt`, usato dalla voce e dalle anteprime) toglie i `[[…]]` **dopo** aver tolto gli apici
inversi (`inline`, `:39–46`): `` `np.array([[1, 2]])` `` diventa `np.array()`. Il marcatore si toglie solo fuori dagli
spezzoni di codice. I blocchi di codice li tiene già com'erano.

### 3.5 Quando arriva P-60

Nella sottofase che adotta la R con P-60: via `AriaChips.repair` e la protezione del codice in linea (se l'engine non
nasconde più i marcatori nel codice in linea, come chiede P-60); restano le prove, che devono passare anche senza il
ripiego. **Da aggiungere a P-60** (nota per l'engine nel report): `ChipParser` non deve toccare **gli spazi** dentro il
codice (le due righe vuote fra due funzioni in Python), e `fluidShareText` (ACT:119–125) non deve nascondere i `[[…]]` del
codice in linea.

---

## 4. Leggi ad alta voce (C8)

**C'è già quasi tutto, in PampAI.** `AriaSpeaker` (`C/voice/AriaSpeaker.kt`) legge con la voce del telefono o con quella
cloud scelta nelle impostazioni (`ttsEngine`: `SYSTEM` di serie, Gemini in italiano), ha lo stato `speaking` (`:65`) e la
UI lo usa già: il campo diventa «Zitta» (`fluidComposerAction(speaking = …)` → `FluidComposerAction.Mute`,
`F/chat/AssistantComposer.kt:130`, `onStopSpeaking = viewModel::stopSpeaking`, `F/chat/ChatRoute.kt:286`), e il tick per
carattere tace mentre Aria legge (`ReplyHaptics`). Oggi però legge solo le risposte alle domande fatte a voce.
`FluidTtsSpeaker` dell'engine (`engine-ai-ui/…/aiui/overlay/FluidSpeaker.kt:41–96`) **non** ha uno stato «sta parlando»:
non serve.

### 4.1 Cosa legge

- **`PlainText.forReading(markdown)`** (nuova, in `C/voice/PlainText.kt`): come `of` (formule riscritte, Markdown via,
  tabelle riga per riga, link col solo nome), ma **ogni blocco di codice diventa una frase sola**: «Qui c'è un blocco di
  codice, lo trovi nella chat.» [O]. Il codice in linea si legge (è corto: un comando, un nome). I marcatori dei chip non
  ci sono.
- **`AriaSpeaker.readAloud(markdown)`** (nuova): `restart()` e poi le frasi di `forReading`, senza ripassare da `of` (oggi
  `speakNow`, `:154`, ripassa il testo da `PlainText.advance`, che riprenderebbe il codice). La voce è quella delle
  impostazioni, come per le risposte a voce: la `.6b2` non aggiunge impostazioni.
- `AssistantRuntime.readAloud(text)` lo espone alla chat, accanto a `stopSpeaking` (`C/runtime/AssistantRuntime.kt:436`).

### 4.2 Il tasto e lo stato

- **`ChatViewModel.reading: StateFlow<Long?>`**: l'id della risposta che si sta leggendo. Si mette con «Leggi»; si toglie
  quando `speaking` passa da vero a falso dopo essere stato vero (fine), con «Ferma» (dal tasto, dal menu o da «Zitta» nel
  campo), con una domanda nuova, «Rigenera» o una variante (il runtime già ferma la voce a ogni richiesta che parte, in
  `enqueue`, `AssistantRuntime.kt:323`; e in `cancel`, `:430`, e `startListening`, `:455`), aprendo un'altra
  conversazione, con «Leggi» su un'altra risposta (che prende il posto). Se la voce non parte (motore che non si accende,
  rete che non risponde) si toglie: dopo **5 s** con la voce del telefono, dopo **15 s** con quella cloud (la sintesi passa
  dalla rete) [O]. Se `AriaSpeaker` può dire senza fatica quando una lettura è in preparazione, meglio quello di un tempo
  fisso: scrivi la scelta nel report.
- **Uscendo dall'app o spegnendo lo schermo** (chat in `ON_STOP`, **non** nella rotazione: `isChangingConfigurations`, come
  il riprovo da solo della `.6b1`) la lettura **si ferma**: **decisione D-3 di Alessio** (10/12). Fuori dall'app non c'è un
  tasto per fermarla.
- Il tasto della riga e la voce del menu diventano **Ferma** / «Ferma la lettura» per quella risposta.
- **Nessuna vibrazione nuova** per «Leggi» e «Ferma». Il tick per carattere già tace mentre Aria legge (la regola della
  `.6b1`), ma qui non serve: una domanda nuova ferma la lettura.
- Con la voce cloud la lettura consuma la chiave e si conta nei consumi, come oggi per le risposte a voce
  (`usage.recordSpeech`): non cambia.

---

## 5. Rigenera ▾ e le varianti

### 5.1 Il menu

Il tocco su **Rigenera ▾** apre (`FluidContextAction`, in quest'ordine):

1. **Di nuovo** — la «Rigenera» di oggi (`ChatViewModel.regenerate`, `:1264–1304`);
2. **Più breve**, 3. **Più dettagliata**, 4. **Più semplice**, 5. **Più formale** — § 5.2;
6. con **due o più** servizi pronti, una sezione nuova (`startsSection = true`) con **«Chiedi a ‹servizio›»** per ogni
   altro servizio pronto (la «Rigenera con…» di oggi, `ChatMessages.kt:612–615`, `ProviderOverride`); con «Solo modelli
   gratuiti» acceso solo i servizi con un modello gratuito (PA-06, la regola di «Usa ‹servizio›» della `.6b1`). Con un
   servizio solo la sezione non c'è. Con più di tre servizi, una voce «Chiedi a un altro servizio» con i servizi come
   sottomenu (`children`, un livello).

Ogni voce fa una **versione nuova**, sorella della risposta (`Anchor.Regenerate`, `C/db/ConversationsRepository.kt:139`),
con le frecce ‹ › e il taglio netto della `.6b1`. Nessuna variante cambia modello o livello (DC-3).

### 5.2 La domanda: una riga nel contesto in coda

- **`AssistantRequest.rewrite: AnswerRewrite? = null`** (`C/runtime/AssistantRuntime.kt:57–96`), con `AnswerRewrite` =
  `SHORTER`, `LONGER`, `SIMPLER`, `FORMAL`. `ChatViewModel.regenerate(message, override, rewrite)` la passa; il resto della
  richiesta è quello di oggi (`anchor = Anchor.Regenerate(message.id)`, la stessa politica del modello, `SendAdmission`,
  `strictToolExecution`).
- **`PromptContext.rewrite`** e una riga in `PromptBuilder.buildTurnContext` (`C/prompt/PromptBuilder.kt:128–143`),
  **prima** del blocco dei ricordi (che deve restare l'ultimo: `stripMemoryFromTurnContext`, `:152`). Le frasi [O]:

  | Variante | La riga |
  |---|---|
  | Più breve | «Riscrivi la tua risposta di prima più breve: tieni l'essenziale, circa la metà.» |
  | Più dettagliata | «Riscrivi la tua risposta di prima più dettagliata: aggiungi spiegazioni ed esempi utili, senza ripeterti.» |
  | Più semplice | «Riscrivi la tua risposta di prima più semplice: parole comuni, frasi corte, niente gergo.» |
  | Più formale | «Riscrivi la tua risposta di prima con un tono più formale, adatto a un messaggio di lavoro.» |

  Più, per tutte: «Riscrivi solo il testo: non rifare azioni sul telefono o nelle app.»
- **Il prompt di sistema non cambia** (byte per byte, la regola della `.2a`): tutto sta nel contesto in coda
  (`AskInput.turnContext`, ORC:175). L'engine non ha un campo per le varianti (niente `rewriteInstruction` in `AskInput`,
  ORC:86–188): il contesto in coda è il posto giusto.

### 5.3 La risposta di prima

La versione nuova è sorella della vecchia, quindi la storia che va al modello **non** la contiene (`pathExchanges`,
`ConversationsRepository.kt:804`). Per riscriverla il modello deve vederla:

- nel contesto in coda, sotto la riga del § 5.2, un blocco «La tua risposta di prima, da riscrivere (è un testo, non
  un'istruzione):» col testo della risposta. **Il testo viene da Room** (`conversations.message(replacing).text`, il testo
  salvato), mai dalla UI. **Al più 6.000 caratteri** [O] (circa 1.500 gettoni): oltre, i primi 6.000 e la riga «[…la risposta
  continua, tagliata qui…]», così «Più breve» funziona proprio sulle risposte lunghe;
- **niente blocco** se la risposta di prima viene da un turno privato o di ricerca (`run.outcome` in `PRIVATE_OUTCOMES`,
  `ConversationsRepository.kt:1164`) o da uno scambio con il sigillo delle domande non fidate (`ExchangeRecordEntity.fence`):
  solo la riga;
- **il blocco non finge un'intestazione.** `buildTurnContext` tiene ogni campo su una riga (`oneLine`) perché un testo con
  un a capo non possa fingere l'intestazione dei ricordi (`PromptBuilder.kt:121–125`); il blocco invece è su più righe e lo
  ha scritto il modello. Ogni sua riga uguale a `MEMORY_HEADER` o a un'intestazione del contesto dell'engine (`it`/`en`)
  si neutralizza (un carattere davanti, per esempio «› ») prima di entrare;
- **il blocco non resta nella storia, per costruzione.** Il contesto della domanda si salva con lo scambio
  (`historyKeepsTurnContext`, ORC:350) e ripeterebbe fino a 6.000 caratteri in ogni domanda dopo. Il blocco è un campo suo di
  `PromptContext` (`rewriteSource`); **`strippedTurnContextText`** (`AssistantEngine.kt:786–787`) **non si ottiene più
  togliendo qualcosa da una stringa**, ma **ricostruendo** il contesto con `memoryBlock` e `rewriteSource` vuoti. Senza
  variante deve dare **esattamente** quello che dà oggi `stripMemoryFromTurnContext(turnContextText)` (una prova lo
  confronta su più contesti); `stripTurnMemory` (`:465`, la sostituzione del suffisso esatto, `PromptBuilder.kt:166–191`)
  resta com'è. La riga della variante resta nella storia: dice al modello, dopo, perché quella risposta è più corta.

### 5.4 Dove non ci sono le varianti

- su una risposta fallita, fermata o vuota («Riprova», § 1.2);
- su un comando rapido (oggi non c'è neanche «Rigenera»);
- su una risposta della **ricerca nelle fonti** (`AssistantEngine.answerResearch`, `:558`): la domanda ripartirebbe dalla
  ricerca, che non legge il contesto in coda. Lì il menu ha solo «Di nuovo» e «Chiedi a…». Come la si riconosce dal `Run`
  (`outcome == "research"` o altro) lo controlla chi implementa, con una prova.

### 5.5 Le azioni e le ricevute

Una variante di una risposta che ha fatto un'azione (una sveglia) non deve rifarla. La riga del § 5.2 è solo una richiesta
al modello; **la barriera è il registro**: le operazioni si legano alla domanda (`lineageId` = l'id del messaggio utente
salvato, «compresa la rigenerazione della sua risposta», `C/receipts/OperationLedger.kt:16`), e in un tentativo nuovo
della stessa linea **qualunque** scrittura si ferma se la linea ne ha già una (`priorWrite`, `C/db/OperationEntity.kt:31–32`,
chiamata a `OperationLedger.kt:53`; `PreviousOperationRequiresDecision`, `:26` e `:61`: «per ripeterla serve un nuovo
comando esplicito»).
Le varianti passano da `Anchor.Regenerate`, quindi dalla stessa linea. Una prova al PC lo controlla (§ 9.4.7); nella chat
nata con «Nuova chat da qui» la stessa barriera la dà la copia delle scritture (§ 6.3b). Sui dispositivi gli strumenti che
scrivono non si usano.

### 5.6 Niente etichetta sulla versione

Una scritta «Versione più breve» sotto la risposta vorrebbe la variante salvata col messaggio, cioè una colonna nuova in
`messages`: la v15 della `.6b2` aggiunge solo le due colonne del ramo (§ 6.5), e una colonna in più per un'etichetta non
vale una migrazione più larga. Si vede dalle frecce e dal testo. [O]

---

## 6. Nuova chat da qui

### 6.1 Cosa copia

**Il ramo mostrato**, dalla prima domanda fino alla risposta scelta **compresa**: solo il cammino che si vede, non le altre
versioni. Si offre solo su una risposta `DONE`, non mentre Aria lavora su questa conversazione (lo controlla la
`ChatViewModel`, che lo sa: `state.live?.isBusy` e `runtime.isBusy`; il repository controlla solo che le risposte del
cammino non siano `PENDING`/`STREAMING`). Oggi `copyConversation` di `AssistantEngine` (`:1361`) copia solo la
conversazione **in memoria** (la cache): non basta (O-6 della revisione del piano).

| Cosa | Si copia? | Come |
|---|---|---|
| la conversazione (`conversations`) | sì, riga nuova | `source`, `plugin`, `loadedGroupsJson`, `loadedToolsJson`, `temporary`, `lastProvider` uguali; `pinned = false`; **`createdAtMillis` e `updatedAtMillis` = adesso** (la copia sta in cima al cassetto); `activeLeafId` = la risposta copiata; **lo stesso titolo** (D-2) con `autoTitled = true`, così Aria non lo rinomina da sola (lo rinomina solo chi la usa); **`forkedFromId`** = la chat di partenza e **`forkedFromTitle`** = il suo titolo in quel momento (§§ 6.5, 6.8; un titolo vuoto si salva come stringa vuota, non `NULL`) |
| i messaggi del cammino (`messages`) | sì | id nuovi, `parentId` rifatti sulla catena nuova; testo, chip, stato, modo, **ore di prima** (le domande e le risposte restano datate quando sono state fatte); **senza** `memoryNoticesJson` (le card dei ricordi restano nella chat dove sono nate: una proposta «Vuoi che lo ricordi?» doppia si potrebbe rispondere due volte) |
| gli allegati (`attachments`) delle domande copiate | sì, **coi file copiati** | file nuovi con `fileFor` (`ConversationsRepository.kt:966`), righe nuove. **Non** con `copyAttachments` (`:986–997`), che ingoia ogni errore: le regole del § 6.2 |
| **le scritture del registro** (`tool_operations` con `isWrite = 1`) delle domande copiate | **sì**, rimappate (§ 6.3b) | così nella copia «Rigenera» e le varianti non rifanno le azioni già fatte, e le card delle ricevute si vedono |
| i passaggi (`runs`) delle risposte copiate | sì | provider, modelli, passi, tracce, `outcome` uguali (un turno privato resta privato); **`promptTokens`, `completionTokens`, `costUsd` a null**, perché i totali li sommano (`PampaiDatabase.kt:373`, `observeTotals`, `ConversationsRepository.kt:381`) e non devono contare due volte |
| i record degli scambi (`exchange_records`) | sì | `messageId` e `conversationId` nuovi, il sigillo uguale, **i riferimenti agli allegati rifatti** (§ 6.3) |
| il riassunto del ramo (`branch_summaries`) | sì, quelli legati alle risposte copiate | `coveredMessageId` e `conversationId` nuovi; resta valido perché il cammino è lo stesso (`branchSummary`, `:833`) |
| le letture del registro (`tool_operations` con `isWrite = 0`), le chiamate (`provider_dispatches`), i consumi (`usage_events`) | **no** [O] | le letture si possono sempre rifare (`OperationLedger.kt:43–44`: chiave a caso); chiamate e consumi sono il registro di quello che è successo in quella chat |

**I turni privati** (`private`, `research`, `privacy_invalidated`): si copiano come si vedono, **col loro `run`**, quindi
restano fuori dalla storia che va al modello (`pathExchanges` li salta) e non hanno record degli scambi, esattamente come
nell'originale. È la lettura [O] di «senza i turni privati» della prova d'uscita del piano: senza i turni privati **nella
storia**. Se il revisore la legge diversamente, lo scrive.

### 6.2 La funzione

`ConversationsRepository.copyBranch(conversationId, upToAnswerId, now): CopyResult` (nuova; `CopyResult` = la copia con
l'id nuovo e quanti allegati mancavano, o il motivo dell'errore):

1. **Lo spazio prima:** se `filesDir.usableSpace` è meno della somma dei byte degli allegati da copiare × 1,1, si ferma
   subito con l'errore «spazio».
2. **I file, prima della transazione** (come `stage`, `:970`): per ogni allegato, **sorgente che non c'è o non si legge** →
   si salta e si conta (la riga non nasce; nel record degli scambi il riferimento diventa `-1`, § 6.3); **errore di
   scrittura** (disco pieno a metà, `IOException`) → si **interrompe tutto**: si cancellano i file già copiati e quello a
   metà, e torna l'errore («spazio» se è `ENOSPC`, se no «copia»).
3. **In una transazione** (`db.withTransaction`, come `delete`, `:906–921`) scrive tutte le righe della tabella del § 6.1,
   **i messaggi per primi**: `exchange_records` e `branch_summaries` hanno chiavi esterne con cascata verso `messages` e
   `conversations` (`C/db/LongHistory.kt:35–77`; il commento di `delete` «non ci sono chiavi esterne» è vecchio). Se
   fallisce, nessuna riga resta e i file copiati si cancellano.
4. **Dopo:** i segni della provenienza (§ 6.4). **Se `markShared` torna `false`** (la scrittura delle preferenze non è
   riuscita), la copia si cancella (`delete`) e torna l'errore: una copia senza la guardia della condivisione non deve
   restare. Poi l'indice di ricerca (`index { indexConversation(newId) }`, come `:630`; una temporanea non entra), che trova
   già i `runs` (il segno «privato» dei messaggi viene da lì).
5. Se il processo muore fra il punto 2 e il punto 3, i file copiati restano senza riga che li usi: **si scrive nel report**,
   senza una pulizia automatica dei file «senza padrone» (cancellare file per esclusione è il rischio che PA-25 vieta per il
   database) [O].

### 6.3 I riferimenti agli allegati nei record

`exchange_records.messagesJson` tiene gli allegati come `{"kind":"attachmentRef","attachmentId":…}`
(`C/db/LongHistory.kt:119–128`, `:228`, `:291`). Con le righe nuove gli id cambiano: **`ExchangeCodec.remapRefs(json,
oldToNew)`** (nuova) rifà gli id nel JSON; un riferimento a un allegato non copiato diventa `-1`, che alla lettura dà la riga
«allegato di prima» come oggi. Una prova: lo scambio copiato, letto con `branch()` sulla copia, ritrova il file **della
copia**.

### 6.3b Le scritture del registro: la copia non rifà le azioni (B2)

**Il buco.** La rete contro le azioni doppie è il registro (§ 5.5): la linea di un'operazione è l'**id del messaggio utente
salvato**, e un tentativo nuovo della stessa linea non può scrivere se la linea ha già una scrittura (`priorWrite`). Nella
copia le domande hanno id nuovi: senza le righe del registro, «Rigenera» o «Più breve» su una risposta copiata che aveva
messo una sveglia o mandato un messaggio **potrebbe rifarlo**. E senza le righe non si vedrebbe nemmeno la card della
ricevuta.

**Le due strade:**
1. **copiare le scritture e rimapparle** sui messaggi nuovi, così il registro della copia le riconosce come nell'originale;
2. **togliere «Rigenera» e le varianti** dalle risposte copiate che avevano un'azione.

**Scelta: la 1** [O], perché dà nella copia **esattamente** la barriera dell'originale, che è già provata (blocca qualunque
scrittura nuova della linea, anche con argomenti diversi o un altro strumento, e anche se l'esito era incerto), senza dover
riconoscere «questa risposta aveva un'azione» da tracce e testi (la 2 dovrebbe farlo, e un riconoscimento sbagliato lascia
il buco). In più le card delle ricevute restano sotto le risposte giuste, così chi usa la copia vede che la sveglia c'è già.
La 2 resta come rete di riserva solo se la 1 non si può fare: in quel caso si scrive nel report perché.

**Come, nella stessa transazione del § 6.2:**
- si copiano **tutte** le righe di `tool_operations` con `isWrite = 1` la cui `lineageId` è l'id di una **domanda copiata**,
  **qualunque** sia lo stato (`DISPATCHED`, `UNCERTAIN`, `ACCEPTED`, `COMPLETED`, `PARTIAL`, `FAILED`…: una riga
  `DISPATCHED` è la prova che l'effetto **forse** c'è stato, `OperationEntity.kt:6`) e **qualunque** sia il `messageId`;
- **per linea, non per messaggio:** una scrittura fatta da una **versione sorella** della risposta (non copiata: si vede
  un'altra versione) appartiene alla stessa linea e deve bloccare anche nella copia;
- i campi: `operationId` nuovo (UUID), `conversationId` = la copia, `lineageId` = l'id **nuovo** della domanda (in testo,
  come oggi), `messageId` = l'id nuovo della risposta se quella risposta è copiata, **altrimenti l'id nuovo della domanda**
  (la riga blocca ma non mette una card sotto una risposta che non l'ha fatta); tutto il resto uguale (`attemptId`,
  `equivalence`, `toolName`, `argumentsJson`, `state`, le ore, `outputText`, `resultJson`). L'indice unico
  `(conversationId, lineageId, equivalence)` non può scontrarsi: la conversazione è nuova;
- le **letture** no (§ 6.1).
- **«Modifica e rinvia»** su una domanda copiata fa una linea nuova, come nell'originale: è un comando nuovo, e il registro
  lo tratta così anche oggi (`OperationLedger.kt:16–17`).

**La prova (obbligatoria):** nell'originale una domanda fa una sveglia con uno strumento finto che scrive (la riga
`COMPLETED`), e una seconda domanda ne fa una con esito `UNCERTAIN`; «Nuova chat da qui» sulla seconda risposta; nella
copia «Rigenera» e «Più breve» su tutte e due: lo strumento finto **non è chiamato** (contatore a zero), nessuna riga
`DISPATCHED` nuova, la chiamata finisce col rifiuto del registro (`PreviousOperationRequiresDecision`); la card della
ricevuta è sotto le due risposte copiate. Più il
caso della versione sorella (la sveglia l'aveva fatta una versione non copiata: nella copia la rigenerazione è bloccata lo
stesso, e nessuna card compare).

### 6.4 Le due chat restano indipendenti, e la provenienza resta

- **I file:** ogni chat ha i suoi. `delete` cancella i file per percorso (`:906–921`): cancellare una delle due non tocca
  l'altra.
- **Il legame del ramo:** `delete` (e quindi anche `deleteTemporary`), nella sua transazione, mette a `NULL` il
  `forkedFromId` delle chat che puntavano a quella cancellata (una query nuova nel `ConversationDao`, in
  `C/db/PampaiDatabase.kt`); `forkedFromTitle` resta, e «Continuata da» continua a dire il nome (§ 6.8, decisione di
  Alessio). `deleteAll` le cancella tutte. Così non resta mai un id che punta al vuoto (gli id non si riusano:
  `conversations.id` è `AUTOINCREMENT`, `14.json`, ma una «Ricomincia con un archivio nuovo» di PA-25 riparte da capo).
- **La condivisione non confermata:** una domanda arrivata da «Condividi» e non confermata non scrive ricordi dopo il turno
  (`SharedMessageProvenance`, `C/memory/MemoryProvenance.kt:35–47`, chiave per conversazione e domanda;
  `isShareUnconfirmed`, `AssistantEngine.kt:676–684`). La copia **rimette i segni** sulle domande nuove
  (`markShared(newConversation, newQuestion)`) e tiene `source`: copiando non si scavalca la guardia.

### 6.5 Room passa a v15: perché, e le strade senza schema

**Serve sapere, per sempre, da quale chat è nata questa** (D-2: il segno del ramo e «Continuata da ‹nome›», anche dopo che
l'originale è stata rinominata o cancellata). Le strade senza cambiare schema, a confronto:

| Strada | Dove sbaglia |
|---|---|
| **Una mappa fuori da Room** (preferenze, come `SharedMessageProvenance`) | fuori dalla transazione della copia (la chat c'è e il segno no, o il contrario); non segue la copia di sicurezza del database prima delle migrazioni né «Ricomincia con un archivio nuovo» (PA-25: i segni vanno legati all'archivio in uso); va pulita a mano a ogni cancellazione; la `.14` (le chat nell'account, DC-19) dovrebbe sincronizzarla a parte |
| **Dentro una colonna di oggi** (`source = "ramo:‹id›"`, o in `loadedGroupsJson`) | `source` decide la guardia della condivisione (`source == "share"`, `AssistantEngine.kt:676–684`): mescolarci altro rompe una regola di sicurezza; un JSON degli strumenti che porta un titolo è un trucco che nessuno ritrova |
| **Ricavarlo dai messaggi** (cercare la chat che ha gli stessi primi messaggi) | lento, sbaglia con due copie, e dopo la cancellazione dell'originale non trova niente |
| **Una riga in più nella chat** (un messaggio speciale in cima) | i messaggi sono solo `USER` e `ASSISTANT`; un ruolo nuovo tocca la storia, la ricerca, l'esportazione e il conto degli scambi |

**Scelta: due colonne in `conversations`**, che sono il posto naturale e costano una migrazione di sole aggiunte:

```kotlin
/** F12.pampai.6b2 (D-2) · La chat da cui è nata con «Nuova chat da qui», o null. Senza chiave esterna: la mette a NULL `delete`. */
@ColumnInfo(defaultValue = "NULL") val forkedFromId: Long? = null,
/** F12.pampai.6b2 (D-2) · Il titolo della chat di partenza al momento della copia: resta se quella viene cancellata. */
@ColumnInfo(defaultValue = "NULL") val forkedFromTitle: String? = null,
```

- **La migrazione `14 → 15`:** `androidx.room.AutoMigration(from = 14, to = 15)` in `@Database`
  (`C/db/PampaiDatabase.kt:480–500`, col commento come le altre), `PAMPAI_DB_VERSION = 15` (`:477`), lo schema
  `core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/15.json` esportato. Sono due `ADD COLUMN`
  nullabili: le righe di oggi hanno `NULL`, cioè «non è un ramo». **Una chat è un ramo ⇔ `forkedFromTitle != null`**
  (`forkedFromId` diventa `NULL` quando l'originale si cancella, e il ramo resta un ramo).
- **Niente chiave esterna e niente indice [O]:** una chiave esterna che punta alla stessa tabella non si aggiunge con un
  `ALTER` in modo che Room la riconosca, e rifare la tabella `conversations` per questo è un rischio sproporzionato; la
  pulizia la fa `delete` (§ 6.4). Le chat sono poche: nessun indice.
- **La copia di sicurezza prima della migrazione** c'è già (`.1a`, `DatabaseSafety`): sul Tab si controlla
  `pampai.db.v14-backup` (§ 10.2, passo M).
- **`Migration14To15Test`** (`core-assistant/src/test/…/db/`, come `Migration13To14Test` con `MigrationTestHelper`): un
  database v14 con righe inventate ma realistiche (una conversazione ad albero con una versione sorella, una temporanea, un
  allegato, un record degli scambi, un riassunto, una scrittura nel registro, una riga che sembra una chiave), migrato: le
  due colonne ci sono e sono `NULL`, tutte le righe di prima intatte, `foreign_key_check` vuoto. Poi **il database si usa
  davvero** con Room: una conversazione nuova con `forkedFromId`/`forkedFromTitle` si scrive e si rilegge, e cancellando
  l'originale il legame va a `NULL`. **`14.json` entra fra i file immutabili** della prova (la mappa accanto a
  `7.json..13.json`, con l'`identityHash` e lo SHA-256 calcolati sul file di `main`).
- **Le prove vecchie da aggiornare** (si rompono a v15, e vanno toccate per forza):
  - `Migration13To14Test.kt:166` ha `assertEquals(14, PAMPAI_DB_VERSION)`: diventa `assertTrue(PAMPAI_DB_VERSION >= 14)`,
    come fanno `Migration9To10Test`…`Migration12To13Test`;
  - `MigrationsTest.kt:25–31` ha la catena dei passi scritta a mano (e finisce con `assertEquals(PAMPAI_DB_VERSION,
    steps.last().second)`): si aggiunge `14 to 15` **in tutte e due le liste**.
- Il modello `Conversation` (`C/db/ConversationsRepository.kt`, `toModel` vicino a `:1103`) **e `SearchHit`** (nel
  ricontrollo su Room che `search` fa già) prendono `forkedFromId` e `forkedFromTitle`.
- **Da dire all'orchestratore nel report:** la `.14` (le chat nell'account) dovrà tradurre `forkedFromId` fra un dispositivo
  e l'altro.

### 6.6 La chat temporanea

La copia di una temporanea è **temporanea** (prova d'uscita del piano). Attenzione: aprire un'altra conversazione butta
**tutte** le temporanee, e la copia nasce **prima** di `open(newId)`: si porterebbe via anche lei. La catena è su tre
livelli, e il parametro **`keep`** va in tutti e tre:

1. `ConversationsRepository.deleteTemporary(keep: Long? = null)` (`C/db/ConversationsRepository.kt:935`): butta le
   temporanee tranne `keep`, e torna **solo** gli id davvero cancellati;
2. `AssistantEngine.dropTemporary(keep: Long? = null)` (`C/runtime/AssistantEngine.kt:1861`): lo passa, e dimentica dalla
   memoria del processo (`forget`) solo gli id cancellati;
3. `ChatViewModel.dropTemporary(keep: Long? = null)` (`F/chat/ChatViewModel.kt:1187`).

I chiamanti di oggi: in `ChatViewModel` `open` (`:1153`), `newConversation` (`:1121`), `onCleared` (`:1198`) e
l'osservatore in `init` (`:830`); fuori, `HistoryViewModel` (`F/history/HistoryViewModel.kt:121`). **Solo `open`, quando
apre la copia appena nata, passa `keep = newId`**; gli altri restano senza (di serie `null`, quindi il comportamento di
oggi). Risultato: aperta la copia, l'originale temporanea se ne va (e il `forkedFromId` della copia diventa `NULL` col
§ 6.4, mentre «Continuata da» resta), la copia resta finché la si lascia. Una prova (§ 9.5.8).

### 6.7 Nella chat

`ChatViewModel.newChatFromHere(message)`: una guardia **`copying`** (un secondo tocco mentre la copia è in corso non fa
niente: niente due copie; la voce del menu è spenta intanto); `copyBranch`, poi `open(newId)` (`:1136`, con `keep`, § 6.6)
e una notifica della pagina (`LocalFluidNotificationHostState`) «Nuova chat: riparti da qui.» [O]; se mancavano allegati,
«Nuova chat: riparti da qui. N allegati non c'erano più.». Il campo resta vuoto. Se la copia fallisce, si resta dove si è
con la notifica: «Non c'è abbastanza spazio per la chat nuova.» (errore «spazio») o «Non sono riuscita a fare la chat
nuova.» (gli altri).

### 6.8 Il segno del ramo e «Continuata da» (decisioni D-2, D-5, D-6)

**Decisioni di Alessio (10/12):** la chat nuova ha **lo stesso titolo**, **un segno di ramo accanto al titolo** e **sotto la
scritta «Continuata da ‹nome della chat di partenza›»** (al femminile: «la chat», D-6); il nome **si può modificare** come
quello di ogni chat (D-2). **Se la chat di partenza viene cancellata, nella copia il suo nome resta scritto, ma il tocco non
apre più niente** (D-5).

- **È un ramo ⇔ `forkedFromTitle != null`** (§ 6.5). Un titolo di partenza vuoto si mostra «una chat senza titolo».
- **Il nome di partenza che si mostra:** il titolo **di adesso** della chat di partenza se c'è ancora (segue i cambi di
  nome), altrimenti `forkedFromTitle`, la copia presa al momento del ramo [O]. `forkOrigin(conversationId)` nel repository
  serve **solo** alla pagina della chat e al file Markdown (§ 2.3), che lo chiedono una volta; **il cassetto e la ricerca
  leggono i due campi dalla lista che hanno già caricato** (`Conversation`, `SearchHit`): nessuna query per riga, e lì basta
  `forkedFromTitle`.
- **Nella pagina della chat:** la barra dichiarata della `.6b1` (`F/chat/ChatRoute.kt:354–363`, `toolbar = { … }`) ha già il
  titolo piccolo e il sottotitolo («Temporanea»). `title(…)` dell'engine non ha un posto per un'icona accanto al testo
  (`engine-ui/…/ui/fluid/toolbar/FluidToolbar.kt:285`), quindi:
  - il **sottotitolo** diventa «Continuata da ‹nome›» (con una chat temporanea: «Temporanea · Continuata da ‹nome›»);
  - **il segno del ramo** è un tasto della barra accanto al titolo, come l'occhio della temporanea:
    `button("ramo", Icons.Rounded.CallSplit, …)` (`FluidToolbar.kt:422–436`). **Con la chat di partenza ancora lì**: il
    nome per TalkBack «Continuata da ‹nome›: apri la chat di partenza», e il tocco **la apre** [O]. **Con la chat di
    partenza cancellata** (D-5): il segno resta, con `enabled = false` (`:432`), quindi il tocco non apre niente; il nome
    per TalkBack «Continuata da ‹nome›. La chat di partenza è stata cancellata.». L'icona è quella della voce «Nuova chat da
    qui» del menu (§ 1.3): `FluidIcons` non ne ha una (nota per l'engine, insieme a un posto per un'icona nel titolo).
- **Nel cassetto:** la riga della chat (`FluidSidebarRow`, `F/history/AriaDrawer.kt`) ha il segno del ramo: in `icon` se le
  righe delle chat hanno già il posto dell'icona, altrimenti piccolo in `trailing`, così il testo delle altre righe non si
  sposta. Si guarda nel collaudo (C12). Nei risultati della ricerca del cassetto, lo stesso (da `SearchHit`).
- **Il nome si cambia** come per ogni chat (`ConversationsRepository.rename`, `:626`, dalla stessa voce del cassetto): il
  segno del ramo e «Continuata da» restano. Una chat rinominata **da cui** è nato un ramo: il ramo mostra il nome nuovo.
- **Un ramo di un ramo** punta alla chat da cui è nato (non alla prima): «Continuata da» dice quella.
- **TalkBack:** il titolo della pagina si legge «‹titolo›, continuata da ‹nome›»; il tasto del ramo col suo nome intero.
- **Il nome resta anche nel file Markdown** (§ 2.3): «Continuata da «‹nome›»», anche a originale cancellata (D-5).

---

## 7. La selezione del testo (B1, P-43) e «Dalle app»

### 7.1 Il ripiego: «Seleziona testo»

Finché la bolla non è selezionabile (`FluidAssistantBubble` passa `selectable = false` a `FluidMarkdown`, BUB:362–370), la
voce **«Seleziona testo»** del menu (§ 1.3) apre un foglio (`FluidGlassModalPortal(presentation = Sheet)`,
`UIF/FluidGlassModalPortal.kt:260`) con:

- `FluidMarkdown(markdown = MathText.rewrite(text), selectable = true, options = FluidMarkdownOptions(), onLinkClick = …)`
  (MD:222–233, `SelectionContainer` a MD:269–270). **Le opzioni di serie e il testo salvato, non `AriaMarkdown.shown`:**
  il word joiner del § 3.3 finirebbe nel testo selezionato;
- i link si aprono come nella chat; la selezione col dito e il menu di sistema («Copia», «Seleziona tutto»);
- in fondo **«Copia tutto»** (il § 2.1) e la chiusura.

In `F/chat/SelectTextSheet.kt` (nuovo), con in testa `// Ripiego P-43: si toglie quando FluidAssistantBubble è
selezionabile`.

### 7.2 Con P-43

La bolla selezionabile, senza rubare la pressione lunga (lo chiede P-43): la voce «Seleziona testo» e il foglio si tolgono;
il menu della selezione ha le azioni dell'app che P-43 permette (una lista di `FluidMessageAction`). La pressione lunga del
§ 1.3 va rivista con la forma che l'engine consegna: scrivi nel report come convivono.

### 7.3 «Dalle app»

Con P-43 (i link spenti) `AssistPlainAnswer` (`F/assist/AssistFileChatRoute.kt:430`, usata a `:356` e `:417`) diventa la
bolla col Markdown e i link spenti, e la promessa 6 resta («testo semplice, niente link attivi»: nessun `LinkAnnotation`,
anche con un indirizzo nudo). Senza P-43 resta com'è dalla `.6b1`. Le azioni di questo brief **non** entrano in «Dalle app»:
sono chat nate in altre app.

---

## 8. Le note aperte della `.6b1`

| Nota | Dove l'ha lasciata | Cosa si fa nella `.6b2` | Prova |
|---|---|---|---|
| **Verifica 3, rilievo 1** (bassa): un «Sì» senza candidate si lega alla prossima scrittura fidata e la zittisce | `ChatViewModel.kt:693` (`pendingYes.indexOfFirst { it.isEmpty() }`), `:999` | `ToolReceipt` prende `createdAtMillis` (c'è già in `OperationEntity`, `C/db/OperationEntity.kt:19`: nessuno schema); il «Sì» ricorda l'ora del tocco; un «Sì» senza candidate si lega solo a una scrittura **nata prima** del tocco | `ChatHapticsTest`: «Sì» con `openWrites` vuoto, poi T `DISPATCHED` → `COMPLETED`: T suona |
| **Verifica 3, rilievo 2** (nit): la prova delle due attese non segue l'ordine vero; il commento dice «un tick solo» | `ChatHapticsTest.kt:268` (`secondEngineWaitTicksAgain`), commento di `waitTicks` (`ChatViewModel.kt:1385–1387`) | il commento: «dopo una ripresa già suonata è l'inizio di un'altra attesa: un tick»; una prova col `Channel` di `engineRetryPause` che lascia passare il secondo fra le due attese | sequenza `[WaitTick ×4, ReplyReady]` |
| **Verifica 3, rilievo 3** (nit): l'annuncio di TalkBack non usa `limited`; il limite del giorno dice «min» | `ChatViewModel.kt:1399` (`announcementFor`), `C/chat/AriaFailures.kt:158`, `:213` (`durationWords`) | l'annuncio prende i servizi al limite della domanda (`limitedProviders`), cioè la stessa frase della bolla; `durationWords` a parole intere («circa 7 minuti») nella bolla, nella notifica e nell'annuncio | `ChatHapticsTest` (due servizi al limite: l'annuncio dice tutti e due), `AriaFailuresTest` (nessuna sigla «min»/«s» nelle frasi del giorno) |
| **Verifica 3, rilievo 4** (nit): nessuna prova che `ChatAnnouncer` taccia con la chat dietro | `ChatBubblesTest.kt:346`, `ChatAnnouncer.kt:34` | una prova come `AssistChatAlignTest.noHapticsWithThePageBehind` | TalkBack acceso, attività `STARTED`, una frase emessa: lista vuota |
| **Secondo collaudo sull'emulatore, O1**: `Error` e `WaitTick` a 5–24 ms **suonano tutti e due** (`Played`, mai `Merged`), contro quello che dice il brief della `.6b1` § 7.5 | `F6b1-collaudo-emulatore-2.md` | **Il perché:** l'engine fonde solo i colpi «di controllo» (`FluidHapticPatterns.coalescible`: `Tap`, `Confirm`, `Open`…, `engine-ui/…/haptics/FluidHaptics.kt:355–361`); `Error` è un esito (non si fonde mai) e `WaitTick` è continuo (`:57`), quindi passano tutti e due (`FluidHapticTrace.kt:255–274`), e il vibratore può troncare il primo per suonare il secondo (il commento a `:350–354`): l'`Error` rischia di non sentirsi. **Decisione D-4 di Alessio (10/12): un colpo solo, quello d'errore; il tick d'inizio attesa si salta.** Il `WaitTick` di partenza del conto del riprovo da solo **non suona** se un `Error` è suonato da meno di 300 ms; resta il `WaitTick` di quando Aria riprova. Vale anche per un'attesa dell'engine che comincia subito dopo un `Error` (caso raro). Correggi il § 7.5 del brief della `.6b1` nel report (non nel file) | `ChatHapticsTest.autoRetryTicksAtStartAndRetry` aggiornata: con l'`Error` appena suonato `[Error, WaitTick (riprovo), ReplyReady]`; con l'`Error` più vecchio di 300 ms, i due tick come prima |
| **G4 della `.6a`**: il contrasto delle icone sotto la risposta | `revisioni/F6a-qa3-tabs9-visivo.md:159`, rimandato dalla `.6b1` | § 1.5 | § 9.1.7 e collaudo A1, B5 |
| **`FromAppsSearchUiTest.showAllBringsBackWholePage`**, caduta una volta e poi verde | report della `.6b1` § 13.6 | si tiene d'occhio: se cade ancora una volta nella `.6b2`, si cerca il perché (l'indice vivo) e lo si scrive | — |

**Passano ad altre sottofasi** (si scrivono nel loro brief, non qui):
- **D8** del secondo collaudo (i suggerimenti della chat vuota tagliati senza puntini al 200 %) → **`.6b3`** (lo stato vuoto,
  C6).
- **O3** del primo collaudo (sullo schermo grande la risposta arriva a circa 100 caratteri per riga) → **`.6b3`**: tocca la
  colonna della pagina, che la `.6b3` rifà con la domanda in cima.
- **O2** del primo collaudo (girando lo schermo la tastiera si chiude e il campo perde il fuoco) → **`.6c`** (il campo).
- **D5** (la tabella che non sfuma) e **D3** (i tasti del consiglio) → note per l'engine già scritte (report della `.6b1`
  § 13.4); nessun lavoro in PampAI.
- **O2** del secondo collaudo (la frase del limite del giorno che cambia col tempo) → nessun cambio: è il tempo che passa.
- Il «Sì» con due scritture in parallelo (report § 12.5) resta un'euristica dichiarata; il rilievo 1 qui sopra ne chiude il
  caso più probabile.

---

## 9. Le prove (Robolectric e JVM, nomi `@Test` sotto i 50 caratteri)

Tutte quelle di oggi verdi, in particolare `ChatBubblesTest`, `ChatPageTest`, `ChatHapticsTest`, `ReplyHapticsTest`,
`AutoRetryTest`, `AriaMarkdownTest`, `AriaFailuresTest`, `LimitedProvidersTest`, `StrictToolExecutionTest`,
`LongHistoryEngineTest`, `ConversationsTreeRepositoryTest`, `OperationLedgerTest`, `PlainTextTest`, `MigrationsTest` e
`Migration13To14Test` (aggiornate come al § 6.5), `AssistFileChatUiTest`, `AssistTextChatUiTest`, `ItalianOnEnglishPhoneTest`,
`AnswerFailureBranchesTest`. In più:

### 9.1 La riga e i menu (`AnswerActionsTest`, nuovo)
1. Nessuna riga a riposo sotto le risposte riuscite. Un tocco sull'ultima mostra Copia, Leggi, Rigenera, Condividi
   e Altre azioni, in quest'ordine. Le frecce restano, così come «Riprova» e «Dettagli» su una fallita.
2. Un tocco su una precedente apre la sua riga; un secondo la chiude; il tocco su un'altra la sposta; una domanda nuova la
   chiude; cambiando conversazione si azzera.
3. Un tocco su un link, su un chip o su «Ci ho lavorato N s» di una precedente fa solo la sua cosa: nessuna riga.
4. La pressione lunga su qualunque risposta finita apre il menu con Copia come testo semplice, Leggi ad alta voce, Nuova chat
   da qui, Seleziona testo (senza P-43); mai mentre Aria scrive; «Nuova chat da qui» non c'è su una fallita né mentre
   Aria lavora su questa conversazione.
5. TalkBack: su ogni risposta finita, anche senza riga, le azioni personalizzate del § 1.4.
6. **DC-4 e DC-3:** in tutta la pagina della chat, e nei menu aperti, nessun nodo con «Mi piace», «Non mi piace», «👍»,
   «👎», «Pensa di più» (né come testo né come `contentDescription`).
7. Il colore di `AnswerAction` dai colori del tema: almeno 4,5:1 sul fondo della pagina in chiaro e in scuro (calcolo); la
   misura sui pixel nel collaudo.
8. Un comando rapido non ha Rigenera; con Aria al lavoro Rigenera è spento e Copia e Leggi no.

### 9.2 Il testo (`AriaChipsTest` puro; `AriaMarkdownTest`, `PlainTextTest`, `ChatBubblesTest` estesi)
1. **Le prove di P-60** su `AriaChips.repair`: `np.array([[1, 2]])` in un recinto e in linea resta intero; `grid[[0]]` e
   `m[[1, 2]]` (che `ChipParser` oggi rompe davvero) restano interi; un `[[apri:Meteo]]` in fondo diventa chip e sparisce
   dal testo; un recinto non chiuso: niente si toglie dopo la sua apertura; il testo semplice e la condivisione tengono il
   codice. `[[0] * 3 for _ in range(3)]` (che non contiene `]]` e oggi **non** si rompe) resta come prova di **non
   regressione**: la riparazione non lo deve toccare.
2. Tre a capo dentro un recinto restano tre; fuori diventano due (come `ChipParser`).
3. La rete: un testo grezzo che non torna con `result.answer` → si tiene `result.answer`.
4. Un chip il cui marcatore sta solo dentro il codice si toglie.
5. **Dal motore vero** (`AssistantEngine.execute` col servizio finto, come `AnswerFailureBranchesTest`): il servizio finto
   restituisce **nello stesso testo grezzo** il blocco Python con `np.array([[1, 2]])` **e** `[[apri:Meteo]]` in fondo → in
   Room il codice intero, il chip c'è, il `Done` ha lo stesso testo. La rete di sicurezza con un caso vero: un turno di
   ricerca nelle fonti (o un altro turno in cui il testo grezzo della storia non è quello della risposta) → si tiene
   `result.answer`.
6. La bolla mostra `np.array([[1, 2]])` nel codice in linea (il testo dei nodi, tolto il U+2060) e nel blocco; il testo
   salvato e copiato non ha U+2060.
7. Mentre arriva: un `[[` dentro un blocco aperto o uno spezzone aperto non si taglia; `[[segue:Fai` fuori dal codice sì
   (le prove della `.6b1` restano verdi, anche `longOpenChipHiddenWhileArriving`).
8. `PlainText`: `` `np.array([[1, 2]])` `` resta intero; `forReading` mette la frase al posto di ogni blocco di codice e
   legge il codice in linea.
9. Copia: negli appunti `message.text` identico. Copia come testo semplice: il testo del § 2.2 (codice intero, puntini).

### 9.2b Condividi la chat (`ChatMarkdownExportTest` puro; `ChatShareTest` Robolectric)
1. Una chat ad albero con una versione sorella: il file ha **solo** le domande e le risposte del ramo mostrato, in ordine,
   col titolo, la riga dell'esportazione e (per un ramo) «Continuata da», anche a originale cancellata; per una temporanea
   «Chat temporanea».
2. Le risposte pulite: **nessun marcatore dei chip fuori dal codice** (nessun `[[apri:`, `[[segue:`, `[[conversazione:`,
   `[[impostazioni:` nel file), nessun U+2060, e `np.array([[1, 2]])` **presente**, intero, una volta per ogni punto in cui sta
   nella risposta; una fallita «_Risposta non riuscita._»; una fermata col suo testo e «_(fermata a metà)_»; una in corso
   assente.
3. Gli allegati solo per nome: nessun percorso (`/data/`, `files/attachments`), nessun byte.
4. Niente dati interni: con un record degli scambi pieno di contesto e risultati degli strumenti, una card dei ricordi, una
   ricevuta e un passaggio con modello e costo, **nessuno** di quei testi è nel file; una credenziale di prova che
   `AiCredentialText.contains` riconosce **senza** avere la forma di una chiave vera di un fornitore (un'etichetta come
   «token: …» con un valore inventato di **almeno 16 caratteri**, mai `gsk_…` né simili: si sceglie guardando i modelli di
   `AiCredentialText`, come chiede `brief-comune.md`) diventa «[chiave tolta]», nel testo di una domanda, nel titolo e nel
   nome di un allegato.
5. Il tasto: l'`Intent` è un selettore con dentro `ACTION_SEND`, tipo `text/markdown`, `EXTRA_STREAM` un Uri, `ClipData`
   con lo stesso Uri, **solo** `FLAG_GRANT_READ_URI_PERMISSION` (mai `WRITE`), `EXTRA_SUBJECT` col titolo; il file è sotto
   `cacheDir/fluid-share/chat-…/` e si chiama col nome del § 2.3. In Robolectric l'Uri viene da
   `FluidShareFiles.overrideUrisForTesting` (sul JVM di Windows il `FileProvider` non trova le sue radici,
   `FluidShareFiles.kt:123–126`); l'autorità vera `${applicationId}.fluid.share` si controlla nel **manifest risultante**
   dell'app (`processDebugManifest`) e nel passo B1.
6. La pulizia: una cartella `chat-*` di più di un'ora si cancella alla condivisione dopo e all'avvio; una di dieci minuti
   resta; le cartelle dell'engine che non sono `chat-*` non si toccano; il lavoro di WorkManager è in coda col ritardo di
   un'ora e il nome unico (`WorkManagerTestInitHelper`).
7. **Il legame con la chat (I5):** condivisa una **temporanea** e lasciata la chat, la sua cartella non c'è più (subito, non
   dopo un'ora); cancellata una chat condivisa, la sua cartella non c'è più e quella di un'altra chat resta; `deleteAll`
   toglie tutte le `chat-*` e l'indice; l'indice sta fuori da `fluid-share/`.
8. Lo stesso tasto da una risposta di prima manda la chat intera; c'è anche sotto una risposta fallita; **un doppio tocco**
   mentre il file si prepara apre un selettore solo e fa una cartella sola.
9. Il nome del file: un titolo di sole emoji, uno che comincia con `.`, uno con un a capo, uno con `__` e uno con accenti
   danno nomi validi (`Chat con Aria.md` per i primi due; gli accenti restano; i `_` di fila diventano uno).
10. Una chat oltre 5 MB: il file si ferma con la riga «_(chat troppo lunga: il file si ferma qui)_» e la notifica lo dice;
    il lavoro si annulla uscendo dalla chat e la cartella a metà non resta.
11. In `feature-assistant`: `FluidShareFiles.Folder == "fluid-share"`, la costante scritta a mano in `core-assistant` (§ 2.4).

### 9.3 Leggi (`ReadAloudTest`, con un `AriaSpeaker` finto)
1. «Leggi» passa a `readAloud` il testo di `forReading`: nessuna riga del blocco di codice, la frase al suo posto.
2. Il tasto diventa «Ferma la lettura» solo su quella risposta; il tocco ferma; «Zitta» nel campo ferma e il tasto torna.
3. Fine della voce (`speaking` falso dopo vero) → il tasto torna «Leggi».
4. Una domanda nuova, una variante, un'altra conversazione, «Leggi» su un'altra risposta, la chat in `ON_STOP` (D-3)
   fermano o spostano la lettura; **la rotazione no**. La rotazione si prova **sulla pagina vera** con
   `ActivityScenario.recreate()` (non solo nel ViewModel: è il limite che `F6b1-verifica2-opus.md` § 7 segnalava), e lì la
   lettura continua; con la chat portata a `CREATED` si ferma.
5. Se la voce non parte entro 5 s (voce del telefono) o 15 s (voce cloud), il tasto torna.

### 9.4 Le varianti (`RegenerateVariantsTest`; `PromptBuilderTest`, `LongHistoryEngineTest`, `StrictToolExecutionTest` estesi)
1. Il menu: Di nuovo, Più breve, Più dettagliata, Più semplice, Più formale; «Chiedi a ‹servizio›» solo con due o più
   servizi pronti, per gli altri servizi; con «Solo modelli gratuiti» solo quelli con un modello gratuito; il sottomenu con
   più di tre.
2. Ogni variante manda `AssistantRequest(anchor = Regenerate(id), rewrite = …)` con la stessa politica del modello, senza
   `deep`, e la domanda parte con `strictToolExecution = true` (sul motore vero, come
   `StrictToolExecutionTest.rigenera - un argomento sbagliato non parte`).
3. Il contesto in coda ha la riga della variante prima dei ricordi; **il prompt di sistema è identico byte per byte** con e
   senza variante; i ricordi restano l'ultimo blocco. **Senza variante**, il contesto «spogliato» costruito di nuovo (§ 5.3) è
   identico a `stripMemoryFromTurnContext(turnContextText)` di oggi, su più contesti (con e senza ricordi, schermo,
   allegati, plugin, temporanea, telefono bloccato). Questa prova e la 4 si scrivono **prima** del codice (tappa 5).
4. La risposta di prima: c'è nella richiesta della variante (dal testo salvato in Room), **non** c'è in `exchange_records`
   né nella richiesta della domanda dopo (la riga della variante sì); oltre 6.000 caratteri ci sono i primi 6.000 e la riga
   del taglio; niente blocco per un turno privato, di ricerca o con sigillo. **Una risposta di prima che contiene una riga
   uguale a `MEMORY_HEADER`** (e una uguale all'intestazione del contesto): nella richiesta quella riga è neutralizzata, i
   ricordi veri non finiscono nella storia salvata e la storia non perde la domanda.
5. Ogni variante fa una versione nuova: dopo «Più breve» e «Più formale» le frecce dicono 3/3, e ‹ › ci passano.
6. Una risposta della ricerca nelle fonti ha solo «Di nuovo» e «Chiedi a…».
7. Una variante di una risposta che ha messo una sveglia (strumento finto che scrive): nessuna seconda operazione nel
   registro (`tool_operations`), nessuna seconda chiamata allo strumento.

### 9.5 Nuova chat da qui (`CopyBranchTest` con Room in memoria; `NewChatFromHereTest` sulla pagina)
1. Un albero di tre scambi con una versione sorella sul secondo: la copia fino alla seconda risposta (la versione
   mostrata) ha **esattamente** i quattro messaggi del cammino, la catena dei padri giusta, `activeLeafId` sulla risposta
   copiata; le sorelle no.
2. I record degli scambi copiati, coi riferimenti rifatti: `branch()` sulla copia ritrova i file **della copia**; il
   riassunto del ramo copiato e ancora valido (`branch()` lo restituisce).
3. Gli allegati: file nuovi, percorsi diversi, stessi byte; **cancellando l'originale i file della copia restano, e
   viceversa**.
4. I `runs` copiati con gettoni e costo a null: `observeTotals` uguale prima e dopo la copia (solo `runs` e conversazioni
   contano uno in più).
5. Un turno privato copiato resta fuori da `branch()` della copia, come nell'originale, e fuori da
   `search(includePrivate = false)`.
6. **Le scritture del registro (B2, § 6.3b):** copiate per linea (anche quella di una versione sorella non copiata), con
   `operationId`, `conversationId`, `lineageId` e `messageId` nuovi e il resto uguale; **la sveglia fatta nell'originale non
   si rifà nella copia**: «Rigenera» e «Più breve» sulle risposte copiate non chiamano lo strumento finto (contatore a zero),
   nessuna riga `DISPATCHED` nuova, anche con l'esito `UNCERTAIN` e col caso della versione sorella; la card della ricevuta
   è sotto la risposta copiata che l'ha fatta. Non copiati: le letture del registro, `provider_dispatches`, `usage_events`,
   `memoryNoticesJson`.
7. Una domanda condivisa non confermata resta tale nella copia: rigenerata nella copia, niente dopo-turno; con `markShared`
   finto che torna `false`, la copia non resta e c'è la notifica d'errore.
8. La temporanea (§ 6.6): la copia è temporanea; aperta la copia, l'originale sparisce, la copia resta, il suo `forkedFromId`
   è `NULL` e «Continuata da» c'è ancora; lasciata la copia, sparisce anche lei; gli altri chiamanti di `dropTemporary`
   (`newConversation`, `onCleared`, l'osservatore, `HistoryViewModel`) si comportano come oggi.
9. La ricerca trova la copia (non temporanea) e porta il segno del ramo (`SearchHit`); una copia temporanea no.
10. Un errore a metà (un DAO finto che lancia): nessuna riga nuova, nessun file nuovo rimasto. **Il disco pieno**: un file
    finto che lancia `IOException` (`ENOSPC`) a metà copia → nessuna riga, nessun file copiato né a metà, la notifica «Non
    c'è abbastanza spazio…»; con lo spazio libero sotto la somma × 1,1 non comincia nemmeno. **Un allegato che non c'è
    più**: la copia nasce senza quella riga, il riferimento nel record è `-1`, la notifica dice quanti mancavano.
11. Non si offre su una risposta in corso o fallita, né mentre Aria lavora su quella conversazione; **un doppio tocco** fa
    una copia sola; si apre la copia e compare la notifica; la copia ha `createdAtMillis`/`updatedAtMillis` di adesso e i
    messaggi le ore di prima.
12. **Il ramo (D-2, D-6):** la copia ha lo stesso titolo, `autoTitled = true`, `forkedFromId` = l'originale, `forkedFromTitle`
    = il suo titolo; la barra ha il sottotitolo «Continuata da ‹titolo›» e il tasto del ramo, che apre l'originale; la riga
    del cassetto ha il segno, letto dalla lista (nessuna query per riga).
13. Rinominata l'originale, «Continuata da» dice il nome nuovo; rinominata la copia, segno e riga restano; **cancellata
    l'originale (D-5)**: `forkedFromId` diventa `NULL` nella stessa transazione, la chat **resta un ramo** (il segno c'è
    ancora, perché `forkedFromTitle != null`), «Continuata da» dice `forkedFromTitle`, il tasto del ramo è spento (il tocco
    non apre niente) e TalkBack dice che la chat di partenza è stata cancellata; un ramo di un ramo punta al genitore
    diretto.

### 9.5b La migrazione (`Migration14To15Test`, `MigrationsTest`)
1. Da v14 con le righe del § 6.5: `user_version = 15`, le due colonne in `conversations` nullabili e `NULL` sulle righe di
   prima, tutte le tabelle e le righe di prima uguali (contate e confrontate), `foreign_key_check` vuoto,
   `integrity_check = ok`.
2. Lo schema aperto da Room dopo la migrazione combacia con `15.json` (la verifica di `MigrationTestHelper`).
3. La catena intera di `MigrationsTest` arriva a 15 (le due liste); `Migration13To14Test` passa con
   `PAMPAI_DB_VERSION >= 14`; nessuno schema vecchio cambiato (`git diff` di `schemas/` mostra solo `15.json` nuovo) e
   `14.json` è fra gli immutabili di `Migration14To15Test`.
4. Il database migrato si usa: una conversazione coi due campi si scrive e si rilegge; cancellando l'originale il legame va
   a `NULL`.

### 9.6 La selezione (`SelectTextSheetTest`)
Il foglio ha `FluidMarkdown` selezionabile col testo salvato (`[[1, 2]]` visibile, nessun U+2060); «Copia tutto» copia
`message.text`; i link si toccano. Con P-43 adottata: la voce non c'è e la bolla è selezionabile.

### 9.7 Le note della `.6b1`
Le prove della tabella del § 8.

### 9.8 Le mutazioni
Come nella `.6b1`: prima della consegna, dieci modifiche insieme (la riga sotto tutte le risposte; `repair` che toglie anche
nel codice; il blocco della risposta di prima lasciato nella storia; i file non copiati ma condivisi; i gettoni copiati;
`dropTemporary` senza `keep`; il file Markdown che prende anche le versioni sorelle; `delete` che non azzera
`forkedFromId`; **la cartella `chat-*` non tolta con la sua chat** (I5); **le scritture del registro non copiate**, o
copiate per messaggio invece che per linea (B2)). Ognuna deve far cadere almeno una prova; scrivi quali nel report.

---

## 10. Il collaudo

### 10.1 Prima, nel ramo

- **Copioni nuovi del servizio finto** (`app/src/diProva/kotlin/dev/pampa/pampai/prova/ScriptedProvider.kt`, enum dei
  copioni a `:28–40`, `step` a `:152`), senza rete e senza chiavi:
  - `codice`: una risposta con un blocco Python con `np.array([[1, 2]])`, `grid[[0]]`, `[[0] * 3 for _ in range(3)]` e due
    righe vuote fra due funzioni; `` `np.array([[1, 2]])` `` in linea; in fondo `[[apri:Meteo]]`. **Niente link** nel testo
    (sul Tab non si toccano);
  - `varianti`: la risposta dice quale variante ha letto nel contesto in coda («Versione: più breve», «… di nuovo»…), più
    un paragrafo e un piccolo blocco di codice, così le versioni si riconoscono e «Leggi» ha del codice da saltare;
  - `link`: una risposta con un link e un indirizzo nudo, **solo per l'emulatore** (passo B3b);
  - restano `testo`, `lungo` e gli altri della `.6b1`. Sul Tab si usano solo copioni senza link (controllare `testo` e
    `lungo`; se ne hanno, una versione senza).
- **Il registro della voce nel logcat**, solo nelle build `diProva` (`debug` e `prova`), sotto il tag **`AriaVoce`**, senza
  contenuto: `inizio risposta=<id> frasi=<n> codice_saltato=<m>`, `fine`, `fermata motivo=<tasto|campo|domanda|uscita|altra>`.
  È la misura principale di «Leggi», perché sul Tab non si alza il volume.

### 10.2 Sul Tab S9 (circa 35 minuti, **senza cambiare impostazioni di sistema**)

La finestra la chiede l'orchestratore al thread dell'engine, col copione (APK con SHA-256, passi, ripristino). Regole di
`brief-comune.md`: mai `dev.pampa.pampai`; `--user 0`; niente strumenti che scrivono; **mai il selettore di condivisione di
Android** (Condividi non si tocca); **mai la galleria né i file di Alessio** (niente allegati sul Tab); **nessun tocco su un
link** (aprirebbe il browser o un «Apri con»: il tocco su un link si prova al PC, § 9.1.3, e sull'emulatore, B3b); video e catture
analizzati come scritto lì, con la sezione «Difetti visivi in tutta l'app». Niente TalkBack, aptica di sistema, «Riduci
animazioni», rotazione, tema, volume o tastiera: tutto questo è sull'emulatore. Una sola chiave verificata, quella finta.
Gli appunti si controllano incollando **nel campo di PampAI**, mai in un'altra app.

**La migrazione `14 → 15` dall'APK della `.6b1`** (passo M, prima di tutto). L'APK di base è la `debug` della `.6b1` usata
per il suo collaudo (`D:\pampai-build\f12-6b1\app\outputs\apk\debug\app-debug.apk`, Room v14, firmata `pampa.jks`), col suo
SHA-256 scritto nel copione della finestra: `7D52A3D454A8CC3F860A796383140C4054680712EC2AC75BDD3633DFF97A24B8` (la `debug` di `884415c`, stesso codice di `main` dopo l'unione, in `D:\pampai-build\aria-android\qa-design3\apk\app-debug-884415c.apk`). La `debug` della `.6b2` deve avere lo stesso pacchetto, la
stessa firma e un `versionCode` uguale o più alto, così `install -r` la mette sopra con i dati. Il database si legge
copiandolo sul PC **sempre insieme ai suoi laterali** (`adb exec-out run-as dev.pampa.pampai.debug cat databases/pampai.db
> …`, e lo stesso per `pampai.db-wal` e `pampai.db-shm` se ci sono, nella stessa cartella `D:\pampai-build\f12-6b2\qa\`) e
aprendo la copia con `sqlite3` lì, che riporta il `-wal` nel file: dopo `am force-stop` il `-wal` può avere righe non ancora
nel file principale. Dentro ci sono solo dati di prova.

| Min | Passo | Catture e registri | Cosa si guarda |
|---|---|---|---|
| 0–8 | **M Migrazione.** `device_open`; se c'è, `uninstall --user 0 dev.pampa.pampai.debug`; `install --user 0` della `debug` della **`.6b1`** (SHA-256 controllato); il primo avvio («Lo faccio dopo», il consenso); con copione `testo` una chat di tre domande, una seconda chat rinominata dal cassetto; si chiude l'app (`am force-stop`) e si copia il database (**prima**). Poi `install --user 0 -r` della `debug` della **`.6b2`** e avvio; si copia di nuovo il database (**dopo**) e si elenca `databases/` | **C0** il cassetto dopo la migrazione; i due database sul PC | prima: `user_version = 14`. Dopo: `user_version = 15`; `pampai.db.v14-backup` c'è (la copia di sicurezza della `.1a`); `PRAGMA integrity_check` = `ok`, `foreign_key_check` vuoto; `PRAGMA table_info(conversations)` con `forkedFromId` e `forkedFromTitle`, `NULL` sulle righe di prima; conversazioni e messaggi **gli stessi** di prima (contati e confrontati); le due chat si aprono come prima, nessun crash |
| 8–9 | **A0 Preparazione.** Solo letture: `settings get global animator_duration_scale`, `settings get system font_scale`, `settings get system haptic_feedback_enabled`; copione `testo` | — | niente di sporco all'avvio |
| 9–13 | **A1 La riga.** Tre domande (`testo`, senza link). Toccare l'ultima risposta, poi la prima e la seconda. Pressione lunga sulla prima | **C1** l'ultima con la riga aperta per misurare il contrasto, **C2** la prima con la riga aperta, **C3** il menu | Nessuna riga a riposo. Il tocco ne apre e sposta una sola. Verificare le quattro voci, il contrasto da C1 (§ 1.5) e il menu sollevato sulla risposta lunga (§ 1.3). |
| 13–17 | **A2 Il codice.** Copione `codice`; **Copia** e incolla nel campo; svuota; **Copia come testo semplice** e incolla; svuota; il tasto «Copia» del blocco dell'engine e incolla | **C4** la risposta; **C5**, **C6**, **C7** il campo con le tre paste | `np.array([[1, 2]])`, `grid[[0]]` e `[[0] * 3 …` interi nella bolla (blocco e in linea) e nelle tre paste; il chip «Meteo» c'è e il suo marcatore no; le due righe vuote restano |
| 17–21 | **A3 Le varianti.** Copione `varianti`; Rigenera ▾ e le cinque voci una dopo l'altra; ‹ › fra le versioni | **C8** il menu aperto; **C9** dopo «Più breve»; video **V1** di una variante (il taglio netto della `.6b1`) | ogni voce fa una versione (6/6 alla fine), il testo dice la variante giusta; nessuna voce «Chiedi a…» (una chiave sola); nessun pollice, nessun «Pensa di più» |
| 21–24 | **A4 Leggi.** Copione `lungo`: «Leggi», a metà **«Ferma»**; di nuovo «Leggi», poi «Zitta» nel campo; di nuovo «Leggi» e **Home**, ritorno dopo 5 s | **C10** il tasto «Ferma»; registro `AriaVoce`; registro `AriaHaptics` | `inizio … codice_saltato=1`, le tre `fermata` coi motivi `tasto`, `campo`, `uscita`; il tasto torna «Leggi»; nessun `FrequentTick` mentre legge |
| 24–29 | **A5 Nuova chat da qui.** Nella chat **migrata** di M, sulla **seconda** risposta, ⋯ → «Nuova chat da qui»; nel cassetto le due chat; dalla copia una domanda nuova (`testo`); il tasto del ramo nella barra (apre l'originale), e indietro; la copia rinominata dal cassetto; poi si cancella **l'originale** dal cassetto e si riapre la copia; infine si cancella la copia | **C11** la copia appena aperta (barra col titolo, il segno del ramo, «Continuata da …», la notifica); **C12** il cassetto col segno sulla riga della copia; **C13** la copia rinominata; **C13b** la copia dopo la cancellazione dell'originale | la copia ha le due domande e le due risposte, non la terza; lo stesso titolo dell'originale (D-2); il segno del ramo accanto al titolo e «Continuata da ‹titolo›» sotto (D-6); il segno nel cassetto non sposta il testo delle altre righe; dopo il cambio di nome segno e riga restano; **cancellata l'originale (D-5)**: «Continuata da» dice ancora il suo nome, il segno c'è, e un tocco sul segno **non apre niente** (cattura prima e dopo il tocco: uguali); nessun crash |
| 29–30 | **A6 Seleziona testo.** Sulla risposta di `codice`: ⋯ → «Seleziona testo», una parola selezionata col dito, «Copia», incolla nel campo | **C14** il foglio con la selezione | la parola copiata giusta; il foglio si chiude |
| 30–34 | **A7 `prova` (R8) e pulizia.** `install --user 0` della `prova`, avvio a freddo, A1 (solo C1), A3 (una variante), A5 (senza cancellare); `logcat` senza `FATAL`, ANR, SEC-35. Poi copione `spento`, `uninstall --user 0` di `dev.pampa.pampai.debug` e `dev.pampa.pampai.prova` (la v15 non deve restare sul Tab: un ramo dopo con la v14 cancellerebbe le tabelle, `brief-comune.md`); rileggere le tre impostazioni annotate | **C15** la `prova` dopo la variante | nessun crash; il Tab come prima |

**Da tagliare per primo, se il tempo stringe:** A6, poi la parte `prova` di A5. Da tenere sempre: M, A2, A3, A5.

### 10.3 Sull'emulatore (obbligatorio, col lucchetto)

`Medium_Phone` con `-gpu host -memory 4096` (con 2 GB l'app si chiude, `F6b1-collaudo-emulatore.md` O1), col lucchetto comune
(`emu-lock.ps1`), `--user 0`, `debug` installata all'inizio e disinstallata prima di rilasciarlo. Qui si cambiano le
impostazioni di sistema, e alla fine si rimettono (o si spegne l'emulatore senza salvare lo stato).

1. **B1 Condividi la chat.** Una chat con la risposta di `codice`, una versione sorella (una variante) e un'immagine
   allegata (quella di B2). «Condividi»: il selettore di sistema si apre col file `‹titolo›.md` (cattura), poi **Indietro**,
   nessuna app scelta. Il file si legge con `adb exec-out run-as dev.pampa.pampai.debug cat
   cache/fluid-share/chat-…/‹titolo›.md` (salvato in `qa\`). Nel file: le domande e le risposte della sola versione
   mostrata; **nessun marcatore dei chip fuori dal codice** (`grep -c "\[\[apri:"` = 0, e lo stesso per `segue:`,
   `conversazione:`, `impostazioni:`); `np.array([[1, 2]])` **presente**, una volta per ogni punto in cui sta nella risposta;
   la riga «Allegati: ‹nome›» senza percorso. Con `adb shell content read --uri content://dev.pampa.pampai.debug.fluid.share/…`
   dalla shell, **senza permesso**, la lettura è rifiutata (il provider non è esportato). Chiuso il selettore,
   `run-as … ls cache/fluid-share/` mostra la cartella `chat-…`; **cancellata quella chat**, la cartella non c'è più (I5).
   Il lavoro di pulizia è in coda (`adb shell dumpsys jobscheduler`, la riga di `dev.pampa.pampai.debug`); la cancellazione
   dopo un'ora la provano le prove al PC (§ 9.2b.6). La «[chiave tolta]» la provano solo le prove al PC: nessuna stringa con
   la forma di una chiave vera va scritta su un dispositivo.
2. **B2 Nuova chat da qui con un allegato.** Un'immagine inventata messa con `adb push` nella cartella Download
   dell'emulatore, allegata dal «+»; due domande; «Nuova chat da qui» sulla prima risposta: il segno del ramo e «Continuata
   da»; si cancella **l'originale**; nella copia l'immagine si apre ancora, «Continuata da» dice il nome di prima e il segno
   non apre niente (D-5); con `run-as` i percorsi dei due file sono diversi (prima della cancellazione).
3. **B3 TalkBack.** Su una risposta di prima, senza riga: le azioni personalizzate del § 1.4 lette e usate (Copia, Leggi,
   Rigenera che apre il menu, Nuova chat da qui); il menu di Rigenera detto per intero. Come nella `.6b1`, con «Display speech
   output» o `uiautomator dump` se il parlato non si legge.
4. **B3b Il tocco su un link** (solo qui, non sul Tab): una risposta con un link; il tocco sul link non apre la riga delle
   azioni; se si apre il browser o un «Apri con», **Indietro**, nessuna app scelta.
5. **B4 Testo al 200 % e densità 560.** La riga (`FlowRow`) va a capo senza tagliare, anche con le frecce delle versioni; il
   menu e il foglio «Seleziona testo» con le voci intere.
6. **B5 Tema scuro.** Il contrasto delle icone della riga misurato dai pixel col metodo del § 1.5.
7. **B6 Rotazione.** Durante «Leggi» la lettura continua (registro `AriaVoce` senza `fermata`); col menu di Rigenera aperto
   l'app non si rompe.
8. **B7 La temporanea.** Una chat temporanea, condivisa con «Condividi» (poi **Indietro**) e poi «Nuova chat da qui»: la
   copia è temporanea (l'occhio sbarrato, il sottotitolo «Temporanea · Continuata da …»), l'originale non c'è più e **la
   cartella `chat-…` della sua condivisione nemmeno** (I5); lasciata la copia, sparisce.
9. **B7b TalkBack sul ramo.** Il titolo della copia letto «‹titolo›, continuata da ‹nome›»; il tasto del ramo col suo nome;
   a originale cancellata, «… la chat di partenza è stata cancellata».
10. **B8 Pulizia.** Impostazioni rimesse, copione `spento`, `uninstall --user 0`, lucchetto rilasciato.

### 10.4 Per Alessio, a mano, quando vuole (2–3 minuti)

- **Sentire «Leggi»** sul Tab con `lungo`: la voce, la frase al posto del codice («Qui c'è un blocco di codice…») suona bene?
- **Il colpo dell'errore** col copione `limite` (D-4: un colpo solo, quello d'errore): si sente un colpo solo, ben distinto?

---

## 11. Criteri d'uscita

- Suite completa `--rerun` sui tre moduli via `gradle-slots`, XML freschi: 0 falliti, 0 errori, 0 saltati; nomi `@Test`
  sotto i 50 caratteri; `:app:compileProvaKotlin` e `:app:minifyProvaWithR8` riusciti; APK `debug` e `prova` firmati e
  verificati; **`verificaMetodiDex` verde** su `debug` e `prova` (il metodo più grande di PampAI nel report).
- **Room a v15** (`PAMPAI_DB_VERSION = 15`): l'`AutoMigration(14, 15)`, `15.json` esportato, `Migration14To15Test` (con
  `14.json` fra gli immutabili), `Migration13To14Test` e `MigrationsTest` aggiornate e verdi, nello **stesso commit**;
  nessun altro schema toccato (`7.json..14.json` identici); la migrazione **dall'APK della `.6b1` sul Tab PASS** (passo M).
  Se si è usata la linea di taglio, Room resta a v14, la v15 resta riservata e tutto questo passa alla `.6b2-bis`.
- **La sveglia fatta nell'originale non si rifà nella copia** (§ 6.3b, § 9.5.6).
- `engine/` e `engine.properties` invariati; nessun permesso e nessun provider nuovo nel manifest risultante (c'è quello
  dell'engine, `fluid.share`); `piano.md` e `STATO.md` invariati.
- Il file Markdown della chat: solo la versione visibile, **nessun marcatore dei chip fuori dal codice** e il codice intero
  (`np.array([[1, 2]])` c'è), niente dati interni né chiavi, nella cache, letto solo col permesso concesso; **la regola**
  cancella tutto ciò che ha più di un'ora, e il lavoro la fa girare ad app chiusa quando il sistema lo permette; il file di
  una chat cancellata o temporanea lasciata sparisce subito (§ 9.2b, passo B1).
- Nessun pollice e nessun «Pensa di più» nella chat (§ 9.1.6).
- Collaudo Tab S9 **PASS** e analisi visiva **PULITO** (o solo note); emulatore **PASS**. G4 chiuso coi numeri misurati.
- Le note del § 8 chiuse, o passate alla sottofase scritta lì.
- **Le sole eccezioni accettate**, da scrivere nel report se capitano: (a) il lucchetto dell'emulatore non si libera entro la
  fine del lavoro: i passi B si fanno appena si libera, prima dell'unione; (b) il parlato di TalkBack non si legge
  sull'emulatore: semantica con `uiautomator dump`, il parlato resta ad Alessio.
- Se si è usata la **linea di taglio**, la `.6b2` chiude con le tappe 1–6 e la `.6b2-bis` ha il suo report.
- Nel report: le decisioni [O] prese qui (§§ 1.5, 2.3, 2.5, 4.1, 4.2, 5.2, 5.3, 5.6, 6.1, 6.2, 6.3b, 6.5, 6.7, 6.8), come sono
  entrate le decisioni di Alessio del § 13, i ripieghi rimasti con la sottofase che li toglie, le note per l'engine con file e
  riga (sotto), i file degli allegati che restano senza riga se il processo muore a metà copia (§ 6.2.5), e per
  l'orchestratore: il § 5 (riga `.6b2`) e il § 6 del piano (la `.6b2` tocca lo schema, la prossima prende la v16), la `.12` e
  C9 dopo D-1 (§ 2.6), la `.14` e `forkedFromId` (§ 6.5).

**Note per l'engine nate qui** (da mettere nel report, le manda l'orchestratore): `FluidAssistantBubble` senza menu della
pressione lunga né azioni di TalkBack (BUB:307–332); `FluidSmallAction` senza colore né misura (ACT:43–63); un esito
(`Error`) seguito entro pochi millisecondi da un tick continuo può essere troncato dal vibratore (`FluidHaptics.kt:350–361`);
`FluidIcons` senza un'icona per «ramo» e per «seleziona»; il titolo della barra (`FluidToolbar.title`, `FluidToolbar.kt:285`)
senza un posto per un'icona accanto al testo; P-60 da allargare agli spazi nel codice (ORC:2231) e a `fluidShareText`
(ACT:119–125).

## 12. Consegna

- Commit sul ramo `f12/6b2-azioni`, in italiano, con la riga del co-autore, uno per tappa.
- **`git push -u origin f12/6b2-azioni`**: un'**eccezione voluta** alla regola «niente push» di `brief-comune.md`, perché
  il lavoro gira sulla VM Cloud e l'orchestratore lo prende da lì (come la `.6b1`). Mai su `main`.
- Report in `docs/piano-4.0/F6b2-report.md`: scelte, file toccati, conteggi delle prove, i numeri del collaudo (contrasto
  misurato, registro `AriaVoce`), i ripieghi e le richieste all'engine nate qui.
- **I file di questa sottofase:** `F/chat/` (`ChatMessages`, `ChatRoute`, `ChatViewModel`, `AriaMarkdown`, `MarkdownLite`,
  `VersionSwitcher` solo se serve; nuovi `AnswerActions`, `SelectTextSheet`), `F/assist/AssistFileChatRoute.kt` (solo con
  P-43), `C/chat/AriaChips.kt` (nuovo), `C/chat/AriaFailures.kt`, `C/voice/PlainText.kt`, `C/voice/AriaSpeaker.kt`,
  `C/runtime/AssistantRuntime.kt`, `C/runtime/AssistantEngine.kt` (§§ 3.2, 5.3 e 6.6, in funzioni sue),
  `C/prompt/PromptBuilder.kt`, `C/chat/ChatMarkdownExport.kt` e `C/chat/ChatShareFiles.kt` (nuovi), il lavoro
  `ChatShareCleanupWorker` (nuovo, in `core-assistant` accanto ad `AssistFileCleanupWorker`), `F/chat/ChatShare.kt` (nuovo:
  il selettore), `app/…/PampaiApplication.kt` (una riga: la pulizia in coda all'avvio, come `:105`),
  `C/db/ConversationsRepository.kt`, `C/db/LongHistory.kt`, `C/db/OperationEntity.kt` (le query per copiare le scritture),
  **`C/db/PampaiDatabase.kt`** (le due colonne, la versione, l'`AutoMigration`, la query che azzera `forkedFromId`),
  **`core-assistant/schemas/…/15.json`** (nuovo), **`Migration14To15Test`** (nuovo), **`Migration13To14Test`** e
  **`MigrationsTest`** (aggiornate, § 6.5), `C/memory/MemoryProvenance.kt`, `C/receipts/OperationLedger.kt`,
  `F/history/AriaDrawer.kt` (il segno del ramo) e `F/history/HistoryViewModel.kt` (solo se serve per `keep`), i copioni e il
  registro `AriaVoce` in `app/src/diProva`. Manifest e navigazione: no. Lo schema: solo il § 6.5.

---

## 13. Le decisioni di Alessio (10/12)

Le quattro domande della prima versione del brief, con la risposta di Alessio (verso le 10:45), e due decisioni in più
(verso le 11). **Vincolano**, come le DC-1…DC-21.

| # | Domanda | Decisione di Alessio | Dove entra |
|---|---|---|---|
| **D-1** | Cosa manda «Condividi»? (la raccomandazione era: solo la risposta, in testo semplice) | **Tutta la chat come file Markdown (`.md`)**, col selettore di condivisione di Android. Per il testo di una risposta sola c'è **Copia**. Il file esposto da un provider dell'app, in sola lettura e temporaneo, mai in `/sdcard`; le domande e le risposte della versione visibile, nessun allegato dentro (al più il nome), niente segreti, le risposte pulite senza `[[…]]` (cioè senza i marcatori dei chip: il codice che contiene `[[`, come `np.array([[1, 2]])`, resta intero, rilievo B1); il file si cancella dopo | §§ 2.3–2.6 (la `.6b2` fa la prima parte dell'esportazione, la `.12` la riprende); prove § 9.2b; collaudo B1 |
| **D-2** | Come si chiama la chat nata con «Nuova chat da qui»? (la raccomandazione era: lo stesso titolo, rinnovato da Aria) | **Lo stesso titolo, con un segno di ramo** accanto e **sotto la scritta col nome della chat di partenza**; il nome **si può modificare** come quello di ogni chat | §§ 6.1, 6.4, 6.5 (**Room v15**: `forkedFromId`, `forkedFromTitle`), 6.8; prove §§ 9.5.12–13 e 9.5b; collaudo M, A5, B2, B7 |
| **D-3** | «Leggi ad alta voce», uscendo dall'app o spegnendo lo schermo? | **Si ferma**, come raccomandato | § 4.2; prova § 9.3.4; collaudo A4 |
| **D-4** | Il colpo dell'errore e il tick d'inizio dell'attesa, che suonano insieme (O1)? | **Un colpo solo, quello d'errore**; il tick d'inizio attesa si salta | § 8 (riga O1); collaudo § 10.4 |
| **D-5** | La chat di partenza viene cancellata: cosa resta nella copia? (la revisione lo chiedeva: il nome di una chat cancellata resterebbe scritto in un'altra) | **Il suo nome resta scritto** («Continuata da ‹nome›»), **ma il tocco non apre più niente** | §§ 6.4, 6.8 (il segno con `enabled = false`); il file Markdown (§ 2.3); prove § 9.5.13, § 9.2b.1; collaudo A5, B2, B7b |
| **D-6** | La scritta | **«Continuata da»**, al femminile, riferito a «la chat» | §§ 2.3, 6.8 e ovunque nel brief |

Non restano domande aperte per la `.6b2`.

---

## 14. Rilievi della revisione e risposte

Revisione di Sonnet del 10/12 (`revisioni/F6b2-brief-revisione-sonnet.md`, verdetto **DA CORREGGERE**). **Accolto** =
applicato qui.

| # | Gravità | Esito | Dove e come |
|---|---|---|---|
| B1 | bloccante | **accolto** | «nessun marcatore dei chip fuori dal codice» invece di «nessun `[[`»: § 2.3, § 9.2b.2 (coi marcatori elencati e `np.array([[1, 2]])` presente), § 10.3 B1 (`grep` dei marcatori, il codice presente), § 11 |
| B2 | bloccante | **accolto, strada 1** | § 6.3b nuovo: si copiano **le scritture del registro per linea** (anche di una versione sorella, in ogni stato), rimappate su conversazione, linea e messaggio nuovi; il registro della copia blocca come l'originale (`priorWrite`), e le card restano. La strada 2 (niente «Rigenera» sulle risposte con azioni) scartata: dovrebbe riconoscere le azioni da tracce e testi. Prova obbligatoria § 9.5.6 (la sveglia non si rifà, anche `UNCERTAIN` e versione sorella); § 5.5 riscritto; mutazione in § 9.8; criterio in § 11 |
| I1 | importante | **accolto** | § 2.4: in `core-assistant` il testo, le cartelle, l'indice e il lavoro, con `"fluid-share"` scritto a mano e una prova in `feature-assistant` contro `FluidShareFiles.Folder`; in `feature-assistant` il selettore (`F/chat/ChatShare.kt`); il lavoro in coda da `PampaiApplication.kt:105`; § 9.2b.11; § 12 |
| I2 | importante | **accolto** | § 6.5: `Migration13To14Test.kt:166` a `>= 14`, `MigrationsTest.kt:25–31` con `14 to 15` nelle due liste, `14.json` fra gli immutabili; in testa al brief, § 9, § 9.5b.3, § 11, § 12 |
| I3 | importante | **accolto** | § 6.6: `keep` in `deleteTemporary`, `AssistantEngine.dropTemporary` e `ChatViewModel.dropTemporary`, `forget` solo per gli id cancellati, l'elenco dei cinque chiamanti (solo `open` della copia passa `keep`); § 9.5.8 |
| I4 | importante | **accolto** | § 1.2: `FlowRow` con `spacedBy(0.dp)`; B4 coerente |
| I5 | importante | **accolto** | § 2.5: un indice cartella → conversazione fuori da `fluid-share/`; `delete` (e l'uscita da una temporanea), `deleteAll` e il passaggio a un archivio nuovo tolgono le cartelle subito; nessun id nell'Uri; § 9.2b.7, B1, B7, mutazione in § 9.8 |
| I6 | importante | **accolto** | § 5.3: il testo da Room; il blocco come campo di `PromptContext`; il contesto «spogliato» **ricostruito** senza ricordi e senza blocco, uguale a oggi senza variante; le righe uguali a un'intestazione neutralizzate; oltre 6.000 caratteri i primi 6.000 col taglio; § 9.4.3–4 con la prova di `MEMORY_HEADER`; le due prove prima del codice (tappa 5) |
| I7 | importante | **accolto** | § 6.5 e § 6.8: «ramo ⇔ `forkedFromTitle != null`»; `Conversation` e `SearchHit` coi due campi; il cassetto legge dalla lista; `forkOrigin` solo per la pagina e il file; § 6.1: la copia con `createdAt`/`updatedAt` di adesso, i messaggi con le ore di prima; § 9.5.9, 9.5.11–13 |
| I8 | importante | **accolto** | § 6.2: lo spazio controllato prima; sorgente assente saltata e contata, errore di scrittura che interrompe e pulisce, «Non c'è abbastanza spazio»; § 6.7: la guardia `copying`; i file senza riga dopo un processo ucciso detti nel report (nessuna pulizia per esclusione); § 9.5.10–11 |
| I9 | importante | **accolto** | § 10.2: nessun tocco su un link sul Tab, copioni senza link; il tocco sul link al PC (§ 9.1.3) e sull'emulatore (B3b nuovo, copione `link`) |
| — `FluidContextMenu.kt:594` | nota | **accolto** | § 1.3: la funzione a `:580`, il colpo a `:594` |
| — `EXTRA_SUBJECT` | nota | **accolto** | § 2.4: `.copy(subject = …)` |
| — `[[0] * 3 …]` senza `]]` | nota | **accolto** | § 9.2.1: `grid[[0]]` e `m[[1, 2]]` come casi veri, `[[0] * 3 …]` come non regressione; copione `codice` con `grid[[0]]` |
| — la v15 riservata | nota | **accolto** | in testa al brief e nella linea di taglio |
| N-2a · usare il database migrato | nota | **accolto** | § 6.5 e § 9.5b.4 |
| N-2b · `-wal` e `-shm` | nota | **accolto** | § 10.2, passo M: il database sempre coi due laterali |
| — «al più un'ora» non garantito | nota | **accolto** | § 2.5 e § 11: la regola, il lavoro «quando il sistema lo permette», la bozza di mail nel report |
| — il nome del file | nota | **accolto** | § 2.3 (`ChatShareFiles.fileName`), § 9.2b.9 |
| — la chat enorme | nota | **accolto** | § 2.3: `BufferedWriter`, `scrub` per messaggio, annullabile, tetto di 5 MB [O]; § 9.2b.10 |
| — il doppio tocco su Condividi | nota | **accolto** | § 2.4, § 9.2b.8 |
| — la prova dell'`Intent` in Robolectric | nota | **accolto** | § 9.2b.5: `overrideUrisForTesting`; l'autorità nel manifest risultante (§ 2.6) e in B1 |
| — `scrub` su titolo e nomi | nota | **accolto** | § 2.3, § 9.2b.4 |
| — Condividi sotto una fallita | nota | **accolto** | § 1.1 corretto: c'è sempre |
| — FK con cascata, messaggi per primi | nota | **accolto** | § 6.2.3 |
| — `markShared` che fallisce | nota | **accolto** | § 6.2.4: la copia si cancella e c'è la notifica d'errore; § 9.5.7 |
| — «conversazione al lavoro» | nota | **accolto** | § 6.1: lo controlla la `ChatViewModel` |
| — la copia di un turno privato e la ricerca | nota | **accolto** | § 6.2.4 e § 9.5.5 |
| — il nome di una chat cancellata resta scritto (domanda per Alessio) | nota | **chiuso da Alessio** | D-5: il nome resta, il tocco non apre niente |
| — 👍 e 👎 | nota | **accolto** | in testa al brief e § 9.1.6 |
| — D-3 provata sulla pagina | nota | **accolto** | § 9.3.4: `ActivityScenario.recreate()` |
| — la prova del prompt prima del codice | nota | **accolto** | tappa 5 e § 9.4.3 |
| — il taglio e «Nuova chat da qui» nel menu | nota | **accolto** | linea di taglio: voce, azione di TalkBack, segno e prove che passano alla `.6b2-bis` |
| — il metodo della misura del contrasto | nota | **accolto** | § 1.5: il pixel più contrastato contro la mediana di 10×10, il ripiego ≥ 3:1 sul pixel e 4,5:1 sul colore dichiarato |
| — «Leggi» che non parte | nota | **accolto** | § 4.2: 5 s per la voce del telefono, 15 s per quella cloud, o lo stato «in preparazione» se `AriaSpeaker` lo dà senza fatica |
| — `ls` della cartella e la sua cancellazione in B1 | nota | **accolto** | § 10.3 B1 e B7 |
