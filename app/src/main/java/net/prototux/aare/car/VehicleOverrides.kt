package net.prototux.aare.car

import android.content.Context
import android.util.Log
import net.prototux.aare.Settings
import net.prototux.aare.link.HeadUnitIdentity
import net.prototux.aare.settings.LookPrefs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * One car's overrides, from vehicles.json: the projection layout, and quirks of how its head unit
 * speaks the protocol. All fields are optional; unset ones keep AARE's default. See docs/vehicles.md.
 */
data class VehicleOverride(
    val dpi: Int? = null,
    val widthMargin: Int? = null,
    val heightMargin: Int? = null,
    val maxHeight: Int? = null,
    val prefer60fps: Boolean? = null,
    /** Services AARE would open that stay closed, by kind (see [matchesKind]). */
    val skipServices: Set<String>? = null,
    /** Services the head unit lists that AARE wouldn't open, opened anyway (nothing is sent on them). */
    val openServices: Set<String>? = null,
    /** Whether to send SETUP on the microphone channel when it opens (AARE's default: yes). */
    val micSetup: Boolean? = null,
    /** Announce a voice session to the car while the phone's own apps use its microphone, as car apps do (AARE's default: no). */
    val voiceSessionForPhoneApps: Boolean? = null,
    /** The only video resolutions to pick, as "800x480" (when the head unit offers one of them). */
    val videoResolutions: Set<String>? = null,
    /** Width / height of one of the car screen's pixels (see [PixelAspect]); 1 is square. */
    val pixelAspect: Float? = null,
    /** Lay the UI out with the pixel aspect the head unit reports (protocol 1.2 on) when [pixelAspect] isn't set (AARE's default: no). */
    val reportedPixelAspect: Boolean? = null,
    /** Navigation voice goes with the music on the media channel; the guidance channel stays unused. */
    val singleChannelCapture: Boolean? = null,
    /** The car is electric even though it reports no fuel type, or an unknown one. */
    val forceElectric: Boolean? = null,
    /** Silent audio messages sent ahead of a media / guidance stream's start, over Wi-Fi (see [StartSilence]). */
    val wifiMediaStartSilence: Int? = null,
    val wifiGuidanceStartSilence: Int? = null,
    /**
     * Seconds the car needs between the end of a music stream and the start of the next: sooner, it
     * plays almost nothing of it ([net.prototux.aare.audio.SlowTake]). The stream then also stays
     * open through a short pause (AARE's default: 0).
     */
    val musicRestSeconds: Int? = null,
    /**
     * Seconds without music after which the car gets its sound focus back (AARE's default:
     * [CarAudioFocus.KEEP_MUSIC_SECONDS]). 0: together with the end of the music's stream.
     */
    val keepMusicFocusSeconds: Int? = null,
    /** Ask the car for a navigation prompt's focus even while the music has it (AARE's default: no, the music's covers the prompt). */
    val askFocusForPrompts: Boolean? = null,
    /** Music keeps playing on a GAIN_TRANSIENT granted to a navigation prompt (AARE's default: only navigation voice does). */
    val mediaOnGainTransient: Boolean? = null,
    /** An unsolicited GAIN_TRANSIENT_GUIDANCE_ONLY from the car pauses the phone's music until its next gain (AARE's default: yes). */
    val pauseOnGuidanceOnly: Boolean? = null,
    /**
     * A plain LOSS answering the music's own pending request is a refusal for now: ask again 2 s
     * later, at most 3 times per request (AARE's default: no, a LOSS ends the asking).
     */
    val askAgainWhenRefused: Boolean? = null,
    /** Whether to connect to this head unit wirelessly (AARE's default: yes). */
    val wireless: Boolean? = null,
    /**
     * The head unit names its Wi-Fi network anew on every connection and starts its setup over
     * when the phone hasn't joined within a few seconds (aftermarket screens, `carplay_wifi_XXXX`):
     * wait for its network to show up in a scan before asking Android for it, and keep retrying
     * longer while it is still connected over Bluetooth (AARE's default: no).
     */
    val changingWifi: Boolean? = null,
    /** Whether the app list has the "Exit to car" entry (AARE's default: yes). */
    val exitToCar: Boolean? = null,
    /** What the "Exit to car" entry is called: [ExitLabel.NAME], [ExitLabel.MAKE] or [ExitLabel.DEFAULT]. */
    val exitLabel: String? = null,
    /**
     * In a user's rule: whether the built-in car fixes (the built-in rules marked `optIn`) apply to
     * this car, whatever the "Built-in car fixes" setting says. In a resolved override: whether they
     * did.
     */
    val builtInFixes: Boolean? = null,
    /**
     * Run video (head units 6.0 and later) and audio (5.0 and later) in drop overflow mode: the
     * head unit drops what it can't take instead of pacing the phone with acks. Default: off.
     */
    val dropOverflow: Boolean? = null,
    /** Whether to send the Bluetooth pairing request again once the session runs (AARE's default: no). */
    val pairAgainWhenRunning: Boolean? = null,
    /** Open the sensor channel first and the others once the car has answered it (AARE's default: all at once). */
    val sensorChannelFirst: Boolean? = null,
    /** Send the video's SPS/PPS only in the codec config, not again before every key frame (AARE's default: every key frame). */
    val videoHeadersOnce: Boolean? = null,
    /** Ping the car over Bluetooth while connected wirelessly (AARE's default: yes, but for cars that speak the first wireless version). */
    val wirelessPings: Boolean? = null,
    /**
     * Connect again over USB once the car said goodbye, as long as the cable stays in (AARE's default: only to a car it
     * knew before this was a choice, [net.prototux.aare.settings.CarsPrefs.reconnectedBefore]).
     */
    val reconnectAfterGoodbye: Boolean? = null,
    /** Where the car screen's night mode comes from, one of [LookPrefs.NIGHT_SOURCES] (AARE's default: the setting for every car). */
    val nightSource: String? = null,
    /** Touches are counted in the touch panel the car declares and scaled to the picture (AARE's default: used as sent, see [scalesTouches]). */
    val scaleTouches: Boolean? = null,
    /** Send no more video frames a second than the configuration in use says (AARE's default: yes). */
    val limitFrameRate: Boolean? = null,
    /**
     * While the car answers that it shows its own screen at connection (before the projection was
     * ever shown), ask it again to show the projection every 5 s, for this many seconds. 0 or unset: don't.
     */
    val askProjectionSeconds: Int? = null,
    /** START the video only once the car gives the projection focus, not on its Config (AARE's default: on the Config). */
    val startVideoOnFocus: Boolean? = null,
    /** The car's media key (65537) also asks the car for its screen (AARE's default: it only opens the media app). */
    val focusOnMediaKey: Boolean? = null,
    /**
     * After the phone's call, how long the car gets to hand the music's sound back by itself before
     * AARE asks for it, in ms. 0 or unset: ask at once.
     */
    val askAfterCallDelayMs: Int? = null,
    /**
     * Play near-silence on the phone while the car gets sound, so the phone doesn't pause AARE at an
     * unlock (AARE's default: on Samsung phones, see [net.prototux.aare.audio.UnlockFreezeGuard]).
     */
    val keepAwakeSound: Boolean? = null,
    /** Tell the car the music plays while the player loads the next song (AARE's default: it is told "paused", see [playsForCar]). */
    val playingBetweenSongs: Boolean? = null,
) {
    /**
     * [scaleTouches]; where nothing says so, only with margins of its own: whoever set those did it with
     * touches scaled to fit them.
     */
    val scalesTouches: Boolean get() = scaleTouches ?: (widthMargin != null || heightMargin != null)

    /** These overrides, with [base]'s for every field left unset: a user rule over a built-in one. */
    fun over(base: VehicleOverride?): VehicleOverride = if (base == null) this else VehicleOverride(
        dpi = dpi ?: base.dpi,
        widthMargin = widthMargin ?: base.widthMargin,
        heightMargin = heightMargin ?: base.heightMargin,
        maxHeight = maxHeight ?: base.maxHeight,
        prefer60fps = prefer60fps ?: base.prefer60fps,
        skipServices = skipServices ?: base.skipServices,
        openServices = openServices ?: base.openServices,
        micSetup = micSetup ?: base.micSetup,
        voiceSessionForPhoneApps = voiceSessionForPhoneApps ?: base.voiceSessionForPhoneApps,
        videoResolutions = videoResolutions ?: base.videoResolutions,
        pixelAspect = pixelAspect ?: base.pixelAspect,
        reportedPixelAspect = reportedPixelAspect ?: base.reportedPixelAspect,
        singleChannelCapture = singleChannelCapture ?: base.singleChannelCapture,
        forceElectric = forceElectric ?: base.forceElectric,
        wifiMediaStartSilence = wifiMediaStartSilence ?: base.wifiMediaStartSilence,
        wifiGuidanceStartSilence = wifiGuidanceStartSilence ?: base.wifiGuidanceStartSilence,
        musicRestSeconds = musicRestSeconds ?: base.musicRestSeconds,
        keepMusicFocusSeconds = keepMusicFocusSeconds ?: base.keepMusicFocusSeconds,
        askFocusForPrompts = askFocusForPrompts ?: base.askFocusForPrompts,
        mediaOnGainTransient = mediaOnGainTransient ?: base.mediaOnGainTransient,
        pauseOnGuidanceOnly = pauseOnGuidanceOnly ?: base.pauseOnGuidanceOnly,
        askAgainWhenRefused = askAgainWhenRefused ?: base.askAgainWhenRefused,
        wireless = wireless ?: base.wireless,
        changingWifi = changingWifi ?: base.changingWifi,
        wirelessPings = wirelessPings ?: base.wirelessPings,
        exitToCar = exitToCar ?: base.exitToCar,
        exitLabel = exitLabel ?: base.exitLabel,
        builtInFixes = builtInFixes ?: base.builtInFixes,
        dropOverflow = dropOverflow ?: base.dropOverflow,
        pairAgainWhenRunning = pairAgainWhenRunning ?: base.pairAgainWhenRunning,
        sensorChannelFirst = sensorChannelFirst ?: base.sensorChannelFirst,
        videoHeadersOnce = videoHeadersOnce ?: base.videoHeadersOnce,
        limitFrameRate = limitFrameRate ?: base.limitFrameRate,
        nightSource = nightSource ?: base.nightSource,
        scaleTouches = scaleTouches ?: base.scaleTouches,
        reconnectAfterGoodbye = reconnectAfterGoodbye ?: base.reconnectAfterGoodbye,
        askProjectionSeconds = askProjectionSeconds ?: base.askProjectionSeconds,
        startVideoOnFocus = startVideoOnFocus ?: base.startVideoOnFocus,
        focusOnMediaKey = focusOnMediaKey ?: base.focusOnMediaKey,
        askAfterCallDelayMs = askAfterCallDelayMs ?: base.askAfterCallDelayMs,
        keepAwakeSound = keepAwakeSound ?: base.keepAwakeSound,
        playingBetweenSongs = playingBetweenSongs ?: base.playingBetweenSongs,
    )

    fun skips(kind: String): Boolean = skipServices.orEmpty().any { matchesKind(it, kind) }
    fun opens(kind: String): Boolean = openServices.orEmpty().any { matchesKind(it, kind) }

    /** For the connection log: only the fields a rule set. */
    override fun toString(): String = listOf(
        "dpi" to dpi, "widthMargin" to widthMargin, "heightMargin" to heightMargin, "maxHeight" to maxHeight,
        "prefer60fps" to prefer60fps, "skipServices" to skipServices, "openServices" to openServices, "micSetup" to micSetup,
        "voiceSessionForPhoneApps" to voiceSessionForPhoneApps,
        "dropOverflow" to dropOverflow, "pairAgainWhenRunning" to pairAgainWhenRunning, "sensorChannelFirst" to sensorChannelFirst,
        "videoResolutions" to videoResolutions, "pixelAspect" to pixelAspect, "reportedPixelAspect" to reportedPixelAspect, "singleChannelCapture" to singleChannelCapture,
        "forceElectric" to forceElectric, "wifiMediaStartSilence" to wifiMediaStartSilence,
        "wifiGuidanceStartSilence" to wifiGuidanceStartSilence, "musicRestSeconds" to musicRestSeconds,
        "keepMusicFocusSeconds" to keepMusicFocusSeconds, "askFocusForPrompts" to askFocusForPrompts, "mediaOnGainTransient" to mediaOnGainTransient,
        "pauseOnGuidanceOnly" to pauseOnGuidanceOnly, "askAgainWhenRefused" to askAgainWhenRefused, "wireless" to wireless,
        "changingWifi" to changingWifi, "wirelessPings" to wirelessPings, "exitToCar" to exitToCar, "exitLabel" to exitLabel,
        "builtInFixes" to builtInFixes, "videoHeadersOnce" to videoHeadersOnce, "limitFrameRate" to limitFrameRate, "startVideoOnFocus" to startVideoOnFocus,
        "focusOnMediaKey" to focusOnMediaKey, "askProjectionSeconds" to askProjectionSeconds,
        "askAfterCallDelayMs" to askAfterCallDelayMs,
        "keepAwakeSound" to keepAwakeSound,
        "playingBetweenSongs" to playingBetweenSongs,
        "nightSource" to nightSource,
        "scaleTouches" to scaleTouches,
        "reconnectAfterGoodbye" to reconnectAfterGoodbye,
    ).filter { it.second != null }.joinToString(prefix = "{", postfix = "}") { (k, v) -> "$k=$v" }

    companion object {
        /**
         * Whether [pattern] names a service of [kind], as the connection log writes them
         * (`AapSession.serviceKind`: "wifi", "vendor", "mic", "audio:AUDIO_STREAM_MEDIA"…).
         * A pattern without a colon also names every service of that family: "audio" is every
         * audio sink.
         */
        fun matchesKind(pattern: String, kind: String): Boolean =
            pattern.equals(kind, ignoreCase = true) ||
                (':' !in pattern && kind.startsWith("$pattern:", ignoreCase = true))
    }
}

