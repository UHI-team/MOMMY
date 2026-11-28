package mommy.client.fps;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

import mommy.client.ui.UiFonts;
import mommy.common.escape.EscapeMap.Surface;
import mommy.common.escape.EscapeMap.Zone;

/**
 * 3D 탈출 맵의 바닥·벽·천장·소품 겉그림을 코드로 만든다 (그림 파일 없이). 원작 게임 그림은 쓰지 않는다.
 *
 * 모든 그림은 "월드 좌표(m) → 색" 함수라서 면이 여러 개로 나뉘어도 무늬가 이어진다.
 *   벽: u = 벽을 따라간 거리(x 또는 z), v = 높이 y
 *   바닥·천장: u = x, v = z
 * 글씨·얼굴처럼 한 면에만 그리는 것은 decal() 이 그 면 크기의 그림을 만든다.
 *
 * 색은 0xRRGGBB. 빛은 WorldMeshBuilder 가 곱한다(여기는 "불을 다 켰을 때 보이는 색").
 *
 * 담당: 허윤(화면)
 */
final class SurfaceArt {

    private SurfaceArt() {
    }

    // ==================================================================
    // 노이즈 (값 노이즈)
    // ==================================================================

    static double hash(int x, int y, int z) {
        long h = x * 374761393L + y * 668265263L + z * 2147483647L + 0x9E3779B9L;
        h = (h ^ (h >>> 13)) * 1274126177L;
        h ^= (h >>> 16);
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    static double noise(double x, double y, int seed) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
        double fx = x - xi, fy = y - yi;
        double u = fx * fx * (3 - 2 * fx), v = fy * fy * (3 - 2 * fy);
        double a = hash(xi, yi, seed), b = hash(xi + 1, yi, seed), c = hash(xi, yi + 1, seed), d = hash(xi + 1, yi + 1, seed);
        return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
    }

    static double fbm(double x, double y, int seed) {
        return noise(x, y, seed) * 0.5 + noise(x * 2.1, y * 2.1, seed + 7) * 0.3 + noise(x * 4.3, y * 4.3, seed + 13) * 0.2;
    }

