package nz.aghent.glowreel;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.util.Log;

import androidx.documentfile.provider.DocumentFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Copies media from a document-provider tree into the app's media folders.
 *
 * Re-importing the same folder is safe: a file already present with the same
 * size is counted as skipped instead of being copied again.
 */
public final class MediaImporter {

    private static final String TAG = "GlowreelImport";
    private static final int MAX_DEPTH = 8;
    /** Free space kept back on the device after an import. */
    private static final long RESERVE_BYTES = 64L * 1024 * 1024;
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);

    public enum Status { OK, BUSY, UNREADABLE, OUT_OF_SPACE, FAILED }

    public static final class Result {
        public final Status status;
        public final int copied;
        public final int skipped;
        /** Error detail for {@link Status#FAILED}, otherwise null. */
        public final String detail;

        Result(Status status, int copied, int skipped, String detail) {
            this.status = status;
            this.copied = copied;
            this.skipped = skipped;
            this.detail = detail;
        }
    }

    public interface Callback {
        void onDone(Result result);
    }

    private static final class Counts {
        int copied;
        int skipped;
        boolean outOfSpace;
    }

    private MediaImporter() {
    }

    /** Starts an import on a background thread. Only one import runs at a time. */
    public static void importTree(Context context, Uri treeUri, Callback callback) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        if (!RUNNING.compareAndSet(false, true)) {
            main.post(() -> callback.onDone(new Result(Status.BUSY, 0, 0, null)));
            return;
        }
        new Thread(() -> {
            Result result;
            try {
                DocumentFile tree = DocumentFile.fromTreeUri(app, treeUri);
                if (tree == null || !tree.isDirectory()) {
                    result = new Result(Status.UNREADABLE, 0, 0, null);
                } else {
                    Counts counts = new Counts();
                    copyTree(app, tree, "", counts, 0);
                    result = new Result(counts.outOfSpace ? Status.OUT_OF_SPACE : Status.OK,
                            counts.copied, counts.skipped, null);
                }
            } catch (Exception failure) {
                Log.w(TAG, "Import failed", failure);
                String message = failure.getMessage();
                result = new Result(Status.FAILED, 0, 0,
                        message == null ? failure.getClass().getSimpleName() : message);
            } finally {
                RUNNING.set(false);
            }
            Result done = result;
            main.post(() -> callback.onDone(done));
        }, "media-import").start();
    }

    private static void copyTree(Context context, DocumentFile dir, String relative,
                                 Counts counts, int depth) {
        if (depth > MAX_DEPTH) {
            return;
        }
        DocumentFile[] children = dir.listFiles();
        for (DocumentFile child : children) {
            if (counts.outOfSpace) {
                return;
            }
            if (child.isDirectory()) {
                copyTree(context, child, relative + sanitize(child.getName()) + "/",
                        counts, depth + 1);
                continue;
            }
            MediaLibrary.Type type = MediaLibrary.detectType(context, child.getUri());
            if (type == null) {
                counts.skipped++;
                continue;
            }
            File root = MediaLibrary.root(context);
            File targetDir = type == MediaLibrary.Type.VIDEO
                    ? MediaLibrary.screensaverDir(context)
                    : MediaLibrary.wallpaperDir(context);
            File subdir = relative.isEmpty() ? targetDir : new File(targetDir, relative);
            //noinspection ResultOfMethodCallIgnored
            subdir.mkdirs();

            String name = MediaLibrary.listableName(sanitize(child.getName()), type);
            long length = child.length();
            File out = targetFor(subdir, name, length);
            if (out == null) {
                counts.skipped++;
                continue;
            }
            if (length > 0 && length + RESERVE_BYTES > availableBytes(root)) {
                counts.outOfSpace = true;
                return;
            }
            try {
                copy(context, child.getUri(), out);
                counts.copied++;
            } catch (IOException failure) {
                Log.w(TAG, "Could not copy " + child.getUri(), failure);
                counts.skipped++;
            }
        }
    }

    /**
     * Returns where to write {@code name}, or null when the same file (same name
     * and size) already exists. Names that clash with a different file get a
     * numeric suffix.
     */
    private static File targetFor(File dir, String name, long length) {
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        File candidate = new File(dir, name);
        for (int i = 2; ; i++) {
            if (!candidate.exists()) {
                return candidate;
            }
            if (length > 0 && candidate.isFile() && candidate.length() == length) {
                return null;
            }
            candidate = new File(dir, base + "_" + i + extension);
        }
    }

    private static long availableBytes(File path) {
        try {
            return new StatFs(path.getPath()).getAvailableBytes();
        } catch (RuntimeException failure) {
            // Unknown: let the copy try and report its own error.
            return Long.MAX_VALUE;
        }
    }

    /** Makes a provider-supplied name safe to use as a single path segment. */
    static String sanitize(String name) {
        if (name == null) {
            return "media";
        }
        String clean = name.replaceAll("[/\\\\\\x00]", "_").trim();
        if (clean.isEmpty() || clean.equals(".") || clean.equals("..")) {
            return "media";
        }
        return clean;
    }

    private static void copy(Context context, Uri uri, File out) throws IOException {
        File temp = new File(out.getParentFile(), out.getName() + ".tmp");
        try {
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    throw new IOException("Could not open " + uri);
                }
                try (OutputStream stream = new FileOutputStream(temp)) {
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        stream.write(buffer, 0, read);
                    }
                }
            }
            if (!temp.renameTo(out)) {
                throw new IOException("Could not rename " + temp + " to " + out);
            }
        } catch (IOException | RuntimeException failure) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            throw failure;
        }
    }
}
