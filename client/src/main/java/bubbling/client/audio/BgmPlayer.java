package bubbling.client.audio;

// 채팅방 배경음악 재생 및 로컬 볼륨/음소거 제어를 위한 플레이어 인터페이스
public interface BgmPlayer {
    enum PlaybackState {
        IDLE,
        LOADING,
        PLAYING,
        ERROR
    }

    record PlaybackInfo(String url, String title, PlaybackState state, String notice) {
        public static PlaybackInfo idle() {
            return new PlaybackInfo(null, null, PlaybackState.IDLE, null);
        }
    }

    interface Listener {
        void onStateChanged(PlaybackInfo info);

        void onTrackEnded(String url);
    }

    void play(String url);

    void stop();

    void setVolume(int percent);

    int volume();

    void setMuted(boolean muted);

    boolean muted();

    void close();

    void setListener(Listener listener);

    // 테스트나 오디오 비활성 환경에서 동작하는 더미(No-Op) 플레이어
    static BgmPlayer noOp() {
        return new BgmPlayer() {
            private int volume = 50;
            private boolean muted;
            private Listener listener;

            @Override
            public void play(String url) {
                if (listener != null) {
                    listener.onStateChanged(url == null || url.isBlank()
                            ? PlaybackInfo.idle()
                            : new PlaybackInfo(url, BgmTitleResolver.fallbackLabel(url), PlaybackState.PLAYING, null));
                }
            }

            @Override
            public void stop() {
                if (listener != null) {
                    listener.onStateChanged(PlaybackInfo.idle());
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
            }

            @Override
            public void setListener(Listener listener) {
                this.listener = listener;
            }
        };
    }
}
