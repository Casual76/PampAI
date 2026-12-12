# P-65 · La voce dal vivo

Richiesta del 12/12/2026, scritta dal lato PampAI per il thread del Fluid Engine. Serve alla sottofase **.26** di PampAI
(scheda C13 di `esplorazione/03-piano-chat-moderna.md`). Non cambia codice.

> **In breve.** «Parla dal vivo» è una conversazione a voce continua con Aria, interrompibile parlando, nel «+» della
> chat e nel pop-up (.8a, DC-24). Per la v1 proponiamo **solo Gemini Live** (`gemini-4-live`, riserva `gemini-3.8-live`)
> con la chiave Gemini che PampAI ha già: circa 0,5 cent di dollaro al minuto in ascolto e 1,8 mentre Aria parla (12/12).
> OpenAI Realtime costa da tre a dieci volte di più e vorrebbe un servizio e una chiave nuovi. All'engine chiediamo in
> `engine-ai` sessione, WebSocket, audio con la cancellazione dell'eco, interruzione, strumenti, consumi e un servizio
> finto; in `engine-ai-ui` la Perla e il fascio di P-78 guidati dal livello della voce. A PampAI restano il servizio in
> primo piano, i permessi, il costo prima di cominciare, le regole degli strumenti, la trascrizione nella chat e i consumi.
> **Decisione di Alessio del 12/12 sera (DC-26, § 7.4):** Gemini Live ha un livello gratuito, quindi la voce dal vivo si
> apre **anche con «Solo modelli gratuiti» acceso**, solo con Gemini e con un avviso chiaro sulla privacy.

- **Vincoli:**
  - **DC-17, cambiata dal DC-26 (12/12 sera):** la voce dal vivo si apre anche coi gratuiti, ma solo con Gemini Live e
    con l'avviso sulla privacy (§ 7.4). Coi gratuiti restano vietate le mani libere a turni (la catena del § 2.2).
  - **DC-24 (12/12):** la voce dal vivo arriva subito dopo il pop-up nuovo e sta nel «+» della chat e nel pop-up.
  - **Strumenti:** dal vivo valgono le regole della chat: le conferme, le impostazioni e il telefono bloccato.
  - **Costo:** si dice prima di cominciare, e i consumi lo contano.
