package dev.pampa.pampai.assist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * La scheda della sessione mentre l'avvio dei dati non e' usabile: «un attimo…», o il perche' di un
 * avvio fallito con «Riprova». Un tocco fuori la chiude, come l'overlay vero.
 */
@Composable
internal fun SessionStartupCard(failure: String?, onClose: () -> Unit, onRetry: () -> Unit) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
      .navigationBarsPadding()
      .padding(16.dp),
    contentAlignment = Alignment.BottomCenter,
  ) {
    // Una Surface senza onClick ferma i tocchi: quelli sulla scheda non la chiudono.
    Surface(
      shape = RoundedCornerShape(28.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      tonalElevation = 6.dp,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(Modifier.padding(20.dp)) {
        if (failure == null) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text("Un attimo, preparo le conversazioni…", style = MaterialTheme.typography.bodyLarge)
          }
        } else {
          Text("Non riesco ad aprire le conversazioni", style = MaterialTheme.typography.titleMedium)
          Spacer(Modifier.height(8.dp))
          Text(failure, style = MaterialTheme.typography.bodyMedium)
          Spacer(Modifier.height(8.dp))
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onClose) { Text("Chiudi") }
            TextButton(onClick = onRetry) { Text("Riprova") }
          }
        }
      }
    }
  }
}
