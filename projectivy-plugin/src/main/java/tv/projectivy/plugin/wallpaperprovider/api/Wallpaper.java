package tv.projectivy.plugin.wallpaperprovider.api;

import android.os.Parcel;
import android.os.Parcelable;

public class Wallpaper implements Parcelable {
    public static final int TYPE_IMAGE = 0;
    public static final int TYPE_DRAWABLE = 1;
    public static final int TYPE_ANIMATED_DRAWABLE = 2;
    public static final int TYPE_LOTTIE = 3;
    public static final int TYPE_VIDEO = 4;
    public static final int TYPE_COLOR = 5;

    public static final int DISPLAY_DEFAULT = 0;
    public static final int DISPLAY_CROP = 1;

    public final String uri;
    public final int type;
    public final int displayMode;
    public final String title;
    public final String source;
    public final String author;
    public final String actionUri;

    public Wallpaper(String uri, int type, int displayMode, String title,
                     String source, String author, String actionUri) {
        this.uri = uri;
        this.type = type;
        this.displayMode = displayMode;
        this.title = title;
        this.source = source;
        this.author = author;
        this.actionUri = actionUri;
    }

    protected Wallpaper(Parcel in) {
        uri = in.readString();
        type = in.readInt();
        displayMode = in.readInt();
        title = in.readString();
        source = in.readString();
        author = in.readString();
        actionUri = in.readString();
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(uri);
        dest.writeInt(type);
        dest.writeInt(displayMode);
        dest.writeString(title);
        dest.writeString(source);
        dest.writeString(author);
        dest.writeString(actionUri);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<Wallpaper> CREATOR = new Creator<Wallpaper>() {
        @Override
        public Wallpaper createFromParcel(Parcel in) {
            return new Wallpaper(in);
        }

        @Override
        public Wallpaper[] newArray(int size) {
            return new Wallpaper[size];
        }
    };
}
