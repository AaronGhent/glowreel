package tv.projectivy.plugin.wallpaperprovider.api;

import android.os.Parcel;
import android.os.Parcelable;

public class Event implements Parcelable {
    public static final int TIME_ELAPSED = 1;
    public static final int NOW_PLAYING_CHANGED = 2;
    public static final int CARD_FOCUSED = 4;
    public static final int PROGRAM_CARD_FOCUSED = 8;
    public static final int LAUNCHER_IDLE_MODE_CHANGED = 16;

    public final int eventType;

    public Event(int eventType) {
        this.eventType = eventType;
    }

    protected Event(Parcel in) {
        eventType = in.readInt();
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(eventType);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<Event> CREATOR = new Creator<Event>() {
        @Override
        public Event createFromParcel(Parcel in) {
            return new Event(in);
        }

        @Override
        public Event[] newArray(int size) {
            return new Event[size];
        }
    };
}
