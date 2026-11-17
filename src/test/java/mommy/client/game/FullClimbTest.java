package mommy.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Point2D;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 순간이동 없이 "마우스 조작만으로" 바닥에서 정상까지 오르는 통합 테스트.
 * ClimbBot 의 걷기·턱 오르기 동작을 이어 붙여 PotClimbGame 을 한 틱씩 돌린다.
 * 지나간 길은 build/gameplay/full_climb_*.png 로 저장한다.
 *
 * 담당: 게임플레이팀
 */
class FullClimbTest {

    @Test
    void momClimbsToTheSummitWithTheHammerOnly() throws IOException {
        climbAll(Role.MOM);
    }

    @Test
    void dadClimbsToTheSummitWithTheHammerOnly() throws IOException {
        climbAll(Role.DAD);
    }

    private void climbAll(Role role) throws IOException {
        PotClimbGame game = new PotClimbGame();
        List<Integer> reached = new CopyOnWriteArrayList<>();
        game.setListener(reached::add);
        game.setup(role);
        List<PlayerState> trail = new ArrayList<>();
        StringBuilder log = new StringBuilder();

        for (PizzeriaMap.Step st : PizzeriaMap.route()) {
            if (game.isAtSummit()) break;
            boolean done = false;
            for (int attempt = 0; attempt < 3 && !done && !game.isAtSummit(); attempt++) {
                approach(game, st, trail);
                double gap = (st.faceX() - game.getLocalState().x()) * st.dir();
                play(game, ClimbBot.ledgeClimb(st.dir(), st.rise(), gap), ClimbBot.LEDGE_CLIMB_SECONDS, trail);
                PlayerState s = game.getLocalState();
                done = game.isAtSummit() || Math.abs(s.y() - (st.toTop() + GameConfig.POT_RADIUS)) < 0.2;
                log.append(String.format("%s 시도%d: 거리 %.2f 에서 → (%.2f, %.2f) %s%n", st.name(), attempt + 1,
                        gap, s.x(), s.y(), done ? "성공" : "다시"));
            }
            if (!done && !game.isAtSummit()) break;
        }
        System.out.print(log);

        File dir = new File("build/gameplay");
        dir.mkdirs();
        ImageIO.write(DebugRenderer.overview(game.getMap(), trail, 20), "png",
                new File(dir, "full_climb_" + role.name().toLowerCase() + ".png"));

        assertTrue(game.isAtSummit(), "정상에 못 갔다:\n" + log);
        assertEquals(List.of(1, 2, 3, GameConfig.SUMMIT_INDEX), reached);
        System.out.printf("%s 등반 시간(게임 시간) %.0f 초%n", role, trail.size() * ClimbWorld.DT);
    }

    /** 턱 앞면에서 0.45~1.7 m 가 될 때까지 걷는다 (ClimbBot 턱 오르기가 되는 거리) */
    private void approach(PotClimbGame game, PizzeriaMap.Step st, List<PlayerState> trail) {
        for (int i = 0; i < 12; i++) {
            double gap = (st.faceX() - game.getLocalState().x()) * st.dir();
            if (gap > 1.7) {
                double reach = Math.min(1.7, gap - 0.3);           // 턱 앞 땅을 짚는다
                double pull = Math.max(0.3, Math.min(1.0, (gap - 1.3) / 1.2));
                play(game, ClimbBot.pullStride(st.dir(), reach, pull), ClimbBot.WALK_STRIDE_SECONDS, trail);
            } else if (gap < 0.45) {
                play(game, ClimbBot.pullStride(-st.dir(), 1.2, 0.3), ClimbBot.WALK_STRIDE_SECONDS, trail);
            } else {
                return;
            }
        }
    }

    /** 키프레임 오프셋을 마우스 목표로 바꿔 넣으며 게임을 한 틱씩 돌린다 */
    private void play(PotClimbGame game, double[][] keys, double seconds, List<PlayerState> trail) {
        int n = (int) Math.round(seconds / ClimbWorld.DT);
        for (int i = 0; i < n && !game.isAtSummit(); i++) {
            double[] o = ClimbBot.offsetAt(keys, i * ClimbWorld.DT);
            PlayerState s = game.getLocalState();
            game.setAimWorld(new Point2D.Double(s.x() + o[0], s.y() + o[1]));
            game.stepOnce();
            trail.add(game.getLocalState());
        }
    }
}
