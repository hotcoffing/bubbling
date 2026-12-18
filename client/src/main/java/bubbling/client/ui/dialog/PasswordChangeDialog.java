package bubbling.client.ui.dialog;

import bubbling.client.ui.model.UiSession;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;

import static bubbling.client.ui.style.Styles.*;

// 계정 비밀번호 변경 모달 (비밀번호 정책 검증 및 입력 char[] 메모리 즉시 소거)
public final class PasswordChangeDialog extends JDialog {
    private static final String PASSWORD_FORMAT =
            "(?=.*[A-Za-z])(?=.*[0-9])(?=.*[!@#$%^&*])[A-Za-z0-9!@#$%^&*]{8,64}";

    public PasswordChangeDialog(Window owner, boolean editable, UiSession session) {
        super(owner, "비밀번호 변경", ModalityType.APPLICATION_MODAL);

        JPanel form = column();
        JPasswordField currentPassword = ModalStyle.passwordField("현재 비밀번호를 입력해주세요");
        JPasswordField newPassword = ModalStyle.passwordField("8~64자 · 영문, 숫자, 특수문자 포함");
        JPasswordField confirmPassword = ModalStyle.passwordField("새 비밀번호를 한 번 더 입력해주세요");

        append(form, ModalStyle.formField("현재 비밀번호", currentPassword), 14);
        append(form, ModalStyle.formField("새 비밀번호", "허용 특수문자: !@#$%^&*", newPassword), 14);
        append(form, ModalStyle.formField("새 비밀번호 확인", confirmPassword), 0);

        JButton commit = ModalStyle.action("변경 저장", true,
                () -> submit(session, currentPassword, newPassword, confirmPassword));
        commit.setEnabled(editable);
        JPanel actions = ModalStyle.footerActions(8, ModalStyle.action("취소", false, this::dispose), commit);

        currentPassword.addActionListener(e -> newPassword.requestFocusInWindow());
        newPassword.addActionListener(e -> confirmPassword.requestFocusInWindow());
        confirmPassword.addActionListener(e -> commit.doClick());

        ModalStyle.mount(this, getTitle(), editable
                ? "현재 비밀번호를 확인한 뒤 새 비밀번호로 변경할 수 있어요."
                : "로그인 후 비밀번호를 변경할 수 있어요.",
                18, ModalStyle.scrollContent(form), actions, 480, 420, false);
    }

    // 현재/새 비밀번호 규칙 및 일치 여부 검증 후 서버 요청, 종료 시 문자 배열 0으로 초기화
    private void submit(UiSession session, JPasswordField currentField,
            JPasswordField newField, JPasswordField confirmField) {
        char[] currentChars = currentField.getPassword();
        char[] newChars = newField.getPassword();
        char[] confirmChars = confirmField.getPassword();
        try {
            UiErrors.perform(this, () -> {
                String current = new String(currentChars);
                String next = new String(newChars);
                if (current.isEmpty()) {
                    currentField.requestFocusInWindow();
                    throw new IllegalArgumentException("현재 비밀번호를 입력해 주세요.");
                }
                if (next.isEmpty()) {
                    newField.requestFocusInWindow();
                    throw new IllegalArgumentException("새 비밀번호를 입력해 주세요.");
                }
                if (!next.matches(PASSWORD_FORMAT)) {
                    newField.requestFocusInWindow();
                    newField.selectAll();
                    throw new IllegalArgumentException("비밀번호 8~64자에 영문·숫자·특수문자를 포함해 주세요.");
                }
                if (current.equals(next)) {
                    newField.requestFocusInWindow();
                    newField.selectAll();
                    throw new IllegalArgumentException("현재 비밀번호와 다른 새 비밀번호를 입력해 주세요.");
                }
                if (confirmChars.length == 0 || !Arrays.equals(newChars, confirmChars)) {
                    confirmField.requestFocusInWindow();
                    confirmField.selectAll();
                    throw new IllegalArgumentException(confirmChars.length == 0
                            ? "새 비밀번호 확인을 입력해 주세요."
                            : "새 비밀번호가 일치하지 않습니다.");
                }
                session.changePassword(current, next);
                dispose();
            });
        } finally {
            Arrays.fill(currentChars, '\0');
            Arrays.fill(newChars, '\0');
            Arrays.fill(confirmChars, '\0');
        }
    }
}
