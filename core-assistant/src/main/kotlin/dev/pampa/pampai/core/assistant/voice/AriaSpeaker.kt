package dev.pampa.pampai.core.assistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.pampa.pampai.core.assistant.remote.PampaiFlags
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.settings.TtsEngine
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * La voce di Aria. Legge le frasi man mano che lo stream le chiude, in coda: con la voce del
 * telefono (sempre disponibile) o con una voce cloud (Gemini in italiano; Groq solo in inglese),
 * sintetizzata frase per frase con al massimo due richieste in volo e riprodotta in ordine; se una
 * frase fallisce o tarda, il resto passa alla voce del telefono. Un tocco o una domanda nuova la
 * zittisce. Vale solo per le domande fatte a voce, e solo se l'utente l'ha accesa.
 */
@Singleton
class AriaSpeaker @Inject constructor(
  @ApplicationContext private val context: Context,
  private val http: AiHttp,
  private val keys: AiKeyStore,
  private val settings: PampaiSettingsStore,
  private val usage: UsageRepository,
  remote: RemoteSwitches,
) {

  /**
   * Tutto lo stato qui sotto si tocca da un filo solo. Prima i campi (le frasi gia' dette, la coda
   * cloud, "cloud rotto") li scrivevano coroutine su `Dispatchers.Default` in parallelo, e due
   * pezzi di risposta arrivati vicini potevano essere letti nell'ordine sbagliato.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  private val serial = Dispatchers.Default.limitedParallelism(1)
  private val scope = CoroutineScope(SupervisorJob() + serial)
  private val speakingFlow = MutableStateFlow(false)

  /**
   * Vero mentre una frase e' in riproduzione o in coda: la UI lo usa per il tasto "zitta" e per la fine di «Leggi».
   *
   * F12.pampai.6b2, giro 1 di correzioni (D-1 del collaudo) · Con la voce del telefono vale finche' c'e' una frase chiesta al
   * motore e non ancora finita ([systemPending]), non piu' `TextToSpeech.isSpeaking` letto in `onDone`: alla prima lettura
   * dopo l'avvio il motore, appena acceso, diceva ancora «sto parlando» dentro l'`onDone` dell'ultima frase, e dopo non
   * arrivava piu' niente. `speaking` restava vero per sempre e «Leggi» restava «Ferma».
   */
  val speaking: StateFlow<Boolean> = speakingFlow

  private val signsFlow = MutableStateFlow(0L)

  /**
   * F12.pampai.6b2, giro 1 di correzioni (D-1) · Cresce a ogni segno della voce: una frase che comincia, finisce, si ferma o
   * fallisce, col telefono o col cloud. Chi aspetta la fine di una lettura sa cosi' che la voce e' viva; se non cresce per
   * molto, la voce si e' persa (`ChatViewModel`, il paracadute di «Leggi»).
   */
  val signs: StateFlow<Long> = signsFlow

  /** Le frasi chieste alla voce del telefono e non ancora finite, per id (D-1). */
  private val systemPending: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

  /** Una frase cloud in riproduzione. */
  @Volatile private var cloudPlaying = false

  private fun publishSpeaking() {
    speakingFlow.value = systemPending.isNotEmpty() || cloudPlaying
  }

  private fun sign() {
    signsFlow.update { it + 1 }
  }

  /** Come si accende la voce del telefono: le prove ne mettono una finta. */
  internal var ttsFactory: (Context, TextToSpeech.OnInitListener) -> TextToSpeech = { context, listener -> TextToSpeech(context, listener) }

  /**
   * La voce scelta, tenuta sempre pronta: leggerla dal DataStore a ogni frase era una sospensione
   * in mezzo alla coda, ed e' li' che l'ordine delle frasi si perdeva.
   */
  private val ttsEngine: StateFlow<TtsEngine> = settings.settings.map { it.ttsEngine }.stateIn(scope, SharingStarted.Eagerly, TtsEngine.SYSTEM)

  /** La voce cloud si puo' spegnere da remoto (flag `cloud_tts`): resta quella del telefono. */
  private val cloudAllowed: StateFlow<Boolean> = remote.flag(PampaiFlags.CloudTts).stateIn(scope, SharingStarted.Eagerly, true)

  /** Il testo semplice gia' letto della risposta di adesso ([PlainText.advance]). */
  private var spoken = ""
  private var utterance = 0
  @Volatile private var ready = false

  /**
   * Cresce a ogni [stop], subito e da qualunque filo. Le frasi portano quella di quando sono state
   * chieste: una rimasta in coda sul filo della voce quando e' arrivato lo stop non si dice piu'.
   */
  private val epoch = AtomicInteger(0)

  /** Le frasi in attesa che la voce del telefono sia pronta, con la loro [epoch]. */
  private val pendingSystem = mutableListOf<Pair<String, Int>>()
  private val player = SpeechPlayer()
  private var cloudJob: Job? = null

  /**
   * Il padre delle sintesi cloud della risposta di adesso. Fermare la voce le cancella tutte: prima
   * continuavano in volo, tenevano occupati i due posti del semaforo e contavano nei consumi, e la
   * risposta dopo, in coda dietro di loro, scadeva e finiva tutta sulla voce del telefono.
   */
  private var cloudTasks: Job? = null
  private var cloudQueue: Channel<Pair<String, Deferred<TtsAudio?>>>? = null
  private var cloudBroken = false

  /** Al massimo due frasi in sintesi insieme: la coda resta avanti di una senza intasare la rete. */
  private val inFlight = Semaphore(2)

  /**
   * La voce del telefono si accende alla prima frase, non all'avvio dell'app: chi non usa mai la
   * voce non paga il motore TTS (che su alcuni telefoni tiene sveglio un servizio a parte).
   */
  @Volatile private var tts: TextToSpeech? = null

  private fun engine(): TextToSpeech = tts ?: synchronized(this) {
    tts ?: ttsFactory(context.applicationContext) { status -> scope.launch { onEngineReady(status == TextToSpeech.SUCCESS) } }.also { tts = it }
  }

  private fun onEngineReady(success: Boolean) {
    val engine = tts ?: return
    ready = success
    if (!success) {
      pendingSystem.clear()
      return
    }
    val result = engine.setLanguage(Locale.ITALIAN)
    if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) engine.setLanguage(Locale.getDefault())
    engine.setOnUtteranceProgressListener(
      object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
          sign()
          if (utteranceId != null && utteranceId in systemPending) speakingFlow.value = true
        }
        // D-1: la frase e' finita, qualunque cosa dica `isSpeaking` in questo momento.
        override fun onDone(utteranceId: String?) = finished(utteranceId)
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finished(utteranceId)
        override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = finished(utteranceId)
      },
    )
    val queued = pendingSystem.toList()
    pendingSystem.clear()
    queued.forEach { (text, asked) -> speakSystem(text, asked) }
  }

  /**
   * Le frasi nuove dentro [fullText] rispetto all'ultima volta, e le accoda. Chiama con lo stream
   * parziale. Se il testo non continua piu' quello gia' letto (dopo un preambolo e uno strumento
   * arriva la risposta vera) si riparte dall'inizio del testo nuovo, non da meta'.
   */
  fun speakNewSentences(fullText: String, final: Boolean, language: String = "it") {
    val asked = epoch.get()
    scope.launch {
      if (asked != epoch.get()) return@launch
      val (sentences, read) = PlainText.advance(fullText, spoken, final)
      spoken = read
      if (sentences.isEmpty()) return@launch
      val cloud = if (cloudBroken) null else cloudFor(ttsEngine.value, language)
      if (cloud == null) sentences.forEach { speakSystem(it, asked) } else sentences.forEach { enqueueCloud(cloud, it, language, asked) }
    }
  }

  /**
   * F12.pampai.6b2 (§ 4.1) · «Leggi ad alta voce»: la voce si azzera ([restart]) e legge le frasi di [PlainText.reading],
   * **senza ripassare da [PlainText.advance]** (che riprenderebbe il testo da [PlainText.of], col codice): ogni blocco di
   * codice e' gia' una frase sola. La voce e' quella delle impostazioni, come per le risposte a voce.
   */
  fun readAloud(markdown: String): PlainText.Reading {
    restart()
    val reading = PlainText.reading(markdown)
    val asked = epoch.get()
    scope.launch {
      if (asked != epoch.get()) return@launch
      // Il testo intero e' gia' «letto»: una risposta a voce che arrivasse dopo riparte da capo, non da meta' di questo.
      spoken = ""
      val cloud = if (cloudBroken) null else cloudFor(ttsEngine.value, "it")
      if (cloud == null) reading.sentences.forEach { speakSystem(it, asked) } else reading.sentences.forEach { enqueueCloud(cloud, it, "it", asked) }
    }
    return reading
  }

  /** F12.pampai.6b2 (§ 4.2) · La voce scelta passa dalla rete (cloud): la lettura puo' metterci qualche secondo a partire. */
  fun usesCloud(): Boolean = cloudAllowed.value && cloudFor(ttsEngine.value, "it") != null

  /** Legge un testo intero subito (la conferma a voce). */
  fun speakNow(text: String) {
    restart()
    speakNewSentences(text, final = true)
  }

  /** Una domanda nuova: la voce si azzera e i contatori pure. */
  fun restart() {
    stop()
    scope.launch {
      spoken = ""
      cloudBroken = false
    }
  }

  fun stop() {
    // Il silenzio subito, da qualunque filo; la pulizia della coda nel suo. L'epoca cresce per
    // prima: le frasi gia' in coda sul filo della voce, che arrivano dopo, non parlano piu'.
    epoch.incrementAndGet()
    player.stop()
    runCatching { tts?.stop() }
    systemPending.clear()
    cloudPlaying = false
    speakingFlow.value = false
    scope.launch {
      pendingSystem.clear()
      cloudJob?.cancel()
      cloudJob = null
      cloudTasks?.cancel()
      cloudTasks = null
      cloudQueue?.close()
      cloudQueue = null
    }
  }

  private fun cloudFor(choice: TtsEngine, language: String): CloudTts? = if (!cloudAllowed.value) null else when (choice) {
    TtsEngine.SYSTEM -> null
    TtsEngine.GEMINI -> GeminiTts(http, keys)
    TtsEngine.GROQ_EN -> if (language.startsWith("en")) GroqTts(keys) else null
  }

  private fun speakSystem(text: String, asked: Int) {
    if (asked != epoch.get()) return
    val engine = engine()
    if (!ready) {
      pendingSystem += text to asked
      return
    }
    val id = "aria-${utterance++}"
    systemPending += id
    publishSpeaking()
    // Una frase che il motore rifiuta non avra' mai un `onDone`: non resta «in coda».
    if (engine.speak(text, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) {
      systemPending -= id
      publishSpeaking()
    }
  }

  /** Una frase del telefono e' finita (detta, fermata o fallita): D-1. */
  private fun finished(utteranceId: String?) {
    utteranceId?.let { systemPending -= it }
    sign()
    publishSpeaking()
  }

  /**
   * La coda cloud: ogni frase parte da sola (al massimo due in sintesi) e si riproduce nell'ordine
   * in cui e' stata accodata; un errore o un ritardo oltre i quattro secondi manda la frase — e le
   * successive — alla voce del telefono.
   */
  private fun enqueueCloud(cloud: CloudTts, sentence: String, language: String, asked: Int) {
    val queue = cloudQueue ?: Channel<Pair<String, Deferred<TtsAudio?>>>(Channel.UNLIMITED).also { channel ->
      cloudQueue = channel
      cloudTasks = SupervisorJob()
      cloudJob = scope.launch {
        for ((text, deferred) in channel) {
          // Uno stop arrivato mentre questa coda lavorava: niente piu' frasi, nemmeno quelle pronte.
          if (asked != epoch.get()) {
            deferred.cancel()
            break
          }
          if (cloudBroken) {
            deferred.cancel()
            speakSystem(text, asked)
            continue
          }
          val audio = try {
            withTimeoutOrNull(CLOUD_TIMEOUT_MILLIS) { deferred.await() }
          } catch (e: CancellationException) {
            throw e
          } catch (e: Throwable) {
            null
          }
          if (audio == null) {
            // La frase persa la dice il telefono; le prossime pure, senza piu' provare il cloud.
            cloudBroken = true
            deferred.cancel()
            speakSystem(text, asked)
            continue
          }
          // L'attesa della sintesi puo' essere durata: uno stop arrivato intanto vince.
          if (asked != epoch.get()) break
          cloudPlaying = true
          sign()
          publishSpeaking()
          try {
            player.play(audio)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Throwable) {
            // Un file audio che non si riproduce: si passa alla frase dopo.
          } finally {
            cloudPlaying = false
            sign()
            publishSpeaking()
          }
        }
      }
    }
    val started = System.currentTimeMillis()
    val deferred = scope.async(Dispatchers.IO + (cloudTasks ?: SupervisorJob().also { cloudTasks = it })) {
      inFlight.withPermit {
        val audio = cloud.synthesize(sentence, language)
        usage.recordSpeech(cloud.provider, "tts", 0.0, System.currentTimeMillis() - started, if (audio == null) "nessun audio" else null)
        audio
      }
    }
    // Coda senza limite: l'invio non sospende mai, quindi l'ordine e' quello delle frasi.
    queue.trySend(sentence to deferred)
  }

  fun release() {
    stop()
    runCatching { tts?.shutdown() }
  }

  private companion object {
    const val CLOUD_TIMEOUT_MILLIS = 4_000L
  }
}
