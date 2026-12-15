package dev.pampa.pampai.core.assistant.tools.device

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import android.os.StatFs
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolEntityRef
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolText
import dev.pampa.pampai.core.assistant.debug.ProvaPlace
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.SafeSourceUri
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.coroutines.resume

private fun Long.gb(): String = String.format(Locale.ITALIAN, "%.1f GB", this / 1_073_741_824.0)

class BatteriaTool : AiTool<PampaiToolContext> {
  override val name = "batteria"
  override val group: AiToolGroup = PampaiGroup.INFO
  override val description = "Il livello della batteria, se e' in carica, la temperatura e lo stato. Per \"quanta batteria ho?\", \"si sta caricando?\"."
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val manager = ctx.app.getSystemService(BatteryManager::class.java)
    val sticky = ctx.app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: sticky?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) } ?: -1
    val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val temperature = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it > 0 }?.let { it / 10.0 }
    val health = sticky?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)
    val saver = ctx.app.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true
    return ToolText.output {
      line("batteria", if (level >= 0) "$level%" else "sconosciuta")
      line("stato", when (status) { BatteryManager.BATTERY_STATUS_CHARGING -> "in carica"; BatteryManager.BATTERY_STATUS_FULL -> "carica completa"; BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "non in carica"; else -> "sconosciuto" })
      if (plugged != 0) line("collegata a", when (plugged) { BatteryManager.BATTERY_PLUGGED_AC -> "presa"; BatteryManager.BATTERY_PLUGGED_USB -> "USB"; BatteryManager.BATTERY_PLUGGED_WIRELESS -> "ricarica senza fili"; else -> "alimentazione" })
      temperature?.let { line("temperatura", String.format(Locale.ITALIAN, "%.1f °C", it)) }
      if (health == BatteryManager.BATTERY_HEALTH_OVERHEAT) line("nota", "surriscaldata")
      line("risparmio energetico", if (saver) "attivo" else "spento")
    }
  }
}

class DispositivoInfoTool : AiTool<PampaiToolContext> {
  override val name = "dispositivo_info"
  override val group: AiToolGroup = PampaiGroup.INFO
  override val description = "Modello del telefono, marca, versione di Android, memoria RAM. Per \"che telefono ho?\", \"che versione di Android?\"."
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val memory = ActivityManager.MemoryInfo().also { ctx.app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(it) }
    return ToolText.output {
      line("telefono", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}")
      line("android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
      if (Build.VERSION.SECURITY_PATCH.isNotBlank()) line("patch di sicurezza", Build.VERSION.SECURITY_PATCH)
      line("ram", "${memory.availMem.gb()} liberi di ${memory.totalMem.gb()}")
      line("pampai", runCatching { ctx.app.packageManager.getPackageInfo(ctx.app.packageName, 0).versionName }.getOrNull() ?: "—")
    }
  }
}

class MemoriaDispositivoTool : AiTool<PampaiToolContext> {
  override val name = "memoria_dispositivo"
  override val group: AiToolGroup = PampaiGroup.INFO
  override val description = "Lo spazio di archiviazione: usato e libero. Per \"quanto spazio ho?\"."
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput = withContext(Dispatchers.IO) {
    val data = StatFs(Environment.getDataDirectory().path)
    val total = data.totalBytes
    val free = data.availableBytes
    ToolText.output {
      line("spazio totale", total.gb())
      line("libero", free.gb())
      line("usato", "${(total - free).gb()} (${((total - free) * 100 / total.coerceAtLeast(1))}%)")
      if (free < 2_000_000_000L) line("nota", "meno di 2 GB liberi: il telefono potrebbe rallentare")
    }
  }
}

/**
 * La posizione del telefono. F12.pampai.7a · Oltre al testo per il modello (invariato) torna il risultato tipizzato
 * (coordinate, indirizzo, precisione e l'entita' `android.location`/`place` con un `geo:` costruito qui), da cui nasce la
 * cartolina della mappa sotto la risposta. Le coordinate non vanno mai nei log (R7-C2).
 *
 * [provaPlace] e' il gancio delle sole build di prova (`ProvaPlaceSource`): lo si guarda solo con `variant.testBuild`.
 */
