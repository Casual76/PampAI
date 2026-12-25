package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost

/**
 * Le app che possono chiedere ad Aria **e che ci sono**: quelle dell'elenco dell'engine installate, più quelle con una scelta
 * già fatta, anche se non ci sono più. L'elenco da solo nomina anche app mai installate, e qualcuna non ancora uscita.
 */
internal fun AiAssistHost.presentApps(context: Context): Set<String> =
  policy.apps.keys.filterTo(linkedSetOf()) { pkg -> runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.isSuccess } +
    consents.known()
