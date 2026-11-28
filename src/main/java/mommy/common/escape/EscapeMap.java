package mommy.common.escape;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 3D 탈출 맵: 문을 닫고 갇힌 낡은 "해피 피자" 건물 (1층 + 계단으로 내려가는 지하). 방·복도가 얽히고 막다른 길이 있다.
 *
 * 서버(열쇠·문·출구 판정, 인형 길찾기)와 클라이언트(충돌·화면)가 같은 이 데이터를 쓴다.
 * 그림 정보(소품 재질, 전등)도 들어 있지만 서버는 읽지 않는다.
 *
 * 격자: 한 칸 = 1 m. 칸 (cx, cz) 는 x ∈ [cx, cx+1), z ∈ [cz, cz+1).
 *   층마다 칸 하나에 구역(Zone)이 있다. SOLID 는 벽(또는 흙), 나머지는 걸어 다닐 수 있는 방바닥.
 *   1층 바닥 y=0·천장 3.0, 지하 바닥 -3.6·천장 -0.4 (사이 0.4 m 는 바닥판).
 *   계단(STAIR) 칸은 두 층 모두에 있고, 바닥 높이가 북쪽 0 에서 남쪽 -3.6 까지 비탈로 이어진다
 *   (그림은 계단 모양으로 그리지만 몸은 비탈을 따라 부드럽게 오르내린다).
 *   몸의 y 가 LEVEL_SPLIT_Y(-1.8)보다 위면 1층 격자, 아래면 지하 격자로 충돌을 본다.
 *
 *   1층 (북쪽이 위, x 0~71)
 *     파티룸2 │막다른│ 상자 미로 창고 │ 박사 방 │화장실
 *   ══════════ 북쪽 긴 복도 ═══════════════════════╗ 계단참
 *   파티룸1   ┃무대(무대 뒤 문)┃            ┌주방─┐ ║계단↓ ║직원
 *   놀이방    ┃   큰 식당 홀    ┃──────────┤     ├─휴게실[출구 문]= 뒷골목(출구 구역)
 *             ┗━━ 입구 로비(정문, 시작) ━━┛
 *   지하: 고리 모양 복도(큰 복도 ↔ 서쪽·가운데 세로 복도 ↔ 남쪽 복도), 선반 미로 인형 창고, 박사의 작업실,
 *         냉동 창고, 보일러실, 전기실, 서쪽 막다른 굴과 골방. 계단 아래는 큰 복도 동쪽 끝.
 *
 * 열쇠 후보 13곳(KeySpot, 1층 7·지하 6), 잠긴 출구 문 하나(직원 휴게실 동쪽 벽), 문 밖 뒷골목이 출구 구역이다.
 * 탈출 길은 둘: 홀 → 주방 → 휴게실, 또는 북쪽 복도 → 계단참 옆 직원 통로 → 휴게실.
 *
 * 담당: 허윤(맵·화면) / 이성수(서버가 쓰는 열쇠·문·출구 자리)
 */
public final class EscapeMap {

    // ==================================================================
    // 크기·높이
    // ==================================================================

