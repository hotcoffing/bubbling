package bubbling.client.ui.style;

import bubbling.client.ui.drawing.CharacterArt;
import org.junit.jupiter.api.Test;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicSliderUI;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Image;
import java.awt.Insets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiComponentFactoryTest {

    @Test
    void uiButtonsCreatesExpectedVariantsAndBehaviors() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            AtomicInteger clicks = new AtomicInteger();

            JButton gradient = UiButtons.gradient("시작", 150, 42, clicks::incrementAndGet);
            assertEquals("시작", gradient.getText());
            assertEquals(Color.WHITE, gradient.getForeground());
            assertEquals(new Dimension(150, 42), gradient.getPreferredSize());
            gradient.doClick();
            assertEquals(1, clicks.get());

            JButton flat = UiButtons.flat("홈", () -> {});
            assertEquals(Styles.PURPLE, flat.getForeground());

            JButton softFlat = UiButtons.softFlat("차단", Styles.SOFT, Styles.PURPLE, Styles.DANGER_HOVER_BG, () -> {});
            assertEquals(Styles.SOFT, softFlat.getBackground());
            assertEquals(Styles.PURPLE, softFlat.getForeground());
            UiButtons.updateSoftColors(softFlat, Styles.DANGER_BG, Styles.DANGER_INK, Styles.DANGER_HOVER_BG);
            assertEquals(Styles.DANGER_BG, softFlat.getBackground());
            assertEquals(Styles.DANGER_INK, softFlat.getForeground());

            JButton softOutlined = UiButtons.softOutlined("거절", Styles.DANGER_BG, Styles.DANGER_INK,
                    Styles.DANGER_HOVER_BG, () -> {});
            assertEquals(Styles.DANGER_BG, softOutlined.getBackground());
            assertEquals(Styles.DANGER_INK, softOutlined.getForeground());

            JButton floating = UiButtons.floating("글쓰기", () -> {});
            assertEquals(Color.WHITE, floating.getForeground());

            JButton refresh = UiButtons.refresh(clicks::incrementAndGet);
            refresh.doClick();
            assertEquals(Boolean.TRUE, refresh.getClientProperty("refreshFlashing"));
            assertEquals(2, clicks.get());

            JButton close = UiButtons.close("닫기", () -> {});
            assertEquals(new Dimension(34, 34), close.getPreferredSize());
            assertEquals("닫기", close.getAccessibleContext().getAccessibleName());
            assertNotNull(close.getIcon());

            JButton reaction = UiButtons.reaction(() -> {});
            UiButtons.updateReaction(reaction, 7, false);
            assertFalse(reaction.isEnabled());
            assertEquals("7", reaction.getText());
            assertEquals("공감 7개", reaction.getAccessibleContext().getAccessibleName());

            JButton tab = UiButtons.categoryTab("일상", () -> {});
            assertInstanceOf(BasicButtonUI.class, tab.getUI());
            UiButtons.selectCategoryTab(tab, true);
            assertTrue(tab.isSelected());

            UiButtons.removeOutline(flat);
            assertInstanceOf(BasicButtonUI.class, flat.getUI());
            assertFalse(flat.isBorderPainted());
            assertFalse(flat.isFocusPainted());
        });
    }

    @Test
    void stylesSliderAndLabeledFieldConfigureControls() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            AtomicBoolean muted = new AtomicBoolean(false);
            JSlider slider = Styles.slider(0, 100, 35, "볼륨", muted::get);
            assertEquals(0, slider.getMinimum());
            assertEquals(100, slider.getMaximum());
            assertEquals(35, slider.getValue());
            assertFalse(slider.isOpaque());
            assertFalse(slider.isFocusable());
            assertEquals("볼륨", slider.getAccessibleContext().getAccessibleName());
            assertInstanceOf(BasicSliderUI.class, slider.getUI());

            JTextField inputWithHint = new JTextField();
            JPanel withHint = Styles.labeledField("새 닉네임", 10, Styles.INK, true, "2~32자", inputWithHint, 7);
            JLabel caption = findLabel(withHint, "새 닉네임");
            assertNotNull(caption);
            assertSame(inputWithHint, caption.getLabelFor());
            assertNotNull(findLabel(withHint, "2~32자"));

            JTextField inputNoHint = new JTextField();
            JPanel noHint = Styles.labeledField("아이디", 12, Styles.INK, false, null, inputNoHint, 6);
            assertSame(inputNoHint, findLabel(noHint, "아이디").getLabelFor());
            assertNull(findLabel(noHint, "2~32자"));
        });
    }

    @Test
    void uiIconsProvideExpectedSizesAndMatchStylesDelegates() {
        assertNotNull(UiIcons.icon("home"));
        assertNotNull(UiIcons.penIcon());
        List<Image> icons = UiIcons.appIcons();
        assertFalse(icons.isEmpty());
        assertEquals(icons, Styles.appIcons());
    }

    @Test
    void tabStripManagesSelectionAndCallbacksWithoutPrematureTriggers() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            AtomicReference<String> selectedCategory = new AtomicReference<>();
            AtomicInteger categoryCalls = new AtomicInteger();
            TabStrip<String> categoryTabs = TabStrip.<String>categoryTabs(FlowLayout.LEFT, 6, 0, key -> {
                selectedCategory.set(key);
                categoryCalls.incrementAndGet();
            }).add("A", "탭A").add("B", "탭B");

            categoryTabs.select("A");
            assertEquals("A", categoryTabs.selected());
            assertTrue(categoryTabs.button("A").isSelected());
            assertFalse(categoryTabs.button("B").isSelected());
            assertEquals(0, categoryCalls.get());

            categoryTabs.button("B").doClick();
            assertEquals(1, categoryCalls.get());
            assertEquals("B", selectedCategory.get());
            assertTrue(categoryTabs.button("B").isSelected());
            assertFalse(categoryTabs.button("A").isSelected());

            AtomicReference<Integer> selectedButton = new AtomicReference<>();
            TabStrip<Integer> buttonTabs = TabStrip.<Integer>buttonTabs(FlowLayout.RIGHT, 4, 4, selectedButton::set)
                    .add(1, "전체")
                    .add(2, "진행 중");
            buttonTabs.select(1);
            assertNull(selectedButton.get());
            buttonTabs.button(2).doClick();
            assertEquals(2, selectedButton.get());
            assertTrue(buttonTabs.button(2).isSelected());
        });
    }

    @Test
    void badgesPlaceholderLifecycleAndCharacterAvatarsConfigureCorrectly() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JLabel badge = Styles.pillBadge("내 비눗방울", Styles.PURPLE, Color.WHITE, 9, true, 12,
                    new Insets(2, 7, 2, 7), true);
            assertEquals("내 비눗방울", badge.getText());
            assertEquals(Color.WHITE, badge.getForeground());

            JPanel firstRank = Styles.rankBadge(1, "1", Styles.SURFACE, 12, 14, null, new Dimension(32, 32));
            assertEquals(new Dimension(32, 32), firstRank.getPreferredSize());
            assertNotNull(findLabel(firstRank, "1"));

            JPanel emptyWithIcon = Styles.placeholderCard("없음", Styles.SOFT, Styles.SUBTLE, 24, 114,
                    UiIcons.icon("chat"), true);
            assertEquals(new Dimension(0, 114), emptyWithIcon.getPreferredSize());
            assertNotNull(findLabel(emptyWithIcon, "없음").getIcon());

            JPanel emptyNoIcon = Styles.placeholderCard("비어있음", Styles.SURFACE, Styles.MUTED, 18, 0, null, false);
            assertNull(findLabel(emptyNoIcon, "비어있음").getIcon());

            JPanel lifecyclePanel = new JPanel();
            int beforeListeners = lifecyclePanel.getHierarchyListeners().length;
            Styles.bindVisibilityLifecycle(lifecyclePanel, () -> {}, () -> {});
            assertEquals(beforeListeners + 1, lifecyclePanel.getHierarchyListeners().length);

            JPanel avatarPanel = CharacterArt.avatarPanel(38, 44, 3, 2, 0.42, 0);
            assertFalse(avatarPanel.isOpaque());
            assertEquals(new Dimension(38, 44), avatarPanel.getPreferredSize());

            Icon avatarIcon = CharacterArt.avatarIcon(52, 69, 0.72, 1);
            assertEquals(52, avatarIcon.getIconWidth());
            assertEquals(69, avatarIcon.getIconHeight());
        });
    }

    private static JLabel findLabel(Container root, String text) {
        for (Component child : root.getComponents()) {
            if (child instanceof JLabel label && text.equals(label.getText())) {
                return label;
            }
            if (child instanceof Container nested) {
                JLabel found = findLabel(nested, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
