package com.together.app.data;

import androidx.room.Dao;
import androidx.room.Database;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.RoomDatabase;
import java.util.List;

@Database(entities = Event.class, version = 1, exportSchema = false)
public abstract class Cache extends RoomDatabase {
    public abstract Events events();

    @Dao
    public interface Events {
        @Insert(onConflict = OnConflictStrategy.REPLACE) void put(Event event);
        @Insert(onConflict = OnConflictStrategy.REPLACE) void put(List<Event> rows);
        @Query("SELECT * FROM Event WHERE room = :room ORDER BY created DESC, id DESC LIMIT :limit")
        List<Event> recent(String room, int limit);
        @Query("SELECT * FROM Event WHERE room = :room AND pending = 1 ORDER BY created, id")
        List<Event> pending(String room);
        @Query("DELETE FROM Event WHERE room = :room") void deleteRoom(String room);
        @Query("DELETE FROM Event WHERE room = :room AND pending = 0 AND kind IN ('photo','voice','video') AND created < :cutoff")
        void expire(String room, long cutoff);
    }
}
