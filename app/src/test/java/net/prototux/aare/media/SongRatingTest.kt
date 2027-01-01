package net.prototux.aare.media

import org.junit.Assert.assertEquals
import org.junit.Test

class SongRatingTest {
    @Test fun aButtonPressedOnceMoreTakesItBack() {
        assertEquals(SongRating.LIKED, SongRating.NONE.pressed(SongRating.LIKED))
        assertEquals(SongRating.NONE, SongRating.LIKED.pressed(SongRating.LIKED))
        assertEquals(SongRating.NONE, SongRating.DISLIKED.pressed(SongRating.DISLIKED))
    }

    @Test fun theOtherButtonChangesIt() {
        assertEquals(SongRating.DISLIKED, SongRating.LIKED.pressed(SongRating.DISLIKED))
        assertEquals(SongRating.LIKED, SongRating.DISLIKED.pressed(SongRating.LIKED))
    }
}
