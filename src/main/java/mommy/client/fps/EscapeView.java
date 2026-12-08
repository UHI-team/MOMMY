package mommy.client.fps;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import javax.imageio.ImageIO;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.AmbientLight;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.PerspectiveCamera;
import javafx.scene.Scene;
import javafx.scene.SceneAntialiasing;
import javafx.scene.SpotLight;
import javafx.scene.SubScene;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import javafx.scene.transform.Rotate;

import mommy.client.ui.DoctorArt;
import mommy.client.ui.SoundManager;
import mommy.client.ui.UiFonts;
import mommy.common.Role;
import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;
import mommy.common.escape.FpsState;

/**
 * 3D 탈출 화면 (JavaFX). Swing 창 안의 JFXPanel 에 SubScene(3D) + HUD(2D) 를 겹쳐 그린다.
 *
 *   3D : 맵 메시 두 개(1층·지하, 전등 빛은 텍스처에 구움) + 출구 문 + 열쇠 + 상대 사람 + 추격자
 *        조명 = 은은한 주변광 + 내 손전등(카메라에 붙은 SpotLight) + 상대 손전등 (물체마다 실시간 조명 3개 제한 안)
 *   팔 : 오른쪽 아래 내 팔(FirstPersonArm, 카메라에 붙음, 몸 반지름 안이라 벽에 안 파묻힘) — 걸음에 출렁, 좌클릭에 휘두름, 열쇠를 들면 주먹에
 *   HUD: 십자선, 안내("E 열쇠 줍기"), 목표·열쇠 상태, 알림, 채팅, 상대 이름표·말풍선, 가장자리 어둠,
 *        오른쪽 아래 미니맵(Tab 을 누르는 동안 크게, MiniMap), 열쇠 집은 뒤 불빛 깜빡임·흔들림, 잡혔을 때 점프스케어
 *   주먹이 닿으면: 화면 살짝 흔들림 + 부스러기, 종이 상자는 잠깐 흔들림 (PunchEffects, 내 화면에서만)
 *   공포 연출: 가까운 추격자(EscapeGame.threatDistance)에 따라 심장 박동·붉은 맥박 테두리·시야 좁아짐·손전등 지직,
 *     처음 눈에 띄면 날카로운 소리(stinger), 필름 그레인, 가끔 먼 데서 쿵·속삭임·삐걱, 건물 전등이 꺼졌다 켜짐(구운 빛 맵을 잠깐 뺌).
 *     열쇠가 하나씩 나올 때마다 "…마미?"(깨어남) → "마미… 화났어"(광란, 박사) 연출.
 *   흔들림은 매끈한 잡음(여러 사인파 합)으로 — 프레임마다 난수로 튀지 않게.
 *   HUD 글자는 바뀔 때만 다시 잰다 (applyCss·autosize 를 프레임마다 하지 않음 → 끊김 줄임).
 *
 * 프레임: AnimationTimer(FX 스레드, 초당 60번) 가 EscapeGame.update → 카메라·모형·HUD 를 맞춘다.
 * Swing 쪽(EDT)에서 부르는 메서드는 모두 Platform.runLater 로 넘긴다.
 *
 * 카메라: 월드 (x, y, z) → FX (x, -y, -z). 카메라 묶음 = 이동 · Rotate(yaw, Y) · Rotate(pitch, X).
 *   (FX Rotate(a, Y) 는 앞(0,0,1)을 (sin a, 0, cos a) 로 돌리고, 월드 앞(sin yaw, 0, -cos yaw)이 FX 로 (sin yaw, 0, cos yaw) 라서 a = yaw)
 *
 * 담당: 허윤(화면)
 */
final class EscapeView {

    /** 세로 시야각 (도). 16:9 에서 가로 약 100도 */
    static final double FOV = 68;
    /** 주변광: 평소 (아주 어둡게), 광란 (붉은 기) */
    static final Color AMBIENT_CALM = Color.rgb(17, 15, 22), AMBIENT_FRENZY = Color.rgb(26, 9, 12), AMBIENT_BRIGHT = Color.rgb(170, 165, 175);

    private final JFXPanel panel;
    private EscapeGame game;
    private SoundManager sound;
    private boolean testMode;
    private volatile boolean built;
    private volatile boolean running;

    // ---- 3D ----
    private Scene scene;
    private SubScene sub;
    private Group world;
    private final Group camRig = new Group();
    private final Rotate camYaw = new Rotate(0, Rotate.Y_AXIS), camPitch = new Rotate(0, Rotate.X_AXIS);
    private final Rotate shakeRoll = new Rotate(0, Rotate.Z_AXIS);
    private PerspectiveCamera cam;
    private SpotLight torch;
    private AmbientLight ambient;
    /** 상대 몸 (3D 모델 / 둥근 대체 모형) 과 손전등 빛 */
    private mommy.client.fps.model.CharacterView avatar;
    private SpotLight avatarLight;
    private Role avatarRole;
    /** 열쇠마다 하나 (제자리에 놓인 것 / 상대 손에 든 것) */
    private final Models3D.KeyNode[] keyNodes = new Models3D.KeyNode[EscapeRules.KEY_COUNT];
    private Models3D.KeyNode heldKey;
    /** 구운 전등 빛 맵 (정전 깜빡임 때 잠깐 뺀다) */
    private final List<javafx.scene.paint.PhongMaterial> worldMats = new ArrayList<>();
    private final List<Image> worldGlow = new ArrayList<>();
    private boolean lightsOff;
    private Models3D.DoorNode door;
    private FirstPersonArm arm;
    private MiniMap miniMap;
    private final PunchEffects punchFx = new PunchEffects();
    /** 이미 처리한 내 휘두르기 (nanoTime) */
    private long seenSwing;
    /** 주먹이 닿아 화면이 흔들리기 시작한 시각 (nanoTime, 없으면 -1) */
    private long punchKickNanos = -1;
    private boolean bigMap;
    private final Map<Integer, mommy.client.fps.model.CharacterView> chaserModels = new HashMap<>();
    private final Map<Integer, String> chaserKinds = new HashMap<>();
    private final Group chaserGroup = new Group();

    // ---- HUD ----
    private Pane hud;
    private Label objective, status, prompt, nameTag, bubble, hint, help, fpsLabel, subtitle;
    private final VBox notices = new VBox(6), chatBox = new VBox(3);
    private Circle crosshair;
    private Rectangle fade, redFlash, danger, grain;
    private final javafx.scene.paint.ImagePattern[] grainFrames = new javafx.scene.paint.ImagePattern[4];
    private int grainIndex;
    private javafx.scene.layout.HBox keyIcons;
    private final Group[] keyIconNodes = new Group[EscapeRules.KEY_COUNT];
    private final int[] keyIconState = {-9, -9};
    private Rectangle staminaBack, staminaFill;
    private ImageView scareView;
    private final ArrayDeque<Timed<Label>> noticeItems = new ArrayDeque<>(), chatItems = new ArrayDeque<>();
    private String bubbleText;
    private long bubbleUntil;

