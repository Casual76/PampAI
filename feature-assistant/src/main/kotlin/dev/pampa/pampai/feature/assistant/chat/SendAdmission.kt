package dev.pampa.pampai.feature.assistant.chat

import dev.pampa.pampai.core.assistant.runtime.AssistantRequest

/** The production send admission boundary: only the shared preflight decides image eligibility.
 * The identical request is retained through admission, queueing and dispatch. */
internal class SendAdmission(private val preflight: suspend (AssistantRequest) -> Unit) {
  suspend fun admit(request: AssistantRequest, stillOwned: () -> Boolean): Boolean {
    preflight(request)
    return stillOwned()
  }

  suspend fun dispatch(request: AssistantRequest, stillOwned: () -> Boolean, submit: () -> Boolean): Boolean =
    admit(request, stillOwned) && submit()
}
