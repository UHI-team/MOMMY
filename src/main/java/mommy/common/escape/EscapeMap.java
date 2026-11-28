package mommy.common.escape;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 3D 탈출 맵: 문을 닫고 갇힌 낡은 "해피 피자" 건물 (1층 + 계단으로 내려가는 지하).
 *
 * 서버(열쇠·문·출구 판정, 2단계 인형 길찾기)와 클라이언트(충돌·화면)가 같은 이 데이터를 쓴다.
 * 그림 정보(소품 재질, 전등)도 들어 있지만 서버는 읽지 않는다.
 *
 * 격자: 한 칸 = 1 m. 칸 (cx, cz) 는 x ∈ [cx, cx+1), z ∈ [cz, cz+1).
 *   층마다 칸 하나에 구역(Zone)이 있다. SOLID 는 벽(또는 흙), 나머지는 걸어 다닐 수 있는 방바닥.
 *   1층 바닥 y=0·천장 3.0, 지하 바닥 -3.6·천장 -0.4 (사이 0.4 m 는 바닥판).
 *   계단(STAIR) 칸은 두 층 모두에 있고, 바닥 높이가 북쪽 0 에서 남쪽 -3.6 까지 비탈로 이어진다
 *   (그림은 계단 모양으로 그리지만 몸은 비탈을 따라 부드럽게 오르내린다).
 *   몸의 y 가 LEVEL_SPLIT_Y(-1.8)보다 위면 1층 격자, 아래면 지하 격자로 충돌을 본다.
 *
 *   1층 (북쪽이 위)                                   지하
 *   ┌놀이방┬파티룸┐┌주방────┬사장실──┐               (식당 홀 아래) ┌인형 창고─────┐┌전기실┐
 *   ├─  ──┴─  ──┤├─  ─────┴── ──────┤                               └─  ─────  ─┘└─ ─┘
 *   │  식당 홀    ╞═════ 복도 ══════════[출구문]=골목(출구 구역)       ═════ 지하 복도 ══════╗(계단 아래)
 *   │            │┌창고┐┌화장실┐┌계단참┐                             ┌작업실┐┌냉동 창고┐┌보일러실┐
 *   │ (시작)      │└────┘└─────┘│계단↓ │
 *   └──[정문]────┘              └──────┘
 *
 * 열쇠 후보 자리 8곳(KeySpot), 잠긴 출구 문 하나(동쪽 복도 끝), 문 밖 골목이 출구 구역이다.
 *
 * 담당: 허윤(맵·화면) / 이성수(서버가 쓰는 열쇠·문·출구 자리)
 */
public final class EscapeMap {

    // ==================================================================
    // 크기·높이
    // ==================================================================

    /** 격자 크기 (칸) */
    public static final int W = 52, H = 40;
    /** 층 번호 */
    public static final int F1 = 0, B1 = 1;
    public static final double F1_FLOOR = 0.0, F1_CEIL = 3.0;
    public static final double B1_FLOOR = -3.6, B1_CEIL = -0.4;
    /** 이 높이보다 위면 1층, 아래면 지하 */
    public static final double LEVEL_SPLIT_Y = -1.8;
    /** 방과 방 사이 문틀(출입구) 위 높이 (m, 바닥에서) */
    public static final double DOORWAY_H = 2.3;
    /** 바깥 골목 벽 높이 (m). 천장이 없다(밤하늘) */
    public static final double OUTSIDE_H = 7.0;

    /** 칸의 구역 (바닥·벽 그림과 방 이름) */
    public enum Zone {
        SOLID("벽"),
        HALL("식당 홀"), PLAY("놀이방"), PARTY("파티룸"), KITCHEN("주방"), OFFICE("사장실"),
        CORRIDOR("복도"), STORAGE("창고"), RESTROOM("화장실"), STAIR("계단"), DOOR("출구 문"), OUTSIDE("뒷골목"),
        B_CORRIDOR("지하 복도"), DOLLROOM("인형 창고"), WORKSHOP("박사의 작업실"), FREEZER("냉동 창고"),
        BOILER("보일러실"), ELECTRIC("전기실");

        public final String label;

        Zone(String label) {
            this.label = label;
        }
    }

    /** 소품 겉면 재질 (그림은 클라이언트가 정한다) */
    public enum Surface {
        WOOD, DARK_WOOD, TABLECLOTH, METAL, RUSTY, PLASTIC_RED, PLASTIC_YELLOW, PLASTIC_BLUE, PLASTIC_GREEN,
        FABRIC_PINK, FABRIC_BLUE, FABRIC_BROWN, FABRIC_CREAM, PORCELAIN, DOLL_FACE, CARDBOARD, WHITE_TILE,
        CONCRETE, BRICK, BLACK, MIRROR, BALLS, FROST, POSTER, BANNER_PIZZA, BANNER_BIRTHDAY, SIGN_BASEMENT,
        SIGN_WORKSHOP, SCREEN_GLOW, OVEN_GLOW, EXIT_SIGN, BULB_WARM, BULB_RED, BULB_COLD, LED_PANEL,
        BOILER_GLOW, DOOR_WOOD, CHAIN
    }

    /** 축에 나란한 상자 (m) */
    public record Box(double x0, double y0, double z0, double x1, double y1, double z1) {
        public Box {
            if (x1 < x0 || y1 < y0 || z1 < z0) throw new IllegalArgumentException("상자 크기가 음수: " + x0 + "," + y0 + "," + z0 + " ~ " + x1 + "," + y1 + "," + z1);
        }

        public boolean contains(double x, double y, double z) {
            return x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
        }

        public double centerX() {
            return (x0 + x1) / 2;
        }

        public double centerY() {
            return (y0 + y1) / 2;
        }

        public double centerZ() {
            return (z0 + z1) / 2;
        }
    }

