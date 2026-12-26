package dev.pampa.pampai.feature.assistant.session

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.currentFluidReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.pampa.pampai.core.assistant.bridge.ConnectedApp
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
 * 2. le app collegate pronte con strumenti montati, una per dominio, in ordine stabile;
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
      .filter { it.readyForAria }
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

/** Quanto può essere alta una bolla col testo di adesso, e lo spazio fra due: il pop-up conta quante ce ne stanno. */
internal val SuggestionGap: Dp = 8.dp

@Composable
internal fun suggestionHeight(): Dp = with(LocalDensity.current) {
  val style = MaterialTheme.typography.bodyLarge
  maxOf(48.dp, (if (style.lineHeight.isSp) style.lineHeight.toDp() else 24.dp) * suggestionLines() + 22.dp)
}

/** Col testo molto grande una frase va a capo invece di perdere la fine. */
@Composable
private fun suggestionLines(): Int = if (LocalDensity.current.fontScale >= 1.6f) 2 else 1

/**
 * Le bolle sopra il campo, come in «Scrivi a Siri»: una colonna a sinistra di capsule di vetro, ognuna larga quanto la sua
 * frase, con l'icona vera dell'app. Un tocco chiede subito ([onAsk]).
 *
 * Nascono dal campo una dopo l'altra, dalla più vicina; [shown] (0–1) è quanto ci sono: 1 quando sono invitate, 0 quando si
 * comincia a scrivere. Se in altezza ne sta una sola ([stacked] falso) stanno in fila, e la fila scorre.
 */
@Composable
internal fun SessionSuggestionsRow(
  suggestions: List<SessionSuggestion>,
  onAsk: (String) -> Unit,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState? = null,
  /** Senza screenshot il vetro non ha niente da sfocare: la bolla si fa quasi piena, o si leggerebbero le righe dietro. */
  blind: Boolean = false,
  stacked: Boolean = true,
  /** C'erano già (una seconda pressione a pop-up aperto): non nascono di nuovo. */
  settled: Boolean = false,
  shown: () -> Float = { 1f },
) {
  val bubbles: @Composable () -> Unit = {
    suggestions.forEachIndexed { index, suggestion ->
      // C-5: ogni bolla tiene il proprio stato dell'icona legato all'id.
      key(suggestion.id) {
        SuggestionBubble(suggestion, onAsk, backdrop, blind, order = if (stacked) suggestions.lastIndex - index else index, settled = settled, shown = shown)
      }
    }
  }
  if (stacked) {
    Column(modifier.testTag(SessionSuggestionTags.Row), verticalArrangement = Arrangement.spacedBy(SuggestionGap)) { bubbles() }
  } else {
    val scroll = rememberScrollState()
    Row(
      modifier.testTag(SessionSuggestionTags.Row).bleeding(RowShadow).fadingEnds(scroll).horizontalScroll(scroll).padding(RowShadow),
      horizontalArrangement = Arrangement.spacedBy(SuggestionGap),
    ) { bubbles() }
  }
}

