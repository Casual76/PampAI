package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.map.FluidGeoPoint
import dev.antigravity.fluidengine.map.FluidMapPostcard
import dev.pampa.pampai.core.assistant.sources.PlacePin
import dev.pampa.pampai.core.assistant.sources.SafeSourceUri
import kotlinx.coroutines.launch

/** F12.pampai.7a · L'altezza della cartolina sotto una risposta nella chat, e quella compatta del pop-up. */
internal val AnswerMapHeight: Dp = 160.dp
internal val AnswerMapCompactHeight: Dp = 120.dp

/**
 * F12.pampai.7a · La cartolina della mappa sotto la risposta (al piu' una): `FluidMapPostcard` dell'engine, ferma, col
 * segnaposto e l'attribuzione OpenStreetMap che disegna il modulo. Il tocco apre l'indirizzo verificato dell'app del luogo o
 * un `geo:` sicuro (senza app di mappe, una frase chiara sotto). TalkBack legge «Mappa: ‹titolo›», mai le coordinate.
 *
 * Nelle prove la disegna il «disegno» dell'engine (`LocalFluidMapEngine provides FluidSketchMapEngine()`), sul telefono
 * MapLibre con OpenFreeMap.
 */
@Composable
internal fun AnswerMapPostcard(place: PlacePin, modifier: Modifier = Modifier, height: Dp = AnswerMapHeight) {
  // FluidGeoPoint rifiuta coordinate fuori scala con un'eccezione (che le scriverebbe): si controllano prima, qui.
  if (!SafeSourceUri.validCoordinates(place.lat, place.lon)) return
  val opener = rememberAnswerSourceOpener()
  val scope = rememberCoroutineScope()
  var notice by remember(place) { mutableStateOf<String?>(null) }
  val point = remember(place.lat, place.lon) { FluidGeoPoint(place.lat, place.lon) }
  Column(modifier.fillMaxWidth().padding(vertical = 6.dp).testTag(ANSWER_MAP_TAG)) {
    FluidMapPostcard(
      point = point,
      modifier = Modifier.fillMaxWidth().height(height),
      title = place.title,
      onClick = { scope.launch { notice = openSafely { opener.place(place) } } },
    )
    place.subtitle?.let { subtitle ->
      Text(
        subtitle,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 4.dp),
      )
    }
    notice?.let { text ->
      Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
      )
    }
  }
}

internal const val ANSWER_MAP_TAG = "answer-map-postcard"
