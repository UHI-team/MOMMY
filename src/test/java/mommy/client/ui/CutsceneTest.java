package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.brightness;
import static mommy.client.ui.UiTestSupport.onEdt;
import static mommy.client.ui.UiTestSupport.save;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.ui.CutsceneScript.Slide;
import mommy.client.ui.UiTestSupport.RecordingActions;
import mommy.common.Role;
import mommy.common.SceneId;

/**
 * 컷신: 대본·그림·재생 흐름 확인.
 * 결과: build/ui-preview/art_*.png (그림마다), cutscene_*.png (컷신 화면)
 *
 * 담당: 연출·UI팀
 */
class CutsceneTest {

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    @Test
    void everySceneHasSlidesWithSubtitles() {
        for (SceneId scene : SceneId.values()) {
            List<Slide> slides = CutsceneScript.slidesFor(scene);
            assertFalse(slides.isEmpty(), scene + " 슬라이드 없음");
            assertTrue(slides.stream().anyMatch(s -> !s.subtitle().isBlank()), scene + " 자막 없음");
            for (Slide s : slides) {
                assertTrue(s.durationMs() >= 1000, scene + " 너무 짧은 슬라이드");
                assertTrue(s.subtitle().split("\n").length <= 2, scene + " 자막은 두 줄까지");
                String lower = s.subtitle().toLowerCase(Locale.ROOT);
                // 원작(FNAF) 이름·특징을 쓰지 않는다
                for (String banned : new String[]{"프레디", "freddy", "fazbear", "곰", "중절모", "나비넥타이"}) {
                    assertFalse(lower.contains(banned), "금지어 " + banned + " : " + s.subtitle());
                }
            }
        }
        // 추락 장면에는 점프스케어(번쩍 + 큰 소리)가 있다
        assertTrue(CutsceneScript.slidesFor(SceneId.FALL).stream()
                .anyMatch(s -> s.flash() && s.sound() == SoundManager.Sfx.JUMPSCARE));
    }

    /** 모든 컷신 그림을 PNG 로 저장 (눈으로 확인용) + 너무 어둡거나 빈 그림이 아닌지 */
    @Test
    void renderAllArt() {
        for (SceneArt.Art art : SceneArt.Art.values()) {
            long t = System.nanoTime();
            BufferedImage img = SceneArt.render(art, 960, 540);
            long ms = (System.nanoTime() - t) / 1_000_000;
            assertNotNull(img);
            save(img, "art_" + art.name().toLowerCase(Locale.ROOT));
            double b = brightness(img, 0, 0, 960, 540);
            if (art != SceneArt.Art.BLACK && art != SceneArt.Art.DOOR_DARK) assertTrue(b > 6, art + " 너무 어두움: " + b); // 둘은 일부러 어둠
            System.out.println("[art] " + art + " " + ms + "ms, 밝기 " + Math.round(b));
        }
    }

    @Test
    void skipCallsFinishedExactlyOnce() {
        onEdt(() -> {
            RecordingActions actions = new RecordingActions();
            AtomicLong now = new AtomicLong(1000);
            CutscenePanel p = new CutscenePanel(actions, SoundManager.silent(), false);
            p.setClock(now::get);
            p.setSize(1024, 720);
            p.play(SceneId.PROLOGUE, Role.MOM);
            assertEquals(0, p.slideIndex());
            now.addAndGet(5300);
            p.tick();
            assertEquals(1, p.slideIndex(), "시간이 지나면 다음 슬라이드");

            p.skipButton().doClick();
            assertTrue(p.isFinished());
            p.skipButton().doClick(); // 비활성화라 무시
            p.finish();               // 다시 불러도 무시
            assertEquals(List.of(SceneId.PROLOGUE), actions.finished);

            p.updateProgress(SceneId.PROLOGUE, 1, 2);
            assertTrue(p.progressLabel().getText().contains("1/2"), p.progressLabel().getText());
            now.addAndGet(1500);
            save(UiTestSupport.paint(p, 1024, 720), "cutscene_waiting");

            // 다음 장면은 끝까지 보면 저절로 한 번
            p.play(SceneId.STORY_2, Role.DAD);
            assertFalse(p.isFinished());
            for (int i = 0; i < 400 && !p.isFinished(); i++) {
                now.addAndGet(100);
                p.tick();
            }
            assertEquals(List.of(SceneId.PROLOGUE, SceneId.STORY_2), actions.finished);
            p.stop();
        });
    }

    @Test
    void cutsceneScreenWhilePlaying() {
        onEdt(() -> {
            AtomicLong now = new AtomicLong(1000);
            CutscenePanel p = new CutscenePanel(new RecordingActions(), SoundManager.silent(), false);
            p.setClock(now::get);
            p.setSize(1024, 720);
            p.play(SceneId.PIZZERIA, Role.MOM);
            now.addAndGet(5700);
            p.tick();               // 두 번째 슬라이드("마미~")
            p.updateProgress(SceneId.PIZZERIA, 1, 2); // 상대가 먼저 다 봄
            now.addAndGet(4000);    // 페이드 끝, 자막 다 나옴
            p.tick();
            save(UiTestSupport.paint(p, 1024, 720), "cutscene_playing");
            p.stop();
        });
    }

    @Test
    void dollAlone() {
        BufferedImage img = new BufferedImage(900, 420, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new java.awt.Color(0x4a4250));
        g.fillRect(0, 0, 900, 420);
        DollArt.draw(g, 150, 210, 360, 1.0, 0.0, false, false);
        DollArt.draw(g, 450, 230, 300, 0.55, 1.0, true, false);
        DollArt.draw(g, 750, 210, 360, 0.85, 1.0, false, true);
        g.dispose();
        save(img, "doll");
    }
}
