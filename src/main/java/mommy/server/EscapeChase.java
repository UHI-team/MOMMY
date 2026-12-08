package mommy.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import mommy.common.Protocol;
import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;
import mommy.common.escape.FpsState;

/**
 * 3D 탈출의 추격: 건물을 돌아다니며 쫓아오는 인형과 해피 박사 (EscapePhase 가 tick 마다 부른다).
 *
 * 건물이 깨어나는 단계 (열쇠가 하나씩 나올 때마다 FRENZY_DELAY_MS 연출 뒤 한 단계씩)
 *   0 조용함 (열쇠 전): 인형 셋(frenzyOnly=false)이 자기 구역을 느리게 돌아다니다,
 *     같은 층 DOLL_SIGHT_M 안에서 벽에 안 가린 사람을 보면 DOLL_CHASE_SPEED 로 쫓는다. LOSE_SIGHT_MS 동안 못 보면 포기.
 *   1 깨어남 (열쇠 하나): 광란용 인형 중 앞의 절반이 나오고, 모두 빨라지고 멀리 본다(AWAKE_*).
 *   2 광란 (열쇠 둘): 나머지 인형도 나오고 더 빨라진다(FRENZY_*). 해피 박사가 열쇠 든 사람(없으면 가장 가까운 사람)과
 *     같은 층의 적당히 먼 자리(길로 10~20칸)에 나타나, 보든 안 보든 그 사람을 끝까지 쫓는다.
 *   박사만 계단을 써서 층을 넘나든다 (두 층 격자를 계단 칸으로 이은 그래프에서 BFS).
 *   박사는 기괴하게: 짧게 멈칫(고개를 홱홱)했다가 튀어 나가기를 되풀이한다.
 * 잡음
 *   누군가 CATCH_RADIUS 안 → Event. 모두 출발 자리로, 조용함으로(박사·추가 인형은 FDOLL|id|GONE 으로 치움),
 *   CAUGHT_SCARE_MS + AFTER_CAUGHT_REST_MS 동안 멈춘다. 자물쇠에 꽂아 둔 열쇠가 있으면 쉰 뒤 그만큼 다시 깨어난다.
 *
 * 위치는 초당 FDOLL_HZ 번 FDOLL|id|종류|x|z|yaw 로 보낸다 (takeMessages 로 꺼내 감). y 는 보내지 않는다:
 * 서버도 클라이언트도 "직전 높이의 층 바닥(계단이면 비탈)" 으로 이어서 정한다.
 *
 * 걸을 수 있는 칸: 방바닥 중 출구 문·뒷골목이 아니고, 가운데가 소품(탁자·선반)에 덮이지 않은 칸.
 * 계단 칸은 박사만 쓴다.
 *
 * 담당: 이성수(서버·판정)
 */
final class EscapeChase {

    enum Mode { WANDER, CHASE }

    /** 추격자 하나 */
    static final class Chaser {
        final EscapeMap.ChaserSpawn spawn;
        boolean active;
        double x, y, z, yaw;
        Mode mode = Mode.WANDER;
        int target;            // 쫓는 playerId (0 = 없음)
        double goalX, goalZ;
        long lastSeenMs;
        long repathAtMs;
        /** 갈 칸들: {층, cx, cz} */
        List<int[]> path = new ArrayList<>();
        long burstUntilMs, pauseUntilMs;
        /** 박사: 꾀어낸 사람과 그 끝 시각 */
        int lureTarget;
        long lureUntilMs;

        Chaser(EscapeMap.ChaserSpawn spawn) {
            this.spawn = spawn;
            placeAt(spawn.level(), spawn.x(), spawn.z());
        }

        void placeAt(int level, double px, double pz) {
            x = px;
            z = pz;
            y = EscapeMap.floorOf(level);
            yaw = 180;
            mode = Mode.WANDER;
            target = 0;
            path.clear();
            goalX = x;
            goalZ = z;
            repathAtMs = 0;
            burstUntilMs = 0;
            pauseUntilMs = 0;
            lureTarget = 0;
            lureUntilMs = 0;
        }

