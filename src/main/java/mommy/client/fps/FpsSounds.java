package mommy.client.fps;

import java.util.HashMap;
import java.util.Map;

import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeMap.Surface;
import mommy.common.escape.EscapeMap.Zone;
import mommy.common.escape.EscapeRules;

/**
 * 3D 탈출의 소리 이름 정하기: 바닥 재질(발소리·착지음), 주먹 타격음 분류, 거리에 따른 크기.
 *
 * 바닥 재질 여섯 가지 (파일 이름 step_재질1~4.wav, land_재질1~4.wav)
 *   wood     박사 방·무대·계단·인형 창고(마루)          tile   주방·화장실·식당 홀
 *   carpet   파티룸·놀이방·입구 로비                   concrete 복도·직원 통로·창고·지하 복도·작업실·보일러실·전기실
 *   metal    냉동 창고                                 gravel 뒷골목
 *   소품 위에 올라서 있으면 그 소품 겉면으로 (나무 상자 → wood, 쇠 선반 → metal …)
 *
 * 타격음 분류 (파일 이름 punch_분류1~4.wav, 아무것도 안 맞으면 swing1~4.wav)
 *   wood 나무·나무 문 · metal 쇠·녹·사슬·성에 · box 종이 상자 · wall 벽·콘크리트·벽돌·타일·도자기·거울
 *   soft 천·공·인형 얼굴·식탁보 · plastic 플라스틱
 * 소리 파일이 없으면 SoundManager 가 합성 소리로 대신한다 (죽지 않음).
 *
 * 담당: 허윤(조작·화면)
 */
public final class FpsSounds {

    private FpsSounds() {
    }

    /** 바닥 재질 이름 (파일 이름에 그대로 쓰인다) */
    public static final String WOOD = "wood", TILE = "tile", CARPET = "carpet", CONCRETE = "concrete", METAL = "metal", GRAVEL = "gravel";

    /** 구역의 바닥 재질 */
    public static String floorOf(Zone zone) {
        if (zone == null) return CONCRETE;
        return switch (zone) {
            case OFFICE, STAGE, STAIR, DOLLROOM -> WOOD;
            case KITCHEN, RESTROOM, HALL -> TILE;
            case PARTY, PLAY, LOBBY -> CARPET;
            case FREEZER -> METAL;
            case OUTSIDE -> GRAVEL;
            default -> CONCRETE; // 복도·직원 통로·창고·문·지하 복도·작업실·보일러실·전기실
        };
    }

    /** 올라선 소품 겉면의 발소리 재질 */
    public static String floorOfSurface(Surface s) {
        if (s == null) return CONCRETE;
        return switch (s) {
            case WOOD, DARK_WOOD, DOOR_WOOD, CARDBOARD -> WOOD;
            case METAL, RUSTY, CHAIN, FROST -> METAL;
            case FABRIC_PINK, FABRIC_BLUE, FABRIC_BROWN, FABRIC_CREAM, BALLS, TABLECLOTH, DOLL_FACE -> CARPET;
            case WHITE_TILE, PORCELAIN, MIRROR, PLASTIC_RED, PLASTIC_YELLOW, PLASTIC_BLUE, PLASTIC_GREEN -> TILE;
            default -> CONCRETE;
        };
    }

    /** 발밑 재질: 소품 위면 그 소품, 아니면 그 칸 구역 */
    public static String floorUnder(EscapeMap map, double x, double y, double z) {
        EscapeMap.Box top = FpsPhysics.standingBox(map, x, z, y + 0.01);
        if (top != null && Math.abs(top.y1() - y) < 0.05) {
            Surface s = surfaceOf(map, top);
            if (s != null) return floorOfSurface(s);
        }
        return floorOf(map.zoneAt(x, y, z));
    }

