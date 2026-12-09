# Contratto `assist_image_edit` / `ScopeImageEdit` (bozza per la R37)

Bozza dell'8/12/2026, scritta dal lato PampAI per il thread del Fluid Engine. Parte dalla proposta di MyCloud Gallery
(8/12), che Alessio ha approvato come idea. Questa bozza non cambia codice.

> **Stato (9/12/2026 sera): Allegato A della proposta `proposta-r37-ia.md`, richiesta P-32.** Le decisioni di Alessio
> A1–A8 (`decisioni-9-12.md`) sono applicate qui sotto, nel § 9 e nei paragrafi che cambiano. La maschera (A7) è
> descritta per intero nella proposta, P-32 § 3; il provider dei risultati è il pezzo comune P-31; i modelli d'immagine
> in `engine-ai` sono P-33. Dove la proposta dice altro, vale la proposta.

I riferimenti al codice di oggi puntano all'engine adottato da PampAI con la R35
(`D:\t3-worktrees\pampai\f12-6a\engine\`, `ENGINE_VERSION` = `4.0.0-dev`). Il percorso `…/assist/` sta per
`engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/`.

---

## 1. In breve

- Un'app Pampa (per prima MyCloud Gallery) chiede a PampAI di **modificare una foto** con un'istruzione dell'utente:
  «togli la persona sullo sfondo», «rendi il cielo più azzurro».
- L'app manda la foto come **file in sola lettura** e riceve una **copia nuova**, sempre come file. Non riceve mai la
  foto in un `Bundle`.
- Il servizio IA, le chiavi, «Solo modelli gratuiti», il consenso e i consumi stanno **solo in PampAI**. L'app resta
  senza chiavi e senza chiamate a servizi IA.
- Se non c'è un modello adatto, oppure se c'è solo un modello a pagamento e «Solo modelli gratuiti» è acceso, PampAI
  rifiuta **prima di usare la rete**, con un codice chiaro.
- L'originale non si tocca mai. È l'app che salva la copia nuova, accanto all'originale.

## 2. Chi chiama e chi serve

- **Chi chiama**: l'app, con `AiAssistClient`. Nella R37 **MyCloud Gallery e Fluid Keyboard** (A8), con lo scope
  `ScopeImageEdit`. La tastiera manda **solo l'istruzione di testo**, senza maschera: la foto è la copia che tiene nella
  sua cache (un'immagine trovata da Aria, proposta P-35, o una foto scelta dall'utente). Le altre app arriveranno più
  avanti, una alla volta.
- **Chi serve**: PampAI, con `AiAssistHostProvider` e `AiAssistHost`. Il resto (il servizio, le chiavi, i consumi) lo
  mette un nuovo pezzo che PampAI dà all'ospite, come oggi fa per la dettatura con `AiAssistDictationHost`
  (`…/assist/AiAssistDictation.kt:621`).

**Nell'engine (R37):**

| Pezzo | Cosa contiene |
|---|---|
| Protocollo | la capacità `assist_image_edit`; il blocco `imageEdit` nella negoziazione e in `assist_scope`; i quattro metodi del § 3.4; gli eventi; i codici d'errore nuovi; i testi IT/EN in `AiAssistTexts` |
| Policy | `ScopeImageEdit` in `AiAssistPolicy` e nelle voci di MyCloud Gallery e di Fluid Keyboard (A8) |
| Cliente (app) | `AiAssistClient.editImage(...)`, `imageEditStatus`, `cancelImageEdit`, `releaseImageEdit`; un `Flow<AiAssistImageEditProgress>`; la lettura del risultato con il controllo dell'impronta |
| Ospite (PampAI) | il cancello del file in arrivo (tetti durante la lettura, formato letto dai primi byte, pixel letti dall'intestazione); il provider dei risultati `<pampai>.ai.result`; le scadenze e la pulizia |
| Tipi per PampAI | l'interfaccia `AiAssistImageEditor` (il servizio), `AiAssistImageEdit` (la richiesta già controllata), `AiAssistImageResult`, `AiAssistImageTemps` |
| `engine-ai` | il tipo di modello «immagini» nel catalogo, la chiamata di modifica per Gemini e OpenRouter, la guardia «Solo gratuiti» per le immagini (§ 5) |
| Prove | `FakeAiAssistImageEditor` in `testFixtures`, accanto a `FakeAiAssistTranscriber` (`engine-ai-bridge/src/testFixtures/.../testing/AiAssistHostFixtures.kt:47`), e le prove del § 10 |

**In PampAI:** l'implementazione di `AiAssistImageEditor` (sceglie il modello, controlla il modello effettivo prima
dell'invio, scrive i consumi), il foglio del consenso, le impostazioni, la riga in «Dalle app», le cartelle temporanee
e la loro pulizia all'avvio, il comportamento nella variante di prova (§ 6 e § 8).

**Nell'app:** tutta l'esperienza (§ 7).

## 3. Il protocollo

### 3.1 Dove sta: una capacità dentro il protocollo 5

Oggi i protocolli sono il 3, il 4 e il 5 (`…/assist/AiAssistProtocol.kt:45,48,51`). Le cose nuove si aggiungono come
**capacità negoziate**, senza un numero nuovo. La dettatura per esempio è `assist_dictate` dentro il 5, con il blocco
`dictate.version` (`AiAssistProtocol.kt:63`, `:225`). L'import è `assist_import`, con `import.version`
(`AiAssistProtocol.kt:54`, `:226`).

La modifica delle foto segue la dettatura:

- capacità **`assist_image_edit`** (`CAP_IMAGE_EDIT`), offerta **solo con il 5** e solo con `assist_history` concordata,
  come `CAP_DICTATE` (`AiAssistProtocol.kt:220`). Il meta-data `ASSIST_HOST` resta `5`;
- nella risposta di `negotiate`, il blocco `"imageEdit": {"version": 1}`. Il cliente lo usa solo se conosce la
  versione (`KnownVersions`), come fa `Agreement.dictate` (`AiAssistProtocol.kt:251–252`);
- `negotiate(...)` riceve un parametro in più, `imageEdit: Boolean`, che l'ospite mette a vero solo se PampAI gli ha
  dato l'`AiAssistImageEditHost`. Senza, la capacità non si offre;
- `CAPABILITIES_ALL` (`AiAssistProtocol.kt:82`) aggiunge `CAP_IMAGE_EDIT`;
- un PampAI vecchio non offre la capacità. Il cliente allora **non crea l'indirizzo della foto** e chiude subito con
  `needs_update` e `needs = [image_edit]` (nuova costante `NeedsImageEdit`, come `NeedsDictate` in
  `…/assist/AiAssistModel.kt:569`).

### 3.2 Lo scope `ScopeImageEdit`

- La costante è `ScopeImageEdit = "image_edit"` in `AiAssistPolicy`, accanto a `ScopeFile` e `ScopeImport`
  (`…/assist/AiAssistPolicy.kt:65`, `:123` della R36; rilievo R-20: tutte le righe di questo paragrafo sono della R36).
- **Non entra in `AllScopes`** (`AiAssistPolicy.kt:129`). Si concede app per app, come `ScopeFile`.
- **Di serie va a MyCloud Gallery e a Fluid Keyboard** (A8). Nella R36 la galleria ha `Answering + ScopeFile`
  (`AiAssistPolicy.kt:156` della R36) e passerebbe a `Answering + ScopeFile + ScopeImageEdit`; la tastiera
  (`AiAssistPolicy.kt:162` della R36) aggiunge `ScopeImageEdit` ai suoi ambiti. La `.debug` vale solo con un PampAI di
  sviluppo, come per le altre app (`AiAssistPolicy.kt:17`, `:137`).
- `scopeFor(kind)` (`AiAssistPolicy.kt:132`) non cambia: la modifica delle foto non è un compito di `assist_ask`, ha
  i suoi metodi. L'ospite controlla `policy.allows(pkg, ScopeImageEdit)` direttamente in `image_edit` e in
  `assist_scope`.

### 3.3 `assist_scope`: cosa vede l'app prima di mostrare il tasto

Con lo scope e la capacità concordata, la risposta di `assist_scope` (oggi `AiAssistProtocol.kt:286–316`) aggiunge
il blocco `imageEdit`:

```json
"imageEdit": {
  "version": 1,
  "ready": true,
  "reason": null,
  "consent": "ask",
  "input":  {"types": ["image/jpeg","image/png","image/webp","image/heic","image/heif"],
             "maxBytes": 20971520, "maxPixels": 50000000},
  "output": {"types": ["image/png","image/jpeg"], "maxBytes": 20971520, "longSide": 2048},
  "mask": {"accepted": true, "native": false, "maxBytes": 4194304},
  "cost": "paid",
  "service": "Gemini",
  "model": "Nano Banana 3",
  "phases": {"transferMillis": 60000, "editMillis": 120000, "deliverMillis": 3600000}
}
```

- `ready` è falso, con un `reason` già nella lingua di `lang`, quando non c'è un modello che modifica le foto, oppure
  quando «Solo gratuiti» è acceso e non c'è un modello gratuito. L'app **spegne il tasto** e mostra il motivo, senza
  mandare la foto.
- `consent` dice se manca il sì dell'utente per questa app: `ask`, `allowed` o `denied`, con gli stessi valori di
  `consentId` (`AiAssistProtocol.kt:786`).
- `cost` vale `free`, `paid` o `unknown`, ed è quello del modello che PampAI userebbe **adesso**. L'app può scrivere
  «Può costare» accanto al tasto. Una richiesta `unknown` si tratta come `paid`.
- `service` è il nome del servizio, da mostrare all'utente («La foto va a Gemini»). Non c'è mai il nome della chiave.
- `longSide` è il lato lungo massimo che il modello restituisce. L'app lo dice **prima**: «La copia sarà più
  piccola dell'originale».
- `model` è il nome da mostrare del modello scelto in «Modelli» (A1).
- `mask`: la maschera **si accetta sempre** nella versione 1 (A7). `native` dice se il modello scelto adesso la usa da
  sé; altrimenti PampAI ritaglia e ricompone (proposta, P-32 § 3). L'app la manda sempre uguale.
- **Il 9/12 nessun modello che modifica foto è gratuito** (§ 5.1): con «Solo gratuiti» acceso `ready` è falso, con il
  motivo.

### 3.4 I metodi

Quattro metodi nuovi in `AiAssistHostProvider.call` (`…/assist/AiAssistHostProvider.kt:61–84`), **dopo lo stesso
cancello**: firma, pacchetto dato dal sistema, tabella, blocco, consenso (`AiAssistHostProvider.kt:33–41`, `:63–64`).

| Metodo | Cosa fa | Somiglia a |
|---|---|---|
| `image_edit` | parte la modifica, con il canale di ritorno (`callback`) e il gettone (`token`) | `dictate` |
| `image_edit_status` | lo stato da un `opId` **o da `{resultId, itemId}`** (le modifiche di quell'immagine per quel pacchetto: la tastiera le ritrova anche se è morta prima di `edit_started`), per riagganciarsi dopo una morte dell'app o di PampAI; a modifica finita **riconsegna il risultato con un permesso nuovo**, per tutta la sua ora (proposta P-31a, P-35 § 6) | `dictate_status` |
| `image_edit_cancel` | annulla, anche prima che PampAI l'abbia presa | `dictate_cancel` |
| `image_edit_release` | l'app ha copiato il risultato: PampAI toglie il permesso e cancella il file | nuovo |

**La modifica avviata da Aria per la tastiera** (proposta P-35 § 6; V2-3, V3-12) non passa da `image_edit` dell'app: la
avvia PampAI con l'ingresso dell'ospite `AiAssistHost.startImageEditFor(caller, source, instruction, origin, touched)`,
da un'immagine che tiene già. Usa gli stessi controlli, gli stessi eventi e `image_edit_status`. Il suo `opId` è
**derivato** da pacchetto, `sendId` della domanda, `resultId` e `itemId`: la stessa domanda rimandata dà
`duplicate: true`, una domanda nuova con la stessa frase dà una modifica nuova.

### 3.5 La richiesta (`image_edit`)

```json
{"protocol": 5, "opId": "k3J…22 caratteri", "history": "none", "lang": "it", "untrusted": false,
 "imageEdit": {
   "instruction": "togli la persona sullo sfondo",
   "image": {"uri": "content://dev.pampa.mycloudgallery.ai.attach/f/<gettone>",
             "mime": "image/jpeg", "size": 4183022, "width": 4000, "height": 3000},
   "output": {"mime": "same"}
 }}
```

- **`opId`**: l'identificativo della richiesta, scelto dall'app. Sono 128 bit a caso, al massimo `MaxIdChars` = 64
  caratteri (`AiAssistProtocol.kt:705`). Serve per i doppioni, per lo stato e per l'annullamento, come nella
  dettatura. Un secondo `image_edit` con lo stesso `opId` non fa un lavoro nuovo: torna
  `{requestId, opId, duplicate: true}`, oppure lo stato dalla ricevuta.
- **`history`**: sempre `"none"`. La foto e l'istruzione non vanno in una chat. Della storia si occupa il § 8.
- **`lang`**: la lingua dei messaggi (BCP-47). Se manca, vale la lingua del telefono, come nella dettatura
  (`…/assist/AiAssistDictationWire.kt:102–103`).
- **`instruction`**: il testo dell'utente, da 1 a 1.000 caratteri, ripulito dai caratteri di controllo. Se è vuoto o
  troppo lungo, la risposta è `too_large` (o `failed` se vuoto), prima di leggere la foto.
- **`image`**: un indirizzo usa e getta dell'app. È **esattamente** quello dei file di F9.13:
  - l'app lo crea con `AiAssistAttachments.offer(context, source, readerPackage, readerUid)`
    (`…/assist/AiAssistAttachment.kt:387`);
  - il provider è `<app>.ai.attach`, non esportato, con `grantUriPermissions="true"`
    (`AiAssistAttachment.kt:419–430`);
  - c'è un gettone a caso per ogni file e il permesso di **sola lettura** va al solo pacchetto di PampAI
    (`AiAssistAttachment.kt:113–122`, `:356–357`);
  - si legge una volta sola, con le scadenze `fileOpenMillis` e `fileStallMillis` (`…/assist/AiAssistHost.kt:66–67`).

  PampAI lo apre con `AiAssistContentFileReader` (`AiAssistHostProvider.kt:231–245`). Prima controlla che il
  proprietario del provider sia proprio l'app che chiama (`providerOwner`, `:235`). Poi legge con il descrittore e alla fine
  chiama `checkError`.
  - `size` è il peso dichiarato. Se ne arrivano di più o di meno, la risposta è `file_changed`.
  - `width` e `height` sono dichiarati. PampAI però li **rilegge dall'intestazione**: non si fida di quelli dichiarati.
- **`output.mime`**: `"same"` (di serie), `"image/jpeg"` o `"image/png"`. Con `same`, una foto HEIC torna come JPEG,
  perché l'HEIC in uscita non è richiesto.
- **`mask`** (**nella versione 1**, A7): un secondo indirizzo `{"uri", "mime": "image/png", "size", "width",
  "height", "origin"}`, offerto come la foto. PNG a 8 bit: un pixel ≥ 128 (bianco) è da cambiare. Le coordinate sono
  quelle della foto come si vede (orientamento EXIF applicato). Al più 4 MiB. Formato, regole e uso con i modelli che
  non la sostengono (ritaglio e ricomposizione): proposta, P-32 § 3. La tastiera non la manda (A8).
- **`untrusted`**: lo stesso campo e lo stesso significato di oggi (`AiAssistProtocol.kt:644–647`), con la capacità
  `assist_untrusted`. Vero quando l'istruzione **non** l'ha scritta l'utente in quel momento: per esempio un
  suggerimento automatico, o un testo arrivato da una foto condivisa. Cosa cambia:
  - la modifica delle foto **non monta mai strumenti**, fidata o no: il modello riceve solo la foto e l'istruzione;
  - con `untrusted` vero, PampAI chiede la conferma **ogni volta** (§ 6.2) e l'istruzione va al modello dentro il
    recinto `<request-…>`, come le domande non fidate di oggi (`AssistExecutor.kt:592`).

**La risposta immediata** è `{requestId, opId}` più il gettone nel `Bundle`, come per `dictate`
(`AiAssistHostProvider.kt:120–130`). Altrimenti torna `{error}` con un codice del § 3.8. Tutti i controlli che non
hanno bisogno della foto vengono **prima** di aprire l'indirizzo:

1. tabella e scope (`not_authorized`);
2. consenso (`consent_required`);
3. capacità e versione (`needs_update`);
4. PampAI pronta (`not_ready`);
5. modello disponibile (`image_no_model`);
6. «Solo gratuiti» (`image_free_only`);
7. limiti (`busy`, `limit_reached`);
8. istruzione e tipo dichiarato (`too_large`, `file_unsupported`);
9. peso dichiarato (`file_too_large`).

### 3.6 Gli stati intermedi (eventi sul canale di ritorno)

Gli eventi usano lo stesso formato di oggi: `seq`, invii a senso unico, `CODE_EVENTS`
(`AiAssistProtocol.kt:119–120`). Si ricompongono come fa `AiAssistDictationAssembler`
(`AiAssistDictationWire.kt:263–329`).

| Evento | Quando | Campi |
|---|---|---|
| `phase` `accepted` | PampAI ha preso la richiesta | — |
| `phase` `receiving` | PampAI legge foto e maschera **subito dopo l'accettazione** (rilievo R-2: l'indirizzo dell'app scade 60 s dopo il permesso) | — |
| `image` `received` | la foto è arrivata e controllata (copia locale: non ha ancora lasciato il telefono) | `bytes`, `width`, `height` |
| `confirm` `waiting` / `done` | PampAI aspetta il sì dell'utente (§ 6.2), con la sua attesa propria. Intanto il tempo della richiesta è fermo (`confirmMillis` in `AiAssistHost.kt:75`) | `remainingMillis`, `confirmRemainingMillis` |
| `phase` `queued` | c'è già un'altra modifica in corso (§ 4): la richiesta aspetta il suo turno **dopo il sì** | `position` |
| `phase` `editing` | il servizio sta per essere chiamato. **Da qui la richiesta può essere costata** | `spent: true` |
| `image` `deleted` | PampAI ha cancellato la sua copia della foto in arrivo | — |
| `phase` `delivering` | il risultato è pronto da leggere | — |
| `done` | fine, con il risultato (§ 3.7) | |
| `failed` | fine con un errore | `code`, `phase`, `accepted`, `spent`, `retryAfterMillis`, `reason` |

### 3.7 Il ritorno

```json
{"type": "done", "seq": 9,
 "result": {"uri": "content://dev.pampa.pampai.ai.result/r/<gettone>",
            "mime": "image/png", "bytes": 3120044, "width": 2048, "height": 1536,
            "sha256": "9f2c…64 esadecimali", "expiresInMillis": 3600000},
 "text": "Ho tolto la persona e ricostruito il muro dietro.",
 "receipt": {"service": "Gemini", "model": "…", "cost": "free", "spent": true}}
```

- **Il file nuovo sta in PampAI**, nel provider nuovo `<pampai>.ai.result`: non esportato, con
  `grantUriPermissions="true"` e un gettone a caso. Il permesso di **sola lettura** va al **solo pacchetto che ha
  chiesto**, verificato dal sistema. L'idea viene da `AiAssistAttachmentRegistry` girato al contrario (qui scrive
  PampAI e legge l'app), ma **non basta esporlo** (rilievo S-29): il registro di oggi copia una sorgente su una pipe,
  una volta, con i gettoni solo in memoria e `query` a `null`. Qui servono un file vero, le aperture ripetute del modo
  `ttl`, `getType` e `query`: è un **componente nuovo**, P-31a della proposta. Il `FileProvider` di AndroidX non serve.
- **Formato**: PNG o JPEG, come chiesto in `output.mime`. **Nessun EXIF**: PampAI ricodifica sempre l'immagine.
- **Dimensioni**: quelle vere del file, rilette da PampAI. Senza maschera possono essere più piccole dell'originale;
  **con la maschera sono quelle dell'originale** (la ricomposizione, proposta P-32 § 3). La ricevuta dice
  `"mask": "native" | "composited" | null`.
- **Il provider dei risultati** è il pezzo comune P-31 della proposta (anche per le immagini di P-35 e la trascrizione):
  quello che segue ne è il caso «una lettura» (`once`).
- **`sha256`**: l'impronta dei byte scritti. Il cliente dell'engine la ricalcola mentre legge. Se non coincide, il
  risultato si scarta con `file_changed` e l'app non lo salva.
- **`text`**: una frase del modello, facoltativa, ripulita dalle chiavi (`AiAssistRedaction`) e lunga al massimo
  2.000 caratteri.
- **`receipt`**: il servizio, il modello, `cost` (`free`, `paid` o `unknown`) e `spent`. Non contiene mai cifre di
  spesa. Le cifre stanno in PampAI (§ 8).
- **Leggibile fino al rilascio** (verifica del giro 3, V3-3; modo `ttl` di P-31a): lo stesso pacchetto può riaprire il
  file finché non chiama `image_edit_release`, anche dopo una lettura finita male, con lo SHA-256 come controllo; poi
  l'app chiama `image_edit_release`. Il permesso e il file spariscono alla prima di queste cose: `release`,
  `expiresInMillis` (**1 ora**: la modifica è pagata; rilievo S-3),
  revoca del consenso, `image_edit_cancel`. **La morte dell'app non cancella** (rilievi R-1, S-2): dopo `accepted` la
  modifica va avanti, come oggi una dettatura presa (`AiAssistHost.callerGone`, `AiAssistHost.kt:493–498` della R36), e
  `image_edit_status` riconsegna il risultato quando l'app torna. Solo prima di `accepted` la morte dell'app chiude
  tutto (niente letto, niente speso).
- **Nessun byte di immagine passa mai in un `Bundle` o in un evento.** Il buffer di Binder è di 1 MB per processo
  (`AiAssistHost.kt:26`).

### 3.8 Gli errori

**Si riusano i codici di oggi** (`…/assist/AiAssistModel.kt:471–548`):

| Caso | Codice |
|---|---|
| app fuori tabella o senza scope, app rifiutata o bloccata | `not_authorized` |
| manca il sì per l'app o per le foto | `consent_required`, con `needs = [app]`, `[image_edit]` o `[app, image_edit]` (un foglio solo) |
| PampAI senza la capacità | `needs_update`, con `needs = [image_edit]` |
| PampAI non pronta (avvio dei dati, PA-22; nessuna chiave) | `not_ready` |
| troppe richieste insieme o in coda | `busy` |
| troppe al minuto o nel giorno, oppure tetto del servizio | `limit_reached`, con `retryAfterMillis` |
| istruzione troppo lunga | `too_large` |
| formato non ammesso (anche dai primi byte), maschera illeggibile o di misura sbagliata (`reason`: `mask`, `mask_size`) | `file_unsupported` |
| maschera vuota (nessun pixel da cambiare), prima di chiamare il servizio | `failed`, `reason: "mask_empty"` |
| oltre i byte o i pixel | `file_too_large`, con `maxBytes` |
| indirizzo scaduto, tubo con un errore | `file_unreadable` |
| byte diversi dal dichiarato, impronta del risultato sbagliata | `file_changed` |
| foto nascosta o nella cassaforte | `file_sensitive`: l'engine la rifiuta **nell'app**, prima di creare l'indirizzo (`AiAssistAttachment.kt:34`, `:72–73`, `:162`) |
| annullata dall'utente | `cancelled` |
| tempo scaduto | `timeout` |
| PampAI riavviata a metà | `interrupted` |
| tutto il resto | `failed` |

**Codici nuovi**, da mettere in `AiAssistError` con un loro gruppo `ImageEditCodes` dentro `Codes`:

| Codice | Quando | `retryable` |
|---|---|---|
| `image_no_model` | nessun servizio configurato in PampAI sa modificare le foto | no |
| `image_free_only` | «Solo modelli gratuiti» è acceso e non c'è un modello gratuito che modifica foto. **Sempre prima della rete** | no |
| `image_refused` | il servizio ha rifiutato la richiesta per le sue regole sui contenuti. Il motivo del servizio **non** si inoltra | no |
| `image_no_result` | il servizio ha risposto solo con testo, senza immagine | sì |

Serve un codice a parte per «Solo gratuiti». Oggi in PampAI il rifiuto di «Solo gratuiti» esce come `not_ready`
(`core-assistant/.../assist/AssistExecutor.kt:429,434`), e per le domande di testo va bene. Per le foto invece l'app
deve poter dire la cosa giusta: «Con "Solo modelli gratuiti" acceso nessun servizio può modificare le foto. Puoi
cambiarlo in PampAI». Con `not_ready` direbbe solo «Apri PampAI».

## 4. Limiti

| Cosa | Valore proposto | Perché |
|---|---|---|
| Byte in ingresso | **20 MiB** | Sta sotto i 25 MiB dei file di oggi (`…/assist/AiAssistFiles.kt:97`). Una foto da 50 MP in JPEG ci sta |
| Pixel in ingresso | **50 MP**, lato lungo al massimo 12.000 px | Serve per decodificare senza esaurire la memoria. PampAI poi riduce l'immagine a quello che il modello accetta (di solito 2.048 px sul lato lungo) |
| Formati in ingresso | JPEG, PNG, WebP, HEIC, HEIF | Sono i MIME immagine che l'engine conosce già (`…/assist/AiAssistFileTypes.kt:12–16`). PampAI converte HEIC e HEIF in JPEG prima del servizio. Niente GIF animate, RAW o video |
| Byte in uscita | **20 MiB**. Un PNG che li supererebbe esce in JPEG qualità 95, con `recompressed: true` nella ricevuta: mai un rifiuto dopo la spesa (rilievo S-16, proposta P-32 § 8) | |
| Pixel in uscita | quelli del modello (`longSide` in `assist_scope`) | |
| Formati in uscita | PNG, JPEG | |
| Modifiche in corso | **1 per app, 1 in tutto**, preso **dopo il sì** (rilievo S-21); **in coda** al massimo 1 per app e 2 in tutto, per non più di 60 s di attesa contati da dopo il sì; oltre, `busy` | Una modifica costa e dura decine di secondi. I limiti di oggi (2 per app, 4 in tutto: `AiAssistHost.kt:59–60`) restano per le domande e **contano anche le modifiche in corso** |
| Partenze | **6 al minuto per app** | I 30 al minuto di oggi (`AiAssistHost.kt:61`, `:1890`) vanno bene per il testo, non per immagini che possono costare |
| Tetto del giorno | **30 modifiche al giorno per app**, che l'utente può cambiare in PampAI | Freno contro un'app che gira a vuoto |
| Tempi | trasferimento 60 s (come `dictateTransferMillis`, `AiAssistHost.kt:71`); modifica 120 s (`maxTimeoutMillis`, `AiAssistHost.kt:63`); consegna **1 ora** (la modifica è pagata: il risultato resta finché l'app non torna a prenderlo, proposta P-31a); attese del sì 120 s in tutto (`confirmMillis`) | Fasi separate, come nella dettatura |
| Ricevute senza contenuto | 24 ore (come `dictateReceiptMillis`, `AiAssistHost.kt:74`) | Per i doppioni dopo un riavvio |

I numeri vanno in `AiAssistLimits` con nomi propri (`imageEditMaxBytes`, `imageEditMaxPixels`, `imageEditPerMinute`,
`imageEditPerDay`, `imageEditTransferMillis`, `imageEditMillis`, `imageEditDeliverMillis`), così PampAI e le prove
possono cambiarli.

**Pulizia dei file temporanei:**

- **In PampAI**: la foto in arrivo in `noBackupFilesDir/image-edit/in`, con nomi a caso, come
  `DirectoryAiAssistAudioTemps` (`…/assist/AiAssistDictation.kt:562`); il risultato in `noBackupFilesDir/results/edit/`,
  la cartella del provider dei risultati (proposta P-31a; prima qui c'era `image-edit/out`).
  - La foto in arrivo si cancella **appena il servizio risponde**, sia per una risposta buona sia per un errore
    (evento `image deleted`).
  - Il risultato si cancella con `release`, alla scadenza (1 ora) o con l'annullamento; **non** alla morte dell'app
    (§ 3.7).
  - All'avvio di PampAI si svuota `image-edit/in`; in `results/edit/` **si tolgono solo** le voci scadute, quelle senza
    file e i file senza voce: l'indice delle modifiche e le loro ricevute sono durevoli (proposta P-31a, verifica del
    giro 2, V2-2). Una modifica finita resta riconsegnabile per la sua ora anche dopo un riavvio di PampAI.
  - Dopo il sì e il posto, `editing` e la scrittura del risultato girano in un lavoro WorkManager accelerato, che tiene
    vivo PampAI anche se l'app muore (P-31a). Il lavoro si accoda con `DROP_WORK_REQUEST` **prima di ogni spesa**: se
    Android non lo fa partire entro 10 s, la richiesta finisce `busy` con `spent: false` (V3-2). È unico per `opId`
    (`KEEP`), senza ripetizioni; la ricevuta passa a `editing` **prima** della rete, e un lavoratore rilanciato da
    WorkManager che la trova in `editing` chiude `interrupted` **senza richiamare il servizio** (`Result.failure()`,
    V3-1). Se PampAI viene chiusa durante `editing`, l'esito è `interrupted` con `spent: true`.
  - **Niente copie altrove**: nessuna cache del servizio, nessun file nella storia.
- **Nell'app**: l'indirizzo dell'originale si chiude da solo dopo la lettura (`AiAssistAttachmentHandle.close`,
  `AiAssistAttachment.kt:81`, `:93`). La copia del risultato vive nella cache dell'app solo finché l'utente non sceglie
  «Salva» o «Scarta». Se l'utente esce o blocca l'app, si cancella.

## 5. I modelli

### 5.1 Cosa c'è oggi in `engine-ai`: niente per le immagini in uscita

Ho cercato in tutti i provider (`engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/`):

- `ChatProvider` ha solo `complete`, `stream`, `listModels` e `transcribe` (`provider/Model.kt:290–299`). Non c'è
  nessuna chiamata che restituisca un'immagine.
- Le immagini esistono **solo in ingresso**: `ContentPart.Image` diventa `inlineData` per Gemini
  (`provider/GeminiProvider.kt:347–363`) e `image_url` per i compatibili OpenAI (`provider/OpenAiCompatCodec.kt:92–93`).
- Il catalogo **scarta di proposito** i modelli d'immagine:
  - Gemini: `"imagen"` e `"image"` in `geminiNotChat`;
  - OpenRouter: `"imagen"` e `"image"` in `openRouterNotChat` (`provider/ModelCatalog.kt:20–21`);
  - OpenRouter: ogni modello che non ha `text` fra le uscite (`ModelCatalog.kt:134`).
- `ModelKind` è soltanto `CHAT`, `STT` o `OTHER` (`provider/Model.kt:254`).
- Groq non ha modelli che generano o modificano immagini.

Quindi **oggi PampAI non può modificare una foto con nessun servizio**. Prima della R37 la risposta corretta sarebbe
`image_no_model`.

**I cataloghi del 9/12/2026** (verificati per la proposta, § 5):

- OpenRouter ha **78 modelli con uscita immagine** (`/api/v1/models?output_modalities=image`); **nessuno è `:free`**, e
  alcuni accettano solo testo in ingresso (non possono modificare una foto). Il listino usa voci nuove: `image_output`,
  `image_token`, `image`, `web_search`, e `-1` per i prezzi variabili;
- Gemini: i modelli d'immagine documentati sono `gemini-nano-banana-3`, `gemini-nano-banana-2.1`,
  `gemini-3.1-flash-lite-image`, `gemini-3.1-flash-image`, `gemini-3-pro-image` e `gemini-2.5-flash-image` (vecchio).
  **Nessun livello gratuito per l'uscita immagini.** La maschera nativa c'è solo su `gemini-nano-banana-3` (API
  `v1beta`, PNG a due valori, bianco = da cambiare).

Il «fatto» di `decisioni-9-12.md` («OpenRouter ha alcuni modelli `:free` che modificano immagini») **il 9/12 non è
vero**. Con «Solo gratuiti» acceso la modifica resta spenta con il suo motivo: **deciso da Alessio il 9/12** (E2 in
`decisioni-9-12.md`), nessuna eccezione per le foto.

### 5.2 Cosa va aggiunto

1. **Catalogo**: un nuovo `ModelKind.IMAGE` e un elenco `image` in `ModelCatalogue`, riempiti con:
   - Gemini: i modelli con `image` nel nome che hanno `generateContent` (oggi vengono scartati);
   - OpenRouter: i modelli con `image` in `architecture.output_modalities` **e** in `input_modalities`. Il prezzo va
     letto anche dal campo `pricing.image` e dalle altre voci del listino.
2. **La chiamata**: un'interfaccia nuova `ImageEditProvider.editImage(image: ByteArray, mime, instruction,
   options): ImageEditResult`, con i byte, il MIME, il testo e i gettoni. In alternativa, un metodo di `ChatProvider`
   con un'implementazione di serie che lancia «non sostenuto».
   - Gemini: `generateContent` con `generationConfig.responseModalities = ["TEXT","IMAGE"]`; l'immagine torna come
     `inlineData`.
   - OpenRouter: `chat/completions` con `modalities: ["image","text"]`; l'immagine torna in `message.images[]` come
     data URL.
   - Questi formati vanno **controllati sulla documentazione del momento** dal thread dell'engine. Questa bozza non li
     garantisce.
3. **La guardia «Solo gratuiti» per le immagini**: `AiFreeOnly.isFreeImage(model, catalogue)` e un controllo in
   `FreeOnlyChatProvider` (`provider/ProviderFactory.kt:136–175`) gemello di quello sulla trascrizione (`:158–160`).
   Il modello è gratuito solo se **tutte** le voci del prezzo sono a zero, anche `image` e `request`. Un prezzo
   assente conta come «non si sa» e quindi come **a pagamento**.
4. **Un punto da correggere**: oggi «Solo gratuiti» vale solo per OpenRouter, perché «Groq e Gemini sono gratuiti fino
   al tetto del giorno della chiave» (`keys/AiModelStyle.kt:270`, `:293`). **Per le immagini questo non è sicuro.** I
   modelli d'immagine di Gemini possono non avere un livello gratuito, e con una chiave legata alla fatturazione la
   chiamata si paga. Per questo, per le immagini, la guardia deve valere **anche per Gemini**: è gratuito solo un
   modello in un **elenco esplicito** di modelli d'immagine confermati gratuiti (`AiDefaults`, rivisto a mano). Con
   l'elenco vuoto, la risposta è `image_free_only`.
5. **Consumi**: `AiUsageEvent` con un `tier` (o `kind`) nuovo, `IMAGE_EDIT`, così `usage_events.kind` li distingue
   (`core-assistant/.../assist/AssistUsage.kt:37`). `CostTable` impara il prezzo per immagine.

### 5.3 Con «Solo modelli gratuiti» acceso (di serie)

- Il controllo è doppio. Si fa **prima della rete**, in `assist_scope` (`ready: false`) e in `image_edit` (rifiuto
  immediato `image_free_only`). Si rifà **subito prima dell'invio** sul modello effettivo, come chiede PA-06
  (`docs/piano-4.0/piano.md:157`), con `FreeOnlyGuard.blocksAttempt` (`core-assistant/.../runtime/FreeOnly.kt:170–176`)
  allargato alle immagini.
- **Non c'è mai una riserva a pagamento**, nemmeno dopo un 429 del modello gratuito: in quel caso la risposta è
  `limit_reached`.
- Se oggi non esiste un modello gratuito che modifica foto, la funzione **resta spenta con un motivo chiaro**. Questo
  è il comportamento giusto, non un guasto da aggirare.

## 6. Sicurezza e privacy

### 6.1 Consenso per app

- Vale il sì per l'app che c'è già (F9.1b, `needs = [app]`).
- In più serve un **sì per le foto** (`needs = [image_edit]`), registrato in `AiAssistConsentStore` come quello della
  pagina e dei file (`…/assist/AiAssistConsent.kt`). La prima volta arriva un foglio solo con tutti e due.
- Il foglio di PampAI dice:
  - quale servizio vede la foto;
  - che la foto lascia il telefono;
  - che il servizio può avere le sue regole di conservazione;
  - se può costare;
  - che PampAI non tiene la foto.
- Una revoca in «App che usano PampAI» **ferma subito** le modifiche in corso, cancella i file e toglie i permessi.
  Oggi `setAppConsent` ferma le domande dell'app con `not_authorized` (`AiAssistHost.kt:241–248`), e `setPageConsent`
  ferma quelle con la pagina con `consent_required` (`:255–258`). Per le foto vale lo stesso: il «no» all'app dà
  `not_authorized`, il «no» solo alle foto dà `consent_required`.

### 6.2 Conferma per azione

La modifica produce un file nuovo, ma **non scrive niente nell'app**: è l'app che salva, dopo il «Salva»
dell'utente. Quindi non è una «scrittura» nel senso di P-02 e PA-24. La foto però lascia il telefono, e la modifica
può costare. **Due regole, decise da Alessio il 9/12, diverse di proposito** (Alessio può uniformarle più avanti):

- **per Fluid Keyboard (H2, verso le 16:30):** dopo il sì all'app (il foglio della tastiera, proposta P-35 § 1), **PampAI
  non chiede più**, nemmeno coi modelli a pagamento («l'utente ha già accettato di pagare»). Chiede solo per **una
  raffica** (più di 3 modifiche in 5 minuti: dalla quarta), per **un contenuto non fidato** (la richiesta `untrusted`, o
  una domanda di Aria «toccata» da un contenuto del web o dal testo del campo, anche un'istruzione che viene da una
  pagina), per **una richiesta non nata da un tocco** (una domanda mandata in «Chiedi ad Aria» o il tasto «Modifica»;
  **senza `origin` esplicito vale `background`**, V2-10) e, per **H4**, la prima volta per un modello dal **prezzo
  sconosciuto**. Vale per tutte le modifiche della tastiera: i seguiti avviati da Aria e il tasto «Modifica». Con un
  prezzo sconosciuto e un tetto in denaro: `price_unknown_with_cap`;
- **per MyCloud Gallery (A2, A3)**, come sotto.

**MyCloud Gallery:**

- **la prima volta per ogni app** c'è il foglio del consenso del § 6.1 (`needs = [image_edit]`);
- dopo, **nessuna conferma in PampAI** per una richiesta fidata con un modello **gratuito**: l'utente ha già
  scritto l'istruzione e toccato «Applica» nell'app;
- **conferma ogni volta in PampAI** (con `AssistConfirmActivity`, `app/src/main/kotlin/dev/pampa/pampai/assist/AssistConfirmActivity.kt:28`,
  e l'evento `confirm`) in tre casi:
  - il modello effettivo è **a pagamento** o di costo `unknown` (possibile solo con «Solo gratuiti» spento);
  - la richiesta è `untrusted`;
  - l'app ha chiesto in **secondo piano** (`AiAssistOrigin`, `…/assist/AiAssistModel.kt:300–304`). È una
    dichiarazione dell'app, di cui ci si fida (stessa firma); per la tastiera vale `foreground` solo per una richiesta
    nata da un tocco dell'utente (rilievo R-15);
- **un'attesa del sì propria**, non quella degli strumenti delle domande (rilievo S-7): il broker delle scritture di oggi
  **rifiuta** in silenzio le richieste non fidate (`AssistConfirmationBroker.kt:126–128`), mentre qui una richiesta
  `untrusted` **chiede sempre**. È il pezzo `AiAssistImageEditHost.confirm`, implementato da PampAI con la sua attività e
  la notifica di riserva. L'attesa avviene **dopo la lettura della foto e prima di prendere il posto** (proposta P-32
  § 7);
- la conferma e la notifica di riserva (`AssistConfirmationBroker.showFallbackNotification`,
  `core-assistant/.../assist/AssistConfirmationBroker.kt:55`) mostrano **solo testo**:
  «MyCloud Gallery vuole modificare una foto con Gemini. Può costare». Niente miniatura e niente istruzione nella
  notifica, che si vede anche a schermo bloccato.

### 6.3 Cosa PampAI non tiene e non scrive

- La foto in arrivo si cancella appena il servizio risponde; il risultato dopo `release` o alla scadenza (§ 4).
- **Niente immagini e niente istruzioni** nei registri (`log`), nella diagnostica, in `usage_events` (solo numeri,
  come oggi: `AssistUsage.kt:15–21`), nelle ricevute senza contenuto, nei `toString` (come
  `AiAssistTranscription.toString`, `AiAssistDictation.kt:523`) e nelle notifiche.
- Gli indirizzi `content://` non vanno mai nei log (SEC-35, `AiAssistAttachment.kt:98–99`).

### 6.4 Foto nascoste, cassaforte, AppLock (lato MyCloud Gallery)

- In MyCloud Gallery **la «cassaforte» delle foto è l'area Nascosti** (`engine-vault` lo usa solo l'engine al suo
  interno): qui le due parole sono sinonimi (rilievo MyCloud Gallery 1).
