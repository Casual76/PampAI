package dev.pampa.pampai.assist

/**
 * F12.pampai.4b · L1 (scheletro: prove rosse) · Il biglietto una tantum che l'Activity di passaggio consegna a
 * `MainActivity` per aprire una chat dei file.
 */
internal object AssistGateHandoff {
  /** Una chat da aprire, verificata dall'Activity di passaggio. */
  data class Ticket(val chatId: String, val app: String)

  @Volatile internal var clock: () -> Long = { android.os.SystemClock.elapsedRealtime() }

  fun issue(chatId: String, app: String): String = java.util.UUID.randomUUID().toString()

  fun claim(token: String?): Ticket? = null
}
