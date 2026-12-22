package dev.pampa.pampai

import android.content.Intent
import android.os.BadParcelableException
import android.os.Bundle
import dev.pampa.pampai.assist.AssistTestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · C10: l'Activity di passaggio dell'assistenza riporta PampAI alla home (`Target.Home`) anche quando
 * davanti c'e' Profilo, Impostazioni, Memoria o Consumi. [MainActivity.entryOf] legge [MainActivity.EXTRA_HOME], lo toglie
 * dall'intent (una rotazione non lo ripete) e ne fa una richiesta che apre solo la home.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class MainEntryTest {

  @Test fun newTaskAndLiveTask() {
    val task = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle())
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    task.created(MainActivity.entryOf(launcher))
    assertTrue(task.pending.value?.newChat == true)
    task.consume(task.pending.value!!.stamp)
    task.created(MainActivity.entryOf(launcher))
    assertNull(task.pending.value)
    task.accept(MainActivity.entryOf(launcher))
    assertNull(task.pending.value)
    val reopened = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle())
    reopened.created(MainActivity.entryOf(launcher))
    assertTrue(reopened.pending.value?.newChat == true)
  }

  @Test fun notificationTargetWinsOnLaunch() {
    val task = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle())
    val intent = Intent(Intent.ACTION_MAIN).putExtra(
      dev.pampa.pampai.core.assistant.service.AssistantNotifications.EXTRA_CONVERSATION, 34L)
    task.created(MainActivity.entryOf(intent))
    assertEquals(34L, task.pending.value?.conversationId)
    assertFalse(task.pending.value!!.newChat)
    assertNull(MainActivity.entryOf(intent))
  }

  @Test fun unsentNotificationOpensDraftOnce() {
    val intent = Intent(Intent.ACTION_MAIN).putExtra(
      dev.pampa.pampai.core.assistant.service.AssistantNotifications.EXTRA_CONVERSATION, -345L)
    assertEquals(-345L, MainActivity.entryOf(intent)?.conversationId)
    assertNull(MainActivity.entryOf(intent))
    assertNull(MainActivity.entryOf(Intent(Intent.ACTION_MAIN).putExtra(
      dev.pampa.pampai.core.assistant.service.AssistantNotifications.EXTRA_CONVERSATION, -1L)))
  }

  @Test fun restoredTaskKeepsChatOnlyInSameProcess() {
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(null)
    first.consume(first.pending.value!!.stamp)
    val restored = EntryHolderViewModel(state)
    restored.created(null)
    assertNull(restored.pending.value)
    val explicit = EntryHolderViewModel(state)
    explicit.created(MainActivity.entryOf(Intent().putExtra(MainActivity.EXTRA_NEW, true)))
    assertTrue(explicit.pending.value!!.newChat)
    val old = androidx.lifecycle.SavedStateHandle(state.keys().associateWith { "processo precedente" })
    val restarted = EntryHolderViewModel(old)
    restarted.created(null)
    assertTrue(restarted.pending.value!!.newChat)
  }

  @Test
  fun homeExtraIsReadAndRemoved() {
    val intent = Intent().putExtra(MainActivity.EXTRA_HOME, true)
    val entry = MainActivity.entryOf(intent)
    assertNotNull("la home e' una richiesta", entry)
    entry!!
    assertTrue(entry.home)
    assertNull(entry.conversationId)
    assertFalse(entry.newChat)
    assertFalse(entry.last)
    assertFalse(entry.voice)
    assertNull(entry.sharedText)
    assertTrue(entry.sharedUris.isEmpty())
    assertFalse("tolta dall'intent", intent.hasExtra(MainActivity.EXTRA_HOME))
    assertNull("una rotazione non la ripete", MainActivity.entryOf(intent))
  }

  @Test
  fun plainIntentHasNoEntry() {
    assertNull(MainActivity.entryOf(Intent()))
    assertNull(MainActivity.entryOf(Intent().putExtra(MainActivity.EXTRA_HOME, false)))
  }

  @Test
  fun otherEntriesAreNotHome() {
    val entry = MainActivity.entryOf(Intent().putExtra(MainActivity.EXTRA_NEW, true))
    assertNotNull(entry)
    assertEquals(false, entry!!.home)
    assertTrue(entry.newChat)
  }

  /** L1: come la manda l'Activity di passaggio, col biglietto una tantum. */
  private fun gateIntent(chat: String, app: String): Intent = Intent()
    .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT, chat)
    .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP, app)
    .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET, dev.pampa.pampai.assist.AssistGateHandoff.issue(chat, app))

  @Test
  fun assistExtrasReadAndRemoved() {
    val intent = gateIntent("chat-weather-42", "dev.pampa.fluidweather")
    val entry = MainActivity.entryOf(intent)
    assertNotNull("gli extra assist producono una richiesta", entry)
    entry!!
    assertEquals("chat-weather-42", entry.assistChatId)
    assertEquals("dev.pampa.fluidweather", entry.assistApp)
    assertFalse("tolto EXTRA_ASSIST_CHAT", intent.hasExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT))
    assertFalse("tolto EXTRA_ASSIST_APP", intent.hasExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP))
    assertFalse("tolto il biglietto", intent.hasExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET))
    assertNull("una rotazione non lo ripete", MainActivity.entryOf(intent))
  }

  /** L1 (C10/K10): `MainActivity` e' esportata; senza il biglietto del passaggio la chat non si apre, si va alla home. */
  @Test
  fun directAssistExtrasWithoutTicketGoHome() {
    val forged = listOf(
      Intent()
        .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT, "chat-altrui-0001")
        .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP, "dev.pampa.archive"),
      Intent()
        .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT, "chat-altrui-0001")
        .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET, "biglietto-inventato"),
    )
    forged.forEach { intent ->
      val entry = MainActivity.entryOf(intent)!!
      assertNull("nessuna chat senza biglietto", entry.assistChatId)
      assertNull(entry.assistApp)
      assertTrue("la home", entry.home)
      assertFalse(intent.hasExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT))
    }
  }

  /** L1: il biglietto vale una volta sola, per la sua chat, e scade. */
  @Test
  fun gateTicketIsOneShotAndExpires() {
    val handoff = dev.pampa.pampai.assist.AssistGateHandoff
    val clock = handoff.clock
    try {
      var now = 1_000L
      handoff.clock = { now }
      val token = handoff.issue("chat-weather-42", "dev.pampa.fluidweather")
      val reused = Intent().putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET, token)
      assertEquals("chat-weather-42", MainActivity.entryOf(Intent().putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET, token))?.assistChatId)
      assertNull("una volta sola", MainActivity.entryOf(reused)?.assistChatId)
      val late = handoff.issue("chat-weather-43", "dev.pampa.fluidweather")
      now += 31_000L
      assertNull("scaduto dopo 30 s", handoff.claim(late))
    } finally {
      handoff.clock = clock
    }
  }

  @Test
  fun poisonedIntentExtrasNeverCrashAndClearExtras() {
    var replaced = false
    val poisoned = object : Intent() {
      override fun getLongExtra(name: String?, defaultValue: Long): Long {
        throw BadParcelableException("poisoned bundle")
      }

      override fun replaceExtras(extras: Bundle?): Intent {
        replaced = true
        return super.replaceExtras(extras)
      }
    }
    val entry = MainActivity.entryOf(poisoned)
    assertNull("un Intent avvelenato deve tornare null senza crash", entry)
    assertTrue("gli extra avvelenati devono essere ripuliti", replaced)
  }

  @Test
  fun pendingEntrySurvivesRotationUntilConsumed() {
    val intent = gateIntent("chat-rot-1", "dev.pampa.fluidweather")
    val holder = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle())

    // 1. Prima onCreate durante DataStartup lento: entryOf legge e toglie gli extra dall'Intent.
    val initial = MainActivity.entryOf(intent)
    assertNotNull(initial)
    holder.accept(initial)
    assertEquals("chat-rot-1", holder.pending.value?.assistChatId)

    // 2. Rotazione PRIMA che PampaiRoot consumi: lo stesso Intent ora restituisce null, ma il ViewModel conserva il pending!
    holder.accept(MainActivity.entryOf(intent))
    assertNotNull("il deep-link pendente deve sopravvivere alla rotazione durante DataStartup", holder.pending.value)
    assertEquals("chat-rot-1", holder.pending.value?.assistChatId)

    // 3. PampaiRoot consuma il deep-link.
    holder.consume(initial!!.stamp)
    assertNull("dopo il consumo il pending si azzera", holder.pending.value)

    // 4. Rotazione DOPO il consumo: non riattiva il deep-link.
    holder.accept(MainActivity.entryOf(intent))
    assertNull(holder.pending.value)
  }

  /**
   * Revisione del 21/12 (C) - PampAI aperta da «Parla con Aria», microfono gia' usato, processo chiuso dal sistema. Riaprendola
   * dai recenti Android ridà l'intent originale con tutti gli extra (quelli tolti qui erano sulla copia): niente microfono da solo.
   */
  @Test fun killedProcessDoesNotReplayVoice() {
    fun fromSystem() = Intent(Intent.ACTION_VIEW).putExtra(MainActivity.EXTRA_VOICE, true).putExtra(MainActivity.EXTRA_NEW, true)
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(MainActivity.entryOf(fromSystem()))
    assertTrue("la prima volta il microfono si apre", first.pending.value!!.voice)
    first.consume(first.pending.value!!.stamp)
    val reborn = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle(state.keys().associateWith { "processo precedente" }))
    reborn.created(MainActivity.entryOf(fromSystem()))
    assertFalse("il microfono si riapre da solo", reborn.pending.value?.voice == true)
  }

  /** Revisione del 21/12 (C2) - Lo stesso con «Condividi con Aria»: il testo gia' mandato non torna nel campo. */
  @Test fun killedProcessDoesNotReplayShare() {
    fun fromSystem() = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "testo condiviso finto")
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(MainActivity.entryOf(fromSystem()))
    first.consume(first.pending.value!!.stamp)
    val reborn = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle(state.keys().associateWith { "processo precedente" }))
    reborn.created(MainActivity.entryOf(fromSystem()))
    assertNull("la condivisione riparte da sola", reborn.pending.value?.sharedText)
  }

  private fun shared() = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "testo condiviso finto")
  private fun voice() = Intent(Intent.ACTION_VIEW).putExtra(MainActivity.EXTRA_VOICE, true).putExtra(MainActivity.EXTRA_NEW, true)

  /** Lo stato come lo ritrova un processo nuovo: tutti i valori di prima, e il segno del processo che non è più questo. */
  private fun afterProcessDeath(state: androidx.lifecycle.SavedStateHandle) = androidx.lifecycle.SavedStateHandle(
    state.keys().associateWith { key -> if (key == "pampai.entry.process") "processo precedente" else state.get<Any?>(key) })

  private fun notice(chat: Long) = Intent(Intent.ACTION_MAIN).putExtra(
    dev.pampa.pampai.core.assistant.service.AssistantNotifications.EXTRA_CONVERSATION, chat)

  /** L'app aperta da una condivisione già usata: poi arriva [later] e Android la chiude prima che le pagine lo usino. */
  private fun killedAfter(vararg later: Intent): androidx.lifecycle.SavedStateHandle {
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(MainActivity.entryOf(shared()))
    first.consume(first.pending.value!!.stamp)
    later.forEach { first.accept(MainActivity.entryOf(it)) }
    return afterProcessDeath(state)
  }

  private fun reopened(state: androidx.lifecycle.SavedStateHandle) =
    EntryHolderViewModel(state).also { it.created(MainActivity.entryOf(shared()), replayed = true) }

  /** Revisione del 22/12: un avviso appena toccato si apre anche se Android chiude l'app prima che la pagina lo usi. */
  @Test fun noticePendingAtDeathOpensItsChat() {
    val state = killedAfter(notice(34L))
    val back = reopened(state)
    assertEquals("avviso ancora in attesa", 34L, back.pending.value?.conversationId)
    assertNull("la condivisione vecchia non riparte", back.pending.value?.sharedText)
    // Chiusa di nuovo prima dell'uso: ancora quella chat, e mai l'intent vecchio.
    val state2 = afterProcessDeath(state)
    val again = reopened(state2)
    assertEquals(34L, again.pending.value?.conversationId)
    assertNull(again.pending.value?.sharedText)
    // Usata: non torna più.
    again.consume(again.pending.value!!.stamp)
    val later = reopened(afterProcessDeath(state2))
    assertNull(later.pending.value?.conversationId)
    assertTrue(later.pending.value!!.newChat)
  }

  @Test fun lastPendingEntryWins() {
    assertEquals(35L, reopened(killedAfter(notice(34L), notice(35L))).pending.value?.conversationId)
    assertTrue(reopened(killedAfter(notice(34L), Intent().putExtra(MainActivity.EXTRA_LAST, true))).pending.value!!.last)
    val home = reopened(killedAfter(notice(34L), Intent().putExtra(MainActivity.EXTRA_HOME, true))).pending.value!!
    assertTrue(home.home)
    assertNull(home.conversationId)
    // Un consumo in ritardo, della richiesta di prima, non toglie quella nuova.
    val state = androidx.lifecycle.SavedStateHandle()
    val holder = EntryHolderViewModel(state)
    holder.created(MainActivity.entryOf(notice(1L)))
    val old = holder.pending.value!!.stamp
    holder.accept(MainActivity.entryOf(notice(34L)))
    holder.consume(old)
    assertEquals(34L, reopened(afterProcessDeath(state)).pending.value?.conversationId)
  }

  /** Quello che vale una volta sola non si salva: microfono, testo condiviso, chat aperta col biglietto di un'altra app. */
  @Test fun onlyTheDestinationIsSaved() {
    val spoken = killedAfter(notice(34L), voice())
    assertFalse(reopened(spoken).pending.value!!.voice)
    assertNull(reopened(killedAfter(notice(34L), voice())).pending.value!!.conversationId)

    val text = "un testo condiviso, inventato e riservato"
    val share = killedAfter(notice(34L), Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))
    val gate = killedAfter(notice(34L), gateIntent("chat-weather-45", "dev.pampa.fluidweather"))
    listOf(share, gate).forEach { state ->
      val values = state.keys().map { state.get<Any?>(it).toString() }
      assertFalse("$values", values.any { it.contains("riservato") || it.contains("chat-weather") || it.contains("fluidweather") || it.contains("34") })
      val entry = reopened(state).pending.value!!
      assertTrue(entry.newChat)
      assertNull(entry.sharedText)
      assertNull(entry.assistChatId)
      assertNull(entry.conversationId)
    }
  }

  private fun selected(text: CharSequence = "una frase selezionata, inventata") = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
    .putExtra(Intent.EXTRA_PROCESS_TEXT, text).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)

  /** «Chiedi ad Aria» su un testo selezionato arriva come una condivisione, anche coi suoi stili, e una volta sola. */
  @Test fun selectedTextIsAShare() {
    val styled = android.text.SpannableString("una frase in grassetto").apply { setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, 3, 0) }
    listOf("una frase selezionata, inventata" to selected(), "una frase in grassetto" to selected(styled)).forEach { (text, intent) ->
      val entry = MainActivity.entryOf(intent)!!
      assertEquals(text, entry.sharedText)
      assertTrue(entry.sharedUris.isEmpty())
      assertNull(entry.conversationId)
      assertFalse(entry.voice)
      assertFalse(entry.home)
      assertFalse("tolto dall'intent", intent.hasExtra(Intent.EXTRA_PROCESS_TEXT) || intent.hasExtra(Intent.EXTRA_PROCESS_TEXT_READONLY))
      assertNull("una rotazione non lo ripete", MainActivity.entryOf(intent))
    }
    assertNull("niente da chiedere", MainActivity.entryOf(selected("  \n ")))
    assertNull(MainActivity.entryOf(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")))
    assertEquals("un testo con gli stili condiviso", "una frase in grassetto",
      MainActivity.entryOf(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, styled))?.sharedText)
  }

  /** Come una condivisione: non resta nello stato salvato, e riaprendo dalle recenti non riparte. */
  @Test fun selectedTextIsNeverSavedNorReplayed() {
    val state = killedAfter(notice(34L), selected("un testo selezionato e riservato"))
    val values = state.keys().map { state.get<Any?>(it).toString() }
    assertFalse("$values", values.any { it.contains("riservato") || it.contains("34") })
    assertTrue(reopened(state).pending.value!!.newChat)
    val task = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle())
    task.created(MainActivity.entryOf(selected()), replayed = true)
    assertNull(task.pending.value!!.sharedText)
  }

  /** La chiave provvisoria di una chat non ancora salvata vale solo nel processo che l'ha data. */
  @Test fun provisionalChatKeyDiesWithTheProcess() {
    val back = reopened(killedAfter(notice(-345L))).pending.value!!
    assertNull(back.conversationId)
    assertTrue(back.newChat)
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(null)
    first.consume(first.pending.value!!.stamp)
    first.accept(MainActivity.entryOf(notice(-345L)))
    val sameProcess = EntryHolderViewModel(state).also { it.created(null, replayed = true) }
    assertEquals(-345L, sameProcess.pending.value?.conversationId)
  }

  @Test fun replayIsStateOrRecents() {
    val recents = shared().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
    assertFalse("primo avvio", MainActivity.isReplay(null, shared().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)))
    assertFalse(MainActivity.isReplay(null, null))
    assertTrue("stato salvato", MainActivity.isReplay(Bundle(), shared()))
    assertTrue("dalle recenti, senza stato", MainActivity.isReplay(null, recents))
  }

  /** Dalle app recenti lo stato salvato può mancare: resta solo il segno sull'intent. */
  @Test fun recentsWithoutStateDoNotReplay() {
    listOf(shared(), voice()).forEach { intent ->
      val task = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle())
      task.created(MainActivity.entryOf(intent), replayed = true)
      val entry = task.pending.value!!
      assertTrue("una chat nuova", entry.newChat)
      assertFalse(entry.voice)
      assertNull(entry.sharedText)
    }
  }

  /** Android può distruggere solo l'Activity: stesso processo, intent di nuovo intero. */
  @Test fun destroyedActivityInSameProcessDoesNotReplay() {
    listOf(shared(), voice()).forEach { intent ->
      val state = androidx.lifecycle.SavedStateHandle()
      val first = EntryHolderViewModel(state)
      first.created(MainActivity.entryOf(Intent(intent)))
      first.consume(first.pending.value!!.stamp)
      val back = EntryHolderViewModel(state)
      back.created(MainActivity.entryOf(Intent(intent)), replayed = true)
      assertNull("la chat resta quella di prima", back.pending.value)
    }
  }

  /** Processo chiuso prima che le pagine usassero la richiesta: la condivisione non si perde, il microfono non si apre. */
  @Test fun unusedEntryIsServedOnceButNeverTheMicrophone() {
    val state = androidx.lifecycle.SavedStateHandle()
    EntryHolderViewModel(state).created(MainActivity.entryOf(shared()))
    val restarted = afterProcessDeath(state)
    val reborn = EntryHolderViewModel(restarted)
    reborn.created(MainActivity.entryOf(shared()), replayed = true)
    assertEquals("testo condiviso finto", reborn.pending.value?.sharedText)
    reborn.consume(reborn.pending.value!!.stamp)
    val third = EntryHolderViewModel(afterProcessDeath(restarted))
    third.created(MainActivity.entryOf(shared()), replayed = true)
    assertNull("una volta sola", third.pending.value?.sharedText)

    val spoken = androidx.lifecycle.SavedStateHandle()
    EntryHolderViewModel(spoken).created(MainActivity.entryOf(voice()))
    val later = EntryHolderViewModel(afterProcessDeath(spoken))
    later.created(MainActivity.entryOf(voice()), replayed = true)
    assertFalse(later.pending.value!!.voice)
  }

  /** Avviso toccato con l'app chiusa dal sistema: prima l'intent vecchio, poi quello nuovo, che vince. */
  @Test fun newIntentAfterRestartWins() {
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(MainActivity.entryOf(voice()))
    first.consume(first.pending.value!!.stamp)
    val reborn = EntryHolderViewModel(afterProcessDeath(state))
    reborn.created(MainActivity.entryOf(voice()), replayed = true)
    reborn.accept(MainActivity.entryOf(Intent(Intent.ACTION_MAIN).putExtra(
      dev.pampa.pampai.core.assistant.service.AssistantNotifications.EXTRA_CONVERSATION, 34L)))
    assertEquals(34L, reborn.pending.value?.conversationId)
    reborn.consume(reborn.pending.value!!.stamp)
    reborn.accept(MainActivity.entryOf(voice()))
    assertTrue("una scorciatoia nuova apre il microfono", reborn.pending.value!!.voice)
  }

  /** Un intent nuovo arrivato dopo e mai usato non fa ripartire, al giro dopo, quello vecchio già servito. */
  @Test fun unusedNewIntentDoesNotReviveTheOldOne() {
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(MainActivity.entryOf(shared()))
    first.accept(MainActivity.entryOf(Intent().putExtra(MainActivity.EXTRA_NEW, true)))
    val reborn = EntryHolderViewModel(afterProcessDeath(state))
    reborn.created(MainActivity.entryOf(shared()), replayed = true)
    assertNull(reborn.pending.value?.sharedText)
  }

  /** Il biglietto del passaggio è già speso: riaprendo dalle recenti si parte da una chat nuova, non dalla home o da quella chat. */
  @Test fun replayedGateIntentStartsNewChat() {
    val intent = gateIntent("chat-weather-44", "dev.pampa.fluidweather")
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(MainActivity.entryOf(Intent(intent)))
    assertEquals("chat-weather-44", first.pending.value?.assistChatId)
    first.consume(first.pending.value!!.stamp)
    val reborn = EntryHolderViewModel(afterProcessDeath(state))
    reborn.created(MainActivity.entryOf(Intent(intent)), replayed = true)
    assertNull(reborn.pending.value!!.assistChatId)
    assertFalse(reborn.pending.value!!.home)
    assertTrue(reborn.pending.value!!.newChat)
  }
}
