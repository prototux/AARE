package net.prototux.aare.ui.theme

import net.prototux.aare.faces.decodeBase64
import net.prototux.aare.ui.car.CarLayout
import org.json.JSONObject

/** A theme's own background pictures, as the bytes of their files. */
internal class ThemePictures(val night: ByteArray? = null, val day: ByteArray? = null) {
    val none: Boolean get() = night == null && day == null
}

/** A theme file as it was read: [ignored] are the names in it that AARE doesn't know, often a typo. */
internal class ReadTheme(val file: ThemeFile, val pictures: ThemePictures = ThemePictures(), val ignored: List<String> = emptyList(),
    /** See [OwnTheme.original]: only in a theme AARE has kept itself. */
    val original: ThemeFile? = null,
) {
    /** This, if text on it can be read by day and by night; else a [ThemeException] with the two colours. */
    fun checked(): ReadTheme {
        val weak = file.spec("").weakContrasts().firstOrNull() ?: return this
        val mode = "skin.${if (weak.night) "night" else "day"}"
        val where = if (weak.front == null) "$mode: ${weak.what}" else "$mode.${weak.front} on $mode.${weak.ground}"
        throw ThemeException("$where: contrast ${weak.foundText} to 1, it needs ${plain(weak.needed.toFloat())} to 1")
    }

    companion object {
        /** Reads [json]; throws [ThemeException] saying what is wrong and where. */
        fun parse(json: String): ReadTheme {
            if (json.length > ThemeFile.MAX_BYTES) throw ThemeException("the file is larger than ${ThemeFile.MAX_BYTES / 1024 / 1024} MB")
            return parse(FieldReader.parse(json.removePrefix("\uFEFF")))
        }

        fun parse(o: JSONObject): ReadTheme = ThemeParser().theme(o)

        /** Reads what [OwnTheme.toStored] wrote. */
        fun stored(o: JSONObject): ReadTheme {
            val read = parse(o)
            return ReadTheme(read.file, read.pictures, read.ignored - ORIGINAL_KEY, o.optJSONObject(ORIGINAL_KEY)?.let { parse(it).file })
        }
    }
}

/** What the home screen shows, and the layout of the car's screen that has it. */
internal enum class HomeKind(override val id: String, val layout: CarLayout) : SkinChoice {
    CARDS("cards", CarLayout.TASKBAR), PAGES("pages", CarLayout.DOCK), APPS("apps", CarLayout.CLASSIC);

    companion object {
        fun of(layout: CarLayout) = entries.first { it.layout == layout }
    }
}

private class ThemeParser {
    private val read = FieldReader()

    fun theme(o: JSONObject): ReadTheme {
        val format = o.opt(FORMAT_KEY) ?: throw ThemeException("\"$FORMAT_KEY\": 1 is missing: this isn't a theme file")
        if (format !is Int || format < 1) throw ThemeException("$FORMAT_KEY: expected ${ThemeFile.FORMAT}")
        if (format > ThemeFile.FORMAT) throw ThemeException("made for a newer AARE ($FORMAT_KEY $format)")
        read.ignoreAllBut(o, "", ROOT_KEYS)
        val base = read.text(o, "base", "", 60) ?: AareTheme.id
        if (CarThemes.builtIn(base) == null) throw ThemeException("base: unknown ${FieldReader.quoted(base)} (${CarThemes.all.joinToString { it.id }})")
        val skin = read.section(o, SkinPart.SKIN.id) ?: JSONObject()
        val layout = read.section(o, SkinPart.LAYOUT.id) ?: JSONObject()
        val night = read.section(skin, "night", SkinPart.SKIN.id)
        val day = read.section(skin, "day", SkinPart.SKIN.id)
        for (part in SkinPart.entries) read.section(o, part.id)?.let { read.ignoreAllBut(it, part.id, names(part) + "day" + OWN_KEYS.getValue(part)) }
        val file = ThemeFile(
            name = read.text(o, "name", "", ThemeFile.MAX_NAME) ?: throw ThemeException("\"name\" is missing"),
            author = read.text(o, "author", "", 60).orEmpty(), licence = read.text(o, "licence", "", 60).orEmpty(),
            version = read.whole(o, "version", "", 1..1_000_000) ?: 1, base = base,
            font = read.choice(skin, "font", "skin", FontFace.entries), italic = read.flag(skin, "italic", "skin"),
            iconShape = read.choice(skin, "icons", "skin", IconShape.entries), corners = read.whole(skin, "corners", "skin", 0..MAX_CORNERS),
            accent = accent(skin), oneColor = read.flag(skin, "oneColor", "skin") == true,
            night = night?.let { colors(it, "skin.night") } ?: ThemeColors(), day = day?.let { colors(it, "skin.day") } ?: ThemeColors(),
            choices = choices(o) { it.id }, dayChoices = choices(o, "day") { "${it.id}.day" },
            home = read.choice(layout, "home", "layout", HomeKind.entries)?.layout,
            layouts = layout.opt("layouts")?.let { read.layouts(it, "layout.layouts") }.orEmpty(),
        )
        night?.let { read.ignoreAllBut(it, "skin.night", COLOR_KEYS) }
        for (part in SkinPart.entries) read.section(o, part.id)?.let { read.section(it, "day", part.id) }?.let {
            read.ignoreAllBut(it, "${part.id}.day", names(part) + (if (part == SkinPart.SKIN) COLOR_KEYS else emptySet<String>()))
        }
        val pictures = ThemePictures(night?.let { picture(it, "skin.night") }, day?.let { picture(it, "skin.day") })
        return ReadTheme(file, pictures, read.ignored)
    }

