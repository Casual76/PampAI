package dev.pampa.pampai.core.assistant.bridge

import dev.antigravity.fluidengine.ai.bridge.RemoteToolHost
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uscita 2.0.0 · Le azioni sulle playlist di Fluidify non si offrono finché da PampAI non possono riuscire; le letture restano. */
class NotReadyActionsTest {
  private val host = object : RemoteToolHost<Unit> {
    override suspend fun confirm(ctx: Unit, toolName: String, text: ConfirmationText): ToolOutput? = null
  }

  private fun offered(domain: String): Set<String> {
    val base = sourceCatalog(domain)
    val template = base.tools.single { it.name == "playlist_create" }
    val catalog = base.copy(tools = base.tools + listOf("playlist_rename", "playlist_append").map { template.copy(name = it) })
    return mount(SourceFixture(), catalog, host, PampaiVariant.Release).tools.map { it.name }.toSet()
  }

  @Test fun fluidifyPlaylistActionsAreNotOffered() {
    val tools = offered("fluidify")
    for (name in ACTIONS) assertTrue("fluidify_$name", "fluidify_$name" !in tools)
    for (name in listOf("capabilities", "history_records", "playlist_details", "playlist_tracks")) assertTrue(name, "fluidify_$name" in tools)
  }

  @Test fun otherAppsKeepTheirActions() {
    assertEquals(ACTIONS.map { "prova_$it" }.toSet(), offered("prova").filter { it.removePrefix("prova_") in ACTIONS }.toSet())
  }

  private companion object {
    val ACTIONS = listOf("playlist_create", "playlist_rename", "playlist_append")
  }
}
