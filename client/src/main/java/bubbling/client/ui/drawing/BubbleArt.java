package bubbling.client.ui.drawing;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;
import static bubbling.client.ui.style.Styles.*;

// 카테고리별 반투명 비눗방울 렌더링 (LRU 이미지 캐시로 이동 중 반복 그리기 최적화)
public final class BubbleArt {
    private static final int SIDE_PAD = 16;
    private static final int TOP_PAD = 16;
    private static final int BOTTOM_PAD = 26;
    private static final int MAX_CACHE_ENTRIES = 96;
    private static final String[][] COLORS = {
        {
            // 0: DAILY (일상 — Sky Blue)
            "d7efff", "94cfef", "71b2d9"
        }, {
            // 1: RELATIONSHIP (관계 — Warm Peach)
            "ffebda", "f6be99", "e29d7b"
        }, {
            // 2: CAREER (진로 — Lavender Purple)
            "dccfff", "a88bf5", "7d5bd6"
        }, {
            // 3: STUDY (학업 — Meadow Green)
            "e2f7d4", "a6de8c", "75bc5a"
        }, {
            // 4: FAMILY (가족 — Fresh Mint)
            "daf9f1", "91ddca", "68beaa"
        }, {
            // 5: LOVE (연애 — Blossom Pink)
            "ffdde9", "f6a8c4", "e183a9"
        }, {
            // 6: WORK (직장 — Periwinkle Indigo)
            "dbe3ff", "94a9f2", "657cd6"
        }, {
            // 7: EMOTION (감정 — Soft Lemon)
            "fff5c4", "f3d970", "d8b742"
        }, {
            // 8: ETC (기타 — Pearl Silver)
            "eaedf5", "bfc8d9", "94a0b8"
        }
    };

    // 크기 / 색상 / 선택 여부 / 배율 조합별 LRU 캐시 (부유 애니메이션 버벅임 방지)
    private record SpriteKey(int size, int tintIndex, boolean selected, int scaleKey) {}

    private static final Map<SpriteKey, BufferedImage> CACHE = new LinkedHashMap<>(96, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<SpriteKey, BufferedImage> eldest) {
            return size() > MAX_CACHE_ENTRIES;
        }
    };

    private BubbleArt() {
    }

    public static int paletteCount() {
        return COLORS.length;
    }

    private static Color alpha(String hex, int alpha) {
        Color c = color(hex);
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
    }

    // 캐시에 비눗방울 이미지가 있으면 재사용하고 없을 때만 새로 그려 등록
    public static void paint(Graphics2D g, int x, int y, int s, int tint, boolean selected) {
        if (s <= 0) {
            return;
        }
        int tintIndex = Math.floorMod(tint, COLORS.length);
        AffineTransform tx = g.getTransform();
        double rawScale = Math.max(Math.hypot(tx.getScaleX(), tx.getShearY()),
                Math.hypot(tx.getScaleY(), tx.getShearX()));
        double scale = Math.clamp(rawScale, 1.0, 4.0);
        int scaleKey = (int) Math.round(scale * 100);
        SpriteKey key = new SpriteKey(s, tintIndex, selected, scaleKey);
        BufferedImage sprite;
        synchronized (CACHE) {
            sprite = CACHE.get(key);
        }
        if (sprite == null) {
            double effectiveScale = scaleKey / 100.0;
            int pixelW = Math.max(1, (int) Math.ceil((s + SIDE_PAD * 2) * effectiveScale));
            int pixelH = Math.max(1, (int) Math.ceil((s + TOP_PAD + BOTTOM_PAD) * effectiveScale));
            BufferedImage created = new BufferedImage(pixelW, pixelH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D ig = graphics(created.createGraphics());
            ig.scale(effectiveScale, effectiveScale);
            paintUncached(ig, SIDE_PAD, TOP_PAD, s, tintIndex, selected);
            ig.dispose();
            synchronized (CACHE) {
                sprite = CACHE.computeIfAbsent(key, ignored -> created);
            }
        }
        Graphics2D copy = (Graphics2D) g.create();
        copy.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        copy.drawImage(sprite, x - SIDE_PAD, y - TOP_PAD, s + SIDE_PAD * 2, s + TOP_PAD + BOTTOM_PAD, null);
        copy.dispose();
    }

    private static void paintUncached(Graphics2D g, int x, int y, int s, int tintIndex, boolean selected) {
        String[] c = COLORS[tintIndex];
        for (int k = 28; k > 0; k -= 2) {
            g.setColor(new Color(95, 72, 150, selected ? 2 : 1));
            g.fill(new Ellipse2D.Float(x - k / 2f, y + 10 - k / 2f, s + k, s + k));
        }
        Shape orb = new Ellipse2D.Float(x, y, s, s);
        g.setPaint(new RadialGradientPaint(x + s * .28f, y + s * .22f, s * .85f, new float[] {
            0, .04f, .34f, .76f, 1
        }, new Color[] {
            new Color(255, 255, 255, 242), new Color(255, 255, 255, 242), alpha(c[0], 212), alpha(c[1], 136), alpha(c[2],
                    94)
        }));
        g.fill(orb);
        Shape clip = g.getClip();
        g.clip(orb);
        g.setPaint(new RadialGradientPaint(x + s * .36f, y + s * .3f, s * .8f, new float[] {
            0, .72f, 1
        }, new Color[] {
            new Color(255, 255, 255, 0), new Color(255, 255, 255, 0), new Color(110, 80, 180, 18)
        }));
        g.fill(orb);
        g.setClip(clip);
        g.setStroke(new BasicStroke(1));
        g.setColor(new Color(255, 255, 255, 199));
        g.draw(orb);
        g.setColor(new Color(255, 255, 255, 87));
        g.drawOval(x + 5, y + 5, s - 10, s - 10);
        var transform = g.getTransform();
        g.rotate(Math.toRadians(- 25), x + s * .35, y + s * .195);
        g.setColor(new Color(255, 255, 255, 184));
        g.fill(new Ellipse2D.Double(x + s * .25, y + s * .14, s * .20, s * .11));
        g.setTransform(transform);
        if (selected) {
            g.setColor(new Color(124, 77, 255, 28));
            g.setStroke(new BasicStroke(3));
            g.drawOval(x - 2, y - 2, s + 4, s + 4);
        }
    }
}
