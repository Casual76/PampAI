package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.di.CopyRegistry
import dev.pampa.pampai.core.assistant.reminders.PendingReminders
import dev.pampa.pampai.core.assistant.reminders.ReminderReceiver
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il terzo giro della F12.pampai.1a (la verifica di Neon, D5, D6 e D8): quello che resta di un archivio
 * dopo «Ricomincia con un archivio nuovo» non vale per quello nuovo.
 *
 * - D5: l'avviso di un problema dell'archivio di prima non si vede su quello nuovo, anche se il processo
 *   muore fra il cambio d'archivio e la chiusura dell'avviso;
 * - D6: con uno stato che non si legge, gli archivi di prima restano nella storia;
 * - D8: il registro delle copie accetta solo righe che tornano; un rinvio di un promemoria dell'archivio di
 *   prima non suona su quello nuovo.
 *
 * Con le firme che c'erano gia': rosse sul codice di `4bf90a1`. Tutte le righe sono inventate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ArchiveNoticesTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val dir: File get() = context.getDatabasePath(PAMPAI_DB_NAME).parentFile!!

  @Before
  fun pulisci() {
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
    File(context.filesDir, "promemoria-in-sospeso.txt").delete()
  }

  /**
   * D5: una pagina rovinata vista su `pampai.db`, poi «Ricomincia»; il processo muore prima che l'avviso si
   * chiuda. Prima: al riavvio, sull'archivio nuovo e sano, la card rossa «ho trovato un problema nei dati»
   * tornava sempre. Ora l'avviso e' dell'archivio di prima, e su quello nuovo non si vede.
   */
  @Test
  fun `avviso dell'archivio di prima - non sul nuovo`() {
    DatabaseRecovery(context).report(RecoveryNotice(1_000L, "", "pagina rovinata (inventata)", RecoveryKind.CORRUPTION_SEEN))
    startFreshArchive(dir, "rovinato (inventato)", 2_000L)

    val restarted = DatabaseRecovery(context)

    assertNull("l'avviso dell'archivio messo da parte si vede su quello nuovo: ${restarted.notice.value}", restarted.notice.value)
    assertEquals(RecoveryKind.FRESH_START, restarted.history.value?.kind)
  }

  /**
   * D6: lo stato degli archivi non si legge, e la persona sceglie «Ricomincia». Prima il nuovo stato
   * nasceva senza gli archivi di prima, e la storia non diceva piu' dove fossero le conversazioni. Ora
   * l'elenco si ricostruisce dagli archivi presenti.
   */
  @Test
  fun `stato illeggibile - gli archivi di prima nella storia`() {
    File(dir, PAMPAI_DB_NAME).writeText("archivio inventato")
    File(dir, "pampai-2.db").writeText("altro archivio inventato")
    File(dir, ARCHIVE_STATE_FILE).writeText("una riga senza senso inventata\n")

    val state = startFreshArchive(dir, "stato illeggibile (inventato)", 3_000L)

    assertEquals("pampai-3.db", state.inUse)
    assertEquals(setOf(PAMPAI_DB_NAME, "pampai-2.db"), state.setAside.map { it.name }.toSet())
    assertEquals(state, readArchiveState(dir))
    assertNotNull("la storia non dice dove sono gli archivi di prima", DatabaseRecovery(context).history.value)
  }

  /** D8: righe del registro delle copie che non tornano: il registro vale «non so», non una riga a caso. */
  @Test
  fun `registro con righe strane - non si legge`() {
    val registry = CopyRegistry(dir, PAMPAI_DB_NAME)

    registry.file.writeText("$PAMPAI_DB_NAME.v6-backup|6|abc|forse|1000\n")
    assertNull("un quarto campo sconosciuto passa per «grezza»", registry.read())
    registry.file.writeText("../fuori.db|6|abc|controllata|1000\n")
    assertNull("un nome fuori dalla cartella passa per una copia", registry.read())
    registry.file.writeText("$PAMPAI_DB_NAME|6|abc|controllata|1000\n")
    assertNull("l'archivio passa per una sua copia", registry.read())
  }

  /** Quarto giro (rifinitura CopyRegistry): versione, famiglia e digest devono essere coerenti. */
  @Test
  fun `registro con metadati incoerenti - non si legge`() {
    val registry = CopyRegistry(dir, PAMPAI_DB_NAME)
    val hex = "a".repeat(64)

    registry.file.writeText("$PAMPAI_DB_NAME.v3-backup|5|$hex|controllata|1000|$hex\n")
    assertNull("v3-backup con versione 5 accettato", registry.read())

    registry.file.writeText("$PAMPAI_DB_NAME.vx-grezza-1000|6|$hex|grezza|1000|$hex\n")
    assertNull("vx-grezza con versione positiva accettato", registry.read())

    registry.file.writeText("$PAMPAI_DB_NAME.v6-backup|6|$hex|grezza|1000|$hex\n")
    assertNull("backup con tipo grezza accettato", registry.read())

    registry.file.writeText("$PAMPAI_DB_NAME.v6-grezza-1000|6|$hex|controllata|1000|$hex\n")
    assertNull("grezza con tipo controllata accettato", registry.read())

    registry.file.writeText("$PAMPAI_DB_NAME.v6-backup|6|abc|controllata|1000|$hex\n")
    assertNull("digest non esadecimale a 64 caratteri accettato", registry.read())

    registry.file.writeText("$PAMPAI_DB_NAME.v6-backup|6||controllata|1000|\n")
    assertNull("digest vuoto su copia controllata accettato", registry.read())

    registry.file.writeText("$PAMPAI_DB_NAME.v6-backup|6|$hex|controllata|1000|non-valido\n")
    assertNull("source non valido accettato", registry.read())

    registry.file.writeText("$PAMPAI_DB_NAME.v6-backup|6|$hex|controllata|1000|$hex\n$PAMPAI_DB_NAME.vx-grezza-1000|-1||grezza|1000|\n")
    assertEquals(2, registry.read()?.size)
  }

  /**
   * D8: un rinvio «Fra 10 min» in sospeso dell'archivio di prima, poi «Ricomincia». Prima il rinvio restava
   * e, con lo stesso numero, faceva suonare un promemoria nuovo dell'archivio nuovo. Ora vale solo per il
   * suo archivio.
   */
  @Test
  fun `rinvio dell'archivio di prima - non sul nuovo`() {
    PendingReminders(context).put(5, ReminderReceiver.ACTION_SNOOZED_FIRE, 9_000L)
    startFreshArchive(dir, "rovinato (inventato)", 2_000L)

    assertEquals("un rinvio dell'archivio di prima vale su quello nuovo", emptyList<PendingReminders.Entry>(), PendingReminders(context).all())
  }
}
