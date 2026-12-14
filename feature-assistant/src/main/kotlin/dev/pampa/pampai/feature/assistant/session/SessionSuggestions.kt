package dev.pampa.pampai.feature.assistant.session

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.antigravity.fluidengine.ai.bridge.RemoteAvailability
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.pampa.pampai.core.assistant.bridge.ConnectedApp
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * F12.pampai.8a · Una bolla dei suggerimenti sopra il campo del pop-up: cosa dice ([label]), cosa chiede ad Aria con un
 * tocco ([prompt]) e l'app a cui serve ([packageName], per l'icona vera; [fallbackIcon] se l'icona non si legge).
 */
@Immutable
data class SessionSuggestion(
  val id: String,
  val label: String,
  val prompt: String,
  val packageName: String?,
  val fallbackIcon: ImageVector,
)

/**
 * I suggerimenti del pop-up: **pochi e utili** (al più 4), da quello che c'è sullo schermo e dalle app Pampa collegate e
 * pronte. Puri: li decide [build], la UI li mostra ([SessionSuggestionsRow]).
 *
 * L'ordine:
 * 1. lo schermo, se il sistema l'ha dato (screenshot o testo delle finestre): una bolla per l'app in primo piano se è
 *    collegata, e «Riassumi lo schermo»;
 * 2. le app collegate pronte (`INSTALLED_OK`), una per dominio, in ordine stabile;
 * 3. se restano meno di tre bolle, al più due suggerimenti di sistema fino a tre.
 *
 * **Sul telefono bloccato nessuna bolla**: niente app collegate e niente schermo davanti a chi prende il telefono.
 */
object SessionSuggestions {

  /** Le bolle al più, di serie. */
  const val MaxCount: Int = 4

  /** Le bolle sotto cui si aggiungono quelle di sistema. */
  private const val SystemFill: Int = 3

  fun build(
    screen: ScreenContextStore.Snapshot,
    connected: List<ConnectedApp>,
    locked: Boolean,
    maxCount: Int = MaxCount,
  ): List<SessionSuggestion> {
    if (locked || screen.lockscreen || maxCount <= 0) return emptyList()
    val ready = connected
      .filter { it.availability == RemoteAvailability.INSTALLED_OK }
      .sortedWith(compareBy({ it.label.lowercase() }, { it.packageName }))
      // N-4: deduplica per categoria semantica (es. "meteo" e "weather"), non solo sulla stringa grezza del dominio.
      .distinctBy { kindOf(it.domain)?.name ?: it.domain.trim().lowercase() }
    val out = mutableListOf<SessionSuggestion>()
    val hasScreen = screen.screenshot != null || screen.windows.any { it.lines.isNotEmpty() }
    val foreground = screen.foregroundPackage
    val foregroundApp = ready.firstOrNull { it.packageName == foreground }
    if (hasScreen) {
      if (foregroundApp != null) {
        out += SessionSuggestion(
          id = "screen-app:${foregroundApp.packageName}",
          label = "Aiutami con ${foregroundApp.label}",
          prompt = "Guarda quello che c'è sullo schermo di ${foregroundApp.label} e aiutami.",
          packageName = foregroundApp.packageName,
          fallbackIcon = kindOf(foregroundApp.domain)?.icon ?: Icons.Rounded.Apps,
        )
      }
      out += SessionSuggestion(
        id = "screen",
        label = "Riassumi lo schermo",
        prompt = "Riassumi quello che c'è sullo schermo",
        packageName = foreground,
        fallbackIcon = if (foreground == null) Icons.Rounded.AutoAwesome else Icons.Rounded.Description,
      )
    }
    for (app in ready) {
      if (out.size >= maxCount) break
      if (app.packageName == foregroundApp?.packageName && hasScreen) continue
      out += forApp(app)
    }
    if (out.size < SystemFill) {
      val domains = ready.mapNotNull { kindOf(it.domain) }.toSet()
      val system = buildList {
        add(SessionSuggestion("system:timer", "Metti un timer", "Metti un timer", null, Icons.Rounded.Timer))
        if (AppKind.Weather !in domains) add(SessionSuggestion("system:weather", "Che tempo fa?", "Che tempo fa oggi?", null, Icons.Rounded.WbSunny))
      }
      system.take(SystemFill - out.size).forEach { out += it }
    }
    return out.take(maxCount)
  }

