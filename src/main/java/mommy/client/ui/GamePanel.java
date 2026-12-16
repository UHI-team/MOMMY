package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Transparency;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Timer;

import mommy.client.api.CameraView;
import mommy.client.api.ClimbGame;
import mommy.client.api.MapData;
import mommy.client.api.OpponentView;
import mommy.client.api.UserActions;
import mommy.client.ui.SoundManager.Sfx;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Role;

/**
 * 등반 화면 (화면초안 ②). 게임플레이팀의 ClimbGame 이 계산한 값을 읽어서 그리기만 한다.
 *
 * 그리기 순서 (render, 뒤 → 앞). 연타 화면의 흔들림은 1)~6)(세상)만 옮기고 HUD 는 그대로 둔다
 *   1) 배경: 높이에 따라 바뀌는 시차 배경 (지하 → 창고 → 환풍구 → 새벽 하늘) + 먼지   화면 좌표
 *   2) 장식(피자 상자·배관·간판 …) → 지형(재질별) → 협동 장치(문·승강판·다리·버튼·발판)
 *      → 체크포인트 → 상대 → 나       월드 좌표 (지형만은 속도 때문에 모양을 화면 좌표로 바꿔서 칠한다)
 *      캐릭터는 각자의 CharacterAnimator 를 이번 프레임 시간(dt)만큼 진행한 뒤 그린다
 *   3) 내 등불의 따뜻한 빛 → 쫓아오는 인형 몸 (DollChase)
 *   4) 어둠 (내 주변은 크게, 상대 주변은 작게, 등불·장식 빛 자리만 뚫림. 반지름은 m 단위)  화면 좌표
 *   5) 어둠 위: 장치 표시등·연결선 빛, 인형의 빛나는 눈·"나를 쫓는다!" 표·화면 밖 경고·붉은 맥동·박사 안경
 *   6) 이름표·체크포인트 이름·화면 밖 상대 화살표(알림 토스트를 피함)   화면 좌표 (글자는 변환 없이!)
 *   7) 인형 위협(THREAT)
 *   8) HUD (위 띠, 오른쪽 막대, 아래 안내 — 연타 중이면 [Space] 연타 강조)
 *   9) 알림·채팅 기록·손 내밀기 상자·CLEAR
 *  10) 연타 화면(MashOverlay) → 게임오버·리스폰(GameOverOverlay)
 *  11) 링 커서 (시스템 커서는 숨김)
 *
 * 입력
 *   - 마우스 이동/드래그 → game.setMouseScreenPosition (망치 조종). 새 조작은 "화면 가운데 기준 마우스 위치 = 망치 목표" 라
 *     커서와 망치 머리가 딱 겹치지 않는다. 그래서 십자 대신 작은 링을 직접 그려 마우스 자리를 보여 준다
 *   - 패널 크기 변경 → game.setViewportSize
 *   - 키는 SwingClientUi 의 KeyEventDispatcher 가 handleKey 로 넘겨준다 (포커스가 어디 있든 동작)
 *   - Space 는 눌렀다 뗄 때마다 한 번만 actions.mash() (꾹 누른 반복 입력·리눅스 자동 반복의 뗌/누름 쌍은 세지 않음)
 *
 * 스레드: game 의 값은 게임 루프 스레드가 바꾸지만 불변 스냅샷이라 paintComponent(EDT)에서 읽어도 안전.
 *         repaint 는 game.setRepaintHook(this::repaint) 로 게임 루프가 부르고, 게임이 멈춰 있을 때도
 *         연출(알림이 사라지는 것 등)이 움직이도록 33ms 타이머도 repaint 한다.
 *
 * 담당: 연출·UI팀(그래픽) (발표: 허윤)
 */
public class GamePanel extends JPanel {

    // 빛 반지름은 모두 m 단위 (화면 세로에 약 9 m 가 보인다 → 1 m ≈ 화면 높이/9 px)
    /** 내 주변 밝은 원 반지름 (m) */
    static final double LIGHT_RADIUS_M = 3.4;
    /** 상대 주변 희미한 원 반지름 (m) */
    static final double OPP_LIGHT_RADIUS_M = 1.5;
    /** 켜진 체크포인트 등불 빛 반지름 (m) */
    static final double LANTERN_LIGHT_M = 2.0;
    /** 아직 안 켜진 등불(길잡이) 빛 반지름 (m) */
    static final double LANTERN_DIM_M = 0.8;
    /** 빛이 없는 곳의 어둠 (0~1) */
    static final float DARKNESS = 0.94f;
    /** 경쟁 모드 어둠 배율 (스토리보다 조금 밝게) */
    static final float RACE_DARKNESS = 0.72f;
    /** 정상 근처 새벽에 어둠을 얼마나 걷어 낼지 (0~1) */
    static final float DAWN_LIFT = 0.4f;
    /** 최고 높이가 이만큼 올라야 "올랐다"로 본다 (정체 시간 초기화) */
    private static final double RISE_EPS = 0.1;

    private final UserActions actions;
    private final SoundManager sound;

    private ClimbGame game;
    private OpponentView opponent;
    /** 경쟁 모드(RACE)면 방 안 사람들·내 시간·기록. 스토리면 null */
    private mommy.client.api.RaceView race;
    private final RaceOverlay raceOverlay = new RaceOverlay();
    /** 이번 프레임의 다른 사람들 (render 처음에 한 번 읽어 세상·HUD 가 같은 값을 쓴다) */
    private List<mommy.client.api.RaceView.Racer> raceOthers = List.of();
    private String myNickname = "";
    private Role myRole = Role.MOM;
    private boolean active;
    private boolean needsReset = true;

    // ---- 연출 상태 (EDT 에서만) ----
    private final FadingMessages notices = new FadingMessages(3, 4200);
    private final FadingMessages chatLog = new FadingMessages(6, 10_000);
    private final DarknessPainter darkness = new DarknessPainter();
    /** 캐릭터마다 따로 가진 애니메이션 상태 (나, 상대) */
    private final CharacterAnimator myAnim = new CharacterAnimator(1);
    private final CharacterAnimator oppAnim = new CharacterAnimator(2);
    private long lastRenderAt = -1;
    // ---- 링 커서 ----
    private boolean pointerInside;
    private double pointerX;
    private double pointerY;
    private ThreatEffect threat;
    private String helpFrom;
    private long helpShownAt;
    private long clearElapsedMs = -1;
    private long clearShownAt;
    private int lastReached;

    // ---- 정체 시간 계산 ----
    private double bestY = Double.NaN;
    private long lastRiseAt;
    private long pausedAt = -1;

    private final DarkButton acceptButton = new DarkButton("손 잡기  [F]", 15);
    private final JTextField chatField = UiStyle.field("", 30);
    private final Timer frameTimer = new Timer(33, e -> onFrame());
    /** 지형·움직이지 않는 장식을 미리 그린 조각으로 붙일지 (-Dmommy.noTiles=true 면 예전처럼 매 프레임 칠함) */
    static final boolean USE_TILES = !Boolean.getBoolean("mommy.noTiles");
    /** 망치 내밀어 끌어올리기 상태 (12주차 후반, HELP_STATE): null(없음) / OFFER / HOLD */
    private String helpState;
    /** 내가 망치를 내민 사람인지 (아니면 내가 잡는 사람) */
    private boolean helpMeHelper;

    /** 붙잡힌 순간 점프스케어 */
    private final CatchScare scare = new CatchScare();
    /** 세상을 1배 메모리 그림에 먼저 그려 붙일지 (-Dmommy.fullRes=true 면 화면에 바로, 레티나는 2배 그대로) */
    static final boolean LOW_RES_WORLD = !Boolean.getBoolean("mommy.fullRes");
    /** 개발용 (-Dmommy.perf=true): 5초마다 그리기 시간·프레임 간격을 로그로 */
    static final boolean PERF_LOG = Boolean.getBoolean("mommy.perf");
    private long perfSince = -1, perfLastPaint = -1;
    private int perfFrames, perfSlow;
    private double perfPaintSum, perfPaintMax, perfGapMax;
    // 단계별 시간 (개발용)
    private static final String[] PERF_PHASES = {"배경", "지형", "장치·캐릭터", "빛·인형몸", "어둠", "어둠위", "세상붙이기", "HUD"};
    private final double[] perfPhaseMs = new double[PERF_PHASES.length];
    private long perfMarkAt;

    private void perfMark(int phase) {
        if (!PERF_LOG) return;
        long t = System.nanoTime();
        if (phase >= 0) perfPhaseMs[phase] += (t - perfMarkAt) / 1e6;
        perfMarkAt = t;
    }
    /** 테스트 모드 (서버 없이 혼자, TestMode). F7 로 불 켜기/끄기를 쓸 수 있다 */
    private boolean testMode;
    /** 불을 환하게 켰는지 (어둠 없음). 테스트 모드에서만 */
    private boolean bright;
    /** 지난 세상 그리기에서 잰 알림 상자 자리 (HUD 쪽 화면 밖 화살표가 피함) */
    private List<Rectangle2D> lastToastBoxes = List.of();
    /** 내·상대 말풍선 (EDT 에서만) */
    private Bubble myBubble, oppBubble;
    /** 마지막으로 그린 시각 (System.nanoTime) */
    private long lastPaintNanos;
    /** 세상을 1배로 그려 두는 그림 (창 크기가 바뀔 때만 새로 만듦) */
    private BufferedImage worldBuf;
    /** 미리 그린 세상 조각 (잔랙 해결) */
    private final WorldTileCache worldTiles = new WorldTileCache();

    // ---- Tab 관전: 누르고 있는 동안 오른쪽에 상대 화면이 밀려 나온다 ----
    /** Tab 을 누르고 있는지 */
    private boolean spectateHeld;
    /** 상대 화면이 나와 있는 정도 0(숨음) ~ 1(다 나옴). 그릴 때마다 SPECTATE_SLIDE_MS 에 걸쳐 따라간다 */
    private double spectateShown;
    private long spectateStepAt = -1;
    /** 상대 화면 그림 (작은 창 크기, 1배) */
    private BufferedImage spectateBuf;
    /** 상대 화면의 지형 조각 (배율이 큰 화면과 달라서 따로) */
    private final WorldTileCache spectateTiles = new WorldTileCache();
    private final DarknessPainter spectateDark = new DarknessPainter();
    /** 상대 화면 크기 = 내 화면의 이만큼 (가로·세로 같은 비율이라 상대가 보는 화면을 줄여 놓은 모양) */
    static final double SPECTATE_SCALE = 0.36;
    /** 밀려 나오고 들어가는 시간 (ms) */
    static final int SPECTATE_SLIDE_MS = 160;
    private final Set<Integer> heldKeys = new HashSet<>();
    /** 키마다 마지막으로 뗀 시각 (KeyEvent.getWhen). 리눅스 자동 반복은 같은 시각에 뗌/누름이 붙어 온다 */
    private final Map<Integer, Long> releasedWhen = new HashMap<>();
    private LongSupplier clock = System::currentTimeMillis;

