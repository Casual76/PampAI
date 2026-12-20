package dev.pampa.pampai.assist

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.pampa.pampai.MainActivity
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.pampa.pampai.core.assistant.assist.foto.NotificheFoto
import dev.pampa.pampai.core.assistant.assist.foto.RiepilogoConsensoFoto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * F12.pampai.4a1 · L'Activity di passaggio dell'assistenza, per le due azioni dell'engine:
 * - `ASSIST_CONSENT` ([AiAssistConsent]): il foglio del sì per un'app della tabella. Chi chiede lo dice **il sistema**
 *   (`callingPackage`, con la stessa firma o la firma di sviluppo della tabella), mai l'intent: un chiamante assente o
 *   fuori tabella riceve `RESULT_CANCELED` senza vedere niente; un consenso gia' deciso torna subito; altrimenti si
 *   chiede con i tasti dell'engine e si risponde `RESULT_OK` con la scelta.
 * - `OPEN_ASSIST_CHAT` ([AiAssistChatLink]): apre PampAI. Sulla chat chiesta solo se e' davvero dell'app che chiede
 *   (F12.pampai.4b: la chat dei file pronta si apre dentro «Dalle app»; altrimenti la home, [MainActivity.EXTRA_HOME],
 *   qualunque pagina ci fosse davanti), e senza mai dire se una chat d'altri esiste. La query del registro gira su IO,
 *   ma questa Activity aspetta la risposta sul filo principale (prima dell'avvio dei dati al piu' 1,5 s, poi la home).
 *   L1: la chat verificata va a `MainActivity` con un biglietto una tantum ([AssistGateHandoff]): `MainActivity` e'
 *   esportata, e senza il biglietto non apre nessuna chat.
 * - C10: il chiamante si verifica **prima** di leggere qualunque extra, e un extra illeggibile non fa cadere il processo.
 *
 * Trasparente, fuori dai recenti, senza storia e **non** `singleTask`: con `singleTask` il sistema non direbbe chi chiama.
 */
class AssistGateActivity : Activity() {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var dialog: AlertDialog? = null
  private var avvisoNotifiche: View? = null
  private var mostrandoFoto = false
  private var inAttesaDiNotifiche = false
  private var permessoNegatoDefinitivamente = false
  private var richiestiSalvati: Set<String>? = null

  /**
   * Vero mentre si salva una risposta e dopo la chiusura: due tocchi quasi insieme su tasti diversi valgono come il primo,
   * e dopo «Chiudi» non si salva piu' niente. Solo dal filo principale.
   */
  private var deciding = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (savedInstanceState != null) {
      inAttesaDiNotifiche = savedInstanceState.getBoolean(STATE_ATTESA_NOTIFICHE, false)
      permessoNegatoDefinitivamente = savedInstanceState.getBoolean(STATE_NEGATO_DEFINITIVO, false)
      richiestiSalvati = savedInstanceState.getStringArrayList(STATE_RICHIESTI)?.toSet()
    }
    val source = applicationContext as? AssistHostSource ?: return close(RESULT_CANCELED)
    when {
      AiAssistConsent.isRequest(intent) -> requestConsent(source)
      AiAssistChatLink.isRequest(intent) -> openChat(source.assistHost())
      else -> close(RESULT_CANCELED)
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    outState.putBoolean(STATE_ATTESA_NOTIFICHE, inAttesaDiNotifiche)
    outState.putBoolean(STATE_NEGATO_DEFINITIVO, permessoNegatoDefinitivamente)
    richiestiSalvati?.let { outState.putStringArrayList(STATE_RICHIESTI, ArrayList(it)) }
  }

  override fun onResume() {
    super.onResume()
    inAttesaDiNotifiche = false
    if (mostrandoFoto) aggiornaAvvisoNotifiche()
  }

  override fun onStop() {
    super.onStop()
    // Senza android:noHistory="true" (serve per rientrare dalle Impostazioni notifiche): chiude comunque se la persona
    // lascia il foglio con Home o cambio app, tranne durante rotazione, salvataggio o apertura delle notifiche.
    if (!isChangingConfigurations && !inAttesaDiNotifiche && !deciding && !isFinishing) {
      close(RESULT_CANCELED)
    }
  }