/** Where and why a vehicles.json doesn't parse, without any of its text: it may name the user's cars. */
data class JsonProblem(val line: Int?, val column: Int?, val reason: String) {
    override fun toString(): String = if (line != null && column != null) "line $line, column $column: $reason" else reason
}

/**
 * Which head units a rule is for. Each field is a list of alternatives (any one matching is enough);
 * an empty list matches anything. [make], [model] and [name] are case-insensitive substrings, or the
 * whole value with [exact]. The others are always the whole value, case-insensitive, like Android
 * Auto's own car lists. The protocol fields are "major.minor": [protocol] exactly, [minProtocol] and
 * [maxProtocol] as inclusive bounds; they never match a head unit whose version isn't known.
 */
data class VehicleMatch(
    val make: List<String> = emptyList(),
    val model: List<String> = emptyList(),
    val name: List<String> = emptyList(),
    val exact: Boolean = false,
    val year: List<String> = emptyList(),
    val headUnitMake: List<String> = emptyList(),
    val headUnitModel: List<String> = emptyList(),
    val headUnitBuild: List<String> = emptyList(),
    val protocol: List<Pair<Int, Int>> = emptyList(),
    val minProtocol: Pair<Int, Int>? = null,
    val maxProtocol: Pair<Int, Int>? = null,
) {
    /** Nothing to match on: such a rule never matches (an empty "match" is a mistake, not "every car"). */
    val isEmpty: Boolean
        get() = make.isEmpty() && model.isEmpty() && name.isEmpty() && year.isEmpty() && headUnitMake.isEmpty() &&
            headUnitModel.isEmpty() && headUnitBuild.isEmpty() && protocol.isEmpty() && minProtocol == null && maxProtocol == null

    fun matches(id: HeadUnitIdentity): Boolean {
        if (isEmpty) return false
        fun part(pats: List<String>, value: String) =
            pats.isEmpty() || pats.any { if (exact) value.trim().equals(it, ignoreCase = true) else value.contains(it, ignoreCase = true) }
        fun whole(pats: List<String>, value: String) = pats.isEmpty() || pats.any { value.trim().equals(it, ignoreCase = true) }
        if (!part(make, id.make) || !part(model, id.model) || !part(name, id.name)) return false
        if (!whole(year, id.year) || !whole(headUnitMake, id.headUnitMake) || !whole(headUnitModel, id.headUnitModel) ||
            !whole(headUnitBuild, id.headUnitBuild)) return false
        if (protocol.isEmpty() && minProtocol == null && maxProtocol == null) return true
        val v = id.protocol ?: return false
        return (protocol.isEmpty() || v in protocol) &&
            (minProtocol == null || compareVersions(v, minProtocol) >= 0) &&
            (maxProtocol == null || compareVersions(v, maxProtocol) <= 0)
    }

    companion object {
        fun compareVersions(a: Pair<Int, Int>, b: Pair<Int, Int>): Int = compareValuesBy(a, b, { it.first }, { it.second })

        /** "1.2" to (1, 2); anything else throws, so a rule with a typo is skipped rather than matching every car. */
        fun version(s: String): Pair<Int, Int> {
            val parts = s.trim().split('.')
            val major = parts.getOrNull(0)?.toIntOrNull()
            val minor = parts.getOrNull(1)?.toIntOrNull()
            if (parts.size != 2 || major == null || minor == null) throw RuleProblem("a protocol version isn't major.minor")
            return major to minor
        }
    }
}