    /** 격자 크기 (칸) */
    public static final int W = 72, H = 48;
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
        HALL("식당 홀"), LOBBY("입구 로비"), STAGE("무대"), PLAY("놀이방"), PARTY("파티룸"), KITCHEN("주방"), OFFICE("박사 방"),
        STAFF("직원 통로"),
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
            new ChaserSpawn(1, "DOCTOR", F1, 49.5, 7.5, List.of(Zone.values()), true),
            new ChaserSpawn(2, "RABBIT", F1, 31.5, 20.8, List.of(Zone.HALL, Zone.STAGE, Zone.PLAY, Zone.PARTY, Zone.LOBBY), false),
            new ChaserSpawn(3, "PORCELAIN", B1, 35.5, 24.0, List.of(Zone.DOLLROOM), false),
            new ChaserSpawn(4, "SLICE", B1, 6.5, 31.5, List.of(Zone.WORKSHOP, Zone.FREEZER, Zone.B_CORRIDOR), false),
            new ChaserSpawn(5, "ROLYPOLY", F1, 30.5, 3.5, List.of(Zone.CORRIDOR, Zone.STORAGE, Zone.KITCHEN, Zone.OFFICE, Zone.RESTROOM), true),
            new ChaserSpawn(6, "RABBIT", B1, 57.5, 40.5, List.of(Zone.B_CORRIDOR, Zone.BOILER, Zone.ELECTRIC, Zone.FREEZER), true),
            new ChaserSpawn(7, "PORCELAIN", F1, 16.5, 3.5, List.of(Zone.HALL, Zone.PLAY, Zone.PARTY, Zone.LOBBY, Zone.STAGE), true),
            new ChaserSpawn(8, "SLICE", B1, 23.5, 9.0, List.of(Zone.DOLLROOM, Zone.B_CORRIDOR), true));
    private final List<DoctorSpawn> doctorSpawns = List.of(
            new DoctorSpawn(F1, 49.5, 7.5), new DoctorSpawn(F1, 39.5, 3.5), new DoctorSpawn(F1, 16.5, 3.5),
            new DoctorSpawn(F1, 3.5, 17.5), new DoctorSpawn(F1, 3.5, 34.5), new DoctorSpawn(F1, 15.5, 36.5),
            new DoctorSpawn(F1, 41.5, 36.5), new DoctorSpawn(F1, 54.5, 19.5), new DoctorSpawn(F1, 4.5, 13.5),
            new DoctorSpawn(F1, 25.5, 5.5), new DoctorSpawn(F1, 59.5, 4.5), new DoctorSpawn(F1, 26.5, 44.5),
            new DoctorSpawn(B1, 5.5, 37.5), new DoctorSpawn(B1, 8.5, 11.5), new DoctorSpawn(B1, 23.5, 9.0),
            new DoctorSpawn(B1, 47.5, 9.0), new DoctorSpawn(B1, 22.5, 36.5), new DoctorSpawn(B1, 59.5, 41.5),
            new DoctorSpawn(B1, 44.5, 41.5), new DoctorSpawn(B1, 54.5, 20.5), new DoctorSpawn(B1, 29.5, 39.5),
            new DoctorSpawn(B1, 18.5, 27.5));
    private final Stair stair = new Stair(58, 17, 59, 26, F1_FLOOR, B1_FLOOR);

    /** 출구 문 칸 (1층) */
    public static final int DOOR_CX = 62, DOOR_CZ0 = 32, DOOR_CZ1 = 33;
    /** 출구 문 높이 (m) */
    public static final double DOOR_H = 2.4;
    /** 출구 구역: 문 밖 골목. 여기에 들어가면 "밖으로 나옴" */
    public static final Box EXIT_ZONE = new Box(64.2, -1.0, 26.0, 71.0, 5.0, 40.0);
    /** 시작 자리 (정문 안쪽, 식당 홀) 와 처음 보는 방향 (북쪽) */
    public static final double START_X = 32.0, START_Z = 43.6, START_YAW = 0;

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
        shelf(x0, z0, x1, z1, levels, h, s, level, 0.55, 2, dollSeed, dollsFacing);
    }

    /** dollGap = 인형 간격 (m), maxDollLevels = 인형을 앉힐 단 수 (아래에서 두 번째 단부터) */
    private void shelf(double x0, double z0, double x1, double z1, int levels, double h, Surface s, int level,
                       double dollGap, int maxDollLevels, int dollSeed, int... dollsFacing) {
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
            int firstDollLevel = levels > 3 ? 1 : 0;
            if (i - firstDollLevel >= maxDollLevels) continue;
            boolean alongX = (x1 - x0) >= (z1 - z0);
            double len = alongX ? (x1 - x0) : (z1 - z0);
            int count = (int) Math.floor((len - 0.2) / dollGap);
            for (int f : dollsFacing) {
                for (int k = 0; k < count; k++) {
                    int seed = dollSeed + i * 7 + k * 3 + f;
                    if (Math.floorMod(seed * 31 + 7, 4) == 0) continue; // 빈자리도 조금
                    double t = 0.35 + k * dollGap;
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
    // 1층: 로비 → 큰 식당 홀 → 무대 / 북쪽 긴 복도에 방들 / 동쪽 주방·직원 통로·휴게실(출구)
    // ==================================================================

    private void buildFirstFloor() {
        final int L = F1;
        buildingLevel = F1;
        // ---- 방 파기 ----
        carve(L, 25, 39, 38, 45, Zone.LOBBY);
        doorway(L, 28, 38, 35, 38, Zone.LOBBY);         // 로비 → 홀 (넓은 입구)
        carve(L, 14, 22, 42, 37, Zone.HALL);
        carve(L, 22, 16, 34, 21, Zone.STAGE);           // 홀 북쪽에 붙은 무대
        doorway(L, 28, 15, 29, 15, Zone.STAGE);         // 무대 뒤 문 → 복도
        carve(L, 2, 13, 61, 14, Zone.CORRIDOR);         // 북쪽 긴 복도
        carve(L, 2, 16, 12, 23, Zone.PARTY);            // 파티룸 1
        doorway(L, 13, 22, 13, 23, Zone.PARTY);
        doorway(L, 7, 15, 7, 15, Zone.PARTY);
        carve(L, 2, 26, 12, 36, Zone.PLAY);
        doorway(L, 13, 30, 13, 31, Zone.PLAY);
        carve(L, 14, 2, 22, 11, Zone.PARTY);            // 파티룸 2
        doorway(L, 18, 12, 18, 12, Zone.PARTY);
        carve(L, 25, 4, 26, 12, Zone.CORRIDOR);         // 막다른 복도 (끝에 인형 진열장)
        carve(L, 29, 2, 41, 11, Zone.STORAGE);          // 상자 미로 창고
        doorway(L, 34, 12, 35, 12, Zone.STORAGE);
        carve(L, 44, 2, 54, 11, Zone.OFFICE);           // 박사 방
        doorway(L, 49, 12, 49, 12, Zone.OFFICE);
        carve(L, 57, 2, 61, 11, Zone.RESTROOM);
        doorway(L, 58, 12, 58, 12, Zone.RESTROOM);
        carve(L, 45, 18, 55, 30, Zone.KITCHEN);
        doorway(L, 43, 24, 44, 25, Zone.KITCHEN);       // 홀 → 주방
        doorway(L, 50, 15, 50, 17, Zone.KITCHEN);       // 복도 → 주방 (좁은 길)
        carve(L, 57, 15, 61, 16, Zone.CORRIDOR);        // 계단참
        carve(L, 61, 17, 61, 27, Zone.STAFF);           // 직원 통로 (계단 옆 좁은 길)
        carve(L, 57, 28, 61, 37, Zone.STAFF);           // 직원 휴게실 (출구 문)
        doorway(L, 56, 29, 56, 29, Zone.STAFF);         // 주방 → 휴게실
        for (int z = DOOR_CZ0; z <= DOOR_CZ1; z++) zones[L][z][DOOR_CX] = Zone.DOOR;
        carve(L, 63, 26, 70, 39, Zone.OUTSIDE);

        // ---- 입구 로비: 오락기, 경품 계산대·진열장, 정문 ----
        for (int i = 0; i < 3; i++) {
            double z0 = 40.3 + i * 1.4;
            block(Surface.PLASTIC_BLUE, 25.0, 0, z0, 25.8, 1.8, z0 + 1.0);
            part(Surface.SCREEN_GLOW, 1, 25.8, 1.05, z0 + 0.15, 25.84, 1.55, z0 + 0.85);
        }
        block(Surface.DARK_WOOD, 35.4, 0, 41.0, 36.2, 1.0, 45.0);
        shelf(38.25, 40.6, 38.95, 45.6, 4, 2.2, Surface.DARK_WOOD, L, 3, 3);
        part(Surface.DOOR_WOOD, 0, 30.5, 0, 46.0 - 0.08, 33.5, 2.4, 46.0);
        part(Surface.CHAIN, 31.6, 1.0, 45.86, 32.4, 1.2, 45.92);
        sign(Surface.BANNER_PIZZA, 2, 28.2, 2.35, 39.0, 35.8, 2.95, 39.06);
        bulb(31.5, 42.0, L, Surface.BULB_WARM, 0xffa060, 0.65, 7.5);

        // ---- 식당 홀: 파티 탁자 열(가운데 길은 비움), 오락기, 장식 줄 ----
        double[] cols = {17.5, 22.5, 27.0, 37.0, 41.0};
        double[] rows = {25.0, 29.5, 34.0};
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < cols.length; c++) {
                double cx = cols[c], cz = rows[r];
                if (cx > 40 && cz < 26) continue; // 주방 문 앞은 비움
                table(cx - 1.0, cz - 0.5, cx + 1.0, cz + 0.5, 0.75, Surface.TABLECLOTH, Surface.METAL, L);
                Surface cs = (r + c) % 2 == 0 ? Surface.PLASTIC_RED : Surface.PLASTIC_YELLOW;
                chair(cx - 0.5, cz - 0.95, 0, cs, L);
                chair(cx + 0.5, cz - 0.95, 0, cs, L);
                chair(cx - 0.5, cz + 0.95, 2, cs, L);
                if ((r * 7 + c) % 4 != 0) chair(cx + 0.5, cz + 0.95, 2, cs, L);
            }
        }
        for (int i = 0; i < 3; i++) {
            double z0 = 33.0 + i * 1.3;
            block(Surface.PLASTIC_BLUE, 14.0, 0, z0, 14.8, 1.8, z0 + 1.0);
            part(Surface.SCREEN_GLOW, 1, 14.8, 1.05, z0 + 0.15, 14.84, 1.55, z0 + 0.85);
        }
        Surface[] flags = {Surface.PLASTIC_RED, Surface.PLASTIC_YELLOW, Surface.PLASTIC_BLUE, Surface.PLASTIC_GREEN};
        for (double fz : new double[]{27.0, 32.0}) { // 장식 줄 (깃발)
            part(Surface.BLACK, 14.2, 2.68, fz - 0.01, 42.8, 2.7, fz + 0.01);
            int k = 0;
            for (double fx = 14.6; fx < 42.6; fx += 0.7) {
                part(flags[k++ % 4], fx - 0.14, 2.42, fz - 0.01, fx + 0.14, 2.68, fz + 0.01);
            }
        }
        sign(Surface.POSTER, 0, 19.5, 1.3, 37.96, 20.6, 2.2, 38.0);
        bulb(18.5, 27.5, L, Surface.BULB_WARM, 0xffa060, 0.6, 8.0);
        bulb(31.5, 30.5, L, Surface.BULB_WARM, 0xffb070, 0.5, 8.0);
        bulb(39.0, 28.0, L, Surface.BULB_WARM, 0xff9a50, 0.55, 7.0);
        bulb(23.0, 35.0, L, Surface.BULB_RED, 0xff5050, 0.45, 6.5);
        bulb(37.5, 35.5, L, Surface.BULB_WARM, 0xffa060, 0.45, 6.5);

        // ---- 무대: 단 둘(가운데는 무대 뒤 문으로 가는 길), 커튼, 큰 마스코트 인형, 마이크대 ----
        block(Surface.DARK_WOOD, 23.0, 0, 16.0, 27.8, 0.7, 19.6);
        block(Surface.DARK_WOOD, 29.8, 0, 16.0, 34.0, 0.7, 19.6);
        part(Surface.PLASTIC_RED, 22.6, 0.0, 16.0, 23.0, 3.0, 19.8);
        part(Surface.PLASTIC_RED, 34.0, 0.0, 16.0, 34.4, 3.0, 19.8);
        part(Surface.PLASTIC_RED, 23.0, 1.6, 16.0, 34.0, 3.0, 16.15);
        sign(Surface.BANNER_PIZZA, 2, 24.0, 2.2, 16.15, 33.0, 2.8, 16.21);
        dolls.add(new DecorDoll(25.4, 0.7, 17.6, 2, 0, 3.2)); // 해피 피자 마스코트 (크고 낡음)
        dolls.add(new DecorDoll(32.0, 0.7, 17.8, 2, 2, 2.0));
        part(Surface.METAL, 31.0, 0.7, 19.0, 31.05, 1.9, 19.05);
        part(Surface.BLACK, 30.95, 1.9, 18.95, 31.1, 2.0, 19.1);
        bulb(28.5, 19.5, L, Surface.BULB_RED, 0xff6a8a, 0.6, 7.0);

        // ---- 복도: 전구, 서쪽 끝 청소 도구 ----
        for (double bx : new double[]{6.0, 15.0, 23.0, 31.5, 39.0, 47.0, 55.0}) {
            boolean red = bx == 31.5 || bx == 55.0;
            bulb(bx, 13.5, L, red ? Surface.BULB_RED : Surface.BULB_WARM, red ? 0xff4040 : 0xffa060, red ? 0.4 : 0.45, 5.5);
        }
        block(Surface.PLASTIC_YELLOW, 2.1, 0, 13.1, 2.9, 0.6, 13.9);
        part(Surface.WOOD, 2.45, 0.6, 13.45, 2.5, 1.6, 13.5);

        // ---- 파티룸 1: 긴 탁자, 생일 현수막 ----
        table(4.0, 19.0, 11.0, 20.4, 0.75, Surface.TABLECLOTH, Surface.METAL, L);
        for (int i = 0; i < 6; i++) {
            chair(4.6 + i * 1.25, 18.4, 0, Surface.PLASTIC_GREEN, L);
            if (i != 3) chair(4.6 + i * 1.25, 21.0, 2, Surface.PLASTIC_GREEN, L);
        }
        dolls.add(new DecorDoll(7.5, 0.75, 19.7, 2, 0, 1.0));
        dolls.add(new DecorDoll(9.0, 0.75, 19.6, 0, 3, 0.9));
        sign(Surface.BANNER_BIRTHDAY, 2, 3.0, 2.0, 16.0, 6.6, 2.6, 16.06);
        bulb(7.5, 20.0, L, Surface.BULB_RED, 0xff5a5a, 0.55, 6.5);

        // ---- 놀이방: 공 풀장, 장난감 상자, 미끄럼틀, 큰 곰 인형 ----
        block(Surface.PLASTIC_BLUE, 2.0, 0, 26.0, 6.4, 0.55, 30.0);
        part(Surface.BALLS, 2.15, 0.55, 26.15, 6.25, 0.58, 29.85);
        block(Surface.PLASTIC_YELLOW, 10.0, 0, 26.3, 11.8, 0.5, 27.5);
        block(Surface.PLASTIC_RED, 3.0, 0, 33.0, 4.2, 1.6, 36.8);
        block(Surface.PLASTIC_YELLOW, 4.2, 0, 33.6, 6.6, 0.9, 34.4);
        dolls.add(new DecorDoll(11.0, 0, 35.5, 3, 1, 2.6));
        solid(10.4, 0, 34.9, 11.6, 1.3, 36.1);
        dolls.add(new DecorDoll(8.0, 0, 30.5, 0, 2, 1.3));
        bulb(7.5, 31.0, L, Surface.BULB_COLD, 0x7080ff, 0.45, 6.5);

        // ---- 파티룸 2: 케이크 탁자, 둥근 탁자, 천장 풍선 ----
        table(15.0, 5.5, 18.0, 7.0, 0.75, Surface.TABLECLOTH, Surface.METAL, L);
        part(Surface.FABRIC_PINK, 16.1, 0.75, 6.0, 16.9, 1.0, 6.6); // 상한 케이크
        dolls.add(new DecorDoll(15.5, 0.75, 6.2, 1, 0, 1.0));
        table(19.0, 3.0, 21.5, 4.2, 0.75, Surface.TABLECLOTH, Surface.METAL, L);
        table(19.0, 8.0, 21.5, 9.2, 0.75, Surface.TABLECLOTH, Surface.METAL, L);
        chair(20.2, 2.5, 0, Surface.PLASTIC_RED, L);
        chair(20.2, 9.8, 2, Surface.PLASTIC_YELLOW, L);
        for (int i = 0; i < 9; i++) {
            double bx = 14.6 + (i * 37 % 8) + 0.3, bz = 2.6 + (i * 53 % 9);
            part(flags[i % 4], bx - 0.15, 2.45, bz - 0.15, bx + 0.15, 2.8, bz + 0.15);
            part(Surface.BLACK, bx - 0.01, 2.8, bz - 0.01, bx + 0.01, 3.0, bz + 0.01);
        }
        bulb(18.5, 6.5, L, Surface.BULB_WARM, 0xffa070, 0.45, 6.0);

        // ---- 막다른 복도: 끝에 인형이 빽빽한 진열장 ----
        shelf(25.05, 4.0, 26.95, 4.7, 4, 2.0, Surface.DARK_WOOD, L, 0.42, 3, 71, 2);
        bulb(25.95, 8.0, L, Surface.BULB_RED, 0xff3030, 0.4, 5.0);

        // ---- 창고: 상자·선반 미로 ----
        shelf(29.1, 2.2, 29.8, 10.8, 4, 2.3, Surface.METAL, L, 0);
        shelf(31.0, 6.0, 37.0, 6.7, 4, 2.2, Surface.METAL, L, 0);
        shelf(33.0, 8.6, 41.8, 9.3, 4, 2.2, Surface.METAL, L, 0);
        crate(31.0, 3.0, 1.0, 1.8, L);
        crate(31.0, 4.1, 1.0, 1.2, L);
        crate(32.1, 3.0, 1.0, 1.0, L);
        crate(34.5, 2.2, 1.1, 1.4, L);
        crate(36.0, 3.2, 1.2, 1.9, L);
        crate(38.0, 5.5, 1.2, 1.6, L);
        crate(38.1, 6.8, 1.0, 1.1, L);
        crate(40.5, 2.2, 1.2, 1.2, L);
        crate(40.6, 3.5, 1.0, 0.9, L);
        crate(40.5, 7.0, 1.2, 1.0, L);
        crate(30.2, 10.0, 1.0, 0.8, L);
        bulb(35.0, 4.5, L, Surface.BULB_WARM, 0xffa060, 0.35, 6.0);

        // ---- 박사 방: 책상·모니터, 서류함, 인형 책장, 수칙 포스터, 구석의 큰 인형 ----
        table(47.0, 4.0, 50.2, 5.2, 0.78, Surface.DARK_WOOD, Surface.DARK_WOOD, L);
        part(Surface.BLACK, 48.0, 0.78, 4.15, 48.9, 1.35, 4.7);
        part(Surface.SCREEN_GLOW, 2, 48.08, 0.84, 4.7, 48.82, 1.28, 4.72);
        chair(48.5, 5.8, 2, Surface.FABRIC_BROWN, L);
        block(Surface.METAL, 52.5, 0, 2.0, 53.9, 1.3, 3.4);
        block(Surface.METAL, 52.5, 0, 3.5, 53.9, 1.3, 4.9);
        shelf(44.0, 4.0, 44.6, 10.0, 5, 2.1, Surface.DARK_WOOD, L, 11, 1);
        sign(Surface.POSTER, 2, 50.5, 1.3, 2.0, 51.6, 2.2, 2.04);
        dolls.add(new DecorDoll(53.6, 0, 10.4, 3, 1, 1.7));
        solid(53.0, 0, 9.8, 54.2, 0.9, 11.0);
        lamp(47.6, 1.25, 4.4, 0xffc890, 0.8, 4.5);
        part(Surface.BULB_WARM, 47.5, 0.78, 4.3, 47.7, 1.2, 4.5);

        // ---- 화장실: 세면대·거울, 칸막이 ----
        block(Surface.WHITE_TILE, 57.0, 0, 3.0, 57.6, 0.85, 7.5);
        part(Surface.MIRROR, 1, 57.0, 1.2, 3.2, 57.04, 2.1, 7.3);
        for (int i = 0; i < 3; i++) {
            double z0 = 2.0 + i * 3.0;
            part(Surface.PLASTIC_GREEN, 59.6, 0.1, z0 + 2.9, 62.0, 2.1, z0 + 2.96);
            solid(59.6, 0, z0 + 2.9, 62.0, 2.1, z0 + 2.96);
            block(Surface.WHITE_TILE, 61.3, 0, z0 + 1.0, 62.0, 0.45, z0 + 1.6);
        }
        bulb(59.0, 7.0, L, Surface.BULB_COLD, 0xc0d8ff, 0.45, 5.5);

        // ---- 주방: 조리대(통로 앞은 비움), 화덕, 냉장고, 작업대 둘, 싱크대 ----
        block(Surface.METAL, 45.0, 0, 18.0, 49.6, 0.95, 18.8);
        block(Surface.METAL, 51.4, 0, 18.0, 56.0, 0.95, 18.8);
        block(Surface.CONCRETE, 45.0, 0, 19.2, 47.4, 1.7, 21.2);
        part(Surface.OVEN_GLOW, 1, 47.4, 0.5, 19.6, 47.43, 1.0, 20.8);
        lamp(48.0, 0.8, 20.2, 0xff6020, 0.6, 3.5);
        block(Surface.METAL, 54.2, 0, 22.0, 56.0, 2.0, 23.8);
        block(Surface.METAL, 54.2, 0, 24.0, 56.0, 2.0, 25.8);
        table(48.5, 23.0, 52.5, 24.5, 0.9, Surface.METAL, Surface.METAL, L);
        table(48.5, 26.5, 52.5, 28.0, 0.9, Surface.METAL, Surface.METAL, L);
        block(Surface.METAL, 45.0, 0, 28.5, 46.0, 0.95, 31.0);
        for (int i = 0; i < 4; i++) part(Surface.RUSTY, 49.0 + i * 0.9, 2.1, 23.6, 49.4 + i * 0.9, 2.4, 24.0); // 매달린 냄비
        bulb(50.5, 22.0, L, Surface.BULB_COLD, 0xd8e6ff, 0.65, 7.0);
        bulb(50.5, 28.5, L, Surface.BULB_COLD, 0xd8e6ff, 0.45, 6.0);

        // ---- 계단참·직원 통로·휴게실(출구) ----
        sign(Surface.SIGN_BASEMENT, 1, 58.0, 0.9, 17.4, 58.04, 1.5, 19.2);
        bulb(59.5, 15.5, L, Surface.BULB_RED, 0xff4040, 0.55, 6.0);
        bulb(61.5, 22.0, L, Surface.BULB_WARM, 0xff9a40, 0.35, 5.0);
        for (int i = 0; i < 6; i++) block(Surface.METAL, 57.0, 0, 30.2 + i * 1.1, 57.6, 2.0, 30.2 + i * 1.1 + 1.0); // 사물함
        table(58.6, 34.5, 60.2, 35.8, 0.75, Surface.WOOD, Surface.METAL, L);
        block(Surface.FABRIC_BROWN, 59.0, 0, 36.6, 61.8, 0.8, 37.8);
        part(Surface.EXIT_SIGN, 3, 61.72, 2.42, 32.35, 61.98, 2.78, 33.65);
        lamp(61.2, 2.5, 33.0, 0x40ff70, 0.9, 6.5);
        bulb(59.5, 30.5, L, Surface.BULB_COLD, 0xc8d8ff, 0.4, 5.5);

        // ---- 뒷골목 (출구 구역): 쓰레기통, 가로등 ----
        block(Surface.PLASTIC_GREEN, 68.4, 0, 26.2, 70.8, 1.3, 27.6);
        part(Surface.METAL, 69.8, 0, 32.0, 70.0, 4.6, 32.2);
        part(Surface.METAL, 69.0, 4.5, 32.0, 70.0, 4.6, 32.2);
        part(Surface.BULB_COLD, 69.0, 4.35, 31.95, 69.3, 4.5, 32.25);
        lamp(69.1, 4.2, 32.1, 0x9fb8ff, 1.2, 12.0);
    }

    // ==================================================================
    // 지하: 고리 모양 복도, 선반 미로 인형 창고, 작업실, 냉동 창고, 보일러실, 전기실, 막다른 굴·골방
    // ==================================================================

    private void buildBasement() {
        final int L = B1;
        buildingLevel = B1;
        final double y = B1_FLOOR;
        carve(L, 8, 27, 61, 28, Zone.B_CORRIDOR);       // 큰 복도 (동쪽 끝이 계단 아래)
        carve(L, 18, 29, 19, 40, Zone.B_CORRIDOR);      // 서쪽 세로 복도
        carve(L, 40, 29, 41, 40, Zone.B_CORRIDOR);      // 가운데 세로 복도
        carve(L, 18, 39, 41, 40, Zone.B_CORRIDOR);      // 남쪽 복도 (고리)
        carve(L, 8, 10, 9, 26, Zone.B_CORRIDOR);        // 서쪽 막다른 굴
        carve(L, 3, 10, 7, 14, Zone.B_CORRIDOR);        // 굴 끝 골방
        carve(L, 22, 8, 48, 25, Zone.DOLLROOM);         // 선반 미로 인형 창고
        doorway(L, 30, 26, 31, 26, Zone.DOLLROOM);
        doorway(L, 44, 26, 45, 26, Zone.DOLLROOM);
        carve(L, 51, 19, 56, 25, Zone.ELECTRIC);
        doorway(L, 53, 26, 53, 26, Zone.ELECTRIC);
        carve(L, 4, 30, 16, 38, Zone.WORKSHOP);
        doorway(L, 17, 33, 17, 34, Zone.WORKSHOP);
        carve(L, 21, 30, 38, 37, Zone.FREEZER);
        doorway(L, 29, 29, 29, 29, Zone.FREEZER);
        doorway(L, 39, 34, 39, 34, Zone.FREEZER);
        carve(L, 43, 30, 60, 42, Zone.BOILER);
        doorway(L, 42, 33, 42, 33, Zone.BOILER);
        doorway(L, 55, 29, 55, 29, Zone.BOILER);

        // ---- 복도: 천장 배관, 전구 (군데군데 붉은 빛) ----
        part(Surface.RUSTY, 8, B1_CEIL - 0.45, 27.05, 62, B1_CEIL - 0.25, 27.25);
        part(Surface.RUSTY, 8, B1_CEIL - 0.25, 27.35, 62, B1_CEIL - 0.1, 27.5);
        part(Surface.RUSTY, 18.05, B1_CEIL - 0.4, 29, 18.25, B1_CEIL - 0.2, 41);
        bulb(12.0, 28.0, L, Surface.BULB_WARM, 0xffa050, 0.4, 5.5);
        bulb(22.5, 28.0, L, Surface.BULB_RED, 0xff3030, 0.45, 6.0);
        bulb(33.5, 28.0, L, Surface.BULB_WARM, 0xff9a40, 0.5, 6.0);
        bulb(46.5, 28.0, L, Surface.BULB_WARM, 0xffa050, 0.45, 6.0);
        bulb(56.5, 28.0, L, Surface.BULB_WARM, 0xffa050, 0.5, 6.0);
        bulb(18.5, 34.5, L, Surface.BULB_WARM, 0xff9a40, 0.3, 5.0);
        bulb(30.0, 39.5, L, Surface.BULB_RED, 0xff3030, 0.35, 5.5);
        bulb(40.5, 33.0, L, Surface.BULB_WARM, 0xffa050, 0.3, 5.0);
        crate(20.4, 39.1, 0.8, 0.9, L);
        crate(33.0, 39.2, 0.7, 0.6, L);

        // ---- 막다른 굴·골방: 버려진 인형 더미, 사슬 ----
        bulb(8.5, 18.0, L, Surface.BULB_WARM, 0xff9040, 0.25, 4.5);
        bulb(5.0, 12.0, L, Surface.BULB_RED, 0xff2020, 0.35, 4.5);
        for (int i = 0; i < 7; i++) {
            dolls.add(new DecorDoll(3.5 + (i * 37 % 4) * 0.8, y, 13.2 + (i % 2) * 0.5, (i * 3) % 4, i % 4, 0.9 + (i % 3) * 0.2));
        }
        part(Surface.CHAIN, 6.6, y + 1.0, 10.0, 6.7, y + 2.6, 10.1);
        part(Surface.CHAIN, 4.0, y + 1.2, 10.0, 4.1, y + 2.6, 10.1);

        // ---- 인형 창고: 인형이 앉은 선반이 미로처럼 ----
        int seed = 20;
        double[][] rowsX = {
                {10.0, 23.5, 30.0}, {10.0, 32.0, 40.0}, {10.0, 42.0, 47.5},
                {13.0, 22.0, 26.0}, {13.0, 28.0, 36.0}, {13.0, 38.0, 46.0},
                {16.0, 24.0, 33.0}, {16.0, 35.0, 48.0},
                {19.0, 22.0, 28.0}, {19.0, 30.0, 39.0}, {19.0, 41.0, 47.0},
                {22.0, 24.0, 31.0}, {22.0, 33.0, 44.0}, {22.0, 46.0, 48.0}};
        for (double[] r : rowsX) {
            shelf(r[1], r[0], r[2], r[0] + 0.7, 4, 2.0, Surface.DARK_WOOD, L, 0.8, 1, seed, 0, 2);
            seed += 13;
        }
        double[][] colsZ = {{31.0, 13.7, 16.0}, {37.0, 19.7, 22.0}, {26.0, 16.7, 19.0}, {44.5, 10.7, 13.0}};
        for (double[] c : colsZ) {
            shelf(c[0], c[1], c[0] + 0.7, c[2], 4, 2.0, Surface.DARK_WOOD, L, 0.8, 1, seed, 1, 3);
            seed += 11;
        }
        dolls.add(new DecorDoll(41.0, y, 21.6, 3, 3, 1.1));
        dolls.add(new DecorDoll(23.0, y, 24.6, 2, 0, 1.0));
        bulb(27.0, 11.5, L, Surface.BULB_RED, 0xff6a8a, 0.45, 6.5);
        bulb(40.0, 17.5, L, Surface.BULB_WARM, 0xffb080, 0.35, 6.0);
        bulb(33.0, 23.5, L, Surface.BULB_WARM, 0xffa070, 0.3, 5.5);

        // ---- 전기실: 배전반 LED, 책상 ----
        block(Surface.METAL, 51.2, y, 19.0, 56.8, y + 2.2, 19.6);
        part(Surface.LED_PANEL, 2, 51.5, y + 0.8, 19.6, 56.5, y + 1.9, 19.63);
        table(52.0, 23.0, 54.4, 24.0, 0.78, Surface.METAL, Surface.METAL, L);
        lamp(54.0, y + 1.4, 20.5, 0x60ff90, 0.45, 4.5);

        // ---- 박사의 작업실: 작업대(만들다 만 인형), 인형 선반, 묶는 의자, 붉은 전등 ----
        table(5.0, 37.6, 15.8, 38.9, 0.9, Surface.DARK_WOOD, Surface.DARK_WOOD, L);
        for (int i = 0; i < 6; i++) dolls.add(new DecorDoll(5.8 + i * 1.35, y + 0.9, 38.2, 0, i % 4, 0.75));
        shelf(4.0, 31.0, 4.7, 36.0, 4, 2.2, Surface.DARK_WOOD, L, 91, 1);
        chair(10.5, 34.0, 2, Surface.FABRIC_BROWN, L);
        part(Surface.CHAIN, 10.25, y + 0.5, 33.7, 10.75, y + 0.56, 34.3);
        sign(Surface.SIGN_WORKSHOP, 0, 11.0, y + 1.5, 38.94, 13.5, y + 2.2, 39.0);
        block(Surface.METAL, 15.0, y, 30.0, 16.9, y + 2.0, 30.8);
        bulb(10.0, 34.5, L, Surface.BULB_RED, 0xff2020, 0.9, 8.0);

        // ---- 냉동 창고: 금속 선반 두 줄, 얼음 상자, 차가운 빛 ----
        shelf(22.0, 31.5, 36.5, 32.2, 4, 1.9, Surface.METAL, L, 0);
        shelf(22.0, 34.5, 36.5, 35.2, 4, 1.9, Surface.METAL, L, 0);
        block(Surface.FROST, 21.0, y, 36.4, 24.0, y + 1.2, 38.0);
        block(Surface.FROST, 30.0, y, 36.6, 33.5, y + 0.9, 38.0);
        bulb(26.0, 33.3, L, Surface.BULB_COLD, 0x80c8ff, 0.65, 7.5);
        bulb(34.5, 33.3, L, Surface.BULB_COLD, 0x80c8ff, 0.45, 6.0);

        // ---- 보일러실: 보일러 둘, 배관, 공구 선반 ----
        block(Surface.RUSTY, 46.0, y, 32.0, 49.0, y + 2.4, 35.0);
        part(Surface.BOILER_GLOW, 2, 46.8, y + 0.4, 35.0, 48.2, y + 0.9, 35.04);
        block(Surface.RUSTY, 51.0, y, 36.0, 54.0, y + 2.6, 39.0);
        part(Surface.BOILER_GLOW, 3, 50.96, y + 0.4, 36.8, 51.0, y + 0.9, 38.2);
        part(Surface.RUSTY, 49.0, y + 2.0, 33.3, 51.2, y + 2.25, 33.55);
        part(Surface.RUSTY, 43.0, B1_CEIL - 0.4, 30.2, 61, B1_CEIL - 0.2, 30.45);
        shelf(43.0, 37.0, 43.7, 41.5, 3, 1.5, Surface.METAL, L, 0);
        crate(57.0, 31.0, 1.2, 1.4, L);
        crate(58.4, 31.2, 1.0, 0.9, L);
        lamp(47.5, y + 0.6, 35.6, 0xff6a20, 0.9, 6.0);
        lamp(50.4, y + 0.6, 37.5, 0xff6a20, 0.7, 5.0);
        bulb(55.0, 33.5, L, Surface.BULB_WARM, 0xffb060, 0.35, 5.0);
    }

    /** 계단 칸은 두 층 모두에 같은 자리로 판다 */
    private void buildStair() {
        buildingLevel = F1;
        carve(F1, stair.x0(), stair.z0(), stair.x1(), stair.z1(), Zone.STAIR);
        carve(B1, stair.x0(), stair.z0(), stair.x1(), stair.z1(), Zone.STAIR);
        // 계단 중간 벽등 (어둡지만 발밑은 보이게)
        double mz = stair.z0() + stair.length() / 2;
        lamp(stair.x0() + 0.95, -1.0, mz, 0xffb070, 0.55, 6.0);
        part(Surface.BULB_WARM, stair.x0() - 0.02, -0.1, mz - 0.1, stair.x0() + 0.04, 0.1, mz + 0.1);
    }

    /** 열쇠 후보 자리 13곳 (서버가 하나를 무작위로 고른다). 놓인 면 높이 + 0.02 */
    private void buildKeySpots() {
        key(49.6, F1_FLOOR + 0.78, 4.55, "박사 방 책상");
        key(51.5, F1_FLOOR + 0.9, 23.7, "주방 작업대");
        key(10.9, F1_FLOOR + 0.5, 26.9, "놀이방 장난감 상자");
        key(57.3, F1_FLOOR + 0.85, 6.2, "화장실 세면대");
        key(41.1, F1_FLOOR + 1.0, 7.6, "창고 안쪽 상자 위");
        key(17.4, F1_FLOOR + 0.75, 6.3, "파티룸 케이크 탁자");
        key(26.0, F1_FLOOR + 0.08, 4.35, "막다른 복도 인형 진열장");
        key(14.6, B1_FLOOR + 0.9, 38.25, "박사의 작업대");
        key(43.35, B1_FLOOR + 0.78, 39.5, "보일러실 공구 선반");
        key(34.0, B1_FLOOR + 0.67, 34.85, "냉동 창고 선반");
        key(41.5, B1_FLOOR + 0.0, 21.0, "인형 창고 미로 안쪽");
        key(53.0, B1_FLOOR + 0.78, 23.5, "전기실 책상");
        key(4.0, B1_FLOOR + 0.0, 11.0, "막다른 골방");
    }

    private void key(double x, double y, double z, String label) {
        keySpots.add(new KeySpot(keySpots.size(), x, y + 0.02, z, label));
    }
}