    /**
     * 그림용 상자 하나. facing = 얼굴·글씨를 그릴 면 (0 북 -z, 1 동 +x, 2 남 +z, 3 서 -x, -1 없음).
     * 같은 상자의 다른 면은 surface 의 기본 그림으로 그린다(DOLL_FACE 의 옆·뒤는 PORCELAIN 처럼).
     */
    public record Part(Box box, Surface surface, int facing) {
    }

    /**
     * 고정 전등 (그림에 미리 구워 넣는 빛). rgb = 0xRRGGBB, intensity 0~2, radius = 빛이 닿는 거리 (m).
     * level = 이 전등이 있는 층 (지하 천장 전구는 y 가 -1.0 쯤이라 발 높이 기준 levelOf 로는 1층이 돼 버려서 따로 적는다)
     */
    public record Lamp(double x, double y, double z, int rgb, double intensity, double radius, int level) {
    }

    /** 열쇠 후보 자리 (y = 열쇠가 놓인 면 높이) */
    public record KeySpot(int index, double x, double y, double z, String label) {
    }

    /** 장식 인형 (그림 전용). facing 은 Part 와 같은 뜻, variant 0~3 */
    public record DecorDoll(double x, double y, double z, int facing, int variant, double scale) {
    }

    /**
     * 추격자 (인형·해피 박사) 출발 자리. roam = 돌아다니는 구역들.
     * frenzyOnly = 열쇠를 집은 뒤(광란)에만 나타남. 인형은 자기 층만 다니고, 박사는 계단으로 층을 넘나든다.
     * FDOLL 에는 y 가 없어서, 클라이언트는 처음엔 이 층 바닥에 세우고 그 뒤로는 직전 높이의 층으로 이어 간다
     * (계단은 비탈이라 이어서 따라가면 층이 저절로 바뀐다).
     */
    public record ChaserSpawn(int id, String kind, int level, double x, double z, List<Zone> roam, boolean frenzyOnly) {
    }

    /** 해피 박사가 나타날 수 있는 자리 (열쇠 든 사람과 같은 층에서 적당히 먼 곳을 서버가 고른다) */
    public record DoctorSpawn(int level, double x, double z) {
    }

    /**
     * 계단: 칸 [x0..x1] × [z0..z1] (양 끝 포함). 북쪽 끝(z0) 높이 topY 에서 남쪽 끝(z1+1) 높이 bottomY 까지 내려간다.
     */
    public record Stair(int x0, int z0, int x1, int z1, double topY, double bottomY) {
        public boolean contains(double x, double z) {
            return x >= x0 && x < x1 + 1 && z >= z0 && z < z1 + 1;
        }

        public double length() {
            return z1 + 1 - z0;
        }

        /** 비탈 위 바닥 높이 (z 가 범위 밖이면 양 끝 값) */
        public double floorAt(double z) {
            double t = Math.max(0, Math.min(1, (z - z0) / length()));
            return topY + (bottomY - topY) * t;
        }

        public int steps() {
            return (int) Math.round((topY - bottomY) / 0.18);
        }
    }

    // ==================================================================
    // 데이터
    // ==================================================================

    private final Zone[][][] zones = new Zone[2][H][W];
    /** 칸마다 천장 높이를 낮춘 값 (문틀). NaN 이면 층 기본 천장 */
    private final double[][][] ceilOverride = new double[2][H][W];
    private final List<Box> solids = new ArrayList<>();
    private final List<Part> parts = new ArrayList<>();
    private final List<Lamp> lamps = new ArrayList<>();
    private final List<KeySpot> keySpots = new ArrayList<>();
    private final List<DecorDoll> dolls = new ArrayList<>();
    private final List<ChaserSpawn> chasers = List.of(
            new ChaserSpawn(1, "DOCTOR", F1, 38.5, 6.5, List.of(Zone.values()), true),
            new ChaserSpawn(2, "RABBIT", F1, 16.0, 7.5, List.of(Zone.PARTY, Zone.PLAY, Zone.HALL), false),
            new ChaserSpawn(3, "PORCELAIN", B1, 19.0, 17.5, List.of(Zone.DOLLROOM, Zone.B_CORRIDOR), false),
            new ChaserSpawn(4, "SLICE", B1, 13.0, 31.5, List.of(Zone.WORKSHOP, Zone.FREEZER, Zone.B_CORRIDOR, Zone.BOILER), false),
            new ChaserSpawn(5, "ROLYPOLY", F1, 30.0, 12.0, List.of(Zone.CORRIDOR, Zone.KITCHEN, Zone.OFFICE, Zone.STORAGE, Zone.RESTROOM), true),
            new ChaserSpawn(6, "RABBIT", B1, 35.0, 27.5, List.of(Zone.B_CORRIDOR, Zone.BOILER, Zone.ELECTRIC, Zone.FREEZER), true),
            new ChaserSpawn(7, "PORCELAIN", F1, 8.0, 23.5, List.of(Zone.HALL, Zone.PLAY, Zone.PARTY), true));
    private final List<DoctorSpawn> doctorSpawns = List.of(
            new DoctorSpawn(F1, 38.5, 6.5), new DoctorSpawn(F1, 26.5, 8.2), new DoctorSpawn(F1, 16.0, 7.5),
            new DoctorSpawn(F1, 2.5, 12.5), new DoctorSpawn(F1, 24.5, 17.5), new DoctorSpawn(F1, 40.5, 15.0),
            new DoctorSpawn(B1, 13.0, 31.5), new DoctorSpawn(B1, 39.0, 31.5), new DoctorSpawn(B1, 25.5, 31.0),
            new DoctorSpawn(B1, 19.0, 17.5), new DoctorSpawn(B1, 9.5, 27.5));
    private final Stair stair = new Stair(38, 17, 39, 26, F1_FLOOR, B1_FLOOR);

