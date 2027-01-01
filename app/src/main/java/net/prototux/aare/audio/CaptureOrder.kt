package net.prototux.aare.audio

/**
 * The one copy of the capture fallback order, and what each car channel does with the method it
 * gets: for the session (SessionSound.startAudio) and the car audio screen alike. Pure, so the order
 * is tested; [CaptureMethods.env] reads what the phone offers.
 */
object CaptureOrder {
    /** What the phone offers right now. */
    data class Env(
        /** AARE holds MODIFY_AUDIO_ROUTING itself (the privileged install). */
        val privileged: Boolean,
        /** Shizuku runs and AARE may use it, on Android 12+ ([net.prototux.aare.privileged.PrivilegedState.audioShizuku]). */
        val shizuku: Boolean,
        /** The user allowed root and su hasn't refused it since, on Android 12+ ([net.prototux.aare.privileged.PrivilegedState.audioRoot]). */
        val root: Boolean,
        /** A screen-capture consent is held, on Android 10+ (capturing other apps' sound came then). */
        val playbackCapture: Boolean,
    )

    /** What one car channel does. */
    sealed interface Plan {
        /** Capture with [method]. */
        data class Capture(val method: CaptureMethod) : Plan
        /** Leave the channel unused: the media channel carries its sound, or there is none to give it. */
        data object Skip : Plan
        /** No method at all: the media channel tells the driver to set one up. */
        data object NoMethod : Plan
    }

    /** The audio-policy methods: music and navigation voice apart, each channel with its usages. */
    val POLICY = setOf(CaptureMethod.AUDIO_POLICY, CaptureMethod.SHIZUKU_POLICY, CaptureMethod.ROOT_POLICY)

    /**
     * The methods whose failure also moves the other channel to the next method: the next one may
     * be a mixed stream, which needs the media channel alone, or navigation voice would play twice.
     */
    val FAILURE_MOVES_BOTH = setOf(CaptureMethod.SHIZUKU_POLICY, CaptureMethod.ROOT_POLICY)

    /** The order automatic tries: root ahead of Shizuku (owner's choice), each splitting before mixing. */
    val ORDER = listOf(
        CaptureMethod.AUDIO_POLICY,
        CaptureMethod.ROOT_POLICY,
        CaptureMethod.SHIZUKU_POLICY,
        CaptureMethod.SHIZUKU,
        CaptureMethod.PLAYBACK_CAPTURE,
    )

    /** What [method] records with in [env]: any one of them is enough ([offers]), and worth another try when it arrives ([CaptureReplan]). */
    fun means(env: Env, method: CaptureMethod): List<Boolean> = when (method) {
        CaptureMethod.AUDIO_POLICY -> listOf(env.privileged)
        CaptureMethod.ROOT_POLICY -> listOf(env.root)
        CaptureMethod.SHIZUKU_POLICY -> listOf(env.shizuku)
        CaptureMethod.SHIZUKU -> listOf(env.root, env.shizuku)
        CaptureMethod.PLAYBACK_CAPTURE -> listOf(env.playbackCapture)
    }

    /** Whether [env] has what [method] needs. */
    fun offers(env: Env, method: CaptureMethod): Boolean = means(env, method).any { it }

    /** The helper the mixed-stream method ([CaptureMethod.SHIZUKU], Shizuku or root) records with. */
    enum class MixedHelper { ROOT, SHIZUKU }

    /**
     * Which helper [CaptureMethod.SHIZUKU] uses, given the methods that already [failed] in this
     * session: root ahead of Shizuku, as in [ORDER], unless root's own method failed and Shizuku is
     * there (the root helper didn't start, or root is refused: both methods run the same helper).
     * Root no longer usable is no longer in [env]. Null when neither is offered.
     */
    fun mixedHelper(env: Env, failed: Set<CaptureMethod>): MixedHelper? = when {
        env.root && (!env.shizuku || CaptureMethod.ROOT_POLICY !in failed) -> MixedHelper.ROOT
        env.shizuku -> MixedHelper.SHIZUKU
        else -> null
    }

    /**
     * The method to use: the first [env] offers in [ORDER], skipping [exclude] (methods that already
     * failed). With [forced], that method or none: a forced method never falls back.
     */
    fun best(env: Env, exclude: Set<CaptureMethod> = emptySet(), forced: CaptureMethod? = null): CaptureMethod? =
        (if (forced != null) listOf(forced) else ORDER).firstOrNull { it !in exclude && offers(env, it) }

    /**
     * What the media or the guidance channel does with [method]. [singleChannel]: the head unit
     * wants navigation voice mixed into the music (vehicles.json), so its guidance channel stays
     * unused. Only the audio-policy methods keep navigation voice apart; the others have one mixed
     * stream (or media only), which goes to the media channel.
     */
    fun plan(method: CaptureMethod?, guidance: Boolean, singleChannel: Boolean): Plan = when {
        guidance && singleChannel -> Plan.Skip
        method == null -> if (guidance) Plan.Skip else Plan.NoMethod
        guidance && method !in POLICY -> Plan.Skip
        else -> Plan.Capture(method)
    }

    /**
     * The usages an audio-policy capture takes for one channel. Without a guidance channel in the
     * car ([carHasGuidance] false, or [singleChannel]), navigation voice goes with the music.
     */
    fun policyUsages(guidance: Boolean, singleChannel: Boolean, carHasGuidance: Boolean): IntArray = when {
        guidance -> CaptureMethods.GUIDANCE_USAGES
        carHasGuidance && !singleChannel -> CaptureMethods.MEDIA_USAGES
        else -> CaptureMethods.MEDIA_USAGES + CaptureMethods.GUIDANCE_USAGES
    }
}
