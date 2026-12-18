package bubbling.client;

import bubbling.client.audio.BgmPlayer;
import bubbling.client.audio.BgmTitleResolver;
import bubbling.client.network.ClientMessageDispatcher;
import bubbling.client.ui.ApplicationView;
import bubbling.client.ui.dialog.NotificationCards;
import bubbling.client.ui.drawing.MessageBubble;
import bubbling.client.ui.drawing.RoomScene;
import bubbling.client.ui.drawing.TypingBubble;
import bubbling.client.ui.game.CatchFavoriteGamePanel;
import bubbling.client.ui.game.DinoRunGamePanel;
import bubbling.client.ui.game.DinoSprites;
import bubbling.client.ui.game.GameFrame;
import bubbling.client.ui.game.GameGuidePanel;
import bubbling.client.ui.game.GameLobbyPanel;
import bubbling.client.ui.game.GameRankingPanel;
import bubbling.client.ui.game.GameView;
import bubbling.client.ui.model.UiData;
import bubbling.client.ui.model.UiPages;
import bubbling.client.ui.screen.BgmOverlayPanel;
import bubbling.client.ui.screen.ChatScreen;
import bubbling.client.ui.screen.ProfileScreen;
import bubbling.client.ui.style.Styles;
import bubbling.common.codec.JsonCodec;
import bubbling.common.dto.auth.LoginResponse;
import bubbling.common.dto.bubble.BubbleDetailRequest;
import bubbling.common.dto.bubble.BubbleDto;
import bubbling.common.dto.bubble.BubbleRemovedEvent;
import bubbling.common.dto.bubble.BubbleUpdateRequest;
import bubbling.common.dto.chat.ChatEndResponse;
import bubbling.common.dto.chat.ChatMemberEvent;
import bubbling.common.dto.chat.ChatMessageDto;
import bubbling.common.dto.chat.ChatMusicDto;
import bubbling.common.dto.chat.ChatParticipantDto;
import bubbling.common.dto.chat.ChatPositionDto;
import bubbling.common.dto.chat.ChatRoomDto;
import bubbling.common.dto.chat.ChatRequestDto;
import bubbling.common.dto.chat.ChatTypingDto;
import bubbling.common.dto.game.GameRankingData;
import bubbling.common.dto.game.GameRankingRequest;
import bubbling.common.dto.game.GameRankingResponse;
import bubbling.common.dto.game.GameResultDto;
import bubbling.common.dto.game.GameResultRequest;
import bubbling.common.dto.game.MyGameHistoryRequest;
import bubbling.common.dto.game.MyGameHistoryResponse;
import bubbling.common.dto.system.ExceptionResponse;
import bubbling.common.dto.system.InitialStateDto;
import bubbling.common.dto.user.UserDto;
import bubbling.common.dto.user.UserUpdateRequest;
import bubbling.common.enums.BubbleCategory;
import bubbling.common.enums.BubbleMethod;
import bubbling.common.enums.BubbleStatus;
import bubbling.common.enums.ChatRoomStatus;
import bubbling.common.enums.ChatRequestRole;
import bubbling.common.enums.ChatRequestStatus;
import bubbling.common.enums.GameRankingType;
import bubbling.common.enums.GameType;
import bubbling.common.enums.ProfileCharacter;
import bubbling.common.protocol.MessageEnvelope;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JRootPane;
import javax.swing.JSlider;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static bubbling.common.protocol.MessageType.*;
import static org.junit.jupiter.api.Assertions.*;

class LiveProtocolTest {
    @Test
    void appliesRoomOwnershipAndCorrelatesPayloadlessLeaveAcknowledgment() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user", "tester123", "테스터", ProfileCharacter.EXAMPLE, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));

