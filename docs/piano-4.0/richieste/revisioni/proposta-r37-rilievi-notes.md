# Rilievi di Pampa Notes sulla proposta R37 (`191fb4c`), 9/12/2026

Letti: P-36, P-37, P-38, P-40 e il risultato dell'Allegato B. Nel complesso a Notes va bene. Dal più importante:

1. **P-36 § 2, `mode` (da correggere).** Il testo dice «`verbatim` (di serie: Notes vuole il grezzo, B § 1)»: è
   superato. Il 9/12 Alessio ha scelto per Notes «pulito» di serie e «fedele» a scelta (piano di Notes, T-08). Con
   Cohere, `clean` non è un LLM che riscrive: è il modello stesso che non scrive «ehm» e le ripetizioni. Notes manda
   sempre `mode` esplicito (di serie `clean`). Il valore di serie del contratto può restare `verbatim` per le altre app,
   ma va tolta la motivazione «Notes vuole il grezzo».
2. **P-36 § 3, la lingua con `where = device` (da aggiungere).** Il nano non restituisce la lingua riconosciuta; a
   Notes serve (trascrizione, export, scelta dell'allineamento). Proposta: se la richiesta la dice, il risultato ha
   `detectedLanguage` uguale a quella; con `language: null` PampAI la ricava dal testo uscito col riconoscimento offline
   di Android (`TextClassificationManager` → `TextClassifier.detectLanguage`, API 29+, nessun modello da scaricare); in
   ogni caso il risultato dice `languageSource: "requested" | "detected_text" | "unknown"`. Lo stesso per i servizi
   cloud che non la danno.
3. **P-36 § 3, il servizio in primo piano.** In Notes ogni lavoro `device` parte da un tocco con Notes davanti, quindi
   all'accettazione l'avvio legato al tocco c'è sempre. Restano scoperte le **riprese senza tocco** (dopo `battery`,
   `thermal`, `device_busy`, `device_time_limit`), in cui PampAI riparte da sola in secondo piano. La prova sul Tab S9
   deve coprire anche quella strada; se non regge, la ripresa passa a `needsChoice` (un tocco in Notes), non a un errore.
4. **P-36 § 7, `other_service`.** OpenRouter elenca anche `cohere/transcribe-2` e `cohere/transcribe-2-nano` con i tempi
   per parola (P-37). Se fra i servizi di PampAI c'è un Cohere in cloud, conviene metterlo primo fra i candidati di
   `other_service` per Notes: è lo stesso modello del computer di casa e il testo resta uniforme. Da verificare se
   OpenRouter fa passare `transcript_mode` (se sì, vale anche il `mode` del punto 1).
5. **P-38 § 7, prova 8: i tempi di riferimento.** Li può dare Notes: sulla VM ha il full e il nano ufficiali in Python
   (Transformers 5.27.0, caricati dalla cartella, col tokenizer dei tempi). PampAI manda le clip italiane, Notes
   restituisce un JSON coi tempi di ogni parola dei due modelli.
6. **P-38 § 3, il taglio del silenzio.** Il difetto è comparso su una finestra che **comincia** con circa 5 s di
   silenzio **dentro** un audio lungo, non solo all'inizio del file. La prova 9 deve usare anche una finestra in mezzo a
   un file, non solo una clip isolata.
7. **P-40, piccolezze.** La regola `too_different` (≤ 0,6, o una parola di vocabolario, titolo o appunti) va bene così.
   Le sostituzioni con un numero diverso di parole le ricalcola Notes nei tempi. Il canale per correggere le
   trascrizioni fatte sul PC (che non passano da PampAI) è rimandato a dopo la R37: basterà lo stesso metodo coi segmenti
   della grezza salvata.
8. **Allegato B, il risultato.** `startMillis`/`endMillis` dall'inizio del file, con `words` e `timing` per pezzo, va
   bene. Dubbio: `confidence` sulle parole è **facoltativo**? I segmenti del computer di casa non ce l'hanno.
