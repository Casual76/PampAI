# PampAI 4.0 — regole comuni per chi implementa

Ogni agente che lavora su PampAI col piano 4.0 legge questo file per intero, poi il proprio brief. Se il brief dice
qualcosa di diverso, vince il brief. Il piano è `docs/piano-4.0/piano.md`.

**PampAI è l'app, Aria è il chatbot.** Nei testi che la persona legge: «Aria» quando l'assistente risponde, aspetta, si
ferma o riceve la domanda; «PampAI» quando si parla dell'app (installarla, aprirla, le sue pagine). La regola è quella
della skill dell'engine (F9.11).

## Il turno

- **Il tuo turno finito vale come consegna**: nessuna notifica ti risveglia. Non chiudere con lavoro ancora da fare né con
  «aspetto la build».
- Le build si lanciano in primo piano con un timeout fino a 10 minuti; se durano di più, in background, e le aspetti
  prima di proseguire.
- Chiudi solo dopo il report, e dopo aver restituito emulatore o dispositivo se li avevi.

## Dove si lavora

- **Repo** `C:\VibeCoded Projects\PampAI`. Il worktree e il ramo te li dà il brief; li crea l'orchestratore da `main`,
  col sottomodulo `engine/` già sul commit adottato del ramo `t3/liquid-glass-engine`.
- **`engine/` non si tocca mai.** Se l'engine non fa una cosa o ha un difetto, scrivilo nel report con file e riga: le
  richieste all'engine (P-xx) le manda l'orchestratore al thread dell'engine.
- **`local.properties`** contiene la firma `pampa.*`: non stamparlo, non copiarne righe in log, report, test o file
  versionati. In un worktree nuovo copialo dalla cartella principale e **cambia `pampai.buildRoot`** in una cartella
  tua (per esempio `C:/Users/casua/AppData/Local/PampAI-build/<nome-del-worktree>`): due worktree con la stessa cartella
  di build si rovinano a vicenda.
- **Commit** solo sul tuo ramo, in italiano, con la riga di co-autore del tuo modello. Niente push, niente modifiche a
  `main` o ad altri worktree. L'orchestratore integra.
- **Proprietà.** Lavori solo nei file che il brief ti assegna. Se ti serve toccare altro, scrivilo nel report.
- **`docs/piano-4.0/piano.md` e lo stato** li aggiorna l'orchestratore.

## Build e risorse

- **Gradle solo dalla coda `gradle-slots`.** Prima di ogni build chiama `gradle_prepare` (cartella del tuo worktree,
  task, **stima onesta** in minuti) e lancia il comando che ti restituisce; leggi la riga finale «[gradle-slots] FINE …».
  - **Il runner esegue Gradle nella cartella corrente**: lancialo da dentro il tuo worktree. Lanciato dalla cartella
    principale compila `main`, e quel risultato non vale.
  - Se `gradle_prepare` non è fra i tuoi strumenti: `node C:/Users/casua/gradle-mcp/src/runner.ts --nome <nome>
    --stima <minuti> --progetto <worktree> -- --no-daemon --no-watch-fs <task>`.
  - Per un'attesa lunga in coda lancia il runner staccato, con l'uscita in un file di log nel tuo worktree, e aspetta la
    riga «FINE».
  - Il PC è condiviso con altri thread: niente build parallele tue, niente `--max-workers` alti, mai fermare processi
    che non hai lanciato tu, mai toccare `~\.gradle`.
- **Lint su tutti e tre i moduli**: `:app:lintDebug :core-assistant:lintDebug :feature-assistant:lintDebug`, 0 errori. Solo `:app`
  non guarda gli altri due, dove sta quasi tutto il codice: così sfuggiva il controllo `NewApi`, che trova le chiamate che
  su Android vecchi non esistono (`minSdk 29`). Aggiunto il 17/12/2026.
- **Spazio su disco**: prima di creare un worktree o una cartella di build grande guarda `df -h /d /c`.
- **Script di modifica**: scrivili con lo strumento Write, non con gli heredoc di Git Bash, che rovinano apostrofi,
  barre rovesciate e lettere accentate.

## I dati di Alessio e i dispositivi

- **PampAI vera (`dev.pampa.pampai`) tiene la memoria e le chat di Alessio: sui dispositivi non si apre e non si tocca
  mai.** Le prove si fanno col pacchetto di prova `dev.pampa.pampai.debug` («PampAI debug»: la build `debug`, o la
  variante `prova` con R8 quando il brief lo dice), che si disinstalla alla fine.
- **Le prove fra app** (le build di sviluppo di Archive, tastiera, Mail con la PampAI di prova) funzionano solo se la
  PampAI di prova è firmata `pampa.jks`: il worktree deve avere `local.properties` con la firma, se no tutte le domande
  vengono rifiutate senza un motivo chiaro. La firma non si stampa mai.
- Nella PampAI di prova le **letture** dalle app vere di Alessio sono permesse (D7 = B); le **scritture e gli invii**
  verso le app vere mai: nella variante di prova sono spenti nel codice (PA-24) e non si riaccendono per una prova.
