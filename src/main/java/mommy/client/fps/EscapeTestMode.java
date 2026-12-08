package mommy.client.fps;

import java.awt.Dimension;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import javafx.application.Platform;

import mommy.client.api.UserActions;
import mommy.client.ui.SoundManager;
import mommy.client.ui.UiStyle;
import mommy.common.Message;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;
import mommy.common.escape.FpsState;
import mommy.server.EscapePhase;

/**
 * 3D 탈출 혼자 시험하기 (서버·로비·컷신 없이 바로 3D 맵으로).
 *
 *   실행: mommy-client --escape-test [--role DAD]     (scripts/escape-test.sh)
 *   진짜 서버 판정(EscapePhase)을 이 프로그램 안에서 돌린다. 나 = 1번, 유령 상대(F6) = 2번.
 *   그래서 열쇠 거리·문 열기·탈출 조건·인형 추격·잡힘이 실제 게임과 똑같이 동작한다.
 *
 *   조작은 실제 게임과 같다: WASD·Shift·Space 점프·좌클릭 휘두르기·Tab 큰 지도·E·Enter (EscapePanel)
 *   F5 열쇠 자리 바꿔 다시 시작 · F6 유령 상대(나를 따라다님) 켜기/끄기 · F7 불 켜기/끄기 · F8 추격 켜기/끄기
 *   F9 열쇠 앞으로 순간이동 · F10 시작 자리로 · F11 출구 문 앞으로 · F12 화면 PNG 저장(build/escape-shots)
 *
 *   --escape-shots 폴더 : 정해 둔 자리 여러 곳의 화면을 PNG 로 저장하고, 창 크기별 초당 장수를 재고 끝낸다 (문서·확인용)
 *   --escape-robot-check 파일 : 마우스를 Robot 으로 다섯 번 옮겨 보고 결과를 파일에 쓰고 끝낸다
 *                               (맥에서 권한 창 없이 되는지 패키지 앱으로 확인할 때: open MOMMY.app --args ...)
 *
 * 담당: 허윤(개발 도구)
 */
public final class EscapeTestMode {

    private EscapeTestMode() {
    }

    private static final int ME = 1, GHOST = 2;

    private JFrame frame;
    private EscapePanel panel;
    private EscapeGame game;
    private EscapePhase phase;
    private final FpsInterpolator ghostInterp = new FpsInterpolator();
    private Role role;
    private boolean ghostOn;
    private boolean chaseOn = true;
    private int spotOffset;
    private final FpsPhysics.Body ghost = new FpsPhysics.Body(EscapeMap.START_X + 0.7, 0, EscapeMap.START_Z);
    private double ghostYaw;
    /** 스크린샷 중에는 유령을 직접 세운다 */
    private FpsState ghostPinned;
    private long lastTick;

    public static void open(Role role, File shotsDir) {
        SwingUtilities.invokeLater(() -> new EscapeTestMode().start(role != null ? role : Role.MOM, shotsDir));
    }

    /**
     * 마우스 잡기 확인: 3D 화면을 띄우고 클릭한 것처럼 잡은 뒤, 커서가 가운데로 옮겨졌는지·모드가 무엇인지 file 에 쓰고 끝낸다.
     * (맥에서 패키지 앱을 open 으로 띄워 권한 없는 사용자 조건으로 확인)
     */
    public static void mouseCheck(File file) {
        SwingUtilities.invokeLater(() -> {
            EscapeTestMode m = new EscapeTestMode();
            m.start(Role.MOM, null);
            m.waitReady(() -> {
                m.frame.toFront();
                m.frame.requestFocus();
                m.panel.captureForTest();
                Timer1.once(1500, () -> {
                    java.awt.Component a = m.panel.lookArea();
                    java.awt.Point o = a.getLocationOnScreen();
                    java.awt.Point c = new java.awt.Point(o.x + a.getWidth() / 2, o.y + a.getHeight() / 2);
                    java.awt.Point p = java.awt.MouseInfo.getPointerInfo().getLocation();
                    boolean centered = Math.abs(p.x - c.x) <= 3 && Math.abs(p.y - c.y) <= 3;
                    String r = "mouse mode=" + m.panel.mouseLook().mode() + " captured=" + m.panel.mouseLook().isCaptured()
                            + " centered=" + centered + " center=" + c.x + "," + c.y + " cursor=" + p.x + "," + p.y;
                    try {
                        java.nio.file.Files.writeString(file.toPath(), r + System.lineSeparator());
                    } catch (java.io.IOException e) {
                        System.err.println(r);
                    }
                    System.out.println("[3D] " + r);
                    m.panel.mouseLook().release();
                    System.exit(0);
                });
            });
        });
    }