- **Codice di riferimento:** la copia `D:\t3-worktrees\pampai\aria-minimale` (`dc85e8b`), con l'engine `4.0.0-dev`.
- **Abbreviazioni:**
  - `…/ai/` = `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/`;
  - `…/aiui/` = `engine/engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/`;
  - `C/` = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`.
- **Fatti dal web:** letti il **12/12/2026** sulle pagine ufficiali, elencate nel § 11. Nessuna pagina riporta la data
  dell'ultimo aggiornamento. Le fonti non ufficiali sono segnate, e quello che non ho potuto confermare è scritto **«da
  verificare»**.

---

## 1. Cosa vede Alessio

**Dove si apre.**
- Nella chat, dal **«+»**, alla voce **«Parla dal vivo»**, accanto a Grafico, Pagina e Immagine.
- Nel **pop-up di Aria** (.8a), con un tasto «Parla dal vivo» vicino al microfono della dettatura.

**Quando il tasto è spento, e cosa dice.** Il tasto si vede sempre, ma è spento e dice perché in due casi
(«Solo modelli gratuiti» acceso **non** lo spegne: DC-26, § 7.4):
- **Nessuna chiave Gemini verificata:** «Serve una chiave Gemini.»
- **Nessun modello dal vivo disponibile per quella chiave:** il motivo con le parole del servizio.

**La prima volta, un foglio.** Prima di cominciare compare un foglio solo:
- **il costo:** «Circa 2 centesimi al minuto quando parla Aria, mezzo centesimo quando ascolta. Una chiacchierata di
  10 minuti costa circa 10–15 centesimi, se la tua chiave Gemini ha la fatturazione attiva»;
- **dove va la voce:** «La tua voce va a Google mentre parli. Con la chiave gratuita Google può usarla per migliorare i
  suoi prodotti»;
- **il permesso del microfono**, se PampAI non lo ha;
- i tasti **«Comincia»** e **«Non ora»**.

Le volte dopo il costo resta in una riga sotto il tasto («circa 2 cent/min»), senza il foglio. Il foglio torna quando
cambia il prezzo o il modello.

**Durante la conversazione.**
- **La Perla:**
  - al centro della chat, o in grande nel pop-up;
  - **ascolta** con le colonne che salgono con la voce di Alessio;
  - **parla** col fascio di luce di P-78, che segue la voce di Aria;
  - **lavora** con tre gocce quando usa uno strumento.
- **I sottotitoli:** una riga con le ultime parole di Alessio e di Aria. Si spengono con un tocco.
- **Tre tasti:**
  - **Muto**, che chiude il microfono ma lascia aperta la sessione;
  - **Uscita audio**, cioè altoparlante, auricolare o cuffie;
  - **Termina**.
- **Il tempo e il costo** che passano: «3:12 · circa 6 cent».
- **Gli strumenti:** quando Aria li usa compare la loro card, come in chat. Se un'azione chiede un tocco, Aria lo dice e
  aspetta (§ 6).
- **Interrompere:** Alessio parla sopra Aria e lei si zittisce subito (§ 5). Un tocco sulla Perla fa lo stesso.
- **Schermo spento e altre app:** la conversazione continua, con una notifica fissa «Aria ti ascolta» che ha Muto e
  Termina (§ 8).

**Alla fine** la chat si riempie dei turni della conversazione, scritti. Ogni turno ha il segno «dal vivo» e una riga
in testa: «Conversazione dal vivo · 7 min · circa 12 cent». I consumi la contano. Dal pop-up la conversazione finisce in
una chat nuova, come le domande del pop-up di oggi.

---

## 2. Servizi e modelli

### 2.1 La tabella

Prezzi in dollari, dal livello a pagamento. «/1M» = per milione di token. Le fonti sono nel § 11.

| Modello | Trasporto | Audio in entrata | Audio in uscita | Strumenti | Durata della sessione | Prezzo dell'audio | Livello gratuito | Fonte |
|---|---|---|---|---|---|---|---|---|
| **Gemini `gemini-4-live`** (Live API «in preview», dice la sua pagina di riferimento) | WebSocket `BidiGenerateContent` `v1beta`, con la chiave nell'intestazione `x-goog-api-key`; token effimeri in preview | PCM 16 bit little-endian, **16 kHz** nativi (`audio/pcm;rate=16000`); le altre frequenze le ricampiona il server | PCM 16 bit, **sempre 24 kHz** | sì, sincroni e asincroni (`NON_BLOCKING`, con `scheduling` `INTERRUPT`/`WHEN_IDLE`/`SILENT`) col ragionamento al minimo; da LOW in su solo asincroni; Google Search su tutti | solo audio **15 min** senza compressione; **connessione circa 10 min**, poi `goAway` e ripresa; maniglia di ripresa valida **2 h**; con la **compressione** a finestra scorrevole la sessione non ha fine; contesto 128K | in entrata **3,00 /1M = 0,005 $/min**, in uscita **12,00 /1M = 0,018 $/min**; testo 0,75 in entrata, 4,50 in uscita | **sì**, «Free of charge», coi limiti di frequenza (da verificare quanti). I dati del livello gratuito **migliorano i prodotti Google** | aistudio.google.com: `docs/models`, `docs/pricing`, `docs/live-api/*`, `api-reference/live` |
| **Gemini `gemini-3.8-live`** («Stable», la generazione prima) | come sopra | come sopra | come sopra | sì, sincroni e asincroni | come sopra | gli stessi prezzi (riga letta solo in sintesi: **da verificare**) | sì | come sopra |
| Gemini `gemini-3.8-live-extended-thinking` | come sopra | come sopra | come sopra | **solo asincroni** | come sopra | da verificare | sì | come sopra |
| Gemini `gemini-3.1-flash-live-preview`, `gemini-2.5-flash-native-audio-preview-12-2025` | come sopra | come sopra | come sopra | 3.1: solo sincroni; 2.5: tutti e due | come sopra | gli stessi 3,00/12,00 (in sintesi) | sì | come sopra. **Vecchi:** non li usiamo. Una fonte non ufficiale dà la 2.5 spenta dal 17/11/2026 (da verificare) |
| **OpenAI `gpt-realtime-2.1`** | WebRTC (`POST /v1/realtime/calls`), WebSocket `wss://api.openai.com/v1/realtime?model=…`, SIP; segreti effimeri `ek_…` da 10 s a 2 h (di serie 10 min) | PCM 16 bit **24 kHz** mono (solo 24 kHz); G.711 μ-law e A-law | uguale | sì (`function_call`, `function_call_output`, `tool_choice`, MCP) | **60 min** al massimo | in entrata **32,00 /1M**, in uscita **64,00 /1M**; testo 4,00 in entrata, 24,00 in uscita. Al minuto: non dichiarato | non trovato | developers.openai.com: `guides/realtime*`, `docs/pricing`, `reference/…/client_secrets` |
| **OpenAI `gpt-realtime-2.1-mini`** | come sopra | come sopra | come sopra | sì | 60 min | in entrata **10,00 /1M**, in uscita **20,00 /1M**; testo 0,60 in entrata, 2,40 in uscita | non trovato | come sopra |
| OpenAI `gpt-live-1.1` («full-duplex», prodotto nuovo, separato da Realtime) | `wss://api.openai.com/v1/live/sessions` | 16 kHz PCM fra le scelte | da verificare | da verificare | da verificare | **0,05 $/min attivo**, 0,02 $/min in attesa | non trovato | `docs/models`, `docs/pricing` (non approfondito) |
| OpenRouter «Realtime API» (**alpha pubblica**) | WebSocket proprio, schema «che può cambiare senza preavviso» | da verificare | da verificare | da verificare | da verificare | `x-ai/grok-voice`: 0,08 $/min (pagina in portoghese) | no | openrouter.ai, pagina di `x-ai/grok-voice` e blog degli audio. **Da verificare** |
| Groq | **niente dal vivo**: solo trascrizione e voce sintetica a richiesta | — | — | — | — | Whisper v3 Turbo 0,04 $/ora (minimo 10 s a richiesta); Orpheus 22 $ per milione di caratteri, «preview», 200 caratteri a richiesta | il tetto del giorno della chiave | groq.com/pricing, console.groq.com (cifre da aggregatori: **da verificare**) |

**Cosa vuol dire in pratica.** Una conversazione di 10 minuti in cui Aria parla 4 minuti costa:
- **con `gemini-4-live`**, circa **0,05 + 0,07 = 0,12 $**. In più c'è il contesto rimandato a ogni turno (da verificare,
  § 7.2).
- **con `gpt-realtime-2.1`**, circa **0,5–0,7 $**. È una stima: OpenAI non pubblica il prezzo al minuto, e l'ho calcolata
  dai token per secondo dichiarati da fonti non ufficiali (da verificare).
- **col mini**, circa un terzo di `gpt-realtime-2.1`.

### 2.2 Le vie senza voce dal vivo: la catena

Se un servizio non ha la voce dal vivo, si può montare una catena: si ascolta in locale, si trascrive (Groq Whisper),
risponde il modello di testo e una voce sintetica legge la risposta (Orpheus o la voce di Gemini, `C/voice/CloudTts.kt`).
È quello che PampAI fa già a turni.

**La latenza.** Prima che Aria cominci a parlare passano, a stima e da misurare:
- **0,5–0,8 s** di silenzio per capire che Alessio ha finito;
- **0,3–1 s** di trascrizione;
- **0,3–1 s** per la prima parola del modello;
- **0,3–1 s** per il primo audio della voce.

In totale fa **1,5–3,5 s**, contro mezzo secondo o un secondo di Gemini Live.

**L'interruzione** è più grezza: si ferma la voce, ma il modello non sa cosa Alessio ha sentito davvero. **La
cancellazione dell'eco** è a carico nostro, come dal vivo.

**La proposta:** la catena **non va nella v1**. Al massimo diventa una **seconda fase, coi modelli a pagamento**, per chi
non ha una chiave Gemini e ha soltanto OpenRouter, ma con una «modalità a turni veloce» dichiarata come tale. **Coi
gratuiti non si fa**, perché DC-17 lo vieta.

### 2.3 La proposta per la v1

**Solo Gemini Live.** `gemini-4-live` è il modello di serie, `gemini-3.8-live` quello di riserva. **Gli id arrivano dalla
configurazione remota** dell'engine, non sono scritti nel codice. I motivi:

1. **La chiave c'è già:** `ProviderId` ha `GROQ`, `GEMINI` e `OPENROUTER` (`…/ai/provider/ProviderId.kt`), e niente
   OpenAI. Aggiungere OpenAI vorrebbe dire un `ProviderId` nuovo, la verifica della chiave, le impostazioni, il catalogo
   e un consenso in più. È un lavoro grande, e solo per la voce.
2. **Costa dieci volte meno** di `gpt-realtime-2.1` e circa tre volte meno del mini.
3. **Fa tutto quello che chiede la .26:** l'interruzione sul server, gli strumenti sincroni e asincroni, la trascrizione
   di Alessio e di Aria, la ripresa, la compressione del contesto, Google Search.
4. **Il rischio:** la pagina di riferimento dice che la Live API è «in preview», e il modello 4 non ha la targhetta
   «Stable». Per questo la riserva è la 3.8, che ce l'ha, e gli id restano remoti.

**L'engine però disegni un'interfaccia `LiveVoiceProvider`** (§ 3) che non sappia di Gemini. Così OpenAI Realtime, o
`gpt-live`, può entrare dopo senza toccare PampAI, se un giorno Alessio vuole una chiave OpenAI.

**Il token effimero non serve:** la chiave è già sul telefono, e il token effimero serve alle app che la chiave non ce
l'hanno. PampAI apre il WebSocket direttamente con la chiave nell'intestazione. **Da verificare** che OkHttp passi
l'intestazione al passaggio a WebSocket con quell'endpoint, come fanno gli esempi REST.

---

## 3. Cosa fa l'engine e cosa PampAI

### 3.1 Il confine

| Pezzo | Chi | Perché |
|---|---|---|
| Sessione, WebSocket, setup, ripresa, `goAway`, compressione, riconnessione | **engine** (`engine-ai`) | è il dialetto del servizio, come gli altri provider |
| Audio: microfono, cancellazione dell'eco, ricampionamento, riproduzione, svuotamento all'interruzione, livelli 0–1 | **engine** (`engine-ai`, sull'esempio di `…/ai/speech/AndroidPcmSource.kt`) | serve a ogni app che un giorno parli dal vivo; va provato una volta |
| Interruzione: `interrupted`, taglio della trascrizione a quello che si è sentito | **engine** | dipende dal servizio e dall'audio riprodotto |
| Strumenti: dagli `AiTool` alle dichiarazioni, `toolCall` e `toolResponse` per id, `toolCallCancellation` | **engine** | come l'orchestratore oggi |
| Conteggio dei consumi: i token per tipo dal servizio, oppure la stima dai secondi | **engine** | solo lui vede i messaggi del servizio |
| Il listino dei prezzi dal vivo, con la data e la fonte, aggiornabile da remoto | **engine** (proposta, § 7.1) | lo usano il costo prima di cominciare e il conto |
| La Perla dal vivo, il fascio di P-78, il pannello con Muto, Uscita e Termina, i sottotitoli | **engine** (`engine-ai-ui`) | come la Perla di oggi (`…/aiui/aria/FluidAriaMark.kt`) |
| Il **servizio finto** e le sue prove | **engine** (`testFixtures`) | come chiede P-01 per l'ospite |
| Il servizio in primo piano (microphone e mediaPlayback), la notifica, il ciclo di vita | **PampAI** | è dell'app; il manifest è suo |
| Il permesso del microfono, il consenso, il foglio del costo, DC-17 | **PampAI** | le regole sono di PampAI (`C/runtime/FreeOnly.kt`) |
| Quali strumenti, con quali regole: conferme, impostazioni dalla chat, telefono bloccato | **PampAI** | è il catalogo di `AssistantEngine` |
| La trascrizione salvata nella chat, memoria e personalità dopo la sessione | **PampAI** | Room e le regole DC-9/10 |
| I consumi, il tetto del giorno, la prenotazione nel registro | **PampAI** (`C/durable/BudgetLedger.kt`) | il registro è suo |

### 3.2 L'API proposta (pseudo-Kotlin)

Il pacchetto proposto è `dev.antigravity.fluidengine.ai.live`. I nomi sono proposte: l'engine li cambi pure, se tiene
il confine.

```kotlin
// ── engine-ai ────────────────────────────────────────────────────────────────

/** Un servizio che sa parlare dal vivo. La v1 ne ha uno: Gemini. */
interface LiveVoiceProvider {
  val provider: ProviderId
  /** I modelli dal vivo per questa chiave, coi prezzi del listino (null = prezzo sconosciuto: niente sessione, § 7.1). */
  suspend fun models(): List<LiveModelInfo>
  /** Apre la sessione. Non parte se manca il permesso del microfono o se l'audio non si apre: errore con il motivo. */
  suspend fun open(config: LiveSessionConfig, audio: LiveAudioIo, tools: LiveToolHandler): LiveSession
}

