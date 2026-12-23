package org.lumalab.app.assets

import androidx.compose.runtime.Immutable
import org.lumalab.app.model.VectorPathItem

enum class DesignerIconCategory(val label: String) {
    ALL("All"),
    CONTACT("Contact"),
    SOCIAL("Social"),
    BUSINESS("Business"),
    ARROWS("Arrows")
}

@Immutable
data class DesignerVectorIcon(
    val id: String,
    val title: String,
    val category: DesignerIconCategory,
    val keywords: String,
    val paths: List<VectorPathItem>,
    val defaultColor: Int = 0xFFFFFFFF.toInt()
)

object DesignerIconCatalog {

    private fun p(d: String, fill: Int = 0xFFFFFFFF.toInt()): VectorPathItem =
        VectorPathItem(svgPathData = d, fillColor = fill, useEvenOdd = true)

    val icons: List<DesignerVectorIcon> by lazy {
        listOf(
            // ================= CONTACT (18) =================
            DesignerVectorIcon("ic_location_pin", "Location Pin", DesignerIconCategory.CONTACT, "location map pin gps address place സ്ഥലം ലൊക്കേഷൻ",
                listOf(p("M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5a2.5 2.5 0 1 1 0-5 2.5 2.5 0 0 1 0 5z"))),
            DesignerVectorIcon("ic_location_outline", "Map Marker", DesignerIconCategory.CONTACT, "location pin marker address",
                listOf(p("M12 2a7 7 0 0 0-7 7c0 4.6 5.5 11.1 6.3 12a1 1 0 0 0 1.4 0C13.5 20.1 19 13.6 19 9a7 7 0 0 0-7-7zm0 9a2 2 0 1 1 0-4 2 2 0 0 1 0 4z"))),
            DesignerVectorIcon("ic_phone_call", "Phone Call", DesignerIconCategory.CONTACT, "phone call mobile number tel ഫോൺ കോൾ",
                listOf(p("M6.62 10.79a15.05 15.05 0 0 0 6.59 6.59l2.2-2.2a1 1 0 0 1 1.01-.24c1.12.37 2.33.57 3.58.57a1 1 0 0 1 1 1V20a1 1 0 0 1-1 1C10.61 21 3 13.39 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.25.2 2.46.57 3.58a1 1 0 0 1-.25 1.01l-2.2 2.2z"))),
            DesignerVectorIcon("ic_phone_ring", "Call Ring", DesignerIconCategory.CONTACT, "phone ring hotline contact",
                listOf(p("M20 15.5c-1.25 0-2.45-.2-3.57-.57a1 1 0 0 0-1.02.24l-2.2 2.2a15.1 15.1 0 0 1-6.59-6.59l2.2-2.21a1 1 0 0 0 .25-1.02A11.36 11.36 0 0 1 8.5 4a1 1 0 0 0-1-1H4a1 1 0 0 0-1 1 17 17 0 0 0 17 17 1 1 0 0 0 1-1v-3.5a1 1 0 0 0-1-1zM19 12h2a9 9 0 0 0-9-9v2a7 7 0 0 1 7 7zm-4 0h2a5 5 0 0 0-5-5v2a3 3 0 0 1 3 3z"))),
            DesignerVectorIcon("ic_smartphone", "Mobile", DesignerIconCategory.CONTACT, "smartphone mobile phone device",
                listOf(p("M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2zm0 3v13h10V5H7zm5 14a1 1 0 1 0 0 2 1 1 0 0 0 0-2z"))),
            DesignerVectorIcon("ic_email", "Email", DesignerIconCategory.CONTACT, "email mail envelope letter ഇമെയിൽ",
                listOf(p("M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zm0 4l8 5 8-5V6l-8 5-8-5v2z"))),
            DesignerVectorIcon("ic_email_open", "Mail Open", DesignerIconCategory.CONTACT, "email newsletter message",
                listOf(p("M21.99 8a2 2 0 0 0-.94-1.7L12 1 2.95 6.3A2 2 0 0 0 2 8v10a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2l-.01-10zm-10 5L4.4 8.2 12 3.5l7.6 4.7-7.61 4.8z"))),
            DesignerVectorIcon("ic_globe", "Website Globe", DesignerIconCategory.CONTACT, "website web www internet globe url വെബ്സൈറ്റ്",
                listOf(p("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm6.93 6h-2.95a15.65 15.65 0 0 0-1.38-3.56A8.03 8.03 0 0 1 18.93 8zM12 4.04c.83 1.2 1.48 2.53 1.91 3.96h-3.82c.43-1.43 1.08-2.76 1.91-3.96zM4.26 14C4.1 13.36 4 12.69 4 12s.1-1.36.26-2h3.38c-.08.66-.14 1.32-.14 2s.06 1.34.14 2H4.26zm.82 2h2.95c.32 1.25.78 2.45 1.38 3.56A8 8 0 0 1 5.08 16zm2.95-8H5.08a8 8 0 0 1 4.33-3.56A15.65 15.65 0 0 0 8.03 8zM12 19.96c-.83-1.2-1.48-2.53-1.91-3.96h3.82c-.43 1.43-1.08 2.76-1.91 3.96zM14.34 14H9.66c-.09-.66-.16-1.32-.16-2s.07-1.35.16-2h4.68c.09.65.16 1.32.16 2s-.07 1.34-.16 2zm.25 5.56c.6-1.11 1.06-2.31 1.38-3.56h2.95a8.03 8.03 0 0 1-4.33 3.56zM16.36 14c.08-.66.14-1.32.14-2s-.06-1.34-.14-2h3.38c.16.64.26 1.31.26 2s-.1 1.36-.26 2h-3.38z"))),
            DesignerVectorIcon("ic_link", "Hyperlink", DesignerIconCategory.CONTACT, "link url website chain ലിങ്ക്",
                listOf(p("M3.9 12c0-1.71 1.39-3.1 3.1-3.1h4V7H7a5 5 0 0 0 0 10h4v-1.9H7c-1.71 0-3.1-1.39-3.1-3.1zM8 13h8v-2H8v2zm9-6h-4v1.9h4c1.71 0 3.1 1.39 3.1 3.1s-1.39 3.1-3.1 3.1h-4V17h4a5 5 0 0 0 0-10z"))),
            DesignerVectorIcon("ic_share", "Share", DesignerIconCategory.CONTACT, "share network send ഷെയർ",
                listOf(p("M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7c.05-.23.09-.46.09-.7s-.04-.47-.09-.7l7.05-4.11A2.99 2.99 0 0 0 21 5a3 3 0 1 0-5.91.7l-7.05 4.11a3 3 0 1 0 0 4.38l7.05 4.11A3 3 0 1 0 18 16.08z"))),
            DesignerVectorIcon("ic_qr_frame", "QR Frame", DesignerIconCategory.CONTACT, "qr code scan payment upi ക്യുആർ",
                listOf(p("M3 3h8v8H3V3zm2 2v4h4V5H5zm8-2h8v8h-8V3zm2 2v4h4V5h-4zM3 13h8v8H3v-8zm2 2v4h4v-4H5zm10-2h2v2h-2v-2zm4 0h2v4h-2v-4zm-4 4h4v4h-4v-4zm4 2h2v2h-2v-2zm-6-2h2v2h-2v-2z"))),
            DesignerVectorIcon("ic_support_247", "24/7 Support", DesignerIconCategory.CONTACT, "headset support help customer care",
                listOf(p("M12 2a9 9 0 0 0-9 9v6a3 3 0 0 0 3 3h2v-8H5v-1a7 7 0 0 1 14 0v1h-3v8h2a3 3 0 0 0 3-3v-6a9 9 0 0 0-9-9z"))),
            DesignerVectorIcon("ic_chat_bubble", "Chat", DesignerIconCategory.CONTACT, "chat message sms comment ചാറ്റ്",
                listOf(p("M20 2H4a2 2 0 0 0-2 2v18l4-4h14a2 2 0 0 0 2-2V4a2 2 0 0 0-2-2zM7 9h10v2H7V9zm6 5H7v-2h6v2z"))),
            DesignerVectorIcon("ic_home", "Address Home", DesignerIconCategory.CONTACT, "home house address shop office വീട്",
                listOf(p("M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8h5z"))),
            DesignerVectorIcon("ic_wifi", "Wi-Fi", DesignerIconCategory.CONTACT, "wifi internet wireless hotspot വൈഫൈ",
                listOf(p("M1 9l2 2c4.97-4.97 13.03-4.97 18 0l2-2C16.93 2.93 7.08 2.93 1 9zm8 8l3 3 3-3a4.24 4.24 0 0 0-6 0zm-4-4l2 2a7.07 7.07 0 0 1 10 0l2-2C15.14 9.14 8.87 9.14 5 13z"))),
            DesignerVectorIcon("ic_clock", "Clock / Hours", DesignerIconCategory.CONTACT, "clock time hours open സമയം",
                listOf(p("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm1 11h-5v-2h3V6h2v7z"))),
            DesignerVectorIcon("ic_at_sign", "At Mention", DesignerIconCategory.CONTACT, "at username handle email",
                listOf(p("M12 2a10 10 0 1 0 5.5 18.3l-1.1-1.7A8 8 0 1 1 20 12v1.2a1.8 1.8 0 0 1-3.6 0V8h-2v1.2A4.5 4.5 0 1 0 14.5 16a3.8 3.8 0 0 0 3.7-2.8V13.2A3.8 3.8 0 0 0 22 12a10 10 0 0 0-10-10zm0 12.5A2.5 2.5 0 1 1 14.5 12 2.5 2.5 0 0 1 12 14.5z"))),
            DesignerVectorIcon("ic_send", "Send Paper Plane", DesignerIconCategory.CONTACT, "send message dm telegram",
                listOf(p("M2.01 21L23 12 2.01 3 2 10l15 2-15 2z"))),

            // ================= SOCIAL (16) =================
            DesignerVectorIcon("ic_whatsapp", "WhatsApp", DesignerIconCategory.SOCIAL, "whatsapp wa chat contact message വാട്സാപ്പ്",
                listOf(p("M12 2a10 10 0 0 0-8.6 15.1L2 22l5-1.3A10 10 0 1 0 12 2zm5.2 14.2c-.2.6-1.3 1.2-1.8 1.3-.5.1-1.1.1-1.8-.1a14 14 0 0 1-2-.7 10.6 10.6 0 0 1-4.3-3.8c-.4-.6-.9-1.5-.9-2.4s.5-1.3.7-1.6c.2-.2.5-.3.7-.3h.5c.2 0 .4 0 .6.4l.8 1.9c.1.2 0 .4-.1.6l-.4.5c-.2.2-.3.4-.1.7.2.4.9 1.4 1.9 2.2 1.3 1.1 2.3 1.4 2.7 1.6.3.1.5.1.7-.1l.8-.9c.2-.2.4-.2.7-.1l1.8.8c.2.1.4.2.4.4.1.3 0 .9-.2 1.5z")), 0xFF25D366.toInt()),
            DesignerVectorIcon("ic_instagram", "Instagram", DesignerIconCategory.SOCIAL, "instagram ig insta reel story photo ഇൻസ്റ്റാഗ്രാം",
                listOf(p("M7 2h10a5 5 0 0 1 5 5v10a5 5 0 0 1-5 5H7a5 5 0 0 1-5-5V7a5 5 0 0 1 5-5zm0 2a3 3 0 0 0-3 3v10a3 3 0 0 0 3 3h10a3 3 0 0 0 3-3V7a3 3 0 0 0-3-3H7zm5 3.5A4.5 4.5 0 1 1 7.5 12 4.5 4.5 0 0 1 12 7.5zm0 2A2.5 2.5 0 1 0 14.5 12 2.5 2.5 0 0 0 12 9.5zm5.25-3.75a1.25 1.25 0 1 1-1.25 1.25 1.25 1.25 0 0 1 1.25-1.25z")), 0xFFE4405F.toInt()),
            DesignerVectorIcon("ic_facebook", "Facebook", DesignerIconCategory.SOCIAL, "facebook fb social page ഫേസ്ബുക്ക്",
                listOf(p("M12 2a10 10 0 1 0 1.6 19.9v-7h-2.3v-2.9h2.3V9.8c0-2.3 1.4-3.6 3.5-3.6 1 0 2 .2 2 .2v2.2h-1.1c-1.1 0-1.5.7-1.5 1.4V12h2.5l-.4 2.9h-2.1v7A10 10 0 0 0 12 2z")), 0xFF1877F2.toInt()),
            DesignerVectorIcon("ic_youtube", "YouTube", DesignerIconCategory.SOCIAL, "youtube yt video channel play യൂട്യൂബ്",
                listOf(p("M21.6 7.2a2.8 2.8 0 0 0-2-2C17.9 4.7 12 4.7 12 4.7s-5.9 0-7.6.5a2.8 2.8 0 0 0-2 2A29 29 0 0 0 2 12a29 29 0 0 0 .4 4.8 2.8 2.8 0 0 0 2 2c1.7.5 7.6.5 7.6.5s5.9 0 7.6-.5a2.8 2.8 0 0 0 2-2A29 29 0 0 0 22 12a29 29 0 0 0-.4-4.8zM10 15.2V8.8l5.5 3.2-5.5 3.2z")), 0xFFFF0000.toInt()),
            DesignerVectorIcon("ic_telegram", "Telegram", DesignerIconCategory.SOCIAL, "telegram tg channel message ടെലിഗ്രാം",
                listOf(p("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm4.6 6.8l-1.6 7.5c-.1.5-.4.6-.9.4l-2.5-1.8-1.2 1.2c-.1.1-.3.3-.5.3l.2-2.5 4.6-4.2c.2-.2 0-.3-.3-.1l-5.7 3.6-2.4-.8c-.5-.2-.5-.5.1-.8l9.5-3.7c.4-.2.8.1.8.6z")), 0xFF26A5E4.toInt()),
            DesignerVectorIcon("ic_x_twitter", "X / Twitter", DesignerIconCategory.SOCIAL, "x twitter social post",
                listOf(p("M18.2 3H21l-6.5 7.4L22 21h-5.9l-4.6-6-5.3 6H3.4l7-8L2.8 3h6l4.2 5.5L18.2 3zm-1 16h1.6L8 4.9H6.3L17.2 19z"))),
            DesignerVectorIcon("ic_linkedin", "LinkedIn", DesignerIconCategory.SOCIAL, "linkedin business profile work",
                listOf(p("M19 3a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h14zM8.5 18v-7.5H6V18h2.5zM7.25 9.4A1.45 1.45 0 1 0 7.25 6.5a1.45 1.45 0 0 0 0 2.9zM18 18v-4.2c0-2.1-1.1-3.3-2.9-3.3-1.3 0-2 .7-2.3 1.3V10.5H10.4V18h2.5v-3.9c0-1 .5-1.7 1.4-1.7.8 0 1.2.6 1.2 1.7V18H18z")), 0xFF0A66C2.toInt()),
            DesignerVectorIcon("ic_tiktok", "TikTok / Reels", DesignerIconCategory.SOCIAL, "tiktok reels music video note",
                listOf(p("M16.5 3c.4 2.1 1.8 3.6 3.8 4v3a7.2 7.2 0 0 1-3.8-1.2v6.1a5.8 5.8 0 1 1-5-5.7v3a2.8 2.8 0 1 0 2 2.7V3h3z"))),
            DesignerVectorIcon("ic_snapchat", "Snap / Ghost", DesignerIconCategory.SOCIAL, "snapchat social story",
                listOf(p("M12 2c3.2 0 5.2 2.1 5.2 5.3v2.3c.7.2 1.5.1 1.9.7.3.5-.3 1.2-1.1 1.5.3 1.4 1.5 2.5 3 2.9.4.1.6.6.3 1-.6.6-1.9 1.1-3 1.3-.3.7-.7 1.4-1.2 1.4-.7 0-1.4-.5-2.6-.5s-1.8.5-2.5.5-1.3-.5-2.5-.5-1.9.5-2.6.5c-.5 0-.9-.7-1.2-1.4-1.1-.2-2.4-.7-3-1.3-.3-.4-.1-.9.3-1 1.5-.4 2.7-1.5 3-2.9-.8-.3-1.4-1-1.1-1.5.4-.6 1.2-.5 1.9-.7V7.3C6.8 4.1 8.8 2 12 2z"))),
            DesignerVectorIcon("ic_pinterest", "Pin / Save", DesignerIconCategory.SOCIAL, "pinterest pin bookmark",
                listOf(p("M12 2a10 10 0 0 0-3.6 19.3c-.1-.8-.1-2 .1-2.9l1.3-5.3s-.3-.7-.3-1.6c0-1.5.9-2.7 2-2.7.9 0 1.4.7 1.4 1.5 0 .9-.6 2.3-.9 3.6-.3 1.1.5 2 1.6 2 1.9 0 3.3-2.4 3.3-5.3 0-2.2-1.5-3.8-4.1-3.8-3 0-4.8 2.2-4.8 4.7 0 .9.3 1.5.7 2 .2.2.2.3.1.5l-.2.9c-.1.3-.3.4-.5.3-1.4-.6-2-2.1-2-3.9 0-2.9 2.4-6.3 7.2-6.3 3.9 0 6.4 2.8 6.4 5.8 0 4-2.2 6.9-5.5 6.9-1.1 0-2.1-.6-2.5-1.3l-.7 2.7c-.2.9-.8 2-1.3 2.7A10 10 0 1 0 12 2z"))),
            DesignerVectorIcon("ic_like_thumb", "Thumbs Up", DesignerIconCategory.SOCIAL, "like thumb up recommend",
                listOf(p("M2 21h4V9H2v12zm20-11a2 2 0 0 0-2-2h-6.3l1-4.6v-.3a1.5 1.5 0 0 0-.4-1.1L13.2 1 6.6 7.6A2 2 0 0 0 6 9v10a2 2 0 0 0 2 2h9a2 2 0 0 0 1.8-1.2l3-7a2 2 0 0 0 .2-.8v-2z"))),
            DesignerVectorIcon("ic_heart_solid", "Heart Like", DesignerIconCategory.SOCIAL, "heart love favorite like",
                listOf(p("M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5A5.5 5.5 0 0 1 7.5 3c1.74 0 3.41.81 4.5 2.09A5.98 5.98 0 0 1 16.5 3 5.5 5.5 0 0 1 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z")), 0xFFEF4444.toInt()),
            DesignerVectorIcon("ic_bell_notify", "Subscribe Bell", DesignerIconCategory.SOCIAL, "bell subscribe alert notification",
                listOf(p("M12 22a2 2 0 0 0 2-2h-4a2 2 0 0 0 2 2zm6-6v-5a6 6 0 0 0-4.5-5.8V4a1.5 1.5 0 0 0-3 0v1.2A6 6 0 0 0 6 11v5l-2 2v1h16v-1l-2-2z"))),
            DesignerVectorIcon("ic_bookmark", "Bookmark", DesignerIconCategory.SOCIAL, "save bookmark tag",
                listOf(p("M6 2h12a2 2 0 0 1 2 2v18l-8-3.5L4 22V4a2 2 0 0 1 2-2z"))),
            DesignerVectorIcon("ic_play_circle", "Play Video", DesignerIconCategory.SOCIAL, "play reel video watch",
                listOf(p("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm-2 14.5v-9l6.5 4.5-6.5 4.5z"))),
            DesignerVectorIcon("ic_podcast", "Podcast", DesignerIconCategory.SOCIAL, "podcast broadcast mic live",
                listOf(p("M12 2a9 9 0 0 0-9 9c0 3.3 1.8 6.2 4.5 7.7l1-1.7A7 7 0 1 1 19 11a7 7 0 0 1-3.5 6l1 1.7A9 9 0 0 0 12 2zm0 4a5 5 0 0 0-2.5 9.3l1-1.7A3 3 0 1 1 15 11a3 3 0 0 1-1.5 2.6l1 1.7A5 5 0 0 0 12 6zm0 4a1.5 1.5 0 0 0-1.5 1.5c0 .6.4 1.2 1 1.4V21h1v-8.1c.6-.2 1-.8 1-1.4A1.5 1.5 0 0 0 12 10z"))),

            // ================= BUSINESS (22) =================
            DesignerVectorIcon("ic_verified", "Verified Badge", DesignerIconCategory.BUSINESS, "verified check tick official trust",
                listOf(p("M23 12l-2.44-2.79.34-3.69-3.61-.82-1.89-3.2L12 2.96 8.6 1.5 6.71 4.69 3.1 5.5l.34 3.7L1 12l2.44 2.79-.34 3.7 3.61.82 1.89 3.19L12 21.04l3.4 1.46 1.89-3.2 3.61-.82-.34-3.69L23 12zm-12.91 4.72l-3.8-3.81 1.48-1.48 2.32 2.33 5.85-5.87 1.48 1.48-7.33 7.35z")), 0xFF38BDF8.toInt()),
            DesignerVectorIcon("ic_check_circle", "Checkmark", DesignerIconCategory.BUSINESS, "check tick done ok",
                listOf(p("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm-1.5 14.5l-4-4 1.4-1.4 2.6 2.6 5.6-5.6 1.4 1.4-7 7z"))),
            DesignerVectorIcon("ic_offer_percent", "Offer % Badge", DesignerIconCategory.BUSINESS, "offer discount percent sale deal ഓഫർ",
                listOf(p("M12 1l3.1 2.2 3.8-.3 1.2 3.6 3.3 1.9-.6 3.7 1.7 3.4-2.7 2.6-.4 3.8-3.8.5-2.6 2.7L12 23l-3 2.1-2.6-2.7-3.8-.5-.4-3.8L-.5 15.5l1.7-3.4-.6-3.7 3.3-1.9L5.1 2.9l3.8.3L12 1zm-3.5 7A1.5 1.5 0 1 0 8.5 11a1.5 1.5 0 0 0 0-3zm7 5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3zm.3-5.2l-8 8 1.4 1.4 8-8-1.4-1.4z")), 0xFFF59E0B.toInt()),
            DesignerVectorIcon("ic_price_tag", "Price Tag", DesignerIconCategory.BUSINESS, "price tag label discount sale",
                listOf(p("M21.41 11.58l-9-9A2 2 0 0 0 11 2H4a2 2 0 0 0-2 2v7a2 2 0 0 0 .59 1.42l9 9a2 2 0 0 0 2.82 0l7-7a2 2 0 0 0 0-2.84zM6.5 8A1.5 1.5 0 1 1 8 6.5 1.5 1.5 0 0 1 6.5 8z"))),
            DesignerVectorIcon("ic_star", "Star", DesignerIconCategory.BUSINESS, "star rating quality premium",
                listOf(p("M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z")), 0xFFFBBF24.toInt()),
            DesignerVectorIcon("ic_award", "Award Ribbon", DesignerIconCategory.BUSINESS, "award badge medal winner",
                listOf(p("M12 2a6 6 0 1 0 0 12 6 6 0 0 0 0-12zm-4 12.7V22l4-2 4 2v-7.3a7.9 7.9 0 0 1-8 0z"))),
            DesignerVectorIcon("ic_trophy", "Trophy", DesignerIconCategory.BUSINESS, "trophy cup winner champion",
                listOf(p("M19 4h-2V2H7v2H5a2 2 0 0 0-2 2v2a5 5 0 0 0 4.2 4.9A6 6 0 0 0 11 15.9V19H8v2h8v-2h-3v-3.1a6 6 0 0 0 3.8-3A5 5 0 0 0 21 8V6a2 2 0 0 0-2-2zM5 8V6h2v4.8A3 3 0 0 1 5 8zm14 0a3 3 0 0 1-2 2.8V6h2v2z"))),
            DesignerVectorIcon("ic_megaphone", "Megaphone", DesignerIconCategory.BUSINESS, "megaphone announcement promo offer",
                listOf(p("M3 10v4a1 1 0 0 0 1 1h2l1.5 4h2.2l-1.3-4H11l7 4V5l-7 4H4a1 1 0 0 0-1 1zm17 2a3 3 0 0 0-1.5-2.6v5.2A3 3 0 0 0 20 12z"))),
            DesignerVectorIcon("ic_cart", "Shopping Cart", DesignerIconCategory.BUSINESS, "cart shop buy store order",
                listOf(p("M7 18a2 2 0 1 0 0 4 2 2 0 0 0 0-4zm10 0a2 2 0 1 0 0 4 2 2 0 0 0 0-4zM1 2v2h2l3.6 7.6-1.35 2.45A2 2 0 0 0 7 17h12v-2H7.4l1.1-2h7.45a2 2 0 0 0 1.75-1.03l3.58-6.49A1 1 0 0 0 20.4 4H5.21l-.94-2H1z"))),
            DesignerVectorIcon("ic_bag", "Shopping Bag", DesignerIconCategory.BUSINESS, "bag store boutique fashion",
                listOf(p("M18 6h-2a4 4 0 0 0-8 0H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2zm-6-2a2 2 0 0 1 2 2h-4a2 2 0 0 1 2-2z"))),
            DesignerVectorIcon("ic_shield", "Shield Security", DesignerIconCategory.BUSINESS, "shield security safe guarantee",
                listOf(p("M12 2L4 5v6.09c0 5.05 3.41 9.76 8 10.91 4.59-1.15 8-5.86 8-10.91V5l-8-3zm-1 14l-3.5-3.5 1.4-1.4L11 13.2l4.6-4.6 1.4 1.4L11 16z"))),
            DesignerVectorIcon("ic_crown", "Crown VIP", DesignerIconCategory.BUSINESS, "crown king royal vip luxury",
                listOf(p("M5 16L3 5l5.5 5L12 4l3.5 6L21 5l-2 11H5zm14 3c0 .6-.4 1-1 1H6c-.6 0-1-.4-1-1v-1h14v1z")), 0xFFFBBF24.toInt()),
            DesignerVectorIcon("ic_fire", "Hot / Fire", DesignerIconCategory.BUSINESS, "fire hot trending deal",
                listOf(p("M13.5 2s.7 2.7.7 4.8a4.2 4.2 0 0 1-4.2 4.2 4.1 4.1 0 0 1-4-3.7c-1.7 1.6-2.5 3.9-2.5 6.2A8.5 8.5 0 0 0 12 22a8.5 8.5 0 0 0 8.5-8.5c0-4.8-3.1-9.3-7-11.5z")), 0xFFF97316.toInt()),
            DesignerVectorIcon("ic_sparkle", "Sparkle AI", DesignerIconCategory.BUSINESS, "sparkle star magic new",
                listOf(p("M12 2l2.1 6.9L21 11l-6.9 2.1L12 20l-2.1-6.9L3 11l6.9-2.1L12 2zm7-1l.9 2.6L22.5 4.5 19.9 5.4 19 8l-.9-2.6-2.6-.9 2.6-.9L19 1z"))),
            DesignerVectorIcon("ic_briefcase", "Briefcase", DesignerIconCategory.BUSINESS, "business job career hiring office",
                listOf(p("M20 7h-4V5a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v2H4a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2zm-10-2h4v2h-4V5z"))),
            DesignerVectorIcon("ic_chart_up", "Growth Chart", DesignerIconCategory.BUSINESS, "growth analytics profit business",
                listOf(p("M3 17l6-6 4 4 8-8v4h2V3h-8v2h4l-6 6-4-4-8 8v2z"))),
            DesignerVectorIcon("ic_wallet", "Wallet / Pay", DesignerIconCategory.BUSINESS, "wallet money payment cash",
                listOf(p("M21 7H5a2 2 0 0 1 0-4h14v2H5v1h16a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h15v4zm-3 5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3z"))),
            DesignerVectorIcon("ic_handshake", "Partnership", DesignerIconCategory.BUSINESS, "handshake deal partner trust",
                listOf(p("M12 6l4-2 5 5-3 3-3-3-2 2 4 4-2 2-4-4-1 1-4-4 1-1-3-3 5-4zm-9 3l3-3 3 3-3 3-3-3z"))),
            DesignerVectorIcon("ic_diamond", "Diamond", DesignerIconCategory.BUSINESS, "diamond gem luxury jewelry",
                listOf(p("M6 3h12l4 6-10 12L2 9l4-6zm1.5 2L5 9h4.5L7.5 5zm3.5 0L9.5 9h5L13 5h-2zm5.5 0L14.5 9H19l-2.5-4zM5.2 11l6.8 8 6.8-8H5.2z"))),
            DesignerVectorIcon("ic_lightbulb", "Idea Bulb", DesignerIconCategory.BUSINESS, "idea creative tip smart",
                listOf(p("M9 21h6v-1H9v1zm3-19a7 7 0 0 0-4 12.7V17a1 1 0 0 0 1 1h6a1 1 0 0 0 1-1v-2.3A7 7 0 0 0 12 2z"))),
            DesignerVectorIcon("ic_rocket", "Launch Rocket", DesignerIconCategory.BUSINESS, "rocket launch startup fast",
                listOf(p("M12 2c4 2.5 6 7 6 11l3 3-4 1-2 4-3-2-3 2-2-4-4-1 3-3c0-4 2-8.5 6-11zm0 5a2 2 0 1 0 0 4 2 2 0 0 0 0-4z"))),

            // ================= ARROWS (14) =================
            DesignerVectorIcon("ic_arr_right_solid", "Solid Right", DesignerIconCategory.ARROWS, "arrow right next direction pointer",
                listOf(p("M4 10h10V6l7 6-7 6v-4H4v-4z"))),
            DesignerVectorIcon("ic_arr_left_solid", "Solid Left", DesignerIconCategory.ARROWS, "arrow left back pointer",
                listOf(p("M20 10H10V6l-7 6 7 6v-4h10v-4z"))),
            DesignerVectorIcon("ic_arr_up_solid", "Solid Up", DesignerIconCategory.ARROWS, "arrow up top growth",
                listOf(p("M10 20V10H6l6-7 6 7h-4v10h-4z"))),
            DesignerVectorIcon("ic_arr_down_solid", "Solid Down", DesignerIconCategory.ARROWS, "arrow down download below",
                listOf(p("M10 4v10H6l6 7 6-7h-4V4h-4z"))),
            DesignerVectorIcon("ic_arr_thin_right", "Thin Right", DesignerIconCategory.ARROWS, "thin arrow right clean",
                listOf(p("M16.01 11H4v2h12.01v3L20 12l-3.99-4v3z"))),
            DesignerVectorIcon("ic_arr_double_lr", "Double Horiz", DesignerIconCategory.ARROWS, "double arrow horizontal swap",
                listOf(p("M6.99 11L3 15l3.99 4v-3H14v-2H6.99v-3zM21 9l-3.99-4v3H10v2h7.01v3L21 9z"))),
            DesignerVectorIcon("ic_arr_curved_right", "Curved Right", DesignerIconCategory.ARROWS, "curved arrow forward share",
                listOf(p("M14 9V5l7 7-7 7v-4.1c-5 0-8.5 1.6-11 5.1 1-5 4-10 11-11z"))),
            DesignerVectorIcon("ic_arr_curved_left", "Curved Undo", DesignerIconCategory.ARROWS, "curved arrow back return",
                listOf(p("M10 9V5l-7 7 7 7v-4.1c5 0 8.5 1.6 11 5.1-1-5-4-10-11-11z"))),
            DesignerVectorIcon("ic_arr_diag_ne", "Diagonal Up-Right", DesignerIconCategory.ARROWS, "arrow diagonal launch link open",
                listOf(p("M6 6v2h8.59L5 17.59 6.41 19 16 9.41V18h2V6H6z"))),
            DesignerVectorIcon("ic_arr_chevron_double", "Fast Forward", DesignerIconCategory.ARROWS, "chevron double right next",
                listOf(p("M6.41 6L5 7.41 9.58 12 5 16.59 6.41 18l6-6-6-6zm6 0L11 7.41 15.58 12 11 16.59 12.41 18l6-6-6-6z"))),
            DesignerVectorIcon("ic_arr_circle_right", "Circle Arrow", DesignerIconCategory.ARROWS, "circle arrow cta button",
                listOf(p("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm0 14v-3H8v-2h4V8l4 4-4 4z"))),
            DesignerVectorIcon("ic_arr_loop", "Cycle Arrows", DesignerIconCategory.ARROWS, "cycle loop refresh repeat",
                listOf(p("M12 4V1L8 5l4 4V6a6 6 0 1 1-6 6H4a8 8 0 1 0 8-8z"))),
            DesignerVectorIcon("ic_arr_hand_point", "Pointer Hand", DesignerIconCategory.ARROWS, "tap click pointer hand",
                listOf(p("M9 11.24V7.5a2.5 2.5 0 0 1 5 0v3.74a4.5 4.5 0 1 0-5 0zm9.84 4.63l-4.54-2.26c-.17-.07-.35-.11-.54-.11H13v-6a1.5 1.5 0 0 0-3 0v10.74l-3.43-.72a1 1 0 0 0-.89.25l-.79.8 4.94 4.94c.27.27.65.44 1.06.44h6.79c.75 0 1.33-.55 1.44-1.28l.75-5.27c.11-.65-.25-1.26-1.03-1.53z"))),
            DesignerVectorIcon("ic_arr_expand", "Expand Full", DesignerIconCategory.ARROWS, "expand fullscreen resize corners",
                listOf(p("M7 14H5v5h5v-2H7v-3zm-2-4h2V7h3V5H5v5zm12 7h-3v2h5v-5h-2v3zM14 5v2h3v3h2V5h-5z")))
        )
    }

    fun search(query: String, category: DesignerIconCategory = DesignerIconCategory.ALL): List<DesignerVectorIcon> {
        val q = query.trim().lowercase()
        return icons.filter { item ->
            (category == DesignerIconCategory.ALL || item.category == category) &&
                (q.isEmpty() || item.title.lowercase().contains(q) || item.keywords.lowercase().contains(q) || item.id.contains(q))
        }
    }
}
