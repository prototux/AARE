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
 * From how many frames a second on the encoder drops some. Not [CAR_FPS] itself: a phone's 120 Hz are 120.1, half of
 * them more than 60, and the system's limit takes no frame more than 2 ms early. The frames came ever closer to
 * that, and then for seconds at a time up to 15 of 60 were dropped.
 */
internal const val ENCODER_MAX_FPS = CAR_FPS * 1.1f

/**
 * A virtual display for an app on the car's screen, at [CAR_FPS]. By itself one refreshes like the phone's own
 * screen, at 120 Hz while that is on, and the app draws them all. Before Android 14 a display can't be told.
 *
 * Not for the car's screen itself: of a slower display the system takes only what comes on that one's own
 * beats, and a frame drawn between them is lost if none follows. There the UI keeps to the rate by itself ([CarFrameClock]).
 *
 * [fps] is another rate only for a phone whose beats can't be put right ([PhoneBeats]).
 */
internal fun DisplayManager.createAppDisplay(name: String, width: Int, height: Int, densityDpi: Int, surface: Surface?, flags: Int, fps: Float = CAR_FPS.toFloat()): VirtualDisplay? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val config = VirtualDisplayConfig.Builder(name, width, height, densityDpi).setFlags(flags).setRequestedRefreshRate(fps)
        if (surface != null) config.setSurface(surface)
        runCatching { createVirtualDisplay(config.build()) }.getOrNull()?.let { return it }
    }
    return createVirtualDisplay(name, width, height, densityDpi, surface, flags)
}

/**
 * The clock for all that moves in a car screen's UI. The [phone]'s own screen gives the beat, and at
 * 120 Hz half of the frames would be drawn for nothing: the car gets [CAR_FPS] at most.
 *
 * The pace goes by [now], within a frame the time of its beat. The time a frame comes with is only for what
 * moves in it: once frames have queued up, Android 16 and later sets that one beat back until nothing moves any
 * more. Against the time of the last drawing it made two beats look like one, and the UI waited for a third.
 */
internal class CarFrameClock(private val phone: MonotonicFrameClock, private val now: () -> Long) : MonotonicFrameClock {
    private val pace = CarPace()

    constructor(root: View) : this(checkNotNull(AndroidUiDispatcher.Main[MonotonicFrameClock]), AnimationUtils::currentAnimationTimeMillis) {
        root.viewTreeObserver.addOnDrawListener { drawn() }
    }

    fun drawn() = pace.drawn(now())

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        while (true) {
            var result: Result<R>? = null
            phone.withFrameNanos { if (pace.isDue(now())) result = Result.success(onFrame(it)) }
            result?.let { return it.getOrThrow() }
        }
    }
}

/** The pictures of launched apps in the UI. Main thread. */
internal object AppPictures {
    /** Told in the very frame of the UI in which one is drawn, with its time (nanoseconds): what moves by itself moves along then. */
    val watchers = mutableSetOf<(Long) -> Unit>()

    fun drawn(at: Long) = watchers.toList().forEach { it(at) }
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
