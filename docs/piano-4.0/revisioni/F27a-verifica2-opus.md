# F12.pampai.27a · Verifica 2 delle tappe 1 e 2 (Opus, critico indipendente)

Ramo `f12/27a-modifica-foto`, differenza `1d1bf89e..9fb61ff9`, `engine` fermo a `2f13ea06`. Ho scritto i rilievi prima di aprire il
report e la verifica 1. Solo servizi finti e locali: nessuna rete, nessuna chiave vera, nessun dispositivo, nessun commit. Le
prove e la correzione di prova che ho aggiunto al codice sono state tolte.

## Verdetto: NON REGGE

**Un bloccante, e si chiude con poche righe.** Se il servizio manda la foto e Room non riesce a scrivere il conto, la foto pagata
si butta. La regola 2 dice che non deve succedere.

Il resto della parte sui soldi tiene. In 26 prove non ho mai ottenuto un secondo invio per lo stesso lavoro, né un invio arrivato
senza il suo consumo, né la chiusura di un invio vivo. Le 14 protezioni tolte si possono togliere: nessuna apre un invio o una
spesa in più.

| Rilievo | Gravità |
|---|---|
| **R1** Foto arrivata e pagata, persa se il conto non si scrive | **bloccante** |
| **R2** Le attese possono ancora durare più di 24 ore, chat comprese | da correggere |
| **R3** Dopo una pulizia fallita gli aggiornamenti automatici restano fermi, e ora nessuno lo vede | da correggere |
| **R4** Con «Solo modelli gratuiti» nessuno viene a sapere che basta rinnovare il catalogo | da correggere |
| **N1–N8** | note |

## Rilievi

«Provato» vuol dire riprodotto con una prova eseguita sul codice pulito. «Letto» vuol dire seguito nel codice.

### R1 · Una foto arrivata e pagata si perde se il conto non si scrive — **bloccante**, provato

`RuntimeBudgetCoordinator.kt:383` e `:402-413`

- **Scenario:** il servizio risponde con la foto. `afterAttempt` scrive saldo, attesa e consumo in una transazione. Se quella
  scrittura fallisce, `account` rilancia, l'engine ne fa un `ProviderObserverFailure` e il risultato si butta. L'app riceve
  `failed` e Alessio rifà la modifica, pagando di nuovo.
- **Perché conta:** è lo stesso danno di C1, un passo prima. C1 ha protetto la pulizia, che viene dopo. Questa scrittura è più
  grossa e tocca più tabelle.
- **Prova:** `t01`, un servizio che risponde 200 e Room che rifiuta la riga dei consumi. Una richiesta arrivata, nessuna foto.
- **Si perde anche il costo detto dal servizio** (`t02`): 0,0123 USD dichiarati diventano «Addebito da verificare».
- **Ho provato a smentirlo:** il brief § 5 dice che un errore di registrazione non autorizza un nuovo invio. Consegnare la foto non
  è un nuovo invio. Il conto resta aperto, `onUnsettled` ferma le foto e la domanda dopo lo chiude come `incerto`: tutto questo
  funziona già.
- **Non nasce in questa differenza**, ma la differenza l'ha davanti. Il report lo mette fra i posti «dove attaccare» e
  `contoApertoSiChiudeDaVivo` lo fissa come risultato giusto.
- **Correzione provata:** quando l'esito è `SUCCESS`, `account` segna `unsettled` e non rilancia. Con questa modifica `t01` passa.
  Nelle suite delle foto e in `SharedCooldownTest` cadono solo le due prove che pretendono il rifiuto, `contoApertoSiChiudeDaVivo` e
  `saldoNonScrittoNonRiparte`, da aggiornare. Per gli altri esiti (annullata, fallita, mai partita) deve continuare a rilanciare.
- **Meglio ancora:** tenere in memoria il saldo non scritto e riprovarlo alla riconciliazione. Salva anche il costo, l'attesa e N1.

### R2 · Le attese possono ancora durare più di 24 ore — **da correggere**, provato

