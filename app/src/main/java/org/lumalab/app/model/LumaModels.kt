package org.lumalab.app.model

import androidx.compose.runtime.Immutable
import java.util.UUID

enum class BottomTab(val label: String) {
    PRESETS("Presets"),
    TEXT("Text"),
    ELEMENTS("Shapes"),
    BACKGROUND("BG"),
    EFFECTS("Effects")
}

enum class TextAlignMode {
    LEFT, CENTER, RIGHT, JUSTIFY, JUSTIFY_CENTER, JUSTIFY_RIGHT, JUSTIFY_ALL
}

enum class TextVerticalAlign {
    TOP, MIDDLE, BOTTOM,
    JUSTIFY_TOP, JUSTIFY_CENTER, JUSTIFY_BOTTOM, JUSTIFY_ALL
}

enum class KerningMode {
    METRICS, OPTICAL, NONE
}

enum class TextDirectionMode(val label: String) {
    AUTO("Auto"), LTR("LTR"), RTL("RTL")
}

enum class TextAntiAliasMode {
    CRISP, SHARP, SMOOTH, STRONG
}

enum class RulerUnit(val label: String, val shortLabel: String) {
    PIXELS("Pixels", "px"),
    INCHES("Inches", "in"),
    CENTIMETERS("Centimeters", "cm"),
    MILLIMETERS("Millimeters", "mm"),
    POINTS("Points", "pt"),
    PICAS("Picas", "pc"),
    PERCENT("Percent", "%")
}

enum class BlendCategory(val label: String, val accentColor: Int) {
    BASIC("Basic", 0xFF94A3B8.toInt()),
    DARKEN("Darken", 0xFF60A5FA.toInt()),
    LIGHTEN("Lighten", 0xFFFBBF24.toInt()),
    CONTRAST("Contrast", 0xFFC084FC.toInt()),
    COMPARATIVE("Comparative", 0xFFF87171.toInt()),
    COMPOSITE("Component", 0xFF34D399.toInt())
}

enum class LayerBlendMode(val label: String, val category: BlendCategory) {
    NORMAL("Normal", BlendCategory.BASIC),
    DISSOLVE("Dissolve", BlendCategory.BASIC),

    DARKEN("Darken", BlendCategory.DARKEN),
    MULTIPLY("Multiply", BlendCategory.DARKEN),
    COLOR_BURN("Color Burn", BlendCategory.DARKEN),
    LINEAR_BURN("Linear Burn", BlendCategory.DARKEN),
    DARKER_COLOR("Darker Color", BlendCategory.DARKEN),

    LIGHTEN("Lighten", BlendCategory.LIGHTEN),
    SCREEN("Screen", BlendCategory.LIGHTEN),
    COLOR_DODGE("Color Dodge", BlendCategory.LIGHTEN),
    LINEAR_DODGE("Linear Dodge (Add)", BlendCategory.LIGHTEN),
    LIGHTER_COLOR("Lighter Color", BlendCategory.LIGHTEN),

    OVERLAY("Overlay", BlendCategory.CONTRAST),
    SOFT_LIGHT("Soft Light", BlendCategory.CONTRAST),
    HARD_LIGHT("Hard Light", BlendCategory.CONTRAST),
    VIVID_LIGHT("Vivid Light", BlendCategory.CONTRAST),
    LINEAR_LIGHT("Linear Light", BlendCategory.CONTRAST),
    PIN_LIGHT("Pin Light", BlendCategory.CONTRAST),
    HARD_MIX("Hard Mix", BlendCategory.CONTRAST),

    DIFFERENCE("Difference", BlendCategory.COMPARATIVE),
    EXCLUSION("Exclusion", BlendCategory.COMPARATIVE),
    SUBTRACT("Subtract", BlendCategory.COMPARATIVE),
    DIVIDE("Divide", BlendCategory.COMPARATIVE),

    HUE("Hue", BlendCategory.COMPOSITE),
    SATURATION("Saturation", BlendCategory.COMPOSITE),
    COLOR("Color", BlendCategory.COMPOSITE),
    LUMINOSITY("Luminosity", BlendCategory.COMPOSITE)
}

enum class FilterCategory(val label: String) {
    METAL_GLASS_3D("3D Materials (70+)"),
    GLASS_LIQUID("Glass & Liquid"),
    ART_2D_3D("Art / 2D-3D"),
    BLUR("Blur"),
    BLUR_GALLERY("Blur Gallery"),
    COLOR_TONE("Color & Tone"),
    DISTORT("Distort"),
    NOISE("Noise"),
    PIXELATE("Pixelate"),
    RENDER("Render"),
    SHARPEN("Sharpen"),
    STYLIZE("Stylize"),
    LIQUIFY("Liquify"),
    OTHER("Other")
}

enum class Material3DCategory(val label: String) {
    METALS("Gold & Metal"),
    WOOD("Wood & Bark"),
    NATURE("Leaf & Nature"),
    STONE("Stone & Marble"),
    FIRE_RUST("Lava, Fire & Rust"),
    GLASS_CRYSTAL("Glass, Ice & Gem"),
    PUFFY_CARTOON("Balloon, Bubble & Clay"),
    CLOUD_FABRIC("Cloud, Fur & Fabric"),
    CYBER_NEON("Neon & Cyber"),
    PAPER_ARCH("Paper & Plaster")
}

enum class Material3DType(
    val label: String,
    val category: Material3DCategory,
    val defaultBevel: Float = 64f,
    val defaultExtrusion: Float = 38f,
    val defaultGloss: Float = 74f,
    val defaultRoughness: Float = 24f,
    val defaultScale: Float = 100f
) {
    // 1. METALS (16)
    GOLD_24K("24K Luxury Gold", Material3DCategory.METALS, 64f, 42f, 82f, 12f, 100f),
    GOLD_GLITTER("Glitter Gold", Material3DCategory.METALS, 60f, 36f, 88f, 36f, 120f),
    GOLD_ROYAL_BEVEL("Royal Bevel Gold", Material3DCategory.METALS, 78f, 52f, 76f, 10f, 100f),
    GOLD_MOLTEN("Molten Gold", Material3DCategory.METALS, 70f, 40f, 86f, 22f, 105f),
    ROSE_GOLD("Rose Gold", Material3DCategory.METALS, 60f, 34f, 76f, 14f, 100f),
    ANTIQUE_BRASS("Antique Brass", Material3DCategory.METALS, 64f, 40f, 54f, 38f, 110f),
    CHROME_MIRROR("Mirror Chrome", Material3DCategory.METALS, 68f, 38f, 94f, 6f, 100f),
    SILVER_BRUSHED("Brushed Silver", Material3DCategory.METALS, 56f, 34f, 68f, 28f, 115f),
    LIQUID_MERCURY("Liquid Silver", Material3DCategory.METALS, 74f, 36f, 92f, 18f, 100f),
    DARK_TITANIUM("Dark Titanium", Material3DCategory.METALS, 62f, 44f, 70f, 24f, 100f),
    ENGRAVED_SILVER("Engraved Silver", Material3DCategory.METALS, 74f, 46f, 62f, 32f, 105f),
    PIANO_BLACK_3D("Piano Black 3D", Material3DCategory.METALS, 66f, 48f, 96f, 5f, 100f),
    COPPER_BRONZE("Copper Bronze", Material3DCategory.METALS, 64f, 40f, 74f, 22f, 100f),
    ESPORTS_RED_CHROME("Esports Red Chrome", Material3DCategory.METALS, 76f, 56f, 90f, 10f, 100f),
    ESPORTS_BLUE_CHROME("Cyber Blue Chrome", Material3DCategory.METALS, 76f, 56f, 90f, 10f, 100f),
    PORCELAIN_GOLD_RIM("Porcelain Gold Rim", Material3DCategory.METALS, 68f, 40f, 84f, 8f, 100f),

    // 2. WOOD & BARK (6)
    WOOD_NATURAL_OAK("Natural Oak Wood", Material3DCategory.WOOD, 58f, 48f, 32f, 48f, 110f),
    WOOD_DARK_WALNUT("Dark Walnut", Material3DCategory.WOOD, 60f, 50f, 46f, 40f, 105f),
    WOOD_AGED_BARK("Aged Tree Bark", Material3DCategory.WOOD, 68f, 56f, 18f, 76f, 120f),
    WOOD_POLISHED_MAHOGANY("Polished Mahogany", Material3DCategory.WOOD, 62f, 44f, 72f, 22f, 100f),
    WOOD_CHARRED("Charred Timber", Material3DCategory.WOOD, 66f, 54f, 24f, 68f, 115f),
    WOOD_BAMBOO("Bamboo Cane", Material3DCategory.WOOD, 54f, 38f, 48f, 30f, 125f),

    // 3. LEAF & NATURE (6)
    LEAF_TROPICAL_GREEN("Tropical Leaf", Material3DCategory.NATURE, 56f, 28f, 58f, 32f, 110f),
    MOSS_FOREST_STONE("Forest Moss Rock", Material3DCategory.NATURE, 68f, 52f, 22f, 74f, 120f),
    GRASS_TURF("Lush Grass Turf", Material3DCategory.NATURE, 62f, 42f, 20f, 78f, 130f),
    FLORAL_PETAL("Silk Rose Petal", Material3DCategory.NATURE, 58f, 24f, 44f, 20f, 100f),
    HONEY_AMBER("Golden Honey", Material3DCategory.NATURE, 72f, 28f, 92f, 10f, 100f),
    GLOSSY_BERRY_FRUIT("Glossy Berry", Material3DCategory.NATURE, 74f, 34f, 88f, 22f, 115f),

    // 4. STONE & MARBLE (7)
    STONE_GRANITE("Speckled Granite", Material3DCategory.STONE, 70f, 54f, 30f, 64f, 120f),
    STONE_CLIFF_CARVED("Stone Carved", Material3DCategory.STONE, 76f, 62f, 18f, 78f, 115f),
    MARBLE_WHITE_CARRARA("Carrara White Marble", Material3DCategory.STONE, 60f, 40f, 76f, 18f, 100f),
    MARBLE_BLACK_GOLD("Black & Gold Marble", Material3DCategory.STONE, 62f, 44f, 82f, 16f, 100f),
    ANCIENT_SANDSTONE("Ancient Sandstone", Material3DCategory.STONE, 68f, 56f, 14f, 70f, 115f),
    MOSSY_RUINS_GLOW("Mossy Ruins Glow", Material3DCategory.STONE, 72f, 58f, 42f, 72f, 115f),
    GOLD_VEIN_ROCK("Gold Vein Obsidian", Material3DCategory.STONE, 70f, 54f, 68f, 54f, 110f),

    // 5. LAVA, FIRE & RUST (5)
    VOLCANIC_MAGMA_LAVA("Cinema Fire/Lava", Material3DCategory.FIRE_RUST, 70f, 54f, 54f, 72f, 115f),
    BLAZING_FLAME("Blazing Inferno", Material3DCategory.FIRE_RUST, 64f, 36f, 76f, 58f, 110f),
    SCORCHED_IRON_EMBERS("Scorched Iron Embers", Material3DCategory.FIRE_RUST, 68f, 52f, 46f, 66f, 115f),
    RUSTED_METAL_BLOCK("Rusted Iron Block", Material3DCategory.FIRE_RUST, 66f, 56f, 22f, 78f, 125f),
    NEON_MAGMA("Plasma Neon Magma", Material3DCategory.FIRE_RUST, 68f, 48f, 82f, 60f, 110f),

    // 6. GLASS, ICE & GEM (9)
    GLASS_3D_CLEAR("Clear 3D Glass", Material3DCategory.GLASS_CRYSTAL, 66f, 28f, 88f, 8f, 100f),
    GLASS_3D_PRISM("Holo Prism Glass", Material3DCategory.GLASS_CRYSTAL, 70f, 30f, 92f, 10f, 100f),
    WATER_SPLASH_LIQUID("Liquid Water Drop", Material3DCategory.GLASS_CRYSTAL, 78f, 22f, 94f, 12f, 100f),
    ICE_FROSTED_GLACIER("Frosted Glacier Ice", Material3DCategory.GLASS_CRYSTAL, 62f, 34f, 76f, 38f, 110f),
    CRYSTAL_AMETHYST_PURPLE("Amethyst Crystal", Material3DCategory.GLASS_CRYSTAL, 76f, 44f, 94f, 14f, 115f),
    GEM_DIAMOND_FACET("Diamond Facet", Material3DCategory.GLASS_CRYSTAL, 80f, 42f, 98f, 8f, 120f),
    GEM_EMERALD("Emerald Gem", Material3DCategory.GLASS_CRYSTAL, 76f, 42f, 94f, 10f, 115f),
    GEM_RUBY("Crimson Ruby Gem", Material3DCategory.GLASS_CRYSTAL, 76f, 42f, 94f, 10f, 115f),
    GLASS_3D_TINTED("Tinted Gloss Glass", Material3DCategory.GLASS_CRYSTAL, 66f, 30f, 86f, 10f, 100f),

    // 7. BALLOON, BUBBLE & CLAY (6)
    BALLOON_FOIL_PINK("Foil Balloon Pink", Material3DCategory.PUFFY_CARTOON, 84f, 26f, 94f, 12f, 100f),
    BALLOON_PASTEL_BUBBLE("Pastel Bubble 3D", Material3DCategory.PUFFY_CARTOON, 82f, 22f, 84f, 6f, 100f),
    JELLY_GLOSSY_3D("Glossy Candy", Material3DCategory.PUFFY_CARTOON, 80f, 28f, 96f, 4f, 100f),
    SOFT_3D_CLAY("Soft 3D Clay", Material3DCategory.PUFFY_CARTOON, 74f, 36f, 36f, 16f, 100f),
    CARTOON_COMIC_3D("3D Comic Pop", Material3DCategory.PUFFY_CARTOON, 72f, 52f, 64f, 8f, 100f),
    GLOSSY_GREEN_BUBBLE("Slime Green Bubble", Material3DCategory.PUFFY_CARTOON, 82f, 24f, 94f, 6f, 100f),

    // 8. CLOUD, FUR & FABRIC (6)
    FLUFFY_SKY_CLOUD("Fluffy Sky Cloud", Material3DCategory.CLOUD_FABRIC, 82f, 30f, 18f, 44f, 110f),
    PLUSH_PURPLE_FUR("Plush Purple Fur", Material3DCategory.CLOUD_FABRIC, 74f, 36f, 28f, 82f, 130f),
    VELVET_SUEDE("Royal Velvet Suede", Material3DCategory.CLOUD_FABRIC, 62f, 32f, 34f, 48f, 120f),
    STITCHED_LEATHER("Stitched Leather", Material3DCategory.CLOUD_FABRIC, 64f, 40f, 42f, 56f, 125f),
    DENIM_WOVEN("Woven Blue Denim", Material3DCategory.CLOUD_FABRIC, 54f, 36f, 20f, 64f, 130f),
    KNITTED_WOOL("Warm Knitted Wool", Material3DCategory.CLOUD_FABRIC, 66f, 38f, 16f, 72f, 125f),

    // 9. NEON & CYBER (6)
    NEON_CHROME_PINK_CYAN("Neon Glow", Material3DCategory.CYBER_NEON, 68f, 42f, 94f, 10f, 100f),
    TECH_BLUE_METALLIC("Cyber Tech Metallic", Material3DCategory.CYBER_NEON, 72f, 48f, 88f, 18f, 110f),
    CARBON_FIBER_3D("3D Carbon Fiber", Material3DCategory.CYBER_NEON, 62f, 44f, 72f, 42f, 130f),
    HOLOGRAPHIC_FOIL("Holographic Rainbow Foil", Material3DCategory.CYBER_NEON, 64f, 36f, 96f, 14f, 115f),
    OBSIDIAN_GOLD_RIM("Obsidian Gold Rim", Material3DCategory.CYBER_NEON, 74f, 50f, 86f, 14f, 100f),
    ACID_TOXIC_GLOW("Toxic Acid Glow", Material3DCategory.CYBER_NEON, 68f, 44f, 88f, 36f, 115f),

    // 10. PAPER & PLASTER (4)
    MATTE_WHITE_EMBOSS("Embossed Paper", Material3DCategory.PAPER_ARCH, 64f, 32f, 16f, 22f, 100f),
    BRUTALIST_CONCRETE("Brutalist Concrete", Material3DCategory.PAPER_ARCH, 68f, 58f, 14f, 66f, 115f),
    TERRACOTTA_BRICK("Terracotta Brick", Material3DCategory.PAPER_ARCH, 66f, 54f, 18f, 62f, 120f),
    CHALK_PASTEL_MATTE("Pastel Chalk Matte", Material3DCategory.PAPER_ARCH, 58f, 34f, 10f, 58f, 115f);

    fun usesBackdropRefraction(): Boolean = when (this) {
        GLASS_3D_CLEAR,
        GLASS_3D_PRISM,
        WATER_SPLASH_LIQUID,
        ICE_FROSTED_GLACIER,
        CRYSTAL_AMETHYST_PURPLE,
        GEM_DIAMOND_FACET,
        GEM_EMERALD,
        GEM_RUBY,
        GLASS_3D_TINTED -> true
        else -> false
    }
}

