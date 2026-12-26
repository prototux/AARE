package net.prototux.aare.privileged

import net.prototux.aare.BuildConfig
import net.prototux.aare.audio.AudioPolicyCapture
import net.prototux.aare.audio.CaptureMethods

/**
 * What a privileged helper accepts from its caller, beyond who the caller is ([HelperCaller]):
 * only what AARE itself sends. Pure, so tested on the JVM; each helper refuses the rest.
 */
object HelperInput {
    private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

    /** Whether [name] has the form of an Android package name (whether it is installed is the helper's to ask). */
    fun packageName(name: String?): Boolean = name != null && PACKAGE_NAME.matches(name)

    private val CLASS_NAME = Regex("\\.?[A-Za-z][A-Za-z0-9_$]*(\\.[A-Za-z0-9_$]+)*")

    /** Whether [name] has the form of a component's name, "package/class". */
    fun component(name: String?): Boolean =
        name != null && '/' in name && packageName(name.substringBefore('/')) && CLASS_NAME.matches(name.substringAfter('/'))

    /** The only keyboard a helper turns on or off: AARE's own. */
    fun carInputMethod(id: String?): Boolean = component(id) && id!!.substringBefore('/') == BuildConfig.APPLICATION_ID

    // KeyEvent.ACTION_DOWN, ACTION_UP
    private val KEY_ACTIONS = setOf(0, 1)
    private const val MAX_FINGERS = 10

    /** A key press or release of a real key: 1 (KEYCODE_UNKNOWN is 0) up to [maxKeyCode] (KeyEvent.getMaxKeyCode). */
    fun key(action: Int, keyCode: Int, maxKeyCode: Int): Boolean = action in KEY_ACTIONS && keyCode in 1..maxKeyCode

    /**
     * A touch of up to [MAX_FINGERS] fingers, each with an id of its own and finite coordinates: the only one's down
     * or up, one of several's (its index is in the action, as in a MotionEvent's), or all of theirs moved or cancelled.
     */
    fun touch(action: Int, ids: IntArray, xs: FloatArray, ys: FloatArray): Boolean {
        val n = ids.size
        if (n !in 1..MAX_FINGERS || xs.size != n || ys.size != n) return false
        if (ids.any { it !in 0..31 } || ids.toSet().size != n || !(xs + ys).all { it.isFinite() }) return false
        val index = action ushr 8
        return when (action and 0xff) {
            0, 1 -> n == 1 && index == 0 // MotionEvent.ACTION_DOWN, ACTION_UP
            2, 3 -> index == 0 // ACTION_MOVE, ACTION_CANCEL
            5, 6 -> n > 1 && index < n // ACTION_POINTER_DOWN, ACTION_POINTER_UP
            else -> false
        }
    }

    /** A margin along a display's edges: from none to 200 pixels, which leaves an app room on any car's screen. */
    fun edgeMargin(px: Int): Boolean = px in 0..200

    /**
     * [v] kept on a display [size] pixels across: a drag that leaves the car's view goes on along
     * its edge (its up comes there too) rather than reaching past the display.
     */
    fun onDisplay(v: Float, size: Int): Float = v.coerceIn(0f, (size - 1).coerceAtLeast(0).toFloat())

    /**
     * The usages an audio policy of AARE's may take from the phone: those of the car's media and
     * guidance channels ([CaptureMethods]). Never a call's (USAGE_VOICE_COMMUNICATION and its
     * signalling), the alarm, the ringtone or the notifications: AARE doesn't capture those, and the
     * helper won't for anyone.
     */
    val POLICY_USAGES: Set<Int> = (CaptureMethods.MEDIA_USAGES + CaptureMethods.GUIDANCE_USAGES).toSet()

    /** At least one usage, each one of [POLICY_USAGES]. */
    fun policyUsages(usages: IntArray?): Boolean = usages != null && usages.isNotEmpty() && usages.all { it in POLICY_USAGES }

    /** PCM as the car's channels and microphone could carry it: 8 to 192 kHz, mono or stereo. */
    fun pcm(sampleRate: Int, channels: Int): Boolean = sampleRate in 8_000..192_000 && channels in 1..2

    /** One of AudioPolicyCapture's volume behaviours. */
    fun policyVolume(volume: Int): Boolean =
        volume == AudioPolicyCapture.VOLUME_AS_IS || volume == AudioPolicyCapture.VOLUME_FULL || volume == AudioPolicyCapture.VOLUME_REPAIR
}
