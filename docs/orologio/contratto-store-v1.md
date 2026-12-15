# Il contratto orologio v1 del Pampa Store (15/12/2026)

Girato dal thread dell'engine così com'è. Vale per ClasseViva Expressive, Fluidify, FluidWeather e PampAI. È stabile, salvo
l'esito della prova di fattibilità O1 dello Store sul Galaxy Watch 7. Il piano completo dello Store è sulla VM, in
`/home/builder/pampa-store-orologio/PIANO-OROLOGIO.md`; nella stessa cartella c'è `analisi-fluidify.md`, l'analisi di
Fluidify e ClasseViva. Le domande sul contratto si mandano al thread dell'engine, che le gira allo Store.

## 1. Il link «Installa/Aggiorna sull'orologio»
`pampastore://watch/<packageName>`, aperto con `Intent.ACTION_VIEW` e `setPackage("com.pampa.store")`
(`com.pampa.store.debug` per le build di prova).
- Se lo Store manca (`ActivityNotFoundException`), si apre la pagina per scaricare lo Store.
- Uno Store vecchio, che non conosce il link, apre la Home.

## 2. L'APK per l'orologio
**Deve:**
- avere lo stesso `applicationId` e la stessa firma dell'app del telefono (le varianti di prova `.debug` vanno con lo Store
  `.debug`);
- essere un APK unico, senza split, con le librerie native anche a 64 bit e allineate a 16 KB;
- dichiarare `<uses-feature android:name="android.hardware.type.watch"/>`;
- avere `<meta-data android:name="com.pampa.store.WEAR_APK" android:value="true"/>` dentro `<application>`;
- avere `targetSdk` ≥ 35 (serve per gli aggiornamenti senza conferma) e `minSdk` ≥ 33;
- avere un `versionCode` sempre crescente fra le build per l'orologio. Il «telefono + 50» di ClasseViva va bene, ma non è
  obbligatorio.

**Non deve:**
- avere codice di consegna o di aggiornamento suo (worker, ricevitori, ADB);
- dichiarare `REQUEST_INSTALL_PACKAGES`. Se arriva da `engine-update`, si toglie con `tools:node="remove"`;
- chiedere o cedere la proprietà degli aggiornamenti.

La capability del Data Layer `pampa_store_wear` è riservata allo Store.

## 3. Il manifest: la sezione `app.wear`
Sta nel `manifest.json` dell'app del telefono: stesso `app.id`, nessuna voce a sé, niente più `manifest-wear.json`. **La
scrive il publisher leggendo l'APK firmato**: non si compila a mano.

```json
"wear": {
  "packageName": "<uguale ad app.packageName>",
  "signers": ["<SHA-256 del certificato>"],
  "stable": { "version": "8.0.1", "versionCode": 2026121051, "minSdk": 33, "targetSdk": 36, "abis": [],
              "releaseTag": "stable-v8.0.1", "apkAsset": "<app>-wear-8.0.1.apk",
              "sizeBytes": 9512345, "sha256": "<64 hex>", "changelog": "…", "releaseDate": "2026-12-10" },
  "beta": { "…": "stessi campi" },
  "history": []
}
```

- L'APK per l'orologio va come asset della **stessa release GitHub** dell'app del telefono.
- I certificati ammessi per ogni pacchetto sono scritti anche nello Store. Se `signers` non coincide, la release è
  rifiutata: ogni nuova app per l'orologio richiede una release dello Store.

## 4. Il passaggio
- Nessuna app toglie la sua consegna finché lo Store non ha superato la prova della migrazione sul Galaxy Watch 7. Dopo,
  una release di passaggio coordinata.
- Fino ad allora:
  - Fluidify tiene la sua consegna;
  - ClasseViva tiene fermi i suoi moduli `:wear-delivery*`;
  - FluidWeather e **PampAI non pubblicano build per l'orologio**.
- Lo Store prende in carico le app già installate al primo aggiornamento, coi dati intatti.

## Per PampAI
- Le build per l'orologio rispettano subito il punto 2.
- Fino alla release di passaggio non si pubblica nessuna build per l'orologio.
- Le build di prova si installano dal PC, nella prova finale.

## Le risposte dello Store (15/12, sera)
1. **La pagina per scaricare lo Store** (il ripiego su `ActivityNotFoundException`): `https://github.com/Casual76/Pampa-store/releases/latest`,
   aperta con `ACTION_VIEW` **senza** `setPackage`. Porta all'ultima stabile; le beta restano fuori.