@Immutable
data class Material3DConfig(
    val enabled: Boolean = false,
    val material: Material3DType = Material3DType.GOLD_24K,
    val bevelDepth: Float = 64f,          // 0..100 (unbounded supported)
    val extrusionDepth: Float = 38f,      // 0..100 (unbounded supported)
    val glossShine: Float = 74f,          // 0..100
    val textureScale: Float = 100f,       // 10..300%
    val surfaceRoughness: Float = 24f,    // 0..100
    val lightAngle: Float = 45f,          // 0..360°
    val tintHueShift: Float = 0f,         // -180..180°
    val preserveImageDetail: Float = 35f  // 0..100%
)

enum class PhotoshopFilterType(
    val label: String,
    val category: FilterCategory,
    val param1Label: String? = null,
    val param2Label: String? = null,
    val defaultP1: Float = 50f,
    val defaultP2: Float = 50f
) {
    // 3D Metal & Glass Suite (14): 3D Gold (5), 3D Silver & Chrome (5), 3D Glass & Crystal (4)
    GOLD_24K_LUXURY("24K Luxury Gold", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 62f, 75f),
    GOLD_LIQUID_MOLTEN("Liquid Molten Gold", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 68f, 82f),
    GOLD_BEVELED_CINEMA("Beveled Cinema Gold", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 78f, 72f),
    GOLD_ROSE("Rose Gold", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 58f, 70f),
    GOLD_ANTIQUE_BRASS("Antique Brass", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 64f, 52f),
    CHROME_MIRROR("Mirror Chrome", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 66f, 88f),
    SILVER_BRUSHED_STEEL("Brushed Steel", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 55f, 64f),
    SILVER_LIQUID_MERCURY("Liquid Mercury", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 72f, 90f),
    SILVER_DARK_TITANIUM("Dark Titanium", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 62f, 68f),
    SILVER_ENGRAVED_STONE("Engraved Silver", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 74f, 55f),
    GLASS_3D_CRYSTAL("Clear 3D Glass", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 64f, 82f),
    GLASS_3D_HOLO_PRISM("Holo Prism Glass", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 68f, 85f),
    GLASS_3D_FROSTED_ICE("Frosted Ice Glass", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 58f, 65f),
    GLASS_3D_TINTED_GLOSS("Glossy Tinted 3D Glass", FilterCategory.METAL_GLASS_3D, "Depth/Bevel", "Shine/Gloss", 65f, 80f),
    // Glass & Liquid Suite (9)
    LIQUID_GLASS("Liquid Lens", FilterCategory.GLASS_LIQUID, "Refraction", "Frost", 58f, 18f),
    BEVELED_GLASS_CARD("Beveled Card", FilterCategory.GLASS_LIQUID, "Frost Blur", "Bevel Rim", 26f, 68f),
    FROSTED_GLASS("Frosted Glass", FilterCategory.GLASS_LIQUID, "Refraction", "Frost", 22f, 45f),
    CLEAR_CRYSTAL_GLASS("Crystal Glass", FilterCategory.GLASS_LIQUID, "Refraction", "Frost", 65f, 4f),
    RIBBED_FLUTED_GLASS("Ribbed Glass", FilterCategory.GLASS_LIQUID, "Refraction", "Frost", 62f, 12f),
    WATER_RIPPLE_GLASS("Water Ripple", FilterCategory.GLASS_LIQUID, "Refraction", "Frost", 55f, 8f),
    LIQUID_MELT_GLASS("Liquid Melt", FilterCategory.GLASS_LIQUID, "Refraction", "Frost", 64f, 10f),
    RAINDROP_GLASS("Raindrop Glass", FilterCategory.GLASS_LIQUID, "Refraction", "Frost", 58f, 22f),
    MOSAIC_FACET_GLASS("Mosaic Glass", FilterCategory.GLASS_LIQUID, "Refraction", "Frost", 60f, 8f),
    // Art / 2D-3D (10)
    CARTOON("Cartoon", FilterCategory.ART_2D_3D, "Detail", "Edge Strength", 55f, 60f),
    ANIME("Anime", FilterCategory.ART_2D_3D, "Vibrance", "Glow", 65f, 45f),
    FLAT_2D("2D Flat", FilterCategory.ART_2D_3D, "Levels", "Smoothness", 45f, 55f),
    STYLE_3D("3D Style", FilterCategory.ART_2D_3D, "Depth", "Gloss", 60f, 55f),
    COMIC("Comic", FilterCategory.ART_2D_3D, "Dot Size", "Ink", 45f, 60f),
    PENCIL_SKETCH("Pencil Sketch", FilterCategory.ART_2D_3D, "Detail", "Intensity", 60f, 100f),
    WATERCOLOR("Watercolor", FilterCategory.ART_2D_3D, "Strength", "Mix", 65f, 100f),
    NEON_GLOW("Neon Glow", FilterCategory.ART_2D_3D, "Glow", "Hue", 65f, 52f),
    PIXEL_ART("Pixel Art", FilterCategory.ART_2D_3D, "Block Size", "Palette", 35f, 50f),
    DUOTONE("Duotone", FilterCategory.ART_2D_3D, "Palette", "Intensity", 35f, 80f),
    // Blur (11 - every blur exposes quantitative sliders)
    AVERAGE("Average", FilterCategory.BLUR, "Radius", "Intensity", 28f, 100f),
    BLUR("Blur", FilterCategory.BLUR, "Radius", "Intensity", 18f, 100f),
    BLUR_MORE("Blur More", FilterCategory.BLUR, "Radius", "Intensity", 42f, 100f),
    BOX_BLUR("Box Blur", FilterCategory.BLUR, "Radius", "Intensity", 28f, 100f),
    GAUSSIAN_BLUR("Gaussian Blur", FilterCategory.BLUR, "Radius", "Intensity", 30f, 100f),
    LENS_BLUR("Lens Blur", FilterCategory.BLUR, "Radius", "Bokeh", 45f, 40f),
    MOTION_BLUR("Motion Blur", FilterCategory.BLUR, "Distance", "Angle", 40f, 25f),
    RADIAL_BLUR("Radial Blur", FilterCategory.BLUR, "Amount", "Center X", 42f, 50f),
    SHAPE_BLUR("Shape Blur", FilterCategory.BLUR, "Radius", "Intensity", 34f, 100f),
    SMART_BLUR("Smart Blur", FilterCategory.BLUR, "Radius", "Threshold", 35f, 40f),
    SURFACE_BLUR("Surface Blur", FilterCategory.BLUR, "Radius", "Threshold", 40f, 40f),
    PEBBLED_GLASS("Pebbled Glass", FilterCategory.BLUR, "Intensity", "Grain / Ripple", 48f, 45f),
    // Blur Gallery (3)
    FIELD_BLUR("Field Blur", FilterCategory.BLUR_GALLERY, "Radius", "Intensity", 38f, 100f),
    IRIS_BLUR("Iris Blur", FilterCategory.BLUR_GALLERY, "Blur", "Radius", 55f, 45f),
    TILT_SHIFT("Tilt-Shift", FilterCategory.BLUR_GALLERY, "Blur", "Band", 55f, 35f),
    // Color, Tone & Optics (12)
    HUE_FX("Hue", FilterCategory.COLOR_TONE, "Hue", "Mix", 50f, 100f),
    SATURATION_FX("Saturation", FilterCategory.COLOR_TONE, "Saturation", "Vibrance", 70f, 50f),
    BRIGHTNESS_FX("Brightness", FilterCategory.COLOR_TONE, "Brightness", "Contrast", 65f, 50f),
    CONTRAST_FX("Contrast", FilterCategory.COLOR_TONE, "Contrast", "Midpoint", 70f, 50f),
    EXPOSURE_FX("Exposure", FilterCategory.COLOR_TONE, "Exposure", "Gamma", 65f, 50f),
    HIGHLIGHTS_FX("Highlights", FilterCategory.COLOR_TONE, "Highlights", "Shadows", 50f, 50f),
    SHADOWS_FX("Shadows", FilterCategory.COLOR_TONE, "Shadows", "Highlights", 68f, 50f),
    TEMPERATURE_FX("Temperature", FilterCategory.COLOR_TONE, "Temp", "Tint", 65f, 50f),
    TINT_FX("Tint", FilterCategory.COLOR_TONE, "Tint", "Intensity", 65f, 100f),
    CHROMATIC_ABERRATION("Chromatic Shift", FilterCategory.COLOR_TONE, "Shift px", "Angle", 32f, 15f),
    GLOW_FX("Glow", FilterCategory.COLOR_TONE, "Radius", "Intensity", 36f, 65f),
    VIGNETTE_FX("Vignette", FilterCategory.COLOR_TONE, "Amount", "Feather", 60f, 55f),
    // Distort (7)
    PINCH("Pinch", FilterCategory.DISTORT, "Amount", "Radius", 50f, 80f),
    SPHERIZE("Spherize", FilterCategory.DISTORT, "Amount", "Radius", 50f, 80f),
    TWIRL("Twirl", FilterCategory.DISTORT, "Angle", "Radius", 50f, 80f),
    WAVE("Wave", FilterCategory.DISTORT, "Amplitude", "Wavelength", 40f, 45f),
    RIPPLE("Ripple", FilterCategory.DISTORT, "Amount", "Size", 45f, 40f),
    SHEAR("Shear", FilterCategory.DISTORT, "Amount", "Mix", 50f, 100f),
    POLAR_COORDS("Polar Coords", FilterCategory.DISTORT, "Mix", "Angle", 85f, 0f),
    // Noise (5)
    ADD_NOISE("Add Noise", FilterCategory.NOISE, "Amount", "Size", 45f, 25f),
    DESPECKLE("Despeckle", FilterCategory.NOISE, "Strength", null, 55f, 50f),
    DUST_SCRATCHES("Dust & Scratches", FilterCategory.NOISE, "Radius", "Threshold", 30f, 35f),
    MEDIAN("Median", FilterCategory.NOISE, "Radius", null, 35f, 50f),
    REDUCE_NOISE("Reduce Noise", FilterCategory.NOISE, "Strength", "Detail", 55f, 50f),
    // Pixelate (5)
    MOSAIC("Mosaic", FilterCategory.PIXELATE, "Cell Size", "Mix", 40f, 100f),
    CRYSTALLIZE("Crystallize", FilterCategory.PIXELATE, "Cell Size", "Mix", 45f, 100f),
    COLOR_HALFTONE("Color Halftone", FilterCategory.PIXELATE, "Dot Radius", "Contrast", 45f, 60f),
    FACET("Facet", FilterCategory.PIXELATE, "Strength", null, 65f, 50f),
    POINTILLIZE("Pointillize", FilterCategory.PIXELATE, "Cell Size", "Mix", 45f, 100f),
    // Render (5)
    CLOUDS("Clouds", FilterCategory.RENDER, "Mix", "Scale", 50f, 50f),
    DIFF_CLOUDS("Diff Clouds", FilterCategory.RENDER, "Mix", "Scale", 55f, 50f),
    FIBERS("Fibers", FilterCategory.RENDER, "Variance", "Strength", 45f, 50f),
    LENS_FLARE("Lens Flare", FilterCategory.RENDER, "Brightness", "Position", 65f, 35f),
    LIGHTING_FX("Lighting FX", FilterCategory.RENDER, "Intensity", "Focus", 60f, 50f),
    // Sharpen (5)
    SHARPEN("Sharpen", FilterCategory.SHARPEN, "Amount", "Radius", 55f, 20f),
    SHARPEN_EDGES("Sharpen Edges", FilterCategory.SHARPEN, "Amount", "Threshold", 60f, 30f),
    SHARPEN_MORE("Sharpen More", FilterCategory.SHARPEN, "Amount", "Radius", 78f, 25f),
    UNSHARP_MASK("Unsharp Mask", FilterCategory.SHARPEN, "Amount", "Radius", 60f, 35f),
    SMART_SHARPEN("Smart Sharpen", FilterCategory.SHARPEN, "Amount", "Radius", 65f, 30f),
    // Stylize (7)
    DIFFUSE("Diffuse", FilterCategory.STYLIZE, "Amount", null, 50f, 50f),
    EMBOSS_FILTER("Emboss", FilterCategory.STYLIZE, "Height", "Angle", 50f, 35f),
    FIND_EDGES("Find Edges", FilterCategory.STYLIZE, "Strength", null, 75f, 50f),
    OIL_PAINT("Oil Paint", FilterCategory.STYLIZE, "Stylization", "Detail", 55f, 45f),
    SOLARIZE("Solarize", FilterCategory.STYLIZE, "Threshold", null, 50f, 50f),
    WIND("Wind", FilterCategory.STYLIZE, "Strength", null, 50f, 50f),
    TILES("Tiles", FilterCategory.STYLIZE, "Count", null, 45f, 50f),
    // Liquify (4)
    LIQUIFY_PUSH("Push", FilterCategory.LIQUIFY, "Brush Size", "Pressure", 45f, 65f),
    LIQUIFY_BLOAT("Bloat", FilterCategory.LIQUIFY, "Brush Size", "Pressure", 45f, 65f),
    LIQUIFY_PUCKER("Pucker", FilterCategory.LIQUIFY, "Brush Size", "Pressure", 45f, 65f),
    LIQUIFY_TWIRL("Twirl Warp", FilterCategory.LIQUIFY, "Brush Size", "Pressure", 45f, 65f),
    // Other (4)
    HIGH_PASS("High Pass", FilterCategory.OTHER, "Radius", null, 35f, 50f),
    MINIMUM("Minimum", FilterCategory.OTHER, "Radius", null, 35f, 50f),
    MAXIMUM("Maximum", FilterCategory.OTHER, "Radius", null, 35f, 50f),
    OFFSET_FILTER("Offset", FilterCategory.OTHER, "Horizontal", "Vertical", 25f, 25f),
    MATERIAL_3D("3D Material Studio", FilterCategory.METAL_GLASS_3D, "Bevel", "Gloss", 64f, 74f);

    fun toMaterial3DType(): Material3DType? = when (this) {
        GOLD_24K_LUXURY -> Material3DType.GOLD_24K
        GOLD_LIQUID_MOLTEN -> Material3DType.GOLD_MOLTEN
        GOLD_BEVELED_CINEMA -> Material3DType.GOLD_ROYAL_BEVEL
        GOLD_ROSE -> Material3DType.ROSE_GOLD
        GOLD_ANTIQUE_BRASS -> Material3DType.ANTIQUE_BRASS
        CHROME_MIRROR -> Material3DType.CHROME_MIRROR
        SILVER_BRUSHED_STEEL -> Material3DType.SILVER_BRUSHED
        SILVER_LIQUID_MERCURY -> Material3DType.LIQUID_MERCURY
        SILVER_DARK_TITANIUM -> Material3DType.DARK_TITANIUM
        SILVER_ENGRAVED_STONE -> Material3DType.ENGRAVED_SILVER
        GLASS_3D_CRYSTAL -> Material3DType.GLASS_3D_CLEAR
        GLASS_3D_HOLO_PRISM -> Material3DType.GLASS_3D_PRISM
        GLASS_3D_FROSTED_ICE -> Material3DType.ICE_FROSTED_GLACIER
        GLASS_3D_TINTED_GLOSS -> Material3DType.GLASS_3D_TINTED
        else -> null
    }
}

