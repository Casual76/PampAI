package dev.pampa.pampai.core.assistant.bridge

import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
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

  /** La galleria dell'engine (`engine/sample`, `applicationId 'dev.antigravity.fluidglass'`) e le sue varianti. */
  private val gallery = setOf("dev.antigravity.fluidglass", "dev.antigravity.fluidglass.debug", "dev.antigravity.fluidglass.bench")

  /** Un ospite di prova: una variante `.debug` o `.dev` di un'app, o la galleria dell'engine. Li' le scritture vanno. */
  fun testHost(packageName: String): Boolean =
    packageName.endsWith(".debug") || packageName.endsWith(".dev") || packageName in gallery

  /** Lo strumento [name] del [catalog] scrive o manda qualcosa. Uno che il catalogo non conosce conta come scrittura. */
  fun writes(catalog: RemoteCatalog, name: String): Boolean {
    val tool = catalog.tools.firstOrNull { it.name == name } ?: return true
    val actionGroup = catalog.groups.firstOrNull { it.id == tool.group }?.action == true
    return tool.action || tool.needsConfirmation || tool.longRunning || actionGroup ||
      SourceBridgePolicy.actionFor("${catalog.domain}_${tool.name}", false)
  }

  /** Vero quando in questa build lo strumento [name] di [catalog] non deve partire. */
  fun blocks(variant: PampaiVariant, catalog: RemoteCatalog, name: String): Boolean =
    variant.testBuild && !testHost(catalog.packageName) && writes(catalog, name)

  /** Il catalogo da offrire al modello: nella build di prova, per un'app vera, senza gli strumenti che scrivono. */
  fun offered(variant: PampaiVariant, catalog: RemoteCatalog): RemoteCatalog =
    if (!variant.testBuild || testHost(catalog.packageName)) catalog
    else catalog.copy(tools = catalog.tools.filterNot { writes(catalog, it.name) })

  /** Le chiamate verso l'ospite di [catalog]: nella build di prova, per un'app vera, con la guardia delle scritture. */
  fun guard(delegate: BridgeCalls, catalog: RemoteCatalog, variant: PampaiVariant): BridgeCalls =
    if (!variant.testBuild || testHost(catalog.packageName)) delegate else Guard(delegate, catalog, variant)

  /** L'esito di una scrittura fermata: un errore, che non dice di riprovare. */
  fun refusal(): RemoteResult.Done = sourceFailure(CODE, "Strumento $OFF: le scritture verso le app vere non partono dalla build di prova.")

  /** La guardia: le letture passano, le scritture (e i nomi sconosciuti) no, nemmeno a mano. */
  private class Guard(
    private val delegate: BridgeCalls,
    private val catalog: RemoteCatalog,
    private val variant: PampaiVariant,
  ) : BridgeCalls by delegate {
    override suspend fun describe(authority: String, name: String, args: JsonObject, language: String): Pair<String?, String?>? =
      if (blocks(variant, catalog, name)) null else delegate.describe(authority, name, args, language)

    override suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult =
      if (blocks(variant, catalog, name)) refusal() else delegate.run(authority, name, args, confirmed, requestId, language)
  }
}
