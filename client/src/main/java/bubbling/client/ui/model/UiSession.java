package bubbling.client.ui.model;

import bubbling.client.service.SessionRequests;
import bubbling.common.enums.ChatRequestStatus;
import bubbling.common.enums.ChatRequestRole;
import bubbling.common.dto.bubble.BubbleDto;
import bubbling.common.dto.bubble.BubbleRemovedEvent;
import bubbling.common.dto.chat.*;
import bubbling.common.dto.game.GameRankingData;
import bubbling.common.dto.game.GameRankingResponse;
import bubbling.common.dto.game.MyGameHistoryResponse;
import bubbling.common.dto.system.InitialStateDto;
import bubbling.common.dto.user.UserDto;
import bubbling.common.enums.BubbleStatus;
import bubbling.common.enums.ChatRoomStatus;
import bubbling.common.enums.GameRankingType;
import bubbling.common.enums.GameType;
import bubbling.common.enums.ProfileCharacter;
import bubbling.common.protocol.MessageType;
import java.time.*;
import java.util.*;
import java.util.function.BiConsumer;

// 서버 응답 / 브로드캐스트를 화면에서 바로 쓰는 클라이언트 상태 모델로 보관 / 갱신
public final class UiSession {
    private static final Duration SPEECH_LIFETIME = Duration.ofSeconds(7);
    private static final int MAX_SPEECH_BUBBLES = 3;
    private static final Duration ACTIVITY_WINDOW = Duration.ofSeconds(60);
    // 비눗방울과 연결된 채팅방 / 메시지 / 말풍선 / 입력 중 / 방장 음악 대기열 상태
    public static final class Room {
        public final String id;
        public final String bubbleId;
        public RoomView view;
        public int people;
        public int reactionCount;
        public boolean joined;
        public boolean ended;
        public boolean removed;
        public boolean deleted;
        public boolean visited;
        public boolean listed;
        public Instant expiresAt;
        public ChatRoomDto conversation;
        public String musicUrl;
        public long musicRevision;
        public boolean musicStartPending;
        private String myMemberId;
        public int historyRevision;
        private final List<Message> messageLog = new ArrayList<>();
        public final List<Message> messages = Collections.unmodifiableList(messageLog);
        private final Map<String, ChatMessageDto> received = new LinkedHashMap<>();
        private final Map<String, Deque<Message>> recentSpeechByMember = new HashMap<>();
        private final Set<String> typingMembers = new HashSet<>();
        private final Deque<String> ownerMusicQueue = new ArrayDeque<>();
        private Instant lastActivityAt;
        Room(String id, RoomView view) {
            this.id = id;
            this.bubbleId = id;
            this.view = view;
            people = view.people();
        }

        private void recordMessage(Message view) {
            messageLog.add(view);
            cacheMessageMetadata(view);
        }

        private void rebuildMessageCaches() {
            recentSpeechByMember.clear();
            lastActivityAt = null;
            for (Message view : messageLog) {
                cacheMessageMetadata(view);
            }
        }

        private void cacheMessageMetadata(Message view) {
            if (view.at() == null) return;
            if (lastActivityAt == null || view.at().isAfter(lastActivityAt)) {
                lastActivityAt = view.at();
            }
            if (view.memberId() != null) {
                Deque<Message> deque = recentSpeechByMember.computeIfAbsent(
                        view.memberId(), key -> new ArrayDeque<>(MAX_SPEECH_BUBBLES));
                deque.addLast(view);
                if (deque.size() > MAX_SPEECH_BUBBLES) {
                    deque.removeFirst();
                }
            }
        }

        public List<ChatParticipantDto> participants() {
            return conversation == null || conversation.participants() == null ? List.of() : conversation.participants();
        }

        public int bubbleDiameter() {
            if (reactionCount >= 20) return view.size() + 48;
            if (reactionCount >= 10) return view.size() + 32;
            if (reactionCount >= 5) return view.size() + 16;
            return view.size();
        }
    }

    public record Message(String sender, String text, boolean mine, Instant at, String memberId) {}

