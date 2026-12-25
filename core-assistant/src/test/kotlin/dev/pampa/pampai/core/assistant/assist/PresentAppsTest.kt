package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistConsentStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Uscita 2.0.0 · Mail e Archive non sono ancora uscite: senza un'app installata o una scelta già fatta non si nominano. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PresentAppsTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Test fun onlyInstalledAppsAndPastChoices() {
    val consents = InMemoryAiAssistConsentStore()
    val host = AiAssistHost(executor = { _, _ -> }, consents = consents)
    assertEquals(emptySet<String>(), host.presentApps(context))

    shadowOf(context.packageManager).installPackage(PackageInfo().apply {
      packageName = WEATHER
      applicationInfo = ApplicationInfo().apply { packageName = WEATHER }
    })
    assertEquals(setOf(WEATHER), host.presentApps(context))

    consents.setAppConsent(AiAssistPolicy.MailPackage, AiAssistConsentState.Denied)
    assertEquals(setOf(WEATHER, AiAssistPolicy.MailPackage), host.presentApps(context))
  }

  private companion object {
    const val WEATHER = "dev.pampa.fluidweather"
  }
}
