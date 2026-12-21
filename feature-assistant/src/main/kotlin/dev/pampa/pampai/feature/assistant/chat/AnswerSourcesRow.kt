package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.icons.Apps
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MusicNote
import dev.antigravity.fluidengine.ui.fluid.icons.Public
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.core.assistant.sources.WebSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** F12.pampai.7a · Le parole della riga e del foglio delle fonti. */
internal object AnswerSourceTexts {
  const val SHEET_TITLE = "Fonti"
  const val CLOSE = "Chiudi"
  const val APPS = "App"
  const val WEB = "Pagine web"
  const val GOOGLE = "Fonti trovate tramite Ricerca Google"
  const val GOOGLE_ROW = "Trovata con Ricerca Google"
  const val OPENING = "Apro la pagina…"
  const val MAX_APP_PILLS = 3

  fun pill(count: Int): String = "Fonti · $count"

  fun pillDescription(count: Int): String = if (count == 1) "Fonti: 1 fonte, apri l'elenco" else "Fonti: $count fonti, apri l'elenco"
}

/**
 * F12.pampai.7a + 7b · Le app da mostrare come pillole sotto la risposta: quelle non gia' rappresentate da una ricevuta
 * visibile ([coveredTools]) o dalla scheda intelligente principale ([coveredSources]), una per app. Se la stessa app ha
 * un secondo deep link distinto oltre alla scheda, non si duplica la pillola app ma compare «Fonti · N».
 */
internal fun answerAppPills(
  sources: AnswerSourceSet,
  coveredTools: Set<String>,
  coveredSources: Set<AppSourceRef> = emptySet(),
): List<AppSourceRef> {
  val coveredAppKeys = coveredSources.mapNotNullTo(HashSet()) { it.appPackage ?: it.system }
  return sources.apps
    .filterNot { it.toolName in coveredTools || it in coveredSources || (it.appPackage ?: it.system) in coveredAppKeys }
    .distinctBy { it.appPackage ?: it.system }
}

/** Vero se sotto la risposta serve la pillola «Fonti · N»: ci sono pagine web, piu' app di quante pillole stanno o piu' link per una stessa app. */
internal fun answerSourcesPill(
  sources: AnswerSourceSet,
  coveredTools: Set<String>,
  coveredSources: Set<AppSourceRef> = emptySet(),
): Boolean {
  val visibleApps = sources.apps.filterNot { it.toolName in coveredTools || it in coveredSources }
  val pills = answerAppPills(sources, coveredTools, coveredSources)
  return sources.web.isNotEmpty() || pills.size > AnswerSourceTexts.MAX_APP_PILLS || visibleApps.size > pills.size
}

/** Il glifo Fluid di una fonte d'app, quando l'icona vera non c'e'. */
internal fun appSourceGlyph(source: AppSourceRef): ImageVector = when (source.system) {
  AnswerSources.SYSTEM_CALENDAR -> FluidIcons.CalendarMonth
  AnswerSources.SYSTEM_CLOCK -> FluidIcons.Schedule
  AnswerSources.SYSTEM_FLUIDIFY -> FluidIcons.MusicNote
  else -> FluidIcons.Apps
}

/**
 * F12.pampai.7a (B7, P-41) · Sotto la risposta, dopo le ricevute: le app da cui viene la risposta (pillole con l'icona vera,
 * apribili a un tocco) e la pillola **«Fonti · N»** che apre il foglio con tutte le fonti. Niente numeri sintetici nel testo.
 * Solo componenti Fluid (niente ripple Material); i nomi stanno nel testo, cosi' TalkBack li legge.
 */
@Composable
internal fun AnswerSourcesRow(
  sources: AnswerSourceSet,
  coveredTools: Set<String>,
  modifier: Modifier = Modifier,
  coveredSources: Set<AppSourceRef> = emptySet(),
) {
  val pills = remember(sources, coveredTools, coveredSources) { answerAppPills(sources, coveredTools, coveredSources) }
  val showPill = remember(sources, coveredTools, coveredSources) { answerSourcesPill(sources, coveredTools, coveredSources) }
  if (pills.isEmpty() && !showPill) return
  val opener = rememberAnswerSourceOpener()
  val scope = rememberCoroutineScope()
  var open by rememberSaveable { mutableStateOf(false) }
  var notice by remember(sources) { mutableStateOf<String?>(null) }
  Column(modifier.fillMaxWidth().padding(vertical = FluidMetrics.GroupSpacing).testTag(ANSWER_SOURCES_TAG)) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(FluidMetrics.GlassSpacing), verticalArrangement = Arrangement.spacedBy(FluidMetrics.GlassSpacing)) {
      pills.take(AnswerSourceTexts.MAX_APP_PILLS).forEach { app ->
        key(app.appPackage, app.system, app.uri) {
          FluidChip(
            label = app.appLabel,
            selected = false,
            onClick = { scope.launch { notice = openSafely { opener.app(app) } } },
            leading = { AnswerSourceIcon(app.appPackage, appSourceGlyph(app), size = 18.dp) },
            modifier = Modifier.testTag(ANSWER_SOURCE_APP_TAG),
          )
        }
      }
      if (showPill) {
        val description = AnswerSourceTexts.pillDescription(sources.count)
        FluidChip(
          label = AnswerSourceTexts.pill(sources.count),
          selected = false,
          onClick = { open = true },
          leading = { FluidIcon(FluidIcons.Public, contentDescription = null, size = 18.dp) },
          modifier = Modifier.testTag(ANSWER_SOURCES_PILL_TAG).semantics { contentDescription = description },
        )
      }
    }
    notice?.let { text ->
      Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
      )
    }
  }
  if (showPill) AnswerSourcesSheet(sources, open, onDismiss = { open = false }, opener = opener)
}

