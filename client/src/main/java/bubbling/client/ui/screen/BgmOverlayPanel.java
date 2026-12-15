package bubbling.client.ui.screen;

import bubbling.client.audio.BgmPlayer;
import bubbling.client.audio.RoomBgmController;
import bubbling.client.ui.dialog.BgmManageDialog;
import bubbling.client.ui.model.UiSession;
import bubbling.client.ui.style.UiButtons;
import bubbling.client.ui.style.UiFonts;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.SwingConstants;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.geom.Path2D;
import java.util.Objects;

import static bubbling.client.ui.style.Styles.*;

// 채팅방 좌측 상단 플로팅 배경음악 위젯 (곡 제목 / 음소거 / 볼륨 조절 및 방장 관리 진입)
public final class BgmOverlayPanel extends JPanel {
    public static final int OVERLAY_WIDTH = 276;

    private static final Color CARD_FILL = new Color(255, 255, 255, 232);
    private static final Color CARD_SHADOW = new Color(45, 36, 65, 26);
    private static final Color CARD_BORDER = color("e6def7");
    private static final Color HOVER_SOFT_BG = color("e8dffb");

    private final RoomBgmController bgm;
    private final Runnable onLayoutNeeded;
    private final JLabel trackLabel = title("재생 중인 음악 없음", 11);
    private final JLabel queueBadge = label("", 9, PURPLE);
    private final JButton muteButton;
    private final JSlider volumeSlider;
    private final JLabel volumeLabel = label("50%", 10, SUBTLE);
    private final JPanel ownerActions = panel(new GridLayout(1, 2, 6, 0));
    private final JButton changeButton;
    private final JButton stopButton;

    private UiSession.Room currentRoom;
    private boolean syncingUi;

    public BgmOverlayPanel(RoomBgmController bgm, Runnable onLayoutNeeded) {
        this.bgm = Objects.requireNonNull(bgm);
        this.onLayoutNeeded = Objects.requireNonNull(onLayoutNeeded);

        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(10, 12, 11, 12));

        // 위젯 내부 클릭 / 드래그가 뒤쪽 RoomScene 캐릭터 이동 이벤트로 전파되지 않도록 차단
        MouseAdapter blocker = new MouseAdapter() {};
        addMouseListener(blocker);
        addMouseMotionListener(blocker);

        JPanel topRow = panel(new BorderLayout(7, 0));
        topRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel musicEmoji = new JLabel("🎵");
        musicEmoji.setFont(UiFonts.scale(new Font("Segoe UI Emoji", Font.PLAIN, 14)));
        musicEmoji.setForeground(PURPLE);
        musicEmoji.setToolTipText("채팅방 배경음악");
        topRow.add(musicEmoji, BorderLayout.WEST);

        JPanel titleCluster = panel(new BorderLayout(5, 0));
        trackLabel.setMinimumSize(new Dimension(0, 18));
        titleCluster.add(trackLabel, BorderLayout.CENTER);

        queueBadge.setOpaque(true);
        queueBadge.setBackground(SOFT);
        queueBadge.setFont(font(9, true));
        queueBadge.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        queueBadge.setVisible(false);
        titleCluster.add(queueBadge, BorderLayout.EAST);
        topRow.add(titleCluster, BorderLayout.CENTER);

        muteButton = createMuteButton();
        topRow.add(muteButton, BorderLayout.EAST);
        add(topRow);

        add(Box.createVerticalStrut(6));

        JPanel volumeRow = panel(new BorderLayout(8, 0));
        volumeRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        volumeSlider = createVolumeSlider();
        volumeRow.add(volumeSlider, BorderLayout.CENTER);

        volumeLabel.setFont(font(10, true));
        volumeLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        volumeLabel.setPreferredSize(new Dimension(38, 18));
        volumeRow.add(volumeLabel, BorderLayout.EAST);
        add(volumeRow);

