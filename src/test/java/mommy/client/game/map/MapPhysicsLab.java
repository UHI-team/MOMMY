package mommy.client.game.map;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.common.GameConfig;
import mommy.common.Role;

/**
 * 맵을 실제 조작 물리(조작팀 ScratchClimber + TerrainCollider, 망치 77 px)에 넣어 보는 실험 도구 (테스트 전용).
 * 낙하 검사(MapFallTest)와 등반 봇 확인(MapRouteClimbTest)이 쓴다.
 *
 * <p>게임 패키지(mommy.client.game)의 클래스는 패키지 안에서만 보이므로 리플렉션으로 부른다.
 * 코드는 한 줄도 바꾸지 않고 그대로 쓴다. 검증팀 등반 봇(ClimbBot, 테스트 클래스)도 같은 방법으로 빌려 쓴다.
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 담당: 맵팀
 */
final class MapPhysicsLab {

    /** 원본 px / m */
    static final double PX = GameConfig.SCRATCH_PX_PER_M;
    private static final String PKG = "mommy.client.game.";

    private MapPhysicsLab() {
    }

    // =====================================================================
    // 충돌 검사기
    // =====================================================================

    /** TerrainCollider(지형, 장치). onDevices 에 든 장치만 켜 둔다(나머지는 꺼짐 모양) */
    static Object collider(MapData map, Collection<String> onDevices) {
        try {
            Class<?> c = Class.forName(PKG + "TerrainCollider");
            Constructor<?> k = c.getDeclaredConstructor(List.class, List.class);
            k.setAccessible(true);
            Object col = k.newInstance(map.terrain(), map.devices());
            Method set = m(c, "setDeviceOn", String.class, boolean.class);
            for (String id : onDevices) set.invoke(col, id, true);
            return col;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("TerrainCollider 를 만들 수 없다", e);
        }
    }

    /** 몸 하나 (ScratchClimber 를 감싼 것). 시작 좌표는 m */
    static Climber climber(Object collider, double xM, double yM, double mapWidthM) {
        return new Climber(collider, xM, yM, mapWidthM);
    }

    /** ScratchClimber 껍데기. 위치 읽기는 m, 속도는 원본 px/프레임 */
    static final class Climber {
        final Object raw;
        final Object collider;
        private final Method frame, px, py, hx, hy, sx, sy, setSpeed, standAt, onGround, findStandY;

        private Climber(Object collider, double xM, double yM, double mapWidthM) {
            try {
                this.collider = collider;
                Class<?> cc = Class.forName(PKG + "ScratchClimber");
                Class<?> tc = Class.forName(PKG + "Tuning");
                Class<?> colc = Class.forName(PKG + "TerrainCollider");
                Constructor<?> k = cc.getDeclaredConstructor(colc, tc, double.class, double.class, double.class);
                k.setAccessible(true);
                raw = k.newInstance(collider, tc.getConstructor().newInstance(), xM * PX, yM * PX, mapWidthM * PX);
                frame = m(cc, "frame", double.class, double.class);
                px = m(cc, "playerX");
                py = m(cc, "playerY");
                hx = m(cc, "hammerX");
                hy = m(cc, "hammerY");
                sx = m(cc, "speedX");
                sy = m(cc, "speedY");
                setSpeed = m(cc, "setSpeed", double.class, double.class);
                standAt = m(cc, "standAt", double.class, double.class);
                onGround = m(cc, "bodyOnGround");
                findStandY = m(cc, "findStandY", double.class, double.class, int.class, int.class);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("ScratchClimber 를 만들 수 없다", e);
            }
        }

        private Climber(Object raw) {
            try {
                this.raw = raw;
                Class<?> cc = Class.forName(PKG + "ScratchClimber");
                this.collider = m(cc, "collider").invoke(raw);
                frame = m(cc, "frame", double.class, double.class);
                px = m(cc, "playerX");
                py = m(cc, "playerY");
                hx = m(cc, "hammerX");
                hy = m(cc, "hammerY");
                sx = m(cc, "speedX");
                sy = m(cc, "speedY");
                setSpeed = m(cc, "setSpeed", double.class, double.class);
                standAt = m(cc, "standAt", double.class, double.class);
                onGround = m(cc, "bodyOnGround");
                findStandY = m(cc, "findStandY", double.class, double.class, int.class, int.class);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("ScratchClimber 를 감쌀 수 없다", e);
            }
        }

