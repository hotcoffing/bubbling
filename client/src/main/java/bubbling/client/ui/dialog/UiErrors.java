package bubbling.client.ui.dialog;

import bubbling.common.dto.system.ExceptionResponse;
import java.awt.Component;

// UI 액션 예외 및 서버 오류 응답을 NotificationCards 오류 토스트로 일원화해 표시
public final class UiErrors {
    private UiErrors() {
    }

    public static void show(Component owner, ExceptionResponse error) {
        NotificationCards.error(owner, error.message());
    }

    public static void perform(Component owner, Runnable action) {
        try {
            action.run();
        } catch (IllegalStateException | IllegalArgumentException e) {
            show(owner, new ExceptionResponse(null, e.getMessage()));
        }
    }
}
