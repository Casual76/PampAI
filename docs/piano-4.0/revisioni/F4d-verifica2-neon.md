# F12.pampai.4d · Verifica giro 2 (micro-delta di hardening) — Critico indipendente #1 (Gemini 4 Neon xhigh)

- **Sottofase:** F12.pampai.4d («Mail e le domande non fidate, M-15 / P-02»)
- **Worktree:** `D:\t3-worktrees\pampai\f12-4d` (sola lettura su tutto tranne questo verbale)
- **Ramo:** `f12/4d-mail-non-fidate`
- **HEAD verificato:** `4859d1455fee8c4fa9a21f076d86d7bfd4aabd36` (`4859d14`, genitore unico `f00b0a275c4fe0834764d15f5a80b6caf5ad3afe` / `f00b0a2`)
- **Diff esaminato:** `git diff f00b0a2..4859d14` (11 file: 7 produzione, 2 test, 2 verbali giro 1; +626/−26)
- **Stato esecuzioni:** **Gradle NV · dispositivo NV** (nessuna build, nessun test e nessun dispositivo Android lanciato in questa verifica; la suite `--rerun` gira sulla Cloud VM). `local.properties` mai letto e nessun segreto stampato.
- **Esito:** **SI UNISCE** (**0 Bloccanti**, **3 Non bloccanti / nit**)

---

## 1. Sintesi del micro-delta e copertura dei rilievi giro 1

Il commit `4859d14` chiude in modo mirato e pulito i rilievi non bloccanti di giro 1 (N1–N6 di Neon e N-3–N-8 di Opus) senza introdurre regressioni, nuove superfici d'attacco né complessità superflua:

| Intervento | File e righe | Rilievo giro 1 | Esito |
|---|---|---|---|
| Rotazione `onRetainNonConfigurationInstance()` + `lastNonConfigurationInstance` (solo RAM in-process, zero SEC-35) | `app/.../assist/AssistConfirmActivity.kt:36-53` | N1 / N-5 | OK |
| Home / cambio app `onStop()` (`!isChangingConfigurations`) -> `broker.reopenFallback(id, token)` | `app/.../assist/AssistConfirmActivity.kt:75-87`; `core-assistant/.../AssistConfirmationBroker.kt:192-195` | N-3 | OK |
| `setCanceledOnTouchOutside(false)` mantenendo `setCancelable(true)` (Indietro e «Annulla» attivi) | `app/.../assist/AssistConfirmActivity.kt:105, 111` | N-3 | OK |
| Tapjacking guard `filterTouchesWhenObscured = true` su `BUTTON_POSITIVE` dopo `shown.show()` | `app/.../assist/AssistConfirmActivity.kt:112-114` | N-6 | OK |
| Swipe-to-dismiss `setDeleteIntent(dismissed)` con 4° slot (`SLOT_DISMISS = 3`, `* 4`) | `app/.../assist/AndroidAssistConfirmationPresenter.kt:62-67, 88, 122-131` | N4 | OK |
| `notificationsEnabled() == false` -> rifiuto rapido `REJECTED` senza attendere 60 s né chiamare `notify` | `AndroidAssistConfirmationPresenter.kt:36-37`; `AssistConfirmationBroker.kt:58, 217-221` | N-4 | OK |
| `markShown` tardivo (`FALLBACK -> SHOWN`) -> `presenter.dismiss(request)` | `core-assistant/.../AssistConfirmationBroker.kt:203-211` | N3 | OK |
| Lock per-slot `Slot.lock` + flag `@Volatile closed` anti-notifiche orfane | `core-assistant/.../AssistConfirmationBroker.kt:167-173, 205-225, 235-241` | N3 / N-3 | OK |
| Pulizia notifica stantia nel receiver senza toccare una notifica attiva colpita da gettone errato | `app/.../assist/AssistConfirmActionReceiver.kt:22-28` | N4 | OK |
| `Surface.ASSIST` fail-closed in `PampaiToolContext.confirmSafety` quando `confirmOverride == null` | `core-assistant/.../tools/PampaiToolContext.kt:138-143` | N2 / N-7 | OK |
| Controllo `owner.authority != expectedAuthority` + `SourceBridgePolicy.protectedSource(owner)` in `confirmOverride` | `core-assistant/.../assist/AssistExecutor.kt:318-325` | N2 | OK |
| `confirmationTimeoutMillis = confirmations.timeoutMillis` in `AssistExecutor.config` + ordine import `Job` | `core-assistant/.../assist/AssistExecutor.kt:73, 1124` | N5 / N-8 | OK |
| Eliminazione duplicato `MAIL_DEV_SUFFIXES` -> `AiAssistPolicy.DEV_SUFFIXES` | `core-assistant/.../assist/AssistToolTable.kt:109-110` | N-8 | OK |
| 4 nuovi test su rotazione/tapjacking, Home/swipe, Indietro/notifiche spente, ASSIST fail-closed/`markShown` tardivo | `AssistConfirmActivityTest.kt:210-289`; `AssistMailAndConfirmationTest.kt:730-756` | N6 / N-5 | OK (con nit R3) |