    public static final class Request {
        public final String id;
        public final String roomId;
        public final String name;
        public final boolean incoming;
        public ChatRequestStatus status = ChatRequestStatus.PENDING;
        Request(String id, String roomId, String name, boolean incoming) {
            this.id = id;
            this.roomId = roomId;
            this.name = name;
            this.incoming = incoming;
        }
    }

    private final SessionRequests liveRequests;
    private final Clock clock;
    private final LinkedHashMap<String, Room> rooms = new LinkedHashMap<>();
    private final List<Request> requests = new ArrayList<>();
    private final Set<String> rejectedBubbles = new HashSet<>();
    private final Set<String> ownedBubbles = new HashSet<>();
    private final List<BubbleDto> myBubbles = new ArrayList<>();
    private final EnumMap<GameType, Integer> bestScores = new EnumMap<>(GameType.class);
    private final EnumMap<GameType, MyGameHistoryResponse> myGameStatistics = new EnumMap<>(GameType.class);
    private String currentUserId;
    private String recent;
    private int character;
    public UiSession(Clock clock, BiConsumer<MessageType, Object> transport) {
        this.clock = clock;
        liveRequests = new SessionRequests(Objects.requireNonNull(transport));
    }

    // 초기 방 목록 스냅샷 반영 (목록에서 빠진 기존 방은 removed 처리)
    public void applyInitialState(InitialStateDto snapshot) {
        Set<String> visible = new HashSet<>();
        for (BubbleDto bubble : snapshot.bubbles()) {
            visible.add(bubble.bubbleId());
            applyBubble(bubble);
        }
        rooms.values().stream().filter(room -> !visible.contains(room.bubbleId)).forEach(room -> room.removed = true);
    }

    // 방 단건 상태 및 공감(reactionCount) 반영 (반영된 내 방 이력도 함께 동기화)
    public Room applyBubble(BubbleDto bubble) {
        String bubbleId = bubble.bubbleId();
        int hash = bubbleId.hashCode();
        var view = new RoomView(bubble.title(), bubble.category().getLabel(),
                ConversationMode.fromMethod(bubble.method()).label(), bubble.currentMemberCnt(),
                bubble.maxMemberCnt(), !bubble.isOpen(), bubble.status() == BubbleStatus.EXPIRED,
                ownedBubbles.contains(bubbleId), RoomView.tintFor(bubble.category()),
                .15 + Math.floorMod(hash, 100) / 150.0, .15 + Math.floorMod(hash >>> 8, 100) / 150.0, 152);
        var room = rooms.computeIfAbsent(bubbleId, id -> new Room(id, view));
        if (!room.view.equals(view)) room.view = view;
        room.expiresAt = timestamp(bubble.expiresAt());
        room.people = bubble.currentMemberCnt();
        room.reactionCount = Math.max(room.reactionCount, bubble.reactionCount());
        room.removed = bubble.status() != BubbleStatus.ALIVE;
        room.deleted = bubble.status() == BubbleStatus.DELETED;
        for (int i = 0; i < myBubbles.size(); i++) {
            if (bubbleId.equals(myBubbles.get(i).bubbleId())) {
                myBubbles.set(i, bubble);
                break;
            }
        }
        return room;
    }

    // 채팅방 입장/갱신 정보 반영 (음악 URL 리비전 및 참여자/종료 상태 갱신)
    public Room applyChatRoom(ChatRoomDto chat) {
        if (chat.isOwner()) ownedBubbles.add(chat.bubble().bubbleId());
        var room = applyBubble(chat.bubble());
        if (chat.myMemberId() != null && !chat.myMemberId().equals(room.myMemberId)) {
            room.myMemberId = chat.myMemberId();
            rebuildHistory(room);
        }
        room.conversation = chat;
        if (!Objects.equals(room.musicUrl, chat.musicUrl())) {
            room.musicUrl = chat.musicUrl();
            room.musicRevision++;
        }
        if (chat.musicUrl() != null && !chat.musicUrl().isBlank()) {
            room.musicStartPending = false;
        }
        room.listed = true;
        room.joined = chat.status() == ChatRoomStatus.ACTIVE && chat.myMemberId() != null;
        room.ended = chat.status() == ChatRoomStatus.ENDED;
        if (room.ended) {
            room.typingMembers.clear();
            room.ownerMusicQueue.clear();
            room.musicStartPending = false;
        } else if (chat.participants() != null) {
            Set<String> activeIds = new HashSet<>();
            for (ChatParticipantDto participant : chat.participants()) {
                activeIds.add(participant.chatMemberId());
            }
            room.typingMembers.retainAll(activeIds);
        }
        return room;
    }

