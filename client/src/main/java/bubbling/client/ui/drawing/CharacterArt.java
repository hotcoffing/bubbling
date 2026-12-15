package bubbling.client.ui.drawing;

import bubbling.client.ui.model.CharacterChoice;
import javax.imageio.ImageIO;
import javax.swing.Icon;
import javax.swing.JPanel;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Objects;
import java.util.function.IntSupplier;

import static bubbling.client.ui.style.Styles.graphics;

// 클래스패스 캐릭터 이미지를 1회 캐싱해 배율별 아바타 패널 / 아이콘으로 출력
public final class CharacterArt {
    public static final int BASE_WIDTH = 72;
    public static final int BASE_HEIGHT = 95;
    private static final Color FALLBACK_OVAL = new Color(230, 222, 247);
    private static final EnumMap<CharacterChoice, BufferedImage> IMAGES = new EnumMap<>(CharacterChoice.class);
    // 정적 초기화 시 모든 프로필 캐릭터 이미지를 메모리에 사전 로드
    static {
        for (var value : CharacterChoice.values()) {
            try (var input = CharacterArt.class.getResourceAsStream(value.image())) {
                if (input != null) {
                    IMAGES.put(value, ImageIO.read(input));
                }
            } catch (IOException e) {
                System.err.println(e.getMessage());
            }
        }
    }

    private CharacterArt() {
    }

    public static void paint(Graphics2D source, int x, int y, double scale, int index) {
        var image = IMAGES.get(CharacterChoice.at(index));
        var g = (Graphics2D) source.create();
        try {
            if (image == null) {
                g.setColor(FALLBACK_OVAL);
                g.fillOval(x, y, (int) (BASE_WIDTH * scale), (int) (BASE_HEIGHT * scale));
                return;
            }
            double fit = Math.min((double) BASE_WIDTH / image.getWidth(), (double) BASE_HEIGHT / image.getHeight()) * scale;
            int w = (int) Math.round(image.getWidth() * fit), h = (int) Math.round(image.getHeight() * fit);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(image, x + ((int) (BASE_WIDTH * scale) - w) / 2, y + (int) (BASE_HEIGHT * scale) - h, w, h, null);
        } finally {
            g.dispose();
        }
    }

    public static JPanel avatarPanel(int width, int height, int offsetX, int offsetY,
                                     double scale, int index) {
        return avatarPanel(width, height, offsetX, offsetY, scale, () -> index);
    }

    public static JPanel avatarPanel(int width, int height, int offsetX, int offsetY,
                                     double scale, IntSupplier indexSupplier) {
        Objects.requireNonNull(indexSupplier);
        JPanel avatar = new JPanel() {
            @Override
            protected void paintComponent(Graphics source) {
                super.paintComponent(source);
                Graphics2D g = graphics(source);
                CharacterArt.paint(g, offsetX, offsetY, scale, indexSupplier.getAsInt());
                g.dispose();
            }
        };
        avatar.setOpaque(false);
        avatar.setPreferredSize(new Dimension(width, height));
        return avatar;
    }

    public static Icon avatarIcon(int width, int height, double scale, int index) {
        return avatarIcon(width, height, scale, () -> index);
    }

    public static Icon avatarIcon(int width, int height, double scale, IntSupplier indexSupplier) {
        Objects.requireNonNull(indexSupplier);
        return new Icon() {
            @Override
            public int getIconWidth() {
                return width;
            }

            @Override
            public int getIconHeight() {
                return height;
            }

            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                CharacterArt.paint((Graphics2D) g, x, y, scale, indexSupplier.getAsInt());
            }
        };
    }
}