---

## 2. Analisi tecnica dettagliata

### 2.1 Concorrenza su `Slot.lock`, assenza di deadlock e di notifiche orfane

Esaminati tutti i punti che acquisiscono `synchronized(current.lock)` in `AssistConfirmationBroker.kt`:

1. **`askInLine` `finally` (`:167-173`):** imposta `current.closed = true`, cancella `current.answer`, libera `slot` e `activeFlow` **dentro** `current.lock`, poi rilascia il lock e chiama `presenter.dismiss(request)` **fuori** dal lock. Non sospende mai, quindi viene eseguito integralmente anche su `CancellationException`.
2. **`triggerFallback(current, fromState)` (`:213-225`):** acquisisce `current.lock`, verifica `current.closed || current.answer.isCompleted || slot.get() !== current`, esegue `CAS(fromState, FALLBACK)` e, se `notificationsEnabled()` è vero, invoca `presenter.showFallbackNotification(current.request)` **dentro** `current.lock`; se è falso, completa `current.answer.complete(false)` e ritorna senza `notify`.
3. **`shown(current)` (`:203-211`):** acquisisce `current.lock`, verifica `current.closed || current.answer.isCompleted || slot.get() !== current`, tenta `CAS(PENDING, SHOWN)` o `CAS(FALLBACK, SHOWN)` (impostando `clearFallback = true`), rilascia il lock e, se `clearFallback`, chiama `presenter.dismiss(current.request)`.

**Verifica anti-orfani (tutti gli ordini possibili):**
- Con `reopenFallback` sul Main thread (fuori da `coroutineScope`) in corsa con `askInLine.finally` (su risposta, timeout o cancellazione):
  - Se `triggerFallback` entra per primo nel monitor `current.lock`, `showFallbackNotification` completa prima del rilascio del lock; `finally` acquisisce il lock dopo e chiama `dismiss(request)` successivamente -> `notify()` *happens-before* `dismiss()`, zero notifiche orfane.
  - Se `finally` entra per primo, imposta `current.closed = true` e azzera `slot`; `triggerFallback` vede `closed == true` e non chiama `notify()` -> zero notifiche orfane.
- Con `resolve(id, token, true)` concorrente a `triggerFallback`: anche se `resolve` non prende `current.lock`, `askInLine.finally` lo prende prima di `dismiss()`, quindi vale lo stesso ordine totale; se `answer.complete` avviene prima del controllo `current.answer.isCompleted`, `triggerFallback` evita anche il ping transitorio.

