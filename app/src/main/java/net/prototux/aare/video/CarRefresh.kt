package net.prototux.aare.video

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.display.VirtualDisplayConfig
import android.os.Build
import android.view.Surface
import android.view.View
import android.view.animation.AnimationUtils
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.platform.AndroidUiDispatcher

/** The most frames a second a car's screen is ever sent: the protocol knows 30 and 60. */
internal const val CAR_FPS = 60

/**
 * A virtual display for an app on the car's screen, at [CAR_FPS]. By itself one refreshes like the phone's own
 * screen, at 120 Hz while that is on, and the app draws them all. Before Android 14 a display can't be told.
 *
 * Not for the car's screen itself: of a slower display the system takes only what comes on that one's own
 * beats, and a frame drawn between them is lost if none follows. There the UI keeps to the rate by itself ([CarFrameClock]).
 */
internal fun DisplayManager.createAppDisplay(name: String, width: Int, height: Int, densityDpi: Int, surface: Surface?, flags: Int): VirtualDisplay? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val config = VirtualDisplayConfig.Builder(name, width, height, densityDpi).setFlags(flags).setRequestedRefreshRate(CAR_FPS.toFloat())
        if (surface != null) config.setSurface(surface)
        runCatching { createVirtualDisplay(config.build()) }.getOrNull()?.let { return it }
    }
    return createVirtualDisplay(name, width, height, densityDpi, surface, flags)
}

/**
 * The clock for all that moves in a car screen's UI, in [root]. The phone's own screen gives the beat, and at
 * 120 Hz half of the frames would be drawn for nothing: the car gets [CAR_FPS] at most.
 */
internal class CarFrameClock(root: View) : MonotonicFrameClock {
    private val phone = checkNotNull(AndroidUiDispatcher.Main[MonotonicFrameClock])
    private val pace = CarPace()

    init {
        // Within a frame this is the time of its beat, not of the call.
        root.viewTreeObserver.addOnDrawListener { pace.drawn(AnimationUtils.currentAnimationTimeMillis()) }
    }

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        while (true) {
            var result: Result<R>? = null
            phone.withFrameNanos { if (pace.isDue(it / 1_000_000)) result = Result.success(onFrame(it)) }
            result?.let { return it.getOrThrow() }
        }
    }
}

/**
 * Which beats of the phone's screen are the UI's own: at 120 Hz every other one, at 60 and 90 Hz all of them. An
 * app's map in it is drawn when that has a new picture, so the UI moves on in the same frames, or the two of
 * them in turns would make it 120 again. Times are in milliseconds.
 */
internal class CarPace {
    private var drawn = 0L
    private var last = 0L

    fun drawn(at: Long) { drawn = at }

    /** Asked with each [beat] for which something waits. The second rule: a map drawn with each beat doesn't stop the rest. */
    fun isDue(beat: Long): Boolean = (beat - drawn >= APART || beat - last >= 2 * APART).also { if (it) last = beat }

    private companion object {
        /** More than from beat to beat at 120 Hz (8.3), less than at 90 (11.1). */
        const val APART = 10L
    }
}