- **Mai** una foto sotto `HiddenMask` o nei Nascosti. L'app costruisce la sorgente con
  `AiAssistFileSource(sensitive = true)` per ogni elemento nascosto, e l'engine rifiuta con `file_sensitive` **prima
  di creare l'indirizzo** (`AiAssistAttachment.kt:34`, `:162`). In più l'app **non mostra il tasto** su quegli elementi. Se
  `HiddenMask` non si può leggere (fail-closed), la foto conta come nascosta. Il tasto non compare **mai** nel visore
  aperto dai Nascosti (`ViewerRequest.secure`), come «Chiedi ad Aria». Subito prima di `offer()` la foto ripassa da
  `HiddenMask.hiddenAmong`: un errore conta come nascosta, anche per i membri di un gruppo di copie con un nascosto.
- **Se la foto viene nascosta durante la modifica**, l'app chiama `image_edit_cancel` e butta copia e maschera; il
  risultato non si mostra e non si salva.
- Con l'AppLock chiuso l'interfaccia è smontata (`AppLockGate`) e l'app non avvia modifiche. Se il blocco scatta durante
  una modifica: `image_edit_cancel` e cache cancellata. Un `done` che arriva a blocco chiuso si rilascia
  (`image_edit_release`) senza anteprima né salvataggio.
