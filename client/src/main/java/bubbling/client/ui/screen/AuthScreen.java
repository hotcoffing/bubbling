package bubbling.client.ui.screen;

import bubbling.client.ui.style.UiButtons;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;
import static bubbling.client.ui.style.Styles.*;

// 로그인 / 회원가입 겸용 인증 화면 (비밀번호 확인 검증 및 민감 char[] 메모리 즉시 소거)
public final class AuthScreen extends JPanel {
    private static final Color GRADIENT_START = color("7650e3"), GRADIENT_END = color("9c78f1"),
            OVAL_SOFT = new Color(255, 255, 255, 20), SUBTITLE_INK = new Color(255, 255, 255, 180),
            OVAL_OUTLINE = new Color(255, 255, 255, 65);

    @FunctionalInterface
    public interface Submit {
        boolean accept(String loginId, String password, String nickname);
    }

    private final JPanel card = card(Color.WHITE, 52);
    private final JTextField loginId = input("아이디를 입력해주세요");
    private final JLabel status = label(" ", 12, PURPLE);
    private final JButton submit;

    public AuthScreen(boolean signup, Runnable switchMode, Submit action) {
        setLayout(null);
        card.setLayout(new GridBagLayout());
        add(card);
        JPanel form = column();
        append(form, label("WELCOME TO BUBBLING", 11, PURPLE), 9);
        append(form, title(signup ? "회원가입" : "다시 만나서 반가워요", 24), 7);
        append(form, label(signup ? "계정 닉네임은 채팅방 랜덤 닉네임과 별개예요." : "당신을 기다리는 마음들이 있어요.", 12, MUTED), 20);
        if (signup) loginId.putClientProperty("JTextField.placeholderText", "아이디 8~32자 · 영문으로 시작");
        field(form, "아이디", loginId);
        JPasswordField password = passwordInput(signup ? "8~64자 · 영문, 숫자, 특수문자 포함" : "비밀번호를 입력해주세요");
        field(form, "비밀번호", signup ? "허용 특수문자: !@#$%^&*" : null, password);
        JPasswordField confirmation = signup ? passwordInput("비밀번호를 한 번 더 입력해주세요") : null;
        JTextField nickname = input("사용할 닉네임을 입력해주세요");
        if (signup) {
            field(form, "비밀번호 확인", confirmation);
            field(form, "계정 닉네임", nickname);
        }
        submit = pending(signup ? "가입 완료" : "로그인");
        submit.addActionListener(event -> submit(action, password, confirmation, nickname));
        loginId.addActionListener(event -> password.requestFocusInWindow());
        if (signup) {
            password.addActionListener(event -> confirmation.requestFocusInWindow());
            confirmation.addActionListener(event -> nickname.requestFocusInWindow());
            nickname.addActionListener(event -> submit.doClick());
        } else {
            password.addActionListener(event -> submit.doClick());
        }
        append(form, status, 8);
        submit.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        append(form, submit, 16);
        JPanel modeSwitch = panel(new FlowLayout(FlowLayout.CENTER, 6, 0));
        modeSwitch.add(label(signup ? "이미 계정이 있나요?" : "아직 계정이 없나요?", 12, MUTED));
        JButton link = UiButtons.flat(signup ? "로그인" : "회원가입", switchMode);
        link.setMargin(new Insets(3, 5, 3, 5));
        link.setFont(font(12, true));
        modeSwitch.add(link);
        append(form, modeSwitch, 8);
        form.setPreferredSize(new Dimension(330, Math.max(signup ? 440 : 380, form.getPreferredSize().height)));
        card.add(form);
    }

    // 입력 검증 후 인증 콜백 호출 및 비밀번호 char 배열 즉시 초기화
    private void submit(Submit action, JPasswordField password, JPasswordField confirmation, JTextField nickname) {
        char[] entered = password.getPassword();
        char[] repeated = confirmation == null ? null : confirmation.getPassword();
        try {
            if (confirmation != null && (repeated.length == 0 || !Arrays.equals(entered, repeated))) {
                status.setText(repeated.length == 0 ? "비밀번호 확인을 입력해 주세요." : "비밀번호가 일치하지 않습니다.");
                confirmation.requestFocusInWindow();
                confirmation.selectAll();
                return;
            }
            if (action.accept(loginId.getText(), new String(entered), nickname.getText())) {
                password.setText("");
                if (confirmation != null) confirmation.setText("");
            }
        } finally {
            Arrays.fill(entered, '\0');
            if (repeated != null) Arrays.fill(repeated, '\0');
        }
    }

    public void authentication(boolean enabled, String message) {
        submit.setEnabled(enabled);
        submit.setToolTipText(null);
        status.setText(message.isEmpty() ? " " : message);
    }

    private void field(JPanel p, String name, JTextField input) {
        field(p, name, null, input);
    }

    private void field(JPanel p, String name, String hint, JTextField input) {
        input.setFont(font(12, false));
        append(p, labeledField(name, 12, INK, false, hint, input, 6), 12);
    }

    public void doLayout() {
        int split = (int) (getWidth() * .525);
        card.setBounds(split, 22, getWidth() - split - 22, getHeight() - 44);
    }

    protected void paintComponent(Graphics source) {
        Graphics2D g = graphics(source);
        int w = getWidth(), h = getHeight();
        g.setPaint(new GradientPaint(0, 0, GRADIENT_START, w, h, GRADIENT_END));
        g.fillRect(0, 0, w, h);
        g.setColor(OVAL_SOFT);
        g.fillOval(- 180, - 240, 550, 550);
        g.fillOval(w / 3, h - 150, 450, 450);
        int x = Math.max(70, (int) (w * .09)), y = h / 2 - 160;
        logo(g, x, y, Color.WHITE, 27);
        text(g, "말하지 못한 마음을", x, y + 125, 29, Color.WHITE, false);
        text(g, "가볍게 띄워보세요", x, y + 168, 29, Color.WHITE, true);
        text(g, "누군가의 마음에 닿는 순간,", x, y + 218, 12, SUBTITLE_INK, false);
        text(g, "당신의 고민은 조금 더 가벼워질 거예요.", x, y + 242, 12, SUBTITLE_INK, false);
        g.setColor(OVAL_OUTLINE);
        g.setStroke(new BasicStroke(1));
        g.drawOval((int) (w * .525) - 170, 120, 110, 110);
        g.drawOval(75, h - 125, 55, 55);
        g.drawOval((int) (w * .525) - 170, h - 118, 28, 28);
        g.dispose();
    }
}
