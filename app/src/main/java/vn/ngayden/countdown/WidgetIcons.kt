package vn.ngayden.countdown

import android.content.Context
import android.graphics.Typeface

/** Q-160: the icons an event can carry. Stored as emoji, so older versions and shared events still read them, and drawn as white glyphs. */
internal object WidgetIcons {
    /** Written by tools/legacy-font.py: the n-th icon of all shelves is glyph U+E000+n of legacy_text.ttf. */
    val SHELVES=listOf(
        "Dịp" to "🎂🎉🎁🥂🎈🎆🧨🎄⛄❄🧧🏮🎃👻🕯🥮🏆🏅👑",
        "Yêu thương" to "❤💕💔💌🌹💍💒👪👶🍼🧸🤝😊😄😎😍😢",
        "Thiên nhiên" to "☁☀🌙⭐✨⚡☔💧🌪🔥🌈🌊🌳🌲🌸🌷🌻🌴🌵🍀🌱🌾🪐🌍",
        "Đi đây đó" to "✈🧳🗺🧭📍🏖🏔🌋⛺🏕🗼🏛🏙📷🚗🚕🚌🚆🚚🛵🏍🚲⛵🚢🚀🎡🏨⛽",
        "Công việc và học" to "💼🎓📚📝📅⏰⌛💰💵💳🐷📈🧾💻📱📞💡🎯📌🔑🏠🏢🔧🔨✂⚖🧪📦🔔📣✅⚠",
        "Sức khoẻ" to "💪🏃🧘💊💉🩺🏥🦷🧠🛏🛁💆♿",
        "Thể thao và giải trí" to "⚽🏀🏈⚾🎾🏐⛳🏓🏸🎳🥊🏊🏄⛷⛸🛹🥾🎣🎮🎲♟🧩🎵🎧🎤🎸🎹🎬🎭📺🎨",
        "Ăn uống" to "☕🧋🍷🍺🍸🍴🍕🍔🍜🍚🍣🍦🍪🥐🥚🍎🍓🍉🍍🍒🥕🍄",
        "Mua sắm" to "🛒🛍🏪🏷💎👕👗👓⌚🎩",
        "Con vật" to "🐾🐶🐱🐭🐮🐯🐰🐲🐍🐴🐐🐵🐔🐻🐼🦊🐸🐧🐥🦆🐟🐢🦋🐘🐝🐞",
        "Cung hoàng đạo" to "♈♉♊♋♌♍♎♏♐♑♒♓",
    )
    private val all by lazy { SHELVES.flatMap { split(it.second) } }
    /** The emoji on a shelf. */
    fun split(row:String):List<String> = row.codePoints().toArray().map { String(Character.toChars(it)) }
    /** The white glyph of [icon], or null for an emoji without one. */
    fun glyph(icon:String):String? {
        val at=all.indexOf(icon.replace("\uFE0F",""))
        return if(at<0) null else (0xe000+at).toChar().toString()
    }
    /** With the sign that asks for the colour emoji where the plain character is a text sign. */
    fun stored(icon:String)=if(icon in split("☁☀❤✈❄🕯🏖🏔🗺🏕🏛🏙🏍🏷🛏🛍🌪⛷⛸⚖✂♟⚠")) icon+"\uFE0F" else icon
    @Volatile private var loaded:Array<Typeface>?=null
    /** Inter, the open typeface closest to the one of iOS: Black for names and numbers, SemiBold with the glyphs for the rest, ExtraBold for numbers on a landscape. */
    fun fonts(context:Context?)=loaded ?: context?.let { runCatching { arrayOf(it.resources.getFont(R.font.legacy_black),it.resources.getFont(R.font.legacy_text),it.resources.getFont(R.font.legacy_digits)) }.getOrNull() }?.also { loaded=it }
}
