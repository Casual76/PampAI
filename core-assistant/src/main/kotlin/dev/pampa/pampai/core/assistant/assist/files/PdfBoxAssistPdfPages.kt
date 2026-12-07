package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPdfPages
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** F12.pampai.4b · Scheletro del taglio delle pagine con PdfBox. */
@Singleton
class PdfBoxAssistPdfPages @Inject constructor(@ApplicationContext private val context: Context) : AiAssistPdfPages {
  override fun count(file: File): Int = TODO("F12.pampai.4b")
  override fun keep(file: File, from: Int, to: Int, out: File): Unit = TODO("F12.pampai.4b")
}