    // ---- 12주차: 박사의 인형·연타·게임오버·협동 장치 ----
    private final DollChase chase = new DollChase();
    private final MashOverlay mash = new MashOverlay();
    private final GameOverOverlay gameOver = new GameOverOverlay();
    private final DevicePainter devices = new DevicePainter();
    private boolean heartbeatOn;
    /** 지금 요청한 배경음악 ("" = 조용히, null = 아직 안 정함). 예: "climb2", "chase,climb2" */
    private String musicWant;
    /** 테스트용: 마지막으로 그린 화면 밖 상대 화살표 자리 (없으면 null) */
    Point2D.Double lastArrowAt;

    // ---- 대개편: 정상의 큰 망치 (흐름 팀) ----
    /** 정상 단계 상태 (컨트롤러·테스트 모드가 넘김, 정상 단계가 아니면 null 이거나 active() == false) */
    private mommy.client.api.SummitState summit;

    public GamePanel(UserActions actions, SoundManager sound) {
        this.actions = actions;
        this.sound = sound;
        setLayout(null);
        setOpaque(true);
        setBackground(Color.BLACK);
        setFocusable(true);
        setCursor(blankCursor());

        acceptButton.setAccent(UiStyle.GOLD);
        acceptButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        acceptButton.setVisible(false);
        acceptButton.addActionListener(e -> acceptHelp());
        add(acceptButton);

        chatField.setVisible(false);
        chatField.setFont(UiFonts.plain(15));
        chatField.addActionListener(e -> sendChatFromField());
        chatField.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        chatField.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                closeChat();
            }
        });
        add(chatField);

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                pointerMoved(e.getX(), e.getY());
                if (game != null) game.setMouseScreenPosition(e.getX(), e.getY());
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                pointerMoved(e.getX(), e.getY());
                if (game != null) game.setMouseScreenPosition(e.getX(), e.getY());
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                pointerMoved(e.getX(), e.getY());
            }

            @Override
            public void mouseExited(MouseEvent e) {
                pointerInside = false;
                repaint();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (!chatField.isVisible()) requestFocusInWindow();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (game != null && getWidth() > 0) game.setViewportSize(getWidth(), getHeight());
            }
        });
    }

    // ==================================================================
    // SwingClientUi 가 부르는 메서드 (EDT)
    // ==================================================================

    /** 등반 시작·재개 */
    public void start(ClimbGame newGame, OpponentView opp, String nickname, Role role) {
        long now = clock.getAsLong();
        if (newGame != game || needsReset) {
            resetStats(now);
            needsReset = false;
            myAnim.reset();
            oppAnim.reset();
            lastRenderAt = -1;
        } else if (pausedAt >= 0) {
            lastRiseAt += now - pausedAt; // 컷신 보는 동안은 정체 시간에 넣지 않는다
        }
        pausedAt = -1;
        game = newGame;
        opponent = opp;
        race = null; // 경쟁 모드면 startRace 가 바로 다시 넣는다
        raceOthers = List.of();
        myNickname = nickname != null ? nickname : "";
        myBubble = null;
        oppBubble = null;
        helpState = null;
        myRole = role != null ? role : Role.MOM;
        if (game != null) {
            game.setRepaintHook(this::repaint);
            if (getWidth() > 0) game.setViewportSize(getWidth(), getHeight());
            lastReached = game.getReachedCheckpoint();
        }
        active = true;
        gameOver.activated(now); // PUSHED 컷신 중에 온 리스폰 안내는 지금 보여 준다
        frameTimer.start();
        musicWant = null;
        syncMusic();
        requestFocusInWindow();
        repaint();
    }

    /**
     * 경쟁 모드 시작 (RACE_START). 상대 한 명 대신 방 안 여러 사람을 그리고, 위쪽 띠에 내 시간,
     * [Tab] 은 순위표, [R] 은 처음부터 다시.
     */
    public void startRace(ClimbGame newGame, mommy.client.api.RaceView view, String nickname, Role look) {
        boolean sameRoom = race == view || lastRaceView == view; // 스테이지가 바뀌어 맵만 다시 세우는 경우
        needsReset = true;
        start(newGame, null, nickname, look);
        race = view;
        lastRaceView = view;
        raceOverlay.reset();
        if (!sameRoom) chatLog.clear();
        repaint();
    }

    /** 마지막으로 연 경쟁 방 (스테이지가 바뀔 때 채팅 기록을 지우지 않으려고) */
    private mommy.client.api.RaceView lastRaceView;

    /** 경쟁 모드인지 (테스트·컨트롤러용) */
    public boolean isRace() {
        return race != null;
    }

    /** 경쟁 모드 알림 줄 (마인크래프트처럼 채팅 기록에 노란 글씨: "○○님이 들어왔습니다") */
    public void addSystemLine(String text) {
        chatLog.add(text, FadingMessages.Kind.INFO, clock.getAsLong());
        repaint();
    }

    /** 등반 화면을 떠날 때 (컷신·대기실로) */
    public void stop() {
        if (!active) return;
        active = false;
        spectateHeld = false;
        spectateShown = 0;
        pausedAt = clock.getAsLong();
        frameTimer.stop();
        sound.stopMusic();
        musicWant = null;
        sound.stop(Sfx.HEARTBEAT);
        heartbeatOn = false;
        threat = null;
        // 인형·연타는 화면을 떠나면 지운다 (등반으로 돌아오면 서버가 초당 10번 다시 보내 준다)
        chase.clear();
        mash.clear();
        scare.clear();
        hideHelp();
        closeChat();
        heldKeys.clear();
        releasedWhen.clear();
        if (game != null) game.setRepaintHook(() -> { });
    }

    /** 대개편: 정상 단계 상태 (SUMMIT_START 때 넘겨받고, 끝나면 null). 매 프레임 읽어서 그린다 */
    public void setSummit(mommy.client.api.SummitState s) {
        summit = s;
        repaint();
    }

    /** 지금 정상 단계인지 */
    boolean isSummitActive() {
        mommy.client.api.SummitState s = summit;
        return s != null && s.active();
    }

    /** 다음 판을 위해 기록을 지운다 (대기실로 돌아갈 때) */
    public void resetForNewGame() {
        needsReset = true;
        summit = null;
        notices.clear();
        chatLog.clear();
        clearElapsedMs = -1;
        threat = null;
        helpFrom = null;
        chase.clear();
        mash.clear();
        scare.clear();
        gameOver.clear();
        devices.clear();
    }

    // ---------------- 12주차: 박사의 인형·연타·게임오버 ----------------

    /** 인형 나타남·위치 (초당 10번). targetIsMe = 쫓기는 사람이 나 */
    public void updateDoll(int dollId, String kind, double x, double y, boolean targetIsMe) {
        if (!active) return;
        long now = clock.getAsLong();
        String name = targetIsMe ? myNickname : (opponent != null ? opponent.nickname() : "상대");
        Color color = targetIsMe ? UiStyle.roleColor(myRole) : UiStyle.roleColor(oppRole());
        if (chase.update(dollId, kind, x, y, targetIsMe, name, color, now)) {
            // 새로 나타남: 소름 끼치는 소리(doll_spawn.wav, 없으면 긁는 소리) + 알림 (어둠 속 박사 안경은 DollChase 가 그림)
            // 대개편: 올라갈수록 한꺼번에 여러 마리 → 소리·"마미~"는 첫 마리 때만, 알림은 마리 수를 붙여 이어서
            int wave = chase.bornWithin(now, 800);
            if (wave <= 1) {
                sound.playGame("doll_spawn", 0.9);
                // 인형이 아들 목소리로 "마미~" (sound/mommy.wav = 영상팀 3판의 mommy_cold, 없으면 합성 모티프)
                sound.play(Sfx.MOMMY);
                addNotice(targetIsMe ? "박사의 인형이 나를 쫓아온다! 멈칫하면 몸을 날려 피해!" : "박사의 인형이 " + name + "을(를) 쫓아간다!", targetIsMe);
            } else {
                addNotice((targetIsMe ? "또 한 마리가 나를 쫓는다!" : "또 한 마리가 " + name + "을(를) 쫓는다!")
                        + " (" + wave + "마리)", targetIsMe);
            }
        }
        syncHeartbeat();
        repaint();
    }

    /** 인형 덤벼들기 상태 (서버 DOLL 덧붙임 값). 막 멈춰 떨기 시작하면 쫓기는 사람에게 경고음 */
    public void setDollMode(int dollId, String mode) {
        if (!active) return;
        long now = clock.getAsLong();
        if (chase.setMode(dollId, mode, now) && chase.targetsMe(dollId)) {
            sound.playGame("stinger", 0.75); // 곧 덤벼든다 — 피할 때
        }
        repaint();
    }

    /** 인형 사라짐 (PUSHED 튕겨 날아감 / DODGED 빗나가 날아감 / ESCAPED 어둠으로 / RESET 바로) */
    public void removeDoll(int dollId, String reason) {
        PlayerState me = game != null ? game.getLocalState() : null;
        PlayerState opp = opponent != null ? opponent.sample() : null;
        boolean mine = chase.targetsMe(dollId);
        chase.remove(dollId, reason, me != null ? me.x() : Double.NaN, opp != null ? opp.x() : Double.NaN, clock.getAsLong());
        if ("ESCAPED".equals(reason) && active) addNotice("인형을 따돌렸다", false);
        if ("DODGED".equals(reason) && active) {
            sound.playGame("giggle", 0.6); // 빗나가서 킥킥대며 물러감
            String other = opponent != null ? opponent.nickname() : "상대";
            addNotice(mine ? "피했다! 인형이 물러갔다" : other + "이(가) 인형을 피했다!", false);
        }
        syncHeartbeat();
        repaint();
    }

    /** 연타 시작: 인형이 "우왁" 달려들고 게이지가 뜬다 */
    public void showMash(String targetNickname, boolean targetIsMe, int required, int durationMs) {
        if (!active) return;
        long now = clock.getAsLong();
        // 여러 마리 중 붙잡은 인형 = 잡힌 사람에게 가장 가까운 인형 (그 인형의 얼굴로 점프스케어)
        PlayerState caught = targetIsMe ? (game != null ? game.getLocalState() : null)
                : (opponent != null ? opponent.sample() : null);
        DollChase.Doll d = chase.catcherOf(targetIsMe, caught != null ? caught.x() : Double.NaN,
                caught != null ? caught.y() : Double.NaN);
        CreepyDollArt.Kind kind = d != null ? d.kind : kindForSection();
        // 잠깐 어두워졌다가 인형 얼굴이 덮치는 점프스케어 → CATCH_SCARE_MS 뒤 연타 화면 (서버도 그때부터 센다)
        scare.start(kind, now);
        mash.show(targetNickname, targetIsMe, required, durationMs, kind, now + GameConfig.CATCH_SCARE_MS);
        closeChat();
        hideHelp();
        String scareSound = "scare_" + kind.name(); // 인형마다 다른 비명 (앞 0.35초 무음이라 지금 틀면 얼굴과 맞음)
        if (SoundManager.hasSound(scareSound)) {
            sound.playGame(scareSound, 1.0);
        } else {
            Timer burst = new Timer(CatchScare.DARK_MS, e -> {
                if (active && scare.active(clock.getAsLong())) sound.playGame("catch", 1.0);
            });
            burst.setRepeats(false);
            burst.start();
        }
        repaint();
    }

    /** 연타 진행 (두 사람 합) */
    public void updateMash(int count, int required) {
        mash.update(count, required, clock.getAsLong());
        repaint();
    }

    /** 연타 끝: 성공이면 밀어내는 연출, 실패면 짧은 실패 연출 (곧 PUSHED 컷신) */
    public void endMash(boolean success) {
        mash.end(success, clock.getAsLong());
        if (success) sound.play(Sfx.SHOVE);
        repaint();
    }

    /** 떨어져서 게임오버 (GAMEOVER_SCREEN_MS 동안, 곧 RESPAWN) */
    public void showFallGameOver(String fallenNickname, int respawnCheckpoint) {
        long now = clock.getAsLong();
        gameOver.showGameOver(fallenNickname, respawnCheckpoint, now);
        mash.clear();
        scare.clear();
        hideHelp();
        closeChat();
        sound.play(Sfx.GAMEOVER);
        syncHeartbeat();
        repaint();
    }

    /** 세이브 포인트로 되돌아감 (0 = 맨 처음). 등반 화면이 안 보이면(PUSHED 컷신) 다음 시작 때 안내 */
    public void showRespawn(int checkpointIndex) {
        long now = clock.getAsLong();
        gameOver.showRespawn(checkpointIndex, active, now);
        chase.clear();
        mash.clear();
        scare.clear();
        // 낮은 곳으로 돌아왔으니 정체 시간·체크포인트 소리 기준을 새로 잡는다
        bestY = Double.NaN;
        lastRiseAt = now;
        lastReached = game != null ? game.getReachedCheckpoint() : 0;
        syncHeartbeat();
        repaint();
    }

    boolean isMashing() {
        return mash.accepting(clock.getAsLong());
    }

    boolean isGameOverShown() {
        return gameOver.isGameOver();
    }

    /** 테스트용: 인형 연출 상태 */
    DollChase chase() {
        return chase;
    }

    /** 인형 위치를 모를 때(연타가 먼저 옴) 구간에 맞는 인형 종류 (DOLL_KINDS 순서) */
    private CreepyDollArt.Kind kindForSection() {
        int section = game != null ? Math.max(0, Math.min(GameConfig.DOLL_KINDS.length - 1, game.getReachedCheckpoint())) : 0;
        return CreepyDollArt.Kind.of(GameConfig.DOLL_KINDS[section]);
    }

    private Role oppRole() {
        return opponent != null && opponent.role() != null ? opponent.role() : myRole.other();
    }

    /**
     * 배경음악 (12주차): 등반 구간마다 climb1~climb4 (구간 = 도착한 체크포인트 수 + 1),
     * 인형이 쫓는 동안·연타 중에는 chase. 게임오버·정상 화면에서는 끈다.
     * 파일이 없으면 다음 후보로 넘어가고, 하나도 없으면 drone(지금까지의 합성 등반음)을 튼다.
     */
    private void syncMusic() {
        if (!active) return;
        long now = clock.getAsLong();
        String want;
        if (race != null) {
            want = raceMusic();
        } else if (gameOver.isGameOver() || clearElapsedMs >= 0) {
            want = "";
        } else {
            int reached = game != null ? game.getReachedCheckpoint() : 0;
            int section = Math.max(0, Math.min(GameConfig.STORY_CHECKPOINTS, reached)) + 1;
            boolean danger = threat != null || chase.hasActive() || mash.accepting(now);
            want = (danger ? "chase," : "") + "climb" + section;
        }
        if (want.equals(musicWant)) return;
        musicWant = want;
        if (want.isEmpty()) sound.stopMusic();
        else sound.music(Sfx.DRONE, want.split(","));
    }

    /**
     * 경쟁 배경음악 (sound/<이름>.wav, 앞 이름부터 있는 것을 튼다 — 없으면 예전 곡으로):
     *   대기실 race_lobby, 스테이지는 맵마다 race_cliff · race_pizzeria · race_tower (곡이 둘이면 스테이지 번호로 번갈아 1·2),
     *   스테이지 마지막 30초는 race_final, 순위가 나오는 화면(쉬는 시간 결과판·최종 우승 화면)은 긴장감 있는 race_rank.
     *   새 곡이 아직 없으면 예전 곡으로 대신한다: 맵 climb3·climb1·climb4, 대기실 lobby, 마지막 30초 chase, 순위 escape_dread.
     */
    String raceMusic() {
        mommy.client.api.RaceView r = race;
        Protocol.RacePhase ph = r.phase();
        if (ph == Protocol.RacePhase.WAIT) return "race_lobby,lobby";
        if (ph == Protocol.RacePhase.RESULT) return "race_rank,escape_dread,lobby";
        String name = "race_" + r.map().name().toLowerCase(java.util.Locale.ROOT);
        String old = switch (r.map()) {
            case CLIFF -> "climb3";
            case PIZZERIA -> "climb1";
            case TOWER -> "climb4";
        };
        String first = r.stage() % 2 == 0 ? "1" : "2", second = r.stage() % 2 == 0 ? "2" : "1";
        String track = name + first + "," + name + second + "," + old;
        if (ph == Protocol.RacePhase.PLAY && r.remainingMs() <= 30_000) return "race_final,chase," + track;
        if (ph == Protocol.RacePhase.BREAK) return "race_rank,escape_dread," + track;
        return track;
    }

    /** 테스트용: 지금 요청한 배경음악 */
    String musicWant() {
        return musicWant;
    }

    /** 심장 박동 소리: 위협이나 쫓는 인형이 있는 동안만 (게임오버 화면에서는 끔) */
    private void syncHeartbeat() {
        syncMusic();
        boolean want = active && (threat != null || chase.hasActive()) && !gameOver.isGameOver();
        if (want == heartbeatOn) return;
        heartbeatOn = want;
        if (want) sound.loop(Sfx.HEARTBEAT);
        else sound.stop(Sfx.HEARTBEAT);
    }

    public void addNotice(String text, boolean error) {
        notices.add(text, error ? FadingMessages.Kind.ERROR : FadingMessages.Kind.INFO, clock.getAsLong());
        repaint();
    }

    public void addChat(String nickname, String text) {
        boolean mine = nickname != null && nickname.equals(myNickname);
        long now = clock.getAsLong();
        chatLog.add(nickname + ": " + text, mine ? FadingMessages.Kind.CHAT_ME : FadingMessages.Kind.CHAT_OTHER, now);
        // 말풍선: 친 사람 캐릭터 머리 위에 (방에는 두 사람뿐이라 내가 아니면 상대)
        Bubble b = new Bubble(text == null ? "" : text, now);
        if (mine) myBubble = b;
        else if (race != null) raceOverlay.bubble(nickname, text == null ? "" : text, now); // 경쟁: 친 사람 머리 위에
        else oppBubble = b;
        repaint();
    }

    // ==================================================================
    // 말풍선 (12주차): 채팅을 치면 그 캐릭터 머리 위에 BUBBLE_MS 동안 띄운다
    // ==================================================================

    /** 말풍선 하나 (보낸 시각부터 BUBBLE_MS 동안) */
    private record Bubble(String text, long at) {
    }

    /** 말풍선이 떠 있는 시간 (ms) */
    static final int BUBBLE_MS = 5000;
    /** 말풍선 글 한 줄 최대 폭 (px) */
    private static final int BUBBLE_TEXT_W = 230;

    /** 캐릭터 머리 위(이름표 위)에 말풍선. 꼬리가 캐릭터를 가리킨다. 처음엔 톡 튀어나오고 끝에 흐려진다 */
    private void paintBubble(Graphics2D g0, CameraView cam, int w, int h, PlayerState s, Bubble b, Color color, long now) {
        if (b == null || s == null || cam == null) return;
        long age = now - b.at();
        if (age < 0 || age > BUBBLE_MS || b.text().isBlank()) return;
        double pop = Math.min(1, age / 170.0);
        double scale = 0.6 + 0.4 * (1 - Math.pow(1 - pop, 3)) + 0.06 * Math.sin(Math.PI * pop); // 살짝 커졌다 자리 잡음
        float alpha = (float) Math.min(1, Math.min(age / 120.0, (BUBBLE_MS - age) / 600.0));
        if (alpha <= 0) return;

        Graphics2D g = (Graphics2D) g0.create();
        try {
            UiStyle.smooth(g);
            g.setFont(UiFonts.bold(15));
            FontMetrics fm = g.getFontMetrics();
            List<String> lines = wrapBubble(b.text(), fm, BUBBLE_TEXT_W, 3);
            int tw = 0;
            for (String l : lines) tw = Math.max(tw, fm.stringWidth(l));
            int padX = 12, padY = 8, lineH = fm.getHeight();
            int bw = tw + padX * 2, bh = lineH * lines.size() + padY * 2;
            // 꼬리 끝 = 이름표 위
            Point2D.Double head = cam.toScreen(s.x(), s.y() + CharacterRig.HEAD_Y + CharacterRig.HEAD_RY + 0.32, w, h);
            double tipX = head.x, tipY = head.y - 22 - 4;
            double bx = tipX - bw / 2.0, by = tipY - 12 - bh;
            // 화면 밖으로 나가지 않게 (꼬리는 캐릭터 쪽에 그대로)
            bx = Math.max(8, Math.min(w - bw - 8, bx));
            by = Math.max(HudPainter.TOP_BAR_H + 6, by);
            g.setComposite(AlphaComposite.SrcOver.derive(alpha));
            g.translate(tipX, tipY);
            g.scale(scale, scale);
            g.translate(-tipX, -tipY);

            Path2D shape = new Path2D.Double();
            shape.append(new java.awt.geom.RoundRectangle2D.Double(bx, by, bw, bh, 16, 16), false);
            double tx = Math.max(bx + 14, Math.min(bx + bw - 14, tipX));
            Path2D tail = new Path2D.Double();
            tail.moveTo(tx - 9, by + bh - 1);
            tail.lineTo(tipX, Math.max(by + bh + 4, tipY));
            tail.lineTo(tx + 9, by + bh - 1);
            tail.closePath();
            java.awt.geom.Area area = new java.awt.geom.Area(shape);
            area.add(new java.awt.geom.Area(tail));

            // 그림자 → 종이 → 역할 색 테두리 → 글
            g.translate(2, 3);
            g.setColor(new Color(0, 0, 0, 110));
            g.fill(area);
            g.translate(-2, -3);
            g.setPaint(new java.awt.GradientPaint(0, (float) by, new Color(0xfaf4e8), 0, (float) (by + bh), new Color(0xe9dfcc)));
            g.fill(area);
            g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(UiStyle.mix(color, new Color(0x2a1f18), 0.25));
            g.draw(area);
            g.setColor(new Color(0x2a1f18));
            int y = (int) Math.round(by + padY + fm.getAscent());
            for (String l : lines) {
                g.drawString(l, (int) Math.round(bx + (bw - fm.stringWidth(l)) / 2.0), y);
                y += lineH;
            }
        } finally {
            g.dispose();
        }
    }

    /** 말풍선 글을 폭에 맞춰 줄바꿈 (띄어쓰기에서 먼저 끊고, 한 낱말이 너무 길면 글자 단위로. 넘치면 마지막 줄 끝을 …) */
    static List<String> wrapBubble(String text, FontMetrics fm, int maxW, int maxLines) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            String cand = line.length() == 0 ? word : line + " " + word;
            if (fm.stringWidth(cand) <= maxW) {
                line.setLength(0);
                line.append(cand);
                continue;
            }
            if (line.length() > 0) {
                out.add(line.toString());
                line.setLength(0);
            }
            for (int i = 0; i < word.length(); i++) { // 낱말 하나가 줄보다 길면 글자 단위로
                char c = word.charAt(i);
                if (line.length() > 0 && fm.stringWidth(line.toString() + c) > maxW) {
                    out.add(line.toString());
                    line.setLength(0);
                }
                line.append(c);
            }
        }
        if (line.length() > 0) out.add(line.toString());
        if (out.size() > maxLines) {
            List<String> cut = new ArrayList<>(out.subList(0, maxLines));
            String last = cut.get(maxLines - 1);
            while (!last.isEmpty() && fm.stringWidth(last + "…") > maxW) last = last.substring(0, last.length() - 1);
            cut.set(maxLines - 1, last + "…");
            return cut;
        }
        return out;
    }

    /** 망치 내밀어 끌어올리기 상태 (서버 HELP_STATE). 알림 글도 여기서 띄운다 */
    public void setHelpState(boolean meHelper, boolean meTarget, String state, String reason) {
        String other = opponent != null ? opponent.nickname() : "상대";
        switch (state) {
            case mommy.common.Protocol.HELP_OFFER -> {
                helpState = state;
                helpMeHelper = meHelper;
                addNotice(meHelper ? "망치를 길게 내밀었다! " + other + " 손 가까이 망치 머리를 대 줘  ([E] 거두기)"
                        : other + "이(가) 망치를 내밀었다! 망치 머리에 손이 닿으면 [F]로 잡아", false);
            }
            case mommy.common.Protocol.HELP_HOLD -> {
                helpState = state;
                helpMeHelper = meHelper;
                sound.playGame("btn_press", 0.7); // 탁 잡는 소리
                addNotice(meHelper ? other + "이(가) 망치를 잡았다! 마우스로 망치를 들어 끌어올려  ([E] 놓기)"
                        : "망치를 잡았다! 매달려 올라간다  ([F] 놓기)", false);
            }
            default -> {
                boolean was = helpState != null;
                helpState = null;
                if (was && reason != null && !reason.isBlank()) addNotice("끌어올리기 끝 — " + reason, false);
            }
        }
        repaint();
    }

    public void showHelpRequest(String fromNickname) {
        helpFrom = fromNickname != null ? fromNickname : "상대";
        helpShownAt = clock.getAsLong();
        acceptButton.setVisible(true);
        doLayout();
        repaint();
    }

    public void showThreat(String kind, double x, double y, int durationMs) {
        threat = new ThreatEffect(kind, x, y, clock.getAsLong(), durationMs);
        sound.play(Sfx.MOMMY);
        syncHeartbeat();
        repaint();
    }

    public void showClear(long elapsedMs) {
        clearElapsedMs = elapsedMs;
        clearShownAt = clock.getAsLong();
        threat = null;
        chase.clear();
        mash.clear();
        scare.clear();
        hideHelp();
        syncHeartbeat(); // 정상 화면이라 배경음악도 끈다
        sound.play(Sfx.CLEAR);
        repaint();
    }

    boolean isActive() {
        return active;
    }

    boolean isChatOpen() {
        return chatField.isVisible();
    }

    boolean isHelpShown() {
        return helpFrom != null;
    }

    /** 테스트용 시계 */
    /** 테스트 모드 켜기: 불을 환하게 켠 채로 시작하고, F7 로 불을 켜고 끌 수 있다 */
    public void setTestMode(boolean on) {
        testMode = on;
        bright = on;
        repaint();
    }

    boolean isBright() {
        return bright;
    }

    void setClock(LongSupplier clock) {
        this.clock = clock;
    }

    /** 마우스 자리 (링 커서). 마우스 리스너와 테스트가 부른다 */
    void pointerMoved(double x, double y) {
        pointerInside = true;
        pointerX = x;
        pointerY = y;
    }

    /** 시스템 커서 대신 쓸 투명 커서 (화면이 없는 테스트 환경에서는 기본 커서) */
    private static Cursor blankCursor() {
        if (GraphicsEnvironment.isHeadless()) return Cursor.getDefaultCursor();
        try {
            BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            return Toolkit.getDefaultToolkit().createCustomCursor(img, new Point(0, 0), "mommy-blank");
        } catch (RuntimeException e) {
            return Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR);
        }
    }

    // ==================================================================
    // 키 입력 (SwingClientUi 의 KeyEventDispatcher 가 부름)
    // ==================================================================

    /** 키 하나 처리. 이 화면이 쓴 키면 true (다른 부품으로 안 넘김) */
    boolean handleKey(KeyEvent e) {
        if (!active) return false;
        int code = e.getKeyCode();
        if (e.getID() == KeyEvent.KEY_RELEASED) {
            heldKeys.remove(code);
            releasedWhen.put(code, e.getWhen());
            if (code == KeyEvent.VK_TAB) { // Tab 을 떼면 상대 화면이 들어간다
                spectateHeld = false;
                repaint();
                return true;
            }
            return false;
        }
        if (e.getID() != KeyEvent.KEY_PRESSED) return false;
        long now = clock.getAsLong();
        if (isChatOpen()) {
            // 채팅 입력 중에는 글자를 입력칸에 그대로 보낸다 (Esc 만 닫기)
            if (code == KeyEvent.VK_ESCAPE) {
                closeChat();
                return true;
            }
            return false;
        }
        if (code == KeyEvent.VK_TAB) { // 누르고 있는 동안만 오른쪽에 상대 화면
            spectateHeld = true;
            heldKeys.add(code);
            repaint();
            return true;
        }
        boolean repeat = !heldKeys.add(code); // 꾹 누르고 있을 때 반복되는 입력은 한 번만
        if (!repeat && e.getWhen() > 0) {
            // 리눅스(X11) 자동 반복은 KEY_RELEASED 와 KEY_PRESSED 가 같은 시각으로 붙어 온다 → 반복으로 본다
            Long rel = releasedWhen.get(code);
            if (rel != null && e.getWhen() - rel >= 0 && e.getWhen() - rel <= 1) repeat = true;
        }
        if (race != null && code == KeyEvent.VK_R) { // 경쟁: 맨 아래에서 다시
            if (!repeat) actions.restartRace();
            return true;
        }
        if (race != null && code == KeyEvent.VK_G) { // 경쟁: 방장이 판 시작
            if (!repeat) actions.startRaceMatch();
            return true;
        }
        if (code == KeyEvent.VK_SPACE) {
            // 연타: 눌렀다 뗄 때마다 한 번만 (보낼지는 컨트롤러가 연타 중인지 보고 정한다)
            boolean mashing = mash.accepting(now);
            if (!repeat) {
                actions.mash();
                if (mashing) {
                    mash.pressed(now);
                    sound.playGame("hit", 0.3);
                }
            }
            if (mashing) return true;
            if (!repeat && game != null) game.keyPressed(code); // 연타 중이 아니면 예전처럼 게임으로 (미리보기 점프 등)
            return false;
        }
        if (code == KeyEvent.VK_E) {
            // 12주차 후반: 망치를 길게 내밀기 / 거두기 / (누가 매달려 있으면) 놓기. 알림은 서버 HELP_STATE 가 오면
            if (!repeat) actions.requestHelp();
            return true;
        }
        if (code == KeyEvent.VK_F && isSummitActive()) {
            if (!repeat) actions.summitKey(); // 대개편: 정상에서는 큰 망치 줍기·내려놓기
            return true;
        }
        if (code == KeyEvent.VK_F && helpState != null && !helpMeHelper) {
            if (!repeat) actions.acceptHelp(); // 상대가 내민 망치 잡기 / 놓기
            return true;
        }
        if (code == KeyEvent.VK_F && helpFrom != null) {
            if (!repeat) acceptHelp();
            return true;
        }
        if (code == KeyEvent.VK_1 || code == KeyEvent.VK_NUMPAD1) {
            if (!repeat) actions.sendChat("여기!");
            return true;
        }
        if (code == KeyEvent.VK_2 || code == KeyEvent.VK_NUMPAD2) {
            if (!repeat) actions.sendChat("기다려!");
            return true;
        }
        if (code == KeyEvent.VK_ENTER) {
            if (!mash.accepting(now)) openChat(); // 연타 중에는 채팅을 열지 않는다 (스페이스가 입력칸으로 가지 않게)
            return true;
        }
        if (code == KeyEvent.VK_M) {
            if (!repeat) {
                boolean muted = sound.toggleMute();
                addNotice(muted ? "소리를 껐다" : "소리를 켰다", false);
            }
            return true;
        }
        if (testMode && code == KeyEvent.VK_F7) {
            if (!repeat) {
                bright = !bright;
                addNotice(bright ? "불을 켰다 (F7)" : "불을 껐다 (F7)", false);
            }
            return true;
        }
        if (!repeat && game != null) game.keyPressed(code); // F9 디버그 순간이동 등
        return false;
    }

    private void acceptHelp() {
        if (helpFrom == null) return;
        actions.acceptHelp();
        hideHelp();
    }

    private void hideHelp() {
        helpFrom = null;
        helpState = null;
        acceptButton.setVisible(false);
    }

    private void openChat() {
        chatField.setText("");
        chatField.setVisible(true);
        doLayout();
        chatField.requestFocusInWindow();
        repaint();
    }

    private void closeChat() {
        if (!chatField.isVisible()) return;
        chatField.setVisible(false);
        requestFocusInWindow();
        repaint();
    }

    private void sendChatFromField() {
        String text = chatField.getText().trim();
        if (!text.isEmpty()) {
            if (text.length() > GameConfig.CHAT_MAX) text = text.substring(0, GameConfig.CHAT_MAX);
            actions.sendChat(text);
        }
        closeChat();
    }

    @Override
    public void doLayout() {
        int w = getWidth(), h = getHeight();
        acceptButton.setBounds(helpBoxX() + (HELP_W - 190) / 2, helpBoxY() + 68, 190, 40);
        int fw = Math.min(460, w - 32);
        chatField.setBounds(16, h - HudPainter.BOTTOM_BAR_H - 46, fw, 36);
    }

    // 손 내밀기 상자: 오른쪽 아래 (가운데의 내 캐릭터와 위쪽의 상대를 가리지 않게)
    private static final int HELP_W = 420, HELP_H = 120;

    private int helpBoxX() {
        return Math.max(16, getWidth() - 60 - HELP_W);
    }

    private int helpBoxY() {
        return Math.max(HudPainter.TOP_BAR_H + 10, getHeight() - HudPainter.BOTTOM_BAR_H - 20 - HELP_H);
    }

    // ==================================================================
    // 매 프레임 (33ms 타이머)
    // ==================================================================

    private void onFrame() {
        long now = clock.getAsLong();
        if (game != null) {
            int r = game.getReachedCheckpoint();
            if (r > lastReached) {
                lastReached = r;
                sound.play(Sfx.CHIME);
            }
        }
        if (threat != null && !threat.isActive(now)) threat = null;
        syncHeartbeat();
        if (helpFrom != null && now - helpShownAt > GameConfig.HELP_TIMEOUT_MS) hideHelp();
        // 게임 루프가 초당 60번 repaint 하고 있으면 겹쳐 그리지 않는다 (EDT 를 비워 둬야 마우스가 밀리지 않음)
        if (System.nanoTime() - lastPaintNanos > 30_000_000L) repaint();
    }

    private void resetStats(long now) {
        bestY = Double.NaN;
        lastRiseAt = now;
        pausedAt = -1;
        lastReached = 0;
    }

    /** 내 최고 높이가 올랐는지 보고 정체 시간 기준을 갱신 */
    private void updateStall(PlayerState me, long now) {
        if (me == null) return;
        if (Double.isNaN(bestY)) {
            bestY = me.y();
            lastRiseAt = now;
        } else if (me.y() > bestY + RISE_EPS) {
            bestY = me.y();
            lastRiseAt = now;
        }
    }

    // ==================================================================
    // 그리기
    // ==================================================================

    @Override
    protected void paintComponent(Graphics g0) {
        lastPaintNanos = System.nanoTime();
        long perfStart = PERF_LOG ? System.nanoTime() : 0;
        try {
            paintFrame(g0);
        } finally {
            if (PERF_LOG) perfSample(perfStart);
        }
    }

    /** 개발용: 그리기 한 번의 시간과 직전 그리기와의 간격을 모아 5초마다 찍는다 */
    private void perfSample(long start) {
        long end = System.nanoTime();
        double paintMs = (end - start) / 1e6;
        if (perfSince < 0) perfSince = end;
        if (perfLastPaint > 0) {
            double gap = (start - perfLastPaint) / 1e6;
            perfGapMax = Math.max(perfGapMax, gap);
            if (gap > 40) perfSlow++;
        }
        perfLastPaint = start;
        perfFrames++;
        perfPaintSum += paintMs;
        perfPaintMax = Math.max(perfPaintMax, paintMs);
        if (end - perfSince > 5_000_000_000L) {
            System.err.printf(java.util.Locale.ROOT, "[perf] %.1f fps, 그리기 평균 %.1f ms 최대 %.1f ms, 간격 최대 %.0f ms, 40ms 넘은 간격 %d번%n",
                    perfFrames / ((end - perfSince) / 1e9), perfPaintSum / perfFrames, perfPaintMax, perfGapMax, perfSlow);
            StringBuilder sb = new StringBuilder("[perf] 단계 평균 ms:");
            for (int i = 0; i < PERF_PHASES.length; i++) {
                sb.append(String.format(java.util.Locale.ROOT, " %s %.1f", PERF_PHASES[i], perfPhaseMs[i] / perfFrames));
                perfPhaseMs[i] = 0;
            }
            System.err.println(sb);
            perfSince = end;
            perfFrames = perfSlow = 0;
            perfPaintSum = perfPaintMax = perfGapMax = 0;
        }
    }

    private void paintFrame(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            int w = getWidth(), h = getHeight();
            long now = clock.getAsLong();
            double ds = g.getTransform().getScaleX();
            if (LOW_RES_WORLD && w > 0 && h > 0) {
                // 세상(배경·지형·캐릭터·어둠)은 1배 그림(메모리)에 먼저 그려 한 번에 붙이고, 글자·HUD 만 화면에 바로 그린다.
                //  - 레티나(2배) 화면: 2배로 다 그리면 칠할 픽셀이 4배라 한 장에 50 ms 넘게 걸려 끊겼다. 1배면 약 1/4.
                //  - 1배 화면도: 화면에 바로 그리면 반투명 도형마다 화면 쪽으로 보내느라 한 장에 21~28 ms(초당 30장 남짓)였는데,
                //    메모리 그림에 그려 붙이면 약 6 ms 로 초당 60장이 꾸준히 나온다(-Dmommy.perf=true 로 잼, 2026-12-09).
                if (worldBuf == null || worldBuf.getWidth() != w || worldBuf.getHeight() != h) {
                    worldBuf = g.getDeviceConfiguration().createCompatibleImage(w, h, Transparency.OPAQUE);
                }
                Graphics2D bg = worldBuf.createGraphics();
                try {
                    render(bg, w, h, now, true, false);
                } finally {
                    bg.dispose();
                }
                // 정수 배율(2배)이면 가장 가까운 픽셀로 늘린다: 1배 화면과 똑같이 보이고, 부드럽게(BILINEAR) 늘리면
                // 매 프레임 바뀌는 그림이라 Java2D 가 소프트웨어로 늘려서 30 ms 넘게 걸렸다.
                boolean integral = Math.abs(ds - Math.rint(ds)) < 1e-6;
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, integral
                        ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                perfMark(-1);
                g.drawImage(worldBuf, 0, 0, w, h, null);
                perfMark(6);
                render(g, w, h, now, false, true);
                perfMark(7);
            } else {
                render(g, w, h, now);
            }
        } finally {
            g.dispose();
        }
    }

    /** 등반 화면 한 장 (테스트에서도 이 메서드로 BufferedImage 에 그린다) */
    void render(Graphics2D g, int w, int h, long now) {
        render(g, w, h, now, true, true);
    }

    /**
     * 등반 화면 그리기. world = 세상(1~7: 배경·장식·지형·캐릭터·어둠·이름표·위협), hud = 8~11(위·아래 띠, 알림, 채팅, 연타·게임오버, 커서).
     * 레티나 화면에서는 세상을 1배 그림에, HUD 를 화면에 따로 그린다(paintComponent).
     */
    void render(Graphics2D g, int w, int h, long now, boolean world, boolean hud) {
        UiStyle.smooth(g);
        MapData map = game != null ? game.getMap() : null;
        CameraView cam = game != null ? game.getCamera() : null;
        PlayerState me = game != null ? game.getLocalState() : null;
        PlayerState opp = opponent != null ? opponent.sample() : null;
        Role oppRole = opponent != null && opponent.role() != null ? opponent.role() : myRole.other();
        if (world) raceOthers = race != null ? race.others() : List.of(); // 경쟁: 이번 프레임 다른 사람들
        int reached = game != null ? game.getReachedCheckpoint() : 0;
        if (world) renderWorld(g, w, h, now, map, cam, me, opp, oppRole, reached);
        if (hud) renderHud(g, w, h, now, map, cam, me, opp, oppRole, reached);
    }

    private void renderWorld(Graphics2D g, int w, int h, long now, MapData map, CameraView cam, PlayerState me,
                             PlayerState opp, Role oppRole, int reached) {
        updateStall(me, now);

        // 애니메이션 시간: 지난 그리기부터 흐른 시간 (60Hz 면 약 1/60초, 너무 길면 0.1초로 자름)
        double dt = lastRenderAt < 0 ? 0 : Math.max(0, Math.min(0.1, (now - lastRenderAt) / 1000.0));
        lastRenderAt = now;
        // 매달림 (HELP_STATE HOLD): 매달린 사람의 두 손이 위 사람 망치 머리를 잡게 (팔이 넷으로 보이지 않게 원래 팔을 옮김)
        PlayerState holdHelper = Protocol.HELP_HOLD.equals(helpState) ? (helpMeHelper ? me : opp) : null;
        CharacterAnimator hanger = helpMeHelper ? oppAnim : myAnim;
        (hanger == myAnim ? oppAnim : myAnim).clearGrip();
        if (holdHelper != null) hanger.setGrip(holdHelper.hammerHeadX(), holdHelper.hammerHeadY());
        else hanger.clearGrip();
        // 대개편: 정상 단계 모습 (큰 망치를 든 사람, 금 간·깨진 항아리)
        mommy.client.api.SummitState sm = isSummitActive() ? summit : null;
        myAnim.setSummitLook(sm == null ? null : new SummitArt.Look(
                sm.holder() == mommy.client.api.SummitState.Holder.ME, sm.myHits(), sm.myBroken()));
        oppAnim.setSummitLook(sm == null ? null : new SummitArt.Look(
                sm.holder() == mommy.client.api.SummitState.Holder.OPPONENT, sm.oppHits(), sm.oppBroken()));
        if (me != null) myAnim.update(me, myRole, dt);
        if (opp != null) oppAnim.update(opp, oppRole, dt);
        chase.step(now);
        lastArrowAt = null;

        // 연타 화면의 흔들림: 세상(1~7)만 옮기고 HUD 는 그대로
        AffineTransform unshaken = g.getTransform();
        Point2D.Double shake = scare.active(now) ? scare.shake(now) : mash.shake(now);
        if (shake.x != 0 || shake.y != 0) g.translate(shake.x, shake.y);
        // 화면 밖 화살표·인형 경고가 알림 토스트에 가리지 않도록 토스트 자리를 먼저 잰다
        List<Rectangle2D> toastBoxes = ToastOverlay.toastRects(g, notices, w, HudPainter.TOP_BAR_H + 10, now);

        // 1) 배경
        perfMark(-1);
        BackdropPainter.paint(g, w, h, cam, map, now);
        perfMark(0);

        if (cam != null) {
            // 2) 장식 → 지형 (모양만 월드→화면으로 바꿔 화면 좌표로 칠함) → 나머지는 월드 좌표로 그리기
            AffineTransform screen = g.getTransform();
            g.transform(cam.worldToScreen(w, h));
            DecorPainter.paint(g, map, cam, w, h, now, USE_TILES); // 조각을 쓰면 움직이는 장식만
            g.setTransform(screen);
            if (USE_TILES) worldTiles.paint(g, map, cam, w, h); // 지형 + 움직이지 않는 장식 (미리 그린 조각)
            else TerrainPainter.paintTerrain(g, map, cam, w, h);
            perfMark(1);
            g.transform(cam.worldToScreen(w, h));
            devices.paint(g, map, game, me, opp, TerrainPainter.viewRect(cam, w, h, 1.0), now);
            TerrainPainter.paintCheckpoints(g, map, reached, now);
            if (sm != null) paintSummitGround(g, sm, me, opp, now); // 대개편: 바닥의 큰 망치·깨진 옹기 조각
            if (opp != null) CharacterPainter.paint(g, oppAnim, 0.88f);
            if (race != null) raceOverlay.paintOthers(g, raceOthers, dt);
            if (me != null) CharacterPainter.paint(g, myAnim, 1f);
            if (sm != null) {
                if (me != null) SummitArt.paintHitPuff(g, me.x(), me.y(), now - sm.myHitAt());
                if (opp != null) SummitArt.paintHitPuff(g, opp.x(), opp.y(), now - sm.oppHitAt());
            }
            g.setTransform(screen);

            perfMark(2);
            // 3) 내 등불의 따뜻한 빛 (반지름은 m → px)
            double ppm = cam.pixelsPerMeter();
            float flicker = (float) (1 + 0.025 * Math.sin(now / 130.0) + 0.015 * Math.sin(now / 47.0));
            double myR = Math.max(120, LIGHT_RADIUS_M * ppm) * flicker; // 너무 작은 창에서도 최소 120px
            Point2D.Double mp = me != null ? cam.toScreen(me.x(), me.y() + 0.1, w, h) : new Point2D.Double(w / 2.0, h / 2.0);
            if (me != null) {
                g.setPaint(new RadialGradientPaint(mp, (float) myR, new float[]{0f, 1f},
                        new Color[]{new Color(255, 196, 130, 34), new Color(255, 196, 130, 0)}));
                g.fill(new Ellipse2D.Double(mp.x - myR, mp.y - myR, myR * 2, myR * 2));
            }
            // 쫓아오는 인형 몸 (어둠에 덮여 빛 안에서만 보이고, 눈은 어둠 위에 다시 그린다)
            chase.paintBodies(g, cam, w, h, now);
            // 망치 내밀어 끌어올리기: 망치 머리 빛·잡는 원·매달린 팔
            if (helpState != null) {
                PlayerState helper = helpMeHelper ? me : opp, target = helpMeHelper ? opp : me;
                HelpGrabArt.paint(g, cam, w, h, helpState, helper, target, helpMeHelper ? oppRole : myRole, now);
            }

            // 4) 어둠
            List<DarknessPainter.Light> lights = new ArrayList<>(TerrainPainter.lanternLights(map, cam, w, h, reached, now));
            lights.addAll(DecorPainter.lights(map, cam, w, h, now));
            lights.addAll(chase.lights(cam, w, h, now)); // 인형 실루엣이 어렴풋이 보이게
            if (helpState != null) { // 내민 망치 머리가 어둠 속에서도 보이게
                PlayerState helper = helpMeHelper ? me : opp;
                if (helper != null) {
                    Point2D.Double hp = cam.toScreen(helper.hammerHeadX(), helper.hammerHeadY(), w, h);
                    lights.add(DarknessPainter.Light.meters(hp.x, hp.y, 1.6, ppm, 0.75f));
                }
            }
            if (sm != null && sm.holder() == mommy.client.api.SummitState.Holder.GROUND) { // 바닥의 큰 망치가 어둠 속에서도 보이게
                Point2D.Double hp = cam.toScreen(sm.hammerX(), sm.hammerY() + 0.3, w, h);
                lights.add(DarknessPainter.Light.meters(hp.x, hp.y, 1.6, ppm, 0.7f));
            }
            if (me != null) lights.add(new DarknessPainter.Light(mp.x, mp.y, myR, 1f));
            Point2D.Double op = opp != null ? cam.toScreen(opp.x(), opp.y() + 0.1, w, h) : null;
            if (op != null) lights.add(DarknessPainter.Light.meters(op.x, op.y, OPP_LIGHT_RADIUS_M, ppm, 0.55f));
            if (race != null) raceOverlay.addLights(lights, raceOthers, cam, w, h);
            float dark = DARKNESS * (1 - DAWN_LIFT * (float) BackdropPainter.outsideAmount(cam, map));
            if (race != null) dark *= RACE_DARKNESS; // 경쟁: 공포보다 길 찾기가 중요해서 조금 밝게
            if (clearElapsedMs >= 0) dark *= (float) (1 - 0.65 * Math.min(1, (now - clearShownAt) / 2500.0)); // 동이 트듯 밝아짐
            if (bright) dark = 0f; // 테스트 모드: 불을 환하게 (맵 전체 확인용)
            perfMark(3);
            darkness.paint(g, w, h, lights, dark);
            perfMark(4);

            // 5) 어둠 위: 장치 표시등·연결선 빛, 인형 눈·표·화면 밖 경고·붉은 맥동·박사 안경
            devices.paintLamps(g, cam, w, h, now);
            chase.paintOverDark(g, cam, w, h, now, me, opp, toastBoxes);

            // 6) 글자들(이름표·체크포인트 이름·화면 밖 화살표)과 말풍선은 HUD 쪽에서 그린다 (레티나에서도 또렷하게)
            lastToastBoxes = toastBoxes;

            // 7) 인형 위협
            if (threat != null) threat.paint(g, cam, w, h, now);
            perfMark(5);
        } else {
            g.setColor(new Color(3, 2, 8));
            g.fillRect(0, 0, w, h);
            g.setFont(UiFonts.plain(18));
            g.setColor(UiStyle.TEXT_DIM);
            String s = "등반 준비 중…";
            g.drawString(s, (w - g.getFontMetrics().stringWidth(s)) / 2, h / 2);
        }
        g.setTransform(unshaken);
    }

    private void renderHud(Graphics2D g, int w, int h, long now, MapData map, CameraView cam, PlayerState me,
                           PlayerState opp, Role oppRole, int reached) {
        // 6) 글자들 (변환 없이 화면 좌표로) + 말풍선
        if (cam != null) {
            TerrainPainter.paintCheckpointLabels(g, map, cam, w, h, reached);
            boolean oppOnScreen = false;
            if (opp != null) {
                Point2D.Double op = cam.toScreen(opp.x(), opp.y() + 0.1, w, h);
                String oppName = (opponent != null ? opponent.nickname() : "상대") + " (" + oppRole.label() + ")";
                if (op.x < 0 || op.x > w || op.y < HudPainter.TOP_BAR_H || op.y > h - HudPainter.BOTTOM_BAR_H) {
                    paintOffscreenArrow(g, w, h, op, oppName, UiStyle.roleColor(oppRole), me != null ? opp.y() - me.y() : 0, lastToastBoxes);
                } else {
                    CharacterPainter.paintNameTag(g, cam, w, h, opp, oppName, UiStyle.roleColor(oppRole), 0.95f);
                    oppOnScreen = true;
                }
            }
            if (race != null) RaceOverlay.paintHazards(g, game.hazards(), cam, w, h, now);
            if (race != null) raceOverlay.paintNameTags(g, raceOthers, cam, w, h, now);
            if (me != null) CharacterPainter.paintNameTag(g, cam, w, h, me, "나", UiStyle.roleColor(myRole), 0.75f);
            if (oppOnScreen) paintBubble(g, cam, w, h, opp, oppBubble, UiStyle.roleColor(oppRole), now);
            if (me != null) paintBubble(g, cam, w, h, me, myBubble, UiStyle.roleColor(myRole), now);
        }

        // 망치 내밀어 끌어올리기 글자 (잡아! / [F] 잡기 / [F] 놓기 …)
        if (helpState != null && cam != null) {
            PlayerState helper = helpMeHelper ? me : opp, target = helpMeHelper ? opp : me;
            HelpGrabArt.paintLabels(g, cam, w, h, helpState, helper, target, helpMeHelper, now);
        }

        // 8) HUD
        double base = map != null ? map.spawnY() : 0;
        double summitY = summitY(map);
        double myH = me != null ? me.y() - base : Double.NaN;
        double oppH = opp != null ? opp.y() - base : Double.NaN;
        long stall = (pausedAt >= 0 ? pausedAt : now) - lastRiseAt;
        if (clearElapsedMs >= 0 || (game != null && game.isAtSummit())) stall = 0;
        if (race != null) RaceOverlay.paintTopBar(g, w, race, myH, me != null ? race.map().points(me.y()) : 0,
                sound.isMuted());
        else HudPainter.paintTopBar(g, w, myH, oppRole.label(), oppH, stall, sound.isMuted());
        double range = Math.max(1, summitY - base);
        double[] cps = new double[map != null ? map.checkpoints().size() : 0];
        for (int i = 0; i < cps.length; i++) cps[i] = (map.checkpoints().get(i).y() - base) / range;
        HudPainter.paintProgressBar(g, w, h,
                me != null ? (me.y() - base) / range : 0, UiStyle.roleColor(myRole),
                opp != null ? (opp.y() - base) / range : Double.NaN, UiStyle.roleColor(oppRole), cps, reached);
        if (race != null) {
            RaceOverlay.paintProgressDots(g, w, h, raceOthers, base, range);
            RaceOverlay.paintKeyGuide(g, w, h, race, sound.isMuted());
            RaceOverlay.paintLiveBoard(g, w, h, race, me);
        } else {
            HudPainter.paintKeyGuide(g, w, h, sound.isMuted(), mash.accepting(now), now);
        }
        if (isSummitActive()) paintSummitPrompt(g, w, h, me, now); // 대개편: 정상 안내 ([F] 큰 망치 줍기 …)
        paintSpectate(g, w, h, now, map, cam, me, opp, oppRole, reached); // Tab: 오른쪽에 상대 화면

        // 9) 알림·채팅·손 내밀기·CLEAR
        if (race != null) RaceOverlay.paintPhase(g, w, h, race, me, myRole, now); // 3·2·1, 결과판, 우승 화면
        ToastOverlay.paintToasts(g, notices, w, HudPainter.TOP_BAR_H + 10, now);
        paintChatLog(g, w, h, now);
        if (helpFrom != null) paintHelpBox(g, w, now);
        if (clearElapsedMs >= 0) paintClear(g, w, h, now);

        // 10) 연타 화면 → 게임오버·리스폰 안내 (맨 위)
        mash.paint(g, w, h, now);
        scare.paint(g, w, h, now); // 붙잡힌 순간 점프스케어 (맨 위)
        gameOver.paint(g, w, h, now);

        // 테스트 모드 표시
        if (testMode) {
            g.setFont(UiFonts.bold(13));
            String t = "테스트 모드 · " + (bright ? "불 켬" : "불 끔") + " (F7) · F9 다음 체크포인트 · T 장치 켜기 · 정상에서 F 큰 망치 · R 다시";
            int tw = g.getFontMetrics().stringWidth(t);
            g.setColor(new Color(0, 0, 0, 150));
            g.fillRoundRect(w - tw - 28, HudPainter.TOP_BAR_H + 8, tw + 16, 24, 10, 10);
            g.setColor(new Color(255, 214, 120));
            g.drawString(t, w - tw - 20, HudPainter.TOP_BAR_H + 25);
        }

        // 11) 링 커서 (채팅 입력 중에는 글자 커서를 쓰므로 숨김)
        if (pointerInside && cam != null && !isChatOpen()) HudPainter.paintAimRing(g, pointerX, pointerY, now);
    }

    // ==================================================================
    // Tab 관전: 상대 화면
    // ==================================================================

    /**
     * Tab 을 누르고 있는 동안 화면 오른쪽에서 상대 화면(상대를 가운데 둔 작은 세상)이 밀려 나오고, 떼면 들어간다.
     * 크기는 내 화면의 SPECTATE_SCALE 배, 같은 가로세로 비율이고 1 m 당 픽셀도 같은 비율로 줄여서
     * 상대가 보고 있는 넓이를 그대로 줄여 보여 준다. 세상은 따로 1배 그림에 그려 붙인다(지형 조각·어둠도 따로).
     */
    private void paintSpectate(Graphics2D g, int w, int h, long now, MapData map, CameraView cam, PlayerState me,
                               PlayerState opp, Role oppRole, int reached) {
        double dt = spectateStepAt < 0 ? 0 : Math.max(0, now - spectateStepAt);
        spectateStepAt = now;
        double target = spectateHeld && active ? 1 : 0;
        double stepK = dt / SPECTATE_SLIDE_MS;
        spectateShown = target > spectateShown ? Math.min(target, spectateShown + stepK) : Math.max(target, spectateShown - stepK);
        if (spectateShown <= 0.001 || w < 200 || h < 200) return;
        if (spectateShown < 1) repaint(); // 밀려 나오는 동안 계속 다시 그린다
        if (race != null) { // 경쟁: Tab = 순위표
            RaceOverlay.paintScoreboard(g, w, h, race, myNickname, me, 1 - Math.pow(1 - spectateShown, 3));
            return;
        }

        int pw = (int) Math.round(w * SPECTATE_SCALE), ph = (int) Math.round(h * SPECTATE_SCALE);
        double ease = 1 - Math.pow(1 - spectateShown, 3);
        int margin = 14;
        int px = (int) Math.round(w - (pw + margin) * ease);
        int py = Math.max(HudPainter.TOP_BAR_H + 50, (h - ph) / 2 - 10);

        if (spectateBuf == null || spectateBuf.getWidth() != pw || spectateBuf.getHeight() != ph) {
            spectateBuf = g.getDeviceConfiguration().createCompatibleImage(pw, ph, Transparency.OPAQUE);
        }
        Graphics2D sg = spectateBuf.createGraphics();
        try {
            UiStyle.smooth(sg);
            renderSpectateWorld(sg, pw, ph, now, map, cam, me, opp, reached);
        } finally {
            sg.dispose();
        }

        Color edge = UiStyle.roleColor(oppRole);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(new Color(0, 0, 0, 150));
            g2.fillRoundRect(px - 6, py - 30, pw + 12, ph + 36, 16, 16);
            java.awt.Shape clip = new java.awt.geom.RoundRectangle2D.Double(px, py, pw, ph, 10, 10);
            g2.clip(clip);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(spectateBuf, px, py, null);
            g2.setClip(null);
            g2.setStroke(new java.awt.BasicStroke(2.5f));
            g2.setColor(UiStyle.alpha(edge, 0.9));
            g2.draw(clip);
            String name = opponent != null ? opponent.nickname() : "상대";
            g2.setFont(UiFonts.bold(14));
            g2.setColor(edge);
            g2.drawString(name + " 화면", px + 4, py - 10);
            g2.setFont(UiFonts.plain(12));
            g2.setColor(UiStyle.TEXT_DIM);
            String hint = opp == null ? "상대 위치를 아직 몰라요" : "[Tab] 떼면 닫힘";
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(hint, px + pw - fm.stringWidth(hint) - 4, py - 10);
        } finally {
            g2.dispose();
        }
    }

    /** 상대 화면 속 세상: 배경 → 지형 → 장치·체크포인트·캐릭터 → 인형 → 어둠(상대 등불이 밝음) → 장치 불빛 */
    private void renderSpectateWorld(Graphics2D g, int pw, int ph, long now, MapData map, CameraView myCam,
                                     PlayerState me, PlayerState opp, int reached) {
        if (map == null || myCam == null || opp == null) {
            g.setColor(new Color(3, 2, 8));
            g.fillRect(0, 0, pw, ph);
            return;
        }
        double ppm = myCam.pixelsPerMeter() * SPECTATE_SCALE;
        // 상대 카메라 = 상대를 가운데 (내 카메라처럼 몸보다 조금 위를 본다)
        CameraView cam = new CameraView(opp.x(), opp.y() + (myCam.centerY() - (me != null ? me.y() : myCam.centerY())), ppm);
        BackdropPainter.paint(g, pw, ph, cam, map, now);
        AffineTransform screen = g.getTransform();
        if (USE_TILES) spectateTiles.paint(g, map, cam, pw, ph);
        else TerrainPainter.paintTerrain(g, map, cam, pw, ph);
        g.transform(cam.worldToScreen(pw, ph));
        devices.paint(g, map, game, me, opp, TerrainPainter.viewRect(cam, pw, ph, 1.0), now);
        TerrainPainter.paintCheckpoints(g, map, reached, now);
        mommy.client.api.SummitState sm = isSummitActive() ? summit : null;
        if (sm != null) paintSummitGround(g, sm, me, opp, now);
        if (me != null) CharacterPainter.paint(g, myAnim, 0.88f);
        CharacterPainter.paint(g, oppAnim, 1f);
        g.setTransform(screen);
        chase.paintBodies(g, cam, pw, ph, now);
        if (helpState != null) {
            PlayerState helper = helpMeHelper ? me : opp, tgt = helpMeHelper ? opp : me;
            HelpGrabArt.paint(g, cam, pw, ph, helpState, helper, tgt, helpMeHelper ? oppRole() : myRole, now);
        }
        // 어둠: 상대 등불이 밝고, 내 등불은 약하게
        List<DarknessPainter.Light> lights = new ArrayList<>(TerrainPainter.lanternLights(map, cam, pw, ph, reached, now));
        lights.addAll(DecorPainter.lights(map, cam, pw, ph, now));
        lights.addAll(chase.lights(cam, pw, ph, now));
        Point2D.Double op = cam.toScreen(opp.x(), opp.y() + 0.1, pw, ph);
        lights.add(new DarknessPainter.Light(op.x, op.y, Math.max(50, LIGHT_RADIUS_M * ppm), 1f));
        if (me != null) {
            Point2D.Double mp = cam.toScreen(me.x(), me.y() + 0.1, pw, ph);
            lights.add(DarknessPainter.Light.meters(mp.x, mp.y, OPP_LIGHT_RADIUS_M, ppm, 0.55f));
        }
        float dark = DARKNESS * (1 - DAWN_LIFT * (float) BackdropPainter.outsideAmount(cam, map));
        if (clearElapsedMs >= 0) dark *= (float) (1 - 0.65 * Math.min(1, (now - clearShownAt) / 2500.0));
        if (bright) dark = 0f;
        spectateDark.paint(g, pw, ph, lights, dark);
        devices.paintLamps(g, cam, pw, ph, now);
    }

    /** 테스트용: 상대 화면이 나와 있는 정도 (0 ~ 1) */
    double spectateShown() {
        return spectateShown;
    }

    /** 테스트용: Tab 을 누르고 있는지 */
    boolean isSpectateHeld() {
        return spectateHeld;
    }

    // ==================================================================
    // 대개편: 정상의 큰 망치 (흐름 팀)
    // ==================================================================

    /** 바닥에 놓인 큰 망치(가까우면 금빛 맥동)와 깨진 사람 둘레의 옹기 조각 (월드 좌표) */
    private void paintSummitGround(Graphics2D g, mommy.client.api.SummitState sm, PlayerState me, PlayerState opp, long now) {
        if (sm.myBroken() && me != null) {
            SummitArt.paintShards(g, me.x(), SummitArt.groundOf(me.y()), 11, sm.myBrokenAt() < 0 ? 9999 : now - sm.myBrokenAt());
        }
        if (sm.oppBroken() && opp != null) {
            SummitArt.paintShards(g, opp.x(), SummitArt.groundOf(opp.y()), 23, sm.oppBrokenAt() < 0 ? 9999 : now - sm.oppBrokenAt());
        }
        if (sm.holder() == mommy.client.api.SummitState.Holder.GROUND) {
            boolean canPick = !sm.myBroken() && sm.nearHammer(me);
            SummitArt.paintGroundHammer(g, sm.hammerX(), sm.hammerY(), now, canPick ? 1 : 0.35);
        }
    }

    /** 화면 아래 가운데: 지금 할 일 한 줄 + 두 사람 항아리 금 (●●○○○) */
    private void paintSummitPrompt(Graphics2D g, int w, int h, PlayerState me, long now) {
        mommy.client.api.SummitState sm = summit;
        String text = sm.prompt(me);
        if (text == null) return;
        boolean action = text.startsWith("[F]") || text.startsWith("망치로");
        float pulse = (float) (0.5 + 0.5 * Math.sin(now / 170.0));
        // 금 표시 줄의 너비를 먼저 잰다: 내 항아리 ●●○○○   상대 ●○○○○
        g.setFont(UiFonts.plain(14));
        FontMetrics small = g.getFontMetrics();
        int n = GameConfig.POT_HITS_TO_BREAK;
        String mine = "내 항아리 ", theirs = "   " + (opponent != null ? opponent.nickname() : "상대") + " ";
        int pip = 12, gap = 4;
        int lineW = small.stringWidth(mine) + small.stringWidth(theirs) + 2 * n * (pip + gap);
        g.setFont(UiFonts.bold(22));
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(text);
        int bw = Math.max(tw, lineW) + 48, bh = 74;
        int bx = (w - bw) / 2, by = h - HudPainter.BOTTOM_BAR_H - bh - 18;
        g.setColor(new Color(10, 8, 14, 215));
        g.fillRoundRect(bx, by, bw, bh, 16, 16);
        g.setStroke(new BasicStroke(2f));
        g.setColor(action ? UiStyle.mix(UiStyle.GOLD, Color.WHITE, pulse * 0.4) : new Color(255, 255, 255, 60));
        g.drawRoundRect(bx, by, bw, bh, 16, 16);
        g.setColor(action ? UiStyle.GOLD : UiStyle.TEXT);
        g.drawString(text, (w - tw) / 2, by + 32);
        g.setFont(UiFonts.plain(14));
        fm = small;
        int x = (w - lineW) / 2, y = by + 56;
        x = paintPips(g, fm, x, y, mine, sm.myBroken() ? n : sm.myHits(), n, sm.myBroken(), UiStyle.roleColor(myRole));
        Role oppRole = opponent != null && opponent.role() != null ? opponent.role() : myRole.other();
        paintPips(g, fm, x, y, theirs, sm.oppBroken() ? n : sm.oppHits(), n, sm.oppBroken(), UiStyle.roleColor(oppRole));
    }

    /** "이름 ●●○○○" 한 묶음을 그리고 끝난 x 를 돌려준다 */
    private static int paintPips(Graphics2D g, FontMetrics fm, int x, int y, String label, int hits, int n, boolean broken,
                                 Color color) {
        g.setColor(UiStyle.TEXT_DIM);
        g.drawString(label, x, y);
        x += fm.stringWidth(label);
        int pip = 12, gap = 4;
        for (int i = 0; i < n; i++) {
            Ellipse2D e = new Ellipse2D.Double(x, y - pip + 1, pip, pip);
            if (i < hits) {
                g.setColor(broken ? UiStyle.GOLD : color);
                g.fill(e);
            }
            g.setColor(new Color(255, 255, 255, 120));
            g.draw(e);
            x += pip + gap;
        }
        return x;
    }

    private static double summitY(MapData map) {
        if (map == null) return 1;
        MapData.Checkpoint top = map.checkpoint(GameConfig.SUMMIT_INDEX);
        return top != null ? top.y() : map.height();
    }

    /**
     * 화면 밖에 있는 상대 쪽을 가리키는 화살표 + 이름 + 높이 차.
     * 상대가 위쪽에 있으면 화살표가 화면 위 가운데(체크포인트 알림 토스트 자리)에 오기 쉬워서,
     * 알림 상자(avoid)와 겹치면 그 아래로 내려 그린다. 방향은 내려간 자리에서 상대 쪽으로 다시 잰다.
     */
    private void paintOffscreenArrow(Graphics2D g, int w, int h, Point2D.Double p, String name, Color color, double dy,
                                     List<Rectangle2D> avoid) {
        double margin = 34;
        double ex = Math.max(margin, Math.min(w - margin - 30, p.x));
        double ey = Math.max(HudPainter.TOP_BAR_H + margin, Math.min(h - HudPainter.BOTTOM_BAR_H - margin, p.y));
        double bottom = h - HudPainter.BOTTOM_BAR_H - margin;
        if (avoid != null) {
            for (Rectangle2D r : avoid) {
                // 화살표 + 아래 이름표가 차지하는 자리
                if (r.intersects(ex - 90, ey - 16, 180, 56)) ey = Math.min(bottom, Math.max(ey, r.getMaxY() + 22));
            }
        }
        double ang = Math.atan2(p.y - ey, p.x - ex); // 화살표 자리에서 상대 쪽
        lastArrowAt = new Point2D.Double(ex, ey);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(ex, ey);
        g2.rotate(ang);
        Path2D tri = new Path2D.Double();
        tri.moveTo(14, 0);
        tri.lineTo(-8, -9);
        tri.lineTo(-8, 9);
        tri.closePath();
        g2.setColor(color);
        g2.fill(tri);
        g2.setColor(Color.BLACK);
        g2.setStroke(new BasicStroke(1.5f));
        g2.draw(tri);
        g2.dispose();
        String label = name + (Math.abs(dy) >= 1 ? (dy > 0 ? "  ↑" : "  ↓") + Math.round(Math.abs(dy)) + "m" : "");
        g.setFont(UiFonts.bold(13));
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(label);
        int tx = (int) Math.max(6, Math.min(w - tw - 40, ex - tw / 2.0));
        int ty = (int) (ey + (ey < h / 2.0 ? 30 : -18));
        g.setColor(new Color(0, 0, 0, 160));
        g.fillRoundRect(tx - 6, ty - fm.getAscent() - 3, tw + 12, fm.getHeight() + 4, 8, 8);
        g.setColor(color);
        g.drawString(label, tx, ty);
    }

    /** 왼쪽 아래 채팅 기록 (최근 몇 줄, 서서히 사라짐) */
    private void paintChatLog(Graphics2D g, int w, int h, long now) {
        List<FadingMessages.Entry> lines = chatLog.visible(now);
        if (lines.isEmpty()) return;
        g.setFont(UiFonts.plain(15));
        FontMetrics fm = g.getFontMetrics();
        int lineH = fm.getHeight() + 6;
        int y = h - HudPainter.BOTTOM_BAR_H - 14 - (isChatOpen() ? 46 : 0);
        for (int i = lines.size() - 1; i >= 0; i--) {
            FadingMessages.Entry e = lines.get(i);
            float a = chatLog.alpha(e, now);
            String text = e.text();
            int colon = text.indexOf(": ");
            String nick = colon >= 0 ? text.substring(0, colon + 1) : "";
            String body = colon >= 0 ? text.substring(colon + 1) : text;
            int tw = fm.stringWidth(text);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setComposite(AlphaComposite.SrcOver.derive(a));
            g2.setColor(new Color(0, 0, 0, 150));
            g2.fillRoundRect(12, y - fm.getAscent() - 3, tw + 16, fm.getHeight() + 4, 8, 8);
            if (e.kind() == FadingMessages.Kind.INFO) { // 경쟁 모드 알림 줄 (들어옴·나감·정상 도착)
                g2.setColor(UiStyle.GOLD);
                g2.drawString(text, 20, y);
                g2.dispose();
                y -= lineH;
                continue;
            }
            g2.setColor(e.kind() == FadingMessages.Kind.CHAT_ME ? UiStyle.roleColor(myRole)
                    : race != null ? UiStyle.TEXT_DIM
                    : UiStyle.roleColor(opponent != null ? opponent.role() : myRole.other()));
            g2.drawString(nick, 20, y);
            g2.setColor(UiStyle.TEXT);
            g2.drawString(body, 20 + fm.stringWidth(nick), y);
            g2.dispose();
            y -= lineH;
        }
    }

    /** 상대가 손을 내밀었을 때의 안내 상자 + 남은 시간 막대 ([손 잡기] 버튼은 진짜 버튼) */
    private void paintHelpBox(Graphics2D g, int w, long now) {
        int bw = HELP_W, bh = HELP_H, x = helpBoxX(), y = helpBoxY();
        float pulse = (float) (0.5 + 0.5 * Math.sin(now / 160.0));
        g.setColor(new Color(12, 10, 16, 225));
        g.fillRoundRect(x, y, bw, bh, 16, 16);
        g.setStroke(new BasicStroke(2f));
        g.setColor(UiStyle.mix(UiStyle.GOLD, Color.WHITE, pulse * 0.4));
        g.drawRoundRect(x, y, bw, bh, 16, 16);
        g.setFont(UiFonts.bold(18));
        FontMetrics fm = g.getFontMetrics();
        String roleName = opponent != null && opponent.role() != null ? opponent.role().label() : "상대";
        String s = helpFrom + "(" + roleName + ")이(가) 손을 내밀었다!";
        g.setColor(UiStyle.TEXT);
        g.drawString(s, x + (bw - fm.stringWidth(s)) / 2, y + 32);
        double left = 1 - (now - helpShownAt) / (double) GameConfig.HELP_TIMEOUT_MS;
        left = Math.max(0, Math.min(1, left));
        g.setColor(new Color(255, 255, 255, 40));
        g.fillRoundRect(x + 30, y + 50, bw - 60, 8, 8, 8);
        g.setColor(UiStyle.GOLD);
        g.fillRoundRect(x + 30, y + 50, (int) ((bw - 60) * left), 8, 8, 8);
    }

    /** 둘 다 정상 도착: CLEAR + 걸린 시간 */
    private void paintClear(Graphics2D g, int w, int h, long now) {
        float t = (float) Math.min(1, (now - clearShownAt) / 1200.0);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setComposite(AlphaComposite.SrcOver.derive(t));
        g2.setColor(new Color(0, 0, 0, 120));
        g2.fillRect(0, 0, w, h);
        g2.setFont(UiFonts.bold(76));
        FontMetrics fm = g2.getFontMetrics();
        String title = "CLEAR";
        int tx = (w - fm.stringWidth(title)) / 2, ty = h / 2 - 10;
        g2.setPaint(new RadialGradientPaint(new Point2D.Double(w / 2.0, ty - 25), 260f,
                new float[]{0f, 1f}, new Color[]{new Color(255, 210, 120, 90), new Color(255, 210, 120, 0)}));
        g2.fill(new Ellipse2D.Double(w / 2.0 - 260, ty - 285, 520, 520));
        g2.setColor(new Color(0, 0, 0, 180));
        g2.drawString(title, tx + 3, ty + 3);
        g2.setColor(UiStyle.GOLD);
        g2.drawString(title, tx, ty);
        g2.setFont(UiFonts.bold(22));
        fm = g2.getFontMetrics();
        String time = "걸린 시간  " + HudPainter.clock(clearElapsedMs);
        g2.setColor(UiStyle.TEXT);
        g2.drawString(time, (w - fm.stringWidth(time)) / 2, ty + 48);
        g2.setFont(UiFonts.plain(17));
        fm = g2.getFontMetrics();
        String sub = "어둠이 걷히고, 아침이 밝아 온다…";
        g2.setColor(UiStyle.TEXT_DIM);
        g2.drawString(sub, (w - fm.stringWidth(sub)) / 2, ty + 82);
        g2.dispose();
    }
}