        ownerActions.setAlignmentX(Component.LEFT_ALIGNMENT);
        ownerActions.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));

        changeButton = createOwnerActionButton("배경음악 변경", SOFT, PURPLE, HOVER_SOFT_BG,
                () -> BgmManageDialog.show(this, currentRoom, bgm));
        stopButton = createOwnerActionButton("배경음악 종료", DANGER_BG, DANGER_INK, DANGER_HOVER_BG,
                () -> {
                    if (currentRoom != null) {
                        bgm.stopRoomMusic(currentRoom);
                    }
                });
        ownerActions.add(changeButton);
        ownerActions.add(stopButton);
        add(ownerActions);

        bgm.addListener(this::refresh);
        refresh();
    }

    public void bindRoom(UiSession.Room room) {
        this.currentRoom = room;
        refresh();
    }

    // RoomBgmController 스냅샷 기준으로 곡 제목 / 대기열 배지 / 볼륨 / 방장 버튼 동기화
    public void refresh() {
        RoomBgmController.RoomBgmSnapshot snapshot = bgm.snapshot(currentRoom);
        boolean wasOwnerVisible = ownerActions.isVisible();
        boolean hasMusic = snapshot.musicUrl() != null && !snapshot.musicUrl().isBlank();
        boolean hasQueue = !snapshot.queue().isEmpty();

        syncingUi = true;
        try {
            if (snapshot.state() == BgmPlayer.PlaybackState.ERROR && hasMusic) {
                trackLabel.setForeground(DANGER_INK);
                trackLabel.setText("재생 불가 · " + snapshot.displayTitle());
            } else {
                trackLabel.setForeground(hasMusic ? INK : MUTED);
                trackLabel.setText(snapshot.displayTitle());
            }
            trackLabel.setToolTipText(buildTrackTooltip(snapshot));

            if (snapshot.owner() && hasQueue) {
                queueBadge.setText("대기 " + snapshot.queue().size());
                queueBadge.setVisible(true);
            } else {
                queueBadge.setVisible(false);
            }

            updateMuteVisuals(snapshot.muted());
            if (volumeSlider.getValue() != snapshot.volume()) {
                volumeSlider.setValue(snapshot.volume());
            }
            volumeLabel.setText(snapshot.muted() ? "음소거" : snapshot.volume() + "%");
            volumeLabel.setForeground(snapshot.muted() ? DANGER_INK : SUBTLE);

            ownerActions.setVisible(snapshot.owner());
            changeButton.setVisible(snapshot.owner());
            stopButton.setVisible(snapshot.owner());
            changeButton.setEnabled(snapshot.canControl());
            stopButton.setEnabled(snapshot.canControl() && (hasMusic || hasQueue));
        } finally {
            syncingUi = false;
        }

        revalidate();
        repaint();
        if (wasOwnerVisible != ownerActions.isVisible()) {
            onLayoutNeeded.run();
        }
    }

    @Override
    protected void paintComponent(Graphics source) {
        Graphics2D g = graphics(source);
        int w = getWidth();
        int h = getHeight();
        g.setColor(CARD_SHADOW);
        g.fillRoundRect(1, 3, Math.max(0, w - 2), Math.max(0, h - 4), 20, 20);
        g.setColor(CARD_FILL);
        g.fillRoundRect(0, 0, Math.max(0, w - 1), Math.max(0, h - 3), 20, 20);
        g.setColor(CARD_BORDER);
        g.drawRoundRect(0, 0, Math.max(0, w - 2), Math.max(0, h - 4), 20, 20);
        g.dispose();
        super.paintComponent(source);
    }

    private JButton createMuteButton() {
        JButton mute = UiButtons.softFlat("", SOFT, PURPLE, HOVER_SOFT_BG, bgm::toggleMuted);
        mute.setFocusable(false);
        mute.setMargin(new Insets(0, 0, 0, 0));
        mute.setPreferredSize(new Dimension(28, 28));
        mute.setIcon(new SpeakerIcon(bgm::isMuted));
        return mute;
    }

    private void updateMuteVisuals(boolean muted) {
        UiButtons.updateSoftColors(
                muteButton,
                muted ? DANGER_BG : SOFT,
                muted ? DANGER_INK : PURPLE,
                muted ? DANGER_HOVER_BG : HOVER_SOFT_BG);
        String label = muted ? "배경음악 음소거 해제" : "배경음악 음소거";
        muteButton.setToolTipText(label);
        muteButton.getAccessibleContext().setAccessibleName(label);
        muteButton.repaint();
    }

    private JSlider createVolumeSlider() {
        JSlider slider = slider(0, 100, bgm.snapshot(null).volume(), "배경음악 볼륨", bgm::isMuted);
        slider.addChangeListener(e -> {
            if (!syncingUi) {
                bgm.setVolume(slider.getValue());
            }
        });
        return slider;
    }

    private static JButton createOwnerActionButton(String text, Color bg, Color fg, Color hover, Runnable action) {
        JButton control = UiButtons.softFlat(text, bg, fg, hover, action);
        control.setFont(font(10, true));
        control.setFocusable(false);
        control.setMargin(new Insets(4, 6, 4, 6));
        control.setPreferredSize(new Dimension(0, 28));
        return control;
    }

    private static String buildTrackTooltip(RoomBgmController.RoomBgmSnapshot snapshot) {
        if (snapshot.musicUrl() == null || snapshot.musicUrl().isBlank()) {
            return "현재 설정된 배경음악이 없어요.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(snapshot.displayTitle()).append('\n').append(snapshot.musicUrl());
        if (snapshot.notice() != null && !snapshot.notice().isBlank()) {
            sb.append("\n\n").append(snapshot.notice());
        }
        return sb.toString();
    }

    private static final class SpeakerIcon implements Icon {
        private final java.util.function.BooleanSupplier muted;

        SpeakerIcon(java.util.function.BooleanSupplier muted) {
            this.muted = muted;
        }

        @Override
        public int getIconWidth() {
            return 16;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }

        @Override
        public void paintIcon(Component c, Graphics source, int x, int y) {
            Graphics2D g = graphics(source);
            g.translate(x, y);
            g.setColor(c.getForeground());
            g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            Path2D cone = new Path2D.Float();
            cone.moveTo(2, 6);
            cone.lineTo(5, 6);
            cone.lineTo(9, 2.5);
            cone.lineTo(9, 13.5);
            cone.lineTo(5, 10);
            cone.lineTo(2, 10);
            cone.closePath();
            g.fill(cone);

            if (muted.getAsBoolean()) {
                g.drawLine(11, 5, 15, 11);
                g.drawLine(15, 5, 11, 11);
            } else {
                g.drawArc(10, 5, 3, 6, -55, 110);
                g.drawArc(11, 3, 5, 10, -55, 110);
            }
            g.dispose();
        }
    }
}
