package mommy.client.ui.preview;

import java.awt.Shape;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

import mommy.client.api.MapData;
import mommy.client.api.OpponentView;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;

/**
 * 미리보기·테스트용 가짜 데이터 (서버·게임플레이팀 코드 없이 화면을 확인하려고).
 * 진짜 게임 맵은 게임플레이팀이 만든다. 여기 맵은 화면 확인용 연습 맵이다.
 *
 * 담당: 연출·UI팀
 */
public final class PreviewData {

    private PreviewData() {
    }

    /** 연습 맵: 폭 24m, 높이 56m, 좌우 벽 + 지그재그 바위 턱 + 체크포인트 3개 + 정상 */
    public static MapData map() {
        List<Shape> terrain = new ArrayList<>();
        terrain.add(slab(0, 24, 1.0, 3.0, 1));     // 바닥
        terrain.add(wall(0, 1.0, 56));            // 왼쪽 벽
        terrain.add(wall(23, 24, 56));            // 오른쪽 벽
        double[][] ledges = {
                {1, 8, 4.0}, {14, 23, 7.5}, {6, 12, 10.5}, {1, 9, 13.0},
                {12, 19, 16.5}, {17, 23, 19.5}, {9, 15, 22.5}, {15, 23, 25.0},
                {4, 11, 28.5}, {1, 6, 31.5}, {10, 16, 34.5}, {1, 10, 37.0},
                {13, 20, 40.5}, {18, 23, 43.5}, {7, 14, 46.5}, {4, 20, 50.0}};
        for (int i = 0; i < ledges.length; i++) {
            terrain.add(slab(ledges[i][0], ledges[i][1], ledges[i][2], 1.0, 10 + i));
        }
        double r = GameConfig.POT_RADIUS;
        List<MapData.Checkpoint> cps = List.of(
                new MapData.Checkpoint(1, "깨진 무대", 5, 13.0 + r),
                new MapData.Checkpoint(2, "인형 창고", 19, 25.0 + r),
                new MapData.Checkpoint(3, "얼어붙은 굴뚝", 5.5, 37.0 + r),
                new MapData.Checkpoint(GameConfig.SUMMIT_INDEX, "정상", 12, 50.0 + r));
        return new MapData(24, 56, terrain, cps, 6, 10, 1.0 + r);
    }

    /** 윗면이 울퉁불퉁한 바위 턱 하나 (top 이 윗면 높이, thick 만큼 아래로 두께) */
    private static Shape slab(double x0, double x1, double top, double thick, long seed) {
        Random rnd = new Random(seed);
        Path2D p = new Path2D.Double();
        p.moveTo(x0, top);
        int n = Math.max(2, (int) ((x1 - x0) / 0.8));
        for (int i = 1; i < n; i++) {
            double x = x0 + (x1 - x0) * i / n;
            p.lineTo(x, top + rnd.nextDouble() * 0.16 - 0.08);
        }
        p.lineTo(x1, top);
        p.lineTo(x1 - 0.2, top - thick * 0.6);
        for (int i = n - 1; i >= 1; i--) {
            double x = x0 + (x1 - x0) * i / n;
            p.lineTo(x, top - thick + rnd.nextDouble() * 0.4 - 0.2);
        }
        p.lineTo(x0 + 0.3, top - thick * 0.7);
        p.closePath();
        return p;
    }

    private static Shape wall(double x0, double x1, double height) {
        Path2D p = new Path2D.Double();
        p.moveTo(x0, 0);
        p.lineTo(x1, 0);
        p.lineTo(x1, height);
        p.lineTo(x0, height);
        p.closePath();
        return p;
    }

    /** 로비용 방 목록 */
    public static List<RoomSummary> rooms() {
        return List.of(
                new RoomSummary(1, "허윤의 방", 1, false),
                new RoomSummary(2, "무서운 거 못 봐요", 2, false),
                new RoomSummary(3, "테스트", 2, true),
                new RoomSummary(4, "같이 하실 분", 0, false));
    }

    /** 대기실 예: 나(1, 엄마, 준비 완료), 상대(2, 아빠, 대기 중) */
    public static RoomState room() {
        return new RoomState(1, "허윤의 방", List.of(
                new RoomState.Player(1, "허윤", Role.MOM, true),
                new RoomState.Player(2, "이성수", Role.DAD, false)));
    }

    /** 상대 캐릭터 (sample 이 부를 때마다 supplier 값) */
    public static OpponentView opponent(String nickname, Role role, Supplier<PlayerState> state) {
        return new OpponentView() {
            @Override
            public PlayerState sample() {
                return state.get();
            }

            @Override
            public String nickname() {
                return nickname;
            }

            @Override
            public Role role() {
                return role;
            }
        };
    }
}
