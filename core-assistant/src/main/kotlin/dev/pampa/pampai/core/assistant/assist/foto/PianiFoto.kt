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
 *
 * Accanto al piano sta anche il sì permanente letto nel suo foglio e non ancora scritto ([siPerSempre]): se la modifica si
 * chiude se ne va con lei.
 */
internal class PianiFoto(private val ricevute: RicevuteFoto, private val modelli: ModelliFoto) : AiAssistImageEditReceipts by ricevute {
  private class Viva(val piano: PianoFoto, val perSempre: Boolean = false)

  private val vivi = ConcurrentHashMap<Pair<String, String>, Viva>()

  override fun put(receipt: AiAssistImageEditReceipt) {
    val lavoro = receipt.packageName to receipt.opId
    if (receipt.state != AiAssistImageEdit.StateAccepted) {
      if (receipt.finished) vivi.remove(lavoro)
      return ricevute.put(receipt)
    }
    // Se il ponte non ha letto le ricevute ci si ferma subito, prima di fare il piano. I limiti li riconta il deposito.
    check(ricevute.inPari) { "ricevute delle foto non riconciliate" }
    val piano = runBlocking(Dispatchers.IO) { modelli.piano(receipt.packageName, receipt.opId, receipt.key, conSelezione = false) }
    ricevute.put(receipt)
    vivi[lavoro] = Viva(piano)
  }

  /** Il piano di una modifica viva, o null. */
  fun vivo(app: String, opId: String): PianoFoto? = vivi[app to opId]?.piano

  /** [piano] ha passato l'ultimo controllo, con o senza una [zona]. Falso se la modifica intanto si e' chiusa. */
  fun controllato(piano: PianoFoto, zona: Boolean): Boolean = cambia(piano) { Viva(piano.conZona(zona), it.perSempre) }

  /** L'utente ha consentito una volta per tutte nel foglio di [piano]. Se la modifica intanto si e' chiusa non resta niente. */
  fun siPerSempre(piano: PianoFoto) { cambia(piano) { Viva(piano, perSempre = true) } }

  /** Prende, una volta sola, un sì permanente di [app] per [modello] (la chiave del ponte) letto in una modifica ancora viva. */
  fun prendiSi(app: String, modello: String): PianoFoto? {
    for ((lavoro, viva) in vivi) {
      if (viva.di(app, modello) && viva.perSempre && vivi.replace(lavoro, viva, Viva(viva.piano))) return viva.piano
    }
    return null
  }

  /** Toglie i sì permanenti non ancora scritti di [app] per [modello], o per tutti i modelli se e' null. */
  fun dimenticaSi(app: String, modello: String?) {
    vivi.keys.forEach { lavoro -> vivi.computeIfPresent(lavoro) { _, viva -> if (viva.di(app, modello)) Viva(viva.piano) else viva } }
  }

  private fun Viva.di(app: String, modello: String?) =
    piano.app == app && (modello == null || modello == "${piano.scelta.servizio.label}|${piano.scelta.modello}")

  /** Falso se [piano] non e' piu' quello vivo. */
  private fun cambia(piano: PianoFoto, nuova: (Viva) -> Viva): Boolean {
    var fatto = false
    vivi.computeIfPresent(piano.app to piano.opId) { _, viva -> if (viva.piano === piano) nuova(viva).also { fatto = true } else viva }
    return fatto
  }
}
