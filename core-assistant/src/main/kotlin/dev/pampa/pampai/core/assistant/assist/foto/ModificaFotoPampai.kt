package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditConfirmation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditOutput
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * F12.pampai.27a · Quello che l'ospite dell'engine chiede a PampAI per modificare la foto di un'altra app. Il ponte decide
 * quando chiedere il sì, legge e ricompone la foto, tiene la coda e consegna; qui si dice se si puo', con quale modello, e si
 * invia **una volta sola**, sempre col piano fissato all'accettazione ([PianiFoto]).
 *
 * Un nostro no esce da [prepare], prima che la ricevuta passi a `editing`: non risulta speso niente.
 */
internal class ModificaFotoPampai(
  private val modelli: ModelliFoto,
  private val invio: InvioFoto,
  private val piani: PianiFoto,
  private val conferme: ConfermeFoto,
  private val regole: RegoleFoto,
  private val inRete: () -> Boolean,
  private val rinnova: (RinnovoCatalogo) -> Unit,
) : AiAssistImageEditor {

  /** Cosa si puo' fare adesso per quest'app. Solo dati locali, mai dal filo principale. Se lancia, per il ponte non e' pronta. */
  override fun capabilities(caller: AiAssistCaller): AiAssistImageEditCapabilities {
    val app = caller.packageName
    val (stato, regola) = runBlocking(Dispatchers.IO) { modelli.stato() to regole.regola(app) }
    stato.daRinnovare?.let(rinnova)
    val scelta = stato.scelta
    val rifiuto = when {
      // Una revoca a meta' si finisce prima di un altro sì.
      regola.inRevoca -> ModelliFoto.NON_PRONTO
      stato.rifiuto != null -> stato.rifiuto
      // Le altre app chiedono il sì per ogni modifica che puo' costare: senza un modo di chiederlo non si comincia.
      !NotificheFoto.eTastiera(app) && scelta?.costo != AiAssistImageEdit.CostFree && !conferme.raggiungibile() -> SENZA_AVVISI
      else -> null
    }
    val profilo = scelta?.let { ProfiliFotoR38.di(it.servizio, it.modello) } ?: ProfiloFoto()
    val serie = AiAssistImageEditCapabilities()
    return AiAssistImageEditCapabilities(
      ready = rifiuto == null,
      refusal = rifiuto?.codice,
      reason = rifiuto?.motivo,
      cost = scelta?.costo ?: AiAssistImageEdit.CostUnknown,
      service = scelta?.servizio?.label,
      model = scelta?.modello,
      nativeMask = profilo.mascheraNativa,
      longSide = profilo.latoLungo ?: serie.longSide,
      aspectRatios = profilo.proporzioni,
      perDay = regola.perGiorno,
      spendingCapActive = stato.tettoInDenaro,
    )
  }

  /** R39 · P-113: indirizzo monouso per l'apertura diretta della conferma dall'app in primo piano. */
  override fun confirmUri(packageName: String, opId: String): String = AiAssistImageEdit.newConfirmUri()

  override suspend fun confirm(request: AiAssistImageEditConfirmation): Boolean {
    val piano = piani.vivo(request.caller.packageName, request.opId)
    // Il sì vale per quello che c'e' scritto nel foglio.
    if (piano == null || !piano.scelta.combacia(request.service, request.model, request.cost)) {
      conferme.rifiutaLavoro(request.caller.packageName, request.opId)
      return false
    }
    return conferme.chiedi(piano, request)
  }

  /** L'ultimo controllo, senza rete: limiti, gratuiti, servizio, modello, costo, conti aperti, consenso e connessione. */
  override suspend fun prepare(call: AiAssistImageEditCall): AiAssistError? {
    val piano = piani.vivo(call.caller.packageName, call.opId) ?: return AiAssistError(AiAssistError.Failed)
    val rifiuto = if (!piano.scelta.combacia(call.service, call.model, call.cost)) ModelliFoto.CAMBIATO else modelli.controlla(piano)
    return when {
      rifiuto != null -> rifiuto.errore().error
      // Il segno della partenza si scrive prima di aprire la connessione: senza rete risulterebbe speso, e prenderebbe un
      // posto del giorno.
      !inRete() -> AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonNotSent)
      !piani.controllato(piano, zona = call.maskMode != null) -> AiAssistError(AiAssistError.Cancelled)
      else -> null
    }
  }

  override suspend fun edit(call: AiAssistImageEditCall): AiAssistImageEditOutput {
    val piano = piani.vivo(call.caller.packageName, call.opId) ?: throw AiAssistException(AiAssistError(AiAssistError.Failed))
    // `prompt` e' gia' chiuso nel recinto se il testo non e' fidato: non si rifa' mai da `instruction`.
    val testo = if (call.maskMode == AiAssistImageEdit.MaskComposited) "$SOLO_QUELLO\n\n${call.prompt}" else call.prompt
    val foto = invio.invia(piano, FotoDaInviare(call.image, call.mime, testo, conSelezione = call.maskMode != null, maschera = call.mask))
    val scelta = foto.scelta
    return AiAssistImageEditOutput(foto.bytes, foto.mime, text = null, service = scelta.servizio.label, model = scelta.modello, cost = scelta.costo)
  }

  private fun SceltaFoto.combacia(service: String?, model: String?, cost: String) =
    servizio.label == service && modello == model && costo == cost

  companion object {
    const val MOTIVO_AVVISI = "Attiva le notifiche di PampAI per confermare le modifiche"

    /** Il modello vede solo il ritaglio e non sa dov'e' la zona: la rimette al suo posto il ponte. */
    const val SOLO_QUELLO = "Cambia solo quello che chiede l'istruzione. Lascia il resto identico."

    private val SENZA_AVVISI = RifiutoFoto(AiAssistError.NotReady, MOTIVO_AVVISI)
  }
}
