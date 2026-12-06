# F12.pampai.1b · Verifica indipendente finale

**SI UNISCE** il delta `68b3f54..f1b7ad7` sul ramo `f12/1b-engine-4`, testa `f1b7ad7c6971255c52c77889c5356d262139d55c`. [Verifica del secondo giro](<D:/t3-worktrees/pampai/f12-1b/docs/piano-4.0/revisioni/F1b-verifica-2-sol.md>)

| Rilievo | Esito | Riscontro |
|---|---|---|
| V2 · C3 | Chiuso | `beforeAttempt` include `ledger.reserve` nel `try`. Se `reserve` lancia dopo il commit, il `catch` chiama `releaseIfReserved` in `NonCancellable` e rilancia la cancellazione. La transazione aggiorna soltanto la riga dell’esecuzione corrente con `settlementKey` nullo, la marca `NOT_DISPATCHED` e azzera richieste, token e costo. V2b simula l’eccezione dopo un commit Room e verifica la riga liquidata e zero POST. [Coordinatore](<D:/t3-worktrees/pampai/f12-1b/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/RuntimeBudgetCoordinator.kt:144>) · [Ledger](<D:/t3-worktrees/pampai/f12-1b/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/durable/BudgetLedger.kt:124>) · [V2b](<D:/t3-worktrees/pampai/f12-1b/core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/runtime/FreeOnlyTest.kt:522>) |
| V3 · C8 | Chiuso | `ProvaKeyStoreLock` espone il mutex unico di `core-assistant`. `CopioneReceiver` lo tiene per tutto `on` e `off`, `KeysImportReceiver` per importazione e rimozione. Il ViewModel lo usa per `saveAndVerify` e `removeKey`, mentre `verifier.verify` gira fuori dal lock. Il confronto con la sentinella e la relativa scrittura del copione sono così serializzati con le scritture UI. V3b sovrappone `off` e il vero `saveAndVerify` sullo stesso DataStore, con verifica di rete simulata. Controlla l’attesa della UI con un campionamento a 60 ms e la presenza finale della chiave salvata. [Mutex](<D:/t3-worktrees/pampai/f12-1b/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/KeyStoreWriteLock.kt:10>) · [Delega](<D:/t3-worktrees/pampai/f12-1b/app/src/diProva/kotlin/dev/pampa/pampai/prova/ProvaKeyStoreLock.kt:12>) · [Copione](<D:/t3-worktrees/pampai/f12-1b/app/src/diProva/kotlin/dev/pampa/pampai/prova/CopioneReceiver.kt:116>) · [Importazione](<D:/t3-worktrees/pampai/f12-1b/app/src/debug/kotlin/dev/pampa/pampai/debug/KeysImportReceiver.kt:137>) · [ViewModel](<D:/t3-worktrees/pampai/f12-1b/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsViewModel.kt:120>) · [V3b](<D:/t3-worktrees/pampai/f12-1b/app/src/testDebug/kotlin/dev/pampa/pampai/prova/CopioneTest.kt:349>) |
| Consumi | Chiuso da codice | Il sottotitolo usa `usageKindLabel(model.kind)`. Sia `ROUTER` sia `router` diventano «dietro le quinte». L’etichetta è presente nei DEX di entrambi gli APK. [Riga di Consumi](<D:/t3-worktrees/pampai/f12-1b/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/usage/UsageRoute.kt:119>) · [Etichette](<D:/t3-worktrees/pampai/f12-1b/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/usage/UsageRoute.kt:161>) |

## Prove archiviate

I conteggi delle 109 suite coincidono con i rispettivi elementi `testcase`. Tutte le suite sono successive all’ultima modifica del delta, il 6 dicembre 2026 alle 22:56:37 UTC. Gli otto file del delta corrispondono ai blob del commit. Le suite archiviate riportano V2b e V3b verdi. [XML V2b](<D:/pampai-build/f12-1b/core-assistant/test-results/testDebugUnitTest/TEST-dev.pampa.pampai.core.assistant.runtime.FreeOnlyTest.xml>) · [XML V3b](<D:/pampai-build/f12-1b/app/test-results/testDebugUnitTest/TEST-dev.pampa.pampai.prova.CopioneTest.xml>)

| Modulo | XML | Test verdi | Falliti | Errori | Saltati | Suite del 6 dicembre, UTC |
|---|---:|---:|---:|---:|---:|---|
| `core-assistant` | 77 | 511 | 0 | 0 | 0 | 23:07:17–23:08:27 |
| `feature-assistant` | 23 | 114 | 0 | 0 | 0 | 23:20:06–23:21:28 |
| `app` | 9 | 70 | 0 | 0 | 0 | 23:08:40–23:08:51 |
| **Totale** | **109** | **695/695** | **0** | **0** | **0** | |

`apksigner verify --print-certs --verbose` (build-tools 37.0.0) ha restituito codice 0 per entrambi, con firma v3 e un firmatario `CN=Pampa, O=PampaStore, C=IT`. SHA-256 del certificato `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`.

| APK | Modifica UTC | SHA-256 ricalcolato |
|---|---|---|
| [app-debug.apk](<D:/pampai-build/f12-1b/app/outputs/apk/debug/app-debug.apk>) | 6 dicembre, 23:10:30 | `89DD39A74A77B38B3561E03DC8ADB75557F8FCD881B5AF879E840EE83835DCFB` |
| [app-prova.apk](<D:/pampai-build/f12-1b/app/outputs/apk/prova/app-prova.apk>) | 6 dicembre, 23:13:50 | `0513409507F51D319ECE9D562A76FD22B83D3620A4CBEDD06772695FAB0A8D8A` |

La verifica finale si basa su sorgenti e artefatti, senza rilanciare Gradle o l’emulatore. Il collaudo funzionale di `.1` è documentato sul commit precedente `06baf7c`. [Rapporto emulatore](<D:/t3-worktrees/pampai/f12-1b/docs/piano-4.0/revisioni/F1b-emulatore-sol.md>)

