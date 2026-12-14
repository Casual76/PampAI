package dev.pampa.pampai.core.assistant.personality

/**
 * F12.pampai.20a · I testi fissi della personalita' di Aria, nelle risorse del modulo (`src/main/resources/aria/`):
 * - **la base** (`base.md`): chi e' Aria e i suoi punti fermi. Non cambia mai a runtime: cambia solo con una versione nuova
 *   di PampAI, e nessuno strumento la tocca;
 * - **la base corta** (`base-app.md`, al piu' 80 gettoni): la sola identita' che entra nelle risposte a «Chiedi ad Aria»
 *   delle altre app (protocollo 3, `AiAssistTask.KindAnswer`). Mai `soul.md` li' (PA-21);
 * - **`soul-default.md`**: il testo di partenza di `soul.md`, col carattere di DC-7 nelle tre sezioni.
 *
 * Testi letti una volta e tenuti in memoria; sempre con `\n` e senza spazi in fondo.
 */
object AriaPersonalityResources {
  private const val BASE = "/aria/base.md"
  private const val BASE_APP = "/aria/base-app.md"
  private const val SOUL_DEFAULT = "/aria/soul-default.md"

  private val base: String by lazy { read(BASE) }
  private val baseApp: String by lazy { read(BASE_APP) }
  private val soulDefault: String by lazy { read(SOUL_DEFAULT) }

  /** La base di Aria, in testa al prompt di sistema della chat e della sessione. */
  fun basePrompt(): String = base

  /** La base corta per le sole risposte a «Chiedi ad Aria» delle altre app. */
  fun externalAppBasePrompt(): String = baseApp

  /** Il testo di partenza di `soul.md`. */
  fun defaultSoul(): String = soulDefault

  private fun read(path: String): String {
    val stream = checkNotNull(AriaPersonalityResources::class.java.getResourceAsStream(path)) { "manca la risorsa $path" }
    return stream.use { it.readBytes().toString(Charsets.UTF_8) }.replace("\r\n", "\n").trim()
  }
}