  /** La bolla di un'app collegata: dal suo dominio quando lo si conosce, altrimenti «Chiedi a …». */
  internal fun forApp(app: ConnectedApp): SessionSuggestion {
    val kind = kindOf(app.domain)
    return if (kind == null) {
      SessionSuggestion("app:${app.packageName}", "Chiedi a ${app.label}", "Cosa puoi fare con ${app.label}?", app.packageName, Icons.Rounded.Apps)
    } else {
      SessionSuggestion("app:${app.packageName}", kind.label, kind.prompt, app.packageName, kind.icon)
    }
  }

  /** I domini noti delle app Pampa. */
  internal enum class AppKind(val keys: List<String>, val label: String, val prompt: String, val icon: ImageVector) {
    Weather(listOf("weather", "meteo"), "Che tempo fa?", "Che tempo fa oggi?", Icons.Rounded.WbSunny),
    School(listOf("school", "classeviva", "cv", "scuola"), "Compiti per domani", "Che compiti ho per domani?", Icons.Rounded.School),
    Transit(listOf("transit", "bus", "trasporti"), "Prossimo autobus", "Quando passa il prossimo autobus?", Icons.Rounded.DirectionsBus),
    Notes(listOf("notes", "quaderno", "note"), "Le mie note", "Mostrami le ultime note", Icons.Rounded.EditNote),
    Mail(listOf("mail", "posta"), "Nuove email", "Ho nuove email?", Icons.Rounded.Mail),
    Music(listOf("music", "fluidify", "musica"), "Metti musica", "Metti un po' di musica", Icons.Rounded.MusicNote),
    Archive(listOf("archive", "archivio"), "Cerca nell'archivio", "Cerca nel mio archivio", Icons.Rounded.Archive),
    Store(listOf("store"), "Aggiornamenti app", "Ci sono aggiornamenti per le mie app?", Icons.Rounded.Storefront),
  }

  internal fun kindOf(domain: String): AppKind? {
    val key = domain.trim().lowercase()
    return AppKind.entries.firstOrNull { kind -> kind.keys.any { it == key } }
  }
}

/** I segni delle bolle per le prove. */
internal object SessionSuggestionTags {
  const val Row = "aria-session-suggestions"
  fun bubble(id: String) = "aria-suggestion:$id"
}

/**
 * Le bolle sopra il campo: una fila che scorre, ognuna un pulsante alto almeno 48 dp con l'icona dell'app e la frase.
 * Un tocco chiede subito ([onAsk]). Il testo grande (200 %) allarga le bolle, la fila scorre.
 */
@Composable
internal fun SessionSuggestionsRow(
  suggestions: List<SessionSuggestion>,
  onAsk: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.testTag(SessionSuggestionTags.Row).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    suggestions.forEach { suggestion ->
      // C-5: ogni bolla tiene il proprio stato dell'icona legato all'id.
      key(suggestion.id) { SuggestionBubble(suggestion, onAsk) }
    }
  }
}

@Composable
private fun SuggestionBubble(suggestion: SessionSuggestion, onAsk: (String) -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Row(
    modifier = Modifier
      .testTag(SessionSuggestionTags.bubble(suggestion.id))
      .heightIn(min = 48.dp)
      .background(scheme.surfaceContainerHighest.copy(alpha = 0.82f), FluidCapsuleShape)
      .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), FluidCapsuleShape)
      // Il nome per TalkBack e' la frase della bolla (il testo qui sotto): l'icona e' decorativa.
      .fluidPressable(onClick = { onAsk(suggestion.prompt) }, role = Role.Button)
      .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    SuggestionIcon(suggestion)
    Text(
      suggestion.label,
      style = MaterialTheme.typography.labelLarge,
      color = scheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** L'icona vera dell'app ([SessionSuggestion.packageName]), letta fuori dal filo principale; il simbolo finché non c'è. */
@Composable
private fun SuggestionIcon(suggestion: SessionSuggestion) {
  val context = LocalContext.current
  val icon by produceState<ImageBitmap?>(initialValue = null, suggestion.packageName) {
    // C-5: azzera sempre la bitmap precedente prima di uscire o ricaricare un nuovo pacchetto.
    value = null
    val name = suggestion.packageName ?: return@produceState
    value = withContext(Dispatchers.IO) {
      runCatching { context.packageManager.getApplicationIcon(name).toBitmap(IconPx, IconPx).asImageBitmap() }.getOrNull()
    }
  }
  val bitmap = icon
  if (bitmap != null) {
    Image(bitmap, contentDescription = null, modifier = Modifier.size(22.dp))
  } else {
    Icon(suggestion.fallbackIcon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
  }
}

private const val IconPx = 96
