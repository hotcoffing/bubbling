package bubbling.client.ui.style;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.Timer;
import javax.swing.plaf.basic.BasicButtonUI;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import static bubbling.client.ui.style.Styles.*;

// 기본 / 그라데이션 / 플랫 / 플로팅 / 새로고침 / 공감 / 카테고리 탭 버튼 공통 팩토리
public final class UiButtons {
    private static final Color DISABLED_FILL = color("e8e5ed");
    private static final Color CATEGORY_HOVER_BG = color("eee9ff");
    private static final Color TRANSPARENT = new Color(0, 0, 0, 0);
    private static final Color GRADIENT_START = color("8254f6");
    private static final Color GRADIENT_END = color("6740dc");
    private static final Color CLOSE_BG = color("f6f4f9");
    private static final Color CLOSE_INK = color("9e99aa");
    private static final Color CATEGORY_ACTIVE_INK = color("6540d8");
    private static final Color CATEGORY_IDLE_INK = color("777388");
    private static final Color REFRESH_HOVER_BG = color("e8e0ff");
    private static final int REFRESH_FLASH_MS = 130;

    private enum Style {
        PRIMARY(true, false, false, false, false, 20),
        SECONDARY(false, false, false, false, false, 20),
        GRADIENT(true, false, false, true, false, 20),
        FLOATING(true, false, false, true, false, 48),
        FLAT(false, true, false, false, false, 36),
        SOFT_FLAT(false, true, true, false, false, 36),
        SOFT_OUTLINED(false, false, true, false, false, 20),
        CATEGORY_TAB(false, true, false, false, true, 36);

        final boolean primary;
        final boolean flat;
        final boolean soft;
        final boolean gradient;
        final boolean category;
        final int arc;

        Style(boolean primary, boolean flat, boolean soft, boolean gradient, boolean category, int arc) {
            this.primary = primary;
            this.flat = flat;
            this.soft = soft;
            this.gradient = gradient;
            this.category = category;
            this.arc = arc;
        }
    }

    private static final class StyledButton extends JButton {
        private final Style style;
        private Color softHover;
        private boolean borderless;

        StyledButton(String text, Style style, Runnable action) {
            super(text);
            this.style = style;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFont(font(11, true));
            setForeground(style.primary ? Color.WHITE : PURPLE);
            setMargin(new Insets(8, 12, 8, 12));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> action.run());
        }