        boolean isDoctor() {
            return Protocol.FDOLL_DOCTOR.equals(spawn.kind());
        }

        int level() {
            return EscapeMap.levelOf(y);
        }
    }

    /** 잡힘: 잡힌 사람과 잡은 추격자 종류 (로그·균형 시험용) */
    record Event(int caughtPlayerId, String byKind) {
    }

    private final EscapeMap map;
    private final Random random;
    private final List<Chaser> chasers = new ArrayList<>();
    /** [층][z][x] 인형이 설 수 있는 칸 (계단 빼고) */
    private final boolean[][][] free = new boolean[2][EscapeMap.H][EscapeMap.W];
    private final List<String> outbox = new ArrayList<>();

    private long startedAt = -1;
    private long lastTick = -1;
    private long frozenUntil;
    private long nextSendAt;
    /** 깨어난 단계: 0 조용함, 1 깨어남, 2 광란(박사) */
    private int stage;
    /** 나와 있는 열쇠 수로 정한 가야 할 단계 */
    private int wantStage;
    /** 다음 단계로 올라가는 시각 (-1 = 없음) */
    private long stageAt = -1;
    /** 열쇠를 든 사람들 (꽂은 열쇠는 빼고) */
    private Set<Integer> holders = Set.of();

    EscapeChase(EscapeMap map, Random random) {
        this.map = map;
        this.random = random;
        for (int level = 0; level < 2; level++) {
            for (int cz = 0; cz < EscapeMap.H; cz++) {
                for (int cx = 0; cx < EscapeMap.W; cx++) free[level][cz][cx] = computeFree(level, cx, cz);
            }
        }
        for (EscapeMap.ChaserSpawn s : map.chaserSpawns()) chasers.add(new Chaser(s));
        calmAll();
    }

    private boolean computeFree(int level, int cx, int cz) {
        EscapeMap.Zone zn = map.zone(level, cx, cz);
        if (zn == EscapeMap.Zone.SOLID || zn == EscapeMap.Zone.STAIR || zn == EscapeMap.Zone.DOOR || zn == EscapeMap.Zone.OUTSIDE) {
            return false;
        }
        double px = cx + 0.5, pz = cz + 0.5, floor = EscapeMap.floorOf(level);
        for (EscapeMap.Box b : map.solids()) {
            if (b.y1() <= floor + 0.3 || b.y0() >= floor + 1.6) continue;
            if (px > b.x0() - 0.15 && px < b.x1() + 0.15 && pz > b.z0() - 0.15 && pz < b.z1() + 0.15) return false;
        }
        return true;
    }

    // ==================================================================
    // EscapePhase 가 부르는 것
    // ==================================================================

    /** 단계 시작: 조용한 상태, 시계 처음부터 */
    void reset() {
        startedAt = -1;
        lastTick = -1;
        frozenUntil = 0;
        nextSendAt = 0;
        outbox.clear();
        holders = Set.of();
        wantStage = 0;
        stageAt = -1;
        calmAll();
    }

    /**
     * 열쇠 상황이 바뀜.
     * @param keyHolders 열쇠를 손에 든 사람들
     * @param keysOut    제자리에 없는 열쇠 수 (든 것 + 꽂은 것) → 이만큼 건물이 깨어난다 (최대 2)
     */
    void setKeys(Set<Integer> keyHolders, int keysOut, long now) {
        holders = Set.copyOf(keyHolders);
        wantStage = Math.max(0, Math.min(2, keysOut));
        if (wantStage > stage && stageAt < 0) stageAt = Math.max(now, frozenUntil) + EscapeRules.FRENZY_DELAY_MS;
    }

    /** 테스트용: 한 사람이 열쇠를 집음 (나온 열쇠 수 하나 늘림) */
    void keyPicked(int holder, long now) {
        java.util.Set<Integer> h = new java.util.HashSet<>(holders);
        h.add(holder);
        setKeys(h, wantStage + 1, now);
    }

    List<Chaser> chasers() {
        return chasers;
    }

    /** 박사까지 나온 광란인지 */
    boolean isFrenzy() {
        return stage >= 2;
    }

