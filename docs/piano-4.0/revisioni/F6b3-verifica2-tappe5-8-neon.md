# Verbale di verifica indipendente — Giro 2 — PampAI `F12.pampai.6b3` (Tappe 5–8)

- **Ruolo:** Critico Indipendente — Giro 2 (Gemini 4 Neon high)
- **Worktree:** `D:\t3-worktrees\pampai\f12-6b3`
- **Commit verificato:** `9c68fd6346fe558cbb7f76fcb6d6bff6cb064221`
- **Micro-delta esaminato:** `bb09706..9c68fd6` (2 commit: `84414783` fix DC-1/DC-2/N-1 + verbale giro 1, `9c68fd63` aggiornamento `F6b3-report.md`; 4 file toccati) · delta intero Tappe 5–8: `e5aa421..9c68fd6`
- **Engine agganciato:** `35bafaddc529c5329f5ecae57abae5e5f8b503af` (`HEAD^{tree}` `9301b4a2e3d4d805476e1be4cc495eb5ac6fd37e`, pulito)
- **Modalità verifica:** sola lettura su codice, test, git, XML e APK su disco · **Gradle NV · dispositivo NV** · `local.properties` e segreti mai letti
- **Base di partenza:** `docs/piano-4.0/revisioni/F6b3-verifica-tappe5-8-neon.md` (Giro 1: 0 `B-`, 2 `DC-`, 6 `N-`)
- **Verdetto finale:** **`PRONTO PER COLLAUDO`** (**0 bloccanti (`B-`) · 0 da correggere (`DC-`) · 2 note editoriali (`N-2.1`, `N-2.2`)**)

---

## 1. Controlli meccanici

| Controllo | Esito | Evidenza su git / disco |
|---|---|---|
| `HEAD` esatto e stato worktree | OK | `9c68fd6346fe558cbb7f76fcb6d6bff6cb064221`; `git status --short` pulito prima della stesura di questo verbale |
| `git diff --check` | OK | Exit `0` sia su `bb09706..9c68fd6` sia sull'intero `e5aa421..9c68fd6` |
| `engine/` fermo e pulito | OK | `HEAD` == `35bafaddc529c5329f5ecae57abae5e5f8b503af`, `HEAD^{tree}` == `9301b4a2e3d4d805476e1be4cc495eb5ac6fd37e`, `git -C engine status --short` vuoto |
| File protetti e Room v15 | OK | Nel micro-delta `bb09706..9c68fd6` modificati solo `ChatRoute.kt`, `ChatScrollPageTest.kt`, `F6b3-report.md` e il verbale giro 1; `core-assistant/schemas/` (Room v15), `piano.md`, `STATO.md`, manifest e composer intatti su `5e16433..9c68fd6` |
| Lunghezza nuovi `@Test` (< 50 car.) | OK | `queuedAfterFailedStillRevealsTurn` = **33 car.**; `cancelRevealWhenLiveReturnsIdle` = **31 car.** |

---

## 2. Verifica puntuale dei rilievi del Giro 1

### 2.1 `DC-1` — Chiuso (`ChatRoute.kt:269–302` + `ChatScrollPageTest.kt:331–357`)
- **Logica di produzione:** all'incremento di `queuedStarts`, `ChatRoute` registra `queuedStartLive = state.live` e azzera `queuedSawBusy = false` (`:281–282`), marcando `queuedSawBusy = true` appena `awaitingQueuedQuestion && state.live?.isBusy == true` (`:284`). Il reset di `awaitingQueuedQuestion` in assenza di `fresh` scatta solo se `((live is AssistantState.Failed || live is AssistantState.Cancelled) && live !== queuedStartLive) || (live == null && queuedSawBusy)` (`:294–300`).
  - Se la coda parte su `flushQueue(Failed)` mentre `state.live` porta ancora il vecchio `Failed` del turno precedente, `live !== queuedStartLive` è falso (uguaglianza referenziale) e `queuedSawBusy` è falso: `awaitingQueuedQuestion` resta attivo fino all'arrivo della domanda in Room (`fresh != null`), chiamando `currentRevealTurn(turnKey(fresh.parentId))` se `scroll.following.value`.
  - Se invece la nuova domanda in coda fallisce o viene annullata prima di Room (anche con campi uguali, nuova istanza `!==`), o torna `Idle` (`live == null`) dopo essere stata `isBusy`, `awaitingQueuedQuestion` e `queuedSawBusy` vengono ripuliti correttamente.
  - Verificato anche il caso `throttledState` fermo in `delay(66)` su `Answering`: `AssistantRuntime.enqueue` (`AssistantRuntime.kt:329`) scrive `Working` su `stateFlow` prima che `_queuedStarts` cresca e `liveAnswer` è uno `StateFlow` conflato (`ChatViewModel.kt:500–506`), quindi non può mai arrivare un `Idle` intermedio del turno precedente.
