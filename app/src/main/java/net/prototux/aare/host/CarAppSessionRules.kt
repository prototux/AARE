package net.prototux.aare.host

import androidx.car.app.model.Template
import androidx.car.app.model.TemplateWrapper
import net.prototux.aare.host.CarAppConnection.Status

/*
 * What a hosted app is told, and in which order, when it is shown or hidden, when its slot or its map
 * surface comes or changes, and what follows a new map size or the app's death. Decisions only: no binder,
 * no handler. CarAppConnection asks, then runs the calls in the order given, on its main thread.
 */

/** One step of showing or hiding an app. */
internal enum class VisibilityCall {
    START, RESUME,
    /** The surface it kept (or got) while hidden, as a new onSurfaceAvailable. */
    SEND_SURFACE,
    /** Its surface is gone, said before it stops ([AppQuirks.SURFACE_GONE_WHEN_HIDDEN]). */
    SURFACE_GONE,
    PAUSE, STOP,
}

/**
 * The calls for an app that is now [visible], in order; none when it is already in that state
 * ([started]). An app that tears down its renderer on stop ([goneWhenHidden]) is told its surface
 * is gone before it stops, once per surface ([surfaceGoneSent]), and only when it took one
 * ([hasSurface] and [hasSurfaceCallback]). Shown again, any app with a surface is offered it.
 */
internal fun visibilityCalls(
    visible: Boolean,
    started: Boolean,
    hasSurface: Boolean,
    hasSurfaceCallback: Boolean,
    surfaceGoneSent: Boolean,
    goneWhenHidden: Boolean,
): List<VisibilityCall> = when {
    visible && !started -> listOfNotNull(
        VisibilityCall.START, VisibilityCall.RESUME,
        VisibilityCall.SEND_SURFACE.takeIf { hasSurface },
    )
    !visible && started -> listOfNotNull(
        VisibilityCall.SURFACE_GONE.takeIf { hasSurface && hasSurfaceCallback && !surfaceGoneSent && goneWhenHidden },
        VisibilityCall.PAUSE, VisibilityCall.STOP,
    )
    else -> emptyList()
}

/** The room an app has on the screen, in dp: its configuration's screen size. */
internal data class SlotRoom(val widthDp: Int, val heightDp: Int) {
    val smallestDp: Int get() = minOf(widthDp, heightDp)
    val landscape: Boolean get() = widthDp >= heightDp
}

/**
 * The room of a slot of [widthPx] x [heightPx] (full screen beside the bar, a split pane, the
 * dashboard's map card), or [whole], the car screen's content area, for an app not laid out yet.
 */
internal fun slotRoom(widthPx: Int, heightPx: Int, dpi: Int, whole: SlotRoom): SlotRoom =
    if (widthPx <= 0 || heightPx <= 0 || dpi <= 0) whole else SlotRoom(widthPx * 160 / dpi, heightPx * 160 / dpi)

/** What the host decides in an app's configuration. */
internal data class AppConfig(val room: SlotRoom, val dpi: Int, val night: Boolean)

/**
 * Whether the app is given [now], having [told]. Only once it is up: an app whose session doesn't
 * exist yet answers a configuration change with a failure, and a failure ends a start. What changed
 * in the meantime goes out when it is ready.
 */
internal fun configurationDue(status: Status, told: AppConfig?, now: AppConfig): Boolean =
    status == Status.READY && told != now

/** A map surface's size, as the app is told it. */
internal data class SurfaceSize(val width: Int, val height: Int, val dpi: Int)

/** Whether an app that sizes its map once, from its session's first surface ([first]), needs a new session for [now]. */
internal fun mapNeedsNewSession(first: SurfaceSize, now: SurfaceSize): Boolean = first != now

/** Who holds the app's map surface when a surface arrives. */
internal enum class SurfaceHolder { NONE, SAME_OWNER, OTHER_OWNER }

/** One step of taking a map surface. */
internal enum class SurfaceCall {
    /** The other owner's surface goes first, the way it goes when that owner gives it up. */
    RELEASE_OTHER_OWNER,
    /** The same owner's surface at its previous size is gone. */
    DESTROY_OLD,
    /** The new surface becomes the app's. */
    KEEP_NEW,
    SEND_NEW,
    /** A hidden app already told its surface is gone: the new one waits until it is shown. */
    HOLD_UNTIL_SHOWN,
    /** Look again once the size has settled ([resizeRestart]). */
    RESIZE_CHECK,
}

