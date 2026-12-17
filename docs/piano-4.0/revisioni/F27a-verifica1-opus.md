# F12.pampai.27a · Verifica 1 delle tappe 1 e 2 (Opus, revisore indipendente)

Ramo `f12/27a-modifica-foto`, differenza `f901ecc8..75fbbc34`, `engine` fermo a `2f13ea06`. Ho scritto i rilievi prima di
aprire il report e la revisione del brief. Solo servizi finti e locali: nessuna rete, nessuna chiave vera, nessun dispositivo,
nessun commit. Le prove e gli interruttori che ho aggiunto al codice sono stati tolti.

## Verdetto

| Tappa | Esito |
|---|---|
| **1 · Room v18 e ricevute** | **REGGE** |
| **2 · Scelta, invio e conti** | **REGGE**, ma i «da correggere» vanno chiusi prima che la tappa 3 colleghi le app |

**Nessun bloccante.** Non ho trovato un modo per inviare due volte lo stesso lavoro, per perdere un consumo per sempre, per
partire dopo una revoca o un annullamento scritti nella ricevuta, o per perdere dati nella migrazione.

Restano **otto rilievi da correggere**. I più importanti sono C1 (una foto pagata si può perdere per un errore di pulizia), C3
(un conto resta aperto fino al riavvio), C4 («Solo modelli gratuiti» si fida di un prezzo senza età) e C5 (uno zero non provato).

## Rilievi

«Provato» vuol dire riprodotto con una prova eseguita. «Letto» vuol dire seguito nel codice.

### Da correggere

**C1 · Una foto pagata si perde se fallisce la pulizia finale.** Provato.
`RuntimeBudgetCoordinator.kt:303-305`
- **Scenario:** il servizio risponde, saldo e consumo sono scritti, la foto è in memoria. Il `finally` toglie la riga del primo
  piano. Se quella scrittura fallisce, il suo errore prende il posto della foto: l'app riceve `failed` e Alessio riprova pagando
  di nuovo.
- Resta anche la riga in `aria_foreground`, che ferma gli aggiornamenti automatici fino al riavvio.
- **Correzione:** nel `finally` togliere prima l'ID da `active`, poi scrivere su Room senza far uscire l'errore.
- **Ho provato a smentirlo:** è raro, perché il saldo è appena riuscito. Ma costa due righe e protegge una spesa già fatta.

**C2 · Una sola lettura fallita spegne le foto fino alla morte del processo.** Provato.
`RicevuteFoto.kt:60-65,182-200`
- `all()` fallisce una volta, per esempio perché Room è occupata, e `inPari` diventa falso. Le letture dopo riescono, ma nessuno
  richiama `riconcilia`: il passo dell'avvio non si rifà quando i dati sono già pronti. L'app risponde `not_ready` per ore o giorni.
- Il report lo lascia alla tappa 3 con una riga. Va bene chiuderlo lì, ma serve una prova col nome e non un promemoria.
- **Correzione consigliata:** quando `inPari` è falso e i dati sono pronti, `stato()` prova una riconciliazione da sola.

**C3 · Un conto rimasto aperto in questo processo non si chiude fino al riavvio.** Provato.
`RuntimeBudgetCoordinator.kt:116-117`, `RicevuteFoto.kt:123-134`
- `ownsExecution` riconosce tutte le esecuzioni **nate** in questo processo, non quelle **vive**. Se il saldo non si scrive, una
  nuova `riconcilia` nello stesso processo salta proprio quel conto.
- **Con un invio partito:** il consumo manca finché Android non chiude PampAI.
- **Senza nessun invio** (segno e rilascio falliti insieme): il posto del giorno resta occupato. Con tetto 1 le foto e le chat
  restano ferme, e non è partito niente.
- **Correzione:** guardare `active`, reso leggibile senza sospensione. L'ordine attuale è già quello giusto: prima si leggono i
  conti aperti dentro la transazione, poi si chiede se l'esecuzione è viva. Al contrario si chiuderebbe un invio appena nato.

**C4 · «Solo modelli gratuiti» si fida di un prezzo senza guardare quanto è vecchio.** Provato.
`ModelliFoto.kt:170-198`
- Il brief § 5 chiede «dati locali coerenti **e aggiornati**, altrimenti `not_ready`». Il codice non legge mai
  `ai.modelsRefreshedAt`.
