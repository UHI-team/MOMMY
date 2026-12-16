package mommy.client.app;

import java.awt.Graphics2D;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.JRootPane;
import javax.swing.RootPaneContainer;
import javax.swing.Timer;

import mommy.client.api.ClientUi;
import mommy.client.api.ClimbGame;
import mommy.client.api.MapData;
import mommy.common.GameConfig;
import mommy.common.Protocol;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;

/**
 * 통합 테스트용 자동 조종. 사람이 클릭하지 않아도 클라이언트가
 * 접속 → 방 만들기/입장 → 역할 → 준비 → 컷신 넘기기 → (체크포인트로 순간이동하며) 등반
 * 을 끝까지 진행한다. 서버 1개 + 클라이언트 2개 흐름을 한 번에 확인할 때 쓴다.
 *
 * 실행 예)
 *   --auto create --nick 엄마봇 --role MOM --auto-climb --snap snapshots
 *   --auto join   --nick 아빠봇 --role DAD --auto-climb --snap snapshots
 *
 * --snap 폴더를 주면 단계마다 창 화면을 PNG 로 저장한다(화면 확인용).
 * 대개편: --auto-climb 이면 정상 단계도 자동으로 한다 (엄마가 먼저 망치 쪽으로 순간이동 → 줍기 → 5번 내려치기 → 내려놓기,
 * 그다음 아빠). 3D 탈출(ESCAPE)은 3D 팀 화면이라 자동으로 하지 않는다.
 *
 * 모든 메서드는 EDT 에서 불린다 (javax.swing.Timer 도 EDT 에서 돈다).
 *
 * 담당: 팀장 (테스트 도구)
 */
public class AutoPilot {

    public enum Mode { CREATE, JOIN }

    private final Mode mode;
    private final String host;
    private final int port;
    private final String nickname;
    private final String roomName;
    private Role wantRole;
    private final int sceneMs;
    private final boolean autoClimb;
    private final int climbStepMs;
    private final File snapDir;

    private ClientController c;
    private ClimbGame game;
    private ClientUi ui;

    private boolean joinRequested;
    private boolean readySent;
    private boolean gameStarted;
    private Role roleRequested;
    private int snapSeq;
    private Timer climbTimer;
    private Timer periodicTimer;
    private int snapEveryMs;

    private String chatText;
    private boolean chatSent;
    /** 인형에게 붙잡히면 스페이스를 자동으로 연타할지 (false 면 일부러 실패 → 맨 처음으로 가는 흐름 확인) */
    private boolean autoMash = true;
    private Timer mashTimer;

    /** 등반 중 snapEveryMs 마다 스크린샷 (0 이면 안 함) */
    public AutoPilot snapEvery(int ms) {
        this.snapEveryMs = ms;
        return this;
    }

    /** 인형 연타를 자동으로 할지 */
    public AutoPilot autoMash(boolean on) {
        this.autoMash = on;
        return this;
    }

    /** 인형에게 붙잡힘: 제한 시간 동안 80 ms 마다 스페이스 한 번 (초당 12.5번, 서버 제한 14번 아래) */
    void onMashStart(int durationMs) {
        snapshot("mash_start");
        if (!autoMash) {
            log("연타 안 함 (실패 흐름 확인)");
            return;
        }
        stopMash();
        // 붙잡힌 뒤 점프스케어(CATCH_SCARE_MS)가 끝나야 서버가 세기 시작한다
        long begin = System.currentTimeMillis() + GameConfig.CATCH_SCARE_MS;
        long end = begin + durationMs;
        mashTimer = new Timer(80, e -> {
            long t = System.currentTimeMillis();
            if (t > end) stopMash();
            else if (t >= begin) c.mash();
        });
        mashTimer.start();
    }

    void onMashEnd(boolean success) {
        stopMash();
        log("연타 " + (success ? "성공" : "실패"));
        later(300, () -> snapshot(success ? "mash_ok" : "mash_fail"));
    }

    private void stopMash() {
        if (mashTimer != null) {
            mashTimer.stop();
            mashTimer = null;
        }
    }

    /** 방장일 때 준비 전에 고를 시작 지점 (null 이면 안 고름) */
    private mommy.common.StartPoint startAt;
    private boolean startAtSent;

    /** 방장이면 준비 전에 이 시작 지점을 고른다 (--start-at) */
    public AutoPilot startAt(mommy.common.StartPoint sp) {
        this.startAt = sp;
        return this;
    }

    /** 경쟁 모드 제한 시간(분, 0 이면 스토리 방) — --race 분 */
    private int raceMinutes;
    /** 방장이면 대기실에 들어가고 이만큼 뒤 판을 시작 (ms, 0 이면 안 함) — --race-go 초 */
    private int raceGoMs;
    private boolean raceGoSent;

    /** 경쟁 방을 만들거나(CREATE) 경쟁 방에 들어간다(JOIN). minutes = 제한 시간, goMs = 방장 자동 시작 */
    public AutoPilot race(int minutes, int goMs) {
        this.raceMinutes = minutes;
        this.raceGoMs = goMs;
        return this;
    }

