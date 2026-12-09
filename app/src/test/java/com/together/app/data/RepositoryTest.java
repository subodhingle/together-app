package com.together.app.data;

import org.junit.Test;
import static org.junit.Assert.*;

public class RepositoryTest {
    @Test public void invitationMustContainSixAsciiDigits() {
        assertTrue(Repository.validInvite("000012"));
        assertFalse(Repository.validInvite("12345"));
        assertFalse(Repository.validInvite("１２３４５６"));
        assertFalse(Repository.validInvite("1234567"));
        assertFalse(Repository.validInvite(null));
    }

    @Test public void parsesSupabaseUtcTimestamp() {
        assertEquals(1704067200123L, Repository.serverTime("2024-01-01T00:00:00.123456+00:00"));
        assertEquals(0, Repository.serverTime("2024-02-31T00:00:00+00:00"));
        assertEquals(0, Repository.serverTime(null));
    }

    @Test public void mediaUsesRoomSenderAndEventPath() {
        Event event = new Event();
        event.room = "room";
        event.sender = "sender";
        event.id = "event";
        event.kind = "voice";
        assertTrue(event.hasMedia());
        assertEquals("room/sender/event", event.mediaPath());
        event.kind = "status";
        assertFalse(event.hasMedia());
    }
}