- **Scenario:** un modello di OpenRouter a prezzo zero diventa a pagamento con lo stesso ID. La tastiera sveglia PampAI dopo una
  settimana. Il catalogo su disco dice ancora zero, e il rinnovo parte all'avvio ma ci mette qualche secondo. La foto parte come
  gratuita. Con un processo vivo da più di un giorno il rinnovo non riparte, se non si aprono le impostazioni.
- Nella prova, con l'interruttore acceso e un catalogo mai datato, la foto è partita e il servizio ha dichiarato 0,05 USD.
- **Ho provato a smentirlo:** se il rinnovo fallisce l'engine toglie i prezzi, e allora siamo protetti. Resta scoperto solo il
  rinnovo non ancora fatto.
- **Correzione:** gratuito solo se il catalogo ha meno di un giorno, altrimenti `not_ready`. La tappa 3 deve far partire il
  rinnovo, se no un processo lungo resta fermo.

**C5 · Uno zero detto dal servizio si scrive come costo certo anche su un modello a pagamento.** Provato. **Serve una decisione.**
`InvioFoto.kt:107-117`
- Con OpenRouter e una chiave propria del fornitore, `usage.cost` può essere 0 perché l'addebito arriva dal fornitore. Il consumo
  diventa `dichiarato`, 0,0 USD, per un modello dal prezzo ignoto.
- Il brief dice che il costo detto dal servizio vince, quindi il codice lo segue. Ma va contro la regola «un prezzo ignoto non si
  mostra mai come zero».
- **Correzione consigliata:** uno zero dichiarato vale solo se il modello è provato gratuito. Altrimenti si continua con
  `incerto`, `stimato` o `ignoto`. È una condizione in più nella prima riga del `when`.
- Non ho riletto oggi la documentazione di OpenRouter su questo campo.

**C6 · «Lo stesso piano non invia più» non è vero.** Provato.
`InvioFoto.kt:52-53`
- Se la chiamata si ferma **prima** della prenotazione (tetto pieno, annullamento, Room fallita), la stessa chiamata rifatta con
  lo stesso piano parte.
- Gli invii restano al più uno, e il ponte R38 chiude la ricevuta e non richiama. Ma la tappa 3 si fiderà di questa frase.
- **Correzione:** un segno «usato» nel piano, controllato all'inizio di `invia`. In alternativa correggere la frase.

**C7 · Un'attesa può non finire mai, e non c'è modo di toglierla.** Provato.
`RuntimeBudgetCoordinator.kt:390,397-407`
- Con un `Retry-After` assurdo il modello resta fermo per milioni di anni. `cooldown` tiene sempre la scadenza più lontana e
  nessuna schermata la cancella. Un altro modello funziona, ma quello torna solo cancellando i dati di PampAI, **chat comprese**.
- La regola è quella della chat, che ha lo stesso difetto. Qui però è codice nuovo e il numero viene da fuori.
- **Correzione:** al massimo 24 ore in `photoDelay`. Da portare poi anche alla chat.

**C8 · Le prove non si accorgono se spariscono alcune protezioni importanti.** Provato.
Ho tolto 52 protezioni una alla volta. Le prove dell'autore ne vedono 35. Delle 17 sfuggite, alcune sono doppie difese. Queste no:

| Protezione tolta | Cosa succede senza | Prova da aggiungere |
|---|---|---|
| `state='editing'` e `accepted=1` nel segno della partenza (`ModificheFoto.kt:92`) | **La foto parte dopo un annullamento** | ricevuta chiusa fra prenotazione e partenza: zero invii |
| `ownsExecution` (`RuntimeBudgetCoordinator.kt:117`) | La riconciliazione chiude un invio vivo e la foto pagata si perde | riconciliazione mentre il servizio sta lavorando |
| Transazione unica del saldo (`:385`) | Saldo scritto senza consumo, perso per sempre | consumo che non si scrive: il conto resta aperto |
| `inPari` in `veto` (`ModelliFoto.kt:154`; scoperto anche in `stato`, `:112`) | Si invia dopo una lettura fallita | lettura persa fra piano e invio |
| Ricevuta chiusa alla prenotazione (`:367`) | Si prenota un posto per un lavoro chiuso | annullamento prima della prenotazione |
| Costo dichiarato prima di «gratuito» (`InvioFoto.kt:112`) | Un addebito vero diventa 0 | modello gratuito con costo 0,05 |
| 429 dentro una risposta 200 (`InvioFoto.kt:129`) | Il limite non si vede nei consumi | errore 429 nel corpo |

