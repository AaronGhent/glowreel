package nz.aghent.glowreel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MediaLibraryTest {

    private static final String[] GIF_FIXTURES = {
            "type-fixtures/gif/tiny.gif"
    };
    private static final String[] WEBM_FIXTURES = {
            "type-fixtures/webm/tiny.webm"
    };
    private static final String[] JPEG_FIXTURES = {
            "type-fixtures/wallpapers/tiny.jpg"
    };

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void detectsGifFixtures() throws Exception {
        for (String fixture : GIF_FIXTURES) {
            assertEquals(fixture, MediaLibrary.Type.GIF, MediaLibrary.detectType(fixture(fixture)));
        }
    }

    @Test
    public void detectsWebmFixtures() throws Exception {
        for (String fixture : WEBM_FIXTURES) {
            assertEquals(fixture, MediaLibrary.Type.VIDEO, MediaLibrary.detectType(fixture(fixture)));
        }
    }

    @Test
    public void detectsJpegFixtures() throws Exception {
        for (String fixture : JPEG_FIXTURES) {
            assertEquals(fixture, MediaLibrary.Type.IMAGE, MediaLibrary.detectType(fixture(fixture)));
        }
    }

    @Test
    public void contentWinsOverExtension() throws Exception {
        File gif = fixture(GIF_FIXTURES[0]);
        File renamed = temp.newFile("renamed.mp4");
        Files.copy(gif.toPath(), renamed.toPath(), StandardCopyOption.REPLACE_EXISTING);
        assertEquals(MediaLibrary.Type.GIF, MediaLibrary.detectType(renamed));
    }

    @Test
    public void detectsContainersFromHeaders() throws Exception {
        assertHeader(MediaLibrary.Type.GIF, "a.gif",
                0x47, 0x49, 0x46, 0x38, 0x39, 0x61);
        assertHeader(MediaLibrary.Type.IMAGE, "a.jpg",
                0xFF, 0xD8, 0xFF, 0xE0);
        assertHeader(MediaLibrary.Type.IMAGE, "a.png",
                0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A);
        assertHeader(MediaLibrary.Type.IMAGE, "a.webp",
                0x52, 0x49, 0x46, 0x46, 0x00, 0x00, 0x00, 0x00,
                0x57, 0x45, 0x42, 0x50);
        assertHeader(MediaLibrary.Type.IMAGE, "a.bmp",
                0x42, 0x4D);
        assertHeader(MediaLibrary.Type.VIDEO, "a.webm",
                0x1A, 0x45, 0xDF, 0xA3);
        assertHeader(MediaLibrary.Type.VIDEO, "a.mp4", ftyp("isom"));
        assertHeader(MediaLibrary.Type.IMAGE, "a.avif", ftyp("avif"));
        assertHeader(MediaLibrary.Type.IMAGE, "a.heic", ftyp("heic"));
        assertHeader(null, "a.txt", 0x6E, 0x6F, 0x70, 0x65);
    }

    @Test
    public void usesExtensionWhenHeaderIsUnknown() throws Exception {
        int[] unknown = {0x6E, 0x6F, 0x70, 0x65};
        assertHeader(MediaLibrary.Type.GIF, "a.gif", unknown);
        assertHeader(MediaLibrary.Type.VIDEO, "a.mp4", unknown);
        assertHeader(MediaLibrary.Type.VIDEO, "a.webm", unknown);
        assertHeader(MediaLibrary.Type.VIDEO, "a.gifv", unknown);
        assertHeader(MediaLibrary.Type.IMAGE, "a.jpg", unknown);
        assertHeader(MediaLibrary.Type.IMAGE, "a.heic", unknown);
        assertHeader(MediaLibrary.Type.IMAGE, "a.avif", unknown);
        assertHeader(null, "a.txt", unknown);
    }

    @Test
    public void gifBudgetCountsPixelsFramesAndSize() throws Exception {
        File small = syntheticGif("small.gif", 100, 100, 10);
        assertTrue(MediaLibrary.gifWithinBudget(small));
        assertEquals(100_000L, MediaLibrary.gifPixelFrames(small));

        File exact = syntheticGif("exact.gif", 1000, 1000, 60);
        assertTrue(MediaLibrary.gifWithinBudget(exact));
        assertEquals(60_000_000L, MediaLibrary.gifPixelFrames(exact));

        File tooBigArea = syntheticGif("area.gif", 1100, 1000, 1);
        assertFalse(MediaLibrary.gifWithinBudget(tooBigArea));

        File tooManyFrames = syntheticGif("frames.gif", 1000, 1000, 61);
        assertFalse(MediaLibrary.gifWithinBudget(tooManyFrames));

        File malformed = temp.newFile("bad.gif");
        Files.write(malformed.toPath(), "GIF89a".getBytes(StandardCharsets.US_ASCII));
        assertEquals(Long.MAX_VALUE, MediaLibrary.gifPixelFrames(malformed));
    }

    private File syntheticGif(String name, int width, int height, int frames) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write("GIF89a".getBytes(StandardCharsets.US_ASCII));
        out.write(width & 0xff);
        out.write((width >> 8) & 0xff);
        out.write(height & 0xff);
        out.write((height >> 8) & 0xff);
        out.write(0x80);
        out.write(0);
        out.write(0);
        out.write(new byte[6]);
        for (int i = 0; i < frames; i++) {
            out.write(0x2c);
            out.write(new byte[8]);
            out.write(0x00);
            out.write(0x02);
            out.write(2);
            out.write(0);
            out.write(0);
            out.write(0);
        }
        out.write(0x3b);
        File file = new File(temp.getRoot(), name);
        Files.write(file.toPath(), out.toByteArray());
        return file;
    }

    @Test
    public void parsesPlayOrderValues() {
        assertEquals(MediaLibrary.PlayOrder.NAME, MediaLibrary.PlayOrder.parse(" Name "));
        assertEquals(MediaLibrary.PlayOrder.DATE, MediaLibrary.PlayOrder.parse("date"));
        assertEquals(MediaLibrary.PlayOrder.RANDOM, MediaLibrary.PlayOrder.parse(null));
        assertEquals(MediaLibrary.PlayOrder.RANDOM, MediaLibrary.PlayOrder.parse("shuffle"));
    }

    @Test
    public void ordersByNameCaseInsensitive() throws Exception {
        List<MediaLibrary.MediaItem> items = new ArrayList<>();
        items.add(new MediaLibrary.MediaItem(temp.newFile("b.jpg"), MediaLibrary.Type.IMAGE));
        items.add(new MediaLibrary.MediaItem(temp.newFile("A.jpg"), MediaLibrary.Type.IMAGE));
        items.add(new MediaLibrary.MediaItem(temp.newFile("c.jpg"), MediaLibrary.Type.IMAGE));

        List<MediaLibrary.MediaItem> ordered = MediaLibrary.orderMedia(
                items, MediaLibrary.PlayOrder.NAME);

        assertEquals("A.jpg", ordered.get(0).file.getName());
        assertEquals("b.jpg", ordered.get(1).file.getName());
        assertEquals("c.jpg", ordered.get(2).file.getName());
        assertEquals("b.jpg", items.get(0).file.getName());
    }

    @Test
    public void ordersByDateOldestFirst() throws Exception {
        File late = temp.newFile("a.jpg");
        File early = temp.newFile("b.jpg");
        File middle = temp.newFile("c.jpg");
        long base = 1_600_000_000_000L;
        assertTrue(late.setLastModified(base + 20_000L));
        assertTrue(early.setLastModified(base));
        assertTrue(middle.setLastModified(base + 10_000L));
        List<MediaLibrary.MediaItem> items = new ArrayList<>();
        items.add(new MediaLibrary.MediaItem(late, MediaLibrary.Type.IMAGE));
        items.add(new MediaLibrary.MediaItem(early, MediaLibrary.Type.IMAGE));
        items.add(new MediaLibrary.MediaItem(middle, MediaLibrary.Type.IMAGE));

        List<MediaLibrary.MediaItem> ordered = MediaLibrary.orderMedia(
                items, MediaLibrary.PlayOrder.DATE);

        assertEquals("b.jpg", ordered.get(0).file.getName());
        assertEquals("c.jpg", ordered.get(1).file.getName());
        assertEquals("a.jpg", ordered.get(2).file.getName());
    }

    @Test
    public void randomOrderKeepsEveryItem() throws Exception {
        List<MediaLibrary.MediaItem> items = new ArrayList<>();
        for (String name : new String[]{"one.jpg", "two.jpg", "three.jpg", "four.jpg"}) {
            items.add(new MediaLibrary.MediaItem(temp.newFile(name), MediaLibrary.Type.IMAGE));
        }

        List<MediaLibrary.MediaItem> ordered = MediaLibrary.orderMedia(
                items, MediaLibrary.PlayOrder.RANDOM);

        assertEquals(items.size(), ordered.size());
        List<String> expected = new ArrayList<>();
        for (MediaLibrary.MediaItem item : items) {
            expected.add(item.file.getName());
        }
        List<String> actual = new ArrayList<>();
        for (MediaLibrary.MediaItem item : ordered) {
            actual.add(item.file.getName());
        }
        Collections.sort(expected);
        Collections.sort(actual);
        assertEquals(expected, actual);
    }

    private File fixture(String path) throws Exception {
        URL url = getClass().getClassLoader().getResource(path);
        assertNotNull("Missing fixture: " + path, url);
        if ("file".equals(url.getProtocol())) {
            return new File(url.toURI());
        }
        File copy = temp.newFile(new File(path).getName());
        try (InputStream in = url.openStream()) {
            Files.copy(in, copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        return copy;
    }

    private void assertHeader(MediaLibrary.Type expected, String name, int... bytes)
            throws Exception {
        File file = temp.newFile(name);
        byte[] data = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            data[i] = (byte) bytes[i];
        }
        Files.write(file.toPath(), data);
        MediaLibrary.Type actual = MediaLibrary.detectType(file);
        if (expected == null) {
            assertNull(name, actual);
        } else {
            assertEquals(name, expected, actual);
        }
    }

    private int[] ftyp(String brand) {
        int[] bytes = new int[16];
        bytes[4] = 'f';
        bytes[5] = 't';
        bytes[6] = 'y';
        bytes[7] = 'p';
        for (int i = 0; i < 4; i++) {
            bytes[8 + i] = brand.charAt(i);
        }
        return bytes;
    }
}
