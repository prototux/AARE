package net.prototux.aare.ui.theme

import androidx.compose.ui.unit.Dp

/** The parts of a theme file the choices of a [CarSkin] are in, as the phone's pages have them. */
internal enum class SkinPart(val id: String) { SKIN("skin"), LAYOUT("layout"), OPTIONS("options") }

/** What a file can write for a [SkinKey]. */
internal sealed interface SkinValues<T : Any> {
    /** One of some names. */
    class OneOf<T : SkinChoice>(val all: List<T>) : SkinValues<T>
    data object Flag : SkinValues<Boolean>
    class Whole(val range: IntRange) : SkinValues<Int>
    class Size(val most: Dp) : SkinValues<Dp>
}

/** One choice of a [CarSkin]: where a file has it, what it can be, and how it is read from a skin and put into one. */
internal class SkinKey<T : Any>(
    val part: SkinPart, val name: String, val values: SkinValues<T>, val get: (CarSkin) -> T, private val put: CarSkin.(T) -> CarSkin,
) {
    fun set(skin: CarSkin, value: T): CarSkin = skin.put(value)

    override fun toString() = "${part.id}.$name"
}

/** What a theme chooses differently from its base. Each value is of its key's type: only [with] adds one. */
@JvmInline
internal value class SkinChoices private constructor(private val values: Map<SkinKey<*>, Any>) {
    constructor() : this(emptyMap())

    val keys: Set<SkinKey<*>> get() = values.keys

    fun <T : Any> with(key: SkinKey<T>, value: T) = SkinChoices(values + (key to value))
    fun without(key: SkinKey<*>) = SkinChoices(values - key)

    @Suppress("UNCHECKED_CAST")
    operator fun <T : Any> get(key: SkinKey<T>): T? = values[key] as T?

    fun on(skin: CarSkin): CarSkin = values.keys.fold(skin) { s, key -> put(key, s) }

    private fun <T : Any> put(key: SkinKey<T>, skin: CarSkin): CarSkin = get(key)?.let { key.set(skin, it) } ?: skin
}

/** [BarLook.voice] by name: one of the fills, or as the bar's form has it. */
internal enum class VoiceFill(override val id: String, val fill: ButtonFill?) : SkinChoice {
    BAR("bar", null), NONE("none", ButtonFill.NONE), FILLED("filled", ButtonFill.FILLED), OUTLINED("outlined", ButtonFill.OUTLINED),
    GLOSS("gloss", ButtonFill.GLOSS), LIGHT("light", ButtonFill.LIGHT),
}

/** Every choice of a [CarSkin]. A name never changes once released. */
internal object SkinKeys {
    private val list = ArrayList<SkinKey<*>>()
    val all: List<SkinKey<*>> get() = list

    private fun <T : Any> key(part: SkinPart, name: String, values: SkinValues<T>, get: (CarSkin) -> T, put: CarSkin.(T) -> CarSkin) =
        SkinKey(part, name, values, get, put).also { list += it }

    private inline fun <reified T> choice(part: SkinPart, name: String, noinline get: (CarSkin) -> T, noinline put: CarSkin.(T) -> CarSkin)
        where T : Enum<T>, T : SkinChoice = key(part, name, SkinValues.OneOf(enumValues<T>().asList()), get, put)

    private fun flag(part: SkinPart, name: String, get: (CarSkin) -> Boolean, put: CarSkin.(Boolean) -> CarSkin) =
        key(part, name, SkinValues.Flag, get, put)

    val numbers = choice(SkinPart.SKIN, "numbers", { it.numbers }) { copy(numbers = it) }
    val capitals = flag(SkinPart.SKIN, "capitals", { it.capitals }) { copy(capitals = it) }
    val iconDrawing = choice(SkinPart.SKIN, "iconDrawing", { it.icons.drawing }) { copy(icons = icons.copy(drawing = it)) }
    val iconFrame = flag(SkinPart.SKIN, "iconFrame", { it.icons.frame }) { copy(icons = icons.copy(frame = it)) }
    val iconGloss = flag(SkinPart.SKIN, "iconGloss", { it.icons.gloss }) { copy(icons = icons.copy(gloss = it)) }
    val pattern = choice(SkinPart.SKIN, "pattern", { it.background }) { copy(background = it) }

