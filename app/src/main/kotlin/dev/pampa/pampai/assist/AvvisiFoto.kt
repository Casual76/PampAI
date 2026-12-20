package dev.pampa.pampai.assist

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dev.pampa.pampai.R
import dev.pampa.pampai.core.assistant.assist.foto.ConfermeFoto
import dev.pampa.pampai.core.assistant.assist.foto.DomandaFoto
import dev.pampa.pampai.core.assistant.assist.foto.NotificheFoto
import dev.pampa.pampai.core.assistant.assist.foto.PresentatoreFoto
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * F12.pampai.27a · Il [PresentatoreFoto] reale di Android: gestisce la finestra del sì (una alla volta), il timer di
 * ripiego da 400 ms e la notifica privata sul canale [NotificheFoto.CANALE_CONFERME].
 *
 * - **Mai tasti di conferma/pagamento nella notifica**: il tocco apre solo [ConfermaFotoInternaActivity] (non esportata)
 *   con il solo `gettone` casuale monouso (mai `opId`, foto o istruzione); a schermo bloccato si vede solo «Apri PampAI».
 * - **Scarto notifica (`deleteIntent` → [AvvisiFotoScartoReceiver])**: chiude con `false` solo se non c'e' una finestra
 *   aperta per quella richiesta.
 * - **Notifiche spente con P-113 attiva**: per Gallery in primo piano resta consentito il percorso diretto verificato
 *   (`confirmUri`); per Keyboard, richieste in secondo piano (`sfondo`) o senza percorso diretto, se non si apre la
 *   finestra e le notifiche sono spente chiude subito con `false` (`spent = false`) senza attendere 120 s.
 */
