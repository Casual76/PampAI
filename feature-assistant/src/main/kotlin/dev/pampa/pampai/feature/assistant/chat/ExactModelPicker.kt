package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.settings.FluidModelWords
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.pampa.pampai.core.assistant.runtime.*
import kotlinx.coroutines.launch

/**
 * F12.pampai.6b1 (§ 5.1) · Le parole dei modelli in italiano (PA-08): PampAI e' in italiano anche su un telefono inglese.
 */
internal val AriaModelStrings: FluidAiSettingsStrings get() = FluidAiSettingsStrings.of(FluidLanguage.Italian)

/** Il nome umano di un modello («Qwen 3.8 27B», «Gratuiti a rotazione»), col catalogo del suo servizio. */
internal fun modelName(identity: ExactModel, catalogues: Map<ProviderId, ModelCatalogue>): String =
  FluidModelWords.name(identity.provider, identity.model, catalogues[identity.provider], AriaModelStrings)

/**
 * La riga piccola sotto il nome nel foglio «Scegli modello»: i tratti e il prezzo a parole (senza la quota, che vorrebbe le
 * impostazioni: «Gratis, con un tetto al giorno», «Circa 0,3 centesimi a domanda»), le immagini, e in coda il codice
 * `provider/model` per chi lo cerca. Mai un numero inventato.
 */
internal fun modelDetail(identity: ExactModel, images: ImageCapability, catalogues: Map<ProviderId, ModelCatalogue>): String {
  val info = catalogues[identity.provider]?.chat?.firstOrNull { it.id == identity.model }
  val traits = info?.let { FluidModelWords.traits(identity.provider, it, AriaModelStrings) }.orEmpty()
  val cost = modelCost(identity.provider, info)
  val imageLabel = when (images) {
    ImageCapability.YES -> "immagini supportate"
    ImageCapability.NO -> "senza immagini"
    ImageCapability.UNKNOWN -> "supporto immagini non verificato"
  }
  return (traits + cost + imageLabel + "${identity.provider.id}/${identity.model}").joinToString(" · ")
}

/**
 * F12.pampai.6b1 (giro 1, Sonnet 3) · Il prezzo a parole, **mai una gratuita' inventata**. Con un prezzo nel catalogo le parole
 * dell'engine («Circa 0,3 centesimi a domanda»); un modello che il catalogo dice gratuito, o un modello del catalogo di Groq
 * o di Gemini (la chiave gratuita ha un tetto al giorno: la stessa regola di `AiFileCost.of` dell'engine), «Gratis, con un
 * tetto al giorno». Senza dati (catalogo non ancora caricato, modello fuori catalogo, servizio senza chiave, un modello di
 * OpenRouter senza prezzo) [MODEL_PRICE_UNKNOWN].
 */
internal fun modelCost(provider: ProviderId, info: dev.antigravity.fluidengine.ai.provider.ModelInfo?): String = when {
  info == null -> MODEL_PRICE_UNKNOWN
  dev.antigravity.fluidengine.ai.provider.AiModelCost.centsPerQuestion(info) != null -> FluidModelWords.cost(info, quota = null, strings = AriaModelStrings)
  info.free || provider == ProviderId.GROQ || provider == ProviderId.GEMINI -> AriaModelStrings.costFreeTier
  else -> MODEL_PRICE_UNKNOWN
}

/** Il prezzo di un modello di cui non si sa niente. */
internal const val MODEL_PRICE_UNKNOWN = "Prezzo non noto"

