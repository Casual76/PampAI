package dev.pampa.pampai.core.assistant.tools.aria

import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolText
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.permissions.SpecialAccess
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.settings.InMemorySettingChangesFiles
import dev.pampa.pampai.core.assistant.settings.PampaiSettingCatalog
import dev.pampa.pampai.core.assistant.settings.SettingChangeExecutor
import dev.pampa.pampai.core.assistant.settings.SettingChangesStore
import dev.pampa.pampai.core.assistant.settings.SettingClass
import dev.pampa.pampai.core.assistant.settings.SettingEntry
import dev.pampa.pampai.core.assistant.settings.SettingPorts
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.usage.UsageCostTotals
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject

/**
 * Come e' impostata PampAI adesso, in parole: per "che modello usi?", "le azioni sono attive?".
 *
 * F12.pampai.20b · Legge **dal catalogo unico** ([PampaiSettingCatalog]): per ogni voce il nome, la chiave di `imposta`, il
 * valore di adesso, i valori ammessi e la classe del cambio. Si legge anche col telefono bloccato (`LockscreenPolicy`): allora,
 * come per le altre app (PA-21), niente dati personali ne' nomi di app collegate, e dice che da bloccato non si cambia niente.
 */
class ImpostazioniPampaiTool : AiTool<PampaiToolContext> {
  override val name = NAME
  override val group: AiToolGroup = PampaiGroup.ARIA
  override val description = "Legge le impostazioni di PampAI dal catalogo: per ognuna il nome, la chiave per `imposta`, il valore di adesso e i valori ammessi. " +
    "Per \"che modello usi?\", \"le azioni sono attive?\" e prima di cambiare qualcosa con `imposta`."
  override val parameters = Schema.obj(mapOf("sezione" to Schema.str("una sezione sola (facoltativo)", enum = PampaiSettingCatalog.SECTIONS)))

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val restricted = ctx.locked || ctx.fromExternalApp || ctx.surface == Surface.ASSIST
    val section = args.str("sezione")?.takeIf { it in PampaiSettingCatalog.SECTIONS }
    val reader = ctx.settingChanges ?: readerFor(ctx)
    val sections = section?.let(::listOf) ?: PampaiSettingCatalog.SECTIONS
    val values = sections.associateWith { s ->
      PampaiSettingCatalog.inSection(s).map { e -> e to runCatching { reader.currentLabel(e, ctx.conversationId, restricted) }.getOrNull() }
    }
    return ToolText.output(if (section == null) 7_500 else 3_000) {
      if (restricted) line("nota", if (ctx.locked) LOCKED_NOTE else EXTERNAL_NOTE)
      values.forEach { (s, entries) ->
        line("— $s")
        entries.forEach { (e, current) -> line("${e.title} [${e.key}]", describe(e, current)) }
        if (s == "permessi" && !restricted) permissionLines(ctx)
      }
      if (!restricted) line("cambiare", "con `imposta` (chiave e valore qui sopra); la pagina: [[impostazioni:aria]]")
    }
  }

  private fun describe(entry: SettingEntry, current: String?): String {
    val kind = when (entry.settingClass) {
      SettingClass.IMMEDIATE -> "subito con Annulla"
      SettingClass.CONFIRM_TAP -> "con un tocco"
      SettingClass.CONDITIONAL -> "subito o con un tocco"
    }
    return listOfNotNull(current?.let { "adesso: $it" }, "valori: ${entry.allowedValues}", kind, "si dice: ${entry.aliases.take(2).joinToString(", ")}")
      .joinToString(" · ")
  }

  private fun ToolText.Builder.permissionLines(ctx: PampaiToolContext) {
    SpecialAccess.entries.forEach { line(it.label, if (it.granted(ctx.app)) "attivo" else "non attivo") }
    val runtime = mapOf(
      "calendario" to arrayOf(android.Manifest.permission.READ_CALENDAR), "contatti" to arrayOf(android.Manifest.permission.READ_CONTACTS),
      "telefonate" to arrayOf(android.Manifest.permission.CALL_PHONE), "posizione" to arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION),
      "microfono" to arrayOf(android.Manifest.permission.RECORD_AUDIO),
    )
    runtime.forEach { (label, perms) -> line("permesso $label", if (ctx.permissions.has(*perms)) "concesso" else "non concesso") }
  }

  /** Senza l'esecutore (le domande delle altre app): uno solo per leggere, sugli stessi store, che non scrive mai. */
  private fun readerFor(ctx: PampaiToolContext): SettingChangeExecutor = SettingChangeExecutor(
    ctx.settings, ctx.aiSettings, EngineSettingsStore(ctx.app), PersonalityStore(InMemoryPersonalityFiles()),
    SettingChangesStore(InMemorySettingChangesFiles()), ctx.conversations, SettingPorts.None, ctx.now, { "" },
  )

  companion object {
    const val NAME = "impostazioni_pampai"
    const val LOCKED_NOTE = "telefono bloccato: leggo solo le impostazioni, senza dati personali; per cambiarle va sbloccato il telefono."
    const val EXTERNAL_NOTE = "domanda da un'altra app: leggo solo le impostazioni, senza dati personali, e da qui non si cambiano."
  }
}