/**
 * Why a vehicles.json rule is skipped, in words of AARE's own: never the rule's values, which may
 * name the user's car (they go to the connection log).
 */
class RuleProblem(reason: String) : IllegalArgumentException(reason)

/**
 * A rule: the head units it is for, and what to [override] for them. An [optIn] rule (built-in file
 * only) is a fix for specific cars, applied only when the user asks for the built-in car fixes.
 */
data class VehicleRule(
    val match: VehicleMatch,
    val override: VehicleOverride,
    val optIn: Boolean = false,
) {
    /** Make, model and display-name substrings only, as vehicles.json had before the other match keys. */
    constructor(make: String?, model: String?, name: String?, override: VehicleOverride) :
        this(VehicleMatch(listOfNotNull(make?.takeIf { it.isNotBlank() }), listOfNotNull(model?.takeIf { it.isNotBlank() }),
            listOfNotNull(name?.takeIf { it.isNotBlank() })), override)

    fun matches(id: HeadUnitIdentity): Boolean = match.matches(id)

    /** A head unit known only by make, model and display name: a rule needing anything else doesn't match. */
    fun matches(make: String, model: String, name: String): Boolean = matches(HeadUnitIdentity(make, model, name))
}

/**
 * One vehicles.json quirk's choice for one car, on the "Car quirks" page: [AUTOMATIC] keeps
 * what vehicles.json (built-in rules and the user's file) resolves for the car, [ON] / [OFF]
 * force it regardless. See [VehicleOverrides.effective].
 */