/**
 * The steps for a surface of [newSize], in order. [previousSize] is the surface held until now,
 * [surfaceGoneSent] whether the app was told that one is gone when it was hidden. Apps that render
 * through a display of their own size it once per surface and never follow a second
 * onSurfaceAvailable: the same owner's surface at another size is destroyed first, so they build it
 * afresh. [sizedOnce]: [TemplateQuirks.mapSizedOnce].
 *
 * The new surface is held back on [surfaceGoneSent] alone, whether or not the app is on screen by
 * now: it goes out with the next show, as the connection always did.
 */
internal fun surfaceCalls(
    holder: SurfaceHolder,
    previousSize: SurfaceSize?,
    newSize: SurfaceSize,
    surfaceGoneSent: Boolean,
    sizedOnce: Boolean,
): List<SurfaceCall> {
    val resized = holder == SurfaceHolder.SAME_OWNER && previousSize != null && previousSize != newSize
    return listOfNotNull(
        SurfaceCall.RELEASE_OTHER_OWNER.takeIf { holder == SurfaceHolder.OTHER_OWNER },
        SurfaceCall.DESTROY_OLD.takeIf { resized && !surfaceGoneSent },
        SurfaceCall.KEEP_NEW,
        if (surfaceGoneSent) SurfaceCall.HOLD_UNTIL_SHOWN else SurfaceCall.SEND_NEW,
        SurfaceCall.RESIZE_CHECK.takeIf { sizedOnce },
    )
}

/**
 * Whether an app that sizes its map once gets a new session now: only a running one, whose session
 * got a surface ([firstSize]) of another size than the one it has now ([nowSize]).
 */
internal fun resizeRestart(status: Status, firstSize: SurfaceSize?, nowSize: SurfaceSize?): Boolean =
    status == Status.READY && firstSize != null && nowSize != null && mapNeedsNewSession(firstSize, nowSize)

/**
 * Whether [resizeRestart] waits: while the driver tries layouts ([trying]), whose sizes pass, and for
 * one more settling time after ([waited]: it waited for that the last time), as the map takes its
 * place in the layout they picked only once the shelf is gone.
 */
internal fun resizeWaits(trying: Boolean, waited: Boolean): Boolean = trying || waited

/** How long an app must have been up for a crash to start the reconnect count afresh. */
internal const val STABLE_MS = 60_000L

/** The reconnects already used before this crash: none once it ran [STABLE_MS] since it came up. */
internal fun retriesAfterCrash(retries: Int, upMs: Long) = if (upMs >= STABLE_MS) 0 else retries

/** What follows an app's death. [retries] is the reconnect count to keep from here on. */
internal sealed interface AfterDeath {
    /** Not running, or this death was handled already. */
    data object Ignored : AfterDeath
    /** Off screen: it stays stopped until it is opened again. */
    data class StayStopped(val retries: Int) : AfterDeath
    data class Reconnect(val retries: Int, val delayMs: Long) : AfterDeath
    /** On screen and out of reconnects: the driver is told the app is the trouble. */
    data class GiveUp(val retries: Int) : AfterDeath
}

/** A death that changes nothing: the app isn't running, or this death was handled already (the death recipient and the disconnect both report one crash). */
internal fun deathIgnored(status: Status): Boolean = status == Status.IDLE || status == Status.FAILED

/** Reconnects in a row before an app on screen is given up. */
internal const val MAX_RECONNECTS = 3

/**
 * An app died [upMs] after it came up (0 when it never did since its last crash), with [retries]
 * reconnects used. While it's on screen it is reconnected a few times, each after a second more
 * than the one before; the count starts afresh once it ran [STABLE_MS]. Off screen nothing is counted.
 */
internal fun afterDeath(status: Status, visible: Boolean, retries: Int, upMs: Long): AfterDeath {
    if (deathIgnored(status)) return AfterDeath.Ignored
    val used = retriesAfterCrash(retries, upMs)
    if (!visible) return AfterDeath.StayStopped(used)
    val next = used + 1
    return if (used < MAX_RECONNECTS) AfterDeath.Reconnect(next, 1_000L * next) else AfterDeath.GiveUp(next)
}

/**
 * The template an app answered with and its id, or null when it left one of them out: the library
 * passes such an answer on, and throws only when they are read.
 */
internal fun contentOf(wrapper: TemplateWrapper): Pair<Template, String>? =
    try { wrapper.template to wrapper.id } catch (_: NullPointerException) { null }