- **L'immagine offerta è già dritta** (rilievi S-25 e MyCloud Gallery 3): rotazione applicata ai pixel, `Orientation`
  = 1 o assente, ricodificata **senza EXIF, XMP né GPS**; `width` e `height` sono quelli della copia dritta e la maschera
  è nelle stesse coordinate. **La posizione si toglie sempre** per questa funzione, anche con «Rimuovi la posizione»
  spento; se non si riesce, l'app non manda niente (fail-closed). PampAI ricodifica comunque e, se arriva un
  `Orientation`, lo applica prima di usare la maschera. Sono due cinture.
- Ultra HDR e HEIC tornano JPEG o PNG **SDR** (si perde il gainmap): l'app lo dice prima di «Applica».

### 6.5 Consumi per app

Ogni chiamata al servizio scrive una riga in `usage_events` con:

- `callerApp` = il pacchetto verificato dal sistema (`AssistUsage.sink(callerApp)`, `AssistUsage.kt:25`);
- `kind = IMAGE_EDIT`;
- costo stimato e durata.

Un rifiuto prima della rete non scrive niente. La pagina dei consumi mostra le modifiche per app.

### 6.6 Variante di prova (PA-24, D7)

PA-24 spegne le scritture **verso le app vere** (`core-assistant/.../bridge/ProvaWrites.kt:4–17`). La modifica
delle foto non scrive nell'app: restituisce un file che l'app salva da sé. Quindi PA-24, alla lettera, non la tocca.

