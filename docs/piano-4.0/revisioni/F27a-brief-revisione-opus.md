# Revisione del brief F12.pampai.27a «La modifica delle foto per le altre app»

- **Cosa ho letto:** `F27a-brief.md` (`1a12b695`, 650 righe, tutto), `decisioni-9-12.md`, le parti citate di `piano.md`,
  `brief-comune.md`, `proposta-r37-ia.md` (P-31a, P-31c, P-32, P-33, P-35 § 6, § 3.3), `assist-image-edit.md` §§ 6–10.
- **Codice:** PampAI `main@801ba355` e `origin/f12/6d-piu-chat@fe4a246a` (rispetto a `fe82200b`, la base del brief, ci sono
  in più solo due verbali); engine `2f13ea06` in `C:\VibeCoded Projects\PampAI\engine`. Solo lettura: niente Gradle,
  niente dispositivi, niente commit.
- **Sigle:** `H` = `AiAssistImageEditHost.kt`, `B`, `C`, `A`, `F`, `E` come nel brief.

## Verdetto: **DA CORREGGERE**

**Nessun rilievo è bloccante.** Seguendo il brief non ho trovato un percorso che addebita senza il sì, che paga due volte
o che spende senza lasciare traccia nel registro. La v18 serve davvero. Le citazioni controllate tornano.

Prima di consegnarlo vanno però corretti i punti 1–8. I più importanti:

- **1:** all'utente si direbbe «potrebbe esserti già costata» quando non è partito niente.
- **2:** il sì della galleria arriverà quasi sempre da una notifica, e con le notifiche spente l'utente legge solo
  «Annullata».
- **3:** una scrittura rifiutata può essere ignorata in silenzio invece di fermare il lavoro.
- **4:** la tappa 2, com'è scritta, non si può provare da sola.

---

## Rilievi

### 1. Tetto del giorno finito o servizio in attesa: `spent=true` senza nessun invio — **da correggere**

**Punto:** § 3 passi 8–9, § 5 «Un solo tentativo» punti 1–2, § 8 punto 1.

**Prova.**
- H scrive `editing, spent=true` (H 835–837) e solo dopo chiama `editor.edit`. Il brief prenota dentro `edit`.
- Se il registro rifiuta (`CAP_EXCEEDED` o `COOLDOWN`, `BudgetLedger.kt:49–51,95–101` sul ramo .6d), non parte niente, ma la
  ricevuta dice «spesa».
- Il § 1 fa allora mostrare «Questa modifica potrebbe esserti già costata. Riprovare può costare di nuovo». È falso.
- Non è un caso raro. Basta l'ultimo posto del tetto giornaliero preso da una delle tre chat, o un 429 di Gemini in chat:
  la chiave della quota è la stessa.

**Ho provato a smentirlo.** Il § 8 lo tratta come un limite dell'engine. Non lo è del tutto. H richiama
`capabilities(caller)` **subito prima** di scrivere `editing` (H 801–805) e accetta qualunque codice di
`AiAssistError.Codes`, quindi anche `limit_reached` (`AiAssistModel.kt:720`). Il rifiuto lì dà `spent=false`. La stessa
chiamata avviene in `assist_scope` (H 168–173) e prima di leggere la foto (H 224–225).

**Correzione.**
- `capabilities` risponde `ready=false, refusal=limit_reached` quando il tetto AI-06 è finito o il servizio scelto è in
  attesa.
- `put(editing)` ricontrolla le stesse due cose e lancia. H 836 chiude allora con `failed` e `spent=false`.
- La prenotazione in `beforeAttempt` resta l'ultima parola. Il caso falso si riduce a una corsa di pochi istanti.
- Prove: `tettoFinitoInCodaNonRisultaSpeso` e `attesaDelServizioNonRisultaSpesa`.
- Al § 8 resta solo la richiesta di un vero passaggio prima di `editing`, con il motivo.