**Verifica assenza di deadlock:**
- Nessun secondo lock è mai acquisito in ordine inverso (il `Mutex` esterno di `ask` è sospensivo e viene tenuto per tutta la durata di `askInLine`, mai acquisito da `shown`, `triggerFallback`, `resolve` o dal `presenter`).
- Dentro `current.lock` in `finally`: `activeFlow.compareAndSet(request, null)` può risvegliare il collettore di `AssistConfirmActivity.watch` su `Dispatchers.Main.immediate`; `close()` non richiama nessun metodo del broker (e azzera `request = null; token = null` prima di `finish()`), e in ogni caso il monitor `synchronized` è rientrante sullo stesso thread.
- Dentro `current.lock` in `triggerFallback`: `AndroidAssistConfirmationPresenter.notificationsEnabled()` e `showFallbackNotification()` eseguono solo chiamate IPC a `NotificationManager` senza mai rientrare sul broker; `current.answer.complete(false)` non blocca su alcun thread esterno.
- Nessun percorso di deadlock individuato. *(Unico nit minore di simmetria su `shown`: vedi **R1**.)*

### 2.2 Ciclo di vita Android (`AssistConfirmActivity`)

Verificati tutti i flussi di `AssistConfirmActivity.kt` (con manifest `exported="false"`, `excludeFromRecents="true"`, `noHistory="true"`, `taskAffinity=""`, `Theme.PampAI.Transparent`):

- **Rotazione / cambio configurazione:** `AssistConfirmActivity` estende direttamente `android.app.Activity` (non `ComponentActivity`/`FragmentActivity`), quindi `onRetainNonConfigurationInstance()` è aperto e supportato su API 29–35 (e in Robolectric).
  - `onStop()` verifica `if (!isChangingConfigurations)` -> nessuna riapertura spuria della notifica durante la rotazione.
  - `onRetainNonConfigurationInstance()` trattiene `Retained(r.id, t)` solo in RAM in-process (mai in `Bundle`/Binder -> SEC-35 intatto).
  - `onDestroy()` stacca `onCancelListener`/`onDismissListener` e chiude `dialog` senza chiamare `answer(false)`.
  - La nuova istanza in `onCreate()` legge prima `lastNonConfigurationInstance as? Retained`, poi pulisce `setIntent(Intent(intent?.action))`, valida `broker.current(id, given)` (chiudendo subito con `finish()` se nel frattempo la richiesta è scaduta o è stata risolta dalla notifica), ricostruisce il dialogo con `setCanceledOnTouchOutside(false)` e `filterTouchesWhenObscured = true`, e in `onResume()` richiama `markShown` (stato già `SHOWN` -> no-op che torna `true`). Funziona anche su rotazioni multiple consecutive.