/** Costruito da ProviderFactory come gli altri, con la chiave dell'utente. Null se il provider non ha la voce dal vivo. */
fun ProviderFactory.live(provider: ProviderId): LiveVoiceProvider?

data class LiveModelInfo(
  val id: String,                 // "gemini-4-live", dalla configurazione remota
  val label: String,
  val stable: Boolean,
  val tariff: LiveTariff?,
  val asyncTools: Boolean,        // NON_BLOCKING possibile col ragionamento scelto
  val connectionMillis: Long?,    // circa 10 min per Gemini: la ripresa è automatica
)

/** Micro-unità intere, come TariffProof di PampAI: mai virgola mobile. */
data class LiveTariff(
  val currency: String,           // "USD"
  val audioInPerMinute: Long,     // 5_000 micro$ = 0,005 $
  val audioOutPerMinute: Long,    // 18_000 micro$
  val textInPerMillion: Long,
  val textOutPerMillion: Long,
  val verifiedOn: String,         // "2026-12-12"
  val source: String,             // l'indirizzo della pagina dei prezzi
)

data class LiveSessionConfig(
  val model: String,
  val systemInstruction: String,  // il prompt di Aria, con le regole del telefono bloccato quando serve
  val context: List<ChatMessage> = emptyList(), // la chat da cui parte (accorciata da PampAI)
  val language: String = "it-IT",
  val voice: String? = null,      // null = quella di serie del modello
  val tools: List<ToolSpec> = emptyList(),
  val asyncTools: Set<String> = emptySet(),     // i nomi che girano NON_BLOCKING (§ 6)
  val transcripts: Boolean = true,              // trascrizione di chi parla e di Aria
  val vad: LiveVad = LiveVad.Server(),
  val compression: Boolean = true,              // finestra scorrevole: niente tetto dei 15 minuti
  val maxDurationMillis: Long = 30 * 60_000L,   // il tetto di PampAI, non del servizio
  val warnBeforeEndMillis: Long = 60_000L,
)

sealed interface LiveVad {
  /** Il VAD del server: il barge-in è START_OF_ACTIVITY_INTERRUPTS. */
  data class Server(
    val startSensitivity: Sensitivity = Sensitivity.High,
    val endSensitivity: Sensitivity = Sensitivity.High,
    val silenceMillis: Int = 700,
    val prefixPaddingMillis: Int = 300,
  ) : LiveVad
  /** Il silenzio si decide sul telefono (activityStart/activityEnd). Per il «mezzo duplex» del § 4.4. */
  data object Client : LiveVad
}

interface LiveSession {
  val state: StateFlow<LiveState>
  val events: Flow<LiveEvent>
  /** 0–1, letto **solo nel ciclo dei fotogrammi**, come `level` di FluidAriaMark: nessuna ricomposizione. */
  val inputLevel: () -> Float      // la voce di chi parla, dai fotogrammi PCM del microfono
  val outputLevel: () -> Float     // la voce di Aria, dai fotogrammi PCM riprodotti: guida il fascio di P-78
  fun setMuted(muted: Boolean)     // chiude il microfono, la sessione resta (il servizio chiude dopo 120 s di silenzio: § 8)
  fun interrupt()                  // il tocco sulla Perla: lo stesso effetto della voce sopra Aria
  fun setRoute(route: LiveRoute)   // altoparlante, auricolare, cuffie con filo o Bluetooth
  suspend fun pause(reason: LivePause)  // una chiamata, la perdita del focus audio
  suspend fun resume()
  suspend fun close(reason: LiveEnd = LiveEnd.User): LiveSummary
}

sealed interface LiveState {
  data object Connecting : LiveState
  data object Listening : LiveState
  data object Thinking : LiveState                  // fra la fine della voce e il primo audio di Aria
  data object Speaking : LiveState
  data class UsingTools(val names: List<String>) : LiveState
  data class Reconnecting(val attempt: Int) : LiveState
  data class Paused(val reason: LivePause) : LiveState
  data class Ended(val reason: LiveEnd) : LiveState
}

sealed interface LiveEvent {
  data class Heard(val turnId: String, val text: String, val final: Boolean) : LiveEvent   // la trascrizione di chi parla
  data class Said(val turnId: String, val text: String, val final: Boolean) : LiveEvent    // quello che Aria ha detto
  /** Aria interrotta: heardText è solo quello che è uscito dall'altoparlante (§ 5). */
  data class Interrupted(val turnId: String, val heardText: String, val playedMillis: Long, val exact: Boolean) : LiveEvent
  data class ToolStarted(val callId: String, val name: String) : LiveEvent
  data class ToolCancelled(val callId: String, val alreadyRan: Boolean) : LiveEvent
  data class Usage(val delta: LiveUsage, val total: LiveUsage) : LiveEvent
  data class Warning(val kind: LiveWarning) : LiveEvent   // EndingSoon(ms), NoEchoCanceller, WeakNetwork, Resumed
  data class Failed(val error: AiError) : LiveEvent       // gli AiError di oggi, col 429 e il suo tipo (P-62)
}

data class LiveUsage(
  val audioInMillis: Long, val audioOutMillis: Long,
  val audioInTokens: Long?, val audioOutTokens: Long?,
  val textInTokens: Long?, val textOutTokens: Long?,
  val cost: Long?,                 // in micro-unità del listino; null se il listino manca
  val certainty: Certainty,        // REPORTED dal servizio, ESTIMATED dai secondi
)

data class LiveSummary(val durationMillis: Long, val usage: LiveUsage, val turns: List<LiveTurn>, val end: LiveEnd)
data class LiveTurn(val id: String, val who: Who, val text: String, val interrupted: Boolean, val startedAt: Long)

