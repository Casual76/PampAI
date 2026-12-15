# Studio di fattibilità di PampAI sull'orologio — brief comune ai due agenti

Leggi per intero `docs/orologio/richiesta.md`. Poi la tua parte qui sotto. Scrivi in **italiano semplice** (Alessio non è
uno sviluppatore: frasi brevi, niente gergo non spiegato), ma con la precisione di un tecnico.

## Regole
- **Solo lettura** su codice e repo: non modifichi codice, non fai commit, non lanci Gradle, non tocchi dispositivi o
  emulatori. Scrivi solo il tuo file in `docs/orologio/`.
- **Fatti della piattaforma solo con le fonti**: usa la ricerca sul web per lo stato **attuale** (dicembre 2026) di Wear
  OS, One UI Watch dei Galaxy Watch, Gemini per orologio, le API (Data Layer, Tiles, complicazioni, attività in corso,
  servizi in primo piano, microfono, riconoscimento vocale, Health Services, sveglie e timer). Per ogni fatto importante
  metti la fonte (link) e la data. Quando una cosa non si trova o è incerta, scrivilo: non inventare.
- **Fatti del nostro codice solo dal codice**: con percorso e riga. Il Fluid Engine è in `engine/` (solo lettura; la
  skill con le regole è in `engine/skill/fluid-engine/`, in particolare `references/moduli/wear.md` e `wear-sync.md`).
  PampAI è il resto della repo (`core-assistant`, `feature-assistant`, `app`); il piano di PampAI 4.0 è
  `docs/piano-4.0/piano.md`.
- Niente chiavi, niente dati veri.
- L'orologio di Alessio è un **Galaxy Watch** (modello esatto non noto: considera i Galaxy Watch recenti con Wear OS e
  One UI Watch attuali, e dove serve distingui i modelli). Guarda anche il Pixel Watch solo per confronto.

## Agente 1 · La piattaforma → `docs/orologio/fattibilita-piattaforma.md`
Per ogni capacità: **sì / con limiti / no**, perché, e la fonte.
1. **Come si apre l'assistente sull'orologio**: un'app non di Google/Samsung può essere l'assistente predefinito
   dell'orologio (tasto laterale tenuto premuto, «Hey …»)? Quali scorciatoie restano (doppia pressione del tasto sul
   Galaxy Watch, riquadri/Tiles, complicazioni, scorciatoie del quadrante, notifica, attività in corso)?
2. **La voce**: microfono sull'orologio, riconoscimento vocale sull'orologio (`SpeechRecognizer`, `RemoteInput`, quello di
   Samsung), mandare l'audio al telefono in streaming (Data Layer, `ChannelClient`), registrare con lo schermo
   dell'orologio che si spegne.
3. **Scrivere**: tastiere e scrittura a mano sull'orologio, `RemoteInput`, risposte rapide.
4. **Schermo spento**: telefono in tasca con lo schermo spento: l'app del telefono può ricevere la domanda dall'orologio
   (`WearableListenerService`), lavorare (servizio in primo piano, tipi consentiti da Android 14–17) e rispondere? Limiti
   di Android sul telefono (avvii in background, Doze, consumo).
5. **Gli strumenti dell'orologio**: cosa può fare un'app sull'orologio su richiesta del telefono: timer e sveglie
   sull'orologio (intent `AlarmClock`, app Orologio di Samsung), cronometro, salute e allenamenti (Health Services, SDK di
   Samsung Health), posizione, contenuti multimediali, notifiche, non disturbare, torcia, trova il telefono, chiamate e
   messaggi, aprire app dell'orologio. Cosa è riservato al sistema o a Google/Samsung.
6. **Le risposte sull'orologio**: testo, sintesi vocale sull'altoparlante dell'orologio, vibrazione, schede, Tiles,
   complicazioni, notifiche con risposta.
7. **Gemini per orologio** (e Bixby se utile): cosa fa oggi sui Galaxy Watch e cosa può fare che un'app di altri **non**
   potrà mai fare. Questo è il punto di riferimento di Alessio.
8. **Distribuzione**: l'app dell'orologio deve avere lo stesso nome di pacchetto e la stessa firma dell'app del telefono
   per il Data Layer? Come si installa sull'orologio un'app che non viene da Google Play (Alessio pubblica sul suo Pampa
   Store: oggi installa sul telefono; sull'orologio come si fa? adb via Wi-Fi, installazione dal telefono?). Requisiti
   per pubblicare su Play, se mai servisse.
9. **Batteria, privacy e sicurezza** sull'orologio e sul telefono.
10. **Il verdetto**: cosa si può fare bene, cosa con limiti, cosa no; e quanto ci si può avvicinare a Gemini per orologio.

## Agente 2 · L'architettura e la bozza del piano → `docs/orologio/architettura-e-piano.md`
1. **Cosa abbiamo già**: `engine-wear` e `engine-wear-sync` (cosa fanno, con quali API, chi li usa oggi nelle app Pampa:
   cerca nella skill e nel codice dell'engine), e i pezzi di PampAI che servono (l'orchestratore delle domande e gli
   strumenti in `core-assistant`, il pop-up di Aria `PampaiSession`, la dettatura, la politica dello schermo bloccato
   `LockscreenPolicy`, i consumi, «Solo modelli gratuiti», l'ospite `AiAssistHost` per le altre app).
2. **Il disegno**: il telefono fa il lavoro (modello, chiavi, memoria, strumenti del telefono e delle app Pampa);
   l'orologio è la faccia (voce, testo, risposte) e **un ospite di strumenti** (gli strumenti dell'orologio: timer,
   sveglie…). Come passano domanda, audio, risposta in streaming, chiamate agli strumenti dell'orologio e conferme (le
   scritture chiedono conferma, come oggi sul telefono). Cosa succede quando il telefono non è raggiungibile, quando è
   bloccato, quando è senza rete. Sicurezza fra i due (stessa firma, nessun dato ad altre app).
3. **Le richieste all'engine** che servirebbero (P-xx da proporre): moduli, API, componenti Fluid per l'orologio.
4. **La bozza del piano**: sottofasi (nome, cosa fa, grandezza, dipendenze), dalla più piccola che dà già valore (per
   esempio: domanda a voce dall'orologio con risposta, senza strumenti dell'orologio) alla più completa; come si prova
   (emulatore Wear accoppiato, il Galaxy Watch vero); i rischi.
5. **Le domande per Alessio**: le scelte di prodotto, ognuna con le opzioni e la tua raccomandazione.

Lavorate in parallelo e non vi vedete: l'agente 2 scrive le ipotesi sulla piattaforma che fa (per esempio «se il tasto
laterale non si può prendere, si entra da …») così l'orchestratore le confronta con lo studio dell'agente 1.

## Consegna
Il tuo file in `docs/orologio/`, e un messaggio finale con un riassunto di 15 righe: il verdetto di fattibilità (per
l'agente 2: la forma del piano) e le 3 cose più importanti da sapere.