- **Chi lavora sui dispositivi** (regole di Alessio del 6/12): un agente che lavora solo su telefono, tablet o emulatore
  senza modificare codice (raccoglie dati, cerca problemi) è **GPT-6.2 Sol xhigh**. Per analizzare i **video (e solo i
  video)** non si lancia un sottoagente Gemini: si chiama direttamente `google/gemini-4-neon` via OpenRouter tramite
  `& "$env:LOCALAPPDATA\AgentSecrets\Invoke-WithAgentSecret.ps1" -Name OPENROUTER_API_KEY` con lo script
  `C:\Users\casua\.t3\worktrees\fluid-engine\t3-8663befb\artifacts\liquid-glass\tools\analyze_video_neon.py`
  (`--video`, `--effort high|xhigh`, `--prompt`/`--prompt-file`, `--out`; mai stampare, loggare o salvare la chiave;
  sopra ~15–20 MB ridurre o tagliare la clip prima). Analizza **tutte** le immagini e i video raccolti cercando
  incoerenze e difetti visivi **in tutta l'app**, e negli esiti scrive la sezione «Difetti visivi in tutta l'app».
- **Telefono e tablet sono condivisi**: mai di tua iniziativa. Li chiede l'orchestratore al thread dell'engine, che dà la
  finestra e controlla il copione (APK con SHA-256, passi, ripristino) prima del via.
- Sui dispositivi: `--user 0` sempre; mai il foglio di condivisione di Android; mai il tasto di accensione; con «Apri
  con» non si sceglie mai un'app; non si toccano le app e i file di Alessio (foto, Archivio, Fluidify, KeyVoice, la
  tastiera, PampAI e lo Store veri, Proton Pass); campi solo di prova, senza riempimento automatico, con una cattura
  prima di ogni tocco; sul telefono l'override di densità 420 non si tocca.
- Nelle prove sul dispositivo gli strumenti che scrivono (calendario, sveglie, messaggi, file, impostazioni) non si usano
  mai, se il brief non lo dice in modo esplicito con il permesso di Alessio.
- **L'emulatore**: solo se il brief lo assegna, sempre con `-gpu host` (con altri motori il vetro 4.0 fa cadere
  l'emulatore). È uno solo per tutto il PC (`Medium_Phone`, `emulator-5554`): prima si prende il lucchetto comune con
  `powershell -NoProfile -File "C:\VibeCoded Projects\Pampa mail\tools\emu-lock.ps1" -Acquire -Name <nome>` e alla fine
  si rilascia con `-Release -Name <nome>`. Per aprire app, toccare e catturare si usano gli strumenti dei dispositivi di
  T3 (`device_open` e il comando `agent-device`); `adb` solo per installare e leggere i registri, sempre con `--user 0`.
  Prima di rilasciarlo disinstalla quello che hai installato.

## Chiavi, segreti e dati

- Le chiavi dei servizi IA non vanno mai in chat, nei file, nei log o nei test. Il banco vero le legge solo
  dall'ambiente del processo, e la cartella dei risultati sta fuori dalle repo.
- Le chiavi vere le inserisce **solo l'orchestratore** (PA-18: richiesta dei segreti ad Alessio, consegna a file); un
  agente non le chiede, non le cerca, non le legge e non le stampa. Le prove di routine usano il servizio finto.
- Le chiavi finte delle prove **non hanno mai la forma di una chiave vera** (niente `gsk_…`, `AIza…`, `sk-or-…`
  verosimili): usa testi come `chiave-di-prova-groq`.
- Niente dati veri (nomi, voti, mail, numeri) nelle fixture: inventati e riconoscibili come inventati.

## Le regole dell'IA da non perdere

- **La validazione stretta degli argomenti va accesa a mano**: `AskInput(strictToolExecution = true)` in ogni domanda
  che passa dall'orchestratore (chat, overlay, domande delle app, sottofondo, ricerca); i comandi rapidi controllano gli
  argomenti allo stesso modo. Senza, PampAI perde in silenzio i controlli degli argomenti e l'esito «incerto» col tempo
  scaduto. Ogni brief che tocca un percorso lo riprova.
- Le altre opzioni dell'orchestratore e del contratto da impostare sono nell'elenco del piano (§ 4.1); un cambio di serie
  dell'engine che PampAI non vuole si spegne in modo esplicito, con una prova.
- **Le domande delle altre app** passano solo dalla strada effimera e dalla tabella degli strumenti del piano (.4a1):
  niente chat temporanee in Room, niente testo in diagnostica, registri, notifiche o consumi; con `history = none` non
  resta niente, nemmeno in errore.

## Il database

- **Un solo ramo aperto alla volta cambia lo schema di Room.** Il numero della versione nuova lo scrive l'orchestratore
  nel brief; schema esportato e prova di migrazione nello stesso commit.
- Sul tablet o sull'emulatore, passando a un ramo con uno schema **più vecchio**, si disinstalla prima la variante di
  prova: una versione più vecchia sopra una più nuova cancella tutte le tabelle.
- Le prove di migrazione usano righe inventate ma realistiche (conversazioni ad albero, allegati, ricordi, una riga che
  sembra una chiave), mai dati veri.

## Report

- **Dove**: il file indicato dal brief, nel tuo ramo, in `docs/piano-4.0/`.
- **Cosa contiene**: commit e contenuto; cosa del brief è coperto e come l'hai provato; test ed esiti, **ogni
  fallimento anche singolo**; scostamenti col motivo; difetti dell'engine trovati (file e riga); richieste
  all'orchestratore; cosa non hai verificato; risorse restituite.
- **Messaggio finale**: lo stesso contenuto, in breve, col nome del ramo e l'ultimo commit.