**Deciso da Alessio il 9/12 (A6): nella PampAI di prova la modifica funziona come nella PampAI vera**, con le stesse
impostazioni (anche «Solo gratuiti» come l'ha messo l'utente). Il foglio del consenso dice «PampAI di prova». Per le
prove a pagamento si usano **modelli Gemini**, e solo le prove necessarie: è una regola di chi prova, non del codice.

## 7. Cosa resta lato app (MyCloud Gallery; per Fluid Keyboard vedi la proposta, P-32 § 5 e P-35)

- **Il tasto**: «Modifica con Aria» nel visore, solo se `assist_scope` dice `imageEdit.ready`. Se non è pronto, il
  tasto è spento e mostra il motivo. Non compare mai su foto nascoste, nella cassaforte o con l'AppLock chiuso.
- **La zona** (A7): lo strumento «Seleziona» dell'editor dell'engine, col pennello e col tocco sull'oggetto (proposta,
  P-34). La maschera è un PNG nella cache, offerto come la foto e cancellato con lei.
- **La scelta**: una foto alla volta, un'immagine ferma. Niente video, GIF animate o RAW (§ 4).
- **L'istruzione**: un campo di testo. Eventuali suggerimenti pronti vanno mandati con `untrusted: false` solo se
  l'utente li ha toccati lui.
