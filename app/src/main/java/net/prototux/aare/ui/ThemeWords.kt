package net.prototux.aare.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import net.prototux.aare.R
import net.prototux.aare.ui.theme.AppsForm
import net.prototux.aare.ui.theme.ArrivalLook
import net.prototux.aare.ui.theme.BarField
import net.prototux.aare.ui.theme.BarForm
import net.prototux.aare.ui.theme.BarPlace
import net.prototux.aare.ui.theme.ButtonFill
import net.prototux.aare.ui.theme.CoverPlace
import net.prototux.aare.ui.theme.CoverWash
import net.prototux.aare.ui.theme.GaugeLook
import net.prototux.aare.ui.theme.IconDrawing
import net.prototux.aare.ui.theme.MapLook
import net.prototux.aare.ui.theme.MessageLook
import net.prototux.aare.ui.theme.Motion
import net.prototux.aare.ui.theme.Numbers
import net.prototux.aare.ui.theme.OpenMark
import net.prototux.aare.ui.theme.Pattern
import net.prototux.aare.ui.theme.PlayShape
import net.prototux.aare.ui.theme.ProgressLook
import net.prototux.aare.ui.theme.SkinKey
import net.prototux.aare.ui.theme.SkinKeys
import net.prototux.aare.ui.theme.Surface
import net.prototux.aare.ui.theme.TurnColor
import net.prototux.aare.ui.theme.VoiceFill

/** One thing a [SkinKey] can be, in words; [number] goes into the text where it has a place for one. */
internal class Word<T>(val value: T, val text: Int, val number: Int = 0)

/** A [SkinKey] on the phone's pages: its [title], and its choices in words. None: a switch. */
internal class SkinWords<T : Any>(val key: SkinKey<T>, val title: Int, val choices: List<Word<T>> = emptyList()) {
    /** Where [value] is among the [choices], or what comes closest: a theme file can have any size. */
    fun indexOf(value: T): Int = choices.indexOfFirst { it.value == value }.takeIf { it >= 0 }
        ?: choices.indices.minByOrNull { abs(choices[it].value.size - value.size) } ?: 0

    private val T.size: Float get() = when (this) { is Int -> toFloat(); is Dp -> this.value; else -> 0f }
}

/** Skin keys under one [title] (0: none) on a page. */
internal class WordGroup(val title: Int, val words: List<SkinWords<*>>)

/** Every choice of a theme in plain words, in the order and groups of the pages that change it. */
internal object ThemeWords {
    private val fills = listOf(
        Word(ButtonFill.NONE, R.string.theme_fill_none), Word(ButtonFill.FILLED, R.string.theme_fill_filled), Word(ButtonFill.OUTLINED, R.string.theme_fill_outlined),
        Word(ButtonFill.GLOSS, R.string.theme_glossy), Word(ButtonFill.LIGHT, R.string.theme_fill_light),
    )
    private val lines = listOf(Word(0.dp, R.string.theme_none), Word(1.dp, R.string.theme_line_thin), Word(2.dp, R.string.theme_line_medium), Word(3.dp, R.string.theme_line_thick))
    private val patterns = listOf(
        Word(Pattern.NONE, R.string.theme_none), Word(Pattern.CONTOURS, R.string.theme_pattern_contours), Word(Pattern.WEAVE, R.string.theme_pattern_weave),
        Word(Pattern.BRUSHED, R.string.theme_pattern_brushed), Word(Pattern.CURVES, R.string.theme_pattern_curves),
    )

    val skin = listOf(
        WordGroup(R.string.theme_group_text, listOf(
            SkinWords(SkinKeys.numbers, R.string.theme_numbers, listOf(Word(Numbers.TEXT, R.string.theme_numbers_text), Word(Numbers.SEGMENTS, R.string.theme_numbers_segments))),
            SkinWords(SkinKeys.capitals, R.string.theme_capitals),
        )),
        WordGroup(R.string.theme_group_icons, listOf(
            SkinWords(SkinKeys.iconDrawing, R.string.theme_icons_drawing, listOf(
                Word(IconDrawing.PICTURE, R.string.theme_icons_picture), Word(IconDrawing.TINTED, R.string.theme_icons_tinted), Word(IconDrawing.SYMBOL, R.string.theme_icons_symbol))),
            SkinWords(SkinKeys.iconFrame, R.string.theme_icons_frame),
            SkinWords(SkinKeys.iconGloss, R.string.theme_icons_gloss),
        )),
        WordGroup(R.string.theme_group_background, listOf(SkinWords(SkinKeys.pattern, R.string.theme_pattern, patterns))),
    )

