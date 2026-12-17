# F12.pampai.27a · Tappe 1 e 2 — ricevute, invio e conti

Ramo `f12/27a-modifica-foto`, base `f901ecc8`, engine `2f13ea06` (R38) in sola lettura. Solo le tappe 1 e 2 del
[brief](F27a-brief.md): **niente capacità pubblica, niente tasti, nessun invio vero, spesa zero.** Nessuno chiama ancora
queste classi, quindi in PampAI non cambia niente da vedere. I quattro file di ripiego R38 del § 8 non sono stati creati.

## Commit

| Commit | Cosa |
|---|---|
| `fcbc40c2` | Room v18: ricevute, regole per app, origine del costo nei consumi |
| `1d880681` | Regola di `put`, revoca in due tempi, conti chiusi all'avvio |
| `9b61fe90` | Modello delle foto scelto a mano con la sua revisione, listino datato |
| `38fb4ad0` | Scelta, via delle foto nel registro delle spese, invio |
| `8669db73` | Prova: la prenotazione passa dalla guardia del tetto giornaliero |
| `efd74b63` | Tolte le misure in pixel non verificate |

## Cosa c'è

**Tappa 1.**
- **Room v18.** Due tabelle nuove e una colonna, migrazione automatica 17 → 18, tutte aggiunte:
  - `assist_image_edit_receipts`: i 22 campi della ricevuta dell'engine più `dispatchAtMillis`, con indice unico su app e
    operazione;
  - `assist_image_edit_policy`: `perDay`, `consentRevision`, `revoking`;
  - `usage_events.costSource`, nullo per tutti i consumi di prima.

  41 tabelle, `identityHash` `3f36939344c25bc13a473049e423faa6`. `17.json` è identico. La copia `pampai.db.v17-backup` segue
  la strada esistente.
- **`RicevuteFoto`**, il deposito che il ponte userà. `accepted`, `scheduled` ed `editing` **lanciano** se la ricevuta è
  chiusa, se manca il passo prima, se l'app si sta revocando o se i conti non sono in pari. `done`, `failed` e `released`
  fuori ordine si ignorano.
- **`RegoleFoto`**: tetto per app, e revoca in due tempi. Se PampAI muore a metà, la porta resta chiusa.
- **Riconciliazione** come passo dell'avvio dei dati (ordine 40), prima che l'ospite possa nascere. Se fallisce l'app si apre
  lo stesso e restano ferme solo le foto.

**Tappa 2.**
- **`PampaiSettings.photoEdit`**: servizio, ID e revisione scritti insieme. Nessuna scelta automatica.
- **`ModelliFoto`**: l'unico posto che dice se si può, con quale modello e a che prezzo. `stato()` per le capacità, `piano()`
  per l'accettazione, `controlla()` subito prima di `editing`. Solo dati locali.
- **`RuntimeBudgetCoordinator.photo`**: una prenotazione (`foto/<chiave della ricevuta>`), un trasporto, un saldo. Quota
  `foto/<servizio>/<modello>`, tetto giornaliero di tutti. `BudgetLedger.reserve` non è cambiato.
- **`InvioFoto.invia(piano, foto)`**: fa il solo invio e chiude il conto. Non usa i tipi interni del ponte. Gli errori escono
  come `AiAssistException` con un codice, senza causa e senza testi.
- **Listino delle foto** in `CostTable`, per modello e misura, con la data. C'è **una sola voce verificata**:
  `gemini-3.1-flash-lite-image` a 1K. Tutti gli altri modelli hanno prezzo ignoto.

**Costo scritto nei consumi.** Nell'ordine: detto dal servizio (`dichiarato`), gratuito provato (0, `gratuito`), senza risposta
certa (vuoto, `incerto`), riuscito con prezzo a listino (`stimato`), altrimenti vuoto (`ignoto`). Mai uno zero non provato.

## Che cosa succede se muore il processo qui

| Dove muore | Cosa resta su disco | Al riavvio | Altro invio |
|---|---|---|---|
| Ricevuta `accepted` o `scheduled` | Nessuna prenotazione | Niente consumi. Il ponte chiude `interrupted`, senza spesa | Mai |
| `editing` scritto, prima di prenotare | Nessuna prenotazione, `spent=true` | Niente consumi. Il ponte R38 dice «forse speso»: è prudente, la R39 lo corregge | Mai |
| **Dopo la prenotazione, prima del segno** | Prenotazione aperta, nessuna ora di partenza | Si libera a zero, il posto del giorno torna, nessun consumo | Mai |
| **Dopo il segno, prima del primo byte** | Prenotazione aperta con l'ora di partenza | Vale come forse partita: un consumo `incerto` senza costo, posto occupato | Mai |
| **Invio in corso, o risposta arrivata e non saldata** | Uguale a sopra | Uguale a sopra. La foto, se c'era, è persa | Mai |
| **Durante il saldo** | Una sola transazione: tutto o niente | Uguale alla riga sopra o a quella sotto, mai a metà | Mai |
| **Dopo il saldo, prima di `done`** | Saldo e consumo scritti | Non si riscrive niente. Il ponte chiude `interrupted` con spesa | Mai |
| Durante la riconciliazione | Una transazione, si annulla intera | Si rifà. Due riavvii danno lo stesso conto di uno | Mai |
| Durante una revoca | `revoking=1` | Nessuna ricevuta avanza finché `finisciRevoca` non riesce | Mai |

