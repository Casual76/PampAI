package dev.pampa.pampai.core.assistant.tools

import android.util.Log
import dev.antigravity.fluidengine.ai.bridge.RemoteToolSet
import dev.antigravity.fluidengine.ai.orchestrator.AiRouter
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolCategory
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.ai.tools.resolvedCategory
import dev.pampa.pampai.core.assistant.debug.ProvaReadReceipt
import dev.pampa.pampai.core.assistant.prompt.PreRouter
import dev.pampa.pampai.core.assistant.runtime.LockscreenPolicy
import dev.pampa.pampai.core.assistant.tools.aria.ariaTools
import dev.pampa.pampai.core.assistant.tools.calc.calcTools
import dev.pampa.pampai.core.assistant.tools.device.calendarTools
import dev.pampa.pampai.core.assistant.tools.device.clockTools
import dev.pampa.pampai.core.assistant.tools.device.contactTools
import dev.pampa.pampai.core.assistant.tools.device.infoTools
import dev.pampa.pampai.core.assistant.tools.device.notificationTools
import dev.pampa.pampai.core.assistant.tools.device.openTools
import dev.pampa.pampai.core.assistant.tools.device.reminderTools
import dev.pampa.pampai.core.assistant.tools.device.systemTools
import dev.pampa.pampai.core.assistant.tools.music.musicTools
import dev.pampa.pampai.core.assistant.tools.screen.screenTools
import dev.pampa.pampai.core.assistant.tools.web.webTools
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * F12.pampai.6b1 · L'app collegata a cui appartiene uno strumento: il pacchetto (per l'icona nella riga di stato) e il nome.
 * Null per gli strumenti di PampAI stessi (telefono, web, calcolo), che hanno il glifo.
 */
fun MountedCatalog.toolApp(name: String): dev.antigravity.fluidengine.ai.orchestrator.AiStatusToolApp? =
  rawSets.firstOrNull { set -> set.tools.any { it.name == name } }?.catalog
    ?.let { dev.antigravity.fluidengine.ai.orchestrator.AiStatusToolApp(it.packageName, it.appLabel) }

/** F12.pampai.6b1 · Il pacchetto di un'app collegata dal suo nome (quello che le tracce salvano, `PampaiToolTrace.app`). */
fun MountedCatalog.appPackage(label: String): String? = rawSets.firstOrNull { it.catalog.appLabel == label }?.catalog?.packageName

/** Un catalogo montato: il registry, il router costruito su di esso, le righe per il prompt, le regole del pre-router. */
class MountedCatalog(
  val registry: ToolRegistry<PampaiToolContext>,
  val router: AiRouter,
  /** Una riga per categoria, per il prompt di sistema e per `aiuto`. */
  val summary: String,
  /** Le regole del pre-router che arrivano dalle app collegate (i loro vocabolari). */
  val preRules: List<PreRouter.Rule>,
  /** I pacchetti delle app collegate che hanno montato dei tool. */
  val connectedPackages: Set<String>,
  /**
   * F12.pampai.4a1 · Gli strumenti locali **grezzi**, prima di [TracedTool]: le domande delle altre app li filtrano con
   * le regole dell'engine (`AiAssistToolRules.registry`) prima di avvolgerli (contratto F8.123b/c).
   */
  val rawLocal: List<AiTool<PampaiToolContext>> = emptyList(),
  /** F12.pampai.4a1 · Le app collegate montate, coi loro `RemoteTool` grezzi (vedi [rawLocal]). */
  val rawSets: List<RemoteToolSet<PampaiToolContext>> = emptyList(),
  /**
   * F12.pampai.4a1 · C3: le app collegate come le vede l'esecutore delle domande delle altre app: [rawSets], con le fonti
   * protette (ClasseViva, Fluidify) sul loro set di sola lettura per l'app che chiede sui propri dati
   * (`RemoteCatalogs.assistCallerSet`). La tabella ([dev.pampa.pampai.core.assistant.assist.AssistToolTable]) le tiene
   * comunque fuori per ogni altra app.
   */
  val assistSets: List<RemoteToolSet<PampaiToolContext>> = rawSets,
  /**
   * F12.pampai.2a · Le altre app collegate, differite (`ToolRegistry.deferred`) e raggiungibili con `cerca_strumenti`: una
   * riga ciascuna, il nome e i verbi del mestiere ("ClasseViva Expressive: voti, medie, compiti..."). Vanno nel prompt di
   * sistema; da bloccato sono vuote.
   */
  val reachableApps: List<String> = emptyList(),
) {
  /** Le categorie di casa (le aree di PampAI): le altre app stanno in [deferredCategories]. */
  val categories: List<AiToolCategory> get() = registry.categories

  /** F12.pampai.2a · Le categorie delle altre app, raggiungibili solo con la ricerca degli strumenti. */
  val deferredCategories: List<AiToolCategory> get() = registry.deferredCategories

  /** Le altre app in una riga, per `aiuto` e per chi vuole tutto in un testo. */
  val deferredSummary: String get() = reachableApps.joinToString("; ")

  /** Le aree di casa e le altre app insieme: cosa sa fare Aria, per il tool `aiuto`. */
  val capabilities: String get() = if (reachableApps.isEmpty()) summary else "$summary. Altre app (con cerca_strumenti): $deferredSummary"

  /**
   * Lo stesso catalogo visto dal telefono bloccato ([LockscreenPolicy]): solo gli strumenti
   * ammessi, un router che non propone i gruppi rimasti vuoti, e nessuna app collegata (ne' nel
   * riassunto per il prompt, ne' nelle regole del pre-router, ne' fra i pacchetti). Si costruisce
   * alla prima domanda da bloccato e vale finche' vale questo catalogo.
   */
  val lockscreen: MountedCatalog by lazy {
    val restricted = LockscreenPolicy.restrict(registry)
    MountedCatalog(restricted, ariaRouter(restricted), summaryOf(restricted), preRules = emptyList(), connectedPackages = emptySet())
  }
}

