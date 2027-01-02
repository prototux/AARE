package net.prototux.aare.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import org.json.JSONObject

/** This as a file, with its [pictures]: only what it has of its own. [ReadTheme.parse] gives the same theme back. */
internal fun ThemeFile.toJson(pictures: ThemePictures = ThemePictures()): JSONObject {
    val skin = JSONObject()
        .putOpt("font", font?.id).putOpt("italic", italic).putOpt("icons", iconShape?.id).putOpt("corners", corners).putOpt("accent", accent)
    if (oneColor) skin.put("oneColor", true)
    skin.putFilled("night", colorsToJson(night, pictures.night))
    val parts = mapOf(SkinPart.SKIN to skin, SkinPart.LAYOUT to JSONObject(), SkinPart.OPTIONS to JSONObject())
    for ((part, o) in parts) {
        write(choices, part, o)
        val byDay = if (part == SkinPart.SKIN) colorsToJson(day, pictures.day) else JSONObject()
        write(dayChoices, part, byDay)
        o.putFilled("day", byDay)
    }
    parts.getValue(SkinPart.LAYOUT).putOpt("home", home?.let { HomeKind.of(it).id })
        .apply { if (layouts.isNotEmpty()) put("layouts", layoutsToJson(layouts)) }
    val file = JSONObject().put(FORMAT_KEY, ThemeFile.FORMAT).put("name", name)
        .putOpt("author", author.ifEmpty { null }).putOpt("licence", licence.ifEmpty { null })
        .putOpt("version", version.takeIf { it != 1 }).put("base", base)
    for ((part, o) in parts) file.putFilled(part.id, o)
    return file
}

private fun JSONObject.putFilled(key: String, o: JSONObject): JSONObject = if (o.length() == 0) this else put(key, o)

private fun write(choices: SkinChoices, part: SkinPart, to: JSONObject) {
    for (key in choices.keys) if (key.part == part) when (val v = choices[key]) {
        is SkinChoice -> to.put(key.name, v.id)
        is Dp -> to.put(key.name, plain(v.value))
        else -> to.putOpt(key.name, v)
    }
}

private fun colorsToJson(c: ThemeColors, picture: ByteArray?): JSONObject {
    val o = JSONObject()
    fun put(key: String, color: Color?) = o.putOpt(key, color?.toHex())
    put("background", c.background); put("card", c.card); put("text", c.text); put("accent", c.accent)
    put("run", c.run); put("warn", c.warn); put("display", c.display); put("dial", c.dial); put("dialInk", c.dialInk); put("icon", c.icon); put("line", c.line)
    c.layoutIcon?.let { o.put("layoutIcon", JSONObject().put("line", it.line.toHex()).put("map", it.map.toHex()).put("card", it.card.toHex())) }
    picture?.let { o.put("picture", "data:image/${pictureType(it)};base64,${encodeBase64(it)}") }
    return o
}

private fun pictureType(bytes: ByteArray) = when (bytes[0].toInt() and 0xff) { 0x89 -> "png"; 0xff -> "jpeg"; else -> "webp" }

/** By hand, like [net.prototux.aare.faces.decodeBase64]: java.util.Base64 is API 26 (minSdk is 23), android.util's isn't there in unit tests. */
internal fun encodeBase64(bytes: ByteArray): String = buildString((bytes.size + 2) / 3 * 4) {
    for (i in bytes.indices step 3) {
        fun byte(at: Int) = bytes.getOrNull(at)?.let { it.toInt() and 0xff } ?: 0
        val n = (byte(i) shl 16) or (byte(i + 1) shl 8) or byte(i + 2)
        for (k in 0..3) append(if (i + k > bytes.size) '=' else BASE64[n shr (18 - 6 * k) and 63])
    }
}

private const val BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