@Immutable
data class LiquifyWarpOp(
    val mode: Int = 0, // 0=Push, 1=Bloat, 2=Pucker, 3=Twirl
    val nx: Float,
    val ny: Float,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val radiusNorm: Float = 0.16f,
    val strength: Float = 0.65f
)

@Immutable
data class FilterStackEntry(
    val filterType: PhotoshopFilterType,
    val param1: Float = filterType.defaultP1,
    val param2: Float = filterType.defaultP2,
    val param3: Float = if (filterType == PhotoshopFilterType.RADIAL_BLUR) 50f else 55f,
    val param4: Float = 25f,
    val angleDeg: Float = if (filterType == PhotoshopFilterType.MOTION_BLUR || filterType == PhotoshopFilterType.CHROMATIC_ABERRATION) {
        filterType.defaultP2 * 3.6f
    } else 0f,
    val scaleVal: Float = 36f,
    val tintColor: Int = 0xFFFFFFFF.toInt(),
    val tintOpacity: Float = 16f,
    val radialZoom: Boolean = false,
    val focusWindowMode: Int = 0, // 0=None, 1=Rectangle Strip, 2=Circle, 3=Invert
    val focusWindowX: Float = 0.5f,
    val focusWindowY: Float = 0.42f,
    val focusWindowW: Float = 0.72f,
    val focusWindowH: Float = 0.24f,
    val focusWindowFeather: Float = 18f
)

@Immutable
data class PhotoshopFilterConfig(
    val filterType: PhotoshopFilterType? = null,
    val param1: Float = 50f,
    val param2: Float = 50f,
    val param3: Float = 55f,
    val param4: Float = 25f,
    val angleDeg: Float = 0f,
    val scaleVal: Float = 36f,
    val tintColor: Int = 0xFFFFFFFF.toInt(),
    val tintOpacity: Float = 16f,
    val radialZoom: Boolean = false,
    val liquifyOps: List<LiquifyWarpOp> = emptyList(),
    val brushMaskEnabled: Boolean = false,
    val brushMaskPath: String? = null,
    val brushMaskVersion: Int = 0,
    val focusWindowMode: Int = 0, // 0=None, 1=Rectangle Strip, 2=Circle, 3=Invert
    val focusWindowX: Float = 0.5f,
    val focusWindowY: Float = 0.42f,
    val focusWindowW: Float = 0.72f,
    val focusWindowH: Float = 0.24f,
    val focusWindowFeather: Float = 18f,
    val stack: List<FilterStackEntry> = emptyList(),
    val material3d: Material3DConfig = Material3DConfig()
) {
    fun resolvedStack(): List<FilterStackEntry> {
        if (stack.isNotEmpty()) return stack
        val ft = filterType ?: return emptyList()
        return listOf(
            FilterStackEntry(
                filterType = ft,
                param1 = param1,
                param2 = param2,
                param3 = param3,
                param4 = param4,
                angleDeg = angleDeg,
                scaleVal = scaleVal,
                tintColor = tintColor,
                tintOpacity = tintOpacity,
                radialZoom = radialZoom,
                focusWindowMode = focusWindowMode,
                focusWindowX = focusWindowX,
                focusWindowY = focusWindowY,
                focusWindowW = focusWindowW,
                focusWindowH = focusWindowH,
                focusWindowFeather = focusWindowFeather
            )
        )
    }

    fun isActive(): Boolean = stack.isNotEmpty() || filterType != null || liquifyOps.isNotEmpty() || material3d.enabled
    fun isEffectActive(type: PhotoshopFilterType): Boolean = resolvedStack().any { it.filterType == type }
    fun isGlassLiquid(): Boolean = resolvedStack().any {
        it.filterType.category == FilterCategory.GLASS_LIQUID ||
            it.filterType == PhotoshopFilterType.GLASS_3D_CRYSTAL ||
            it.filterType == PhotoshopFilterType.GLASS_3D_HOLO_PRISM ||
            it.filterType == PhotoshopFilterType.GLASS_3D_FROSTED_ICE ||
            it.filterType == PhotoshopFilterType.GLASS_3D_TINTED_GLOSS
    } || (material3d.enabled && material3d.material.usesBackdropRefraction())

    fun resolveEffectiveMaterial3D(): Material3DConfig? {
        if (material3d.enabled) return material3d
        val entry = resolvedStack().lastOrNull { it.filterType.toMaterial3DType() != null } ?: return null
        val mat = entry.filterType.toMaterial3DType() ?: return null
        return Material3DConfig(
            enabled = true,
            material = mat,
            bevelDepth = entry.param1,
            extrusionDepth = (entry.param1 * 0.65f).coerceIn(0f, 100f),
            glossShine = entry.param2,
            textureScale = if (entry.scaleVal in 1f..100f) (entry.scaleVal / 36f * 100f).coerceIn(25f, 300f) else mat.defaultScale,
            surfaceRoughness = entry.param4,
            lightAngle = entry.angleDeg,
            tintHueShift = 0f,
            preserveImageDetail = 22f
        )
    }

    fun isPureVectorMaterial3D(): Boolean {
        if (liquifyOps.isNotEmpty() || brushMaskEnabled) return false
        val mat = resolveEffectiveMaterial3D() ?: return false
        if (!mat.enabled) return false
        return resolvedStack().none {
            it.filterType.category != FilterCategory.METAL_GLASS_3D &&
                it.filterType != PhotoshopFilterType.MATERIAL_3D
        }
    }

    fun withMaterial3D(mat: Material3DType?): PhotoshopFilterConfig {
        if (mat == null) {
            val cleaned = resolvedStack().filterNot { it.filterType.category == FilterCategory.METAL_GLASS_3D }
            return syncTopFrom(cleaned, cleaned.lastOrNull()).copy(material3d = material3d.copy(enabled = false))
        }
        val cleaned = resolvedStack().filterNot { it.filterType.category == FilterCategory.METAL_GLASS_3D }
        return syncTopFrom(cleaned, cleaned.lastOrNull()).copy(
            material3d = Material3DConfig(
                enabled = true,
                material = mat,
                bevelDepth = mat.defaultBevel,
                extrusionDepth = mat.defaultExtrusion,
                glossShine = mat.defaultGloss,
                textureScale = mat.defaultScale,
                surfaceRoughness = mat.defaultRoughness,
                lightAngle = material3d.lightAngle,
                tintHueShift = 0f,
                preserveImageDetail = material3d.preserveImageDetail
            )
        )
    }

    fun activeEditEntry(): FilterStackEntry? {
        val list = resolvedStack()
        if (list.isEmpty()) return null
        return list.firstOrNull { it.filterType == filterType } ?: list.lastOrNull()
    }

    private fun syncTopFrom(nextStack: List<FilterStackEntry>, focusEntry: FilterStackEntry?): PhotoshopFilterConfig {
        val hasLiq = nextStack.any { it.filterType.category == FilterCategory.LIQUIFY }
        return if (focusEntry != null) {
            copy(
                filterType = focusEntry.filterType,
                param1 = focusEntry.param1,
                param2 = focusEntry.param2,
                param3 = focusEntry.param3,
                param4 = focusEntry.param4,
                angleDeg = focusEntry.angleDeg,
                scaleVal = focusEntry.scaleVal,
                tintColor = focusEntry.tintColor,
                tintOpacity = focusEntry.tintOpacity,
                radialZoom = focusEntry.radialZoom,
                focusWindowMode = focusEntry.focusWindowMode,
                focusWindowX = focusEntry.focusWindowX,
                focusWindowY = focusEntry.focusWindowY,
                focusWindowW = focusEntry.focusWindowW,
                focusWindowH = focusEntry.focusWindowH,
                focusWindowFeather = focusEntry.focusWindowFeather,
                liquifyOps = if (hasLiq) liquifyOps else emptyList(),
                stack = nextStack
            )
        } else {
            copy(
                filterType = null,
                liquifyOps = emptyList(),
                stack = emptyList()
            )
        }
    }

    fun toggleEffect(type: PhotoshopFilterType): PhotoshopFilterConfig {
        val cur = resolvedStack()
        return if (cur.any { it.filterType == type }) {
            val next = cur.filterNot { it.filterType == type }
            val nextFocus = if (filterType == type) next.lastOrNull() else next.firstOrNull { it.filterType == filterType } ?: next.lastOrNull()
            syncTopFrom(next, nextFocus)
        } else {
            val newEntry = FilterStackEntry(type)
            val next = cur + newEntry
            syncTopFrom(next, newEntry)
        }
    }

    fun selectForEditing(type: PhotoshopFilterType): PhotoshopFilterConfig {
        val cur = resolvedStack()
        val found = cur.firstOrNull { it.filterType == type } ?: return this
        return syncTopFrom(cur, found)
    }

    fun updateActiveEntry(transform: (FilterStackEntry) -> FilterStackEntry): PhotoshopFilterConfig {
        val cur = resolvedStack()
        val active = activeEditEntry() ?: return this
        val updated = transform(active)
        val next = cur.map { if (it.filterType == active.filterType) updated else it }
        return syncTopFrom(next, updated)
    }
}

enum class GradientType {
    LINEAR, RADIAL, REFLECTED
}

@Immutable
data class GradientStop(
    val position: Float,
    val color: Int
)

@Immutable
data class GradientConfig(
    val startColor: Int,
    val endColor: Int,
    val type: GradientType = GradientType.LINEAR,
    val angleDegrees: Float = 135f,
    val stops: List<GradientStop> = listOf(
        GradientStop(0f, startColor),
        GradientStop(1f, endColor)
    ),
    val startX: Float? = null,
    val startY: Float? = null,
    val endX: Float? = null,
    val endY: Float? = null
) {
    fun resolvedStops(): List<GradientStop> =
        if (stops.size >= 2) stops.sortedBy { it.position }
        else listOf(GradientStop(0f, startColor), GradientStop(1f, endColor))
}

@Immutable
data class TextColorSpan(
    val start: Int,
    val end: Int,
    val color: Int? = null,
    val gradient: GradientConfig? = null
)

@Immutable
data class TextFontSpan(
    val start: Int,
    val end: Int,
    val fontKey: String
)

object TextFontSpanUtils {
    fun applyFontToRange(
        baseFontKey: String,
        existingSpans: List<TextFontSpan>,
        newFontKey: String,
        selStart: Int,
        selEnd: Int,
        textLength: Int
    ): Pair<String, List<TextFontSpan>> {
        val len = textLength.coerceAtLeast(0)
        val s = minOf(selStart, selEnd).coerceIn(0, len)
        val e = maxOf(selStart, selEnd).coerceIn(0, len)
        if (len == 0 || (s == 0 && e >= len)) {
            return newFontKey to emptyList()
        }
        if (s >= e) {
            return baseFontKey to normalizeSpans(existingSpans, baseFontKey, len)
        }
        val result = ArrayList<TextFontSpan>(existingSpans.size + 2)
        for (sp in existingSpans) {
            val a = sp.start.coerceIn(0, len)
            val b = sp.end.coerceIn(0, len)
            if (a >= b) continue
            when {
                b <= s || a >= e -> result.add(TextFontSpan(a, b, sp.fontKey))
                a < s && b > e -> {
                    result.add(TextFontSpan(a, s, sp.fontKey))
                    result.add(TextFontSpan(e, b, sp.fontKey))
                }
                a < s && b > s -> result.add(TextFontSpan(a, s, sp.fontKey))
                a >= s && a < e && b > e -> result.add(TextFontSpan(e, b, sp.fontKey))
            }
        }
        if (newFontKey != baseFontKey && newFontKey.isNotBlank()) {
            result.add(TextFontSpan(s, e, newFontKey))
        }
        return baseFontKey to normalizeSpans(result, baseFontKey, len)
    }

    fun normalizeSpans(
        spans: List<TextFontSpan>,
        baseFontKey: String,
        textLength: Int
    ): List<TextFontSpan> {
        val len = textLength.coerceAtLeast(0)
        if (len == 0 || spans.isEmpty()) return emptyList()
        val sorted = spans
            .mapNotNull { sp ->
                val a = sp.start.coerceIn(0, len)
                val b = sp.end.coerceIn(0, len)
                if (a < b && sp.fontKey != baseFontKey && sp.fontKey.isNotBlank()) {
                    TextFontSpan(a, b, sp.fontKey)
                } else null
            }
            .sortedWith(compareBy<TextFontSpan> { it.start }.thenBy { it.end })
        if (sorted.isEmpty()) return emptyList()
        val merged = ArrayList<TextFontSpan>(sorted.size)
        for (cur in sorted) {
            val last = merged.lastOrNull()
            if (last != null && last.fontKey == cur.fontKey && last.end >= cur.start) {
                merged[merged.lastIndex] = last.copy(end = maxOf(last.end, cur.end))
            } else {
                merged.add(cur)
            }
        }
        return merged
    }

    fun fontKeyAtIndex(
        baseFontKey: String,
        spans: List<TextFontSpan>,
        index: Int
    ): String {
        return spans.firstOrNull { index in it.start until it.end }?.fontKey ?: baseFontKey
    }
}

@Immutable
data class EraseColorRule(
    val color: Int = 0xFFFFFFFF.toInt(),
    val tolerance: Float = 10f,
    val smoothEdges: Float = 0f
)

@Immutable
data class ShadowConfig(
    val enabled: Boolean = false,
    val color: Int = 0xAA000000.toInt(),
    val blurRadius: Float = 12f,
    val offsetX: Float = 4f,
    val offsetY: Float = 6f
)

@Immutable
data class StrokeConfig(
    val enabled: Boolean = false,
    val color: Int = 0xFF000000.toInt(),
    val width: Float = 4f
)

@Immutable
data class EmbossConfig(
    val enabled: Boolean = false,
    val lightAngle: Float = 45f,
    val intensity: Float = 0.65f,
    val ambient: Float = 0.45f,
    val specular: Float = 0.5f,
    val bevel: Float = 0.5f
)

