package mommy.client.ui;

import static mommy.client.ui.UiTestSupport.brightness;
import static mommy.client.ui.UiTestSupport.onEdt;
import static mommy.client.ui.UiTestSupport.save;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JPanel;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.api.CameraView;
import mommy.client.api.ClimbView;
import mommy.client.api.MapData;
import mommy.client.ui.UiTestSupport.RecordingActions;
import mommy.client.ui.preview.PreviewClimbGame;
import mommy.client.ui.preview.PreviewData;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.SceneId;

/**
 * 12주차 연출: 박사의 인형 추격·스페이스 연타·떨어져서 게임오버·리스폰·협동 장치·PUSHED 컷신.
 * 등반 화면(GamePanel)을 연습 맵(PreviewData) 위에서 그려 PNG 로 저장하고, 키 처리·상태 변화를 확인한다.
 * 결과: build/ui-preview/game_doll_*.png, game_mash_*.png, game_gameover.png, game_respawn.png,
 *       game_devices*.png, devices_closeup.png, game_offscreen_toast.png
 *
 * 담당: 연출·UI팀(그래픽)
 */
class ChaseMashDeviceTest {

    static final int W = 1024, H = 720;
    static final long T0 = 2_000_000L;
    static final double STAND = -GameConfig.BODY_BOTTOM;

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    /** 연습 맵 위의 나(엄마)와 상대(아빠) */
    private static class Scene {
        final RecordingActions actions = new RecordingActions();
        final AtomicLong now = new AtomicLong(T0);
        final PreviewClimbGame game = new PreviewClimbGame();
        final AtomicReference<PlayerState> opp = new AtomicReference<>();
        final GamePanel panel;

        Scene(PlayerState me, PlayerState opponent, int reached) {
            game.setup(Role.MOM);
            game.setState(me);
            game.setReached(reached);
            opp.set(opponent);
            panel = new GamePanel(actions, SoundManager.silent());
            panel.setClock(now::get);
            panel.setSize(W, H);
            panel.start(game, PreviewData.opponent("이성수", Role.DAD, opp::get), "허윤", Role.MOM);
        }

        BufferedImage draw(long t) {
            now.set(t);
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            panel.render(g, W, H, t);
            g.dispose();
            return img;
        }

        /** 지금 시각에서 화면 좌표 */
        Point2D.Double screen(double x, double y) {
            return game.getCamera().toScreen(x, y, W, H);
        }
    }

    private static final PlayerState ME = new PlayerState(16.7, 3.0 + STAND, 0, 0.55, 1.9, 0, 0);
    private static final PlayerState OPP = new PlayerState(12.4, 6.5 + STAND, 0, 2.4, 1.6, 0, 0);

    // ==================================================================
    // 인형 추격
    // ==================================================================

    /** 나를 쫓는 인형 (화면 안, 기어오름) + 상대를 쫓는 인형이 화면 밖 아래에 있을 때의 가장자리 경고 */
    @Test
    void dollChasingMeAndOffscreenWarning() {
        onEdt(() -> {
            Scene s = new Scene(ME, OPP, 1);
            s.draw(T0);
            // 0.1초마다 위치가 오고, 그 사이 프레임(16ms)마다 그린다: 왼쪽 아래에서 나에게 다가옴
            long t = T0;
            for (int i = 0; i < 12; i++) {
                s.panel.updateDoll(7, "RABBIT", 13.2 + i * 0.12, 2.0 + i * 0.1, true);
                for (int k = 0; k < 6; k++) s.draw(t += 16);
            }
            BufferedImage img = s.draw(t += 16);
            save(img, "game_doll_chase_me");
            assertTrue(s.panel.chase().hasActive());
            // 어둠 속에서도 눈이 보인다 (인형 머리 근처에 밝은 점)
            Point2D.Double p = s.screen(s.panel.chase().displayPos(7).x, s.panel.chase().displayPos(7).y);
            double size = CreepyDollArt.Kind.RABBIT.heightM * s.game.ppm();
            assertTrue(brightness(img, (int) (p.x - 25), (int) (p.y - size * 0.2), (int) (p.x + 25), (int) (p.y - size * 0.02)) > 25,
                    "인형 눈이 어둠 속에서 보여야 함");

            // 상대를 쫓는 도자기 아기 인형: 화면 아래 밖 (가장자리 경고 + 거리)
            s.panel.removeDoll(7, "RESET");
            s.panel.updateDoll(8, "PORCELAIN", 12.0, -6.0, false);
            s.panel.addNotice("이성수(아빠)이(가) 무너진 무대에 도착했다", false);
            for (int k = 0; k < 20; k++) s.draw(t += 16);
            save(s.draw(t += 16), "game_doll_offscreen");
            s.panel.stop();
            assertFalse(s.panel.chase().hasActive(), "등반 화면을 떠나면 인형을 지움");
        });
    }

