package bubbling.client.ui.dialog;

import bubbling.client.ui.style.UiButtons;

import javax.swing.*;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;

import static bubbling.client.ui.style.Styles.*;

// 모달 다이얼로그 공통 스타일 / 둥근 테두리 / ESC 닫기 / 배경 딤(glassPane) 및 포커스 복원 처리
final class ModalStyle {
    private static final Color THUMB_HOVER = color("a990dc"), THUMB_IDLE = color("d8cbed"),
            SCRIM_COLOR = new Color(25, 20, 45, 75), TRANSPARENT = new Color(0, 0, 0, 0),
            FIELD_LABEL = color("575164"), INPUT_INK = color("484252");
    private static final String MODAL_INPUT_STYLE = "arc: 10; borderColor: #e7e2ef";

    private ModalStyle() {
    }

    static void prepare(JDialog dialog) {
        dialog.setUndecorated(true);
        dialog.setResizable(false);
    }

    static JPanel surface(int gap) {
        JPanel panel = new JPanel(new BorderLayout(0, gap));
        panel.setBackground(Color.WHITE);
        pad(panel, 24);
        return panel;
    }

    static JPanel header(String heading, String description, Runnable dismiss) {
        JPanel header = panel(new BorderLayout(14, 0));
        JPanel copy = column();
        append(copy, title(heading, 19), description == null ? 0 : 6);
        if (description != null) {
            append(copy, label(description, 11, SUBTLE), 0);
        }
        header.add(copy);
        JPanel corner = panel(new BorderLayout());
        JButton close = closeButton("닫기", dismiss);
        close.setMargin(new Insets(0, 0, 0, 0));
        close.getAccessibleContext().setAccessibleName("닫기");
        corner.add(close, BorderLayout.NORTH);
        header.add(corner, BorderLayout.EAST);
        return header;
    }

    static JButton action(String text, boolean primary, Runnable task) {
        JButton control = primary ? UiButtons.gradient(text, task) : UiButtons.button(text, false, task);
        control.setRolloverEnabled(true);
        control.setPreferredSize(new Dimension(Math.max(86, control.getPreferredSize().width), 38));
        return control;
    }

    static JButton danger(String text, Runnable task) {
        JButton control = UiButtons.softOutlined(text, DANGER_BG, DANGER_INK, DANGER_HOVER_BG, task);
        control.setRolloverEnabled(true);
        control.setPreferredSize(new Dimension(Math.max(86, control.getPreferredSize().width), 38));
        return control;
    }

    static <T extends JComponent> T styleInput(T component) {
        return styleInput(component, 10);
    }

    static <T extends JComponent> T styleInput(T component, int fontSize) {
        component.setFont(font(fontSize, false));
        component.setForeground(INPUT_INK);
        component.setBackground(SURFACE);
        component.putClientProperty("FlatLaf.style", MODAL_INPUT_STYLE);
        component.setPreferredSize(new Dimension(0, 40));
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        component.setMinimumSize(new Dimension(0, 40));
        return component;
    }

    static JTextField textField(String hint) {
        return styleInput(input(hint));
    }

    static JPasswordField passwordField(String hint) {
        return styleInput(passwordInput(hint));
    }

    static JPanel formField(String caption, JComponent input) {
        return formField(caption, null, input);
    }

    static JPanel formField(String caption, String hint, JComponent input) {
        return labeledField(caption, 10, FIELD_LABEL, true, hint, input, 7);
    }

