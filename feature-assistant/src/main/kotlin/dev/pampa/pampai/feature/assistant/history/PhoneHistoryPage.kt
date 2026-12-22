package dev.pampa.pampai.feature.assistant.history

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidSearchLabels
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.pampa.pampai.feature.assistant.chat.ariaBottomClearance

/** Le stesse parole per il campo della ricerca, sul telefono e nel cassetto del tablet. */
internal const val HistorySearchPrompt = "Cerca nelle conversazioni"

private val SearchLabels = FluidSearchLabels(search = HistorySearchPrompt, close = "Chiudi ricerca")

/** Un'intera destinazione del NavHost. La lista registra il fondale sotto ai due comandi in basso. */
@Composable
internal fun PhoneHistoryPage(
  query: String,
  onQuery: (String) -> Unit,
  onBack: () -> Unit,
  onNewChat: () -> Unit,
  menu: () -> List<FluidContextAction>,
  history: LazyListScope.() -> Unit,
) {
  var searching by rememberSaveable { mutableStateOf(false) }
  val expanded = searching || query.isNotEmpty()
  val library = rememberLazyListState()
  val results = rememberLazyListState()
  val filtering = query.trim().length >= DrawerSearchMinChars
  LaunchedEffect(query) { if (filtering) results.scrollToItem(0) }
  FluidScreen(
    title = "Conversazioni",
    modifier = Modifier.fillMaxSize().testTag("aria-history-page").semantics { paneTitle = "Conversazioni" },
    listState = if (filtering) results else library,
    horizontalPadding = 12.dp,
    itemSpacing = 4.dp,
    extraBottomPadding = 68.dp,
    onBack = onBack,
    toolbar = {
      title(FluidToolbarTitleMode.Inline)
      action("aria-menu", Icons.Rounded.Menu, "Menu di Aria", menu = menu)
    },
    overlay = { backdrop ->
      Row(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
          .navigationBarsPadding().imePadding().ariaBottomClearance()
          .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(Modifier.weight(1f).padding(end = 12.dp)) {
          FluidSearchField(
            query = query,
            onQueryChange = onQuery,
            modifier = if (expanded) Modifier.testTag(DrawerTags.Search) else Modifier,
            backdrop = backdrop,
            placeholder = HistorySearchPrompt,
            labels = SearchLabels,
            expanded = expanded,
            onExpandedChange = { open ->
              searching = open
              if (!open) onQuery("")
            },
          )
        }
        FluidGlassIconButton(onClick = onNewChat, size = 48.dp, backdrop = backdrop,
          modifier = Modifier.testTag(DrawerTags.NewChat)) {
          Icon(Icons.Rounded.Edit, "Nuova chat")
        }
      }
    },
  ) {
    item(key = "history-top") { Spacer(Modifier.height(12.dp)) }
    history()
    item(key = "history-ime") {
      Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime.exclude(WindowInsets.navigationBars)))
    }
  }
}