**Stesso punto, cambio di modello.** Il brief chiede il controllo sia a `put(editing)` sia nell'editor, ma i due esiti sono
diversi. Da `put` esce `failed` generico con `spent=false`; dall'editor esce `failed/model_changed` con `spent=true`. La
tabella degli esiti promette sempre «È cambiato il modello». Il brief deve scegliere. Consiglio di fermare in `put`
(nessuna spesa finta) e chiedere all'engine il motivo.

### 2. Il sì di Gallery arriva quasi sempre da una notifica, e con le notifiche spente nessuno spiega perché — **da correggere**

**Punto:** § 1 punti 3 e 5, § 4 «Un'attesa cancellabile», § 8, § 12.

**Prova.**
- Mentre si usa Gallery, PampAI è in secondo piano. Android di norma blocca l'apertura di una finestra da lì.
- Il codice della .4d lo prevede già: prova la finestra, e dopo 400 ms mette la notifica
  (`AssistConfirmationBroker.kt:144–159,248`, `AndroidAssistConfirmationPresenter.kt:30–34`). La verifica della .4d dice che
  «la notifica di ripiego diventa la strada principale» (`F4d-verifica1-opus.md`, N-4).
- Il § 1 del brief racconta invece il foglio come caso normale e la notifica come eccezione. Con A2 succede a **ogni**
  modifica a pagamento.
- Con le notifiche spente `confirm` può solo tornare falso (o lanciare, che vale «no»). H 470 dà `cancelled`, e Gallery
  mostra **«Annullata»**. Il brief chiede di «spiegare in PampAI», ma non dice dove né quando. L'utente è in Gallery.

**Non è un limite di principio.** Per la trascrizione il ponte dà a Notes un `confirmUri`, e Notes apre il foglio di PampAI
essendo già davanti (`AiAssistTranscribe.kt:334`, `AiAssistTranscribeHost.kt:362`, `AndroidManifest.xml` di `app`,
`TranscribeChoiceActivity`). Per le foto non c'è niente di simile.

**Correzione.**
- Scrivere nel § 1 che la notifica è il caso normale, e ordinare i passi: si prova la finestra, dopo 400 ms la notifica.
- Controllare le notifiche **prima**. Nel foglio del primo consenso, nella riga «Modifica delle foto» e nella pagina
  dell'app serve un avviso con il tasto per accenderle.
- Se sono spente e il sì servirebbe (Gallery, costo non gratuito), `capabilities` dà `not_ready` con il motivo «attiva le
  notifiche di PampAI per confermare». Così Gallery lo dice prima del tocco.
- Aggiungere al § 8 la richiesta di un `confirmUri` (o simile) nell'evento `confirm` di `image_edit`.
- Portarlo ad Alessio: vedi il rilievo 12.
- **Home:** il brief parla di Indietro, rifiuto e rimozione dell'avviso, non di Home. Copiare la regola della .4d
  (`AssistConfirmActivity.kt:75–87`): Home rimette la notifica, non è un «no».

### 3. `put` che non può scrivere: deve lanciare o ignorare? — **da correggere**

**Punto:** § 6, «Mai far arretrare uno stato finale … o sovrascrivere un annullamento anticipato».

**Prova.** Il brief non dice se `put` in quel caso lancia o torna senza fare niente. Le due scelte hanno effetti opposti.
- **`accepted` sopra un annullamento arrivato prima** (H 275–279): se `put` tace, H crede di aver scritto, legge la foto e
  mostra pure il foglio per un lavoro già annullato.
- **`editing` sopra una ricevuta già chiusa.** L'annullamento chiude prima la ricevuta (H 1016–1030), poi ferma il worker
  (H 1094). In mezzo il worker può arrivare a H 836. Se `put` tace, H chiama `editor.edit` per un lavoro annullato che
  risulta `spent=false`.
- **`done` sopra un annullamento** (H 921): qui un errore non fa danni, H lo assorbe.

I soldi hanno una seconda difesa (§ 5 punto 3, «ricevuta viva»), quindi non è bloccante. Ma un implementatore può
benissimo scegliere il silenzio.

