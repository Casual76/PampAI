package dev.pampa.pampai.core.assistant.assist.foto

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * La scelta del modello foto verificata da mostrare nel primo consenso: solo dati locali, mai modelli inventati.
 *
 * @param costo [AiAssistImageEdit.CostFree], [AiAssistImageEdit.CostPaid] o [AiAssistImageEdit.CostUnknown].
 */
data class RiepilogoConsensoFoto(
  val servizio: String,
  val modello: String,
  val costo: String,
  val prezzoUsd: Double?,
)

/**
 * F12.pampai.27a · Stato delle notifiche di PampAI per le conferme delle foto, apertura di permesso/impostazioni e testi
 * condivisi fra foglio del consenso (`:app`), finestra del sì (`:app`) e impostazioni (`:feature-assistant`, tappa 5).
 */
object NotificheFoto {
  /** Canale dedicato alle conferme delle modifiche foto: alta importanza (heads-up), visibilita' privata. */
  const val CANALE_CONFERME = "pampai_assist_photo_confirm"
  const val NOME_CANALE = "Conferme modifica foto"
  private const val DESCRIZIONE_CANALE = "Il sì che un'altra app chiede ad Aria prima di modificare una foto"

  const val AVVISO_NOTIFICHE = ModificaFotoPampai.MOTIVO_AVVISI
  const val AZIONE_NOTIFICHE = "Attiva le notifiche"

  const val TASTO_MODIFICA = "Modifica"
  const val TASTO_CONSENTI_MODELLO = "Consenti per questo modello"
  const val TASTO_ANNULLA = "Annulla"

  const val AVVISO_REVOCA = "La modifica si ferma. Se la foto è già partita, il servizio potrebbe addebitartela"

  /** Stato completo delle notifiche: permesso Android 13+, notifiche dell'app e canale (se gia' creato). */
  data class Stato(
    val permesso: Boolean,
    val appAbilitata: Boolean,
    val canaleSpento: Boolean,
  ) {
    val attive: Boolean get() = permesso && appAbilitata && !canaleSpento
  }

  /** Vero se [packageName] e' Fluid Keyboard (anche in variante di sviluppo). */
  fun eTastiera(packageName: String): Boolean =
    packageName == AiAssistPolicy.KeyboardPackage ||
      AiAssistPolicy.DEV_SUFFIXES.any { packageName == AiAssistPolicy.KeyboardPackage + it }

  fun haPermesso(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

  /** Verifica completa: `POST_NOTIFICATIONS` (API 33+), `areNotificationsEnabled()` e canale != `IMPORTANCE_NONE`. */
  fun stato(context: Context): Stato {
    val permesso = haPermesso(context)
    val manager = runCatching { context.getSystemService(NotificationManager::class.java) }.getOrNull()
    val appAbilitata = runCatching {
      manager?.areNotificationsEnabled() ?: NotificationManagerCompat.from(context).areNotificationsEnabled()
    }.getOrDefault(true)
    val canale = runCatching { manager?.getNotificationChannel(CANALE_CONFERME) }.getOrNull()
    val canaleSpento = canale != null && canale.importance == NotificationManager.IMPORTANCE_NONE
    return Stato(permesso = permesso, appAbilitata = appAbilitata, canaleSpento = canaleSpento)
  }

  fun attive(context: Context): Boolean = stato(context).attive

  /** Crea il canale delle conferme foto una volta sola (alta importanza, privato a schermo bloccato). */
  fun assicuraCanale(manager: NotificationManager) {
    if (manager.getNotificationChannel(CANALE_CONFERME) != null) return
    val canale = NotificationChannel(CANALE_CONFERME, NOME_CANALE, NotificationManager.IMPORTANCE_HIGH).apply {
      description = DESCRIZIONE_CANALE
      lockscreenVisibility = Notification.VISIBILITY_PRIVATE
    }
    manager.createNotificationChannel(canale)
  }

  /**
   * L'Intent migliore per riaccendere le notifiche delle conferme foto: la pagina del canale se il solo canale e'
   * spento, altrimenti le impostazioni notifiche dell'app.
   */
  fun intentImpostazioni(context: Context): Intent {
    val s = stato(context)
    return if (s.permesso && s.appAbilitata && s.canaleSpento) {
      Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, CANALE_CONFERME)
    } else {
      Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
  }

  /** Apre le impostazioni del canale o delle notifiche dell'app, con ripiego sulla scheda dell'app. */
  fun apriImpostazioni(context: Context): Boolean {
    val primario = intentImpostazioni(context).apply {
      if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { context.startActivity(primario) }.isSuccess) return true
    val appNotifiche = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
      .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      .apply { if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    if (primario.action != Settings.ACTION_APP_NOTIFICATION_SETTINGS &&
      runCatching { context.startActivity(appNotifiche) }.isSuccess
    ) return true
    val dettagli = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
      .apply { if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    return runCatching { context.startActivity(dettagli) }.isSuccess
  }

  /**
   * Chiede `POST_NOTIFICATIONS` se possibile su Android 13+, altrimenti apre le impostazioni del canale o dell'app.
   * Ritorna vero se ha avviato la richiesta del permesso, falso se ha aperto le impostazioni.
   */
  fun richiediOImpostazioni(activity: Activity, requestCode: Int, permessoNegatoDefinitivamente: Boolean = false): Boolean {
    val s = stato(activity)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !s.permesso && !permessoNegatoDefinitivamente) {
      activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), requestCode)
      return true
    }
    apriImpostazioni(activity)
    return false
  }

