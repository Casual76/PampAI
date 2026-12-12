# F12.pampai.6b1 · Collaudo sul Tab S9 (`R52X50DKRBW`)

- **Finestra (10/12):** 14:25–14:55, ripristino entro le 14:50. Claude Opus 5.5 `high` (account terziario), dalle 14:25:05
  alle 14:38:30 (`device_close`, «tablet libero» mandato dall'agente). Copione `D:\pampai-build\f12-6b1\qa\copione-tabs9.md`
  (approvato dall'engine). Codice `a8fae85` (dopo la correzione del crash `AssistantEngine.answer`), Engine R36.
- **APK:** debug `f1b92af5…5cc4` (126.757.780 B), `prova` R8 `d323eeed…f826` (18.967.539 B), firmati v3
  `CN=Pampa, O=PampaStore, C=IT`. Prima: collaudo sull'emulatore (`F6b1-collaudo-emulatore.md`, bloccante D1 crash) e
  ricontrollo dopo la correzione (`F6b1-collaudo-emulatore-2.md`, 5/5 PASS).
- Nessuna impostazione di sistema cambiata: rilette dopo il `device_close` (animazioni, scala del testo, aptica, rotazione
  1/0, IME PixelBoard), tutte uguali. Google Play Services mai davanti; accessibilità (Collegamento al telefono) non toccata.

| Passo | Esito | Prova |
|---|---|---|
| 0 Preparazione | PASS | solo `dev.pampa.pampai` all'inizio; accoglienza; chiave finta su Groq, una sola verificata |
| 1 Chat e `lungo` | PASS | domande di 1, 2 e 6 righe; dito che risale: lo schermo resta fermo >15 s; «Rigenera» e prima freccia; nessun `[[` negli snapshot. Taglio e sfumatura: nell'analisi del video V1 |
| 2 Interruttore dell'app | PASS (Auto non verificato) | Spento: nessun `WaitTick`/`FrequentTick`, `ReplyReady` sì. Acceso: due `WaitTick` a 20,0 s (inizio e ripresa), poi `ReplyReady`. «Di nuovo Auto» non è possibile dall'app: la riga ha solo Acceso/Spento (per brief § 7.4: tre stati salvati, due visibili) |
| 3 Riprovo da solo (`limite`) | PASS | frase «Groq ha raggiunto il limite al minuto.» senza numero; TalkBack «Riprovo da sola fra 1 minuto e 12 secondi. Puoi annullare.»; Home a −39 s e ritorno: nessuna attesa falsa, «Riprova» parte; «Annulla»: frase uguale; un conto arrivato a zero sulla `prova`: `WaitTick` a 75,1 s e `ReplyReady` |
| 4 Errori | PASS | `limite_giorno`, `chiave`, `rete`, `senza_chiave`: frasi e tasti del § 11.4; un `Error` per domanda |
| 5 `prova` R8 | PASS | avvio a freddo, `lungo` e `limite_breve`; logcat dalle 14:25:05 (144.730 righe): 0 FATAL, 0 ANR, crash buffer vuoto, 0 testi del copione (SEC-35) |
| 6 Ripristino | PASS | copione spento, chiave tolta, `.debug` disinstallata, resta solo `dev.pampa.pampai`, impostazioni uguali |

**Registro `AriaHaptics`:** passo 1 (debug) 109 `FrequentTick` tutti `Played`, massimo 12 al secondo, intervallo minimo
83 ms; `prova` 57 tick in 4,9 s, medio 87,2 ms, minimo 83 ms. L'83 è probabilmente arrotondamento del registro (ms interi),
da tenere d'occhio. `Error` e tick di partenza a 63 e 24 ms risultano tutti e due `Played` (nessun `Merged`): la decisione
D-4 di Alessio (un colpo solo, quello d'errore) è nella `.6b2`.

**`framestats`** (domanda `lungo` fino a dopo il dito): 640 fotogrammi, 35,8 % in ritardo; percentili 50° 20 ms, 90° 40,
95° 46, 99° 65; GPU 50° 6 ms, 99° 9 ms. La GPU è leggera: il tempo è sul filo principale durante l'arrivo del testo. Da
misurare contro `main` e da migliorare (nota per la `.6b2`/`.6b3`).

**Note:** «Apri le chiavi» apre «Chiavi e privacy» nelle Impostazioni (due «indietro» per tornare in chat); il primo
broadcast subito dopo l'installazione della `prova` non è arrivato (`result=0`), rimandato ha funzionato; sul tablet resta
il pacchetto `com.callstack.agentdevice.snapshothelper` installato da `agent-device` (segnalato all'engine).

Catture C1–C13 (+ varianti), video `V1-lungo-rigenera.mp4`, registri in `D:\pampai-build\f12-6b1\qa-screens\`. Analisi
visiva: `F6b1-qa-tabs9-visivo.md`.
