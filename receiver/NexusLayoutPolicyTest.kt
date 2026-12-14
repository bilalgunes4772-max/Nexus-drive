package com.andrerinas.openheadunit.view
import org.junit.Assert.*
import org.junit.Test
class NexusLayoutPolicyTest {
    @Test fun supportedLandscapeRetainsMapSpace() {
        for (w in listOf(600, 720, 800, 1024, 1280, 1920)) {
            val panel = NexusLayoutPolicy.panelWidth(w, 320)
            assertTrue(panel >= 192)
            assertTrue(w-panel >= 400)
        }
    }
    @Test fun unsupportedScreensUseFullProjection() {
        assertEquals(0, NexusLayoutPolicy.panelWidth(599,320))
        assertEquals(0, NexusLayoutPolicy.panelWidth(800,319))
        assertEquals(0, NexusLayoutPolicy.panelWidth(720,1280))
    }
}
