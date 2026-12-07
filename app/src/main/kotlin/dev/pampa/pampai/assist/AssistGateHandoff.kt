package dev.pampa.pampai.assist

import android.os.SystemClock
import java.util.UUID

/**
 * F12.pampai.4b · L1 (C10/K10) · Il biglietto una tantum fra l'Activity di passaggio e `MainActivity`.
 *
 * `MainActivity` e' esportata: chiunque puo' aprirla con gli extra di una chat. Solo [AssistGateActivity], che ha
 * verificato chi chiama (dal sistema), la firma e la chat (`AiAssistChatLink.resolve`), rilascia un biglietto ([issue]):
 * un `UUID` a caso, in memoria in questo processo, valido [VALID_MILLIS] e **una volta sola** ([claim]). `MainActivity`
 * apre la chat solo col biglietto, e solo quella del biglietto; altrimenti la home. Niente nei log.
 */
internal object AssistGateHandoff {
  /** Una chat da aprire, verificata dall'Activity di passaggio. */
  data class Ticket(val chatId: String, val app: String)

  /** Quanto vale un biglietto: il passaggio apre `MainActivity` subito. */
  const val VALID_MILLIS = 30_000L
  private const val MAX_TICKETS = 16

  private class Issued(val ticket: Ticket, val atMillis: Long)

  private val issued = LinkedHashMap<String, Issued>()

  /** L'orologio dei biglietti (monotono; le prove lo cambiano). */
  @Volatile internal var clock: () -> Long = { SystemClock.elapsedRealtime() }

  /** Un biglietto nuovo per la chat [chatId] di [app]. */
  fun issue(chatId: String, app: String): String {
    val token = UUID.randomUUID().toString()
    synchronized(issued) {
      val now = clock()
      issued.values.removeAll { now - it.atMillis > VALID_MILLIS }
      issued[token] = Issued(Ticket(chatId, app), now)
      while (issued.size > MAX_TICKETS) issued.remove(issued.keys.first())
    }
    return token
  }

  /** La chat del biglietto [token], una volta sola e solo se non e' scaduto; null altrimenti. */
  fun claim(token: String?): Ticket? {
    if (token.isNullOrBlank()) return null
    val found = synchronized(issued) { issued.remove(token) } ?: return null
    val age = clock() - found.atMillis
    return found.ticket.takeIf { age in 0..VALID_MILLIS }
  }
}