    // 내 참여 채팅방 목록 전체 동기화 (목록에서 제외된 방은 미참여 상태로 정리)
    public void applyChatRooms(ChatRoomDto[] conversations) {
        rooms.values().forEach(room -> room.listed = false);
        for (ChatRoomDto conversation : conversations) applyChatRoom(conversation);
        rooms.values().stream().filter(room -> !room.listed).forEach(room -> {
            room.joined = false;
            room.visited = false;
        });
    }

    public void markLeft(String id) {
        Room room = rooms.get(id);
        if (room != null) {
            room.joined = false;
            room.listed = false;
            room.visited = false;
            room.ownerMusicQueue.clear();
        }
    }

    public void markEnded(ChatEndResponse response) {
        for (Request request : requests) {
            if (request.roomId.equals(response.bubbleId()) && request.status == ChatRequestStatus.PENDING) {
                request.status = ChatRequestStatus.CANCELLED;
            }
        }
        Room room = chatRoom(response.chatRoomId());
        if (room == null) return;
        room.ended = true;
        room.joined = false;
        room.people = 0;
        room.typingMembers.clear();
        room.ownerMusicQueue.clear();
    }

    // 비눗방울 만료 / 삭제 이벤트 반영 및 관련 대기 요청/내 목록 정리
    public void markBubbleRemoved(BubbleRemovedEvent event) {
        if (event.status() == BubbleStatus.EXPIRED) {
            for (Request request : requests) {
                if (request.roomId.equals(event.bubbleId()) && request.status == ChatRequestStatus.PENDING) {
                    request.status = ChatRequestStatus.CANCELLED;
                }
            }
            for (int i = 0; i < myBubbles.size(); i++) {
                BubbleDto existing = myBubbles.get(i);
                if (event.bubbleId().equals(existing.bubbleId())) {
                    myBubbles.set(i, new BubbleDto(
                            existing.bubbleId(),
                            existing.title(),
                            existing.category(),
                            existing.method(),
                            existing.maxMemberCnt(),
                            existing.currentMemberCnt(),
                            existing.isOpen(),
                            BubbleStatus.EXPIRED,
                            existing.reactionCount(),
                            existing.createdAt(),
                            existing.expiresAt()));
                }
            }
        }
        if (event.status() == BubbleStatus.DELETED) {
            myBubbles.removeIf(b -> event.bubbleId().equals(b.bubbleId()));
        }
        Room room = rooms.get(event.bubbleId());
        if (room == null) return;
        room.removed = true;
        if (event.status() == BubbleStatus.DELETED) {
            ownedBubbles.remove(event.bubbleId());
            room.deleted = true;
            room.joined = false;
            room.listed = false;
            room.visited = false;
            room.ended = room.conversation != null;
            room.ownerMusicQueue.clear();
            if (room.id.equals(recent)) recent = null;
        }
    }

    public void updateMemberCount(String bubbleId, int count) {
        Room room = rooms.get(bubbleId);
        if (room != null) room.people = count;
    }

    public void updateReactionCount(String bubbleId, int count) {
        Room room = rooms.get(bubbleId);
        if (room != null) room.reactionCount = Math.max(room.reactionCount, count);
    }

    public boolean applyRequest(ChatRequestDto response) {
        boolean incoming = response.role() == ChatRequestRole.OWNER;
        var request = requests.stream().filter(item -> item.id.equals(response.chatRequestId())).findFirst().orElse(null);
        boolean added = request == null;
        if (added) {
            request = new Request(response.chatRequestId(), response.bubbleId(),
                    Objects.toString(response.requesterNickname(), "참여 요청"), incoming);
            requests.add(request);
        }
        if (response.status() == ChatRequestStatus.REJECTED) {
            reject(request);
        } else {
            request.status = response.status();
        }
        return added;
    }

