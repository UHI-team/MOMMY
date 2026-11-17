package mommy.client.api;

import java.awt.Shape;
import java.util.List;

import mommy.common.Role;

/**
 * 등반 맵 정보 (불변). 게임플레이팀이 만들고, 연출·UI팀이 그린다.
 * 좌표는 모두 월드 좌표(m, 원점 왼쪽 아래, y 위쪽 +).
 *
 * @param width       맵 너비 (m)
 * @param height      맵 높이 (m) - 정상 높이보다 조금 크다
 * @param terrain     땅·바위·벽 같은 충돌 지형. 닫힌 다각형(월드 좌표) 목록
 * @param checkpoints 체크포인트 1~3 과 정상(SUMMIT_INDEX). 번호 순서대로
 * @param momSpawnX   엄마 시작 x
 * @param dadSpawnX   아빠 시작 x
 * @param spawnY      시작 y (항아리 중심)
 *
 * 담당: 팀장(형식) / 게임플레이팀(내용)
 */
public record MapData(double width, double height, List<Shape> terrain,
                      List<Checkpoint> checkpoints,
                      double momSpawnX, double dadSpawnX, double spawnY) {

    /**
     * 체크포인트 하나. 항아리 중심 y 가 이 y 이상이 되면 도착으로 본다.
     * (x, y) 는 그 단(바위 턱) 위에 항아리가 서 있을 때의 항아리 중심 위치다.
     * 그래서 (x, y + 0.5) 로 teleport 하면 그 단 위에 내려앉는다(디버그·자동 테스트가 이렇게 쓴다).
     *
     * @param index 1, 2, 3, ... GameConfig.SUMMIT_INDEX(정상)
     * @param label 화면 표시용 이름 (예: "무너진 무대", "정상")
     * @param x     단 위 서는 위치 x (깃발·등불도 여기 그린다)
     * @param y     단 위 서는 위치의 항아리 중심 y = 도착 판정 높이
     */
    public record Checkpoint(int index, String label, double x, double y) {
    }

    public MapData {
        terrain = List.copyOf(terrain);
        checkpoints = List.copyOf(checkpoints);
    }

    public double spawnX(Role role) {
        return role == Role.DAD ? dadSpawnX : momSpawnX;
    }

    /** 번호로 체크포인트 찾기. 없으면 null */
    public Checkpoint checkpoint(int index) {
        for (Checkpoint c : checkpoints) {
            if (c.index() == index) return c;
        }
        return null;
    }
}
