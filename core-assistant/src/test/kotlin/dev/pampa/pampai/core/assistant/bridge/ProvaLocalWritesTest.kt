package dev.pampa.pampai.core.assistant.bridge

import android.content.Context
import android.os.Bundle
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.music.MusicItem
import dev.pampa.pampai.core.assistant.music.NowPlaying
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.tools.music.MusicaSalvaTool
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * C1 (Sol G1 · PA-24) · Nella PampAI di prova (`debug`/`prova`), anche gli strumenti locali che scrivono dati su un'app
 * Pampa vera fuori dal ponte (`musica_salva`, che invia `CMD_LIKE` al pacchetto fisso `dev.pampa.fluidify` via
 * MediaBrowser) sono spenti sia in offerta sia in esecuzione diretta; le letture musicali restano; in release resta tutto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProvaLocalWritesTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val testVariant = PampaiVariant(testBuild = true)

  private fun toolContext(fluidify: FluidifyClient, variant: PampaiVariant): PampaiToolContext {
    val gate = mockk<PampaiConfirmationGate>()
    coEvery { gate.ask(any(), any(), any()) } returns ConfirmationOutcome.CONFIRMED
    return PampaiToolContext(
      app = context,
      zone = ZoneId.of("Europe/Rome"),
      locale = Locale.ITALY,
      now = { 1_700_000_000_000L },
      surface = Surface.APP,
      mode = AskMode.TEXT,
      actionsEnabled = true,
      gate = gate,
      memory = mockk(relaxed = true),
      conversations = mockk(relaxed = true),
      settings = mockk(relaxed = true),
      http = mockk(relaxed = true),
      provider = null,
      deepCapabilities = ModelCapabilities(vision = false, documents = false),
      conversationId = 1L,
      permissions = mockk(relaxed = true),
      reminders = mockk(relaxed = true),
      fluidify = fluidify,
      usage = mockk(relaxed = true),
      aiSettings = mockk(relaxed = true),
      variant = variant,
    )
  }

  @Test fun `offerta - musica_salva non e' nel registry di prova, le letture musicali si', in release resta`() {
    val testRegistry = RegistryHolder(testVariant).catalog.value.registry
    assertNull("musica_salva non si deve offrire nella build di prova", testRegistry.find("musica_salva"))
    listOf(
      "musica_adesso",
      "musica_coda",
      "musica_cerca",
      "musica_playlist",
      "playlist_brani",
      "musica_recenti",
      "musica_download",
      "musica_dispositivi",
    ).forEach { readTool ->
      assertNotNull("la lettura musicale $readTool deve restare offerta", testRegistry.find(readTool))
    }

    val releaseRegistry = RegistryHolder(PampaiVariant.Release).catalog.value.registry
    assertNotNull("in release musica_salva deve restare offerto", releaseRegistry.find("musica_salva"))
  }

  @Test fun `esecuzione diretta - musica_salva nella build di prova non tocca FluidifyClient e torna TEST_BUILD_WRITE_OFF`() = runBlocking {
    val fluidify = mockk<FluidifyClient>()
    every { fluidify.installed } returns true
    coEvery { fluidify.nowPlaying() } returns NowPlaying(
      item = MusicItem("track-1", "Brano di prova", "Artista di prova", null, false, 180_000L),
      playing = true,
      positionMillis = 10_000L,
      durationMillis = 180_000L,
      shuffle = false,
      repeat = 0,
      queueSize = 1,
      queueIndex = 0,
    )
    coEvery { fluidify.custom(any(), any()) } returns true

    val ctx = toolContext(fluidify, testVariant)
    val byToolVariant = MusicaSalvaTool(testVariant).run(buildJsonObject {}, ctx, ToolExecution("op-salva-1"))
    assertTrue("atteso '${ProvaWrites.OFF}', avuto: ${byToolVariant.text}", byToolVariant.text.contains(ProvaWrites.OFF))
    assertEquals(ProvaWrites.CODE, byToolVariant.result?.error?.code)

    val byContextVariant = MusicaSalvaTool().run(buildJsonObject {}, ctx, ToolExecution("op-salva-2"))
    assertTrue("atteso '${ProvaWrites.OFF}', avuto: ${byContextVariant.text}", byContextVariant.text.contains(ProvaWrites.OFF))
    assertEquals(ProvaWrites.CODE, byContextVariant.result?.error?.code)

    coVerify(exactly = 0) { fluidify.custom(any(), any()) }
    coVerify(exactly = 0) { fluidify.nowPlaying() }
    verify(exactly = 0) { fluidify.installed }
  }

  @Test fun `trasporto - FluidifyClient blocca CMD_LIKE nella build di prova senza toccare MediaBrowser`() {
    val fakeContext = mockk<Context>(relaxed = true)
    val client = FluidifyClient(fakeContext, testVariant)
    val scope = CoroutineScope(Dispatchers.Default)
    try {
      val deferred = scope.async {
        client.custom(FluidifyClient.CMD_LIKE, Bundle().apply { putBoolean("remove", false); putString("uri", "track-1") })
      }
      val deadline = System.nanoTime() + 5_000_000_000L
      while (!deferred.isCompleted) {
        shadowOf(Looper.getMainLooper()).idle()
        if (deferred.isCompleted) break
        if (System.nanoTime() > deadline) throw AssertionError("timeout in FluidifyClient.custom")
        Thread.sleep(5)
      }
      val sent = runBlocking { deferred.await() }
      assertFalse("CMD_LIKE non deve partire nella build di prova", sent)
      verify(exactly = 0) { fakeContext.packageManager }
    } finally {
      scope.cancel()
    }
  }
}
