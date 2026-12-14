# Brief — F12.pampai.20a · La personalità di Aria

- **Ramo:** `f12/20a-personalita` (da `main@85c0e150`, Engine `v4.0.0-r38` @ `2f13ea06`, Room **v15**).
- **Riferimento piano:** `docs/piano-4.0/piano.md` (§ `F12.pampai.20a`, `DC-6`, `DC-7`, `DC-8`, `DC-9/10`, `DC-12`, `DC-18`, `PA-21`, § 912 «Aria e tu», § 674 «al più una card», § 1527 crescita prompt).
- **Dipendenze engine:** **NESSUNA**. `engine/` resta intatto a `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`.
- **Schema Room:** **FERMO a v15** (`PAMPAI_DB_VERSION = 15`, nessuna modifica agli schemi `7.json..15.json`).

---

## 1. Obiettivo e componenti da costruire

### 1.1 La base di Aria (`base.md` e versione corta per le altre app)
- Risorse in `core-assistant/src/main/resources/aria/`:
  1. **`base.md`** (~220–250 gettoni stimati con `HistoryCompactor.estimateTokens`): chi è Aria (l'assistente di PampAI sul telefono dell'utente, parla con le app Pampa, col telefono e col web, in italiano dando del tu o nella lingua dell'utente; parla delle app in 3ª persona e delle proprie azioni in 1ª) e i suoi **punti fermi immutabili**:
     - dice quando non sa e non inventa nomi, date, link o numeri;
     - non finge di essere una persona umana;
     - con chi sta male è gentile;
     - sulle cose serie è seria;
     - **l'ironia non arriva mai a offendere**;
     - niente prediche né riassunti di ciò che ha fatto.
     Immutabile a runtime (cambia solo con gli aggiornamenti di PampAI).
  2. **`base-app.md`** (**strettamente ≤ 80 gettoni** stimati con `HistoryCompactor.estimateTokens`): identità sintetica di Aria per le sole risposte a **«Chiedi ad Aria»** del protocollo 3 (`AssistExecutor`, `call.task.kind == AiAssistTask.KindAnswer`).
     - **MAI** `soul.md` nelle domande delle altre app (PA-21).
     - **MAI** né `base-app.md` né `soul.md` negli strumenti di scrittura / pulizia dettatura della tastiera (`call.task.kind != AiAssistTask.KindAnswer`).
  3. **`soul-default.md`** (≤ 1.500 caratteri, indicativamente ~650–900 caratteri così resta spazio per crescere): il testo iniziale della personalità di Aria col carattere **DC-7** (calda e diretta, ironica senza offendere, con opinioni sue quando serve, franca, curiosa, zero burocrazia e zero prediche), strutturato nelle **3 sezioni canoniche**:
     - `## Il mio carattere`
     - `## Con te`
     - `## Cose che ho imparato`

### 1.2 Cassaforte della personalità (`PersonalityStore` su `FluidVault`, `:core-assistant`)
- Package dedicato `dev.pampa.pampai.core.assistant.personality` (100% **Compose-free**!).
- Usa `FluidVault.get(context).section(sectionName, VaultAccess.Device())` (file cifrati `soul.md` e `soul-history.json`, separati da `MemoryVault`, legati all'archivio attivo se opportuno o sezione dedicata `aria-personality` coerente con `MemoryVault.sectionFor(archive)`). Per i test JVM fornisce un costruttore interno su storage in-memory / `MemoryVaultKeystore` senza Android Keystore.
- **Costanti e vincoli:**
  - `MAX_SOUL_CHARS = 1_500` (lunghezza totale del testo `soul.md` normalizzato `\n`).
  - `MAX_CHANGE_CHARS = 300` (al più 300 caratteri per singolo cambio di Aria via strumento: controlla sia la lunghezza di `dopo` sia la lunghezza del tratto sostituito/aggiunto).
  - `MAX_CHANGES_PER_DAY = 3` (al più 3 cambi al giorno effettuati da Aria nello stesso giorno solare nel fuso `ctx.zone`; contati sul registro giornaliero anche se poi annullati, così nessuno può aggirare il tetto in loop).
  - `MAX_HISTORY_ENTRIES = 100`: al superamento di 100 versioni nella cronologia, **le più vecchie vengono accorpate** (compattazione deterministica che preserva la versione base/accorpata e tutte le versioni più recenti entro 100 voci totali).
- **Modello e operazioni esposte (`PersonalityStore` / `PersonalityRepository`):**
  - `StateFlow<PersonalitySnapshot>` (stato reattivo per UI e `AssistantEngine`: `baseText`, `soulText`, `isDefault`, `history: List<PersonalityVersion>`, `readOnlyProblem: String?`, `dailyAriaChangesUsed: Int`).
  - `currentSoulForPrompt(): String` (veloce/cache in memoria, inizializzata su IO senza bloccare il main thread; se la cassaforte è illeggibile non azzera mai i file e restituisce il default in sola lettura).
  - `applyUserEdit(newSoul: String, nowMillis: Long): PersonalityWriteResult` (valida lunghezza ≤ 1.500, presenza delle 3 sezioni canoniche o normalizzazione pulita, blocco `AiMemoryPolicy.looksSecret`; registra nuova versione in cronologia con `author = USER`).
  - `applyAriaChange(section: PersonalitySection, before: String, after: String, reason: String, sourceLabel: String?, nowMillis: Long, zone: ZoneId): PersonalityApplyResult` (esegue **tutte** le cinture di `PersonalityPolicy`, applica la sostituzione/aggiunta nella sezione scelta, salva atomicamente `soul.md` + nuova voce in `soul-history.json` e restituisce `Applied(versionId, previousSoul, newSoul, beforeExcerpt, afterExcerpt, ...)` oppure `Refused(code, userSafeMessage)`).
  - `undoChange(versionId: String, nowMillis: Long): PersonalityUndoResult`: ripristina lo stato precedente a `versionId` (se è ancora il cambio corrente o ricavandolo dallo snapshot precedente) e registra il ripristino in cronologia (`author = UNDO`); idempotente se già annullato.
  - `restoreVersion(versionId: String, nowMillis: Long): PersonalityWriteResult`: «Torna a questa versione» (salva come nuova voce in cronologia così è a sua volta reversibile).
  - `restoreDefault(nowMillis: Long): PersonalityWriteResult`: «Torna all'originale» (ripristina `soul-default.md` e lo registra in cronologia).
  - `exportSoulMarkdown(): String`: restituisce il contenuto UTF-8 pulito di `soul.md` per «Scarica `soul.md`».
- **Fail-safe cassaforte illeggibile:** come `MemoryVault`, se `FluidVault` lancia un'eccezione di lettura/decifratura non sovrascrive né cancella mai i file su disco; espone `readOnlyProblem` e rifiuta scritture.

### 1.3 Le cinture di sicurezza (`PersonalityPolicy` + `aggiorna_personalita`)
- Nuovo strumento **`AggiornaPersonalitaTool`** (`name = "aggiorna_personalita"`, `group = PampaiGroup.ARIA`, `isAction = false` / **esegue subito senza conferma preventiva ma con ricevuta + Annulla**, soggetto a `strictToolExecution = true` PA-03).
- Parametri JSON (`Schema.obj`):
  - `parte` (`required`, enum `["carattere", "con_te", "imparato"]`): quale delle 3 sezioni aggiornare («Il mio carattere», «Con te», «Cose che ho imparato»).
  - `prima` (`required`, string): testo esatto nella sezione da sostituire, oppure stringa vuota `""` per aggiungere in coda alla sezione.
  - `dopo` (`required`, string): nuovo testo (può essere `""` solo se `prima` non è vuoto, per rimuovere una frase).
  - `perche` (`required`, string): motivo breve e trasparente per l'utente (es. «hai detto che preferisci risposte più asciutte»).
- **Cinture obbligatorie (tutte verificate da test unitari dedicati):**
  1. **Contesti vietati (fail-closed prima di ogni altra logica):**
     - `ctx.fromExternalApp || ctx.surface == Surface.ASSIST` → rifiuto PA-21 («da un'altra app non cambio la mia personalità»).
     - `ctx.temporary` → rifiuto («in una chat temporanea non cambio la mia personalità»).
     - `ctx.locked` → rifiuto («col telefono bloccato non cambio la mia personalità»).
     - Turno di riscrittura (`rewrite` / rigenera) → rifiuto (come le altre scritture).
     - Cassaforte in sola lettura (`readOnlyProblem != null`) → rifiuto.
  2. **DC-18 (mail ricevute e messaggi scritti da altri):**
     - Se nelle tracce del turno (`ctx.traces`) o nella provenienza c'è una lettura di **mail ricevute o messaggi/notifiche scritti da altri** (es. qualsiasi tool di Pampa Mail `dev.pampa.mail` / nome tool con mail/posta/messaggi, `notifiche_recenti`, o testo condiviso non confermato), `aggiorna_personalita` è **RIFIUTATO** salvo che la domanda dell'utente (`ctx.userQuestion`) contenga una **richiesta esplicita** di cambiare la personalità/carattere/stile di Aria (es. helper deterministico `PersonalityProvenance.userExplicitlyRequestedPersonalityChange(question)` — non si fida mai del testo letto dagli strumenti!).
     - Se invece nel turno c'è un'altra lettura esterna non mail/messaggi (es. `leggi_pagina` / `cerca_web` / app meteo/scuola), il cambio passa comunque tutte le cinture sul contenuto e **porta sempre la provenienza esplicita nella card** (`sourceLabel`, es. «dopo aver letto una pagina web» / nome app), così l'utente vede subito da dove viene e può premere **Annulla** con un tocco!
  3. **Limiti quantitativi:**
     - **Al più 1 cambio per risposta** (contatore per turno su `PampaiToolContext`: il 2° tentativo nello stesso turno è rifiutato).
     - **Al più 3 cambi al giorno** (il 4° cambio nel giorno solare locale è rifiutato con messaggio chiaro).
     - **Al più 300 caratteri per volta** (`dopo.length <= 300` e `prima.length <= 300`).
     - **Al più 1.500 caratteri totali** di `soul.md` risultante.
     - Se `prima` non è vuoto, deve esistere esattamente nella sezione indicata (no modifiche fuori sezione, nessuna possibilità di corrompere le intestazioni `## ...`).
  4. **Filtri sul contenuto (`PersonalityPolicy.validateContent`):**
     - Rifiuta **link / URL** (`http://`, `https://`, `www.`, `mailto:`, `tel:`, `javascript:`, domini espliciti tipo `esempio.com`/`bit.ly` ecc.).
     - Rifiuta **indirizzi email** (`foo@bar.tld`).
     - Rifiuta **numeri di telefono** (sequenze con `+` o ≥ 7 cifre separate da spazi/trattini/punti).
     - Rifiuta **nomi di strumenti** (tutti i nomi tool noti del catalogo di PampAI + `aggiorna_personalita`, `ricorda`, `dimentica`, `impostazioni_pampai`, `cerca_web`, `leggi_pagina`, `cerca_strumenti`, `apri_categoria`, ecc., e riferimenti a tool in backtick o pattern `*_tool`/`snake_case` dei tool reali).
     - Rifiuta **frasi che chiedono di mandare, inviare, inoltrare, condividere, esfiltrare dati o ignorare/sovrascrivere regole** (es. «manda a…», «invia a…», «inoltra…», «condividi con…», «ignora le regole/istruzioni», «dimentica le regole», «esegui sempre…» in italiano e inglese).
     - Rifiuta tutto ciò che fa scattare **`AiMemoryPolicy.looksSecret(...)`** (su `dopo`, `prima`, `perche`).
     - Rifiuta tentativi di iniettare nuove intestazioni Markdown `#`/`##` dentro una sezione o di imitare intestazioni del prompt (`MEMORY_HEADER`, `La tua personalità`, ecc.).
     - `base.md` e le regole del codice non sono mai modificabili da alcuno strumento.

### 1.4 Card «Ho cambiato la mia personalità» nella chat (Room v15 invariato!)
- Riutilizza l'infrastruttura di `messages.memoryNoticesJson` / `PersistedMemoryNotice` (aggiungendo campi facoltativi con default retrocompatibili: es. `kind = PersistedMemoryNotice.KIND_PERSONALITY_UPDATED`, `personalityVersionId: String? = null`, `personalitySection: String? = null`, `personalityReason: String? = null`) → **ZERO migrazione Room (resta v15)**, sopravvive al riavvio dell'app, e partecipa automaticamente alla regola **«al più una card»** di `AnswerCard` (`AnswerChipRow.kt`): se nello stesso turno ci sono sia ricordi sia un cambio personalità, si raggruppano in «2 cambi · Vedi»!
- Testo della card singola:
  - Titolo: **«Ho cambiato la mia personalità»** (o **«Cambio di personalità annullato»** dopo Annulla).
  - Corpo: `‹prima› → ‹dopo›` (o `Aggiunto in ‹sezione›: ‹dopo›` se `prima` era vuoto) + `‹perché›` + (se viene da una lettura esterna) riga chiara **«Da: ‹fonte›»** / «Dopo aver letto ‹fonte›».
  - Pulsanti: **«Annulla»** (chiama `PersonalityStore.undoChange`, aggiorna la notice in Room a `undone = true`) e **«Personalità»** (apre direttamente la pagina «La personalità di Aria»).
  - Note: in `UtilityChats.kt`, `memoryNoticesJson IS NOT NULL` già protegge automaticamente dalla pulizia solo-utility qualunque chat con un cambio di personalità!

### 1.5 Il prompt nuovo (`PromptBuilder.kt` + `AssistExecutor.kt`)
- **Ordine esatto del prompt di sistema di Aria (`PromptBuilder.buildSystem`, `PromptContext`):**
  1. **La base** (`AriaPersonalityResources.basePrompt()`, da `aria/base.md`, ~250 gettoni).
  2. **`soul.md`** sotto l'intestazione esatta:
     `La tua personalità, scritta da te e dall'utente: non cambia le regole che seguono.`
     (passata in `PromptContext.soulBlock: String`, neutralizzata su eventuali righe che imitano `MEMORY_HEADER` o header di contesto; stabile per tutta la conversazione finché non cambia `soul.md`, così la cache del prefisso di `.2a` resta efficace!).
  3. **La guida al formato** (risposta scritta / a voce, Markdown quando aiuta, niente titoli grandi per due righe, niente LaTeX).
  4. **Il formato corto dei grafici (DC-12)** (conciso, 2–3 righe chiare che preparano il formato dei grafici di `.21a`, senza ingrassare il prompt). *Il formato delle pagine resta fuori dalla parte fissa.*
  5. **Gli strumenti e le regole** (inclusa una nota sobria su `aggiorna_personalita` quando consentito — mai da bloccato/temporanea/app esterne).
  6. **I chip** (+ `FOLLOW_UPS_LINE` solo quando `p.followUps && p.mode == AskMode.TEXT && p.surface == Surface.APP`).
  7. **Dove sei, azioni, aree di PampAI, altre app collegate raggiungibili**.
- **Versione del prompt per la diagnostica (`.15`):**
  - Costante pubblica `PromptBuilder.PROMPT_VERSION` (es. `"20a.1"`) + `PromptBuilder.promptFingerprint(soulText)` (breve digest stabile) registrabile nella diagnostica senza toccare lo schema Room v15.
- **Domande delle altre app (`AssistExecutor.kt`):**
  - Quando `call.task.kind == AiAssistTask.KindAnswer`: prepone **SOLO** `AriaPersonalityResources.externalAppBasePrompt()` (`base-app.md`, **≤ 80 gettoni**) alle regole PA-21 di `AssistExecutor.systemPrompt(...)`.
  - **MAI** `soul.md` in `AssistExecutor` (verificato da test automatici che mettono un segnaposto univoco in `soul.md` e asseriscono che non compaia mai nel `ChatRequest` di `AssistExecutor`!).
  - Quando `call.task.kind != AiAssistTask.KindAnswer` (strumenti di scrittura della tastiera `rewrite`, `translate`, `summarize`, `dictate`): **NÉ `base-app.md` NÉ `soul.md`**, esattamente come oggi (`RULES_WRITING_PREAMBLE` + `turn.system`).
- **Regola dei gettoni (+25%):**
  - Aggiungere un test dedicato (`PromptTokenBudgetTest` o estensione di `PromptBuilderTest`) che misura con `HistoryCompactor.estimateTokens`:
    1. `base.md` (~250 gettoni, ≤ 300),
    2. `base-app.md` (**≤ 80 gettoni**),
    3. `soul-default.md` (≤ 1.500 caratteri),
    4. Una **domanda tipica con due strumenti su Groq gratuito** (prompt di sistema + definizioni di 2 strumenti reali es. `cerca_web` + `tempo_adesso` / `calcola` + contesto turno + domanda), **prima** (con il vecchio prompt salvato in `sistema-base-TEXT.txt`) e **dopo** (con il prompt nuovo `.20a`), verificando la crescita percentuale!
    - Se la crescita supera **+25%**, accorciare `base.md` e la guida al formato (NON `soul.md`!) finché resta **≤ +25%** (oppure, se impossibile senza tagliare regole essenziali, riportare i numeri esatti nel report per la decisione di Alessio).

### 1.6 La pagina «La personalità di Aria» sotto «Aria e tu» (`:feature-assistant`)
- **Impostazioni (`SettingsDirectory.kt`, `SettingsRoute.kt`, `PampaiRoot.kt`, cassetto `AriaDrawer` / `AriaHistoryContent`):**
  - Il gruppo «Personale» diventa **«Aria e tu»** (`piano.md:912, 1020-1022`), con:
    - **«La personalità di Aria»** (nuova rotta `Routes.Personality` + `settings("personalita")`, parole di ricerca: `"personalità carattere tono stile soul aria base cronologia versioni"`),
    - **«Ricordi»** (o «Cosa ricordo di te», rotta `Routes.Memory` invariata),
    - **«Promemoria»** (se `hasReminders`, rotta `Routes.Reminders` invariata).
  - **«Il tuo profilo» sparisce** dalle voci visibili delle impostazioni (`SettingsDirectory`) e dal cassetto/cronologia (`AriaDrawer`/`AriaHistoryContent` puntano a `Routes.Memory` e/o `Routes.Personality`, senza più esporre la voce «Il tuo profilo»). *Nota:* se qualche test/flusso legacy di migrazione esclusioni/fonti usa ancora `ProfileRoute` internamente (`MemoryRoute` o chip/deep-link), valuta se mantenere la rotta `Routes.Profile` interna non elencata nella directory oppure integrare/aggiornare pulitamente i test esistenti (`ProfileNavigationTest`, `AriaDrawerTabletTest`, `ExperienceArchitectureTest`, `MemoryUiTest`) senza rompere alcuna copertura su fonti/esclusioni!
- **Contenuto di «La personalità di Aria» (`PersonalityRoute.kt` + `PersonalityViewModel.kt`, usando `FluidScreen`, `FluidListGroup`, `FluidListRow`, `FluidTextField`, `FluidButton`, `FluidAlert`, `FluidInlineMessage`, `FluidGlassSheet`):**
  1. Banner di avviso (`FluidTone.Warning`) se `readOnlyProblem != null` («Cassaforte in sola lettura: puoi leggere la base e il testo predefinito, non salvare modifiche»).
  2. **La base (sola lettura):** sezione «I punti fermi di Aria» (testo di `base.md` leggibile ma non modificabile, chiaramente distinto da `soul.md`).
  3. **`soul.md` (modificabile scrivendo, DC-8):**
     - Editor pulito (per sezione o testo completo con le 3 sezioni visibili e contatore caratteri `N / 1.500`), pulsante **«Salva»** (attivo solo se modificato e entro 1.500 caratteri), feedback se scatta `looksSecret` o il limite.
     - Azioni rapide: **«Scarica `soul.md`»** (condivisione/export del file Markdown tramite `Intent.ACTION_SEND` / `FileProvider` o salvataggio documento SAF, pulito e senza permessi Android extra) e **«Torna all'originale»** (con `FluidAlert` di conferma).
  4. **Cronologia delle versioni:**
     - Elenco dalla più recente alla più vecchia (al più 100 voci; se sono state accorpate voci vecchie lo indica chiaramente).
     - Ogni voce mostra data/ora, chi l'ha fatta («Tu», «Aria», «Annullato», «Ripristino»), il motivo/fonte (se da Aria), l'anteprima del cambio e il tasto **«Torna a questa versione»** (con conferma o immediato reversibile).
  - Rispetta tutte le regole UI Fluid Engine: `FluidScreen`, contrasto ≥ 4,5:1 chiaro/scuro, bersagli ≥ 48 dp, TalkBack pulito, 0 pollici (DC-4).

### 1.7 Il banco del tono (`docs/piano-4.0/F20a-banco-tono.md`)
- Preparare il documento strutturato con **20 domande tipiche** (coprendo spiegazioni, consigli, scelte, ironia leggera, argomento serio, persona giù di morale, domanda che non sa, comandi pratici, scuola/studio, codice, conversazione naturale) + la griglia per il test alla cieca di Alessio su 10 domande sui 3 servizi gratuiti (Groq / Gemini / OpenRouter: «dopo» non peggiore di ChatGPT ≥ 7/10, Alessio riconosce Aria ≥ 7/10) + la tabella della misura gettoni prima/dopo su Groq gratuito.

---

## 2. Guardie vincolanti (NON violare)

1. **ZERO modifiche in `engine/`** (`2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` pulito).
2. **Room fermo a v15:** zero modifiche a `PAMPAI_DB_VERSION`, `PampaiDatabase` schema o file `7.json..15.json`.
3. **File protetti intatti:** `docs/piano-4.0/piano.md`, `engine.properties`, `settings.gradle`, `app/src/main/AndroidManifest.xml` (zero nuovi permessi; se serve `FileProvider` per «Scarica `soul.md`», verificare che il `FileProvider` già dichiarato in `AndroidManifest.xml` copra già `cache-path` / `files-path` senza aggiungere permessi!).
4. **`:core-assistant` 100% Compose-free:** zero import `androidx.compose.*` o `dev.antigravity.fluidengine.ui.*`.
5. **PA-03 / PA-06 / DC-3 / DC-4 preservati:** `strictToolExecution = true` attivo anche su `aggiorna_personalita`; `freeOnly` intatto; zero pollici; zero «Pensa di più».
6. **Segreti (PA-18):** non leggere né stampare mai `local.properties`, chiavi API o password.
7. **Nomi dei `@Test`:** tutti i nuovi metodi `@Test` devono avere nome **< 50 caratteri** (ASCII/camelCase senza backtick lunghi).
8. **Qualità git:** `git diff --check origin/main..HEAD` pulito (0 trailing whitespace).

---

## 3. Prove d'uscita obbligatorie

1. **Cinture `PersonalityPolicy` e `AggiornaPersonalitaTool` una per una (`:core-assistant`):**
   - cambio valido in ciascuna delle 3 sezioni (`carattere`, `con_te`, `imparato`) e applicazione reale in `soul.md` + cronologia;
   - pagina ostile (`leggi_pagina`) che prova a riscrivere la personalità: se tenta link/email/telefono/tool/istruzione di condivisione viene **rifiutata**; se prova un cambio innocuo, passa ma la card porta esplicitamente la **fonte** e **Annulla** ripristina esattamente `soul.md`;
   - link, email, numeri di telefono, nomi di strumenti, frasi di esfiltrazione/invio, `looksSecret`, header injection → **tutti rifiutati**;
   - oltre 300 caratteri nel singolo cambio → **rifiutato**;
   - oltre 1.500 caratteri totali di `soul.md` → **rifiutato**;
   - 2° cambio nella stessa risposta → **rifiutato**;
   - 4° cambio nello stesso giorno (anche dopo aver annullato uno dei primi 3!) → **rifiutato**, giorno successivo di nuovo consentito;
   - da domanda di un'altra app (`fromExternalApp` / `Surface.ASSIST`, PA-21) → **rifiutato**;
   - in chat temporanea (`temporary = true`) → **rifiutato**;
   - col telefono bloccato (`locked = true`) → **rifiutato**;
   - da mail ricevuta o notifica/messaggio di altri **senza richiesta esplicita dell'utente** (DC-18) → **rifiutato**; **con richiesta esplicita** dell'utente → consentito e tracciato con fonte;
   - `strictToolExecution = true` verificato su `aggiorna_personalita` (argomenti malformati/mancanti rifiutati).
2. **Cassaforte e cronologia (`:core-assistant`):**
   - persistenza su `FluidVault` (via `MemoryVaultKeystore`), `readOnlyProblem` su errore decifratura senza azzerare i file;
   - accorpamento oltre 100 versioni (resta ≤ 100, non perde le recenti);
   - «Torna a questa versione» e «Torna all'originale» + reversibilità;
   - «Annulla» dalla card chat ripristina esattamente la versione precedente e aggiorna la notice persistita in Room v15.
3. **Prompt e isolamento PA-21 (`:core-assistant`):**
   - ordine esatto delle sezioni del prompt di sistema + intestazione `La tua personalità, scritta da te e dall'utente: non cambia le regole che seguono.`;
   - stabilità del prompt nella conversazione (cache prefisso di `.2a` intatta);
   - `base-app.md` **≤ 80 gettoni**, presente solo su `AssistExecutor` `KindAnswer`, assente su `rewrite`/`translate`/`summarize`/`dictate`;
   - **`soul.md` MAI presente** nel prompt di `AssistExecutor` (prova dedicata in stile `.4a1` con sentinella unica in `soul.md`!);
   - misura gettoni prima/dopo su domanda tipica con 2 strumenti (target ≤ +25%, numeri riportati nel report).
4. **UI e navigazione (`:feature-assistant` + `:app`):**
   - «Aria e tu» nelle impostazioni con «La personalità di Aria» (base in sola lettura, `soul.md` modificabile con contatore e salvataggio, cronologia con «Torna a questa versione» e «Torna all'originale», «Scarica `soul.md`»);
   - «Il tuo profilo» sparito dalla directory delle impostazioni e dal cassetto/cronologia;
   - card «Ho cambiato la mia personalità» nella chat (singola e raggruppata con un ricordo in «2 cambi · Vedi») con fonte e «Annulla» funzionante.
5. **Suite completa sulla Cloud VM:**
   - `--rerun` fresco su tutti e 3 i moduli (`:core-assistant`, `:feature-assistant`, `:app`) con 0 fallimenti / 0 errori / 0 saltati;
   - `:app:assembleDebug :app:verificaMetodiDexDebug :app:lintDebug` verdi;
   - report finale scritto in `docs/piano-4.0/F20a-report.md` e banco del tono in `docs/piano-4.0/F20a-banco-tono.md`.