/** L'app esegue gli strumenti; l'engine fa il giro col servizio. */
fun interface LiveToolHandler {
  suspend fun run(call: LiveToolCall): LiveToolReply
}
data class LiveToolCall(val callId: String, val name: String, val args: JsonObject, val execution: ToolExecution)
sealed interface LiveToolReply {
  data class Done(val output: ToolOutput) : LiveToolReply
  /** Aspetta un tocco: l'engine risponde subito al modello «in attesa di conferma» e manda l'esito quando arriva (§ 6). */
  data class AwaitingTap(val prompt: ConfirmationText, val outcome: Deferred<ToolOutput>) : LiveToolReply
  data class Refused(val reasonForModel: String) : LiveToolReply      // per esempio il telefono bloccato
}

/** L'audio, separato perché si provi in JVM. Un'implementazione Android e una finta. */
interface LiveAudioIo {
  fun open(input: PcmSpec, output: PcmSpec, route: LiveRoute): LiveAudioReport
  val frames: Flow<PcmFrame>            // 20–40 ms ciascuno (da verificare la misura migliore per Gemini)
  fun play(pcm: ByteArray)              // accoda
  fun flush(): Long                     // svuota subito la coda; restituisce i ms davvero suonati del turno
  fun close()
}
data class LiveAudioReport(val echo: EchoCancel, val inputRate: Int, val route: LiveRoute)
enum class EchoCancel { Platform, Effect, None }   // la sorgente lo fa da sé; AcousticEchoCanceler acceso; niente

// ── engine-ai-ui ─────────────────────────────────────────────────────────────

/** Il pannello dal vivo: la Perla grande, i sottotitoli, Muto, Uscita, Termina, tempo e costo. Lo usano chat e pop-up. */
@Composable
fun FluidLiveVoice(
  state: LiveState,
  inputLevel: () -> Float,
  outputLevel: () -> Float,
  captions: FluidLiveCaptions?,      // null = sottotitoli spenti
  meter: String?,                    // «3:12 · circa 6 cent», lo scrive l'app
  muted: Boolean,
  route: LiveRoute, routes: List<LiveRoute>,
  onMute: (Boolean) -> Unit, onRoute: (LiveRoute) -> Unit, onInterrupt: () -> Unit, onEnd: () -> Unit,
  modifier: Modifier = Modifier,
  compact: Boolean = false,          // la misura per il pop-up
)

/** Da LiveState alla Perla: Listening col livello d'ingresso; Speaking = Answering col fascio di P-78 sul livello d'uscita. */
fun LiveState.ariaState(): FluidAriaState
```

**Il servizio finto** (in `testFixtures` di `engine-ai`):

```kotlin
class FakeLiveVoiceProvider(script: LiveScript) : LiveVoiceProvider
class FakeLiveAudioIo(input: List<PcmFrame>) : LiveAudioIo   // registra cosa suona e quando si svuota