2. **Le varianti di prova:** nel link va `BuildConfig.APPLICATION_ID`. Il pacchetto dello Store dipende dal tipo di build:
   `com.pampa.store` in release e `com.pampa.store.debug` in debug, per esempio
   `pampastore://watch/dev.pampa.pampai.debug` con `setPackage("com.pampa.store.debug")`. Lo Store di prova riconduce
   `<pacchetto>.debug` alla voce `<pacchetto>` e lavora solo con le varianti `.debug` e con dati di prova locali.
3. **`versionCode`:** lo stesso numero del telefono va bene, e anche «+50». Lo Store confronta i numeri per l'orologio solo
   con altri numeri per l'orologio: ogni nuova build per l'orologio deve avere un numero più alto della precedente.
   L'APK per l'orologio lo riconosce da `uses-feature android.hardware.type.watch` e da `com.pampa.store.WEAR_APK`.

**Le decisioni di Alessio sullo Store per l'orologio:**
- sul polso lo Store fa **gestione e catalogo**: le app si sfogliano e si installano anche dall'orologio;
- **senza telefono**, dopo 7 giorni l'orologio aggiorna da solo le app installate, se l'opzione è attiva e l'orologio è
  in carica su un Wi-Fi senza costi;
- un invio interrotto riparte da zero; gli APK completi e verificati restano;
- le app già installate passano allo Store al primo aggiornamento, con una conferma sul polso e i dati intatti.

Lo Store sta facendo contratto, catalogo, protocollo e il pezzo minimo per la sua prova O1 sul Galaxy Watch 7. Il passaggio
coordinato viene dopo la O1.

## Precisazione sulle build di prova (15/12, sera)
- Lo Store di prova (`com.pampa.store.debug`) riconosce i suffissi `.debug`, `.dev` ed `.e4` e riconduce
  `<pacchetto><suffisso>` alla voce `<pacchetto>`.
- Nel link va `BuildConfig.APPLICATION_ID`: le build release aprono `com.pampa.store`, tutte quelle di prova
  `com.pampa.store.debug`.
- Lo Store chiederà l'impronta SHA-256 del certificato delle build di prova (telefono e orologio): quando l'app per
  l'orologio c'è, la si manda nel thread dello Store. Per PampAI le build di prova sono firmate `pampa.jks`,
  certificato `82573850…25637e43` (`CN=Pampa, O=PampaStore, C=IT`).
- Lo Store release non accetta mai pacchetti con suffisso.

## Contratto v1.1 (15/12, sera): precisazioni, schema invariato
Il testo completo è in `docs/orologio/contratto.md` sul ramo `t3/pampa-store-orologio` dello Store.
- **Dimensione dell'APK per l'orologio:** da 1 byte a **100 MiB** inclusi (104.857.600 byte dopo la firma). Sull'orologio
  niente modello «nano» dentro l'APK.
- **`abis`:** vuoto se non ci sono librerie native; altrimenti solo `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`, con
  almeno una a 64 bit (`arm64-v8a` o `x86_64`).
- **Sempre due APK distinti.** Il telefono rifiuta un APK con anche uno solo dei segni dell'orologio: la feature
  `android.hardware.type.watch` (anche con `required="false"`), `com.pampa.store.WEAR_APK`,
  `com.google.android.wearable.standalone`. L'APK del telefono non ne ha nessuno: niente APK universali. (Controllato il
  15/12: il manifest unito della debug di PampAI `7ff9b9b3` non ne ha.)
- **Repository fisso per pacchetto**, scritto nello Store: per PampAI `Casual76/PampAI`. Una voce con lo stesso pacchetto da
  un altro repository, o duplicata, è rifiutata.
- **Download** solo HTTPS da GitHub, anche dopo ogni redirect.
- **Chiavi:** nessun manifest aggiunge una chiave. In release valgono solo le impronte scritte nello Store, oggi una sola
  per tutte: `825738…37e43` (`pampa.jks`).
- **Lo Store di prova** (`com.pampa.store.debug`):
  - mostra le voci vere solo per guardarle;
  - sull'orologio installa solo le varianti di prova (`.debug`, `.dev`, `.e4`) dal suo catalogo locale
    `watch-catalog.json`, firmate con le impronte di prova che ha ricevuto;
  - non diventa mai installer né proprietario degli aggiornamenti di un pacchetto release.
- **PampAI deve ancora mandare l'impronta del certificato di prova:** quando c'è la build di prova per l'orologio, solo
  l'impronta SHA-256 (mai la chiave né le password) al thread dell'engine, che la gira allo Store. Fino ad allora PampAI
  resta disattivata nello Store di prova.
