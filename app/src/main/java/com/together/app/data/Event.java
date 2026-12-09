package com.together.app.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(indices = @Index(value = {"room", "created"}))
public class Event {
    @PrimaryKey @NonNull public String id = "";
    public String room;
    public String sender;
    public String kind;
    public String body;
    public long created;
    public boolean pending;

    public boolean hasMedia() {
        return "photo".equals(kind) || "video".equals(kind) || "voice".equals(kind);
    }

    public String mediaPath() {
        return room + "/" + sender + "/" + id;
    }
}