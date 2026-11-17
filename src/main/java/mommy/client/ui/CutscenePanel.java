package mommy.client.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.net.URL;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.LongSupplier;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;

import mommy.client.api.UserActions;
import mommy.client.ui.CutsceneScript.Slide;
import mommy.common.Role;
import mommy.common.SceneId;

/**
 * 컷신 화면 (화면초안 ③).
 *
 *   ┌ 장면 제목 · 나: 엄마 ─────────────────────┐
 *   │                                            │
 *   │      그림 (SlideView: JavaFX 또는 Swing)    │
 *   │                                            │
 *   ├────────────────────────────────────────────┤
 *   │           하단 자막 (타자 치듯 나타남)        │
 *   │ 상대가 아직 보는 중… (1/2 완료)  [건너뛰기]   │
 *   └────────────────────────────────────────────┘
 *
 * 진행: 33ms 마다 도는 타이머가 슬라이드 시간을 재고, 시간이 다 되면 다음 슬라이드로 넘긴다.
 * 마지막 슬라이드가 끝나거나 [건너뛰기]를 누르면 finish() → UserActions.cutsceneFinished(scene) 를
 * 장면마다 정확히 한 번 부른다(finished 깃발로 막음). 그 뒤 마지막 그림 위에 상대 진행 상황을 띄운다.
 *
 * 나중에 진짜 영상으로 바꾸기: src/main/resources/mommy/client/ui/video/<장면이름>.mp4
 * (예: PROLOGUE.mp4) 를 넣으면 그림 대신 그 영상을 JavaFX MediaPlayer 로 튼다. 영상이 끝나면 finish().
 *
 * 담당: 연출·UI팀
 */
public class CutscenePanel extends JPanel {

    /** 컷신 그림 크기 (16:9) */
    static final int IMAGE_W = 1280;
    static final int IMAGE_H = 720;

