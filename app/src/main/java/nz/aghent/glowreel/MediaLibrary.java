package nz.aghent.glowreel;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/** Filesystem access and media-type detection for the two app folders. */
@OptIn(markerClass = UnstableApi.class)
public final class MediaLibrary {

    public enum Type { VIDEO, GIF, IMAGE }

    public enum PlayOrder {
        RANDOM("random"), NAME("name"), DATE("date");

        public final String configValue;

        PlayOrder(String configValue) {
            this.configValue = configValue;
        }

        public static PlayOrder parse(String value) {
            if (value == null) {
                return RANDOM;
            }
            String trimmed = value.trim().toLowerCase(Locale.ROOT);
            for (PlayOrder order : values()) {
                if (order.configValue.equals(trimmed)) {
                    return order;
                }
            }
            return RANDOM;
        }
    }

    public static final class MediaItem {
        public final File file;
        public final Type type;

        public MediaItem(File file, Type type) {
            this.file = file;
            this.type = type;
        }
    }

    private static final int MIN_SLIDESHOW_SECONDS = 3;
    /** Movie.decodeFile takes seconds on large GIFs; skip them so the dream stays responsive. */
    private static final long MAX_GIF_BYTES = 8L * 1024 * 1024;
    private static final long MAX_GIF_AREA = 1_000_000L;
    private static final long MAX_GIF_PIXEL_FRAMES = 60_000_000L;

    private static final String[] MEDIA_EXTENSIONS = {
            ".mp4", ".webm", ".gifv", ".m4v", ".mov",
            ".gif", ".jpg", ".jpeg", ".png", ".webp", ".bmp", ".heic", ".heif", ".avif"
    };
    private static final String[] IMAGE_EXTENSIONS = {
            ".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp", ".heic", ".heif", ".avif"
    };
    private static final String[] VIDEO_EXTENSIONS = {
            ".mp4", ".webm", ".gifv", ".m4v", ".mov"
    };

    private MediaLibrary() {
    }

    public static File root(Context context) {
        File external = context.getExternalFilesDir(null);
        return external != null ? external : context.getFilesDir();
    }

    public static File screensaverDir(Context context) {
        return new File(root(context), "screensaver");
    }

    public static File wallpaperDir(Context context) {
        return new File(root(context), "wallpapers");
    }

    public static void ensureDirs(Context context) {
        //noinspection ResultOfMethodCallIgnored
        screensaverDir(context).mkdirs();
        //noinspection ResultOfMethodCallIgnored
        wallpaperDir(context).mkdirs();
    }

    /** Every supported file in the screensaver folder, typed by content. */
    public static List<MediaItem> screensaverMedia(Context context) {
        List<MediaItem> result = new ArrayList<>();
        for (File file : listFiles(screensaverDir(context), MEDIA_EXTENSIONS)) {
            Type type = detectType(file);
            if (type == Type.GIF && !gifWithinBudget(file)) {
                continue;
            }
            if (type == Type.VIDEO && MediaLibrary.isTelevision(context)
                    && file.getName().toLowerCase(Locale.ROOT).endsWith(".webm")) {
                continue;
            }
            if (type != null) {
                result.add(new MediaItem(file, type));
            }
        }
        return result;
    }

    /** Images, GIFs and videos in the wallpapers folder, typed by content. */
    public static List<MediaItem> wallpaperMedia(Context context) {
        List<MediaItem> result = new ArrayList<>();
        for (File file : listFiles(wallpaperDir(context), MEDIA_EXTENSIONS)) {
            Type type = detectType(file);
            if (type == Type.GIF && !gifWithinBudget(file)) {
                continue;
            }
            if (type == Type.VIDEO && MediaLibrary.isTelevision(context)
                    && file.getName().toLowerCase(Locale.ROOT).endsWith(".webm")) {
                continue;
            }
            if (type != null) {
                result.add(new MediaItem(file, type));
            }
        }
        return result;
    }

    public static List<File> videos(Context context) {
        return listFiles(screensaverDir(context), VIDEO_EXTENSIONS);
    }

    public static List<File> images(Context context) {
        return listFiles(wallpaperDir(context), IMAGE_EXTENSIONS);
    }

