package dev.pampa.pampai.feature.assistant.theme

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.scan.FluidScanActivity
import kotlinx.coroutines.flow.Flow

/**
 * F12.pampai.6c · Lo scanner di documenti dell'engine (`FluidScanActivity`, aperto da «Scansiona un documento» nel «+» del
 * campo) col tema di PampAI: chiaro o scuro e il colore come l'app. Si chiama all'avvio del processo (`PampaiApplication`),
 * cosi' vale anche quando Android riapre lo scanner da solo dopo aver chiuso l'app. [settings] si legge solo quando lo
 * scanner si apre.
 */
fun installPampaiScanTheme(settings: () -> Flow<EngineSettings>) {
  FluidScanActivity.theme = { content ->
    val flow = remember { settings() }
    val engine by flow.collectAsState(initial = EngineSettings())
    PampaiTheme(engine) { content() }
  }
}