enum class QuirkChoice(val pref: String) {
    AUTOMATIC("auto"), ON("on"), OFF("off");
    companion object {
        fun of(pref: String?): QuirkChoice = entries.firstOrNull { it.pref == pref } ?: AUTOMATIC
    }
}

/**
 * The "Car quirks" settings page, for one head unit (kept with it in KnownHeadUnits): one
 * [QuirkChoice] per vehicles.json quirk that has a clear on/off meaning, applied on top of that
 * car's vehicles.json resolution. See [VehicleOverrides.effective]. Fields [VehicleOverride] has
 * no setting for (dpi, margins, maxHeight, prefer60fps, skip/openServices, exitLabel, nightSource, playingBetweenSongs) are never
 * touched: those stay vehicles.json only, or have their own setting elsewhere (prefer60fps,
 * maxHeight: Settings.video.prefer60fps / maxVideoHeight; nightSource: the car's page).
 */
data class QuirkSettings(
    val pixelAspect: QuirkChoice = QuirkChoice.AUTOMATIC,
    val videoResolutions: QuirkChoice = QuirkChoice.AUTOMATIC,
    val singleChannelCapture: QuirkChoice = QuirkChoice.AUTOMATIC,
    val wifiMediaStartSilence: QuirkChoice = QuirkChoice.AUTOMATIC,
    val wifiGuidanceStartSilence: QuirkChoice = QuirkChoice.AUTOMATIC,
    val mediaOnGainTransient: QuirkChoice = QuirkChoice.AUTOMATIC,
    val pauseOnGuidanceOnly: QuirkChoice = QuirkChoice.AUTOMATIC,
    val askAgainWhenRefused: QuirkChoice = QuirkChoice.AUTOMATIC,
    val wireless: QuirkChoice = QuirkChoice.AUTOMATIC,
    val changingWifi: QuirkChoice = QuirkChoice.AUTOMATIC,
    val forceElectric: QuirkChoice = QuirkChoice.AUTOMATIC,
    val exitToCar: QuirkChoice = QuirkChoice.AUTOMATIC,
    val micSetup: QuirkChoice = QuirkChoice.AUTOMATIC,
    val videoHeadersOnce: QuirkChoice = QuirkChoice.AUTOMATIC,
    /** How long to ask for the projection at connection ([VehicleOverride.askProjectionSeconds]): null is Automatic, 0 is Off. */
    val askProjectionSeconds: Int? = null,
    val startVideoOnFocus: QuirkChoice = QuirkChoice.AUTOMATIC,
    val keepAwakeSound: QuirkChoice = QuirkChoice.AUTOMATIC,
    val scaleTouches: QuirkChoice = QuirkChoice.AUTOMATIC,
    val reconnectAfterGoodbye: QuirkChoice = QuirkChoice.AUTOMATIC,
    val wirelessPings: QuirkChoice = QuirkChoice.AUTOMATIC,
) {
    /** Every choice by its stored name (see [of]); [askProjectionSeconds] is stored apart, as a number. */
    fun byName(): Map<String, QuirkChoice> = mapOf(
        "pixel_aspect" to pixelAspect, "video_resolutions" to videoResolutions, "single_channel_capture" to singleChannelCapture,
        "wifi_media_start_silence" to wifiMediaStartSilence, "wifi_guidance_start_silence" to wifiGuidanceStartSilence,
        "media_on_gain_transient" to mediaOnGainTransient, "pause_on_guidance_only" to pauseOnGuidanceOnly,
        "ask_again_when_refused" to askAgainWhenRefused, "wireless" to wireless, "changing_wifi" to changingWifi,
        "force_electric" to forceElectric, "exit_to_car" to exitToCar, "mic_setup" to micSetup,
        "video_headers_once" to videoHeadersOnce, "start_video_on_focus" to startVideoOnFocus,
        "keep_awake_sound" to keepAwakeSound, SCALE_TOUCHES to scaleTouches,
        RECONNECT_AFTER_GOODBYE to reconnectAfterGoodbye,
        "wireless_pings" to wirelessPings,
    )

    companion object {
        /** The stored name of [askProjectionSeconds]. */
        const val ASK_PROJECTION_SECONDS = "ask_projection_seconds"

        /** The stored name of [scaleTouches]. */
        const val SCALE_TOUCHES = "scale_touches"

        /** The name of [reconnectAfterGoodbye]. */
        const val RECONNECT_AFTER_GOODBYE = "reconnect_after_goodbye"

        /** The times offered on the page, in seconds (Off is 0). */
        val ASK_PROJECTION_CHOICES = listOf(60, 90, 120)

        /** From the choices [byName] stored: [choice] gives each one by name, [number] the numbers. */
        fun of(choice: (String) -> QuirkChoice, number: (String) -> Int? = { null }) = QuirkSettings(
            askProjectionSeconds = number(ASK_PROJECTION_SECONDS),
            pixelAspect = choice("pixel_aspect"), videoResolutions = choice("video_resolutions"),
            singleChannelCapture = choice("single_channel_capture"), wifiMediaStartSilence = choice("wifi_media_start_silence"),
            wifiGuidanceStartSilence = choice("wifi_guidance_start_silence"), mediaOnGainTransient = choice("media_on_gain_transient"),
            pauseOnGuidanceOnly = choice("pause_on_guidance_only"),
            askAgainWhenRefused = choice("ask_again_when_refused"), wireless = choice("wireless"),
            changingWifi = choice("changing_wifi"), forceElectric = choice("force_electric"),
            exitToCar = choice("exit_to_car"), micSetup = choice("mic_setup"),
            videoHeadersOnce = choice("video_headers_once"), startVideoOnFocus = choice("start_video_on_focus"),
            keepAwakeSound = choice("keep_awake_sound"), scaleTouches = choice(SCALE_TOUCHES),
            reconnectAfterGoodbye = choice(RECONNECT_AFTER_GOODBYE),
            wirelessPings = choice("wireless_pings"),
        )
    }
}