/** Quanto ha consumato Aria: richieste, token, costo stimato, per servizio e modello. */
class ConsumoTool : AiTool<PampaiToolContext> {
  override val name = "consumo"
  override val group: AiToolGroup = PampaiGroup.ARIA
  override val description = "I consumi di Aria oggi, questa settimana o questo mese: richieste, token, costo stimato, errori di limite, per servizio. Per \"quanto ho speso?\", \"quante richieste ho fatto oggi?\"."
  override val parameters = Schema.obj(mapOf("periodo" to Schema.str("il periodo (default oggi)", enum = listOf("oggi", "settimana", "mese"))))

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val now = ZonedDateTime.now(ctx.zone)
    val period = args.str("periodo") ?: "oggi"
    val from = when (period) {
      "settimana" -> now.toLocalDate().minusDays(6).atStartOfDay(ctx.zone)
      "mese" -> now.toLocalDate().withDayOfMonth(1).atStartOfDay(ctx.zone)
      else -> now.toLocalDate().atStartOfDay(ctx.zone)
    }.toInstant().toEpochMilli()
    val events = ctx.usage.observeSince(from).first()
    if (events.isEmpty()) return ToolText.output { line("consumo ($period)", "nessuna richiesta") }
    return ToolText.output(3_000) {
      line("periodo", period)
      line("richieste", events.size)
      line("token", events.sumOf { it.tokens })
      val totals = UsageCostTotals.of(events)
      if (totals.hasDeclared) line("costo dichiarato", UsageCostTotals.formatUsd(totals.declaredUsd))
      if (totals.hasEstimated) line("costo stimato", UsageCostTotals.formatUsd(totals.estimatedUsd))
      if (totals.hasOnlyFree) {
        line("costo", "gratuito (0 USD)")
      } else if (!totals.hasDeclared && !totals.hasEstimated && !totals.hasMissingCosts) {
        line("costo", "0 USD")
      }
      if (totals.unknownCount > 0) {
        line(
          "costi non noti",
          if (totals.unknownCount == 1) "1 consumo con costo non noto" else "${totals.unknownCount} consumi con costo non noto",
        )
      }
      if (totals.uncertainCount > 0) {
        line(
          "addebiti da verificare",
          if (totals.uncertainCount == 1) "1 consumo con addebito da verificare" else "${totals.uncertainCount} consumi con addebito da verificare",
        )
      }
      if (totals.freeCount > 0 && !totals.hasOnlyFree) {
        line("consumi gratuiti", totals.freeCount)
      }
      val limited = events.count { it.rateLimited }
      if (limited > 0) line("errori di limite (429)", limited)
      val errors = events.count { it.error != null && !it.rateLimited }
      if (errors > 0) line("altri errori", errors)
      events.groupBy { it.provider }.forEach { (provider, list) ->
        val providerCost = formatInlineCost(UsageCostTotals.of(list))
        line(
          provider.label,
          listOfNotNull(
            "${list.size} richieste",
            "${list.sumOf { it.tokens }} token",
            providerCost.takeIf { it.isNotEmpty() },
          ).joinToString(" · "),
        )
        list.groupBy { it.model }.entries.sortedByDescending { it.value.size }.take(5).forEach { (model, byModel) ->
          val modelCost = formatInlineCost(UsageCostTotals.of(byModel))
          line(
            "  $model",
            listOfNotNull(
              "${byModel.size}",
              "${byModel.sumOf { it.tokens }} token",
              byModel.mapNotNull { it.audioSeconds }.sum().takeIf { it > 0 }?.let { "${it.toInt()} s audio" },
              modelCost.takeIf { it.isNotEmpty() },
            ).joinToString(" · "),
          )
        }
        list.lastOrNull { it.remainingRequests != null }?.let { line("  limite rimasto", "${it.remainingRequests} richieste" + (it.remainingTokens?.let { t -> ", $t token" } ?: "")) }
      }
      line("dettagli", "[[impostazioni:consumi]]")
    }
  }

  private fun formatInlineCost(totals: UsageCostTotals): String = buildList {
    if (totals.hasDeclared) add("dichiarato ${UsageCostTotals.formatUsd(totals.declaredUsd)}")
    if (totals.hasEstimated) add("stimato ${UsageCostTotals.formatUsd(totals.estimatedUsd)}")
    if (totals.unknownCount > 0) {
      add(if (totals.unknownCount == 1) "1 costo non noto" else "${totals.unknownCount} costi non noti")
    }
    if (totals.uncertainCount > 0) {
      add(if (totals.uncertainCount == 1) "1 da verificare" else "${totals.uncertainCount} da verificare")
    }
    if (totals.hasOnlyFree) add("gratuito")
  }.joinToString(" · ")
}