- **Discriminanza del test `queuedAfterFailedStillRevealsTurn`:** verificata. Il test mette in coda una domanda mentre il runtime è `Working`, poi emette `AssistantState.Failed(...)` (che attiva `flushQueue(Failed)` -> `_queuedStarts++` mentre `state.live` resta il vecchio `Failed`), e solo dopo consegna `qQueued + aQueued` in Room. Su `bb09706`, `state.live is AssistantState.Failed` azzerava subito `awaitingQueuedQuestion` e `log.any { it.startsWith("domanda in cima") }` falliva; su `9c68fd6` passa (verificato nell'XML `ChatScrollPageTest.xml`, 15/15 verdi).

### 2.2 `DC-2` — Chiuso (`ChatRoute.kt:242–266` + `ChatScrollPageTest.kt:361–389`)
- **Logica di produzione:** il ramo morto `live is AssistantState.Idle` nella guardia `cancelReveal` è stato rimosso e sostituito con `revealSawBusy` (azzerato in `revealTurn`, impostato a `true` su `scroll.awaitingTurn.value && live?.isBusy == true` a `:256`) e la condizione `(live == null && revealSawBusy)` (`:261`), con azzeramento `revealSawBusy = false` prima di `scroll.cancelReveal()` (`:263–264`).
  - Prima che il turno diventi `isBusy` (`live == null`, `revealSawBusy == false`), `cancelReveal()` non scatta mai falsamente.
  - Se `state.live` torna `null` (`Idle`) dopo `isBusy` prima che Room scriva il turno (`!present`), `scroll.cancelReveal()` annulla l'ancora immediatamente invece di attendere i 5 s di timeout di `FluidFollowBottom`.
- **Discriminanza del test `cancelRevealWhenLiveReturnsIdle`:** verificata. Dopo l'invio (`revealTurn` in attesa su `turnKey(before.last().id)`), il test transita `Working` -> `Idle` (`state.live == null`) e consegna `qLate + aLate` con la stessa chiave dopo ~400 ms (< 5.000 ms di timeout). Su `bb09706` `cancelReveal` non scattava, quindi `qLate` veniva ancorata sotto la barra (`qBounds.top ≈ topBarPx`), facendo fallire `qBounds.top > topBarPx + 100f * dp`; su `9c68fd6` `cancelReveal` libera l'ancora e il turno resta in fondo sopra il composer (verde in `ChatScrollPageTest.xml`).

### 2.3 `N-1` e `N-6` e coerenza § 21 (`F6b3-report.md:357, 654–672`)
- **`N-1` chiuso (`ChatScrollPageTest.kt:138–154, 501–505`):** `dragList` accetta `settleFrames: Int = 25` (invariati tutti gli altri chiamanti) e `jumpPillRulesPositionAndReduced` passa `settleFrames = 0` seguito da `tick(2)`, provando davvero la comparsa immediata della pillola ↓ con «Riduci movimento».
- **`N-6` chiuso (`F6b3-report.md:357`):** citati tutti e 3 i siti di `AskInput(strictToolExecution = true)` (`AssistantEngine.kt:907`, `:1732`, `AssistExecutor.kt:391`).
- **Artefatti e numeri § 21 verificati su disco:**
  - `TEST-dev.pampa.pampai.feature.assistant.chat.ChatScrollPageTest.xml`: **15 / 15 verdi** (`0` fallite, `0` errori, `0` saltate), inclusi `queuedAfterFailedStillRevealsTurn` e `cancelRevealWhenLiveReturnsIdle`.
  - `D:\pampai-build\f12-6b3\consegna\app-debug-84414783.apk`: **135.675.052 byte**, SHA-256 `9346d207aea89d1b50a63a2e6ff942ba4800df0ec8307e801c5c08690890b656` (match esatto al byte e all'hash).
  - `D:\pampai-build\f12-6b3\consegna\app-prova-84414783.apk`: **19.726.627 byte**, SHA-256 `05c995d31628c4f1bb125a26deefadf34f0e393a82283844fc2eb5a7aa19e396` (match esatto al byte e all'hash).

---

## 3. Regressioni e note residue

- **Regressioni nel micro-delta `bb09706..9c68fd6`:** nessuna individuata. Le uniche modifiche di produzione sono le due guardie `LaunchedEffect` in `ChatRoute.kt:244–300`, completamente confinate all'attesa di `revealTurn` e `queuedStarts`.
- **Bloccanti (`B-`):** nessuno.
- **Da correggere (`DC-`):** nessuno.
- **Note editoriali (non bloccanti):**
  - **`N-2.1` (`docs/piano-4.0/F6b3-report.md:672`):** l'ultimo punto di § 21 («Collaudo su dispositivi») cita ancora per refuso `app-debug-93599f7e.apk` e `app-prova-93599f7e.apk` invece degli APK aggiornati `app-debug-84414783.apk` / `app-prova-84414783.apk` già documentati alle righe `:665–667`. Per il collaudo su Tab S9 ed emulatore installare gli APK `84414783`.
  - **`N-2.2` (`docs/piano-4.0/F6b3-report.md:658–660`):** lievi scostamenti di numero di riga nel testo del § 21 (`ChatScrollPageTest.kt:439–441` era la riga pre-inserimento dei 2 nuovi test, ora `:501–505`; `dragList` è `:138–154`; i blocchi `DC-2`/`DC-1` in `ChatRoute.kt` arrivano a `:266` e `:302`). Puramente documentale.

---

## 4. Verdetto finale

**`PRONTO PER COLLAUDO`**