    /** 출구 문 칸 (1층) */
    public static final int DOOR_CX = 43, DOOR_CZ0 = 11, DOOR_CZ1 = 12;
    /** 출구 문 높이 (m) */
    public static final double DOOR_H = 2.4;
    /** 출구 구역: 문 밖 골목. 여기에 들어가면 "밖으로 나옴" */
    public static final Box EXIT_ZONE = new Box(45.2, -1.0, 6.0, 51.0, 5.0, 18.0);
    /** 시작 자리 (정문 안쪽, 식당 홀) 와 처음 보는 방향 (북쪽) */
    public static final double START_X = 10.0, START_Z = 26.6, START_YAW = 0;

    private static EscapeMap instance;

    /** 맵은 하나뿐이라 처음 한 번만 만든다 (스레드 안전) */
    public static synchronized EscapeMap get() {
        if (instance == null) instance = new EscapeMap();
        return instance;
    }

    private EscapeMap() {
        for (Zone[][] level : zones) {
            for (Zone[] row : level) Arrays.fill(row, Zone.SOLID);
        }
        for (double[][] level : ceilOverride) {
            for (double[] row : level) Arrays.fill(row, Double.NaN);
        }
        buildFirstFloor();
        buildBasement();
        buildStair();
        buildKeySpots();
    }

    // ==================================================================
    // 조회
    // ==================================================================

    /** y(발바닥)가 속한 층 */
    public static int levelOf(double y) {
        return y > LEVEL_SPLIT_Y ? F1 : B1;
    }

    public static double floorOf(int level) {
        return level == F1 ? F1_FLOOR : B1_FLOOR;
    }

    public static double ceilOf(int level) {
        return level == F1 ? F1_CEIL : B1_CEIL;
    }

    /** 칸의 구역. 격자 밖은 SOLID */
    public Zone zone(int level, int cx, int cz) {
        if (cx < 0 || cz < 0 || cx >= W || cz >= H || level < 0 || level > 1) return Zone.SOLID;
        return zones[level][cz][cx];
    }

    public Zone zoneAt(double x, double y, double z) {
        return zone(levelOf(y), (int) Math.floor(x), (int) Math.floor(z));
    }

    /** 걸어 들어갈 수 있는 칸인지. 출구 문 칸은 문이 열렸을 때만 */
    public boolean walkable(int level, int cx, int cz, boolean doorOpen) {
        Zone zn = zone(level, cx, cz);
        if (zn == Zone.SOLID) return false;
        return zn != Zone.DOOR || doorOpen;
    }

    /** 이 칸의 천장 높이 (문틀이면 낮다, 골목이면 OUTSIDE_H) */
    public double ceilingAt(int level, int cx, int cz) {
        if (cx < 0 || cz < 0 || cx >= W || cz >= H) return ceilOf(level);
        if (zone(level, cx, cz) == Zone.STAIR) return F1_CEIL;
        double o = ceilOverride[level][cz][cx];
        if (!Double.isNaN(o)) return o;
        if (zone(level, cx, cz) == Zone.OUTSIDE) return OUTSIDE_H;
        return ceilOf(level);
    }

    /** (x, z) 의 바닥 높이. 계단 안이면 비탈 높이 */
    public double floorAt(int level, double x, double z) {
        if (stair.contains(x, z)) return stair.floorAt(z);
        return floorOf(level);
    }

    /** 칸이 열린 높이 구간들 (그림: 이웃 칸과 비교해 벽 면을 만든다). 닫힌 칸이면 빈 배열 */
    public double[][] openIntervals(int cx, int cz) {
        boolean stairCell = zone(F1, cx, cz) == Zone.STAIR;
        if (stairCell) return new double[][]{{B1_FLOOR, F1_CEIL}};
        List<double[]> out = new ArrayList<>(2);
        if (zone(B1, cx, cz) != Zone.SOLID) out.add(new double[]{B1_FLOOR, ceilingAt(B1, cx, cz)});
        if (zone(F1, cx, cz) != Zone.SOLID) {
            double top = zone(F1, cx, cz) == Zone.DOOR ? DOOR_H : ceilingAt(F1, cx, cz);
            out.add(new double[]{F1_FLOOR, top});
        }
        return out.toArray(new double[0][]);
    }

    public Stair stair() {
        return stair;
    }

    /** 충돌 상자 (소품) */
    public List<Box> solids() {
        return Collections.unmodifiableList(solids);
    }

    /** 그림 상자 (소품) */
    public List<Part> parts() {
        return Collections.unmodifiableList(parts);
    }

    public List<Lamp> lamps() {
        return Collections.unmodifiableList(lamps);
    }

    public List<KeySpot> keySpots() {
        return Collections.unmodifiableList(keySpots);
    }

    public KeySpot keySpot(int index) {
        return (index >= 0 && index < keySpots.size()) ? keySpots.get(index) : null;
    }

    public List<DecorDoll> dolls() {
        return Collections.unmodifiableList(dolls);
    }

    /** 추격자 출발 자리 (id 1~7) */
    public List<ChaserSpawn> chaserSpawns() {
        return chasers;
    }

    /** 해피 박사가 나타날 수 있는 자리들 */
    public List<DoctorSpawn> doctorSpawns() {
        return doctorSpawns;
    }

    /** id 로 추격자 찾기 (없으면 null) */
    public ChaserSpawn chaserSpawn(int id) {
        for (ChaserSpawn c : chasers) {
            if (c.id() == id) return c;
        }
        return null;
    }

    /** 출구 문이 닫혀 있을 때의 충돌 상자 */
    public static Box doorBox() {
        return new Box(DOOR_CX, F1_FLOOR, DOOR_CZ0, DOOR_CX + 1, DOOR_H, DOOR_CZ1 + 1);
    }

