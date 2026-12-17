package dev.pampa.pampai.core.assistant.service

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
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
 * in corso e gli avvisi spenti (`MainActivity.onStop`). Una volta vista finisce alla prossima uscita, qualunque sia. Vive in
 * memoria: se Android chiude l'app non torna. Nel DataStore restano la risposta data e quante volte si è vista.
 */
@Singleton
class AlertsOffer @Inject constructor(
  @ApplicationContext private val context: Context,
  private val store: PampaiSettingsStore,
) {
  data class Row(val seen: Boolean = false)

  private val current = MutableStateFlow<Row?>(null)

  /** Segue anche un «No» o «Notifiche delle risposte» cambiati mentre la riga è a schermo. */
  val row: Flow<Row?> = combine(current, store.settings) { row, settings -> row?.takeIf { settings.wantsOffer } }.distinctUntilChanged()

  private val PampaiSettings.wantsOffer get() = replyNotifications && alertsAnswer == null

  /** Si è usciti da PampAI. Una riga già vista finisce: ignorarla non è un no. Ne nasce una solo se Aria sta rispondendo. */
  suspend fun left(answering: Boolean) {
    val settings = store.settings.first()
    val offer = answering && !AssistantNotifications.delivered(context) && settings.wantsOffer && settings.alertsOffers < MAX_OFFERS
    current.update { row -> if (offer) Row() else row?.takeUnless { it.seen } }
  }

  /** Con gli avvisi accesi in Android non c'è più niente da chiedere. */
  fun refresh() {
    if (AssistantNotifications.delivered(context)) current.value = null
  }

  /** La riga è sotto gli occhi. La prima volta si conta. */
  suspend fun seen() {
    if (current.getAndUpdate { it?.copy(seen = true) }?.seen == false) store.countAlertsOffer()
  }

  companion object {
    /** Una volta, e al massimo un'altra se la prima è stata ignorata. */
    const val MAX_OFFERS = 2
  }
}