        /** x 에서 y(px) 근처에 설 수 있는 몸 기준점 높이 (px). 위로 maxUp, 아래로 maxDown px 까지. 못 찾으면 NaN */
        double findStandYPx(double xPx, double yPx, int maxUp, int maxDown) {
            return (double) call(raw, findStandY, xPx, yPx, maxUp, maxDown);
        }

        /** 원본 프레임 하나 (마우스 = 망치 쥔 점 기준 무대 좌표 px) */
        void frame(double mx, double my) {
            call(raw, frame, mx, my);
        }

        double x() {
            return (double) call(raw, px) / PX;
        }

        double y() {
            return (double) call(raw, py) / PX;
        }

        double hammerX() {
            return (double) call(raw, hx) / PX;
        }

        double hammerY() {
            return (double) call(raw, hy) / PX;
        }

        double speedX() {
            return (double) call(raw, sx);
        }

        double speedY() {
            return (double) call(raw, sy);
        }

        /** 몸 속도 (px/프레임) */
        void setSpeed(double sxPx, double syPx) {
            call(raw, setSpeed, sxPx, syPx);
        }

        /** (x, y) m 에 멈춰 세운다 (망치는 몸 앞 아래) */
        void standAt(double xM, double yM) {
            call(raw, standAt, xM * PX, yM * PX);
        }

        /** 몸 바로 밑이 땅인가 */
        boolean onGround() {
            return (boolean) call(raw, onGround);
        }
    }

    // =====================================================================
    // 검증팀 등반 봇
    // =====================================================================

    /** 봇 손 빠르기 (ClimbBot 의 상수 이름) */
    static final List<String> STYLES = List.of("SLOW", "NORMAL", "FAST");

    /** 등반 봇 하나 (ScratchClimber 를 직접, 또는 게임 본체 PotClimbGame 을 돌린다) */
    static final class Bot {
        private final Object raw;
        private final Method runStep, runStepFrom, settle, frames;

        Bot(Climber c, String style, long seed) {
            this(rigOf(c), style, seed);
        }

        Bot(Game g, String style, long seed) {
            this(g.rig(), style, seed);
        }

        private Bot(Object rig, String style, long seed) {
            try {
                Class<?> bc = Class.forName(PKG + "ClimbBot");
                Class<?> rigc = Class.forName(PKG + "ClimbBot$Rig");
                Class<?> stc = Class.forName(PKG + "ClimbBot$Style");
                Field sf = bc.getDeclaredField(style);
                sf.setAccessible(true);
                Constructor<?> k = bc.getDeclaredConstructor(rigc, stc, long.class, boolean.class);
                k.setAccessible(true);
                raw = k.newInstance(rig, sf.get(null), seed, false);
                runStep = m(bc, "runStep", RouteStep.class, RouteStep.class, int.class);
                runStepFrom = m(bc, "runStepFrom", double.class, double.class, RouteStep.class, int.class);
                settle = m(bc, "settle", int.class);
                frames = m(bc, "frames");
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("ClimbBot 을 만들 수 없다", e);
            }
        }