@Immutable
data class NormalizedRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    fun clamped(): NormalizedRect {
        val l = left.coerceIn(0f, 0.95f)
        val t = top.coerceIn(0f, 0.95f)
        val r = right.coerceIn(l + 0.05f, 1f)
        val b = bottom.coerceIn(t + 0.05f, 1f)
        return NormalizedRect(l, t, r, b)
    }
}

// === LUMAOPEN FULL ADJUSTMENTS ===
@Immutable
data class CurvePoint(val x: Float, val y: Float)

enum class CurveChannel(val label: String, val colorInt: Int) {
    LUMA("RGB", 0xFFFFFFFF.toInt()),
    RED("R", 0xFFEF4444.toInt()),
    GREEN("G", 0xFF22C55E.toInt()),
    BLUE("B", 0xFF3B82F6.toInt())
}

@Immutable
data class ToneCurveConfig(
    val luma: List<CurvePoint> = defaultCurve(),
    val red: List<CurvePoint> = defaultCurve(),
    val green: List<CurvePoint> = defaultCurve(),
    val blue: List<CurvePoint> = defaultCurve()
) {
    fun pointsFor(ch: CurveChannel): List<CurvePoint> = when (ch) {
        CurveChannel.LUMA -> luma
        CurveChannel.RED -> red
        CurveChannel.GREEN -> green
        CurveChannel.BLUE -> blue
    }

    fun withChannel(ch: CurveChannel, pts: List<CurvePoint>): ToneCurveConfig = when (ch) {
        CurveChannel.LUMA -> copy(luma = pts)
        CurveChannel.RED -> copy(red = pts)
        CurveChannel.GREEN -> copy(green = pts)
        CurveChannel.BLUE -> copy(blue = pts)
    }

    fun isIdentity(): Boolean {
        val def = defaultCurve()
        return luma == def && red == def && green == def && blue == def
    }

    companion object {
        fun defaultCurve() = listOf(
            CurvePoint(0f, 0f),
            CurvePoint(0.333f, 0.333f),
            CurvePoint(0.667f, 0.667f),
            CurvePoint(1f, 1f)
        )
    }
}

enum class HslBand(val label: String, val ringColor: Int, val centerHue: Float) {
    RED("Red", 0xFFEF4444.toInt(), 0f),
    ORANGE("Orange", 0xFFF97316.toInt(), 30f),
    YELLOW("Yellow", 0xFFFACC15.toInt(), 60f),
    GREEN("Green", 0xFF22C55E.toInt(), 120f),
    AQUA("Aqua", 0xFF06B6D4.toInt(), 180f),
    BLUE("Blue", 0xFF3B82F6.toInt(), 240f),
    PURPLE("Purple", 0xFFA855F7.toInt(), 275f),
    MAGENTA("Magenta", 0xFFEC4899.toInt(), 320f)
}

@Immutable
data class HslShift(
    val hue: Float = 0f,        // -100..100
    val saturation: Float = 0f, // -100..100
    val luminance: Float = 0f   // -100..100
) {
    fun isIdentity() = hue == 0f && saturation == 0f && luminance == 0f
}

@Immutable
data class GradingWheel(
    val hue: Float = 0f,        // 0..360
    val saturation: Float = 0f, // 0..100
    val luminance: Float = 0f   // -100..100
) {
    fun isIdentity() = saturation == 0f && luminance == 0f
}

@Immutable
data class ColorGradingConfig(
    val shadows: GradingWheel = GradingWheel(),
    val midtones: GradingWheel = GradingWheel(),
    val highlights: GradingWheel = GradingWheel(),
    val global: GradingWheel = GradingWheel(),
    val blending: Float = 50f,
    val balance: Float = 0f
) {
    fun isIdentity() = shadows.isIdentity() && midtones.isIdentity() && highlights.isIdentity() && global.isIdentity()
}

enum class LrMaskType(val label: String) {
    SELECT_SUBJECT("Select Subject"),
    SELECT_SKY("Select Sky"),
    BRUSH("Brush"),
    LINEAR_GRADIENT("Linear Gradient"),
    RADIAL_GRADIENT("Radial Gradient"),
    COLOR_RANGE("Color Range"),
    LUMINANCE_RANGE("Luminance Range"),
    DEPTH_RANGE("Depth Range")
}

@Immutable
data class LocalMaskAdjustment(
    val id: String = UUID.randomUUID().toString(),
    val type: LrMaskType,
    val name: String = type.label,
    val enabled: Boolean = true,
    val invert: Boolean = false,
    val opacity: Float = 1f,
    val startX: Float = 0.5f,
    val startY: Float = 0.15f,
    val endX: Float = 0.5f,
    val endY: Float = 0.78f,
    val radiusX: Float = 0.35f,
    val radiusY: Float = 0.35f,
    val feather: Float = 0.35f,
    val targetColor: Int = 0xFF3B82F6.toInt(),
    val colorTolerance: Float = 35f,
    val lumMin: Float = 0f,
    val lumMax: Float = 100f,
    val depthNear: Float = 0f,
    val depthFar: Float = 55f,
    val brushPoints: List<StrokePoint> = emptyList(),
    val brushRadiusNorm: Float = 0.08f,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val saturation: Float = 0f,
    val clarity: Float = 0f,
    val dehaze: Float = 0f,
    val sharpening: Float = 0f
) {
    fun hasAdjustments(): Boolean =
        exposure != 0f || contrast != 0f || highlights != 0f || shadows != 0f ||
            temperature != 0f || tint != 0f || saturation != 0f ||
            clarity != 0f || dehaze != 0f || sharpening != 0f
}

@Immutable
data class ProAdjustments(
    // Light
    val exposure: Float = 0f,        // -100..100 (maps to -2..+2 EV)
    val contrast: Float = 0f,        // -100..100
    val highlights: Float = 0f,      // -100..100
    val shadows: Float = 0f,         // -100..100
    val whites: Float = 0f,          // -100..100
    val blacks: Float = 0f,          // -100..100
    val hdrMode: Boolean = false,
    val toneCurve: ToneCurveConfig = ToneCurveConfig(),
    // Color
    val isBnW: Boolean = false,
    val temperature: Float = 0f,     // -100..100
    val tint: Float = 0f,            // -100..100
    val vibrance: Float = 0f,        // -100..100
    val saturation: Float = 0f,      // -100..100
    val hue: Float = 0f,             // -180..180
    val hslMix: Map<HslBand, HslShift> = emptyMap(),
    val colorGrading: ColorGradingConfig = ColorGradingConfig(),
    // Blur
    val blurAmount: Float = 0f,      // 0..100
    val blurFocusX: Float = 0.5f,
    val blurFocusY: Float = 0.5f,
    val blurFocusRange: Float = 35f, // 5..100
    // Effects
    val texture: Float = 0f,         // -100..100
    val clarity: Float = 0f,         // -100..100
    val dehaze: Float = 0f,          // -100..100
    val vignette: Float = 0f,        // -100..100
    val vignetteMidpoint: Float = 50f, // 0..100
    val vignetteFeather: Float = 50f,  // 0..100
    val vignetteRoundness: Float = 50f, // 0..100
    val vignetteHighlights: Float = 0f, // 0..100
    val grain: Float = 0f,           // 0..100
    val grainSize: Float = 25f,      // 0..100
    val grainRoughness: Float = 50f, // 0..100
    // Detail
    val sharpening: Float = 0f,      // 0..100
    val sharpenRadius: Float = 1.0f, // 0.5..3.0
    val sharpenDetail: Float = 25f,  // 0..100
    val sharpenMasking: Float = 0f,  // 0..100
    val noiseReduction: Float = 0f,  // 0..100
    val colorNoiseReduction: Float = 25f, // 0..100
    // Optics
    val removeChromaticAberration: Boolean = false,
    val enableLensCorrections: Boolean = false,
    val lensDistortion: Float = 0f,  // -100..100
    val lensVignette: Float = 0f,    // -100..100
    // Profiles
    val profileId: String = "none",
    val profileAmount: Float = 100f,  // 0..200
    // Lightroom Local Masks
    val localMasks: List<LocalMaskAdjustment> = emptyList()
) {
    fun isIdentity(): Boolean {
        return exposure == 0f && contrast == 0f && highlights == 0f && shadows == 0f &&
            whites == 0f && blacks == 0f && !hdrMode && toneCurve.isIdentity() &&
            !isBnW && temperature == 0f && tint == 0f && vibrance == 0f &&
            saturation == 0f && hue == 0f && hslMix.values.all { it.isIdentity() } &&
            colorGrading.isIdentity() && blurAmount == 0f &&
            texture == 0f && clarity == 0f && dehaze == 0f &&
            vignette == 0f && grain == 0f && sharpening == 0f && noiseReduction == 0f &&
            !removeChromaticAberration && !enableLensCorrections &&
            (profileId == "none" || profileAmount == 0f) &&
            localMasks.none { it.enabled && it.hasAdjustments() }
    }

    fun hasFastMatrixOnly(): Boolean {
        return highlights == 0f && shadows == 0f &&
            !hdrMode && toneCurve.isIdentity() && hslMix.values.all { it.isIdentity() } &&
            colorGrading.isIdentity() && blurAmount == 0f &&
            texture == 0f && clarity == 0f && dehaze == 0f &&
            vignette == 0f && grain == 0f && sharpening == 0f && noiseReduction == 0f &&
            !removeChromaticAberration &&
            (!enableLensCorrections || (lensDistortion == 0f && lensVignette == 0f)) &&
            (profileId == "none" || profileAmount == 0f) && vibrance == 0f &&
            localMasks.none { it.enabled && it.hasAdjustments() }
    }

    fun hasFastMatrixWithOverlayOnly(): Boolean {
        return highlights == 0f && shadows == 0f &&
            !hdrMode && toneCurve.isIdentity() && hslMix.values.all { it.isIdentity() } &&
            colorGrading.isIdentity() && blurAmount == 0f &&
            texture == 0f && clarity == 0f && dehaze == 0f &&
            sharpening == 0f && noiseReduction == 0f &&
            !removeChromaticAberration &&
            (!enableLensCorrections || (lensDistortion == 0f && lensVignette == 0f)) &&
            (profileId == "none" || profileAmount == 0f) && vibrance == 0f &&
            localMasks.none { it.enabled && it.hasAdjustments() }
    }
}

// === CAPCUT / INSHOT SHAPE MASK + PIXELLAB BEZIER MASK ===
enum class ShapeMaskType(val label: String) {
    NONE("None"),
    SPLIT("Split"),
    MIRROR("Mirror"),
    CIRCLE("Circle"),
    RECTANGLE("Rect"),
    PILL("Pill"),
    TRIANGLE("Triangle"),
    DIAMOND("Diamond"),
    HEXAGON("Hexagon"),
    OCTAGON("Octagon"),
    ARCH("Arch"),
    SHIELD("Shield"),
    DROP("Drop"),
    HEART("Heart"),
    STAR("Star")
}

@Immutable
data class ShapeMaskConfig(
    val type: ShapeMaskType = ShapeMaskType.NONE,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val width: Float = 0.76f,
    val height: Float = 0.76f,
    val rotation: Float = 0f,
    val feather: Float = 0.14f,
    val cornerRadius: Float = 0.15f,
    val invert: Boolean = false
)

@Immutable
data class BezierMaskConfig(
    val enabled: Boolean = false,
    val points: List<StrokePoint> = listOf(
        StrokePoint(0.2f, 0.2f),
        StrokePoint(0.8f, 0.2f),
        StrokePoint(0.8f, 0.8f),
        StrokePoint(0.2f, 0.8f)
    ),
    val isClosed: Boolean = true,
    val invert: Boolean = false,
    val feather: Float = 0.04f
)

@Immutable
data class RasterMaskConfig(
    val enabled: Boolean = false,
    val maskPath: String? = null,
    val invert: Boolean = false,
    val version: Int = 0
)

enum class ShapeType(val displayName: String) {
    RECTANGLE("Rectangle"),
    ROUNDED_RECT("Rounded"),
    CIRCLE("Circle"),
    SEMI_CIRCLE("Half Circle"),
    QUARTER_CIRCLE("Quarter"),
    TRIANGLE("Triangle"),
    RIGHT_TRIANGLE("Right Tri"),
    DIAMOND("Diamond"),
    PENTAGON("Pentagon"),
    HEXAGON("Hexagon"),
    OCTAGON("Octagon"),
    TRAPEZOID("Trapezoid"),
    PARALLELOGRAM("Slant"),
    STAR("Star"),
    STAR_6("6-Star"),
    STARBURST("Burst"),
    HEART("Heart"),
    CROSS("Cross"),
    ARROW("Arrow"),
    DOUBLE_ARROW("2-Arrow"),
    SPEECH_BUBBLE("Bubble"),
    CRESCENT("Crescent"),
    ARCH("Arch"),
    SHIELD("Shield")
}

@Immutable
data class StrokePoint(
    val x: Float,
    val y: Float
)

@Immutable
data class DrawStroke(
    val points: List<StrokePoint>,
    val color: Int,
    val width: Float,
    val isEraser: Boolean = false,
    val smoothness: Float = 0.5f,
    val fillInside: Boolean = false,
    val isDashed: Boolean = false,
    val isNeon: Boolean = false,
    val neonRadius: Float = 12f
)

@Immutable
sealed interface CanvasBackground {
    @Immutable
    data class SolidColor(val color: Int) : CanvasBackground
    @Immutable
    data class Gradient(val config: GradientConfig) : CanvasBackground
    data object Transparent : CanvasBackground
    @Immutable
    data class Image(val imagePath: String) : CanvasBackground
}

@Immutable
data class GlobalEffects(
    val proAdjustments: ProAdjustments = ProAdjustments(),
    val vignetteEnabled: Boolean = false,
    val vignetteIntensity: Float = 0.45f,
    val vignetteRadius: Float = 0.72f,
    val vignetteFeather: Float = 50f,
    val noiseEnabled: Boolean = false,
    val noiseIntensity: Float = 0.18f,
    val noiseSize: Float = 25f,
    val stripesEnabled: Boolean = false,
    val stripesIntensity: Float = 0.20f,
    val stripesSpacing: Float = 14f,
    val stripesAngle: Float = 0f,
    val canvasRotation: Float = 0f,
    val blurEnabled: Boolean = false,
    val blurType: PhotoshopFilterType = PhotoshopFilterType.GAUSSIAN_BLUR,
    val blurRadius: Float = 24f,
    val blurSecondary: Float = 100f,
    val blurAngle: Float = 0f,
    val blurCenterX: Float = 50f,
    val blurCenterY: Float = 50f,
    val blurRadialZoom: Boolean = true,
    val glassEnabled: Boolean = false,
    val glassType: PhotoshopFilterType = PhotoshopFilterType.LIQUID_GLASS,
    val glassRefraction: Float = 58f,
    val glassFrost: Float = 18f,
    val glassGloss: Float = 58f,
    val glassDispersion: Float = 28f,
    val glassTintColor: Int = 0xFFFFFFFF.toInt(),
    val glassTintOpacity: Float = 16f,
    val glassScale: Float = 36f,
    val glassAngle: Float = 0f,
    val glowEnabled: Boolean = false,
    val glowRadius: Float = 32f,
    val glowIntensity: Float = 55f,
    val chromaticEnabled: Boolean = false,
    val chromaticShift: Float = 18f,
    val chromaticAngle: Float = 15f,
    val filterBrushEnabled: Boolean = false,
    val filterBrushMaskPath: String? = null,
    val filterBrushMaskVersion: Int = 0
)

