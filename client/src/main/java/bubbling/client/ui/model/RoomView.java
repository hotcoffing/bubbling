package bubbling.client.ui.model;

import bubbling.common.enums.BubbleCategory;

// 홈 비눗방울 및 화면 카드 렌더링용 방 표시 스냅샷
public record RoomView(String title, String category, String mode, int people, int capacity, boolean privateRoom,
        boolean expired, boolean owner, int tint, double x, double y, int size) {
    public boolean full() {
        return people >= capacity;
    }

    public static int tintFor(BubbleCategory category) {
        if (category == null) {
            return BubbleCategory.ETC.ordinal();
        }
        return switch (category) {
            case DAILY -> 0;
            case RELATIONSHIP -> 1;
            case CAREER -> 2;
            case STUDY -> 3;
            case FAMILY -> 4;
            case LOVE -> 5;
            case WORK -> 6;
            case EMOTION -> 7;
            case ETC -> 8;
        };
    }
}