    private fun names(part: SkinPart) = SkinKeys.all.filter { it.part == part }.mapTo(HashSet()) { it.name }

    /** The choices of every part, or of what is in each under [inside]. */
    private fun choices(o: JSONObject, inside: String? = null, at: (SkinPart) -> String): SkinChoices =
        SkinPart.entries.fold(SkinChoices()) { all, part ->
            val own = read.section(o, part.id)?.let { if (inside == null) it else read.section(it, inside, part.id) }
            if (own == null) all else read.choices(own, part, at(part), all)
        }

    private fun accent(skin: JSONObject): String? {
        val v = skin.opt("accent") ?: return null
        if (v == CarAccents.PHONE || (v is String && (CarAccents.byId(v) != null || colorOf(v) != null))) return v as String
        throw ThemeException("skin.accent: unknown ${FieldReader.quoted(v)} (#RRGGBB, ${CarAccents.PHONE}, ${CarAccents.all.joinToString { it.id }})")
    }

    private fun colors(o: JSONObject, at: String): ThemeColors {
        fun of(key: String) = read.color(o, key, at)
        return ThemeColors(
            background = of("background"), card = of("card"), text = of("text"), accent = of("accent"),
            run = of("run"), warn = of("warn"), display = of("display"), dial = of("dial"), dialInk = of("dialInk"), icon = of("icon"), line = of("line"), layoutIcon = layoutIcon(o, at),
        )
    }

    /** One colour for all of it, or one for each part. */
    private fun layoutIcon(o: JSONObject, at: String): LayoutIconColors? {
        val parts = o.opt("layoutIcon") as? JSONObject ?: return read.color(o, "layoutIcon", at)?.let { LayoutIconColors.of(it) }
        val here = "$at.layoutIcon"
        read.ignoreAllBut(parts, here, setOf("line", "map", "card"))
        val line = read.color(parts, "line", here) ?: throw ThemeException("$here.line is missing")
        val one = LayoutIconColors.of(line)
        return LayoutIconColors(line, read.color(parts, "map", here, seeThrough = true) ?: one.map, read.color(parts, "card", here, seeThrough = true) ?: one.card)
    }

    private fun picture(o: JSONObject, mode: String): ByteArray? {
        val at = "$mode.picture"
        val data = o.opt("picture") ?: return null
        if (data !is String || !data.startsWith("data:image/") || ";base64," !in data.take(40)) throw ThemeException("$at: expected \"data:image/png;base64,…\"")
        val bytes = decodeBase64(data.substringAfter(";base64,")) ?: throw ThemeException("$at: not valid base64")
        val (width, height) = pictureSize(bytes) ?: throw ThemeException("$at: not a PNG, JPEG or WebP picture")
        if (width !in 1..MAX_PICTURE || height !in 1..MAX_PICTURE) throw ThemeException("$at: $width x $height pixels, at most $MAX_PICTURE x $MAX_PICTURE fit")
        return bytes
    }

    private companion object {
        val ROOT_KEYS = setOf(FORMAT_KEY, "name", "author", "licence", "version", "base") + SkinPart.entries.map { it.id }
        val OWN_KEYS = mapOf(
            SkinPart.SKIN to setOf("font", "italic", "icons", "corners", "accent", "oneColor", "night"),
            SkinPart.LAYOUT to setOf("home", "layouts"), SkinPart.OPTIONS to emptySet(),
        )
        val COLOR_KEYS = setOf("background", "card", "text", "accent", "run", "warn", "display", "dial", "dialInk", "icon", "line", "layoutIcon", "picture")
    }
}

internal const val FORMAT_KEY = "aareTheme"
internal const val ORIGINAL_KEY = "original"

/** Of a picture in a file, before it is decoded: AARE keeps a smaller one ([ThemeStore]). */
internal const val MAX_PICTURE = 8192
