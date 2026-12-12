package dev.pampa.pampai.feature.assistant.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.feature.assistant.R

// I loghi sono inclusi nell'app. Nessuna richiesta di rete con il nome del modello.
// Fonte @lobehub/icons-static-png 2.13.0 (MIT), assets/licenses/lobe-icons.txt.
internal enum class AriaBrand(@DrawableRes val image: Int) {
  OpenAI(R.drawable.aria_logo_openai), Claude(R.drawable.aria_logo_claude),
  Gemini(R.drawable.aria_logo_gemini), Gemma(R.drawable.aria_logo_gemma),
  Qwen(R.drawable.aria_logo_qwen), Meta(R.drawable.aria_logo_meta),
  DeepSeek(R.drawable.aria_logo_deepseek), Mistral(R.drawable.aria_logo_mistral),
  Grok(R.drawable.aria_logo_grok), Kimi(R.drawable.aria_logo_kimi),
  MiniMax(R.drawable.aria_logo_minimax), Zai(R.drawable.aria_logo_zai),
  Perplexity(R.drawable.aria_logo_perplexity), Nvidia(R.drawable.aria_logo_nvidia),
  Microsoft(R.drawable.aria_logo_microsoft), Cohere(R.drawable.aria_logo_cohere),
  Google(R.drawable.aria_logo_google), Groq(R.drawable.aria_logo_groq),
  OpenRouter(R.drawable.aria_logo_openrouter),
}

internal val ProviderId.brand: AriaBrand get() = when (this) {
  ProviderId.GROQ -> AriaBrand.Groq
  ProviderId.GEMINI -> AriaBrand.Google
  ProviderId.OPENROUTER -> AriaBrand.OpenRouter
}

// Il fornitore della connessione e la famiglia del modello sono due cose diverse.
// Usiamo l'id del catalogo, mai la traduzione, la chiave o un nome scelto dall'utente.
internal fun modelBrand(model: String): AriaBrand? {
  val id = model.trim().lowercase().substringBefore(':').removePrefix("models/")
  val owner = id.substringBefore('/', "")
  val name = id.substringAfterLast('/')
  fun family(prefix: String) = name.startsWith(prefix) && (name.length == prefix.length ||
    name[prefix.length] in "-_." || name[prefix.length].isDigit())
  return when {
    family("claude") || owner == "anthropic" -> AriaBrand.Claude
    family("gemini") -> AriaBrand.Gemini
    family("gemma") -> AriaBrand.Gemma
    family("qwen") || family("qwq") || owner == "qwen" -> AriaBrand.Qwen
    family("gpt") || family("chatgpt") || family("o1") || family("o3") || family("o4") ||
      family("whisper") || owner == "openai" -> AriaBrand.OpenAI
    family("llama") || family("meta-llama") || owner == "meta-llama" -> AriaBrand.Meta
    family("deepseek") || owner == "deepseek" -> AriaBrand.DeepSeek
    family("mistral") || family("mixtral") || family("codestral") || owner == "mistralai" -> AriaBrand.Mistral
    family("grok") || owner == "x-ai" -> AriaBrand.Grok
    family("kimi") || owner == "moonshotai" -> AriaBrand.Kimi
    family("minimax") || owner == "minimax" -> AriaBrand.MiniMax
    family("glm") || owner == "z-ai" -> AriaBrand.Zai
    family("sonar") || owner == "perplexity" -> AriaBrand.Perplexity
    family("nemotron") || owner == "nvidia" -> AriaBrand.Nvidia
    family("phi") || owner == "microsoft" -> AriaBrand.Microsoft
    family("command") || owner == "cohere" -> AriaBrand.Cohere
    owner == "google" -> AriaBrand.Google
    owner == "openrouter" -> AriaBrand.OpenRouter
    owner == "groq" -> AriaBrand.Groq
    else -> null
  }
}

/** Il testo vicino dà sempre il nome. Queste immagini non aggiungono fermate a TalkBack. */
@Composable
internal fun BrandMark(brand: AriaBrand, size: Dp = 34.dp) {
  val ink = when (brand) {
    AriaBrand.Groq -> ColorFilter.tint(Color(0xFFE44823))
    else -> null
  }
  val surface = if (brand == AriaBrand.OpenRouter) Color(0xFF202629) else Color.White
  Box(Modifier.size(size).testTag("aria-brand-" + brand.name)
    .background(surface, ContinuousCornerShape(size * 0.32f)), contentAlignment = Alignment.Center) {
    Image(painterResource(brand.image), null, Modifier.size(size * .74f), colorFilter = ink)
  }
}

@Composable
internal fun ModelMark(id: ExactModel?, size: Dp = 34.dp) {
  val brand = id?.let { modelBrand(it.model) }
  if (brand != null) BrandMark(brand, size) else OptionMark(AriaGlyph.Models, size)
}