            var owned = bubble("owned");
            var shared = bubble("shared");
            dispatcher.dispatch(new MessageEnvelope(INITIAL_STATE, "initial",
                    codec.toPayload(new InitialStateDto(List.of(owned, shared), 2))));
            dispatcher.dispatch(new MessageEnvelope(MY_CHAT_ROOM_LIST, "list",
                    codec.toPayload(List.of(chat(owned, true), chat(shared, false)))));

        });
        SwingUtilities.invokeAndWait(() -> {
            var ownRoom = data.session().room("owned");
            assertTrue(ownRoom.view.owner());
            data.session().update(ownRoom, ownRoom.view, 20);
            var update = sent.getLast();
            assertEquals(BUBBLE_UPDATE, update.type());
            assertEquals(20, codec.fromPayload(update.payload(), BubbleUpdateRequest.class).expireMinute());
            var room = data.session().room("shared");
            application.get().enterRoom(room.view);
            assertEquals("chat", application.get().currentPage());
            data.session().leave(room);
            var leave = sent.getLast();
            assertEquals(CHAT_LEAVE, leave.type());
            dispatcher.dispatch(new MessageEnvelope(CHAT_LEFT, "unrelated", null));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("chat", application.get().currentPage());
            dispatcher.dispatch(new MessageEnvelope(CHAT_LEFT, sent.getLast().requestId(), null));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("home", application.get().currentPage());
            assertFalse(data.session().room("shared").joined);
            assertFalse(data.session().room("shared").listed);
            assertFalse(data.session().room("shared").visited);
            assertTrue(data.session().room("owned").joined);
            assertEquals(MY_CHAT_ROOM_LIST_REQUEST, sent.getLast().type());
            var updated = bubble("owned", "2099-01-01T00:30:00");
            dispatcher.dispatch(new MessageEnvelope(BUBBLE_UPDATED, null, codec.toPayload(updated)));
        });
        SwingUtilities.invokeAndWait(() -> {
            var expected = LocalDateTime.parse("2099-01-01T00:30:00").atZone(ZoneId.systemDefault()).toInstant();
            assertEquals(expected, data.session().room("owned").expiresAt);
            assertTrue(data.session().room("owned").view.owner());
            live.close();
        });
    }

    @Test
    void mergesSnapshotsAndDeduplicatesHistoryUsingNewIds() {
        var state = new UiData((type, payload) -> {}).session();
        var bubble = bubble("owned");
        state.applyChatRooms(new ChatRoomDto[] {chat(bubble, true)});
        state.applyInitialState(new InitialStateDto(List.of(bubble), 1));
        var room = state.room("owned");
        assertTrue(room.view.owner());
        assertTrue(room.view.privateRoom());
        assertTrue(room.joined);
        var message = new ChatMessageDto("message", "chat-owned", "me", "테스터", "안녕하세요", "2026-11-23T00:00:00");
        state.applyMessage(message);
        state.applyHistory("chat-owned", new ChatMessageDto[] {message});
        assertEquals(1, room.messages.size());
        assertTrue(room.messages.getFirst().mine());
    }

    @Test
    void reflectsServerCancellationOnlyForPendingRequestsOnExpiry() {
        var state = new UiData((type, payload) -> {}).session();
        state.applyRequest(new ChatRequestDto("pending", "bubble", ChatRequestStatus.PENDING, "대기 중",
                ChatRequestRole.OWNER, null));
        state.applyRequest(new ChatRequestDto("accepted", "bubble", ChatRequestStatus.ACCEPTED, "승인됨",
                ChatRequestRole.OWNER, null));
        state.markBubbleRemoved(new BubbleRemovedEvent("bubble", BubbleStatus.EXPIRED));
        assertEquals(ChatRequestStatus.CANCELLED, state.requests().getFirst().status);
        assertEquals(ChatRequestStatus.ACCEPTED, state.requests().getLast().status);
    }

    @Test
    void marksBubbleDeletedAndClearsConversationListing() {
        var state = new UiData((type, payload) -> {}).session();
        var bubble = bubble("owned");
        var room = state.applyChatRoom(chat(bubble, true));
        state.visit(room);
        assertTrue(room.listed);
        assertTrue(room.visited);
        assertFalse(room.deleted);

        state.markBubbleRemoved(new BubbleRemovedEvent("owned", BubbleStatus.EXPIRED));
        assertTrue(room.removed);
        assertFalse(room.deleted);

        state.markBubbleRemoved(new BubbleRemovedEvent("owned", BubbleStatus.DELETED));
        assertTrue(room.deleted);
        assertFalse(room.listed);
        assertFalse(room.visited);
        assertFalse(room.joined);
    }

    @Test
    void appliesRequestListAndCancelsPendingRequestsOnChatEnd() {
        var state = new UiData((type, payload) -> {}).session();
        var owned = bubble("owned");
        var ended = bubble("ended");
        state.applyChatRoom(chat(owned, true));
        var endedRoom = state.applyChatRoom(chat(ended, true));
        state.markEnded(new ChatEndResponse(endedRoom.conversation.chatRoomId(), "ended"));

        state.applyRequest(new ChatRequestDto("accepted", "owned", ChatRequestStatus.ACCEPTED, "기존승인",
                ChatRequestRole.OWNER, null));

        int added = state.applyRequestList(new ChatRequestDto[] {
                new ChatRequestDto("accepted", "owned", ChatRequestStatus.PENDING, "기존승인",
                        ChatRequestRole.OWNER, null),
                new ChatRequestDto("pending-1", "owned", ChatRequestStatus.PENDING, "대기1",
                        ChatRequestRole.OWNER, null),
                new ChatRequestDto("pending-2", "owned", ChatRequestStatus.PENDING, "대기2",
                        ChatRequestRole.OWNER, null),
                new ChatRequestDto("ended-req", "ended", ChatRequestStatus.PENDING, "종료방요청",
                        ChatRequestRole.OWNER, null)
        });

        assertEquals(2, added);
        assertEquals(3, state.requests().size());
        assertEquals(ChatRequestStatus.ACCEPTED, state.requests().get(0).status);
        assertEquals(ChatRequestStatus.PENDING, state.requests().get(1).status);
        assertEquals(ChatRequestStatus.PENDING, state.requests().get(2).status);

        state.markEnded(new ChatEndResponse("chat-owned", "owned"));
        assertEquals(ChatRequestStatus.ACCEPTED, state.requests().get(0).status);
        assertEquals(ChatRequestStatus.CANCELLED, state.requests().get(1).status);
        assertEquals(ChatRequestStatus.CANCELLED, state.requests().get(2).status);
    }

    @Test
    void logsOutAndAllowsReloginOnSameConnection() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.EXAMPLE, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("home", application.get().currentPage());
            assertTrue(sent.stream().anyMatch(msg -> msg.type() == CHAT_REQUEST_LIST_REQUEST));
            dispatcher.dispatch(new MessageEnvelope(CHAT_REQUEST_LIST, null, codec.toPayload(List.of(
                    new ChatRequestDto("req-1", "owned", ChatRequestStatus.PENDING, "요청자",
                            ChatRequestRole.OWNER, null)))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(1, data.session().requests().size());
            live.logout();
            var logoutMsg = sent.getLast();
            assertEquals(LOGOUT, logoutMsg.type());
            dispatcher.dispatch(new MessageEnvelope(LOGOUT_RESULT, logoutMsg.requestId(), null));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("login", application.get().currentPage());
            assertTrue(data.session().rooms().isEmpty());
            assertTrue(data.session().requests().isEmpty());

            live.authenticate(false, "other123", "password", "");
            String secondLoginId = sent.getLast().requestId();
            var secondUser = new UserDto("user-2", "other123", "다른사용자", ProfileCharacter.EXAMPLE,
                    "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, secondLoginId,
                    codec.toPayload(new LoginResponse(secondUser))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("home", application.get().currentPage());
            live.close();
        });
    }

    @Test
    void keepsReactionCountWhenReactionCooldownErrorArrives() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.EXAMPLE, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
            dispatcher.dispatch(new MessageEnvelope(INITIAL_STATE, "init",
                    codec.toPayload(new InitialStateDto(List.of(bubble("shared")), 1))));
        });
        SwingUtilities.invokeAndWait(() -> {
            var room = data.session().room("shared");
            data.session().react(room);
            var reactMsg = sent.getLast();
            assertEquals(BUBBLE_REACT, reactMsg.type());
            dispatcher.dispatch(new MessageEnvelope(ERROR, reactMsg.requestId(),
                    codec.toPayload(new ExceptionResponse("BUBBLE_008", "공감은 1분에 한 번씩 할 수 있습니다."))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(0, data.session().room("shared").reactionCount);
            live.close();
        });
    }

    @Test
    void syncsCharacterPositionRequestAndEventInChatRoom() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.EXAMPLE, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
            var owned = bubble("owned");
            var chatRoom = new ChatRoomDto("chat-owned", owned, ChatRoomStatus.ACTIVE, "me", true,
                    List.of(
                            new ChatParticipantDto("me", "테스터", ProfileCharacter.EXAMPLE),
                            new ChatParticipantDto("peer", "상대방", ProfileCharacter.EXAMPLE)),
                    owned.createdAt(), null, null);
            dispatcher.dispatch(new MessageEnvelope(MY_CHAT_ROOM_LIST, "list", codec.toPayload(List.of(chatRoom))));
        });
        SwingUtilities.invokeAndWait(() -> {
            var room = data.session().room("owned");
            application.get().enterRoom(room.view);
            assertEquals("chat", application.get().currentPage());
            RoomScene scene = findComponent(application.get(), RoomScene.class);
            assertNotNull(scene);
            scene.setSize(1000, 600);

            data.session().moveCharacter(room, 650, 400);
            var moveMsg = sent.getLast();
            assertEquals(CHAT_POSITION_REQUEST, moveMsg.type());
            assertEquals(new ChatPositionDto("chat-owned", "me", 650, 400),
                    codec.fromPayload(moveMsg.payload(), ChatPositionDto.class));

            dispatcher.dispatch(new MessageEnvelope(CHAT_POSITION_CHANGED, moveMsg.requestId(), null));
            dispatcher.dispatch(new MessageEnvelope(CHAT_POSITION_EVENT, null,
                    codec.toPayload(new ChatPositionDto("chat-owned", "peer", 320, 720))));
        });
        SwingUtilities.invokeAndWait(() -> {
            RoomScene scene = findComponent(application.get(), RoomScene.class);
            assertNotNull(scene);
            assertEquals(1, scene.paintOrder().getLast());
            assertEquals(320, scene.participantHead(1).x);
            assertEquals(370, scene.participantHead(1).y);
            live.close();
        });
    }

    @Test
    void notifiesAndIncrementsChatBadgeWhenMemberJoinsOpenRoom() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();
        var root = new AtomicReference<JRootPane>();

        SwingUtilities.invokeAndWait(() -> {
            var pane = new JRootPane();
            var view = new ApplicationView(data, live);
            pane.setSize(1200, 800);
            pane.setContentPane(view);
            root.set(pane);
            application.set(view);
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.EXAMPLE, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));

            var openBubble = new BubbleDto("open", "공개 고민", BubbleCategory.DAILY, BubbleMethod.TOGETHER,
                    4, 1, true, BubbleStatus.ALIVE, 0, "2026-11-23T00:00:00", "2099-01-01T00:00:00");
            var privateBubble = bubble("private");
            dispatcher.dispatch(new MessageEnvelope(MY_CHAT_ROOM_LIST, "list",
                    codec.toPayload(List.of(chat(openBubble, true), chat(privateBubble, true)))));
        });
        SwingUtilities.invokeAndWait(() -> {
            dispatcher.dispatch(new MessageEnvelope(CHAT_MEMBER_JOINED, null, codec.toPayload(
                    new ChatMemberEvent("chat-open",
                            new ChatParticipantDto("member-2", "말랑한 토끼", ProfileCharacter.BUNNY)))));
        });
        SwingUtilities.invokeAndWait(() -> {
            JButton chatButton = findButton(application.get(), "채팅");
            assertNotNull(chatButton);
            assertEquals("채팅, 확인하지 않은 알림 1건", chatButton.getAccessibleContext().getAccessibleName());
            assertNotNull(findByAccessibleName(root.get().getLayeredPane(), "새 참여자가 들어왔어요"));

            dispatcher.dispatch(new MessageEnvelope(CHAT_MEMBER_JOINED, null, codec.toPayload(
                    new ChatMemberEvent("chat-open",
                            new ChatParticipantDto("member-2", "말랑한 토끼", ProfileCharacter.BUNNY)))));
            dispatcher.dispatch(new MessageEnvelope(CHAT_MEMBER_JOINED, null, codec.toPayload(
                    new ChatMemberEvent("chat-open",
                            new ChatParticipantDto("member-3", "포근한 여우", ProfileCharacter.FOX)))));
            dispatcher.dispatch(new MessageEnvelope(CHAT_MEMBER_JOINED, null, codec.toPayload(
                    new ChatMemberEvent("chat-private",
                            new ChatParticipantDto("member-4", "졸린 펭귄", ProfileCharacter.PENGUIN)))));
        });
        SwingUtilities.invokeAndWait(() -> {
            JButton chatButton = findButton(application.get(), "채팅");
            assertNotNull(chatButton);
            assertEquals("채팅, 확인하지 않은 알림 2건", chatButton.getAccessibleContext().getAccessibleName());

            application.get().showPage("conversations");
            assertEquals("채팅", chatButton.getAccessibleContext().getAccessibleName());
            NotificationCards.clear(application.get());
            live.close();
        });
    }

    @Test
    void maintainsConnectionOnMatchingPongAndDisconnectsOnPongTimeout() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var closedCount = new AtomicInteger();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add, closedCount::incrementAndGet);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            assertTrue(live.isPingScheduled());
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.EXAMPLE, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("home", application.get().currentPage());
            live.sendPing();
            var ping = sent.getLast();
            assertEquals(PING, ping.type());
            assertNotNull(ping.requestId());
            assertTrue(live.isAwaitingPong());

            dispatcher.dispatch(new MessageEnvelope(PONG, "unrelated", null));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(live.isAwaitingPong());
            String pingId = sent.getLast().requestId();
            dispatcher.dispatch(new MessageEnvelope(PONG, pingId, null));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertFalse(live.isAwaitingPong());
            assertEquals(0, closedCount.get());
            assertEquals("home", application.get().currentPage());

            live.sendPing();
            assertTrue(live.isAwaitingPong());
            live.onPongTimeout();
            assertEquals(1, closedCount.get());
            assertFalse(live.isPingScheduled());
            assertFalse(live.isAwaitingPong());
            assertEquals("login", application.get().currentPage());

            live.disconnected("서버 연결이 끊겼습니다. 앱을 다시 실행해 주세요.");
            assertEquals(1, closedCount.get());
            live.close();
        });
    }

    @Test
    void requestsAndAppliesBubbleDetail() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.EXAMPLE, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
            dispatcher.dispatch(new MessageEnvelope(INITIAL_STATE, "init",
                    codec.toPayload(new InitialStateDto(List.of(bubble("shared")), 1))));
        });
        SwingUtilities.invokeAndWait(() -> {
            var room = data.session().room("shared");
            data.session().requestDetail(room);
            var detailReq = sent.getLast();
            assertEquals(BUBBLE_DETAIL_REQUEST, detailReq.type());
            assertEquals(new BubbleDetailRequest("shared"),
                    codec.fromPayload(detailReq.payload(), BubbleDetailRequest.class));

            var detailed = new BubbleDto("shared", "최신 고민 제목", BubbleCategory.CAREER, BubbleMethod.SOLUTION,
                    4, 3, true, BubbleStatus.ALIVE, 7, "2026-11-23T00:00:00", "2099-01-02T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(BUBBLE_DETAIL, detailReq.requestId(), codec.toPayload(detailed)));
        });
        SwingUtilities.invokeAndWait(() -> {
            var room = data.session().room("shared");
            assertEquals("최신 고민 제목", room.view.title());
            assertEquals(3, room.people);
            assertEquals(7, room.reactionCount);
            assertEquals(LocalDateTime.parse("2099-01-02T00:00:00").atZone(ZoneId.systemDefault()).toInstant(),
                    room.expiresAt);
            live.close();
        });
    }

    @Test
    void syncsTypingStatusAndRendersTypingBubbleBelowSpeechMessages() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.EXAMPLE, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
            var owned = bubble("owned");
            var chatRoom = new ChatRoomDto("chat-owned", owned, ChatRoomStatus.ACTIVE, "me", true,
                    List.of(
                            new ChatParticipantDto("me", "테스터", ProfileCharacter.EXAMPLE),
                            new ChatParticipantDto("peer", "상대방", ProfileCharacter.EXAMPLE)),
                    owned.createdAt(), null, null);
            dispatcher.dispatch(new MessageEnvelope(MY_CHAT_ROOM_LIST, "list", codec.toPayload(List.of(chatRoom))));
        });
        SwingUtilities.invokeAndWait(() -> {
            var room = data.session().room("owned");
            application.get().enterRoom(room.view);
            assertEquals("chat", application.get().currentPage());

            ChatScreen chatScreen = findComponent(application.get(), ChatScreen.class);
            assertNotNull(chatScreen);
            JTextField input = findComponent(chatScreen, JTextField.class);
            assertNotNull(input);
            long beforeTyping = sent.stream().filter(msg -> msg.type() == CHAT_TYPING).count();
            input.setText("안");
            input.setText("안녕");
            input.setText("안녕하세요");
            var typingSent = sent.stream().filter(msg -> msg.type() == CHAT_TYPING).toList();
            assertEquals(beforeTyping + 1, typingSent.size());
            assertEquals(new ChatTypingDto("chat-owned", "me", true),
                    codec.fromPayload(typingSent.getLast().payload(), ChatTypingDto.class));
            input.setText("");
            var afterClear = sent.stream().filter(msg -> msg.type() == CHAT_TYPING).toList();
            assertEquals(beforeTyping + 2, afterClear.size());
            assertEquals(new ChatTypingDto("chat-owned", "me", false),
                    codec.fromPayload(afterClear.getLast().payload(), ChatTypingDto.class));

            String now = LocalDateTime.now().toString();
            for (int i = 1; i <= 3; i++) {
                dispatcher.dispatch(new MessageEnvelope(CHAT_MESSAGE, null, codec.toPayload(
                        new ChatMessageDto("m-" + i, "chat-owned", "peer", "상대방", "메시지 " + i, now))));
            }
            dispatcher.dispatch(new MessageEnvelope(CHAT_TYPING_EVENT, null,
                    codec.toPayload(new ChatTypingDto("chat-owned", "peer", true))));
        });
        SwingUtilities.invokeAndWait(() -> {
            TypingBubble indicator = findComponent(application.get(), TypingBubble.class);
            assertNotNull(indicator);
            Container stack = indicator.getParent();
            assertNotNull(stack);
            long messageBubbles = java.util.Arrays.stream(stack.getComponents())
                    .filter(MessageBubble.class::isInstance).count();
            assertEquals(3, messageBubbles);
            assertSame(indicator, stack.getComponent(stack.getComponentCount() - 1));

            String now = LocalDateTime.now().toString();
            dispatcher.dispatch(new MessageEnvelope(CHAT_MESSAGE, null, codec.toPayload(
                    new ChatMessageDto("m-4", "chat-owned", "peer", "상대방", "완료 메시지", now))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertNull(findComponent(application.get(), TypingBubble.class));
            dispatcher.dispatch(new MessageEnvelope(CHAT_TYPING_EVENT, null,
                    codec.toPayload(new ChatTypingDto("chat-owned", "peer", true))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertNotNull(findComponent(application.get(), TypingBubble.class));
            dispatcher.dispatch(new MessageEnvelope(CHAT_TYPING_EVENT, null,
                    codec.toPayload(new ChatTypingDto("chat-owned", "peer", false))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertNull(findComponent(application.get(), TypingBubble.class));
            live.close();
        });
    }

    @Test
    void supportsMiniGameEntryGuideCharacterSwitchAndResultSaving() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();
        var gameRoot = new AtomicReference<JRootPane>();
        var gameViewRef = new AtomicReference<GameView>();
        var reloggedViewRef = new AtomicReference<GameView>();
        var closed = new AtomicBoolean(false);
        var rankingPanelRef = new AtomicReference<GameRankingPanel>();
        var lobbyRef = new AtomicReference<GameLobbyPanel>();
        var dinoRankingResp = new AtomicReference<GameRankingResponse>();
        var catchRankingResp = new AtomicReference<GameRankingResponse>();
        var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.FOX, "2026-11-23T00:00:00");
        var peer = new UserDto("user-2", "peer1234", "상대방", ProfileCharacter.CAT, "2026-11-23T00:00:00");

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(DinoSprites.isLoaded());
            assertNotNull(findButton(application.get(), "게임"));

            var root = new JRootPane();
            var gameView = new GameView(data.session(), () -> closed.set(true));
            root.setSize(880, 640);
            root.setContentPane(gameView);
            root.doLayout();
            gameRoot.set(root);
            gameViewRef.set(gameView);

            GameLobbyPanel lobby = findComponent(gameView, GameLobbyPanel.class);
            assertNotNull(lobby);
            lobbyRef.set(lobby);
            assertTrue(lobby.isVisible());
            assertEquals("여우", lobby.selectedCharacter().label());

            JButton dinoGuideButton = (JButton) findByAccessibleName(lobby, "공룡 달리기 게임 방법");
            JButton catchGuideButton = (JButton) findByAccessibleName(lobby, "좋아하는 아이템 잡기 게임 방법");
            JButton rankingButton = findButton(lobby, "랭킹 확인");
            JButton startButton = findButton(lobby, "선택한 게임 시작");
            JButton lobbyExitButton = findButton(lobby, "닫기");
            assertNotNull(dinoGuideButton);
            assertNotNull(catchGuideButton);
            assertNotNull(rankingButton);
            assertNotNull(startButton);
            assertNotNull(lobbyExitButton);
            assertNull(findButton(lobby, "게임 종료"));
            assertNull(findButton(lobby, "게임 시작"));

            rankingButton.doClick();
            GameRankingPanel ranking = findComponent(gameView, GameRankingPanel.class);
            assertNotNull(ranking);
            rankingPanelRef.set(ranking);
            assertTrue(ranking.isVisible());
            assertNotNull(findButton(ranking, "닫기"));
            JButton rankingRefreshButton = findButton(ranking, "새로고침");
            assertNotNull(rankingRefreshButton);
            assertNotNull(findButton(ranking, "뒤로 가기"));
            assertNull(findButton(ranking, "게임 선택으로"));
            var req1 = sent.getLast();
            assertEquals(GAME_RANKING_REQUEST, req1.type());
            assertEquals(new GameRankingRequest(GameRankingType.MAX, GameType.DINOSAUR_RUN, 1000),
                    codec.fromPayload(req1.payload(), GameRankingRequest.class));

            rankingRefreshButton.getModel().setRollover(true);
            rankingRefreshButton.doClick();
            assertEquals(Boolean.TRUE, rankingRefreshButton.getClientProperty("refreshFlashing"));
            assertTrue(rankingRefreshButton.getModel().isRollover());
            assertEquals(GAME_RANKING_REQUEST, sent.getLast().type());

            findButton(ranking, "좋아하는 아이템 잡기").doClick();
            assertEquals(new GameRankingRequest(GameRankingType.MAX, GameType.CATCH_FAVORITE, 1000),
                    codec.fromPayload(sent.getLast().payload(), GameRankingRequest.class));
            findButton(ranking, "누적 점수").doClick();
            var sumReq = sent.getLast();
            assertEquals(new GameRankingRequest(GameRankingType.SUM, GameType.CATCH_FAVORITE, 1000),
                    codec.fromPayload(sumReq.payload(), GameRankingRequest.class));
            var sumResp = new GameRankingResponse(
                    GameRankingType.SUM,
                    List.of(new GameRankingData(1, user, GameType.CATCH_FAVORITE, 500, null)),
                    "2026-11-28T12:05:00");
            dispatcher.dispatch(new MessageEnvelope(GAME_RANKING, sumReq.requestId(), codec.toPayload(sumResp)));
            ranking.applyRanking(GameType.CATCH_FAVORITE, sumResp);
            assertTrue(containsLabel(ranking, "1위 · 500점"));
            assertFalse(containsLabelText(ranking, "null"));
            findButton(ranking, "평균 점수").doClick();
            assertEquals(new GameRankingRequest(GameRankingType.AVERAGE, GameType.CATCH_FAVORITE, 1000),
                    codec.fromPayload(sent.getLast().payload(), GameRankingRequest.class));

            findButton(ranking, "공룡 달리기").doClick();
            findButton(ranking, "최고 점수").doClick();
            var dinoRankReq = sent.getLast();
            assertEquals(new GameRankingRequest(GameRankingType.MAX, GameType.DINOSAUR_RUN, 1000),
                    codec.fromPayload(dinoRankReq.payload(), GameRankingRequest.class));

            var resp = new GameRankingResponse(
                    GameRankingType.MAX,
                    List.of(
                            new GameRankingData(1, user, GameType.DINOSAUR_RUN, 420, "2026-11-28T12:00:00"),
                            new GameRankingData(2, peer, GameType.DINOSAUR_RUN, 190, "2026-11-28T11:30:00")),
                    "2026-11-28T12:05:00");
            dinoRankingResp.set(resp);
            dispatcher.dispatch(new MessageEnvelope(GAME_RANKING, dinoRankReq.requestId(), codec.toPayload(resp)));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(420, data.session().bestScore(GameType.DINOSAUR_RUN));
            GameRankingPanel ranking = rankingPanelRef.get();
            GameLobbyPanel lobby = lobbyRef.get();
            GameView gameView = gameViewRef.get();
            gameView.onRankingLoaded(GameType.DINOSAUR_RUN, dinoRankingResp.get());

            assertTrue(containsLabel(ranking, "1위 · 420점"));
            assertTrue(containsLabel(ranking, "테스터 (나)"));
            assertTrue(containsLabel(ranking, "상대방"));
            assertNotNull(findButton(ranking, "닫기"));

            findButton(ranking, "뒤로 가기").doClick();
            assertTrue(lobby.isVisible());
            assertTrue(containsLabel(lobby, "내 최고 점수: 420점"));

            ((JButton) findByAccessibleName(lobby, "공룡 달리기 게임 방법")).doClick();
            GameGuidePanel guide = findComponent(gameView, GameGuidePanel.class);
            assertNotNull(guide);
            assertTrue(guide.isVisible());
            assertFalse(lobby.isVisible());
            assertNotNull(findButton(guide, "닫기"));
            assertNull(findButton(guide, "게임 선택으로"));

            findButton(guide, "뒤로 가기").doClick();
            assertTrue(lobby.isVisible());

            JButton startButton = findButton(lobby, "선택한 게임 시작");
            assertEquals(GameType.DINOSAUR_RUN, lobby.selectedGame());
            startButton.doClick();
            DinoRunGamePanel dinoPanel = findComponent(gameView, DinoRunGamePanel.class);
            assertNotNull(dinoPanel);
            assertTrue(dinoPanel.isVisible());
            assertTrue(dinoPanel.isRunning());
            JButton dinoBackButton = findButton(dinoPanel, "뒤로 가기");
            JButton dinoExitButton = findButton(dinoPanel, "닫기");
            JButton dinoRankingButton = findButton(dinoPanel, "랭킹 확인");
            JButton dinoRestartButton = findButton(dinoPanel, "다시 하기");
            assertNotNull(dinoBackButton);
            assertNotNull(dinoExitButton);
            assertNotNull(dinoRankingButton);
            assertNotNull(dinoRestartButton);
            assertFalse(dinoBackButton.isFocusable());
            assertFalse(dinoExitButton.isFocusable());
            assertFalse(dinoRankingButton.isFocusable());
            assertFalse(dinoRestartButton.isFocusable());
            dinoBackButton.doClick();
            assertFalse(dinoPanel.isRunning());
            assertTrue(lobby.isVisible());

            findButton(lobby, "펭귄").doClick();
            assertEquals(GameType.CATCH_FAVORITE, lobby.selectedGame());
            assertEquals("펭귄", lobby.selectedCharacter().label());

            startButton.doClick();
            CatchFavoriteGamePanel catchPanel = findComponent(gameView, CatchFavoriteGamePanel.class);
            assertNotNull(catchPanel);
            assertTrue(catchPanel.isVisible());
            assertTrue(catchPanel.isRunning());
            assertNotNull(findButton(catchPanel, "닫기"));
            assertNotNull(findByAccessibleName(catchPanel, "펭귄 ♥ 물고기"));
            JButton catchCharButton = findButton(catchPanel, "토끼");
            assertNotNull(catchCharButton);
            assertFalse(catchCharButton.getParent().isVisible());

            assertTrue(CatchFavoriteGamePanel.spawnIntervalForProgress(0.0)
                    > CatchFavoriteGamePanel.spawnIntervalForProgress(0.5));
            assertTrue(CatchFavoriteGamePanel.spawnIntervalForProgress(0.5)
                    > CatchFavoriteGamePanel.spawnIntervalForProgress(1.0));
            assertTrue(CatchFavoriteGamePanel.maxItemsForProgress(0.0)
                    < CatchFavoriteGamePanel.maxItemsForProgress(0.5));
            assertTrue(CatchFavoriteGamePanel.maxItemsForProgress(0.5)
                    < CatchFavoriteGamePanel.maxItemsForProgress(1.0));
            assertTrue(CatchFavoriteGamePanel.minLifetimeForProgress(0.0)
                    > CatchFavoriteGamePanel.minLifetimeForProgress(0.5));
            assertTrue(CatchFavoriteGamePanel.minLifetimeForProgress(0.5)
                    > CatchFavoriteGamePanel.minLifetimeForProgress(1.0));
            assertTrue(CatchFavoriteGamePanel.minLifetimeForProgress(1.0) >= 300L);
            assertTrue(CatchFavoriteGamePanel.spawnIntervalForProgress(1.0) <= 80L);
            assertTrue(CatchFavoriteGamePanel.maxItemsForProgress(1.0) >= 30);

            findButton(catchPanel, "뒤로 가기").doClick();
            assertFalse(catchPanel.isRunning());
            assertTrue(catchCharButton.getParent().isVisible());
            assertTrue(lobby.isVisible());

            assertFalse(closed.get());
            findButton(lobby, "닫기").doClick();
            assertTrue(closed.get());

            data.session().saveGameResult(GameType.DINOSAUR_RUN, 180);
            var dinoResult = sent.getLast();
            assertEquals(GAME_RESULT_REQUEST, dinoResult.type());
            assertEquals(new GameResultRequest(GameType.DINOSAUR_RUN, 180),
                    codec.fromPayload(dinoResult.payload(), GameResultRequest.class));

            data.session().saveGameResult(GameType.CATCH_FAVORITE, -10);
            var clampedResult = sent.getLast();
            assertEquals(GAME_RESULT_REQUEST, clampedResult.type());
            assertEquals(new GameResultRequest(GameType.CATCH_FAVORITE, 0),
                    codec.fromPayload(clampedResult.payload(), GameResultRequest.class));

            dispatcher.dispatch(new MessageEnvelope(GAME_RESULT_SAVED, dinoResult.requestId(), null));
            gameView.onResultSaved();
            assertNotNull(findByAccessibleName(gameRoot.get().getLayeredPane(), "점수 저장 완료"));

            live.logout();
            var logoutMsg = sent.getLast();
            assertEquals(LOGOUT, logoutMsg.type());
            dispatcher.dispatch(new MessageEnvelope(LOGOUT_RESULT, logoutMsg.requestId(), null));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(0, data.session().bestScore(GameType.DINOSAUR_RUN));
            assertEquals(0, data.session().bestScore(GameType.CATCH_FAVORITE));
            assertNull(data.session().currentUserId());

            live.authenticate(false, "tester123", "password", "");
            String reloginId = sent.getLast().requestId();
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, reloginId, codec.toPayload(new LoginResponse(user))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("user-1", data.session().currentUserId());
            int beforeCount = sent.size();
            var reloggedView = new GameView(data.session(), () -> {});
            reloggedViewRef.set(reloggedView);
            reloggedView.refreshBestScores();

            var refreshed = sent.subList(beforeCount, sent.size()).stream()
                    .filter(msg -> msg.type() == MY_GAME_STATISTICS_REQUEST)
                    .toList();
            assertEquals(2, refreshed.size());

            var dinoStats = new MyGameHistoryResponse(
                    GameType.DINOSAUR_RUN, 420, 610, 305.0,
                    List.of(new GameResultDto("g-1", GameType.DINOSAUR_RUN, 420, "2026-11-28T12:00:00")));
            var catchStats = new MyGameHistoryResponse(
                    GameType.CATCH_FAVORITE, 310, 310, 310.0,
                    List.of(new GameResultDto("g-2", GameType.CATCH_FAVORITE, 310, "2026-11-28T12:10:00")));

            for (MessageEnvelope req : refreshed) {
                MyGameHistoryRequest parsed = codec.fromPayload(req.payload(), MyGameHistoryRequest.class);
                MyGameHistoryResponse payload = parsed.gameType() == GameType.DINOSAUR_RUN
                        ? dinoStats : catchStats;
                dispatcher.dispatch(new MessageEnvelope(MY_GAME_STATISTICS, req.requestId(), codec.toPayload(payload)));
            }
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(420, data.session().bestScore(GameType.DINOSAUR_RUN));
            assertEquals(310, data.session().bestScore(GameType.CATCH_FAVORITE));

            GameView reloggedView = reloggedViewRef.get();
            reloggedView.onMyGameStatisticsLoaded(
                    new MyGameHistoryResponse(GameType.DINOSAUR_RUN, 420, 610, 305.0, List.of()));
            reloggedView.onMyGameStatisticsLoaded(
                    new MyGameHistoryResponse(GameType.CATCH_FAVORITE, 310, 310, 310.0, List.of()));
            assertTrue(containsLabel(reloggedView, "내 최고 점수: 420점"));
            assertTrue(containsLabel(reloggedView, "내 최고 점수: 310점"));

            gameViewRef.get().stopAllGames();
            reloggedView.stopAllGames();
            NotificationCards.clear(gameRoot.get());
            live.close();
        });
    }

    @Test
    void synchronizesChatRoomBgmOwnerQueueAndPlaybackLifecycle() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var fakePlayer = new FakeBgmPlayer();
        var viewRef = new AtomicReference<ApplicationView>();
        var rootRef = new AtomicReference<JRootPane>();
        var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.FOX, "2026-11-23T00:00:00");

        SwingUtilities.invokeAndWait(() -> {
            var root = new JRootPane();
            var view = new ApplicationView(data, live, fakePlayer);
            root.setContentPane(view);
            rootRef.set(root);
            viewRef.set(view);

            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));

            var sharedBubble = bubble("shared");
            var ownedBubble = bubble("owned");
            var sharedChat = new ChatRoomDto("chat-shared", sharedBubble, ChatRoomStatus.ACTIVE, "me", false,
                    List.of(new ChatParticipantDto("me", "테스터", ProfileCharacter.FOX)),
                    sharedBubble.createdAt(), null, "https://youtu.be/room1");
            var ownedChat = chat(ownedBubble, true);

            dispatcher.dispatch(new MessageEnvelope(INITIAL_STATE, "initial",
                    codec.toPayload(new InitialStateDto(List.of(sharedBubble, ownedBubble), 2))));
            dispatcher.dispatch(new MessageEnvelope(MY_CHAT_ROOM_LIST, "list",
                    codec.toPayload(List.of(sharedChat, ownedChat))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = viewRef.get();
            // Entering a non-owner room with an existing link starts auto-play immediately.
            view.enterRoom(data.session().room("shared").view);
            assertEquals("chat", view.currentPage());
            assertEquals(List.of("https://youtu.be/room1"), fakePlayer.playedUrls);
            assertEquals("https://youtu.be/room1", fakePlayer.activeUrl);

            BgmOverlayPanel overlay = findComponent(view, BgmOverlayPanel.class);
            assertNotNull(overlay);
            assertTrue(containsLabel(overlay, "YouTube (room1)"));
            assertNull(findButton(overlay, "일시정지"));
            JButton changeBtn = findButton(overlay, "배경음악 변경");
            JButton stopBtn = findButton(overlay, "배경음악 종료");
            assertNotNull(changeBtn);
            assertNotNull(stopBtn);
            assertFalse(changeBtn.isVisible());
            assertFalse(stopBtn.isVisible());

            // Mute icon and volume slider update the local audio player cleanly.
            JButton muteBtn = (JButton) findByAccessibleName(overlay, "배경음악 음소거");
            assertNotNull(muteBtn);
            muteBtn.doClick();
            assertTrue(fakePlayer.muted());
            assertTrue(containsLabel(overlay, "음소거"));
            assertNotNull(findByAccessibleName(overlay, "배경음악 음소거 해제"));
            muteBtn.doClick();
            assertFalse(fakePlayer.muted());

            JSlider volumeSlider = findComponent(overlay, JSlider.class);
            assertNotNull(volumeSlider);
            volumeSlider.setValue(45);
            assertEquals(45, fakePlayer.volume());
            assertTrue(containsLabel(overlay, "45%"));

            // Navigating to HOME and returning to the same room keeps playing without restarting.
            findButton(view, "홈으로").doClick();
            assertEquals("home", view.currentPage());
            assertEquals(0, fakePlayer.stopCount);
            view.enterRoom(data.session().room("shared").view);
            assertEquals(1, fakePlayer.playedUrls.size());

            // Switching to an owner room without BGM stops previous room BGM and shows owner buttons.
            view.enterRoom(data.session().room("owned").view);
            assertEquals(1, fakePlayer.stopCount);
            assertNull(fakePlayer.activeUrl);
            assertTrue(containsLabel(overlay, "재생 중인 음악 없음"));
            assertTrue(changeBtn.isVisible());
            assertTrue(changeBtn.isEnabled());
            assertTrue(stopBtn.isVisible());
            assertFalse(stopBtn.isEnabled());

            // Owner queue: first enqueue sends CHAT_MUSIC_SET immediately; rapid next enqueues wait in queue.
            var ownedRoom = data.session().room("owned");
            data.session().enqueueMusic(ownedRoom, " https://youtu.be/first ");
            var setReq1 = sent.getLast();
            assertEquals(CHAT_MUSIC_SET, setReq1.type());
            assertEquals(new ChatMusicDto("chat-owned", "https://youtu.be/first"),
                    codec.fromPayload(setReq1.payload(), ChatMusicDto.class));

            int countBeforeQueue = sent.size();
            data.session().enqueueMusic(ownedRoom, "https://youtu.be/second");
            data.session().enqueueMusic(ownedRoom, "https://youtu.be/third");
            assertEquals(countBeforeQueue, sent.size());

            dispatcher.dispatch(new MessageEnvelope(CHAT_MUSIC_CHANGED, null,
                    codec.toPayload(new ChatMusicDto("chat-owned", "https://youtu.be/first"))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = viewRef.get();
            BgmOverlayPanel overlay = findComponent(view, BgmOverlayPanel.class);
            assertEquals("https://youtu.be/first", fakePlayer.activeUrl);
            assertTrue(containsLabel(overlay, "YouTube (first)"));
            assertTrue(containsLabel(overlay, "대기 2"));
            assertTrue(findButton(overlay, "배경음악 종료").isEnabled());

            // Natural track end auto-advances to second queued link.
            fakePlayer.finishTrack("https://youtu.be/first");
        });
        SwingUtilities.invokeAndWait(() -> {
            var setReq2 = sent.getLast();
            assertEquals(CHAT_MUSIC_SET, setReq2.type());
            assertEquals(new ChatMusicDto("chat-owned", "https://youtu.be/second"),
                    codec.fromPayload(setReq2.payload(), ChatMusicDto.class));
            dispatcher.dispatch(new MessageEnvelope(CHAT_MUSIC_CHANGED, null,
                    codec.toPayload(new ChatMusicDto("chat-owned", "https://youtu.be/second"))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("https://youtu.be/second", fakePlayer.activeUrl);
            fakePlayer.finishTrack("https://youtu.be/second");
        });
        SwingUtilities.invokeAndWait(() -> {
            var setReq3 = sent.getLast();
            assertEquals(new ChatMusicDto("chat-owned", "https://youtu.be/third"),
                    codec.fromPayload(setReq3.payload(), ChatMusicDto.class));
            dispatcher.dispatch(new MessageEnvelope(CHAT_MUSIC_CHANGED, null,
                    codec.toPayload(new ChatMusicDto("chat-owned", "https://youtu.be/third"))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("https://youtu.be/third", fakePlayer.activeUrl);
            // Final track ends with empty queue -> owner clears server room BGM (null) instead of looping.
            fakePlayer.finishTrack("https://youtu.be/third");
        });
        SwingUtilities.invokeAndWait(() -> {
            var clearReq = sent.getLast();
            assertEquals(CHAT_MUSIC_SET, clearReq.type());
            assertEquals(new ChatMusicDto("chat-owned", null),
                    codec.fromPayload(clearReq.payload(), ChatMusicDto.class));
            dispatcher.dispatch(new MessageEnvelope(CHAT_MUSIC_CHANGED, null,
                    codec.toPayload(new ChatMusicDto("chat-owned", null))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = viewRef.get();
            var ownedRoom = data.session().room("owned");
            data.session().setChatMusic(ownedRoom, "https://youtu.be/fourth");
            dispatcher.dispatch(new MessageEnvelope(CHAT_MUSIC_CHANGED, null,
                    codec.toPayload(new ChatMusicDto("chat-owned", "https://youtu.be/fourth"))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = viewRef.get();
            var ownedRoom = data.session().room("owned");
            data.session().enqueueMusic(ownedRoom, "https://youtu.be/fifth");
            findButton(findComponent(view, BgmOverlayPanel.class), "배경음악 종료").doClick();
            assertTrue(data.session().musicQueue(ownedRoom).isEmpty());
            var stopReq = sent.getLast();
            assertEquals(new ChatMusicDto("chat-owned", null),
                    codec.fromPayload(stopReq.payload(), ChatMusicDto.class));
            dispatcher.dispatch(new MessageEnvelope(CHAT_MUSIC_CHANGED, null,
                    codec.toPayload(new ChatMusicDto("chat-owned", null))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = viewRef.get();
            assertNull(fakePlayer.activeUrl);

            // Error state triggers NotificationCards banner.
            dispatcher.dispatch(new MessageEnvelope(CHAT_MUSIC_CHANGED, null,
                    codec.toPayload(new ChatMusicDto("chat-owned", "https://youtu.be/broken"))));
        });
        SwingUtilities.invokeAndWait(() -> {
            fakePlayer.emitError("https://youtu.be/broken", "yt-dlp missing");
        });
        SwingUtilities.invokeAndWait(() -> {
            assertNotNull(findByAccessibleName(rootRef.get().getLayeredPane(), "배경음악 안내"));

            // Room ending while browsing HOME stops active playback.
            ApplicationView view = viewRef.get();
            dispatcher.dispatch(new MessageEnvelope(CHAT_MUSIC_CHANGED, null,
                    codec.toPayload(new ChatMusicDto("chat-owned", "https://youtu.be/alive"))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = viewRef.get();
            findButton(view, "홈으로").doClick();
            assertEquals("https://youtu.be/alive", fakePlayer.activeUrl);
            dispatcher.dispatch(new MessageEnvelope(CHAT_ENDED, null,
                    codec.toPayload(new ChatEndResponse("chat-owned", "owned"))));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertNull(fakePlayer.activeUrl);

            // Leaving a room while on HOME stops playback, and logout stops playback too.
            ApplicationView view = viewRef.get();
            view.enterRoom(data.session().room("shared").view);
            dispatcher.dispatch(new MessageEnvelope(CHAT_MUSIC_CHANGED, null,
                    codec.toPayload(new ChatMusicDto("chat-shared", "https://youtu.be/s2"))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = viewRef.get();
            assertEquals("https://youtu.be/s2", fakePlayer.activeUrl);
            findButton(view, "홈으로").doClick();
            data.session().leave(data.session().room("shared"));
            dispatcher.dispatch(new MessageEnvelope(CHAT_LEFT, sent.getLast().requestId(), null));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertNull(fakePlayer.activeUrl);

            ApplicationView view = viewRef.get();
            var rejoinBubble = bubble("rejoin");
            var rejoinChat = new ChatRoomDto("chat-rejoin", rejoinBubble, ChatRoomStatus.ACTIVE, "me", false,
                    List.of(new ChatParticipantDto("me", "테스터", ProfileCharacter.FOX)),
                    rejoinBubble.createdAt(), null, "https://youtu.be/s3");
            dispatcher.dispatch(new MessageEnvelope(MY_CHAT_ROOM_LIST, "rejoin",
                    codec.toPayload(List.of(rejoinChat))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = viewRef.get();
            view.enterRoom(data.session().room("rejoin").view);
            assertEquals("https://youtu.be/s3", fakePlayer.activeUrl);

            live.logout();
            dispatcher.dispatch(new MessageEnvelope(LOGOUT_RESULT, sent.getLast().requestId(), null));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertNull(fakePlayer.activeUrl);
            NotificationCards.clear(rootRef.get());
            live.close();
            assertTrue(fakePlayer.closed);
        });
    }

    private static final class FakeBgmPlayer implements BgmPlayer {
        final List<String> playedUrls = new ArrayList<>();
        String activeUrl;
        int stopCount;
        boolean closed;
        int volume = 50;
        boolean muted;
        Listener listener;

        @Override
        public void play(String url) {
            playedUrls.add(url);
            activeUrl = url;
            if (listener != null) {
                listener.onStateChanged(new PlaybackInfo(
                        url, BgmTitleResolver.fallbackLabel(url), PlaybackState.PLAYING, null));
            }
        }

        @Override
        public void stop() {
            stopCount++;
            activeUrl = null;
            if (listener != null) {
                listener.onStateChanged(PlaybackInfo.idle());
            }
        }

        void finishTrack(String url) {
            activeUrl = null;
            if (listener != null) {
                listener.onStateChanged(PlaybackInfo.idle());
                listener.onTrackEnded(url);
            }
        }

        void emitError(String url, String detail) {
            if (listener != null) {
                listener.onStateChanged(new PlaybackInfo(
                        url, BgmTitleResolver.fallbackLabel(url), PlaybackState.ERROR, detail));
            }
        }

        @Override
        public void setVolume(int percent) {
            volume = Math.clamp(percent, 0, 100);
        }

        @Override
        public int volume() {
            return volume;
        }

        @Override
        public void setMuted(boolean muted) {
            this.muted = muted;
        }

        @Override
        public boolean muted() {
            return muted;
        }

        @Override
        public void close() {
            closed = true;
            activeUrl = null;
        }

        @Override
        public void setListener(Listener listener) {
            this.listener = listener;
        }
    }

    @Test
    void profileScreenLoadsMyBubblesParticipatedChatsAndGameStatistics() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();
        var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.BUNNY, "2026-11-23T00:00:00");

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
        });
        SwingUtilities.invokeAndWait(() -> {
            int beforeProfile = sent.size();
            application.get().showPage(UiPages.PROFILE);
            var profileRequests = sent.subList(beforeProfile, sent.size());
            assertTrue(profileRequests.stream().anyMatch(m -> m.type() == USER_INFO_REQUEST));
            assertTrue(profileRequests.stream().anyMatch(m -> m.type() == MY_BUBBLE_LIST_REQUEST));
            assertTrue(profileRequests.stream().anyMatch(m -> m.type() == MY_CHAT_ROOM_LIST_REQUEST));
            assertEquals(2, profileRequests.stream().filter(m -> m.type() == MY_GAME_STATISTICS_REQUEST).count());

            BubbleDto aliveBubble = new BubbleDto("my-alive", "내가 만든 활성 버블", BubbleCategory.CAREER,
                    BubbleMethod.TOGETHER, 4, 2, true, BubbleStatus.ALIVE, 3,
                    "2026-11-30T10:00:00", "2099-01-01T00:00:00");
            BubbleDto activeExpiredBubble = new BubbleDto("my-active-expired", "내가 만든 진행 만료 버블", BubbleCategory.STUDY,
                    BubbleMethod.TOGETHER, 4, 2, true, BubbleStatus.EXPIRED, 2,
                    "2026-11-30T09:30:00", "2026-11-30T10:00:00");
            BubbleDto endedBubble = new BubbleDto("my-ended", "내가 만든 종료 버블", BubbleCategory.LOVE,
                    BubbleMethod.LISTEN, 2, 1, false, BubbleStatus.EXPIRED, 4,
                    "2026-11-29T11:00:00", "2026-11-29T11:30:00");
            BubbleDto expiredBubble = new BubbleDto("my-expired", "내가 만든 만료 버블", BubbleCategory.DAILY,
                    BubbleMethod.LISTEN, 2, 1, false, BubbleStatus.EXPIRED, 1,
                    "2026-11-29T10:00:00", "2026-11-29T10:30:00");
            dispatcher.dispatch(new MessageEnvelope(MY_BUBBLE_LIST, null,
                    codec.toPayload(List.of(aliveBubble, activeExpiredBubble, endedBubble, expiredBubble))));

            BubbleDto peerBubble = new BubbleDto("peer-1", "참여한 남의 채팅방", BubbleCategory.LOVE,
                    BubbleMethod.SOLUTION, 2, 2, false, BubbleStatus.ALIVE, 5,
                    "2026-11-30T09:00:00", "2099-01-01T00:00:00");
            ChatRoomDto ownedRoom = chat(aliveBubble, true);
            ChatRoomDto activeExpiredRoom = chat(activeExpiredBubble, true);
            ChatRoomDto endedRoom = new ChatRoomDto("chat-my-ended", endedBubble, ChatRoomStatus.ENDED, "me", true,
                    List.of(new ChatParticipantDto("me", "테스터", ProfileCharacter.BUNNY)),
                    endedBubble.createdAt(), "2026-11-29T11:10:00", null);
            ChatRoomDto peerRoom = chat(peerBubble, false);
            dispatcher.dispatch(new MessageEnvelope(MY_CHAT_ROOM_LIST, null,
                    codec.toPayload(List.of(ownedRoom, activeExpiredRoom, endedRoom, peerRoom))));

            dispatcher.dispatch(new MessageEnvelope(MY_GAME_STATISTICS, null, codec.toPayload(
                    new MyGameHistoryResponse(GameType.DINOSAUR_RUN, 420, 1040, 260.0, List.of(
                            new GameResultDto("g-2", GameType.DINOSAUR_RUN, 190, "2026-11-30T10:30:00"),
                            new GameResultDto("g-1", GameType.DINOSAUR_RUN, 420, "2026-11-30T11:00:00"),
                            new GameResultDto("g-4", GameType.DINOSAUR_RUN, 120, "2026-11-30T11:30:00"),
                            new GameResultDto("g-3", GameType.DINOSAUR_RUN, 310, "2026-11-30T12:00:00"))))));
            dispatcher.dispatch(new MessageEnvelope(MY_GAME_STATISTICS, null, codec.toPayload(
                    new MyGameHistoryResponse(GameType.CATCH_FAVORITE, 150, 150, 150.0, List.of(
                            new GameResultDto("g-3", GameType.CATCH_FAVORITE, 150, "2026-11-30T12:00:00"))))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ProfileScreen profile = findComponent(application.get(), ProfileScreen.class);
            assertNotNull(profile);
            assertTrue(containsLabel(profile, "내가 만든 활성 버블"));
            assertTrue(containsLabel(profile, "내가 만든 진행 만료 버블"));
            assertTrue(containsLabel(profile, "내가 만든 종료 버블"));
            assertTrue(containsLabel(profile, "내가 만든 만료 버블"));
            assertTrue(containsLabelText(profile, "종료됨 · 연애"));
            assertTrue(containsLabelText(profile, "진행 중 (만료됨) · 학업"));
            assertTrue(containsLabelText(profile, "만료됨 · 일상"));
            assertNotNull(findButton(profile, "기록 보기"));
            assertFalse(data.session().rooms().stream().anyMatch(r -> "my-expired".equals(r.bubbleId)));

            assertTrue(containsLabel(profile, "420점"));
            assertTrue(containsLabel(profile, "1040점"));
            assertTrue(containsLabel(profile, "260점"));
            assertTrue(containsLabel(profile, "310점"));
            assertTrue(containsLabel(profile, "190점"));
            assertTrue(containsLabel(profile, "120점"));
            assertTrue(containsLabel(profile, "최고 기록"));
            assertTrue(containsLabel(profile, "2등"));
            assertTrue(containsLabel(profile, "3등"));
            assertTrue(containsLabel(profile, "4등"));
            assertTrue(containsLabel(profile, "2026.11.30 11:00"));
            assertFalse(containsLabelText(profile, "기록 #1"));

            findButton(profile, "참여한 비눗방울").doClick();
            assertTrue(containsLabel(profile, "참여한 남의 채팅방"));
            assertFalse(containsLabel(profile, "내가 만든 활성 버블"));

            findButton(profile, "좋아하는 아이템 잡기").doClick();
            assertTrue(containsLabel(profile, "150점"));

            JButton profileRefreshButton = findButton(profile, "새로고침");
            assertNotNull(profileRefreshButton);
            int beforeProfileRefresh = sent.size();
            profileRefreshButton.doClick();
            assertEquals(Boolean.TRUE, profileRefreshButton.getClientProperty("refreshFlashing"));
            assertTrue(sent.subList(beforeProfileRefresh, sent.size()).stream()
                    .anyMatch(m -> m.type() == MY_BUBBLE_LIST_REQUEST));

            live.logout();
            dispatcher.dispatch(new MessageEnvelope(LOGOUT_RESULT, sent.getLast().requestId(), null));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(data.session().myBubbles().isEmpty());
            assertNull(data.session().myGameStatistics(GameType.DINOSAUR_RUN));
            live.close();
        });
    }

    @Test
    void framesInstallBubblingAppIcons() throws Exception {
        assertFalse(Styles.appIcons().isEmpty());
        SwingUtilities.invokeAndWait(() -> {
            var live = new LiveSession(message -> {});
            var data = new UiData(live::send);
            var gameFrame = new GameFrame(new GameView(data.session(), () -> {}), null);
            try {
                assertFalse(gameFrame.getIconImages().isEmpty());
            } finally {
                gameFrame.dispose();
                live.close();
            }
        });
    }

    @Test
    void bubbleUpdatedAppliesChangesWithoutRequeryingAllRooms() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();
        var sentCountBefore = new AtomicInteger();
        var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.BUNNY, "2026-11-23T00:00:00");

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));

            BubbleDto owned = bubble("owned");
            dispatcher.dispatch(new MessageEnvelope(INITIAL_STATE, "init",
                    codec.toPayload(new InitialStateDto(List.of(owned), 1))));
            dispatcher.dispatch(new MessageEnvelope(MY_BUBBLE_LIST, "my",
                    codec.toPayload(List.of(owned))));
            dispatcher.dispatch(new MessageEnvelope(MY_CHAT_ROOM_LIST, "list",
                    codec.toPayload(List.of(chat(owned, true)))));
        });
        SwingUtilities.invokeAndWait(() -> {
            sentCountBefore.set(sent.size());
            BubbleDto updated = new BubbleDto("owned", "수정된 고민", BubbleCategory.CAREER, BubbleMethod.SOLUTION,
                    4, 3, true, BubbleStatus.ALIVE, 5, "2026-11-23T00:00:00", "2099-01-01T01:00:00");
            dispatcher.dispatch(new MessageEnvelope(BUBBLE_UPDATED, null, codec.toPayload(updated)));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(sent.subList(sentCountBefore.get(), sent.size()).isEmpty());
            var room = data.session().room("owned");
            assertNotNull(room);
            assertEquals("수정된 고민", room.view.title());
            assertEquals("수정된 고민", data.session().myBubbles().getFirst().title());
            live.close();
        });
    }

    @Test
    void nonOwnerCanLeaveEndedChatRoom() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();
        var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.BUNNY, "2026-11-23T00:00:00");

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));

            BubbleDto endedBubble = new BubbleDto("ended-peer", "종료된 남의 방", BubbleCategory.DAILY,
                    BubbleMethod.TOGETHER, 4, 2, false, BubbleStatus.EXPIRED, 0,
                    "2026-11-23T00:00:00", "2026-11-23T00:30:00");
            ChatRoomDto endedChat = new ChatRoomDto("chat-ended-peer", endedBubble, ChatRoomStatus.ENDED, "me", false,
                    List.of(new ChatParticipantDto("me", "익명", ProfileCharacter.BUNNY)),
                    endedBubble.createdAt(), "2026-11-23T00:20:00", null);
            dispatcher.dispatch(new MessageEnvelope(MY_CHAT_ROOM_LIST, "list",
                    codec.toPayload(List.of(endedChat))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = application.get();
            view.enterRoom(data.session().room("ended-peer").view);
            assertEquals(UiPages.CHAT, view.currentPage());
            ChatScreen chatScreen = findComponent(view, ChatScreen.class);
            assertNotNull(chatScreen);
            JButton sendBtn = findButton(chatScreen, "전송");
            JButton leaveBtn = findButton(chatScreen, "퇴장");
            assertNotNull(sendBtn);
            assertNotNull(leaveBtn);
            assertFalse(sendBtn.isEnabled());
            assertTrue(leaveBtn.isVisible());
            assertTrue(leaveBtn.isEnabled());
            live.close();
        });
    }

    @Test
    void nicknameUpdateSendsUserUpdateAndUpdatesProfile() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();
        var rootRef = new AtomicReference<JRootPane>();
        var user = new UserDto("user-1", "tester123", "기존닉", ProfileCharacter.FOX, "2026-11-23T00:00:00");

        SwingUtilities.invokeAndWait(() -> {
            var root = new JRootPane();
            var view = new ApplicationView(data, live);
            root.setContentPane(view);
            rootRef.set(root);
            application.set(view);
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = application.get();
            view.showPage(UiPages.PROFILE);
            ProfileScreen profile = findComponent(view, ProfileScreen.class);
            assertNotNull(profile);
            assertNotNull(findButton(profile, "닉네임 변경"));
            live.updateNickname("  새닉네임  ");
            MessageEnvelope updateReq = sent.getLast();
            assertEquals(USER_UPDATE, updateReq.type());
            UserUpdateRequest dto = codec.fromPayload(updateReq.payload(), UserUpdateRequest.class);
            assertEquals("새닉네임", dto.nickname());
            assertEquals(ProfileCharacter.FOX, dto.profile());

            UserDto updatedUser = new UserDto("user-1", "tester123", "새닉네임", ProfileCharacter.FOX,
                    "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(USER_UPDATED, updateReq.requestId(),
                    codec.toPayload(updatedUser)));
        });
        SwingUtilities.invokeAndWait(() -> {
            ApplicationView view = application.get();
            assertTrue(containsLabel(view, "새닉네임님"));
            assertTrue(containsLabel(view, "새닉네임님의 공간"));
            assertNotNull(findByAccessibleName(rootRef.get().getLayeredPane(), "닉네임 변경 완료"));
            NotificationCards.clear(rootRef.get());
            live.close();
        });
    }

    @Test
    void bgmStopsWhenEnteringEndedDifferentRoom() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var fakePlayer = new FakeBgmPlayer();
        var viewRef = new AtomicReference<ApplicationView>();
        var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.FOX, "2026-11-23T00:00:00");

        SwingUtilities.invokeAndWait(() -> {
            var view = new ApplicationView(data, live, fakePlayer);
            viewRef.set(view);
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));

            var activeBubble = bubble("active-bgm");
            var activeChat = new ChatRoomDto("chat-active-bgm", activeBubble, ChatRoomStatus.ACTIVE, "me", false,
                    List.of(new ChatParticipantDto("me", "테스터", ProfileCharacter.FOX)),
                    activeBubble.createdAt(), null, "https://youtu.be/active1");
            var endedBubble = new BubbleDto("ended-bgm", "종료된 방", BubbleCategory.DAILY, BubbleMethod.TOGETHER,
                    4, 1, false, BubbleStatus.EXPIRED, 0, "2026-11-22T00:00:00", "2026-11-22T00:30:00");
            var endedChat = new ChatRoomDto("chat-ended-bgm", endedBubble, ChatRoomStatus.ENDED, "me", true,
                    List.of(new ChatParticipantDto("me", "테스터", ProfileCharacter.FOX)),
                    endedBubble.createdAt(), "2026-11-22T00:20:00", "https://youtu.be/old1");
            dispatcher.dispatch(new MessageEnvelope(MY_CHAT_ROOM_LIST, "list",
                    codec.toPayload(List.of(activeChat, endedChat))));

            view.enterRoom(data.session().room("active-bgm").view);
            assertEquals("https://youtu.be/active1", fakePlayer.activeUrl);
            findButton(view, "홈으로").doClick();
            assertEquals("https://youtu.be/active1", fakePlayer.activeUrl);

            view.enterRoom(data.session().room("ended-bgm").view);
            assertNull(fakePlayer.activeUrl);
            assertEquals(1, fakePlayer.stopCount);
            live.close();
        });
    }

    @Test
    void authenticateReturnsFalseOnClientValidationFailure() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var live = new LiveSession(sent::add);
        var data = new UiData(live::send);
        SwingUtilities.invokeAndWait(() -> {
            new ApplicationView(data, live);
            live.connected();
            assertFalse(live.authenticate(true, "bad", "Password1!", "테스터"));
            assertTrue(sent.isEmpty());
            live.close();
        });
    }

    @Test
    void rejectedChatRequestPermanentlyDisablesRetryAndBlocksPublicJoin() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();
        var privateBubble = new BubbleDto("priv", "비밀 고민", BubbleCategory.DAILY, BubbleMethod.TOGETHER,
                4, 1, false, BubbleStatus.ALIVE, 0, "2026-11-23T00:00:00", "2099-01-01T00:00:00");

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.BUNNY, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
            dispatcher.dispatch(new MessageEnvelope(INITIAL_STATE, "init",
                    codec.toPayload(new InitialStateDto(List.of(privateBubble), 1))));
        });
        SwingUtilities.invokeAndWait(() -> {
            JButton bubbleBtn = findButton(application.get(), "비밀 고민");
            assertNotNull(bubbleBtn);
            bubbleBtn.doClick();
            var room = data.session().room("priv");
            data.session().request(room);
            dispatcher.dispatch(new MessageEnvelope(CHAT_REJECTED, null, codec.toPayload(
                    new ChatRequestDto("req-1", "priv", ChatRequestStatus.REJECTED,
                            "테스터", ChatRequestRole.REQUESTER, null))));
        });
        SwingUtilities.invokeAndWait(() -> {
            JButton rejectedBtn = findButton(application.get(), "참여 요청 거절됨");
            assertNotNull(rejectedBtn);
            assertFalse(rejectedBtn.isEnabled());
            assertTrue(containsLabel(application.get(), "참여 요청이 거절되어 다시 참여할 수 없어요."));
            var openedBubble = new BubbleDto("priv", "비밀 고민", BubbleCategory.DAILY, BubbleMethod.TOGETHER,
                    4, 1, true, BubbleStatus.ALIVE, 0, "2026-11-23T00:00:00", "2099-01-01T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(BUBBLE_UPDATED, null, codec.toPayload(openedBubble)));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertFalse(data.session().canOpen(data.session().room("priv")));
            JButton rejectedBtn = findButton(application.get(), "참여 요청 거절됨");
            assertNotNull(rejectedBtn);
            assertFalse(rejectedBtn.isEnabled());
            live.close();
        });
    }

    @Test
    void chatRequestNotAllowedErrorMarksBubbleRejected() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var privateBubble = new BubbleDto("priv", "비밀 고민", BubbleCategory.DAILY, BubbleMethod.TOGETHER,
                4, 1, false, BubbleStatus.ALIVE, 0, "2026-11-23T00:00:00", "2099-01-01T00:00:00");

        SwingUtilities.invokeAndWait(() -> {
            new ApplicationView(data, live);
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.BUNNY, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
            dispatcher.dispatch(new MessageEnvelope(INITIAL_STATE, "init",
                    codec.toPayload(new InitialStateDto(List.of(privateBubble), 1))));
        });
        SwingUtilities.invokeAndWait(() -> {
            var room = data.session().room("priv");
            data.session().request(room);
            var reqMsg = sent.getLast();
            assertEquals(CHAT_REQUEST, reqMsg.type());
            dispatcher.dispatch(new MessageEnvelope(ERROR, reqMsg.requestId(),
                    codec.toPayload(new ExceptionResponse("CHAT_REQUEST_005", "참여 요청을 보낼 수 없습니다."))));
        });
        SwingUtilities.invokeAndWait(() -> {
            var room = data.session().room("priv");
            assertTrue(data.session().isRequestRejected(room));
            assertThrows(IllegalStateException.class, () -> data.session().request(room));
            live.close();
        });
    }

    @Test
    void gameSidebarButtonTogglesGameFrameOpenAndClosed() throws Exception {
        var sent = new ArrayList<MessageEnvelope>();
        var codec = new JsonCodec();
        var dispatcher = new ClientMessageDispatcher();
        var live = new LiveSession(sent::add);
        live.registerHandlers(dispatcher);
        var data = new UiData(live::send);
        var application = new AtomicReference<ApplicationView>();

        SwingUtilities.invokeAndWait(() -> {
            application.set(new ApplicationView(data, live));
            live.connected();
            live.authenticate(false, "tester123", "password", "");
            String loginId = sent.getLast().requestId();
            var user = new UserDto("user-1", "tester123", "테스터", ProfileCharacter.BUNNY, "2026-11-23T00:00:00");
            dispatcher.dispatch(new MessageEnvelope(LOGIN_RESULT, loginId, codec.toPayload(new LoginResponse(user))));
        });
        SwingUtilities.invokeAndWait(() -> {
            try {
                ApplicationView view = application.get();
                JButton gameButton = findButton(view, "게임");
                assertNotNull(gameButton);
                assertFalse(view.isGameWindowOpen());
                assertFalse(gameButton.isSelected());

                gameButton.doClick();
                assertTrue(view.isGameWindowOpen());
                assertTrue(gameButton.isSelected());
                assertEquals("미니 게임 닫기", gameButton.getToolTipText());

                gameButton.doClick();
                assertFalse(view.isGameWindowOpen());
                assertFalse(gameButton.isSelected());
                assertEquals("미니 게임 열기", gameButton.getToolTipText());
            } finally {
                application.get().closeGameWindow();
                live.close();
            }
        });
    }

    private static boolean containsLabel(Container root, String text) {
        for (Component child : root.getComponents()) {
            if (child instanceof JLabel label && text.equals(label.getText())) return true;
            if (child instanceof Container nested && containsLabel(nested, text)) return true;
        }
        return false;
    }

    private static boolean containsLabelText(Container root, String fragment) {
        for (Component child : root.getComponents()) {
            if (child instanceof JLabel label && label.getText() != null && label.getText().contains(fragment)) {
                return true;
            }
            if (child instanceof Container nested && containsLabelText(nested, fragment)) {
                return true;
            }
        }
        return false;
    }

    private static JButton findButton(Container root, String text) {
        for (Component child : root.getComponents()) {
            if (child instanceof JButton button && text.equals(button.getText())) return button;
            if (child instanceof Container nested) {
                JButton found = findButton(nested, text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Component findByAccessibleName(Container root, String name) {
        for (Component child : root.getComponents()) {
            if (name.equals(child.getAccessibleContext().getAccessibleName())) return child;
            if (child instanceof Container nested) {
                Component found = findByAccessibleName(nested, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T extends Component> T findComponent(Container root, Class<T> type) {
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) return type.cast(child);
            if (child instanceof Container nested) {
                T found = findComponent(nested, type);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static BubbleDto bubble(String id) {
        return bubble(id, "2099-01-01T00:00:00");
    }

    private static BubbleDto bubble(String id, String expiresAt) {
        return new BubbleDto(id, "고민", BubbleCategory.DAILY, BubbleMethod.TOGETHER, 4, 2, false,
                BubbleStatus.ALIVE, 0, "2026-11-23T00:00:00", expiresAt);
    }

    private static ChatRoomDto chat(BubbleDto bubble, boolean owner) {
        return new ChatRoomDto("chat-" + bubble.bubbleId(), bubble, ChatRoomStatus.ACTIVE, "me", owner,
                List.of(new ChatParticipantDto("me", "테스터", ProfileCharacter.EXAMPLE)), bubble.createdAt(), null, null);
    }
}