/** Le app Pampa: installate o no, e se Aria ci parla gia'. */
class AppCollegateTool : AiTool<PampaiToolContext> {
  override val name = "app_collegate"
  override val group: AiToolGroup = PampaiGroup.ARIA
  override val description = "Quali app Pampa sono installate e quali Aria sa gia' usare (registro, meteo, bus, convertitore, store, Fluidify). Per \"cosa puoi fare con le mie app?\"."
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val pm = ctx.app.packageManager
    fun installed(pkg: String) = runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)
    val apps = listOf(
      Triple("ClasseViva Expressive", "dev.antigravity.classevivaexpressive", "registro scolastico: voti, compiti, orario, bacheca, assenze"),
      Triple("Fluid Weather", "dev.pampa.fluidweather", "meteo: adesso, previsioni, pioggia, radar, aria, sole e luna"),
      Triple("Fluid Transit", "dev.antigravity.fluidtransit", "autobus: prossimi passaggi, linee, bus dal vivo, come arrivo"),
      Triple("Convert to it!", "com.p2r3.convert", "convertitore di file: formati e conversioni"),
      Triple("Pampa Store", "com.pampa.store", "lo store delle app Pampa: catalogo, aggiornamenti, installazioni"),
      Triple("Fluidify", "dev.pampa.fluidify", "musica: riproduzione, ricerca, playlist, recenti"),
    )
    val bridged = ctx.connectedPackages()
    return ToolText.output {
      apps.forEach { (label, pkg, what) ->
        val state = when {
          !installed(pkg) -> "non installata (si installa dal Pampa Store)"
          pkg == "dev.pampa.fluidify" -> "installata · collegata (categoria musica)"
          pkg in bridged -> "installata · collegata"
          else -> "installata · collegamento in arrivo con un aggiornamento dell'app"
        }
        line(label, "$what · $state")
      }
      line("store", if (installed("com.pampa.store")) "[[apri:store]]" else "il Pampa Store si scarica da github.com/Casual76/Pampa-store")
    }
  }
}

fun ariaExtraTools(): List<AiTool<PampaiToolContext>> = listOf(ImpostazioniPampaiTool(), ImpostaTool(), ConsumoTool(), AppCollegateTool())

@Suppress("unused")
private val keepTierImport = ModelTier.CHAT

@Suppress("unused")
private val keepProviderImport = ProviderId.GROQ
