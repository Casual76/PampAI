package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import coil.Coil
import dev.antigravity.fluidengine.map.FluidMapSnapshots
import dev.pampa.pampai.core.assistant.chat.ChatLeftovers

/**
 * 2.0.2 (engine E-333) · Le memorie aperte che «Elimina tutto» svuota: le cartoline della mappa (engine-map) e le copertine
 * (Coil, il cui archivio su disco resta aperto e si svuota da qui, mai cancellandone la cartella). Si chiama all'avvio dell'app.
 */
fun installLiveCaches(context: Context) {
  val app = context.applicationContext
  // MapLibre scrive nel registro di Android gli indirizzi delle tessere, cioe' la zona guardata. E' un campo: non avvia la mappa.
  org.maplibre.android.http.HttpLogger.logEnabled = false
  ChatLeftovers.live = object : ChatLeftovers.LiveCaches {
    override fun clearMaps() = FluidMapSnapshots.clearMemory()

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    override fun clearImages() {
      val loader = Coil.imageLoader(app)
      loader.memoryCache?.clear()
      loader.diskCache?.clear()
    }
  }
}