/**
 * Per-vehicle overrides, from two `vehicles.json` files in the same format: the one AARE ships
 * (assets, for head units known to need something), and a user-edited one in the app's external
 * files dir. Lets a specific car's density, visible-area margins or protocol quirks be fixed
 * without a new build (some head units misreport their layout, giving black bars or touches that
 * land off, see #128 / #127 / #108; some need a channel opened or a message left out). For one head
 * unit the user's matching rule wins, field by field, over the built-in ones.
 */
object VehicleOverrides {
    const val FILE = "vehicles.json"
    private const val TAG = "AareVehicles"

    fun file(context: Context): File = File(context.getExternalFilesDir(null), FILE)

    /** The override for this head unit, or null. The files are tiny, so they are read each connection. */
    fun forHeadUnit(context: Context, id: HeadUnitIdentity): VehicleOverride? {
        val user = runCatching { file(context).takeIf { it.exists() }?.readText() }.getOrNull()
        val builtIn = runCatching { context.assets.open(FILE).bufferedReader().use { it.readText() } }.getOrNull()
        return resolve(rules(user, "vehicles.json"), rules(builtIn, "built-in vehicles.json"), id, Settings(context).link.builtInCarFixes)
    }

    /**
     * The user's first matching rule over the built-in ones (see [VehicleOverride.over]), or null if
     * nothing matches. Every matching built-in rule counts, the earlier one winning a field both set:
     * each of them covers one quirk, and one head unit can have several. The user's file keeps its
     * first-match meaning, so a file written before stays as it was.
     *
     * The built-in car fixes (`optIn` rules) only count with [builtInFixes] (the setting), or when
     * the user's rule says `builtInFixes: true`; its `false` leaves them out even with the setting
     * on. Without them every car behaves as before those lists were shipped.
     */
    internal fun resolve(user: List<VehicleRule>, builtIn: List<VehicleRule>, id: HeadUnitIdentity, builtInFixes: Boolean = false): VehicleOverride? {
        val mine = user.firstOrNull { it.matches(id) }?.override
        val fixes = mine?.builtInFixes ?: builtInFixes
        val shipped = builtIn.filter { (fixes || !it.optIn) && it.matches(id) }.map { it.override }.reduceOrNull { acc, next -> acc.over(next) }
        val resolved = mine?.over(shipped) ?: shipped
        // Kept in the result: with the fixes on, "Exit to car" is named after the car (ExitLabel).
        return if (fixes) (resolved ?: VehicleOverride()).copy(builtInFixes = true) else resolved?.copy(builtInFixes = null)
    }