- **Tasto Home / cambio app / spegnimento schermo:**
  - `onStop()` con `!isChangingConfigurations` chiama `broker.reopenFallback(request.id, token)` (`SHOWN -> FALLBACK`).
  - Se l'utente aveva già risposto (`answer()` -> `close()`), `request` e `token` sono già `null` (e `answer.isCompleted == true`), quindi `onStop()` non riapre mai nulla.
  - Se `onStop()` arriva prima di `onResume()` (stato ancora `PENDING`), `CAS(SHOWN, FALLBACK)` fallisce in sicurezza e resta attivo il timer da 400 ms (`PENDING -> FALLBACK`).
  - Se le notifiche sono abilitate, la notifica di ripiego riappare (`VISIBILITY_PRIVATE`, `publicVersion` priva di dati sensibili); toccandola (o riaccendendo lo schermo con l'Activity ancora viva), `onResume()` chiama `markShown` (`FALLBACK -> SHOWN`) che rimuove subito la notifica. Il ciclo `SHOWN <-> FALLBACK` è pienamente reversibile.
  - Se le notifiche sono disabilitate (`notificationsEnabled() == false`), `reopenFallback` completa subito con `REJECTED` (fail-closed, nessuna attesa di 60 s).
- **Tocco fuori, Indietro e Tapjacking:**
  - `setCancelable(true)` + `setCanceledOnTouchOutside(false)` prima di `show()`: il tocco accidentale sull'app sottostante non annulla, mentre Indietro continua a chiamare `onCancelListener -> answer(false)` (`REJECTED`).
  - `shown.getButton(AlertDialog.BUTTON_POSITIVE)?.filterTouchesWhenObscured = true` viene applicato **dopo** `shown.show()`, quando il pulsante è effettivamente istanziato: blocca i tocchi su «Conferma» sotto overlay senza impedire all'utente di premere «Annulla».

### 2.3 `PendingIntent` a 4 slot senza collisioni, `setDeleteIntent` e `notificationsEnabled()`

In `AndroidAssistConfirmationPresenter.kt`:
- **Matematica dei `requestCode` (`:122-131`):**
  - `SLOT_OPEN = 0`, `SLOT_CONFIRM = 1`, `SLOT_CANCEL = 2`, `SLOT_DISMISS = 3`.
  - `requestCode(id, slot) = ((id and 0x0FFF_FFFF).toInt() * 4) + slot`.
  - `(id and 0x0FFF_FFFF)` occupa 28 bit (`0..268.435.455`); `* 4` sposta di 2 bit (`0..0x3FFF_FFFC`), `+ slot` dà al massimo `0x3FFF_FFFF = 1.073.741.823 < Int.MAX_VALUE`.
  - Mai negativo, nessun overflow su `Int` a 32 bit, biiezione perfetta sui 4 slot e nessuna collisione su `2^28` (268 milioni) conferme consecutive.
  - Fondamentale: `confirm`, `cancel` e `dismissed` condividono stesso `ComponentName` e `action == null` (`Intent.filterEquals == true`); i 3 `requestCode` distinti (slot 1, 2, 3) impediscono a `FLAG_UPDATE_CURRENT` di sovrascriverli.
- **Interazione `setAutoCancel(true)` + `setDeleteIntent(dismissed)` (`:85-88`):**
  - Su Android il tap sulla notifica (`contentIntent` + `autoCancel`) e le cancellazioni programmatiche (`NotificationManager.cancel` da `dismiss` o dal receiver) non inviano `deleteIntent` (`sendDelete = false`); `deleteIntent` scatta solo su swipe-to-dismiss o «Cancella tutto», risolvendo subito con `confirmed = false` (`REJECTED`).
  - Extra di `dismissed`: solo `EXTRA_ID`, `EXTRA_TOKEN`, `EXTRA_CONFIRMED` (SEC-35 rispettato), `PendingIntent` esplicito con `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`.
- **`notificationsEnabled()` (`:36-37`):** `NotificationManager.areNotificationsEnabled()` (API 24+, compatibile con `minSdk = 29`) dentro `runCatching`, default `true` in `AssistConfirmationPresenter` così `AssistConfirmationPresenter.None` e i test di timeout non cambiano semantica. *(Vedi nit **R2** per il singolo canale.)*

### 2.4 `AssistConfirmActionReceiver`

In `AssistConfirmActionReceiver.kt:21-28`:
- Con `id <= 0L || token.isNullOrEmpty()` esce subito senza cancellare nulla.
- Con `id` e `token` validi per la richiesta attiva: `broker.resolve(...)` torna `true`, la richiesta si risolve una sola volta e `NotificationManager.cancel(notificationId(id))` rimuove la notifica.
- Con `id` uguale a quello della richiesta attiva ma **gettone errato**: `resolved == false` e `broker.active.value?.id == id`, quindi `if (resolved || broker.active.value?.id != id)` è **falso** -> la richiesta attiva e la sua notifica restano completamente intatte.
- Con notifica **stantia** (dopo scadenza, chiusura o riavvio del processo con `broker.active.value == null` oppure con una nuova richiesta di `id` diverso): `resolved == false` ma `broker.active.value?.id != id` è **vero** -> `NotificationManager.cancel(notificationId(id))` pulisce la notifica orfana dalla tendina senza disturbare un'eventuale conferma attiva diversa (e anche nell'ipotesi limite post-riavvio di riuso di `id = 1` con nuova notifica attiva, il controllo `active.value?.id != id` protegge la notifica attiva).
- Il receiver resta `android:exported="false"` in `AndroidManifest.xml:178-180`.

