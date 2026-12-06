package dev.pampa.pampai.core.assistant.db

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

/**
 * Il confine fra un flusso di Room e la UI (F12.pampai.1a, secondo giro, Sol N10): se il database
 * smette di rispondere mentre una pagina lo osserva (una pagina rovinata trovata da una query, un disco
 * che si riempie), l'errore **non** fa cadere il processo e non lascia la pagina ferma. Si scrive nel
 * registro, la pagina riceve [fallback] (di solito «niente»), e l'avviso del problema lo mostra la
 * radice della UI (`DatabaseRecovery.notice`). La cancellazione passa sempre.
 */
fun <T> Flow<T>.survivingDatabaseErrors(fallback: T, where: String): Flow<T> = catch { error ->
  if (error is CancellationException) throw error
  Log.w("PampaiDatabase", "$where: il database non risponde, la pagina mostra il vuoto", error)
  emit(fallback)
}