    private void waitReady(Runnable then) {
        if (panel.view().isReady()) then.run();
        else Timer1.once(200, () -> waitReady(then));
    }

    /**
     * Robot 마우스 옮기기 확인: 창을 띄우고 커서를 다섯 자리로 옮긴 뒤 실제 커서 위치와 맞는지 센다.
     * 결과 한 줄(예: "robot ok=5/5 ...")을 file 에 쓰고 끝낸다. 커서는 원래 자리로 돌려놓는다.
     */
    public static void robotCheck(File file) {
        SwingUtilities.invokeLater(() -> {
            JFrame f = new JFrame("MOMMY - 마우스 확인");
            f.setSize(420, 300);
            f.setLocationRelativeTo(null);
            f.setVisible(true);
            Thread t = new Thread(() -> {
                String result;
                try {
                    Thread.sleep(900);
                    java.awt.Robot robot = new java.awt.Robot();
                    java.awt.Point before = java.awt.MouseInfo.getPointerInfo().getLocation();
                    java.awt.Point c = f.getLocationOnScreen();
                    int ok = 0;
                    StringBuilder detail = new StringBuilder();
                    for (int i = 0; i < 5; i++) {
                        int tx = c.x + 60 + i * 50, ty = c.y + 80 + i * 25;
                        robot.mouseMove(tx, ty);
                        Thread.sleep(120);
                        java.awt.Point p = java.awt.MouseInfo.getPointerInfo().getLocation();
                        if (Math.abs(p.x - tx) <= 1 && Math.abs(p.y - ty) <= 1) ok++;
                        detail.append(String.format(" (%d,%d)->(%d,%d)", tx, ty, p.x, p.y));
                    }
                    // JavaFX 의 Robot (glass) 도 해 본다
                    new javafx.embed.swing.JFXPanel();
                    int[] fxOk = {0};
                    java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
                    javafx.application.Platform.runLater(() -> {
                        try {
                            javafx.scene.robot.Robot fx = new javafx.scene.robot.Robot();
                            for (int i = 0; i < 3; i++) {
                                int tx = c.x + 80 + i * 60, ty = c.y + 90 + i * 30;
                                fx.mouseMove(tx, ty);
                                Thread.sleep(120);
                                java.awt.Point p = java.awt.MouseInfo.getPointerInfo().getLocation();
                                if (Math.abs(p.x - tx) <= 1 && Math.abs(p.y - ty) <= 1) fxOk[0]++;
                            }
                        } catch (Throwable e) {
                            fxOk[0] = -1;
                        }
                        done.countDown();
                    });
                    done.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    robot.mouseMove(before.x, before.y);
                    result = "robot ok=" + ok + "/5 fxRobot ok=" + fxOk[0] + "/3 java=" + System.getProperty("java.version")
                            + " os=" + System.getProperty("os.name") + " " + System.getProperty("os.version") + detail;
                } catch (Throwable e) {
                    result = "robot error " + e;
                }
                try {
                    java.nio.file.Files.writeString(file.toPath(), result + System.lineSeparator());
                } catch (java.io.IOException e) {
                    System.err.println(result);
                }
                System.out.println("[3D] " + result);
                System.exit(0);
            }, "robot-check");
            t.setDaemon(true);
            t.start();
        });
    }

