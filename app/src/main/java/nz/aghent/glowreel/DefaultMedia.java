package nz.aghent.glowreel;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Copies the bundled starter clips into the screensaver folder on first run.
 * Defaults are skipped when the folder already has a video, and a version
 * marker stops them coming back after the user deletes them.
 */
public final class DefaultMedia {

    private static final String TAG = "GlowreelDefaults";
    private static final String PREFS = "glowreel";
    private static final String VERSION_KEY = "defaults_version";
    private static final int VERSION = 6;
    private static final String CLIP_DIR = "defaults";
    private static final String[] CLIP_SUFFIXES = {".mp4"};

    private DefaultMedia() {
    }

    /**
     * Synchronized so the viewer, the dream and the setup screen cannot copy the
     * same file at once.
     */
    public static synchronized void ensure(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getInt(VERSION_KEY, 0) >= VERSION) {
            return;
        }

        if (!MediaLibrary.videos(app).isEmpty()) {
            prefs.edit().putInt(VERSION_KEY, VERSION).apply();
            return;
        }

        AssetManager assets = app.getAssets();
        int copied = 0;
        List<File> created = new ArrayList<>();
        try {
            copied = copyDir(assets, CLIP_DIR,
                    MediaLibrary.screensaverDir(app), CLIP_SUFFIXES, created);
        } catch (IOException error) {
            for (File file : created) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            Log.w(TAG, "Could not copy default clips", error);
            return;
        }

        if (copied > 0) {
            prefs.edit().putInt(VERSION_KEY, VERSION).apply();
            Log.i(TAG, "Copied " + copied + " default clips");
        }
    }

    /** Runs the copy off the main thread, then calls back on the main thread. */
    public static void ensureAsync(Context context, Runnable done) {
        Context app = context.getApplicationContext();
        new Thread(() -> {
            ensure(app);
            new Handler(Looper.getMainLooper()).post(done);
        }, "default-media").start();
    }

    private static int copyDir(AssetManager assets, String assetDir, File target,
                               String[] suffixes, List<File> created) throws IOException {
        //noinspection ResultOfMethodCallIgnored
        target.mkdirs();
        String[] names = assets.list(assetDir);
        if (names == null) {
            return 0;
        }
        int copied = 0;
        for (String name : names) {
            if (!hasSuffix(name, suffixes)) {
                continue;
            }
            File out = new File(target, name);
            if (!out.isFile()) {
                copy(assets, assetDir + "/" + name, out);
                created.add(out);
            }
            copied++;
        }
        return copied;
    }

    private static boolean hasSuffix(String name, String[] suffixes) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String suffix : suffixes) {
            if (lower.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private static void copy(AssetManager assets, String name, File out) throws IOException {
        File temp = new File(out.getParentFile(), out.getName() + ".tmp");
        try (InputStream in = assets.open(name);
             OutputStream stream = new FileOutputStream(temp)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                stream.write(buffer, 0, read);
            }
        }
        if (!temp.renameTo(out)) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            throw new IOException("Could not rename " + temp + " to " + out);
        }
    }
}
