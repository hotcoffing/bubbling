package bubbling.client.ui.model;

import java.util.Set;

// CardLayout 화면 전환용 페이지 식별자 및 공통 셸 사용 여부 정의
public final class UiPages {
    public static final String HOME = "home";
    public static final String PROFILE = "mypage";
    public static final String CHAT = "chat";
    public static final String LOGIN = "login";
    public static final String SIGNUP = "signup";
    public static final String CONVERSATIONS = "conversations";
    private static final Set<String> ALL = Set.of(HOME, PROFILE, CHAT, LOGIN, SIGNUP, CONVERSATIONS);
    private UiPages() {
    }

    public static boolean contains(String page) {
        return page != null && ALL.contains(page);
    }

    public static boolean usesShell(String page) {
        return HOME.equals(page) || PROFILE.equals(page) || CONVERSATIONS.equals(page);
    }
}
