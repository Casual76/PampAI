# F12.pampai.5b · La trascrizione lunga nelle impostazioni, e la correzione per Notes (.27c) — brief

**Prima di tutto leggi per intero `docs/piano-4.0/brief-comune.md`**, poi questo brief. La .5a (unita il 15/12, `47b70274`) ha
messo il motore di `assist_transcribe` v1 dal cloud: l'ospite, i lavori durevoli in Room **v16**, il sì «trascrivere», i fogli
del prezzo sconosciuto e della fatturazione, le notifiche. Mancano le **pagine delle impostazioni** e la **correzione delle
trascrizioni (P-40)**: le fa questa sottofase, insieme alla .27c.

## Da leggere prima di scrivere codice
1. `docs/piano-4.0/F5a-report.md` per intero (com'è fatto il motore, le tabelle v16, cosa ha lasciato alla .5b, le note).
2. `docs/piano-4.0/piano.md`: «F12.pampai.5» (verso la riga 653), «Il lato PampAI della R38» (verso la 1164), «F12.pampai.27c»
   (verso la 1233) e il pezzo su «Chiavi» verso la riga 1186.
3. `docs/piano-4.0/richieste/proposta-r37-ia.md`: P-31c (lo stato delle chiavi), P-36 § 4–9 e § 14, P-37 (i servizi cloud),
   **P-40** per intero (`assist_correct_transcript`, verso la riga 2051).
4. `docs/piano-4.0/richieste/decisioni-9-12.md`, in particolare **G2**, **G3**, **H5** e **B6**. Non si ridecidono.
5. Nell'engine R38 (`engine/`, solo lettura): `skill/fluid-engine/references/moduli/ai-bridge.md` (le sezioni su
   `assist_transcribe`, «I pezzi comuni della R38», `assist_correct_transcript`), `engine-ai-bridge/.../assist/` (i file di P-40
   e P-31c), `engine-ai-ui` per le parti delle impostazioni (`FluidAiSettingsPart`, i fogli dei modelli).
6. Il lato PampAI di oggi: `feature-assistant/.../settings/` (le pagine «Modelli», «Chiavi e privacy», «App che usano PampAI»,
   «Consumi»), i fogli della .5a, `core-assistant/.../assist/transcribe/`, il registro delle spese e le tabelle v16.

## Cosa fare
1. **«Modelli» → «Trascrizione»** (P-36 § 14, P-37):
   - l'ordine dei servizi di trascrizione (Groq, Mistral, OpenRouter, Gemini) e il modello per servizio, coi modelli di
     trascrizione del catalogo (P-73: quelli di OpenRouter, «Solo modelli gratuiti» che lascia solo i gratuiti);
   - chiaro quali danno i tempi per parola;
   - la stessa scelta vale per la dettatura (`sttOrder`) e per i lavori lunghi, a meno che il codice di oggi non le tenga già
     separate: in quel caso spiega nel report;
   - il nano sul telefono **no**: è della .28.
2. **«Chiavi»: la fatturazione delle chiavi Gemini e Groq** (G3, H5, P-31c): per ogni chiave Gemini o Groq la persona dice una
   volta «Sì», «No» o «Non lo so» (stato nella tabella `ai_key_states` della v16). «Non lo so» conta come a pagamento per i
   lavori lunghi (H5). Una chiave nuova riparte da «non detto». Le parole spiegano in una riga cosa cambia.
