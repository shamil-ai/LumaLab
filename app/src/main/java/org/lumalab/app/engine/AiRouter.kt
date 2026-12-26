package org.lumalab.app.engine

import android.content.Context
import androidx.compose.runtime.Immutable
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
    val groupHeader: String,
    val capabilityBadge: String,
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
        AiActiveChip.UPSCALE_4K -> true
    }

    val isImageOnly: Boolean
        get() = AiCapability.CHAT !in capabilities &&
            (AiCapability.IMAGE_GENERATE in capabilities || AiCapability.IMAGE_EDIT in capabilities)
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
        val effModel = modelUsed.ifBlank { fulfilledBy }
        val tierTag = when {
            fulfilledBy.contains("Local", true) -> "Local"
            billingMode == AiBillingMode.PAID -> "Paid"
            else -> "Free"
        }
        append("Executed by: ").append(effModel)
        if (fulfilledBy.isNotBlank() && !effModel.equals(fulfilledBy, true)) {
            append(" (").append(fulfilledBy).append(" • ").append(tierTag).append(')')
        } else {
            append(" (").append(tierTag).append(')')
        }
        if (billingMode == AiBillingMode.PAID && estimatedCostUsd > 0.0) {
            append(String.format(Locale.US, " • $%.4f", estimatedCostUsd))
        }
        if (inputTokens > 0 || outputTokens > 0) {
            append(" • ").append(inputTokens).append('/').append(outputTokens).append(" tok")
        }
    }
}

/**
 * Unified AI capability router & strict Free vs Paid API billing tier controller.
 * - ZERO in-app subscriptions and ZERO locked features: Free vs Paid strictly selects API Key billing tier.
 * - Exposes every individual model cleanly grouped under its provider header.
 */
object AiRouter {

    private const val PREFS = "lumalab_ai_router_prefs"
    private const val KEY_BILLING_MODE = "billing_mode"

    private const val GRP_AUTO = "Auto"
    private const val GRP_LOCAL = "Local Offline (RAM-Aware)"
    private const val GRP_GEMINI_FREE = "Google Gemini (Free API Key)"
    private const val GRP_GROQ_FREE = "Groq (Free API Key)"
    private const val GRP_OPENROUTER_FREE = "OpenRouter (Free API Key — :free)"
    private const val GRP_OTHER_FREE = "Mistral / Hugging Face / Pollinations (Free)"

    private const val GRP_GEMINI_PAID = "Google Gemini (Paid API Key)"
    private const val GRP_OPENAI_PAID = "OpenAI (Paid API Key)"
    private const val GRP_CLAUDE_PAID = "Anthropic Claude (Paid API Key)"
    private const val GRP_XAI_PAID = "xAI Grok (Paid API Key)"
    private const val GRP_DEEPSEEK_PAID = "DeepSeek (Paid API Key)"
    private const val GRP_OTHER_PAID = "OpenRouter / Together / Custom (Paid)"

