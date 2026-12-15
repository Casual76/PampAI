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
