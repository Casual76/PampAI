package dev.pampa.pampai.feature.assistant.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import dev.antigravity.fluidengine.ai.bridge.RemoteAvailability
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.bridge.RemoteCatalogs
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dev.pampa.pampai.feature.assistant.session.SessionSuggestions
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [ConnectedAppsCatalogTest.Providers::class])
class ConnectedAppsCatalogTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  // Robolectric non elenca i provider: come nella prova del ponte, leggiamo quelli installati qui.
  @Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
  class Providers : ShadowApplicationPackageManager() {
    @Implementation
    override fun queryContentProviders(processName: String?, uid: Int, flags: Int): List<ProviderInfo> =
      getInstalledPackages(flags or PackageManager.GET_PROVIDERS).flatMap { it.providers.orEmpty().toList() }
  }

  private class Host(var catalog: String?) : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle = Bundle().apply {
      when (method) {
        BridgeProtocol.METHOD_READY -> putString(BridgeProtocol.KEY_JSON, """{"ready":true}""")
        BridgeProtocol.METHOD_CATALOG -> putString(BridgeProtocol.KEY_JSON, catalog)
        else -> Unit
      }
    }
    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
  }

  private val pkg = "dev.prova.agenda"
  private val valid = """{"protocol":1,"domain":"agenda","groups":[{"id":"base"}],"tools":[{"name":"leggi","group":"base"}]}"""
  private val holder = RegistryHolder()
  private val catalogs by lazy { RemoteCatalogs(rule.activity, holder, PampaiVariant.Release) }

  private fun install(pkg: String): Host {
    val provider = ProviderInfo().apply {
      packageName = pkg
      name = "$pkg.Strumenti"
      authority = "$pkg.tools"
      nonLocalizedLabel = "Agenda"
      metaData = Bundle().apply { putInt(BridgeProtocol.META_TOOL_HOST, 1) }
    }
    shadowOf(rule.activity.packageManager).installPackage(PackageInfo().apply {
      packageName = pkg
      applicationInfo = ApplicationInfo().apply { packageName = pkg }
      providers = arrayOf(provider)
    })
    return Host(valid).also { ShadowContentResolver.registerProviderInternal(provider.authority, it) }
  }

  private fun suggested() = SessionSuggestions.build(ScreenContextStore.Snapshot(), catalogs.state.value, locked = false)
    .mapNotNull { it.packageName }

  @Test fun readyThenIncompatibleOrMissingRemovesOldToolsAndExplainsWhy() {
    val host = install(pkg)
    runBlocking { catalogs.refresh() }
    assertEquals(listOf(pkg), suggested())
    for (reply in listOf(null, valid.replace("\"protocol\":1", "\"protocol\":99"))) {
      host.catalog = reply
      runBlocking { catalogs.refresh() }
      assertNull(holder.catalog.value.registry.find("agenda_leggi"))
      assertTrue(holder.catalog.value.connectedPackages.isEmpty())
      val app = catalogs.state.value.single()
      assertEquals(0, app.toolCount)
      assertNotEquals(RemoteAvailability.INSTALLED_OK, app.availability)
      assertTrue(connectedAppDetail(app).contains("elenco degli strumenti"))
      assertTrue(suggested().isEmpty())
    }
    val vm = mockk<AssistantSettingsViewModel>()
    every { vm.connected } returns catalogs.state
    every { vm.connectedRefreshing } returns catalogs.isRefreshing
    rule.setContent { PampaiTheme(EngineSettings()) { ConnectedAppsSection(vm) } }
    rule.onNodeWithText("DA CONTROLLARE").assertExists()
    rule.onNodeWithText("DISPONIBILI PER ARIA").assertDoesNotExist()
    rule.onNodeWithText("elenco degli strumenti", substring = true, useUnmergedTree = true).assertExists()
  }

  @Test fun onlyMountedVersionCountsAndAnEmptySetDoesNotTakeItsPlace() {
    val debug = "$pkg.debug"
    install(debug)
    val release = install(pkg)
    runBlocking { catalogs.refresh() }
    val apps = catalogs.state.value
    val mounted = holder.catalog.value.rawSets.associate { it.catalog.packageName to it.tools.size }
    assertEquals(mapOf(pkg to 1), mounted)
    assertEquals(mounted, apps.filter { it.availability == RemoteAvailability.INSTALLED_OK }.associate { it.packageName to it.toolCount })
    assertEquals(listOf(pkg), suggested())
    val rejected = apps.single { it.packageName == debug }
    assertEquals(0, rejected.toolCount)
    assertTrue(connectedAppDetail(rejected).contains("già"))

    release.catalog = valid.replace("\"group\":\"base\"", "\"group\":\"assente\"")
    runBlocking { catalogs.refresh() }
    assertEquals(setOf(debug), holder.catalog.value.connectedPackages)
    assertEquals(listOf(debug), suggested())
    val empty = catalogs.state.value.single { it.packageName == pkg }
    assertEquals(0, empty.toolCount)
    assertTrue(connectedAppDetail(empty).contains("Nessuno strumento"))
  }

  @Test fun rejectedDuplicateNamesDoNotAdvertiseTwoTools() {
    val host = install(pkg)
    host.catalog = valid.removeSuffix("]}") + """,{"name":"leggi","group":"base"}]}"""
    runBlocking { catalogs.refresh() }
    val rejected = catalogs.state.value.single()
    assertEquals(0, rejected.toolCount)
    assertTrue(connectedAppDetail(rejected).contains("dati non validi"))
    assertTrue(suggested().isEmpty())
  }
}
