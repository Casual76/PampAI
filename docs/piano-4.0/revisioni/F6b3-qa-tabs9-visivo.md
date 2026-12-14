# Verbale QA Visivo & Video Offline — PampAI `F12.pampai.6b3` («La domanda e lo scorrimento»)

- **Ruolo:** Revisore Visivo & Video Offline (Gemini 4 Neon `xhigh`)
- **Dispositivo catturato:** Galaxy Tab S9 (`R52X50DKRBW`, `SM-X710`, Android 17.0, `1600×2560`, densità effettiva `2,125` / `340 dpi`, tema chiaro, verticale)
- **Commit APK collaudati:** `84414783` (`app-debug-84414783.apk` + `app-prova-84414783.apk` R8, Room v15, engine anteprima R38 + C-6b3 `35bafadd`)
- **Materiale ispezionato (100 % offline):**
  - Tutte e **18** le catture PNG in `D:\pampai-build\f12-6b3\qa-tabs9\shots\` (`C0`…`C15`, inclusi `C6b` e `C6c`)
  - Entrambi i video in `D:\pampai-build\f12-6b3\qa-tabs9\video\` (`V1-scorrimento.mp4`, `24,5 MB`, `33,16 s`, `2.127` frame; `V2-rigenera.mp4`, `25,0 MB`, `28,53 s`, `2.254` frame) + relative telemetrie dei gesti (`*.gesture-telemetry.json`)
  - Snapshot accessibili `log\C1-snap.txt`, `log\C7-snap.txt` e registri `log\chatfollow-copione.txt` (`2.401` righe) e `log\logcat-tabs9.txt` (`229.074` righe)
- **Metodo analisi video:** copie leggere `< 3 MB` create con `ffmpeg` in `D:\pampai-build\f12-6b3\qa-tabs9\analisi-video\` (`V1-scorrimento-720p.mp4` `1,46 MB` @ 30 fps; `V2-rigenera-720p60.mp4` `2,89 MB` @ 60 fps), analizzate via OpenRouter `google/gemini-4-neon` (`analyze_video_neon.py --effort high`, output in `V1-neon.md` e `V2-neon.md`, senza mai leggere né stampare chiavi) **e** incrociate con ispezione diretta fotogramma-per-fotogramma a cadenza nativa (`~80–120 fps`, fogli `V1-sheet.png`, `V2-sheet.png`, `V1-swipe-sheet.png`, `V1-pill-sheet.png`, `V2-cut-sheet.png` e misure pixel).
- **Modalità:** 100 % offline (nessun dispositivo, emulatore, `adb`, Gradle, `git commit`/`push`, modifica di codice/test; `local.properties` e segreti mai letti).

---

## Verdetto finale: **`DIFETTI DA CORREGGERE`**

- **Bloccanti (crash / ANR / corruzione dati / SEC-35):** **0**
- **Difetti reali in perimetro `.6b3` da correggere:** **2**
  1. **`DC-V1` (Visivo · `.6b3` C2 / `revealTurn` su turni `index > 0`):** su **tutti i turni dopo il primo** (`C7`, `C8`, `C9`, `C10`, `C11`), la domanda ancorata in cima da `revealTurn` finisce a `y = 162 px` — **a `1 px` dal bordo inferiore della pillola `Qwen 3.8 27B` (`y = 161 px`) e dentro il velo di sfocatura progressiva della barra superiore (`FluidScrollEdgeDefaults.reach(Top)`)**, rendendo **visibilmente sfocati** (calo di nitidezza Laplaciana di **~7×–12×**) sia il contorno alto sia l'intero testo della domanda appena inviata (`ChatRoute.kt:651–655`).
  2. **`DC-V2` (Accessibilità / TalkBack · `.6b3` C5 / ex `N-4` confermato su dispositivo):** in `C7-snap.txt:15–17`, tutti e 3 i suggerimenti di seguito duplicano il testo nell'albero accessibile (`"Suggerimento: Fammi un esempio, Fammi un esempio"`, `"Suggerimento: E per domani?, E per domani?"`, `"Suggerimento: Spiegalo più semplice, Spiegalo più semplice"`) perché `FollowUpChip` (`AnswerChipRow.kt:126–128`) aggiunge `.semantics { contentDescription = ... }` su `FluidChip` senza ripulire il `Text` figlio.
- **Esito sul resto di `.6b3`:** compattazione e Markdown leggero (`T2`), codina `P-83` (salvo clippaggio nell'anteprima `FluidContextMenu` di `C5`), scorrimento + arresto istantaneo alla risalita (`0 px` cambiati tra `C6` e `C6b` in 3 s) + pillola `↓` + `P-67` (`T3` / `V1`), taglio netto + **Nota 16** senza salto da 440 px (`T4` / `V2`), regole/filtri/ordine dei suggerimenti (`T5`), pagina vuota + «Riprendi l'ultima chat» su Chat B non fissata (`T1`, `T6`), colonna di lettura `600 dp` (`T7`), build `prova` R8 (`T8`) e logcat (`0` crash/ANR/SEC-35) sono **tutti riusciti e molto solidi**.

---

## 1. Tabella sintetica `T0..T8`

| Passo | Scope | APK / PID | Catture / Video / Log | Esito | Sintesi oggettiva |
|---|---|---|---|---|---|
| **T0** | Preparazione · onboarding «Le chiavi» | `debug` `84414783` (PID `31106`, install `22:38:18`) | `C0-onboarding.png` | **PASS** | Avvio pulito, nessun errore. Bottoni in basso (`y = 1778..1812`) con **> 720 px** di margine sopra la barra gesti (`y = 2540..2547`): zero sovrapposizioni. *(Note estetiche preesistenti/R38 al § 5.)* |
| **T1** | Pagina vuota iniziale (C6) | `debug` (`31106`) | `C1-vuota.png`, `log\C1-snap.txt` | **PASS** | Perla grande, «Aria», «Serata tranquilla? Dimmi pure.», **3** suggerimenti interi («Svegliami alle 7», «Consigliami un film», «Che tempo fa domani?») senza «Riprendi», 0 titoli/ricordi; pillola `Qwen 3.8 27B` in alto a destra visibile e allineata con `<`. |
| **T2** | Domanda lunga compatta, Markdown leggero, codina P-83, menu (C11) | `debug` (`31106`) | `C2-lunga-compatta.png`, `C3-lunga-aperta.png`, `C4-lunga-richiusa.png`, `C5-menu-domanda.png` | **PASS** *(nota engine su `C5`)* | Domanda `turn-0` in cima nitida (`y = 213 px`), 3 righe + sfumatura + `Mostra tutto`, **Primo punto:** in grassetto, `codice in linea` in monospazio, `2*3*4` e `snake_case` intatti, codina P-83 visibile in `C2`/`C3`/`C4`, inizio risposta leggibile anche con tastiera aperta (`C2`); apre (`C3`, `Mostra meno`) e richiude identica (`C4`); menu pressione lunga (`C5`) nitido con `Copia` e `Modifica e rinvia` *(nota engine: l'anteprima sollevata ritaglia la punta della codina)*. |
| **T3** | Scorrimento, risalita, pillola `↓`, `P-67` (C2) | `debug` (`31106`) | `C6-risalita-pillola.png`, `C6b-ferma-dopo-3s.png`, `C6c-fine-risposta.png`, `V1-scorrimento.mp4`, `chatfollow-copione.txt` | **PASS** | Domanda `turn-0` in cima (`y = 213 px`), aggancio fluido al fondo; al trascinamento (`22:42:26.371`) `seguito spento` nello stesso ms senza alcun rimbalzo elastico; **`C6` vs `C6b` (3 s dopo): `0 px` cambiati (`max_diff = 0`) in tutta l'area lista+composer (`y = 160..2560`)**; pillola `↓` centrata sopra il campo senza coprirlo; tocco su `↓` (`22:42:34.051`) riaggancia fino a `distanza=0dp`; a fine risposta (`C6c`) ultima riga e chip `Impostazioni · chiavi` completamente sopra il campo (**P-67**). |
| **T4** | «Rigenera ▾» → «Di nuovo» · **Nota 16** | `debug` (`31106`) | `V2-rigenera.mp4`, `chatfollow-copione.txt` | **PASS** | Riga azioni completa (`Copia`, `Leggi`, `Rigenera ▾`, `Condividi`, `⋯`) e menu nitido. **Taglio netto (.6b1) PASS:** `0` fotogrammi con versione vecchia e nuova insieme (taglio esatto fra frame nativi `f_08` e `f_09`). **Nota 16 (.6b3) PASS:** `revealTurn` risale a molla (`179 ms` in log), dal taglio la domanda resta bloccata a `y = 213 px` (`±0 px` su tutti i 357 frame nativi di `t = 9,0..12,5 s`), zero salti bruschi di ~440 px; frecce `‹ 2/2 ›` presenti alla fine. |
| **T5** | Suggerimenti di seguito (C5, P-46) | `debug` (`31106`) | `C7`…`C11`, `log\C7-snap.txt`, `chatfollow-copione.txt` | **DIFETTI DA CORREGGERE (`DC-V1`, `DC-V2`)** | Logica C5 **PASS** su tutti i casi (`C7` fila `Apri Meteo` + 3 seguiti con freccina, `[[segue:Dentro il codice]]` conservato nel codice, 0 `[[segue:` in prosa, 0 scartati; `C8` lettera `a` nasconde i 3 seguiti e tiene `Apri Meteo`; tap «Fammi un esempio» invia `turno=3`; `C9` dopo `seguiti_lettura` solo `Apri Meteo` + ricevuta; `C10` dopo `errore` 0 seguiti; `C11` interruttore spento solo `Apri Meteo`). **Tuttavia** tutte le catture `C7..C11` espongono **`DC-V1`** (bolla domanda sfocata a `y = 162 px`, `1 px` sotto `Qwen 3.8 27B`), e `C7-snap.txt` espone **`DC-V2`** (doppia lettura TalkBack dei suggerimenti). |
| **T6** | Ordine e «Riprendi l'ultima chat» (C6) | `debug` (`31106`) | `C12-vuota-riprendi.png`, `C13-dopo-riprendi.png` | **PASS** | Con Chat A fissata, pagina vuota `C12` mostra 4 suggerimenti («Riprendi l'ultima chat» incluso) senza titoli né ricordi; il tocco apre **Chat B** (`C13`: `Controlla le app collegate`, `Prova errore`, `Test interruttore spento`), la più recente, e **non** Chat A fissata. |
| **T7** | Colonna di lettura `600 dp` (O3) | `debug` (`31106`) | `C14-colonna-600dp.png` | **PASS** | Colonna centrata larga `600 dp` (`1275 px` a densità `2,125`; testo `x = 164..1421`, **73–78 car./riga**); composer centrato allineato alla colonna (`x = 188..1406`, `576 dp` coi `12 dp` interni di `ChatRoute.kt:594–596`). |
| **T8** | Variante `prova` (R8), logcat e pulizia | `prova` R8 `84414783` (PID `9737`, install `22:49:30`) | `C15-prova-r8.png`, `log\logcat-tabs9.txt` | **PASS** *(pulizia post-logcat)* | Resa R8 identica a `debug`: nessuna stringa persa/offuscata, domanda lunga compatta `turn-0` nitida (`y = 213 px`) con codina P-83, ordine esatto testo → card «Un consiglio» → fila `Apri Meteo` + 3 seguiti. `logcat-tabs9.txt` (`229.074` righe, `22:38:18–22:50:01`): **0 `FATAL EXCEPTION`/`am_crash`**, **0 `ANR`**, **0 `SEC-35`** (zero testi chat e zero chiavi). *(Nota trasparente: lo snapshot `logcat-tabs9.txt` termina alle `22:50:01`, subito dopo `C15` alle `22:49:57`; quindi `copione spento` e `uninstall --user 0` di fine T8 restano attestati dal verbale dell'agente dispositivo, non verificabili offline nel logcat.)* |

---

## 2. Analisi puntuale delle 18 catture (`C0..C15`) e controllo snapshot/log

### `C0-onboarding.png` (`22:38:56` · T0)
- Schermata «Le chiavi» con tasto `<`, titolo/sottotitolo, card raggruppata coi 4 fornitori (**Groq** espanso con guida 1–4 + pillola `Apri console.groq.com`, **Gemini**, **OpenRouter**, **Mistral**), pulsante primario disabilitato «Serve una chiave verificata» e azione testuale «Lo faccio dopo, dalle impostazioni».
- **Controllo sovrapposizione barra gesti:** `Lo faccio dopo, dalle impostazioni` termina a `y = 1812 px`; l'indicatore gesti di sistema è a `y = 2540..2547 px` (**728 px liberi**, zero sovrapposizioni).
- **Rilievi minori (preesistenti / R38):** riga Mistral presente con placeholder `"Incolla la chiave ..."` (spazio prima dei puntini); pulsante disabilitato lilla (`rgb(206,157,234)`) con testo bianco a contrasto **`2,18:1`**; card a larghezza piena su tablet (nessun `contentMaxWidth`).

### `C1-vuota.png` (`22:39:23` · T1) + `log\C1-snap.txt`
- Barra superiore: tasto `<` (`Conversazioni`) a sinistra, centro libero, pillola `Qwen 3.8 27B ▾` a destra completamente visibile e allineata orizzontalmente (`y = 46..161` vs `y = 40..161`).
- Corpo centrato: Perla grande, **Aria**, «Serata tranquilla? Dimmi pure.», **3** suggerimenti in una fila (`Svegliami alle 7`, `Consigliami un film`, `Che tempo fa domani?`), nessun «Riprendi», zero titoli e zero ricordi.
- Composer centrato allineato alla colonna `600 dp` (`+`, `Chiedi ad Aria`, microfono), senza anello del contesto su pagina vuota.
- **Coerenza `C1-snap.txt`:** 35 nodi visibili, 100 % coerenti con l'immagine (`"Aria"`, `"Serata tranquilla? Dimmi pure."`, 3 `[button]` interi, `"Allega o scegli"`, `"Chiedi ad Aria"`, `"Parla"`, `"Torna all'inizio"`, `"Conversazioni"`, `"Modello: Qwen 3.8 27B"`).

### `C2-lunga-compatta.png` (`22:40:02` · T2)
- Domanda lunga (`turn-0`, `index == 0`) ancorata in cima a **`y = 213..449 px`** (`52 px` sotto la pillola `Qwen 3.8 27B`), **completamente nitida** (varianza Laplaciana testo **`5.152,6`**).
- Compatta esattamente in **3 righe** + sfumatura progressiva sulla 3ª riga + **`Mostra tutto`** in grassetto a sinistra; **`Primo punto:`** in grassetto, `codice in linea` in monospazio su riquadro leggero, `2*3*4` e `snake_case` completamente intatti; **codina P-83** sporgente ben visibile a `bottomEnd` (`crop-C2-tail.png`).
- Sotto la domanda si legge subito l'inizio della risposta in arrivo (`Scrivo la risposta ▾`, `Una risposta lunga di prova`, intro, elenco puntato col 5° punto in rivelazione morbida, inizio tabella `Prova / Cosa si guarda / Quanto`).
- **Tastiera aperta (`FluidKeyboard`):** il composer (`+`, `Intanto scrivi la prossima...`, anello contesto `○`, Stop `■`) sta ordinatamente sopra la tastiera, allineato alla colonna `600 dp`; la domanda in cima e l'inizio della risposta restano interamente visibili sopra il composer, senza sovrapposizioni.

### `C3-lunga-aperta.png` (`22:40:47` · T2)
- Tastiera chiusa; domanda espansa per intero (8 righe complete fino a «…il menu con Copia.») con **`Mostra meno`**, grassetto **`Primo punto:`**, `codice in linea`, `2*3*4`, `snake_case` e **codina P-83** intatti.
- Sotto: `Ci ho lavorato 21 s ▾`, risposta completa fino a tabella, blocco codice Kotlin e `Paragrafo 1`/`Paragrafo 2` dietro il composer.
- Pillola **`↓`** circolare a vetro centrata ordinatamente sopra il composer (`following = false` perché la vista è ferma in cima alla risposta lunga), zero sovrapposizioni col composer.

### `C4-lunga-richiusa.png` (`22:40:56` · T2)
- Domanda richiusa **identica** a `C2` (3 righe + sfumatura + `Mostra tutto` + codina P-83, `y = 213..449 px`). La risposta scorre su pulitamente recuperando lo spazio verticale; la pillola `↓` resta centrata sopra il campo.

### `C5-menu-domanda.png` (`22:41:01` · T2)
- Pressione lunga sulla domanda lunga compatta: scrim sfocato uniforme, anteprima sollevata della bolla compatta nitida, menu a vetro ben contrastato e allineato con **`Copia`** (icona copia a destra) e **`Modifica e rinvia`** (icona matita a destra).
- **Nota engine minore (`N-E3`):** nell'anteprima sollevata di `C5`, la punta sporgente della **codina P-83** (`1 dp × 4 dp` fuori dai confini della bolla in `FluidQuestion.kt:129`) viene ritagliata dalla cattura di `fluidContextMenuAnchor` (`crop-C5-tail.png` vs `crop-C2-tail.png`), lasciando il solo raccordo stretto da `6 dp`.

### `C6-risalita-pillola.png` (`22:42:28`) e `C6b-ferma-dopo-3s.png` (`22:42:32` · T3)
- Confronto pixel-per-pixel su tutta l'immagine (`1600×2560`):
  - **Zona lista + pillola + composer (`y = 160..2560`):** **`0` pixel cambiati (`max_diff = 0`)** nei ~3–4 secondi tra `C6` e `C6b`, mentre il copione `lento` continuava a scrivere i paragrafi sotto (`chatfollow-copione.txt` conferma `fermo seguito=spento distanza=fuori` dalle `22:42:26.551` alle `22:42:34.051`).
  - Gli unici `54 px` diversi nell'intera schermata sono le freccine di traffico Wi-Fi nella barra di stato di Android (`y = 38..48, x = 1476..1484`).
- Bolla domanda `turn-0` nitida a `y = 213..362 px` (varianza Laplaciana `3.039,7`), codina P-83 presente; pillola `↓` centrata sopra il campo (`Intanto scrivi la prossima...`, `○`, `■`) senza coprire alcun comando del composer.

### `C6c-fine-risposta.png` (`22:42:46` · T3)
- Dopo il tocco sulla pillola `↓` e la conclusione dello streaming: `Paragrafo 3`…`Paragrafo 10`, ultima riga **`Fine della risposta lunga di prova.`** e chip **`Impostazioni · chiavi`** posizionati **completamente sopra il composer** con ampio respiro bianco (**P-67** confermato). Pillola `↓` scomparsa (`following = true`).

### `C7-seguiti-fila.png` (`22:44:42` · T5) + `log\C7-snap.txt`
- **Logica e contenuti C5 — PASS:**
  - Blocco Kotlin conserva intatto `val nota = "[[segue:Dentro il codice]]"`.
  - Zero `[[segue:` in prosa (scartati sia `[[segue:Nel mezzo]]` sia il 4° suggerimento > 60 car.).
  - Fila unica `AnswerChipRow` nell'ordine corretto: **`Apri Meteo`** per primo (senza freccina), poi i **3 suggerimenti** con freccina `SubdirectoryArrowRight` (`↳ Fammi un esempio`, `↳ E per domani?`, `↳ Spiegalo più semplice`, andando a capo ordinatamente sulla seconda riga).
- **Difetto reale `.6b3` `DC-V1` (visivo):** essendo `turn-1` (`index = 1`, `domanda in cima turno=2` alle `22:44:35.537`), la bolla domanda `Dimmi che meteo fa e cosa posso fare` atterra a **`y = 162..262 px`** — a **`1 px`** dalla pillola `Qwen 3.8 27B` (`y = 161 px`) e **dentro la sfocatura progressiva della barra superiore** (`crop-C7-top.png`), con testo visibilmente sfocato (nitidezza Laplaciana **`456,1`** contro **`6.304,2`** del testo della risposta subito sotto).
- **Difetto reale `.6b3` `DC-V2` (TalkBack / `C7-snap.txt:15–17`, ex `N-4`):**
  ```
  @e28 [button] "Apri Meteo" [unchecked]
    @e31 [button] "Suggerimento: Fammi un esempio, Fammi un esempio" [unchecked]
    @e35 [button] "Suggerimento: E per domani?, E per domani?" [unchecked]
    @e39 [button] "Suggerimento: Spiegalo più semplice, Spiegalo più semplice" [unchecked]
  ```
  Ogni suggerimento di seguito ripete il testo **due volte** nel nodo accessibile (e l'engine `FluidChipCore` aggiunge `[unchecked]` a tutti e 4 i chip).
- **Nota engine minore (`N-E2`):** nel paragrafo `Un paragrafo con  a metà frase, che non conta come suggerimento.` resta un **doppio spazio** tra `con` e `a` dopo la rimozione di `[[segue:Nel mezzo]]` (`ChipParser.kt:816–823`).

### `C8-seguiti-nascosti.png` (`22:44:58` · T5)
- Lettera `a` digitata nel campo (capsula tinta lilla, pulsante invio viola `↑` attivo): i **3 suggerimenti di seguito spariscono immediatamente**, mentre il chip d'azione **`Apri Meteo` resta visibile** e fermo. Stessa bolla domanda sfocata a `y = 162 px` (`DC-V1`).

### `C9-dopo-lettura.png` (`22:45:55` · T5)
- Dopo il copione `seguiti_lettura` (strumento lettore esterno `app_collegate`): compare `Ci ho lavorato meno di un secondo ▾`, il testo della risposta, la card ricevuta (`Richiesta inviata` / `Risultato dell'operazione`), e sotto di essa **SOLO `Apri Meteo`**, con **0 suggerimenti di seguito**. Ordine § 5 (testo → ricevuta → chip) rispettato.
- Presente **`DC-V1`**: bolla `Controlla le app collegate` (`turno=4`, `index > 0`) a `y = 162..262 px`, `1 px` sotto `Qwen 3.8 27B`, nitidezza Laplaciana **`512,7`** (sfocata).

### `C10-dopo-errore.png` (`22:46:13` · T5)
- Dopo il copione `errore`: riga errore in rosso nitida e leggibile (`Groq ha risposto con un errore: riprova, o rigenera con un altro servizio.`), riga azioni errore (`↻ Riprova`, Condividi, `ⓘ Dettagli`), **0 suggerimenti di seguito**.
- Presente **`DC-V1`** in forma particolarmente evidente (`crop-C10-top.png`): bolla `Prova errore` (`turno=5`) a `y = 162..262 px`, direttamente a contatto visivo (`1 px`) con il bordo inferiore della pillola `Qwen 3.8 27B` e visibilmente sfocata (nitidezza Laplaciana **`410,8`**).

### `C11-interruttore-spento.png` (`22:47:48` · T5)
- Con «Suggerimenti dopo la risposta» spento nelle Impostazioni e copione `seguiti`: testo pulito (0 `[[segue:` in prosa, `[[segue:Dentro il codice]]` intatto nel blocco Kotlin), **SOLO `Apri Meteo`**, **0 suggerimenti di seguito**.
- Presente **`DC-V1`**: bolla `Test interruttore spento` (`turno=6`) a `y = 162..262 px`, sfocata (nitidezza Laplaciana **`462,5`**).

### `C12-vuota-riprendi.png` (`22:48:41` · T6)
- Pagina vuota dopo aver fissato dal cassetto Chat A: Perla grande, **Aria**, «Che si fa stasera?», **4 suggerimenti** su due righe centrate (`Svegliami alle 7`, `Consigliami un film`, `Che tempo fa domani?` + `Riprendi l'ultima chat`), **0 titoli**, **0 ricordi**, nessun troncamento.

### `C13-dopo-riprendi.png` (`22:48:45` · T6)
- Dopo il tocco su «Riprendi l'ultima chat»: apre **Chat B** (la più recente per `updatedAtMillis`: visibili `Controlla le app collegate`, `Prova errore`, `Test interruttore spento`), e **NON** Chat A fissata (che conteneva la domanda lunga di T2). La lista si apre regolarmente in fondo. *(La bolla `Controlla le app collegate` parzialmente dietro `Qwen 3.8 27B` qui è normale perché la chat è aperta ancorata in fondo, non tramite `revealTurn`.)*

### `C14-colonna-600dp.png` (`22:49:15` · T7)
- Risposta di `lungo` in verticale su Tab S9 (`1600 px` = `753 dp` a `340 dpi` / densità `2,125`):
  - Colonna di lettura O3 centrata: testo da `x = 164` a `x = 1421 px` (`1258 px`, dentro la colonna `600 dp = 1275 px` da `162,5` a `1437,5 px`), **73–78 caratteri per riga** (`Paragrafo 3 di riempimento: una frase inventata che parla di una giornata` = 73 car.).
  - Composer centrato da `x = 188` a `x = 1406 px` (`1219 px ≈ 576 dp`, coerente con `.fluidReadingWidth(600.dp).padding(horizontal = 12.dp)` di `ChatRoute.kt:594–596` e `F6b3-report.md:97`).

### `C15-prova-r8.png` (`22:49:57` · T8)
- Build `prova` (R8, PID `9737`): resa visiva **identica a `debug`**, nessuna stringa persa o offuscata.
- Domanda lunga compatta (`turn-0`, `y = 213..449 px`, nitida, codina P-83, **Primo punto:**, `codice in linea`, `2*3*4`, `snake_case`, `Mostra tutto`), risposta `seguiti` con blocco Kotlin integro, **card `Un consiglio`** (`✓ Scegli` / `× No, grazie`) posizionata **sopra** la fila chip (`Apri Meteo` + 3 suggerimenti con freccina), confermando l'ordine esatto § 5 (testo → card → fila chip) anche sotto R8.

### Controllo incrociato `log\chatfollow-copione.txt` (`2.401` righe)
Tutte le transizioni di stato `ChatFollow` risultano pienamente coerenti con la cronologia dei passi e con i video:
- `22:39:57.304` (T2): `domanda in cima turno=1` → `seguito acceso`, 655 eventi `crescita` fluidi fino a `distanza=0dp`.
- `22:42:15.862` (T3 / V1): `domanda in cima turno=1`; dopo l'arrivo al fondo (`22:42:24.298`, 124 `crescita` a `1 dp`), al gesto dito `22:42:26.371` scattano nello stesso millisecondo `scorre chi=dito` e **`seguito spento distanza=15dp`**, poi `fermo seguito=spento distanza=fuori` (`22:42:26.551`) fino al tocco pillola `22:42:34.051` (`seguito acceso`, `fermo seguito=acceso distanza=0dp` alle `22:42:34.812`, 167 `crescita` finali chiuse a `distanza=0dp`).
- `22:43:36.654` (T4 / V2): `domanda in cima turno=1`, transizione `scorre chi=senza dito` → `fermo` in **179 ms** (`22:43:36.684..863`), poi 802 `crescita` a `distanza=0..1dp` fino alla fine.
- `22:44:35.537` (`turno=2`, `C7`), `22:45:26.242` (`turno=3`, tap «Fammi un esempio»), `22:45:48.885` (`turno=4`, `C9`), `22:46:08.216` (`turno=5`, `C10`), `22:47:41.780` (`turno=6`, `C11`), `22:49:05.806` (`turno=7`, `C14`): ogni invio e ogni suggerimento toccato hanno invocato `revealTurn` col numero di turno atteso e senza mai loggare testo dei messaggi.

---

## 3. Analisi video: `V1-scorrimento.mp4` (T3) e `V2-rigenera.mp4` (T4 · Nota 16)

### 3.1 `V1-scorrimento.mp4` (T3 — `33,16 s`, `2.127` frame nativi, telemetria `cb73a56a`)
- **Artefatti generati:** clip `V1-scorrimento-720p.mp4` (`1,46 MB`), analisi Neon `V1-neon.md`, fogli nativi `V1-sheet.png`, `V1-swipe-sheet.png` (`s_10..s_29` a cadenza nativa), `V1-pill-sheet.png`.
- **Verifica dei 3 criteri richiesti:**
  1. **Invio → crescita → aggancio (`00:02`–`00:11`):** **PASS.** Tocco Invio a `t = 2,51 s`: la domanda (`turn-0`) sale in cima a `y = 213 px` senza sovrapporsi né sfocarsi sotto la barra superiore. Dal `t = 3 s` al `t = 9 s` la risposta cresce sotto (titolo, elenco, tabella, blocco codice, `Paragrafo 1`) mantenendo la domanda **immobile al pixel**. Al raggiungimento del fondo (`t ≈ 9,5–10 s`, `Paragrafo 2`), lo scorrimento aggancia e segue fluidamente senza scatti.
  2. **Risalita col dito + arresto immediato + pillola `↓` + attesa fermo (`00:12,47`–`00:19,96`):** **PASS.** Swipe verso il basso di `200 px` in `100 ms` a `t = 12,47 s` (frame nativi `s_12..s_22` in `V1-swipe-sheet.png`): **arresto immediato** senza alcun rimbalzo elastico verso il basso (`ChatFollow`: `seguito spento` nello stesso ms). Al termine del gesto (`s_23..s_26`), la pillola circolare `↓` entra fluidamente con fade+scale centrata sopra il composer senza coprirlo *(ciò chiarisce il dubbio del campionamento 1 fps di `V1-neon.md` sul frame `00:12`: non c'è alcun ritardo anomalo, il frame `00:12` cadeva durante il gesto prima della fine dello swipe)*. Per tutti i ~7,5 secondi successivi (`00:13–00:19`, confermati al pixel da `C6` vs `C6b`: `0 px` cambiati) la lista resta completamente immobile mentre `Paragrafo 4..9` crescono sotto.
  3. **Tocco pillola `↓` → fine risposta P-67 (`00:19,96`–`00:32`):** **PASS.** Tocco a `t = 19,96 s` (`V1-pill-sheet.png`): la pillola `↓` svanisce subito, la lista scorre fluidamente al fondo (`Paragrafo 9`) e riprende l'inseguimento fino a `t = 23 s`. A fine risposta (`00:23–00:32`) sia `Fine della risposta lunga di prova.` sia il chip `Impostazioni · chiavi` restano **completamente sopra il composer** (**P-67**), senza glitch, flicker né sovrapposizioni sui comandi.

### 3.2 `V2-rigenera.mp4` (T4 · Nota 16 — `28,53 s`, `2.254` frame nativi ~80–120 fps, telemetria `94362bb8`)
- **Artefatti generati:** clip `V2-rigenera-720p60.mp4` (`2,89 MB`), analisi Neon `V2-neon.md`, foglio nativo completo `V2-sheet.png`, sequenza nativa del taglio `V2-cut-sheet.png` (`f_01..f_20`, 20 frame consecutivi a ~100 fps attorno a `t = 4,2..5,4 s`), frame `v2-start.png` e `v2-end.png`, misura su 357 frame nativi `t = 9,0..12,5 s`.
- **Verifica dei 4 criteri richiesti:**
  1. **Riga azioni e menu «Rigenera ▾» → «Di nuovo» (`00:00`–`00:04`):** **PASS.** Nel frame nativo `v2-start.png` la riga azioni aperta mostra tutte e 5 le icone nitide (`Copia`, `Leggi`, `Rigenera ↻⌄`, `Condividi`, `⋯`; il report 1 fps a 720p non aveva risolto i minuscoli `⌄` e `⋯`). Al tocco a `t = 2,96 s`, il menu a vetro si apre pulito (`Di nuovo ↻`, `Più breve`, `Più dettagliata`, `Più semplice`, `Più formale`) con buon contrasto e blur omogeneo. *(Nota minore engine `N-E4`: durante il morphing di chiusura in `f_04..f_10` di `V2-cut-sheet.png`, ~60 ms, le etichette del menu sfumano prima che il rettangolo di vetro finisca di richiudersi nel cerchio `↻`.)*
  2. **Taglio netto (.6b1) (`f_08` → `f_09`):** **PASS.** In `V2-cut-sheet.png`, fino a `f_08` è presente esclusivamente la vecchia risposta (sotto scrim), e da `f_09` la vecchia risposta è **completamente rimossa** lasciando solo la bolla domanda + `Annodo i fili... ▾`. **Mai** versione vecchia e nuova nello stesso fotogramma.
  3. **Nota 16 (.6b3) — Assenza del salto brusco di ~440 px (`f_04..f_20` e `00:05–00:12,5`):** **PASS.**
     - Dopo il tocco su `Di nuovo` (`t ≈ 4,2–5,0 s`), `revealTurn` avvia una **risalita fluida a molla** (`f_04 → f_08`, ~45 ms visibili dietro lo scrim che si dissolve; `179 ms` complessivi in `ChatFollow`), portando dolcemente la vista verso l'alto; al taglio netto (`f_09`) la domanda è già ancorata in cima a **`y = 213 px`** e resta inchiodata esattamente a `y = 213 px` per tutto lo svanire dello scrim (`f_09..f_20`) e per l'intero streaming iniziale. **Nessun salto brusco di ~440 px.**
     - **Smentita falso positivo 1 fps (`00:10 → 00:11`):** `V2-neon.md` aveva ipotizzato un salto verso l'alto del blocco codice a `00:10` con rimbalzo a `00:11`. L'ispezione diretta su tutti i **357 fotogrammi nativi** di `V2-rigenera.mp4` nell'intervallo `t = 9,0..12,5 s` (e sui frame `v2_comp_01..03.png` della clip `720p60`) dimostra che la coordinata verticale della bolla domanda è **rigorosamente costante su 357/357 fotogrammi** (`0` salti, `0` rimbalzi).
  4. **Frecce versione `‹ 2/2 ›`, barra superiore e composer (`00:25`–`00:28`, `v2-end.png`):** **PASS con nota minore preesistente.** A fine rigenerazione compare `‹ 2/2 ›` sopra il chip `Impostazioni · chiavi` (entrambi sopra il composer, P-67), senza artefatti su barra o composer. Contrasto `‹` e `2/2` = **`6,34:1`** (buono); `›` disabilitato = `1,84:1`; `‹` rientra di `42 px` (~20 dp) dal margine sinistro del testo (`x = 207 px` vs `165 px`, nota minore preesistente al § 5).

---

## 4. Dettaglio dei difetti da correggere in `.6b3`

### `DC-V1` (Visivo · `.6b3` C2) — Bolla domanda ancorata da `revealTurn` sfocata e appiccicata (`1 px`) alla barra superiore su ogni turno dopo il primo (`C7`, `C8`, `C9`, `C10`, `C11`)
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt:651–655` (in interazione con `engine-ui/.../FluidScreen.kt:900–919, 1686, 2871–2879`).
- **Osservazione e misure:**
  - `FluidScreen` imposta `contentPadding.top = topBarHeight()` (`162 px`, pari al bordo inferiore della pillola `Qwen 3.8 27B` a `y = 161 px`), ma dipinge il velo di sfocatura progressiva del bordo superiore per ulteriori `FluidScrollEdgeDefaults.reach(Top)` sotto i controlli (fino a ~`y = 213 px`).
  - Su **`index == 0`** senza riga provenienza (`C2`, `C6`, `C15`, `V1`, `V2`), `ChatRoute.kt:654` inserisce `Spacer(Modifier.height(24.dp))` (`51 px`) **dentro** `fluidChatTurn`: la bolla domanda si posa a **`y = 213 px`**, ben staccata e **nitida** (varianza Laplaciana `3.039,7`–`5.152,6`).
  - Su **tutti i turni `index > 0`** (`C7`, `C8`, `C9`, `C10`, `C11`) — e per costruzione anche su `index == 0` quando `origin != null` (chat temporanea o «Nuova chat da qui») — non c'è alcuno `Spacer` superiore dentro `fluidChatTurn`. All'ancoraggio di `revealTurn`, la bolla domanda atterra a **`y = 162 px`**: **`1 px` sotto `Qwen 3.8 27B` (`y = 161 px`)** e **dentro la sfocatura progressiva superiore**, degradando visibilmente la nitidezza del testo appena inviato (Laplaciana `410,8`–`512,7` contro `6.304,2` del testo risposta subito sotto — **~7×–12× più sfocato**, visibile a occhio nudo in `C7`, `C9`, `C10`, `C11` e al 100 % in `crop-C7-top.png` / `crop-C10-top.png`).
- **Direzione fix:** dare a ogni `fluidChatTurn` il respiro superiore necessario a superare la coda del velo superiore di `FluidScreen` (es. spostando `24.dp` o `18–24.dp` all'inizio di ogni turno `fluidChatTurn` e riducendo proporzionalmente `itemSpacing` tra turni per mantenere invariati i `26.dp` visivi fra turni consecutivi), e verificare in `ChatScrollPageTest` che anche il **secondo turno** ancorato stia sotto `topOverlayInset()` / sotto `topBarHeight() + 24.dp`.

### `DC-V2` (Accessibilità / TalkBack · `.6b3` C5) — Doppia lettura dei suggerimenti di seguito nell'albero accessibile (`C7-snap.txt:15–17`, ex `N-4`)
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerChipRow.kt:122–139` (`FollowUpChip`).
- **Osservazione:** in `log\C7-snap.txt:15–17` sul Tab S9 reale i 3 suggerimenti risultano:
  - `"Suggerimento: Fammi un esempio, Fammi un esempio"`
  - `"Suggerimento: E per domani?, E per domani?"`
  - `"Suggerimento: Spiegalo più semplice, Spiegalo più semplice"`
- **Causa:** `.semantics { contentDescription = followUpSpoken(text) }` su `FluidChip` si **unisce** (merge) al `Text(label = text)` interno invece di sostituirlo.
- **Direzione fix:** sostituire il testo semantico del chip di seguito (es. `clearAndSetSemantics` mantenendo `role = Role.Button`, `contentDescription = followUpSpoken(text)` e `onClick`, oppure azzerando la semantica del solo testo visivo se supportato) ed estendere `FollowUpsUiTest.talkBackDescriptionRoleAndRtlArrow` per verificare che `SemanticsProperties.Text` non coesista col `ContentDescription` (nessuna doppia lettura).

---

## Difetti visivi in tutta l'app

*(Sezione obbligatoria per `docs/piano-4.0/brief-comune.md:66`, comprensiva di ogni difetto o imperfezione osservata in qualunque schermata, distinguendo perimetro `.6b3`, interazioni engine e preesistenti / R38.)*

### A. In perimetro `F12.pampai.6b3` (da correggere)
1. **`DC-V1` — Bolla domanda ancorata sfocata e a `1 px` da `Qwen 3.8 27B` sui turni `index > 0` (`C7`, `C8`, `C9`, `C10`, `C11`):** `ChatRoute.kt:654` mette `Spacer(24.dp)` solo sul primo turno senza provenienza; tutti i turni successivi ancorati da `revealTurn` finiscono a `y = 162 px` dentro il velo di sfocatura progressiva superiore di `FluidScreen` (`1 px` sotto la pillola modello), rendendo sfocati contorno e testo della domanda appena inviata.
2. **`DC-V2` — Doppia lettura accessibile dei chip suggerimento (`C7-snap.txt:15–17`):** `FollowUpChip` (`AnswerChipRow.kt:128`) produce `"Suggerimento: ‹testo›, ‹testo›"` nell'albero accessibile Android reale (conferma sul campo della nota `N-4`).

### B. Note minori / interazioni con l'engine `35bafadd` (non bloccanti `.6b3`)
3. **`N-E1` — Stato `[unchecked]` su chip d'azione e suggerimenti non selezionabili (`C7-snap.txt:14–17`):** `FluidChipCore` (`engine-ui/.../FluidControls.kt:1306`) imposta `selected = false` anche su chip d'azione/suggerimento (`Apri Meteo`, `Fammi un esempio`, …), esponendo `[unchecked]` («non selezionato» in TalkBack). Richiesta/nota per `engine-ui`.
4. **`N-E2` — Doppio spazio in prosa dopo rimozione di `[[segue:…]]` a metà frase (`C7`, `C8`, `C9`, `C11`, `C13`, `C15`):** `Un paragrafo con  a metà frase, che non conta come suggerimento.` presenta due spazi consecutivi tra `con` e `a` perché `ChipParser.kt:816–823` (`engine-ai`) sostituisce il marcatore con stringa vuota senza comprimere lo spazio doppio risultante.
5. **`N-E3` — Punta della codina P-83 ritagliata nell'anteprima sollevata della pressione lunga (`C5-menu-domanda.png`):** in normale visualizzazione (`C2`, `C3`, `C4`, `C6`, `C15`) la codina sporgente P-83 è netta (`crop-C2-tail.png`); durante la pressione lunga (`crop-C5-tail.png`) `fluidContextMenuAnchor` (`FluidQuestion.kt:228`) cattura i soli confini del composable ritagliando la punta `1 dp × 4 dp` dipinta fuori bordo da `bubbleTail` (`FluidQuestion.kt:129`).
6. **`N-E4` — Chiusura menu «Rigenera» (`V2-rigenera.mp4`, frame nativi `f_04..f_10` ~60 ms):** durante il morphing di chiusura del menu di vetro dopo il tocco su «Di nuovo», le etichette testuali spariscono leggermente prima del contenitore di vetro mentre questo si richiude verso il bottone `↻`.

### C. Preesistenti / R38 fuori perimetro `.6b3`
7. **Testo visibile e nitido dietro/sotto il composer flottante a lista risalita (`C3`, `C4`, `C6`, `C6b`, `V1` `00:12–00:19`):** quando c'è testo oltre il fondo viewport, le righe (`Paragrafo 1..4`) scorrono dietro le capsule traslucide del composer, restano nitide negli spazi fra `+` / campo / microfono e **riemergono sotto il bordo inferiore del composer** fino alla barra gesti di sistema (manca o è troppo tenue un velo/sfumatura inferiore `FluidScreen` sotto il composer flottante).
8. **Residuo visivo del testo in scorrimento dietro la barra superiore fino alla status bar (`C6c`, `C13`, `C14`, `V1`, `V2`):** scorrendo conversazioni lunghe (anche a riposo a fine risposta), le righe superiori transitano in sfumatura parziale direttamente dietro `<`, dietro `Qwen 3.8 27B` e fin sotto le icone/orologio della barra di stato di Android (`22:42 dom 13 dic`).
9. **Selettore versione `‹ 2/2 ›` rientrato rispetto al margine sinistro del testo (`V2` `v2-end.png`, preesistente `.6b1`/`.6b2`):** il glifo `‹` inizia a `x = 207 px` contro `x = 165 px` del testo `Fine della risposta lunga di prova.` (**`42 px` / ~20 dp** di rientro visivo, analogo speculare della vecchia Nota 17 sulla matita utente, dovuto al bersaglio `48 dp` di `FluidSmallAction`); la freccia `›` disabilitata ha contrasto molto basso (`1,84:1`, mentre `‹` e `2/2` sono leggibili a `6,34:1`).
10. **Onboarding «Le chiavi» (`C0-onboarding.png`, preesistente + R38 P-37):**
    - Riga **Mistral** (introdotta da R38 P-37): il segnaposto recita `"Incolla la chiave ..."` con uno spazio superfluo prima dei tre puntini (a differenza degli altri campi con prefisso `gsk_...`, `AIza...`, `sk-or-...`);
    - Pulsante primario disabilitato `"Serve una chiave verificata"`: testo bianco su fondo lilla chiaro `rgb(206,157,234)` con contrasto **`2,18:1`** (bassa leggibilità anche come stato disabilitato);
    - Card fornitori a larghezza piena (`~1500 px`) su tablet portrait senza colonna di lettura massima.
11. **Preesistente R38 P-55 (`DrawerHeaderRowBleed` in `AriaDrawer.kt`, non catturato in `C0..C15`):** il cassetto conversazioni non compare nelle 18 catture del Tab S9, ma resta noto il disallineamento di `12 dp` a sinistra su «Nuova chat» introdotto dall'anteprima R38 P-55 (`AriaDrawerTabletTest` × 2, documentato in `F6b3-report.md` § 15.4).

### D. Elementi verificati che **NON** sono difetti
- **Anello circolare grigio `○` nel composer (`C2..C15`, `V1`, `V2`):** è l'**anello del contesto** (`@e48 "Contesto: finestra del modello non nota"` in `C7-snap.txt:21`), previsto dai ritocchi di Alessio (§ 11.2); appare vuoto solo perché il provider finto dei copioni non espone una finestra di contesto reale, ed è correttamente assente sulla pagina vuota (`C1`, `C12`).
- **Tasto `<` in alto a sinistra (`C1..C15`):** icona intenzionale `FluidIcons.ArrowBackIosNew` per «Conversazioni» (`ChatRoute.kt:545`).
- **Apostrofi `Questo e'`, `al piu'`, `perche'` (`C2..C6c`, `C14`, `V1`, `V2`) e ricevuta `Richiesta inviata / Risultato dell'operazione` (`C9`, `C13`):** provengono direttamente dal testo mock di `ScriptedProvider` (`LONG_TEXT` e tool `app_collegate`).
