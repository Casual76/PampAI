# F12.pampai.4d · Verifica giro 2 (micro-delta di hardening) · critico #2 Opus

- Critico: Claude Opus 5.5 (high), indipendente.
- Worktree: `D:\t3-worktrees\pampai\f12-4d`, ramo `f12/4d-mail-non-fidate`.
- HEAD verificato: `4859d1455fee8c4fa9a21f076d86d7bfd4aabd36` (genitore unico `f00b0a2`).
- Diff esaminato: `git diff f00b0a2..4859d14` (9 file Kotlin + 2 verbali giro 1).
- **Gradle NV · dispositivo NV** (lettura statica del codice; la suite `--rerun` gira sulla Cloud VM).
- Nessun file di produzione o di test modificato: ho scritto solo questo verbale.

## Controlli meccanici

| Controllo | Esito |
|---|---|
| `git diff --check f00b0a2..4859d14` | pulito (exit 0) |
| `engine/` (gitlink) | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`, identico a `main` |
| Schemi Room `7..13.json` | invariati rispetto a `main` (`git diff --quiet` su ognuno) |
| Nomi dei `@Test` nuovi | `rotationKeepsDialogAndTapjackingGuard` (37), `homeReopensFallbackAndSwipeRejects` (34), `backCancelsAndDisabledNotifRejects` (34), `assistSafetyFailClosedAndLateShown` (34): tutti sotto i 50 caratteri |
| Simboli usati dal delta | `AiAssistPolicy.DEV_SUFFIXES` (pubblico nell'engine, `[".debug", ".dev"]`, stesso contenuto della costante locale rimossa), `RemoteCatalog.authority`, `AiAssistCaller.toolsAuthority`, `SourceBridgePolicy.protectedSource(RemoteCatalog)`, `PampaiToolContext.surface`, `AssistExecutor.confirmations`: esistono tutti con il tipo atteso |

## 1. `Slot.lock`: corse e deadlock

Ho letto `AssistConfirmationBroker` per intero (righe 135-241).

- **Nessuna sospensione dentro `synchronized`.** `shown`, `triggerFallback` e il `finally` di `askInLine` sono codice bloccante breve. Il `Mutex` di kotlinx resta fuori dai blocchi `synchronized`, quindi i due meccanismi non si annidano mai al contrario.
- **Nessun rientro che possa bloccarsi.** Sotto lock `triggerFallback` chiama `presenter.notificationsEnabled()` e `presenter.showFallbackNotification()`. Nessuno dei due rientra nel broker: l'implementazione Android fa solo `NotificationManager`/`PendingIntent`, una IPC sincrona di pochi ms. `answer.complete(false)` sotto lock riprende chi aspetta. Con un dispatcher normale la ripresa passa in coda. Con un dispatcher "immediate" o `Unconfined` girerebbe sullo stesso thread fino al `finally`, ma il monitor JVM è rientrante: niente deadlock.
- **Notifiche orfane chiuse.** Il `finally` mette `closed = true` sotto lock e chiama `presenter.dismiss` dopo. I due ordini possibili:
  - prima `triggerFallback`: la notifica viene pubblicata, poi `finally` la cancella con `dismiss`;
  - prima `finally`: `triggerFallback` trova `closed` e non pubblica niente.

  In nessun caso resta una notifica dopo la chiusura. È proprio il caso che il giro 1 segnalava.
- **`shown` tardivo (`FALLBACK -> SHOWN`).** `dismiss` gira fuori dal lock. In teoria un `reopenFallback` potrebbe infilarsi fra il rilascio del lock e il `dismiss`. In pratica non succede: `markShown` (`onResume`) e `reopenFallback` (`onStop`) partono dalla stessa Activity sul main thread, uno dopo l'altro. Il `launch` del ripiego parte solo da `PENDING`, quindi non è più in gioco.
- **Transizioni di stato.** I CAS `PENDING->SHOWN`, `PENDING->FALLBACK`, `FALLBACK->SHOWN` e `SHOWN->FALLBACK` passano tutti sotto lock, insieme ai controlli `closed`, `isCompleted` e `slot === current`. `matching` scarta le richieste già risolte prima di arrivare al lock.

Esito: **nessuna corsa né deadlock trovati.**

## 2. Ciclo di vita Android

- **Rotazione.** `onRetainNonConfigurationInstance` tiene `id` e gettone solo in memoria (`Retained`), mentre gli extra dell'intent vengono comunque azzerati con `setIntent(Intent(action))`. Durante la rotazione `onStop` vede `isChangingConfigurations == true` e salta il ripiego. `onDestroy` toglie il cancel listener prima di `dismiss()`, quindi niente `answer(false)` spurio. La nuova istanza rilegge `Retained`, ripassa da `broker.current(...)`, e `onResume -> markShown` su `SHOWN` non fa niente. Corretto.
- **Home / cambio app.** Con `noHistory` l'Activity finisce. `onStop` chiama `reopenFallback` (`SHOWN -> FALLBACK`): la notifica ricompare oppure, con le notifiche spente, arriva un rifiuto immediato. Dopo «Sì», «No», Indietro o un `close()` dovuto al watcher, `close()` ha già azzerato `request`/`token` e `onStop` non fa niente. Inoltre `matching` restituisce null perché `answer` è completata: doppia protezione.
- **Ritorno in primo piano.** Il caso è lo schermo spento: AOSP non chiude le `noHistory` per lo sleep. Al ritorno `onResume -> markShown` fa `FALLBACK -> SHOWN` e toglie la notifica. Il comportamento è simmetrico e non lascia due superfici attive.
- **`setCanceledOnTouchOutside(false)`.** Corretto. `setCancelable(true)` resta, quindi Indietro annulla ancora.
- **`filterTouchesWhenObscured`.** Viene impostato sul pulsante del sì dopo `show()`, perché prima i pulsanti non esistono. Va bene.

## 3. `PendingIntent` (4 slot) e `AssistConfirmActionReceiver`

- `requestCode = (id & 0x0FFF_FFFF) * 4 + slot`: il massimo è `0x3FFF_FFFF`, niente overflow di `Int`. I quattro slot sono distinti per ogni id sotto 2^28.
- `setDeleteIntent(dismissed)`. Lo swipe o «Cancella tutto» invia `confirmed=false`, cioè REJECTED. Il tocco sul contenuto (`autoCancel`, motivo CLICK) e il `cancel()` dell'app non inviano il deleteIntent, quindi non arrivano falsi rifiuti dopo «Conferma» o dopo `dismiss`.
- Tutti i `PendingIntent` nascono solo dentro `showFallbackNotification`, che pubblica subito con lo stesso `notificationId(id)`. Anche se dopo un riavvio del processo gli id ripartono, `FLAG_UPDATE_CURRENT` aggiorna gli extra solo insieme alla notifica che sostituisce quella stantia. Una notifica vecchia non può quindi confermare una richiesta nuova con un contenuto diverso.
- Receiver: `if (resolved || broker.active.value?.id != id) cancel(...)`. Una notifica stantia viene pulita. Un gettone sbagliato su una richiesta attiva non tocca la notifica valida. Corretto.

## 4. `confirmSafety` / `confirmOverride` / `timeoutMillis`

- `confirmSafety`: con `Surface.ASSIST` e senza override la risposta è `REJECTED`, mai `PampaiConfirmationGate`. Fail-closed corretto.
- `confirmOverride`: rifiuta se manca `toolsAuthority` del chiamante, se `owner.authority` è diversa da quella attesa, se il pacchetto non coincide o se `protectedSource(owner)` è vero. È coerente con `AssistToolTable.ownedByCaller`, che usa la stessa coppia authority e pacchetto. Pampa Mail non rientra in `protectedSource`: quel controllo copre solo i domini `fluidify`/`cv` e i loro pacchetti. La funzione resta quindi utilizzabile.
- `confirmationTimeoutMillis = confirmations.timeoutMillis`: segue il broker iniettato, anche nei test. Accetto la spiegazione su N-1: il margine di +120 s (`CONFIRMATION_BUDGET_HEADROOM_MILLIS`) resta necessario perché `withTimeoutOrNull`/`toolTimeoutMillis` misurano tempo reale.

## 5. I 4 test nuovi

- `rotationKeepsDialogAndTapjackingGuard`: buono. Copre tapjacking, tocco fuori dalla finestra, sopravvivenza alla rotazione, assenza di ripiego in rotazione e il sì dopo la rotazione con esito CONFIRMED. Si appoggia a `ActivityController.configurationChange`, che ricrea l'Activity (nel manifest non c'è `configChanges`) e imposta `mChangingConfigurations`.
- `homeReopensFallbackAndSwipeRejects`: la parte Home è buona. La parte swipe controlla solo la *forma* del deleteIntent (receiver giusto, `confirmed=false`) e poi chiama `broker.resolve` a mano: non fa passare l'intent dal receiver e non verifica che id e gettone negli extra siano quelli di `req2`. Nota minore, sotto.
- `backCancelsAndDisabledNotifRejects`: buono. Il rifiuto rapido è misurato in tempo reale con un margine largo (< 2 s contro un timeout di 10 s), e controlla che `showFallbackNotification` non venga chiamata.
- `assistSafetyFailClosedAndLateShown`: buono per N3. Per N-7, se in futuro il codice ricadesse su `gate.ask`, il test non fallirebbe sull'assert: resterebbe sospeso. Lo segnalerebbe comunque, ma per timeout e non con un messaggio chiaro. Nota minore.

## Note non bloccanti

- **NB-1 (UX).** Con le notifiche spente, anche lo spegnimento dello schermo (timeout di 30 s, sotto i 60 s della conferma) passa da `onStop` e quindi dà `reopenFallback`, cioè REJECTED immediato. È fail-closed e coerente con la scelta N-4, ma va saputo per la QA su Tab S9. Se dà fastidio, si potrà distinguere lo sleep (`PowerManager.isInteractive`) in un giro successivo.
- **NB-2 (test).** La parte swipe di `homeReopensFallbackAndSwipeRejects` potrebbe controllare anche `EXTRA_ID` e `EXTRA_TOKEN` del deleteIntent e, se possibile, mandarlo davvero al receiver.
- **NB-3 (test).** In `assistSafetyFailClosedAndLateShown` un `withTimeout` breve intorno a `confirmSafety` trasformerebbe un'eventuale regressione in un fallimento esplicito invece che in una sospensione.

Nessuna di queste note riguarda la sicurezza o la correttezza del merge.

## Verdetto

**SI UNISCE**

Il delta `f00b0a2..4859d14` chiude le note del giro 1 di entrambi i critici senza introdurre corse, deadlock o regressioni del ciclo di vita. Le guardie di sicurezza (fail-closed su ASSIST, controllo di authority e `protectedSource`, tapjacking) sono corrette. Engine e schemi sono intatti e `diff --check` è pulito. Resta la conferma della suite `--rerun` sulla Cloud VM (Gradle NV · dispositivo NV).
