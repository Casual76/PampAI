package dev.pampa.pampai.core.assistant.service

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.pampa.pampai.core.assistant.runtime.PageId
import dev.pampa.pampai.core.assistant.settings.AlertsAnswer
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/**
 * F12.pampai.6d · La riga in chat «Vuoi che ti avvisi quando ho finito?». Nasce quando si esce da PampAI con una risposta
 * in corso e le notifiche spente (`MainActivity.onStop`), e si legge al ritorno. Vive in memoria: se Android chiude
 * l'app non torna. Nel DataStore restano la risposta data e quante volte si è vista.
 */
@Singleton
class AlertsOffer @Inject constructor(
  @ApplicationContext private val context: Context,
  private val store: PampaiSettingsStore,
) {
  /** [page] e [turn] sono la chat e il turno in cui la riga si è vista. Null: ancora da vedere, va nella chat aperta. */
  data class Row(val page: PageId? = null, val turn: String? = null)

  private val current = MutableStateFlow<Row?>(null)
  private val allowed = MutableStateFlow(AssistantNotifications.allowed(context))

  /** Segue anche un permesso, un «No» o «Notifiche delle risposte» cambiati mentre la riga è a schermo. */
  val row: Flow<Row?> = combine(current, allowed, store.settings) { row, on, settings ->
    row?.takeIf { !on && settings.wantsOffer }
  }.distinctUntilChanged()

  private val PampaiSettings.wantsOffer get() = replyNotifications && alertsAnswer == null

  /** Si è usciti da PampAI con una risposta in corso. */
  suspend fun left() {
    refresh()
    if (allowed.value) return
    val settings = store.settings.first()
    if (settings.wantsOffer && settings.alertsOffers < MAX_OFFERS) current.compareAndSet(null, Row())
  }

  /** Rilegge lo stato vero da Android. Vero se le notifiche si sono appena accese. */
  fun refresh(): Boolean {
    val on = AssistantNotifications.allowed(context)
    if (on) current.value = null
    return !allowed.getAndUpdate { on } && on
  }

  /** La riga è sotto gli occhi: da qui appartiene a quella chat, e la prima volta si conta. */
  suspend fun seen(page: PageId, turn: String) {
    var first = false
    current.update { row ->
      first = row != null && row.page == null
      row?.copy(page = row.page ?: page, turn = turn)
    }
    if (first) store.countAlertsOffer()
  }

  /** La chat aperta è [page]. Una riga già vista in un'altra chat finisce: ignorarla non è un no. */
  fun opened(page: PageId) = current.update { row ->
    val seen = row?.page ?: return@update row
    if (seen.isSame(page) || page.bornAs != null && page.bornAs == seen.key) row.copy(page = page) else null
  }

  suspend fun answer(answer: AlertsAnswer) {
    current.value = null
    store.setAlertsAnswer(answer)
  }

  companion object {
    /** Una volta, e al massimo un'altra se la prima è stata ignorata. */
    const val MAX_OFFERS = 2
  }
}
