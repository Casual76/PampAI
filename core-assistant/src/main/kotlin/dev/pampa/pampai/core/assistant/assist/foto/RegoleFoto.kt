package dev.pampa.pampai.core.assistant.assist.foto

import dev.pampa.pampai.core.assistant.db.ImageEditPolicyEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase

/**
 * F12.pampai.27a · Le regole della modifica delle foto per app (`assist_image_edit_policy`): il tetto in 24 ore, la
 * revisione del consenso e la revoca in corso. Bloccante, mai dal filo principale.
 *
 * Una revoca ha due tempi. [cominciaRevoca] chiude la porta in una sola transazione: da li' nessuna ricevuta avanza,
 * nessuna prenotazione si fa e nessun trasporto parte. [finisciRevoca] la riapre solo quando chi revoca ha salvato il no
 * e ripulito, e non c'e' piu' una modifica viva di quell'app. Se il processo muore nel mezzo la porta resta chiusa, e
 * [revocheDaFinire] dice quali app completare all'avvio.
 */
class RegoleFoto(private val db: () -> PampaiDatabase) {
  data class Regola(val perGiorno: Int = PER_GIORNO, val revisioneConsenso: Long = 0, val inRevoca: Boolean = false)

  fun regola(app: String): Regola = leggi(app).let { Regola(it.perDay, it.consentRevision, it.revoking) }

  /** Il tetto in 24 ore di [app] (positivo). Non tocca consenso e revoca. */
  fun cambiaPerGiorno(app: String, quante: Int) {
    require(quante > 0) { "il tetto delle foto dev'essere positivo" }
    val d = db()
    d.runInTransaction { d.imageEdits().upsert(leggi(app).copy(perDay = quante)) }
  }

  /**
   * Alza la revisione, segna la revoca, toglie i sì per modello delle foto e rilascia **per sempre** le modifiche gia'
   * concluse. Una copia in ritardo puo' entrare nell'indice anche a revoca finita e con un sì nuovo: non torna lo stesso.
   * Quelle che si chiudono mentre la revoca dura le segna [RicevuteFoto.put]. Ritorna la revisione nuova.
   */
  fun cominciaRevoca(app: String): Long {
    val d = db()
    var revisione = 0L
    d.runInTransaction {
      val vecchia = leggi(app)
      revisione = Math.addExact(vecchia.consentRevision, 1)
      d.imageEdits().upsert(vecchia.copy(consentRevision = revisione, revoking = true))
      d.imageEdits().clearPhotoApprovals(app)
      d.imageEdits().releaseConcluded(app)
    }
    return revisione
  }

  /**
   * Riapre la porta. Falso se c'e' stata un'altra revoca dopo [revisione], o se una modifica di [app] e' ancora viva.
   */
  fun finisciRevoca(app: String, revisione: Long): Boolean {
    val d = db()
    var finita = false
    d.runInTransaction {
      val adesso = leggi(app)
      if (adesso.consentRevision != revisione || d.imageEdits().liveReceipts(app) > 0) return@runInTransaction
      if (adesso.revoking) d.imageEdits().upsert(adesso.copy(revoking = false))
      finita = true
    }
    return finita
  }

  /** Le app con una revoca cominciata e mai finita. */
  fun revocheDaFinire(): List<String> = db().imageEdits().revoking()

  private fun leggi(app: String): ImageEditPolicyEntity {
    require(app.isNotBlank())
    return db().imageEdits().policy(app) ?: ImageEditPolicyEntity(app)
  }

  companion object {
    const val PER_GIORNO = 30
  }
}