**Correzione.** Una riga sola: «`accepted`, `scheduled` ed `editing` sopra una ricevuta chiusa o un lavoro in revoca
**lanciano**. `done`, `failed` e `released` fuori ordine si ignorano senza cambiare la riga». Due prove, una per corsa.

### 4. La tappa 2 non si può provare da sola — **da correggere**

**Punto:** § 9, «Ogni tappa si compila e si verifica da sola sulla precedente», tappa 2.

**Prova.**
- `AiAssistImageEditCall` e `AiAssistImageEditConfirmation` hanno il costruttore `internal`
  (`AiAssistImageEdit.kt:514,541`). Le prove di PampAI non possono crearli. `editor.edit(call)` e `editor.confirm(request)`
  si raggiungono solo passando dall'ospite vero dell'engine.
- L'ospite si monta nella tappa 3 (`OspiteFoto.kt`, `LavoroFoto.kt`, `ConfermeFoto.kt`).
- Molte prove della tappa 2 parlano proprio dell'ospite: `nuovoModelloDopoIlSiNonParte`, `soloGratisZeroReteEZeroLetture`,
  `tettoEPrezzoIgnotoPrimaDelFile`, `cambioGiornoDuranteLaCoda`, e le 10, 11 e 12 dell'Allegato A.

**Correzione.** Nella tappa 2 lasciare la funzione che invia (modello, byte, piano del lavoro → risposta), provata senza i
tipi del ponte: un invio, prezzi, saldo, errori, 429. Spostare nella tappa 3 le prove che hanno bisogno di ospite, sì, coda
o lettura. In alternativa montare già nella 2 un banco con `AiAssistImageEditHost` e dirlo.

### 5. I limiti globali del Profilo bloccano sempre le foto, ma manca il codice e la frase — **da correggere**

**Punto:** § 5 «Un solo tentativo» punti 1 e 4, tabella degli esiti.

**Prova.**
- Un limite globale salvato dalla pagina del Profilo ha sempre un tetto di token maggiore di zero
  (`F/profile/UpdatesRoute.kt:178–182`).
- Per le foto i massimi sono sempre ignoti (`ProviderAttemptLifecycle.kt:295`), quindi il registro rifiuta **sempre**
  (`BudgetLedger.kt:89,108–109`).
- Il brief dice giustamente di fermarsi prima, «spiegandolo in PampAI», ma non dice con quale codice. `limit_reached`
  produce «Limite raggiunto: riprova…» (`AiAssistTexts.kt`), e riprovare non servirà mai.

**Correzione.**
- Ridurre i due punti a una regola sola: «con un limite globale del Profilo attivo o scaduto la modifica non si offre».
- Rispondere `not_ready` con un motivo scritto, per esempio «i limiti globali in PampAI non permettono di modificare foto».
  Con prezzo ignoto e tetto in denaro resta `price_unknown_with_cap`.
- La stessa frase va nella riga «Modifica delle foto», col collegamento ai limiti.

### 6. I motivi con il nome del servizio spariscono — **da correggere**

**Punto:** § 1 punto 1 e § 5, i motivi dati da `capabilities.reason`.

**Prova.** Il ponte scarta un motivo che nomina un fornitore o un modello (`AiAssistRedaction.kt:24–28,76–79`, usato in
H 170). «La tua chiave Gemini non permette di modificare foto» diventa nulla, e Gallery legge il generico «Nessun modello in
PampAI sa modificare le foto». P-33 punto 4 voleva invece il motivo della fatturazione.

**Correzione.** Scrivere la regola nel brief («nei motivi per le app mai Gemini, OpenRouter o il nome del modello») e dare il
testo, per esempio «la chiave scelta non ha la fatturazione». Una prova legge il motivo da `assist_scope`, non dal codice di
PampAI. Da ricordare anche che `reason` arriva solo in `assist_scope`: il rifiuto di `image_edit` porta solo il codice
(H 225).

### 7. Il testo del foglio di consenso ha due letture possibili — **da correggere**

**Punto:** § 1 punti 2 e 4.