@Immutable
sealed interface SelectedGuide {
    data class Vertical(val index: Int) : SelectedGuide
    data class Horizontal(val index: Int) : SelectedGuide
}

@Immutable
sealed interface SelectedRulerGuide {
    data class Vertical(val index: Int) : SelectedRulerGuide
    data class Horizontal(val index: Int) : SelectedRulerGuide
}

@Immutable
data class GridConfig(
    val horizontalCount: Int = 3,
    val verticalCount: Int = 3,
    val horizontalGuides: List<Float> = listOf(0.25f, 0.5f, 0.75f),
    val verticalGuides: List<Float> = listOf(0.25f, 0.5f, 0.75f),
    val isMagnetSnapEnabled: Boolean = false,
    val showPrintBleed: Boolean = false,
    val isHapticSnapEnabled: Boolean = true,
    val facingPagesEnabled: Boolean = false,
    val pageColumnCount: Int = 1,
    val pageColumnGutterPx: Float = 24f,
    val marginTopMm: Float = 5f,
    val marginBottomMm: Float = 5f,
    val marginInsideMm: Float = 5f,
    val marginOutsideMm: Float = 5f,
    val bleedTopMm: Float = 3f,
    val bleedBottomMm: Float = 3f,
    val bleedLeftMm: Float = 3f,
    val bleedRightMm: Float = 3f,
    val slugTopMm: Float = 0f,
    val slugBottomMm: Float = 0f,
    val slugLeftMm: Float = 0f,
    val slugRightMm: Float = 0f
)

enum class PerspectiveMode(val label: String) {
    FREE_DISTORT("Free Distort"),
    PERSPECTIVE("Perspective"),
    SKEW("Skew"),
    FREE_WARP("Free Warp")
}

@Immutable
data class PerspectiveConfig(
    val enabled: Boolean = false,
    val tlX: Float = 0f,
    val tlY: Float = 0f,
    val trX: Float = 1f,
    val trY: Float = 0f,
    val brX: Float = 1f,
    val brY: Float = 1f,
    val blX: Float = 0f,
    val blY: Float = 1f,
    val mode: PerspectiveMode = PerspectiveMode.FREE_DISTORT,
    val meshPoints: List<Float> = emptyList()
) {
    fun isIdentity(): Boolean =
        kotlin.math.abs(tlX) < 0.002f && kotlin.math.abs(tlY) < 0.002f &&
            kotlin.math.abs(trX - 1f) < 0.002f && kotlin.math.abs(trY) < 0.002f &&
            kotlin.math.abs(brX - 1f) < 0.002f && kotlin.math.abs(brY - 1f) < 0.002f &&
            kotlin.math.abs(blX) < 0.002f && kotlin.math.abs(blY - 1f) < 0.002f &&
            meshPoints.isEmpty()

    fun resolvedMeshPoints(): List<Float> {
        if (meshPoints.size == 32) return meshPoints
        // Bilinearly interpolate 4 corners into a 4x4 vertex mesh (16 * 2 floats)
        val out = ArrayList<Float>(32)
        for (r in 0..3) {
            val v = r / 3f
            val lx = tlX + (blX - tlX) * v
            val ly = tlY + (blY - tlY) * v
            val rx = trX + (brX - trX) * v
            val ry = trY + (brY - trY) * v
            for (c in 0..3) {
                val u = c / 3f
                out.add(lx + (rx - lx) * u)
                out.add(ly + (ry - ly) * u)
            }
        }
        return out
    }
}

/** Shared PixelLab 3D extrusion & lighting configuration for Text, Shape, and Image layers. */
@Immutable
data class Layer3DConfig(
    val enabled: Boolean = false,
    val isOblique: Boolean = false,
    val depth: Float = 12f,
    val colorMode: Int = 0, // 0=Auto, 1=Color, 2=Gradient
    val color: Int = 0xFF1E293B.toInt(),
    val gradient: GradientConfig? = null,
    val darken: Float = 40f,
    val obliqueAngle: Float = 45f,
    val rotateX: Float = 0f,
    val rotateY: Float = 0f,
    val rotateZ: Float = 0f,
    val lightEnabled: Boolean = true,
    val lightAngle: Float = 45f,
    val lightIntensity: Float = 75f,
    val lightShadow: Float = 55f,
    val lightSpecular: Float = 35f
)

enum class LayerAnimationType(val label: String) {
    NONE("None"),
    FADE_IN("Fade In"),
    SLIDE_UP("Slide Up"),
    SLIDE_DOWN("Slide Down"),
    SLIDE_LEFT("Slide Left"),
    SLIDE_RIGHT("Slide Right"),
    POP_ZOOM("Pop Zoom")
}

enum class TextPathPreset(val label: String) {
    NONE("None"),
    WAVE("Wave"),
    ARCH("Arch"),
    VALLEY("Valley"),
    S_CURVE("S-Curve"),
    CIRCLE("Circle")
}

@Immutable
sealed interface CanvasLayer {
    val id: String
    val name: String
    val x: Float
    val y: Float
    val width: Float
    val height: Float
    val scaleX: Float
    val scaleY: Float
    val rotation: Float
    val opacity: Float
    val isVisible: Boolean
    val isLocked: Boolean
    val rotateX: Float
    val rotateY: Float
    val perspectiveX: Float
    val perspectiveY: Float
    val perspective: PerspectiveConfig
    val shadow: ShadowConfig
    val stroke: StrokeConfig
    val emboss: EmbossConfig
    val isClippedToBelow: Boolean
    val blendMode: LayerBlendMode
    val parentGroupId: String?
    val linkUrl: String?
    val clipPanX: Float get() = 0f
    val clipPanY: Float get() = 0f
    val clipZoom: Float get() = 1f
    val animEntrance: LayerAnimationType get() = LayerAnimationType.NONE
    val animDurationMs: Int get() = 600
    val animDelayMs: Int get() = 0

    fun withTransform(
        x: Float = this.x,
        y: Float = this.y,
        scaleX: Float = this.scaleX,
        scaleY: Float = this.scaleY,
        rotation: Float = this.rotation
    ): CanvasLayer

    fun withParentGroup(parentGroupId: String?): CanvasLayer

    fun withCommon(
        name: String = this.name,
        opacity: Float = this.opacity,
        isVisible: Boolean = this.isVisible,
        isLocked: Boolean = this.isLocked,
        rotateX: Float = this.rotateX,
        rotateY: Float = this.rotateY,
        perspectiveX: Float = this.perspectiveX,
        perspectiveY: Float = this.perspectiveY,
        perspective: PerspectiveConfig = this.perspective,
        shadow: ShadowConfig = this.shadow,
        stroke: StrokeConfig = this.stroke,
        emboss: EmbossConfig = this.emboss,
        isClippedToBelow: Boolean = this.isClippedToBelow,
        blendMode: LayerBlendMode = this.blendMode,
        linkUrl: String? = this.linkUrl
    ): CanvasLayer

    fun duplicateLayer(newId: String = UUID.randomUUID().toString()): CanvasLayer
}

enum class TextWrapMode(val label: String) {
    NONE("None"),
    JUMP_OBJECT("Jump"),
    BOUNDING_BOX("Square"),
    OBJECT_SHAPE("Tight"),
    INSIDE("Inside"),
    EDGE("Edge")
}

enum class WrapOutSide(val label: String) {
    BOTH("Both Sides"),
    LARGEST("Largest"),
    LEFT("Left"),
    RIGHT("Right")
}

enum class WrapOutContour(val label: String) {
    ALPHA("Tight PNG Alpha"),
    BOX("Bounding Box")
}

enum class WrapInShapeType(val label: String) {
    CIRCLE("Circle"),
    OVAL("Oval"),
    ROUNDED_RECT("Rounded"),
    DIAMOND("Diamond"),
    HEXAGON("Hexagon"),
    HEART("Heart"),
    ARCH("Arch"),
    STAR("Star"),
    SPEECH_BUBBLE("Bubble"),
    CUSTOM_LAYER("Pick Layer")
}

enum class TextListStyle(val label: String) {
    NONE("None"),
    BULLET("Bullet"),
    NUMBERED("Numbered")
}

@Immutable
data class ShapeInTextConfig(
    val enabled: Boolean = false,
    val text: String = "Tap Edit to type or paste your paragraph. Overflow text flows automatically into linked frames (1 -> 2 -> 3).",
    val fontKey: String = "system:sans-regular",
    val fontSize: Float = 26f,
    val color: Int = 0xFFFFFFFF.toInt(),
    val gradient: GradientConfig? = null,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val alignment: TextAlignMode = TextAlignMode.LEFT,
    val textDirection: TextDirectionMode = TextDirectionMode.AUTO,
    val lineSpacing: Float = 1.18f,
    val letterSpacing: Float = 0f,
    val innerPadding: Float = 18f,
    val showShape: Boolean = false,
    val fontSpans: List<TextFontSpan> = emptyList(),
    val colorSpans: List<TextColorSpan> = emptyList(),
    val shadow: ShadowConfig = ShadowConfig(),
    val stroke: StrokeConfig = StrokeConfig()
)

@Immutable
data class TextLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Text",
    override val x: Float = 540f,
    override val y: Float = 540f,
    override val width: Float = 680f,
    override val height: Float = 200f,
    override val scaleX: Float = 1f,
    override val scaleY: Float = 1f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val rotateX: Float = 0f,
    override val rotateY: Float = 0f,
    override val perspectiveX: Float = 0f,
    override val perspectiveY: Float = 0f,
    override val perspective: PerspectiveConfig = PerspectiveConfig(),
    override val shadow: ShadowConfig = ShadowConfig(),
    override val stroke: StrokeConfig = StrokeConfig(),
    override val emboss: EmbossConfig = EmbossConfig(),
    override val isClippedToBelow: Boolean = false,
    override val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    override val parentGroupId: String? = null,
    override val linkUrl: String? = null,
    val text: String = "New Text",
    val fontKey: String = "system:sans-bold",
    val fontSize: Float = 84f,
    val color: Int = 0xFFFFFFFF.toInt(),
    val gradient: GradientConfig? = null,
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val fontWeight: Int = 400,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val alignment: TextAlignMode = TextAlignMode.CENTER,
    val verticalAlignment: TextVerticalAlign = TextVerticalAlign.TOP,
    val textDirection: TextDirectionMode = TextDirectionMode.AUTO,
    val isVerticalText: Boolean = false,
    val kerningMode: KerningMode = KerningMode.METRICS,
    val kerningValue: Float = 0f,
    val autoLeading: Boolean = true,
    val horizontalScale: Float = 1f,
    val verticalScale: Float = 1f,
    val baselineShift: Float = 0f,
    val allCaps: Boolean = false,
    val smallCaps: Boolean = false,
    val isSuperscript: Boolean = false,
    val isSubscript: Boolean = false,
    val ligaturesEnabled: Boolean = true,
    val contextualAlternates: Boolean = false,
    val discretionaryLigatures: Boolean = false,
    val swashEnabled: Boolean = false,
    val stylisticAlternates: Boolean = false,
    val titlingAlternates: Boolean = false,
    val ordinalsEnabled: Boolean = false,
    val fractionsEnabled: Boolean = false,
    val fauxBold: Boolean = false,
    val fauxItalic: Boolean = false,
    val antiAliasMode: TextAntiAliasMode = TextAntiAliasMode.SMOOTH,
    val lineSpacing: Float = 1.15f,
    val letterSpacing: Float = 0f,
    val indentLeft: Float = 0f,
    val indentRight: Float = 0f,
    val indentFirstLine: Float = 0f,
    val spaceBefore: Float = 0f,
    val spaceAfter: Float = 0f,
    val hyphenate: Boolean = false,
    val hangingIndent: Float = 0f,
    val listStyle: TextListStyle = TextListStyle.NONE,
    val dropCapEnabled: Boolean = false,
    val dropCapLines: Int = 3,
    val dropCapChars: Int = 1,
    val dropCapGap: Float = 8f,
    val dropCapColor: Int? = null,
    val dropCapFontKey: String? = null,
    val textWrapOptIn: Boolean = true,
    val textWrapMargin: Float = 0f,
    val innerShadow: ShadowConfig = ShadowConfig(),
    val curveAngle: Float = 0f,
    val paddingH: Float = 12f,
    val paddingV: Float = 8f,
    val paddingLeft: Float = 16f,
    val paddingRight: Float = 16f,
    val paddingTop: Float = 8f,
    val paddingBottom: Float = 8f,
    val textBgColor: Int? = null,
    val textBgGradient: GradientConfig? = null,
    val textBgRadius: Float = 16f,
    val depth3d: Float = 0f,
    val is3dTextEnabled: Boolean = false,
    val is3dOblique: Boolean = false,
    val obliqueAngle3d: Float = 45f,
    val darken3d: Float = 40f,
    val color3dMode: Int = 0, // 0=Auto, 1=Color, 2=Gradient
    val color3d: Int = 0xFF1E293B.toInt(),
    val gradient3d: GradientConfig? = null,
    val rotate3dX: Float = 0f,
    val rotate3dY: Float = 0f,
    val rotate3dZ: Float = 0f,
    val light3dEnabled: Boolean = true,
    val light3dAngle: Float = 45f,
    val light3dIntensity: Float = 75f,
    val light3dShadow: Float = 55f,
    val light3dSpecular: Float = 35f,
    val shadow3dEnabled: Boolean = false,
    val shadow3dColor: Int = 0xFF000000.toInt(),
    val shadow3dOpacity: Float = 65f,
    val shadow3dBlur: Float = 12f,
    val shadow3dExpand: Float = 25f,
    val reflectionEnabled: Boolean = false,
    val reflectionOpacity: Float = 0.35f,
    val reflectionOffsetY: Float = 0f,
    val shapeMask: ShapeMaskConfig = ShapeMaskConfig(),
    val bezierMask: BezierMaskConfig = BezierMaskConfig(),
    val rasterMask: RasterMaskConfig = RasterMaskConfig(),
    val colorSpans: List<TextColorSpan> = emptyList(),
    val fontSpans: List<TextFontSpan> = emptyList(),
    val texturePath: String? = null,
    val textureScale: Float = 1f,
    val textureMaintainRatio: Boolean = true,
    val psFilter: PhotoshopFilterConfig = PhotoshopFilterConfig(),
    val adjustments: ProAdjustments = ProAdjustments(),
    val textPathPreset: TextPathPreset = TextPathPreset.NONE,
    val textPathIntensity: Float = 50f,
    val textPathOffset: Float = 0f,
    val autoFitBox: Boolean = false,
    // Dual Text Wrap (Wrap Out + Wrap In) & Magazine Multi-Column Area Text
    val wrapOutActive: Boolean = false,
    val wrapOutSide: WrapOutSide = WrapOutSide.BOTH,
    val wrapOutContour: WrapOutContour = WrapOutContour.ALPHA,
    val wrapInEnabled: Boolean = false,
    val wrapInShape: WrapInShapeType = WrapInShapeType.ROUNDED_RECT,
    val wrapInTargetLayerId: String? = null,
    val wrapInPadding: Float = 18f,
    val wrapInShowBorder: Boolean = false,
    val wrapInBorderColor: Int = 0xFFFFFFFF.toInt(),
    val wrapInBorderWidth: Float = 2.5f,
    val columnCount: Int = 1,
    val columnGap: Float = 24f,
    val columnDivider: Boolean = false,
    val balanceColumns: Boolean = false,
    val areaHeight: Float = 0f,
    val ignoreTextWrap: Boolean = false,
    val flowGroupId: String? = null,
    val flowOrder: Int = 0,
    override val clipPanX: Float = 0f,
    override val clipPanY: Float = 0f,
    override val clipZoom: Float = 1f,
    override val animEntrance: LayerAnimationType = LayerAnimationType.NONE,
    override val animDurationMs: Int = 600,
    override val animDelayMs: Int = 0
) : CanvasLayer {
    override fun withTransform(
        x: Float, y: Float, scaleX: Float, scaleY: Float, rotation: Float
    ): CanvasLayer = copy(x = x, y = y, scaleX = scaleX, scaleY = scaleY, rotation = rotation)

    override fun withParentGroup(parentGroupId: String?): CanvasLayer = copy(parentGroupId = parentGroupId)

    override fun withCommon(
        name: String, opacity: Float, isVisible: Boolean, isLocked: Boolean,
        rotateX: Float, rotateY: Float, perspectiveX: Float, perspectiveY: Float, perspective: PerspectiveConfig,
        shadow: ShadowConfig, stroke: StrokeConfig, emboss: EmbossConfig,
        isClippedToBelow: Boolean, blendMode: LayerBlendMode, linkUrl: String?
    ): CanvasLayer = copy(
        name = name, opacity = opacity, isVisible = isVisible, isLocked = isLocked,
        rotateX = rotateX, rotateY = rotateY, perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective,
        shadow = shadow, stroke = stroke, emboss = emboss,
        isClippedToBelow = isClippedToBelow, blendMode = blendMode, linkUrl = linkUrl
    )

    override fun duplicateLayer(newId: String): CanvasLayer = copy(
        id = newId, name = "$name Copy", x = x + 36f, y = y + 36f
    )

    fun toLayer3DConfig(): Layer3DConfig = Layer3DConfig(
        enabled = is3dTextEnabled,
        isOblique = is3dOblique,
        depth = depth3d,
        colorMode = color3dMode,
        color = color3d,
        gradient = gradient3d,
        darken = darken3d,
        obliqueAngle = obliqueAngle3d,
        rotateX = rotate3dX,
        rotateY = rotate3dY,
        rotateZ = rotate3dZ,
        lightEnabled = light3dEnabled,
        lightAngle = light3dAngle,
        lightIntensity = light3dIntensity,
        lightShadow = light3dShadow,
        lightSpecular = light3dSpecular
    )

    fun withLayer3DConfig(cfg: Layer3DConfig): TextLayer = copy(
        is3dTextEnabled = cfg.enabled,
        is3dOblique = cfg.isOblique,
        depth3d = cfg.depth,
        color3dMode = cfg.colorMode,
        color3d = cfg.color,
        gradient3d = cfg.gradient,
        darken3d = cfg.darken,
        obliqueAngle3d = cfg.obliqueAngle,
        rotate3dX = cfg.rotateX,
        rotate3dY = cfg.rotateY,
        rotate3dZ = cfg.rotateZ,
        light3dEnabled = cfg.lightEnabled,
        light3dAngle = cfg.lightAngle,
        light3dIntensity = cfg.lightIntensity,
        light3dShadow = cfg.lightShadow,
        light3dSpecular = cfg.lightSpecular
    )
}