    // ---- 상태 변화 감지 (소리·연출) ----
    private long lastFrame;
    private int lastKeyHolder;
    private boolean lastExitOpen;
    private long lastCaught = -1;
    private boolean frenzyMusic;
    private int lastKeysOut, lastKeysIn;
    private int lastAlarmStage;
    // ---- 공포 연출 상태 (FX 스레드) ----
    /** 매끈하게 따라가는 위험도 0~1 (가까운 추격자) */
    private double dangerK;
    private double heartPhase;
    private long nextHeartNanos;
    private long nextAmbientNanos;
    private long lastStingerNanos;
    private long blackoutUntil = -1;
    private long nextBlackoutNanos;
    private double fovNow = FOV;
    private double stingerKick;
    private long stingerNanos = -1;
    /** HUD 글자 캐시 (바뀔 때만 다시 잼) */
    private final Map<Label, String> labelText = new HashMap<>();
    private double noticesW, chatH;
    private int noticeMeasure = 3, chatMeasure = 3;
    private boolean bright;
    private boolean showDebug;
    private int frames;
    private long fpsSince;
    private double fps;
    private final Random rnd = new Random();
    private Consumer<WritableImage> pendingShot;
    private final Map<String, Image> scareImages = new HashMap<>();
    private boolean mouseCaptured;
    private MouseLook.Mode mouseMode = MouseLook.Mode.WARP;

    private record Timed<T>(T node, long until) {
    }

    EscapeView(JFXPanel panel) {
        this.panel = panel;
        Platform.setImplicitExit(false);
    }

    // ==================================================================
    // Swing(EDT) 에서 부르는 것
    // ==================================================================

    /** 게임을 붙이고 그리기 시작 */
    void start(EscapeGame g, SoundManager s, boolean test) {
        this.game = g;
        this.sound = s;
        this.testMode = test;
        g.setNoticeSink(this::addNotice);
        if (built) { // 두 번째 판부터는 이미 만든 장면을 그대로 쓴다 (다시 굽지 않음)
            Platform.runLater(this::beginRunning);
            return;
        }
        CompletableFuture<WorldMeshBuilder.Result[]> meshes = WorldAssets.prepare();
        meshes.whenComplete((r, err) -> Platform.runLater(() -> {
            if (err != null) {
                System.err.println("[3D] 맵을 만들지 못했습니다: " + err);
                return;
            }
            if (!built) build(r);
            beginRunning();
        }));
    }

    /** FX 스레드: 새 판 상태로 그리기 시작 */
    private void beginRunning() {
        lastKeyHolder = 0;
        lastExitOpen = false;
        lastCaught = -1;
        frenzyMusic = false;
        lastKeysOut = 0;
        lastKeysIn = 0;
        lastAlarmStage = 0;
        dangerK = 0;
        long n0 = System.nanoTime();
        nextHeartNanos = n0;
        nextAmbientNanos = n0 + 9_000_000_000L;
        nextBlackoutNanos = n0 + 25_000_000_000L + (long) (rnd.nextDouble() * 20e9);
        lastStingerNanos = n0;
        blackoutUntil = -1;
        stingerNanos = -1;
        setLights(true);
        door.setOpen(false);
        punchFx.clear();
        EscapeGame.Swing sw = game.lastSwing();
        seenSwing = sw != null ? sw.nanos() : 0;
        punchKickNanos = -1;
        bigMap = false;
        chaserGroup.getChildren().clear();
        chaserModels.clear();
        chaserKinds.clear();
        running = true;
        lastFrame = 0;
        timer.start();
        if (sound != null) sound.music(SoundManager.Sfx.DRONE, "escape_dread", "climb1");
    }

    void stop() {
        running = false;
        Platform.runLater(() -> {
            if (timer != null) timer.stop();
        });
    }

    boolean isReady() {
        return built && running;
    }

    void addNotice(String text) {
        Platform.runLater(() -> {
            if (!built) return;
            Label l = hudLabel(text, 18, Color.web("#f0e6d8"));
            l.setStyle("-fx-background-color: rgba(0,0,0,0.55); -fx-background-radius: 8; -fx-padding: 6 16 6 16;");
            notices.getChildren().add(l);
            noticeMeasure = 3;
            noticeItems.add(new Timed<>(l, System.nanoTime() + 4_500_000_000L));
            while (noticeItems.size() > 4) notices.getChildren().remove(noticeItems.poll().node());
        });
    }

    /** 채팅 한 줄. 상대가 말했으면 머리 위 말풍선도 */
    void addChat(String nickname, String text, boolean mine) {
        Platform.runLater(() -> {
            if (!built) return;
            Label l = hudLabel(nickname + ": " + text, 15, mine ? Color.web("#e8c170") : Color.web("#dcd6e6"));
            l.setStyle("-fx-background-color: rgba(0,0,0,0.45); -fx-background-radius: 6; -fx-padding: 3 10 3 10;");
            chatBox.getChildren().add(l);
            chatMeasure = 3;
            chatItems.add(new Timed<>(l, System.nanoTime() + 10_000_000_000L));
            while (chatItems.size() > 6) chatBox.getChildren().remove(chatItems.poll().node());
            if (!mine) {
                bubbleText = text;
                bubbleUntil = System.nanoTime() + 6_000_000_000L;
            }
        });
    }

    void setMouseState(boolean captured, MouseLook.Mode mode) {
        Platform.runLater(() -> {
            mouseCaptured = captured;
            mouseMode = mode;
        });
    }

    void toggleBright() {
        Platform.runLater(() -> bright = !bright);
    }

    void toggleDebug() {
        Platform.runLater(() -> showDebug = !showDebug);
    }

    /** Tab 을 누르는 동안 큰 지도 */
    void setBigMap(boolean on) {
        Platform.runLater(() -> bigMap = on);
    }

    /** 지금 화면을 PNG 로 (FX 스레드에서 다음 프레임 뒤). done 은 FX 스레드에서 불린다 */
    void snapshot(File file, Runnable done) {
        Platform.runLater(() -> pendingShot = img -> {
            try {
                file.getParentFile().mkdirs();
                ImageIO.write(SwingFXUtils.fromFXImage(img, null), "png", file);
                System.out.println("[3D] 화면 저장: " + file);
            } catch (Exception e) {
                System.err.println("[3D] 화면 저장 실패: " + e);
            }
            if (done != null) done.run();
        });
    }

    double fps() {
        return fps;
    }

    // ==================================================================
    // 장면 만들기 (FX 스레드, 한 번)
    // ==================================================================

    private AnimationTimer timer;