**Prova.** Il brief dà un testo completo («Vuoi consentire a MyCloud Gallery di…») e insieme chiede di conservare «gli altri
avvisi dovuti dal ponte». Oggi la finestra mostra `step.question` così com'è (`AssistGateActivity.kt:133–137`). Il ponte
compone già le frasi per app, dettatura, storia e foto (`AiAssistConsent.kt:374–415`, `AiAssistConsentNeeds.kt:101–106`).
Chi sostituisce il testo perde gli avvisi sulla dettatura della tastiera; chi li somma ripete tutto due volte.

**Correzione.** «Si mostra `step.question` intero, e sotto un solo paragrafo di PampAI»:
- **Gallery:** «Adesso userebbe [servizio], circa [prezzo] a modifica. Per le modifiche a pagamento ti chiederemo ogni
  volta. La copia resta in PampAI al massimo un'ora.»
- **Tastiera:** la frase sul partire senza chiedere, con servizio e prezzo.

### 8. Due pacchetti per sei tappe e 92 prove sono troppo ottimisti — **da correggere**

**Punto:** intestazione, §§ 9 e 10, § 12.

**Prova.**
- Ho contato **92 nomi di prova** nei §§ 9–10, più i rimandi alle prove dell'Allegato A e di P-33.
- Le tappe toccano schema, registro delle spese, ospite, worker, consenso, due attività, notifiche, impostazioni, consumi e
  copione di prova.
- Una buona parte ripete prove che l'engine ha già: `R38P32ImageEditTest` 41, `R38P32RevisioneTest` 6, `R38P32CompatTest` 4,
  `R38P33ImageModelsTest` 10. Maschera, ritaglio, pixel fuori dal bordo, proporzioni e orientamento sono codice dell'engine.
  PampAI non può romperli.
