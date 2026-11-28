package mommy.client.fps;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeMap.Zone;

/**
 * 탈출 맵 평면도 그림 (build/escape-shots/map_F1.png, map_B1.png). 화면 없이 Java2D 로만 그린다.
 * 방 이름, 소품(충돌 상자), 열쇠 후보(금색 번호), 출구 문·뒷골목, 계단, 전등, 추격자 출발 자리를 한 장에.
 * (담당: 허윤)
 */
class EscapeMapPictureTest {

    private static final int S = 16; // 1 m = 16 px

    @Test
    void drawFloorPlans() throws Exception {
        EscapeMap map = EscapeMap.get();
        File dir = new File("build/escape-shots");
        dir.mkdirs();
        for (int level = 0; level < 2; level++) {
            File f = new File(dir, level == EscapeMap.F1 ? "map_F1.png" : "map_B1.png");
            ImageIO.write(draw(map, level), "png", f);
            assertTrue(f.length() > 1000);
        }
    }

    private static BufferedImage draw(EscapeMap map, int level) {
        int w = EscapeMap.W * S, h = EscapeMap.H * S + 40;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x15121a));
        g.fillRect(0, 0, w, h);
        Map<Zone, double[]> centers = new HashMap<>();
        for (int cz = 0; cz < EscapeMap.H; cz++) {
            for (int cx = 0; cx < EscapeMap.W; cx++) {
                Zone zn = map.zone(level, cx, cz);
                if (zn == Zone.SOLID) continue;
                g.setColor(color(zn));
                g.fillRect(cx * S, cz * S, S, S);
                if (map.ceilingAt(level, cx, cz) < EscapeMap.ceilOf(level) - 0.1) { // 출입구 표시
                    g.setColor(new Color(255, 255, 255, 40));
                    g.fillRect(cx * S + 3, cz * S + 3, S - 6, S - 6);
                }
                double[] c = centers.computeIfAbsent(zn, z -> new double[3]);
                c[0] += cx + 0.5;
                c[1] += cz + 0.5;
                c[2]++;
            }
        }
        // 계단 비탈 (어두울수록 아래)
        EscapeMap.Stair st = map.stair();
        for (int cz = st.z0(); cz <= st.z1(); cz++) {
            double t = (cz - st.z0()) / st.length();
            g.setColor(new Color(0, 0, 0, (int) (40 + 150 * t)));
            g.fillRect(st.x0() * S, cz * S, (st.x1() - st.x0() + 1) * S, S);
        }
        // 소품 (이 층 바닥 근처에 있는 충돌 상자)
        g.setColor(new Color(0x2a2430));
        for (EscapeMap.Box b : map.solids()) {
            if (EscapeMap.levelOf(b.y0() + 0.01) != level) continue;
            g.fill(new Rectangle2D.Double(b.x0() * S, b.z0() * S, (b.x1() - b.x0()) * S, (b.z1() - b.z0()) * S));
        }
        // 전등
        for (EscapeMap.Lamp L : map.lamps()) {
            if (L.level() != level) continue;
            g.setColor(new Color(L.rgb() | 0x40000000, true));
            double r = L.radius() * S * 0.35;
            g.fill(new Ellipse2D.Double(L.x() * S - r, L.z() * S - r, 2 * r, 2 * r));
            g.setColor(new Color(L.rgb()));
            g.fill(new Ellipse2D.Double(L.x() * S - 3, L.z() * S - 3, 6, 6));
        }
        // 방 이름
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        for (Map.Entry<Zone, double[]> e : centers.entrySet()) {
            if (e.getKey() == Zone.DOOR || e.getKey() == Zone.STAIR) continue;
            double[] c = e.getValue();
            String label = e.getKey().label;
            int tw = g.getFontMetrics().stringWidth(label);
            g.setColor(new Color(255, 255, 255, 200));
            g.drawString(label, (int) (c[0] / c[2] * S) - tw / 2, (int) (c[1] / c[2] * S));
        }
        // 출구 문·출구 구역
        if (level == EscapeMap.F1) {
            g.setColor(new Color(0x30e060));
            g.setStroke(new BasicStroke(3));
            EscapeMap.Box ez = EscapeMap.EXIT_ZONE;
            g.draw(new Rectangle2D.Double(ez.x0() * S, ez.z0() * S, (ez.x1() - ez.x0()) * S, (ez.z1() - ez.z0()) * S));
            g.drawString("출구 구역", (int) (ez.x0() * S) + 6, (int) (ez.z0() * S) + 16);
            g.fillRect(EscapeMap.DOOR_CX * S, EscapeMap.DOOR_CZ0 * S, S, (EscapeMap.DOOR_CZ1 - EscapeMap.DOOR_CZ0 + 1) * S);
            // 시작 자리
            g.setColor(new Color(0xe8c170));
            g.fill(new Ellipse2D.Double(EscapeMap.START_X * S - 6, EscapeMap.START_Z * S - 6, 12, 12));
            g.drawString("시작 ↑", (int) (EscapeMap.START_X * S) + 8, (int) (EscapeMap.START_Z * S) + 4);
        }
        // 열쇠 후보
        for (EscapeMap.KeySpot k : map.keySpots()) {
            if (EscapeMap.levelOf(k.y()) != level) continue;
            g.setColor(new Color(0xffd23a));
            g.fill(new Ellipse2D.Double(k.x() * S - 7, k.z() * S - 7, 14, 14));
            g.setColor(Color.BLACK);
            g.drawString(String.valueOf(k.index()), (int) (k.x() * S) - 4, (int) (k.z() * S) + 5);
        }
        // 추격자 출발 자리
        g.setStroke(new BasicStroke(2.5f));
        for (EscapeMap.ChaserSpawn c : map.chaserSpawns()) {
            if (c.level() != level) continue;
            g.setColor(c.frenzyOnly() ? new Color(0xff5050) : new Color(0xc080ff));
            double x = c.x() * S, z = c.z() * S;
            g.drawLine((int) x - 6, (int) z - 6, (int) x + 6, (int) z + 6);
            g.drawLine((int) x - 6, (int) z + 6, (int) x + 6, (int) z - 6);
            g.drawString(c.id() + " " + c.kind(), (int) x + 8, (int) z - 6);
        }
        g.setColor(new Color(0xe8e2ea));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        g.drawString((level == EscapeMap.F1 ? "1층" : "지하") + "  ·  1칸 = 1 m  ·  금색 = 열쇠 후보  ·  보라 X = 처음부터 있는 인형  ·  빨강 X = 광란 때 나타남"
                + "  ·  어두운 띠 = 계단(남쪽으로 내려감)", 10, h - 14);
        g.dispose();
        return img;
    }

    private static Color color(Zone zn) {
        return switch (zn) {
            case HALL -> new Color(0x6e3a30);
            case LOBBY -> new Color(0x7a2a30);
            case STAGE -> new Color(0x4a2a40);
            case STAFF -> new Color(0x5a5a40);
            case PLAY -> new Color(0x2c3f78);
            case PARTY -> new Color(0x7a2c44);
            case KITCHEN -> new Color(0x7a7a70);
            case OFFICE -> new Color(0x6a4a2c);
            case CORRIDOR, B_CORRIDOR -> new Color(0x4a5a48);
            case STORAGE -> new Color(0x5a5550);
            case RESTROOM -> new Color(0x5a7888);
            case STAIR -> new Color(0x8a8070);
            case DOOR -> new Color(0x30e060);
            case OUTSIDE -> new Color(0x30343c);
            case DOLLROOM -> new Color(0x5a3a48);
            case WORKSHOP -> new Color(0x6a2a24);
            case FREEZER -> new Color(0x587890);
            case BOILER -> new Color(0x7a4a24);
            case ELECTRIC -> new Color(0x3a5a3a);
            default -> Color.DARK_GRAY;
        };
    }
}