/**
 * Il router di Aria su un registry: lo stesso per il catalogo intero e per quello da bloccato. F12.pampai.2a: vede solo i
 * gruppi di casa (`homeGroups`); le altre app, differite, le trova la ricerca degli strumenti (il precaricamento e
 * `cerca_strumenti`), mai il router.
 */
internal fun ariaRouter(registry: ToolRegistry<PampaiToolContext>): AiRouter = AiRouter(
  groups = registry.homeGroups,
  actionGroup = null,
  domainHint = "un assistente personale, Aria, che controlla il telefono, cerca sul web e usa le app Pampa collegate",
  // Il ripiego quando il router non risponde; da bloccato `aria` non c'e', e il ripiego resta vuoto.
  defaultGroups = listOf(PampaiGroup.ARIA).filter { it in registry.homeGroups },
  categories = registry.categories,
)

/** Una riga per categoria, con le sue sottocategorie: "Aria (aria: aria); Dispositivo (dispositivo: orologio, ...)". */
internal fun summaryOf(registry: ToolRegistry<PampaiToolContext>): String = registry.categories.joinToString("; ") { category ->
  val subs = registry.topGroupsOf(category).joinToString(", ") { it.id }
  "${category.label} (${category.id}: $subs)"
}

/**
 * I gruppi da dichiarare per questi tool: quelli che ne hanno almeno uno e i loro padri (un
 * gruppo padre senza tool suoi resta, se no i figli sarebbero orfani e il registry non nasce),
 * prima quelli di Aria nell'ordine dell'enum, poi quelli delle app nell'ordine dei cataloghi.
 */
internal fun <C> declaredGroups(tools: List<AiTool<C>>, sets: List<RemoteToolSet<C>>): List<AiToolGroup> {
  val used = HashSet<AiToolGroup>()
  tools.forEach { tool ->
    var group: AiToolGroup? = tool.group
    while (group != null && used.add(group)) group = group.parent
  }
  return PampaiGroup.entries.filter { it in used } + sets.flatMap { it.groups }.filter { it in used }
}

/**
 * Le app collegate che si possono montare insieme, nell'ordine in cui sono arrivate.
 *
 * Due app che portano gli stessi nomi -- quasi sempre la build di debug e quella di release della
 * stessa app, `dev.x` e `dev.x.debug`, che hanno lo stesso dominio -- farebbero fallire il
 * registry intero ("tool duplicati"), e con lui sparirebbero tutte le app collegate. Qui ne resta
 * una: vince il pacchetto di release, poi l'ordine alfabetico; le altre stanno fuori e lo si dice
 * in [warn]. Lo stesso per un'app che riusa un nome di Aria o che ha nomi doppi nel suo catalogo,
 * e, come ultima rete, per qualunque altra regola del registry che il suo catalogo rompesse: una
 * app storta resta fuori da sola, non si porta dietro le altre.
 */
