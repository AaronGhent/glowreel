package nz.aghent.glowreel;

import android.content.ContentProvider;
import android.content.Context;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Read-only access to Glowreel media for the Projectivy wallpaper plugin.
 *
 * content://nz.aghent.glowreel.media/items lists media rows (uri, kind, name).
 * content://nz.aghent.glowreel.media/file/&lt;path&gt; opens one file.
 */
public class MediaProvider extends ContentProvider {

    public static final String AUTHORITY = "nz.aghent.glowreel.media";
    public static final String COLUMN_URI = "uri";
    public static final String COLUMN_KIND = "kind";
    public static final String COLUMN_NAME = "name";

    private Context context() {
        Context context = getContext();
        if (context == null) {
            throw new IllegalStateException("provider is not attached");
        }
        return context;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        List<String> segments = uri.getPathSegments();
        if (segments.isEmpty() || !"items".equals(segments.get(0))) {
            return null;
        }
        String[] columns = projection != null
                ? projection
                : new String[]{COLUMN_URI, COLUMN_KIND, COLUMN_NAME};
        MatrixCursor cursor = new MatrixCursor(columns);
        List<MediaLibrary.MediaItem> items = MediaLibrary.allMedia(context());
        for (MediaLibrary.MediaItem item : items) {
            Object[] row = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) {
                switch (columns[i]) {
                    case COLUMN_URI:
                        row[i] = fileUri(item.file).toString();
                        break;
                    case COLUMN_KIND:
                        row[i] = item.type.name();
                        break;
                    case COLUMN_NAME:
                    case OpenableColumns.DISPLAY_NAME:
                        row[i] = item.file.getName();
                        break;
                    case OpenableColumns.SIZE:
                        row[i] = item.file.length();
                        break;
                    default:
                        row[i] = null;
                        break;
                }
            }
            cursor.addRow(row);
        }
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        File file = fileFor(uri);
        if (file == null) {
            return null;
        }
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            return "application/octet-stream";
        }
        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        if (mime != null) {
            return mime;
        }
        switch (extension) {
            case "webm":
                return "video/webm";
            case "gif":
                return "image/gif";
            case "webp":
                return "image/webp";
            default:
                return "application/octet-stream";
        }
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = fileFor(uri);
        if (file == null || !file.isFile()) {
            throw new FileNotFoundException(uri.toString());
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read only");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read only");
    }

    private Uri fileUri(File file) {
        File root = MediaLibrary.root(context());
        Uri.Builder builder = new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath("file");
        String rootPath = root.getAbsolutePath();
        String path = file.getAbsolutePath();
        if (path.startsWith(rootPath + File.separator)) {
            path = path.substring(rootPath.length() + 1);
        }
        for (String part : path.split(File.separator)) {
            if (!part.isEmpty()) {
                builder.appendPath(part);
            }
        }
        return builder.build();
    }

    private File fileFor(Uri uri) {
        List<String> segments = uri.getPathSegments();
        if (segments.size() < 2 || !"file".equals(segments.get(0))) {
            return null;
        }
        try {
            File root = MediaLibrary.root(context()).getCanonicalFile();
            File file = root;
            for (int i = 1; i < segments.size(); i++) {
                file = new File(file, segments.get(i));
            }
            file = file.getCanonicalFile();
            if (!file.getPath().startsWith(root.getPath() + File.separator)) {
                return null;
            }
            return file;
        } catch (IOException error) {
            return null;
        }
    }
}