`mortePuntoPerPunto` copia i file del database mentre l'invio vive e riapre la copia come un processo nuovo. Copre quattro
punti: prima di prenotare, dopo la prenotazione, a richiesta arrivata al servizio, dopo il saldo. La riga «dopo il segno, prima
del primo byte» ha su disco gli stessi dati dell'invio in corso. Revoca e riconciliazione ripetuta hanno prove loro. Non è
provato lo spegnimento improvviso del telefono: l'ultima scrittura di Room può perdersi, e una modifica partita può risultare
mai partita. Anche allora non riparte.

## Prove

**Tappa 1, 11 prove** (le 8 del brief e 3 in più): `Migration17To18Test` (4) e `RicevuteFotoTest` (7). Le tre in più:
`letturaPersaChiudeLeAmmissioni`, `avvioGuastoFermaSoloLeFoto`, `avvioChiudeIContiUnaVolta`.

**Tappa 2, 13 prove** (le 9 del brief e 4 in più): `InvioFotoTest`. Fabbrica, deposito delle chiavi, cataloghi e client Gemini e
OpenRouter sono **quelli veri dell'engine**, con le connessioni portate su un server locale. Le quattro in più:
`cambioAncheTornatoFermaIlPiano`, `saldoNonScrittoNonRiparte`, `tempoScadutoNonEAnnullamento`, `mortePuntoPerPunto`.

**Cadono senza il codice?** Ho tolto o rovinato 26 pezzi di codice, uno alla volta, e ogni volta è caduta almeno la prova giusta.

| Pezzo tolto | Cade |
|---|---|
| ID stabile della prenotazione | `geminiEOpenRouterUnSoloInvio`, `invioDubbioNonRiparte` e altre 5 |
| Quota propria delle foto | `atteseSeparatePerModelloEChat` |
| Guardia del tetto giornaliero | `chatEFotoUltimaRichiesta` |
| Veto dopo la prenotazione, rilascio, segno della partenza | `annulloFraRiservaEInvio` |
| Controllo del saldo già scritto, del modello fisico | `saldoRipetutoUnConsumo` |
| Consumo nella transazione del saldo | `saldoNonScrittoNonRiparte` |
| Limiti del Profilo anche scaduti, gratuito dal listino e non dal nome, niente zeri | `prezziIncompletiMaiGratis` |
| Regola della chiave senza fatturazione | `quattroStatiGeminiECambioChiave` |
| Revisione della scelta, selezione persa | `cambioAncheTornatoFermaIlPiano` |
| Categoria dell'errore al posto del testo | `erroriESaldoSenzaTesti` |
| Origine `incerto` | `invioDubbioNonRiparte`, `annulloFraRiservaEInvio` |
| Tempo scaduto distinto dall'annullamento | `tempoScadutoNonEAnnullamento` |
| `put` che lancia, prima chiusura che vince, annullo anticipato | `accettazioneDopoAnnullamentoLancia`, `invioDopoChiusuraORevocaLancia`, `esitoTardivoNonSovrascrive` |
| Potatura che salta i conti aperti, lettura persa, guasto all'avvio | `ricevutaCompletaETermine`, `letturaPersaChiudeLeAmmissioni`, `avvioGuastoFermaSoloLeFoto` |
| Differenza fra partita e mai partita al riavvio | `avvioChiudeIContiUnaVolta`, `mortePuntoPerPunto` |

La prima volta la guardia del tetto giornaliero non faceva cadere niente: ho aggiunto il controllo che mancava.

**Rosso prima.** Le prove di migrazione sono state viste cadere prima del codice. Quelle della **tappa 2 no**: le ho scritte
insieme al codice, e le prove al contrario qui sopra sono il loro controllo.

## Verifica

Fatta su `efd74b63`, con gli XML svuotati e `--rerun --no-build-cache`.