/**
 * F12.pampai.7a (B7) · Il foglio «Fonti»: le app e le pagine web della risposta in gruppi Fluid. Una fonte del grounding di
 * Gemini mostra il suo dominio pulito e, al tocco, si risolve con uno stato leggero sulla riga («Apro la pagina…», niente
 * animazione); chiudere il foglio annulla la risoluzione. In fondo, se serve, «Fonti trovate tramite Ricerca Google».
 */
@Composable
internal fun AnswerSourcesSheet(sources: AnswerSourceSet, visible: Boolean, onDismiss: () -> Unit, opener: AnswerSourceOpener) {
  val scope = rememberCoroutineScope()
  var resolving by remember { mutableStateOf<String?>(null) }
  var job by remember { mutableStateOf<Job?>(null) }
  var notice by remember { mutableStateOf<String?>(null) }
  val close = {
    job?.cancel()
    job = null
    resolving = null
    notice = null
    onDismiss()
  }
  DisposableEffect(Unit) { onDispose { job?.cancel() } }
  val mixed = sources.apps.isNotEmpty() && sources.web.isNotEmpty()
  val title = when {
    mixed -> AnswerSourceTexts.SHEET_TITLE
    sources.web.isNotEmpty() -> AnswerSourceTexts.WEB
    else -> AnswerSourceTexts.APPS
  }
  // Il portale misura il contenuto fino al limite Fluid. Scorre solo l'elenco, con titolo e Chiudi fermi.
  FluidGlassModalPortal(
    visible = visible,
    onDismissRequest = close,
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = title,
  ) {
    FluidSheetScaffold(
      title = title,
      modifier = Modifier.testTag(ANSWER_SOURCES_SHEET_TAG),
      actions = {
        FluidButton(AnswerSourceTexts.CLOSE, onClick = close, style = FluidButtonStyle.Tinted, fillWidth = true)
      },
    ) {
      if (sources.apps.isNotEmpty()) {
        if (mixed) SourcesHeading(AnswerSourceTexts.APPS)
        FluidListGroup(glass = true) {
          sources.apps.forEachIndexed { index, app ->
            if (index > 0) FluidListDivider()
            val rowTitle = app.title ?: app.appLabel
            FluidListRow(
              title = rowTitle,
              subtitle = app.appLabel.takeIf { it != rowTitle }.orEmpty(),
              leading = { AnswerSourceIcon(app.appPackage, appSourceGlyph(app)) },
              onClick = { scope.launch { notice = openSafely { opener.app(app) } } },
              modifier = Modifier.testTag(ANSWER_SOURCE_ROW_TAG),
            )
          }
        }
      }
      if (sources.web.isNotEmpty()) {
        if (mixed) SourcesHeading(AnswerSourceTexts.WEB)
        FluidListGroup(glass = true) {
          sources.web.forEachIndexed { index, source ->
            if (index > 0) FluidListDivider()
            WebSourceRow(source, busy = resolving == source.url, onOpen = {
              if (resolving == null) {
                resolving = source.url
                job = scope.launch {
                  try {
                    notice = openSafely { opener.web(source) }
                  } finally {
                    if (resolving == source.url) resolving = null
                  }
                }
              }
            })
          }
        }
      }
      notice?.let { text ->
        Text(
          text,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
      }
      if (sources.googleGrounded) {
        Text(
          AnswerSourceTexts.GOOGLE,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 4.dp).testTag(ANSWER_SOURCES_GOOGLE_TAG),
        )
      }
    }
  }
}

/** L'apertura di una fonte, mai un'eccezione verso la UI (l'annullamento passa sempre). */
internal suspend fun openSafely(block: suspend () -> String): String = try {
  block()
} catch (e: kotlinx.coroutines.CancellationException) {
  throw e
} catch (e: Exception) {
  "Fonte non disponibile"
}

/** Una pagina web nel foglio: il titolo, il dominio pulito (mai il rinvio di Google), lo stato leggero mentre si apre. */
@Composable
private fun WebSourceRow(source: WebSource, busy: Boolean, onOpen: () -> Unit) {
  val subtitle = if (busy) AnswerSourceTexts.OPENING else {
    val detail = if (source.isGroundingRedirect) AnswerSourceTexts.GOOGLE_ROW else source.snippet
    listOfNotNull(source.domain, detail)
      .filterNot { it.isBlank() || it.equals(source.title, ignoreCase = true) }
      .distinct().joinToString(" · ")
  }
  key(source.url) {
    FluidListRow(
      title = source.title,
      subtitle = subtitle,
      leading = { FluidIcon(FluidIcons.Public, contentDescription = null, size = 20.dp) },
      onClick = onOpen,
      titleMaxLines = 2,
      subtitleMaxLines = 2,
      modifier = Modifier.testTag(ANSWER_SOURCE_ROW_TAG),
    )
  }
}

@Composable
private fun SourcesHeading(text: String) {
  Text(
    text,
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.semantics { heading() },
  )
}

internal const val ANSWER_SOURCES_TAG = "answer-sources"
internal const val ANSWER_SOURCES_PILL_TAG = "answer-sources-pill"
internal const val ANSWER_SOURCE_APP_TAG = "answer-source-app"
internal const val ANSWER_SOURCES_SHEET_TAG = "answer-sources-sheet"
internal const val ANSWER_SOURCE_ROW_TAG = "answer-source-row"
internal const val ANSWER_SOURCES_GOOGLE_TAG = "answer-sources-google"
