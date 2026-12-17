# F12.pampai.27a · Quarta verifica (critico indipendente, Opus)

Guardata solo la differenza `1f90e005..5a2abb28`. I rilievi sono stati scritti prima di leggere il report e le altre revisioni.

## Rilievi

Nessun bloccante e niente da correggere prima dell'unione. Restano cinque note.

**N1 · nota · `ResearchScheduler.kt:162-202` e `ResearchWorker.kt:37-41`: una lettura che si rompe dopo il primo controllo ferma l'area, e l'area non riparte da sola.**
`readPolicy` rimanda il lavoro solo se fallisce il primo controllo. Le stesse scelte si rileggono dopo: `backgroundBudgetReason`, `futureBudgetEligibility`, `validatePlan`. Se si rompe una di quelle, l'area va in `SUSPENDED / STORAGE_OR_SOURCE_UNAVAILABLE` senza una nuova ora. Dimostrato: tetti illeggibili dopo il primo controllo, poi di nuovo buoni, poi `reconcile()`: la riga resta sospesa finche' la persona non cambia una scelta.
Non si spende niente, il Profilo lo mostra, ed era cosi' anche prima della differenza. Un guasto che dura lo prende quasi sempre il primo controllo: serve una lettura che fallisca da sola proprio in mezzo. Raro. La regola 2 («ripartono da sole») qui non vale per intero: va detto nel report o messo in coda.

