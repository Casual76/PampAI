package dev.pampa.pampai.core.assistant.memory

import android.content.Context

/**
 * F12.pampai.3 (C11): l'**unica** lista degli strumenti che portano nel turno testo non scritto dall'utente (pagine,
 * notifiche, contatti, promemoria, calendario, schermo, posizione, app, musica, conversazioni passate). La usano sia
 * `ricorda` (che chiede conferma) sia il motore (che non fa partire il dopo-turno e non passa la risposta di prima
 * all'estrattore): niente due liste che divergono.
 */
object MemoryProvenance {
  val EXTERNAL_READERS: Set<String> = setOf(
    // Rete
    // Anche «valuta» può leggere dalla rete. Le tracce del turno riportano solo il nome dello strumento.
    "cerca_web", "leggi_pagina", "wikipedia", "definizione", "valuta",
    // Dati personali sul telefono
    "notifiche_recenti", "eventi_calendario", "contatto_cerca", "contatto_dettaglio", "promemoria_elenco", "posizione",
    "sveglia_prossima",
    // Schermo e app
    "schermo_leggi", "schermo_guarda", "traduci_schermo", "app_in_primo_piano", "app_installate", "app_collegate",
    "media_sistema",
    // App collegate (musica) e conversazioni passate
    "musica_adesso", "musica_recenti", "musica_cerca", "musica_playlist", "playlist_brani", "musica_dispositivi",
    "musica_coda", "conversazioni_cerca",
  )

  /** Vero se lo strumento [name] (con l'app [app] di mezzo, se c'e') porta dentro testo che l'utente non ha scritto. */
  fun readsExternal(name: String, app: String? = null): Boolean = app != null || name in EXTERNAL_READERS
}

/**
 * F12.pampai.3 (R11): tiene traccia su disco (in `SharedPreferences`, senza toccare lo schema Room v8) degli id dei
 * messaggi utente arrivati da «Condividi con Aria» senza conferma, per conversazione. Così «Rigenera» mantiene la
 * guardia anche dopo il riavvio del processo, e la cancellazione della chat pulisce le proprie voci.
 */
class SharedMessageProvenance(private val context: Context) {
  private fun prefs() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun markShared(conversationId: Long, questionId: Long): Boolean = synchronized(LOCK) {
    val p = prefs()
    val key = keyFor(conversationId)
    val next = (p.getStringSet(key, null).orEmpty() + questionId.toString()).toSet()
    p.edit().putStringSet(key, next).commit()
  }

  fun isShared(conversationId: Long, questionId: Long): Boolean = synchronized(LOCK) {
    prefs().getStringSet(keyFor(conversationId), null)?.contains(questionId.toString()) == true
  }

  fun clearConversation(conversationId: Long) {
    synchronized(LOCK) {
      prefs().edit().remove(keyFor(conversationId)).commit()
    }
  }

  fun clearAll() {
    synchronized(LOCK) {
      prefs().edit().clear().commit()
    }
  }

  companion object {
    const val PREFS_NAME = "pampai_memory_provenance"
    private val LOCK = Any()
    private fun keyFor(conversationId: Long): String = "share_$conversationId"
  }
}
