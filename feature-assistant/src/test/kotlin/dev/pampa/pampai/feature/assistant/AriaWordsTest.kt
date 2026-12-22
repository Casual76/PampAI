package dev.pampa.pampai.feature.assistant

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Aria parla al femminile, e un errore non mostra mai il nome tecnico della sua classe. Si legge il codice dell'app. */
class AriaWordsTest {

  private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle").exists() }

  /** Le righe di codice e di risorse dell'app, senza i commenti: file, numero e testo. */
  private val lines: List<Triple<String, Int, String>> =
    listOf("app", "core-assistant", "feature-assistant").flatMap { module ->
      File(root, "$module/src/main").walkTopDown().filter { it.extension == "kt" || it.extension == "xml" }.flatMap { file ->
        file.readLines().mapIndexed { i, line -> Triple(file.relativeTo(root).invariantSeparatorsPath, i + 1, line) }
          .filterNot { (_, _, line) -> line.trimStart().let { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") } }
      }
    }

  private fun found(pattern: Regex) = lines.filter { pattern.containsMatchIn(it.third) }.map { "${it.first}:${it.second}" }

  @Test fun ariaSpeaksInTheFeminine() {
    assertTrue("la prova legge davvero il codice: ${lines.size} righe", lines.size > 10_000)
    assertEquals(emptyList<String>(), found(Regex("sono riuscito", RegexOption.IGNORE_CASE)))
  }

  @Test fun errorsDoNotShowClassNames() {
    assertEquals(emptyList<String>(), found(Regex("_actionError.*simpleName")))
  }
}
