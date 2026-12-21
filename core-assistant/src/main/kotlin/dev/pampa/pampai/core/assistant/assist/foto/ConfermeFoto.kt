package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditConfirmation
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * La domanda «Modifica» o «Annulla» per una modifica. Nessuna foto e nessuna istruzione: un avviso si vede anche a schermo
 * bloccato.
 *
 * @param gettone casuale, vale una volta sola e muore con l'attesa.
 * @param prezzoUsd la stima da mostrare; zero se gratuita, null = il prezzo non e' noto.
 * @param perSempre il primo sì a un modello dal prezzo ignoto (H4): se l'utente consente, quel modello non chiede piu'.
 * @param sfondo la richiesta e' arrivata in secondo piano (`origin == background`): nessun percorso diretto P-113.
 */
class DomandaFoto internal constructor(
  val gettone: String,
  val app: String,
  val nomeApp: String,
  val opId: String,
  val servizio: String,
  val modello: String,
  val prezzoUsd: Double?,
  val perSempre: Boolean,
  val sfondo: Boolean = false,
) {
  override fun toString() = "DomandaFoto(app=$app, perSempre=$perSempre)"
}

/** Chi mostra la domanda: il foglio e l'avviso della tappa 4. Nessuno dei due metodi decide niente. */
interface PresentatoreFoto {
  /** C'e' un modo di chiedere il sì adesso? Falso: una modifica che lo vuole non si comincia. */
  fun raggiungibile(): Boolean

  /** Mostra la domanda; falso se non ci riesce. La risposta arriva con [ConfermeFoto.rispondi]. */
  fun mostra(domanda: DomandaFoto): Boolean

  /** L'attesa e' finita, comunque sia andata: via il foglio e l'avviso. */
  fun ritira(domanda: DomandaFoto)
}

/**
 * F12.pampai.27a · Le attese del sì. **Vale solo una risposta esplicita**, data in tempo e al gettone di quella domanda:
 * scadenza, revoca, annullamento e chiusura di PampAI tolgono l'attesa, e una risposta dopo non trova piu' niente. Quanto
 * si aspetta lo decide il ponte (120 secondi), che annulla [chiedi].
 *
 * **Corsa R39 P-113:** `AiAssistImageEditHost` manda `TYPE_CONFIRM` con `confirmUri` un istante **prima** di chiamare
 * `editor.confirm(request)`. L'attivita' aperta da Gallery puo' chiamare `claimConfirmation` prima che [chiedi] abbia
 * inserito la [DomandaFoto]: [reclamaFinestra] e [attendiPerLavoro] agganciano l'attesa senza perdere la corsa ne'
 * richiamare `claimConfirmation`.
 */