@Immutable
data class ImageLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Image",
    override val x: Float = 540f,
    override val y: Float = 540f,
    override val width: Float = 520f,
    override val height: Float = 520f,
    override val scaleX: Float = 1f,
    override val scaleY: Float = 1f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val rotateX: Float = 0f,
    override val rotateY: Float = 0f,
    override val perspectiveX: Float = 0f,
    override val perspectiveY: Float = 0f,
    override val perspective: PerspectiveConfig = PerspectiveConfig(),
    override val shadow: ShadowConfig = ShadowConfig(),
    override val stroke: StrokeConfig = StrokeConfig(),
    override val emboss: EmbossConfig = EmbossConfig(),
    override val isClippedToBelow: Boolean = false,
    override val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    override val parentGroupId: String? = null,
    override val linkUrl: String? = null,
    val imagePath: String,
    val cropRect: NormalizedRect = NormalizedRect(),
    val cornerRadius: Float = 0f,
    val colorOverlay: Int? = null,
    val colorOverlayGradient: GradientConfig? = null,
    val colorOverlayAlpha: Float = 1f,
    val adjustments: ProAdjustments = ProAdjustments(),
    val innerShadow: ShadowConfig = ShadowConfig(),
    val eraseColorEnabled: Boolean = false,
    val eraseColorRules: List<EraseColorRule> = listOf(EraseColorRule()),
    val texturePath: String? = null,
    val textureScale: Float = 1f,
    val textureMaintainRatio: Boolean = true,
    val psFilter: PhotoshopFilterConfig = PhotoshopFilterConfig(),
    val layer3d: Layer3DConfig = Layer3DConfig(),
    val shapeMask: ShapeMaskConfig = ShapeMaskConfig(),
    val bezierMask: BezierMaskConfig = BezierMaskConfig(),
    val rasterMask: RasterMaskConfig = RasterMaskConfig(),
    val textWrapMode: TextWrapMode = TextWrapMode.NONE,
    val textWrapMargin: Float = 16f,
    val textWrapMarginL: Float = -999f,
    val textWrapMarginR: Float = -999f,
    val textWrapMarginT: Float = -999f,
    val textWrapMarginB: Float = -999f,
    val textWrapSide: WrapOutSide = WrapOutSide.BOTH,
    val textWrapEdgePoints: List<StrokePoint> = emptyList(),
    val inShapeText: ShapeInTextConfig = ShapeInTextConfig(),
    val flowGroupId: String? = null,
    val flowOrder: Int = 0,
    val eraserStrokes: List<DrawStroke> = emptyList(),
    override val clipPanX: Float = 0f,
    override val clipPanY: Float = 0f,
    override val clipZoom: Float = 1f,
    override val animEntrance: LayerAnimationType = LayerAnimationType.NONE,
    override val animDurationMs: Int = 600,
    override val animDelayMs: Int = 0
) : CanvasLayer {
    override fun withTransform(
        x: Float, y: Float, scaleX: Float, scaleY: Float, rotation: Float
    ): CanvasLayer = copy(x = x, y = y, scaleX = scaleX, scaleY = scaleY, rotation = rotation)

    override fun withParentGroup(parentGroupId: String?): CanvasLayer = copy(parentGroupId = parentGroupId)

    override fun withCommon(
        name: String, opacity: Float, isVisible: Boolean, isLocked: Boolean,
        rotateX: Float, rotateY: Float, perspectiveX: Float, perspectiveY: Float, perspective: PerspectiveConfig,
        shadow: ShadowConfig, stroke: StrokeConfig, emboss: EmbossConfig,
        isClippedToBelow: Boolean, blendMode: LayerBlendMode, linkUrl: String?
    ): CanvasLayer = copy(
        name = name, opacity = opacity, isVisible = isVisible, isLocked = isLocked,
        rotateX = rotateX, rotateY = rotateY, perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective,
        shadow = shadow, stroke = stroke, emboss = emboss,
        isClippedToBelow = isClippedToBelow, blendMode = blendMode, linkUrl = linkUrl
    )

    override fun duplicateLayer(newId: String): CanvasLayer = copy(
        id = newId, name = "$name Copy", x = x + 36f, y = y + 36f
    )
}

@Immutable
data class ShapeLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Shape",
    override val x: Float = 540f,
    override val y: Float = 540f,
    override val width: Float = 340f,
    override val height: Float = 340f,
    override val scaleX: Float = 1f,
    override val scaleY: Float = 1f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val rotateX: Float = 0f,
    override val rotateY: Float = 0f,
    override val perspectiveX: Float = 0f,
    override val perspectiveY: Float = 0f,
    override val perspective: PerspectiveConfig = PerspectiveConfig(),
    override val shadow: ShadowConfig = ShadowConfig(),
    override val stroke: StrokeConfig = StrokeConfig(),
    override val emboss: EmbossConfig = EmbossConfig(),
    override val isClippedToBelow: Boolean = false,
    override val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    override val parentGroupId: String? = null,
    override val linkUrl: String? = null,
    val shapeType: ShapeType = ShapeType.ROUNDED_RECT,
    val fillColor: Int = 0xFF2680EB.toInt(),
    val fillGradient: GradientConfig? = null,
    val fillOpacity: Float = 1f,
    val strokeOpacity: Float = 1f,
    val strokeBlurRadius: Float = 0f,
    val strokeGradient: GradientConfig? = null,
    val strokeCapMode: Int = 0,
    val cornerRadius: Float = 36f,
    val cornerRadiusPercent: Float? = null,
    val depth3d: Float = 0f,
    val innerShadow: ShadowConfig = ShadowConfig(),
    val texturePath: String? = null,
    val textureScale: Float = 1f,
    val textureMaintainRatio: Boolean = true,
    val psFilter: PhotoshopFilterConfig = PhotoshopFilterConfig(),
    val adjustments: ProAdjustments = ProAdjustments(),
    val layer3d: Layer3DConfig = Layer3DConfig(),
    val shapeMask: ShapeMaskConfig = ShapeMaskConfig(),
    val bezierMask: BezierMaskConfig = BezierMaskConfig(),
    val rasterMask: RasterMaskConfig = RasterMaskConfig(),
    val textWrapMode: TextWrapMode = TextWrapMode.NONE,
    val textWrapMargin: Float = 16f,
    val textWrapMarginL: Float = -999f,
    val textWrapMarginR: Float = -999f,
    val textWrapMarginT: Float = -999f,
    val textWrapMarginB: Float = -999f,
    val textWrapSide: WrapOutSide = WrapOutSide.BOTH,
    val textWrapEdgePoints: List<StrokePoint> = emptyList(),
    val inShapeText: ShapeInTextConfig = ShapeInTextConfig(),
    val flowGroupId: String? = null,
    val flowOrder: Int = 0,
    val colorOverlay: Int? = null,
    val colorOverlayGradient: GradientConfig? = null,
    val colorOverlayAlpha: Float = 1f,
    val eraseColorEnabled: Boolean = false,
    val eraseColorRules: List<EraseColorRule> = listOf(EraseColorRule()),
    val eraserStrokes: List<DrawStroke> = emptyList(),
    val cropRect: NormalizedRect = NormalizedRect(),
    override val clipPanX: Float = 0f,
    override val clipPanY: Float = 0f,
    override val clipZoom: Float = 1f,
    override val animEntrance: LayerAnimationType = LayerAnimationType.NONE,
    override val animDurationMs: Int = 600,
    override val animDelayMs: Int = 0
) : CanvasLayer {
    fun effectiveCornerRadiusPercent(): Float =
        cornerRadiusPercent?.coerceIn(0f, 100f)
            ?: ((cornerRadius / (minOf(width, height) / 2f).coerceAtLeast(1f)) * 100f).coerceIn(0f, 100f)

    fun effectiveCornerRadiusPx(): Float {
        val maxR = (minOf(width, height) / 2f).coerceAtLeast(0f)
        return if (cornerRadiusPercent != null) {
            maxR * (cornerRadiusPercent.coerceIn(0f, 100f) / 100f)
        } else {
            cornerRadius.coerceIn(0f, maxR)
        }
    }
    fun effectiveLayer3DConfig(): Layer3DConfig =
        if (layer3d.enabled || layer3d.depth != 12f || layer3d.rotateX != 0f || layer3d.rotateY != 0f || layer3d.rotateZ != 0f) {
            layer3d
        } else if (depth3d > 0.5f) {
            layer3d.copy(enabled = true, depth = depth3d)
        } else {
            layer3d
        }
    override fun withTransform(
        x: Float, y: Float, scaleX: Float, scaleY: Float, rotation: Float
    ): CanvasLayer = copy(x = x, y = y, scaleX = scaleX, scaleY = scaleY, rotation = rotation)

    override fun withParentGroup(parentGroupId: String?): CanvasLayer = copy(parentGroupId = parentGroupId)

    override fun withCommon(
        name: String, opacity: Float, isVisible: Boolean, isLocked: Boolean,
        rotateX: Float, rotateY: Float, perspectiveX: Float, perspectiveY: Float, perspective: PerspectiveConfig,
        shadow: ShadowConfig, stroke: StrokeConfig, emboss: EmbossConfig,
        isClippedToBelow: Boolean, blendMode: LayerBlendMode, linkUrl: String?
    ): CanvasLayer = copy(
        name = name, opacity = opacity, isVisible = isVisible, isLocked = isLocked,
        rotateX = rotateX, rotateY = rotateY, perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective,
        shadow = shadow, stroke = stroke, emboss = emboss,
        isClippedToBelow = isClippedToBelow, blendMode = blendMode, linkUrl = linkUrl
    )

    override fun duplicateLayer(newId: String): CanvasLayer = copy(
        id = newId, name = "$name Copy", x = x + 36f, y = y + 36f
    )
}

@Immutable
data class DrawingLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Drawing",
    override val x: Float = 540f,
    override val y: Float = 540f,
    override val width: Float = 1080f,
    override val height: Float = 1080f,
    override val scaleX: Float = 1f,
    override val scaleY: Float = 1f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val rotateX: Float = 0f,
    override val rotateY: Float = 0f,
    override val perspectiveX: Float = 0f,
    override val perspectiveY: Float = 0f,
    override val perspective: PerspectiveConfig = PerspectiveConfig(),
    override val shadow: ShadowConfig = ShadowConfig(),
    override val stroke: StrokeConfig = StrokeConfig(),
    override val emboss: EmbossConfig = EmbossConfig(),
    override val isClippedToBelow: Boolean = false,
    override val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    override val parentGroupId: String? = null,
    override val linkUrl: String? = null,
    val strokes: List<DrawStroke> = emptyList(),
    val colorOverlay: Int? = null,
    val colorOverlayGradient: GradientConfig? = null,
    val colorOverlayAlpha: Float = 1f,
    val adjustments: ProAdjustments = ProAdjustments(),
    val innerShadow: ShadowConfig = ShadowConfig(),
    val eraseColorEnabled: Boolean = false,
    val eraseColorRules: List<EraseColorRule> = listOf(EraseColorRule()),
    val eraserStrokes: List<DrawStroke> = emptyList(),
    val texturePath: String? = null,
    val textureScale: Float = 1f,
    val textureMaintainRatio: Boolean = true,
    val psFilter: PhotoshopFilterConfig = PhotoshopFilterConfig(),
    val layer3d: Layer3DConfig = Layer3DConfig(),
    val cropRect: NormalizedRect = NormalizedRect(),
    val shapeMask: ShapeMaskConfig = ShapeMaskConfig(),
    val bezierMask: BezierMaskConfig = BezierMaskConfig(),
    val rasterMask: RasterMaskConfig = RasterMaskConfig(),
    val textWrapMode: TextWrapMode = TextWrapMode.NONE,
    val textWrapMargin: Float = 16f,
    val textWrapMarginL: Float = -999f,
    val textWrapMarginR: Float = -999f,
    val textWrapMarginT: Float = -999f,
    val textWrapMarginB: Float = -999f,
    val textWrapSide: WrapOutSide = WrapOutSide.BOTH,
    val textWrapEdgePoints: List<StrokePoint> = emptyList(),
    val inShapeText: ShapeInTextConfig = ShapeInTextConfig(),
    val flowGroupId: String? = null,
    val flowOrder: Int = 0,
    override val clipPanX: Float = 0f,
    override val clipPanY: Float = 0f,
    override val clipZoom: Float = 1f,
    override val animEntrance: LayerAnimationType = LayerAnimationType.NONE,
    override val animDurationMs: Int = 600,
    override val animDelayMs: Int = 0
) : CanvasLayer {
    override fun withTransform(
        x: Float, y: Float, scaleX: Float, scaleY: Float, rotation: Float
    ): CanvasLayer = copy(x = x, y = y, scaleX = scaleX, scaleY = scaleY, rotation = rotation)

    override fun withParentGroup(parentGroupId: String?): CanvasLayer = copy(parentGroupId = parentGroupId)

    override fun withCommon(
        name: String, opacity: Float, isVisible: Boolean, isLocked: Boolean,
        rotateX: Float, rotateY: Float, perspectiveX: Float, perspectiveY: Float, perspective: PerspectiveConfig,
        shadow: ShadowConfig, stroke: StrokeConfig, emboss: EmbossConfig,
        isClippedToBelow: Boolean, blendMode: LayerBlendMode, linkUrl: String?
    ): CanvasLayer = copy(
        name = name, opacity = opacity, isVisible = isVisible, isLocked = isLocked,
        rotateX = rotateX, rotateY = rotateY, perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective,
        shadow = shadow, stroke = stroke, emboss = emboss,
        isClippedToBelow = isClippedToBelow, blendMode = blendMode, linkUrl = linkUrl
    )

    override fun duplicateLayer(newId: String): CanvasLayer = copy(
        id = newId, name = "$name Copy", x = x + 24f, y = y + 24f
    )
}

