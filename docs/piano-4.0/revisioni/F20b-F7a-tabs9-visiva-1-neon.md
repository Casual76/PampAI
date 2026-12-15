# Verbale di revisione visiva — PampAI (Galaxy Tab S9, commit `c5361ee4`)

- **Dispositivo / risoluzione:** Galaxy Tab S9, `1600×2560` (verticale)
- **Build:** `dev.pampa.pampai.debug` (catture `01`–`08b`) + prova R8 (catture `09`–`11`), servizio IA finto «a copione»
- **Cartella analizzata:** `D:\pampai-build\f12-7a\qa-screens\` (12 catture PNG)
- **Controllo privacy:** nessuna delle 12 catture contiene foto personali o griglie della galleria del pannello `+`; tutte e 12 sono state analizzate.
- **Controllo coerenza marchi (`Aria` / `PampAI`) e lingua italiana:** l'uso del nome **Aria** è coerente ovunque (`Aria`, `Chiedi ad Aria`, `cambiate da Aria`, `Aria usa i modelli…`) senza confusione con `PampAI`. L'interfaccia è interamente in italiano; uniche minime eccezioni nel testo del copione sono l'anglicismo «card» (`02`, `04`, `11`) e `non e'` con apostrofo invece di `è` (`07`).

---

## Analisi cattura per cattura