    /** 경쟁 방에 들어감: 스냅샷·채팅, --auto-climb 이면 체크포인트마다 순간이동 (점수 확인용) */
    void onRaceStart() {
        gameStarted = true;
        onClimbStart();
    }

    /** 경쟁 단계가 바뀜: 스냅샷, 방장이면 대기실에서 자동 시작, 스테이지마다 다시 자동 등반 */
    void onRacePhase(mommy.common.Protocol.RacePhaseInfo ph) {
        String tag = "race_" + ph.phase().name().toLowerCase() + (ph.stage() + 1);
        later(ph.phase() == mommy.common.Protocol.RacePhase.RESULT ? 2500 : 1500, () -> snapshot(tag));
        if (ph.phase() == mommy.common.Protocol.RacePhase.WAIT && raceGoMs > 0 && !raceGoSent) {
            raceGoSent = true;
            later(raceGoMs, () -> c.startRaceMatch());
        }
        if (ph.phase() == mommy.common.Protocol.RacePhase.PLAY && autoClimb) later(500, this::onClimbStart);
        // 3·2·1·쉬는 시간·우승 화면에는 오르지 않는다 (맨 아래에서 다시 설 때 미리 올라가 있지 않게)
        if (ph.phase() != mommy.common.Protocol.RacePhase.PLAY && ph.phase() != mommy.common.Protocol.RacePhase.WAIT) {
            stopClimbTimer();
        }
    }

    /** 첫 등반이 시작되면 이 채팅을 한 번 보낸다 (null 이면 안 함) */
    public AutoPilot chatOnClimb(String text) {
        this.chatText = text;
        return this;
    }

    public AutoPilot(Mode mode, String host, int port, String nickname, String roomName, Role wantRole,
                     int sceneMs, boolean autoClimb, int climbStepMs, File snapDir) {
        this.mode = mode;
        this.host = host;
        this.port = port;
        this.nickname = nickname;
        this.roomName = roomName;
        this.wantRole = wantRole;
        this.sceneMs = sceneMs;
        this.autoClimb = autoClimb;
        this.climbStepMs = climbStepMs;
        this.snapDir = snapDir;
    }

    void attach(ClientController controller, ClimbGame game, ClientUi ui) {
        this.c = controller;
        this.game = game;
        this.ui = ui;
        if (snapDir != null) snapDir.mkdirs();
        log("자동 조종 시작: " + mode + ", 역할 " + wantRole);
        later(800, () -> {
            snapshot("connect");
            c.connect(host, port, nickname);
        });
    }

    void onLobby() {
        later(300, () -> snapshot("lobby"));
        if (mode == Mode.CREATE) {
            if (raceMinutes > 0) later(500, () -> c.createRaceRoom(roomName, "", raceMinutes, GameConfig.RACE_MAX_PLAYERS));
            else later(500, () -> c.createRoom(roomName));
        }
        // JOIN 은 LOGIN 직후 서버가 보내 주는 ROOM_LIST 를 보고 onRoomList 에서 처리한다
    }

    void onRoomList(List<RoomSummary> rooms) {
        if (mode != Mode.JOIN || joinRequested) return;
        for (RoomSummary r : rooms) {
            if (raceMinutes > 0 && !r.race()) continue;
            if (r.joinable() && (roomName == null || roomName.isBlank() || r.name().equals(roomName))) {
                joinRequested = true;
                log("방 입장 시도: " + r.roomId() + " " + r.name());
                c.joinRoom(r.roomId());
                return;
            }
        }
        // 아직 방이 없으면 1초 뒤 다시 목록 요청 (그 사이 입장했으면 안 함)
        later(1000, () -> {
            if (!joinRequested) c.refreshRooms();
        });
    }

    void onRoomState(RoomState room) {
        if (gameStarted) return; // 한 판만 자동으로
        RoomState.Player me = room.find(c.myId());
        if (me == null) return;
        if (startAt != null && room.isOwner(me.playerId()) && room.startPoint() != startAt) {
            if (!startAtSent) { // 방장: 먼저 시작 지점을 고르고, 바뀐 ROOM_STATE 가 오면 이어서 역할·준비
                startAtSent = true;
                later(300, () -> c.setStartPoint(startAt));
            }
            return;
        }
        if (me.role() == null) {
            Role r = wantRole;
            if (room.isRoleTakenByOther(r, me.playerId())) r = r.other();
            if (r != roleRequested) {
                roleRequested = r;
                Role pick = r;
                later(400, () -> c.selectRole(pick));
            }
        } else if (!me.ready() && !readySent) {
            readySent = true;
            later(600, () -> {
                snapshot("room");
                c.setReady(true);
            });
        }
    }

    void onError(String code) {
        if (Protocol.ERR_ROLE_TAKEN.equals(code)) {
            wantRole = wantRole.other();
            roleRequested = null;
        }
    }

