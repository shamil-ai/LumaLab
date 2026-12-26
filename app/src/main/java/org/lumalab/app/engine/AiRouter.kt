package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class AiCapability {
    CHAT,
    VISION,
    IMAGE_GENERATE,
    IMAGE_EDIT,
    UPSCALE,
    BG_REMOVE
}

enum class AiBillingMode(val label: String) {
    FREE("Free"),
    PAID("Paid")
}

enum class AiActiveChip(val label: String, val requiredCapability: AiCapability) {
    DESIGN_AGENT("Design Agent", AiCapability.CHAT),
    GENERATE_IMAGE("Generate Image", AiCapability.IMAGE_GENERATE),
    EDIT_IMAGE("Edit Image", AiCapability.IMAGE_EDIT),
    UPSCALE_4K("4K Upscale", AiCapability.UPSCALE)
}

@Immutable
data class AiModelDescriptor(
    val provider: AiProvider,
    val modelId: String,
    val displayName: String,
    val billingMode: AiBillingMode,
    val capabilities: Set<AiCapability>,
    val estInputUsdPer1k: Double = 0.0,
    val estOutputUsdPer1k: Double = 0.0,
    val estImageUsd: Double = 0.0,
    val minRamGb: Double = 0.0
) {
    fun supportsChip(chip: AiActiveChip): Boolean = when (chip) {
        AiActiveChip.DESIGN_AGENT -> AiCapability.CHAT in capabilities
        AiActiveChip.GENERATE_IMAGE -> AiCapability.IMAGE_GENERATE in capabilities
        AiActiveChip.EDIT_IMAGE -> AiCapability.IMAGE_EDIT in capabilities
        AiActiveChip.UPSCALE_4K -> true // 4K Upscale always works on-device via Tiled4KUpscaler / Real-ESRGAN
    }
}

@Immutable
data class PaidCostEstimate(
    val provider: AiProvider,
    val modelId: String,
    val operationLabel: String,
    val estimatedTotalUsd: Double,
    val formattedSummary: String
)

@Immutable
data class AiExecutionTelemetry(
    val fulfilledBy: String,
    val modelUsed: String,
    val billingMode: AiBillingMode,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val estimatedCostUsd: Double = 0.0
) {
    fun formatBadge(): String = buildString {
        if (billingMode == AiBillingMode.FREE) {
            append("Free (").append(fulfilledBy).append(')')
        } else {
            append("Paid • ").append(fulfilledBy)
            if (estimatedCostUsd > 0.0) {
                append(String.format(Locale.US, " ($%.4f)", estimatedCostUsd))
            }
        }
        if (inputTokens > 0 || outputTokens > 0) {
            append(" • ").append(inputTokens).append('/').append(outputTokens).append(" tok")
        }
    }
}

/**
 * Unified AI capability router & strict billing guardrail controller.
 * - Single capability matrix across Chat, Vision, Image Generate, Image Edit, Upscale & BG Remove.
 * - Enforces Free | Paid isolation: Free mode NEVER falls back to a Paid endpoint.
 * - Estimates Paid image generation/edit costs for user confirmation before sending.
 */
object AiRouter {

    private const val PREFS = "lumalab_ai_router_prefs"
    private const val KEY_BILLING_MODE = "billing_mode"