    /** 0.1초마다 오는 위치를 프레임마다 부드럽게 따라간다 (한 프레임에 크게 튀지 않음) */
    @Test
    void dollFollowsUpdatesSmoothly() {
        DollChase chase = new DollChase();
        chase.update(1, "SLICE", 0, 0, true, "나", Color.RED, 0);
        chase.step(0);
        double lastX = 0, maxJump = 0;
        int sent = 0;
        for (long t = 16; t <= 3000; t += 16) {
            // 0.1초마다 서버 위치 (1 m/s 로 오른쪽)
            while ((sent + 1) * 100L <= t && sent < 30) {
                sent++;
                chase.update(1, "SLICE", sent * 0.1, 0, true, "나", Color.RED, sent * 100L);
            }
            chase.step(t);
            double x = chase.displayPos(1).x;
            maxJump = Math.max(maxJump, Math.abs(x - lastX));
            assertTrue(x >= lastX - 1e-9, "뒤로 가지 않음");
            lastX = x;
        }
        // 1 m/s 를 16ms 프레임으로 그리면 한 프레임에 약 0.016 m. 0.1 m(한 번에 받은 거리)보다 훨씬 작아야 부드럽다
        assertTrue(maxJump < 0.05, "한 프레임 최대 이동 " + maxJump);
        // 끝에는 실제 위치(3.0)에 가깝게 따라와 있다
        assertTrue(Math.abs(lastX - 3.0) < 0.15, "따라감 " + lastX);
    }

    /** 사라짐: PUSHED 는 날아가다 1초 뒤, ESCAPED 는 1.4초 뒤 없어지고, RESET 은 바로 */
    @Test
    void dollRemovalAnimations() {
        DollChase chase = new DollChase();
        chase.update(1, "RABBIT", 5, 5, true, "나", Color.RED, 0);
        chase.update(2, "ROLYPOLY", 8, 5, false, "상대", Color.BLUE, 0);
        chase.update(3, "SLICE", 2, 5, false, "상대", Color.BLUE, 0);
        chase.step(0);
        chase.remove(1, "PUSHED", 4.0, 9.0, 10);
        chase.remove(2, "ESCAPED", 4.0, 9.0, 10);
        chase.remove(3, "RESET", 4.0, 9.0, 10);
        assertEquals(2, chase.count(), "RESET 은 바로 없어짐");
        assertFalse(chase.hasActive());
        chase.step(300);
        assertTrue(chase.displayPos(1).x > 5.5, "밀려난 인형은 나(x=4)의 반대쪽(오른쪽)으로 날아감");
        chase.step(1100);
        assertNull(chase.displayPos(1), "PUSHED 는 1초 뒤 없어짐");
        assertNotNull(chase.displayPos(2));
        chase.step(1500);
        assertEquals(0, chase.count());
    }

    /** 밀어냄(PUSHED)·따돌림(ESCAPED) 순간 그림 */
    @Test
    void dollPushedAndEscapedFrames() {
        onEdt(() -> {
            Scene s = new Scene(ME, OPP, 2);
            s.draw(T0);
            s.panel.updateDoll(3, "SLICE", 15.6, 2.8, true);
            long t = T0;
            for (int k = 0; k < 40; k++) s.draw(t += 16);
            s.panel.removeDoll(3, "PUSHED");
            for (int k = 0; k < 12; k++) s.draw(t += 16);
            save(s.draw(t += 16), "game_doll_pushed");
            s.panel.updateDoll(4, "ROLYPOLY", 18.4, 2.6, true);
            for (int k = 0; k < 40; k++) s.draw(t += 16);
            s.panel.removeDoll(4, "ESCAPED");
            for (int k = 0; k < 30; k++) s.draw(t += 16);
            save(s.draw(t += 16), "game_doll_escaped");
            s.panel.stop();
        });
    }