`BudgetLedger.kt:36-39` e `:48-50`, `RuntimeBudgetCoordinator.kt:323`

Il massimo vale solo quando l'attesa **si scrive**. Chi la legge si fida di qualunque data, e `cooldown` tiene sempre la più lontana.
Restano due strade:

- **Orologio sbagliato.** Con l'orologio avanti di un anno arriva un 429 da 120 secondi, poi l'orologio si corregge. Le foto con
  quel modello aspettano 365 giorni (`t03`). Le chat con Gemini sono ancora ferme due giorni dopo (`t04`).
- **Attesa assurda già salvata** da una versione di prima. È il caso che C7 voleva chiudere, e chi ce l'ha già resta fermo
  (`t05`). Un 429 nuovo non la accorcia.

Nessuna schermata la toglie. La regola 4 non prevede eccezioni, quindi per me va chiuso. Non lo chiamo bloccante perché serve un
evento raro e non si spende niente.

- **Correzione:** un'attesa più lontana di 24 ore da adesso non si crede. Il report dice che bisogna cambiare `reserve`. Non per
  forza: basta togliere o accorciare la riga prima della prenotazione, e guardare lo stesso limite in `photoWait`.
- PampAI ha già questa regola per le frasi della chat (`AriaFailures.kt`, `trustedWaitMillis`).

### R3 · La pulizia fallita ferma gli aggiornamenti automatici in silenzio — **da correggere**, provato

`RuntimeBudgetCoordinator.kt:121-123`, `:154`, `:318`, `ResearchScheduler.kt:39` e `:146-148`

- **Scenario:** la riga in `aria_foreground` non si cancella. Da lì `hasForeground()` è sempre vero e ogni prenotazione in
  sottofondo riceve `FOREGROUND_PRIORITY`. L'aggiornamento si rimanda di un minuto, ogni minuto, fino alla morte del processo.
- **Non si ripara da solo:** `abandonedForeground` esclude tutte le righe di questo processo, anche quelle di esecuzioni finite, e
  `recoverAbandonedForeground` gira solo all'avvio. `t06` lo mostra con Room già tornata a posto.
- **Che cosa cambia qui:** la riga restava anche prima, ma allora la chat mostrava un errore. Ora l'errore non esce da nessuna
  parte, nemmeno come riga nel registro di Android. È l'unico errore utile che ho trovato nascosto dalla pulizia nuova.
- **Correzione:** `active` adesso dice il vero, quindi `abandonedForeground` può guardare solo quello. Va chiamata anche prima di
  `hasForeground()` in `execute`. In `foregroundSpeech` e `job` l'ID va tolto da `active` **prima** della scrittura, come nelle chat.

### R4 · «Solo modelli gratuiti»: nessuno sa che basta rinnovare — **da correggere**, provato

`ModelliFoto.kt:223`, prima di `:229-230`

- **Scenario:** interruttore acceso e modello gratuito scelto. Il rinnovo del catalogo trova un limite, l'engine toglie i prezzi e
  mette il catalogo in attesa. Senza prezzi il modello non risulta più gratuito, quindi esce `image_free_only` con `daRinnovare`
  vuoto (`t10`). Lo stesso vale se il catalogo manca (letto).
- L'app dice che il modello scelto non è gratuito, e invece lo è. La tappa 3 guarda `daRinnovare` e non rinnova.
- Il report promette il contrario: «quando il no viene solo dal catalogo (manca, aspetta…), `daRinnovare` dice cosa rinnovare».
- **Nessuna spesa.** `catalogoMancanteOInAttesa` non lo vede perché spegne l'interruttore.
- **Correzione:** tenere pure il codice `image_free_only` (scostamento 4), ma riempire `daRinnovare` quando il catalogo manca o aspetta.

### Note

- **N1 · Un consumo per una foto mai partita.** Provato (`t07`). Il segno è scritto, il trasporto dice «non partita» e Room non
  scrive il saldo. La riconciliazione vede il segno e scrive «Addebito da verificare», con un posto del giorno occupato. Servono due
  guasti insieme. PampAI la risposta giusta l'aveva, ma la butta: si chiude col saldo tenuto in memoria di R1.