    val modelRegistry: List<AiModelDescriptor> = listOf(
        // --- FREE MODE CLOUD CHAT / VISION ---
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-2.5-flash",
            displayName = "Gemini 2.5 Flash (Free Tier)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-2.0-flash",
            displayName = "Gemini 2.0 Flash (Free Tier)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.GROQ,
            modelId = "meta-llama/llama-4-scout-17b-16e-instruct",
            displayName = "Llama 4 Scout 17B (Groq Free)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.GROQ,
            modelId = "llama-3.3-70b-versatile",
            displayName = "Llama 3.3 70B (Groq Free)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENROUTER,
            modelId = "openrouter/free",
            displayName = "OpenRouter Free Router",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.MISTRAL,
            modelId = "mistral-small-latest",
            displayName = "Mistral Small (Free Tier)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.MISTRAL,
            modelId = "pixtral-12b-2409",
            displayName = "Pixtral 12B Vision (Free Tier)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.TOGETHER,
            modelId = "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            displayName = "Llama 3.3 70B Turbo (Free Credits)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.HUGGINGFACE,
            modelId = "Qwen/Qwen2.5-72B-Instruct",
            displayName = "Qwen 2.5 72B (HF Free)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        // --- FREE IMAGE GEN ---
        AiModelDescriptor(
            provider = AiProvider.POLLINATIONS,
            modelId = "flux",
            displayName = "Pollinations FLUX (Free)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.IMAGE_GENERATE)
        ),
        AiModelDescriptor(
            provider = AiProvider.HUGGINGFACE,
            modelId = "black-forest-labs/FLUX.1-schnell",
            displayName = "FLUX.1 Schnell (HF Free)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.IMAGE_GENERATE)
        ),
        // --- LOCAL MODELS (FREE OFFLINE) ---
        AiModelDescriptor(
            provider = AiProvider.LOCAL,
            modelId = "gemma-4-e2b-litert",
            displayName = "Gemma 4 E2B (LiteRT-LM Offline)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            minRamGb = 5.5
        ),
        AiModelDescriptor(
            provider = AiProvider.LOCAL,
            modelId = "gemma-4-e4b-litert",
            displayName = "Gemma 4 E4B (LiteRT-LM Offline)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            minRamGb = 11.0
        ),
        AiModelDescriptor(
            provider = AiProvider.LOCAL,
            modelId = "sd15-mobile-npu",
            displayName = "Stable Diffusion 1.5 (Experimental Offline)",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.IMAGE_GENERATE),
            minRamGb = 5.5
        ),
        // --- PAID MODE MODELS (EXPLICIT KEY & CONFIRMATION REQUIRED) ---
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro (Paid)",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.00125,
            estOutputUsdPer1k = 0.01
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-nano-banana-3",
            displayName = "Gemini Nano Banana 3 (Paid Gen/Edit)",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION, AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT),
            estImageUsd = 0.039
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-2.5-flash-image",
            displayName = "Gemini Flash Image (Nano Banana)",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT),
            estImageUsd = 0.039
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENAI,
            modelId = "gpt-4o-mini",
            displayName = "GPT-4o Mini (Paid)",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.00015,
            estOutputUsdPer1k = 0.0006
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENAI,
            modelId = "gpt-4o",
            displayName = "GPT-4o + DALL-E 3 (Paid)",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION, AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT),
            estInputUsdPer1k = 0.0025,
            estOutputUsdPer1k = 0.01,
            estImageUsd = 0.04
        ),
        AiModelDescriptor(
            provider = AiProvider.CLAUDE,
            modelId = "claude-sonnet-4-20250514",
            displayName = "Claude Sonnet 4 (Paid)",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.003,
            estOutputUsdPer1k = 0.015
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENROUTER,
            modelId = "anthropic/claude-3.5-sonnet",
            displayName = "Claude 3.5 Sonnet via OpenRouter (Paid)",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.003,
            estOutputUsdPer1k = 0.015
        ),
        AiModelDescriptor(
            provider = AiProvider.DEEPSEEK,
            modelId = "deepseek-chat",
            displayName = "DeepSeek Chat (Paid Low-Cost)",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT),
            estInputUsdPer1k = 0.00027,
            estOutputUsdPer1k = 0.0011
        ),
        AiModelDescriptor(
            provider = AiProvider.XAI,
            modelId = "grok-2-vision-1212",
            displayName = "xAI Grok 2 Vision (Paid)",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.002,
            estOutputUsdPer1k = 0.01
        )
    )

    fun loadBillingMode(context: Context): AiBillingMode {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_BILLING_MODE, AiBillingMode.FREE.name) ?: AiBillingMode.FREE.name
        return runCatching { AiBillingMode.valueOf(raw) }.getOrDefault(AiBillingMode.FREE)
    }

    fun saveBillingMode(context: Context, mode: AiBillingMode) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_BILLING_MODE, mode.name).apply()
    }

    fun modelsForModeAndChip(
        mode: AiBillingMode,
        chip: AiActiveChip,
        deviceProfile: AiDeviceProfile
    ): List<AiModelDescriptor> = modelRegistry.filter { desc ->
        val modeMatch = if (mode == AiBillingMode.FREE) {
            desc.billingMode == AiBillingMode.FREE
        } else {
            true // Paid mode allows Paid providers plus Free-tier/local fallbacks explicitly selected
        }
        val ramOk = desc.provider != AiProvider.LOCAL || deviceProfile.totalRamGb >= desc.minRamGb
        modeMatch && ramOk && desc.supportsChip(chip)
    }

    fun isProviderCapable(
        provider: AiProvider,
        mode: AiBillingMode,
        chip: AiActiveChip,
        deviceProfile: AiDeviceProfile
    ): Boolean {
        if (provider == AiProvider.AUTO) return true
        if (chip == AiActiveChip.UPSCALE_4K) return true
        return modelsForModeAndChip(mode, chip, deviceProfile).any { it.provider == provider }
    }

    /**
     * Strict Billing Guardrail: in FREE mode NEVER include paid-only providers (OpenAI, Claude, xAI, DeepSeek)
     * or paid Gemini Nano Banana calls; only allow Free / Local / Free-tier endpoints.
     */
    fun isProviderAllowedInMode(provider: AiProvider, modelId: String, mode: AiBillingMode): Boolean {
        if (mode == AiBillingMode.PAID) return true
        return when (provider) {
            AiProvider.OPENAI, AiProvider.CLAUDE, AiProvider.XAI, AiProvider.DEEPSEEK -> false
            AiProvider.GEMINI -> !modelId.contains("pro", ignoreCase = true) &&
                !modelId.contains("banana", ignoreCase = true) &&
                !modelId.contains("image", ignoreCase = true)
            else -> true
        }
    }

    fun estimatePaidImageCost(
        provider: AiProvider,
        modelId: String,
        variations: Int,
        isEdit: Boolean
    ): PaidCostEstimate {
        val perImage = when {
            provider == AiProvider.OPENAI -> if (modelId.contains("dall-e-3")) 0.04 else 0.02
            provider == AiProvider.GEMINI -> 0.039
            else -> 0.02
        }
        val n = variations.coerceIn(1, 4)
        val total = perImage * n
        val op = if (isEdit) "Edit Image" else "Generate $n Image${if (n > 1) "s" else ""}"
        return PaidCostEstimate(
            provider = provider,
            modelId = modelId,
            operationLabel = op,
            estimatedTotalUsd = total,
            formattedSummary = String.format(
                Locale.US,
                "%s via %s (%s) • Estimated cost: ~$%.3f",
                op,
                provider.displayName,
                modelId,
                total
            )
        )
    }

    fun buildFreeOrPaidChatChain(
        context: Context,
        mode: AiBillingMode,
        requireVision: Boolean,
        customChain: List<FallbackStep>
    ): List<FallbackStep> {
        val out = ArrayList<FallbackStep>()
        fun addIfValid(step: FallbackStep) {
            if (!isProviderAllowedInMode(step.provider, step.model, mode)) return
            if (requireVision && step.provider != AiProvider.LOCAL && step.provider != AiProvider.AUTO) {
                val hasVision = modelRegistry.any {
                    it.provider == step.provider && AiCapability.VISION in it.capabilities
                }
                if (!hasVision) return
            }
            if (out.none { it.provider == step.provider && it.model == step.model }) {
                out.add(step)
            }
        }

        // User's configured chain filtered strictly by active Free|Paid mode
        customChain.forEach { addIfValid(it) }

        // Default ordered chain for active mode
        val defaults = if (mode == AiBillingMode.FREE) {
            listOf(AiProvider.GEMINI, AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.MISTRAL, AiProvider.HUGGINGFACE, AiProvider.LOCAL)
        } else {
            listOf(AiProvider.GEMINI, AiProvider.OPENAI, AiProvider.CLAUDE, AiProvider.OPENROUTER, AiProvider.GROQ, AiProvider.DEEPSEEK)
        }

        for (prov in defaults) {
            val key = if (prov.needsKey) AiKeyStore.loadProviderKey(context, prov) else ""
            if (prov.needsKey && key.isBlank() && prov != AiProvider.OPENROUTER) continue
            val candidateModel = modelRegistry.firstOrNull {
                it.provider == prov &&
                    (mode == AiBillingMode.PAID || it.billingMode == AiBillingMode.FREE) &&
                    (!requireVision || AiCapability.VISION in it.capabilities)
            }?.modelId ?: continue
            addIfValid(
                FallbackStep(
                    label = prov.displayName,
                    provider = prov,
                    model = candidateModel,
                    apiKey = key,
                    baseUrl = prov.defaultBaseUrl
                )
            )
        }
        return out
    }
}