    /** 출구 문 가운데 (열기 판정 기준, 문 안쪽 면 앞) */
    public static double doorX() {
        return DOOR_CX;
    }

    public static double doorZ() {
        return (DOOR_CZ0 + DOOR_CZ1 + 1) / 2.0;
    }

    /** 출구 구역 안인지 (발바닥 기준) */
    public static boolean inExitZone(double x, double y, double z) {
        return EXIT_ZONE.contains(x, y, z);
    }

    /**
     * 같은 층 두 점 사이를 벽이 가리지 않는지 (격자 칸 단위로 훑는다). 그림의 빛 굽기·2단계 인형 시야에 쓴다.
     * 문 칸은 doorOpen 일 때만 통과.
     */
    public boolean lineOfSight(int level, double ax, double az, double bx, double bz, boolean doorOpen) {
        double dx = bx - ax, dz = bz - az;
        double len = Math.hypot(dx, dz);
        int n = Math.max(1, (int) Math.ceil(len / 0.25));
        for (int i = 1; i < n; i++) {
            double t = (double) i / n;
            int cx = (int) Math.floor(ax + dx * t), cz = (int) Math.floor(az + dz * t);
            if (!walkable(level, cx, cz, doorOpen)) return false;
        }
        return true;
    }

    /** 층 하나를 글자 그림으로 (디버그·테스트). '#' 벽, '.' 바닥, 'S' 계단, 'D' 문, 'o' 골목, 'k' 열쇠 자리 */
    public String toAscii(int level) {
        StringBuilder sb = new StringBuilder();
        for (int cz = 0; cz < H; cz++) {
            for (int cx = 0; cx < W; cx++) {
                char c = switch (zone(level, cx, cz)) {
                    case SOLID -> '#';
                    case STAIR -> 'S';
                    case DOOR -> 'D';
                    case OUTSIDE -> 'o';
                    default -> '.';
                };
                for (KeySpot k : keySpots) {
                    if ((int) Math.floor(k.x()) == cx && (int) Math.floor(k.z()) == cz && levelOf(k.y()) == level) c = 'k';
                }
                sb.append(c);
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    // ==================================================================
    // 만들기 도구
    // ==================================================================

    /** 칸 직사각형을 파서 방으로 (양 끝 포함) */
    private void carve(int level, int x0, int z0, int x1, int z1, Zone zone) {
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) zones[level][z][x] = zone;
        }
    }

    /** 출입구: 파되 천장을 문틀 높이로 낮춘다 (위에 인방이 생긴다) */
    private void doorway(int level, int x0, int z0, int x1, int z1, Zone zone) {
        carve(level, x0, z0, x1, z1, zone);
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) ceilOverride[level][z][x] = floorOf(level) + DOORWAY_H;
        }
    }

    /** 그림만 (부딪히지 않음) */
    private void part(Surface s, double x0, double y0, double z0, double x1, double y1, double z1) {
        parts.add(new Part(new Box(x0, y0, z0, x1, y1, z1), s, -1));
    }

    private void part(Surface s, int facing, double x0, double y0, double z0, double x1, double y1, double z1) {
        parts.add(new Part(new Box(x0, y0, z0, x1, y1, z1), s, facing));
    }

    /** 충돌만 */
    private void solid(double x0, double y0, double z0, double x1, double y1, double z1) {
        solids.add(new Box(x0, y0, z0, x1, y1, z1));
    }

    /** 그림 + 충돌 */
    private void block(Surface s, double x0, double y0, double z0, double x1, double y1, double z1) {
        part(s, x0, y0, z0, x1, y1, z1);
        solid(x0, y0, z0, x1, y1, z1);
    }

    /** 지금 만드는 층 (lamp 가 층을 적을 때 쓴다) */
    private int buildingLevel = F1;

    private void lamp(double x, double y, double z, int rgb, double intensity, double radius) {
        lamps.add(new Lamp(x, y, z, rgb, intensity, radius, buildingLevel));
    }

    /** 천장 전구 (그림 + 빛). 지하는 천장이 낮다 */
    private void bulb(double x, double z, int level, Surface bulb, int rgb, double intensity, double radius) {
        double ceil = ceilOf(level);
        part(Surface.BLACK, x - 0.02, ceil - 0.35, z - 0.02, x + 0.02, ceil, z + 0.02); // 전선
        part(bulb, x - 0.09, ceil - 0.5, z - 0.09, x + 0.09, ceil - 0.35, z + 0.09);
        lamp(x, ceil - 0.6, z, rgb, intensity, radius);
    }

    /** 다리 넷 달린 탁자 (윗면 높이 h) */
    private void table(double x0, double z0, double x1, double z1, double h, Surface top, Surface leg, int level) {
        double y = floorOf(level);
        part(top, x0, y + h - 0.05, z0, x1, y + h, z1);
        double t = 0.06;
        part(leg, x0 + 0.05, y, z0 + 0.05, x0 + 0.05 + t, y + h - 0.05, z0 + 0.05 + t);
        part(leg, x1 - 0.05 - t, y, z0 + 0.05, x1 - 0.05, y + h - 0.05, z0 + 0.05 + t);
        part(leg, x0 + 0.05, y, z1 - 0.05 - t, x0 + 0.05 + t, y + h - 0.05, z1 - 0.05);
        part(leg, x1 - 0.05 - t, y, z1 - 0.05 - t, x1 - 0.05, y + h - 0.05, z1 - 0.05);
        solid(x0, y, z0, x1, y + h, z1);
    }

    /** 작은 의자 (등받이 쪽 = back 방향 0~3) */
    private void chair(double cx, double cz, int back, Surface s, int level) {
        double y = floorOf(level), r = 0.22;
        part(s, cx - r, y + 0.42, cz - r, cx + r, y + 0.47, cz + r);
        part(Surface.METAL, cx - 0.03, y, cz - 0.03, cx + 0.03, y + 0.42, cz + 0.03);
        switch (back) {
            case 0 -> part(s, cx - r, y + 0.47, cz - r, cx + r, y + 0.95, cz - r + 0.05);
            case 1 -> part(s, cx + r - 0.05, y + 0.47, cz - r, cx + r, y + 0.95, cz + r);
            case 2 -> part(s, cx - r, y + 0.47, cz + r - 0.05, cx + r, y + 0.95, cz + r);
            default -> part(s, cx - r, y + 0.47, cz - r, cx - r + 0.05, y + 0.95, cz + r);
        }
        solid(cx - r, y, cz - r, cx + r, y + 0.95, cz + r);
    }

    /**
     * 선반: 바닥에서 levels 단, 깊이 방향은 alongX 면 z, 아니면 x.
     * dollsFacing: 선반 위에 인형을 앉힐 방향들(0~3), 비면 인형 없음. 인형은 variant 를 돌려 가며 앉힌다.
     */
    private void shelf(double x0, double z0, double x1, double z1, int levels, double h, Surface s, int level,
                       int dollSeed, int... dollsFacing) {
        double y = floorOf(level);
        double post = 0.06;
        // 기둥 넷
        part(s, x0, y, z0, x0 + post, y + h, z0 + post);
        part(s, x1 - post, y, z0, x1, y + h, z0 + post);
        part(s, x0, y, z1 - post, x0 + post, y + h, z1);
        part(s, x1 - post, y, z1 - post, x1, y + h, z1);
        double step = (h - 0.1) / (levels - 1);
        for (int i = 0; i < levels; i++) {
            double by = y + 0.08 + i * step;
            part(s, x0, by - 0.03, z0, x1, by, z1);
            // 인형은 맨 아래·맨 위 단을 빼고 앉힌다 (너무 많으면 그리기가 무거워짐)
            if (dollsFacing.length == 0 || i == levels - 1 || (i == 0 && levels > 3)) continue;
            boolean alongX = (x1 - x0) >= (z1 - z0);
            double len = alongX ? (x1 - x0) : (z1 - z0);
            int count = (int) Math.floor((len - 0.2) / 0.55);
            for (int f : dollsFacing) {
                for (int k = 0; k < count; k++) {
                    int seed = dollSeed + i * 7 + k * 3 + f;
                    if (Math.floorMod(seed * 31 + 7, 4) == 0) continue; // 빈자리도 조금
                    double t = 0.35 + k * 0.55;
                    double px = alongX ? x0 + t : (f == 1 ? (x0 + x1) / 2 + 0.12 : (x0 + x1) / 2 - 0.12);
                    double pz = alongX ? (f == 2 ? (z0 + z1) / 2 + 0.12 : (z0 + z1) / 2 - 0.12) : z0 + t;
                    dolls.add(new DecorDoll(px, by, pz, f, Math.floorMod(seed, 4), 0.85 + Math.floorMod(seed, 3) * 0.08));
                }
            }
        }
        solid(x0, y, z0, x1, y + h, z1);
    }

    /** 상자 더미 (창고) */
    private void crate(double x0, double z0, double size, double h, int level) {
        double y = floorOf(level);
        block(Surface.CARDBOARD, x0, y, z0, x0 + size, y + h, z0 + size);
    }

    /** 벽에 붙인 판 (간판·포스터·표지). facing = 판이 바라보는 방향 */
    private void sign(Surface s, int facing, double x0, double y0, double z0, double x1, double y1, double z1) {
        part(s, facing, x0, y0, z0, x1, y1, z1);
    }

    // ==================================================================
    // 1층
    // ==================================================================

    private void buildFirstFloor() {
        final int L = F1;
        // ---- 방 파기 ----
        carve(L, 1, 11, 19, 28, Zone.HALL);
        carve(L, 1, 1, 9, 9, Zone.PLAY);
        doorway(L, 4, 10, 5, 10, Zone.PLAY);
        carve(L, 11, 1, 19, 9, Zone.PARTY);
        doorway(L, 14, 10, 15, 10, Zone.PARTY);
        carve(L, 21, 11, 42, 12, Zone.CORRIDOR);
        doorway(L, 20, 11, 20, 12, Zone.CORRIDOR);
        carve(L, 21, 1, 31, 9, Zone.KITCHEN);
        doorway(L, 24, 10, 25, 10, Zone.KITCHEN);
        carve(L, 33, 1, 42, 9, Zone.OFFICE);
        doorway(L, 37, 10, 37, 10, Zone.OFFICE);
        carve(L, 21, 14, 28, 21, Zone.STORAGE);
        doorway(L, 23, 13, 24, 13, Zone.STORAGE);
        carve(L, 30, 14, 35, 21, Zone.RESTROOM);
        doorway(L, 32, 13, 32, 13, Zone.RESTROOM);
        carve(L, 37, 14, 42, 16, Zone.CORRIDOR);
        doorway(L, 38, 13, 41, 13, Zone.CORRIDOR);
        for (int z = DOOR_CZ0; z <= DOOR_CZ1; z++) zones[L][z][DOOR_CX] = Zone.DOOR;
        carve(L, 44, 6, 50, 17, Zone.OUTSIDE);

        // ---- 식당 홀: 파티 탁자 여섯, 오락기, 경품 진열대, 간판 ----
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 3; col++) {
                double cx = 5 + col * 5, cz = 15.5 + row * 5;
                table(cx - 1.0, cz - 0.5, cx + 1.0, cz + 0.5, 0.75, Surface.TABLECLOTH, Surface.METAL, L);
                Surface cs = (row + col) % 2 == 0 ? Surface.PLASTIC_RED : Surface.PLASTIC_YELLOW;
                chair(cx - 0.5, cz - 0.95, 0, cs, L);
                chair(cx + 0.5, cz - 0.95, 0, cs, L);
                chair(cx - 0.5, cz + 0.95, 2, cs, L);
                if (!(row == 1 && col == 1)) chair(cx + 0.5, cz + 0.95, 2, cs, L); // 하나는 넘어져 사라진 자리
            }
        }
        // 오락기 셋 (서쪽 벽, 화면이 동쪽을 봄)
        for (int i = 0; i < 3; i++) {
            double z0 = 22.0 + i * 1.3;
            block(Surface.PLASTIC_BLUE, 1.0, 0, z0, 1.8, 1.8, z0 + 1.0);
            part(Surface.SCREEN_GLOW, 1, 1.8, 1.05, z0 + 0.15, 1.84, 1.55, z0 + 0.85);
        }
        // 경품 진열대 (정문 동쪽) + 뒤 선반의 경품 인형
        block(Surface.DARK_WOOD, 14.0, 0, 25.2, 19.0, 1.0, 26.0);
        shelf(14.2, 27.8, 19.0, 28.9, 4, 2.2, Surface.DARK_WOOD, L, 3, 0);
        // 간판 (홀 북쪽 벽)
        sign(Surface.BANNER_PIZZA, 2, 7.0, 2.0, 11.0, 13.0, 2.7, 11.06);
        // 정문 (안에서 잠김, 사슬)
        part(Surface.DOOR_WOOD, 0, 9.0, 0, 29.0 - 0.08, 11.0, 2.4, 29.0);
        part(Surface.CHAIN, 9.6, 1.0, 28.86, 10.4, 1.2, 28.92);
        lamp(6, 2.4, 17.5, 0xffb070, 0.75, 7.5);
        bulb(14, 23, L, Surface.BULB_WARM, 0xffa060, 0.85, 8.0);
        bulb(5, 26, L, Surface.BULB_WARM, 0xff9a50, 0.55, 5.5);
        part(Surface.BULB_WARM, 5.9, 2.65, 17.4, 6.1, 2.85, 17.6); // 위 lamp(6,..17.5) 의 전구
        part(Surface.BLACK, 5.98, 2.85, 17.48, 6.02, 3.0, 17.52);

        // ---- 놀이방: 공 풀장, 장난감 상자, 큰 곰 인형 ----
        block(Surface.PLASTIC_BLUE, 1.0, 0, 1.0, 5.2, 0.55, 4.6);
        part(Surface.BALLS, 1.15, 0.55, 1.15, 5.05, 0.58, 4.45);
        block(Surface.PLASTIC_YELLOW, 7.0, 0, 1.2, 8.8, 0.5, 2.4);
        dolls.add(new DecorDoll(2.0, 0, 8.4, 2, 1, 2.6)); // 큰 곰 인형이 들어오는 사람을 본다
        dolls.add(new DecorDoll(8.4, 0, 7.6, 3, 2, 1.4));
        solid(1.4, 0, 7.8, 2.6, 1.3, 9.0);
        bulb(5, 5.5, L, Surface.BULB_COLD, 0x7080ff, 0.45, 6.0);

        // ---- 파티룸: 긴 탁자, 생일 현수막 ----
        table(12.5, 4.0, 18.5, 5.4, 0.75, Surface.TABLECLOTH, Surface.METAL, L);
        for (int i = 0; i < 5; i++) {
            chair(13.2 + i * 1.2, 3.4, 0, Surface.PLASTIC_GREEN, L);
            if (i != 2) chair(13.2 + i * 1.2, 6.0, 2, Surface.PLASTIC_GREEN, L);
        }
        dolls.add(new DecorDoll(15.6, 0.75, 4.7, 2, 0, 1.0)); // 탁자 위에 앉은 인형 (생일 주인공 자리)
        sign(Surface.BANNER_BIRTHDAY, 2, 12.5, 2.0, 1.0, 18.5, 2.6, 1.06);
        bulb(15.5, 5, L, Surface.BULB_RED, 0xff5a5a, 0.6, 6.5);

        // ---- 주방: 조리대, 피자 화덕, 냉장고, 가운데 작업대 ----
        block(Surface.METAL, 24.0, 0, 1.0, 29.8, 0.95, 1.8);
        block(Surface.CONCRETE, 21.0, 0, 1.0, 23.6, 1.7, 3.0);
        part(Surface.OVEN_GLOW, 2, 21.6, 0.5, 3.0, 23.0, 1.0, 3.03);
        block(Surface.METAL, 30.2, 0, 1.0, 31.9, 2.0, 1.9);
        table(25.0, 4.5, 29.0, 6.0, 0.9, Surface.METAL, Surface.METAL, L);
        block(Surface.METAL, 21.0, 0, 6.0, 21.8, 0.95, 9.8);
        bulb(26.5, 5.2, L, Surface.BULB_COLD, 0xd8e6ff, 0.7, 7.0);
        lamp(22.3, 0.8, 3.4, 0xff6020, 0.6, 3.5); // 화덕 불씨

        // ---- 사장실: 책상, 모니터, 서류함, 책장 ----
        table(36.0, 3.0, 39.2, 4.2, 0.78, Surface.DARK_WOOD, Surface.DARK_WOOD, L);
        part(Surface.BLACK, 37.0, 0.78, 3.15, 37.9, 1.35, 3.7);
        part(Surface.SCREEN_GLOW, 2, 37.08, 0.84, 3.7, 37.82, 1.28, 3.72);
        chair(37.5, 4.8, 2, Surface.FABRIC_BROWN, L);
        block(Surface.METAL, 41.5, 0, 1.0, 42.9, 1.3, 2.4);
        block(Surface.METAL, 41.5, 0, 2.5, 42.9, 1.3, 3.9);
        shelf(33.0, 3.0, 33.6, 8.0, 5, 2.1, Surface.DARK_WOOD, L, 11, 1);
        sign(Surface.POSTER, 2, 39.5, 1.3, 1.0, 40.6, 2.2, 1.04);
        lamp(36.6, 1.25, 3.4, 0xffc890, 0.8, 4.5);
        part(Surface.BULB_WARM, 36.5, 0.78, 3.3, 36.7, 1.2, 3.5);

        // ---- 복도: 전구, 비상구 표지 ----
        bulb(24.5, 12, L, Surface.BULB_WARM, 0xffb070, 0.6, 6.0);
        bulb(33.0, 12, L, Surface.BULB_WARM, 0xffa060, 0.45, 5.5);
        part(Surface.EXIT_SIGN, 3, 42.72, 2.42, 11.35, 42.98, 2.78, 12.65);
        lamp(42.2, 2.5, 12.0, 0x40ff70, 0.9, 6.5);

        // ---- 창고: 상자 더미와 선반 (미로처럼) ----
        crate(21.2, 14.2, 1.0, 1.0, L);
        crate(22.3, 14.2, 1.0, 1.6, L);
        crate(21.2, 15.3, 1.0, 0.8, L);
        crate(25.5, 16.0, 1.2, 1.2, L);
        crate(25.6, 17.3, 0.9, 0.9, L);
        crate(22.0, 19.0, 1.1, 1.4, L);
        crate(23.3, 19.2, 0.9, 0.7, L);
        crate(27.6, 20.6, 1.2, 1.2, L);
        shelf(27.9, 14.2, 28.9, 19.5, 4, 2.2, Surface.METAL, L, 0);
        bulb(24.5, 17.5, L, Surface.BULB_WARM, 0xffa060, 0.4, 5.0);

        // ---- 화장실: 세면대·거울(서쪽), 칸막이(동쪽) ----
        block(Surface.WHITE_TILE, 30.0, 0, 15.0, 30.6, 0.85, 19.5);
        part(Surface.MIRROR, 1, 30.0, 1.2, 15.2, 30.04, 2.1, 19.3);
        for (int i = 0; i < 3; i++) {
            double z0 = 14.0 + i * 2.6;
            part(Surface.PLASTIC_GREEN, 33.6, 0.1, z0 + 2.5, 36.0, 2.1, z0 + 2.56); // 칸막이 벽
            solid(33.6, 0, z0 + 2.5, 36.0, 2.1, z0 + 2.56);
            block(Surface.WHITE_TILE, 35.3, 0, z0 + 1.0, 36.0, 0.45, z0 + 1.6); // 변기
        }
        bulb(32.0, 17.5, L, Surface.BULB_COLD, 0xc0d8ff, 0.5, 5.5);

        // ---- 계단참: 출입 금지 표지 ----
        sign(Surface.SIGN_BASEMENT, 1, 38.0, 0.9, 17.4, 38.04, 1.5, 19.2); // 계단 들머리 서쪽 벽
        bulb(40.5, 15.0, L, Surface.BULB_RED, 0xff4040, 0.6, 6.0);

        // ---- 뒷골목 (출구 구역): 쓰레기통, 가로등 ----
        block(Surface.PLASTIC_GREEN, 48.4, 0, 6.2, 50.8, 1.3, 7.6);
        part(Surface.METAL, 49.8, 0, 11.8, 50.0, 4.6, 12.0);
        part(Surface.METAL, 49.0, 4.5, 11.8, 50.0, 4.6, 12.0);
        part(Surface.BULB_COLD, 49.0, 4.35, 11.75, 49.3, 4.5, 12.05);
        lamp(49.1, 4.2, 11.9, 0x9fb8ff, 1.2, 12.0);
    }

    // ==================================================================
    // 지하
    // ==================================================================

    private void buildBasement() {
        final int L = B1;
        buildingLevel = B1;
        final double y = B1_FLOOR;
        carve(L, 8, 27, 43, 28, Zone.B_CORRIDOR);
        carve(L, 33, 30, 43, 37, Zone.BOILER);
        doorway(L, 37, 29, 38, 29, Zone.BOILER);
        carve(L, 21, 30, 30, 37, Zone.FREEZER);
        doorway(L, 25, 29, 25, 29, Zone.FREEZER);
        carve(L, 8, 30, 18, 38, Zone.WORKSHOP);
        doorway(L, 12, 29, 13, 29, Zone.WORKSHOP);
        carve(L, 8, 17, 30, 25, Zone.DOLLROOM);
        doorway(L, 12, 26, 13, 26, Zone.DOLLROOM);
        doorway(L, 26, 26, 27, 26, Zone.DOLLROOM);
        carve(L, 32, 21, 36, 25, Zone.ELECTRIC);
        doorway(L, 34, 26, 34, 26, Zone.ELECTRIC);

        // ---- 지하 복도: 천장 배관, 전구 ----
        part(Surface.RUSTY, 8, B1_CEIL - 0.45, 27.05, 44, B1_CEIL - 0.25, 27.25);
        part(Surface.RUSTY, 8, B1_CEIL - 0.25, 27.35, 44, B1_CEIL - 0.1, 27.5);
        bulb(40.5, 28.0, L, Surface.BULB_WARM, 0xffa050, 0.55, 6.5);
        bulb(31.0, 28.0, L, Surface.BULB_RED, 0xff3030, 0.5, 6.0);
        bulb(19.5, 28.0, L, Surface.BULB_WARM, 0xff9a40, 0.5, 6.0);
        bulb(10.5, 28.0, L, Surface.BULB_WARM, 0xffa050, 0.4, 5.0);

        // ---- 인형 창고: 인형이 빽빽한 선반 통로 ----
        for (int i = 0; i < 3; i++) {
            double z0 = 18.6 + i * 2.4;
            shelf(9.5, z0, 18.0, z0 + 0.7, 4, 2.0, Surface.DARK_WOOD, L, 20 + i * 13, 0, 2);
            shelf(20.0, z0, 29.0, z0 + 0.7, 4, 2.0, Surface.DARK_WOOD, L, 50 + i * 17, 0, 2);
        }
        // 바닥에 쓰러진 인형 몇
        dolls.add(new DecorDoll(19.0, y, 24.6, 1, 3, 1.1));
        dolls.add(new DecorDoll(9.0, y, 17.6, 2, 0, 1.0));
        bulb(14.0, 22.3, L, Surface.BULB_RED, 0xff6a8a, 0.55, 7.0);
        bulb(25.0, 22.3, L, Surface.BULB_WARM, 0xffb080, 0.4, 6.0);

        // ---- 박사의 작업실: 작업대, 인형 부품, 묶는 의자, 붉은 전등 ----
        table(9.0, 37.6, 17.8, 38.9, 0.9, Surface.DARK_WOOD, Surface.DARK_WOOD, L);
        for (int i = 0; i < 6; i++) {
            dolls.add(new DecorDoll(9.8 + i * 1.35, y + 0.9, 38.2, 0, i % 4, 0.75)); // 만들다 만 인형
        }
        shelf(8.0, 31.0, 8.7, 36.0, 4, 2.2, Surface.DARK_WOOD, L, 91, 1);
        chair(13.5, 33.5, 2, Surface.FABRIC_BROWN, L);
        part(Surface.CHAIN, 13.25, y + 0.5, 33.2, 13.75, y + 0.56, 33.8);
        sign(Surface.SIGN_WORKSHOP, 0, 15.0, y + 1.5, 38.94, 17.5, y + 2.2, 39.0);
        block(Surface.METAL, 17.0, y, 30.0, 18.9, y + 2.0, 30.8);
        bulb(13.0, 34.5, L, Surface.BULB_RED, 0xff2020, 0.9, 8.0);

        // ---- 냉동 창고: 금속 선반 두 줄, 차가운 빛 ----
        shelf(22.0, 32.0, 29.6, 32.7, 4, 1.9, Surface.METAL, L, 0);
        shelf(22.0, 34.8, 29.6, 35.5, 4, 1.9, Surface.METAL, L, 0);
        block(Surface.FROST, 21.0, y, 36.6, 23.0, y + 1.2, 38.0);
        block(Surface.FROST, 27.8, y, 36.8, 31.0, y + 0.9, 38.0);
        bulb(25.5, 33.8, L, Surface.BULB_COLD, 0x80c8ff, 0.7, 7.5);

        // ---- 보일러실: 보일러 둘, 배관, 공구 선반 ----
        block(Surface.RUSTY, 35.0, y, 32.0, 38.0, y + 2.4, 35.0);
        part(Surface.BOILER_GLOW, 2, 35.8, y + 0.4, 35.0, 37.2, y + 0.9, 35.04);
        block(Surface.RUSTY, 40.0, y, 33.0, 42.8, y + 2.6, 36.0);
        part(Surface.RUSTY, 38.0, y + 2.0, 33.3, 40.0, y + 2.25, 33.55);
        part(Surface.RUSTY, 33.0, B1_CEIL - 0.4, 30.2, 44, B1_CEIL - 0.2, 30.45);
        shelf(33.0, 35.5, 33.7, 37.9, 3, 1.5, Surface.METAL, L, 0);
        lamp(36.5, y + 0.6, 35.6, 0xff6a20, 0.9, 6.0);
        bulb(39.0, 31.5, L, Surface.BULB_WARM, 0xffb060, 0.35, 5.0);

        // ---- 전기실: 배전반 LED ----
        block(Surface.METAL, 32.2, y, 21.0, 36.8, y + 2.2, 21.6);
        part(Surface.LED_PANEL, 2, 32.5, y + 0.8, 21.6, 36.5, y + 1.9, 21.63);
        lamp(34.5, y + 1.4, 22.3, 0x60ff90, 0.45, 4.0);
    }

    /** 계단 칸은 두 층 모두에 같은 자리로 판다 */
    private void buildStair() {
        buildingLevel = F1;
        carve(F1, stair.x0(), stair.z0(), stair.x1(), stair.z1(), Zone.STAIR);
        carve(B1, stair.x0(), stair.z0(), stair.x1(), stair.z1(), Zone.STAIR);
        // 계단 중간 벽등 (어둡지만 발밑은 보이게)
        lamp(38.95, -1.0, 21.5, 0xffb070, 0.55, 6.0);
        part(Surface.BULB_WARM, 37.98, -0.1, 21.4, 38.04, 0.1, 21.6);
    }

    /** 열쇠 후보 자리 8곳 (서버가 하나를 무작위로 고른다). 놓인 면 높이 + 0.02 */
    private void buildKeySpots() {
        key(38.6, F1_FLOOR + 0.78, 3.55, "사장실 책상");
        key(27.6, F1_FLOOR + 0.9, 5.2, "주방 작업대");
        key(8.0, F1_FLOOR + 0.5, 1.8, "놀이방 장난감 상자");
        key(30.3, F1_FLOOR + 0.85, 18.6, "화장실 세면대");
        key(17.35, B1_FLOOR + 0.9, 38.25, "박사의 작업대");
        key(33.35, B1_FLOOR + 0.78, 36.7, "보일러실 공구 선반");
        key(28.8, B1_FLOOR + 0.67, 35.15, "냉동 창고 선반");
        key(18.6, B1_FLOOR + 0.0, 24.2, "인형 창고 바닥");
    }

    private void key(double x, double y, double z, String label) {
        keySpots.add(new KeySpot(keySpots.size(), x, y + 0.02, z, label));
    }
}