- Il piano (`piano.md`, «Prova d'uscita» della .27a) elenca cinque casi, non sedici.

**Correzione.**
- Tenere sul lato PampAI le prove 9–13 e 16 di P-32, più **una** sola prova col codec Android vero (JPEG da 50 MP con
  maschera).
- Delle 1–8, 14 e 15 basta il rimando alle prove dell'engine, con una prova unica che il ritaglio e la ricomposizione
  passino dal percorso di PampAI. Si tolgono una decina di prove senza perdere sicurezza.
- Dividere in **tre consegne**: tappe 1–3 (senza capacità pubblica), tappe 4–5, tappa 6 col collaudo. Se si vogliono due
  pacchetti, dirlo come obiettivo e non come misura.

### 9. Room v18: serve, ma qualche colonna e due indici si possono togliere — **da correggere** (leggero)

**Punto:** § 6, tabella.

**Cosa regge.** La v18 è necessaria. Nessuna tabella della v17 può tenere una ricevuta con stato e spesa. Lo schema v17 ha
davvero 39 tabelle e quell'`identityHash`. Le 22 colonne del ponte corrispondono una per una ad `AiAssistImageEditReceipt`.
`revoking` serve: il «no» alle sole foto si salva con `apply()`, non con `commit()` (`AiAssistConsent.kt:177`), quindi una
caduta può far ricomparire il vecchio sì.

**Cosa si può togliere.**

| Voce | Perché non serve |
|---|---|
| `accounted` | Saldo e riga dei consumi stanno nella stessa transazione (§ 5 punto 6). `aria_attempts.settlementKey` non nullo dice già la stessa cosa (`BudgetLedger.kt:146–157`). Due segni possono discordare. |
| `attemptId` | L'ID nel registro è `foto/<key>`, ricavabile da `key`, ed è già chiave primaria: il secondo tentativo è rifiutato da solo (`BudgetLedger.kt:47`). L'ID fisico basta nel piano in memoria. |
| `consentRevision` nelle ricevute | Il brief non dice mai chi la legge. Dopo un riavvio nessun lavoro riprende, e nel processo la revisione sta già nel piano. Quella nella tabella delle regole invece serve. |
| indici `(atMillis)` e `(packageName,sourceKey,atMillis)` | L'engine legge sempre tutto con `all()` e filtra in memoria (H 251, 546, 1127). Le righe sono poche decine. `sourceKey` nella .27a è sempre nullo: se mai serve, l'indice lo aggiunge la .27b. |

`dispatchAtMillis` resta: distingue una riserva mai partita da un invio possibile. Se si preferisce tenere qualche colonna,
il brief deve dire chi la scrive e chi la legge. `costSource` è giustificata.

### 10. Chiave Gemini «mai dichiarata» ma senza fatturazione: errore che non si spiega — **da correggere** (da verificare)

**Punto:** § 5, «429 o limite → `limit_reached`», e la quota `<PROVIDER.name>/configured-account`.

**Prova nel codice.** Con `unknown` e «Non lo so» la chiave conta a pagamento e la modifica parte (`AiModelStyle.kt:355–368`).
Il modello non ha un livello gratuito (listino Google letto oggi). Se la chiave non ha la fatturazione, Google rifiuta. Se lo
fa con un 429, e mi aspetto di sì ma **non l'ho verificato**, succedono due cose:
- l'utente legge «Limite raggiunto: riprova», e non passerà mai;
- il ritardo condiviso ferma per un po' **anche le chat** con Gemini.

**Correzione.**
- Dopo un 429 con fatturazione `unknown` o `billing_assumed`, la riga «Modifica delle foto» dice «Il servizio ha rifiutato la
  modifica. Controlla se la tua chiave ha la fatturazione» con «Vai a Chiavi e privacy».
- Il § 1 potrebbe già chiedere la fatturazione quando si sceglie un modello Gemini e la risposta manca (G3: una volta per
  chiave).
- Decidere nel brief se il ritardo di un 429 delle foto deve fermare anche la chat. Oggi è implicito.

### 11. Il brief è troppo denso nei punti dove sbagliare costa — **da correggere**

Punti in cui un implementatore può prendere la strada sbagliata:
- **§ 4, isolamento dei sì di Notes.** Il brief dice che `clearOtherModels` e `clearService` possono togliere H4. Con
  `service=foto/<id>` non possono, perché filtrano per servizio esatto (`TranscribeTables.kt:108–112`). Il pericolo vero è
  **uno**: la riconciliazione periodica, che confronta la revisione di Notes e cancella per pacchetto
  (`TranscribeWiring.kt:160–162`). In più c'è l'elenco in `TranscriptionSettings.kt:194–199`. Scrivere solo questi due.
- **Tabella degli esiti.** Quindici righe di frasi per le **altre** app, mentre le app usano già `error.message("it")`. Va
  nelle richieste a Gallery e Keyboard (§ 11). Nel brief bastano le frasi che scrive PampAI.
- **§ 5, «Legare la scelta al lavoro».** Cinque punti di controllo in un paragrafo. Meglio una tabella: momento, cosa si
  confronta, esito, `spent`.
- **Limiti (§ 3).** Le cifre di `askLoad`, della coda e dei lavori vivi spiegano l'engine e non chiedono niente a PampAI.

### 12. Le due domande ad Alessio — **da correggere**

- **Domanda 1** (modello unico): si può togliere. A1 dice già «con la scelta del modello», e la risposta consigliata costa un
  tocco. Scriverla come scelta fatta.
- **Domanda 2** (la prova pagata): giusta, da tenere. La cifra torna.
- **Manca quella che cambia il lavoro:** «Quando modifichi una foto dalla galleria con un modello a pagamento, il sì arriva
  come notifica da toccare. Va bene per la prima versione, o aspettiamo che l'engine permetta di aprire il foglio sopra la
  galleria?». A, si parte con la notifica e si chiede intanto l'aggiunta all'engine (consigliata). B, si aspetta.

### 13. Note

- **Il nome del modello** nel ponte sarà l'ID intero (per non confondere i sì di H4). Gallery mostrerà quindi
  `gemini-3.1-flash-lite-image`, non un nome leggibile. Vale la pena dirlo a Gallery.
- **`origin/f12/6d-piu-chat`** ora è a `fe4a246a`. Il codice è lo stesso di `fe82200b`.
- **Variante di prova.** «Mai delegare una foto di prova alla rete» e «un solo invio pagato col copione spento» sono
  compatibili, perché col copione spento il servizio resta quello vero (`CopioneAi.kt:103–104`). Meglio scriverlo: «col
  copione **acceso** mai la rete».
- **Foglio di A6:** l'Allegato A § 6.6 vuole che nella variante di prova il foglio dica «PampAI di prova». Nel brief non c'è.

---

## Cosa ho controllato e regge

- **Il sì prima della spesa.** H 427–471 e 527–539: Gallery sempre per costo non gratuito, non fidata o in secondo piano;
  tastiera con raffica, non fidata, secondo piano e H4. La tabella del § 4 è fedele a H2, H4 e A2. Un sì puntuale non salva H4
  (H 539).
- **Un invio solo.** `editing` si scrive prima del servizio. Un worker rilanciato chiude senza richiamarlo (H 743–774).
  `ImageEditCodec.send` fa una sola chiamata e raccoglie i consumi anche con errori.
- **Morte del processo.** Prima della riserva, fra riserva e segno, fra segno e HTTP, dopo la risposta e dopo `done`: la
  riconciliazione del § 6 copre tutti i punti e non rimanda mai niente.
- **Annullamento fra prenotazione e invio.** Il trasporto controlla la cancellazione prima e dopo il segno
  (`ProviderAttemptLifecycle.kt:181–195`), e `NOT_DISPATCHED` libera la riserva. È giusta anche l'osservazione su chi fallisce
  in `beforeAttempt` e non riceve il saldo (righe 307–335).
- **Ultimo posto del tetto con tre chat.** La guardia serializza le riserve (`SpendCapCoordinator.kt:264–280`): passa uno solo.
- **«Solo modelli gratuiti»** si controlla nelle capacità, nel client e al trasporto (`ProviderFactory.kt:190–192,361–393`).
  L'elenco gratuito di Gemini è vuoto per le immagini.
- **Chiave cambiata dopo il sì:** l'engine ricontrolla la chiave al trasporto, e il piano del lavoro la fissa prima.
- **Errore di lettura delle ricevute:** è vero che H 251 e 546 lo trasformano in un elenco vuoto, e la contromisura è giusta.
- **`SettingsRoute`, `AssistUsage`, `UsageRepository`, `UsageViewModel`, `PampaiCorrections`, `FreeOnly`, il copione e i
  manifest:** le righe controllate dicono quello che il brief dice.
- **Migrazione:** `MigrationsTest.kt:22–34` e `Migration16To17Test.kt:56` sono proprio le asserzioni da aggiornare. Le altre
  usano `PAMPAI_DB_VERSION` o `>=`. La copia `v17` segue la strada esistente (`DatabaseModule.kt:178–196`).
- **Privacy:** niente foto o istruzioni in ricevute, notifiche, dati del worker o consumi. I risultati sono legati a pacchetto
  e UID (`AiAssistResults.kt:977–1013`), e la posizione si toglie due volte.
- **Prezzo della prova:** letto oggi sul listino Google. 0,0336 USD per immagine 1K, 0,25 e 1,50 USD per milione di token,
  nessun livello gratuito.

## Cosa non ho verificato

- Il comportamento vero di Android sul Tab S9: finestra bloccata dallo sfondo, avvisi, lavoro accelerato e sua quota.
- La risposta di Google a una chiave senza fatturazione (rilievo 10).
- La memoria con foto da 50 MP, i tempi e le proporzioni reali delle risposte.
- Il comportamento di MyCloud Gallery e Fluid Keyboard, che qui non ho letto.
- Nessuna prova eseguita: gli esiti vengono dalla lettura del codice. Le citazioni minori (testi dell'interfaccia, parte di
  `AiAssistResults.kt`, parte di `AiAssistImageEditImaging.kt`) le ho viste solo a campione.
