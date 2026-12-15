package bubbling.client.ui.style;

import com.formdev.flatlaf.ui.FlatPasswordFieldUI;

import javax.swing.*;
import javax.swing.plaf.basic.BasicSliderUI;
import javax.swing.text.Element;
import javax.swing.text.PasswordView;
import javax.swing.text.View;
import java.awt.*;
import java.util.List;
import java.util.function.BooleanSupplier;

// 클라이언트 전역 색상 토큰 및 공통 Swing UI 컴포넌트 / 레이아웃 헬퍼 팩토리
public final class Styles {
    public static final Color BG = color("faf9fe"), INK = color("29263a"), MUTED = color("aaa5b5"), PURPLE = color("7952de"),
            LINE = color("ebe8f4"), SOFT = color("f2efff"), SUBTLE = color("736b80"), COPY = color("625b70"),
            SURFACE = color("fbfafd"), DANGER_BG = color("fff0f4"), DANGER_INK = color("a44660"),
            DANGER_HOVER_BG = color("f9dce5"), BADGE_RED = color("c93d60"), ACTIVE_BG = color("e7f9f3"),
            ACTIVE_DOT = color("52d4aa"), GOLD_BG = color("fff4d6"), GOLD_INK = color("b47b00"),
            SILVER_BG = color("eff2f8"), SILVER_INK = color("59637a"), BRONZE_BG = color("fceee3"),
            BRONZE_INK = color("9e5a28");
    private static final Color SLIDER_TRACK_IDLE = color("e4def2");

    private Styles() {
    }

    public static void install() {
        UIManager.put("TextComponent.arc", 22);
        UIManager.put("Component.arc", 18);
        UIManager.put("Component.focusColor", SOFT);
        UIManager.put("defaultFont", font(11, false));
    }

    public static Color color(String hex) {
        return new Color(Integer.parseInt(hex, 16));
    }

    public static Font font(int size, boolean bold) {
        return UiFonts.body(size, bold);
    }

    public static Graphics2D graphics(Graphics source) {
        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    // 라벨 / 패널 / 여백 / 버튼 / 슬라이더 등 공통 UI 컴포넌트 생성 헬퍼 묶음
    public static JLabel label(String text, int size, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font(size, false));
        l.setForeground(color);
        return l;
    }

    public static JLabel title(String text, int size) {
        JLabel l = label(text, size, INK);
        l.setFont(font(size, true));
        return l;
    }

    public static JPanel panel(LayoutManager layout) {
        JPanel p = new JPanel(layout);
        p.setOpaque(false);
        return p;
    }

    public static void pad(JComponent c, int n) {
        c.setBorder(BorderFactory.createEmptyBorder(n, n, n, n));
    }

    public static JPanel column() {
        JPanel p = panel(null);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        return p;
    }

