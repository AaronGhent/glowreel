package nz.aghent.glowreel;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MediaLayersTest {

    @Test
    public void loopHoldCapsShortClips() {
        assertEquals(3000L, MediaLayers.loopHold(1000L, 30_000L, 3));
        assertEquals(1000L, MediaLayers.loopHold(1000L, 30_000L, 1));
        assertEquals(30_000L, MediaLayers.loopHold(15_000L, 30_000L, 3));
        assertEquals(8_000L, MediaLayers.loopHold(8_000L, 5_000L, 3));
        assertEquals(30_000L, MediaLayers.loopHold(0L, 30_000L, 3));
    }
}