    val modelRegistry: List<AiModelDescriptor> = listOf(
        // ============================================================
        // FREE TAB CATALOG (Local Offline + Free-Tier / Zero-Key Cloud)
        // ============================================================
        AiModelDescriptor(
            provider = AiProvider.AUTO,
            modelId = "auto-chain",
            displayName = "⚡ Auto Chain (Best Available Free)",
            groupHeader = GRP_AUTO,
            capabilityBadge = "Auto",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION, AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT, AiCapability.UPSCALE)
        ),
        // --- Local Offline (RAM-Aware) ---
        AiModelDescriptor(
            provider = AiProvider.LOCAL,
            modelId = "gemma-4-e2b-litert",
            displayName = "Gemma 4 E2B (LiteRT-LM Offline)",
            groupHeader = GRP_LOCAL,
            capabilityBadge = "Offline",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            minRamGb = 5.5
        ),
        AiModelDescriptor(
            provider = AiProvider.LOCAL,
            modelId = "gemma-4-e4b-litert",
            displayName = "Gemma 4 E4B (LiteRT-LM Offline — 10GB+ RAM)",
            groupHeader = GRP_LOCAL,
            capabilityBadge = "Offline",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            minRamGb = 9.2
        ),
        AiModelDescriptor(
            provider = AiProvider.LOCAL,
            modelId = "sd15-mobile-npu",
            displayName = "SD 1.5 Local (Image)",
            groupHeader = GRP_LOCAL,
            capabilityBadge = "Image",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.IMAGE_GENERATE),
            minRamGb = 5.5
        ),
        // --- Google Gemini (Free API Key) ---
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro (Free Tier)",
            groupHeader = GRP_GEMINI_FREE,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-2.5-flash",
            displayName = "Gemini 2.5 Flash",
            groupHeader = GRP_GEMINI_FREE,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-2.5-flash-lite",
            displayName = "Gemini 2.5 Flash-Lite",
            groupHeader = GRP_GEMINI_FREE,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-2.0-flash",
            displayName = "Gemini 2.0 Flash",
            groupHeader = GRP_GEMINI_FREE,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        // --- Groq (Free API Key) ---
        AiModelDescriptor(
            provider = AiProvider.GROQ,
            modelId = "llama-3.3-70b-versatile",
            displayName = "Llama 3.3 70B Versatile",
            groupHeader = GRP_GROQ_FREE,
            capabilityBadge = "Chat",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.GROQ,
            modelId = "meta-llama/llama-4-scout-17b-16e-instruct",
            displayName = "Llama 4 Scout 17B",
            groupHeader = GRP_GROQ_FREE,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.GROQ,
            modelId = "deepseek-r1-distill-llama-70b",
            displayName = "DeepSeek R1 Distill Llama 70B",
            groupHeader = GRP_GROQ_FREE,
            capabilityBadge = "Reason",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.GROQ,
            modelId = "qwen-qwq-32b",
            displayName = "Qwen QwQ 32B",
            groupHeader = GRP_GROQ_FREE,
            capabilityBadge = "Reason",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.GROQ,
            modelId = "openai/gpt-oss-120b",
            displayName = "GPT-OSS 120B",
            groupHeader = GRP_GROQ_FREE,
            capabilityBadge = "Chat",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        // --- OpenRouter (Free API Key — :free) ---
        AiModelDescriptor(
            provider = AiProvider.OPENROUTER,
            modelId = "openrouter/free",
            displayName = "OpenRouter Auto (:free)",
            groupHeader = GRP_OPENROUTER_FREE,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENROUTER,
            modelId = "google/gemma-4-26b-a4b-it:free",
            displayName = "Gemma 4 26B A4B (:free)",
            groupHeader = GRP_OPENROUTER_FREE,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENROUTER,
            modelId = "deepseek/deepseek-r1:free",
            displayName = "DeepSeek R1 (:free)",
            groupHeader = GRP_OPENROUTER_FREE,
            capabilityBadge = "Reason",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENROUTER,
            modelId = "meta-llama/llama-3.3-70b-instruct:free",
            displayName = "Llama 3.3 70B (:free)",
            groupHeader = GRP_OPENROUTER_FREE,
            capabilityBadge = "Chat",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENROUTER,
            modelId = "qwen/qwen2.5-vl-72b-instruct:free",
            displayName = "Qwen 2.5 VL 72B (:free)",
            groupHeader = GRP_OPENROUTER_FREE,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        // --- Mistral / Hugging Face / Pollinations (Free) ---
        AiModelDescriptor(
            provider = AiProvider.MISTRAL,
            modelId = "mistral-small-latest",
            displayName = "Mistral Small (Free)",
            groupHeader = GRP_OTHER_FREE,
            capabilityBadge = "Chat",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.MISTRAL,
            modelId = "pixtral-12b-2409",
            displayName = "Pixtral 12B Vision (Free)",
            groupHeader = GRP_OTHER_FREE,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION)
        ),
        AiModelDescriptor(
            provider = AiProvider.HUGGINGFACE,
            modelId = "deepseek-ai/DeepSeek-V3-0324",
            displayName = "DeepSeek-V3 (HF Free)",
            groupHeader = GRP_OTHER_FREE,
            capabilityBadge = "Chat",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.HUGGINGFACE,
            modelId = "Qwen/Qwen2.5-72B-Instruct",
            displayName = "Qwen 2.5 72B (HF Free)",
            groupHeader = GRP_OTHER_FREE,
            capabilityBadge = "Chat",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.CHAT)
        ),
        AiModelDescriptor(
            provider = AiProvider.HUGGINGFACE,
            modelId = "black-forest-labs/FLUX.1-schnell",
            displayName = "FLUX.1-schnell (HF Free Image)",
            groupHeader = GRP_OTHER_FREE,
            capabilityBadge = "Image",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT)
        ),
        AiModelDescriptor(
            provider = AiProvider.HUGGINGFACE,
            modelId = "black-forest-labs/FLUX.1-dev",
            displayName = "FLUX.1-dev (HF Free Image)",
            groupHeader = GRP_OTHER_FREE,
            capabilityBadge = "Image",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT)
        ),
        AiModelDescriptor(
            provider = AiProvider.POLLINATIONS,
            modelId = "flux",
            displayName = "Pollinations FLUX (Zero-Key Image)",
            groupHeader = GRP_OTHER_FREE,
            capabilityBadge = "Zero-Key",
            billingMode = AiBillingMode.FREE,
            capabilities = setOf(AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT)
        ),

        // ============================================================
        // PAID TAB CATALOG (Billed Provider API Keys Only)
        // ============================================================
        // --- Google Gemini (Paid API Key) ---
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro",
            groupHeader = GRP_GEMINI_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.00125,
            estOutputUsdPer1k = 0.01
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-4-carbon",
            displayName = "Gemini 4 Carbon",
            groupHeader = GRP_GEMINI_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.00125,
            estOutputUsdPer1k = 0.01
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-4-neon",
            displayName = "Gemini 4 Neon",
            groupHeader = GRP_GEMINI_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.0005,
            estOutputUsdPer1k = 0.003
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-helium",
            displayName = "Gemini Helium",
            groupHeader = GRP_GEMINI_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.001,
            estOutputUsdPer1k = 0.005
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-nano-banana-3",
            displayName = "Nano Banana 3 (1K/2K/4K + Alpha)",
            groupHeader = GRP_GEMINI_PAID,
            capabilityBadge = "Gen/Edit",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT),
            estImageUsd = 0.045
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-nano-banana-2.1",
            displayName = "Nano Banana 2.1",
            groupHeader = GRP_GEMINI_PAID,
            capabilityBadge = "Gen/Edit",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT),
            estImageUsd = 0.039
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "gemini-2.5-flash-image",
            displayName = "Gemini 2.5 Flash Image",
            groupHeader = GRP_GEMINI_PAID,
            capabilityBadge = "Gen/Edit",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT),
            estImageUsd = 0.039
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "imagen-4.0-fast-generate-001",
            displayName = "Imagen 4 Fast",
            groupHeader = GRP_GEMINI_PAID,
            capabilityBadge = "Image",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.IMAGE_GENERATE),
            estImageUsd = 0.02
        ),
        AiModelDescriptor(
            provider = AiProvider.GEMINI,
            modelId = "imagen-4.0-ultra-generate-001",
            displayName = "Imagen 4 Ultra",
            groupHeader = GRP_GEMINI_PAID,
            capabilityBadge = "Image",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.IMAGE_GENERATE),
            estImageUsd = 0.06
        ),
        // --- OpenAI (Paid API Key) ---
        AiModelDescriptor(
            provider = AiProvider.OPENAI,
            modelId = "gpt-5",
            displayName = "GPT-5",
            groupHeader = GRP_OPENAI_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.005,
            estOutputUsdPer1k = 0.015
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENAI,
            modelId = "gpt-4.1",
            displayName = "GPT-4.1",
            groupHeader = GRP_OPENAI_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.002,
            estOutputUsdPer1k = 0.008
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENAI,
            modelId = "gpt-4o",
            displayName = "GPT-4o",
            groupHeader = GRP_OPENAI_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.0025,
            estOutputUsdPer1k = 0.01
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENAI,
            modelId = "o4-mini",
            displayName = "o4-mini",
            groupHeader = GRP_OPENAI_PAID,
            capabilityBadge = "Reason",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.0011,
            estOutputUsdPer1k = 0.0044
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENAI,
            modelId = "gpt-image-1",
            displayName = "GPT Image 1 (Gen & Edit)",
            groupHeader = GRP_OPENAI_PAID,
            capabilityBadge = "Gen/Edit",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.IMAGE_GENERATE, AiCapability.IMAGE_EDIT),
            estImageUsd = 0.04
        ),
        // --- Anthropic Claude (Paid API Key) ---
        AiModelDescriptor(
            provider = AiProvider.CLAUDE,
            modelId = "claude-opus-4-5",
            displayName = "Claude Opus 4.5",
            groupHeader = GRP_CLAUDE_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.015,
            estOutputUsdPer1k = 0.075
        ),
        AiModelDescriptor(
            provider = AiProvider.CLAUDE,
            modelId = "claude-sonnet-4-5",
            displayName = "Claude Sonnet 4.5",
            groupHeader = GRP_CLAUDE_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.003,
            estOutputUsdPer1k = 0.015
        ),
        AiModelDescriptor(
            provider = AiProvider.CLAUDE,
            modelId = "claude-haiku-4-5",
            displayName = "Claude Haiku 4.5",
            groupHeader = GRP_CLAUDE_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.0008,
            estOutputUsdPer1k = 0.004
        ),
        // --- xAI Grok (Paid API Key) ---
        AiModelDescriptor(
            provider = AiProvider.XAI,
            modelId = "grok-3",
            displayName = "Grok 3",
            groupHeader = GRP_XAI_PAID,
            capabilityBadge = "Chat",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT),
            estInputUsdPer1k = 0.003,
            estOutputUsdPer1k = 0.015
        ),
        AiModelDescriptor(
            provider = AiProvider.XAI,
            modelId = "grok-3-mini",
            displayName = "Grok 3 Mini",
            groupHeader = GRP_XAI_PAID,
            capabilityBadge = "Reason",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT),
            estInputUsdPer1k = 0.0003,
            estOutputUsdPer1k = 0.0005
        ),
        AiModelDescriptor(
            provider = AiProvider.XAI,
            modelId = "grok-2-vision-1212",
            displayName = "Grok 2 Vision",
            groupHeader = GRP_XAI_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.002,
            estOutputUsdPer1k = 0.01
        ),
        // --- DeepSeek (Paid API Key) ---
        AiModelDescriptor(
            provider = AiProvider.DEEPSEEK,
            modelId = "deepseek-chat",
            displayName = "DeepSeek V3 (Chat)",
            groupHeader = GRP_DEEPSEEK_PAID,
            capabilityBadge = "Chat",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT),
            estInputUsdPer1k = 0.00027,
            estOutputUsdPer1k = 0.0011
        ),
        AiModelDescriptor(
            provider = AiProvider.DEEPSEEK,
            modelId = "deepseek-reasoner",
            displayName = "DeepSeek R1 (Reasoner)",
            groupHeader = GRP_DEEPSEEK_PAID,
            capabilityBadge = "Reason",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT),
            estInputUsdPer1k = 0.00055,
            estOutputUsdPer1k = 0.00219
        ),
        // --- OpenRouter / Together / Custom (Paid) ---
        AiModelDescriptor(
            provider = AiProvider.OPENROUTER,
            modelId = "anthropic/claude-sonnet-4.5",
            displayName = "Claude Sonnet 4.5 (OpenRouter)",
            groupHeader = GRP_OTHER_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.003,
            estOutputUsdPer1k = 0.015
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENROUTER,
            modelId = "openai/gpt-4o",
            displayName = "GPT-4o (OpenRouter)",
            groupHeader = GRP_OTHER_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.0025,
            estOutputUsdPer1k = 0.01
        ),
        AiModelDescriptor(
            provider = AiProvider.OPENROUTER,
            modelId = "google/gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro (OpenRouter)",
            groupHeader = GRP_OTHER_PAID,
            capabilityBadge = "Vision",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION),
            estInputUsdPer1k = 0.00125,
            estOutputUsdPer1k = 0.01
        ),
        AiModelDescriptor(
            provider = AiProvider.TOGETHER,
            modelId = "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            displayName = "Llama 3.3 70B Turbo (Together)",
            groupHeader = GRP_OTHER_PAID,
            capabilityBadge = "Chat",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT),
            estInputUsdPer1k = 0.00088,
            estOutputUsdPer1k = 0.00088
        ),
        AiModelDescriptor(
            provider = AiProvider.CUSTOM,
            modelId = "custom-model",
            displayName = "Custom Model ID (OpenAI-Compatible)",
            groupHeader = GRP_OTHER_PAID,
            capabilityBadge = "Custom",
            billingMode = AiBillingMode.PAID,
            capabilities = setOf(AiCapability.CHAT, AiCapability.VISION, AiCapability.IMAGE_GENERATE)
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

    fun groupedModelsForMode(
        mode: AiBillingMode,
        deviceProfile: AiDeviceProfile
    ): List<Pair<String, List<AiModelDescriptor>>> {
        val filtered = modelRegistry.filter { desc ->
            desc.billingMode == mode &&
                (desc.provider != AiProvider.LOCAL || deviceProfile.totalRamGb >= desc.minRamGb)
        }
        val grouped = LinkedHashMap<String, MutableList<AiModelDescriptor>>()
        for (d in filtered) {
            grouped.getOrPut(d.groupHeader) { ArrayList() }.add(d)
        }
        return grouped.entries.map { it.key to it.value }
    }

    fun modelsForModeAndChip(
        mode: AiBillingMode,
        chip: AiActiveChip,
        deviceProfile: AiDeviceProfile
    ): List<AiModelDescriptor> = modelRegistry.filter { desc ->
        val modeMatch = desc.billingMode == mode
        val ramOk = desc.provider != AiProvider.LOCAL || deviceProfile.totalRamGb >= desc.minRamGb
        modeMatch && ramOk && desc.supportsChip(chip)
    }

    fun chatModelsForMode(mode: AiBillingMode, deviceProfile: AiDeviceProfile): List<AiModelDescriptor> =
        modelsForModeAndChip(mode, AiActiveChip.DESIGN_AGENT, deviceProfile)

    fun imageModelsForMode(mode: AiBillingMode, deviceProfile: AiDeviceProfile): List<AiModelDescriptor> =
        modelRegistry.filter { desc ->
            desc.billingMode == mode &&
                (desc.provider != AiProvider.LOCAL || deviceProfile.totalRamGb >= desc.minRamGb) &&
                (AiCapability.IMAGE_GENERATE in desc.capabilities || AiCapability.IMAGE_EDIT in desc.capabilities)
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
     * Strict API Key Billing Guardrail:
     * In FREE mode, blocks paid-only providers (OpenAI, Claude, xAI, DeepSeek, Custom)
     * and paid-only models (Gemini Carbon/Neon/Helium/Nano Banana/Imagen, non-free OpenRouter).
     * Allows Gemini 2.5 Pro (Free Tier) and all Free-tier / Local models.
     */
    fun isProviderAllowedInMode(provider: AiProvider, modelId: String, mode: AiBillingMode): Boolean {
        if (mode == AiBillingMode.PAID) return true
        val low = modelId.lowercase(Locale.US)
        return when (provider) {
            AiProvider.OPENAI, AiProvider.CLAUDE, AiProvider.XAI, AiProvider.DEEPSEEK, AiProvider.CUSTOM -> false
            AiProvider.GEMINI -> !low.contains("banana") &&
                !low.contains("image") &&
                !low.contains("imagen") &&
                !low.contains("carbon") &&
                !low.contains("neon") &&
                !low.contains("helium")
            AiProvider.OPENROUTER -> low.isBlank() || low == "openrouter/free" || low.endsWith(":free")
            else -> true
        }
    }

    fun estimatePaidImageCost(
        provider: AiProvider,
        modelId: String,
        variations: Int,
        isEdit: Boolean
    ): PaidCostEstimate {
        val low = modelId.lowercase(Locale.US)
        val perImage = when {
            provider == AiProvider.OPENAI -> if (low.contains("gpt-image-1") || low.contains("dall-e-3")) 0.04 else 0.02
            provider == AiProvider.GEMINI && low.contains("ultra") -> 0.06
            provider == AiProvider.GEMINI && low.contains("banana-3") -> 0.045
            provider == AiProvider.GEMINI && low.contains("imagen") -> 0.02
            provider == AiProvider.GEMINI -> 0.039
            provider == AiProvider.POLLINATIONS -> 0.01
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
                    it.provider == step.provider &&
                        it.billingMode == mode &&
                        AiCapability.VISION in it.capabilities
                }
                if (!hasVision) return
            }
            if (out.none { it.provider == step.provider && it.model == step.model }) {
                out.add(step)
            }
        }

        customChain.forEach { addIfValid(it) }

        if (mode == AiBillingMode.FREE) {
            val freeCandidates = listOf(
                AiProvider.GEMINI to "gemini-2.5-flash",
                AiProvider.GEMINI to "gemini-2.5-pro",
                AiProvider.OPENROUTER to "openrouter/free",
                AiProvider.OPENROUTER to "google/gemma-4-26b-a4b-it:free",
                AiProvider.OPENROUTER to "qwen/qwen2.5-vl-72b-instruct:free",
                AiProvider.GROQ to "meta-llama/llama-4-scout-17b-16e-instruct",
                AiProvider.MISTRAL to "pixtral-12b-2409",
                AiProvider.HUGGINGFACE to "Qwen/Qwen2.5-72B-Instruct"
            )
            for ((prov, mdl) in freeCandidates) {
                val key = AiKeyStore.loadProviderKey(context, prov, AiBillingMode.FREE)
                if (prov.needsKey && key.isBlank()) continue
                addIfValid(
                    FallbackStep(
                        label = prov.displayName,
                        provider = prov,
                        model = mdl,
                        apiKey = key,
                        baseUrl = prov.defaultBaseUrl
                    )
                )
            }
            AiModelDownloader.downloadedFileFor(context, "gemma-4-e2b-litert")?.let {
                addIfValid(FallbackStep(label = "Local Gemma 4 E2B", provider = AiProvider.LOCAL, model = "gemma-4-e2b-litert"))
            }
        } else {
            val paidOrder = listOf(
                AiProvider.GEMINI, AiProvider.OPENAI, AiProvider.CLAUDE,
                AiProvider.OPENROUTER, AiProvider.DEEPSEEK, AiProvider.XAI, AiProvider.TOGETHER
            )
            for (prov in paidOrder) {
                val key = AiKeyStore.loadProviderKey(context, prov, AiBillingMode.PAID)
                if (prov.needsKey && key.isBlank()) continue
                val candidateModel = modelRegistry.firstOrNull {
                    it.provider == prov &&
                        it.billingMode == AiBillingMode.PAID &&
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
        }
        return out
    }
}
