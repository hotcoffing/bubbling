package bubbling.client.ui;

import bubbling.client.ui.drawing.BubbleArt;
import bubbling.client.ui.model.RoomView;
import bubbling.client.ui.model.UiSession;
import bubbling.common.dto.bubble.BubbleDto;
import bubbling.common.dto.bubble.BubbleRemovedEvent;
import bubbling.common.dto.chat.ChatEndResponse;
import bubbling.common.dto.chat.ChatMessageDto;
import bubbling.common.dto.chat.ChatRequestDto;
import bubbling.common.dto.chat.ChatRoomDto;
import bubbling.common.dto.game.GameResultDto;
import bubbling.common.dto.game.MyGameHistoryResponse;
import bubbling.common.enums.BubbleCategory;
import bubbling.common.enums.BubbleMethod;
import bubbling.common.enums.BubbleStatus;
import bubbling.common.enums.ChatRequestRole;
import bubbling.common.enums.ChatRequestStatus;
import bubbling.common.enums.GameType;
import bubbling.common.protocol.MessageType;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class UiSessionTest {
    private static final class Time extends Clock {
        private Instant value = Instant.parse("2026-11-17T00:00:00Z");

        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return Clock.fixed(value, zone); }
        public Instant instant() { return value; }
        void advance(long seconds) { value = value.plusSeconds(seconds); }
    }

    private final Time clock = new Time();
    private final List<MessageType> sent = new ArrayList<>();
    private final UiSession session = new UiSession(clock, (type, payload) -> sent.add(type));

    @Test
    void rejectionPermanentlyBlocksRequestAndJoinAcrossTime() {
        var room = session.applyBubble(ServerRoomFixtures.bubble("first", "방", BubbleCategory.DAILY, "2099-01-01T00:00:00"));
        session.request(room);
        assertNull(session.outgoing(room));
        var rejection = new ChatRequestDto("request", room.id, ChatRequestStatus.REJECTED,
                "테스터", ChatRequestRole.REQUESTER, null);
        session.applyRequest(rejection);
        assertTrue(session.isRequestRejected(room));
        assertEquals(ChatRequestStatus.REJECTED, session.outgoing(room).status);
        assertFalse(session.canOpen(room));
        assertThrows(IllegalStateException.class, () -> session.request(room));

        clock.advance(120);
        session.applyRequest(rejection);
        assertTrue(session.isRequestRejected(room));
        assertFalse(session.canOpen(room));
        assertThrows(IllegalStateException.class, () -> session.request(room));
        assertEquals(List.of(MessageType.CHAT_REQUEST), sent);

        session.resetLiveState();
        var afterReset = session.applyBubble(ServerRoomFixtures.bubble("first", "방", BubbleCategory.DAILY, "2099-01-01T00:00:00"));
        assertFalse(session.isRequestRejected(afterReset));
    }

    @Test
    void assignsDistinctTintPerBubbleCategoryAndUpdatesOnCategoryChange() {
        assertTrue(BubbleArt.paletteCount() >= BubbleCategory.values().length);
        Set<Integer> tints = new HashSet<>();
        for (BubbleCategory category : BubbleCategory.values()) {
            var a = session.applyBubble(ServerRoomFixtures.bubble("a-" + category.name(), "방A", category, "2099-01-01T00:00:00"));
            var b = session.applyBubble(ServerRoomFixtures.bubble("b-" + category.name(), "방B", category, "2099-01-01T00:00:00"));
            assertEquals(RoomView.tintFor(category), a.view.tint());
            assertEquals(a.view.tint(), b.view.tint());
            assertTrue(a.view.tint() >= 0 && a.view.tint() < BubbleArt.paletteCount());
            tints.add(a.view.tint());
        }
        assertEquals(BubbleCategory.values().length, tints.size());

        var room = session.applyBubble(ServerRoomFixtures.bubble("changing", "변경", BubbleCategory.DAILY, "2099-01-01T00:00:00"));
        assertEquals(RoomView.tintFor(BubbleCategory.DAILY), room.view.tint());
        session.applyBubble(ServerRoomFixtures.bubble("changing", "변경", BubbleCategory.LOVE, "2099-01-01T00:00:00"));
        assertEquals(RoomView.tintFor(BubbleCategory.LOVE), room.view.tint());
    }

    @Test
    void speechExpiresWithoutDeletingHistory() {
        var bubble = ServerRoomFixtures.bubble("first", "방", BubbleCategory.DAILY, "2099-01-01T00:00:00");
        var room = session.applyChatRoom(ServerRoomFixtures.chat(bubble));
        for (int i = 0; i < 4; i++) {
            session.applyMessage(new ChatMessageDto("message-" + i, "chat-first", "me", "테스터",
                    "message " + i, "2026-11-17T00:00:00"));
        }
        assertEquals(3, session.speech(room, "me").size());
        assertEquals("message 1", session.speech(room, "me").getFirst().text());
        clock.advance(7);
        assertTrue(session.speech(room, "me").isEmpty());
        session.markEnded(new ChatEndResponse("chat-first", "first"));
        assertFalse(room.joined);
        assertTrue(room.ended);
        assertEquals(4, room.messages.size());
    }

    @Test
    void messageSendKeepsServerExpirationUntilBubbleUpdateArrives() {
        var bubble = ServerRoomFixtures.bubble("first", "방", BubbleCategory.DAILY, "2026-11-17T00:20:00");
        var room = session.applyChatRoom(ServerRoomFixtures.chat(bubble));
        clock.advance(60);
        session.send(room, "new message");
        assertEquals(List.of(MessageType.CHAT_MESSAGE), sent);
        assertTrue(room.messages.isEmpty());
        assertEquals(Instant.parse("2026-11-17T00:20:00Z"), room.expiresAt);

        session.applyBubble(ServerRoomFixtures.bubble("first", "방", BubbleCategory.DAILY, "2026-11-17T00:21:00"));
        assertEquals(Instant.parse("2026-11-17T00:21:00Z"), room.expiresAt);
        clock.advance(20 * 60L);
        assertTrue(session.hidden(room));
        assertTrue(room.joined);
        assertFalse(room.ended);
    }

    @Test
    void tracksMyBubblesParticipatedRoomsAndGameStatisticsSeparatelyFromHomeRooms() {
        var alive = ServerRoomFixtures.bubble("owned-1", "내 버블", BubbleCategory.DAILY, "2099-01-01T00:00:00");
        var expired = new BubbleDto("owned-2", "만료 버블", BubbleCategory.CAREER, BubbleMethod.TOGETHER,
                4, 1, true, BubbleStatus.EXPIRED, 2, "2026-11-16T00:00:00", "2026-11-16T01:00:00");
        session.applyMyBubbles(new BubbleDto[] {alive, expired});

        assertEquals(2, session.myBubbles().size());
        assertTrue(session.rooms().isEmpty());

        session.markBubbleRemoved(new BubbleRemovedEvent("owned-1", BubbleStatus.EXPIRED));
        assertEquals(BubbleStatus.EXPIRED, session.myBubbles().getFirst().status());
        session.markBubbleRemoved(new BubbleRemovedEvent("owned-2", BubbleStatus.DELETED));
        assertEquals(1, session.myBubbles().size());

        ChatRoomDto ownedChat = ServerRoomFixtures.chat(alive);
        BubbleDto peerBubble = ServerRoomFixtures.bubble("peer-1", "남의 방", BubbleCategory.LOVE, "2099-01-01T00:00:00");
        ChatRoomDto peerChat = new ChatRoomDto("chat-peer-1", peerBubble, ownedChat.status(),
                "me-peer", false, ownedChat.participants(), peerBubble.createdAt(), null, null);
        session.applyChatRooms(new ChatRoomDto[] {ownedChat, peerChat});

        assertEquals(1, session.participatedOtherRooms().size());
        assertEquals("peer-1", session.participatedOtherRooms().getFirst().bubbleId);

        var stats = new MyGameHistoryResponse(GameType.DINOSAUR_RUN, 350, 500, 250.0,
                List.of(new GameResultDto("r-1", GameType.DINOSAUR_RUN, 350, "2026-11-17T01:00:00")));
        session.applyMyGameStatistics(stats);
        assertEquals(350, session.bestScore(GameType.DINOSAUR_RUN));
        assertEquals(stats, session.myGameStatistics(GameType.DINOSAUR_RUN));

        session.resetLiveState();
        assertTrue(session.myBubbles().isEmpty());
        assertTrue(session.participatedOtherRooms().isEmpty());
        assertNull(session.myGameStatistics(GameType.DINOSAUR_RUN));
        assertEquals(0, session.bestScore(GameType.DINOSAUR_RUN));
    }
}