- **N2 · Uno zero si legge dalla ricevuta senza guardare di che modello parla.** Provato (`t09`). Con una ricevuta che dice
  «gratuita» di un altro modello, un invio a pagamento interrotto diventa 0, `gratuito`. Il brief chiede alla tappa 3 di
  confrontarli prima di `editing`, quindi oggi non è raggiungibile. Basta accettare lo zero solo se servizio e modello della
  ricevuta sono quelli della prenotazione (`RicevuteFoto.kt:168` e `:176`).
- **N3 · L'attesa dopo un 429 si perde insieme al conto.** Provato (`t32`). Se il conto di un 429 non si scrive, l'app riceve
  `failed` al posto di `limit_reached` e la foto dopo riparte subito contro lo stesso limite.
- **N4 · Scelta tolta fra l'ultimo veto e il primo byte.** Provato (`t26`). La foto parte col modello accettato. Il report lo dice.
  Chiave e «Solo modelli gratuiti» li ricontrolla l'engine in quell'istante, la scelta delle foto no.
- **N5 · Partenza già segnata senza riga nel registro:** non parte, ma l'app legge `consent_required` (`t08`). Nessuno cancella mai
  `aria_attempts`, quindi oggi non succede.
- **N6 · La pulizia della dettatura butta ancora il testo riuscito.** Provato (`t27`). La differenza non la tocca e il report lo
  dice. Il danno è lo stesso delle chat e la correzione pure.
- **N7 · Le attese dette fuori dal registro non hanno il massimo.** Letto: `PampaiAssistTranscriber.kt:219-221` e
  `PampaiLongTranscriber.kt:197-201`. Dopo un'attesa enorme l'app può leggere un numero assurdo, mentre il registro aspetta un giorno.
- **N8 · `daRinnovare` si riempie anche quando la chiave non si legge** (`ModelliFoto.kt:229`). Letto. Il rinnovo non può aiutare:
  l'engine torna subito il catalogo salvato. La tappa 3 non deve riprovare a oltranza.

## Le 14 protezioni tolte

| # | Protezione tolta | Altra difesa | Giudizio |
|---|---|---|---|
| 1 | `accepted` in `put` | Una riga viva nasce solo da `accepted` con `accepted=1`, e nessun passo lo cambia | **Doppia** |
| 2 | `accepted = 1` nel segno della partenza | Uguale: `state='editing'` basta | **Doppia** |
| 3 | `accepted` alla prenotazione | Uguale | **Doppia** |
| 4 | Partenza già segnata, alla prenotazione | Id stabile nel registro, poi `dispatchAtMillis IS NULL` | **Doppia per i soldi**: nessun secondo invio (`t08`). Il codice d'errore è sbagliato, N5 |
| 5 | Revoca in corso, alla prenotazione | Veto prima e dopo, poi il segno della partenza in una sola scrittura | **Doppia** (`t25`, `t31`). Un posto del giorno si occupa per un istante e torna |
| 6 | Revisione del consenso, alla prenotazione | Uguale alla 5 | **Doppia** |
| 7 | Annullamento dopo la prenotazione | L'engine guarda prima di cominciare e tre volte prima di aprire la connessione | **Doppia**: 20 annullamenti su 20 subito dopo l'ultimo veto, col client vero, zero invii e posto liberato (`t33`) |
| 8 | Revoca in corso nel confronto col piano | `cominciaRevoca` è l'unica a scrivere `revoking` e alza sempre la revisione. `piano()` rifiuta già in revoca | **Doppia** |
| 9 | Riga esistente prima di `accepted` | `@Insert` lancia, anche per lo stesso `opId` con un'altra chiave | **Doppia** (`t30`). L'errore non chiude le foto |
| 10 | Modello sparito con «Solo modelli gratuiti» | Gratuito vuol dire che la riga c'è, nello stesso catalogo | **Doppia**. Con R4 intorno |
| 11 | Client assente | Senza client non c'è catalogo, quindi `not_ready` | **Doppia**. In più ora chiede un rinnovo inutile, N8 |
| 12 | Maschera tolta a chi non la usa | L'engine la manda solo a `gemini-nano-banana-3` | **Doppia per la privacy**, non identica: la richiesta ora controlla la misura della maschera per tutti i modelli. Sopra 4 MiB dà `failed` (`t11`). Il ponte la ferma già prima, quindi non si raggiunge |
| 13 | Limite contro l'overflow dell'attesa | Massimo di 24 ore | **Sostituita bene in scrittura**. In lettura manca: R2 |
| 14 | Durata mai negativa | Orologio che non torna indietro | **Sostituita bene** |

