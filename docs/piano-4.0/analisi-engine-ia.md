# PampAI e l'engine R29: la parte IA

Ricognizione del 5 dicembre 2026, **solo lettura**. Non ho cambiato nessun file dell'engine né di PampAI, non ho
lanciato build e non ho fatto commit. Questo è l'unico file scritto.

- **Il piano confrontato:** `artifacts\ecosistema\f12\pampai.md`, scritto il 27/11 contro l'engine `e033dbb`. Le scelte di
  Alessio sono in `f12\risposte-alessio.md`.
- **L'engine:** la copia di lavoro `C:\Users\casua\.t3\worktrees\fluid-engine\t3-8663befb`, alla **R29
  `217c2d52bf227bfef9ddc676bd4ecccb7ec72d8d`**. Fra `e033dbb` e la R29 ci sono 32 commit. Solo nei moduli IA il diff
  tocca 215 file, con +35.321 e −1.205 righe.
- **PampAI:** `main` a `9a435ae`, engine 3.0.4 col fork (`ab11336`, `4e8c1dc`). Ho guardato anche il ramo locale
  `lavoro/contesto-anello`.

**Come si leggono i segni**
- **[codice]**: l'ho verificato nel codice della R29.
- **[rapporto]**: l'ho letto solo in un rapporto, nel CHANGELOG o nella skill.
- Quando rapporto e codice dicono cose diverse vale il codice, e lo segnalo con **⚠ contraddizione**.

**Percorsi abbreviati**