/** The same catalog and explicit vision consent on both app and overlay. */
@Composable
internal fun ExactModelControl(
  selection: ModelSelection,
  conversationId: Long?,
  /** F12.pampai.6b1 (§ 5.1) · I cataloghi dei servizi, per i nomi umani dei modelli. */
  catalogues: Map<ProviderId, ModelCatalogue> = emptyMap(),
  inToolbar: Boolean = false,
) {
  val state by selection.state.collectAsState()
  val needsImages by selection.imageChoiceNeeded.collectAsState()
  var open by remember(conversationId) { mutableStateOf(false) }
  var quick by remember(conversationId) { mutableStateOf(false) }
  var anchor by remember { mutableStateOf<Rect?>(null) }
  var helper by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  LaunchedEffect(needsImages) {
    if (needsImages) {
      quick = false
      query = ""
      helper = false
    }
  }
  val active by selection.activeAttempt.collectAsState()
  val policy = state.selected(conversationId)
  val scope = rememberCoroutineScope()
  val showAll = { quick = false; helper = false; query = ""; open = true }
  if (!inToolbar) {
    AssistantModelControl(policy?.identity?.let { modelName(it, catalogues) } ?: "Configura un modello", showAll)
  } else {
    val label = policy?.identity?.let { modelName(it, catalogues) } ?: if (state.options.isEmpty()) "Modello" else "Auto"
    AssistantModelControl(
      label, onClick = { quick = true },
      modifier = Modifier.testTag("aria-toolbar-model").onGloballyPositioned { anchor = it.boundsInRoot() },
      compact = true,
    )
    FluidGlassModalPortal(
      visible = quick && !needsImages, onDismissRequest = { quick = false },
      origin = { anchor }, presentation = FluidGlassModalPresentation.Popover, paneTitle = "Modello della conversazione",
    ) {
      Column(Modifier.widthIn(max = 300.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        val choices = quickModels(state, conversationId)
        choices.forEach { option ->
          val id = option.identity
          MenuRow(
            if (id.key in state.favorites) Icons.Rounded.Star else Icons.Rounded.AutoAwesome,
            modelName(id, catalogues),
            detail = id.provider.label + " · " + modelCost(id.provider, catalogues[id.provider]?.chat?.firstOrNull { it.id == id.model }),
            checked = policy?.identity == id,
          ) {
            // Scegliere di nuovo il principale azzererebbe il supporto visivo della conversazione.
            if (policy?.identity != id) selection.choose(conversationId, id)
            quick = false
          }
        }
        if (choices.isNotEmpty()) MenuDivider()
        MenuRow(Icons.Rounded.Tune, "Tutti i modelli", trailing = Icons.Rounded.ChevronRight, onClick = showAll)
      }
    }
  }
  FluidGlassModalPortal(visible = open || needsImages, onDismissRequest = { open = false; selection.imageChoiceNeeded.value = false }, presentation = FluidGlassModalPresentation.Sheet, paneTitle = "Scegli modello") {
    LazyColumn(Modifier.testTag("picker-sheet").fillMaxWidth().heightIn(max = 560.dp).imePadding(), contentPadding = PaddingValues(16.dp)) {
      item { Column {
      Text(if (needsImages) "Queste immagini richiedono una scelta" else "Modello della conversazione", style = MaterialTheme.typography.titleMedium)
      active?.let { Text("Tentativo attivo: ${modelName(it.identity, catalogues)}", style = MaterialTheme.typography.bodySmall) }
      policy?.helper?.let { Text("Supporto visivo scelto: ${modelName(it, catalogues)}", style = MaterialTheme.typography.bodySmall) }
      policy?.takeIf { it.helper != null }?.let { selected ->
        TextButton(onClick = { scope.launch { selection.save(conversationId, selected.copy(helper = null)) } }) {
          Text("Disattiva supporto visivo")
        }
      }
      if (needsImages) Text("Solo modelli con supporto immagini verificato. La bozza resta disponibile.", style = MaterialTheme.typography.bodySmall)
      policy?.let { Text("Selezionato: ${modelName(it.identity, catalogues)}", style = MaterialTheme.typography.bodySmall) }
      Text("Impegno per i prossimi invii", style = MaterialTheme.typography.labelMedium)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (listOf<ThinkingLevel?>(null) + ThinkingLevel.entries).forEach { effort ->
          FluidChip(selected = policy?.effort == effort, onClick = { selection.effort(conversationId, effort) },
            modifier = Modifier.heightIn(min = 48.dp), label = when (effort) {
              null -> "Auto"; ThinkingLevel.LOW -> "Basso"; ThinkingLevel.MEDIUM -> "Medio"; ThinkingLevel.HIGH -> "Alto"
            })
        }
      }
      TextButton(onClick = { helper = !helper }) { Text(if (helper) "Modello principale" else "Supporto visivo") }
      if (helper) Text("Invia le immagini al supporto scelto. Il principale riceve una descrizione dichiarata, senza pixel.", style = MaterialTheme.typography.bodySmall)
      FluidTextField(value = query, onValueChange = { query = it }, placeholder = "Cerca modello o provider")
      if (state.options.isEmpty()) Text("Configura e verifica un provider nelle impostazioni.")
      } }
      item {
        LazyColumn(Modifier.testTag("picker-catalog").fillMaxWidth().heightIn(max = 280.dp)) {
          val options = state.options.filter {
            (!needsImages && !helper || it.images == ImageCapability.YES) &&
              (it.label + it.identity.key).contains(query, true)
          }
          val groups = listOf(
            "Preferiti" to options.filter { it.identity.key in state.favorites },
            "Recenti" to options.filter { it.identity.key !in state.favorites && it.identity.key in state.recent }
              .sortedBy { state.recent.indexOf(it.identity.key) },
            "Tutti i modelli" to options.filter { it.identity.key !in state.favorites && it.identity.key !in state.recent },
          )
          if (options.isEmpty() && state.options.isNotEmpty()) item { Text("Nessun modello trovato") }
          groups.forEach { (title, models) ->
            if (models.isNotEmpty()) item(key = "group-$title") {
              Text(title, style = MaterialTheme.typography.labelMedium, modifier = Modifier.semantics { heading() }.padding(vertical = 8.dp))
            }
            items(models, key = { it.identity.key }) { option ->
          Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = option.identity == (if (helper) policy?.helper else policy?.identity) }.fluidPressable(onClick = { if (helper || needsImages || policy?.identity != option.identity) selection.choose(conversationId, option.identity, helper); open = false }).padding(vertical = 12.dp)) {
              // Il nome umano in grande; sotto i tratti, il prezzo a parole e in coda il codice.
              Text(catalogues[option.identity.provider]?.let { modelName(option.identity, catalogues) } ?: option.label, style = MaterialTheme.typography.bodyLarge)
              Text(modelDetail(option.identity, option.images, catalogues), style = MaterialTheme.typography.labelSmall)
            }
            val favorite = option.identity.key in state.favorites
            TextButton(
              onClick = { selection.favorite(option.identity) },
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics {
                contentDescription = if (favorite) "Rimuovi ${option.label} dai preferiti" else "Aggiungi ${option.label} ai preferiti"
                role = Role.Checkbox
                toggleableState = if (favorite) ToggleableState.On else ToggleableState.Off
              },
            ) { Text(if (favorite) "\u2605" else "\u2606") }
          }
            }
          }
        }
      }
      item { Column {
      TextButton(onClick = { open = false; selection.imageChoiceNeeded.value = false }) { Text("Chiudi") }
      } }
    }
  }
}

/** Solo scelte già disponibili. Il catalogo completo conserva filtri, preferiti, impegno e supporto visivo. */
internal fun quickModels(state: ModelPickerState, conversationId: Long?): List<ModelOption> {
  val options = state.options.associateBy { it.identity.key }
  val keys = buildList {
    state.selected(conversationId)?.identity?.key?.let { add(it) }
    addAll(state.favorites)
    addAll(state.recent)
    addAll(options.keys)
  }
  return keys.asSequence().distinct().mapNotNull(options::get).take(4).toList()
}