        @Override
        protected void paintComponent(Graphics source) {
            Graphics2D g = graphics(source);
            Color fill = style.primary ? PURPLE : (getModel().isRollover() || isSelected() ? SOFT : Color.WHITE);
            if (!isEnabled()) {
                fill = DISABLED_FILL;
            }
            if (borderless && isEnabled() && hasFocus()) {
                fill = SOFT;
            }
            if (style.soft && isEnabled() && !getModel().isRollover() && !isSelected()) {
                fill = getBackground();
            }
            if (style.soft && isEnabled() && getModel().isRollover() && softHover != null) {
                fill = softHover;
            }
            if (style.category) {
                fill = getModel().isRollover() || isSelected() || hasFocus() ? CATEGORY_HOVER_BG : TRANSPARENT;
            }
            if (style.gradient && isEnabled()) {
                g.setPaint(new GradientPaint(0, 0, GRADIENT_START, getWidth(), getHeight(), GRADIENT_END));
            } else {
                g.setColor(fill);
            }
            if (!style.flat || style.soft || getModel().isRollover() || isSelected()
                    || (style.category || borderless) && hasFocus()) {
                g.fillRoundRect(0, 0, getWidth(), getHeight(), style.arc, style.arc);
            }
            g.setColor(LINE);
            if (!style.primary && !style.flat && !borderless) {
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 20, 20);
            }
            g.dispose();
            super.paintComponent(source);
        }
    }

    private static final class RefreshButton extends JButton {
        private final Timer flashTimer = new Timer(REFRESH_FLASH_MS, event -> {
            putClientProperty("refreshFlashing", Boolean.FALSE);
            repaint();
        });

        RefreshButton(Runnable action) {
            super("새로고침");
            flashTimer.setRepeats(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFocusable(false);
            setFont(font(11, true));
            setForeground(PURPLE);
            setMargin(new Insets(6, 12, 6, 12));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext().setAccessibleName("새로고침");
            addActionListener(e -> {
                triggerFlash();
                action.run();
            });
        }

        @Override
        protected void paintComponent(Graphics source) {
            Graphics2D g = graphics(source);
            boolean flashing = Boolean.TRUE.equals(getClientProperty("refreshFlashing"));
            boolean pressed = getModel().isArmed() && getModel().isPressed();
            Color fill = (!flashing && !pressed && getModel().isRollover())
                    ? REFRESH_HOVER_BG : Color.WHITE;
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 20, 20);
            g.setColor(LINE);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 20, 20);
            g.dispose();
            super.paintComponent(source);
        }

        @Override
        public void removeNotify() {
            flashTimer.stop();
            putClientProperty("refreshFlashing", Boolean.FALSE);
            super.removeNotify();
        }

        private void triggerFlash() {
            putClientProperty("refreshFlashing", Boolean.TRUE);
            flashTimer.restart();
            repaint();
        }
    }

    private UiButtons() {
    }

    // 주요 변형별 버튼 생성 팩토리 (기본/그라데이션/플랫/소프트/플로팅/새로고침/공감)
    public static JButton button(String text, boolean primary, Runnable action) {
        return new StyledButton(text, primary ? Style.PRIMARY : Style.SECONDARY, action);
    }

    public static JButton gradient(String text, Runnable action) {
        return new StyledButton(text, Style.GRADIENT, action);
    }

    public static JButton gradient(String text, int width, int height, Runnable action) {
        JButton control = gradient(text, action);
        control.setPreferredSize(new Dimension(width, height));
        return control;
    }

    public static JButton flat(String text, Runnable action) {
        return new StyledButton(text, Style.FLAT, action);
    }

    public static JButton softFlat(String text, Color bg, Color fg, Color hoverBg, Runnable action) {
        StyledButton control = new StyledButton(text, Style.SOFT_FLAT, action);
        updateSoftColors(control, bg, fg, hoverBg);
        return control;
    }

    public static JButton softOutlined(String text, Color bg, Color fg, Color hoverBg, Runnable action) {
        StyledButton control = new StyledButton(text, Style.SOFT_OUTLINED, action);
        updateSoftColors(control, bg, fg, hoverBg);
        return control;
    }

    public static void updateSoftColors(JButton button, Color bg, Color fg, Color hoverBg) {
        if (bg != null) {
            button.setBackground(bg);
        }
        if (fg != null) {
            button.setForeground(fg);
        }
        if (button instanceof StyledButton styled) {
            styled.softHover = hoverBg;
        }
    }

    public static JButton floating(String text, Runnable action) {
        return new StyledButton(text, Style.FLOATING, action);
    }

    public static JButton refresh(Runnable action) {
        return new RefreshButton(action);
    }

    public static JButton close(String tooltip, Runnable action) {
        JButton close = softFlat("", CLOSE_BG, CLOSE_INK, null, action);
        close.setIcon(UiIcons.icon("close"));
        close.setBorder(BorderFactory.createEmptyBorder());
        close.setPreferredSize(new Dimension(34, 34));
        close.setToolTipText(tooltip);
        close.getAccessibleContext().setAccessibleName(tooltip);
        return close;
    }

    public static JButton reaction(Runnable action) {
        JButton reaction = flat("", action);
        Icon heart = UiIcons.icon("heart");
        reaction.setIcon(heart);
        reaction.setDisabledIcon(heart);
        reaction.setIconTextGap(3);
        reaction.setMargin(new Insets(1, 5, 1, 5));
        reaction.setFont(font(9, true));
        return reaction;
    }

    public static void updateReaction(JButton button, int count, boolean enabled) {
        button.setEnabled(enabled);
        button.setText(Integer.toString(count));
        String countLabel = "공감 " + count + "개";
        String label = enabled ? "공감하기 · " + countLabel : countLabel;
        button.setToolTipText(label);
        button.getAccessibleContext().setAccessibleName(label);
    }

    public static JButton pending(String text) {
        JButton control = button(text, true, () -> {
        });
        control.setEnabled(false);
        control.setToolTipText("서버 핸들러 연결 후 사용할 수 있습니다.");
        return control;
    }

    public static void removeOutline(JButton button) {
        Insets padding = button.getInsets();
        if (button instanceof StyledButton styled) {
            styled.borderless = true;
        }
        button.setUI(new BasicButtonUI());
        button.setBorder(BorderFactory.createEmptyBorder(padding.top, padding.left, padding.bottom, padding.right));
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setRolloverEnabled(true);
    }

    // 상단 / 하위 필터에서 쓰는 알약형 카테고리 탭 버튼 생성 및 선택 상태 반영
    public static JButton categoryTab(String text, Runnable action) {
        StyledButton tab = new StyledButton(text, Style.CATEGORY_TAB, action);
        tab.setUI(new BasicButtonUI());
        tab.setBorder(BorderFactory.createEmptyBorder(8, 15, 8, 15));
        tab.setRolloverEnabled(true);
        updateCategoryTab(tab, false);
        tab.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                updateCategoryTab(tab, true);
            }

            @Override
            public void mouseExited(MouseEvent event) {
                updateCategoryTab(tab, tab.isSelected());
            }
        });
        return tab;
    }

    public static void selectCategoryTab(JButton tab, boolean selected) {
        tab.setSelected(selected);
        updateCategoryTab(tab, selected);
    }

    private static void updateCategoryTab(JButton tab, boolean highlighted) {
        tab.setFont(UiFonts.body(12, highlighted ? 700 : 400));
        tab.setForeground(highlighted ? CATEGORY_ACTIVE_INK : CATEGORY_IDLE_INK);
    }
}