        private static Object rigOf(Climber c) {
            try {
                Class<?> bc = Class.forName(PKG + "ClimbBot");
                Class<?> cc = Class.forName(PKG + "ScratchClimber");
                return m(bc, "rig", cc).invoke(null, c.raw);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        /** 걸음 하나. 결과: "OK" / "FELL" / "TIMEOUT" */
        String runStep(RouteStep prev, RouteStep step, int maxFrames) {
            return call(raw, runStep, prev, step, maxFrames).toString();
        }

        /** 지금 자리(px)에서 걸음 하나 */
        String runStepFrom(double xPx, double yPx, RouteStep step, int maxFrames) {
            return call(raw, runStepFrom, xPx, yPx, step, maxFrames).toString();
        }

        /** 지금 몸 자리(px)에서 이어서 갈 걸음 번호 (검증팀 ClimbBot.locate) */
        static int locate(List<RouteStep> route, double xPx, double yPx) {
            try {
                Class<?> bc = Class.forName(PKG + "ClimbBot");
                return (int) m(bc, "locate", List.class, double.class, double.class).invoke(null, route, xPx, yPx);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        void settle(int maxFrames) {
            call(raw, settle, maxFrames);
        }

        long frames() {
            return (long) call(raw, frames);
        }
    }

    // =====================================================================
    // 게임 본체 (PotClimbGame, 60 Hz 루프를 한 틱씩)
    // =====================================================================

    /** 게임 본체 껍데기. 장치 상태는 서버 DEVICE 메시지처럼 setDeviceState 로 넣는다 */
    static final class Game {
        final Object raw;
        final List<Integer> checkpoints = new ArrayList<>();
        final List<Integer> fellOut = new ArrayList<>();
        private final Method stepFrames, setStageMouse, climber, isAtSummit, reached, setDevice, respawnAt, frameNo;
        final Climber climberView;

        Game(Supplier<MapData> source) {
            try {
                Class<?> gc = Class.forName(PKG + "PotClimbGame");
                Class<?> tc = Class.forName(PKG + "Tuning");
                Constructor<?> k = gc.getDeclaredConstructor(tc, Supplier.class);
                k.setAccessible(true);
                raw = k.newInstance(tc.getConstructor().newInstance(), source);
                m(gc, "setListener", ClimbListener.class).invoke(raw, new ClimbListener() {
                    @Override
                    public void onCheckpointReached(int index) {
                        checkpoints.add(index);
                    }

                    @Override
                    public void onFellOut(int savePoint) {
                        fellOut.add(savePoint);
                    }
                });
                m(gc, "setup", Role.class).invoke(raw, Role.MOM);
                stepFrames = m(gc, "stepFrames", int.class);
                setStageMouse = m(gc, "setStageMouse", double.class, double.class);
                climber = m(gc, "climber");
                isAtSummit = m(gc, "isAtSummit");
                reached = m(gc, "getReachedCheckpoint");
                setDevice = m(gc, "setDeviceState", String.class, boolean.class);
                respawnAt = m(gc, "respawnAt", int.class);
                climberView = new Climber(climber.invoke(raw));
                frameNo = m(Class.forName(PKG + "ScratchClimber"), "frameNo");
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("PotClimbGame 을 만들 수 없다", e);
            }
        }

        /** 원본 프레임 하나 = 루프 틱 2 개 (검증팀 FullRouteClimbTest.gameRig 와 같다) */
        void frame(double mx, double my) {
            call(raw, setStageMouse, mx, my);
            call(raw, stepFrames, 1);
        }

        boolean atSummit() {
            return (boolean) call(raw, isAtSummit);
        }

        int reached() {
            return (int) call(raw, reached);
        }

        void setDevice(String id, boolean on) {
            call(raw, setDevice, id, on);
        }

        /** 서버 RESPAWN 처럼 그 세이브 포인트 위로 (0 = 시작 바닥) */
        void respawnAt(int savePoint) {
            call(raw, respawnAt, savePoint);
        }

        /** 원본 프레임 번호 (게임 시간) */
        int frameNo() {
            return (int) call(climberView.raw, frameNo);
        }

        /** ClimbBot.Rig 를 Proxy 로 만든다 (패키지 안 인터페이스) */
        Object rig() {
            try {
                Class<?> rigc = Class.forName(PKG + "ClimbBot$Rig");
                return Proxy.newProxyInstance(rigc.getClassLoader(), new Class<?>[] {rigc}, (proxy, method, args) ->
                        switch (method.getName()) {
                            case "climber" -> climberView.raw;
                            case "frame" -> {
                                frame((double) args[0], (double) args[1]);
                                yield null;
                            }
                            case "finished" -> atSummit();
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            case "toString" -> "MapPhysicsLab.Game.rig";
                            default -> throw new UnsupportedOperationException(method.getName());
                        });
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    // =====================================================================
    // 도구
    // =====================================================================

    private static Method m(Class<?> c, String name, Class<?>... types) throws NoSuchMethodException {
        Method mm = c.getDeclaredMethod(name, types);
        mm.setAccessible(true);
        return mm;
    }

    private static Object call(Object target, Method mm, Object... args) {
        try {
            return mm.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            Throwable t = e.getCause() != null ? e.getCause() : e;
            if (t instanceof RuntimeException re) throw re;
            throw new IllegalStateException(t);
        }
    }
}