Le ho scritte tutte e sette: passano col codice di adesso e cadono senza la protezione. La prima è la più urgente, perché in quel
momento nient'altro ferma l'invio. I file sono nella mia cartella di lavoro temporanea, indicata nel riepilogo.

### Note

- **N1 · Senza rete risulta un «Addebito da verificare» e si perde un posto del giorno**, con zero invii. Provato. L'engine segna
  la partenza prima di aprire la connessione. Il report lo dice e propone di guardare la rete prima di `editing`: sono d'accordo,
  e lo renderei obbligatorio nella tappa 3, perché è il guasto più comune. All'engine si può chiedere «mai partita» quando il
  nome del servizio non si risolve o la connessione è rifiutata.
- **N2 · Chiave cambiata e rimessa:** su OpenRouter il piano resta valido se nessuno guarda in mezzo. Provato. Il brief voleva
  fermarlo. Accetto lo scostamento: è la stessa chiave e lo stesso prezzo.
- **N3 · Falso «è cambiato il modello».** Provato: col catalogo riscritto identico ogni 3 ms, 23 foto su 60 si fermano con
  `model_changed`. Nessuna spesa. Nella vita vera succede solo se il rinnovo cade in quei millisecondi.
- **N4 · Numeri assurdi scritti com'è.** Provato: token negativi finiscono nei consumi (il registro li scarta), un costo 1e300
  passa, e token enormi danno una stima di 537 USD. Conviene passare a `consumo` gli stessi token ripuliti del registro.
- **N5 · Una modifica gratuita interrotta dalla morte risulta «da verificare»**, mentre a processo vivo lo stesso caso vale 0
  gratuito. Provato. La ricevuta ha già `cost`: basta leggerlo (`RicevuteFoto.kt:142-158`).
- **N6 · Un tetto di token del Profilo messo dopo** una foto senza token ferma le chat per tutta la finestra
  (`UNKNOWN_PRIOR_TOKENS`). Provato. Succede già con una chat fallita o una dettatura, e la pagina consiglia una finestra futura.
- **N7 · Selezione e byte non si confrontano.** Provato: con un modello che usa la selezione da sé, una selezione dichiarata senza
  byte parte lo stesso, e dei byte senza selezione dichiarata partono. La ricomposizione del ponte limita il danno. Basta un
  controllo accanto a `InvioFoto.kt:60`.
- **N8 · Una modifica annullata dopo la prenotazione esce come `consent_required`** (`RuntimeBudgetCoordinator.kt:378`). Provato.
  Non si vede finché la ricevuta è già chiusa.
- **N9 · Lo strumento «consumo» di Aria** (`AriaExtraTools.kt:117-118`) somma i costi ignoti come zero e risponde «0 (piani gratuiti
  o prezzi non noti)». Letto. La tappa 5 del brief non lo elenca: va aggiunto.
- **N10 · Codice che si può togliere.** Letto. `StatoFoto.editor` e `StatoFoto.catalogo` non li legge nessuno. `riga.imageOnly` lo
  corregge già l'engine (`ProviderFactory.kt:387-391`), quindi `editor()` può restituire il solo client. `PHOTOS_UPDATED` non lo
  legge nessuno: o si mostra o diventa un commento.
- **N11 · `released` vince sullo stato** (`RicevuteFoto.kt:79`). Provato: `accepted` con `released` sopra una ricevuta chiusa tace
  invece di lanciare, e `failed` con `released` lascia viva una modifica. Il ponte R38 non manda nessuna delle due.

## Che cosa ho provato a rompere

**Eseguiti: 45 tentativi.** «Regge» vuol dire che gli invarianti sono rimasti veri.