    /** 깨어난 단계 0~2 */
    int stage() {
        return stage;
    }

    boolean isFree(int level, int cx, int cz) {
        if (level < 0 || level > 1 || cx < 0 || cz < 0 || cx >= EscapeMap.W || cz >= EscapeMap.H) return false;
        return free[level][cz][cx];
    }

    /** 박사용: 계단 칸도 걸을 수 있다 */
    boolean isFreeForDoctor(int level, int cx, int cz) {
        return isFree(level, cx, cz) || map.zone(level, cx, cz) == EscapeMap.Zone.STAIR;
    }

    /** 보낼 FDOLL 들을 꺼낸다 */
    List<String> takeMessages() {
        List<String> out = new ArrayList<>(outbox);
        outbox.clear();
        return out;
    }

    /**
     * 한 번 움직이고 잡았는지 본다.
     * @param now     서버 시각 (ms)
     * @param last    사람마다 마지막 FSTATE
     * @param inside  아직 건물 안에 있는 사람 (밖으로 나간 사람은 빼고)
     * @return 누가 잡혔으면 Event, 아니면 null
     */
    Event tick(long now, Map<Integer, FpsState> last, Set<Integer> inside) {
        if (startedAt < 0) {
            startedAt = now;
            lastTick = now;
        }
        double dt = Math.max(0, Math.min(0.25, (now - lastTick) / 1000.0));
        lastTick = now;
        if (stageAt >= 0 && now >= stageAt && now >= frozenUntil) raiseStage(now, last);
        boolean moving = now - startedAt >= EscapeRules.CHASE_GRACE_MS && now >= frozenUntil;
        Event event = null;
        if (moving) {
            for (Chaser c : chasers) {
                if (!c.active) continue;
                think(c, now, last, inside);
                move(c, now, dt);
            }
            event = checkCatch(last, inside);
            if (event != null) {
                frozenUntil = now + EscapeRules.CAUGHT_SCARE_MS + EscapeRules.AFTER_CAUGHT_REST_MS;
                holders = Set.of();
                stageAt = -1;
                calmAll();
            }
        }
        if (now >= nextSendAt || event != null) {
            nextSendAt = now + 1000 / EscapeRules.FDOLL_HZ - 5;
            for (Chaser c : chasers) {
                if (c.active) outbox.add(Protocol.fdoll(c.spawn.id(), c.spawn.kind(), c.x, c.z, FpsState.wrapDegrees(c.yaw)));
            }
        }
        return event;
    }

    // ==================================================================
    // 조용함 ↔ 광란
    // ==================================================================

    /** 조용한 상태로: 광란 때만 나오는 것은 치우고(GONE), 나머지는 출발 자리로 */
    private void calmAll() {
        stage = 0;
        for (Chaser c : chasers) {
            boolean wasActive = c.active;
            c.placeAt(c.spawn.level(), c.spawn.x(), c.spawn.z());
            c.active = !c.spawn.frenzyOnly();
            if (wasActive && !c.active) {
                outbox.add(Protocol.fdoll(c.spawn.id(), EscapeRules.FDOLL_GONE, c.x, c.z, 0));
            }
        }
    }

    /** 한 단계 더 깨어난다: 1 = 광란용 인형 앞 절반, 2 = 나머지 인형 + 해피 박사 */
    private void raiseStage(long now, Map<Integer, FpsState> last) {
        stage = Math.min(2, stage + 1);
        stageAt = stage < wantStage ? now + EscapeRules.FRENZY_DELAY_MS : -1;
        List<Chaser> extra = new ArrayList<>();
        for (Chaser c : chasers) if (c.spawn.frenzyOnly() && !c.isDoctor()) extra.add(c);
        int half = (extra.size() + 1) / 2;
        for (Chaser c : chasers) {
            if (!c.spawn.frenzyOnly() || c.active) continue;
            boolean wake;
            if (c.isDoctor()) wake = stage >= 2;
            else wake = stage >= 2 || extra.indexOf(c) < half;
            if (!wake) continue;
            c.active = true;
            double[] spot = c.isDoctor() ? doctorSpawnFor(doctorAnchor(last)) : farSpawnFor(c.spawn, last);
            c.placeAt((int) spot[0], spot[1], spot[2]);
            c.lastSeenMs = now;
        }
    }