### 2.5 Sicurezza `Surface.ASSIST`, `confirmOverride`, `config` e `AiAssistPolicy.DEV_SUFFIXES`

- **`PampaiToolContext.confirmSafety` (`:138-143`):** su `Surface.ASSIST`, anche con `confirmOverride == null`, restituisce `ConfirmationOutcome.REJECTED` -> `ToolOutput(..., error = ToolError("confirmation_not_granted", ...))` senza mai invocare `gate.ask(...)` né `trustedActions`. Verificato con ricerca su tutta `core-assistant/src/main` che nessun codice accede direttamente a `ctx.gate` aggirando `confirmSafety`. Su `Surface.APP` e `Surface.SESSION` il comportamento è invariato.
- **`AssistExecutor.confirmOverride` (`:316-333`):** ora controlla `owner == null || expectedAuthority == null || owner.packageName != call.caller.packageName || owner.authority != expectedAuthority || SourceBridgePolicy.protectedSource(owner)`, esattamente simmetrico a `AssistToolTable.isConfirmedCallerWrite` (difesa in profondità su authority e fonti protette C3).
- **`AssistExecutor.config` (`:1124`):** usa `confirmations.timeoutMillis` invece di `AssistConfirmationBroker.DEFAULT_TIMEOUT_MILLIS` (allineamento dinamico col broker configurato). Import `kotlinx.coroutines.Job` riposizionato in ordine alfabetico.
- **`AssistToolTable.isMailCaller` (`:109-110`):** usa direttamente `AiAssistPolicy.DEV_SUFFIXES` (verificato pubblico `val DEV_SUFFIXES = listOf(".debug", ".dev")` in `engine/engine-ai-bridge/.../AiAssistPolicy.kt:137`), eliminando la costante duplicata.

### 2.6 Qualità dei 4 nuovi test e controlli d'integrità

**Controlli meccanici eseguiti sul worktree:**

| Controllo | Esito |
|---|---|
| `git rev-parse --abbrev-ref HEAD` / `HEAD` / genitore | `f12/4d-mail-non-fidate` · `4859d1455fee8c4fa9a21f076d86d7bfd4aabd36` · genitore unico `f00b0a275c4fe0834764d15f5a80b6caf5ad3afe` |
| `git status --short` (prima del verbale) | pulito |
| `git diff --check f00b0a2..4859d14` e `a245252..4859d14` | pulito (exit 0) |
| `engine/` (`git submodule status` e `git -C engine rev-parse HEAD`) | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (invariato) |
| `engine.properties`, `docs/piano-4.0/piano.md`, schemi Room `core-assistant/schemas/.../7..13.json` | 0 modifiche (tutti intatti, `3..13.json` presenti) |
| Nuovi log (`Log.`, `println`, `Timber`, `printStackTrace`) in `src/main` | nessuno |
| Lunghezza nomi dei 4 nuovi `@Test` (vincolo `< 50` caratteri) | tutti OK: `rotationKeepsDialogAndTapjackingGuard` (37), `homeReopensFallbackAndSwipeRejects` (34), `backCancelsAndDisabledNotifRejects` (34), `assistSafetyFailClosedAndLateShown` (34). Anche tutti gli altri 32 `@Test` del ramo sono `≤ 34` caratteri |