    private void start(Role r, File shotsDir) {
        this.role = r;
        UiStyle.installDefaults();
        SoundManager sound = shotsDir != null ? SoundManager.silent() : new SoundManager();
        UserActions actions = (UserActions) Proxy.newProxyInstance(UserActions.class.getClassLoader(),
                new Class<?>[]{UserActions.class}, (proxy, m, args) -> {
                    if (m.getName().equals("sendChat") && args != null && args.length == 1) {
                        String text = String.valueOf(args[0]);
                        panel.addChat("나", text, true);
                        if (ghostOn) Timer1.once(900, () -> panel.addChat("유령", text.endsWith("?") ? "응…" : "알았어", false));
                    }
                    if (m.getDeclaringClass() == Object.class) {
                        return switch (m.getName()) {
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> "EscapeTestActions";
                        };
                    }
                    return null;
                });
        panel = new EscapePanel(actions, sound);
        game = new EscapeGame();
        game.setListener(new EscapeGame.Listener() {
            @Override
            public void keyPickRequested() {
                SwingUtilities.invokeLater(() -> phase.handle(ME, Message.parse(Protocol.keyPick())));
            }

            @Override
            public void keyPickRequested(int keyIndex) {
                SwingUtilities.invokeLater(() -> phase.handle(ME, Message.parse(Protocol.keyPick(keyIndex))));
            }

            @Override
            public void doorOpenRequested() {
                SwingUtilities.invokeLater(() -> phase.handle(ME, Message.parse(Protocol.doorOpen())));
            }

            @Override
            public void swingRequested(String kind, double x, double y, double z) {
                SwingUtilities.invokeLater(() -> phase.handle(ME, Message.parse(Protocol.fswing(kind, x, y, z))));
            }
        });
        panel.setTestKeys(this::testKey);

        frame = new JFrame("MOMMY - 3D 탈출 혼자 시험 (F5~F12 개발 키)");
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.setContentPane(panel);
        frame.setPreferredSize(new Dimension(1280, 760));
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                panel.stop();
                System.exit(0);
            }