  /** Formato italiano con virgola, es. `0,04 USD`. */
  fun formattaUsd(usd: Double): String {
    val testo = if (usd == 0.0 || usd >= 0.01) {
      String.format(Locale.US, "%.2f", usd)
    } else {
      BigDecimal.valueOf(usd).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }
    return testo.replace('.', ',') + " USD"
  }

  /** Il solo paragrafo di PampAI sotto `step.question` nel primo consenso con `image_edit` (§ 1). */
  fun paragrafoConsenso(tastiera: Boolean, riepilogo: RiepilogoConsensoFoto?): String {
    val apertura = if (riepilogo != null) {
      val costo = when {
        riepilogo.costo == AiAssistImageEdit.CostFree -> "gratuito"
        riepilogo.costo == AiAssistImageEdit.CostPaid && riepilogo.prezzoUsd != null ->
          "circa ${formattaUsd(riepilogo.prezzoUsd)} a modifica"
        else -> "prezzo non noto"
      }
      "Ora useresti ${riepilogo.servizio} ${riepilogo.modello}, $costo."
    } else {
      "Non hai ancora scelto un modello per modificare le foto in PampAI."
    }
    return if (tastiera) {
      "$apertura Le modifiche che chiedi partono anche se costano. Ti chiederemo conferma alla prima modifica con prezzo ignoto, per richieste ravvicinate, in secondo piano o con testo non fidato. La copia resta in PampAI al massimo un'ora."
    } else {
      "$apertura Ti chiederemo conferma per ogni modifica a pagamento. La copia resta in PampAI al massimo un'ora."
    }
  }

  /** Il messaggio della finestra del sì: puntuale o primo sì H4 (`perSempre`), senza mai anteprima ne' istruzione. */
  fun messaggioConferma(domanda: DomandaFoto): String = "${azioneConferma(domanda)}\n\n${costoConferma(domanda)}"

  /** Che cosa vuole fare l'app: la finestra lo tiene fermo sotto il suo nome. */
  fun azioneConferma(domanda: DomandaFoto): String =
    "${domanda.nomeApp} vuole modificare una foto con ${domanda.servizio} ${domanda.modello}"

  /** Quanto puo' costare, e che cosa si concede. */
  fun costoConferma(domanda: DomandaFoto): String =
    if (domanda.perSempre) {
      "Il prezzo non è noto. Se consenti, da ora questo modello potrà partire senza chiedertelo e senza un limite di spesa. Puoi cambiare idea in App che usano PampAI"
    } else {
      when {
        domanda.prezzoUsd == null -> "Il prezzo non è noto. La modifica può costare."
        domanda.prezzoUsd == 0.0 -> "Modello gratuito."
        else -> "Circa ${formattaUsd(domanda.prezzoUsd)} a modifica"
      }
    }

  fun testoConferma(domanda: DomandaFoto): String =
    if (domanda.perSempre) TASTO_CONSENTI_MODELLO else TASTO_MODIFICA
}
