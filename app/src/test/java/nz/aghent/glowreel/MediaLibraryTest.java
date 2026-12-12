package nz.aghent.glowreel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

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
