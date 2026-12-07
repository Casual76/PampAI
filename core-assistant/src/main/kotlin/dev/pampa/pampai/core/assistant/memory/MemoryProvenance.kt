package dev.pampa.pampai.core.assistant.memory

/**
 * F12.pampai.3 (C11): l'**unica** lista degli strumenti che portano nel turno testo non scritto dall'utente (pagine,
 * notifiche, contatti, promemoria, calendario, schermo, posizione, app, musica, conversazioni passate). La usano sia
 * `ricorda` (che chiede conferma) sia il motore (che non fa partire il dopo-turno e non passa la risposta di prima
 * all'estrattore): niente due liste che divergono.
 */
object MemoryProvenance {
  val EXTERNAL_READERS: Set<String> = setOf(
    // Rete
    "cerca_web", "leggi_pagina", "wikipedia", "definizione",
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