liveScript {
  onUserSpeech { say("Ciao Alessio, dimmi", millis = 1_800) }
  interruptAfter(600)                          // un barge-in a metà frase
  toolCall("crea_promemoria", args = …)        // e guarda cosa risponde l'app
  goAway(timeLeft = 5_000); resumeWithHandle()
  dropConnection(); usage(audioIn = 60_000, audioOut = 20_000)
}
```

### 3.3 Cosa riusa l'engine

- **Gli strumenti:** `ToolSpec` e `AiTool` (`…/ai/tools/Tools.kt`), con `needsConfirmation`, `describe` e i tempi
  `timeoutMillis` e `awaitsConfirmation`. Dichiarazioni nel formato Gemini.
- **Le conferme:** `AiConfirmationGate` (`…/ai/orchestrator/AiConfirmationGate.kt`, di serie 60 s) per la finestra del
  tocco.
- **Gli errori:** `AiError` e `AiErrorMapper` per il 429, la chiave sbagliata e il modello ritirato.
- **Il microfono:** `AndroidPcmSource` come base. Oggi apre `VOICE_RECOGNITION` con `NoiseSuppressor`
  (`…/ai/speech/AndroidPcmSource.kt:45`, `:61`): dal vivo serve un'altra sorgente (§ 4).
- **La rete:** il client di `engine-net`, per il WebSocket.

---

## 4. Audio

### 4.1 I formati

**Dal microfono a Gemini:**
- PCM 16 bit mono little-endian a **16 kHz** (`audio/pcm;rate=16000`), in base64 dentro `realtimeInput.audio`;
- fotogrammi da 20–40 ms (la misura migliore è da verificare).

Se il telefono non apre 16 kHz con la sorgente `VOICE_COMMUNICATION`:
- si apre a 48 kHz e l'engine ricampiona a 16 kHz, con un filtro passa-basso prima di scartare i campioni;
- oppure si manda `rate=48000`, perché Gemini dice di ricampionare da sé. Costa tre volte la banda, quindi solo come
  ripiego.

**Da Gemini all'altoparlante:**
- PCM 16 bit mono a **24 kHz**, sempre;
- `AudioTrack` in streaming a 24 kHz, e il ricampionamento lo fa Android;
- una coda di 100–200 ms per non scattare. Il numero va tarato sul telefono.

**I livelli:**
- **il livello d'ingresso:** RMS di ogni fotogramma, in dBFS, portato su 0–1 con una curva morbida;
- **il livello d'uscita:** calcolato **sui campioni nel momento in cui vanno all'`AudioTrack`**, non quando arrivano.
  Così il fascio di P-78 segue quello che si sente.

Tutti e due a circa 50 Hz, letti nel ciclo dei fotogrammi, come chiede `FluidAriaMark`.

### 4.2 La cancellazione dell'eco (perché Aria non senta sé stessa)

**Il rischio.** È **il rischio più grande** della .26. Gemini non dice niente sull'eco: nelle pagine lette non c'è una
riga. Se il telefono rimanda nel microfono la voce di Aria, il VAD del server la prende per Alessio e Aria **si
interrompe da sola**, o si risponde.

**Cosa proponiamo.**
- **La sorgente:** `MediaRecorder.AudioSource.VOICE_COMMUNICATION`. La documentazione dice che è «tarata per la
  comunicazione a voce, come il VoIP» e che usa la cancellazione dell'eco e il controllo del guadagno «se disponibili».
- **La modalità:** `AudioManager.MODE_IN_COMMUNICATION` per tutta la sessione.
- **La riproduzione:** sullo stesso percorso, con `AudioAttributes.USAGE_VOICE_COMMUNICATION` e
  `CONTENT_TYPE_SPEECH`. Su molti telefoni la cancellazione funziona solo se il riferimento è la voce in comunicazione.
  **Da verificare** sui telefoni di collaudo, contro `USAGE_ASSISTANT`.
- **L'effetto in più:** `AcousticEchoCanceler.create(sessionId)` se `isAvailable()`. Su alcuni telefoni è già inserito
  di serie: se `getEnabled()` è già vero non si tocca. Si aggiunge `NoiseSuppressor`, come oggi.
- **Il rapporto:** l'engine dice che cosa ha trovato (`EchoCancel.Platform`, `Effect` o `None`) in `LiveAudioReport` e
  nel registro diagnostico, senza audio.

### 4.3 Le cuffie e l'uscita

| Uscita | Microfono | Note |
|---|---|---|
| **Altoparlante** (di serie senza cuffie) | quello del telefono | qui l'eco conta davvero (§ 4.2) |
| **Auricolare** (il telefono all'orecchio) | quello del telefono | l'eco quasi sparisce; si sceglie da Uscita |
| **Cuffie con filo** con microfono | quello delle cuffie | si riconoscono da `ACTION_HEADSET_PLUG` con `microphone=1`, oppure dai dispositivi di comunicazione |
| **Cuffie Bluetooth** | quello delle cuffie | `AudioManager.getAvailableCommunicationDevices()` e `setCommunicationDevice(…)`, che dalla API 34 sostituiscono `startBluetoothSco()`, ora deprecato. La qualità del microfono BT in comunicazione può essere a 16 kHz o a banda stretta (da verificare sui telefoni); LE Audio da verificare |

**Le regole:**
- se alla partenza ci sono cuffie collegate, vincono le cuffie;
- se le cuffie si staccano a metà, l'engine passa all'altoparlante e lo dice con un evento. Non mette in pausa, a
  differenza della musica: la conversazione è tua, non di una canzone;
- `clearCommunicationDevice()` alla fine, sempre, anche dopo un errore.

### 4.4 Quando la cancellazione dell'eco manca: il mezzo duplex

Se `LiveAudioReport.echo == None` **e** l'uscita è l'altoparlante, l'engine propone il **mezzo duplex**: mentre Aria
parla il microfono non manda niente, e per interromperla si tocca la Perla. Con le cuffie o con l'auricolare il
problema non c'è e resta il duplex intero. L'app lo dice una volta: «Su questo telefono, con l'altoparlante, per
interrompere Aria tocca la Perla». **Va deciso con la prova del § 9:** l'eco va misurata anche coi telefoni che dicono
di avere la cancellazione.

### 4.5 Il focus audio

- **Alla partenza:** `AUDIOFOCUS_GAIN_TRANSIENT` con gli attributi del § 4.2. La musica si ferma o si abbassa, e riparte
  alla fine.
- **Dall'Android 15** un'app che punta alla API 35 chiede il focus solo se è **in primo piano o ha un servizio in primo
  piano**, se no ottiene `AUDIOFOCUS_REQUEST_FAILED`. Per questo PampAI avvia il servizio **prima** di chiedere il focus
  (§ 8).
- **Una perdita temporanea** (`LOSS_TRANSIENT`, per esempio la navigazione che parla): Aria si zittisce e il microfono
  resta aperto. Una **perdita definitiva** (`LOSS`): pausa e notifica «Tocca per riprendere».
- **Il focus non segnala le chiamate**, e la documentazione non dice che le copra. Per le chiamate vedi il § 8.

---

## 5. L'interruzione

**Cosa succede quando Alessio parla mentre Aria parla (Gemini, VAD del server, `START_OF_ACTIVITY_INTERRUPTS`):**

1. Il microfono **non smette mai di mandare**, nemmeno mentre Aria parla (salvo il mezzo duplex del § 4.4).
2. Il server sente la voce, ferma la risposta e manda `serverContent.interrupted = true`.
3. **L'engine svuota subito la coda dell'`AudioTrack`** (`flush`), come chiede la documentazione. **Obiettivo: silenzio
   entro 150 ms** dal messaggio, da misurare.
4. La Perla passa da Speaking a Listening.
5. Se il modello aveva chiesto strumenti non ancora fatti, arriva `toolCallCancellation` con gli `ids`, e l'engine manda
   `ToolCancelled` (§ 6).

**Il tocco sulla Perla.** Fa lo stesso: lo svuotamento, più un segnale al servizio perché smetta di generare. Il modo è
**da verificare** con Gemini: o `activityStart` col VAD del client, oppure si chiude il turno e si ignora l'audio che
arriva fino al nuovo turno.

**Cosa resta nella trascrizione.**
- **La voce di Alessio** resta intera: `inputTranscription`, coi pezzi provvisori di `interimInputTranscription` per i
  sottotitoli.
- **La risposta di Aria interrotta** si salva **solo per la parte sentita**, col segno «interrotta» (un «…» in fondo e
  l'etichetta). Gemini manda `outputTranscription` prima di `interrupted`, ma quel testo **può andare oltre** quello che
  è uscito dall'altoparlante, perché l'audio arriva prima di essere suonato. L'engine taglia così:
  - **con i tempi per parola**, se `wordTimestamp` vale anche per la trascrizione di Aria (da verificare), taglia alla
    parola giusta: `exact = true`;
  - **senza**, taglia in proporzione ai ms suonati sul totale ricevuto, e arrotonda alla parola prima: `exact = false`.
- **Cosa sa il modello di quello che ha detto.** Nel contesto del servizio resta quello che lui ha generato. Gemini non
  ha un comando per accorciare il turno: OpenAI lo ha, `conversation.item.truncate` con `audio_end_ms`. Non è un danno:
  il modello sa di essere stato interrotto. **Da verificare** se la Live API tiene nel contesto la parte non suonata.
- **I rumori:** un colpo di tosse o la TV possono interrompere Aria. `startOfSpeechSensitivity` va tarato con la prova
  del § 9 (di serie `HIGH`). Proponiamo di partire da `LOW` con l'altoparlante e da `HIGH` con le cuffie.

---

## 6. Gli strumenti dentro la conversazione

**Quali.** Gli stessi della chat, con il catalogo di `AssistantEngine`. Due eccezioni:
- **niente strumenti lunghi** (`longRunning`) nella v1;
- **niente strumenti che aprono una pagina a tutto schermo** mentre si parla.

Google Search del servizio si accende solo dove oggi si accende la ricerca di Gemini.

**Le regole, uguali alla chat:**

| Tipo di strumento | In chat oggi | Dal vivo |
|---|---|---|
| **Letture** (meteo, calendario, voti…) | subito | subito, **sincrono** (`BLOCKING`): Aria aspetta la risposta e la dice |
| **Azioni e impostazioni «subito, con Annulla»** (DC-20) | subito, card con Annulla | subito; la card con Annulla compare e Aria dice cosa ha fatto. «Annulla» si può anche dire |
| **Soldi, chiavi, cancellazioni, permessi alle app** | chiedono un **tocco** | chiedono un **tocco, mai un «sì» a voce** (vedi sotto) |
| **Telefono bloccato** | solo il catalogo del blocco (`it.lockscreen`, `C/runtime/AssistantEngine.kt:402`) e la frase di `C/prompt/PromptBuilder.kt:137` | uguale; e **il controllo si ripete quando lo strumento parte**, non solo all'apertura (§ 8) |

**Perché il «sì» a voce non basta per le conferme che chiedono un tocco.**
- Il «sì» può essere l'eco di Aria, la TV o un'altra persona.
- Col telefono bloccato può essere chiunque.
- La regola di Alessio dice «chiedono un tocco».

**La conferma a voce per gli strumenti che oggi non la chiedono** non serve: partono subito, con Annulla.

**Come va un tocco, nel tempo:**
1. Il modello chiama lo strumento. PampAI risponde `AwaitingTap`.
2. L'engine **risponde subito al servizio** con `{"stato": "in_attesa_di_conferma"}`, e il modello dice «Te l'ho messo
   sullo schermo, tocca Conferma».
3. **Quando arriva il tocco**, l'engine manda il risultato vero. Ci sono due modi, e l'engine sceglie quello che Gemini
   regge (**da verificare**):
   - lo strumento si dichiara `NON_BLOCKING` e il risultato va con `scheduling = WHEN_IDLE`, così Aria lo dice quando
     ha finito di parlare;
   - oppure il risultato entra come testo del cliente nel turno dopo.
4. **Tempo della conferma:** di serie 60 s (`AiConfirmationGate.DEFAULT_TIMEOUT_MILLIS`). Dopo, «Ho lasciato perdere».

**Altri tempi:**
- **Gemini chiude la sessione dopo 120 s senza niente dal cliente:** il microfono che manda basta. Con Muto acceso,
  l'engine manda silenzio, oppure accetta la chiusura e riprende con la maniglia (da decidere, § 10).
- **Letture lente:** se una lettura passa i 2 s, l'engine manda il segnale e Aria dice «Un attimo, guardo». Il modo è
  da verificare: un messaggio del cliente, oppure lo strumento dichiarato asincrono.
- **Cancellazione:** se arriva `toolCallCancellation` per uno strumento **non ancora partito**, non parte. Se **è già
  partito** e ha fatto qualcosa, la sua card resta con Annulla, e PampAI dice a voce «L'avevo già fatto: lo trovi sullo
  schermo».

**Il ragionamento.** Col ragionamento da LOW in su `gemini-4-live` accetta **solo** strumenti asincroni. Proponiamo il
ragionamento **al minimo** dal vivo: risponde prima, e le letture restano sincrone.

---

## 7. Costi e DC-17

### 7.1 Il costo prima di cominciare

**Da dove viene il prezzo.** Gemini non lo dà dalle API. Serve un **listino dal vivo nell'engine** (`LiveTariff`), con
la data, la fonte e la possibilità di aggiornarlo con la configurazione remota. **Senza un prezzo valido, la voce dal
vivo non si apre** e lo dice: «Non so quanto costa adesso». È la regola «mai un numero inventato» di C12.

**La stima che si mostra.** Si calcola dalla tariffa del modello, contando che Aria parli circa il 40% del tempo:
- **al minuto:** «circa 2 centesimi al minuto quando parla Aria, mezzo centesimo quando ascolta»;
- **per 10 minuti:** «circa 10–15 centesimi».

**La valuta.** I dollari diventano euro con un cambio fisso del listino, arrotondato verso l'alto e scritto con «circa».
**Domanda per Alessio:** euro o dollari? I servizi fatturano in dollari.

**Il limite di quello che sappiamo.** **PampAI non può sapere** se la chiave Gemini ha la fatturazione attiva. Il foglio
lo dice: «Se la tua chiave ha la fatturazione attiva». Con la chiave del livello gratuito si paga zero, ma ci sono i
limiti di frequenza: quanti siano dal vivo è da verificare.

### 7.2 Come si conta

**La prenotazione.** All'apertura PampAI prenota nel registro (`BudgetLedger`, `AttemptReservation`) **per la durata
massima della sessione** (30 minuti di serie) × la tariffa. Se il tetto del giorno non basta, propone una durata più
corta o non apre.

**Il conto durante la sessione.**
- L'engine somma `usageMetadata` dai messaggi del servizio, coi token per tipo (audio o testo, in entrata o in uscita).
  Il campo esatto dal vivo è da verificare.
- **Se i token non arrivano**, stima dai secondi mandati e ricevuti (`Certainty.ESTIMATED`).
- PampAI riporta sul registro ogni minuto, così una chiusura brusca lascia un conto quasi giusto.

**Il contesto che ricresce** (da verificare). Se Gemini fa pagare a ogni turno il contesto della sessione, una
conversazione lunga costa più della somma dei minuti. La compressione a finestra scorrevole lo tiene basso, ma il listino
deve dirlo: o la stima tiene conto del contesto, o si scrive «almeno».

**Il tetto del giorno:**
- all'80% Aria lo dice a voce;
- al 100% chiude con una frase («Ho finito il budget di oggi») e salva la conversazione.

**Alla fine** la riga in testa alla conversazione salvata e la voce nei consumi («Voce dal vivo · Gemini · 7 min ·
circa 12 cent»).

### 7.3 DC-17 e «Solo modelli gratuiti»

**Oggi «Solo modelli gratuiti» limita soltanto OpenRouter:**
- `AiFreeOnly.applies` (`…/ai/keys/AiModelStyle.kt:293`);
- la regola di PampAI, `C/runtime/FreeOnly.kt`;
- Groq e Gemini «sono gratuiti fino al tetto del giorno della chiave».

> **Superato dal DC-26 (12/12 sera, § 7.4):** quella che segue era la proposta con DC-17. Ora, con l'interruttore
> acceso, la sessione si costruisce **solo con Gemini Live**, e PampAI mostra l'avviso sulla privacy; un servizio dal vivo
> a pagamento diverso da Gemini (OpenAI, se un giorno c'è) resta chiuso. Il resto del paragrafo vale per quel caso.

**La voce dal vivo è la prima cosa di Gemini** che DC-17 lega all'interruttore. Proponevamo:
- **Interruttore acceso:** la voce dal vivo **non si apre**, su nessun servizio. Il tasto è spento e dice perché (§ 1).
  La sessione non si costruisce nemmeno: il controllo sta in `ProviderFactory.live` o nel suo involucro, come per
  `FreeOnlyChatProvider`, e non solo nell'interfaccia.
- **Interruttore spento:** il tasto si accende se c'è una chiave Gemini verificata e un modello dal vivo con un prezzo.
- **Interruttore riacceso a sessione aperta:** la sessione si chiude subito, con la frase e il salvataggio.
- **Niente mani libere a turni coi gratuiti.** Non ci sono né una «modalità conversazione» con la dettatura e la voce
  del telefono, né la catena del § 2.2.

### 7.4 Il fatto da portare ad Alessio

**Gemini Live ha un livello gratuito** («Free of charge», sulla pagina dei prezzi del 12/12). Con la chiave gratuita la
voce dal vivo **non costerebbe niente**. DC-17 è stata presa pensando che la voce dal vivo costasse: oggi la sua ragione
vera è un'altra, **la privacy**. Nel livello gratuito Google **usa i dati per migliorare i suoi prodotti**, e qui i dati
sono la voce di Alessio, magari con altre persone nella stanza.

**Le tre strade:**
- **A, come ora (raccomandata):** DC-17 resta, e il foglio spiega anche la privacy.
- **B:** la voce dal vivo si apre anche coi gratuiti, ma solo con la chiave Gemini e un avviso sulla privacy.
- **C:** come A, ma con un interruttore a parte, «Voce dal vivo anche con la chiave gratuita».

La decisione è di Alessio. L'engine non deve cambiare niente in nessuno dei tre casi, perché il cancello sta in PampAI e
in `ProviderFactory.live`.

**Decisione di Alessio, 12/12 sera: B (DC-26).** La voce dal vivo si apre anche coi gratuiti, solo con Gemini Live e
con un avviso chiaro: col livello gratuito Google può usare la voce per migliorare i suoi prodotti. Il foglio della prima
volta lo dice sempre, insieme al costo se la chiave ha la fatturazione. Le mani libere a turni coi gratuiti (la catena
del § 2.2) restano escluse.

---

## 8. Limiti e casi difficili

**Il servizio in primo piano (PampAI):**
- **Il tipo:** `microphone|mediaPlayback`. Nel manifest servono `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE` e
  `FOREGROUND_SERVICE_MEDIA_PLAYBACK`. `RECORD_AUDIO` c'è già (`app/src/main/AndroidManifest.xml:7`). Il servizio
  `mediaPlayback` **da solo non basta** per il microfono.
- **Quando si avvia.** Dall'Android 14, il servizio di tipo microphone **non si può creare dallo sfondo**: il sistema
  lancia una `SecurityException` anche se il permesso c'è. Quindi:
  - **dalla chat:** si avvia col tocco su «Comincia», con l'attività visibile;
  - **dal pop-up:** PampAI è il **`VoiceInteractionService`** del telefono (`AndroidManifest.xml:98`), e la
    documentazione elenca «un'app che fornisce `VoiceInteractionService`» fra le eccezioni. Va comunque avviato al
    tocco, con la finestra visibile. Da provare sul telefono (§ 9).
  - **Mai dallo sfondo:** niente avvio da una notifica vecchia, da un widget o dopo il riavvio. L'Android 15 lo vieta
    anche a `BOOT_COMPLETED`.
- **L'ordine:** servizio, poi focus audio, poi microfono, poi WebSocket. In chiusura, l'ordine al contrario.

**I casi:**

| Caso | Cosa succede |
|---|---|
| **Fine della connessione** (circa 10 min, `goAway` con `timeLeft`) | l'engine riapre con la maniglia di ripresa **senza dirlo**; al massimo la Perla fa mezzo secondo di Connecting. L'audio detto in quel mezzo secondo si tiene in una coda breve e si manda dopo (da verificare che il servizio lo accetti) |
| **Fine della sessione** (il tetto di PampAI, 30 min di serie; il tetto del giorno) | un minuto prima Aria lo dice; alla fine chiude la frase e salva. Senza compressione Gemini chiude a 15 min: **la compressione resta sempre accesa** |
| **Rete che cade** | Reconnecting con la maniglia (valida 2 h): tre tentativi in 10 s. Se riesce, Aria dice «Ti avevo perso un attimo, dicevi?». Se no, chiude e salva quello che c'è. L'audio di quel tempo si perde |
| **Chiamata in arrivo** | la chiamata prende il focus e la modalità audio. L'engine ascolta `AudioManager.addOnModeChangedListener` (modalità `RINGTONE` o `IN_CALL`) e la perdita del focus: **pausa** (microfono chiuso, Aria zitta). Dopo la chiamata, ripresa con la maniglia se la sessione è viva, se no notifica «Riprendi la conversazione». `TelephonyCallback` chiederebbe `READ_PHONE_STATE`, da verificare: non lo proponiamo |
| **Schermo spento** | continua: il servizio in primo piano tiene microfono e audio. Il pannello torna alla riaccensione |
| **Telefono bloccato a metà** | continua, ma **dal momento del blocco** gli strumenti seguono il catalogo del blocco. Il controllo sta nel `LiveToolHandler` di PampAI quando lo strumento parte, perché le dichiarazioni mandate all'apertura **non si cambiano a sessione aperta** (da verificare). Il modello riceve `Refused` con «il telefono è bloccato: chiedi di sbloccarlo» |
| **Partita dal pop-up col telefono bloccato** | il catalogo del blocco e la frase del prompt dall'inizio, come il pop-up di oggi (`PampaiSession.kt:134`) |
| **App in secondo piano** (Alessio apre un'altra app) | continua, con la notifica: Muto e Termina. Il pop-up si chiude come oggi, la sessione no |
| **Muto lungo** | dopo 120 s senza niente Gemini chiude (codice 1008). Proposta: con Muto l'engine manda silenzio a basso ritmo, oppure lascia chiudere e riapre col primo tocco su Muto (§ 10) |
| **Chiave sbagliata, 429, modello ritirato** | `Failed` con l'`AiError`; la Perla in Error e la frase. Col modello ritirato si passa alla riserva **solo alla prossima apertura**, mai a metà |
| **Processo ucciso** | il servizio in primo piano lo rende raro. Se succede, la trascrizione salvata fin lì resta, perché PampAI scrive i turni man mano, e il conto ha l'ultimo minuto riportato |
| **Due sessioni** | una sola alla volta. Il tasto nell'altro posto dice «C'è già una conversazione dal vivo» e la riporta in primo piano |
| **Dettatura o voce di Aria a turni attive** | si fermano all'apertura della sessione dal vivo |

**Cosa va nel registro.** Niente audio e niente testo nei registri, nei `toString` e nelle notifiche, come per la
dettatura. Si registrano solo gli stati, le durate, i codici e `EchoCancel`.

---

## 9. Prove d'uscita

### 9.1 Engine (JVM, col servizio finto e un WebSocket finto)

1. **Il setup:** il modello, il prompt, gli strumenti, i flag `NON_BLOCKING`, le trascrizioni, la compressione e
   `sessionResumption` nel primo messaggio. **Nessuna chiave** nei registri o nel `toString`.
2. **I fotogrammi:** 16 kHz in uscita, anche con l'ingresso a 48 kHz (prova del ricampionamento con un tono a
   1 kHz, entro una tolleranza); il base64 è giusto.
3. **L'interruzione:** con `interrupted`, `flush` si chiama entro un giro e lo stato passa a Listening.
   `heardText` è tagliato ai ms suonati, sia con i tempi per parola (`exact = true`) sia senza.
4. **Gli strumenti:**
   - `toolCall` porta a `LiveToolHandler.run` e poi a `toolResponse` con lo stesso id;
   - `AwaitingTap` porta alla risposta «in attesa» e poi al risultato vero;
   - `toolCallCancellation` prima dell'avvio fa sì che lo strumento non parta; dopo l'avvio, `ToolCancelled(alreadyRan = true)`;
   - `Refused` arriva al modello.
5. **La ripresa:** `goAway` porta a una riapertura con la maniglia, senza perdere stato né trascrizione. La rete che
   cade porta a tre tentativi, poi `Ended(Network)`.
6. **I consumi:** `usageMetadata` sommato bene; senza, la stima dai secondi con `ESTIMATED`; il costo in micro-unità
   col listino.
7. **Il cancello:** con `freeOnly = true`, `ProviderFactory.live(GEMINI)` non apre (restituisce null o un errore col
   motivo).
8. **Il listino:** un prezzo scaduto o assente impedisce l'apertura.

### 9.2 Engine (sul telefono e nell'interfaccia)

9. **L'eco**, prova strumentale su almeno tre telefoni (fra cui quello di Alessio):
   - l'app suona 30 s di voce di Aria registrata dall'altoparlante, a volume alto, e registra con la sorgente del § 4.2;
   - si misura quanta voce torna nel microfono e quante volte un VAD locale la prende per voce;
   - **criterio:** zero barge-in falsi in 30 s, se no il telefono va in mezzo duplex. Il risultato decide i valori di
     serie del § 4.4 e del § 5.
10. **La latenza:** dalla fine della voce al primo audio di Aria, con Gemini vero e una chiave di prova; dal barge-in al
    silenzio, **meno di 150 ms**.
11. **Le cuffie:** con filo e Bluetooth il microfono giusto passa con `setCommunicationDevice`; se si staccano, si passa
    all'altoparlante senza cadute; `clearCommunicationDevice` alla fine.
12. **L'interfaccia:** schermate di `FluidLiveVoice` in tutti gli stati (anche compatto, scuro, «Riduci animazioni»,
    «Riduci trasparenza»); la Perla col livello d'ingresso e il fascio di P-78 col livello d'uscita; TalkBack dice lo
    stato una volta.

### 9.3 PampAI (col servizio finto, poi sul telefono)

13. **La conversazione dal «+»:** foglio del costo, poi «Comincia», tre turni, poi Termina. La chat ha i turni «dal
    vivo» e la riga col costo; i consumi hanno la voce.
14. **L'interruzione:** il turno di Aria salvato tagliato, col segno «interrotta».
15. **Uno strumento con conferma** (per esempio cancellare un promemoria): la card, la frase, il tocco, l'esito detto.
    Il «sì» a voce **da solo non basta**. Tempo scaduto: «Ho lasciato perdere».
16. **«Solo modelli gratuiti» acceso (DC-26):** il tasto acceso solo con Gemini; il foglio mostra l'avviso sulla privacy
    del livello gratuito; nessun altro servizio dal vivo si costruisce con l'interruttore acceso.
17. **Il telefono bloccato:** dal pop-up sul blocco solo il catalogo del blocco; bloccato a metà, uno strumento
    personale viene rifiutato e Aria chiede di sbloccare.
18. **Sul telefono:**
    - il servizio in primo piano parte dalla chat e dal pop-up e regge 10 minuti a schermo spento, compresa una ripresa
      dopo `goAway`;
    - una chiamata in arrivo mette in pausa e poi riprende;
    - la musica si ferma e riparte;
    - nessuna `SecurityException` nel logcat.
19. **Il tetto del giorno:** all'80% l'avviso a voce, al 100% la chiusura pulita.

---

## 10. Domande aperte per l'engine

1. **Dove abita il servizio dal vivo:** in `engine-ai`, come proponiamo, oppure in un modulo nuovo (`engine-ai-live`)
   per non portare l'audio a chi non lo usa?
2. **L'audio:** `LiveAudioIo` va in `engine-ai` o in `engine-audio`, accanto a `FluidMicrophone`? A noi basta che sia
   uno solo e che si possa provare in JVM.
3. **L'intestazione della chiave sul WebSocket:** Gemini la accetta al passaggio a WebSocket con `x-goog-api-key`, o
   serve `?key=` nell'indirizzo? Il secondo modo metterebbe la chiave negli URL dei registri di rete: come lo evitate?
4. **Le conferme col tocco:** quale dei due modi del § 6 regge `gemini-4-live`, cioè `NON_BLOCKING` con `WHEN_IDLE` o
   il testo del cliente? Ce n'è uno migliore?
5. **Il tocco sulla Perla:** come si ferma la generazione sul server senza chiudere la sessione?
6. **La trascrizione di Aria tagliata:** `wordTimestamp` vale anche per `outputAudioTranscription`? Se no, va bene il
   taglio in proporzione?
7. **I consumi:** dal vivo `usageMetadata` arriva a ogni turno, coi dettagli per tipo? Il contesto si paga di nuovo a
   ogni turno? Serve per la stima onesta del § 7.
8. **Il listino:** va nell'engine con la configurazione remota, come proponiamo? Chi lo aggiorna quando Google cambia i
   prezzi?
9. **Gli strumenti a sessione aperta:** si possono cambiare (per il telefono bloccato a metà), o resta il controllo
   quando lo strumento parte?
10. **Il Muto lungo e i 120 s:** mandare silenzio è accettato, o è meglio lasciar chiudere e riprendere?
11. **La Perla che parla:** Speaking diventa `Answering` col fascio di P-78 guidato da `outputLevel`, o vi serve uno stato
    nuovo di `FluidAriaState`? L'ordine con P-78: P-65 la aspetta o la porta con sé?
12. **L'eco:** avete già misure sui telefoni di prova con `VOICE_COMMUNICATION` e `MODE_IN_COMMUNICATION`? Il mezzo
    duplex del § 4.4 lo decide l'engine da solo (da `EchoCancel`) o lo sceglie l'app?
13. **La riserva:** se `gemini-4-live` sparisce, il passaggio a `gemini-3.8-live` lo fa l'engine alla prossima apertura
    o lo sceglie PampAI?
14. **La grandezza e l'ordine:** la .26 arriva subito dopo la .8a (DC-24). Con questo confine, quando potete consegnare
    la prima parte, cioè il servizio finto e l'API, così che PampAI cominci in parallelo?

---

## 11. Fonti (lette il 12/12/2026; nessuna pagina riporta la data di aggiornamento)

**Google (ufficiali).** Gli indirizzi `ai.google.dev/...` rimandano a `aistudio.google.com/docs/...`.
- Modelli: https://aistudio.google.com/docs/models
- Prezzi: https://aistudio.google.com/docs/pricing. La riga di `gemini-4-live` è letta per intero; le righe di
  `gemini-3.8-live` e dei modelli vecchi solo in sintesi.
- Capacità della Live API (audio, VAD, interruzione, trascrizioni): https://aistudio.google.com/docs/live-api/capabilities
- Gestione della sessione (10 min, `goAway`, ripresa per 2 h, compressione, 15 min e 2 min):
  https://aistudio.google.com/docs/live-api/session-management
- Token effimeri (preview, solo `v1beta`, 30 min e 1 min): https://aistudio.google.com/docs/live-api/ephemeral-tokens
- Strumenti (sincroni, asincroni, `scheduling`, tabella per modello): https://aistudio.google.com/docs/live-api/tools
- Riferimento del WebSocket (`BidiGenerateContent`, «in preview», 120 s di inattività, codici di chiusura):
  https://aistudio.google.com/api-reference/live

**OpenAI (ufficiali).** Gli indirizzi `platform.openai.com/...` rimandano a `developers.openai.com/...`.
- https://developers.openai.com/api/docs/guides/realtime
- https://developers.openai.com/api/docs/guides/realtime-websocket
- https://developers.openai.com/api/docs/guides/realtime-webrtc
- https://developers.openai.com/api/docs/guides/realtime-vad
- https://developers.openai.com/api/docs/guides/realtime-conversations (60 min, strumenti, `truncate`)
- https://developers.openai.com/api/docs/models
- https://developers.openai.com/api/docs/pricing
- https://developers.openai.com/api/reference/resources/realtime/subresources/client_secrets (24 kHz, segreti effimeri)

**OpenRouter (ufficiali, ma l'API è in alpha).**
- https://openrouter.ai/x-ai/grok-voice
- https://openrouter.ai/pt-BR/x-ai/grok-voice (0,08 $/min)
- https://openrouter.ai/blog/announcing-audio-apis
- https://openrouter.ai/docs/features/multimodal/audio

**Groq.**
- https://console.groq.com/docs/speech-to-text
- https://console.groq.com/docs/model/whisper-large-v3-turbo
- https://groq.com/pricing
- https://groq.com/blog/canopy-labs-orpheus-tts-is-live-on-groqcloud

Le cifre di Orpheus vengono da un aggregatore (https://www.developersdigest.tech/models/speech/groq), **non ufficiale**.

**Android (ufficiali).**
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start (eccezioni, fra cui
  `VoiceInteractionService`)
- https://developer.android.com/about/versions/14/changes/fgs-types-required
- https://developer.android.com/about/versions/15/behavior-changes-15 (focus audio solo in primo piano o col servizio in
  primo piano; `BOOT_COMPLETED`)
- https://developer.android.com/about/versions/16/behavior-changes-16
- https://developer.android.com/about/versions/16/behavior-changes-all
- https://developer.android.com/media/optimize/audio-focus
- https://developer.android.com/reference/android/media/audiofx/AcousticEchoCanceler
- https://developer.android.com/reference/android/media/MediaRecorder.AudioSource
- https://developer.android.com/reference/android/media/AudioManager (`setCommunicationDevice`, `MODE_IN_COMMUNICATION`,
  `startBluetoothSco` deprecato)
- https://developer.android.com/reference/android/telephony/TelephonyCallback

**Non ufficiali, usate solo come confronto.**
- https://www.cekura.ai/blogs/gemini-live-api-pricing
- https://www.cekura.ai/blogs/openai-realtime-api-pricing
- https://www.toolcolumn.com/learn/gemini-4-live-api-pricing-and-limits

Per la stima al minuto di OpenAI ho usato i token per secondo dichiarati da queste fonti non ufficiali; OpenAI non li
pubblica.

**Non confermato da nessuna pagina ufficiale:**
- come Gemini tratta l'eco;
- se il microfono ha limiti a telefono bloccato (nessuna pagina ne parla);
- il permesso di `TelephonyCallback`;
- la frequenza del microfono Bluetooth in comunicazione;
- i limiti di frequenza del livello gratuito dal vivo;
- il conteggio del contesto a ogni turno;
- le date di spegnimento dei modelli Live vecchi.
