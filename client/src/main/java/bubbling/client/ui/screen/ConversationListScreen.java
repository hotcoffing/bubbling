package bubbling.client.ui.screen;

import bubbling.client.ui.model.*;
import bubbling.client.ui.dialog.ActionDialog;
import bubbling.client.ui.dialog.UiErrors;
import bubbling.client.ui.style.TabStrip;
import javax.swing.*;
import java.awt.*;
import java.util.Comparator;
import java.util.function.Consumer;
import java.util.function.Function;
import static bubbling.client.ui.style.Styles.*;

// 참여 중인 대화 / 종료된 대화 목록 화면 (전체/진행 중/종료됨 필터, 미읽음 배지, 방 이동 / 삭제)
public final class ConversationListScreen extends JPanel {
    private static final int MIN_ROW_HEIGHT = 128;
    private static final int ROW_EXTRA_HEIGHT = 6;
    private static final int EXPIRY_CHECK_MS = 1000;
    private static final int ACTION_BUTTON_WIDTH = 112;
    private static final int ACTION_BUTTON_HEIGHT = 63;
    private static final int DELETE_BUTTON_WIDTH = 76;
    private static final Color DELETE_INK = color("c5667c");
    private static final Icon NOTIFICATION_BADGE = new Icon() {
        public int getIconWidth() { return 16; }
        public int getIconHeight() { return 16; }

        public void paintIcon(Component source, Graphics sourceGraphics, int x, int y) {
            Graphics2D g = graphics(sourceGraphics);
            g.setColor(BADGE_RED);
            g.fillOval(x, y, getIconWidth(), getIconHeight());
            g.setFont(font(11, true));
            FontMetrics metrics = g.getFontMetrics();
            g.setColor(Color.WHITE);
            g.drawString("!", x + (getIconWidth() - metrics.stringWidth("!")) / 2,
                    y + (getIconHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    };
    private final UiSession session;
    private final Consumer<RoomView> enter;
    private final Function<UiSession.Room, String> notificationDescription;
    private final JPanel rows = column();
    private final TabStrip<Filter> filterTabs;
    private final javax.swing.Timer expiryTimer;
    private Filter filter = Filter.ACTIVE;
    private String expirySignature = "";
    private enum Filter {
        ALL("전체"), ACTIVE("진행 중"), ENDED("종료됨");
        private final String label;
        Filter(String label) {
            this.label = label;
        }
        boolean includes(UiSession.Room room) {
            return switch (this) {
                case ALL -> true;
                case ACTIVE -> !room.ended;
                case ENDED -> room.ended;
            };
        }
    }

    public ConversationListScreen(UiData data, Consumer<RoomView> enter,
            Function<UiSession.Room, String> notificationDescription) {
        super(new BorderLayout());
        session = data.session();
        this.enter = enter;
        this.notificationDescription = notificationDescription;
        setBackground(BG);
        JPanel content = column();
        pad(content, 32);
        JPanel heading = panel(new BorderLayout());
        heading.add(title("나의 대화", 22));
        filterTabs = TabStrip.buttonTabs(FlowLayout.RIGHT, 5, 5, this::selectFilter);
        for (Filter value : Filter.values()) {
            filterTabs.add(value, value.label);
        }
        filterTabs.select(filter);
        heading.add(filterTabs.panel(), BorderLayout.EAST);
        append(content, heading, 22);
        append(content, rows, 0);
        add(scroll(content));
        expiryTimer = new javax.swing.Timer(EXPIRY_CHECK_MS, e -> {
            if (!expiryKey().equals(expirySignature)) {
                refresh();
            }
        });
        bindVisibilityLifecycle(this, () -> {
            refresh();
            expiryTimer.start();
        }, expiryTimer::stop);
        refresh();
    }

    public void onEnter() {
        selectFilter(Filter.ACTIVE);
    }

    private void selectFilter(Filter next) {
        filter = next;
        filterTabs.select(next);
        refresh();
    }

    // 필터 기준에 맞는 참여 방 목록 정렬(내 방 우선) 및 미확인 알림 배지 반영
    public void refresh() {
        expirySignature = expiryKey();
        rows.removeAll();
        var visibleRooms = session.rooms().stream()
                .filter(r -> r.listed && filter.includes(r))
                .sorted(Comparator.comparing((UiSession.Room r) -> !r.view.owner()))
                .toList();
        for (var r : visibleRooms) {
            append(rows, createRow(r), 10);
        }
        if (rows.getComponentCount() == 0) {
            append(rows, label("표시할 대화가 없어요.", 12, MUTED), 20);
        }
        rows.revalidate();
        rows.repaint();
    }

    private String expiryKey() {
        return session.rooms().stream()
                .filter(r -> r.listed)
                .map(r -> r.id + ":" + r.ended + ":" + session.expired(r))
                .toList()
                .toString();
    }

    private JPanel createRow(UiSession.Room r) {
        JPanel row = card(Color.WHITE, 28);
        row.setLayout(new BorderLayout(16, 0));
        pad(row, 18);
        JPanel copy = column();
        JPanel statusRow = panel(null);
        statusRow.setLayout(new BoxLayout(statusRow, BoxLayout.X_AXIS));
        if (r.view.owner()) {
            statusRow.add(ownerBadge());
            statusRow.add(Box.createHorizontalStrut(6));
        }
        String statusText = UiFormats.roomStatus(r.ended, session.expired(r));
        statusRow.add(label(statusText
                + (r.view.category() == null ? "" : " · " + r.view.category()), 11, PURPLE));
        statusRow.add(Box.createHorizontalGlue());
        append(copy, statusRow, 6);
        JLabel roomTitle = title(r.view.title(), 15);
        roomTitle.setToolTipText(r.view.title());
        String notification = notificationDescription.apply(r);
        JButton reaction = reactionButton(() -> session.react(r));
        updateReactionButton(reaction, r.reactionCount, session.canReact(r));
        JPanel titleRow = panel(null);
        titleRow.setLayout(new BoxLayout(titleRow, BoxLayout.X_AXIS));
        roomTitle.setMinimumSize(new Dimension(0, roomTitle.getPreferredSize().height));
        titleRow.add(roomTitle);
        if (notification != null) {
            JLabel badge = new JLabel(NOTIFICATION_BADGE);
            badge.setToolTipText(notification);
            badge.getAccessibleContext().setAccessibleName(notification);
            roomTitle.getAccessibleContext().setAccessibleDescription(notification);
            titleRow.add(Box.createHorizontalStrut(7));
            titleRow.add(badge);
        }
        titleRow.add(Box.createHorizontalStrut(4));
        titleRow.add(reaction);
        titleRow.add(Box.createHorizontalGlue());
        append(copy, titleRow, 6);
        append(copy, label((r.view.mode() == null ? "" : r.view.mode() + " · ") + r.people + " / " + r.view.capacity() + "명", 11, MUTED), 0);
        row.add(copy);
        JButton action = button(r.ended ? "기록 보기" : "대화로 이동", false,
                () -> UiErrors.perform(this, () -> enter.accept(r.view)));
        action.setEnabled(session.canOpen(r));
        Dimension actionSize = new Dimension(ACTION_BUTTON_WIDTH, ACTION_BUTTON_HEIGHT);
        action.setPreferredSize(actionSize);
        action.setMinimumSize(actionSize);
        action.setMaximumSize(actionSize);
        JPanel actionRow = panel(null);
        actionRow.setLayout(new BoxLayout(actionRow, BoxLayout.X_AXIS));
        actionRow.add(action);
        if (r.view.owner()) {
            JButton delete = button("삭제", false, () -> {
                if (ActionDialog.confirm(this, "비눗방울을 삭제할까요?", "삭제")) {
                    UiErrors.perform(this, () -> {
                        session.remove(r);
                        refresh();
                    });
                }
            });
            delete.setForeground(DELETE_INK);
            delete.setEnabled(!r.deleted);
            Dimension deleteSize = new Dimension(DELETE_BUTTON_WIDTH, ACTION_BUTTON_HEIGHT);
            delete.setPreferredSize(deleteSize);
            delete.setMinimumSize(deleteSize);
            delete.setMaximumSize(deleteSize);
            actionRow.add(Box.createHorizontalStrut(8));
            actionRow.add(delete);
        }
        JPanel eastSlot = panel(new GridBagLayout());
        eastSlot.add(actionRow);
        row.add(eastSlot, BorderLayout.EAST);
        int rowHeight = Math.max(MIN_ROW_HEIGHT, row.getPreferredSize().height + ROW_EXTRA_HEIGHT);
        row.setPreferredSize(new Dimension(0, rowHeight));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, rowHeight));
        return row;
    }

    private static JLabel ownerBadge() {
        return pillBadge("내 비눗방울", PURPLE, Color.WHITE, 9, true, 12, new Insets(2, 7, 2, 7));
    }

    @Override
    public void removeNotify() {
        expiryTimer.stop();
        super.removeNotify();
    }
}
