package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditApprovals
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.AssistModelApprovalEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase

/**
 * F12.pampai.27a · I sì della tastiera ai modelli dal prezzo ignoto (H4), per app, servizio e modello. Stanno in
 * `assist_model_approvals` accanto a quelli di Notes, col servizio scritto `foto/<servizio>`, e valgono solo con la revisione
 * del consenso che avevano: una revoca li spegne anche se la pulizia non e' ancora passata.
 *
 * **Un sì vale da quando il ponte dice di averlo ricevuto** ([approve]), e allora resta anche se poi la modifica si ferma per
 * la rete o per altro: la persona ha detto sì a quel modello. Se l'attesa scade mentre l'utente tocca, o PampAI muore li', non
 * resta niente e si richiede. Il ponte non dice di quale modifica parla (P-128, R40): vale il sì letto nel foglio di una
 * modifica **ancora viva** ([PianiFoto.siPerSempre]), una volta sola e con la revisione che aveva.
 */
internal class ApprovazioniFoto(
  private val ricevute: RicevuteFoto,
  private val piani: PianiFoto,
  private val db: () -> PampaiDatabase,
) : AiAssistImageEditApprovals {
  private val regole = RegoleFoto(db)

  /** Prendere un sì e scriverlo e' un passo solo: una revoca viene o prima, e non c'e' piu' niente da scrivere, o dopo, e lo toglie. */
  private val turno = Any()

  override fun isApproved(packageName: String, modelKey: String): Boolean = ricevute.sulDisco {
    val (servizio, modello) = leggi(modelKey) ?: return@sulDisco false
    val regola = regole.regola(packageName)
    !regola.inRevoca && db().modelApprovals().get(packageName, servizio, modello)?.consentRevision == regola.revisioneConsenso
  }

  override fun approve(packageName: String, modelKey: String) {
    synchronized(turno) { piani.prendiSi(packageName, modelKey)?.let(::salva) }
  }

  override fun revoke(packageName: String, modelKey: String?) {
    synchronized(turno) {
      piani.dimenticaSi(packageName, modelKey)
      ricevute.sulDisco {
        if (modelKey == null) db().imageEdits().clearPhotoApprovals(packageName)
        else leggi(modelKey)?.let { (servizio, modello) -> db().imageEdits().clearPhotoApproval(packageName, servizio, modello) }
      }
    }
  }

  /** Se il consenso e' cambiato da quando la modifica e' stata presa non si salva niente. */
  private fun salva(piano: PianoFoto) = ricevute.sulDisco {
    val d = db()
    d.runInTransaction {
      val regola = regole.regola(piano.app)
      if (regola.inRevoca || regola.revisioneConsenso != piano.revisioneConsenso) return@runInTransaction
      d.modelApprovals().upsert(AssistModelApprovalEntity(piano.app, servizio(piano.scelta.servizio), piano.scelta.modello,
        System.currentTimeMillis(), regola.revisioneConsenso))
    }
  }

  /** La chiave del ponte e' `<nome del servizio>|<modello>`: il nome e' quello dato da [ModificaFotoPampai.capabilities]. */
  private fun leggi(modelKey: String): Pair<String, String>? {
    val servizio = ProviderId.entries.firstOrNull { it.label == modelKey.substringBefore('|') } ?: return null
    return servizio(servizio) to modelKey.substringAfter('|')
  }

  private fun servizio(id: ProviderId) = RicevuteFoto.PREFISSO + id.id
}