    /** 박사가 나타날 기준이 되는 사람: 열쇠 든 사람, 없으면 아무나 */
    private FpsState doctorAnchor(Map<Integer, FpsState> last) {
        for (int h : holders) {
            if (last.get(h) != null) return last.get(h);
        }
        for (FpsState s : last.values()) return s;
        return null;
    }

    /** 출구 문 앞 (길찾기 목표) */
    private static final double DOOR_GOAL_X = EscapeMap.DOOR_CX - 0.5, DOOR_GOAL_Z = (EscapeMap.DOOR_CZ0 + EscapeMap.DOOR_CZ1 + 1) / 2.0;

    /**
     * 박사 자리 {층, x, z}: 열쇠 든 사람과 같은 층에서 길로 적당히 먼(12~24칸) 곳,
     * 그리고 출구 문에서 열쇠 든 사람보다 먼 곳(등 뒤)을 고른다 → 도망갈 길 앞을 막고 나타나지 않는다.
     */
    double[] doctorSpawnFor(FpsState holder) {
        List<EscapeMap.DoctorSpawn> spots = map.doctorSpawns();
        if (holder == null) {
            EscapeMap.DoctorSpawn s = spots.get(0);
            return new double[]{s.level(), s.x(), s.z()};
        }
        int level = EscapeMap.levelOf(holder.y());
        int holderToDoor = findPath(level, holder.x(), holder.z(), EscapeMap.F1, DOOR_GOAL_X, DOOR_GOAL_Z, true).size();
        EscapeMap.DoctorSpawn best = null;
        double bestScore = Double.MAX_VALUE;
        int ideal = (EscapeRules.DOCTOR_SPAWN_MIN_CELLS + EscapeRules.DOCTOR_SPAWN_MAX_CELLS) / 2;
        for (EscapeMap.DoctorSpawn s : spots) {
            if (s.level() != level) continue;
            int toHolder = findPath(s.level(), s.x(), s.z(), level, holder.x(), holder.z(), true).size();
            if (toHolder == 0) continue;
            int toDoor = findPath(s.level(), s.x(), s.z(), EscapeMap.F1, DOOR_GOAL_X, DOOR_GOAL_Z, true).size();
            double score = Math.abs(toHolder - ideal)
                    + (toHolder < EscapeRules.DOCTOR_SPAWN_MIN_CELLS ? 100 : 0)
                    + (toDoor < holderToDoor + 3 ? 60 + (holderToDoor - toDoor) : 0); // 출구 쪽(앞)이면 크게 벌점
            if (score < bestScore) {
                bestScore = score;
                best = s;
            }
        }
        if (best == null) best = spots.get(0);
        return new double[]{best.level(), best.x(), best.z()};
    }

    /** 광란 때 새로 나오는 인형 자리: 자기 층 후보 중 사람들에게서 가장 멀고 눈에 안 띄는 곳 */
    private double[] farSpawnFor(EscapeMap.ChaserSpawn sp, Map<Integer, FpsState> last) {
        List<double[]> cands = new ArrayList<>();
        cands.add(new double[]{sp.x(), sp.z()});
        for (EscapeMap.DoctorSpawn d : map.doctorSpawns()) {
            if (d.level() == sp.level()) cands.add(new double[]{d.x(), d.z()});
        }
        double[] best = cands.get(0);
        double bestScore = -Double.MAX_VALUE;
        for (double[] c : cands) {
            double nearest = 1e9;
            boolean seen = false;
            for (FpsState s : last.values()) {
                if (EscapeMap.levelOf(s.y()) != sp.level()) continue;
                nearest = Math.min(nearest, Math.hypot(s.x() - c[0], s.z() - c[1]));
                if (map.lineOfSight(sp.level(), c[0], c[1], s.x(), s.z(), false)) seen = true;
            }
            double score = Math.min(nearest, 30) - (seen ? 20 : 0);
            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }
        return new double[]{sp.level(), best[0], best[1]};
    }

