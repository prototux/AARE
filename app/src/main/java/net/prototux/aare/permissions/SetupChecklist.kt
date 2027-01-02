package net.prototux.aare.permissions

import net.prototux.aare.privileged.PrivilegedState

/**
 * What AARE's home screen asks for, one at a time: the steps, in order, and which are
 * done. Pure, so it is tested on the JVM; the screen passes each [Capability]'s answer.
 *
 * Only what a drive needs: the certificate cars accept, the runtime permissions, notification access
 * and a way to send the car audio. The other capabilities are asked for on the screen of the feature that uses them.
 */
object SetupChecklist {
    /** A row, with the capability it checks (none for the Shizuku shortcut and for audio, which is any capture method). */
    enum class Item(val capability: Capability?) {
        /** "Grant AARE's permissions with Shizuku": a shortcut, shown while Shizuku can grant a missing row. */
        SHIZUKU_GRANT(null),
        /** Google's certificate and its automatic update: first, as many cars accept no other. Nothing Android grants. */
        CERTIFICATE(null),
        PERMISSIONS(Capability.RUNTIME_PERMISSIONS),
        NOTIFICATION_ACCESS(Capability.NOTIFICATION_LISTENER),
        AUDIO(null),
    }

    data class Row(val item: Item, val done: Boolean)

    /**
     * A way to send the car audio: the privileged system app, Shizuku or root with their car audio
     * gate, or a screen-capture consent.
     */
    fun audio(granted: (Capability) -> Boolean, privileged: PrivilegedState): Boolean =
        granted(Capability.PRIVILEGED_AUDIO) || privileged.audioShizuku || privileged.audioRoot || granted(Capability.SCREEN_CAPTURE)

    /**
     * Whether the certificate step is over: a [valid] Google-issued certificate (downloaded or imported) that is kept
     * up to date ([autoUpdate]), or the user [skipped] it.
     */
    fun certificateDone(valid: Boolean, autoUpdate: Boolean, skipped: Boolean): Boolean = skipped || (valid && autoUpdate)

    /**
     * The steps; empty when everything is done. Each capability is asked once. With [soundThroughCar] off the
     * sound plays elsewhere (Settings.sound.soundOutput), and nothing is needed for it. [certificate]: whether that
     * step is done ([certificateDone]), null to leave it out.
     */
    fun rows(
        privileged: PrivilegedState, soundThroughCar: Boolean = true, certificate: Boolean? = null, granted: (Capability) -> Boolean,
    ): List<Row> = unfinished(all(privileged, soundThroughCar, certificate, granted))

    /** [all], or nothing once every step is done. */
    fun unfinished(all: List<Row>): List<Row> = if (all.all { it.done }) emptyList() else all

    /** The steps, the done ones too when nothing is missing. */
    fun all(
        privileged: PrivilegedState, soundThroughCar: Boolean = true, certificate: Boolean? = null, granted: (Capability) -> Boolean,
    ): List<Row> {
        val answers = HashMap<Capability, Boolean>()
        val has = { c: Capability -> answers.getOrPut(c) { granted(c) } }
        val checked = Item.entries.mapNotNull { it.capability }.filter { it.appliesOn(privileged.sdk) }
        val audio = !soundThroughCar || audio(has, privileged)
        val shizuku = privileged.setupGrants && checked.any { it.shizukuGrant != null && !has(it) }
        return Item.entries.mapNotNull { item ->
            val c = item.capability
            when {
                item == Item.SHIZUKU_GRANT -> Row(item, false).takeIf { shizuku }
                item == Item.CERTIFICATE -> certificate?.let { Row(item, it) }
                item == Item.AUDIO -> Row(item, audio).takeIf { soundThroughCar }
                c != null && c in checked -> Row(item, has(c))
                else -> null
            }
        }
    }
}
