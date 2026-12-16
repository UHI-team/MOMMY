package mommy.client.app;

import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.File;
import java.util.Random;

import javax.swing.SwingUtilities;

import mommy.client.game.PotClimbGame;
import mommy.client.net.ServerConnection;
import mommy.client.ui.SwingClientUi;
import mommy.common.GameConfig;
import mommy.common.Role;

/**
 * 클라이언트 실행 진입점. 네트워크·게임·화면 구현을 만들어 컨트롤러에 꽂는다.
 *
 * 옵션 (모두 생략 가능)
 *   --host 127.0.0.1   서버 주소 (안 주면 팀 AWS 서버 GameConfig.PUBLIC_HOST. 내 PC 서버로 시험할 때는 127.0.0.1)
 *   --port 30000       서버 포트
 *   --nick 허윤        닉네임 기본값
 *   --pos left|right   창을 화면 왼쪽/오른쪽 절반에 놓기 (한 PC에서 2개 띄울 때)
 *
 * 자동 테스트 옵션 (AutoPilot)
 *   --auto create|join   자동 진행 켜기 (방 만들기 / 있는 방에 들어가기)
 *   --room 이름          만들 방 이름 / 들어갈 방 이름
 *   --role MOM|DAD       고를 역할
 *   --scene-ms 2500      컷신을 몇 ms 보고 넘길지
 *   --auto-climb         체크포인트로 순간이동하며 정상까지 자동 진행
 *   --climb-step-ms 2500 순간이동 간격
 *   --snap 폴더          단계마다 창 화면을 PNG 로 저장
 *   --snap-every 2000    등반 중 2초마다 화면 저장 (인형 위협·채팅 연출 확인)
 *   --chat 여기!         등반이 시작되면 이 채팅을 한 번 보냄
 *   --no-mash            인형에게 붙잡혀도 연타하지 않음 (실패 → 체크포인트로 돌아가는 흐름 확인)
 *   --start-at ESCAPE    방장이면 준비 전에 시작 지점을 고름 (BEGIN / LAST_CLIMB / ESCAPE)
 *   --test               테스트 모드: 서버 없이 바로 진짜 맵에서 혼자 오르기, 불 환하게(F7 로 켜고 끔). TestMode 참고
 *   --escape-test        3D 탈출 혼자 시험: 서버 없이 바로 3D 건물로 (mommy.client.fps.EscapeTestMode)
 *   --escape-shots 폴더  3D 탈출 화면 여러 곳을 PNG 로 저장하고 끝냄
 *   --escape-robot-check 파일  Robot 으로 마우스를 옮길 수 있는지(맥 권한) 확인해 파일에 쓰고 끝냄
 *
 * 담당: 팀장
 */
public class ClientMain {

    public static void main(String[] args) {
        String host = GameConfig.PUBLIC_HOST;
        int port = GameConfig.DEFAULT_PORT;
        String nick = "플레이어" + (10 + new Random().nextInt(90));
        String pos = null;
        AutoPilot.Mode autoMode = null;
        String room = null;
        Role role = Role.MOM;
        int sceneMs = 2500;
        boolean autoClimb = false;
        mommy.common.StartPoint startAt = null;
        int climbStepMs = 2500;
        File snap = null;
        int snapEvery = 0;
        String chat = null;
        int raceMinutes = 0;
        int raceGo = 0;
        boolean noMash = false;
        boolean testMode = false;
        boolean escapeTest = false;
        File escapeShots = null;

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            String v = (i + 1 < args.length) ? args[i + 1] : null;
            switch (a) {
                case "--host" -> { host = v; i++; }
                case "--port" -> { port = Integer.parseInt(v); i++; }
                case "--nick" -> { nick = v; i++; }
                case "--pos" -> { pos = v; i++; }
                case "--auto" -> { autoMode = "join".equalsIgnoreCase(v) ? AutoPilot.Mode.JOIN : AutoPilot.Mode.CREATE; i++; }
                case "--room" -> { room = v; i++; }
                case "--role" -> { role = Role.parse(v) != null ? Role.parse(v) : Role.MOM; i++; }
                case "--scene-ms" -> { sceneMs = Integer.parseInt(v); i++; }
                case "--auto-climb" -> autoClimb = true;
                case "--climb-step-ms" -> { climbStepMs = Integer.parseInt(v); i++; }
                case "--snap" -> { snap = new File(v); i++; }
                case "--snap-every" -> { snapEvery = Integer.parseInt(v); i++; }
                case "--chat" -> { chat = v; i++; }
                case "--race" -> { raceMinutes = parseIntOr(v, mommy.common.GameConfig.RACE_DEFAULT_MINUTES); i++; }
                case "--race-go" -> { raceGo = parseIntOr(v, 0) * 1000; i++; }
                case "--no-mash" -> noMash = true;
                case "--bot" -> System.setProperty("mommy.bot", "true"); // 봇 창: 소리 끔, 창은 내려 둠
                case "--start-at" -> { startAt = mommy.common.StartPoint.parse(v); i++; }
                case "--test" -> testMode = true;
                case "--escape-test" -> escapeTest = true;
                case "--escape-shots" -> { escapeShots = new File(v); escapeTest = true; i++; }
                case "--escape-robot-check" -> { mommy.client.fps.EscapeTestMode.robotCheck(new File(v)); return; }
                case "--escape-mouse-check" -> { mommy.client.fps.EscapeTestMode.mouseCheck(new File(v)); return; }
                default -> System.err.println("모르는 옵션 무시: " + a);
            }
        }

