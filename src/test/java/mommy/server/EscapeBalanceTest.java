package mommy.server;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import mommy.common.Message;
import mommy.common.Protocol;
import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;
import mommy.common.escape.FpsState;

/**
 * 추격 균형 시뮬레이션: "무섭지만 둘이 협력하면 빠져나갈 수 있게".
 * 열쇠 자리마다, 그 자리가 "마지막 열쇠"라고 치고(다른 열쇠는 이미 들고 있음 → 집는 순간 건물이 다 깨어나 박사까지 나온다)
 * 열쇠 든 사람(로봇)이 길찾기 경로로 출구 문까지 뛰고 자물쇠 둘에 꽂아 문을 열어 뒷골목으로 나간다.
 * 다른 사람은 시작 자리에서 출구 문 앞으로 가 있다가 문이 열리면 같이 나간다. 진짜 EscapePhase·EscapeChase 그대로.
 * 달리는 로봇도 사람처럼 숨이 찬다 (STAMINA_*: 다 쓰면 걷다가 다시 달림).
 *   - 달리면 열쇠 자리 60% 이상에서 빠져나가야 한다 (어렵지만 할 만하게)
 *   - 걸으면(3.0 m/s) 절반 이상에서 잡혀야 한다 (박사가 무서워야 함)
 * 로봇은 인형을 피하지 않는 단순한 길찾기라 사람보다 불리하다.
 * 결과 표는 콘솔에 찍는다 (값을 바꿀 때 참고). (담당: 이성수)
 */
class EscapeBalanceTest {

    private static final int HOLDER = 1, PARTNER = 2;
    private final EscapeMap map = EscapeMap.get();

    /** 로봇 한 명: 칸 경로를 따라 speed 로 걷는다 */
    private final class Bot {
        double x, y, z, yaw;
        final List<double[]> waypoints = new ArrayList<>();

        Bot(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        void goTo(EscapeChase chase, int toLevel, double tx, double tz) {
            waypoints.clear();
            for (int[] c : chase.findPath(EscapeMap.levelOf(y), x, z, toLevel, tx, tz, true)) {
                waypoints.add(new double[]{c[1] + 0.5, c[2] + 0.5});
            }
            waypoints.add(new double[]{tx, tz});
        }

        boolean arrived() {
            return waypoints.isEmpty();
        }

        double stamina = 1;
        boolean winded;

        /** 달리기(RUN_SPEED)를 바라면 숨이 허락하는 동안만 달린다 (클라이언트 EscapeGame 과 같은 규칙) */
        void stepWithStamina(double wantSpeed, double dt) {
            boolean sprint = wantSpeed > EscapeRules.WALK_SPEED + 0.1 && !winded && !waypoints.isEmpty();
            if (sprint) {
                stamina -= dt / EscapeRules.STAMINA_SECONDS;
                if (stamina <= 0) {
                    stamina = 0;
                    winded = true;
                }
            } else {
                stamina = Math.min(1, stamina + dt * EscapeRules.STAMINA_REGEN_WALK);
                if (winded && stamina >= EscapeRules.STAMINA_RECOVER) winded = false;
            }
            double speed = sprint ? wantSpeed : Math.min(wantSpeed, winded ? EscapeRules.WALK_SPEED * 0.82 : EscapeRules.WALK_SPEED);
            step(speed, dt);
        }

        void step(double speed, double dt) {
            double budget = speed * dt;
            while (budget > 1e-9 && !waypoints.isEmpty()) {
                double[] w = waypoints.get(0);
                double dx = w[0] - x, dz = w[1] - z, d = Math.hypot(dx, dz);
                if (d <= budget) {
                    x = w[0];
                    z = w[1];
                    budget -= d;
                    waypoints.remove(0);
                } else {
                    x += dx / d * budget;
                    z += dz / d * budget;
                    budget = 0;
                }
                if (d > 1e-9) yaw = Math.toDegrees(Math.atan2(dx, -dz));
                y = map.floorAt(EscapeMap.levelOf(y), x, z);
            }
        }

        FpsState state() {
            return new FpsState(x, y, z, yaw, 0);
        }
    }

