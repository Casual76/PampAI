package dev.pampa.pampai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.RecoveryNotice

/**
 * Gli avvisi sull'archivio, alla radice della UI, sopra tutte le pagine che usano Room (F12.pampai.1a,
 * secondo giro, Sol N10): prima stavano nella chat, e una pagina rovinata trovata altrove non si vedeva.
 * Due avvisi separati: il **problema di adesso** (una pagina rovinata, una copia di sicurezza non
 * riuscita) e la **storia** (dove sono le conversazioni di un archivio messo da parte). Chiuderli non
 * cambia niente sul disco: lo stato dell'archivio resta.
 */
@Composable
internal fun DataNotices(recovery: DatabaseRecovery, modifier: Modifier = Modifier) {
  val problem by recovery.notice.collectAsState()
  val history by recovery.history.collectAsState()
  if (problem == null && history == null) return
  Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    problem?.let { NoticeCard(it, urgent = true, onDismiss = recovery::dismiss) }
    history?.let { NoticeCard(it, urgent = false, onDismiss = recovery::dismissHistory) }
  }
}

@Composable
private fun NoticeCard(notice: RecoveryNotice, urgent: Boolean, onDismiss: () -> Unit) {
  val colors = if (urgent) {
    CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)
  } else {
    CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
  }
  Card(colors = colors, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
      Text(notice.title, style = MaterialTheme.typography.titleSmall)
      Spacer(Modifier.height(4.dp))
      Text(notice.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onDismiss) { Text("Ok") }
      }
    }
  }
}
