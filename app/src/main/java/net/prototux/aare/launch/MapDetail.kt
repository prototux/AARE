package net.prototux.aare.launch

/**
 * How much finer than the car's screen a launched map is drawn: so many of its pixels, across and down, are averaged
 * into one of the car's. Waze draws its roads with hard steps along the edges, which a phone's tiny pixels hide and a
 * car's screen shows. Twice is the most there is to gain: the picture is averaged over 2 by 2 pixels.
 */
internal object MapDetail {
    private val DETAILS = listOf(2f, 1.5f)

    /** A map of not much more pixels than the phone's own screen is what its graphics are made for. */
    private const val MOST = 1.25f

    /** For a car's screen of [car] pixels and a phone's of [phone]. */
    fun of(car: Long, phone: Long): Float = DETAILS.firstOrNull { car * it * it <= phone * MOST } ?: 1f

    /** How many times the size it is shown at a picture's view is: more than two pixels to one take another step, or some are skipped. */
    fun step(scale: Float): Float = (scale / 2).coerceAtLeast(1f)
}