- **Prima di mandare**: mostrare il servizio, il modello e il costo (`service`, `model`, `cost`), e dire che la copia
  può essere più piccola (`longSide`) quando non c'è una maschera.
- **Durante**: gli stati del § 3.6 («In coda», «Aspetto la conferma in PampAI», «Invio la foto», «Aria sta
  modificando la foto») e il tasto «Annulla» (`image_edit_cancel`).
- **L'anteprima**: prima e dopo, a confronto, con la frase `text` se c'è.
- **Il salvataggio**: «Salva copia» crea un **elemento nuovo** accanto all'originale, con un nome come
  `IMG_…_aria.jpg`. L'originale **non si sovrascrive mai**. La data può restare quella dell'originale; la posizione
  no, a meno che l'utente non la rimetta. «Scarta» cancella la copia in cache. In tutti e due i casi poi chiama
  `image_edit_release`.
- **Gli errori**: un messaggio per ogni codice, con i testi di `AiAssistError.message(...)`. Per `image_free_only` e
  `image_no_model` c'è il tasto «Apri PampAI».
- **Il manifest**: il provider `<app>.ai.attach` dell'engine, come in F9.13 (`AiAssistAttachment.kt:419–430`); entra nel
  manifest della galleria con l'adozione della R37 (rilievo MyCloud Gallery 6). Non servono permessi di rete per questa
  funzione.
