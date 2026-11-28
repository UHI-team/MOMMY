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
 * 3D 탈출 2단계: 건물을 돌아다니며 쫓아오는 인형과 해피 박사 (EscapePhase 가 tick 마다 부른다).
 *
 * 추격자는 EscapeMap.chaserSpawns 에 정한 넷(박사·토끼는 1층, 도자기·조각은 지하)이고 자기 층을 떠나지 않는다.
 *   돌아다님(WANDER): 자기 구역(roam) 안의 아무 칸을 골라 격자 BFS 로 걸어간다.
 *   쫓음(CHASE):      같은 층의 사람이 CHASE_SIGHT_M 안에 있고 벽에 안 가리면 그 사람에게 간다.
 *                     5초 동안 못 보면 마지막으로 본 자리까지 가 보고 다시 돌아다닌다.
 *   잡음:             CATCH_RADIUS 안 → Event(잡힌 사람). 그 뒤 CAUGHT_SCARE_MS + 2.5초 동안 멈추고, 모두 출발 자리로.
 * 박사는 빠르고(DOCTOR_SPEED) 기괴하게: 짧게 멈칫했다가 튀어 나가기를 되풀이하고 고개를 홱홱 돌린다.
 * 시작 뒤 CHASE_GRACE_MS 동안은 둘러볼 시간이라 움직이지 않는다.
 * 위치는 초당 FDOLL_HZ 번 FDOLL 로 보낸다 (takeMessages 로 꺼내 감).
 *
 * 걸을 수 있는 칸: 자기 층의 방바닥 중 계단·출구 문·뒷골목이 아니고, 가운데가 소품(탁자·선반)에 덮이지 않은 칸.
 *
 * 담당: 이성수(서버·판정)
 */
final class EscapeChase {

    enum Mode { WANDER, CHASE }

    /** 추격자 하나 (서버 안에서만 씀) */
    static final class Chaser {
        final EscapeMap.ChaserSpawn spawn;
        double x, z, yaw;
        Mode mode = Mode.WANDER;
        int target;            // 쫓는 playerId (0 = 없음)
        double goalX, goalZ;   // 지금 가려는 곳
        long lastSeenMs;
        long repathAtMs;
        List<int[]> path = new ArrayList<>();
        // 박사의 멈칫·튀어나감
        long burstUntilMs;
        long pauseUntilMs;

        Chaser(EscapeMap.ChaserSpawn spawn) {
            this.spawn = spawn;
            home();
        }

        void home() {
            x = spawn.x();
            z = spawn.z();
            yaw = 180;
            mode = Mode.WANDER;
            target = 0;
            path.clear();
            goalX = x;
            goalZ = z;
            repathAtMs = 0;
        }

        boolean isDoctor() {
            return Protocol.FDOLL_DOCTOR.equals(spawn.kind());
        }

        int level() {
            return spawn.level();
        }
    }

    record Event(int caughtPlayerId) {
    }

    private final EscapeMap map;
    private final Random random;
    private final List<Chaser> chasers = new ArrayList<>();
    /** [층][z][x] 추격자가 설 수 있는 칸 */
    private final boolean[][][] free = new boolean[2][EscapeMap.H][EscapeMap.W];
    private final List<String> outbox = new ArrayList<>();

    private long startedAt = -1;
    private long lastTick = -1;
    private long frozenUntil;
    private long nextSendAt;