class AvvisiFoto(
  context: Context,
  private val conferme: () -> ConfermeFoto?,
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
  private val attesaRipiegoMillis: Long = ATTESA_RIPIEGO_MILLIS,
  private val percorsoDiretto: Boolean = true,
  private val apriInterna: (Context, Intent) -> Boolean = { ctx, intent -> runCatching { ctx.startActivity(intent) }.isSuccess },
) : PresentatoreFoto {

  private val context: Context = context.applicationContext ?: context
  private val lock = Any()
  private val notificheLock = Any()
  private val sequenze = AtomicInteger()

  private class FinestraAttiva(
    val gettone: String,
    val istanzaId: Long,
    var chiudiSilenziosamente: () -> Unit,
  )

  private class Voce(val domanda: DomandaFoto, val sequenza: Int) {
    val tag: String = "foto-conferma-$sequenza"
    @Volatile var istanzaVisibile: Long? = null
    val visibile: Boolean get() = istanzaVisibile != null
    var notificata: Boolean = false
    var timer: Job? = null
    @Volatile var chiusa: Boolean = false
  }

  private val voci = HashMap<String, Voce>()
  private val visibiliPrima = HashMap<String, FinestraAttiva>()
  @Volatile private var finestraAttiva: FinestraAttiva? = null

  /** Stato notifiche completo (permesso API 33+, notifiche app, canale != IMPORTANCE_NONE). */
  fun notificheAttive(): Boolean = NotificheFoto.attive(context)

  override fun raggiungibile(): Boolean = notificheAttive() || percorsoDiretto

  override fun mostra(domanda: DomandaFoto): Boolean {
    val direttoPerQuesta = haPercorsoDiretto(domanda)
    val voce = Voce(domanda, sequenze.incrementAndGet())
    var provaInterna = false
    var pubblicaSubito = false
    var avviaTimer = false

    synchronized(lock) {
      voci[domanda.gettone] = voce
      val giaVisibile = visibiliPrima.remove(domanda.gettone)
      val giaReclamata = conferme()?.eReclamata(domanda.app, domanda.opId) == true
      when {
        giaVisibile != null -> {
          voce.istanzaVisibile = giaVisibile.istanzaId
          finestraAttiva = giaVisibile
          return true
        }
        giaReclamata -> {
          // La porta esterna P-113 sta gia' aprendo la finestra per questa richiesta: niente seconda Activity.
          avviaTimer = true
        }
        finestraAttiva != null && finestraAttiva?.gettone != domanda.gettone -> {
          // Una finestra alla volta: le altre richieste restano raggiungibili dalla propria notifica entro 120 s.
          if (notificheAttive()) {
            voce.notificata = true
            pubblicaSubito = true
          } else if (!direttoPerQuesta) {
            voce.chiusa = true
            voci.remove(domanda.gettone)
            return false
          }
        }
        else -> {
          provaInterna = true
        }
      }
    }

    if (pubblicaSubito) {
      pubblicaNotifica(voce)
      return true
    }

    if (provaInterna) {
      val intent = ConfermaFotoInternaActivity.intent(context, domanda.gettone)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
      val avviata = runCatching { apriInterna(context, intent) }.getOrDefault(false)
      synchronized(lock) {
        if (voce.chiusa) return false
        if (voce.visibile) return true
        if (!avviata) {
          if (notificheAttive()) {
            voce.notificata = true
            pubblicaSubito = true
          } else if (!direttoPerQuesta) {
            voce.chiusa = true
            voci.remove(domanda.gettone)
            return false
          }
        } else {
          avviaTimer = true
        }
      }
      if (pubblicaSubito) {
        pubblicaNotifica(voce)
        return true
      }
    }

    if (avviaTimer) {
      val job = scope.launch {
        delay(attesaRipiegoMillis)
        alTermineAttesa(domanda.gettone)
      }
      synchronized(lock) {
        if (voce.chiusa || voce.visibile) job.cancel() else voce.timer = job
      }
    }
    return true
  }

  override fun ritira(domanda: DomandaFoto) {
    val tag = synchronized(lock) {
      visibiliPrima.remove(domanda.gettone)
      if (finestraAttiva?.gettone == domanda.gettone) finestraAttiva = null
      val voce = voci.remove(domanda.gettone) ?: return@synchronized null
      voce.chiusa = true
      voce.istanzaVisibile = null
      voce.notificata = false
      voce.timer?.cancel()
      voce.timer = null
      voce.tag
    }
    if (tag != null) cancellaNotifica(tag)
  }

  /**
   * La finestra [istanzaId] di [gettone] si e' resa visibile (`onResume`): ferma il timer dei 400 ms, toglie
   * l'eventuale notifica e mantiene strettamente **una finestra alla volta**.
   *
   * Restituisce `false` se [gettone] non e' piu' in attesa (es. ritirato fra il controllo e `onResume`), senza
   * sporcare `finestraAttiva` ne' `visibiliPrima`.
   * - Stesso gettone (`Act1` → `Act2`): trasferisce il possesso a [istanzaId] e chiude silenziosamente `Act1` senza
   *   rispondere `false` ne' ripubblicare la notifica; il successivo `Act1.onStop` sara' un no-op.
   * - Gettone diverso (`A` → `B`): chiude silenziosamente `A` senza rispondere `false` e ripropone la notifica di `A`
   *   (se ancora in attesa e notifiche attive) cosi' `A` resta raggiungibile entro 120 s.
   */
  fun finestraVisibile(
    gettone: String,
    istanzaId: Long,
    chiudiSilenziosamente: () -> Unit = {},
  ): Boolean {
    var daTogliereTag: String? = null
    var daChiuderePrecedente: (() -> Unit)? = null
    var daPubblicarePrecedente: Voce? = null

    synchronized(lock) {
      if (conferme()?.inAttesa(gettone) == null) return false
      val voce = voci[gettone]
      if (voce != null && voce.chiusa) return false

      val precedente = finestraAttiva
      if (precedente != null && precedente.istanzaId != istanzaId) {
        daChiuderePrecedente = precedente.chiudiSilenziosamente
        if (precedente.gettone != gettone) {
          val vocePrec = voci[precedente.gettone]
          if (vocePrec != null && !vocePrec.chiusa && vocePrec.istanzaVisibile == precedente.istanzaId) {
            vocePrec.istanzaVisibile = null
            vocePrec.timer?.cancel()
            vocePrec.timer = null
            if (conferme()?.inAttesa(precedente.gettone) != null && notificheAttive()) {
              vocePrec.notificata = true
              daPubblicarePrecedente = vocePrec
            }
          }
          if (visibiliPrima[precedente.gettone]?.istanzaId == precedente.istanzaId) {
            visibiliPrima.remove(precedente.gettone)
          }
        }
      }

      val nuova = FinestraAttiva(gettone, istanzaId, chiudiSilenziosamente)
      finestraAttiva = nuova
      if (voce == null) {
        visibiliPrima[gettone] = nuova
      } else {
        voce.istanzaVisibile = istanzaId
        voce.timer?.cancel()
        voce.timer = null
        if (voce.notificata) {
          daTogliereTag = voce.tag
          voce.notificata = false
        }
      }
    }

    daChiuderePrecedente?.invoke()
    if (daTogliereTag != null) cancellaNotifica(daTogliereTag!!)
    if (daPubblicarePrecedente != null) pubblicaNotifica(daPubblicarePrecedente!!)
    return true
  }

  /**
   * Home o cambio app (`onStop` con `!isChangingConfigurations`): **non** risponde `false`; ripropone la notifica
   * **solo** se [istanzaId] e' ancora l'istanza visibile per [gettone] (cosi' un `Act1.onStop` dopo `Act2.onResume` e'
   * un no-op).
   */
  fun finestraNascosta(gettone: String, istanzaId: Long) {
    val daPubblicare = synchronized(lock) {
      if (visibiliPrima[gettone]?.istanzaId == istanzaId) visibiliPrima.remove(gettone)
      if (finestraAttiva?.gettone == gettone && finestraAttiva?.istanzaId == istanzaId) finestraAttiva = null
      val voce = voci[gettone] ?: return
      if (voce.chiusa || voce.istanzaVisibile != istanzaId) return
      voce.istanzaVisibile = null
      voce.timer?.cancel()
      voce.timer = null
      if (conferme()?.inAttesa(gettone) != null && notificheAttive()) {
        voce.notificata = true
        voce
      } else {
        null
      }
    }
    if (daPubblicare != null) pubblicaNotifica(daPubblicare)
  }

  /** Su rotazione (`isChangingConfigurations`), stacca il riferimento alla vecchia Activity mantenendo il blocco finestra. */
  fun staccaCallback(istanzaId: Long) {
    synchronized(lock) {
      if (finestraAttiva?.istanzaId == istanzaId) finestraAttiva?.chiudiSilenziosamente = {}
      visibiliPrima.values.forEach { if (it.istanzaId == istanzaId) it.chiudiSilenziosamente = {} }
    }
  }

  /** Su distruzione definitiva (`onDestroy` non da rotazione), libera eventuali riferimenti residui dell'istanza. */
  fun istanzaDistrutta(istanzaId: Long) {
    synchronized(lock) {
      if (finestraAttiva?.istanzaId == istanzaId) finestraAttiva = null
      visibiliPrima.entries.removeIf { it.value.istanzaId == istanzaId }
      voci.values.forEach { if (it.istanzaVisibile == istanzaId) it.istanzaVisibile = null }
    }
  }

  /** L'utente ha scartato la notifica: chiude con `false` solo se non c'e' una finestra aperta per quel [gettone]. */
  fun scartaNotifica(gettone: String) {
    val chiudi = synchronized(lock) {
      val voce = voci[gettone] ?: return
      if (voce.chiusa) return
      voce.notificata = false
      if (voce.visibile) return
      voce.timer?.cancel()
      voce.timer = null
      true
    }
    if (chiudi) conferme()?.rispondi(gettone, false)
  }

  private fun alTermineAttesa(gettone: String) {
    var daPubblicare: Voce? = null
    var chiudiSenzaAvvisi = false
    synchronized(lock) {
      val voce = voci[gettone] ?: return
      if (voce.chiusa || voce.visibile || voce.notificata) return
      voce.timer = null
      if (notificheAttive()) {
        voce.notificata = true
        daPubblicare = voce
      } else if (!haPercorsoDiretto(voce.domanda)) {
        voce.chiusa = true
        voci.remove(gettone)
        chiudiSenzaAvvisi = true
      }
    }
    daPubblicare?.let(::pubblicaNotifica)
    if (chiudiSenzaAvvisi) conferme()?.rispondi(gettone, false)
  }

  private fun haPercorsoDiretto(domanda: DomandaFoto): Boolean =
    percorsoDiretto && !domanda.sfondo && !NotificheFoto.eTastiera(domanda.app)

  @SuppressLint("MissingPermission")
  private fun pubblicaNotifica(voce: Voce) {
    synchronized(notificheLock) {
      if (voce.chiusa || voce.visibile || !notificheAttive()) return
      runCatching {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        NotificheFoto.assicuraCanale(manager)
        if (!notificheAttive()) return
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val apri = PendingIntent.getActivity(
          context,
          codiceRichiesta(voce.sequenza, SLOT_APRI),
          ConfermaFotoInternaActivity.intent(context, voce.domanda.gettone).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
          flags,
        )
        val scarto = PendingIntent.getBroadcast(
          context,
          codiceRichiesta(voce.sequenza, SLOT_SCARTO),
          AvvisiFotoScartoReceiver.intent(context, voce.domanda.gettone),
          flags,
        )
        // Versione pubblica a schermo bloccato: solo «Apri PampAI», nessun dettaglio ne' azione.
        val pubblica = NotificationCompat.Builder(context, NotificheFoto.CANALE_CONFERME)
          .setSmallIcon(R.drawable.ic_tile_aria)
          .setContentTitle(TITOLO_PUBBLICO)
          .build()
        // Notifica privata: nessun tasto di conferma/pagamento, nessuna anteprima ne' istruzione.
        val notifica = NotificationCompat.Builder(context, NotificheFoto.CANALE_CONFERME)
          .setSmallIcon(R.drawable.ic_tile_aria)
          .setContentTitle(TITOLO_PRIVATO)
          .setContentText(TESTO_PRIVATO)
          .setCategory(NotificationCompat.CATEGORY_MESSAGE)
          .setPriority(NotificationCompat.PRIORITY_HIGH)
          .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
          .setPublicVersion(pubblica)
          .setAutoCancel(true)
          .setOnlyAlertOnce(true)
          .setContentIntent(apri)
          .setDeleteIntent(scarto)
          .build()
        manager.notify(voce.tag, NOTIFICA_ID, notifica)
      }
    }
  }

  private fun cancellaNotifica(tag: String) {
    synchronized(notificheLock) {
      runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(tag, NOTIFICA_ID) }
    }
  }

  companion object {
    const val ATTESA_RIPIEGO_MILLIS = 400L
    const val TITOLO_PRIVATO = "Aria aspetta il tuo sì"
    const val TESTO_PRIVATO = "Tocca per rispondere in PampAI"
    const val TITOLO_PUBBLICO = "Apri PampAI"

    /** Lontano da `AssistConfirmActivity` (0x4D_0000) e dagli altri avvisi di PampAI. */
    const val NOTIFICA_ID = 0x4E_0001
    private const val SLOT_APRI = 0
    private const val SLOT_SCARTO = 1

    private fun codiceRichiesta(sequenza: Int, slot: Int): Int =
      ((sequenza and 0x1FFF_FFFF) * 2) + slot

    /** Helper riesposti per chi lavora su `:app` e per le impostazioni (tappa 5). */
    fun statoNotifiche(context: Context): NotificheFoto.Stato = NotificheFoto.stato(context)
    fun notificheAttive(context: Context): Boolean = NotificheFoto.attive(context)
    fun richiediOImpostazioni(activity: Activity, requestCode: Int, permessoNegatoDefinitivamente: Boolean = false): Boolean =
      NotificheFoto.richiediOImpostazioni(activity, requestCode, permessoNegatoDefinitivamente)
    fun apriImpostazioni(context: Context): Boolean = NotificheFoto.apriImpostazioni(context)
  }
}

/**
 * F12.pampai.27a · Ricevitore non esportato (`exported="false"`) per il `deleteIntent` della notifica di conferma foto:
 * legge solo il gettone casuale monouso e chiude con `false` soltanto se l'utente ha scartato l'unico avviso senza
 * finestra aperta. Un gettone errato o scaduto non disturba mai un'attesa legittima.
 */
class AvvisiFotoScartoReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val gettone = runCatching { intent?.getStringExtra(EXTRA_GETTONE) }.getOrNull()
    if (gettone.isNullOrEmpty()) return
    val source = context.applicationContext as? AssistHostSource ?: return
    val avvisi = source.photoAlerts()
    if (avvisi != null) {
      avvisi.scartaNotifica(gettone)
    } else {
      source.photoConfirmations()?.rispondi(gettone, false)
    }
  }

  companion object {
    const val EXTRA_GETTONE = "dev.pampa.pampai.extra.FOTO_CONFERMA_GETTONE"

    fun intent(context: Context, gettone: String): Intent =
      Intent(context, AvvisiFotoScartoReceiver::class.java)
        .setPackage(context.packageName)
        .putExtra(EXTRA_GETTONE, gettone)
  }
}
