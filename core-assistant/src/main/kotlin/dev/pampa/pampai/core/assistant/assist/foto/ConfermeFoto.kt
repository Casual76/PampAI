package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditConfirmation
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * La domanda «Modifica» o «Annulla» per una modifica. Nessuna foto e nessuna istruzione: un avviso si vede anche a schermo
 * bloccato.
 *
 * @param gettone casuale, vale una volta sola e muore con l'attesa.
 * @param prezzoUsd la stima da mostrare; null = il prezzo non e' noto.
 * @param perSempre il primo sì a un modello dal prezzo ignoto (H4): se l'utente consente, quel modello non chiede piu'.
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
 */
class ConfermeFoto internal constructor(private val presentatore: PresentatoreFoto, private val approvazioni: ApprovazioniFoto) {
  private class Attesa(val domanda: DomandaFoto, val piano: PianoFoto) {
    val risposta = CompletableDeferred<Boolean>()
  }

  private val attese = ConcurrentHashMap<String, Attesa>()

  internal fun raggiungibile(): Boolean = presentatore.raggiungibile()

  /** Le domande senza risposta, per il foglio che si apre da un avviso. */
  fun inAttesa(gettone: String): DomandaFoto? = attese[gettone]?.domanda

  internal suspend fun chiedi(piano: PianoFoto, richiesta: AiAssistImageEditConfirmation): Boolean {
    val scelta = piano.scelta
    val attesa = Attesa(DomandaFoto(
      gettone = AiAssistImageEdit.newOpId(), app = piano.app, nomeApp = richiesta.caller.label, opId = piano.opId,
      servizio = scelta.servizio.label, modello = scelta.modello, prezzoUsd = scelta.prezzoUsd, perSempre = richiesta.unknownPriceFirstTime,
    ), piano)
    attese[attesa.domanda.gettone] = attesa
    try {
      return presentatore.raggiungibile() && presentatore.mostra(attesa.domanda) && attesa.risposta.await()
    } finally {
      attese.remove(attesa.domanda.gettone)
      attesa.risposta.cancel()
      presentatore.ritira(attesa.domanda)
    }
  }

  /**
   * La risposta dell'utente. Vero se e' arrivata in tempo ed e' quella che vale.
   *
   * Il sì «per sempre» si salva **prima** di far partire la modifica: se non si salva vale come un no, e se intanto
   * l'attesa e' finita si toglie di nuovo.
   */
  suspend fun rispondi(gettone: String, si: Boolean): Boolean = withContext(NonCancellable + Dispatchers.IO) {
    val attesa = attese.remove(gettone) ?: return@withContext false
    if (!si || !attesa.domanda.perSempre) return@withContext attesa.risposta.complete(si)
    val quando = try { approvazioni.salva(attesa.piano) } catch (_: Exception) { null }
    val inTempo = attesa.risposta.complete(quando != null)
    if (quando != null && !inTempo) approvazioni.togli(attesa.piano, quando)
    quando != null && inTempo
  }
}