@Composable
private fun SuggestionBubble(suggestion: SessionSuggestion, onAsk: (String) -> Unit, backdrop: GlassBackdropState?, blind: Boolean, order: Int, settled: Boolean, shown: () -> Float) {
  val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val born = remember { Animatable(if (reducedMotion || settled) 1f else 0f) }
  LaunchedEffect(born) {
    if (born.value == 1f) return@LaunchedEffect
    delay(BirthDelayMillis + order * BirthStepMillis)
    born.animateTo(1f, FluidMotion.fluid())
  }
  Row(
    modifier = Modifier
      .testTag(SessionSuggestionTags.bubble(suggestion.id))
      .graphicsLayer {
        val here = shown()
        val amount = born.value * here
        alpha = amount.coerceIn(0f, 1f)
        scaleX = 0.72f + 0.28f * amount
        scaleY = scaleX
        translationY = (1f - born.value) * 34.dp.toPx() + (1f - here) * 12.dp.toPx()
        transformOrigin = BirthPlace
        // L'ombra del vetro esce dalla bolla: un livello a parte la taglierebbe finché la bolla si muove.
        compositingStrategy = CompositingStrategy.ModulateAlpha
      }
      .heightIn(min = 48.dp)
      .then(if (backdrop != null) Modifier.glassSurface(backdrop, tint = GlassDefaults.floatingTint(), shape = FluidCapsuleShape, role = GlassRole.Floating) else Modifier)
      .background(sessionVeil(dark, LocalFluidSystemContrast.current >= FluidSystemContrast.High || currentFluidReduceTransparency(), if (blind) BlindVeil else BubbleVeil), FluidCapsuleShape)
      // Il nome per TalkBack e' la frase della bolla (il testo qui sotto): l'icona e' decorativa.
      .fluidPressable(onClick = { onAsk(suggestion.prompt) }, role = Role.Button)
      .padding(start = 9.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(11.dp),
  ) {
    SuggestionIcon(suggestion)
    Text(
      suggestion.label,
      style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = suggestionLines(),
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** Disegna più in grande di quanto occupa, di [room] per lato: le ombre ci stanno e i vicini non si spostano. */
private fun Modifier.bleeding(room: Dp): Modifier = layout { measurable, constraints ->
  val extra = room.roundToPx()
  val placeable = measurable.measure(constraints.copy(
    minWidth = 0, minHeight = 0,
    maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra * 2 else constraints.maxWidth,
    maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + extra * 2 else constraints.maxHeight,
  ))
  layout((placeable.width - extra * 2).coerceAtLeast(0), (placeable.height - extra * 2).coerceAtLeast(0)) { placeable.place(-extra, -extra) }
}

/** La fila sfuma dove continua: una bolla tagliata di netto sembra un errore, non un invito a scorrere. */
private fun Modifier.fadingEnds(scroll: ScrollState): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
  drawContent()
  val edge = 28.dp.toPx()
  val before = (scroll.value / edge).coerceIn(0f, 1f)
  val after = ((scroll.maxValue - scroll.value) / edge).coerceIn(0f, 1f)
  // Da destra a sinistra la fila comincia a destra: si scambiano i lati.
  val rtl = layoutDirection == LayoutDirection.Rtl
  val left = if (rtl) after else before
  val right = if (rtl) before else after
  if (left > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - left), Color.Black), 0f, edge), size = size.copy(width = edge), blendMode = BlendMode.DstIn)
  if (right > 0f) drawRect(
    Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - right)), size.width - edge, size.width),
    topLeft = Offset(size.width - edge, 0f), size = size.copy(width = edge), blendMode = BlendMode.DstIn,
  )
}

/** L'icona vera dell'app ([SessionSuggestion.packageName]), letta fuori dal filo principale; finché non c'è, il suo simbolo. */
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
    Image(bitmap, contentDescription = null, modifier = Modifier.size(BubbleIcon))
  } else {
    // Come un'icona vera: un quadrato morbido coi colori di Aria, e il simbolo bianco.
    Box(
      Modifier.size(BubbleIcon).background(Brush.linearGradient(listOf(Color(0xFF9B7BFF), Color(0xFF5A3BEA))), ContinuousCornerShape(9.dp)),
      contentAlignment = Alignment.Center,
    ) { Icon(suggestion.fallbackIcon, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White) }
  }
}

/**
 * Il velo sopra il vetro di una bolla o della scheda: tiene il testo leggibile su qualunque pagina senza spegnere il vetro.
 * Pieno con [opaque] («Riduci trasparenza», contrasto alto).
 */
internal fun sessionVeil(dark: Boolean, opaque: Boolean, strength: Float): Color =
  (if (dark) Color(0xFF26242F) else Color.White).copy(alpha = if (opaque) 1f else strength)

internal const val BubbleVeil = 0.56f
internal const val CardVeil = 0.66f
internal const val BlindVeil = 0.95f

/** Lo spazio attorno alla fila per l'ombra del vetro, che la fila altrimenti taglierebbe. */
private val RowShadow: Dp = 20.dp

private val BubbleIcon: Dp = 30.dp
private const val BirthDelayMillis = 90L
private const val BirthStepMillis = 65L

/** Le bolle crescono dal loro angolo in basso a sinistra, verso il campo. */
private val BirthPlace = TransformOrigin(0.08f, 1f)
private const val IconPx = 96
