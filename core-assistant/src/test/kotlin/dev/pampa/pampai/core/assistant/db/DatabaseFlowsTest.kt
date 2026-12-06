package dev.pampa.pampai.core.assistant.db

import android.database.sqlite.SQLiteDatabaseCorruptException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il confine fra i flussi di Room e la UI (secondo giro della F12.pampai.1a, Sol N10): un errore del
 * database non fa cadere chi osserva, arriva il valore di riserva; la cancellazione passa sempre.
 * Robolectric per `android.util.Log`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseFlowsTest {

  @Test
  fun `errore del database - arriva la riserva`() = runBlocking {
    val values = flow {
      emit(listOf("una chat inventata"))
      throw SQLiteDatabaseCorruptException("database disk image is malformed (inventato)")
    }.survivingDatabaseErrors(emptyList(), "prova").toList()

    assertEquals(listOf(listOf("una chat inventata"), emptyList()), values)
  }

  @Test
  fun `la cancellazione passa`() = runBlocking {
    val error = runCatching {
      flow<Int> { throw CancellationException("fermato (inventato)") }.survivingDatabaseErrors(0, "prova").toList()
    }.exceptionOrNull()

    assertTrue("$error", error is CancellationException)
  }
}