    val layout = listOf(
        WordGroup(R.string.theme_group_bar, listOf(
            SkinWords(SkinKeys.place, R.string.theme_bar_place, listOf(Word(BarPlace.DRIVER, R.string.theme_bar_driver), Word(BarPlace.BOTTOM, R.string.setup_choice_bottom))),
            SkinWords(SkinKeys.bar, R.string.theme_bar_form, listOf(
                Word(BarForm.STRIP, R.string.theme_bar_strip), Word(BarForm.PILL, R.string.theme_bar_pill), Word(BarForm.SHELF, R.string.theme_bar_shelf))),
            SkinWords(SkinKeys.barField, R.string.theme_bar_field, listOf(
                Word(BarField.NONE, R.string.theme_none), Word(BarField.PILL, R.string.theme_bar_field_pill), Word(BarField.DISPLAY, R.string.theme_bar_field_display))),
            SkinWords(SkinKeys.openApp, R.string.theme_open_app, listOf(
                Word(OpenMark.TINT, R.string.theme_open_tint), Word(OpenMark.TICK, R.string.theme_open_tick), Word(OpenMark.LINE, R.string.theme_open_line),
                Word(OpenMark.LIGHT, R.string.theme_open_light), Word(OpenMark.FRAME, R.string.theme_open_frame), Word(OpenMark.FILLED, R.string.theme_fill_filled))),
            SkinWords(SkinKeys.barVoice, R.string.theme_bar_voice, listOf(Word(VoiceFill.BAR, R.string.theme_bar_voice_bar)) + fills.map { f -> Word(VoiceFill.entries.first { it.fill == f.value }, f.text) }),
            SkinWords(SkinKeys.barLine, R.string.theme_bar_line, lines),
        )),
        WordGroup(R.string.theme_group_map, listOf(
            SkinWords(SkinKeys.map, R.string.theme_map, listOf(Word(MapLook.CARD, R.string.theme_map_card), Word(MapLook.EDGES, R.string.theme_map_edges))),
        )),
        WordGroup(R.string.theme_group_apps, listOf(
            SkinWords(SkinKeys.appList, R.string.theme_apps_form, listOf(
                Word(AppsForm.FULL, R.string.theme_apps_full), Word(AppsForm.DRAWER, R.string.theme_apps_drawer), Word(AppsForm.PAGES, R.string.theme_apps_pages))),
            SkinWords(SkinKeys.appColumns, R.string.theme_apps_columns, listOf(Word(0, R.string.theme_apps_columns_fit)) + (3..8).map { Word(it, R.string.theme_apps_columns_number, it) }),
            SkinWords(SkinKeys.appArrows, R.string.theme_apps_arrows),
            SkinWords(SkinKeys.appFirstRow, R.string.theme_apps_first_row),
            SkinWords(SkinKeys.appTiles, R.string.theme_apps_tiles),
        )),
    )