- **Il salvataggio riusa quello dell'editor** (rilievo MyCloud Gallery 6): «Salva copia» è il salvataggio non distruttivo
  di oggi (elemento nuovo, data dell'originale, senza posizione). Per un originale **solo sul NAS** la copia nasce sul
  telefono (`Pictures/MyCloud Gallery`) e il backup la porta sul NAS.

## 8. Cosa resta lato PampAI

- **Impostazioni**:
  - in «App che usano PampAI», per ogni app: «Modifica foto» sì o no (il consenso del § 6.1) e il tetto del giorno;
  - in «Modelli»: «Modifica delle foto», con il servizio e il modello scelti fra quelli `IMAGE` del catalogo. Il
    filtro «Solo gratuiti» vale anche qui (§ 5.3). Con un elenco vuoto c'è una frase chiara: «Nessun modello gratuito
    modifica le foto».
- **Contabilità**: `usage_events` con `callerApp` e `kind = IMAGE_EDIT` (§ 6.5). La spesa passa dal coordinatore della
  spesa come le altre chiamate.
- **Storia in «Dalle app»: niente** (deciso da Alessio il 9/12, A4). La richiesta è sempre `history: none`, come la
  dettatura e la tastiera. Restano solo i consumi (numeri, § 6.5).
- **L'implementazione** di `AiAssistImageEditor`:
  - sceglie il modello;
  - riduce e converte l'immagine;
  - controlla il modello effettivo (PA-06);
  - chiama il servizio con il timeout;
  - converte gli errori del servizio nei codici del § 3.8 senza mai inoltrare il messaggio;
  - scrive i consumi.
- **All'avvio**: si svuotano le cartelle temporanee (§ 4). Nella variante di prova vale quanto detto al § 6.6.

## 9. Decisioni (Alessio, 9/12/2026)

Le domande di questa bozza sono **chiuse**. Le risposte, date fra le 13:15 e le 13:50 (`decisioni-9-12.md`, A1–A8), sono
già nei paragrafi qui sopra e nella proposta (P-32):

| # | Domanda | Decisione | Dove |
|---|---|---|---|
| A1 | Servizio e modello | Gemini **e** OpenRouter, con la scelta del modello per le immagini in «Modelli» | § 3.3 (`model`), § 8; proposta P-33 |
| A2 | A pagamento con «Solo gratuiti» spento | sì, con la conferma ogni volta | § 6.2 |
| A3 | Quando confermare | una volta per app, poi solo se costa, se non è fidata o se parte in secondo piano | § 6.2 |
| A4 | Storia in «Dalle app» | niente (`history: none`) | § 8 |
| A5 | Limiti | quelli del § 4 (1 in corso in tutto, 6 al minuto e 30 al giorno per app, 20 MiB, 50 MP) | § 4 |
| A6 | PampAI di prova | come la vera; prove a pagamento con modelli Gemini, solo quelle necessarie | § 6.6 |
| A7 | Maschera | sì nella v1, e la selezione automatica dei bordi | § 3.3, § 3.5; proposta P-32 § 3 e P-34 |
| A8 | App | MyCloud Gallery e Fluid Keyboard (dalla tastiera solo testo) | § 2, § 3.2; proposta P-35 § 6 |
| H2 | La conferma per Fluid Keyboard | dopo il sì all'app non chiede più, nemmeno coi modelli a pagamento, salvo raffiche (più di 3 in 5 minuti), contenuti non fidati e richieste non nate da un tocco; **per MyCloud Gallery resta A2** | § 6.2; proposta P-35 § 6 |
| H4 | Fluid Keyboard e il prezzo sconosciuto | il sì **la prima volta per quel modello**, poi non più (restano le eccezioni di H2) | § 6.2; proposta P-35 § 6 |

Le domande nuove nate dalle verifiche del 9/12 (per esempio «Solo gratuiti» acceso con nessun modello gratuito) sono
state decise anche loro il 9/12 verso le 15 (E1–E7 in `decisioni-9-12.md`; § 4 della proposta).

## 10. Prove che l'engine dovrebbe avere

Con `AiAssistHostFixtures` e un nuovo `FakeAiAssistImageEditor` in `testFixtures`
(`engine-ai-bridge/src/testFixtures/.../testing/AiAssistHostFixtures.kt`). Il falso ha capacità regolabili, un
risultato scritto a mano, un errore a scelta, un ritardo e un contatore delle chiamate.

**Negoziazione e scope**
1. Un cliente nuovo con un ospite che ha la capacità ottiene `assist_image_edit` e `imageEdit.version = 1`.
2. Un ospite senza `AiAssistImageEditHost` non offre la capacità. Il cliente risponde `needs_update` con
   `needs = [image_edit]` e **non crea l'indirizzo** (il registro dei file resta vuoto).
3. Un ospite che parla solo il 4 o il 3 non riceve mai `image_edit`.
4. Una versione del blocco sconosciuta porta a `needs_update`.
5. Un'app senza `ScopeImageEdit` (per esempio Pampa Notes) riceve `not_authorized` da `image_edit`, e `assist_scope`
   non ha il blocco `imageEdit`.
6. La `.debug` di MyCloud Gallery passa solo con un ospite di sviluppo.

**Consenso e conferma**
7. La prima volta arriva `consent_required` con `needs = [app, image_edit]`, e il falso **non viene chiamato**.
8. Con il consenso negato arriva `not_authorized`. Una revoca dell'app durante la modifica dà `not_authorized`, una
   revoca del solo sì per le foto dà `consent_required`; in tutti e due i casi i file spariscono e il permesso è tolto.
9. Con un modello a pagamento oppure `untrusted`: evento `confirm waiting`, tempo fermo, poi `confirm done`. Un «no»
   dà `cancelled` con `spent: false`.

**«Solo gratuiti» e modelli**
10. Con `ready: false` e senza modello: `image_no_model`, senza aprire l'indirizzo e con zero chiamate al falso.
11. Con «Solo gratuiti» acceso e solo un modello a pagamento: `image_free_only` **prima della rete**, con zero
    chiamate al trasporto.
12. Il modello effettivo cambia fra `assist_scope` e l'invio: la guardia lo blocca all'invio.
13. Un modello Gemini d'immagine fuori dall'elenco dei gratuiti conta come a pagamento.
14. Un prezzo `image` assente conta come «non si sa».

**La foto in arrivo**
15. Byte oltre il dichiarato danno `file_changed`; oltre `maxBytes` danno `file_too_large` **durante** la lettura.
16. I primi byte non corrispondono al MIME: `file_unsupported`.
17. Oltre 50 MP nell'intestazione, anche se dichiarati meno: `file_too_large`.
18. Una sorgente `sensitive` dà `file_sensitive` nell'app, senza indirizzo.
19. Un indirizzo di un'altra app (proprietario sbagliato) viene rifiutato.
20. Un tubo che si chiude con un errore dà `file_unreadable`.
21. L'evento `image deleted` arriva e la cartella `in` è vuota dopo ogni esito: buono, errore, annullamento, timeout.

**Il ritorno**
22. Il risultato si riapre dallo stesso pacchetto finché non c'è `image_edit_release` o la scadenza (V3-3); una lettura
    interrotta si rifà; dopo `release` l'apertura fallisce con `result_gone`.
23. L'impronta sbagliata dà `file_changed` nel cliente.
24. Dopo `release` il permesso non c'è più e il file è sparito.
25. Alla scadenza dell'ora, il file e il permesso spariscono da soli.
26. Il permesso va solo al pacchetto che ha chiesto: un altro uid non legge.
27. Nessun byte di immagine compare in un `Bundle` o in un evento: si controlla la lunghezza di ogni invio.
28. Il risultato non ha EXIF.

**Annullare, doppioni, riavvii**
29. `image_edit_cancel` prima dell'accettazione dà `accepted: false` e `spent: false`. Dopo `editing` dà
    `spent: true`.
30. Lo stesso `opId` due volte dà `duplicate: true`, con una sola chiamata al falso.
31. PampAI riavviata a metà: `image_edit_status` dà `interrupted` con `spent: true` se era in `editing`; all'avvio si
    svuota `image-edit/in`, e in `results/edit/` si tolgono solo le voci scadute o senza file (V3-12).
32. Morte dell'app **dopo `accepted`**: la modifica va avanti; quando l'app torna, `image_edit_status` riconsegna il
    risultato con un permesso nuovo, per un'ora. Morte dell'app **prima di `accepted`**: si chiude tutto, niente speso.

**Limiti**
33. Una seconda modifica dalla stessa app con una in corso va `queued`; la terza dà `busy`.
34. La settima partenza in un minuto dà `limit_reached` con `retryAfterMillis`.
35. Il tetto del giorno dà `limit_reached`.
36. Le modifiche in corso contano nei 2 per app e 4 in tutto delle domande.

**Privacy**
37. `toString` di richiesta, risultato e handle non contengono l'istruzione, l'indirizzo o i byte.
38. Gli errori del servizio non portano mai la sua frase nel `reason`.
39. `image_refused` non è `retryable`.

**Decisioni del 9/12 (A1–A8)**
40. La voce di Fluid Keyboard ha `image_edit`: una sua modifica senza `mask` passa; la richiesta è sempre
    `history: none` e niente finisce in «Dalle app».
41. La prima modifica di un'app chiede il consenso; la seconda, gratuita e fidata, non chiede niente; una a pagamento
    (o `unknown`) chiede la conferma **ogni volta**.
42. Il catalogo di OpenRouter del 9/12, registrato: nessun modello d'immagine risulta gratuito, e con «Solo gratuiti»
    acceso `assist_scope` dice `ready: false`.

**La maschera (A7; formato e regole nella proposta, P-32 § 3)**
43. Maschera di misura diversa ma con le stesse proporzioni: ridimensionata. Con altre proporzioni: `file_unsupported`
    con `reason: "mask_size"`, **prima** di chiamare il servizio.
44. Maschera vuota: `failed` con `reason: "mask_empty"`, zero chiamate al falso.
45. Ricomposizione con uscita PNG: fuori dalla maschera e dal bordo sfumato i byte sono quelli dell'originale.
46. Con la maschera il risultato ha la misura dell'originale, anche se il falso restituisce 1.024 px.
47. Al falso arriva il ritaglio (la zona più il margine), non tutta la foto.
48. Una risposta con proporzioni sbagliate dà `image_no_result` con `reason: "misaligned"` e `spent: true`.
49. Modello `native`: la maschera arriva al falso **e** la ricomposizione c'è lo stesso.
50. Una foto con l'orientamento EXIF a 90°: la maschera è nelle coordinate della foto mostrata.
