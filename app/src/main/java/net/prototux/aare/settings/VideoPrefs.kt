package net.prototux.aare.settings

import android.content.SharedPreferences

/** The picture sent to the car, and recordings of it. */
class VideoPrefs internal constructor(private val prefs: SharedPreferences) {
    /** Largest video height we accept from the head unit's offers (480, 720, 1080, 1440, 2160). */
    var maxVideoHeight: Int by prefs.int("max_video_height", 1080)

    /** Prefer 60 fps configurations when the head unit offers them. */
    var prefer60fps: Boolean by prefs.boolean("prefer_60fps", true)

    /**
     * Force H.264 video even when the head unit and phone could both do a newer codec (H.265...).
     * The newer codec is used automatically otherwise; this is the escape hatch for head units that
     * advertise one but decode it poorly.
     */
    var forceH264: Boolean by prefs.boolean("force_h264", false)

    /**
     * With [forceH264]: encode with the phone's software H.264 encoder (VideoEncoder.softwareH264),
     * for head units that play the default encoder's stream as a slideshow. Off by default.
     */
    var softwareH264Encoder: Boolean by prefs.boolean("software_h264_encoder", false)

    /**
     * Encode the car screen at a constant bitrate (VideoEncoder.constantBitrate): for head units
     * that drop the link when the whole picture changes, as with the phone screen. Off: variable.
     */
    var constantBitrateVideo: Boolean by prefs.boolean("constant_bitrate_video", false)

    /** Save the car screen's video to an MP4 while connected (CarScreenRecorder), in AARE's folder or the one picked (CaptureFolder). Switched off when the car disconnects. */
    var recordCarScreen: Boolean by prefs.boolean("record_car_screen", false)

    /** Document-tree URI the user picked for car screenshots and recordings (CaptureFolder), or null for AARE's folder. */
    var captureFolder: String? by prefs.textOrNull("capture_folder")
}