    // ==================================================================
    // 한 추격자의 생각과 걸음
    // ==================================================================

    private void think(Chaser c, long now, Map<Integer, FpsState> last, Set<Integer> inside) {
        if (c.isDoctor()) {
            thinkDoctor(c, now, last, inside);
            return;
        }
        double sight = stage >= 2 ? EscapeRules.FRENZY_SIGHT_M : stage == 1 ? EscapeRules.AWAKE_SIGHT_M : EscapeRules.DOLL_SIGHT_M;
        int seen = 0;
        double best = sight;
        for (int pid : inside) {
            FpsState s = last.get(pid);
            if (s == null || EscapeMap.levelOf(s.y()) != c.level()) continue;
            if (map.zoneAt(s.x(), s.y(), s.z()) == EscapeMap.Zone.STAIR) continue; // 인형은 계단을 안 쓴다
            double d = Math.hypot(s.x() - c.x, s.z() - c.z) - (holders.contains(pid) ? 2.0 : 0); // 열쇠 든 사람을 더 노림
            if (d < best && map.lineOfSight(c.level(), c.x, c.z, s.x(), s.z(), false)) {
                best = d;
                seen = pid;
            }
        }
        if (seen != 0) {
            FpsState s = last.get(seen);
            c.mode = Mode.CHASE;
            c.target = seen;
            c.lastSeenMs = now;
            c.goalX = s.x();
            c.goalZ = s.z();
            if (now >= c.repathAtMs || c.path.isEmpty()) {
                c.path = findPath(c.level(), c.x, c.z, c.level(), s.x(), s.z(), false);
                c.repathAtMs = now + 400;
            }
            return;
        }
        if (c.mode == Mode.CHASE && now - c.lastSeenMs > EscapeRules.LOSE_SIGHT_MS) {
            c.mode = Mode.WANDER;
            c.target = 0;
            c.path.clear();
        }
        if (c.path.isEmpty()) {
            if (c.mode == Mode.CHASE) { // 마지막으로 본 자리에 왔는데 없다
                c.mode = Mode.WANDER;
                c.target = 0;
            }
            int[] cell = randomRoamCell(c);
            if (cell != null) {
                c.goalX = cell[0] + 0.5;
                c.goalZ = cell[1] + 0.5;
                c.path = findPath(c.level(), c.x, c.z, c.level(), c.goalX, c.goalZ, false);
            }
        }
    }

    /**
     * 박사: 열쇠 든 사람(없으면 가장 가까운 사람)을 보든 안 보든 쫓는다. 층이 달라도 계단으로.
     * 협동: 다른 사람이 가까이서 눈에 띄면 잠깐 그 사람에게 꾀인다 (DOCTOR_LURE_*).
     */
    private void thinkDoctor(Chaser c, long now, Map<Integer, FpsState> last, Set<Integer> inside) {
        // 쫓을 사람: 열쇠 든 사람 중 가장 가까운 사람
        int holder = 0;
        double holderD = Double.MAX_VALUE;
        for (int h : holders) {
            FpsState hs = last.get(h);
            if (!inside.contains(h) || hs == null) continue;
            double d = Math.hypot(hs.x() - c.x, hs.z() - c.z) + Math.abs(hs.y() - c.y) * 4;
            if (d < holderD) {
                holderD = d;
                holder = h;
            }
        }
        int target = holder;
        if (target != 0) {
            if (c.lureTarget != 0 && (now >= c.lureUntilMs || !inside.contains(c.lureTarget) || last.get(c.lureTarget) == null)) {
                c.lureTarget = 0;
            }
            if (c.lureTarget == 0) {
                for (int pid : inside) {
                    if (holders.contains(pid)) continue;
                    FpsState s = last.get(pid);
                    if (s == null || EscapeMap.levelOf(s.y()) != c.level()) continue;
                    double d = Math.hypot(s.x() - c.x, s.z() - c.z);
                    if (d <= EscapeRules.DOCTOR_LURE_M && d < holderD && map.lineOfSight(c.level(), c.x, c.z, s.x(), s.z(), false)) {
                        c.lureTarget = pid;
                        c.lureUntilMs = now + EscapeRules.DOCTOR_LURE_MS;
                        c.repathAtMs = 0;
                        break;
                    }
                }
            }
            if (c.lureTarget != 0) target = c.lureTarget;
        }
        if (target == 0) {
            double best = Double.MAX_VALUE;
            for (int pid : inside) {
                FpsState s = last.get(pid);
                if (s == null) continue;
                double d = Math.hypot(s.x() - c.x, s.z() - c.z) + Math.abs(s.y() - c.y) * 4;
                if (d < best) {
                    best = d;
                    target = pid;
                }
            }
        }
        if (target == 0) return;
        FpsState s = last.get(target);
        c.mode = Mode.CHASE;
        c.target = target;
        c.goalX = s.x();
        c.goalZ = s.z();
        if (now >= c.repathAtMs || c.path.isEmpty()) {
            c.path = findPath(c.level(), c.x, c.z, EscapeMap.levelOf(s.y()), s.x(), s.z(), true);
            c.repathAtMs = now + 350;
        }
    }

