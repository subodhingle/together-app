package com.together.app.data;

import androidx.room.Room;
import android.content.Context;
import android.content.SharedPreferences;
import com.together.app.network.Backend;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

public final class Repository {
    public static final String LOCAL_ROOM = "local";
    public static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static Repository instance;
    public final Backend backend;
    public final SharedPreferences prefs;
    private final Cache cache;
    private final Context context;

    public static synchronized Repository open(Context context) {
        if (instance == null) instance = new Repository(context);
        return instance;
    }

    private Repository(Context context) {
        this.context = context.getApplicationContext();
        prefs = this.context.getSharedPreferences("together", Context.MODE_PRIVATE);
        backend = new Backend(prefs);
        cache = Room.databaseBuilder(this.context, Cache.class, "together.db").build();
    }

    public String room() { return prefs.getString("room", ""); }
    public String user() { return prefs.getString("uid", ""); }
    public List<Event> recent(int limit) { return cache.events().recent(room(), limit); }

    public void enterPreview() {
        if (room().isEmpty() && user().isEmpty()) {
            prefs.edit().putString("uid", LOCAL_ROOM).putString("room", LOCAL_ROOM).apply();
        }
    }

    public static boolean validInvite(String code) { return code != null && code.matches("[0-9]{6}"); }

    public Event draft(String kind, String body) {
        Event event = new Event();
        event.id = UUID.randomUUID().toString();
        event.room = room();
        event.sender = user();
        event.kind = kind;
        event.body = body;
        event.created = System.currentTimeMillis();
        event.pending = backend.enabled();
        return event;
    }

    public void save(Event event) { cache.events().put(event); }

    public File file(Event event) {
        File dir = new File(context.getFilesDir(), "media/" + event.room);
        dir.mkdirs();
        return new File(dir, event.id + ("photo".equals(event.kind) ? ".jpg" :
                "video".equals(event.kind) ? ".mp4" : ".m4a"));
    }

    public void clear() {
        File media = new File(context.getFilesDir(), "media");
        if (LOCAL_ROOM.equals(room())) {
            cache.events().deleteRoom(LOCAL_ROOM);
            removeMedia(new File(media, LOCAL_ROOM), Long.MAX_VALUE);
        } else {
            cache.clearAllTables();
            removeMedia(media, Long.MAX_VALUE);
        }
        String url = prefs.getString("url", ""), publicKey = prefs.getString("key", "");
        SharedPreferences.Editor reset = prefs.edit().clear();
        if (!url.isEmpty()) reset.putString("url", url).putString("key", publicKey);
        reset.apply();
    }

    private void removeMedia(File directory, long cutoff) {
        File[] entries = directory.listFiles();
        if (entries == null) return;
        for (File entry : entries) {
            if (entry.isDirectory()) removeMedia(entry, cutoff);
            else if (entry.lastModified() < cutoff && !queuedFile(entry)) entry.delete();
        }
    }

    private boolean queuedFile(File entry) {
        for (Event event : cache.events().pending(entry.getParentFile().getName())) {
            if (file(event).equals(entry)) return true;
        }
        return false;
    }

    public JSONObject sync() throws Exception {
        if (!backend.enabled() || room().isEmpty()) return null;
        JSONObject info = new JSONObject(backend.rpc("room_info", new JSONObject()));
        long cutoff = System.currentTimeMillis() - info.optInt("retention_days", 90) * 86400000L;
        cache.events().expire(room(), cutoff);
        removeMedia(new File(context.getFilesDir(), "media/" + room()), cutoff);

        Exception uploadFailure = null;
        for (Event event : cache.events().pending(room())) {
            try {
                if (event.hasMedia()) backend.upload(event, file(event));
                backend.json("POST", "/rest/v1/events?on_conflict=id",
                        Backend.fields("id", event.id, "room_id", event.room, "sender", event.sender,
                                "kind", event.kind, "body", event.body), "resolution=ignore-duplicates,return=minimal");
                event.pending = false;
                cache.events().put(event);
            } catch (Exception error) {
                uploadFailure = error;
                if (!(error instanceof java.io.IOException)) break;
            }
        }
        JSONArray rows = new JSONArray(backend.json("GET", "/rest/v1/events?select=id,room_id,sender,kind,body,created_at"
                + "&room_id=eq." + room() + "&order=created_at.desc,id.desc&limit=200", null, null));
        List<Event> received = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            Event event = new Event();
            event.id = row.getString("id");
            event.room = row.getString("room_id");
            event.sender = row.getString("sender");
            event.kind = row.getString("kind");
            event.body = row.getString("body");
            event.created = serverTime(row.getString("created_at"));
            if (!event.hasMedia() || event.created >= cutoff) received.add(event);
        }
        cache.events().put(received);
        if (uploadFailure != null) throw uploadFailure;
        return info;
    }

    public static long serverTime(String value) {
        if (value == null || value.length() < 19) return 0;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        format.setLenient(false);
        try {
            long millis = format.parse(value.substring(0, 19)).getTime();
            if (value.length() > 20 && value.charAt(19) == '.') {
                int end = 20;
                while (end < value.length() && end < 23 && value.charAt(end) >= '0' && value.charAt(end) <= '9') end++;
                String digits = value.substring(20, end) + "000";
                millis += Integer.parseInt(digits.substring(0, 3));
            }
            return millis;
        }
        catch (Exception error) { return 0; }
    }
}