| Sigla | Percorso |
|---|---|
| **AI/** | `engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/` |
| **BR/** | `engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/` |
| **MEM/** | `engine-ai-memory/src/main/kotlin/dev/antigravity/fluidengine/ai/memory/` |
| **MCP/** | `engine-ai-mcp/src/main/kotlin/dev/antigravity/fluidengine/ai/mcp/` |
| **UI/** | `engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/` |
| **S/** | `artifacts\liquid-glass\sessioni\` (i rapporti dei pacchetti) |

Per PampAI uso le sigle del piano: **C/** = `core-assistant/…/core/assistant/`, **F/** = `feature-assistant/…/feature/assistant/`,
**A/** = `app/src/main/kotlin/dev/pampa/pampai/`.

---

## In parole semplici

1. **Il fork resta facile da riassorbire.** Tutte le API del fork che PampAI usa ci sono ancora alla R29. I 129 import
   IA di PampAI esistono tutti (controllati per nome). La validazione stretta va ancora accesa a mano:
   `strictToolExecution` è di serie `false`, ora in `AI/orchestrator/AiOrchestrator.kt:156`.
2. **Tre cose cambiano da sole, e il piano non le conosce:**
   - **la voce di PampAI smette di funzionare** se non si aggiunge `RECORD_AUDIO` nel manifest dell'app: l'engine non
     lo porta più;
   - **«Solo modelli gratuiti» è acceso di serie**: chi usa un modello a pagamento su OpenRouter se lo vede sostituire in
     silenzio da uno gratuito. Il CHANGELOG dice il contrario;
   - **la pagina «Modelli» delle impostazioni ora mostra gli stili di Aria** (Svelta, Equilibrata, Accurata), ma i suoi
     tasti non fanno niente finché PampAI non li collega.
3. **Quasi tutto F9.10 e F9.12 è nell'engine**: contesto in coda (`turnContext`), conversazione lunga con riassunto,
   niente più `modello_avanzato`, modello tenuto per tutto il turno, profili dei modelli, stili e scelta guidata.
   - Il **prompt nuovo di PampAI non esiste ancora**: c'è solo una bozza corta nei test dell'engine, e chiede ancora
     `modello_avanzato`.
   - La riga «più affidabile / più economico» di OpenRouter **non è nell'engine**: c'è solo l'impostazione.
4. **Il servizio per le altre app (F12.pampai.4) è più grande del previsto**:
   - il protocollo non è più il 3 ma il **5**: domande, file, chat di testo con la storia, dettatura;
   - la tastiera vuole il 5 e Archive vuole il 4;
   - l'engine dà già l'ospite completo; PampAI deve scrivere l'esecutore, le tabelle (Room) e l'Activity del consenso;
   - nella galleria c'è un **PampAI finto completo** da copiare.
5. **Il limite di 30 domande al minuto lo dà già l'engine**, non PampAI.
6. **Mancano nell'engine:**
   - il contratto delle schede (dominio, vista, campi);
   - un metodo per importare le conversazioni di ClasseViva;
   - la trascrizione lunga per Pampa Notes (la dettatura arriva a 5 minuti, senza i tempi per parola);
   - Gemini Nano (F9.5) e l'aiuto di Aria (F9.7), mai fatti.
7. **Memoria e connettori sono quasi fermi**: solo correzioni prudenti, nessuna API nuova.
8. **Le chiavi** stanno ancora nello stesso file (`ai_keys`), con lo stesso alias e lo stesso formato. Manca però una
   prova vera che una chiave della 3.0.4 si legge con la 4.0.
9. **Aria è pronta nell'engine**: la Perla, «Chiedi ad Aria», le frasi di stato, le icone delle app. Nessuna superficie
   la monta da sola: PampAI la mette a mano.

---

## F12.pampai.1 · Il fork riassorbito e l'engine 4.0

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| `AskInput(strictToolExecution = true)`, oggi a `AiOrchestrator.kt:138,1253–1266` | [codice] Il campo esiste, di serie `false`, a `AI/orchestrator/AiOrchestrator.kt:156`. È usato a `:1824` (gli argomenti contro lo schema), `:1837` (il tempo scaduto diventa `UNCERTAIN`) e `:1874` (la traccia tipizzata). In più (F9.10g) degli argomenti che non sono un oggetto JSON non fanno mai partire il tool, anche senza `strict`. | Solo i numeri di riga. **Resta obbligatorio passarlo `true`** in `C/runtime/AssistantEngine.kt` (l'`AskInput` a :395 e seguenti). |
| `modelText` senza i campi `=UNKNOWN` | [codice] Rifatto più di così. La firma è `modelText(maxChars, write = true)` (`AI/tools/ToolResults.kt:54`). L'intestazione inglese `[execution evidence…]` non c'è più. Una lettura riuscita arriva senza nessuna riga; scritture, esiti incerti ed errori hanno una riga italiana (`ToolResultLines`, :74). Il taglio avviene a righe intere (`ToolText.forModel`). | PampAI non chiama `modelText` e nessun suo test cerca quelle stringhe (grep). Cambia solo il testo che arriva al modello: **le conversazioni del banco finto non saranno uguali byte per byte**. La prova d'uscita del piano (§ .1) va riscritta così: «uguale dove la 4.0 non cambia il testo per il modello». |
| La barra di `4e8c1dc` entrata riscritta (`FluidPageAnchoredBar.kt:463,547,935`) | [codice] Sì, ma con altre righe: `interactionPage` è a `FluidPageHostState.kt:356`, e il file è cambiato ancora da `e033dbb` (+222/−21). | Solo i rimandi. |
| Le API del fork: `ToolResultDetails`, `ToolOutcome`, `ToolExecution`, `ToolArgumentValidator`, `ProviderAttemptLifecycle`, `ChatRequest.beforeDispatch`, `Model.visionVerified`, `prepareToolExecution`/`onToolOutput`/`prepareToolParts`, `toolTextChars`, `MAX_PROTOCOL`, `CAP_TYPED_RESULTS`, `FluidAiSettingsPart` | [codice] Ci sono tutte, con la stessa forma: `ToolResults.kt:5–31`, `Tools.kt:119`, `ToolArgumentValidator.kt:7`, `ProviderAttemptLifecycle.kt:20`, `Model.kt:141,143,275`, `AiOrchestrator.kt:150–154,212`, `BridgeProtocol.kt:31–34` (`MAX_PROTOCOL = 2`), `FluidAiSettingsSection.kt:198` (7 valori). I 129 import `dev.antigravity.fluidengine.ai*` di PampAI esistono tutti. | Niente. Le firme sono controllate solo per i nomi principali, non una per una: la compilazione di .1 resta la prova vera. |
| Nomi deprecati: solo `ShieldDeadZone` | [codice] Nell'IA l'unico nome deprecato nuovo è `AiAssistSink.status(line, app)`, che PampAI non usa ancora. | Nel nuovo esecutore (.4) usare `sink.tool(…)` e `sink.thinking(…)`. |
| — | **⚠ Nuovo, [codice]:** `engine-ai/src/main/AndroidManifest.xml:1–8` non dichiara più `RECORD_AUDIO` (F8.40, M-14). PampAI conta proprio su quella riga (commento in `app/src/main/AndroidManifest.xml:4`) e nessun suo manifest lo dichiara. | **Va aggiunto subito in .1**: `<uses-permission android:name="android.permission.RECORD_AUDIO" />` nel manifest dell'app. Senza, Android nega il microfono senza chiedere: niente voce in chat, niente dettatura nell'overlay. |
| — | **⚠ Nuovo, [codice]:** la parte `FluidAiSettingsPart.Models` ora mostra gli stili di Aria (`UI/settings/FluidAiSettingsSection.kt:327–330`, `FluidAiModelStyleSection`). Le azioni `applyModelStyle` e `saveModelStyle` di `FluidAiSettingsActions` di serie sono `{}` (:123, :125). PampAI usa quella parte in `F/settings/AssistantSettingsItems.kt:140`. | **Collegarle in .1**, non in .9: `AiSettingsStore.applyModelStyle(…)` (`AI/keys/AiModelStyle.kt:307`) e `setModelStyle(…)` (`AI/keys/AiSettingsStore.kt:292`). Se no gli stili si vedono ma non fanno niente. |
| — | **⚠ Nuovo, [codice]:** i testi dell'engine seguono la lingua del telefono (F8.53): `FluidAiSettingsStrings.of(FluidLanguage.current)`, `FluidMemoryStrings.of(…)`, `FluidConnectorsLabels.of(fluidLanguage())`, `FluidAskAriaStrings.of(…)`. | PampAI è solo in italiano (piano § .16). Su un telefono in inglese le parti dell'engine uscirebbero in inglese e quelle di PampAI in italiano. Vedi la domanda D3. |
| I comportamenti da provare: intestazione (F9.10b), giro forzato (F9.10c), i 1.200 caratteri | [codice] Ci sono tutti, e se ne aggiungono altri. L'elenco completo è nella tabella qui sotto. Il punto dei 1.200 caratteri cade: `historyToolResultChars` (`AiOrchestrator.kt:303`) **vale solo con `longHistory = false`**, e di serie `longHistory = true`. | Togliere la decisione dei 1.200 caratteri da .2. Aggiungere le prove della tabella. |
| ⚠ «già nell'engine con F9.10b» (piano :70, :227) | [codice] A `e033dbb` F9.10b **non c'era**: `ToolResults.kt:46,58` scriveva ancora l'intestazione. È entrato dopo. | Nessun danno: alla R29 c'è. |

### I comportamenti che cambiano da soli passando alla R29

Tutti verificati nel codice.

| # | Cosa cambia | Dove | Cosa fare in PampAI |
|---|---|---|---|
| 1 | Le letture riuscite arrivano al modello senza intestazione | `AI/tools/ToolResults.kt:54` | Aggiornare il banco finto |
| 2 | Il giro forzato: «Rispondi ora…» arriva come messaggio utente, gli schemi restano | F9.10c, orchestratore | Niente |
| 3 | **La temperatura non si manda più** (prima 0,3 a tutti): `AiOrchestratorConfig.temperature: Double? = null` | `AiOrchestrator.kt:237` | Niente (scelta 3 A). Le chiamate di PampAI a 0,2 (il titolo, `WebTools.kt:69`) restano sue. |
| 4 | Un tetto d'uscita in più per il ragionamento: `reasoningOutputTokens` 1.024 / 2.048 / 4.096 **sopra** `maxOutputTokens` | `:310` | Tenere |
| 5 | **OpenRouter non chiede più il prezzo**: di serie l'instradamento `RELIABLE` | `AI/keys/AiSettingsStore.kt:165`, `OpenRouterProvider.kt:109–114` | Va bene con la scelta 4 B, ma serve la riga per cambiarlo (.9) |
| 6 | **La conversazione lunga**: le risposte e il traffico dei tool tornano interi, poi un riassunto fatto dal modello piccolo | `longHistory` :328, `historyWindowShare` 1/3 :333, `historySummaryTokens` 700 :335 | Con Groq (5.000 gettoni) e i 4.000 caratteri per tool di PampAI, **il riassunto parte dopo 2–3 domande con strumenti**. Vedi i rischi. |
| 7 | `modello_avanzato` non si offre più (`offerDeepTool = false`). Se il modello lo chiama riceve «non serve, continua tu». | `:357`, `:594`, `:1817` | **Togliere la regola dal prompt** (`C/prompt/PromptBuilder.kt:64`): oggi il modello spreca un giro |
| 8 | **Il modello del primo giro resta per tutto il turno** (`keepTurnModel = true`). Niente salto al modello profondo a metà. Un PDF portato da un tool su Groq diventa testo (`attachmentFallback`). | `:396`, `:855–892` | Tenere (scelta del 29/11). `attachmentFallback` diventa la strada principale: va provato. |
| 9 | Le letture identiche nello stesso turno tornano dalla memoria e **non chiamano `prepareToolExecution` né `onToolOutput`** | `reuseIdenticalReads` :376 | Le prove che contano le esecuzioni o le ricevute (`OperationLedger`, `stagedReads`) vanno riviste |
| 10 | Il router di Groq passa a `openai/gpt-oss-20b` | `AiSettingsStore.kt:46` | Niente |
| 11 | La chat di serie su OpenRouter è `openrouter/free` (`:64,78`); il modello profondo è Nemotron 3 Ultra `:free`; i MiniMax sono tolti | `AiSettingsStore.kt:64–80` | Niente |
| 12 | **⚠ «Solo modelli gratuiti» acceso di serie, a ogni richiesta**: `AiModelStyleChoice.freeOnly = true` (`AI/keys/AiModelStyle.kt:45`), letto `true` quando la chiave manca (:335). `ProviderFactory.build` lo applica sempre (`AI/provider/ProviderFactory.kt:73,79`): su OpenRouter chat, profondo, router e riserve a pagamento diventano gratuiti, e senza un gratuito la domanda finisce in `RateLimited`. | — | **⚠ Contraddizione**: il CHANGELOG di F9.12 dice «chi non ha mai scelto non vede cambiare niente». Chi oggi usa un modello a pagamento (anche nella ricerca, `ResearchModel.kt:36`) lo perde in silenzio. Decidere alla prima apertura (domanda D1). |
| 13 | «mail», «e-mail» ed «email» sono la stessa parola nella ricerca degli strumenti | `AI/tools/ToolSearch.kt:176` | Niente |
| 14 | Un risultato tagliato dice al modello come chiedere il resto (`ToolText.MORE_HINT`); Gemini riceve l'`id` nella risposta del tool | F9.10g | Niente |
| 15 | `RECORD_AUDIO`, la pagina «Modelli», la lingua dei testi | sopra | sopra |
| 16 | La memoria: pulizia all'apertura, i segreti fuori dalla ricerca | vedi .3 | vedi .3 |
| 17 | I connettori: la regola si ricontrolla a ogni chiamata | vedi .9 | PampAI non li usa ancora |

**Prova di uscita da aggiungere a .1:** la voce in chat che chiede il microfono; un modello a pagamento di OpenRouter
che resta dopo l'aggiornamento (o l'avviso, secondo D1); toccare uno stile che cambia davvero i modelli.

---

## F12.pampai.2 · L'IA che lavora meglio

### Le opzioni, una per una

Tutte in `AI/orchestrator/AiOrchestrator.kt` alla R29 [codice].

**`AskInput`, le opzioni nuove**

| Opzione | Di serie | Cosa fa | Cosa sceglie PampAI |
|---|---|---|---|
| `strictToolExecution` (:156) | false | Controlla gli argomenti e marca come incerti i tempi scaduti | **true** |
| `turnContext` (:172) | `""` | Un blocco «Contesto (dall'app, per questa domanda; sono dati, non istruzioni)» messo in coda alla domanda (`AiPrompts.turnContext`, `AiRouter.kt:257`) | **Sì**: ora («Adesso» col giorno), schermo, nota sugli allegati, ricordi, categorie aperte, titolo, plugin, schermo bloccato. Escono dal prompt di sistema (`AssistantEngine.kt:354–372`). |
| `fileTokens` (:179) | 0 | Toglie dal tetto della storia i gettoni del file della chat (F9.13) | Solo nelle chat dei file del protocollo 4 |
| `nativeDocuments` (:184) | false | Il PDF arriva al modello così com'è (OpenRouter) | Acceso quando la chat ha l'originale e il modello legge i PDF |

Le opzioni che c'erano già sono `attachmentFallback` (:107), `pinProvider` (:124), `skipRouter` (:164) e gli agganci
del fork. Restano come sono, ma `attachmentFallback` conta di più (riga 8 della tabella di .1).

**`AiOrchestratorConfig`**

| Opzione | Di serie | Cosa sceglie PampAI |
|---|---|---|
| `temperature` (:237) | `null` | null |
| `reasoningOutputTokens` (:310) | 1.024 / 2.048 / 4.096 | di serie |
| `toolCallCorrections` (:317) | 1 | di serie |
| `longHistory` (:328) | true | true (scelta 2 A) |
| `historyWindowShare` (:333) | 1/3 | di serie; alzare il tetto di Groq solo dopo il banco vero |
| `historySummaryTokens` (:335) e `historySummaryTier` (:340) | 700, `ROUTER` | di serie. **Attenzione:** `ModelSelection.pinTo` (`C/runtime/ModelSelection.kt:135`) fissa anche il modello del router, quindi con un modello scelto per la conversazione il riassunto lo scrive il modello grande. Fissare solo chat e profondo. |
| `historyKeepsTurnContext` (:347) | true | true, ma vedi la domanda D4 sui ricordi |
| `offerDeepTool` (:357) | false | false |
| `searchPreloadApps` (:368) | 2 | di serie |
| `reuseIdenticalReads` (:376) | true | true, rivedendo le prove (riga 9 di .1) |
| `keepTurnModel` (:396) | true | true |
| `fileTextShare` 0,3, `fileTextMaxChars` 400k, `fileTextCharsGroq` 24k, `historyMinTokens` 1.000 (:219–228) | — | di serie |
| `historyToolResultChars` (:303) | 1.200 | Non conta: vale solo senza la storia lunga |

**Nuovi nei risultati** [codice]:
- `AskResult.lastCallUsage`, `lastCallModel`, `lastCallContextWindow` e `lastCallTokens` (:68–75);
- `AiRequestLog.calls`, `firstTextMillis`, `summarized`, `modelsGone`;
- `Usage.cachedPromptTokens` e `reasoningTokens`;
- `AiUsageEvent.servedModel` e `firstDeltaMillis`;
- per la storia: `Exchange.messages` e `Conversation.summary` (`AI/orchestrator/Conversation.kt:17–49,102`), e
  `HistoryCompactor.replay`.

### Piano contro R29

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| Il contesto in coda (1 A) con `turnContext` | [codice] C'è (`:172`), con schemi che crescono soltanto e `ChatRequest.cacheKey` (OpenRouter `session_id`, `cache_control` per `anthropic/*`) | Niente: si fa. [rapporto f9-10] il banco finto dà la quota in cache dal 59% al 79% su Groq. |
| La conversazione intera, poi il riassunto (2 A, F9.10e) | [codice] `longHistory`, `Exchange.messages`, `summary` | **Lavoro in più per PampAI**: salvare in Room `Exchange.messages` e `Conversation.summary`; togliere il limite di 8 scambi (`C/db/ConversationsRepository.kt:613`); in `C/runtime/ContextMeter.kt:24` passare da `compact` a `HistoryCompactor.replay` [rapporto `S/f9-10/ef`, `pampai-contesto` § 5.4]. Serve una colonna nuova: **Room v8 cresce**. |
| La temperatura (3 A) | [codice] fatto (`:237`) | Niente |
| OpenRouter «più economico / più affidabile» (4 B) | [codice] Nell'engine c'è solo l'impostazione: `AiSettings.openRouterRouting` (di serie `RELIABLE`) e `setOpenRouterRouting` (`AiSettingsStore.kt:165,289`). **La riga dell'interfaccia non c'è** (grep vuoto in `engine-ai-ui`). | ⚠ Il rapporto `S/f9-10/dg` § 6 diceva «in `engine-ai-ui`». PampAI la scrive accanto a `FluidOpenRouterDataPolicyRow` (`UI/settings/FluidAiDetails.kt:103`), oppure si chiede all'engine (P-?). Testi proposti [rapporto dg § 6]: «Più affidabile: Aria sceglie il fornitore che usa meglio gli strumenti (consigliato)» / «Più economico». |
| Il modello avanzato deciso prima; `modello_avanzato` sparisce (5 A, F9.10f) | [codice] `offerDeepTool = false`, `keepTurnModel = true` | Nel prompt: via `modello_avanzato` (`PromptBuilder.kt:64`); il livello lo decide `PreRouter` (`deepRequested`). |
| I risultati onesti (7 A) «già nell'engine» | [codice] Ci sono alla R29 (non a `e033dbb`) | Niente |
| La ricerca degli strumenti (F9.2) | [codice] `cerca_strumenti`, `deferred`, `searchTerms`, la frase nuova di `cerca_strumenti` in `AI/tools/Tools.kt`, `searchPreloadApps` | Il lavoro di PampAI resta quello del piano (`C/tools/RegistryBuilder.kt`, `C/prompt/PreRouter.kt`). Dal rapporto h § 8: `searchTerms` anche per i gruppi di casa (contatti: «posta whatsapp sms messaggio»), «email» nella descrizione dell'area «dispositivo». |
| **Il prompt di PampAI (F9.10h)** | [codice] **Non esiste.** C'è solo la bozza corta di F9.2, `engine-ai/src/test/resources/f9-2/prompt-sistema-breve.txt` (circa 1.078 gettoni). Ha già `cerca_strumenti` (:10) e la riga «Altre app (le trovi con cerca_strumenti)» (:27), ma **chiede ancora `modello_avanzato` (:12) e usa le maiuscole** («OGNI»). Il banco vero usa ancora il prompt lungo (`S/f9-10/h/banco-vero/F910BancoVero.kt:316`). Né in `main` né in `lavoro/contesto-anello` c'è un prompt nuovo. | Il prompt **si scrive in .2**, partendo da quella bozza. Va tolto `modello_avanzato` e vanno risolti i problemi di `S/f9-10` § 2.6: le due regole che si contraddicono (`PromptBuilder.kt:54` contro `:64`), le maiuscole, «i conti li fanno gli strumenti», la regola sui risultati tagliati, le fonti, 2–3 esempi. |
| Il banco vero (6 A) | [rapporto] Il banco è in `S/f9-10/h/banco-vero/`. Il giro completo prima/dopo **non è mai finito**: il 27/11 si sono fermati i limiti gratuiti; il 29/11 c'è stato solo il giro corto del router (`S/f9-10/j` § 6). | Resta tutto da fare in .2 e .17. |
| Router Groq `gpt-oss-20b`, modelli spariti (F9.10j) | [codice] `GROQ_CLASSIFIER` (`AiSettingsStore.kt:46`), `AiDiagnosticsLog.markUnavailable` (`AiDiagnosticsLog.kt:180–194`), `servedModel` | Niente di obbligatorio. «Ha risposto» può mostrare il modello vero. |
| `ContextMeter` coi caratteri per gettone veri | [codice] Gli allegati si pesano con `AiFileTokens.part` (`Conversation.kt:346–354`); ci sono `lastCallUsage` e `servedModel` | Il ramo `lavoro/contesto-anello` (sotto) si semplifica. |
| — | [codice] Lo stile imposta il ragionamento (`setThinking(style)`), ma PampAI ha il suo `thinkingAuto` (`AssistantEngine.kt:382–387`) | Chi comanda? Proposta: con «Automatico» acceso decide l'euristica di PampAI, con «Automatico» spento lo stile. È una scelta tecnica, non serve chiederla ad Alessio. |

### F9.12 · I modelli di Aria

Il resto di F9.12 lo trovi in `.9` qui sotto. In breve [codice]:
- `AiModelStyle` FAST / BALANCED / ACCURATE (`AI/keys/AiModelStyle.kt:30`), `AiModelStyleChoice` (:43), `AiModelStyles` (:78)
  e `AiFreeOnly` (:272);
- per l'interfaccia: `FluidAiStyleGuide` (`UI/settings/FluidAiStyleGuide.kt:64`, anche dentro un foglio),
  `FluidModelTip.shouldShow` (`UI/chat/FluidModelTipCard.kt:34`, dopo 5 risposte), `FluidModelTipCard` (:59),
  `FluidModelWords` (`UI/settings/FluidModelWords.kt:30`), `fluidAiPrimaryService` (`FluidAiModelStyle.kt:64`) e
  `FluidAiSettingsSlots.tasks` (`FluidAiSettingsSection.kt:184`).

### Il ramo `lavoro/contesto-anello`

Due commit del 29/11, `9914e4f` e `b6244f2`, tutti sopra la 3.0.4.
- **Cosa tocca:** `C/runtime/ContextMeter.kt` (+366), `AssistantEngine.kt` (+119), `ConversationsRepository.kt`
  (`contextMeasured` e `contextModel` nel JSON), `ChatViewModel`/`ChatRoute`/`ChatTopBar`/`ChatComposer`, il nuovo
  `ContextRing.kt` e tre prove.
- Il suo `TurnContext` è una classe privata del contatore: **non è** `AskInput.turnContext`.
- Con la 4.0 tre suoi ripieghi non servono più [codice]: `lastCallUsage`/`lastCallModel`/`lastCallContextWindow`, il
  peso degli allegati, `servedModel`.
- Resta senza aiuto dall'engine solo l'«anteprima della richiesta» (`pampai-contesto` § 5.4): è un candidato P-?.

---

## F12.pampai.3 · La memoria che funziona

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| `AiMemoryBook`, `importLegacy`, `importProfile`, l'estrattore `afterTurn`, `book.prompt`, `remember` | [codice] **Nessuna API nuova né cambiata.** `importLegacy` `MEM/AiMemoryBook.kt:671`, `importProfile` :710, `afterTurn` :434, `prompt` :628, `remember` :225, `AiMemoryLegacyRow` :96, `AiMemoryLegacyImport.readPampaiProfile` (`MEM/AiMemoryLegacyImport.kt:73`), `AiMemoryExtractor` (`MEM/AiMemoryExtractor.kt:87`) | Niente nel disegno |
| — | [codice] **`open()` pulisce all'apertura** (`maintain()`, `AiMemoryBook.kt:849–866`): toglie i ricordi scaduti da più di `keepExpiredDays` e le domande «Vuoi che lo ricordi?» più vecchie di `pendingDays`. Se la scrittura fallisce, la memoria si apre com'è. | Da sapere per le prove: una domanda in sospeso vecchia sparisce. |
| — | [codice] `answer()` (:390): una domanda scaduta dà `OutcomeNotFound`, e un testo che sembra un segreto dà `OutcomeRefused` anche se l'utente preme «Ricorda» | La card e la notifica devono mostrare quei due esiti. |
| Il conto dell'import `imported + alreadyImported + duplicates + empty == righe` | [codice] L'indice non mette più nella ricerca i ricordi che sembrano segreti (`MEM/AiMemoryIndex.kt`, `put`). `AiMemoryPolicy.looksSecret` (`MEM/AiMemoryPolicy.kt:83`) usa il nuovo `AiCredentialText` (`AI/keys/AiCredentialText.kt`), che riconosce più forme di chiavi. | **Da verificare in .3:** se una riga di Room che sembra un segreto cambia il conto. Non ho letto il corpo di `importLegacy` fino in fondo. Aggiungere a `MigrationTestHelper` una riga che sembra una chiave. |
| `AiMemoryInbox` per i ricordi delle altre app | [codice] Invariato (`MEM/AiMemoryInbox.kt:87`, `handle` :92). `AiMemoryProtocol` (`AI/memory/AiMemoryProposal.kt:179`, metodi :183–186) è invariato. L'aggancio è nel provider dell'ospite: `AiAssistHostProvider.memory(method, json, caller)` (`BR/AiAssistHostProvider.kt:143`, di serie `null`; la ricetta nel KDoc a :135–136 è `graph().memoryInbox.handle(…)`) | PampAI lo deve **sovrascrivere** nel suo provider (.4) |
| Il dopo-turno porta `app` e `appLabel` per le domande delle app | [codice] Il contratto vieta i ricordi per le chat dei file (`origin = "app"`, `BR/AiAssistChats.kt:219`) e per le chat di testo con `history = none` (`AiAssistChats.kt:66–79`) | Il dopo-turno vale **solo per le domande del protocollo 3** (e per quelle con `history = full`, se si vuole). Va scritto in .3 e .4. |
| L'estrattore sul telefono (`AiMemoryOnDeviceModel`) | [codice] C'è solo la porta (`MEM/AiMemoryOnDevice.kt:24`). Nessun collegamento ad AICore. | Vedi .10 |

---

## F12.pampai.4 · PampAI al servizio delle app (il contratto inverso)

Questa è la sottofase che cambia di più.

### Cosa deve fare PampAI [codice]

**La classe da estendere**
- `AiAssistHostProvider` (`BR/AiAssistHostProvider.kt:48`) ha **un solo metodo astratto**: `host(): AiAssistHost` (:51).
  `call` e `onCreate` sono chiusi.
- Si possono sovrascrivere `memory(…)` (:143), e per le prove `certificatesOf`, `compareSignatures`, `packagesForUid`,
  `labelOf` e `toolsAuthorityOf` (:100–183).
- ⚠ **Contraddizione:** `S/f9-1/contratto.md` § 12.1 parla di metodi `executor()`, `consents()` e `ready()`. Nel codice
  sono parametri del costruttore di `AiAssistHost` (`BR/AiAssistHost.kt:155–170`).

**Cosa PampAI passa ad `AiAssistHost(…)`**

| Parametro | Cosa scrive PampAI | Protocollo |
|---|---|---|
| `executor` | `AiAssistExecutor.execute(call, sink)` (`BR/AiAssistModel.kt:772`): il cuore, cioè l'orchestratore di PampAI con la superficie «app» | 3, 4, 5 |
| `consents` | `AiAssistConsentStore` (`BR/AiAssistConsent.kt:17`). C'è già `SharedPreferencesAiAssistConsentStore` (:62). Tre «sì»: app, pagina, **file** | tutti |
| `policy` | `AiAssistPolicy` (la tabella `DEFAULT`); nella variante `.debug` va `devBuild = true` | tutti |
| `limits` | `AiAssistLimits` (`AiAssistHost.kt:51–70`), di serie | tutti |
| `ready` | `() -> ReadyState`: ci sono le chiavi, PampAI è pronta | tutti |
| `history` | `AiAssistHistory.record(entry)` (`AiAssistModel.kt:822`): la chat «Dalle app» delle domande singole | 3, 4 |
| `files` | `AiAssistFileHost(chats, storage, pdfPages, reader, models, openActivity)` (`BR/AiAssistChats.kt:195`) | 4 |
| `texts` | `AiAssistTextChats(AiAssistChatStore)` (`AiAssistChats.kt:81`) | 5 |
| `dictation` | `AiAssistDictationHost(transcriber, reader, temps, receipts)` (`BR/AiAssistDictation.kt:621`) | 5 (dettatura) |

**Le interfacce da scrivere**
- `AiAssistChatStore` (`AiAssistChats.kt:87`): una tabella Room, che il KDoc a :37 chiama `assist_chats`.
- `AiAssistFileStorage`: c'è già `DirectoryAiAssistFileStorage` (:117).
- `AiAssistPdfPages`: con PdfBox.
- `AiAssistFileReader`: c'è già `AiAssistContentFileReader`.
- `AiAssistFileModels.capabilities`: dal modello di «foto e documenti», F9.12.
- `AiAssistTranscriber`: la trascrizione cloud che PampAI ha già per la voce.
- `AiAssistAudioTemps`: c'è già `DirectoryAiAssistAudioTemps`.
- `AiAssistDictationReceipts` (:594): una tabella vera.

**Le promesse che controlla l'esecutore di PampAI, non l'engine**
- `history = none` vuol dire niente salvato, niente ricordi, niente registri col testo.
- `AiAssistCall.prompt` va al modello così com'è (`AiAssistModel.kt:713`).
- Nelle chat dei file (`origin = "app"`): niente strumenti e niente ricordi.
- Per Traduci senza la lingua di partenza: `sink.textLanguage(tag)`.

**Il manifest** (costanti in `BR/AiAssistProtocol.kt:43–124`; esempio vero in `sample/src/debug/AndroidManifest.xml:59–87`)
- `<provider android:authorities="${applicationId}.ai.assist" android:exported="true">`, senza permesso.
- `<meta-data android:name="dev.antigravity.fluidengine.ai.ASSIST_HOST" android:value="5"/>`: **5, non 3**. Vale 3 per solo
  testo, 4 coi file, 5 con `history`; la dettatura non cambia il numero.
- Un'Activity esportata con l'azione `dev.antigravity.fluidengine.ai.action.ASSIST_CONSENT` (`AiAssistConsent.kt:258`;
  extra a :261–273; logica `AiAssistConsent(host).begin(…)` → `answer`).
- La stessa Activity (o un'altra) con l'azione `…action.OPEN_ASSIST_CHAT` (`BR/AiAssistChatLink.kt`): apre la chat
  giusta di «Dalle app».
- Il provider `.ai.attach` (`BR/AiAssistAttachment.kt:430`) è **dell'app che chiama** (Archive), non di PampAI.

**Il cancello, la politica e i limiti**
- **Il cancello** (`AiAssistHostProvider.kt:233`): passa chi ha la stessa firma di PampAI, oppure, solo con
  `devBuild`, chi è in `DEV_SIGNERS` (`AiAssistPolicy.kt:63,80–83`; oggi `dev.pampa.archive.debug` e
  `dev.pampa.keyboard.debug`).
- **I limiti** (`AiAssistHost.kt:51–70`):
  - 24.000 caratteri in ingresso, 32.000 nella risposta;
  - 2 domande in corso per app e 4 in tutto, poi `busy`;
  - **30 domande al minuto per app, poi `limit_reached`** (`:1719`).
- **La tabella** (`AiAssistPolicy.kt:134–147`):
  - ClasseViva, Notes e Mail: answer, rewrite, summarize, tools, page;
  - Transit, Weather, Gallery e Converter: answer, tools, page;
  - Archive: answer e file;
  - Fluid Keyboard: answer, rewrite, translate, dictate, chat, con `requiresHistory`.
- **La pagina «App che usano PampAI»** passa dall'ospite: `setAppConsent`, `setBlocked`, `setPageConsent`,
  `setFileConsent`, `forget` (`AiAssistHost.kt:~205–255`). Queste chiamate fermano anche le domande in corso.

**Gli eventi** (`AiAssistProtocol.kt:104–124`)
- `status`, `text`, `receipt`, `done`, `failed`, `attachment` (dal 4), e per la dettatura `phase`, `raw`, `audio`.
- L'esecutore non scrive eventi: usa `AiAssistSink` (`AiAssistModel.kt:724`), cioè `thinking`, `tool(name, app,
  appName)`, `text`, `receipt`, `textLanguage`.
- Le righe di stato le sceglie l'ospite da `AiStatusPhrases`.
- L'ospite raggruppa il testo ogni 50 ms al massimo, a parole intere, e toglie le chiavi.

**Redazione, firme e testi**
- `AiAssistRedaction` (`BR/AiAssistRedaction.kt:11`) usa `AiCredentialText`. Scarta per intero un ragionamento che
  nomina un modello; una chiave diventa «[chiave nascosta]».
- `AiAssistSigners.certificates`: una firma di sviluppo si aggiunge con una voce in `DEV_SIGNERS` (prova:
  `F10p13DevSignatureTest`).
- `AiAssistTexts` (`BR/AiAssistTexts.kt:11–74`): «Aria» quando risponde, «PampAI» per installa, aggiorna, apri.

### Piano contro R29

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| Meta-data `ASSIST_HOST = 3` (`pampai.md:282`) | [codice] Il massimo è 5. La tastiera rifiuta un ospite senza il 5 (`requiresHistory`), e Archive non manda file senza il 4. | **5.** .4 deve dare `files`, `texts` e `dictation`, non solo le domande. **Almeno un pacchetto in più** (vedi la domanda D5). |
| L'esecutore `C/assist/AssistExecutor.kt` e la superficie nuova | [codice] Il contratto dell'esecutore è `AiAssistExecutor` | Come nel piano |
| Le domande in parallelo, «`RuntimeBudgetCoordinator` che dà `limit_reached`, 30 al minuto» (`pampai.md:289`) | [codice] **Il limite di 30 al minuto e i limiti delle domande in corso li dà già l'ospite dell'engine** (`AiAssistHost.kt:1713–1719`) | PampAI mappa solo il 429 del fornitore su `AiAssistException(LimitReached)`. Resta da fare che una domanda di un'app non fermi la chat dell'utente (`AssistantRuntime.submit`, :281). |
| Il consenso: «Può chiedere», «Può mandare la pagina», «Può proporre ricordi» | [codice] C'è anche **«Può mandare i file»** (`fileConsent`). Il foglio cambia con `history` e con la dettatura. | Aggiungere la riga dei file nella pagina. |
| La chat «Dalle app»: **una** tabella con le voci di `AiAssistHistoryEntry` | [codice] L'engine dà solo le interfacce; **i dati e la pagina sono di PampAI**. Le chat dei file e di testo tengono nel record solo l'ultimo scambio (`AiAssistChatRecord.last`): **la storia dei turni la salva PampAI**. `AiAssistHistory` non si chiama mai per il protocollo 5 né per la dettatura. | **Room v8 ha tre tabelle, non una**: le voci singole (`assist_history`), le chat di file e testo coi turni (`assist_chats`), le ricevute della dettatura (`dictation_receipts`). Anche le domande scritte in PampAI dentro una chat «Dalle app» passano dalla coda `host.chatQueue` (`AiAssistChats.kt:233`). |
| I ricordi delle altre app | [codice] Aggancio `memory(…)` | Vedi .3 |
| Le domande in sottofondo (il riepilogo del mattino di Weather) | [codice] **Ogni** risposta del protocollo 3 finisce in «Dalle app» (`history?.record`, `AiAssistHost.kt:1789`) | Il riepilogo di ogni mattina riempie «Dalle app»: è voluto (il piano dice «la risposta resta nella chat “Dalle app”»), ma serve una pulizia o un raggruppamento. |
| Nei testi risponde «Aria», si installa «PampAI» | [codice] `AiAssistTexts` lo fa già | Niente |
| — | [codice] Serve `RECORD_AUDIO` | Vedi .1 |

### Il «PampAI finto» da copiare [codice]

- `sample/src/main/kotlin/dev/antigravity/fluidengine/sample/novita/F9p1Scenes.kt`:
  - `F9p1FakePampai.create()` (:313–364) monta l'ospite completo (:341–352): file con chat in memoria,
    `DirectoryAiAssistFileStorage`, PDF e modelli finti; `texts`; la dettatura con `F8p65FakeTranscriber`; `history` in
    memoria; `SharedPreferencesAiAssistConsentStore`; `devBuild = true`;
  - `F9p1FakePampaiHost : AiAssistHostProvider` (:405);
  - `F9p1FakePampaiActivity` (il consenso e l'apertura della chat, :~513);
  - un ospite «vecchio» che parla solo il 4 (:354).
- `F8p65KeyboardPampai.kt`: `F8p65KeyboardModel` (:428, un esecutore che rispetta `history`), `F8p65Receipts` (:227) e
  `F8p65FakeTranscriber` (:489).
- I manifest d'esempio: `sample/src/debug/AndroidManifest.xml:59–87` e `sample/src/bench/AndroidManifest.xml:34–53`
  (processo `:pampai`, `ASSIST_HOST = 5`).
- I kit delle prove (`AiAssistTestKit`, `F8p63Kit`, `F8p64Kit`, `F9p13FileKit` in `engine-ai-bridge/src/test`) **non sono
  pubblicati**: PampAI non li può usare come libreria.
- **Quanto si riusa:** il cablaggio di `create()` e il manifest si copiano quasi uguali in `A/assist/PampaiAssistHost.kt`.
  Modello, trascrittore, PDF e memorie finti vanno sostituiti con l'orchestratore, Room, PdfBox e la trascrizione
  veri.

### Chi usa quale protocollo oggi

| App | Protocollo | Stato | Fonte |
|---|---|---|---|
| Fluid Keyboard | **5**, con `history` e dettatura | prova contro la galleria | [codice] `requiresHistory`; [rapporto] `S/keyboard/f8-63`, `f8-64`, `f8-65` |
| Pampa Archive | **4** (file) | «Chiedi ad Aria» nei visori, `.ai.attach`, `AiAssistFileChats` | [codice] la tabella; [rapporto] `S/archivio/f9-13` |
| Pampa Mail | **3** | sulla carta: la tappa T8 aspetta l'ospite vero di PampAI e M-15 | [codice] la tabella; [rapporto] `S/mail/piano-f4-f10/stato-richieste.md:53,169–171` |
| ClasseViva, Transit, Weather, Notes, Gallery, Converter | — | solo una riga di tabella, passano con F9.9/F12 | [codice] |
| La galleria | cliente e ospite finto | — | [codice] `F9p17Scenes.kt`, `F9p1Scenes.kt` |

**Nessun PampAI vero è ospite oggi**: tutte e tre le app clienti aspettano .4.

---

## F12.pampai.5 · La trascrizione per Pampa Notes

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| Serve un'estensione del ponte: file per URI e lavori lunghi | [codice] **I file per URI ci sono (protocollo 4), ma non per l'audio**: `BR/AiAssistFileTypes.kt:11–26` conosce PDF, immagini, Office/ODF, RTF, EPUB ed EML, con un tetto di 25 MB. **La dettatura (F8.64) non basta:** al massimo **5 minuti** di WAV a 16 kHz (`AiAssistDictation.kt:94–98`); `history = none` obbligatorio; sempre una pulizia col modello; solo l'ambito `dictate` (oggi solo la tastiera); `AiAssistTranscript` dà solo `text` e `language` (:527), **senza tempi per parola**. Non c'è un compito `transcribe` né un lavoro che sopravvive alla domanda. | **La dipendenza resta aperta**: serve un compito nuovo nell'engine (P-? «trascrizione lunga», grande). Si possono riusare il cancello dell'URI, le ricevute senza contenuto e `dictate_status` (`AiAssistHost.kt:1605`) per riagganciarsi. Il lato PampAI (servizio a pezzi, `BudgetLedger`, tentativi) resta come nel piano. |

---

## F12.pampai.6 · La chat rifatta, e Aria

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| Aria ha un segno suo, «il componente comune in `engine-ai-ui`» | [codice] `FluidAriaMark(state, …, size, level, backdrop, animated, announce, strings, shadow)` (`UI/aria/FluidAriaMark.kt:210`), con le taglie `Small` 24 / `Medium` 36 / `Large` 96 dp (:134–140), al massimo una Perla animata per pagina; `FluidAriaWarmUp(lens = false)` (:344) prepara la Perla fuori schermo; `FluidAriaState` (`FluidAriaState.kt:15`); `AssistantState.ariaState()` (`FluidAriaAssistant.kt:17`) | **Nessuna superficie dell'engine monta la Perla da sola** (`FluidAriaMark(` non compare fuori da `UI/aria/`) [codice]. PampAI la mette a mano: nella pillola di stato sopra il campo (`Small`, `announce = false`; ricetta in `S/aria-identita/engine/api.md`, «Come si impagina») e nella pagina vuota. Chiamare `FluidAriaWarmUp` all'avvio. |
| «L'icona e il nome dell'app restano PampAI» | ⚠ [rapporto] CHANGELOG:516 e la skill (`moduli/ai-ui-perla.md:37–38,306–310`) dicono che PampAI adotta `@mipmap/fluid_aria_launcher` (adattiva, con lo strato per le icone a tema) e `@drawable/fluid_aria_mark_mono`. [codice] Le risorse ci sono. | **Contraddizione fra piano e rapporto**: vedi la domanda D2. Il segno mono per le notifiche va bene comunque. |
| La riga di stato: tante frasi fisse, l'icona dell'app, il ragionamento visibile | [codice] `FluidAssistantStatusRow(step: AiStatusStep, …)` (`UI/chat/FluidAssistantStatusRow.kt:150`) con l'icona dell'app letta dal sistema; `FluidAssistantReasoning` (:290) e le sue parole (:219); `AiStatusPhrases` (`AI/tools/AiStatusPhrases.kt:31`), con `thinking`, `tool(name, hasApp, appName)`, `thought`, `thoughtPreview` e i passi `Step*` (:46–73); `engine-ai-ui` dichiara le `<queries>` per nove app Pampa | **Le frasi le usa solo il ponte** (`BR/AiAssistHost.kt:727,782–784,1885–1914`). L'orchestratore della chat dà ancora `AssistantState.Working(statusKey, statusExtra)` (`AI/orchestrator/AssistantState.kt:61`). PampAI deve costruirsi gli `AiStatusStep` da sé (oppure P-? piccola). |
| Il testo che arriva | [rapporto] `FluidRevealingText` (F8.1) | Non controllato qui (non è IA) |
| — | [codice] `FluidModelTip` e `FluidModelTipCard` (`UI/chat/FluidModelTipCard.kt:34,59`): il consiglio «vuoi sceglierne uno fisso?» dopo 5 risposte; l'app lo segna con `setModelStyle(choice.copy(tipShown = true))` | Una riga in più in .6 |
| — | [codice] Chip del modello: `FluidModelWords.name` dà il nome umano; oggi `F/chat/ExactModelPicker.kt:41` scrive `provider / model` | Si usa `FluidModelWords` [rapporto `S/f9-12` § 7] |
| — | [codice] Per le chat dei file aperte in PampAI: `FluidAssistFileFacts`, `FluidAssistFileDisclosure`, `FluidAssistPagesPill`, `FluidAssistToolsNotice`, `FluidAssistFileModelSwitch` (`UI/chat/FluidAssistFile.kt:54–327`) | Servono alla pagina «Dalle app» (.4) quando si apre una chat di Archive |

---

## F12.pampai.7 · Le schede intelligenti

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| Serve il **contratto delle schede**: un risultato tipizzato con dominio, vista e campi | [codice] **Non esiste.** `ToolResultDetails` (`AI/tools/ToolResults.kt:16–26`) ha `outcome`, `data: JsonObject?` libero, `entities` (`ToolEntityRef(source, type, id, uri)`), `operation`, `sources`, `coverage`, `freshness`, `pagination` ed `error`: niente dominio, vista o versione. `TypedResultCodec` (`engine-ai-bridge/…/bridge/TypedResultCodec.kt:7–33`) è **identico a `e033dbb`**. | Resta una richiesta all'engine (P-? «schede», media). Va chiesta presto: ogni app che dà i dati ne dipende. |
| L'azione al tocco apre l'app al punto giusto (F8.12) | [codice] I deep link ci sono: `FluidAddressTable` e `FluidAddressPage` (`engine-foundation/…/foundation/FluidPageAddress.kt:11–106`). Un tool può già mettere l'indirizzo in `ToolEntityRef.uri`. | Le righe di fonte apribili si possono fare **già ora**, senza aspettare il contratto. |

---

## F12.pampai.8 · L'overlay di sistema

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| La tastiera e la dettatura nell'overlay | [codice] Serve `RECORD_AUDIO` dichiarato dall'app | Dipende da .1 |
| La stessa riga di stato della chat | [codice] `FluidAssistantStatusRow` e la Perla, entrambe da montare a mano (vedi .6); `FluidAssistantOverlay` non monta la Perla | Una riga in più |

---

## F12.pampai.9 · Impostazioni, chiavi, consumi e connettori

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| L'interruttore «più economico / più affidabile» | [codice] Solo l'impostazione (vedi .2) | La riga la scrive PampAI, oppure P-? |
| — | [codice] **Gli stili di Aria e la scelta guidata** (F9.12): `FluidAiModelStyleSection` dentro la parte `Models`, `FluidAiStyleGuide`, `FluidAiSettingsSlots.tasks` | [rapporto `S/f9-12` § 7, controllato contro le API]: (1) un passo «Come vuoi Aria?» nell'onboarding dopo il consenso; (2) `applyModelStyle`/`saveModelStyle` collegati (già in .1), e lo stile riapplicato dopo `onVerified` se scelto; (3) `slots.tasks` con la riga «Voce di Aria» e il titolo «Modelli»; (4) `pinTo` solo su chat e profondo, non sul router. In più: «Solo modelli gratuiti» (D1). |
| La pagina «Connettori» | [codice] **Nessuna API nuova.** La regola si ricontrolla a ogni chiamata (`MCP/McpConnectors.kt:93–106`, `McpPolicyHost` in `MCP/McpTools.kt:63`, `beforeSend` in `MCP/McpClient.kt:98–107`); `awaitsConfirmation` è sempre vero per gli strumenti dei connettori; l'accesso OAuth confronta lo `state` (`McpStores.kt:195–270`); la pagina ha righe in una lista pigra e la regola in un menu; niente avviso «descrizione sospetta»; nessun fondale di serie; le parole seguono la lingua del telefono. Tolto `FluidConnectorsLabels.warning`. | Niente nel disegno: è già la pagina della risposta W5 3 A. PampAI oggi non usa `engine-ai-mcp` (0 import), quindi niente si rompe. Passare le parole italiane (D3). |
| Le chiavi: «sopra `engine-vault`, stesso alias, stesso formato» | [codice] ⚠ **Imprecisa ma innocua.** `AiKeyStore` (`AI/keys/AiKeyStore.kt:26–28,43–48`) è ancora il DataStore `ai_keys`, come nella 3.0.4. Solo la cifratura (`KeystoreCipher`, `SecretCipher.kt:36–43`) passa da `FluidKeystoreKey` di `engine-vault`. L'alias è lo stesso, `fluidengine.ai` (`:68`; nella 3.0.4 `:87`), e il formato pure: `v1:` + base64(iv[12] ‖ cifrato ‖ tag). Una chiave del Keystore nuova nasce in StrongBox, una che c'è già si usa com'è. PampAI usa l'alias di serie (`C/di/AssistantModule.kt:40`). `SecretCipher.kt` non è cambiato da `e033dbb`. | **La prova fra versioni manca**: l'unico test (`FluidVaultTest.kt:316`) gira su un Keystore finto e col codice nuovo da tutte e due le parti. Resta il rischio del piano § 4: provare sul tablet con la variante di sviluppo (una chiave salvata dalla 3.0.4, letta dalla 4.0) prima di installare la versione vera. Candidato P-?. |
| — | [codice] I valori di serie cambiati in `AiSettingsStore`: il router di Groq, la chat di OpenRouter (`openrouter/free`), il profondo, l'instradamento `RELIABLE`; `ModelCatalogStore` salva `fileInput` (`AiKeyVerifier.kt:91,114`) | Chi non ha scelto lo vede cambiare: va detto nelle novità di PampAI. |

Nel diff non ho trovato chiavi o password scritte nel codice. Le impronte dei certificati in `DEV_SIGNERS` sono dati
pubblici, non segreti.

---

## F12.pampai.10 · Gemini Nano

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| Dipende dal legame con AICore (F9.5) | [codice] **F9.5 non è fatta.** Non c'è nessuna dipendenza ML Kit GenAI o AICore nell'engine. Ci sono solo la porta `AiMemoryOnDeviceModel` (`MEM/AiMemoryOnDevice.kt:24`), `AiMemoryQueryExpansion` (800 ms), `AiMemoryExtractor.onDevice` (`MEM/AiMemoryExtractor.kt:212`) e commenti che rimandano a F9.5. Niente per scegliere il ragionamento sul telefono. [rapporto] La skill (`moduli/ai-memory.md:162–174`) lo conferma. | Resta **bloccata**. Candidato P-? (grande). |

## F12.pampai.11 · L'aiuto passa da Aria

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| Dipende dal formato che F9.7 sceglie | [codice e rapporto] **F9.7 non è fatta**: nessuno strumento d'aiuto, nessun formato della documentazione, nessun «centro aiuto» in codice, CHANGELOG o skill | Resta **bloccata**. Candidato P-? (media). |

## F12.pampai.15 · Diagnostica

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| `fluidAiDiagnosticsSection`, i dettagli fuori dalla chat | [codice] Nel registro ci sono dati nuovi: `AiRequestLog.calls`, `firstTextMillis`, `summarized`, `modelsGone`; `Usage.cachedPromptTokens`; `AiDiagnosticsLog.unavailableModels` | Facoltativo: mostrarli nella diagnostica e metterli nello ZIP. |

## F12.pampai.17 · Le prove finali

Prove da aggiungere a quelle del piano:
- `RECORD_AUDIO` sulla variante vera;
- «Solo modelli gratuiti» dopo l'aggiornamento, con un modello a pagamento salvato;
- una riga che sembra una chiave nell'import dei ricordi;
- una lettura ripetuta nello stesso turno: niente esecuzione doppia, e la ricevuta giusta;
- il riassunto della storia su Groq dopo 3 domande con strumenti;
- l'ospite in Robolectric con i tre protocolli. Lo schema è il PampAI finto della galleria: tastiera (5), Archive (4),
  Mail (3);
- la chiave della 3.0.4 letta dalla 4.0 sul tablet.

---

## F12.pampai.18 · Aria in PampAI arriva a tutto

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| La parità per costruzione: in PampAI gli stessi tool con `cerca_strumenti` | [codice] La ricerca c'è. `searchPreloadApps = 2` precarica i tool di due app; da un'app già aperta solo quelli nominati (`ToolHit.own`). | Niente |
| Gli allegati delle app: «il tool di ClasseViva consegna il file come parte, il ponte lo sa già fare» | [rapporto] Il ponte dei tool (v2) porta le parti. [codice] `keepTurnModel`: un PDF portato da un tool su Groq diventa testo (`attachmentFallback`) e non passa più al modello profondo. | Nel banco di parità aggiungere «leggimi l'allegato» su Groq: con `keepTurnModel` la risposta può peggiorare. |
| Il prompt generale con una riga per app | [codice] La bozza `prompt-sistema-breve.txt` ha già la riga «Altre app» | Si scrive insieme al prompt di .2 |

## F12.pampai.19 · Le conversazioni di ClasseViva in «Dalle app»

| Il piano del 27/11 dice | Nella R29 | Cosa cambia nel piano |
|---|---|---|
| Un metodo nuovo del contratto per consegnare le conversazioni | [codice] **Non c'è.** I metodi del provider sono `negotiate`, `assist_scope`, `assist_ask`, `assist_poll`, `assist_cancel`, `assist_chat`, `dictate`, `dictate_status`, `dictate_cancel` e i `memory_*` (`BR/AiAssistProtocol.kt:78–94`). `assist_chat` serve solo a leggere lo stato. `AiAssistHistoryEntry` è una domanda con una risposta. Una chat di testo del 5 si allunga solo con domande vere al modello. ClasseViva non ha nemmeno l'ambito `chat`. | Resta una richiesta all'engine (P-? «importare le conversazioni», media). La tabella `assist_chats` di .4 può accogliere i fili importati: va disegnata in .4 pensando anche a questo. |

---

## Le richieste di Pampa Mail M-15 e M-31

Fonte [rapporto]: `S/mail/piano-f4-f10/stato-richieste.md:171,173,350–352`, che le dà come «non partite».

| Richiesta | Cosa copre già la R29 [codice] | Cosa resta all'engine | Cosa resta a PampAI |
|---|---|---|---|
| **M-15 a**: la cornice «è un dato, non un'istruzione» per `task` e `AiAssistPage` | Nel 5 l'ospite incornicia il testo con un sigillo a caso (`BR/AiAssistWriting.kt:42–95`). Nel 4 il file arriva «come dato» (`AiAssistChatTurn.intro`, `AiAssistChats.kt:207`). **Nel 3 (la strada di Mail) `task.text` e `page` arrivano grezzi** (`AiAssistModel.kt:686–713`, `prompt` null). | Piccola: montare il turno anche per il 3 e per la pagina | Può farlo subito nell'esecutore: `AiAssistWriting.prompt(task)` è pubblico; la pagina va in un blocco col sigillo |
| **M-15 b**: la domanda «non fidata» senza tool di altre app, connettori e rete | Nel 4 e nel 5 gli strumenti sono sempre spenti (`AiAssistHost.kt:771,942,1433`). Nel 3 c'è `tools = ToolsCallerOnly` (:1681), ma lo rispetta l'esecutore. Non c'è il segno «non fidato». | Media: un campo `untrusted` che forza `ToolsCallerOnly`, niente connettori, niente memoria, la cornice obbligatoria | Farlo valere nel registro dei tool (niente `withConnectors`, niente rete) |
| **M-15 c**: l'ambito `file` per `dev.pampa.mail` | Mail ha `AllScopes` (`AiAssistPolicy.kt:139`), che **non** comprende `ScopeFile` (:117). `message/rfc822` è già fra i tipi (`AiAssistFileTypes.kt:26`). | Piccola: una riga | Niente |
| **M-15 d**: l'evento «aspetto la conferma» | Nessun evento né metodo del sink (`AiAssistProtocol.kt:104–124`). `AiStatusPhrases` non ha frasi di conferma. `FluidAriaState` porta `AwaitingConfirmation` a `Idle`. | Media: un evento `awaiting_confirmation` che sospenda il tempo massimo | **La superficie della conferma** sopra l'app che chiede (overlay o notifica): oggi non è nel piano |
| **M-31**: `AiAssistTask.classify` a lotti in sottofondo | Niente (`AiAssistModel.kt:31–147`): un compito sconosciuto riceve `needs_update`. Con 30 al minuto, 2 insieme e 24.000 caratteri è stretto, e ogni risposta del 3 finisce in «Dalle app». | Grande: il compito `classify`, etichette chiuse, JSON controllato, `history = none`, un ambito, tetti per lotto | Il budget al giorno per app, il modello economico, i consumi segnati all'app |

---

## Cosa manca nell'engine

Candidate richieste. La numerazione la decide l'orchestratore.

| Candidata | Perché serve a PampAI | Grandezza |
|---|---|---|
| **P-? Il contratto delle schede**: un `ToolCard(domain, view, version, fields, open)` facoltativo in `ToolResultDetails`, scritto in `TypedResultCodec`, con un controllo di forma (`validate`: la scheda si mostra solo se si può disegnare) | È la base di F12.pampai.7; tutte le app che danno dati lo usano | media |
| **P-? Importare le conversazioni** (`assist_import`): fili con id stabile, titolo, data e turni; si può rifare senza doppioni; risponde col conto; a pezzi sotto il limite di Binder; un'interfaccia lato PampAI e `AiAssistClient.importChats` | F12.pampai.19, la scelta B di ClasseViva | media |
| **P-? La trascrizione lunga** (`assist_transcribe` o protocollo 6): audio per URI senza il tetto dei 5 minuti, più formati, un lavoro durevole interrogabile, i tempi per parola nel formato di `engine-transcript`, niente pulizia col modello, l'ambito per Notes | F12.pampai.5: Notes toglie le sue chiavi | grande |
| **P-? Gemini Nano (F9.5)**: `AiMemoryOnDeviceModel` sopra ML Kit GenAI e il livello di ragionamento scelto sul telefono | F12.pampai.10 | grande |
| **P-? L'aiuto di Aria (F9.7)**: il formato della documentazione e lo strumento | F12.pampai.11 | media |
| **P-? «Solo modelli gratuiti» per chi aggiorna**: quando la preferenza manca e i modelli salvati di OpenRouter sono a pagamento, `freeOnly` vale `false` (oppure l'engine espone «la preferenza c'è?») | Evita che chi aggiorna perda il modello in silenzio; corregge la frase del CHANGELOG | piccola |
| **P-? La riga di OpenRouter** «più affidabile / più economico» nella sezione dell'engine, con l'azione `setOpenRouterRouting` | Scelta 4 B; tutte le app con l'IA la vorrebbero uguale | piccola |
| **P-? Dallo stato dell'orchestratore alle frasi di stato**: una funzione `AssistantState` → `AiStatusStep` | Che la chat di PampAI dica le stesse frasi, con le stesse icone, che il ponte manda alle app | piccola |
| **P-? La prova delle chiavi fra versioni**: un test sul Keystore vero che cifra col codice della 3.0.4 e decifra con la 4.0 | Le chiavi di Alessio dopo l'aggiornamento | piccola (serve un dispositivo) |
| **P-? L'anteprima della richiesta** per il contatore del contesto (`pampai-contesto` § 5.4) | Il ramo `lavoro/contesto-anello` | piccola-media |
| **P-? Un kit dell'ospite pubblicato** (`testFixtures`): un esecutore e degli archivi finti | Provare `PampaiAssistHost` senza copiare dalla galleria | piccola |
| **P-? M-15 a**: la cornice anche nel protocollo 3 | Mail, e la sicurezza di tutte le domande dalle app | piccola |
| **P-? M-15 b**: la domanda «non fidata» | Mail | media |
| **P-? M-15 c**: `ScopeFile` per Mail | Mail | piccola |
| **P-? M-15 d**: l'evento «aspetto la conferma» | Mail, e qualunque app con tool che chiedono conferma | media |
| **P-? M-31**: `classify` a lotti | Mail | grande |

---

## Domande che servono ad Alessio

**D1. «Solo modelli gratuiti» dopo l'aggiornamento.** Nella 4.0 è acceso di serie: chi usa un modello a pagamento su
OpenRouter se lo vede sostituire da uno gratuito senza avviso.
- **A (consigliata):** PampAI guarda i modelli salvati alla prima apertura. Se sono a pagamento lo spegne, se no lo
  lascia acceso.
  - *Perché:* niente cambia per chi paga già, e chi parte da zero è protetto dalle spese.
- B: acceso per tutti, con un avviso nelle novità e un tasto per spegnerlo.
- C: spento per tutti quelli che aggiornano.

**D2. L'icona di PampAI sul telefono.** Il piano dice che resta quella di PampAI. L'engine ha pronta un'icona di Aria
(la Perla) e il CHANGELOG dice che PampAI la adotta.
- **A (consigliata):** resta l'icona di PampAI. La Perla sta dentro l'app e nelle notifiche (il segno piccolo).
  - *Perché:* l'app si chiama PampAI ed è la scelta del 27/11.
- B: l'icona diventa la Perla di Aria, il nome resta PampAI.

**D3. La lingua dei pezzi dell'engine dentro PampAI.** Le parti dell'engine (impostazioni dei modelli, memoria,
connettori, «Chiedi ad Aria») seguono la lingua del telefono. PampAI è scritta solo in italiano.
- **A (consigliata):** PampAI passa sempre le parole italiane.
  - *Perché:* l'app intera resta in una lingua sola.
- B: si lasciano seguire il telefono (su un telefono in inglese, metà app in inglese).

**D4. Un ricordo cancellato e la conversazione in corso.** Con la 4.0 i ricordi vanno nel contesto di ogni domanda e
restano nella storia. Un ricordo appena cancellato resta quindi visibile ad Aria in quella conversazione, finché i turni
vecchi non vengono riassunti.
- **A (consigliata):** va bene così. La conversazione dopo non lo vede più, e la cache resta efficace.
- B: togliere il contesto vecchio dalla storia. Un ricordo cancellato sparisce subito, ma ogni domanda costa un po' di
  più.

**D5. Il servizio per le altre app è più grande.** Il contratto ora ha tre protocolli: domande (Mail), file (Archive),
chat di testo e dettatura (tastiera).
- **A (consigliata):** dividere .4 in due. Prima domande e file (sbloccano Mail, Archive e le app di F9.9), poi chat di
  testo e dettatura (la tastiera).
  - *Perché:* le app più vicine all'uscita aspettano meno.
- B: tutto in un colpo in .4. Più lungo, una sola prova finale.

---

## Rischi nuovi

1. **La voce muta.** Basta dimenticare `RECORD_AUDIO` nel manifest: Android nega il microfono senza nessun messaggio.
2. **Il modello a pagamento perso in silenzio** («Solo modelli gratuiti» di serie). Peggio ancora: senza un modello
   gratuito utilizzabile la domanda finisce in `RateLimited`, che sembra un limite del servizio.
3. **Gli stili che non fanno niente.** Se `applyModelStyle` e `saveModelStyle` restano vuoti, Alessio tocca «Accurata» e
   non succede niente.
4. **La storia lunga su Groq.** Con i 4.000 caratteri per tool il riassunto parte presto. Sono una chiamata in più e
   gettoni in più, e se la conversazione è fissata a un modello il riassunto lo scrive il modello grande (`pinTo`).
5. **Letture ripetute senza ricevuta.** `reuseIdenticalReads` salta `onToolOutput`: se il registro delle operazioni di
   PampAI si aspetta un'esecuzione per chiamata, i conti o le schede possono sbagliare.
6. **I ricordi che sembrano chiavi.** Ora non entrano nella ricerca e vengono rifiutati anche se l'utente dice
   «Ricorda»; nell'import di Room v7 il conto va riverificato.
7. **«Dalle app» che si riempie.** Ogni domanda del protocollo 3, anche in sottofondo (il mattino di Weather), lascia
   una voce.
8. **Il contenuto delle app non incorniciato.** Nel protocollo 3 la pagina e il testo arrivano grezzi all'esecutore:
   una mail con istruzioni nascoste può guidare Aria se PampAI non la incornicia da sé (M-15).
9. **Due lingue nella stessa app** su un telefono non in italiano (D3).
10. **Le chiavi** (già nel piano): la prova fra la 3.0.4 e la 4.0 sul Keystore vero non esiste ancora nell'engine.
11. **Le stime del piano.** .4 cresce di almeno un pacchetto; .5, .7, .10, .11 e .19 dipendono da richieste all'engine
    non ancora partite.

---

## Da dove vengono le cose

- **Verificato nel codice della R29:** tutte le righe con file e numero dell'engine. Le ho ricontrollate io stesso per
  `strictToolExecution` (`AiOrchestrator.kt:156`), `freeOnly` (`AiModelStyle.kt:45`, `ProviderFactory.kt:73,79`),
  il manifest senza `RECORD_AUDIO`, `META_ASSIST_HOST` e i metodi del protocollo (`AiAssistProtocol.kt:70–94`), la
  tabella `DEFAULT` e `startsPerMinute` (`AiAssistHost.kt:56,1719`).
- **Letto solo nei rapporti:**
  - i numeri del banco (dal 59% al 79% di cache);
  - lo stato delle app clienti, cioè chi prova contro chi;
  - le richieste di Mail;
  - i testi proposti per la riga di OpenRouter;
  - l'adozione dell'icona di Aria.
- **Non verificato:**
  - le firme di tutte le API usate da PampAI, una per una (solo i nomi);
  - il corpo di `importLegacy` per il conto dei segreti;
  - `FluidRevealingText` e il resto dell'interfaccia non IA.
