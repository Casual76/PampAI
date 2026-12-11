# Aria, assistente quotidiano

Direzione dell'11 dicembre 2026 per la chat e la cronologia di PampAI. I tre riferimenti di Alessio
sono render. `100312.png` guida la conversazione, `100516.jpg` e `100518.jpg` guidano la raccolta
in chiaro e in scuro. Il prodotto mantiene le proprie funzioni, il nome Aria e i materiali di Fluid.

## Richiesta di Alessio

La conversazione occupa la pagina. La domanda sta a destra, in una bolla neutra con una piccola
coda morbida. Aria risponde a sinistra direttamente sul fondo. Il vetro appartiene ai comandi
flottanti. Due aggiunte sempre nello stesso posto rendono accessibili le funzioni di PampAI.

1. In alto a destra il modello corrente apre un menu a discesa. I nomi sono leggibili anche
   senza conoscere gli identificativi dei fornitori.
2. Nel campo di scrittura, subito a sinistra di Invio, c'è l'anello della finestra di contesto.
   Toccarlo spiega quanto spazio usa la conversazione e quanto ne offre il modello.

## Traduzione nella prova Android

- **Barra.** Il comando a sinistra apre le conversazioni. Il centro rimane libero. Il titolo
  è nella cronologia. Una chat temporanea resta riconoscibile. Il menu del modello mostra
  al massimo quattro scelte fra corrente, preferite, recenti e disponibili. «Tutti i modelli»
  mantiene ricerca, prezzi, preferiti, impegno e scelta esplicita per le immagini.
- **Messaggi.** Il fondo è uniforme a riposo e mentre Aria scrive. Il segnale della voce resta.
  La domanda usa il colore del testo a bassa opacità sul fondo opaco. La coda segue il verso
  della scrittura. La risposta conserva Markdown, fonti, eventuali passaggi e strumenti.
  Una scheda si giustifica per un risultato utile come un promemoria. Nessuna cornice aggiunta
  ai paragrafi. La Perla resta un segno di Aria all'accoglienza e quando lavora.
- **Azioni.** Come scelta di design, il tocco rivela i comandi della risposta. Una domanda
  ordinaria si modifica dal menu contestuale. Errori, «Riprova», «Annulla», permessi,
  conferme e navigazione fra versioni rimangono in vista. Le richieste di conferma mantengono
  la loro logica. La lettura non deve muoversi a fine risposta.
- **Campo.** Il «+» a sinistra apre allegati, plugin e creazione della chat. Il microfono
  cede il posto all'invio quando c'è testo o un allegato. L'anello usa `contextForRing`
  e `ContextRing`. Una chat vuota non espone un numero fittizio. Si distinguono misura e stima,
  finestra ignota e avviso dall'80%. Testo e anello hanno bersagli distinti. La bozza resta
  disponibile dopo aver consultato il contesto. La seconda fila permanente sparisce.
- **Cronologia.** Sul telefono le conversazioni diventano schede a due colonne. Ricerca e nuova
  chat sono in basso, le altre sezioni nel menu in alto. Titoli e date provengono dai dati già
  disponibili. Non servono nuove letture di messaggi o allegati per aprire il cassetto.
  Testo grande e larghezze ridotte tornano alla lista. Il tablet conserva il cassetto PA-11.
  La griglia con estratti ed eventuali immagini è una proposta per quando saranno disponibili
  anteprime locali adatte, senza mostrare contenuti di conversazioni temporanee.

## Collegamento con i pacchetti

| Fase | Cosa preservare |
|---|---|
| .6b1 | Resta congelata per il collaudo. Il ramo locale `design/aria-minimale` parte da `cf8bae2` con il piano di `be87ba6`. |
| .6b2 | Applicare la riga a richiesta anche all'ultima risposta. Conservare tutte le azioni previste e la loro accessibilità. Nessun cambio a Room o alle decisioni sulla copia della chat. |
| .6b3 | P-63 deve mantenere una forma personalizzabile e il fondo neutro per domanda viva, salvata e in coda. Con P-45 e P-67 provare crescita, risalita e tastiera. Suggerimenti solo quando portano a un passo utile. |
| .6c | P-70 è stato preso in carico per R38. Quando disponibile usare `fluidAssistantField(..., beforeTrailing = { … })` per l'anello, con area indipendente da 48 dp. R36 e R37.1 non hanno lo slot. |

Il trattamento delle schede, l'ordine del menu breve e il criterio per aprire le azioni sono
scelte della prova. L'anteprima interattiva usa conversazioni dimostrative e non effettua chiamate
IA. Il codice Android usa il catalogo e la stima del contesto di PampAI.

