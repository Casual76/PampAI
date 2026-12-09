# Adozione del Fluid Engine R36 in PampAI

Ramo `f12/r36-adozione`, da `origin/main` a `0994f42` (codice uguale a `b60ec66`). Fatta sulla Cloud VM il 9/12/2026.

## Cosa è cambiato

- **Engine:** il sottomodulo `engine/` passa da R35 `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` a R36
  `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981` (ramo `t3/liquid-glass-engine` di `Casual76/fluid-engine`). Il
  sottomodulo del worktree era già inizializzato: è bastato `git -C engine fetch origin` e il `checkout` del commit.
- **`engine.properties`:** `engine.commit` e `engine.updatedAt` (2026-12-09), come per la R35. Versione
  (`4.0.0-dev`) e moduli (12) uguali.
- **`ADOZIONE.md`:** la sola sezione nuova della R36 riguarda Pampa Store (l'Hub); per PampAI non ci sono passi. Il
  CHANGELOG non ha voci **BREAKING**.
- **`PampaiAssistTranscriber`:** solo commenti. La nota «R35: OpenRouter non manda `options.prompt`, P-28b per R36»
  ora dice che da R36 lo manda.

## Policy (`AiAssistPolicy.DEFAULT`)

R36 cambia la tabella di serie: MyCloud Gallery `Answering + ScopeFile`, Pampa Notes `AllScopes + ScopeFile`,
Fluid Weather `Answering + ScopeChat` senza `requiresHistory`. PampAI usa la tabella di serie
(`AiAssistPolicy(devBuild = …)` in `PampaiAssistHosting`) e non ha una policy sua: non è cambiato niente.
Nessuna prova di PampAI fissava le tre voci cambiate. Le prove che usano Fluid Weather come app chiamante usano domande
della 3 o il consenso, che restano uguali, e Pampa Notes compare solo come app degli strumenti di scrittura. Sono tutte
verdi senza modifiche.

## Prove cambiate

| Prova | Perché |
|---|---|
| `FreeOnlyTest` (rete finta) | In R36 (P-28) le trascrizioni passano da `ProviderWireAttempt` e chiamano l'overload `internal` di `AiHttp.postJson`, quello col corpo già in byte. La rete finta intercettava solo quello pubblico con `JsonObject`, e così «C2 - trascrizione vocale OpenRouter come unico STT a pagamento…» non riceveva la risposta finta (`null` invece di «ciao dal cloud»). Ora intercetta anche quell'overload, come già faceva per l'overload `internal` di `postJsonStream`. Le asserzioni non cambiano. |

## Aggiramenti

- **Tenuto, di proposito:** `PampaiAssistTranscriber.transcribeGeminiSinglePost`. Era nato per il difetto chiuso da
  P-28c (Gemini faceva una seconda POST fuori budget). R36 lo corregge nell'engine, ma la strada di PampAI resta per due
  motivi. (1) `RuntimeBudgetCoordinator.foregroundSpeech` prenota una volta sola e non mette un
  `ProviderExecutionContext`, quindi il ripiego dell'engine sarebbe una seconda POST sulla stessa prenotazione. (2)
  L'engine ripiega su ogni `AiError.BadRequest`, mentre PampAI non ripiega su un blocco di sicurezza o su una lingua
  rifiutata. Portare la trascrizione al budget «sul filo» è un lavoro a parte; il motivo è scritto nel KDoc.
- **P-27, P-28a/b/d, P-29, P-30a, P-30b:** nel codice di PampAI non c'erano aggiramenti locali per questi difetti (né
  `disconnect` manuali su `AiHttp`, né filtri dei messaggi vuoti, né lucchetti attorno a `setAppConsent`). Non c'era
  niente da togliere.
- **`ToolCard` nuove** (`weather/window`, `weather/trip`, `weather/nowcast`, `gallery/media`): PampAI non usa
  `ToolCard` da nessuna parte. Non si rompe niente; le schede arrivano con la .7b.

## Engine doctor

Sulla VM `pwsh` non c'è, quindi `engine/tools/engine-doctor.ps1` non si può lanciare. Ho rifatto in bash i suoi 7
controlli, uguali allo script, e sono tutti **7/7 ok**:

```
ok  engine.properties: versione 4.0.0-dev, cartella engine
ok  ENGINE_VERSION: 4.0.0-dev
ok  EngineBuild.VERSION: 4.0.0-dev
ok  nessuna modifica locale
ok  agganciato per commit a 9ef28de
ok  settings.gradle include i moduli dell'engine
ok  moduli inclusi (12)
```

Sul PC conviene rilanciare lo script vero.

## Suite

Comando: `:core-assistant:clean :feature-assistant:clean :app:clean` più i tre `testDebugUnitTest --rerun`,
`--max-workers=2`, con gli XML vecchi cancellati prima.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|---:|
| `core-assistant` | 128 | 1.003 | 0 | 0 | 0 |
| `feature-assistant` | 43 | 243 | 0 | 0 | 0 |
| `app` | 15 | 124 | 0 | 0 | 0 |
| **Totale** | 186 | **1.370** | 0 | 0 | 0 |

Il primo giro (prima della correzione di `FreeOnlyTest`) aveva 2 prove rosse:

- la `FreeOnlyTest` C2 descritta sopra;
- `MemoryClassificationIntegrationTest.actualEngineNeverPublishesPrivateDoneBeforeDeferredSqliteCommitSucceeds`, con
  `IllegalStateException: Foreign Key Constraints cannot be enabled or disabled while there are transactions in
  progress` alla riga 289 (`setForeignKeyConstraintsEnabled(true)`). La prova accende le chiavi esterne subito dopo
  `createConversation`. Se in quell'istante l'`InvalidationTracker` di Room ha ancora una transazione aperta sul suo
  esecutore, la chiamata fallisce: è una corsa della prova, che non dipende dall'engine. È passata da sola e nel
  secondo giro completo. Non l'ho toccata; se torna, va resa robusta (aspettare l'esecutore di Room o accendere le
  chiavi prima di creare la conversazione).

## Variante `prova` (R8)

`:app:compileProvaKotlin :app:minifyProvaWithR8`: **verde** (BUILD SUCCESSFUL in 10m 38s), senza «Missing class» né errori di R8, quindi le regole di keep reggono con la R36. Gli APK firmati si fanno sul PC.

## Guardie

- Room fermo a **v14** (`PAMPAI_DB_VERSION = 14`, nessuno schema nuovo).
- Nessun permesso nuovo: i manifest non sono cambiati.
- `docs/piano-4.0/piano.md` invariato.

## Cambi visibili all'utente (dall'engine)

- **P-29:** il segnaposto del compositore è più scuro in tema chiaro, con contrasto di almeno
  4,5:1 (prima circa 3,07:1 nella Home).
- **Policy:** Fluid Weather può aprire chat di testo in PampAI (protocollo 5); Pampa Notes e MyCloud
  Gallery possono mandare ad Aria il file aperto, sempre dopo il sì dell'utente per i file.
- **P-28a:** annullare una risposta o una dettatura chiude subito la connessione, anche a metà invio o lettura.
- **P-28b:** con OpenRouter la dettatura manda anche il vocabolario a Whisper, quindi i nomi propri dovrebbero
  riconoscersi meglio.
- **P-30a/b:** le chat importate da un'altra app non hanno più bolle vuote. Revocare il consenso di un'app durante un
  import ferma il filo in arrivo.
- **Engine, comuni a tutte le app:** sui tasti di vetro spenti non c'è più l'alone quadrato, e nelle barre laterali
  una parola sola non si spezza a metà.
