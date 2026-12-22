package dev.pampa.pampai.assist

import android.app.Activity
import android.app.Dialog
import android.content.res.Configuration
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentDialog
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowDialog

/**
 * Una finestra di PampAI ([FinestraConferma]) letta e toccata come farebbe una persona. [ShadowDialog] dice qual e' l'ultima
 * aperta, la semantica che cosa c'e' scritto.
 */
internal class FinestraVista(private val rule: ComposeTestRule, val dialog: Dialog) {
  val radice: View = dialog.window!!.decorView

  private val qui = SemanticsMatcher("in questa finestra") { nodo -> (nodo.root as? ViewRootForTest)?.view?.rootView === radice }

  val isShowing: Boolean
    get() {
      rule.waitForIdle()
      return dialog.isShowing
    }

  /** La prima scritta: il nome dell'app che chiede. */
  val titolo: String get() = scritte().first()

  /** Tutto quello che si legge fra il nome dell'app e i tasti: l'azione ferma in alto, poi i dettagli. */
  val messaggio: String
    get() = rule.onAllNodes((hasTestTag(FINESTRA_AZIONE_TAG) or hasTestTag(FINESTRA_MESSAGGIO_TAG)) and qui, useUnmergedTree = true)
      .fetchSemanticsNodes().flatMap(::scritteIn).joinToString("\n")

  /** I tasti in fondo, nell'ordine in cui si leggono: dall'alto, poi da sinistra. Anche quelli che si raggiungono scorrendo. */
  val tasti: List<String>
    get() = rule.onAllNodes(qui and hasClickAction() and !hasAnyAncestor(hasTestTag(FINESTRA_AVVISO_TAG))).fetchSemanticsNodes()
      .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Button }
      .sortedWith(compareBy({ it.positionInRoot.y }, { it.positionInRoot.x })).map { scritteIn(it).joinToString() }

  fun nodo(testo: String): SemanticsNodeInteraction = rule.onNode(qui and hasText(testo))

  fun tasto(testo: String): SemanticsNodeInteraction = rule.onNode(qui and hasText(testo) and hasClickAction())

  fun ha(testo: String): Boolean {
    rule.waitForIdle()
    return rule.onAllNodes(qui and hasText(testo)).fetchSemanticsNodes().isNotEmpty()
  }

  fun premi(testo: String) {
    tasto(testo).performClick()
    rule.waitForIdle()
  }

  /** Due tocchi cosi' vicini che la finestra non si ridisegna nel mezzo. */
  fun premiInsieme(primo: String, secondo: String) {
    val azioni = listOf(primo, secondo).map { tasto(it).fetchSemanticsNode().config[SemanticsActions.OnClick].action!! }
    rule.runOnUiThread { azioni.forEach { it() } }
    rule.waitForIdle()
  }

  fun indietro() {
    rule.waitForIdle()
    rule.runOnUiThread { (dialog as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
  }

  fun toccaFuori() = tocca(Offset(-20f, -20f))

  /** Un tocco sul tasto con un'altra finestra davanti, come lo segna Android. */
  fun premiCoperto(testo: String) = tocca(tasto(testo).fetchSemanticsNode().boundsInWindow.center, MotionEvent.FLAG_WINDOW_IS_OBSCURED)

  /** Lo stesso tocco di [premiCoperto], ma con niente davanti. */
  fun premiScoperto(testo: String) = tocca(tasto(testo).fetchSemanticsNode().boundsInWindow.center)

  /** Il colore della scritta di un tasto. */
  fun colore(testo: String): Color {
    val scritta = rule.onNode(qui and hasText(testo) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
      .fetchSemanticsNode()
    val esito = mutableListOf<TextLayoutResult>()
    rule.runOnUiThread { scritta.config[SemanticsActions.GetTextLayoutResult].action!!(esito) }
    return esito.single().layoutInput.style.color
  }

  private fun tocca(punto: Offset, segni: Int = 0) {
    val ora = SystemClock.uptimeMillis()
    rule.runOnUiThread {
      listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEachIndexed { i, azione ->
        val dito = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val dove = MotionEvent.PointerCoords().apply { x = punto.x; y = punto.y; pressure = 1f; size = 1f }
        val evento = MotionEvent.obtain(
          ora, ora + i * 20L, azione, 1, arrayOf(dito), arrayOf(dove), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, segni,
        )
        radice.dispatchTouchEvent(evento)
        evento.recycle()
      }
    }
    rule.waitForIdle()
  }

  private fun scritte(): List<String> {
    rule.waitForIdle()
    val radici = rule.onAllNodes(qui and SemanticsMatcher("radice") { it.isRoot }, useUnmergedTree = true).fetchSemanticsNodes()
    return radici.flatMap(::scritteIn)
  }

  private fun scritteIn(nodo: SemanticsNode): List<String> =
    nodo.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + nodo.children.flatMap(::scritteIn)
}

/** L'ultima finestra di PampAI aperta, o null se non se n'e' aperta nessuna. */
internal fun ComposeTestRule.ultimaFinestra(): FinestraVista? {
  waitForIdle()
  return ShadowDialog.getLatestDialog()?.let { FinestraVista(this, it) }
}

/** L'Activity come la vede chi la apre: in primo piano e disegnata. Una che si e' gia' chiusa resta com'e'. */
internal fun <T : Activity> ActivityController<T>.inPrimoPiano(): ActivityController<T> {
  if (get().isFinishing) return this
  start().resume()
  if (!get().isFinishing) visible()
  return this
}

/** Il telefono girato: Robolectric rifa' l'Activity, ma non la rimette a schermo. */
internal fun <T : Activity> ActivityController<T>.gira(orientamento: Int) {
  configurationChange(Configuration(get().resources.configuration).apply { orientation = orientamento })
  if (!get().isFinishing) visible()
}
