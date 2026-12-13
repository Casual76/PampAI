package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.runtime.AnswerRewrite
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b2 (§ 5.1, § 5.4, § 9.4.1–2, § 9.4.6) · Il menu di «Rigenera ▾»: «Di nuovo», le quattro varianti, «Chiedi a…»
 * solo con due o piu' servizi (coi soli gratuiti se il filtro e' acceso, un sottomenu oltre tre); niente varianti su una
 * risposta della ricerca nelle fonti; ogni voce manda «Rigenera» con la sua variante.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RegenerateVariantsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()
  private val answer = ChatVmFixture.answer(11, 10, "Per quattro persone ti servono 400 g di spaghetti.")

  private fun labels(providers: List<ProviderId>, research: Boolean = false) =
    regenerateMenu(answer, ProviderId.GROQ, AnswerActions(regenerateWith = providers), research).map { it.label }

  @Test
  fun menuHasVariantsThenOthers() {
    val variants = listOf("Più breve", "Più dettagliata", "Più semplice", "Più formale")
    assertEquals(listOf("Di nuovo") + variants, labels(listOf(ProviderId.GROQ)))
    assertEquals(listOf("Di nuovo") + variants + "Chiedi a Gemini", labels(listOf(ProviderId.GROQ, ProviderId.GEMINI)))
    val section = regenerateMenu(answer, ProviderId.GROQ, AnswerActions(regenerateWith = listOf(ProviderId.GROQ, ProviderId.GEMINI)))
    assertTrue("«Chiedi a…» apre una sezione", section.last().startsSection)
    assertFalse("niente «Pensa di più» (DC-3)", labels(listOf(ProviderId.GROQ, ProviderId.GEMINI)).any { "Pensa" in it })
  }

  @Test
  fun moreThanThreeGoInASubmenu() {
    val many = ProviderId.entries.toList()
    val menu = regenerateMenu(answer, null, AnswerActions(regenerateWith = many))
    if (many.size > 3) {
      val last = menu.last()
      assertEquals("Chiedi a un altro servizio", last.label)
      assertEquals(many.size, last.children.size)
    } else {
      // Giro 1 di correzioni (nota 8 dell'interfaccia): con tre servizi o meno la prova controlla anche qualcosa.
      assertEquals(many.map { "Chiedi a ${it.label}" }, menu.takeLast(many.size).map { it.label })
      assertTrue(menu.none { it.children.isNotEmpty() })
    }
    // Oltre tre voci il sottomenu, qualunque siano i servizi dell'engine.
    val four = listOf(ProviderId.GROQ, ProviderId.GEMINI, ProviderId.OPENROUTER, ProviderId.GROQ)
    val grouped = regenerateMenu(answer, null, AnswerActions(regenerateWith = four)).last()
    assertEquals("Chiedi a un altro servizio", grouped.label)
    assertEquals(4, grouped.children.size)
  }

  @Test
  fun researchAnswerHasNoVariants() {
    assertEquals(listOf("Di nuovo", "Chiedi a Gemini"), labels(listOf(ProviderId.GROQ, ProviderId.GEMINI), research = true))
  }

  @Test
  fun freeOnlyLeavesPaidServicesOut() {
    val free = AiSettings(modelStyle = AiModelStyleChoice(freeOnly = true))
    val ready = listOf(ProviderId.GROQ, ProviderId.OPENROUTER)
    // Il filtro tocca solo i servizi a cui si applica (`AiFreeOnly.applies`, OpenRouter), con la regola di «Usa ‹servizio›».
    assertTrue("Groq resta coi soli gratuiti", ProviderId.GROQ in askableProviders(ready, free, emptyMap()))
    assertEquals(ready, askableProviders(ready, AiSettings(modelStyle = AiModelStyleChoice(freeOnly = false)), emptyMap()))
    // Giro 1 di correzioni (nota 8 dell'interfaccia): OpenRouter senza un modello gratuito nel catalogo resta fuori, con uno
    // gratuito torna; col filtro spento c'e' sempre.
    val paid = dev.antigravity.fluidengine.ai.provider.ModelInfo("vendor/costoso", "Costoso", dev.antigravity.fluidengine.ai.provider.ModelKind.CHAT,
      contextWindow = 128_000, pricePromptPerM = 3.0, priceCompletionPerM = 15.0)
    val gratis = dev.antigravity.fluidengine.ai.provider.ModelInfo("vendor/gratuito:free", "Gratuito", dev.antigravity.fluidengine.ai.provider.ModelKind.CHAT,
      contextWindow = 65_536, free = true, pricePromptPerM = 0.0, priceCompletionPerM = 0.0)
    val paidOnly = mapOf(ProviderId.OPENROUTER to dev.antigravity.fluidengine.ai.provider.ModelCatalogue(listOf(paid), emptyList()))
    val withFree = mapOf(ProviderId.OPENROUTER to dev.antigravity.fluidengine.ai.provider.ModelCatalogue(listOf(paid, gratis), emptyList()))
    assertEquals("a pagamento: fuori", listOf(ProviderId.GROQ), askableProviders(ready, free, paidOnly))
    assertEquals(ready, askableProviders(ready, free, withFree))
    assertEquals(ready, askableProviders(ready, AiSettings(modelStyle = AiModelStyleChoice(freeOnly = false)), paidOnly))
    // E nel menu: con «Solo modelli gratuiti» nessun «Chiedi a OpenRouter».
    val menu = regenerateMenu(answer, ProviderId.GROQ, AnswerActions(regenerateWith = askableProviders(ready, free, paidOnly))).map { it.label }
    assertFalse(menu.toString(), menu.any { "OpenRouter" in it })
  }

  /** § 9.4.2 · «Più breve» manda «Rigenera» della risposta con la variante, la stessa politica del modello, senza `deep`. */
  @Test
  fun variantSendsRegenerateWithRewrite() {
    kotlinx.coroutines.Dispatchers.setMain(kotlinx.coroutines.Dispatchers.Unconfined)
    try {
      val f = ChatVmFixture(context)
      f.messages.value = listOf(ChatVmFixture.question(10), answer)
      val actions = AnswerActions(onRewrite = { message, rewrite -> f.vm.regenerate(message, rewrite = rewrite) }, onRegenerate = { f.vm.regenerate(it) })
      val menu = regenerateMenu(answer, ProviderId.GROQ, actions)
      // Una dopo l'altra: la lista delle domande mandate del runtime finto non e' fatta per due fili insieme.
      fun waitFor(count: Int) {
        val deadline = System.currentTimeMillis() + 5_000
        while (f.submitted.size < count && System.currentTimeMillis() < deadline) Thread.sleep(20)
      }
      menu.first { it.label == "Di nuovo" }.onClick()
      waitFor(1)
      menu.first { it.label == "Più breve" }.onClick()
      waitFor(2)
      val (again, shorter) = f.submitted
      assertEquals(Anchor.Regenerate(11), shorter.anchor)
      assertEquals(AnswerRewrite.SHORTER, shorter.rewrite)
      assertEquals(null, again.rewrite)
      assertEquals("la stessa politica del modello di «Di nuovo»", again.modelPolicy, shorter.modelPolicy)
      assertFalse("nessun profondo", shorter.deep)
    } finally {
      kotlinx.coroutines.Dispatchers.resetMain()
    }
  }
}
