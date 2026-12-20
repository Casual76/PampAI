# Adozione del Fluid Engine R39 in PampAI

- **Engine:** tag `v4.0.0-r39`, commit `d5aacc8df8acfa4e3b3a0679392ced97e6c1f5e4` (da R38 `2f13ea06`).
- **Ramo:** `f12/r39-adozione`, worktree `D:\t3-worktrees\pampai\f12-r39`, build in `D:/pampai-build/f12-r39`.
- **Base:** `t3/diagnosi-tempi-chiedi-ad-aria@dd627387`, cioè `main@185c85c2` più la diagnosi dei tempi già installata sull'S25
  (`643b651f`), più i rilievi tardivi della .6b3 chiusi il 19/12 (`e436ae9f`).
- **Room:** nessuna modifica dello schema. **Permessi Android:** nessuno nuovo.

## Che cosa cambia

| Punto della R39 | In PampAI |
|---|---|
| `setAppConsent` e `setNeedConsent` tornano un esito | Vale come fatto solo `Applied`: in `SettingPorts` (Aria dalla chat), in `AssistRevocationCoordinator` e `AssistAppsViewModel` («App che usano PampAI») |
| `Step.Decided.notSaved` | `AssistGateActivity`: il foglio non si chiude in silenzio. «Riprova» solo se può riuscire; se no dice che la scelta è cambiata o che l'app è stata bloccata. All'app torna lo stato riletto alla chiusura |
| `choose` risponde `Stale` se la proposta è cambiata | `TranscribeChoices.answer` usa l'esito, non più il `decisionId` diverso |
| `ChatDelta.Thinking`, `Working.reasoning` | Spenti in modo esplicito (`modelThoughts = false` in `ChatSteps`). Nella diagnosi una domanda scaduta con soli pensieri è `REASONING`, «Aria stava ragionando»; il testo non si conserva |
| `AssistantState.Working` ha un campo in più | Tre prove che lo costruivano contando i parametri ora cercano il costruttore intero |
| Titolo agganciato come intestazione | Nessuna prova di PampAI usava `!isHeading()` |
| `raw` negli scambi salvati | PampAI non ha mai salvato scambi con una versione di sviluppo della R39: niente da togliere |
| `FluidAudioRecorder.closing` | PampAI non usa `FluidAudioRecorder`: niente da fare |

## Trovato dalle revisioni indipendenti (GPT-6.2 Sol, sola lettura)

1. **Giro 1, non regge:** sì superato da un blocco chiuso in silenzio; stato vecchio rimandato all'app; revoca salvata mostrata come
   fallita se si inceppa la pulizia (`ConsentCleanupException`); proposta di trascrizione nuova scambiata per una scelta accettata.
2. **Giro 2, non regge:** due prove che non arrivavano a `NotReady`; sì secondario che sopravvive a «Dimentica l'app» (P-116);
   «Riprova» che non poteva riuscire; più trascrizioni ferme sulla stessa chiave con una sola che ripartiva; due risposte in parallelo.
3. **Giro 3, non regge:** due correzioni del giro 2 troppo larghe (un permesso dato altrove tolto, domande sulla fatturazione fatte
   decadere con Aria spenta); «Chiudi» seguito da «Riprova» che poteva salvare dopo la chiusura.
4. **Giro 4, non regge:** chiusi gli ultimi due; un permesso dato altrove col foglio aperto poteva sopravvivere a «Dimentica l'app»
   arrivata durante la risposta. Corretto in `19b0651c`, con la prova `forgetAlsoDropsYesGivenElsewhere`.
5. **Conferma finale su `withoutOrphans`:** il rilievo del giro 4 è chiuso. Il verdetto formale resta «non regge» per un caso minore,
   **accettato dall'orchestratore**: se col foglio aperto l'app torna «da chiedere» dalle impostazioni e lì si dà di nuovo il permesso
   che il foglio chiede, PampAI lo toglie e lo richiede insieme al sì dell'app. Danno: una domanda in più. Nessun permesso resta attivo
   senza che la persona lo sappia. Per evitarlo servirebbe distinguere una revoca arrivata durante la risposta da una precedente: lo
   farà l'engine con P-116, e allora `withoutOrphans` si toglie.