    // ==================================================================
    // 연타
    // ==================================================================

    /** 연타: 우왁 → 게이지 → 성공(밀어냄) / 실패 */
    @Test
    void mashScreens() {
        onEdt(() -> {
            Scene s = new Scene(ME, OPP, 1);
            s.draw(T0);
            s.panel.updateDoll(5, "RABBIT", 16.2, 2.9, true);
            s.draw(T0 + 16);
            s.panel.showMash("허윤", true, 34, GameConfig.MASH_DURATION_MS);
            // 12주차: 먼저 점프스케어(암전 → 인형 얼굴), CATCH_SCARE_MS 뒤에 연타 화면
            assertFalse(s.panel.isMashing(), "점프스케어 중에는 아직 연타를 받지 않음");
            save(s.draw(T0 + 16 + 200), "game_catch_dark");
            save(s.draw(T0 + 16 + 600), "game_catch_scare");
            long m = T0 + 16 + GameConfig.CATCH_SCARE_MS; // 연타 시작
            s.now.set(m);
            assertTrue(s.panel.isMashing());
            save(s.draw(m + 130), "game_mash_intro");
            s.panel.updateMash(21, 34);
            BufferedImage gauge = s.draw(m + 2100);
            save(gauge, "game_mash");
            s.panel.endMash(true);
            assertFalse(s.panel.isMashing());
            save(s.draw(m + 2100 + 350), "game_mash_success");
            s.panel.removeDoll(5, "PUSHED");
            s.panel.stop();

            Scene f = new Scene(ME, OPP, 2);
            f.draw(T0);
            f.panel.showMash("이성수", false, 44, GameConfig.MASH_DURATION_MS); // 인형 위치가 안 와도 구간에 맞는 인형(슬라이스)
            f.panel.updateMash(30, 44);
            long fm = T0 + GameConfig.CATCH_SCARE_MS;
            save(f.draw(fm + 3000), "game_mash_other");
            f.panel.endMash(false); // 끝난 시각 = fm + 3000
            save(f.draw(fm + 3000 + 700), "game_mash_fail");
            f.panel.stop();
        });
    }