    // 오프라인 중 누적된 비공개방 참여 요청 목록 병합 및 새 대기 요청 수 반환
    public int applyRequestList(ChatRequestDto[] list) {
        if (list == null) return 0;
        int addedIncomingPending = 0;
        for (ChatRequestDto dto : list) {
            if (dto == null || dto.chatRequestId() == null) continue;
            var existing = requests.stream()
                    .filter(item -> item.id.equals(dto.chatRequestId()))
                    .findFirst()
                    .orElse(null);
            if (existing != null) {
                if (existing.status == ChatRequestStatus.PENDING && dto.status() != null) {
                    if (dto.status() == ChatRequestStatus.REJECTED) {
                        reject(existing);
                    } else {
                        existing.status = dto.status();
                    }
                }
                continue;
            }
            Room targetRoom = rooms.get(dto.bubbleId());
            if (targetRoom != null && (targetRoom.ended || targetRoom.removed)) {
                continue;
            }
            if (applyRequest(dto) && dto.role() == ChatRequestRole.OWNER
                    && dto.status() == ChatRequestStatus.PENDING) {
                addedIncomingPending++;
            }
        }
        return addedIncomingPending;
    }

    // 서버 과거 채팅 이력과 실시간 수신 메시지를 순서대로 병합
    public void applyHistory(String roomId, ChatMessageDto[] history) {
        Room room = chatRoom(roomId);
        if (room == null) return;
        Map<String, ChatMessageDto> ordered = new LinkedHashMap<>();
        for (ChatMessageDto message : history) {
            if (roomId.equals(message.chatRoomId())) ordered.putIfAbsent(message.chatMessageId(), message);
        }
        room.received.forEach(ordered::putIfAbsent);
        room.received.clear();
        room.received.putAll(ordered);
        rebuildHistory(room);
    }

    // 실시간 메시지 수신 시 중복 제거 후 말풍선/입력 중 상태 갱신
    public Room applyMessage(ChatMessageDto message) {
        Room room = chatRoom(message.chatRoomId());
        if (room == null || room.received.putIfAbsent(message.chatMessageId(), message) != null) return null;
        if (message.senderMemberId() != null) {
            room.typingMembers.remove(message.senderMemberId());
        }
        room.recordMessage(messageView(room, message));
        return room;
    }

    public void applyTyping(ChatTypingDto event) {
        if (event == null || event.chatRoomId() == null || event.chatMemberId() == null) return;
        Room room = chatRoom(event.chatRoomId());
        if (room == null || room.ended || event.chatMemberId().equals(room.myMemberId)) return;
        if (event.typing()) {
            room.typingMembers.add(event.chatMemberId());
        } else {
            room.typingMembers.remove(event.chatMemberId());
        }
    }

    public Room applyChatMusic(ChatMusicDto event) {
        if (event == null || event.chatRoomId() == null) return null;
        Room room = chatRoom(event.chatRoomId());
        if (room == null) return null;
        room.musicUrl = event.musicUrl();
        room.musicRevision++;
        room.musicStartPending = false;
        return room;
    }

    public void clearPendingMusicStart(String chatRoomId) {
        Room room = chatRoom(chatRoomId);
        if (room != null) {
            room.musicStartPending = false;
        }
    }

    public Room chatRoom(String chatId) {
        if (chatId == null) return null;
        return rooms.values().stream().filter(room -> room.conversation != null && chatId.equals(room.conversation.chatRoomId()))
                .findFirst().orElse(null);
    }

    private void rebuildHistory(Room room) {
        var messages = room.received.values().stream().map(message -> messageView(room, message)).toList();
        if (room.messageLog.equals(messages)) return;
        if (messages.size() < room.messageLog.size() || !messages.subList(0, room.messageLog.size()).equals(room.messageLog)) {
            room.historyRevision++;
            room.messageLog.clear();
        }
        room.messageLog.addAll(messages.subList(room.messageLog.size(), messages.size()));
        room.rebuildMessageCaches();
    }

    private Message messageView(Room room, ChatMessageDto message) {
        return new Message(message.senderNickname(), message.content(),
                room.myMemberId != null && room.myMemberId.equals(message.senderMemberId()),
                timestamp(message.createdAt()), message.senderMemberId());
    }

    private Instant timestamp(String raw) {
        return UiFormats.parseInstant(raw, clock.getZone());
    }