    val bar = choice(SkinPart.LAYOUT, "bar", { it.bar.form }) { copy(bar = bar.copy(form = it)) }
    val place = choice(SkinPart.LAYOUT, "place", { it.bar.place }) { copy(bar = bar.copy(place = it)) }
    val barField = choice(SkinPart.LAYOUT, "barField", { it.bar.field }) { copy(bar = bar.copy(field = it)) }
    val barVoice = choice(SkinPart.LAYOUT, "barVoice", { look -> VoiceFill.entries.first { it.fill == look.bar.voice } }) { copy(bar = bar.copy(voice = it.fill)) }
    val barLine = key(SkinPart.LAYOUT, "barLine", SkinValues.Size(CardLook.MAX_LINE), { it.bar.line }) { copy(bar = bar.copy(line = it)) }
    val openApp = choice(SkinPart.LAYOUT, "openApp", { it.openApp }) { copy(openApp = it) }
    val map = choice(SkinPart.LAYOUT, "map", { it.map }) { copy(map = it) }
    val appList = choice(SkinPart.LAYOUT, "appList", { it.apps.form }) { copy(apps = apps.copy(form = it)) }
    val appColumns = key(SkinPart.LAYOUT, "appColumns", SkinValues.Whole(0..AppsLook.MAX_COLUMNS), { it.apps.columns }) { copy(apps = apps.copy(columns = it)) }
    val appArrows = flag(SkinPart.LAYOUT, "appArrows", { it.apps.arrows }) { copy(apps = apps.copy(arrows = it)) }
    val appFirstRow = flag(SkinPart.LAYOUT, "appFirstRow", { it.apps.firstRow }) { copy(apps = apps.copy(firstRow = it)) }
    val appTiles = flag(SkinPart.LAYOUT, "appTiles", { it.apps.tiles }) { copy(apps = apps.copy(tiles = it)) }

    val surface = choice(SkinPart.OPTIONS, "surface", { it.card.surface }) { copy(card = card.copy(surface = it)) }
    val cardLine = key(SkinPart.OPTIONS, "cardLine", SkinValues.Size(CardLook.MAX_LINE), { it.card.line }) { copy(card = card.copy(line = it)) }
    val cardMarks = flag(SkinPart.OPTIONS, "cardMarks", { it.card.marks }) { copy(card = card.copy(marks = it)) }
    val cardTitle = flag(SkinPart.OPTIONS, "cardTitle", { it.card.title }) { copy(card = card.copy(title = it)) }
    val cardPattern = choice(SkinPart.OPTIONS, "cardPattern", { it.card.pattern }) { copy(card = card.copy(pattern = it)) }
    val cover = choice(SkinPart.OPTIONS, "cover", { it.cover.place }) { copy(cover = cover.copy(place = it)) }
    val coverWash = choice(SkinPart.OPTIONS, "coverWash", { it.cover.wash }) { copy(cover = cover.copy(wash = it)) }
    val coverOneColor = flag(SkinPart.OPTIONS, "coverOneColor", { it.cover.oneColor }) { copy(cover = cover.copy(oneColor = it)) }
    val coverReflection = flag(SkinPart.OPTIONS, "coverReflection", { it.cover.reflection }) { copy(cover = cover.copy(reflection = it)) }
    val progress = choice(SkinPart.OPTIONS, "progress", { it.progress }) { copy(progress = it) }
    val playButton = choice(SkinPart.OPTIONS, "playButton", { it.play.shape }) { copy(play = play.copy(shape = it)) }
    val playFill = choice(SkinPart.OPTIONS, "playFill", { it.play.fill }) { copy(play = play.copy(fill = it)) }
    val skipFill = choice(SkinPart.OPTIONS, "skipFill", { it.play.skips }) { copy(play = play.copy(skips = it)) }
    val playFirst = flag(SkinPart.OPTIONS, "playFirst", { it.play.first }) { copy(play = play.copy(first = it)) }
    val playArrows = flag(SkinPart.OPTIONS, "playArrows", { it.play.arrows }) { copy(play = play.copy(arrows = it)) }
    val playWheel = flag(SkinPart.OPTIONS, "playWheel", { it.play.wheel }) { copy(play = play.copy(wheel = it)) }
    val gauge = choice(SkinPart.OPTIONS, "gauge", { it.gauge }) { copy(gauge = it) }
    val turnColor = choice(SkinPart.OPTIONS, "turnColor", { it.turn.color }) { copy(turn = turn.copy(color = it)) }
    val turnLarge = flag(SkinPart.OPTIONS, "turnLarge", { it.turn.large }) { copy(turn = turn.copy(large = it)) }
    val arrival = choice(SkinPart.OPTIONS, "arrival", { it.turn.arrival }) { copy(turn = turn.copy(arrival = it)) }
    val messages = choice(SkinPart.OPTIONS, "messages", { it.messages }) { copy(messages = it) }
    val motion = choice(SkinPart.OPTIONS, "motion", { it.motion.kind }) { copy(motion = motion.copy(kind = it)) }
    val motionMs = key(SkinPart.OPTIONS, "motionMs", SkinValues.Whole(0..MotionLook.MAX_MS), { it.motion.ms }) { copy(motion = motion.copy(ms = it)) }
}