    /** 스페이스: 눌렀다 뗄 때마다 한 번만 mash. 꾹 누른 반복·리눅스 자동 반복(같은 시각 뗌/누름)은 세지 않음 */
    @Test
    void spaceMashCountsOncePerPress() {
        onEdt(() -> {
            Scene s = new Scene(ME, OPP, 1);
            s.panel.showMash("허윤", true, 34, GameConfig.MASH_DURATION_MS);
            s.now.set(T0 + GameConfig.CATCH_SCARE_MS); // 점프스케어가 끝나야 연타 화면
            assertTrue(s.panel.handleKey(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_SPACE, 1000)), "연타 중 스페이스는 이 화면이 씀");
            s.panel.handleKey(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_SPACE, 1033)); // 꾹 누름 반복 (뗌 없음)
            s.panel.handleKey(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_SPACE, 1066));
            assertEquals(1, s.actions.count("mash"));
            s.panel.handleKey(key(KeyEvent.KEY_RELEASED, KeyEvent.VK_SPACE, 1100));
            s.panel.handleKey(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_SPACE, 1150));
            assertEquals(2, s.actions.count("mash"));
            // 리눅스 자동 반복: 같은 시각에 뗌 + 누름이 붙어 온다 → 세지 않음
            s.panel.handleKey(key(KeyEvent.KEY_RELEASED, KeyEvent.VK_SPACE, 1200));
            s.panel.handleKey(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_SPACE, 1200));
            assertEquals(2, s.actions.count("mash"));
            // 진짜로 뗐다가 다시 누름
            s.panel.handleKey(key(KeyEvent.KEY_RELEASED, KeyEvent.VK_SPACE, 1260));
            s.panel.handleKey(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_SPACE, 1300));
            assertEquals(3, s.actions.count("mash"));
            // 연타 중에는 Enter 로 채팅을 열지 않음 (스페이스가 입력칸으로 새지 않게)
            s.panel.handleKey(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_ENTER, 1400));
            assertFalse(s.panel.isChatOpen());
            // 연타가 끝나면 스페이스는 다시 게임 쪽으로 (이 화면이 먹지 않음)
            s.panel.endMash(true);
            s.panel.handleKey(key(KeyEvent.KEY_RELEASED, KeyEvent.VK_SPACE, 1500));
            assertFalse(s.panel.handleKey(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_SPACE, 1600)));
            s.panel.stop();
        });
    }

    // ==================================================================
    // 게임오버·리스폰
    // ==================================================================

    @Test
    void fallGameOverAndRespawn() {
        onEdt(() -> {
            Scene s = new Scene(new PlayerState(8.0, 36.5 + STAND, 0, 0.2, 2.2, 0, 0), OPP, 2);
            s.draw(T0);
            s.panel.showFallGameOver("이성수", 2);
            assertTrue(s.panel.isGameOverShown());
            BufferedImage over = s.draw(T0 + 1500);
            save(over, "game_gameover");
            assertTrue(brightness(over, 0, 0, W, H) < 40, "게임오버 화면은 어둡다");
            s.game.respawnAt(2);
            s.panel.showRespawn(2);
            assertFalse(s.panel.isGameOverShown());
            save(s.draw(T0 + 3000 + 700), "game_respawn");
            s.panel.stop();
        });
        assertEquals("처음부터", GameOverOverlay.placeText(0));
        assertEquals("세이브 포인트 2에서", GameOverOverlay.placeText(2));
    }

    /** PUSHED 컷신 중에 온 리스폰 안내는 등반 화면이 다시 보일 때 나온다 */
    @Test
    void respawnDuringCutsceneShowsWhenClimbResumes() {
        onEdt(() -> {
            Scene s = new Scene(ME, OPP, 1);
            s.panel.stop(); // 컷신으로 넘어감
            s.panel.showRespawn(0);
            s.now.set(T0 + 15_000);
            s.panel.start(s.game, PreviewData.opponent("이성수", Role.DAD, s.opp::get), "허윤", Role.MOM);
            save(s.draw(T0 + 15_000 + 800), "game_respawn_start");
            s.panel.stop();
        });
    }

    // ==================================================================
    // 알림 토스트 vs 화면 밖 상대 화살표
    // ==================================================================

    /** 상대가 바로 위 화면 밖에 있을 때, 체크포인트 알림이 화살표를 가리지 않는다 */
    @Test
    void toastDoesNotCoverOpponentArrow() {
        onEdt(() -> {
            Scene s = new Scene(new PlayerState(12.0, 1 + STAND, 0, 0.9, 1.6, 0, 0), new PlayerState(12.2, 14.0 + STAND, 0, 1.5, 1.5, 0, 0), 0);
            s.draw(T0);
            s.panel.addNotice("이성수(아빠)이(가) 무너진 무대에 도착했다", false);
            s.panel.addNotice("이성수(아빠)이(가) 체크포인트 1 에 도착했다", false);
            BufferedImage img = s.draw(T0 + 600);
            save(img, "game_offscreen_toast");
            assertNotNull(s.panel.lastArrowAt, "화면 밖 화살표를 그렸어야 함");
            Graphics2D g = img.createGraphics();
            List<Rectangle2D> boxes = ToastOverlay.toastRects(g, notices(s.panel), W, HudPainter.TOP_BAR_H + 10, T0 + 600);
            g.dispose();
            for (Rectangle2D r : boxes) {
                assertFalse(r.intersects(s.panel.lastArrowAt.x - 14, s.panel.lastArrowAt.y - 14, 28, 28),
                        "화살표 " + s.panel.lastArrowAt + " 가 알림 " + r + " 에 가림");
            }
            s.panel.stop();
        });
    }

    /** GamePanel 의 알림 목록 (테스트에서 같은 자리 계산용) */
    private static FadingMessages notices(GamePanel p) {
        try {
            java.lang.reflect.Field f = GamePanel.class.getDeclaredField("notices");
            f.setAccessible(true);
            return (FadingMessages) f.get(p);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    // ==================================================================
    // 협동 장치
    // ==================================================================

    /** 문·승강판·다리·버튼·발판을 어둠 없이 크게: 꺼짐 / 움직이는 중 / 켜짐 */
    @Test
    void devicesCloseUp() {
        MapData map = PreviewData.map();
        // (장면 이름, 카메라 가운데 x, y, 장치 id)
        Object[][] views = {{"gate1 + 바닥 버튼", 11.0, 2.6, "gate1", 40.0}, {"lift1 + 발판", 11.0, 17.0, "lift1", 34.0},
                {"gate2 + 벽 버튼", 8.1, 24.8, "gate2", 28.0}, {"bridge1 + 발판", 11.0, 36.8, "bridge1", 40.0}};
        int cw = 420, ch = 300;
        BufferedImage img = new BufferedImage(cw * 3, ch * views.length, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        for (int r = 0; r < views.length; r++) {
            String id = (String) views[r][3];
            DevicePainter dp = new DevicePainter();
            FakeView view = new FakeView(map);
            CameraView cam = new CameraView((Double) views[r][1], (Double) views[r][2], (Double) views[r][4]);
            for (int c = 0; c < 3; c++) {
                long t = 10_000;
                view.on.put(id, false);
                view.pressed.clear();
                paintDevices(g, dp, map, view, cam, c * cw, r * ch, cw, ch, t);
                if (c == 1) {
                    // 버튼·발판을 누르고 0.225초 뒤 (움직이는 중)
                    view.on.put(id, true);
                    view.pressed.add(id);
                    paintDevices(g, dp, map, view, cam, c * cw, r * ch, cw, ch, t += 1);
                    t += DevicePainter.ANIM_MS / 2;
                } else if (c == 2) {
                    view.on.put(id, true);
                    view.pressed.add(id);
                    paintDevices(g, dp, map, view, cam, c * cw, r * ch, cw, ch, t += 1);
                    t += DevicePainter.ANIM_MS + 50;
                }
                paintDevices(g, dp, map, view, cam, c * cw, r * ch, cw, ch, t);
                g.setFont(UiFonts.bold(13));
                g.setColor(Color.WHITE);
                g.drawString(views[r][0] + (c == 0 ? " · 꺼짐" : c == 1 ? " · 움직이는 중" : " · 켜짐"), c * cw + 8, r * ch + 18);
            }
        }
        g.dispose();
        save(img, "devices_closeup");
    }

    /**
     * 조작팀 샌드박스 연습 맵(DevicePracticeMap, main ca795a4)과 같은 배치로 그려 본다 (숫자를 그대로 옮김).
     * 문 0.4×6 m, 구덩이 위 다리 3×0.2 m, 승강판 2×0.2 m(3 → 5 m), 버튼·발판 영역은 바닥에 걸친 0.25 m 띠.
     * 아빠는 망치로 버튼을, 엄마는 다리 발판 위에 서 있다 → 꺼짐 / 움직이는 중 / 켜짐 세 장.
     */
    @Test
    void devicesOnControlTeamPracticeLayout() {
        double floor = 3, stand = -GameConfig.BODY_BOTTOM + 1 / GameConfig.SCRATCH_PX_PER_M;
        List<java.awt.Shape> t = List.of(box(0, 0, 13, floor), box(16, 0, 32, floor), box(13, 0, 16, 0.5),
                box(0, 0, 0.5, 18), box(31.5, 0, 32, 18), box(22, floor - 0.01, 31.5, 7.0),
                box(22.6, 8.8, 23.6, 9.1), box(20.8, 10.5, 21.8, 10.8), box(16.5, 12.2, 20.0, 12.6));
        List<MapData.Device> devs = List.of(
                new MapData.Device("gate1", MapData.DEVICE_GATE, box(8.0, floor, 8.4, 9.0), null),
                new MapData.Device("bridge1", MapData.DEVICE_BRIDGE, null, box(13.0, 2.8, 16.0, floor)),
                new MapData.Device("lift1", MapData.DEVICE_LIFT, box(19.6, floor, 21.6, floor + 0.2), box(19.6, 5.0, 21.6, 5.2)));
        List<MapData.Trigger> trig = List.of(
                new MapData.Trigger("gate1", MapData.TRIGGER_BUTTON, new Rectangle2D.Double(4.6, 2.95, 0.6, 0.25)),
                new MapData.Trigger("bridge1", MapData.TRIGGER_PLATE, new Rectangle2D.Double(10.6, 2.95, 1.0, 0.25)),
                new MapData.Trigger("lift1", MapData.TRIGGER_PLATE, new Rectangle2D.Double(17.0, 2.95, 0.8, 0.25)));
        List<String> kinds = new java.util.ArrayList<>();
        for (int i = 0; i < t.size(); i++) kinds.add(MapData.KIND_CONCRETE);
        MapData map = new MapData(32, 18, t, kinds, List.of(), devs, trig, List.of(),
                List.of(new MapData.Checkpoint(1, "높은 턱", 24.0, 7.0 + stand)), 2.0, 3.0, floor + stand);
        // 아빠: 버튼(4.9, 3.07)을 망치로 누름 / 엄마: 다리 발판 위
        double dadX = 6.3, dadY = floor + stand;
        PlayerState dad = new PlayerState(dadX, dadY, 0, Math.atan2(3.08 - dadY, 4.9 - dadX), Math.hypot(4.9 - dadX, 3.08 - dadY), 0, 0);
        PlayerState mom = new PlayerState(11.1, floor + stand, 0, 0.4, 1.6, 0, 0);
        assertTrue(DevicePainter.presses(trig.get(0), dad), "아빠 망치 머리가 버튼 영역에 닿음");
        assertTrue(DevicePainter.presses(trig.get(1), mom), "엄마 몸이 발판 영역에 닿음");
        assertFalse(DevicePainter.presses(trig.get(2), mom));

        double ppm = 38;
        int pw = 1216, ph = 470;
        CameraView cam = new CameraView(16, 6.6, ppm);
        BufferedImage img = new BufferedImage(pw, ph * 3, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        UiStyle.smooth(g);
        DevicePainter dp = new DevicePainter();
        FakeView view = new FakeView(map);
        String[] titles = {"꺼짐 (아무도 안 누름)", "누르고 0.2초 (움직이는 중)", "켜짐"};
        for (int c = 0; c < 3; c++) {
            long now = 50_000L * (c + 1);
            boolean pressing = c > 0;
            for (String id : new String[]{"gate1", "bridge1", "lift1"}) view.on.put(id, false);
            view.pressed.clear();
            drawLayout(g, dp, map, view, cam, 0, c * ph, pw, ph, now, null, null);
            if (pressing) {
                for (String id : new String[]{"gate1", "bridge1", "lift1"}) view.on.put(id, true);
                view.pressed.add("bridge1"); // 나 = 엄마
                drawLayout(g, dp, map, view, cam, 0, c * ph, pw, ph, now += 1, null, null); // 여기서 움직이기 시작
                now += c == 1 ? 200 : DevicePainter.ANIM_MS + 100;
            }
            drawLayout(g, dp, map, view, cam, 0, c * ph, pw, ph, now, pressing ? mom : new PlayerState(11.1 - 2.2, floor + stand, 0, 0.4, 1.6, 0, 0),
                    pressing ? dad : new PlayerState(dadX, dadY, 0, 2.2, 1.5, 0, 0));
            g.setFont(UiFonts.bold(15));
            g.setColor(Color.WHITE);
            g.drawString("조작팀 연습 맵 배치 · " + titles[c], 10, c * ph + 22);
        }
        g.dispose();
        save(img, "devices_practice_layout");
    }

    /** 지형 + 장치 + (있으면) 엄마·아빠 */
    private static void drawLayout(Graphics2D g0, DevicePainter dp, MapData map, ClimbView view, CameraView cam,
                                   int x, int y, int w, int h, long now, PlayerState mom, PlayerState dad) {
        Graphics2D g = (Graphics2D) g0.create();
        g.translate(x, y);
        g.clipRect(0, 0, w, h);
        g.setColor(new Color(0x24202a));
        g.fillRect(0, 0, w, h);
        TerrainPainter.paintTerrain(g, map, cam, w, h);
        AffineTransform screen = g.getTransform();
        g.transform(cam.worldToScreen(w, h));
        dp.paint(g, map, view, mom, dad, TerrainPainter.viewRect(cam, w, h, 1.0), now);
        if (dad != null) CharacterPainter.paint(g, dad, Role.DAD, 1f);
        if (mom != null) CharacterPainter.paint(g, mom, Role.MOM, 1f);
        g.setTransform(screen);
        dp.paintLamps(g, cam, w, h, now);
        g.dispose();
    }

    private static java.awt.Shape box(double x0, double y0, double x1, double y1) {
        java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
        p.moveTo(x0, y0);
        p.lineTo(x1, y0);
        p.lineTo(x1, y1);
        p.lineTo(x0, y1);
        p.closePath();
        return p;
    }

    /** 한 칸에 지형 + 장치 그리기 (어둠 없이) */
    private static void paintDevices(Graphics2D g0, DevicePainter dp, MapData map, ClimbView view, CameraView cam,
                                     int x, int y, int w, int h, long now) {
        Graphics2D g = (Graphics2D) g0.create();
        g.translate(x, y);
        g.clipRect(0, 0, w, h);
        g.setColor(new Color(0x24202a));
        g.fillRect(0, 0, w, h);
        TerrainPainter.paintTerrain(g, map, cam, w, h);
        AffineTransform screen = g.getTransform();
        g.transform(cam.worldToScreen(w, h));
        dp.paint(g, map, view, null, null, TerrainPainter.viewRect(cam, w, h, 1.0), now);
        g.setTransform(screen);
        dp.paintLamps(g, cam, w, h, now);
        g.setColor(new Color(255, 255, 255, 60));
        g.drawRect(0, 0, w - 1, h - 1);
        g.dispose();
    }

    /** 장치 켜짐·내 눌림을 직접 정하는 가짜 ClimbView */
    private static final class FakeView implements ClimbView {
        final MapData map;
        final Map<String, Boolean> on = new HashMap<>();
        final Set<String> pressed = new HashSet<>();

        FakeView(MapData map) {
            this.map = map;
        }

        @Override
        public MapData getMap() {
            return map;
        }

        @Override
        public PlayerState getLocalState() {
            return null;
        }

        @Override
        public CameraView getCamera() {
            return null;
        }

        @Override
        public int getReachedCheckpoint() {
            return 0;
        }

        @Override
        public boolean isAtSummit() {
            return false;
        }

        @Override
        public boolean isDeviceOn(String deviceId) {
            return on.getOrDefault(deviceId, false);
        }

        @Override
        public Set<String> pressedDevices() {
            return pressed;
        }
    }

    /** 게임 화면 안(어둠 포함): 망치로 바닥 버튼을 누르면 문이 열리고, 표시등·연결선 빛이 어둠 위에 보인다 */
    @Test
    void devicesInGame() {
        onEdt(() -> {
            // 망치 머리가 버튼 영역(8.2~8.8, 1.0~1.5) 밖
            Scene s = new Scene(new PlayerState(10.4, 1 + STAND, 0, 2.2, 1.5, 0, 0), new PlayerState(12.0, 1 + STAND, 0, 1.2, 1.5, 0, 0), 0);
            long t = T0;
            s.draw(t);
            assertFalse(s.game.isDeviceOn("gate1"));
            save(s.draw(t += 16), "game_devices_closed");
            // 망치 머리를 버튼 위로 (기준점에서 왼쪽 아래)
            double dx = 8.5 - 10.4, dy = 1.25 - (1 + STAND);
            s.game.setState(new PlayerState(10.4, 1 + STAND, 0, Math.atan2(dy, dx), Math.hypot(dx, dy), 0, 0));
            assertTrue(s.game.isDeviceOn("gate1"), "버튼을 누르면 문이 켜짐(미리보기 게임)");
            assertTrue(s.game.pressedDevices().contains("gate1"));
            s.draw(t += 16);
            save(s.draw(t += 200), "game_devices_opening");
            save(s.draw(t += 600), "game_devices_open");
            s.panel.stop();
        });
    }

    // ==================================================================
    // PUSHED 컷신 대본
    // ==================================================================

    @Test
    void pushedCutsceneUsesNewArt() {
        List<CutsceneScript.Slide> slides = CutsceneScript.slidesFor(SceneId.PUSHED);
        assertTrue(slides.stream().anyMatch(sl -> sl.flash() && sl.sound() == SoundManager.Sfx.JUMPSCARE), "점프스케어");
        assertTrue(slides.stream().allMatch(sl -> sl.art().name().startsWith("PUSHED_")), "PUSHED 전용 그림");
        assertEquals(SceneArt.Art.PUSHED_BOTTOM, slides.get(slides.size() - 1).art(), "마지막은 다시 맨 아래");
    }

    // ==================================================================
    // 인형 피하기: 멈춰 떨기 → 덤벼들기 → 피함
    // ==================================================================

    @Test
    void dollWindupShowsWarningAndDodgeFliesAway() {
        onEdt(() -> {
            Scene s = new Scene(ME, OPP, 1);
            long t = T0;
            s.panel.updateDoll(9, "RABBIT", 15.0, 2.2 + STAND, true);
            for (int k = 0; k < 20; k++) s.draw(t += 16);
            assertEquals("CHASE", s.panel.chase().modeOf(9));

            // 멈춰 떪: 상태가 바뀌고 머리 위 "!" + "덤벼든다! 피해!"
            s.panel.setDollMode(9, "WINDUP");
            assertEquals("WINDUP", s.panel.chase().modeOf(9));
            for (int k = 0; k < 10; k++) s.draw(t += 16);
            save(s.draw(t += 16), "game_doll_windup");

            // 덤벼듦 → 빗나가 물러감 (DODGED): 알림 + 날아가다 사라짐
            s.panel.setDollMode(9, "LUNGE");
            s.panel.updateDoll(9, "RABBIT", 16.0, 3.4 + STAND, true);
            s.draw(t += 50);
            s.panel.updateDoll(9, "RABBIT", 17.0, 4.6 + STAND, true);
            s.draw(t += 50);
            s.panel.removeDoll(9, "DODGED");
            assertFalse(s.panel.chase().hasActive(), "물러가는 중");
            save(s.draw(t += 120), "game_doll_dodged");
            for (int k = 0; k < 80; k++) s.draw(t += 16);
            assertEquals(0, s.panel.chase().count(), "다 날아가면 사라짐");
            s.panel.stop();
        });
    }

    // ==================================================================
    // Tab: 상대 화면
    // ==================================================================

    @Test
    void holdingTabSlidesInTheOpponentViewAndReleasingHidesIt() {
        onEdt(() -> {
            Scene s = new Scene(ME, OPP, 1);
            long t = T0;
            BufferedImage before = s.draw(t += 16);
            assertTrue(s.panel.handleKey(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_TAB, t)), "Tab 은 등반 화면이 씀");
            assertTrue(s.panel.isSpectateHeld());
            for (int k = 0; k < 15; k++) s.draw(t += 16);
            assertEquals(1.0, s.panel.spectateShown(), 1e-9, "다 나옴");
            BufferedImage shown = s.draw(t += 16);
            save(shown, "game_spectate");
            // 오른쪽 가운데 쯤이 달라졌다 (상대 화면이 덮음)
            int px = (int) (W - W * GamePanel.SPECTATE_SCALE / 2 - 14), py = H / 2;
            assertTrue(Math.abs(brightness(shown, px - 30, py - 30, px + 30, py + 30)
                    - brightness(before, px - 30, py - 30, px + 30, py + 30)) > 1, "오른쪽에 상대 화면이 그려짐");

            assertTrue(s.panel.handleKey(key(KeyEvent.KEY_RELEASED, KeyEvent.VK_TAB, t)));
            assertFalse(s.panel.isSpectateHeld());
            for (int k = 0; k < 15; k++) s.draw(t += 16);
            assertEquals(0.0, s.panel.spectateShown(), 1e-9, "떼면 들어감");
            s.panel.stop();
        });
    }

    private static KeyEvent key(int id, int code, long when) {
        return new KeyEvent(new JPanel(), id, when, 0, code, KeyEvent.CHAR_UNDEFINED);
    }
}