    static int rgb(double r, double g, double b) {
        return (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    static int clamp255(double c) {
        return (int) Math.max(0, Math.min(255, Math.round(c)));
    }

    static int mul(int c, double k) {
        return rgb(((c >> 16) & 255) * k, ((c >> 8) & 255) * k, (c & 255) * k);
    }

    static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        return rgb(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t,
                ((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t,
                (a & 255) * (1 - t) + (b & 255) * t);
    }

    /** 얼룩·때: 낮은 주파수 노이즈로 어둡게 */
    static int grime(int c, double u, double v, int seed, double amount) {
        double n = fbm(u * 0.9, v * 0.9, seed);
        double k = 1 - amount * Math.max(0, n - 0.35) * 1.6;
        double speck = hash((int) Math.floor(u * 37), (int) Math.floor(v * 37), seed + 3) > 0.985 ? 0.6 : 1.0;
        return mul(c, k * speck);
    }

    // ==================================================================
    // 바닥
    // ==================================================================

    static int floor(Zone zone, double x, double z) {
        return switch (zone) {
            case HALL -> {
                boolean dark = (((int) Math.floor(x * 2) + (int) Math.floor(z * 2)) & 1) == 0;
                int c = dark ? 0x6e3328 : 0xbcae8e;
                if (grout(x * 2, z * 2, 0.04)) c = 0x3a302a;
                yield grime(c, x, z, 11, 0.55);
            }
            case LOBBY -> { // 붉은 카펫 + 다이아몬드 무늬
                double fx = (x * 1.25) % 1, fz = (z * 1.25) % 1;
                int c = Math.abs(fx - 0.5) + Math.abs(fz - 0.5) < 0.18 ? 0xb08a3a : 0x6a1e22;
                yield grime(mul(c, 0.9 + 0.12 * hash((int) (x * 30), (int) (z * 30), 8)), x, z, 9, 0.55);
            }
            case STAGE -> planks(z, x, 0x5a3a22, 10);
            case STAFF -> grime(mix(0x6a6458, 0x7a7466, noise(x * 0.7, z * 0.7, 27)), x, z, 28, 0.6);
            case PLAY -> {
                int c = 0x2c3f78;
                double n = noise(x * 1.7, z * 1.7, 5);
                if (n > 0.72) c = 0xd2b43a; else if (n < 0.22) c = 0xb04a5a;
                yield grime(mul(c, 0.85 + 0.15 * hash((int) (x * 40), (int) (z * 40), 2)), x, z, 12, 0.5);
            }
            case PARTY -> {
                int c = 0x5c1f2c;
                if (hash((int) Math.floor(x * 9), (int) Math.floor(z * 9), 4) > 0.93) c = (int) (hash((int) (x * 9), (int) (z * 9), 6) * 3) == 0 ? 0xe8c24a : 0x6ac0d8;
                yield grime(c, x, z, 13, 0.45);
            }
            case KITCHEN -> tiles(x, z, 0.25, 0xd8d6cc, 0x9a968a, 14, 0.7);
            case RESTROOM -> tiles(x, z, 0.2, 0xa9c4d2, 0x6e8590, 15, 0.6);
            case OFFICE, DOLLROOM -> planks(x, z, zone == Zone.OFFICE ? 0x7a4e2c : 0x4e3420, 16);
            case CORRIDOR, DOOR -> grime(mix(0x5b6656, 0x6d7a68, noise(x * 0.6, z * 0.6, 3)), x, z, 17, 0.7);
            case STAIR -> grime(0x6a6258, x, z, 18, 0.5);
            case OUTSIDE -> {
                double n = fbm(x * 3, z * 3, 19);
                int c = mix(0x2a2c30, 0x45484e, n);
                if (noise(x * 0.4, z * 0.4, 20) > 0.68) c = mix(c, 0x1a2230, 0.6); // 물웅덩이
                yield c;
            }
            case FREEZER -> {
                int c = 0x8c949c;
                double fx = (x * 6) % 1, fz = (z * 6) % 1;
                if (Math.abs(fx - fz) < 0.12 || Math.abs(fx + fz - 1) < 0.12) c = 0xa8b2ba;
                yield grime(mix(c, 0xd8e8f4, 0.25 * noise(x, z, 21)), x, z, 22, 0.4);
            }
            case WORKSHOP -> {
                int c = concrete(x, z, 23, 0x5e5850);
                if (fbm(x * 0.5, z * 0.5, 24) > 0.66) c = mix(c, 0x2a1a14, 0.55); // 기름 얼룩
                yield c;
            }
            default -> {
                int c = concrete(x, z, 25, 0x5c5a56);
                if (fbm(x * 0.35, z * 0.35, 26) > 0.7) c = mix(c, 0x25292c, 0.5); // 젖은 자국
                yield c;
            }
        };
    }

    private static boolean grout(double a, double b, double w) {
        double fa = a - Math.floor(a), fb = b - Math.floor(b);
        return fa < w || fb < w;
    }

    private static int tiles(double u, double v, double size, int tile, int groutColor, int seed, double dirt) {
        double a = u / size, b = v / size;
        if (grout(a, b, 0.07)) return grime(groutColor, u, v, seed, dirt);
        double var = hash((int) Math.floor(a), (int) Math.floor(b), seed);
        int c = mul(tile, 0.9 + 0.12 * var);
        if (var > 0.94) c = mul(c, 0.7); // 깨진 타일
        return grime(c, u, v, seed, dirt);
    }

    private static int planks(double u, double v, int base, int seed) {
        double row = Math.floor(v / 0.16);
        double off = hash((int) row, 0, seed) * 3;
        double board = Math.floor((u + off) / 1.3);
        double var = hash((int) row, (int) board, seed + 1);
        int c = mul(base, 0.8 + 0.3 * var);
        double grain = noise(u * 9 + row * 3, v * 40, seed + 2);
        c = mul(c, 0.88 + 0.18 * grain);
        if ((v / 0.16) - row < 0.06 || ((u + off) / 1.3) - board < 0.012) c = mul(c, 0.45);
        return grime(c, u, v, seed + 3, 0.5);
    }

    private static int concrete(double u, double v, int seed, int base) {
        double n = fbm(u * 2.2, v * 2.2, seed);
        int c = mul(base, 0.82 + 0.3 * n);
        double crack = Math.abs(noise(u * 1.3, v * 1.3, seed + 5) - 0.5);
        if (crack < 0.012) c = mul(c, 0.55);
        return c;
    }

    // ==================================================================
    // 벽 (u = 벽을 따라간 거리, v = 높이 y, level 바닥에서 h = 바닥 위 높이)
    // ==================================================================

    static int wall(Zone zone, double u, double y, double h) {
        return switch (zone) {
            case STAGE -> { // 검붉은 벨벳 벽
                double fold = Math.sin(u * 9) * 0.5 + 0.5;
                yield grime(mix(0x3a0a10, 0x6a1820, fold * 0.7), u, h, 29, 0.4);
            }
            case HALL, LOBBY -> {
                if (h < 1.0) yield planksVertical(u, h, 0x5a3622, 31);
                if (h < 1.06) yield 0x3a2418;
                double s = (u * 2.5) % 1;
                int c = s < 0.5 ? 0xb8963e : 0x8a3a2e;
                if (Math.abs(s - 0.5) < 0.03 || s < 0.03) c = 0x6a5a30;
                c = peel(c, u, h, 32, 0xa49a82);
                yield grime(c, u, h * 1.5, 33, 0.7);
            }
            case PLAY -> {
                int c = 0x6f9cc8;
                double cloud = noise(u * 0.9, h * 1.6, 34);
                if (h > 1.6 && cloud > 0.66) c = 0xdce6ee;
                if (h < 0.9 && noise(u * 1.4, h * 3, 35) > 0.7) c = 0x7cc464; // 풀밭
                yield grime(peel(c, u, h, 36, 0x9ab0b8), u, h, 37, 0.6);
            }
            case PARTY -> {
                int c = 0xc87a96;
                double dx = (u * 3) % 1 - 0.5, dy = (h * 3) % 1 - 0.5;
                if (dx * dx + dy * dy < 0.05) c = 0xf0d6e0;
                yield grime(peel(c, u, h, 38, 0xb09aa0), u, h, 39, 0.65);
            }
            case KITCHEN, RESTROOM -> {
                if (h < 1.8) yield tiles(u, h, zone == Zone.KITCHEN ? 0.2 : 0.15, zone == Zone.KITCHEN ? 0xdedcd2 : 0x9cc0cc, 0x8a887e, 40, 0.65);
                yield grime(0xc8c4b4, u, h, 41, 0.7);
            }
            case OFFICE -> {
                if (h < 2.2) yield planksVertical(u, h, 0x4a2e1c, 42);
                yield grime(0xa89c84, u, h, 43, 0.6);
            }
            case CORRIDOR, DOOR, STAFF -> {
                int c = h < 1.1 ? 0x3e5a48 : 0xa8a088;
                if (Math.abs(h - 1.1) < 0.04) c = 0x2a2a22;
                yield grime(peel(c, u, h, 44, 0x8c8470), u, h * 1.3, 45, 0.75);
            }
            case OUTSIDE -> bricks(u, y, 0x5a2e24, 46);
            case FREEZER -> {
                double p = (u / 1.2) % 1;
                int c = p < 0.02 ? 0x6a7278 : 0xa4aeb6;
                c = mix(c, 0xe0f0ff, 0.3 * fbm(u * 2, h * 2, 47));
                yield grime(c, u, h, 48, 0.4);
            }
            case WORKSHOP, BOILER -> {
                int c = bricks(u, y, zone == Zone.WORKSHOP ? 0x4a2820 : 0x5a3a28, 49);
                if (zone == Zone.BOILER) c = mix(c, 0x6a3a18, 0.3 * noise(u, h, 50));
                yield c;
            }
            default -> blocks(u, h, 0x75716a, 51); // 창고·계단·지하: 시멘트 블록
        };
    }

    private static int peel(int c, double u, double h, int seed, int under) {
        return fbm(u * 1.6, h * 1.6, seed) > 0.72 ? under : c;
    }

    private static int planksVertical(double u, double h, int base, int seed) {
        double col = Math.floor(u / 0.18);
        double var = hash((int) col, 0, seed);
        int c = mul(base, 0.82 + 0.3 * var);
        c = mul(c, 0.9 + 0.15 * noise(u * 30, h * 4, seed + 1));
        if ((u / 0.18) - col < 0.08) c = mul(c, 0.5);
        return grime(c, u, h, seed + 2, 0.5);
    }

    private static int bricks(double u, double y, int base, int seed) {
        double row = Math.floor(y / 0.09);
        double off = (((int) row) & 1) == 0 ? 0 : 0.11;
        double col = Math.floor((u + off) / 0.22);
        boolean mortar = (y / 0.09) - row < 0.14 || ((u + off) / 0.22) - col < 0.07;
        if (mortar) return grime(0x8a8478, u, y, seed, 0.6);
        double var = hash((int) row, (int) col, seed);
        return grime(mul(base, 0.75 + 0.45 * var), u, y, seed + 1, 0.6);
    }

    private static int blocks(double u, double h, int base, int seed) {
        double row = Math.floor(h / 0.2);
        double off = (((int) row) & 1) == 0 ? 0 : 0.2;
        double col = Math.floor((u + off) / 0.4);
        boolean mortar = (h / 0.2) - row < 0.06 || ((u + off) / 0.4) - col < 0.03;
        int c = mortar ? 0x55524c : mul(base, 0.85 + 0.2 * hash((int) row, (int) col, seed));
        c = mul(c, 0.9 + 0.15 * noise(u * 8, h * 8, seed + 1));
        if (fbm(u * 0.7, h * 1.2, seed + 2) > 0.7) c = mix(c, 0x3a3e38, 0.45); // 물 자국
        return c;
    }

    // ==================================================================
    // 천장
    // ==================================================================

    static int ceiling(Zone zone, double x, double z) {
        return switch (zone) {
            case STAGE -> 0x141012;
            case HALL, LOBBY, STAFF, PLAY, PARTY, KITCHEN, OFFICE, CORRIDOR, RESTROOM, STORAGE, DOOR -> {
                double a = x / 0.6, b = z / 0.6;
                if (grout(a, b, 0.04)) yield 0x4a4844;
                int c = mul(0xb4ae9e, 0.85 + 0.15 * hash((int) Math.floor(a), (int) Math.floor(b), 60));
                if (hash((int) Math.floor(a), (int) Math.floor(b), 61) > 0.93) yield 0x141414; // 빠진 천장판
                if (fbm(x * 0.8, z * 0.8, 62) > 0.66) c = mix(c, 0x7a5a2c, 0.5); // 물 샌 자국
                yield c;
            }
            default -> concrete(x, z, 63, 0x56534e);
        };
    }

    // ==================================================================
    // 소품
    // ==================================================================

    /** 소품 겉면 기본 그림. (u, v) 는 면 위 m 좌표 */
    static int surface(Surface s, double u, double v) {
        return switch (s) {
            case WOOD -> planks(v, u, 0x8a5a32, 70);
            case DARK_WOOD, DOOR_WOOD -> planks(v, u, 0x4a3020, 71);
            case TABLECLOTH -> {
                boolean on = (((int) Math.floor(u * 6) + (int) Math.floor(v * 6)) & 1) == 0;
                yield grime(on ? 0xa82a2a : 0xd8ccb4, u, v, 72, 0.5);
            }
            case METAL -> grime(mul(0x8a9096, 0.9 + 0.15 * noise(u * 6, v * 6, 73)), u, v, 74, 0.5);
            case RUSTY -> mix(0x6a6a66, 0x7a3a18, fbm(u * 2.5, v * 2.5, 75));
            case PLASTIC_RED -> grime(0xb02828, u, v, 76, 0.4);
            case PLASTIC_YELLOW -> grime(0xd8a428, u, v, 77, 0.4);
            case PLASTIC_BLUE -> grime(0x2a4ca8, u, v, 78, 0.4);
            case PLASTIC_GREEN -> grime(0x3a7a4a, u, v, 79, 0.4);
            case FABRIC_PINK -> grime(0xd88ca8, u * 3, v * 3, 80, 0.4);
            case FABRIC_BLUE -> grime(0x6a8ac8, u * 3, v * 3, 81, 0.4);
            case FABRIC_BROWN -> grime(0x7a5236, u * 3, v * 3, 82, 0.4);
            case FABRIC_CREAM -> grime(0xd8ccae, u * 3, v * 3, 83, 0.4);
            case PORCELAIN, DOLL_FACE -> {
                int c = 0xe6dccc;
                if (Math.abs(noise(u * 9, v * 9, 84) - 0.5) < 0.015) c = 0x6a5e50; // 금
                yield c;
            }
            case CARDBOARD -> {
                int c = mul(0xa47c4a, 0.85 + 0.2 * noise(u * 3, v * 3, 85));
                if (Math.abs((v * 2.5) % 1 - 0.5) < 0.04) c = 0x8a6438; // 테이프
                yield c;
            }
            case WHITE_TILE -> tiles(u, v, 0.1, 0xe0e0da, 0xa0a09a, 86, 0.5);
            case CONCRETE -> concrete(u, v, 87, 0x7a746c);
            case BRICK -> bricks(u, v, 0x6a3424, 88);
            case BLACK -> 0x161616;
            case MIRROR -> mix(0x2a3440, 0x5a6878, fbm(u * 3, v * 3, 89));
            case BALLS -> {
                int[] colors = {0xd83a3a, 0x3a6ad8, 0xe8c23a, 0x3ab85a, 0xd87ac8};
                int i = (int) Math.floor(hash((int) Math.floor(u * 12), (int) Math.floor(v * 12), 90) * colors.length);
                double fx = (u * 12) % 1 - 0.5, fy = (v * 12) % 1 - 0.5;
                yield fx * fx + fy * fy < 0.2 ? mul(colors[i], 0.8) : 0x202020;
            }
            case FROST -> mix(0x9ab0c0, 0xeaf4fa, fbm(u * 4, v * 4, 91));
            case CHAIN -> (((int) Math.floor(u * 25)) & 1) == 0 ? 0x8a8a8a : 0x4a4a4a;
            case POSTER, BANNER_PIZZA, BANNER_BIRTHDAY, SIGN_BASEMENT, SIGN_WORKSHOP -> 0xc8bc9c;
            case SCREEN_GLOW -> mix(0x103830, 0x4ac8a8, hash((int) (u * 60), (int) (v * 60), (int) (u * 3)) * 0.8);
            case OVEN_GLOW, BOILER_GLOW -> {
                double bar = (u * 10) % 1;
                yield bar < 0.25 ? 0x201008 : mix(0xff5a10, 0xffb040, noise(u * 8, v * 8, 92));
            }
            case EXIT_SIGN -> 0x20e050;
            case BULB_WARM -> 0xffd08a;
            case BULB_RED -> 0xff5a4a;
            case BULB_COLD -> 0xc8dcff;
            case LED_PANEL -> {
                double fx = (u * 20) % 1, fy = (v * 10) % 1;
                boolean led = fx > 0.4 && fx < 0.6 && fy > 0.4 && fy < 0.6;
                int ledColor = hash((int) (u * 20), (int) (v * 10), 93) > 0.7 ? 0xff3030 : 0x30ff60;
                yield led ? ledColor : 0x2a2e30;
            }
        };
    }

    /** 스스로 빛나는 정도 (0 = 안 빛남). 빛나는 면은 어둠 속에서도 이만큼 제 색으로 보인다 */
    static double emission(Surface s) {
        return switch (s) {
            case SCREEN_GLOW -> 0.55;
            case OVEN_GLOW, BOILER_GLOW -> 0.75;
            case EXIT_SIGN -> 0.95;
            case BULB_WARM, BULB_RED, BULB_COLD -> 1.0;
            case LED_PANEL -> 0.8;
            default -> 0;
        };
    }

    /** facing 면에 따로 그림(글씨·얼굴)이 있는 재질인지 */
    static boolean hasDecal(Surface s) {
        return switch (s) {
            case POSTER, BANNER_PIZZA, BANNER_BIRTHDAY, SIGN_BASEMENT, SIGN_WORKSHOP, EXIT_SIGN, DOLL_FACE, DOOR_WOOD -> true;
            default -> false;
        };
    }

    /** 글씨·얼굴이 있는 면 그림 (w×h 픽셀, 위가 위쪽) */
    static BufferedImage decal(Surface s, int w, int h, int variant) {
        BufferedImage img = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        switch (s) {
            case BANNER_PIZZA -> {
                g.setColor(new Color(0x7a1a14));
                g.fillRect(0, 0, w, h);
                g.setColor(new Color(0xe8b84a));
                g.fillRect(0, (int) (h * 0.06), w, (int) (h * 0.05));
                g.fillRect(0, (int) (h * 0.89), w, (int) (h * 0.05));
                text(g, "HAPPY PIZZA", w / 2, (int) (h * 0.55), (int) (h * 0.5), new Color(0xf2d488), true);
                text(g, "해피 피자 · 온 가족이 행복한 곳", w / 2, (int) (h * 0.84), (int) (h * 0.17), new Color(0xe0c8a0), false);
                stains(g, w, h, 3);
            }
            case BANNER_BIRTHDAY -> {
                g.setColor(new Color(0xe8d8a8));
                g.fillRect(0, 0, w, h);
                text(g, "생일 축하해 준아", w / 2, (int) (h * 0.72), (int) (h * 0.55), new Color(0xb02a4a), true);
                stains(g, w, h, 5);
            }
            case SIGN_BASEMENT -> {
                g.setColor(new Color(0xd8c84a));
                g.fillRect(0, 0, w, h);
                g.setColor(new Color(0x1a1a1a));
                for (int i = -h; i < w; i += Math.max(4, h / 3)) g.fillPolygon(new int[]{i, i + h / 6, i + h / 6 + h / 5, i + h / 5}, new int[]{0, 0, h / 5, h / 5}, 4);
                text(g, "지하 · 관계자 외 출입 금지", w / 2, (int) (h * 0.72), (int) (h * 0.34), new Color(0x1a1a1a), true);
                stains(g, w, h, 7);
            }
            case SIGN_WORKSHOP -> {
                g.setColor(new Color(0x2a2420));
                g.fillRect(0, 0, w, h);
                text(g, "해피 박사의 작업실", w / 2, (int) (h * 0.45), (int) (h * 0.3), new Color(0xd8c8a8), true);
                text(g, "아이들에게 영원한 행복을", w / 2, (int) (h * 0.82), (int) (h * 0.2), new Color(0xa84a4a), false);
            }
            case POSTER -> {
                g.setColor(new Color(0xd8ccae));
                g.fillRect(0, 0, w, h);
                text(g, "직원 수칙", w / 2, (int) (h * 0.16), (int) (h * 0.1), new Color(0x5a2a1a), true);
                String[] lines = {"1. 아이를 웃게 하라", "2. 지하에 내려가지 마라", "3. 인형에게 말 걸지 마라", "4. 밤에는 문을 잠가라"};
                for (int i = 0; i < lines.length; i++) {
                    text(g, lines[i], w / 2, (int) (h * (0.34 + i * 0.13)), (int) (h * 0.07), new Color(0x3a2a20), false);
                }
                g.setColor(new Color(0x8a1a1a));
                g.setStroke(new BasicStroke(Math.max(1, w / 60f)));
                g.drawLine((int) (w * 0.1), (int) (h * 0.4), (int) (w * 0.9), (int) (h * 0.4)); // 2번에 빨간 줄
                stains(g, w, h, 9);
            }
            case EXIT_SIGN -> {
                g.setColor(new Color(0x18c048));
                g.fillRect(0, 0, w, h);
                g.setColor(new Color(0xeaffee));
                int r = h / 2;
                g.fillOval((int) (w * 0.12), (int) (h * 0.18), r / 2, r / 2);
                g.setStroke(new BasicStroke(Math.max(1, h / 12f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int bx = (int) (w * 0.12) + r / 4;
                g.drawLine(bx, (int) (h * 0.45), bx + r / 3, (int) (h * 0.7));
                g.drawLine(bx + r / 3, (int) (h * 0.7), bx, (int) (h * 0.9));
                g.drawLine(bx + r / 3, (int) (h * 0.7), bx + r / 2, (int) (h * 0.9));
                g.drawLine(bx - r / 4, (int) (h * 0.55), bx + r / 3, (int) (h * 0.5));
                text(g, "비상구", (int) (w * 0.62), (int) (h * 0.72), (int) (h * 0.55), new Color(0xeaffee), true);
            }
            case DOLL_FACE -> paintDollFace(g, w, h, variant);
            case DOOR_WOOD -> {
                g.setColor(new Color(0x4a3020));
                g.fillRect(0, 0, w, h);
                g.setColor(new Color(0x2a1a10));
                g.setStroke(new BasicStroke(Math.max(1, w / 50f)));
                g.drawLine(w / 2, 0, w / 2, h);
                for (int side = 0; side < 2; side++) {
                    int x0 = side * w / 2 + w / 12, pw = w / 2 - w / 6;
                    g.drawRect(x0, h / 10, pw, h / 3);
                    g.drawRect(x0, h / 2, pw, h / 3);
                }
                g.setColor(new Color(0xb89a4a));
                g.fillRect(w / 2 - w / 14, h / 2, w / 30, h / 20);
                g.fillRect(w / 2 + w / 25, h / 2, w / 30, h / 20);
                stains(g, w, h, 11);
            }
            default -> {
                g.setColor(Color.MAGENTA);
                g.fillRect(0, 0, w, h);
            }
        }
        g.dispose();
        return img;
    }

    /** (x, y) 에 w×h 로 인형 얼굴 */
    static void paintDollFaceAt(Graphics2D g, int x, int y, int w, int h, int variant) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(x, y);
        paintDollFace(g2, w, h, variant);
        g2.dispose();
    }

    /** 인형 얼굴: 단추 눈, 꿰맨 입. variant 마다 조금씩 다르다 (원작 캐릭터 없이 우리가 만든 얼굴) */
    static void paintDollFace(Graphics2D g, int w, int h, int variant) {
        g.setColor(new Color(0xe6dccc));
        g.fillRect(0, 0, w, h);
        // 볼 홍조
        g.setColor(new Color(0xe0a0a0));
        g.fill(new Ellipse2D.Double(w * 0.12, h * 0.55, w * 0.18, h * 0.12));
        g.fill(new Ellipse2D.Double(w * 0.70, h * 0.55, w * 0.18, h * 0.12));
        // 단추 눈 (하나는 짝이 안 맞게)
        double er = w * (variant == 2 ? 0.2 : 0.16);
        g.setColor(new Color(0x141414));
        g.fill(new Ellipse2D.Double(w * 0.22, h * 0.3, er, er));
        g.fill(new Ellipse2D.Double(w * 0.62, h * (variant == 1 ? 0.34 : 0.3), er * (variant == 3 ? 0.7 : 1), er * (variant == 3 ? 0.7 : 1)));
        g.setColor(new Color(0x5a5a5a));
        g.fill(new Ellipse2D.Double(w * 0.22 + er * 0.25, h * 0.3 + er * 0.25, er * 0.15, er * 0.15));
        // 꿰맨 입
        g.setColor(new Color(0x6a1a1a));
        g.setStroke(new BasicStroke(Math.max(1, w / 28f)));
        Path2D mouth = new Path2D.Double();
        mouth.moveTo(w * 0.28, h * 0.72);
        mouth.quadTo(w * 0.5, h * (variant == 0 ? 0.86 : 0.8), w * 0.72, h * 0.72);
        g.draw(mouth);
        for (int i = 0; i <= 4; i++) {
            double x = w * (0.3 + i * 0.1);
            g.drawLine((int) x, (int) (h * 0.7), (int) x, (int) (h * 0.82));
        }
    }

    private static void text(Graphics2D g, String s, int cx, int baseline, int size, Color color, boolean bold) {
        Font f = bold ? UiFonts.bold(Math.max(6, size)) : UiFonts.plain(Math.max(6, size));
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(s);
        g.setColor(new Color(0, 0, 0, 90));
        g.drawString(s, cx - tw / 2 + Math.max(1, size / 18), baseline + Math.max(1, size / 18));
        g.setColor(color);
        g.drawString(s, cx - tw / 2, baseline);
    }

    private static void stains(Graphics2D g, int w, int h, int seed) {
        for (int i = 0; i < 6; i++) {
            double r = hash(i, seed, 1) * Math.min(w, h) * 0.5;
            g.setColor(new Color(40, 25, 10, 25 + (int) (hash(i, seed, 2) * 40)));
            g.fill(new Ellipse2D.Double(hash(i, seed, 3) * w - r / 2, hash(i, seed, 4) * h - r / 2, r, r));
        }
    }
}
