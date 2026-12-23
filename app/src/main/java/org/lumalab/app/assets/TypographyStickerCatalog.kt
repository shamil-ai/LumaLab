package org.lumalab.app.assets

import androidx.compose.runtime.Immutable
import org.lumalab.app.model.GradientConfig
import org.lumalab.app.model.GradientType
import org.lumalab.app.model.StrokeConfig
import org.lumalab.app.model.VectorPathItem

enum class TypographyLanguageFilter(val label: String) {
    ALL("All"),
    ISLAMIC("Islamic"),
    ARABIC("Arabic"),
    MALAYALAM("മലയാളം"),
    ENGLISH("English"),
    HINDI("हिन्दी"),
    URDU("اردو")
}

@Immutable
data class TypographyStickerPreset(
    val id: String,
    val title: String,
    val language: TypographyLanguageFilter,
    val styleTag: String,
    val displayText: String,
    val keywords: String,
    val primaryColor: Int = 0xFFFFFFFF.toInt(),
    val gradient: GradientConfig? = null,
    val strokeColor: Int? = null,
    val bgColor: Int? = null,
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val letterSpacing: Float = 0f,
    val svgPaths: List<VectorPathItem> = emptyList()
)

object TypographyStickerCatalog {

    private fun goldGrad() = GradientConfig(
        startColor = 0xFFFDE68A.toInt(),
        endColor = 0xFFD97706.toInt(),
        type = GradientType.LINEAR,
        angleDegrees = 90f
    )

    private fun emeraldGrad() = GradientConfig(
        startColor = 0xFF6EE7B7.toInt(),
        endColor = 0xFF059669.toInt(),
        type = GradientType.LINEAR,
        angleDegrees = 90f
    )

    private fun royalGrad() = GradientConfig(
        startColor = 0xFF93C5FD.toInt(),
        endColor = 0xFF2563EB.toInt(),
        type = GradientType.LINEAR,
        angleDegrees = 45f
    )

    private fun sunsetGrad() = GradientConfig(
        startColor = 0xFFFDBA74.toInt(),
        endColor = 0xFFEF4444.toInt(),
        type = GradientType.LINEAR,
        angleDegrees = 45f
    )

    private fun t(
        id: String,
        title: String,
        lang: TypographyLanguageFilter,
        style: String,
        text: String,
        kw: String,
        color: Int = 0xFFFFFFFF.toInt(),
        grad: GradientConfig? = null,
        stroke: Int? = null,
        bg: Int? = null,
        bold: Boolean = true,
        italic: Boolean = false,
        ls: Float = 0f,
        svg: List<VectorPathItem> = emptyList()
    ) = TypographyStickerPreset(
        id = id,
        title = title,
        language = lang,
        styleTag = style,
        displayText = text,
        keywords = kw,
        primaryColor = color,
        gradient = grad,
        strokeColor = stroke,
        bgColor = bg,
        isBold = bold,
        isItalic = italic,
        letterSpacing = ls,
        svgPaths = svg
    )