@Immutable
data class BezierNode(
    val x: Float,
    val y: Float,
    val c1x: Float = x,
    val c1y: Float = y,
    val c2x: Float = x,
    val c2y: Float = y,
    val isSmooth: Boolean = true
)

@Immutable
data class BezierLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Bezier",
    override val x: Float = 540f,
    override val y: Float = 540f,
    override val width: Float = 540f,
    override val height: Float = 540f,
    override val scaleX: Float = 1f,
    override val scaleY: Float = 1f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val rotateX: Float = 0f,
    override val rotateY: Float = 0f,
    override val perspectiveX: Float = 0f,
    override val perspectiveY: Float = 0f,
    override val perspective: PerspectiveConfig = PerspectiveConfig(),
    override val shadow: ShadowConfig = ShadowConfig(),
    override val stroke: StrokeConfig = StrokeConfig(enabled = true, color = 0xFFFFFFFF.toInt(), width = 6f),
    override val emboss: EmbossConfig = EmbossConfig(),
    override val isClippedToBelow: Boolean = false,
    override val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    override val parentGroupId: String? = null,
    override val linkUrl: String? = null,
    val nodes: List<BezierNode> = listOf(
        BezierNode(0.2f, 0.75f, 0.15f, 0.65f, 0.28f, 0.45f),
        BezierNode(0.5f, 0.25f, 0.35f, 0.25f, 0.65f, 0.25f),
        BezierNode(0.8f, 0.75f, 0.72f, 0.45f, 0.85f, 0.65f)
    ),
    val isClosed: Boolean = false,
    val fillColor: Int = 0xFF2680EB.toInt(),
    val fillGradient: GradientConfig? = null,
    val fillEnabled: Boolean = false,
    val textOnPathEnabled: Boolean = false,
    val pathText: String = "LumaLab Text Path",
    val pathFontKey: String = "system:sans-bold",
    val pathTextSize: Float = 42f,
    val pathTextColor: Int = 0xFFFFFFFF.toInt(),
    val pathLetterSpacing: Float = 0f,
    val pathHOffset: Float = 0f,
    val pathVOffset: Float = 0f,
    val pathReverse: Boolean = false,
    val pathRibbonWidth: Float = 0f,
    val pathTextBold: Boolean = true,
    val pathTextItalic: Boolean = false,
    val pathShowRibbon: Boolean = true,
    val pathRibbonColor: Int? = null,
    val pathTextInsideClosed: Boolean = false,
    val colorOverlay: Int? = null,
    val colorOverlayGradient: GradientConfig? = null,
    val colorOverlayAlpha: Float = 1f,
    val adjustments: ProAdjustments = ProAdjustments(),
    val innerShadow: ShadowConfig = ShadowConfig(),
    val eraseColorEnabled: Boolean = false,
    val eraseColorRules: List<EraseColorRule> = listOf(EraseColorRule()),
    val eraserStrokes: List<DrawStroke> = emptyList(),
    val texturePath: String? = null,
    val textureScale: Float = 1f,
    val textureMaintainRatio: Boolean = true,
    val psFilter: PhotoshopFilterConfig = PhotoshopFilterConfig(),
    val layer3d: Layer3DConfig = Layer3DConfig(),
    val cropRect: NormalizedRect = NormalizedRect(),
    val shapeMask: ShapeMaskConfig = ShapeMaskConfig(),
    val bezierMask: BezierMaskConfig = BezierMaskConfig(),
    val rasterMask: RasterMaskConfig = RasterMaskConfig(),
    val textWrapMode: TextWrapMode = TextWrapMode.NONE,
    val textWrapMargin: Float = 16f,
    val textWrapMarginL: Float = -999f,
    val textWrapMarginR: Float = -999f,
    val textWrapMarginT: Float = -999f,
    val textWrapMarginB: Float = -999f,
    val textWrapSide: WrapOutSide = WrapOutSide.BOTH,
    val textWrapEdgePoints: List<StrokePoint> = emptyList(),
    val inShapeText: ShapeInTextConfig = ShapeInTextConfig(),
    val flowGroupId: String? = null,
    val flowOrder: Int = 0,
    override val clipPanX: Float = 0f,
    override val clipPanY: Float = 0f,
    override val clipZoom: Float = 1f,
    override val animEntrance: LayerAnimationType = LayerAnimationType.NONE,
    override val animDurationMs: Int = 600,
    override val animDelayMs: Int = 0
) : CanvasLayer {
    override fun withTransform(
        x: Float, y: Float, scaleX: Float, scaleY: Float, rotation: Float
    ): CanvasLayer = copy(x = x, y = y, scaleX = scaleX, scaleY = scaleY, rotation = rotation)

    override fun withParentGroup(parentGroupId: String?): CanvasLayer = copy(parentGroupId = parentGroupId)

    override fun withCommon(
        name: String, opacity: Float, isVisible: Boolean, isLocked: Boolean,
        rotateX: Float, rotateY: Float, perspectiveX: Float, perspectiveY: Float, perspective: PerspectiveConfig,
        shadow: ShadowConfig, stroke: StrokeConfig, emboss: EmbossConfig,
        isClippedToBelow: Boolean, blendMode: LayerBlendMode, linkUrl: String?
    ): CanvasLayer = copy(
        name = name, opacity = opacity, isVisible = isVisible, isLocked = isLocked,
        rotateX = rotateX, rotateY = rotateY, perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective,
        shadow = shadow, stroke = stroke, emboss = emboss,
        isClippedToBelow = isClippedToBelow, blendMode = blendMode, linkUrl = linkUrl
    )

    override fun duplicateLayer(newId: String): CanvasLayer = copy(
        id = newId, name = "$name Copy", x = x + 32f, y = y + 32f
    )
}

enum class ArrowHeadStyle(val label: String) {
    TRIANGLE("Triangle"),
    STEALTH("Stealth"),
    OPEN("Open"),
    DIAMOND("Diamond"),
    CIRCLE("Circle"),
    NONE("None")
}

enum class ArrowTailStyle(val label: String) {
    NONE("Flat"),
    FEATHER("Feather"),
    CIRCLE("Circle"),
    DIAMOND("Diamond"),
    REVERSE_ARROW("Double")
}

@Immutable
data class ArrowLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Arrow",
    override val x: Float = 540f,
    override val y: Float = 540f,
    override val width: Float = 420f,
    override val height: Float = 180f,
    override val scaleX: Float = 1f,
    override val scaleY: Float = 1f,
    override val rotation: Float = -45f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val rotateX: Float = 0f,
    override val rotateY: Float = 0f,
    override val perspectiveX: Float = 0f,
    override val perspectiveY: Float = 0f,
    override val perspective: PerspectiveConfig = PerspectiveConfig(),
    override val shadow: ShadowConfig = ShadowConfig(),
    override val stroke: StrokeConfig = StrokeConfig(),
    override val emboss: EmbossConfig = EmbossConfig(),
    override val isClippedToBelow: Boolean = false,
    override val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    override val parentGroupId: String? = null,
    override val linkUrl: String? = null,
    val headStyle: ArrowHeadStyle = ArrowHeadStyle.TRIANGLE,
    val tailStyle: ArrowTailStyle = ArrowTailStyle.NONE,
    val headSize: Float = 68f,
    val shaftThickness: Float = 24f,
    val fillColor: Int = 0xFFFFFFFF.toInt(),
    val fillGradient: GradientConfig? = null,
    val colorOverlay: Int? = null,
    val colorOverlayGradient: GradientConfig? = null,
    val colorOverlayAlpha: Float = 1f,
    val adjustments: ProAdjustments = ProAdjustments(),
    val innerShadow: ShadowConfig = ShadowConfig(),
    val eraseColorEnabled: Boolean = false,
    val eraseColorRules: List<EraseColorRule> = listOf(EraseColorRule()),
    val eraserStrokes: List<DrawStroke> = emptyList(),
    val texturePath: String? = null,
    val textureScale: Float = 1f,
    val textureMaintainRatio: Boolean = true,
    val psFilter: PhotoshopFilterConfig = PhotoshopFilterConfig(),
    val layer3d: Layer3DConfig = Layer3DConfig(),
    val cropRect: NormalizedRect = NormalizedRect(),
    val shapeMask: ShapeMaskConfig = ShapeMaskConfig(),
    val bezierMask: BezierMaskConfig = BezierMaskConfig(),
    val rasterMask: RasterMaskConfig = RasterMaskConfig(),
    val textWrapMode: TextWrapMode = TextWrapMode.NONE,
    val textWrapMargin: Float = 16f,
    val textWrapMarginL: Float = -999f,
    val textWrapMarginR: Float = -999f,
    val textWrapMarginT: Float = -999f,
    val textWrapMarginB: Float = -999f,
    val textWrapSide: WrapOutSide = WrapOutSide.BOTH,
    val textWrapEdgePoints: List<StrokePoint> = emptyList(),
    val inShapeText: ShapeInTextConfig = ShapeInTextConfig(),
    val flowGroupId: String? = null,
    val flowOrder: Int = 0,
    override val clipPanX: Float = 0f,
    override val clipPanY: Float = 0f,
    override val clipZoom: Float = 1f,
    override val animEntrance: LayerAnimationType = LayerAnimationType.NONE,
    override val animDurationMs: Int = 600,
    override val animDelayMs: Int = 0
) : CanvasLayer {
    override fun withTransform(
        x: Float, y: Float, scaleX: Float, scaleY: Float, rotation: Float
    ): CanvasLayer = copy(x = x, y = y, scaleX = scaleX, scaleY = scaleY, rotation = rotation)

    override fun withParentGroup(parentGroupId: String?): CanvasLayer = copy(parentGroupId = parentGroupId)

    override fun withCommon(
        name: String, opacity: Float, isVisible: Boolean, isLocked: Boolean,
        rotateX: Float, rotateY: Float, perspectiveX: Float, perspectiveY: Float, perspective: PerspectiveConfig,
        shadow: ShadowConfig, stroke: StrokeConfig, emboss: EmbossConfig,
        isClippedToBelow: Boolean, blendMode: LayerBlendMode, linkUrl: String?
    ): CanvasLayer = copy(
        name = name, opacity = opacity, isVisible = isVisible, isLocked = isLocked,
        rotateX = rotateX, rotateY = rotateY, perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective,
        shadow = shadow, stroke = stroke, emboss = emboss,
        isClippedToBelow = isClippedToBelow, blendMode = blendMode, linkUrl = linkUrl
    )

    override fun duplicateLayer(newId: String): CanvasLayer = copy(
        id = newId, name = "$name Copy", x = x + 32f, y = y + 32f
    )
}

enum class VectorizeMode(val label: String) {
    COLOR_VECTOR("Color Vector"),
    LOGO_BW("Logo B&W"),
    SILHOUETTE("Silhouette"),
    LINE_ART("Line Art")
}

@Immutable
data class VectorPathItem(
    val svgPathData: String,
    val fillColor: Int,
    val strokeColor: Int? = null,
    val strokeWidth: Float = 0f,
    val useEvenOdd: Boolean = true
)

@Immutable
data class VectorLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Vector",
    override val x: Float = 540f,
    override val y: Float = 540f,
    override val width: Float = 520f,
    override val height: Float = 520f,
    override val scaleX: Float = 1f,
    override val scaleY: Float = 1f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val rotateX: Float = 0f,
    override val rotateY: Float = 0f,
    override val perspectiveX: Float = 0f,
    override val perspectiveY: Float = 0f,
    override val perspective: PerspectiveConfig = PerspectiveConfig(),
    override val shadow: ShadowConfig = ShadowConfig(),
    override val stroke: StrokeConfig = StrokeConfig(),
    override val emboss: EmbossConfig = EmbossConfig(),
    override val isClippedToBelow: Boolean = false,
    override val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    override val parentGroupId: String? = null,
    override val linkUrl: String? = null,
    val paths: List<VectorPathItem> = emptyList(),
    val sourceWidth: Float = 520f,
    val sourceHeight: Float = 520f,
    val fillColorOverride: Int? = null,
    val shapeMask: ShapeMaskConfig = ShapeMaskConfig(),
    val bezierMask: BezierMaskConfig = BezierMaskConfig(),
    val rasterMask: RasterMaskConfig = RasterMaskConfig(),
    val textWrapMode: TextWrapMode = TextWrapMode.NONE,
    val textWrapMargin: Float = 16f,
    val textWrapMarginL: Float = -999f,
    val textWrapMarginR: Float = -999f,
    val textWrapMarginT: Float = -999f,
    val textWrapMarginB: Float = -999f,
    val textWrapSide: WrapOutSide = WrapOutSide.BOTH,
    val textWrapEdgePoints: List<StrokePoint> = emptyList(),
    val inShapeText: ShapeInTextConfig = ShapeInTextConfig(),
    val flowGroupId: String? = null,
    val flowOrder: Int = 0,
    val colorOverlay: Int? = null,
    val colorOverlayGradient: GradientConfig? = null,
    val colorOverlayAlpha: Float = 1f,
    val adjustments: ProAdjustments = ProAdjustments(),
    val innerShadow: ShadowConfig = ShadowConfig(),
    val eraseColorEnabled: Boolean = false,
    val eraseColorRules: List<EraseColorRule> = listOf(EraseColorRule()),
    val eraserStrokes: List<DrawStroke> = emptyList(),
    val texturePath: String? = null,
    val textureScale: Float = 1f,
    val textureMaintainRatio: Boolean = true,
    val psFilter: PhotoshopFilterConfig = PhotoshopFilterConfig(),
    val layer3d: Layer3DConfig = Layer3DConfig(),
    val cropRect: NormalizedRect = NormalizedRect(),
    override val clipPanX: Float = 0f,
    override val clipPanY: Float = 0f,
    override val clipZoom: Float = 1f,
    override val animEntrance: LayerAnimationType = LayerAnimationType.NONE,
    override val animDurationMs: Int = 600,
    override val animDelayMs: Int = 0
) : CanvasLayer {
    override fun withTransform(
        x: Float, y: Float, scaleX: Float, scaleY: Float, rotation: Float
    ): CanvasLayer = copy(x = x, y = y, scaleX = scaleX, scaleY = scaleY, rotation = rotation)

    override fun withParentGroup(parentGroupId: String?): CanvasLayer = copy(parentGroupId = parentGroupId)

    override fun withCommon(
        name: String, opacity: Float, isVisible: Boolean, isLocked: Boolean,
        rotateX: Float, rotateY: Float, perspectiveX: Float, perspectiveY: Float, perspective: PerspectiveConfig,
        shadow: ShadowConfig, stroke: StrokeConfig, emboss: EmbossConfig,
        isClippedToBelow: Boolean, blendMode: LayerBlendMode, linkUrl: String?
    ): CanvasLayer = copy(
        name = name, opacity = opacity, isVisible = isVisible, isLocked = isLocked,
        rotateX = rotateX, rotateY = rotateY, perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective,
        shadow = shadow, stroke = stroke, emboss = emboss,
        isClippedToBelow = isClippedToBelow, blendMode = blendMode, linkUrl = linkUrl
    )

    override fun duplicateLayer(newId: String): CanvasLayer = copy(
        id = newId, name = "$name Copy", x = x + 32f, y = y + 32f
    )
}

