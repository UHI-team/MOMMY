package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.client.api.CameraView;

/**
 * 카메라: 원본 Get Scroll (divide 1500, cap 40) 과 맵 경계 자르기.
 * (출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 담당: 게임플레이팀(조작)
 */
class CameraFollowerTest {

    private static double scroll(double d) {
        return CameraFollower.getScroll(d, 1500, 40);
    }

    @Test
    void getScrollMatchesTheOriginalBlock() {
        assertEquals(0, scroll(3), 1e-12, "3 px 이하는 움직이지 않는다");
        assertEquals(0, scroll(-3), 1e-12);
        // d = 100: 비율 (100+25)/1500 → t = 8.333, 40·sin(8.333/40·90°)
        double t = 100 * (125.0 / 1500);
        assertEquals(40 * Math.sin(Math.toRadians(t / 40 * 90)), scroll(100), 1e-9);
        assertEquals(-scroll(100), scroll(-100), 1e-12, "방향만 반대");
        assertEquals(40, scroll(2000), 1e-9, "한 프레임 최대 40 px");
        assertEquals(40, scroll(400), 1e-9, "400·(425/1500) = 113 → 40 으로 자름");
        assertTrue(scroll(10) > 0 && scroll(10) < 1, "가까우면 아주 조금");
    }

    @Test
    void followsTheTargetSmoothlyAndNeverOvershoots() {
        CameraFollower cam = new CameraFollower();
        cam.snapTo(0, 0);
        double prevGap = 1000;
        for (int i = 0; i < 200; i++) {
            cam.follow(1000, 0);
            double gap = 1000 - cam.x();
            assertTrue(gap >= 0, "지나치지 않는다");
            assertTrue(gap <= prevGap, "점점 가까워진다");
            assertTrue(prevGap - gap <= 40 + 1e-9, "한 프레임 40 px 까지");
            prevGap = gap;
        }
        assertTrue(prevGap <= 3, "결국 3 px 안까지 따라간다: " + prevGap);
    }

    @Test
    void viewIsNineMetersTallAndStaysInsideTheMap() {
        // 화면 960 x 720 → 1 m = 80 px (세로 9 m)
        CameraView v = CameraFollower.view(400, 400, 960, 720, 30, 30);
        assertEquals(80, v.pixelsPerMeter(), 1e-9);
        assertEquals(10, v.centerX(), 1e-9);
        assertEquals(10, v.centerY(), 1e-9);
        // 맵 왼쪽 아래 구석: 화면 가장자리가 맵 밖으로 안 나가게 (반 너비 6 m, 반 높이 4.5 m)
        CameraView corner = CameraFollower.view(0, 0, 960, 720, 30, 30);
        assertEquals(6, corner.centerX(), 1e-9);
        assertEquals(4.5, corner.centerY(), 1e-9);
        CameraView top = CameraFollower.view(5000, 5000, 960, 720, 30, 30);
        assertEquals(24, top.centerX(), 1e-9);
        assertEquals(25.5, top.centerY(), 1e-9);
        // 맵이 화면보다 좁으면 가운데
        CameraView narrow = CameraFollower.view(0, 400, 960, 720, 8, 30);
        assertEquals(4, narrow.centerX(), 1e-9);
    }
}