| Controllo | Esito |
|---|---|
| `testDebugUnitTest` dei tre moduli | **2.805 prove, 0 cadute**: `:app` 187, `:core-assistant` 1.707, `:feature-assistant` 911. Sono le 2.781 di prima più 24. È passata anche la prova instabile del ritaglio |
| `lintDebug` dei tre moduli | `:app` 0 errori. 2 in `:core-assistant` e 5 in `:feature-assistant`: sono i **7 già noti**, che un altro agente sta correggendo su `fix/prova-ritaglio`. **Nei file di questo ramo nessun errore e nessun avviso** |
| `:app:assembleDebug`, `:app:verificaMetodiDexDebug` | Riusciti. Il metodo più grande di PampAI è 12.272 unità su 20.000 |
| `git diff --check`, `engine`, `17.json` | Puliti e invariati |

Non fatti: `:app:assembleProva` (non richiesto per queste due tappe), prove su telefono o tablet, invii veri.

## Scostamenti dal brief e scelte sui punti ambigui

1. **Una foto arrivata durante una revoca** si chiude come `done` già rilasciata, invece di essere ignorata. La spesa si ricorda,
   la copia non si consegna e la ricevuta non resta aperta per sempre.
2. **L'ultimo veto si chiede due volte**, prima e dopo la prenotazione, e non dentro la guardia giornaliera. Dentro avrebbe letto
   impostazioni e chiavi tenendo fermo il tetto di tutte le chat. Ricevuta viva, consenso, limiti del Profilo e prenotazione
   stanno invece nella stessa transazione.
3. **Chiave Gemini dichiarata senza fatturazione:** `image_no_model` col motivo «La chiave scelta non ha la fatturazione». Il brief
   dava la frase e non il codice. Ho seguito P-33.
4. **Chiave da verificare, catalogo assente o in attesa:** `not_ready`, perché fra poco potrebbe andare. Con «Solo modelli
   gratuiti» vince sempre `image_free_only`.
5. **Stessa chiave tolta e rimessa:** se nel mezzo nessuno guarda, il piano resta valido. È la stessa chiave, quindi stesso conto
   e stesso prezzo. Usare l'ora di verifica avrebbe fermato modifiche buone a ogni verifica periodica.
6. **Attesa dopo un limite:** vale la regola della chat, anche senza un 429 se il servizio dice che le richieste sono finite.
7. **Stima dopo l'invio:** foto più token d'ingresso. Il testo d'uscita non si somma, perché nei token d'uscita c'è già la foto.
   Prima dell'invio si mostra il prezzo arrotondato al centesimo per eccesso, 0,04 USD.
8. **`ProfiliFotoR38` non contiene i lati in pixel e le proporzioni:** non li ho verificati e non li ho inventati.
9. **Riconciliazione già collegata all'avvio**, perché deve girare prima dell'ospite. Oggi non trova niente.

## Cosa serve alla tappa 3

- Ordine: `modelli.piano()` → `put(accepted)` → `put(scheduled)` → `modelli.controlla(piano)` → `put(editing)` → `invio.invia()`.
  Con la R39 `controlla` va in `prepare`.
- `capabilities` è sincrona e `ModelliFoto.stato()` no: va chiamata fuori dal filo principale.
- `RicevuteFoto.riconcilia(ledger, budgets::ownsExecution)` va richiamata dopo una lettura fallita, altrimenti le foto restano
  ferme fino al riavvio.
- `RegoleFoto`: `cominciaRevoca` prima di salvare il no, `finisciRevoca` dopo la pulizia, `revocheDaFinire` all'avvio.
- `AssistModelApprovalDao.deleteFor` di Notes cancella anche i sì delle foto (`service` che comincia per `foto/`): va messo il
  filtro, come nell'elenco delle impostazioni.
- `FotoDaInviare.conSelezione` va preso da `call.maskMode`, non dalla presenza dei byte della maschera.
- **Senza rete** il segno della partenza si scrive lo stesso, perché l'engine lo chiede prima di aprire la connessione. Risulta
  «Addebito da verificare» e occupa un posto del giorno, come già succede alle chat. Conviene guardare la rete prima di `editing`.
- Il prezzo va ricontrollato prima dell'invio pagato del § 10.

## Dove attaccare per primi

1. **Un secondo invio pagato.** Tutto poggia su tre cose: chiave della ricevuta stabile, riga in `aria_attempts` mai cancellata,
   `setFixedLengthStreamingMode` dell'engine che vieta al sistema di ripetere la richiesta.
2. **La finestra fra l'ultimo veto e il primo byte.** Lì la ricevuta e il consenso si ricontrollano, la scelta del modello no:
   un cambio in quei millisecondi spende col modello accettato.
3. **Il saldo che non si scrive.** Se il database fallisce dopo una risposta buona, la foto pagata si perde. Il conto resta aperto e
   diventa `incerto` al riavvio.
4. **Le ammissioni chiuse dopo una lettura fallita.** Se la tappa 3 dimentica di riconciliare, le foto restano ferme.
5. **La regola prudente sui limiti del Profilo.** Anche un limite scaduto blocca le foto, e l'utente deve toglierlo.