**Sostituita e non contata nell'elenco:** `ownsExecution`, cioè «nata in questo processo», è diventata «viva adesso». È la più
delicata, e regge. La riconciliazione legge i conti aperti nella sua transazione e chiede dopo chi è vivo, e un'esecuzione esce da
`active` solo quando il suo lavoro è finito del tutto (`t20`, `t21`, `t29`).

## La riconciliazione che parte da sola

- **Quante volte:** una per domanda sullo stato, solo se i conti non sono in pari. Con Room rotta, 10 domande fanno 10 tentativi e
  nessun giro in più. Con Room tornata, 40 domande insieme ne fanno uno solo (`t22`). Non può girare all'infinito.
- **Con sé stessa e con l'avvio:** due incrociate possono lasciare il segno «non in pari» anche se è tutto a posto. La domanda dopo
  lo sistema. L'avvio non passa da `stato()` perché i dati non sono ancora pronti.
- **Con un invio vivo:** non lo chiude mai. Però fa uscire `not_ready` dalle foto già accettate che stanno per partire in
  quell'istante, e il loro piano è consumato. Nessuna spesa.
- **Con le chat:** non prende il lucchetto delle chat, solo una transazione breve. Con i conti delle foto rotti la chat risponde (`t24`).
- **Orologio:** per il catalogo gratuito regge. Una data nel futuro non vale e chiede il rinnovo forzato. Se l'orologio va indietro
  meno dell'età del catalogo, un prezzo vecchio può sembrare fresco: senza una seconda data non si può sapere.
- **Annullamento:** la pulizia nuova non lo nasconde, né per le chat né per le foto. Anche i rifiuti e gli errori restano loro (`t28`).

## Che cosa ho provato a rompere

**Eseguiti: 26**, più la correzione di prova di R1. «Regge» vuol dire che le regole sono rimaste vere.

| Prova | Tentativo | Esito |
|---|---|---|
| `t01` | Foto arrivata, consumo che non si scrive | **R1** |
| `t02` | Uguale, col costo detto dal servizio | **R1** |
| `t03` | Foto: 429 con l'orologio avanti di un anno, poi corretto | **R2** |
| `t04` | Chat: uguale | **R2** |
| `t05` | Chat: attesa assurda già salvata | **R2** |
| `t06` | Chat riuscita con pulizia fallita, poi Room a posto | **R3** |
| `t07` | Segno scritto, mai partita, saldo non scritto | N1 |
| `t08` | Partenza già segnata e registro vuoto | Regge, un invio. N5 |
| `t09` | Ricevuta gratuita di un altro modello | N2 |
| `t10` | «Solo gratuiti» e catalogo in attesa | **R4** |
| `t11` | Maschera di 5 MiB a un modello che non la usa | `failed`, nessuna spesa. Il ponte la ferma prima |
| `t20` | 24 foto a gruppi di quattro, con letture perse e domande sullo stato in mezzo | Regge: 14 partite, 14 arrivate, 14 consumi. Le altre `not_ready` |
| `t21` | 8 invii vivi, con 6 riconciliazioni insieme e una lettura persa ciascuno | Regge: 8 foto, 8 stime |
| `t22` | Room rotta, 40 domande insieme, 20 riconciliazioni incrociate, domanda annullata a metà | Regge |
| `t23` | 60 annullamenti in istanti a caso | Regge: 57 arrivate, 57 consumi, nessun conto aperto |
| `t24` | Conti delle foto rotti, poi una chat | Regge |
| `t25` | Revoca dopo l'ultimo veto | Regge: zero partenze, zero consumi |
| `t26` | Scelta tolta dopo l'ultimo veto | N4 |
| `t27` | Dettatura riuscita con pulizia fallita | N6 |
| `t28` | Chat rifiutata o al limite, con pulizia fallita | Regge |
| `t29` | Un conto rotto accanto a un invio vivo | Regge: si chiude solo il rotto |
| `t30` | Accettare sopra una ricevuta viva, chiusa, o con lo stesso `opId` | Regge |
| `t31` | Revoca appena prima della prenotazione | Regge: posto liberato |
| `t32` | 429 con conto non scritto | N3 |
| `t33` | 20 annullamenti subito dopo l'ultimo veto, client vero | Regge: zero invii |
| `t34` | 40 annullamenti a caso mentre Room rifiuta, a turno, quattro scritture diverse | Regge: 30 arrivate, 30 consumi, conti tutti chiusi |

