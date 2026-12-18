package bubbling.client.ui.style;

import javax.imageio.ImageIO;
import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static bubbling.client.ui.style.Styles.*;

// Java2D 벡터 아이콘(닫기 / 채팅 / 유저 / 하트 / 게임 등), 상태 점, 로고 및 앱 창 아이콘 캐시 제공
public final class UiIcons {
    private static final Color HEART_DISABLED = color("c98797");
    private static final Color INACTIVE_BG = color("f1eef5");
    private static List<Image> cachedAppIcons;

    private UiIcons() {
    }

    /** Prototype's 24-unit pen path, rendered natively at 19px rather than a font-dependent emoji. */
    public static Icon penIcon() {
        return new Icon() {
            @Override
            public int getIconWidth() {
                return 19;
            }

            @Override
            public int getIconHeight() {
                return 19;
            }

            @Override
            public void paintIcon(Component c, Graphics source, int x, int y) {
                Graphics2D g = graphics(source);
                g.translate(x, y);
                g.scale(19.0 / 24, 19.0 / 24);
                g.setColor(c.getForeground());
                g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(12, 20, 21, 20);
                Path2D pen = new Path2D.Double();
                pen.moveTo(16.5, 3.5);
                pen.curveTo(18.5, 1.5, 21.5, 4.5, 19.5, 6.5);
                pen.lineTo(8, 18);
                pen.lineTo(4, 19);
                pen.lineTo(5, 15);
                pen.closePath();
                g.draw(pen);
                g.dispose();
            }
        };
    }

    public static Icon icon(String name) {
        return new Icon() {
            @Override
            public int getIconWidth() {
                return 22;
            }

            @Override
            public int getIconHeight() {
                return 22;
            }

            @Override
            public void paintIcon(Component c, Graphics source, int x, int y) {
                Graphics2D g = graphics(source);
                g.translate(x, y);
                g.setColor(PURPLE);
                g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                switch (name) {
                    case "close" -> {
                        g.setColor(c.getForeground());
                        g.drawLine(5, 5, 17, 17);
                        g.drawLine(17, 5, 5, 17);
                    }
                    case "chevron-left" -> {
                        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        Path2D chevron = new Path2D.Float();
                        chevron.moveTo(14, 3);
                        chevron.lineTo(6, 11);
                        chevron.lineTo(14, 19);
                        g.draw(chevron);
                    }
                    case "home" -> paintBubblesMark(g, 0, 0, 1.0);
                    case "chat" -> {
                        Path2D bubble = new Path2D.Float();
                        bubble.moveTo(6, 3);
                        bubble.quadTo(3, 3, 3, 6);
                        bubble.lineTo(3, 12);
                        bubble.quadTo(3, 15, 6, 15);
                        bubble.lineTo(8.5, 15);
                        bubble.lineTo(11, 19);
                        bubble.lineTo(13.5, 15);
                        bubble.lineTo(16, 15);
                        bubble.quadTo(19, 15, 19, 12);
                        bubble.lineTo(19, 6);
                        bubble.quadTo(19, 3, 16, 3);
                        bubble.closePath();
                        g.draw(bubble);
                    }
                    case "user", "users" -> {
                        g.drawOval(7, 2, 7, 7);
                        g.drawArc(4, 11, 13, 14, 0, 180);
                        if (name.equals("users")) {
                            g.drawArc(15, 3, 5, 6, -80, 160);
                            g.drawArc(17, 11, 5, 10, -20, 100);
                        }
                    }
                    case "lock" -> {
                        g.drawRoundRect(5, 10, 12, 10, 2, 2);
                        g.drawArc(8, 3, 6, 12, 0, 180);
                        g.fillOval(10, 13, 2, 3);
                    }
                    case "heart" -> {
                        g.setColor(c.isEnabled() ? BADGE_RED : HEART_DISABLED);
                        Path2D heart = new Path2D.Float();
                        heart.moveTo(11, 18);
                        heart.curveTo(9, 16, 3, 12, 3, 8);
                        heart.curveTo(3, 4, 8, 2, 11, 6);
                        heart.curveTo(14, 2, 19, 4, 19, 8);
                        heart.curveTo(19, 12, 13, 16, 11, 18);
                        heart.closePath();
                        g.fill(heart);
                    }
                    case "game" -> {
                        g.drawRoundRect(2, 6, 18, 11, 7, 7);
                        g.drawLine(6, 11, 10, 11);
                        g.drawLine(8, 9, 8, 13);
                        g.fillOval(13, 9, 2, 2);
                        g.fillOval(16, 11, 2, 2);
                    }
                    default -> {
                        g.drawLine(5, 3, 5, 19);
                        g.drawLine(5, 3, 11, 3);
                        g.drawLine(5, 19, 11, 19);
                        g.drawLine(10, 11, 20, 11);
                        g.drawLine(16, 7, 20, 11);
                        g.drawLine(16, 15, 20, 11);
                    }
                }
                g.dispose();
            }
        };
    }

    public static void paintStatusDot(Graphics source, int size, int innerOffset, int innerSize, boolean active) {
        Graphics2D g = graphics(source);
        g.setColor(active ? ACTIVE_BG : INACTIVE_BG);
        g.fillOval(0, 0, size, size);
        g.setColor(active ? ACTIVE_DOT : MUTED);
        g.fillOval(innerOffset, innerOffset, innerSize, innerSize);
        g.dispose();
    }

    private static void paintBubblesMark(Graphics2D g, int x, int y, double scale) {
        g.setStroke(new BasicStroke((float) (1.6 * scale), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Ellipse2D.Double(x + 2 * scale, y + 1 * scale, 9 * scale, 9 * scale));
        g.draw(new Ellipse2D.Double(x + 11 * scale, y + 11 * scale, 8 * scale, 8 * scale));
        g.draw(new Ellipse2D.Double(x + 1 * scale, y + 15 * scale, 4 * scale, 4 * scale));
    }

    public static void logo(Graphics2D g, int x, int y, Color c, int size) {
        g.setColor(c);
        paintBubblesMark(g, x, y, 1.45);
        g.setFont(UiFonts.logo(size));
        g.drawString("Bubbling", x + 41, y + 24);
    }

    // 리소스 로고 이미지를 해상도별(16~256px) 창 아이콘 목록으로 1회 캐싱
    public static synchronized List<Image> appIcons() {
        if (cachedAppIcons != null) {
            return cachedAppIcons;
        }
        BufferedImage base = loadLogoImage();
        int[] sizes = {16, 32, 48, 64, 128, 256};
        List<Image> icons = new ArrayList<>(sizes.length);
        for (int size : sizes) {
            if (base.getWidth() == size && base.getHeight() == size) {
                icons.add(base);
                continue;
            }
            BufferedImage scaled = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = scaled.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                    java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.drawImage(base, 0, 0, size, size, null);
            g.dispose();
            icons.add(scaled);
        }
        cachedAppIcons = List.copyOf(icons);
        return cachedAppIcons;
    }

    private static BufferedImage loadLogoImage() {
        try (InputStream stream = UiIcons.class.getResourceAsStream("/images/logo.png")) {
            if (stream != null) {
                BufferedImage loaded = ImageIO.read(stream);
                if (loaded != null) {
                    return loaded;
                }
            }
        } catch (IOException ignored) {
            // Fall back to procedural 3-bubble rendering when resource loading fails.
        }
        BufferedImage fallback = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = graphics(fallback.createGraphics());
        g.setColor(PURPLE);
        paintBubblesMark(g, 22, 22, 10.6);
        g.dispose();
        return fallback;
    }
}
