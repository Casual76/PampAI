# Aria · Menu della chat e impostazioni

Revisione del 12 dicembre sul ramo di design, a partire da `1b9219c`. Alessio ha segnalato
che i menu coprivano i controlli in basso e che era difficile capire quali modelli rispondono.

## Conversazione

La barra di scrittura sta nell'overlay della schermata. Prima, all'apertura dei menu, il velo
del modale ridisegnava il fondale e i messaggi a tutto schermo. La barra rimaneva sotto quella
copia. Le catture scure della versione precedente mostrano la pagina sfocata e la barra assente.

- Il «+», l'anello e il menu rapido dei modelli utilizzano il popover parallelo del Fluid Engine.
  Il materiale è limitato al pannello. Toccando fuori si chiude il pannello e il primo tocco
  viene consumato, anche quando cade su Invio.
- Il «+» si trasforma nel comando di chiusura. Fotocamera, Foto e File sono in una fila,
  oppure in colonna con testo grande. La seconda parte contiene Strumenti, Nuova conversazione
  e Nuova chat temporanea. In Strumenti, Indietro riapre il primo livello.
- Il contesto distingue il conteggio reale dalla stima per il prossimo invio. La percentuale
  e la barra compaiono solo quando la finestra è nota. L'avviso oltre l'80% resta visibile.
- Il microfono, l'invio e lo stop condividono la posizione del comando finale. Rimane uno
  stop distinto quando si prepara una domanda in coda. La riga delle azioni usa una
  variazione di altezza e chiudendola perde subito i comandi toccabili.

## Dove trovare le impostazioni

La ricerca usa un indice locale di destinazioni, sinonimi e riepiloghi di configurazione.
Sta fuori dall'indice delle conversazioni. Non legge chiavi, contenuti delle chat o dei ricordi.

| Cerco | Percorso |
|---|---|
| Chi risponde adesso | Nome del modello nella chat → Gestisci modelli, oppure Impostazioni → Modelli |
| Cambiare per questa chat | Nome del modello → Tutti i modelli, oppure il modello indicato per i prossimi invii |
| Impegno e supporto visivo | Selettore della conversazione → Impegno e immagini |
| Stile e modelli per attività | Modelli → Modelli predefiniti |
| Quale servizio provare prima | Modelli → Ordine dei servizi |
| Chiavi e uso dei dati | Chiavi e privacy |
| Attivare o disattivare Aria | Stato di Aria |
| Trascrizione, lettura, vibrazione | Voce e assistente |
| Richieste recenti e spesa | Modelli → Attività recente, oppure Consumi |
| Ricordi, profilo, promemoria | Personale |
| Strumenti, permessi, conferme | App e azioni |
| Consenso delle altre app | App che usano PampAI |
| Tema, vetro e aggiornamenti | Aspetto e Informazioni |

La pagina Modelli distingue scelta futura, tentativo attivo e ultima risposta del ramo visibile.
I servizi in ordine di priorità e i loro predefiniti sono preferenze. L'esecuzione di una richiesta
specifica può dipendere dagli allegati, dalle scelte esplicite e dalla disponibilità del servizio.
La scelta effettuata nel selettore diventa anche la base per le nuove chat. La schermata lo indica
prima della selezione, compreso il caso in cui un servizio separato riceve le immagini.
I collegamenti esterni conservano il ritorno all'indice. Aprendo una sottopagina dall'interno,
Indietro torna alla pagina che l'ha aperta.

## Prove effettuate sul PC

- `pampai-menu-rosso` ha usato il modulo dell'interfaccia estratto da `1b9219c` e due nuove classi
  di test. Otto prove sono cadute. Una delle otto era un problema della prova stessa, che usava
  una radice ambigua con il cursore visibile. La cattura ora seleziona il contenitore della scena.
  Le immagini iniziali in scuro mostrano la barra che spariva sotto il velo.
- `pampai-menu-mirato` ha rilevato una caduta su 83 prove col campo in alto. Il menu ora
  valuta lo spazio disponibile sui due lati. Le prove del nuovo indice erano assenti negli XML
  dopo il passaggio dal modulo estratto a quello corrente. Una ricompilazione pulita del modulo
  le ha incluse in `pampai-menu-interazioni`, 87 prove superate.
- La revisione indipendente ha individuato la scelta ereditata dalle nuove chat, la priorità
  erronea di una stima del contesto rispetto al modello effettivo, il possibile conflitto fra
  i due lati del pannello in orizzontale e il risultato sbagliato per «permessi microfono».
  La stima non sostituisce più l'identità registrata. Per il pannello conta anche l'altezza
  misurata. La ricerca del permesso del microfono apre Voce e assistente.
- `pampai-menu-raccordo` ha superato 50 casi, compresi il pannello sopra quattro righe
  di bozza in orizzontale, i 24 fotogrammi di apertura e i 24 di chiusura del «+» con il campo
  fermo. Le immagini intermedie sono state osservate direttamente. Le schermate di confronto
  sono in `D:\pampai-build\aria-android\shots-menu-prima` e `shots-menu-dopo`.
- `pampai-menu-suite` ha rilevato una frase tagliata al 200% in una delle 1.619 prove.
  Il chip della R36 è su una riga. I suggerimenti ora usano tasti Fluid che possono andare
  a capo. La nuova prova percorre tutte e cinque le fasce orarie anche se viene eseguita
  fuori dall'ora di pranzo. Il primo tentativo (`pampai-menu-saluto`) è stato fermato
  perché il comando di scorrimento della prova non terminava. Con un unico spostamento
  misurato per frase, `pampai-menu-frasi` ha superato 12 prove. Per tutti i 15 suggerimenti
  sono stati verificati il testo visibile fino all'ultima lettera e la frase consegnata al tocco.
- `pampai-menu-finale` ha superato 1.619 prove in 213 XML aggiornati, senza errori, cadute
  o salti. Sono 1.033 nel nucleo, 456 nell'interfaccia e 130 nell'app. Controllata anche
  la cattura `saluto-grande.png` con i suggerimenti di mezzogiorno su più righe.

## APK di prova firmato

Il lotto finale ha completato la compilazione release in 437 secondi, compresi R8,
`lintVitalRelease` e la verifica dei metodi dex. Il metodo più grande di PampAI occupa 6.328
unità su 20.000. La firma v3 è valida e il certificato coincide con quello della build
`1b9219c`. Il pacchetto è `dev.pampa.pampai` 1.4.0 (11), con 19.079.218 byte.

SHA-256 `789EAC1B6F74AA8F85EBC37D44D2BAC815B46D06AC47287FA337EB2A260D3BB0`

## Limiti

L'engine rimane alla R36. Non vengono cambiate le regole di selezione, i prezzi, i consensi,
le operazioni permesse o lo schema Room. Le prove sul PC usano dati di esempio. La resa
del vetro in movimento, la tastiera reale e la fluidità a 120 Hz richiedono un dispositivo.
