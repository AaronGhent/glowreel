package tv.projectivy.plugin.wallpaperprovider.glowreel;

import android.app.Service;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.IBinder;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import tv.projectivy.plugin.wallpaperprovider.api.Event;
import tv.projectivy.plugin.wallpaperprovider.api.IWallpaperProviderService;
import tv.projectivy.plugin.wallpaperprovider.api.Wallpaper;

public class WallpaperProviderService extends Service {

    private static final String TAG = "GlowreelPlugin";
    private static final Uri ITEMS = Uri.parse("content://nz.aghent.glowreel.media/items");

    private final IWallpaperProviderService.Stub binder =
            new IWallpaperProviderService.Stub() {
                @Override
                public List<Wallpaper> getWallpapers(Event event) {
                    if (event != null && event.eventType != Event.TIME_ELAPSED) {
                        return Collections.emptyList();
                    }
                    List<Wallpaper> result = new ArrayList<>();
                    try (Cursor cursor = getContentResolver().query(
                            ITEMS, new String[]{"uri", "kind", "name"}, null, null, null)) {
                        if (cursor == null) {
                            return result;
                        }
                        while (cursor.moveToNext()) {
                            String uri = cursor.getString(0);
                            String kind = cursor.getString(1);
                            String name = cursor.getString(2);
                            if (uri == null) {
                                continue;
                            }
                            int type = "VIDEO".equals(kind)
                                    ? Wallpaper.TYPE_VIDEO
                                    : Wallpaper.TYPE_IMAGE;
                            result.add(new Wallpaper(uri, type, Wallpaper.DISPLAY_CROP,
                                    name, "Glowreel", "Glowreel", null));
                        }
                    } catch (RuntimeException error) {
                        Log.w(TAG, "Could not query Glowreel media", error);
                    }
                    return result;
                }

                @Override
                public String getPreferences() {
                    return "{}";
                }

                @Override
                public void setPreferences(String params) {
                }
            };

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }
}