    internal fun resolve(user: List<VehicleRule>, builtIn: List<VehicleRule>, make: String, model: String, name: String): VehicleOverride? =
        resolve(user, builtIn, HeadUnitIdentity(make, model, name))

    /**
     * [resolved] (vehicles.json for a car, from [forHeadUnit], or null) with that car's [quirks]
     * choices applied on top. [QuirkChoice.AUTOMATIC] keeps what [resolved] says for every
     * field (including leaving it unset, so AARE's own default decides, exactly as without this
     * settings page); [QuirkChoice.ON] / [QuirkChoice.OFF] force the quirk on or off for the car,
     * regardless of what vehicles.json matched.
     *
     * The two start-silence counts and [videoResolutions][QuirkSettings.videoResolutions] have no
     * single "on" value to force (how much silence, which resolutions is the head unit's or the
     * rule's to say): their [QuirkChoice.ON] is the same as [QuirkChoice.AUTOMATIC], and only
     * [QuirkChoice.OFF] forces a value (no silence, no resolution limit).
     * [pixelAspect][QuirkSettings.pixelAspect]'s [QuirkChoice.ON] turns on
     * [VehicleOverride.reportedPixelAspect] (use the head unit's reported ratio, like asking for it
     * in vehicles.json); an explicit `pixelAspect` rule still wins over it either way.
     * [QuirkChoice.OFF] forces no factor at all.
     */
    fun effective(resolved: VehicleOverride?, quirks: QuirkSettings): VehicleOverride? {
        if (quirks == QuirkSettings()) return resolved // every quirk Automatic: today's behaviour, unchanged
        val base = resolved ?: VehicleOverride()
        return base.copy(
            // Off: no factor at all (an explicit override always wins over the reported ratio, so
            // forcing pixelAspect to 1 is enough on its own; reportedPixelAspect is forced false too,
            // for a result that reads right on its own). On: use the head unit's reported ratio from
            // protocol 1.2 on, same as asking for it in vehicles.json; an explicit pixelAspect rule
            // (the built-in file's older, can't-report-it head units) still wins over it either way.
            pixelAspect = if (quirks.pixelAspect == QuirkChoice.OFF) 1f else base.pixelAspect,
            reportedPixelAspect = when (quirks.pixelAspect) {
                QuirkChoice.ON -> true
                QuirkChoice.OFF -> false
                QuirkChoice.AUTOMATIC -> base.reportedPixelAspect
            },
            videoResolutions = if (quirks.videoResolutions == QuirkChoice.OFF) null else base.videoResolutions,
            singleChannelCapture = forced(quirks.singleChannelCapture, base.singleChannelCapture),
            wifiMediaStartSilence = if (quirks.wifiMediaStartSilence == QuirkChoice.OFF) 0 else base.wifiMediaStartSilence,
            wifiGuidanceStartSilence = if (quirks.wifiGuidanceStartSilence == QuirkChoice.OFF) 0 else base.wifiGuidanceStartSilence,
            mediaOnGainTransient = forced(quirks.mediaOnGainTransient, base.mediaOnGainTransient),
            pauseOnGuidanceOnly = forced(quirks.pauseOnGuidanceOnly, base.pauseOnGuidanceOnly),
            askAgainWhenRefused = forced(quirks.askAgainWhenRefused, base.askAgainWhenRefused),
            wireless = forced(quirks.wireless, base.wireless),
            changingWifi = forced(quirks.changingWifi, base.changingWifi),
            forceElectric = forced(quirks.forceElectric, base.forceElectric),
            exitToCar = forced(quirks.exitToCar, base.exitToCar),
            micSetup = forced(quirks.micSetup, base.micSetup),
            videoHeadersOnce = forced(quirks.videoHeadersOnce, base.videoHeadersOnce),
            askProjectionSeconds = quirks.askProjectionSeconds ?: base.askProjectionSeconds,
            startVideoOnFocus = forced(quirks.startVideoOnFocus, base.startVideoOnFocus),
            keepAwakeSound = forced(quirks.keepAwakeSound, base.keepAwakeSound),
            scaleTouches = forced(quirks.scaleTouches, base.scaleTouches),
            reconnectAfterGoodbye = forced(quirks.reconnectAfterGoodbye, base.reconnectAfterGoodbye),
            wirelessPings = forced(quirks.wirelessPings, base.wirelessPings),
            // Nothing matched and no setting forced a field: stay null, like no vehicles.json rule at all.
        ).takeUnless { it == VehicleOverride() }
    }

