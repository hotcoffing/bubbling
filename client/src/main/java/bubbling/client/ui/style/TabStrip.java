package bubbling.client.ui.style;

import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.FlowLayout;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

// 카테고리 / 필터 탭 버튼 생성 및 단일 선택 상태 동기화를 담당하는 공용 탭 바
public final class TabStrip<T> {
    private final boolean categoryStyle;
    private final JPanel container;
    private final Consumer<T> onSelect;
    private final Map<T, JButton> buttons = new LinkedHashMap<>();
    private T selected;

    private TabStrip(boolean categoryStyle, int alignment, int hgap, int vgap, Consumer<T> onSelect) {
        this.categoryStyle = categoryStyle;
        this.container = Styles.panel(new FlowLayout(alignment, hgap, vgap));
        this.onSelect = Objects.requireNonNull(onSelect);
    }

    public static <T> TabStrip<T> categoryTabs(int alignment, int hgap, int vgap, Consumer<T> onSelect) {
        return new TabStrip<>(true, alignment, hgap, vgap, onSelect);
    }

    public static <T> TabStrip<T> buttonTabs(int alignment, int hgap, int vgap, Consumer<T> onSelect) {
        return new TabStrip<>(false, alignment, hgap, vgap, onSelect);
    }

    public TabStrip<T> add(T key, String label) {
        Objects.requireNonNull(key);
        JButton tab = categoryStyle
                ? UiButtons.categoryTab(label, () -> activate(key))
                : UiButtons.button(label, false, () -> activate(key));
        buttons.put(key, tab);
        container.add(tab);
        return this;
    }

    private void activate(T key) {
        select(key);
        onSelect.accept(key);
    }

    public void select(T key) {
        selected = key;
        buttons.forEach((candidate, button) -> {
            boolean active = Objects.equals(candidate, key);
            if (categoryStyle) {
                UiButtons.selectCategoryTab(button, active);
            } else {
                button.setSelected(active);
            }
        });
        container.repaint();
    }

    public T selected() {
        return selected;
    }

    public JButton button(T key) {
        return buttons.get(key);
    }

    public JPanel panel() {
        return container;
    }
}