    static void fitToScreen(JDialog dialog, int maxWidth, int maxHeight) {
        GraphicsConfiguration configuration = dialog.getGraphicsConfiguration();
        Rectangle bounds = configuration.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration);
        dialog.setSize(Math.min(maxWidth, bounds.width - insets.left - insets.right - 40),
                Math.min(maxHeight, bounds.height - insets.top - insets.bottom - 40));
    }

    static JPanel footerActions(int gap, JButton... buttons) {
        JPanel actions = panel(new FlowLayout(FlowLayout.RIGHT, gap, 0));
        for (JButton button : buttons) {
            if (button != null) {
                actions.add(button);
            }
        }
        return actions;
    }

    // 다이얼로그 공통 뼈대(헤더 / 본문 / 하단 버튼) 조립 및 딤 레이어 설치
    static void mount(JDialog dialog, String heading, String description, int gap,
                      JComponent center, JComponent footer, int width, int height, boolean fitToScreen) {
        prepare(dialog);
        JPanel body = surface(gap);
        body.add(header(heading, description, dialog::dispose), BorderLayout.NORTH);
        if (center != null) {
            body.add(center, BorderLayout.CENTER);
        }
        if (footer != null) {
            body.add(footer, BorderLayout.SOUTH);
        }
        dialog.setContentPane(body);
        if (fitToScreen) {
            fitToScreen(dialog, width, height);
        } else {
            dialog.setSize(width, height);
        }
        install(dialog);
    }

    static JTextArea messageArea(String message, int fontSize) {
        JTextArea area = new JTextArea(message == null || message.isBlank() ? "다시 시도해 주세요." : message);
        area.setFont(font(fontSize, false));
        area.setForeground(COPY);
        area.setOpaque(false);
        area.setBorder(null);
        area.setEditable(false);
        area.setCaretColor(TRANSPARENT);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        return area;
    }

    static Window resolveOwner(Component source) {
        Window owner = source instanceof Window window ? window
                : source == null ? null : SwingUtilities.getWindowAncestor(source);
        Window active = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        for (Window window = active; window != null; window = window.getOwner()) {
            if (window == owner) {
                return active;
            }
        }
        return owner;
    }

    static JScrollPane scrollContent(JComponent content) {
        JScrollPane pane = scroll(content);
        pane.getViewport().setBackground(Color.WHITE);
        JScrollBar bar = pane.getVerticalScrollBar();
        bar.setPreferredSize(new Dimension(10, 0));
        bar.setUI(new BasicScrollBarUI() {
            @Override
            protected void paintTrack(Graphics source, JComponent component, Rectangle bounds) {
                source.setColor(Color.WHITE);
                source.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }

            @Override
            protected void paintThumb(Graphics source, JComponent component, Rectangle bounds) {
                if (bounds.isEmpty() || !component.isEnabled()) return;
                Graphics2D g = graphics(source);
                g.setColor(isThumbRollover() ? THUMB_HOVER : THUMB_IDLE);
                g.fillRoundRect(bounds.x + 2, bounds.y, Math.max(1, bounds.width - 4), bounds.height, 6, 6);
                g.dispose();
            }

            @Override
            protected JButton createDecreaseButton(int orientation) {
                return hiddenArrow();
            }

            @Override
            protected JButton createIncreaseButton(int orientation) {
                return hiddenArrow();
            }

            private JButton hiddenArrow() {
                JButton arrow = new JButton();
                arrow.setPreferredSize(new Dimension());
                arrow.setFocusable(false);
                return arrow;
            }
        });
        return pane;
    }

    // 둥근 모달 형상, ESC 닫기, 열기/닫기 시 부모 창의 반투명 딤 및 포커스 복원 설정
    static void install(JDialog dialog) {
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        if (dialog.isUndecorated() && dialog.getGraphicsConfiguration().getDevice()
                .isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)) {
            dialog.setShape(new RoundRectangle2D.Double(0, 0, dialog.getWidth(), dialog.getHeight(), 38, 38));
        }
        dialog.setLocationRelativeTo(dialog.getOwner());
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        if (!(dialog.getOwner() instanceof RootPaneContainer owner)) {
            return;
        }
        Component previous = owner.getGlassPane();
        boolean visible = previous.isVisible();
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        JComponent scrim = new JComponent() {
            protected void paintComponent(Graphics g) {
                g.setColor(SCRIM_COLOR);
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        dialog.addWindowListener(new WindowAdapter() {
            public void windowOpened(WindowEvent e) {
                owner.setGlassPane(scrim);
                scrim.setVisible(true);
            }
            public void windowClosed(WindowEvent e) {
                if (owner.getGlassPane() == scrim) {
                    owner.setGlassPane(previous);
                    previous.setVisible(visible);
                }
                if (focus != null && focus.isShowing()) {
                    focus.requestFocusInWindow();
                }
            }
        });
    }
}