    private fun forced(choice: QuirkChoice, value: Boolean?): Boolean? = when (choice) {
        QuirkChoice.ON -> true
        QuirkChoice.OFF -> false
        QuirkChoice.AUTOMATIC -> value
    }

    private fun rules(text: String?, what: String): List<VehicleRule> =
        text?.let { runCatching { parse(it) }.onFailure { e -> Log.w(TAG, "$what: ${problem(e, it)}") }.getOrNull() }.orEmpty()

    fun ruleCount(context: Context): Int =
        runCatching { file(context).takeIf { it.exists() }?.readText()?.let { parse(it).size } }.getOrNull() ?: 0

    /** What keeps the user's vehicles.json from being used, or null if there is none or it parses. */
    fun problem(context: Context): JsonProblem? =
        runCatching { file(context).takeIf { it.exists() }?.readText() }.getOrNull()?.let(::problem)

    internal fun problem(text: String): JsonProblem? = runCatching { parse(text) }.exceptionOrNull()?.let { problem(it, text) }

    // org.json's messages quote the input. Android's (AOSP libcore) ends every syntax error with
    // " at character <index> of <the whole input>", and says a top level that isn't an object is
    // "Value <the whole value> of type … cannot be converted to JSONObject"; three of its reasons also
    // quote a name or an escape. The JVM's (JSON-java, unit tests) ends them with
    // " at <index> [character <column> line <line>]".
    private val aospAt = Regex(""" at character (\d+) of """)
    private val jvmAt = Regex("""(.*) at \d+ \[character (\d+) line (\d+)]""", RegexOption.DOT_MATCHES_ALL)
    private val quotingReasons = listOf("Expected ':'", "Names must be strings", "Invalid escape sequence")

    internal fun problem(e: Throwable, text: String): JsonProblem {
        val message = e.message.orEmpty()
        if (message.startsWith("Value ") && message.endsWith(" cannot be converted to JSONObject")) {
            return JsonProblem(null, null, "not a JSON object")
        }
        aospAt.find(message)?.let { m ->
            val at = (m.groupValues[1].toIntOrNull() ?: text.length).coerceAtMost(text.length)
            val before = text.substring(0, at)
            val reason = message.substring(0, m.range.first).let { r -> quotingReasons.firstOrNull(r::startsWith) ?: r }
            return JsonProblem(before.count { it == '\n' } + 1, at - before.lastIndexOf('\n'), reason)
        }
        jvmAt.matchEntire(message)?.let { m ->
            return JsonProblem(m.groupValues[3].toIntOrNull(), m.groupValues[2].toIntOrNull(), m.groupValues[1])
        }
        return JsonProblem(null, null, "not valid JSON")
    }

