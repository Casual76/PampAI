package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.pampa.pampai.core.assistant.durable.ProfileExclusion

/**
 * Etichette italiane condivise per i campi del profilo della ricerca e per i nomi delle app.
 * Usate nel passaggio `aria_profile -> AiMemoryBook`, nella scrittura dalla ricerca e nella UI del profilo.
 */
object ProfileFieldLabels {

  fun label(field: String): String = when (field) {
    "fluidify.history_records", "fluidify.history_aggregate" -> "Cronologia degli ascolti"
    "fluidify.history_track_counts" -> "Brani più ascoltati"
    "fluidify.history_artist_counts" -> "Artisti più ascoltati"
    "fluidify.history_coverage" -> "Copertura della cronologia"
    "fluidify.playlists", "fluidify.playlist_details", "fluidify.playlist_tracks" -> "Playlist"
    "cv.grades" -> "Voti"
    "cv.absences" -> "Assenze"
    "cv.agenda" -> "Agenda scolastica"
    "cv.lessons" -> "Lezioni"
    "cv.communications" -> "Comunicazioni"
    "cv.notes" -> "Note"
    "cv.materials" -> "Materiali"
    "cv.documents" -> "Documenti"
    "music.listening", "music.listening_minutes" -> "Ascolti"
    "music.artist", "music.favorite_artist", "music.top_artists" -> "Artisti ascoltati"
    "music.track", "music.top_tracks" -> "Brani ascoltati"
    "music.playlists" -> "Playlist"
    "school.grades", "school.average" -> "Risultati scolastici"
    "school.absences" -> "Assenze"
    "school.agenda" -> "Agenda scolastica"
    else -> AiMemoryBook.profileLabel(field).replaceFirstChar { it.uppercase() }.ifBlank { "Informazione del profilo" }
  }

  /** Nome leggibile di un'app dal pacchetto: prima PackageManager, poi nomi noti delle app Pampa. */
  fun appLabel(context: Context, packageName: String): String? {
    val installed = runCatching {
      val pm = context.packageManager
      pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString().takeIf { it.isNotBlank() && it != packageName }
    }.getOrNull()
    if (installed != null) return installed
    return knownAppLabel(packageName)
  }

  fun knownAppLabel(packageName: String): String? {
    val base = packageName.removeSuffix(".debug").removeSuffix(".dev")
    return when {
      base == "dev.pampa.mail" -> "Pampa Mail"
      base == "dev.pampa.mycloudgallery" -> "MyCloud Gallery"
      base == "dev.antigravity.classevivaexpressive" || base.contains("classeviva", ignoreCase = true) -> "ClasseViva"
      base.contains("fluidify", ignoreCase = true) || base.contains("square", ignoreCase = true) -> "Fluidify"
      base == "dev.pampa.notes" -> "Pampa Notes"
      else -> null
    }
  }

  /**
   * Vero se un'esclusione del profilo e' da chiarire (`unmapped == true` o priva di campo/grant/record)
   * come in `AiMemoryLegacyImport.readProfile`: finche' ne esiste almeno una, il passaggio del profilo aspetta.
   */
  fun isUnmappedForMigration(exclusion: ProfileExclusion): Boolean {
    if (exclusion.unmapped) return true
    val key = AiMemoryProposal.normalizeKey(exclusion.field)
    return key == null && exclusion.grantId == null && exclusion.recordKey == null
  }
}
