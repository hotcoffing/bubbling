package bubbling.client.ui.dialog;

import bubbling.client.LiveSession;

import javax.swing.*;
import java.awt.*;
import java.util.Objects;
import java.util.function.Consumer;

import static bubbling.client.ui.style.Styles.*;

// 계정 닉네임 변경 모달 (닉네임 형식 및 기존 닉네임 중복 입력 검증)
public final class NicknameChangeDialog extends JDialog {
    public NicknameChangeDialog(Window owner, String currentNickname, boolean editable, Consumer<String> save) {
        super(owner, "닉네임 변경", ModalityType.APPLICATION_MODAL);
        Objects.requireNonNull(save);
        String existing = currentNickname == null ? "" : currentNickname.strip();

        JPanel form = column();
        JTextField nicknameField = ModalStyle.textField("사용할 새 닉네임을 입력해주세요");
        nicknameField.setText(existing);
        nicknameField.setEnabled(editable);
        append(form, ModalStyle.formField("새 닉네임", "한글·영문·숫자 2~32자", nicknameField), 0);

        JButton commit = ModalStyle.action("변경 저장", true, () -> submit(nicknameField, existing, save));
        commit.setEnabled(editable);
        JPanel actions = ModalStyle.footerActions(8, ModalStyle.action("취소", false, this::dispose), commit);

        nicknameField.addActionListener(e -> commit.doClick());

        ModalStyle.mount(this, getTitle(), editable
                ? "계정 프로필에 표시할 새 닉네임을 입력해 주세요."
                : "로그인 후 닉네임을 변경할 수 있어요.",
                18, ModalStyle.scrollContent(form), actions, 480, 300, false);
        if (editable) {
            SwingUtilities.invokeLater(() -> {
                nicknameField.requestFocusInWindow();
                nicknameField.selectAll();
            });
        }
    }

    // 닉네임 길이 / 정규식 / 기존 값 변경 여부 검증 후 저장 콜백 호출
    private void submit(JTextField nicknameField, String existing, Consumer<String> save) {
        UiErrors.perform(this, () -> {
            String next = nicknameField.getText().strip();
            if (next.length() < 2 || next.length() > 32 || !next.matches(LiveSession.NICKNAME_FORMAT)) {
                nicknameField.requestFocusInWindow();
                nicknameField.selectAll();
                throw new IllegalArgumentException("닉네임은 한글·영문·숫자 2~32자로 입력해 주세요.");
            }
            if (next.equals(existing)) {
                nicknameField.requestFocusInWindow();
                nicknameField.selectAll();
                throw new IllegalArgumentException("현재 닉네임과 다른 새 닉네임을 입력해 주세요.");
            }
            save.accept(next);
            dispose();
        });
    }
}
