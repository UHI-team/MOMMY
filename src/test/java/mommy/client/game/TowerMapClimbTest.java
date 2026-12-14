package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;

import mommy.client.api.MapData;
import mommy.client.game.map.BasementCliffMap.RouteStep;
import mommy.client.game.map.TowerMap;
import mommy.common.GameConfig;

/**
 * 경쟁 맵 "인형 공장 탑": 오르는 길 걸음마다 앞 걸음 자리에서 시작해 등반 봇(ClimbBot)이 오를 수 있는지
 * (느린·보통·빠른 손 3 번). 같은 크기 계단·굴뚝을 쓰는 피자가게 계단이 오를 수 있는 것처럼 이 맵도 막힌 곳이 없어야 한다.
 * 결과 표: build/climb/tower_rates.txt
 *
 * 담당: 검증팀
 */
class TowerMapClimbTest {

    private static final int MAX_FRAMES = 1200;

    @Test
    void everyStepOfTheTowerIsClimbableByTheBot() throws IOException {
        MapData map = TowerMap.create();
        List<RouteStep> route = TowerMap.route();
        TerrainCollider col = new TerrainCollider(map.terrain());
        StringBuilder sb = new StringBuilder("# 인형 공장 탑: 걸음 | 성공/시도 | 평균 초\n");
        int ok = 0, tries = 0;
        StringBuilder failed = new StringBuilder();
        for (int i = 1; i < route.size(); i++) {
            RouteStep prev = route.get(i - 1), s = route.get(i);
            int good = 0;
            double sum = 0;
            for (ClimbBot.Style st : ClimbBot.STYLES) {
                double px = ClimbBot.PX;
                ScratchClimber probe = new ScratchClimber(col, new Tuning(), prev.x() * px, prev.y() * px, map.width() * px);
                double y = probe.findStandY(prev.x() * px, prev.y() * px + 2, 20, 30);
                ScratchClimber c = new ScratchClimber(col, new Tuning(), prev.x() * px, y, map.width() * px);
                ClimbBot bot = new ClimbBot(ClimbBot.rig(c), st, 77L * i + st.name().length(), false);
                bot.settle(40);
                long f0 = bot.frames();
                ClimbBot.Outcome o = bot.runStep(prev, s, MAX_FRAMES);
                if (o == ClimbBot.Outcome.TIMEOUT && bot.onGround() && ClimbBot.locate(route, c.playerX(), c.playerY()) > i) {
                    o = ClimbBot.Outcome.OK;
                }
                tries++;
                if (o == ClimbBot.Outcome.OK) {
                    good++;
                    sum += (bot.frames() - f0) / 30.0;
                }
            }
            ok += good;
            sb.append(String.format(Locale.ROOT, "%2d %-14s | %d/3 | %5.1f%n", i, s.name(), good, good == 0 ? 0 : sum / good));
            if (good == 0) failed.append(i).append(' ').append(s.name()).append(", ");
        }
        sb.append(String.format(Locale.ROOT, "# 전체 %d/%d%n", ok, tries));
        Path dir = Path.of("build", "climb");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("tower_rates.txt"), sb.toString(), StandardCharsets.UTF_8);
        System.out.print(sb);
        assertEquals("", failed.toString(), "봇이 한 번도 못 오른 걸음");
        assertTrue(ok >= tries * 0.6, "성공률이 너무 낮다: " + ok + "/" + tries);
    }

    @Test
    void routeEndsOnTheSummitCheckpoint() {
        List<RouteStep> route = TowerMap.route();
        RouteStep last = route.get(route.size() - 1);
        MapData.Checkpoint top = TowerMap.create().checkpoint(GameConfig.SUMMIT_INDEX);
        assertEquals(top.y(), last.y(), 0.1, "길 끝 = 정상 높이");
        assertEquals(GameConfig.SUMMIT_INDEX, last.checkpoint());
    }
}
