package bubbling.client.ui.dialog;

import bubbling.client.audio.BgmTitleResolver;
import bubbling.client.audio.RoomBgmController;
import bubbling.client.ui.model.UiSession;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;

import static bubbling.client.ui.style.Styles.*;

// 방장 전용 채팅방 배경음악 설정 및 자동 재생 대기열 관리 모달
public final class BgmManageDialog extends JDialog {
    private static final int DIALOG_WIDTH = 500;
    private static final int DIALOG_HEIGHT = 600;
    private static final Color FIELD_LABEL = color("575164");
    private static final Color QUEUE_ROW_BG = color("faf8ff");

    private final UiSession.Room room;
    private final RoomBgmController bgm;
    private final JLabel currentTrackLabel = title("재생 중인 음악 없음", 13);
    private final JLabel currentUrlLabel = label("설정된 외부 링크가 없어요.", 10, MUTED);
    private final JTextField urlField = input("https://www.youtube.com/watch?v=...");
    private final JLabel statusLabel = label(" ", 10, DANGER_INK);
    private final JLabel queueHeading = title("다음 재생 대기열 (0곡)", 11);
    private final JButton clearQueueButton;
    private final JPanel queueList = column();
    private final Runnable syncListener = this::refreshView;

    public static void show(Component source, UiSession.Room room, RoomBgmController bgm) {
        if (room == null || bgm == null) return;
        new BgmManageDialog(ModalStyle.resolveOwner(source), room, bgm).setVisible(true);
    }

