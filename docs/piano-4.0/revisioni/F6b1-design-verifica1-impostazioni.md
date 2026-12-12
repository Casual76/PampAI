# F6b1 · ramo design/aria-minimale · verifica 1 · impostazioni, modelli, marchi

**Verdetto: UNISCE** (nessun rilievo bloccante; quattro da correggere, consigliati prima del prossimo APK)

- Intervallo: `git diff cf8bae2 c200040` (ignorata l'unione `d762b09`). Copia: `D:\t3-worktrees\pampai\aria-minimale`.
- Lavoro di sola lettura: nessuna build, nessuna prova eseguita, nessun dispositivo. Quello che riguarda il rendering
  (contrasto sul vetro, fluidità) è dedotto dal codice e lo indico nel rilievo.
- Righe riferite a `c200040`. Percorso base: `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`.

## Rilievi

### 1. Da correggere · La licenza di Lobe Icons non si vede nell'app
- File: `settings/SettingsRoute.kt:133` (`fluidLicensesSection()` senza argomenti), `src/main/assets/licenses/lobe-icons.txt`.
- La pagina Informazioni mostra solo `FluidEngineLicenses` (vedi `engine/engine-ui/.../FluidLicenses.kt:49-110`). Nessun codice
  legge `assets/licenses/lobe-icons.txt` né aggiunge una voce `FluidLicense` per Lobe Icons.
- Scenario: Impostazioni → Informazioni → Licenze. Compaiono AndroidLiquidGlass, LibrePods, Material Symbols, Haze, ThumbHash,
  Inter, Square. Lobe Icons non c'è, e non c'è nemmeno la frase «i marchi appartengono ai rispettivi titolari» presente in `aria-icone-vetro.md`.
- Il file è nell'APK, quindi la condizione MIT («notice included in copies») è probabilmente rispettata. Manca invece quello che
  chiedeva il perimetro: la licenza raggiungibile dall'app. Correzione: passare `licences = FluidEngineLicenses + FluidLicense("Lobe Icons", "LobeHub — Copyright 2023", "MIT License", "https://github.com/lobehub/lobe-icons", "I loghi dei modelli e dei servizi. I marchi appartengono ai rispettivi titolari.")`.
- Sicurezza: alta (lettura diretta).

### 2. Da correggere · Loghi a 640×640 decodificati a ogni riga
- File: `theme/AriaBrands.kt:86` (`painterResource(brand.image)`), i 19 `res/drawable-nodpi/aria_logo_*.png` (tutti 640×640,
  PNG a tavolozza, 1,8–19 KB su disco).
- `drawable-nodpi` impedisce il ridimensionamento per densità. `painterResource` su un'immagine raster la decodifica con
  `remember` legato al singolo punto di chiamata, senza una cache condivisa. Ogni marchio diventa una bitmap ARGB da circa 1,6 MB,
  mostrata a 16–36 dp.
- Scenario: con OpenRouter verificato apro «Tutti i modelli». Ogni riga di `ModelChoice` (`chat/ExactModelPicker.kt:326,333`)
  decodifica due loghi, circa 3,2 MB. Scorrendo un catalogo di centinaia di modelli, le righe che rientrano vengono decodificate
  di nuovo sul thread principale. Nella pagina Consumi (`usage/UsageRoute.kt:337`) tutte le righe di un servizio stanno in un
  gruppo non pigro e vengono decodificate insieme. Le conseguenze probabili sono scatti e raccolte di memoria frequenti.
- Correzione: ridurre i PNG a 96–128 px, o metterli in `drawable-xxhdpi` a 108 px, oppure usare WebP o vettori.
- Sicurezza: media. Il costo di decodifica è certo. L'effetto sulla fluidità va misurato sul dispositivo.

### 3. Da correggere · Il menu rapido propone modelli a pagamento con «Solo modelli gratuiti» acceso
- File: `chat/ExactModelPicker.kt:131-146` e `quickModels` a `354-363`. Confronto con `settings/ModelOverview.kt:25-30`, che invece avvisa.
- `quickModels` completa i quattro posti con `state.options` nell'ordine del catalogo, senza `AiFreeOnly`. La riga mostra solo il
  prezzo (`modelCost`) e nessun avviso.
- Scenario: verifico solo OpenRouter, accendo «Solo modelli gratuiti» e non ho preferiti né recenti. Tocco il nome del modello
  in chat e tra i quattro modelli rapidi compare un modello a pagamento («Circa 0,3 centesimi a domanda»). Lo tocco: diventa la scelta della chat
  e di tutte le nuove chat (`ModelSelection.save` scrive anche `last`). Al primo invio `FreeOnlyGuard`
  (`core-assistant/.../FreeOnly.kt:170-197`) lo rifiuta. Il blocco regge e nessun modello a pagamento viene usato, quindi il rilievo non è bloccante.
  La nuova strada rapida però porta a un errore che solo la pagina Modelli spiega.
- Nel foglio completo la stessa mancanza c'era già a `cf8bae2`. Il menu rapido la rende molto più a portata di mano.
- Correzione: quando `AiFreeOnly.applies` è acceso, escludere dal riempimento i modelli non gratuiti. In alternativa,
  mostrare «Solo gratuiti · non disponibile» come fa `ModelOverview.unavailable`.
- Sicurezza: alta sul codice. Media sull'ordine reale del catalogo di OpenRouter (non letto).

### 4. Da correggere · La ricerca nelle impostazioni non trova nulla se una parola non è nell'indice
- File: `settings/SettingsDirectory.kt:30` (`words.all { it in terms }`), `:34` (parole ignorate), `:108-118`.
- Ogni parola deve comparire come sottostringa. Basta una parola non prevista per azzerare tutti i risultati.
- Scenari (dedotti leggendo l'indice):
  - «cambio modello»: «cambio» non è contenuto in «cambiare». Risultato: «Nessuna impostazione trovata».
  - «come cambio il modello», «dove metto la chiave», «voglio spegnere Aria»: «come», «dove», «metto», «voglio» non sono in
    nessuna voce, quindi zero risultati.
  - «tema scuro» funziona, «modalità scura» no («modalita» non c'è).
- La prova `SettingsHubTest.findHiddenDestinationsDirectly` usa solo parole presenti nell'indice («cambiare il modello»), per
  questo passa.
- Correzione: ordinare per numero di parole trovate invece di richiederle tutte (con almeno una parola trovata), oppure confrontare le radici
  (prime 5 lettere) e aggiungere alle parole ignorate «come, dove, voglio, posso, a, e, o, in, con, su».
- Sicurezza: alta.

### 5. Nota · Nella pagina «Stato di Aria» la riga Modelli non dice il modello
- File: `settings/SettingsRoute.kt:105-107` (il modello attuale si calcola solo per `HUB`), `settings/SettingsDirectory.kt:73`,
  `settings/SettingsRoute.kt:197`.
- Scenario: Impostazioni → Stato di Aria. La riga «Modelli» dice «Scegli chi risponde» con l'icona generica, mentre l'indice
  dice «Qwen 3.8 27B · Groq» con il logo Qwen. È la stessa voce, con due testi diversi.

### 6. Nota · Le impostazioni cambiano il modello della chat aperta senza nominarla
- File: `settings/ModelOverview.kt:81-92`, `PampaiRoot.kt:322`.
- La pagina Modelli usa il `ChatViewModel` della home. L'etichetta dice «Prossimi invii» e il foglio «La scelta vale anche per le
  nuove chat», ma non dice quale chat. «Ultima risposta» (`:108-111`) è quella della chat aperta, senza dirlo.
- Scenario: apro le impostazioni dalla cronologia per cambiare il modello «in generale». Cambio anche la chat lasciata aperta,
  e lo capisco solo leggendo con attenzione. Il comportamento è corretto e coerente con il documento. Suggerisco di aggiungere il titolo della chat nell'etichetta
  («Prossimi invii · ‹titolo›») e «in questa chat» accanto a «Ultima risposta».

### 7. Nota · Marchi: la famiglia del nome vince sul proprietario
- File: `theme/AriaBrands.kt:51-73`.
- Le corrispondenze richieste funzionano: `gemma` e `gemini`, `grok` e `groq`, `openrouter/…`, `:free`, `meta-llama/`, `qwen/`,
  `moonshotai/kimi`, `z-ai/glm`, `x-ai/`, `models/`. Un nome sconosciuto ripiega su `AriaGlyph.Models`.
- Casi discutibili, dedotti: `nvidia/llama-3.3-nemotron-super-49b` → Meta (OpenRouter lo presenta come NVIDIA);
  `tngtech/deepseek-r1t2-chimera:free` → DeepSeek; `eleutherai/gpt-neox-20b` o `…/gpt4all-…` → OpenAI;
  `openrouter/<modello stealth>` mostra il logo del servizio come se fosse il produttore.
- Le prove (`AriaBrandsTest`) non coprono `x-ai/grok-*`, `moonshotai/kimi-*`, `z-ai/glm-*` né il caso nvidia. Proprio grok e groq
  erano il punto delicato.

### 8. Nota · Accessibilità del selettore
- `chat/AssistantControls.kt:28`: in versione compatta il comando del modello è alto 46 dp (`FluidMetrics.GlassButtonLens`),
  sotto i 48 dp. È la misura dei tasti di vetro dell'engine. Lo segnalo perché è un comando nuovo e molto usato.
- `chat/ExactModelPicker.kt:321,338`: la riga ha già lo stato `selected` e in più un'icona con descrizione «Selezionato».
  TalkBack lo dice due volte.
- `chat/ComposerMenus.kt:222`: nel menu rapido la riga scelta ha solo l'icona «Attivo», senza stato `selected` né ruolo di scelta.
  TalkBack legge «Attivo, pulsante», e non è chiaro che si tratta del modello in uso.
- Loghi e glifi (`BrandMark`, `OptionMark`) sono decorativi (`contentDescription = null`, nessuna semantica) e il nome è sempre
  scritto accanto: corretto, nessuna lettura doppia.
- Contrasto: i testi usano `onSurface` e `onSurfaceVariant` su `FluidListGroup(glass = true)` sopra il nuovo
  `FluidAmbient(FluidHeroTone.Primary)`. Leggendo il codice non posso misurare il 4,5:1: va controllato su catture in chiaro e
  scuro. I riquadri colorati dei glifi (per esempio Chiavi `#FFAE29` con glifo bianco, circa 1,9:1) sono decorativi e hanno
  l'etichetta scritta, quindi non violano la regola sui testi.

### 9. Nota · Permesso del microfono e degli altri
- File: `settings/PermissionsSettings.kt:61` (`asked` con `remember`, non `rememberSaveable`).
- Scenario: rifiuto il microfono e ruoto il telefono. La riga torna a «Consenti». Se il rifiuto è definitivo, il primo tocco non
  apre niente di visibile e solo il secondo porta alle impostazioni di Android. Impatto basso.
  Nessuna prova copre `RuntimePermissionRow`.

### 10. Nota · Le prove nuove non misurano tutto quello che dicono
- `ModelOverviewTest.oneTapFromOverviewOpensRealPicker` (`settings/ModelOverviewTest.kt:147-174`) verifica che il foglio si apra,
  ma non tocca un modello. Non verifica che `selection.choose(1L, …)` riceva l'id della chat aperta, che è il punto 1 del
  perimetro («il modello scelto finisce davvero nelle domande»).
- `previousReplyBelongsToShownBranch` (`:83-91`) non costruisce due rami: controlla chat diversa, assenza del run e solo router.
- Mancano prove per `quickModels` con «Solo gratuiti», per la licenza nella pagina Informazioni e per `RuntimePermissionRow`.

## Controllato senza rilievi
- `AskInput(strictToolExecution = true)`: l'intervallo non tocca nessuna chiamata all'orchestratore.
- Room v14, manifest, permessi e Gradle invariati (`git diff --stat` vuoto su `core-assistant`, `app`, `*.xml`, schemi, Gradle).
- «Solo modelli gratuiti»: nessuna strada nuova lo spegne o lo aggira. Il blocco resta in `FreeOnlyGuard` nel nucleo, che non è cambiato.
  Le descrizioni della dettatura (`settings/VoiceChoices.kt:40-42`) corrispondono a `SttPolicy.kt:15-22`.
- «Ultima risposta» usa il modello registrato nel run (`RunModel` diverso da ROUTER) o quello misurato. La stima del contesto
  non misurata viene scartata (`settings/ModelOverview.kt:51-60`).
- La ricerca apre la schermata giusta per «permessi microfono» (Voce), «vibrazione» (Voce) e «non disturbare» (Permessi).
  Indietro torna al livello precedente e il testo cercato resta (`rememberSaveable` nella voce della pila).
- Nessuna pagina che prima era raggiungibile è sparita. Predefiniti, Ordine dei servizi e Attività recente ora passano da Modelli,
  oppure dalla ricerca.