    /** 경로를 따라 한 걸음 */
    private void move(Chaser c, long now, double dt) {
        double speed;
        if (c.isDoctor()) {
            speed = EscapeRules.DOCTOR_SPEED;
            if (now < c.pauseUntilMs) {
                c.yaw += (random.nextDouble() - 0.5) * 80; // 멈칫하며 고개를 홱홱
                return;
            }
            if (now >= c.burstUntilMs) {
                c.pauseUntilMs = now + 120 + random.nextInt(200);
                c.burstUntilMs = c.pauseUntilMs + 600 + random.nextInt(900);
                return;
            }
            speed *= 1.2; // 튀어 나가는 동안 빠르게 (멈칫한 시간을 메운다)
        } else if (c.mode == Mode.CHASE) {
            speed = stage >= 2 ? EscapeRules.FRENZY_CHASE_SPEED : stage == 1 ? EscapeRules.AWAKE_CHASE_SPEED : EscapeRules.DOLL_CHASE_SPEED;
        } else {
            speed = stage >= 2 ? EscapeRules.FRENZY_WANDER_SPEED : stage == 1 ? EscapeRules.AWAKE_WANDER_SPEED : EscapeRules.DOLL_WANDER_SPEED;
        }
        double budget = speed * dt;
        for (int guard = 0; guard < 16 && budget > 1e-6; guard++) {
            double tx, tz;
            boolean finalApproach = c.path.size() <= 1 && c.mode == Mode.CHASE;
            if (finalApproach) {
                tx = c.goalX;
                tz = c.goalZ;
            } else if (!c.path.isEmpty()) {
                int[] next = c.path.get(0);
                tx = next[1] + 0.5;
                tz = next[2] + 0.5;
            } else {
                return;
            }
            double dx = tx - c.x, dz = tz - c.z, d = Math.hypot(dx, dz);
            if (d < 1e-6) {
                if (!c.path.isEmpty()) c.path.remove(0);
                else return;
                continue;
            }
            double step = Math.min(budget, d);
            c.x += dx / d * step;
            c.z += dz / d * step;
            c.y = map.floorAt(EscapeMap.levelOf(c.y), c.x, c.z); // 계단이면 비탈을 따라
            c.yaw = Math.toDegrees(Math.atan2(dx, -dz));
            budget -= step;
            if (step >= d) {
                if (!c.path.isEmpty()) c.path.remove(0);
                if (c.path.isEmpty() && !finalApproach) return;
                if (finalApproach) return;
            }
        }
    }

    private Event checkCatch(Map<Integer, FpsState> last, Set<Integer> inside) {
        for (Chaser c : chasers) {
            if (!c.active) continue;
            for (int pid : inside) {
                FpsState s = last.get(pid);
                if (s == null || EscapeMap.inExitZone(s.x(), s.y(), s.z())) continue;
                if (Math.abs(s.y() - c.y) > EscapeRules.CATCH_HEIGHT) continue; // 점프·소품 위여도 잡힘 (층이 다르면 안 잡힘)
                if (Math.hypot(s.x() - c.x, s.z() - c.z) <= EscapeRules.CATCH_RADIUS) return new Event(pid, c.spawn.kind());
            }
        }
        return null;
    }

