package net.prototux.aare.ui.car

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.CoverLook
import net.prototux.aare.ui.theme.CoverPlace
import net.prototux.aare.ui.theme.ProgressLook

/** What the media card draws of the theme's wishes at its size ([mediaCardPlan]). */
@Immutable
internal data class MediaCardPlan(
    val place: CoverPlace,
    /** The cover's side where it's [CoverPlace.MIDDLE], [CoverPlace.BESIDE] or the one in the middle of a [CoverPlace.ROW]. */
    val cover: Dp = 0.dp,
    /** The round pad's size; 0: the buttons are in a row. */
    val wheel: Dp = 0.dp,
    val progress: ProgressLook = ProgressLook.LINE,
    /** The track's times under the progress. */
    val times: Boolean = false,
    /** Next to the cover, the progress is under the titles there, not across the card. */
    val progressBeside: Boolean = false,
) {
    /** The titles are with the cover at the top, not with the buttons at the bottom. */
    val titlesAtCover: Boolean get() = place == CoverPlace.MIDDLE || place == CoverPlace.ROW || place == CoverPlace.BESIDE
    val centred: Boolean get() = place == CoverPlace.MIDDLE || place == CoverPlace.ROW
}

/** The sizes the plan is made from: the room inside the card's padding, and what has to fit in it. */
internal data class MediaCardSizes(
    val width: Dp,
    val height: Dp,
    val touch: Dp,
    /** The buttons' height: [touch], or a little more where they sink away. */
    val buttons: Dp,
    /** One line of the title and one of what's under it. */
    val title: Dp,
    val subtitle: Dp,
    /** The line with the track's times. */
    val times: Dp,
    /** Between titles, progress and buttons. */
    val gap: Dp,
) {
    val titles: Dp get() = title + subtitle
}

/**
 * Where the cover goes, how large it is, and which buttons there are. Each wish needs its room; without it the next
 * plainer one is taken, down to [CoverPlace.SMALL] (whose own rule is [mediaCardLow]). Buttons are never made smaller for a
 * cover. [hasArt]: the track has a cover; [ownBackground]: the user gave this card a colour or a picture, which a cover from
 * edge to edge would hide; [wheel]: the theme wants the round pad, and the buttons don't sink away.
 */
internal fun mediaCardPlan(look: CoverLook, progress: ProgressLook, wheel: Boolean, hasArt: Boolean, ownBackground: Boolean, s: MediaCardSizes): MediaCardPlan {
    val wanted = if (look.place == CoverPlace.FULL && (!hasArt || ownBackground)) CoverPlace.SMALL else look.place
    val bar = trackProgressHeight(progress, CARD_LINE)
    // A high progress bar only where titles and buttons leave it the room.
    val fits = s.height >= s.titles + s.gap + bar + s.gap + s.buttons
    val drawn = if (fits) progress else ProgressLook.LINE
    val pad = if (wheel) playWheelSize(s.width, s.touch) else 0.dp
    if (pad > 0.dp) {
        // The pad only where the cover the theme wants still fits above it.
        val plan = placeCover(wanted, look.reflection, drawn, pad, s)
        val room = plan.place == wanted && s.height >= leastHeight(plan, s, pad)
        if (room) return plan.copy(wheel = pad)
    }
    return placeCover(wanted, look.reflection, drawn, s.buttons, s)
}

private fun leastHeight(plan: MediaCardPlan, s: MediaCardSizes, buttons: Dp): Dp {
    val below = s.titles + s.gap + trackProgressHeight(plan.progress, CARD_LINE) + s.gap + buttons
    return if (plan.place == CoverPlace.SMALL) SMALL_COVER + below else below
}

private fun placeCover(wanted: CoverPlace, reflection: Boolean, progress: ProgressLook, buttons: Dp, s: MediaCardSizes): MediaCardPlan {
    val small = MediaCardPlan(CoverPlace.SMALL, progress = progress)
    return when (wanted) {
        CoverPlace.SMALL -> small
        CoverPlace.NONE, CoverPlace.FULL -> MediaCardPlan(wanted, progress = progress)
        CoverPlace.MIDDLE -> above(wanted, minOf(s.width * 0.9f, MOST_COVER), LEAST_MIDDLE, s.width * 0.7f, reflection, progress, buttons, s) ?: small
        CoverPlace.ROW -> {
            val most = minOf(s.width * 0.45f, MOST_COVER)
            above(wanted, most, LEAST_ROW, most * 0.9f, reflection, progress, buttons, s) ?: beside(progress, buttons, s) ?: small
        }
        CoverPlace.BESIDE -> beside(progress, buttons, s) ?: small
    }
}

