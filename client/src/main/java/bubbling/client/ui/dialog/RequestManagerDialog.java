package bubbling.client.ui.dialog;

import bubbling.client.ui.model.*;
import bubbling.common.enums.ChatRequestStatus;
import javax.swing.*;
import java.awt.*;
import static bubbling.client.ui.style.Styles.*;

// 방장이 비공개방에 도착한 참여 요청 목록을 확인하고 승인 / 거절 처리하는 모달
public final class RequestManagerDialog extends JDialog {
    private static final int REFRESH_INTERVAL_MS = 500;
    private static final Color EMPTY_BG = color("f8f5fe"), PENDING_INK = color("7052b6"),
            ACCEPTED_INK = color("38765e"), ACCEPTED_BG = color("eaf7f0"), CANCELLED_BG = color("f1eef4");
    private final javax.swing.Timer timer = new javax.swing.Timer(REFRESH_INTERVAL_MS, e -> refresh());
    private String signature = "";
    private final UiSession session;
    private final JPanel rows = column();
    private final Runnable changed;
    public RequestManagerDialog(Window owner, UiSession session, Runnable changed) {
        super(owner, "참여 요청 관리", ModalityType.APPLICATION_MODAL);
        this.session = session;
        this.changed = changed;
        JPanel footer = ModalStyle.footerActions(0, ModalStyle.action("닫기", false, this::dispose));
        ModalStyle.mount(this, getTitle(), "내 비눗방울에 도착한 요청을 확인하고 응답할 수 있어요.",
                16, ModalStyle.scrollContent(rows), footer, 620, 480, false);
        refresh();
        addWindowListener(new java.awt.event.WindowAdapter() {
            public void windowOpened(java.awt.event.WindowEvent e) {
                timer.start();
            }
            public void windowClosed(java.awt.event.WindowEvent e) {
                timer.stop();
            }
        });
    }

    // 500ms 주기로 대기 요청 목록 변화를 비교해 변경 시에만 카드 목록 재렌더링
    private void refresh() {
        var incoming = session.requests().stream()
                .filter(q -> q.incoming && q.status != ChatRequestStatus.ACCEPTED)
                .toList();
        String key = incoming.stream().map(q -> q.id + ":" + q.status + ":" + roomTitle(q)
                + ":" + canAccept(q)).toList().toString();
        if (key.equals(signature)) {
            return;
        }
        signature = key;
        rows.removeAll();
        for (var q : incoming) {
            append(rows, requestCard(q), 10);
        }
        if (incoming.isEmpty()) {
            append(rows, placeholderCard("받은 참여 요청이 없어요.", EMPTY_BG, SUBTLE, 24, 114, icon("chat"), true), 0);
        }
        rows.revalidate();
        rows.repaint();
    }

    private JPanel requestCard(UiSession.Request request) {
        JPanel row = card(SURFACE, 24);
        row.setLayout(new BorderLayout(12, 0));
        row.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE, 1, true),
                BorderFactory.createEmptyBorder(12, 12, 12, 12)));
        JPanel avatar = card(SOFT, 16);
        avatar.setLayout(new GridBagLayout());
        avatar.setPreferredSize(new Dimension(42, 42));
        avatar.add(new JLabel(icon("user")));
        row.add(avatar, BorderLayout.WEST);

        JPanel text = panel(new GridLayout(2, 1, 0, 4));
        JLabel name = title(request.name, 12);
        name.setToolTipText(request.name);
        text.add(name);
        JLabel room = label(roomTitle(request), 10, SUBTLE);
        room.setToolTipText(room.getText());
        text.add(room);
        row.add(text, BorderLayout.CENTER);

        JPanel actions = panel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        Color statusFg = switch (request.status) {
            case PENDING -> PENDING_INK;
            case ACCEPTED -> ACCEPTED_INK;
            case REJECTED -> DANGER_INK;
            case CANCELLED -> SUBTLE;
        };
        Color statusBg = switch (request.status) {
            case PENDING -> SOFT;
            case ACCEPTED -> ACCEPTED_BG;
            case REJECTED -> DANGER_BG;
            case CANCELLED -> CANCELLED_BG;
        };
        actions.add(pillBadge(status(request.status), statusBg, statusFg, 10, false, 18,
                new Insets(7, 8, 7, 8), true));
        JButton reject = ModalStyle.danger("거절", () -> decide(request, false));
        JButton accept = ModalStyle.action("승인", true, () -> decide(request, true));
        reject.setPreferredSize(new Dimension(62, 34));
        accept.setPreferredSize(new Dimension(62, 34));
        boolean pending = request.status == ChatRequestStatus.PENDING;
        reject.setEnabled(pending);
        accept.setEnabled(pending && canAccept(request));
        actions.add(reject);
        actions.add(accept);
        row.add(actions, BorderLayout.EAST);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    // 승인 또는 거절 결정 전송 후 부모 화면과 요청 목록 즉시 갱신
    private void decide(UiSession.Request request, boolean accept) {
        UiErrors.perform(this, () -> {
            session.decide(request, accept);
            changed.run();
            refresh();
        });
    }

    private String roomTitle(UiSession.Request request) {
        UiSession.Room room = session.room(request.roomId);
        return room == null ? "비눗방울 참여 요청" : room.view.title();
    }

    private boolean canAccept(UiSession.Request request) {
        UiSession.Room room = session.room(request.roomId);
        return room != null && !session.hidden(room);
    }

    private String status(ChatRequestStatus value) {
        return switch (value) {
            case PENDING -> "응답 대기";
            case ACCEPTED -> "승인됨";
            case REJECTED -> "거절됨";
            case CANCELLED -> "취소됨";
        };
    }
}
