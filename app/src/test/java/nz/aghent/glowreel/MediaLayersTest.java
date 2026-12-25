package nz.aghent.glowreel;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MediaLayersTest {

    @Test
    public void tallVideosFitLandscapeScreens() {
        // 1080x1920 portrait clip in a 1920x1080 landscape view: fit with side bars.
        float[] portrait = MediaLayers.transformScale(1080f / 1920f, 16f / 9f, true, true);
        assertEquals(1080f / 1920f * 9f / 16f, portrait[0], 0.001f);
        assertEquals(1f, portrait[1], 0.001f);

        // A 16:9 clip on a 16:9 screen fills exactly.
        float[] matching = MediaLayers.transformScale(16f / 9f, 16f / 9f, false, true);
        assertEquals(1f, matching[0], 0.001f);
        assertEquals(1f, matching[1], 0.001f);

        // A landscape clip on a portrait phone still center-crops to fill.
        float[] phone = MediaLayers.transformScale(16f / 9f, 1080f / 2400f, false, false);
        assertEquals((16f / 9f) / (1080f / 2400f), phone[0], 0.001f);
        assertEquals(1f, phone[1], 0.001f);

        // A portrait clip on a portrait phone keeps the old crop behavior.
        float[] phonePortrait = MediaLayers.transformScale(
                1080f / 1920f, 1080f / 2400f, true, false);
        assertEquals((1080f / 1920f) / (1080f / 2400f), phonePortrait[0], 0.001f);
        assertEquals(1f, phonePortrait[1], 0.001f);
    }

    @Test
    public void tallImagesFitOnlyOnTelevision() {
        assertEquals(true, MediaLayers.shouldFitTall(true, 400, 1600));
        assertEquals(false, MediaLayers.shouldFitTall(false, 400, 1600));
        assertEquals(false, MediaLayers.shouldFitTall(true, 1600, 400));
        assertEquals(false, MediaLayers.shouldFitTall(true, 800, 800));
    }

    @Test
    public void loopHoldCapsShortClips() {
        assertEquals(3000L, MediaLayers.loopHold(1000L, 30_000L, 3));
        assertEquals(1000L, MediaLayers.loopHold(1000L, 30_000L, 1));
        assertEquals(30_000L, MediaLayers.loopHold(15_000L, 30_000L, 3));
        assertEquals(8_000L, MediaLayers.loopHold(8_000L, 5_000L, 3));
        assertEquals(30_000L, MediaLayers.loopHold(0L, 30_000L, 3));
    }
}