    /**
     * Returns a file name the library will list. A name whose extension is not a
     * supported media extension gets the default extension for its detected type,
     * so an extensionless or unusual file is not copied and then ignored.
     */
    public static String listableName(String name, Type type) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String extension : MEDIA_EXTENSIONS) {
            if (lower.endsWith(extension)) {
                return name;
            }
        }
        switch (type) {
            case VIDEO:
                return name + ".mp4";
            case GIF:
                return name + ".gif";
            default:
                return name + ".jpg";
        }
    }

    /** True when a GIF is small enough for Movie to decode and draw smoothly. */
    static boolean gifWithinBudget(File file) {
        if (file.length() > MAX_GIF_BYTES) {
            return false;
        }
        long pixelFrames = gifPixelFrames(file);
        return pixelFrames > 0 && pixelFrames <= MAX_GIF_PIXEL_FRAMES;
    }

    /**
     * Reads the GIF logical screen size and counts image descriptors without
     * decoding pixels. Returns width * height * frames, or Long.MAX_VALUE when
     * the file is malformed or exceeds the area limit. Uses a buffered stream:
     * RandomAccessFile.read()/seek per sub-block made the media scan take 37 s.
     */
    static long gifPixelFrames(File file) {
        try (InputStream in = new BufferedInputStream(new FileInputStream(file), 64 * 1024)) {
            byte[] header = new byte[13];
            if (!readFully(in, header)) {
                return Long.MAX_VALUE;
            }
            if (header[0] != 'G' || header[1] != 'I' || header[2] != 'F') {
                return Long.MAX_VALUE;
            }
            int width = (header[6] & 0xff) | ((header[7] & 0xff) << 8);
            int height = (header[8] & 0xff) | ((header[9] & 0xff) << 8);
            long area = (long) width * height;
            if (area <= 0 || area > MAX_GIF_AREA) {
                return Long.MAX_VALUE;
            }
            int packed = header[10] & 0xff;
            if ((packed & 0x80) != 0) {
                skipFully(in, 3L * (1 << ((packed & 0x07) + 1)));
            }
            long frames = 0;
            while (true) {
                int block = in.read();
                if (block < 0 || block == 0x3b) {
                    break;
                }
                if (block == 0x21) {
                    in.read();
                    if (!skipSubBlocks(in)) {
                        break;
                    }
                } else if (block == 0x2c) {
                    frames++;
                    if (frames * area > MAX_GIF_PIXEL_FRAMES) {
                        return Long.MAX_VALUE;
                    }
                    byte[] descriptor = new byte[9];
                    if (!readFully(in, descriptor)) {
                        return Long.MAX_VALUE;
                    }
                    int imagePacked = descriptor[8] & 0xff;
                    if ((imagePacked & 0x80) != 0) {
                        skipFully(in, 3L * (1 << ((imagePacked & 0x07) + 1)));
                    }
                    in.read();
                    if (!skipSubBlocks(in)) {
                        break;
                    }
                } else {
                    break;
                }
            }
            return frames == 0 ? Long.MAX_VALUE : area * frames;
        } catch (IOException error) {
            return Long.MAX_VALUE;
        }
    }

    private static boolean readFully(InputStream in, byte[] buffer) throws IOException {
        int offset = 0;
        while (offset < buffer.length) {
            int read = in.read(buffer, offset, buffer.length - offset);
            if (read < 0) {
                return false;
            }
            offset += read;
        }
        return true;
    }

    private static void skipFully(InputStream in, long count) throws IOException {
        long remaining = count;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            if (skipped <= 0) {
                if (in.read() < 0) {
                    return;
                }
                skipped = 1;
            }
            remaining -= skipped;
        }
    }

    private static boolean skipSubBlocks(InputStream in) throws IOException {
        while (true) {
            int size = in.read();
            if (size <= 0) {
                return size == 0;
            }
            skipFully(in, size);
        }
    }

    public static List<MediaItem> allMedia(Context context) {
        List<MediaItem> result = new ArrayList<>(screensaverMedia(context));
        result.addAll(wallpaperMedia(context));
        Collections.sort(result,
                (a, b) -> a.file.getAbsolutePath().compareTo(b.file.getAbsolutePath()));
        return result;
    }

    private static List<File> listFiles(File dir, String[] extensions) {
        List<File> result = new ArrayList<>();
        collectFiles(dir, extensions, result, 0);
        Collections.sort(result);
        return result;
    }

    private static void collectFiles(File dir, String[] extensions, List<File> result, int depth) {
        if (dir == null || depth > 8 || !dir.isDirectory()) {
            return;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.isDirectory()) {
                collectFiles(file, extensions, result, depth + 1);
                continue;
            }
            if (!file.isFile()) {
                continue;
            }
            String name = file.getName().toLowerCase(Locale.ROOT);
            for (String extension : extensions) {
                if (name.endsWith(extension)) {
                    result.add(file);
                    break;
                }
            }
        }
    }

    /** Play order from config.properties; random when missing or unknown. */
    public static PlayOrder playOrder(Context context) {
        return PlayOrder.parse(stringConfig(context, "media.order", "random"));
    }

    /** All media in the configured order: random by default, or sorted. */
    public static List<MediaItem> orderedMedia(Context context) {
        return orderMedia(allMedia(context), playOrder(context));
    }

    /** Copies and orders a playlist. Random shuffles; name and date sort ascending. */
    public static List<MediaItem> orderMedia(List<MediaItem> items, PlayOrder order) {
        List<MediaItem> copy = new ArrayList<>(items);
        switch (order) {
            case NAME:
                Collections.sort(copy, (a, b) -> {
                    int byName = a.file.getName().compareToIgnoreCase(b.file.getName());
                    return byName != 0 ? byName
                            : a.file.getAbsolutePath().compareTo(b.file.getAbsolutePath());
                });
                break;
            case DATE:
                Collections.sort(copy, (a, b) -> {
                    int byDate = Long.compare(a.file.lastModified(), b.file.lastModified());
                    return byDate != 0 ? byDate
                            : a.file.getName().compareToIgnoreCase(b.file.getName());
                });
                break;
            default:
                Collections.shuffle(copy);
                break;
        }
        return copy;
    }

    /**
     * Decodes an image scaled down so it is no larger than the target size in
     * both dimensions. Returns null when the file is not a decodable image.
     */
    public static Bitmap decodeSampled(File file, int targetWidth, int targetHeight) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }

        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= targetWidth
                && bounds.outHeight / (sample * 2) >= targetHeight) {
            sample *= 2;
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        try {
            return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        } catch (OutOfMemoryError error) {
            return null;
        }
    }

    private static int parseInt(String value) {
        if (value == null) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    /** Short side of a video file, or 0 when it cannot be determined. */
    public static int videoShortSide(File file) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            int width = parseInt(retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int height = parseInt(retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            int rotation = parseInt(retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
            if (rotation == 90 || rotation == 270) {
                int swap = width;
                width = height;
                height = swap;
            }
            return Math.min(width, height);
        } catch (RuntimeException error) {
            return 0;
        } finally {
            try {
                retriever.release();
            } catch (IOException | RuntimeException ignored) {
                // Already released.
            }
        }
    }

    /** Whether the software decoder should be used for this video. */
    public static boolean useSoftwareDecoder(Context context, File file) {
        String mode = stringConfig(context, "screensaver.decoder", "auto");
        if ("software".equalsIgnoreCase(mode)) {
            return true;
        }
        if ("hardware".equalsIgnoreCase(mode)) {
            return false;
        }
        return !preferHardware(file);
    }

    /**
     * True for clips that the projector's hardware decoders handle reliably:
     * H.264 Baseline/Main with even 8-pixel aligned dimensions, or VP8/VP9,
     * up to 1080p area and 60 fps. Odd-sized and High-profile H.264 turn green
     * on the MStar decoder, so those stay on software.
     */
    public static boolean preferHardware(File file) {
        Format format = videoFormat(file);
        if (format == null || format.sampleMimeType == null) {
            return false;
        }
        if (format.width <= 0 || format.height <= 0) {
            return false;
        }
        if (format.width > 1920 || format.height > 1088) {
            return false;
        }
        if ((long) format.width * format.height > 1920L * 1080L) {
            return false;
        }
        if (format.frameRate > 60f) {
            return false;
        }
        if (!"video/avc".equals(format.sampleMimeType)) {
            return false;
        }
        if (format.width % 8 != 0 || format.height % 8 != 0) {
            return false;
        }
        String codecs = format.codecs;
        if (codecs == null || !codecs.startsWith("avc1.") || codecs.length() < 11) {
            return false;
        }
        try {
            int profile = Integer.parseInt(codecs.substring(5, 7), 16);
            int level = Integer.parseInt(codecs.substring(9, 11), 16);
            if (profile != 0x42 && profile != 0x4D) {
                return false;
            }
            return level <= 0x2A;
        } catch (NumberFormatException error) {
            return false;
        }
    }

    /** Reads the video track format, including frame rate, for capability checks. */
    public static Format videoFormat(File file) {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat mediaFormat = extractor.getTrackFormat(i);
                String mime = mediaFormat.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("video/")) {
                    continue;
                }
                Format.Builder builder = new Format.Builder().setSampleMimeType(mime);
                if (mediaFormat.containsKey(MediaFormat.KEY_WIDTH)) {
                    builder.setWidth(mediaFormat.getInteger(MediaFormat.KEY_WIDTH));
                }
                if (mediaFormat.containsKey(MediaFormat.KEY_HEIGHT)) {
                    builder.setHeight(mediaFormat.getInteger(MediaFormat.KEY_HEIGHT));
                }
                if (mediaFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                    builder.setFrameRate(mediaFormat.getFloat(MediaFormat.KEY_FRAME_RATE));
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        && mediaFormat.containsKey(MediaFormat.KEY_CODECS_STRING)) {
                    builder.setCodecs(mediaFormat.getString(MediaFormat.KEY_CODECS_STRING));
                }
                return builder.build();
            }
        } catch (IOException | RuntimeException ignored) {
            // Fall through to no format.
        } finally {
            extractor.release();
        }
        return null;
    }

    /**
     * Chooses a decoder that actually supports the file's resolution, frame
     * rate, profile and level. The preferred decoder is tried first, then the
     * other one. An empty list tells ExoPlayer to skip the file.
     */
    public static MediaCodecSelector decoderSelector(Context context, File file) {
        return decoderSelector(context, file, useSoftwareDecoder(context, file));
    }

    /** Decoder selector with an explicit software or hardware preference. */
    public static MediaCodecSelector decoderSelector(Context context, File file,
                                                     boolean preferSoftware) {
        final Format format = videoFormat(file);
        return (mimeType, requiresSecureDecoder, requiresTunnelingDecoder) -> {
            List<MediaCodecInfo> infos = MediaCodecUtil.getDecoderInfos(
                    mimeType, requiresSecureDecoder, requiresTunnelingDecoder);
            if (format == null || !mimeType.startsWith("video/")) {
                return infos;
            }
            List<MediaCodecInfo> software = new ArrayList<>();
            List<MediaCodecInfo> hardware = new ArrayList<>();
            for (MediaCodecInfo info : infos) {
                if (!info.isFormatSupported(context, format)) {
                    continue;
                }
                if (info.hardwareAccelerated) {
                    hardware.add(info);
                } else {
                    software.add(info);
                }
            }
            List<MediaCodecInfo> supported = new ArrayList<>();
            supported.addAll(preferSoftware ? software : hardware);
            supported.addAll(preferSoftware ? hardware : software);
            return supported;
        };
    }

    /**
     * Detect the real container/format from the file header, so .gifv can be
     * MP4, WebM or GIF, and a mislabelled file still plays correctly.
     */
    public static Type detectType(File file) {
        byte[] head = new byte[16];
        int read = 0;
        try (FileInputStream in = new FileInputStream(file)) {
            read = in.read(head);
        } catch (IOException ignored) {
            // Fall back to the extension.
        }
        return detectType(head, read, file.getName());
    }

    public static Type detectType(Context context, Uri uri) {
        byte[] head = new byte[16];
        int read = 0;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in != null) {
                read = in.read(head);
            }
        } catch (IOException ignored) {
            // Fall back to the name.
        }
        String name = uri.getLastPathSegment();
        return detectType(head, read, name == null ? "" : name);
    }

    private static Type detectType(byte[] head, int read, String fileName) {
        if (read >= 6 && head[0] == 'G' && head[1] == 'I' && head[2] == 'F' && head[3] == '8') {
            return Type.GIF;
        }
        if (read >= 3 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8
                && (head[2] & 0xFF) == 0xFF) {
            return Type.IMAGE;
        }
        if (read >= 8 && (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N'
                && head[3] == 'G') {
            return Type.IMAGE;
        }
        if (read >= 12 && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P') {
            return Type.IMAGE;
        }
        if (read >= 2 && head[0] == 'B' && head[1] == 'M') {
            return Type.IMAGE;
        }
        if (read >= 4 && (head[0] & 0xFF) == 0x1A && (head[1] & 0xFF) == 0x45
                && (head[2] & 0xFF) == 0xDF && (head[3] & 0xFF) == 0xA3) {
            return Type.VIDEO; // WebM / Matroska
        }
        if (read >= 12 && head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p') {
            String brand = new String(head, 8, 4, StandardCharsets.US_ASCII);
            if (brand.equals("avif") || brand.equals("avis")
                    || brand.startsWith("heic") || brand.startsWith("heix")
                    || brand.startsWith("heim") || brand.startsWith("heis")
                    || brand.startsWith("mif1") || brand.startsWith("msf1")) {
                return Type.IMAGE; // AVIF / HEIF
            }
            return Type.VIDEO; // MP4 / MOV / M4V
        }

        String name = fileName.toLowerCase(Locale.ROOT);
        if (name.endsWith(".gif")) {
            return Type.GIF;
        }
        for (String extension : VIDEO_EXTENSIONS) {
            if (name.endsWith(extension)) {
                return Type.VIDEO;
            }
        }
        for (String extension : IMAGE_EXTENSIONS) {
            if (name.endsWith(extension)) {
                return Type.IMAGE;
            }
        }
        return null;
    }

    public static Properties config(Context context) {
        Properties properties = new Properties();
        File file = new File(root(context), "config.properties");
        if (file.isFile()) {
            try (FileInputStream in = new FileInputStream(file)) {
                properties.load(in);
            } catch (IOException ignored) {
                // Defaults apply.
            }
        }
        return properties;
    }

    /** Delay between items in the viewer and the live wallpaper, in seconds. */
    public static int wallpaperIntervalSeconds(Context context) {
        return Math.max(MIN_SLIDESHOW_SECONDS,
                intConfig(context, "wallpaper.interval.seconds", 30));
    }

    /** Delay between items in the viewer and the live wallpaper, in milliseconds. */
    public static int slideshowIntervalMs(Context context) {
        return wallpaperIntervalSeconds(context) * 1000;
    }

    /** True on Android TV and Google TV devices, false on phones and tablets. */
    public static boolean isTelevision(Context context) {
        PackageManager pm = context.getPackageManager();
        return pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION);
    }

    /** Crossfade duration for a config key, clamped to 0 through 3000 milliseconds. */
    public static int fadeMs(Context context, String key) {
        return Math.max(0, Math.min(3000, intConfig(context, key, 2000)));
    }

    public static int intConfig(Context context, String key, int fallback) {
        String value = config(context).getProperty(key);
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public static String stringConfig(Context context, String key, String fallback) {
        String value = config(context).getProperty(key);
        return value == null ? fallback : value.trim();
    }

    public static boolean booleanConfig(Context context, String key, boolean fallback) {
        String value = config(context).getProperty(key);
        if (value == null) {
            return fallback;
        }
        return Boolean.parseBoolean(value.trim());
    }

    public static void setBooleanConfig(Context context, String key, boolean value) {
        setConfig(context, key, Boolean.toString(value));
    }

    public static void setIntConfig(Context context, String key, int value) {
        setConfig(context, key, Integer.toString(value));
    }

    public static void setStringConfig(Context context, String key, String value) {
        setConfig(context, key, value);
    }

    /**
     * Sets one key in config.properties. Other lines, including comments, are
     * kept as they are. The key is appended when it is not already present.
     */
    private static void setConfig(Context context, String key, String value) {
        File file = new File(root(context), "config.properties");
        String newLine = key + "=" + value;
        List<String> lines = new ArrayList<>();
        boolean replaced = false;
        if (file.isFile()) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.ISO_8859_1))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (!replaced && !trimmed.startsWith("#") && !trimmed.startsWith("!")
                            && isKeyLine(trimmed, key)) {
                        lines.add(newLine);
                        replaced = true;
                    } else {
                        lines.add(line);
                    }
                }
            } catch (IOException ignored) {
                // Start a new file below.
                lines.clear();
                replaced = false;
            }
        }
        if (!replaced) {
            lines.add(newLine);
        }
        try (OutputStreamWriter writer = new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.ISO_8859_1)) {
            for (String line : lines) {
                writer.write(line);
                writer.write('\n');
            }
        } catch (IOException ignored) {
            // The next read falls back to defaults.
        }
    }

    private static boolean isKeyLine(String trimmed, String key) {
        if (!trimmed.startsWith(key)) {
            return false;
        }
        if (trimmed.length() == key.length()) {
            return false;
        }
        char next = trimmed.charAt(key.length());
        return next == '=' || next == ':' || next == ' ' || next == '\t';
    }
}
