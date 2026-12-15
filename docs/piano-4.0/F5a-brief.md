# F12.pampai.5a · La trascrizione lunga per Pampa Notes (il motore) — brief

**Prima di tutto leggi per intero `docs/piano-4.0/brief-comune.md`**, poi questo brief. La .5 è divisa in due:
- **.5a (questo brief)**: PampAI serve `assist_transcribe` v1 dal cloud. Comprende l'ospite, i lavori durevoli in Room, il
  servizio in primo piano, il sì, l'indice dei risultati, il registro delle spese, i fogli e le notifiche che servono al
  lavoro, e tutte le prove;
- **.5b (dopo)**: le pagine delle impostazioni, cioè «Modelli» → «Trascrizione» con l'ordine dei servizi, «Chiavi» con la
  fatturazione (G3), il registro delle spese da vedere, la riga di «App che usano PampAI» (G2). Insieme alla .5b va la .27c,
  la correzione P-40.

Il nano sul telefono (`where = "device"`, P-36b) è della **.28**: nella .5a l'ospite si crea **senza** `AiAssistDeviceTranscriber`,
così il blocco `device` non compare.

## Da leggere prima di scrivere codice

1. `docs/piano-4.0/piano.md`, la sottofase «F12.pampai.5» (verso la riga 653) e «Il lato PampAI della R38» (verso la riga 1164).
2. `docs/piano-4.0/richieste/proposta-r37-ia.md`:
   - **P-31a** (il provider e l'indice dei risultati);
   - **P-31c** (il consenso generalizzato e lo stato delle chiavi);
   - **P-36** per intero (§ 1–15; in particolare § 4 le scelte, § 5 il pezzo forse pagato, § 6 il prezzo sconosciuto e la
     fatturazione, § 7 la quota delle parole, § 8 le notifiche, § 10 il posto e la scadenza, § 11 PampAI non pronta, § 14
     cosa resta a PampAI, § 15 le prove);
   - **P-37** (i servizi di trascrizione cloud);
   - l'**Allegato B** che P-36 richiama (§ 2 e § 10).
3. `docs/piano-4.0/richieste/decisioni-9-12.md`: le scelte di Alessio (B, C, G, H). **Non si ridecidono.**
4. L'engine R38 (`engine/`, commit `2f13ea06`, solo lettura):
   - `engine/skill/fluid-engine/references/moduli/ai-bridge.md`, la sezione «I pezzi comuni della R38» e quella su
     `assist_transcribe`;
   - `engine-ai-bridge/.../assist/AiAssistTranscribe*.kt`, in particolare `AiAssistTranscriptionHost`,
     `AiAssistTranscribeJobs`, `AiAssistAtomicTranscribeJobs`, `AiAssistLongTranscriber`, `AiAssistTranscribeTemps`,
     `AiAssistTranscribeEvents`, `AiAssistTranscribeLedger` e `AiAssistTranscribeSettlement`;
   - `AiAssistResults.kt`, `AiAssistResultReader.kt`, `AiAssistConsent.kt` e `AiAssistConsentNeeds.kt`;
   - nel `CHANGELOG.md` le voci «R38 · P-36a», «P-31b, P-36a, P-40» e «P-37».
5. Il lato PampAI di oggi:
   - `core-assistant/.../assist/PampaiAssistHosting.kt`, dove nasce `AiAssistHost`;
   - `core-assistant/.../durable/` (`BudgetLedger.kt` e il lavoro durevole della ricerca, da riusare dove torna);
   - la dettatura della .4c (`assist/` e `usage/`);
   - lo schema Room v15.

## Cosa fare

1. **L'ospite.** In `PampaiAssistHosting` passa ad `AiAssistHost` l'ospite della trascrizione (`AiAssistTranscriptionHost`)
   con le parti di PampAI:
   - il trascrittore lungo sopra i servizi cloud di P-37;
   - i temporanei;
   - gli eventi;
   - il registro delle spese.

   `assist_scope` deve offrire il blocco `transcribe` con `where: ["cloud"]`. Le capacità e i limiti sono quelli
   dell'engine: non inventarne altri. L'ordine dei servizi si legge da `sttOrder` e dalle impostazioni di oggi (la pagina
   per cambiarlo è della .5b). Vale «Solo modelli gratuiti», come nella dettatura.
2. **Il sì.** Il bisogno «trascrivere» col consenso generalizzato di P-31c, nel foglio unico dell'engine
   (`AiAssistConsent`), con il testo dell'engine. Il registro dei sì di PampAI deve dire `supportsNeed` per il bisogno
   nuovo e salvarlo. Il «no» si ricorda. Revocarlo ferma i lavori in corso dell'app, come dice P-36.
3. **Room v16** (il numero lo dà questo brief; PA-14, una sottofase alla volta):
   - **le tre tabelle comuni** che la .27a troverà pronte:
     - l'indice dei risultati (P-31a), passato ad `AiAssistResults.registry(context, indice)`, con la pulizia all'avvio;
     - lo stato delle chiavi (P-31c / G3);
     - **i sì per modello** (il «Non chiedere più» del prezzo sconosciuto, G2), legati al modello e non al servizio;
   - **i lavori di trascrizione** (`AiAssistAtomicTranscribeJobs` sopra Room): stato, pezzi fatti, spesa attestata,
     scadenza, risultato parziale;
   - **il registro delle spese** per app, cartella e lavoro, coi lavori fermi per `charge_unresolved`.

   Solo **aggiunte**, con `AutoMigration` e `defaultValue`. In più: lo schema `16.json` esportato, la prova di migrazione
   15 → 16 con righe inventate e la copia `pampai.db.v15-backup`, che fa già la via di `DataStartup`. Verificalo con una
   prova.
4. **Il lavoro durevole.** Lavori in WorkManager (riusa la base della ricerca se va bene) che sopravvivono all'arresto di
   PampAI e al riavvio. La ripresa parte dal pezzo giusto. **Un pezzo già pagato non si ripaga; una spesa incerta non si
   ripete da sola.** Poi:
   - il servizio in primo piano: tipo `dataSync`, già dichiarato; nessun permesso nuovo senza scriverlo nel report;
   - `onTimeout`;
   - la notifica muta, **senza titolo, cartella né numeri**;
   - la riserva del § 4.
5. **Le scelte e i fogli** (P-36 § 4–8):
   - il prezzo sconosciuto (C3) con «Non chiedere più» per modello;
   - la fatturazione delle chiavi (G3, `key_billing`), con «Sì», «No» e «Non lo so» come dice la decisione H5;
   - la quota delle parole (C4);
   - le notifiche (C5) quando `ui.choices = pampai`;
   - nessuna notifica di PampAI quando `ui.choices = app`;
   - una sola notifica per una pausa con `needsChoice`.

   I fogli sono di PampAI: col design system Fluid, nello stile delle conferme di oggi (`AssistConfirmActivity`), testi in
   italiano. In più, il pezzo forse pagato (§ 5) con `onUnknownCharge` `stop` o `continue`.
6. **Privacy e prova.** Niente audio, testo o titoli nei registri, nelle notifiche o nei consumi. Niente in «Dalle app»: la
   trascrizione non è una domanda. Nella variante `prova` (PA-24) la trascrizione resta accesa, perché legge l'audio
   dell'app che chiede e le restituisce il testo; scrivi nel report se pensi il contrario. Il servizio IA finto «a
   copione» della variante di prova impara a trascrivere a pezzi, con le parole e i tempi, per le prove sul tablet.

## Le prove (rosse prima per ogni comportamento nuovo che protegge)

Quelle dell'Allegato B § 10 e quelle di P-36 § 15 **tranne le 1–4 e la 15**, che sono del nano (.28). Ogni prova di P-36
§ 15 ha un nome che si riconosce, sotto i 50 caratteri. In più:
- la prova di migrazione 15 → 16;
- un audio oltre i 5 minuti;
- l'URI perso e concesso di nuovo;
- la ripresa dopo il processo fermato;
- l'annullamento;
- i tempi per parola nel formato che legge Notes;
- `strictToolExecution` invariato dove c'era;
- `PromptTokenBudgetTest` invariato: la .5a non aggiunge niente al prompt.

## Cosa non fare

- Niente pagine delle impostazioni nuove (sono della .5b), niente `where = device`, niente P-40.
- `engine/` non si tocca: i difetti dell'engine vanno nel report con file e riga.
- Niente modifiche fuori dal ramo `f12/5a-trascrizione`, niente push su `main`.

## Consegna

- Verifica finale fresca: le tre cartelle XML svuotate, poi `--rerun --continue` su
  `:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:verificaMetodiDexDebug`.
  Tutto verde.
- `git diff --check origin/main..HEAD` vuoto.
- Il report `docs/piano-4.0/F5a-report.md` come dice il brief comune, con in più:
  - la tabella delle prove di P-36 § 15 con il loro nome;
  - lo schema v16, tabella per tabella;
  - cosa resta per la .5b;
  - i difetti dell'engine trovati.
- Commit in italiano sul ramo, spinti su `origin/f12/5a-trascrizione`.