class PosizioneTool(private val provaPlace: () -> ProvaPlace? = { null }) : AiTool<PampaiToolContext> {
  override val name = "posizione"
  override val group: AiToolGroup = PampaiGroup.INFO
  override val description = "Dove si trova il telefono adesso: coordinate e, se possibile, indirizzo o citta'. Per \"dove sono?\", \"in che via sono?\". Le app meteo e bus hanno gia' la posizione: usa questo solo per la domanda diretta."
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    if (ctx.variant.testBuild) provaPlace()?.let { place -> return provaOutput(place) }
    Device.permission(ctx, "leggere la posizione", Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)?.let { return it }
    val manager = ctx.app.getSystemService(LocationManager::class.java) ?: return ToolOutput.error("posizione non disponibile")
    if (!manager.isLocationEnabled) return ToolOutput.error("la posizione e' spenta nelle impostazioni del telefono: l'utente puo' accenderla (apri_impostazioni posizione)")
    val location = current(ctx.app, manager) ?: return ToolOutput.error("nessuna posizione recente: prova fra qualche secondo, o all'aperto")
    val address = withContext(Dispatchers.IO) {
      runCatching {
        @Suppress("DEPRECATION")
        Geocoder(ctx.app, ctx.locale).getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()
      }.getOrNull()
    }
    val ageMinutes = (System.currentTimeMillis() - location.time) / 60_000
    val street = address?.let { a ->
      listOfNotNull(a.thoroughfare?.let { t -> t + (a.subThoroughfare?.let { " $it" } ?: "") }, a.locality, a.postalCode, a.countryName).joinToString(", ")
    }
    val text = ToolText.output {
      line("coordinate", String.format(Locale.US, "%.5f, %.5f", location.latitude, location.longitude))
      street?.let { line("indirizzo", it) }
      line("precisione", "${location.accuracy.toInt()} m" + if (ageMinutes > 2) " (di $ageMinutes minuti fa)" else "")
      line("mappa", "https://maps.google.com/?q=${location.latitude},${location.longitude}")
    }
    return text.copy(result = details(location.latitude, location.longitude, "La tua posizione", street, location.accuracy.toInt()))
  }

  /** Lo stesso testo e lo stesso risultato di una posizione vera, dal luogo fisso delle prove (niente GPS, niente permesso). */
  private fun provaOutput(place: ProvaPlace): ToolOutput {
    val text = ToolText.output {
      line("coordinate", String.format(Locale.US, "%.5f, %.5f", place.lat, place.lon))
      place.address?.let { line("indirizzo", it) }
      line("precisione", "$PROVA_ACCURACY_METERS m")
      line("mappa", "https://maps.google.com/?q=${place.lat},${place.lon}")
    }
    return text.copy(result = details(place.lat, place.lon, place.title, place.address, PROVA_ACCURACY_METERS))
  }

  /**
   * Il risultato tipizzato: `data` con coordinate, titolo, indirizzo e precisione; l'entita' `android.location`/`place` con
   * il `geo:` di [SafeSourceUri]. Coordinate non valide (sentinella `0,0`, fuori scala): niente risultato, il testo basta.
   */
  internal fun details(lat: Double, lon: Double, title: String, address: String?, accuracyMeters: Int): ToolResultDetails? {
    val geo = SafeSourceUri.geoUri(lat, lon) ?: return null
    return ToolResultDetails(
      outcome = ToolOutcome.COMPLETED,
      data = buildJsonObject {
        put("lat", lat)
        put("lon", lon)
        put("title", title)
        address?.takeIf { it.isNotBlank() }?.let { put("address", it) }
        put("accuracyMeters", accuracyMeters)
      },
      entities = listOf(ToolEntityRef(AnswerSources.LOCATION_SOURCE, "place", "$lat,$lon", uri = geo)),
    )
  }

  private suspend fun current(context: Context, manager: LocationManager): Location? {
    if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
      context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER).filter { manager.isProviderEnabled(it) }
    if (Build.VERSION.SDK_INT >= 30) {
      for (provider in providers.take(2)) {
        val fresh = withTimeoutOrNull(8_000L) {
          suspendCancellableCoroutine<Location?> { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            runCatching { manager.getCurrentLocation(provider, signal, context.mainExecutor) { location -> if (continuation.isActive) continuation.resume(location) } }
              .onFailure { if (continuation.isActive) continuation.resume(null) }
          }
        }
        if (fresh != null) return fresh
      }
    }
    return providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
  }
}

private const val PROVA_ACCURACY_METERS = 10

fun infoTools(provaPlace: () -> ProvaPlace? = { null }): List<AiTool<PampaiToolContext>> =
  listOf(BatteriaTool(), DispositivoInfoTool(), MemoriaDispositivoTool(), PosizioneTool(provaPlace))
