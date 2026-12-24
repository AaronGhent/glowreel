package nz.aghent.glowreel;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.os.ParcelFileDescriptor;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RunWith(AndroidJUnit4.class)
public class GlowreelE2ETest {

    private static final long BASE_TIME_MS = 1_600_000_000_000L;
    private static final String RED = "01_red.jpg";
    private static final String GREEN = "02_green.jpg";
    private static final String BLUE = "03_blue.jpg";

    private Context context;
    private UiDevice device;
    private File root;
    private File screensaverDir;
    private File wallpaperDir;
    private File configFile;
    private File screensaverBackup;
    private File wallpaperBackup;
    private byte[] savedConfig;
    private boolean hadScreensaver;
    private boolean hadWallpaper;
    private boolean hadConfig;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        Assume.assumeTrue("E2E changes app media; run on an emulator",
                Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish")
                        || Build.FINGERPRINT.contains("generic"));
        root = context.getExternalFilesDir(null);
        assertNotNull(root);
        screensaverDir = new File(root, "screensaver");
        wallpaperDir = new File(root, "wallpapers");
        configFile = new File(root, "config.properties");
        screensaverBackup = new File(root, "screensaver.e2e-backup");
        wallpaperBackup = new File(root, "wallpapers.e2e-backup");

        deleteRecursively(screensaverBackup);
        deleteRecursively(wallpaperBackup);
        hadScreensaver = screensaverDir.exists();
        if (hadScreensaver) {
            assertTrue(screensaverDir.renameTo(screensaverBackup));
        }
        hadWallpaper = wallpaperDir.exists();
        if (hadWallpaper) {
            assertTrue(wallpaperDir.renameTo(wallpaperBackup));
        }
        hadConfig = configFile.isFile();
        savedConfig = hadConfig ? readAll(configFile) : null;
        assertTrue(screensaverDir.mkdirs() || screensaverDir.isDirectory());
        assertTrue(wallpaperDir.mkdirs() || wallpaperDir.isDirectory());