## Prove, compresi i fallimenti

| Lotto | Dove | Commit o impronta | Esito |
|---|---|---|---|
| `compila` | PC | `eccb1fae` | Compilazione dei tre moduli riuscita, prima delle modifiche di adozione |
| `suite` | PC | — | Non valida: lanciata dalla cartella principale invece che dal worktree, fermata in configurazione dopo 23 s. Nessun effetto su `main` |
| `suite2`, `suite3`, `mirate-g2`, `mirate-g3` | PC | — | Annullate dall'orchestratore (codice superato o PC da lasciare libero per i video di Gallery). Nessun esito |
| mirate | VM | `19b0651c` | 159 su 165. Sei rosse in prove nuove: cinque in `ConsentOutcomeTest`, una in `changedOfferIsNotAnAcceptedChoice`. `AssistGateActivityTest` 35 su 35 |
| `mirate-g5` | PC | `5f7b23d0…` | 162 su 166. Verdi le due prove sulla proposta cambiata. Quattro rosse in `ConsentOutcomeTest` |

| `mirate-g6` | PC | `dfabe0af…` | 164 su 166. `ConsentOutcomeTest` con l'ospite vero: due rosse, perché l'ospite nasceva già pronto |
| `mirate-g7` e `suite-g7` | PC | `34a291bd…` | Mirate tutte verdi. **Prima suite completa: 2.920 su 2.924**, quattro rosse (sotto) |
| `mirate-g9` | PC | `a167b813…` | 294 su 295, con le prove di riservatezza corrette tutte verdi. Rossa solo `reducedMotionRowAtOnce` |
| `diagnosi-riga` | PC | prova temporanea, tolta | Con «Riduci movimento» la riga è intera (144) dal primo fotogramma; con l'animazione è a 0 fino al secondo |

| **`suite-g10`** | PC | `1b6876c2…`, registrato in `13be1b75` | **2.925 su 2.925**, 340 XML freschi: 1.727 + 996 + 202. Zero fallite, errori e saltate |
| `lint-g10` | PC | `1b6876c2…` | `core-assistant` 0 errori e 46 avvisi, `feature-assistant` 0 errori e 39 avvisi. `app`: 1 errore in `local.properties` (percorso con i due punti non protetti), file locale e fuori dal repository |

| `lint-app` | PC | `13be1b75` | Non valido: corretto il file locale, Gradle ha riproposto il rapporto vecchio senza rifare l'analisi |
| `lint-app2` | PC | `13be1b75` | `app` 0 errori e 41 avvisi, analisi rifatta da capo con `--rerun` |
| `apk` | PC | `13be1b75` | `debug` e `prova` R8 costruiti, `lintVitalProva` superato. Metodo più grande di PampAI: 11.529 unità in `debug`, 6.330 in `prova`, su 20.000. Di tutto l'APK: 28.949 e 11.562, su 60.000 |

**APK di prova, firma v3, non installati:** `debug` 187.190.987 byte, SHA-256 `eb4aec69b47fd8d5b38696d2d24ff07fb736391ac18813ee82f61360cb4c1d66`;
`prova` 65.754.246 byte, SHA-256 `0a0238269c4bf2adcda3c1ca78d6ff426030f59e5f8be740bc052edd641c272a`.