    /** 소품 겉면 → 주먹 타격음 분류 */
    public static String punchOf(Surface s) {
        if (s == null) return "wall";
        return switch (s) {
            case WOOD, DARK_WOOD, DOOR_WOOD -> "wood";
            case METAL, RUSTY, CHAIN, FROST -> "metal";
            case CARDBOARD -> "box";
            case FABRIC_PINK, FABRIC_BLUE, FABRIC_BROWN, FABRIC_CREAM, BALLS, DOLL_FACE, TABLECLOTH -> "soft";
            case PLASTIC_RED, PLASTIC_YELLOW, PLASTIC_BLUE, PLASTIC_GREEN, SCREEN_GLOW -> "plastic";
            default -> "wall"; // 콘크리트·벽돌·흰 타일·도자기·거울·검은 것·포스터·간판·전구
        };
    }

    /** 바닥 재질 → 주먹으로 바닥을 쳤을 때 분류 */
    public static String punchOfFloor(String floor) {
        return switch (floor) {
            case WOOD -> "wood";
            case CARPET -> "soft";
            case METAL -> "metal";
            default -> "wall";
        };
    }

    /** 벽 칸(구역 경계)을 쳤을 때 분류: 냉동 창고 벽은 쇠판, 나머지는 벽 */
    public static String punchOfWall(Zone standingIn) {
        return standingIn == Zone.FREEZER ? "metal" : "wall";
    }

    /** 추격자·사람을 쳤을 때 분류 (게임에 주는 효과는 없고 소리만) */
    public static String punchOfCharacter(String kind) {
        if (kind == null) return "soft";
        return switch (kind) {
            case "PORCELAIN" -> "wall";   // 도자기 인형: 딱딱하다
            case "ROLYPOLY" -> "plastic"; // 오뚝이: 속 빈 플라스틱
            default -> "soft";            // 토끼·조각 인형·박사·사람
        };
    }

    /** 휘두르기 소리 이름: 맞았으면 punch_분류, 아니면 swing */
    public static String swingSound(String kind) {
        return kind == null || EscapeRules.SWING_NONE.equals(kind) ? "swing" : "punch_" + kind;
    }

    public static String stepSound(String floor) {
        return "step_" + floor;
    }

    public static String landSound(String floor) {
        return "land_" + floor;
    }

    /**
     * 멀리서 난 소리의 크기 0~1: 가까우면 1, HEAR_RANGE_M 에서 0. 다른 층이면 많이, 벽 너머면 조금 작게.
     * @param sameLevel 같은 층인지
     * @param clear     벽에 안 가렸는지
     */
    public static double distanceVolume(double distance, boolean sameLevel, boolean clear) {
        double k = 1 - distance / EscapeRules.HEAR_RANGE_M;
        if (k <= 0) return 0;
        k = k * k;
        if (!sameLevel) k *= 0.3;
        else if (!clear) k *= 0.55;
        return k;
    }

    /**
     * 좌우 위치 -1(왼쪽) ~ 1(오른쪽): 내가 yaw 를 보고 있을 때 (dx, dz) 쪽 소리.
     * 완전히 한쪽 귀로만 들리면 어색해서 0.7 까지만.
     */
    public static double pan(double yawDeg, double dx, double dz) {
        double d = Math.hypot(dx, dz);
        if (d < 1e-6) return 0;
        double yawR = Math.toRadians(yawDeg);
        double side = (dx * Math.cos(yawR) + dz * Math.sin(yawR)) / d;
        return Math.max(-1, Math.min(1, side)) * 0.7;
    }

    // ------------------------------------------------------------------
    // 소품 상자 → 겉면 (맵의 block 은 그림 상자와 충돌 상자를 같은 크기로 넣는다)
    // ------------------------------------------------------------------

    private static Map<EscapeMap.Box, Surface> surfaces;

    /** 충돌 상자의 겉면 (그림 상자 중 같은 크기). 없으면 null */
    public static synchronized Surface surfaceOf(EscapeMap map, EscapeMap.Box box) {
        if (surfaces == null) {
            Map<EscapeMap.Box, Surface> m = new HashMap<>();
            for (EscapeMap.Part p : map.parts()) m.putIfAbsent(p.box(), p.surface());
            surfaces = m;
        }
        return surfaces.get(box);
    }
}