### 1. `01-avvio.png`
- **Cosa si vede:** schermata di avvio della chat con barra superiore (`<` circolare in vetro a sinistra, pillola `Modello ⌄` a destra), al centro la sfera/logo di **Aria**, titolo `Aria`, sottotitolo `Pausa. Da dove cominciamo?` e tre chip suggerimento su due righe (`Timer di 12 minuti per la pasta`, `Idee veloci per il pranzo`, `Che tempo fa domani?`). In basso, sopra la barra di composizione (`+`, campo `Chiedi ad Aria`, microfono), due pillole affiancate: `[chiave] Aggiungi una chiave >` (lilla) e `[lampadina] Novità: nel + trovi «Cosa vuoi fare» ✕` (grigio chiarissimo).
- **Corrispondenza:** schermata iniziale pulita, coerente con Aria e in italiano; nessun elemento tagliato o sovrapposto.
- **Difetti visivi:**
  - **Allineamento delle due pillole inferiori rispetto al composer:** la riga `Aggiungi una chiave >` + `Novità… ✕` è allineata al bordo sinistro del pulsante `+`, ma a destra termina molto prima del pulsante microfono, apparendo sbilanciata a sinistra sul display tablet. Inoltre la distanza verticale tra `Novità…` e il campo di testo è molto stretta.
  - **Contrasto moderato in `Modello ⌄`:** testo grigio e freccia `⌄` hanno contrasto piuttosto tenue sul fondo chiaro del vetro, e il chevron è vicino al bordo destro della pillola.
  - **Proporzioni su tablet:** sul 1600×2560 verticale il blocco centrale occupa una porzione ridotta con ampie fasce bianche vuote sopra e sotto (accettabile per uno stato vuoto minimalista, ma un po' dispersivo).

### 2. `02-card-impostazione.png`
- **Cosa si vede:** top bar con `<` e `[icona Qwen] Qwen 3.8 27B ⌄`. Messaggio utente a destra `spegni i suggerimenti`. Risposta di Aria a sinistra con riga collassabile `Ci ho lavorato meno di un secondo ⌄`, testo `Fatto: ho spento i suggerimenti. Se vuoi, puoi annullare dalla card qui sotto.` e sotto la card con icona ingranaggio viola, titolo viola `Ho spento i suggerimenti`, sottotitolo nero `Acceso → Spento` e due pillole grigie `[freccia annulla] Annulla` e `[elenco] Cronologia`. In basso il campo `Chiedi ad Aria` mostra un **cerchio grigio vuoto** sul lato destro interno.
- **Corrispondenza:** **SÌ.** Titolo, transizione `Acceso → Spento` e pillole `Annulla` e `Cronologia` corrispondono esattamente all'atteso.
- **Difetti visivi:**
  - **Card quasi invisibile sullo sfondo bianco (vetro/superficie poco leggibile):** il contenitore è un rettangolo lilla chiarissimo (`#FAF8FC`) senza bordo né ombra, i cui margini spariscono quasi del tutto sul bianco `#FFFFFF` della chat — in netto contrasto con la card Fluid con bordo e ombra visibile in `09-prova-r8-fonti.png`.
  - **Cerchio vuoto senza icona nel campo di input:** all'estremità destra interna di `Chiedi ad Aria` compare un anello grigio completamente vuoto (assente in `01-avvio.png`), privo di icona, valore o etichetta; visivamente appare come un'icona mancante o un controllo incompleto.
  - **Spazi interni e larghezza tablet:** la card occupa tutta la colonna chat (~80% dello schermo), lasciando circa due terzi vuoti a destra; il padding inferiore sotto i pulsanti `Annulla`/`Cronologia` è visibilmente maggiore di quello superiore sopra il titolo.
  - **Leggero disallineamento tra colonna chat e composer:** i messaggi/card occupano ~80% della larghezza, mentre la barra inferiore (`+` … microfono) è leggermente più stretta (~76%).
  - **Micro-copy (minore):** «dalla card qui sotto» usa l'anglicismo *card* in un testo italiano (stringa del copione).

### 3. `03-cosa-ho-cambiato.png`
- **Cosa si vede:** pagina dedicata con sfondo sfumato lilla-bianco, pulsante `<` circolare in alto a sinistra, titolo grande in grassetto `Cosa ho cambiato`, sottotitolo `Le impostazioni cambiate da Aria dalla chat o a voce.` e un contenitore `FluidListGroup` in vetro con una voce: data `15 dic 2026, 13:49`, titolo `Suggerimenti dopo la risposta`, riga `Ho spento i suggerimenti`, riga `Acceso → Spento`, e in basso a destra una pillola lilla `Annulla`.
- **Corrispondenza:** **SÌ.** Mostra la pagina «Cosa ho cambiato» con la riga del cambio e l'azione `Annulla`. Il contenitore Fluid qui rende bene il vetro con bordo speculare e profondità.
- **Difetti visivi:**
  - **Larghezza non vincolata su tablet:** a differenza della chat (~80% centrata) e del foglio fonti (~82%), l'intera pagina (titolo + `FluidListGroup`) si estende quasi da bordo a bordo sui 1600px del tablet, creando un vuoto orizzontale enorme tra i testi a sinistra e il pulsante `Annulla` ancorato al bordo destro.
  - **Posizionamento verticale del pulsante `Annulla`:** il pulsante non è centrato verticalmente a destra del blocco testo, ma scende su una riga separata sotto `Acceso → Spento`, aumentando inutilmente l'altezza della riga e lasciando un ampio rettangolo bianco vuoto nella parte inferiore sinistra della card.

### 4. `04-annullato.png`
- **Cosa si vede:** stessa schermata di `02`, ma la card sotto la risposta è aggiornata allo stato annullato: ingranaggio grigio scuro, intestazione grigia `Cambio annullato`, riga più piccola `Ho spento i suggerimenti`, riga più grande `Acceso → Spento`, e le due pillole grigie `[elenco] Cronologia` e `[✕] Chiudi`.
- **Corrispondenza:** **SÌ.** Mostra correttamente «Cambio annullato» con «Cronologia» e «Chiudi».
- **Difetti visivi:**
  - **Gerarchia tipografica invertita e stato ambiguo:** `Ho spento i suggerimenti` è in corpo più piccolo rispetto al sottostante `Acceso → Spento`; inoltre `Acceso → Spento` non è barrato né invertito (es. `Ripristinato: Acceso`), rendendo meno immediato capire a colpo d'occhio che l'impostazione è tornata ad `Acceso`.
  - **Stessi difetti strutturali di `02`:** card senza bordo/ombra che si perde nel bianco, padding inferiore asimmetrico, ampio vuoto a destra su tablet, cerchio vuoto senza icona nel campo `Chiedi ad Aria`, anglicismo `card` nella risposta sopra.

### 5. `05-fonti-pillola.png`
- **Cosa si vede:** top bar `<` e `Qwen 3.8 27B ⌄`. Messaggio utente `cerca sul web notizie su Firenze`. Risposta: `Ci ho lavorato meno di un secondo ⌄`, `Ecco cosa ho trovato su Firenze: le fonti sono qui sotto (risposta di prova del copione).`, e sotto la pillola in vetro Fluid con icona globo e testo `Fonti · 3`. Campo in basso focalizzato (`|Chiedi ad Aria`) con il cerchio grigio vuoto a destra.
- **Corrispondenza:** **SÌ.** La pillola `Fonti · 3` è presente, ben contrastata e ben resa nello stile vetro Fluid (bordo luminoso e ombra morbida).
- **Difetti visivi:**
  - **Cerchio vuoto nel campo `Chiedi ad Aria`** sul lato destro interno (come in `02` e `04`).
  - **Spaziatura verticale stretta** (minore) tra la seconda riga del testo (`copione).`) e il bordo superiore della pillola `Fonti · 3`.

### 6. `06-foglio-fonti.png`
- **Cosa si vede:** foglio modale (`FluidGlassSheet`) centrato (~82% di larghezza) sopra la chat oscurata. In alto maniglia centrale e intestazione `Pagine web`, poi un `FluidListGroup` con 3 righe dotate di icona globo grigia in riquadro arrotondato e freccia `>` a destra:
  1. `Firenze - Wikipedia` / `wikipedia.org · La voce di prova su Firenze.`
  2. `ansa.it` / `ansa.it · Trovata con Ricerca Google`
  3. `OpenFreeMap` / `openfreemap.org`
  Sotto il gruppo compare la dicitura `Fonti trovate tramite Ricerca Google`. Nessuna traccia di URL `vertexaisearch…`.
- **Corrispondenza:** **SÌ** per contenuti e privacy URL: tutte e tre le righe e l'attribuzione Google sono corrette, e `vertexaisearch…` non compare mai.
- **Difetti visivi:**
  - **Foglio espanso a quasi tutta l'altezza del tablet (~95%) con ~75% di vuoto bianco:** per sole 3 righe il foglio occupa quasi tutti i 2560px in altezza, lasciando un'enorme distesa bianca vuota sotto `Fonti trovate tramite Ricerca Google` (che finisce così a un quarto dall'alto, non davvero "in fondo" al foglio).
  - **Sovrapposizione maldestra sulla top bar:** salendo fin sotto la status bar ma restando stretto all'82%, il bordo superiore destro del foglio copre parzialmente il selettore modello lasciando sporgere il frammento troncato `27B ⌄` sullo sfondo oscurato.
  - **Angoli inferiori arrotondati a ridosso della barra gesti:** il bordo inferiore del foglio è arrotondato come una card flottante ma tocca quasi la barra di navigazione di sistema, lasciando due triangolini scuri di scrim negli angoli bassi.
  - **Gerarchia debole del titolo `Pagine web` e vetro opaco:** `Pagine web` ha peso e colore da semplice sottotitolo secondario (manca inoltre un tasto di chiusura esplicito), e lo sfondo interno del foglio appare bianco opaco anziché vetro traslucido.
  - **Dettagli minori di contenuto:** la seconda riga ripete `ansa.it` sia come titolo sia all'inizio del sottotitolo; tutte e tre le righe mostrano la stessa icona globo generica.

### 7. `07-cartolina-mappa.png` *(solo difetti grafici — risposta di ripiego)*
- **Cosa si vede:** messaggio utente `dove si trova Piazza della Signoria?` e risposta testuale di ripiego `Copione «luogo»: lo strumento «posizione» non e' fra quelli offerti.` (senza riga «Ci ho lavorato…»). Campo `|Chiedi ad Aria` focalizzato in basso con cerchio vuoto a destra.
- **Difetti visivi:**
  - **Cerchio vuoto senza icona nel campo `Chiedi ad Aria`.**
  - **Tipografia italiana (minore, testo copione):** `non e'` usa l'apostrofo ASCII invece della `è` accentata.
  - Layout, allineamenti, margini e contrasto del testo risultano puliti e senza sovrapposizioni.

### 8. `08-ricevute.png` *(solo difetti grafici — risposta di ripiego)*
- **Cosa si vede:** messaggio utente `che tempo fa?` e risposta di ripiego su due righe `Copione «strumento»: nessuno strumento di lettura del copione fra quelli offerti (aiuto, memoria_elenco, app_collegate).`. Nella fascia superiore dietro `<` e `Qwen 3.8 27B ⌄` si vede il messaggio precedente (`Copione «luogo»…`) pesantemente sfocato. Campo `|Chiedi ad Aria` con cerchio vuoto.
- **Difetti visivi:**
  - **Testo sfocato visibile nella fascia della top bar:** lo scorrimento verso l'alto del turno precedente (pur con ~75% di spazio bianco libero in basso) lascia una striscia scura sfocata tra `<` e `Qwen 3.8 27B ⌄` che si infila dietro la pillola modello, dando un aspetto "sporco" all'intestazione.
  - **Cerchio vuoto senza icona nel campo `Chiedi ad Aria`.**

### 9. `08b-ricevute-che-ore.png` *(solo difetti grafici — risposta di ripiego)*
- **Cosa si vede:** messaggio utente `che ore sono?` e risposta `Sono le 13:52.`. In alto, dietro la top bar, le due righe del messaggio precedente (`Copione «strumento»…`) appaiono sfocate fin sotto la status bar. Campo `|Chiedi ad Aria` con cerchio vuoto.
- **Difetti visivi:**
  - **Sconfinamento visivo del testo sfocato fin sotto la status bar:** peggiorato rispetto a `08` perché il messaggio precedente è su due righe: la riga sfocata superiore lambisce direttamente `mar 15 dic T3` nella barra di sistema, segno che la maschera di dissolvenza in alto non sfuma abbastanza presto a bianco pieno.
  - **Cerchio vuoto senza icona nel campo `Chiedi ad Aria`.**

### 10. `09-prova-r8-fonti.png`
- **Cosa si vede:** stessa sequenza di `05-fonti-pillola.png` (`cerca sul web notizie su Firenze`, risposta del copione, pillola `Fonti · 3`), ma **sotto la pillola `Fonti · 3` compare una card Fluid aggiuntiva** intitolata `Un consiglio` (icona scintille viola, testo `Aria usa i modelli che ha scelto lei. Vuoi scegliere tu come risponde: svelta, equilibrata o accurata?`, pillole `[✓] Scegli` e `[✕] No, grazie`).
- **Corrispondenza:** **SÌ** per la pillola `Fonti · 3` (identica a `05`, nessuna regressione R8 sul componente fonti).
- **Difetti visivi e confronto Debug (`05`) vs R8 (`09`):**
  - **Incoerenza di stato fra debug e prova R8:** la card `Un consiglio` appare in `09` e non in `05` (probabile stato fresco/contatore diverso della sessione R8).
  - **Spaziatura verticale quasi nulla tra `Fonti · 3` e `Un consiglio`:** il bordo/ombra inferiore della pillola `Fonti · 3` tocca quasi il bordo superiore della card sottostante (~2–4dp), risultando schiacciato.
  - **Evidenzia l'incoerenza di stile con la card impostazione (`02`/`04`/`11`):** `Un consiglio` ha un bordo Fluid nitido e un'ombra morbida molto leggibili, mentre la card `Ho spento i suggerimenti` nello stesso flusso chat è piatta e senza bordo.
  - **Cerchio vuoto senza icona nel campo `Chiedi ad Aria`.**

### 11. `10-prova-r8-foglio.png`
- **Cosa si vede:** foglio `Pagine web` nella build di prova R8, visivamente identico a `06-foglio-fonti.png` (stesse 3 righe `Firenze - Wikipedia`, `ansa.it · Trovata con Ricerca Google`, `OpenFreeMap`, dicitura `Fonti trovate tramite Ricerca Google`, nessun `vertexaisearch…`).
- **Corrispondenza:** **SÌ.** Coerenza 100% con la build debug (`06`): nessuna regressione introdotta da R8 su etichette, icone, link o serializzazione.
- **Difetti visivi:** esattamente gli stessi di `06-foglio-fonti.png` (altezza ~95% con ~75% di vuoto bianco, ritaglio del selettore `27B ⌄` in alto a destra, angoli inferiori arrotondati a contatto con la barra gesti, titolo `Pagine web` poco gerarchico, sfondo interno opaco, ripetizione `ansa.it`).

### 12. `11-prova-r8-card.png`
- **Cosa si vede:** risposta a `spegni i suggerimenti` con card `Ho spento i suggerimenti` / `Acceso → Spento` e pillole `Annulla` e `Cronologia` nella build di prova R8; visivamente identica a `02-card-impostazione.png`.
- **Corrispondenza:** **SÌ.** Coerenza 100% con la build debug (`02`): nessuna regressione introdotta da R8.
- **Difetti visivi:** esattamente gli stessi di `02-card-impostazione.png` (card priva di bordo/ombra quasi invisibile sul bianco, padding inferiore asimmetrico, ampio spazio vuoto a destra su tablet, cerchio vuoto nel campo `Chiedi ad Aria`, anglicismo `card` nel testo del copione).

---

## Difetti visivi in tutta l'app

### Gravità alta
1. **Altezza eccessiva del `FluidGlassSheet` su tablet e ritaglio della top bar** (`06-foglio-fonti`, `10-prova-r8-foglio`): un foglio con 3 righe si apre al ~95% dell'altezza schermo lasciando ~75% di bianco vuoto, taglia parzialmente il selettore `Qwen 3.8 27B` in alto a destra (lasciando visibile `27B ⌄`) e presenta angoli inferiori arrotondati che sfiorano la barra gesti di sistema.
2. **Cerchio grigio vuoto privo di icona nel campo «Chiedi ad Aria»** (`02-card-impostazione`, `04-annullato`, `05-fonti-pillola`, `07-cartolina-mappa`, `08-ricevute`, `08b-ricevute-che-ore`, `09-prova-r8-fonti`, `11-prova-r8-card`): compare appena inizia la chat (assente in `01-avvio`) senza alcuna icona, riempimento o spiegazione; appare come un controllo rotto o un'icona mancante.
3. **Card di cambio impostazione senza bordo né elevazione, incoerente con il design system Fluid** (`02-card-impostazione`, `04-annullato`, `11-prova-r8-card`, a confronto con `09-prova-r8-fonti`): il fondo lilla chiarissimo si confonde con il bianco della pagina, mentre la card `Un consiglio` nello stesso feed usa bordo nitido e ombra Fluid.

### Gravità media
4. **Assenza di limite larghezza su tablet e layout sbilanciato in «Cosa ho cambiato»** (`03-cosa-ho-cambiato`): il `FluidListGroup` si estende quasi per tutti i 1600px separando enormemente il testo dal pulsante `Annulla`, che per giunta scende su una riga dedicata creando molto spazio morto in basso a sinistra.
5. **Sfocatura dei messaggi precedenti che sporca la top bar e lambisce la status bar** (`08-ricevute`, `08b-ricevute-che-ore`): il fade superiore non porta a opacità piena prima della barra di navigazione/status bar, lasciando una macchia grigia sfocata dietro `<`, `Qwen 3.8 27B` e `mar 15 dic T3`.
6. **Gerarchia invertita e stato poco chiaro nella card «Cambio annullato»** (`04-annullato`): `Ho spento i suggerimenti` è più piccolo di `Acceso → Spento`, e la freccia non è barrata né invertita per chiarire che l'impostazione è tornata attiva.
7. **Collisione verticale tra pillola «Fonti · 3» e card «Un consiglio» + disallineamento di stato Debug/R8** (`09-prova-r8-fonti` vs `05-fonti-pillola`): spaziatura quasi nulla tra ombra della pillola e bordo della card; card presente solo nella sessione R8.
8. **Titolo «Pagine web» poco gerarchico e foglio interno bianco opaco** (`06-foglio-fonti`, `10-prova-r8-foglio`): l'intestazione sembra una didascalia secondaria, manca un pulsante di chiusura esplicito e il foglio perde l'effetto vetro traslucido.

### Gravità bassa
9. **Pillole di onboarding inferiori disallineate rispetto al composer su tablet** (`01-avvio`): allineate a sinistra con `+` ma molto rientrate a destra rispetto al microfono, e troppo vicine al bordo superiore del campo di testo.
10. **Asimmetria di padding interno e leggero scarto di larghezza tra chat e composer** (`02-card-impostazione`, `04-annullato`, `09-prova-r8-fonti`, `11-prova-r8-card`): padding inferiore delle card maggiore di quello superiore; colonna messaggi (~80%) leggermente più larga del composer (~76%).
11. **Contrasto tenue sul selettore «Modello ⌄» e spaziatura stretta sopra «Fonti · 3»** (`01-avvio`, `05-fonti-pillola`, `09-prova-r8-fonti`): testo grigio chiaro e chevron vicino al bordo in `01`; pillola `Fonti · 3` molto ravvicinata al testo della risposta.
12. **Rifiniture di copy e icone** (`02`, `04`, `06`, `07`, `10`, `11`): anglicismo `card` (`02`/`04`/`11`) e `non e'` senza accento (`07`) nei testi del copione; dominio `ansa.it` ripetuto su titolo e sottotitolo e icona globo identica per tutte le fonti (`06`/`10`).

---

## Riepilogo (10 righe)
1. Tutte le 12 catture sono state esaminate (nessuna foto personale presente) e il marchio «Aria» è sempre coerente.
2. Funzionalmente corrispondono tutte: card impostazione (`02`/`11`), annullamento (`04`), cronologia (`03`), pillola (`05`/`09`) e foglio fonti (`06`/`10`).
3. Nel foglio «Pagine web» ci sono le tre righe attese, l'attribuzione Google e nessuna traccia di `vertexaisearch…`.
4. La build di prova R8 (`09`–`11`) è coerente con debug (`02`, `05`, `06`), salvo la card «Un consiglio» che appare in `09`.
5. Difetto alto #1: il foglio fonti (`06`/`10`) si espande al ~95% dell'altezza tablet lasciando ~75% di vuoto e coprendo a metà `Qwen 3.8 27B`.
6. Difetto alto #2: nel campo «Chiedi ad Aria» compare un cerchio vuoto privo di icona appena inizia la chat (`02`–`11`).
7. Difetto alto #3: la card cambio impostazione (`02`/`04`/`11`) è piatta e senza bordo/ombra, incoerente con la card Fluid di `09`.
8. Difetti medi: «Cosa ho cambiato» (`03`) è a tutta larghezza col tasto `Annulla` isolato in basso a destra, e il blur alto sporca la top/status bar (`08`/`08b`).
9. Inoltre in `04` «Acceso → Spento» non è barrato/invertito dopo l'annullamento e in `09` «Fonti · 3» sfiora la card «Un consiglio».
10. Difetti bassi: pillole di `01` sbilanciate a sinistra, padding card asimmetrici, `Modello ⌄` tenue e due minuzie di copy nel copione (`card`, `non e'`).