    void onScenePlay(SceneId scene) {
        gameStarted = true;
        stopClimbTimer();
        later(Math.min(800, sceneMs / 2), () -> snapshot("scene_" + scene));
        later(sceneMs, () -> c.cutsceneFinished(scene));
    }

    void onClimbStart() {
        later(1200, () -> snapshot("climb_start"));
        if (snapEveryMs > 0 && periodicTimer == null) {
            // 등반 중에는 일정 간격으로 계속 저장 (인형 위협·채팅 같은 연출 확인용)
            periodicTimer = new Timer(snapEveryMs, e -> {
                if (c.isClimbing()) snapshot("climb_t");
            });
            periodicTimer.start();
        }
        if (chatText != null && !chatSent) {
            chatSent = true;
            later(2000, () -> c.sendChat(chatText));
        }
        if (!autoClimb) return;
        stopClimbTimer();
        climbTimer = new Timer(climbStepMs, e -> climbStep());
        climbTimer.setInitialDelay(climbStepMs);
        climbTimer.start();
    }

    /** 다음 체크포인트 위로 순간이동 (물리 조작 대신, 흐름 확인용) */
    private void climbStep() {
        if (!c.isClimbing() || game.isAtSummit()) {
            stopClimbTimer();
            return;
        }
        MapData map = game.getMap();
        if (map == null) return;
        int next = game.getReachedCheckpoint() + 1;
        if (next > GameConfig.SUMMIT_INDEX) {
            stopClimbTimer();
            return;
        }
        MapData.Checkpoint cp = map.checkpoint(next);
        if (cp == null) return;
        snapshot("climb_cp" + (next - 1));
        log("자동 등반: 체크포인트 " + next + " (" + cp.label() + ") 로 이동");
        game.teleport(cp.x(), cp.y() + 0.5);
    }

    private void stopClimbTimer() {
        if (climbTimer != null) {
            climbTimer.stop();
            climbTimer = null;
        }
    }

    // ------------------------------------------------------------------
    // 대개편: 정상의 큰 망치 자동 (흐름 확인용, 물리 조작 대신 순간이동·직접 내려치기)
    // ------------------------------------------------------------------

    void onSummitStart(double hammerX, double hammerY) {
        later(1200, () -> snapshot("summit_start"));
        if (!autoClimb) return;
        later(c.myRole() == Role.DAD ? 3000 : 900, this::summitTry); // 엄마가 먼저
    }

    void onHammerState(int holderId, double x, double y) {
        if (!autoClimb) return;
        if (holderId == c.myId()) {
            later(600, () -> snapshot("summit_hold"));
            for (int i = 0; i < GameConfig.POT_HITS_TO_BREAK; i++) {
                later(900 + i * (GameConfig.POT_HIT_INTERVAL_MS + 250), () -> c.onPotSmash(1.0));
            }
        } else if (holderId == 0 && !c.summit().myBroken()) {
            later(900, this::summitTry); // 상대가 내려놓음 → 내 차례
        }
    }

    void onPotState(int playerId, int hits, boolean broken) {
        if (!autoClimb || playerId != c.myId()) return;
        if (hits == 2) later(200, () -> snapshot("summit_cracked"));
        if (broken) {
            later(700, () -> snapshot("summit_broken"));
            later(1500, c::summitKey); // 내려놓기
        }
    }

    /** 망치가 바닥에 있고 내 항아리가 멀쩡하면 망치 옆으로 순간이동해서 줍는다 */
    private void summitTry() {
        mommy.client.api.SummitState s = c.summit();
        if (!s.active() || s.myBroken() || s.holder() != mommy.client.api.SummitState.Holder.GROUND) return;
        game.teleport(s.hammerX() - 0.4, s.hammerY() - GameConfig.BODY_BOTTOM + 0.3);
        later(700, c::summitKey);
    }

    // ------------------------------------------------------------------

    /** 창 화면을 PNG 로 저장 (화면 녹화 권한 없이 Swing 이 직접 그린 것을 저장) */
    void snapshot(String tag) {
        if (snapDir == null || ui == null) return;
        Window w = ui.getWindow();
        if (!(w instanceof RootPaneContainer rpc) || !w.isShowing()) return;
        JRootPane root = rpc.getRootPane();
        int width = root.getWidth(), height = root.getHeight();
        if (width <= 0 || height <= 0) return;
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            root.paint(g);
        } finally {
            g.dispose();
        }
        File f = new File(snapDir, String.format("%s_%02d_%s.png", safe(nickname), snapSeq++, tag));
        try {
            ImageIO.write(img, "png", f);
        } catch (IOException e) {
            log("스크린샷 저장 실패: " + e.getMessage());
        }
    }

    private static String safe(String s) {
        return s.replaceAll("[^0-9A-Za-z가-힣_-]", "_");
    }

    private static void later(int ms, Runnable r) {
        Timer t = new Timer(ms, e -> r.run());
        t.setRepeats(false);
        t.start();
    }

    private void log(String s) {
        System.out.println("[AUTO " + nickname + "] " + s);
    }
}
