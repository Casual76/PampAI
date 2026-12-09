# Rilievi di Fluid Keyboard sulla proposta R37 (`191fb4c`), 9/12/2026

Letti P-31, P-35, P-38 § 6 e P-39. Va bene con D-68/D-69. Un rilievo sul protocollo e tre note.

**Rilievo (P-39 § 2, l'evento `chunk clean`): `words` obbligatorio quando il modello li dà (il nano li dà).**
- Il riconoscitore del telefono dà parole senza tempi e in ritardo: tagliando il pezzo n al tempo t, alcune sue parole
  arrivano dopo il taglio. Per sostituire bene «le parole del telefono per quel pezzo» serve sapere dove inizia e finisce
  nel tempo il testo del nano (inizio/fine per parola **in tempo di sessione**); senza, una parola sul confine può
  raddoppiare o perdersi.
- Ripetere `startMillis`/`endMillis` del pezzo anche negli eventi `clean` e `fixed`, così la tastiera non deve tenersi la
  richiesta per abbinarli.

**Note (niente da cambiare lato PampAI):**
1. Su API 31–32 il riconoscitore del telefono tiene il microfono (`createOnDeviceSpeechRecognizer`): lì niente parole dal
   vivo insieme ai pezzi WAV; col nano quei telefoni hanno i pezzi senza parole dal vivo. Su API 33+ la tastiera alimenta
   tutti e due dalla sua cattura.
2. P-35 § 1: la tastiera manda `images.accept` solo se PampAI ha `assist_images`; senza, Aria risponde in testo e nessun
   «Aggiorna PampAI» solo per le immagini. In incognito, a schermo bloccato e nei campi speciali (D-62) `accept` non si
   manda mai.
3. P-35 § 2: sotto ogni miniatura `site.name`; `credit`/licenza dietro una pressione lunga; `site.page` mai cliccabile
   nella tastiera (T8.4).