Il candidato P-63 `47dd94d4` è in revisione. Quando verrà pubblicato, confrontare
`FluidBubbleDefaults.TailShape` e `neutralColors()` senza vetro con la coda della prova.
Usare lo stesso trattamento anche per `FluidQueuedBubble`, che in R36 mantiene la forma
dell'engine. Nessun aggiornamento anticipato dell'engine in questo ramo.

## Verifica prima di estendere lo stile

- Provare un nome lungo, catalogo vuoto, più fornitori e necessità di un modello per le immagini.
- Provare testo e allegati, campo da una a quattro righe, voce, stop e invio in coda, anche
  con testo ingrandito. L'anello non invia la domanda. La tastiera non copre il campo.
- Verificare che un link o un comando interno alla risposta non apra per sbaglio la riga.
- Controllare in chiaro e scuro il vetro fermo e con il contenuto in movimento, in particolare
  il bordo inferiore sopra la tastiera. Le catture sul PC non certificano la resa del dispositivo.
- Provare la ricerca della cronologia, il menu della singola chat, le fissate, il ritorno da
  «Dalle app» e la dimensione del testo al 200%. Conservare l'accesso a profilo e impostazioni.

## Evidenze della prova locale

Il primo lotto `pampai-aria-stile-rosso` ha riprodotto i due scarti rispetto alla richiesta.
Mancava il comando nella barra superiore e l'anello stava sotto il campo. Durante lo sviluppo
il primo tentativo di compilazione ha trovato un riferimento al segnale della voce usato
anche dal consiglio del modello. Il segnale è rimasto nel fondale. Il lotto
`pampai-aria-stile-interazioni` ha poi superato 55 prove mirate.

La revisione indipendente del ramo ha portato a quattro modifiche.

| Controllo | Esito e correzione |
|---|---|
| Invio sulla risposta | Il gesto da solo non dava il fuoco. Ora Tab raggiunge la risposta e Invio mostra Copia, Condividi e Rigenera. La prova imposta la modalità tastiera e controlla il fuoco prima dell'invio. |
| Scelta del modello già attivo | Il test rilevava una nuova chiamata di selezione che avrebbe azzerato il supporto visivo. Ora il menu si richiude senza scrivere. |
| Due modelli omonimi | Nel menu breve il nome del servizio precede il costo. Il test seleziona il secondo fornitore e controlla l'identità consegnata. |
| Menu «+» in finestra bassa | Mancava lo scorrimento. Con testo al 200% si raggiungono sia i plugin sia la chat temporanea. |

Il primo giro sui tre moduli ha rilevato altri due problemi. A 320 dp il margine del campo
si sommava ai 10 dp interni di `FluidComposerField`. La correzione lascia almeno 64 dp al testo
con stop, anello e invio in coda, mantenendo separati i controlli. La scheda del consiglio
veniva accorpata alla risposta nell'albero di accessibilità. Ora resta un gruppo indipendente.
I due casi e l'apertura da tastiera sono passati insieme in `pampai-aria-stile-accesso`.

Le catture Android sono in `D:\pampai-build\aria-android\shots`. Sono schermate Compose
di Robolectric API 35 con dati di prova. Il prototipo separato in `D:\pampai-build\aria-stile`
usa esempi interattivi in chiaro e in scuro. Non esercita i modelli, gli allegati, il sistema
di promemoria o il microfono del telefono.

### Verifica finale sul PC

Lotto `pampai-aria-stile-finale` tramite gradle-slots, PASS in 166 s, con riesecuzione delle
tre suite debug, `--no-build-cache` e `:app:assembleDebug`.

| Modulo | XML del lotto | Prove superate |
|---|---:|---:|
| core-assistant | 132 | 1.033 |
| feature-assistant | 61 | 429 |
| app | 16 | 130 |
| **Totale** | **209** | **1.592** |

Nessun fallimento, errore o salto. Controllo dei metodi dex superato (massimo PampAI
11.280 unità su 20.000). L'APK locale ha id `dev.pampa.pampai.debug` e firma Android Debug v2.
SHA-256 `A20B3D1A29EF63FCC660723CC958CCFB405B82363CA7897C5CCC5BFEC9B8DFCC`.
È un artefatto della prova visiva locale. Per un collaudo con le app Pampa occorre la
firma condivisa e una finestra dedicata. Nessun dispositivo o pubblicazione in questo giro.