        writeImage(RED, Color.rgb(220, 30, 30), 3_000L);
        writeImage(GREEN, Color.rgb(30, 220, 30), 1_000L);
        writeImage(BLUE, Color.rgb(30, 30, 220), 2_000L);
        writeConfig("random");
        device.wakeUp();
    }

    @After
    public void tearDown() throws Exception {
        if (root == null) {
            return;
        }
        deleteRecursively(screensaverDir);
        deleteRecursively(wallpaperDir);
        if (screensaverBackup.exists()) {
            assertTrue(screensaverBackup.renameTo(screensaverDir));
        }
        if (wallpaperBackup.exists()) {
            assertTrue(wallpaperBackup.renameTo(wallpaperDir));
        }
        if (hadConfig) {
            writeAll(configFile, savedConfig);
        } else {
            configFile.delete();
        }
    }

    @Test
    public void defaultFadeAndLoopSettings() {
        configFile.delete();
        assertEquals(2000, MediaLibrary.fadeMs(context, "wallpaper.fade.ms"));
        assertEquals(2000, MediaLibrary.fadeMs(context, "screensaver.fade.ms"));
    }

    @Test
    public void clockSettingsWriteConfig() throws Exception {
        writeConfig("random");
        try (ActivityScenario<SettingsActivity> ignored =
                     ActivityScenario.launch(SettingsActivity.class)) {
            findWithScroll("Clock style").click();
            UiObject2 classic = device.wait(Until.findObject(By.text("Classic")), 3000);
            assertNotNull("Classic style option", classic);
            classic.click();
            waitForStringConfig("clock.style", "classic");

            findWithScroll("Clock colour").click();
            UiObject2 amber = device.wait(Until.findObject(By.text("Amber")), 3000);
            assertNotNull("Amber colour option", amber);
            amber.click();
            waitForStringConfig("clock.color", "amber");
        }
    }

    private void waitForStringConfig(String key, String expected) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (expected.equals(MediaLibrary.stringConfig(context, key, ""))) {
                return;
            }
            Thread.sleep(100);
        }
        fail(key + " did not change to " + expected);
    }

    @Test
    public void audioToggleWritesConfig() throws Exception {
        writeConfig("random");
        try (ActivityScenario<SettingsActivity> ignored =
                     ActivityScenario.launch(SettingsActivity.class)) {
            UiObject2 row = findWithScroll("Play audio");
            assertNotNull("Play audio row", row);
            row.click();
            waitForAudio(true);
            findWithScroll("Play audio").click();
            waitForAudio(false);
            assertFalse(MediaLibrary.booleanConfig(context, "audio.enabled", true));
        }
    }

    @Test
    public void gifBudgetHidesHeavyGifs() throws Exception {
        writeSyntheticGif(new File(screensaverDir, "small.gif"), 100, 100, 10);
        writeSyntheticGif(new File(screensaverDir, "big.gif"), 2000, 1000, 1);
        writeSyntheticGif(new File(screensaverDir, "tall.gif"), 1000, 1000, 61);

        List<String> names = new ArrayList<>();
        for (MediaLibrary.MediaItem item : MediaLibrary.allMedia(context)) {
            names.add(item.file.getName());
        }
        assertTrue(names.contains("small.gif"));
        assertFalse(names.contains("big.gif"));
        assertFalse(names.contains("tall.gif"));
    }

    @Test
    public void mediaProviderListsAndServesFixtures() throws Exception {
        Uri items = Uri.parse("content://nz.aghent.glowreel.media/items");
        Map<String, String> uris = new HashMap<>();
        try (Cursor cursor = context.getContentResolver().query(
                items, new String[]{"uri", "kind", "name"}, null, null, null)) {
            assertNotNull(cursor);
            while (cursor.moveToNext()) {
                String name = cursor.getString(2);
                if (RED.equals(name) || GREEN.equals(name) || BLUE.equals(name)) {
                    assertEquals("IMAGE", cursor.getString(1));
                    uris.put(name, cursor.getString(0));
                }
            }
        }
        assertTrue(uris.keySet().containsAll(Arrays.asList(RED, GREEN, BLUE)));

        byte[] expected = readAll(new File(screensaverDir, RED));
        try (InputStream in = context.getContentResolver().openInputStream(
                Uri.parse(uris.get(RED)))) {
            assertNotNull(in);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) > 0) {
                out.write(buffer, 0, count);
            }
            assertArrayEquals(expected, out.toByteArray());
        }

        boolean blocked = false;
        try (InputStream ignored = context.getContentResolver().openInputStream(
                Uri.parse("content://nz.aghent.glowreel.media/file/..%2F..%2Fconfig.properties"))) {
            // A null stream also counts as blocked.
        } catch (FileNotFoundException | SecurityException expectedError) {
            blocked = true;
        }
        assertTrue(blocked);
    }

    @Test
    public void defaultOrderIsRandom() {
        configFile.delete();
        assertEquals(MediaLibrary.PlayOrder.RANDOM, MediaLibrary.playOrder(context));
        writeConfig("bogus");
        assertEquals(MediaLibrary.PlayOrder.RANDOM, MediaLibrary.playOrder(context));
    }

    @Test
    public void orderedMediaFollowsNameAndDate() {
        writeConfig("name");
        assertEquals(RED, MediaLibrary.orderedMedia(context).get(0).file.getName());
        writeConfig("date");
        List<MediaLibrary.MediaItem> byDate = MediaLibrary.orderedMedia(context);
        assertEquals(GREEN, byDate.get(0).file.getName());
        assertEquals(BLUE, byDate.get(1).file.getName());
        assertEquals(RED, byDate.get(2).file.getName());
    }

    @Test
    public void settingsPlayOrderDialogWritesConfig() throws Exception {
        writeConfig("random");
        try (ActivityScenario<SettingsActivity> ignored =
                     ActivityScenario.launch(SettingsActivity.class)) {
            UiObject2 row = findWithScroll("Play order");
            assertNotNull("Play order row", row);
            assertEquals("random", MediaLibrary.stringConfig(context, "media.order", ""));

            row.click();
            UiObject2 byName = device.wait(Until.findObject(By.text("File name")), 3000);
            assertNotNull("File name option", byName);
            byName.click();
            waitForOrder(MediaLibrary.PlayOrder.NAME);
            assertEquals("name", MediaLibrary.stringConfig(context, "media.order", ""));
            assertNotNull("Subtitle updates",
                    device.wait(Until.findObject(By.text("File name")), 3000));

            findWithScroll("Play order").click();
            UiObject2 random = device.wait(Until.findObject(By.text("Random")), 3000);
            assertNotNull("Random option", random);
            random.click();
            waitForOrder(MediaLibrary.PlayOrder.RANDOM);
            assertEquals("random", MediaLibrary.stringConfig(context, "media.order", ""));
        }
    }

    @Test
    public void settingsShowsVersionAndBuild() throws Exception {
        try (ActivityScenario<SettingsActivity> ignored =
                     ActivityScenario.launch(SettingsActivity.class)) {
            int height = device.getDisplayHeight();
            for (int i = 0; i < 4; i++) {
                device.swipe(device.getDisplayWidth() / 2, height * 3 / 4,
                        device.getDisplayWidth() / 2, height / 4, 20);
                device.waitForIdle();
            }
            String expected = "Version " + BuildConfig.VERSION_NAME + " ("
                    + BuildConfig.VERSION_CODE + "), build " + BuildConfig.COMMIT_ID;
            assertNotNull("Version line", device.wait(Until.findObject(By.text(expected)), 3000));
        }
    }

    @Test
    public void previewFollowsNameOrderAndTouchNavigation() throws Exception {
        writeConfig("name");
        try (ActivityScenario<MainActivity> ignored =
                     ActivityScenario.launch(MainActivity.class)) {
            assertCenterColor("red", 10_000);
            assertNotNull("Touch hint", device.wait(Until.findObject(By.textContains("Tap right")), 4000));
            int width = device.getDisplayWidth();
            int height = device.getDisplayHeight();
            device.click(width * 3 / 4, height / 2);
            assertCenterColor("green", 6000);
            device.click(width / 4, height / 2);
            assertCenterColor("red", 6000);
        }
    }

    @Test
    public void previewFollowsDateOrder() throws Exception {
        writeConfig("date");
        try (ActivityScenario<MainActivity> ignored =
                     ActivityScenario.launch(MainActivity.class)) {
            assertCenterColor("green", 10_000);
            device.click(device.getDisplayWidth() * 3 / 4, device.getDisplayHeight() / 2);
            assertCenterColor("blue", 6000);
        }
    }

    @Test
    public void screensaverFollowsNameOrder() throws Exception {
        writeConfig("name");
        shell("settings put secure screensaver_components nz.aghent.glowreel/.ScreensaverService");
        shell("logcat -c");
        shell("am start -n com.android.systemui/.Somnambulator");
        try {
            long deadline = System.currentTimeMillis() + 25_000;
            List<String> shown = new ArrayList<>();
            while (System.currentTimeMillis() < deadline) {
                String log = shell("logcat -d -s GlowreelScreensaver");
                shown = shownImages(log);
                if (shown.contains(RED) && shown.contains(GREEN)) {
                    break;
                }
                Thread.sleep(500);
            }
            assertTrue("dream showed " + shown,
                    shown.contains(RED) && shown.contains(GREEN));
            assertTrue("red before green: " + shown,
                    shown.indexOf(RED) < shown.indexOf(GREEN));
        } finally {
            shell("input keyevent KEYCODE_BACK");
        }
    }

    private void writeSyntheticGif(File file, int width, int height, int frames) throws Exception {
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
        try (FileOutputStream stream = new FileOutputStream(file)) {
            stream.write(out.toByteArray());
        }
    }

    private void writeConfig(String order) {
        MediaLibrary.setStringConfig(context, "media.order", order);
        MediaLibrary.setIntConfig(context, "wallpaper.interval.seconds", 3);
        MediaLibrary.setIntConfig(context, "wallpaper.fade.ms", 0);
        MediaLibrary.setIntConfig(context, "screensaver.video.seconds", 5);
        MediaLibrary.setIntConfig(context, "screensaver.fade.ms", 0);
        MediaLibrary.setIntConfig(context, "screensaver.min.shortside", 0);
        MediaLibrary.setBooleanConfig(context, "clock.enabled", false);
    }

    private void writeImage(String name, int color, long dateOffsetMs) throws Exception {
        File file = new File(screensaverDir, name);
        Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(color);
        try (FileOutputStream out = new FileOutputStream(file)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out));
        } finally {
            bitmap.recycle();
        }
        assertTrue("setLastModified " + name, file.setLastModified(BASE_TIME_MS + dateOffsetMs));
    }

    private UiObject2 findWithScroll(String text) throws Exception {
        UiObject2 object = device.findObject(By.text(text));
        int width = device.getDisplayWidth();
        int height = device.getDisplayHeight();
        for (int i = 0; i < 4 && object == null; i++) {
            device.swipe(width / 2, height * 3 / 4, width / 2, height / 4, 20);
            device.waitForIdle();
            object = device.wait(Until.findObject(By.text(text)), 1000);
        }
        return object;
    }

    private void waitForAudio(boolean expected) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (MediaLibrary.booleanConfig(context, "audio.enabled", false) == expected) {
                return;
            }
            Thread.sleep(100);
        }
        fail("audio.enabled did not change to " + expected);
    }

    private void waitForOrder(MediaLibrary.PlayOrder expected) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (MediaLibrary.playOrder(context) == expected) {
                return;
            }
            Thread.sleep(100);
        }
        fail("Config did not change to " + expected);
    }

    private void assertCenterColor(String expected, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        String actual = null;
        while (System.currentTimeMillis() < deadline) {
            Bitmap shot = InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation().takeScreenshot();
            if (shot != null) {
                int width = shot.getWidth();
                int height = shot.getHeight();
                long red = 0;
                long green = 0;
                long blue = 0;
                int count = 0;
                for (int x = width / 2 - 8; x <= width / 2 + 8; x += 4) {
                    for (int y = height / 2 - 8; y <= height / 2 + 8; y += 4) {
                        int pixel = shot.getPixel(x, y);
                        red += Color.red(pixel);
                        green += Color.green(pixel);
                        blue += Color.blue(pixel);
                        count++;
                    }
                }
                shot.recycle();
                red /= count;
                green /= count;
                blue /= count;
                if (red > green + 30 && red > blue + 30) {
                    actual = "red";
                } else if (green > red + 30 && green > blue + 30) {
                    actual = "green";
                } else if (blue > red + 30 && blue > green + 30) {
                    actual = "blue";
                } else {
                    actual = "other";
                }
                if (expected.equals(actual)) {
                    return;
                }
            }
            Thread.sleep(150);
        }
        fail("Expected " + expected + " in centre, saw " + actual);
    }

    private List<String> shownImages(String log) {
        List<String> result = new ArrayList<>();
        Matcher matcher = Pattern.compile("Showing IMAGE (.+)").matcher(log);
        while (matcher.find()) {
            result.add(matcher.group(1).trim());
        }
        return result;
    }

    private String shell(String command) throws IOException {
        ParcelFileDescriptor descriptor = InstrumentationRegistry.getInstrumentation()
                .getUiAutomation().executeShellCommand(command);
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(descriptor)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static byte[] readAll(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    private static void writeAll(File file, byte[] data) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(data);
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
