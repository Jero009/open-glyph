package com.jero009.openglyph.tools

import com.jero009.openglyph.tools.visualizer.VisualizerService
import com.jero009.openglyph.tools.visualizer.runKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** 2.6.20: the service survives a process death. A sticky restart (null intent) must come back
 *  as the synthetic run, never as the projection kind, whose consent died with the process. */
class VisualizerRestartTest {
    @Test fun stickyRestartComesBackAsTheSyntheticRun() {
        assertEquals(VisualizerService.ACTION_SYNTH, runKind(null))
    }

    @Test fun explicitStartsKeepTheirOwnKind() {
        for (a in listOf(VisualizerService.ACTION_SYNTH, VisualizerService.ACTION_MIC,
            VisualizerService.ACTION_PROJECTION, VisualizerService.ACTION_STOP)) {
            assertEquals(a, runKind(a))
        }
    }
}