**Valutazione dei 4 nuovi test:**
- `rotationKeepsDialogAndTapjackingGuard`: prova concretamente `filterTouchesWhenObscured`, `isCancelableOnTouchOutside == false`, `controller.configurationChange(LANDSCAPE)`, sopravvivenza senza `finish()`, assenza di fallback spurio e conferma positiva sul dialogo ricreato. Solido.
- `homeReopensFallbackAndSwipeRejects`: parte 1 prova concretamente `controller.pause().stop()` -> riapertura notifica di ripiego -> `REJECTED`; parte 2 verifica `notif.deleteIntent`, classe `AssistConfirmActionReceiver` e `EXTRA_CONFIRMED == false`, ma risolve poi con `broker.resolve(...)` anziché consegnare l'intent al receiver (vedi nit **R3**).
- `backCancelsAndDisabledNotifRejects`: parte 1 prova `dialog.cancel()` -> `isFinishing` + `REJECTED`; parte 2 prova BAL + `notificationsEnabled() == false` -> `REJECTED` rapido (`< 2 s` contro timeout `10 s`) senza `showFallbackNotification`. Solido.
- `assistSafetyFailClosedAndLateShown`: prova sia `ctx.confirmSafety(...)` su `Surface.ASSIST` con `confirmOverride = null` (fail-closed `confirmation_not_granted` senza toccare `kit.harness.gate`) sia `markShown` tardivo dopo il fallback con rimozione immediata (`dismissed` incrementato) e successiva conferma. Solido.

---

## 3. Rilievi

### Bloccanti

*Nessuno.*

### Non bloccanti / nit

- **R1 (`core-assistant/.../AssistConfirmationBroker.kt:203-211`) — `dismiss` fuori dal lock in `shown(current)`:** `triggerFallback` esegue `showFallbackNotification` dentro `synchronized(current.lock)`, mentre `shown(current)` esegue `if (clearFallback) presenter.dismiss(...)` fuori dal lock. Su Android reale non crea corse perché `AndroidAssistConfirmationPresenter.present` non chiama `onShown` e sia `onResume` (`markShown`) sia `onStop` (`reopenFallback`) girano sequenzialmente sul Main thread; portarlo dentro `current.lock` renderebbe comunque il broker simmetrico anche per eventuali presenter multithread futuri.
- **R2 (`app/.../AndroidAssistConfirmationPresenter.kt:36-37`) — Canale singolo spento:** `notificationsEnabled()` controlla `areNotificationsEnabled()` (che copre `POST_NOTIFICATIONS` negato e toggle globale di PampAI), ma non il caso minore in cui l'utente abbia lasciato le notifiche accese e spento solo il canale `pampai_assist_confirm` (`getNotificationChannel(CHANNEL_ID)?.importance == IMPORTANCE_NONE`), caso che resterebbe comunque fail-closed al timeout da 60 s.
- **R3 (copertura test del micro-delta):**
  1. In `AssistConfirmActivityTest.homeReopensFallbackAndSwipeRejects:253-258`, la parte 2 chiama direttamente `broker.resolve(...)` anziché instradare `deleteSaved` in `AssistConfirmActionReceiver().onReceive(app, deleteSaved)` (impostando `app.confirmations = broker`) e non controlla `keySet()` SEC-35 né la distinzione dei 4 `requestCode`.
  2. Il nuovo ramo di `AssistConfirmActionReceiver.kt:24` (notifica attiva protetta con gettone errato vs notifica stantia rimossa in `NotificationManager`) e `AndroidAssistConfirmationPresenter.notificationsEnabled()` su `ShadowNotificationManager` non hanno ancora un'asserzione diretta su `NotificationManager` nei test Robolectric.
  3. *(Nota: rimane invariato il promemoria del giro 1 su `N-1` di Opus — margine `+120 s` vs orologio fermo — e sulla prova dal vivo sul Tab S9 con `dev.pampa.mail.debug` prima della stable.)*

---

## 4. Verdetto finale

**SI UNISCE**

*(Gradle NV · dispositivo NV — audit statico completo di `f00b0a2..4859d14` sul worktree `D:\t3-worktrees\pampai\f12-4d`; in attesa del solo esito `--rerun` della Cloud VM e del successivo QA su dispositivo.)*