    public BgmManageDialog(Window owner, UiSession.Room room, RoomBgmController bgm) {
        super(owner, "배경음악 설정", ModalityType.APPLICATION_MODAL);
        this.room = room;
        this.bgm = bgm;

        JPanel content = panel(new BorderLayout(0, 8));
        JPanel topForm = column();

        JPanel currentCard = card(SOFT, 14, false);
        currentCard.setLayout(new BorderLayout(0, 4));
        pad(currentCard, 12);
        currentCard.add(label("현재 방 배경음악", 10, SUBTLE), BorderLayout.NORTH);
        JPanel currentMeta = column();
        currentTrackLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        currentUrlLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        currentMeta.add(currentTrackLabel);
        currentMeta.add(Box.createVerticalStrut(2));
        currentMeta.add(currentUrlLabel);
        currentCard.add(currentMeta, BorderLayout.CENTER);
        currentCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        currentCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, currentCard.getPreferredSize().height + 16));
        append(topForm, currentCard, 12);

        JLabel urlCaption = label("외부 링크 (URL)", 10, FIELD_LABEL);
        urlCaption.setFont(font(10, true));
        urlCaption.setLabelFor(urlField);
        ModalStyle.styleInput(urlField, 11);
        urlField.getAccessibleContext().setAccessibleName("배경음악 외부 링크");
        urlField.addActionListener(e -> changeImmediately());
        append(topForm, urlCaption, 6);
        append(topForm, urlField, 5);
        statusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        append(topForm, statusLabel, 10);

        JPanel queueHeader = panel(new BorderLayout(8, 0));
        queueHeading.setForeground(FIELD_LABEL);
        queueHeader.add(queueHeading, BorderLayout.WEST);
        clearQueueButton = button("비우기", false, () -> {
            bgm.clearQueuedMusic(room);
            showNotice("대기열을 비웠어요.", false);
            refreshView();
        });
        clearQueueButton.setFont(font(10, true));
        clearQueueButton.setMargin(new Insets(4, 10, 4, 10));
        queueHeader.add(clearQueueButton, BorderLayout.EAST);
        queueHeader.setAlignmentX(Component.LEFT_ALIGNMENT);
        queueHeader.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        topForm.add(queueHeader);
        content.add(topForm, BorderLayout.NORTH);

        queueList.setOpaque(true);
        queueList.setBackground(Color.WHITE);
        queueList.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JScrollPane queueScroll = ModalStyle.scrollContent(queueList);
        queueScroll.setBorder(BorderFactory.createLineBorder(LINE, 1, true));
        queueScroll.setPreferredSize(new Dimension(0, 196));
        content.add(queueScroll, BorderLayout.CENTER);

        JLabel queueNote = label("현재 곡이 끝나면 대기열의 다음 링크가 서버로 자동 전송돼요. (반복 재생 없음)", 10, MUTED);
        content.add(queueNote, BorderLayout.SOUTH);

        JPanel actions = ModalStyle.footerActions(8,
                ModalStyle.action("닫기", false, this::dispose),
                ModalStyle.action("대기열 추가", false, this::enqueueUrl),
                ModalStyle.action("바로 변경", true, this::changeImmediately));

        ModalStyle.mount(this, getTitle(),
                "유튜브 등 외부 링크를 입력하면 채팅방 모두에게 배경음악이 재생돼요.",
                14, content, actions, DIALOG_WIDTH, DIALOG_HEIGHT, true);

        bgm.addListener(syncListener);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                bgm.removeListener(syncListener);
            }
        });
        refreshView();
    }

    // 입력 URL 검증 후 현재 재생 곡을 즉시 교체하고 서버로 전파
    private void changeImmediately() {
        try {
            String normalized = UiSession.normalizeMusicUrl(urlField.getText());
            if (normalized == null) {
                throw new IllegalArgumentException("재생할 외부 링크를 입력해 주세요. 종료하려면 '배경음악 종료' 버튼을 눌러 주세요.");
            }
            bgm.changeRoomMusic(room, normalized);
            dispose();
        } catch (IllegalArgumentException | IllegalStateException e) {
            showNotice(e.getMessage(), true);
        }
    }

    // 대기열 추가 : 재생 중인 곡이 없으면 바로 시작, 재생 중이면 대기열 끝에 예약
    private void enqueueUrl() {
        try {
            String raw = urlField.getText();
            String normalized = UiSession.normalizeMusicUrl(raw);
            if (normalized == null) {
                throw new IllegalArgumentException("대기열에 추가할 외부 링크를 입력해 주세요.");
            }
            boolean startsImmediately = (room.musicUrl == null || room.musicUrl.isBlank()) && !room.musicStartPending;
            bgm.enqueueRoomMusic(room, normalized);
            urlField.setText("");
            showNotice(startsImmediately
                    ? "바로 재생을 시작했어요. 다음 곡 링크를 계속 추가할 수 있어요."
                    : "대기열에 추가했어요.", false);
            refreshView();
        } catch (IllegalArgumentException | IllegalStateException e) {
            showNotice(e.getMessage(), true);
        }
    }

    private void showNotice(String text, boolean error) {
        statusLabel.setForeground(error ? DANGER_INK : PURPLE);
        statusLabel.setText(text == null || text.isBlank() ? " " : text);
    }

    // RoomBgmController 상태에 맞춰 현재 곡 정보와 예약 대기열 목록 UI 동기화
    private void refreshView() {
        RoomBgmController.RoomBgmSnapshot snapshot = bgm.snapshot(room);
        currentTrackLabel.setText(snapshot.displayTitle());
        if (snapshot.musicUrl() != null && !snapshot.musicUrl().isBlank()) {
            currentUrlLabel.setText(truncate(snapshot.musicUrl(), 58));
            currentUrlLabel.setToolTipText(snapshot.musicUrl());
        } else {
            currentUrlLabel.setText("설정된 외부 링크가 없어요.");
            currentUrlLabel.setToolTipText(null);
        }

        List<String> queue = snapshot.queue();
        queueHeading.setText("다음 재생 대기열 (" + queue.size() + "곡)");
        clearQueueButton.setEnabled(!queue.isEmpty() && snapshot.canControl());

        queueList.removeAll();
        if (queue.isEmpty()) {
            JPanel emptyRow = panel(new BorderLayout());
            pad(emptyRow, 12);
            emptyRow.add(label("대기열이 비어 있어요. '대기열 추가' 버튼으로 다음 곡을 예약할 수 있어요.", 10, MUTED),
                    BorderLayout.CENTER);
            queueList.add(emptyRow);
        } else {
            for (int i = 0; i < queue.size(); i++) {
                int idx = i;
                String itemUrl = queue.get(i);
                JPanel row = card(QUEUE_ROW_BG, 10, true);
                row.setLayout(new BorderLayout(8, 0));
                row.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 8));

                JLabel entry = label((i + 1) + ". " + BgmTitleResolver.fallbackLabel(itemUrl), 11, INK);
                entry.setToolTipText(itemUrl);
                row.add(entry, BorderLayout.CENTER);

                JButton remove = button("삭제", false, () -> {
                    bgm.removeQueuedMusic(room, idx);
                    refreshView();
                });
                remove.setFont(font(9, true));
                remove.setMargin(new Insets(2, 8, 2, 8));
                row.add(remove, BorderLayout.EAST);

                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(36, row.getPreferredSize().height)));
                row.setAlignmentX(Component.LEFT_ALIGNMENT);
                queueList.add(row);
                if (i + 1 < queue.size()) {
                    queueList.add(Box.createVerticalStrut(6));
                }
            }
        }
        queueList.revalidate();
        queueList.repaint();
    }

    private static String truncate(String text, int max) {
        if (text.length() <= max) return text;
        return text.substring(0, max - 1) + "…";
    }
}
