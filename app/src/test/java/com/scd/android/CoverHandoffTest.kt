package com.scd.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverHandoffTest {
    @Test fun eachPageShowsItsOwnArtworkUntilItsVideoRenders() {
        assertTrue(CoverContent.Loading.showPoster)
        assertTrue(CoverContent.Artwork.showPoster)
        assertFalse(CoverContent.Frame.showPoster)
    }
}