    // 로그아웃 / 연결 해제 시 모든 방 / 요청 / 게임 점수 / 계정 상태 초기화
    public void resetLiveState() {
        rooms.clear();
        ownedBubbles.clear();
        myBubbles.clear();
        requests.clear();
        rejectedBubbles.clear();
        bestScores.clear();
        myGameStatistics.clear();
        currentUserId = null;
        recent = null;
        character = 0;
    }

    public Instant now() {
        return clock.instant();
    }

    public List<Room> rooms() {
        return List.copyOf(rooms.values());
    }

    public Room room(String id) {
        return rooms.get(id);
    }

    public Room find(RoomView view) {
        if (view == null) return null;
        return rooms.values().stream().filter(r -> r.view == view).findFirst()
                .or(() -> rooms.values().stream().filter(r -> view.equals(r.view)).findFirst())
                .orElse(null);
    }

    public boolean expired(Room r) {
        return !r.ended && (r.view.expired() || r.removed
                || r.expiresAt != null && !r.expiresAt.isAfter(now()));
    }

    public boolean hidden(Room r) {
        return r.removed || r.ended || r.expiresAt != null && !r.expiresAt.isAfter(now()) || r.people >= r.view.capacity();
    }

    public boolean canReact(Room room) {
        return !room.view.owner() && !room.removed
                && (room.expiresAt == null || room.expiresAt.isAfter(now()));
    }

    public void react(Room room) {
        if (canReact(room)) liveRequests.reactToBubble(room.bubbleId);
    }

    public void requestDetail(Room room) {
        if (room != null && !room.deleted) liveRequests.requestBubbleDetail(room.bubbleId);
    }

    public List<Request> requests() {
        return List.copyOf(requests);
    }

    public Request outgoing(Room r) {
        return requests.stream().filter(q -> !q.incoming && q.roomId.equals(r.id)).reduce((a, b) -> b).orElse(null);
    }

    public boolean isRequestRejected(Room r) {
        if (r == null) return false;
        if (rejectedBubbles.contains(r.bubbleId)) return true;
        Request out = outgoing(r);
        return out != null && out.status == ChatRequestStatus.REJECTED;
    }

    public void markRequestRejected(String bubbleId) {
        if (bubbleId != null) {
            rejectedBubbles.add(bubbleId);
        }
    }

    // 거절된 비공개방은 재요청을 차단하고 대기 중인 중복 요청 방지
    public void request(Room r) {
        if (hidden(r)) {
            throw new IllegalStateException("지금은 참여 요청을 보낼 수 없어요.");
        }
        if (isRequestRejected(r)) {
            throw new IllegalStateException("참여 요청이 거절되어 다시 참여할 수 없어요.");
        }
        var old = outgoing(r);
        if (old != null && old.status == ChatRequestStatus.PENDING) {
            return;
        }
        liveRequests.requestChat(r.bubbleId);
    }

    public void requestIncomingRequests() {
        liveRequests.requestChatRequests();
    }

    public void decide(Request q, boolean accept) {
        if (q.status != ChatRequestStatus.PENDING) {
            return;
        }
        Room r = room(q.roomId);
        if (accept && (r == null || hidden(r))) {
            throw new IllegalStateException("지금은 이 방의 요청을 승인할 수 없어요.");
        }
        liveRequests.decideChat(q.id, accept);
    }

    public void markOutgoingAccepted(Room room) {
        Request request = outgoing(room);
        if (request != null && request.status == ChatRequestStatus.PENDING) {
            request.status = ChatRequestStatus.ACCEPTED;
        }
    }

    private void reject(Request q) {
        q.status = ChatRequestStatus.REJECTED;
        if (!q.incoming) {
            rejectedBubbles.add(q.roomId);
        }
    }

    public boolean canOpen(Room r) {
        return r.ended || r.joined
                || !hidden(r) && !isRequestRejected(r) && (!r.view.privateRoom() || r.view.owner());
    }

    public void openLiveRoom(Room room) {
        if (!canOpen(room)) return;
        liveRequests.joinChat(room.bubbleId);
    }

    public void visit(Room r) {
        r.visited = true;
        if (r.view.owner()) {
            recent = r.id;
        }
    }