internal fun <C> mountable(local: List<AiTool<C>>, sets: List<RemoteToolSet<C>>,
  onConflict: (RemoteToolSet<C>) -> Unit = {}, warn: (String) -> Unit = {}): List<RemoteToolSet<C>> {
  val names = local.mapTo(HashSet()) { it.name }
  val groupIds = PampaiGroup.entries.mapTo(HashSet()) { it.id }
  val kept = mutableListOf<RemoteToolSet<C>>()
  val byPreference = sets.sortedWith(compareBy<RemoteToolSet<C>>({ isDebugBuild(it.catalog.packageName) }, { it.catalog.packageName }))
  for (set in byPreference) {
    // Un'app rimasta senza strumenti dopo i filtri non deve occupare i nomi dei gruppi.
    if (set.tools.isEmpty()) continue
    val app = set.catalog.packageName
    val setNames = set.tools.map { it.name }
    val setGroups = set.groups.map { it.id }
    val taken = (setNames.filter { it in names } + setGroups.filter { it in groupIds }).distinct()
    if (taken.isNotEmpty()) {
      onConflict(set)
      warn("$app resta fuori: ${taken.take(5).joinToString(", ")} ci sono gia' (un'altra build della stessa app?)")
      continue
    }
    if (setNames.toSet().size != setNames.size || setGroups.toSet().size != setGroups.size) {
      warn("$app resta fuori: il suo catalogo ha nomi doppi")
      continue
    }
    val candidate = kept + set
    val check = runCatching {
      val tools = local + candidate.flatMap { it.tools }
      ToolRegistry(tools, declaredGroups(tools, candidate), actionGroup = null)
    }
    if (check.isFailure) {
      warn("$app resta fuori: ${check.exceptionOrNull()?.message}")
      continue
    }
    kept += set
    names += setNames
    groupIds += setGroups
  }
  // L'ordine di prima: la preferenza serve solo a decidere chi resta.
  return sets.filter { set -> kept.any { it === set } }
}

/** La build di debug di un'app Pampa: stesso dominio della release, pacchetto con ".debug" in fondo. */
internal fun isDebugBuild(packageName: String): Boolean = packageName.endsWith(".debug")

/**
 * Chi mette insieme i tool di Aria: quelli locali e quelli delle app collegate letti dai loro
 * cataloghi attraverso il bridge. Il registry si ricostruisce quando cambia qualcosa; l'engine ne
 * prende l'ultimo a ogni domanda.
 */
