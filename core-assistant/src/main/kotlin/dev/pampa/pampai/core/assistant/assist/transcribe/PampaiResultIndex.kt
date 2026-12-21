package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultIndex
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRecord
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.db.AssistResultEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase

/**
 * F12.pampai.5a · L'indice durevole dei risultati `edit` e `transcript` (`AiAssistResultIndex`, P-31a) sopra Room
 * (`assist_results`). Lo stesso registro (`AiAssistResults.registry(context, indice)`) va all'ospite e a
 * `PampaiResultProvider`. DAO bloccanti, mai dal filo principale; prima che i dati siano usabili fallisce chiuso.
 *
 * F12.pampai.27a · Il provider serve quello che c'e' qui senza guardare le ricevute delle foto. Quindi una copia che l'app ha
 * scartato, o che un'app in revoca non deve piu' avere, **qui non si riprende e non entra**: il suo indirizzo e' gia' in
 * giro. Le trascrizioni seguono le loro regole.
 */
class PampaiResultIndex(
  private val db: () -> PampaiDatabase,
  private val usable: () -> Boolean = { true },
) : AiAssistResultIndex {

  private fun pronto() = check(usable()) { "dati di PampAI non pronti" }.let { db() }
  private fun dao() = pronto().assistResults()

  override fun get(id: String): AiAssistResultRecord? = dao().get(id)?.record()

  /**
   * Una foto di un'app in revoca non si scrive: il ponte la vede come un indice rotto e chiude senza dare l'indirizzo. Nella
   * stessa transazione, cosi' una revoca comincia o prima o dopo.
   */
  override fun put(record: AiAssistResultRecord) {
    val d = pronto()
    d.runInTransaction {
      check(record.kind != AiAssistResult.KindEdit || d.imageEdits().policy(record.packageName)?.revoking != true) { "app in revoca" }
      d.assistResults().upsert(record.entity())
    }
  }

  override fun remove(id: String) = dao().delete(id)

  /**
   * Prima toglie le foto che nessuno deve piu' leggere: senza voce, il registro toglie anche il file. Se le ricevute non si
   * leggono non si toglie niente, perche' le foto sono pagate, ma tornano col permesso scaduto: lo rinnova lo stato, che la
   * ricevuta la legge.
   */
  override fun all(): List<AiAssistResultRecord> {
    val d = pronto()
    val controllate = try {
      d.imageEdits().deleteDiscardedResults(RicevuteFoto.SCARTI)
      true
    } catch (_: Exception) {
      false
    }
    return d.assistResults().all().map { it.record() }
      .map { if (controllate || it.kind != AiAssistResult.KindEdit) it else it.copy(grantUntilMillis = 0) }
  }

  private fun AssistResultEntity.record() = AiAssistResultRecord(
    id = id, packageName = packageName, uid = uid, kind = kind, mime = mime, file = file, bytes = bytes, sha256 = sha256,
    mode = mode, createdAtMillis = createdAtMillis, expiresAtMillis = expiresAtMillis, grantUntilMillis = grantUntilMillis,
    opId = opId, name = name, need = need,
  )

  private fun AiAssistResultRecord.entity() = AssistResultEntity(
    id = id, packageName = packageName, uid = uid, kind = kind, mime = mime, file = file, bytes = bytes, sha256 = sha256,
    mode = mode, createdAtMillis = createdAtMillis, expiresAtMillis = expiresAtMillis, grantUntilMillis = grantUntilMillis,
    opId = opId, name = name, need = need,
  )
}