3. **Il registro delle spese della trascrizione** (P-36 § 14): una pagina da «Consumi» (o accanto, dove ha più senso nella
   navigazione di oggi) con la spesa per app, per cartella e per lavoro, i lavori fermi per `charge_unresolved` con cosa vuol
   dire e cosa si può fare, i **tetti** per app e cartella (`assist_transcribe_caps`) da vedere e cambiare. Niente titoli,
   testi o nomi di file dei lavori: solo app, cartella (come la chiama l'app), date, durata, cifre.
4. **«App che usano PampAI»: i sì per modello** (G2): per ogni app, i modelli per cui la persona ha detto «Non chiedere più»
   sul prezzo sconosciuto, con la frase chiara che **da quel momento la spesa non ha limite**, e il modo di toglierli. Toglierli
   è come una revoca (il prossimo lavoro con quel modello chiede di nuovo).
5. **Il tetto giornaliero di oggi (AI-06) e i consumi**: la .5a non fa contare la trascrizione lunga nel tetto giornaliero
   delle richieste e non scrive in `usage_events`. Proposta di questo brief, da confermare nel report: **resta fuori dal tetto
   giornaliero** (ha i suoi tetti e il suo registro), ma in «Consumi» compare una riga a sé «Trascrizione lunga», così la
   persona vede tutto in un posto. Se trovi una ragione forte per farla contare, scrivila nel report senza farlo.
6. **La .27c · la correzione delle trascrizioni per Notes (P-40, B6, R-16)**:
   - il consenso dentro il sì di Notes («Pampa Notes può mandare ad Aria il testo delle trascrizioni da correggere, con il
     titolo, gli appunti e il Vocabolario»), nel foglio unico;
   - il servizio: il modello di chat scelto, con «Solo modelli gratuiti» come per le domande; il turno dell'engine passato al
     modello così com'è (l'engine valida l'uscita);
   - i consumi con il loro `kind`, `budget_status` anche per la correzione, niente storia, niente «Dalle app»;
   - spenta di serie lato Notes (B6): PampAI la offre, Notes la accende.

Tutte le pagine col design system Fluid (le stesse componenti delle altre impostazioni di PampAI, `FluidListGroup` e simili),
testi in italiano, TalkBack, telefono e tablet (larghezza di lettura come le altre pagine), nessun colore o raggio scritto a mano.

## Room e permessi
Room resta **v16** se basta. Se ti serve davvero un cambio di schema, è la **v17**: solo aggiunte, `AutoMigration`,
`17.json`, la prova 16 → 17, e la copia `v16-backup` già fatta da `DataStartup`. Scrivilo nel report. Nessun permesso nuovo.

## Le prove (rosse prima per ogni comportamento nuovo che protegge)
- La fatturazione: «Non lo so» conta a pagamento nei lavori lunghi; con «Solo gratuiti» acceso una chiave «Sì» o «Non lo so»
  non viene usata e il lavoro passa a un servizio gratuito; una chiave nuova riparte da «non detto».
- I sì per modello: toglierne uno fa chiedere di nuovo al lavoro dopo; non tocca gli altri modelli.
- I tetti: un tetto più basso ferma il lavoro come dice P-36 § 10 (o il paragrafo giusto).
- Le pagine: prove Compose/Robolectric per le righe principali, telefono e tablet, TalkBack.
- La .27c: le prove di P-40 § 7 lato PampAI (un JSON rotto con una sola chiamata, oltre 24.000 caratteri rifiutato prima della
  rete, un'istruzione nel testo che resta dato), 2 in corso per app, i consumi.
- `PromptTokenBudgetTest` invariato; `strictToolExecution` invariato.

## Cosa non fare
- Niente nano (.28), niente modifica delle foto (.27a), niente immagini per la tastiera (.27b).
- `engine/` non si tocca; i difetti dell'engine nel report con file e riga.
- Niente modifiche fuori dal ramo `f12/5b-trascrizione-impostazioni`, niente push su `main`.

## Consegna
- Verifica finale fresca (le tre cartelle XML svuotate, `--rerun --continue`) di
  `:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:verificaMetodiDexDebug`:
  tutto verde.
- `git diff --check origin/main..HEAD` vuoto.
- Il report `docs/piano-4.0/F5b-report.md` come dice il brief comune, con in più: le pagine fatte (dove sono nella navigazione,
  con una descrizione delle righe), la scelta sul tetto giornaliero, lo schema se è cambiato, i difetti dell'engine.
- Commit in italiano sul ramo, spinti su `origin/f12/5b-trascrizione-impostazioni`.