    private int[] randomRoamCell(Chaser c) {
        for (int tries = 0; tries < 80; tries++) {
            int cx = random.nextInt(EscapeMap.W), cz = random.nextInt(EscapeMap.H);
            if (isFree(c.level(), cx, cz) && c.spawn.roam().contains(map.zone(c.level(), cx, cz))) return new int[]{cx, cz};
        }
        return null;
    }

    // ==================================================================
    // 길 찾기 (격자 BFS, 4방향)
    // ==================================================================

    /**
     * (fromLevel, fx, fz) 에서 (toLevel, tx, tz) 까지 칸 목록 {층, cx, cz} (출발 칸 다음부터).
     * doctor = true 면 계단 칸도 지나가고 계단 칸에서 다른 층으로 갈 수 있다. 목표가 막혔으면 옆 칸으로. 길이 없으면 빈 목록.
     */
    List<int[]> findPath(int fromLevel, double fx, double fz, int toLevel, double tx, double tz, boolean doctor) {
        int w = EscapeMap.W, h = EscapeMap.H, plane = w * h;
        int sx = (int) Math.floor(fx), sz = (int) Math.floor(fz);
        int gx = (int) Math.floor(tx), gz = (int) Math.floor(tz);
        if (sx < 0 || sz < 0 || sx >= w || sz >= h) return new ArrayList<>();
        int gl = toLevel;
        if (!walk(gl, gx, gz, doctor)) {
            int[] near = nearestFree(gl, gx, gz, doctor);
            if (near == null) return new ArrayList<>();
            gx = near[0];
            gz = near[1];
        }
        int start = fromLevel * plane + sz * w + sx;
        int goal = gl * plane + gz * w + gx;
        int[] prev = new int[2 * plane];
        Arrays.fill(prev, -2);
        prev[start] = -1;
        ArrayDeque<Integer> q = new ArrayDeque<>();
        q.add(start);
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        boolean found = false;
        while (!q.isEmpty()) {
            int cur = q.poll();
            if (cur == goal) {
                found = true;
                break;
            }
            int lv = cur / plane, rest = cur % plane, cx = rest % w, cz = rest / w;
            for (int[] d : dirs) {
                int nx = cx + d[0], nz = cz + d[1];
                if (!walk(lv, nx, nz, doctor)) continue;
                int ni = lv * plane + nz * w + nx;
                if (prev[ni] != -2) continue;
                prev[ni] = cur;
                q.add(ni);
            }
            if (doctor && map.zone(lv, cx, cz) == EscapeMap.Zone.STAIR) { // 계단 칸: 같은 자리의 다른 층으로
                int ni = (1 - lv) * plane + rest;
                if (prev[ni] == -2) {
                    prev[ni] = cur;
                    q.add(ni);
                }
            }
        }
        List<int[]> path = new ArrayList<>();
        if (!found) return path;
        for (int cur = goal; cur != start && cur >= 0; cur = prev[cur]) {
            int lv = cur / plane, rest = cur % plane;
            int[] cell = {lv, rest % w, rest / w};
            if (!path.isEmpty() && path.get(0)[1] == cell[1] && path.get(0)[2] == cell[2]) continue; // 층만 바뀐 칸은 한 번만
            path.add(0, cell);
        }
        return path;
    }

    private boolean walk(int level, int cx, int cz, boolean doctor) {
        return doctor ? isFreeForDoctor(level, cx, cz) : isFree(level, cx, cz);
    }

    private int[] nearestFree(int level, int cx, int cz, boolean doctor) {
        for (int r = 1; r <= 2; r++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (walk(level, cx + dx, cz + dz, doctor)) return new int[]{cx + dx, cz + dz};
                }
            }
        }
        return null;
    }
}
