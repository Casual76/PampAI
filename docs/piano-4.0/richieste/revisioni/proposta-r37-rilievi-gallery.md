# Rilievi di MyCloud Gallery sulla proposta R37 (`191fb4c`), 9/12/2026

Su `assist-image-edit.md` § 6.4 e § 7 e su P-35 § 4, verificati sul codice della galleria (ramo
`t3/fluid-engine-r35-migration`).

1. **Nascosti e cassaforte (§ 6.4): confermato, con precisazioni.**
   - In MyCloud Gallery la «cassaforte» delle foto **è l'area Nascosti** (`engine-vault` lo usa solo l'engine al suo
     interno). Scrivere «foto nascoste (Nascosti)» al posto di «cassaforte», o tenere le due parole come sinonimi.
   - Il tasto non compare **mai** nel visore aperto dai Nascosti (`ViewerRequest.secure`), come «Chiedi ad Aria».
   - Subito prima di `offer()` la foto ripassa da `HiddenMask.hiddenAmong`: un errore conta come nascosta (fail-closed),
     anche per i membri di un gruppo di copie con un nascosto; `sensitive = true` viene passato comunque.
   - **Da aggiungere al § 7:** se la foto viene nascosta **durante** la modifica, l'app chiama `image_edit_cancel` e
     butta copia e maschera; il risultato non si mostra e non si salva.
2. **AppLock (§ 6.4): confermato.** Col blocco chiuso l'interfaccia è smontata (`AppLockGate`). Se il blocco scatta
   durante una modifica: `image_edit_cancel`, cache cancellata. Un `done` che arriva a blocco chiuso si rilascia
   (`image_edit_release`) senza anteprima né salvataggio.
3. **EXIF e orientamento (§ 6.4, § 3.5): importante.**
   - Togliendo *tutti* gli EXIF si toglie anche `Orientation`: `width`/`height` e le coordinate della maschera («foto
     come si vede») non coincidono più con quello che PampAI decodifica, e la maschera esce ruotata.
   - Testo proposto: «l'immagine offerta è **già dritta** (rotazione applicata ai pixel, `Orientation` = 1 o assente),
     ricodificata senza EXIF, XMP né GPS; `width` e `height` sono quelli della copia dritta; la maschera è nelle stesse
     coordinate». Lato PampAI, seconda cintura: applicare `Orientation` se arriva lo stesso, prima di usare la maschera.
   - La posizione si toglie **sempre** per questa funzione, anche con «Rimuovi la posizione» spento; se non si riesce,
     l'app non manda niente (fail-closed).
   - Ultra HDR / HEIC tornano JPEG o PNG SDR (si perde il gainmap): va detto all'utente prima di «Applica».
4. **Sorgente per Aria (P-35 § 4, F12.gallery.7): già fatta, non ancora rilasciata.**
   - `FluidMediaSourceProvider` su `${applicationId}.fluidmedia` (`AppFluidMediaSource`, commit `70dad284`), in porto
     su R36; la copia 1.1.0 sul PC non ce l'ha. Non mostra mai un nascosto (fail-closed); con l'app bloccata risponde
     `Locked` + `unlockPendingIntent`; in navigazione non dà nome né descrizione; la ricerca per testo usa il motore
     della galleria (semantica + FTS).
   - **Posizione nella consegna:** oggi si toglie solo con «Rimuovi la posizione» acceso; la prova 4 regge solo grazie
     alla ricodifica di PampAI. Strade: (a) PampAI ricodifica sempre (garanzia di PampAI); (b) nella R37 l'engine
     aggiunge a `FluidMediaRequest` un campo `withoutLocation` (o uno scopo «assistente») che la galleria rispetta sempre.
     La galleria preferisce **(b) più (a)** come seconda cintura.
   - **Persone:** la sorgente non espone persone né volti, ma la ricerca per testo capisce i nomi («foto con Marco»).
     Se Aria non deve cercare per persona, la galleria spegne i chip «Persona» per le richieste di Aria.
5. **Selezione automatica (P-34, MagicTouch): vincolo della galleria.** Nessun download fuori dal suo catalogo modelli
   verificato (`core-models`, SHA-256, verifica D16, sorgenti nel manifesto di rilascio firmato, prove
   `NoNetworkSources`). Servono **URL con revisione fissata + SHA-256 + dimensione esatta + licenza** in un manifesto
   leggibile; il download lo fa la galleria col suo scaricatore, non codice di rete dell'engine. Sui telefoni da 3–4 GB
   l'inferenza gira nel turno unico delle inferenze pesanti della galleria.
6. **§ 7, piccole cose.** Il provider `<app>.ai.attach` entra nel manifest con l'adozione R37. «Salva copia» riusa il
   salvataggio non distruttivo dell'editor (elemento nuovo, data dell'originale, senza posizione). Per un originale solo
   sul NAS la copia nasce sul telefono (`Pictures/MyCloud Gallery`) e il backup la porta sul NAS.

## Decisione di Alessio (9/12)

- **Persone:** sì, Aria può cercare anche per persona («foto con Marco»): le foto trovate le vede solo l'utente, il servizio di Aria non riceve né volti né foto. La galleria non spegne i chip «Persona» per le richieste di Aria.
- **Posizione:** strada (b) più (a): `withoutLocation` (o scopo «assistente») in `FluidMediaRequest` nella R37, rispettato sempre dalla galleria, e la ricodifica di PampAI come seconda cintura.