**Solo letti: 7.**

| Tentativo | Esito |
|---|---|
| Buco fra la prenotazione riuscita e il punto in cui l'engine promette il saldo | Non c'è: nessuna sospensione in mezzo |
| Errore di `put` diverso da prima (vincolo di Room al posto di `IllegalStateException`) | Il ponte prende ogni `Exception`: regge |
| Catalogo rinnovato solo in parte, con prezzi vecchi e data nuova | L'engine toglie i prezzi e mette l'attesa: regge |
| `imageOnly` non più passato da PampAI | Lo rimette l'engine dal catalogo: regge |
| Ricevuta cancellata prima di chiudere il conto | La potatura salta i conti aperti: regge |
| Foto, istruzioni, chiavi o frasi in registri o consumi | La differenza non ne aggiunge |
| Due processi di PampAI | Nessun manifest di PampAI ne dichiara un secondo |

Sul codice pulito ho rieseguito anche le prove delle foto, il pacchetto `runtime` (comprese le chat) e `Migration17To18Test`:
nessuna caduta oltre alle mie.

## Dove non sono d'accordo

**Col report**
- **R1 non è un posto «dove attaccare», è un difetto da chiudere.** Il report lo descrive senza dire che va contro la regola 2.
- **C7 «al massimo 24 ore».** È vero per quello che si scrive da oggi, non per quello che si legge (R2).
- **L'orologio indietro «chiede di cambiare `reserve`».** C'è una strada senza toccarlo, vedi R2.
- **La riga del primo piano «può restare fino al riavvio», fra le cose non toccate.** Ora che l'errore è muto va chiusa insieme (R3).
- **`daRinnovare` per il catalogo che manca o aspetta.** Non vale con «Solo modelli gratuiti» (R4).

**Con la verifica 1**
- **Tentativi 4 e 5:** segnati solo come conto aperto (C3). La foto pagata si perdeva anche lì, e non è stato scritto.
- **Tentativo 38:** l'orologio indietro era dentro C7, e C7 è stato chiuso senza questa parte.

D'accordo sul resto, comprese N2, N3, N6 e N11 lasciate così.

## Cosa non ho verificato

- Telefono, tablet, rete e servizi veri, memoria con foto grandi, disco davvero pieno: i guasti di Room sono finti.
- I 104 interruttori dell'autore: non ho rifatto quel giro.
- Le suite di `:app` e `:feature-assistant`, tutta `:core-assistant`, `lintDebug` e l'APK.
- L'ospite vero del ponte con questo deposito: è la tappa 3.
- Che cosa vede Alessio nella chat dopo un'attesa enorme: ho solo letto il codice.
- Il prezzo a listino e il significato di `cost` in OpenRouter con una chiave propria del fornitore.