| # | Tentativo | Esito |
|---|---|---|
| 1 | Room fallisce entrando in primo piano | Regge, zero invii |
| 2 | Room fallisce alla prenotazione | Regge, zero invii |
| 3 | Room fallisce al segno della partenza | Regge, zero invii, posto liberato |
| 4 | Room fallisce al saldo | Un invio, conto aperto, consumo solo al riavvio: **C3** |
| 5 | Room fallisce alla riga dei consumi | Uguale al 4, saldo e consumo restano insieme |
| 6 | Room fallisce a scrivere l'attesa dopo un 429 | Uguale al 4, e l'attesa non c'è |
| 7 | Room fallisce uscendo dal primo piano | **C1** |
| 8 | Room fallisce al segno e anche al rilascio | Zero invii, posto occupato fino al riavvio: **C3** |
| 9 | Stessa chiamata rifatta, e rifatta dopo un riavvio, nei sei guasti 1–5 e 7 | Regge, mai due invii |
| 10 | 250 annullamenti in istanti a caso, in tre modi | Regge: ogni invio un consumo, nessun conto aperto |
| 11 | 120 revoche in istanti a caso | Regge: senza segno zero invii, 118 invii e 118 consumi |
| 12 | Tetto 9 con dieci foto e tre chat insieme | Regge: nove invii esatti |
| 13 | Come il 12, con venti riconciliazioni in mezzo | Regge: nove invii, nessun conto aperto |
| 14 | Tre riconciliazioni durante un invio vivo | Regge |
| 15 | Ricevuta chiusa dopo la prenotazione | Regge, ma senza prova: **C8**, N8 |
| 16 | Ricevuta chiusa prima della prenotazione | Regge, ma senza prova: **C8** |
| 17 | Stesso piano dopo un rifiuto del tetto | Parte: **C6** |
| 18 | Stesso piano dopo un annullamento prima della prenotazione | Parte: **C6** |
| 19 | Rete assente | Zero invii e un consumo: N1 |
| 20 | 429 senza attesa | Regge: 30–60 s sul solo modello, la chat resta libera |
| 21 | 429 con attesa zero | Nessuna attesa, come nella chat |
| 22 | 429 con attesa enorme | **C7** |
| 23 | 429 dentro una risposta 200 | Regge, ma senza prova: **C8** |
| 24 | 402 | Regge: costo ignoto, nessun testo |
| 25 | 500 | Regge |
| 26 | Tempo scaduto dopo le testate | Regge: `incerto` |
| 27 | Tempo scaduto senza risposta | Regge: `incerto` |
| 28 | Memoria finita dopo la risposta | Regge: un consumo, l'errore lo prende il ponte |
| 29 | Risposta riuscita senza token | Regge: stima 0,04 |
| 30 | Costo dichiarato `NaN` o negativo | Regge: torna alla stima |
| 31 | Costo 1e300, token negativi, token enormi | N4 |
| 32 | Costo 0 su modello a pagamento, anche col client OpenRouter vero | **C5** |
| 33 | «Solo gratuiti» con catalogo senza data e costo dichiarato | **C4** |
| 34 | Modifica gratuita interrotta, da viva e da morta | N5 |
| 35 | Una lettura persa, poi tre riuscite | **C2** |
| 36 | Lettura persa fra piano e invio | Regge, ma senza prova: **C8** |
| 37 | Mezzanotte fra due invii, orologio indietro di un giorno, fuso spostato di 13 ore, tetto 1 | Regge: mai un posto in più |
| 38 | Attesa di un'ora e orologio indietro di 30 giorni | L'attesa diventa di 30 giorni: **C7** |
| 39 | Chiave cambiata e rimessa | N2 |
| 40 | Catalogo riscritto mentre si invia | N3 |
| 41 | Selezione senza byte, byte senza selezione, formato e istruzione non validi | N7, gli ultimi due si fermano prima della rete |
| 42 | Tetto di token messo dopo una foto fallita | N6 |
| 43 | Ricevute: `released` fuori posto, `done` in revoca, `accepted` sopra una chiusa, testo di piano e scelta | N11, il resto regge |
| 44 | Migrazione da **ogni versione dalla 3 alla 17**, tre righe in **ogni** tabella, due aperture | Regge: nessuna riga diversa, integrità e chiavi esterne a posto, copia della versione di partenza identica |
| 45 | 52 protezioni tolte una alla volta, più 7 combinazioni | **C8** |

**Solo letti: 8 tentativi.**

