package net.prototux.aare.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import java.util.Locale
import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.CarStyles

/**
 * A theme as a file has it: a built-in one ([base]) and what differs from it. A copy made on the phone and a file
 * somebody sent are the same thing. Null, or nothing in a list: as the base has it, so that a repair of the base
 * reaches this one too. Read by [ReadTheme.parse], written by [toJson].
 */
@Immutable
internal data class ThemeFile(
    val name: String,
    val author: String = "",
    val licence: String = "",
    /** The author's own count. */
    val version: Int = 1,
    val base: String = AareTheme.id,
    val font: FontFace? = null,
    val italic: Boolean? = null,
    val iconShape: IconShape? = null,
    /** Of cards, in dp; the other corners follow. */
    val corners: Int? = null,
    /** One of [CarAccents] by its id, or "#RRGGBB". By day or by night alone: [day], [night]. */
    val accent: String? = null,
    /** Everything in the accent on black, as on an old display. */
    val oneColor: Boolean = false,
    val night: ThemeColors = ThemeColors(),
    val day: ThemeColors = ThemeColors(),
    val choices: SkinChoices = SkinChoices(),
    /** What is different from [choices] by day. */
    val dayChoices: SkinChoices = SkinChoices(),
    val home: CarLayout? = null,
    val layouts: List<FileLayout> = emptyList(),
) {
    private val builtIn: CarThemeSpec get() = CarThemes.builtIn(base) ?: AareTheme

    val layout: CarLayout get() = home ?: CarStyles.of(base).layout

    /** Whether some of its colours are the phone's own, which change with the phone's wallpaper. */
    val fromPhone: Boolean get() = accent == CarAccents.PHONE || builtIn.phoneColors

    /** Whether it looks as its base does. */
    val unchanged: Boolean get() = this == ThemeFile(name, author, licence, version, base)

    /** This without anything of its own but the name. */
    fun reset() = ThemeFile(name, base = base)

    /** Its accent by id as the settings list them, a colour of its own as "#RRGGBB", or [CarAccents.THEME]. */
    val accentId: String get() = accent ?: CarAccents.THEME

    /** With the accent [id], by day and by night; [CarAccents.THEME]: as in [start]. */
    fun inAccent(id: String, start: ThemeFile): ThemeFile {
        val own = id == CarAccents.THEME
        return copy(accent = if (own) start.accent else id,
            night = night.copy(accent = start.night.accent.takeIf { own }), day = day.copy(accent = start.day.accent.takeIf { own }))
    }

    /** Everything in the accent, or only what the theme has in it: then with the colours of [start]. */
    fun inOneColor(on: Boolean, start: ThemeFile): ThemeFile =
        if (on) copy(oneColor = true, night = ThemeColors(), day = ThemeColors()) else copy(oneColor = false, night = start.night, day = start.day)

    /** In how many choices it differs from [other], for a line about it. */
    fun changesFrom(other: ThemeFile): Int =
        listOf<(ThemeFile) -> Any?>({ it.font }, { it.italic }, { it.iconShape }, { it.corners }, { it.accent }, { it.oneColor }, { it.night }, { it.day }, { it.layout }, { it.layouts })
            .count { it(this) != it(other) } +
            SkinKeys.all.count { choices[it] != other.choices[it] || dayChoices[it] != other.dayChoices[it] }

    fun <T : Any> with(key: SkinKey<T>, value: T): ThemeFile {
        val asBase = key.get(builtIn.skin) == value && key.get(builtIn.daySkin) == value
        return copy(choices = if (asBase) choices.without(key) else choices.with(key, value), dayChoices = dayChoices.without(key))
    }

    /**
     * The theme this makes, called [id] in the settings. [base] is the built-in one, in the phone's colours if it takes
     * them, and [phoneAccent] the phone's accent where it has one.
     */
    fun spec(id: String, base: CarThemeSpec = builtIn, phoneAccent: CarAccent? = null): CarThemeSpec {
        val tones = if (accent == CarAccents.PHONE) phoneAccent else CarAccents.byId(accent) ?: accent?.let { colorOf(it) }?.let(::accentOf)
        val inAccent = if (oneColor && base.singleColor == null)
            base.copy(dayBackdrop = emptyList(), nightBackdrop = emptyList()).tinted(tones ?: accentOf(base.night.primary))
        else base.withAccent(tones)
        return inAccent.run {
            val byDay = Painted(day, dayColors, dayBackdrop).with(this@ThemeFile.day)
            val byNight = Painted(night, nightColors, nightBackdrop).with(this@ThemeFile.night)
            val lit = this@ThemeFile.night.accent?.takeIf { glow }?.let(typography::haloIn) ?: typography
            copy(
                id = id, name = this@ThemeFile.name, nameRes = 0,
                day = byDay.scheme, dayColors = byDay.colors, dayBackdrop = byDay.backdrop,
                night = byNight.scheme, nightColors = byNight.colors, nightBackdrop = byNight.backdrop,
                // Done here, and not to be done again over this file's own colours.
                phoneColors = false, singleColor = null,
                typography = lit,
                font = CarFont(this@ThemeFile.font ?: font.face, italic ?: font.italic),
                shapes = corners?.let(::cornersOf) ?: shapes,
                dimens = corners?.let { dimens.copy(cardRadius = it.dp) } ?: dimens,
                appIcon = iconShape?.shape ?: appIcon,
                skin = choices.on(skin),
                daySkin = dayChoices.on(choices.on(daySkin)),
                layouts = this@ThemeFile.layouts.map(FileLayout::forCar).ifEmpty { layouts },
            )
        }
    }

    companion object {
        const val FORMAT = 1
        /** With its pictures. */
        const val MAX_BYTES = 2 * 1024 * 1024
        const val MAX_NAME = 40
        /** What a saved theme's file name ends with. */
        const val SUFFIX = ".aaretheme"
    }
}

/** "#RGB" or "#RRGGBB", with [seeThrough] also "#AARRGGBB"; null for anything else. */
internal fun colorOf(text: String, seeThrough: Boolean = false): Color? {
    val hex = text.removePrefix("#")
    if (hex.length == text.length || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    val full = when {
        hex.length == 3 -> "ff" + hex.map { "$it$it" }.joinToString("")
        hex.length == 6 -> "ff$hex"
        hex.length == 8 && seeThrough -> hex
        else -> return null
    }
    return Color(full.toLong(16).toInt())
}

/** As [colorOf] reads it. */
internal fun Color.toHex(): String =
    if (alpha == 1f) String.format(Locale.ROOT, "#%06X", toArgb() and 0xFFFFFF) else String.format(Locale.ROOT, "#%08X", toArgb())

/** [wanted], or with a number after it if one of [taken] is called that. */
internal fun freeName(wanted: String, taken: Collection<String>): String {
    val name = wanted.trim().take(ThemeFile.MAX_NAME).trim()
    if (name !in taken) return name
    val start = name.take(ThemeFile.MAX_NAME - 4).trim()
    return generateSequence(2) { it + 1 }.map { "$start $it" }.first { it !in taken }
}
