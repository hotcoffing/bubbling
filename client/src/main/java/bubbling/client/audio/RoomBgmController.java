package bubbling.client.audio;

import bubbling.client.ui.model.UiSession;

import javax.swing.SwingUtilities;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

// 채팅방 입장 / 퇴장 / 음악 변경에 맞춰 BGM 재생을 동기화하고 방장 예약 대기열 자동 재생 처리
public final class RoomBgmController {
    public record RoomBgmSnapshot(
            String bubbleId,
            String chatRoomId,
            String musicUrl,
            String displayTitle,
            BgmPlayer.PlaybackState state,
            String notice,
            boolean muted,
            int volume,
            boolean owner,
            boolean canControl,
            List<String> queue,
            boolean activeAudioRoom) {
    }

    private final UiSession session;
    private final BgmPlayer player;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    private Consumer<String> noticeSink;
    private String activeBubbleId;
    private String activeUrl;
    private long activeMusicRevision;
    private BgmPlayer.PlaybackInfo playbackInfo = BgmPlayer.PlaybackInfo.idle();
    private String lastShownNoticeKey;

    public RoomBgmController(UiSession session, BgmPlayer player) {
        this.session = Objects.requireNonNull(session);
        this.player = Objects.requireNonNull(player);
        this.player.setListener(new BgmPlayer.Listener() {
            @Override
            public void onStateChanged(BgmPlayer.PlaybackInfo info) {
                onEdt(() -> handlePlayerStateChanged(info));
            }

            @Override
            public void onTrackEnded(String url) {
                onEdt(() -> handleTrackEnded(url));
            }
        });
    }