@Singleton
class RegistryHolder @Inject constructor(
  private val variant: PampaiVariant,
  /** F12.pampai.7a · Il luogo fisso delle sole build di prova (`app/src/diProva`): in `release` l'insieme e' vuoto. */
  private val provaPlaces: Set<@JvmSuppressWildcards dev.pampa.pampai.core.assistant.debug.ProvaPlaceSource> = emptySet(),
  private val provaReceipts: Map<String, @JvmSuppressWildcards ProvaReadReceipt> = emptyMap(),
) {
  constructor() : this(PampaiVariant.Release)

  /** Il luogo di prova, guardato solo in una build di prova (PA-24): altrove `posizione` usa sempre il GPS vero. */
  private fun provaPlace(): dev.pampa.pampai.core.assistant.debug.ProvaPlace? =
    if (variant.testBuild) provaPlaces.firstNotNullOfOrNull { runCatching { it.place() }.getOrNull() } else null

  private val current = MutableStateFlow(build(emptyList()))
  val catalog: StateFlow<MountedCatalog> = current

  /** Le app collegate montano e smontano i loro tool da qui. */
  fun setRemote(sets: List<RemoteToolSet<PampaiToolContext>>, assistCallers: List<RemoteToolSet<PampaiToolContext>> = emptyList(),
    onConflict: (RemoteToolSet<PampaiToolContext>) -> Unit = {}) {
    current.value = build(sets, assistCallers, onConflict)
  }

  private fun build(
    offered: List<RemoteToolSet<PampaiToolContext>>,
    assistCallers: List<RemoteToolSet<PampaiToolContext>> = emptyList(),
    onConflict: (RemoteToolSet<PampaiToolContext>) -> Unit = {},
  ): MountedCatalog {
    val local: List<AiTool<PampaiToolContext>> = ariaTools() + calcTools() + webTools() + screenTools() +
      clockTools() + reminderTools() + calendarTools() + contactTools() + notificationTools() + systemTools() + openTools() + infoTools(::provaPlace) + musicTools(variant)
    // Due build della stessa app non devono far sparire tutte le app collegate: ne resta una.
    val sets = mountable(local, offered, onConflict) { message -> runCatching { Log.w(TAG, message) } }
    val guarded = local.map { guardLegacySourceRead(it) }
    val tools = guarded.map {
      TracedTool(it, provaReceipt = if (variant.testBuild && !it.isAction) provaReceipts[it.name] else null)
    } + sets.flatMap { set -> set.tools.map { TracedTool(it, app = set.catalog.appLabel, appPackage = set.catalog.packageName) } }
    // Solo i gruppi che hanno davvero dei tool (e i loro padri): una sottocategoria vuota nel
    // menu' del modello e' una porta su una stanza vuota.
    val declared = declaredGroups(tools, sets)
    // F12.pampai.2a: le altre app sono differite. Fuori dal router e da `apri_categoria`, le trova `cerca_strumenti` (e il
    // precaricamento) con le parole del mestiere; i gruppi di casa hanno le loro parole d'uso quotidiano.
    val deferred = sets.flatMap { it.groups }.filterTo(LinkedHashSet()) { it in declared }
    val registry = ToolRegistry(tools, declared, actionGroup = null, deferred = deferred, searchTerms = searchTerms(sets, declared))
    // F12.pampai.4a1: gli stessi strumenti grezzi, per il catalogo delle domande delle altre app (AssistCatalog).
    // C3: per una fonte protetta montata, le domande delle app usano il suo set di sola lettura (stessa app, stessa autorita').
    val assistSets = sets.map { set ->
      assistCallers.firstOrNull { it.catalog.packageName == set.catalog.packageName && it.catalog.authority == set.catalog.authority } ?: set
    }
    return MountedCatalog(registry, ariaRouter(registry), summaryOf(registry), preRules(sets), sets.map { it.catalog.packageName }.toSet(),
      rawLocal = guarded, rawSets = sets, assistSets = assistSets, reachableApps = reachableApps(sets))
  }

  /** Una riga per app collegata: il nome e i verbi del mestiere (o la riga che l'app da' di se'). */
  private fun reachableApps(sets: List<RemoteToolSet<PampaiToolContext>>): List<String> = sets.map { set ->
    val verbs = TRADE_LINES[set.catalog.domain] ?: set.catalog.hint?.takeIf { it.isNotBlank() } ?: set.catalog.categories.firstOrNull()?.hint.orEmpty()
    val line = if (verbs.isBlank()) set.catalog.appLabel else "${set.catalog.appLabel}: $verbs"
    line.replace('\n', ' ').take(REACHABLE_LINE_CHARS)
  }

  /**
   * Le parole in piu' della ricerca degli strumenti (F12.pampai.2a, come nel banco di F9.2): per ogni gruppo di un'app
   * collegata le parole del mestiere del suo dominio, quelle del gruppo (i giorni per le previsioni), il nome dell'app, il
   * dominio e il suo vocabolario; per i gruppi di casa le parole d'uso quotidiano.
   */
  private fun searchTerms(sets: List<RemoteToolSet<PampaiToolContext>>, declared: List<AiToolGroup>): Map<AiToolGroup, List<String>> {
    val terms = LinkedHashMap<AiToolGroup, List<String>>()
    HOME_WORDS.forEach { (group, words) -> if (group in declared) terms[group] = words.split(' ') }
    sets.forEach { set ->
      val trade = TRADE_WORDS[set.catalog.domain]?.split(' ').orEmpty()
      val own = (listOf(set.catalog.appLabel, set.catalog.domain) + set.catalog.vocabulary).flatMap { it.split(' ') }
      set.groups.filter { it in declared }.forEach { group ->
        val groupWords = GROUP_WORDS.entries.firstOrNull { (suffix, _) -> group.id == suffix || group.id.endsWith("_$suffix") }?.value?.split(' ').orEmpty()
        terms[group] = (trade + groupWords + own).map { it.trim() }.filter { it.length >= 2 }.distinct().take(MAX_TERMS)
      }
    }
    return terms
  }

  /**
   * Una regola per app collegata: le parole del suo vocabolario (materie, fermate, luoghi) e il suo
   * nome decidono il gruppo che si apre con la categoria, cosi' "quando passa il 23" non chiama il
   * router remoto.
   */
  private fun preRules(sets: List<RemoteToolSet<PampaiToolContext>>): List<PreRouter.Rule> = sets.flatMap { set ->
    val group = set.groups.firstOrNull { it.loadsWithCategory } ?: set.groups.firstOrNull() ?: return@flatMap emptyList()
    // Le parole del mestiere: come si chiede una cosa a quell'app, anche senza nominarla.
    val trade = DOMAIN_WORDS[set.catalog.domain]?.let { PreRouter.Rule(group, it, weight = 2) }
    val words = (set.catalog.vocabulary + listOf(set.catalog.appLabel, set.catalog.domain))
      .map { Text.normalize(it) }
      .filter { it.length >= 3 }
      .distinct()
      .take(80)
    // Il vocabolario pesa meno: un nome di fermata puo' essere una parola qualsiasi ("Duomo"),
    // mentre "quando passa" parla di autobus e basta.
    val vocabulary = words.takeIf { it.isNotEmpty() }?.let { list ->
      PreRouter.Rule(group, "\\b(" + list.joinToString("|") { w -> Regex.escape(w) } + ")\\b", weight = 1)
    }
    // F12.pampai.2a (per .18): l'app chiamata per nome ("chiedi a ClasseViva") apre subito il suo gruppo.
    val names = appNames(set.catalog.appLabel)
    val named = names.takeIf { it.isNotEmpty() }?.let { list ->
      PreRouter.Rule(group, "\\b(" + list.joinToString("|") { w -> Regex.escape(w) } + ")\\b", weight = 2, named = true)
    }
    listOfNotNull(trade, vocabulary, named)
  }

  /** Come si chiama un'app a voce: il nome intero e, se distintivo, senza "Fluid"/"Pampa" davanti ("ClasseViva", "Weather"). */
  private fun appNames(label: String): List<String> {
    val full = Text.normalize(label).trim()
    val short = full.split(' ').filter { it.isNotBlank() && it !in GENERIC_NAME_WORDS }.joinToString(" ")
    return listOf(full, short).map { it.trim() }.filter { it.length >= 4 }.distinct()
  }

  internal companion object {
    const val TAG = "RegistryHolder"
    const val REACHABLE_LINE_CHARS = 110

    /** Parole che da sole non nominano un'app. */
    val GENERIC_NAME_WORDS = setOf("fluid", "pampa", "debug", "app", "to", "it", "expressive")
    const val MAX_TERMS = 120

    /**
     * Le parole del mestiere delle app collegate, per la ricerca degli strumenti (F12.pampai.2a): le stesse di
     * [DOMAIN_WORDS], come parole, piu' quelle del banco di F9.2.
     */
    val TRADE_WORDS: Map<String, String> = mapOf(
      "cv" to "voti voto media medie compiti verifiche verifica interrogazioni interrogazione professore professoressa prof scuola scolastico registro circolari bacheca assenze ritardi giustificazioni materia materie lezioni orario agenda pagella classe",
      "meteo" to "meteo tempo piove piovera pioggia nevica neve temperatura gradi vento umidita nuvole nuvoloso sole previsioni radar allerta ombrello tramonto alba freddo caldo",
      "bus" to "bus autobus pullman fermata fermate passaggi passa corsa corse tram arrivo capolinea mezzi linea orari percorso",
      "store" to "store installa installare disinstalla aggiornamento aggiornamenti aggiorna app catalogo apk",
      "convert" to "conversione converti convertire trasforma formato formati file pdf jpg png mp3 mp4 docx word heic",
      "mail" to "mail email posta casella messaggi messaggio inbox scrivi rispondi allegati mittente oggetto",
      "archive" to "archivio file documenti documento cartelle cartella scansioni ricevute fatture",
      "notes" to "note nota appunti appunto quaderno trascrizione",
      "fluidify" to "spotify ascoltati ascolti storia playlist artisti brani album",
    )

    /** La riga del prompt di ogni app collegata: i verbi del mestiere, corti (F12.pampai.2a; serve anche a .18). */
    val TRADE_LINES: Map<String, String> = mapOf(
      "cv" to "voti, medie, compiti, verifiche, assenze, agenda, orario, circolari",
      "meteo" to "previsioni di oggi e dei prossimi giorni, pioggia, temperature, allerte",
      "bus" to "fermate, passaggi in tempo reale, linee, orari, come arrivare",
      "store" to "installare e aggiornare le app Pampa",
      "convert" to "convertire file (documenti, immagini, audio, video)",
      "mail" to "leggere, cercare e preparare la posta",
      "archive" to "cercare e aprire i file e i documenti dell'archivio",
      "notes" to "leggere e cercare le note",
      "fluidify" to "storia degli ascolti, playlist, artisti",
    )

    /** Le parole di un gruppo solo (F9.2b): "che tempo fa sabato" trova le previsioni dei giorni. */
    val GROUP_WORDS: Map<String, String> = mapOf(
      "giornaliero" to "lunedi martedi mercoledi giovedi venerdi sabato domenica domani dopodomani weekend settimana",
      "orario" to "ora ore oggi stasera stanotte prossime",
    )

    /**
     * Le parole d'uso quotidiano dei gruppi di casa (F12.pampai.2a): con `skipRouter` la ricerca fa da router anche per
     * casa, e "manda una mail a Luca" deve trovare i contatti come "scrivi a Luca".
     */
    val HOME_WORDS: Map<AiToolGroup, String> = mapOf(
      PampaiGroup.ARIA to "ricorda ricordi memoria dimentica conversazioni passate impostazioni consumi token aiuto personalita carattere tono stile soul",
      PampaiGroup.OROLOGIO to "sveglia sveglie svegliami timer conto rovescia allarme orologio",
      PampaiGroup.PROMEMORIA to "promemoria ricordami avvisami scadenza",
      PampaiGroup.CALENDARIO to "calendario appuntamento appuntamenti evento eventi riunione impegni agenda libero",
      PampaiGroup.CONTATTI to "contatti contatto chiama chiamata telefona numero messaggio sms whatsapp email mail posta scrivi condividi",
      PampaiGroup.NOTIFICHE to "notifiche notifica arrivato scritto avvisi",
      PampaiGroup.SISTEMA to "torcia volume suoneria silenzioso vibrazione luminosita rotazione disturbare",
      PampaiGroup.APRI to "apri aprimi lancia avvia link impostazioni installate",
      PampaiGroup.INFO to "batteria carica spazio memoria posizione dove sono telefono dispositivo",
      PampaiGroup.WEB to "cerca web google notizie wikipedia definizione significa pagina sito link",
      PampaiGroup.CALCOLO to "calcola calcolo quanto fa percentuale conversione converti unita valuta cambio euro dollari fuso giorni date",
      PampaiGroup.SCHERMO to "schermo schermata pagina vedi scritto traduci app aperta",
      PampaiGroup.RIPRODUZIONE to "musica canzone brano riproduci suona metti pausa salta prossima volume radio shuffle fluidify",
      PampaiGroup.LIBRERIA to "playlist album artista recenti scaricati download dispositivi libreria fluidify",
    )

    /**
     * Come si chiede una cosa a ciascuna app, con le parole di tutti i giorni. Le sovrapposizioni
     * non sono un problema: due gruppi che rispondono alla stessa parola tolgono la certezza al
     * pre-router e la domanda va al router come suggerimento — un giro in piu' costa meno di una
     * categoria sbagliata.
     */
    val DOMAIN_WORDS: Map<String, String> = mapOf(
      "cv" to "\\b(vot[oi]|media|medie|compit[oi]|verific\\w*|interrogazion\\w*|prof\\w*|scuola|scolastic\\w*|registro|circolar\\w*|bacheca|assenz\\w*|giustific\\w*|materia|materie|lezion[ei]|pagella|classe)\\b",
      "meteo" to "\\b(meteo|che tempo|tempo fa|piov\\w*|piogg\\w*|nevic\\w*|neve|temperatur\\w*|grad[oi]|vento|umidit\\w*|nuvol\\w*|prevision[ei]|radar|allert[ae]|ombrello|tramonto|alba)\\b",
      "bus" to "\\b(bus|autobus|pullman|fermata|fermate|passagg\\w*|corsa|corse|tram|quando passa|come arrivo|come ci arrivo|capolinea)\\b",
      "store" to "\\b(store|installa\\w*|disinstall\\w*|aggiornament[oi]|aggiorna le app|catalogo|apk)\\b",
      "convert" to "\\b(conversion[ei] di file|formato del file|in pdf|in jpg|in png|in mp3|in mp4|in docx|da pdf a)\\b",
    )
  }
}

/** La categoria di un gruppo, per chi ha solo il gruppo. */
fun AiToolGroup.categoryId(): String? = resolvedCategory?.id
