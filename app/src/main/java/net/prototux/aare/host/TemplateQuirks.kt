package net.prototux.aare.host

/** Template behaviour that only some apps get: the rules, over the lists in [AppQuirks]. */
internal object TemplateQuirks {
    /** The name of the map-sized-once quirk in the diagnostics log. */
    const val MAP_SIZED_ONCE = "map sized once"

    fun timedActionParams(packageName: String): Boolean = packageName in AppQuirks.TIMED_ACTION_PARAMS

    /**
     * Whether [packageName] sizes its map once per session and is restarted on a new size
     * ([AppQuirks.MAP_SIZED_ONCE]). An app whose version can't be read is restarted too: its map
     * would stay at the old size otherwise.
     */
    fun mapSizedOnce(packageName: String, versionCode: Long?): Boolean =
        AppQuirks.MAP_SIZED_ONCE.matchesOrUnreadable(packageName, versionCode)

    /**
     * Whether a MapTemplate from [packageName] with a new header title is a new screen rather than a
     * refresh of the current one. An app whose version can't be read doesn't get it.
     */
    fun mapHeaderStartsScreen(packageName: String, versionCode: Long?): Boolean =
        AppQuirks.MAP_HEADER_STARTS_SCREEN.matches(packageName, versionCode)
}