/** Photoshop-style collapsible, nestable Layer Group (Folder). */
@Immutable
data class GroupLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Group 1",
    override val x: Float = 540f,
    override val y: Float = 540f,
    override val width: Float = 100f,
    override val height: Float = 100f,
    override val scaleX: Float = 1f,
    override val scaleY: Float = 1f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val rotateX: Float = 0f,
    override val rotateY: Float = 0f,
    override val perspectiveX: Float = 0f,
    override val perspectiveY: Float = 0f,
    override val perspective: PerspectiveConfig = PerspectiveConfig(),
    override val shadow: ShadowConfig = ShadowConfig(),
    override val stroke: StrokeConfig = StrokeConfig(),
    override val emboss: EmbossConfig = EmbossConfig(),
    override val isClippedToBelow: Boolean = false,
    override val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    override val parentGroupId: String? = null,
    override val linkUrl: String? = null,
    val isExpanded: Boolean = true,
    val colorOverlay: Int? = null,
    val colorOverlayGradient: GradientConfig? = null,
    val colorOverlayAlpha: Float = 1f,
    val adjustments: ProAdjustments = ProAdjustments(),
    val innerShadow: ShadowConfig = ShadowConfig(),
    val eraseColorEnabled: Boolean = false,
    val eraseColorRules: List<EraseColorRule> = listOf(EraseColorRule()),
    val eraserStrokes: List<DrawStroke> = emptyList(),
    val texturePath: String? = null,
    val textureScale: Float = 1f,
    val textureMaintainRatio: Boolean = true,
    val psFilter: PhotoshopFilterConfig = PhotoshopFilterConfig(),
    val layer3d: Layer3DConfig = Layer3DConfig(),
    val cropRect: NormalizedRect = NormalizedRect(),
    override val clipPanX: Float = 0f,
    override val clipPanY: Float = 0f,
    override val clipZoom: Float = 1f,
    override val animEntrance: LayerAnimationType = LayerAnimationType.NONE,
    override val animDurationMs: Int = 600,
    override val animDelayMs: Int = 0
) : CanvasLayer {
    override fun withTransform(
        x: Float, y: Float, scaleX: Float, scaleY: Float, rotation: Float
    ): CanvasLayer = copy(x = x, y = y, scaleX = scaleX, scaleY = scaleY, rotation = rotation)

    override fun withParentGroup(parentGroupId: String?): CanvasLayer = copy(parentGroupId = parentGroupId)

    override fun withCommon(
        name: String, opacity: Float, isVisible: Boolean, isLocked: Boolean,
        rotateX: Float, rotateY: Float, perspectiveX: Float, perspectiveY: Float, perspective: PerspectiveConfig,
        shadow: ShadowConfig, stroke: StrokeConfig, emboss: EmbossConfig,
        isClippedToBelow: Boolean, blendMode: LayerBlendMode, linkUrl: String?
    ): CanvasLayer = copy(
        name = name, opacity = opacity, isVisible = isVisible, isLocked = isLocked,
        rotateX = rotateX, rotateY = rotateY, perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective,
        shadow = shadow, stroke = stroke, emboss = emboss,
        isClippedToBelow = isClippedToBelow, blendMode = blendMode, linkUrl = linkUrl
    )

    override fun duplicateLayer(newId: String): CanvasLayer = copy(
        id = newId, name = "$name Copy"
    )
}

@Immutable
data class PageState(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Page 1",
    val canvasWidth: Int = 1080,
    val canvasHeight: Int = 1080,
    val background: CanvasBackground = CanvasBackground.Gradient(
        GradientConfig(
            startColor = 0xFF101522.toInt(),
            endColor = 0xFF0A0C12.toInt(),
            type = GradientType.RADIAL,
            angleDegrees = 135f
        )
    ),
    val layers: List<CanvasLayer> = emptyList(),
    val selectedLayerId: String? = null,
    val globalEffects: GlobalEffects = GlobalEffects()
)

@Immutable
data class ProjectState(
    val projectId: String = UUID.randomUUID().toString(),
    val projectName: String = "Untitled LumaLab",
    val canvasWidth: Int = 1080,
    val canvasHeight: Int = 1080,
    val background: CanvasBackground = CanvasBackground.Gradient(
        GradientConfig(
            startColor = 0xFF101522.toInt(),
            endColor = 0xFF0A0C12.toInt(),
            type = GradientType.RADIAL,
            angleDegrees = 135f
        )
    ),
    val layers: List<CanvasLayer> = emptyList(),
    val selectedLayerId: String? = null,
    val globalEffects: GlobalEffects = GlobalEffects(),
    val pages: List<PageState> = emptyList(),
    val currentPageIndex: Int = 0
) {
    val selectedLayer: CanvasLayer?
        get() = layers.firstOrNull { it.id == selectedLayerId }

    fun resolvedPages(): List<PageState> {
        val active = PageState(
            id = pages.getOrNull(currentPageIndex)?.id ?: "page_0",
            name = pages.getOrNull(currentPageIndex)?.name ?: "Page ${currentPageIndex + 1}",
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            background = background,
            layers = layers,
            selectedLayerId = selectedLayerId,
            globalEffects = globalEffects
        )
        if (pages.isEmpty()) return listOf(active)
        val idx = currentPageIndex.coerceIn(0, pages.lastIndex)
        return pages.mapIndexed { i, p -> if (i == idx) active else p }
    }

    fun withSyncedActivePage(): ProjectState {
        if (pages.isEmpty()) return copy(currentPageIndex = 0)
        val synced = resolvedPages()
        val idx = currentPageIndex.coerceIn(0, synced.lastIndex)
        val active = synced[idx]
        return copy(
            canvasWidth = active.canvasWidth,
            canvasHeight = active.canvasHeight,
            background = active.background,
            layers = active.layers,
            selectedLayerId = active.selectedLayerId,
            globalEffects = active.globalEffects,
            pages = synced,
            currentPageIndex = idx
        )
    }

    fun pageProjectState(pageIndex: Int): ProjectState {
        val all = resolvedPages()
        val idx = pageIndex.coerceIn(0, all.lastIndex)
        val p = all[idx]
        return copy(
            canvasWidth = p.canvasWidth,
            canvasHeight = p.canvasHeight,
            background = p.background,
            layers = p.layers,
            selectedLayerId = p.selectedLayerId,
            globalEffects = p.globalEffects,
            pages = all,
            currentPageIndex = idx
        )
    }
}

enum class ExportPageScope(val label: String) {
    ALL_PAGES("All Pages"),
    CURRENT_PAGE("Current Page Only"),
    CUSTOM_RANGE("Custom Range")
}

enum class CanvasSizePreset(val title: String, val width: Int, val height: Int) {
    SQUARE("Square 1:1", 1080, 1080),
    YOUTUBE("YouTube 16:9", 1920, 1080),
    INSTAGRAM("Instagram 4:5", 1080, 1350),
    POSTER("Poster 3:4", 1200, 1600),
    STORY("Story 9:16", 1080, 1920)
}

enum class ExportCategory(val label: String) {
    IMAGE("Image"),
    VECTOR_PRINT("Vector & Print"),
    PROJECT_LAYERS("Project & Layers")
}

enum class ExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val category: ExportCategory
) {
    PNG("PNG", "png", "image/png", ExportCategory.IMAGE),
    JPEG("JPG", "jpg", "image/jpeg", ExportCategory.IMAGE),
    WEBP("WEBP", "webp", "image/webp", ExportCategory.IMAGE),
    BMP("BMP", "bmp", "image/bmp", ExportCategory.IMAGE),
    TIFF("TIFF", "tiff", "image/tiff", ExportCategory.IMAGE),
    GIF("GIF", "gif", "image/gif", ExportCategory.IMAGE),
    ICO("ICO", "ico", "image/x-icon", ExportCategory.IMAGE),
    TGA("TGA", "tga", "image/x-tga", ExportCategory.IMAGE),
    HEIF("HEIF", "heif", "image/heif", ExportCategory.IMAGE),

    PDF("PDF", "pdf", "application/pdf", ExportCategory.VECTOR_PRINT),
    CMYK_PDF("PDF (CMYK)", "pdf", "application/pdf", ExportCategory.VECTOR_PRINT),
    SVG("SVG", "svg", "image/svg+xml", ExportCategory.VECTOR_PRINT),
    EPS("EPS", "eps", "application/postscript", ExportCategory.VECTOR_PRINT),
    AI("AI", "ai", "application/postscript", ExportCategory.VECTOR_PRINT),

    LLP("LLP", "llp", "application/octet-stream", ExportCategory.PROJECT_LAYERS),
    LUMA("LUMA", "luma", "application/octet-stream", ExportCategory.PROJECT_LAYERS),
    PSD("PSD", "psd", "image/vnd.adobe.photoshop", ExportCategory.PROJECT_LAYERS),
    PSB("PSB", "psb", "image/vnd.adobe.psb", ExportCategory.PROJECT_LAYERS),
    PPTX("PPTX", "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", ExportCategory.PROJECT_LAYERS),
    DOCX("DOCX", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", ExportCategory.PROJECT_LAYERS),
    PLP("PLP", "plp", "application/zip", ExportCategory.PROJECT_LAYERS),
    PST("PST", "pst", "application/zip", ExportCategory.PROJECT_LAYERS),
    ZIP("ZIP", "zip", "application/zip", ExportCategory.PROJECT_LAYERS)
}

enum class ExportQuality(val label: String, val scale: Float, val targetLongEdge: Int? = null) {
    LOW("Low (0.5x)", 0.5f),
    DEFAULT("Default (1x)", 1f),
    HIGH("High (1.5x)", 1.5f),
    QHD_2K("2K (2048px)", 1f, 2048),
    UHD_4K("4K (4096px)", 1f, 4096),
    UHD_6K("6K (6144px)", 1f, 6144),
    ULTRA_4X("Ultra 4x", 4f, 8192),
    UHD_8K("8K UHD (7680px)", 1f, 7680),
    CUSTOM("Custom", 1f)
}

object FontCategories {
    val LANGUAGES = listOf("All", "Malayalam", "English", "Arabic", "Urdu", "Hindi", "Other")
    val STYLES = listOf(
        "All",
        "Typography",
        "Calligraphy",
        "Bold / Display",
        "Handwritten / Script",
        "Serif",
        "Sans-Serif",
        "Texture / Grunge",
        "Image / Decorative / Outline",
        "Classic / Regular"
    )
}

@Immutable
data class FontEntry(
    val key: String,
    val displayName: String,
    val isCustom: Boolean = false,
    val folderGroup: String = "Built-in",
    val formatLabel: String = "",
    val folderSubtitle: String = "",
    val languageCategory: String = "Other",
    val styleCategory: String = "Classic / Regular",
    val lastModifiedMs: Long = 0L,
    val fileSizeBytes: Long = 0L
)

enum class ProjectSource(val shortTag: String, val label: String) {
    LUMALAB("LL", "LumaLab"),
    PIXELLAB("PL", "PixelLab"),
    PHOTOSHOP("PS", "Photoshop"),
    ILLUSTRATOR("AI", "Illustrator"),
    VECTOR("SVG", "Vector")
}

@Immutable
data class SavedProjectMeta(
    val fileName: String,
    val projectName: String,
    val updatedAtMs: Long,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val layerCount: Int,
    val thumbPath: String? = null,
    val isExternalPlab: Boolean = false,
    val source: ProjectSource = ProjectSource.LUMALAB,
    val sourcePath: String? = null,
    val formattedDate: String = ""
) {
    val path: String get() = sourcePath ?: fileName
}

@Immutable
data class StickerPreset(
    val id: String,
    val label: String,
    val shapeType: ShapeType,
    val primaryColor: Int,
    val secondaryColor: Int,
    val strokeColor: Int = 0xFFFFFFFF.toInt(),
    val strokeWidth: Float = 0f
)

object LayerGroupUtils {
    fun isEffectivelyVisible(layer: CanvasLayer, byId: Map<String, CanvasLayer>): Boolean {
        if (!layer.isVisible) return false
        var cur = layer.parentGroupId
        val visited = HashSet<String>()
        while (cur != null && visited.add(cur)) {
            val parent = byId[cur] ?: break
            if (!parent.isVisible) return false
            cur = parent.parentGroupId
        }
        return true
    }

    fun isEffectivelyLocked(layer: CanvasLayer, byId: Map<String, CanvasLayer>): Boolean {
        if (layer.isLocked) return true
        var cur = layer.parentGroupId
        val visited = HashSet<String>()
        while (cur != null && visited.add(cur)) {
            val parent = byId[cur] ?: break
            if (parent.isLocked) return true
            cur = parent.parentGroupId
        }
        return false
    }

    fun effectiveOpacity(layer: CanvasLayer, byId: Map<String, CanvasLayer>): Float {
        var op = layer.opacity.coerceIn(0f, 1f)
        var cur = layer.parentGroupId
        val visited = HashSet<String>()
        while (cur != null && visited.add(cur)) {
            val parent = byId[cur] ?: break
            op *= parent.opacity.coerceIn(0f, 1f)
            cur = parent.parentGroupId
        }
        return op
    }

    fun nestingDepth(layer: CanvasLayer, byId: Map<String, CanvasLayer>): Int {
        var depth = 0
        var cur = layer.parentGroupId
        val visited = HashSet<String>()
        while (cur != null && visited.add(cur) && depth < 12) {
            if (byId[cur] == null) break
            depth++
            cur = byId[cur]?.parentGroupId
        }
        return depth
    }

    fun isHiddenByCollapsedAncestor(layer: CanvasLayer, byId: Map<String, CanvasLayer>): Boolean {
        var cur = layer.parentGroupId
        val visited = HashSet<String>()
        while (cur != null && visited.add(cur)) {
            val parent = byId[cur] as? GroupLayer ?: break
            if (!parent.isExpanded) return true
            cur = parent.parentGroupId
        }
        return false
    }

    fun collectDescendantIds(groupId: String, layers: List<CanvasLayer>): Set<String> {
        val result = LinkedHashSet<String>()
        var added = true
        while (added) {
            added = false
            for (l in layers) {
                val p = l.parentGroupId
                if (p != null && (p == groupId || p in result) && l.id !in result) {
                    result.add(l.id)
                    added = true
                }
            }
        }
        return result
    }
}