| # | Tentativo | Esito |
|---|---|---|
| 46 | Stesso identificativo dopo 24 ore, con la ricevuta potata | Regge: nessuno cancella mai `aria_attempts`, quindi il registro rifiuta |
| 47 | Il sistema ripete la richiesta o segue un rinvio | Regge: corpo a lunghezza fissa e rinvii spenti nell'engine |
| 48 | Ordine delle scritture del ponte R38 contro la regola di `put` | Regge in tutti i passi, anche `released` su una modifica viva |
| 49 | Blocco incrociato fra tetto, chiavi, primo piano e Room | Non ho trovato un punto che li prenda nell'ordine contrario |
| 50 | Due processi di PampAI | Nessun manifest ne dichiara un secondo |
| 51 | Foto, istruzioni, chiavi o frasi in registri, ricevute, consumi, eccezioni | Regge: un solo avviso nel registro di Android, col nome dell'errore |
| 52 | Il rifiuto di una foto compare nella chat (`lastStop`) | Regge: nessuna schermata lo legge |
| 53 | Manifest, `17.json`, `engine`, prompt, chat | Invariati nella differenza |

## Punto di interruzione → invii, consumo, posto del giorno

| Punto | Invii | Consumo | Posto del giorno |
|---|---|---|---|
| Prima della prenotazione (annullamento, revoca, tetto, Room) | 0 | Nessuno | Non preso |
| Processo morto dopo la prenotazione | 0 | Nessuno | Torna libero all'avvio |
| Annullamento, revoca o veto dopo la prenotazione | 0 | Nessuno | Torna libero subito |
| Segno della partenza non scritto | 0 | Nessuno | Torna libero subito |
| Segno e rilascio non scritti | 0 | Nessuno | **Occupato fino al riavvio** (C3) |
| Processo morto dopo il segno | 0 o 1 | `incerto`, scritto all'avvio | Occupato |
| Rete assente | 0 | `incerto` (N1) | Occupato |
| Annullamento o tempo scaduto a invio partito | 1 | `incerto` | Occupato |
| Risposta persa o connessione chiusa | 1 | `incerto` | Occupato |
| 401, 402, 429, 5xx, risposta senza foto | 1 | `ignoto`, o dichiarato se c'è | Occupato |
| Saldo, consumo o attesa non scritti | 1 | **Nessuno fino al riavvio**, poi `incerto` (C3) | Occupato |
| Foto arrivata, pulizia finale fallita | 1 | Corretto, ma **la foto è persa** (C1) | Occupato |
| Processo morto dopo il saldo | 1 | Corretto | Occupato |
| Stesso lavoro rifatto dopo un riavvio | Nessuno in più | Nessuno in più | Invariato |

I punti con la morte del processo vengono da `mortePuntoPerPunto` dell'autore, che ho rieseguito, e dai miei riavvii sugli stessi dati.

## Confronto col report

**D'accordo** sugli scostamenti 1, 2, 3, 4, 7, 8 e 9, e sul 5 (N2). Sul numero 1 un avviso per la tappa 3: il ponte R38 consegna il
risultato anche quando il deposito lo segna rilasciato, quindi a fermarlo dev'essere chi revoca.

**Non d'accordo:**
- **«Altro invio: mai», riga «prima di prenotare».** Vale dopo un riavvio. Nello stesso processo il piano riparte (C6).
- **«Mai uno zero non provato».** Lo zero dichiarato passa (C5).
- **«Il consumo nella transazione del saldo fa cadere `saldoNonScrittoNonRiparte`».** Togliendo solo la transazione non cade
  niente: quella prova fa fallire il saldo, non il consumo (C8).
- **`riconcilia` dopo una lettura fallita** riapre le ammissioni, ma non chiude i conti aperti di quel processo (C3).
- **Scostamento 6, le attese della chat:** giusta la regola, manca il tetto (C7).

**Numeri.** Ho rieseguito tutta `:core-assistant` sul codice pulito: 1.707 prove, come nel report. Una è caduta,
`AlertsOfferTest.beforeAndroid13OnlyIfSilenced`, per memoria finita sul PC mentre Robolectric caricava un file. Rilanciata da
sola passa, e non tocca le foto. Il grafo di Hilt di `:app` si compila.

## Cosa non ho verificato

- Telefono, tablet, rete e servizi veri, memoria con foto grandi.
- Lo spegnimento improvviso del telefono con l'ultima scrittura persa.
- Il limite vero di 120 secondi dentro l'engine: il tempo scaduto l'ho simulato.
- Le prove di `:app` e `:feature-assistant`, `lintDebug` e il controllo dei metodi: li prendo dal report.
- Il prezzo di `gemini-3.1-flash-lite-image` e il significato esatto di `cost` in OpenRouter.
- L'ospite vero del ponte con questo deposito: è la tappa 3.