    private enum Result { ESCAPED, CAUGHT, TIMEOUT }

    private String detail = "";

    private Result run(int keySpot, double holderSpeed) {
        // 열쇠 하나가 keySpot 에 놓이는 씨앗을 찾는다
        EscapePhase phase = null;
        AtomicBoolean escaped = new AtomicBoolean();
        List<String> out = new ArrayList<>();
        int lastIdx = -1;
        for (long seed = 0; seed < 2000 && phase == null; seed++) {
            out.clear();
            EscapePhase p = new EscapePhase(out::add, (a, b) -> { }, () -> escaped.set(true), seed);
            p.start(List.of(HOLDER, PARTNER));
            for (int i = 0; i < EscapeRules.KEY_COUNT; i++) {
                if (p.keySpot(i) == keySpot) {
                    phase = p;
                    lastIdx = i;
                }
            }
        }
        if (phase == null) throw new IllegalStateException("씨앗 없음 " + keySpot);
        EscapeChase chase = phase.chase();
        EscapeMap.KeySpot k = map.keySpot(keySpot);
        Bot holder = new Bot(k.x(), k.y() < EscapeMap.LEVEL_SPLIT_Y ? EscapeMap.B1_FLOOR : 0, k.z());
        // 열쇠 옆 걸을 수 있는 칸 가운데에 선다
        int[] free = nearestWalkable(EscapeMap.levelOf(holder.y), k.x(), k.z());
        holder.x = free[0] + 0.5;
        holder.z = free[1] + 0.5;
        Bot partner = new Bot(EscapeMap.START_X + 0.7, 0, EscapeMap.START_Z);
        double doorWaitX = EscapeMap.doorX() - 2.5, doorZ = EscapeMap.doorZ();

        long t = 0;
        phase.tick(t);
        // 둘러볼 시간이 끝난 순간 열쇠를 집는다고 치자 (그동안 둘 다 제자리)
        for (; t < EscapeRules.CHASE_GRACE_MS; t += 100) {
            send(phase, holder, partner);
            phase.tick(t);
        }
        // 다른 열쇠는 이미 들고 있었다고 친다 (그 자리로 잠깐 옮겨 줍기)
        double hy = holder.y;
        for (int i = 0; i < EscapeRules.KEY_COUNT; i++) {
            if (i == lastIdx) continue;
            EscapeMap.KeySpot other = map.keySpot(phase.keySpot(i));
            phase.handle(HOLDER, Message.parse(Protocol.fstate(new FpsState(other.x(), other.y(), other.z(), 0, 0))));
            phase.handle(HOLDER, Message.parse(Protocol.keyPick(i)));
        }
        holder.y = hy;
        // 실제로는 열쇠까지 와서 집으므로 열쇠 바로 옆 위치로
        holder.x = k.x();
        holder.z = k.z();
        send(phase, holder, partner);
        phase.handle(HOLDER, Message.parse(Protocol.keyPick(lastIdx)));
        phase.tick(t);
        holder.x = free[0] + 0.5;
        holder.z = free[1] + 0.5;
        holder.goTo(chase, EscapeMap.F1, doorWaitX + 1.6, doorZ);
        partner.goTo(chase, EscapeMap.F1, doorWaitX, doorZ - 0.6);
        boolean doorRequested = false, outside = false;
        double dt = 1.0 / 30;
        long end = t + 120_000;
        double tick = 0;
        while (t < end) {
            holder.stepWithStamina(holderSpeed, dt);
            partner.stepWithStamina(EscapeRules.RUN_SPEED, dt);
            send(phase, holder, partner);
            if (!doorRequested && holder.arrived()) {
                phase.handle(HOLDER, Message.parse(Protocol.doorOpen()));
                doorRequested = true;
            }
            if (phase.isExitOpen() && !outside) {
                outside = true;
                double ex = EscapeMap.EXIT_ZONE.centerX(), ez = EscapeMap.EXIT_ZONE.centerZ();
                holder.goTo(chase, EscapeMap.F1, ex, ez + 0.6);
                partner.goTo(chase, EscapeMap.F1, ex, ez - 0.6);
            }
            tick += dt * 1000;
            t += (long) (dt * 1000);
            if (tick >= 100) {
                tick -= 100;
                phase.tick(t);
            }
            String caught = out.stream().filter(l -> l.startsWith(Protocol.ESCAPE_CAUGHT)).findFirst().orElse(null);
            if (caught != null) {
                detail = String.format("%s 가 %s 에게 %.1f초 (열쇠%s)", caught.endsWith("|1") ? "든사람" : "동료", phase.lastCaughtBy(),
                        (t - EscapeRules.CHASE_GRACE_MS) / 1000.0, doorRequested ? " 문앞" : "");
                return Result.CAUGHT;
            }
            if (escaped.get()) {
                detail = String.format("%.1f초", (t - EscapeRules.CHASE_GRACE_MS) / 1000.0);
                return Result.ESCAPED;
            }
        }
        return Result.TIMEOUT;
    }