    public Room recent() {
        return recent == null ? null : rooms.get(recent);
    }

    public void leave(Room r) {
        liveRequests.leaveChat(r.bubbleId);
    }

    public void end(Room r) {
        liveRequests.endChat(r.conversation.chatRoomId());
    }

    public void send(Room r, String text) {
        liveRequests.sendMessage(r.conversation.chatRoomId(), text);
    }

    public void moveCharacter(Room r, int x, int y) {
        if (r == null || r.conversation == null || r.conversation.myMemberId() == null) return;
        liveRequests.moveCharacter(r.conversation.chatRoomId(), r.conversation.myMemberId(), x, y);
    }

    public void setTyping(Room r, boolean typing) {
        if (r == null || r.ended || !r.joined || r.conversation == null || r.conversation.myMemberId() == null) {
            return;
        }
        liveRequests.sendTyping(r.conversation.chatRoomId(), r.conversation.myMemberId(), typing);
    }

    // 배경음악 외부 링크 형식(http/https) 검증 및 정규화
    public static String normalizeMusicUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.strip();
        try {
            java.net.URI uri = java.net.URI.create(trimmed);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            String authority = uri.getAuthority();
            if (!uri.isAbsolute()
                    || scheme == null
                    || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                    || ((host == null || host.isBlank()) && (authority == null || authority.isBlank()))) {
                throw new IllegalArgumentException("http:// 또는 https://로 시작하는 올바른 링크를 입력해 주세요.");
            }
            return trimmed;
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("http:// 또는 https://로 시작하는 올바른 링크를 입력해 주세요.");
        }
    }

    public void setChatMusic(Room room, String rawUrl) {
        requireOwnerMusicControl(room);
        String normalized = normalizeMusicUrl(rawUrl);
        room.musicStartPending = normalized != null;
        liveRequests.setChatMusic(room.conversation.chatRoomId(), normalized);
    }

    public void stopChatMusic(Room room) {
        requireOwnerMusicControl(room);
        room.ownerMusicQueue.clear();
        room.musicStartPending = false;
        liveRequests.setChatMusic(room.conversation.chatRoomId(), null);
    }

    // 방장 전용 음악 대기열 추가 : 재생 중인 곡이 없으면 즉시 재생하고 있으면 대기열에 적재
    public void enqueueMusic(Room room, String rawUrl) {
        requireOwnerMusicControl(room);
        String normalized = normalizeMusicUrl(rawUrl);
        if (normalized == null) {
            throw new IllegalArgumentException("대기열에 추가할 외부 링크를 입력해 주세요.");
        }
        if ((room.musicUrl == null || room.musicUrl.isBlank()) && !room.musicStartPending) {
            room.musicStartPending = true;
            liveRequests.setChatMusic(room.conversation.chatRoomId(), normalized);
        } else {
            room.ownerMusicQueue.addLast(normalized);
        }
    }

    public List<String> musicQueue(Room room) {
        return room == null ? List.of() : List.copyOf(room.ownerMusicQueue);
    }

    public void removeQueuedMusic(Room room, int index) {
        if (room == null || !room.view.owner() || index < 0 || index >= room.ownerMusicQueue.size()) {
            return;
        }
        List<String> copy = new ArrayList<>(room.ownerMusicQueue);
        copy.remove(index);
        room.ownerMusicQueue.clear();
        room.ownerMusicQueue.addAll(copy);
    }

    public void clearMusicQueue(Room room) {
        if (room != null && room.view.owner()) {
            room.ownerMusicQueue.clear();
        }
    }

    public String pollNextQueuedMusic(Room room) {
        if (room == null || !room.view.owner() || !room.joined || room.ended) {
            return null;
        }
        return room.ownerMusicQueue.pollFirst();
    }

    private static void requireOwnerMusicControl(Room room) {
        if (room == null || room.conversation == null || !room.joined || room.ended) {
            throw new IllegalStateException("지금은 배경음악을 변경할 수 없어요.");
        }
        if (!room.view.owner()) {
            throw new IllegalStateException("방장만 배경음악을 설정할 수 있어요.");
        }
    }

    public boolean isTyping(Room r, String memberId) {
        return r != null && !r.ended && memberId != null && r.typingMembers.contains(memberId);
    }

    // 캐릭터 위 말풍선용으로 최근 7초 이내 메시지 최대 3개 반환
    public List<Message> speech(Room r, String memberId) {
        if (r == null || memberId == null) return List.of();
        Deque<Message> recent = r.recentSpeechByMember.get(memberId);
        if (recent == null || recent.isEmpty()) return List.of();
        Instant currentNow = now();
        List<Message> active = new ArrayList<>(recent.size());
        for (Message message : recent) {
            if (message.at() != null && message.at().plus(SPEECH_LIFETIME).isAfter(currentNow)) {
                active.add(message);
            }
        }
        return List.copyOf(active);
    }

    public boolean hasRecentActivity(Room r) {
        if (r == null || r.lastActivityAt == null) return false;
        Instant currentNow = now();
        return !r.lastActivityAt.isAfter(currentNow)
                && !r.lastActivityAt.isBefore(currentNow.minus(ACTIVITY_WINDOW));
    }

    public int character() {
        return character;
    }

    public String currentUserId() {
        return currentUserId;
    }

    public void applyAccount(UserDto user) {
        currentUserId = user == null ? null : user.id();
        applyProfile(user == null ? null : user.profile());
    }

    public void applyProfile(ProfileCharacter profile) {
        character = CharacterChoice.indexOf(profile);
    }

    public int bestScore(GameType gameType) {
        return gameType == null ? 0 : bestScores.getOrDefault(gameType, 0);
    }

    public void recordLocalScore(GameType gameType, int score) {
        if (gameType == null) return;
        bestScores.merge(gameType, Math.max(0, score), Math::max);
    }

    public void applyGameRanking(GameType gameType, GameRankingResponse response) {
        if (response == null || response.rankingType() != GameRankingType.MAX
                || gameType == null || currentUserId == null || response.rankings() == null) {
            return;
        }
        for (GameRankingData entry : response.rankings()) {
            if (entry != null && entry.user() != null && currentUserId.equals(entry.user().id())) {
                bestScores.merge(gameType, Math.max(0, entry.score()), Math::max);
                break;
            }
        }
    }

    public void create(RoomView view, int minutes) {
        liveRequests.createBubble(view, minutes);
    }

    public void update(Room r, RoomView view, int minutes) {
        liveRequests.updateBubble(r.bubbleId, view, minutes);
    }

    public void remove(Room r) {
        liveRequests.deleteBubble(r.bubbleId);
    }

    public void changePassword(String currentPassword, String newPassword) {
        liveRequests.changePassword(currentPassword, newPassword);
    }

    public void saveGameResult(GameType gameType, int score) {
        liveRequests.saveGameResult(gameType, score);
    }

    public void requestGameRanking(GameRankingType rankingType, GameType gameType, int limit) {
        liveRequests.requestGameRanking(rankingType, gameType, limit);
    }

    public void applyMyBubbles(BubbleDto[] bubbles) {
        myBubbles.clear();
        if (bubbles == null) {
            return;
        }
        for (BubbleDto bubble : bubbles) {
            if (bubble != null && bubble.bubbleId() != null) {
                myBubbles.add(bubble);
                ownedBubbles.add(bubble.bubbleId());
            }
        }
    }

    public List<BubbleDto> myBubbles() {
        return List.copyOf(myBubbles);
    }

    public List<Room> participatedOtherRooms() {
        return rooms.values().stream()
                .filter(room -> room.listed && !room.view.owner())
                .toList();
    }

    public void applyMyGameStatistics(MyGameHistoryResponse response) {
        if (response == null || response.gameType() == null) {
            return;
        }
        myGameStatistics.put(response.gameType(), response);
        bestScores.merge(response.gameType(), Math.max(0, response.maxScore()), Math::max);
    }

    public MyGameHistoryResponse myGameStatistics(GameType gameType) {
        return gameType == null ? null : myGameStatistics.get(gameType);
    }

    public void requestMyBubbles() {
        liveRequests.requestMyBubbles();
    }

    public void requestMyGameStatistics(GameType gameType) {
        liveRequests.requestMyGameStatistics(gameType);
    }
}
