package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditReceipts
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * F12.pampai.27a · Le ricevute come le vede il ponte, e accanto il **piano** di ogni modifica viva.
 *
 * Il piano si fissa mentre si scrive `accepted`, prima di leggere la foto: da li' in poi si chiede il sì, si controlla e si
 * invia quella scelta, anche se intanto l'utente ne tocca un'altra e torna indietro. Sta solo in memoria e se ne va quando la
 * ricevuta si chiude: dopo la morte di PampAI non c'e' niente da riprendere.
 */
internal class PianiFoto(private val ricevute: RicevuteFoto, private val modelli: ModelliFoto) : AiAssistImageEditReceipts by ricevute {
  private val vivi = ConcurrentHashMap<Pair<String, String>, PianoFoto>()

  override fun put(receipt: AiAssistImageEditReceipt) {
    val lavoro = receipt.packageName to receipt.opId
    if (receipt.state != AiAssistImageEdit.StateAccepted) {
      if (receipt.finished) vivi.remove(lavoro)
      return ricevute.put(receipt)
    }
    // Il ponte ha appena contato i limiti al minuto e al giorno: se non ha letto le ricevute li ha contati su una lista vuota.
    check(ricevute.inPari) { "ricevute delle foto non riconciliate" }
    val piano = runBlocking(Dispatchers.IO) { modelli.piano(receipt.packageName, receipt.opId, receipt.key, conSelezione = false) }
    ricevute.put(receipt)
    vivi[lavoro] = piano
  }

  /** Il piano di una modifica viva, o null. */
  fun vivo(app: String, opId: String): PianoFoto? = vivi[app to opId]

  /** [piano] ha passato l'ultimo controllo, con o senza una [zona]. Falso se la modifica intanto si e' chiusa. */
  fun controllato(piano: PianoFoto, zona: Boolean): Boolean = vivi.replace(piano.app to piano.opId, piano, piano.conZona(zona))
}
