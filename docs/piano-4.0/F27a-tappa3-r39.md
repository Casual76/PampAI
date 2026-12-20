# F12.pampai.27a · Tappa 3 sulla R39 — aggiunta al brief

Vale insieme a `F27a-brief.md` (§ 3, 4, 5, 7, 9, 13), `F27a-report.md` e `brief-comune.md`. Dove dicono cose diverse, vince questo file.

- **Ramo:** `f12/27a-modifica-foto`, worktree `D:\t3-worktrees\pampai\f12-27a`, build in `D:/pampai-build/f12-27a-r39`.
- **Base:** unione con `main@7969505a` (`05b8d3c7`) e la correzione di «Condividi» (`7f325b84`): suite 2.995/2.995. Engine R39 `d5aacc8d`: **non si tocca**. Room resta alla **v18**, senza migrazioni nuove.

## Cosa cambia rispetto al brief del 16/12

1. **Non si scrivono** `ControlliR38.kt`, `RecuperoR38.kt`, `IngressoFotoR38.kt`, `LetturaR38.kt`: P-108…P-111 sono nella R39. Le prove del
   § 8 sul comportamento pubblico **restano**: si provano sull'ospite vero. `ProfiliFotoR38.kt` resta fino alla R40 (P-112).
2. **`prepare(call)`**: qui tutti i controlli locali (tetto, «Solo gratuiti», servizio, modello, costo, conto aperto), senza rete. Torna un
   errore o `null`. Un nostro rifiuto deve uscire con `spent=false`. `edit` usa **la stessa scelta**, abbinata a quel lavoro, e non ne
   rilegge un'altra. La chiamata non si conserva dopo il lavoro. Il veto di `beforeAttempt` resta l'ultima parola.
3. **Conferma:** in questa tappa il presentatore è finto. `confirmUri` resta `null` finché la tappa 4 non ha l'attività che chiama
   `claimConfirmation`: un indirizzo senza nessuno che lo apra lascerebbe la persona ferma.
4. **Consegna in ritardo:** con `delivery_timeout` la copia c'è ancora e si ritrova con lo stesso `opId`. Serve una prova nostra: nessun
   secondo invio, copia recuperata.
   **Difetto noto della R39, MG-35** (dall'engine, 20/12): se la consegna supera il minuto e l'app annulla o scarta dopo altri 60 secondi,
   `AiAssistImageEditHost` registra lo stesso la foto, che resta da noi fino alla scadenza. È corretto nella **R39.1**, in revisione, senza
   firme cambiate. Si lavora sulla R39, ma **non si pubblica** e non si collauda sul tablet prima della R39.1. La prova di questo caso si
   scrive subito e si lascia fuori dalla suite con il motivo, da accendere con la R39.1. Niente ripieghi nostri.
5. **Coordinamento:** solo con MyCloud Gallery. Fluid Keyboard non chiama ancora questa funzione; il suo percorso si prova sul banco.

## Da non perdere

- **N1 (obbligatorio):** senza rete nessuna ricevuta passa a `editing` e nessun posto del giorno si perde.
- **N2 (seconda revisione):** lo zero letto dalla ricevuta si accetta solo se servizio e modello coincidono, prima di `editing`.
- **N8:** il rinnovo del catalogo parte quando `StatoFoto.daRinnovare` lo chiede, ma non si riprova a oltranza: se la chiave non si legge,
  rinnovare non serve.
- **Un solo invio per `opId`**, sempre. In ogni caso dubbio non si reinvia e la spesa risulta incerta.
- **Taglio:** percorso completo sul banco, nessuna capacità pubblica, nessun tasto inattivo, nessun invio vero.

## Prove

Le 25 del § 9, tappa 3, più `consegnaInRitardoNessunNuovoInvio`. Rosse prima del comportamento che proteggono. Nomi sotto i 50 caratteri.

Imparato il 20/12 con la R39, vale anche qui:
- **MockK non distingue** `setAppConsent`, `setBlocked` e `setNeedConsent` dell'ospite. Si usa l'ospite vero con un registro di prova.
- L'ospite **apre gli archivi una volta sola**, alla nascita: per provare «non pronto» deve nascere così.
- `Message.Assistant.toString()` **tace il testo**: per dire che qualcosa non è partito si usa `wireText()`.
- Nelle prove di interfaccia con l'orologio fermo, dopo un tocco serve `waitForIdle()` prima dei fotogrammi.
- `waitUntil` **non svuota la coda principale**: lo fa di nascosto solo chi legge `rule.activity` nella condizione. Se si legge solo uno
  stato del ViewModel, serve `shadowOf(Looper.getMainLooper()).idle()` (esempio: `ChatShareTest.idleUntil`).
- Per vedere rossa una prova **si toglie la condizione, non si cambia una costante** che la prova usa: cambierebbe anche lei.

## Build

Dalla coda `gradle-slots`, **sempre dalla cartella del worktree**: il runner compila la cartella corrente, anche se `--progetto` ne indica
un'altra. Prima le classi toccate, poi la suite dei tre moduli, poi il lint dei tre. Si conta dagli XML e vale il codice d'uscita di Gradle,
non quello di un filtro. Una correzione a `local.properties` non fa rifare il lint: servono `:app:lintAnalyzeDebug --rerun` e
`:app:lintReportDebug --rerun`. Niente dispositivi, niente chiavi, niente servizi veri, niente push.

## Consegna

Commit piccoli sul ramo, in italiano. Aggiornare `F27a-report.md` con: cosa copre ogni prova, tutti i fallimenti incontrati, scostamenti,
difetti dell'engine con file e riga, cosa non è verificato. Poi revisione indipendente prima della tappa 4.
