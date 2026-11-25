package mommy.client.api;

import java.awt.Shape;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import mommy.common.Role;

/**
 * 등반 맵 정보 (불변). 맵을 만드는 쪽(게임플레이 패키지)이 채우고, 연출·UI팀이 그린다.
 * 좌표는 모두 월드 좌표(m, 원점 왼쪽 아래, y 위쪽 +).
 *
 * @param width        맵 너비 (m)
 * @param height       맵 높이 (m) - 정상 높이보다 조금 크다
 * @param terrain      땅·바위·벽 같은 충돌 지형. 닫힌 단순 다각형(월드 좌표, 오목해도 됨, 자기 교차 없음) 목록
 * @param terrainKinds terrain 과 같은 순서·같은 개수의 재질 이름 (그리기용, 아래 KIND_* ). 충돌에는 영향 없음
 * @param decor        부딪히지 않는 장식(피자 상자, 배관, 간판 등). 그리기용
 * @param checkpoints  체크포인트 1~3 과 정상(SUMMIT_INDEX). 번호 순서대로
 * @param momSpawnX    엄마 시작 x
 * @param dadSpawnX    아빠 시작 x
 * @param spawnY       시작 y (PlayerState 의 y = 몸 기준점)
 *
 * 담당: 팀장(형식) / 맵팀(내용)
 */
public record MapData(double width, double height, List<Shape> terrain, List<String> terrainKinds,
                      List<Decor> decor, List<Checkpoint> checkpoints,
                      double momSpawnX, double dadSpawnX, double spawnY) {

    // ---- 지형 재질 (terrainKinds 값). 연출·UI팀이 재질마다 다르게 칠한다 ----
    public static final String KIND_ROCK = "rock";       // 바위·흙 (기본)
    public static final String KIND_CONCRETE = "concrete"; // 지하 콘크리트·벽돌
    public static final String KIND_WOOD = "wood";       // 무대 나무판, 가구
    public static final String KIND_METAL = "metal";     // 배관, 환풍구, 철판
    public static final String KIND_BOX = "box";        // 쌓인 피자 상자·종이 상자
    public static final String KIND_ICE = "ice";        // (예약) 미끄러운 곳

    /**
     * 부딪히지 않는 장식 하나. (x, y) 는 장식의 가운데, w·h 는 크기(m), angle 은 회전(라디안, 반시계 +).
     * kind 는 연출·UI팀과 맞춘 이름: 예) "pizza_box", "pipe", "sign", "lamp", "curtain", "chair", "table",
     * "arcade", "poster", "chain", "crate", "mushroom", "plant", "window" (모르는 kind 는 UI 가 무난하게 그림)
     */
    public record Decor(String kind, double x, double y, double w, double h, double angle) {
    }

    /**
     * 체크포인트 하나. 몸 기준점 y 가 이 y 이상이 되면 도착으로 본다.
     * (x, y) 는 그 단(바위 턱) 위에 서 있을 때의 몸 기준점 위치다.
     * 그래서 (x, y + 0.5) 로 teleport 하면 그 단 위에 내려앉는다(디버그·자동 테스트가 이렇게 쓴다).
     *
     * @param index 1, 2, 3, ... GameConfig.SUMMIT_INDEX(정상)
     * @param label 화면 표시용 이름 (예: "무너진 무대", "정상")
     * @param x     단 위 서는 위치 x (깃발·등불도 여기 그린다)
     * @param y     단 위 서는 위치의 몸 기준점 y = 도착 판정 높이
     */
    public record Checkpoint(int index, String label, double x, double y) {
    }

    public MapData {
        terrain = List.copyOf(terrain);
        if (terrainKinds == null || terrainKinds.size() != terrain.size()) {
            terrainKinds = new ArrayList<>(Collections.nCopies(terrain.size(), KIND_ROCK));
        }
        terrainKinds = List.copyOf(terrainKinds);
        decor = decor == null ? List.of() : List.copyOf(decor);
        checkpoints = List.copyOf(checkpoints);
    }

    /** 예전 형식(재질·장식 없음) 생성자: 재질은 모두 rock, 장식은 없음 */
    public MapData(double width, double height, List<Shape> terrain, List<Checkpoint> checkpoints,
                   double momSpawnX, double dadSpawnX, double spawnY) {
        this(width, height, terrain, null, null, checkpoints, momSpawnX, dadSpawnX, spawnY);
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
