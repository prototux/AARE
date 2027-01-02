package net.prototux.aare.video

import android.view.View
import android.view.animation.AnimationUtils
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.platform.AndroidUiDispatcher

/**
 * The clock for all that moves in a car screen's UI. The [phone]'s own screen gives the beat, and at
 * 120 Hz half of the frames would be drawn for nothing: a car gets 60 a second at most.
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