            @Override
            public void windowDeactivated(WindowEvent e) {
                panel.windowDeactivated();
            }
        });
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (!frame.isActive()) return false;
            if (e.getID() != KeyEvent.KEY_PRESSED && e.getID() != KeyEvent.KEY_RELEASED) return false;
            return panel.handleKey(e);
        });
        frame.setVisible(true);

        newPhase();
        panel.start(game, true);
        // 서버 흉내: 내 FSTATE 초당 30번, tick 초당 10번
        new Timer(1000 / EscapeRules.FSTATE_HZ, e -> pump()).start();
        panel.addNotice("혼자 시험: Space 점프 · 좌클릭 휘두르기 · Tab 큰 지도 · F6 유령 상대 · F7 불 · F8 추격 · F9 열쇠 앞으로 · F11 문 앞으로");
        if (shotsDir != null) new ShotTour(shotsDir).begin();
    }

    /** 새 탈출 판 (열쇠 자리 = seed) */
    private void newPhase() {
        phase = new EscapePhase(line -> SwingUtilities.invokeLater(() -> apply(line)),
                (from, line) -> {
                    if (from != ME) SwingUtilities.invokeLater(() -> apply(line));
                },
                () -> SwingUtilities.invokeLater(() -> panel.addNotice("탈출 성공! (실제 게임에서는 여기서 ENDING 컷신)")),
                System.nanoTime() + spotOffset);
        phase.setChaseEnabled(chaseOn);
        ghostInterp.clear();
        List<Integer> ids = new ArrayList<>();
        ids.add(ME);
        if (ghostOn) ids.add(GHOST);
        phase.start(ids);
    }

    /** 서버가 보낸 줄을 컨트롤러처럼 해석해서 게임에 넣는다 (EDT) */
    private void apply(String line) {
        Message m = Message.parse(line);
        switch (m.command()) {
            case Protocol.ESCAPE_START -> game.start(ME, role, "나", role.other(), "유령",
                    () -> ghostOn ? ghostInterp.sample(System.nanoTime()) : null, m.intArg(0), m.doubleArg(1), m.doubleArg(2),
                    m.argCount() > 3 ? m.intArg(3) : -1);
            case Protocol.KEY_STATE -> game.setKeyState(m.intArg(0), m.argCount() > 1 ? m.intArg(1) : 0);
            case Protocol.KEY_MOVE -> game.setKeySpot(m.intArg(0), m.intArg(1));
            case Protocol.EXIT_STATE -> game.setExitOpen(m.boolArg(0));
            case Protocol.FDOLL -> game.updateChaser(m.intArg(0), m.arg(1), m.doubleArg(2), m.doubleArg(3), m.doubleArg(4));
            case Protocol.ESCAPE_CAUGHT -> game.caught(m.intArg(0));
            case Protocol.FSTATE -> ghostInterp.add(System.nanoTime(), Protocol.parseRelayedFstate(m));
            case Protocol.FSWING -> game.remoteSwing(m.intArg(0), m.arg(1), m.doubleArg(2), m.doubleArg(3), m.doubleArg(4));
            default -> { }
        }
    }

    /** 30Hz: 내 위치·유령 위치를 서버에, 10Hz 로 tick */
    private void pump() {
        FpsState me = game.localState();
        if (me != null) phase.handle(ME, Message.parse(Protocol.fstate(me)));
        if (ghostOn) {
            FpsState g = ghostPinned != null ? ghostPinned : stepGhost(me);
            phase.handle(GHOST, Message.parse(Protocol.fstate(g)));
        }
        long now = System.currentTimeMillis();
        if (now - lastTick >= 100) {
            lastTick = now;
            phase.tick(now);
        }
    }

    /** 유령: 내 뒤 2.5 m 쯤을 따라 걷는다 */
    private FpsState stepGhost(FpsState me) {
        if (me == null) return new FpsState(ghost.x, ghost.y, ghost.z, ghostYaw, 0);
        double yawR = Math.toRadians(me.yaw());
        double tx = me.x() - Math.sin(yawR) * 2.5, tz = me.z() + Math.cos(yawR) * 2.5;
        if (Math.abs(ghost.y - me.y()) > 2.5 || Math.hypot(ghost.x - me.x(), ghost.z - me.z()) > 12) { // 너무 떨어지면 옆으로
            ghost.x = me.x();
            ghost.z = me.z();
            ghost.y = me.y();
        }
        double dx = tx - ghost.x, dz = tz - ghost.z, d = Math.hypot(dx, dz);
        double step = Math.min(d, 3.2 / EscapeRules.FSTATE_HZ);
        if (d > 0.3) {
            FpsPhysics.move(EscapeMap.get(), ghost, dx / d * step, dz / d * step, game.isExitOpen());
            ghostYaw = Math.toDegrees(Math.atan2(dx, -dz));
        }
        return new FpsState(ghost.x, ghost.y, ghost.z, ghostYaw, 0);
    }

    private void testKey(int code) {
        switch (code) {
            case KeyEvent.VK_F5 -> {
                spotOffset++;
                newPhase();
                panel.addNotice("새 판: 열쇠 " + EscapeMap.get().keySpot(phase.keySpot(0)).label() + " · " + EscapeMap.get().keySpot(phase.keySpot(1)).label());
            }
            case KeyEvent.VK_F6 -> {
                ghostOn = !ghostOn;
                FpsState me = game.me();
                ghost.x = me.x();
                ghost.y = me.y();
                ghost.z = me.z();
                newPhase();
                panel.addNotice(ghostOn ? "유령 상대를 켰다 (둘 다 나가야 탈출)" : "유령 상대를 껐다");
            }
            case KeyEvent.VK_F7 -> panel.view().toggleBright();
            case KeyEvent.VK_F8 -> {
                chaseOn = !chaseOn;
                phase.setChaseEnabled(chaseOn);
                panel.addNotice(chaseOn ? "추격 켬" : "추격 끔 (인형이 멈춤)");
            }
            case KeyEvent.VK_F9 -> { // 아직 제자리에 있는 열쇠 앞으로 (둘 다 나왔으면 0번 자리)
                int idx = game.keyHolder(0) == 0 || game.keyCount() < 2 ? 0 : 1;
                EscapeMap.KeySpot k = EscapeMap.get().keySpot(game.keySpot(idx));
                if (k != null) teleport(k.x() + 1.0, k.y() < -1 ? EscapeMap.B1_FLOOR : 0, k.z(), 270, -30);
            }
            case KeyEvent.VK_F10 -> teleport(EscapeMap.START_X, 0, EscapeMap.START_Z, 0, 0);
            case KeyEvent.VK_F11 -> teleport(EscapeMap.doorX() - 1.5, 0, EscapeMap.doorZ(), 90, 0);
            case KeyEvent.VK_F12 -> panel.snapshot(new File("build/escape-shots/shot-" + System.currentTimeMillis() + ".png"), null);
            default -> { }
        }
    }

    private void teleport(double x, double y, double z, double yaw, double pitch) {
        double fy = y;
        if (!(y < -1)) fy = EscapeMap.get().floorAt(EscapeMap.F1, x, z);
        else fy = EscapeMap.get().floorAt(EscapeMap.B1, x, z);
        double fyy = fy;
        Platform.runLater(() -> game.teleport(x, fyy, z, yaw, pitch));
    }

    /** 간단한 한 번짜리 Swing 타이머 */
    private static final class Timer1 {
        static void once(int ms, Runnable r) {
            Timer t = new Timer(ms, e -> r.run());
            t.setRepeats(false);
            t.start();
        }
    }

    // ==================================================================
    // 스크린샷 순회 (--escape-shots)
    // ==================================================================

    /** 정해 둔 자리에 차례로 서서 화면을 저장하고 끝낸다 */
    private final class ShotTour {
        private final File dir;
        private final List<Runnable> steps = new ArrayList<>();
        private int index;

        ShotTour(File dir) {
            this.dir = dir;
        }

        void begin() {
            chaseOn = false;
            phase.setChaseEnabled(false);
            ghostOn = true;
            newPhase();
            add("00a_lineup", () -> {
                panel.view().toggleBright();
                at(32.0, 0, 33.0, 0, -4);
                String[] kinds = {"RABBIT", "PORCELAIN", "SLICE", "ROLYPOLY", "DOCTOR"};
                for (int i = 0; i < kinds.length; i++) game.updateChaser(10 + i, kinds[i], 28.6 + i * 1.7, 28.8, 180);
                ghostPinned = new FpsState(36.0, 0, 30.0, 200, 0);
            }, null);
            add("00b_running", () -> {
                for (int i = 0; i < 5; i++) game.updateChaser(10 + i, EscapeRules.FDOLL_GONE, 0, 0, 0);
                at(32.0, 0, 37.0, 0, -2);
                moving(2, "RABBIT", 29.5, 25.0, 30.6, 33.8);
                moving(1, Protocol.FDOLL_DOCTOR, 34.0, 24.0, 33.0, 33.0);
                moving(4, "SLICE", 31.5, 26.0, 31.8, 31.0);
                ghostPinned = null;
                ghostOn = false;
            }, null);
            add("00c_doctor_close", () -> {
                game.updateChaser(2, EscapeRules.FDOLL_GONE, 0, 0, 0);
                game.updateChaser(4, EscapeRules.FDOLL_GONE, 0, 0, 0);
                at(32.0, 0, 37.0, 0, 8);
                game.updateChaser(1, Protocol.FDOLL_DOCTOR, 32.1, 35.0, 180);
            }, () -> panel.view().toggleBright());
            add("01_lobby_start", () -> {
                game.updateChaser(1, EscapeRules.FDOLL_GONE, 0, 0, 0);
                ghostOn = true;
                at(EscapeMap.START_X - 0.7, 0, EscapeMap.START_Z, 0, 0);
            }, null);
            add("02_hall_bright", () -> at(31.0, 0, 37.0, 330, 0), () -> panel.view().toggleBright());
            add("03_opponent_bubble", () -> {
                panel.view().toggleBright();
                at(31.5, 0, 36.5, 180, -4);
                ghostPinned = new FpsState(31.6, 0, 39.4, 0, 0);
            }, () -> panel.addChat("유령", "여기! 열쇠 찾았어?", false));
            add("04_stage", () -> {
                ghostPinned = new FpsState(30.0, 0, 23.0, 20, 0);
                at(28.8, 0, 26.5, 0, 6);
            }, null);
            add("05_corridor_north", () -> {
                ghostPinned = null;
                ghostOn = false;
                at(8.0, 0, 13.8, 90, 0);
            }, null);
            add("06_storage_maze", () -> at(34.5, 0, 11.4, 0, -6), null);
            add("07_dead_end_case", () -> at(25.9, 0, 9.5, 0, -8), null);
            add("08_doctor_room", () -> at(49.5, 0, 10.6, 0, -8), null);
            add("09_kitchen", () -> at(45.2, 0, 24.5, 90, -6), null);
            add("10_key_closeup", () -> lookAtKey(1.1), null); // 이 판의 열쇠 자리 (시작 뒤에 읽는다)
            add("11_stairs_top", () -> at(58.95, 0, 15.6, 180, -22), null);
            add("12_stairs_bottom", () -> at(58.95, EscapeMap.B1_FLOOR, 28.2, 0, 18), null);
            add("13_basement_corridor", () -> at(55.0, EscapeMap.B1_FLOOR, 27.6, 270, 0), null);
            add("14_doll_maze", () -> at(44.6, EscapeMap.B1_FLOOR, 24.6, 0, -6), null);
            add("15_workshop", () -> at(16.2, EscapeMap.B1_FLOOR, 33.5, 250, -10), null);
            add("16_boiler", () -> at(42.8, EscapeMap.B1_FLOOR, 33.0, 100, -4), null);
            add("17_dolls_chasing", () -> {
                at(40.0, 0, 13.6, 270, 0);
                game.updateChaser(2, "RABBIT", 37.0, 13.8, 90);
                game.updateChaser(5, "ROLYPOLY", 34.5, 13.2, 90);
            }, null);
            add("18_door_open", () -> {
                game.updateChaser(2, EscapeRules.FDOLL_GONE, 0, 0, 0);
                game.updateChaser(5, EscapeRules.FDOLL_GONE, 0, 0, 0);
                game.setExitOpen(true);
                at(58.6, 0, 32.8, 90, 0);
            }, null);
            add("19_outside_alley", () -> at(67.5, 0, 35.5, 300, 4), null);
            add("20_key_in_hand", () -> {
                game.setExitOpen(false);
                game.setKeyHolder(ME);
                at(58.6, 0, 32.8, 90, -5);
            }, null);
            add("21_jumpscare", () -> {
                game.setKeyHolder(0);
                at(40.0, 0, 13.6, 270, 0);
                game.updateChaser(3, "PORCELAIN", 39.2, 13.6, 90);
                game.caught(ME);
            }, null);
            add("22_jumpscare_doctor", () -> {
                at(40.0, 0, 13.6, 270, 0);
                game.updateChaser(3, EscapeRules.FDOLL_GONE, 0, 0, 0);
                game.updateChaser(1, Protocol.FDOLL_DOCTOR, 39.2, 13.6, 90);
                game.caught(ME);
            }, null);
            add("23_arm_and_minimap", () -> {
                game.updateChaser(1, EscapeRules.FDOLL_GONE, 0, 0, 0);
                ghostOn = true;
                ghostPinned = new FpsState(35.0, 0, 33.0, 300, 0);
                at(31.0, 0, 40.0, 20, -4);
            }, null);
            add("24_swing_box", () -> {
                ghostPinned = null;
                ghostOn = false;
                at(32.2, EscapeMap.B1_FLOOR, 39.55, 90, -40);
            }, () -> Timer1.once(1300 - 110, game::requestSwing)); // 휘두르는 도중에 찍힘
            add("25_big_map_f1", () -> {
                ghostOn = true;
                ghostPinned = new FpsState(20.0, 0, 30.0, 90, 0);
                at(45.2, 0, 24.5, 90, -6);
            }, () -> panel.view().setBigMap(true));
            add("26_big_map_b1", () -> at(55.0, EscapeMap.B1_FLOOR, 27.6, 270, 0), null);
            add("27_key_glint", () -> {
                panel.view().setBigMap(false);
                ghostPinned = null;
                ghostOn = false;
                lookAtKey(3.0);
            }, null);
            add("28_key_held_minimap_blink", () -> {
                game.setKeyHolder(ME);
                at(55.0, 0, 30.5, 90, 0);
            }, null);
            next();
        }

        /** 창 크기별로 3초씩 돌며 초당 장수를 잰다 (스크린샷 없이, 홀에서 천천히 돌면서) */
        private final int[][] sizes = {{1024, 720}, {1280, 760}, {1600, 960}, {1920, 1080}};

        private void measureFps(int i) {
            if (i >= sizes.length) {
                Timer1.once(200, () -> System.exit(0));
                return;
            }
            frame.setSize(sizes[i][0], sizes[i][1]);
            frame.setLocationRelativeTo(null);
            game.setKeyHolder(0);
            game.setExitOpen(false);
            ghostPinned = new FpsState(34.0, 0, 31.0, 200, 0);
            ghostOn = true;
            game.updateChaser(2, "RABBIT", 29.5, 28.0, 40);
            game.updateChaser(1, Protocol.FDOLL_DOCTOR, 35.0, 27.0, 300);
            at(32.0, 0, 36.0, 0, -5);
            Timer spin = new Timer(16, e -> { // 홀 가운데에서 천천히 돌며 (맵 대부분이 번갈아 보이게)
                game.addLook(0.6, 0);
                game.updateChaser(2, "RABBIT", 29.5, 28.0, 40);
                game.updateChaser(1, Protocol.FDOLL_DOCTOR, 35.0, 27.0, 300);
            });
            spin.start();
            Timer1.once(1500, () -> {
                double[] acc = {0, 0};
                panel.takeSwingPaints();
                long t0 = System.nanoTime();
                Timer sample = new Timer(250, e -> {
                    acc[0] += panel.view().fps();
                    acc[1]++;
                });
                sample.start();
                Timer1.once(3000, () -> {
                    sample.stop();
                    spin.stop();
                    double paints = panel.takeSwingPaints() / ((System.nanoTime() - t0) / 1e9);
                    java.awt.Dimension d = panel.getSize();
                    double scale = frame.getGraphicsConfiguration().getDefaultTransform().getScaleX();
                    System.out.printf("[3D] 초당 장수 %dx%d (화면 배율 %.1f → %dx%d px): JavaFX %.1f fps, 창에 그려진 것 %.1f 장/초%n",
                            d.width, d.height, scale, (int) (d.width * scale), (int) (d.height * scale), acc[0] / Math.max(1, acc[1]), paints);
                    measureFps(i + 1);
                });
            });
        }

        private void add(String name, Runnable setup, Runnable afterSetup) {
            steps.add(() -> {
                setup.run();
                if (afterSetup != null) afterSetup.run();
                int wait = name.startsWith("21_jumpscare") || name.startsWith("22_jumpscare") ? 900
                        : name.equals("28_key_held_minimap_blink") ? 3300
                        : name.equals("20_key_in_hand") ? 3300 : name.startsWith("22") ? 3400 : 1300;
                Timer1.once(wait - 150, () -> panel.view().setMouseState(true, MouseLook.Mode.WARP)); // 창이 비활성이 돼도 캡처엔 안내 없이
                Timer1.once(wait, () -> panel.snapshot(new File(dir, name + ".png"), () -> SwingUtilities.invokeLater(this::next)));
            });
        }

        /** 열쇠를 dist m 떨어진 걸을 수 있는 자리(벽에 안 가림)에서 내려다본다 (동·서·남·북·대각선 중 처음 되는 곳) */
        private void lookAtKey(double dist) {
            EscapeMap map = EscapeMap.get();
            EscapeMap.KeySpot key = map.keySpot(game.keySpot());
            int level = EscapeMap.levelOf(key.y());
            double floor = EscapeMap.floorOf(level);
            for (int i = 0; i < 16; i++) {
                double a = Math.PI * 2 * i / 16;
                double x = key.x() + Math.sin(a) * dist, z = key.z() - Math.cos(a) * dist;
                if (FpsPhysics.blocked(map, x, floor, z, false) || !map.lineOfSight(level, x, z, key.x(), key.z(), false)) continue;
                double yaw = Math.toDegrees(Math.atan2(key.x() - x, -(key.z() - z)));
                double pitch = -Math.toDegrees(Math.atan2(floor + EscapeRules.EYE_HEIGHT - key.y(), dist));
                at(x, floor, z, yaw, pitch);
                return;
            }
            at(key.x() + dist, floor, key.z(), 270, -20);
        }

        /** 추격자 하나를 (x0,z0) → (x1,z1) 로 1.2초 동안 걸려 오게 (달리는 몸짓 캡처용) */
        private void moving(int id, String kind, double x0, double z0, double x1, double z1) {
            long t0 = System.currentTimeMillis();
            double yaw = Math.toDegrees(Math.atan2(x1 - x0, -(z1 - z0)));
            Timer tm = new Timer(33, null);
            tm.addActionListener(e -> {
                double k = Math.min(1, (System.currentTimeMillis() - t0) / 1250.0);
                game.updateChaser(id, kind, x0 + (x1 - x0) * k, z0 + (z1 - z0) * k, yaw);
                if (k >= 1) tm.stop();
            });
            tm.start();
        }

        private void at(double x, double y, double z, double yaw, double pitch) {
            teleport(x, y, z, yaw, pitch);
        }

        private void next() {
            if (index == 0) {
                // 맵이 다 구워지고 화면이 뜰 때까지 기다린다
                if (!panel.view().isReady()) {
                    Timer1.once(300, this::next);
                    return;
                }
                panel.view().setMouseState(true, MouseLook.Mode.WARP); // 캡처에는 "클릭하세요" 안내를 안 넣는다
            }
            if (index >= steps.size()) {
                System.out.printf("[3D] 스크린샷 %d장 저장 (%s)%n", steps.size(), dir);
                measureFps(0);
                return;
            }
            steps.get(index++).run();
        }
    }
}
