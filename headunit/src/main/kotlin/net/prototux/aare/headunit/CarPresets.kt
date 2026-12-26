package net.prototux.aare.headunit

/** Real cars' screens for `--car`: options filled in where the command line doesn't set them. */
internal object CarPresets {
    /**
     * Ford's 15.5" portrait SYNC 4A screen, from a Mustang Mach-E's connection log (#74, #85, #105).
     * A 2024 F-150 Lightning (SYNC 4.0, protocol 1.6) showed the same screen; its sensors are [FakeCar]'s electric ones.
     */
    private val FORD_15_5 = mapOf(
        "res" to "1920x1080", "margins" to "878x0", "dpi" to "185", "touch-panel" to "1200x1244",
        "make" to "Ford", "model" to "F-150 Lightning", "hu-make" to "Ford", "hu-model" to "SYNC 4A", "name" to "F-150 Lightning",
        "electric" to "true",
    )

    private val ALL = mapOf("ford-15.5" to FORD_15_5)

    fun apply(opts: Map<String, String>): Map<String, String> {
        val car = opts["car"]
        val preset = if (car == null) emptyMap() else
            requireNotNull(ALL[car]) { "unknown --car \"$car\" (one of ${ALL.keys.joinToString(", ")})" }
        val all = preset + opts
        all["touch-panel"]?.let(::size)
        all["margins"]?.let(::size)?.let { (w, h) ->
            val res = size(all["res"] ?: "1280x720")
            require(w < res.first && h < res.second) { "--margins must be smaller than --res" }
        }
        return all
    }

    /** "WxH" as two numbers, 0 or more. */
    fun size(s: String): Pair<Int, Int> {
        val n = s.split('x').map { it.toIntOrNull() }
        require(n.size == 2 && n.all { it != null && it >= 0 }) { "\"$s\" isn't a WxH size" }
        return n[0]!! to n[1]!!
    }
}
