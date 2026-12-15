# PampAI sull'orologio — i dettagli dal thread dell'engine (15/12/2026)

Le stesse indicazioni date alle altre app Pampa per l'orologio. PampAI è la quarta, dopo ClasseViva Expressive, Fluidify e
FluidWeather. Lo Store lo avvisa l'engine.

## 1. L'installazione col Pampa Store
- **La regola (decisa da Alessio il 15/12):** l'orologio funziona **solo col Pampa Store**. Lo Store fa:
  - la prima installazione, compresa la parte ADB (debug senza fili di Wear OS, abbinamento col codice, connessione);
  - gli aggiornamenti, le versioni, il catalogo e il collegamento con l'orologio.

  L'app **non scrive codice di consegna né di aggiornamento**. Nell'app del telefono, «Installa/Aggiorna sull'orologio»
  apre lo Store con un link diretto.
- **Lo stato:** oggi lo Store non gestisce ancora niente per l'orologio e sta scrivendo il piano. La base è Fluidify:
  - `WatchInstaller` e `WatchAdb`, con libadb e mDNS, sul telefono;
  - `wear/update/*` sull'orologio.

  La strada consigliata è una piccola app «Pampa Store» per Wear OS, installata una volta via ADB, che fa da installer di
  record di tutte le app Pampa per l'orologio.
- **Pacchetto e firma:** l'app dell'orologio ha **lo stesso nome di pacchetto e la stessa firma** (`pampa.jks`) dell'app
  del telefono.
- **Il secondo APK:**
  - va nella release come file a parte, col suo manifest per l'orologio. Fluidify e ClasseViva oggi usano un
    `manifest-wear.json`;
  - **lo schema definitivo del manifest e il link diretto li decide lo Store**: l'engine ce li gira;
  - **non** va nell'indice dello Store come app a parte, se no lo Store prova a installarlo sul telefono.

## 2. `engine-wear` e `engine-wear-sync`
- **Schede:** `engine/skill/fluid-engine/references/moduli/wear.md` e `moduli/wear-sync.md`; firme in `api/wear.md` e
  `api/wear-sync.md`. In `wear.md`:
  - «Aggiungerlo al solo orologio»;
  - la regola del vetro sull'orologio;
  - `FluidWearList` e `FluidWearListRow`;
  - «Tile e complicazioni» (F8.25);
  - always-on e movimento ridotto.
- **`wear-sync` è il ponte:**
  - lo stato pubblicato dal telefono;
  - l'evento dal polso con la ricevuta;
  - l'adattatore per il Data Layer.
- **Nella R39:**
  - `FluidWearToggleRow`, `FluidWearConfirmDialog` e `FluidWearSuccessDialog` (R39-N, consegnato);
  - R39-V, in corso: stato e posizione iniziale di `FluidWearList`, righe su più righe con dettaglio espandibile e
    `selected`, token per lo schermo tondo, bersagli di 48 dp, Tile con stato «scaduto» e destinazione, complicazioni che
    non restano vuote, la riconciliazione di `pullStatuses`, un aiuto per gli scatti Wear tondi nelle prove.

  **Si parte dalla R39.**
- **Chi li usa già:**
  - **ClasseViva Expressive**: la più avanti, con `engine-wear` e `FluidWearDataLayer`;
  - **Fluidify**;
  - FluidWeather, che parte adesso.

  Prima di rifare un pezzo, guardare come l'ha fatto ClasseViva. Se manca qualcosa di comune, è una richiesta all'engine,
  non una copia.

## 3. Le prove
- **Emulatore Wear:** la VM non ha `/dev/kvm`, quindi gli emulatori girano sul PC. Oggi non c'è un emulatore Wear pronto e
  accoppiato: va messo nel piano. Servono:
  - un'immagine Wear OS con Play;
  - un'immagine del telefono con l'app compagna;
  - l'accoppiamento col port forward di adb.

  Le finestre sugli emulatori del PC si chiedono all'engine. L'operatore è Claude primario.
- **Il Galaxy Watch di Alessio:** **una sola prova importante finale**, in una finestra concordata con Alessio e con
  l'engine:
  1. Alessio accende il debug senza fili sull'orologio;
  2. il codice di abbinamento lo vede solo lui: ce lo dà con `request_secret`, mai in chat;
  3. dal PC `adb pair` e poi `adb connect`.

  Valgono le regole dei dispositivi di Alessio:
  - tutto `--user 0`;
  - niente app sue né dati di salute;
  - una cattura prima di ogni tocco;
  - mai il tasto di accensione;
  - ripristino e `adb disconnect` alla fine.

  Il copione lo scriviamo noi e lo mandiamo all'engine prima.

## 4. La pressione lunga del tasto laterale
L'engine non ha una risposta sicura. Le guide Samsung («Impostazioni › Funzioni avanzate › Personalizza tasti»):
- la **doppia pressione** può aprire un'app qualsiasi;
- la **pressione lunga** offre l'assistente fra Bixby e Google/Gemini. Su alcuni modelli c'era anche Alexa, ma per un
  accordo con Samsung.

Niente conferma che un assistente di terzi possa prendersi la pressione lunga sui Galaxy Watch recenti. È **un punto da
verificare sull'orologio vero nella prova finale**: si guarda solo se Aria compare nella lista, **senza cambiare le
impostazioni di Alessio**. Strada sicura nel piano: la doppia pressione, più una complicazione o una Tile.

Fonti:
- https://www.samsung.com/ca/support/mobile-devices/how-to-customize-the-home-key-settings-on-my-samsung-galaxy-watch
- https://digitaltrends.com/mobile/how-to-add-google-assistant-to-samsung-galaxy-watch

## Le richieste all'engine
P-103, P-104 e P-105 sono numeri liberi: si mandano col testo intero quando il piano vero è pronto.

## Avviso sulla dimensione dell'APK di prova per l'orologio (15/12, 22:1x)
`engine-wear` si porta dietro tutte le `material-icons-extended`, tramite `engine-ui` come `api`. Senza R8 e col DEX non
compresso (il default con `minSdk 33`), ClasseViva aveva un `wear-debug.apk` da 102 MB, sopra il tetto di 100 MiB dello Store
di prova. Nella build di prova per l'orologio: **comprimere il DEX** (`packaging { dex { useLegacyPackaging = true } }`) **o
attivare R8**. La correzione vera nell'engine è **CV-13**, nella R40.
