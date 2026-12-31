package com.jero009.openglyph.status

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-VOLPOLL: the render loop samples STREAM_MUSIC every fast tick because the OS delivers
 * VOLUME_CHANGED_ACTION to backgrounded apps ~500 ms late (measured on the A069P: AudioService
 * 13:56:13.341 -> receiver 13:56:13.852). The poll decision: the FIRST sample only primes the
 * previous bucket (a service restart mid-session must not flash the current volume), a changed
 * bucket shows, and an unchanged bucket never re-shows.
 */
class VolumePollTest {

    @Test
    fun `first sample primes without showing`() {
        assertFalse(pollShowsChanged(prevBucket = null, bucket = 80))
    }

    @Test
    fun `changed bucket shows`() {
        assertTrue(pollShowsChanged(prevBucket = 70, bucket = 80))
        assertTrue(pollShowsChanged(prevBucket = 80, bucket = 70))
        assertTrue(pollShowsChanged(prevBucket = 0, bucket = 160))
    }

    @Test
    fun `unchanged bucket never re-shows`() {
        assertFalse(pollShowsChanged(prevBucket = 80, bucket = 80))
        assertFalse(pollShowsChanged(prevBucket = 0, bucket = 0))
    }

    @Test
    fun `repriming after stop does not flash the stored volume`() {
        // stop() clears the previous bucket; the next poll primes on the current level
        assertFalse(pollShowsChanged(prevBucket = null, bucket = 40))
    }
}
