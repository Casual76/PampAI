package dev.pampa.pampai.core.assistant.assist.foto

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBitmapImageCodec
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistContentFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageCodec
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditWork
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultIndex
import dev.antigravity.fluidengine.ai.bridge.assist.DirectoryAiAssistImageTemps
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.net.EngineNetwork
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** F12.pampai.27a · I pezzi della modifica delle foto, montati con l'ospite definitivo e vivi quanto lui. */
class FotoParts internal constructor(
  val host: AiAssistImageEditHost,
  val conferme: ConfermeFoto,
  internal val regole: RegoleFoto,
  internal val indice: AiAssistResultIndex,
  internal val archivio: () -> String,
  internal val salvaConsensi: () -> Boolean,
) {
  /** Vero se c'e' almeno una modifica foto ancora viva (`!finished`) per [app]. Da chiamare su IO. */
  internal fun haModificaViva(app: String): Boolean =
    conferme.attive.value.values.any { it.app == app } ||
      host.receipts.all().any { it.packageName == app && !it.finished }

  /**
   * Passi 4 e 5 della revoca in due tempi: verifica su disco il salvataggio del consenso (P-127), la rilettura
   * `needConsent != Allowed` per ogni bisogno in [bisogni] e l'assenza di voci `KindEdit` di [app] nell'indice; solo a
   * verifica superata chiude la revoca (`revoking = 0`). Lancia se un controllo fallisce, lasciando la porta chiusa.
   */
  internal fun verificaEFinisciRevoca(ospite: AiAssistHost, app: String, bisogni: Set<String>, revisione: Long) {
    check(salvaConsensi() && bisogni.all { ospite.needConsent(app, it) != AiAssistConsentState.Allowed }) {
      "consenso foto non salvato"
    }
    check(indice.all().none { it.packageName == app && it.kind == AiAssistResult.KindEdit }) {
      "copie foto non ritirate"
    }
    check(regole.finisciRevoca(app, revisione)) { "revoca foto incompleta" }
  }

  /**
   * Finisce le revoche lasciate a meta' da un PampAI morto: salva il no, ritira le copie e solo allora riapre la porta. Va
   * chiamata appena nato [ospite], **prima** che un'app possa usarlo. Se un passo non riesce quell'app resta chiusa
   * ([RicevuteFoto] non le riconsegna niente) e ci riprova il prossimo avvio.
   */
  internal fun finisciRevoche(ospite: AiAssistHost) {
    val app = try { regole.revocheDaFinire() } catch (e: Exception) { return avvisa("revoche non lette", e) }
    app.forEach { try { finisciRevoca(ospite, it) } catch (e: Exception) { avvisa("revoca da finire", e) } }
  }

  private fun finisciRevoca(ospite: AiAssistHost, app: String) {
    val bisogno = AiAssistError.NeedsImageEdit
    val revisione = regole.regola(app).revisioneConsenso
    // PampAI e' morta prima di salvare la scelta: di una revoca cominciata si sa solo che era un no.
    if (ospite.needConsent(app, bisogno) == AiAssistConsentState.Allowed) ospite.setNeedConsent(app, bisogno, AiAssistConsentState.Denied)
    ospite.results?.revokeNeed(app, bisogno)
    // L'engine scrive questo consenso in ritardo, e l'indice potrebbe non essersi letto: si controllano tutti e due.
    verificaEFinisciRevoca(ospite, app, setOf(bisogno), revisione)
  }

  private fun avvisa(cosa: String, e: Exception) { Log.w(TAG, "$cosa: ${e.javaClass.simpleName}") }

  private companion object {
    const val TAG = "FotoPerLeApp"
  }
}

/**
 * F12.pampai.27a · Monta l'ospite delle foto dell'engine coi pezzi di PampAI: ricevute e sì in Room, la via dell'unico invio,
 * il lavoro accelerato, gli ingressi in `noBackupFilesDir/image-edit/in`.
 *
 * **Non e' ancora collegato all'app vera**: finche' mancano il foglio del sì e le impostazioni (tappe 4 e 5) nessun'altra app
 * deve vedere la capacita'. Lo monta solo il banco, attraverso `PampaiAssistHosting`.
 */
