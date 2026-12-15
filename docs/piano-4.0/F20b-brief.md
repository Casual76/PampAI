# F12.pampai.20b · Comandabile dalla chat — Brief operativo

- **Ramo / base:** `f12/20b-comandabile` da `main` (`5c15c529e069b04e17b5b5eea1a2cb267f006b87`)
- **Engine:** `v4.0.0-r38` (`2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`) — **immutabile** (zero modifiche in `engine/`)
- **Schema Room:** fermo alla **v15** (`PAMPAI_DB_VERSION = 15`, zero migrazioni DB, zero modifiche a `7.json..15.json`)
- **Permessi:** zero nuovi permessi in `AndroidManifest.xml`
- **Architettura moduli:** `:core-assistant` rigorosamente privo di import Compose / `engine-ui` / `engine-ai-ui`
- **Riferimento nel piano:** `docs/piano-4.0/piano.md` § `F12.pampai.20b` (righe 1039–1060), `DC-8`, `DC-20`, `conferme`, `PA-03`, `PA-06`, `PA-21`, § `F12.pampai.9` (righe 912–914)

---

## 1. Obiettivo

Rendere PampAI comandabile dalla chat e a voce:

- «rispondimi più corto», «usa Gemini», «spegni i suggerimenti», «niente vibrazione mentre scrivi», «metti il tema scuro», «accendi le azioni», «spegni la riserva automatica» → Aria applica il cambio **subito**, senza chiedere prima, e mostra una card con **Annulla** (a voce risponde in breve con **«Fatto. Di' "annulla" per tornare indietro»**, e dire «annulla» subito dopo annulla davvero).
- **Soldi, chiavi, cancellazioni chieste dall'utente e permessi** non partono mai senza un **tocco esplicito** nel foglio di conferma delle azioni (`PampaiConfirmationGate` / `FluidConfirmationRow`).
- **«Cosa ho cambiato»** sotto **«Aria e tu»** in Impostazioni raccoglie tutti i cambi effettuati da Aria, ciascuno con **Annulla** quando reversibile.
- **Un solo catalogo** delle impostazioni funge da fonte unica sia per la lettura (`impostazioni_pampai`) sia per la scrittura (`imposta`).

---

## 2. Catalogo unico delle impostazioni (`PampaiSettingCatalog`)

Collocazione: `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/PampaiSettingCatalog.kt` (e file gemelli nel package `dev.pampa.pampai.core.assistant.settings`).

Ogni voce del catalogo dichiara:
- `key: String` (valore esatto dell'`enum` di `imposta`),
- `title: String` (nome leggibile in italiano, usato in card, fogli di conferma e «Cosa ho cambiato»),
- `section: String` (`servizi`, `modelli`, `voce`, `chat`, `azioni`, `aspetto`, `memoria`, `notifiche`, `permessi`, `chiavi`, `cancellazioni`),
- `aliases: List<String>` (parole con cui l'utente la chiama, esposte da `impostazioni_pampai`),
- `allowedValues: String` (valori ammessi in chiaro per il modello),
- `settingClass: SettingClass` (`IMMEDIATE` | `CONFIRM_TAP` | `CONDITIONAL`, es. `solo_gratuiti` = `IMMEDIATE` per accenderlo, `CONFIRM_TAP` per spegnerlo; `modello` = `IMMEDIATE` per gratuito o già pagato, `CONFIRM_TAP` per nuovo modello a pagamento su OpenRouter),
- `reversible: Boolean` (vero per tutte le preferenze, falso per aperture di pagina e cancellazioni irreversibili).

### 2.1 Classe A — **Subito, con Annulla** (`IMMEDIATE`)

Nessuna conferma preventiva; esecuzione immediata; **card propria con «Annulla»**; voce in «Cosa ho cambiato»:

| Chiave `imposta` | Impostazione reale | Store / Effetto | Valori ammessi |
|---|---|---|---|
| `come_risponde` | Come risponde (`soul.md`, sezione «Con te») | `PersonalityStore.applyAriaChange(PersonalitySection.WITH_YOU, ...)` con tutte le cinture `PersonalityPolicy`; Undo chiama `personality.undoChange(versionId)` | testo breve della preferenza (es. `"risposte più brevi"`, `"dammi del tu"`); prefisso `togli:` per rimuovere una riga esistente |
| `suggerimenti` | Suggerimenti dopo la risposta | `PampaiSettingsStore.setFollowUps(Boolean)` | `on` / `off` (accetta anche `acceso`/`spento`/`si`/`no`/`true`/`false`) |
| `aptica` | Aptica dell'app (e forza opzionale) | `EngineSettingsStore.update { it.copy(hapticsEnabled = ...) }` | `on` / `off` (più `forza_aptica`: `leggera`=`0.6`, `normale`=`1.0`, `forte`=`1.5` o numero `0.5..2.0`) |
| `vibrazione_mentre_scrive` | «Vibrazione mentre scrive» | `PampaiSettingsStore.setTypingHaptics(TypingHaptics)` | `auto` / `on` / `off` |
| `lettura_risposte` | Lettura ad alta voce | `AiSettingsStore.setSpeakReplies(Boolean)` | `on` / `off` |
| `motore_voce` | Motore voce di lettura | `PampaiSettingsStore.setTtsEngine(TtsEngine)` | `sistema` / `gemini` / `groq` |
| `voce_lettura` | Voce di lettura (Gemini / predefinita) | `PampaiSettingsStore.setTtsVoice(String?)` | una voce valida di `GeminiTts.VOICES` (`Kore`, `Puck`, `Zephyr`, `Charon`, `Fenrir`, `Leda`, `Aoede`, `Orus`, case-insensitive) o `predefinita` (`null`) |
| `riconoscimento_vocale` | Riconoscimento vocale (STT) | `PampaiSettingsStore.setSttMode(SttMode)` | `doppio` (`DUAL`), `whisper` (`WHISPER`), `sistema` (`SYSTEM`) |
| `parti_in_testo` | Apri con la tastiera (overlay) | `PampaiSettingsStore.setStartInText(Boolean)` | `on` / `off` |
| `servizio` | Servizio (per questa chat o di serie) | Se `ambito = "chat"` (default): imposta su `ModelSelection` il modello chat del provider verificato (gratuito o già abilitato); se `ambito = "predefinito"`: sposta il provider in testa ad `AiSettingsStore.setChatOrder(...)`. Se chiave non verificata: rifiuta con `[[impostazioni:chiavi]]` | `groq` / `gemini` / `openrouter` |
| `modello` | Modello specifico (per questa chat o di serie) | Risolve il modello nel catalogo dei provider verificati (id esatto o nome univoco). **PA-06 / Soldi:** su Groq/Gemini o OpenRouter gratuito (`AiFreeOnly.isFree`) o modello OpenRouter già attivo/pagato con `freeOnly == false` → **Subito, con Annulla** (`ModelSelection.save(cid, ...)` per `ambito = "chat"`, `AiSettingsStore.setChatModel` per `ambito = "predefinito"`). Su OpenRouter **non gratuito** con `freeOnly == true` oppure non ancora pagato/usato → **Con un tocco** (Classe B, § 2.2)! | id o nome del modello nel catalogo (es. `gemini-3.6-flash`, `openrouter/free`, `qwen/qwen3.8-27b`) |
| `ordine_servizi` | Ordine dei servizi | `AiSettingsStore.setChatOrder(List<ProviderId>)` (completa eventuali provider mancanti nell'ordine precedente, senza duplicati e senza `MISTRAL`) | lista separata da virgole (es. `gemini,groq,openrouter`) |
| `riserva_automatica` | Riserva automatica (failover) | `PampaiSettingsStore.setFailoverEnabled(Boolean)` | `on` / `off` |
| `ragionamento` | Impegno / ragionamento | `PampaiSettingsStore.setThinkingAuto(true)` per `auto`, oppure `AiSettingsStore.setThinking(level)` + `markThinkingExplicit()` per `basso`/`medio`/`alto` | `auto` / `basso` / `medio` / `alto` |
| `comandi_rapidi` | Comandi rapidi offline | `PampaiSettingsStore.setQuickCommands(Boolean)` | `on` / `off` |
| `oggi` | Cosa mostra «Oggi» (pronto per `.7b` e già persistito/leggibile/annullabile) | Nuova preferenza `todaySections: Set<String>` in `PampaiSettingsStore` (chiave DataStore `today_sections`, assente = `setOf("meteo", "trasporti")`). Supporta `azione = "imposta" | "aggiungi" | "togli" | "ripristina"` | lista fra `meteo`, `trasporti`, `calendario`, `scuola`, oppure `nessuno` / `tutto` / `predefinito` |
| `ricerca_web_servizio` | Ricerca sul web del servizio | Nuova preferenza `webSearchViaProvider: Boolean = true` in `PampaiSettingsStore` (chiave DataStore `web_search_via_provider`, assente = `true`), applicata davvero in `AssistantEngine.kt` (`remote.isEnabled(PampaiFlags.WebSearch) && pampai.webSearchViaProvider && ...`: il kill-switch remoto continua a vincere se spento) | `on` / `off` |
| `ricorda_da_solo` | «Ricorda da solo» (`autoSave` della memoria) | `MemoryRepository.setAutoSave(Boolean)` (rifiuta pulitamente se la cassaforte della memoria è in sola lettura) | `on` / `off` |
| `notifiche_risposte` | Notifiche delle risposte di Aria in background | Nuova preferenza `replyNotifications: Boolean = true` in `PampaiSettingsStore` (chiave DataStore `reply_notifications`, assente = `true`), rispettata davvero da `AssistantNotifications.showResult` (e `AssistantForegroundService`). Se manca il permesso Android `POST_NOTIFICATIONS` quando l'utente le accende, applica la preferenza e segnala di abilitarle da `[[impostazioni:permessi]]` | `on` / `off` |
| `tema` | Tema dell'app | `EngineSettingsStore.update { ... }` su `ThemeMode` + `amoledEnabled` (`amoled` → `ThemeMode.AMOLED` + `amoledEnabled = true`; `scuro` → `ThemeMode.DARK` + `amoledEnabled = false`; `chiaro` → `ThemeMode.LIGHT`; `sistema` → `ThemeMode.SYSTEM`) | `sistema` / `chiaro` / `scuro` / `nero` (alias `amoled`) |
| `azioni` | **(DC-20)** Azioni sul telefono e nelle app | `AiSettingsStore.setActionsEnabled(Boolean)` — **Subito, con Annulla**, nessun tocco. Funziona **anche quando le azioni sono spente** (`imposta` non chiama `requireActions()`) | `on` / `off` |
| `azioni_fidate` | **(DC-20)** «Azioni fidate» (senza conferma) | `PampaiSettingsStore.setTrusted(tool, Boolean)` — **Subito, con Annulla**, nessun tocco. **Cintura:** rifiuta sempre qualsiasi tool per cui `!PampaiConfirmationGate.canTrust(tool)` (inclusi `chiama`, `dimentica`, `ricorda`, `imposta`, `*_elimina`, `*_rimuovi`, `*_installa`) e rifiuta nomi di tool non esistenti / che non hanno `needsConfirmation == true` (quando `azione = "aggiungi"` o `imposta`) | nome del tool con `azione = "aggiungi"` o `"togli"` (o `nessuna` con `togli`/`imposta` per svuotare; es. `"evento_crea"`) |
| `politica_dati_openrouter` | **(DC-20)** Politica dei dati di OpenRouter | `AiSettingsStore.setOpenRouterDataPolicy(OpenRouterDataPolicy)` — **Subito, con Annulla**, nessun tocco | `account` / `nega` (alias `deny`, `escludi`, `privata`) |

### 2.2 Classe B — **Con un tocco** (`CONFIRM_TAP`)

Tutte e 4 le famiglie passano **sempre** da `ctx.confirmSafety("imposta", title, detail)` (foglio di conferma `FluidConfirmationRow`).
**Obbligatorio:** aggiungere `"imposta"` a `PampaiConfirmationGate.NEVER_TRUSTED`, così **nessuna conferma di `imposta` può mai essere saltata tramite azioni fidate**.

| Famiglia | Chiave `imposta` | Comportamento dopo conferma col tocco | Reversibilità / Undo |
|---|---|---|---|
| **1. Soldi** | `solo_gratuiti` (`off`), `modello` (modello OpenRouter a pagamento), `tetto_spesa` | - `solo_gratuiti = off`: chiede conferma («Spegnere "Solo modelli gratuiti"?» · «OpenRouter potrà usare anche modelli a pagamento.»). Confermato → aggiorna `modelStyle.copy(freeOnly = false)` via `ModelStyleEdits.update`. (`solo_gratuiti = on` è sicuro → Classe A subito con Annulla).<br>- `modello` a pagamento su OpenRouter: chiede conferma («Usare il modello a pagamento ‹nome›?» · se `freeOnly == true` dichiara esplicitamente che spegnerà anche «Solo modelli gratuiti»). Confermato → se serviva spegne `freeOnly` e imposta il modello (su `chat` o `predefinito`); Annulla ripristina sia il modello sia `freeOnly`!<br>- `tetto_spesa`: chiede conferma («Impostare il tetto giornaliero a N richieste?» / «Togliere il tetto giornaliero di richieste?»). Confermato → `PampaiSettingsStore.setSpendCapDailyRequests(Int?)` (`1..100_000` o `nessuno`/`off`). | **Sì**, card con **Annulla** + voce in «Cosa ho cambiato» |
| **2. Chiavi** | `chiavi` | **Aria NON vede mai il valore della chiave e NON scrive mai in `AiKeyStore`.** Se il parametro `valore` o `motivo` contiene qualcosa che sembra una chiave/segreto (`AiMemoryPolicy.looksSecret`), viene immediatamente rifiutato/ignorato senza mai loggarlo o salvarlo. Chiede conferma col tocco («Aprire "Chiavi e privacy"?» · «Aria non vede mai le chiavi: potrai aggiungerla, cambiarla o toglierla direttamente lì.»). Confermato → emette evento di apertura pagina `chiavi` (`openSettingsPage("chiavi")`) + restituisce chip `[[impostazioni:chiavi]]`. | Apertura pagina (`reversible = false`, nessuna modifica fatta da Aria) |
| **3. Cancellazioni chieste dall'utente** | `cancella_chat`, `cancella_cronologia`, `cancella_ricordi`, `cancella_dalle_app` | - `cancella_chat` (`valore = "corrente"` o id numerico): chiede conferma («Cancellare questa chat?»). Confermato → `conversations.delete(targetId)` + pulizia memoria processo (`onConversationDeleted`).<br>- `cancella_cronologia` (`valore = "tutto"`): chiede conferma («Cancellare tutta la cronologia delle chat?»). Confermato → `conversations.deleteAll()` + pulizia cache.<br>- `cancella_ricordi` (`valore = "tutto"`): chiede conferma («Cancellare tutti i ricordi?»). Confermato → `memory.forgetAll()`.<br>- `cancella_dalle_app` (`valore = "tutto"` oppure nome/pacchetto app): chiede conferma («Cancellare la cronologia di "Dalle app"?»). Confermato → `assistHistory.clear()` o `assistRevocations.clearAppHistory(pkg)`. | **Irreversibile** (`reversible = false`): card di ricevuta senza finto «Annulla», voce registrata in «Cosa ho cambiato» come «Non annullabile» |
| **4. Permessi** | `consenso_app`, `permesso_android` | - `consenso_app` (es. `valore = "Fluid Weather:consenti"` / `"Fluid Weather:blocca"` / `"Fluid Weather:chiedi"` / `"Fluid Weather:dimentica"`): risolve l'app fra quelle note (`host.policy.apps` / `host.consents.known()`). Chiede conferma col tocco (es. «Bloccare Fluid Weather su PampAI?»). Confermato → applica su `AiAssistHost` (`setAppConsent` / `setBlocked`, o `assistRevocations.forgetApp` per `dimentica`). Rispetta K7 (sbloccare senza consenso esplicito torna a `NotAsked`).<br>- `permesso_android` (`valore` fra `microfono`, `calendario`, `contatti`, `posizione`, `chiamate`, `notifiche`, `accesso_notifiche`, `non_disturbare`, `impostazioni_sistema`, `assistente`): chiede conferma col tocco («Aprire le impostazioni di Android per ‹permesso›?»). Confermato → apre la pagina di sistema corretta (tramite callback/intent di sistema) + restituisce chip `[[impostazioni:permessi]]` (o `[[impostazioni:assistente]]`). | `consenso_app` (eccetto `dimentica`) è **reversibile** con **Annulla**; `permesso_android` è apertura pagina (`reversible = false`) |

---

## 3. Le cinture di sicurezza (tassative)

1. **Contesti vietati (fail-closed prima di qualsiasi validazione o conferma):**
   - `ctx.fromExternalApp || ctx.surface == Surface.ASSIST` → **rifiuto immediato** (PA-21). `imposta` NON entra in `AssistToolTable`.
   - `ctx.locked` → **rifiuto immediato** (`LockscreenPolicy`).
   - `ctx.temporary` → **rifiuto immediato** (una chat temporanea non lascia tracce fuori di sé).
   - `ctx.rewrite` → **rifiuto immediato** (una riscrittura «Rigenera ▾» non cambia impostazioni).
   - `TurnPrivacy.privateTurn == true` → **rifiuto immediato**.
2. **Telefono bloccato (`LockscreenPolicy`):**
   - `impostazioni_pampai` **si legge** anche da bloccato (aggiunto a `LockscreenPolicy.allowedTools`); quando `ctx.locked == true`, `ImpostazioniPampaiTool` espone le impostazioni di PampAI **senza** dati personali/nomi di app collegate terze e chiarisce che da bloccato non si possono cambiare.
   - `imposta` resta **fuori** da `LockscreenPolicy.allowedTools` (e rifiuta comunque in `run()` se `ctx.locked == true`).
   - Aggiornare `LockscreenPolicyTest` di conseguenza, asserendo esplicitamente che `impostazioni_pampai` è presente da bloccato mentre `imposta` e `aggiorna_personalita` restano esclusi.
3. **Al più 3 cambi per messaggio:**
   - Serializzato tramite `ctx.withSettingsLock { ... }` (Mutex dedicato in `PampaiToolContext`) contro chiamate parallele nello stesso turno.
   - I primi 3 cambi applicati nello stesso messaggio passano; il **4° cambio** viene rifiutato con errore chiaro (`"al più 3 cambi di impostazioni per messaggio"`).
   - Limite di tentativi anti-pesca per messaggio (`MAX_ATTEMPTS_PER_MESSAGE = 6`).
4. **Provenienza dopo una lettura esterna («Dopo aver letto…») + card persistente:**
   - Usa `PersonalityProvenance.classify(ctx.traces, ctx.untrustedInput, ctx.priorOthersSource)`.
   - Se `reading.kind != NONE` (il turno ha letto una pagina web, una notifica, una mail, lo schermo, un testo condiviso o un'app collegata — o mail/notifiche negli scambi in finestra):
     - Il cambio registra `sourceLabel = reading.label` e `sticky = true`.
     - La card sotto la risposta mostra esplicitamente **«Dopo aver letto ‹fonte›»** (es. «Dopo aver letto una pagina web», «Dopo aver letto le notifiche», «Dopo aver letto una mail»).
     - **Resta visibile finché l'utente non tocca «Chiudi»** (non viene mai nascosta dentro un foglio «Vedi», e sopravvive al riavvio dell'app finché `settingDismissed == false`).
     - Se il cambio è Classe B (Con un tocco), la fonte è riportata anche nel dettaglio del foglio di conferma!
5. **Validazione stretta (`strictToolExecution = true`, PA-03):**
   - `ImpostaTool.parameters` definisce `chiave` con `enum` completo del catalogo, `valore` stringa, `ambito` con `enum = listOf("chat", "predefinito")`, `azione` con `enum = listOf("imposta", "aggiungi", "togli", "ripristina", "annulla")`, `motivo` facoltativo.
   - Qualsiasi chiave sconosciuta, valore di tipo errato o argomento non ammesso viene bloccato da `ToolArgumentValidator` / `AiOrchestrator` (`strictToolExecution = true`) prima che `ImpostaTool.run()` parta.
   - `ImpostaTool` imposta `override val awaitsConfirmation = true` (perché la conferma è condizionale sulla classe, esattamente come `RicordaTool`) e `override val isAction = false` (così gira anche quando `actionsEnabled == false`, permettendo di riaccendere `azioni`, e non richiede il ledger delle azioni esterne).

---

## 4. Voce: «Fatto. Di' "annulla" per tornare indietro»

1. Quando `ctx.mode == AskMode.VOICE` e `imposta` ha applicato un cambio reversibile:
   - Il testo restituito al modello da `ImpostaTool` include la nota esplicita:
     `a voce: rispondi in breve con "Fatto. Di' \"annulla\" per tornare indietro."`
2. **Annullamento vocale/testuale immediato («annulla»):**
   - Un comando rapido / scorciatoia contestuale in `AssistantEngine` (es. `VoiceUndoSettings` prima della chiamata al modello, attivo sia a voce che in chat quando `!locked && !fromExternalApp && !temporary && anchor !is Anchor.Regenerate`):
     - Se la domanda normalizzata è una frase breve di annullamento puro (`"annulla"`, `"annulla tutto"`, `"torna indietro"`, `"rimetti com'era"`, `"annulla il cambio"`, `"annulla l'ultimo cambio"`), controlla se l'ultimo messaggio `ASSISTANT` della conversazione corrente (o l'ultimo cambio recente in `SettingChangesStore` su questa conversazione entro 5 minuti) ha cambi `KIND_SETTING_CHANGED` non ancora annullati e reversibili.
     - Se sì: esegue subito l'undo reale tramite `SettingChangeExecutor.undo(...)`, aggiorna le card in Room (`undone = true`), e risponde localmente (zero token, immediato): `"Fatto, ho annullato il cambio."` (o `"Fatto, ho annullato i N cambi."`).
     - Se no: lascia proseguire la domanda normalmente (così `"annulla"` in altri contesti non viene intercettato a vuoto!).
   - Inoltre `imposta` supporta `azione = "annulla"` (con `chiave = "ultimo"` o una chiave specifica) per richieste in frasi più lunghe (es. «no scusa, annulla il cambio del tema che hai appena fatto»).

---

## 5. Persistenza, Undo e Pagina «Cosa ho cambiato»

### 5.1 `SettingChangesStore` (cifrato in `FluidVault`, Room fermo a v15)
- Sezione `FluidVault`: `"aria-setting-changes"` (`VaultAccess.Device()`), file `setting-changes.json`, con interfaccia `SettingChangesFiles` + `VaultSettingChangesFiles` + `InMemorySettingChangesFiles` (per i test) — stesso pattern collaudato di `PersonalityStore`.
- **Fail-safe read-only:** se la cassaforte non si legge o il JSON è corrotto, **non cancella e non sovrascrive mai nulla**; espone `readOnlyProblem` con «Riprova» nella UI.
- Ogni `SettingChangeRecord` salva:
  - `id: String`,
  - `key: String` (chiave del catalogo),
  - `title: String`,
  - `summary: String` (es. «Ho spento i suggerimenti»),
  - `beforeLabel: String`, `afterLabel: String`,
  - `beforePayload: String?`, `afterPayload: String?` (stato serializzato deterministico necessario per l'undo reale — **mai segreti/chiavi**; per `modello` su chat include `conversationId` + `ModelPolicy` precedente + eventuale `freeOnly` precedente; per `come_risponde` include `personalityVersionId`),
  - `scope: String?` (`chat` / `predefinito`),
  - `conversationId: Long?`, `messageId: Long?`,
  - `atMillis: Long`,
  - `sourceLabel: String?` (se dopo lettura esterna),
  - `sticky: Boolean` (vero se `sourceLabel != null`),
  - `reversible: Boolean`,
  - `undone: Boolean = false`, `undoneAtMillis: Long? = null`,
  - `stale: Boolean = false`, `statusNote: String? = null`.
- Conserva al più **200** voci recenti (le più vecchie oltre 200 escono in coda).
- **Undo reale (`SettingChangeApplier.undo(changeId)`):**
  - Rilegge lo stato corrente dell'impostazione toccata:
    - Se già `undone` → idempotente (`AlreadyUndone`);
    - Se `!reversible` → `NotReversible`;
    - Se il valore attuale **non coincide più** con `afterPayload` (l'utente o un altro cambio l'ha già modificata nel frattempo) → marca `stale = true` con nota chiara («Nel frattempo questa impostazione è già cambiata di nuovo.») senza sovrascrivere una scelta più recente!
    - Se coincide → ripristina `beforePayload` sullo store reale, marca `undone = true` in `SettingChangesStore` **e** aggiorna la card persistita sul messaggio Room (se presente)!

### 5.2 Card in chat e nel pop-up (`PersistedMemoryNotice` in Room v15)
- Estende `PersistedMemoryNotice` in `MemoryNoticeCodec.kt` con campi facoltativi aventi valori di default (100% retrocompatibile con Room v15):
  - `const val KIND_SETTING_CHANGED = "setting_changed"`
  - `val settingChangeId: String? = null`
  - `val settingKey: String? = null`
  - `val settingBefore: String? = null`
  - `val settingAfter: String? = null`
  - `val settingSource: String? = null`
  - `val settingSticky: Boolean = false`
  - `val settingDismissed: Boolean = false`
  - `val settingReversible: Boolean = true`
  - `val isSettingChange: Boolean get() = kind == KIND_SETTING_CHANGED`
- **Rendering (`SettingNoticeCard.kt` + `AnswerChipRow.kt` + `ChatMessages.kt` + `SessionCard.kt`):**
  - **Ogni cambio di impostazione ha la sua card** (al più 3 per messaggio, **non** nascoste dentro il raggruppamento `MemoryChangesCard` dei ricordi!).
  - Testo conciso: es. **«Ho spento i suggerimenti»** (`prima → dopo` in sottotitolo compatto se utile), pillola **Annulla** (se reversibile e non annullata/superata), pillola **Cronologia** (o click sulla card → apre «Cosa ho cambiato»).
  - **Quando `settingSticky == true` (cambio dopo lettura esterna):**
    - Mostra in evidenza la riga **«Dopo aver letto ‹fonte›»**;
    - Mostra anche la pillola **Chiudi** (`onDismissSetting`);
    - Resta visibile finché l'utente non tocca **Chiudi** (dopo «Chiudi», `settingDismissed = true` su Room e la card si chiude; se l'utente tocca «Annulla», l'impostazione torna com'era e la card mostra «Cambio annullato» con «Chiudi»).
  - Funziona identicamente in **`ChatMessages`** e nel pop-up sbloccato **`SessionCard` / `SessionController` / `PampaiSession`**.
  - Con `settingNotices` non vuote sul messaggio, il `ModelTip` non compare su quel messaggio e `UtilityChats` tiene automaticamente la chat in cronologia (`memoryNoticesJson` non vuoto).

### 5.3 Pagina «Cosa ho cambiato» sotto «Aria e tu»
- `SettingsDirectory.kt`:
  - Nuova voce `"cambi"` nel gruppo **`Aria e tu`**:
    - Titolo: **`Cosa ho cambiato`**
    - Sottotitolo: `Tutte le impostazioni cambiate da Aria, con Annulla`
    - Parole chiave ricerca: `cambi cambiato impostazioni aria annulla cronologia modifiche`
    - Gruppo: `settingsGroup(ARIA_AND_YOU, links, open, "personalita", "cambi", "ricordi", "promemoria")`
    - `testTag("settings-cambi")`
- `PampaiRoot.kt`:
  - Nuova rotta `Routes.SettingChanges = "setting-changes"`
  - `openSettingsSection("cambi")` → `navigate(Routes.SettingChanges)`
  - Chip `[[impostazioni:cambi]]` → `navigate(Routes.SettingChanges)`
  - Collegare anche l'event bus / flusso di navigazione per le aperture di pagina richieste da `imposta` dopo conferma (es. `chiavi`, `permessi`, `consensi`, `assistente`, pagina di sistema Android).
- `SettingChangesRoute.kt` + `SettingChangesViewModel.kt` (`feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/`):
  - `FluidScreen` con `FluidAmbient(tone = FluidHeroTone.Primary)`, titolo `"Cosa ho cambiato"`, sottotitolo `"Le impostazioni cambiate da Aria dalla chat o a voce."`, vetro su fondale Fluid (`FluidListGroup(glass = true)` / `FluidCard`).
  - Ogni voce mostra: titolo, `prima → dopo`, data/ora, eventuale «Dopo aver letto …», stato («Annullato» / «Superato» / «Non annullabile») e tasto **Annulla** (48 dp, TalkBack chiaro con `testTag` dedicati).
  - Stato vuoto + stato cassaforte illeggibile con «Riprova».

---

## 6. Prompt, PreRouter e Budget di gettoni

1. **`PromptBuilder.kt`:**
   - Aggiungere in `PromptContext` `val settingsTool: Boolean = false` (true quando `!external && !locked && !temporaryChat`, coerente con `personalityTool`).
   - Aggiungere **una sola riga compatta** (`SETTINGS_TOOL_LINE`) nella sezione `Regole:` quando `p.settingsTool == true`:
     `- Le impostazioni di PampAI le leggi con \`impostazioni_pampai\` e le cambi con \`imposta\`: i cambi sicuri partono subito con Annulla; soldi, chiavi, cancellazioni e permessi chiedono conferma col tasto.`
   - Aggiornare `PROMPT_VERSION` a `"20b.1"`.
   - Verificare che `PromptTokenBudgetTest.typicalTwoToolQuestionGrowsAtMost25` resti verde (<= +25%)!
2. **`PreRouter.kt`:**
   - Estendere la regola `PampaiGroup.ARIA` con parole mirate per le impostazioni di PampAI (senza rubare domande di `SISTEMA`/`NOTIFICHE`/`WEB`): es. `impostazion\w*`, `suggeriment\w*`, `vibrazione mentre scrivi`, `aptica`, `leggi le risposte`, `lettura ad alta voce`, `riserva automatica`, `solo (?:modelli )?gratuiti`, `tetto di spesa`, `azioni fidate`, `politica dei dati`, `ricorda da solo`, `comandi rapidi`, `tema (?:scuro|chiaro|nero|amoled|sistema)`, `chiavi api`, `usa (?:gemini|groq|openrouter)`, `cambia (?:servizio|modello|voce|tema)`, `cosa ho cambiato`.
   - Aggiungere casi di non-regressione in `PreRouterTest` (es. «metti la vibrazione» resta `SISTEMA`, «leggi le notifiche» resta `NOTIFICHE`, «spegni i suggerimenti» / «metti il tema scuro» / «usa Gemini» vanno ad `ARIA`).

---

## 7. Piano di prove richieste (Prova d'uscita di `piano.md:1057–1059`)

**Vincolo nomi `@Test`:** ogni nuovo metodo `@Test` DEVE avere nome **< 50 caratteri** (ASCII/camelCase conciso, niente frasi lunghe in backtick).

### 7.1 Unit test in `:core-assistant`
1. **`SettingCatalogAndImpostaTest`:**
   - Ogni singola impostazione della tabella di Classe A (`come_risponde`, `suggerimenti`, `aptica`, `vibrazione_mentre_scrive`, `lettura_risposte`, `motore_voce`, `voce_lettura`, `riconoscimento_vocale`, `parti_in_testo`, `servizio`, `modello` gratuito e già pagato, `ordine_servizi`, `riserva_automatica`, `ragionamento`, `comandi_rapidi`, `oggi`, `ricerca_web_servizio`, `ricorda_da_solo`, `notifiche_risposte`, `tema`, `azioni`, `azioni_fidate`, `politica_dati_openrouter`) viene cambiata tramite `imposta` e **annullata** tornando allo stato esatto precedente.
   - `azioni` si può riaccendere anche quando `actionsEnabled == false`.
   - `azioni_fidate` rifiuta `chiama`, `dimentica`, `ricorda`, `imposta`, `evento_elimina`, e nomi inventati.
   - `imposta` è in `PampaiConfirmationGate.NEVER_TRUSTED`.
2. **`ImpostaConfirmationClassTest`:**
   - Tutte e 4 le famiglie di Classe B (**soldi**: `solo_gratuiti=off`, modello OpenRouter a pagamento, `tetto_spesa`; **chiavi**: `chiavi` + rifiuto/non-salvataggio di segreti; **cancellazioni**: `cancella_chat`, `cancella_cronologia`, `cancella_ricordi`, `cancella_dalle_app`; **permessi**: `consenso_app`, `permesso_android`) **NON partono** se la conferma è negata (`REJECTED` / `TIMEOUT`), e partono solo dopo conferma (`CONFIRMED`).
   - Per `modello` a pagamento con `freeOnly == true`, la conferma spegne `freeOnly` e imposta il modello; Annulla ripristina sia il modello sia `freeOnly = true`.
3. **`ImpostaSafetyBeltsTest`:**
   - 3 cambi in uno stesso messaggio riescono; il **4° cambio** è rifiutato (anche con chiamate parallele via coroutine grazie al `Mutex`).
   - Dopo lettura esterna (`leggi_pagina`, `notifiche_recenti`, Pampa Mail, testo condiviso, `priorOthersSource`): la card e il record portano `sourceLabel` («Dopo aver letto…») e `sticky = true`.
   - Contesti vietati: `fromExternalApp`, `Surface.ASSIST`, `locked`, `temporary`, `rewrite`, `privateTurn` → tutti rifiutati senza toccare alcuno store.
   - `strictToolExecution`: `ToolArgumentValidator` rifiuta chiave ignota, campo extra o tipo errato prima di `run()`.
   - Voce (`AskMode.VOICE`): output di `imposta` include la formula `"Fatto. Di' \"annulla\" per tornare indietro"` e il turno vocale successivo `"annulla"` esegue l'undo reale localmente.
   - `ImpostazioniPampaiTool` legge tutte le sezioni dal catalogo unico; da bloccato (`locked = true`) legge senza esporre dati personali e senza cambiare nulla.
4. **`SettingChangesStoreTest`:**
   - Persistenza, limite 200 voci, undo su voce corrente, stale detection se modificata nel frattempo, fail-safe read-only su file corrotto/illeggibile (zero sovrascritture).
5. **`LockscreenPolicyTest`**, **`PreRouterTest`**, **`PromptTokenBudgetTest`**, **`UtilityChatsTest`:**
   - Aggiornati e tutti verdi; `impostazioni_pampai` ammesso da bloccato, `imposta` escluso; budget gettoni <= +25%; chat con card `KIND_SETTING_CHANGED` restano in cronologia.

### 7.2 UI & ViewModel test in `:feature-assistant`
1. **`SettingNoticeCardTest`:**
   - Card normale: titolo/testo, tasto **Annulla**, stato «Cambio annullato».
   - Card dopo lettura esterna (`sticky = true`): mostra **«Dopo aver letto …»**, tasto **Annulla** e tasto **Chiudi**; NON viene collassata dentro `MemoryChangesCard` anche con 2 o 3 cambi sullo stesso messaggio!
   - 3 cambi sullo stesso messaggio mostrano 3 card distinte, ciascuna col proprio Annulla.
2. **`SettingChangesRouteTest`:**
   - Pagina «Cosa ho cambiato» in «Aria e tu» (`SettingsDirectory`), ricerca per `"cambi"` / `"cosa ho cambiato"`, lista dei cambi con «Annulla» funzionante, stato vuoto, stato cassaforte illeggibile con «Riprova».
   - Pop-up `SessionCard`: card `KIND_SETTING_CHANGED` visibile con «Annulla» e «Chiudi».

---

## 8. Consegna attesa sul ramo `origin/f12/20b-comandabile`

1. Commit puliti e atomici su `f12/20b-comandabile` spinti su `origin/f12/20b-comandabile` (senza toccare `main` né `engine/`).
2. Verifica completa fresca su Cloud VM (`--rerun` dopo svuotamento XML) su `:core-assistant:testDebugUnitTest`, `:feature-assistant:testDebugUnitTest`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:verificaMetodiDexDebug` — tutti **PASS** con 0 errori e 0 fallimenti.
3. `git diff --check origin/main..HEAD` pulito (exit 0, zero spazi finali).
4. Report sintetico in `docs/piano-4.0/F20b-report.md` con: commit SHA, tabella XML fresca dei 3 moduli, esito lint/dex/budget gettoni, mappa dei file toccati e nota su eventuali scelte di dettaglio.