    EscapeChase(EscapeMap map, Random random) {
        this.map = map;
        this.random = random;
        for (int level = 0; level < 2; level++) {
            for (int cz = 0; cz < EscapeMap.H; cz++) {
                for (int cx = 0; cx < EscapeMap.W; cx++) free[level][cz][cx] = computeFree(level, cx, cz);
            }
        }
        for (EscapeMap.ChaserSpawn s : map.chaserSpawns()) chasers.add(new Chaser(s));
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

    /** 처음 상태로 (단계 시작) */
    void reset() {
        for (Chaser c : chasers) c.home();
        startedAt = -1;
        lastTick = -1;
        frozenUntil = 0;
        nextSendAt = 0;
        outbox.clear();
    }

    List<Chaser> chasers() {
        return chasers;
    }

    boolean isFree(int level, int cx, int cz) {
        if (level < 0 || level > 1 || cx < 0 || cz < 0 || cx >= EscapeMap.W || cz >= EscapeMap.H) return false;
        return free[level][cz][cx];
    }

    /** 보낼 FDOLL 들을 꺼낸다 */
    List<String> takeMessages() {
        List<String> out = new ArrayList<>(outbox);
        outbox.clear();
        return out;
    }

    /**
     * 한 번 움직이고 잡았는지 본다.
     * @param last    사람마다 마지막 FSTATE
     * @param players 아직 안에 있는 사람
     * @return 누가 잡혔으면 Event, 아니면 null
     */
    Event tick(long now, Map<Integer, FpsState> last, Set<Integer> players) {
        if (startedAt < 0) {
            startedAt = now;
            lastTick = now;
        }
        double dt = Math.max(0, Math.min(0.25, (now - lastTick) / 1000.0));
        lastTick = now;
        boolean moving = now - startedAt >= EscapeRules.CHASE_GRACE_MS && now >= frozenUntil;
        Event event = null;
        if (moving) {
            for (Chaser c : chasers) {
                think(c, now, last, players);
                move(c, now, dt);
            }
            event = checkCatch(last, players);
            if (event != null) {
                frozenUntil = now + EscapeRules.CAUGHT_SCARE_MS + 2500;
                for (Chaser c : chasers) c.home();
            }
        }
        if (now >= nextSendAt || event != null) {
            nextSendAt = now + 1000 / EscapeRules.FDOLL_HZ - 5;
            for (Chaser c : chasers) {
                outbox.add(Protocol.fdoll(c.spawn.id(), c.spawn.kind(), c.x, c.z, FpsState.wrapDegrees(c.yaw)));
            }
        }
        return event;
    }

    // ------------------------------------------------------------------

    /** 누구를 쫓을지, 어디로 갈지 정한다 */
    private void think(Chaser c, long now, Map<Integer, FpsState> last, Set<Integer> players) {
        int seen = 0;
        double best = EscapeRules.CHASE_SIGHT_M;
        for (int pid : players) {
            FpsState s = last.get(pid);
            if (s == null || EscapeMap.levelOf(s.y()) != c.level() || EscapeMap.inExitZone(s.x(), s.y(), s.z())) continue;
            if (map.zoneAt(s.x(), s.y(), s.z()) == EscapeMap.Zone.STAIR) continue; // 계단 위는 못 봄 (층을 안 바꾸므로)
            double d = Math.hypot(s.x() - c.x, s.z() - c.z);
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
                c.path = findPath(c.level(), c.x, c.z, s.x(), s.z());
                c.repathAtMs = now + 400;
            }
            return;
        }
        if (c.mode == Mode.CHASE && now - c.lastSeenMs > 5000) {
            c.mode = Mode.WANDER;
            c.target = 0;
            c.path.clear();
        }
        if (c.path.isEmpty()) {
            if (c.mode == Mode.CHASE) {
                c.mode = Mode.WANDER; // 마지막으로 본 자리에 왔는데 없다
                c.target = 0;
            }
            int[] cell = randomRoamCell(c);
            if (cell != null) {
                c.goalX = cell[0] + 0.5;
                c.goalZ = cell[1] + 0.5;
                c.path = findPath(c.level(), c.x, c.z, c.goalX, c.goalZ);
            }
        }
    }

