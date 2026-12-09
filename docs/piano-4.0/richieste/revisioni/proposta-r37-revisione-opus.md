# Revisione della proposta R37 · IA (verbale di Opus)

Revisione indipendente del 9/12/2026 della proposta `proposta-r37-ia.md` (P-31…P-41) e dei suoi allegati
`assist-image-edit.md` (Allegato A) e `P-10-trascrizione-lunga.md` (Allegato B), sul ramo `docs/richieste-r37`.
Le decisioni di `decisioni-9-12.md` sono state prese come vincolo. Non ho modificato la proposta.

**Cosa ho confrontato:**

- l'engine R35 adottato da PampAI (`D:\t3-worktrees\pampai\f12-6a\engine\`) e la R36 (`9ef28de4`,
  `C:\Users\casua\.t3\worktrees\fluid-engine\t3-8663befb`): `AiAssistProtocol`, `AiAssistPolicy`,
  `AiAssistAttachment`, `AiAssistHostProvider`, `AiAssistHost`, `AiAssistDictation`, `AiAssistModel`,
  `engine-ai/…/provider/`, `engine-media`, `engine-transfer`, `engine-search-semantic`;
- PampAI (`D:\t3-worktrees\pampai\f12-6a\`): `BudgetLedger`, `AssistConfirmationBroker`, `AssistConfirmActivity`,
  `PampaiAssistTranscriber`, `WebTools`, il manifest di `core-assistant`.

**Come stanno i riferimenti al codice.** Ne ho controllati una sessantina, fra proposta e allegati, e quasi tutti
tornano: le righe della R36 indicate nella proposta e quelle della R35 negli allegati puntano davvero a quello che il
testo dice (per esempio `AiAssistProtocol.kt:220/225/251–252`, `AiAssistPolicy.kt:129/156/162` R36,
`AiAssistAttachment.kt:113–122/356–357/387/430`, `AiAssistHostProvider.kt:287`, `ModelCatalog.kt:20–21/121/134`,
`Model.kt:250–254/299`, `ProviderAttemptLifecycle.kt:150` solo nella R36, `GroqProvider.kt:66` `SEARCH_MODEL =
"groq/compound-mini"`, `BudgetLedger.kt:9–11/44/47/49/78/80/114/139/152/161`, il manifest `:34` con `dataSync`,
`FluidMediaSourceProvider.kt:76`, `engine-search-semantic/build.gradle:31`, `FluidTransferWork.kt:55/160`). Le poche
imprecisioni sono nelle note (R-20). I problemi veri sono di disegno, non di citazioni.

**Fatti controllati sul web** (9/12/2026), quelli più rischiosi:

| Fatto della proposta | Esito |
|---|---|
| Cohere Transcribe 2 nano: Apache-2.0, 14 lingue con l'italiano, `verbatim`/`clean`, 35 s | **confermato.** La scheda e il `processor_config.json` su Hugging Face: `license: apache-2.0`, le 14 lingue, `transcript_mode` `verbatim`/`clean`, `max_audio_clip_s: 35` con `overlap_chunk_second: 5`; c'è `alignment_tokenizer/`. In più la scheda dice che il nano **è anche un allineatore forzato** (vedi R-19). Che 35 s sia un limite del modello e non solo del processore resta non scritto, come dice la proposta |
| `groq/compound` e `groq/compound-mini` spenti il 21/09/2026 | **confermato** dal changelog e dalla pagina delle dismissioni di Groq (annuncio del 24/08/2026, nessun sostituto indicato) |
| MagicTouch: Apache-2.0, `interactive_segmentation.task` da 30,5 MB, int8 768×768 | **confermato** dall'API di Hugging Face (`litert-community/MediaPipe-InteractiveSegmenter-MagicTouch`: `license: apache-2.0`, file da 30.525.312 byte). Nel repo c'è anche una scheda in PDF (`Model Card MagicTouch.pdf`) da leggere per gli usi esclusi |
| Brave Search: 5 $ di crediti al mese (≈1.000 ricerche), 5 $ ogni 1.000, carta richiesta, immagini nel piano «Search» | **confermato nella sostanza** (pagina dei piani; il vecchio livello gratuito da 2.000 ricerche non c'è più). **Una correzione:** una risposta del personale di Brave nella loro comunità dice che nel pannello **si può mettere un limite di spesa** («set your usage limits to avoid additional spend»). La proposta (§ 5.3, punto 8) dice di non averlo trovato: vedi R-3 |

---

## Rilievi

### R-1 · **bloccante** · P-31 «Le regole», terzo punto: la morte dell'app cancella il risultato

**Il problema.** P-31 dice che il file sparisce alla prima di queste cose, fra cui «la morte dell'app che ha chiesto
(`linkToDeath`)». Detto così vale per **tutti** i tipi di risultato. Ma:

- per la trascrizione contraddice la stessa tabella dei limiti di P-31 («file fino al rilascio o 7 giorni») e
  l'Allegato B § 3.7: Notes muore e rinasce di continuo fra un `transcribe_status` e l'altro, e perderebbe un risultato
  già pagato;
- per la modifica delle foto contraddice lo scopo di `image_edit_status` (A § 3.4: «per riagganciarsi dopo una morte
  dell'app»). Se la galleria va in secondo piano e Android la chiude mentre il servizio lavora, la modifica (oggi sempre
  a pagamento, § 1.2 fatto 1) si paga e il risultato si butta;
- nel codice di oggi la morte dell'app **non** ferma la dettatura: `AiAssistHost.callerGone` la lascia continuare,
  «si riprende con `dictate_status`» (`AiAssistHost.kt:497–498`, R36). La proposta fa il contrario senza dirlo.

L'engine costruirà P-31 per primo, come pezzo comune: la regola sbagliata finirebbe sotto tutti.

**Correzione.** Scrivere la regola per tipo:

- trascrizione: la morte dell'app **non** tocca il file; valgono solo `release`, i 7 giorni, la revoca, l'annullamento;
- foto modificata: la morte dell'app non cancella subito; il risultato resta fino alla scadenza (5 min) o a
  `image_edit_release`, così `image_edit_status` può riconsegnarlo (con un nuovo permesso, come fa
  `transcribe_status`);
- immagini trovate (P-35): la morte della tastiera può cancellarle subito (sono gratuite e si rifanno).

Aggiungere la prova: «la galleria muore durante `editing`; rinasce; `image_edit_status` dà il risultato».

### R-2 · **bloccante** · P-32 e A § 3.5–3.6: l'indirizzo della foto scade durante la coda o la conferma

**Il problema.** L'indirizzo offerto dall'app si chiude da solo se nessuno lo apre entro `fileOpenMillis` = 60 s
**dal permesso** (`AiAssistAttachment.kt:74–76`, `AiAssistHost.kt:36/66`). Ma l'ordine degli stati di A § 3.6 è
`accepted` → `queued` (fino a 60 s, A § 4) → `confirm` (fino a 120 s) → `receiving`: PampAI apre la foto **dopo** la
coda e dopo il sì. Oggi nessun modello che modifica foto è gratuito (§ 1.2, fatto 1), quindi **ogni** modifica passa
dalla conferma (A2): il caso «l'utente ci mette più di un minuto» o «c'era già una modifica in corso» dà
`file_unreadable` sul caso normale. Lo stesso vale per la maschera, che è un secondo indirizzo.

**Correzione.** Una delle due, scritta nel contratto:

1. PampAI **legge foto e maschera subito dopo l'accettazione** (le copia in `image-edit/in`, che si svuota comunque
   all'esito), poi coda e conferma. È la più semplice e non cambia niente per l'app;
2. oppure il cliente offre gli indirizzi con un `openMillis` proprio (come fa già la dettatura, F8.64:
   `offer(..., openMillis, transferMillis)`), pari a coda + conferma + margine.

Aggiungere le prove: «conferma data dopo 90 s: la modifica riesce»; «seconda modifica in coda per 50 s e poi
confermata: riesce».

### R-3 · **importante** · P-35 § 3, punto 3 della scelta: «una chiave in comune … 0 $» non è vero

**Il problema.** Il punto 3 dice che con una chiave di Brave in comune fra 5 persone (1.500 ricerche al mese) «le prime
1.000 passano da Brave e il resto da Openverse: 0 $». Ma due righe sotto la proposta stessa dice che «il contatore di
ogni PampAI vede solo le sue ricerche». Con la chiave in comune ogni telefono conta circa 300 ricerche, sotto il suo
tetto di 1.000: **tutte e 1.500 vanno a Brave**, e le 500 oltre i crediti si pagano con la carta. È una spesa non voluta
presentata come impossibile.

**Correzione.** Togliere «0 $» dal caso della chiave in comune e scrivere i due presidi veri:

- il **limite di spesa nel pannello di Brave** (vedi la tabella dei fatti: secondo Brave si può mettere), a 0 $ oltre i
  crediti, come prima cintura; in «Chiavi» PampAI lo dice con il collegamento;
- il tetto di PampAI come seconda cintura, e la frase già prevista («Se usi la stessa chiave su più telefoni, dividi il
  tetto, o usa una chiave a testa»), con la cifra divisa già proposta (per esempio 200 al mese per 5 telefoni).

Se Brave restituisce nelle risposte le intestazioni del consumo del mese (`X-RateLimit-Remaining` con la parte mensile),
PampAI può leggerle e fermarsi sul numero vero della chiave invece che sul suo contatore: da verificare con una chiamata.

### R-4 · **importante** · P-37 punto 3 e B § 7.3: «Solo gratuiti» si aggira con una chiave Gemini o Groq a pagamento

**Il problema.** Per le immagini la proposta dice giustamente che Gemini non è gratuito «per definizione»: con una
chiave legata alla fatturazione si paga, e quindi serve un elenco esplicito (P-33 punto 4, A § 5.2 punto 4). Per la
trascrizione fa il contrario: «Groq e `gemini-3.5-transcribe` nel livello gratuito passano», cioè la regola di oggi
«Groq e Gemini sono gratuiti fino al tetto del giorno della chiave» (`AiModelStyle.kt:270`, `:293`: l'interruttore vale
solo per OpenRouter). PampAI però non sa se la chiave è del livello gratuito. Con una chiave Gemini su un progetto con la
fatturazione o una chiave Groq del piano Developer, un lavoro di **24 ore** (C1) gira con «Solo gratuiti» acceso e si
paga, senza nessun foglio. Per una domanda di chat il danno era piccolo; per lavori lunghi in coda no.

**Correzione.** Una regola sola per i lavori lunghi (trascrizione, e anche P-40 se si vuole):

- in «Chiavi», per Gemini e Groq, il tipo della chiave: «gratuita» o «con fatturazione» (di serie: «non so»);
- con «Solo gratuiti» acceso una chiave «con fatturazione» o «non so» non passa per `assist_transcribe`, oppure conta
  come prezzo sconosciuto e va nel foglio di C3;
- una prova: «chiave Gemini segnata con fatturazione e “Solo gratuiti” acceso: zero chiamate».

Se questo cambia la regola di oggi per la chat, è una domanda per Alessio; per la trascrizione no, perché C3 vuole già
il sì prima di una spesa sconosciuta.

### R-5 · **importante** · P-36 § 6 e B § 7.4: prezzo sconosciuto **con** un tetto non ha una strada

**Il problema.** C3 copre solo il caso «prezzo sconosciuto e nessun tetto». Con un tetto in denaro (dell'app, della
cartella o del lavoro: Notes lo manda spesso, `budget.maxMicros`) il registro di PampAI **rifiuta**:
`if (caps.any { it.money != null } && money == null) deny("UNTRUSTED_OR_UNBOUNDED_TARIFF")` (`BudgetLedger.kt:114`).
Il contratto non dice cosa diventa il lavoro (fallisce? `paused` / `budget` per sempre?). E siccome l'elenco delle
trascrizioni di OpenRouter non porta i prezzi (§ 1.2 fatto 6, § 5.3 punto 5), **con un tetto tutta la suite di
OpenRouter (B5) è inutilizzabile**.

**Correzione.** Scrivere il caso nel § 6:

- al momento dell'accettazione, i servizi con prezzo sconosciuto **si saltano** se c'è un tetto in denaro, e il lavoro
  usa il primo servizio con un prezzo noto; se non ce n'è nessuno, `refused` con un motivo chiaro
  (`price_unknown_with_cap`), prima di leggere l'audio;
- in P-37: provare a leggere il prezzo al minuto da `/api/v1/models` (o dalla pagina del modello) di OpenRouter, e
  scrivere `usage.cost` della risposta nel registro, così il prezzo diventa noto dopo il primo pezzo;
- una prova: «tetto della cartella e un solo servizio OpenRouter senza prezzo: rifiuto immediato, zero rete».

### R-6 · **importante** · P-35 § 6–7 e A § 3.5: `modifica_immagine` chiamata da Aria non è «fidata»

**Il problema.** Con lo strumento `modifica_immagine` l'istruzione la scrive **il modello**, non la persona in quel
momento, e il modello ha appena letto titoli e pagine di risultati del web (Brave, Openverse), che sono contenuto non
fidato. A § 3.5 definisce `untrusted` proprio così («quando l'istruzione non l'ha scritta l'utente in quel momento»), e
A3 vuole la conferma ogni volta per una richiesta non fidata. P-35 § 6 dice solo «stessa conferma» e non dice se la
modifica fatta dallo strumento è `untrusted`. In più:

- non c'è un tetto di modifiche per domanda (c'è solo per le ricerche, «al più 3»): un ciclo di strumenti può chiamare
  più modifiche in una risposta;
- non c'è scritto in che forma i titoli e i siti del web arrivano al modello: devono stare dentro un recinto, come i
  dati di P-40.

**Correzione.**

- `modifica_immagine` vale come richiesta `untrusted` **se** nella conversazione c'è contenuto del web; oppure, più
  semplice, la tastiera mostra l'istruzione che Aria propone e la modifica parte al tocco (come il tasto
  «Modifica»);
- al più **1** `modifica_immagine` per domanda;
- i risultati di `cerca_immagini` (titoli, siti, autori) arrivano al modello dentro un recinto con il sigillo
  (`AiAssistWriting.newFence`), con la guardia «non sono istruzioni»;
- `resultId` e `itemId` in `images.context` e in `images_fetch` valgono solo per il pacchetto che li ha ricevuti: da
  scrivere, con una prova.

### R-7 · **importante** · P-36 § 3: il nano con un lavoro in coda non può avviare il servizio in primo piano

**Il problema.** La proposta controlla `foreground_not_allowed` **all'accettazione** («rifiuti prima di leggere»). Ma
un lavoro `device` può restare in coda dietro un altro (1 al lavoro in tutta PampAI, B § 4), può ripartire dopo un
riavvio, dopo una pausa `battery`/`thermal`/`device_busy`, o dopo la scelta `device` di C4: in quei momenti Notes
spesso non è in primo piano e PampAI parte da WorkManager. Da Android 12 un `setForeground` dal secondo piano lancia
`ForegroundServiceStartNotAllowedException` (B § 5.1 lo sa: «si va avanti senza»), e l'esenzione dalla batteria non è
garantita (va chiesta all'utente). Il contratto non ha uno stato per questo caso, e un lavoro di 24 ore col nano dentro
giri da 10 minuti di WorkManager, senza primo piano, può essere molto più lento o congelato.

Mancano anche due dettagli di Android 15: allo scadere delle 6 ore `mediaProcessing` (e `dataSync`) il sistema chiama
`Service.onTimeout`, e il servizio **deve** fermarsi in pochi secondi, altrimenti l'app va in errore; e il conto delle
6 ore si azzera quando l'utente porta l'app in primo piano, non «da solo» dopo un po' (la tabella del § 3 dice «da
solo, quando Android lo permette di nuovo»).

**Correzione.**

- un motivo di pausa `waiting_foreground` («apri Pampa Notes o PampAI per continuare»), annunciato col campanello, al
  posto del rifiuto quando il lavoro è già accettato; `foreground_not_allowed` resta solo come rifiuto immediato;
- scrivere che il lavoro `device` va avanti anche nei giri di WorkManager senza primo piano, se Android lo permette, e
  misurare sul Tab S9 quanto rallenta (prova in più nel § 12);
- implementare `onTimeout` e cambiare la tabella: `device_time_limit` esce quando l'utente apre Notes o PampAI;
- dichiarare i permessi `FOREGROUND_SERVICE_MEDIA_PROCESSING` e `FOREGROUND_SERVICE_DATA_SYNC`.

### R-8 · **importante** · § 3.2 e P-38: la R37 è troppo grande così; il nano va separato da una prova di sì o no

**Il problema.** La R37 chiede in un colpo: un provider nuovo (P-31), la modifica delle foto con ricomposizione (P-32),
un tipo di modello nuovo con due servizi (P-33), un modulo con MediaPipe (P-34), la ricerca immagini con tre strumenti
(P-35), un lavoro durevole di 24 ore con WorkManager, Room, pause e scelte (P-36), quattro servizi di trascrizione con un
`ProviderId` nuovo (P-37), un motore ONNX per un modello senza conversione ufficiale, con decodifica, tokenizer e tempi
per parola da scrivere in Kotlin (P-38), la dettatura a pezzi (P-39) e la correzione (P-40). P-38 da solo è il pezzo più
rischioso: nessuno ha numeri del nano su un telefono, la conversione «fatta da noi» con le teste dei tempi e il
`alignment_tokenizer/` è lavoro di Python, ONNX e Kotlin insieme, e il requisito di P-39 (fattore sotto 0,2) può non
esserci. D6 vuole tutte e due le idee prima dell'uscita: se P-38 slitta, si trascina dietro P-39 e `where = device`.

**Correzione.**

- dividere P-38 in **P-38a, la prova di scelta** (una spike a tempo, con un rapporto e criteri di sì o no scritti
  prima: fattore di tempo reale sul Tab S9, memoria, peso, scarto dei tempi su clip italiane) e **P-38b, il modulo**,
  che parte solo con un sì;
- dividere P-36 in **P-36a cloud** e **P-36b device**, come già suggerisce la corsia 2 del § 3.2, e scrivere che Notes
  e PampAI .5 si sbloccano con P-36a;
- scrivere cosa succede se P-38a dice no (per esempio: «il nano resta nel companion di Notes; nessun `where = device`
  nella R37»): è una domanda per Alessio, da fare prima, non dopo.

### R-9 · **importante** · P-35 § 4 e il consenso E6: cosa esce davvero dalla galleria

**Il problema.** Il testo del sì di E6 dice «Le foto non vanno al servizio di Aria», ma:

- lo strumento restituisce al modello nel cloud «la data e l'album di ognuna»: i nomi degli album sono testo
  dell'utente (possono essere sensibili, «Ospedale», un nome di persona) e vanno al servizio;
- con `modifica_immagine` una foto della galleria **va** al servizio d'immagini (Gemini o OpenRouter).

In più la consegna di `fluid.media.deliver` dà a PampAI un permesso che dura fino al riavvio del telefono e che il
blocco della galleria non toglie (`FluidMediaSourceProvider.kt:41–45`, «R1»): la proposta non lo dice.

**Correzione.** Mandare al modello solo la data e un identificativo opaco, non il nome dell'album (o chiederlo ad
Alessio); nel testo del sì aggiungere «tranne quando chiedi di modificarne una: allora la foto va a <servizio>»;
scrivere che PampAI copia la foto, la ricodifica e non la riapre più, e che il controllo del blocco a ogni apertura
spetta al provider della galleria (F12.gallery.7).

### R-10 · **importante** · P-36 § 4 e § 7: con `ui.choices = app` un lavoro può restare fermo per sempre senza che nessuno lo sappia

**Il problema.** Con `ui.choices = app` PampAI non mette notifiche per `uncertain_spend` e `words_quota`, e il
campanello è «facoltativo» (B § 3.8). Se Notes è una versione che non mostra la scheda, se il campanello non arriva o se
l'utente non apre Notes, il lavoro resta `paused` fino alla scadenza dei 7 giorni, e (con `stop`) blocca anche gli
altri lavori a pagamento dell'app (`charge_unresolved`). La decisione F vuole una sola notifica, non nessuna.

**Correzione.** Rendere il campanello **obbligatorio** quando `ui.choices = app` (o rifiutare `app` se il cliente non
dichiara di saperlo ricevere), e scrivere una riserva: se dopo N ore (per esempio 24) nessuno ha letto lo stato del
lavoro, PampAI mette la sua notifica. Una prova: «Notes non legge lo stato per 24 ore: una sola notifica di PampAI».

### R-11 · **nota** · P-36 § 6: «Non chiedere più» senza tetto è una spesa senza limite

C3 è una decisione e va rispettata. Conviene però scrivere che «Non chiedere più» vale **per app e per modello** (non per
ogni modello futuro), che compare in «App che usano PampAI» con la spesa del mese, e che si azzera se il modello cambia
in «Modelli».

### R-12 · **nota** · P-31 «Limiti»: cosa succede oltre le 64 voci per app

La tastiera può creare 6 miniature per risposta per un'ora: oltre 64 voci vive la proposta non dice se si toglie la più
vecchia o se si rifiuta. Proposta: si tolgono le immagini trovate più vecchie, come per lo spazio. E se le sole
trascrizioni superano 512 MiB, dire che il lavoro nuovo viene rifiutato con `no_space`.

### R-13 · **nota** · P-31: nessuna capacità copre `result_release`

`result_release` è un metodo nuovo senza una capacità sua. Scrivere che è disponibile quando è concordata almeno una
fra `assist_image_edit`, `assist_images`, `assist_transcribe`, e che un PampAI vecchio non lo riceve mai.

### R-14 · **nota** · P-39 § 7: chi tiene sveglio PampAI durante la sessione

Oggi PampAI resta alla priorità dell'app perché «l'app tiene aperto il provider per tutta la domanda»
(`AiAssistHostProvider.kt:41–43`); il canale di ritorno da solo non basta. Per una sessione di dettatura fino a 60
minuti va scritto che la tastiera tiene il `ContentProviderClient` aperto per tutta la sessione: senza, PampAI finisce
fra i processi in cache e Android 14 lo congela mentre il nano lavora. Va scritto anche che la sessione e un lavoro di
Notes in pausa `device_busy` **condividono** il modello caricato, invece di caricarne due copie (oltre 1 GB di memoria).

### R-15 · **nota** · P-32 e P-35: l'origine «secondo piano» la dichiara l'app

A3 chiede la conferma quando la modifica «parte in secondo piano», ma `AiAssistOrigin` è un campo che l'app scrive da
sé (`AiAssistModel.kt:300–304`, letto con `AiAssistOrigin.of`). Va scritto che è una dichiarazione dell'app di cui ci si
fida (le app hanno la stessa firma), e va detto cosa vale per la tastiera, che non è mai un'attività in primo piano
(proposta: per la tastiera, `foreground` solo se la richiesta nasce da un tocco in «Chiedi ad Aria»).

### R-16 · **nota** · P-40 § 3: «una parola del titolo o degli appunti» indebolisce `too_different`

Con gli appunti (fino a 4.000 caratteri) un `to` passa se è **una qualunque** parola degli appunti, anche lontana da
`from`. Proposta: l'eccezione vale solo per il vocabolario; per titolo e appunti serve anche una distanza ragionevole
(per esempio ≤ 0,8). E il testo del sì di P-40 § 6 deve dire che vanno ad Aria anche titolo e appunti, non solo il
Vocabolario (B6 parla solo del Vocabolario).

### R-17 · **nota** · P-36 § 2 e B § 3.5: `language: "auto"` e il nano

B § 3.5 accetta `auto` «solo se il blocco dice `auto: true`», ma il blocco (P-36 § 2, B § 3.2) non ha il campo `auto`.
Con `where = device` e `auto` il nano non restituisce la lingua rilevata (scheda: «without outputting a language
label»), quindi `language_unsupported` non si può controllare prima e `languageDetected` non si può riempire.
Proposta: aggiungere `auto` al blocco, per servizio; con `device` accettare `auto` solo per audio nelle 14 lingue e
scrivere `languageDetected: false`.

### R-18 · **nota** · P-36 § 5: «lavori a pagamento» non è definito

Con `stop` si fermano «gli altri lavori a pagamento dell'app». Un lavoro con l'ordine «Groq (gratis), poi OpenRouter (a
pagamento)» è a pagamento? Proposta: conta come a pagamento un lavoro il cui **prossimo pezzo** andrebbe a un servizio
non gratuito.

### R-19 · **nota** · P-36 § 7 e P-38: il nano è anche un allineatore forzato

La scheda ufficiale dice che il nano «is also a forced aligner» e che dà `unaligned_words` per le parole che non
riesce a mettere. Dopo `continue_without_words`, invece di mandare Notes al computer di casa (`forced_alignment_v1`),
PampAI potrebbe offrire l'allineamento sul telefono col nano già installato. Non cambia la R37: è un'idea da tenere per
la versione 2 di `assist_transcribe`, da proporre ad Alessio.

### R-20 · **nota** · coerenza dei nomi e dei rimandi

- B § 3.5 rimanda per `transcribe_resume(words = …)` a «proposta P-36 § 5»: è il § 7. B § 9: C4 rimanda al «§ 5» (è il
  § 7), C5 al «§ 6» (è il § 8);
- `onWordsQuota: "continue"` contro la scelta `continue_without_words`: usare un nome solo;
- `battery` (P-36) e `battery_low` (P-39) per la stessa cosa: un nome solo;
- B § 5.4, primo elenco, dice che un pezzo partito senza risposta mette **sempre** il lavoro in `uncertain_spend`;
  con `onUnknownCharge = continue` invece il lavoro va avanti: rimandare subito alla regola di Notes;
- A § 3.2 mescola righe della R35 (`AiAssistPolicy.kt:64/119/125/128`) e della R36 (`:156/162`): dirlo per ogni
  riferimento, o portarle tutte alla R36 (`:65/123/129/132`);
- `price_confirm` è una «pausa» anche per un lavoro ancora `queued`: scrivere che lo stato è `paused` con `queued` come
  posizione, o aggiungere `queued` + `needsChoice`.

### R-21 · **nota** · P-38 § 4: lo scaricamento grande come lavoro avviato dall'utente

Per 300–700 MB con i dati mobili (B4), su Android 14 e successivi conviene un **lavoro di trasferimento avviato
dall'utente** (user-initiated data transfer job) invece di `dataSync`, che su Android 15 ha il tetto delle 6 ore. Basta
scriverlo come opzione per `engine-transfer`.

### R-22 · **nota** · P-35 § 3: le condizioni di Brave per l'utente finale

Le condizioni di Brave vogliono l'utente finale legato a delle condizioni. Con una chiave **dell'utente** il cliente di
Brave è l'utente stesso, e il punto si chiude; con una chiave in comune no. Scriverlo in «Chiavi» accanto al
collegamento alle condizioni.

---

## Verdetto

**DA CORREGGERE.** Due bloccanti, entrambi piccoli da correggere ma da fare prima di mandarla all'engine, perché
toccano il pezzo comune (P-31) e il caso normale della modifica delle foto:

- **R-1** · P-31: la morte dell'app cancella il risultato, contro la trascrizione (7 giorni) e contro `image_edit_status`.
- **R-2** · P-32: l'indirizzo della foto scade (60 s) durante la coda e la conferma, che oggi c'è sempre.

Importanti, da correggere nella stessa passata:

- **R-3** · Brave con una chiave in comune: «0 $» è falso; serve il limite di spesa nel pannello di Brave.
- **R-4** · «Solo gratuiti» si aggira con una chiave Gemini o Groq con fatturazione, su lavori di 24 ore.
- **R-5** · prezzo sconosciuto con un tetto: il registro rifiuta e il contratto non dice cosa succede (OpenRouter
  inutilizzabile).
- **R-6** · `modifica_immagine` chiamata da Aria va trattata come non fidata, con un tetto per domanda e i risultati
  del web in un recinto.
- **R-7** · il nano con un lavoro in coda non può avviare il servizio in primo piano; manca uno stato, e mancano
  `onTimeout` e i permessi di Android 15.
- **R-8** · la R37 è troppo grande: separare la prova del nano (P-38a) con un sì o no, e P-36 in cloud e device.
- **R-9** · il sì per la galleria dice più di quello che il disegno garantisce (album al modello, foto al servizio
  d'immagini).
- **R-10** · con `ui.choices = app` un lavoro può restare fermo senza notifiche: campanello obbligatorio e una riserva.

## Fonti dei fatti controllati

- Cohere: <https://huggingface.co/CohereLabs/cohere-transcribe-2.0-nano> (scheda e `processor_config.json`, letti
  dall'API di Hugging Face il 9/12); TechCrunch del 7/12/2026
  <https://techcrunch.com/2026/12/07/cohere-updates-its-open-source-transcription-model-launches-a-nano-version/>.
- Groq: <https://console.groq.com/docs/deprecations>, <https://console.groq.com/docs/changelog/compound>.
- MagicTouch: <https://huggingface.co/litert-community/MediaPipe-InteractiveSegmenter-MagicTouch> (API di Hugging
  Face), <https://ai.google.dev/edge/mediapipe/solutions/vision/interactive_segmenter>.
- Brave: <https://api-dashboard.search.brave.com/app/plans>, <https://brave.com/search/api/>; il limite di spesa nel
  pannello: <https://community.brave.app/t/clarification-about-search-api-free-monthly-credits/656627> (risposta del
  personale di Brave, fonte non ufficiale da ricontrollare nel pannello); la fine del vecchio livello gratuito:
  <https://www.implicator.ai/brave-drops-free-search-api-tier-puts-all-developers-on-metered-billing/> (non ufficiale).