/** A cover above its titles: [most] large at most, at least [least], and the times only where it stays [timesFrom] large with them. */
private fun above(
    place: CoverPlace, most: Dp, least: Dp, timesFrom: Dp, reflection: Boolean, progress: ProgressLook, buttons: Dp, s: MediaCardSizes,
): MediaCardPlan? {
    val room = s.height - COVER_GAP - s.titles - s.gap - trackProgressHeight(progress, CARD_LINE) - s.gap - buttons
    fun size(room: Dp) = minOf(most, room / (if (reflection) 1f + REFLECTION else 1f))
    val withTimes = size(room - s.times)
    return when {
        progress.hasTimes && withTimes >= maxOf(least, timesFrom) -> MediaCardPlan(place, withTimes, progress = progress, times = true)
        size(room) >= least -> MediaCardPlan(place, size(room), progress = progress)
        else -> null
    }
}

/** A cover with its titles beside it; null where they wouldn't have the width to be read. */
private fun beside(progress: ProgressLook, buttons: Dp, s: MediaCardSizes): MediaCardPlan? {
    val most = minOf(s.width * 0.3f, MOST_BESIDE)
    val bar = trackProgressHeight(progress, CARD_LINE)
    // What is left above the buttons, and above a progress bar across the card.
    val above = s.height - s.gap - buttons
    val aboveBar = above - s.gap - bar
    fun wide(cover: Dp) = s.width - cover - BESIDE_GAP >= LEAST_TITLES
    fun plan(cover: Dp, times: Boolean, progressBeside: Boolean) =
        MediaCardPlan(CoverPlace.BESIDE, cover, progress = progress, times = times, progressBeside = progressBeside)
    val small = minOf(most, maxOf(s.titles, LEAST_BESIDE))
    val withTimes = minOf(most, aboveBar - s.times)
    val across = minOf(most, aboveBar)
    val whole = minOf(most, above)
    val barBeside = above >= s.titles + BESIDE_BAR_GAP + bar && whole >= LEAST_BESIDE && wide(whole)
    return when {
        // A thin line is part of the titles; anything higher is for the whole width, if there's the height.
        progress == ProgressLook.LINE && barBeside -> plan(whole, times = false, progressBeside = true)
        progress.hasTimes && withTimes >= most && withTimes >= LEAST_BESIDE && aboveBar - s.times >= s.titles && wide(withTimes) -> plan(withTimes, times = true, progressBeside = false)
        across >= small && across >= LEAST_BESIDE && aboveBar >= s.titles && wide(across) -> plan(across, times = false, progressBeside = false)
        barBeside -> plan(whole, times = false, progressBeside = true)
        else -> null
    }
}

/** Whether a low card ([mediaCardLow]) has the width for cover, titles and buttons in one row, where the theme wants the cover beside the titles. */
internal fun mediaCardInRow(look: CoverLook, plan: MediaCardPlan, s: MediaCardSizes): Boolean =
    look.place == CoverPlace.BESIDE && plan.place == CoverPlace.SMALL &&
        s.width >= ROW_COVER + BESIDE_GAP * 2 + LEAST_TITLES + s.touch * 3

private val ROW_COVER = 80.dp

/** With a plain line the card is as simple as AARE's own, which has no times. */
private val ProgressLook.hasTimes: Boolean get() = this != ProgressLook.LINE && this != ProgressLook.RING

/** The title can have a second line beside the cover where the cover is high enough for it. */
internal fun MediaCardPlan.titleLines(s: MediaCardSizes): Int {
    if (place != CoverPlace.BESIDE) return 1
    val bar = if (progressBeside) BESIDE_BAR_GAP + trackProgressHeight(progress, CARD_LINE) else 0.dp
    return if (cover >= s.title * 2 + s.subtitle + bar) 2 else 1
}

/** From where down a card of [height] has text and buttons, for the shade of a cover behind them. */
internal fun MediaCardPlan.textFrom(height: Dp, pad: Dp, s: MediaCardSizes): Float {
    if (height <= 0.dp) return 0f
    val below = s.titles + s.gap + trackProgressHeight(progress, CARD_LINE) + s.gap + (if (wheel > 0.dp) wheel else s.buttons) + pad
    return (1f - below / height).coerceIn(0f, 1f)
}

/** The plain progress line's height on the card. */
internal val CARD_LINE = 6.dp
/** Between a cover and the titles under it. */
internal val COVER_GAP = 14.dp
internal val BESIDE_GAP = 16.dp
internal val BESIDE_BAR_GAP = 10.dp
private val SMALL_COVER = 72.dp
private val MOST_COVER = 300.dp
private val LEAST_MIDDLE = 112.dp
private val LEAST_ROW = 88.dp
private val MOST_BESIDE = 200.dp
private val LEAST_BESIDE = 64.dp
/** Titles narrower than this are cut after a word. */
private val LEAST_TITLES = 110.dp