class ConfermeFoto internal constructor(
  private val presentatore: PresentatoreFoto,
  private val piani: PianiFoto?,
) {
  constructor(presentatore: PresentatoreFoto) : this(presentatore, null)

  private class Attesa(val domanda: DomandaFoto) {
    val risposta = CompletableDeferred<Boolean>()
    var chiusa: Boolean = false
    var inMostra: Boolean = false
    var mostrata: Boolean = false
    var ritirata: Boolean = false
  }

  private val attese = ConcurrentHashMap<String, Attesa>()
  private val stato = MutableStateFlow<Map<String, DomandaFoto>>(emptyMap())
  private val reclamate = ConcurrentHashMap.newKeySet<Pair<String, String>>()
  /** Segnala che un lavoro `(app, opId)` (o tutta `app` se `opId == null`) si e' chiuso prima di entrare in [attese]. */
  private val chiusure = MutableSharedFlow<Pair<String, String?>>(extraBufferCapacity = 32)

  /** Tutte le domande ancora in attesa, per gettone: le finestre lo osservano per chiudersi da sole. */
  val attive: StateFlow<Map<String, DomandaFoto>> = stato.asStateFlow()

  internal fun raggiungibile(): Boolean = presentatore.raggiungibile()

  /** La domanda in attesa con quel [gettone], o null se non c'e' piu'. */
  fun inAttesa(gettone: String): DomandaFoto? = attese[gettone]?.domanda

  /** La domanda in attesa per `(app, opId)`, per la porta esterna P-113 dopo `claimConfirmation`. */
  fun inAttesaPerLavoro(app: String, opId: String): DomandaFoto? =
    attese.values.firstOrNull { it.domanda.app == app && it.domanda.opId == opId }?.domanda

  /** Segna che la porta P-113 ha gia' reclamato la finestra per `(app, opId)`: evita una doppia Activity interna. */
  fun reclamaFinestra(app: String, opId: String) {
    reclamate.add(app to opId)
  }

  fun liberaFinestra(app: String, opId: String) {
    reclamate.remove(app to opId)
  }

  fun eReclamata(app: String, opId: String): Boolean = (app to opId) in reclamate

  /**
   * Aggancio senza corsa dopo `claimConfirmation(app, uri)`: restituisce la [DomandaFoto] appena entra in [attese], o
   * null se la modifica si chiude o scade [timeoutMillis].
   */
  suspend fun attendiPerLavoro(
    app: String,
    opId: String,
    timeoutMillis: Long = ATTESA_AGGANCIO_MILLIS,
  ): DomandaFoto? {
    inAttesaPerLavoro(app, opId)?.let { return it }
    return withTimeoutOrNull(timeoutMillis) {
      val arrivata = CompletableDeferred<DomandaFoto?>()
      coroutineScope {
        val osservaArrivo = launch(start = CoroutineStart.UNDISPATCHED) {
          val trovata = stato.mapNotNull { mappa -> mappa.values.firstOrNull { it.app == app && it.opId == opId } }.first()
          arrivata.complete(trovata)
        }
        val osservaChiusura = launch(start = CoroutineStart.UNDISPATCHED) {
          chiusure.filter { (a, op) -> a == app && (op == null || op == opId) }.first()
          arrivata.complete(null)
        }
        // Ricontrolla dopo aver sottoscritto entrambi i flussi, per chiudere ogni finestra di corsa.
        inAttesaPerLavoro(app, opId)?.let { arrivata.complete(it) }
        try {
          arrivata.await()
        } finally {
          osservaArrivo.cancel()
          osservaChiusura.cancel()
        }
      }
    }
  }

  /** Segnala che `(app, opId)` e' stata chiusa prima di arrivare a [chiedi], svegliando un eventuale [attendiPerLavoro]. */
  internal fun rifiutaLavoro(app: String, opId: String) {
    reclamate.remove(app to opId)
    chiusure.tryEmit(app to opId)
  }

  internal suspend fun chiedi(piano: PianoFoto, richiesta: AiAssistImageEditConfirmation): Boolean {
    val scelta = piano.scelta
    return chiedi(
      app = piano.app,
      nomeApp = richiesta.caller.label,
      opId = piano.opId,
      servizio = scelta.servizio.label,
      modello = scelta.modello,
      prezzoUsd = scelta.prezzoUsd,
      perSempre = richiesta.unknownPriceFirstTime,
      sfondo = richiesta.background,
      onPerSempre = { piani?.siPerSempre(piano) },
    )
  }

  suspend fun chiedi(
    app: String,
    nomeApp: String,
    opId: String,
    servizio: String,
    modello: String,
    prezzoUsd: Double?,
    perSempre: Boolean,
    sfondo: Boolean = false,
    onPerSempre: () -> Unit = {},
  ): Boolean {
    val domanda = DomandaFoto(
      gettone = AiAssistImageEdit.newOpId(),
      app = app,
      nomeApp = nomeApp,
      opId = opId,
      servizio = servizio,
      modello = modello,
      prezzoUsd = prezzoUsd,
      perSempre = perSempre,
      sfondo = sfondo,
    )
    val attesa = Attesa(domanda)
    attese[domanda.gettone] = attesa
    stato.update { it + (domanda.gettone to domanda) }
    try {
      if (!presentatore.raggiungibile()) return false
      val puoMostrare = synchronized(attesa) {
        if (attesa.chiusa) {
          false
        } else {
          attesa.inMostra = true
          true
        }
      }
      if (!puoMostrare) return false
      val ok = try {
        presentatore.mostra(domanda)
      } finally {
        val ritiraSubito = synchronized(attesa) {
          attesa.inMostra = false
          attesa.mostrata = true
          if (attesa.chiusa && !attesa.ritirata) {
            attesa.ritirata = true
            true
          } else {
            false
          }
        }
        if (ritiraSubito) presentatore.ritira(domanda)
      }
      val si = ok && attesa.risposta.await()
      if (si && domanda.perSempre) onPerSempre()
      return si
    } finally {
      attese.remove(domanda.gettone)
      stato.update { it - domanda.gettone }
      reclamate.remove(app to opId)
      attesa.risposta.cancel()
      chiusure.tryEmit(app to opId)
      val daRitirare = synchronized(attesa) {
        attesa.chiusa = true
        if (attesa.mostrata && !attesa.ritirata) {
          attesa.ritirata = true
          true
        } else {
          false
        }
      }
      if (daRitirare) presentatore.ritira(domanda)
    }
  }

  /**
   * La risposta dell'utente, anche dal filo principale: qui non si tocca il disco. Vero se c'era ancora una domanda a cui
   * darla. Il sì «per sempre» lo scrive [ApprovazioniFoto], quando il ponte conferma di averlo ricevuto.
   */
  fun rispondi(gettone: String, si: Boolean): Boolean {
    val attesa = attese.remove(gettone) ?: return false
    stato.update { it - gettone }
    return attesa.risposta.complete(si)
  }

  /**
   * Revoca o blocco di [app]: chiude subito tutte le conferme aperte di quell'app con «no», ritira gli avvisi e
   * sveglia eventuali finestre P-113 in aggancio, così nessuna finestra aperta puo' piu' confermare.
   */
  fun chiudiPerApp(app: String) {
    reclamate.removeIf { it.first == app }
    chiusure.tryEmit(app to null)
    val chiuse = attese.values.filter { it.domanda.app == app }
    chiuse.forEach { attesa ->
      val gettone = attesa.domanda.gettone
      attese.remove(gettone)
      stato.update { it - gettone }
      attesa.risposta.complete(false)
      val daRitirare = synchronized(attesa) {
        attesa.chiusa = true
        if (attesa.mostrata && !attesa.inMostra && !attesa.ritirata) {
          attesa.ritirata = true
          true
        } else {
          false
        }
      }
      if (daRitirare) presentatore.ritira(attesa.domanda)
    }
  }

  companion object {
    internal const val ATTESA_AGGANCIO_MILLIS = 3_000L
  }
}