    private static void send(EscapePhase phase, Bot holder, Bot partner) {
        phase.handle(HOLDER, Message.parse(Protocol.fstate(holder.state())));
        phase.handle(PARTNER, Message.parse(Protocol.fstate(partner.state())));
    }

    private int[] nearestWalkable(int level, double x, double z) {
        int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
        for (int r = 0; r <= 2; r++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (map.walkable(level, cx + dx, cz + dz, false) && !blockedByProp(level, cx + dx, cz + dz)) {
                        return new int[]{cx + dx, cz + dz};
                    }
                }
            }
        }
        return new int[]{cx, cz};
    }

    private boolean blockedByProp(int level, int cx, int cz) {
        double floor = EscapeMap.floorOf(level);
        for (EscapeMap.Box b : map.solids()) {
            if (b.y1() <= floor + 0.3 || b.y0() >= floor + 1.6) continue;
            if (cx + 0.5 > b.x0() - 0.3 && cx + 0.5 < b.x1() + 0.3 && cz + 0.5 > b.z0() - 0.3 && cz + 0.5 < b.z1() + 0.3) return true;
        }
        return false;
    }

    @Test
    void runningKeyHolderUsuallyEscapesWalkingOneOftenGetsCaught() {
        int spots = map.keySpots().size();
        int runEscaped = 0, walkCaught = 0;
        StringBuilder table = new StringBuilder("[균형] 열쇠 자리별 결과 (달리기 / 걷기)\n");
        for (int i = 0; i < spots; i++) {
            Result run = run(i, EscapeRules.RUN_SPEED);
            String rd = detail;
            Result walk = run(i, EscapeRules.WALK_SPEED);
            String wd = detail;
            if (run == Result.ESCAPED) runEscaped++;
            if (walk == Result.CAUGHT) walkCaught++;
            table.append(String.format("  %d %-12s 달리기 %-8s %-28s 걷기 %-8s %s%n", i, map.keySpot(i).label(), run, rd, walk, wd));
        }
        System.out.print(table);
        // 로봇은 인형을 피하지 않고 길찾기 경로대로만 달린다(문 앞 동료도 그냥 서 있다). 사람은 돌아가므로 이보다 잘 빠져나간다
        assertTrue(runEscaped >= Math.ceil(spots * 0.6), "달리면 대부분 빠져나가야 함: " + runEscaped + "/" + spots + "\n" + table);
        assertTrue(walkCaught >= spots / 2, "걸으면 자주 잡혀야 함: " + walkCaught + "/" + spots + "\n" + table);
    }
}