    val presets: List<TypographyStickerPreset> by lazy {
        listOf(
            // ================= ISLAMIC & ARABIC CALLIGRAPHY (28) =================
            t("isl_bismillah_1", "Bismillah Thuluth", TypographyLanguageFilter.ISLAMIC, "Calligraphy",
                "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ", "bismillah thuluth diwani islamic arabic", 0xFFFDE68A.toInt(), goldGrad()),
            t("isl_bismillah_2", "Bismillah Minimal", TypographyLanguageFilter.ISLAMIC, "Minimal",
                "بِسْمِ اللَّه", "bismillah minimal arabic", 0xFFFFFFFF.toInt()),
            t("isl_mashallah", "Mashallah", TypographyLanguageFilter.ISLAMIC, "Calligraphy",
                "مَا شَاءَ اللَّهُ", "mashallah mashaallah blessing", 0xFFFDE68A.toInt(), goldGrad()),
            t("isl_alhamdulillah", "Alhamdulillah", TypographyLanguageFilter.ISLAMIC, "Calligraphy",
                "الْحَمْدُ لِلَّهِ", "alhamdulillah praise allah", 0xFF6EE7B7.toInt(), emeraldGrad()),
            t("isl_subhanallah", "Subhanallah", TypographyLanguageFilter.ISLAMIC, "Calligraphy",
                "سُبْحَانَ اللَّهِ", "subhanallah glory allah", 0xFF93C5FD.toInt(), royalGrad()),
            t("isl_inshallah", "Inshallah", TypographyLanguageFilter.ISLAMIC, "Modern",
                "إِنْ شَاءَ اللَّهُ", "inshallah arabic", 0xFFFFFFFF.toInt()),
            t("isl_jazakallah", "Jazakallah Khair", TypographyLanguageFilter.ISLAMIC, "Calligraphy",
                "جَزَاكَ اللَّهُ خَيْرًا", "jazakallah khair thank you", 0xFFFDE68A.toInt(), goldGrad()),
            t("isl_eid_mubarak_1", "Eid Mubarak Classic", TypographyLanguageFilter.ISLAMIC, "Festival",
                "عِيدٌ مُبَارَكٌ", "eid mubarak festival classic", 0xFFFDE68A.toInt(), goldGrad()),
            t("isl_eid_mubarak_2", "Eid Saeed", TypographyLanguageFilter.ISLAMIC, "Modern",
                "عِيدٌ سَعِيدٌ", "eid saeed happy eid", 0xFFFFFFFF.toInt(), sunsetGrad()),
            t("isl_eid_fitr", "Eid Al-Fitr", TypographyLanguageFilter.ISLAMIC, "Festival",
                "عِيدُ الْفِطْرِ الْمُبَارَكُ", "eid ul fitr ramadan", 0xFFFDE68A.toInt(), goldGrad()),
            t("isl_eid_adha", "Eid Al-Adha", TypographyLanguageFilter.ISLAMIC, "Festival",
                "عِيدُ الْأَضْحَى الْمُبَارَكُ", "eid ul adha bakrid", 0xFF6EE7B7.toInt(), emeraldGrad()),
            t("isl_ramadan", "Ramadan Kareem", TypographyLanguageFilter.ISLAMIC, "Calligraphy",
                "رَمَضَانُ كَرِيمٌ", "ramadan kareem fasting", 0xFFFDE68A.toInt(), goldGrad()),
            t("isl_ramadan_mubarak", "Ramadan Mubarak", TypographyLanguageFilter.ISLAMIC, "Festival",
                "رَمَضَانُ مُبَارَكٌ", "ramadan mubarak", 0xFFFFFFFF.toInt(), emeraldGrad()),
            t("isl_juma", "Jumua Mubarak", TypographyLanguageFilter.ISLAMIC, "Calligraphy",
                "جُمُعَةٌ مُبَارَكَةٌ", "juma jumua friday mubarak", 0xFF6EE7B7.toInt(), emeraldGrad()),
            t("isl_salam", "Assalamu Alaikum", TypographyLanguageFilter.ISLAMIC, "Greeting",
                "السَّلَامُ عَلَيْكُمْ", "assalamu alaikum salam greeting", 0xFFFFFFFF.toInt()),
            t("isl_barakallah", "Barakallahu Feek", TypographyLanguageFilter.ISLAMIC, "Blessing",
                "بَارَكَ اللَّهُ فِيكُمْ", "barakallahu feek blessing nikah", 0xFFFDE68A.toInt(), goldGrad()),
            t("isl_ya_allah", "Ya Allah", TypographyLanguageFilter.ISLAMIC, "Sacred",
                "يَا اللَّهُ", "ya allah calligraphy", 0xFFFDE68A.toInt(), goldGrad()),
            t("isl_muhammad", "Muhammad (SAW)", TypographyLanguageFilter.ISLAMIC, "Sacred",
                "مُحَمَّدٌ ﷺ", "muhammad saw prophet milad", 0xFF6EE7B7.toInt(), emeraldGrad()),
            t("isl_tawakkul", "Hasbunallah", TypographyLanguageFilter.ISLAMIC, "Calligraphy",
                "حَسْبُنَا اللَّهُ وَنِعْمَ الْوَكِيلُ", "hasbunallah dua", 0xFFFFFFFF.toInt()),
            t("isl_shahada_frame", "Shahada Emblem", TypographyLanguageFilter.ISLAMIC, "Frame",
                "لَا إِلَٰهَ إِلَّا اللَّهُ مُحَمَّدٌ رَسُولُ اللَّهِ", "shahada kalima frame", 0xFFFDE68A.toInt(), goldGrad(), stroke = 0xFF78350F.toInt()),
            t("isl_arch_vector", "Islamic Arch", TypographyLanguageFilter.ISLAMIC, "Ornament",
                "", "arch frame border islamic divider", 0xFFFDE68A.toInt(),
                svg = listOf(
                    VectorPathItem("M12 2L4 9v13h3v-9c0-3 2.2-5.5 5-7 2.8 1.5 5 4 5 7v9h3V9l-8-7zm0 3.2c1.8 1.3 3.2 3.1 3.6 5.2H8.4c.4-2.1 1.8-3.9 3.6-5.2z", 0xFFFBBF24.toInt(), useEvenOdd = true)
                )
            ),
            t("isl_corner_vector", "Arabesque Divider", TypographyLanguageFilter.ISLAMIC, "Ornament",
                "", "arabesque divider corner islamic frame", 0xFFFDE68A.toInt(),
                svg = listOf(
                    VectorPathItem("M2 12c4-4 6-4 10 0 4-4 6-4 10 0-4 4-6 4-10 0-4 4-6 4-10 0zm10-5l2 2-2 2-2-2 2-2zm0 8l2 2-2 2-2-2 2-2z", 0xFFFBBF24.toInt(), useEvenOdd = true)
                )
            ),
            t("isl_star8_vector", "Rub el Hizb Seal", TypographyLanguageFilter.ISLAMIC, "Ornament",
                "", "rub el hizb islamic star seal emblem", 0xFFFDE68A.toInt(),
                svg = listOf(
                    VectorPathItem("M5 5h14v14H5V5zm7-3.5L19.5 12 12 22.5 4.5 12 12 1.5zm0 5.5a5 5 0 1 0 0 10 5 5 0 0 0 0-10z", 0xFFFBBF24.toInt(), useEvenOdd = true)
                )
            ),

            // ================= ARABIC DISPLAY (8) =================
            t("ar_ahlan", "Ahlan Wa Sahlan", TypographyLanguageFilter.ARABIC, "Greeting",
                "أَهْلًا وَسَهْلًا", "ahlan wa sahlan welcome arabic", 0xFFFFFFFF.toInt()),
            t("ar_mabrook", "Mabrook", TypographyLanguageFilter.ARABIC, "Celebration",
                "أَلْفُ مَبْرُوك", "alf mabrook congratulations arabic", 0xFFFDE68A.toInt(), goldGrad()),
            t("ar_shukran", "Shukran", TypographyLanguageFilter.ARABIC, "Clean",
                "شُكْرًا جَزِيلًا", "shukran thank you arabic", 0xFF93C5FD.toInt(), royalGrad()),
            t("ar_takhfeed", "Special Offer AR", TypographyLanguageFilter.ARABIC, "Promo",
                "عَرْضٌ خَاصٌّ", "offer discount promo arabic", 0xFFFFFFFF.toInt(), sunsetGrad(), bg = 0xFFB91C1C.toInt()),
            t("ar_marhaba", "Marhaba", TypographyLanguageFilter.ARABIC, "Display",
                "مَرْحَبًا بِكُمْ", "marhaba welcome arabic", 0xFFFFFFFF.toInt()),
            t("ar_dawaa", "Invitation AR", TypographyLanguageFilter.ARABIC, "Event",
                "دَعْوَةٌ عَامَّةٌ", "invitation event arabic", 0xFFFDE68A.toInt(), goldGrad()),
            t("ar_iftitah", "Grand Opening AR", TypographyLanguageFilter.ARABIC, "Display",
                "اِفْتِتَاحٌ كَبِيرٌ", "grand opening arabic", 0xFFFFFFFF.toInt(), royalGrad()),
            t("ar_bismika", "Good Morning AR", TypographyLanguageFilter.ARABIC, "Modern",
                "صَبَاحُ الْخَيْرِ", "sabah al khair morning arabic", 0xFF6EE7B7.toInt()),

            // ================= MALAYALAM TYPOGRAPHY (25) =================
            t("ml_swagam", "സ്വാഗതം", TypographyLanguageFilter.MALAYALAM, "Display",
                "സ്വാഗതം", "swagam swagatham welcome malayalam", 0xFFFFFFFF.toInt(), goldGrad()),
            t("ml_hridya_swagam", "ഹൃദ്യമായ സ്വാഗതം", TypographyLanguageFilter.MALAYALAM, "Calligraphic",
                "ഹൃദ്യമായ സ്വാഗതം", "hridyamaya swagatham warm welcome malayalam", 0xFFFDE68A.toInt(), goldGrad()),
            t("ml_ashamsakal", "ആശംസകൾ", TypographyLanguageFilter.MALAYALAM, "Display",
                "ആശംസകൾ", "ashamsakal wishes greetings malayalam", 0xFFFFFFFF.toInt(), royalGrad()),
            t("ml_perunnal", "പെരുന്നാൾ ആശംസകൾ", TypographyLanguageFilter.MALAYALAM, "Festival",
                "പെരുന്നാൾ ആശംസകൾ", "perunnal eid wishes malayalam", 0xFFFDE68A.toInt(), goldGrad()),
            t("ml_onam", "ഓണാശംസകൾ", TypographyLanguageFilter.MALAYALAM, "Festival",
                "ഓണാശംസകൾ", "onam onashamsakal wishes malayalam", 0xFFFBBF24.toInt(), sunsetGrad()),
            t("ml_newyear", "നവവത്സരാശംസകൾ", TypographyLanguageFilter.MALAYALAM, "Festival",
                "നവവത്സരാശംസകൾ", "navavalsara new year wishes malayalam", 0xFF93C5FD.toInt(), royalGrad()),
            t("ml_vivaha", "വിവാഹ ആശംസകൾ", TypographyLanguageFilter.MALAYALAM, "Wedding",
                "വിവാഹ ആശംസകൾ", "vivaha wedding marriage wishes malayalam", 0xFFFDE68A.toInt(), goldGrad()),
            t("ml_pirannal", "പിറന്നാൾ ആശംസകൾ", TypographyLanguageFilter.MALAYALAM, "Birthday",
                "പിറന്നാൾ ആശംസകൾ", "pirannal birthday wishes malayalam", 0xFFFDBA74.toInt(), sunsetGrad()),
            t("ml_snehadaram", "സ്നേഹാദരം", TypographyLanguageFilter.MALAYALAM, "Honor",
                "സ്നേഹാദരം", "snehadaram honor respect malayalam", 0xFFFDE68A.toInt(), goldGrad()),
            t("ml_abhinandanam", "അഭിനന്ദനങ്ങൾ", TypographyLanguageFilter.MALAYALAM, "Display",
                "അഭിനന്ദനങ്ങൾ", "abhinandanangal congratulations malayalam", 0xFF6EE7B7.toInt(), emeraldGrad()),
            t("ml_prathyeka_offer", "പ്രത്യേക ഓഫർ", TypographyLanguageFilter.MALAYALAM, "Ribbon",
                "പ്രത്യേക ഓഫർ", "prathyeka offer special discount malayalam", 0xFFFFFFFF.toInt(), bg = 0xFFDC2626.toInt()),
            t("ml_van_vilakkuravu", "വൻ വിലക്കുറവ്", TypographyLanguageFilter.MALAYALAM, "Promo",
                "വൻ വിലക്കുറവ്", "van vilakkuravu big sale discount malayalam", 0xFFFDE047.toInt(), bg = 0xFFB91C1C.toInt()),
            t("ml_free_entry", "പ്രവേശനം സൗജന്യം", TypographyLanguageFilter.MALAYALAM, "Badge",
                "പ്രവേശനം സൗജന്യം", "praveshanam saujanyam free entry malayalam", 0xFFFFFFFF.toInt(), bg = 0xFF15803D.toInt()),
            t("ml_udghatanam", "ഉദ്ഘാടനം", TypographyLanguageFilter.MALAYALAM, "Display",
                "ഉദ്ഘാടനം", "udghatanam inauguration opening malayalam", 0xFFFDE68A.toInt(), goldGrad()),
            t("ml_smarananjali", "സ്മരണാഞ്ജലി", TypographyLanguageFilter.MALAYALAM, "Tribute",
                "സ്മരണാഞ്ജലി", "smarananjali tribute condolence malayalam", 0xFFE2E8F0.toInt()),
            t("ml_ariyippu", "അറിയിപ്പ്", TypographyLanguageFilter.MALAYALAM, "Banner",
                "അറിയിപ്പ്", "ariyippu notice announcement malayalam", 0xFFFFFFFF.toInt(), bg = 0xFF1D4ED8.toInt()),
            t("ml_program", "പ്രോഗ്രാം", TypographyLanguageFilter.MALAYALAM, "Modern",
                "പ്രോഗ്രാം", "program schedule event malayalam", 0xFF93C5FD.toInt()),
            t("ml_nandi", "നന്ദി", TypographyLanguageFilter.MALAYALAM, "Minimal",
                "നന്ദി", "nandi thank you malayalam", 0xFFFFFFFF.toInt()),
            t("ml_iftar", "ഇഫ്താർ സംഗമം", TypographyLanguageFilter.MALAYALAM, "Islamic ML",
                "ഇഫ്താർ സംഗമം", "iftar sangamam ramadan malayalam", 0xFFFDE68A.toInt(), goldGrad()),
            t("ml_meelad", "മീലാദ് സമ്മേളനം", TypographyLanguageFilter.MALAYALAM, "Islamic ML",
                "മീലാദ് സമ്മേളനം", "meelad sammelanam milad malayalam", 0xFF6EE7B7.toInt(), emeraldGrad()),
            t("ml_kudumbasangamam", "കുടുംബ സംഗമം", TypographyLanguageFilter.MALAYALAM, "Event",
                "കുടുംബ സംഗമം", "kudumba sangamam family meet malayalam", 0xFFFDBA74.toInt()),
            t("ml_vishu", "വിഷു ആശംസകൾ", TypographyLanguageFilter.MALAYALAM, "Festival",
                "വിഷു ആശംസകൾ", "vishu wishes malayalam", 0xFFFDE047.toInt(), goldGrad()),
            t("ml_xmas", "ക്രിസ്മസ് ആശംസകൾ", TypographyLanguageFilter.MALAYALAM, "Festival",
                "ക്രിസ്മസ് ആശംസകൾ", "christmas xmas wishes malayalam", 0xFFF87171.toInt()),
            t("ml_admission", "അഡ്മിഷൻ ആരംഭിച്ചു", TypographyLanguageFilter.MALAYALAM, "Edu Badge",
                "അഡ്മിഷൻ ആരംഭിച്ചു", "admission open school college malayalam", 0xFFFFFFFF.toInt(), bg = 0xFF1E40AF.toInt()),
            t("ml_book_now", "ഉടൻ ബുക്ക് ചെയ്യൂ", TypographyLanguageFilter.MALAYALAM, "CTA",
                "ഉടൻ ബുക്ക് ചെയ്യൂ", "book now cta malayalam", 0xFFFFFFFF.toInt(), bg = 0xFF047857.toInt()),

            // ================= ENGLISH TYPOGRAPHY (20) =================
            t("en_grand_opening", "Grand Opening", TypographyLanguageFilter.ENGLISH, "Bold Display",
                "GRAND OPENING", "grand opening inauguration ribbon", 0xFFFDE68A.toInt(), goldGrad(), ls = 0.08f),
            t("en_special_offer", "Special Offer", TypographyLanguageFilter.ENGLISH, "Promo Badge",
                "SPECIAL OFFER", "special offer discount sale", 0xFFFFFFFF.toInt(), bg = 0xFFDC2626.toInt()),
            t("en_limited_time", "Limited Time", TypographyLanguageFilter.ENGLISH, "Urgency",
                "LIMITED TIME ONLY", "limited time hurry offer", 0xFFFDE047.toInt(), bg = 0xFF1E293B.toInt()),
            t("en_welcome", "Welcome", TypographyLanguageFilter.ENGLISH, "Minimal",
                "Welcome", "welcome greeting poster", 0xFFFFFFFF.toInt(), italic = true),
            t("en_congrats", "Congratulations", TypographyLanguageFilter.ENGLISH, "Celebration",
                "CONGRATULATIONS", "congratulations winner", 0xFFFDE68A.toInt(), goldGrad()),
            t("en_save_date", "Save the Date", TypographyLanguageFilter.ENGLISH, "Wedding",
                "Save the Date", "save the date wedding invitation", 0xFFFDE68A.toInt(), italic = true),
            t("en_best_seller", "Best Seller", TypographyLanguageFilter.ENGLISH, "Badge",
                "BEST SELLER", "best seller top product", 0xFFFFFFFF.toInt(), bg = 0xFFD97706.toInt()),
            t("en_new_arrival", "New Arrival", TypographyLanguageFilter.ENGLISH, "Modern",
                "NEW ARRIVAL", "new arrival collection fashion", 0xFF93C5FD.toInt(), ls = 0.1f),
            t("en_free_entry", "Free Entry", TypographyLanguageFilter.ENGLISH, "Pill",
                "FREE ENTRY", "free entry event ticket", 0xFFFFFFFF.toInt(), bg = 0xFF16A34A.toInt()),
            t("en_coming_soon", "Coming Soon", TypographyLanguageFilter.ENGLISH, "Teaser",
                "COMING SOON", "coming soon launch teaser", 0xFFE2E8F0.toInt(), ls = 0.12f),
            t("en_thank_you", "Thank You", TypographyLanguageFilter.ENGLISH, "Script",
                "Thank You!", "thank you appreciation", 0xFFFDE68A.toInt(), italic = true),
            t("en_sale", "MEGA SALE", TypographyLanguageFilter.ENGLISH, "Impact",
                "MEGA SALE", "sale discount mega", 0xFFFFFFFF.toInt(), sunsetGrad()),
            t("en_big_deal", "Big Deal", TypographyLanguageFilter.ENGLISH, "Promo",
                "BIG DEAL", "big deal offer", 0xFFFDE047.toInt(), bg = 0xFFB91C1C.toInt()),
            t("en_live_now", "LIVE NOW", TypographyLanguageFilter.ENGLISH, "Badge",
                "● LIVE NOW", "live now stream broadcast", 0xFFFFFFFF.toInt(), bg = 0xFFDC2626.toInt()),
            t("en_workshop", "Workshop", TypographyLanguageFilter.ENGLISH, "Edu",
                "WORKSHOP", "workshop training bootcamp", 0xFF60A5FA.toInt(), ls = 0.08f),
            t("en_seminar", "Seminar", TypographyLanguageFilter.ENGLISH, "Edu",
                "SEMINAR", "seminar conference talk", 0xFFFFFFFF.toInt(), royalGrad()),
            t("en_wedding_inv", "Wedding Invitation", TypographyLanguageFilter.ENGLISH, "Wedding",
                "Wedding Invitation", "wedding invitation marriage", 0xFFFDE68A.toInt(), italic = true),
            t("en_happy_bday", "Happy Birthday", TypographyLanguageFilter.ENGLISH, "Party",
                "Happy Birthday!", "happy birthday party cake", 0xFFFDBA74.toInt(), sunsetGrad()),
            t("en_featured", "Featured", TypographyLanguageFilter.ENGLISH, "Tag",
                "★ FEATURED", "featured highlight top", 0xFFFDE047.toInt(), bg = 0xFF1E3A8A.toInt()),
            t("en_premium", "Premium Quality", TypographyLanguageFilter.ENGLISH, "Luxury",
                "PREMIUM QUALITY", "premium quality luxury", 0xFFFDE68A.toInt(), goldGrad(), ls = 0.09f),

            // ================= HINDI (10) =================
            t("hi_swagatam", "स्वागतम्", TypographyLanguageFilter.HINDI, "Display",
                "स्वागतम्", "swagatam welcome hindi", 0xFFFDE68A.toInt(), goldGrad()),
            t("hi_shubh", "हार्दिक शुभकामनाएँ", TypographyLanguageFilter.HINDI, "Greeting",
                "हार्दिक शुभकामनाएँ", "hardik shubhkamnayein wishes hindi", 0xFFFDBA74.toInt(), sunsetGrad()),
            t("hi_offer", "विशेष ऑफर", TypographyLanguageFilter.HINDI, "Promo",
                "विशेष ऑफर", "vishesh offer special discount hindi", 0xFFFFFFFF.toInt(), bg = 0xFFDC2626.toInt()),
            t("hi_udghatan", "भव्य उद्घाटन", TypographyLanguageFilter.HINDI, "Opening",
                "भव्य उद्घाटन", "bhavya udghatan grand opening hindi", 0xFFFDE68A.toInt(), goldGrad()),
            t("hi_dhanyawad", "धन्यवाद", TypographyLanguageFilter.HINDI, "Minimal",
                "धन्यवाद", "dhanyawad thank you hindi", 0xFFFFFFFF.toInt()),
            t("hi_badhai", "बधाई हो", TypographyLanguageFilter.HINDI, "Celebration",
                "बधाई हो", "badhai ho congrats hindi", 0xFF6EE7B7.toInt(), emeraldGrad()),
            t("hi_nimantran", "सादर निमंत्रण", TypographyLanguageFilter.HINDI, "Invitation",
                "सादर निमंत्रण", "nimantran invitation hindi", 0xFFFDE68A.toInt()),
            t("hi_mahabachat", "महाबचत ऑफर", TypographyLanguageFilter.HINDI, "Sale",
                "महाबचत", "mahabachat mega sale hindi", 0xFFFDE047.toInt(), bg = 0xFFB91C1C.toInt()),
            t("hi_eid", "ईद मुबारक", TypographyLanguageFilter.HINDI, "Festival",
                "ईद मुबारक", "eid mubarak hindi", 0xFF6EE7B7.toInt(), emeraldGrad()),
            t("hi_shubhdin", "शुभ दिन", TypographyLanguageFilter.HINDI, "Greeting",
                "शुभ दिन", "shubh din good day hindi", 0xFF93C5FD.toInt()),

            // ================= URDU (10) =================
            t("ur_khush_aamdeed", "خوش آمدید", TypographyLanguageFilter.URDU, "Calligraphy",
                "خوش آمدید", "khush amdeed welcome urdu", 0xFFFDE68A.toInt(), goldGrad()),
            t("ur_eid", "عید مبارک", TypographyLanguageFilter.URDU, "Festival",
                "عید مبارک", "eid mubarak urdu", 0xFF6EE7B7.toInt(), emeraldGrad()),
            t("ur_ramadan", "رمضان کریم", TypographyLanguageFilter.URDU, "Festival",
                "رمضان کریم", "ramadan kareem urdu", 0xFFFDE68A.toInt(), goldGrad()),
            t("ur_mubarakbad", "مبارکباد", TypographyLanguageFilter.URDU, "Celebration",
                "مبارکباد", "mubarakbad congrats urdu", 0xFF93C5FD.toInt(), royalGrad()),
            t("ur_shukriya", "شکریہ", TypographyLanguageFilter.URDU, "Minimal",
                "شکریہ", "shukriya thank you urdu", 0xFFFFFFFF.toInt()),
            t("ur_dawat", "دعوت نامہ", TypographyLanguageFilter.URDU, "Invitation",
                "دعوت نامہ", "dawat nama invitation urdu", 0xFFFDE68A.toInt()),
            t("ur_khaas", "خاص پیشکش", TypographyLanguageFilter.URDU, "Promo",
                "خاص پیشکش", "khaas peshkash special offer urdu", 0xFFFFFFFF.toInt(), bg = 0xFFDC2626.toInt()),
            t("ur_juma", "جمعہ مبارک", TypographyLanguageFilter.URDU, "Islamic",
                "جمعہ مبارک", "juma mubarak urdu", 0xFF6EE7B7.toInt()),
            t("ur_bismillah", "بسم اللہ", TypographyLanguageFilter.URDU, "Islamic",
                "بِسْمِ اللّٰہ", "bismillah urdu", 0xFFFDE68A.toInt(), goldGrad()),
            t("ur_iftitah", "شاندار افتتاح", TypographyLanguageFilter.URDU, "Opening",
                "شاندار افتتاح", "iftitah grand opening urdu", 0xFFFFFFFF.toInt(), sunsetGrad())
        )
    }

    fun filter(
        lang: TypographyLanguageFilter,
        query: String
    ): List<TypographyStickerPreset> {
        val q = query.trim().lowercase()
        return presets.filter { item ->
            val langMatch = when (lang) {
                TypographyLanguageFilter.ALL -> true
                TypographyLanguageFilter.ARABIC -> item.language == TypographyLanguageFilter.ARABIC || item.language == TypographyLanguageFilter.ISLAMIC
                else -> item.language == lang
            }
            val queryMatch = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.keywords.lowercase().contains(q) ||
                item.displayText.lowercase().contains(q) ||
                item.styleTag.lowercase().contains(q)
            langMatch && queryMatch
        }
    }
}
