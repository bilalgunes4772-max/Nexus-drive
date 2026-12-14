package com.andrerinas.openheadunit.view
import org.junit.Assert.assertEquals
import org.junit.Test
class NexusPlaybackClockTest {
    @Test fun advancesOnlyWhilePlaying() {
        assertEquals(13L,NexusPlaybackClock.position(10,120,true,1000,4000))
        assertEquals(10L,NexusPlaybackClock.position(10,120,false,1000,4000))
    }
    @Test fun clampsStaleAndEndOfTrack() {
        assertEquals(15L,NexusPlaybackClock.position(10,120,true,1000,60000))
        assertEquals(12L,NexusPlaybackClock.position(11,12,true,1000,60000))
    }
    @Test fun invalidDataNeverLeaks() {
        assertEquals(0L,NexusPlaybackClock.position(-10,100,true,1000,500))
        assertEquals(0L,NexusPlaybackClock.position(10,0,true,1000,5000))
        assertEquals(Long.MAX_VALUE,NexusPlaybackClock.position(Long.MAX_VALUE,Long.MAX_VALUE,true,1000,5000))
    }
}