    public static void append(JPanel p, JComponent c, int gap) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(c);
        p.add(Box.createVerticalStrut(gap));
    }

    public static JButton button(String text, boolean primary, Runnable action) {
        return UiButtons.button(text, primary, action);
    }

    public static JButton refreshButton(Runnable action) {
        return UiButtons.refresh(action);
    }

    public static JButton closeButton(String tooltip, Runnable action) {
        return UiButtons.close(tooltip, action);
    }

    public static JButton reactionButton(Runnable action) {
        return UiButtons.reaction(action);
    }

    public static void updateReactionButton(JButton button, int count, boolean enabled) {
        UiButtons.updateReaction(button, count, enabled);
    }

    public static JButton pending(String text) {
        return UiButtons.pending(text);
    }

    public static void removeButtonOutline(JButton button) {
        UiButtons.removeOutline(button);
    }

    public static JButton categoryTab(String text, Runnable action) {
        return UiButtons.categoryTab(text, action);
    }

    public static void selectCategoryTab(JButton tab, boolean selected) {
        UiButtons.selectCategoryTab(tab, selected);
    }

    public static JSlider slider(int min, int max, int value, String accessibleName, BooleanSupplier muted) {
        JSlider slider = new JSlider(min, max, value);
        slider.setOpaque(false);
        slider.setFocusable(false);
        slider.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        slider.setPreferredSize(new Dimension(0, 20));
        if (accessibleName != null && !accessibleName.isBlank()) {
            slider.getAccessibleContext().setAccessibleName(accessibleName);
        }
        slider.setUI(new RoundedSliderUI(slider, muted != null ? muted : () -> false));
        return slider;
    }

    private static final class RoundedSliderUI extends BasicSliderUI {
        private final BooleanSupplier muted;

        RoundedSliderUI(JSlider slider, BooleanSupplier muted) {
            super(slider);
            this.muted = muted;
        }

        @Override
        public void paintTrack(Graphics source) {
            Graphics2D g = graphics(source);
            Rectangle t = trackRect;
            int trackY = t.y + (t.height - 5) / 2;
            g.setColor(SLIDER_TRACK_IDLE);
            g.fillRoundRect(t.x, trackY, t.width, 5, 5, 5);
            int fillWidth = Math.max(0, thumbRect.x + thumbRect.width / 2 - t.x);
            g.setColor(muted.getAsBoolean() ? MUTED : PURPLE);
            g.fillRoundRect(t.x, trackY, Math.min(t.width, fillWidth), 5, 5, 5);
            g.dispose();
        }

        @Override
        public void paintThumb(Graphics source) {
            Graphics2D g = graphics(source);
            int size = 13;
            int x = thumbRect.x + (thumbRect.width - size) / 2;
            int y = thumbRect.y + (thumbRect.height - size) / 2;
            g.setColor(Color.WHITE);
            g.fillOval(x - 1, y - 1, size + 2, size + 2);
            g.setColor(muted.getAsBoolean() ? MUTED : PURPLE);
            g.fillOval(x, y, size, size);
            g.dispose();
        }

        @Override
        public void paintFocus(Graphics g) {
            // Keep clean rounded aesthetic without focus ring.
        }

        @Override
        protected Dimension getThumbSize() {
            return new Dimension(15, 15);
        }
    }

    public static JPanel labeledField(String caption, int captionSize, Color captionColor,
                                      boolean captionBold, String hint, JComponent input, int labelGap) {
        JPanel field = column();
        JLabel name = label(caption, captionSize, captionColor);
        name.setFont(font(captionSize, captionBold));
        name.setLabelFor(input);
        if (hint == null || hint.isBlank()) {
            append(field, name, labelGap);
        } else {
            FlowLayout layout = new FlowLayout(FlowLayout.LEFT, 0, 0);
            layout.setAlignOnBaseline(true);
            JPanel labelRow = panel(layout);
            labelRow.add(name);
            labelRow.add(Box.createHorizontalStrut(8));
            labelRow.add(label(hint, 10, MUTED));
            labelRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, labelRow.getPreferredSize().height));
            append(field, labelRow, labelGap);
        }
        append(field, input, 0);
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, field.getPreferredSize().height));
        return field;
    }

    public static JLabel pillBadge(String text, Color bg, Color fg, int fontSize, boolean bold,
                                   int arc, Insets padding) {
        return pillBadge(text, bg, fg, fontSize, bold, arc, padding, false);
    }

    public static JLabel pillBadge(String text, Color bg, Color fg, int fontSize, boolean bold,
                                   int arc, Insets padding, boolean outline) {
        JLabel badge = new JLabel(text, SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics source) {
                Graphics2D g = graphics(source);
                g.setColor(bg);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
                if (outline) {
                    g.setColor(LINE);
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                }
                g.dispose();
                super.paintComponent(source);
            }
        };
        badge.setFont(font(fontSize, bold));
        badge.setForeground(fg);
        if (padding != null) {
            badge.setBorder(BorderFactory.createEmptyBorder(padding.top, padding.left, padding.bottom, padding.right));
        }
        return badge;
    }

    public static JPanel rankBadge(int rank, String text, Color fallbackBg, int fontSize,
                                   int radius, Insets padding, Dimension fixedSize) {
        Color bg = rank == 1 ? GOLD_BG : rank == 2 ? SILVER_BG : rank == 3 ? BRONZE_BG : fallbackBg;
        Color fg = rank == 1 ? GOLD_INK : rank == 2 ? SILVER_INK : rank == 3 ? BRONZE_INK : SUBTLE;
        JPanel badge = card(bg, radius, false);
        badge.setLayout(new BorderLayout());
        if (padding != null) {
            badge.setBorder(BorderFactory.createEmptyBorder(padding.top, padding.left, padding.bottom, padding.right));
        }
        if (fixedSize != null) {
            badge.setPreferredSize(fixedSize);
        }
        JLabel label = title(text, fontSize);
        label.setForeground(fg);
        label.setHorizontalAlignment(SwingConstants.CENTER);
        badge.add(label, BorderLayout.CENTER);
        return badge;
    }

    public static JPanel placeholderCard(String message, Color bg, Color fg, int radius,
                                         int height, Icon icon, boolean centered) {
        JPanel cardPanel = card(bg, radius);
        cardPanel.setLayout(icon != null ? new GridBagLayout() : new BorderLayout());
        if (icon == null) {
            pad(cardPanel, height > 0 ? 24 : 18);
        }
        JLabel caption = label(message, 12, fg);
        if (icon != null) {
            caption.setIcon(icon);
            caption.setIconTextGap(10);
        }
        if (centered) {
            caption.setHorizontalAlignment(SwingConstants.CENTER);
        }
        if (icon != null) {
            cardPanel.add(caption);
        } else {
            cardPanel.add(caption, BorderLayout.CENTER);
        }
        cardPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (height > 0) {
            cardPanel.setPreferredSize(new Dimension(0, height));
            cardPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        } else {
            cardPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, cardPanel.getPreferredSize().height));
        }
        return cardPanel;
    }

    // 화면/컴포넌트 표시 여부에 맞춰 타이머 시작 / 정지 등을 연결하는 가시성 라이프사이클 훅
    public static void bindVisibilityLifecycle(JComponent component, Runnable onShow, Runnable onHide) {
        boolean[] wasShowing = {component.isShowing()};
        component.addHierarchyListener(event -> {
            boolean showing = component.isShowing();
            if (showing == wasShowing[0]) {
                return;
            }
            wasShowing[0] = showing;
            if (showing) {
                if (onShow != null) onShow.run();
            } else {
                if (onHide != null) onHide.run();
            }
        });
    }

    public static Icon penIcon() {
        return UiIcons.penIcon();
    }

    public static Icon icon(String name) {
        return UiIcons.icon(name);
    }

    // 커스텀 입력 필드, 마스킹 폭 보정 비밀번호 입력창, 스크롤 / 둥근 카드 래퍼 생성
    public static JTextField input(String hint) {
        JTextField f = new JTextField();
        f.putClientProperty("JTextField.placeholderText", hint);
        f.setFont(font(10, false));
        f.setPreferredSize(new Dimension(200, 42));
        f.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        return f;
    }

    public static JPasswordField passwordInput(String hint) {
        JPasswordField password = new JPasswordField();
        password.setUI(new FlatPasswordFieldUI() {
            @Override
            public View create(Element element) {
                return new PasswordView(element) {
                    @Override
                    protected int drawEchoCharacter(Graphics graphics, int x, int y, char mask) {
                        super.drawEchoCharacter(graphics, x, y, mask);
                        // Use the same character advance as Swing's caret and selection.
                        return x + password.getFontMetrics(password.getFont()).charWidth(mask);
                    }
                };
            }
        });
        password.setFont(font(12, false));
        password.setPreferredSize(new Dimension(200, 42));
        password.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        password.putClientProperty("JTextField.placeholderText", hint);
        return password;
    }

    public static JScrollPane scroll(JComponent c) {
        JScrollPane s = new JScrollPane(new ScrollBody(c));
        s.setBorder(null);
        s.getViewport().setBackground(BG);
        s.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        s.getVerticalScrollBar().setUnitIncrement(20);
        return s;
    }

    private static final class ScrollBody extends JPanel implements Scrollable {
        ScrollBody(JComponent child) {
            super(new BorderLayout());
            setOpaque(false);
            add(child, BorderLayout.NORTH);
        }

        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) {
            return 20;
        }

        public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
            return Math.max(20, r.height - 20);
        }

        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    public static JPanel card(Color color, int radius) {
        return card(color, radius, true);
    }

    public static JPanel card(Color color, int radius, boolean outline) {
        return new JPanel() {
            {
                setOpaque(false);
            }

            @Override
            protected void paintComponent(Graphics source) {
                Graphics2D g = graphics(source);
                g.setColor(color);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
                if (outline) {
                    g.setColor(LINE);
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
                }
                g.dispose();
            }
        };
    }

    public static void text(Graphics2D g, String text, int x, int y, int size, Color c, boolean bold) {
        g.setFont(font(size, bold));
        g.setColor(c);
        g.drawString(text, x, y);
    }

    public static void centered(Graphics2D g, String text, int x, int y, int size, Color c) {
        g.setFont(font(size, false));
        g.setColor(c);
        g.drawString(text, x - g.getFontMetrics().stringWidth(text) / 2, y);
    }

    public static void paintStatusDot(Graphics source, int size, int innerOffset, int innerSize, boolean active) {
        UiIcons.paintStatusDot(source, size, innerOffset, innerSize, active);
    }

    public static void logo(Graphics2D g, int x, int y, Color c, int size) {
        UiIcons.logo(g, x, y, c, size);
    }

    public static List<Image> appIcons() {
        return UiIcons.appIcons();
    }
}
