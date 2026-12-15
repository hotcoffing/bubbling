package bubbling.client.ui.drawing;

import bubbling.client.ui.model.MessageText;
import bubbling.client.ui.model.UiSession;
import bubbling.client.ui.style.UiFonts;
import javax.swing.*;
import java.awt.*;
import java.util.List;
import static bubbling.client.ui.style.Styles.*;

// 홈 화면의 개별 비눗방울 버튼 (원형 히트 판정, 카테고리 / 제목 / 인원수 / 내 방 / 비밀방 렌더링)
public final class BubbleButton extends JButton {
    private static final Font TITLE_FONT = UiFonts.bodyAtSize(14.3f, 600);
    private static final Font LABEL_FONT = UiFonts.bodyAtSize(10.4f, 400);
    private static final Font OWNER_FONT = UiFonts.bodyAtSize(9.1f, 700);
    private static final Color PILL_BG = new Color(255, 255, 255, 107), PILL_INK = new Color(78, 66, 103, 184),
            TITLE_INK = color("4e4860"), COUNT_INK = new Color(77, 67, 98, 166),
            OWNER_PILL_BG = color("7952dc"), LOCK_BG = new Color(255, 255, 255, 191), LOCK_INK = color("6d51b9");
    private final UiSession.Room room;
    private double[] position;
    private double[] velocity;
    public BubbleButton(UiSession.Room room) {
        super(room.view.title());
        this.room = room;
        putClientProperty("room", room);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(room.view.title());
    }

    public UiSession.Room room() {
        return room;
    }

    public double[] position() {
        Object stored = getClientProperty("position");
        if (stored instanceof double[] array && array != position) {
            position = array;
        }
        return position;
    }

    public void setPosition(double[] position) {
        this.position = position;
        putClientProperty("position", position);
    }

    public double[] velocity() {
        Object stored = getClientProperty("velocity");
        if (stored instanceof double[] array && array != velocity) {
            velocity = array;
        }
        return velocity;
    }

    public void setVelocity(double[] velocity) {
        this.velocity = velocity;
        putClientProperty("velocity", velocity);
    }

    @Override
    public String getToolTipText() {
        return room == null ? super.getToolTipText() : room.view.title();
    }

    // 사각형 경계 대신 실제 비눗방울 원 영역 내부만 클릭 / 호버 판정
    @Override
    public boolean contains(int x, int y) {
        int s = room.bubbleDiameter();
        return new java.awt.geom.Ellipse2D.Double(BubbleGeometry.SHADOW_PADDING, BubbleGeometry.SHADOW_PADDING, s,
                s).contains(x, y);
    }

    @Override
    protected void paintComponent(Graphics source) {
        Graphics2D g = graphics(source);
        int s = room.bubbleDiameter(), o = BubbleGeometry.SHADOW_PADDING, cx = o + s / 2;
        BubbleArt.paint(g, o, o, s, room.view.tint(), getModel().isRollover() || isSelected() || hasFocus());
        g.setFont(TITLE_FONT);
        FontMetrics fm = g.getFontMetrics();
        int width = s - 40;
        int my = o + (int) (s * .87);
        FontMetrics labelMetrics = g.getFontMetrics(LABEL_FONT);
        int contentTop = o + (int) (s * .27);
        int contentBottom = my - labelMetrics.getAscent() - 5;
        int categoryHeight = labelMetrics.getHeight() + 5;
        int lineHeight = fm.getHeight();
        int maxLines = Math.max(1, (contentBottom - contentTop - categoryHeight - 5) / lineHeight);
        String titleText = room.view.title();
        var lines = titleText.isEmpty() ? List.<String>of()
                : MessageText.wrapWithEllipsis(titleText, fm::stringWidth, width, maxLines);
        int groupHeight = categoryHeight + 5 + lines.size() * lineHeight;
        int top = contentTop + (contentBottom - contentTop - groupHeight) / 2;
        pill(g, room.view.category(), cx, top, LABEL_FONT, PILL_BG, PILL_INK);
        g.setFont(TITLE_FONT);
        g.setColor(TITLE_INK);
        int baseline = top + categoryHeight + 5 + fm.getAscent();
        for (String text : lines) {
            g.drawString(text, cx - g.getFontMetrics().stringWidth(text) / 2, baseline);
            baseline += lineHeight;
        }
        g.setColor(COUNT_INK);
        g.setFont(LABEL_FONT);
        String count = room.people + "/" + room.view.capacity();
        int tw = g.getFontMetrics().stringWidth(count), start = cx - (tw + 17) / 2;
        g.setStroke(new BasicStroke(.8f));
        g.drawOval(start + 2, my - 8, 4, 4);
        g.drawArc(start, my - 3, 8, 7, 0, 180);
        g.drawArc(start + 7, my - 3, 5, 6, 0, 100);
        g.drawString(count, start + 15, my);
        if (room.view.owner()) {
            String ownerLabel = "내 비눗방울";
            int ownerWidth = g.getFontMetrics(OWNER_FONT).stringWidth(ownerLabel) + 14;
            pill(g, ownerLabel, o + (int) (s * .16) + ownerWidth / 2, o + (int) (s * .14),
                    OWNER_FONT, OWNER_PILL_BG, Color.WHITE);
        }
        if (room.view.privateRoom()) {
            int x = o + (int) (s * .84) - 22, y = o + (int) (s * .17);
            g.setColor(LOCK_BG);
            g.fillOval(x, y, 22, 22);
            g.setColor(LOCK_INK);
            g.setStroke(new BasicStroke(1));
            g.drawRoundRect(x + 7, y + 10, 8, 7, 2, 2);
            g.drawArc(x + 9, y + 5, 4, 8, 0, 180);
            g.fillOval(x + 10, y + 12, 2, 2);
        }
        g.dispose();
    }

    private static void pill(Graphics2D g, String text, int cx, int y, Font font, Color fill, Color ink) {
        g.setFont(font);
        FontMetrics metrics = g.getFontMetrics();
        int width = metrics.stringWidth(text) + 14, height = metrics.getHeight() + 5;
        g.setColor(fill);
        g.fillRoundRect(cx - width / 2, y, width, height, 8, 8);
        g.setColor(ink);
        g.drawString(text, cx - width / 2 + 7, y + metrics.getAscent() + 2);
    }
}