**Chiamate troppo nuove** (`newapi.py` dell'engine, sulla `prova` R8): nessun rilievo per `minSdk 29`. L'unica sopra il limite è
`Arrays.equals` a intervalli (API 33) in `AdjustShader`, dichiarato `@RequiresApi(TIRAMISU)` e invariato dalla R38.

**Le quattro rosse della prima suite.**
- `multiTurnTextChatDerivesTitle`: la storia parte, ma `Message.Assistant.toString()` dalla R39 tace il testo e la prova lo leggeva lì.
  **Lo stesso modo di leggere stava in 11 file di prove di riservatezza, che sarebbero rimaste verdi anche con una fuga.** Ora usano
  `wireText()` (`WireText.kt`, con `WireTextTest` che cade se un giorno si perde un pezzo). Nessuna fuga trovata.
- `unsavedConsentIsExplained`: prova nuova con una spia di MockK che funzionava o no secondo l'ordine. Ora usa l'ospite vero.
- `sttChoicePersistsAcrossRecreation`: file temporaneo occupato da un altro processo di Windows. Stesso caso già scritto in `F6d-report.md`.
- `reducedMotionRowAtOnce`: la prova non lasciava consegnare il tocco al Looper di Android prima dei fotogrammi. Aggiunta l'attesa, che
  non fa passare fotogrammi; il controllo resta severo.

**Causa delle prime rosse.** MockK non intercetta `setAppConsent` della R39: nella JVM ci sono due metodi con lo stesso nome e gli stessi
parametri, uno con l'esito e uno senza (`@JvmName`, per la compatibilità binaria). Gli esiti finti non arrivavano mai.
`ConsentOutcomeTest` ora usa l'ospite vero e provoca gli esiti. La prova sulla proposta usava lo stesso banco per due opzioni di fila, e
la seconda partiva con il servizio già al limite: ora sono due prove. Nessuna rossa veniva dal codice di PampAI.

## Richiesta all'engine

**P-116, media, riprodotta.** In `AiAssistConsent.answer` un sì secondario può essere scritto dopo un blocco o dopo «Dimentica l'app»,
perché il timbro delle revoche si prende dopo la lettura di `appAllowed`. Le prove `yesWrittenAfterForgetDoesNotSurvive` e
`forgetAlsoDropsYesGivenElsewhere` lo forzano sull'ospite vero. Protezione locale: `AssistGateActivity.withoutOrphans`.

## Prova vera con Claude, via OpenRouter

Autorizzata da Alessio il 20/12 su Haiku 5.5, entro 0,10 USD in tutto. Orchestratore e servizio veri dell'engine, dati inventati, chiave
dal deposito cifrato. La prova era temporanea e non è nel repository.

| Domanda | Invii | Pensieri firmati rimandati | Esito | Costo |
|---|---|---|---|---|
| Semplice, ragionamento medio | 2, tutti HTTP 200 | 0: ha chiamato lo strumento senza ragionare prima | Nessun errore, **non conclusiva** | 0,00023 USD |
| Con un codice da ricavare, ragionamento alto | 2, tutti HTTP 200 | 1 su 1 | **Verificata**: accettati, nessun campo tolto, risposta giusta | 0,00049 USD |

Vale per un solo giro di strumento e per Haiku 5.5. Non provati: più strumenti di fila e gli altri modelli Claude.

## Resta aperto

- **Pensieri del modello (P-94):** vanno decisi da Alessio. Dove si vedono, se si salvano col `Run` (serve una versione nuova di Room,
  dopo la v18 della .27a), che cosa succede sulla schermata di blocco e nelle chat temporanee.
- **Aspetto:** menu, fogli e avvisi più smerigliati, da guardare una volta sul Tab S9, insieme alla modifica delle foto e sulla R39.1.
- **R39.1, in arrivo:** MG-35 (una foto scartata dopo una consegna in ritardo resta registrata), PS-04 (schede ferme senza vetro dopo
  uno scorrimento pesante), E-209 (niente modello del telefono al server dell'account). Non si pubblica sulla R39.
- **P-114 e P-115:** nell'engine, per la R40. La causa del timeout di FluidWeather non è ancora nota.
- **Modifica delle foto (.27a):** tappa 3 su questa base, da coordinare solo con MyCloud Gallery.