    /** 다음 슬라이드 그림을 미리 그려 두는 스레드 (그림 그리기가 수십 ms 걸려서 EDT 를 막지 않게) */
    private static final ExecutorService PREPARE = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "cutscene-art");
        t.setDaemon(true);
        return t;
    });

    private final UserActions actions;
    private final SoundManager sound;
    private final boolean allowJavaFx;

    private SlideView view;
    private final JPanel center = new JPanel(new BorderLayout());
    private final JLabel titleLabel = UiStyle.label(" ", 14);
    private final SubtitleBar subtitle = new SubtitleBar();
    private final JLabel progressLabel = UiStyle.label(" ", 15);
    private final DarkButton skipButton = new DarkButton("건너뛰기", 15);
    private final Timer timer = new Timer(33, e -> tick());
    private LongSupplier clock = System::currentTimeMillis;

    // ---- 지금 재생 중인 장면 ----
    private SceneId scene;
    private List<Slide> slides = List.of();
    private AtomicReferenceArray<BufferedImage> images = new AtomicReferenceArray<>(0);
    private int index = -1;
    private long slideStart;
    private boolean finished;
    private boolean videoMode;
    private int progressDone;
    private int progressTotal = 2;

    /**
     * @param allowJavaFx false 면 JavaFX 를 쓰지 않고 Swing 슬라이드만 쓴다 (테스트·미리보기용)
     */
    public CutscenePanel(UserActions actions, SoundManager sound, boolean allowJavaFx) {
        super(new BorderLayout());
        this.actions = actions;
        this.sound = sound;
        this.allowJavaFx = allowJavaFx;
        setBackground(Color.BLACK);

        titleLabel.setForeground(UiStyle.TEXT_DIM);
        titleLabel.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        titleLabel.setOpaque(true);
        titleLabel.setBackground(Color.BLACK);
        add(titleLabel, BorderLayout.NORTH);

        center.setBackground(Color.BLACK);
        add(center, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBackground(Color.BLACK);
        bottom.add(subtitle, BorderLayout.CENTER);
        JPanel row = new JPanel(new BorderLayout());
        row.setBackground(Color.BLACK);
        row.setBorder(BorderFactory.createEmptyBorder(0, 16, 12, 16));
        progressLabel.setForeground(UiStyle.GOLD);
        row.add(progressLabel, BorderLayout.CENTER);
        row.add(skipButton, BorderLayout.EAST);
        bottom.add(row, BorderLayout.SOUTH);
        add(bottom, BorderLayout.SOUTH);

        skipButton.addActionListener(e -> finish());
    }

    /** 테스트용 시계 */
    void setClock(LongSupplier clock) {
        this.clock = clock;
        if (view instanceof SwingSlideView sv) sv.setClock(clock);
    }

    /** 장면 재생 시작 (이전 장면이 재생 중이었으면 멈추고 새로 시작) */
    public void play(SceneId newScene, Role myRole) {
        stop();
        ensureView();
        scene = newScene;
        finished = false;
        videoMode = false;
        index = -1;
        progressDone = 0;
        progressTotal = 2;
        titleLabel.setText(newScene.title() + "     ·     나: " + (myRole != null ? myRole.label() : "?"));
        skipButton.setEnabled(true);
        skipButton.setText("건너뛰기");
        progressLabel.setText(" ");
        view.setOverlayText(null);
        slides = CutsceneScript.slidesFor(newScene);

        URL video = CutscenePanel.class.getResource("video/" + newScene.name() + ".mp4");
        if (video != null && view.canPlayVideo()) {
            videoMode = true;
            subtitle.setText(newScene.title());
            subtitle.revealAll();
            SceneId playing = newScene;
            view.playVideo(video,
                    () -> { if (scene == playing && videoMode) finish(); },
                    () -> { if (scene == playing && videoMode) startSlides(); });
        } else {
            startSlides();
        }
        timer.start();
    }

    /** 상대 진행 상황 (SCENE_PROGRESS) */
    public void updateProgress(SceneId s, int done, int total) {
        if (s == null || s != scene) return;
        progressDone = done;
        progressTotal = Math.max(1, total);
        refreshProgress();
    }

    /** 컷신 화면을 떠날 때: 타이머·영상 정지 */
    public void stop() {
        timer.stop();
        if (view != null) view.stopAll();
        scene = null;
    }

    /** 지금 장면 (없으면 null) */
    SceneId currentScene() {
        return scene;
    }

    boolean isFinished() {
        return finished;
    }

    int slideIndex() {
        return index;
    }

    DarkButton skipButton() {
        return skipButton;
    }

    JLabel progressLabel() {
        return progressLabel;
    }

    // ------------------------------------------------------------------

    private void ensureView() {
        if (view != null) return;
        if (allowJavaFx && !GraphicsEnvironment.isHeadless()) view = FxSlideView.tryCreate();
        if (view == null) {
            SwingSlideView sv = new SwingSlideView();
            sv.setClock(clock);
            view = sv;
        }
        center.add(view.component(), BorderLayout.CENTER);
        center.revalidate();
    }

    /** 그림 슬라이드 재생 시작 (첫 장은 바로 그리고, 나머지는 뒤에서 미리 그려 둔다) */
    private void startSlides() {
        videoMode = false;
        AtomicReferenceArray<BufferedImage> arr = new AtomicReferenceArray<>(slides.size());
        images = arr;
        List<Slide> list = slides;
        PREPARE.execute(() -> {
            for (int i = 1; i < list.size(); i++) {
                if (arr.get(i) == null) arr.compareAndSet(i, null, SceneArt.render(list.get(i).art(), IMAGE_W, IMAGE_H));
            }
        });
        showSlide(0);
    }

    private BufferedImage imageFor(int i) {
        BufferedImage img = images.get(i);
        if (img == null) {
            img = SceneArt.render(slides.get(i).art(), IMAGE_W, IMAGE_H);
            images.compareAndSet(i, null, img);
        }
        return img;
    }

    private void showSlide(int i) {
        index = i;
        Slide s = slides.get(i);
        slideStart = clock.getAsLong();
        if (s.flash()) view.flash(450);
        view.showImage(imageFor(i), s.fadeMs());
        subtitle.setText(s.subtitle());
        if (s.sound() != null) sound.play(s.sound());
    }

    /** 타이머 한 번: 자막 글자 늘리기, 시간이 다 되면 다음 슬라이드 */
    void tick() {
        if (scene != null && !finished && !videoMode && index >= 0) {
            long elapsed = clock.getAsLong() - slideStart;
            subtitle.setElapsed(elapsed);
            if (elapsed >= slides.get(index).durationMs()) {
                if (index + 1 < slides.size()) showSlide(index + 1);
                else finish();
            }
        }
        view.component().repaint();
    }

    /** 끝까지 봤거나 건너뜀: 서버에 알리고(한 번만) 상대를 기다린다 */
    void finish() {
        if (scene == null || finished) return;
        finished = true;
        if (!videoMode && index < slides.size() - 1) {
            // 건너뛰었으면 마지막 그림으로 바로
            index = slides.size() - 1;
            view.showImage(imageFor(index), 400);
            subtitle.setText(slides.get(index).subtitle());
        }
        subtitle.revealAll();
        skipButton.setEnabled(false);
        skipButton.setText("다 봤어요");
        refreshProgress();
        actions.cutsceneFinished(scene);
    }

    private void refreshProgress() {
        String text;
        if (finished) {
            text = progressDone >= progressTotal
                    ? "곧 다음으로 넘어갑니다…"
                    : "상대가 아직 보는 중… (" + Math.max(progressDone, 1) + "/" + progressTotal + " 완료)";
            view.setOverlayText(text);
        } else {
            text = progressDone > 0
                    ? "상대는 다 봤어요 (" + progressDone + "/" + progressTotal + " 완료) — [건너뛰기]로 바로 넘어갈 수 있어요"
                    : " ";
        }
        progressLabel.setText(text);
    }
}