    /** Parses the `rules` array. Lenient: unknown keys ignored, a malformed rule skipped. */
    fun parse(json: String): List<VehicleRule> {
        val arr = JSONObject(json).optJSONArray("rules") ?: return emptyList()
        val out = ArrayList<VehicleRule>()
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            // Only AARE's own reasons: an exception's message can quote the rule's values.
            runCatching { parseRule(r) }.onSuccess { out += it }
                .onFailure { Log.w(TAG, "vehicles.json rule ${i + 1} skipped: ${(it as? RuleProblem)?.message ?: "malformed"}") }
        }
        return out
    }

    private fun parseRule(r: JSONObject): VehicleRule {
        val m = r.optJSONObject("match")
        val a = r.optJSONObject("apply")
        fun int(o: JSONObject?, k: String) = o?.takeIf { it.has(k) }?.optInt(k)
        fun float(o: JSONObject?, k: String) = o?.takeIf { it.has(k) }?.optDouble(k)?.takeIf { !it.isNaN() }?.toFloat()
        fun bool(o: JSONObject?, k: String) = o?.takeIf { it.has(k) }?.optBoolean(k)
        fun str(o: JSONObject?, k: String) = o?.optString(k, "")?.trim()?.takeIf { it.isNotEmpty() }
        fun strings(o: JSONObject?, k: String): Set<String>? = (o?.opt(k) as? JSONArray)?.let { list ->
            (0 until list.length()).mapNotNull { list.optString(it, "").trim().takeIf(String::isNotEmpty) }.toSet()
        }
        // A match key is one string or a list of alternatives; blank ones mean "any". make, model
        // and name aren't trimmed: a substring with a space in it kept that space before these keys.
        fun alternatives(k: String, trim: Boolean = true): List<String> = when (val v = m?.opt(k)) {
            is JSONArray -> (0 until v.length()).mapNotNull { j -> v.optString(j, "").let { if (trim) it.trim() else it }.takeIf(String::isNotBlank) }
            null, JSONObject.NULL -> emptyList()
            else -> listOfNotNull(v.toString().let { if (trim) it.trim() else it }.takeIf(String::isNotBlank))
        }
        return VehicleRule(
            match = VehicleMatch(
                make = alternatives("make", trim = false), model = alternatives("model", trim = false), name = alternatives("name", trim = false),
                exact = bool(m, "exact") ?: false, year = alternatives("year"),
                headUnitMake = alternatives("headUnitMake"), headUnitModel = alternatives("headUnitModel"),
                headUnitBuild = alternatives("headUnitBuild"), protocol = alternatives("protocol").map(VehicleMatch::version),
                minProtocol = str(m, "minProtocol")?.let(VehicleMatch::version), maxProtocol = str(m, "maxProtocol")?.let(VehicleMatch::version),
            ),
            override = VehicleOverride(
                dpi = int(a, "dpi"), widthMargin = int(a, "widthMargin"), heightMargin = int(a, "heightMargin"),
                maxHeight = int(a, "maxHeight"), prefer60fps = bool(a, "prefer60fps"),
                skipServices = strings(a, "skipServices"), openServices = strings(a, "openServices"),
                micSetup = bool(a, "micSetup"), voiceSessionForPhoneApps = bool(a, "voiceSessionForPhoneApps"), dropOverflow = bool(a, "dropOverflow"),
                pairAgainWhenRunning = bool(a, "pairAgainWhenRunning"), sensorChannelFirst = bool(a, "sensorChannelFirst"),
                videoResolutions = strings(a, "videoResolutions"),
                pixelAspect = float(a, "pixelAspect"), reportedPixelAspect = bool(a, "reportedPixelAspect"),
                singleChannelCapture = bool(a, "singleChannelCapture"),
                forceElectric = bool(a, "forceElectric"), wifiMediaStartSilence = int(a, "wifiMediaStartSilence"),
                wifiGuidanceStartSilence = int(a, "wifiGuidanceStartSilence"), musicRestSeconds = int(a, "musicRestSeconds"),
                keepMusicFocusSeconds = int(a, "keepMusicFocusSeconds"), askFocusForPrompts = bool(a, "askFocusForPrompts"), mediaOnGainTransient = bool(a, "mediaOnGainTransient"),
                pauseOnGuidanceOnly = bool(a, "pauseOnGuidanceOnly"), askAgainWhenRefused = bool(a, "askAgainWhenRefused"), wireless = bool(a, "wireless"),
                changingWifi = bool(a, "changingWifi"), exitToCar = bool(a, "exitToCar"), exitLabel = str(a, "exitLabel"), builtInFixes = bool(a, "builtInFixes"),
                videoHeadersOnce = bool(a, "videoHeadersOnce"), limitFrameRate = bool(a, "limitFrameRate"), startVideoOnFocus = bool(a, "startVideoOnFocus"),
                focusOnMediaKey = bool(a, "focusOnMediaKey"), askProjectionSeconds = int(a, "askProjectionSeconds"),
                askAfterCallDelayMs = int(a, "askAfterCallDelayMs"),
                keepAwakeSound = bool(a, "keepAwakeSound"),
                playingBetweenSongs = bool(a, "playingBetweenSongs"),
                nightSource = str(a, "nightSource")?.also { if (it !in LookPrefs.NIGHT_SOURCES) throw RuleProblem("nightSource isn't one of ${LookPrefs.NIGHT_SOURCES.joinToString()}") },
                // touchOnVisibleArea: the same question asked the other way round, in files written before 2.0.
                scaleTouches = bool(a, "scaleTouches") ?: bool(a, "touchOnVisibleArea")?.not(),
                reconnectAfterGoodbye = bool(a, "reconnectAfterGoodbye"),
                wirelessPings = bool(a, "wirelessPings"),
            ),
            optIn = r.optBoolean("optIn", false),
        )
    }

    /** A starter template for the user to edit. */
    fun template(): String =
        """
        {
          "rules": [
            {
              "_comment": "Match a head unit by make/model/display-name substrings (case-insensitive), and optionally year, head unit make/model/build and protocol version. Remove what you don't need; see docs/vehicles.md.",
              "match": { "make": "", "model": "", "name": "", "year": "", "headUnitMake": "", "headUnitModel": "", "minProtocol": "" },
              "apply": {
                "dpi": 160, "widthMargin": 0, "heightMargin": 0, "maxHeight": 1080, "prefer60fps": true,
                "skipServices": [], "openServices": [], "micSetup": true, "dropOverflow": false,
                "pairAgainWhenRunning": false, "sensorChannelFirst": false, "videoHeadersOnce": false, "limitFrameRate": true,
                "startVideoOnFocus": false, "askProjectionSeconds": 0, "askAfterCallDelayMs": 0, "scaleTouches": false
              }
            }
          ]
        }
        """.trimIndent()
}
