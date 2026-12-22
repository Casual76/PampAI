package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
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
import dev.antigravity.fluidengine.aiui.chat.FluidPillAction
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.settings.FluidModelWords
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.pampa.pampai.core.assistant.runtime.*
import dev.pampa.pampai.feature.assistant.theme.*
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
  showActiveAttempt: Boolean = true,
  activeAttempt: kotlinx.coroutines.flow.StateFlow<dev.pampa.pampai.core.assistant.runtime.ModelPolicy?> = selection.activeAttempt,
  launcher: (@Composable (open: () -> Unit) -> Unit)? = null,
  onManageModels: (() -> Unit)? = null,
  /** Senza modelli il foglio dice di controllare le chiavi: con questo c'e' anche il tasto per aprirle. */
  onOpenKeys: (() -> Unit)? = null,
  /**
   * Le impostazioni dell'IA, per «Solo modelli gratuiti» nel menu rapido e nel catalogo completo (verifica 1, impostazioni,
   * rilievo 3). Obbligatorie dal giro 2 (punto 2): Impostazioni → Modelli e l'overlay le dimenticavano, e il loro catalogo
   * mostrava i modelli a pagamento.
   */
  settings: dev.antigravity.fluidengine.ai.keys.AiSettings,
) {
  val state by selection.state.collectAsState()
  val needsImages by selection.imageChoiceNeeded.collectAsState()
  var open by remember(conversationId) { mutableStateOf(false) }
  var quick by remember(conversationId) { mutableStateOf(false) }
  var anchor by remember { mutableStateOf<Rect?>(null) }
  var helper by remember(conversationId) { mutableStateOf(false) }
  var expanded by remember(conversationId) { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  LaunchedEffect(needsImages) {
    if (needsImages) {
      quick = false
      expanded = false
      query = ""
      helper = false
    }
  }
  val active by activeAttempt.collectAsState()
  val policy = state.selected(conversationId)
  val scope = rememberCoroutineScope()
  val showAll = { quick = false; helper = false; expanded = false; query = ""; open = true }
  if (launcher != null) {
    launcher(showAll)
  } else if (!inToolbar) {
    AssistantModelControl(policy?.identity?.let { modelName(it, catalogues) } ?: "Configura un modello", showAll, identity = policy?.identity)
  } else {
    val label = policy?.identity?.let { modelName(it, catalogues) } ?: if (state.options.isEmpty()) "Modello" else "Auto"
    AssistantModelControl(
      label, onClick = { quick = true },
      modifier = Modifier.testTag("aria-toolbar-model").onGloballyPositioned { anchor = it.boundsInRoot() },
      compact = true, identity = policy?.identity,
    )
    FluidGlassModalPortal(
      visible = quick && !needsImages, onDismissRequest = { quick = false },
      origin = { anchor }, presentation = FluidGlassModalPresentation.Popover, paneTitle = "Modello della conversazione",
      compactAdaptation = FluidCompactAdaptation.Popover,
      mode = FluidPresentationMode.Parallel,
      outsideTouch = FluidOutsideTouch.Dismiss,
    ) {
      Column(Modifier.width(340.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        val choices = quickModels(state, conversationId, settings, catalogues)
        if (choices.isEmpty() && freeOnlyHidesSome(state, settings, catalogues)) {
          // Anche «Tutti i modelli» nasconde i modelli a pagamento: la strada utile e' «Gestisci modelli», dove il filtro si spegne.
          MenuRow(label = "Nessun modello gratuito", leading = { OptionMark(AriaGlyph.Models) },
            detail = "«Solo modelli gratuiti» è acceso e il catalogo non ne ha. Puoi spegnerlo in Modelli",
            onClick = onManageModels?.let { manage -> { quick = false; manage() } } ?: showAll)
          MenuDivider()
        }
        choices.forEach { option ->
          val id = option.identity
          MenuRow(
            label = modelName(id, catalogues),
            leading = { ModelMark(id) },
            provider = id.provider,
            trailing = if (id.key in state.favorites) Icons.Rounded.Star else null,
            detail = id.provider.label + " · " + modelCost(id.provider, catalogues[id.provider]?.chat?.firstOrNull { it.id == id.model }),
            checked = policy?.identity == id,
          ) {
            // Scegliere di nuovo il principale azzererebbe il supporto visivo della conversazione.
            if (policy?.identity != id) selection.choose(conversationId, id)
            quick = false
          }
        }
        if (choices.isNotEmpty()) MenuDivider()
        MenuRow(label = "Tutti i modelli", leading = { OptionMark(AriaGlyph.Models) }, detail = "Cambia chi risponde", trailing = Icons.Rounded.ChevronRight, onClick = showAll)
        if (onManageModels != null) {
          MenuDivider()
          MenuRow(label = "Gestisci modelli", leading = { OptionMark(AriaGlyph.Tune) }, detail = "Impostazioni e servizi", trailing = Icons.Rounded.ChevronRight) {
            quick = false
            onManageModels()
          }
        }
      }
    }
  }
  val close = {
    open = false
    selection.imageChoiceNeeded.value = false
  }
  FluidGlassModalPortal(
    visible = open || needsImages,
    onDismissRequest = close,
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = "Scegli modello",
  ) {
    // Solo i modelli in grado di leggere davvero le immagini possono diventare il supporto.
    val visual = needsImages || helper
    val current = if (helper) policy?.helper else policy?.identity
    // Con «Solo modelli gratuiti» acceso anche il catalogo completo nasconde i modelli a pagamento, come il menu rapido:
    // sceglierne uno farebbe rifiutare il primo invio.
    val hiddenByFreeOnly = freeOnlyHidesSome(state, settings, catalogues)
    val groups = remember(state, query, visual, catalogues, settings) {
      val search = query.trim()
      val options = offeredModels(state.options, settings, catalogues).filter {
        (!visual || it.images == ImageCapability.YES) && (search.isEmpty() ||
          it.label.contains(search, ignoreCase = true) ||
          it.identity.key.contains(search, ignoreCase = true) ||
          modelName(it.identity, catalogues).contains(search, ignoreCase = true))
      }
      listOf(
        "Preferiti" to options.filter { it.identity.key in state.favorites },
        "Recenti" to options.filter { it.identity.key !in state.favorites && it.identity.key in state.recent }
          .sortedBy { state.recent.indexOf(it.identity.key) },
        "Tutti i modelli" to options.filter { it.identity.key !in state.favorites && it.identity.key !in state.recent },
      ).filter { it.second.isNotEmpty() }
    }

    LazyColumn(
      modifier = Modifier.testTag("picker-sheet").fillMaxWidth().heightIn(max = 610.dp).imePadding(),
      contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
          Text(
            if (needsImages) "Queste immagini richiedono una scelta" else "Modello della conversazione",
            style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() },
          )
          PickerNote("La scelta vale per questa chat e anche per le nuove. Le richieste già inviate o in coda mantengono il loro modello.")
          if (hiddenByFreeOnly) PickerNote(FREE_ONLY_NOTE)
          if (needsImages) {
            PickerNote("Qui trovi solo modelli che leggono le immagini. La bozza resta nel campo.")
          } else {
            policy?.identity?.let { PickerNote("${modelName(it, catalogues)} · ${it.provider.label}") }
          }
          if (showActiveAttempt) active?.identity?.let {
            PickerNote("Richiesta in corso · ${modelName(it, catalogues)} · ${it.provider.label}")
          }
        }
      }
      if (policy != null) {
        item {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!needsImages) {
              MenuRow(
                leading = { OptionMark(AriaGlyph.Tune) }, label = "Impegno e immagini",
                trailing = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
              ) {
                expanded = !expanded
                if (!expanded) helper = false
              }
            }
            if (expanded && !needsImages) {
              Text("Impegno per i prossimi invii", style = MaterialTheme.typography.labelMedium)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf<ThinkingLevel?>(null) + ThinkingLevel.entries).forEach { effort ->
                  FluidChip(
                    selected = policy.effort == effort, onClick = { selection.effort(conversationId, effort) },
                    modifier = Modifier.heightIn(min = 48.dp), label = when (effort) {
                      null -> "Auto"
                      ThinkingLevel.LOW -> "Basso"
                      ThinkingLevel.MEDIUM -> "Medio"
                      ThinkingLevel.HIGH -> "Alto"
                    },
                  )
                }
              }
            }
            if (expanded || needsImages) {
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FluidChip(label = "Modello principale", selected = !helper,
                  modifier = Modifier.heightIn(min = 48.dp), onClick = { helper = false; query = "" })
                FluidChip(label = "Supporto visivo", selected = helper,
                  modifier = Modifier.heightIn(min = 48.dp), onClick = { helper = true; query = "" })
              }
              if (helper) PickerNote("Anche nelle nuove chat, questo servizio riceverà le immagini. Al modello principale arriverà la descrizione.")
            }
            policy.helper?.let { support ->
              PickerNote("Immagini · ${modelName(support, catalogues)} · ${support.provider.label}")
              TextButton(onClick = { scope.launch { selection.save(conversationId, policy.copy(helper = null)) } }) {
                Text("Disattiva supporto visivo")
              }
            }
          }
        }
      }
      item {
        FluidTextField(value = query, onValueChange = { query = it }, placeholder = "Cerca modello o servizio")
      }
      item {
        // La ricerca e i comandi restano fermi mentre si scorre un catalogo lungo.
        key(query, visual) {
          LazyColumn(Modifier.testTag("picker-catalog").fillMaxWidth().heightIn(max = 304.dp)) {
            if (groups.isEmpty()) item {
              PickerNote(when {
                state.options.isEmpty() -> "Nessun modello disponibile. Controlla le chiavi e aggiorna il catalogo."
                hiddenByFreeOnly && query.isBlank() -> "Nessun modello gratuito disponibile. Puoi spegnere «Solo modelli gratuiti» in Modelli."
                visual && query.isBlank() -> "Nessun modello disponibile per le immagini."
                else -> "Nessun modello trovato"
              }, MaterialTheme.colorScheme.onSurface)
              if (state.options.isEmpty() && onOpenKeys != null) {
                FluidPillAction(Icons.Rounded.Key, OPEN_KEYS_LABEL, onClick = { close(); onOpenKeys() })
              }
            }
            groups.forEach { (title, models) ->
              item(key = "group-$title") {
                Text(title, style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.semantics { heading() }.padding(vertical = 8.dp))
              }
              items(models, key = { it.identity.key }) { option ->
                ModelChoice(
                  option = option, catalogues = catalogues,
                  chosen = current == option.identity, favorite = option.identity.key in state.favorites,
                  details = expanded,
                  onFavorite = { selection.favorite(option.identity) },
                  onChoose = {
                    if (helper || needsImages || policy?.identity != option.identity) {
                      selection.choose(conversationId, option.identity, helper)
                    }
                    open = false
                  },
                )
              }
            }
          }
        }
      }
      item {
        FluidButton("Chiudi", onClick = close, style = FluidButtonStyle.Tinted, fillWidth = true)
      }
    }
  }
}