    val options = listOf(
        WordGroup(R.string.theme_group_cards, listOf(
            SkinWords(SkinKeys.surface, R.string.theme_surface, listOf(
                Word(Surface.SOLID, R.string.theme_surface_solid), Word(Surface.GLASS, R.string.theme_surface_glass), Word(Surface.GLOSS, R.string.theme_glossy))),
            SkinWords(SkinKeys.cardLine, R.string.theme_card_line, lines),
            SkinWords(SkinKeys.cardMarks, R.string.theme_card_marks),
            SkinWords(SkinKeys.cardTitle, R.string.theme_card_title),
            SkinWords(SkinKeys.cardPattern, R.string.theme_card_pattern, patterns),
        )),
        WordGroup(R.string.theme_group_cover, listOf(
            SkinWords(SkinKeys.cover, R.string.theme_cover, listOf(
                Word(CoverPlace.SMALL, R.string.theme_cover_small), Word(CoverPlace.MIDDLE, R.string.theme_cover_middle), Word(CoverPlace.FULL, R.string.theme_cover_full),
                Word(CoverPlace.BESIDE, R.string.theme_cover_beside), Word(CoverPlace.ROW, R.string.theme_cover_row), Word(CoverPlace.NONE, R.string.theme_none))),
            SkinWords(SkinKeys.coverWash, R.string.theme_wash, listOf(
                Word(CoverWash.NONE, R.string.theme_wash_none), Word(CoverWash.FADED, R.string.theme_wash_faded), Word(CoverWash.TONE, R.string.theme_wash_tone), Word(CoverWash.BLUR, R.string.theme_wash_blur))),
            SkinWords(SkinKeys.coverOneColor, R.string.theme_cover_one_color),
            SkinWords(SkinKeys.coverReflection, R.string.theme_cover_reflection),
        )),
        WordGroup(R.string.theme_group_play, listOf(
            SkinWords(SkinKeys.playButton, R.string.theme_play_shape, listOf(
                Word(PlayShape.ROUND, R.string.theme_shape_round), Word(PlayShape.WIDE, R.string.theme_play_wide), Word(PlayShape.SQUARE, R.string.theme_shape_square))),
            SkinWords(SkinKeys.playFill, R.string.theme_play_fill, fills),
            SkinWords(SkinKeys.skipFill, R.string.theme_skip_fill, fills),
            SkinWords(SkinKeys.playFirst, R.string.theme_play_first),
            SkinWords(SkinKeys.playArrows, R.string.theme_play_arrows),
            SkinWords(SkinKeys.playWheel, R.string.theme_play_wheel),
            SkinWords(SkinKeys.progress, R.string.theme_progress, listOf(
                Word(ProgressLook.LINE, R.string.theme_progress_line), Word(ProgressLook.WAVE, R.string.theme_progress_wave), Word(ProgressLook.BLOCKS, R.string.theme_progress_blocks),
                Word(ProgressLook.TUBE, R.string.theme_progress_tube), Word(ProgressLook.RING, R.string.theme_progress_ring))),
        )),
        WordGroup(R.string.theme_group_route, listOf(
            SkinWords(SkinKeys.gauge, R.string.theme_gauge, listOf(
                Word(GaugeLook.PLAIN, R.string.theme_gauge_plain), Word(GaugeLook.NEEDLE, R.string.theme_gauge_needle), Word(GaugeLook.BLOCKS, R.string.theme_progress_blocks))),
            SkinWords(SkinKeys.turnColor, R.string.theme_turn_color, listOf(Word(TurnColor.APP, R.string.theme_turn_app), Word(TurnColor.THEME, R.string.accent_theme))),
            SkinWords(SkinKeys.turnLarge, R.string.theme_turn_large),
            SkinWords(SkinKeys.arrival, R.string.theme_arrival, listOf(Word(ArrivalLook.ROW, R.string.theme_arrival_row), Word(ArrivalLook.COLUMNS, R.string.theme_arrival_columns))),
        )),
        WordGroup(R.string.theme_group_messages, listOf(
            SkinWords(SkinKeys.messages, R.string.theme_messages, listOf(
                Word(MessageLook.BANNER, R.string.theme_messages_banner), Word(MessageLook.CARD, R.string.theme_messages_card), Word(MessageLook.STRIP, R.string.theme_messages_strip))),
        )),
        WordGroup(R.string.theme_group_motion, listOf(
            SkinWords(SkinKeys.motion, R.string.theme_motion, listOf(
                Word(Motion.NONE, R.string.theme_motion_none), Word(Motion.FADE, R.string.theme_motion_fade), Word(Motion.SLIDE, R.string.theme_motion_slide))),
            SkinWords(SkinKeys.motionMs, R.string.theme_motion_speed, listOf(
                Word(90, R.string.theme_motion_fast), Word(160, R.string.theme_motion_normal), Word(300, R.string.theme_motion_slow))),
        )),
    )

    /** For the search: what is on a page made of these. */
    fun titles(groups: List<WordGroup>): List<Int> = groups.flatMap { g -> g.words.map { it.title } }
}
