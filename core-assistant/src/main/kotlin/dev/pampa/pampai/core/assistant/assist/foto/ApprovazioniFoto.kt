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
 * Li scrive **solo** la risposta al foglio ([salva]). Il ponte chiama [approve] dopo, senza dire di quale modifica parla:
 * se scrivesse anche quello, un sì appena revocato rinascerebbe.
 */
internal class ApprovazioniFoto(private val ricevute: RicevuteFoto, private val db: () -> PampaiDatabase) : AiAssistImageEditApprovals {
  private val regole = RegoleFoto(db)

  override fun isApproved(packageName: String, modelKey: String): Boolean = ricevute.sulDisco {
    val (servizio, modello) = leggi(modelKey) ?: return@sulDisco false
    val regola = regole.regola(packageName)
    !regola.inRevoca && db().modelApprovals().get(packageName, servizio, modello)?.consentRevision == regola.revisioneConsenso
  }

  override fun approve(packageName: String, modelKey: String) = Unit

  override fun revoke(packageName: String, modelKey: String?) = ricevute.sulDisco {
    if (modelKey == null) db().imageEdits().clearPhotoApprovals(packageName)
    else leggi(modelKey)?.let { (servizio, modello) -> db().imageEdits().clearPhotoApproval(packageName, servizio, modello) }
    Unit
  }

  /** Il sì scritto nel foglio per il modello di [piano]: l'ora in cui e' stato salvato, o null se il consenso e' cambiato. */
  fun salva(piano: PianoFoto): Long? = ricevute.sulDisco {
    val d = db()
    var quando: Long? = null
    d.runInTransaction {
      val regola = regole.regola(piano.app)
      if (regola.inRevoca || regola.revisioneConsenso != piano.revisioneConsenso) return@runInTransaction
      val ora = System.currentTimeMillis()
      d.modelApprovals().upsert(AssistModelApprovalEntity(piano.app, servizio(piano.scelta.servizio), piano.scelta.modello, ora, regola.revisioneConsenso))
      quando = ora
    }
    quando
  }

  /** Toglie il sì salvato [quando], e non uno dato dopo. */
  fun togli(piano: PianoFoto, quando: Long) = ricevute.sulDisco {
    db().modelApprovals().revoke(piano.app, servizio(piano.scelta.servizio), piano.scelta.modello, quando)
  }

  /** La chiave del ponte e' `<nome del servizio>|<modello>`: il nome e' quello dato da [ModificaFotoPampai.capabilities]. */
  private fun leggi(modelKey: String): Pair<String, String>? {
    val servizio = ProviderId.entries.firstOrNull { it.label == modelKey.substringBefore('|') } ?: return null
    return servizio(servizio) to modelKey.substringAfter('|')
  }

  private fun servizio(id: ProviderId) = RicevuteFoto.PREFISSO + id.id
}