  override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    if (requestCode != REQUEST_NOTIFICATIONS) return
    // Anche su cortocircuito sincrono (doppio tocco) non resta mai bloccato a true fino al prossimo onResume.
    inAttesaDiNotifiche = false
    aggiornaAvvisoNotifiche()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      if (NotificheFoto.haPermesso(this)) {
        permessoNegatoDefinitivamente = false
      } else if (grantResults.isNotEmpty()) {
        // Non aprire mai di colpo le Impostazioni qui. Su Android 13+ il 1° rifiuto esplicito imposta rationale = true
        // (il tocco successivo puo' mostrare ancora il prompt OS); se rationale e' false (2° rifiuto o permesso gia'
        // negato prima del foglio), il prossimo tocco esplicito su «Attiva le notifiche» apre subito le Impostazioni.
        val rationale = shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        permessoNegatoDefinitivamente = !rationale
      }
    }
  }

  override fun onDestroy() {
    scope.cancel()
    avvisoNotifiche = null
    mostrandoFoto = false
    dialog?.setOnCancelListener(null)
    dialog?.dismiss()
    dialog = null
    super.onDestroy()
  }

  private fun requestConsent(source: AssistHostSource) {
    // C10: chi chiama prima di tutto, dal sistema; gli extra solo dopo, e solo se si leggono (un `Parcelable` sconosciuto
    // al processo di PampAI li rende illeggibili: la richiesta e' rifiutata, il processo resta in piedi).
    val policy = source.consentPolicy()
    val caller = AiAssistConsent.callerOf(this, policy) ?: return close(RESULT_CANCELED)
    if (policy.entryFor(caller) == null) return close(RESULT_CANCELED)
    val read = richiestiSalvati?.let { Result.success(it) } ?: runCatching { AiAssistConsent.needsOf(intent) }
    forgetExtras()
    val requested = read.getOrElse { return close(RESULT_CANCELED) }
    richiestiSalvati = requested
    val transcribe = AiAssistError.NeedsTranscribe in requested
    val correct = AiAssistError.NeedsCorrect in requested && policy.allows(caller, AiAssistError.NeedsCorrect)
    val imageEdit = AiAssistError.NeedsImageEdit in requested && policy.allows(caller, AiAssistPolicy.ScopeImageEdit)
    // L'avvio e la costruzione del grafo possono proseguire su IO dopo il limite del foglio.
    val loading = scope.async {
      runCatching { if (transcribe || correct || imageEdit) source.consentHost() else source.basicConsentHost() }.getOrNull()
    }
    scope.launch {
      if (!loading.isCompleted) {
        dialog = AlertDialog.Builder(this@AssistGateActivity)
          .setMessage("PampAI si sta avviando…")
          .setOnCancelListener { close(RESULT_CANCELED) }
          .show()
      }
      val host = withTimeoutOrNull(4_000L) { loading.await() }
      loading.cancel()
      dialog?.dismiss()
      if (isFinishing || isDestroyed) return@launch
      if (host == null || transcribe && host.parts.none { it is AiAssistTranscriptionHost } ||
        correct && host.parts.none { it is AiAssistCorrectHost } ||
        imageEdit && host.parts.none { it is AiAssistImageEditHost }) {
        unavailable()
      } else {
        consent(source, host, caller, requested)
      }
    }
  }

  private fun unavailable() {
    // Nessun sì o no inventato. Il client distingue «non chiesto» da Indietro.
    val none = AiAssistConsentState.NotAsked
    dialog = AlertDialog.Builder(this)
      .setMessage("PampAI non è ancora pronta. Nessun permesso è stato cambiato. Riprova tra poco.")
      .setPositiveButton("Chiudi") { _, _ ->
        setResult(RESULT_OK, AiAssistConsent.resultIntent(AiAssistConsent.Step.Decided(none, none)))
        finish()
      }
      .setOnCancelListener { close(RESULT_CANCELED) }
      .show()
  }

  private fun consent(source: AssistHostSource, host: AiAssistHost, caller: String, requested: Set<String>) {
    val needs = requested.filterTo(mutableSetOf()) {
      when (it) {
        AiAssistError.NeedsPage -> true
        AiAssistError.NeedsFile -> host.files != null
        AiAssistError.NeedsCorrect -> host.parts.any { part -> part is AiAssistCorrectHost }
        AiAssistError.NeedsTranscribe -> host.parts.any { part -> part is AiAssistTranscriptionHost }
        AiAssistError.NeedsImageEdit -> host.policy.allows(caller, AiAssistPolicy.ScopeImageEdit) &&
          host.parts.any { part -> part is AiAssistImageEditHost }
        else -> false
      }
    }
    val flow = AiAssistConsent(host)
    when (val step = runCatching { flow.begin(caller, needs) }.getOrElse { return close(RESULT_CANCELED) }) {
      AiAssistConsent.Step.Refused -> close(RESULT_CANCELED)
      is AiAssistConsent.Step.Decided -> {
        setResult(RESULT_OK, AiAssistConsent.resultIntent(step))
        finish()
      }
      is AiAssistConsent.Step.Ask -> {
        if (AiAssistError.NeedsImageEdit in step.needs) {
          scope.launch {
            val riepilogo = withContext(Dispatchers.IO) { runCatching { source.photoConsentSummary() }.getOrNull() }
            if (isFinishing || isDestroyed) return@launch
            ask(source, host, flow, step, riepilogo)
          }
        } else {
          ask(source, host, flow, step, null)
        }
      }
    }
  }

  /** Il foglio del sì: la domanda e i tasti dell'engine (due o tre), nella lingua del telefono. */
  private fun ask(
    source: AssistHostSource,
    host: AiAssistHost,
    flow: AiAssistConsent,
    step: AiAssistConsent.Step.Ask,
    riepilogoFoto: RiepilogoConsensoFoto?,
  ) {
    val chiedeFoto = AiAssistError.NeedsImageEdit in step.needs
    val choices = step.choices
    val titolo = if (chiedeFoto && source.isTestVariant()) "${step.appName} · $TITOLO_PROVA" else step.appName
    val messaggio = if (chiedeFoto) {
      val tastiera = host.policy.entryFor(step.packageName)?.requiresHistory == true || NotificheFoto.eTastiera(step.packageName)
      "${step.question}\n\n${NotificheFoto.paragrafoConsenso(tastiera, riepilogoFoto)}"
    } else {
      step.question
    }
    val builder = AlertDialog.Builder(this)
      .setTitle(titolo)
      .setMessage(messaggio)
      .setCancelable(true)
      .setOnCancelListener { close(RESULT_CANCELED) }
    if (chiedeFoto) {
      val banner = creaBannerNotifiche()
      avvisoNotifiche = banner
      mostrandoFoto = true
      aggiornaAvvisoNotifiche()
      builder.setView(banner)
    }
    choices.firstOrNull()?.let { c -> builder.setPositiveButton(c.label) { _, _ -> decide(host, flow, step, c) } }
    if (choices.size == 3) choices[1].let { c -> builder.setNeutralButton(c.label) { _, _ -> decide(host, flow, step, c) } }
    if (choices.size >= 2) choices.last().let { c -> builder.setNegativeButton(c.label) { _, _ -> decide(host, flow, step, c) } }
    dialog = builder.show().also(::refuseObscuredTouches)
  }

  private fun creaBannerNotifiche(): View {
    val padH = dp(24)
    val padV = dp(8)
    return LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(padH, padV, padH, padV)
      addView(TextView(this@AssistGateActivity).apply {
        text = NotificheFoto.AVVISO_NOTIFICHE
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
      })
      addView(Button(this@AssistGateActivity).apply {
        text = NotificheFoto.AZIONE_NOTIFICHE
        filterTouchesWhenObscured = true
        setOnClickListener { attivaNotifiche() }
      })
    }
  }

  private fun attivaNotifiche() {
    val stato = NotificheFoto.stato(this)
    val chiederaPermesso = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      !stato.permesso && !permessoNegatoDefinitivamente
    inAttesaDiNotifiche = true
    if (chiederaPermesso) {
      if (runCatching { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS) }.isFailure) {
        inAttesaDiNotifiche = false
      }
    } else if (!NotificheFoto.apriImpostazioni(this)) {
      inAttesaDiNotifiche = false
    }
  }

  private fun aggiornaAvvisoNotifiche() {
    avvisoNotifiche?.visibility = if (NotificheFoto.attive(this)) View.GONE else View.VISIBLE
  }

  private fun dp(value: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

  private fun refuseObscuredTouches(shown: AlertDialog) {
    shown.window?.decorView?.filterTouchesWhenObscured = true
    for (id in listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
      shown.getButton(id)?.filterTouchesWhenObscured = true
    }
  }

  private fun decide(host: AiAssistHost, flow: AiAssistConsent, step: AiAssistConsent.Step.Ask, choice: AiAssistConsent.Choice) {
    if (deciding) return
    deciding = true
    scope.launch {
      val decided = try {
        withContext(Dispatchers.IO) {
          val open = stillOpen(host, step)
          withoutOrphans(host, step, open, flow.answer(step, choice))
        }
      } catch (_: Exception) {
        return@launch close(RESULT_CANCELED)
      }
      if (decided.notSaved.isEmpty()) finishWith(decided) else notSaved(host, flow, step, choice, decided)
    }
  }

  /**
   * P-116: mentre la persona risponde l'app puo' essere bloccata o dimenticata, e un sì secondario (trascrizione, pagina)
   * si scriverebbe lo stesso: tornerebbe valido da solo alla prossima autorizzazione. Con l'app bloccata si tolgono solo
   * quelli scritti da questa risposta, cioe' ancora da chiedere un attimo prima ([open]), perche' il blocco conserva i
   * permessi dati altrove. Con l'app da chiedere si tolgono tutti quelli del foglio: «Dimentica l'app» li cancella tutti, e
   * nel dubbio e' meglio richiederli che tenerli.
   */
  private fun withoutOrphans(
    host: AiAssistHost, step: AiAssistConsent.Step.Ask, open: Set<String>, decided: AiAssistConsent.Step.Decided,
  ): AiAssistConsent.Step.Decided {
    if (decided.app == AiAssistConsentState.Allowed) return decided
    val suspects = if (decided.app == AiAssistConsentState.Denied) open else asked(step)
    val orphans = suspects.filterTo(LinkedHashSet()) { decided.state(it) == AiAssistConsentState.Allowed }
    if (orphans.isEmpty()) return decided
    orphans.forEach { host.setNeedConsent(step.packageName, it, AiAssistConsentState.NotAsked) }
    return current(host, step.packageName, decided.needs.keys).copy(notSaved = decided.notSaved + orphans)
  }

  /** I permessi secondari che questo foglio chiede. */
  private fun asked(step: AiAssistConsent.Step.Ask): Set<String> = step.needs + setOfNotNull(
    AiAssistError.NeedsPage.takeIf { step.askPage }, AiAssistError.NeedsFile.takeIf { step.askFile },
  )

  private fun stillOpen(host: AiAssistHost, step: AiAssistConsent.Step.Ask): Set<String> =
    asked(step).filterTo(LinkedHashSet()) { host.needConsent(step.packageName, it) == AiAssistConsentState.NotAsked }

  private fun current(host: AiAssistHost, pkg: String, needs: Set<String>) = AiAssistConsent.Step.Decided(
    app = host.needConsent(pkg, AiAssistError.NeedsApp),
    page = host.consents.pageConsent(pkg),
    file = host.consents.fileConsent(pkg),
    needs = needs.associateWith { host.needConsent(pkg, it) },
  )

  private fun finishWith(decided: AiAssistConsent.Step.Decided) {
    deciding = true
    setResult(RESULT_OK, AiAssistConsent.resultIntent(decided))
    finish()
  }

  /**
   * R39: il foglio si chiude come fatto solo se la scelta e' salvata. Se gli archivi sono ancora in apertura si puo'
   * ripetere la stessa risposta; se la scelta e' stata fatta altrove, o l'app e' stata bloccata o dimenticata, vale
   * quella e qui si dice soltanto (riprovare non la cambierebbe). All'app torna lo stato riletto alla chiusura
   * ([closeWithCurrent]).
   */
  private fun notSaved(
    host: AiAssistHost, flow: AiAssistConsent, step: AiAssistConsent.Step.Ask, choice: AiAssistConsent.Choice,
    decided: AiAssistConsent.Step.Decided,
  ) {
    mostrandoFoto = false
    avvisoNotifiche = null
    deciding = false
    val blocked = decided.app == AiAssistConsentState.Denied
    // Senza il sì dell'app, se questo foglio non lo chiedeva, ripetere la risposta non puo' riuscire.
    val repeatable = decided.app == AiAssistConsentState.Allowed || step.askApp && !blocked
    val retry = repeatable && decided.notSaved.any { decided.state(it) == AiAssistConsentState.NotAsked }
    val builder = AlertDialog.Builder(this).setOnCancelListener { close(RESULT_CANCELED) }
    if (retry) {
      builder.setMessage("PampAI sta ancora aprendo i suoi archivi. La tua scelta non è stata salvata. Riprova tra poco.")
        .setPositiveButton("Riprova") { _, _ -> decide(host, flow, step, choice) }
        .setNegativeButton("Chiudi") { _, _ -> closeWithCurrent(host, step, decided) }
    } else {
      val why = if (blocked) "Nel frattempo quest'app è stata bloccata e il tuo permesso non è stato salvato. "
        else "Nel frattempo questa scelta è cambiata e la tua risposta non è stata salvata. "
      builder.setMessage(why + "Puoi rivederla in PampAI, in «App che usano PampAI».")
        .setPositiveButton("Chiudi") { _, _ -> closeWithCurrent(host, step, decided) }
    }
    dialog = builder.show().also(::refuseObscuredTouches)
  }

  /** Con l'avviso aperto un permesso puo' cambiare ancora: all'app si dice quello di adesso, o niente se non si legge. */
  private fun closeWithCurrent(host: AiAssistHost, step: AiAssistConsent.Step.Ask, decided: AiAssistConsent.Step.Decided) {
    if (deciding) return
    finishWith(runCatching { current(host, step.packageName, decided.needs.keys) }.getOrElse { return close(RESULT_CANCELED) })
  }

  private fun openChat(host: AiAssistHost) {
    // C10: prima chi chiama; la chat (un extra) si legge solo per un chiamante valido, e un extra illeggibile vale «nessuna».
    val caller = AiAssistConsent.callerOf(this, host.policy)
    val target = if (caller == null) {
      AiAssistChatLink.Target.Home
    } else {
      val chatId = runCatching { intent?.getStringExtra(AiAssistChatLink.EXTRA_CHAT) }.getOrNull()
      AiAssistChatLink(host).resolve(caller, chatId)
    }
    forgetExtras()
    val next = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    when (target) {
      is AiAssistChatLink.Target.Chat -> next.putExtra(EXTRA_ASSIST_CHAT, target.chatId).putExtra(EXTRA_ASSIST_APP, target.packageName)
        .putExtra(EXTRA_ASSIST_TICKET, AssistGateHandoff.issue(target.chatId, target.packageName))
      // La home davvero: anche se in PampAI c'e' davanti Profilo, Impostazioni, Memoria o Consumi.
      AiAssistChatLink.Target.Home -> next.putExtra(MainActivity.EXTRA_HOME, true)
    }
    startActivity(next)
    finish()
  }

  /**
   * C10: gli extra dell'app sono stati letti (o non si leggevano): l'Activity resta con un intent senza, perche' il
   * framework li rilegge da se' (per esempio `startActivity` controlla l'intent dell'Activity per l'autofill) e un extra
   * illeggibile farebbe cadere il processo li'.
   */
  private fun forgetExtras() {
    setIntent(Intent(intent?.action))
  }

  private fun close(code: Int) {
    deciding = true
    forgetExtras()
    setResult(code)
    finish()
  }

  companion object {
    /** La chat «Dalle app» da aprire in PampAI (solo una chat dell'app che chiede; .4a2 la legge). */
    const val EXTRA_ASSIST_CHAT = "dev.pampa.pampai.extra.ASSIST_CHAT"

    /** Il pacchetto dell'app di quella chat. */
    const val EXTRA_ASSIST_APP = "dev.pampa.pampai.extra.ASSIST_APP"

    /** L1: il biglietto una tantum di [AssistGateHandoff]: senza, `MainActivity` non apre la chat. */
    const val EXTRA_ASSIST_TICKET = "dev.pampa.pampai.extra.ASSIST_TICKET"

    /** F12.pampai.27a (A6): identificazione chiara della variante di prova nel titolo del consenso foto. */
    const val TITOLO_PROVA = "PampAI di prova"
    internal const val REQUEST_NOTIFICATIONS = 2701
    private const val STATE_ATTESA_NOTIFICHE = "foto_attesa_notifiche"
    private const val STATE_NEGATO_DEFINITIVO = "foto_negato_definitivo"
    private const val STATE_RICHIESTI = "foto_richiesti"
  }
}