@Composable
private fun PickerNote(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
  Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
}

@Composable
private fun ModelChoice(
  option: ModelOption,
  catalogues: Map<ProviderId, ModelCatalogue>,
  chosen: Boolean,
  favorite: Boolean,
  details: Boolean,
  onChoose: () -> Unit,
  onFavorite: () -> Unit,
) {
  val id = option.identity
  val title = if (id.provider in catalogues) modelName(id, catalogues) else option.label
  val info = catalogues[id.provider]?.chat?.firstOrNull { it.id == id.model }
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
    Row(
      Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = chosen }
        .fluidPressable(onClick = onChoose, role = Role.RadioButton, grip = FluidPressGrip.YieldsToScroll)
        .padding(vertical = 10.dp),
      verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
      ModelMark(id, 36.dp)
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        val description = if (details) modelDetail(id, option.images, catalogues)
        else modelCost(id.provider, info) + if (option.images == ImageCapability.YES) " · Foto" else ""
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          BrandMark(id.provider.brand, 16.dp)
          Text("${id.provider.label} · $description",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      // Lo stato `selected` della riga lo dice gia': l'icona e' solo disegno, se no TalkBack ripete «Selezionato».
      if (chosen) Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp))
    }
    Box(
      modifier = Modifier.size(48.dp).semantics {
        contentDescription = if (favorite) "Rimuovi $title dai preferiti" else "Aggiungi $title ai preferiti"
        toggleableState = if (favorite) ToggleableState.On else ToggleableState.Off
      }.fluidPressable(onClick = onFavorite, role = Role.Checkbox, grip = FluidPressGrip.YieldsToScroll),
      contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
      Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, contentDescription = null,
        modifier = Modifier.size(22.dp), tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

/**
 * Solo scelte già disponibili. Il catalogo completo conserva filtri, preferiti, impegno e supporto visivo. Con «Solo modelli
 * gratuiti» acceso ([settings]) i modelli a pagamento di OpenRouter non si propongono, come nel resto dell'app ([offeredModels]).
 */
internal fun quickModels(
  state: ModelPickerState,
  conversationId: Long?,
  settings: dev.antigravity.fluidengine.ai.keys.AiSettings,
  catalogues: Map<ProviderId, ModelCatalogue> = emptyMap(),
): List<ModelOption> {
  val options = offeredModels(state.options, settings, catalogues).associateBy { it.identity.key }
  val keys = buildList {
    state.selected(conversationId)?.identity?.key?.let { add(it) }
    addAll(state.favorites)
    addAll(state.recent)
    addAll(options.keys)
  }
  return keys.asSequence().distinct().mapNotNull(options::get).take(4).toList()
}

/** La nota del catalogo quando «Solo modelli gratuiti» toglie qualcosa: la stessa nella chat, in Modelli e nell'overlay. */
internal const val FREE_ONLY_NOTE = "«Solo modelli gratuiti» è acceso: i modelli a pagamento non compaiono."

/**
 * F6b1, giro 2, punto 2 · I modelli che PampAI propone con le impostazioni di adesso: con «Solo modelli gratuiti» acceso,
 * niente modelli a pagamento di OpenRouter (Groq e Gemini restano: sono gratuiti fino al tetto della chiave). E' la sola
 * regola per il menu rapido e per il catalogo completo, che si apre dalla chat, da Impostazioni → Modelli e dall'overlay.
 */
internal fun offeredModels(
  options: List<ModelOption>,
  settings: dev.antigravity.fluidengine.ai.keys.AiSettings,
  catalogues: Map<ProviderId, ModelCatalogue>,
): List<ModelOption> = options.filter { allowedByFreeOnly(it.identity, settings, catalogues) }

/** Il modello si può proporre con le impostazioni di adesso: fuori da OpenRouter, o gratuito, o col filtro spento. */
private fun allowedByFreeOnly(id: ExactModel, settings: dev.antigravity.fluidengine.ai.keys.AiSettings, catalogues: Map<ProviderId, ModelCatalogue>) =
  !dev.antigravity.fluidengine.ai.keys.AiFreeOnly.applies(settings, id.provider) ||
    dev.antigravity.fluidengine.ai.keys.AiFreeOnly.isFree(id.model, catalogues[id.provider])

/** «Solo modelli gratuiti» toglie almeno un modello. */
internal fun freeOnlyHidesSome(state: ModelPickerState, settings: dev.antigravity.fluidengine.ai.keys.AiSettings, catalogues: Map<ProviderId, ModelCatalogue>) =
  offeredModels(state.options, settings, catalogues).size < state.options.size
