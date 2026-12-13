package dev.pampa.pampai.core.assistant.voice

/**
 * F12.pampai.6b2 (§ 10.1) · Il registro di «Leggi ad alta voce» per il collaudo, **senza contenuto**: `inizio risposta=<id>
 * frasi=<n> codice_saltato=<m>`, `fine`, `fermata motivo=<tasto|campo|domanda|uscita|altra>`. E' la misura principale di
 * «Leggi» sul Tab, dove il volume non si alza.
 *
 * Di serie non scrive niente: lo accendono solo le build di prova (`debug` e `prova`, `BuildConfig.TEST_VARIANT`), che
 * mettono [sink] sul logcat col tag [TAG] all'avvio (`PampaiApplication`). La release non lo accende mai.
 */
object AriaVoiceLog {
  const val TAG = "AriaVoce"

  /** Dove va una riga del registro; null = da nessuna parte. */
  @Volatile var sink: ((String) -> Unit)? = null

  fun log(line: String) {
    sink?.invoke(line)
  }
}
