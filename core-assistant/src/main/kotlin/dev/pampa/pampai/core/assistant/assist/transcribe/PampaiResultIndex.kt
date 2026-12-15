package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultIndex
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRecord
import dev.pampa.pampai.core.assistant.db.AssistResultEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase

/**
 * F12.pampai.5a · L'indice durevole dei risultati `edit` e `transcript` (`AiAssistResultIndex`, P-31a) sopra Room
 * (`assist_results`). Lo stesso registro (`AiAssistResults.registry(context, indice)`) va all'ospite e a
 * `PampaiResultProvider`. DAO bloccanti, mai dal filo principale; prima che i dati siano usabili fallisce chiuso.
 */
class PampaiResultIndex(
  private val db: () -> PampaiDatabase,
  private val usable: () -> Boolean = { true },
) : AiAssistResultIndex {

  private fun dao() = check(usable()) { "dati di PampAI non pronti" }.let { db().assistResults() }

  override fun get(id: String): AiAssistResultRecord? = dao().get(id)?.record()

  override fun put(record: AiAssistResultRecord) = dao().upsert(record.entity())

  override fun remove(id: String) = dao().delete(id)

  override fun all(): List<AiAssistResultRecord> = dao().all().map { it.record() }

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