internal object OspiteFoto {
  /**
   * @param rinnova rilegge in rete il catalogo dei modelli: `AiKeyVerifier.refreshIfStale(servizio, force = forza)`.
   * @throws IllegalStateException se le ricevute non si leggono: senza, le foto non si offrono.
   */
  fun crea(
    context: Context,
    db: () -> PampaiDatabase,
    ricevute: RicevuteFoto,
    modelli: ModelliFoto,
    invio: InvioFoto,
    indice: AiAssistResultIndex,
    presentatore: PresentatoreFoto,
    rinnova: suspend (servizio: ProviderId, forza: Boolean) -> Unit,
    inRete: () -> Boolean = { arrivaAInternet(context) },
    reader: AiAssistFileReader = AiAssistContentFileReader(context),
    archivio: () -> String = { db().openHelper.databaseName.orEmpty() },
    work: AiAssistImageEditWork = LavoroFoto(context, archivio),
    codec: AiAssistImageCodec = AiAssistBitmapImageCodec,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    clock: () -> Long = { System.nanoTime() / 1_000_000L },
    wallClock: () -> Long = System::currentTimeMillis,
    io: CoroutineDispatcher = Dispatchers.IO,
    salvaConsensi: (() -> Boolean)? = null,
  ): FotoParts {
    // Il ponte, quando nasce, legge le ricevute e tratta un errore come «nessuna»: i conti devono essere gia' in pari.
    runBlocking(Dispatchers.IO) { modelli.stato() }
    check(ricevute.inPari) { "ricevute delle foto non riconciliate" }
    val piani = PianiFoto(ricevute, modelli)
    val regole = RegoleFoto(db)
    val conferme = ConfermeFoto(presentatore, piani)
    val rinnovo = RinnovoFoto(scope, clock, rinnova)
    val host = AiAssistImageEditHost(
      editor = ModificaFotoPampai(modelli, invio, piani, conferme, regole, inRete, rinnovo::chiedi),
      reader = reader,
      temps = DirectoryAiAssistImageTemps(File(context.noBackupFilesDir, "image-edit/in")),
      receipts = piani,
      work = work,
      codec = codec,
      limits = RicevuteFoto.LIMITI,
      scope = scope,
      clock = clock,
      wallClock = wallClock,
      io = io,
      approvals = ApprovazioniFoto(ricevute, piani, db),
    )
    val consensi = context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE)
    return FotoParts(host, conferme, regole, indice, archivio, salvaConsensi = salvaConsensi ?: { salvati(consensi) })
  }

  /**
   * Adesso si arriva davvero a Internet? Una rete che non ci porta, un portale da confermare e un errore valgono no: meglio
   * «non e' partito niente» di «forse hai speso». La trascrizione ha la sua regola e non cambia.
   */
  internal fun arrivaAInternet(context: Context): Boolean = try {
    EngineNetwork.current(context).online
  } catch (_: Exception) {
    false
  }

  /** Vero se i consensi sono arrivati sul disco. L'estensione di KTX scrive allo stesso modo ma non lo dice. */
  @SuppressLint("UseKtx")
  private fun salvati(consensi: SharedPreferences): Boolean = consensi.edit().commit()
}

/**
 * Il rinnovo del catalogo dei modelli quando il no viene solo da li' ([StatoFoto.daRinnovare]): uno alla volta, fuori dalla
 * risposta all'app, e per ogni servizio al massimo uno ogni [PAUSA] anche se non serve a niente. Se la chiave non si legge o
 * il servizio non risponde, riprovare a ogni domanda non cambierebbe nulla.
 */
internal class RinnovoFoto(
  private val scope: CoroutineScope,
  private val clock: () -> Long,
  private val rinnova: suspend (ProviderId, Boolean) -> Unit,
) {
  private var inCorso = false
  private val dopo = HashMap<ProviderId, Long>()

  fun chiedi(rinnovo: RinnovoCatalogo) {
    // Guardare l'ora e prendersi il turno e' un passo solo, o due domande insieme lo farebbero due volte.
    synchronized(dopo) {
      if (inCorso || (dopo[rinnovo.servizio] ?: Long.MIN_VALUE) > clock()) return
      inCorso = true
      dopo[rinnovo.servizio] = clock() + PAUSA
    }
    scope.launch {
      try {
        rinnova(rinnovo.servizio, rinnovo.forza)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w("FotoPerLeApp", "catalogo non rinnovato: ${e.javaClass.simpleName}")
      } finally {
        synchronized(dopo) { inCorso = false }
      }
    }
  }

  companion object {
    const val PAUSA = 15 * 60_000L
  }
}