    private void build(WorldMeshBuilder.Result[] meshes) {
        world = new Group();
        for (WorldMeshBuilder.Result r : meshes) {
            MeshView mv = WorldAssets.toMeshView(r);
            if (mv.getMaterial() instanceof javafx.scene.paint.PhongMaterial pm) {
                worldMats.add(pm);
                worldGlow.add(pm.getSelfIlluminationMap());
            }
            world.getChildren().add(mv);
            r.diffuse = null; // 그림은 JavaFX 이미지로 옮겼으니 원래 배열은 놓아준다
            r.glow = null;
        }

        world.getChildren().addAll(DecorDolls.build(EscapeMap.get())); // 장식 인형 (둥근 메시, 층마다 한 덩어리)
        door = new Models3D.DoorNode(EscapeMap.DOOR_CX, EscapeMap.DOOR_CZ0, EscapeMap.DOOR_CZ1 + 1, EscapeMap.DOOR_H);
        for (int i = 0; i < keyNodes.length; i++) {
            keyNodes[i] = new Models3D.KeyNode();
            world.getChildren().add(keyNodes[i].root);
        }
        world.getChildren().addAll(door.root, chaserGroup, punchFx.root);

        cam = new PerspectiveCamera(true);
        cam.setFieldOfView(FOV);
        cam.setNearClip(0.05);
        cam.setFarClip(80);
        torch = new SpotLight(Color.rgb(255, 242, 214));
        torch.setInnerAngle(16);
        torch.setOuterAngle(30);
        torch.setFalloff(1.0);
        torch.setConstantAttenuation(0.85);
        torch.setLinearAttenuation(0.02);
        torch.setQuadraticAttenuation(0.012);
        torch.setMaxRange(30);
        torch.setTranslateX(0.14);
        torch.setTranslateY(0.12);
        heldKey = new Models3D.KeyNode();
        heldKey.held();
        heldKey.root.setTranslateX(0.22);
        heldKey.root.setTranslateY(0.17);
        heldKey.root.setTranslateZ(0.45);
        heldKey.root.setScaleX(0.6);
        heldKey.root.setScaleY(0.6);
        heldKey.root.setScaleZ(0.6);
        heldKey.root.setVisible(false);
        arm = new FirstPersonArm();
        camRig.getChildren().setAll(cam, torch, heldKey.root, arm.root);
        camRig.getTransforms().setAll(camYaw, camPitch, shakeRoll);
        ambient = new AmbientLight(AMBIENT_CALM);
        world.getChildren().addAll(camRig, ambient);

        sub = new SubScene(world, 800, 600, true, SceneAntialiasing.DISABLED);
        sub.setFill(Color.BLACK);
        sub.setCamera(cam);

        miniMap = new MiniMap(EscapeMap.get());
        buildHud();
        Pane root = new Pane(sub, hud);
        scene = new Scene(root, 800, 600, Color.BLACK);
        scene.setCursor(Cursor.NONE);
        sub.widthProperty().bind(scene.widthProperty());
        sub.heightProperty().bind(scene.heightProperty());
        hud.prefWidthProperty().bind(scene.widthProperty());
        hud.prefHeightProperty().bind(scene.heightProperty());
        panel.setScene(scene);

        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                frame();
            }
        };
        built = true;
    }

    private void buildHud() {
        hud = new Pane();
        hud.setMouseTransparent(true);
        crosshair = new Circle(2.2, Color.rgb(240, 236, 228, 0.75));
        Rectangle vignette = new Rectangle();
        vignette.widthProperty().bind(hud.widthProperty());
        vignette.heightProperty().bind(hud.heightProperty());
        vignette.setFill(new RadialGradient(0, 0, 0.5, 0.5, 0.75, true, CycleMethod.NO_CYCLE,
                new Stop(0.45, Color.TRANSPARENT), new Stop(0.8, Color.rgb(0, 0, 0, 0.45)), new Stop(1.0, Color.rgb(0, 0, 0, 0.9))));
        // 위험 테두리: 가까운 추격자에 따라 붉게 조여 오며 심장 박동에 맞춰 맥박친다
        danger = new Rectangle();
        danger.widthProperty().bind(hud.widthProperty());
        danger.heightProperty().bind(hud.heightProperty());
        danger.setFill(new RadialGradient(0, 0, 0.5, 0.5, 0.72, true, CycleMethod.NO_CYCLE,
                new Stop(0.25, Color.TRANSPARENT), new Stop(0.7, Color.rgb(60, 0, 0, 0.55)), new Stop(1.0, Color.rgb(20, 0, 0, 0.97))));
        danger.setOpacity(0);
        // 필름 그레인: 잡음 그림 넷을 바둑판처럼 깔고 바꿔 끼운다 (원래 크기로 깔아서 또렷한 알갱이)
        for (int i = 0; i < grainFrames.length; i++) grainFrames[i] = grainPattern(i);
        grain = new Rectangle();
        grain.widthProperty().bind(hud.widthProperty());
        grain.heightProperty().bind(hud.heightProperty());
        grain.setFill(grainFrames[0]);
        grain.setOpacity(0.11);
        // 열쇠 아이콘 (왼쪽 위 목표 아래): 회색 = 못 찾음, 금색 = 손에 듦, 초록 = 자물쇠에 꽂음
        keyIcons = new javafx.scene.layout.HBox(8);
        for (int i = 0; i < keyIconNodes.length; i++) {
            keyIconNodes[i] = keyIcon();
            keyIcons.getChildren().add(keyIconNodes[i]);
        }
        // 숨 막대 (화면 아래 가운데, 달려서 줄었을 때만)
        staminaBack = new Rectangle(180, 5, Color.rgb(0, 0, 0, 0.45));
        staminaBack.setArcWidth(5);
        staminaBack.setArcHeight(5);
        staminaFill = new Rectangle(180, 5, Color.rgb(235, 228, 214, 0.8));
        staminaFill.setArcWidth(5);
        staminaFill.setArcHeight(5);
        objective = hudLabel("", 17, Color.web("#e8c170"));
        status = hudLabel("", 15, Color.web("#cfc8d8"));
        prompt = hudLabel("", 20, Color.web("#f4efe6"));
        prompt.setStyle("-fx-background-color: rgba(0,0,0,0.55); -fx-background-radius: 8; -fx-padding: 6 18 6 18;");
        nameTag = hudLabel("", 15, Color.WHITE);
        nameTag.setStyle("-fx-background-color: rgba(0,0,0,0.5); -fx-background-radius: 6; -fx-padding: 2 8 2 8;");
        bubble = hudLabel("", 16, Color.web("#1a1418"));
        bubble.setStyle("-fx-background-color: rgba(250,246,238,0.92); -fx-background-radius: 12; -fx-padding: 6 12 6 12;");
        bubble.setWrapText(true);
        bubble.setMaxWidth(320);
        hint = hudLabel("", 18, Color.web("#f4efe6"));
        hint.setStyle("-fx-background-color: rgba(0,0,0,0.6); -fx-background-radius: 10; -fx-padding: 10 20 10 20;");
        hint.setTextAlignment(TextAlignment.CENTER);
        help = hudLabel(HELP, 13, Color.rgb(220, 214, 228, 0.7));
        fpsLabel = hudLabel("", 13, Color.web("#9ad89a"));
        subtitle = hudLabel("", 26, Color.web("#f2e6e6"));
        subtitle.setFont(Font.font(UiFonts.family(), FontWeight.BOLD, 26));
        notices.setAlignment(Pos.TOP_CENTER);
        chatBox.setAlignment(Pos.BOTTOM_LEFT);
        fade = new Rectangle();
        fade.widthProperty().bind(hud.widthProperty());
        fade.heightProperty().bind(hud.heightProperty());
        fade.setFill(Color.BLACK);
        fade.setOpacity(0);
        redFlash = new Rectangle();
        redFlash.widthProperty().bind(hud.widthProperty());
        redFlash.heightProperty().bind(hud.heightProperty());
        redFlash.setFill(new RadialGradient(0, 0, 0.5, 0.5, 0.7, true, CycleMethod.NO_CYCLE,
                new Stop(0.3, Color.TRANSPARENT), new Stop(1.0, Color.rgb(150, 0, 0, 0.85))));
        redFlash.setOpacity(0);
        scareView = new ImageView();
        scareView.setPreserveRatio(false);
        scareView.setVisible(false);
        hud.getChildren().addAll(vignette, danger, grain, crosshair, nameTag, bubble, objective, keyIcons, status, notices, chatBox, prompt,
                staminaBack, staminaFill, fpsLabel, subtitle, miniMap.canvas, help, fade, scareView, redFlash, hint);
    }

    /** 잡음 그림 한 장 (256×256, 반투명 흑백 알갱이) → 바둑판 무늬 */
    private static javafx.scene.paint.ImagePattern grainPattern(int seed) {
        int n = 256;
        WritableImage img = new WritableImage(n, n);
        Random r = new Random(seed * 7919L + 13);
        javafx.scene.image.PixelWriter pw = img.getPixelWriter();
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                double v = r.nextGaussian() * 0.5 + 0.5;
                int g = (int) Math.max(0, Math.min(255, v * 255));
                int a = (int) Math.min(255, Math.abs(v - 0.5) * 2 * 255);
                pw.setArgb(x, y, (a << 24) | (g << 16) | (g << 8) | g);
            }
        }
        return new javafx.scene.paint.ImagePattern(img, 0, 0, n, n, false);
    }

    /** 작은 열쇠 모양 (고리 + 몸통 + 이) */
    private static Group keyIcon() {
        Circle bow = new Circle(7, 7, 5.5);
        bow.setFill(Color.TRANSPARENT);
        bow.setStrokeWidth(2.6);
        Rectangle shaft = new Rectangle(12, 5.7, 17, 2.8);
        Rectangle t1 = new Rectangle(24, 8, 2.6, 5);
        Rectangle t2 = new Rectangle(19.5, 8, 2.6, 3.6);
        Group g = new Group(bow, shaft, t1, t2);
        g.setOpacity(0.9);
        return g;
    }

    /** 열쇠 아이콘 색: 0 못 찾음(빈 테두리), 1 손에 듦(금), 2 꽂음(초록) */
    private void paintKeyIcon(Group g, int state) {
        Color c = state == 2 ? Color.web("#7fe08a") : state == 1 ? Color.web("#f0c64a") : Color.rgb(150, 140, 150, 0.55);
        for (javafx.scene.Node n : g.getChildren()) {
            javafx.scene.shape.Shape sh = (javafx.scene.shape.Shape) n;
            if (n instanceof Circle) {
                sh.setStroke(c);
            } else {
                sh.setFill(state == 0 ? Color.TRANSPARENT : c);
                sh.setStroke(state == 0 ? c : null);
                sh.setStrokeWidth(1);
            }
        }
    }

    /** 화면 아래 조작 안내 (docs/gameplay.md 의 3D 조작과 같게) */
    static final String HELP = "WASD 이동 · Shift 달리기 · Space 점프 · 좌클릭 휘두르기 · E 줍기/열기 · Tab 큰 지도 · Enter 채팅 · 1/2 빠른 말"
            + " · [ ] 감도 · F4 마우스 방식 · Esc 마우스 풀기";

    private static Label hudLabel(String text, double size, Color color) {
        Label l = new Label(text);
        l.setFont(Font.font(UiFonts.family(), size >= 18 ? FontWeight.BOLD : FontWeight.NORMAL, size));
        l.setTextFill(color);
        l.setPadding(new Insets(0));
        return l;
    }

    // ==================================================================
    // 한 프레임
    // ==================================================================

    private void frame() {
        if (!running || game == null) return;
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 1 / 60.0 : (now - lastFrame) / 1e9;
        dt = Math.max(0, Math.min(0.1, dt));
        lastFrame = now;
        frames++;
        if (now - fpsSince > 500_000_000L) {
            fps = frames / ((now - fpsSince) / 1e9);
            frames = 0;
            fpsSince = now;
        }
        double t = now / 1e9;
        game.update(dt, now);
        FpsState me = game.me();
        double w = scene.getWidth(), h = scene.getHeight();

        // ---- 열쇠가 나온 뒤 깨어나는 연출: 깜빡임·흔들림 ----
        long kp = game.keyPickedNanos();
        double frenzyT = kp >= 0 ? (now - kp) / 1e9 : -1;
        double introLen = EscapeRules.FRENZY_DELAY_MS / 1000.0;
        boolean frenzyIntro = frenzyT >= 0 && frenzyT < introLen;
        int stage = game.alarmStage();
        double shake = 0;
        if (frenzyIntro) shake = (stage >= 2 ? 1.8 : 1.0) * (1 - frenzyT / introLen);
        boolean scaring = game.isScaring(now);
        double scareT = scaring ? (now - game.caughtNanos()) / 1e9 : -1;
        if (scaring && game.caughtWasMe() && scareT > 0.35) shake = Math.max(shake, 2.8 * Math.max(0, 1 - (scareT - 0.35) / 1.5));

        // ---- 위험도: 가까운 추격자 (보이면 더 무섭게) ----
        double td = game.threatDistance();
        double raw = td >= 1e6 ? 0 : Math.max(0, Math.min(1, (15 - td) / 12.5));
        if (!game.threatSeen()) raw *= 0.65;
        if (scaring || game.isOutside()) raw = 0;
        dangerK += (raw - dangerK) * Math.min(1, dt * (raw > dangerK ? 4.0 : 1.2));
        updateHeart(now, dt);
        checkStinger(now, me, w, h);
        ambientScares(now, stage);
        if (stingerNanos >= 0) {
            double age = (now - stingerNanos) / 1e9;
            stingerKick = age < 0.6 ? Math.exp(-age / 0.12) : 0;
            if (stingerKick == 0) stingerNanos = -1;
        }
        shake = Math.max(shake, stingerKick * 1.6);
        shake += dangerK * dangerK * 0.25; // 아주 가까우면 손이 떨리듯 미세하게

        // ---- 내 휘두르기: 맞았으면 주먹이 닿는 순간(0.1초 뒤) 화면 살짝 흔들림 + 부스러기 (종이 상자는 흔들림) ----
        EscapeGame.Swing sw = game.lastSwing();
        if (sw != null && sw.nanos() != seenSwing && now - sw.nanos() >= EscapeRules.SWING_HIT_DELAY_MS * 1_000_000L) {
            seenSwing = sw.nanos();
            FpsRaycast.Hit hit = sw.hit();
            if (hit != null) {
                punchKickNanos = now;
                double yawR = Math.toRadians(me.yaw());
                punchFx.dust(hit.x(), hit.y(), hit.z(), hit.kind(), Math.sin(yawR), -Math.cos(yawR));
                if (hit.surface() == EscapeMap.Surface.CARDBOARD && hit.box() != null) punchFx.wobble(hit.box());
            }
        }
        // ---- 상대 휘두르기: 상대 모델이 든 것을 내려치고, 가까우면 부스러기 ----
        for (EscapeGame.RemoteSwing rs : game.takeRemoteSwings()) {
            if (avatar != null) avatar.swing(t);
            if (!EscapeRules.SWING_NONE.equals(rs.kind()) && Math.hypot(rs.x() - me.x(), rs.z() - me.z()) < 12) {
                FpsState o = game.opponent();
                double yawR = Math.toRadians(o != null ? o.yaw() : 0);
                punchFx.dust(rs.x(), rs.y(), rs.z(), rs.kind(), Math.sin(yawR), -Math.cos(yawR));
            }
        }
        punchFx.update(dt);
        double kick = 0;
        if (punchKickNanos >= 0) {
            double age = (now - punchKickNanos) / 1e9;
            kick = age < 0.18 ? Math.exp(-age / 0.05) : 0;
            if (kick == 0) punchKickNanos = -1;
        }
        // 착지: 무릎을 굽히듯 눈이 잠깐 내려갔다 올라옴
        double landDip = 0;
        long ln = game.landNanos();
        if (ln >= 0) {
            double age = (now - ln) / 1e9;
            if (age < 0.35) landDip = 0.07 * Math.min(1, game.landSpeed() / 6.0) * Math.sin(Math.PI * age / 0.35);
        }

        // ---- 카메라 (흔들림은 매끈한 잡음: 프레임마다 난수로 튀지 않게) ----
        double eye = me.y() + EscapeRules.EYE_HEIGHT + game.headBob() - landDip;
        camRig.setTranslateX(me.x());
        camRig.setTranslateY(-eye);
        camRig.setTranslateZ(-me.z());
        double st = t * (1.0 + shake * 0.6);
        camYaw.setAngle(me.yaw() + shake * noise(st, 1.3) + 0.6 * kick * noise(t * 3, 7.1));
        camPitch.setAngle(me.pitch() + shake * noise(st, 4.7) - 0.7 * kick);
        shakeRoll.setAngle(shake * 1.4 * noise(st, 9.2) + 1.0 * kick * noise(t * 3, 2.9) + game.speedNow() * 0.06 * Math.sin(game.bobPhase() * 0.5));
        // 시야: 가까운 추격자 → 좁아짐(터널), 달리기 → 넓어짐
        double run = Math.max(0, Math.min(1, (game.speedNow() - EscapeRules.WALK_SPEED) / (EscapeRules.RUN_SPEED - EscapeRules.WALK_SPEED)));
        double fovTarget = FOV + 5 * run - 9 * dangerK * dangerK - 4 * stingerKick;
        fovNow += (fovTarget - fovNow) * Math.min(1, dt * 5);
        if (Math.abs(cam.getFieldOfView() - fovNow) > 0.05) cam.setFieldOfView(fovNow);

        // ---- 빛: 손전등 깜빡임 (깨어나는 연출·가까운 추격자), 건물 전등 정전 ----
        double torchK = 1;
        if (frenzyIntro) {
            torchK = noise(t * 9, 3.3) > 0.1 ? 0.04 : 0.75 + 0.25 * noise(t * 20, 5.5);
        } else if (dangerK > 0.35) {
            double f = noise(t * 14, 8.8) * 0.5 + noise(t * 37, 1.9) * 0.5; // 가까울수록 지직지직
            if (f > 1.0 - dangerK * 0.9) torchK = 0.08 + 0.3 * Math.abs(noise(t * 50, 2.2));
        } else if (rnd.nextDouble() < 0.0015) {
            torchK = 0.35; // 가끔 한 번 지직
        }
        if (game.isWinded()) torchK *= 0.92 + 0.08 * Math.sin(t * 9); // 헐떡일 때 손이 흔들린 듯 빛이 출렁
        setTorch(torchK);
        boolean blackout = frenzyIntro ? noise(t * 6, 6.6) > 0.0 : now < blackoutUntil && noise(t * 25, 4.4) > -0.5;
        setLights(!blackout || bright);
        ambient.setColor(bright ? AMBIENT_BRIGHT : game.keysOut() >= 2 && !frenzyIntro ? AMBIENT_FRENZY : AMBIENT_CALM);

        // ---- 상대 ----
        FpsState opp = game.opponent();
        if (opp != null) {
            if (avatar == null || avatarRole != game.opponentRole()) {
                if (avatar != null) world.getChildren().removeAll(avatar.root(), avatarLight);
                avatarRole = game.opponentRole();
                avatar = mommy.client.fps.model.Characters.create(avatarRole == Role.DAD ? "DAD" : "MOM");
                avatarLight = Models3D.flashlight();
                world.getChildren().addAll(avatar.root(), avatarLight);
            }
            avatar.root().setVisible(true);
            avatarLight.setLightOn(true);
            avatar.setViewer(me.x(), me.z());
            avatar.update(opp.x(), opp.y(), opp.z(), opp.yaw(), opp.pitch(), dt, t);
            Models3D.aimFlashlight(avatarLight, opp);
        } else if (avatar != null) {
            avatar.root().setVisible(false);
            avatarLight.setLightOn(false);
        }

        // ---- 열쇠 (둘): 제자리면 그 자리에, 상대가 들었으면 상대 손에 (하나만), 내가 들었으면 1인칭 주먹에 ----
        boolean oppHandUsed = false;
        for (int i = 0; i < keyNodes.length; i++) {
            Models3D.KeyNode kn = keyNodes[i];
            int holder = game.keyHolder(i);
            EscapeMap.KeySpot spot = EscapeMap.get().keySpot(game.keySpot(i));
            if (spot == null) {
                kn.root.setVisible(false);
            } else if (holder == 0) {
                if (kn.root.getParent() != world) {
                    ((Group) kn.root.getParent()).getChildren().remove(kn.root);
                    world.getChildren().add(kn.root);
                }
                kn.root.setVisible(true);
                kn.root.setTranslateX(spot.x());
                kn.root.setTranslateY(-(spot.y() + 0.02));
                kn.root.setTranslateZ(-spot.z());
                kn.animateOnSpot(t + i * 0.8, me.x(), eye, me.z());
            } else if (holder > 0 && holder != game.myId() && avatar != null && !oppHandUsed) {
                oppHandUsed = true;
                if (kn.root.getParent() != avatar.holdPoint()) {
                    ((Group) kn.root.getParent()).getChildren().remove(kn.root);
                    avatar.holdPoint().getChildren().add(kn.root);
                }
                kn.root.setTranslateX(0);
                kn.root.setTranslateY(0);
                kn.root.setTranslateZ(0.05);
                kn.held();
                kn.root.setVisible(true);
            } else {
                kn.root.setVisible(false);
            }
        }
        heldKey.root.setVisible(false); // 내 열쇠는 1인칭 팔의 주먹에 보인다

        // ---- 1인칭 팔 ----
        double swingAge = sw != null ? (now - sw.nanos()) / 1e9 : -1;
        double landAge = ln >= 0 ? (now - ln) / 1e9 : -1;
        arm.setRole(game.myRole());
        arm.setVisible(!scaring);
        arm.update(t, game.speedNow(), game.bobPhase(), !game.isOnGround(), swingAge, sw != null && sw.hit() != null, landAge,
                game.landSpeed(), game.iHoldKey());

        // ---- 출구 문 (자물쇠 둘) ----
        door.setLocks(game.keysInDoor(), game.keyCount());
        door.setOpen(game.isExitOpen());
        door.animate(dt);

        // ---- 추격자 ----
        syncChasers(dt, t, me);

        // ---- 소리·상태 변화 ----
        reactToChanges(now);

        // ---- HUD ----
        layoutHud(w, h, me, opp, now, frenzyT, scaring, scareT);

        if (pendingShot != null) {
            Consumer<WritableImage> shot = pendingShot;
            pendingShot = null;
            shot.accept(scene.snapshot(null));
        }
    }

    /** 매끈한 잡음 -1~1 (서로 안 맞는 사인파 셋의 합). seed 마다 다른 모양 */
    static double noise(double t, double seed) {
        return 0.5 * Math.sin(t * 7.13 + seed) + 0.3 * Math.sin(t * 13.37 + seed * 2.31) + 0.2 * Math.sin(t * 23.71 + seed * 5.17);
    }

    private double torchNow = -1;

    /** 손전등 밝기 (바뀔 때만 색을 새로) */
    private void setTorch(double k) {
        k = Math.round(k * 50) / 50.0;
        if (k == torchNow) return;
        torchNow = k;
        torch.setColor(Color.rgb((int) (255 * k), (int) (240 * k), (int) (210 * k)));
    }

    /** 건물 전등 (구운 빛 맵) 켜기·끄기 */
    private void setLights(boolean on) {
        if (on == !lightsOff) return;
        lightsOff = !on;
        for (int i = 0; i < worldMats.size(); i++) worldMats.get(i).setSelfIlluminationMap(on ? worldGlow.get(i) : null);
    }

    /** 심장 박동: 위험할수록 빠르고 크게. 붉은 테두리가 박동에 맞춰 맥박친다 */
    private void updateHeart(long now, double dt) {
        heartPhase = Math.max(0, heartPhase - dt * 3.2);
        if (dangerK < 0.12 || sound == null) return;
        if (now >= nextHeartNanos) {
            double gap = 1.05 - 0.68 * dangerK; // 약 57 → 160 bpm
            nextHeartNanos = now + (long) (gap * 1e9);
            heartPhase = 1;
            sound.playGame("hb", 0.4 + 0.6 * dangerK, 0.35 + 0.65 * dangerK, 0);
        }
    }

    /** 추격자가 처음 눈앞(화면 안, 벽에 안 가림, 9 m 안)에 들어오면 날카로운 소리 + 움찔 */
    private void checkStinger(long now, FpsState me, double w, double h) {
        if (now - lastStingerNanos < 14_000_000_000L || game.isScaring(now)) return;
        int myLevel = EscapeMap.levelOf(me.y());
        for (EscapeGame.Chaser c : game.chasers()) {
            if (!c.placed || c.level != myLevel) continue;
            double d = Math.hypot(c.x - me.x(), c.z - me.z());
            if (d > 9) continue;
            double[] scr = project(me, c.x, c.y + 1.0, c.z, w, h, fovNow);
            if (scr == null || scr[0] < w * 0.12 || scr[0] > w * 0.88 || scr[1] < 0 || scr[1] > h) continue;
            if (!EscapeMap.get().lineOfSight(myLevel, me.x(), me.z(), c.x, c.z, game.isExitOpen())) continue;
            lastStingerNanos = now;
            stingerNanos = now;
            if (sound != null) sound.playGame("stinger", c.isDoctor() ? 1.0 : 0.8, c.isDoctor() ? 1.0 : 0.85, 0);
            return;
        }
    }

    /** 가끔 먼 데서 쿵·속삭임·삐걱·킥킥, 그리고 건물 전등이 잠깐 나간다 (깨어날수록 잦게) */
    private void ambientScares(long now, int stage) {
        if (sound == null || game.isOutside()) return;
        if (now >= nextAmbientNanos) {
            double base = stage >= 2 ? 7 : stage == 1 ? 11 : 16;
            nextAmbientNanos = now + (long) ((base + rnd.nextDouble() * base) * 1e9);
            double pan = rnd.nextDouble() * 2 - 1;
            double r = rnd.nextDouble();
            if (r < 0.3) sound.playGame("distant_bang", 0.8, 0.3 + rnd.nextDouble() * 0.35, pan);
            else if (r < 0.55) sound.playGame("whisper", 0.6, 0.35 + rnd.nextDouble() * 0.25, pan);
            else if (r < 0.8) sound.playGame("creak", 0.7, 0.35 + rnd.nextDouble() * 0.3, pan);
            else sound.playGame("giggle", 0.5, 0.18 + rnd.nextDouble() * 0.15, pan);
        }
        if (now >= nextBlackoutNanos) {
            double base = stage >= 2 ? 18 : 35;
            nextBlackoutNanos = now + (long) ((base + rnd.nextDouble() * base) * 1e9);
            blackoutUntil = now + (long) ((0.25 + rnd.nextDouble() * (stage >= 1 ? 1.1 : 0.5)) * 1e9);
            sound.playGame("buzz", 0.7, 0.55, 0);
        }
    }

    private void syncChasers(double dt, double t, FpsState me) {
        Set<Integer> seen = new HashSet<>();
        for (EscapeGame.Chaser c : game.chasers()) {
            if (!c.placed) continue;
            seen.add(c.id);
            mommy.client.fps.model.CharacterView m = chaserModels.get(c.id);
            if (m == null || !c.kind.equals(chaserKinds.get(c.id))) {
                if (m != null) chaserGroup.getChildren().remove(m.root());
                m = mommy.client.fps.model.Characters.create(c.kind);
                chaserModels.put(c.id, m);
                chaserKinds.put(c.id, c.kind);
                chaserGroup.getChildren().add(m.root());
            }
            m.setViewer(me.x(), me.z());
            m.update(c.x, c.y, c.z, c.yaw, 0, dt, t);
        }
        Iterator<Map.Entry<Integer, mommy.client.fps.model.CharacterView>> it = chaserModels.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, mommy.client.fps.model.CharacterView> e = it.next();
            if (!seen.contains(e.getKey())) {
                chaserGroup.getChildren().remove(e.getValue().root());
                chaserKinds.remove(e.getKey());
                it.remove();
            }
        }
    }

    private void reactToChanges(long now) {
        int out = game.keysOut(), in = game.keysInDoor(), total = game.keyCount();
        int stage = game.alarmStage();
        if (stage > lastAlarmStage) { // 열쇠가 하나 더 나옴 → 건물이 깨어난다
            if (sound != null) {
                sound.play(SoundManager.Sfx.CHIME);
                sound.play(SoundManager.Sfx.MOMMY); // "마미…?"
                if (stage >= 2 || total < 2) {
                    sound.play(SoundManager.Sfx.SLAM);
                    sound.playGame("stinger", 1.0, 0.9, 0);
                }
                sound.stopMusic();
            }
            frenzyMusic = false;
        }
        lastAlarmStage = stage;
        if (out > lastKeysOut) {
            boolean mine = game.keysHeldBy(game.myId()) > 0 && out - in > 0 && game.iHoldKey();
            String who = mine ? "내가" : game.opponentName() + "이(가)";
            if (total > 1) addNotice(who + " 열쇠를 주웠다 (" + out + "/" + total + ")" + (out >= total ? " — 비상구로! 무언가가 온다" : " — 건물이 깨어난다…"));
            else addNotice(who + " 열쇠를 주웠다! 비상구로!");
        } else if (out < lastKeysOut && out == 0 && sound != null) {
            sound.music(SoundManager.Sfx.DRONE, "escape_dread", "climb1");
            frenzyMusic = false;
        }
        if (in > lastKeysIn) {
            if (sound != null) sound.playGame("key_insert", 1.0);
            if (in < total) addNotice("자물쇠 하나가 철컥 열렸다 (" + in + "/" + total + ") — 나머지 열쇠를!");
        }
        lastKeysOut = out;
        lastKeysIn = in;
        long kp = game.keyPickedNanos();
        if (kp >= 0 && !frenzyMusic && now - kp > EscapeRules.FRENZY_DELAY_MS * 1_000_000L) {
            frenzyMusic = true;
            if (sound != null) {
                if (stage >= 2 || total < 2) sound.music(SoundManager.Sfx.HEARTBEAT, "escape_chase", "chase");
                else sound.music(SoundManager.Sfx.DRONE, "escape_dread", "climb1");
            }
            addNotice(stage >= 2 || total < 2 ? "무언가가 쫓아온다… 뛰어!" : "어둠 속에서 무언가가 더 깨어났다…");
        }
        if (game.isExitOpen() != lastExitOpen) {
            lastExitOpen = game.isExitOpen();
            if (lastExitOpen) {
                addNotice("출구 문이 열렸다! 둘 다 밖으로!");
                if (sound != null) sound.playGame("gate_open", 1.0);
            }
        }
        long c = game.caughtNanos();
        if (c >= 0 && c != lastCaught) {
            lastCaught = c;
            String kind = game.caughtKind();
            if (sound != null) {
                String s = "scare_" + kind;
                if (SoundManager.hasSound(s)) sound.playGame(s, 1.0);
                else sound.playGame("catch", 1.0);
                sound.playGame("stinger", 1.0, 1.0, 0);
            }
            if (!game.caughtWasMe()) addNotice(game.opponentName() + "이(가) 잡혔다! 처음 자리로…");
            else addNotice("잡혔다! 처음 자리로… (손에 든 열쇠는 제자리로)");
        }
    }

    // ==================================================================
    // HUD 배치
    // ==================================================================

    private void layoutHud(double w, double h, FpsState me, FpsState opp, long now, double frenzyT, boolean scaring, double scareT) {
        crosshair.setCenterX(w / 2);
        crosshair.setCenterY(h / 2);

        // 목표·상태 (왼쪽 위)
        int total = game.keyCount(), in = game.keysInDoor(), out = game.keysOut();
        String obj;
        if (game.isOutside()) obj = "밖으로 나왔다 — " + game.opponentName() + "을(를) 기다린다";
        else if (game.isExitOpen()) obj = "출구 문이 열렸다! 둘 다 밖(뒷골목)으로 나가자";
        else if (game.iHoldKey()) obj = total > 1 ? "열쇠를 동쪽 직원 휴게실 비상구 자물쇠에 꽂자 (E)  ·  자물쇠 " + in + "/" + total
                : "열쇠를 찾았다! 동쪽 복도 끝 비상구 문을 열자 (E)";
        else if (total > 1 && out < total) obj = "열쇠 " + out + "/" + total + " — 1층과 지하에 하나씩 있다" + (in > 0 ? "  ·  자물쇠 " + in + "/" + total : "");
        else if (game.anyKeyHeld()) obj = game.opponentName() + "이(가) 열쇠를 들었다 — 비상구까지 지켜 주자";
        else obj = "열쇠를 찾아 비상구(초록 표지)로 나가자";
        setText(objective, obj);
        objective.relocate(18, 14);
        keyIcons.setVisible(total > 1);
        if (total > 1) {
            for (int i = 0; i < keyIconNodes.length; i++) {
                int hld = game.keyHolder(i);
                int st = game.keySpot(i) < 0 ? -1 : hld == EscapeRules.KEY_IN_DOOR ? 2 : hld != 0 ? 1 : 0;
                keyIconNodes[i].setVisible(st >= 0);
                if (st != keyIconState[i] && st >= 0) {
                    keyIconState[i] = st;
                    paintKeyIcon(keyIconNodes[i], st);
                }
            }
            keyIcons.relocate(18, 42);
        }
        EscapeMap.Zone zone = EscapeMap.get().zoneAt(me.x(), me.y(), me.z());
        String place = zone == EscapeMap.Zone.SOLID ? "" : zone.label + (EscapeMap.levelOf(me.y()) == EscapeMap.B1 ? " (지하)" : "");
        setText(status, "나: " + game.myRole().label() + "   ·   " + place);
        status.relocate(18, total > 1 ? 66 : 40);

        // 가운데 아래 안내
        String p = game.prompt();
        prompt.setVisible(p != null && !scaring);
        if (p != null) {
            setText(prompt, p);
            prompt.relocate((w - prompt.getWidth()) / 2, h * 0.66);
        }

        // 숨 막대 (줄었을 때만)
        double sta = game.stamina();
        boolean showSta = sta < 0.995 && !scaring;
        staminaBack.setVisible(showSta);
        staminaFill.setVisible(showSta);
        if (showSta) {
            double bw = 180, bx = (w - bw) / 2, by = h - 46;
            staminaBack.setX(bx);
            staminaBack.setY(by);
            staminaFill.setX(bx);
            staminaFill.setY(by);
            staminaFill.setWidth(Math.max(0, bw * sta));
            staminaFill.setFill(game.isWinded() ? Color.rgb(200, 60, 50, 0.85) : Color.rgb(235, 228, 214, 0.75));
            double a = Math.min(1, (1 - sta) * 6);
            staminaBack.setOpacity(a);
            staminaFill.setOpacity(a);
        }

        // 알림 (위 가운데), 채팅 (왼쪽 아래) — 크기는 바뀔 때만 잰다
        boolean nChanged = expire(noticeItems, notices, now);
        boolean cChanged = expire(chatItems, chatBox, now);
        if (nChanged) noticeMeasure = 3;
        if (cChanged) chatMeasure = 3;
        if (noticeMeasure > 0) { // 새 줄은 CSS 가 붙은 다음 프레임에야 크기가 맞아서 몇 프레임 더 잰다
            noticeMeasure--;
            noticesW = notices.prefWidth(-1);
        }
        if (chatMeasure > 0) {
            chatMeasure--;
            chatH = chatBox.prefHeight(-1);
        }
        notices.relocate((w - noticesW) / 2, 70);
        chatBox.relocate(18, h - 60 - chatH);
        help.relocate(18, h - 30);
        help.setVisible(!scaring);

        // 마우스 안내
        boolean showHint = !mouseCaptured && !scaring;
        hint.setVisible(showHint);
        if (showHint) {
            setText(hint, mouseMode == MouseLook.Mode.EDGE
                    ? "화면을 클릭하면 마우스로 둘러봅니다\n커서를 화면 가장자리에 대면 계속 돌아요 · ← → 키로도 · Esc 풀기"
                    : "화면을 클릭하면 마우스로 둘러봅니다\nEsc 를 누르면 마우스가 풀려요");
            hint.relocate((w - hint.getWidth()) / 2, h * 0.36);
        }

        // 상대 이름표·말풍선
        layoutNameTag(w, h, me, opp, now);

        // 깨어남 자막: 하나째 "…마미?", 둘째(광란) "마미… 화났어"
        double introLen = EscapeRules.FRENZY_DELAY_MS / 1000.0;
        boolean intro = frenzyT >= 0 && frenzyT < introLen + 0.8;
        subtitle.setVisible(intro);
        if (intro) {
            boolean angry = game.alarmStage() >= 2 || total < 2;
            subtitle.setTextFill(angry ? Color.web("#ff4a3a") : Color.web("#f2e6e6"));
            setText(subtitle, angry ? "마미… 화났어." : "…마미?");
            subtitle.setOpacity(Math.min(1, frenzyT * 2) * Math.max(0, 1 - (frenzyT - (introLen - 0.3)) / 1.0));
            double jx = angry ? noise(frenzyT * 9, 1.1) * 6 : 0, jy = angry ? noise(frenzyT * 9, 4.4) * 4 : 0;
            subtitle.relocate((w - subtitle.getWidth()) / 2 + jx, h * 0.75 + jy);
        }

        // 위험 테두리·그레인
        double pulse = Math.pow(heartPhase, 2.2);
        danger.setOpacity(Math.min(1, dangerK * (0.5 + 0.5 * pulse) + stingerKick * 0.5));
        if ((frames & 1) == 0) {
            grainIndex = (grainIndex + 1) % grainFrames.length;
            grain.setFill(grainFrames[grainIndex]);
        }
        grain.setOpacity(0.09 + 0.12 * dangerK + (lightsOff ? 0.06 : 0));

        // 어둠·점프스케어
        double fadeK = 0;
        if (frenzyT >= 0 && frenzyT < introLen) fadeK = noise(frenzyT * 11, 2.0) > 0.35 ? 0.85 : 0.12 * Math.abs(noise(frenzyT * 17, 3.0));
        scareView.setVisible(false);
        redFlash.setOpacity(0);
        if (scaring) {
            if (game.caughtWasMe()) {
                if (scareT < 0.35) {
                    fadeK = Math.min(1, scareT / 0.2);
                } else {
                    fadeK = 0;
                    Image img = scareImage(game.caughtKind());
                    scareView.setImage(img);
                    double k = Math.max(0, 1 - (scareT - 0.35) / 0.15);
                    double sc = 1.0 + 0.35 * k + 0.04 * Math.sin(scareT * 40);
                    double amp = 34 * (1 - Math.min(1, (scareT - 0.35) / 1.6));
                    double jx = noise(scareT * 30, 1.7) * amp;
                    double jy = noise(scareT * 30, 6.1) * amp;
                    scareView.setFitWidth(w * sc);
                    scareView.setFitHeight(h * sc);
                    scareView.relocate((w - w * sc) / 2 + jx, (h - h * sc) / 2 + jy);
                    scareView.setVisible(true);
                    redFlash.setOpacity(0.5 + 0.4 * Math.sin(scareT * 25));
                    double totalS = EscapeRules.CAUGHT_SCARE_MS / 1000.0;
                    if (scareT > totalS - 0.4) fadeK = (scareT - (totalS - 0.4)) / 0.4;
                }
            } else {
                double totalS = EscapeRules.CAUGHT_SCARE_MS / 1000.0;
                fadeK = scareT < totalS / 2 ? scareT / (totalS / 2) : Math.max(0, 1 - (scareT - totalS / 2) / (totalS / 2) * 0.3);
                redFlash.setOpacity(0.3 * Math.max(0, 1 - scareT));
            }
        }
        fade.setOpacity(fadeK);

        // 미니맵 (오른쪽 아래, Tab 을 누르는 동안 크게)
        miniMap.setBig(bigMap && !scaring);
        miniMap.canvas.setVisible(!scaring || !game.caughtWasMe());
        miniMap.draw(w, h, me, opp, game.opponentRole(), game.anyKeyHeld(), game.isExitOpen(), now / 1e9);

        fpsLabel.setVisible(showDebug || testMode);
        if (fpsLabel.isVisible() && (frames % 8 == 0)) {
            fpsLabel.setText(String.format("%.0f fps  ·  (%.1f, %.2f, %.1f)  yaw %.0f  pitch %.0f  · 위험 %.2f%s", fps, me.x(), me.y(), me.z(),
                    me.yaw(), me.pitch(), dangerK, bright ? "  · 불 켬(F7)" : ""));
            fpsLabel.relocate(w - 520, 14);
        }
    }

    /** 글자가 바뀌었을 때만 넣고 크기를 다시 잰다. 바뀌었으면 true */
    private boolean setText(Label l, String text) {
        if (text.equals(labelText.get(l))) return false;
        labelText.put(l, text);
        l.setText(text);
        l.applyCss();
        l.autosize();
        return true;
    }

    private void layoutNameTag(double w, double h, FpsState me, FpsState opp, long now) {
        if (opp == null) {
            nameTag.setVisible(false);
            bubble.setVisible(false);
            return;
        }
        double[] scr = project(me, opp.x(), opp.y() + 2.0, opp.z(), w, h, fovNow);
        double dist = Math.hypot(opp.x() - me.x(), opp.z() - me.z());
        if (nameTag.getUserData() != game.opponentRole()) {
            nameTag.setUserData(game.opponentRole());
            nameTag.setTextFill(Models3D.roleColor(game.opponentRole()).brighter());
        }
        boolean onScreen = scr != null && scr[0] > 20 && scr[0] < w - 20 && scr[1] > 20 && scr[1] < h - 20;
        String floor = Math.abs(opp.y() - me.y()) > 2 ? (opp.y() < me.y() ? " ↓아래층" : " ↑위층") : "";
        if (onScreen) {
            setText(nameTag, game.opponentName() + " (" + game.opponentRole().label() + ")  " + Math.round(dist) + "m" + floor);
        } else {
            // 화면 밖: 가장자리에 화살표로 방향만
            double yawR = Math.toRadians(me.yaw());
            double dx = opp.x() - me.x(), dz = opp.z() - me.z();
            double side = dx * Math.cos(yawR) + dz * Math.sin(yawR);
            setText(nameTag, (side < 0 ? "◀ " : "") + game.opponentName() + " " + Math.round(dist) + "m" + floor + (side >= 0 ? " ▶" : ""));
        }
        double tx, ty;
        if (onScreen) {
            tx = scr[0] - nameTag.getWidth() / 2;
            ty = scr[1] - nameTag.getHeight();
        } else {
            double yawR = Math.toRadians(me.yaw());
            double side = (opp.x() - me.x()) * Math.cos(yawR) + (opp.z() - me.z()) * Math.sin(yawR);
            tx = side < 0 ? 12 : w - nameTag.getWidth() - 12;
            ty = h * 0.45;
        }
        nameTag.relocate(tx, ty);
        nameTag.setVisible(!game.isScaring(now));
        boolean showBubble = bubbleText != null && now < bubbleUntil && onScreen;
        bubble.setVisible(showBubble);
        if (showBubble) {
            setText(bubble, bubbleText);
            bubble.relocate(scr[0] - bubble.getWidth() / 2, ty - bubble.getHeight() - 6);
        }
    }

    /** 월드 점 → 화면 (px). 카메라 뒤면 null */
    static double[] project(FpsState me, double x, double y, double z, double w, double h) {
        return project(me, x, y, z, w, h, FOV);
    }

    /** 월드 점 → 화면 (px), 세로 시야각 fov (도). 카메라 뒤면 null */
    static double[] project(FpsState me, double x, double y, double z, double w, double h, double fov) {
        double yawR = Math.toRadians(me.yaw()), pitchR = Math.toRadians(me.pitch());
        double fx = Math.cos(pitchR) * Math.sin(yawR), fy = Math.sin(pitchR), fz = -Math.cos(pitchR) * Math.cos(yawR);
        double rx = Math.cos(yawR), rz = Math.sin(yawR);
        // up = right × forward
        double ux = 0 * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - 0 * fx;
        double ex = me.x(), ey = me.y() + EscapeRules.EYE_HEIGHT, ez = me.z();
        double dx = x - ex, dy = y - ey, dz = z - ez;
        double cz = dx * fx + dy * fy + dz * fz;
        if (cz < 0.1) return null;
        double cx = dx * rx + dz * rz, cy = dx * ux + dy * uy + dz * uz;
        double f = (h / 2) / Math.tan(Math.toRadians(fov / 2));
        return new double[]{w / 2 + cx / cz * f, h / 2 - cy / cz * f};
    }

    /** 시간이 다 된 줄을 치운다. 줄이 바뀌었으면(넣거나 뺌) true */
    private static boolean expire(ArrayDeque<Timed<Label>> items, VBox box, long now) {
        boolean changed = items.size() != box.getChildren().size();
        while (!items.isEmpty() && items.peek().until() < now) {
            box.getChildren().remove(items.poll().node());
            changed = true;
        }
        for (Timed<Label> it : items) {
            double left = (it.until() - now) / 1e9;
            it.node().setOpacity(Math.min(1, left / 0.8));
        }
        return changed || box.getChildren().size() != items.size();
    }

    /** 점프스케어 그림: scare/종류.jpg|png (인형 넷, 박사도 파일이 오면), 박사 파일이 없으면 DoctorArt 로 얼굴을 화면 가득 그린다 */
    private Image scareImage(String kind) {
        return scareImages.computeIfAbsent(kind, k -> {
            try {
                for (String ext : new String[]{".jpg", ".png"}) { // 박사도 그림 파일(scare/DOCTOR.jpg)이 오면 그걸 쓴다
                    try (InputStream in = EscapeView.class.getResourceAsStream("/mommy/client/ui/scare/" + k + ext)) {
                        if (in != null) return new Image(in);
                    }
                }
                BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new java.awt.Color(0x0a0608));
                g.fillRect(0, 0, 1280, 720);
                double height = 720 * 4.6;
                DoctorArt.draw(g, 640, 360 + height * 0.9, height, 0.85, 1.0, 0.28);
                g.dispose();
                return SwingFXUtils.toFXImage(img, null);
            } catch (Exception e) {
                return Models3D.dollFace(k);
            }
        });
    }

    // ==================================================================
    // 개발용 (테스트 모드·스크린샷)
    // ==================================================================

    /** 지금 보이는 추격자 모형 수 (테스트용) */
    int chaserModelCount() {
        return chaserModels.size();
    }

    List<String> debugLines() {
        return new ArrayList<>();
    }
}
