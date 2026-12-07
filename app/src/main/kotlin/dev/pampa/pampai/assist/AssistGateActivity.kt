package dev.pampa.pampai.assist

import android.app.Activity
import android.os.Bundle

/** F12.pampai.4a1 · L'Activity di passaggio dell'assistenza (scheletro). */
class AssistGateActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    TODO("F12.pampai.4a1")
  }

  companion object {
    const val EXTRA_ASSIST_CHAT = "dev.pampa.pampai.extra.ASSIST_CHAT"
    const val EXTRA_ASSIST_APP = "dev.pampa.pampai.extra.ASSIST_APP"
  }
}
