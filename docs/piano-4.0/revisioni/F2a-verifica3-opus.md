# F12.pampai.2a · Verifica indipendente giro 3 (micro-delta finale) · critico #1 Opus

- **Commit verificato:** `0a4bf1ca747d7b08ad79f2d10aa292607f3d1b51` (genitore `9083da84bb93fb64b4ea44f37e5ad9dab8459835`)
- **Perimetro:** `git diff 9083da8..0a4bf1c`: 4 file di codice e test più 2 verbali del giro 2
- **Modalità:** sola lettura su codice e test. Gradle NV, dispositivo NV (la suite `--rerun` gira sulla Cloud VM). Non ho letto `local.properties`.

## 1. Controlli meccanici

| Controllo | Esito |
|---|---|
| `git diff --check 9083da8..0a4bf1c` | pulito (exit 0) |
| gitlink `engine/` | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` sia su `9083da8` sia su `0a4bf1c`, e il checkout del sottomodulo è allo stesso SHA |
| `7..13.json`, `engine.properties`, `piano.md` | invariati: il diff tocca solo `AssistantEngine.kt`, `AssistantRuntime.kt`, `LongHistoryEngineTest.kt`, `ThinkingChoiceWiringTest.kt` e i due verbali `F2a-verifica2-{neon,opus}.md` |

## 2. B-02 / B2-1: `ThinkingChoiceWiringTest.verifyNewKeyKeepsExplicitThinking`

**Compila (controllato sulle firme dell'engine `5616b73c`):**
- `VerifyResult.Ok(catalogue: ModelCatalogue, keyInfo: OpenRouterKeyInfo?, chosenDefault: String?, chosenIsFree: Boolean)` (`AiKeyVerifier.kt:34`): i quattro argomenti nominati corrispondono.
- `suspend fun AiSettingsStore.applyModelStyle(choice, catalogues: Map<ProviderId, ModelCatalogue>, providers: Collection<ProviderId>)` (`AiModelStyle.kt:328`) è un'estensione di primo livello nel package `dev.antigravity.fluidengine.ai.keys`. L'import è corretto e la chiamata sta dentro `runBlocking`.

**Il ramo `applyModelStyle` di `saveAndVerify` gira davvero:**
- `setUpStores` segna GROQ come verificato e salva il suo catalogo `[openai/gpt-oss-20b]`. GEMINI non è verificato, quindi `wasVerified == false`. `chosenAtMillis = 1L` dà `choice.chosen == true`.
- Il test applica FAST su GROQ con lo stesso catalogo. Il piano FAST per GROQ dà `chat = GROQ_CLASSIFIER = "openai/gpt-oss-20b"` (presente fra gli id). `applyModelStyle` lo scrive (non è `GROQ_CHAT`) e scrive anche `deep = plan.deep ?: chat`. Così `AiModelStyles.matches(...)` restituisce vero e `current(...) != null`, quindi **`customBefore == false`**.
- Prima della correzione c'era solo `setModelStyle`. La chat di GROQ restava `GROQ_CHAT = "qwen/qwen3.8-27b"`, nessun piano corrispondeva, `customBefore` diventava vero e il ramo veniva saltato. Questo era il difetto B2-1.

**NB-05 è provato davvero:**
- Il default di GEMINI nell'engine è `GEMINI_CHAT = "gemini-3.6-flash"`. Quindi `chatModel(GEMINI) == "gemini-2.5-flash"` può risultare vero **solo** se `applyModelStyle` ha scritto il piano GEMINI. Su FAST, `latestGemini(ids, "flash-lite")` dà null, si ripiega su `balancedChat`, e `latestGemini(ids, "flash")` dà `gemini-2.5-flash`. `ModelInfo.supportsTools` vale true di serie, quindi il modello è fra i candidati. L'asserzione distingue i due casi.
- Dentro il ramo, `applyModelStyle` riporta il ragionamento a `thinking(FAST) = LOW`. Con `thinkingChoice = EXPLICIT`, `keepExplicit` ripristina `current.thinking = HIGH`. Quindi `thinking == HIGH` prova la conservazione dopo una sovrascrittura reale, e non un semplice "nessuno l'ha toccato".

## 3. N2-1: built-in in `copyConversation.lastToolNames`

`lastToolNames = source.lastToolNames.filter { it in ToolRegistry.BUILT_IN || registry.find(it) != null }`.
- `ToolRegistry.BUILT_IN` è pubblico nel companion (`Tools.kt:368`): `altri_tool`, `modello_avanzato`, `apri_categoria`, `apri_sottocategoria`, `cerca_strumenti`. `ToolRegistry` era già importato (`AssistantEngine.kt:56`).
- L'orchestratore scrive `lastToolNames = tools.map { it.name }`, built-in compresi (`AiOrchestrator.kt:977`). `continued(previousNames, ...)` ricostruisce il prefisso degli schemi nell'ordine di `lastToolNames`. Prima del fix, la copia toglieva i built-in (`registry.find` non li trova), il loro ordine nel prefisso cambiava e la cache dei fornitori si rompeva. Ora il comportamento torna uguale a quello della `Conversation` viva. I built-in non più serviti escono comunque in `continued`, perché `byName[name]` vale null e `stillOffered` passa da `registry.find`. **OK.**

## 4. NB-A: ripristino del riassunto nei turni non salvati

- `summaryBefore` è salito a `var` fuori dal `try` (riga 299). Viene preso subito prima di `askWithRequestPreview`, accanto a `turnBase` (righe 624-625).
- `dropUncommitted(conversation, base, previousSummary)` esce subito con `base < 0`, quindi non azzera il riassunto per errori arrivati prima del turno. Altrimenti tronca gli scambi e imposta `conversation.summary = previousSummary`.
- Tutti e cinque i punti di uscita passano `summaryBefore`: `ProviderAdmissionDenied/ObserverFailure`, cancellazione, `AssistantFailure`, `Throwable`, `finally`.
- Sul successo, `turnBase = -1` (riga 675) dopo il commit Room, che salva anche `saveBranchSummary`. Il `finally` non fa nulla e il riassunto salvato resta. Se il commit fallisce, Room fa rollback, `turnBase` resta `>= 0` e vengono tolti sia lo scambio sia il riassunto, in coerenza col disco. Il tipo (`HistorySummary?`, `Conversation.kt:136`) torna. **OK.**

## 5. N2-2: preflight da bloccato

- `AssistantEngine.kt:307`: `preflight(if (locked && !request.locked) request.copy(locked = true) else request)`. Copre il caso `Surface.SESSION` con `screen.current?.lockscreen == true` e una richiesta che non porta il flag.
- `preflightAssistantRequest` (`AssistantRuntime.kt:572`) usa `conversationId?.takeUnless { request.locked }`. Da bloccato non chiama `replayContext` e controlla solo gli allegati della domanda corrente.
- Questo è coerente col turno vero: da bloccato `rebuild(..., locked = true)` e poi `branch(locked = true)` ricostruiscono la storia solo come domanda e risposta, senza allegati (`AssistantEngine.kt:426-428`, `ConversationsRepository.kt:689-690`). Il preflight quindi non salta nessuna immagine che il turno poi manderebbe. **OK.**

## 6. N2-3: `LongHistoryEngineTest`

- **`fencedErrorNeverPollutesCachedBranch`:** il turno 2 parte con la voce in cache viva dopo il turno 1 (`memMap[cid] != null`, `cachedConv.exchanges.size == 1`) e riusa `copyConversation`. Lo stream termina e lo scambio viene accodato, poi la revoca fa scattare `TurnPrivacyInvalidated`. Le asserzioni nuove sono `cachedConv.exchanges.size == 1`, sullo **stesso riferimento** catturato prima, e `memMap[cid] == null`. Provano il caso dopo l'accodamento, cioè quello che prima del fix B1 avrebbe mutato l'oggetto condiviso portandolo a 2. Il turno 3 (Rigenera) conferma che il ramo non è contaminato. **OK.**
- **`duplicateAttachmentsAndMissingLastFile`:** aggiunge un `PendingAttachment(DOCUMENT, "application/pdf", "segreto-non-fidato.pdf", ...)`. Costruttore e `toPart()` producono `ContentPart.Document(bytes, mime, name)`. Ci sono 3 riferimenti distinti. Dopo la cancellazione dei file, il ripiego (`ConversationsRepository.kt:707`) usa `displayName` solo se `fence == null`. Con `fence = "f99"`, l'asserzione `!contains("segreto-non-fidato.pdf")` distingue davvero i due casi e prova NB-03. **OK.**

## Note non bloccanti

1. **N2-2:** nel delta nessuna prova unitaria esercita il caso di sola schermata bloccata (`request.locked == false` con `lockscreen == true`) sul preflight. La correzione è di una riga ed è leggibile, ma una prova la proteggerebbe da regressioni.
2. **NB-A:** nessuna asserzione diretta che `conversation.summary` torni a `summaryBefore` dopo un turno abortito con compattazione.
3. **N2-3:** togliendo il vecchio turno 2a ("errore rete" prima dell'accodamento) questo test non copre più la rimozione della voce schermata (fenced) nel ramo `catch (Throwable)`. Il caso era poco significativo, perché l'errore arrivava prima dell'accodamento, ma la copertura di quel ramo specifico qui si perde.

Nessuna nota cambia il verdetto.

## Verdetto

Tutti i punti del micro-delta (B-02/B2-1, N2-1, NB-A, N2-2, N2-3) sono chiusi e corretti. I controlli meccanici sono puliti, l'engine è a `5616b73c` e i file protetti sono invariati. Il verdetto vale a condizione che la suite `--rerun` sulla Cloud VM finisca verde.

**SI UNISCE**