    /** 경로를 따라 한 걸음 */
    private void move(Chaser c, long now, double dt) {
        double speed = c.isDoctor() ? EscapeRules.DOCTOR_SPEED : EscapeRules.DOLL_SPEED;
        if (c.mode == Mode.WANDER) speed *= 0.45;
        if (c.isDoctor()) {
            if (now < c.pauseUntilMs) {
                c.yaw += (random.nextDouble() - 0.5) * 70; // 멈칫하며 고개를 홱홱
                return;
            }
            if (now >= c.burstUntilMs) {
                c.pauseUntilMs = now + 150 + random.nextInt(250);
                c.burstUntilMs = c.pauseUntilMs + 500 + random.nextInt(900);
                return;
            }
            speed *= 1.25; // 튀어 나가는 동안 빠르게 (멈칫한 시간을 메운다)
        }
        double budget = speed * dt;
        while (budget > 1e-6) {
            double tx, tz;
            if (!c.path.isEmpty()) {
                int[] next = c.path.get(0);
                tx = next[0] + 0.5;
                tz = next[1] + 0.5;
                if (c.path.size() == 1 && c.mode == Mode.CHASE) { // 마지막 칸: 사람 쪽으로 곧장
                    tx = c.goalX;
                    tz = c.goalZ;
                }
            } else if (c.mode == Mode.CHASE) {
                tx = c.goalX;
                tz = c.goalZ;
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
            c.yaw = Math.toDegrees(Math.atan2(dx, -dz));
            budget -= step;
            if (step >= d && !c.path.isEmpty()) c.path.remove(0);
            if (step >= d && c.path.isEmpty()) return;
        }
    }

    private Event checkCatch(Map<Integer, FpsState> last, Set<Integer> players) {
        for (Chaser c : chasers) {
            for (int pid : players) {
                FpsState s = last.get(pid);
                if (s == null || EscapeMap.levelOf(s.y()) != c.level()) continue;
                if (Math.abs(s.y() - EscapeMap.floorOf(c.level())) > 1.2) continue; // 계단 중간은 안 잡힘
                if (Math.hypot(s.x() - c.x, s.z() - c.z) <= EscapeRules.CATCH_RADIUS) return new Event(pid);
            }
        }
        return null;
    }

    private int[] randomRoamCell(Chaser c) {
        for (int tries = 0; tries < 60; tries++) {
            int cx = random.nextInt(EscapeMap.W), cz = random.nextInt(EscapeMap.H);
            if (isFree(c.level(), cx, cz) && c.spawn.roam().contains(map.zone(c.level(), cx, cz))) return new int[]{cx, cz};
        }
        return null;
    }

    /**
     * 격자 BFS (4방향). 출발 칸 다음부터 목표 칸까지의 칸 목록. 목표가 막힌 칸이면 그 옆 열린 칸으로.
     * 길이 없으면 빈 목록.
     */
    List<int[]> findPath(int level, double fx, double fz, double tx, double tz) {
        int sx = (int) Math.floor(fx), sz = (int) Math.floor(fz);
        int gx = (int) Math.floor(tx), gz = (int) Math.floor(tz);
        if (!isFree(level, gx, gz)) {
            int[] near = nearestFree(level, gx, gz);
            if (near == null) return new ArrayList<>();
            gx = near[0];
            gz = near[1];
        }
        int w = EscapeMap.W, h = EscapeMap.H;
        int[] prev = new int[w * h];
        Arrays.fill(prev, -2);
        ArrayDeque<Integer> q = new ArrayDeque<>();
        int start = sz * w + sx;
        if (sx < 0 || sz < 0 || sx >= w || sz >= h) return new ArrayList<>();
        prev[start] = -1;
        q.add(start);
        int goal = gz * w + gx;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int cur = q.poll();
            if (cur == goal) break;
            int cx = cur % w, cz = cur / w;
            for (int[] d : dirs) {
                int nx = cx + d[0], nz = cz + d[1];
                if (!isFree(level, nx, nz)) continue;
                int ni = nz * w + nx;
                if (prev[ni] != -2) continue;
                prev[ni] = cur;
                q.add(ni);
            }
        }
        List<int[]> path = new ArrayList<>();
        if (prev[goal] == -2) return path;
        for (int cur = goal; cur != start && cur >= 0; cur = prev[cur]) path.add(0, new int[]{cur % w, cur / w});
        return path;
    }

    private int[] nearestFree(int level, int cx, int cz) {
        for (int r = 1; r <= 2; r++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (isFree(level, cx + dx, cz + dz)) return new int[]{cx + dx, cz + dz};
                }
            }
        }
        return null;
    }
}