**N2 · nota · `ResearchScheduler.kt:52-64`: durante l'attesa il pianificatore non sente i cambi.**
Prima un riesame fallito si ignorava e l'ascolto restava acceso. Adesso l'ascolto si chiude e riapre a fine attesa (da 30 secondi a mezz'ora). «Scollega», «Escludi» e «Rimuovi esclusione» non chiamano `reconcile()`: contano sull'ascolto. Dimostrato: guasto passato e fonte revocata durante l'attesa, lo stato si aggiorna solo a fine attesa.
Nessun rischio di spesa: il lavoro in coda rilegge tutto da solo. Si vede solo uno stato vecchio, o una ripresa in ritardo. Servono un guasto e un tocco nella stessa attesa.

**N3 · nota · `PampaiApplication.kt:139`: il pezzo si ricostruisce, ma la sua partenza no.**
Se `researchScheduler.get()` fallisce, chi lo chiede dopo lo costruisce bene (provato), ma nessuno richiama `start()` fino al riavvio dell'app. Lo stesso vale per `TranscribeWorker.start` se fallisce l'ospite. I lavori gia' salvati in WorkManager girano comunque. Con i dati gia' pronti e' molto improbabile.

**N4 · nota · `RuntimeBudgetCoordinator.kt`, `photo()`: il commento nuovo di `end()` non vale per le foto.**
`photo()` toglie ancora l'ID da `active` prima di `end()` e fuori dal lucchetto. Nella prova di carico una foto che finiva e' comparsa 151 volte fra le abbandonate, una chat mai. Nessun danno: la foto e' gia' finita, e togliere due volte la riga e' innocuo. L'ordine serve a `onUnsettled`. Basta precisare il commento.

**N5 · nota · `usage_events`: le frasi gia' scritte restano.**
La differenza ferma le frasi nuove. Le righe delle versioni di prima le tengono fino alla pulizia dei 90 giorni. Nessuna pagina le mostra.

## Che cosa ho provato a rompere

| # | Tentativo | Esito |
|---|---|---|
| 1 | Guasto sulla seconda area a ogni giro, sei giri, con WorkManager vero: la prima area si moltiplica? | Eseguito: regge. Un lavoro singolo e uno periodico; passato il guasto parte anche la seconda |
| 2 | Aree, modelli, tetti, permessi, esclusioni illeggibili, col lavoro singolo e quello periodico insieme | Eseguito: regge. Tutti rimandati, riga intatta, zero prenotazioni; al ritorno un solo invio |
| 3 | Tetti illeggibili dopo il primo controllo | Eseguito: nessun invio, ma l'area resta sospesa (N1) |
| 4 | Guasto dopo un invio gia' partito, poi riga rimessa in coda a mano | Eseguito: regge. Non si rimanda; `RESULT_UNCERTAIN`, un solo invio |
| 5 | Annullamento vero del lavoro mentre aspetta Room | Eseguito: regge. Esce come annullamento, riga intatta |
| 6 | Pulizia d'avvio che lancia un annullamento altrui o altri errori | Eseguito: regge. Il pianificatore parte, niente esce |
| 7 | 320 fra chat e foto contro tre pulizie insieme | Eseguito: regge. Nessuna viva persa, nessuna finita rimasta (N4 per le foto) |
| 8 | 30 chat annullate mentre nascono o finiscono | Eseguito: regge |
| 9 | Frasi e chiavi finte in tutti i tipi di `AiError`, in altre eccezioni e nell'errore nuovo del pianificatore | Eseguito: nessuna passa |
| 10 | Pezzo che la prima volta non si costruisce (Dagger e `lazy` di Kotlin) | Eseguito: la volta dopo si costruisce (N3 per la partenza) |
| 11 | Scelta cambiata durante l'attesa | Eseguito: sentita solo a fine attesa (N2) |
| 12 | Quattro modifiche cattive al codice: ordine di `end()`, lavoro fallito invece di rimandato, attesa mai azzerata, frase nei consumi | Eseguito: le prove del lotto le prendono tutte e quattro |
| 13 | Giro stretto: una lettura che fallisce subito, o subito dopo un riesame riuscito | Solo letto: sempre almeno 30 secondi di attesa |
| 14 | Lettori del campo dell'errore: pagina Consumi, strumento `consumi`, conto delle richieste | Solo letto: guardano solo se c'e' o no. Gli altri che scrivono i consumi usano gia' codici |
| 15 | Blocco reciproco fra `lock` e Room dopo il cambio di `end()` | Solo letto: stesso ordine di prima |
| 16 | `ResearchSettingsUnreadable` lanciato dopo l'inizio | Solo letto: nasce solo in `readPolicy`, prima di ogni scrittura |

Prove del lotto: `ResearchSchedulerTest`, `ArrivedAnswerTest`, `FreeOnlyTest`, `VisionUsageTest`. Nel primo giro, insieme alle mie, e' caduta solo `onDemandInitializationUsesApplicationConfigurationAndCustomFactory`: la mia classe lasciava acceso il WorkManager di prova. Senza la mia classe passa.

## Dopo aver letto il report e le altre revisioni

- **N3 e N5** il report li dice gia' (per N3 non dice che anche `TranscribeWorker.start` non si ripete). **N1** lo dice a meta'.
- **Non sono d'accordo sul motivo di N1.** Il report scrive che l'area resta sospesa perche' «un invio puo' essere gia' partito». Vale a ricerca
  cominciata. Non vale per le letture fra `readPolicy` e la riga `RUNNING`: li' non e' ancora partito niente (zero ammissioni nella mia prova) e
  si potrebbe rimandare senza rischio. Resta una nota.
- **N2 manca nel report.** E' un effetto piccolo ma nuovo: prima, dopo un riesame fallito, il cambio dopo si sentiva subito.
- **N4:** «L'ID e la riga vanno via insieme» vale per chat, dettature e lavori, non per le foto.
- **A1, N7 e N8 della terza verifica:** d'accordo, sono chiusi.

## Che cosa non ho verificato

- Telefono, tablet, rete e servizi veri. I guasti di Room sono finti (tabelle rinominate).
- `PampaiApplication` col grafo vero di Hilt che fallisce: ho provato solo che i due meccanismi riprovano a costruire.
- La ricerca intera dentro `ResearchRunner`: nelle mie prove e' finto, il codice l'ho letto.
- Le attese di WorkManager nel tempo vero e un errore che non e' una `Exception` (memoria finita): fuori dal `catch` del pianificatore, come prima.
- Le suite complete dei tre moduli, il lint e l'APK.

## Verdetto: REGGE

Sedici tentativi, dodici eseguiti e quattro solo letti. Nessun secondo invio, nessuna spesa senza permessi leggibili, nessuna chiusura dell'app
e nessun testo nei consumi nuovi. Le modifiche di prova sono state tolte.
