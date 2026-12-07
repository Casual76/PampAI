package dev.pampa.pampai.core.assistant.bridge

import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import kotlinx.serialization.json.JsonObject

/**
 * PA-24 (risposta D7 = B di Alessio): **nella PampAI di prova le scritture verso le app vere sono spente.**
 *
 * La PampAI di prova (`debug` e `prova`) puo' leggere dalle app vere di Alessio (il meteo, i voti, gli orari), ma uno
 * strumento che scrive o manda qualcosa (un evento nell'agenda, una playlist, una presa visione) verso un'app vera non
 * parte mai, qualunque cosa chieda il modello:
 * - **non si offre** al modello ([offered]): sparisce dal catalogo montato nel registry;
 * - **non parte** se chiamato lo stesso, per qualunque strada ([guard]): torna un errore chiaro, «spento nella PampAI di
 *   prova», e la chiamata non attraversa il ponte.
 *
 * «App vera» e' un ospite il cui pacchetto non finisce in `.debug` o `.dev` e non e' la galleria dell'engine. «Scrive» viene
 * dai metadati dello strumento (`action`, `needsConfirmation`, il gruppo d'azione) e dalle regole delle fonti
 * ([SourceBridgePolicy]); in dubbio conta come scrittura: uno strumento che il catalogo non conosce, e uno che dura piu' di una
 * chiamata (`longRunning`: un'installazione, una conversione). Le letture restano.
 *
 * Un modello che chiama per nome uno strumento tolto dal catalogo riceve l'errore dell'engine per uno strumento che non c'e'
 * («strumento sconosciuto»): l'engine non ha un modo per tenere uno strumento nel registry senza offrirlo. La frase «spento
 * nella PampAI di prova» arriva da ogni chiamata che raggiunge il ponte ([guard]).
 */
internal object ProvaWrites {
  /** La frase dell'errore: il modello la legge e la riferisce. */
  const val OFF = "spento nella PampAI di prova"

  /** Il codice dell'errore, per le ricevute e le prove. */
  const val CODE = "TEST_BUILD_WRITE_OFF"

  /** Il testo completo del rifiuto di PA-24, condiviso fra ponte remoto e strumenti locali. */
  const val REFUSAL_MESSAGE = "Strumento $OFF: le scritture verso le app vere non partono dalla build di prova."

  /** La galleria dell'engine (`engine/sample`, `applicationId 'dev.antigravity.fluidglass'`) e le sue varianti. */
  private val gallery = setOf("dev.antigravity.fluidglass", "dev.antigravity.fluidglass.debug", "dev.antigravity.fluidglass.bench")

  /** Un ospite di prova: una variante `.debug` o `.dev` di un'app, o la galleria dell'engine. Li' le scritture vanno. */
  fun testHost(packageName: String): Boolean =
    packageName.endsWith(".debug") || packageName.endsWith(".dev") || packageName in gallery

  /** Vero quando in [variant] le scritture verso [packageName] sono spente (build di prova verso un'app vera). */
  fun blocksPackage(variant: PampaiVariant, packageName: String): Boolean =
    variant.testBuild && !testHost(packageName)

  /**
   * Lo strumento [name] del [catalog] scrive o manda qualcosa. Valuta sia il catalogo normalizzato ([catalog]) sia quello
   * grezzo ([raw], prima di `SourceBridgePolicy.catalog`), e risale l'intera catena `group.parent`: uno strumento assente da
   * uno dei due cataloghi, con gruppo sconosciuto/assente o ciclico, o dichiarato come scrittura in uno qualunque dei due
   * livelli conta come scrittura.
   */
  fun writes(catalog: RemoteCatalog, name: String, raw: RemoteCatalog = catalog): Boolean {
    val tool = catalog.tools.firstOrNull { it.name == name } ?: return true
    val rawTool = raw.tools.firstOrNull { it.name == name } ?: return true
    if (tool.action || tool.needsConfirmation || tool.longRunning) return true
    if (rawTool.action || rawTool.needsConfirmation || rawTool.longRunning) return true
    if (groupWrites(catalog, tool.group) || groupWrites(raw, rawTool.group)) return true
    return SourceBridgePolicy.actionFor("${catalog.domain}_${tool.name}", false) ||
      SourceBridgePolicy.actionFor("${raw.domain}_${rawTool.name}", false)
  }

  /**
   * Il gruppo [groupId] di [catalog] e' (o sta sotto) un gruppo d'azione, oppure non si sa: vuoto, assente dal catalogo,
   * in una catena ciclica. Fail-closed: nel dubbio scrive. La usa anche la tabella delle domande delle app (C8).
   */
  internal fun groupWrites(catalog: RemoteCatalog, groupId: String): Boolean {
    if (groupId.isBlank()) return true
    val byId = catalog.groups.associateBy { it.id }
    val visited = HashSet<String>()
    var current: String? = groupId
    while (current != null) {
      if (!visited.add(current)) return true
      val group = byId[current] ?: return true
      if (group.action) return true
      current = group.parent?.takeIf { it.isNotBlank() }
    }
    return false
  }

  /** Vero quando in questa build lo strumento [name] di [catalog] non deve partire. */
  fun blocks(variant: PampaiVariant, catalog: RemoteCatalog, name: String, raw: RemoteCatalog = catalog): Boolean =
    blocksPackage(variant, catalog.packageName) && writes(catalog, name, raw)

  /** Il catalogo da offrire al modello: nella build di prova, per un'app vera, senza gli strumenti che scrivono. */
  fun offered(variant: PampaiVariant, catalog: RemoteCatalog, raw: RemoteCatalog = catalog): RemoteCatalog =
    if (!blocksPackage(variant, catalog.packageName)) catalog
    else catalog.copy(tools = catalog.tools.filterNot { writes(catalog, it.name, raw) })

  /** Le chiamate verso l'ospite di [catalog]: nella build di prova, per un'app vera, con la guardia delle scritture. */
  fun guard(delegate: BridgeCalls, catalog: RemoteCatalog, variant: PampaiVariant, raw: RemoteCatalog = catalog): BridgeCalls =
    if (!blocksPackage(variant, catalog.packageName)) delegate else Guard(delegate, catalog, raw, variant)

  /** L'esito di una scrittura fermata sul ponte remoto: un errore, che non dice di riprovare. */
  fun refusal(): RemoteResult.Done = sourceFailure(CODE, REFUSAL_MESSAGE)

  /** L'esito di una scrittura locale verso un'app vera fermata nella build di prova. */
  fun toolRefusal(): ToolOutput = ToolOutput(
    REFUSAL_MESSAGE,
    result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError(CODE, REFUSAL_MESSAGE, retryable = false)),
  )

  /** La guardia: le letture passano, le scritture (e i nomi sconosciuti) no, nemmeno a mano. */
  private class Guard(
    private val delegate: BridgeCalls,
    private val catalog: RemoteCatalog,
    private val raw: RemoteCatalog,
    private val variant: PampaiVariant,
  ) : BridgeCalls by delegate {
    override suspend fun describe(authority: String, name: String, args: JsonObject, language: String): Pair<String?, String?>? =
      if (blocks(variant, catalog, name, raw)) null else delegate.describe(authority, name, args, language)

    override suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult =
      if (blocks(variant, catalog, name, raw)) refusal() else delegate.run(authority, name, args, confirmed, requestId, language)
  }
}