    public void addListener(Runnable listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    public void setNoticeSink(Consumer<String> noticeSink) {
        this.noticeSink = noticeSink;
    }

    // 채팅방 진입 시 현재 방의 음악 URL/리비전을 확인해 재생 시작 또는 유지
    public void enterRoom(UiSession.Room room) {
        if (room == null || room.ended || !room.joined) {
            if (activeBubbleId != null) {
                stopAll();
            } else {
                notifyListeners();
            }
            return;
        }
        if (room.bubbleId.equals(activeBubbleId)) {
            if (room.musicRevision != activeMusicRevision) {
                applyTargetUrl(room);
            } else {
                notifyListeners();
            }
            return;
        }
        activeBubbleId = room.bubbleId;
        applyTargetUrl(room);
    }

    // 서버에서 음악 변경 브로드캐스트 수신 시 현재 재생 중인 방이면 즉시 트랙 전환
    public void onChatMusicChanged(UiSession.Room room) {
        if (room == null || !room.bubbleId.equals(activeBubbleId)) {
            notifyListeners();
            return;
        }
        if (room.ended || !room.joined) {
            stopAll();
            return;
        }
        applyTargetUrl(room);
    }

    // 방 퇴장 / 종료 시 현재 방의 배경음악 재생 중지
    public void onRoomClosedOrLeft(String bubbleId) {
        if (bubbleId != null && bubbleId.equals(activeBubbleId)) {
            stopAll();
        } else {
            notifyListeners();
        }
    }

    public void changeRoomMusic(UiSession.Room room, String rawUrl) {
        session.setChatMusic(room, rawUrl);
        notifyListeners();
    }

    public void enqueueRoomMusic(UiSession.Room room, String rawUrl) {
        session.enqueueMusic(room, rawUrl);
        notifyListeners();
    }

    public void stopRoomMusic(UiSession.Room room) {
        session.stopChatMusic(room);
        notifyListeners();
    }

    public void removeQueuedMusic(UiSession.Room room, int index) {
        session.removeQueuedMusic(room, index);
        notifyListeners();
    }

    public void clearQueuedMusic(UiSession.Room room) {
        session.clearMusicQueue(room);
        notifyListeners();
    }

    public void setVolume(int percent) {
        player.setVolume(percent);
        notifyListeners();
    }

    public void setMuted(boolean muted) {
        player.setMuted(muted);
        notifyListeners();
    }

    public boolean isMuted() {
        return player.muted();
    }

    public void toggleMuted() {
        player.setMuted(!player.muted());
        notifyListeners();
    }

    public void stopAll() {
        activeBubbleId = null;
        activeUrl = null;
        activeMusicRevision = 0;
        lastShownNoticeKey = null;
        playbackInfo = BgmPlayer.PlaybackInfo.idle();
        player.stop();
        notifyListeners();
    }

    public void close() {
        activeBubbleId = null;
        activeUrl = null;
        activeMusicRevision = 0;
        lastShownNoticeKey = null;
        playbackInfo = BgmPlayer.PlaybackInfo.idle();
        player.close();
        notifyListeners();
    }

    // UI 위젯 / 관리 창이 사용할 현재 방 BGM 상태 스냅샷 생성
    public RoomBgmSnapshot snapshot(UiSession.Room room) {
        String bubbleId = room == null ? null : room.bubbleId;
        String chatRoomId = room != null && room.conversation != null ? room.conversation.chatRoomId() : null;
        String musicUrl = room == null || room.musicUrl == null ? null : room.musicUrl.strip();
        boolean hasMusic = musicUrl != null && !musicUrl.isBlank();
        boolean activeAudioRoom = room != null && room.bubbleId.equals(activeBubbleId) && hasMusic;

        BgmPlayer.PlaybackState state = BgmPlayer.PlaybackState.IDLE;
        String notice = null;
        String title = hasMusic ? BgmTitleResolver.fallbackLabel(musicUrl) : "재생 중인 음악 없음";

        if (activeAudioRoom && Objects.equals(musicUrl, playbackInfo.url())) {
            state = playbackInfo.state();
            notice = playbackInfo.notice();
            if (playbackInfo.title() != null && !playbackInfo.title().isBlank()) {
                title = playbackInfo.title();
            }
        }
        if (state == BgmPlayer.PlaybackState.IDLE && !hasMusic) {
            title = "재생 중인 음악 없음";
        } else if (state == BgmPlayer.PlaybackState.LOADING && hasMusic && title.equals(BgmTitleResolver.fallbackLabel(musicUrl))) {
            title = "불러오는 중 · " + title;
        }

        boolean owner = room != null && room.view.owner();
        boolean canControl = room != null && room.joined && !room.ended && chatRoomId != null;
        List<String> queue = room != null && owner ? session.musicQueue(room) : List.of();
        return new RoomBgmSnapshot(bubbleId, chatRoomId, musicUrl, title, state, notice,
                player.muted(), player.volume(), owner, canControl, queue, activeAudioRoom);
    }

    private void applyTargetUrl(UiSession.Room room) {
        activeMusicRevision = room.musicRevision;
        lastShownNoticeKey = null;
        String target = room.musicUrl == null ? null : room.musicUrl.strip();
        if (target == null || target.isEmpty()) {
            activeUrl = null;
            playbackInfo = BgmPlayer.PlaybackInfo.idle();
            player.stop();
        } else {
            activeUrl = target;
            playbackInfo = new BgmPlayer.PlaybackInfo(
                    target, BgmTitleResolver.fallbackLabel(target), BgmPlayer.PlaybackState.LOADING, null);
            player.play(target);
        }
        notifyListeners();
    }

    private void handlePlayerStateChanged(BgmPlayer.PlaybackInfo info) {
        if (info == null) return;
        if (info.url() != null && activeUrl != null && !info.url().equals(activeUrl)) {
            return;
        }
        if (info.url() == null && activeUrl != null && info.state() != BgmPlayer.PlaybackState.IDLE) {
            return;
        }
        playbackInfo = info;
        if (info.state() == BgmPlayer.PlaybackState.ERROR && info.notice() != null && noticeSink != null) {
            String key = activeUrl + "|" + info.notice();
            if (!key.equals(lastShownNoticeKey)) {
                lastShownNoticeKey = key;
                noticeSink.accept(info.notice());
            }
        }
        notifyListeners();
    }

    // 트랙 정상 종료 시 방장이면 대기열에서 다음 예약 음악을 꺼내 서버에 자동 요청
    private void handleTrackEnded(String endedUrl) {
        if (activeBubbleId == null || activeUrl == null || !activeUrl.equals(endedUrl)) {
            return;
        }
        UiSession.Room room = session.room(activeBubbleId);
        activeUrl = null;
        playbackInfo = BgmPlayer.PlaybackInfo.idle();
        notifyListeners();

        if (room != null && room.joined && !room.ended && room.view.owner() && room.conversation != null) {
            String nextUrl = session.pollNextQueuedMusic(room);
            session.setChatMusic(room, nextUrl);
            notifyListeners();
        }
    }

    private void notifyListeners() {
        for (Runnable listener : listeners) {
            listener.run();
        }
    }

    private static void onEdt(Runnable task) {
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
        } else {
            SwingUtilities.invokeLater(task);
        }
    }
}