        if (escapeTest) { // 서버 없이 바로 3D 탈출 맵으로
            mommy.client.fps.EscapeTestMode.open(role, escapeShots);
            return;
        }
        if (testMode) { // 서버 없이 바로 맵으로 (불 환하게)
            TestMode.open(role);
            return;
        }

        final String fHost = host, fNick = nick, fPos = pos;
        final int fPort = port;
        final AutoPilot auto = (autoMode == null) ? null
                : new AutoPilot(autoMode, host, port, nick, room != null ? room : nick + "의 방",
                        role, sceneMs, autoClimb, climbStepMs, snap).snapEvery(snapEvery).chatOnClimb(chat).autoMash(!noMash).startAt(startAt).race(raceMinutes, raceGo);

        installInputLog(nick);
        SwingUtilities.invokeLater(() -> {
            ServerConnection net = new ServerConnection();
            PotClimbGame game = new PotClimbGame();
            SwingClientUi ui = new SwingClientUi();
            ClientController controller = new ClientController(net, game, ui, auto);
            controller.start(fHost, fPort, fNick);
            placeWindow(ui.getWindow(), fPos);
        });
    }

    /** --pos left/right 이면 창을 화면 절반에 놓는다 */
    private static void placeWindow(Window w, String pos) {
        if (w == null || pos == null) return;
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int half = screen.width / 2;
        int x = "right".equalsIgnoreCase(pos) ? screen.x + half : screen.x;
        w.setLocation(x, screen.y);
        if (w.getWidth() > half) {
            w.setSize(half, Math.min(w.getHeight(), screen.height));
        }
    }

    /** 마우스 누름·뗌과 창 활성화를 콘솔에 남긴다 (12주차: 두 창 중 한 창 버튼이 안 눌린다는 보고 확인용) */
    private static void installInputLog(String nick) {
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(e -> {
            String what;
            if (e instanceof java.awt.event.MouseEvent me) {
                if (me.getID() != java.awt.event.MouseEvent.MOUSE_PRESSED && me.getID() != java.awt.event.MouseEvent.MOUSE_RELEASED
                        && me.getID() != java.awt.event.MouseEvent.MOUSE_CLICKED) return;
                what = (me.getID() == java.awt.event.MouseEvent.MOUSE_PRESSED ? "누름" : me.getID() == java.awt.event.MouseEvent.MOUSE_RELEASED ? "뗌" : "클릭")
                        + " " + me.getComponent().getClass().getSimpleName()
                        + (me.getComponent() instanceof javax.swing.AbstractButton b ? "[" + b.getText() + (b.isEnabled() ? "" : ",꺼짐") + "]" : "")
                        + " (" + me.getX() + "," + me.getY() + ")" + (me.isConsumed() ? " 소비됨" : "");
            } else if (e instanceof java.awt.event.WindowEvent we) {
                if (we.getID() != java.awt.event.WindowEvent.WINDOW_ACTIVATED && we.getID() != java.awt.event.WindowEvent.WINDOW_DEACTIVATED) return;
                what = we.getID() == java.awt.event.WindowEvent.WINDOW_ACTIVATED ? "창 활성" : "창 비활성";
            } else {
                return;
            }
            System.out.println("[input " + nick + "] " + what);
        }, java.awt.AWTEvent.MOUSE_EVENT_MASK | java.awt.AWTEvent.WINDOW_EVENT_MASK);
    }

    private static int parseIntOr(String v, int fallback) {
        try {
            return Integer.parseInt(v.trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
